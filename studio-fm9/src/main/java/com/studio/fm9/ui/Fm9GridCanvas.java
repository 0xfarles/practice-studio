package com.studio.fm9.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockCategory;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainAuditReport;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Severity;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.CableEdge;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.BlockDiff;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.DiffKind;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.WireCableOp;
import com.studio.fm9.ui.Fm9WorkbenchController.ParkedBlockSlot;

/**
 * Custom 2× HiDPI FlatDarkLaf {@code Graphics2D} canvas for the Fractal FM9's
 * {@code 6 × 14} ({@code 84}-cell) routing grid.
 *
 * <p>Architectural features:
 * <ul>
 *   <li><b>Gutter-routed edge-to-edge cables:</b> horizontal &amp; cross-row Bezier split/merge
 *       curves route cleanly through vertical column gutters (never hidden behind tiles).</li>
 *   <li><b>Explicit Provenance Register:</b> {@link ViewMode#PROPOSED} and {@link ViewMode#DIFF_OVERLAY}
 *       paint a dashed outer frame + explicit banner caption so unapplied proposals are never
 *       mistaken for live hardware state.</li>
 *   <li><b>Headless Render-Decision Seam:</b> {@link #faceOf(int, int)} exposes every cell's
 *       computed render decision so unit tests lock live/proposed/diff states without pixel scraping.</li>
 *   <li><b>Hidden-tab repaint gating:</b> defers repaints while tab is hidden.</li>
 * </ul>
 */
public final class Fm9GridCanvas extends JPanel {

    public enum ViewMode {
        LIVE,
        PROPOSED,
        DIFF_OVERLAY
    }

    public enum CellKind {
        EMPTY,
        SHUNT,
        PARKED_SHUNT,
        BLOCK
    }

    public record CellFace(
            CellKind kind,
            int effectId,
            String label,
            String subtype,
            String channel,
            boolean bypassed,
            boolean hasModifier,
            BlockCategory category,
            DiffKind diffKind,
            int modifiedParamCount
    ) {
        public static CellFace empty() {
            return new CellFace(CellKind.EMPTY, 0, "", "", "", false, false,
                    BlockCategory.UTILITY, DiffKind.UNCHANGED, 0);
        }
    }

    public static final String PROPOSED_CAPTION = "PROPOSED LAYOUT — NOT YET ON FM9";
    public static final String DIFF_CAPTION = "DIFF OVERLAY — REVIEW BEFORE ✓ CONFIRM & SEND";

    private static final Color COL_BG = new Color(18, 22, 29);
    private static final Color COL_SLOT = new Color(28, 34, 44);
    private static final Color COL_SLOT_BORDER = new Color(45, 55, 70);
    private static final Color COL_CABLE = new Color(102, 194, 178);
    private static final Color COL_CABLE_ADDED = new Color(16, 185, 129);
    private static final Color COL_CABLE_REMOVED = new Color(239, 68, 68);
    private static final Color COL_DIFF_ADD = new Color(16, 185, 129);
    private static final Color COL_DIFF_REM = new Color(239, 68, 68);
    private static final Color COL_DIFF_MOV = new Color(245, 158, 11);
    private static final Color COL_SHUNT_WIRE = new Color(120, 178, 195);
    private static final Color COL_BYPASS_BG = new Color(34, 39, 48);

    private static final int PAD_LEFT = 28;
    private static final int PAD_RIGHT = 10;
    private static final int PAD_BOTTOM = 8;
    private static final int COL_HEADER_H = 18;
    private static final int BANNER_H = 22;

    private final Fm9WorkbenchController controller;
    private final Consumer<String> onPrefillPrompt;

    private ViewMode viewMode = ViewMode.LIVE;
    private boolean showGainBadges = false;
    private GridCoord hoveredCoord;
    private boolean dirtyWhileHidden = false;

    private static final class LayoutMetrics {
        int topY;
        double colStep;
        double rowStep;
        double tileW;
        double tileH;
        double gutterX;
        double gutterY;

        Rectangle cellRect(int row, int col) {
            int x = (int) Math.round(PAD_LEFT + col * colStep + gutterX * 0.5);
            int y = (int) Math.round(topY + row * rowStep + gutterY * 0.5);
            return new Rectangle(x, y, (int) Math.round(tileW), (int) Math.round(tileH));
        }

        Rectangle channelPillRect(Rectangle tile) {
            int pw = Math.min(18, Math.max(14, tile.width / 4));
            int ph = Math.min(15, Math.max(12, tile.height / 3));
            return new Rectangle(tile.x + tile.width - pw - 3, tile.y + 3, pw, ph);
        }
    }

    public Fm9GridCanvas(Fm9WorkbenchController controller, Consumer<String> onPrefillPrompt) {
        this.controller = controller;
        this.onPrefillPrompt = onPrefillPrompt;

        setOpaque(true);
        setBackground(COL_BG);
        setFocusable(true);
        setMinimumSize(new Dimension(760, 250));
        setPreferredSize(new Dimension(1340, 332));

        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && dirtyWhileHidden) {
                dirtyWhileHidden = false;
                repaint();
            }
        });

        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "toggle-selected-bypass");
        getActionMap().put("toggle-selected-bypass", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleSelectedBypass();
            }
        });

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                GridCoord hit = hitTest(e.getPoint());
                if (!java.util.Objects.equals(hit, hoveredCoord)) {
                    hoveredCoord = hit;
                    setCursor(Cursor.getPredefinedCursor(hit != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    updateTooltip(hit);
                    requestPaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredCoord != null) {
                    hoveredCoord = null;
                    setCursor(Cursor.getDefaultCursor());
                    setToolTipText(null);
                    requestPaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                GridCoord hit = hitTest(e.getPoint());
                if (hit == null) {
                    return;
                }
                controller.setSelectedCoord(hit);
                if (SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger()) {
                    showContextMenu(hit, e.getPoint());
                    return;
                }
                if (SwingUtilities.isLeftMouseButton(e)) {
                    LayoutMetrics m = computeMetrics();
                    Rectangle tile = m.cellRect(hit.row(), hit.col());
                    CellFace face = faceOf(hit.row(), hit.col());
                    if (face.kind() == CellKind.PARKED_SHUNT && viewMode == ViewMode.LIVE) {
                        if (e.getClickCount() == 2) {
                            controller.restoreParkedBlockAsync(hit);
                        }
                        return;
                    }
                    if (face.kind() == CellKind.BLOCK && face.effectId() > 0 && viewMode == ViewMode.LIVE) {
                        if (m.channelPillRect(tile).contains(e.getPoint())) {
                            cycleChannel(face.effectId(), face.channel());
                            return;
                        }
                        if (e.getClickCount() == 2) {
                            toggleBlockBypass(face.effectId(), !face.bypassed());
                        }
                    }
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    public ViewMode viewMode() {
        return viewMode;
    }

    public boolean isShowGainBadges() {
        return showGainBadges;
    }

    public void setShowGainBadges(boolean showGainBadges) {
        if (this.showGainBadges != showGainBadges) {
            this.showGainBadges = showGainBadges;
            requestPaint();
        }
    }

    public void setViewMode(ViewMode mode) {
        ViewMode next = mode == null ? ViewMode.LIVE : mode;
        if (this.viewMode != next) {
            this.viewMode = next;
            requestPaint();
        }
    }

    public String provenanceCaption() {
        return switch (viewMode) {
            case LIVE -> "";
            case PROPOSED -> PROPOSED_CAPTION;
            case DIFF_OVERLAY -> DIFF_CAPTION;
        };
    }

    /** Returns any removed blocks whose previous cell was taken over by another block in the proposed layout. */
    public List<BlockDiff> occludedRemovals() {
        Fm9GridDiff diff = controller.pendingGridDiff();
        Fm9GridModel proposed = controller.proposedGrid();
        List<BlockDiff> out = new ArrayList<>();
        for (BlockDiff bd : diff.blocks()) {
            if (bd.kind() == DiffKind.REMOVED && bd.from() != null) {
                CellState tgt = proposed.cellAt(bd.from().row(), bd.from().col());
                if (tgt.isBlock()) {
                    out.add(bd);
                }
            }
        }
        return List.copyOf(out);
    }

    public void onControllerStateChanged() {
        requestPaint();
    }

    private void requestPaint() {
        if (isDisplayable() && !isShowing()) {
            dirtyWhileHidden = true;
            return;
        }
        repaint();
    }

    // ------------------------------------------------------------------
    // Pure Headless Render-Decision Seam (Testable Without Pixels!)
    // ------------------------------------------------------------------

    /**
     * Everything {@link #faceOf} needs that is the same for all 84 cells. Built once per controller
     * state (a new rig read or a plan staged or dropped), not once per cell per repaint.
     */
    private record FaceContext(
            FullRigSnapshot liveSnap,
            Fm9GridModel live,
            Fm9PlanProposal prop,
            Fm9GridModel proposed,
            Fm9GridDiff diff,
            Map<Integer, RigBlockSnapshot> liveByEid,
            Map<Integer, Integer> paramModCounts,
            Map<Integer, String> proposedSubtypes,
            Map<Integer, Boolean> proposedBypass,
            Map<Integer, String> proposedChannel
    ) {
    }

    private volatile FaceContext faceContext;

    private FaceContext faceContext() {
        FullRigSnapshot liveSnap = controller.fullSnapshot();
        Fm9GridModel live = controller.liveGrid();
        Fm9PlanProposal prop = controller.pendingProposal();
        FaceContext ctx = this.faceContext;
        // The controller replaces these objects when the state changes and never edits them in place.
        if (ctx == null || ctx.liveSnap() != liveSnap || ctx.live() != live || ctx.prop() != prop) {
            Fm9UnifiedCatalog catalog = controller.catalog();
            ctx = new FaceContext(
                    liveSnap, live, prop,
                    controller.proposedGrid(),
                    controller.pendingGridDiff(),
                    indexLiveBlocks(liveSnap),
                    countParamChangesByEffectId(prop, catalog),
                    proposedSubtypesByEffectId(prop, catalog),
                    proposedBypassByEffectId(prop, catalog),
                    proposedChannelByEffectId(prop, catalog));
            this.faceContext = ctx;
        }
        return ctx;
    }

    public CellFace faceOf(int row, int col) {
        Fm9UnifiedCatalog catalog = controller.catalog();
        FaceContext ctx = faceContext();
        Fm9GridModel live = ctx.live();
        Fm9GridModel proposed = ctx.proposed();
        Fm9GridDiff diff = ctx.diff();
        Map<Integer, RigBlockSnapshot> liveByEid = ctx.liveByEid();
        Map<Integer, Integer> paramModCounts = ctx.paramModCounts();
        Map<Integer, String> proposedSubtypes = ctx.proposedSubtypes();
        Map<Integer, Boolean> proposedBypass = ctx.proposedBypass();
        Map<Integer, String> proposedChannel = ctx.proposedChannel();

        if (viewMode == ViewMode.LIVE) {
            ParkedBlockSlot parked = controller.parkedBlockAt(new GridCoord(row, col));
            if (parked != null) {
                BlockCategory cat = catalog.routingProfile(parked.family())
                        .map(BlockRoutingProfile::category)
                        .orElse(BlockCategory.UTILITY);
                return new CellFace(CellKind.PARKED_SHUNT, parked.effectId(), parked.gridLabel(),
                        parked.activeSubtype(), parked.channelLetter(), true, false,
                        cat, DiffKind.UNCHANGED, 0);
            }
            CellState st = live.cellAt(row, col);
            return buildFace(st, liveByEid.get(st.effectId()), DiffKind.UNCHANGED, 0, null, null, null, catalog);
        }

        if (viewMode == ViewMode.PROPOSED) {
            CellState st = proposed.cellAt(row, col);
            DiffKind dk = diff.blockDiffAtTarget(row, col).map(BlockDiff::kind).orElse(DiffKind.UNCHANGED);
            return buildFace(st, liveByEid.get(st.effectId()), dk,
                    paramModCounts.getOrDefault(st.effectId(), 0),
                    proposedSubtypes.get(st.effectId()),
                    proposedBypass.get(st.effectId()),
                    proposedChannel.get(st.effectId()),
                    catalog);
        }

        // DIFF_OVERLAY: render target cell if occupied (with ADDED/MOVED/UNCHANGED), else removed/moved-from ghost!
        CellState tgt = proposed.cellAt(row, col);
        if (tgt.isBlock()) {
            DiffKind dk = diff.blockDiffAtTarget(row, col).map(BlockDiff::kind).orElse(DiffKind.UNCHANGED);
            return buildFace(tgt, liveByEid.get(tgt.effectId()), dk,
                    paramModCounts.getOrDefault(tgt.effectId(), 0),
                    proposedSubtypes.get(tgt.effectId()),
                    proposedBypass.get(tgt.effectId()),
                    proposedChannel.get(tgt.effectId()),
                    catalog);
        }
        Optional<BlockDiff> vacated = diff.blockDiffAtSource(row, col);
        if (vacated.isPresent()) {
            BlockDiff bd = vacated.get();
            CellState ghost = new CellState(row, col, bd.effectId(), false, 0, bd.label());
            return buildFace(ghost, liveByEid.get(bd.effectId()), bd.kind(), 0, null, null, null, catalog);
        }
        if (tgt.shunt()) {
            return new CellFace(CellKind.SHUNT, 0, "Shunt", "", "", false, false,
                    BlockCategory.UTILITY,
                    diff.shuntDiffAt(row, col).map(sd -> sd.added() ? DiffKind.ADDED : DiffKind.REMOVED)
                            .orElse(DiffKind.UNCHANGED),
                    0);
        }
        CellState src = live.cellAt(row, col);
        if (src.shunt()) {
            return new CellFace(CellKind.SHUNT, 0, "Shunt", "", "", false, false,
                    BlockCategory.UTILITY, DiffKind.REMOVED, 0);
        }
        return CellFace.empty();
    }

    private static CellFace buildFace(
            CellState cell,
            RigBlockSnapshot liveBlk,
            DiffKind diffKind,
            int modCount,
            String propSubtype,
            Boolean propBypass,
            String propChannel,
            Fm9UnifiedCatalog catalog
    ) {
        if (cell.shunt()) {
            return new CellFace(CellKind.SHUNT, 0, "Shunt", "", "", false, false,
                    BlockCategory.UTILITY, diffKind, 0);
        }
        if (!cell.isBlock()) {
            return CellFace.empty();
        }
        BlockCategory cat = catalog.routingProfileByEffectId(cell.effectId())
                .map(BlockRoutingProfile::category)
                .orElse(BlockCategory.UTILITY);
        String label = cell.label().isBlank() ? Fm9GridModel.labelFor(cell.effectId(), catalog) : cell.label();
        String subtype = propSubtype != null && !propSubtype.isBlank()
                ? propSubtype
                : (liveBlk != null ? liveBlk.activeSubtype() : "");
        String ch = propChannel != null && !propChannel.isBlank()
                ? propChannel
                : (liveBlk != null ? liveBlk.channelLetter() : "A");
        boolean byp = propBypass != null
                ? propBypass
                : (liveBlk != null && liveBlk.bypassed());
        boolean hasMod = liveBlk != null
                && liveBlk.params().values().stream().anyMatch(DecodedParamValue::modifierDriven);
        return new CellFace(CellKind.BLOCK, cell.effectId(), label, subtype, ch, byp, hasMod, cat, diffKind, modCount);
    }

    // ------------------------------------------------------------------
    // 2× HiDPI Vector Painting
    // ------------------------------------------------------------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            int w = getWidth();
            int h = getHeight();
            g2.setColor(COL_BG);
            g2.fillRect(0, 0, w, h);

            LayoutMetrics m = computeMetrics();
            boolean isProposalView = viewMode != ViewMode.LIVE;

            // Explicit Provenance Register (dashed border + banner caption when showing proposal/diff!)
            if (isProposalView) {
                Color frameCol = viewMode == ViewMode.DIFF_OVERLAY ? COL_DIFF_ADD : ThemeSupport.ACCENT_AMBER;
                g2.setColor(ThemeSupport.withAlpha(frameCol, 24));
                g2.fillRect(2, 2, w - 4, BANNER_H);

                g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
                g2.setColor(frameCol);
                String caption = provenanceCaption();
                g2.drawString(caption, PAD_LEFT, 16);

                if (viewMode == ViewMode.DIFF_OVERLAY) {
                    List<BlockDiff> occluded = occludedRemovals();
                    if (!occluded.isEmpty()) {
                        String names = occluded.stream().map(BlockDiff::label)
                                .collect(java.util.stream.Collectors.joining(", "));
                        int cx = PAD_LEFT + g2.getFontMetrics().stringWidth(caption) + 14;
                        g2.setColor(COL_DIFF_REM);
                        g2.drawString("[-DEL replaced: " + names + "]", cx, 16);
                    }
                    paintLegend(g2, w - 12, 16);
                }

                Stroke old = g2.getStroke();
                g2.setColor(ThemeSupport.withAlpha(frameCol, 180));
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10f, new float[] {6f, 4f}, 0f));
                g2.draw(new RoundRectangle2D.Double(1.5, 1.5, w - 3.0, h - 3.0, 8, 8));
                g2.setStroke(old);
            } else {
                g2.setColor(ThemeSupport.BORDER_SUBTLE);
                g2.draw(new RoundRectangle2D.Double(0.5, 0.5, w - 1.0, h - 1.0, 8, 8));
            }

            // Column headers (C1..C14) and Row headers (R1..R6)
            Font hdrFont = new Font(Font.MONOSPACED, Font.BOLD, 10);
            g2.setFont(hdrFont);
            FontMetrics hfm = g2.getFontMetrics();
            int colHdrY = (isProposalView ? BANNER_H : 2) + 13;
            for (int c = 0; c < Fm9GridModel.COLS; c++) {
                Rectangle r = m.cellRect(0, c);
                String lbl = Integer.toString(c + 1);
                g2.setColor(ThemeSupport.TEXT_MUTED);
                g2.drawString(lbl, r.x + (r.width - hfm.stringWidth(lbl)) / 2, colHdrY);
            }
            for (int r = 0; r < Fm9GridModel.ROWS; r++) {
                Rectangle cell = m.cellRect(r, 0);
                String lbl = "R" + (r + 1);
                g2.setColor(r == Fm9GridModel.SPINE_ROW ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_MUTED);
                g2.drawString(lbl, 6, cell.y + cell.height / 2 + hfm.getAscent() / 2 - 1);
            }

            // 1. Background empty cell slots
            for (int r = 0; r < Fm9GridModel.ROWS; r++) {
                for (int c = 0; c < Fm9GridModel.COLS; c++) {
                    Rectangle rect = m.cellRect(r, c);
                    g2.setColor(COL_SLOT);
                    g2.fill(new RoundRectangle2D.Double(rect.x, rect.y, rect.width, rect.height, 7, 7));
                    g2.setColor(COL_SLOT_BORDER);
                    g2.setStroke(new BasicStroke(0.8f));
                    g2.draw(new RoundRectangle2D.Double(rect.x, rect.y, rect.width, rect.height, 7, 7));
                }
            }

            // 2. Gutter-routed edge-to-edge cables (drawn cleanly between tile edges, NEVER buried!)
            paintAllCables(g2, m);

            // 3. Tiles, shunts, channel pills, bypass state, diff badges, and selection glow
            for (int r = 0; r < Fm9GridModel.ROWS; r++) {
                for (int c = 0; c < Fm9GridModel.COLS; c++) {
                    CellFace face = faceOf(r, c);
                    Rectangle rect = m.cellRect(r, c);
                    if (face.kind() == CellKind.SHUNT) {
                        paintShunt(g2, rect, face);
                    } else if (face.kind() == CellKind.PARKED_SHUNT) {
                        paintParkedShunt(g2, rect, face);
                    } else if (face.kind() == CellKind.BLOCK) {
                        paintBlockTile(g2, rect, face, m);
                    }

                    GridCoord here = new GridCoord(r, c);
                    boolean isSel = here.equals(controller.selectedCoord());
                    boolean isHov = here.equals(hoveredCoord);
                    if (isSel || isHov) {
                        g2.setColor(isSel ? Color.WHITE : ThemeSupport.withAlpha(Color.WHITE, 110));
                        g2.setStroke(new BasicStroke(isSel ? 2.0f : 1.1f));
                        g2.draw(new RoundRectangle2D.Double(
                                rect.x - 1.5, rect.y - 1.5, rect.width + 3.0, rect.height + 3.0, 9, 9));
                    }
                }
            }

            // 4. Moved-block directional amber arcs in DIFF_OVERLAY
            if (viewMode == ViewMode.DIFF_OVERLAY) {
                paintMovedBlockArrows(g2, m, controller.pendingGridDiff());
            }
        } finally {
            g2.dispose();
        }
    }

    private void paintLegend(Graphics2D g2, int rightX, int baselineY) {
        String[] labels = {"+NEW", "-DEL", "⇄MOVE", "✎MOD"};
        Color[] cols = {COL_DIFF_ADD, COL_DIFF_REM, COL_DIFF_MOV, ThemeSupport.ACCENT_BLUE};
        FontMetrics fm = g2.getFontMetrics();
        int x = rightX;
        for (int i = labels.length - 1; i >= 0; i--) {
            int tw = fm.stringWidth(labels[i]) + 8;
            x -= tw + 6;
            g2.setColor(ThemeSupport.withAlpha(cols[i], 38));
            g2.fillRoundRect(x, baselineY - 10, tw, 13, 6, 6);
            g2.setColor(cols[i]);
            g2.drawString(labels[i], x + 4, baselineY);
        }
    }

    private void paintAllCables(Graphics2D g2, LayoutMetrics m) {
        Fm9GridModel live = controller.liveGrid();
        Fm9GridModel proposed = controller.proposedGrid();
        Fm9GridDiff diff = controller.pendingGridDiff();

        if (viewMode == ViewMode.LIVE) {
            for (CableEdge edge : live.cableEdges()) {
                paintCableEdge(g2, m, edge, COL_CABLE, false);
            }
            return;
        }
        if (viewMode == ViewMode.PROPOSED) {
            for (CableEdge edge : proposed.cableEdges()) {
                Color col = diff.isCableAdded(edge) ? COL_CABLE_ADDED : COL_CABLE;
                paintCableEdge(g2, m, edge, col, diff.isCableAdded(edge));
            }
            return;
        }

        // DIFF_OVERLAY: draw removed cables first (coral dashed), then unchanged, then added (emerald dashed)
        for (WireCableOp op : diff.disconnects()) {
            paintCableEdge(g2, m, op.toEdge(), COL_CABLE_REMOVED, true);
        }
        for (CableEdge edge : proposed.cableEdges()) {
            boolean added = diff.isCableAdded(edge);
            paintCableEdge(g2, m, edge, added ? COL_CABLE_ADDED : COL_CABLE, added);
        }
    }

    private void paintCableEdge(Graphics2D g2, LayoutMetrics m, CableEdge edge, Color color, boolean dashed) {
        Rectangle from = m.cellRect(edge.srcRow(), edge.srcCol());
        Rectangle to = m.cellRect(edge.dstRow(), edge.dstCol());
        double x1 = from.x + from.width;
        double y1 = from.y + from.height * 0.5;
        double x2 = to.x;
        double y2 = to.y + to.height * 0.5;

        Stroke old = g2.getStroke();
        g2.setColor(color);
        if (dashed) {
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                    10f, new float[] {5f, 3.5f}, 0f));
        } else {
            g2.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        }

        if (edge.srcRow() == edge.dstRow()) {
            g2.draw(new Line2D.Double(x1, y1, x2, y2));
        } else {
            // Smooth cubic Bezier curving strictly inside the vertical gutter between columns!
            double midX = (x1 + x2) * 0.5;
            g2.draw(new CubicCurve2D.Double(x1, y1, midX, y1, midX, y2, x2, y2));
        }

        // Small port dots at right/left tile edges to accentuate splits & merges cleanly
        g2.fillOval((int) Math.round(x1 - 2.0), (int) Math.round(y1 - 2.0), 4, 4);
        g2.fillOval((int) Math.round(x2 - 2.0), (int) Math.round(y2 - 2.0), 4, 4);
        g2.setStroke(old);
    }

    private void paintShunt(Graphics2D g2, Rectangle rect, CellFace face) {
        int cy = rect.y + rect.height / 2;
        Color wireCol = switch (face.diffKind()) {
            case ADDED -> COL_DIFF_ADD;
            case REMOVED -> COL_DIFF_REM;
            default -> COL_SHUNT_WIRE;
        };
        Stroke old = g2.getStroke();
        g2.setColor(wireCol);
        if (face.diffKind() == DiffKind.ADDED || face.diffKind() == DiffKind.REMOVED) {
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                    10f, new float[] {4f, 3f}, 0f));
        } else {
            g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        }
        g2.drawLine(rect.x, cy, rect.x + rect.width, cy);
        int cx = rect.x + rect.width / 2;
        g2.setColor(COL_BG);
        g2.fillOval(cx - 5, cy - 5, 10, 10);
        g2.setColor(wireCol);
        g2.setStroke(new BasicStroke(1.6f));
        g2.drawOval(cx - 5, cy - 5, 10, 10);
        g2.setStroke(old);
    }

    private void paintParkedShunt(Graphics2D g2, Rectangle rect, CellFace face) {
        int cy = rect.y + rect.height / 2;
        Stroke old = g2.getStroke();

        // Continuous pass-through shunt wire behind the ghost tile so signal flow stays unmistakable
        g2.setColor(COL_SHUNT_WIRE);
        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.drawLine(rect.x, cy, rect.x + rect.width, cy);

        // Translucent dashed "cached in memory" overlay card
        int pad = 2;
        int rx = rect.x + pad;
        int ry = rect.y + pad;
        int rw = Math.max(12, rect.width - pad * 2);
        int rh = Math.max(12, rect.height - pad * 2);
        g2.setColor(new Color(22, 30, 39, 218));
        g2.fillRoundRect(rx, ry, rw, rh, 7, 7);

        g2.setColor(ThemeSupport.withAlpha(COL_SHUNT_WIRE, 190));
        g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                10f, new float[] {4f, 3f}, 0f));
        g2.draw(new RoundRectangle2D.Double(rx, ry, rw, rh, 7, 7));
        g2.setStroke(old);

        // Top-right "SHUNT" pill
        String pill = "SHUNT";
        g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 7));
        FontMetrics pfm = g2.getFontMetrics();
        int pw = pfm.stringWidth(pill) + 6;
        int px = rx + rw - pw - 3;
        int py = ry + 3;
        g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 45));
        g2.fillRoundRect(px, py, pw, 11, 4, 4);
        g2.setColor(ThemeSupport.ACCENT_TEAL);
        g2.drawString(pill, px + 3, py + 8);

        // Top-left cached block name
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        FontMetrics lfm = g2.getFontMetrics();
        int maxTitleW = Math.max(16, rw - pw - 10);
        g2.setColor(new Color(180, 200, 215));
        g2.drawString(truncate(face.label(), lfm, maxTitleW), rx + 5, ry + 13);

        // Bottom "Cached · ← Back" hint
        g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 8));
        FontMetrics sfm = g2.getFontMetrics();
        g2.setColor(COL_SHUNT_WIRE);
        g2.drawString(truncate("Cached · ← Back", sfm, Math.max(12, rw - 10)), rx + 5, ry + rh - 4);
    }

    private void paintBlockTile(Graphics2D g2, Rectangle rect, CellFace face, LayoutMetrics m) {
        Color catAccent = categoryColor(face.category());
        boolean removedGhost = face.diffKind() == DiffKind.REMOVED;
        boolean addedGhost = face.diffKind() == DiffKind.ADDED;
        boolean movedGhost = face.diffKind() == DiffKind.MOVED && viewMode == ViewMode.DIFF_OVERLAY;

        Color fill = removedGhost
                ? ThemeSupport.withAlpha(COL_DIFF_REM, 32)
                : (face.bypassed()
                        ? COL_BYPASS_BG
                        : ThemeSupport.withAlpha(catAccent, addedGhost ? 75 : 58));

        Color border = switch (face.diffKind()) {
            case ADDED -> COL_DIFF_ADD;
            case REMOVED -> COL_DIFF_REM;
            case MOVED -> COL_DIFF_MOV;
            default -> face.bypassed() ? new Color(85, 95, 112) : catAccent;
        };

        g2.setColor(fill);
        g2.fill(new RoundRectangle2D.Double(rect.x, rect.y, rect.width, rect.height, 7, 7));

        // Left category color strip
        if (!removedGhost) {
            g2.setColor(face.bypassed() ? ThemeSupport.withAlpha(catAccent, 110) : catAccent);
            g2.fill(new RoundRectangle2D.Double(rect.x, rect.y, 4, rect.height, 4, 4));
        }

        Stroke old = g2.getStroke();
        g2.setColor(border);
        if (face.bypassed() || removedGhost) {
            g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10f, new float[] {4f, 3f}, 0f));
        } else {
            g2.setStroke(new BasicStroke(addedGhost || movedGhost ? 1.8f : 1.2f));
        }
        g2.draw(new RoundRectangle2D.Double(rect.x, rect.y, rect.width, rect.height, 7, 7));
        g2.setStroke(old);

        // Top-right Channel pill (A..D)
        Rectangle chRect = m.channelPillRect(rect);
        g2.setColor(ThemeSupport.withAlpha(face.bypassed() ? Color.GRAY : catAccent, 72));
        g2.fillRoundRect(chRect.x, chRect.y, chRect.width, chRect.height, 4, 4);
        g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
        FontMetrics cfm = g2.getFontMetrics();
        g2.setColor(face.bypassed() ? ThemeSupport.TEXT_MUTED : Color.WHITE);
        g2.drawString(face.channel(),
                chRect.x + (chRect.width - cfm.stringWidth(face.channel())) / 2,
                chRect.y + chRect.height - 3);

        // Top-left Block label
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        FontMetrics lfm = g2.getFontMetrics();
        int maxTitleW = Math.max(20, rect.width - chRect.width - 14);
        String title = truncate(face.label(), lfm, maxTitleW);
        g2.setColor(removedGhost ? COL_DIFF_REM : (face.bypassed() ? ThemeSupport.TEXT_MUTED : ThemeSupport.TEXT_PRIMARY));
        g2.drawString(title, rect.x + 8, rect.y + 15);

        // Compute diff / param-modified badge width upfront so bottom subtype text never overlaps it
        String badge = null;
        Color badgeCol = null;
        if (face.diffKind() == DiffKind.ADDED) {
            badge = "+NEW";
            badgeCol = COL_DIFF_ADD;
        } else if (face.diffKind() == DiffKind.REMOVED) {
            badge = "-DEL";
            badgeCol = COL_DIFF_REM;
        } else if (face.diffKind() == DiffKind.MOVED) {
            badge = "⇄";
            badgeCol = COL_DIFF_MOV;
        } else if (face.modifiedParamCount() > 0 && viewMode != ViewMode.LIVE) {
            badge = "✎" + face.modifiedParamCount();
            badgeCol = ThemeSupport.ACCENT_BLUE;
        } else if (showGainBadges && viewMode == ViewMode.LIVE && face.effectId() > 0) {
            Fm9GainAuditReport audit = controller.gainAuditReport();
            String gb = audit.tileBadgeByEffectId().get(face.effectId());
            if (gb != null && !gb.isBlank()) {
                badge = gb;
                Severity sev = audit.worstSeverityByEffectId().get(face.effectId());
                badgeCol = sev == Severity.CRITICAL
                        ? COL_DIFF_REM
                        : (sev == Severity.WARNING ? COL_DIFF_MOV : ThemeSupport.ACCENT_TEAL);
            }
        }
        int badgeReservedW = 0;
        int badgeW = 0;
        if (badge != null) {
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 8));
            badgeW = g2.getFontMetrics().stringWidth(badge) + 6;
            badgeReservedW = badgeW + 5;
        }

        // Bottom active subtype subtitle (or BYPASSED) — cleanly truncated before any corner badge
        g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 9));
        FontMetrics sfm = g2.getFontMetrics();
        String subText = face.subtype();
        if (subText.isBlank()) {
            subText = face.bypassed() ? "BYPASSED" : "";
        }
        int maxSubW = Math.max(12, rect.width - 14 - badgeReservedW);
        if (!subText.isBlank() && maxSubW >= 18) {
            String clipped = truncate(subText, sfm, maxSubW);
            g2.setColor(face.bypassed() ? new Color(130, 140, 155) : new Color(195, 210, 226));
            g2.drawString(clipped, rect.x + 8, rect.y + rect.height - 6);
        }

        // Tiny amber Modifier dot if any parameter is modifier-driven (shifted left if badge present)
        if (face.hasModifier()) {
            g2.setColor(ThemeSupport.ACCENT_AMBER);
            g2.fillOval(rect.x + rect.width - 9 - badgeReservedW, rect.y + rect.height - 9, 5, 5);
        }

        // Send/Return loopback indicator badge
        if (face.label().startsWith("Send ") || face.label().startsWith("Rtn ")) {
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
            g2.setColor(new Color(56, 189, 248));
            g2.drawString("↺", rect.x + rect.width - 18 - badgeReservedW, rect.y + rect.height - 6);
        }

        // Render diff / param-modified overlay corner pill
        if (badge != null) {
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 8));
            int bx = rect.x + rect.width - badgeW - 3;
            int by = rect.y + rect.height - 14;
            g2.setColor(badgeCol);
            g2.fillRoundRect(bx, by, badgeW, 11, 4, 4);
            g2.setColor(Color.BLACK);
            g2.drawString(badge, bx + 3, by + 9);
        }
    }

    private void paintMovedBlockArrows(Graphics2D g2, LayoutMetrics m, Fm9GridDiff diff) {
        Stroke old = g2.getStroke();
        g2.setColor(ThemeSupport.withAlpha(COL_DIFF_MOV, 210));
        g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                10f, new float[] {4f, 3f}, 0f));
        for (BlockDiff bd : diff.blocks()) {
            if (bd.kind() != DiffKind.MOVED || bd.from() == null || bd.to() == null) {
                continue;
            }
            Rectangle a = m.cellRect(bd.from().row(), bd.from().col());
            Rectangle b = m.cellRect(bd.to().row(), bd.to().col());
            double x1 = a.getCenterX();
            double y1 = a.getCenterY();
            double x2 = b.getCenterX();
            double y2 = b.getCenterY();
            double ctrlY = Math.min(y1, y2) - 18.0;
            g2.draw(new CubicCurve2D.Double(x1, y1, (x1 + x2) * 0.5, ctrlY, (x1 + x2) * 0.5, ctrlY, x2, y2));
        }
        g2.setStroke(old);
    }

    // ------------------------------------------------------------------
    // Interaction & Context Menu (Decision D6)
    // ------------------------------------------------------------------

    /**
     * Why this canvas will not edit the FM9 directly right now ({@code ""} when it will). Direct
     * edits always act on the live grid, so they are only offered while the live grid is what is
     * drawn and no plan is waiting for review.
     */
    public String directEditBlockedReason() {
        if (viewMode != ViewMode.LIVE) {
            return "This view shows the proposed rig. Switch to Live to edit the FM9 directly.";
        }
        return controller.manualEditBlockedReason();
    }

    private void showContextMenu(GridCoord coord, Point pt) {
        buildContextMenu(coord).show(this, pt.x, pt.y);
    }

    /** Builds the cell menu without showing it (the seam tests use to inspect what a right-click offers). */
    JPopupMenu buildContextMenu(GridCoord coord) {
        JPopupMenu menu = new JPopupMenu();
        String blocked = directEditBlockedReason();
        if (!blocked.isEmpty()) {
            JMenuItem why = new JMenuItem(blocked);
            why.setEnabled(false);
            menu.add(why);
            return menu;
        }
        CellState cell = controller.liveGrid().cellAt(coord.row(), coord.col());
        Fm9UnifiedCatalog catalog = controller.catalog();
        ParkedBlockSlot parked = controller.parkedBlockAt(coord);

        if (parked != null) {
            JMenuItem restoreItem = new JMenuItem("← Back: Restore " + parked.gridLabel() + " (from Memory)");
            restoreItem.addActionListener(e -> controller.restoreParkedBlockAsync(coord));
            menu.add(restoreItem);

            JMenuItem discardItem = new JMenuItem("Discard Cached " + parked.gridLabel() + " (Keep Shunt)");
            discardItem.addActionListener(e -> controller.discardParkedBlock(coord));
            menu.add(discardItem);
        } else if (cell.isBlock()) {
            Optional<BlockSpec> bsOpt = catalog.blockByEffectId(cell.effectId());
            RigBlockSnapshot liveBlk = faceContext().liveByEid().get(cell.effectId());
            String family = bsOpt.map(BlockSpec::family).orElse("");
            int inst = bsOpt.map(b -> b.instanceForEffectId(cell.effectId())).orElse(1);
            boolean bypassed = liveBlk != null && liveBlk.bypassed();

            JMenuItem bypItem = new JMenuItem(bypassed ? "Engage " + cell.label() : "Bypass " + cell.label());
            bypItem.addActionListener(e -> controller.toggleBypassAsync(family, inst, !bypassed));
            menu.add(bypItem);

            JMenu chMenu = new JMenu("Switch Channel");
            for (String ch : List.of("A", "B", "C", "D")) {
                JMenuItem ci = new JMenuItem("Channel " + ch);
                ci.addActionListener(e -> controller.selectChannelAsync(family, inst, ch));
                chMenu.add(ci);
            }
            menu.add(chMenu);

            if (onPrefillPrompt != null) {
                JMenuItem askItem = new JMenuItem("Ask AI to Tweak " + cell.label() + "…");
                askItem.addActionListener(e -> onPrefillPrompt.accept("On " + family + " " + inst + ": "));
                menu.add(askItem);
            }
            menu.addSeparator();

            if (Fm9WorkbenchController.canParkBlockFamily(family)) {
                JMenuItem parkItem = new JMenuItem("Shunt & Cache " + cell.label() + " (Free CPU)");
                parkItem.addActionListener(e -> controller.shuntAndParkBlockAsync(coord));
                menu.add(parkItem);
            }

            JMenuItem bridgeDel = new JMenuItem("Delete & Bridge with Shunt");
            bridgeDel.addActionListener(e -> controller.deleteCellAsync(coord.row(), coord.col(), true));
            menu.add(bridgeDel);

            JMenuItem rawDel = new JMenuItem("Delete Cell (Leave Open)");
            rawDel.addActionListener(e -> controller.deleteCellAsync(coord.row(), coord.col(), false));
            menu.add(rawDel);
        } else {
            // Place off-grid block submenu grouped by BlockCategory
            JMenu placeMenu = new JMenu("Place Block at " + coord.displayTag());
            Map<BlockCategory, JMenu> byCat = new LinkedHashMap<>();
            for (BlockSpec b : catalog.blocks()) {
                if ("CONTROLLERS".equals(b.family())) {
                    continue;
                }
                int freeInst = -1;
                for (int i = 1; i <= b.maxInstances(); i++) {
                    int eid = b.effectIdForInstance(i).orElse(-1);
                    if (eid > 0 && controller.liveGrid().findEffectId(eid).isEmpty()) {
                        freeInst = i;
                        break;
                    }
                }
                if (freeInst < 0) {
                    continue;
                }
                BlockCategory cat = catalog.routingProfile(b.family())
                        .map(BlockRoutingProfile::category).orElse(BlockCategory.UTILITY);
                JMenu catMenu = byCat.computeIfAbsent(cat, c -> {
                    JMenu sub = new JMenu(c.name().replace('_', ' '));
                    placeMenu.add(sub);
                    return sub;
                });
                final int targetInst = freeInst;
                JMenuItem item = new JMenuItem(b.gridLabel() + " " + targetInst + " (" + b.family() + ")");
                item.addActionListener(e -> controller.placeBlockAtAsync(b.family(), targetInst, coord.row(), coord.col()));
                catMenu.add(item);
            }
            menu.add(placeMenu);

            if (!cell.shunt()) {
                JMenuItem shuntItem = new JMenuItem("Place Shunt");
                shuntItem.addActionListener(e -> controller.placeShuntAtAsync(coord.row(), coord.col()));
                menu.add(shuntItem);
            } else {
                JMenuItem delShunt = new JMenuItem("Delete Shunt");
                delShunt.addActionListener(e -> controller.deleteCellAsync(coord.row(), coord.col(), false));
                menu.add(delShunt);
            }
        }

        // Toggle incoming cables from any of the 6 rows in col - 1!
        if (coord.col() > 0) {
            menu.addSeparator();
            JMenu cablesMenu = new JMenu("Incoming Cables from C" + coord.col());
            for (int srcRow = 0; srcRow < Fm9GridModel.ROWS; srcRow++) {
                boolean connected = cell.hasIncomingFrom(srcRow);
                CellState srcCell = controller.liveGrid().cellAt(srcRow, coord.col() - 1);
                String srcName = srcCell.isBlock() ? srcCell.label()
                        : (srcCell.shunt() ? "Shunt" : "empty");
                JCheckBoxMenuItem cb = new JCheckBoxMenuItem(
                        "From R" + (srcRow + 1) + ":C" + coord.col() + " (" + srcName + ")", connected);
                final int sr = srcRow;
                cb.addActionListener(e -> controller.setCableAsync(sr, coord.col() - 1, coord.row(), coord.col(), cb.isSelected()));
                cablesMenu.add(cb);
            }
            menu.add(cablesMenu);
        }
        return menu;
    }

    /** Space: toggles bypass of the selected block, when it is a block on the live grid shown in Live view. */
    void toggleSelectedBypass() {
        GridCoord sel = controller.selectedCoord();
        if (sel == null || viewMode != ViewMode.LIVE) {
            return;
        }
        CellState live = controller.liveGrid().cellAt(sel.row(), sel.col());
        if (!live.isBlock()) {
            return; // nothing on the live grid here (the cell may only exist in a proposal)
        }
        CellFace face = faceOf(sel.row(), sel.col());
        if (face.kind() == CellKind.BLOCK && face.effectId() == live.effectId()) {
            toggleBlockBypass(face.effectId(), !face.bypassed());
        }
    }

    private void toggleBlockBypass(int effectId, boolean nextBypassed) {
        controller.catalog().blockByEffectId(effectId).ifPresent(b ->
                controller.toggleBypassAsync(b.family(), b.instanceForEffectId(effectId), nextBypassed));
    }

    private void cycleChannel(int effectId, String currentChannel) {
        int curIdx = (currentChannel != null && !currentChannel.isBlank())
                ? Math.clamp(currentChannel.charAt(0) - 'A', 0, 3) : 0;
        String nextCh = String.valueOf((char) ('A' + ((curIdx + 1) % 4)));
        controller.catalog().blockByEffectId(effectId).ifPresent(b ->
                controller.selectChannelAsync(b.family(), b.instanceForEffectId(effectId), nextCh));
    }

    private void updateTooltip(GridCoord coord) {
        if (coord == null) {
            setToolTipText(null);
            return;
        }
        CellFace f = faceOf(coord.row(), coord.col());
        if (f.kind() == CellKind.EMPTY) {
            setToolTipText(coord.displayTag() + " (empty — right-click to place block, shunt, or cable)");
        } else if (f.kind() == CellKind.SHUNT) {
            setToolTipText(coord.displayTag() + " · Shunt conduit (right-click to replace with block or edit cables)");
        } else if (f.kind() == CellKind.PARKED_SHUNT) {
            ParkedBlockSlot p = controller.parkedBlockAt(coord);
            String extra = p != null ? String.format(" (~%.0f%% CPU freed)", p.savedCpuPct()) : "";
            setToolTipText(f.label() + " @ " + coord.displayTag()
                    + " · SHUNTED (cached in memory" + extra + ") — click ← Back or double-click to restore");
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append(f.label()).append(" @ ").append(coord.displayTag())
                    .append(" · Ch ").append(f.channel())
                    .append(f.bypassed() ? " · BYPASSED" : " · ENGAGED");
            if (!f.subtype().isBlank()) {
                sb.append(" · ").append(f.subtype());
            }
            if (f.diffKind() != DiffKind.UNCHANGED) {
                sb.append(" [").append(f.diffKind()).append(']');
            }
            if (f.modifiedParamCount() > 0) {
                sb.append(" (").append(f.modifiedParamCount()).append(" proposed param change(s))");
            }
            setToolTipText(sb.toString());
        }
    }

    // ------------------------------------------------------------------
    // Geometry & Category Colors
    // ------------------------------------------------------------------

    private LayoutMetrics computeMetrics() {
        int w = Math.max(400, getWidth());
        int h = Math.max(200, getHeight());
        boolean hasBanner = viewMode != ViewMode.LIVE;
        LayoutMetrics m = new LayoutMetrics();
        m.topY = (hasBanner ? BANNER_H : 2) + COL_HEADER_H + 2;
        double availW = Math.max(200, w - PAD_LEFT - PAD_RIGHT);
        double availH = Math.max(120, h - m.topY - PAD_BOTTOM);
        m.colStep = availW / Fm9GridModel.COLS;
        m.rowStep = availH / Fm9GridModel.ROWS;
        m.gutterX = Math.max(10.0, Math.min(18.0, m.colStep * 0.16));
        m.gutterY = Math.max(6.0, Math.min(12.0, m.rowStep * 0.16));
        m.tileW = Math.max(20.0, m.colStep - m.gutterX);
        m.tileH = Math.max(18.0, m.rowStep - m.gutterY);
        return m;
    }

    private GridCoord hitTest(Point p) {
        LayoutMetrics m = computeMetrics();
        for (int r = 0; r < Fm9GridModel.ROWS; r++) {
            for (int c = 0; c < Fm9GridModel.COLS; c++) {
                if (m.cellRect(r, c).contains(p)) {
                    return new GridCoord(r, c);
                }
            }
        }
        return null;
    }

    public static Color categoryColor(BlockCategory category) {
        if (category == null) {
            return new Color(129, 140, 248);
        }
        return switch (category) {
            case IO -> new Color(100, 116, 139);
            case DYNAMICS -> new Color(6, 182, 212);
            case FILTER_EQ -> new Color(56, 189, 248);
            case DRIVE_AMP -> new Color(245, 158, 11);
            case CAB -> new Color(217, 119, 6);
            case MODULATION -> new Color(168, 85, 247);
            case TIME_AMBIENT -> new Color(20, 184, 166);
            case UTILITY -> new Color(129, 140, 248);
        };
    }

    private static Map<Integer, RigBlockSnapshot> indexLiveBlocks(FullRigSnapshot snap) {
        Map<Integer, RigBlockSnapshot> out = new HashMap<>();
        if (snap != null) {
            for (RigBlockSnapshot blk : snap.blocks()) {
                out.put(blk.effectId(), blk);
            }
        }
        return out;
    }

    private static Map<Integer, Integer> countParamChangesByEffectId(Fm9PlanProposal prop, Fm9UnifiedCatalog catalog) {
        Map<Integer, Integer> counts = new HashMap<>();
        if (prop == null) {
            return counts;
        }
        for (Fm9Action a : prop.actions()) {
            if (a.block().isBlank()) {
                continue;
            }
            if (List.of("set_param", "set_enum", "set_type", "set_cab", "set_bypass", "set_channel").contains(a.kind())) {
                catalog.resolveEffectId(a.block(), a.instance()).ifPresent(eid -> counts.merge(eid, 1, Integer::sum));
            }
        }
        return counts;
    }

    private static Map<Integer, String> proposedSubtypesByEffectId(Fm9PlanProposal prop, Fm9UnifiedCatalog catalog) {
        Map<Integer, String> out = new HashMap<>();
        if (prop != null) {
            for (Fm9Action a : prop.actions()) {
                if ("set_type".equals(a.kind()) && !a.typeName().isBlank()) {
                    catalog.resolveEffectId(a.block(), a.instance()).ifPresent(eid -> out.put(eid, a.typeName()));
                }
            }
        }
        return out;
    }

    private static Map<Integer, Boolean> proposedBypassByEffectId(Fm9PlanProposal prop, Fm9UnifiedCatalog catalog) {
        Map<Integer, Boolean> out = new HashMap<>();
        if (prop != null) {
            for (Fm9Action a : prop.actions()) {
                if ("set_bypass".equals(a.kind()) && a.bypassed() != null) {
                    catalog.resolveEffectId(a.block(), a.instance()).ifPresent(eid -> out.put(eid, a.bypassed()));
                }
            }
        }
        return out;
    }

    private static Map<Integer, String> proposedChannelByEffectId(Fm9PlanProposal prop, Fm9UnifiedCatalog catalog) {
        Map<Integer, String> out = new HashMap<>();
        if (prop != null) {
            for (Fm9Action a : prop.actions()) {
                if ("set_channel".equals(a.kind()) && !a.typeName().isBlank()) {
                    catalog.resolveEffectId(a.block(), a.instance()).ifPresent(eid -> out.put(eid, a.typeName()));
                }
            }
        }
        return out;
    }

    private static String truncate(String text, FontMetrics fm, int maxWidth) {
        if (text == null || text.isEmpty() || fm.stringWidth(text) <= maxWidth) {
            return text == null ? "" : text;
        }
        String s = text;
        while (s.length() > 1 && fm.stringWidth(s + "…") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "…";
    }
}
