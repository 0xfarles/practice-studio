package com.studio.app.chords;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import com.jamdeck.core.fretboard.TriadShape;
import com.jamdeck.core.fretboard.TriadSolver;
import com.jamdeck.core.model.Chord;
import com.jamdeck.core.model.ChordQuality;
import com.jamdeck.core.model.Inversion;
import com.jamdeck.core.model.PitchClass;
import com.jamdeck.core.model.StringSet;
import com.javabot.jamhunter.model.ChordInterval;
import com.javabot.jamhunter.model.ChordType;
import com.javabot.jamhunter.model.Note;
import com.javabot.jamhunter.theory.ChordFormulas;
import com.javabot.jamhunter.theory.ChordSymbols;
import com.javabot.jamhunter.theory.Fretboard;
import com.javabot.jamhunter.theory.Voicing;
import com.javabot.jamhunter.theory.VoicingConstraints;
import com.javabot.jamhunter.theory.VoicingFacts;
import com.javabot.jamhunter.theory.VoicingIntent;
import com.javabot.jamhunter.theory.VoicingRegions;
import com.javabot.jamhunter.theory.VoicingSolver;
import com.javabot.jamhunter.theory.VoicingSpecification;
import com.javabot.jamhunter.theory.VoicingValidation;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.events.ChordVoicingConfig;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.fretboard.FretboardVoicingShape;

/**
 * Deterministic guitar voicing service combining:
 * <ul>
 *   <li>{@link TriadSolver} ({@code jam-core}) for closed 3-string triads across all 4 string sets
 *       ({@code G-B-e}, {@code D-G-B}, {@code A-D-G}, {@code E-A-D}), upper-structure rootless
 *       {@code 3–5–7} triads (actual 7th over MRT3's bass!), {@code Sus2}/{@code Sus4} color triads,
 *       and {@code R–3–7} shells</li>
 *   <li>{@link VoicingSolver} ({@code javabot-jamhunter}) for full/compact grips, {@code 7sus4},
 *       {@code add11}, slash chords, and live {@link VoicingValidation} of custom fret grips</li>
 * </ul>
 *
 * <p>Owns the live {@link ChordViewProfileSnapshot} (saved/restored inside Studio Profiles) and
 * pre-solves loaded progressions off-EDT so Beat-1 chord changes incur {@code 0 ms} UI latency.
 */
public final class ChordVoicingService implements AutoCloseable {

    public record ChordIdentity(
            String canonicalKey,
            String displaySymbol,
            Note root,
            ChordType chordType,
            Note slash,
            ChordQualityKind qualityKind,
            int rootSemitone,
            Integer slashSemitone
    ) {
        public boolean hasSeventh() {
            return switch (qualityKind) {
                case DOM7, MAJ7, MIN7, MIN_MAJ7, HALF_DIM7, DIM7, AUG7, SUS7,
                        DOM9, MIN9, MAJ9, ELEVENTH, MIN11, THIRTEENTH -> true;
                default -> false;
            };
        }

        public boolean supportsSusColor() {
            // Any chord with a perfect 5th supports open Sus2 / Sus4 color voicings
            return switch (qualityKind) {
                case DIMINISHED, AUGMENTED, HALF_DIM7, DIM7, AUG7 -> false;
                default -> true;
            };
        }
    }

    public record ConveyorCard(
            int formIndex,
            ActiveChord chord,
            ChordIdentity identity,
            VoicingOption voicing,
            boolean pinned,
            boolean hasPerChordOverride
    ) {
    }

    public record CustomPinResult(boolean ok, String message, VoicingOption option) {
    }

    /**
     * Authoritative snapshot of the currently displayed {@code NOW} chord voicing on the
     * {@code Chords} tab, shared directly with Tab B ({@code Fretboard}) so both tabs
     * never drift or double-solve voicings.
     */
    public record ActiveVoicingState(
            List<ActiveChord> formChords,
            int activeIndex,
            ChordIdentity activeIdentity,
            VoicingOption activeVoicing
    ) {
        public static final ActiveVoicingState EMPTY = new ActiveVoicingState(List.of(), -1, null, null);

        public ActiveVoicingState {
            formChords = formChords == null ? List.of() : List.copyOf(formChords);
        }
    }

    private final Map<String, List<VoicingOption>> solveCache = new ConcurrentHashMap<>();
    private final Map<String, List<EmbellishmentHint>> embellishCache = new ConcurrentHashMap<>();
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> activeVoicingListeners = new CopyOnWriteArrayList<>();
    private final ExecutorService preSolver = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-voicing-solver");
        t.setDaemon(true);
        t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        return t;
    });

    private final AtomicReference<ChordViewProfileSnapshot> snapshot =
            new AtomicReference<>(ChordViewProfileSnapshot.defaults());
    private final AtomicReference<ActiveVoicingState> activeVoicingRef =
            new AtomicReference<>(ActiveVoicingState.EMPTY);
    private volatile HarmonicKeyContext activeKeyContext = HarmonicKeyContext.NONE;
    private volatile boolean closed;

    public ChordVoicingService() {
    }

    public ChordVoicingService(ChordViewProfileSnapshot initial) {
        if (initial != null) {
            this.snapshot.set(initial);
        }
    }

    public void addChangeListener(Runnable listener) {
        if (listener != null) {
            changeListeners.add(listener);
        }
    }

    public void removeChangeListener(Runnable listener) {
        changeListeners.remove(listener);
    }

    public void addActiveVoicingListener(Runnable listener) {
        if (listener != null) {
            activeVoicingListeners.add(listener);
        }
    }

    public void removeActiveVoicingListener(Runnable listener) {
        activeVoicingListeners.remove(listener);
    }

    public ActiveVoicingState activeVoicingState() {
        return activeVoicingRef.get();
    }

    /** Returns the currently active {@code NOW} voicing (honoring pins and auto voice-leading), or {@code null}. */
    public VoicingOption activeVoicing() {
        return activeVoicingRef.get().activeVoicing();
    }

    /** Projects a {@link VoicingOption} into the pure-Java {@link FretboardVoicingShape} for {@code studio-harmonic}. */
    public static FretboardVoicingShape toFretboardShape(VoicingOption option) {
        if (option == null) {
            return null;
        }
        return new FretboardVoicingShape(
                option.frets(),
                option.fretSignature(),
                option.lowFret(),
                option.highFret(),
                option.centerFret(),
                option.openCount()
        );
    }

    public ChordViewProfileSnapshot captureSnapshot() {
        return snapshot.get();
    }

    public void loadSnapshot(ChordViewProfileSnapshot next) {
        ChordViewProfileSnapshot resolved = next == null ? ChordViewProfileSnapshot.defaults() : next;
        snapshot.updateAndGet(cur -> resolved);
        fireChanged();
    }

    public HarmonicKeyContext activeKeyContext() {
        return activeKeyContext;
    }

    public void setHarmonicKeyContext(HarmonicKeyContext context) {
        HarmonicKeyContext next = context == null ? HarmonicKeyContext.NONE : context;
        if (!Objects.equals(this.activeKeyContext, next)) {
            this.activeKeyContext = next;
            this.embellishCache.clear();
            fireChanged();
        }
    }

    public boolean showEmbellishments() {
        return snapshot.get().embellishmentsEnabled();
    }

    public void setShowEmbellishments(boolean show) {
        boolean[] changed = {false};
        snapshot.updateAndGet(cur -> {
            if (cur.embellishmentsEnabled() == show) {
                changed[0] = false;
                return cur;
            }
            changed[0] = true;
            return cur.withShowEmbellishments(show);
        });
        if (changed[0]) {
            fireChanged();
        }
    }

    /** Returns cached playable hammer-on / pull-off / blues-grace embellishments for this voicing. */
    public List<EmbellishmentHint> embellishmentsFor(VoicingOption option, ChordIdentity id, int maxHints) {
        if (option == null || id == null || maxHints <= 0 || !snapshot.get().embellishmentsEnabled()) {
            return List.of();
        }
        HarmonicKeyContext ctx = activeKeyContext;
        String key = ctx.cacheKey() + "|" + id.canonicalKey() + "|" + option.fretSignature() + "|" + maxHints;
        return embellishCache.computeIfAbsent(key,
                k -> VoicingEmbellishmentSolver.solve(option, id, ctx, maxHints));
    }

    public void setGlobals(
            String defaultViewMode,
            String defaultStringSet,
            boolean includeSusOptions,
            String dotLabels,
            boolean autoVoiceLead,
            boolean optionsStripExpanded,
            int conveyorCount
    ) {
        snapshot.updateAndGet(cur -> cur.withGlobals(
                defaultViewMode, defaultStringSet, includeSusOptions,
                dotLabels, autoVoiceLead, optionsStripExpanded, conveyorCount, cur.embellishmentsEnabled()));
        fireChanged();
    }

    public void setGlobals(
            String defaultViewMode,
            String defaultStringSet,
            boolean includeSusOptions,
            String dotLabels,
            boolean autoVoiceLead,
            boolean optionsStripExpanded,
            int conveyorCount,
            boolean showEmbellishments
    ) {
        snapshot.updateAndGet(cur -> cur.withGlobals(
                defaultViewMode, defaultStringSet, includeSusOptions,
                dotLabels, autoVoiceLead, optionsStripExpanded, conveyorCount, showEmbellishments));
        fireChanged();
    }

    public void setOptionsStripExpanded(boolean expanded) {
        boolean[] changed = {false};
        snapshot.updateAndGet(cur -> {
            if (cur.optionsStripExpanded() == expanded) {
                changed[0] = false;
                return cur;
            }
            changed[0] = true;
            return cur.withOptionsStripExpanded(expanded);
        });
        if (changed[0]) {
            fireChanged();
        }
    }

    // --------------------------------------------------- Per-Chord Mutations

    public ChordVoicingConfig configFor(ActiveChord chord) {
        return configFor(resolveIdentity(chord));
    }

    public ChordVoicingConfig configFor(ChordIdentity id) {
        return snapshot.get().configFor(id.canonicalKey());
    }

    public void pinOption(ChordIdentity id, VoicingOption option) {
        if (id == null || option == null) {
            return;
        }
        String key = id.canonicalKey();
        snapshot.updateAndGet(cur -> {
            ChordVoicingConfig next = cur.configFor(key).withPin(option.fretSignature(), option.badge(),
                    option.category() == VoicingOption.Category.CUSTOM);
            return cur.withChordConfig(key, next);
        });
        fireChanged();
    }

    public void unpinChord(ChordIdentity id) {
        if (id == null) {
            return;
        }
        String key = id.canonicalKey();
        snapshot.updateAndGet(cur -> cur.withChordConfig(key, cur.configFor(key).withoutPin()));
        fireChanged();
    }

    public void toggleHideFrets(ChordIdentity id, String fretSignature) {
        if (id == null || fretSignature == null || fretSignature.isBlank()) {
            return;
        }
        String key = id.canonicalKey();
        snapshot.updateAndGet(cur -> cur.withChordConfig(key, cur.configFor(key).withHiddenToggled(fretSignature)));
        fireChanged();
    }

    public void setPerChordOverrides(
            ChordIdentity id,
            String viewModeOverride,
            String stringSetOverride,
            String fretZoneOverride,
            Boolean includeSusOverride
    ) {
        if (id == null) {
            return;
        }
        String key = id.canonicalKey();
        snapshot.updateAndGet(cur -> {
            ChordVoicingConfig next = cur.configFor(key).withOverrides(
                    viewModeOverride, stringSetOverride, fretZoneOverride, includeSusOverride);
            return cur.withChordConfig(key, next);
        });
        fireChanged();
    }

    public void resetChordConfig(ChordIdentity id) {
        if (id == null) {
            return;
        }
        String key = id.canonicalKey();
        snapshot.updateAndGet(cur -> cur.withChordConfig(key, ChordVoicingConfig.empty()));
        fireChanged();
    }

    /** Restores a previous per-chord voicing config (used for 1-click pin undo). */
    public void restoreChordConfig(ChordIdentity id, ChordVoicingConfig previousConfig) {
        if (id == null) {
            return;
        }
        String key = id.canonicalKey();
        ChordVoicingConfig resolved = previousConfig == null ? ChordVoicingConfig.empty() : previousConfig;
        snapshot.updateAndGet(cur -> cur.withChordConfig(key, resolved));
        fireChanged();
    }

    /** Clears all per-chord pins while keeping global view settings intact. */
    public void clearAllPins() {
        boolean[] changed = {false};
        snapshot.updateAndGet(cur -> {
            if (cur.pinnedChordCount() == 0) {
                changed[0] = false;
                return cur;
            }
            Map<String, ChordVoicingConfig> nextMap = new LinkedHashMap<>();
            for (Map.Entry<String, ChordVoicingConfig> e : cur.perChord().entrySet()) {
                ChordVoicingConfig unpinned = e.getValue().withoutPin();
                if (!unpinned.isEmpty()) {
                    nextMap.put(e.getKey(), unpinned);
                }
            }
            changed[0] = true;
            return cur.withPerChord(nextMap);
        });
        if (changed[0]) {
            fireChanged();
        }
    }

    /** Resets all per-chord configs while preserving global toolbar preferences (used on fresh track switch). */
    public void clearPerChordConfigsPreservingGlobals() {
        boolean[] changed = {false};
        snapshot.updateAndGet(cur -> {
            if (cur.perChord().isEmpty()) {
                changed[0] = false;
                return cur;
            }
            changed[0] = true;
            return cur.withPerChord(Map.of());
        });
        if (changed[0]) {
            fireChanged();
        }
    }

    /**
     * Parses and validates a custom guitarist fret string (e.g. {@code "x-x-x-4-5-4"} or {@code "0-2-1-1-0-0"})
     * through {@link VoicingValidation} before pinning it into the active profile.
     */
    public CustomPinResult validateAndPinCustomFrets(
            ChordIdentity id,
            String fretText,
            boolean trustedPhysicalOverride
    ) {
        if (id == null) {
            return new CustomPinResult(false, "No chord selected.", null);
        }
        if (fretText == null || fretText.isBlank()) {
            return new CustomPinResult(false, "Enter 6 dash-separated frets (e.g. x-x-x-4-5-4).", null);
        }
        final Voicing parsed;
        try {
            parsed = Voicing.parse(fretText.strip());
        } catch (IllegalArgumentException ex) {
            return new CustomPinResult(false, "Format error: " + ex.getMessage(), null);
        }
        if (parsed.soundingCount < 2) {
            return new CustomPinResult(false, "Need at least 2 sounding strings.", null);
        }

        // Validate against FULL, SHELL, TRIAD, or SUS specifications (or accept any chord-tone grip when trusted)
        VoicingValidation.PhysicalPolicy policy = trustedPhysicalOverride
                ? VoicingValidation.PhysicalPolicy.TRUSTED_OVERRIDE
                : VoicingValidation.PhysicalPolicy.NORMAL;
        boolean validated = false;
        String lastFailure = "";
        for (VoicingIntent intent : List.of(
                VoicingIntent.FULL, VoicingIntent.COMPACT_CORE, VoicingIntent.SHELL_R37,
                VoicingIntent.TRIAD_ROOT, VoicingIntent.TRIAD_FIRST, VoicingIntent.TRIAD_SECOND)) {
            var optSpec = VoicingSpecification.project(id.rootSemitone(), id.chordType(), id.slashSemitone(), intent);
            if (optSpec.isEmpty()) {
                continue;
            }
            var res = VoicingValidation.validate(parsed, optSpec.get(), null,
                    VoicingConstraints.defaults(), policy, false);
            if (res.accepted()) {
                validated = true;
                break;
            } else if (lastFailure.isEmpty() && res.rejection() != null) {
                lastFailure = res.detail() != null && !res.detail().isBlank()
                        ? res.rejection() + " (" + res.detail() + ")"
                        : res.rejection().toString();
            }
        }
        if (!validated && id.supportsSusColor()) {
            for (ChordType susType : List.of(ChordType.SUS2, ChordType.SUS, ChordType.SEVEN_SUS)) {
                var spec = VoicingSpecification.full(id.rootSemitone(), susType, null);
                var res = VoicingValidation.validate(parsed, spec, null,
                        VoicingConstraints.defaults(), policy, false);
                if (res.accepted()) {
                    validated = true;
                    break;
                }
            }
        }
        if (!validated && !trustedPhysicalOverride) {
            String msg = lastFailure.isEmpty()
                    ? "Grip does not match chord tones or 4-fret span (check 'Allow override' to pin anyway)."
                    : "Validation: " + lastFailure + " (check 'Allow override' to pin anyway).";
            return new CustomPinResult(false, msg, null);
        }

        VoicingOption option = buildOptionFromVoicing(
                id, parsed, VoicingOption.Category.CUSTOM, "full",
                "Custom", "Custom pinned grip (" + parsed + ")", false, false, 0);
        String key = id.canonicalKey();
        snapshot.updateAndGet(cur -> cur.withChordConfig(
                key,
                cur.configFor(key).withPin(parsed.toString(), option.badge(), trustedPhysicalOverride)));
        fireChanged();
        return new CustomPinResult(true, "Pinned custom grip " + parsed, option);
    }

    // --------------------------------------------------- Async Pre-Solving

    /** Pre-solves all distinct chords in a progression off-EDT so Beat-1 switches take < 0.1 ms. */
    public void preSolveAsync(List<ActiveChord> chords) {
        if (closed || chords == null || chords.isEmpty() || preSolver.isShutdown()) {
            return;
        }
        List<ActiveChord> copy = List.copyOf(chords);
        preSolver.execute(() -> {
            if (closed) {
                return;
            }
            for (ActiveChord c : copy) {
                if (closed) {
                    return;
                }
                ChordIdentity id = resolveIdentity(c);
                allSolvedOptions(id);
            }
        });
    }

    // ----------------------------------------------- Live Conveyor & Options

    /**
     * Resolves the live conveyor sequence and atomically publishes the {@code NOW} slot as the
     * authoritative {@link #activeVoicing()} for downstream consumers (e.g. Tab B Fretboard).
     */
    public List<ConveyorCard> updateActiveConveyor(List<ActiveChord> formChords, int activeIndex) {
        List<ConveyorCard> cards = resolveConveyorSequence(formChords, activeIndex);
        ActiveVoicingState next = cards.isEmpty()
                ? ActiveVoicingState.EMPTY
                : new ActiveVoicingState(
                        formChords,
                        cards.get(0).formIndex(),
                        cards.get(0).identity(),
                        cards.get(0).voicing());
        ActiveVoicingState prev = activeVoicingRef.getAndSet(next);
        if (!Objects.equals(prev.activeIdentity(), next.activeIdentity())
                || !Objects.equals(prev.activeVoicing(), next.activeVoicing())) {
            fireActiveVoicingChanged();
        }
        return cards;
    }

    /** Clears the authoritative active voicing when no progression is loaded. */
    public void clearActiveConveyor() {
        ActiveVoicingState prev = activeVoicingRef.getAndSet(ActiveVoicingState.EMPTY);
        if (prev.activeIdentity() != null || prev.activeVoicing() != null) {
            fireActiveVoicingChanged();
        }
    }

    /**
     * Resolves the top right-to-left conveyor sequence ({@code NOW} + upcoming chords).
     * Each chord shows its {@code ★ Pinned} voicing if configured, else the closest
     * auto voice-led voicing from the active mode/string-set (always preserving the
     * actual 7th on 7th chords in {@code Smart Small}).
     */
    public List<ConveyorCard> resolveConveyorSequence(List<ActiveChord> formChords, int activeIndex) {
        if (formChords == null || formChords.isEmpty()) {
            return List.of();
        }
        ChordViewProfileSnapshot snap = snapshot.get();
        int total = formChords.size();
        int safeStart = Math.floorMod(Math.max(0, activeIndex), total);
        int desired = total == 1 ? 1 : Math.min(snap.conveyorCount(), Math.max(2, total));
        // Even on a 2-chord vamp, showing NOW + NEXT + (+2) + (+3) gives clean rhythmic prep
        if (total >= 2) {
            desired = snap.conveyorCount();
        }

        List<ConveyorCard> out = new ArrayList<>(desired);
        Double anchorCenterFret = null;
        for (int step = 0; step < desired; step++) {
            int idx = (safeStart + step) % total;
            ActiveChord chord = formChords.get(idx);
            ChordIdentity id = resolveIdentity(chord);
            ChordVoicingConfig cfg = snap.configFor(id.canonicalKey());
            VoicingOption chosen = resolveSingleConveyorVoicing(snap, id, cfg, anchorCenterFret);
            if (chosen != null) {
                anchorCenterFret = chosen.centerFret();
            }
            boolean hasOverride = !cfg.viewModeOverride().isBlank()
                    || !cfg.stringSetOverride().isBlank()
                    || !cfg.fretZoneOverride().isBlank()
                    || cfg.includeSusOverride() != null;
            out.add(new ConveyorCard(idx, chord, id, chosen, cfg.hasPin(), hasOverride));
        }
        return List.copyOf(out);
    }

    /** Returns filtered voicing options for the bottom strip or per-chord popup. */
    public List<VoicingOption> optionsForChord(
            ChordIdentity id,
            String explicitMode,
            String explicitStringSet,
            String explicitZone,
            Boolean explicitIncludeSus,
            boolean includeHidden
    ) {
        ChordViewProfileSnapshot snap = snapshot.get();
        ChordVoicingConfig cfg = snap.configFor(id.canonicalKey());

        String mode = firstNonBlank(explicitMode, cfg.viewModeOverride(), snap.defaultViewMode());
        String strSet = firstNonBlank(explicitStringSet, cfg.stringSetOverride(), snap.defaultStringSet());
        String zone = firstNonBlank(explicitZone, cfg.fretZoneOverride(), "all");
        boolean includeSus = explicitIncludeSus != null
                ? explicitIncludeSus
                : (cfg.includeSusOverride() != null ? cfg.includeSusOverride() : snap.includeSusOptions());

        List<VoicingOption> all = allSolvedOptions(id);
        List<VoicingOption> filtered = new ArrayList<>();
        VoicingOption pinnedOpt = resolvePinnedOption(id, cfg, all);

        for (VoicingOption opt : all) {
            if (!includeHidden && cfg.hiddenFrets().contains(opt.fretSignature())) {
                continue;
            }
            if (!matchesMode(opt, mode, includeSus)) {
                continue;
            }
            if (!matchesStringSet(opt, strSet)) {
                continue;
            }
            if (!opt.matchesFretZone(zone)) {
                continue;
            }
            filtered.add(opt);
        }

        // Ensure pinned voicing always leads the list so user can see/unpin it immediately
        if (pinnedOpt != null) {
            filtered.removeIf(o -> o.fretSignature().equals(pinnedOpt.fretSignature()));
            filtered.add(0, pinnedOpt);
        }

        // If a tight filter emptied the list, fall back gently to all non-hidden options so the player isn't stranded
        if (filtered.isEmpty() && !includeHidden && explicitMode == null) {
            for (VoicingOption opt : all) {
                if (!cfg.hiddenFrets().contains(opt.fretSignature()) && opt.matchesFretZone(zone)) {
                    filtered.add(opt);
                }
            }
        }
        return List.copyOf(filtered);
    }

    /** Convenience overload applying profile defaults + per-chord overrides for the bottom options row. */
    public List<VoicingOption> optionsForChord(ChordIdentity id, boolean includeHidden) {
        return optionsForChord(id, null, null, null, null, includeHidden);
    }

    private VoicingOption resolveSingleConveyorVoicing(
            ChordViewProfileSnapshot snap,
            ChordIdentity id,
            ChordVoicingConfig cfg,
            Double anchorCenterFret
    ) {
        List<VoicingOption> all = allSolvedOptions(id);
        VoicingOption pinned = resolvePinnedOption(id, cfg, all);
        if (pinned != null) {
            return pinned;
        }
        List<VoicingOption> pool = optionsForChord(id, false);
        if (pool.isEmpty()) {
            pool = all;
        }
        if (pool.isEmpty()) {
            return null;
        }

        // In Smart Small on 7th chords, prioritize actual-7th voicings (Shells & Upper 3-5-7 triads)
        String effMode = firstNonBlank(cfg.viewModeOverride(), snap.defaultViewMode(),
                ChordViewProfileSnapshot.MODE_SMART_SMALL);
        List<VoicingOption> preferred = pool;
        if (ChordViewProfileSnapshot.MODE_SMART_SMALL.equalsIgnoreCase(effMode) && id.hasSeventh()) {
            List<VoicingOption> withSeventh = pool.stream()
                    .filter(o -> o.category() == VoicingOption.Category.SHELL
                            || o.category() == VoicingOption.Category.UPPER_TRIAD)
                    .toList();
            if (!withSeventh.isEmpty()) {
                preferred = withSeventh;
            }
        } else if (ChordViewProfileSnapshot.MODE_SMART_SMALL.equalsIgnoreCase(effMode)) {
            List<VoicingOption> core = pool.stream()
                    .filter(o -> o.category() == VoicingOption.Category.CORE_TRIAD)
                    .toList();
            if (!core.isEmpty()) {
                preferred = core;
            }
        }

        if (snap.autoVoiceLead() && anchorCenterFret != null) {
            double anchor = anchorCenterFret;
            return preferred.stream()
                    .min(Comparator
                            .comparingDouble((VoicingOption o) -> Math.abs(o.centerFret() - anchor))
                            .thenComparingInt(o -> o.slashMatched() ? 0 : 1)
                            .thenComparingDouble(o -> Math.abs(o.centerFret() - 6.0)))
                    .orElse(preferred.get(0));
        }

        // Default unpinned anchor: prefer playable mid-neck pocket (~fret 5) with slash match bonus
        return preferred.stream()
                .min(Comparator
                        .comparingInt((VoicingOption o) -> o.slashMatched() ? 0 : 1)
                        .thenComparingDouble(o -> Math.abs(o.centerFret() - 5.5))
                        .thenComparingInt(o -> -o.solverScore()))
                .orElse(preferred.get(0));
    }

    private VoicingOption resolvePinnedOption(
            ChordIdentity id,
            ChordVoicingConfig cfg,
            List<VoicingOption> allSolved
    ) {
        if (cfg == null || !cfg.hasPin()) {
            return null;
        }
        String target = cfg.pinnedFrets();
        for (VoicingOption opt : allSolved) {
            if (opt.fretSignature().equals(target)) {
                return opt;
            }
        }
        try {
            Voicing custom = Voicing.parse(target);
            String badge = cfg.pinnedLabel().isBlank() ? "Custom" : cfg.pinnedLabel();
            return buildOptionFromVoicing(
                    id, custom, VoicingOption.Category.CUSTOM, "full",
                    badge, "Pinned grip (" + target + ")", false, false, 100);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    // --------------------------------------------------- Dual-Solver Engine

    public List<VoicingOption> allSolvedOptions(ChordIdentity id) {
        return solveCache.computeIfAbsent(id.canonicalKey(), k -> solveFresh(id));
    }

    private List<VoicingOption> solveFresh(ChordIdentity id) {
        Map<String, VoicingOption> byFrets = new LinkedHashMap<>();
        PitchClass rootPc = PitchClass.fromSemitone(id.rootSemitone());
        ChordQuality jamQuality = toJamDeckQuality(id.qualityKind());
        Chord jamChord = new Chord(0, rootPc, "", jamQuality, "I");

        // 1. Shells (R-3-7) for 7th / 6th chords — carries the actual 7th!
        if (id.hasSeventh() || id.qualityKind() == ChordQualityKind.SIXTH
                || id.qualityKind() == ChordQualityKind.MINOR_SIXTH) {
            for (StringSet ss : List.of(StringSet.SHELL_5, StringSet.SHELL_6)) {
                for (TriadShape ts : TriadSolver.solveAll(jamChord, ss)) {
                    VoicingOption opt = fromTriadShape(
                            id, ts, VoicingOption.Category.SHELL, "shells",
                            ss == StringSet.SHELL_6 ? "Shell E-D-G" : "Shell A-D-G",
                            true, false);
                    byFrets.putIfAbsent(opt.fretSignature(), opt);
                }
            }
        }

        // 2. Upper-Structure Rootless Triads (3-5-7) for 7th chords — actual 7th on top strings over MRT3 bass!
        if (id.hasSeventh()) {
            UpperTriadSpec upper = upperTriadFor(id);
            if (upper != null) {
                Chord upperChord = new Chord(0, PitchClass.fromSemitone(upper.rootSemitone()), "", upper.quality(), "I");
                for (StringSet ss : List.of(StringSet.TOP_3, StringSet.MID_3, StringSet.LOW_MID_3)) {
                    for (TriadShape ts : TriadSolver.solveAll(upperChord, ss)) {
                        String badge = "Upper " + upper.label() + " · " + ss.shortLabel();
                        VoicingOption opt = fromTriadShape(
                                id, ts, VoicingOption.Category.UPPER_TRIAD, stringSetKey(ss),
                                badge, true, false);
                        byFrets.putIfAbsent(opt.fretSignature(), opt);
                    }
                }
            }
        }

        // 3. Core Closed Triads (R-3-5) across all 4 string sets (G-B-e, D-G-B, A-D-G, E-A-D)
        if (id.qualityKind() != ChordQualityKind.SUS2 && id.qualityKind() != ChordQualityKind.SUS4) {
            for (StringSet ss : List.of(StringSet.TOP_3, StringSet.MID_3, StringSet.LOW_MID_3, StringSet.BOTTOM_3)) {
                for (TriadShape ts : TriadSolver.solveAll(jamChord, ss)) {
                    boolean slashHit = isSlashMatched(ts, id.slashSemitone());
                    String invTag = shortInversion(ts.inversion());
                    String badge = ss.shortLabel() + " · " + invTag
                            + (slashHit && id.slashSemitone() != null
                                    ? " /" + ActiveChord.pitchName(id.slashSemitone()) : "");
                    VoicingOption opt = fromTriadShape(
                            id, ts, VoicingOption.Category.CORE_TRIAD, stringSetKey(ss),
                            badge, false, slashHit);
                    byFrets.putIfAbsent(opt.fretSignature(), opt);
                }
            }
        }

        // 4. Sus Color Voicings (Sus2 R-2-5 & Sus4 R-4-5 closed triads + 7sus4 grips!)
        if (id.supportsSusColor()) {
            for (ChordQuality susQ : List.of(ChordQuality.SUS2, ChordQuality.SUS4)) {
                String susTag = susQ == ChordQuality.SUS2 ? "Sus2" : "Sus4";
                Chord susChord = new Chord(0, rootPc, "", susQ, "I");
                for (StringSet ss : List.of(StringSet.TOP_3, StringSet.MID_3, StringSet.LOW_MID_3)) {
                    for (TriadShape ts : TriadSolver.solveAll(susChord, ss)) {
                        String badge = susTag + " · " + ss.shortLabel();
                        VoicingOption opt = fromTriadShape(
                                id, ts, VoicingOption.Category.SUS_TRIAD, stringSetKey(ss),
                                badge, false, false);
                        byFrets.putIfAbsent(opt.fretSignature(), opt);
                    }
                }
            }
            if (id.hasSeventh() || id.qualityKind() == ChordQualityKind.SUS4 || id.qualityKind() == ChordQualityKind.SUS7) {
                addSpreadVoicingSolverGrips(byFrets, id, ChordType.SEVEN_SUS, null,
                        VoicingOption.Category.SUS_TRIAD, "7sus4 · ", 4);
            }
        }

        // 5. Full Grips from javabot-jamhunter VoicingSolver (handles add11, m11, 7#9, slash chords, barres)
        addSpreadVoicingSolverGrips(byFrets, id, id.chordType(), id.slashSemitone(),
                VoicingOption.Category.FULL, "", 8);

        return List.copyOf(byFrets.values());
    }

    private void addSpreadVoicingSolverGrips(
            Map<String, VoicingOption> byFrets,
            ChordIdentity id,
            ChordType type,
            Integer slashPc,
            VoicingOption.Category category,
            String badgePrefix,
            int maxGrips
    ) {
        VoicingSpecification spec = VoicingSpecification.full(id.rootSemitone(), type, slashPc);
        List<Voicing> solved = VoicingSolver.solve(
                id.rootSemitone(), type, slashPc, VoicingIntent.FULL, null, VoicingConstraints.defaults());
        Map<Integer, Integer> perFamily = new LinkedHashMap<>();
        int added = 0;
        for (Voicing v : solved) {
            if (added >= maxGrips) {
                break;
            }
            VoicingFacts facts = VoicingFacts.of(v, spec, null);
            int fam = VoicingRegions.family(v, facts);
            int famCount = perFamily.getOrDefault(fam, 0);
            if (famCount >= 2) {
                continue;
            }
            String region = VoicingRegions.label(fam);
            String badge = badgePrefix.isEmpty() ? region : badgePrefix + region;
            VoicingOption opt = buildOptionFromVoicing(
                    id, v, category, "full", badge,
                    id.displaySymbol() + " (" + region + ")",
                    id.hasSeventh(), slashPc != null, v.score);
            if (byFrets.putIfAbsent(opt.fretSignature(), opt) == null) {
                perFamily.put(fam, famCount + 1);
                added++;
            }
        }
    }

    private VoicingOption fromTriadShape(
            ChordIdentity id,
            TriadShape ts,
            VoicingOption.Category category,
            String strSetKey,
            String badge,
            boolean includesSeventh,
            boolean slashMatched
    ) {
        int[] frets = new int[7];
        java.util.Arrays.fill(frets, Voicing.MUTED);
        int[] strings = ts.strings();
        int[] sFrets = ts.frets();
        for (int i = 0; i < strings.length; i++) {
            int voicingString = 6 - strings[i]; // jam-core 0=LowE..5=HighE -> Voicing 6=LowE..1=HighE
            if (voicingString >= 1 && voicingString <= 6) {
                frets[voicingString] = sFrets[i];
            }
        }
        Voicing v = Voicing.of(frets);
        String detail = badge + " (" + ts.topDownSummary() + ")";
        int score = (slashMatched ? 25 : 0) + (includesSeventh ? 10 : 0)
                - (int) Math.round(Math.abs(ts.centerFret() - 6.0));
        return buildOptionFromVoicing(id, v, category, strSetKey, badge, detail, includesSeventh, slashMatched, score);
    }

    private VoicingOption buildOptionFromVoicing(
            ChordIdentity id,
            Voicing v,
            VoicingOption.Category category,
            String strSetKey,
            String badge,
            String detailNote,
            boolean includesSeventh,
            boolean slashMatched,
            int score
    ) {
        Map<Integer, ChordInterval> rolesByPc = ChordFormulas.rolesByPitch(id.rootSemitone(), id.chordType());
        VoicingOption.DotRole[] dotRoles = new VoicingOption.DotRole[7];
        java.util.Arrays.fill(dotRoles, VoicingOption.DotRole.NONE);
        String[] intervals = new String[7];
        String[] notes = new String[7];

        int low = Integer.MAX_VALUE;
        int high = 0;
        double sumFret = 0.0;
        int sounding = 0;
        boolean sawSeventh = includesSeventh;

        for (int s = 1; s <= 6; s++) {
            int fret = v.frets[s];
            if (fret == Voicing.MUTED) {
                continue;
            }
            sounding++;
            sumFret += fret;
            if (fret > 0) {
                low = Math.min(low, fret);
                high = Math.max(high, fret);
            }
            int pc = Fretboard.pitchClassAt(s, fret);
            int semi = Math.floorMod(pc - id.rootSemitone(), 12);
            notes[s] = ActiveChord.pitchName(pc);

            ChordInterval exactRole = rolesByPc.get(pc);
            if (semi == 0) {
                dotRoles[s] = VoicingOption.DotRole.ROOT;
                intervals[s] = "R";
            } else if (semi == 3 || semi == 4) {
                dotRoles[s] = VoicingOption.DotRole.GUIDE;
                intervals[s] = semi == 3 ? "b3" : "3";
            } else if (semi == 10 || semi == 11) {
                dotRoles[s] = VoicingOption.DotRole.GUIDE;
                intervals[s] = semi == 10 ? "b7" : "7";
                sawSeventh = true;
            } else if (semi == 2 || semi == 5) {
                dotRoles[s] = VoicingOption.DotRole.SUS_COLOR;
                if (category == VoicingOption.Category.SUS_TRIAD) {
                    intervals[s] = semi == 2 ? "2" : "4";
                } else if (exactRole == ChordInterval.NINTH) {
                    intervals[s] = "9";
                } else if (exactRole == ChordInterval.ELEVENTH) {
                    intervals[s] = "11";
                } else {
                    intervals[s] = semi == 2 ? "2" : "4";
                }
            } else if (semi == 7) {
                dotRoles[s] = VoicingOption.DotRole.FIFTH;
                intervals[s] = "5";
            } else if (semi == 6) {
                dotRoles[s] = VoicingOption.DotRole.GUIDE;
                intervals[s] = "b5";
            } else if (semi == 8) {
                dotRoles[s] = VoicingOption.DotRole.SUS_COLOR;
                intervals[s] = id.qualityKind() == ChordQualityKind.AUGMENTED ? "#5" : "b6";
            } else if (semi == 9) {
                dotRoles[s] = VoicingOption.DotRole.SUS_COLOR;
                intervals[s] = exactRole == ChordInterval.DIMINISHED_SEVENTH ? "bb7" : "6";
            } else if (semi == 1) {
                dotRoles[s] = VoicingOption.DotRole.SUS_COLOR;
                intervals[s] = "b9";
            }
        }
        int safeLow = low == Integer.MAX_VALUE ? 0 : low;
        double center = sounding == 0 ? 0.0 : sumFret / sounding;

        int barreFrom = 0;
        if (category == VoicingOption.Category.FULL || category == VoicingOption.Category.CUSTOM) {
            VoicingSpecification spec = VoicingSpecification.full(id.rootSemitone(), id.chordType(), id.slashSemitone());
            VoicingFacts facts = VoicingFacts.of(v, spec, null);
            if (facts.feasibleBarre) {
                barreFrom = facts.barreLength;
            }
        } else if (safeLow > 0) {
            // Detect mini-barre on 3-string triads (e.g. G#m x-x-x-4-4-4 or A x-x-2-2-2-x)
            int countAtLow = 0;
            int maxStrAtLow = 0;
            boolean blockedLower = false;
            for (int s = 1; s <= 6; s++) {
                if (v.frets[s] == safeLow) {
                    countAtLow++;
                    maxStrAtLow = Math.max(maxStrAtLow, s);
                } else if (v.frets[s] == 0) {
                    blockedLower = true;
                }
            }
            if (countAtLow >= 3 && !blockedLower && maxStrAtLow == 3 && v.frets[1] == safeLow
                    && v.frets[2] == safeLow && v.frets[3] == safeLow) {
                barreFrom = 3;
            }
        }

        return new VoicingOption(
                v.frets, v.toString(), safeLow, high, center, v.openCount,
                category, strSetKey, badge, detailNote, barreFrom,
                dotRoles, intervals, notes, sawSeventh, slashMatched, score);
    }

    // --------------------------------------------------- Theory & Adapters

    public static ChordIdentity resolveIdentity(ActiveChord chord) {
        Objects.requireNonNull(chord, "chord");
        int rootPc = Math.floorMod(chord.rootSemitone(), 12);
        Note rootNote = Note.values()[rootPc];
        Note slashNote = chord.slashBassSemitone() == null
                ? null : Note.values()[Math.floorMod(chord.slashBassSemitone(), 12)];
        ChordType type = toChordType(chord.quality());

        String sym = chord.symbol();
        if (sym != null && !sym.isBlank()) {
            try {
                ChordSymbols.Parsed parsed = ChordSymbols.parse(sym);
                if (parsed.warning == null && parsed.root.ordinal() == rootPc) {
                    type = parsed.type;
                    if (parsed.slash != null) {
                        slashNote = parsed.slash;
                    }
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        String canonical = ChordSymbols.display(rootNote, type, slashNote);
        String display = (sym == null || sym.isBlank()) ? canonical : sym.strip();
        return new ChordIdentity(
                canonical, display, rootNote, type, slashNote, chord.quality(),
                rootPc, slashNote == null ? null : slashNote.ordinal());
    }

    private record UpperTriadSpec(int rootSemitone, ChordQuality quality, String label) {
    }

    private static UpperTriadSpec upperTriadFor(ChordIdentity id) {
        int r = id.rootSemitone();
        return switch (id.qualityKind()) {
            case MAJ7, MAJ9 -> {
                int third = Math.floorMod(r + 4, 12);
                yield new UpperTriadSpec(third, ChordQuality.MINOR, ActiveChord.pitchName(third) + "m");
            }
            case MIN7, MIN9, MIN11 -> {
                int third = Math.floorMod(r + 3, 12);
                yield new UpperTriadSpec(third, ChordQuality.MAJOR, ActiveChord.pitchName(third));
            }
            case DOM7, DOM9, ELEVENTH, THIRTEENTH -> {
                int third = Math.floorMod(r + 4, 12);
                yield new UpperTriadSpec(third, ChordQuality.DIMINISHED, ActiveChord.pitchName(third) + "dim");
            }
            case HALF_DIM7 -> {
                int third = Math.floorMod(r + 3, 12);
                yield new UpperTriadSpec(third, ChordQuality.MINOR, ActiveChord.pitchName(third) + "m");
            }
            case MIN_MAJ7 -> {
                int third = Math.floorMod(r + 3, 12);
                yield new UpperTriadSpec(third, ChordQuality.AUGMENTED, ActiveChord.pitchName(third) + "aug");
            }
            default -> null;
        };
    }

    private static boolean isSlashMatched(TriadShape ts, Integer slashSemitone) {
        if (slashSemitone == null || ts.strings().length == 0) {
            return false;
        }
        return ts.pitchOnSlot(0).semitone() == Math.floorMod(slashSemitone, 12);
    }

    private static boolean matchesMode(VoicingOption opt, String mode, boolean includeSus) {
        String m = mode == null ? ChordViewProfileSnapshot.MODE_SMART_SMALL : mode.strip().toLowerCase(Locale.ROOT);
        return switch (m) {
            case ChordViewProfileSnapshot.MODE_SMART_SMALL -> switch (opt.category()) {
                case SHELL, UPPER_TRIAD, CORE_TRIAD, CUSTOM -> true;
                case SUS_TRIAD -> includeSus;
                case FULL -> false;
            };
            case ChordViewProfileSnapshot.MODE_CORE_TRIADS ->
                    opt.category() == VoicingOption.Category.CORE_TRIAD
                            || (includeSus && opt.category() == VoicingOption.Category.SUS_TRIAD);
            case ChordViewProfileSnapshot.MODE_UPPER_TRIADS ->
                    opt.category() == VoicingOption.Category.UPPER_TRIAD
                            || opt.category() == VoicingOption.Category.SHELL;
            case ChordViewProfileSnapshot.MODE_SHELLS ->
                    opt.category() == VoicingOption.Category.SHELL;
            case ChordViewProfileSnapshot.MODE_SUS ->
                    opt.category() == VoicingOption.Category.SUS_TRIAD;
            case ChordViewProfileSnapshot.MODE_FULL ->
                    opt.category() == VoicingOption.Category.FULL;
            case ChordViewProfileSnapshot.MODE_ALL ->
                    includeSus || opt.category() != VoicingOption.Category.SUS_TRIAD;
            default -> true;
        };
    }

    private static boolean matchesStringSet(VoicingOption opt, String strSet) {
        if (strSet == null || strSet.isBlank() || ChordViewProfileSnapshot.STRING_SET_ALL.equalsIgnoreCase(strSet)) {
            return true;
        }
        if (opt.category() == VoicingOption.Category.FULL || opt.category() == VoicingOption.Category.CUSTOM) {
            return "full".equalsIgnoreCase(strSet);
        }
        return opt.stringSetKey().equalsIgnoreCase(strSet);
    }

    private static String stringSetKey(StringSet ss) {
        return switch (ss) {
            case TOP_3 -> "top_3";
            case MID_3 -> "mid_3";
            case LOW_MID_3 -> "low_mid_3";
            case BOTTOM_3 -> "bottom_3";
            case SHELL_6, SHELL_5, SHELLS -> "shells";
        };
    }

    private static String shortInversion(Inversion inv) {
        return switch (inv) {
            case ROOT -> "Root";
            case FIRST -> "1st";
            case SECOND -> "2nd";
            case SHELL_7_3 -> "R-7-3";
            case SHELL_3_7 -> "R-3-7";
        };
    }

    private static ChordQuality toJamDeckQuality(ChordQualityKind kind) {
        return switch (kind) {
            case MAJOR -> ChordQuality.MAJOR;
            case MINOR -> ChordQuality.MINOR;
            case DIMINISHED -> ChordQuality.DIMINISHED;
            case AUGMENTED -> ChordQuality.AUGMENTED;
            case SUS2 -> ChordQuality.SUS2;
            case SUS4 -> ChordQuality.SUS4;
            case POWER -> ChordQuality.POWER;
            case SIXTH -> ChordQuality.SIXTH;
            case MINOR_SIXTH -> ChordQuality.MINOR_SIXTH;
            case DOM7 -> ChordQuality.DOM7;
            case MAJ7 -> ChordQuality.MAJ7;
            case MIN7 -> ChordQuality.MIN7;
            case MIN_MAJ7 -> ChordQuality.MIN_MAJ7;
            case HALF_DIM7 -> ChordQuality.HALF_DIM7;
            case DIM7 -> ChordQuality.DIM7;
            case AUG7 -> ChordQuality.AUG7;
            case SUS7 -> ChordQuality.SUS7;
            case DOM9 -> ChordQuality.DOM9;
            case MIN9 -> ChordQuality.MIN9;
            case MAJ9 -> ChordQuality.MAJ9;
            case ADD9, ADD11 -> ChordQuality.ADD9;
            case MINOR_ADD9, MINOR_ADD11 -> ChordQuality.MINOR_ADD9;
            case ELEVENTH -> ChordQuality.ELEVENTH;
            case MIN11 -> ChordQuality.MIN11;
            case THIRTEENTH -> ChordQuality.THIRTEENTH;
        };
    }

    private static ChordType toChordType(ChordQualityKind kind) {
        return switch (kind) {
            case MAJOR -> ChordType.MAJ;
            case MINOR -> ChordType.M;
            case DIMINISHED -> ChordType.O;
            case AUGMENTED -> ChordType.PLUS;
            case SUS2 -> ChordType.SUS2;
            case SUS4 -> ChordType.SUS;
            case POWER -> ChordType.FIVE;
            case SIXTH -> ChordType.SIX;
            case MINOR_SIXTH -> ChordType.M6;
            case DOM7 -> ChordType.SEVEN;
            case MAJ7 -> ChordType.MAJ7;
            case MIN7 -> ChordType.M7;
            case MIN_MAJ7 -> ChordType.MM7;
            case HALF_DIM7 -> ChordType.MD7;
            case DIM7 -> ChordType.O7;
            case AUG7 -> ChordType.PLUS_SEVEN;
            case SUS7 -> ChordType.SEVEN_SUS;
            case DOM9 -> ChordType.NINE;
            case MIN9 -> ChordType.M9;
            case MAJ9 -> ChordType.MAJ9;
            case ADD9 -> ChordType.TWO;
            case MINOR_ADD9 -> ChordType.M2;
            case ADD11 -> ChordType.ADD11;
            case MINOR_ADD11, MIN11 -> ChordType.ELEVEN;
            case ELEVENTH -> ChordType.NINE_SUS;
            case THIRTEENTH -> ChordType.THIRTEEN;
        };
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.strip();
            }
        }
        return "";
    }

    private void fireChanged() {
        // Re-resolve active voicing BEFORE notifying listeners using a CAS loop so a concurrent
        // updateActiveConveyor can never be silently overwritten by a stale refresh snapshot.
        boolean activeChanged = false;
        while (true) {
            ActiveVoicingState cur = activeVoicingRef.get();
            if (cur.formChords().isEmpty() || cur.activeIndex() < 0) {
                break;
            }
            List<ConveyorCard> refreshed = resolveConveyorSequence(cur.formChords(), cur.activeIndex());
            ActiveVoicingState next = refreshed.isEmpty()
                    ? ActiveVoicingState.EMPTY
                    : new ActiveVoicingState(
                            cur.formChords(),
                            refreshed.get(0).formIndex(),
                            refreshed.get(0).identity(),
                            refreshed.get(0).voicing());
            if (activeVoicingRef.compareAndSet(cur, next)) {
                activeChanged = !Objects.equals(cur.activeIdentity(), next.activeIdentity())
                        || !Objects.equals(cur.activeVoicing(), next.activeVoicing());
                break;
            }
        }
        for (Runnable r : changeListeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
        if (activeChanged) {
            fireActiveVoicingChanged();
        }
    }

    private void fireActiveVoicingChanged() {
        for (Runnable r : activeVoicingListeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        preSolver.shutdownNow();
    }
}
