package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;

class PaddedWrapStretcherTest {

    @TempDir
    Path tempDir;

    @Test
    void clampsBpmToPlusMinus15PercentAndShortCircuitsNative() throws Exception {
        assertEquals(102.0, PaddedWrapStretcher.clampAndQuantizeBpm(120.0, 80.0), 1e-6);
        assertEquals(138.0, PaddedWrapStretcher.clampAndQuantizeBpm(120.0, 180.0), 1e-6);
        assertEquals(120.0, PaddedWrapStretcher.clampAndQuantizeBpm(120.0, 120.05), 1e-6);
        assertEquals(126.5, PaddedWrapStretcher.clampAndQuantizeBpm(120.0, 126.4), 1e-6);

        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, 120.0); // 96,000 frames (2.0 s)
        float[] g = continuousLoopSine(nativeFrames, 220.0);
        float[] o = continuousLoopSine(nativeFrames, 330.0);
        RealLoopSection sec = new RealLoopSection("A", "A Section", 1, "groove", 0.5,
                tempDir.resolve("g.wav"), tempDir.resolve("o.wav"), false, List.of());
        LoadedSectionAudio nativeAudio = new LoadedSectionAudio(sec, nativeFrames, g, o);

        // Native BPM returns identical buffer with zero DSP
        LoadedSectionAudio same = PaddedWrapStretcher.stretchSection(
                nativeAudio, 120.0, 120.0, 4, new FakeLoopTimeStretcher());
        assertSame(nativeAudio, same);
    }

    @Test
    void preservesExactTargetFramesStemParityAndClickFreeWrapSeam() throws Exception {
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, 120.0); // 96,000 frames (2.0 s)
        float[] g = continuousLoopSine(nativeFrames, 220.0);
        float[] o = continuousLoopSine(nativeFrames, 330.0);
        RealLoopSection sec = new RealLoopSection("A", "A Section", 1, "groove", 0.5,
                tempDir.resolve("g.wav"), tempDir.resolve("o.wav"), false, List.of());
        LoadedSectionAudio nativeAudio = new LoadedSectionAudio(sec, nativeFrames, g, o);

        double fasterBpm = 132.0; // +10%
        int expectedFasterFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, fasterBpm);
        LoadedSectionAudio stretched = PaddedWrapStretcher.stretchSection(
                nativeAudio, 120.0, fasterBpm, 4, new FakeLoopTimeStretcher());

        assertEquals(expectedFasterFrames, stretched.frameCount());
        assertNotNull(stretched.guitarPcm());
        assertNotNull(stretched.otherPcm());
        assertEquals(stretched.guitarPcm().length, stretched.otherPcm().length,
                "Guitar and other stems MUST maintain exact sample-count parity");
        assertEquals(expectedFasterFrames * 2, stretched.guitarPcm().length);

        // Check wrap-seam continuity across out[N-1] -> out[0] (must NOT have a hard step click!)
        float[] outG = stretched.guitarPcm();
        float lastL = outG[(expectedFasterFrames - 1) * 2];
        float firstL = outG[0];
        float maxStepInside = 0.0f;
        for (int f = 1; f < 500; f++) {
            maxStepInside = Math.max(maxStepInside, Math.abs(outG[f * 2] - outG[(f - 1) * 2]));
        }
        float seamJump = Math.abs(firstL - lastL);
        assertTrue(seamJump < Math.max(0.05f, maxStepInside * 2.5f),
                "Loop wrap seam jump (" + seamJump + ") should stay smooth vs signal slope (" + maxStepInside + ")");
    }

    @Test
    void realFfmpegAtempoStretcherMaintainsParityAndExactFrameCount() throws Exception {
        FfmpegAtempoStretcher ff = new FfmpegAtempoStretcher();
        if (!ff.isAvailable()) {
            return; // skip cleanly on machines without ffmpeg
        }
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, 120.0); // 2.0 s @ 48 kHz
        float[] g = continuousLoopSine(nativeFrames, 220.0);
        float[] o = continuousLoopSine(nativeFrames, 440.0);
        RealLoopSection sec = new RealLoopSection("A", "A Section", 1, "groove", 0.5,
                tempDir.resolve("g.wav"), tempDir.resolve("o.wav"), false, List.of());
        LoadedSectionAudio nativeAudio = new LoadedSectionAudio(sec, nativeFrames, g, o);

        double targetBpm = 108.0; // -10%
        int expectedFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, targetBpm);
        LoadedSectionAudio stretched = PaddedWrapStretcher.stretchSection(nativeAudio, 120.0, targetBpm, 4, ff);

        assertEquals(expectedFrames, stretched.frameCount());
        assertEquals(expectedFrames * 2, stretched.guitarPcm().length);
        assertEquals(expectedFrames * 2, stretched.otherPcm().length);

        // Verify output is genuinely non-silent audio
        float peak = 0.0f;
        for (float s : stretched.guitarPcm()) {
            peak = Math.max(peak, Math.abs(s));
        }
        assertTrue(peak > 0.25f, "Stretched ffmpeg output should preserve signal level, peak=" + peak);
    }

    private static float[] continuousLoopSine(int frames, double freqHz) {
        // Integer cycles over loop length so native wave wraps cleanly
        double cycles = Math.round(freqHz * frames / (double) RealLoopAudioDecoder.SAMPLE_RATE);
        float[] pcm = new float[frames * 2];
        for (int f = 0; f < frames; f++) {
            float s = (float) (0.5 * Math.sin(2.0 * Math.PI * cycles * f / frames));
            pcm[f * 2] = s;
            pcm[f * 2 + 1] = s;
        }
        return pcm;
    }
}
