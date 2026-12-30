package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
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
}
