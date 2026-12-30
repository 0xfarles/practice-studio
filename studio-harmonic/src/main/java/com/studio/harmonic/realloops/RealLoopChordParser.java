package com.studio.harmonic.realloops;

import java.util.Locale;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;

/**
 * Tolerant, deterministic chord &amp; mode parser for real-world jam-track manifests
 * ({@code track.json}). Preserves verbatim display symbols (e.g. {@code F#add11},
 * {@code Badd11}, {@code G#m11}, {@code F#/A#}) while deriving canonical chord tones,
 * guide tones, slash bass, and mode money notes.
 */
public final class RealLoopChordParser {

    private RealLoopChordParser() {
    }

    /**
     * Resolves a mode name (including Greek aliases like {@code Ionian} and {@code Aeolian})
     * to a money-note semitone in {@code [0..11]}, or {@code null} when unrecognized.
     */
    public static Integer resolveMoneyNoteSemitone(String keyStr, String modeStr) {
        if (keyStr == null || keyStr.isBlank() || modeStr == null || modeStr.isBlank()) {
            return null;
        }
        PitchClass tonic;
        try {
            tonic = PitchClass.parse(keyStr.strip().replace('♯', '#').replace('♭', 'b'));
        } catch (IllegalArgumentException e) {
            return null;
        }
        MusicalMode mode = parseModeOrNull(modeStr);
        return mode == null ? null : mode.moneyNotePitch(tonic).semitone();
    }

    public static MusicalMode parseModeOrNull(String modeStr) {
        if (modeStr == null || modeStr.isBlank()) {
            return null;
        }
        String norm = modeStr.strip().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        return switch (norm) {
            case "major", "ionian", "maj" -> MusicalMode.MAJOR;
            case "minor", "natural minor", "aeolian", "min" -> MusicalMode.MINOR;
            case "dorian" -> MusicalMode.DORIAN;
            case "mixolydian", "mixo" -> MusicalMode.MIXOLYDIAN;
            case "lydian" -> MusicalMode.LYDIAN;
            case "phrygian" -> MusicalMode.PHRYGIAN;
            case "blues" -> MusicalMode.BLUES;
            case "blues rock" -> MusicalMode.BLUES_ROCK;
            default -> null;
        };
    }

    /**
     * Parses a chord symbol into a canonical {@link ActiveChord}, keeping {@code rawSymbol}
     * verbatim for glanceable display.
     */
    public static ActiveChord parseChord(
            String rawSymbol,
            Integer moneyNoteSemitone,
            int barIndex,
            double beatInBar,
            double durationBeats
    ) {
        String display = rawSymbol == null ? "" : rawSymbol.strip();
        if (display.isEmpty()) {
            throw new IllegalArgumentException("Chord symbol is blank");
        }
        String norm = display.replace('♯', '#').replace('♭', 'b');

        // Split slash bass ONLY when the trailing token after the last '/' parses as a PitchClass
        // (so "C6/9" keeps "6/9" as suffix rather than treating "9" as a bass note!).
        String main = norm;
        Integer slashSemi = null;
        int slashIdx = norm.lastIndexOf('/');
        if (slashIdx > 0 && slashIdx < norm.length() - 1) {
            String candidateBass = norm.substring(slashIdx + 1).strip();
            try {
                PitchClass bassPc = PitchClass.parse(candidateBass);
                slashSemi = bassPc.semitone();
                main = norm.substring(0, slashIdx).strip();
            } catch (IllegalArgumentException ignored) {
                // Not a bass pitch class (e.g. "6/9") — leave intact inside suffix
            }
        }

        PitchClass root = PitchClass.tryParsePrefix(main);
        if (root == null) {
            throw new IllegalArgumentException("Cannot parse chord root in '" + display + "'");
        }
        int rootLen = (main.length() >= 2 && (main.charAt(1) == '#' || main.charAt(1) == 'b')) ? 2 : 1;
        String suffix = main.substring(rootLen).strip();
        ChordQualityKind quality = classifySuffix(suffix);

        return ActiveChord.of(
                root.semitone(),
                display,
                quality,
                suffix,
                slashSemi,
                moneyNoteSemitone,
                barIndex,
                (int) Math.floor(beatInBar),
                durationBeats
        );
    }

    static ChordQualityKind classifySuffix(String rawSuffix) {
        if (rawSuffix == null || rawSuffix.isEmpty()) {
            return ChordQualityKind.MAJOR;
        }
        String s = rawSuffix.strip();
        String lower = s.toLowerCase(Locale.ROOT);

        // Exact & common major-7th / delta forms (case-sensitive check for 'M7'/'M9' first)
        if (s.startsWith("M7") || s.startsWith("M13") || s.startsWith("Δ") || lower.startsWith("maj7")
                || lower.startsWith("maj13") || lower.equals("maj")) {
            return ChordQualityKind.MAJ7;
        }
        if (s.startsWith("M9") || lower.startsWith("maj9")) {
            return ChordQualityKind.MAJ9;
        }

        // Minor-major 7th
        if (s.startsWith("mM7") || lower.startsWith("mmaj7") || lower.startsWith("minmaj7")) {
            return ChordQualityKind.MIN_MAJ7;
        }

        // Half-diminished & diminished
        if (lower.startsWith("m7b5") || lower.startsWith("m9b5") || lower.startsWith("m7-5")
                || lower.startsWith("min7b5") || s.startsWith("ø")) {
            return ChordQualityKind.HALF_DIM7;
        }
        if (lower.startsWith("dim7") || lower.equals("o7")) {
            return ChordQualityKind.DIM7;
        }
        if (lower.equals("dim") || lower.equals("o")) {
            return ChordQualityKind.DIMINISHED;
        }

        // Augmented
        if (lower.startsWith("aug7") || s.startsWith("+7") || lower.startsWith("7#5") || lower.startsWith("9#5")) {
            return ChordQualityKind.AUG7;
        }
        if (lower.equals("aug") || s.equals("+")) {
            return ChordQualityKind.AUGMENTED;
        }

        // Power chord
        if (lower.equals("5")) {
            return ChordQualityKind.POWER;
        }

        // Suspended chords
        if (lower.contains("sus")) {
            if (lower.startsWith("7sus") || lower.startsWith("9sus") || lower.startsWith("13sus")) {
                return ChordQualityKind.SUS7;
            }
            if (lower.contains("sus2")) {
                return ChordQualityKind.SUS2;
            }
            return ChordQualityKind.SUS4;
        }

        // Minor family (note: must check after maj/mmaj/m7b5)
        boolean isMinor = lower.startsWith("m") || lower.startsWith("-");
        if (isMinor) {
            String rest = lower.startsWith("min") ? lower.substring(3) : lower.substring(1);
            if (rest.isEmpty()) {
                return ChordQualityKind.MINOR;
            }
            if (rest.startsWith("add11") || rest.startsWith("add4")) {
                return ChordQualityKind.MINOR_ADD11;
            }
            if (rest.startsWith("add9") || rest.startsWith("add2") || rest.equals("2")) {
                return ChordQualityKind.MINOR_ADD9;
            }
            if (rest.startsWith("11")) {
                return ChordQualityKind.MIN11;
            }
            if (rest.startsWith("9")) {
                return ChordQualityKind.MIN9;
            }
            if (rest.startsWith("6")) {
                return ChordQualityKind.MINOR_SIXTH;
            }
            if (rest.startsWith("7") || rest.startsWith("13")) {
                return ChordQualityKind.MIN7;
            }
            return ChordQualityKind.MINOR;
        }

        // Major add / 6th / dominant / extended chords
        if (lower.startsWith("add11") || lower.startsWith("add4")) {
            return ChordQualityKind.ADD11;
        }
        if (lower.startsWith("add9") || lower.startsWith("add2") || lower.equals("2")) {
            return ChordQualityKind.ADD9;
        }
        if (lower.equals("4")) {
            return ChordQualityKind.SUS4;
        }
        if (lower.startsWith("6")) {
            return ChordQualityKind.SIXTH;
        }
        if (lower.startsWith("13")) {
            return ChordQualityKind.THIRTEENTH;
        }
        if (lower.startsWith("11")) {
            return ChordQualityKind.ELEVENTH;
        }
        if (lower.startsWith("9")) {
            return ChordQualityKind.DOM9;
        }
        if (lower.startsWith("7")) {
            return ChordQualityKind.DOM7;
        }

        // Graceful fallback for exotic color labels (never crashes manifest loading)
        return ChordQualityKind.MAJOR;
    }
}
