package com.studio.mixer;

public record StereoMeterReading(
        float rmsLeft,
        float rmsRight,
        float peakLeft,
        float peakRight
) {
    public static final StereoMeterReading SILENT = new StereoMeterReading(0.0f, 0.0f, 0.0f, 0.0f);

    public float maxPeak() {
        return Math.max(peakLeft, peakRight);
    }

    public float combinedRms() {
        return (float) Math.sqrt(0.5 * ((double) rmsLeft * rmsLeft + (double) rmsRight * rmsRight));
    }

    public double rmsLeftDb() {
        return AudioConstants.linearToDb(rmsLeft);
    }

    public double rmsRightDb() {
        return AudioConstants.linearToDb(rmsRight);
    }

    public double combinedRmsDb() {
        return AudioConstants.linearToDb(combinedRms());
    }

    public double peakLeftDb() {
        return AudioConstants.linearToDb(peakLeft);
    }

    public double peakRightDb() {
        return AudioConstants.linearToDb(peakRight);
    }

    public double maxPeakDb() {
        return AudioConstants.linearToDb(maxPeak());
    }
}
