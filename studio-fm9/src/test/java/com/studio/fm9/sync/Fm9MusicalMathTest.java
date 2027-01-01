package com.studio.fm9.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalMath.PitchTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ResonatorTarget;
import com.studio.fm9.sync.Fm9MusicalMath.SynthTarget;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.PitchSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.Register;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.ResonatorSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.SynthSyncMode;

class Fm9MusicalMathTest {

    @Test
    void pitchKeyOrdinalMapsAllTwelveChromaticRootsWithAZeroAndCThree() {
        assertEquals(0, Fm9MusicalMath.semitoneToPitchKeyOrdinal(9));   // A -> 0
        assertEquals(1, Fm9MusicalMath.semitoneToPitchKeyOrdinal(10));  // Bb -> 1
        assertEquals(2, Fm9MusicalMath.semitoneToPitchKeyOrdinal(11));  // B -> 2
        assertEquals(3, Fm9MusicalMath.semitoneToPitchKeyOrdinal(0));   // C -> 3
        assertEquals(4, Fm9MusicalMath.semitoneToPitchKeyOrdinal(1));   // Db -> 4
        assertEquals(5, Fm9MusicalMath.semitoneToPitchKeyOrdinal(2));   // D -> 5
        assertEquals(6, Fm9MusicalMath.semitoneToPitchKeyOrdinal(3));   // Eb -> 6
        assertEquals(7, Fm9MusicalMath.semitoneToPitchKeyOrdinal(4));   // E -> 7
        assertEquals(8, Fm9MusicalMath.semitoneToPitchKeyOrdinal(5));   // F -> 8
        assertEquals(9, Fm9MusicalMath.semitoneToPitchKeyOrdinal(6));   // Gb -> 9
        assertEquals(10, Fm9MusicalMath.semitoneToPitchKeyOrdinal(7));  // G -> 10
        assertEquals(11, Fm9MusicalMath.semitoneToPitchKeyOrdinal(8));  // Ab -> 11

        for (int semi = 0; semi < 12; semi++) {
            int ord = Fm9MusicalMath.semitoneToPitchKeyOrdinal(semi);
            assertEquals(semi, Fm9MusicalMath.pitchKeyOrdinalToSemitone(ord));
        }
    }

    @Test
    void parsesAllSixteenModesAndShorthandKeyFormats() {
        ParsedKeyMode eDor = Fm9MusicalMath.parseKeyAndMode("E", "Dorian");
        assertNotNull(eDor);
        assertEquals(7, eDor.pitchKeyOrdinal());
        assertEquals(Fm9MusicalMath.SCALE_DORIAN, eDor.pitchScaleOrdinal());
        assertEquals("E Dor", eDor.shortBadge());

        ParsedKeyMode amShort = Fm9MusicalMath.parseKeyAndMode("Am", "");
        assertNotNull(amShort);
        assertEquals(0, amShort.pitchKeyOrdinal());
        assertEquals(Fm9MusicalMath.SCALE_AEOLIAN_MIN, amShort.pitchScaleOrdinal());

        ParsedKeyMode fSharpHarm = Fm9MusicalMath.parseKeyAndMode("F♯", "Harmonic Minor");
        assertNotNull(fSharpHarm);
        assertEquals(9, fSharpHarm.pitchKeyOrdinal());
        assertEquals(Fm9MusicalMath.SCALE_HARM_MINOR, fSharpHarm.pitchScaleOrdinal());

        assertEquals(Fm9MusicalMath.SCALE_MIXOLYDIAN, Fm9MusicalMath.parseScaleOrdinal("Blues Rock"));
        assertEquals(Fm9MusicalMath.SCALE_DIM_WHOLE, Fm9MusicalMath.parseScaleOrdinal("Altered"));
        assertEquals(Fm9MusicalMath.SCALE_DOM_SEVEN, Fm9MusicalMath.parseScaleOrdinal("Half-Whole Diminished"));
        assertEquals(Fm9MusicalMath.SCALE_BLUES, Fm9MusicalMath.parseScaleOrdinal("Blues"));
        assertEquals(16, Fm9MusicalMath.allMusicalScaleOptions().size());
    }

    @Test
    void smartChordsHoldsDiatonicAndShiftsBorrowedIncludingV7ToHarmonicMinor() {
        ParsedKeyMode aMinor = Fm9MusicalMath.parseKeyAndMode("A", "Minor");
        // Diatonic Dm7 in A minor -> holds A AEOLIAN MIN
        ActiveChord dm7 = ActiveChord.of(2, "Dm7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
        PitchTarget onDm7 = Fm9MusicalMath.resolvePitchTarget(aMinor, dm7, PitchSyncMode.SMART_CHORDS);
        assertNotNull(onDm7);
        assertFalse(onDm7.borrowedShift());
        assertEquals(0, onDm7.keyOrdinal());
        assertEquals(Fm9MusicalMath.SCALE_AEOLIAN_MIN, onDm7.scaleOrdinal());

        // Borrowed V7 (E7) in A minor -> shifts to A HARM. MINOR!
        ActiveChord e7 = ActiveChord.of(4, "E7", ChordQualityKind.DOM7, "", null, null, 1, 0, 4.0);
        PitchTarget onE7 = Fm9MusicalMath.resolvePitchTarget(aMinor, e7, PitchSyncMode.SMART_CHORDS);
        assertNotNull(onE7);
        assertTrue(onE7.borrowedShift());
        assertEquals(0, onE7.keyOrdinal());
        assertEquals(Fm9MusicalMath.SCALE_HARM_MINOR, onE7.scaleOrdinal());

        // Borrowed bVII (Bb Major) in C Major -> shifts to Bb IONIAN MAJ
        ParsedKeyMode cMajor = Fm9MusicalMath.parseKeyAndMode("C", "Major");
        ActiveChord bb = ActiveChord.of(10, "Bb", ChordQualityKind.MAJOR, "", null, null, 2, 0, 4.0);
        PitchTarget onBb = Fm9MusicalMath.resolvePitchTarget(cMajor, bb, PitchSyncMode.SMART_CHORDS);
        assertNotNull(onBb);
        assertTrue(onBb.borrowedShift());
        assertEquals(1, onBb.keyOrdinal());
        assertEquals(Fm9MusicalMath.SCALE_IONIAN_MAJ, onBb.scaleOrdinal());

        // EVERY_CHORD tracks root even on diatonic Dm7
        PitchTarget everyDm7 = Fm9MusicalMath.resolvePitchTarget(aMinor, dm7, PitchSyncMode.EVERY_CHORD);
        assertEquals(5, everyDm7.keyOrdinal()); // D -> 5
        assertEquals(Fm9MusicalMath.SCALE_DORIAN, everyDm7.scaleOrdinal());
    }

    @Test
    void resonatorMapsAll27QualitiesHonorsFeedbackPolarityAndSkipsShortChords() {
        for (ChordQualityKind q : ChordQualityKind.values()) {
            int ord = Fm9MusicalMath.resolveResonatorChordOrdinal(q);
            assertTrue(ord >= 0 && ord <= 8, "Out-of-range RESONATOR_CHORD for " + q);
        }

        // Negative feedback (-78%) sends 2x perceived Hz; positive feedback (+70%) sends 1x perceived Hz
        assertEquals(220.0, Fm9MusicalMath.resolveResonatorFreqHz(9, Register.LOW, true), 0.05);  // A2 perceived -> 220 Hz
        assertEquals(110.0, Fm9MusicalMath.resolveResonatorFreqHz(9, Register.LOW, false), 0.05); // A2 perceived -> 110 Hz
        assertEquals(164.81, Fm9MusicalMath.resolveResonatorFreqHz(4, Register.LOW, true), 0.05); // E2 perceived -> 164.81 Hz

        // Slash chord D/F# uses root D (2), NOT slash bass F# (6)
        ParsedKeyMode gMaj = Fm9MusicalMath.parseKeyAndMode("G", "Major");
        ActiveChord dOverFs = ActiveChord.of(2, "D/F#", ChordQualityKind.MAJOR, "", 6, null, 0, 0, 4.0);
        ResonatorTarget rt = Fm9MusicalMath.resolveResonatorTarget(
                gMaj, dOverFs, ResonatorSyncMode.LIVE_CHORDS, Register.LOW, true, true);
        assertNotNull(rt);
        assertEquals(Fm9MusicalMath.RESO_MAJOR, rt.chordOrdinal());
        assertEquals(293.66, rt.freqHz(), 0.1); // D4 = 2 * D3 (146.83 Hz)

        // Rapid-chord guard: < 2.0 beats falls back to Song Key tonic
        ActiveChord quickAm7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "", null, null, 0, 1, 1.0);
        ResonatorTarget guarded = Fm9MusicalMath.resolveResonatorTarget(
                gMaj, quickAm7, ResonatorSyncMode.LIVE_CHORDS, Register.LOW, true, true);
        assertNotNull(guarded);
        assertFalse(guarded.fromChord(), "1-beat chord should fall back to song tonic when guard is on");
        assertEquals(Fm9MusicalMath.RESO_MAJOR, guarded.chordOrdinal());
    }

    @Test
    void synthDroneTriadAndShiftPreCompensationMath() {
        ParsedKeyMode eDor = Fm9MusicalMath.parseKeyAndMode("E", "Dorian");
        SynthTarget drone = Fm9MusicalMath.resolveSynthTarget(
                eDor, null, SynthSyncMode.SONG_KEY_DRONE, Register.LOW);
        assertNotNull(drone);
        assertEquals(82.41, drone.freq1Hz(), 0.05);   // E2
        assertEquals(123.47, drone.freq2Hz(), 0.05);  // B2 (5th)
        assertEquals(164.81, drone.freq3Hz(), 0.05);  // E3 (Octave)

        // Live chord triad: Am7 -> A2 (110), C3 (130.81), E3 (164.81)
        ActiveChord am7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
        SynthTarget triad = Fm9MusicalMath.resolveSynthTarget(
                eDor, am7, SynthSyncMode.LIVE_CHORDS_TRIAD, Register.LOW);
        assertNotNull(triad);
        assertTrue(triad.fromChord());
        assertEquals(110.0, triad.freq1Hz(), 0.05);
        assertEquals(130.81, triad.freq2Hz(), 0.05);
        assertEquals(164.81, triad.freq3Hz(), 0.05);

        // SYNTH_SHIFT = -12 semitones pre-compensates by 2x so sounding pitch stays exact 82.41 Hz
        assertEquals(164.81,
                Fm9MusicalMath.compensateSynthShift(82.41, -12, 40.0, 4000.0), 0.1);

        // L5: High positive SYNTH_SHIFT (+13..+24) in Low register must octave-fold to preserve pitch class, not clamp to 40 Hz!
        for (int shift = 13; shift <= 24; shift++) {
            double wireHz = Fm9MusicalMath.compensateSynthShift(82.41, shift, 40.0, 4000.0);
            assertTrue(wireHz >= 40.0 && wireHz <= 4000.0, "In bounds for shift=" + shift);
            double soundingHz = wireHz * Math.pow(2.0, shift / 12.0);
            // Sounding frequency must be an exact octave multiple (2^k) of E2 (82.41 Hz)
            double octaves = Math.log(soundingHz / 82.41) / Math.log(2.0);
            assertEquals(Math.round(octaves), octaves, 0.01,
                    "Shift +" + shift + " clamped instead of octave-folding: wireHz=" + wireHz + ", soundingHz=" + soundingHz);
        }
    }
}
