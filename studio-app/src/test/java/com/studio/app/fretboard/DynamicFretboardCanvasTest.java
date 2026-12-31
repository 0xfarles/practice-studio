package com.studio.app.fretboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.fretboard.FretboardOverlayModel;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretboardPaintKey;
import com.studio.harmonic.fretboard.FretboardOverlaySolver;
import com.studio.harmonic.fretboard.FretboardVoicingShape;

class DynamicFretboardCanvasTest {

    @Test
    void paintsAllModesAndRangesReusingStaticNeckCacheAcrossChordAndLookaheadChanges() throws Exception {
        HarmonicKeyContext eDorian = HarmonicKeyContext.parse("E", "Dorian", null);
        ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "m7", null, 1, 0, 0, 4.0);
        ActiveChord a7 = ActiveChord.of(9, "A7", ChordQualityKind.DOM7, "7", null, 1, 1, 0, 4.0);
        FretboardVoicingShape shell = FretboardVoicingShape.ofFrets(new int[] { -1, -1, -1, 7, 5, 7, -1 });

        SwingUtilities.invokeAndWait(() -> {
            DynamicFretboardCanvas canvas = new DynamicFretboardCanvas();
            canvas.setSize(540, 260);
            canvas.doLayout();

            FretboardViewProfileSnapshot basePrefs = FretboardViewProfileSnapshot.defaults();
            applyAndPaint(canvas, em7, a7, eDorian, shell, true, 3.0, false, basePrefs, 540, 260);
            assertEquals(1, canvas.staticNeckBuildCount(), "Initial paint builds static neck once");

            // Chord change + lookahead flip + floor/label/focus changes at same size & fret range -> MUST reuse neck cache!
            for (String floor : List.of(
                    FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC,
                    FretboardViewProfileSnapshot.FLOOR_KEY_MODE,
                    FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES,
                    FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC,
                    FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY)) {
                for (String label : List.of(
                        FretboardViewProfileSnapshot.LABELS_CHORD_DEGREES,
                        FretboardViewProfileSnapshot.LABELS_NOTES,
                        FretboardViewProfileSnapshot.LABELS_KEY_DEGREES,
                        FretboardViewProfileSnapshot.LABELS_OFF)) {
                    FretboardViewProfileSnapshot p = basePrefs.withFloorMode(floor).withLabelMode(label)
                            .withFocusMode(FretboardViewProfileSnapshot.FOCUS_FOLLOW_VOICING);
                    applyAndPaint(canvas, em7, a7, eDorian, shell, true, 1.2, false, p, 540, 260);
                }
            }
            assertEquals(1, canvas.staticNeckBuildCount(),
                    "Static neck BufferedImage must not rebuild across chord, lookahead, floor, or label changes");

            // Changing fret range -> rebuilds static neck once per new range
            applyAndPaint(canvas, a7, em7, eDorian, shell, true, 1.0, false, basePrefs.withFretRange(0, 12), 540, 260);
            assertEquals(2, canvas.staticNeckBuildCount());
            applyAndPaint(canvas, a7, em7, eDorian, shell, true, 1.0, false, basePrefs.withFretRange(0, 22), 540, 260);
            assertEquals(3, canvas.staticNeckBuildCount());

            // Resizing rebuilds static neck once
            canvas.setSize(740, 290);
            applyAndPaint(canvas, a7, em7, eDorian, shell, true, 1.0, false, basePrefs.withFretRange(0, 22), 740, 290);
            assertEquals(4, canvas.staticNeckBuildCount());

            // Audiation blanking renders cleanly
            applyAndPaint(canvas, a7, em7, eDorian, shell, true, 1.0, true, basePrefs, 740, 290);

            // Fret header hit test maps left/middle/right clicks to valid frets in range,
            // and vertical margins keep the neck centered with breathing room above & below
            applyAndPaint(canvas, em7, a7, eDorian, shell, false, -1.0, false, basePrefs, 540, 260);
            canvas.setSize(540, 260);
            int hdrY = canvas.headerCenterY();
            assertTrue(hdrY >= 24, "Expected vertical breathing margin above fret header, got hdrY=" + hdrY);
            assertEquals(0, canvas.hitTestFretHeader(new Point(42, hdrY)), "Open column header click must hit fret 0");
            int midHit = canvas.hitTestFretHeader(new Point(280, hdrY));
            assertTrue(midHit >= 6 && midHit <= 9, "Mid-neck header click expected near fret 7-8, got " + midHit);
            assertEquals(-1, canvas.hitTestFretHeader(new Point(280, 140)), "Click inside strings must not trigger header");
        });
    }

    private static void applyAndPaint(
            DynamicFretboardCanvas canvas,
            ActiveChord active,
            ActiveChord next,
            HarmonicKeyContext ctx,
            FretboardVoicingShape voicing,
            boolean playing,
            double beatsUntilChange,
            boolean audiationBlanked,
            FretboardViewProfileSnapshot prefs,
            int w,
            int h
    ) {
        FretboardOverlayModel model = FretboardOverlaySolver.solve(
                active, next, ctx, voicing, playing, beatsUntilChange, 120, audiationBlanked, prefs, List.of());
        FretboardPaintKey key = FretboardOverlaySolver.buildPaintKey(
                active, next, model.lookaheadActive(), voicing, model.focusWindow(),
                model.effectiveKeyContext(), model.borrowedChord(), prefs, audiationBlanked, 0L);
        canvas.setOverlay(model, key);
        BufferedImage img = new BufferedImage(w * 2, h * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.scale(2.0, 2.0);
        canvas.paint(g2);
        g2.dispose();
    }
}
