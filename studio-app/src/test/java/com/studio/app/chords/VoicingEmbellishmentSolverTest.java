package com.studio.app.chords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.javabot.jamhunter.theory.Fretboard;
import com.studio.app.chords.ChordVoicingService.ChordIdentity;
import com.studio.app.chords.EmbellishmentHint.Kind;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.realloops.RealLoopChordParser;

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

        // A7 Upper Triad x-7-5-6-x-x in E Dorian -> non-avoid hints (6=F#, R=A, b3->3) outrank avoid sus4 flick (D)
        ActiveChord a7 = ActiveChord.of(9, "A7", ChordQualityKind.DOM7, "7", null, 1, 1, 0, 4);
        ChordIdentity a7Id = ChordVoicingService.resolveIdentity(a7);
        VoicingOption a7Upper = svc.optionsForChord(a7Id, false).stream()
                .filter(o -> o.fretSignature().equals("x-7-5-6-x-x"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> a7Hints = VoicingEmbellishmentSolver.solve(a7Upper, a7Id, eDorian, 3);
        assertFalse(a7Hints.isEmpty());
        assertTrue(a7Hints.stream().anyMatch(h -> h.string() == 5 && h.fret() == 9 && h.intervalLabel().equals("6")));
        assertFalse(a7Hints.stream().anyMatch(h -> h.string() == 3 && h.fret() == 7 && h.intervalLabel().equals("4")),
                "4th over A7's major 3rd must never be labeled as a plain '4' destination");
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

        // E triad (IV in B Mixolydian) x-x-x-4-5-4 -> A (e:4->5) is an avoid 4th over E's major 3rd G# and MUST NOT be starred;
        // clean in-window tensions (7=D#, 2=F#) take the top two slots instead!
        ActiveChord eMaj = ActiveChord.of(4, "E", ChordQualityKind.MAJOR, "", null, 9, 2, 0, 4);
        ChordIdentity eId = ChordVoicingService.resolveIdentity(eMaj);
        VoicingOption eTriad = svc.optionsForChord(eId, false).stream()
                .filter(o -> o.fretSignature().equals("x-x-x-4-5-4"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> eHints = VoicingEmbellishmentSolver.solve(eTriad, eId, bMixo, 2);
        assertFalse(eHints.stream().anyMatch(h -> h.string() == 1 && h.fret() == 5),
                "Avoid 4th A over E major triad must be cut behind non-avoid hints and never starred");

        // A triad (IV in E Mixolydian, Q4.1 Meditation example) x-x-x-9-10-9 -> leads with 6=F# and 9=B;
        // D (e:9->10) is an unstarred sus4 flick only when a 3rd slot is available, never starred!
        HarmonicKeyContext eMixo = HarmonicKeyContext.parse("E", "Mixolydian", null);
        VoicingOption aHighTriad = svc.optionsForChord(aId, false).stream()
                .filter(o -> o.fretSignature().equals("x-x-x-9-10-9"))
                .findFirst()
                .orElseThrow();
        List<EmbellishmentHint> aTop2 = VoicingEmbellishmentSolver.solve(aHighTriad, aId, eMixo, 2);
        assertEquals(2, aTop2.size());
        assertTrue(aTop2.stream().anyMatch(h -> h.intervalLabel().equals("6") && h.noteName().equals("F#")));
        assertTrue(aTop2.stream().anyMatch(h -> h.intervalLabel().equals("9") && h.noteName().equals("B")));
        List<EmbellishmentHint> aTop3 = VoicingEmbellishmentSolver.solve(aHighTriad, aId, eMixo, 3);
        assertEquals(3, aTop3.size());
        EmbellishmentHint thirdSlot = aTop3.get(2);
        assertEquals("sus4", thirdSlot.intervalLabel());
        assertEquals("D", thirdSlot.noteName());
        assertFalse(thirdSlot.moneyNote(), "Avoid sus4 flick D over A in E Mixolydian must never be starred");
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

    /** Test 9 (Q4.1 W1, W2, W4 + distinct pitch classes): property test over all 278 corpus chord-in-key pairs + probes. */
    @Test
    void corpusChordInKeyPropertyTestRejectsWrongThirdsSeventhsAvoidStarsAndDuplicatePitchClasses() throws Exception {
        List<String[]> pairs = new ArrayList<>();
        try (InputStream in = getClass().getResourceAsStream("/corpus_chord_key_pairs.csv")) {
            assertTrue(in != null, "Missing corpus_chord_key_pairs.csv test resource");
            try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line = br.readLine(); // header
                while ((line = br.readLine()) != null) {
                    if (line.isBlank()) {
                        continue;
                    }
                    String[] cols = line.split(",", -1);
                    pairs.add(cols);
                }
            }
        }
        assertTrue(pairs.size() >= 250, "Expected full corpus chord-in-key fixture");
        // Add review probe pairs (W1, W2)
        pairs.add(new String[] { "Em7", "E", "Ionian" });
        pairs.add(new String[] { "A7", "E", "Blues" });
        pairs.add(new String[] { "Em", "E", "Mixolydian" });

        try (ChordVoicingService svc = new ChordVoicingService()) {
            for (String[] row : pairs) {
                String symbol = row[0];
                String key = row[1];
                String mode = row[2];
                HarmonicKeyContext ctx = HarmonicKeyContext.parse(key, mode, null);
                ActiveChord chord = RealLoopChordParser.parseChord(symbol, ctx.moneyNoteSemitone(), 0, 0, 4);
                ChordIdentity id = ChordVoicingService.resolveIdentity(chord);
                List<Integer> chordIntervals = id.qualityKind().intervals();
                int third = chordIntervals.contains(4) ? 4 : (chordIntervals.contains(3) ? 3 : -1);
                int seventh = chordIntervals.contains(10) ? 10 : (chordIntervals.contains(11) ? 11 : -1);

                for (VoicingOption opt : svc.allSolvedOptions(id)) {
                    List<EmbellishmentHint> hints = VoicingEmbellishmentSolver.solve(opt, id, ctx, 2);
                    Set<Integer> pitchClasses = new HashSet<>();
                    for (EmbellishmentHint h : hints) {
                        int pc = Fretboard.pitchClassAt(h.string(), h.fret());
                        int rel = Math.floorMod(pc - id.rootSemitone(), 12);
                        String diag = symbol + " in " + key + " " + mode + " (" + opt.fretSignature() + ") -> " + h.compactCue();

                        assertTrue(pitchClasses.add(pc), "Duplicate pitch class across display slots: " + diag);

                        if (third == 4 && h.kind() != Kind.BLUES_GRACE) {
                            assertFalse(rel == 3, "Minor 3rd offered on major-3rd chord: " + diag);
                        }
                        if (third == 3) {
                            assertFalse(rel == 4, "Major 3rd offered on minor-3rd chord: " + diag);
                        }
                        if (seventh == 10) {
                            assertFalse(rel == 11, "Major 7th offered on b7 chord: " + diag);
                        }
                        if (seventh == 11) {
                            assertFalse(rel == 10, "Minor 7th offered on maj7 chord: " + diag);
                        }
                        if (third >= 0 && rel == Math.floorMod(third + 1, 12) && !chordIntervals.contains(rel)) {
                            assertFalse(h.moneyNote(), "Starred avoid note a half-step above chord third: " + diag);
                            if (third == 4 && rel == 5) {
                                assertEquals("sus4", h.intervalLabel(),
                                        "Avoid 4th over major 3rd must be labeled sus4: " + diag);
                            }
                        }
                    }
                }
            }
        }
    }

    /** Test 10 (Q4.1 W3): Am with no key context resolves sus2 and sus4 to C, never C#. */
    @Test
    void amWithNoKeyContextResolvesSusShapesToCNotCSharp() {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            ActiveChord am = RealLoopChordParser.parseChord("Am", null, 0, 0, 4);
            ChordIdentity amId = ChordVoicingService.resolveIdentity(am);
            List<VoicingOption> susOptions = svc.allSolvedOptions(amId).stream()
                    .filter(o -> o.category() == VoicingOption.Category.SUS_TRIAD)
                    .toList();
            assertFalse(susOptions.isEmpty());

            boolean sawCResolution = false;
            for (VoicingOption opt : susOptions) {
                List<EmbellishmentHint> hints = VoicingEmbellishmentSolver.solve(opt, amId, HarmonicKeyContext.NONE, 3);
                for (EmbellishmentHint h : hints) {
                    int pc = Fretboard.pitchClassAt(h.string(), h.fret());
                    int rel = Math.floorMod(pc - amId.rootSemitone(), 12);
                    assertFalse(rel == 4, "Am with no key must never resolve to C# (" + opt.fretSignature() + "): " + h);
                    if (rel == 3) {
                        sawCResolution = true;
                    }
                }
            }
            assertTrue(sawCResolution, "Am sus voicings with no key should resolve to b3 (C)");
        }
    }

    /** Test 11 (Q4.1 W2, S1): E7 in A Aeolian resolves sus shapes to G# (not G). */
    @Test
    void e7InAAeolianResolvesSusShapesToGSharp() {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            HarmonicKeyContext aAeolian = HarmonicKeyContext.parse("A", "Aeolian", null);
            ActiveChord e7 = RealLoopChordParser.parseChord("E7", aAeolian.moneyNoteSemitone(), 0, 0, 4);
            ChordIdentity e7Id = ChordVoicingService.resolveIdentity(e7);
            List<VoicingOption> susOptions = svc.allSolvedOptions(e7Id).stream()
                    .filter(o -> o.category() == VoicingOption.Category.SUS_TRIAD)
                    .toList();
            assertFalse(susOptions.isEmpty());

            boolean sawGSharp = false;
            for (VoicingOption opt : susOptions) {
                List<EmbellishmentHint> hints = VoicingEmbellishmentSolver.solve(opt, e7Id, aAeolian, 3);
                for (EmbellishmentHint h : hints) {
                    int pc = Fretboard.pitchClassAt(h.string(), h.fret());
                    int rel = Math.floorMod(pc - e7Id.rootSemitone(), 12);
                    if (h.kind() != Kind.BLUES_GRACE) {
                        assertFalse(rel == 3, "E7 in A Aeolian must not resolve sus to G natural: " + h);
                    }
                    if (rel == 4) {
                        sawGSharp = true;
                    }
                }
            }
            assertTrue(sawGSharp, "E7 in A Aeolian must resolve sus shapes to its own major 3rd G#");
        }
    }
}
