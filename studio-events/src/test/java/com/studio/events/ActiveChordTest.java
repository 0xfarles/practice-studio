package com.studio.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ActiveChordTest {

    @Test
    void derivesChordTonesGuideTonesAndSlashBassDeterministically() {
        ActiveChord g7OverB = ActiveChord.of(7, null, ChordQualityKind.DOM7, "", 11, 5, 2, 0, 4.0);
        assertEquals("G7/B", g7OverB.symbol());
        assertEquals(List.of(7, 11, 2, 5), g7OverB.chordTonePitchClasses());
        assertEquals(List.of(11, 5), g7OverB.guideTonePitchClasses());
        assertTrue(g7OverB.containsPitchClass(5));   // F (b7)
        assertTrue(g7OverB.isGuideTone(11));         // B (3rd)
        assertTrue(g7OverB.isMoneyNote(5));          // F (Mixolydian b7)
        assertFalse(g7OverB.containsPitchClass(6));  // F# outside G7
    }
}
