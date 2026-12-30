package com.studio.app.chords;

import java.util.Objects;

/**
 * Playable 1–2 fret hammer-on, pull-off, or contextual blues grace-note
 * embellishment anchored to an already-sounding string of a {@link VoicingOption}.
 *
 * <p>Uses guitarist string numbering {@code 1..6} ({@code 6 = Low E .. 1 = High e}),
 * matching {@link VoicingOption} and {@link StudioChordBoxPainter}.
 */
public record EmbellishmentHint(
        int string,
        int fret,
        int baseFret,
        Kind kind,
        String intervalLabel,
        String noteName,
        boolean moneyNote,
        int priority
) {
    public enum Kind {
        HAMMER_ON,
        PULL_OFF,
        BLUES_GRACE
    }

    private static final String[] STRING_NAMES = { "", "e", "B", "G", "D", "A", "E" };

    public EmbellishmentHint {
        if (string < 1 || string > 6) {
            throw new IllegalArgumentException("string must be 1..6: " + string);
        }
        if (fret < 0 || fret > 22) {
            throw new IllegalArgumentException("fret must be 0..22: " + fret);
        }
        Objects.requireNonNull(kind, "kind");
        intervalLabel = intervalLabel == null ? "" : intervalLabel.strip();
        noteName = noteName == null ? "" : noteName.strip();
    }

    public String stringName() {
        return STRING_NAMES[string];
    }

    /** Compact guitarist-readable move cue, e.g. {@code "G 4→2 (b7 ★)"} or {@code "B 3→4 (b3→3)"}. */
    public String compactCue() {
        String move = kind == Kind.BLUES_GRACE
                ? fret + "→" + baseFret
                : baseFret + "→" + fret;
        String suffix = moneyNote ? " ★" : "";
        return stringName() + " " + move + " (" + intervalLabel + suffix + ")";
    }
}
