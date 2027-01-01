package com.studio.mixer;

/**
 * Sample-accurate finite-duration linear amplitude smoother.
 *
 * <ul>
 *   <li>Callback-size invariant (advances strictly per sample).</li>
 *   <li>Snaps to exact target gain (including exact {@code 0.0f} silence on mute) when ramp finishes.</li>
 *   <li>Reverses smoothly from the instantaneous gain if retargeted mid-ramp.</li>
 * </ul>
 */
public final class SampleRampSmoother {

    private double currentGain;
    private double targetGain;
    private double stepPerSample;
    private int remainingFrames;

    public SampleRampSmoother(double initialGain) {
        this.currentGain = initialGain;
        this.targetGain = initialGain;
        this.stepPerSample = 0.0;
        this.remainingFrames = 0;
    }

    public void reset(double gain) {
        this.currentGain = gain;
        this.targetGain = gain;
        this.stepPerSample = 0.0;
        this.remainingFrames = 0;
    }

    public void setTarget(double newTarget, int rampFrames) {
        this.targetGain = newTarget;
        if (rampFrames <= 0 || Math.abs(newTarget - currentGain) <= 1e-12) {
            this.currentGain = newTarget;
            this.stepPerSample = 0.0;
            this.remainingFrames = 0;
            return;
        }
        this.remainingFrames = rampFrames;
        this.stepPerSample = (newTarget - currentGain) / (double) rampFrames;
    }

    public float nextSample() {
        if (remainingFrames > 0) {
            currentGain += stepPerSample;
            remainingFrames--;
            if (remainingFrames == 0) {
                currentGain = targetGain;
                stepPerSample = 0.0;
            }
        }
        return (float) currentGain;
    }

    public double currentGain() {
        return currentGain;
    }

    public double targetGain() {
        return targetGain;
    }

    public int remainingFrames() {
        return remainingFrames;
    }
}
