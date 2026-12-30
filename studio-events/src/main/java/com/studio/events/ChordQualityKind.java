package com.studio.events;

import java.util.List;

/**
 * Canonical chord quality taxonomy shared across ChordPulse, Jam Deck, the
 * minimalist fretboard renderer, and the multimodal AI coach.
 */
public enum ChordQualityKind {
    MAJOR("", false, List.of(0, 4, 7), List.of(4)),
    MINOR("m", true, List.of(0, 3, 7), List.of(3)),
    DIMINISHED("dim", true, List.of(0, 3, 6), List.of(3, 6)),
    AUGMENTED("aug", false, List.of(0, 4, 8), List.of(4, 8)),
    SUS2("sus2", false, List.of(0, 2, 7), List.of(2)),
    SUS4("sus4", false, List.of(0, 5, 7), List.of(5)),
    POWER("5", false, List.of(0, 7), List.of(0, 7)),
    SIXTH("6", false, List.of(0, 4, 7, 9), List.of(4, 9)),
    MINOR_SIXTH("m6", true, List.of(0, 3, 7, 9), List.of(3, 9)),
    DOM7("7", false, List.of(0, 4, 7, 10), List.of(4, 10)),
    MAJ7("maj7", false, List.of(0, 4, 7, 11), List.of(4, 11)),
    MIN7("m7", true, List.of(0, 3, 7, 10), List.of(3, 10)),
    MIN_MAJ7("mMaj7", true, List.of(0, 3, 7, 11), List.of(3, 11)),
    HALF_DIM7("m7b5", true, List.of(0, 3, 6, 10), List.of(3, 6, 10)),
    DIM7("dim7", true, List.of(0, 3, 6, 9), List.of(3, 6, 9)),
    AUG7("aug7", false, List.of(0, 4, 8, 10), List.of(4, 10)),
    SUS7("7sus4", false, List.of(0, 5, 7, 10), List.of(5, 10)),
    DOM9("9", false, List.of(0, 4, 7, 10, 2), List.of(4, 10)),
    MIN9("m9", true, List.of(0, 3, 7, 10, 2), List.of(3, 10)),
    MAJ9("maj9", false, List.of(0, 4, 7, 11, 2), List.of(4, 11)),
    ADD9("add9", false, List.of(0, 4, 7, 2), List.of(4, 2)),
    MINOR_ADD9("madd9", true, List.of(0, 3, 7, 2), List.of(3, 2)),
    ADD11("add11", false, List.of(0, 4, 7, 5), List.of(4, 5)),
    MINOR_ADD11("madd11", true, List.of(0, 3, 7, 5), List.of(3, 5)),
    ELEVENTH("11", false, List.of(0, 4, 7, 10, 5), List.of(4, 10)),
    MIN11("m11", true, List.of(0, 3, 7, 10, 5), List.of(3, 10)),
    THIRTEENTH("13", false, List.of(0, 4, 7, 10, 9), List.of(4, 10));

    private final String suffix;
    private final boolean minor;
    private final List<Integer> intervals;
    private final List<Integer> guideIntervals;

    ChordQualityKind(String suffix, boolean minor, List<Integer> intervals, List<Integer> guideIntervals) {
        this.suffix = suffix;
        this.minor = minor;
        this.intervals = List.copyOf(intervals);
        this.guideIntervals = List.copyOf(guideIntervals);
    }

    public String suffix() {
        return suffix;
    }

    public boolean isMinor() {
        return minor;
    }

    /** Semitone intervals above chord root (e.g. {@code [0, 3, 7, 10]} for m7). */
    public List<Integer> intervals() {
        return intervals;
    }

    /** Primary guide-tone intervals (3rd/sus + 7th/6th) defining voice-leading color. */
    public List<Integer> guideIntervals() {
        return guideIntervals;
    }
}
