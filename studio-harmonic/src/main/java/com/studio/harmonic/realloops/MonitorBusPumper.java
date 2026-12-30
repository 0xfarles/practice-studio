package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Clock-isolated secondary Room Monitor bus for {@link WavSectionLooperEngine}.
 *
 * <p>Consumes dry mixed stereo float frames from a bounded non-blocking ring buffer on its own
 * daemon thread ({@code studio-wav-monitor}) and drives an optional secondary {@link PcmAudioSink}
 * (e.g., MacBook Pro Speakers or Fractal FM9 headphones) with:
 * <ul>
 *   <li>Independent {@code -48..0 dB} room monitor gain + 1-click {@code Ghost Mute}</li>
 *   <li>Click-free {@code 10 ms} ({@code 480}-sample) per-sample gain ramping</li>
 *   <li>{@code 1,024}-frame monitor line prefilled with zeros on open/flush and {@code 768}-frame
 *       ring warm-up cushion before consumption</li>
 *   <li>Crossfaded ({@code 10 ms}) resynchronisations back to {@code 768} frames on both high-water
 *       ({@code > 2,304} frames) and sustained ring starvation ({@code > 200 ms} empty after warm-up)</li>
 *   <li>Running counters ({@code droppedFrames}, {@code underrunCount}, {@code resyncCount}) with
 *       1 Hz {@code DEBUG} telemetry and {@code WARN} resync logs</li>
 *   <li>Same-device guard preventing unintentional audio doubling when set to the A2A Send sink</li>
 * </ul>
 *
 * <p>Crucially, {@link #offerStereo(float[], int)} NEVER blocks the primary {@code A2A Send} pump.
 */
public final class MonitorBusPumper implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorBusPumper.class);

    public static final String OFF_DEVICE = "Off";
    public static final int RING_CAPACITY_FRAMES = 8192; // ~170 ms at 48 kHz
    public static final int MONITOR_BUFFER_FRAMES = 1024; // ~21.3 ms hardware line buffer
    public static final int TARGET_RING_FRAMES = 768; // 16 ms steady-state ring cushion
    public static final int RESYNC_HIGH_WATER_FRAMES = 3 * TARGET_RING_FRAMES; // 2,304 frames (48 ms)
    public static final int CHUNK_FRAMES = 512;
    public static final int XFADE_FRAMES = 480; // 10 ms at 48 kHz
    private static final int RAMP_FRAMES = XFADE_FRAMES;
    public static final long EMPTY_RESYNC_NANOS = 200_000_000L; // 200 ms empty ring after warm-up
    public static final long TELEMETRY_LOG_INTERVAL_NANOS = 1_000_000_000L; // 1 s DEBUG log cadence

    private static final byte[] ZERO_LINE_BYTES = new byte[MONITOR_BUFFER_FRAMES * RealLoopAudioDecoder.CHANNELS * 2];

    private final PcmAudioSink sink;
    private final LongSupplier nanoClock;
    private final boolean autoStartThread;

    private final Object stateLock = new Object();
    private final Object ringLock = new Object();

    private final float[] ringL = new float[RING_CAPACITY_FRAMES];
    private final float[] ringR = new float[RING_CAPACITY_FRAMES];
    private int readPos;
    private int writePos;
    private int bufferedFrames;

    // Warm-up, flush fade-out, overflow, and telemetry counters (guarded by ringLock)
    private boolean awaitingPrefill = true;
    private boolean xfadeFromSilenceOnResume = true;
    private boolean ringOverflowed;
    private boolean pendingFadeOutFlush;
    private final float[] flushFadeL = new float[XFADE_FRAMES];
    private final float[] flushFadeR = new float[XFADE_FRAMES];
    private int flushFadeLen;
    private long emptySinceNanos = -1L;
    private long lastTelemetryLogNanos;
    private long droppedFrames;
    private long underrunCount;
    private long resyncCount;

    private String primaryDevice;
    private String requestedDevice;
    private double gainDb;
    private boolean muted;
    private boolean playing;
    private boolean sinkOpen;
    private boolean sameDeviceBlocked;
    private String statusNote = "";
    private boolean closed;

    // Pump-thread DSP state
    private float curGain;
    private final float[] xfadeOutL = new float[XFADE_FRAMES];
    private final float[] xfadeOutR = new float[XFADE_FRAMES];
    private int xfadePos;
    private int xfadeTotal;
    private float lastDryL;
    private float lastDryR;

    private final Thread monitorThread;

    public MonitorBusPumper(
            PcmAudioSink sink,
            String initialPrimaryDevice,
            String initialMonitorDevice,
            double initialGainDb,
            boolean initialMuted
    ) {
        this(sink, initialPrimaryDevice, initialMonitorDevice, initialGainDb, initialMuted, true, System::nanoTime);
    }

    /** Package-private constructor supporting deterministic single-chunk stepping in unit tests. */
    MonitorBusPumper(
            PcmAudioSink sink,
            String initialPrimaryDevice,
            String initialMonitorDevice,
            double initialGainDb,
            boolean initialMuted,
            boolean autoStartThread
    ) {
        this(sink, initialPrimaryDevice, initialMonitorDevice, initialGainDb, initialMuted,
                autoStartThread, System::nanoTime);
    }

    /** Package-private constructor with injectable monotonic clock for deterministic drift/timeout tests. */
    MonitorBusPumper(
            PcmAudioSink sink,
            String initialPrimaryDevice,
            String initialMonitorDevice,
            double initialGainDb,
            boolean initialMuted,
            boolean autoStartThread,
            LongSupplier nanoClock
    ) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.autoStartThread = autoStartThread;
        this.primaryDevice = normalizePrimaryDevice(initialPrimaryDevice);
        this.requestedDevice = normalizeMonitorDevice(initialMonitorDevice);
        this.gainDb = Math.clamp(Double.isFinite(initialGainDb) ? initialGainDb : -12.0, -48.0, 0.0);
        this.muted = initialMuted;
        this.curGain = computeTargetGain(this.gainDb, this.muted);
        recomputeSameDeviceGuardLocked();

        if (autoStartThread) {
            this.monitorThread = new Thread(this::pumpLoop, "studio-wav-monitor");
            this.monitorThread.setDaemon(true);
            this.monitorThread.setPriority(Math.min(Thread.MAX_PRIORITY, Thread.NORM_PRIORITY + 1));
            this.monitorThread.start();
        } else {
            this.monitorThread = null;
        }
    }

    public String requestedDevice() {
        synchronized (stateLock) {
            return requestedDevice;
        }
    }

    public String activeOrRequestedDevice() {
        synchronized (stateLock) {
            if (requestedDevice.isEmpty()) {
                return "";
            }
            return sinkOpen ? sink.activeDeviceName() : requestedDevice;
        }
    }

    public double gainDb() {
        synchronized (stateLock) {
            return gainDb;
        }
    }

    public boolean isMuted() {
        synchronized (stateLock) {
            return muted;
        }
    }

    public boolean isEnabled() {
        synchronized (stateLock) {
            return !requestedDevice.isEmpty();
        }
    }

    public boolean isSameDeviceBlocked() {
        synchronized (stateLock) {
            return sameDeviceBlocked;
        }
    }

    /** Returns true when a valid distinct Monitor device is configured (and not blocked/errored). */
    public boolean isActive() {
        synchronized (stateLock) {
            return !requestedDevice.isEmpty() && !sameDeviceBlocked && (sinkOpen || !playing);
        }
    }

    public String statusNote() {
        synchronized (stateLock) {
            return statusNote;
        }
    }

    public long droppedFrames() {
        synchronized (ringLock) {
            return droppedFrames;
        }
    }

    public long underrunCount() {
        synchronized (ringLock) {
            return underrunCount;
        }
    }

    public long resyncCount() {
        synchronized (ringLock) {
            return resyncCount;
        }
    }

    public int bufferedFrames() {
        synchronized (ringLock) {
            return bufferedFrames;
        }
    }

    public boolean isAwaitingPrefill() {
        synchronized (ringLock) {
            return awaitingPrefill;
        }
    }

    /** Updates primary A2A Send device name so the same-device doubling guard stays accurate. */
    public void setPrimaryDevice(String primaryDeviceName) {
        boolean needClose = false;
        boolean needOpenAndStart = false;
        synchronized (stateLock) {
            this.primaryDevice = normalizePrimaryDevice(primaryDeviceName);
            boolean wasBlocked = this.sameDeviceBlocked;
            recomputeSameDeviceGuardLocked();
            if (this.sameDeviceBlocked && sinkOpen) {
                needClose = true;
            } else if (wasBlocked && !this.sameDeviceBlocked && playing && !requestedDevice.isEmpty() && !sinkOpen) {
                needOpenAndStart = true;
            }
        }
        if (needClose) {
            closeSinkSafely();
        } else if (needOpenAndStart) {
            openAndStartSinkSafely();
        }
    }

    /** Sets Room Monitor output device ({@code ""} or {@code "Off"} disables the monitor bus). */
    public void setDevice(String deviceName) {
        String norm = normalizeMonitorDevice(deviceName);
        boolean shouldOpen;
        synchronized (stateLock) {
            if (norm.equals(this.requestedDevice)) {
                return;
            }
            this.requestedDevice = norm;
            this.statusNote = "";
            recomputeSameDeviceGuardLocked();
            shouldOpen = playing && !requestedDevice.isEmpty() && !sameDeviceBlocked;
        }
        closeSinkSafely();
        flushRing();
        if (shouldOpen) {
            openAndStartSinkSafely();
        }
    }

    public void setGainDb(double gainDb) {
        double clamped = Math.clamp(Double.isFinite(gainDb) ? gainDb : -12.0, -48.0, 0.0);
        synchronized (stateLock) {
            this.gainDb = clamped;
        }
    }

    public void setMuted(boolean muted) {
        synchronized (stateLock) {
            this.muted = muted;
        }
    }

    public void startPlayback() {
        boolean shouldOpen;
        synchronized (stateLock) {
            if (closed) {
                return;
            }
            playing = true;
            recomputeSameDeviceGuardLocked();
            shouldOpen = !requestedDevice.isEmpty() && !sameDeviceBlocked;
        }
        flushRing();
        if (shouldOpen) {
            openAndStartSinkSafely();
        }
        synchronized (ringLock) {
            ringLock.notifyAll();
        }
    }

    public void stopPlayback() {
        synchronized (stateLock) {
            playing = false;
            if (sinkOpen) {
                sink.stop();
                sink.flush();
            }
        }
        flushRing();
        synchronized (ringLock) {
            ringLock.notifyAll();
        }
    }

    /** Resets ring buffer and re-arms zero-prefill + 768-frame warm-up cushion. */
    public void flushRing() {
        synchronized (ringLock) {
            readPos = 0;
            writePos = 0;
            bufferedFrames = 0;
            awaitingPrefill = true;
            xfadeFromSilenceOnResume = true;
            ringOverflowed = false;
            pendingFadeOutFlush = false;
            flushFadeLen = 0;
            emptySinceNanos = -1L;
        }
    }

    /**
     * Click-free flush for live playhead jumps (nudge / sync / play-from-start): captures up to
     * {@code 10 ms} ({@value #XFADE_FRAMES} frames) from the front of the ring for a smooth fade-out,
     * flushes the ring immediately so new post-jump audio begins filling cleanly, and re-arms
     * zero-prefill + {@value #TARGET_RING_FRAMES}-frame warm-up. Never blocks the caller.
     */
    public void fadeOutFlushAndPrefill() {
        if (!isReadyToPump()) {
            flushRing();
            return;
        }
        synchronized (ringLock) {
            int copy = Math.min(XFADE_FRAMES, bufferedFrames);
            for (int i = 0; i < copy; i++) {
                int idx = (readPos + i) % RING_CAPACITY_FRAMES;
                flushFadeL[i] = ringL[idx];
                flushFadeR[i] = ringR[idx];
            }
            flushFadeLen = copy;
            readPos = 0;
            writePos = 0;
            bufferedFrames = 0;
            pendingFadeOutFlush = true;
            awaitingPrefill = true;
            xfadeFromSilenceOnResume = true;
            ringOverflowed = false;
            emptySinceNanos = -1L;
            ringLock.notifyAll();
        }
    }

    /**
     * Non-blocking push of dry mixed interleaved stereo float frames from the primary pump.
     * Drops oldest buffered monitor frames rather than ever stalling {@code A2A Send}, counting
     * every dropped frame and flagging a smooth crossfade on recovery.
     */
    public void offerStereo(float[] interleavedDryStereo, int frameCount) {
        if (frameCount <= 0 || interleavedDryStereo == null) {
            return;
        }
        synchronized (stateLock) {
            if (closed || !playing || requestedDevice.isEmpty() || sameDeviceBlocked || !sinkOpen) {
                return;
            }
        }
        synchronized (ringLock) {
            if (frameCount >= RING_CAPACITY_FRAMES) {
                int skip = frameCount - (RING_CAPACITY_FRAMES - 1);
                droppedFrames += (long) bufferedFrames + skip;
                readPos = 0;
                writePos = 0;
                bufferedFrames = 0;
                ringOverflowed = true;
                for (int f = skip; f < frameCount; f++) {
                    ringL[writePos] = interleavedDryStereo[f * 2];
                    ringR[writePos] = interleavedDryStereo[f * 2 + 1];
                    writePos = (writePos + 1) % RING_CAPACITY_FRAMES;
                    bufferedFrames++;
                }
            } else {
                int overflow = (bufferedFrames + frameCount) - RING_CAPACITY_FRAMES;
                if (overflow > 0) {
                    readPos = (readPos + overflow) % RING_CAPACITY_FRAMES;
                    bufferedFrames -= overflow;
                    droppedFrames += overflow;
                    ringOverflowed = true;
                }
                for (int f = 0; f < frameCount; f++) {
                    ringL[writePos] = interleavedDryStereo[f * 2];
                    ringR[writePos] = interleavedDryStereo[f * 2 + 1];
                    writePos = (writePos + 1) % RING_CAPACITY_FRAMES;
                }
                bufferedFrames += frameCount;
            }
            ringLock.notifyAll();
        }
    }

    /** Package-private deterministic drain seam for unit tests. */
    int pumpOneChunkForTest() {
        return pumpOneChunk(
                new float[CHUNK_FRAMES],
                new float[CHUNK_FRAMES],
                new byte[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS * 2]);
    }

    private void pumpLoop() {
        float[] tmpL = new float[CHUNK_FRAMES];
        float[] tmpR = new float[CHUNK_FRAMES];
        byte[] pcmBuf = new byte[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS * 2];
        while (true) {
            synchronized (ringLock) {
                while (!closed && (!isReadyToPump() || shouldWaitForRingLocked())) {
                    try {
                        ringLock.wait(20L);
                    } catch (InterruptedException e) {
                        if (closed) {
                            return;
                        }
                    }
                }
                if (closed) {
                    return;
                }
            }
            pumpOneChunk(tmpL, tmpR, pcmBuf);
        }
    }

    private boolean shouldWaitForRingLocked() {
        if (pendingFadeOutFlush) {
            return false;
        }
        if (awaitingPrefill) {
            if (bufferedFrames >= TARGET_RING_FRAMES) {
                return false;
            }
            // If line has free space during prefill wait, wake to pad with zeros
            return sink.availableBufferFrames() < CHUNK_FRAMES;
        }
        if (bufferedFrames > 0) {
            return false;
        }
        long now = nanoClock.getAsLong();
        if (emptySinceNanos >= 0L && (now - emptySinceNanos) >= EMPTY_RESYNC_NANOS) {
            return false;
        }
        return true;
    }

    private boolean isReadyToPump() {
        synchronized (stateLock) {
            return !closed && playing && sinkOpen && !requestedDevice.isEmpty() && !sameDeviceBlocked;
        }
    }

    private int pumpOneChunk(float[] tmpL, float[] tmpR, byte[] pcmBuf) {
        if (!isReadyToPump()) {
            return 0;
        }
        long now = nanoClock.getAsLong();
        maybeLogTelemetry(now);

        // 1. Handle pending 10 ms fade-out + flush + zero-prefill (from nudge / sync)
        boolean doFadeOutFlush = false;
        int capturedFadeLen = 0;
        float[] localFadeL = null;
        float[] localFadeR = null;
        synchronized (ringLock) {
            if (pendingFadeOutFlush) {
                pendingFadeOutFlush = false;
                doFadeOutFlush = true;
                capturedFadeLen = flushFadeLen;
                if (capturedFadeLen > 0) {
                    localFadeL = Arrays.copyOf(flushFadeL, capturedFadeLen);
                    localFadeR = Arrays.copyOf(flushFadeR, capturedFadeLen);
                }
            }
        }
        if (doFadeOutFlush) {
            renderAndWriteFadeOut(localFadeL, localFadeR, capturedFadeLen, pcmBuf);
            prefillLineWithZeros();
            return 0;
        }

        // 2. Pull frames from ring (enforcing 768-frame prefill, high-water resync, and >200 ms empty resync)
        int frames = 0;
        boolean prefillPadZeros = false;
        boolean prefillStillWaiting = false;
        boolean emptyResyncDecayOnly = false;
        boolean emptyResyncFadeChunk = false;
        boolean startFadeInFromSilence = false;
        boolean startOverflowXfade = false;
        String resyncWarnReason = null;
        int resyncFillBefore = 0;
        long resyncDroppedSnap = 0;
        long resyncUnderrunSnap = 0;
        long resyncCountSnap = 0;

        synchronized (ringLock) {
            if (awaitingPrefill) {
                if (bufferedFrames < TARGET_RING_FRAMES) {
                    prefillStillWaiting = true;
                    prefillPadZeros = sink.availableBufferFrames() >= CHUNK_FRAMES;
                } else {
                    awaitingPrefill = false;
                    emptySinceNanos = -1L;
                    startFadeInFromSilence = xfadeFromSilenceOnResume;
                    xfadeFromSilenceOnResume = false;
                    ringOverflowed = false;
                }
            } else if (bufferedFrames == 0) {
                if (emptySinceNanos < 0L) {
                    emptySinceNanos = now;
                    return 0;
                }
                if ((now - emptySinceNanos) >= EMPTY_RESYNC_NANOS) {
                    resyncFillBefore = 0;
                    underrunCount++;
                    resyncCount++;
                    awaitingPrefill = true;
                    xfadeFromSilenceOnResume = true;
                    emptySinceNanos = -1L;
                    emptyResyncDecayOnly = true;
                    resyncWarnReason = "empty-ring > " + (EMPTY_RESYNC_NANOS / 1_000_000L) + " ms";
                    resyncDroppedSnap = droppedFrames;
                    resyncUnderrunSnap = underrunCount;
                    resyncCountSnap = resyncCount;
                } else {
                    return 0;
                }
            }

            if (!prefillStillWaiting && !emptyResyncDecayOnly) {
                if (ringOverflowed) {
                    ringOverflowed = false;
                    startOverflowXfade = true;
                }

                // High-water resynchronisation: jump to leave TARGET_RING_FRAMES after consuming this chunk,
                // crossfading the old read position into the new read position over 10 ms (480 frames).
                if (bufferedFrames > RESYNC_HIGH_WATER_FRAMES) {
                    resyncFillBefore = bufferedFrames;
                    captureOutgoingXfadeTailLocked();
                    int targetBeforeConsume = TARGET_RING_FRAMES + CHUNK_FRAMES;
                    int drop = Math.max(0, bufferedFrames - targetBeforeConsume);
                    if (drop > 0) {
                        readPos = (readPos + drop) % RING_CAPACITY_FRAMES;
                        bufferedFrames -= drop;
                        droppedFrames += drop;
                    }
                    resyncCount++;
                    resyncWarnReason = "high-water (dropped " + drop + " frames)";
                    resyncDroppedSnap = droppedFrames;
                    resyncUnderrunSnap = underrunCount;
                    resyncCountSnap = resyncCount;
                    startFadeInFromSilence = false;
                    startOverflowXfade = false;
                }

                frames = Math.min(CHUNK_FRAMES, bufferedFrames);
                for (int f = 0; f < frames; f++) {
                    tmpL[f] = ringL[readPos];
                    tmpR[f] = ringR[readPos];
                    readPos = (readPos + 1) % RING_CAPACITY_FRAMES;
                }
                bufferedFrames -= frames;

                if (bufferedFrames == 0) {
                    if (emptySinceNanos < 0L) {
                        emptySinceNanos = now;
                    } else if ((now - emptySinceNanos) >= EMPTY_RESYNC_NANOS) {
                        resyncFillBefore = 0;
                        underrunCount++;
                        resyncCount++;
                        awaitingPrefill = true;
                        xfadeFromSilenceOnResume = true;
                        emptySinceNanos = -1L;
                        emptyResyncFadeChunk = true;
                        resyncWarnReason = "ring-starved > " + (EMPTY_RESYNC_NANOS / 1_000_000L) + " ms";
                        resyncDroppedSnap = droppedFrames;
                        resyncUnderrunSnap = underrunCount;
                        resyncCountSnap = resyncCount;
                    }
                } else {
                    emptySinceNanos = -1L;
                }
            }
        }

        if (prefillStillWaiting) {
            if (prefillPadZeros) {
                sink.writePcm16(ZERO_LINE_BYTES, 0, CHUNK_FRAMES * 4);
            }
            return 0;
        }

        if (resyncWarnReason != null) {
            LOG.warn("Monitor bus resync ({}): ringFill={} -> target={} frames, lineFree={} frames, "
                            + "droppedFrames={}, underruns={}, resyncs={}",
                    resyncWarnReason, resyncFillBefore, TARGET_RING_FRAMES, sink.availableBufferFrames(),
                    resyncDroppedSnap, resyncUnderrunSnap, resyncCountSnap);
        }

        if (emptyResyncDecayOnly) {
            renderAndWriteFadeOut(null, null, 0, pcmBuf);
            prefillLineWithZeros();
            return 0;
        }

        if (emptyResyncFadeChunk) {
            renderAndWriteFadeOut(tmpL, tmpR, frames, pcmBuf);
            prefillLineWithZeros();
            return frames;
        }

        if (startFadeInFromSilence) {
            Arrays.fill(xfadeOutL, 0.0f);
            Arrays.fill(xfadeOutR, 0.0f);
            xfadePos = 0;
            xfadeTotal = XFADE_FRAMES;
        } else if (startOverflowXfade) {
            for (int i = 0; i < XFADE_FRAMES; i++) {
                double u = (i + 0.5) / (double) XFADE_FRAMES;
                float decay = (float) Math.cos(u * (Math.PI * 0.5));
                xfadeOutL[i] = lastDryL * decay;
                xfadeOutR[i] = lastDryR * decay;
            }
            xfadePos = 0;
            xfadeTotal = XFADE_FRAMES;
        }

        float targetGain;
        synchronized (stateLock) {
            if (closed || !playing || !sinkOpen) {
                return 0;
            }
            targetGain = computeTargetGain(gainDb, muted);
        }

        float step = 1.0f / RAMP_FRAMES;
        for (int f = 0; f < frames; f++) {
            float dryL = tmpL[f];
            float dryR = tmpR[f];
            if (xfadePos < xfadeTotal) {
                double u = (xfadePos + 0.5) / (double) xfadeTotal;
                float fadeOut = (float) Math.cos(u * (Math.PI * 0.5));
                float fadeIn = (float) Math.sin(u * (Math.PI * 0.5));
                dryL = xfadeOutL[xfadePos] * fadeOut + dryL * fadeIn;
                dryR = xfadeOutR[xfadePos] * fadeOut + dryR * fadeIn;
                xfadePos++;
            }
            lastDryL = dryL;
            lastDryR = dryR;

            curGain = stepToward(curGain, targetGain, step);
            short sL = floatToPcm16(softClip(dryL * curGain));
            short sR = floatToPcm16(softClip(dryR * curGain));
            int outOff = f * 4;
            pcmBuf[outOff] = (byte) (sL & 0xFF);
            pcmBuf[outOff + 1] = (byte) ((sL >> 8) & 0xFF);
            pcmBuf[outOff + 2] = (byte) (sR & 0xFF);
            pcmBuf[outOff + 3] = (byte) ((sR >> 8) & 0xFF);
        }

        // Write strictly outside locks so primary bus and UI calls never contend with CoreAudio
        sink.writePcm16(pcmBuf, 0, frames * 4);
        return frames;
    }

    /** Captures a 10 ms (480-frame) outgoing crossfade tail starting at current {@code readPos}. */
    private void captureOutgoingXfadeTailLocked() {
        int available = Math.min(XFADE_FRAMES, bufferedFrames);
        for (int i = 0; i < XFADE_FRAMES; i++) {
            float dryL;
            float dryR;
            if (i < available) {
                int idx = (readPos + i) % RING_CAPACITY_FRAMES;
                dryL = ringL[idx];
                dryR = ringR[idx];
            } else {
                dryL = 0.0f;
                dryR = 0.0f;
            }
            if (xfadePos < xfadeTotal) {
                double u = (xfadePos + 0.5) / (double) xfadeTotal;
                float fadeOut = (float) Math.cos(u * (Math.PI * 0.5));
                float fadeIn = (float) Math.sin(u * (Math.PI * 0.5));
                dryL = xfadeOutL[xfadePos] * fadeOut + dryL * fadeIn;
                dryR = xfadeOutR[xfadePos] * fadeOut + dryR * fadeIn;
                xfadePos++;
            }
            xfadeOutL[i] = dryL;
            xfadeOutR[i] = dryR;
        }
        xfadePos = 0;
        xfadeTotal = XFADE_FRAMES;
    }

    /**
     * Renders a smooth 10 ms ({@value #XFADE_FRAMES}-frame) cosine fade-out to exact silence
     * from {@code tailL/tailR} (or decaying {@code lastDryL/lastDryR} if empty) and writes it
     * to the monitor sink.
     */
    private void renderAndWriteFadeOut(float[] tailL, float[] tailR, int tailLen, byte[] pcmBuf) {
        float targetGain;
        synchronized (stateLock) {
            if (closed || !playing || !sinkOpen) {
                return;
            }
            targetGain = computeTargetGain(gainDb, muted);
        }
        float step = 1.0f / RAMP_FRAMES;
        int outFrames = Math.max(XFADE_FRAMES, Math.min(CHUNK_FRAMES, tailLen));
        int fadeFrames = Math.min(XFADE_FRAMES, outFrames);
        float holdL = tailLen > 0 ? tailL[Math.min(tailLen - 1, fadeFrames - 1)] : lastDryL;
        float holdR = tailLen > 0 ? tailR[Math.min(tailLen - 1, fadeFrames - 1)] : lastDryR;

        for (int f = 0; f < outFrames; f++) {
            float dryL;
            float dryR;
            if (f < fadeFrames) {
                double u = (f + 0.5) / (double) fadeFrames;
                float env = (float) Math.cos(u * (Math.PI * 0.5));
                if (tailL != null && f < tailLen) {
                    dryL = tailL[f] * env;
                    dryR = tailR[f] * env;
                } else {
                    dryL = holdL * env;
                    dryR = holdR * env;
                }
            } else {
                dryL = 0.0f;
                dryR = 0.0f;
            }
            curGain = stepToward(curGain, targetGain, step);
            short sL = floatToPcm16(softClip(dryL * curGain));
            short sR = floatToPcm16(softClip(dryR * curGain));
            int outOff = f * 4;
            pcmBuf[outOff] = (byte) (sL & 0xFF);
            pcmBuf[outOff + 1] = (byte) ((sL >> 8) & 0xFF);
            pcmBuf[outOff + 2] = (byte) (sR & 0xFF);
            pcmBuf[outOff + 3] = (byte) ((sR >> 8) & 0xFF);
        }
        lastDryL = 0.0f;
        lastDryR = 0.0f;
        xfadePos = 0;
        xfadeTotal = 0;
        sink.writePcm16(pcmBuf, 0, outFrames * 4);
    }

    /** Writes silence until the monitor output line is full (non-blocking against free space). */
    private void prefillLineWithZeros() {
        int free = sink.availableBufferFrames();
        int framesToWrite;
        if (free == 0) {
            return;
        } else if (free > 0) {
            framesToWrite = Math.min(free, MONITOR_BUFFER_FRAMES);
        } else {
            framesToWrite = MONITOR_BUFFER_FRAMES;
        }
        if (framesToWrite > 0) {
            sink.writePcm16(ZERO_LINE_BYTES, 0, framesToWrite * 4);
        }
    }

    private void maybeLogTelemetry(long now) {
        int ringFill;
        long dropped;
        long underruns;
        long resyncs;
        boolean prefill;
        synchronized (ringLock) {
            if (lastTelemetryLogNanos == 0L) {
                lastTelemetryLogNanos = now;
                return;
            }
            if ((now - lastTelemetryLogNanos) < TELEMETRY_LOG_INTERVAL_NANOS) {
                return;
            }
            lastTelemetryLogNanos = now;
            ringFill = bufferedFrames;
            dropped = droppedFrames;
            underruns = underrunCount;
            resyncs = resyncCount;
            prefill = awaitingPrefill;
        }
        if (LOG.isDebugEnabled()) {
            LOG.debug("Monitor bus telemetry: ringFill={} frames, lineFree={} frames, "
                            + "droppedFrames={}, underruns={}, resyncs={}, awaitingPrefill={}",
                    ringFill, sink.availableBufferFrames(), dropped, underruns, resyncs, prefill);
        }
    }

    private void openAndStartSinkSafely() {
        String targetDev;
        boolean alreadyOpen;
        synchronized (stateLock) {
            if (closed || requestedDevice.isEmpty() || sameDeviceBlocked) {
                return;
            }
            targetDev = requestedDevice;
            alreadyOpen = sinkOpen;
        }
        if (alreadyOpen) {
            synchronized (ringLock) {
                awaitingPrefill = true;
                xfadeFromSilenceOnResume = true;
                emptySinceNanos = -1L;
            }
            prefillLineWithZeros();
            sink.start();
            return;
        }
        try {
            sink.open(targetDev, RealLoopAudioDecoder.SAMPLE_RATE,
                    RealLoopAudioDecoder.CHANNELS, MONITOR_BUFFER_FRAMES);
            synchronized (ringLock) {
                awaitingPrefill = true;
                xfadeFromSilenceOnResume = true;
                emptySinceNanos = -1L;
                lastTelemetryLogNanos = nanoClock.getAsLong();
            }
            prefillLineWithZeros();
            sink.start();
            synchronized (stateLock) {
                if (closed || !playing || sameDeviceBlocked || !targetDev.equals(requestedDevice)) {
                    sink.stop();
                    sink.close();
                    sinkOpen = false;
                } else {
                    sinkOpen = true;
                    statusNote = "";
                }
            }
        } catch (IOException e) {
            LOG.warn("Could not open Room Monitor output '{}': {}", targetDev, e.getMessage());
            synchronized (stateLock) {
                sinkOpen = false;
                statusNote = "Monitor error: " + e.getMessage();
            }
        }
    }

    private void closeSinkSafely() {
        synchronized (stateLock) {
            if (sinkOpen) {
                try {
                    sink.stop();
                    sink.flush();
                    sink.close();
                } catch (Exception ignored) {
                }
                sinkOpen = false;
            }
        }
    }

    private void recomputeSameDeviceGuardLocked() {
        if (requestedDevice.isEmpty()) {
            sameDeviceBlocked = false;
            if (statusNote.startsWith("Matches A2A")) {
                statusNote = "";
            }
            return;
        }
        boolean matches = requestedDevice.equalsIgnoreCase(primaryDevice);
        sameDeviceBlocked = matches;
        if (matches) {
            statusNote = "Matches A2A Send — muted to prevent doubling";
        } else if (statusNote.startsWith("Matches A2A")) {
            statusNote = "";
        }
    }

    private static String normalizePrimaryDevice(String dev) {
        if (dev == null || dev.isBlank()) {
            return PcmAudioSink.SYSTEM_DEFAULT_DEVICE;
        }
        return dev.strip();
    }

    public static String normalizeMonitorDevice(String dev) {
        if (dev == null || dev.isBlank()) {
            return "";
        }
        String s = dev.strip();
        if (OFF_DEVICE.equalsIgnoreCase(s)) {
            return "";
        }
        return s;
    }

    private static float computeTargetGain(double gainDb, boolean muted) {
        if (muted || gainDb <= -47.9) {
            return 0.0f;
        }
        return (float) Math.pow(10.0, gainDb / 20.0);
    }

    private static float stepToward(float cur, float target, float step) {
        if (Math.abs(target - cur) <= step) {
            return target;
        }
        return cur + (target > cur ? step : -step);
    }

    private static float softClip(float v) {
        if (v > 0.92f) {
            return 0.92f + 0.07f * (float) Math.tanh((v - 0.92f) / 0.07f);
        }
        if (v < -0.92f) {
            return -0.92f + 0.07f * (float) Math.tanh((v + 0.92f) / 0.07f);
        }
        return v;
    }

    private static short floatToPcm16(float v) {
        float clamped = Math.max(-1.0f, Math.min(1.0f, v));
        return (short) Math.round(clamped * 32767.0f);
    }

    @Override
    public void close() {
        synchronized (stateLock) {
            if (closed) {
                return;
            }
            closed = true;
            playing = false;
        }
        synchronized (ringLock) {
            ringLock.notifyAll();
        }
        if (monitorThread != null) {
            monitorThread.interrupt();
            try {
                monitorThread.join(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        closeSinkSafely();
    }
}
