package com.studio.fm9.automation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.LiveParamWrite;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.fx.Fm9FxProfileRouter;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.Fm9TaperLaws;

/**
 * Single unified off-EDT live parameter arbitrator for Fractal FM9 (FW 13.00).
 *
 * <p>Composes four named modulation slots ({@link ModulationSlot#ENERGY},
 * {@link ModulationSlot#PHRASE_FORM}, {@link ModulationSlot#HARMONIC_TENSION}, and the
 * reserved Phase E {@link ModulationSlot#GUITAR_REACTIVE} seam) around each block channel's
 * captured hardware baseline into one rate-limited ({@code 10 Hz}), burst-capped
 * ({@code <= 6} writes/tick), {@code modifierDriven}-safe, {@code wire16}-deduped
 * {@link Fm9RigApi#sendLiveParamsFast(int, List)} stream that preserves {@code Undo} and
 * {@code A/B} snapshots 100% and restores exact hardware baselines on disable or transport stop.
 *
 * <p><b>Drift-Proof Baseline Tracking:</b> maintains a {@code 1.0 s} recent-sent window per
 * {@link BaselineKey} so background {@code 2.5 s} rig polls (which take {@code ~150–300 ms} and
 * can straddle a Bar-8 bloom or Beat-1 Aux-Send snap) never adopt a mid-bloom value as the
 * permanent baseline, while genuine manual knob edits outside {@code [minSent - 48, maxSent + 48]}
 * are immediately adopted as the new clean baseline.
 */
public final class Fm9ParameterArbitrator implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9ParameterArbitrator.class);

    public static final long DEFAULT_TICK_MILLIS = 100L;
    public static final int DEFAULT_MAX_WRITES_PER_TICK = 6;
    /** ~1.0 s recent-sent window guarding against 150-300 ms background polls straddling snaps/blooms. */
    public static final long RECENT_SENT_WINDOW_NANOS = 1_000_000_000L;
    /** Wire16 tolerance band around [minSent..maxSent] treated as Arbitrator-caused. */
    public static final int MANUAL_DRIFT_TOLERANCE_LSB = 48;
    /** Continuous hysteresis deadband (~0.1% of 65534) during active modulation. */
    public static final int CONTINUOUS_DEADBAND_LSB = 64;
    /** Exact-restore deadband when returning a displaced parameter to its hardware baseline. */
    public static final int RESTORE_DEADBAND_LSB = 1;

    public static final int PRIORITY_BEAT1_SNAP = 100;
    public static final int PRIORITY_RESTORE = 80;
    public static final int PRIORITY_HIGH = 50;
    public static final int PRIORITY_NORMAL = 10;

    // Feedback safety ceilings preventing runaway self-oscillation
    public static final double DELAY_FEED_SAFE_CEILING = 78.0;
    public static final double DELAY_MSTRFDBK_SAFE_CEILING = 145.0;
    public static final double MULTITAP_MSTRFDBK_SAFE_CEILING = 78.0;
    public static final double LEVEL_MAX_LIFT_DB = 3.0;

    public enum ModulationSlot {
        ENERGY,
        PHRASE_FORM,
        HARMONIC_TENSION,
        /** Reserved Phase E guitar-reactive seam (empty / 0.0 in Phases A–D). */
        GUITAR_REACTIVE
    }

    public enum CompositionMode {
        /** {@code target = baseline + sum(deltas)} */
        ADDITIVE_DISPLAY,
        /** {@code target = baseline * 2^(sum(octaveDeltas))} for perceptual Hz sweeps */
        LOG_OCTAVE_RATIO,
        /** {@code target = floor + alpha * (baseline - floor)} for Console Aux-Send Throws */
        AUX_SEND_ENVELOPE
    }

    /** Single parameter contribution produced by one modulation engine for a live block PID. */
    public record ParamDelta(
            int effectId,
            int pid,
            CompositionMode mode,
            double value,
            double idleFloorPct,
            int priority
    ) {
        public ParamDelta {
            Objects.requireNonNull(mode, "mode");
            value = Double.isFinite(value) ? value : 0.0;
            idleFloorPct = Double.isFinite(idleFloorPct) ? Math.clamp(idleFloorPct, 0.0, 100.0) : 25.0;
        }

        public static ParamDelta additive(int effectId, int pid, double displayDelta) {
            return new ParamDelta(effectId, pid, CompositionMode.ADDITIVE_DISPLAY, displayDelta, 0.0, PRIORITY_NORMAL);
        }

        public static ParamDelta additive(int effectId, int pid, double displayDelta, int priority) {
            return new ParamDelta(effectId, pid, CompositionMode.ADDITIVE_DISPLAY, displayDelta, 0.0, priority);
        }

        public static ParamDelta logOctave(int effectId, int pid, double octaveDelta) {
            return new ParamDelta(effectId, pid, CompositionMode.LOG_OCTAVE_RATIO, octaveDelta, 0.0, PRIORITY_NORMAL);
        }

        public static ParamDelta auxSendThrow(
                int effectId,
                int pid,
                double throwAlpha0To1,
                double idleFloorPct,
                int priority
        ) {
            return new ParamDelta(
                    effectId,
                    pid,
                    CompositionMode.AUX_SEND_ENVELOPE,
                    Math.clamp(Double.isFinite(throwAlpha0To1) ? throwAlpha0To1 : 0.0, 0.0, 1.0),
                    idleFloorPct,
                    priority
            );
        }
    }

    /** Immutable frame submitted by a modulation slot. */
    public record ModulationFrame(List<ParamDelta> deltas, boolean restoringBaseline) {
        public static final ModulationFrame EMPTY = new ModulationFrame(List.of(), false);

        public ModulationFrame {
            deltas = deltas == null ? List.of() : List.copyOf(deltas);
        }

        public static ModulationFrame of(List<ParamDelta> deltas) {
            return (deltas == null || deltas.isEmpty()) ? EMPTY : new ModulationFrame(deltas, false);
        }

        public boolean isEmpty() {
            return deltas.isEmpty();
        }
    }

    /**
     * Reserved Phase E functional hook for real-time dry-guitar DI / Fishman articulation
     * modulation (e.g., Sustain Bloom Input-Gain throws &amp; 16th-note ducking).
     * Unused (null) in Phases A–D with zero CPU or MIDI overhead.
     */
    @FunctionalInterface
    public interface GuitarReactiveSource {
        ModulationFrame sample(FullRigSnapshot snapshot, long nowNanos);
    }

    /** Per-channel hardware baseline key so Channel A..D and presets stay 100% isolated. */
    public record BaselineKey(int presetNumber, int effectId, int channelIndex, int pid) {
    }

    private record ChannelKey(int presetNumber, int effectId, int channelIndex) {
    }

    private record SentSample(int wire16, long sentAtNanos) {
    }

    private static final class BaselineEntry {
        double baselineDisplay;
        int baselineWire16;
        int lastSentWire16;
        boolean hasEverSent;
        boolean displacedFromBaseline;
        final Deque<SentSample> recentSentWindow = new ArrayDeque<>();

        BaselineEntry(double baselineDisplay, int baselineWire16) {
            this.baselineDisplay = baselineDisplay;
            this.baselineWire16 = baselineWire16;
            this.lastSentWire16 = baselineWire16;
        }

        void recordSent(int wire16, long nowNanos, boolean displaced) {
            this.lastSentWire16 = wire16;
            this.hasEverSent = true;
            this.displacedFromBaseline = displaced;
            pruneWindow(nowNanos);
            this.recentSentWindow.addLast(new SentSample(wire16, nowNanos));
        }

        void pruneWindow(long nowNanos) {
            while (!recentSentWindow.isEmpty()) {
                long age = nowNanos - recentSentWindow.peekFirst().sentAtNanos();
                if (age > RECENT_SENT_WINDOW_NANOS) {
                    recentSentWindow.removeFirst();
                } else {
                    break;
                }
            }
        }

        boolean isWithinRecentSentEnvelope(int liveWire16, long nowNanos) {
            if (!hasEverSent) {
                return false;
            }
            pruneWindow(nowNanos);
            int minSent = lastSentWire16;
            int maxSent = lastSentWire16;
            for (SentSample s : recentSentWindow) {
                if (s.wire16() < minSent) {
                    minSent = s.wire16();
                }
                if (s.wire16() > maxSent) {
                    maxSent = s.wire16();
                }
            }
            return liveWire16 >= (minSent - MANUAL_DRIFT_TOLERANCE_LSB)
                    && liveWire16 <= (maxSent + MANUAL_DRIFT_TOLERANCE_LSB);
        }

        void adoptManualBaseline(double display, int wire16) {
            this.baselineDisplay = display;
            this.baselineWire16 = wire16;
            this.lastSentWire16 = wire16;
            this.hasEverSent = false;
            this.displacedFromBaseline = false;
            this.recentSentWindow.clear();
        }
    }

    private record PlannedWrite(
            BaselineKey key,
            int effectId,
            int pid,
            double targetDisplay,
            int targetWire16,
            int wireDeltaAbs,
            int priority,
            boolean returningToBaseline
    ) {
    }

    public record ArbitratorStats(
            int activeBaselineCount,
            int displacedParamCount,
            long totalParamWritesSent,
            long totalTicksExecuted,
            boolean timerRunning
    ) {
    }

    private final Fm9ToneService bridge;
    private final Fm9UnifiedCatalog catalog;
    private final long tickPeriodMillis;
    private final int maxWritesPerTick;
    private final LongSupplier nanoClock;
    private final ScheduledExecutorService executor;

    private final Object lock = new Object();
    private final Object txLock = new Object();
    private volatile BooleanSupplier pausedSupplier = () -> false;
    private volatile BiPredicate<Integer, Integer> musicalSyncOwnedPredicate = (eid, pid) -> false;
    private volatile GuitarReactiveSource guitarReactiveSource;

    private final EnumMap<ModulationSlot, ModulationFrame> slotFrames = new EnumMap<>(ModulationSlot.class);
    private final Map<BaselineKey, BaselineEntry> baselines = new HashMap<>();
    private final Map<ChannelKey, String> lastSeenSubtypeByChannel = new HashMap<>();
    private FullRigSnapshot latestSnapshot;
    private Fm9GridModel latestGrid = Fm9GridModel.empty();
    private final Set<Integer> parallelWetEffectIds = new HashSet<>();

    private ScheduledFuture<?> tickTask;
    private long totalParamWritesSent = 0L;
    private long totalTicksExecuted = 0L;
    private volatile boolean closed = false;

    public Fm9ParameterArbitrator(Fm9ToneService bridge) {
        this(bridge, DEFAULT_TICK_MILLIS, DEFAULT_MAX_WRITES_PER_TICK, System::nanoTime);
    }

    public Fm9ParameterArbitrator(
            Fm9ToneService bridge,
            long tickPeriodMillis,
            int maxWritesPerTick,
            LongSupplier nanoClock
    ) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.catalog = bridge.catalog();
        this.tickPeriodMillis = tickPeriodMillis <= 0L ? 0L : Math.max(20L, tickPeriodMillis);
        this.maxWritesPerTick = Math.clamp(maxWritesPerTick, 1, 24);
        this.nanoClock = nanoClock != null ? nanoClock : System::nanoTime;
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "fm9-param-arbitrator");
            t.setDaemon(true);
            return t;
        });
        for (ModulationSlot s : ModulationSlot.values()) {
            slotFrames.put(s, ModulationFrame.EMPTY);
        }
    }

    public void setPausedSupplier(BooleanSupplier pausedSupplier) {
        this.pausedSupplier = pausedSupplier != null ? pausedSupplier : () -> false;
    }

    public void setMusicalSyncOwnedPredicate(BiPredicate<Integer, Integer> ownedPredicate) {
        this.musicalSyncOwnedPredicate = ownedPredicate != null ? ownedPredicate : (eid, pid) -> false;
    }

    /** Phase E clean seam: registers a live guitar-reactive modulation source (null to detach). */
    public void setGuitarReactiveSource(GuitarReactiveSource source) {
        synchronized (lock) {
            this.guitarReactiveSource = source;
            if (source == null) {
                slotFrames.put(ModulationSlot.GUITAR_REACTIVE, ModulationFrame.EMPTY);
            }
            ensureTimerStateLocked();
        }
    }

    /** Phase E direct-push seam: submits a {@link ModulationSlot#GUITAR_REACTIVE} frame directly. */
    public void setGuitarReactiveContribution(ModulationFrame frame) {
        setSlotContribution(ModulationSlot.GUITAR_REACTIVE, frame);
    }

    /** Submits the latest contribution frame for {@code slot}; starts or idles the 10 Hz timer cleanly. */
    public void setSlotContribution(ModulationSlot slot, ModulationFrame frame) {
        Objects.requireNonNull(slot, "slot");
        if (closed) {
            return;
        }
        ModulationFrame effective = frame == null ? ModulationFrame.EMPTY : frame;
        synchronized (lock) {
            slotFrames.put(slot, effective);
            ensureTimerStateLocked();
        }
    }

    /** Clears {@code slot} so any parameters driven solely by it return cleanly to hardware baseline. */
    public void clearSlot(ModulationSlot slot) {
        setSlotContribution(slot, ModulationFrame.EMPTY);
    }

    /**
     * Ingests a fresh {@link FullRigSnapshot}, capturing clean baselines and updating the
     * parallel-wet-lane set while protecting against 2.5 s background poll drift via the
     * 1.0 s recent-sent window per {@link BaselineKey}.
     */
    public void onRigSnapshotUpdated(FullRigSnapshot snapshot) {
        if (closed) {
            return;
        }
        long now = nanoClock.getAsLong();
        synchronized (lock) {
            if (snapshot == null || !snapshot.connected()) {
                this.latestSnapshot = null;
                this.latestGrid = Fm9GridModel.empty();
                this.parallelWetEffectIds.clear();
                return;
            }
            if (this.latestSnapshot != null
                    && this.latestSnapshot.presetNumber() != snapshot.presetNumber()) {
                // New preset loaded -> drop all previous preset baselines cleanly
                this.baselines.clear();
                this.lastSeenSubtypeByChannel.clear();
            }
            this.latestSnapshot = snapshot;
            this.latestGrid = Fm9GridModel.fromSnapshot(snapshot, catalog);
            this.parallelWetEffectIds.clear();

            int preset = snapshot.presetNumber();
            for (RigBlockSnapshot blk : snapshot.blocks()) {
                if (isBlockParallelWetOnly(blk, this.latestGrid)) {
                    this.parallelWetEffectIds.add(blk.effectId());
                }
                ChannelKey chKey = new ChannelKey(preset, blk.effectId(), blk.channelIndex());
                String prevSub = lastSeenSubtypeByChannel.put(chKey, blk.activeSubtype());
                boolean subtypeChanged = prevSub != null && !prevSub.equalsIgnoreCase(blk.activeSubtype());
                if (subtypeChanged) {
                    evictChannelBaselinesLocked(preset, blk.effectId(), blk.channelIndex());
                }
                for (DecodedParamValue pv : blk.params().values()) {
                    if (!"cont".equals(pv.type())) {
                        continue;
                    }
                    BaselineKey key = new BaselineKey(preset, blk.effectId(), blk.channelIndex(), pv.pid());
                    BaselineEntry entry = baselines.get(key);
                    if (entry == null) {
                        baselines.put(key, new BaselineEntry(pv.numericValue(), pv.wire16()));
                    } else if (entry.hasEverSent) {
                        if (entry.isWithinRecentSentEnvelope(pv.wire16(), now)) {
                            // Poll straddled or observed our own Arbitrator write -> keep clean baseline!
                        } else {
                            // Genuine manual edit on hardware / Inspector / Macros -> adopt new baseline!
                            entry.adoptManualBaseline(pv.numericValue(), pv.wire16());
                        }
                    } else {
                        // Never touched by Arbitrator -> track exact live hardware value
                        entry.baselineDisplay = pv.numericValue();
                        entry.baselineWire16 = pv.wire16();
                        entry.lastSentWire16 = pv.wire16();
                    }
                }
            }
            ensureTimerStateLocked();
        }
    }

    /**
     * Drops all captured baselines (called on Undo, A/B swap, plan confirm, profile switch, or
     * macro tweak) so the next {@link FullRigSnapshot} re-captures fresh clean baselines.
     */
    public void invalidateBaselines() {
        synchronized (lock) {
            baselines.clear();
            lastSeenSubtypeByChannel.clear();
        }
    }

    /** Called by {@code Fm9WorkbenchController} when busy / staged-plan / rig-refresh pause ends. */
    public void onPauseReleased() {
        if (closed) {
            return;
        }
        boolean shouldNudge;
        synchronized (lock) {
            shouldNudge = hasAnyActiveWorkLocked();
            ensureTimerStateLocked();
        }
        if (shouldNudge && !pausedSupplier.getAsBoolean()) {
            try {
                executor.execute(this::runTick);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Clears every modulation slot and triggers clean hardware baseline restoration on the
     * Arbitrator thread (preserving Undo/A-B and burst caps).
     */
    public void clearAllAndRestoreAsync() {
        synchronized (lock) {
            for (ModulationSlot s : ModulationSlot.values()) {
                slotFrames.put(s, ModulationFrame.EMPTY);
            }
            ensureTimerStateLocked();
        }
        if (!closed && !pausedSupplier.getAsBoolean()) {
            try {
                executor.execute(this::runTick);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Synchronously drains every displaced parameter back to its exact hardware baseline
     * (used by Panic-Off, close, and deterministic unit tests).
     */
    public int restoreAllBaselinesSynchronously() {
        synchronized (lock) {
            for (ModulationSlot s : ModulationSlot.values()) {
                slotFrames.put(s, ModulationFrame.EMPTY);
            }
        }
        int totalRestored = 0;
        for (int round = 0; round < 32; round++) {
            int sent = executeOneTick(true);
            totalRestored += sent;
            synchronized (lock) {
                if (!hasAnyDisplacedBaselineLocked()) {
                    ensureTimerStateLocked();
                    break;
                }
            }
            if (sent == 0) {
                break;
            }
        }
        return totalRestored;
    }

    /** Returns the captured clean baseline display value for {@code key}, if known. */
    public Optional<Double> baselineDisplayFor(BaselineKey key) {
        synchronized (lock) {
            BaselineEntry e = baselines.get(key);
            return e == null ? Optional.empty() : Optional.of(e.baselineDisplay);
        }
    }

    /** Returns the captured clean baseline wire16 word for {@code key}, if known. */
    public Optional<Integer> baselineWire16For(BaselineKey key) {
        synchronized (lock) {
            BaselineEntry e = baselines.get(key);
            return e == null ? Optional.empty() : Optional.of(e.baselineWire16);
        }
    }

    public ArbitratorStats stats() {
        synchronized (lock) {
            int displaced = 0;
            for (BaselineEntry e : baselines.values()) {
                if (e.displacedFromBaseline) {
                    displaced++;
                }
            }
            return new ArbitratorStats(
                    baselines.size(),
                    displaced,
                    totalParamWritesSent,
                    totalTicksExecuted,
                    tickTask != null && !tickTask.isCancelled()
            );
        }
    }

    /** Deterministic test helper: runs one exact composition & transmission tick synchronously. */
    public int tickNowForTest() {
        return executeOneTick(false);
    }

    // ------------------------------------------------------------------
    // Composition & Rate-Limited Burst Execution
    // ------------------------------------------------------------------

    private void runTick() {
        if (closed) {
            return;
        }
        try {
            executeOneTick(false);
        } catch (RuntimeException e) {
            LOG.debug("FM9 parameter arbitrator tick error: {}", e.getMessage());
        }
    }

    private int executeOneTick(boolean ignorePauseForEmergencyRestore) {
        synchronized (txLock) {
            return executeOneTickSerialized(ignorePauseForEmergencyRestore);
        }
    }

    private int executeOneTickSerialized(boolean ignorePauseForEmergencyRestore) {
        if (!ignorePauseForEmergencyRestore && pausedSupplier.getAsBoolean()) {
            return 0;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return 0;
        }
        Fm9RigApi api = apiOpt.get();
        if (!api.isConnected()) {
            return 0;
        }

        long now = nanoClock.getAsLong();

        // Sample Phase E guitar-reactive source outside lock if registered
        GuitarReactiveSource grSource = this.guitarReactiveSource;
        FullRigSnapshot snapForSample;
        synchronized (lock) {
            snapForSample = this.latestSnapshot;
        }
        if (grSource != null && snapForSample != null && snapForSample.connected()) {
            ModulationFrame grFrame = grSource.sample(snapForSample, now);
            synchronized (lock) {
                slotFrames.put(ModulationSlot.GUITAR_REACTIVE, grFrame == null ? ModulationFrame.EMPTY : grFrame);
            }
        }

        // Compute candidate writes strictly under lock, then transmit OUTSIDE lock
        List<PlannedWrite> chosen;
        synchronized (lock) {
            totalTicksExecuted++;
            if (latestSnapshot == null || !latestSnapshot.connected()) {
                return 0;
            }
            List<PlannedWrite> allCandidates = computeCandidateWritesLocked(latestSnapshot);
            if (allCandidates.isEmpty()) {
                ensureTimerStateLocked();
                return 0;
            }
            // Guardrail 3: prioritize Beat-1 Aux-Send snaps & baseline restores first, then largest audible delta
            allCandidates.sort(Comparator
                    .comparingInt(PlannedWrite::priority).reversed()
                    .thenComparing(Comparator.comparingInt(PlannedWrite::wireDeltaAbs).reversed()));
            int limit = Math.min(maxWritesPerTick, allCandidates.size());
            chosen = new ArrayList<>(allCandidates.subList(0, limit));
        }

        // Group chosen writes by effectId for minimal SysEx bursts
        Map<Integer, List<PlannedWrite>> byEffect = new LinkedHashMap<>();
        for (PlannedWrite pw : chosen) {
            byEffect.computeIfAbsent(pw.effectId(), k -> new ArrayList<>()).add(pw);
        }

        int totalSent = 0;
        for (Map.Entry<Integer, List<PlannedWrite>> entry : byEffect.entrySet()) {
            if (closed && !ignorePauseForEmergencyRestore) {
                break;
            }
            if (!ignorePauseForEmergencyRestore && pausedSupplier.getAsBoolean()) {
                break;
            }
            List<LiveParamWrite> writes = new ArrayList<>(entry.getValue().size());
            for (PlannedWrite pw : entry.getValue()) {
                writes.add(LiveParamWrite.continuous(pw.pid(), pw.targetDisplay()));
            }
            if (api.sendLiveParamsFast(entry.getKey(), writes)) {
                long sentAt = nanoClock.getAsLong();
                synchronized (lock) {
                    for (PlannedWrite pw : entry.getValue()) {
                        BaselineEntry be = baselines.get(pw.key());
                        if (be != null) {
                            be.recordSent(pw.targetWire16(), sentAt, !pw.returningToBaseline());
                        }
                        totalParamWritesSent++;
                        totalSent++;
                    }
                }
            }
        }

        synchronized (lock) {
            ensureTimerStateLocked();
        }
        return totalSent;
    }

    private List<PlannedWrite> computeCandidateWritesLocked(FullRigSnapshot snap) {
        int preset = snap.presetNumber();
        Map<Integer, RigBlockSnapshot> liveBlocksByEid = new HashMap<>(snap.blocks().size() * 2);
        for (RigBlockSnapshot blk : snap.blocks()) {
            liveBlocksByEid.put(blk.effectId(), blk);
        }

        // Aggregate contributions per (effectId, pid) across all 4 modulation slots
        final class TargetAccum {
            double additiveSum = 0.0;
            double logOctaveSum = 0.0;
            boolean hasAuxSend = false;
            double maxAuxAlpha = 0.0;
            double minAuxIdleFloor = 100.0;
            int maxPriority = PRIORITY_NORMAL;
        }
        Map<BaselineKey, TargetAccum> accumByKey = new LinkedHashMap<>();

        for (ModulationSlot slot : ModulationSlot.values()) {
            ModulationFrame frame = slotFrames.get(slot);
            if (frame == null || frame.isEmpty()) {
                continue;
            }
            for (ParamDelta d : frame.deltas()) {
                RigBlockSnapshot blk = liveBlocksByEid.get(d.effectId());
                if (blk == null || blk.bypassed()) {
                    continue;
                }
                BaselineKey bk = new BaselineKey(preset, blk.effectId(), blk.channelIndex(), d.pid());
                TargetAccum acc = accumByKey.computeIfAbsent(bk, k -> new TargetAccum());
                acc.maxPriority = Math.max(acc.maxPriority, d.priority());
                switch (d.mode()) {
                    case ADDITIVE_DISPLAY -> acc.additiveSum += d.value();
                    case LOG_OCTAVE_RATIO -> acc.logOctaveSum += d.value();
                    case AUX_SEND_ENVELOPE -> {
                        if (!acc.hasAuxSend) {
                            acc.hasAuxSend = true;
                            acc.maxAuxAlpha = d.value();
                            acc.minAuxIdleFloor = d.idleFloorPct();
                        } else {
                            acc.maxAuxAlpha = Math.max(acc.maxAuxAlpha, d.value());
                            acc.minAuxIdleFloor = Math.min(acc.minAuxIdleFloor, d.idleFloorPct());
                        }
                    }
                }
            }
        }

        List<PlannedWrite> candidates = new ArrayList<>();

        // 1. Evaluate every actively modulated target
        for (Map.Entry<BaselineKey, TargetAccum> e : accumByKey.entrySet()) {
            BaselineKey bk = e.getKey();
            TargetAccum acc = e.getValue();
            RigBlockSnapshot blk = liveBlocksByEid.get(bk.effectId());
            if (blk == null || blk.bypassed()) {
                continue;
            }
            ParamSpec pSpec = resolveEligibleParamLocked(blk, bk.pid());
            if (pSpec == null) {
                continue;
            }
            BaselineEntry baseEntry = ensureBaselineLocked(bk, blk, pSpec);
            if (baseEntry == null) {
                continue;
            }
            double baseVal = baseEntry.baselineDisplay;
            double targetDisplay;
            if (acc.hasAuxSend) {
                double floor = Math.min(baseVal, acc.minAuxIdleFloor);
                double env = floor + Math.clamp(acc.maxAuxAlpha, 0.0, 1.0) * (baseVal - floor);
                targetDisplay = env + acc.additiveSum;
            } else {
                targetDisplay = baseVal;
                if (Math.abs(acc.logOctaveSum) > 1e-6 && baseVal > 0.0) {
                    targetDisplay = baseVal * Math.pow(2.0, acc.logOctaveSum);
                }
                targetDisplay += acc.additiveSum;
            }

            targetDisplay = applySafetyClamps(blk.family(), pSpec, baseVal, targetDisplay);
            int targetWire16 = Fm9TaperLaws.displayToWire16(pSpec, targetDisplay);
            boolean returningToBase = Math.abs(targetWire16 - baseEntry.baselineWire16) <= RESTORE_DEADBAND_LSB;
            int deadband = returningToBase ? RESTORE_DEADBAND_LSB : CONTINUOUS_DEADBAND_LSB;
            int diff = Math.abs(targetWire16 - baseEntry.lastSentWire16);
            if (diff > deadband) {
                candidates.add(new PlannedWrite(
                        bk, bk.effectId(), bk.pid(),
                        returningToBase ? baseEntry.baselineDisplay : targetDisplay,
                        returningToBase ? baseEntry.baselineWire16 : targetWire16,
                        diff,
                        acc.maxPriority,
                        returningToBase
                ));
            }
        }

        // 2. Restore any previously displaced baseline on the active preset & channel that now has zero deltas
        for (Map.Entry<BaselineKey, BaselineEntry> e : baselines.entrySet()) {
            BaselineKey bk = e.getKey();
            BaselineEntry be = e.getValue();
            if (!be.displacedFromBaseline || bk.presetNumber() != preset || accumByKey.containsKey(bk)) {
                continue;
            }
            RigBlockSnapshot blk = liveBlocksByEid.get(bk.effectId());
            if (blk == null || blk.channelIndex() != bk.channelIndex()) {
                continue;
            }
            if (blk.bypassed()) {
                continue;
            }
            ParamSpec pSpec = resolveEligibleParamLocked(blk, bk.pid());
            if (pSpec == null) {
                be.displacedFromBaseline = false;
                continue;
            }
            int diff = Math.abs(be.baselineWire16 - be.lastSentWire16);
            if (diff > RESTORE_DEADBAND_LSB) {
                candidates.add(new PlannedWrite(
                        bk, bk.effectId(), bk.pid(),
                        be.baselineDisplay,
                        be.baselineWire16,
                        diff,
                        PRIORITY_RESTORE,
                        true
                ));
            } else {
                be.displacedFromBaseline = false;
            }
        }

        return candidates;
    }

    private ParamSpec resolveEligibleParamLocked(RigBlockSnapshot blk, int pid) {
        Optional<BlockSpec> bOpt = catalog.blockByEffectId(blk.effectId());
        if (bOpt.isEmpty()) {
            return null;
        }
        Optional<ParamSpec> pOpt = bOpt.get().paramByPid(pid);
        if (pOpt.isEmpty() || !pOpt.get().isContinuous()) {
            return null;
        }
        ParamSpec pSpec = pOpt.get();
        DecodedParamValue livePv = blk.params().get(pSpec.name());
        if (livePv == null || !livePv.activeOnSubtype() || livePv.modifierDriven()) {
            return null;
        }
        // Guardrail: never modulate *_MIX on a parallel wet-only lane (MIX == 100% / KillDry)
        if (pSpec.name().endsWith("_MIX") && parallelWetEffectIds.contains(blk.effectId())) {
            return null;
        }
        // Guardrail: never fight Fm9MusicalSyncConductor-owned frequency/pitch/comb PIDs
        if (musicalSyncOwnedPredicate.test(blk.effectId(), pid)) {
            return null;
        }
        return pSpec;
    }

    private BaselineEntry ensureBaselineLocked(BaselineKey bk, RigBlockSnapshot blk, ParamSpec pSpec) {
        BaselineEntry existing = baselines.get(bk);
        if (existing != null) {
            return existing;
        }
        DecodedParamValue pv = blk.params().get(pSpec.name());
        if (pv == null) {
            return null;
        }
        BaselineEntry created = new BaselineEntry(pv.numericValue(), pv.wire16());
        baselines.put(bk, created);
        return created;
    }

    static double applySafetyClamps(String family, ParamSpec pSpec, double baseDisplay, double targetDisplay) {
        double v = Double.isFinite(targetDisplay) ? targetDisplay : baseDisplay;
        String name = pSpec.name().toUpperCase(Locale.ROOT);
        if ("DELAY".equalsIgnoreCase(family)) {
            if ("DELAY_FEED".equals(name)) {
                double maxAllowed = Math.max(baseDisplay, DELAY_FEED_SAFE_CEILING);
                double minAllowed = Math.min(baseDisplay, -DELAY_FEED_SAFE_CEILING);
                v = Math.clamp(v, minAllowed, maxAllowed);
            } else if ("DELAY_MSTRFDBK".equals(name)) {
                double maxAllowed = Math.max(baseDisplay, DELAY_MSTRFDBK_SAFE_CEILING);
                v = Math.clamp(v, 0.0, maxAllowed);
            }
        } else if ("MULTITAP".equalsIgnoreCase(family) && "MULTITAP_MSTRFDBK".equals(name)) {
            double maxAllowed = Math.max(baseDisplay, MULTITAP_MSTRFDBK_SAFE_CEILING);
            v = Math.clamp(v, 0.0, maxAllowed);
        }
        if ("dB".equalsIgnoreCase(pSpec.unit()) && name.endsWith("_LEVEL")) {
            v = Math.min(v, baseDisplay + LEVEL_MAX_LIFT_DB);
        }
        return Math.clamp(v, pSpec.min(), pSpec.max());
    }

    /** True when {@code blk} sits on a parallel wet-only lane (off-spine, KillDry ON, or MIX >= 99.5%). */
    public static boolean isBlockParallelWetOnly(RigBlockSnapshot blk, Fm9GridModel grid) {
        if (blk == null) {
            return false;
        }
        if (Fm9FxProfileRouter.isBlockOnParallelLane(blk, grid)) {
            return true;
        }
        for (DecodedParamValue pv : blk.params().values()) {
            String n = pv.name().toUpperCase(Locale.ROOT);
            if (n.endsWith("_KILLDRY")) {
                if ("ON".equalsIgnoreCase(pv.optionLabel())
                        || (!"enum".equals(pv.type()) && pv.numericValue() >= 0.5)) {
                    return true;
                }
            }
            if (n.endsWith("_MIX") && pv.activeOnSubtype() && pv.numericValue() >= 99.5) {
                return true;
            }
        }
        return false;
    }

    private void evictChannelBaselinesLocked(int preset, int effectId, int channelIndex) {
        baselines.keySet().removeIf(k ->
                k.presetNumber() == preset && k.effectId() == effectId && k.channelIndex() == channelIndex);
    }

    private boolean hasAnyDisplacedBaselineLocked() {
        for (BaselineEntry e : baselines.values()) {
            if (e.displacedFromBaseline) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAnyActiveWorkLocked() {
        if (guitarReactiveSource != null) {
            return true;
        }
        for (ModulationFrame f : slotFrames.values()) {
            if (f != null && !f.isEmpty()) {
                return true;
            }
        }
        return hasAnyDisplacedBaselineLocked();
    }

    private void ensureTimerStateLocked() {
        if (closed) {
            cancelTimerLocked();
            return;
        }
        boolean needed = hasAnyActiveWorkLocked()
                && latestSnapshot != null
                && latestSnapshot.connected();
        if (needed && tickPeriodMillis > 0L) {
            if (tickTask == null || tickTask.isCancelled() || tickTask.isDone()) {
                try {
                    long initialDelay = Math.min(25L, tickPeriodMillis);
                    tickTask = executor.scheduleWithFixedDelay(
                            this::runTick, initialDelay, tickPeriodMillis, TimeUnit.MILLISECONDS);
                } catch (Exception ignored) {
                }
            }
        } else {
            cancelTimerLocked();
        }
    }

    private void cancelTimerLocked() {
        if (tickTask != null) {
            tickTask.cancel(false);
            tickTask = null;
        }
    }

    @Override
    public void close() {
        closed = true;
        synchronized (lock) {
            cancelTimerLocked();
        }
        try {
            restoreAllBaselinesSynchronously();
        } catch (RuntimeException ignored) {
        }
        executor.shutdownNow();
    }
}
