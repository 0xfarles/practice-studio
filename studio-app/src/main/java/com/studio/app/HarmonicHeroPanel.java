package com.studio.app;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.ActiveChord;
import com.studio.events.StudioEvent;

/**
 * Glanceable, distraction-free harmonic hero card for the Main Performance View.
 *
 * <p>Displays ONLY high-signal live context:
 * <ul>
 *   <li>Active chord symbol + chord tones &amp; guide tones + mode money note,</li>
 *   <li>Next chord preview with countdown bar on the final 2 beats,</li>
 *   <li>4-beat bar indicator and compact progression strip,</li>
 *   <li>Clean Audiation Lock blank state when ear-training mode hides visual chords.</li>
 * </ul>
 */
public final class HarmonicHeroPanel extends JPanel {

    private final HeroCanvas canvas = new HeroCanvas();
    private final JLabel sessionHeader = new JLabel("No progression loaded — pick a Real Loop, Jam Deck vamp, or AI Architect");
    private final JLabel modeBadge = new JLabel("GHOST ANCHOR");
    private final JLabel promptBadge = new JLabel("MRT3 Prompt: —");
    private boolean realLoopsActive;
    private boolean ghostAnchorEnabled;

    public HarmonicHeroPanel() {
        super(new BorderLayout(0, 8));
        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());

        JPanel topRow = new JPanel(new BorderLayout(10, 0));
        topRow.setOpaque(false);
        sessionHeader.setForeground(ThemeSupport.TEXT_MUTED);
        sessionHeader.setFont(sessionHeader.getFont().deriveFont(Font.BOLD, 12f));

        modeBadge.setOpaque(true);
        modeBadge.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 42));
        modeBadge.setForeground(ThemeSupport.ACCENT_TEAL);
        modeBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        modeBadge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 160), 1, true),
                BorderFactory.createEmptyBorder(1, 6, 1, 6)));
        modeBadge.setVisible(false);

        promptBadge.setForeground(ThemeSupport.ACCENT_TEAL);
        promptBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));

        JPanel rightBadges = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBadges.setOpaque(false);
        rightBadges.add(modeBadge);
        rightBadges.add(promptBadge);

        topRow.add(sessionHeader, BorderLayout.WEST);
        topRow.add(rightBadges, BorderLayout.EAST);

        add(topRow, BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);
    }

    public void setGhostAnchorEnabled(boolean enabled) {
        this.ghostAnchorEnabled = enabled;
        refreshModeBadge();
    }

    public void setRealLoopsActive(boolean active) {
        this.realLoopsActive = active;
        refreshModeBadge();
    }

    private void refreshModeBadge() {
        if (realLoopsActive) {
            modeBadge.setText("REAL AUDIO · 48 kHz");
            modeBadge.setVisible(true);
        } else if (ghostAnchorEnabled) {
            modeBadge.setText("GHOST ANCHOR");
            modeBadge.setVisible(true);
        } else {
            modeBadge.setVisible(false);
        }
        revalidate();
        repaint();
    }

    public void onChordChanged(StudioEvent.ChordChangedEvent event, List<ActiveChord> formChords) {
        String sourceTag = switch (event.source()) {
            case CHORDPULSE_JAMDECK -> "Jam Deck -> ChordPulse";
            case CHORDPULSE_LLM -> "AI -> ChordPulse";
            case JAMDECK_MANUAL -> "Jam Deck (Manual)";
            case REAL_STEM_LOOPER -> "Real Loops (48 kHz)";
            case NONE -> "Idle";
        };
        sessionHeader.setText(String.format("%s  ·  %d BPM  ·  %s",
                event.sessionTitle().isBlank() ? "Untitled Progression" : event.sessionTitle(),
                event.bpm(),
                sourceTag));
        canvas.updateChord(event, formChords);
    }

    public void onBeatTick(StudioEvent.BeatTickEvent tick) {
        canvas.updateBeat(tick);
    }

    public void onPromptSelected(StudioEvent.PromptSelectedEvent prompt) {
        promptBadge.setText(String.format("Active Prompt: %s (%s) [%s]",
                prompt.song(), prompt.vibe(), prompt.presetId()));
    }

    public String displayedSymbol() {
        return canvas.displayedSymbol();
    }

    /** Registers a callback invoked when the user clicks a chord pill in the bottom progression strip. */
    public void setOnChordPillClicked(BiConsumer<Integer, Boolean> onChordPillClicked) {
        canvas.setOnChordPillClicked(onChordPillClicked);
    }

    private static final class HeroCanvas extends JPanel {
        private StudioEvent.ChordChangedEvent chordEvent;
        private StudioEvent.BeatTickEvent beatTick;
        private List<ActiveChord> formChords = List.of();
        private final List<Rectangle> pillRects = new ArrayList<>();
        private BiConsumer<Integer, Boolean> onChordPillClicked;

        HeroCanvas() {
            setOpaque(true);
            setBackground(ThemeSupport.BG_APP);
            setPreferredSize(new Dimension(540, 192));
            setMinimumSize(new Dimension(420, 182));
            setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (onChordPillClicked == null) {
                        return;
                    }
                    for (int i = 0; i < pillRects.size(); i++) {
                        if (pillRects.get(i).contains(e.getPoint())) {
                            onChordPillClicked.accept(i, SwingUtilities.isRightMouseButton(e));
                            return;
                        }
                    }
                }
            });
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    boolean hit = false;
                    for (Rectangle r : pillRects) {
                        if (r.contains(e.getPoint())) {
                            hit = true;
                            break;
                        }
                    }
                    setCursor(Cursor.getPredefinedCursor(hit ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }
            });
        }

        void setOnChordPillClicked(BiConsumer<Integer, Boolean> handler) {
            this.onChordPillClicked = handler;
        }

        void updateChord(StudioEvent.ChordChangedEvent ev, List<ActiveChord> allChords) {
            this.chordEvent = ev;
            this.formChords = allChords == null ? List.of() : List.copyOf(allChords);
            repaint();
        }

        void updateBeat(StudioEvent.BeatTickEvent tick) {
            this.beatTick = tick;
            repaint();
        }

        String displayedSymbol() {
            if (chordEvent == null || chordEvent.current() == null) {
                return "";
            }
            return chordEvent.audiationBlanked() ? "AUDIATION" : chordEvent.current().symbol();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            g2.setColor(ThemeSupport.BG_APP);
            g2.fillRect(0, 0, w, h);

            if (chordEvent == null || chordEvent.current() == null) {
                g2.setColor(ThemeSupport.TEXT_MUTED);
                g2.setFont(getFont().deriveFont(Font.PLAIN, 16f));
                String msg = "Ready — Roll a Jam Deck vamp or generate a ChordPulse progression";
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, h / 2);
                g2.dispose();
                return;
            }

            boolean blanked = chordEvent.audiationBlanked();
            int beatsPerBar = Math.max(1, chordEvent.beatsPerBar());
            int beatInBar = beatTick != null ? beatTick.beatInBar() : 0;
            int barIndex = beatTick != null ? beatTick.barIndex() : 0;
            boolean playing = beatTick != null && beatTick.playing();

            // 1. Beat dots & bar badge at top
            int dotY = 20;
            int dotStartX = 24;
            for (int b = 0; b < beatsPerBar; b++) {
                boolean activeBeat = playing && b == beatInBar;
                int x = dotStartX + b * 24;
                Color dotColor = activeBeat
                        ? (b == 0 ? ThemeSupport.ACCENT_AMBER : ThemeSupport.ACCENT_TEAL)
                        : ThemeSupport.BG_ELEVATED;
                g2.setColor(dotColor);
                g2.fillOval(x, dotY - 7, 14, 14);
                g2.setColor(activeBeat ? Color.WHITE : ThemeSupport.BORDER_SUBTLE);
                g2.drawOval(x, dotY - 7, 14, 14);
            }
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
            g2.setColor(ThemeSupport.TEXT_MUTED);
            String barText = String.format("BAR %d · BEAT %d/%d%s",
                    barIndex + 1, beatInBar + 1, beatsPerBar,
                    (beatTick != null && beatTick.approximate()) ? " (approx — tap Sync)" : "");
            g2.drawString(barText, dotStartX + beatsPerBar * 24 + 14, dotY + 4);

            int stripH = 28;
            int stripY = h - stripH - 8;
            int contentTop = 36;
            int contentBot = Math.max(contentTop + 86, stripY - 8);
            int contentH = contentBot - contentTop;

            // 2. Hero Current Chord OR Audiation Lock Blind Card
            if (blanked) {
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 28));
                g2.fillRoundRect(24, contentTop, w - 48, contentH, 12, 12);
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 170));
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(24, contentTop, w - 48, contentH, 12, 12);

                g2.setColor(ThemeSupport.ACCENT_AMBER);
                g2.setFont(getFont().deriveFont(Font.BOLD, 26f));
                String lockText = "AUDIATION LOCK — USE YOUR EARS";
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(lockText, (w - fm.stringWidth(lockText)) / 2, contentTop + contentH / 2 - 2);

                g2.setColor(ThemeSupport.TEXT_MUTED);
                g2.setFont(getFont().deriveFont(Font.PLAIN, 13f));
                String hint = "Chart hidden on bar cycle — hold Peek or toggle Audiation off to reveal";
                FontMetrics fm2 = g2.getFontMetrics();
                g2.drawString(hint, (w - fm2.stringWidth(hint)) / 2, contentTop + contentH / 2 + 24);
            } else {
                ActiveChord curr = chordEvent.current();
                ActiveChord next = chordEvent.next();

                int nextBoxW = Math.min(185, Math.max(145, w / 3));
                int mainW = Math.max(210, w - nextBoxW - 60);

                // Main active chord symbol (scales cleanly with Hero height)
                float chordFontSize = contentH < 112 ? 54f : 62f;
                g2.setColor(ThemeSupport.TEXT_PRIMARY);
                g2.setFont(getFont().deriveFont(Font.BOLD, chordFontSize));
                g2.drawString(curr.symbol(), 28, contentTop + Math.round(chordFontSize * 0.96f));

                // Chord tones & Guide tones anchored cleanly above progression strip
                String tones = curr.chordTonePitchClasses().stream()
                        .map(ActiveChord::pitchName)
                        .collect(Collectors.joining(" · "));
                String guides = curr.guideTonePitchClasses().stream()
                        .map(ActiveChord::pitchName)
                        .collect(Collectors.joining(", "));
                String money = curr.moneyNoteSemitone() != null
                        ? "   ★ Money: " + ActiveChord.pitchName(curr.moneyNoteSemitone())
                        : "";

                g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 13));
                g2.setColor(ThemeSupport.ACCENT_TEAL);
                g2.drawString("Chord Tones: " + tones, 30, contentBot - 22);
                g2.setColor(ThemeSupport.ACCENT_AMBER);
                g2.drawString("Guide Tones: " + guides + money, 30, contentBot - 4);

                // Next chord preview box
                int nx = 30 + mainW + 14;
                int ny = contentTop;
                int nh = contentH;
                g2.setColor(ThemeSupport.BG_CARD);
                g2.fillRoundRect(nx, ny, nextBoxW, nh, 10, 10);
                g2.setColor(ThemeSupport.BORDER_SUBTLE);
                g2.drawRoundRect(nx, ny, nextBoxW, nh, 10, 10);

                g2.setFont(getFont().deriveFont(Font.BOLD, 11f));
                g2.setColor(ThemeSupport.TEXT_MUTED);
                g2.drawString("UP NEXT", nx + 14, ny + 20);

                g2.setFont(getFont().deriveFont(Font.BOLD, 34f));
                g2.setColor(ThemeSupport.ACCENT_BLUE);
                String nextSym = next != null ? next.symbol() : "—";
                g2.drawString(nextSym, nx + 14, ny + Math.min(64, nh - 34));

                // Countdown urgency bar during final 2 beats before change
                if (beatTick != null && beatTick.playing() && beatTick.beatsUntilChordChange() <= 2.0) {
                    double frac = 1.0 - Math.max(0.0, Math.min(2.0, beatTick.beatsUntilChordChange())) / 2.0;
                    int barW = nextBoxW - 28;
                    g2.setColor(ThemeSupport.BG_ELEVATED);
                    g2.fillRoundRect(nx + 14, ny + nh - 20, barW, 10, 5, 5);
                    g2.setColor(ThemeSupport.ACCENT_AMBER);
                    g2.fillRoundRect(nx + 14, ny + nh - 20, (int) Math.round(barW * frac), 10, 5, 5);
                } else {
                    g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
                    g2.setColor(ThemeSupport.TEXT_MUTED);
                    String sub = next != null ? "Guide -> " + next.guideTonePitchClasses().stream()
                            .map(ActiveChord::pitchName).collect(Collectors.joining(", ")) : "Loop";
                    g2.drawString(sub, nx + 14, ny + nh - 12);
                }
            }

            // 3. Compact Progression Strip along the bottom
            paintProgressionStrip(g2, w, h, stripY, stripH, blanked);
            g2.dispose();
        }

        private void paintProgressionStrip(Graphics2D g2, int w, int h, int stripY, int stripH, boolean blanked) {
            pillRects.clear();
            int padX = 24;
            int availW = w - padX * 2;
            if (formChords.isEmpty() || availW <= 40) {
                return;
            }
            int count = Math.min(formChords.size(), 12);
            int gap = 6;
            int cellW = Math.max(44, (availW - gap * (count - 1)) / count);
            g2.setFont(getFont().deriveFont(Font.BOLD, 13f));
            FontMetrics fm = g2.getFontMetrics();

            for (int i = 0; i < count; i++) {
                int x = padX + i * (cellW + gap);
                pillRects.add(new Rectangle(x, stripY, cellW, stripH));
                boolean active = chordEvent != null && i == chordEvent.chordIndex();
                g2.setColor(active
                        ? ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 55)
                        : ThemeSupport.BG_CARD);
                g2.fillRoundRect(x, stripY, cellW, stripH, 7, 7);
                g2.setColor(active ? ThemeSupport.ACCENT_TEAL : ThemeSupport.BORDER_SUBTLE);
                g2.setStroke(new BasicStroke(active ? 1.8f : 1.0f));
                g2.drawRoundRect(x, stripY, cellW, stripH, 7, 7);

                String label = blanked ? "?" : formChords.get(i).symbol();
                g2.setColor(active ? ThemeSupport.TEXT_PRIMARY : ThemeSupport.TEXT_MUTED);
                g2.drawString(label, x + (cellW - fm.stringWidth(label)) / 2,
                        stripY + (stripH + fm.getAscent()) / 2 - 2);
            }
        }
    }
}
