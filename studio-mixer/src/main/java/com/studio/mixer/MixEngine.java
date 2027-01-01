package com.studio.mixer;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Objects;

/**
 * Real-time 48 kHz stereo mixer engine for {@code Guitar + Guide -> Master Sum -> BlackHole 2ch}.
 *
 * <ul>
 *   <li>Testable completely headlessly without a window, hardware output, FM9, Studio, or running model.</li>
 *   <li>Steady-state per-sample loop executes zero heap allocations, zero locks, zero file I/O, and zero logging.</li>
 *   <li>Supports both pre-decoded {@link StereoPcmBuffer} sources (with independent Play/Stop/Restart/Loop)
 *       and live in-memory {@link LivePcmStreamRing} feeds (e.g., Practice Studio Groove Lab / Real Loops).</li>
 *   <li>Measures the stereo sum and latches overload flags ({@code >= 0.0 dBFS}) <b>before</b> the
 *       {@code [-1.0, 1.0]} output boundary clamp, preserving dynamics completely below full scale.</li>
 * </ul>
 */
public final class MixEngine {

    public record OfflineRenderResult(
            float[] left,
            float[] right,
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
        SET_STRIP_TRIM_DB,
        SET_STRIP_MUTED,
        SET_MASTER_TRIM_DB,
        SET_MASTER_MUTED,
        SET_GIVE_ME_SPACE_HELD,
        CONFIGURE_GIVE_ME_SPACE,
        CLEAR_OVERLOAD_LATCH,
        RESET_MEASUREMENT_WINDOWS
    }

    private static final class CommandSlot {
        CommandType type = CommandType.NONE;
        StripId strip = StripId.GUITAR;
        boolean boolArg1;
        boolean boolArg2;
        double doubleArg1;
        double doubleArg2;
        double doubleArg3;
        int maskFlags;
        StereoPcmBuffer bufferRef;
        LivePcmStreamRing ringRef;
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
        private final Object producerLock = new Object(); // serializes UI callers only; never touched by RT consumer

        @SuppressWarnings("unused")
        private volatile long writeIndex = 0L;
        @SuppressWarnings("unused")
        private volatile long readIndex = 0L;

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
    }

    private static final class RealTimeStripState {
        StereoPcmBuffer buffer = null;
        LivePcmStreamRing liveRing = null;
        int playheadFrame = 0;
        boolean playing = false;
        boolean looping = true;

        double trimDb = 0.0;
        boolean muted = false;
        final SampleRampSmoother smoother = new SampleRampSmoother(1.0);
        final RealTimeStereoMeter meter;

        RealTimeStripState(double sampleRate) {
            this.meter = new RealTimeStereoMeter(sampleRate);
        }

        void updateTargetGain(int rampFrames) {
            double target = muted ? 0.0 : AudioConstants.dbToLinear(trimDb);
            smoother.setTarget(target, rampFrames);
        }

        StripTelemetry buildTelemetry(float extraGainFactor) {
            boolean isLive = liveRing != null;
            long srcId = buffer != null ? buffer.sourceId() : (isLive ? -1L : 0L);
            int frames = buffer != null ? buffer.frameCount() : 0;
            int ringAvail = liveRing != null ? liveRing.availableToRead() : 0;
            return new StripTelemetry(
                    srcId,
                    isLive,
                    ringAvail,
                    frames,
                    playheadFrame,
                    playing,
                    looping,
                    trimDb,
                    muted,
                    (float) smoother.currentGain() * extraGainFactor,
                    meter.ballisticReading(),
                    meter.windowReading()
            );
        }
    }

    private final int sampleRate;
    private final int trimSmoothingFrames;
    private final PreallocatedCommandQueue commandQueue = new PreallocatedCommandQueue(512);

    // Real-time thread exclusive state
    private final RealTimeStripState guitarState;
    private final RealTimeStripState guideState;
    private final float[] ringScratchLR = new float[2];

    private double masterTrimDb = 0.0;
    private boolean masterMuted = false;
    private final SampleRampSmoother masterSmoother = new SampleRampSmoother(1.0);
    private final RealTimeStereoMeter masterMeter;

    private final GiveMeSpaceEnvelope giveMeSpaceEnvelope;
    private boolean overloadLeftLatched = false;
    private boolean overloadRightLatched = false;
    private float maxLatchedPeakLinear = 0.0f;
    private long totalRenderedFrames = 0L;

    private volatile MixerTelemetrySnapshot latestSnapshot;

    public MixEngine() {
        this(AudioConstants.SAMPLE_RATE, AudioConstants.DEFAULT_TRIM_SMOOTHING_SECONDS);
    }

    public MixEngine(int sampleRate, double trimSmoothingSeconds) {
        if (sampleRate != AudioConstants.SAMPLE_RATE) {
            throw new IllegalArgumentException("MixEngine operates strictly at 48,000 Hz (got " + sampleRate + ")");
        }
        this.sampleRate = sampleRate;
        this.trimSmoothingFrames = Math.max(1, (int) Math.round(trimSmoothingSeconds * sampleRate));
        this.guitarState = new RealTimeStripState(sampleRate);
        this.guideState = new RealTimeStripState(sampleRate);
        this.masterMeter = new RealTimeStereoMeter(sampleRate);
        this.giveMeSpaceEnvelope = new GiveMeSpaceEnvelope(
                AudioConstants.DEFAULT_GIVE_ME_SPACE_OFFSET_DB,
                AudioConstants.DEFAULT_GIVE_ME_SPACE_ATTACK_SECONDS,
                AudioConstants.DEFAULT_GIVE_ME_SPACE_RELEASE_SECONDS,
                sampleRate
        );
        publishTelemetry();
    }

    public int sampleRate() {
        return sampleRate;
    }

    public int trimSmoothingFrames() {
        return trimSmoothingFrames;
    }

    // --------------------------------------------------------- Control Thread API

    public void setSource(StereoPcmBuffer buffer, StripId strip) {
        setSource(buffer, strip, true);
    }

    public void setSource(StereoPcmBuffer buffer, StripId strip, boolean resetPlayhead) {
        Objects.requireNonNull(strip, "strip");
        if (buffer == null) {
            clearSource(strip);
            return;
        }
        if (buffer.sampleRate() != sampleRate) {
            throw new IllegalArgumentException("Source sample rate must match 48000 Hz");
        }
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_BUFFER_SOURCE;
            slot.strip = strip;
            slot.bufferRef = buffer;
            slot.ringRef = null;
            slot.boolArg1 = resetPlayhead;
        });
    }

    /** Connects a live lock-free 48 kHz stereo PCM ring buffer (such as Practice Studio's live guide feed). */
    public void setLiveStreamSource(LivePcmStreamRing ring, StripId strip) {
        Objects.requireNonNull(strip, "strip");
        if (ring == null) {
            clearSource(strip);
            return;
        }
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_LIVE_STREAM_SOURCE;
            slot.strip = strip;
            slot.ringRef = ring;
            slot.bufferRef = null;
        });
    }

    public void clearSource(StripId strip) {
        Objects.requireNonNull(strip, "strip");
        commandQueue.push(slot -> {
            slot.type = CommandType.CLEAR_SOURCE;
            slot.strip = strip;
            slot.bufferRef = null;
            slot.ringRef = null;
        });
    }

    public void play(StripId strip) {
        Objects.requireNonNull(strip, "strip");
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_PLAYING;
            slot.strip = strip;
            slot.boolArg1 = true;
        });
    }

    public void stop(StripId strip) {
        stop(strip, true);
    }

    public void stop(StripId strip, boolean resetToStart) {
        Objects.requireNonNull(strip, "strip");
        commandQueue.push(slot -> {
            slot.type = CommandType.STOP;
            slot.strip = strip;
            slot.boolArg1 = resetToStart;
        });
    }

    public void restart(StripId strip) {
        restart(strip, true);
    }

    public void restart(StripId strip, boolean autoPlay) {
        Objects.requireNonNull(strip, "strip");
        commandQueue.push(slot -> {
            slot.type = CommandType.RESTART;
            slot.strip = strip;
            slot.boolArg1 = autoPlay;
        });
    }

    public void setLooping(boolean looping, StripId strip) {
        Objects.requireNonNull(strip, "strip");
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_LOOPING;
            slot.strip = strip;
            slot.boolArg1 = looping;
        });
    }

    public void setStripTrimDb(double db, StripId strip) {
        setStripTrimDb(db, strip, false);
    }

    public void setStripTrimDb(double db, StripId strip, boolean immediate) {
        Objects.requireNonNull(strip, "strip");
        double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_STRIP_TRIM_DB;
            slot.strip = strip;
            slot.doubleArg1 = clamped;
            slot.boolArg1 = immediate;
        });
    }

    public void setStripMuted(boolean muted, StripId strip) {
        setStripMuted(muted, strip, false);
    }

    public void setStripMuted(boolean muted, StripId strip, boolean immediate) {
        Objects.requireNonNull(strip, "strip");
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_STRIP_MUTED;
            slot.strip = strip;
            slot.boolArg1 = muted;
            slot.boolArg2 = immediate;
        });
    }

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

    public void setGiveMeSpaceHeld(boolean held) {
        commandQueue.push(slot -> {
            slot.type = CommandType.SET_GIVE_ME_SPACE_HELD;
            slot.boolArg1 = held;
        });
    }

    /** Clears any held gesture (such as <i>Give me space</i>) on focus loss, smoothly releasing Guide to saved level. */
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

    public void resetMeasurementWindows() {
        commandQueue.push(slot -> slot.type = CommandType.RESET_MEASUREMENT_WINDOWS);
    }

    public MixerTelemetrySnapshot latestTelemetry() {
        return latestSnapshot;
    }

    public void flushPendingCommands() {
        drainPendingCommands();
        publishTelemetry();
    }

    // --------------------------------------------------------- Offline & Real-Time Rendering

    public OfflineRenderResult renderOffline(int frameCount) {
        if (frameCount < 0) {
            throw new IllegalArgumentException("frameCount must be >= 0");
        }
        if (frameCount == 0) {
            drainPendingCommands();
            publishTelemetry();
            return new OfflineRenderResult(new float[0], new float[0], latestSnapshot);
        }
        float[] outL = new float[frameCount];
        float[] outR = new float[frameCount];
        processPlanar(outL, outR, frameCount);
        return new OfflineRenderResult(outL, outR, latestSnapshot);
    }

    /** Real-time entry point writing planar float32 stereo channels (zero allocations in sample loop). */
    public void processPlanar(float[] outLeft, float[] outRight, int frameCount) {
        drainPendingCommands();
        if (frameCount <= 0) {
            publishTelemetry();
            return;
        }
        for (int frame = 0; frame < frameCount; frame++) {
            renderOneSampleFrame(outLeft, frame, outRight, frame, false, null);
        }
        totalRenderedFrames += frameCount;
        publishTelemetry();
    }

    /** Real-time entry point writing interleaved float32 stereo samples {@code [L0, R0, L1, R1, ...]} for PortAudio. */
    public void processInterleaved(float[] outInterleaved, int frameCount) {
        drainPendingCommands();
        if (frameCount <= 0) {
            publishTelemetry();
            return;
        }
        for (int frame = 0; frame < frameCount; frame++) {
            renderOneSampleFrame(null, frame * 2, null, frame * 2 + 1, true, outInterleaved);
        }
        totalRenderedFrames += frameCount;
        publishTelemetry();
    }

    private void renderOneSampleFrame(
            float[] planarL,
            int idxL,
            float[] planarR,
            int idxR,
            boolean interleaved,
            float[] interleavedOut
    ) {
        // 1. Sample Guitar strip (silent if empty or stopped)
        float gtrInL = 0.0f;
        float gtrInR = 0.0f;
        if (guitarState.playing) {
            if (guitarState.liveRing != null) {
                guitarState.liveRing.pollFrame(ringScratchLR);
                gtrInL = ringScratchLR[0];
                gtrInR = ringScratchLR[1];
            } else if (guitarState.buffer != null) {
                int len = guitarState.buffer.frameCount();
                if (guitarState.playheadFrame < len) {
                    int pos = guitarState.playheadFrame;
                    gtrInL = guitarState.buffer.rawLeft()[pos];
                    gtrInR = guitarState.buffer.rawRight()[pos];
                    guitarState.playheadFrame = pos + 1;
                    if (guitarState.playheadFrame >= len) {
                        if (guitarState.looping) {
                            guitarState.playheadFrame = 0;
                        } else {
                            guitarState.playing = false;
                        }
                    }
                } else {
                    guitarState.playing = false;
                }
            }
        }
        float gtrGain = guitarState.smoother.nextSample();
        float gtrOutL = gtrInL * gtrGain;
        float gtrOutR = gtrInR * gtrGain;
        guitarState.meter.observe(gtrOutL, gtrOutR);

        // 2. Sample Guide strip (silent if empty or stopped) + Give Me Space offset
        float gdeInL = 0.0f;
        float gdeInR = 0.0f;
        if (guideState.playing) {
            if (guideState.liveRing != null) {
                guideState.liveRing.pollFrame(ringScratchLR);
                gdeInL = ringScratchLR[0];
                gdeInR = ringScratchLR[1];
            } else if (guideState.buffer != null) {
                int len = guideState.buffer.frameCount();
                if (guideState.playheadFrame < len) {
                    int pos = guideState.playheadFrame;
                    gdeInL = guideState.buffer.rawLeft()[pos];
                    gdeInR = guideState.buffer.rawRight()[pos];
                    guideState.playheadFrame = pos + 1;
                    if (guideState.playheadFrame >= len) {
                        if (guideState.looping) {
                            guideState.playheadFrame = 0;
                        } else {
                            guideState.playing = false;
                        }
                    }
                } else {
                    guideState.playing = false;
                }
            }
        }
        float gdeBaseGain = guideState.smoother.nextSample();
        float spaceGain = giveMeSpaceEnvelope.nextSample();
        float gdeEffectiveGain = gdeBaseGain * spaceGain;
        float gdeOutL = gdeInL * gdeEffectiveGain;
        float gdeOutR = gdeInR * gdeEffectiveGain;
        guideState.meter.observe(gdeOutL, gdeOutR);

        // 3. Master sum & smoothed master trim/mute
        float mstGain = masterSmoother.nextSample();
        float rawSumL = (gtrOutL + gdeOutL) * mstGain;
        float rawSumR = (gtrOutR + gdeOutR) * mstGain;

        // 4. Measure stereo sum & latch overload BEFORE any clipping protection
        float safeRawL = Float.isFinite(rawSumL) ? rawSumL : 0.0f;
        float safeRawR = Float.isFinite(rawSumR) ? rawSumR : 0.0f;
        masterMeter.observe(safeRawL, safeRawR);

        float absL = Math.abs(safeRawL);
        float absR = Math.abs(safeRawR);
        if (absL >= 1.0f) {
            overloadLeftLatched = true;
        }
        if (absR >= 1.0f) {
            overloadRightLatched = true;
        }
        float peakLR = Math.max(absL, absR);
        if (peakLR >= 1.0f && peakLR > maxLatchedPeakLinear) {
            maxLatchedPeakLinear = peakLR;
        }

        // 5. Linear pass-through below full scale (preserving dynamics); hard boundary clamp at +/- 1.0f
        float clampedL = Math.clamp(safeRawL, -1.0f, 1.0f);
        float clampedR = Math.clamp(safeRawR, -1.0f, 1.0f);
        if (interleaved) {
            interleavedOut[idxL] = clampedL;
            interleavedOut[idxR] = clampedR;
        } else {
            planarL[idxL] = clampedL;
            planarR[idxR] = clampedR;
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
            r++;
            commandQueue.advanceRead(r);
        }
    }

    private void applyCommandSlot(CommandSlot slot) {
        RealTimeStripState stripState = slot.strip == StripId.GUITAR ? guitarState : guideState;
        switch (slot.type) {
            case SET_BUFFER_SOURCE -> {
                stripState.liveRing = null;
                stripState.buffer = slot.bufferRef;
                if (slot.boolArg1 || stripState.buffer == null || stripState.playheadFrame >= stripState.buffer.frameCount()) {
                    stripState.playheadFrame = 0;
                }
            }
            case SET_LIVE_STREAM_SOURCE -> {
                stripState.buffer = null;
                stripState.liveRing = slot.ringRef;
                stripState.playheadFrame = 0;
                stripState.playing = (slot.ringRef != null);
            }
            case CLEAR_SOURCE -> {
                stripState.buffer = null;
                stripState.liveRing = null;
                stripState.playheadFrame = 0;
                stripState.playing = false;
            }
            case SET_PLAYING -> {
                if (stripState.liveRing != null) {
                    stripState.playing = slot.boolArg1;
                } else if (stripState.buffer != null && stripState.buffer.frameCount() > 0) {
                    if (slot.boolArg1 && stripState.playheadFrame >= stripState.buffer.frameCount()) {
                        stripState.playheadFrame = 0;
                    }
                    stripState.playing = slot.boolArg1;
                } else {
                    stripState.playing = false;
                }
            }
            case STOP -> {
                stripState.playing = false;
                if (slot.boolArg1) {
                    stripState.playheadFrame = 0;
                }
                if (stripState.liveRing != null) {
                    stripState.liveRing.clear();
                }
            }
            case RESTART -> {
                stripState.playheadFrame = 0;
                if (stripState.liveRing != null) {
                    stripState.liveRing.clear();
                    if (slot.boolArg1) {
                        stripState.playing = true;
                    }
                } else if (slot.boolArg1 && stripState.buffer != null && stripState.buffer.frameCount() > 0) {
                    stripState.playing = true;
                }
            }
            case SET_LOOPING -> stripState.looping = slot.boolArg1;
            case SET_STRIP_TRIM_DB -> {
                stripState.trimDb = slot.doubleArg1;
                stripState.updateTargetGain(slot.boolArg1 ? 0 : trimSmoothingFrames);
            }
            case SET_STRIP_MUTED -> {
                stripState.muted = slot.boolArg1;
                stripState.updateTargetGain(slot.boolArg2 ? 0 : trimSmoothingFrames);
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
            case SET_GIVE_ME_SPACE_HELD -> giveMeSpaceEnvelope.setHeld(slot.boolArg1);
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
            case RESET_MEASUREMENT_WINDOWS -> {
                guitarState.meter.resetWindow();
                guideState.meter.resetWindow();
                masterMeter.resetWindow();
            }
            case NONE -> {
            }
        }
    }

    private void publishTelemetry() {
        this.latestSnapshot = new MixerTelemetrySnapshot(
                guitarState.buildTelemetry(1.0f),
                guideState.buildTelemetry((float) giveMeSpaceEnvelope.currentLinearGain()),
                masterTrimDb,
                masterMuted,
                (float) masterSmoother.currentGain(),
                masterMeter.ballisticReading(),
                masterMeter.windowReading(),
                overloadLeftLatched,
                overloadRightLatched,
                maxLatchedPeakLinear,
                giveMeSpaceEnvelope.isHeld(),
                giveMeSpaceEnvelope.offsetDb(),
                giveMeSpaceEnvelope.currentOffsetDb(),
                giveMeSpaceEnvelope.attackSeconds(),
                giveMeSpaceEnvelope.releaseSeconds(),
                totalRenderedFrames
        );
    }
}
