package com.studio.fm9.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockCategory;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.CableEdge;
import com.studio.fm9.grid.Fm9GridModel.CellState;

/**
 * Compact {@code 38 px} multi-row FM9 signal-chain mini-map strip mounted inside
 * {@link com.studio.fm9.Fm9ToneDrawer} (Tab 1: Performance), paired with a 1-click
 * {@code Grid ↗} jump button opening the full-width {@link Fm9RigTabPanel} (Tab 5).
 */
public final class Fm9MiniChainBar extends JPanel {

    private final Fm9WorkbenchController controller;
    private final Runnable onOpenGridTab;
    private final JButton openGridBtn = new JButton("Grid ↗");

    private final JPanel miniCanvas = new JPanel() {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            paintMiniChain((Graphics2D) g);
        }
    };

    public Fm9MiniChainBar(Fm9WorkbenchController controller, Runnable onOpenGridTab) {
        super(new BorderLayout(6, 0));
        this.controller = controller;
        this.onOpenGridTab = onOpenGridTab;

        setOpaque(true);
        setBackground(new Color(20, 25, 34));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(3, 6, 3, 4)));
        setPreferredSize(new Dimension(340, 38));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));

        miniCanvas.setOpaque(false);
        miniCanvas.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        miniCanvas.setToolTipText("Live FM9 6×14 signal chain overview — click to open full FM9 Rig Grid view (⌘5)");
        miniCanvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (onOpenGridTab != null) {
                    onOpenGridTab.run();
                }
            }
        });

        openGridBtn.setFocusable(false);
        openGridBtn.setFont(openGridBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        openGridBtn.setMargin(new java.awt.Insets(2, 7, 2, 7));
        openGridBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openGridBtn.setToolTipText("Open full 6×14 FM9 Routing Grid, Block Inspector & Diff Overlay (⌘5)");
        openGridBtn.addActionListener(e -> {
            if (onOpenGridTab != null) {
                onOpenGridTab.run();
            }
        });
        openGridBtn.setVisible(onOpenGridTab != null);

        add(miniCanvas, BorderLayout.CENTER);
        add(openGridBtn, BorderLayout.EAST);
    }

    public void refresh() {
        Fm9PlanProposal prop = controller.pendingProposal();
        boolean hasDiff = prop != null && prop.hasTopologyChanges();
        if (hasDiff) {
            openGridBtn.setText("Diff ↗");
            openGridBtn.setForeground(ThemeSupport.ACCENT_AMBER);
        } else {
            openGridBtn.setText("Grid ↗");
            openGridBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        }
        miniCanvas.repaint();
    }

    private void paintMiniChain(Graphics2D g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Fm9PlanProposal prop = controller.pendingProposal();
            Fm9GridModel grid = (prop != null && prop.hasTopologyChanges() && prop.targetGrid() != null)
                    ? prop.targetGrid()
                    : controller.liveGrid();

            int w = miniCanvas.getWidth();
            int h = miniCanvas.getHeight();
            if (w < 40 || h < 12) {
                return;
            }

            // Determine occupied row span so single-row rigs center vertically and multi-row rigs spread cleanly
            int minR = Fm9GridModel.ROWS;
            int maxR = -1;
            for (int r = 0; r < Fm9GridModel.ROWS; r++) {
                for (int c = 0; c < Fm9GridModel.COLS; c++) {
                    if (!grid.cellAt(r, c).isEmpty()) {
                        minR = Math.min(minR, r);
                        maxR = Math.max(maxR, r);
                    }
                }
            }
            if (maxR < minR) {
                g2.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 10));
                g2.setColor(ThemeSupport.TEXT_MUTED);
                g2.drawString("No FM9 grid loaded", 4, h / 2 + 4);
                return;
            }

            int rowCount = Math.max(1, maxR - minR + 1);
            double colStep = (w - 6.0) / Fm9GridModel.COLS;
            double rowStep = (h - 4.0) / rowCount;
            int pillW = Math.max(6, (int) Math.round(colStep - 4.0));
            int pillH = Math.max(5, Math.min(11, (int) Math.round(rowStep - 3.0)));

            // Draw miniature cables
            g2.setStroke(new BasicStroke(1.2f));
            g2.setColor(new Color(95, 165, 155));
            for (CableEdge edge : grid.cableEdges()) {
                if (edge.srcRow() < minR || edge.srcRow() > maxR || edge.dstRow() < minR || edge.dstRow() > maxR) {
                    continue;
                }
                int x1 = (int) Math.round(3 + edge.srcCol() * colStep + pillW);
                int y1 = (int) Math.round(2 + (edge.srcRow() - minR + 0.5) * rowStep);
                int x2 = (int) Math.round(3 + edge.dstCol() * colStep);
                int y2 = (int) Math.round(2 + (edge.dstRow() - minR + 0.5) * rowStep);
                g2.drawLine(x1, y1, x2, y2);
            }

            // Draw miniature block pills / shunt wires
            for (int r = minR; r <= maxR; r++) {
                int cy = (int) Math.round(2 + (r - minR + 0.5) * rowStep);
                for (int c = 0; c < Fm9GridModel.COLS; c++) {
                    CellState st = grid.cellAt(r, c);
                    int x = (int) Math.round(3 + c * colStep);
                    if (st.shunt()) {
                        g2.setColor(new Color(115, 165, 180));
                        g2.drawLine(x, cy, x + pillW, cy);
                    } else if (st.isBlock()) {
                        BlockCategory cat = controller.catalog().routingProfileByEffectId(st.effectId())
                                .map(BlockRoutingProfile::category)
                                .orElse(BlockCategory.UTILITY);
                        g2.setColor(Fm9GridCanvas.categoryColor(cat));
                        g2.fillRoundRect(x, cy - pillH / 2, pillW, pillH, 3, 3);
                    }
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
