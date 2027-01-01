package com.studio.mixer;

public record StripTelemetry(
        long activeSourceId,
        boolean liveStreamMode,
        int liveRingAvailableFrames,
        int frameCount,
        int playheadFrame,
        boolean playing,
        boolean looping,
        double trimDb,
        boolean muted,
        float currentEffectiveGain,
        StereoMeterReading ballisticMeter,
        StereoMeterReading windowMeter
) {
    public static final StripTelemetry INITIAL = new StripTelemetry(
            0L, false, 0, 0, 0, false, true, 0.0, false, 1.0f,
            StereoMeterReading.SILENT, StereoMeterReading.SILENT
    );
}
