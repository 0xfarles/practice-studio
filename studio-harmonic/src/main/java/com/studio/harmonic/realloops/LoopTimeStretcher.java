package com.studio.harmonic.realloops;

import java.io.IOException;

/**
 * Plug-in offline pitch-preserving time-stretcher for 48 kHz stereo float PCM buffers
 * (runs on a background CPU thread with 0% Metal GPU contention).
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link RubberBandTimeStretcher} — {@code rubberband} R3 ({@code rubberband-r3} / {@code rubberband -3})</li>
 *   <li>{@link FfmpegAtempoStretcher} — automatic {@code ffmpeg atempo} fallback</li>
 *   <li>{@link FakeLoopTimeStretcher} — deterministic instant stretcher for unit tests &amp; {@code --fake-all}</li>
 * </ul>
 */
public interface LoopTimeStretcher {

    /**
     * Stretches an interleaved 48 kHz stereo float buffer by {@code timeRatio}
     * ({@code > 1.0} = slower/longer duration; {@code < 1.0} = faster/shorter duration).
     *
     * @param paddedStereoPcm interleaved stereo float PCM ({@code length == paddedFrames * 2})
     * @param paddedFrames    number of stereo frames in {@code paddedStereoPcm}
     * @param timeRatio       target duration / input duration
     * @return stretched interleaved stereo float PCM ({@code length % 2 == 0})
     */
    float[] stretchStereo48k(float[] paddedStereoPcm, int paddedFrames, double timeRatio) throws IOException;

    /**
     * Stretches an interleaved 48 kHz multi-channel float buffer (2 ch single stem or 4 ch joint
     * {@code guitar L/R + other L/R}) in a single backend call so all channels share one time map.
     */
    default float[] stretchInterleaved48k(
            float[] paddedInterleavedPcm,
            int paddedFrames,
            int channels,
            double timeRatio
    ) throws IOException {
        if (channels == RealLoopAudioDecoder.CHANNELS) {
            return stretchStereo48k(paddedInterleavedPcm, paddedFrames, timeRatio);
        }
        throw new UnsupportedOperationException(
                "Backend '" + backendName() + "' does not support " + channels + "-channel stretching");
    }

    /** Short backend badge shown in the Real Loops transport strip (e.g. {@code "R3"}, {@code "atempo"}). */
    String backendName();

    /** Returns {@code true} if the underlying CLI/engine is available on this machine. */
    boolean isAvailable();

    /** Auto-detects the highest-quality available stretcher: Rubber Band R3, falling back to ffmpeg atempo. */
    static LoopTimeStretcher autoDetect() {
        RubberBandTimeStretcher rb = new RubberBandTimeStretcher();
        if (rb.isAvailable()) {
            return rb;
        }
        FfmpegAtempoStretcher ff = new FfmpegAtempoStretcher();
        if (ff.isAvailable()) {
            return ff;
        }
        return new FakeLoopTimeStretcher();
    }
}
