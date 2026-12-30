package com.studio.events;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Canonical harmonic ground-truth chord emitted across the studio bus.
 *
 * <p>All pitch classes are normalized semitones from C ({@code 0 = C .. 11 = B})
 * so every downstream consumer (minimalist fretboard, Fishman hit grader,
 * DSP sour-note pre-checker, AI coach manifest) shares exact deterministic math.
 */
public record ActiveChord(
        int rootSemitone,
        String symbol,
        ChordQualityKind quality,
        String extensions,
        List<Integer> chordTonePitchClasses,
        List<Integer> guideTonePitchClasses,
        Integer slashBassSemitone,
        Integer moneyNoteSemitone,
        int barIndex,
        int beatInBar,
        double durationBeats
) {
    private static final String[] SHARP_NAMES = {
            "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };

    public ActiveChord {
        rootSemitone = Math.floorMod(rootSemitone, 12);
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(quality, "quality");
        extensions = extensions == null ? "" : extensions;
        chordTonePitchClasses = List.copyOf(Objects.requireNonNull(chordTonePitchClasses, "chordTonePitchClasses"));
        guideTonePitchClasses = List.copyOf(Objects.requireNonNull(guideTonePitchClasses, "guideTonePitchClasses"));
        if (slashBassSemitone != null) {
            slashBassSemitone = Math.floorMod(slashBassSemitone, 12);
        }
        if (moneyNoteSemitone != null) {
            moneyNoteSemitone = Math.floorMod(moneyNoteSemitone, 12);
        }
        if (barIndex < 0) {
            throw new IllegalArgumentException("barIndex must be >= 0: " + barIndex);
        }
        if (beatInBar < 0) {
            throw new IllegalArgumentException("beatInBar must be >= 0: " + beatInBar);
        }
        if (!(durationBeats > 0.0)) {
            throw new IllegalArgumentException("durationBeats must be > 0: " + durationBeats);
        }
    }

    /** Builds a canonical chord deriving chord tones and guide tones deterministically from root + quality. */
    public static ActiveChord of(
            int rootSemitone,
            String symbol,
            ChordQualityKind quality,
            String extensions,
            Integer slashBassSemitone,
            Integer moneyNoteSemitone,
            int barIndex,
            int beatInBar,
            double durationBeats
    ) {
        int root = Math.floorMod(rootSemitone, 12);
        Set<Integer> tones = new LinkedHashSet<>();
        for (int iv : quality.intervals()) {
            tones.add(Math.floorMod(root + iv, 12));
        }
        if (slashBassSemitone != null) {
            tones.add(Math.floorMod(slashBassSemitone, 12));
        }
        Set<Integer> guides = new LinkedHashSet<>();
        for (int iv : quality.guideIntervals()) {
            guides.add(Math.floorMod(root + iv, 12));
        }
        String resolvedSymbol = (symbol == null || symbol.isBlank())
                ? formatSymbol(root, quality, slashBassSemitone)
                : symbol.trim();
        return new ActiveChord(
                root,
                resolvedSymbol,
                quality,
                extensions,
                new ArrayList<>(tones),
                new ArrayList<>(guides),
                slashBassSemitone,
                moneyNoteSemitone,
                barIndex,
                beatInBar,
                durationBeats
        );
    }

    public boolean containsPitchClass(int semitone) {
        return chordTonePitchClasses.contains(Math.floorMod(semitone, 12));
    }

    public boolean isGuideTone(int semitone) {
        return guideTonePitchClasses.contains(Math.floorMod(semitone, 12));
    }

    public boolean isMoneyNote(int semitone) {
        return moneyNoteSemitone != null && moneyNoteSemitone == Math.floorMod(semitone, 12);
    }

    public static String pitchName(int semitone) {
        return SHARP_NAMES[Math.floorMod(semitone, 12)];
    }

    public static String formatSymbol(int rootSemitone, ChordQualityKind quality, Integer slashBass) {
        StringBuilder sb = new StringBuilder(pitchName(rootSemitone));
        sb.append(quality.suffix());
        if (slashBass != null && Math.floorMod(slashBass, 12) != Math.floorMod(rootSemitone, 12)) {
            sb.append('/').append(pitchName(slashBass));
        }
        return sb.toString();
    }
}
