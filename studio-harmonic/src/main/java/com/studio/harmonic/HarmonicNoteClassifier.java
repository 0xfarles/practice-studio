package com.studio.harmonic;

import java.util.HashSet;
import java.util.Set;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.studio.events.ChordQualityKind;

/**
 * Reusable chord-first, key-second note classifier shared by chord-box
 * embellishments and the future fretboard renderer.
 *
 * <p>Classification order:
 * <ol>
 *   <li>A chord's own tone (root, third, fifth, seventh, or stated extension) is
 *       always {@link NoteClass#CHORD_TONE}, regardless of the key scale.</li>
 *   <li>A candidate that contradicts a third or seventh defined by the chord is
 *       {@link NoteClass#REJECT} (except an explicit chromatic blues grace-note
 *       {@code b3→3} against a major third).</li>
 *   <li>A half-step above the chord's root, third, or fifth is an
 *       {@link NoteClass#AVOID_FLICK} if it fits {@link #scaleFor}, else
 *       {@link NoteClass#REJECT}.</li>
 *   <li>Otherwise, if a key and mode are known, the candidate must belong to
 *       {@link #scaleFor} to be a {@link NoteClass#TENSION}.</li>
 * </ol>
 */
public final class HarmonicNoteClassifier {

    public enum NoteClass {
        CHORD_TONE,
        TENSION,
        AVOID_FLICK,
        REJECT
    }

    private HarmonicNoteClassifier() {
    }

    /** Returns {@code 4} (major 3rd), {@code 3} (minor 3rd), or {@code -1} if the chord defines no third. */
    public static int thirdInterval(ChordQualityKind quality) {
        if (quality == null) {
            return -1;
        }
        var intervals = quality.intervals();
        if (intervals.contains(4)) {
            return 4;
        }
        if (intervals.contains(3)) {
            return 3;
        }
        return -1;
    }

    /** Returns {@code 10} (minor 7th), {@code 11} (major 7th), or {@code -1} if the chord defines no 7th. */
    public static int seventhInterval(ChordQualityKind quality) {
        if (quality == null) {
            return -1;
        }
        var intervals = quality.intervals();
        if (intervals.contains(10)) {
            return 10;
        }
        if (intervals.contains(11)) {
            return 11;
        }
        return -1;
    }

    /** Returns {@code 6} (diminished 5th), {@code 8} (augmented 5th), or {@code 7} (perfect 5th). */
    public static int fifthInterval(ChordQualityKind quality) {
        if (quality == null) {
            return 7;
        }
        var intervals = quality.intervals();
        if (intervals.contains(6)) {
            return 6;
        }
        if (intervals.contains(8)) {
            return 8;
        }
        return 7;
    }

    /**
     * Classifies a candidate pitch against the active chord first, then against the
     * chord-adjusted key scale ({@link #scaleFor}).
     *
     * @param candPc            candidate pitch class {@code 0..11}
     * @param chordRootSemitone chord root pitch class {@code 0..11}
     * @param quality           chord quality
     * @param keyTonic          key tonic, or {@code null} when unknown
     * @param keyMode           key mode, or {@code null} when unknown
     * @param bluesGrace        {@code true} only for explicit chromatic {@code b3→3} blues grace candidates
     */
    public static NoteClass classify(
            int candPc,
            int chordRootSemitone,
            ChordQualityKind quality,
            PitchClass keyTonic,
            MusicalMode keyMode,
            boolean bluesGrace
    ) {
        int pc = Math.floorMod(candPc, 12);
        int root = Math.floorMod(chordRootSemitone, 12);
        int rel = Math.floorMod(pc - root, 12);

        int third = thirdInterval(quality);
        int seventh = seventhInterval(quality);
        int fifth = fifthInterval(quality);

        // 1. A chord's own tone is always allowed, whatever the key says.
        if (quality != null && quality.intervals().contains(rel)) {
            return NoteClass.CHORD_TONE;
        }

        // 2. Never contradict a tone the chord defines.
        if (third == 4 && rel == 3) {
            return bluesGrace ? NoteClass.TENSION : NoteClass.REJECT;
        }
        if (third == 3 && rel == 4) {
            return NoteClass.REJECT;
        }
        if (seventh == 10 && rel == 11) {
            return NoteClass.REJECT;
        }
        if (seventh == 11 && rel == 10) {
            return NoteClass.REJECT;
        }

        boolean hasKeyAndMode = keyTonic != null && keyMode != null;
        Set<Integer> scale = hasKeyAndMode
                ? scaleFor(root, quality, keyTonic, keyMode)
                : null;

        // 3. A half step above the chord's third, fifth, or root is an avoid note.
        int prev = Math.floorMod(rel - 1, 12);
        if (prev == 0 || prev == fifth || (third >= 0 && prev == third)) {
            return (hasKeyAndMode && !scale.contains(pc))
                    ? NoteClass.REJECT
                    : NoteClass.AVOID_FLICK;
        }

        // 4. Otherwise it must belong to the chord-patched key scale (when key+mode are known).
        if (!hasKeyAndMode) {
            return NoteClass.TENSION;
        }
        return scale.contains(pc) ? NoteClass.TENSION : NoteClass.REJECT;
    }

    /** Convenience overload for non-grace-note callers (e.g., fretboard pitch colouring). */
    public static NoteClass classify(
            int candPc,
            int chordRootSemitone,
            ChordQualityKind quality,
            PitchClass keyTonic,
            MusicalMode keyMode
    ) {
        return classify(candPc, chordRootSemitone, quality, keyTonic, keyMode, false);
    }

    /**
     * Returns the key scale pitch classes ({@code 0..11}), patched so borrowed chord tones
     * (third, seventh, root, fifth) replace their conflicting neighbours cleanly.
     */
    public static Set<Integer> scaleFor(
            int chordRootSemitone,
            ChordQualityKind quality,
            PitchClass keyTonic,
            MusicalMode keyMode
    ) {
        if (keyTonic == null || keyMode == null) {
            return Set.of();
        }
        Set<Integer> scale = new HashSet<>();
        int tonic = keyTonic.semitone();
        for (int interval : keyMode.scaleIntervals()) {
            scale.add(Math.floorMod(tonic + interval, 12));
        }

        int root = Math.floorMod(chordRootSemitone, 12);
        int third = thirdInterval(quality);
        int seventh = seventhInterval(quality);
        int fifth = fifthInterval(quality);

        if (third >= 0) {
            int thirdPc = Math.floorMod(root + third, 12);
            if (!scale.contains(thirdPc)) {
                int otherThirdPc = Math.floorMod(root + (third == 4 ? 3 : 4), 12);
                scale.remove(otherThirdPc);
                scale.add(thirdPc);
            }
        }
        if (seventh >= 0) {
            int seventhPc = Math.floorMod(root + seventh, 12);
            if (!scale.contains(seventhPc)) {
                int otherSeventhPc = Math.floorMod(root + (seventh == 10 ? 11 : 10), 12);
                scale.remove(otherSeventhPc);
                scale.add(seventhPc);
            }
        }
        if (!scale.contains(root)) {
            int rootPlus1 = Math.floorMod(root + 1, 12);
            if (scale.contains(rootPlus1)) {
                scale.remove(rootPlus1);
            } else {
                scale.remove(Math.floorMod(root - 1, 12));
            }
            scale.add(root);
        }
        int fifthPc = Math.floorMod(root + fifth, 12);
        if (!scale.contains(fifthPc)) {
            int fifthPlus1 = Math.floorMod(fifthPc + 1, 12);
            if (scale.contains(fifthPlus1)) {
                scale.remove(fifthPlus1);
            } else {
                scale.remove(Math.floorMod(fifthPc - 1, 12));
            }
            scale.add(fifthPc);
        }
        return Set.copyOf(scale);
    }

    /** Returns {@code true} only when {@code noteClass} is allowed to carry the modal ★ Money Note star. */
    public static boolean allowsMoneyStar(NoteClass noteClass) {
        return noteClass == NoteClass.CHORD_TONE || noteClass == NoteClass.TENSION;
    }
}
