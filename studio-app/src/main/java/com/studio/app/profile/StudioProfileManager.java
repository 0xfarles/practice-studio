package com.studio.app.profile;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mrt3.control.model.MrtConsoleSnapshot;
import com.mrt3.control.preset.PresetStore;
import com.mrt3.control.ui.MrtConsolePanel;
import com.studio.app.MrtLadderConductor;
import com.studio.app.RealLoopsTempoConductor;
import com.studio.app.chords.ChordVoicingService;
import com.studio.app.fretboard.FretboardViewService;
import com.studio.app.profile.StudioProfileSnapshot.HarmonicProfileState;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.events.DeliveryMode;
import com.studio.events.Fm9RigProfileSnapshot;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSessionGate;
import com.studio.harmonic.JamArrangementCodec;
import com.studio.harmonic.JamArrangementSpec;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.RealLoopAudioDecoder;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.RealLoopsBpmMode;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.roulette.PromptRoulettePanel;

/**
 * Orchestrates capturing, saving, loading, and auto-persisting full
 * {@link StudioProfileSnapshot}s across the Chords View, Harmonic Coordinator,
 * MRT3 Live Console, and Prompt Roulette.
 */
public final class StudioProfileManager implements AutoCloseable {

    static final String SESSION_SCOPE_KEY = "session";

    private static final Logger LOG = LoggerFactory.getLogger(StudioProfileManager.class);

    private final StudioProfileStore store;
    private final ChordVoicingService voicingService;
    private final FretboardViewService fretboardViewService;
    private final StudioHarmonicCoordinator coordinator;
    private final RealLoopsTempoConductor tempoConductor;
    private final RealLoopLibraryRepository realLoopsRepo;
    private final Supplier<List<RealLoopTrack>> cachedTracksSupplier;
    private final MrtConsolePanel mrtConsole;
    private final MrtLadderConductor ladderConductor;
    private final PromptRoulettePanel roulettePanel;
    private final StudioEventBus bus;
    private final StudioSessionGate sessionGate;
    private final boolean autoSaveEnabled;

    private final List<Runnable> profileListeners = new CopyOnWriteArrayList<>();
    private final Runnable voicingChangeListener;
    private final Runnable fretboardChangeListener;
    private final Runnable mrtChangeListener;
    private final AutoCloseable engineChangeSub;
    private final AutoCloseable arrangementLoadedSub;
    private final Timer autoSaveTimer;
    private final ExecutorService decodeWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-profile-decode");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong asyncLoadSeq = new AtomicLong();

    private volatile String activeProfileId = "";
    private volatile String activeProfileName = "Session";
    private volatile String activeTrackScopeKey = SESSION_SCOPE_KEY;
    private volatile String lastPersistenceWarning = "";
    private volatile boolean pendingAutoSave;
    private volatile Supplier<Fm9RigProfileSnapshot> fm9CaptureSupplier;
    private volatile Consumer<Fm9RigProfileSnapshot> fm9ApplyConsumer;
    private boolean syncingScopeVoicings; // EDT-only guard for per-track pin swap inside onHarmonicEngineChanged
    private volatile boolean closed;

    public StudioProfileManager(
            StudioProfileStore store,
            ChordVoicingService voicingService,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            RealLoopLibraryRepository realLoopsRepo,
            MrtConsolePanel mrtConsole,
            PromptRoulettePanel roulettePanel,
            StudioEventBus bus,
            boolean autoSaveEnabled
    ) {
        this(store, voicingService, coordinator, tempoConductor, realLoopsRepo, null,
                mrtConsole, roulettePanel, bus, autoSaveEnabled);
    }

    public StudioProfileManager(
            StudioProfileStore store,
            ChordVoicingService voicingService,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            RealLoopLibraryRepository realLoopsRepo,
            Supplier<List<RealLoopTrack>> cachedTracksSupplier,
            MrtConsolePanel mrtConsole,
            PromptRoulettePanel roulettePanel,
            StudioEventBus bus,
            boolean autoSaveEnabled
    ) {
        this(store, voicingService, coordinator, tempoConductor, realLoopsRepo, cachedTracksSupplier,
                mrtConsole, roulettePanel, bus,
                new StudioSessionGate(SwingUtilities::invokeLater, SwingUtilities::isEventDispatchThread),
                autoSaveEnabled);
    }

    public StudioProfileManager(
            StudioProfileStore store,
            ChordVoicingService voicingService,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            RealLoopLibraryRepository realLoopsRepo,
            Supplier<List<RealLoopTrack>> cachedTracksSupplier,
            MrtConsolePanel mrtConsole,
            PromptRoulettePanel roulettePanel,
            StudioEventBus bus,
            StudioSessionGate sessionGate,
            boolean autoSaveEnabled
    ) {
        this(store, voicingService, coordinator, tempoConductor, realLoopsRepo, cachedTracksSupplier,
                mrtConsole, null, roulettePanel, bus, sessionGate, autoSaveEnabled);
    }

    public StudioProfileManager(
            StudioProfileStore store,
            ChordVoicingService voicingService,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            RealLoopLibraryRepository realLoopsRepo,
            Supplier<List<RealLoopTrack>> cachedTracksSupplier,
            MrtConsolePanel mrtConsole,
            MrtLadderConductor ladderConductor,
            PromptRoulettePanel roulettePanel,
            StudioEventBus bus,
            StudioSessionGate sessionGate,
            boolean autoSaveEnabled
    ) {
        this(store, voicingService, null, coordinator, tempoConductor, realLoopsRepo, cachedTracksSupplier,
                mrtConsole, ladderConductor, roulettePanel, bus, sessionGate, autoSaveEnabled);
    }

    public StudioProfileManager(
            StudioProfileStore store,
            ChordVoicingService voicingService,
            FretboardViewService fretboardViewService,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            RealLoopLibraryRepository realLoopsRepo,
            Supplier<List<RealLoopTrack>> cachedTracksSupplier,
            MrtConsolePanel mrtConsole,
            MrtLadderConductor ladderConductor,
            PromptRoulettePanel roulettePanel,
            StudioEventBus bus,
            StudioSessionGate sessionGate,
            boolean autoSaveEnabled
    ) {
        this.store = Objects.requireNonNull(store, "store");
        this.voicingService = Objects.requireNonNull(voicingService, "voicingService");
        this.fretboardViewService = fretboardViewService;
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.tempoConductor = tempoConductor;
        this.realLoopsRepo = realLoopsRepo;
        this.cachedTracksSupplier = cachedTracksSupplier;
        this.mrtConsole = mrtConsole;
        this.ladderConductor = ladderConductor;
        this.roulettePanel = roulettePanel;
        this.bus = bus;
        this.sessionGate = Objects.requireNonNull(sessionGate, "sessionGate");
        this.autoSaveEnabled = autoSaveEnabled;

        this.activeTrackScopeKey = deriveCurrentScopeKey();

        this.autoSaveTimer = new Timer(1200, e -> saveLastSessionQuietly());
        this.autoSaveTimer.setRepeats(false);

        this.voicingChangeListener = this::scheduleAutoSave;
        this.fretboardChangeListener = this::scheduleAutoSave;
        this.mrtChangeListener = this::scheduleAutoSave;
        this.voicingService.addChangeListener(voicingChangeListener);
        if (this.fretboardViewService != null) {
            this.fretboardViewService.addChangeListener(fretboardChangeListener);
        }
        if (this.mrtConsole != null) {
            this.mrtConsole.addSettingsChangeListener(mrtChangeListener);
        }
        // R1 & R2: EDT_ORDERED keeps scope swaps and JSON file I/O strictly on the UI thread (never audio pump / worker)
        this.engineChangeSub = this.bus != null
                ? this.bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onHarmonicEngineChanged)
                : null;
        this.arrangementLoadedSub = this.bus != null
                ? this.bus.subscribe(StudioEvent.ArrangementLoadedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onArrangementLoaded)
                : null;
    }

    /**
     * Scopes auto-saved chord pins per Real Loop track ID (and {@link #SESSION_SCOPE_KEY}
     * for non-Real-Loops ChordPulse / Jam Deck sessions) so pinning {@code Am} at fret 12
     * on Track A never bleeds into Track B or ChordPulse, while returning restores its pins.
     * Skipped while a named Profile restore window is open ({@code sessionGate.restoring()}).
     */
    private void onHarmonicEngineChanged(StudioEvent.HarmonicEngineChangedEvent ev) {
        if (closed || sessionGate.restoring() || ev == null) {
            return;
        }
        String nextKey;
        if (ev.isRealLoopsActive()) {
            RealLoopTrack loaded = coordinator.realLooper().loadedTrack();
            if (loaded == null || loaded.id().isBlank()) {
                return;
            }
            nextKey = "realloop:" + loaded.id();
        } else {
            nextKey = SESSION_SCOPE_KEY;
        }
        String prevKey = this.activeTrackScopeKey;
        if (nextKey.equals(prevKey)) {
            return;
        }
        // Save outgoing scope's pins before swapping scope
        if (!prevKey.isBlank()) {
            saveTrackChordViewQuietly(prevKey, voicingService.captureSnapshot());
        }
        this.activeTrackScopeKey = nextKey;

        // Restore saved per-scope chord pins for the incoming scope, or clear stale pins cleanly
        syncingScopeVoicings = true;
        try {
            Optional<ChordViewProfileSnapshot> savedForTrack = store.loadTrackChordView(nextKey);
            if (savedForTrack.isPresent()) {
                ChordViewProfileSnapshot cur = voicingService.captureSnapshot();
                ChordViewProfileSnapshot loadedTrackSnap = savedForTrack.get();
                // Keep user's current global toolbar toggles while restoring this scope's pinned chords
                voicingService.loadSnapshot(cur.withPerChord(loadedTrackSnap.perChord()));
            } else {
                voicingService.clearPerChordConfigsPreservingGlobals();
            }
            // Clear manual fretboard key/mode override on track/engine switch so a forgotten override
            // never paints the wrong key floor onto the newly loaded track (global preferences stay intact).
            if (fretboardViewService != null && fretboardViewService.captureSnapshot().hasKeyOverride()) {
                fretboardViewService.clearKeyOverride();
            }
        } finally {
            syncingScopeVoicings = false;
        }
        fireProfileChanged();
    }

    private void onArrangementLoaded(StudioEvent.ArrangementLoadedEvent ev) {
        if (closed || sessionGate.restoring() || ev == null) {
            return;
        }
        if (fretboardViewService != null && fretboardViewService.captureSnapshot().hasKeyOverride()) {
            fretboardViewService.clearKeyOverride();
        }
    }

    private String deriveCurrentScopeKey() {
        if (coordinator.isRealLoopsActive()) {
            RealLoopTrack loaded = coordinator.realLooper().loadedTrack();
            if (loaded != null && !loaded.id().isBlank()) {
                return "realloop:" + loaded.id();
            }
        }
        return SESSION_SCOPE_KEY;
    }

    public StudioProfileStore store() {
        return store;
    }

    public String activeProfileName() {
        return activeProfileName;
    }

    public String activeProfileId() {
        return activeProfileId;
    }

    public int pinnedChordCount() {
        return voicingService.captureSnapshot().pinnedChordCount();
    }

    /** Most recent pin or session persistence failure message, or {@code ""} when healthy. */
    public String lastPersistenceWarning() {
        return lastPersistenceWarning;
    }

    String activeTrackScopeKey() {
        return activeTrackScopeKey;
    }

    public void addProfileChangeListener(Runnable listener) {
        if (listener != null) {
            profileListeners.add(listener);
        }
    }

    public void removeProfileChangeListener(Runnable listener) {
        profileListeners.remove(listener);
    }

    /** Optional FM9 volatile rig snapshot hooks (captured on named Save; restored only on opt-in Load checkbox). */
    public void setFm9ProfileHooks(
            Supplier<Fm9RigProfileSnapshot> captureSupplier,
            Consumer<Fm9RigProfileSnapshot> applyConsumer
    ) {
        this.fm9CaptureSupplier = captureSupplier;
        this.fm9ApplyConsumer = applyConsumer;
    }

    /** Captures a complete immutable snapshot of the live Studio state (including cached FM9 volatile rig if connected). */
    public StudioProfileSnapshot captureCurrent(String name) {
        return captureCurrent(name, true);
    }

    /** Captures live Studio state; {@code includeFm9Rig=false} keeps frequent chord-pin autosaves lean &amp; MIDI-free. */
    public StudioProfileSnapshot captureCurrent(String name, boolean includeFm9Rig) {
        String effectiveName = (name == null || name.isBlank()) ? activeProfileName : name.strip();
        String slug = StudioProfileStore.slugify(effectiveName);

        ChordViewProfileSnapshot chordSnap = voicingService.captureSnapshot();

        // Groove Lab is session-only and has no restorable file manifest.
        boolean live = coordinator.realLooper().isLiveBed();
        boolean realActive = coordinator.isRealLoopsActive() && !live;
        RealLoopTrack loadedLoop = live ? null : coordinator.realLooper().loadedTrack();
        String loopId = loadedLoop == null ? "" : loadedLoop.id();
        String loopTitle = loadedLoop == null ? "" : loadedLoop.title();
        int activeSec = realActive
                ? Math.max(0, coordinator.realLooper().activeSectionIndex())
                : Math.max(0, coordinator.chordPulse().activeSectionIndex());
        String bpmMode = tempoConductor != null ? tempoConductor.mode().wireKey() : RealLoopsBpmMode.LOCKED.wireKey();
        JamArrangementSpec cpSpec = coordinator.chordPulse().exportArrangementSpec();

        HarmonicProfileState harmonic = new HarmonicProfileState(
                realActive ? "REAL_LOOPER" : "CHORDPULSE",
                loopId,
                loopTitle,
                activeSec,
                coordinator.realLooper().stemMixMode().wireKey(),
                coordinator.realLoopsTargetBpm(),
                bpmMode,
                coordinator.realLooper().gainDb(),
                coordinator.realLooper().monitorGainDb(),
                coordinator.realLooper().isMonitorMuted(),
                cpSpec,
                coordinator.currentStyleId(),
                coordinator.chordPulse().currentBpm(),
                coordinator.isGhostAnchorEnabled(),
                coordinator.chordPulse().ghostAnchorChordsLevel(),
                coordinator.isPreSwellOnQueue(),
                coordinator.audiation().isEnabled()
        );

        MrtConsoleSnapshot mrtSnap = mrtConsole != null ? mrtConsole.captureSnapshot() : null;
        PromptRoulettePanel.RouletteFilterState rouletteState =
                roulettePanel != null ? roulettePanel.captureFilterState() : null;
        FretboardViewProfileSnapshot fretboardSnap = fretboardViewService != null
                ? fretboardViewService.captureSnapshot()
                : FretboardViewProfileSnapshot.defaults();
        Supplier<Fm9RigProfileSnapshot> fm9Sup = includeFm9Rig ? this.fm9CaptureSupplier : null;
        Fm9RigProfileSnapshot fm9Snap = fm9Sup != null ? fm9Sup.get() : null;

        return new StudioProfileSnapshot(
                StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                slug,
                effectiveName,
                System.currentTimeMillis(),
                chordSnap,
                harmonic,
                mrtSnap,
                rouletteState,
                fretboardSnap,
                fm9Snap
        );
    }

    /** Captures and saves a named Profile (also updating {@code last-profile.json}). */
    public StudioProfileSnapshot saveNamedProfile(String name) throws IOException {
        StudioProfileSnapshot saved = store.saveNamed(captureCurrent(name));
        this.activeProfileId = saved.profileId();
        this.activeProfileName = saved.name();
        if (autoSaveEnabled) {
            store.saveLastSession(saved);
        }
        this.lastPersistenceWarning = "";
        fireProfileChanged();
        return saved;
    }

    /**
     * Loads a saved {@link StudioProfileSnapshot} asynchronously without applying any saved FM9 rig.
     */
    public CompletableFuture<String> loadProfileAsync(
            StudioProfileSnapshot snap,
            boolean switchMrtModel,
            Consumer<String> onComplete
    ) {
        return loadProfileAsync(snap, switchMrtModel, false, onComplete);
    }

    /**
     * Loads a saved {@link StudioProfileSnapshot} asynchronously: resolves the Real Loops
     * track from the cached list, decodes its 48 kHz WAV/FLAC stems on a background worker,
     * and installs the full profile on the UI thread through {@link StudioSessionGate}.
     * When {@code applyFm9Rig} is {@code true} and the profile contains a saved FM9 snapshot,
     * restores that layout &amp; tone purely into the FM9 volatile edit buffer (Decision D4).
     */
    public CompletableFuture<String> loadProfileAsync(
            StudioProfileSnapshot snap,
            boolean switchMrtModel,
            boolean applyFm9Rig,
            Consumer<String> onComplete
    ) {
        CompletableFuture<String> future = new CompletableFuture<>();
        if (snap == null) {
            String msg = "No profile selected.";
            future.complete(msg);
            if (onComplete != null) {
                sessionGate.execute(() -> onComplete.accept(msg));
            }
            return future;
        }
        long seq = asyncLoadSeq.incrementAndGet();
        sessionGate.execute(() -> {
            if (closed || seq != asyncLoadSeq.get()) {
                future.complete("Profile load superseded.");
                return;
            }
            flushPendingAutoSaveBeforeLoad();
            HarmonicProfileState h = snap.harmonic();
            boolean needsRealLoopDecode = h != null
                    && "REAL_LOOPER".equalsIgnoreCase(h.activeEngine())
                    && !h.realLoopTrackId().isBlank();
            RealLoopTrack matched = needsRealLoopDecode ? findRealLoopTrack(h.realLoopTrackId()) : null;
            if (!needsRealLoopDecode || matched == null) {
                String result = installRestoredProfileOnEdt(snap, switchMrtModel, applyFm9Rig, matched, null, null);
                future.complete(result);
                if (onComplete != null) {
                    onComplete.accept(result);
                }
                return;
            }
            if (decodeWorker.isShutdown()) {
                String msg = "Profile manager closed.";
                future.complete(msg);
                return;
            }
            decodeWorker.execute(() -> {
                List<LoadedSectionAudio> decoded = null;
                IOException decodeError = null;
                try {
                    decoded = RealLoopAudioDecoder.decodeTrack(matched);
                } catch (IOException ex) {
                    decodeError = ex;
                }
                List<LoadedSectionAudio> finalDecoded = decoded;
                IOException finalError = decodeError;
                sessionGate.execute(() -> {
                    if (closed || seq != asyncLoadSeq.get()) {
                        future.complete("Profile load superseded.");
                        return;
                    }
                    String result = installRestoredProfileOnEdt(
                            snap, switchMrtModel, applyFm9Rig, matched, finalDecoded, finalError);
                    future.complete(result);
                    if (onComplete != null) {
                        onComplete.accept(result);
                    }
                });
            });
        });
        return future;
    }

    /**
     * Loads a saved {@link StudioProfileSnapshot} on the UI thread (without touching FM9 hardware).
     */
    public String loadProfile(StudioProfileSnapshot snap, boolean switchMrtModel) {
        return loadProfile(snap, switchMrtModel, false);
    }

    /**
     * Loads a saved {@link StudioProfileSnapshot} on the UI thread in deterministic order,
     * optionally restoring a saved FM9 volatile edit-buffer snapshot when {@code applyFm9Rig} is true.
     */
    public String loadProfile(StudioProfileSnapshot snap, boolean switchMrtModel, boolean applyFm9Rig) {
        if (snap == null) {
            return "No profile selected.";
        }
        // R8: Flush any pending debounced pin edit on the outgoing scope before loading the profile
        flushPendingAutoSaveBeforeLoad();

        HarmonicProfileState h = snap.harmonic();
        RealLoopTrack matched = null;
        List<LoadedSectionAudio> decoded = null;
        IOException decodeError = null;
        if (h != null && "REAL_LOOPER".equalsIgnoreCase(h.activeEngine()) && !h.realLoopTrackId().isBlank()) {
            matched = findRealLoopTrack(h.realLoopTrackId());
            if (matched != null) {
                try {
                    decoded = RealLoopAudioDecoder.decodeTrack(matched);
                } catch (IOException ex) {
                    decodeError = ex;
                }
            }
        }
        return installRestoredProfileOnEdt(snap, switchMrtModel, applyFm9Rig, matched, decoded, decodeError);
    }

    private String installRestoredProfileOnEdt(
            StudioProfileSnapshot snap,
            boolean switchMrtModel,
            boolean applyFm9Rig,
            RealLoopTrack matchedRealLoop,
            List<LoadedSectionAudio> preDecodedSections,
            IOException decodeError
    ) {
        StringBuilder notes = new StringBuilder();
        String loadedScopeKey = null;
        ChordViewProfileSnapshot outgoingChordView = voicingService.captureSnapshot();
        try (StudioSessionGate.RestoreToken ignored = sessionGate.beginRestore()) {
            // 1. Chord View & Fretboard View preferences FIRST!
            voicingService.loadSnapshot(snap.chordView());
            if (fretboardViewService != null) {
                fretboardViewService.loadSnapshot(snap.fretboardView());
            }

            // 2. Harmonic Engine (paused cleanly so audio never blares unexpectedly)
            HarmonicProfileState h = snap.harmonic();
            if (h != null) {
                coordinator.setPreSwellOnQueue(h.preSwellOnQueue());
                coordinator.audiation().configure(h.audiationEnabled(), 4, 4);
                if (bus != null) {
                    bus.publish(coordinator.audiation().snapshot(System.nanoTime()));
                }
                coordinator.chordPulse().setGhostAnchorChordsLevel(h.ghostAnchorChordsLevel());

                if ("REAL_LOOPER".equalsIgnoreCase(h.activeEngine()) && !h.realLoopTrackId().isBlank()) {
                    if (matchedRealLoop != null) {
                        if (decodeError != null) {
                            LOG.warn("Could not load Real Loop '{}' from profile: {}",
                                    h.realLoopTrackId(), decodeError.getMessage());
                            notes.append("Real Loop audio unavailable (").append(decodeError.getMessage()).append("). ");
                        } else {
                            try {
                                int initialSection = Math.max(0, h.activeSectionIndex());
                                coordinator.loadPreDecodedRealLoopTrack(
                                        matchedRealLoop, preDecodedSections, false, initialSection);
                                loadedScopeKey = "realloop:" + matchedRealLoop.id();
                                coordinator.setRealLoopsStemMix(StemMixMode.fromKey(h.realLoopStemMix()));
                                coordinator.setRealLoopsGainDb(h.realLoopGainDb());
                                coordinator.setRealLoopsMonitorGainDb(h.realLoopMonitorGainDb());
                                coordinator.setRealLoopsMonitorMuted(h.realLoopMonitorMuted());
                                if (tempoConductor != null) {
                                    tempoConductor.setMode(RealLoopsBpmMode.fromKey(h.realLoopBpmMode()));
                                }
                                if (h.realLoopTargetBpm() > 0.0) {
                                    coordinator.setRealLoopsTargetBpm(h.realLoopTargetBpm());
                                }
                            } catch (IOException ex) {
                                LOG.warn("Could not load Real Loop '{}' from profile: {}",
                                        h.realLoopTrackId(), ex.getMessage());
                                notes.append("Real Loop audio unavailable (").append(ex.getMessage()).append("). ");
                            }
                        }
                    } else {
                        notes.append("Real Loop track '").append(h.realLoopTrackId()).append("' not found. ");
                    }
                } else if (h.chordPulseArrangement() != null && h.chordPulseArrangement().sections != null
                        && !h.chordPulseArrangement().sections.isEmpty()) {
                    try {
                        JamArrangementCodec.CompiledArrangement compiled = JamArrangementCodec.compile(
                                h.chordPulseArrangement(), h.chordPulseStyleId(), coordinator.styleCatalog());
                        coordinator.setGhostAnchorEnabled(h.ghostAnchorEnabled());
                        int initialSection = Math.max(0, h.activeSectionIndex());
                        coordinator.loadArrangement(compiled.title(), compiled.sections(), false, initialSection);
                        loadedScopeKey = SESSION_SCOPE_KEY;
                    } catch (RuntimeException ex) {
                        LOG.warn("Could not restore ChordPulse arrangement from profile: {}", ex.getMessage());
                        notes.append("Could not compile saved ChordPulse arrangement. ");
                    }
                }
            }

            // 3. MRT3 Live Console & single prompt decision per restore (Q2.2 invariant 2)
            MrtConsoleSnapshot mrtSnap = snap.mrtConsole();
            String savedPresetId = (mrtSnap != null && mrtSnap.presetId() != null
                    && !mrtSnap.presetId().isBlank() && !PresetStore.isGlideStone(mrtSnap.presetId()))
                    ? mrtSnap.presetId().trim()
                    : "";
            String savedTextPrompt = (mrtSnap != null && mrtSnap.textPrompt() != null
                    && !mrtSnap.textPrompt().isBlank())
                    ? mrtSnap.textPrompt().trim()
                    : "";
            boolean hasProfilePrompt = !savedPresetId.isEmpty() || !savedTextPrompt.isEmpty();

            if (mrtConsole != null && mrtSnap != null) {
                mrtConsole.restoreSnapshot(mrtSnap, switchMrtModel);
            }
            if (ladderConductor != null) {
                if (hasProfilePrompt) {
                    // Console restore is the only push; align GlideEngine without dispatching or cancelling pendingRestore
                    ladderConductor.markActivePresetWithoutDispatch(savedPresetId);
                } else {
                    JamSectionSummary activeSection = coordinator.activeSectionSummary();
                    if (activeSection != null) {
                        ladderConductor.applySectionRungForRestore(activeSection);
                    }
                }
            }

            // 4. Prompt Roulette DB & filters (including Near BPM)
            if (roulettePanel != null && snap.roulette() != null) {
                Runnable applyRoulette = () -> roulettePanel.applyFilterState(snap.roulette());
                if (SwingUtilities.isEventDispatchThread()) {
                    applyRoulette.run();
                } else {
                    SwingUtilities.invokeLater(applyRoulette);
                }
            }

            // 5. Opt-in FM9 volatile edit-buffer restore (Decision D4 — unchecked by default!)
            Consumer<Fm9RigProfileSnapshot> fm9Apply = this.fm9ApplyConsumer;
            if (applyFm9Rig && snap.fm9Rig() != null && !snap.fm9Rig().isEmpty() && fm9Apply != null) {
                fm9Apply.accept(snap.fm9Rig());
            }

            this.activeProfileId = snap.profileId();
            this.activeProfileName = snap.name();
            // R7: Set scope and write per-track pin file ("profile wins") ONLY when the track/arrangement load succeeded.
            // If a requested track/arrangement failed to load, keep the active scope on the still-loaded track AND
            // restore that track's per-chord pins in memory (preserving the profile's global chordView prefs) so a
            // subsequent autosave (e.g. from toggling a fretboard setting) never overwrites the old track's pin file.
            boolean requestedHarmonicTarget = h != null
                    && (("REAL_LOOPER".equalsIgnoreCase(h.activeEngine()) && !h.realLoopTrackId().isBlank())
                            || (h.chordPulseArrangement() != null
                                    && h.chordPulseArrangement().sections != null
                                    && !h.chordPulseArrangement().sections.isEmpty()));
            if (loadedScopeKey != null) {
                this.activeTrackScopeKey = loadedScopeKey;
                saveTrackChordViewQuietly(loadedScopeKey, snap.chordView());
            } else if (requestedHarmonicTarget) {
                voicingService.loadSnapshot(snap.chordView().withPerChord(outgoingChordView.perChord()));
            }
            // R10: Persist last-profile.json immediately so a crash after profile load retains the association
            if (autoSaveEnabled && !closed) {
                saveLastProfileFileQuietly();
            }
            fireProfileChanged();
            return notes.isEmpty()
                    ? "Loaded profile '" + snap.name() + "' (" + snap.chordView().pinnedChordCount() + " pinned chords)."
                    : notes.toString().strip();
        }
    }

    /** Restores last saved chord pins &amp; profile preferences quietly at app launch. */
    public Optional<StudioProfileSnapshot> restoreLastSessionAtStartup(boolean restoreHarmonicAndMrt) {
        Optional<StudioProfileSnapshot> opt = store.loadLastSession();
        if (opt.isEmpty()) {
            return opt;
        }
        StudioProfileSnapshot snap = opt.get();
        if (restoreHarmonicAndMrt) {
            loadProfile(snap, false);
        } else {
            // Even when starting fresh on harmonic engine, restore chord pins & view prefs cleanly
            try (StudioSessionGate.RestoreToken ignored = sessionGate.beginRestore()) {
                voicingService.loadSnapshot(snap.chordView());
                if (fretboardViewService != null) {
                    fretboardViewService.loadSnapshot(snap.fretboardView());
                }
                this.activeProfileId = snap.profileId();
                this.activeProfileName = snap.name();
            }
            fireProfileChanged();
        }
        return opt;
    }

    public List<StudioProfileSnapshot> listProfiles() {
        return store.listProfiles();
    }

    public boolean deleteProfile(String profileId) throws IOException {
        boolean deleted = store.deleteProfile(profileId);
        if (deleted && profileId != null && profileId.equals(activeProfileId)) {
            activeProfileId = "";
            activeProfileName = "Session";
            fireProfileChanged();
        }
        return deleted;
    }

    public void saveLastSessionNow() {
        if (autoSaveEnabled && !closed) {
            saveLastSessionQuietly();
        }
    }

    private void scheduleAutoSave() {
        if (!autoSaveEnabled || sessionGate.restoring() || syncingScopeVoicings || closed) {
            return;
        }
        pendingAutoSave = true;
        sessionGate.execute(() -> {
            if (!closed && !sessionGate.restoring() && !syncingScopeVoicings && pendingAutoSave) {
                autoSaveTimer.restart();
            }
        });
    }

    private void flushPendingAutoSaveBeforeLoad() {
        if (closed) {
            return;
        }
        boolean hadPending = pendingAutoSave || autoSaveTimer.isRunning();
        pendingAutoSave = false;
        autoSaveTimer.stop();
        if (hadPending) {
            String scope = this.activeTrackScopeKey;
            if (!scope.isBlank()) {
                saveTrackChordViewQuietly(scope, voicingService.captureSnapshot());
            }
        }
    }

    private void saveLastSessionQuietly() {
        if (sessionGate.restoring() || syncingScopeVoicings || closed) {
            return;
        }
        pendingAutoSave = false;
        autoSaveTimer.stop();
        String scope = this.activeTrackScopeKey;
        if (!scope.isBlank()) {
            saveTrackChordViewQuietly(scope, voicingService.captureSnapshot());
        }
        if (!autoSaveEnabled) {
            return;
        }
        saveLastProfileFileQuietly();
    }

    private void saveLastProfileFileQuietly() {
        try {
            store.saveLastSession(captureCurrent(activeProfileName, false));
            clearPersistenceWarningIfSet();
        } catch (IOException e) {
            LOG.warn("Could not persist last-profile.json: {}", e.getMessage(), e);
            recordPersistenceWarning("Session save failed: " + e.getMessage());
        }
    }

    private void saveTrackChordViewQuietly(String scopeKey, ChordViewProfileSnapshot snap) {
        if (scopeKey == null || scopeKey.isBlank() || snap == null) {
            return;
        }
        try {
            store.saveTrackChordView(scopeKey, snap);
            clearPersistenceWarningIfSet();
        } catch (IOException e) {
            LOG.warn("Could not persist per-track chord pins for {}: {}", scopeKey, e.getMessage(), e);
            recordPersistenceWarning("Pin save failed (" + scopeKey + "): " + e.getMessage());
        }
    }

    private void recordPersistenceWarning(String message) {
        String next = message == null ? "" : message.strip();
        if (!Objects.equals(this.lastPersistenceWarning, next)) {
            this.lastPersistenceWarning = next;
            fireProfileChanged();
        }
    }

    private void clearPersistenceWarningIfSet() {
        if (!this.lastPersistenceWarning.isEmpty()) {
            this.lastPersistenceWarning = "";
            fireProfileChanged();
        }
    }

    private RealLoopTrack findRealLoopTrack(String trackId) {
        if (trackId == null || trackId.isBlank()) {
            return null;
        }
        // A9 (Q3.2): Look up from the Real Loops tab's already-scanned track list first (zero EDT rescan)
        if (cachedTracksSupplier != null) {
            List<RealLoopTrack> tabTracks = cachedTracksSupplier.get();
            if (tabTracks != null && !tabTracks.isEmpty()) {
                for (RealLoopTrack t : tabTracks) {
                    if (trackId.equals(t.id())) {
                        return t;
                    }
                }
                return null;
            }
        }
        if (realLoopsRepo == null) {
            return null;
        }
        // Fall back to repository's cached last scan before touching the filesystem
        List<RealLoopTrack> candidates = realLoopsRepo.hasScannedOnce()
                ? realLoopsRepo.lastScannedTracks()
                : realLoopsRepo.scanTracks();
        for (RealLoopTrack t : candidates) {
            if (trackId.equals(t.id())) {
                return t;
            }
        }
        return null;
    }

    private void fireProfileChanged() {
        for (Runnable r : profileListeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        saveLastSessionNow();
        closed = true;
        autoSaveTimer.stop();
        decodeWorker.shutdownNow();
        voicingService.removeChangeListener(voicingChangeListener);
        if (fretboardViewService != null) {
            fretboardViewService.removeChangeListener(fretboardChangeListener);
        }
        if (mrtConsole != null) {
            mrtConsole.removeSettingsChangeListener(mrtChangeListener);
        }
        if (engineChangeSub != null) {
            try {
                engineChangeSub.close();
            } catch (Exception ignored) {
            }
        }
        if (arrangementLoadedSub != null) {
            try {
                arrangementLoadedSub.close();
            } catch (Exception ignored) {
            }
        }
    }
}
