package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.javabot.ai.LlmClientHandle;
import com.javabot.eventlog.ConversationMeta;
import com.javabot.eventlog.EventStore;
import com.javabot.workbench.settings.AppSettingsStore;
import com.javabot.workbench.settings.SettingsDialog;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.harmonic.JamSection;
import com.studio.harmonic.StudioHarmonicCoordinator;

/**
 * Two-mode Conversational Jam Architect drawer docked to the right side of
 * {@link PerformanceCockpitPanel}.
 *
 * <ul>
 *   <li><b>Chat ({@code Enter}):</b> Free-form musical brainstorming ({@code jsonOnly=false})
 *       with live MRT3 ladder + BPM + Ghost Anchor context and zero side effects.</li>
 *   <li><b>Build Sections ({@code Cmd+Enter}):</b> Structured compilation ({@code jsonOnly=true})
 *       replaying the full shared conversation history through {@code javabot-core}'s
 *       {@code RepairLoop} to emit 1..8 bar-quantized ChordPulse sections paired with MRT3 rungs.</li>
 *   <li><b>Persistence &amp; Live Provider Swaps:</b> Backed by {@code javabot-core}'s
 *       {@link EventStore} (replay + 1-click zero-LLM reload) and {@link LlmClientHandle} +
 *       {@link SettingsDialog}.</li>
 * </ul>
 */
public final class AiProgressionDrawer extends JPanel implements AutoCloseable {

    private record ThreadItem(String id, String title) {
        @Override
        public String toString() {
            return title;
        }
    }

    private final JamArchitectSession session;
    private final LlmClientHandle llmHandle;
    private final AppSettingsStore settingsStore;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-ai-architect");
        t.setDaemon(true);
        return t;
    });

    private final JLabel providerLabel = new JLabel();
    private final JComboBox<ThreadItem> threadCombo = new JComboBox<>();
    private final JButton newBtn = new JButton("New");
    private final JButton reloadBtn = new JButton("Load");
    private final JButton settingsBtn = new JButton("⚙");

    private final JTextArea transcript = new JTextArea();
    private final JTextField promptField = new JTextField();
    private final JCheckBox autoPlayCheck = new JCheckBox("Auto-play", true);
    private final JButton chatBtn = new JButton("Chat");
    private final JButton buildBtn = new JButton("Build Sections");

    private final Runnable handleListener;
    private boolean syncingThreads;
    private boolean busy;

    public AiProgressionDrawer(
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore eventStore,
            StudioHarmonicCoordinator coordinator,
            Supplier<String> studioContextSupplier
    ) {
        super(new BorderLayout(0, 8));
        this.llmHandle = llmHandle;
        this.settingsStore = settingsStore;
        this.session = new JamArchitectSession(llmHandle, coordinator, studioContextSupplier, eventStore);

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());
        setPreferredSize(new Dimension(345, 500));
        setMinimumSize(new Dimension(305, 400));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildTranscriptPane(), BorderLayout.CENTER);
        add(buildFooterControls(), BorderLayout.SOUTH);

        this.handleListener = () -> SwingUtilities.invokeLater(this::refreshProviderUi);
        this.llmHandle.addChangeListener(handleListener);

        refreshProviderUi();
        refreshThreadList(null);
        showWelcomeBanner();
    }

    public JamArchitectSession session() {
        return session;
    }

    /** Programmatic helper used by {@code --screenshot} to show a realistic demo transcript. */
    public void seedDemoTranscript(String userLine, String assistantLine, String buildSummary) {
        transcript.setText("");
        if (userLine != null && !userLine.isBlank()) {
            appendLine("You: " + userLine);
        }
        if (assistantLine != null && !assistantLine.isBlank()) {
            appendLine("\nArchitect:\n" + assistantLine);
        }
        if (buildSummary != null && !buildSummary.isBlank()) {
            appendLine("\n" + buildSummary);
        }
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);

        JPanel titleRow = new JPanel(new BorderLayout(6, 0));
        titleRow.setOpaque(false);
        JLabel title = new JLabel("AI JAM ARCHITECT");
        title.setForeground(ThemeSupport.TEXT_PRIMARY);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12.5f));

        providerLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        providerLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        JPanel titleStack = new JPanel(new BorderLayout(0, 1));
        titleStack.setOpaque(false);
        titleStack.add(title, BorderLayout.NORTH);
        titleStack.add(providerLabel, BorderLayout.SOUTH);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actions.setOpaque(false);
        newBtn.setFocusable(false);
        newBtn.setToolTipText("Start a fresh Jam Architect thread");
        newBtn.addActionListener(e -> startNewThread());

        reloadBtn.setFocusable(false);
        reloadBtn.setEnabled(false);
        reloadBtn.setToolTipText("Reload this thread's last compiled arrangement (zero LLM calls)");
        reloadBtn.addActionListener(e -> reloadSavedArrangement());

        settingsBtn.setFocusable(false);
        settingsBtn.setEnabled(settingsStore != null);
        settingsBtn.setToolTipText("Configure LLM provider, API key, and model (live swap, no restart)");
        settingsBtn.addActionListener(e -> openSettingsDialog());

        actions.add(newBtn);
        actions.add(reloadBtn);
        actions.add(settingsBtn);

        titleRow.add(titleStack, BorderLayout.WEST);
        titleRow.add(actions, BorderLayout.EAST);

        threadCombo.setPreferredSize(new Dimension(315, 24));
        threadCombo.addActionListener(e -> {
            if (syncingThreads || busy) {
                return;
            }
            ThreadItem item = (ThreadItem) threadCombo.getSelectedItem();
            if (item != null && item.id() != null && !item.id().equals(session.currentConversationId())) {
                openSavedThread(item.id());
            }
        });

        header.add(titleRow, BorderLayout.NORTH);
        header.add(threadCombo, BorderLayout.SOUTH);
        return header;
    }

    private JScrollPane buildTranscriptPane() {
        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setBackground(ThemeSupport.BG_APP);
        transcript.setForeground(ThemeSupport.TEXT_PRIMARY);
        transcript.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        transcript.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JScrollPane scroll = new JScrollPane(transcript);
        scroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE));
        return scroll;
    }

    private JPanel buildFooterControls() {
        JPanel controls = new JPanel(new BorderLayout(0, 6));
        controls.setOpaque(false);

        JPanel opts = new JPanel(new BorderLayout(6, 0));
        opts.setOpaque(false);
        autoPlayCheck.setOpaque(false);
        autoPlayCheck.setForeground(ThemeSupport.TEXT_MUTED);
        JLabel hint = new JLabel("Enter: Chat · ⌘Enter: Build");
        hint.setForeground(ThemeSupport.TEXT_MUTED);
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 10.5f));
        opts.add(autoPlayCheck, BorderLayout.WEST);
        opts.add(hint, BorderLayout.EAST);

        promptField.putClientProperty("JTextField.placeholderText",
                "Brainstorm a jam arc, key shift, or ladder pairing...");
        promptField.addActionListener(e -> submitChat());

        // Bind Cmd+Enter (macOS) / Ctrl+Enter (other OS) on promptField to Build Sections
        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        promptField.getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask), "build-sections");
        promptField.getActionMap().put("build-sections", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                submitBuildSections();
            }
        });

        styleActionButton(chatBtn, ThemeSupport.ACCENT_BLUE);
        chatBtn.setToolTipText("Free-form musical brainstorming (zero side effects on ChordPulse or MRT3)");
        chatBtn.addActionListener(e -> submitChat());

        styleActionButton(buildBtn, ThemeSupport.ACCENT_TEAL);
        buildBtn.setFont(buildBtn.getFont().deriveFont(Font.BOLD, 12f));
        buildBtn.setToolTipText("Compile conversation history into 1..8 Ghost-Anchor sections (Cmd+Enter)");
        buildBtn.addActionListener(e -> submitBuildSections());

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        btnRow.setOpaque(false);
        btnRow.add(chatBtn);
        btnRow.add(buildBtn);

        controls.add(opts, BorderLayout.NORTH);
        controls.add(promptField, BorderLayout.CENTER);
        controls.add(btnRow, BorderLayout.SOUTH);
        return controls;
    }

    private void startNewThread() {
        if (busy) {
            return;
        }
        session.startNewThread();
        reloadBtn.setEnabled(false);
        syncingThreads = true;
        try {
            if (threadCombo.getItemCount() > 0) {
                threadCombo.setSelectedIndex(0);
            }
        } finally {
            syncingThreads = false;
        }
        showWelcomeBanner();
    }

    private void openSavedThread(String conversationId) {
        setBusy(true);
        worker.execute(() -> {
            try {
                JamArchitectSession.LoadedThread loaded = session.openThread(conversationId);
                SwingUtilities.invokeLater(() -> {
                    transcript.setText("");
                    appendLine("— Thread: " + loaded.title() + " —");
                    for (String line : loaded.transcriptLines()) {
                        appendLine("\n" + line);
                    }
                    reloadBtn.setEnabled(loaded.latestSpec() != null);
                    setBusy(false);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    appendLine("\n[Failed to open thread] " + ex.getMessage());
                    setBusy(false);
                });
            }
        });
    }

    private void reloadSavedArrangement() {
        if (busy) {
            return;
        }
        boolean autoPlay = autoPlayCheck.isSelected();
        JamArchitectSession.BuildOutcome out = session.reloadLastArrangement(autoPlay);
        if (out.ok()) {
            appendLine("\n[Reloaded -> ChordPulse (0 LLM calls)] "
                    + formatArrangementSummary(out.arrangement().title(), out.arrangement().sections(), 0));
        } else {
            appendLine("\n[Reload failed] " + String.join("; ", out.problems()));
        }
    }

    private void submitChat() {
        if (busy || !llmHandle.available()) {
            return;
        }
        String text = promptField.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        promptField.setText("");
        setBusy(true);
        appendLine("\nYou: " + text);
        appendLine("Architect: ");

        worker.execute(() -> {
            JamArchitectSession.ChatOutcome out = session.sendChat(text, delta ->
                    SwingUtilities.invokeLater(() -> appendInline(delta)));
            SwingUtilities.invokeLater(() -> {
                if (!out.ok()) {
                    appendLine("\n[Chat error] " + out.error());
                }
                refreshThreadList(session.currentConversationId());
                setBusy(false);
            });
        });
    }

    private void submitBuildSections() {
        if (busy || !llmHandle.available()) {
            return;
        }
        String text = promptField.getText().trim();
        boolean autoPlay = autoPlayCheck.isSelected();
        if (text.isEmpty() && session.historySnapshot().isEmpty()) {
            appendLine("\n[Hint] Describe a jam arc or chat first, then click Build Sections.");
            return;
        }
        promptField.setText("");
        setBusy(true);
        if (!text.isEmpty()) {
            appendLine("\nYou (Build): " + text);
        }
        appendLine("\n[Compiling sections via RepairLoop...]");

        worker.execute(() -> {
            JamArchitectSession.BuildOutcome out = session.buildSections(text, autoPlay);
            SwingUtilities.invokeLater(() -> {
                if (out.ok()) {
                    String summary = formatArrangementSummary(
                            out.arrangement().title(), out.arrangement().sections(), out.repairs());
                    appendLine("[Loaded -> Section Strip & ChordPulse]\n" + summary);
                    reloadBtn.setEnabled(true);
                    refreshThreadList(session.currentConversationId());
                } else {
                    appendLine("[Build failed] " + String.join("; ", out.problems()));
                }
                setBusy(false);
            });
        });
    }

    private void openSettingsDialog() {
        if (settingsStore == null) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        SettingsDialog.open(owner, settingsStore, llmHandle);
        refreshProviderUi();
    }

    private void refreshProviderUi() {
        boolean ready = llmHandle.available();
        if (ready) {
            providerLabel.setText(llmHandle.provider() + " · " + llmHandle.defaultModel());
            providerLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        } else {
            providerLabel.setText("No LLM configured — click ⚙ to set provider");
            providerLabel.setForeground(ThemeSupport.ACCENT_AMBER);
        }
        chatBtn.setEnabled(ready && !busy);
        buildBtn.setEnabled(ready && !busy);
    }

    private void refreshThreadList(String selectId) {
        List<ConversationMeta> saved = session.listSavedThreads();
        syncingThreads = true;
        try {
            threadCombo.removeAllItems();
            threadCombo.addItem(new ThreadItem(null, "New Jam Thread..."));
            int selectIdx = 0;
            for (int i = 0; i < saved.size(); i++) {
                ConversationMeta m = saved.get(i);
                threadCombo.addItem(new ThreadItem(m.id, m.title));
                if (m.id.equals(selectId)) {
                    selectIdx = i + 1;
                }
            }
            threadCombo.setSelectedIndex(selectIdx);
        } finally {
            syncingThreads = false;
        }
    }

    private void showWelcomeBanner() {
        transcript.setText("");
        if (!llmHandle.available()) {
            appendLine("No LLM API key found in ~/.javabot settings.\n"
                    + "Click ⚙ above to configure Gemini, Claude, or LM Studio live.\n"
                    + "Jam Deck vamps and ChordPulse Ghost Anchor still work offline!");
        } else {
            appendLine("Two-Mode Jam Architect (" + llmHandle.provider() + " / " + llmHandle.defaultModel() + ")\n"
                    + "• Enter / Chat: brainstorm jam arcs, modulations & ladder rungs (zero side effects)\n"
                    + "• ⌘Enter / Build Sections: compile 1–8 Ghost-Anchor sections into the Section Strip\n\n"
                    + "Try: \"Design a 4-section E Dorian -> Bb Major Type-II jam paired with our active ladder\"");
        }
    }

    private void setBusy(boolean nextBusy) {
        this.busy = nextBusy;
        boolean ready = llmHandle.available();
        chatBtn.setEnabled(ready && !nextBusy);
        buildBtn.setEnabled(ready && !nextBusy);
        newBtn.setEnabled(!nextBusy);
        threadCombo.setEnabled(!nextBusy);
        reloadBtn.setEnabled(!nextBusy && session.lastCompiledSpec() != null);
    }

    private void appendLine(String line) {
        if (!transcript.getText().isEmpty()) {
            transcript.append("\n");
        }
        transcript.append(line);
        transcript.setCaretPosition(transcript.getDocument().getLength());
    }

    private void appendInline(String delta) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        transcript.append(delta);
        transcript.setCaretPosition(transcript.getDocument().getLength());
    }

    private static String formatArrangementSummary(String title, List<JamSection> sections, int repairs) {
        StringBuilder sb = new StringBuilder();
        sb.append(title).append(" (").append(sections.size()).append(" sections");
        if (repairs > 0) {
            sb.append(", repaired x").append(repairs);
        }
        sb.append("):");
        for (int i = 0; i < sections.size(); i++) {
            JamSection s = sections.get(i);
            sb.append(String.format("\n  %d. %s [%s %s, %db, %s]",
                    i + 1, s.label(), s.keyLabel(), s.modeLabel(), s.toSummary().bars(), s.chordSummary()));
            if (!s.recommendedRung().isBlank()) {
                sb.append(" -> rung:").append(s.recommendedRung());
            }
        }
        return sb.toString();
    }

    private static void styleActionButton(JButton btn, Color accent) {
        btn.setBackground(ThemeSupport.withAlpha(accent, 45));
        btn.setForeground(ThemeSupport.TEXT_PRIMARY);
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.withAlpha(accent, 165), 1, true),
                BorderFactory.createEmptyBorder(5, 11, 5, 11)));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    @Override
    public void close() {
        llmHandle.removeChangeListener(handleListener);
        worker.shutdownNow();
    }
}
