package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class DeterministicMixTest {

    @Test
    void leftOnlyGuitarAndRightOnlyGuideMatchAcrossCallbackSizes() {
        int totalFrames = 2048;
        float[] gtrLeft = new float[totalFrames];
        float[] gtrRight = new float[totalFrames];
        float[] gdeLeft = new float[totalFrames];
        float[] gdeRight = new float[totalFrames];

        for (int i = 0; i < totalFrames; i++) {
            double phase = 2.0 * Math.PI * i / 128.0;
            gtrLeft[i] = (float) (0.35 * Math.sin(phase) + 0.10);
            gdeRight[i] = (float) (0.45 * Math.cos(phase * 1.5) - 0.05);
        }

        StereoPcmBuffer guitarBuf = new StereoPcmBuffer(gtrLeft, gtrRight, "LeftOnlyGuitar");
        StereoPcmBuffer guideBuf = new StereoPcmBuffer(gdeLeft, gdeRight, "RightOnlyGuide");

        double guitarTrimDb = -6.0;
        double guideTrimDb = 3.0;
        double masterTrimDb = -2.0;

        float expectedGtrGain = (float) AudioConstants.dbToLinear(guitarTrimDb);
        float expectedGdeGain = (float) AudioConstants.dbToLinear(guideTrimDb);
        float expectedMstGain = (float) AudioConstants.dbToLinear(masterTrimDb);

        int[] callbackSizes = {1, 7, 37, 64, 128, 256, 512, 1024, 2048};
        float[] refLeft = null;
        float[] refRight = null;
        MixerTelemetrySnapshot refSnap = null;

        for (int chunkSize : callbackSizes) {
            MixEngine engine = new MixEngine();
            engine.setSource(guitarBuf, StripId.GUITAR);
            engine.setSource(guideBuf, StripId.GUIDE);
            engine.setStripTrimDb(guitarTrimDb, StripId.GUITAR, true);
            engine.setStripTrimDb(guideTrimDb, StripId.GUIDE, true);
            engine.setMasterTrimDb(masterTrimDb, true);
            engine.play(StripId.GUITAR);
            engine.play(StripId.GUIDE);

            float[] collectedL = new float[totalFrames];
            float[] collectedR = new float[totalFrames];
            int rendered = 0;
            while (rendered < totalFrames) {
                int block = Math.min(chunkSize, totalFrames - rendered);
                MixEngine.OfflineRenderResult res = engine.renderOffline(block);
                System.arraycopy(res.left(), 0, collectedL, rendered, block);
                System.arraycopy(res.right(), 0, collectedR, rendered, block);
                rendered += block;
            }

            MixerTelemetrySnapshot snap = engine.latestTelemetry();

            for (int i = 0; i < totalFrames; i++) {
                float expL = gtrLeft[i] * expectedGtrGain * expectedMstGain;
                float expR = gdeRight[i] * expectedGdeGain * expectedMstGain;
                assertEquals(expL, collectedL[i], 1e-6f, "L mismatch at frame " + i + ", chunk " + chunkSize);
                assertEquals(expR, collectedR[i], 1e-6f, "R mismatch at frame " + i + ", chunk " + chunkSize);
            }

            assertEquals(0.0f, snap.guitar().windowMeter().peakRight());
            assertEquals(0.0f, snap.guitar().windowMeter().rmsRight());
            assertTrue(snap.guitar().windowMeter().peakLeft() > 0.0f);

            assertEquals(0.0f, snap.guide().windowMeter().peakLeft());
            assertEquals(0.0f, snap.guide().windowMeter().rmsLeft());
            assertTrue(snap.guide().windowMeter().peakRight() > 0.0f);

            assertFalse(snap.isOverloadLatched());

            if (refLeft != null) {
                assertArrayEquals(refLeft, collectedL, 0.0f, "Bit-identical L across callback size " + chunkSize);
                assertArrayEquals(refRight, collectedR, 0.0f, "Bit-identical R across callback size " + chunkSize);
                assertEquals(refSnap.masterWindowMeter().rmsLeft(), snap.masterWindowMeter().rmsLeft(), 1e-6f);
                assertEquals(refSnap.masterWindowMeter().rmsRight(), snap.masterWindowMeter().rmsRight(), 1e-6f);
                assertEquals(refSnap.masterWindowMeter().peakLeft(), snap.masterWindowMeter().peakLeft(), 1e-6f);
                assertEquals(refSnap.masterWindowMeter().peakRight(), snap.masterWindowMeter().peakRight(), 1e-6f);
                assertEquals(refSnap.masterBallisticMeter().rmsLeft(), snap.masterBallisticMeter().rmsLeft(), 1e-6f);
                assertEquals(refSnap.masterBallisticMeter().peakRight(), snap.masterBallisticMeter().peakRight(), 1e-6f);
            } else {
                refLeft = collectedL;
                refRight = collectedR;
                refSnap = snap;
            }
        }
    }

    @Test
    void preProtectionOverloadLatchAndPeakMeasuredBeforeSafetyClampAcrossCallbackSizes() {
        int frames = 512;
        float[] gtrL = new float[frames];
        float[] gtrR = new float[frames];
        float[] gdeL = new float[frames];
        float[] gdeR = new float[frames];
        for (int i = 0; i < frames; i++) {
            gtrL[i] = 0.80f;
            gtrR[i] = 0.25f;
            gdeL[i] = 0.70f;
            gdeR[i] = 0.15f;
        }
        StereoPcmBuffer gtr = new StereoPcmBuffer(gtrL, gtrR, "HotGuitarL");
        StereoPcmBuffer gde = new StereoPcmBuffer(gdeL, gdeR, "HotGuideL");

        for (int chunkSize : List.of(1, 19, 64, 256, 512)) {
            MixEngine engine = new MixEngine();
            engine.setSource(gtr, StripId.GUITAR);
            engine.setSource(gde, StripId.GUIDE);
            engine.play(StripId.GUITAR);
            engine.play(StripId.GUIDE);

            List<Float> outL = new ArrayList<>(frames);
            List<Float> outR = new ArrayList<>(frames);
            int done = 0;
            while (done < frames) {
                int n = Math.min(chunkSize, frames - done);
                MixEngine.OfflineRenderResult res = engine.renderOffline(n);
                for (float v : res.left()) {
                    outL.add(v);
                }
                for (float v : res.right()) {
                    outR.add(v);
                }
                done += n;
            }

            MixerTelemetrySnapshot snap = engine.latestTelemetry();
            assertTrue(snap.overloadLeftLatched());
            assertFalse(snap.overloadRightLatched());
            assertTrue(snap.isOverloadLatched());
            assertEquals(1.50f, snap.maxLatchedPeakLinear(), 1e-5f);
            assertEquals(1.50f, snap.masterWindowMeter().peakLeft(), 1e-5f);
            assertEquals(0.40f, snap.masterWindowMeter().peakRight(), 1e-5f);

            for (float v : outL) {
                assertEquals(1.0f, v, 1e-6f);
            }
            for (float v : outR) {
                assertEquals(0.40f, v, 1e-6f);
            }

            engine.stop(StripId.GUITAR);
            engine.stop(StripId.GUIDE);
            engine.renderOffline(256);
            assertTrue(engine.latestTelemetry().isOverloadLatched());

            engine.clearOverloadLatch();
            engine.flushPendingCommands();
            assertFalse(engine.latestTelemetry().isOverloadLatched());
            assertEquals(0.0f, engine.latestTelemetry().maxLatchedPeakLinear());
        }
    }
}
