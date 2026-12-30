package com.studio.app.chords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.harmonic.realloops.RealLoopChordParser;

class ChordVoicingsTabPanelTest {

    @Test
    void conveyorFollowsProgressionBlanksOnAudiationCollapsesOptionsAndPaintsAllLabelModes() throws Exception {
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
        ActiveChord fSharpAdd11 = RealLoopChordParser.parseChord("F#add11", 3, 2, 0, 4);
        ActiveChord bAdd11 = RealLoopChordParser.parseChord("Badd11", 3, 3, 0, 4);
        List<ActiveChord> form = List.of(emaj7, gsm, fSharpAdd11, bAdd11);

        try (ChordVoicingService svc = new ChordVoicingService()) {
            ChordVoicingsTabPanel[] holder = new ChordVoicingsTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new ChordVoicingsTabPanel(svc));
            ChordVoicingsTabPanel tab = holder[0];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    tab.onSectionContextChanged("B", "Major", null);
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "Groove in B", emaj7, gsm, 0, 4, 115, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 1L), form);
                    tab.onBeatTick(new StudioEvent.BeatTickEvent(0, 384, 0, 0, 0.2, 1.5, 115, true, false, 2L));
                });

                SwingUtilities.invokeAndWait(() -> {
                    assertEquals(4, tab.visibleConveyorCards().size());
                    assertEquals("Emaj7", tab.visibleConveyorCards().get(0).identity().displaySymbol());
                    assertEquals("G#m", tab.visibleConveyorCards().get(1).identity().displaySymbol());
                    assertFalse(tab.visibleCurrentOptions().isEmpty());
                    assertTrue(tab.isOptionsStripExpanded());
                    assertTrue(tab.isShowEmbellishments());

                    // Toggling H/P off suppresses embellishments & persists in snapshot
                    var nowCard = tab.visibleConveyorCards().get(0);
                    assertFalse(svc.embellishmentsFor(nowCard.voicing(), nowCard.identity(), 2).isEmpty());
                    tab.setShowEmbellishments(false);
                    assertFalse(svc.captureSnapshot().embellishmentsEnabled());
                    assertTrue(svc.embellishmentsFor(nowCard.voicing(), nowCard.identity(), 2).isEmpty());
                    tab.setShowEmbellishments(true);
                    assertTrue(svc.captureSnapshot().embellishmentsEnabled());

                    // Advance progression to G#m -> conveyor shifts right-to-left (G#m is now slot 0!)
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "Groove in B", gsm, fSharpAdd11, 1, 4, 115, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 3L), form);
                    assertEquals("G#m", tab.visibleConveyorCards().get(0).identity().displaySymbol());
                    assertEquals("F#add11", tab.visibleConveyorCards().get(1).identity().displaySymbol());

                    // Collapse bottom options strip -> stays collapsed cleanly
                    tab.setOptionsStripExpanded(false);
                });
                SwingUtilities.invokeAndWait(() -> assertFalse(tab.isOptionsStripExpanded()));
                SwingUtilities.invokeAndWait(() -> tab.setOptionsStripExpanded(true));

                // Render offscreen across all 3 label modes without exceptions
                for (String labelMode : List.of(
                        ChordViewProfileSnapshot.LABELS_INTERVALS,
                        ChordViewProfileSnapshot.LABELS_NOTES,
                        ChordViewProfileSnapshot.LABELS_DOTS)) {
                    SwingUtilities.invokeAndWait(() -> {
                        var snap = svc.captureSnapshot();
                        svc.setGlobals(snap.defaultViewMode(), snap.defaultStringSet(), snap.includeSusOptions(),
                                labelMode, snap.autoVoiceLead(), true, snap.conveyorCount());
                        tab.setSize(760, 330);
                        tab.doLayout();
                        BufferedImage img = new BufferedImage(760, 330, BufferedImage.TYPE_INT_ARGB);
                        Graphics2D g2 = img.createGraphics();
                        tab.paint(g2);
                        g2.dispose();
                    });
                }

                // Audiation Lock blanks chord view
                SwingUtilities.invokeAndWait(() -> {
                    tab.onAudiationChanged(new StudioEvent.AudiationVisibilityEvent(true, true, false, 4, 8, 4L));
                    assertTrue(tab.isAudiationBlanked());
                    assertFalse(tab.isOptionsStripExpanded());
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    /** Test 12 (Finding 6, Q4.2): hovering inside the options strip freezes its chord so a press pins the held chord. */
    @Test
    void optionsStripFreezesWhilePointerIsInsideAndPinsHeldChordAcrossChordChange() throws Exception {
        ActiveChord am9 = RealLoopChordParser.parseChord("Am9", 6, 0, 0, 2); // 1.09 s at 110 BPM
        ActiveChord bm7 = RealLoopChordParser.parseChord("Bm7", 6, 0, 2, 1); // 0.55 s at 110 BPM
        ActiveChord d6 = RealLoopChordParser.parseChord("D6", 6, 1, 0, 2);   // 1.09 s at 110 BPM
        List<ActiveChord> form = List.of(am9, bm7, d6);

        try (ChordVoicingService svc = new ChordVoicingService()) {
            ChordVoicingsTabPanel[] holder = new ChordVoicingsTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new ChordVoicingsTabPanel(svc));
            ChordVoicingsTabPanel tab = holder[0];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    tab.setSize(760, 330);
                    tab.doLayout();
                    tab.onSectionContextChanged("A", "Dorian", null);
                    tab.onBeatTick(new StudioEvent.BeatTickEvent(0, 0, 0, 0, 0.1, 1.8, 110, true, false, 1L));
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "Elizabeth Reed", am9, bm7, 0, 3, 110, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 2L), form);

                    Component strip = findOptionsStripCanvas(tab);
                    assertTrue(strip != null, "Options strip canvas must exist");
                    String expectedAm9Fret = tab.visibleCurrentOptions().get(0).fretSignature();

                    // Pointer enters options strip while Am9 is displayed
                    strip.dispatchEvent(new MouseEvent(strip, MouseEvent.MOUSE_ENTERED,
                            System.currentTimeMillis(), 0, 20, 20, 0, false));

                    // Chord advances to D6 (>= 1.0 s so even without short-chord filter, strip would move if unfrozen)
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "Elizabeth Reed", d6, am9, 2, 3, 110, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 3L), form);

                    // Conveyor advanced to D6, but pointer is still inside options strip -> click pins held Am9!
                    assertEquals("D6", tab.visibleConveyorCards().get(0).identity().displaySymbol());
                    strip.dispatchEvent(new MouseEvent(strip, MouseEvent.MOUSE_PRESSED,
                            System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 20, 20, 1, false,
                            MouseEvent.BUTTON1));

                    assertTrue(svc.configFor(am9).hasPin(),
                            "Click while hovering must pin the held Am9 chord");
                    assertEquals(expectedAm9Fret, svc.configFor(am9).pinnedFrets());
                    assertFalse(svc.configFor(d6).hasPin(),
                            "Click while hovering on held Am9 must NOT pin the newly current D6 chord");
                    assertTrue(tab.isOptionsStripHeld());

                    // Undo banner appears and 1-click Undo restores previous unpinned state
                    assertTrue(tab.isUndoPinBannerVisible());
                    assertTrue(tab.undoPinBannerText().contains("Am9"));
                    tab.triggerUndoLastPin();
                    assertFalse(svc.configFor(am9).hasPin(), "Undo must restore prior unpinned config for Am9");
                    assertFalse(tab.isUndoPinBannerVisible());

                    // Releasing hold catches up to current chord D6
                    tab.releaseHeldStripNow();
                    assertFalse(tab.isOptionsStripHeld());
                    assertEquals("D6", tab.visibleOptionsIdentity().displaySymbol());

                    // When not hovering, strip skips brief <1.0s chord (Bm7 = 1 beat @ 110 BPM = 0.55s)
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "Elizabeth Reed", bm7, d6, 1, 3, 110, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 4L), form);
                    assertEquals("Bm7", tab.visibleConveyorCards().get(0).identity().displaySymbol());
                    assertEquals("D6", tab.visibleOptionsIdentity().displaySymbol(),
                            "Strip must not jump to a 0.55 s chord when nobody is hovering");

                    // Switching to Am9 (2 beats @ 110 BPM = 1.09s >= 1.0s) DOES update the strip
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "Elizabeth Reed", am9, bm7, 0, 3, 110, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 5L), form);
                    assertEquals("Am9", tab.visibleOptionsIdentity().displaySymbol());
                });

                // Scaled nudge: min(160 ms, 20% of chord duration)
                long shortNudge = ChordVoicingsTabPanel.computeSlideDurationNanos(1.0, 110);
                assertTrue(shortNudge > 100_000_000L && shortNudge < 115_000_000L,
                        "1 beat @ 110 BPM (545ms) -> 20% nudge should be ~109ms, got " + shortNudge);
                assertEquals(ChordVoicingsTabPanel.SLIDE_ANIM_NANOS,
                        ChordVoicingsTabPanel.computeSlideDurationNanos(4.0, 110),
                        "4 beats @ 110 BPM -> nudge should cap at 160ms");
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    @Test
    void toolbarWrapsWithoutOverlapWhenPanelNarrowsForAiDrawer() throws Exception {
        try (ChordVoicingService svc = new ChordVoicingService()) {
            ChordVoicingsTabPanel[] holder = new ChordVoicingsTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new ChordVoicingsTabPanel(svc));
            ChordVoicingsTabPanel tab = holder[0];
            try {
                for (int width : new int[] { 780, 510, 420 }) {
                    SwingUtilities.invokeAndWait(() -> {
                        tab.setSize(width, 330);
                        tab.validate();
                        tab.doLayout();
                        Container toolbar = (Container) tab.getComponent(0);
                        toolbar.doLayout();
                        Component[] items = toolbar.getComponents();
                        assertTrue(items.length >= 10, "Expected filter and action toolbar controls");
                        for (int i = 0; i < items.length; i++) {
                            var a = items[i].getBounds();
                            assertTrue(a.width > 0 && a.height > 0,
                                    "Control " + i + " must have non-zero bounds at width=" + width);
                            for (int j = i + 1; j < items.length; j++) {
                                var b = items[j].getBounds();
                                assertFalse(a.intersects(b),
                                        "Toolbar controls " + i + " " + a + " and " + j + " " + b
                                                + " overlap at width=" + width);
                            }
                        }
                    });
                }
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    private static Component findOptionsStripCanvas(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof JScrollPane sp && sp.getViewport() != null) {
                return sp.getViewport().getView();
            }
            if (c instanceof Container child) {
                Component found = findOptionsStripCanvas(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
