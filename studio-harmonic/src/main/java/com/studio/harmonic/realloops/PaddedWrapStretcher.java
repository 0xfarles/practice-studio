package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.Objects;

import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;

/**
 * Mandatory <b>Padded-Wrap Stretching</b> wrapper guaranteeing zero wrap-seam clicks, shared
 * inter-stem time map, and exact {@code guitar}/{@code other} sample-count parity across live BPM shifts:
 * <ol>
 *   <li>Clamps {@code targetBpm} safely within {@code ±15%} of {@code nativeBpm} (0.5 BPM steps).</li>
 *   <li>Builds a single padded periodic buffer ({@code [last 1.0 s | full loop | first 1.0 s]}) —
 *       4 channels ({@code guitar L/R, other L/R}) when both stems exist, 2 channels otherwise —
 *       so both stems receive the exact same time map in one backend invocation.</li>
 *   <li>Slices the exact interior {@code targetFrames = round(bars * beatsPerBar * 60.0 / targetBpm * 48000)}.</li>
 *   <li>Aligns the {@code 20 ms} ({@code 960}-frame) wrap fade-out operand by cross-correlation over
 *       {@code ±480} frames ({@code ±10 ms}) on the mono sum of all channels, using linear weights when
 *       best correlation {@code >= 0.5} and equal-power weights otherwise.</li>
 *   <li>Strictly asserts exact target length and {@code guitar}/{@code other} sample-count parity.</li>
 * </ol>
 */
public final class PaddedWrapStretcher {

    public static final double MIN_BPM_RATIO = 0.85;
    public static final double MAX_BPM_RATIO = 1.15;
    public static final double BPM_QUANT_STEP = 0.5;
    public static final int MAX_PAD_FRAMES = RealLoopAudioDecoder.SAMPLE_RATE; // 1.0 s at 48 kHz
    public static final int TAIL_XFADE_FRAMES = 960; // 20 ms at 48 kHz
    public static final int MAX_SEAM_LAG_FRAMES = 480; // ±10 ms cross-correlation search window
    public static final double SEAM_LINEAR_CORR_THRESHOLD = 0.5;

    private PaddedWrapStretcher() {
    }

    public static double minAllowedBpm(double nativeBpm) {
        return Math.max(20.0, roundToHalf(nativeBpm * MIN_BPM_RATIO));
    }

    public static double maxAllowedBpm(double nativeBpm) {
        return Math.min(240.0, roundToHalf(nativeBpm * MAX_BPM_RATIO));
    }

    /** Clamps {@code requestedBpm} to {@code nativeBpm ± 15%} and quantizes to {@code 0.5 BPM}. */
    public static double clampAndQuantizeBpm(double nativeBpm, double requestedBpm) {
        if (!Double.isFinite(nativeBpm) || nativeBpm <= 0.0) {
            return 120.0;
        }
        if (!Double.isFinite(requestedBpm) || requestedBpm <= 0.0) {
            return nativeBpm;
        }
        double lo = nativeBpm * MIN_BPM_RATIO;
        double hi = nativeBpm * MAX_BPM_RATIO;
        double clamped = Math.clamp(requestedBpm, lo, hi);
        if (Math.abs(clamped - nativeBpm) < 0.15) {
            return nativeBpm;
        }
        double quantized = roundToHalf(clamped);
        return Math.clamp(quantized, lo, hi);
    }

    public static int quantizedBpmTenths(double bpm) {
        return (int) Math.round(bpm * 10.0);
    }

    /** Exact target frame count for {@code bars} at {@code targetBpm} (48 kHz). */
    public static int computeTargetFrames(int bars, int beatsPerBar, double targetBpm) {
        int safeBars = Math.max(1, bars);
        int safeBpb = Math.max(1, beatsPerBar);
        double safeBpm = Math.max(20.0, targetBpm);
        return Math.max(1, (int) Math.round(
                safeBars * safeBpb * (60.0 / safeBpm) * RealLoopAudioDecoder.SAMPLE_RATE));
    }

    /**
     * Stretches a loaded section cleanly via symmetric padded wrap (4-channel joint stretch when
     * both stems are present) and asserts exact stem length and parity.
     * Short-circuits with zero DSP when {@code |targetBpm - nativeBpm| < 0.05}.
     */
    public static LoadedSectionAudio stretchSection(
            LoadedSectionAudio nativeAudio,
            double nativeBpm,
            double requestedBpm,
            int beatsPerBar,
            LoopTimeStretcher backend
    ) throws IOException {
        Objects.requireNonNull(nativeAudio, "nativeAudio");
        Objects.requireNonNull(backend, "backend");

        double targetBpm = clampAndQuantizeBpm(nativeBpm, requestedBpm);
        if (Math.abs(targetBpm - nativeBpm) < 0.05) {
            return nativeAudio;
        }

        RealLoopSection sec = nativeAudio.section();
        int nativeFrames = nativeAudio.frameCount();
        int targetFrames = computeTargetFrames(sec.bars(), beatsPerBar, targetBpm);
        double timeRatio = Math.clamp(targetFrames / (double) nativeFrames, 0.70, 1.40);
        int padFrames = Math.min(MAX_PAD_FRAMES, nativeFrames);

        float[] guitarIn = nativeAudio.guitarPcm();
        float[] otherIn = nativeAudio.otherPcm();
        float[] guitarOut;
        float[] otherOut;

        if (guitarIn != null && otherIn != null) {
            // Joint 4-channel padded stretch: [guitar L, guitar R, other L, other R] in one call
            int paddedFrames = nativeFrames + 2 * padFrames;
            float[] padded4 = buildPadded4Ch(guitarIn, otherIn, nativeFrames, padFrames, paddedFrames);
            float[] out4 = stretchAndAlignSeam(padded4, paddedFrames, 4, padFrames, targetFrames, timeRatio, backend);

            guitarOut = new float[targetFrames * RealLoopAudioDecoder.CHANNELS];
            otherOut = new float[targetFrames * RealLoopAudioDecoder.CHANNELS];
            for (int f = 0; f < targetFrames; f++) {
                int src = f * 4;
                int dst = f * 2;
                guitarOut[dst] = out4[src];
                guitarOut[dst + 1] = out4[src + 1];
                otherOut[dst] = out4[src + 2];
                otherOut[dst + 1] = out4[src + 3];
            }
        } else if (guitarIn != null) {
            guitarOut = stretchSingleStem(guitarIn, nativeFrames, padFrames, targetFrames, timeRatio, backend);
            otherOut = null;
        } else {
            guitarOut = null;
            otherOut = stretchSingleStem(otherIn, nativeFrames, padFrames, targetFrames, timeRatio, backend);
        }

        // Non-negotiable invariant: exact target length and guitar / other sample-count parity
        if (guitarOut != null && guitarOut.length != targetFrames * RealLoopAudioDecoder.CHANNELS) {
            throw new IOException("Stretched guitar frame mismatch: expected "
                    + targetFrames + ", got " + (guitarOut.length / RealLoopAudioDecoder.CHANNELS));
        }
        if (otherOut != null && otherOut.length != targetFrames * RealLoopAudioDecoder.CHANNELS) {
            throw new IOException("Stretched other frame mismatch: expected "
                    + targetFrames + ", got " + (otherOut.length / RealLoopAudioDecoder.CHANNELS));
        }
        if (guitarOut != null && otherOut != null && guitarOut.length != otherOut.length) {
            throw new IOException("Stretched stem sample-count parity violation: guitar="
                    + (guitarOut.length / 2) + " vs other=" + (otherOut.length / 2));
        }
        return new LoadedSectionAudio(sec, targetFrames, guitarOut, otherOut);
    }

    static float[] stretchSingleStem(
            float[] nativePcm,
            int nativeFrames,
            int padFrames,
            int targetFrames,
            double timeRatio,
            LoopTimeStretcher backend
    ) throws IOException {
        int ch = RealLoopAudioDecoder.CHANNELS;
        int paddedFrames = nativeFrames + 2 * padFrames;
        float[] padded = new float[paddedFrames * ch];
        System.arraycopy(nativePcm, (nativeFrames - padFrames) * ch, padded, 0, padFrames * ch);
        System.arraycopy(nativePcm, 0, padded, padFrames * ch, nativeFrames * ch);
        System.arraycopy(nativePcm, 0, padded, (padFrames + nativeFrames) * ch, padFrames * ch);
        return stretchAndAlignSeam(padded, paddedFrames, ch, padFrames, targetFrames, timeRatio, backend);
    }

    private static float[] buildPadded4Ch(
            float[] guitarStereo,
            float[] otherStereo,
            int nativeFrames,
            int padFrames,
            int paddedFrames
    ) {
        float[] padded = new float[paddedFrames * 4];
        for (int p = 0; p < paddedFrames; p++) {
            int s = Math.floorMod(p - padFrames, nativeFrames);
            int sOff = s * 2;
            int dOff = p * 4;
            padded[dOff] = guitarStereo[sOff];
            padded[dOff + 1] = guitarStereo[sOff + 1];
            padded[dOff + 2] = otherStereo[sOff];
            padded[dOff + 3] = otherStereo[sOff + 1];
        }
        return padded;
    }

    private static float[] stretchAndAlignSeam(
            float[] padded,
            int paddedFrames,
            int channels,
            int padFrames,
            int targetFrames,
            double timeRatio,
            LoopTimeStretcher backend
    ) throws IOException {
        float[] stretched = backend.stretchInterleaved48k(padded, paddedFrames, channels, timeRatio);
        if (stretched == null || stretched.length < channels) {
            throw new IOException("Time-stretcher returned empty audio (" + backend.backendName() + ")");
        }
        int stretchedFrames = stretched.length / channels;

        // Extract exact interior slice [startFrame .. startFrame + targetFrames)
        int idealStart = (int) Math.round(padFrames * timeRatio);
        int maxStart = Math.max(0, stretchedFrames - targetFrames);
        int startFrame = Math.clamp(idealStart, 0, maxStart);

        float[] out = new float[targetFrames * channels];
        int copyFrames = Math.min(targetFrames, Math.max(0, stretchedFrames - startFrame));
        System.arraycopy(stretched, startFrame * channels, out, 0, copyFrames * channels);

        // Cross-correlation aligned 20 ms (960-frame) wrap crossfade over ±480 frames on mono sum
        int tailBase = startFrame + targetFrames;
        int trailingAvailable = Math.max(0, stretchedFrames - tailBase);
        int xfade = Math.min(TAIL_XFADE_FRAMES, Math.min(targetFrames / 4, trailingAvailable));
        if (xfade > 0) {
            applyAlignedWrapCrossfade(stretched, stretchedFrames, out, channels, tailBase, xfade);
        }
        return out;
    }

    /**
     * Searches lags {@code -480..+480} frames around {@code tailBase} on the mono sum of all
     * channels to maximize normalized correlation with {@code out[0..xfade)}. Uses linear weights
     * {@code (1 - u, u)} when {@code bestCorr >= 0.5} (coherent operands) and equal-power
     * {@code (cos, sin)} weights otherwise.
     */
    static void applyAlignedWrapCrossfade(
            float[] stretched,
            int stretchedFrames,
            float[] out,
            int channels,
            int tailBase,
            int xfade
    ) {
        int minLag = Math.max(-MAX_SEAM_LAG_FRAMES, -tailBase);
        int maxLag = Math.min(MAX_SEAM_LAG_FRAMES, stretchedFrames - (tailBase + xfade));

        float[] refMono = new float[xfade];
        double refEnergy = 0.0;
        for (int i = 0; i < xfade; i++) {
            float sum = 0.0f;
            int base = i * channels;
            for (int c = 0; c < channels; c++) {
                sum += out[base + c];
            }
            refMono[i] = sum;
            refEnergy += (double) sum * sum;
        }

        int bestLag = 0;
        double bestCorr = 0.0;

        if (refEnergy > 1e-12 && minLag <= maxLag) {
            int candStartFrame = tailBase + minLag;
            int candSpan = (maxLag - minLag) + xfade;
            float[] candMono = new float[candSpan];
            for (int j = 0; j < candSpan; j++) {
                float sum = 0.0f;
                int base = (candStartFrame + j) * channels;
                for (int c = 0; c < channels; c++) {
                    sum += stretched[base + c];
                }
                candMono[j] = sum;
            }

            // Sliding prefix-sum of squared candidate energy for O(1) denominator per lag
            double[] candSqPrefix = new double[candSpan + 1];
            for (int j = 0; j < candSpan; j++) {
                double v = candMono[j];
                candSqPrefix[j + 1] = candSqPrefix[j] + v * v;
            }

            bestCorr = Double.NEGATIVE_INFINITY;
            for (int lag = minLag; lag <= maxLag; lag++) {
                int off = lag - minLag;
                double candEnergy = candSqPrefix[off + xfade] - candSqPrefix[off];
                double r;
                if (candEnergy <= 1e-12) {
                    r = 0.0;
                } else {
                    double dot = 0.0;
                    for (int i = 0; i < xfade; i++) {
                        dot += (double) refMono[i] * candMono[off + i];
                    }
                    r = dot / Math.sqrt(refEnergy * candEnergy);
                }
                if (r > bestCorr + 1e-7 || (Math.abs(r - bestCorr) <= 1e-7 && Math.abs(lag) < Math.abs(bestLag))) {
                    bestCorr = r;
                    bestLag = lag;
                }
            }
            if (!Double.isFinite(bestCorr)) {
                bestCorr = 0.0;
                bestLag = 0;
            }
        }

        boolean useLinear = bestCorr >= SEAM_LINEAR_CORR_THRESHOLD;
        for (int i = 0; i < xfade; i++) {
            double u = (i + 0.5) / (double) xfade;
            float fadeOut = useLinear ? (float) (1.0 - u) : (float) Math.cos(u * (Math.PI * 0.5));
            float fadeIn = useLinear ? (float) u : (float) Math.sin(u * (Math.PI * 0.5));
            int outBase = i * channels;
            int tailIdx = (tailBase + bestLag + i) * channels;
            for (int c = 0; c < channels; c++) {
                out[outBase + c] = stretched[tailIdx + c] * fadeOut + out[outBase + c] * fadeIn;
            }
        }
    }

    private static double roundToHalf(double v) {
        return Math.round(v / BPM_QUANT_STEP) * BPM_QUANT_STEP;
    }
}
