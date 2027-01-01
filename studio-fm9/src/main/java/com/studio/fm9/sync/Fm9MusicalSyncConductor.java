package com.studio.fm9.sync;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.LiveParamWrite;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.sysex.Fm9TaperLaws;
import com.studio.fm9.sync.Fm9MusicalMath.FilterCombTarget;
import com.studio.fm9.sync.Fm9MusicalMath.MultitapSyncEngine;
import com.studio.fm9.sync.Fm9MusicalMath.MultitapTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalMath.PeqHarmonicTarget;
import com.studio.fm9.sync.Fm9MusicalMath.PitchTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ResonatorManualTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ResonatorTarget;
import com.studio.fm9.sync.Fm9MusicalMath.RingModTarget;
import com.studio.fm9.sync.Fm9MusicalMath.SynthTarget;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.PitchSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.ResonatorSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.SynthSyncMode;

/**
 * Automatic Track Key, Mode &amp; Live Chord → Fractal FM9 Musical Sync Conductor
 * running alongside {@link com.studio.fm9.Fm9TempoSyncConductor} ({@code Sync BPM}).
 *
 * <p>Syncs on-grid {@code PITCH} (Dual/Quad Diatonic, Quad Diatonic Delay, Arpeggiator, Custom Shifter),
 * {@code RESONATOR} ({@code CHORDAL}), and {@code SYNTH} ({@code ENV ONLY} / {@code OFF}) blocks via
 * {@link Fm9RigApi#sendLiveParamsFast(int, List)} — preserving {@code Undo} and {@code A/B} snapshots
 * 100%, pausing cleanly while the workbench is busy or reviewing a staged plan, and respecting all
 * modifier-driven PIDs, Resonator negative-feedback polarity, and rapid-chord ({@code < 2.0} beats) guards.
 */
public final class Fm9MusicalSyncConductor implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9MusicalSyncConductor.class);
    public static final long DEFAULT_DEBOUNCE_MILLIS = 35L;

    /** Immutable per-block status row rendered in Tab 5's Sync FX Profiles panel. */
    public record BlockSyncStatus(
            String family,
            int instance,
            boolean presentOnGrid,
            boolean bypassed,
            String subtypeOrMode,
            String lastSyncedSummary,
            String skipReason
    ) {
    }

    /** Immutable snapshot broadcast to UI pills and panels whenever sync state changes. */
    public record SyncStatusSnapshot(
            boolean enabled,
            String headerBadgeText,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            boolean manualOverride,
            Fm9MusicalSyncConfig config,
            List<BlockSyncStatus> blockStatuses
    ) {
        public SyncStatusSnapshot {
            headerBadgeText = headerBadgeText == null ? "Sync Key" : headerBadgeText;
            blockStatuses = blockStatuses == null ? List.of() : List.copyOf(blockStatuses);
        }
    }

    /** Lightweight cached hardware metadata for one on-grid musical-sync-capable block. */
    private record TrackedBlock(
            int effectId,
            String family,
            int instance,
            boolean bypassed,
            int channelIndex,
            String activeSubtype,
            boolean resonatorNegativeFeedback,
            boolean[] synthVoiceSyncable,
            int[] synthShifts,
            MultitapSyncEngine multitapEngine,
            boolean multitapCombNegativeFeedback,
            boolean auxSyncable,
            double ringModFineMultiplier,
            Set<Integer> modifierDrivenPids
    ) {
    }

    private final Fm9ToneService bridge;
    private final StudioEventBus bus;
    private final Supplier<JamSectionSummary> activeSectionSupplier;
    private final long debounceMillis;
    private final ScheduledExecutorService worker;
    private final List<AutoCloseable> subscriptions;
    private final List<Consumer<SyncStatusSnapshot>> syncListeners = new CopyOnWriteArrayList<>();

    private final Object lock = new Object();
    private volatile BooleanSupplier pausedSupplier = () -> false;
    private Fm9MusicalSyncConfig config;
    private ParsedKeyMode trackKeyMode;
    private ParsedKeyMode manualOverrideKeyMode;
    private ActiveChord liveChord;
    private int lastRigPreset = -1;
    private int lastRigScene = -1;
    private List<TrackedBlock> trackedBlocks = List.of();
    /** Deduplication map: {@code effectId + ":" + pid -> quantized wire signature}. */
    private final Map<String, Long> lastSentByBlockPid = new HashMap<>();
    private final Map<Integer, String> lastSyncedSummaryByEid = new LinkedHashMap<>();
    private boolean pendingFlushAfterPause = false;
    private boolean pendingChordOnly = false;
    private long nextSyncSeq = 0L;
    private long queuedFullSeq = -1L;
    private ScheduledFuture<?> pendingTask;
    private volatile boolean closed;

    public Fm9MusicalSyncConductor(
            Fm9ToneService bridge,
            StudioEventBus bus,
            Supplier<JamSectionSummary> activeSectionSupplier,
            Fm9MusicalSyncConfig initialConfig
    ) {
        this(bridge, bus, activeSectionSupplier, initialConfig, DEFAULT_DEBOUNCE_MILLIS);
    }

    public Fm9MusicalSyncConductor(
            Fm9ToneService bridge,
            StudioEventBus bus,
            Supplier<JamSectionSummary> activeSectionSupplier,
            Fm9MusicalSyncConfig initialConfig,
            long debounceMillis
    ) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.bus = bus;
        this.activeSectionSupplier = activeSectionSupplier != null ? activeSectionSupplier : () -> null;
        this.config = initialConfig != null ? initialConfig : Fm9MusicalSyncConfig.defaults();
        this.debounceMillis = Math.max(0L, debounceMillis);
        this.worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "fm9-musical-sync");
            t.setDaemon(true);
            return t;
        });

        // Seed initial section context if a track is already loaded
        JamSectionSummary initialSec = this.activeSectionSupplier.get();
        if (initialSec != null) {
            this.trackKeyMode = Fm9MusicalMath.parseKeyAndMode(initialSec.keyLabel(), initialSec.modeLabel());
        }

        if (bus != null) {
            this.subscriptions = List.of(
                    bus.subscribe(StudioEvent.ArrangementLoadedEvent.class, DeliveryMode.SYNC, this::onArrangementLoaded),
                    bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, this::onSectionChanged),
                    bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, this::onChordChanged),
                    bus.subscribe(StudioEvent.KeyContextChangedEvent.class, DeliveryMode.SYNC, this::onKeyContextChanged),
                    bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.SYNC, this::onHarmonicEngineChanged)
            );
        } else {
            this.subscriptions = List.of();
        }
    }

    /** Configures the pause predicate (wired by {@code Fm9WorkbenchController} to {@code isBusy() || isPlanStaged()}). */
    public void setPausedSupplier(BooleanSupplier pausedSupplier) {
        this.pausedSupplier = pausedSupplier != null ? pausedSupplier : () -> false;
    }

    public void addSyncListener(Consumer<SyncStatusSnapshot> listener) {
        if (listener != null) {
            syncListeners.add(listener);
        }
    }

    public void removeSyncListener(Consumer<SyncStatusSnapshot> listener) {
        syncListeners.remove(listener);
    }

    public Fm9MusicalSyncConfig config() {
        synchronized (lock) {
            return config;
        }
    }

    public boolean isEnabled() {
        synchronized (lock) {
            return config.enabled();
        }
    }

    public void setEnabled(boolean enabled) {
        setConfig(config().withEnabled(enabled));
    }

    public void setConfig(Fm9MusicalSyncConfig nextConfig) {
        if (nextConfig == null || closed) {
            return;
        }
        boolean shouldPush;
        synchronized (lock) {
            boolean modeChanged = !nextConfig.equals(this.config);
            this.config = nextConfig;
            if (modeChanged) {
                lastSentByBlockPid.clear();
            }
            shouldPush = nextConfig.enabled() && modeChanged;
        }
        notifyListeners();
        if (shouldPush) {
            scheduleSync(true, false);
        }
    }

    /** Sets an interactive manual Key/Mode override (and optional test chord) &amp; broadcasts {@code KeyContextChangedEvent}. */
    public void setManualOverride(String keyLabel, String modeLabel, ActiveChord optionalTestChord, boolean publishEvent) {
        ParsedKeyMode parsed = Fm9MusicalMath.parseKeyAndMode(keyLabel, modeLabel);
        synchronized (lock) {
            this.manualOverrideKeyMode = parsed;
            this.liveChord = optionalTestChord;
            lastSentByBlockPid.clear();
        }
        if (publishEvent && bus != null) {
            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    parsed != null ? parsed.keyDisplay() : "",
                    parsed != null ? parsed.pitchScaleOption() : "",
                    HarmonicSource.CHORDPULSE_LLM,
                    parsed != null,
                    System.nanoTime()));
        }
        notifyListeners();
        scheduleSync(true, false);
    }

    /** Triggers a manual test chord audition (e.g. I, IV, V7, vi, bVII buttons in Tab 5). */
    public void triggerAuditionChord(ActiveChord chord) {
        if (chord == null || closed) {
            return;
        }
        synchronized (lock) {
            this.liveChord = chord;
        }
        notifyListeners();
        scheduleSync(true, false);
    }

    /** Clears manual override and returns cleanly to active track/section context. */
    public void clearManualOverride(boolean publishEvent) {
        synchronized (lock) {
            this.manualOverrideKeyMode = null;
            lastSentByBlockPid.clear();
        }
        if (publishEvent && bus != null) {
            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    "", "", HarmonicSource.CHORDPULSE_LLM, false, System.nanoTime()));
        }
        notifyListeners();
        scheduleSync(true, false);
    }

    /** Called by {@code Fm9WorkbenchController} whenever a fresh {@link FullRigSnapshot} lands from the FM9. */
    public void onRigSnapshotUpdated(FullRigSnapshot snapshot) {
        if (closed) {
            return;
        }
        boolean shouldPush = false;
        synchronized (lock) {
            if (snapshot == null || !snapshot.connected()) {
                this.trackedBlocks = List.of();
                this.lastSentByBlockPid.clear();
                this.lastSyncedSummaryByEid.clear();
            } else {
                boolean contextSwitched = snapshot.presetNumber() != this.lastRigPreset
                        || snapshot.activeScene() != this.lastRigScene;
                this.lastRigPreset = snapshot.presetNumber();
                this.lastRigScene = snapshot.activeScene();

                List<TrackedBlock> nextTracked = extractTrackedBlocks(snapshot);
                if (contextSwitched || blockTopologyOrChannelsChanged(this.trackedBlocks, nextTracked)) {
                    this.lastSentByBlockPid.clear();
                    shouldPush = this.config.enabled() && !nextTracked.isEmpty();
                } else if (this.pendingFlushAfterPause && this.config.enabled() && !nextTracked.isEmpty()) {
                    shouldPush = true;
                }
                this.trackedBlocks = nextTracked;
            }
        }
        notifyListeners();
        if (shouldPush) {
            scheduleSync(true, false);
        }
    }

    /** Clears dedup cache and pushes a full sync (e.g. after Undo, A/B swap, plan apply, or reconnect). */
    public void resyncAll() {
        if (closed) {
            return;
        }
        boolean shouldPush;
        synchronized (lock) {
            lastSentByBlockPid.clear();
            shouldPush = config.enabled() && !trackedBlocks.isEmpty();
        }
        if (shouldPush) {
            scheduleSync(true, false);
        }
    }

    /** Called when FM9 transitions unplugged -> connected. */
    public void onFm9Reconnected() {
        resyncAll();
    }

    /** Called by {@code Fm9WorkbenchController} once busy clears or a staged plan is confirmed/discarded. */
    public void onPauseReleased() {
        boolean flush;
        boolean chordOnly;
        synchronized (lock) {
            flush = pendingFlushAfterPause && config.enabled() && !trackedBlocks.isEmpty();
            chordOnly = pendingChordOnly;
        }
        if (flush && !pausedSupplier.getAsBoolean()) {
            scheduleSync(true, chordOnly);
        }
    }

    /** Computes exact live musical-sync writes for a block (reused by Tier 0/1/2 {@code Fm9FxProfileRouter}). */
    public List<LiveParamWrite> computeLiveWritesForBlock(RigBlockSnapshot block) {
        if (block == null) {
            return List.of();
        }
        TrackedBlock tb = toTrackedBlock(block);
        if (tb == null) {
            return List.of();
        }
        ParsedKeyMode keyMode;
        ActiveChord chord;
        Fm9MusicalSyncConfig cfg;
        synchronized (lock) {
            keyMode = effectiveKeyModeLocked();
            chord = this.liveChord;
            cfg = this.config;
        }
        List<LiveParamWrite> writes = new ArrayList<>();
        buildWritesForTrackedBlock(tb, keyMode, chord, cfg, false, writes, new StringBuilder());
        return List.copyOf(writes);
    }

    /** Returns the currently active {@link ParsedKeyMode} (manual override > track key > chord-inferred). */
    public ParsedKeyMode activeKeyMode() {
        synchronized (lock) {
            return effectiveKeyModeLocked();
        }
    }

    public ActiveChord activeChord() {
        synchronized (lock) {
            return liveChord;
        }
    }

    /**
     * True when {@code Fm9MusicalSyncConductor} is enabled and actively owns pitch/frequency
     * control of {@code (effectId, pid)} so {@code Fm9ParameterArbitrator} and Type-II Long Arcs
     * never fight live chord-synced Comb/Band/Ring/PEQ/Pitch/Resonator/Synth parameters.
     */
    public boolean isBlockPidOwned(int effectId, int pid) {
        synchronized (lock) {
            if (!config.enabled()) {
                return false;
            }
            for (TrackedBlock tb : trackedBlocks) {
                if (tb.effectId() != effectId) {
                    continue;
                }
                return switch (tb.family()) {
                    case "FILTER" -> tb.auxSyncable()
                            && config.auxMode() != ResonatorSyncMode.OFF
                            && (pid == Fm9MusicalMath.PID_FILTER_COMBTIME || pid == 1);
                    case "MULTITAP" -> tb.multitapEngine() != MultitapSyncEngine.NONE
                            && config.multitapMode() != ResonatorSyncMode.OFF
                            && (pid == 107
                                    || (pid >= Fm9MusicalMath.PID_MULTITAP_FREQ1 && pid <= Fm9MusicalMath.PID_MULTITAP_FREQ4)
                                    || (pid >= Fm9MusicalMath.PID_MULTITAP_COMBTIME1 && pid <= Fm9MusicalMath.PID_MULTITAP_COMBTIME4)
                                    || (pid >= Fm9MusicalMath.PID_MULTITAP_RINGFREQ1 && pid <= Fm9MusicalMath.PID_MULTITAP_RINGFREQ4));
                    case "PEQ" -> tb.auxSyncable()
                            && config.auxMode() != ResonatorSyncMode.OFF
                            && pid >= Fm9MusicalMath.PID_PEQ_FREQ1 && pid <= Fm9MusicalMath.PID_PEQ_FREQ5;
                    case "RINGMOD" -> tb.auxSyncable()
                            && config.auxMode() != ResonatorSyncMode.OFF
                            && pid == Fm9MusicalMath.PID_RINGMOD_COARSE;
                    case "PITCH" -> config.pitchMode() != PitchSyncMode.OFF
                            && (pid == Fm9MusicalMath.PID_PITCH_KEY || pid == Fm9MusicalMath.PID_PITCH_SCALE);
                    case "RESONATOR" -> config.resonatorMode() != ResonatorSyncMode.OFF
                            && (pid == Fm9MusicalMath.PID_RESONATOR_FREQ
                                    || pid == Fm9MusicalMath.PID_RESONATOR_CHORD
                                    || (pid >= Fm9MusicalMath.PID_RESONATOR_FREQ1 && pid <= Fm9MusicalMath.PID_RESONATOR_FREQ4));
                    case "SYNTH" -> config.synthMode() != SynthSyncMode.OFF
                            && (pid == Fm9MusicalMath.PID_SYNTH_FREQ1
                                    || pid == Fm9MusicalMath.PID_SYNTH_FREQ2
                                    || pid == Fm9MusicalMath.PID_SYNTH_FREQ3);
                    default -> false;
                };
            }
            return false;
        }
    }

    public SyncStatusSnapshot statusSnapshot() {
        synchronized (lock) {
            ParsedKeyMode keyMode = effectiveKeyModeLocked();
            boolean manual = manualOverrideKeyMode != null;
            String badge = buildHeaderBadgeLocked(keyMode);
            List<BlockSyncStatus> rows = buildBlockStatusesLocked(keyMode);
            return new SyncStatusSnapshot(
                    config.enabled(),
                    badge,
                    keyMode,
                    liveChord,
                    manual,
                    config,
                    rows
            );
        }
    }

    // ------------------------------------------------------------------
    // Event Bus Handlers
    // ------------------------------------------------------------------

    private void onArrangementLoaded(StudioEvent.ArrangementLoadedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ParsedKeyMode parsed = null;
        if (ev.sections() != null && !ev.sections().isEmpty()) {
            int idx = Math.clamp(ev.activeSectionIndex(), 0, ev.sections().size() - 1);
            JamSectionSummary sec = ev.sections().get(idx);
            parsed = Fm9MusicalMath.parseKeyAndMode(sec.keyLabel(), sec.modeLabel());
        }
        synchronized (lock) {
            this.trackKeyMode = parsed;
            this.manualOverrideKeyMode = null; // new arrangement resets prior manual override
            this.liveChord = null;
        }
        notifyListeners();
        scheduleSync(false, false);
    }

    private void onSectionChanged(StudioEvent.SectionChangedEvent ev) {
        if (closed || ev == null || ev.activeSection() == null) {
            return;
        }
        ParsedKeyMode parsed = Fm9MusicalMath.parseKeyAndMode(
                ev.activeSection().keyLabel(), ev.activeSection().modeLabel());
        synchronized (lock) {
            this.trackKeyMode = parsed;
        }
        notifyListeners();
        scheduleSync(false, false);
    }

    private void onChordChanged(StudioEvent.ChordChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        synchronized (lock) {
            this.liveChord = ev.current();
        }
        notifyListeners();
        scheduleSync(false, true);
    }

    private void onKeyContextChanged(StudioEvent.KeyContextChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ParsedKeyMode parsed = ev.keyLabel().isBlank()
                ? null
                : Fm9MusicalMath.parseKeyAndMode(ev.keyLabel(), ev.modeLabel());
        boolean changed;
        synchronized (lock) {
            if (ev.manualOverride()) {
                changed = !Objects.equals(this.manualOverrideKeyMode, parsed);
                this.manualOverrideKeyMode = parsed;
                if (changed) {
                    this.liveChord = null;
                }
            } else if (ev.keyLabel().isBlank()) {
                changed = this.manualOverrideKeyMode != null;
                this.manualOverrideKeyMode = null;
            } else {
                changed = !Objects.equals(this.trackKeyMode, parsed);
                this.trackKeyMode = parsed;
            }
            if (changed) {
                lastSentByBlockPid.clear();
            }
        }
        if (changed) {
            notifyListeners();
            scheduleSync(true, false);
        }
    }

    private void onHarmonicEngineChanged(StudioEvent.HarmonicEngineChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        JamSectionSummary sec = activeSectionSupplier.get();
        ParsedKeyMode parsed = sec != null
                ? Fm9MusicalMath.parseKeyAndMode(sec.keyLabel(), sec.modeLabel())
                : null;
        synchronized (lock) {
            this.liveChord = null;
            if (parsed != null) {
                this.trackKeyMode = parsed;
            }
            lastSentByBlockPid.clear();
        }
        notifyListeners();
        scheduleSync(false, false);
    }

    // ------------------------------------------------------------------
    // Debounced Off-EDT Transmission Engine
    // ------------------------------------------------------------------

    private void markPendingAfterPauseLocked(boolean chordOnly) {
        boolean was = pendingFlushAfterPause;
        pendingFlushAfterPause = true;
        pendingChordOnly = chordOnly && (!was || pendingChordOnly);
    }

    private void scheduleSync(boolean immediate, boolean chordOnly) {
        if (closed) {
            return;
        }
        synchronized (lock) {
            if (!config.enabled()) {
                return;
            }
            if (pausedSupplier.getAsBoolean()) {
                // Coalesce while busy / reviewing staged plan; zero MIDI frames sent while paused!
                markPendingAfterPauseLocked(chordOnly);
                return;
            }
            boolean owesFull = (pendingFlushAfterPause && !pendingChordOnly) || queuedFullSeq >= 0L;
            boolean effectiveChordOnly = chordOnly && !owesFull;
            pendingFlushAfterPause = false;
            pendingChordOnly = false;
            if (pendingTask != null) {
                pendingTask.cancel(false);
                pendingTask = null;
            }
            long seq = ++nextSyncSeq;
            queuedFullSeq = effectiveChordOnly ? -1L : seq;
            long delay = immediate ? 0L : debounceMillis;
            pendingTask = worker.schedule(() -> transmitLatest(effectiveChordOnly, seq), delay, TimeUnit.MILLISECONDS);
        }
    }

    private void transmitLatest(boolean chordOnly, long seq) {
        if (closed) {
            return;
        }
        synchronized (lock) {
            if (queuedFullSeq == seq) {
                queuedFullSeq = -1L;
            }
        }
        if (pausedSupplier.getAsBoolean()) {
            synchronized (lock) {
                markPendingAfterPauseLocked(chordOnly);
            }
            return;
        }

        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        Fm9RigApi api = apiOpt.get();

        Fm9MusicalSyncConfig cfg;
        ParsedKeyMode keyMode;
        ActiveChord chord;
        List<TrackedBlock> targets;
        synchronized (lock) {
            if (!config.enabled() || trackedBlocks.isEmpty()) {
                return;
            }
            cfg = this.config;
            keyMode = effectiveKeyModeLocked();
            chord = this.liveChord;
            targets = List.copyOf(this.trackedBlocks);
        }

        if (keyMode == null && chord == null) {
            return;
        }

        boolean anySent = false;
        for (TrackedBlock tb : targets) {
            if (closed) {
                return;
            }
            if (pausedSupplier.getAsBoolean()) {
                synchronized (lock) {
                    markPendingAfterPauseLocked(chordOnly);
                }
                break;
            }
            // Policy: live chord ticks skip bypassed blocks; song/section key loads sync even bypassed blocks
            // so engaging a pre-staged block via Tier 0 lands immediately in key!
            if (chordOnly && tb.bypassed()) {
                continue;
            }
            List<LiveParamWrite> candidate = new ArrayList<>();
            StringBuilder summary = new StringBuilder();
            buildWritesForTrackedBlock(tb, keyMode, chord, cfg, chordOnly, candidate, summary);
            if (candidate.isEmpty()) {
                continue;
            }

            List<LiveParamWrite> deduped = new ArrayList<>();
            synchronized (lock) {
                for (LiveParamWrite w : candidate) {
                    long sig = wireSignature(tb.family(), w);
                    String k = tb.effectId() + ":" + w.pid();
                    Long prev = lastSentByBlockPid.get(k);
                    if (prev == null || prev.longValue() != sig) {
                        deduped.add(w);
                    }
                }
            }
            if (deduped.isEmpty()) {
                continue;
            }

            if (api.sendLiveParamsFast(tb.effectId(), deduped)) {
                anySent = true;
                synchronized (lock) {
                    for (LiveParamWrite w : deduped) {
                        lastSentByBlockPid.put(tb.effectId() + ":" + w.pid(), wireSignature(tb.family(), w));
                    }
                    if (!summary.isEmpty()) {
                        lastSyncedSummaryByEid.put(tb.effectId(), summary.toString());
                    }
                }
                LOG.debug("Musical Sync -> {} {} (eid={}): {}", tb.family(), tb.instance(), tb.effectId(), summary);
            }
        }

        if (anySent) {
            notifyListeners();
        }
    }

    private static void buildWritesForTrackedBlock(
            TrackedBlock tb,
            ParsedKeyMode keyMode,
            ActiveChord chord,
            Fm9MusicalSyncConfig cfg,
            boolean chordOnly,
            List<LiveParamWrite> outWrites,
            StringBuilder summaryOut
    ) {
        switch (tb.family()) {
            case "PITCH" -> {
                if (cfg.pitchMode() == PitchSyncMode.OFF) {
                    return;
                }
                if (chordOnly && cfg.pitchMode() == PitchSyncMode.SONG_KEY) {
                    return;
                }
                boolean full = Fm9MusicalMath.isPitchSubtypeFullSync(tb.activeSubtype());
                boolean keyOnly = Fm9MusicalMath.isPitchSubtypeKeyOnly(tb.activeSubtype());
                if (!full && !keyOnly) {
                    return;
                }
                PitchTarget target = Fm9MusicalMath.resolvePitchTarget(keyMode, chord, cfg.pitchMode());
                if (target == null) {
                    return;
                }
                if (!tb.modifierDrivenPids().contains(Fm9MusicalMath.PID_PITCH_KEY)) {
                    outWrites.add(LiveParamWrite.discrete(Fm9MusicalMath.PID_PITCH_KEY, target.keyOrdinal()));
                }
                if (full && !tb.modifierDrivenPids().contains(Fm9MusicalMath.PID_PITCH_SCALE)) {
                    outWrites.add(LiveParamWrite.discrete(Fm9MusicalMath.PID_PITCH_SCALE, target.scaleOrdinal()));
                }
                if (!outWrites.isEmpty()) {
                    summaryOut.append(target.borrowedShift() ? "Borrowed → " : "")
                            .append("Key ").append(target.keyLabel());
                    if (full) {
                        summaryOut.append(" · ").append(target.scaleLabel());
                    }
                }
            }
            case "RESONATOR" -> {
                if (cfg.resonatorMode() == ResonatorSyncMode.OFF) {
                    return;
                }
                if (chordOnly && cfg.resonatorMode() == ResonatorSyncMode.SONG_KEY) {
                    return;
                }
                if ("MANUAL".equalsIgnoreCase(tb.activeSubtype())) {
                    ResonatorManualTarget target = Fm9MusicalMath.resolveResonatorManualTarget(
                            keyMode, chord, cfg.resonatorMode(), cfg.resonatorRegister(),
                            tb.resonatorNegativeFeedback(), cfg.resonatorSkipShortChords());
                    if (target == null) {
                        return;
                    }
                    int[] pids = {
                            Fm9MusicalMath.PID_RESONATOR_FREQ1, Fm9MusicalMath.PID_RESONATOR_FREQ2,
                            Fm9MusicalMath.PID_RESONATOR_FREQ3, Fm9MusicalMath.PID_RESONATOR_FREQ4
                    };
                    double[] hz = { target.freq1Hz(), target.freq2Hz(), target.freq3Hz(), target.freq4Hz() };
                    for (int i = 0; i < 4; i++) {
                        if (!tb.modifierDrivenPids().contains(pids[i])) {
                            outWrites.add(LiveParamWrite.continuous(pids[i], hz[i]));
                        }
                    }
                    if (!outWrites.isEmpty()) {
                        summaryOut.append(target.summaryLabel());
                    }
                    return;
                }
                if (!"CHORDAL".equalsIgnoreCase(tb.activeSubtype())) {
                    return;
                }
                ResonatorTarget target = Fm9MusicalMath.resolveResonatorTarget(
                        keyMode, chord, cfg.resonatorMode(), cfg.resonatorRegister(),
                        tb.resonatorNegativeFeedback(), cfg.resonatorSkipShortChords());
                if (target == null) {
                    return;
                }
                if (!tb.modifierDrivenPids().contains(Fm9MusicalMath.PID_RESONATOR_FREQ)) {
                    outWrites.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RESONATOR_FREQ, target.freqHz()));
                }
                if (!tb.modifierDrivenPids().contains(Fm9MusicalMath.PID_RESONATOR_CHORD)) {
                    outWrites.add(LiveParamWrite.discrete(Fm9MusicalMath.PID_RESONATOR_CHORD, target.chordOrdinal()));
                }
                if (!outWrites.isEmpty()) {
                    summaryOut.append(String.format(Locale.ROOT, "%.1f Hz · %s",
                            target.freqHz(), target.chordLabel()));
                    if (tb.resonatorNegativeFeedback()) {
                        summaryOut.append(" (2× -fdbk)");
                    }
                }
            }
            case "SYNTH" -> {
                if (cfg.synthMode() == SynthSyncMode.OFF) {
                    return;
                }
                if (chordOnly && !cfg.synthMode().followsChords()) {
                    return;
                }
                SynthTarget target = Fm9MusicalMath.resolveSynthTarget(
                        keyMode, chord, cfg.synthMode(), cfg.synthRegister());
                if (target == null) {
                    return;
                }
                int[] pids = {
                        Fm9MusicalMath.PID_SYNTH_FREQ1,
                        Fm9MusicalMath.PID_SYNTH_FREQ2,
                        Fm9MusicalMath.PID_SYNTH_FREQ3
                };
                double[] hz = { target.freq1Hz(), target.freq2Hz(), target.freq3Hz() };
                double[] minHz = {
                        Fm9MusicalMath.SYNTH_FREQ12_MIN_HZ,
                        Fm9MusicalMath.SYNTH_FREQ12_MIN_HZ,
                        Fm9MusicalMath.SYNTH_FREQ3_MIN_HZ
                };
                double[] maxHz = {
                        Fm9MusicalMath.SYNTH_FREQ12_MAX_HZ,
                        Fm9MusicalMath.SYNTH_FREQ12_MAX_HZ,
                        Fm9MusicalMath.SYNTH_FREQ3_MAX_HZ
                };
                List<String> syncedHzLabels = new ArrayList<>(3);
                for (int i = 0; i < 3; i++) {
                    if (tb.synthVoiceSyncable()[i] && !tb.modifierDrivenPids().contains(pids[i])) {
                        double wireHz = Fm9MusicalMath.compensateSynthShift(
                                hz[i], tb.synthShifts()[i], minHz[i], maxHz[i]);
                        outWrites.add(LiveParamWrite.continuous(pids[i], wireHz));
                        syncedHzLabels.add(String.format(Locale.ROOT, "%.0f", hz[i]));
                    }
                }
                if (!syncedHzLabels.isEmpty()) {
                    summaryOut.append(String.join(" / ", syncedHzLabels)).append(" Hz");
                }
            }
            case "MULTITAP" -> {
                if (cfg.multitapMode() == ResonatorSyncMode.OFF
                        || tb.multitapEngine() == MultitapSyncEngine.NONE) {
                    return;
                }
                if (chordOnly && cfg.multitapMode() == ResonatorSyncMode.SONG_KEY) {
                    return;
                }
                MultitapTarget target = Fm9MusicalMath.resolveMultitapTarget(
                        keyMode, chord, cfg.multitapMode(), tb.multitapEngine(),
                        cfg.resonatorRegister(), tb.multitapCombNegativeFeedback(),
                        cfg.resonatorSkipShortChords());
                if (target == null) {
                    return;
                }
                int[] pids = switch (target.engine()) {
                    case COMB_TIME -> new int[] {
                            Fm9MusicalMath.PID_MULTITAP_COMBTIME1, Fm9MusicalMath.PID_MULTITAP_COMBTIME2,
                            Fm9MusicalMath.PID_MULTITAP_COMBTIME3, Fm9MusicalMath.PID_MULTITAP_COMBTIME4
                    };
                    case BAND_FREQ -> new int[] {
                            Fm9MusicalMath.PID_MULTITAP_FREQ1, Fm9MusicalMath.PID_MULTITAP_FREQ2,
                            Fm9MusicalMath.PID_MULTITAP_FREQ3, Fm9MusicalMath.PID_MULTITAP_FREQ4
                    };
                    case RING_FREQ -> new int[] {
                            Fm9MusicalMath.PID_MULTITAP_RINGFREQ1, Fm9MusicalMath.PID_MULTITAP_RINGFREQ2,
                            Fm9MusicalMath.PID_MULTITAP_RINGFREQ3, Fm9MusicalMath.PID_MULTITAP_RINGFREQ4
                    };
                    case NONE -> new int[0];
                };
                double[] vals = { target.tap1(), target.tap2(), target.tap3(), target.tap4() };
                for (int i = 0; i < pids.length; i++) {
                    if (!tb.modifierDrivenPids().contains(pids[i])) {
                        outWrites.add(LiveParamWrite.continuous(pids[i], vals[i]));
                    }
                }
                if (!outWrites.isEmpty()) {
                    summaryOut.append(target.summaryLabel());
                }
            }
            case "FILTER" -> {
                if (cfg.auxMode() == ResonatorSyncMode.OFF || !tb.auxSyncable()) {
                    return;
                }
                if (chordOnly && cfg.auxMode() == ResonatorSyncMode.SONG_KEY) {
                    return;
                }
                FilterCombTarget target = Fm9MusicalMath.resolveFilterCombTarget(
                        keyMode, chord, cfg.auxMode(), cfg.resonatorRegister(), cfg.resonatorSkipShortChords());
                if (target != null && !tb.modifierDrivenPids().contains(Fm9MusicalMath.PID_FILTER_COMBTIME)) {
                    outWrites.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_FILTER_COMBTIME, target.combTimeMs()));
                    summaryOut.append(target.summaryLabel());
                }
            }
            case "RINGMOD" -> {
                if (cfg.auxMode() == ResonatorSyncMode.OFF || !tb.auxSyncable()) {
                    return;
                }
                if (chordOnly && cfg.auxMode() == ResonatorSyncMode.SONG_KEY) {
                    return;
                }
                RingModTarget target = Fm9MusicalMath.resolveRingModTarget(
                        keyMode, chord, cfg.auxMode(), Fm9MusicalSyncConfig.Register.MID,
                        tb.ringModFineMultiplier(), cfg.resonatorSkipShortChords());
                if (target != null && !tb.modifierDrivenPids().contains(Fm9MusicalMath.PID_RINGMOD_COARSE)) {
                    outWrites.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RINGMOD_COARSE, target.coarseHz()));
                    summaryOut.append(target.summaryLabel());
                }
            }
            case "PEQ" -> {
                if (cfg.auxMode() == ResonatorSyncMode.OFF || !tb.auxSyncable()) {
                    return;
                }
                if (chordOnly && cfg.auxMode() == ResonatorSyncMode.SONG_KEY) {
                    return;
                }
                PeqHarmonicTarget target = Fm9MusicalMath.resolvePeqHarmonicTarget(
                        keyMode, chord, cfg.auxMode(), cfg.resonatorSkipShortChords());
                if (target == null) {
                    return;
                }
                int[] pids = {
                        Fm9MusicalMath.PID_PEQ_FREQ1, Fm9MusicalMath.PID_PEQ_FREQ2,
                        Fm9MusicalMath.PID_PEQ_FREQ3, Fm9MusicalMath.PID_PEQ_FREQ4, Fm9MusicalMath.PID_PEQ_FREQ5
                };
                double[] hz = { target.freq1Hz(), target.freq2Hz(), target.freq3Hz(), target.freq4Hz(), target.freq5Hz() };
                for (int i = 0; i < 5; i++) {
                    if (!tb.modifierDrivenPids().contains(pids[i])) {
                        outWrites.add(LiveParamWrite.continuous(pids[i], hz[i]));
                    }
                }
                if (!outWrites.isEmpty()) {
                    summaryOut.append(target.summaryLabel());
                }
            }
            default -> {
            }
        }
    }

    private ParsedKeyMode effectiveKeyModeLocked() {
        if (manualOverrideKeyMode != null) {
            return manualOverrideKeyMode;
        }
        if (trackKeyMode != null) {
            return trackKeyMode;
        }
        return Fm9MusicalMath.inferFromChord(liveChord);
    }

    private String buildHeaderBadgeLocked(ParsedKeyMode keyMode) {
        if (!config.enabled()) {
            return "Key Off";
        }
        if (keyMode != null) {
            return "♪ " + keyMode.shortBadge();
        }
        if (liveChord != null) {
            return "♪ " + liveChord.symbol();
        }
        return "Sync Key";
    }

    private List<BlockSyncStatus> buildBlockStatusesLocked(ParsedKeyMode keyMode) {
        List<BlockSyncStatus> out = new ArrayList<>(5);
        for (String fam : List.of("PITCH", "RESONATOR", "SYNTH", "MULTITAP")) {
            List<TrackedBlock> matching = trackedBlocks.stream()
                    .filter(b -> fam.equals(b.family()))
                    .toList();
            if (matching.isEmpty()) {
                out.add(new BlockSyncStatus(fam, 1, false, true, "", "", "Not on grid"));
                continue;
            }
            for (TrackedBlock tb : matching) {
                String skip = computeSkipReason(tb, config);
                String last = lastSyncedSummaryByEid.getOrDefault(tb.effectId(), "");
                if (last.isEmpty() && skip.isEmpty() && (keyMode != null || liveChord != null)) {
                    List<LiveParamWrite> preview = new ArrayList<>();
                    StringBuilder sb = new StringBuilder();
                    buildWritesForTrackedBlock(tb, keyMode, liveChord, config, false, preview, sb);
                    last = sb.toString();
                }
                out.add(new BlockSyncStatus(
                        tb.family(),
                        tb.instance(),
                        true,
                        tb.bypassed(),
                        tb.activeSubtype(),
                        last,
                        skip
                ));
            }
        }

        // 5th summarized row ("AUX") for Wave-1 lightweight blocks: FILTER Comb, RINGMOD, Resonant PEQ
        List<TrackedBlock> auxBlocks = trackedBlocks.stream()
                .filter(b -> ("FILTER".equals(b.family()) || "RINGMOD".equals(b.family()) || "PEQ".equals(b.family()))
                        && b.auxSyncable())
                .toList();
        if (auxBlocks.isEmpty()) {
            out.add(new BlockSyncStatus("AUX", 1, false, true, "", "", "No Comb / Ring / PEQ active"));
        } else {
            TrackedBlock primary = auxBlocks.stream()
                    .filter(b -> !b.bypassed())
                    .findFirst()
                    .orElse(auxBlocks.get(0));
            String skip = computeSkipReason(primary, config);
            String last = lastSyncedSummaryByEid.getOrDefault(primary.effectId(), "");
            if (last.isEmpty() && skip.isEmpty() && (keyMode != null || liveChord != null)) {
                List<LiveParamWrite> preview = new ArrayList<>();
                StringBuilder sb = new StringBuilder();
                buildWritesForTrackedBlock(primary, keyMode, liveChord, config, false, preview, sb);
                last = sb.toString();
            }
            out.add(new BlockSyncStatus(
                    "AUX",
                    primary.instance(),
                    true,
                    primary.bypassed(),
                    primary.family() + " " + primary.instance(),
                    last,
                    skip
            ));
        }
        return out;
    }

    private static String computeSkipReason(TrackedBlock tb, Fm9MusicalSyncConfig cfg) {
        return switch (tb.family()) {
            case "PITCH" -> {
                if (cfg.pitchMode() == PitchSyncMode.OFF) {
                    yield "Sync Off";
                }
                if (!Fm9MusicalMath.isPitchSubtypeFullSync(tb.activeSubtype())
                        && !Fm9MusicalMath.isPitchSubtypeKeyOnly(tb.activeSubtype())) {
                    yield tb.activeSubtype().isBlank()
                            ? "Non-diatonic"
                            : (tb.activeSubtype() + " (skipped)");
                }
                yield "";
            }
            case "RESONATOR" -> {
                if (cfg.resonatorMode() == ResonatorSyncMode.OFF) {
                    yield "Sync Off";
                }
                if (!"CHORDAL".equalsIgnoreCase(tb.activeSubtype())
                        && !"MANUAL".equalsIgnoreCase(tb.activeSubtype())) {
                    yield tb.activeSubtype() + " (skipped)";
                }
                yield "";
            }
            case "SYNTH" -> {
                if (cfg.synthMode() == SynthSyncMode.OFF) {
                    yield "Sync Off";
                }
                boolean any = tb.synthVoiceSyncable()[0] || tb.synthVoiceSyncable()[1] || tb.synthVoiceSyncable()[2];
                yield any ? "" : "No ENV ONLY / OFF voices";
            }
            case "MULTITAP" -> {
                if (cfg.multitapMode() == ResonatorSyncMode.OFF) {
                    yield "Sync Off";
                }
                if (tb.multitapEngine() == MultitapSyncEngine.NONE) {
                    yield tb.activeSubtype().isBlank()
                            ? "Non-tuned delay (skipped)"
                            : (tb.activeSubtype() + " (tempo-only)");
                }
                yield "";
            }
            case "FILTER", "RINGMOD", "PEQ" -> {
                if (cfg.auxMode() == ResonatorSyncMode.OFF) {
                    yield "Sync Off";
                }
                yield tb.auxSyncable() ? "" : "Standard mode (skipped)";
            }
            default -> "";
        };
    }

    private static List<TrackedBlock> extractTrackedBlocks(FullRigSnapshot snapshot) {
        List<TrackedBlock> out = new ArrayList<>();
        for (RigBlockSnapshot blk : snapshot.blocks()) {
            TrackedBlock tb = toTrackedBlock(blk);
            if (tb != null) {
                out.add(tb);
            }
        }
        return List.copyOf(out);
    }

    private static TrackedBlock toTrackedBlock(RigBlockSnapshot blk) {
        if (blk == null) {
            return null;
        }
        String fam = blk.family().toUpperCase(Locale.ROOT);
        if (!"PITCH".equals(fam) && !"RESONATOR".equals(fam) && !"SYNTH".equals(fam)
                && !"MULTITAP".equals(fam) && !"FILTER".equals(fam)
                && !"RINGMOD".equals(fam) && !"PEQ".equals(fam)) {
            return null;
        }
        Set<Integer> modPids = new HashSet<>();
        for (DecodedParamValue pv : blk.params().values()) {
            if (pv.modifierDriven()) {
                modPids.add(pv.pid());
            }
        }

        boolean negFdbk = true;
        String sub = blk.activeSubtype();
        if ("RESONATOR".equals(fam)) {
            DecodedParamValue modePv = blk.params().get("RESONATOR_MODE");
            if (sub.isBlank() && modePv != null) {
                sub = modePv.optionLabel();
            }
            DecodedParamValue f1Pv = blk.params().get("RESONATOR_FDBK1");
            DecodedParamValue mfPv = blk.params().get("RESONATOR_MASTERFDBK");
            double f1 = f1Pv != null ? f1Pv.numericValue() : -80.0;
            double mf = mfPv != null ? mfPv.numericValue() : 100.0;
            // Effective comb feedback polarity is negative when f1 * masterFdbk < 0 (or f1 < 0 if masterFdbk == 0)
            negFdbk = mf == 0.0 ? (f1 < 0.0) : ((f1 * mf) < 0.0);
        }

        boolean[] synthSync = { false, false, false };
        int[] synthShifts = { 0, 0, 0 };
        if ("SYNTH".equals(fam)) {
            int activeCount = 0;
            for (int v = 1; v <= 3; v++) {
                DecodedParamValue typePv = blk.params().get("SYNTH_TYPE" + v);
                DecodedParamValue trackPv = blk.params().get("SYNTH_TRACK" + v);
                DecodedParamValue shiftPv = blk.params().get("SYNTH_SHIFT" + v);
                boolean typeOn = typePv != null && !"OFF".equalsIgnoreCase(typePv.optionLabel());
                boolean trackEnvOrOff = trackPv != null
                        && ("ENV ONLY".equalsIgnoreCase(trackPv.optionLabel())
                        || "OFF".equalsIgnoreCase(trackPv.optionLabel()));
                synthSync[v - 1] = typeOn && trackEnvOrOff;
                if (synthSync[v - 1]) {
                    activeCount++;
                }
                if (shiftPv != null && Double.isFinite(shiftPv.numericValue())) {
                    synthShifts[v - 1] = (int) Math.round(shiftPv.numericValue());
                }
            }
            sub = activeCount > 0 ? ("ENV ONLY (" + activeCount + "v)") : "Tracked / Off";
        }

        MultitapSyncEngine mtEngine = MultitapSyncEngine.NONE;
        boolean mtCombNeg = false;
        if ("MULTITAP".equals(fam)) {
            mtEngine = detectMultitapEngine(blk);
            if (mtEngine == MultitapSyncEngine.COMB_TIME) {
                DecodedParamValue g1Pv = blk.params().get("MULTITAP_COMBGAIN1");
                DecodedParamValue mgPv = blk.params().get("MULTITAP_MSTRCOMBGAIN");
                double g1 = g1Pv != null ? g1Pv.numericValue() : 70.0;
                double mg = mgPv != null ? mgPv.numericValue() : 100.0;
                mtCombNeg = mg == 0.0 ? (g1 < 0.0) : ((g1 * mg) < 0.0);
            }
        }

        boolean auxSyncable = false;
        double ringModFine = 1.0;
        if ("FILTER".equals(fam)) {
            auxSyncable = isFilterCombSyncable(blk);
        } else if ("RINGMOD".equals(fam)) {
            auxSyncable = isRingModSyncable(blk);
            DecodedParamValue finePv = blk.params().get("RINGMOD_FINE");
            if (finePv != null && Double.isFinite(finePv.numericValue()) && finePv.numericValue() >= 0.25) {
                ringModFine = finePv.numericValue();
            }
        } else if ("PEQ".equals(fam)) {
            auxSyncable = isPeqHarmonicBank(blk);
            sub = auxSyncable ? "Harmonic Bank (5b)" : "Standard EQ";
        }

        return new TrackedBlock(
                blk.effectId(),
                fam,
                blk.instance(),
                blk.bypassed(),
                blk.channelIndex(),
                sub,
                negFdbk,
                synthSync,
                synthShifts,
                mtEngine,
                mtCombNeg,
                auxSyncable,
                ringModFine,
                Set.copyOf(modPids)
        );
    }

    /** True when {@code FILTER} is in {@code Feedback Comb} or {@code Feedforward Comb} mode (never normal EQ/Boost). */
    public static boolean isFilterCombSyncable(RigBlockSnapshot blk) {
        if (blk == null || !"FILTER".equalsIgnoreCase(blk.family())) {
            return false;
        }
        String sub = blk.activeSubtype() == null ? "" : blk.activeSubtype().strip();
        return "Feedback Comb".equalsIgnoreCase(sub) || "Feedforward Comb".equalsIgnoreCase(sub);
    }

    /** True when {@code RINGMOD} has {@code RINGMOD_TRACK = OFF} so external chord carrier freq is in command. */
    public static boolean isRingModSyncable(RigBlockSnapshot blk) {
        if (blk == null || !"RINGMOD".equalsIgnoreCase(blk.family())) {
            return false;
        }
        DecodedParamValue trk = blk.params().get("RINGMOD_TRACK");
        return trk == null || "OFF".equalsIgnoreCase(trk.optionLabel());
    }

    /**
     * Safety guard for {@code PEQ}: only syncs when deliberately configured as a narrow-Q 5-band resonant
     * harmonic bank (all 5 bands {@code Peaking} / {@code Peaking 2} and {@code Q2..Q4 >= 3.5}), ensuring
     * standard tone-shaping {@code PEQ} blocks on user presets are never modified.
     */
    public static boolean isPeqHarmonicBank(RigBlockSnapshot blk) {
        if (blk == null || !"PEQ".equalsIgnoreCase(blk.family())) {
            return false;
        }
        for (int i = 1; i <= 5; i++) {
            DecodedParamValue tp = blk.params().get("PEQ_TYPE" + i);
            if (tp == null || !tp.optionLabel().toUpperCase(Locale.ROOT).startsWith("PEAKING")) {
                return false;
            }
        }
        for (int i = 2; i <= 4; i++) {
            DecodedParamValue qp = blk.params().get("PEQ_Q" + i);
            if (qp == null || qp.numericValue() < 3.5) {
                return false;
            }
        }
        return true;
    }

    /** Detects whether a live {@code MULTITAP} block is configured as a key/chord-tunable Comb, Bandpass, or Ring Bell engine. */
    public static MultitapSyncEngine detectMultitapEngine(RigBlockSnapshot blk) {
        if (blk == null || !"MULTITAP".equalsIgnoreCase(blk.family())) {
            return MultitapSyncEngine.NONE;
        }
        String sub = blk.activeSubtype() == null ? "" : blk.activeSubtype().strip();
        if ("Comb Filter Delay".equalsIgnoreCase(sub)) {
            return MultitapSyncEngine.COMB_TIME;
        }
        if ("Pealing Bells".equalsIgnoreCase(sub)) {
            return MultitapSyncEngine.RING_FREQ;
        }
        if ("Quad Tap Band Delay".equalsIgnoreCase(sub)
                || "Rhythmic Bands".equalsIgnoreCase(sub)
                || "Filtered Mod Band Delay".equalsIgnoreCase(sub)) {
            return MultitapSyncEngine.BAND_FREQ;
        }
        // Also detect custom user Multitap patches that dialed up comb gain or ring-mod mix explicitly
        DecodedParamValue mg = blk.params().get("MULTITAP_MSTRCOMBGAIN");
        DecodedParamValue g1 = blk.params().get("MULTITAP_COMBGAIN1");
        if (mg != null && g1 != null && Math.abs(mg.numericValue()) >= 10.0 && Math.abs(g1.numericValue()) >= 20.0) {
            return MultitapSyncEngine.COMB_TIME;
        }
        DecodedParamValue mr = blk.params().get("MULTITAP_MSTRRINGMIX");
        DecodedParamValue r1 = blk.params().get("MULTITAP_RINGMIX1");
        if (mr != null && r1 != null && mr.numericValue() >= 10.0 && r1.numericValue() >= 15.0) {
            return MultitapSyncEngine.RING_FREQ;
        }
        return MultitapSyncEngine.NONE;
    }

    private static boolean blockTopologyOrChannelsChanged(List<TrackedBlock> a, List<TrackedBlock> b) {
        if (a.size() != b.size()) {
            return true;
        }
        for (int i = 0; i < a.size(); i++) {
            TrackedBlock x = a.get(i);
            TrackedBlock y = b.get(i);
            if (x.effectId() != y.effectId()
                    || x.channelIndex() != y.channelIndex()
                    || !Objects.equals(x.activeSubtype(), y.activeSubtype())
                    || x.resonatorNegativeFeedback() != y.resonatorNegativeFeedback()
                    || x.multitapEngine() != y.multitapEngine()
                    || x.multitapCombNegativeFeedback() != y.multitapCombNegativeFeedback()
                    || x.auxSyncable() != y.auxSyncable()
                    || Math.abs(x.ringModFineMultiplier() - y.ringModFineMultiplier()) > 1e-4
                    || x.bypassed() != y.bypassed()
                    || !java.util.Arrays.equals(x.synthShifts(), y.synthShifts())
                    || !java.util.Arrays.equals(x.synthVoiceSyncable(), y.synthVoiceSyncable())) {
                return true;
            }
        }
        return false;
    }

    private long wireSignature(String family, LiveParamWrite w) {
        if (w.discreteOrdinal()) {
            return (1L << 62) | (w.ordinal() & 0xFFFF_FFFFL);
        }
        ParamSpec p = bridge.catalog().block(family)
                .flatMap(spec -> spec.paramByPid(w.pid()))
                .orElse(null);
        if (p != null) {
            return Fm9TaperLaws.displayToWire16(p, w.displayValue());
        }
        return Math.round(w.displayValue() * 1000.0);
    }

    private void notifyListeners() {
        SyncStatusSnapshot snap = statusSnapshot();
        for (Consumer<SyncStatusSnapshot> l : syncListeners) {
            try {
                l.accept(snap);
            } catch (Exception ignored) {
            }
        }
    }

    /** Test helper waiting for any pending debounced sync transmission to drain. */
    public void awaitIdleForTest() throws Exception {
        ScheduledFuture<?> pending;
        synchronized (lock) {
            pending = this.pendingTask;
        }
        if (pending != null && !pending.isDone()) {
            try {
                pending.get(3, TimeUnit.SECONDS);
            } catch (java.util.concurrent.CancellationException ignored) {
            }
        }
        worker.submit(() -> { }).get(3, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        closed = true;
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
        worker.shutdownNow();
    }
}
