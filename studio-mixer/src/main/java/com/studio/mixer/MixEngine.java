package com.studio.mixer;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Extensible N-bus real-time 48 kHz stereo mixer engine supporting independent <b>Model Send</b>
 * and <b>Room Monitor</b> buses, separate <b>Model FX</b> vs. <b>Monitor FX</b> insert points,
 * end-to-end 32-bit floating-point internal headroom, and targetable <i>Give me space</i> ducking.
 *
 * <ul>
 *   <li>Defaults to 4 Milestone 4 buses ({@link BusId#GUITAR}, {@link BusId#PAD}, {@link BusId#DRUMS},
 *       {@link BusId#REAL_LOOPS}) and accepts custom {@link BusDescriptor} topologies (up to
 *       {@value #MAX_BUSES} buses) for future per-piece percussion channels ({@code Hat}, {@code Snare}, {@code Kick}).</li>
 *   <li>Steady-state per-sample render loop executes zero heap allocations, zero locks, zero file I/O, and zero logging.</li>
 *   <li>Preserves unbounded 32-bit floating-point headroom across all buses, FX inserts, and master sums,
 *       measuring pre-protection RMS/peaks and latching overload flags ({@code >= 0.0 dBFS}) strictly
 *       before the final {@code [-1.0f, 1.0f]} output protection clamp.</li>
 *   <li>Applies <i>Give me space</i> (default {@link GiveMeSpaceTarget#DRUMS_ONLY}) exclusively to the
 *       Model Send so the player's Room Monitor mix stays rock-steady.</li>
 * </ul>
 */
public final class MixEngine {

    public static final int MAX_BUSES = 32;
    private static final int MONITOR_DRIFT_HIGH_WATER_FRAMES = 2048; // ~42.6 ms @ 48 kHz

    public record OfflineRenderResult(
            float[] left,
            float[] right,
            float[] monitorLeft,
            float[] monitorRight,
            MixerTelemetrySnapshot snapshot
    ) {
    }

    private enum CommandType {
        NONE,
        SET_BUFFER_SOURCE,
        SET_LIVE_STREAM_SOURCE,
        CLEAR_SOURCE,
        SET_PLAYING,
        STOP,
        RESTART,
        SET_LOOPING,
        SET_BUS_MODEL_TRIM_DB,
        SET_BUS_MODEL_MUTED,
        SET_BUS_MODEL_SOLOED,
        SET_BUS_MONITOR_TRIM_DB,
        SET_BUS_MONITOR_MUTED,
        SET_BUS_MODEL_FX,
        SET_BUS_MONITOR_FX,
        SET_MASTER_TRIM_DB,
        SET_MASTER_MUTED,
        SET_MONITOR_MASTER_TRIM_DB,
        SET_MONITOR_MASTER_MUTED,
        SET_GIVE_ME_SPACE_HELD,
        SET_GIVE_ME_SPACE_TARGET,
        CONFIGURE_GIVE_ME_SPACE,
        CLEAR_OVERLOAD_LATCH,
        CLEAR_MONITOR_OVERLOAD_LATCH,
        RESET_MEASUREMENT_WINDOWS
    }

    private static final class CommandSlot {
        CommandType type = CommandType.NONE;
        int busIndex = 0;
        boolean boolArg1;
        boolean boolArg2;
        double doubleArg1;
        double doubleArg2;
        double doubleArg3;
        int maskFlags;
        long longArg1;
        GiveMeSpaceTarget targetArg = GiveMeSpaceTarget.DRUMS_ONLY;
        StereoPcmBuffer bufferRef;
        LivePcmStreamRing ringRef;
        BusProcessor processorRef;
    }

    private static final class PreallocatedCommandQueue {
        private static final VarHandle VH_WRITE;
        private static final VarHandle VH_READ;

        static {
            try {
                MethodHandles.Lookup lookup = MethodHandles.lookup();
                VH_WRITE = lookup.findVarHandle(PreallocatedCommandQueue.class, "writeIndex", long.class);
                VH_READ = lookup.findVarHandle(PreallocatedCommandQueue.class, "readIndex", long.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private final int capacity;
        private final int mask;
        private final CommandSlot[] slots;
        private final Object producerLock = new Object();

        @SuppressWarnings("unused")
        private volatile long writeIndex = 0L;
        @SuppressWarnings("unused")
        private volatile long readIndex = 0L;
        private volatile long droppedCount = 0L;

        PreallocatedCommandQueue(int powerOfTwoCapacity) {
            this.capacity = powerOfTwoCapacity;
            this.mask = powerOfTwoCapacity - 1;
            this.slots = new CommandSlot[powerOfTwoCapacity];
            for (int i = 0; i < powerOfTwoCapacity; i++) {
                slots[i] = new CommandSlot();
            }
        }

        interface SlotWriter {
            void populate(CommandSlot slot);
        }

        boolean push(SlotWriter writer) {
            synchronized (producerLock) {
                long w = (long) VH_WRITE.getOpaque(this);
                long r = (long) VH_READ.getAcquire(this);
                if (w - r >= capacity) {
                    droppedCount++;
                    return false;
                }
                CommandSlot slot = slots[(int) (w & mask)];
                writer.populate(slot);
                VH_WRITE.setRelease(this, w + 1L);
                return true;
            }
        }

        long availableEnd() {
            return (long) VH_WRITE.getAcquire(this);
        }

        long currentRead() {
            return (long) VH_READ.getOpaque(this);
        }

        CommandSlot slotAt(long index) {
            return slots[(int) (index & mask)];
        }

        void advanceRead(long nextRead) {
            VH_READ.setRelease(this, nextRead);
        }

        boolean hasPending() {
            return availableEnd() != (long) VH_READ.getAcquire(this);
        }

        long droppedCount() {
            return droppedCount;
        }
    }

    private static final class RealTimeBusState {
        final int busIndex;
        final BusDescriptor descriptor;

        StereoPcmBuffer buffer = null;
        LivePcmStreamRing liveRing = null;
        int playheadFrame = 0;
        boolean playing = false;
        boolean looping = true;

        // Separate Model vs. Monitor insert processors
        BusProcessor modelFx = BusProcessor.BYPASS;
        BusProcessor monitorFx = BusProcessor.BYPASS;

        // Model Send gain & metering
        double modelTrimDb = 0.0;
        boolean modelMuted = false;
        boolean modelSoloed = false;
        final SampleRampSmoother modelSmoother = new SampleRampSmoother(1.0);
        final RealTimeStereoMeter modelMeter;

        // Independent Room Monitor Send gain & metering
        double monitorTrimDb = 0.0;
        boolean monitorMuted;
        final SampleRampSmoother monitorSmoother;
        final RealTimeStereoMeter monitorMeter;

        RealTimeBusState(int busIndex, BusDescriptor descriptor, double sampleRate) {
            this.busIndex = busIndex;
            this.descriptor = descriptor;
            this.modelMeter = new RealTimeStereoMeter(sampleRate);
            this.monitorMuted = descriptor.defaultMonitorMuted();
            this.monitorSmoother = new SampleRampSmoother(this.monitorMuted ? 0.0 : 1.0);
            this.monitorMeter = new RealTimeStereoMeter(sampleRate);
        }

        void updateModelTargetGain(boolean anySoloActive, int rampFrames) {
            boolean audible = !modelMuted && (!anySoloActive || modelSoloed);
            double target = audible ? AudioConstants.dbToLinear(modelTrimDb) : 0.0;
            modelSmoother.setTarget(target, rampFrames);
        }

        void updateMonitorTargetGain(int rampFrames) {
            double target = monitorMuted ? 0.0 : AudioConstants.dbToLinear(monitorTrimDb);
            monitorSmoother.setTarget(target, rampFrames);
        }

        StripTelemetry buildTelemetry(boolean targetedBySpace, float spaceLinearGain) {
            boolean isLive = liveRing != null;
            long srcId = buffer != null ? buffer.sourceId() : (isLive ? -1L : 0L);
            int frames = buffer != null ? buffer.frameCount() : 0;
            int ringAvail = liveRing != null ? liveRing.availableToRead() : 0;
            float extra = targetedBySpace ? spaceLinearGain : 1.0f;
            return new StripTelemetry(
                    busIndex,
                    descriptor.id(),
                    srcId,
                    isLive,
                    ringAvail,
                    frames,
                    playheadFrame,
                    playing,
                    looping,
                    modelTrimDb,
                    modelMuted,
                    modelSoloed,
                    targetedBySpace,
                    (float) modelSmoother.currentGain() * extra,
                    modelMeter.ballisticReading(),
                    modelMeter.windowReading(),
                    monitorTrimDb,
                    monitorMuted,
                    (float) monitorSmoother.currentGain(),
                    monitorMeter.ballisticReading(),
                    monitorMeter.windowReading()
            );
        }
    }

    private final List<BusDescriptor> topology;
    private final int busCount;
    private final int sampleRate;
    private final int trimSmoothingFrames;
    private final PreallocatedCommandQueue commandQueue = new PreallocatedCommandQueue(1024);
    private final LivePcmStreamRing monitorOutputRing = new LivePcmStreamRing(16_384);

    // Lock-free musical clock updated by Groove Lab / Real Loops without allocations
    private volatile double clockBeat = 0.0;
    private volatile double clockBpm = 120.0;
    private volatile boolean clockActive = false;

    // Real-time thread exclusive state
    private final RealTimeBusState[] buses;
    private final float[] ringScratchLR = new float[2];
    private final float[] modelFxScratchLR = new float[2];
    private final float[] monitorFxScratchLR = new float[2];
    private float[] monitorBlockScratch = new float[1024 * 2];

    private double masterTrimDb = 0.0;
    private boolean masterMuted = false;
    private final SampleRampSmoother masterSmoother = new SampleRampSmoother(1.0);
    private final RealTimeStereoMeter masterMeter;

    private double monitorMasterTrimDb = -6.0;
    private boolean monitorMasterMuted = false;
    private final SampleRampSmoother monitorMasterSmoother = new SampleRampSmoother(AudioConstants.dbToLinear(-6.0));
    private final RealTimeStereoMeter monitorMasterMeter;

    private final GiveMeSpaceEnvelope giveMeSpaceEnvelope;
    private GiveMeSpaceTarget giveMeSpaceTarget = GiveMeSpaceTarget.DRUMS_ONLY;
    private long customGiveMeSpaceMask = 0L;
    private long activeGiveMeSpaceMask;

    private boolean overloadLeftLatched = false;
    private boolean overloadRightLatched = false;
    private float maxLatchedPeakLinear = 0.0f;
    private boolean monitorOverloadLatched = false;
    private long totalRenderedFrames = 0L;

    private volatile MixerTelemetrySnapshot latestSnapshot;

    public MixEngine() {
        this(BusDescriptor.DEFAULT_TOPOLOGY, AudioConstants.SAMPLE_RATE, AudioConstants.DEFAULT_TRIM_SMOOTHING_SECONDS);
    }

    public MixEngine(int sampleRate, double trimSmoothingSeconds) {
        this(BusDescriptor.DEFAULT_TOPOLOGY, sampleRate, trimSmoothingSeconds);
    }

    public MixEngine(List<BusDescriptor> topology, int sampleRate, double trimSmoothingSeconds) {
        Objects.requireNonNull(topology, "topology");
        if (topology.isEmpty() || topology.size() > MAX_BUSES) {
            throw new IllegalArgumentException("Topology must contain 1.." + MAX_BUSES + " buses (got " + topology.size() + ")");
        }
        if (sampleRate != AudioConstants.SAMPLE_RATE) {
            throw new IllegalArgumentException("MixEngine operates strictly at 48,000 Hz (got " + sampleRate + ")");
        }
        this.topology = List.copyOf(topology);
        this.busCount = this.topology.size();
        this.sampleRate = sampleRate;
        this.trimSmoothingFrames = Math.max(1, (int) Math.round(trimSmoothingSeconds * sampleRate));
        this.buses = new RealTimeBusState[this.busCount];
        for (int i = 0; i < this.busCount; i++) {
            this.buses[i] = new RealTimeBusState(i, this.topology.get(i), sampleRate);
        }
        this.masterMeter = new RealTimeStereoMeter(sampleRate);
        this.monitorMasterMeter = new RealTimeStereoMeter(sampleRate);
        this.giveMeSpaceEnvelope = new GiveMeSpaceEnvelope(
                AudioConstants.DEFAULT_GIVE_ME_SPACE_OFFSET_DB,
                AudioConstants.DEFAULT_GIVE_ME_SPACE_ATTACK_SECONDS,
                AudioConstants.DEFAULT_GIVE_ME_SPACE_RELEASE_SECONDS,
                sampleRate
        );
        this.activeGiveMeSpaceMask = this.giveMeSpaceTarget.resolveMask(this.topology, this.customGiveMeSpaceMask);
        publishTelemetry();
    }

    public List<BusDescriptor> topology() {
        return topology;
    }

    public int busCount() {
        return busCount;
    }

    public int sampleRate() {
        return sampleRate;
    }

    public int trimSmoothingFrames() {
        return trimSmoothingFrames;
    }

    public LivePcmStreamRing monitorOutputRing() {
        return monitorOutputRing;
    }

    public int findBusIndex(String busId) {
        for (int i = 0; i < busCount; i++) {
            if (topology.get(i).id().equalsIgnoreCase(busId)) {
                return i;
            }
        }
        return -1;
    }

    private int checkBusIndex(int busIndex) {
        if (busIndex < 0 || busIndex >= busCount) {
            throw new IndexOutOfBoundsException("busIndex " + busIndex + " out of bounds for " + busCount + " buses");
        }
        return busIndex;
    }

    // --------------------------------------------------------- Lock-Free Musical Clock Update

    public void updateMusicalClock(double beat, double bpm, boolean active) {
        this.clockBeat = beat;
        this.clockBpm = bpm > 0.0 ? bpm : 120.0;
        this.clockActive = active;
    }

    // --------------------------------------------------------- Multi-Bus Control API (Index & BusId)

    public void setSource(StereoPcmBuffer buffer, BusId bus) {
        setSource(buffer, bus.index(), true);
    }

    public void setSource(StereoPcmBuffer buffer, BusId bus, boolean resetPlayhead) {
        setSource(buffer, bus.index(), resetPlayhead);
    }

    public void setSource(StereoPcmBuffer buffer, int busIndex, boolean resetPlayhead) {
        checkBusIndex(busIndex);
        if (buffer == null) {
            clearSource(busIndex);
            return;
        }
        if (buffer.sampleRate() != sampleRate) {
            throw new IllegalArgumentException("Source sample rate must match 48000 Hz");
        }
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUFFER_SOURCE;
            slot.busIndex = busIndex;
            slot.bufferRef = buffer;
            slot.ringRef = null;
            slot.boolArg1 = resetPlayhead;
        });
    }

    public void setLiveStreamSource(LivePcmStreamRing ring, BusId bus) {
        setLiveStreamSource(ring, bus.index());
    }

    public void setLiveStreamSource(LivePcmStreamRing ring, int busIndex) {
        checkBusIndex(busIndex);
        if (ring == null) {
            clearSource(busIndex);
            return;
        }
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_LIVE_STREAM_SOURCE;
            slot.busIndex = busIndex;
            slot.ringRef = ring;
            slot.bufferRef = null;
        });
    }

    public void clearSource(BusId bus) {
        clearSource(bus.index());
    }

    public void clearSource(int busIndex) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.CLEAR_SOURCE;
            slot.busIndex = busIndex;
            slot.bufferRef = null;
            slot.ringRef = null;
        });
    }

    public void play(BusId bus) {
        play(bus.index());
    }

    public void play(int busIndex) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_PLAYING;
            slot.busIndex = busIndex;
            slot.boolArg1 = true;
        });
    }

    public void stop(BusId bus) {
        stop(bus.index(), true);
    }

    public void stop(BusId bus, boolean resetToStart) {
        stop(bus.index(), resetToStart);
    }

    public void stop(int busIndex, boolean resetToStart) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.STOP;
            slot.busIndex = busIndex;
            slot.boolArg1 = resetToStart;
        });
    }

    public void restart(BusId bus) {
        restart(bus.index(), true);
    }

    public void restart(BusId bus, boolean autoPlay) {
        restart(bus.index(), autoPlay);
    }

    public void restart(int busIndex, boolean autoPlay) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.RESTART;
            slot.busIndex = busIndex;
            slot.boolArg1 = autoPlay;
        });
    }

    public void setLooping(boolean looping, BusId bus) {
        setLooping(looping, bus.index());
    }

    public void setLooping(boolean looping, int busIndex) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_LOOPING;
            slot.busIndex = busIndex;
            slot.boolArg1 = looping;
        });
    }

    public void setBusTrimDb(double db, BusId bus) {
        setBusTrimDb(db, bus.index(), false);
    }

    public void setBusTrimDb(double db, BusId bus, boolean immediate) {
        setBusTrimDb(db, bus.index(), immediate);
    }

    public void setBusTrimDb(double db, int busIndex, boolean immediate) {
        checkBusIndex(busIndex);
        double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MODEL_TRIM_DB;
            slot.busIndex = busIndex;
            slot.doubleArg1 = clamped;
            slot.boolArg1 = immediate;
        });
    }

    public void setBusMuted(boolean muted, BusId bus) {
        setBusMuted(muted, bus.index(), false);
    }

    public void setBusMuted(boolean muted, BusId bus, boolean immediate) {
        setBusMuted(muted, bus.index(), immediate);
    }

    public void setBusMuted(boolean muted, int busIndex, boolean immediate) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MODEL_MUTED;
            slot.busIndex = busIndex;
            slot.boolArg1 = muted;
            slot.boolArg2 = immediate;
        });
    }

    public void setBusSoloed(boolean soloed, BusId bus) {
        setBusSoloed(soloed, bus.index(), false);
    }

    public void setBusSoloed(boolean soloed, BusId bus, boolean immediate) {
        setBusSoloed(soloed, bus.index(), immediate);
    }

    public void setBusSoloed(boolean soloed, int busIndex, boolean immediate) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MODEL_SOLOED;
            slot.busIndex = busIndex;
            slot.boolArg1 = soloed;
            slot.boolArg2 = immediate;
        });
    }

    public void setBusMonitorTrimDb(double db, BusId bus) {
        setBusMonitorTrimDb(db, bus.index(), false);
    }

    public void setBusMonitorTrimDb(double db, BusId bus, boolean immediate) {
        setBusMonitorTrimDb(db, bus.index(), immediate);
    }

    public void setBusMonitorTrimDb(double db, int busIndex, boolean immediate) {
        checkBusIndex(busIndex);
        double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MONITOR_TRIM_DB;
            slot.busIndex = busIndex;
            slot.doubleArg1 = clamped;
            slot.boolArg1 = immediate;
        });
    }

    public void setBusMonitorMuted(boolean muted, BusId bus) {
        setBusMonitorMuted(muted, bus.index(), false);
    }

    public void setBusMonitorMuted(boolean muted, BusId bus, boolean immediate) {
        setBusMonitorMuted(muted, bus.index(), immediate);
    }

    public void setBusMonitorMuted(boolean muted, int busIndex, boolean immediate) {
        checkBusIndex(busIndex);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MONITOR_MUTED;
            slot.busIndex = busIndex;
            slot.boolArg1 = muted;
            slot.boolArg2 = immediate;
        });
    }

    /** Installs a Model-Send-only DSP insert processor (completely inaudible in Room Monitor). */
    public void setModelBusProcessor(BusId bus, BusProcessor processor) {
        setModelBusProcessor(bus.index(), processor);
    }

    public void setModelBusProcessor(int busIndex, BusProcessor processor) {
        checkBusIndex(busIndex);
        BusProcessor safe = processor != null ? processor : BusProcessor.BYPASS;
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MODEL_FX;
            slot.busIndex = busIndex;
            slot.processorRef = safe;
        });
    }

    /** Installs a Room-Monitor-only DSP insert processor (completely isolated from Model Send). */
    public void setMonitorBusProcessor(BusId bus, BusProcessor processor) {
        setMonitorBusProcessor(bus.index(), processor);
    }

    public void setMonitorBusProcessor(int busIndex, BusProcessor processor) {
        checkBusIndex(busIndex);
        BusProcessor safe = processor != null ? processor : BusProcessor.BYPASS;
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUS_MONITOR_FX;
            slot.busIndex = busIndex;
            slot.processorRef = safe;
        });
    }

    // --------------------------------------------------------- Backwards-Compatible StripId Overloads

    public void setSource(StereoPcmBuffer buffer, StripId strip) {
        setSource(buffer, strip.busIndex(), true);
    }

    public void setSource(StereoPcmBuffer buffer, StripId strip, boolean resetPlayhead) {
        setSource(buffer, strip.busIndex(), resetPlayhead);
    }

    public void setLiveStreamSource(LivePcmStreamRing ring, StripId strip) {
        setLiveStreamSource(ring, strip.busIndex());
    }

    public void clearSource(StripId strip) {
        clearSource(strip.busIndex());
    }

    public void play(StripId strip) {
        play(strip.busIndex());
    }

    public void stop(StripId strip) {
        stop(strip.busIndex(), true);
    }

    public void stop(StripId strip, boolean resetToStart) {
        stop(strip.busIndex(), resetToStart);
    }

    public void restart(StripId strip) {
        restart(strip.busIndex(), true);
    }

    public void restart(StripId strip, boolean autoPlay) {
        restart(strip.busIndex(), autoPlay);
    }

    public void setLooping(boolean looping, StripId strip) {
        setLooping(looping, strip.busIndex());
    }

    public void setStripTrimDb(double db, StripId strip) {
        setBusTrimDb(db, strip.busIndex(), false);
    }

    public void setStripTrimDb(double db, StripId strip, boolean immediate) {
        setBusTrimDb(db, strip.busIndex(), immediate);
    }

    public void setStripMuted(boolean muted, StripId strip) {
        setBusMuted(muted, strip.busIndex(), false);
    }

    public void setStripMuted(boolean muted, StripId strip, boolean immediate) {
        setBusMuted(muted, strip.busIndex(), immediate);
    }

    // --------------------------------------------------------- Master, Monitor Master & Give Me Space

    public void setMasterTrimDb(double db) {
        setMasterTrimDb(db, false);
    }

    public void setMasterTrimDb(double db, boolean immediate) {
        double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_MASTER_TRIM_DB;
            slot.doubleArg1 = clamped;
            slot.boolArg1 = immediate;
        });
    }

    public void setMasterMuted(boolean muted) {
        setMasterMuted(muted, false);
    }

    public void setMasterMuted(boolean muted, boolean immediate) {
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_MASTER_MUTED;
            slot.boolArg1 = muted;
            slot.boolArg2 = immediate;
        });
    }

    public void setMonitorMasterTrimDb(double db) {
        setMonitorMasterTrimDb(db, false);
    }

    public void setMonitorMasterTrimDb(double db, boolean immediate) {
        double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_MONITOR_MASTER_TRIM_DB;
            slot.doubleArg1 = clamped;
            slot.boolArg1 = immediate;
        });
    }

    public void setMonitorMasterMuted(boolean muted) {
        setMonitorMasterMuted(muted, false);
    }

    public void setMonitorMasterMuted(boolean muted, boolean immediate) {
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_MONITOR_MASTER_MUTED;
            slot.boolArg1 = muted;
            slot.boolArg2 = immediate;
        });
    }

    public void setGiveMeSpaceHeld(boolean held) {
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_GIVE_ME_SPACE_HELD;
            slot.boolArg1 = held;
        });
    }

    public void setGiveMeSpaceTarget(GiveMeSpaceTarget target) {
        Objects.requireNonNull(target, "target");
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_GIVE_ME_SPACE_TARGET;
            slot.targetArg = target;
            slot.longArg1 = 0L;
        });
    }

    public void setGiveMeSpaceCustomBusMask(long busBitMask) {
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_GIVE_ME_SPACE_TARGET;
            slot.targetArg = GiveMeSpaceTarget.CUSTOM_MASK;
            slot.longArg1 = busBitMask;
        });
    }

    public void handleFocusLost() {
        setGiveMeSpaceHeld(false);
    }

    public void configureGiveMeSpace(Double offsetDb, Double attackSeconds, Double releaseSeconds) {
        int mask = (offsetDb != null ? 1 : 0)
                | (attackSeconds != null ? 2 : 0)
                | (releaseSeconds != null ? 4 : 0);
        commandQueue.push(slot -> {
            slot.type = CommandType.CONFIGURE_GIVE_ME_SPACE;
            slot.maskFlags = mask;
            slot.doubleArg1 = offsetDb != null ? offsetDb : 0.0;
            slot.doubleArg2 = attackSeconds != null ? attackSeconds : 0.0;
            slot.doubleArg3 = releaseSeconds != null ? releaseSeconds : 0.0;
        });
    }

    public void clearOverloadLatch() {
        commandQueue.push(slot -> slot.type = CommandType.CLEAR_OVERLOAD_LATCH);
    }

    public void clearMonitorOverloadLatch() {
        commandQueue.push(slot -> slot.type = CommandType.CLEAR_MONITOR_OVERLOAD_LATCH);
    }

    public void resetMeasurementWindows() {
        commandQueue.push(slot -> slot.type = CommandType.RESET_MEASUREMENT_WINDOWS);
    }

    public MixerTelemetrySnapshot latestTelemetry() {
        return latestSnapshot;
    }

    public boolean hasPendingCommands() {
        return commandQueue.hasPending();
    }

    public long droppedCommandCount() {
        return commandQueue.droppedCount();
    }

    public void flushPendingCommands() {
        drainPendingCommands();
        publishTelemetry();
    }

    /**
     * Exclusive offline clock only. Apply queued commands without rendering samples
     * or replacing the published block telemetry.
     */
    public void drainOfflineCommands() {
        drainPendingCommands();
    }

    /**
     * Exclusive offline clock only. Apply queued input and read back the actual envelope
     * latch without rendering samples or replacing the published block telemetry.
     */
    public boolean synchronizeOfflineHold() {
        drainPendingCommands();
        return giveMeSpaceEnvelope.isHeld();
    }

    // --------------------------------------------------------- Offline & Real-Time Rendering

    public OfflineRenderResult renderOffline(int frameCount) {
        if (frameCount < 0) {
            throw new IllegalArgumentException("frameCount must be >= 0");
        }
        if (frameCount == 0) {
            drainPendingCommands();
            publishTelemetry();
            return new OfflineRenderResult(new float[0], new float[0], new float[0], new float[0], latestSnapshot);
        }
        float[] outModelL = new float[frameCount];
        float[] outModelR = new float[frameCount];
        float[] outMonL = new float[frameCount];
        float[] outMonR = new float[frameCount];
        processPlanarDual(outModelL, outModelR, outMonL, outMonR, frameCount);
        return new OfflineRenderResult(outModelL, outModelR, outMonL, outMonR, latestSnapshot);
    }

    public void processPlanar(float[] outLeft, float[] outRight, int frameCount) {
        processPlanarDual(outLeft, outRight, null, null, frameCount);
    }

    public void processPlanarDual(
            float[] outModelLeft,
            float[] outModelRight,
            float[] outMonitorLeft,
            float[] outMonitorRight,
            int frameCount
    ) {
        drainPendingCommands();
        if (frameCount <= 0) {
            publishTelemetry();
            return;
        }
        for (int frame = 0; frame < frameCount; frame++) {
            renderOneSampleFrame(
                    frame,
                    outModelLeft, frame, outModelRight, frame, false, null,
                    outMonitorLeft, frame, outMonitorRight, frame, false, null
            );
        }
        totalRenderedFrames += frameCount;
        publishTelemetry();
    }

    /**
     * Primary real-time callback driven by the Model Send output clock (or offline preview clock).
     * Writes interleaved Model Send floats and non-blockingly publishes Room Monitor frames to {@link #monitorOutputRing()}.
     */
    public void processInterleaved(float[] outModelInterleaved, int frameCount) {
        drainPendingCommands();
        if (frameCount <= 0) {
            publishTelemetry();
            return;
        }
        if (monitorBlockScratch.length < frameCount * 2) {
            monitorBlockScratch = new float[frameCount * 2];
        }
        for (int frame = 0; frame < frameCount; frame++) {
            int iL = frame * 2;
            int iR = iL + 1;
            renderOneSampleFrame(
                    frame,
                    null, iL, null, iR, true, outModelInterleaved,
                    null, iL, null, iR, true, monitorBlockScratch
            );
        }
        monitorOutputRing.writeInterleaved(monitorBlockScratch, 0, frameCount);
        totalRenderedFrames += frameCount;
        publishTelemetry();
    }

    /**
     * Secondary Room Monitor output puller:
     * <ul>
     *   <li>When {@code driveEngineDirectly == false} (Model Send is armed and driving {@link MixEngine}),
     *       drains {@code frameCount} frames from {@link #monitorOutputRing()} with bounded drift trimming.</li>
     *   <li>When {@code driveEngineDirectly == true} (Model Send is disarmed while Room Monitor is armed),
     *       drives {@link MixEngine} directly on the Room Monitor hardware clock.</li>
     * </ul>
     */
    public void pullMonitorInterleaved(float[] outMonitorInterleaved, int frameCount, boolean driveEngineDirectly) {
        if (driveEngineDirectly) {
            drainPendingCommands();
            if (frameCount <= 0) {
                publishTelemetry();
                return;
            }
            for (int frame = 0; frame < frameCount; frame++) {
                int iL = frame * 2;
                int iR = iL + 1;
                renderOneSampleFrame(
                        frame,
                        null, 0, null, 0, false, null,
                        null, iL, null, iR, true, outMonitorInterleaved
                );
            }
            totalRenderedFrames += frameCount;
            publishTelemetry();
            return;
        }

        // Bounded drift guard when two separate clocks (e.g. BlackHole + Speakers) run concurrently
        while (monitorOutputRing.availableToRead() > MONITOR_DRIFT_HIGH_WATER_FRAMES + frameCount) {
            monitorOutputRing.pollFrame(ringScratchLR);
        }
        for (int frame = 0; frame < frameCount; frame++) {
            monitorOutputRing.pollFrame(ringScratchLR);
            outMonitorInterleaved[frame * 2] = ringScratchLR[0];
            outMonitorInterleaved[frame * 2 + 1] = ringScratchLR[1];
        }
    }

    private void renderOneSampleFrame(
            int frameInBlock,
            float[] modelPlanarL, int modelIdxL, float[] modelPlanarR, int modelIdxR,
            boolean modelInterleaved, float[] modelInterleavedOut,
            float[] monPlanarL, int monIdxL, float[] monPlanarR, int monIdxR,
            boolean monInterleaved, float[] monInterleavedOut
    ) {
        final long globalFrame = totalRenderedFrames + frameInBlock;
        final double beatSnap = clockBeat;
        final double bpmSnap = clockBpm;
        final boolean clockOn = clockActive;

        final float spaceGain = giveMeSpaceEnvelope.nextSample();
        final long spaceMask = activeGiveMeSpaceMask;

        float rawModelSumL = 0.0f;
        float rawModelSumR = 0.0f;
        float rawMonSumL = 0.0f;
        float rawMonSumR = 0.0f;

        for (int b = 0; b < busCount; b++) {
            RealTimeBusState bus = buses[b];
            float dryL = 0.0f;
            float dryR = 0.0f;

            if (bus.playing) {
                if (bus.liveRing != null) {
                    bus.liveRing.pollFrame(ringScratchLR);
                    dryL = ringScratchLR[0];
                    dryR = ringScratchLR[1];
                } else if (bus.buffer != null) {
                    int len = bus.buffer.frameCount();
                    if (bus.playheadFrame < len) {
                        int pos = bus.playheadFrame;
                        dryL = bus.buffer.rawLeft()[pos];
                        dryR = bus.buffer.rawRight()[pos];
                        bus.playheadFrame = pos + 1;
                        if (bus.playheadFrame >= len) {
                            if (bus.looping) {
                                bus.playheadFrame = 0;
                            } else {
                                bus.playing = false;
                            }
                        }
                    } else {
                        bus.playing = false;
                    }
                }
            }

            // 1. Model Send branch: independent Model FX -> Model Trim/Mute/Solo -> Give Me Space (Model ONLY)
            modelFxScratchLR[0] = dryL;
            modelFxScratchLR[1] = dryR;
            bus.modelFx.processSample(globalFrame, sampleRate, modelFxScratchLR, beatSnap, bpmSnap, clockOn);

            float modelBaseGain = bus.modelSmoother.nextSample();
            boolean targeted = ((spaceMask >>> b) & 1L) != 0L;
            float modelEffGain = targeted ? (modelBaseGain * spaceGain) : modelBaseGain;
            float mOutL = modelFxScratchLR[0] * modelEffGain;
            float mOutR = modelFxScratchLR[1] * modelEffGain;
            bus.modelMeter.observe(mOutL, mOutR);
            rawModelSumL += mOutL;
            rawModelSumR += mOutR;

            // 2. Room Monitor branch: independent Monitor FX -> Monitor Trim/Mute (untouched by Model Solo/Space!)
            monitorFxScratchLR[0] = dryL;
            monitorFxScratchLR[1] = dryR;
            bus.monitorFx.processSample(globalFrame, sampleRate, monitorFxScratchLR, beatSnap, bpmSnap, clockOn);

            float monGain = bus.monitorSmoother.nextSample();
            float rOutL = monitorFxScratchLR[0] * monGain;
            float rOutR = monitorFxScratchLR[1] * monGain;
            bus.monitorMeter.observe(rOutL, rOutR);
            rawMonSumL += rOutL;
            rawMonSumR += rOutR;
        }

        // 3. Model Master Sum: preserve float headroom internally; measure & latch BEFORE final +/-1.0 clamp
        float mstModelGain = masterSmoother.nextSample();
        float unclippedModelL = rawModelSumL * mstModelGain;
        float unclippedModelR = rawModelSumR * mstModelGain;
        float safeRawModelL = Float.isFinite(unclippedModelL) ? unclippedModelL : 0.0f;
        float safeRawModelR = Float.isFinite(unclippedModelR) ? unclippedModelR : 0.0f;

        masterMeter.observe(safeRawModelL, safeRawModelR);
        float absML = Math.abs(safeRawModelL);
        float absMR = Math.abs(safeRawModelR);
        if (absML >= 1.0f) {
            overloadLeftLatched = true;
        }
        if (absMR >= 1.0f) {
            overloadRightLatched = true;
        }
        float peakModelLR = Math.max(absML, absMR);
        if (peakModelLR >= 1.0f && peakModelLR > maxLatchedPeakLinear) {
            maxLatchedPeakLinear = peakModelLR;
        }

        float clampedModelL = Math.clamp(safeRawModelL, -1.0f, 1.0f);
        float clampedModelR = Math.clamp(safeRawModelR, -1.0f, 1.0f);
        if (modelInterleaved && modelInterleavedOut != null) {
            modelInterleavedOut[modelIdxL] = clampedModelL;
            modelInterleavedOut[modelIdxR] = clampedModelR;
        } else if (modelPlanarL != null && modelPlanarR != null) {
            modelPlanarL[modelIdxL] = clampedModelL;
            modelPlanarR[modelIdxR] = clampedModelR;
        }

        // 4. Room Monitor Master Sum: preserve float headroom internally; clamp ONLY at final output
        float mstMonGain = monitorMasterSmoother.nextSample();
        float unclippedMonL = rawMonSumL * mstMonGain;
        float unclippedMonR = rawMonSumR * mstMonGain;
        float safeRawMonL = Float.isFinite(unclippedMonL) ? unclippedMonL : 0.0f;
        float safeRawMonR = Float.isFinite(unclippedMonR) ? unclippedMonR : 0.0f;

        monitorMasterMeter.observe(safeRawMonL, safeRawMonR);
        if (Math.max(Math.abs(safeRawMonL), Math.abs(safeRawMonR)) >= 1.0f) {
            monitorOverloadLatched = true;
        }

        float clampedMonL = Math.clamp(safeRawMonL, -1.0f, 1.0f);
        float clampedMonR = Math.clamp(safeRawMonR, -1.0f, 1.0f);
        if (monInterleaved && monInterleavedOut != null) {
            monInterleavedOut[monIdxL] = clampedMonL;
            monInterleavedOut[monIdxR] = clampedMonR;
        } else if (monPlanarL != null && monPlanarR != null) {
            monPlanarL[monIdxL] = clampedMonL;
            monPlanarR[monIdxR] = clampedMonR;
        }
    }

    private boolean isAnyBusSoloed() {
        for (int i = 0; i < busCount; i++) {
            if (buses[i].modelSoloed) {
                return true;
            }
        }
        return false;
    }

    private void refreshAllModelTargetGains(int rampFrames) {
        boolean anySolo = isAnyBusSoloed();
        for (int i = 0; i < busCount; i++) {
            buses[i].updateModelTargetGain(anySolo, rampFrames);
        }
    }

    private void drainPendingCommands() {
        long end = commandQueue.availableEnd();
        long r = commandQueue.currentRead();
        while (r < end) {
            CommandSlot slot = commandQueue.slotAt(r);
            applyCommandSlot(slot);
            slot.type = CommandType.NONE;
            slot.bufferRef = null;
            slot.ringRef = null;
            slot.processorRef = null;
            r++;
            commandQueue.advanceRead(r);
        }
    }

    private void applyCommandSlot(CommandSlot slot) {
        RealTimeBusState bus = (slot.busIndex >= 0 && slot.busIndex < busCount) ? buses[slot.busIndex] : buses[0];
        switch (slot.type) {
            case SET_BUFFER_SOURCE -> {
                bus.liveRing = null;
                bus.buffer = slot.bufferRef;
                if (slot.boolArg1 || bus.buffer == null || bus.playheadFrame >= bus.buffer.frameCount()) {
                    bus.playheadFrame = 0;
                }
            }
            case SET_LIVE_STREAM_SOURCE -> {
                bus.buffer = null;
                bus.liveRing = slot.ringRef;
                bus.playheadFrame = 0;
                bus.playing = (slot.ringRef != null);
            }
            case CLEAR_SOURCE -> {
                bus.buffer = null;
                bus.liveRing = null;
                bus.playheadFrame = 0;
                bus.playing = false;
            }
            case SET_PLAYING -> {
                if (bus.liveRing != null) {
                    bus.playing = slot.boolArg1;
                } else if (bus.buffer != null && bus.buffer.frameCount() > 0) {
                    if (slot.boolArg1 && bus.playheadFrame >= bus.buffer.frameCount()) {
                        bus.playheadFrame = 0;
                    }
                    bus.playing = slot.boolArg1;
                } else {
                    bus.playing = false;
                }
            }
            case STOP -> {
                bus.playing = false;
                if (slot.boolArg1) {
                    bus.playheadFrame = 0;
                }
                if (bus.liveRing != null) {
                    bus.liveRing.clear();
                }
            }
            case RESTART -> {
                bus.playheadFrame = 0;
                if (bus.liveRing != null) {
                    bus.liveRing.clear();
                    if (slot.boolArg1) {
                        bus.playing = true;
                    }
                } else if (slot.boolArg1 && bus.buffer != null && bus.buffer.frameCount() > 0) {
                    bus.playing = true;
                }
            }
            case SET_LOOPING -> bus.looping = slot.boolArg1;
            case SET_BUS_MODEL_TRIM_DB -> {
                bus.modelTrimDb = slot.doubleArg1;
                bus.updateModelTargetGain(isAnyBusSoloed(), slot.boolArg1 ? 0 : trimSmoothingFrames);
            }
            case SET_BUS_MODEL_MUTED -> {
                bus.modelMuted = slot.boolArg1;
                bus.updateModelTargetGain(isAnyBusSoloed(), slot.boolArg2 ? 0 : trimSmoothingFrames);
            }
            case SET_BUS_MODEL_SOLOED -> {
                bus.modelSoloed = slot.boolArg1;
                refreshAllModelTargetGains(slot.boolArg2 ? 0 : trimSmoothingFrames);
            }
            case SET_BUS_MONITOR_TRIM_DB -> {
                bus.monitorTrimDb = slot.doubleArg1;
                bus.updateMonitorTargetGain(slot.boolArg1 ? 0 : trimSmoothingFrames);
            }
            case SET_BUS_MONITOR_MUTED -> {
                bus.monitorMuted = slot.boolArg1;
                bus.updateMonitorTargetGain(slot.boolArg2 ? 0 : trimSmoothingFrames);
            }
            case SET_BUS_MODEL_FX -> {
                bus.modelFx = slot.processorRef != null ? slot.processorRef : BusProcessor.BYPASS;
                bus.modelFx.reset();
            }
            case SET_BUS_MONITOR_FX -> {
                bus.monitorFx = slot.processorRef != null ? slot.processorRef : BusProcessor.BYPASS;
                bus.monitorFx.reset();
            }
            case SET_MASTER_TRIM_DB -> {
                masterTrimDb = slot.doubleArg1;
                double target = masterMuted ? 0.0 : AudioConstants.dbToLinear(masterTrimDb);
                masterSmoother.setTarget(target, slot.boolArg1 ? 0 : trimSmoothingFrames);
            }
            case SET_MASTER_MUTED -> {
                masterMuted = slot.boolArg1;
                double target = masterMuted ? 0.0 : AudioConstants.dbToLinear(masterTrimDb);
                masterSmoother.setTarget(target, slot.boolArg2 ? 0 : trimSmoothingFrames);
            }
            case SET_MONITOR_MASTER_TRIM_DB -> {
                monitorMasterTrimDb = slot.doubleArg1;
                double target = monitorMasterMuted ? 0.0 : AudioConstants.dbToLinear(monitorMasterTrimDb);
                monitorMasterSmoother.setTarget(target, slot.boolArg1 ? 0 : trimSmoothingFrames);
            }
            case SET_MONITOR_MASTER_MUTED -> {
                monitorMasterMuted = slot.boolArg1;
                double target = monitorMasterMuted ? 0.0 : AudioConstants.dbToLinear(monitorMasterTrimDb);
                monitorMasterSmoother.setTarget(target, slot.boolArg2 ? 0 : trimSmoothingFrames);
            }
            case SET_GIVE_ME_SPACE_HELD -> giveMeSpaceEnvelope.setHeld(slot.boolArg1);
            case SET_GIVE_ME_SPACE_TARGET -> {
                giveMeSpaceTarget = slot.targetArg;
                customGiveMeSpaceMask = slot.longArg1;
                activeGiveMeSpaceMask = giveMeSpaceTarget.resolveMask(topology, customGiveMeSpaceMask);
            }
            case CONFIGURE_GIVE_ME_SPACE -> {
                Double off = (slot.maskFlags & 1) != 0 ? slot.doubleArg1 : null;
                Double atk = (slot.maskFlags & 2) != 0 ? slot.doubleArg2 : null;
                Double rel = (slot.maskFlags & 4) != 0 ? slot.doubleArg3 : null;
                giveMeSpaceEnvelope.updateParameters(off, atk, rel);
            }
            case CLEAR_OVERLOAD_LATCH -> {
                overloadLeftLatched = false;
                overloadRightLatched = false;
                maxLatchedPeakLinear = 0.0f;
            }
            case CLEAR_MONITOR_OVERLOAD_LATCH -> monitorOverloadLatched = false;
            case RESET_MEASUREMENT_WINDOWS -> {
                for (int i = 0; i < busCount; i++) {
                    buses[i].modelMeter.resetWindow();
                    buses[i].monitorMeter.resetWindow();
                }
                masterMeter.resetWindow();
                monitorMasterMeter.resetWindow();
            }
            case NONE -> {
            }
        }
    }

    private void publishTelemetry() {
        List<StripTelemetry> busSnaps = new ArrayList<>(busCount);
        float spaceLin = (float) giveMeSpaceEnvelope.currentLinearGain();
        long mask = activeGiveMeSpaceMask;
        for (int i = 0; i < busCount; i++) {
            boolean targeted = ((mask >>> i) & 1L) != 0L;
            busSnaps.add(buses[i].buildTelemetry(targeted, spaceLin));
        }
        this.latestSnapshot = new MixerTelemetrySnapshot(
                List.copyOf(busSnaps),
                masterTrimDb,
                masterMuted,
                (float) masterSmoother.currentGain(),
                masterMeter.ballisticReading(),
                masterMeter.windowReading(),
                overloadLeftLatched,
                overloadRightLatched,
                maxLatchedPeakLinear,
                monitorMasterTrimDb,
                monitorMasterMuted,
                (float) monitorMasterSmoother.currentGain(),
                monitorMasterMeter.ballisticReading(),
                monitorMasterMeter.windowReading(),
                monitorOverloadLatched,
                giveMeSpaceEnvelope.isHeld(),
                giveMeSpaceTarget,
                mask,
                giveMeSpaceEnvelope.offsetDb(),
                giveMeSpaceEnvelope.currentOffsetDb(),
                giveMeSpaceEnvelope.attackSeconds(),
                giveMeSpaceEnvelope.releaseSeconds(),
                new MusicalClockSnapshot(clockBeat, clockBpm, clockActive),
                totalRenderedFrames
        );
    }
}
