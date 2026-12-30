package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;

import com.javabot.cp.playhead.PlayheadClock;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.harmonic.ConductorTriggerTarget;

/**
 * Compact bar-quantized Section Strip sitting directly above {@link HarmonicHeroPanel}.
 *
 * <p>Shows clickable section pills ({@code [1: Dark Groove · Clav]}), clearly highlighting:
 * <ul>
 *   <li>Active section (teal accent),</li>
 *   <li>Queued next section (pulsing amber with live {@code QUEUED (X.Xb)} beat countdown),</li>
 *   <li>Right-aligned {@code Pre-Swell on Queue} toggle controlling MRT3 ladder lead-in choreography.</li>
 * </ul>
 * Left-click queues (or cancels if already queued); {@code Shift+Click} triggers an immediate cut.
 */
public final class SectionStripPanel extends JPanel {

    private final ConductorTriggerTarget triggerTarget;
    private final MrtLadderConductor ladderConductor;

    private final JPanel pillsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
    private final JToggleButton preSwellToggle = new JToggleButton("Pre-Swell on Queue");
    private final JLabel emptyHint = new JLabel("Single loop — open AI Architect to build multi-section jam arcs");

    private final List<JButton> pillButtons = new ArrayList<>();
    private List<JamSectionSummary> sections = List.of();
    private int activeIndex = -1;
    private Integer queuedIndex;
    private double queuedBeatsRemaining;
    private int pulseStep;

    public SectionStripPanel(
            ConductorTriggerTarget triggerTarget,
            MrtLadderConductor ladderConductor,
            boolean initialPreSwell
    ) {
        super(new BorderLayout(8, 0));
        this.triggerTarget = Objects.requireNonNull(triggerTarget, "triggerTarget");
        this.ladderConductor = ladderConductor;

        setBackground(ThemeSupport.BG_CARD);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)));

        pillsRow.setOpaque(false);
        emptyHint.setForeground(ThemeSupport.TEXT_MUTED);
        emptyHint.setFont(emptyHint.getFont().deriveFont(Font.ITALIC, 11.5f));
        pillsRow.add(emptyHint);

        preSwellToggle.setSelected(initialPreSwell);
        preSwellToggle.setFocusable(false);
        preSwellToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        preSwellToggle.setToolTipText(
                "ON: fire target MRT3 ladder rung immediately on queue so the band swells over 1-2 bars before Beat 1.\n"
                        + "OFF: flip both MRT3 ladder rung and ChordPulse chords together on Beat 1.");
        preSwellToggle.addActionListener(e -> {
            boolean on = preSwellToggle.isSelected();
            this.triggerTarget.setPreSwellOnQueue(on);
            stylePreSwellButton();
        });
        stylePreSwellButton();

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);
        right.add(preSwellToggle);

        add(pillsRow, BorderLayout.CENTER);
        add(right, BorderLayout.EAST);

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                revalidate();
            }
        });
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        int totalW = getWidth();
        if (totalW <= 0) {
            return new Dimension(540, Math.max(40, d.height));
        }
        int rightW = getComponentCount() > 1 ? getComponent(1).getPreferredSize().width : 120;
        int avail = Math.max(180, totalW - rightW - 36);
        int x = 0;
        int rows = 1;
        int rowH = 28;
        for (var c : pillsRow.getComponents()) {
            Dimension cd = c.getPreferredSize();
            rowH = Math.max(rowH, cd.height);
            if (x > 0 && x + cd.width > avail) {
                rows++;
                x = cd.width;
            } else {
                x += (x > 0 ? 5 : 0) + cd.width;
            }
        }
        int height = rows * rowH + Math.max(0, rows - 1) * 4 + 14;
        return new Dimension(Math.min(520, d.width), Math.max(40, height));
    }

    public void onArrangementLoaded(StudioEvent.ArrangementLoadedEvent ev) {
        this.sections = ev.sections() == null ? List.of() : List.copyOf(ev.sections());
        this.activeIndex = ev.activeSectionIndex();
        this.queuedIndex = null;
        this.queuedBeatsRemaining = 0.0;
        rebuildPills();
    }

    public void onSectionQueued(StudioEvent.SectionQueuedEvent ev) {
        this.activeIndex = ev.currentSectionIndex();
        this.queuedIndex = ev.queuedSectionIndex();
        this.queuedBeatsRemaining = Math.max(0.0, ev.beatsRemaining());
        if (preSwellToggle.isSelected() != ev.preSwellEnabled()) {
            preSwellToggle.setSelected(ev.preSwellEnabled());
            stylePreSwellButton();
        }
        refreshPillStyles();
    }

    public void onSectionChanged(StudioEvent.SectionChangedEvent ev) {
        this.activeIndex = ev.activeSectionIndex();
        this.queuedIndex = null;
        this.queuedBeatsRemaining = 0.0;
        refreshPillStyles();
    }

    public void onBeatTick(StudioEvent.BeatTickEvent tick) {
        if (queuedIndex == null || !tick.playing() || tick.loopTicks() <= 0) {
            return;
        }
        double remTicks = Math.max(0.0, tick.loopTicks() - tick.positionTicks());
        this.queuedBeatsRemaining = remTicks / (double) PlayheadClock.TICKS_PER_BEAT;
        this.pulseStep = (this.pulseStep + 1) % 36;
        refreshPillStyles();
    }

    public int pillCount() {
        return pillButtons.size();
    }

    public boolean isPreSwellSelected() {
        return preSwellToggle.isSelected();
    }

    private void rebuildPills() {
        pillsRow.removeAll();
        pillButtons.clear();

        if (sections.isEmpty()) {
            pillsRow.add(emptyHint);
        } else {
            for (int i = 0; i < sections.size(); i++) {
                int idx = i;
                JamSectionSummary sec = sections.get(i);
                JButton pill = new JButton();
                pill.setFocusable(false);
                pill.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                pill.setFont(pill.getFont().deriveFont(Font.BOLD, 11.5f));
                pill.setToolTipText(buildTooltip(idx, sec));
                pill.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (e.isShiftDown()) {
                            triggerTarget.switchSectionNow(idx);
                        } else {
                            triggerTarget.queueSection(idx);
                        }
                    }
                });
                pillButtons.add(pill);
                pillsRow.add(pill);
            }
        }
        refreshPillStyles();
        pillsRow.revalidate();
        pillsRow.repaint();
    }

    private void refreshPillStyles() {
        for (int i = 0; i < pillButtons.size() && i < sections.size(); i++) {
            JButton btn = pillButtons.get(i);
            JamSectionSummary sec = sections.get(i);
            boolean isActive = (i == activeIndex);
            boolean isQueued = (queuedIndex != null && queuedIndex == i);

            String rungTag = ladderConductor != null ? ladderConductor.rungDisplayTag(sec) : sec.recommendedRung();
            String shortLabel = stripLeadingNumber(sec.label(), i + 1);
            StringBuilder text = new StringBuilder();
            text.append(i + 1).append(": ").append(shortLabel);
            if (isQueued) {
                text.append(String.format(" · QUEUED (%.1fb)", queuedBeatsRemaining));
            } else if (rungTag != null && !rungTag.isBlank()) {
                text.append(" · ").append(rungTag);
            }
            btn.setText(text.toString());

            if (isQueued) {
                int alpha = 42 + (int) Math.round(28 * (0.5 + 0.5 * Math.sin(pulseStep * Math.PI / 18.0)));
                btn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, alpha));
                btn.setForeground(ThemeSupport.ACCENT_AMBER);
                btn.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ThemeSupport.ACCENT_AMBER, 2, true),
                        BorderFactory.createEmptyBorder(3, 7, 3, 7)));
            } else if (isActive) {
                btn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 60));
                btn.setForeground(ThemeSupport.TEXT_PRIMARY);
                btn.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ThemeSupport.ACCENT_TEAL, 2, true),
                        BorderFactory.createEmptyBorder(3, 7, 3, 7)));
            } else {
                btn.setBackground(ThemeSupport.BG_ELEVATED);
                btn.setForeground(ThemeSupport.TEXT_MUTED);
                btn.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                        BorderFactory.createEmptyBorder(4, 8, 4, 8)));
            }
        }
    }

    private void stylePreSwellButton() {
        boolean on = preSwellToggle.isSelected();
        if (on) {
            preSwellToggle.setText("Pre-Swell: ON");
            preSwellToggle.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 48));
            preSwellToggle.setForeground(ThemeSupport.ACCENT_TEAL);
            preSwellToggle.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 175), 1, true),
                    BorderFactory.createEmptyBorder(3, 9, 3, 9)));
        } else {
            preSwellToggle.setText("Pre-Swell: OFF");
            preSwellToggle.setBackground(ThemeSupport.BG_ELEVATED);
            preSwellToggle.setForeground(ThemeSupport.TEXT_MUTED);
            preSwellToggle.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(3, 9, 3, 9)));
        }
    }

    private static String stripLeadingNumber(String label, int num) {
        if (label == null) {
            return "Section";
        }
        String trimmed = label.strip();
        String prefix = num + ":";
        if (trimmed.startsWith(prefix)) {
            return trimmed.substring(prefix.length()).strip();
        }
        return trimmed;
    }

    private static String buildTooltip(int idx, JamSectionSummary sec) {
        StringBuilder sb = new StringBuilder("<html><b>")
                .append(idx + 1).append(": ").append(sec.label()).append("</b>");
        if (!sec.keyLabel().isBlank()) {
            sb.append(" (").append(sec.keyLabel()).append(" ").append(sec.modeLabel()).append(")");
        }
        sb.append("<br/>Chords: ").append(sec.chordSummary())
                .append(" (").append(sec.bars()).append(" bars @ ").append(sec.bpm()).append(" BPM)");
        if (!sec.vibeNote().isBlank()) {
            sb.append("<br/>Vibe: ").append(sec.vibeNote());
        }
        if (!sec.recommendedRung().isBlank()) {
            sb.append("<br/>MRT3 Rung: ").append(sec.recommendedRung());
        }
        sb.append("<br/><i>Click: queue for Beat 1 · Shift+Click: cut immediately · Hotkey: ")
                .append(idx + 1).append(" / Alt+").append(idx + 1).append("</i></html>");
        return sb.toString();
    }
}
