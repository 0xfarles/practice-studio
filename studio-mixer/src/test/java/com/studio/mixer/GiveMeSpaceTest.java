package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class GiveMeSpaceTest {

    @Test
    void fullPressAndFullReleaseHitExactTargetsAndKeepSavedFaderIntact() {
        float[] steady = new float[96_000];
        Arrays.fill(steady, 0.5f);
        StereoPcmBuffer guideBuf = new StereoPcmBuffer(steady, steady, "SteadyGuide");

        double savedGuideTrimDb = -3.0;
        MixEngine engine = new MixEngine();
        engine.setSource(guideBuf, StripId.GUIDE);
        engine.setStripTrimDb(savedGuideTrimDb, StripId.GUIDE, true);
        engine.play(StripId.GUIDE);

        engine.setGiveMeSpaceHeld(true);

        // 250 ms = 12,000 frames -> -6.0 dB
        engine.renderOffline(12_000);
        assertEquals(-6.0, engine.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.01);

        // 500 ms = 24,000 frames -> exact -12.0 dB
        engine.renderOffline(12_000);
        MixerTelemetrySnapshot heldSnap = engine.latestTelemetry();
        assertEquals(-12.0, heldSnap.giveMeSpaceCurrentOffsetDb(), 1e-6);
        assertEquals(savedGuideTrimDb, heldSnap.guide().trimDb(), 1e-9);
        assertFalse(heldSnap.guide().muted());
        assertEquals(
                (float) AudioConstants.dbToLinear(savedGuideTrimDb - 12.0),
                heldSnap.guide().currentEffectiveGain(),
                1e-5f);

        // Release -> 1.0 s (48,000 frames) back to 0.0 dB offset
        engine.setGiveMeSpaceHeld(false);
        engine.renderOffline(24_000);
        assertEquals(-6.0, engine.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.01);

        MixEngine.OfflineRenderResult endRelease = engine.renderOffline(24_000);
        MixerTelemetrySnapshot releasedSnap = engine.latestTelemetry();
        assertEquals(0.0, releasedSnap.giveMeSpaceCurrentOffsetDb(), 1e-9);
        assertEquals(savedGuideTrimDb, releasedSnap.guide().trimDb(), 1e-9);
        assertEquals(
                0.5f * (float) AudioConstants.dbToLinear(savedGuideTrimDb),
                endRelease.left()[endRelease.left().length - 1],
                1e-6f);
    }

    @Test
    void pressReleaseEarlyPressAgainAndLoseFocusRampsContinuouslyWithGuitarUnchanged() {
        int totalFrames = 60_000;
        float[] guitarL = new float[totalFrames];
        float[] zero = new float[totalFrames];
        float[] guideR = new float[totalFrames];
        for (int i = 0; i < totalFrames; i++) {
            guitarL[i] = (float) (0.45 * Math.sin(2.0 * Math.PI * 220.0 * i / 48_000.0));
            guideR[i] = 0.5f;
        }

        StereoPcmBuffer guitarBuf = new StereoPcmBuffer(guitarL, zero, "LeftGuitar");
        StereoPcmBuffer guideBuf = new StereoPcmBuffer(zero, guideR, "RightConstGuide");

        double savedGuideDb = -4.0;
        float expectedBaseRight = 0.5f * (float) AudioConstants.dbToLinear(savedGuideDb);

        MixEngine engineA = new MixEngine();
        engineA.setSource(guitarBuf, StripId.GUITAR);
        engineA.setSource(guideBuf, StripId.GUIDE);
        engineA.setStripTrimDb(-1.0, StripId.GUITAR, true);
        engineA.setStripTrimDb(savedGuideDb, StripId.GUIDE, true);
        engineA.play(StripId.GUITAR);
        engineA.play(StripId.GUIDE);

        MixEngine engineB = new MixEngine();
        engineB.setSource(guitarBuf, StripId.GUITAR);
        engineB.setSource(guideBuf, StripId.GUIDE);
        engineB.setStripTrimDb(-1.0, StripId.GUITAR, true);
        engineB.setStripTrimDb(savedGuideDb, StripId.GUIDE, true);
        engineB.play(StripId.GUITAR);
        engineB.play(StripId.GUIDE);

        float[] allLeftA = new float[totalFrames];
        float[] allRightA = new float[totalFrames];
        int cursor = 0;

        // 0. 1,200 frames steady before gesture
        MixEngine.OfflineRenderResult p0 = engineA.renderOffline(1_200);
        System.arraycopy(p0.left(), 0, allLeftA, cursor, 1_200);
        System.arraycopy(p0.right(), 0, allRightA, cursor, 1_200);
        cursor += 1_200;
        assertEquals(expectedBaseRight, p0.right()[1_199], 1e-6f);

        // 1. Press Give Me Space for 200 ms (9,600 frames -> -4.8 dB)
        engineA.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult p1 = engineA.renderOffline(9_600);
        System.arraycopy(p1.left(), 0, allLeftA, cursor, 9_600);
        System.arraycopy(p1.right(), 0, allRightA, cursor, 9_600);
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
        cursor += 12_000;
        assertEquals(-1.8, engineA.latestTelemetry().giveMeSpaceCurrentOffsetDb(), 0.02);
        for (int i = 1; i < p2.right().length; i++) {
            assertTrue(p2.right()[i] >= p2.right()[i - 1] - 1e-7f);
        }

        // 3. Press again for 150 ms (7,200 frames -> ducks -3.6 dB to -5.4 dB)
        engineA.setGiveMeSpaceHeld(true);
        MixEngine.OfflineRenderResult p3 = engineA.renderOffline(7_200);
        System.arraycopy(p3.left(), 0, allLeftA, cursor, 7_200);
        System.arraycopy(p3.right(), 0, allRightA, cursor, 7_200);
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
        for (int i = 1; i < p4.right().length; i++) {
            assertTrue(p4.right()[i] >= p4.right()[i - 1] - 1e-7f);
        }

        MixerTelemetrySnapshot finalSnap = engineA.latestTelemetry();
        assertFalse(finalSnap.giveMeSpaceHeld());
        assertEquals(0.0, finalSnap.giveMeSpaceCurrentOffsetDb(), 1e-9);
        assertEquals(savedGuideDb, finalSnap.guide().trimDb(), 1e-9);
        assertEquals(expectedBaseRight, allRightA[totalFrames - 1], 1e-6f);

        // Zero discontinuities across all reversal boundaries
        float maxDelta = 0.0f;
        for (int i = 1; i < totalFrames; i++) {
            maxDelta = Math.max(maxDelta, Math.abs(allRightA[i] - allRightA[i - 1]));
        }
        assertTrue(maxDelta < 0.0002f, "Discontinuity detected in Guide envelope: " + maxDelta);

        // Guitar output is bit-for-bit identical to untouched control run
        MixEngine.OfflineRenderResult control = engineB.renderOffline(totalFrames);
        assertArrayEquals(control.left(), allLeftA, 0.0f);
    }

    @Test
    void mutedGuideStaysMutedThroughoutGiveMeSpaceAndFocusLoss() {
        float[] loudL = new float[48_000];
        float[] loudR = new float[48_000];
        Arrays.fill(loudL, 0.85f);
        Arrays.fill(loudR, -0.85f);

        MixEngine engine = new MixEngine();
        engine.setSource(new StereoPcmBuffer(loudL, loudR, "LoudGuide"), StripId.GUIDE);
        engine.setStripTrimDb(0.0, StripId.GUIDE, true);
        engine.setStripMuted(true, StripId.GUIDE, true);
        engine.play(StripId.GUIDE);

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
        assertTrue(engine.latestTelemetry().guide().muted());
        assertEquals(0.0f, engine.latestTelemetry().guide().currentEffectiveGain());
    }
}
