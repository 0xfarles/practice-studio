package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.Objects;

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
 *   <li>Bounded drift protection across independent macOS CoreAudio device clocks</li>
 *   <li>Same-device guard preventing unintentional audio doubling when set to the A2A Send sink</li>
 * </ul>
 *
 * <p>Crucially, {@link #offerStereo(float[], int)} NEVER blocks the primary {@code A2A Send} pump.
 */
public final class MonitorBusPumper implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorBusPumper.class);

    public static final String OFF_DEVICE = "Off";
    public static final int RING_CAPACITY_FRAMES = 8192; // ~170 ms at 48 kHz
    public static final int CHUNK_FRAMES = 512;
    private static final int RAMP_FRAMES = 480; // 10 ms at 48 kHz
    private static final int DRIFT_HIGH_WATER_FRAMES = 4096; // ~85 ms
    private static final int DRIFT_TARGET_FRAMES = 1024; // ~21 ms

    private final PcmAudioSink sink;
    private final boolean autoStartThread;

    private final Object stateLock = new Object();
    private final Object ringLock = new Object();

    private final float[] ringL = new float[RING_CAPACITY_FRAMES];
    private final float[] ringR = new float[RING_CAPACITY_FRAMES];
    private int readPos;
    private int writePos;
    private int bufferedFrames;

    private String primaryDevice;
    private String requestedDevice;
    private double gainDb;
    private boolean muted;
    private boolean playing;
    private boolean sinkOpen;
    private boolean sameDeviceBlocked;
    private String statusNote = "";
    private boolean closed;

    // Pump-thread gain smoothing state
    private float curGain;

    private final Thread monitorThread;

    public MonitorBusPumper(
            PcmAudioSink sink,
            String initialPrimaryDevice,
            String initialMonitorDevice,
            double initialGainDb,
            boolean initialMuted
    ) {
        this(sink, initialPrimaryDevice, initialMonitorDevice, initialGainDb, initialMuted, true);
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
        this.sink = Objects.requireNonNull(sink, "sink");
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

    public void flushRing() {
        synchronized (ringLock) {
            readPos = 0;
            writePos = 0;
            bufferedFrames = 0;
        }
    }

    /**
     * Non-blocking push of dry mixed interleaved stereo float frames from the primary pump.
     * Drops oldest buffered monitor frames rather than ever stalling {@code A2A Send}.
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
                readPos = 0;
                writePos = 0;
                bufferedFrames = 0;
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
                while (!closed && (!isReadyToPump() || bufferedFrames == 0)) {
                    try {
                        ringLock.wait(40L);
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

    private boolean isReadyToPump() {
        synchronized (stateLock) {
            return !closed && playing && sinkOpen && !requestedDevice.isEmpty() && !sameDeviceBlocked;
        }
    }

    private int pumpOneChunk(float[] tmpL, float[] tmpR, byte[] pcmBuf) {
        if (!isReadyToPump()) {
            return 0;
        }
        int frames;
        synchronized (ringLock) {
            if (bufferedFrames <= 0) {
                return 0;
            }
            // Clock-drift protection between independent CoreAudio devices
            if (bufferedFrames > DRIFT_HIGH_WATER_FRAMES) {
                int drop = bufferedFrames - DRIFT_TARGET_FRAMES;
                readPos = (readPos + drop) % RING_CAPACITY_FRAMES;
                bufferedFrames -= drop;
            }
            frames = Math.min(CHUNK_FRAMES, bufferedFrames);
            for (int f = 0; f < frames; f++) {
                tmpL[f] = ringL[readPos];
                tmpR[f] = ringR[readPos];
                readPos = (readPos + 1) % RING_CAPACITY_FRAMES;
            }
            bufferedFrames -= frames;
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
            curGain = stepToward(curGain, targetGain, step);
            short sL = floatToPcm16(softClip(tmpL[f] * curGain));
            short sR = floatToPcm16(softClip(tmpR[f] * curGain));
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

    private void openAndStartSinkSafely() {
        String targetDev;
        synchronized (stateLock) {
            if (closed || requestedDevice.isEmpty() || sameDeviceBlocked) {
                return;
            }
            targetDev = requestedDevice;
            if (sinkOpen) {
                sink.start();
                return;
            }
        }
        try {
            sink.open(targetDev, RealLoopAudioDecoder.SAMPLE_RATE,
                    RealLoopAudioDecoder.CHANNELS, WavSectionLooperEngine.BUFFER_FRAMES);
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
