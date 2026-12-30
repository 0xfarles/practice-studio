package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.studio.events.ChordQualityKind;
import com.studio.harmonic.HarmonicNoteClassifier.NoteClass;

class HarmonicNoteClassifierTest {

    @Test
    void scaleForMatchesQ41WorkedBorrowedChordExamples() {
        // G in E Mixolydian -> G Lydian: {E=4, F#=6, G=7, A=9, B=11, C#=1, D=2}
        Set<Integer> gInEMixo = HarmonicNoteClassifier.scaleFor(7, ChordQualityKind.MAJOR, PitchClass.E, MusicalMode.MIXOLYDIAN);
        assertEquals(Set.of(4, 6, 7, 9, 11, 1, 2), gInEMixo);
        assertFalse(gInEMixo.contains(0)); // C rejected
        assertFalse(gInEMixo.contains(5)); // F rejected

        // E7 in A Aeolian -> A harmonic minor: {A=9, B=11, C=0, D=2, E=4, F=5, G#=8}
        Set<Integer> e7InAAeolian = HarmonicNoteClassifier.scaleFor(4, ChordQualityKind.DOM7, PitchClass.A, MusicalMode.MINOR);
        assertEquals(Set.of(9, 11, 0, 2, 4, 5, 8), e7InAAeolian);
        assertTrue(e7InAAeolian.contains(8)); // G# present
        assertFalse(e7InAAeolian.contains(7)); // G natural replaced

        // A major in E Aeolian -> E Dorian: {E=4, F#=6, G=7, A=9, B=11, C#=1, D=2}
        Set<Integer> aInEAeolian = HarmonicNoteClassifier.scaleFor(9, ChordQualityKind.MAJOR, PitchClass.E, MusicalMode.MINOR);
        assertEquals(Set.of(4, 6, 7, 9, 11, 1, 2), aInEAeolian);

        // C in D Ionian -> C Lydian: {C=0, D=2, E=4, F#=6, G=7, A=9, B=11}
        Set<Integer> cInDIonian = HarmonicNoteClassifier.scaleFor(0, ChordQualityKind.MAJOR, PitchClass.D, MusicalMode.MAJOR);
        assertEquals(Set.of(0, 2, 4, 6, 7, 9, 11), cInDIonian);
    }

    @Test
    void classifyEnforcesChordFirstThenKeyAndAvoidFlickRules() {
        // A major in E Mixolydian: D (pc=2, rel=5) is AVOID_FLICK, not star-eligible
        NoteClass dOverA = HarmonicNoteClassifier.classify(2, 9, ChordQualityKind.MAJOR, PitchClass.E, MusicalMode.MIXOLYDIAN);
        assertEquals(NoteClass.AVOID_FLICK, dOverA);
        assertFalse(HarmonicNoteClassifier.allowsMoneyStar(dOverA));

        // A major in B Mixolydian: D (pc=2) is out of scale -> REJECT
        assertEquals(NoteClass.REJECT,
                HarmonicNoteClassifier.classify(2, 9, ChordQualityKind.MAJOR, PitchClass.B, MusicalMode.MIXOLYDIAN));

        // Em7 in E Ionian: D# (pc=3, rel=11) contradicts b7 -> REJECT
        assertEquals(NoteClass.REJECT,
                HarmonicNoteClassifier.classify(3, 4, ChordQualityKind.MIN7, PitchClass.E, MusicalMode.MAJOR));

        // E7 in A Aeolian: G# (pc=8) is CHORD_TONE, G (pc=7) is REJECT (unless bluesGrace)
        assertEquals(NoteClass.CHORD_TONE,
                HarmonicNoteClassifier.classify(8, 4, ChordQualityKind.DOM7, PitchClass.A, MusicalMode.MINOR));
        assertEquals(NoteClass.REJECT,
                HarmonicNoteClassifier.classify(7, 4, ChordQualityKind.DOM7, PitchClass.A, MusicalMode.MINOR, false));
        assertEquals(NoteClass.TENSION,
                HarmonicNoteClassifier.classify(7, 4, ChordQualityKind.DOM7, PitchClass.A, MusicalMode.MINOR, true));

        // Badd11 in C# Aeolian: E (pc=4, rel=5) is a stated chord tone -> CHORD_TONE
        assertEquals(NoteClass.CHORD_TONE,
                HarmonicNoteClassifier.classify(4, 11, ChordQualityKind.ADD11, PitchClass.CS, MusicalMode.MINOR));
    }
}
