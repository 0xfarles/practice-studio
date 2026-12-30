package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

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
    void stretchesBothStemsInSingleFourChannelBackendCall() throws Exception {
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, 120.0);
        float[] g = continuousLoopSine(nativeFrames, 220.0);
        float[] o = continuousLoopSine(nativeFrames, 330.0);
        RealLoopSection sec = new RealLoopSection("A", "A Section", 1, "groove", 0.5,
                tempDir.resolve("g.wav"), tempDir.resolve("o.wav"), false, List.of());
        LoadedSectionAudio nativeAudio = new LoadedSectionAudio(sec, nativeFrames, g, o);

        AtomicInteger backendCalls = new AtomicInteger(0);
        AtomicInteger seenChannels = new AtomicInteger(0);
        FakeLoopTimeStretcher delegate = new FakeLoopTimeStretcher();
        LoopTimeStretcher countingBackend = new LoopTimeStretcher() {
            @Override public String backendName() { return "counting-sim"; }
            @Override public boolean isAvailable() { return true; }
            @Override public float[] stretchStereo48k(float[] pcm, int frames, double timeRatio) {
                backendCalls.incrementAndGet();
                seenChannels.set(2);
                return delegate.stretchStereo48k(pcm, frames, timeRatio);
            }
            @Override public float[] stretchInterleaved48k(float[] pcm, int frames, int channels, double timeRatio) {
                backendCalls.incrementAndGet();
                seenChannels.set(channels);
                return delegate.stretchInterleaved48k(pcm, frames, channels, timeRatio);
            }
        };

        LoadedSectionAudio stretched = PaddedWrapStretcher.stretchSection(
                nativeAudio, 120.0, 132.0, 4, countingBackend);
        assertEquals(1, backendCalls.get(),
                "Two-stem section must be stretched in a single 4-channel backend call");
        assertEquals(4, seenChannels.get(), "Two-stem stretch must pass 4 interleaved channels");
        assertEquals(stretched.guitarPcm().length, stretched.otherPcm().length);
    }

    @Test
    void wrapCrossfadeAlignsDelayedCoherentOperandsWithLinearWeightsAndFallsBackToEqualPower() {
        int channels = 4;
        int targetFrames = 4800;
        int tailBase = targetFrames;
        int stretchedFrames = targetFrames + 2400;
        int xfade = PaddedWrapStretcher.TAIL_XFADE_FRAMES;

        // Case 1: Delayed coherent copy (tail shifted by +210 frames within ±480 search range).
        // Aligned linear crossfade must recover exact waveform with ~0 dB level change!
        int trueLag = 210;
        float[] stretched = new float[stretchedFrames * channels];
        float[] out = new float[targetFrames * channels];
        for (int f = 0; f < targetFrames; f++) {
            float v = (float) (0.4 * Math.sin(2.0 * Math.PI * 200.0 * f / 48_000.0)
                    + 0.25 * Math.sin(2.0 * Math.PI * 350.0 * f / 48_000.0));
            for (int c = 0; c < channels; c++) {
                out[f * channels + c] = v;
                stretched[f * channels + c] = v;
            }
        }
        // Place exact shifted copy around tailBase + trueLag
        for (int f = 0; f < stretchedFrames - tailBase; f++) {
            int srcIdx = Math.floorMod(f - trueLag, targetFrames);
            for (int c = 0; c < channels; c++) {
                stretched[(tailBase + f) * channels + c] = out[srcIdx * channels + c];
            }
        }
        double refRms = rmsRangeCh(out, channels, 0, xfade);
        PaddedWrapStretcher.applyAlignedWrapCrossfade(stretched, stretchedFrames, out, channels, tailBase, xfade);
        double alignedRms = rmsRangeCh(out, channels, 0, xfade);
        double alignedDb = 20.0 * Math.log10(alignedRms / refRms);
        assertTrue(Math.abs(alignedDb) < 0.05,
                "Coherent delayed operand aligned by cross-correlation should stay within 0.05 dB (got "
                        + alignedDb + " dB)");

        // Case 2: Independent uncorrelated noise (bestCorr < 0.5) -> equal-power weights preserve RMS power
        Random rng = new Random(42L);
        float[] outNoise = new float[targetFrames * channels];
        float[] stNoise = new float[stretchedFrames * channels];
        for (int i = 0; i < outNoise.length; i++) {
            outNoise[i] = (float) (rng.nextGaussian() * 0.25);
        }
        for (int i = 0; i < stNoise.length; i++) {
            stNoise[i] = (float) (rng.nextGaussian() * 0.25);
        }
        double noiseRefRms = rmsRangeCh(outNoise, channels, 0, xfade);
        PaddedWrapStretcher.applyAlignedWrapCrossfade(stNoise, stretchedFrames, outNoise, channels, tailBase, xfade);
        double noiseFadedRms = rmsRangeCh(outNoise, channels, 0, xfade);
        double noiseDb = 20.0 * Math.log10(noiseFadedRms / noiseRefRms);
        assertTrue(Math.abs(noiseDb) < 1.0,
                "Uncorrelated operands must use equal-power weights and hold RMS within 1.0 dB (got "
                        + noiseDb + " dB)");
    }

    @Test
    void realRubberBandR3IntegrationTestChordPadPlusClickLoop() throws Exception {
        RubberBandTimeStretcher rb = new RubberBandTimeStretcher();
        assumeTrue(rb.isAvailable(), "rubberband-r3 not installed");
        runRealBackendIntegrationCheck(rb, 132.0, 2.0);
        runRealBackendIntegrationCheck(rb, 108.0, 2.0);
    }

    @Test
    void realFfmpegAtempoIntegrationTestChordPadPlusClickLoop() throws Exception {
        FfmpegAtempoStretcher ff = new FfmpegAtempoStretcher();
        assumeTrue(ff.isAvailable(), "ffmpeg not installed");
        // Note: ffmpeg atempo's WSOLA window inherently shifts absolute timing by up to ~16 ms (Q2.1),
        // while joint 4-channel stretching locks guitar and other together within < 1 ms and keeps wrap <= 1.5 dB.
        runRealBackendIntegrationCheck(ff, 132.0, 20.0);
        runRealBackendIntegrationCheck(ff, 108.0, 20.0);
    }

    @Test
    void realFfmpegAtempoStretcherMaintainsParityAndExactFrameCount() throws Exception {
        FfmpegAtempoStretcher ff = new FfmpegAtempoStretcher();
        assumeTrue(ff.isAvailable(), "ffmpeg not installed");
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

        float peak = 0.0f;
        for (float s : stretched.guitarPcm()) {
            peak = Math.max(peak, Math.abs(s));
        }
        assertTrue(peak > 0.25f, "Stretched ffmpeg output should preserve signal level, peak=" + peak);
    }

    private void runRealBackendIntegrationCheck(
            LoopTimeStretcher backend,
            double targetBpm,
            double maxAbsoluteClickErrMs
    ) throws Exception {
        double nativeBpm = 120.0;
        int bars = 2;
        int beatsPerBar = 4;
        int totalBeats = bars * beatsPerBar;
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(bars, beatsPerBar, nativeBpm); // 192,000 (4.0 s)

        // Harmonics of 50 Hz (exact 20 ms = 960-sample periodicity) so every 20 ms RMS window is beat-free
        float[] guitar = buildChordPadWithClicks(nativeFrames, new double[]{200.0, 250.0, 300.0, 400.0}, totalBeats);
        float[] other = buildChordPadWithClicks(nativeFrames, new double[]{150.0, 200.0, 300.0, 450.0}, totalBeats);

        RealLoopSection sec = new RealLoopSection("A", "A Section", bars, "groove", 0.5,
                tempDir.resolve("g.wav"), tempDir.resolve("o.wav"), false, List.of());
        LoadedSectionAudio nativeAudio = new LoadedSectionAudio(sec, nativeFrames, guitar, other);

        int expectedFrames = PaddedWrapStretcher.computeTargetFrames(bars, beatsPerBar, targetBpm);
        LoadedSectionAudio stretched = PaddedWrapStretcher.stretchSection(
                nativeAudio, nativeBpm, targetBpm, beatsPerBar, backend);

        // 1. Exact output length and stem parity
        assertEquals(expectedFrames, stretched.frameCount(),
                backend.backendName() + " @" + targetBpm + " BPM output frame count");
        assertEquals(expectedFrames * 2, stretched.guitarPcm().length);
        assertEquals(expectedFrames * 2, stretched.otherPcm().length);

        // 2. Click position accuracy and joint inter-stem lock (guitar vs other)
        double worstClickErrMs = 0.0;
        double worstStemSkewMs = 0.0;
        for (int beat = 1; beat < totalBeats; beat++) {
            int expectedFrame = (int) Math.round(beat * (expectedFrames / (double) totalBeats));
            int foundG = findClickPeakFrame(stretched.guitarPcm(), expectedFrame, 2400);
            int foundO = findClickPeakFrame(stretched.otherPcm(), expectedFrame, 2400);
            double errGMs = Math.abs(foundG - expectedFrame) * 1000.0 / RealLoopAudioDecoder.SAMPLE_RATE;
            double errOMs = Math.abs(foundO - expectedFrame) * 1000.0 / RealLoopAudioDecoder.SAMPLE_RATE;
            double skewMs = Math.abs(foundG - foundO) * 1000.0 / RealLoopAudioDecoder.SAMPLE_RATE;
            worstClickErrMs = Math.max(worstClickErrMs, Math.max(errGMs, errOMs));
            worstStemSkewMs = Math.max(worstStemSkewMs, skewMs);
        }

        // 3. Level change across the 20 ms wrap within 1.5 dB (comparing wrap [0..960] vs steady pad [2400..7200])
        double wrapDiffG = measureWrapLevelDeltaDb(stretched.guitarPcm());
        double wrapDiffO = measureWrapLevelDeltaDb(stretched.otherPcm());
        double worstWrapDb = Math.max(Math.abs(wrapDiffG), Math.abs(wrapDiffO));

        assertTrue(worstClickErrMs <= maxAbsoluteClickErrMs,
                backend.backendName() + " @" + targetBpm + " BPM click error " + worstClickErrMs
                        + " ms exceeds " + maxAbsoluteClickErrMs + " ms");
        assertTrue(worstStemSkewMs <= 1.0,
                backend.backendName() + " @" + targetBpm + " BPM guitar-vs-other stem skew " + worstStemSkewMs
                        + " ms exceeds 1.0 ms (joint 4-channel time map broken)");
        assertTrue(worstWrapDb <= 1.5,
                backend.backendName() + " @" + targetBpm + " BPM wrap level delta " + worstWrapDb
                        + " dB exceeds 1.5 dB (g=" + wrapDiffG + ", o=" + wrapDiffO + ")");
    }

    private static float[] buildChordPadWithClicks(int frames, double[] freqsHz, int totalBeats) {
        float[] pcm = new float[frames * 2];
        double sr = RealLoopAudioDecoder.SAMPLE_RATE;
        double padAmp = 0.28 / freqsHz.length;
        for (int idxF = 0; idxF < freqsHz.length; idxF++) {
            double fHz = freqsHz[idxF];
            double cycles = Math.round(fHz * frames / sr);
            double phase = idxF * 0.9;
            for (int f = 0; f < frames; f++) {
                float s = (float) (padAmp * Math.sin(2.0 * Math.PI * cycles * f / frames + phase));
                pcm[f * 2] += s;
                pcm[f * 2 + 1] += s;
            }
        }
        int clickHalf = 48; // 2 ms Hann-windowed 4 kHz click burst on beats 1..totalBeats-1
        for (int beat = 1; beat < totalBeats; beat++) {
            int center = (int) Math.round(beat * (frames / (double) totalBeats));
            for (int d = -clickHalf; d <= clickHalf; d++) {
                int idx = center + d;
                if (idx >= 0 && idx < frames) {
                    double win = 0.5 * (1.0 + Math.cos(Math.PI * d / clickHalf));
                    float burst = (float) (0.55 * win * Math.cos(2.0 * Math.PI * 4000.0 * d / sr));
                    pcm[idx * 2] += burst;
                    pcm[idx * 2 + 1] += burst;
                }
            }
        }
        return pcm;
    }

    private static int findClickPeakFrame(float[] stereoPcm, int expectedCenter, int searchRadius) {
        int frames = stereoPcm.length / 2;
        int lo = Math.max(2, expectedCenter - searchRadius);
        int hi = Math.min(frames - 3, expectedCenter + searchRadius);
        double bestEnergy = -1.0;
        int bestFrame = expectedCenter;
        int winHalf = 16;
        for (int f = lo + winHalf; f <= hi - winHalf; f++) {
            double e = 0.0;
            for (int d = -winHalf; d <= winHalf; d++) {
                int k = f + d;
                double hp = stereoPcm[k * 2] - 0.5 * (stereoPcm[(k - 1) * 2] + stereoPcm[(k + 1) * 2]);
                e += hp * hp;
            }
            if (e > bestEnergy) {
                bestEnergy = e;
                bestFrame = f;
            }
        }
        return bestFrame;
    }

    private static double measureWrapLevelDeltaDb(float[] stereoPcm) {
        double wrapRms = rmsRangeCh(stereoPcm, 2, 0, PaddedWrapStretcher.TAIL_XFADE_FRAMES);
        double refRms = rmsRangeCh(stereoPcm, 2, 2400, 7200);
        return 20.0 * Math.log10(Math.max(1e-9, wrapRms) / Math.max(1e-9, refRms));
    }

    private static double rmsRangeCh(float[] pcm, int channels, int startFrame, int endFrame) {
        double sum = 0.0;
        int count = 0;
        for (int f = startFrame; f < endFrame; f++) {
            int base = f * channels;
            for (int c = 0; c < channels; c++) {
                double v = pcm[base + c];
                sum += v * v;
                count++;
            }
        }
        return Math.sqrt(sum / Math.max(1, count));
    }

    private static float[] continuousLoopSine(int frames, double freqHz) {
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
