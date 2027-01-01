package com.studio.fm9.automation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;

import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationFrame;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationSlot;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ParamDelta;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;

/**
 * Phase C — Sync Energy engine: maps live MRT3 {@code GlideEngine} energy ({@code 0.0..1.0},
 * bridged via {@link StudioEvent.EnergyGlideEvent}) to:
 * <ul>
 *   <li><b>Mode A — Continuous Tone Morph:</b> zero-gap parameter morphing centered at neutral
 *       {@code Groove = 0.45} ({@link EnergyMorphPreset#AMBIENT_BLOOM} default with zero Drive/Amp
 *       mutation; {@link EnergyMorphPreset#DYNAMIC_LEAD_PUSH} strictly opt-in with inverse
 *       {@code DISTORT_LEVEL} compensation), smoothed with {@code tau ≈ 180 ms} exponential glide
 *       and submitted to {@link Fm9ParameterArbitrator} slot {@link ModulationSlot#ENERGY}.</li>
 *   <li><b>Mode B — Beat-1 Quantized Scene Switching:</b> queues energy-band FM9 scene changes
 *       and fires strictly on Beat 1 / {@link StudioEvent.SectionChangedEvent} while yielding for
 *       {@code 20 s} on physical FM9 hardware footswitch stomps.</li>
 * </ul>
 */
public final class Fm9EnergySyncEngine implements AutoCloseable {

    public static final double NEUTRAL_ENERGY = 0.45;
    public static final double SMOOTHING_TAU_SEC = 0.180;
    private static final double BAND_HYSTERESIS = 0.025;
    private static final double SUBTLE_POLISH_SCALE = 0.38;

    // Verified FW 13.00 PIDs
    private static final int PID_DELAY_MIX = 0;
    private static final int PID_DELAY_FEED = 14;
    private static final int PID_DELAY_MSTRFDBK = 32;
    private static final int PID_REVERB_MIX = 0;
    private static final int PID_REVERB_TIME = 11;
    private static final int PID_PLEX_MIX = 73;
    private static final int PID_PLEX_LEVEL = 74;
    private static final int PID_MULTITAP_MIX = 31;
    private static final int PID_RESONATOR_LEVEL = 34;
    private static final int PID_SYNTH_LEVEL = 24;
    private static final int PID_PITCH_LEVEL = 39;
    private static final int PID_FUZZ_DRIVE = 1;
    private static final int PID_DISTORT_LEVEL = 1;
    private static final int PID_DISTORT_DRIVE = 11;
    private static final int PID_DISTORT_TRIM = 53;

    public enum EnergyMorphPreset {
        AMBIENT_BLOOM("ambient_bloom", "Ambient Bloom"),
        SUBTLE_POLISH("subtle_polish", "Subtle Studio Polish"),
        DYNAMIC_LEAD_PUSH("dynamic_lead_push", "Dynamic Lead Push"),
        OFF("off", "Off");

        private final String wireKey;
        private final String displayLabel;

        EnergyMorphPreset(String wireKey, String displayLabel) {
            this.wireKey = wireKey;
            this.displayLabel = displayLabel;
        }

        public String wireKey() {
            return wireKey;
        }

        public String displayLabel() {
            return displayLabel;
        }

        public static EnergyMorphPreset fromWireKey(String key) {
            if (key == null || key.isBlank()) {
                return AMBIENT_BLOOM;
            }
            String k = key.strip().toLowerCase(Locale.ROOT);
            for (EnergyMorphPreset p : values()) {
                if (p.wireKey.equals(k) || p.name().equalsIgnoreCase(k)) {
                    return p;
                }
            }
            return AMBIENT_BLOOM;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public enum EnergyBand {
        QUIET("Quiet"),
        GROOVE("Groove"),
        BUILD("Build"),
        PEAK("Peak");

        private final String label;

        EnergyBand(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static EnergyBand fromEnergy(double energy) {
            double e = Math.clamp(Double.isFinite(energy) ? energy : NEUTRAL_ENERGY, 0.0, 1.0);
            if (e < 0.30) {
                return QUIET;
            }
            if (e < 0.58) {
                return GROOVE;
            }
            if (e < 0.82) {
                return BUILD;
            }
            return PEAK;
        }
    }

    /** 4-band FM9 scene mapping ({@code 0 = Keep / Unassigned}, {@code 1..8 = FM9 Scene}). */
    public record SceneBandMap(
            int quietScene,
            int grooveScene,
            int buildScene,
            int peakScene
    ) {
        public SceneBandMap {
            quietScene = Math.clamp(quietScene, 0, 8);
            grooveScene = Math.clamp(grooveScene, 0, 8);
            buildScene = Math.clamp(buildScene, 0, 8);
            peakScene = Math.clamp(peakScene, 0, 8);
        }

        public static SceneBandMap defaults() {
            return new SceneBandMap(1, 1, 2, 2);
        }

        public int sceneFor(EnergyBand band) {
            return switch (band) {
                case QUIET -> quietScene;
                case GROOVE -> grooveScene;
                case BUILD -> buildScene;
                case PEAK -> peakScene;
            };
        }

        public SceneBandMap withBandScene(EnergyBand band, int scene0To8) {
            int s = Math.clamp(scene0To8, 0, 8);
            return switch (band) {
                case QUIET -> new SceneBandMap(s, grooveScene, buildScene, peakScene);
                case GROOVE -> new SceneBandMap(quietScene, s, buildScene, peakScene);
                case BUILD -> new SceneBandMap(quietScene, grooveScene, s, peakScene);
                case PEAK -> new SceneBandMap(quietScene, grooveScene, buildScene, s);
            };
        }

        /** Auto-seeds Quiet / Groove / Build / Peak scenes from the live FM9 preset's scene names. */
        public static SceneBandMap autoSeedFromScenes(List<Fm9SceneInfo> scenes) {
            if (scenes == null || scenes.isEmpty()) {
                return defaults();
            }
            int quiet = findFirstMatchingScene(scenes, "clean", "acoustic", "quiet", "ambient", "pad", "space");
            int groove = findFirstMatchingScene(scenes, "comp", "rhythm", "groove", "jazz", "chord", "verse", "clean");
            int build = findFirstMatchingScene(scenes, "crunch", "drive", "build", "gain", "dirty", "edge");
            int peak = findFirstMatchingScene(scenes, "lead", "solo", "peak", "boost", "heavy", "shred", "climax");

            if (quiet == 0) {
                quiet = 1;
            }
            if (groove == 0) {
                groove = quiet;
            }
            if (peak == 0) {
                peak = build != 0 ? build : Math.min(2, scenes.size());
            }
            if (build == 0) {
                build = peak;
            }
            return new SceneBandMap(quiet, groove, build, peak);
        }

        private static int findFirstMatchingScene(List<Fm9SceneInfo> scenes, String... keywords) {
            for (String kw : keywords) {
                for (Fm9SceneInfo sc : scenes) {
                    if (sc == null || sc.name().isBlank()) {
                        continue;
                    }
                    String lower = sc.name().toLowerCase(Locale.ROOT);
                    for (String tok : lower.split("[^a-z0-9]+")) {
                        if (tok.equals(kw)) {
                            return sc.number();
                        }
                    }
                }
            }
            return 0;
        }
    }

    public record EnergySyncStatus(
            boolean enabled,
            EnergyMorphPreset preset,
            int intensityPct,
            boolean beat1SceneEnabled,
            double rawEnergy,
            double smoothedEnergy,
            double bipolarFactor,
            String activeRungLabel,
            EnergyBand activeBand,
            int pendingBeat1Scene,
            double footswitchHoldRemainingSec,
            SceneBandMap sceneBandMap
    ) {
        public EnergySyncStatus {
            preset = preset == null ? EnergyMorphPreset.AMBIENT_BLOOM : preset;
            activeRungLabel = activeRungLabel == null ? "" : activeRungLabel;
            activeBand = activeBand == null ? EnergyBand.GROOVE : activeBand;
            sceneBandMap = sceneBandMap == null ? SceneBandMap.defaults() : sceneBandMap;
        }
    }

    private final Fm9ParameterArbitrator arbitrator;
    private final Fm9UnifiedCatalog catalog;
    private final StudioEventBus bus;
    private final IntConsumer onCommandBeat1Scene;
    private final DoubleSupplier footswitchHoldRemainingSecSupplier;
    private final LongSupplier nanoClock;
    private final boolean smoothTimerEnabled;
    private final ScheduledExecutorService smoothExecutor;
    private final List<AutoCloseable> subscriptions;
    private final List<Runnable> statusListeners = new CopyOnWriteArrayList<>();

    private final Object lock = new Object();
    private boolean enabled = false;
    private EnergyMorphPreset morphPreset = EnergyMorphPreset.AMBIENT_BLOOM;
    private int intensityPct = 65;
    private boolean beat1SceneEnabled = false;
    private SceneBandMap sceneBandMap = SceneBandMap.defaults();
    private boolean sceneBandMapUserEdited = false;
    private int seededPresetNumber = -1;

    private double rawEnergy = NEUTRAL_ENERGY;
    private double smoothedEnergy = NEUTRAL_ENERGY;
    private long lastSmoothNanos;
    private String activeRungLabel = "Groove";
    private EnergyBand activeBand = EnergyBand.GROOVE;
    private int pendingBeat1Scene = 0;
    private int lastPlayingBarIndex = -1;

    private FullRigSnapshot latestSnapshot;
    private Fm9GridModel latestGrid = Fm9GridModel.empty();
    private ScheduledFuture<?> smoothTask;
    private volatile boolean closed = false;

    public Fm9EnergySyncEngine(
            Fm9ParameterArbitrator arbitrator,
            Fm9UnifiedCatalog catalog,
            StudioEventBus bus,
            IntConsumer onCommandBeat1Scene,
            DoubleSupplier footswitchHoldRemainingSecSupplier
    ) {
        this(arbitrator, catalog, bus, onCommandBeat1Scene, footswitchHoldRemainingSecSupplier,
                System::nanoTime, true);
    }

    /** Deterministic test constructor allowing custom clock and optional background smoothing timer. */
    public Fm9EnergySyncEngine(
            Fm9ParameterArbitrator arbitrator,
            Fm9UnifiedCatalog catalog,
            StudioEventBus bus,
            IntConsumer onCommandBeat1Scene,
            DoubleSupplier footswitchHoldRemainingSecSupplier,
            LongSupplier nanoClock,
            boolean smoothTimerEnabled
    ) {
        this.arbitrator = Objects.requireNonNull(arbitrator, "arbitrator");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.bus = bus;
        this.onCommandBeat1Scene = onCommandBeat1Scene != null ? onCommandBeat1Scene : sc -> { };
        this.footswitchHoldRemainingSecSupplier = footswitchHoldRemainingSecSupplier != null
                ? footswitchHoldRemainingSecSupplier : () -> 0.0;
        this.nanoClock = nanoClock != null ? nanoClock : System::nanoTime;
        this.lastSmoothNanos = this.nanoClock.getAsLong();
        this.smoothTimerEnabled = smoothTimerEnabled;
        this.smoothExecutor = smoothTimerEnabled
                ? Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "fm9-energy-smooth");
                    t.setDaemon(true);
                    return t;
                })
                : null;

        if (bus != null) {
            this.subscriptions = List.of(
                    bus.subscribe(StudioEvent.EnergyGlideEvent.class, DeliveryMode.SYNC, this::onEnergyGlide),
                    bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, this::onBeatTick),
                    bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.SYNC, this::onSectionQueued),
                    bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, this::onSectionChanged),
                    bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, this::onTransportState)
            );
        } else {
            this.subscriptions = List.of();
        }
    }

    public void addStatusListener(Runnable listener) {
        if (listener != null) {
            statusListeners.add(listener);
        }
    }

    public void removeStatusListener(Runnable listener) {
        statusListeners.remove(listener);
    }

    public void configure(
            boolean enabled,
            EnergyMorphPreset preset,
            int intensityPct,
            boolean beat1SceneEnabled
    ) {
        ModulationFrame frameToPush;
        synchronized (lock) {
            this.enabled = enabled;
            this.morphPreset = preset == null ? EnergyMorphPreset.AMBIENT_BLOOM : preset;
            this.intensityPct = Math.clamp(intensityPct, 0, 100);
            this.beat1SceneEnabled = beat1SceneEnabled;
            if (!enabled || !beat1SceneEnabled) {
                this.pendingBeat1Scene = 0;
            } else {
                queueSceneIfBandDiffersLocked();
            }
            frameToPush = buildMorphFrameLocked();
            ensureSmoothingTimerLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.ENERGY, frameToPush);
        notifyStatusListeners();
    }

    public void setEnabled(boolean enabled) {
        synchronized (lock) {
            configure(enabled, this.morphPreset, this.intensityPct, this.beat1SceneEnabled);
        }
    }

    public void setMorphPreset(EnergyMorphPreset preset) {
        synchronized (lock) {
            configure(this.enabled, preset, this.intensityPct, this.beat1SceneEnabled);
        }
    }

    public void setIntensityPct(int pct) {
        synchronized (lock) {
            configure(this.enabled, this.morphPreset, pct, this.beat1SceneEnabled);
        }
    }

    public void setBeat1SceneEnabled(boolean enabled) {
        synchronized (lock) {
            configure(this.enabled, this.morphPreset, this.intensityPct, enabled);
        }
    }

    public void setSceneBandMap(SceneBandMap map) {
        if (map == null) {
            return;
        }
        synchronized (lock) {
            this.sceneBandMap = map;
            this.sceneBandMapUserEdited = true;
            if (enabled && beat1SceneEnabled) {
                queueSceneIfBandDiffersLocked();
            }
        }
        notifyStatusListeners();
    }

    public void autoSeedSceneBandMapFromRig() {
        synchronized (lock) {
            if (latestSnapshot != null && latestSnapshot.connected()) {
                this.sceneBandMap = SceneBandMap.autoSeedFromScenes(latestSnapshot.scenes());
                this.sceneBandMapUserEdited = false;
                this.seededPresetNumber = latestSnapshot.presetNumber();
                if (enabled && beat1SceneEnabled) {
                    queueSceneIfBandDiffersLocked();
                }
            }
        }
        notifyStatusListeners();
    }

    /** Called by {@code Fm9WorkbenchController} whenever a fresh {@link FullRigSnapshot} lands. */
    public void onRigSnapshotUpdated(FullRigSnapshot snapshot) {
        if (closed) {
            return;
        }
        ModulationFrame frameToPush;
        synchronized (lock) {
            this.latestSnapshot = snapshot;
            if (snapshot != null && snapshot.connected()) {
                this.latestGrid = Fm9GridModel.fromSnapshot(snapshot, catalog);
                if (!sceneBandMapUserEdited && snapshot.presetNumber() != seededPresetNumber) {
                    this.sceneBandMap = SceneBandMap.autoSeedFromScenes(snapshot.scenes());
                    this.seededPresetNumber = snapshot.presetNumber();
                }
                if (pendingBeat1Scene == snapshot.activeScene()) {
                    pendingBeat1Scene = 0;
                }
            } else {
                this.latestGrid = Fm9GridModel.empty();
            }
            frameToPush = buildMorphFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.ENERGY, frameToPush);
        notifyStatusListeners();
    }

    public EnergySyncStatus status() {
        double hold = Math.max(0.0, footswitchHoldRemainingSecSupplier.getAsDouble());
        synchronized (lock) {
            return new EnergySyncStatus(
                    enabled,
                    morphPreset,
                    intensityPct,
                    beat1SceneEnabled,
                    rawEnergy,
                    smoothedEnergy,
                    computeBipolarFactor(smoothedEnergy),
                    activeRungLabel,
                    activeBand,
                    pendingBeat1Scene,
                    hold,
                    sceneBandMap
            );
        }
    }

    /**
     * Pure bipolar curve centered cleanly at neutral {@code Groove = 0.45}:
     * {@code 0.0 -> -1.0}, {@code 0.45 -> 0.0}, {@code 1.0 -> +1.0}.
     */
    public static double computeBipolarFactor(double energy0To1) {
        double e = Math.clamp(Double.isFinite(energy0To1) ? energy0To1 : NEUTRAL_ENERGY, 0.0, 1.0);
        if (Math.abs(e - NEUTRAL_ENERGY) < 1e-6) {
            return 0.0;
        }
        if (e < NEUTRAL_ENERGY) {
            return (e - NEUTRAL_ENERGY) / NEUTRAL_ENERGY;
        }
        return (e - NEUTRAL_ENERGY) / (1.0 - NEUTRAL_ENERGY);
    }

    /** Deterministic test helper advancing the {@code tau ≈ 180 ms} exponential smoother. */
    public void advanceSmoothingStepForTest() {
        runSmoothingTick();
    }

    /** Deterministic test helper snapping {@code smoothedEnergy} immediately to {@code rawEnergy}. */
    public void snapSmoothingForTest() {
        ModulationFrame frameToPush;
        synchronized (lock) {
            this.smoothedEnergy = this.rawEnergy;
            this.lastSmoothNanos = nanoClock.getAsLong();
            frameToPush = buildMorphFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.ENERGY, frameToPush);
    }

    // ------------------------------------------------------------------
    // Event Bus Handlers
    // ------------------------------------------------------------------

    private void onEnergyGlide(StudioEvent.EnergyGlideEvent ev) {
        if (closed || ev == null) {
            return;
        }
        long now = nanoClock.getAsLong();
        ModulationFrame frameToPush;
        synchronized (lock) {
            this.rawEnergy = Math.clamp(ev.normalizedEnergy(), 0.0, 1.0);
            if (!ev.activeRungLabel().isBlank()) {
                this.activeRungLabel = ev.activeRungLabel();
            }
            this.activeBand = resolveBandWithHysteresis(this.activeBand, this.rawEnergy);
            stepSmoothingLocked(now);
            if (enabled && beat1SceneEnabled) {
                queueSceneIfBandDiffersLocked();
            }
            frameToPush = buildMorphFrameLocked();
            ensureSmoothingTimerLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.ENERGY, frameToPush);
        notifyStatusListeners();
    }

    private void onBeatTick(StudioEvent.BeatTickEvent ev) {
        if (closed || ev == null) {
            return;
        }
        int sceneToFire = 0;
        synchronized (lock) {
            if (!ev.playing()) {
                lastPlayingBarIndex = -1;
                return;
            }
            boolean isNewBarDownbeat = (lastPlayingBarIndex >= 0 && ev.barIndex() != lastPlayingBarIndex)
                    || (lastPlayingBarIndex < 0 && ev.beatInBar() == 0);
            lastPlayingBarIndex = ev.barIndex();
            if (isNewBarDownbeat && enabled && beat1SceneEnabled && pendingBeat1Scene > 0) {
                sceneToFire = consumePendingSceneIfAllowedLocked();
            }
        }
        if (sceneToFire > 0) {
            onCommandBeat1Scene.accept(sceneToFire);
            notifyStatusListeners();
        }
    }

    private void onSectionQueued(StudioEvent.SectionQueuedEvent ev) {
        // SectionQueuedEvent can precede a ladder Pre-Swell EnergyGlideEvent; nothing to fire mid-bar!
    }

    private void onSectionChanged(StudioEvent.SectionChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        int sceneToFire = 0;
        synchronized (lock) {
            lastPlayingBarIndex = 0;
            if (enabled && beat1SceneEnabled && pendingBeat1Scene > 0) {
                sceneToFire = consumePendingSceneIfAllowedLocked();
            }
        }
        if (sceneToFire > 0) {
            onCommandBeat1Scene.accept(sceneToFire);
            notifyStatusListeners();
        }
    }

    private void onTransportState(StudioEvent.TransportStateEvent ev) {
        if (closed || ev == null) {
            return;
        }
        if (!ev.playing()) {
            synchronized (lock) {
                lastPlayingBarIndex = -1;
            }
        }
    }

    // ------------------------------------------------------------------
    // Internal Composition & Smoothing
    // ------------------------------------------------------------------

    private void runSmoothingTick() {
        if (closed) {
            return;
        }
        long now = nanoClock.getAsLong();
        ModulationFrame frameToPush = null;
        synchronized (lock) {
            double before = smoothedEnergy;
            stepSmoothingLocked(now);
            if (Math.abs(smoothedEnergy - before) > 1e-4) {
                frameToPush = buildMorphFrameLocked();
            }
            ensureSmoothingTimerLocked();
        }
        if (frameToPush != null) {
            arbitrator.setSlotContribution(ModulationSlot.ENERGY, frameToPush);
        }
    }

    private void stepSmoothingLocked(long nowNanos) {
        double dtSec = Math.max(0.0, (nowNanos - lastSmoothNanos) / 1_000_000_000.0);
        lastSmoothNanos = nowNanos;
        if (dtSec <= 0.0) {
            return;
        }
        if (dtSec >= 1.5) {
            smoothedEnergy = rawEnergy;
            return;
        }
        double alpha = 1.0 - Math.exp(-dtSec / SMOOTHING_TAU_SEC);
        smoothedEnergy += alpha * (rawEnergy - smoothedEnergy);
        if (Math.abs(rawEnergy - smoothedEnergy) < 0.002) {
            smoothedEnergy = rawEnergy;
        }
    }

    private void ensureSmoothingTimerLocked() {
        if (!smoothTimerEnabled || smoothExecutor == null || closed) {
            return;
        }
        boolean needsSmoothing = enabled
                && morphPreset != EnergyMorphPreset.OFF
                && Math.abs(rawEnergy - smoothedEnergy) >= 0.002;
        if (needsSmoothing) {
            if (smoothTask == null || smoothTask.isCancelled() || smoothTask.isDone()) {
                try {
                    smoothTask = smoothExecutor.scheduleWithFixedDelay(
                            this::runSmoothingTick, 50L, 50L, TimeUnit.MILLISECONDS);
                } catch (Exception ignored) {
                }
            }
        } else if (smoothTask != null) {
            smoothTask.cancel(false);
            smoothTask = null;
        }
    }

    private void queueSceneIfBandDiffersLocked() {
        int target = sceneBandMap.sceneFor(activeBand);
        if (target < 1 || target > 8) {
            pendingBeat1Scene = 0;
            return;
        }
        int liveScene = (latestSnapshot != null && latestSnapshot.connected())
                ? latestSnapshot.activeScene()
                : -1;
        if (liveScene > 0 && target == liveScene) {
            pendingBeat1Scene = 0;
        } else {
            pendingBeat1Scene = target;
        }
    }

    private int consumePendingSceneIfAllowedLocked() {
        int target = pendingBeat1Scene;
        if (target < 1 || target > 8) {
            pendingBeat1Scene = 0;
            return 0;
        }
        // Design §5.3: Hardware footswitch stomps arm a 20 s manual takeover hold!
        if (footswitchHoldRemainingSecSupplier.getAsDouble() > 0.0) {
            return 0;
        }
        int liveScene = (latestSnapshot != null && latestSnapshot.connected())
                ? latestSnapshot.activeScene()
                : -1;
        pendingBeat1Scene = 0;
        if (liveScene > 0 && target == liveScene) {
            return 0;
        }
        return target;
    }

    private ModulationFrame buildMorphFrameLocked() {
        if (!enabled || morphPreset == EnergyMorphPreset.OFF || intensityPct <= 0
                || latestSnapshot == null || !latestSnapshot.connected()) {
            return ModulationFrame.EMPTY;
        }
        double factor = computeBipolarFactor(smoothedEnergy);
        double scale = (intensityPct / 100.0)
                * (morphPreset == EnergyMorphPreset.SUBTLE_POLISH ? SUBTLE_POLISH_SCALE : 1.0);
        if (Math.abs(factor) < 1e-4 || scale <= 0.0) {
            return ModulationFrame.EMPTY;
        }

        boolean includeGainMorph = (morphPreset == EnergyMorphPreset.DYNAMIC_LEAD_PUSH);
        List<ParamDelta> deltas = new ArrayList<>();

        for (RigBlockSnapshot blk : latestSnapshot.blocks()) {
            if (blk.bypassed()) {
                continue;
            }
            int eid = blk.effectId();
            boolean parallelWet = Fm9ParameterArbitrator.isBlockParallelWetOnly(blk, latestGrid);

            switch (blk.family()) {
                case "DELAY" -> {
                    if (!parallelWet) {
                        addIfActive(deltas, blk, "DELAY_MIX", PID_DELAY_MIX,
                                bipolarOffset(-6.0, 14.0, factor, scale));
                    }
                    DecodedParamValue feedPv = blk.params().get("DELAY_FEED");
                    if (feedPv != null && feedPv.activeOnSubtype()) {
                        deltas.add(ParamDelta.additive(eid, PID_DELAY_FEED,
                                bipolarOffset(-5.0, 14.0, factor, scale)));
                    } else {
                        addIfActive(deltas, blk, "DELAY_MSTRFDBK", PID_DELAY_MSTRFDBK,
                                bipolarOffset(-8.0, 22.0, factor, scale));
                    }
                }
                case "REVERB" -> {
                    if (!parallelWet) {
                        addIfActive(deltas, blk, "REVERB_MIX", PID_REVERB_MIX,
                                bipolarOffset(-5.0, 12.0, factor, scale));
                    }
                    addIfActive(deltas, blk, "REVERB_TIME", PID_REVERB_TIME,
                            bipolarOffset(-0.4, 1.8, factor, scale));
                }
                case "PLEX" -> {
                    if (!parallelWet) {
                        addIfActive(deltas, blk, "PLEX_MIX", PID_PLEX_MIX,
                                bipolarOffset(-6.0, 15.0, factor, scale));
                    } else {
                        addIfActive(deltas, blk, "PLEX_LEVEL", PID_PLEX_LEVEL,
                                bipolarOffset(-2.5, 2.0, factor, scale));
                    }
                }
                case "MULTITAP" -> {
                    if (!parallelWet) {
                        addIfActive(deltas, blk, "MULTITAP_MIX", PID_MULTITAP_MIX,
                                bipolarOffset(-5.0, 12.0, factor, scale));
                    }
                }
                case "RESONATOR" -> addIfActive(deltas, blk, "RESONATOR_LEVEL", PID_RESONATOR_LEVEL,
                        bipolarOffset(-3.0, 2.5, factor, scale));
                case "SYNTH" -> addIfActive(deltas, blk, "SYNTH_LEVEL", PID_SYNTH_LEVEL,
                        bipolarOffset(-3.5, 2.5, factor, scale));
                case "PITCH" -> addIfActive(deltas, blk, "PITCH_LEVEL", PID_PITCH_LEVEL,
                        bipolarOffset(-2.5, 2.0, factor, scale));
                case "DRIVE" -> {
                    if (includeGainMorph) {
                        addIfActive(deltas, blk, "FUZZ_DRIVE", PID_FUZZ_DRIVE,
                                bipolarOffset(-0.8, 1.8, factor, scale));
                    }
                }
                case "AMP" -> {
                    if (includeGainMorph) {
                        addIfActive(deltas, blk, "DISTORT_DRIVE", PID_DISTORT_DRIVE,
                                bipolarOffset(-0.6, 1.5, factor, scale));
                        addIfActive(deltas, blk, "DISTORT_TRIM", PID_DISTORT_TRIM,
                                bipolarOffset(-0.15, 0.45, factor, scale));
                        // Conservative inverse level compensation prevents USB clipping on Peak push!
                        addIfActive(deltas, blk, "DISTORT_LEVEL", PID_DISTORT_LEVEL,
                                bipolarOffset(0.5, -1.5, factor, scale));
                    }
                }
                default -> {
                }
            }
        }
        return ModulationFrame.of(deltas);
    }

    private static void addIfActive(
            List<ParamDelta> out,
            RigBlockSnapshot blk,
            String paramName,
            int pid,
            double delta
    ) {
        if (Math.abs(delta) < 1e-6) {
            return;
        }
        DecodedParamValue pv = blk.params().get(paramName);
        if (pv != null && pv.activeOnSubtype() && !pv.modifierDriven()) {
            out.add(ParamDelta.additive(blk.effectId(), pid, delta));
        }
    }

    private static double bipolarOffset(double quietDelta, double peakDelta, double factor, double scale) {
        if (factor < 0.0) {
            return quietDelta * (-factor) * scale;
        }
        return peakDelta * factor * scale;
    }

    private static EnergyBand resolveBandWithHysteresis(EnergyBand current, double energy) {
        double e = Math.clamp(energy, 0.0, 1.0);
        if (current == null) {
            return EnergyBand.fromEnergy(e);
        }
        return switch (current) {
            case QUIET -> e >= 0.30 + BAND_HYSTERESIS ? EnergyBand.fromEnergy(e) : EnergyBand.QUIET;
            case GROOVE -> (e < 0.30 - BAND_HYSTERESIS || e >= 0.58 + BAND_HYSTERESIS)
                    ? EnergyBand.fromEnergy(e) : EnergyBand.GROOVE;
            case BUILD -> (e < 0.58 - BAND_HYSTERESIS || e >= 0.82 + BAND_HYSTERESIS)
                    ? EnergyBand.fromEnergy(e) : EnergyBand.BUILD;
            case PEAK -> e < 0.82 - BAND_HYSTERESIS ? EnergyBand.fromEnergy(e) : EnergyBand.PEAK;
        };
    }

    private void notifyStatusListeners() {
        for (Runnable r : statusListeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        synchronized (lock) {
            if (smoothTask != null) {
                smoothTask.cancel(false);
                smoothTask = null;
            }
        }
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
        arbitrator.clearSlot(ModulationSlot.ENERGY);
        if (smoothExecutor != null) {
            smoothExecutor.shutdownNow();
        }
    }
}
