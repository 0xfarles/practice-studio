package com.studio.fm9.sync;

import java.util.Locale;

import com.studio.events.StudioSettings;

/**
 * Immutable user configuration for {@link Fm9MusicalSyncConductor} persisted in {@link StudioSettings}.
 */
public record Fm9MusicalSyncConfig(
        boolean enabled,
        PitchSyncMode pitchMode,
        ResonatorSyncMode resonatorMode,
        SynthSyncMode synthMode,
        Register resonatorRegister,
        Register synthRegister,
        boolean resonatorSkipShortChords,
        ResonatorSyncMode multitapMode,
        ResonatorSyncMode auxMode
) {
    public enum PitchSyncMode {
        OFF("off", "Off"),
        SONG_KEY("song_key", "Song Key"),
        SMART_CHORDS("smart_chords", "Smart Chords"),
        EVERY_CHORD("every_chord", "Every Chord");

        private final String wireKey;
        private final String label;

        PitchSyncMode(String wireKey, String label) {
            this.wireKey = wireKey;
            this.label = label;
        }

        public String wireKey() {
            return wireKey;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }

        public static PitchSyncMode fromWireKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return SMART_CHORDS;
            }
            String k = raw.strip().toLowerCase(Locale.ROOT);
            for (PitchSyncMode m : values()) {
                if (m.wireKey.equals(k) || m.name().equalsIgnoreCase(k)) {
                    return m;
                }
            }
            return SMART_CHORDS;
        }
    }

    public enum ResonatorSyncMode {
        OFF("off", "Off"),
        SONG_KEY("song_key", "Song Key"),
        LIVE_CHORDS("live_chords", "Live Chords");

        private final String wireKey;
        private final String label;

        ResonatorSyncMode(String wireKey, String label) {
            this.wireKey = wireKey;
            this.label = label;
        }

        public String wireKey() {
            return wireKey;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }

        public static ResonatorSyncMode fromWireKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return LIVE_CHORDS;
            }
            String k = raw.strip().toLowerCase(Locale.ROOT);
            for (ResonatorSyncMode m : values()) {
                if (m.wireKey.equals(k) || m.name().equalsIgnoreCase(k)) {
                    return m;
                }
            }
            return LIVE_CHORDS;
        }
    }

    public enum SynthSyncMode {
        OFF("off", "Off"),
        SONG_KEY_DRONE("song_key_drone", "Song Key (R+5+8)"),
        LIVE_CHORDS_DRONE("live_chords_drone", "Live Chords (R+5+8)"),
        LIVE_CHORDS_TRIAD("live_chords_triad", "Live Chords (Triad)");

        private final String wireKey;
        private final String label;

        SynthSyncMode(String wireKey, String label) {
            this.wireKey = wireKey;
            this.label = label;
        }

        public String wireKey() {
            return wireKey;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }

        public boolean followsChords() {
            return this == LIVE_CHORDS_DRONE || this == LIVE_CHORDS_TRIAD;
        }

        public static SynthSyncMode fromWireKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return SONG_KEY_DRONE;
            }
            String k = raw.strip().toLowerCase(Locale.ROOT);
            for (SynthSyncMode m : values()) {
                if (m.wireKey.equals(k) || m.name().equalsIgnoreCase(k)) {
                    return m;
                }
            }
            return SONG_KEY_DRONE;
        }
    }

    /** Perceived base pitch octave window anchored on guitar-friendly {@code E..Eb} (12 semitones). */
    public enum Register {
        /** E2..Eb3 (MIDI 40..51, 82.4..155.6 Hz perceived). */
        LOW("low", "Low (E2)", 40),
        /** E3..Eb4 (MIDI 52..63, 164.8..311.1 Hz perceived). */
        MID("mid", "Mid (E3)", 52),
        /** E4..Eb5 (MIDI 64..75, 329.6..622.3 Hz perceived). */
        HIGH("high", "High (E4)", 64);

        private final String wireKey;
        private final String label;
        private final int baseMidiE;

        Register(String wireKey, String label, int baseMidiE) {
            this.wireKey = wireKey;
            this.label = label;
            this.baseMidiE = baseMidiE;
        }

        public String wireKey() {
            return wireKey;
        }

        public String label() {
            return label;
        }

        /** MIDI note number of E in this register window (40 = E2, 52 = E3, 64 = E4). */
        public int baseMidiE() {
            return baseMidiE;
        }

        @Override
        public String toString() {
            return label;
        }

        public static Register fromWireKey(String raw, Register fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            String k = raw.strip().toLowerCase(Locale.ROOT);
            for (Register r : values()) {
                if (r.wireKey.equals(k) || r.name().equalsIgnoreCase(k)) {
                    return r;
                }
            }
            return fallback;
        }
    }

    public Fm9MusicalSyncConfig {
        pitchMode = pitchMode == null ? PitchSyncMode.SMART_CHORDS : pitchMode;
        resonatorMode = resonatorMode == null ? ResonatorSyncMode.LIVE_CHORDS : resonatorMode;
        synthMode = synthMode == null ? SynthSyncMode.SONG_KEY_DRONE : synthMode;
        resonatorRegister = resonatorRegister == null ? Register.LOW : resonatorRegister;
        synthRegister = synthRegister == null ? Register.LOW : synthRegister;
        multitapMode = multitapMode == null ? ResonatorSyncMode.LIVE_CHORDS : multitapMode;
        auxMode = auxMode == null ? ResonatorSyncMode.LIVE_CHORDS : auxMode;
    }

    /** Backwards-compatible 7-arg constructor defaulting {@code multitapMode} &amp; {@code auxMode} to {@link ResonatorSyncMode#LIVE_CHORDS}. */
    public Fm9MusicalSyncConfig(
            boolean enabled,
            PitchSyncMode pitchMode,
            ResonatorSyncMode resonatorMode,
            SynthSyncMode synthMode,
            Register resonatorRegister,
            Register synthRegister,
            boolean resonatorSkipShortChords
    ) {
        this(enabled, pitchMode, resonatorMode, synthMode, resonatorRegister, synthRegister,
                resonatorSkipShortChords, ResonatorSyncMode.LIVE_CHORDS, ResonatorSyncMode.LIVE_CHORDS);
    }

    /** Backwards-compatible 8-arg constructor defaulting {@code auxMode} to {@link ResonatorSyncMode#LIVE_CHORDS}. */
    public Fm9MusicalSyncConfig(
            boolean enabled,
            PitchSyncMode pitchMode,
            ResonatorSyncMode resonatorMode,
            SynthSyncMode synthMode,
            Register resonatorRegister,
            Register synthRegister,
            boolean resonatorSkipShortChords,
            ResonatorSyncMode multitapMode
    ) {
        this(enabled, pitchMode, resonatorMode, synthMode, resonatorRegister, synthRegister,
                resonatorSkipShortChords, multitapMode, ResonatorSyncMode.LIVE_CHORDS);
    }

    public static Fm9MusicalSyncConfig defaults() {
        return new Fm9MusicalSyncConfig(
                StudioSettings.DEFAULT_FM9_SYNC_KEY_ENABLED,
                PitchSyncMode.SMART_CHORDS,
                ResonatorSyncMode.LIVE_CHORDS,
                SynthSyncMode.SONG_KEY_DRONE,
                Register.LOW,
                Register.LOW,
                StudioSettings.DEFAULT_FM9_RESONATOR_SKIP_SHORT_CHORDS,
                ResonatorSyncMode.LIVE_CHORDS,
                ResonatorSyncMode.LIVE_CHORDS
        );
    }

    public static Fm9MusicalSyncConfig fromSettings(StudioSettings s) {
        if (s == null) {
            return defaults();
        }
        return new Fm9MusicalSyncConfig(
                s.fm9SyncKeyEnabled(),
                PitchSyncMode.fromWireKey(s.fm9PitchSyncMode()),
                ResonatorSyncMode.fromWireKey(s.fm9ResonatorSyncMode()),
                SynthSyncMode.fromWireKey(s.fm9SynthSyncMode()),
                Register.fromWireKey(s.fm9ResonatorRegister(), Register.LOW),
                Register.fromWireKey(s.fm9SynthRegister(), Register.LOW),
                s.fm9ResonatorSkipShortChords(),
                ResonatorSyncMode.fromWireKey(s.fm9MultitapSyncMode()),
                ResonatorSyncMode.fromWireKey(s.fm9AuxSyncMode())
        );
    }

    public Fm9MusicalSyncConfig withEnabled(boolean nextEnabled) {
        return new Fm9MusicalSyncConfig(nextEnabled, pitchMode, resonatorMode, synthMode,
                resonatorRegister, synthRegister, resonatorSkipShortChords, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withPitchMode(PitchSyncMode next) {
        return new Fm9MusicalSyncConfig(enabled, next, resonatorMode, synthMode,
                resonatorRegister, synthRegister, resonatorSkipShortChords, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withResonatorMode(ResonatorSyncMode next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, next, synthMode,
                resonatorRegister, synthRegister, resonatorSkipShortChords, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withSynthMode(SynthSyncMode next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, resonatorMode, next,
                resonatorRegister, synthRegister, resonatorSkipShortChords, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withResonatorRegister(Register next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, resonatorMode, synthMode,
                next, synthRegister, resonatorSkipShortChords, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withSynthRegister(Register next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, resonatorMode, synthMode,
                resonatorRegister, next, resonatorSkipShortChords, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withResonatorSkipShortChords(boolean next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, resonatorMode, synthMode,
                resonatorRegister, synthRegister, next, multitapMode, auxMode);
    }

    public Fm9MusicalSyncConfig withMultitapMode(ResonatorSyncMode next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, resonatorMode, synthMode,
                resonatorRegister, synthRegister, resonatorSkipShortChords, next, auxMode);
    }

    public Fm9MusicalSyncConfig withAuxMode(ResonatorSyncMode next) {
        return new Fm9MusicalSyncConfig(enabled, pitchMode, resonatorMode, synthMode,
                resonatorRegister, synthRegister, resonatorSkipShortChords, multitapMode, next);
    }
}
