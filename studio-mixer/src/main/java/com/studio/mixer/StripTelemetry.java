package com.studio.mixer;

public record StripTelemetry(
        int busIndex,
        String busId,
        long activeSourceId,
        boolean liveStreamMode,
        int liveRingAvailableFrames,
        int frameCount,
        int playheadFrame,
        boolean playing,
        boolean looping,
        double trimDb,
        boolean muted,
        boolean soloed,
        boolean targetedByGiveMeSpace,
        float currentEffectiveGain,
        StereoMeterReading ballisticMeter,
        StereoMeterReading windowMeter,
        double monitorTrimDb,
        boolean monitorMuted,
        float monitorEffectiveGain,
        StereoMeterReading monitorBallisticMeter,
        StereoMeterReading monitorWindowMeter
) {
    public static final StripTelemetry INITIAL = new StripTelemetry(
            0, "guitar", 0L, false, 0, 0, 0, false, true,
            0.0, false, false, false, 1.0f,
            StereoMeterReading.SILENT, StereoMeterReading.SILENT,
            0.0, true, 0.0f,
            StereoMeterReading.SILENT, StereoMeterReading.SILENT
    );
}
