package com.studio.app.chords;

import java.util.Arrays;

import com.javabot.jamhunter.theory.Voicing;

/**
 * Immutable 6-string guitar voicing representation unifying outputs from:
 * <ul>
 *   <li>{@code jam-core}'s {@code TriadSolver} (closed triads across all 4 string sets,
 *       upper-structure 3–5–7 triads, {@code Sus2}/{@code Sus4} triads, and {@code R–3–7} shells)</li>
 *   <li>{@code javabot-jamhunter}'s {@code VoicingSolver} (full grips, compact grips, {@code 7sus4},
 *       {@code add11}, slash chords, and validated custom grips)</li>
 * </ul>
 *
 * <p>Per-string arrays use guitarist numbering {@code 1..6} ({@code 6 = Low E}, {@code 1 = High e};
 * index {@code 0} unused), matching {@link Voicing}.
 */
public record VoicingOption(
        int[] frets,
        String fretSignature,
        int lowFret,
        int highFret,
        double centerFret,
        int openCount,
        Category category,
        String stringSetKey,
        String badge,
        String detailNote,
        int barreFromString,
        DotRole[] dotRoles,
        String[] intervalLabels,
        String[] noteLabels,
        boolean includesSeventh,
        boolean slashMatched,
        int solverScore
) {
    public enum Category {
        SHELL("Shell", "Shells (R-3-7)"),
        UPPER_TRIAD("Upper 3-5-7", "Upper Triads (3-5-7)"),
        CORE_TRIAD("Triad", "Core Triads (R-3-5)"),
        SUS_TRIAD("Sus", "Sus (Sus2 / Sus4)"),
        FULL("Full", "Full Grips"),
        CUSTOM("Custom", "Custom");

        private final String shortLabel;
        private final String displayLabel;

        Category(String shortLabel, String displayLabel) {
            this.shortLabel = shortLabel;
            this.displayLabel = displayLabel;
        }

        public String shortLabel() {
            return shortLabel;
        }

        public String displayLabel() {
            return displayLabel;
        }
    }

    public enum DotRole {
        NONE,
        ROOT,
        GUIDE,
        SUS_COLOR,
        FIFTH
    }

    public VoicingOption {
        frets = frets.clone();
        dotRoles = dotRoles.clone();
        intervalLabels = intervalLabels.clone();
        noteLabels = noteLabels.clone();
        fretSignature = fretSignature == null ? formatFrets(frets) : fretSignature;
        stringSetKey = stringSetKey == null ? "full" : stringSetKey;
        badge = badge == null ? "" : badge;
        detailNote = detailNote == null ? "" : detailNote;
    }

    @Override
    public int[] frets() {
        return frets.clone();
    }

    @Override
    public DotRole[] dotRoles() {
        return dotRoles.clone();
    }

    @Override
    public String[] intervalLabels() {
        return intervalLabels.clone();
    }

    @Override
    public String[] noteLabels() {
        return noteLabels.clone();
    }

    public int fretOn(int string) {
        return frets[string];
    }

    public DotRole roleOn(int string) {
        return dotRoles[string];
    }

    public String intervalOn(int string) {
        return intervalLabels[string] == null ? "" : intervalLabels[string];
    }

    public String noteOn(int string) {
        return noteLabels[string] == null ? "" : noteLabels[string];
    }

    /** Neck hand position: {@code 0} when open strings anchor first position, else {@code lowFret}. */
    public int position() {
        return openCount > 0 ? 0 : lowFret;
    }

    public boolean hasBarre() {
        return barreFromString > 0;
    }

    /** Checks whether this voicing fits cleanly inside a fret-zone filter ({@code "all"}, {@code "0-4"}, {@code "5-8"}, {@code "7-12"}, {@code "9-15"}). */
    public boolean matchesFretZone(String zoneKey) {
        if (zoneKey == null || zoneKey.isBlank() || "all".equalsIgnoreCase(zoneKey)) {
            return true;
        }
        return switch (zoneKey.strip().toLowerCase()) {
            case "0-4" -> highFret <= 5;
            case "5-8" -> centerFret >= 4.0 && centerFret <= 9.0 && lowFret >= 3 && highFret <= 10;
            case "7-12" -> centerFret >= 6.5 && centerFret <= 12.5 && lowFret >= 6 && highFret <= 13;
            case "9-15" -> centerFret >= 8.5 && lowFret >= 8;
            default -> true;
        };
    }

    public static String formatFrets(int[] fretsByString) {
        StringBuilder sb = new StringBuilder();
        for (int s = 6; s >= 1; s--) {
            if (s < 6) {
                sb.append('-');
            }
            int f = fretsByString[s];
            sb.append(f == Voicing.MUTED ? "x" : String.valueOf(f));
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof VoicingOption other && Arrays.equals(frets, other.frets);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(frets);
    }
}
