package com.studio.mixer;

/**
 * Temporary guide-reduction envelope for the <i>Give me space</i> hold gesture.
 *
 * <ul>
 *   <li>Interpolates linearly in dB (exponential in amplitude via a single {@code double} multiply per sample).</li>
 *   <li>Leaves the underlying Guide fader dB and mute state completely intact.</li>
 *   <li>Reverses continuously from the instantaneous offset on early release, re-press, or focus loss.</li>
 * </ul>
 */
public final class GiveMeSpaceEnvelope {

    private final double sampleRate;
    private double offsetDb;
    private double attackSeconds;
    private double releaseSeconds;

    private boolean held = false;
    private double currentOffsetDb = 0.0;
    private double currentLinearGain = 1.0;

    private double targetOffsetDb = 0.0;
    private double targetLinearGain = 1.0;
    private double deltaDbPerSample = 0.0;
    private double linearMultiplierPerSample = 1.0;
    private int remainingFrames = 0;

    public GiveMeSpaceEnvelope(
            double offsetDb,
            double attackSeconds,
            double releaseSeconds,
            double sampleRate
    ) {
        this.offsetDb = Math.clamp(offsetDb, -60.0, 0.0);
        this.attackSeconds = Math.max(0.001, attackSeconds);
        this.releaseSeconds = Math.max(0.001, releaseSeconds);
        this.sampleRate = sampleRate;
    }

    public void setHeld(boolean newHeld) {
        if (this.held == newHeld) {
            return;
        }
        this.held = newHeld;
        recomputeRamp();
    }

    public void updateParameters(Double newOffsetDb, Double newAttackSeconds, Double newReleaseSeconds) {
        if (newOffsetDb != null && Double.isFinite(newOffsetDb)) {
            this.offsetDb = Math.clamp(newOffsetDb, -60.0, 0.0);
        }
        if (newAttackSeconds != null && Double.isFinite(newAttackSeconds)) {
            this.attackSeconds = Math.max(0.001, newAttackSeconds);
        }
        if (newReleaseSeconds != null && Double.isFinite(newReleaseSeconds)) {
            this.releaseSeconds = Math.max(0.001, newReleaseSeconds);
        }
        recomputeRamp();
    }

    private void recomputeRamp() {
        targetOffsetDb = held ? offsetDb : 0.0;
        targetLinearGain = held ? AudioConstants.dbToLinear(offsetDb) : 1.0;

        double distanceDb = targetOffsetDb - currentOffsetDb;
        if (Math.abs(distanceDb) <= 1e-9) {
            currentOffsetDb = targetOffsetDb;
            currentLinearGain = targetLinearGain;
            deltaDbPerSample = 0.0;
            linearMultiplierPerSample = 1.0;
            remainingFrames = 0;
            return;
        }

        double fullExcursionDb = Math.max(Math.max(Math.abs(offsetDb), Math.abs(currentOffsetDb)), 1e-6);
        double fullSlopeDuration = (distanceDb < 0.0) ? attackSeconds : releaseSeconds;
        double proportionalDuration = fullSlopeDuration * (Math.abs(distanceDb) / fullExcursionDb);
        int frames = Math.max(1, (int) Math.round(proportionalDuration * sampleRate));

        remainingFrames = frames;
        deltaDbPerSample = distanceDb / (double) frames;
        linearMultiplierPerSample = Math.pow(10.0, deltaDbPerSample / 20.0);
    }

    public float nextSample() {
        if (remainingFrames > 0) {
            currentOffsetDb += deltaDbPerSample;
            currentLinearGain *= linearMultiplierPerSample;
            remainingFrames--;
            if (remainingFrames == 0) {
                currentOffsetDb = targetOffsetDb;
                currentLinearGain = targetLinearGain;
                deltaDbPerSample = 0.0;
                linearMultiplierPerSample = 1.0;
            }
        }
        return (float) currentLinearGain;
    }

    public boolean isHeld() {
        return held;
    }

    public double offsetDb() {
        return offsetDb;
    }

    public double attackSeconds() {
        return attackSeconds;
    }

    public double releaseSeconds() {
        return releaseSeconds;
    }

    public double currentOffsetDb() {
        return currentOffsetDb;
    }

    public double currentLinearGain() {
        return currentLinearGain;
    }

    public int remainingFrames() {
        return remainingFrames;
    }
}
