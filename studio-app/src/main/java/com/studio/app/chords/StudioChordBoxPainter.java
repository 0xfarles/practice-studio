package com.studio.app.chords;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;

import com.javabot.jamhunter.theory.Voicing;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.ChordViewProfileSnapshot;

/**
 * Pure {@link Graphics2D} FlatDarkLaf vertical 6-string guitar chord-box renderer.
 *
 * <p>Color-codes each note by musical function:
 * <ul>
 *   <li><b>Teal:</b> Root ({@code R})</li>
 *   <li><b>Amber:</b> Guide tones ({@code 3}, {@code b3}, {@code 7}, {@code b7}, {@code b5})</li>
 *   <li><b>Violet:</b> Suspended &amp; extension colors ({@code 2}, {@code 4}, {@code 9}, {@code 11}, {@code 6})</li>
 *   <li><b>Bright Ink:</b> Fifth ({@code 5})</li>
 * </ul>
 */
public final class StudioChordBoxPainter {

    public static final int FRET_ROWS = 5;
    private static final Color FIFTH_INK = new Color(0xD8, 0xE2, 0xF0);
    private static final Color DOT_TEXT_DARK = new Color(0x0B, 0x0F, 0x18);

    private StudioChordBoxPainter() {
    }

    public static void paint(
            Graphics2D g,
            int x,
            int y,
            int w,
            int h,
            VoicingOption option,
            String labelMode,
            boolean dimmed
    ) {
        if (option == null || w < 24 || h < 24) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int startFret = option.highFret() <= FRET_ROWS ? 1 : Math.max(1, option.lowFret());
            double markH = Math.max(11.0, h * 0.17);
            double minLeft = startFret >= 10 ? 30.0 : (startFret > 1 ? 24.0 : 10.0);
            double leftMargin = startFret > 1 ? Math.max(minLeft, w * 0.25) : Math.max(minLeft, w * 0.14);
            double rightMargin = Math.max(8.0, w * 0.10);
            double gridX = x + leftMargin;
            double gridW = Math.max(18.0, w - leftMargin - rightMargin);
            double gridY = y + markH + 2.0;
            double gridH = Math.max(20.0, h - markH - 5.0);
            double rowH = gridH / FRET_ROWS;
            double markY = y + markH * 0.5;
            double dotR = Math.max(4.0, Math.min(gridW / 5.0, rowH) * 0.43);
            double markR = Math.max(2.6, Math.min(4.8, dotR * 0.55));

            Color wireColor = dimmed
                    ? ThemeSupport.withAlpha(ThemeSupport.BORDER_SUBTLE, 140)
                    : ThemeSupport.BORDER_SUBTLE;
            Color nutColor = dimmed ? ThemeSupport.TEXT_MUTED : ThemeSupport.TEXT_PRIMARY;

            // Horizontal frets (thick nut when in 1st position)
            for (int r = 0; r <= FRET_ROWS; r++) {
                boolean isNut = (r == 0 && startFret == 1);
                g2.setColor(isNut ? nutColor : wireColor);
                g2.setStroke(new BasicStroke(isNut ? 3.0f : 1.0f));
                double fy = gridY + r * rowH;
                g2.draw(new Line2D.Double(gridX, fy, gridX + gridW, fy));
            }

            // Vertical strings (6 = low E leftmost, 1 = high e rightmost)
            g2.setColor(wireColor);
            g2.setStroke(new BasicStroke(1.0f));
            for (int s = 6; s >= 1; s--) {
                double sx = stringX(gridX, gridW, s);
                g2.draw(new Line2D.Double(sx, gridY, sx, gridY + gridH));
            }

            // Position badge ("5fr" / "12fr") tucked cleanly left of any low-E dot
            if (startFret > 1) {
                g2.setColor(dimmed ? ThemeSupport.TEXT_MUTED : ThemeSupport.TEXT_PRIMARY);
                g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, Math.max(9, Math.min(11, (int) Math.round(h * 0.11)))));
                FontMetrics fm = g2.getFontMetrics();
                String frLabel = startFret + "fr";
                double labelX = Math.max(x + 1, gridX - dotR - fm.stringWidth(frLabel) - 3.0);
                g2.drawString(frLabel,
                        (float) labelX,
                        (float) (gridY + rowH * 0.5 + fm.getAscent() / 2.0 - 1));
            }

            // Optional rounded barre across lowFret
            if (option.hasBarre() && option.lowFret() >= startFret && option.lowFret() < startFret + FRET_ROWS) {
                double left = stringX(gridX, gridW, option.barreFromString());
                double right = stringX(gridX, gridW, 1);
                double cy = gridY + (option.lowFret() - startFret + 0.5) * rowH;
                double barH = dotR * 1.45;
                g2.setColor(ThemeSupport.withAlpha(FIFTH_INK, dimmed ? 95 : 155));
                g2.fill(new RoundRectangle2D.Double(
                        left - dotR * 0.7, cy - barH / 2.0,
                        (right - left) + dotR * 1.4, barH, barH, barH));
            }

            boolean showIntervals = ChordViewProfileSnapshot.LABELS_INTERVALS.equalsIgnoreCase(labelMode);
            boolean showNotes = ChordViewProfileSnapshot.LABELS_NOTES.equalsIgnoreCase(labelMode);
            boolean drawTextInside = (showIntervals || showNotes) && dotR >= 5.2;
            Font dotFont = drawTextInside
                    ? new Font(Font.SANS_SERIF, Font.BOLD, Math.max(8, (int) Math.round(dotR * 1.18)))
                    : null;

            for (int s = 6; s >= 1; s--) {
                double sx = stringX(gridX, gridW, s);
                int fret = option.fretOn(s);
                Color toneColor = colorForRole(option.roleOn(s), dimmed);

                if (fret == Voicing.MUTED) {
                    g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, dimmed ? 110 : 175));
                    g2.setStroke(new BasicStroke(1.3f));
                    g2.draw(new Line2D.Double(sx - markR, markY - markR, sx + markR, markY + markR));
                    g2.draw(new Line2D.Double(sx - markR, markY + markR, sx + markR, markY - markR));
                } else if (fret == 0) {
                    g2.setColor(toneColor);
                    g2.setStroke(new BasicStroke(1.8f));
                    g2.draw(new Ellipse2D.Double(sx - markR, markY - markR, markR * 2.0, markR * 2.0));
                } else if (fret >= startFret && fret < startFret + FRET_ROWS) {
                    double cy = gridY + (fret - startFret + 0.5) * rowH;
                    g2.setColor(toneColor);
                    g2.fill(new Ellipse2D.Double(sx - dotR, cy - dotR, dotR * 2.0, dotR * 2.0));

                    if (drawTextInside) {
                        String text = showIntervals ? option.intervalOn(s) : option.noteOn(s);
                        if (!text.isEmpty()) {
                            g2.setFont(dotFont);
                            FontMetrics fm = g2.getFontMetrics();
                            g2.setColor(DOT_TEXT_DARK);
                            g2.drawString(text,
                                    (float) (sx - fm.stringWidth(text) / 2.0),
                                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
                        }
                    }
                }
            }
        } finally {
            g2.dispose();
        }
    }

    public static Color colorForRole(VoicingOption.DotRole role, boolean dimmed) {
        Color base = switch (role) {
            case ROOT -> ThemeSupport.ACCENT_TEAL;
            case GUIDE -> ThemeSupport.ACCENT_AMBER;
            case SUS_COLOR -> ThemeSupport.ACCENT_VIOLET;
            case FIFTH, NONE -> FIFTH_INK;
        };
        return dimmed ? ThemeSupport.withAlpha(base, 175) : base;
    }

    private static double stringX(double gridX, double gridW, int string) {
        return gridX + gridW * (6 - string) / 5.0;
    }
}
