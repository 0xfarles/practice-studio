package com.studio.mixer;

public record MixerTelemetrySnapshot(
        StripTelemetry guitar,
        StripTelemetry guide,
        double masterTrimDb,
        boolean masterMuted,
        float masterCurrentGain,
        StereoMeterReading masterBallisticMeter,
        StereoMeterReading masterWindowMeter,
        boolean overloadLeftLatched,
        boolean overloadRightLatched,
        float maxLatchedPeakLinear,
        boolean giveMeSpaceHeld,
        double giveMeSpaceTargetOffsetDb,
        double giveMeSpaceCurrentOffsetDb,
        double giveMeSpaceAttackSeconds,
        double giveMeSpaceReleaseSeconds,
        long totalRenderedFrames
) {
    public boolean isOverloadLatched() {
        return overloadLeftLatched || overloadRightLatched;
    }

    public double maxLatchedPeakDb() {
        return AudioConstants.linearToDb(maxLatchedPeakLinear);
    }

    public double headroomMarginDb() {
        double peakDb = masterBallisticMeter.maxPeakDb();
        if (peakDb <= AudioConstants.METER_FLOOR_DB) {
            return 96.0;
        }
        return -peakDb;
    }
}
