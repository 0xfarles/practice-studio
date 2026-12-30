package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;

class RealLoopChordParserTest {

    @Test
    void parsesAllExtendedAndSlashChordsFromElevatedPocTrack() {
        // B Ionian -> B Major money note
        Integer money = RealLoopChordParser.resolveMoneyNoteSemitone("B", "Ionian");
        assertTrue(money != null);
        assertNull(RealLoopChordParser.resolveMoneyNoteSemitone("B", "Harmonic Minor"));

        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", money, 0, 0, 8);
        assertEquals(4, emaj7.rootSemitone()); // E
        assertEquals(ChordQualityKind.MAJ7, emaj7.quality());
        assertEquals("Emaj7", emaj7.symbol());
        assertEquals(List.of(4, 8, 11, 3), emaj7.chordTonePitchClasses());

        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", money, 2, 0, 4);
        assertEquals(8, gsm.rootSemitone()); // G#
        assertEquals(ChordQualityKind.MINOR, gsm.quality());

        ActiveChord fsAdd11 = RealLoopChordParser.parseChord("F#add11", money, 3, 0, 4);
        assertEquals(6, fsAdd11.rootSemitone()); // F#
        assertEquals(ChordQualityKind.ADD11, fsAdd11.quality());
        assertEquals("F#add11", fsAdd11.symbol());
        assertTrue(fsAdd11.containsPitchClass(11)); // B = 11th of F#

        ActiveChord fsOverAs = RealLoopChordParser.parseChord("F#/A#", money, 7, 0, 4);
        assertEquals(6, fsOverAs.rootSemitone()); // F#
        assertEquals(10, fsOverAs.slashBassSemitone()); // A#
        assertEquals("F#/A#", fsOverAs.symbol());

        ActiveChord bAdd11 = RealLoopChordParser.parseChord("Badd11", money, 2, 0, 8);
        assertEquals(11, bAdd11.rootSemitone()); // B
        assertEquals(ChordQualityKind.ADD11, bAdd11.quality());
        assertTrue(bAdd11.containsPitchClass(4)); // E = 11th of B

        ActiveChord gsm11 = RealLoopChordParser.parseChord("G#m11", money, 6, 0, 8);
        assertEquals(8, gsm11.rootSemitone()); // G#
        assertEquals(ChordQualityKind.MIN11, gsm11.quality());
        assertEquals("G#m11", gsm11.symbol());
    }

    @Test
    void handlesSixNineWithoutMisinterpretingSlashAsBassNote() {
        ActiveChord c69 = RealLoopChordParser.parseChord("C6/9", null, 0, 0, 4);
        assertEquals(0, c69.rootSemitone());
        assertEquals(ChordQualityKind.SIXTH, c69.quality());
        assertNull(c69.slashBassSemitone());
        assertEquals("C6/9", c69.symbol());
    }
}
