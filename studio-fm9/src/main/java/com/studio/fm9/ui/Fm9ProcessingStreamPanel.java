package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.util.Locale;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.Timer;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.ui.Fm9StreamViewState.Mode;

/**
 * Reusable live Processing &amp; Reasoning Card Pane embedded in both Tab 5
 * ({@link Fm9ToneChatPanel}) and Tab 1 ({@link com.studio.fm9.Fm9ToneDrawer}).
 *
 * <p>Operates in two modes driven by {@link Fm9StreamViewState}:
 * <ul>
 *   <li><b>Live processing ({@code state.active() == true}):</b> animated pulse indicator,
 *       live elapsed clock, pipeline milestones, live-streamed plain-English design rationale
 *       and drafted action checklist (or live Ask tokens), optional {@code Raw} JSON stream toggle,
 *       and {@code ✕ Cancel}.</li>
 *   <li><b>Completed Trace peek ({@code state.completed() && !state.active()}):</b> frozen
 *       reasoning/repair trace opened via the muted {@code Trace} button in the Review Card header,
 *       with {@code ← Review} returning immediately to the normal Review Card.</li>
 * </ul>
 */
public final class Fm9ProcessingStreamPanel extends JPanel implements AutoCloseable {

    private static final Color CARD_BG = new Color(22, 30, 44);
    private static final Color PULSE_DIM = ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 110);

    private final Fm9WorkbenchController controller;
    private final boolean compact;
    private final Runnable onBackToReview;

    private final JLabel pulseDot = new JLabel("●");
    private final JLabel titleLabel = new JLabel("PLANNING");
    private final JLabel modelBadge = new JLabel();
    private final JLabel elapsedLabel = new JLabel("00:00.0");
    private final JToggleButton rawToggleBtn = new JToggleButton("Raw");
    private final JButton cancelBtn = new JButton("✕");
    private final JButton backToReviewBtn = new JButton("← Review");
    private final JLabel stageLabel = new JLabel(" ");

    private final JTextArea bodyArea = new JTextArea();
    private final JScrollPane bodyScroll;
    private final Font proseFont;
    private final Font rawFont;

    private final Timer elapsedTimer;
    private int pulseTick = 0;
    private Fm9StreamViewState currentState = Fm9StreamViewState.idle();
    private boolean wasActive = false;
    private boolean wasCompletedPeek = false;

    public Fm9ProcessingStreamPanel(
            Fm9WorkbenchController controller,
            boolean compact,
            Runnable onBackToReview
    ) {
        super(new BorderLayout(0, 6));
        this.controller = Objects.requireNonNull(controller, "controller");
        this.compact = compact;
        this.onBackToReview = onBackToReview;
        this.proseFont = new Font(Font.SANS_SERIF, Font.PLAIN, compact ? 11 : 11);
        this.rawFont = new Font(Font.MONOSPACED, Font.PLAIN, compact ? 10 : 10);

        setBackground(CARD_BG);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.ACCENT_TEAL, 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

        add(buildHeader(), BorderLayout.NORTH);

        bodyArea.setEditable(false);
        bodyArea.setLineWrap(true);
        bodyArea.setWrapStyleWord(true);
        bodyArea.setBackground(ThemeSupport.BG_APP);
        bodyArea.setForeground(ThemeSupport.TEXT_PRIMARY);
        bodyArea.setFont(proseFont);
        bodyArea.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 8));

        bodyScroll = new JScrollPane(bodyArea);
        bodyScroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1));
        add(bodyScroll, BorderLayout.CENTER);

        elapsedTimer = new Timer(200, e -> tickElapsedAndPulse());
        elapsedTimer.setRepeats(true);

        updateState(Fm9StreamViewState.idle());
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 3));
        header.setOpaque(false);

        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        topRow.setOpaque(false);

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        left.setOpaque(false);
        pulseDot.setFont(pulseDot.getFont().deriveFont(Font.BOLD, compact ? 11f : 12f));
        pulseDot.setForeground(ThemeSupport.ACCENT_TEAL);

        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, compact ? 10.5f : 11f));
        titleLabel.setForeground(ThemeSupport.ACCENT_TEAL);

        modelBadge.setOpaque(true);
        modelBadge.setFont(new Font(Font.MONOSPACED, Font.PLAIN, compact ? 9 : 10));
        modelBadge.setBackground(ThemeSupport.BG_ELEVATED);
        modelBadge.setForeground(ThemeSupport.TEXT_MUTED);
        modelBadge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(1, 5, 1, 5)));
        modelBadge.setVisible(false);

        left.add(pulseDot);
        left.add(titleLabel);
        left.add(modelBadge);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);

        elapsedLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, compact ? 10 : 11));
        elapsedLabel.setForeground(ThemeSupport.TEXT_MUTED);

        rawToggleBtn.setFocusable(false);
        rawToggleBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        rawToggleBtn.setMargin(new Insets(1, 5, 1, 5));
        rawToggleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        rawToggleBtn.setToolTipText("Toggle between formatted reasoning/actions and the raw LLM token stream");
        rawToggleBtn.addActionListener(e -> renderBody(false));

        cancelBtn.setFocusable(false);
        cancelBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        cancelBtn.setMargin(new Insets(1, 6, 1, 6));
        cancelBtn.setForeground(ThemeSupport.ACCENT_AMBER);
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cancelBtn.setToolTipText("Cancel active LLM request");
        cancelBtn.addActionListener(e -> controller.cancelActiveLlm());

        backToReviewBtn.setFocusable(false);
        backToReviewBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        backToReviewBtn.setMargin(new Insets(1, 6, 1, 6));
        backToReviewBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        backToReviewBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backToReviewBtn.setToolTipText("Return to proposed FM9 changes review card");
        backToReviewBtn.addActionListener(e -> {
            if (onBackToReview != null) {
                onBackToReview.run();
            }
        });
        backToReviewBtn.setVisible(false);

        right.add(elapsedLabel);
        right.add(rawToggleBtn);
        right.add(cancelBtn);
        right.add(backToReviewBtn);

        stageLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, compact ? 10 : 11));
        stageLabel.setForeground(ThemeSupport.TEXT_MUTED);

        topRow.add(left, BorderLayout.WEST);
        topRow.add(right, BorderLayout.EAST);

        header.add(topRow, BorderLayout.NORTH);
        header.add(stageLabel, BorderLayout.SOUTH);
        return header;
    }

    /** Updates the panel with either a live streaming snapshot or a frozen completed trace snapshot. */
    public void updateState(Fm9StreamViewState state) {
        Fm9StreamViewState next = state == null ? Fm9StreamViewState.idle() : state;
        boolean enteringLive = next.active() && !wasActive;
        boolean enteringPeek = !next.active() && next.completed() && !wasCompletedPeek;
        this.currentState = next;
        this.wasActive = next.active();
        this.wasCompletedPeek = !next.active() && next.completed();

        if (enteringLive) {
            rawToggleBtn.setSelected(false);
            pulseTick = 0;
        }

        boolean isLive = next.active();
        boolean isPeek = !isLive && next.completed();

        // Border accent: teal while live, subtle amber while peeking at a completed trace
        Color borderColor = isLive ? ThemeSupport.ACCENT_TEAL : ThemeSupport.ACCENT_AMBER;
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

        // Header title
        if (isLive) {
            titleLabel.setForeground(ThemeSupport.ACCENT_TEAL);
            pulseDot.setForeground(ThemeSupport.ACCENT_TEAL);
            if (next.mode() == Mode.PLAN) {
                String passTag = next.pass() > 1 ? (" · Pass " + next.pass()) : "";
                String attTag = next.attempt() > 0
                        ? (" · Attempt " + next.attempt() + "/" + next.maxAttempts())
                        : "";
                titleLabel.setText("PLANNING" + passTag + attTag);
            } else {
                titleLabel.setText("THINKING");
            }
        } else if (isPeek) {
            titleLabel.setForeground(ThemeSupport.ACCENT_AMBER);
            pulseDot.setForeground(ThemeSupport.ACCENT_TEAL);
            int attempts = Math.max(1, next.attempt());
            String attWord = attempts == 1 ? "1 attempt" : (attempts + " attempts");
            titleLabel.setText("LAST PLAN TRACE · " + attWord);
        } else {
            titleLabel.setForeground(ThemeSupport.TEXT_MUTED);
            pulseDot.setForeground(ThemeSupport.TEXT_MUTED);
            titleLabel.setText("IDLE");
        }

        // Model pill
        if (!next.modelLabel().isBlank()) {
            modelBadge.setText(next.modelLabel());
            modelBadge.setVisible(true);
        } else {
            modelBadge.setVisible(false);
        }

        // Elapsed clock & timer lifecycle
        if (isLive) {
            long elapsed = next.startedEpochMs() > 0L
                    ? Math.max(0L, System.currentTimeMillis() - next.startedEpochMs())
                    : next.elapsedMillis();
            elapsedLabel.setText(formatElapsed(elapsed));
            if (!elapsedTimer.isRunning()) {
                elapsedTimer.start();
            }
        } else {
            if (elapsedTimer.isRunning()) {
                elapsedTimer.stop();
            }
            elapsedLabel.setText(isPeek ? formatElapsed(next.elapsedMillis()) : "00:00.0");
        }

        // Action buttons
        rawToggleBtn.setVisible(next.mode() == Mode.PLAN && (isLive || isPeek));
        cancelBtn.setVisible(isLive);
        backToReviewBtn.setVisible(isPeek && onBackToReview != null);

        // Stage sub-header
        if (isPeek) {
            String charsInfo = next.charsReceived() > 0
                    ? (" · " + next.charsReceived() + " chars")
                    : "";
            String actionsInfo = !next.draftedActions().isEmpty()
                    ? (" · " + next.draftedActions().size() + " actions")
                    : "";
            stageLabel.setText("✓ " + (next.stageLabel().isBlank() ? "Completed" : next.stageLabel())
                    + actionsInfo + charsInfo);
        } else if (!next.stageLabel().isBlank()) {
            stageLabel.setText("▸ " + next.stageLabel());
        } else {
            stageLabel.setText(" ");
        }

        renderBody(enteringLive || enteringPeek);
    }

    private void renderBody(boolean forceScrollReset) {
        boolean rawMode = rawToggleBtn.isVisible() && rawToggleBtn.isSelected();
        bodyArea.setFont(rawMode ? rawFont : proseFont);

        String formatted = formatBody(currentState, rawMode);
        if (formatted.equals(bodyArea.getText())) {
            return;
        }

        boolean stickToBottom = currentState.active() && (forceScrollReset || isNearBottom());
        bodyArea.setText(formatted);
        if (currentState.active()) {
            if (stickToBottom) {
                bodyArea.setCaretPosition(bodyArea.getDocument().getLength());
            }
        } else {
            // In read-only trace peek mode, start cleanly at the top of the reasoning
            bodyArea.setCaretPosition(0);
        }
    }

    private boolean isNearBottom() {
        JScrollBar bar = bodyScroll.getVerticalScrollBar();
        if (bar == null || !bar.isVisible()) {
            return true;
        }
        return (bar.getValue() + bar.getVisibleAmount()) >= (bar.getMaximum() - 28);
    }

    private void tickElapsedAndPulse() {
        if (!currentState.active()) {
            elapsedTimer.stop();
            return;
        }
        long elapsed = currentState.startedEpochMs() > 0L
                ? Math.max(0L, System.currentTimeMillis() - currentState.startedEpochMs())
                : currentState.elapsedMillis();
        elapsedLabel.setText(formatElapsed(elapsed));
        pulseTick++;
        pulseDot.setForeground((pulseTick % 4 < 2) ? ThemeSupport.ACCENT_TEAL : PULSE_DIM);
    }

    /** Formats the scrollable body for either live streaming or completed trace inspection. */
    public static String formatBody(Fm9StreamViewState state, boolean rawMode) {
        if (state == null || (!state.active() && !state.completed())) {
            return "";
        }
        if (rawMode && state.mode() == Mode.PLAN) {
            return state.rawStreamText().isEmpty() ? waitingPlaceholder(state) : state.rawStreamText();
        }
        if (state.mode() == Mode.ASK) {
            if (!state.firstTokenReceived() && state.thinkingText().isEmpty()) {
                return waitingPlaceholder(state);
            }
            return state.thinkingText();
        }

        StringBuilder sb = new StringBuilder();
        if (!state.thinkingText().isBlank()) {
            sb.append("MODEL REASONING\n")
                    .append(state.thinkingText().strip());
        }
        if (!state.summaryText().isBlank()) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append("SUMMARY\n")
                    .append(state.summaryText().strip());
        }
        if (!state.draftedActions().isEmpty()) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append("DRAFTED CHANGES (").append(state.draftedActions().size()).append(")\n");
            for (String line : state.draftedActions()) {
                sb.append("• ").append(line).append('\n');
            }
        }
        if (!state.repairLog().isEmpty()) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append("PIPELINE & REPAIR LOG\n");
            for (String line : state.repairLog()) {
                sb.append(line).append('\n');
            }
        }
        if (sb.length() == 0) {
            return waitingPlaceholder(state);
        }
        return sb.toString().stripTrailing();
    }

    private static String waitingPlaceholder(Fm9StreamViewState state) {
        StringBuilder sb = new StringBuilder();
        String target = state.modelLabel().isBlank() ? "model" : state.modelLabel();
        if (state.mode() == Mode.PLAN) {
            sb.append("Waiting for first streamed token from ").append(target).append("…");
        } else {
            sb.append("Waiting for reply from ").append(target).append("…");
        }
        if (!state.promptPreview().isBlank()) {
            sb.append("\n\nPrompt: \"").append(state.promptPreview()).append('"');
        }
        return sb.toString();
    }

    public static String formatElapsed(long elapsedMillis) {
        long clamped = Math.max(0L, elapsedMillis);
        long totalTenths = clamped / 100L;
        long tenths = totalTenths % 10L;
        long totalSeconds = totalTenths / 10L;
        long seconds = totalSeconds % 60L;
        long minutes = totalSeconds / 60L;
        return String.format(Locale.ROOT, "%02d:%02d.%d", minutes, seconds, tenths);
    }

    // Test & inspection helpers

    public String headerText() {
        return titleLabel.getText();
    }

    public String stageText() {
        return stageLabel.getText();
    }

    public String displayedText() {
        return bodyArea.getText();
    }

    public boolean isRawModeSelected() {
        return rawToggleBtn.isSelected();
    }

    public void setRawModeSelected(boolean raw) {
        rawToggleBtn.setSelected(raw);
        renderBody(false);
    }

    public boolean isBackToReviewVisible() {
        return backToReviewBtn.isVisible();
    }

    public boolean isCancelVisible() {
        return cancelBtn.isVisible();
    }

    public void triggerBackToReview() {
        if (onBackToReview != null) {
            onBackToReview.run();
        }
    }

    @Override
    public void close() {
        if (elapsedTimer.isRunning()) {
            elapsedTimer.stop();
        }
    }
}
