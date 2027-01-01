package com.studio.mixer;

/**
 * Sample-by-sample stereo RMS &amp; Peak meter (strictly callback-size invariant).
 *
 * <p>Maintains both smooth per-sample ballistic meters (~60 ms RMS integration, ~350 ms peak decay)
 * for 60 Hz UI painting and exact resettable window RMS/peak accumulators for deterministic proof tests.
 */
public final class RealTimeStereoMeter {

    private final double rmsCoeff;
    private final double oneMinusRmsCoeff;
    private final float peakDecayPerSample;

    private double emaMeanSquareL = 0.0;
    private double emaMeanSquareR = 0.0;
    private float ballisticPeakL = 0.0f;
    private float ballisticPeakR = 0.0f;

    private double windowSumSquaresL = 0.0;
    private double windowSumSquaresR = 0.0;
    private float windowPeakL = 0.0f;
    private float windowPeakR = 0.0f;
    private long windowFrames = 0L;

    public RealTimeStereoMeter(double sampleRate) {
        this.rmsCoeff = Math.exp(-1.0 / (0.060 * sampleRate));
        this.oneMinusRmsCoeff = 1.0 - this.rmsCoeff;
        this.peakDecayPerSample = (float) Math.exp(-1.0 / (0.350 * sampleRate));
    }

    public void observe(float left, float right) {
        float absL = Math.abs(left);
        float absR = Math.abs(right);

        emaMeanSquareL = rmsCoeff * emaMeanSquareL + oneMinusRmsCoeff * ((double) left * left);
        emaMeanSquareR = rmsCoeff * emaMeanSquareR + oneMinusRmsCoeff * ((double) right * right);
        if (emaMeanSquareL < 1e-20) {
            emaMeanSquareL = 0.0;
        }
        if (emaMeanSquareR < 1e-20) {
            emaMeanSquareR = 0.0;
        }

        float decayedL = ballisticPeakL * peakDecayPerSample;
        float decayedR = ballisticPeakR * peakDecayPerSample;
        ballisticPeakL = absL >= decayedL ? absL : (decayedL < 1e-10f ? 0.0f : decayedL);
        ballisticPeakR = absR >= decayedR ? absR : (decayedR < 1e-10f ? 0.0f : decayedR);

        windowSumSquaresL += (double) left * left;
        windowSumSquaresR += (double) right * right;
        if (absL > windowPeakL) {
            windowPeakL = absL;
        }
        if (absR > windowPeakR) {
            windowPeakR = absR;
        }
        windowFrames++;
    }

    public StereoMeterReading ballisticReading() {
        return new StereoMeterReading(
                (float) Math.sqrt(emaMeanSquareL),
                (float) Math.sqrt(emaMeanSquareR),
                ballisticPeakL,
                ballisticPeakR
        );
    }

    public StereoMeterReading windowReading() {
        if (windowFrames <= 0L) {
            return StereoMeterReading.SILENT;
        }
        double invN = 1.0 / (double) windowFrames;
        return new StereoMeterReading(
                (float) Math.sqrt(windowSumSquaresL * invN),
                (float) Math.sqrt(windowSumSquaresR * invN),
                windowPeakL,
                windowPeakR
        );
    }

    public void resetWindow() {
        windowSumSquaresL = 0.0;
        windowSumSquaresR = 0.0;
        windowPeakL = 0.0f;
        windowPeakR = 0.0f;
        windowFrames = 0L;
    }
}
