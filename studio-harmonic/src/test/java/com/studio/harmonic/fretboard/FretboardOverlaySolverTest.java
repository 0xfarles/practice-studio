package com.studio.harmonic.fretboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.HarmonicNoteClassifier.NoteClass;
import com.studio.harmonic.fretboard.FretboardOverlayModel.ChordToneRole;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FloorKind;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FocusWindow;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretCell;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretSpan;
import com.studio.harmonic.fretboard.FretboardOverlayModel.NextChordRole;
import com.studio.harmonic.fretboard.FretboardOverlayModel.VoiceLeadingNudge;
import com.studio.harmonic.realloops.RealLoopChordParser;

class FretboardOverlaySolverTest {

    private static final List<String> ALL_FLOOR_MODES = List.of(
            FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC,
            FretboardViewProfileSnapshot.FLOOR_KEY_MODE,
            FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES,
            FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC,
            FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY
    );

    @Test
    void corpusChordKeyPairsSatisfyCoreInvariantsAcrossAllFiveFloorModes() throws Exception {
        Path csv = Path.of("../studio-app/src/test/resources/corpus_chord_key_pairs.csv");
        assertTrue(Files.isRegularFile(csv), "Expected corpus fixture at " + csv.toAbsolutePath());

        List<String[]> pairs = new ArrayList<>();
        try (BufferedReader br = Files.newBufferedReader(csv, StandardCharsets.UTF_8)) {
            br.readLine(); // header
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.isBlank()) {
                    pairs.add(line.split(",", -1));
                }
            }
        }
        assertTrue(pairs.size() >= 250, "Expected full 278-pair corpus");

        for (String[] row : pairs) {
            HarmonicKeyContext ctx = HarmonicKeyContext.parse(row[1], row[2], null);
            ActiveChord chord = RealLoopChordParser.parseChord(row[0], ctx.moneyNoteSemitone(), 0, 0, 4);

            for (String floorMode : ALL_FLOOR_MODES) {
                FretboardViewProfileSnapshot prefs = FretboardViewProfileSnapshot.defaults()
                        .withFloorMode(floorMode);
                FretboardOverlayModel model = FretboardOverlaySolver.solve(
                        chord, null, ctx, null, false, -1.0, 120, false, prefs, List.of());

                // Every active chord pitch class must appear as CHORD_TONE with a valid ChordToneRole
                Set<Integer> chordTonePcsFound = model.cells().stream()
                        .filter(c -> c.noteClass() == NoteClass.CHORD_TONE && c.chordRole() != ChordToneRole.NONE)
                        .map(FretCell::pitchClass)
                        .collect(Collectors.toSet());
                for (int expectedPc : chord.chordTonePitchClasses()) {
                    assertTrue(chordTonePcsFound.contains(expectedPc),
                            () -> "Missing chord tone pc=" + expectedPc + " for " + row[0]
                                    + " in " + row[1] + " " + row[2] + " floor=" + floorMode);
                }

                // No AVOID_FLICK cell may ever receive isMoneyNote == true or chord-tone emphasis
                for (FretCell cell : model.cells()) {
                    if (cell.noteClass() == NoteClass.AVOID_FLICK) {
                        assertFalse(cell.isMoneyNote(),
                                () -> "AVOID_FLICK got money star for " + row[0] + " in " + row[1] + " " + row[2]);
                        assertEquals(ChordToneRole.NONE, cell.chordRole(),
                                () -> "AVOID_FLICK got chordRole for " + row[0] + " in " + row[1] + " " + row[2]);
                    }
                    if (FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY.equals(floorMode)) {
                        assertEquals(FloorKind.NONE, cell.floorKind(),
                                "CHORD_TONES_ONLY must never render a scale floor");
                        assertTrue(cell.chordRole() != ChordToneRole.NONE,
                                "CHORD_TONES_ONLY without lookahead/voicing must only emit chord tones");
                    }
                }
            }
        }
    }

    @Test
    void borrowedChordsSurfaceOutsideChordTonesAndFlagBorrowedBadge() {
        // E7 in A Aeolian: G# (pc=8) is outside A minor pentatonic & A Aeolian -> borrowed!
        HarmonicKeyContext aMinor = HarmonicKeyContext.parse("A", "Aeolian", null);
        ActiveChord e7 = RealLoopChordParser.parseChord("E7", aMinor.moneyNoteSemitone(), 0, 0, 4);

        FretboardOverlayModel pent = FretboardOverlaySolver.solve(
                e7, null, aMinor, null, false, -1.0, 120, false,
                FretboardViewProfileSnapshot.defaults(), List.of());
        assertTrue(pent.borrowedChord(), "E7 in A Aeolian must set borrowedChord == true");

        // G# (pc=8) lights up as bright GUIDE tone (3rd of E7) off the A minor pentatonic floor
        assertTrue(pent.cells().stream().anyMatch(
                c -> c.pitchClass() == 8 && c.chordRole() == ChordToneRole.GUIDE && c.noteClass() == NoteClass.CHORD_TONE));
        // G natural (pc=7) in A minor pentatonic contradicts E7's G# -> recedes to AVOID_PASSING
        assertTrue(pent.cells().stream()
                .filter(c -> c.pitchClass() == 7)
                .allMatch(c -> c.floorKind() == FloorKind.AVOID_PASSING && !c.isMoneyNote()));

        // Diatonic Em7 in E Dorian -> NOT borrowed, and C# (pc=1) shines as Dorian ★ Money Note on Key Pentatonic
        HarmonicKeyContext eDorian = HarmonicKeyContext.parse("E", "Dorian", null);
        ActiveChord em7 = RealLoopChordParser.parseChord("Em7", eDorian.moneyNoteSemitone(), 0, 0, 4);
        FretboardOverlayModel dorianPent = FretboardOverlaySolver.solve(
                em7, null, eDorian, null, false, -1.0, 120, false,
                FretboardViewProfileSnapshot.defaults(), List.of());
        assertFalse(dorianPent.borrowedChord(), "Em7 in E Dorian is diatonic");
        assertTrue(dorianPent.cells().stream().anyMatch(
                c -> c.pitchClass() == 1 && c.isMoneyNote() && c.floorKind() == FloorKind.MONEY_ONLY));

        // B Mixolydian on IV chord E major: money note A (pc=9) is an AVOID_FLICK over E's G# -> NEVER starred!
        HarmonicKeyContext bMixo = HarmonicKeyContext.parse("B", "Mixolydian", null);
        ActiveChord eMaj = RealLoopChordParser.parseChord("E", bMixo.moneyNoteSemitone(), 0, 0, 4);
        FretboardOverlayModel eInBMixo = FretboardOverlaySolver.solve(
                eMaj, null, bMixo, null, false, -1.0, 120, false,
                FretboardViewProfileSnapshot.defaults().withFloorMode(FretboardViewProfileSnapshot.FLOOR_KEY_MODE),
                List.of());
        assertTrue(eInBMixo.cells().stream()
                .filter(c -> c.pitchClass() == 9)
                .allMatch(c -> c.noteClass() == NoteClass.AVOID_FLICK
                        && c.floorKind() == FloorKind.AVOID_PASSING
                        && !c.isMoneyNote()));
    }

    @Test
    void hybridBluesAndChordPentatonicHandleBluesNotesAndSymmetricQualitiesCleanly() {
        // E Mixolydian Hybrid Blues on E major: G (b3=7) is BLUES_GRACE, D (b7=2) is MONEY_ONLY
        HarmonicKeyContext eMixo = HarmonicKeyContext.parse("E", "Mixolydian", null);
        ActiveChord eMaj = RealLoopChordParser.parseChord("E", eMixo.moneyNoteSemitone(), 0, 0, 4);
        FretboardOverlayModel hybridMaj = FretboardOverlaySolver.solve(
                eMaj, null, eMixo, null, false, -1.0, 120, false,
                FretboardViewProfileSnapshot.defaults().withFloorMode(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES),
                List.of());
        assertTrue(hybridMaj.cells().stream().anyMatch(
                c -> c.pitchClass() == 7 && c.floorKind() == FloorKind.BLUES_GRACE && !c.isMoneyNote()));
        assertTrue(hybridMaj.cells().stream().anyMatch(
                c -> c.pitchClass() == 2 && c.floorKind() == FloorKind.MONEY_ONLY && c.isMoneyNote()));

        // E Dorian Hybrid Blues on Em7: Bb (b5=10) is BLUES_GRACE, C# (6=1) is Rose MONEY_ONLY
        HarmonicKeyContext eDorian = HarmonicKeyContext.parse("E", "Dorian", null);
        ActiveChord em7 = RealLoopChordParser.parseChord("Em7", eDorian.moneyNoteSemitone(), 0, 0, 4);
        FretboardOverlayModel hybridMin = FretboardOverlaySolver.solve(
                em7, null, eDorian, null, false, -1.0, 120, false,
                FretboardViewProfileSnapshot.defaults().withFloorMode(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES),
                List.of());
        assertTrue(hybridMin.cells().stream().anyMatch(
                c -> c.pitchClass() == 10 && c.floorKind() == FloorKind.BLUES_GRACE));
        assertTrue(hybridMin.cells().stream().anyMatch(
                c -> c.pitchClass() == 1 && c.floorKind() == FloorKind.MONEY_ONLY && c.isMoneyNote()));

        // CHORD_PENTATONIC on symmetric/altered qualities does NOT force a mismatched major/minor pentatonic
        HarmonicKeyContext cMaj = HarmonicKeyContext.parse("C", "Ionian", null);
        FretboardViewProfileSnapshot chordPentPrefs = FretboardViewProfileSnapshot.defaults()
                .withFloorMode(FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC);
        for (ChordQualityKind q : List.of(
                ChordQualityKind.DIMINISHED, ChordQualityKind.HALF_DIM7,
                ChordQualityKind.DIM7, ChordQualityKind.AUGMENTED, ChordQualityKind.AUG7)) {
            ActiveChord sym = ActiveChord.of(11, "B" + q.suffix(), q, q.suffix(), null, null, 0, 0, 4);
            FretboardOverlayModel m = FretboardOverlaySolver.solve(
                    sym, null, cMaj, null, false, -1.0, 120, false, chordPentPrefs, List.of());
            assertTrue(m.cells().stream().noneMatch(c -> c.floorKind() == FloorKind.PENTATONIC),
                    "Symmetric/altered " + q + " must not force a major/minor pentatonic floor");
            for (int pc : sym.chordTonePitchClasses()) {
                assertTrue(m.cells().stream().anyMatch(
                        c -> c.pitchClass() == pc && c.chordRole() != ChordToneRole.NONE));
            }
        }

        // SUS2 / SUS4 / SUS7 + unknown key fallback cleanly resolves to CHORD_PENTATONIC
        ActiveChord dsus4 = ActiveChord.of(2, "Dsus4", ChordQualityKind.SUS4, "sus4", null, null, 0, 0, 4);
        FretboardOverlayModel noKey = FretboardOverlaySolver.solve(
                dsus4, null, HarmonicKeyContext.NONE, null, false, -1.0, 120, false,
                FretboardViewProfileSnapshot.defaults(), List.of());
        assertEquals(FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC, noKey.effectiveFloorMode());
        assertTrue(noKey.cells().stream().anyMatch(c -> c.pitchClass() == 7 && c.label().equals("4")));
    }

    @Test
    void lookaheadGuardsAntiStrobeAndProducesAccurateAm7ToD7VoiceLeadingNudges() {
        HarmonicKeyContext aDorian = HarmonicKeyContext.parse("A", "Dorian", null);
        ActiveChord am7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "m7", null, 6, 0, 0, 4.0);
        ActiveChord d7 = ActiveChord.of(2, "D7", ChordQualityKind.DOM7, "7", null, 6, 1, 0, 4.0);
        ActiveChord shortD7 = ActiveChord.of(2, "D7", ChordQualityKind.DOM7, "7", null, 6, 1, 0, 1.0); // 0.5s @ 120 BPM
        FretboardViewProfileSnapshot prefs = FretboardViewProfileSnapshot.defaults(); // guides, 2 beats, arrows on

        // Stopped -> off
        assertFalse(FretboardOverlaySolver.isLookaheadActive(am7, d7, false, 1.0, 120, prefs));
        // Outside 2-beat window -> off
        assertFalse(FretboardOverlaySolver.isLookaheadActive(am7, d7, true, 2.5, 120, prefs));
        // Identical root & quality -> off
        assertFalse(FretboardOverlaySolver.isLookaheadActive(am7, am7, true, 1.0, 120, prefs));
        // Brief passing next chord (< 1.0 s) -> off
        assertFalse(FretboardOverlaySolver.isLookaheadActive(am7, shortD7, true, 1.0, 120, prefs));
        // Clamp to 0.5 * currentChord.durationBeats(): 2-beat chord -> max 1.0 beat lead even when leadBeats=2
        ActiveChord twoBeatAm7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "m7", null, 6, 0, 0, 2.0);
        assertFalse(FretboardOverlaySolver.isLookaheadActive(twoBeatAm7, d7, true, 1.5, 120, prefs));
        assertTrue(FretboardOverlaySolver.isLookaheadActive(twoBeatAm7, d7, true, 0.9, 120, prefs));

        // Active inside window -> G (b7 of Am7) -> F# (3 of D7) 1-fret downward nudge; C common tone has NO arrow!
        FretboardOverlayModel model = FretboardOverlaySolver.solve(
                am7, d7, aDorian, null, true, 1.5, 120, false, prefs, List.of());
        assertTrue(model.lookaheadActive());
        assertTrue(model.cells().stream().anyMatch(c -> c.pitchClass() == 2 && c.nextRole() == NextChordRole.ROOT));
        assertTrue(model.cells().stream().anyMatch(c -> c.pitchClass() == 6 && c.nextRole() == NextChordRole.GUIDE));
        // Guides mode omits 5th of D7 (A, pc=9) as nextRole
        assertTrue(model.cells().stream().filter(c -> c.pitchClass() == 9).allMatch(c -> c.nextRole() == NextChordRole.NONE));

        assertFalse(model.voiceLeadingNudges().isEmpty(), "Expected Am7 -> D7 guide-tone nudges");
        assertTrue(model.voiceLeadingNudges().stream().anyMatch(
                n -> n.fromPitchClass() == 7 && n.toPitchClass() == 6 && n.semitoneDelta() == -1),
                "Expected G -> F# (-1 fret) nudge on Am7 -> D7");
        assertTrue(model.voiceLeadingNudges().stream().noneMatch(n -> n.fromPitchClass() == 0),
                "Common tone C (pc=0) must stay solid without arrows");
    }

    @Test
    void boxAndFollowVoicingAndCustomZoneFocusWindowsClampStrictlyToFretRange() {
        HarmonicKeyContext aMinor = HarmonicKeyContext.parse("A", "Aeolian", null);
        ActiveChord am7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "m7", null, null, 0, 0, 4.0);
        // High voicing near fret 12..14
        FretboardVoicingShape highVoicing = FretboardVoicingShape.ofFrets(new int[] { -1, 12, 13, 14, -1, -1, -1 });

        int[][] ranges = { { 0, 12 }, { 0, 15 }, { 0, 17 }, { 0, 22 } };
        List<String> focusModes = List.of(
                FretboardViewProfileSnapshot.FOCUS_FOLLOW_VOICING,
                FretboardViewProfileSnapshot.FOCUS_BOX_1,
                FretboardViewProfileSnapshot.FOCUS_BOX_2,
                FretboardViewProfileSnapshot.FOCUS_BOX_3,
                FretboardViewProfileSnapshot.FOCUS_BOX_4,
                FretboardViewProfileSnapshot.FOCUS_BOX_5,
                FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE
        );

        for (int[] range : ranges) {
            for (String focus : focusModes) {
                FretboardViewProfileSnapshot prefs = FretboardViewProfileSnapshot.defaults()
                        .withFretRange(range[0], range[1])
                        .withFocusMode(focus)
                        .withCustomZoneStartFret(18);
                FocusWindow win = FretboardOverlaySolver.resolveFocusWindow(prefs, aMinor, am7, highVoicing);
                assertNotNull(win, "Expected non-null focus window for " + focus);
                assertFalse(win.spans().isEmpty(), "Expected at least one span for " + focus);
                for (FretSpan span : win.spans()) {
                    assertTrue(span.minFret() >= range[0] && span.maxFret() <= range[1],
                            "Focus span " + span + " escaped [" + range[0] + "," + range[1] + "] for " + focus);
                }
                if (!focus.startsWith("box_") || range[1] >= 15) {
                    assertTrue(win.spans().get(0).maxFret() - win.spans().get(0).minFret() >= 4,
                            "Unclipped focus window must span at least 5 frets (4 intervals): " + win);
                }
            }
        }

        // Full mode returns null window (all cells inFocusZone)
        assertNull(FretboardOverlaySolver.resolveFocusWindow(
                FretboardViewProfileSnapshot.defaults(), aMinor, am7, highVoicing));
        // A minor Box 1 sits on fret 5..9 on 0..15, and lights BOTH octaves (5..9 and 17..21) on 0..22
        FocusWindow amBox1 = FretboardOverlaySolver.resolveFocusWindow(
                FretboardViewProfileSnapshot.defaults().withFocusMode(FretboardViewProfileSnapshot.FOCUS_BOX_1),
                aMinor, am7, null);
        assertEquals(List.of(new FretSpan(5, 9)), amBox1.spans());
        FocusWindow amBox1Wide = FretboardOverlaySolver.resolveFocusWindow(
                FretboardViewProfileSnapshot.defaults()
                        .withFretRange(0, 22)
                        .withFocusMode(FretboardViewProfileSnapshot.FOCUS_BOX_1),
                aMinor, am7, null);
        assertEquals(List.of(new FretSpan(5, 9), new FretSpan(17, 21)), amBox1Wide.spans());

        // Manual key override works and flat keys spell with flats
        FretboardViewProfileSnapshot overridePrefs = FretboardViewProfileSnapshot.defaults()
                .withKeyOverride("Bb", "Major")
                .withLabelMode(FretboardViewProfileSnapshot.LABELS_NOTES);
        ActiveChord bb = ActiveChord.of(10, "Bb", ChordQualityKind.MAJOR, "", null, null, 0, 0, 4.0);
        FretboardOverlayModel flatModel = FretboardOverlaySolver.solve(
                bb, null, HarmonicKeyContext.NONE, null, false, -1.0, 120, false, overridePrefs, List.of());
        assertTrue(flatModel.keyOverridden());
        assertTrue(flatModel.cells().stream().anyMatch(c -> c.pitchClass() == 10 && c.label().equals("Bb")));
    }

    @Test
    void hybridBluesDemotesClashingAddedB7AndNat6InMajorAndMinorKeys() {
        FretboardViewProfileSnapshot hybrid = FretboardViewProfileSnapshot.defaults()
                .withFloorMode(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES);

        // Key A major (added b7 = G, pc=7): clashes on D, E, Bm, F#m -> AVOID_PASSING (never plain MODAL/PENTATONIC)
        HarmonicKeyContext aMaj = HarmonicKeyContext.parse("A", "Major", null);
        for (String sym : List.of("D", "E", "Bm", "F#m")) {
            ActiveChord chord = RealLoopChordParser.parseChord(sym, aMaj.moneyNoteSemitone(), 0, 0, 4);
            FretboardOverlayModel m = FretboardOverlaySolver.solve(
                    chord, null, aMaj, null, false, -1.0, 120, false, hybrid, List.of());
            List<FretCell> gCells = m.cells().stream().filter(c -> c.pitchClass() == 7).toList();
            assertFalse(gCells.isEmpty(), "Expected G floor cells over " + sym + " in A Major");
            assertTrue(gCells.stream().allMatch(c -> c.floorKind() == FloorKind.AVOID_PASSING && !c.isMoneyNote()),
                    () -> "Added b7 (G) over " + sym + " in A Major must be demoted to AVOID_PASSING, got: "
                            + gCells.get(0).floorKind());
        }
        // Over tonic A major triad, G is a valid mixolydian color (MODAL, not AVOID_PASSING)
        ActiveChord aTriad = RealLoopChordParser.parseChord("A", aMaj.moneyNoteSemitone(), 0, 0, 4);
        FretboardOverlayModel aOnAMaj = FretboardOverlaySolver.solve(
                aTriad, null, aMaj, null, false, -1.0, 120, false, hybrid, List.of());
        assertTrue(aOnAMaj.cells().stream()
                .filter(c -> c.pitchClass() == 7)
                .allMatch(c -> c.floorKind() == FloorKind.MODAL));

        // Key A minor (added nat 6 = F#, pc=6): clashes on Dm and F -> AVOID_PASSING
        HarmonicKeyContext aMin = HarmonicKeyContext.parse("A", "Natural Minor", null);
        for (String sym : List.of("Dm", "F")) {
            ActiveChord chord = RealLoopChordParser.parseChord(sym, aMin.moneyNoteSemitone(), 0, 0, 4);
            FretboardOverlayModel m = FretboardOverlaySolver.solve(
                    chord, null, aMin, null, false, -1.0, 120, false, hybrid, List.of());
            List<FretCell> fSharpCells = m.cells().stream().filter(c -> c.pitchClass() == 6).toList();
            assertFalse(fSharpCells.isEmpty(), "Expected F# floor cells over " + sym + " in A Minor");
            assertTrue(fSharpCells.stream().allMatch(c -> c.floorKind() == FloorKind.AVOID_PASSING && !c.isMoneyNote()),
                    () -> "Added nat 6 (F#) over " + sym + " in A Minor must be demoted to AVOID_PASSING, got: "
                            + fSharpCells.get(0).floorKind());
        }
    }

    @Test
    void voiceLeadingArrowsAlwaysConnectDrawnGuideDotToDrawnGhostRingAndSkipPowerChords() {
        HarmonicKeyContext aMin = HarmonicKeyContext.parse("A", "Natural Minor", null);
        FretboardViewProfileSnapshot prefs = FretboardViewProfileSnapshot.defaults();

        // Power chords A5 -> E5 and F5 -> E5 must draw ZERO voice-leading arrows
        ActiveChord a5 = RealLoopChordParser.parseChord("A5", null, 0, 0, 4);
        ActiveChord f5 = RealLoopChordParser.parseChord("F5", null, 0, 0, 4);
        ActiveChord e5 = RealLoopChordParser.parseChord("E5", null, 1, 0, 4);
        FretboardOverlayModel a5ToE5 = FretboardOverlaySolver.solve(
                a5, e5, aMin, null, true, 1.0, 120, false, prefs, List.of());
        FretboardOverlayModel f5ToE5 = FretboardOverlaySolver.solve(
                f5, e5, aMin, null, true, 1.0, 120, false, prefs, List.of());
        assertTrue(a5ToE5.voiceLeadingNudges().isEmpty(), "A5 -> E5 must produce zero arrows");
        assertTrue(f5ToE5.voiceLeadingNudges().isEmpty(), "F5 -> E5 must produce zero arrows");

        // Across varied transitions (including 7ths, sus, 6, add9, power), every arrow starts on a GUIDE dot
        // and ends on a drawn GUIDE ghost ring (chordRole == NONE && nextRole == GUIDE)
        String[][] transitions = {
                { "Am7", "D7" }, { "Dm7", "G7" }, { "G7", "Cmaj7" }, { "Am7", "Fmaj7" },
                { "Dsus4", "D" }, { "C6", "G7" }, { "Cadd9", "G" }, { "E7", "A5" }, { "A5", "D7" }
        };
        for (String[] pair : transitions) {
            ActiveChord from = RealLoopChordParser.parseChord(pair[0], null, 0, 0, 4);
            ActiveChord to = RealLoopChordParser.parseChord(pair[1], null, 1, 0, 4);
            FretboardOverlayModel m = FretboardOverlaySolver.solve(
                    from, to, aMin, null, true, 1.0, 120, false, prefs, List.of());
            for (VoiceLeadingNudge n : m.voiceLeadingNudges()) {
                FretCell startCell = m.cellAt(n.string(), n.fromFret());
                FretCell endCell = m.cellAt(n.string(), n.toFret());
                assertNotNull(startCell, "Arrow start missing cell for " + pair[0] + "->" + pair[1]);
                assertNotNull(endCell, "Arrow end missing cell for " + pair[0] + "->" + pair[1]);
                assertEquals(ChordToneRole.GUIDE, startCell.chordRole(),
                        "Arrow must start on a GUIDE chord dot for " + pair[0] + "->" + pair[1]);
                assertEquals(ChordToneRole.NONE, endCell.chordRole(),
                        "Arrow must end on a ghost-only cell (not a current chord dot) for " + pair[0] + "->" + pair[1]);
                assertEquals(NextChordRole.GUIDE, endCell.nextRole(),
                        "Arrow must end on a GUIDE ghost ring for " + pair[0] + "->" + pair[1]);
            }
        }
    }

    @Test
    void bluesKeysClassifyB3AsGraceDiamondAndDoNotDemoteMinorPentatonicToAvoidRings() {
        HarmonicKeyContext aBlues = HarmonicKeyContext.parse("A", "Blues", null);
        ActiveChord a7 = RealLoopChordParser.parseChord("A7", aBlues.moneyNoteSemitone(), 0, 0, 4);
        ActiveChord e7 = RealLoopChordParser.parseChord("E7", aBlues.moneyNoteSemitone(), 1, 0, 4);

        for (String floorMode : List.of(
                FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC,
                FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES)) {
            FretboardViewProfileSnapshot prefs = FretboardViewProfileSnapshot.defaults().withFloorMode(floorMode);
            FretboardOverlayModel onA7 = FretboardOverlaySolver.solve(
                    a7, null, aBlues, null, false, -1.0, 120, false, prefs, List.of());
            // C (pc=0, b3 of A7) must be BLUES_GRACE (◇), NEVER AVOID_PASSING
            List<FretCell> cCells = onA7.cells().stream().filter(c -> c.pitchClass() == 0).toList();
            assertFalse(cCells.isEmpty());
            assertTrue(cCells.stream().allMatch(c -> c.floorKind() == FloorKind.BLUES_GRACE),
                    "A Blues over A7 must classify C as BLUES_GRACE in " + floorMode);
            // D (pc=2, 4th in A minor pentatonic) must remain PENTATONIC, not AVOID_PASSING
            List<FretCell> dCells = onA7.cells().stream().filter(c -> c.pitchClass() == 2).toList();
            assertFalse(dCells.isEmpty());
            assertTrue(dCells.stream().allMatch(c -> c.floorKind() == FloorKind.PENTATONIC),
                    "A Blues over A7 must not demote D to AVOID_PASSING in " + floorMode);

            // Over E7: minor pentatonic notes (C, A) stay PENTATONIC, G (b3 of E7) is BLUES_GRACE
            FretboardOverlayModel onE7 = FretboardOverlaySolver.solve(
                    e7, null, aBlues, null, false, -1.0, 120, false, prefs, List.of());
            assertTrue(onE7.cells().stream()
                    .filter(c -> c.pitchClass() == 0 || c.pitchClass() == 9)
                    .allMatch(c -> c.floorKind() == FloorKind.PENTATONIC));
            assertTrue(onE7.cells().stream()
                    .filter(c -> c.pitchClass() == 7)
                    .allMatch(c -> c.floorKind() == FloorKind.BLUES_GRACE));
        }
    }

    @Test
    void all120KeyBoxCombinationsAcrossAllFourRangesNeverMislabelShiftedWindows() {
        String[] tonics = { "C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B" };
        String[] boxModes = {
                FretboardViewProfileSnapshot.FOCUS_BOX_1,
                FretboardViewProfileSnapshot.FOCUS_BOX_2,
                FretboardViewProfileSnapshot.FOCUS_BOX_3,
                FretboardViewProfileSnapshot.FOCUS_BOX_4,
                FretboardViewProfileSnapshot.FOCUS_BOX_5
        };
        int[][] ranges = { { 0, 12 }, { 0, 15 }, { 0, 17 }, { 0, 22 } };
        int lowEOpenPc = 4;

        for (String modeName : List.of("Natural Minor", "Major")) {
            boolean majorFamily = "Major".equals(modeName);
            for (String tonicName : tonics) {
                HarmonicKeyContext ctx = HarmonicKeyContext.parse(tonicName, modeName, null);
                int anchorPc = ctx.tonic().semitone();
                int minorRootPc = majorFamily ? Math.floorMod(anchorPc - 3, 12) : anchorPc;

                for (int b = 1; b <= 5; b++) {
                    int minorBox = majorFamily ? ((b % 5) + 1) : b;
                    int rawStart = switch (minorBox) {
                        case 1 -> Math.floorMod(minorRootPc - lowEOpenPc, 12);
                        case 2 -> Math.floorMod(minorRootPc + 3 - lowEOpenPc - 1, 12);
                        case 3 -> Math.floorMod(minorRootPc + 5 - lowEOpenPc - 1, 12);
                        case 4 -> Math.floorMod(minorRootPc + 7 - lowEOpenPc, 12);
                        case 5 -> Math.floorMod(minorRootPc + 10 - lowEOpenPc - 1, 12);
                        default -> 0;
                    };

                    for (int[] range : ranges) {
                        FretboardViewProfileSnapshot prefs = FretboardViewProfileSnapshot.defaults()
                                .withFretRange(range[0], range[1])
                                .withFocusMode(boxModes[b - 1]);
                        FocusWindow win = FretboardOverlaySolver.resolveFocusWindow(prefs, ctx, null, null);
                        assertNotNull(win);
                        if (win.unavailable()) {
                            assertTrue(win.spans().isEmpty());
                            continue;
                        }
                        assertFalse(win.spans().isEmpty());
                        for (FretSpan span : win.spans()) {
                            assertTrue(span.minFret() >= range[0] && span.maxFret() <= range[1],
                                    "Span out of range for " + tonicName + " " + modeName + " Box " + b);
                            boolean inLowOctave = span.minFret() >= rawStart && span.maxFret() <= rawStart + 4;
                            boolean inHighOctave = span.minFret() >= rawStart + 12 && span.maxFret() <= rawStart + 16;
                            assertTrue(inLowOctave || inHighOctave,
                                    "Shifted/bogus window " + span + " for " + tonicName + " " + modeName
                                            + " Box " + b + " on 0-" + range[1] + " (real start=" + rawStart + ")");
                        }
                    }
                }
            }
        }
    }

    @Test
    void noteSpellingHonorsWrittenChordRootAccidentalsAndFlatBluesDegrees() {
        FretboardViewProfileSnapshot noteLabels = FretboardViewProfileSnapshot.defaults()
                .withLabelMode(FretboardViewProfileSnapshot.LABELS_NOTES);

        // Bb chord in C major -> root labelled Bb (never A#)
        HarmonicKeyContext cMaj = HarmonicKeyContext.parse("C", "Major", null);
        ActiveChord bb = RealLoopChordParser.parseChord("Bb", null, 0, 0, 4);
        FretboardOverlayModel bbInC = FretboardOverlaySolver.solve(
                bb, null, cMaj, null, false, -1.0, 120, false, noteLabels, List.of());
        assertTrue(bbInC.cells().stream()
                .filter(c -> c.pitchClass() == 10 && c.chordRole() == ChordToneRole.ROOT)
                .allMatch(c -> "Bb".equals(c.label())),
                "Bb in C major must be labelled Bb, not A#");

        // F#m7b5 with no key -> spelled F#, A, C, E (not Gb)
        ActiveChord fSharpHalfDim = RealLoopChordParser.parseChord("F#m7b5", null, 0, 0, 4);
        FretboardOverlayModel fSharpModel = FretboardOverlaySolver.solve(
                fSharpHalfDim, null, HarmonicKeyContext.NONE, null, false, -1.0, 120, false, noteLabels, List.of());
        Set<String> chordLabels = fSharpModel.cells().stream()
                .filter(c -> c.chordRole() != ChordToneRole.NONE)
                .map(FretCell::label)
                .collect(Collectors.toSet());
        assertEquals(Set.of("F#", "A", "C", "E"), chordLabels);

        // E Blues b5 -> Bb (not A#); A Blues b5 -> Eb (not D#)
        FretboardViewProfileSnapshot hybridNotes = noteLabels
                .withFloorMode(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES);
        HarmonicKeyContext eBlues = HarmonicKeyContext.parse("E", "Blues", null);
        ActiveChord e7 = RealLoopChordParser.parseChord("E7", null, 0, 0, 4);
        FretboardOverlayModel eBluesModel = FretboardOverlaySolver.solve(
                e7, null, eBlues, null, false, -1.0, 120, false, hybridNotes, List.of());
        assertTrue(eBluesModel.cells().stream()
                .filter(c -> c.pitchClass() == 10)
                .allMatch(c -> "Bb".equals(c.label())));

        HarmonicKeyContext aBlues = HarmonicKeyContext.parse("A", "Blues", null);
        ActiveChord a7 = RealLoopChordParser.parseChord("A7", null, 0, 0, 4);
        FretboardOverlayModel aBluesModel = FretboardOverlaySolver.solve(
                a7, null, aBlues, null, false, -1.0, 120, false, hybridNotes, List.of());
        assertTrue(aBluesModel.cells().stream()
                .filter(c -> c.pitchClass() == 3)
                .allMatch(c -> "Eb".equals(c.label())));
    }
}
