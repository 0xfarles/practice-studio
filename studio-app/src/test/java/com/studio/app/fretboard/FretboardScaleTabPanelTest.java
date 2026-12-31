package com.studio.app.fretboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.model.MusicalMode;
import com.studio.app.chords.ChordVoicingService;
import com.studio.app.chords.VoicingOption;
import com.studio.events.ActiveChord;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.harmonic.realloops.RealLoopChordParser;

class FretboardScaleTabPanelTest {

    @Test
    void toolbarWrapsWithoutOverlapAndControlsSyncViewServiceAndActiveVoicing() throws Exception {
        ActiveChord em7 = RealLoopChordParser.parseChord("Em7", 1, 0, 0, 4);
        ActiveChord e7 = RealLoopChordParser.parseChord("E7", 1, 1, 0, 4);
        List<ActiveChord> form = List.of(em7, e7);

        try (ChordVoicingService voicingSvc = new ChordVoicingService()) {
            FretboardViewService fretSvc = new FretboardViewService();
            FretboardScaleTabPanel[] holder = new FretboardScaleTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new FretboardScaleTabPanel(fretSvc, voicingSvc));
            FretboardScaleTabPanel tab = holder[0];
            try {
                // 1. Toolbar wraps without overlapping controls at full & narrow widths
                for (int width : new int[] { 780, 540, 440 }) {
                    SwingUtilities.invokeAndWait(() -> {
                        tab.setSize(width, 320);
                        tab.validate();
                        tab.doLayout();
                        Container toolbar = (Container) tab.getComponent(0);
                        toolbar.doLayout();
                        Component[] items = toolbar.getComponents();
                        for (int i = 0; i < items.length; i++) {
                            if (!items[i].isVisible()) {
                                continue;
                            }
                            var a = items[i].getBounds();
                            assertTrue(a.width > 0 && a.height > 0,
                                    "Visible control " + i + " must have non-zero bounds at width=" + width);
                            for (int j = i + 1; j < items.length; j++) {
                                if (!items[j].isVisible()) {
                                    continue;
                                }
                                var b = items[j].getBounds();
                                assertFalse(a.intersects(b),
                                        "Toolbar controls " + i + " " + a + " and " + j + " " + b
                                                + " overlap at width=" + width);
                            }
                        }
                    });
                }

                // 2. Diatonic Em7 in E Dorian -> status pill shows E Dorian · ★ C#, Borrowed hidden
                SwingUtilities.invokeAndWait(() -> {
                    voicingSvc.updateActiveConveyor(form, 0);
                    tab.onSectionContextChanged("E", "Dorian", null);
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "E Dorian Jam", em7, e7, 0, 2, 112, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 1L), form);
                    assertTrue(tab.keyContextPillText().contains("E Dorian"));
                    assertTrue(tab.keyContextPillText().contains("C#"));
                    assertFalse(tab.isBorrowedBadgeVisible());
                    assertNotNull(tab.currentModel().activeVoicing());

                    // 3. Pinning an alternate voicing in ChordVoicingService immediately updates Tab B's voicing & Follow Voicing
                    fretSvc.setFocusMode(FretboardViewProfileSnapshot.FOCUS_FOLLOW_VOICING);
                    var em7Id = ChordVoicingService.resolveIdentity(em7);
                    VoicingOption highShape = voicingSvc.optionsForChord(em7Id, false).stream()
                            .filter(o -> o.lowFret() >= 9)
                            .findFirst()
                            .orElseThrow();
                    voicingSvc.pinOption(em7Id, highShape);
                    assertEquals(highShape.fretSignature(), tab.currentModel().activeVoicing().fretSignature());
                    assertTrue(tab.currentModel().focusWindow().minFret() >= 7);

                    // 4. Borrowed E7 in A Aeolian turns on Borrowed badge
                    tab.onSectionContextChanged("A", "Aeolian", null);
                    voicingSvc.updateActiveConveyor(form, 1);
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "A Minor Jam", e7, em7, 1, 2, 112, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 2L), form);
                    assertTrue(tab.isBorrowedBadgeVisible(), "Borrowed E7 in A Aeolian must show Borrowed badge");

                    // 5. Clicking top fret-header strip activates Custom Zone and clicking again clears back to Full
                    tab.setSize(600, 320);
                    tab.doLayout();
                    tab.canvas().setSize(588, 270);
                    int hdrY = tab.canvas().headerCenterY();
                    tab.canvas().dispatchEvent(new MouseEvent(tab.canvas(), MouseEvent.MOUSE_PRESSED,
                            System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 280, hdrY, 1, false,
                            MouseEvent.BUTTON1));
                    assertEquals(FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE, fretSvc.captureSnapshot().focusMode());
                    tab.canvas().dispatchEvent(new MouseEvent(tab.canvas(), MouseEvent.MOUSE_PRESSED,
                            System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 280, hdrY, 1, false,
                            MouseEvent.BUTTON1));
                    assertEquals(FretboardViewProfileSnapshot.FOCUS_FULL, fretSvc.captureSnapshot().focusMode());

                    // 6. View popover builds cleanly and mutates settings
                    JPopupMenu menu = tab.buildViewPopoverMenu();
                    boolean clicked22 = false;
                    boolean toggledArrows = false;
                    for (Component c : menu.getComponents()) {
                        if (c instanceof JRadioButtonMenuItem r && r.getText().startsWith("0–22")) {
                            r.doClick();
                            clicked22 = true;
                        } else if (c instanceof JCheckBoxMenuItem cb && cb.getText().contains("Voice-Leading")) {
                            cb.doClick();
                            toggledArrows = true;
                        }
                    }
                    assertTrue(clicked22 && toggledArrows);
                    assertEquals(22, fretSvc.captureSnapshot().endFret());
                    assertFalse(fretSvc.captureSnapshot().showVoiceLeadArrows());

                    // 7. Offscreen paint completes cleanly
                    BufferedImage img = new BufferedImage(600, 320, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = img.createGraphics();
                    tab.paint(g2);
                    g2.dispose();
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    @Test
    void borrowedBadgeNeverReflowsOrShiftsCanvasBoundsAcross540To900Px() throws Exception {
        ActiveChord am = RealLoopChordParser.parseChord("Am", null, 0, 0, 4);
        ActiveChord e7 = RealLoopChordParser.parseChord("E7", null, 1, 0, 4);
        List<ActiveChord> form = List.of(am, e7);

        try (ChordVoicingService voicingSvc = new ChordVoicingService()) {
            FretboardViewService fretSvc = new FretboardViewService();
            FretboardScaleTabPanel[] holder = new FretboardScaleTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new FretboardScaleTabPanel(fretSvc, voicingSvc));
            FretboardScaleTabPanel tab = holder[0];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    tab.onSectionContextChanged("A", "Natural Minor", null);
                    for (int width = 540; width <= 900; width += 2) {
                        tab.setSize(width, 320);

                        voicingSvc.updateActiveConveyor(form, 0);
                        tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                                "A Minor", am, e7, 0, 2, 115, 4,
                                HarmonicSource.REAL_STEM_LOOPER, false, 10L + width), form);
                        assertFalse(tab.isBorrowedBadgeVisible());
                        tab.validate();
                        tab.doLayout();
                        var diatonicBounds = tab.canvas().getBounds();

                        voicingSvc.updateActiveConveyor(form, 1);
                        tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                                "A Minor", e7, am, 1, 2, 115, 4,
                                HarmonicSource.REAL_STEM_LOOPER, false, 20L + width), form);
                        assertTrue(tab.isBorrowedBadgeVisible());
                        tab.validate();
                        tab.doLayout();
                        var borrowedBounds = tab.canvas().getBounds();

                        assertEquals(diatonicBounds, borrowedBounds,
                                "Borrowed badge must never jump or resize canvas at width=" + width);
                    }
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    @Test
    void susColourVoicingPinnedOnMajorChordOutlinesAllFrettedNotesWithIntervalLabels() throws Exception {
        ActiveChord dMaj = RealLoopChordParser.parseChord("D", null, 0, 0, 4);
        List<ActiveChord> form = List.of(dMaj);

        try (ChordVoicingService voicingSvc = new ChordVoicingService()) {
            FretboardViewService fretSvc = new FretboardViewService();
            FretboardScaleTabPanel[] holder = new FretboardScaleTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new FretboardScaleTabPanel(fretSvc, voicingSvc));
            FretboardScaleTabPanel tab = holder[0];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    var dId = ChordVoicingService.resolveIdentity(dMaj);
                    // Find a sus colour voicing option containing a non-chord tone (e.g. 2nd or 4th)
                    VoicingOption susOpt = voicingSvc.optionsForChord(dId, false).stream()
                            .filter(o -> {
                                var shape = ChordVoicingService.toFretboardShape(o);
                                int nonChord = 0;
                                for (int s = 1; s <= 6; s++) {
                                    int f = shape.fretOn(s);
                                    if (f >= 0) {
                                        int pc = com.studio.harmonic.fretboard.FretboardOverlaySolver.pitchClassAt(s, f);
                                        if (!dMaj.containsPitchClass(pc)) {
                                            nonChord++;
                                        }
                                    }
                                }
                                return nonChord > 0;
                            })
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Expected at least one sus colour voicing on D major"));

                    var susShape = ChordVoicingService.toFretboardShape(susOpt);
                    int frettedCount = 0;
                    for (int s = 1; s <= 6; s++) {
                        if (susShape.fretOn(s) >= 0) {
                            frettedCount++;
                        }
                    }

                    voicingSvc.pinOption(dId, susOpt);
                    voicingSvc.updateActiveConveyor(form, 0);
                    tab.onSectionContextChanged("D", "Major", null);
                    tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                            "D Major", dMaj, null, 0, 1, 115, 4,
                            HarmonicSource.REAL_STEM_LOOPER, false, 1L), form);

                    tab.setSize(640, 320);
                    tab.doLayout();
                    BufferedImage img = new BufferedImage(640, 320, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = img.createGraphics();
                    tab.paint(g2);
                    g2.dispose();

                    assertEquals(frettedCount, tab.canvas().lastOutlinedVoicingCount(),
                            "Every fretted note of a sus colour voicing must receive an outline ring");
                    long labelledNonChordVoicing = tab.currentModel().cells().stream()
                            .filter(c -> c.isActiveVoicingNote()
                                    && c.chordRole() == com.studio.harmonic.fretboard.FretboardOverlayModel.ChordToneRole.NONE
                                    && !c.label().isBlank())
                            .count();
                    assertTrue(labelledNonChordVoicing > 0,
                            "Non-chord voicing colour notes must carry an interval label");
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    @Test
    void keyOverridePopoverPreselectsAllEightMusicalModesAndRoundTripsStoredOverrides() throws Exception {
        try (ChordVoicingService voicingSvc = new ChordVoicingService()) {
            FretboardViewService fretSvc = new FretboardViewService();
            FretboardScaleTabPanel[] holder = new FretboardScaleTabPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new FretboardScaleTabPanel(fretSvc, voicingSvc));
            FretboardScaleTabPanel tab = holder[0];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    // 1. Every one of the 8 MusicalMode values preselects accurately in Mode submenu
                    for (MusicalMode mode : MusicalMode.values()) {
                        fretSvc.clearKeyOverride();
                        tab.onSectionContextChanged("A", mode.displayName(), null);
                        JPopupMenu menu = tab.buildViewPopoverMenu();
                        JMenu modeMenu = findSubmenu(menu, "Mode");
                        assertNotNull(modeMenu, "Expected Mode submenu");
                        String selectedMode = selectedRadioText(modeMenu);
                        assertEquals(mode.displayName(), selectedMode,
                                "Mode submenu must preselect " + mode.displayName());
                    }

                    // 2. Picking Tonic on a Natural Minor section applies Natural Minor (not Major) in one click
                    fretSvc.clearKeyOverride();
                    tab.onSectionContextChanged("A", "Natural Minor", null);
                    JPopupMenu natMinMenu = tab.buildViewPopoverMenu();
                    JMenu tonicMenu = findSubmenu(natMinMenu, "Tonic");
                    assertNotNull(tonicMenu, "Expected Tonic submenu");
                    clickRadio(tonicMenu, "G");
                    assertEquals("G", fretSvc.captureSnapshot().keyOverrideTonic());
                    assertEquals("Natural Minor", fretSvc.captureSnapshot().keyOverrideMode());

                    // 3. Stored override with alias spelling ("C#", "Aeolian") round-trips into Db + Natural Minor
                    fretSvc.setKeyOverride("C#", "Aeolian");
                    JPopupMenu roundTripMenu = tab.buildViewPopoverMenu();
                    assertEquals("Db", selectedRadioText(findSubmenu(roundTripMenu, "Tonic")));
                    assertEquals("Natural Minor", selectedRadioText(findSubmenu(roundTripMenu, "Mode")));
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    private static JMenu findSubmenu(JPopupMenu menu, String text) {
        for (Component c : menu.getComponents()) {
            if (c instanceof JMenu m && text.equals(m.getText())) {
                return m;
            }
        }
        return null;
    }

    private static String selectedRadioText(JMenu submenu) {
        for (int i = 0; i < submenu.getItemCount(); i++) {
            var item = submenu.getItem(i);
            if (item instanceof JRadioButtonMenuItem r && r.isSelected()) {
                return r.getText();
            }
        }
        return null;
    }

    private static void clickRadio(JMenu submenu, String text) {
        for (int i = 0; i < submenu.getItemCount(); i++) {
            var item = submenu.getItem(i);
            if (item instanceof JRadioButtonMenuItem r && text.equals(r.getText())) {
                r.doClick();
                return;
            }
        }
        throw new AssertionError("Radio item not found: " + text);
    }
}
