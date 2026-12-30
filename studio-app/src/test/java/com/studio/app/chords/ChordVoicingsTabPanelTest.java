package com.studio.app.chords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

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
}
