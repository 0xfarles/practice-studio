package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class GiveMeSpaceTest {

    @Test
    void defaultDrumsOnlyTargetDucksDrumsOnModelSendWhilePadGuitarAndRoomMonitorStaySteady() {
        int frames = 96_000;
        float[] gtrSig = new float[frames];
        float[] padSig = new float[frames];
        float[] drmSig = new float[frames];
        Arrays.fill(gtrSig, 0.20f);
        Arrays.fill(padSig, 0.30f);
        Arrays.fill(drmSig, 0.40f);

        MixEngine engine = new MixEngine();
        assertEquals(GiveMeSpaceTarget.DRUMS_ONLY, engine.latestTelemetry().giveMeSpaceTarget());

        engine.setSource(new StereoPcmBuffer(gtrSig, gtrSig, "Guitar"), BusId.GUITAR);
        engine.setSource(new StereoPcmBuffer(padSig, padSig, "Pad"), BusId.PAD);
        engine.setSource(new StereoPcmBuffer(drmSig, drmSig, "Drums"), BusId.DRUMS);
        engine.setBusTrimDb(-3.0, BusId.DRUMS, true);
        engine.setMonitorMasterTrimDb(0.0, true);
        engine.play(BusId.GUITAR);
        engine.play(BusId.PAD);
        engine.play(BusId.DRUMS);

        float drmSavedLin = (float) AudioConstants.dbToLinear(-3.0);
        // Monitor has Guitar muted by default; Pad (0.30 * 1.0) + Drums (0.40 * 1.0) = 0.70 steady throughout!
        float expectedSteadyMonitor = 0.30f + 0.40f;

        engine.setGiveMeSpaceHeld(true);

        // Halfway down (250 ms = 12,000 frames) -> -6.0 dB on Drums Model Send ONLY
        MixEngine.OfflineRenderResult mid = engine.renderOffline(12_000);
        assertEquals(-6.0, mid.snapshot().giveMeSpaceCurrentOffsetDb(), 0.01);
        assertEquals(expectedSteadyMonitor, mid.monitorLeft()[mid.monitorLeft().length - 1], 1e-6f);

        // Full hold (500 ms = 24,000 frames total) -> exact -12.0 dB on Drums Model Send; Pad & Guitar untouched
        MixEngine.OfflineRenderResult held = engine.renderOffline(12_000);
        MixerTelemetrySnapshot heldSnap = held.snapshot();
        assertEquals(-12.0, heldSnap.giveMeSpaceCurrentOffsetDb(), 1e-6);
        assertEquals(-3.0, heldSnap.bus(BusId.DRUMS).trimDb(), 1e-9);
        assertEquals(1.0f, heldSnap.bus(BusId.PAD).currentEffectiveGain(), 1e-6f);
        assertEquals(1.0f, heldSnap.bus(BusId.GUITAR).currentEffectiveGain(), 1e-6f);
        assertEquals((float) AudioConstants.dbToLinear(-15.0), heldSnap.bus(BusId.DRUMS).currentEffectiveGain(), 1e-5f);

        float expectedHeldModel = 0.20f + 0.30f + 0.40f * (float) AudioConstants.dbToLinear(-15.0);
        assertEquals(expectedHeldModel, held.left()[held.left().length - 1], 1e-5f);
        assertEquals(expectedSteadyMonitor, held.monitorLeft()[held.monitorLeft().length - 1], 1e-6f);

        // Release -> 1.0 s (48,000 frames) smooth recovery
        engine.setGiveMeSpaceHeld(false);
        engine.renderOffline(24_000);
        assertEquals(-6.0, engine.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.01);

        MixEngine.OfflineRenderResult recovered = engine.renderOffline(24_000);
        assertEquals(0.0, recovered.snapshot().giveMeSpaceCurrentOffsetDb(), 1e-9);
        float expectedFullModel = 0.20f + 0.30f + 0.40f * drmSavedLin;
        assertEquals(expectedFullModel, recovered.left()[recovered.left().length - 1], 1e-5f);
        assertEquals(expectedSteadyMonitor, recovered.monitorLeft()[recovered.monitorLeft().length - 1], 1e-6f);
    }

    @Test
    void pressReleaseEarlyPressAgainAndLoseFocusRampsContinuouslyWithGuitarAndMonitorUnchanged() {
        int totalFrames = 60_000;
        float[] guitarL = new float[totalFrames];
        float[] zero = new float[totalFrames];
        float[] drumsR = new float[totalFrames];
        for (int i = 0; i < totalFrames; i++) {
            guitarL[i] = (float) (0.45 * Math.sin(2.0 * Math.PI * 220.0 * i / 48_000.0));
            drumsR[i] = 0.5f;
        }

        StereoPcmBuffer guitarBuf = new StereoPcmBuffer(guitarL, zero, "LeftGuitar");
        StereoPcmBuffer drumsBuf = new StereoPcmBuffer(zero, drumsR, "RightConstDrums");

        double savedDrumsDb = -4.0;
        float expectedBaseRight = 0.5f * (float) AudioConstants.dbToLinear(savedDrumsDb);

        MixEngine engineA = new MixEngine();
        engineA.setSource(guitarBuf, BusId.GUITAR);
        engineA.setSource(drumsBuf, BusId.DRUMS);
        engineA.setBusTrimDb(-1.0, BusId.GUITAR, true);
        engineA.setBusTrimDb(savedDrumsDb, BusId.DRUMS, true);
        engineA.setMonitorMasterTrimDb(0.0, true);
        engineA.play(BusId.GUITAR);
        engineA.play(BusId.DRUMS);

        MixEngine engineB = new MixEngine();
        engineB.setSource(guitarBuf, BusId.GUITAR);
        engineB.setSource(drumsBuf, BusId.DRUMS);
        engineB.setBusTrimDb(-1.0, BusId.GUITAR, true);
        engineB.setBusTrimDb(savedDrumsDb, BusId.DRUMS, true);
        engineB.setMonitorMasterTrimDb(0.0, true);
        engineB.play(BusId.GUITAR);
        engineB.play(BusId.DRUMS);

        float[] allLeftA = new float[totalFrames];
        float[] allRightA = new float[totalFrames];
        float[] allMonRightA = new float[totalFrames];
        int cursor = 0;

        MixEngine.OfflineRenderResult p0 = engineA.renderOffline(1_200);
        System.arraycopy(p0.left(), 0, allLeftA, cursor, 1_200);
        System.arraycopy(p0.right(), 0, allRightA, cursor, 1_200);
        System.arraycopy(p0.monitorRight(), 0, allMonRightA, cursor, 1_200);
        cursor += 1_200;
        assertEquals(expectedBaseRight, p0.right()[1_199], 1e-6f);

        // 1. Press for 200 ms (9,600 frames -> -4.8 dB)
        engineA.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult p1 = engineA.renderOffline(9_600);
        System.arraycopy(p1.left(), 0, allLeftA, cursor, 9_600);
        System.arraycopy(p1.right(), 0, allRightA, cursor, 9_600);
        System.arraycopy(p1.monitorRight(), 0, allMonRightA, cursor, 9_600);
        cursor += 9_600;
        assertEquals(-4.8, engineA.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.02);
        for (int i = 1; i < p1.right().length; i++) {
            assertTrue(p1.right()[i] <= p1.right()[i - 1] + 1e-7f);
        }

        // 2. Release early for 250 ms (12,000 frames -> recovers +3.0 dB to -1.8 dB)
        engineA.setGiveMeSpaceHeld(false);
        MixEngine.OfflineRenderResult p2 = engineA.renderOffline(12_000);
        System.arraycopy(p2.left(), 0, allLeftA, cursor, 12_000);
        System.arraycopy(p2.right(), 0, allRightA, cursor, 12_000);
        System.arraycopy(p2.monitorRight(), 0, allMonRightA, cursor, 12_000);
        cursor += 12_000;
        assertEquals(-1.8, engineA.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.02);
        for (int i = 1; i < p2.right().length; i++) {
            assertTrue(p2.right()[i] >= p2.right()[i - 1] - 1e-7f);
        }

        // 3. Press again for 150 ms (7,200 frames -> -5.4 dB)
        engineA.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult p3 = engineA.renderOffline(7_200);
        System.arraycopy(p3.left(), 0, allLeftA, cursor, 7_200);
        System.arraycopy(p3.right(), 0, allRightA, cursor, 7_200);
        System.arraycopy(p3.monitorRight(), 0, allMonRightA, cursor, 7_200);
        cursor += 7_200;
        assertEquals(-5.4, engineA.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.02);
        for (int i = 1; i < p3.right().length; i++) {
            assertTrue(p3.right()[i] <= p3.right()[i - 1] + 1e-7f);
        }

        // 4. Lose focus while held -> clears hold and glides smoothly back to saved level
        engineA.handleFocusLost();
        int rem = totalFrames - cursor;
        MixEngine.OfflineRenderResult p4 = engineA.renderOffline(rem);
        System.arraycopy(p4.left(), 0, allLeftA, cursor, rem);
        System.arraycopy(p4.right(), 0, allRightA, cursor, rem);
        System.arraycopy(p4.monitorRight(), 0, allMonRightA, cursor, rem);
        for (int i = 1; i < p4.right().length; i++) {
            assertTrue(p4.right()[i] >= p4.right()[i - 1] - 1e-7f);
        }

        MixerTelemetrySnapshot finalSnap = engineA.latestTelemetry();
        assertFalse(finalSnap.giveMeSpaceHeld());
        assertEquals(0.0, finalSnap.giveMeSpaceCurrentOffsetDb(), 1e-9);
        assertEquals(savedDrumsDb, finalSnap.bus(BusId.DRUMS).trimDb(), 1e-9);
        assertEquals(expectedBaseRight, allRightA[totalFrames - 1], 1e-6f);

        float maxDelta = 0.0f;
        for (int i = 1; i < totalFrames; i++) {
            maxDelta = Math.max(maxDelta, Math.abs(allRightA[i] - allRightA[i - 1]));
        }
        assertTrue(maxDelta < 0.0002f, "Discontinuity detected: " + maxDelta);

        MixEngine.OfflineRenderResult control = engineB.renderOffline(totalFrames);
        assertArrayEquals(control.left(), allLeftA, 0.0f, "Guitar Model Send must stay bit-identical");
        assertArrayEquals(control.monitorRight(), allMonRightA, 0.0f, "Drums Room Monitor must stay bit-identical");
    }

    @Test
    void mutedTargetedBusStaysMutedThroughoutGiveMeSpaceAndFocusLoss() {
        float[] loudL = new float[48_000];
        float[] loudR = new float[48_000];
        Arrays.fill(loudL, 0.85f);
        Arrays.fill(loudR, -0.85f);

        MixEngine engine = new MixEngine();
        engine.setGiveMeSpaceTarget(GiveMeSpaceTarget.ALL_BACKING);
        engine.setSource(new StereoPcmBuffer(loudL, loudR, "LoudPad"), BusId.PAD);
        engine.setSource(new StereoPcmBuffer(loudL, loudR, "LoudDrums"), BusId.DRUMS);
        engine.setBusMuted(true, BusId.PAD, true);
        engine.setBusMuted(true, BusId.DRUMS, true);
        engine.play(BusId.PAD);
        engine.play(BusId.DRUMS);

        engine.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult r1 = engine.renderOffline(12_000);
        engine.setGiveMeSpaceHeld(false);
        MixEngine.OfflineRenderResult r2 = engine.renderOffline(8_000);
        engine.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult r3 = engine.renderOffline(6_000);
        engine.handleFocusLost();
        MixEngine.OfflineRenderResult r4 = engine.renderOffline(24_000);

        for (MixEngine.OfflineRenderResult block : new MixEngine.OfflineRenderResult[]{r1, r2, r3, r4}) {
            for (float v : block.left()) {
                assertEquals(0.0f, v);
            }
            for (float v : block.right()) {
                assertEquals(0.0f, v);
            }
        }
        assertTrue(engine.latestTelemetry().bus(BusId.PAD).muted());
        assertTrue(engine.latestTelemetry().bus(BusId.DRUMS).muted());
        assertEquals(0.0f, engine.latestTelemetry().bus(BusId.DRUMS).currentEffectiveGain());
    }
}
