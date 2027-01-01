package com.studio.mixer;

/**
 * Lock-free musical clock state passed to per-bus DSP processors for beat-locked effects
 * and BPM-aware ramps (Milestones 5 &amp; 6).
 */
public record MusicalClockSnapshot(
        double beat,
        double bpm,
        boolean active
) {
    public static final MusicalClockSnapshot INACTIVE = new MusicalClockSnapshot(0.0, 120.0, false);
}
