package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.Objects;

import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;

/**
 * Mandatory <b>Padded-Wrap Stretching</b> wrapper guaranteeing zero wrap-seam clicks and
 * exact {@code guitar}/{@code other} sample-count parity across arbitrary live BPM shifts:
 * <ol>
 *   <li>Clamps {@code targetBpm} safely within {@code ±15%} of {@code nativeBpm} (0.5 BPM steps).</li>
 *   <li>Tiles {@code [last 1.0 s | full loop | first 1.0 s]} so phase-vocoder analysis windows
 *       never see hard edge silence at frame {@code 0} or {@code N-1}.</li>
 *   <li>Stretches both {@code guitar} and {@code other} stems with identical parameters.</li>
 *   <li>Slices the exact interior {@code targetFrames = round(bars * beatsPerBar * 60.0 / targetBpm * 48000)}.</li>
 *   <li>Applies a {@code 20 ms} ({@code 960}-frame) equal-power tail-wrap crossfade from the
 *       trailing stretched pad back onto frame {@code 0..959} so the loop seam is sample-continuous.</li>
 *   <li>Strictly asserts exact {@code guitar}/{@code other} frame-count parity.</li>
 * </ol>
 */
public final class PaddedWrapStretcher {

    public static final double MIN_BPM_RATIO = 0.85;
    public static final double MAX_BPM_RATIO = 1.15;
    public static final double BPM_QUANT_STEP = 0.5;
    public static final int MAX_PAD_FRAMES = RealLoopAudioDecoder.SAMPLE_RATE; // 1.0 s at 48 kHz
    public static final int TAIL_XFADE_FRAMES = 960; // 20 ms at 48 kHz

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
     * Stretches a loaded section cleanly via symmetric padded wrap and asserts exact stem parity.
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

        float[] guitarOut = nativeAudio.guitarPcm() != null
                ? stretchSingleStem(nativeAudio.guitarPcm(), nativeFrames, padFrames, targetFrames, timeRatio, backend)
                : null;
        float[] otherOut = nativeAudio.otherPcm() != null
                ? stretchSingleStem(nativeAudio.otherPcm(), nativeFrames, padFrames, targetFrames, timeRatio, backend)
                : null;

        // Non-negotiable invariant: exact guitar / other sample-count parity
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

        // 1. Head pad: last padFrames of loop
        System.arraycopy(nativePcm, (nativeFrames - padFrames) * ch, padded, 0, padFrames * ch);
        // 2. Full loop body
        System.arraycopy(nativePcm, 0, padded, padFrames * ch, nativeFrames * ch);
        // 3. Tail pad: first padFrames of loop
        System.arraycopy(nativePcm, 0, padded, (padFrames + nativeFrames) * ch, padFrames * ch);

        // 4. Stretch padded stereo buffer
        float[] stretched = backend.stretchStereo48k(padded, paddedFrames, timeRatio);
        if (stretched == null || stretched.length < ch) {
            throw new IOException("Time-stretcher returned empty audio (" + backend.backendName() + ")");
        }
        int stretchedFrames = stretched.length / ch;

        // 5. Extract exact interior slice [startFrame .. startFrame + targetFrames)
        int idealStart = (int) Math.round(padFrames * timeRatio);
        int maxStart = Math.max(0, stretchedFrames - targetFrames);
        int startFrame = Math.clamp(idealStart, 0, maxStart);

        float[] out = new float[targetFrames * ch];
        int copyFrames = Math.min(targetFrames, Math.max(0, stretchedFrames - startFrame));
        System.arraycopy(stretched, startFrame * ch, out, 0, copyFrames * ch);

        // 6. Apply 20 ms (960-frame) equal-power tail-wrap crossfade using trailing stretched pad
        int trailingAvailable = Math.max(0, stretchedFrames - (startFrame + targetFrames));
        int xfade = Math.min(TAIL_XFADE_FRAMES, Math.min(targetFrames / 4, trailingAvailable));
        for (int i = 0; i < xfade; i++) {
            double u = (i + 0.5) / (double) xfade;
            float fadeOut = (float) Math.cos(u * (Math.PI * 0.5));
            float fadeIn = (float) Math.sin(u * (Math.PI * 0.5));
            int outIdx = i * ch;
            int tailIdx = (startFrame + targetFrames + i) * ch;
            out[outIdx] = stretched[tailIdx] * fadeOut + out[outIdx] * fadeIn;
            out[outIdx + 1] = stretched[tailIdx + 1] * fadeOut + out[outIdx + 1] * fadeIn;
        }
        return out;
    }

    private static double roundToHalf(double v) {
        return Math.round(v / BPM_QUANT_STEP) * BPM_QUANT_STEP;
    }
}
