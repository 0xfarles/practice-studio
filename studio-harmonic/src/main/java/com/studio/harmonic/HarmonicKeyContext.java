package com.studio.harmonic;

import java.util.Locale;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;

/**
 * Canonical harmonic key, mode, and optional modal "money note" context shared by
 * chord-box embellishment filtering ({@code Chords} tab) and live fretboard scale
 * overlays ({@code Fretboard} tab).
 *
 * <p>Unlike {@link MusicalMode#fromCorpusKey(String)} (which defaults unknown labels to
 * Mixolydian), {@link #parse(String, String, Integer)} maps all standard mode aliases
 * ({@code Ionian}, {@code Aeolian}, {@code Natural Minor}, etc.) explicitly and leaves
 * unknown/blank labels as {@code null} for safe chord-intrinsic fallback.
 */
public record HarmonicKeyContext(
        PitchClass tonic,
        MusicalMode mode,
        Integer moneyNoteSemitone
) {
    public static final HarmonicKeyContext NONE = new HarmonicKeyContext(null, null, null);

    public HarmonicKeyContext {
        if (moneyNoteSemitone != null) {
            moneyNoteSemitone = Math.floorMod(moneyNoteSemitone, 12);
        } else if (tonic != null && mode != null) {
            moneyNoteSemitone = mode.moneyNotePitch(tonic).semitone();
        }
    }

    public boolean hasKeyAndMode() {
        return tonic != null && mode != null;
    }

    public boolean isMajorFamily() {
        return mode == MusicalMode.MAJOR
                || mode == MusicalMode.MIXOLYDIAN
                || mode == MusicalMode.LYDIAN
                || mode == MusicalMode.BLUES_ROCK;
    }

    public boolean isMinorFamily() {
        return mode == MusicalMode.MINOR
                || mode == MusicalMode.DORIAN
                || mode == MusicalMode.PHRYGIAN
                || mode == MusicalMode.BLUES;
    }

    public boolean isBluesOrMixolydian() {
        return mode == MusicalMode.BLUES
                || mode == MusicalMode.BLUES_ROCK
                || mode == MusicalMode.MIXOLYDIAN;
    }

    public boolean isPureBlues() {
        return mode == MusicalMode.BLUES || mode == MusicalMode.BLUES_ROCK;
    }

    public boolean isMoneyNote(int pitchClassSemitone) {
        return moneyNoteSemitone != null && moneyNoteSemitone == Math.floorMod(pitchClassSemitone, 12);
    }

    public String displayLabel() {
        if (!hasKeyAndMode()) {
            return "";
        }
        return tonic.keyDisplayName() + " " + mode.displayName();
    }

    public String cacheKey() {
        String t = tonic == null ? "-" : String.valueOf(tonic.semitone());
        String m = mode == null ? "-" : mode.name();
        String mn = moneyNoteSemitone == null ? "-" : String.valueOf(moneyNoteSemitone);
        return t + ":" + m + ":" + mn;
    }

    /** Parses section key &amp; mode strings from Real Loops, ChordPulse, or Jam Deck. */
    public static HarmonicKeyContext parse(String keyLabel, String modeLabel, Integer fallbackMoneyNote) {
        String rawKey = keyLabel == null ? "" : keyLabel.strip();
        String rawMode = modeLabel == null ? "" : modeLabel.strip();

        boolean impliedMinorFromKey = false;
        PitchClass tonic = null;
        if (!rawKey.isBlank()) {
            // Handle forms like "E", "F#", "Bb", "Am", "C# minor", "G Dorian"
            String[] parts = rawKey.split("\\s+");
            String token = parts[0];
            if (parts.length >= 2 && rawMode.isBlank()) {
                rawMode = rawKey.substring(token.length()).strip();
            }
            if (token.length() >= 2 && token.endsWith("m") && !token.endsWith("maj")) {
                impliedMinorFromKey = true;
                token = token.substring(0, token.length() - 1);
            }
            tonic = parsePitchClass(token);
        }

        MusicalMode mode = parseModeAlias(rawMode);
        if (mode == null && impliedMinorFromKey) {
            mode = MusicalMode.MINOR;
        }

        Integer effectiveMoney = fallbackMoneyNote;
        if (effectiveMoney == null && tonic != null && mode != null) {
            effectiveMoney = mode.moneyNotePitch(tonic).semitone();
        }
        return new HarmonicKeyContext(tonic, mode, effectiveMoney);
    }

    public static PitchClass parsePitchClass(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String t = token.strip().replace('♯', '#').replace('♭', 'b');
        char letter = Character.toUpperCase(t.charAt(0));
        int base = switch (letter) {
            case 'C' -> 0;
            case 'D' -> 2;
            case 'E' -> 4;
            case 'F' -> 5;
            case 'G' -> 7;
            case 'A' -> 9;
            case 'B' -> 11;
            default -> -1;
        };
        if (base < 0) {
            return null;
        }
        if (t.length() >= 2) {
            char acc = t.charAt(1);
            if (acc == '#') {
                base = Math.floorMod(base + 1, 12);
            } else if (acc == 'b') {
                base = Math.floorMod(base - 1, 12);
            }
        }
        return PitchClass.fromSemitone(base);
    }

    public static MusicalMode parseModeAlias(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return null;
        }
        String norm = rawMode.strip().toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .replace('-', ' ')
                .replaceAll("\\s+", " ");
        return switch (norm) {
            case "major", "maj", "ionian" -> MusicalMode.MAJOR;
            case "minor", "min", "aeolian", "natural minor" -> MusicalMode.MINOR;
            case "dorian" -> MusicalMode.DORIAN;
            case "mixolydian", "mixo" -> MusicalMode.MIXOLYDIAN;
            case "lydian" -> MusicalMode.LYDIAN;
            case "phrygian" -> MusicalMode.PHRYGIAN;
            case "blues" -> MusicalMode.BLUES;
            case "blues rock" -> MusicalMode.BLUES_ROCK;
            default -> null;
        };
    }
}
