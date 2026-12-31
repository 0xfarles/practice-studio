package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.studio.app.chords.ChordVoicingService;
import com.studio.app.chords.ChordVoicingsTabPanel;
import com.studio.app.fretboard.FretboardScaleTabPanel;
import com.studio.app.fretboard.FretboardViewService;
import com.studio.events.ActiveChord;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.harmonic.realloops.RealLoopChordParser;

/**
 * Verifies Finding 8 / Q3.1 (A7): HeroCanvas and ConveyorCanvas emit zero repaints
 * while playback is stopped and use small dirty rectangles during steady playback.
 */
class CanvasRepaintGatingTest {

    @Test
    void heroAndConveyorEmitZeroRepaintsWhileStoppedAndSmallDirtyRectsWhilePlaying() throws Exception {
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
        List<ActiveChord> form = List.of(emaj7, gsm);

        try (ChordVoicingService svc = new ChordVoicingService()) {
            HarmonicHeroPanel[] heroHolder = new HarmonicHeroPanel[1];
            ChordVoicingsTabPanel[] tabHolder = new ChordVoicingsTabPanel[1];

            SwingUtilities.invokeAndWait(() -> {
                HarmonicHeroPanel hero = new HarmonicHeroPanel();
                hero.setSize(760, 220);
                hero.doLayout();
                ChordVoicingsTabPanel tab = new ChordVoicingsTabPanel(svc);
                tab.setSize(760, 330);
                tab.doLayout();

                StudioEvent.ChordChangedEvent chordEv = new StudioEvent.ChordChangedEvent(
                        "Groove in B", emaj7, gsm, 0, 2, 115, 4,
                        HarmonicSource.REAL_STEM_LOOPER, false, 1L);
                StudioEvent.BeatTickEvent stoppedTick = new StudioEvent.BeatTickEvent(
                        0, 0, 0, 0, 0.0, 4.0, 115, false, false, 2L);

                hero.onChordChanged(chordEv, form);
                hero.onBeatTick(stoppedTick);
                tab.onChordChanged(chordEv, form);
                tab.onBeatTick(stoppedTick);

                // Paint once so dirty-rectangle geometry is initialized
                paintOffscreen(hero, 760, 220);
                paintOffscreen(tab, 760, 330);

                heroHolder[0] = hero;
                tabHolder[0] = tab;
            });

            HarmonicHeroPanel hero = heroHolder[0];
            ChordVoicingsTabPanel tab = tabHolder[0];
            try {
                List<Rectangle> heroDirty = new ArrayList<>();
                List<Rectangle> conveyorDirty = new ArrayList<>();
                SwingUtilities.invokeAndWait(() -> {
                    RepaintManager prev = RepaintManager.currentManager(hero);
                    RepaintManager spy = new RepaintManager() {
                        @Override
                        public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
                            String name = c.getClass().getSimpleName();
                            if ("HeroCanvas".equals(name)) {
                                heroDirty.add(new Rectangle(x, y, w, h));
                            } else if ("ConveyorCanvas".equals(name)) {
                                conveyorDirty.add(new Rectangle(x, y, w, h));
                            }
                            super.addDirtyRegion(c, x, y, w, h);
                        }
                    };
                    RepaintManager.setCurrentManager(spy);
                    try {
                        // 1. Send 60 identical stopped BeatTickEvents (1 second at 60 Hz): MUST trigger 0 repaints!
                        for (int i = 0; i < 60; i++) {
                            StudioEvent.BeatTickEvent tick = new StudioEvent.BeatTickEvent(
                                    0, 0, 0, 0, 0.0, 4.0, 115, false, false, 100L + i);
                            hero.onBeatTick(tick);
                            tab.onBeatTick(tick);
                        }
                        assertEquals(0, heroDirty.size(),
                                "HeroCanvas must emit zero repaints while stopped");
                        assertEquals(0, conveyorDirty.size(),
                                "ConveyorCanvas must emit zero repaints while stopped");

                        // 2. While playing (outside 2-beat urgency window), transitions repaint once
                        hero.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 100, 0, 1, 0.25, 3.0, 115, true, false, 200L));
                        tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 100, 0, 1, 0.25, 3.0, 115, true, false, 200L));

                        assertEquals(1, heroDirty.size(), "HeroCanvas should repaint once when playing state changes");
                        assertEquals(1, conveyorDirty.size(), "ConveyorCanvas should repaint once when playing state changes");

                        // Second identical tick while playing -> zero redundant repaints
                        hero.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 100, 0, 1, 0.25, 3.0, 115, true, false, 201L));
                        tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 100, 0, 1, 0.25, 3.0, 115, true, false, 201L));
                        assertEquals(1, heroDirty.size(), "Identical playing tick must not repaint HeroCanvas");
                        assertEquals(1, conveyorDirty.size(), "Identical playing tick must not repaint ConveyorCanvas");

                        // Beat-only change outside 2-beat countdown -> HeroCanvas repaints ONLY top beatHeaderRect
                        heroDirty.clear();
                        hero.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 200, 0, 2, 0.0, 2.5, 115, true, false, 202L));
                        assertEquals(1, heroDirty.size());
                        Rectangle heroHeaderRect = heroDirty.get(0);
                        assertTrue(heroHeaderRect.height <= 40,
                                "HeroCanvas beat-only tick should dirty only top header strip, got " + heroHeaderRect);

                        // Countdown-only change inside final 2 beats -> HeroCanvas repaints ONLY small countdownRect
                        heroDirty.clear();
                        hero.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 250, 0, 2, 0.5, 1.8, 115, true, false, 203L));
                        assertEquals(1, heroDirty.size());
                        Rectangle heroCountdownRect = heroDirty.get(0);
                        assertTrue(heroCountdownRect.width <= 220 && heroCountdownRect.height <= 30,
                                "HeroCanvas countdown-only tick should dirty only UP NEXT bar, got " + heroCountdownRect);

                        // Steady tick on ConveyorCanvas outside urgency bar (pulse + tenths) -> thin top strip only
                        conveyorDirty.clear();
                        tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                0, 210, 0, 1, 0.50, 2.9, 115, true, false, 204L));
                        assertEquals(1, conveyorDirty.size());
                        Rectangle convRect = conveyorDirty.get(0);
                        assertTrue(convRect.height <= 30,
                                "ConveyorCanvas steady tick should dirty only top pulse/countdown strip, got " + convRect);
                    } finally {
                        RepaintManager.setCurrentManager(prev);
                    }
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    private static void paintOffscreen(JComponent comp, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        comp.paint(g2);
        g2.dispose();
    }

    @Test
    void dynamicFretboardEmitsZeroRepaintsWhileStoppedAndZeroOnSteadyBeatsOutsideLookaheadFlip() throws Exception {
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
        List<ActiveChord> form = List.of(emaj7, gsm);

        try (ChordVoicingService voicingSvc = new ChordVoicingService()) {
            FretboardViewService fretSvc = new FretboardViewService();
            FretboardScaleTabPanel[] tabHolder = new FretboardScaleTabPanel[1];

            SwingUtilities.invokeAndWait(() -> {
                voicingSvc.updateActiveConveyor(form, 0);
                FretboardScaleTabPanel tab = new FretboardScaleTabPanel(fretSvc, voicingSvc);
                tab.setSize(540, 320);
                tab.doLayout();
                tab.onSectionContextChanged("B", "Ionian", null);
                tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                        "Groove in B", emaj7, gsm, 0, 2, 115, 4,
                        HarmonicSource.REAL_STEM_LOOPER, false, 1L), form);
                tab.onBeatTick(new StudioEvent.BeatTickEvent(0, 0, 0, 0, 0.0, 4.0, 115, false, false, 2L));
                paintOffscreen(tab, 540, 320);
                tabHolder[0] = tab;
            });

            FretboardScaleTabPanel tab = tabHolder[0];
            try {
                List<Rectangle> fretboardDirty = new ArrayList<>();
                SwingUtilities.invokeAndWait(() -> {
                    RepaintManager prev = RepaintManager.currentManager(tab);
                    RepaintManager spy = new RepaintManager() {
                        @Override
                        public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
                            if ("DynamicFretboardCanvas".equals(c.getClass().getSimpleName())) {
                                fretboardDirty.add(new Rectangle(x, y, w, h));
                            }
                            super.addDirtyRegion(c, x, y, w, h);
                        }
                    };
                    RepaintManager.setCurrentManager(spy);
                    try {
                        // 1. 60 stopped ticks (1 s @ 60 Hz) -> 0 repaints
                        for (int i = 0; i < 60; i++) {
                            tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                    0, 0, 0, 0, 0.0, 4.0, 115, false, false, 100L + i));
                        }
                        assertEquals(0, fretboardDirty.size(),
                                "DynamicFretboardCanvas must emit zero repaints while stopped");

                        // 2. 30 playing steady beats outside the 2-beat lookahead window -> 0 repaints
                        for (int i = 0; i < 30; i++) {
                            double beatsRemaining = 3.9 - (i * 0.05); // 3.9 .. 2.45 (> 2.0)
                            tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                    i * 10, i * 10, 0, i % 4, (i % 10) * 0.1,
                                    beatsRemaining, 115, true, false, 200L + i));
                        }
                        assertEquals(0, fretboardDirty.size(),
                                "DynamicFretboardCanvas must emit zero repaints on steady beats outside lookahead");

                        // 3. Single tick crossing into lookahead window (<= 2.0 beats) -> exactly 1 repaint
                        tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                400, 400, 0, 2, 0.05, 1.95, 115, true, false, 300L));
                        assertEquals(1, fretboardDirty.size(),
                                "Lookahead false->true transition must repaint exactly once");

                        // 4. 20 subsequent ticks inside lookahead window -> 0 additional repaints
                        for (int i = 1; i <= 20; i++) {
                            double beatsRemaining = 1.95 - (i * 0.08);
                            tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                    400 + i * 10, 400 + i * 10, 0, 3, (i % 10) * 0.1,
                                    beatsRemaining, 115, true, false, 300L + i));
                        }
                        assertEquals(1, fretboardDirty.size(),
                                "Steady ticks inside active lookahead window must not trigger redundant repaints");

                        // 5. Chord change immediately resets lookahead (no stale ghosts/arrows) and repaints once
                        voicingSvc.updateActiveConveyor(form, 1);
                        tab.onChordChanged(new StudioEvent.ChordChangedEvent(
                                "Groove in B", gsm, emaj7, 1, 2, 115, 4,
                                HarmonicSource.REAL_STEM_LOOPER, false, 400L), form);
                        assertFalse(tab.currentModel().lookaheadActive(),
                                "ChordChangedEvent must immediately clear lookaheadActive before the next BeatTickEvent");
                        assertTrue(tab.currentModel().voiceLeadingNudges().isEmpty(),
                                "ChordChangedEvent must not leave stale voice-leading arrows");
                        assertEquals(2, fretboardDirty.size(),
                                "ChordChangedEvent must repaint fretboard once");

                        // 6. Immediately following first tick of new chord -> 0 additional repaints
                        tab.onBeatTick(new StudioEvent.BeatTickEvent(
                                600, 600, 1, 0, 0.02, 3.98, 115, true, false, 401L));
                        assertEquals(2, fretboardDirty.size(),
                                "First beat tick after chord change must not trigger a second solve/repaint");
                    } finally {
                        RepaintManager.setCurrentManager(prev);
                    }
                });
            } finally {
                SwingUtilities.invokeAndWait(tab::close);
            }
        }
    }

    @Test
    void hiddenFretboardTabSkipsRepaintsWhileChordsTabIsSelected() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
        List<ActiveChord> form = List.of(emaj7, gsm);

        try (ChordVoicingService voicingSvc = new ChordVoicingService()) {
            FretboardViewService fretSvc = new FretboardViewService();
            javax.swing.JFrame[] frameHolder = new javax.swing.JFrame[1];
            LowerStageDeckPanel[] deckHolder = new LowerStageDeckPanel[1];
            FretboardScaleTabPanel[] fretHolder = new FretboardScaleTabPanel[1];

            SwingUtilities.invokeAndWait(() -> {
                ChordVoicingsTabPanel chordsTab = new ChordVoicingsTabPanel(voicingSvc);
                LowerStageDeckPanel deck = new LowerStageDeckPanel(chordsTab);
                FretboardScaleTabPanel fretTab = new FretboardScaleTabPanel(fretSvc, voicingSvc);
                deck.mountFretboardComponent(fretTab);
                // Tab 0 ("Chords") is active; Tab 1 ("Fretboard") is hidden in a displayable hierarchy
                deck.tabs().setSelectedIndex(0);

                javax.swing.JFrame frame = new javax.swing.JFrame();
                frame.add(deck);
                frame.pack(); // creates peer (isDisplayable == true) without showing window on screen

                frameHolder[0] = frame;
                deckHolder[0] = deck;
                fretHolder[0] = fretTab;
            });

            try {
                List<Rectangle> hiddenDirty = new ArrayList<>();
                SwingUtilities.invokeAndWait(() -> {
                    FretboardScaleTabPanel fretTab = fretHolder[0];
                    assertTrue(fretTab.canvas().isDisplayable() && !fretTab.canvas().isShowing(),
                            "Precondition: Tab 2 canvas is displayable but hidden behind Tab 1");

                    RepaintManager prev = RepaintManager.currentManager(fretTab);
                    RepaintManager spy = new RepaintManager() {
                        @Override
                        public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
                            if ("DynamicFretboardCanvas".equals(c.getClass().getSimpleName())) {
                                hiddenDirty.add(new Rectangle(x, y, w, h));
                            }
                            super.addDirtyRegion(c, x, y, w, h);
                        }
                    };
                    RepaintManager.setCurrentManager(spy);
                    try {
                        voicingSvc.updateActiveConveyor(form, 0);
                        fretTab.onChordChanged(new StudioEvent.ChordChangedEvent(
                                "Groove in B", emaj7, gsm, 0, 2, 115, 4,
                                HarmonicSource.REAL_STEM_LOOPER, false, 1L), form);
                        fretTab.onBeatTick(new StudioEvent.BeatTickEvent(
                                100, 100, 0, 2, 0.1, 1.5, 115, true, false, 2L));
                        voicingSvc.updateActiveConveyor(form, 1);
                        fretTab.onChordChanged(new StudioEvent.ChordChangedEvent(
                                "Groove in B", gsm, emaj7, 1, 2, 115, 4,
                                HarmonicSource.REAL_STEM_LOOPER, false, 3L), form);

                        assertEquals(0, hiddenDirty.size(),
                                "Hidden Fretboard tab must skip all canvas repaints while Chords tab is active");
                        // Lightweight model state still stays fresh for instant display when user switches tabs!
                        assertEquals("G#m", fretTab.currentModel().activeChord().symbol());
                    } finally {
                        RepaintManager.setCurrentManager(prev);
                    }
                });
            } finally {
                SwingUtilities.invokeAndWait(() -> {
                    deckHolder[0].close();
                    frameHolder[0].dispose();
                });
            }
        }
    }
}
