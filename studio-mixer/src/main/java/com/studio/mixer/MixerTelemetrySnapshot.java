package com.studio.mixer;

import java.util.List;

public record MixerTelemetrySnapshot(
        List<StripTelemetry> buses,
        double masterTrimDb,
        boolean masterMuted,
        float masterCurrentGain,
        StereoMeterReading masterBallisticMeter,
        StereoMeterReading masterWindowMeter,
        boolean overloadLeftLatched,
        boolean overloadRightLatched,
        float maxLatchedPeakLinear,
        double monitorMasterTrimDb,
        boolean monitorMasterMuted,
        float monitorMasterCurrentGain,
        StereoMeterReading monitorMasterBallisticMeter,
        StereoMeterReading monitorMasterWindowMeter,
        boolean monitorOverloadLatched,
        boolean giveMeSpaceHeld,
        GiveMeSpaceTarget giveMeSpaceTarget,
        long giveMeSpaceTargetBusMask,
        double giveMeSpaceTargetOffsetDb,
        double giveMeSpaceCurrentOffsetDb,
        double giveMeSpaceAttackSeconds,
        double giveMeSpaceReleaseSeconds,
        MusicalClockSnapshot musicalClock,
        long totalRenderedFrames
) {
    public StripTelemetry bus(int index) {
        return (index >= 0 && index < buses.size()) ? buses.get(index) : StripTelemetry.INITIAL;
    }

    public StripTelemetry bus(BusId id) {
        return bus(id.index());
    }

    /** Backwards-compatible alias for Bus 0 ({@link BusId#GUITAR}). */
    public StripTelemetry guitar() {
        return bus(0);
    }

    /** Backwards-compatible alias for Bus 1 ({@link BusId#PAD} / legacy Guide). */
    public StripTelemetry guide() {
        return bus(1);
    }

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
