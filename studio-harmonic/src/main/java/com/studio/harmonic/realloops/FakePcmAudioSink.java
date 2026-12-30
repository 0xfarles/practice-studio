package com.studio.harmonic.realloops;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Deterministic, zero-hardware {@link PcmAudioSink} for offline simulator mode
 * ({@code --fake-all}), offscreen {@code --screenshot} renders, and unit tests.
 */
public final class FakePcmAudioSink implements PcmAudioSink {

    private final LongSupplier nanoClock;
    private final boolean realTimePacing;
    private final List<String> simulatedDevices;
    private final AtomicLong writtenFrames = new AtomicLong();
    private final AtomicLong audibleFrames = new AtomicLong();

    private volatile String activeDevice = SYSTEM_DEFAULT_DEVICE;
    private volatile boolean open;
    private volatile boolean running;
    private volatile int frameSize = 4;
    private volatile int bufferFrames = WavSectionLooperEngine.BUFFER_FRAMES;
    private volatile int sampleRate = RealLoopAudioDecoder.SAMPLE_RATE;
    private volatile long lastWriteNanos;
    private volatile double lastChunkPeak;

    /** Real-time paced simulator sink for {@code --fake-all} and {@code --screenshot}. */
    public FakePcmAudioSink() {
        this(System::nanoTime, true, List.of(
                SYSTEM_DEFAULT_DEVICE,
                "BlackHole 2ch",
                "MacBook Pro Speakers"
        ));
    }

    /** Deterministic non-sleeping sink for unit tests (driven explicitly via chunk writes). */
    public FakePcmAudioSink(LongSupplier nanoClock, boolean realTimePacing, List<String> devices) {
        this.nanoClock = nanoClock == null ? System::nanoTime : nanoClock;
        this.realTimePacing = realTimePacing;
        this.simulatedDevices = (devices == null || devices.isEmpty())
                ? List.of(SYSTEM_DEFAULT_DEVICE)
                : List.copyOf(devices);
    }

    @Override
    public void open(String deviceName, int sampleRate, int channels, int bufferFrames) {
        this.sampleRate = sampleRate > 0 ? sampleRate : RealLoopAudioDecoder.SAMPLE_RATE;
        this.frameSize = Math.max(2, channels * 2);
        this.bufferFrames = Math.max(256, bufferFrames);
        this.activeDevice = (deviceName == null || deviceName.isBlank()) ? SYSTEM_DEFAULT_DEVICE : deviceName.strip();
        this.writtenFrames.set(0L);
        this.audibleFrames.set(0L);
        this.lastWriteNanos = nanoClock.getAsLong();
        this.open = true;
    }

    @Override
    public void start() {
        this.running = true;
        this.lastWriteNanos = nanoClock.getAsLong();
    }

    @Override
    public void stop() {
        this.running = false;
    }

    @Override
    public void flush() {
        audibleFrames.set(writtenFrames.get());
    }

    @Override
    public int writePcm16(byte[] pcmBytes, int offset, int length) {
        if (!open || length <= 0) {
            return 0;
        }
        int frames = length / frameSize;
        double peak = 0.0;
        for (int i = offset; i + 1 < offset + length; i += 2) {
            int s = (pcmBytes[i + 1] << 8) | (pcmBytes[i] & 0xFF);
            peak = Math.max(peak, Math.abs(s) / 32768.0);
        }
        this.lastChunkPeak = peak;

        if (realTimePacing && running) {
            long chunkNanos = Math.round((frames * 1_000_000_000.0) / sampleRate);
            long now = nanoClock.getAsLong();
            long target = lastWriteNanos + chunkNanos;
            long sleepMs = (target - now) / 1_000_000L;
            if (sleepMs > 0) {
                try {
                    Thread.sleep(Math.min(sleepMs, 25L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            lastWriteNanos = nanoClock.getAsLong();
        }

        long total = writtenFrames.addAndGet(frames);
        audibleFrames.set(total);
        return frames * frameSize;
    }

    @Override
    public long audibleFramePosition() {
        return audibleFrames.get();
    }

    @Override
    public int availableBufferFrames() {
        return open ? bufferFrames : -1;
    }

    public long writtenFrames() {
        return writtenFrames.get();
    }

    public double lastChunkPeak() {
        return lastChunkPeak;
    }

    @Override
    public String activeDeviceName() {
        return activeDevice;
    }

    @Override
    public List<String> listOutputDevices() {
        return simulatedDevices;
    }

    @Override
    public void close() {
        running = false;
        open = false;
    }
}
