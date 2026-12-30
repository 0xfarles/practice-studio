package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class MonitorBusPumperTest {

    @Test
    void scalesGainIndependentlyRampsGhostMuteAndEnforcesSameDeviceGuard() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink monSink = new FakePcmAudioSink(
                clock::get, false, List.of("System Default", "BlackHole 2ch", "MacBook Pro Speakers"));

        // 1. Distinct monitor device at -12 dB (~0.251x linear)
        try (MonitorBusPumper pumper = new MonitorBusPumper(
                monSink, "BlackHole 2ch", "MacBook Pro Speakers", -12.0, false, false)) {

            assertTrue(pumper.isEnabled());
            assertFalse(pumper.isSameDeviceBlocked());
            pumper.startPlayback();
            assertTrue(pumper.isActive());

            float[] chunk = new float[512 * 2];
            Arrays.fill(chunk, 0.80f);
            pumper.offerStereo(chunk, 512);
            int pumped = pumper.pumpOneChunkForTest();
            assertEquals(512, pumped);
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

            // 4. Stalled/unpumped monitor NEVER blocks offerStereo even past ring capacity!
            for (int i = 0; i < 40; i++) {
                pumper.offerStereo(chunk, 512); // 20,480 frames > 8192 ring capacity — must drop oldest & return immediately
            }
            int drained = pumper.pumpOneChunkForTest();
            assertEquals(512, drained);
        }
    }
}
