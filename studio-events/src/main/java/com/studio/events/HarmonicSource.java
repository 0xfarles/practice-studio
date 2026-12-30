package com.studio.events;

/** Identifies which subsystem produced the current active harmonic stream. */
public enum HarmonicSource {
    /** AI-generated progression compiled to .cps and played via ChordPulse. */
    CHORDPULSE_LLM,
    /** Jam Deck corpus/mutated vamp exported to .cps and played via ChordPulse. */
    CHORDPULSE_JAMDECK,
    /** Manual step-through inside Jam Deck without ChordPulse playback. */
    JAMDECK_MANUAL,
    /** Real demixed 48 kHz studio WAV/FLAC section looper with bar-synced chords. */
    REAL_STEM_LOOPER,
    /** No active harmonic progression loaded. */
    NONE
}
