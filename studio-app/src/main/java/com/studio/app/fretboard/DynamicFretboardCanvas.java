package com.studio.app.fretboard;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntConsumer;

import javax.swing.BorderFactory;
import javax.swing.JPanel;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.StudioChordBoxPainter;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.harmonic.HarmonicNoteClassifier.NoteClass;
import com.studio.harmonic.fretboard.FretboardOverlayModel;
import com.studio.harmonic.fretboard.FretboardOverlayModel.ChordToneRole;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FloorKind;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FocusWindow;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretCell;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretSpan;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretboardPaintKey;
import com.studio.harmonic.fretboard.FretboardOverlayModel.NextChordRole;
import com.studio.harmonic.fretboard.FretboardOverlayModel.VoiceLeadingNudge;
import com.studio.harmonic.fretboard.FretboardVoicingShape;
import com.studio.harmonic.fretboard.LivePlayedNote;

/**
 * Pure, decoupled horizontal 6-string guitar fretboard canvas rendering immutable
 * {@link FretboardOverlayModel} snapshots.
 *
 * <p>Holds zero references to {@code FretboardScaleTabPanel}, {@code StudioEventBus},
 * or any service so a future floating pop-out viewport can reparent this canvas cleanly.
 *
 * <p>Performance invariants:
 * <ul>
 *   <li>Paint-key gating ({@link FretboardPaintKey}): identical keys skip {@code repaint()}.</li>
 *   <li>Hidden-tab skip: while mounted in a hidden tab ({@code isDisplayable() && !isShowing()}),
 *       repaints and off-screen neck rebuilds are deferred until the tab becomes showing.</li>
 *   <li>Two-layer rendering: static neck/frets/strings/inlays are cached in a Retina-aware
 *       {@link BufferedImage} rebuilt only on resize, DPI change, or fret-range change.</li>
 * </ul>
 */
public final class DynamicFretboardCanvas extends JPanel {

    private static final String[] STRING_LABELS = { "", "e", "B", "G", "D", "A", "E" };
    private static final float[] STRING_STROKES = { 0f, 1.0f, 1.15f, 1.35f, 1.6f, 1.9f, 2.2f };
    private static final Set<Integer> INLAY_FRETS = Set.of(3, 5, 7, 9, 12, 15, 17, 19, 21);

    private static final float[] GHOST_DASH = { 3.5f, 2.5f };
    private static final double OPEN_COL_WEIGHT = 0.78;
    private static final double OUT_OF_FOCUS_ALPHA = 0.18;

    private static final int PAD_X = 8;
    private static final double VERTICAL_MARGIN_PCT = 0.12;
    private static final double MIN_VERTICAL_MARGIN_PX = 8.0;
    private static final double MIN_ROW_SPACING_PX = 16.0;
    private static final double MAX_ROW_SPACING_PX = 28.0;
    private static final int LEFT_LABEL_W = 30;
    private static final int HEADER_H = 22;

    private static final Font FONT_MONO_FALLBACK = new Font(Font.MONOSPACED, Font.BOLD, 10);

    private record StaticNeckKey(int width, int height, int scaleX100, int scaleY100, int startFret, int endFret) {
    }

    private record NeckGeometry(
            int startFret,
            int endFret,
            double gridX,
            double gridW,
            double headerY,
            double neckY,
            double neckH,
            double openColW,
            double fretW,
            double rowSpacing,
            double dotR
    ) {
        double fretLeftX(int fret) {
            if (startFret == 0) {
                return fret == 0 ? gridX : gridX + openColW + (fret - 1) * fretW;
            }
            return gridX + (fret - startFret) * fretW;
        }

        double fretRightX(int fret) {
            return fretLeftX(fret) + ((startFret == 0 && fret == 0) ? openColW : fretW);
        }

        double fretCenterX(int fret) {
            return (fretLeftX(fret) + fretRightX(fret)) * 0.5;
        }

        double stringY(int string) {
            return neckY + (string - 0.5) * rowSpacing;
        }
    }

    private FretboardOverlayModel model = FretboardOverlayModel.empty(FretboardViewProfileSnapshot.defaults(), false);
    private FretboardPaintKey lastPaintKey;
    private boolean dirtyWhileHidden;
    private IntConsumer onFretHeaderClicked;
    private int hoveredHeaderFret = -1;

    // Two-layer Retina-aware static neck cache
    private StaticNeckKey staticNeckKey;
    private BufferedImage staticNeckCache;
    private int staticNeckBuildCount;
    private int lastOutlinedVoicingCount;

    // Cached derived fonts
    private Font cachedBaseFont;
    private int cachedDotFontPx = -1;
    private Font fontFretNum;
    private Font fontFretNumBold;
    private Font fontStringLabel;
    private Font fontDotPrimary;
    private Font fontDotSmall;
    private Font fontAudiation;
    private Font fontWaiting;

    public DynamicFretboardCanvas() {
        setOpaque(true);
        setBackground(ThemeSupport.BG_APP);
        setMinimumSize(new Dimension(420, 170));
        setPreferredSize(new Dimension(540, 260));
        setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true));

        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && dirtyWhileHidden) {
                dirtyWhileHidden = false;
                repaint();
            }
        });

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int hit = hitTestFretHeader(e.getPoint());
                if (hit != hoveredHeaderFret) {
                    hoveredHeaderFret = hit;
                    setCursor(Cursor.getPredefinedCursor(hit >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    repaintHeaderBand();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredHeaderFret != -1) {
                    hoveredHeaderFret = -1;
                    setCursor(Cursor.getDefaultCursor());
                    repaintHeaderBand();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int hit = hitTestFretHeader(e.getPoint());
                if (hit >= 0 && onFretHeaderClicked != null && !model.audiationBlanked()) {
                    onFretHeaderClicked.accept(hit);
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    /** Updates the canvas only when {@code paintKey} differs from the last applied key. */
    public void setOverlay(FretboardOverlayModel nextModel, FretboardPaintKey nextPaintKey) {
        FretboardOverlayModel resolvedModel = nextModel == null
                ? FretboardOverlayModel.empty(FretboardViewProfileSnapshot.defaults(), false)
                : nextModel;
        if (nextPaintKey != null && Objects.equals(this.lastPaintKey, nextPaintKey)) {
            return;
        }
        this.model = resolvedModel;
        this.lastPaintKey = nextPaintKey;
        if (isDisplayable() && !isShowing()) {
            this.dirtyWhileHidden = true;
            return;
        }
        this.dirtyWhileHidden = false;
        repaint();
    }

    public FretboardOverlayModel currentModel() {
        return model;
    }

    public void setOnFretHeaderClicked(IntConsumer listener) {
        this.onFretHeaderClicked = listener;
    }

    int staticNeckBuildCount() {
        return staticNeckBuildCount;
    }

    int lastOutlinedVoicingCount() {
        return lastOutlinedVoicingCount;
    }

    int headerCenterY() {
        if (getWidth() < 40 || getHeight() < 40) {
            return HEADER_H / 2;
        }
        NeckGeometry geo = computeGeometry(getWidth(), getHeight(), model.startFret(), model.endFret());
        return (int) Math.round(geo.headerY() + HEADER_H * 0.5);
    }

    private void repaintHeaderBand() {
        if (getWidth() < 40 || getHeight() < 40) {
            return;
        }
        NeckGeometry geo = computeGeometry(getWidth(), getHeight(), model.startFret(), model.endFret());
        repaint(0, Math.max(0, (int) Math.floor(geo.headerY()) - 2), getWidth(), HEADER_H + 6);
    }

    int hitTestFretHeader(Point p) {
        if (p == null || getWidth() < 80 || getHeight() < 60) {
            return -1;
        }
        NeckGeometry geo = computeGeometry(getWidth(), getHeight(), model.startFret(), model.endFret());
        if (p.y < geo.headerY() - 2 || p.y > geo.neckY() + 2) {
            return -1;
        }
        if (p.x < geo.gridX() || p.x > geo.gridX() + geo.gridW()) {
            return -1;
        }
        for (int f = geo.startFret(); f <= geo.endFret(); f++) {
            if (p.x >= geo.fretLeftX(f) && p.x <= geo.fretRightX(f)) {
                return f;
            }
        }
        return -1;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int w = getWidth();
        int h = getHeight();
        if (w < 40 || h < 40) {
            return;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            NeckGeometry geo = computeGeometry(w, h, model.startFret(), model.endFret());
            ensureCachedFonts(geo.dotR());

            if (model.audiationBlanked()) {
                paintAudiationBlank(g2, w, h);
                return;
            }

            // Layer 1: Cached Retina-aware static neck
            AffineTransform tx = g2.getTransform();
            double scaleX = Math.max(1.0, Math.hypot(tx.getScaleX(), tx.getShearY()));
            double scaleY = Math.max(1.0, Math.hypot(tx.getScaleY(), tx.getShearX()));
            BufferedImage neckImg = ensureStaticNeckImage(w, h, scaleX, scaleY, geo);
            g2.drawImage(neckImg, 0, 0, w, h, null);

            // Optional header hover highlight for Custom Zone click affordance
            if (hoveredHeaderFret >= geo.startFret() && hoveredHeaderFret <= geo.endFret()) {
                double fx = geo.fretLeftX(hoveredHeaderFret) + 1.5;
                double fw = Math.max(4.0, (geo.fretRightX(hoveredHeaderFret) - geo.fretLeftX(hoveredHeaderFret)) - 3.0);
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 46));
                g2.fill(new RoundRectangle2D.Double(fx, geo.headerY() + 1, fw, HEADER_H - 4, 5, 5));
            }

            if (model.isEmpty()) {
                paintWaitingOverlay(g2, geo);
                return;
            }

            // Focus spotlight shading
            if (model.focusWindow() != null) {
                paintFocusZoneBand(g2, geo, model.focusWindow());
            }

            // Pass 1: Steady scale floor dots (dim anchor, avoid rings, blues grace, modal money diamonds)
            paintScaleFloor(g2, geo);

            // Pass 2: Next-chord voice-leading nudges + dashed hollow lookahead rings
            if (model.lookaheadActive()) {
                paintVoiceLeadingNudges(g2, geo);
                paintNextChordGhosts(g2, geo);
            }

            // Pass 3: Active chord targets (bright foreground + money outer ring + active voicing halo)
            paintChordTargets(g2, geo);
            paintVoicingMutedMarkers(g2, geo);

            // Pass 4: Reserved Phase 2b live Fishman TriplePlay MIDI overlay
            if (!model.livePlayedNotes().isEmpty()) {
                paintLivePlayedNotes(g2, geo);
            }

            // Pass 5: Inside-dot labels
            paintDotLabels(g2, geo);
        } finally {
            g2.dispose();
        }
    }

    // --------------------------------------------------- Layer 1: Static Neck Cache

    private BufferedImage ensureStaticNeckImage(int w, int h, double scaleX, double scaleY, NeckGeometry geo) {
        StaticNeckKey key = new StaticNeckKey(
                w, h,
                (int) Math.round(scaleX * 100.0),
                (int) Math.round(scaleY * 100.0),
                geo.startFret(),
                geo.endFret());
        if (staticNeckCache != null && key.equals(staticNeckKey)) {
            return staticNeckCache;
        }
        int imgW = Math.max(1, (int) Math.ceil(w * scaleX));
        int imgH = Math.max(1, (int) Math.ceil(h * scaleY));
        BufferedImage img = new BufferedImage(imgW, imgH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.scale(scaleX, scaleY);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            renderStaticNeck(g2, w, h, geo);
        } finally {
            g2.dispose();
        }
        staticNeckKey = key;
        staticNeckCache = img;
        staticNeckBuildCount++;
        return img;
    }

    private void renderStaticNeck(Graphics2D g2, int w, int h, NeckGeometry geo) {
        g2.setColor(ThemeSupport.BG_APP);
        g2.fillRect(0, 0, w, h);

        // Fingerboard bed (starts right of nut when fret 0 is visible)
        double boardX = geo.startFret() == 0 ? geo.gridX() + geo.openColW() : geo.gridX();
        double boardW = Math.max(10.0, (geo.gridX() + geo.gridW()) - boardX);
        g2.setColor(ThemeSupport.BG_CARD);
        g2.fill(new RoundRectangle2D.Double(boardX, geo.neckY(), boardW, geo.neckH(), 6, 6));

        // Subtle open-string gutter when startFret == 0
        if (geo.startFret() == 0) {
            g2.setColor(ThemeSupport.withAlpha(ThemeSupport.BG_ELEVATED, 110));
            g2.fill(new RoundRectangle2D.Double(geo.gridX(), geo.neckY(), geo.openColW(), geo.neckH(), 5, 5));
        }

        // Standard fretboard inlay dots behind strings
        double inlayR = Math.max(2.6, Math.min(4.8, geo.rowSpacing() * 0.14));
        Color inlayColor = ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, 46);
        g2.setColor(inlayColor);
        for (int f = Math.max(1, geo.startFret()); f <= geo.endFret(); f++) {
            if (!INLAY_FRETS.contains(f)) {
                continue;
            }
            double cx = geo.fretCenterX(f);
            if (f == 12) {
                double yTop = (geo.stringY(2) + geo.stringY(3)) * 0.5;
                double yBot = (geo.stringY(4) + geo.stringY(5)) * 0.5;
                g2.fill(new Ellipse2D.Double(cx - inlayR, yTop - inlayR, inlayR * 2, inlayR * 2));
                g2.fill(new Ellipse2D.Double(cx - inlayR, yBot - inlayR, inlayR * 2, inlayR * 2));
            } else {
                double cy = (geo.stringY(3) + geo.stringY(4)) * 0.5;
                g2.fill(new Ellipse2D.Double(cx - inlayR, cy - inlayR, inlayR * 2, inlayR * 2));
            }
        }

        // Vertical fret wires & nut bar
        for (int f = geo.startFret(); f <= geo.endFret(); f++) {
            double rx = geo.fretRightX(f);
            if (geo.startFret() == 0 && f == 0) {
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_PRIMARY, 195));
                g2.setStroke(new BasicStroke(3.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                g2.draw(new Line2D.Double(rx, geo.neckY() + 1, rx, geo.neckY() + geo.neckH() - 1));
            } else {
                boolean octaveWire = (f == 12);
                g2.setColor(octaveWire
                        ? ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, 150)
                        : ThemeSupport.withAlpha(ThemeSupport.BORDER_SUBTLE, 210));
                g2.setStroke(new BasicStroke(octaveWire ? 1.5f : 1.0f));
                g2.draw(new Line2D.Double(rx, geo.neckY() + 1, rx, geo.neckY() + geo.neckH() - 1));
            }
        }

        // Fingerboard border
        g2.setColor(ThemeSupport.BORDER_SUBTLE);
        g2.setStroke(new BasicStroke(1.0f));
        g2.draw(new RoundRectangle2D.Double(boardX, geo.neckY(), boardW, geo.neckH(), 6, 6));

        // 6 horizontal strings (high e top -> low E bottom, graduated thickness)
        for (int s = 1; s <= 6; s++) {
            double sy = geo.stringY(s);
            g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, s >= 4 ? 145 : 120));
            g2.setStroke(new BasicStroke(STRING_STROKES[s]));
            g2.draw(new Line2D.Double(geo.gridX(), sy, geo.gridX() + geo.gridW(), sy));

            // Left-side string label (leaves a clean gutter before gridX for optional voicing × markers)
            g2.setFont(fontStringLabel);
            g2.setColor(ThemeSupport.TEXT_MUTED);
            FontMetrics fm = g2.getFontMetrics();
            String lbl = STRING_LABELS[s];
            g2.drawString(lbl,
                    (float) (geo.gridX() - fm.stringWidth(lbl) - 13.0),
                    (float) (sy + (fm.getAscent() - fm.getDescent()) * 0.5));
        }

        // Top fret-number header strip
        for (int f = geo.startFret(); f <= geo.endFret(); f++) {
            boolean landmark = INLAY_FRETS.contains(f) || f == 0;
            g2.setFont(landmark ? fontFretNumBold : fontFretNum);
            g2.setColor(landmark ? ThemeSupport.TEXT_PRIMARY : ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, 165));
            String num = String.valueOf(f);
            FontMetrics fm = g2.getFontMetrics();
            double cx = geo.fretCenterX(f);
            double ty = geo.headerY() + (HEADER_H + fm.getAscent() - fm.getDescent()) * 0.5 - 1.0;
            g2.drawString(num, (float) (cx - fm.stringWidth(num) * 0.5), (float) ty);
        }
    }

    // --------------------------------------------------- Layer 2: Dynamic Overlays

    private void paintFocusZoneBand(Graphics2D g2, NeckGeometry geo, FocusWindow win) {
        double gridEnd = geo.gridX() + geo.gridW();
        List<FretSpan> visibleSpans = new ArrayList<>();
        for (FretSpan span : win.spans()) {
            int minF = Math.max(geo.startFret(), span.minFret());
            int maxF = Math.min(geo.endFret(), span.maxFret());
            if (minF <= maxF) {
                visibleSpans.add(new FretSpan(minF, maxF));
            }
        }
        if (visibleSpans.isEmpty()) {
            g2.setColor(ThemeSupport.withAlpha(ThemeSupport.BG_APP, 118));
            g2.fill(new RoundRectangle2D.Double(geo.gridX(), geo.neckY(), geo.gridW(), geo.neckH(), 4, 4));
            return;
        }

        // Subtle dim veil across every region outside the active spotlight span(s)
        g2.setColor(ThemeSupport.withAlpha(ThemeSupport.BG_APP, 118));
        double cursor = geo.gridX();
        for (FretSpan span : visibleSpans) {
            double leftX = geo.fretLeftX(span.minFret());
            double rightX = geo.fretRightX(span.maxFret());
            if (leftX > cursor + 0.5) {
                g2.fill(new RoundRectangle2D.Double(cursor, geo.neckY(), leftX - cursor, geo.neckH(), 4, 4));
            }
            cursor = Math.max(cursor, rightX);
        }
        if (cursor < gridEnd - 0.5) {
            g2.fill(new RoundRectangle2D.Double(cursor, geo.neckY(), gridEnd - cursor, geo.neckH(), 4, 4));
        }

        // Crisp focus spotlight frame & top header accent bar for each visible span
        for (FretSpan span : visibleSpans) {
            double leftX = geo.fretLeftX(span.minFret());
            double rightX = geo.fretRightX(span.maxFret());
            g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 20));
            g2.fill(new RoundRectangle2D.Double(leftX, geo.neckY(), rightX - leftX, geo.neckH(), 5, 5));
            g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 130));
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(new RoundRectangle2D.Double(leftX, geo.neckY(), rightX - leftX, geo.neckH(), 5, 5));
            g2.fill(new RoundRectangle2D.Double(leftX + 2, geo.neckY() - 3.5, Math.max(4.0, rightX - leftX - 4), 2.5, 2, 2));
        }
    }

    private void paintScaleFloor(Graphics2D g2, NeckGeometry geo) {
        double dotR = geo.dotR();
        for (FretCell cell : model.cells()) {
            if (cell.chordRole() != ChordToneRole.NONE || cell.floorKind() == FloorKind.NONE) {
                continue;
            }
            double cx = geo.fretCenterX(cell.fret());
            double cy = geo.stringY(cell.string());
            double focusMul = cell.inFocusZone() ? 1.0 : OUT_OF_FOCUS_ALPHA;

            switch (cell.floorKind()) {
                case PENTATONIC -> {
                    double r = dotR * 0.64;
                    int alpha = clampAlpha(98 * focusMul);
                    g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.FIFTH_INK, alpha));
                    g2.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
                }
                case MODAL -> {
                    double r = dotR * 0.54;
                    int alpha = clampAlpha(84 * focusMul);
                    g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.FIFTH_INK, alpha));
                    g2.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
                }
                case AVOID_PASSING -> {
                    double r = dotR * 0.38;
                    int alpha = clampAlpha(66 * focusMul);
                    g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, alpha));
                    g2.setStroke(new BasicStroke(1.25f));
                    g2.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
                }
                case BLUES_GRACE -> {
                    double r = dotR * 0.70;
                    Path2D.Double diamond = diamondAt(cx, cy, r);
                    g2.setColor(ThemeSupport.withAlpha(ThemeSupport.BG_APP, clampAlpha(220 * focusMul)));
                    g2.fill(diamond);
                    g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.EMBELLISH_BLUES, clampAlpha(235 * focusMul)));
                    g2.setStroke(new BasicStroke(1.6f));
                    g2.draw(diamond);
                }
                case MONEY_ONLY -> {
                    double r = dotR * 0.78;
                    Path2D.Double diamond = diamondAt(cx, cy, r);
                    g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.EMBELLISH_MONEY, clampAlpha(210 * focusMul)));
                    g2.fill(diamond);
                    g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.EMBELLISH_MONEY, clampAlpha(255 * focusMul)));
                    g2.setStroke(new BasicStroke(1.3f));
                    g2.draw(diamond);
                }
                case NONE -> {
                }
            }
        }
    }

    private void paintVoiceLeadingNudges(Graphics2D g2, NeckGeometry geo) {
        double dotR = geo.dotR();
        FocusWindow win = model.focusWindow();
        for (VoiceLeadingNudge nudge : model.voiceLeadingNudges()) {
            boolean inFocus = win == null || win.contains(nudge.fromFret()) || win.contains(nudge.toFret());
            double focusMul = inFocus ? 1.0 : OUT_OF_FOCUS_ALPHA;
            double x1 = geo.fretCenterX(nudge.fromFret());
            double x2 = geo.fretCenterX(nudge.toFret());
            double y = geo.stringY(nudge.string());
            double dir = Math.signum(x2 - x1);
            if (dir == 0.0) {
                continue;
            }
            double startX = x1 + dir * (dotR * 0.92);
            double endX = x2 - dir * (dotR * 0.86);
            if ((dir > 0 && endX <= startX + 2.0) || (dir < 0 && endX >= startX - 2.0)) {
                startX = x1 + dir * (dotR * 0.55);
                endX = x2 - dir * (dotR * 0.55);
            }

            g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, clampAlpha(215 * focusMul)));
            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Double(startX, y, endX, y));

            // Compact arrowhead pointing toward next-chord guide tone
            double head = Math.max(3.2, Math.min(5.0, dotR * 0.42));
            Path2D.Double arrow = new Path2D.Double();
            arrow.moveTo(endX, y);
            arrow.lineTo(endX - dir * head, y - head * 0.68);
            arrow.lineTo(endX - dir * head, y + head * 0.68);
            arrow.closePath();
            g2.fill(arrow);
        }
    }

    private void paintNextChordGhosts(Graphics2D g2, NeckGeometry geo) {
        double r = geo.dotR() * 0.80;
        BasicStroke dashed = new BasicStroke(
                1.65f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0f, GHOST_DASH, 0.0f);
        g2.setStroke(dashed);

        for (FretCell cell : model.cells()) {
            // Common tones already render solid as current chord targets
            if (cell.nextRole() == NextChordRole.NONE || cell.chordRole() != ChordToneRole.NONE) {
                continue;
            }
            double cx = geo.fretCenterX(cell.fret());
            double cy = geo.stringY(cell.string());
            double focusMul = cell.inFocusZone() ? 1.0 : OUT_OF_FOCUS_ALPHA;
            Color col = switch (cell.nextRole()) {
                case ROOT -> ThemeSupport.ACCENT_TEAL;
                case GUIDE -> ThemeSupport.ACCENT_AMBER;
                case EXTENSION -> ThemeSupport.ACCENT_VIOLET;
                case FIFTH, NONE -> StudioChordBoxPainter.FIFTH_INK;
            };
            g2.setColor(ThemeSupport.withAlpha(col, clampAlpha(205 * focusMul)));
            g2.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        }
    }

    private void paintChordTargets(Graphics2D g2, NeckGeometry geo) {
        double dotR = geo.dotR();
        int outlined = 0;
        for (FretCell cell : model.cells()) {
            if (cell.chordRole() == ChordToneRole.NONE && !cell.isActiveVoicingNote()) {
                continue;
            }
            double cx = geo.fretCenterX(cell.fret());
            double cy = geo.stringY(cell.string());
            double focusMul = cell.inFocusZone() ? 1.0 : OUT_OF_FOCUS_ALPHA;
            double r;
            if (cell.chordRole() != ChordToneRole.NONE) {
                r = radiusForChordRole(cell.chordRole(), dotR);
                Color base = colorForChordRole(cell.chordRole());
                g2.setColor(ThemeSupport.withAlpha(base, clampAlpha(255 * focusMul)));
                g2.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
            } else {
                // Non-chord colour tone belonging to the active pinned/selected voicing (e.g. sus2/sus4 colour)
                r = dotR * 0.82;
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_VIOLET, clampAlpha(235 * focusMul)));
                g2.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
            }

            // Preserve chord-tone fill and add crisp Rose outer ring when also the modal ★ Money Note
            double ringR = r;
            if (cell.isMoneyNote()) {
                ringR = r + 2.2;
                g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.EMBELLISH_MONEY, clampAlpha(245 * focusMul)));
                g2.setStroke(new BasicStroke(1.9f));
                g2.draw(new Ellipse2D.Double(cx - ringR, cy - ringR, ringR * 2, ringR * 2));
            }

            // Active Chords-tab voicing outer halo ring (drawn for EVERY fretted voicing note)
            if (cell.isActiveVoicingNote()) {
                double haloR = ringR + 2.6;
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_PRIMARY, clampAlpha(235 * focusMul)));
                g2.setStroke(new BasicStroke(2.0f));
                g2.draw(new Ellipse2D.Double(cx - haloR, cy - haloR, haloR * 2, haloR * 2));
                outlined++;
            }
        }
        lastOutlinedVoicingCount = outlined;
    }

    private void paintVoicingMutedMarkers(Graphics2D g2, NeckGeometry geo) {
        FretboardVoicingShape voicing = model.activeVoicing();
        if (voicing == null || geo.startFret() != 0) {
            return;
        }
        // Place subtle muted × cleanly in the gutter between string labels and fret-0 column
        double mx = geo.gridX() - 6.0;
        double mr = 2.6;
        g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, 140));
        g2.setStroke(new BasicStroke(1.2f));
        for (int s = 1; s <= 6; s++) {
            if (voicing.fretOn(s) == FretboardVoicingShape.MUTED) {
                double sy = geo.stringY(s);
                g2.draw(new Line2D.Double(mx - mr, sy - mr, mx + mr, sy + mr));
                g2.draw(new Line2D.Double(mx - mr, sy + mr, mx + mr, sy - mr));
            }
        }
    }

    private void paintLivePlayedNotes(Graphics2D g2, NeckGeometry geo) {
        double r = geo.dotR() * 1.15;
        for (LivePlayedNote note : model.livePlayedNotes()) {
            if (note.fret() < geo.startFret() || note.fret() > geo.endFret()) {
                continue;
            }
            double cx = geo.fretCenterX(note.fret());
            double cy = geo.stringY(note.string());
            Color col = switch (note.classification()) {
                case CHORD_TONE -> ThemeSupport.ACCENT_TEAL;
                case TENSION -> StudioChordBoxPainter.EMBELLISH_SKY;
                case AVOID_FLICK -> ThemeSupport.ACCENT_AMBER;
                case REJECT -> StudioChordBoxPainter.EMBELLISH_BLUES;
            };
            int alpha = clampAlpha(135 + note.velocity());
            g2.setColor(ThemeSupport.withAlpha(col, alpha));
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        }
    }

    private void paintDotLabels(Graphics2D g2, NeckGeometry geo) {
        double dotR = geo.dotR();
        if (dotR < 6.0) {
            return;
        }
        for (FretCell cell : model.cells()) {
            String label = cell.label();
            if (label.isEmpty()) {
                continue;
            }
            double cx = geo.fretCenterX(cell.fret());
            double cy = geo.stringY(cell.string());
            double focusMul = cell.inFocusZone() ? 1.0 : OUT_OF_FOCUS_ALPHA;

            if (cell.chordRole() != ChordToneRole.NONE || cell.isActiveVoicingNote()) {
                g2.setFont(label.length() >= 3 ? fontDotSmall : fontDotPrimary);
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(ThemeSupport.withAlpha(StudioChordBoxPainter.DOT_TEXT_DARK, clampAlpha(255 * focusMul)));
                g2.drawString(label,
                        (float) (cx - fm.stringWidth(label) * 0.5),
                        (float) (cy + (fm.getAscent() - fm.getDescent()) * 0.5));
            } else if (cell.floorKind() != FloorKind.NONE && cell.floorKind() != FloorKind.AVOID_PASSING
                    && dotR >= 7.5) {
                g2.setFont(fontDotSmall);
                FontMetrics fm = g2.getFontMetrics();
                Color ink = cell.floorKind() == FloorKind.MONEY_ONLY
                        ? StudioChordBoxPainter.DOT_TEXT_DARK
                        : ThemeSupport.TEXT_PRIMARY;
                int baseAlpha = cell.floorKind() == FloorKind.MONEY_ONLY ? 245 : 195;
                g2.setColor(ThemeSupport.withAlpha(ink, clampAlpha(baseAlpha * focusMul)));
                g2.drawString(label,
                        (float) (cx - fm.stringWidth(label) * 0.5),
                        (float) (cy + (fm.getAscent() - fm.getDescent()) * 0.5));
            }
        }
    }

    private void paintAudiationBlank(Graphics2D g2, int w, int h) {
        g2.setColor(ThemeSupport.BG_APP);
        g2.fillRect(0, 0, w, h);
        g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 26));
        g2.fillRoundRect(14, 14, w - 28, h - 28, 10, 10);
        g2.setColor(ThemeSupport.ACCENT_AMBER);
        g2.setFont(fontAudiation);
        String msg = "AUDIATION LOCK — FRETBOARD OVERLAY HIDDEN";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, h / 2 + 5);
    }

    private void paintWaitingOverlay(Graphics2D g2, NeckGeometry geo) {
        g2.setColor(ThemeSupport.withAlpha(ThemeSupport.BG_APP, 165));
        double bw = Math.min(geo.gridW() - 20, 420);
        double bh = 30;
        double bx = geo.gridX() + (geo.gridW() - bw) * 0.5;
        double by = geo.neckY() + (geo.neckH() - bh) * 0.5;
        g2.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 8, 8));
        g2.setColor(ThemeSupport.TEXT_MUTED);
        g2.setFont(fontWaiting);
        String msg = "Load a Real Loop, ChordPulse jam, or Jam Deck vamp to view fretboard targets";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(msg,
                (float) (geo.gridX() + (geo.gridW() - fm.stringWidth(msg)) * 0.5),
                (float) (by + (bh + fm.getAscent() - fm.getDescent()) * 0.5));
    }

    // --------------------------------------------------- Geometry & Font Cache

    private NeckGeometry computeGeometry(int w, int h, int startFret, int endFret) {
        double gridX = PAD_X + LEFT_LABEL_W;
        double gridW = Math.max(80.0, w - gridX - PAD_X);

        int frettedCount = startFret == 0 ? endFret : (endFret - startFret + 1);
        double totalWeight = (startFret == 0 ? OPEN_COL_WEIGHT : 0.0) + Math.max(1, frettedCount);
        double fretW = gridW / totalWeight;
        double openColW = startFret == 0 ? fretW * OPEN_COL_WEIGHT : 0.0;

        // Upper & lower percentage breathing margin + natural aspect-ratio height cap so the
        // 6-string fretboard stays horizontally proportioned and centered rather than stretching vertically.
        double marginY = Math.max(MIN_VERTICAL_MARGIN_PX, h * VERTICAL_MARGIN_PCT);
        double availNeckH = Math.max(MIN_ROW_SPACING_PX * 6.0, h - 2.0 * marginY - HEADER_H);
        double aspectCapRow = Math.clamp(fretW * 0.82, 21.0, MAX_ROW_SPACING_PX);
        double neckH = Math.min(availNeckH, aspectCapRow * 6.0);
        double totalBlockH = HEADER_H + neckH;
        double headerY = Math.max(4.0, (h - totalBlockH) * 0.5);
        double neckY = headerY + HEADER_H;
        double rowSpacing = neckH / 6.0;
        double dotR = Math.clamp(Math.min(fretW * 0.41, rowSpacing * 0.40), 5.5, 12.5);

        return new NeckGeometry(
                startFret, endFret, gridX, gridW, headerY, neckY, neckH, openColW, fretW, rowSpacing, dotR);
    }

    private void ensureCachedFonts(double dotR) {
        Font base = getFont();
        int dotPx = Math.clamp((int) Math.round(dotR * 1.05), 8, 12);
        if (Objects.equals(base, cachedBaseFont) && dotPx == cachedDotFontPx && fontFretNum != null) {
            return;
        }
        cachedBaseFont = base;
        cachedDotFontPx = dotPx;
        Font ref = base != null ? base : FONT_MONO_FALLBACK;
        fontFretNum = new Font(Font.MONOSPACED, Font.PLAIN, 10);
        fontFretNumBold = new Font(Font.MONOSPACED, Font.BOLD, 10);
        fontStringLabel = new Font(Font.MONOSPACED, Font.BOLD, 11);
        fontDotPrimary = ref.deriveFont(Font.BOLD, (float) dotPx);
        fontDotSmall = ref.deriveFont(Font.BOLD, (float) Math.max(7.5, dotPx - 1.5));
        fontAudiation = ref.deriveFont(Font.BOLD, 15f);
        fontWaiting = ref.deriveFont(Font.ITALIC, 12.5f);
    }

    private static double radiusForChordRole(ChordToneRole role, double dotR) {
        return switch (role) {
            case ROOT -> dotR;
            case GUIDE -> dotR * 0.95;
            case EXTENSION -> dotR * 0.84;
            case FIFTH, NONE -> dotR * 0.82;
        };
    }

    private static Color colorForChordRole(ChordToneRole role) {
        return switch (role) {
            case ROOT -> ThemeSupport.ACCENT_TEAL;
            case GUIDE -> ThemeSupport.ACCENT_AMBER;
            case EXTENSION -> ThemeSupport.ACCENT_VIOLET;
            case FIFTH, NONE -> StudioChordBoxPainter.FIFTH_INK;
        };
    }

    private static Path2D.Double diamondAt(double cx, double cy, double r) {
        Path2D.Double d = new Path2D.Double();
        d.moveTo(cx, cy - r);
        d.lineTo(cx + r, cy);
        d.lineTo(cx, cy + r);
        d.lineTo(cx - r, cy);
        d.closePath();
        return d;
    }

    private static int clampAlpha(double raw) {
        return Math.clamp((int) Math.round(raw), 0, 255);
    }
}
