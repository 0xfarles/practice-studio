package com.studio.harmonic.fretboard;

import java.util.Arrays;

/**
 * Pure-Java 6-string guitar voicing projection passed from {@code studio-app}'s
 * {@code VoicingOption} into {@link FretboardOverlaySolver} without introducing a
 * reverse module dependency on {@code studio-app}.
 *
 * <p>Uses guitarist string numbering {@code 1..6} ({@code 1 = High e .. 6 = Low E};
 * index {@code 0} unused), matching {@code VoicingOption} and {@code StudioChordBoxPainter}.
 */
public record FretboardVoicingShape(
        int[] fretsByString,
        String fretSignature,
        int lowFret,
        int highFret,
        double centerFret,
        int openCount
) {
    public static final int MUTED = -1;

    public FretboardVoicingShape {
        int[] copy = new int[7];
        Arrays.fill(copy, MUTED);
        if (fretsByString != null) {
            int limit = Math.min(copy.length, fretsByString.length);
            System.arraycopy(fretsByString, 0, copy, 0, limit);
        }
        copy[0] = MUTED;
        fretsByString = copy;
        fretSignature = (fretSignature == null || fretSignature.isBlank())
                ? formatSignature(copy)
                : fretSignature.strip();
    }

    @Override
    public int[] fretsByString() {
        return fretsByString.clone();
    }

    public int fretOn(int string) {
        if (string < 1 || string > 6) {
            return MUTED;
        }
        return fretsByString[string];
    }

    public boolean contains(int string, int fret) {
        return fret >= 0 && fretOn(string) == fret;
    }

    /** Convenience factory computing bounds, center, open count, and signature from a 7-slot fret array. */
    public static FretboardVoicingShape ofFrets(int[] fretsByString) {
        int[] normalized = new int[7];
        Arrays.fill(normalized, MUTED);
        if (fretsByString != null) {
            int limit = Math.min(normalized.length, fretsByString.length);
            System.arraycopy(fretsByString, 0, normalized, 0, limit);
        }
        normalized[0] = MUTED;

        int low = Integer.MAX_VALUE;
        int high = 0;
        int open = 0;
        int sounding = 0;
        double sum = 0.0;
        for (int s = 1; s <= 6; s++) {
            int f = normalized[s];
            if (f == MUTED) {
                continue;
            }
            sounding++;
            sum += f;
            if (f == 0) {
                open++;
            } else {
                low = Math.min(low, f);
                high = Math.max(high, f);
            }
        }
        int safeLow = low == Integer.MAX_VALUE ? 0 : low;
        double center = sounding == 0 ? 0.0 : sum / sounding;
        return new FretboardVoicingShape(normalized, formatSignature(normalized), safeLow, high, center, open);
    }

    public static String formatSignature(int[] frets) {
        StringBuilder sb = new StringBuilder();
        for (int s = 6; s >= 1; s--) {
            if (s < 6) {
                sb.append('-');
            }
            int f = (frets != null && s < frets.length) ? frets[s] : MUTED;
            sb.append(f < 0 ? "x" : String.valueOf(f));
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof FretboardVoicingShape other
                && Arrays.equals(fretsByString, other.fretsByString);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(fretsByString);
    }
}
