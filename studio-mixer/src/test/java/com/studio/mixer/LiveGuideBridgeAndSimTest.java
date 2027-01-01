package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class LiveGuideBridgeAndSimTest {

    @Test
    void liveInMemoryStudioGuideFeedsMixerAndGuitarContinuesWhenGuideStops() {
        float[] gtr = new float[1024];
        Arrays.fill(gtr, 0.25f);
        StereoPcmBuffer guitarBuf = new StereoPcmBuffer(gtr, gtr, "GuitarLoop");

        LivePcmStreamRing guideRing = new LivePcmStreamRing(4096);
        MixEngine engine = new MixEngine();
        engine.setSource(guitarBuf, StripId.GUITAR);
        engine.setLiveStreamSource(guideRing, StripId.GUIDE);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        // Push 256 frames of live guide (L=0.30, R=0.10)
        float[] liveChunk = new float[256 * 2];
        for (int f = 0; f < 256; f++) {
            liveChunk[f * 2] = 0.30f;
            liveChunk[f * 2 + 1] = 0.10f;
        }
        assertEquals(256, guideRing.writeInterleaved(liveChunk, 0, 256));

        // Render 512 frames: first 256 frames sum Guitar + Live Guide (L=0.55, R=0.35);
        // next 256 frames have live guide stopped/empty -> Guitar continues uninterrupted (L=0.25, R=0.25)!
        MixEngine.OfflineRenderResult res = engine.renderOffline(512);
        for (int f = 0; f < 256; f++) {
            assertEquals(0.55f, res.left()[f], 1e-6f);
            assertEquals(0.35f, res.right()[f], 1e-6f);
        }
        for (int f = 256; f < 512; f++) {
            assertEquals(0.25f, res.left()[f], 1e-6f);
            assertEquals(0.25f, res.right()[f], 1e-6f);
        }
        assertTrue(engine.latestTelemetry().guitar().playing());
        assertEquals(512, engine.latestTelemetry().guitar().playheadFrame());
    }

    @Test
    void simulatedSourcesMatchExpectedChannelIsolationAndLevels() {
        for (SimulatedAudioSources.Kind kind : SimulatedAudioSources.Kind.values()) {
            StereoPcmBuffer buf = SimulatedAudioSources.makeBuffer(kind);
            assertEquals(48_000, buf.sampleRate());
            assertTrue(buf.frameCount() >= 48_000);

            float maxL = 0.0f;
            float maxR = 0.0f;
            for (int i = 0; i < buf.frameCount(); i++) {
                float l = buf.leftSample(i);
                float r = buf.rightSample(i);
                assertTrue(Float.isFinite(l));
                assertTrue(Float.isFinite(r));
                maxL = Math.max(maxL, Math.abs(l));
                maxR = Math.max(maxR, Math.abs(r));
            }

            switch (kind) {
                case LEFT_ONLY_330HZ_MINUS_12DB -> {
                    assertTrue(maxL > 0.20f && maxL < 0.30f);
                    assertEquals(0.0f, maxR);
                }
                case RIGHT_ONLY_550HZ_MINUS_12DB -> {
                    assertEquals(0.0f, maxL);
                    assertTrue(maxR > 0.20f && maxR < 0.30f);
                }
                case STEREO_SINE_MINUS_18DB -> {
                    float exp = (float) AudioConstants.dbToLinear(-18.0);
                    assertEquals(exp, maxL, 1e-4f);
                    assertEquals(exp, maxR, 1e-4f);
                }
                case GUITAR_ARPEGGIO, GUIDE_HARMONIC_PAD -> {
                    assertTrue(maxL > 0.15f && maxL <= 0.55f);
                    assertTrue(maxR > 0.15f && maxR <= 0.55f);
                }
            }
        }
    }

    @Test
    void oneShotStripStopsAtEndWhileLoopingStripWrapsSeamlessly() {
        float[] oneShot = new float[300];
        Arrays.fill(oneShot, 0.25f);
        float[] loop = new float[200];
        for (int i = 0; i < 200; i++) {
            loop[i] = (i + 1) / 1000.0f;
        }

        MixEngine engine = new MixEngine();
        engine.setSource(new StereoPcmBuffer(oneShot, oneShot, "ShortOneShot"), StripId.GUITAR);
        engine.setLooping(false, StripId.GUITAR);
        engine.setSource(new StereoPcmBuffer(loop, loop, "ShortLoop"), StripId.GUIDE);
        engine.setLooping(true, StripId.GUIDE);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        MixEngine.OfflineRenderResult res = engine.renderOffline(500);
        assertFalse(engine.latestTelemetry().guitar().playing());
        assertTrue(engine.latestTelemetry().guide().playing());
        assertEquals(100, engine.latestTelemetry().guide().playheadFrame());

        assertEquals(0.35f, res.left()[299], 1e-6f);
        assertEquals(0.101f, res.left()[300], 1e-6f);
        assertEquals(0.100f, res.left()[499], 1e-6f);
    }
}
