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
import java.util.function.LongSupplier;

import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.CadenceMemory;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionAssessment;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionPreset;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationFrame;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationSlot;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ParamDelta;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;

/**
 * Phase D — Phrase-Aware &amp; Tension-Aware FX engine:
 * <ol>
 *   <li><b>4/8-Bar &amp; Section Turnaround Bloom + Pre-Swell:</b> defaults to
 *       {@link TurnaroundSendMode#BASELINE_RELATIVE} with 1-click FW 13.00
 *       {@link TurnaroundSendMode#AUX_SEND_THROW} driving Input-Gain PIDs ({@code DELAY_GAIN} 27,
 *       {@code REVERB_GAIN} 23, {@code PLEX_INGAIN} 50, {@code MULTITAP_INGAIN} 36,
 *       {@code PITCH_GAIN} 43, {@code RESONATOR_INGAIN} 2) and snapping closed on Beat 1 for
 *       natural tail spillover.</li>
 *   <li><b>Harmonic Tension Following:</b> delegates to {@link Fm9HarmonicTensionAnalyzer} on
 *       {@link StudioEvent.ChordChangedEvent} ({@code V7→I}, {@code sus}, {@code dim}, modal
 *       interchange, deceptive {@code V7→vi}) and feeds {@link ModulationSlot#HARMONIC_TENSION}.</li>
 *   <li><b>8–32 Bar Type-II Long-Arc Motion:</b> bar-locked raised-cosine sweeps on
 *       {@code FORMANT_CTRL} (4), {@code FILTER_FREQ} (1), {@code PLEX_FILTERFREQ} (83),
 *       {@code MULTITAP_FREQ} (107), {@code PHASER_BIAS} (10), {@code DELAY_DIFFUSE} (49),
 *       and {@code PLEX_DIFFUSION} (57) in perceptual log2-octave space.</li>
 *   <li><b>Transport Stop &amp; Approximate Clock Hygiene:</b> decays all phrase &amp; tension
 *       deltas smoothly over {@code 400 ms} back to clean hardware baseline (including restoring
 *       Aux-Send Input Gains to {@code 100%}) whenever transport stops or goes silent for
 *       {@code > 500 ms}.</li>
 * </ol>
 */
public final class Fm9PhraseClockAndArcs implements AutoCloseable {

    public static final long TICK_SILENCE_TIMEOUT_NANOS = 500_000_000L;
    public static final long STOP_DECAY_NANOS = 400_000_000L;
    private static final double APPROX_MAX_BEAT_STEP = 0.25;

    // Verified FW 13.00 PIDs
    private static final int PID_DELAY_MIX = 0;
    private static final int PID_DELAY_FEED = 14;
    private static final int PID_DELAY_GAIN = 27;
    private static final int PID_DELAY_MSTRFDBK = 32;
    private static final int PID_DELAY_DIFFUSE = 49;

    private static final int PID_REVERB_MIX = 0;
    private static final int PID_REVERB_TIME = 11;
    private static final int PID_REVERB_GAIN = 23;

    private static final int PID_PLEX_INGAIN = 50;
    private static final int PID_PLEX_DIFFUSION = 57;
    private static final int PID_PLEX_MIX = 73;
    private static final int PID_PLEX_LEVEL = 74;
    private static final int PID_PLEX_FILTERFREQ = 83;

    private static final int PID_MULTITAP_MIX = 31;
    private static final int PID_MULTITAP_INGAIN = 36;
    private static final int PID_MULTITAP_FREQ = 107;

    private static final int PID_PITCH_GAIN = 43;

    private static final int PID_RESONATOR_INGAIN = 2;
    private static final int PID_RESONATOR_LEVEL = 34;

    private static final int PID_FORMANT_CTRL = 4;
    private static final int PID_FILTER_FREQ = 1;
    private static final int PID_PHASER_BIAS = 10;

    public enum TurnaroundSendMode {
        BASELINE_RELATIVE("baseline_relative", "Baseline-Relative"),
        AUX_SEND_THROW("aux_send_throw", "Aux-Send Throw");

        private final String wireKey;
        private final String displayLabel;

        TurnaroundSendMode(String wireKey, String displayLabel) {
            this.wireKey = wireKey;
            this.displayLabel = displayLabel;
        }

        public String wireKey() {
            return wireKey;
        }

        public String displayLabel() {
            return displayLabel;
        }

        public static TurnaroundSendMode fromWireKey(String key) {
            if (key == null || key.isBlank()) {
                return BASELINE_RELATIVE;
            }
            String k = key.strip().toLowerCase(Locale.ROOT);
            for (TurnaroundSendMode m : values()) {
                if (m.wireKey.equals(k) || m.name().equalsIgnoreCase(k)) {
                    return m;
                }
            }
            return BASELINE_RELATIVE;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public enum PhraseLengthMode {
        FOUR_BARS("4_bars", "4 Bars", 4),
        EIGHT_BARS("8_bars", "8 Bars", 8),
        SECTION("section", "Section End", 0);

        private final String wireKey;
        private final String displayLabel;
        private final int fixedBars;

        PhraseLengthMode(String wireKey, String displayLabel, int fixedBars) {
            this.wireKey = wireKey;
            this.displayLabel = displayLabel;
            this.fixedBars = fixedBars;
        }

        public String wireKey() {
            return wireKey;
        }

        public String displayLabel() {
            return displayLabel;
        }

        public int fixedBars() {
            return fixedBars;
        }

        public static PhraseLengthMode fromWireKey(String key) {
            if (key == null || key.isBlank()) {
                return EIGHT_BARS;
            }
            String k = key.strip().toLowerCase(Locale.ROOT);
            for (PhraseLengthMode m : values()) {
                if (m.wireKey.equals(k) || m.name().equalsIgnoreCase(k)) {
                    return m;
                }
            }
            return EIGHT_BARS;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public record PhraseFxStatus(
            boolean enabled,
            boolean playing,
            int barInPhrase1Based,
            int phraseLengthBars,
            double bloomAlpha,
            boolean preSwellActive,
            double longArcPhase0To1,
            double tensionScore,
            String cadenceLabel,
            String telemetrySummary
    ) {
        public PhraseFxStatus {
            cadenceLabel = cadenceLabel == null ? "" : cadenceLabel;
            telemetrySummary = telemetrySummary == null ? "" : telemetrySummary;
        }
    }

    private final Fm9ParameterArbitrator arbitrator;
    private final Fm9UnifiedCatalog catalog;
    private final LongSupplier nanoClock;
    private final boolean watchdogEnabled;
    private final ScheduledExecutorService watchdogExecutor;
    private final List<AutoCloseable> subscriptions;
    private final List<Runnable> statusListeners = new CopyOnWriteArrayList<>();

    private final Object lock = new Object();
    private boolean enabled = false;
    private boolean turnaroundBloomEnabled = true;
    private TurnaroundSendMode sendMode = TurnaroundSendMode.BASELINE_RELATIVE;
    private int auxSendIdleFloorPct = 25;
    private PhraseLengthMode phraseLengthMode = PhraseLengthMode.EIGHT_BARS;
    private boolean harmonicTensionEnabled = true;
    private TensionPreset tensionPreset = TensionPreset.AMBIENT_JAM;
    private boolean longArcEnabled = false;
    private int longArcBars = 16;
    private int phraseIntensityPct = 65;

    // Musical clock & form state
    private int activeSectionBars = 8;
    private int beatsPerBar = 4;
    private boolean playing = false;
    private long lastPlayingTickNanos = Long.MIN_VALUE;
    private long decayStartNanos = Long.MIN_VALUE;
    private double decayFactor = 0.0; // 1.0 when playing, smoothly decays 1.0 -> 0.0 over 400 ms on stop

    private int lastTickBarIndex = -1;
    private double lastBeatInBarProgress = 0.0;
    private long cumulativePlayingBars = 0L;
    private int barInPhrase0Based = 0;
    private double currentBloomAlpha = 0.0;
    private double prevBloomAlpha = 0.0;
    private boolean beat1SnapThisTick = false;

    // SectionQueuedEvent Pre-Swell ramp state
    private boolean preSwellActive = false;
    private double preSwellStartAlpha = 0.0;
    private double preSwellTotalBeats = 4.0;
    private double preSwellElapsedBeats = 0.0;
    private double lastTotalBeatPos = Double.NaN;

    // Harmonic tension state
    private ParsedKeyMode activeKeyMode;
    private ActiveChord currentChord;
    private ActiveChord nextChord;
    private CadenceMemory cadenceMemory = CadenceMemory.EMPTY;
    private TensionAssessment currentTension = TensionAssessment.SETTLED;

    // Rig state
    private FullRigSnapshot latestSnapshot;
    private Fm9GridModel latestGrid = Fm9GridModel.empty();
    private ScheduledFuture<?> watchdogTask;
    private volatile boolean closed = false;

    public Fm9PhraseClockAndArcs(
            Fm9ParameterArbitrator arbitrator,
            Fm9UnifiedCatalog catalog,
            StudioEventBus bus
    ) {
        this(arbitrator, catalog, bus, System::nanoTime, true);
    }

    /** Deterministic test constructor with injectable clock and optional background stop-decay watchdog. */
    public Fm9PhraseClockAndArcs(
            Fm9ParameterArbitrator arbitrator,
            Fm9UnifiedCatalog catalog,
            StudioEventBus bus,
            LongSupplier nanoClock,
            boolean watchdogEnabled
    ) {
        this.arbitrator = Objects.requireNonNull(arbitrator, "arbitrator");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.nanoClock = nanoClock != null ? nanoClock : System::nanoTime;
        this.watchdogEnabled = watchdogEnabled;
        this.watchdogExecutor = watchdogEnabled
                ? Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "fm9-phrase-watchdog");
                    t.setDaemon(true);
                    return t;
                })
                : null;

        if (bus != null) {
            this.subscriptions = List.of(
                    bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, this::onBeatTick),
                    bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.SYNC, this::onSectionQueued),
                    bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, this::onSectionChanged),
                    bus.subscribe(StudioEvent.ArrangementLoadedEvent.class, DeliveryMode.SYNC, this::onArrangementLoaded),
                    bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.SYNC, this::onHarmonicEngineChanged),
                    bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, this::onTransportState),
                    bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, this::onChordChanged),
                    bus.subscribe(StudioEvent.KeyContextChangedEvent.class, DeliveryMode.SYNC, this::onKeyContextChanged)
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
            boolean turnaroundBloomEnabled,
            TurnaroundSendMode sendMode,
            int auxSendIdleFloorPct,
            PhraseLengthMode phraseLengthMode,
            boolean harmonicTensionEnabled,
            TensionPreset tensionPreset,
            boolean longArcEnabled,
            int longArcBars,
            int phraseIntensityPct
    ) {
        ModulationFrame phraseFrame;
        ModulationFrame tensionFrame;
        synchronized (lock) {
            this.enabled = enabled;
            this.turnaroundBloomEnabled = turnaroundBloomEnabled;
            this.sendMode = sendMode == null ? TurnaroundSendMode.BASELINE_RELATIVE : sendMode;
            this.auxSendIdleFloorPct = Math.clamp(auxSendIdleFloorPct, 10, 60);
            this.phraseLengthMode = phraseLengthMode == null ? PhraseLengthMode.EIGHT_BARS : phraseLengthMode;
            this.harmonicTensionEnabled = harmonicTensionEnabled;
            this.tensionPreset = tensionPreset == null ? TensionPreset.AMBIENT_JAM : tensionPreset;
            this.longArcEnabled = longArcEnabled;
            this.longArcBars = normalizeLongArcBars(longArcBars);
            this.phraseIntensityPct = Math.clamp(phraseIntensityPct, 0, 100);

            phraseFrame = buildPhraseFrameLocked(false);
            tensionFrame = buildTensionFrameLocked();
            ensureWatchdogLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
        notifyStatusListeners();
    }

    public void onRigSnapshotUpdated(FullRigSnapshot snapshot) {
        if (closed) {
            return;
        }
        ModulationFrame phraseFrame;
        ModulationFrame tensionFrame;
        synchronized (lock) {
            this.latestSnapshot = snapshot;
            this.latestGrid = (snapshot != null && snapshot.connected())
                    ? Fm9GridModel.fromSnapshot(snapshot, catalog)
                    : Fm9GridModel.empty();
            phraseFrame = buildPhraseFrameLocked(false);
            tensionFrame = buildTensionFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
    }

    /**
     * Canonical deterministic turnaround bloom curve {@code [0.0..1.0]}:
     * <ul>
     *   <li>Bars {@code 1..(N-2)}: {@code 0.0}</li>
     *   <li>Bar {@code N-1}: gentle {@code 0.0 → 0.28} pre-lift</li>
     *   <li>Bar {@code N} (Turnaround bar): progressive cubic swell {@code 0.28 → 1.0}</li>
     *   <li>Next Bar 1 Beat 1: snaps crisply back to {@code 0.0}</li>
     * </ul>
     */
    public static double computeTurnaroundBloomAlpha(
            int barInPhrase0Based,
            int phraseBars,
            double barProgress0To1
    ) {
        int n = Math.max(2, phraseBars);
        int barNum = Math.floorMod(barInPhrase0Based, n) + 1;
        double t = Math.clamp(Double.isFinite(barProgress0To1) ? barProgress0To1 : 0.0, 0.0, 1.0);
        if (barNum <= n - 2) {
            return 0.0;
        }
        if (barNum == n - 1) {
            return 0.28 * t;
        }
        // Bar N: smooth progressive cubic turnaround swell 0.28 -> 1.0
        double curve = 0.30 * t + 0.70 * t * t * t;
        return Math.clamp(0.28 + 0.72 * curve, 0.0, 1.0);
    }

    /** Deterministic test helper advancing the transport-stop 400 ms smooth decay / 500 ms silence watchdog. */
    public void tickWatchdogForTest() {
        runWatchdogTick();
    }

    public PhraseFxStatus status() {
        synchronized (lock) {
            int n = effectivePhraseBarsLocked();
            int bar1 = Math.floorMod(barInPhrase0Based, n) + 1;
            double arcPhase = ((cumulativePlayingBars % Math.max(1, longArcBars)) + lastBeatInBarProgress)
                    / (double) Math.max(1, longArcBars);
            String summary;
            if (!enabled) {
                summary = "Phrase & Tension FX Off";
            } else if (!playing && decayFactor <= 0.001) {
                summary = "Idle (Transport Stopped)";
            } else {
                StringBuilder sb = new StringBuilder();
                if (turnaroundBloomEnabled) {
                    if (preSwellActive) {
                        sb.append(String.format(Locale.ROOT, "Pre-Swell %.0f%%", currentBloomAlpha * 100.0));
                    } else {
                        sb.append(String.format(Locale.ROOT, "Bar %d/%d · Bloom %.0f%%",
                                bar1, n, currentBloomAlpha * 100.0));
                    }
                }
                if (harmonicTensionEnabled && tensionPreset != TensionPreset.OFF && !currentTension.cadenceLabel().isBlank()) {
                    if (!sb.isEmpty()) {
                        sb.append(" | ");
                    }
                    sb.append(String.format(Locale.ROOT, "%s (%.2f)",
                            currentTension.cadenceLabel(), currentTension.tensionScore()));
                }
                if (longArcEnabled) {
                    if (!sb.isEmpty()) {
                        sb.append(" | ");
                    }
                    sb.append(String.format(Locale.ROOT, "Arc %d/%db",
                            (int) (cumulativePlayingBars % longArcBars) + 1, longArcBars));
                }
                summary = sb.isEmpty() ? "Ready" : sb.toString();
            }
            return new PhraseFxStatus(
                    enabled,
                    playing,
                    bar1,
                    n,
                    currentBloomAlpha * decayFactor,
                    preSwellActive,
                    arcPhase,
                    currentTension.tensionScore() * decayFactor,
                    currentTension.cadenceLabel(),
                    summary
            );
        }
    }

    // ------------------------------------------------------------------
    // Event Bus Handlers
    // ------------------------------------------------------------------

    private void onBeatTick(StudioEvent.BeatTickEvent ev) {
        if (closed || ev == null) {
            return;
        }
        long now = nanoClock.getAsLong();
        ModulationFrame phraseFrame;
        ModulationFrame tensionFrame;
        synchronized (lock) {
            if (!ev.playing()) {
                beginStopDecayLocked(now);
                phraseFrame = buildPhraseFrameLocked(false);
                tensionFrame = buildTensionFrameLocked();
                ensureWatchdogLocked();
            } else {
                playing = true;
                lastPlayingTickNanos = now;
                decayStartNanos = Long.MIN_VALUE;
                decayFactor = 1.0;

                int bpb = Math.max(1, beatsPerBar);
                double rawBeatPos = Math.clamp(ev.beatInBar() + ev.beatFraction(), 0.0, bpb);
                double rawBarProgress = Math.clamp(rawBeatPos / bpb, 0.0, 1.0);

                // Approximate clock hygiene: rate-limit large intra-bar jumps smoothly
                double effectiveBarProgress;
                boolean newBar = (lastTickBarIndex >= 0 && ev.barIndex() != lastTickBarIndex);
                if (newBar) {
                    cumulativePlayingBars++;
                    int n = effectivePhraseBarsLocked();
                    barInPhrase0Based = Math.floorMod(barInPhrase0Based + 1, n);
                    effectiveBarProgress = rawBarProgress;
                } else if (ev.approximate() && lastTickBarIndex >= 0) {
                    double maxStep = APPROX_MAX_BEAT_STEP / bpb;
                    double delta = rawBarProgress - lastBeatInBarProgress;
                    effectiveBarProgress = Math.clamp(
                            lastBeatInBarProgress + Math.clamp(delta, -maxStep, maxStep), 0.0, 1.0);
                } else {
                    effectiveBarProgress = rawBarProgress;
                }
                lastTickBarIndex = ev.barIndex();
                lastBeatInBarProgress = effectiveBarProgress;

                // Track total playing beat progression for Pre-Swell ramp
                double curTotalBeats = cumulativePlayingBars * (double) bpb + effectiveBarProgress * bpb;
                if (Double.isFinite(lastTotalBeatPos) && preSwellActive) {
                    double dtBeats = Math.max(0.0, curTotalBeats - lastTotalBeatPos);
                    preSwellElapsedBeats = Math.min(preSwellTotalBeats, preSwellElapsedBeats + dtBeats);
                }
                lastTotalBeatPos = curTotalBeats;

                // Compute bloomAlpha (Pre-Swell overrides normal phrase bar curve cleanly!)
                prevBloomAlpha = currentBloomAlpha;
                if (preSwellActive) {
                    double p = preSwellTotalBeats > 0.0
                            ? Math.clamp(preSwellElapsedBeats / preSwellTotalBeats, 0.0, 1.0)
                            : 1.0;
                    currentBloomAlpha = Math.clamp(preSwellStartAlpha + (1.0 - preSwellStartAlpha) * p, 0.0, 1.0);
                } else {
                    currentBloomAlpha = computeTurnaroundBloomAlpha(
                            barInPhrase0Based, effectivePhraseBarsLocked(), effectiveBarProgress);
                }
                beat1SnapThisTick = newBar && prevBloomAlpha >= 0.25 && currentBloomAlpha <= 0.05;

                phraseFrame = buildPhraseFrameLocked(beat1SnapThisTick);
                tensionFrame = buildTensionFrameLocked();
                ensureWatchdogLocked();
            }
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
        notifyStatusListeners();
    }

    private void onSectionQueued(StudioEvent.SectionQueuedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ModulationFrame phraseFrame;
        synchronized (lock) {
            if (ev.queuedSectionIndex() != null && ev.queuedSection() != null
                    && ev.preSwellEnabled() && ev.beatsRemaining() > 0.0) {
                preSwellActive = true;
                preSwellStartAlpha = currentBloomAlpha;
                preSwellTotalBeats = Math.max(0.5, ev.beatsRemaining());
                preSwellElapsedBeats = 0.0;
            } else {
                // Queue cancelled -> return seamlessly to normal phrase curve!
                preSwellActive = false;
                preSwellElapsedBeats = 0.0;
                currentBloomAlpha = computeTurnaroundBloomAlpha(
                        barInPhrase0Based, effectivePhraseBarsLocked(), lastBeatInBarProgress);
            }
            phraseFrame = buildPhraseFrameLocked(false);
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        notifyStatusListeners();
    }

    private void onSectionChanged(StudioEvent.SectionChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ModulationFrame phraseFrame;
        synchronized (lock) {
            boolean wasHighBloom = currentBloomAlpha >= 0.25 || preSwellActive;
            if (ev.activeSection() != null) {
                applySectionMetadataLocked(ev.activeSection());
            }
            resetPhraseAnchorLocked();
            beat1SnapThisTick = wasHighBloom;
            phraseFrame = buildPhraseFrameLocked(beat1SnapThisTick);
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        notifyStatusListeners();
    }

    private void onArrangementLoaded(StudioEvent.ArrangementLoadedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ModulationFrame phraseFrame;
        ModulationFrame tensionFrame;
        synchronized (lock) {
            if (ev.sections() != null && !ev.sections().isEmpty()) {
                int idx = Math.clamp(ev.activeSectionIndex(), 0, ev.sections().size() - 1);
                applySectionMetadataLocked(ev.sections().get(idx));
            }
            resetPhraseAnchorLocked();
            cumulativePlayingBars = 0L;
            cadenceMemory = CadenceMemory.EMPTY;
            currentChord = null;
            nextChord = null;
            currentTension = TensionAssessment.SETTLED;
            phraseFrame = buildPhraseFrameLocked(false);
            tensionFrame = buildTensionFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
        notifyStatusListeners();
    }

    private void onHarmonicEngineChanged(StudioEvent.HarmonicEngineChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ModulationFrame phraseFrame;
        ModulationFrame tensionFrame;
        synchronized (lock) {
            resetPhraseAnchorLocked();
            cumulativePlayingBars = 0L;
            cadenceMemory = CadenceMemory.EMPTY;
            currentTension = TensionAssessment.SETTLED;
            phraseFrame = buildPhraseFrameLocked(false);
            tensionFrame = buildTensionFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
        notifyStatusListeners();
    }

    private void onTransportState(StudioEvent.TransportStateEvent ev) {
        if (closed || ev == null) {
            return;
        }
        if (ev.beatsPerBar() != null && ev.beatsPerBar() > 0) {
            synchronized (lock) {
                this.beatsPerBar = Math.clamp(ev.beatsPerBar(), 2, 12);
            }
        }
        if (!ev.playing()) {
            long now = nanoClock.getAsLong();
            ModulationFrame phraseFrame;
            ModulationFrame tensionFrame;
            synchronized (lock) {
                beginStopDecayLocked(now);
                phraseFrame = buildPhraseFrameLocked(false);
                tensionFrame = buildTensionFrameLocked();
                ensureWatchdogLocked();
            }
            arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
            arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
            notifyStatusListeners();
        }
    }

    private void onChordChanged(StudioEvent.ChordChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ModulationFrame tensionFrame;
        synchronized (lock) {
            if (ev.beatsPerBar() > 0) {
                this.beatsPerBar = Math.clamp(ev.beatsPerBar(), 2, 12);
            }
            this.currentChord = ev.current();
            this.nextChord = ev.next();
            if (activeKeyMode == null && ev.current() != null) {
                activeKeyMode = Fm9MusicalMath.inferFromChord(ev.current());
            }
            this.currentTension = Fm9HarmonicTensionAnalyzer.analyze(
                    activeKeyMode, currentChord, nextChord, cadenceMemory);
            this.cadenceMemory = this.currentTension.nextMemory();
            tensionFrame = buildTensionFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
        notifyStatusListeners();
    }

    private void onKeyContextChanged(StudioEvent.KeyContextChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        ModulationFrame tensionFrame;
        synchronized (lock) {
            if (!ev.keyLabel().isBlank()) {
                this.activeKeyMode = Fm9MusicalMath.parseKeyAndMode(ev.keyLabel(), ev.modeLabel());
            }
            if (this.currentChord != null) {
                this.currentTension = Fm9HarmonicTensionAnalyzer.analyze(
                        activeKeyMode, currentChord, nextChord, CadenceMemory.EMPTY);
            }
            tensionFrame = buildTensionFrameLocked();
        }
        arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
        notifyStatusListeners();
    }

    // ------------------------------------------------------------------
    // Stop Decay Watchdog & Frame Builders
    // ------------------------------------------------------------------

    private void beginStopDecayLocked(long nowNanos) {
        playing = false;
        preSwellActive = false;
        if (decayFactor > 0.0 && decayStartNanos == Long.MIN_VALUE) {
            decayStartNanos = nowNanos;
        }
    }

    private void runWatchdogTick() {
        if (closed) {
            return;
        }
        long now = nanoClock.getAsLong();
        ModulationFrame phraseFrame = null;
        ModulationFrame tensionFrame = null;
        boolean changed = false;

        synchronized (lock) {
            // 500 ms playing-tick silence watchdog -> trigger smooth 400 ms decay!
            if (playing && lastPlayingTickNanos != Long.MIN_VALUE
                    && (now - lastPlayingTickNanos) > TICK_SILENCE_TIMEOUT_NANOS) {
                beginStopDecayLocked(now);
                changed = true;
            }
            if (!playing && decayFactor > 0.0 && decayStartNanos != Long.MIN_VALUE) {
                long elapsed = Math.max(0L, now - decayStartNanos);
                double nextDecay = elapsed >= STOP_DECAY_NANOS
                        ? 0.0
                        : Math.clamp(1.0 - (elapsed / (double) STOP_DECAY_NANOS), 0.0, 1.0);
                if (Math.abs(nextDecay - decayFactor) > 1e-3 || nextDecay == 0.0) {
                    decayFactor = nextDecay;
                    changed = true;
                }
                if (decayFactor <= 0.0) {
                    decayStartNanos = Long.MIN_VALUE;
                    currentBloomAlpha = 0.0;
                }
            }
            if (changed) {
                phraseFrame = buildPhraseFrameLocked(false);
                tensionFrame = buildTensionFrameLocked();
            }
            ensureWatchdogLocked();
        }
        if (changed) {
            arbitrator.setSlotContribution(ModulationSlot.PHRASE_FORM, phraseFrame);
            arbitrator.setSlotContribution(ModulationSlot.HARMONIC_TENSION, tensionFrame);
            notifyStatusListeners();
        }
    }

    private void ensureWatchdogLocked() {
        if (!watchdogEnabled || watchdogExecutor == null || closed) {
            return;
        }
        boolean needed = enabled && (playing || decayFactor > 0.0);
        if (needed) {
            if (watchdogTask == null || watchdogTask.isCancelled() || watchdogTask.isDone()) {
                try {
                    watchdogTask = watchdogExecutor.scheduleWithFixedDelay(
                            this::runWatchdogTick, 80L, 80L, TimeUnit.MILLISECONDS);
                } catch (Exception ignored) {
                }
            }
        } else if (watchdogTask != null) {
            watchdogTask.cancel(false);
            watchdogTask = null;
        }
    }

    private ModulationFrame buildPhraseFrameLocked(boolean beat1Snap) {
        if (!enabled || phraseIntensityPct <= 0 || latestSnapshot == null || !latestSnapshot.connected()
                || (!playing && decayFactor <= 0.001)) {
            return ModulationFrame.EMPTY;
        }
        double intensity = (phraseIntensityPct / 100.0) * decayFactor;
        double effectiveBloom = currentBloomAlpha * decayFactor;
        List<ParamDelta> deltas = new ArrayList<>();

        // 1. Turnaround Bloom & Pre-Swell
        if (turnaroundBloomEnabled) {
            if (sendMode == TurnaroundSendMode.AUX_SEND_THROW) {
                // During stop-decay, glide idleFloor smoothly back up to 100% baseline so Stop restores 100%!
                double effectiveFloor = playing
                        ? auxSendIdleFloorPct
                        : (100.0 - (100.0 - auxSendIdleFloorPct) * decayFactor);
                int prio = beat1Snap ? Fm9ParameterArbitrator.PRIORITY_BEAT1_SNAP
                        : Fm9ParameterArbitrator.PRIORITY_HIGH;
                for (RigBlockSnapshot blk : latestSnapshot.blocks()) {
                    if (blk.bypassed()) {
                        continue;
                    }
                    int eid = blk.effectId();
                    switch (blk.family()) {
                        case "DELAY" -> addAuxIfActive(deltas, blk, "DELAY_GAIN", PID_DELAY_GAIN,
                                currentBloomAlpha, effectiveFloor, prio);
                        case "REVERB" -> addAuxIfActive(deltas, blk, "REVERB_GAIN", PID_REVERB_GAIN,
                                currentBloomAlpha, effectiveFloor, prio);
                        case "PLEX" -> addAuxIfActive(deltas, blk, "PLEX_INGAIN", PID_PLEX_INGAIN,
                                currentBloomAlpha, effectiveFloor, prio);
                        case "MULTITAP" -> addAuxIfActive(deltas, blk, "MULTITAP_INGAIN", PID_MULTITAP_INGAIN,
                                currentBloomAlpha, effectiveFloor, prio);
                        case "PITCH" -> addAuxIfActive(deltas, blk, "PITCH_GAIN", PID_PITCH_GAIN,
                                currentBloomAlpha, effectiveFloor, prio);
                        case "RESONATOR" -> addAuxIfActive(deltas, blk, "RESONATOR_INGAIN", PID_RESONATOR_INGAIN,
                                currentBloomAlpha, effectiveFloor, prio);
                        default -> {
                        }
                    }
                }
            } else if (effectiveBloom > 1e-4) {
                // Default Baseline-Relative Mode (zero surprise dry-out on unmodified 100%-Input-Gain presets)
                double bScale = effectiveBloom * (phraseIntensityPct / 100.0);
                int prio = beat1Snap ? Fm9ParameterArbitrator.PRIORITY_BEAT1_SNAP
                        : Fm9ParameterArbitrator.PRIORITY_NORMAL;
                for (RigBlockSnapshot blk : latestSnapshot.blocks()) {
                    if (blk.bypassed()) {
                        continue;
                    }
                    int eid = blk.effectId();
                    boolean parallelWet = Fm9ParameterArbitrator.isBlockParallelWetOnly(blk, latestGrid);
                    switch (blk.family()) {
                        case "DELAY" -> {
                            if (!parallelWet) {
                                addAdditiveIfActive(deltas, blk, "DELAY_MIX", PID_DELAY_MIX, 14.0 * bScale, prio);
                            }
                            DecodedParamValue feedPv = blk.params().get("DELAY_FEED");
                            if (feedPv != null && feedPv.activeOnSubtype()) {
                                deltas.add(ParamDelta.additive(eid, PID_DELAY_FEED, 12.0 * bScale, prio));
                            } else {
                                addAdditiveIfActive(deltas, blk, "DELAY_MSTRFDBK", PID_DELAY_MSTRFDBK, 20.0 * bScale, prio);
                            }
                            addAdditiveIfActive(deltas, blk, "DELAY_DIFFUSE", PID_DELAY_DIFFUSE, 15.0 * bScale, prio);
                        }
                        case "REVERB" -> {
                            if (!parallelWet) {
                                addAdditiveIfActive(deltas, blk, "REVERB_MIX", PID_REVERB_MIX, 12.0 * bScale, prio);
                            }
                            addAdditiveIfActive(deltas, blk, "REVERB_TIME", PID_REVERB_TIME, 1.6 * bScale, prio);
                        }
                        case "PLEX" -> {
                            if (!parallelWet) {
                                addAdditiveIfActive(deltas, blk, "PLEX_MIX", PID_PLEX_MIX, 16.0 * bScale, prio);
                            } else {
                                addAdditiveIfActive(deltas, blk, "PLEX_LEVEL", PID_PLEX_LEVEL, 2.2 * bScale, prio);
                            }
                        }
                        case "MULTITAP" -> {
                            if (!parallelWet) {
                                addAdditiveIfActive(deltas, blk, "MULTITAP_MIX", PID_MULTITAP_MIX, 12.0 * bScale, prio);
                            }
                        }
                        case "RESONATOR" -> addAdditiveIfActive(deltas, blk, "RESONATOR_LEVEL", PID_RESONATOR_LEVEL,
                                2.5 * bScale, prio);
                        default -> {
                        }
                    }
                }
            }
        }

        // 2. Type-II Long-Arc Motion (4 / 8 / 16 / 32 bars, bar-locked raised-cosine & log2-Hz sweeps)
        if (longArcEnabled && intensity > 1e-4) {
            int cycle = Math.max(4, longArcBars);
            double barPos = (cumulativePlayingBars % cycle) + lastBeatInBarProgress;
            double phase = Math.clamp(barPos / cycle, 0.0, 1.0);
            double raisedCos = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * phase);
            double sineWave = Math.sin(2.0 * Math.PI * phase);

            int fastCycle = Math.max(4, cycle / 2);
            double fastBarPos = (cumulativePlayingBars % fastCycle) + lastBeatInBarProgress;
            double fastPhase = Math.clamp(fastBarPos / fastCycle, 0.0, 1.0);
            double fastRaisedCos = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * fastPhase);

            for (RigBlockSnapshot blk : latestSnapshot.blocks()) {
                if (blk.bypassed()) {
                    continue;
                }
                int eid = blk.effectId();
                switch (blk.family()) {
                    case "FORMANT" -> {
                        // Smooth 15% <-> 85% vowel morph over max(4, arcBars / 2) bars
                        DecodedParamValue ctrl = blk.params().get("FORMANT_CTRL");
                        if (ctrl != null && ctrl.activeOnSubtype() && !ctrl.modifierDriven()) {
                            double targetVowel = 15.0 + 70.0 * fastRaisedCos;
                            double delta = (targetVowel - ctrl.numericValue()) * intensity;
                            deltas.add(ParamDelta.additive(eid, PID_FORMANT_CTRL, delta));
                        }
                    }
                    case "FILTER" -> addLogOctaveIfActive(deltas, blk, "FILTER_FREQ", PID_FILTER_FREQ,
                            1.25 * sineWave * intensity);
                    case "PLEX" -> {
                        addLogOctaveIfActive(deltas, blk, "PLEX_FILTERFREQ", PID_PLEX_FILTERFREQ,
                                1.25 * sineWave * intensity);
                        addAdditiveIfActive(deltas, blk, "PLEX_DIFFUSION", PID_PLEX_DIFFUSION,
                                20.0 * raisedCos * intensity, Fm9ParameterArbitrator.PRIORITY_NORMAL);
                    }
                    case "MULTITAP" -> addLogOctaveIfActive(deltas, blk, "MULTITAP_FREQ", PID_MULTITAP_FREQ,
                            1.25 * sineWave * intensity);
                    case "PHASER" -> addAdditiveIfActive(deltas, blk, "PHASER_BIAS", PID_PHASER_BIAS,
                            0.55 * sineWave * intensity, Fm9ParameterArbitrator.PRIORITY_NORMAL);
                    case "DELAY" -> addAdditiveIfActive(deltas, blk, "DELAY_DIFFUSE", PID_DELAY_DIFFUSE,
                            20.0 * raisedCos * intensity, Fm9ParameterArbitrator.PRIORITY_NORMAL);
                    default -> {
                    }
                }
            }
        }

        return ModulationFrame.of(deltas);
    }

    private ModulationFrame buildTensionFrameLocked() {
        if (!enabled || !harmonicTensionEnabled || tensionPreset == TensionPreset.OFF
                || phraseIntensityPct <= 0 || latestSnapshot == null || !latestSnapshot.connected()
                || (!playing && decayFactor <= 0.001)) {
            return ModulationFrame.EMPTY;
        }
        double effectiveIntensity = (phraseIntensityPct / 100.0) * decayFactor;
        List<ParamDelta> deltas = Fm9HarmonicTensionAnalyzer.buildTensionDeltas(
                latestSnapshot, latestGrid, currentTension, tensionPreset, effectiveIntensity);
        return ModulationFrame.of(deltas);
    }

    private static void addAuxIfActive(
            List<ParamDelta> out,
            RigBlockSnapshot blk,
            String paramName,
            int pid,
            double throwAlpha,
            double idleFloorPct,
            int priority
    ) {
        DecodedParamValue pv = blk.params().get(paramName);
        if (pv != null && pv.activeOnSubtype() && !pv.modifierDriven()) {
            out.add(ParamDelta.auxSendThrow(blk.effectId(), pid, throwAlpha, idleFloorPct, priority));
        }
    }

    private static void addAdditiveIfActive(
            List<ParamDelta> out,
            RigBlockSnapshot blk,
            String paramName,
            int pid,
            double delta,
            int priority
    ) {
        if (Math.abs(delta) < 1e-4) {
            return;
        }
        DecodedParamValue pv = blk.params().get(paramName);
        if (pv != null && pv.activeOnSubtype() && !pv.modifierDriven()) {
            out.add(ParamDelta.additive(blk.effectId(), pid, delta, priority));
        }
    }

    private static void addLogOctaveIfActive(
            List<ParamDelta> out,
            RigBlockSnapshot blk,
            String paramName,
            int pid,
            double octaveDelta
    ) {
        if (Math.abs(octaveDelta) < 1e-4) {
            return;
        }
        DecodedParamValue pv = blk.params().get(paramName);
        if (pv != null && pv.activeOnSubtype() && !pv.modifierDriven()) {
            out.add(ParamDelta.logOctave(blk.effectId(), pid, octaveDelta));
        }
    }

    private void applySectionMetadataLocked(JamSectionSummary sec) {
        if (sec == null) {
            return;
        }
        if (sec.bars() > 0) {
            this.activeSectionBars = Math.max(2, sec.bars());
        }
        if (!sec.keyLabel().isBlank()) {
            this.activeKeyMode = Fm9MusicalMath.parseKeyAndMode(sec.keyLabel(), sec.modeLabel());
        }
    }

    private void resetPhraseAnchorLocked() {
        barInPhrase0Based = 0;
        lastTickBarIndex = -1;
        lastBeatInBarProgress = 0.0;
        preSwellActive = false;
        preSwellElapsedBeats = 0.0;
        currentBloomAlpha = 0.0;
        prevBloomAlpha = 0.0;
        lastTotalBeatPos = Double.NaN;
    }

    private int effectivePhraseBarsLocked() {
        return phraseLengthMode == PhraseLengthMode.SECTION
                ? Math.max(2, activeSectionBars)
                : phraseLengthMode.fixedBars();
    }

    private static int normalizeLongArcBars(int bars) {
        return switch (bars) {
            case 4, 8, 16, 32 -> bars;
            default -> 16;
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
            if (watchdogTask != null) {
                watchdogTask.cancel(false);
                watchdogTask = null;
            }
        }
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
        arbitrator.clearSlot(ModulationSlot.PHRASE_FORM);
        arbitrator.clearSlot(ModulationSlot.HARMONIC_TENSION);
        if (watchdogExecutor != null) {
            watchdogExecutor.shutdownNow();
        }
    }
}
