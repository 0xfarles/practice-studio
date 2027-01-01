package com.studio.mixer;

/**
 * Real-time zero-allocation insert DSP seam mounted independently at the <b>Model FX</b> and
 * <b>Monitor FX</b> insert points of every bus in {@link MixEngine}.
 *
 * <p>Keeping Model FX and Monitor FX separate guarantees experimental model conditioning
 * (such as swung pad tremolo or bandpass filtering sent to Hello A2A in Milestone 5) remains
 * completely inaudible in the player's room/headphone monitor unless explicitly inserted there.
 */
@FunctionalInterface
public interface BusProcessor {

    BusProcessor BYPASS = (globalFrameIndex, sampleRate, inOutLR, beat, bpm, clockActive) -> {
    };

    /**
     * Processes one stereo sample frame {@code inOutLR[0]} (Left) and {@code inOutLR[1]} (Right)
     * in place on the real-time audio thread with full 32-bit float headroom and zero allocations.
     */
    void processSample(
            long globalFrameIndex,
            int sampleRate,
            float[] inOutLR,
            double beat,
            double bpm,
            boolean clockActive
    );

    default void reset() {
    }
}
