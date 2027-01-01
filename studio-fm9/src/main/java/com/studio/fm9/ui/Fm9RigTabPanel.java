package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.automation.Fm9PerformanceAutomationCoordinator.AutomationStatusSnapshot;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainAuditReport;
import com.studio.fm9.sync.Fm9MusicalSyncConductor.SyncStatusSnapshot;
import com.studio.fm9.ui.Fm9GridCanvas.ViewMode;

/**
 * Top-level 5th workbench tab ({@code FM9 Rig}, {@code ⌘5}) for Practice Studio v2.
 *
 * <ul>
 *   <li><b>Header bar:</b> Live FM9 status, loaded preset, firmware &amp; DSP CPU % gauge pill,
 *       Scene {@code 1–8} bar, {@code Live | Proposed | Diff} canvas mode toggle,
 *       {@code Sync BPM}, {@code Undo}, {@code A/B}, and {@code ↺ Refresh}.</li>
 *   <li><b>Upper band:</b> Full-width 2× HiDPI {@code 6 × 14} {@link Fm9GridCanvas}.</li>
 *   <li><b>Lower split:</b> {@link Fm9BlockInspectorPanel} (left) | synced {@link Fm9ToneChatPanel} (right).</li>
 * </ul>
 */
public final class Fm9RigTabPanel extends JPanel implements AutoCloseable {

    private final Fm9WorkbenchController controller;
    private final Fm9WorkbenchController.Listener controllerListener;
    private final java.util.function.Consumer<Integer> syncListener =
            bpm -> SwingUtilities.invokeLater(() -> updateSyncBpmText(bpm));
    private final java.util.function.Consumer<SyncStatusSnapshot> musicalSyncListener =
            snap -> SwingUtilities.invokeLater(() -> updateSyncKeyText(snap));
    private final java.util.function.Consumer<AutomationStatusSnapshot> automationListener =
            snap -> SwingUtilities.invokeLater(() -> updateAutoPill(snap));

    // Header widgets
    private final JLabel statusDot = new JLabel("●");
    private final JLabel presetTitleLabel = new JLabel("FM9: checking...");
    private final JLabel fwPill = new JLabel("FW 13.00");
    private final JLabel cpuPill = new JLabel("CPU --%");
    private final JToggleButton[] sceneBtns = new JToggleButton[8];
    private final JToggleButton liveModeBtn = new JToggleButton("Live Grid");
    private final JToggleButton proposedModeBtn = new JToggleButton("Proposed");
    private final JToggleButton diffModeBtn = new JToggleButton("Diff Overlay");
    private final JToggleButton gainBadgesBtn = new JToggleButton("Gain");
    private final JToggleButton syncBpmBtn = new JToggleButton("Sync BPM");
    private final JToggleButton syncKeyBtn = new JToggleButton("Sync Key");
    private final JButton autoPillBtn = new JButton("Auto Off");
    private final JButton undoBtn = new JButton("Undo");
    private final JButton abBtn = new JButton("A/B");
    private final JButton refreshBtn = new JButton("↺");

    private final Fm9GridCanvas gridCanvas;
    private final Fm9BlockInspectorPanel inspectorPanel;
    private final Fm9GainLevelingPanel gainLevelingPanel;
    private final Fm9FxProfilePanel fxProfilePanel;
    private final Fm9PerformanceAutomationPanel automationPanel;
    private final JTabbedPane lowerLeftTabs = new JTabbedPane();
    private final Fm9ToneChatPanel chatPanel;

    private Fm9PlanProposal lastSeenProposal;
    private boolean syncingUi = false;

    public Fm9RigTabPanel(Fm9WorkbenchController controller) {
        super(new BorderLayout(8, 8));
        this.controller = Objects.requireNonNull(controller, "controller");

        setBackground(ThemeSupport.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        this.chatPanel = new Fm9ToneChatPanel(controller);
        this.gridCanvas = new Fm9GridCanvas(controller, chatPanel::prefillPrompt);
        this.inspectorPanel = new Fm9BlockInspectorPanel(controller);
        this.gainLevelingPanel = new Fm9GainLevelingPanel(controller);
        this.fxProfilePanel = new Fm9FxProfilePanel(controller);
        this.automationPanel = new Fm9PerformanceAutomationPanel(controller);

        lowerLeftTabs.setFocusable(false);
        lowerLeftTabs.setFont(lowerLeftTabs.getFont().deriveFont(Font.BOLD, 11f));
        lowerLeftTabs.addTab("Block Inspector", inspectorPanel);
        lowerLeftTabs.addTab("Gain & Leveling", gainLevelingPanel);
        lowerLeftTabs.addTab("Sync FX Profiles", fxProfilePanel);
        lowerLeftTabs.addTab("Automation", automationPanel);
        lowerLeftTabs.addChangeListener(e ->
                gainLevelingPanel.setTabActive(lowerLeftTabs.getSelectedComponent() == gainLevelingPanel));

        JSplitPane lowerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, lowerLeftTabs, chatPanel);
        lowerSplit.setResizeWeight(0.56);
        lowerSplit.setContinuousLayout(true);
        lowerSplit.setBorder(BorderFactory.createEmptyBorder());
        lowerSplit.setDividerSize(6);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, gridCanvas, lowerSplit);
        mainSplit.setResizeWeight(0.44);
        mainSplit.setContinuousLayout(true);
        mainSplit.setBorder(BorderFactory.createEmptyBorder());
        mainSplit.setDividerSize(6);

        add(buildHeaderBar(), BorderLayout.NORTH);
        add(mainSplit, BorderLayout.CENTER);

        this.controllerListener = c -> {
            if (SwingUtilities.isEventDispatchThread()) {
                syncFromController();
            } else {
                SwingUtilities.invokeLater(this::syncFromController);
            }
        };
        controller.addListener(controllerListener);
        controller.tempoSync().addSyncListener(syncListener);
        controller.musicalSync().addSyncListener(musicalSyncListener);
        controller.performanceAutomation().addStatusListener(automationListener);

        syncFromController();
    }

    public Fm9GridCanvas gridCanvas() {
        return gridCanvas;
    }

    public Fm9BlockInspectorPanel inspectorPanel() {
        return inspectorPanel;
    }

    public Fm9GainLevelingPanel gainLevelingPanel() {
        return gainLevelingPanel;
    }

    public Fm9FxProfilePanel fxProfilePanel() {
        return fxProfilePanel;
    }

    public Fm9PerformanceAutomationPanel automationPanel() {
        return automationPanel;
    }

    public void selectGainLevelingTab(boolean selected) {
        lowerLeftTabs.setSelectedComponent(selected ? gainLevelingPanel : inspectorPanel);
    }

    public void selectSyncFxProfilesTab() {
        lowerLeftTabs.setSelectedComponent(fxProfilePanel);
    }

    public void selectAutomationTab() {
        lowerLeftTabs.setSelectedComponent(automationPanel);
    }

    public String autoPillText() {
        return autoPillBtn.getText();
    }

    public String syncKeyPillText() {
        return syncKeyBtn.getText();
    }

    public Fm9ToneChatPanel chatPanel() {
        return chatPanel;
    }

    public String cpuPillText() {
        return cpuPill.getText();
    }

    private JPanel buildHeaderBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setBackground(ThemeSupport.BG_CARD);
        bar.setBorder(ThemeSupport.cardBorder());

        // Left: LED + Preset + FW + CPU gauge
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        statusDot.setFont(statusDot.getFont().deriveFont(Font.BOLD, 15f));
        statusDot.setForeground(ThemeSupport.TEXT_MUTED);
        presetTitleLabel.setFont(presetTitleLabel.getFont().deriveFont(Font.BOLD, 13f));
        presetTitleLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        stylePill(fwPill, ThemeSupport.BG_ELEVATED, ThemeSupport.TEXT_MUTED, ThemeSupport.BORDER_SUBTLE);
        stylePill(cpuPill, ThemeSupport.BG_ELEVATED, ThemeSupport.ACCENT_TEAL, ThemeSupport.BORDER_SUBTLE);

        left.add(statusDot);
        left.add(presetTitleLabel);
        left.add(fwPill);
        left.add(cpuPill);

        // Center: 8 Scene pills
        JPanel scenes = new JPanel(new GridLayout(1, 8, 3, 0));
        scenes.setOpaque(false);
        scenes.setPreferredSize(new Dimension(250, 26));
        for (int i = 0; i < 8; i++) {
            final int sc = i + 1;
            JToggleButton b = new JToggleButton("S" + sc);
            b.setFocusable(false);
            b.setMargin(new java.awt.Insets(2, 3, 2, 3));
            b.setFont(b.getFont().deriveFont(Font.BOLD, 10.5f));
            b.addActionListener(e -> {
                if (!syncingUi) {
                    controller.selectSceneAsync(sc);
                }
            });
            sceneBtns[i] = b;
            scenes.add(b);
        }

        // Right: Canvas mode segmented toggle + Sync BPM + Undo + A/B + Refresh
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);

        ButtonGroup modeGroup = new ButtonGroup();
        for (JToggleButton mb : List.of(liveModeBtn, proposedModeBtn, diffModeBtn)) {
            mb.setFocusable(false);
            mb.setFont(mb.getFont().deriveFont(Font.BOLD, 10.5f));
            mb.setMargin(new java.awt.Insets(2, 7, 2, 7));
            mb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            modeGroup.add(mb);
            right.add(mb);
        }
        liveModeBtn.setSelected(true);
        liveModeBtn.addActionListener(e -> gridCanvas.setViewMode(ViewMode.LIVE));
        proposedModeBtn.addActionListener(e -> gridCanvas.setViewMode(ViewMode.PROPOSED));
        diffModeBtn.addActionListener(e -> gridCanvas.setViewMode(ViewMode.DIFF_OVERLAY));

        gainBadgesBtn.setFocusable(false);
        gainBadgesBtn.setFont(gainBadgesBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        gainBadgesBtn.setMargin(new java.awt.Insets(2, 6, 2, 6));
        gainBadgesBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        gainBadgesBtn.setToolTipText("Overlay per-block Level (dB) and gain-staging warning badges on the Live Grid");
        gainBadgesBtn.addActionListener(e -> gridCanvas.setShowGainBadges(gainBadgesBtn.isSelected()));

        syncBpmBtn.setFocusable(false);
        syncBpmBtn.setFont(syncBpmBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        syncBpmBtn.setMargin(new java.awt.Insets(2, 6, 2, 6));
        syncBpmBtn.setSelected(controller.tempoSync().isEnabled());
        syncBpmBtn.addActionListener(e -> {
            if (!syncingUi) {
                controller.setSyncBpmEnabled(syncBpmBtn.isSelected());
                updateSyncBpmText(controller.tempoSync().lastSyncedBpm());
            }
        });

        syncKeyBtn.setFocusable(false);
        syncKeyBtn.setFont(syncKeyBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        syncKeyBtn.setMargin(new java.awt.Insets(2, 6, 2, 6));
        syncKeyBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        syncKeyBtn.setToolTipText(
                "Auto-sync FM9 PITCH Key/Scale, RESONATOR Chord/Hz, and SYNTH Drone Hz (preserves Undo)");
        syncKeyBtn.setSelected(controller.musicalSync().isEnabled());
        syncKeyBtn.addActionListener(e -> {
            if (!syncingUi) {
                controller.setSyncKeyEnabled(syncKeyBtn.isSelected());
                updateSyncKeyText(controller.musicalSync().statusSnapshot());
            }
        });

        autoPillBtn.setFocusable(false);
        autoPillBtn.setFont(autoPillBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        autoPillBtn.setMargin(new java.awt.Insets(2, 6, 2, 6));
        autoPillBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        autoPillBtn.addActionListener(e -> {
            if ((e.getModifiers() & ActionEvent.SHIFT_MASK) != 0) {
                controller.performanceAutomation().panicDisableAll();
            } else {
                selectAutomationTab();
            }
        });
        autoPillBtn.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    controller.performanceAutomation().panicDisableAll();
                }
            }
        });

        undoBtn.setFocusable(false);
        undoBtn.setEnabled(false);
        undoBtn.addActionListener(e -> controller.undoAsync());

        abBtn.setFocusable(false);
        abBtn.addActionListener(e -> controller.toggleAbAsync());

        refreshBtn.setFocusable(false);
        refreshBtn.setPreferredSize(new Dimension(28, 24));
        refreshBtn.addActionListener(e -> controller.refreshNowAsync());

        right.add(gainBadgesBtn);
        right.add(syncBpmBtn);
        right.add(syncKeyBtn);
        right.add(autoPillBtn);
        right.add(undoBtn);
        right.add(abBtn);
        right.add(refreshBtn);

        bar.add(left, BorderLayout.WEST);
        bar.add(scenes, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private void syncFromController() {
        syncingUi = true;
        try {
            Fm9RigState state = controller.rigState();
            Fm9SnapshotStatus snaps = controller.snapshotStatus();
            Fm9PlanProposal prop = controller.pendingProposal();

            if (state.connected()) {
                statusDot.setForeground(ThemeSupport.ACCENT_TEAL);
                presetTitleLabel.setText(state.displayPresetTitle());
                String fw = controller.fullSnapshot() != null ? controller.fullSnapshot().firmwareVersion() : "";
                fwPill.setText(fw.isBlank() ? "FW 13.00" : ("FW " + fw));
            } else {
                statusDot.setForeground(ThemeSupport.ACCENT_AMBER);
                presetTitleLabel.setText("FM9 Unplugged");
            }

            // CPU pill (exact live hardware CPU via 0x01 0x37 in LIVE mode, estimated CPU for proposals)
            boolean hasProposal = prop != null && prop.ok();
            boolean showingProposalCpu = hasProposal && prop.estimatedCpuPct() > 0.0
                    && gridCanvas.viewMode() != ViewMode.LIVE;
            double cpu = showingProposalCpu ? prop.estimatedCpuPct() : controller.displayedLiveCpuPct();
            boolean exactHw = !showingProposalCpu && state.connected() && controller.isHardwareCpuLive();
            boolean overLimit = exactHw && cpu >= 80.5;
            cpuPill.setText(overLimit
                    ? String.format(Locale.ROOT, "CPU LIMIT %.0f%%", cpu)
                    : String.format(Locale.ROOT, exactHw ? "CPU %.0f%%" : "CPU ~%.0f%%", cpu));
            cpuPill.setToolTipText(overLimit
                    ? String.format(Locale.ROOT, "FM9 DSP CPU LIMIT (%.1f%%) — audio & MIDI may glitch! Remove a block or switch presets.", cpu)
                    : (exactHw
                            ? String.format(Locale.ROOT, "Exact live FM9 hardware DSP load: %.1f%% (SysEx 0x01 0x37)", cpu)
                            : "Estimated FM9 3-core DSP CPU load"));
            if (cpu > controller.catalog().cpuCeilingPct()) {
                stylePill(cpuPill, ThemeSupport.withAlpha(new Color(239, 68, 68), 42),
                        new Color(239, 68, 68), new Color(239, 68, 68));
            } else if (cpu >= controller.catalog().cpuWarningPct()) {
                stylePill(cpuPill, ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 42),
                        ThemeSupport.ACCENT_AMBER, ThemeSupport.ACCENT_AMBER);
            } else {
                stylePill(cpuPill, ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 34),
                        ThemeSupport.ACCENT_TEAL, ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 140));
            }

            Fm9GainAuditReport audit = controller.gainAuditReport();
            int alerts = audit.alertCount();
            lowerLeftTabs.setTitleAt(1, alerts > 0 ? ("Gain & Leveling (" + alerts + ")") : "Gain & Leveling");

            // Scene pills
            List<Fm9SceneInfo> scenes = state.scenes();
            for (int i = 0; i < 8; i++) {
                sceneBtns[i].setSelected((i + 1) == state.activeScene());
                if (scenes != null) {
                    for (Fm9SceneInfo s : scenes) {
                        if (s.number() == (i + 1) && !s.name().isBlank()) {
                            sceneBtns[i].setToolTipText("S" + (i + 1) + ": " + s.name());
                            break;
                        }
                    }
                }
            }

            // Auto-switch to Diff Overlay when a new proposal arrives; snap back to Live when cleared!
            if (prop != lastSeenProposal) {
                lastSeenProposal = prop;
                if (hasProposal) {
                    diffModeBtn.setSelected(true);
                    gridCanvas.setViewMode(ViewMode.DIFF_OVERLAY);
                } else if (gridCanvas.viewMode() != ViewMode.LIVE) {
                    liveModeBtn.setSelected(true);
                    gridCanvas.setViewMode(ViewMode.LIVE);
                }
            }
            proposedModeBtn.setEnabled(hasProposal);
            diffModeBtn.setEnabled(hasProposal);

            syncBpmBtn.setSelected(controller.tempoSync().isEnabled());
            updateSyncBpmText(controller.tempoSync().lastSyncedBpm());
            syncKeyBtn.setSelected(controller.musicalSync().isEnabled());
            updateSyncKeyText(controller.musicalSync().statusSnapshot());
            updateAutoPill(controller.performanceAutomation().statusSnapshot());
            undoBtn.setEnabled(state.connected() && snaps.undoAvailable() && !controller.isBusy());
            undoBtn.setToolTipText(snaps.undoAvailable() && !snaps.undoSummary().isBlank()
                    ? ("Undo: " + snaps.undoSummary())
                    : "Restore previous FM9 6×14 edit-buffer snapshot");
            abBtn.setEnabled(state.connected() && !controller.isBusy());

            gridCanvas.onControllerStateChanged();
            inspectorPanel.refresh();
            gainLevelingPanel.refresh();
            fxProfilePanel.refresh();
            automationPanel.refresh();
            chatPanel.refresh();
        } finally {
            syncingUi = false;
        }
    }

    private void updateSyncBpmText(int syncedBpm) {
        if (!syncBpmBtn.isSelected()) {
            syncBpmBtn.setText("BPM Off");
            syncBpmBtn.setForeground(ThemeSupport.TEXT_MUTED);
        } else if (syncedBpm > 0) {
            syncBpmBtn.setText("♫ " + syncedBpm);
            syncBpmBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        } else {
            syncBpmBtn.setText("Sync BPM");
            syncBpmBtn.setForeground(ThemeSupport.TEXT_PRIMARY);
        }
    }

    private void updateSyncKeyText(SyncStatusSnapshot snap) {
        if (snap == null || !syncKeyBtn.isSelected()) {
            syncKeyBtn.setText("Key Off");
            syncKeyBtn.setForeground(ThemeSupport.TEXT_MUTED);
        } else if (snap.activeKeyMode() != null || snap.activeChord() != null) {
            syncKeyBtn.setText(snap.headerBadgeText());
            syncKeyBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        } else {
            syncKeyBtn.setText("Sync Key");
            syncKeyBtn.setForeground(ThemeSupport.TEXT_PRIMARY);
        }
    }

    private void updateAutoPill(AutomationStatusSnapshot snap) {
        if (snap == null) {
            return;
        }
        int n = snap.activeFeatureCount();
        autoPillBtn.setText(snap.headerBadgeText());
        autoPillBtn.setForeground(n > 0 ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_MUTED);
        autoPillBtn.setToolTipText(snap.stripTooltipText()
                + " (Click: open Automation tab · Shift+Click or Right-Click: Panic Off & Restore Baselines)");
        if (lowerLeftTabs.getTabCount() > 3) {
            lowerLeftTabs.setTitleAt(3, n > 0 ? ("Automation (" + n + ")") : "Automation");
        }
    }

    private static void stylePill(JLabel lbl, Color bg, Color fg, Color border) {
        lbl.setOpaque(true);
        lbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        lbl.setBackground(bg);
        lbl.setForeground(fg);
        lbl.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border, 1, true),
                BorderFactory.createEmptyBorder(2, 6, 2, 6)));
    }

    @Override
    public void close() {
        controller.removeListener(controllerListener);
        controller.tempoSync().removeSyncListener(syncListener);
        controller.musicalSync().removeSyncListener(musicalSyncListener);
        controller.performanceAutomation().removeStatusListener(automationListener);
        inspectorPanel.close();
        gainLevelingPanel.close();
        fxProfilePanel.close();
        automationPanel.close();
        chatPanel.close();
    }
}
