package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;

/**
 * Synced FM9 Tone &amp; Layout Architect chat + Human-in-Command Review Card panel
 * embedded in {@link Fm9RigTabPanel} (sharing state 100% with {@link com.studio.fm9.Fm9ToneDrawer}).
 */
public final class Fm9ToneChatPanel extends JPanel {

    private final Fm9WorkbenchController controller;

    private final JTextArea transcript = new JTextArea();
    private final CardLayout centerCards = new CardLayout();
    private final JPanel centerCardPanel = new JPanel(centerCards);
    private final JPanel reviewCard = new JPanel(new BorderLayout(0, 6));
    private final JTextArea reviewText = new JTextArea();
    private final JButton confirmSendBtn = new JButton("✓ Confirm & Send");
    private final JButton discardPlanBtn = new JButton("✕ Discard");

    private final JCheckBox wholeRigCheck = new JCheckBox("Whole Rig / Layout", false);
    private final JCheckBox includeTrackCtxCheck = new JCheckBox("+ Track Key & BPM", true);
    private final JTextArea promptInput = new JTextArea(2, 26);
    private final JButton askChatBtn = new JButton("Ask");
    private final JButton planToneBtn = new JButton("Plan Layout / Tone");

    private boolean syncingUi = false;

    public Fm9ToneChatPanel(Fm9WorkbenchController controller) {
        super(new BorderLayout(0, 6));
        this.controller = controller;

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());

        add(buildQuickChipsBar(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        refresh();
    }

    public JTextArea promptInput() {
        return promptInput;
    }

    public void prefillPrompt(String text) {
        promptInput.setText(text == null ? "" : text);
        promptInput.requestFocusInWindow();
        promptInput.setCaretPosition(promptInput.getText().length());
    }

    private JPanel buildQuickChipsBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        bar.setOpaque(false);

        List<String[]> chips = List.of(
                new String[] {"Parallel Shimmer", "Add a parallel wet-only Plex Shimmer row splitting after Cab 1 into Output 1"},
                new String[] {"Dual-Delay Ambient", "Build a dual-delay + parallel quad-diffusor ambient rig around AC-20 12AX7 Treble"},
                new String[] {"Clean Funk Rig", "Build a snappy clean funk rig with Studio FF Comp, Auto-Wah Filter, and Deluxe Verb"},
                new String[] {"Insert Pre-Drive", "Insert a Tube Drive 3-Knob boost pre-amp before Amp 1"}
        );
        for (String[] chip : chips) {
            JButton btn = new JButton(chip[0]);
            btn.setFocusable(false);
            btn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setMargin(new java.awt.Insets(2, 6, 2, 6));
            btn.setToolTipText(chip[1]);
            btn.addActionListener(e -> {
                if (chip[0].contains("Rig") || chip[0].contains("Ambient")) {
                    controller.setWholeRigMode(true);
                }
                prefillPrompt(chip[1]);
            });
            bar.add(btn);
        }
        return bar;
    }

    private JPanel buildCenter() {
        centerCardPanel.setOpaque(false);

        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setBackground(ThemeSupport.BG_APP);
        transcript.setForeground(ThemeSupport.TEXT_PRIMARY);
        transcript.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        transcript.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 8));

        JScrollPane transcriptScroll = new JScrollPane(transcript);
        transcriptScroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1));

        reviewCard.setBackground(new Color(24, 34, 48));
        reviewCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.ACCENT_AMBER, 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

        reviewText.setEditable(false);
        reviewText.setLineWrap(true);
        reviewText.setWrapStyleWord(true);
        reviewText.setOpaque(false);
        reviewText.setForeground(ThemeSupport.TEXT_PRIMARY);
        reviewText.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));

        JScrollPane reviewScroll = new JScrollPane(reviewText);
        reviewScroll.setOpaque(false);
        reviewScroll.getViewport().setOpaque(false);
        reviewScroll.setBorder(BorderFactory.createEmptyBorder());

        JPanel reviewBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        reviewBtns.setOpaque(false);
        confirmSendBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        confirmSendBtn.setFont(confirmSendBtn.getFont().deriveFont(Font.BOLD));
        confirmSendBtn.addActionListener(e -> controller.confirmPendingPlanAsync());
        discardPlanBtn.addActionListener(e -> controller.discardPendingPlan("Plan discarded — nothing sent to FM9."));
        reviewBtns.add(discardPlanBtn);
        reviewBtns.add(confirmSendBtn);

        JLabel reviewHeader = new JLabel("REVIEW PROPOSED FM9 LAYOUT & PARAMETER CHANGES");
        reviewHeader.setFont(reviewHeader.getFont().deriveFont(Font.BOLD, 10.5f));
        reviewHeader.setForeground(ThemeSupport.ACCENT_AMBER);

        reviewCard.add(reviewHeader, BorderLayout.NORTH);
        reviewCard.add(reviewScroll, BorderLayout.CENTER);
        reviewCard.add(reviewBtns, BorderLayout.SOUTH);

        centerCardPanel.add(transcriptScroll, "TRANSCRIPT");
        centerCardPanel.add(reviewCard, "REVIEW");
        centerCards.show(centerCardPanel, "TRANSCRIPT");
        return centerCardPanel;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(0, 5));
        footer.setOpaque(false);

        promptInput.setLineWrap(true);
        promptInput.setWrapStyleWord(true);
        promptInput.setBackground(ThemeSupport.BG_APP);
        promptInput.setForeground(ThemeSupport.TEXT_PRIMARY);
        promptInput.setCaretColor(ThemeSupport.TEXT_PRIMARY);
        promptInput.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));

        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        promptInput.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "submit-plan");
        promptInput.getActionMap().put("submit-plan", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                submitPlan();
            }
        });
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask), "confirm-or-plan");
        getActionMap().put("confirm-or-plan", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (controller.pendingProposal() != null && controller.pendingProposal().ok()) {
                    controller.confirmPendingPlanAsync();
                } else {
                    submitPlan();
                }
            }
        });

        JScrollPane inputScroll = new JScrollPane(promptInput);
        inputScroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1));

        wholeRigCheck.setOpaque(false);
        wholeRigCheck.setForeground(ThemeSupport.TEXT_MUTED);
        wholeRigCheck.setFont(wholeRigCheck.getFont().deriveFont(11f));
        wholeRigCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setWholeRigMode(wholeRigCheck.isSelected());
            }
        });

        includeTrackCtxCheck.setOpaque(false);
        includeTrackCtxCheck.setForeground(ThemeSupport.TEXT_MUTED);
        includeTrackCtxCheck.setFont(includeTrackCtxCheck.getFont().deriveFont(11f));
        includeTrackCtxCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setIncludeTrackContext(includeTrackCtxCheck.isSelected());
            }
        });

        JPanel checks = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        checks.setOpaque(false);
        checks.add(wholeRigCheck);
        checks.add(includeTrackCtxCheck);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        btns.setOpaque(false);
        askChatBtn.addActionListener(e -> submitChat());
        planToneBtn.setFont(planToneBtn.getFont().deriveFont(Font.BOLD));
        planToneBtn.addActionListener(e -> submitPlan());
        btns.add(askChatBtn);
        btns.add(planToneBtn);

        JPanel bottomRow = new JPanel(new BorderLayout(4, 0));
        bottomRow.setOpaque(false);
        bottomRow.add(checks, BorderLayout.WEST);
        bottomRow.add(btns, BorderLayout.EAST);

        footer.add(inputScroll, BorderLayout.CENTER);
        footer.add(bottomRow, BorderLayout.SOUTH);
        return footer;
    }

    private void submitPlan() {
        String txt = promptInput.getText();
        if (txt != null && !txt.isBlank()) {
            promptInput.setText("");
            controller.submitPlanAsync(txt);
        }
    }

    private void submitChat() {
        String txt = promptInput.getText();
        if (txt != null && !txt.isBlank()) {
            promptInput.setText("");
            controller.submitChatAsync(txt);
        }
    }

    public void refresh() {
        syncingUi = true;
        try {
            wholeRigCheck.setSelected(controller.isWholeRigMode());
            includeTrackCtxCheck.setSelected(controller.isIncludeTrackContext());

            String txt = controller.transcriptText();
            if (!txt.equals(transcript.getText())) {
                transcript.setText(txt);
                transcript.setCaretPosition(transcript.getDocument().getLength());
            }

            Fm9PlanProposal prop = controller.pendingProposal();
            if (prop != null && prop.ok()) {
                reviewText.setText(formatProposalReview(prop));
                reviewText.setCaretPosition(0);
                centerCards.show(centerCardPanel, "REVIEW");
            } else {
                centerCards.show(centerCardPanel, "TRANSCRIPT");
            }

            boolean busy = controller.isBusy();
            askChatBtn.setEnabled(!busy);
            planToneBtn.setEnabled(!busy);
            confirmSendBtn.setEnabled(!busy && prop != null && prop.ok() && !prop.hasBlockingErrors());
            revalidate();
            repaint();
        } finally {
            syncingUi = false;
        }
    }

    public static String formatProposalReview(Fm9PlanProposal prop) {
        StringBuilder sb = new StringBuilder();
        if (!prop.summary().isBlank()) {
            sb.append(prop.summary()).append("\n");
        }
        if (prop.hasTopologyChanges() && prop.gridDiff() != null) {
            sb.append("Grid Diff: ").append(prop.gridDiff().humanSummary());
            if (prop.estimatedCpuPct() > 0.0) {
                sb.append(String.format(java.util.Locale.ROOT, " | Est. CPU: ~%.0f%%", prop.estimatedCpuPct()));
            }
            sb.append("\n");
        }
        sb.append('\n');
        int idx = 1;
        for (Fm9Action a : prop.actions()) {
            sb.append(idx++).append(". ").append(a.humanLine()).append('\n');
            for (String err : a.validationErrors()) {
                sb.append("   ✗ BLOCKED: ").append(err).append('\n');
            }
            for (String warn : a.validationWarnings()) {
                sb.append("   ⚠ ").append(warn).append('\n');
            }
        }
        if (!prop.inherits().isEmpty()) {
            sb.append("\nUnchanged on grid: ").append(String.join(", ", prop.inherits()));
        }
        return sb.toString().stripTrailing();
    }
}
