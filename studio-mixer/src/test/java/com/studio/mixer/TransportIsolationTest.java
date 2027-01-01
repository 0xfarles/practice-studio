package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class TransportIsolationTest {

    @Test
    void muteStopOrRestartGuitarLeavesGuideGainAndSamplePositionUndisturbed() {
        int gtrFrames = 2400;
        int gdeFrames = 3000;
        float[] gtrL = new float[gtrFrames];
        float[] gtrR = new float[gtrFrames];
        for (int i = 0; i < gtrFrames; i++) {
            gtrL[i] = (i + 1) / 4000.0f;
            gtrR[i] = (i + 1) / 8000.0f;
        }
        float[] gdeL = new float[gdeFrames];
        float[] gdeR = new float[gdeFrames];
        for (int i = 0; i < gdeFrames; i++) {
            gdeL[i] = (i + 1) / 6000.0f;
            gdeR[i] = (i + 1) / 5000.0f;
        }

        StereoPcmBuffer guitarBuf = new StereoPcmBuffer(gtrL, gtrR, "IndexedGuitar");
        StereoPcmBuffer guideBuf = new StereoPcmBuffer(gdeL, gdeR, "IndexedGuide");

        MixEngine refEngine = new MixEngine();
        refEngine.setSource(guideBuf, StripId.GUIDE);
        refEngine.setStripTrimDb(-3.0, StripId.GUIDE, true);
        refEngine.play(StripId.GUIDE);
        MixEngine.OfflineRenderResult ref = refEngine.renderOffline(2000);

        MixEngine engine = new MixEngine();
        engine.setSource(guitarBuf, StripId.GUITAR);
        engine.setSource(guideBuf, StripId.GUIDE);
        engine.setStripTrimDb(-3.0, StripId.GUIDE, true);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        float[] outL = new float[2000];
        float[] outR = new float[2000];
        int cursor = 0;

        MixEngine.OfflineRenderResult r1 = engine.renderOffline(200);
        System.arraycopy(r1.left(), 0, outL, cursor, 200);
        System.arraycopy(r1.right(), 0, outR, cursor, 200);
        cursor += 200;
        assertEquals(200, engine.latestTelemetry().guide().playheadFrame());

        engine.setStripMuted(true, StripId.GUITAR);
        MixEngine.OfflineRenderResult r2 = engine.renderOffline(550);
        System.arraycopy(r2.left(), 0, outL, cursor, 550);
        System.arraycopy(r2.right(), 0, outR, cursor, 550);
        cursor += 550;
        assertEquals(750, engine.latestTelemetry().guide().playheadFrame());
        assertEquals((float) AudioConstants.dbToLinear(-3.0), engine.latestTelemetry().guide().currentEffectiveGain(), 1e-6f);

        engine.setStripMuted(false, StripId.GUITAR);
        MixEngine.OfflineRenderResult r3 = engine.renderOffline(350);
        System.arraycopy(r3.left(), 0, outL, cursor, 350);
        System.arraycopy(r3.right(), 0, outR, cursor, 350);
        cursor += 350;
        assertEquals(1100, engine.latestTelemetry().guide().playheadFrame());

        engine.restart(StripId.GUITAR);
        MixEngine.OfflineRenderResult r4 = engine.renderOffline(350);
        System.arraycopy(r4.left(), 0, outL, cursor, 350);
        System.arraycopy(r4.right(), 0, outR, cursor, 350);
        cursor += 350;
        assertEquals(350, engine.latestTelemetry().guitar().playheadFrame());
        assertEquals(1450, engine.latestTelemetry().guide().playheadFrame());

        engine.stop(StripId.GUITAR);
        MixEngine.OfflineRenderResult r5 = engine.renderOffline(550);
        System.arraycopy(r5.left(), 0, outL, cursor, 550);
        System.arraycopy(r5.right(), 0, outR, cursor, 550);

        assertFalse(engine.latestTelemetry().guitar().playing());
        assertEquals(0, engine.latestTelemetry().guitar().playheadFrame());
        assertEquals(2000, engine.latestTelemetry().guide().playheadFrame());

        for (int idx = 1450; idx < 2000; idx++) {
            assertEquals(ref.left()[idx], outL[idx], 1e-6f);
            assertEquals(ref.right()[idx], outR[idx], 1e-6f);
        }
    }

    @Test
    void muteStopOrRestartGuideLeavesGuitarGainAndSamplePositionUndisturbed() {
        int gtrFrames = 2500;
        float[] gtrL = new float[gtrFrames];
        float[] gtrR = new float[gtrFrames];
        for (int i = 0; i < gtrFrames; i++) {
            gtrL[i] = (i + 1) / 5000.0f;
            gtrR[i] = (i + 1) / 7000.0f;
        }
        float[] gdeConst = new float[1800];
        Arrays.fill(gdeConst, 0.25f);

        StereoPcmBuffer guitarBuf = new StereoPcmBuffer(gtrL, gtrR, "IndexedGuitar");
        StereoPcmBuffer guideBuf = new StereoPcmBuffer(gdeConst, gdeConst, "ConstGuide");

        MixEngine refEngine = new MixEngine();
        refEngine.setSource(guitarBuf, StripId.GUITAR);
        refEngine.setStripTrimDb(-1.5, StripId.GUITAR, true);
        refEngine.play(StripId.GUITAR);
        MixEngine.OfflineRenderResult ref = refEngine.renderOffline(1600);

        MixEngine engine = new MixEngine();
        engine.setSource(guitarBuf, StripId.GUITAR);
        engine.setSource(guideBuf, StripId.GUIDE);
        engine.setStripTrimDb(-1.5, StripId.GUITAR, true);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        engine.renderOffline(300);
        engine.setStripMuted(true, StripId.GUIDE);
        engine.renderOffline(500);
        engine.restart(StripId.GUIDE);
        engine.renderOffline(200);
        engine.stop(StripId.GUIDE);
        MixEngine.OfflineRenderResult tail = engine.renderOffline(600);

        assertEquals(1600, engine.latestTelemetry().guitar().playheadFrame());
        assertEquals((float) AudioConstants.dbToLinear(-1.5), engine.latestTelemetry().guitar().currentEffectiveGain(), 1e-6f);

        for (int i = 0; i < 600; i++) {
            assertEquals(ref.left()[1000 + i], tail.left()[i], 1e-6f);
            assertEquals(ref.right()[1000 + i], tail.right()[i], 1e-6f);
        }
    }

    @Test
    void bothMutedAndMasterMutedYieldExactDigitalSilenceAfterRamps() {
        float[] gtrL = new float[4000];
        float[] gtrR = new float[4000];
        float[] gdeL = new float[4000];
        float[] gdeR = new float[4000];
        Arrays.fill(gtrL, 0.6f);
        Arrays.fill(gtrR, -0.4f);
        Arrays.fill(gdeL, -0.3f);
        Arrays.fill(gdeR, 0.5f);

        MixEngine engine = new MixEngine(48_000, 0.010); // 480 frames ramp
        engine.setSource(new StereoPcmBuffer(gtrL, gtrR, "Guitar"), StripId.GUITAR);
        engine.setSource(new StereoPcmBuffer(gdeL, gdeR, "Guide"), StripId.GUIDE);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        MixEngine.OfflineRenderResult initial = engine.renderOffline(100);
        assertEquals(0.3f, initial.left()[0], 1e-6f);

        engine.setStripMuted(true, StripId.GUITAR);
        engine.setStripMuted(true, StripId.GUIDE);

        MixEngine.OfflineRenderResult muted = engine.renderOffline(1000);
        assertTrue(Math.abs(muted.left()[0]) > 0.29f);
        assertTrue(Math.abs(muted.left()[240]) < 0.16f);

        for (int idx = 480; idx < 1000; idx++) {
            assertEquals(0.0f, muted.left()[idx]);
            assertEquals(0.0f, muted.right()[idx]);
        }

        engine.setStripMuted(false, StripId.GUITAR);
        engine.setStripMuted(false, StripId.GUIDE);
        MixEngine.OfflineRenderResult recovered = engine.renderOffline(600);
        assertEquals(0.3f, recovered.left()[599], 1e-6f);

        engine.setMasterMuted(true);
        MixEngine.OfflineRenderResult masterMuted = engine.renderOffline(700);
        for (int idx = 480; idx < 700; idx++) {
            assertEquals(0.0f, masterMuted.left()[idx]);
            assertEquals(0.0f, masterMuted.right()[idx]);
        }
    }
}
