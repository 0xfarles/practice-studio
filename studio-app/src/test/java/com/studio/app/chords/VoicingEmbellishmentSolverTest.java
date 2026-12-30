package com.studio.app.chords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.studio.app.chords.ChordVoicingService.ChordIdentity;
import com.studio.app.chords.EmbellishmentHint.Kind;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;

class VoicingEmbellishmentSolverTest {

    @Test
    void eDorianShellAndUpperTriadHighlightDorianMoneyNoteAndPlayableFills() {
        ChordVoicingService svc = new ChordVoicingService();
        HarmonicKeyContext eDorian = HarmonicKeyContext.parse("E", "Dorian", null);
        assertTrue(eDorian.hasKeyAndMode());
        assertEquals(MusicalMode.DORIAN, eDorian.mode());
        assertEquals(1, eDorian.moneyNoteSemitone()); // C# = 1

        ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "m7", null, 1, 0, 0, 4);
        ChordIdentity em7Id = ChordVoicingService.resolveIdentity(em7);
        VoicingOption shell = svc.optionsForChord(em7Id, false).stream()
                .filter(o -> o.fretSignature().equals("x-7-5-7-x-x"))
                .findFirst()
                .orElseThrow();

        List<EmbellishmentHint> emHints = VoicingEmbellishmentSolver.solve(shell, em7Id, eDorian, 2);
        assertEquals(2, emHints.size());
        // #1 MUST be G: 7->6 (C#, Dorian 6th ★ Money Note!)
        EmbellishmentHint top = emHints.get(0);
        assertEquals(3, top.string()); // G string
        assertEquals(6, top.fret());
        assertEquals(Kind.PULL_OFF, top.kind());
        assertTrue(top.moneyNote(), "G:7->6 (C#) must be tagged as E Dorian ★ Money Note");

        // #2 is D: 5->7 (A, 4th)
        assertTrue(emHints.stream().anyMatch(h -> h.string() == 4 && h.fret() == 7 && h.kind() == Kind.HAMMER_ON));

        // A7 Upper Triad x-7-5-6-x-x in E Dorian -> G: 6->7 (D, sus4) + A: 7->9 (F#, 6)
        ActiveChord a7 = ActiveChord.of(9, "A7", ChordQualityKind.DOM7, "7", null, 1, 1, 0, 4);
        ChordIdentity a7Id = ChordVoicingService.resolveIdentity(a7);
        VoicingOption a7Upper = svc.optionsForChord(a7Id, false).stream()
                .filter(o -> o.fretSignature().equals("x-7-5-6-x-x"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> a7Hints = VoicingEmbellishmentSolver.solve(a7Upper, a7Id, eDorian, 3);
        assertFalse(a7Hints.isEmpty());
        assertTrue(a7Hints.stream().anyMatch(h -> h.string() == 3 && h.fret() == 7 && h.intervalLabel().equals("4")));
    }

    @Test
    void bMixolydianTagsMoneyNoteAndRejectsSourOutOfModeSus4OnBvii() {
        ChordVoicingService svc = new ChordVoicingService();
        HarmonicKeyContext bMixo = HarmonicKeyContext.parse("B", "Mixolydian", null);
        assertEquals(9, bMixo.moneyNoteSemitone()); // A = b7 of B

        // B triad x-x-x-4-4-2 -> G: 4->2 (A = b7 ★ Money Note!) + e: 2->4 (G# = 6)
        ActiveChord bMaj = ActiveChord.of(11, "B", ChordQualityKind.MAJOR, "", null, 9, 0, 0, 4);
        ChordIdentity bId = ChordVoicingService.resolveIdentity(bMaj);
        VoicingOption bTriad = svc.optionsForChord(bId, false).stream()
                .filter(o -> o.fretSignature().equals("x-x-x-4-4-2"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> bHints = VoicingEmbellishmentSolver.solve(bTriad, bId, bMixo, 2);
        assertEquals(2, bHints.size());
        assertTrue(bHints.get(0).moneyNote(), "B triad top hint in B Mixolydian must hit A (b7 ★)");
        assertEquals(3, bHints.get(0).string());
        assertEquals(2, bHints.get(0).fret());
        assertEquals(1, bHints.get(1).string()); // High e 2->4 (6)
        assertEquals(4, bHints.get(1).fret());

        // A triad (bVII in B Mixolydian) 5-4-2-x-x-x -> MUST REJECT sour D natural (A:4->5) AND blues C (A:4->3)!
        ActiveChord aMaj = ActiveChord.of(9, "A", ChordQualityKind.MAJOR, "", null, 9, 1, 0, 4);
        ChordIdentity aId = ChordVoicingService.resolveIdentity(aMaj);
        VoicingOption aTriad = svc.optionsForChord(aId, false).stream()
                .filter(o -> o.fretSignature().equals("5-4-2-x-x-x"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> aHints = VoicingEmbellishmentSolver.solve(aTriad, aId, bMixo, 3);
        assertFalse(aHints.stream().anyMatch(h -> h.string() == 5 && h.fret() == 5),
                "A sus4 (D natural) is out-of-mode in B Mixolydian and must be rejected");
        assertFalse(aHints.stream().anyMatch(h -> h.kind() == Kind.BLUES_GRACE),
                "Plain bVII triad A must not suggest C natural blues grace-note in B Mixolydian");
        assertTrue(aHints.stream().anyMatch(h -> h.string() == 4 && h.fret() == 4 && h.intervalLabel().equals("6")),
                "Diatonic E->F# (6th) on A triad must pass");

        // E triad (IV in B Mixolydian) x-x-x-4-5-4 -> e: 4->5 (A = Mixolydian ★ Money Note!)
        ActiveChord eMaj = ActiveChord.of(4, "E", ChordQualityKind.MAJOR, "", null, 9, 2, 0, 4);
        ChordIdentity eId = ChordVoicingService.resolveIdentity(eMaj);
        VoicingOption eTriad = svc.optionsForChord(eId, false).stream()
                .filter(o -> o.fretSignature().equals("x-x-x-4-5-4"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> eHints = VoicingEmbellishmentSolver.solve(eTriad, eId, bMixo, 2);
        assertTrue(eHints.stream().anyMatch(h -> h.string() == 1 && h.fret() == 5 && h.moneyNote()),
                "E triad e:4->5 hits A (B Mixolydian ★ Money Note)");
    }

    @Test
    void bluesModeSurfacesChromaticB3To3GraceHammerWhileLydianRejectsBoth() {
        ChordVoicingService svc = new ChordVoicingService();
        ActiveChord cMaj = ActiveChord.of(0, "C", ChordQualityKind.MAJOR, "", null, null, 0, 0, 4);
        ChordIdentity cId = ChordVoicingService.resolveIdentity(cMaj);
        VoicingOption cTriad = svc.optionsForChord(cId, false).stream()
                .filter(o -> o.fretSignature().equals("x-x-x-5-5-3")) // G=5(C), B=5(E), e=3(G)
                .findFirst()
                .orElseThrow();

        // In C Lydian: F natural (B:5->6) is out of mode, and Eb (B:5->4) blues grace is disabled
        HarmonicKeyContext cLydian = HarmonicKeyContext.parse("C", "Lydian", null);
        List<EmbellishmentHint> lydHints = VoicingEmbellishmentSolver.solve(cTriad, cId, cLydian, 3);
        assertFalse(lydHints.stream().anyMatch(h -> h.string() == 2 && h.fret() == 6));
        assertFalse(lydHints.stream().anyMatch(h -> h.kind() == Kind.BLUES_GRACE));

        // In C Blues on tonic C: B:4->5 (b3->3) BLUES_GRACE shines cleanly!
        HarmonicKeyContext cBlues = HarmonicKeyContext.parse("C", "Blues", null);
        List<EmbellishmentHint> bluesHints = VoicingEmbellishmentSolver.solve(cTriad, cId, cBlues, 3);
        assertTrue(bluesHints.stream().anyMatch(h -> h.kind() == Kind.BLUES_GRACE
                && h.string() == 2 && h.fret() == 4 && h.baseFret() == 5),
                "C Blues tonic triad should surface chromatic b3->3 grace-note hammer on the 3rd");
    }

    @Test
    void modeAliasParserAndAntiClutterCapsAreDeterministic() {
        HarmonicKeyContext aeolian = HarmonicKeyContext.parse("A", "Aeolian", null);
        assertEquals(PitchClass.fromSemitone(9), aeolian.tonic());
        assertEquals(MusicalMode.MINOR, aeolian.mode());

        HarmonicKeyContext ionian = HarmonicKeyContext.parse("F#", "Ionian", null);
        assertEquals(PitchClass.fromSemitone(6), ionian.tonic());
        assertEquals(MusicalMode.MAJOR, ionian.mode());

        HarmonicKeyContext shorthandMinor = HarmonicKeyContext.parse("Dm", "", null);
        assertEquals(PitchClass.fromSemitone(2), shorthandMinor.tonic());
        assertEquals(MusicalMode.MINOR, shorthandMinor.mode());

        HarmonicKeyContext unknown = HarmonicKeyContext.parse("", "mystery_mode", null);
        assertFalse(unknown.hasKeyAndMode());
        assertNull(unknown.mode());

        // Verify max 1 hint per string & strict maxHints cap across all solved shapes
        ChordVoicingService svc = new ChordVoicingService();
        ActiveChord bMaj = ActiveChord.of(11, "B", ChordQualityKind.MAJOR, "", null, 9, 0, 0, 4);
        ChordIdentity bId = ChordVoicingService.resolveIdentity(bMaj);
        HarmonicKeyContext bMixo = HarmonicKeyContext.parse("B", "Mixolydian", null);
        for (VoicingOption opt : svc.optionsForChord(bId, false)) {
            List<EmbellishmentHint> hints = VoicingEmbellishmentSolver.solve(opt, bId, bMixo, 2);
            assertTrue(hints.size() <= 2);
            Set<Integer> strings = new HashSet<>();
            for (EmbellishmentHint h : hints) {
                assertTrue(strings.add(h.string()), "Max 1 embellishment per string");
            }
        }
    }
}
