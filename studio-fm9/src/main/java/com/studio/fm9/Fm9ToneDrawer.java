package com.studio.fm9;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.ChatMessage;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9ChatReply;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;

/**
 * Right-docked FlatDarkLaf FM9 Tone Control &amp; Natural-Language Chat drawer
 * for {@code PerformanceCockpitPanel}.
 *
 * <ul>
 *   <li><b>Live Rig Header:</b> FM9 connection lamp, loaded preset title,
 *       1-click Scene {@code 1–8} bar (with hardware scene names in tooltips),
 *       automatic Track → FM9 {@code Sync BPM} toggle pill, {@code Undo}, and {@code A/B}.</li>
 *   <li><b>Chat &amp; Plan Review:</b> Talk tone ideas through ({@code Ask}) or generate
 *       a validated parameter plan ({@code Enter} / {@code Plan Tone}) automatically
 *       grounded in Practice Studio's active Track Key, Mode, and BPM.</li>
 *   <li><b>Human-in-Command Gate:</b> Proposed changes render in a dedicated review card
 *       and never touch the FM9 until {@code ✓ Confirm & Send} ({@code ⌘Enter}) is pressed.</li>
 * </ul>
 */
public final class Fm9ToneDrawer extends JPanel implements AutoCloseable {

    private final Fm9ToneService bridge;
    private final Fm9TempoSyncConductor tempoSync;
    private final Supplier<String> trackContextSupplier;
    private final Consumer<Boolean> onPersistSyncBpm;
    private final StudioEventBus bus;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-chat-worker");
        t.setDaemon(true);
        return t;
    });
    private final ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-state-poller");
        t.setDaemon(true);
        return t;
    });

    // Header widgets
    private final JLabel statusDot = new JLabel("●");
    private final JLabel presetLabel = new JLabel("FM9: checking...");
    private final JToggleButton syncBpmToggle = new JToggleButton("Sync BPM");
    private final JButton refreshBtn = new JButton("↺");
    private final JToggleButton[] sceneBtns = new JToggleButton[8];
    private final JButton undoBtn = new JButton("Undo");
    private final JButton abBtn = new JButton("A/B");
    private final JCheckBox wholeRigCheck = new JCheckBox("Whole Rig", false);

    // Center transcript + review card
    private final JTextArea transcript = new JTextArea();
    private final JPanel reviewCard = new JPanel(new BorderLayout(0, 6));
    private final JTextArea reviewText = new JTextArea();
    private final JButton confirmSendBtn = new JButton("✓ Confirm & Send");
    private final JButton discardPlanBtn = new JButton("✕ Discard");

    // Footer prompt controls
    private final JCheckBox includeTrackCtxCheck = new JCheckBox("+ Track Key & BPM", true);
    private final JTextArea promptInput = new JTextArea(2, 24);
    private final JButton askChatBtn = new JButton("Ask");
    private final JButton planToneBtn = new JButton("Plan Tone");

    private final List<ChatMessage> chatHistory = new ArrayList<>();
    private Fm9PlanProposal pendingProposal;
    private boolean lastConnected;
    private boolean busy;
    private volatile boolean closed;

    public Fm9ToneDrawer(
            Fm9ToneService bridge,
            Fm9TempoSyncConductor tempoSync,
            Supplier<String> trackContextSupplier,
            Consumer<Boolean> onPersistSyncBpm,
            StudioEventBus bus
    ) {
        super(new BorderLayout(0, 8));
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.tempoSync = Objects.requireNonNull(tempoSync, "tempoSync");
        this.trackContextSupplier = trackContextSupplier != null ? trackContextSupplier : () -> "";
        this.onPersistSyncBpm = onPersistSyncBpm;
        this.bus = bus;

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());
        setPreferredSize(new Dimension(368, 520));
        setMinimumSize(new Dimension(320, 400));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildCenterArea(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        syncBpmToggle.setSelected(tempoSync.isEnabled());
        updateSyncBpmPillText(tempoSync.lastSyncedBpm());
        tempoSync.addSyncListener(bpm -> SwingUtilities.invokeLater(() -> updateSyncBpmPillText(bpm)));

        showWelcomeBanner();
    }

    public void startPolling(long intervalMillis) {
        long period = Math.max(1000L, intervalMillis);
        poller.scheduleWithFixedDelay(this::pollStateInBackground, 200L, period, TimeUnit.MILLISECONDS);
    }

    public void refreshNowAsync() {
        worker.execute(this::pollStateInBackground);
    }

    public Fm9PlanProposal pendingProposal() {
        return pendingProposal;
    }

    public String transcriptText() {
        return transcript.getText();
    }

    public JTextArea promptInput() {
        return promptInput;
    }

    private JPanel buildHeader() {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setOpaque(false);

        // Row 1: LED + Preset title + Sync BPM toggle + Refresh
        JPanel row1 = new JPanel(new BorderLayout(6, 0));
        row1.setOpaque(false);

        JPanel titleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        titleLeft.setOpaque(false);
        statusDot.setFont(statusDot.getFont().deriveFont(Font.BOLD, 14f));
        statusDot.setForeground(ThemeSupport.TEXT_MUTED);
        presetLabel.setFont(presetLabel.getFont().deriveFont(Font.BOLD, 12.5f));
        presetLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        titleLeft.add(statusDot);
        titleLeft.add(presetLabel);

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightControls.setOpaque(false);
        syncBpmToggle.setFocusable(false);
        syncBpmToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        syncBpmToggle.setToolTipText(
                "Automatically sync FM9 hardware tempo (SysEx 0x14) to the active Real Loops or ChordPulse track BPM");
        syncBpmToggle.addActionListener(e -> {
            boolean on = syncBpmToggle.isSelected();
            tempoSync.setEnabled(on);
            updateSyncBpmPillText(tempoSync.lastSyncedBpm());
            if (onPersistSyncBpm != null) {
                onPersistSyncBpm.accept(on);
            }
        });

        refreshBtn.setFocusable(false);
        refreshBtn.setPreferredSize(new Dimension(28, 24));
        refreshBtn.setToolTipText("Refresh live FM9 preset, scenes, and Undo status");
        refreshBtn.addActionListener(e -> refreshNowAsync());

        rightControls.add(syncBpmToggle);
        rightControls.add(refreshBtn);

        row1.add(titleLeft, BorderLayout.WEST);
        row1.add(rightControls, BorderLayout.EAST);

        // Row 2: 8 Scene pills (1..8)
        JPanel sceneGrid = new JPanel(new GridLayout(1, 8, 3, 0));
        sceneGrid.setOpaque(false);
        sceneGrid.setBorder(BorderFactory.createEmptyBorder(5, 0, 4, 0));
        for (int i = 0; i < 8; i++) {
            final int sceneNum = i + 1;
            JToggleButton b = new JToggleButton(Integer.toString(sceneNum));
            b.setFocusable(false);
            b.setMargin(new java.awt.Insets(2, 2, 2, 2));
            b.setFont(b.getFont().deriveFont(Font.BOLD, 11f));
            b.setToolTipText("Switch FM9 to Scene " + sceneNum);
            b.addActionListener(e -> selectSceneAsync(sceneNum));
            sceneBtns[i] = b;
            sceneGrid.add(b);
        }

        // Row 3: Undo + A/B + Whole Rig mode toggle
        JPanel actionRow = new JPanel(new BorderLayout(4, 0));
        actionRow.setOpaque(false);
        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftActions.setOpaque(false);

        undoBtn.setFocusable(false);
        undoBtn.setEnabled(false);
        undoBtn.setToolTipText("Restore FM9 edit buffer to before the last applied tone plan");
        undoBtn.addActionListener(e -> runUndoAsync());

        abBtn.setFocusable(false);
        abBtn.setToolTipText("Compare current FM9 edit buffer against previous A/B snapshot");
        abBtn.addActionListener(e -> runAbToggleAsync());

        leftActions.add(undoBtn);
        leftActions.add(abBtn);

        wholeRigCheck.setOpaque(false);
        wholeRigCheck.setForeground(ThemeSupport.TEXT_MUTED);
        wholeRigCheck.setToolTipText(
                "Unchecked: tweak the currently loaded FM9 preset. Checked: wire a complete multi-scene rig.");

        actionRow.add(leftActions, BorderLayout.WEST);
        actionRow.add(wholeRigCheck, BorderLayout.EAST);

        box.add(row1);
        box.add(sceneGrid);
        box.add(actionRow);
        return box;
    }

    private JComponent buildCenterArea() {
        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.setOpaque(false);

        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setBackground(ThemeSupport.BG_APP);
        transcript.setForeground(ThemeSupport.TEXT_PRIMARY);
        transcript.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        transcript.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JScrollPane transcriptScroll = new JScrollPane(transcript);
        transcriptScroll.setBorder(BorderFactory.createLineBorder(new Color(55, 65, 81), 1));

        // Review Card (hidden until a plan is ready for human confirmation)
        reviewCard.setBackground(new Color(24, 34, 48));
        reviewCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.ACCENT_AMBER, 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));
        reviewText.setEditable(false);
        reviewText.setLineWrap(true);
        reviewText.setWrapStyleWord(true);
        reviewText.setOpaque(false);
        reviewText.setForeground(ThemeSupport.TEXT_PRIMARY);
        reviewText.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        JScrollPane reviewScroll = new JScrollPane(reviewText);
        reviewScroll.setOpaque(false);
        reviewScroll.getViewport().setOpaque(false);
        reviewScroll.setBorder(BorderFactory.createEmptyBorder());
        reviewScroll.setPreferredSize(new Dimension(330, 205));

        JPanel reviewBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        reviewBtns.setOpaque(false);
        confirmSendBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        confirmSendBtn.setFont(confirmSendBtn.getFont().deriveFont(Font.BOLD));
        confirmSendBtn.setToolTipText("Transmit reviewed changes to FM9 edit buffer & verify readback (⌘Enter)");
        confirmSendBtn.addActionListener(e -> confirmPendingPlanAsync());

        discardPlanBtn.setToolTipText("Discard this plan without sending anything to the FM9");
        discardPlanBtn.addActionListener(e -> clearPendingProposal("Plan discarded — nothing sent to FM9."));

        reviewBtns.add(discardPlanBtn);
        reviewBtns.add(confirmSendBtn);

        JLabel reviewHeader = new JLabel("REVIEW PROPOSED FM9 CHANGES");
        reviewHeader.setFont(reviewHeader.getFont().deriveFont(Font.BOLD, 11f));
        reviewHeader.setForeground(ThemeSupport.ACCENT_AMBER);

        reviewCard.add(reviewHeader, BorderLayout.NORTH);
        reviewCard.add(reviewScroll, BorderLayout.CENTER);
        reviewCard.add(reviewBtns, BorderLayout.SOUTH);
        reviewCard.setVisible(false);

        center.add(transcriptScroll, BorderLayout.CENTER);
        center.add(reviewCard, BorderLayout.SOUTH);
        return center;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(0, 5));
        footer.setOpaque(false);

        includeTrackCtxCheck.setOpaque(false);
        includeTrackCtxCheck.setForeground(ThemeSupport.TEXT_MUTED);
        includeTrackCtxCheck.setFont(includeTrackCtxCheck.getFont().deriveFont(11.5f));
        includeTrackCtxCheck.setToolTipText(
                "Include active Practice Studio track Key, Mode, and BPM so delays & gain fit the jam");

        promptInput.setLineWrap(true);
        promptInput.setWrapStyleWord(true);
        promptInput.setBackground(ThemeSupport.BG_APP);
        promptInput.setForeground(ThemeSupport.TEXT_PRIMARY);
        promptInput.setCaretColor(ThemeSupport.TEXT_PRIMARY);
        promptInput.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        promptInput.setToolTipText("Describe the tone tweak or rig (Enter = Plan Tone, ⌘Enter = Confirm pending plan)");

        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        promptInput.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "submit-plan");
        promptInput.getActionMap().put("submit-plan", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                submitPlanFromInput();
            }
        });
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask), "confirm-or-plan");
        getActionMap().put("confirm-or-plan", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (pendingProposal != null && pendingProposal.ok()) {
                    confirmPendingPlanAsync();
                } else {
                    submitPlanFromInput();
                }
            }
        });

        JScrollPane inputScroll = new JScrollPane(promptInput);
        inputScroll.setBorder(BorderFactory.createLineBorder(new Color(55, 65, 81), 1));

        JPanel btnRow = new JPanel(new BorderLayout(4, 0));
        btnRow.setOpaque(false);
        btnRow.add(includeTrackCtxCheck, BorderLayout.WEST);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightBtns.setOpaque(false);
        askChatBtn.setToolTipText("Discuss tone ideas grounded in your live FM9 rig with zero hardware actions");
        askChatBtn.addActionListener(e -> submitChatFromInput());
        planToneBtn.setFont(planToneBtn.getFont().deriveFont(Font.BOLD));
        planToneBtn.setToolTipText("Generate a concrete, validated FM9 parameter plan for review (Enter)");
        planToneBtn.addActionListener(e -> submitPlanFromInput());

        rightBtns.add(askChatBtn);
        rightBtns.add(planToneBtn);
        btnRow.add(rightBtns, BorderLayout.EAST);

        footer.add(inputScroll, BorderLayout.CENTER);
        footer.add(btnRow, BorderLayout.SOUTH);
        return footer;
    }

    public void submitPlanFromInput() {
        if (busy) {
            return;
        }
        String raw = NativeFm9ToneEngine.sanitizePrompt(promptInput.getText());
        if (raw.isEmpty()) {
            return;
        }
        promptInput.setText("");
        boolean wholeRig = wholeRigCheck.isSelected();
        String effectivePrompt = augmentWithTrackContext(raw);
        appendTranscript("You (Plan): " + raw);
        setBusy(true, "Planning FM9 changes...");
        worker.execute(() -> {
            Fm9PlanProposal prop = bridge.plan(effectivePrompt, wholeRig);
            SwingUtilities.invokeLater(() -> {
                setBusy(false, null);
                if (!prop.ok()) {
                    appendTranscript("⚠ Plan error: " + prop.error());
                    return;
                }
                showPendingProposal(prop);
            });
        });
    }

    public void submitChatFromInput() {
        if (busy) {
            return;
        }
        String raw = NativeFm9ToneEngine.sanitizePrompt(promptInput.getText());
        if (raw.isEmpty()) {
            return;
        }
        promptInput.setText("");
        String effective = augmentWithTrackContext(raw);
        chatHistory.add(new ChatMessage("user", effective));
        appendTranscript("You (Ask): " + raw);
        List<ChatMessage> snapshot = List.copyOf(chatHistory);
        setBusy(true, "Thinking...");
        worker.execute(() -> {
            Fm9ChatReply reply = bridge.chat(snapshot);
            SwingUtilities.invokeLater(() -> {
                setBusy(false, null);
                if (!reply.ok()) {
                    appendTranscript("⚠ Chat error: " + reply.error());
                    return;
                }
                chatHistory.add(new ChatMessage("assistant", reply.reply()));
                appendTranscript("Tone AI: " + reply.reply());
                if (!reply.suggestedBuildPrompt().isBlank()) {
                    promptInput.setText(reply.suggestedBuildPrompt());
                }
            });
        });
    }

    public void confirmPendingPlanAsync() {
        Fm9PlanProposal prop = this.pendingProposal;
        if (busy || prop == null || !prop.ok() || prop.hasBlockingErrors()) {
            return;
        }
        setBusy(true, "Sending to FM9 & verifying readback...");
        worker.execute(() -> {
            Fm9ApplyReport report = bridge.applyPlan(prop);
            Fm9RigState state = bridge.fetchState();
            Fm9SnapshotStatus snaps = bridge.fetchSnapshots();
            SwingUtilities.invokeLater(() -> {
                setBusy(false, null);
                this.pendingProposal = null;
                reviewCard.setVisible(false);
                applyStateToUi(state, snaps);
                StringBuilder sb = new StringBuilder();
                sb.append(report.ok() ? "✓ " : "⚠ ").append(report.summary());
                for (String line : report.details()) {
                    sb.append("\n  ").append(line);
                }
                appendTranscript(sb.toString());
                revalidate();
                repaint();
            });
        });
    }

    private void selectSceneAsync(int scene1Based) {
        updateSceneButtons(scene1Based, null);
        worker.execute(() -> {
            boolean ok = bridge.setScene(scene1Based);
            Fm9RigState state = bridge.fetchState();
            Fm9SnapshotStatus snaps = bridge.fetchSnapshots();
            SwingUtilities.invokeLater(() -> {
                applyStateToUi(state, snaps);
                if (ok) {
                    appendTranscript("→ Switched to Scene " + scene1Based
                            + (state.activeSceneName().isBlank() ? "" : " (" + state.activeSceneName() + ")"));
                }
            });
        });
    }

    private void runUndoAsync() {
        if (busy) {
            return;
        }
        setBusy(true, "Restoring Undo snapshot...");
        worker.execute(() -> {
            boolean ok = bridge.undo();
            Fm9RigState state = bridge.fetchState();
            Fm9SnapshotStatus snaps = bridge.fetchSnapshots();
            SwingUtilities.invokeLater(() -> {
                setBusy(false, null);
                applyStateToUi(state, snaps);
                appendTranscript(ok ? "↺ Restored previous FM9 edit-buffer snapshot." : "⚠ Undo refused or unavailable.");
            });
        });
    }

    private void runAbToggleAsync() {
        if (busy) {
            return;
        }
        setBusy(true, "Swapping A/B...");
        worker.execute(() -> {
            boolean ok = bridge.toggleAb();
            Fm9RigState state = bridge.fetchState();
            Fm9SnapshotStatus snaps = bridge.fetchSnapshots();
            SwingUtilities.invokeLater(() -> {
                setBusy(false, null);
                applyStateToUi(state, snaps);
                appendTranscript(ok ? "⇄ Swapped A/B edit-buffer state." : "⚠ A/B swap unavailable.");
            });
        });
    }

    private String augmentWithTrackContext(String userPrompt) {
        if (!includeTrackCtxCheck.isSelected()) {
            return userPrompt;
        }
        String ctx = NativeFm9ToneEngine.sanitizePrompt(trackContextSupplier.get());
        if (ctx.isBlank()) {
            return userPrompt;
        }
        return userPrompt + " (Active backing track context: " + ctx + ")";
    }

    private void showPendingProposal(Fm9PlanProposal prop) {
        this.pendingProposal = prop;
        StringBuilder sb = new StringBuilder();
        if (!prop.summary().isBlank()) {
            sb.append(prop.summary()).append("\n\n");
        }
        int idx = 1;
        for (Fm9Action a : prop.actions()) {
            sb.append(idx++).append(". ").append(a.humanLine()).append("\n");
            for (String err : a.validationErrors()) {
                sb.append("   ✗ BLOCKED: ").append(err).append("\n");
            }
            for (String warn : a.validationWarnings()) {
                sb.append("   ⚠ ").append(warn).append("\n");
            }
        }
        if (!prop.inherits().isEmpty()) {
            sb.append("\nUnchanged on grid: ").append(String.join(", ", prop.inherits()));
        }
        reviewText.setText(sb.toString().stripTrailing());
        reviewText.setCaretPosition(0);
        confirmSendBtn.setEnabled(!prop.hasBlockingErrors());
        reviewCard.setVisible(true);
        appendTranscript("Proposed " + prop.actions().size()
                + " FM9 change(s) — review below and click Confirm & Send (⌘Enter).");
        revalidate();
        repaint();
    }

    private void clearPendingProposal(String message) {
        this.pendingProposal = null;
        reviewCard.setVisible(false);
        if (message != null && !message.isBlank()) {
            appendTranscript(message);
        }
        revalidate();
        repaint();
    }

    private void pollStateInBackground() {
        if (closed) {
            return;
        }
        Fm9RigState state = bridge.fetchState();
        Fm9SnapshotStatus snaps = state.connected()
                ? bridge.fetchSnapshots()
                : new Fm9SnapshotStatus(false, "", false, false);
        SwingUtilities.invokeLater(() -> {
            if (!closed) {
                applyStateToUi(state, snaps);
            }
        });
    }

    private void applyStateToUi(Fm9RigState state, Fm9SnapshotStatus snaps) {
        boolean wasConnected = this.lastConnected;
        this.lastConnected = state.connected();
        if (!wasConnected && state.connected()) {
            tempoSync.onFm9Reconnected();
        }

        if (state.connected()) {
            statusDot.setForeground(ThemeSupport.ACCENT_TEAL);
            presetLabel.setText(state.displayPresetTitle());
            String ampSubtype = state.values().getOrDefault("AMP_MODEL", "");
            String tip = "Active Scene: " + state.activeScene() + " " + state.activeSceneName()
                    + (ampSubtype.isBlank() ? "" : " · Amp: " + ampSubtype);
            presetLabel.setToolTipText(tip);
        } else {
            statusDot.setForeground(ThemeSupport.ACCENT_AMBER);
            presetLabel.setText("FM9 Unplugged");
            presetLabel.setToolTipText(state.errorMessage().isBlank()
                    ? "Connect Fractal FM9 via USB for live CoreMIDI SysEx control"
                    : state.errorMessage());
        }

        updateSceneButtons(state.activeScene(), state.scenes());
        undoBtn.setEnabled(state.connected() && snaps.undoAvailable() && !busy);
        undoBtn.setToolTipText(snaps.undoAvailable() && !snaps.undoSummary().isBlank()
                ? "Undo: " + snaps.undoSummary()
                : "Restore FM9 edit buffer to before the last applied tone plan");
        abBtn.setEnabled(state.connected() && !busy);

        if (bus != null) {
            Map<String, Map<String, String>> grouped = new LinkedHashMap<>();
            grouped.put("summary", state.values());
            bus.publish(new StudioEvent.RigStateUpdatedEvent(
                    state.connected(),
                    state.displayPresetTitle(),
                    state.activeScene(),
                    grouped,
                    "",
                    System.nanoTime()
            ));
        }
    }

    private void updateSceneButtons(int activeScene, List<Fm9SceneInfo> scenes) {
        for (int i = 0; i < 8; i++) {
            JToggleButton b = sceneBtns[i];
            b.setSelected((i + 1) == activeScene);
            if (scenes != null) {
                for (Fm9SceneInfo s : scenes) {
                    if (s.number() == (i + 1) && !s.name().isBlank()) {
                        b.setToolTipText("S" + (i + 1) + ": " + s.name());
                        break;
                    }
                }
            }
        }
    }

    private void updateSyncBpmPillText(int syncedBpm) {
        if (!syncBpmToggle.isSelected()) {
            syncBpmToggle.setText("BPM Off");
            syncBpmToggle.setForeground(ThemeSupport.TEXT_MUTED);
        } else if (syncedBpm > 0) {
            syncBpmToggle.setText("♫ " + syncedBpm);
            syncBpmToggle.setForeground(ThemeSupport.ACCENT_TEAL);
        } else {
            syncBpmToggle.setText("Sync BPM");
            syncBpmToggle.setForeground(ThemeSupport.TEXT_PRIMARY);
        }
    }

    private void setBusy(boolean b, String statusNote) {
        this.busy = b;
        askChatBtn.setEnabled(!b);
        planToneBtn.setEnabled(!b);
        confirmSendBtn.setEnabled(!b && pendingProposal != null && !pendingProposal.hasBlockingErrors());
        if (statusNote != null && !statusNote.isBlank()) {
            appendTranscript("… " + statusNote);
        }
    }

    private void showWelcomeBanner() {
        StringBuilder sb = new StringBuilder(
                "FM9 Tone Control (Pure-Java FW 13.00 USB-MIDI)\n"
                        + "• Subtype-aware continuous + enum + type planning across all 38 blocks.\n"
                        + "• Sync BPM keeps FM9 delays/tremolos locked to your active track.\n"
                        + "• Nothing touches the FM9 until you click Confirm & Send (⌘Enter)."
        );
        if (!bridge.isLlmAvailable()) {
            sb.append("\n\n⚙ AI Planner not configured: open Studio -> AI Provider, API Key & Model... (⌘,) "
                    + "to enable Ask & Plan Tone. Live rig reads, Scene 1–8, Undo/A/B, and Sync BPM work immediately.");
        }
        transcript.setText(sb.toString());
    }

    private void appendTranscript(String block) {
        if (transcript.getText().isBlank()) {
            transcript.setText(block);
        } else {
            transcript.append("\n\n" + block);
        }
        transcript.setCaretPosition(transcript.getDocument().getLength());
    }

    /** Test helper waiting for pending background requests. */
    public void awaitWorkerIdleForTest() throws Exception {
        worker.submit(() -> { }).get(3, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        closed = true;
        poller.shutdownNow();
        worker.shutdownNow();
    }
}
