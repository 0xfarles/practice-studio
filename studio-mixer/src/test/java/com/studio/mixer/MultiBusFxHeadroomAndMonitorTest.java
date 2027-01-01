package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.studio.mixer.ffm.AudioOutputBackend;
import com.studio.mixer.ffm.AudioOutputDevice;
import com.studio.mixer.ffm.MonitorOutputSessionController;

class MultiBusFxHeadroomAndMonitorTest {

    @Test
    void separateModelFxAndMonitorFxKeepExperimentalModelConditioningInaudibleInMonitor() {
        int frames = 1024;
        float[] padSamples = new float[frames];
        Arrays.fill(padSamples, 0.60f);

        MixEngine engine = new MixEngine();
        engine.setSource(new StereoPcmBuffer(padSamples, padSamples, "Pad"), BusId.PAD);
        engine.setMonitorMasterTrimDb(0.0, true);
        engine.updateMusicalClock(4.5, 118.0, true);

        AtomicReference<Double> observedBeat = new AtomicReference<>(0.0);
        AtomicReference<Double> observedBpm = new AtomicReference<>(0.0);

        // Experimental conditioning on PAD Model FX ONLY: scales by 0.25 and inverts right channel
        engine.setModelBusProcessor(BusId.PAD, (frameIdx, sr, lr, beat, bpm, active) -> {
            if (frameIdx == 0 && active) {
                observedBeat.set(beat);
                observedBpm.set(bpm);
            }
            lr[0] *= 0.25f;
            lr[1] *= -0.25f;
        });

        engine.play(BusId.PAD);
        MixEngine.OfflineRenderResult res = engine.renderOffline(frames);

        assertEquals(4.5, observedBeat.get(), 1e-9);
        assertEquals(118.0, observedBpm.get(), 1e-9);

        // Model Send sees conditioned signal (+0.15 L, -0.15 R); Room Monitor sees 100% dry (+0.60 L, +0.60 R)!
        for (int i = 0; i < frames; i++) {
            assertEquals(0.15f, res.left()[i], 1e-6f);
            assertEquals(-0.15f, res.right()[i], 1e-6f);
            assertEquals(0.60f, res.monitorLeft()[i], 1e-6f);
            assertEquals(0.60f, res.monitorRight()[i], 1e-6f);
        }

        // Now install independent Monitor FX (0.5x attenuation) without affecting Model Send
        engine.setMonitorBusProcessor(BusId.PAD, (frameIdx, sr, lr, beat, bpm, active) -> {
            lr[0] *= 0.5f;
            lr[1] *= 0.5f;
        });
        MixEngine.OfflineRenderResult res2 = engine.renderOffline(frames);
        for (int i = 0; i < frames; i++) {
            assertEquals(0.15f, res2.left()[i], 1e-6f);
            assertEquals(-0.15f, res2.right()[i], 1e-6f);
            assertEquals(0.30f, res2.monitorLeft()[i], 1e-6f);
            assertEquals(0.30f, res2.monitorRight()[i], 1e-6f);
        }
    }

    @Test
    void internalFloatingPointHeadroomAboveZeroDbfsSurvivesUncroppedWhenMasterTrimPullsBack() {
        // Hot unclipped float32 stems (> 1.0f): Pad = +1.40f, Drums = +1.00f -> internal sum = +2.40f (+7.6 dBFS!)
        // Master Trim = -9.542425 dB (exact 1/3 linear gain) -> final output = 0.80f with ZERO internal clipping!
        int frames = 512;
        float[] hotPad = new float[frames];
        float[] hotDrums = new float[frames];
        Arrays.fill(hotPad, 1.40f);
        Arrays.fill(hotDrums, 1.00f);

        MixEngine engine = new MixEngine();
        engine.setSource(new StereoPcmBuffer(hotPad, hotPad, "HotFloatPad"), BusId.PAD);
        engine.setSource(new StereoPcmBuffer(hotDrums, hotDrums, "HotFloatDrums"), BusId.DRUMS);
        double oneThirdDb = AudioConstants.linearToDb(1.0 / 3.0);
        engine.setMasterTrimDb(oneThirdDb, true);
        engine.play(BusId.PAD);
        engine.play(BusId.DRUMS);

        MixEngine.OfflineRenderResult res = engine.renderOffline(frames);
        assertFalse(res.snapshot().isOverloadLatched(), "Final pre-clamp master sum (0.80f) must not latch overload");
        for (int i = 0; i < frames; i++) {
            assertEquals(0.80f, res.left()[i], 1e-5f);
            assertEquals(0.80f, res.right()[i], 1e-5f);
        }
    }

    @Test
    void extensibleSixBusIndividualPercussionTopologySupportsPerPieceDuckingAndModelSolo() {
        List<BusDescriptor> sixBusTopology = List.of(
                BusId.GUITAR.descriptor(),
                BusId.PAD.descriptor(),
                BusDescriptor.percussionChannel("hat", "Hi-Hat", "Groove Lab Hat"),
                BusDescriptor.percussionChannel("snare", "Snare", "Groove Lab Snare"),
                BusDescriptor.percussionChannel("kick", "Kick", "Groove Lab Kick"),
                BusId.REAL_LOOPS.descriptor()
        );
        MixEngine engine = new MixEngine(sixBusTopology, 48_000, 0.010);
        assertEquals(6, engine.busCount());
        assertEquals(2, engine.findBusIndex("hat"));
        assertEquals(3, engine.findBusIndex("snare"));
        assertEquals(4, engine.findBusIndex("kick"));

        float[] pad = new float[30_000];
        float[] hat = new float[30_000];
        float[] snare = new float[30_000];
        float[] kick = new float[30_000];
        Arrays.fill(pad, 0.20f);
        Arrays.fill(hat, 0.10f);
        Arrays.fill(snare, 0.15f);
        Arrays.fill(kick, 0.25f);

        engine.setSource(new StereoPcmBuffer(pad, pad, "Pad"), 1, true);
        engine.setSource(new StereoPcmBuffer(hat, hat, "Hat"), 2, true);
        engine.setSource(new StereoPcmBuffer(snare, snare, "Snare"), 3, true);
        engine.setSource(new StereoPcmBuffer(kick, kick, "Kick"), 4, true);
        engine.setMonitorMasterTrimDb(0.0, true);
        for (int b = 1; b <= 4; b++) {
            engine.play(b);
        }

        // Custom Give Me Space mask: duck ONLY Hat (2) + Snare (3), keeping Kick (4) and Pad (1) at full level!
        engine.setGiveMeSpaceCustomBusMask((1L << 2) | (1L << 3));
        engine.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult held = engine.renderOffline(24_000); // full 500 ms -> -12 dB

        float duckFactor = (float) AudioConstants.dbToLinear(-12.0);
        float expectedModel = 0.20f + (0.10f + 0.15f) * duckFactor + 0.25f;
        float expectedMonitor = 0.20f + 0.10f + 0.15f + 0.25f;
        assertEquals(expectedModel, held.left()[held.left().length - 1], 1e-5f);
        assertEquals(expectedMonitor, held.monitorLeft()[held.monitorLeft().length - 1], 1e-5f);

        // Solo Kick (bus 4) on Model Send -> smooth ramp isolates Kick on Model Send while Monitor keeps full band!
        engine.setGiveMeSpaceHeld(false);
        engine.setBusSoloed(true, 4, false);
        MixEngine.OfflineRenderResult soloed = engine.renderOffline(1000); // > 480-frame solo ramp
        assertEquals(0.25f, soloed.left()[soloed.left().length - 1], 1e-6f);
        assertEquals(expectedMonitor, soloed.monitorLeft()[soloed.monitorLeft().length - 1], 1e-5f);
    }

    @Test
    void roomMonitorEnforcesSingleOwnerHandoffAndBlocksBlackHoleAndModelDeviceCollisions() {
        AudioOutputDevice blackHole = new AudioOutputDevice(
                "BlackHole2ch_UID", "BlackHole2ch_UID", "BlackHole 2ch", 0, 2, 48_000.0, true);
        AudioOutputDevice usbInterface = new AudioOutputDevice(
                "USB_DAC_UID", "USB_DAC_UID", "Studio USB Audio", 1, 2, 48_000.0, true);
        AudioOutputDevice headphones = new AudioOutputDevice(
                "Headphones_UID", "Headphones_UID", "External Headphones", 2, 2, 48_000.0, true);

        AtomicReference<Consumer<String>> disconnectRef = new AtomicReference<>();
        AudioOutputBackend mockBackend = new AudioOutputBackend() {
            boolean running = false;
            String active = null;

            @Override
            public List<AudioOutputDevice> availableOutputDevices() {
                return List.of(blackHole, usbInterface, headphones);
            }

            @Override
            public void startOutput(String deviceId, MixEngine engine, Consumer<String> onDisconnect) {
                running = true;
                active = deviceId;
                disconnectRef.set(onDisconnect);
            }

            @Override
            public void startPullOutput(String deviceId, InterleavedAudioPuller puller, Consumer<String> onDisconnect) throws IOException {
                if ("FAIL_UID".equals(deviceId)) {
                    throw new IOException("Simulated hardware open failure");
                }
                running = true;
                active = deviceId;
                disconnectRef.set(onDisconnect);
            }

            @Override
            public void stopOutput() {
                running = false;
                active = null;
            }

            @Override
            public boolean isRunningHardwareOutput() {
                return running;
            }

            @Override
            public String activeDeviceId() {
                return active;
            }
        };

        AtomicBoolean mixerOwnsMonitor = new AtomicBoolean(false);
        AtomicReference<String> modelDeviceId = new AtomicReference<>("USB_DAC_UID");
        AtomicReference<String> modelDeviceName = new AtomicReference<>("Studio USB Audio");

        try (MonitorOutputSessionController mon = new MonitorOutputSessionController(
                new MixEngine(),
                mockBackend,
                () -> true,
                modelDeviceId::get,
                modelDeviceName::get,
                mixerOwnsMonitor::set
        )) {
            // 1. Starts disarmed -> Studio's existing monitor remains sole owner (mixerOwnsMonitor == false)
            assertFalse(mon.isArmed());
            assertFalse(mixerOwnsMonitor.get());

            // 2. Refuses BlackHole 2ch (feedback into Hello A2A) -> Studio monitor remains owner
            mon.selectDevice("BlackHole2ch_UID");
            assertFalse(mon.armMonitor());
            assertTrue(mon.isErrorStatus());
            assertFalse(mixerOwnsMonitor.get());

            // 3. Refuses same device as Model Send ("USB_DAC_UID") -> Studio monitor remains owner
            mon.selectDevice("USB_DAC_UID");
            assertFalse(mon.armMonitor());
            assertTrue(mon.isErrorStatus());
            assertFalse(mixerOwnsMonitor.get());

            // 4. Arms cleanly on separate External Headphones -> takes ownership (mixerOwnsMonitor == true)
            mon.selectDevice("Headphones_UID");
            assertTrue(mon.armMonitor());
            assertTrue(mon.isArmed());
            assertTrue(mixerOwnsMonitor.get());

            // 5. Unexpected disconnect immediately releases ownership back to Studio monitor
            disconnectRef.get().accept("Headphones unplugged");
            assertFalse(mon.isArmed());
            assertTrue(mon.isErrorStatus());
            assertFalse(mixerOwnsMonitor.get());
        }
    }
}
