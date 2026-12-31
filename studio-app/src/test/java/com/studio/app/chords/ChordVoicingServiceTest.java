package com.studio.app.chords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.app.chords.ChordVoicingService.ChordIdentity;
import com.studio.app.chords.ChordVoicingService.ConveyorCard;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.harmonic.realloops.RealLoopChordParser;

class ChordVoicingServiceTest {

    @Test
    void emaj7ProducesActualSeventhShellsUpperTriadsCoreTriadsSusAndFullGrips() {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
            ChordIdentity id = ChordVoicingService.resolveIdentity(emaj7);
            List<VoicingOption> all = svc.allSolvedOptions(id);

            assertTrue(all.stream().anyMatch(o -> o.category() == VoicingOption.Category.SHELL && o.includesSeventh()),
                    "Emaj7 must produce R-3-7 shells with actual Major 7th");
            assertTrue(all.stream().anyMatch(o -> o.category() == VoicingOption.Category.UPPER_TRIAD
                            && o.badge().contains("G#m") && o.includesSeventh()),
                    "Emaj7 must produce Upper 3-5-7 (G#m) rootless triads with actual Major 7th");
            assertTrue(all.stream().anyMatch(o -> o.category() == VoicingOption.Category.CORE_TRIAD),
                    "Emaj7 must produce core R-3-5 closed triads");
            assertTrue(all.stream().anyMatch(o -> o.category() == VoicingOption.Category.SUS_TRIAD
                            && o.badge().startsWith("Sus2")),
                    "Emaj7 must offer Sus2 color voicings");
            assertTrue(all.stream().anyMatch(o -> o.category() == VoicingOption.Category.SUS_TRIAD
                            && o.badge().startsWith("Sus4")),
                    "Emaj7 must offer Sus4 color voicings");
            assertTrue(all.stream().anyMatch(o -> o.category() == VoicingOption.Category.FULL),
                    "Emaj7 must produce full grips from VoicingSolver");

            // In Smart Small (default), unpinned conveyor card for Emaj7 preserves the actual 7th!
            List<ConveyorCard> conv = svc.resolveConveyorSequence(List.of(emaj7), 0);
            assertEquals(1, conv.size());
            assertNotNull(conv.get(0).voicing());
            assertTrue(conv.get(0).voicing().includesSeventh(),
                    "Default Smart Small pick for Emaj7 should include the actual 7th, got "
                            + conv.get(0).voicing().badge());
        }
    }

    @Test
    void slashChordsAdd11PinningVoiceLeadingOverridesHidingAndCustomValidationWork() {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
            ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
            ActiveChord fSharpAdd11 = RealLoopChordParser.parseChord("F#add11", 3, 2, 0, 4);
            ActiveChord fSharpOverASharp = RealLoopChordParser.parseChord("F#/A#", 3, 3, 0, 4);

            // Slash chord F#/A# matches its 1st-inversion bass triad
            ChordIdentity slashId = ChordVoicingService.resolveIdentity(fSharpOverASharp);
            assertTrue(svc.allSolvedOptions(slashId).stream().anyMatch(VoicingOption::slashMatched),
                    "F#/A# should detect bass-matched triad inversion");

            // F#add11 solves both triads/sus AND authentic full grips
            ChordIdentity add11Id = ChordVoicingService.resolveIdentity(fSharpAdd11);
            assertFalse(svc.allSolvedOptions(add11Id).isEmpty());

            // Pin a high-neck triad on Emaj7 (~fret 9) -> auto voice-leading brings unpinned G#m close to fret 9!
            ChordIdentity emaj7Id = ChordVoicingService.resolveIdentity(emaj7);
            VoicingOption highOption = svc.optionsForChord(emaj7Id, false).stream()
                    .filter(o -> o.centerFret() >= 8.0)
                    .findFirst()
                    .orElseThrow();
            svc.pinOption(emaj7Id, highOption);

            List<ConveyorCard> conveyor = svc.resolveConveyorSequence(
                    List.of(emaj7, gsm, fSharpAdd11, fSharpOverASharp), 0);
            assertEquals(4, conveyor.size());
            assertTrue(conveyor.get(0).pinned());
            assertEquals(highOption.fretSignature(), conveyor.get(0).voicing().fretSignature());
            assertTrue(Math.abs(conveyor.get(1).voicing().centerFret() - highOption.centerFret()) <= 3.5,
                    "Auto voice-lead should place unpinned G#m near pinned Emaj7 fret " + highOption.centerFret()
                            + ", got " + conveyor.get(1).voicing().centerFret());

            // Per-chord override to Sus only -> options strictly become Sus2/Sus4
            ChordIdentity gsmId = ChordVoicingService.resolveIdentity(gsm);
            svc.setPerChordOverrides(gsmId, ChordViewProfileSnapshot.MODE_SUS, "", "", Boolean.TRUE);
            List<VoicingOption> susOnly = svc.optionsForChord(gsmId, false);
            assertFalse(susOnly.isEmpty());
            assertTrue(susOnly.stream().allMatch(o -> o.category() == VoicingOption.Category.SUS_TRIAD));

            // Hiding an option suppresses it from live view
            String hideTarget = susOnly.get(0).fretSignature();
            svc.toggleHideFrets(gsmId, hideTarget);
            assertTrue(svc.optionsForChord(gsmId, false).stream()
                    .noneMatch(o -> o.fretSignature().equals(hideTarget)));

            // Custom fret validation rejects garbage & wrong chord tones unless trusted override is checked
            assertFalse(svc.validateAndPinCustomFrets(emaj7Id, "bad-input", false).ok());
            assertTrue(svc.validateAndPinCustomFrets(emaj7Id, "0-2-1-1-0-0", false).ok());

            // Clear all pins resets pinned count to 0
            assertTrue(svc.captureSnapshot().pinnedChordCount() >= 1);
            svc.clearAllPins();
            assertEquals(0, svc.captureSnapshot().pinnedChordCount());
        }
    }

    @Test
    void clearAllPinsAndClearPerChordConfigsPreserveShowEmbellishmentsFalse() {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
            ChordIdentity emaj7Id = ChordVoicingService.resolveIdentity(emaj7);
            VoicingOption option = svc.optionsForChord(emaj7Id, false).get(0);

            svc.setShowEmbellishments(false);
            assertFalse(svc.showEmbellishments());

            svc.pinOption(emaj7Id, option);
            svc.clearAllPins();
            assertEquals(0, svc.captureSnapshot().pinnedChordCount());
            assertFalse(svc.showEmbellishments(),
                    "clearAllPins() must preserve showEmbellishments == false");

            svc.pinOption(emaj7Id, option);
            svc.clearPerChordConfigsPreservingGlobals();
            assertTrue(svc.captureSnapshot().perChord().isEmpty());
            assertFalse(svc.showEmbellishments(),
                    "clearPerChordConfigsPreservingGlobals() must preserve showEmbellishments == false");
        }
    }

    @Test
    void activeVoicingSeamUpdatesBeforeListenersFireOnPinUnpinAndModeChanges() {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
            ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
            List<ActiveChord> form = List.of(emaj7, gsm);
            ChordIdentity emaj7Id = ChordVoicingService.resolveIdentity(emaj7);

            List<String> observedInChangeListener = new java.util.ArrayList<>();
            List<String> observedInActiveListener = new java.util.ArrayList<>();
            svc.addChangeListener(() -> {
                VoicingOption v = svc.activeVoicing();
                observedInChangeListener.add(v == null ? "null" : v.fretSignature());
            });
            svc.addActiveVoicingListener(() -> {
                VoicingOption v = svc.activeVoicing();
                observedInActiveListener.add(v == null ? "null" : v.fretSignature());
            });

            List<ConveyorCard> cards = svc.updateActiveConveyor(form, 0);
            VoicingOption initialNow = cards.get(0).voicing();
            assertNotNull(initialNow);
            assertEquals(initialNow, svc.activeVoicing());
            assertEquals(List.of(initialNow.fretSignature()), observedInActiveListener);

            // Pick a different voicing to pin; activeVoicing() MUST already reflect it when changeListeners fire!
            VoicingOption alternate = svc.optionsForChord(emaj7Id, false).stream()
                    .filter(o -> !o.fretSignature().equals(initialNow.fretSignature()))
                    .findFirst()
                    .orElseThrow();
            observedInChangeListener.clear();
            observedInActiveListener.clear();

            svc.pinOption(emaj7Id, alternate);
            assertEquals(alternate, svc.activeVoicing());
            assertEquals(List.of(alternate.fretSignature()), observedInChangeListener,
                    "activeVoicing() must be refreshed BEFORE changeListeners run");
            assertEquals(List.of(alternate.fretSignature()), observedInActiveListener);

            // Pure-Java shape projection carries identical fret signature & bounds
            var shape = ChordVoicingService.toFretboardShape(svc.activeVoicing());
            assertEquals(alternate.fretSignature(), shape.fretSignature());
            assertEquals(alternate.lowFret(), shape.lowFret());
            assertEquals(alternate.highFret(), shape.highFret());

            svc.clearActiveConveyor();
            assertEquals(null, svc.activeVoicing());
        }
    }
}
