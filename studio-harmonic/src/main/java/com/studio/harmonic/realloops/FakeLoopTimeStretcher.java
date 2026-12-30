package com.studio.harmonic.realloops;

/**
 * Deterministic, instantaneous, zero-process {@link LoopTimeStretcher} for unit tests,
 * {@code --fake-all} simulator mode, and headless {@code --screenshot} renders.
 */
public final class FakeLoopTimeStretcher implements LoopTimeStretcher {

    private final long simulatedDelayMs;

    public FakeLoopTimeStretcher() {
        this(0L);
    }

    public FakeLoopTimeStretcher(long simulatedDelayMs) {
        this.simulatedDelayMs = Math.max(0L, simulatedDelayMs);
    }

    @Override
    public String backendName() {
        return "sim";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public float[] stretchStereo48k(float[] paddedStereoPcm, int paddedFrames, double timeRatio) {
        if (simulatedDelayMs > 0L) {
            try {
                Thread.sleep(simulatedDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        int outFrames = Math.max(1, (int) Math.round(paddedFrames * timeRatio));
        float[] out = new float[outFrames * 2];
        double step = (paddedFrames - 1.0) / Math.max(1.0, outFrames - 1.0);
        for (int f = 0; f < outFrames; f++) {
            double src = f * step;
            int i0 = Math.min(paddedFrames - 1, (int) Math.floor(src));
            int i1 = Math.min(paddedFrames - 1, i0 + 1);
            float frac = (float) (src - i0);
            int p0 = i0 * 2;
            int p1 = i1 * 2;
            out[f * 2] = paddedStereoPcm[p0] * (1.0f - frac) + paddedStereoPcm[p1] * frac;
            out[f * 2 + 1] = paddedStereoPcm[p0 + 1] * (1.0f - frac) + paddedStereoPcm[p1 + 1] * frac;
        }
        return out;
    }
}
