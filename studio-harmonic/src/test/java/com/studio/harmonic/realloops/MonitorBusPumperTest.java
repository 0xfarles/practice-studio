package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class MonitorBusPumperTest {

    /**
     * Discrete-time simulated audio sink modeling a hardware FIFO of fixed capacity draining at
     * {@code sampleRateHz}, recording hardware underruns and maximum sample-to-sample step across
     * every rendered output frame.
     */
    static final class RateSimulatedPcmSink implements PcmAudioSink {
        private final double sampleRateHz;
        private int capacityFrames = 2048;
        private long totalWrittenFrames;
        private long totalConsumedFrames;
        private long hardwareUnderruns;
        private boolean open;
        private boolean running;
        private int openedBufferFrames = -1;

        private final float[] fifoL = new float[16384];
        private int fifoHead;
        private int fifoTail;
        private int fifoCount;
        private double fractionalRemainder;
        private float lastEmittedL;
        private boolean hasEmitted;
        private double maxSampleStep;
        private int largeStepCount;
        private final double largeStepThreshold;

        RateSimulatedPcmSink(double sampleRateHz, double largeStepThreshold) {
            this.sampleRateHz = sampleRateHz;
            this.largeStepThreshold = largeStepThreshold;
        }

        @Override
        public void open(String deviceName, int sampleRate, int channels, int bufferFrames) {
            this.capacityFrames = bufferFrames;
            this.openedBufferFrames = bufferFrames;
            this.fifoHead = 0;
            this.fifoTail = 0;
            this.fifoCount = 0;
            this.open = true;
        }

        @Override public void start() { this.running = true; }
        @Override public void stop() { this.running = false; }

        @Override
        public void flush() {
            this.fifoHead = 0;
            this.fifoTail = 0;
            this.fifoCount = 0;
        }

        @Override
        public int writePcm16(byte[] pcmBytes, int offset, int length) {
            if (!open || length <= 0) {
                return 0;
            }
            int frames = length / 4;
            for (int f = 0; f < frames; f++) {
                int i = offset + f * 4;
                short sL = (short) ((pcmBytes[i + 1] << 8) | (pcmBytes[i] & 0xFF));
                float vL = sL / 32768.0f;
                if (fifoCount < fifoL.length) {
                    fifoL[fifoTail] = vL;
                    fifoTail = (fifoTail + 1) % fifoL.length;
                    fifoCount++;
                }
            }
            totalWrittenFrames += frames;
            return frames * 4;
        }

        void advanceSeconds(double dtSeconds) {
            if (!open || !running || dtSeconds <= 0.0) {
                return;
            }
            double want = dtSeconds * sampleRateHz;
            int wholeConsume = (int) Math.floor(want + fractionalRemainder);
            fractionalRemainder = (want + fractionalRemainder) - wholeConsume;
            for (int i = 0; i < wholeConsume; i++) {
                float sample;
                if (fifoCount > 0) {
                    sample = fifoL[fifoHead];
                    fifoHead = (fifoHead + 1) % fifoL.length;
                    fifoCount--;
                } else {
                    sample = 0.0f;
                    hardwareUnderruns++;
                }
                if (hasEmitted) {
                    double step = Math.abs(sample - lastEmittedL);
                    if (step > maxSampleStep) {
                        maxSampleStep = step;
                    }
                    if (step > largeStepThreshold) {
                        largeStepCount++;
                    }
                }
                lastEmittedL = sample;
                hasEmitted = true;
            }
            totalConsumedFrames += wholeConsume;
        }

        @Override
        public int availableBufferFrames() {
            return open ? Math.max(0, capacityFrames - fifoCount) : -1;
        }

        int freeFrames() {
            return Math.max(0, capacityFrames - fifoCount);
        }

        int queuedFrames() {
            return fifoCount;
        }

        int openedBufferFrames() {
            return openedBufferFrames;
        }

        long hardwareUnderruns() {
            return hardwareUnderruns;
        }

        double maxSampleStep() {
            return maxSampleStep;
        }

        int largeStepCount() {
            return largeStepCount;
        }

        @Override public long audibleFramePosition() { return totalConsumedFrames; }
        @Override public String activeDeviceName() { return "SimMonitor"; }
        @Override public List<String> listOutputDevices() { return List.of("System Default", "SimMonitor"); }
        @Override public void close() { running = false; open = false; }
    }

    @Test
    void tenMinutePlus100PpmDriftCrossfadesCountsAndReturnsToTarget() {
        // Primary faster than monitor by +100 ppm (primary 48,000 Hz, monitor 47,995.2 Hz)
        double primaryRate = 48_000.0;
        double monitorRate = 48_000.0 * (1.0 - 100e-6);
        AtomicLong simClock = new AtomicLong(1_000_000_000L);
        RateSimulatedPcmSink monSink = new RateSimulatedPcmSink(monitorRate, 0.04);

        try (MonitorBusPumper pumper = new MonitorBusPumper(
                monSink, "BlackHole 2ch", "SimMonitor", -12.0, false, false, simClock::get)) {
            pumper.startPlayback();
            assertEquals(MonitorBusPumper.MONITOR_BUFFER_FRAMES, monSink.openedBufferFrames(),
                    "Monitor line must open at 1,024 frames");
            assertEquals(MonitorBusPumper.MONITOR_BUFFER_FRAMES, monSink.queuedFrames(),
                    "Monitor line must be prefilled with 1,024 zero frames on open");

            double dtChunk = 512.0 / primaryRate;
            long dtNanos = Math.round(dtChunk * 1_000_000_000.0);
            int totalChunks = (int) Math.ceil(600.0 / dtChunk); // 10 simulated minutes
            float[] sine = new float[512 * 2];
            long sampleIdx = 0;
            long totalOffered = 0;
            long totalConsumed = 0;
            long lastResyncCount = 0;

            for (int c = 0; c < totalChunks; c++) {
                for (int f = 0; f < 512; f++) {
                    float v = (float) (0.80 * Math.sin(2.0 * Math.PI * 440.0 * sampleIdx / 48_000.0));
                    sine[f * 2] = v;
                    sine[f * 2 + 1] = v;
                    sampleIdx++;
                }
                pumper.offerStereo(sine, 512);
                totalOffered += 512;

                simClock.addAndGet(dtNanos);
                monSink.advanceSeconds(dtChunk);
                while (monSink.freeFrames() >= MonitorBusPumper.CHUNK_FRAMES) {
                    int n = pumper.pumpOneChunkForTest();
                    totalConsumed += n;
                    if (pumper.resyncCount() > lastResyncCount) {
                        lastResyncCount = pumper.resyncCount();
                        assertEquals(MonitorBusPumper.TARGET_RING_FRAMES, pumper.bufferedFrames(),
                                "High-water resync must return ring fill to 768-frame target");
                    }
                    if (n == 0) {
                        break;
                    }
                }
            }

            assertTrue(pumper.resyncCount() >= 1,
                    "10 min at +100 ppm (+2,880 frames) must trigger at least one high-water resync");
            assertTrue(pumper.droppedFrames() > 0, "Dropped frames during high-water resync must be counted");
            assertEquals(totalOffered, totalConsumed + pumper.droppedFrames() + pumper.bufferedFrames(),
                    "Every frame must be accounted for with zero uncounted drops");
            assertEquals(0, monSink.largeStepCount(),
                    "All +100 ppm resyncs must be crossfaded (maxStep=" + monSink.maxSampleStep() + ")");
            assertEquals(0L, monSink.hardwareUnderruns(), "No hardware underruns expected on +100 ppm drift");
        }
    }

    @Test
    void tenMinuteMinus100PpmDriftCrossfadesCountsAndReturnsToTarget() {
        // Monitor faster than primary by +100 ppm (primary 48,000 Hz, monitor 48,004.8 Hz)
        double primaryRate = 48_000.0;
        double monitorRate = 48_000.0 * (1.0 + 100e-6);
        AtomicLong simClock = new AtomicLong(1_000_000_000L);
        RateSimulatedPcmSink monSink = new RateSimulatedPcmSink(monitorRate, 0.04);

        try (MonitorBusPumper pumper = new MonitorBusPumper(
                monSink, "BlackHole 2ch", "SimMonitor", -12.0, false, false, simClock::get)) {
            pumper.startPlayback();
            assertEquals(MonitorBusPumper.MONITOR_BUFFER_FRAMES, monSink.openedBufferFrames(),
                    "Monitor line must open at 1,024 frames");
            assertEquals(MonitorBusPumper.MONITOR_BUFFER_FRAMES, monSink.queuedFrames(),
                    "Monitor line must be prefilled with 1,024 zero frames on open");

            double dtChunk = 512.0 / primaryRate;
            long dtNanos = Math.round(dtChunk * 1_000_000_000.0);
            int totalChunks = (int) Math.ceil(600.0 / dtChunk); // 10 simulated minutes
            float[] sine = new float[512 * 2];
            long sampleIdx = 0;
            long totalOffered = 0;
            long totalConsumed = 0;
            boolean expectingWarmupAfterResync = false;
            long lastResyncCount = 0;
            int warmupsVerified = 0;

            for (int c = 0; c < totalChunks; c++) {
                for (int f = 0; f < 512; f++) {
                    float v = (float) (0.80 * Math.sin(2.0 * Math.PI * 440.0 * sampleIdx / 48_000.0));
                    sine[f * 2] = v;
                    sine[f * 2 + 1] = v;
                    sampleIdx++;
                }
                pumper.offerStereo(sine, 512);
                totalOffered += 512;

                simClock.addAndGet(dtNanos);
                monSink.advanceSeconds(dtChunk);
                while (monSink.freeFrames() >= MonitorBusPumper.CHUNK_FRAMES) {
                    boolean wasPrefill = pumper.isAwaitingPrefill();
                    int fillBeforePump = pumper.bufferedFrames();
                    int n = pumper.pumpOneChunkForTest();
                    totalConsumed += n;
                    if (pumper.resyncCount() > lastResyncCount) {
                        lastResyncCount = pumper.resyncCount();
                        assertTrue(pumper.isAwaitingPrefill(),
                                "Empty-ring resync must re-arm 768-frame prefill wait");
                        expectingWarmupAfterResync = true;
                    } else if (expectingWarmupAfterResync && wasPrefill && !pumper.isAwaitingPrefill()) {
                        assertTrue(fillBeforePump >= MonitorBusPumper.TARGET_RING_FRAMES,
                                "After empty-ring resync, consumption must not resume until ring reaches >= 768 frames");
                        expectingWarmupAfterResync = false;
                        warmupsVerified++;
                    }
                    if (n == 0) {
                        break;
                    }
                }
            }

            assertTrue(pumper.resyncCount() >= 2,
                    "10 min at -100 ppm must trigger empty-ring resynchronisations (got " + pumper.resyncCount() + ")");
            assertEquals(pumper.resyncCount(), pumper.underrunCount(),
                    "Each empty-ring resync must increment underrunCount");
            assertTrue(warmupsVerified >= pumper.resyncCount() - 1,
                    "Ring must rebuild to >= 768 frames after each empty-ring resync");
            assertEquals(totalOffered, totalConsumed + pumper.droppedFrames() + pumper.bufferedFrames(),
                    "Every offered frame must be accounted for with zero uncounted drops");
            assertEquals(0, monSink.largeStepCount(),
                    "All -100 ppm discontinuities must be crossfaded (maxStep=" + monSink.maxSampleStep() + ")");
            assertEquals(0L, monSink.hardwareUnderruns(),
                    "Zero hardware underruns expected thanks to prefill + empty-ring resync");
        }
    }

    @Test
    void fadeOutFlushAndPrefillAvoidsStepClickAndRewarmsTo768Frames() {
        AtomicLong simClock = new AtomicLong(1_000_000_000L);
        RateSimulatedPcmSink monSink = new RateSimulatedPcmSink(48_000.0, 0.04);

        try (MonitorBusPumper pumper = new MonitorBusPumper(
                monSink, "BlackHole 2ch", "SimMonitor", -12.0, false, false, simClock::get)) {
            pumper.startPlayback();
            float[] sine = new float[512 * 2];
            long sampleIdx = 0;

            // Warm up and play 10 normal chunks
            for (int c = 0; c < 10; c++) {
                for (int f = 0; f < 512; f++) {
                    float v = (float) (0.80 * Math.sin(2.0 * Math.PI * 440.0 * sampleIdx / 48_000.0));
                    sine[f * 2] = v;
                    sine[f * 2 + 1] = v;
                    sampleIdx++;
                }
                pumper.offerStereo(sine, 512);
                monSink.advanceSeconds(512.0 / 48_000.0);
                pumper.pumpOneChunkForTest();
            }
            assertFalse(pumper.isAwaitingPrefill());

            // Nudge / sync flush: 10 ms fade-out, flush, prefill
            pumper.fadeOutFlushAndPrefill();
            assertEquals(0, pumper.bufferedFrames());
            assertTrue(pumper.isAwaitingPrefill());

            // Pump executes the 10 ms fade-out + zero prefill
            monSink.advanceSeconds(512.0 / 48_000.0);
            assertEquals(0, pumper.pumpOneChunkForTest());

            // Offer 1 chunk (512 < 768): must NOT consume yet
            pumper.offerStereo(sine, 512);
            monSink.advanceSeconds(512.0 / 48_000.0);
            assertEquals(0, pumper.pumpOneChunkForTest());
            assertEquals(512, pumper.bufferedFrames());
            assertTrue(pumper.isAwaitingPrefill());

            // Offer 2nd chunk (1024 >= 768): resumes smoothly with 10 ms fade-in
            pumper.offerStereo(sine, 512);
            monSink.advanceSeconds(512.0 / 48_000.0);
            assertEquals(512, pumper.pumpOneChunkForTest());
            assertFalse(pumper.isAwaitingPrefill());

            // Drain remaining buffered samples to inspect continuity across the fade-out and fade-in
            monSink.advanceSeconds(1024.0 / 48_000.0);
            assertEquals(0, monSink.largeStepCount(),
                    "Fade-out flush and fade-in resume must have zero click steps (maxStep="
                            + monSink.maxSampleStep() + ")");
        }
    }

    @Test
    void scalesGainIndependentlyRampsGhostMuteAndEnforcesSameDeviceGuard() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink monSink = new FakePcmAudioSink(
                clock::get, false, List.of("System Default", "BlackHole 2ch", "MacBook Pro Speakers"));

        // 1. Distinct monitor device at -12 dB (~0.251x linear), with 768-frame prefill threshold
        try (MonitorBusPumper pumper = new MonitorBusPumper(
                monSink, "BlackHole 2ch", "MacBook Pro Speakers", -12.0, false, false, clock::get)) {

            assertTrue(pumper.isEnabled());
            assertFalse(pumper.isSameDeviceBlocked());
            pumper.startPlayback();
            assertTrue(pumper.isActive());
            assertTrue(pumper.isAwaitingPrefill());

            float[] chunk = new float[512 * 2];
            Arrays.fill(chunk, 0.80f);

            // First 512 frames (< 768 target): must wait for prefill threshold without consuming ring
            pumper.offerStereo(chunk, 512);
            assertEquals(0, pumper.pumpOneChunkForTest());
            assertEquals(512, pumper.bufferedFrames());

            // Second 512 frames (1024 >= 768): warm-up completes and consumes 512 frames
            pumper.offerStereo(chunk, 512);
            int pumped = pumper.pumpOneChunkForTest();
            assertEquals(512, pumped);
            assertFalse(pumper.isAwaitingPrefill());
            double expectedLinear = 0.80 * Math.pow(10.0, -12.0 / 20.0);
            assertEquals(expectedLinear, monSink.lastChunkPeak(), 0.02,
                    "Monitor output should reflect -12 dB gain (~0.20 peak)");

            // 2. Ghost Mute ramps cleanly down to 0.0 over 10 ms (480 samples)
            pumper.setMuted(true);
            pumper.offerStereo(chunk, 512);
            pumper.pumpOneChunkForTest(); // completes 10 ms ramp
            pumper.offerStereo(chunk, 512);
            pumper.pumpOneChunkForTest(); // steady silent chunk
            assertEquals(0.0, monSink.lastChunkPeak(), 1e-4, "Ghost Mute must silence monitor bus");

            // Unmuting ramps cleanly back up
            pumper.setMuted(false);
            pumper.offerStereo(chunk, 512);
            pumper.pumpOneChunkForTest();
            pumper.offerStereo(chunk, 512);
            pumper.pumpOneChunkForTest();
            assertEquals(expectedLinear, monSink.lastChunkPeak(), 0.02);

            // 3. Same-device guard blocks doubling when Monitor matches A2A Send!
            pumper.setDevice("BlackHole 2ch");
            assertTrue(pumper.isSameDeviceBlocked());
            assertFalse(pumper.isActive());
            assertTrue(pumper.statusNote().contains("prevent doubling"));

            long framesBefore = monSink.writtenFrames();
            pumper.offerStereo(chunk, 512);
            assertEquals(0, pumper.pumpOneChunkForTest());
            assertEquals(framesBefore, monSink.writtenFrames(), "Blocked same-device sink must not write audio");

            // Switching primary A2A Send away or Monitor to Speakers unblocks cleanly
            pumper.setDevice("MacBook Pro Speakers");
            assertFalse(pumper.isSameDeviceBlocked());
            assertTrue(pumper.isActive());

            // 4. Stalled/unpumped monitor NEVER blocks offerStereo even past ring capacity, and counts drops!
            long droppedBefore = pumper.droppedFrames();
            for (int i = 0; i < 40; i++) {
                pumper.offerStereo(chunk, 512); // 20,480 frames > 8192 ring capacity
            }
            assertTrue(pumper.droppedFrames() > droppedBefore, "Overflow drops must be counted");
            int drained = pumper.pumpOneChunkForTest();
            assertEquals(512, drained);
        }
    }
}
