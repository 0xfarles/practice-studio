package com.studio.fm9.sync;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.PitchSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.Register;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.SynthSyncMode;

/**
 * Pure, stateless, zero-Swing/zero-MIDI music-theory &amp; Fractal FM9 FW 13.00 parameter math
 * for {@code PITCH}, {@code RESONATOR}, and {@code SYNTH} live musical sync.
 *
 * <p>Key FW 13.00 hardware laws encoded here:
 * <ul>
 *   <li>{@code PITCH_KEY} (pid 8) starts at {@code A = 0 .. Ab = 11}, offset +3 mod 12 from Practice Studio's
 *       {@code C = 0 .. B = 11} pitch-class representation.</li>
 *   <li>{@code PITCH_SCALE} (pid 9) exposes 16 musical modes ({@code 0..15}) plus {@code 16: CHROMATIC} and
 *       {@code 17: CUSTOM}.</li>
 *   <li>{@code RESONATOR} negative feedback ({@code FDBK1 * MASTERFDBK < 0}) shifts perceived pitch ~1 octave
 *       below {@code RESONATOR_FREQ}, so negative-feedback configs transmit {@code 2×} perceived root Hz while
 *       positive-feedback configs transmit {@code 1×}.</li>
 *   <li>{@code SYNTH_SHIFT1..3} transposes {@code SYNTH_FREQ1..3} even in {@code ENV ONLY} / {@code OFF} mode,
 *       so non-zero shifts are pre-compensated non-destructively via {@code targetHz * 2^(-shift/12)}.</li>
 * </ul>
 */
public final class Fm9MusicalMath {

    // Exact FM9 FW 13.00 PIDs
    public static final int PID_PITCH_KEY = 8;
    public static final int PID_PITCH_SCALE = 9;
    public static final int PID_RESONATOR_MODE = 0;
    public static final int PID_RESONATOR_CHORD = 1;
    public static final int PID_RESONATOR_FREQ = 3;
    public static final int PID_RESONATOR_FREQ1 = 9;
    public static final int PID_RESONATOR_FREQ2 = 10;
    public static final int PID_RESONATOR_FREQ3 = 11;
    public static final int PID_RESONATOR_FREQ4 = 12;
    public static final int PID_FILTER_COMBTIME = 14;
    public static final int PID_RINGMOD_COARSE = 0;
    public static final int PID_PEQ_FREQ1 = 0;
    public static final int PID_PEQ_FREQ2 = 1;
    public static final int PID_PEQ_FREQ3 = 2;
    public static final int PID_PEQ_FREQ4 = 3;
    public static final int PID_PEQ_FREQ5 = 4;
    public static final int PID_SYNTH_FREQ1 = 1;
    public static final int PID_SYNTH_FREQ2 = 12;
    public static final int PID_SYNTH_FREQ3 = 30;
    public static final int PID_MULTITAP_FREQ1 = 49;
    public static final int PID_MULTITAP_FREQ2 = 50;
    public static final int PID_MULTITAP_FREQ3 = 51;
    public static final int PID_MULTITAP_FREQ4 = 52;
    public static final int PID_MULTITAP_COMBTIME1 = 77;
    public static final int PID_MULTITAP_COMBTIME2 = 78;
    public static final int PID_MULTITAP_COMBTIME3 = 79;
    public static final int PID_MULTITAP_COMBTIME4 = 80;
    public static final int PID_MULTITAP_RINGFREQ1 = 87;
    public static final int PID_MULTITAP_RINGFREQ2 = 88;
    public static final int PID_MULTITAP_RINGFREQ3 = 89;
    public static final int PID_MULTITAP_RINGFREQ4 = 90;

    // Frequency range bounds from fm9_fw13_unified_catalog.json
    public static final double RESONATOR_FREQ_MIN_HZ = 50.0;
    public static final double RESONATOR_FREQ_MAX_HZ = 5000.0;
    public static final double RESONATOR_MANUAL_MIN_HZ = 100.0;
    public static final double RESONATOR_MANUAL_MAX_HZ = 10000.0;
    public static final double FILTER_COMBTIME_MIN_MS = 0.5;
    public static final double FILTER_COMBTIME_MAX_MS = 39.9;
    public static final double RINGMOD_COARSE_MIN_HZ = 2.0;
    public static final double RINGMOD_COARSE_MAX_HZ = 2000.0;
    public static final double PEQ_FREQ1_MIN_HZ = 20.0;
    public static final double PEQ_FREQ1_MAX_HZ = 2000.0;
    public static final double PEQ_FREQ234_MIN_HZ = 100.0;
    public static final double PEQ_FREQ234_MAX_HZ = 10000.0;
    public static final double PEQ_FREQ5_MIN_HZ = 200.0;
    public static final double PEQ_FREQ5_MAX_HZ = 20000.0;
    public static final double SYNTH_FREQ12_MIN_HZ = 40.0;
    public static final double SYNTH_FREQ12_MAX_HZ = 4000.0;
    public static final double SYNTH_FREQ3_MIN_HZ = 20.0;
    public static final double SYNTH_FREQ3_MAX_HZ = 20000.0;
    public static final double MULTITAP_FREQ_MIN_HZ = 100.0;
    public static final double MULTITAP_FREQ_MAX_HZ = 10000.0;
    public static final double MULTITAP_COMBTIME_MIN_MS = 0.5;
    public static final double MULTITAP_COMBTIME_MAX_MS = 39.9;
    public static final double MULTITAP_RINGFREQ_MIN_HZ = 20.0;
    public static final double MULTITAP_RINGFREQ_MAX_HZ = 2000.0;

    // PITCH_SCALE (pid 9) exact FW 13.00 ordinals (0..15 musical modes)
    public static final int SCALE_IONIAN_MAJ = 0;
    public static final int SCALE_DORIAN = 1;
    public static final int SCALE_PHRYGIAN = 2;
    public static final int SCALE_LYDIAN = 3;
    public static final int SCALE_MIXOLYDIAN = 4;
    public static final int SCALE_AEOLIAN_MIN = 5;
    public static final int SCALE_LOCRIAN = 6;
    public static final int SCALE_MEL_MINOR = 7;
    public static final int SCALE_HARM_MINOR = 8;
    public static final int SCALE_DIMINISHED = 9;
    public static final int SCALE_WHOLE_TONE = 10;
    public static final int SCALE_DOM_SEVEN = 11;
    public static final int SCALE_DIM_WHOLE = 12;
    public static final int SCALE_PENTA_MAJ = 13;
    public static final int SCALE_PENTA_MIN = 14;
    public static final int SCALE_BLUES = 15;

    // RESONATOR_CHORD (pid 1) exact FW 13.00 ordinals (0..8)
    public static final int RESO_MAJOR = 0;
    public static final int RESO_MAJOR_6 = 1;
    public static final int RESO_DOMINANT_7 = 2;
    public static final int RESO_MAJOR_7 = 3;
    public static final int RESO_MINOR = 4;
    public static final int RESO_MINOR_6 = 5;
    public static final int RESO_MINOR_7 = 6;
    public static final int RESO_DIMINISHED = 7;
    public static final int RESO_AUGMENTED = 8;

    private static final String[] PITCH_KEY_OPTIONS = {
            "A", "Bb", "B", "C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab"
    };

    private static final String[] PITCH_SCALE_OPTIONS = {
            "IONIAN MAJ", "DORIAN", "PHRYGIAN", "LYDIAN",
            "MIXOLYDIAN", "AEOLIAN MIN", "LOCRIAN", "MEL. MINOR",
            "HARM. MINOR", "DIMINISHED", "WHOLE TONE", "DOM. SEVEN",
            "DIM. WHOLE", "PENTA. MAJ", "PENTA. MIN", "BLUES"
    };

    private static final String[] PITCH_SCALE_SHORT = {
            "Maj", "Dor", "Phryg", "Lyd",
            "Mixo", "Min", "Loc", "MelM",
            "HarmM", "Dim", "WT", "Dom7",
            "Alt", "PMaj", "PMin", "Blues"
    };

    private static final int[][] SCALE_INTERVALS = {
            {0, 2, 4, 5, 7, 9, 11},          // 0: IONIAN MAJ
            {0, 2, 3, 5, 7, 9, 10},          // 1: DORIAN
            {0, 1, 3, 5, 7, 8, 10},          // 2: PHRYGIAN
            {0, 2, 4, 6, 7, 9, 11},          // 3: LYDIAN
            {0, 2, 4, 5, 7, 9, 10},          // 4: MIXOLYDIAN
            {0, 2, 3, 5, 7, 8, 10},          // 5: AEOLIAN MIN
            {0, 1, 3, 5, 6, 8, 10},          // 6: LOCRIAN
            {0, 2, 3, 5, 7, 9, 11},          // 7: MEL. MINOR
            {0, 2, 3, 5, 7, 8, 11},          // 8: HARM. MINOR
            {0, 2, 3, 5, 6, 8, 9, 11},       // 9: DIMINISHED (W-H)
            {0, 2, 4, 6, 8, 10},             // 10: WHOLE TONE
            {0, 1, 3, 4, 6, 7, 9, 10},       // 11: DOM. SEVEN (H-W)
            {0, 1, 3, 4, 6, 8, 10},          // 12: DIM. WHOLE (Altered)
            {0, 2, 4, 7, 9},                 // 13: PENTA. MAJ
            {0, 3, 5, 7, 10},                // 14: PENTA. MIN
            {0, 3, 5, 6, 7, 10}              // 15: BLUES
    };

    private static final String[] RESONATOR_CHORD_OPTIONS = {
            "MAJOR", "MAJOR 6", "DOMINANT 7", "MAJOR 7",
            "MINOR", "MINOR 6", "MINOR 7", "DIMINISHED", "AUGMENTED"
    };

    private static final Set<String> FULL_SYNC_PITCH_SUBTYPES = Set.of(
            "DUAL DIATONIC", "QUAD DIATONIC", "QUAD DIATONIC DELAY", "ARPEGGIATOR"
    );

    public record ParsedKeyMode(
            int tonicSemitoneFromC,
            String keyDisplay,
            int pitchScaleOrdinal,
            String pitchScaleOption,
            boolean inferred
    ) {
        public ParsedKeyMode {
            tonicSemitoneFromC = Math.floorMod(tonicSemitoneFromC, 12);
            pitchScaleOrdinal = Math.clamp(pitchScaleOrdinal, 0, PITCH_SCALE_OPTIONS.length - 1);
            keyDisplay = (keyDisplay == null || keyDisplay.isBlank())
                    ? pitchKeyLabel(semitoneToPitchKeyOrdinal(tonicSemitoneFromC))
                    : keyDisplay.strip();
            pitchScaleOption = PITCH_SCALE_OPTIONS[pitchScaleOrdinal];
        }

        public int pitchKeyOrdinal() {
            return semitoneToPitchKeyOrdinal(tonicSemitoneFromC);
        }

        public String shortBadge() {
            return keyDisplay + " " + PITCH_SCALE_SHORT[pitchScaleOrdinal];
        }

        public String fullLabel() {
            return keyDisplay + " " + pitchScaleOption;
        }
    }

    public record PitchTarget(
            int keyOrdinal,
            String keyLabel,
            int scaleOrdinal,
            String scaleLabel,
            boolean borrowedShift
    ) {
        public String shortLabel() {
            return keyLabel + " " + PITCH_SCALE_SHORT[Math.clamp(scaleOrdinal, 0, PITCH_SCALE_SHORT.length - 1)];
        }
    }

    public record ResonatorTarget(
            double freqHz,
            int chordOrdinal,
            String chordLabel,
            boolean fromChord
    ) {
    }

    public record SynthTarget(
            double freq1Hz,
            double freq2Hz,
            double freq3Hz,
            boolean fromChord
    ) {
    }

    /** Which 4-tap frequency/comb engine inside {@code MULTITAP} is tuned to live key/chords. */
    public enum MultitapSyncEngine {
        NONE,
        /** Tunes {@code MULTITAP_COMBTIME1..4} (ms = 1000/Hz) to 4 chord tones (delayed chordal resonator). */
        COMB_TIME,
        /** Tunes {@code MULTITAP_FREQ1..4} (Hz) bandpass taps to 4 chord tones in guitar vocal formant range. */
        BAND_FREQ,
        /** Tunes {@code MULTITAP_RINGFREQ1..4} (Hz) ring-mod oscillators to consonant Root/5th/8ve/3rd bells. */
        RING_FREQ
    }

    public record MultitapTarget(
            MultitapSyncEngine engine,
            double tap1,
            double tap2,
            double tap3,
            double tap4,
            boolean fromChord,
            String summaryLabel
    ) {
    }

    /** 4-string explicit Hz target for {@code RESONATOR} in {@code MANUAL} mode (supports all 27 chord qualities). */
    public record ResonatorManualTarget(
            double freq1Hz,
            double freq2Hz,
            double freq3Hz,
            double freq4Hz,
            boolean fromChord,
            String summaryLabel
    ) {
    }

    /** Single-string Feedback/Feedforward Comb delay-time target for ultra-low-CPU {@code FILTER} (1.5% CPU). */
    public record FilterCombTarget(
            double combTimeMs,
            double perceivedHz,
            boolean fromChord,
            String summaryLabel
    ) {
    }

    /** In-key harmonic carrier target for {@code RINGMOD} ({@code CLASSIC} or {@code SSB UPPER/LOWER}, 2% CPU). */
    public record RingModTarget(
            double coarseHz,
            double targetHz,
            boolean fromChord,
            String summaryLabel
    ) {
    }

    /** 5-band polyphonic chord-harmonic boost target for resonant {@code PEQ} (2% CPU). */
    public record PeqHarmonicTarget(
            double freq1Hz,
            double freq2Hz,
            double freq3Hz,
            double freq4Hz,
            double freq5Hz,
            boolean fromChord,
            String summaryLabel
    ) {
    }

    private Fm9MusicalMath() {
    }

    public static List<String> allPitchKeyLabels() {
        return List.of(PITCH_KEY_OPTIONS);
    }

    public static List<String> allMusicalScaleOptions() {
        return List.of(PITCH_SCALE_OPTIONS);
    }

    public static String pitchKeyLabel(int pitchKeyOrdinal) {
        return PITCH_KEY_OPTIONS[Math.floorMod(pitchKeyOrdinal, 12)];
    }

    public static String pitchScaleOption(int scaleOrdinal) {
        return PITCH_SCALE_OPTIONS[Math.clamp(scaleOrdinal, 0, PITCH_SCALE_OPTIONS.length - 1)];
    }

    public static String pitchScaleShort(int scaleOrdinal) {
        return PITCH_SCALE_SHORT[Math.clamp(scaleOrdinal, 0, PITCH_SCALE_SHORT.length - 1)];
    }

    public static String resonatorChordLabel(int chordOrdinal) {
        return RESONATOR_CHORD_OPTIONS[Math.clamp(chordOrdinal, 0, RESONATOR_CHORD_OPTIONS.length - 1)];
    }

    /** Converts Practice Studio {@code C=0..B=11} semitone to FM9 {@code PITCH_KEY} {@code A=0..Ab=11} ordinal. */
    public static int semitoneToPitchKeyOrdinal(int semitoneFromC) {
        return Math.floorMod(semitoneFromC + 3, 12);
    }

    /** Inverse of {@link #semitoneToPitchKeyOrdinal(int)}: FM9 {@code A=0..Ab=11} to {@code C=0..B=11}. */
    public static int pitchKeyOrdinalToSemitone(int pitchKeyOrdinal) {
        return Math.floorMod(pitchKeyOrdinal - 3, 12);
    }

    public static boolean isPitchSubtypeFullSync(String activeSubtype) {
        return activeSubtype != null
                && FULL_SYNC_PITCH_SUBTYPES.contains(activeSubtype.strip().toUpperCase(Locale.ROOT));
    }

    public static boolean isPitchSubtypeKeyOnly(String activeSubtype) {
        return activeSubtype != null
                && "CUSTOM SHIFTER".equalsIgnoreCase(activeSubtype.strip());
    }

    /** Parses Practice Studio key &amp; mode strings (e.g. {@code "E"} + {@code "Dorian"}, {@code "Am"}, {@code "F# minor"}). */
    public static ParsedKeyMode parseKeyAndMode(String keyLabel, String modeLabel) {
        return parseKeyAndMode(keyLabel, modeLabel, false);
    }

    public static ParsedKeyMode parseKeyAndMode(String keyLabel, String modeLabel, boolean inferred) {
        String rawKey = keyLabel == null ? "" : keyLabel.strip();
        String rawMode = modeLabel == null ? "" : modeLabel.strip();
        if (rawKey.isBlank()) {
            return null;
        }
        boolean impliedMinor = false;
        String[] parts = rawKey.split("\\s+");
        String token = parts[0];
        if (parts.length >= 2 && rawMode.isBlank()) {
            rawMode = rawKey.substring(token.length()).strip();
        }
        if (token.length() >= 2 && token.endsWith("m") && !token.endsWith("maj")) {
            impliedMinor = true;
            token = token.substring(0, token.length() - 1);
        }
        int semi = parsePitchClassFromC(token);
        if (semi < 0) {
            return null;
        }
        int scaleOrd = parseScaleOrdinal(rawMode);
        if (scaleOrd < 0) {
            scaleOrd = impliedMinor ? SCALE_AEOLIAN_MIN : SCALE_IONIAN_MAJ;
        }
        String cleanKey = pitchKeyLabel(semitoneToPitchKeyOrdinal(semi));
        return new ParsedKeyMode(semi, cleanKey, scaleOrd, PITCH_SCALE_OPTIONS[scaleOrd], inferred);
    }

    /** Infers a fallback {@link ParsedKeyMode} from an {@link ActiveChord} when track key metadata is absent. */
    public static ParsedKeyMode inferFromChord(ActiveChord chord) {
        if (chord == null) {
            return null;
        }
        int scale = chordFitScaleOrdinal(chord.quality(), false);
        String keyLbl = pitchKeyLabel(semitoneToPitchKeyOrdinal(chord.rootSemitone()));
        return new ParsedKeyMode(chord.rootSemitone(), keyLbl, scale, PITCH_SCALE_OPTIONS[scale], true);
    }

    /** Parses a pitch token ({@code "C"}, {@code "F#"}, {@code "Bb"}, {@code "E♭"}) to {@code 0=C..11=B}, or {@code -1}. */
    public static int parsePitchClassFromC(String token) {
        if (token == null || token.isBlank()) {
            return -1;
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
            return -1;
        }
        if (t.length() >= 2) {
            char acc = t.charAt(1);
            if (acc == '#') {
                base = Math.floorMod(base + 1, 12);
            } else if (acc == 'b') {
                base = Math.floorMod(base - 1, 12);
            }
        }
        return base;
    }

    /** Maps Practice Studio mode names and all 16 FM9 {@code PITCH_SCALE} names/aliases to ordinal {@code 0..15} (or {@code -1}). */
    public static int parseScaleOrdinal(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return -1;
        }
        String norm = rawMode.strip().toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .replace('-', ' ')
                .replace(".", "")
                .replaceAll("\\s+", " ");
        return switch (norm) {
            case "major", "maj", "ionian", "ionian maj" -> SCALE_IONIAN_MAJ;
            case "dorian" -> SCALE_DORIAN;
            case "phrygian" -> SCALE_PHRYGIAN;
            case "lydian" -> SCALE_LYDIAN;
            case "mixolydian", "mixo", "blues rock" -> SCALE_MIXOLYDIAN;
            case "minor", "min", "aeolian", "aeolian min", "natural minor" -> SCALE_AEOLIAN_MIN;
            case "locrian", "half diminished" -> SCALE_LOCRIAN;
            case "melodic minor", "mel minor", "jazz minor" -> SCALE_MEL_MINOR;
            case "harmonic minor", "harm minor" -> SCALE_HARM_MINOR;
            case "diminished", "whole half", "whole half diminished", "octatonic" -> SCALE_DIMINISHED;
            case "whole tone", "wholetone" -> SCALE_WHOLE_TONE;
            case "dom seven", "dominant 7", "dominant seven", "half whole", "half whole diminished" -> SCALE_DOM_SEVEN;
            case "dim whole", "diminished whole tone", "altered", "super locrian" -> SCALE_DIM_WHOLE;
            case "penta maj", "major pentatonic", "pentatonic major" -> SCALE_PENTA_MAJ;
            case "penta min", "minor pentatonic", "pentatonic minor" -> SCALE_PENTA_MIN;
            case "blues", "minor blues" -> SCALE_BLUES;
            default -> -1;
        };
    }

    public static boolean isMinorFamilyScale(int scaleOrdinal) {
        return scaleOrdinal == SCALE_AEOLIAN_MIN
                || scaleOrdinal == SCALE_DORIAN
                || scaleOrdinal == SCALE_PHRYGIAN
                || scaleOrdinal == SCALE_LOCRIAN
                || scaleOrdinal == SCALE_MEL_MINOR
                || scaleOrdinal == SCALE_HARM_MINOR
                || scaleOrdinal == SCALE_PENTA_MIN
                || scaleOrdinal == SCALE_BLUES;
    }

    public static Set<Integer> scalePitchClasses(int tonicSemitoneFromC, int scaleOrdinal) {
        int[] ivs = SCALE_INTERVALS[Math.clamp(scaleOrdinal, 0, SCALE_INTERVALS.length - 1)];
        Set<Integer> pcs = new HashSet<>(ivs.length);
        for (int iv : ivs) {
            pcs.add(Math.floorMod(tonicSemitoneFromC + iv, 12));
        }
        return pcs;
    }

    /** True when every pitch class in {@code chord} fits cleanly inside the active song key + scale. */
    public static boolean isChordDiatonicToKey(ActiveChord chord, ParsedKeyMode songKey) {
        if (chord == null || songKey == null) {
            return false;
        }
        Set<Integer> scalePcs = scalePitchClasses(songKey.tonicSemitoneFromC(), songKey.pitchScaleOrdinal());
        for (int pc : chord.chordTonePitchClasses()) {
            if (!scalePcs.contains(Math.floorMod(pc, 12))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Resolves the target {@code (PITCH_KEY, PITCH_SCALE)} for a diatonic/arpeggiator {@code PITCH} block.
     *
     * <ul>
     *   <li>{@link PitchSyncMode#SONG_KEY}: always locks to {@code songKey} (fallback: chord-inferred).</li>
     *   <li>{@link PitchSyncMode#SMART_CHORDS}: holds {@code songKey} on every diatonic chord, and shifts on
     *       borrowed/outside chords — elevating V7 of minor (e.g. {@code E7} in A minor) directly to
     *       {@code (songTonic, HARM. MINOR)}.</li>
     *   <li>{@link PitchSyncMode#EVERY_CHORD}: tracks {@code liveChord}'s root &amp; chord-fit scale on every change.</li>
     * </ul>
     */
    public static PitchTarget resolvePitchTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            PitchSyncMode mode
    ) {
        if (mode == null || mode == PitchSyncMode.OFF) {
            return null;
        }
        if (mode == PitchSyncMode.SONG_KEY) {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            return new PitchTarget(
                    effective.pitchKeyOrdinal(), effective.keyDisplay(),
                    effective.pitchScaleOrdinal(), effective.pitchScaleOption(), false);
        }

        if (mode == PitchSyncMode.EVERY_CHORD && liveChord != null) {
            boolean minorCtx = songKey != null && isMinorFamilyScale(songKey.pitchScaleOrdinal());
            int scale = chordFitScaleOrdinal(liveChord.quality(), minorCtx);
            int keyOrd = semitoneToPitchKeyOrdinal(liveChord.rootSemitone());
            return new PitchTarget(keyOrd, pitchKeyLabel(keyOrd), scale, PITCH_SCALE_OPTIONS[scale],
                    songKey != null && !isChordDiatonicToKey(liveChord, songKey));
        }

        // SMART_CHORDS (default) or EVERY_CHORD with no active chord yet
        if (songKey != null && (liveChord == null || isChordDiatonicToKey(liveChord, songKey))) {
            return new PitchTarget(
                    songKey.pitchKeyOrdinal(), songKey.keyDisplay(),
                    songKey.pitchScaleOrdinal(), songKey.pitchScaleOption(), false);
        }
        if (liveChord == null) {
            return null;
        }

        // Borrowed / outside chord resolution: detect V7 of minor -> (songTonic, HARM. MINOR)
        if (songKey != null
                && isMinorFamilyScale(songKey.pitchScaleOrdinal())
                && isDominantQuality(liveChord.quality())
                && liveChord.rootSemitone() == Math.floorMod(songKey.tonicSemitoneFromC() + 7, 12)) {
            int tonicKeyOrd = songKey.pitchKeyOrdinal();
            return new PitchTarget(
                    tonicKeyOrd, pitchKeyLabel(tonicKeyOrd),
                    SCALE_HARM_MINOR, PITCH_SCALE_OPTIONS[SCALE_HARM_MINOR], true);
        }

        boolean minorCtx = songKey != null && isMinorFamilyScale(songKey.pitchScaleOrdinal());
        int scale = chordFitScaleOrdinal(liveChord.quality(), minorCtx);
        int keyOrd = semitoneToPitchKeyOrdinal(liveChord.rootSemitone());
        return new PitchTarget(keyOrd, pitchKeyLabel(keyOrd), scale, PITCH_SCALE_OPTIONS[scale], true);
    }

    public static int chordFitScaleOrdinal(ChordQualityKind q, boolean minorKeyContext) {
        if (q == null) {
            return minorKeyContext ? SCALE_AEOLIAN_MIN : SCALE_IONIAN_MAJ;
        }
        return switch (q) {
            case MAJOR, MAJ7, MAJ9, SIXTH, ADD9, ADD11 -> SCALE_IONIAN_MAJ;
            case MINOR, MIN7, MIN9, MIN11, MINOR_SIXTH, MINOR_ADD9, MINOR_ADD11 -> SCALE_DORIAN;
            case MIN_MAJ7 -> SCALE_MEL_MINOR;
            case DOM7, DOM9, ELEVENTH, THIRTEENTH, SUS7 -> SCALE_MIXOLYDIAN;
            case DIMINISHED, DIM7 -> SCALE_DIMINISHED;
            case HALF_DIM7 -> SCALE_LOCRIAN;
            case AUGMENTED, AUG7 -> SCALE_WHOLE_TONE;
            case SUS2, SUS4, POWER -> minorKeyContext ? SCALE_PENTA_MIN : SCALE_PENTA_MAJ;
        };
    }

    private static boolean isDominantQuality(ChordQualityKind q) {
        return q == ChordQualityKind.DOM7
                || q == ChordQualityKind.DOM9
                || q == ChordQualityKind.ELEVENTH
                || q == ChordQualityKind.THIRTEENTH
                || q == ChordQualityKind.SUS7
                || q == ChordQualityKind.MAJOR;
    }

    /** Maps all 27 {@link ChordQualityKind} qualities onto FM9's 9 {@code RESONATOR_CHORD} ordinals ({@code 0..8}). */
    public static int resolveResonatorChordOrdinal(ChordQualityKind q) {
        if (q == null) {
            return RESO_MAJOR;
        }
        return switch (q) {
            case MAJOR, POWER, SUS2, SUS4, ADD9, ADD11 -> RESO_MAJOR;
            case SIXTH -> RESO_MAJOR_6;
            case DOM7, DOM9, ELEVENTH, THIRTEENTH, SUS7 -> RESO_DOMINANT_7;
            case MAJ7, MAJ9 -> RESO_MAJOR_7;
            case MINOR, MINOR_ADD9, MINOR_ADD11 -> RESO_MINOR;
            case MINOR_SIXTH -> RESO_MINOR_6;
            case MIN7, MIN9, MIN11, MIN_MAJ7 -> RESO_MINOR_7;
            case DIMINISHED, DIM7, HALF_DIM7 -> RESO_DIMINISHED;
            case AUGMENTED, AUG7 -> RESO_AUGMENTED;
        };
    }

    /** Maps a song's active {@code PITCH_SCALE} ordinal ({@code 0..15}) to a consonant tonic {@code RESONATOR_CHORD}. */
    public static int resolveResonatorTonicChordOrdinal(int pitchScaleOrdinal) {
        return switch (pitchScaleOrdinal) {
            case SCALE_IONIAN_MAJ, SCALE_LYDIAN, SCALE_PENTA_MAJ -> RESO_MAJOR;
            case SCALE_MIXOLYDIAN, SCALE_DOM_SEVEN -> RESO_DOMINANT_7;
            case SCALE_DORIAN, SCALE_PENTA_MIN, SCALE_BLUES -> RESO_MINOR_7;
            case SCALE_AEOLIAN_MIN, SCALE_PHRYGIAN, SCALE_MEL_MINOR, SCALE_HARM_MINOR -> RESO_MINOR;
            case SCALE_LOCRIAN, SCALE_DIMINISHED, SCALE_DIM_WHOLE -> RESO_DIMINISHED;
            case SCALE_WHOLE_TONE -> RESO_AUGMENTED;
            default -> RESO_MAJOR;
        };
    }

    /** Maps a pitch class ({@code 0=C..11=B}) into the guitar-centered {@code E..Eb} MIDI note in {@code register}. */
    public static int midiNoteInRegister(int semitoneFromC, Register register) {
        Register reg = register == null ? Register.LOW : register;
        int offsetFromE = Math.floorMod(semitoneFromC - 4, 12); // E = 4 -> 0 .. Eb = 3 -> 11
        return reg.baseMidiE() + offsetFromE;
    }

    /** Standard A4 = 440 Hz equal-tempered conversion. */
    public static double midiToHz(int midiNote) {
        return 440.0 * Math.pow(2.0, (midiNote - 69) / 12.0);
    }

    /**
     * Computes exact {@code RESONATOR_FREQ} (Hz) honoring the FW 13.00 negative-feedback octave law:
     * sends {@code 2×} perceived Hz when effective comb feedback is negative and {@code 1×} when positive.
     */
    public static double resolveResonatorFreqHz(
            int rootSemitoneFromC,
            Register perceivedRegister,
            boolean negativeFeedback
    ) {
        int perceivedMidi = midiNoteInRegister(rootSemitoneFromC, perceivedRegister);
        double perceivedHz = midiToHz(perceivedMidi);
        double wireHz = negativeFeedback ? (perceivedHz * 2.0) : perceivedHz;
        return Math.clamp(wireHz, RESONATOR_FREQ_MIN_HZ, RESONATOR_FREQ_MAX_HZ);
    }

    public static ResonatorTarget resolveResonatorTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig.ResonatorSyncMode mode,
            Register register,
            boolean negativeFeedback,
            boolean skipShortChords
    ) {
        if (mode == null || mode == Fm9MusicalSyncConfig.ResonatorSyncMode.OFF) {
            return null;
        }
        boolean useChord = mode == Fm9MusicalSyncConfig.ResonatorSyncMode.LIVE_CHORDS
                && liveChord != null
                && (!skipShortChords || liveChord.durationBeats() >= 2.0 || songKey == null);
        if (useChord) {
            // Always anchor on chord.rootSemitone() (not slash bass) so D/F# resonates D Major, not F# Major.
            double hz = resolveResonatorFreqHz(liveChord.rootSemitone(), register, negativeFeedback);
            int chordOrd = resolveResonatorChordOrdinal(liveChord.quality());
            return new ResonatorTarget(hz, chordOrd, resonatorChordLabel(chordOrd), true);
        }
        ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
        if (effective == null) {
            return null;
        }
        double hz = resolveResonatorFreqHz(effective.tonicSemitoneFromC(), register, negativeFeedback);
        int chordOrd = resolveResonatorTonicChordOrdinal(effective.pitchScaleOrdinal());
        return new ResonatorTarget(hz, chordOrd, resonatorChordLabel(chordOrd), false);
    }

    /**
     * Computes exact {@code SYNTH_FREQ1..3} targets (before per-voice {@code SYNTH_SHIFT} pre-compensation)
     * for {@code Root + 5th + Octave} drones and {@code Root + 3rd + 5th} live chord triad pads.
     */
    public static SynthTarget resolveSynthTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            SynthSyncMode mode,
            Register register
    ) {
        if (mode == null || mode == SynthSyncMode.OFF) {
            return null;
        }
        boolean followChord = mode.followsChords() && liveChord != null;
        int rootSemi;
        ChordQualityKind quality;
        int scaleOrd;
        if (followChord) {
            rootSemi = liveChord.rootSemitone();
            quality = liveChord.quality();
            scaleOrd = songKey != null ? songKey.pitchScaleOrdinal() : SCALE_IONIAN_MAJ;
        } else {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            rootSemi = effective.tonicSemitoneFromC();
            quality = null;
            scaleOrd = effective.pitchScaleOrdinal();
        }

        int rootMidi = midiNoteInRegister(rootSemi, register);
        int iv2;
        int iv3;
        if (mode == SynthSyncMode.LIVE_CHORDS_TRIAD && quality != null) {
            iv2 = triadMiddleInterval(quality);
            iv3 = quality == ChordQualityKind.POWER ? 12 : fifthInterval(quality, scaleOrd);
        } else {
            iv2 = fifthInterval(quality, scaleOrd);
            iv3 = 12;
        }

        double f1 = Math.clamp(midiToHz(rootMidi), SYNTH_FREQ12_MIN_HZ, SYNTH_FREQ12_MAX_HZ);
        double f2 = Math.clamp(midiToHz(rootMidi + iv2), SYNTH_FREQ12_MIN_HZ, SYNTH_FREQ12_MAX_HZ);
        double f3 = Math.clamp(midiToHz(rootMidi + iv3), SYNTH_FREQ3_MIN_HZ, SYNTH_FREQ3_MAX_HZ);
        return new SynthTarget(f1, f2, f3, followChord);
    }

    /**
     * Non-destructively pre-compensates a target Synth oscillator frequency for a non-zero
     * {@code SYNTH_SHIFT1..3} semitone offset on an existing user patch.
     */
    public static double compensateSynthShift(
            double targetHz,
            int shiftSemitones,
            double minHz,
            double maxHz
    ) {
        if (shiftSemitones == 0) {
            return Math.clamp(targetHz, minHz, maxHz);
        }
        double compensated = targetHz * Math.pow(2.0, -shiftSemitones / 12.0);
        while (compensated < minHz && compensated * 2.0 <= maxHz) {
            compensated *= 2.0;
        }
        while (compensated > maxHz && compensated * 0.5 >= minHz) {
            compensated *= 0.5;
        }
        return Math.clamp(compensated, minHz, maxHz);
    }

    /**
     * Resolves 4-tap live key/chord targets for {@code MULTITAP} tuned Comb ({@code COMBTIME1..4} ms),
     * resonant Bandpass ({@code FREQ1..4} Hz), or consonant Ring-Mod Bell ({@code RINGFREQ1..4} Hz) engines.
     */
    public static MultitapTarget resolveMultitapTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig.ResonatorSyncMode mode,
            MultitapSyncEngine engine,
            Register register,
            boolean negativeCombFeedback,
            boolean skipShortChords
    ) {
        if (mode == null || mode == Fm9MusicalSyncConfig.ResonatorSyncMode.OFF
                || engine == null || engine == MultitapSyncEngine.NONE) {
            return null;
        }
        boolean useChord = mode == Fm9MusicalSyncConfig.ResonatorSyncMode.LIVE_CHORDS
                && liveChord != null
                && (!skipShortChords || liveChord.durationBeats() >= 2.0 || songKey == null);

        int rootSemi;
        ChordQualityKind quality;
        int scaleOrd;
        String chordTag;
        if (useChord) {
            rootSemi = liveChord.rootSemitone();
            quality = liveChord.quality();
            scaleOrd = songKey != null ? songKey.pitchScaleOrdinal() : SCALE_IONIAN_MAJ;
            chordTag = liveChord.symbol();
        } else {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            rootSemi = effective.tonicSemitoneFromC();
            quality = null;
            scaleOrd = effective.pitchScaleOrdinal();
            chordTag = effective.shortBadge();
        }

        int third = quality != null ? triadMiddleInterval(quality) : scaleThirdInterval(scaleOrd);
        int fifth = fifthInterval(quality, scaleOrd);
        int fourthVoice = quality != null ? seventhOrOctaveInterval(quality) : 12;

        return switch (engine) {
            case COMB_TIME -> {
                // Comb delay ms = 1000 / Hz; guitar low register (E2..Eb3) puts taps in crisp 3–12 ms range.
                int baseMidi = midiNoteInRegister(rootSemi, register == null ? Register.LOW : register);
                int[] ivs = { 0, third, fifth, fourthVoice };
                double[] ms = new double[4];
                for (int i = 0; i < 4; i++) {
                    double hz = midiToHz(baseMidi + ivs[i]);
                    double wireHz = negativeCombFeedback ? (hz * 2.0) : hz;
                    ms[i] = Math.clamp(1000.0 / wireHz, MULTITAP_COMBTIME_MIN_MS, MULTITAP_COMBTIME_MAX_MS);
                }
                String lbl = String.format(Locale.ROOT, "%s Comb (%.1f/%.1f/%.1f/%.1f ms)",
                        chordTag, ms[0], ms[1], ms[2], ms[3]);
                yield new MultitapTarget(engine, ms[0], ms[1], ms[2], ms[3], useChord, lbl);
            }
            case BAND_FREQ -> {
                // Bandpass filter frequencies sit in guitar's vocal formant zone (E4..Eb5 = 330..622 Hz base)
                int baseMidi = midiNoteInRegister(rootSemi, Register.HIGH);
                int[] ivs = { 0, third, fifth, fourthVoice };
                double[] hz = new double[4];
                for (int i = 0; i < 4; i++) {
                    hz[i] = Math.clamp(midiToHz(baseMidi + ivs[i]), MULTITAP_FREQ_MIN_HZ, MULTITAP_FREQ_MAX_HZ);
                }
                String lbl = String.format(Locale.ROOT, "%s Band (%.0f/%.0f/%.0f/%.0f Hz)",
                        chordTag, hz[0], hz[1], hz[2], hz[3]);
                yield new MultitapTarget(engine, hz[0], hz[1], hz[2], hz[3], useChord, lbl);
            }
            case RING_FREQ -> {
                // Consonant bell intervals: Root, 5th, Octave, +10th (third + 12) in Mid register (165..660 Hz)
                int baseMidi = midiNoteInRegister(rootSemi, Register.MID);
                int[] ivs = { 0, fifth, 12, third + 12 };
                double[] hz = new double[4];
                for (int i = 0; i < 4; i++) {
                    hz[i] = Math.clamp(midiToHz(baseMidi + ivs[i]), MULTITAP_RINGFREQ_MIN_HZ, MULTITAP_RINGFREQ_MAX_HZ);
                }
                String lbl = String.format(Locale.ROOT, "%s Bells (%.0f/%.0f/%.0f/%.0f Hz)",
                        chordTag, hz[0], hz[1], hz[2], hz[3]);
                yield new MultitapTarget(engine, hz[0], hz[1], hz[2], hz[3], useChord, lbl);
            }
            case NONE -> null;
        };
    }

    /**
     * Resolves 4-voice explicit frequencies for {@code RESONATOR} in {@code MANUAL} mode
     * ({@code RESONATOR_FREQ1..4}, {@code 100..10000 Hz}) covering all 27 chord qualities
     * ({@code sus2}, {@code sus4}, {@code add9}, {@code maj9}, {@code m9}, {@code m11}, {@code m7b5}, etc.)
     * while honoring the exact FW 13.00 {@code 2×} negative-feedback octave law.
     */
    public static ResonatorManualTarget resolveResonatorManualTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig.ResonatorSyncMode mode,
            Register register,
            boolean negativeFeedback,
            boolean skipShortChords
    ) {
        if (mode == null || mode == Fm9MusicalSyncConfig.ResonatorSyncMode.OFF) {
            return null;
        }
        boolean useChord = mode == Fm9MusicalSyncConfig.ResonatorSyncMode.LIVE_CHORDS
                && liveChord != null
                && (!skipShortChords || liveChord.durationBeats() >= 2.0 || songKey == null);
        int rootSemi;
        int[] ivs;
        String chordTag;
        if (useChord) {
            rootSemi = liveChord.rootSemitone();
            ivs = richFourVoiceIntervals(liveChord.quality());
            chordTag = liveChord.symbol();
        } else {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            rootSemi = effective.tonicSemitoneFromC();
            ivs = new int[] { 0, scaleThirdInterval(effective.pitchScaleOrdinal()),
                    fifthInterval(null, effective.pitchScaleOrdinal()), 12 };
            chordTag = effective.shortBadge();
        }

        int baseMidi = midiNoteInRegister(rootSemi, register == null ? Register.LOW : register);
        double mult = negativeFeedback ? 2.0 : 1.0;
        // RESONATOR_FREQ1..4 hardware minimum is 100 Hz; if positive-feedback Low E2..G2 sits below 100 Hz,
        // lift the whole voicing cleanly by 1 octave so every interval stays true in tune.
        if (midiToHz(baseMidi) * mult < RESONATOR_MANUAL_MIN_HZ) {
            baseMidi += 12;
        }
        double[] hz = new double[4];
        for (int i = 0; i < 4; i++) {
            hz[i] = Math.clamp(midiToHz(baseMidi + ivs[i]) * mult,
                    RESONATOR_MANUAL_MIN_HZ, RESONATOR_MANUAL_MAX_HZ);
        }
        String lbl = String.format(Locale.ROOT, "%s Manual (%.0f/%.0f/%.0f/%.0f Hz%s)",
                chordTag, hz[0], hz[1], hz[2], hz[3], negativeFeedback ? " 2×" : "");
        return new ResonatorManualTarget(hz[0], hz[1], hz[2], hz[3], useChord, lbl);
    }

    /**
     * Resolves {@code FILTER_COMBTIME} ({@code 1000 / Hz}, {@code 0.5..39.9 ms}) for ultra-lightweight
     * {@code FILTER :: Feedback Comb} / {@code Feedforward Comb} (1.5% CPU tonic/chord-root resonator).
     */
    public static FilterCombTarget resolveFilterCombTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig.ResonatorSyncMode mode,
            Register register,
            boolean skipShortChords
    ) {
        if (mode == null || mode == Fm9MusicalSyncConfig.ResonatorSyncMode.OFF) {
            return null;
        }
        boolean useChord = mode == Fm9MusicalSyncConfig.ResonatorSyncMode.LIVE_CHORDS
                && liveChord != null
                && (!skipShortChords || liveChord.durationBeats() >= 2.0 || songKey == null);
        int rootSemi;
        String tag;
        if (useChord) {
            rootSemi = liveChord.rootSemitone();
            tag = liveChord.symbol();
        } else {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            rootSemi = effective.tonicSemitoneFromC();
            tag = effective.shortBadge();
        }
        int midi = midiNoteInRegister(rootSemi, register == null ? Register.LOW : register);
        double hz = midiToHz(midi);
        double ms = Math.clamp(1000.0 / hz, FILTER_COMBTIME_MIN_MS, FILTER_COMBTIME_MAX_MS);
        String lbl = String.format(Locale.ROOT, "%s Comb %.2f ms (%.0f Hz)", tag, ms, hz);
        return new FilterCombTarget(ms, hz, useChord, lbl);
    }

    /**
     * Resolves in-key harmonic carrier {@code RINGMOD_COARSE} ({@code 2..2000 Hz}) pre-compensated
     * for {@code RINGMOD_FINE} ({@code 0.25..4.0}) so ring-mod / SSB sidebands stay locked to the active chord.
     */
    public static RingModTarget resolveRingModTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig.ResonatorSyncMode mode,
            Register register,
            double fineMultiplier,
            boolean skipShortChords
    ) {
        if (mode == null || mode == Fm9MusicalSyncConfig.ResonatorSyncMode.OFF) {
            return null;
        }
        boolean useChord = mode == Fm9MusicalSyncConfig.ResonatorSyncMode.LIVE_CHORDS
                && liveChord != null
                && (!skipShortChords || liveChord.durationBeats() >= 2.0 || songKey == null);
        int rootSemi;
        String tag;
        if (useChord) {
            rootSemi = liveChord.rootSemitone();
            tag = liveChord.symbol();
        } else {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            rootSemi = effective.tonicSemitoneFromC();
            tag = effective.shortBadge();
        }
        int midi = midiNoteInRegister(rootSemi, register == null ? Register.MID : register);
        double targetHz = midiToHz(midi);
        double fine = (Double.isFinite(fineMultiplier) && fineMultiplier >= 0.25 && fineMultiplier <= 4.0)
                ? fineMultiplier : 1.0;
        double coarseHz = Math.clamp(targetHz / fine, RINGMOD_COARSE_MIN_HZ, RINGMOD_COARSE_MAX_HZ);
        String lbl = String.format(Locale.ROOT, "%s Ring %.1f Hz", tag, targetHz);
        return new RingModTarget(coarseHz, targetHz, useChord, lbl);
    }

    /**
     * Resolves 5 live chord-sculpting frequencies ({@code PEQ_FREQ1..5}) voiced specifically to
     * clear low-mid comping mud while spotlighting chord harmonics:
     * <ul>
     *   <li><b>Band 1 (Mud Carve):</b> chord root fundamental in low-mid zone ({@code E3..Eb4 = 165..311 Hz}),
     *       paired with negative gain ({@code -3.5 dB}, {@code Q = 1.2}) to separate guitar from bass/keys.</li>
     *   <li><b>Bands 2–5 (Upper-Harmonic Chime):</b> one octave higher ({@code E4..Eb6 = 330..1800 Hz}) on the
     *       2nd harmonics of {@code Root (+8ve), 3rd/sus (+8ve), 5th (+8ve), 7th/9th/2×8ve} for glassy triad clarity.</li>
     * </ul>
     */
    public static PeqHarmonicTarget resolvePeqHarmonicTarget(
            ParsedKeyMode songKey,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig.ResonatorSyncMode mode,
            boolean skipShortChords
    ) {
        if (mode == null || mode == Fm9MusicalSyncConfig.ResonatorSyncMode.OFF) {
            return null;
        }
        boolean useChord = mode == Fm9MusicalSyncConfig.ResonatorSyncMode.LIVE_CHORDS
                && liveChord != null
                && (!skipShortChords || liveChord.durationBeats() >= 2.0 || songKey == null);
        int rootSemi;
        int[] iv4;
        String tag;
        if (useChord) {
            rootSemi = liveChord.rootSemitone();
            iv4 = richFourVoiceIntervals(liveChord.quality());
            tag = liveChord.symbol();
        } else {
            ParsedKeyMode effective = songKey != null ? songKey : inferFromChord(liveChord);
            if (effective == null) {
                return null;
            }
            rootSemi = effective.tonicSemitoneFromC();
            iv4 = new int[] { 0, scaleThirdInterval(effective.pitchScaleOrdinal()),
                    fifthInterval(null, effective.pitchScaleOrdinal()), 12 };
            tag = effective.shortBadge();
        }
        int mudMidi = midiNoteInRegister(rootSemi, Register.MID); // E3..Eb4 (164.8..311.1 Hz mud zone)
        int upperBase = mudMidi + 12;                             // E4..Eb5 (329.6..622.3 Hz 2nd-harmonic chime zone)
        double f1 = Math.clamp(midiToHz(mudMidi), PEQ_FREQ1_MIN_HZ, PEQ_FREQ1_MAX_HZ);
        double f2 = Math.clamp(midiToHz(upperBase + iv4[0]), PEQ_FREQ234_MIN_HZ, PEQ_FREQ234_MAX_HZ);
        double f3 = Math.clamp(midiToHz(upperBase + iv4[1]), PEQ_FREQ234_MIN_HZ, PEQ_FREQ234_MAX_HZ);
        double f4 = Math.clamp(midiToHz(upperBase + iv4[2]), PEQ_FREQ234_MIN_HZ, PEQ_FREQ234_MAX_HZ);
        double f5 = Math.clamp(midiToHz(upperBase + iv4[3]), PEQ_FREQ5_MIN_HZ, PEQ_FREQ5_MAX_HZ);
        String lbl = String.format(Locale.ROOT, "%s Clarity PEQ (-%.0f / +%.0f,%.0f,%.0f,%.0f Hz)",
                tag, f1, f2, f3, f4, f5);
        return new PeqHarmonicTarget(f1, f2, f3, f4, f5, useChord, lbl);
    }

    /** Authentic 4-voice semitone voicing for every one of Practice Studio's 27 {@link ChordQualityKind}s. */
    public static int[] richFourVoiceIntervals(ChordQualityKind q) {
        if (q == null) {
            return new int[] { 0, 4, 7, 12 };
        }
        return switch (q) {
            case MAJOR -> new int[] { 0, 4, 7, 12 };
            case MINOR -> new int[] { 0, 3, 7, 12 };
            case POWER -> new int[] { 0, 7, 12, 19 };
            case SUS2 -> new int[] { 0, 2, 7, 12 };
            case SUS4 -> new int[] { 0, 5, 7, 12 };
            case ADD9 -> new int[] { 0, 4, 7, 14 };
            case MINOR_ADD9 -> new int[] { 0, 3, 7, 14 };
            case ADD11 -> new int[] { 0, 4, 7, 17 };
            case MINOR_ADD11 -> new int[] { 0, 3, 7, 17 };
            case SIXTH -> new int[] { 0, 4, 7, 9 };
            case MINOR_SIXTH -> new int[] { 0, 3, 7, 9 };
            case MAJ7 -> new int[] { 0, 4, 7, 11 };
            case MAJ9 -> new int[] { 0, 4, 11, 14 };
            case MIN7 -> new int[] { 0, 3, 7, 10 };
            case MIN9 -> new int[] { 0, 3, 10, 14 };
            case MIN11 -> new int[] { 0, 3, 10, 17 };
            case MIN_MAJ7 -> new int[] { 0, 3, 7, 11 };
            case DOM7 -> new int[] { 0, 4, 7, 10 };
            case DOM9 -> new int[] { 0, 4, 10, 14 };
            case ELEVENTH -> new int[] { 0, 7, 10, 17 };
            case THIRTEENTH -> new int[] { 0, 4, 10, 21 };
            case SUS7 -> new int[] { 0, 5, 7, 10 };
            case DIMINISHED -> new int[] { 0, 3, 6, 12 };
            case DIM7 -> new int[] { 0, 3, 6, 9 };
            case HALF_DIM7 -> new int[] { 0, 3, 6, 10 };
            case AUGMENTED -> new int[] { 0, 4, 8, 12 };
            case AUG7 -> new int[] { 0, 4, 8, 10 };
        };
    }

    private static int scaleThirdInterval(int scaleOrd) {
        return isMinorFamilyScale(scaleOrd) ? 3 : 4;
    }

    private static int seventhOrOctaveInterval(ChordQualityKind q) {
        return switch (q) {
            case MAJ7, MAJ9, MIN_MAJ7 -> 11;
            case DOM7, DOM9, ELEVENTH, THIRTEENTH, SUS7, MIN7, MIN9, MIN11, HALF_DIM7, AUG7 -> 10;
            case SIXTH, MINOR_SIXTH, DIM7 -> 9;
            default -> 12;
        };
    }

    private static int triadMiddleInterval(ChordQualityKind q) {
        return switch (q) {
            case MINOR, MIN7, MIN9, MIN11, MIN_MAJ7, MINOR_SIXTH, MINOR_ADD9, MINOR_ADD11,
                    DIMINISHED, DIM7, HALF_DIM7 -> 3;
            case SUS2 -> 2;
            case SUS4, SUS7 -> 5;
            case POWER -> 7;
            default -> 4;
        };
    }

    private static int fifthInterval(ChordQualityKind q, int scaleOrd) {
        if (q != null) {
            return switch (q) {
                case DIMINISHED, DIM7, HALF_DIM7 -> 6;
                case AUGMENTED, AUG7 -> 8;
                default -> 7;
            };
        }
        if (scaleOrd == SCALE_LOCRIAN || scaleOrd == SCALE_DIMINISHED) {
            return 6;
        }
        if (scaleOrd == SCALE_WHOLE_TONE) {
            return 8;
        }
        return 7;
    }
}
