package com.studio.fm9;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.automation.Fm9PerformanceAutomationConfig;
import com.studio.fm9.automation.Fm9PerformanceAutomationCoordinator.AutomationStatusSnapshot;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.fx.Fm9FxProfile;
import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankPreview;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankTier;
import com.studio.fm9.sync.Fm9MusicalSyncConductor.SyncStatusSnapshot;
import com.studio.fm9.ui.Fm9MiniChainBar;
import com.studio.fm9.ui.Fm9ProcessingStreamPanel;
import com.studio.fm9.ui.Fm9StreamViewState;
import com.studio.fm9.ui.Fm9ToneChatPanel;
import com.studio.fm9.ui.Fm9WorkbenchController;

/**
 * Right-docked FlatDarkLaf FM9 Tone Control &amp; Natural-Language Chat drawer
 * for {@code PerformanceCockpitPanel}.
 *
 * <p>Backed by the shared {@link Fm9WorkbenchController} so Scene switches,
 * {@code Undo}/{@code A/B}, {@code Sync BPM}, live {@code 6 × 14} signal-chain mini-map,
 * chat transcript, and pending Human-in-Command plan proposals stay 100% synchronized
 * with the full-width {@code FM9 Rig} workbench tab ({@code ⌘5}).
 */
public final class Fm9ToneDrawer extends JPanel implements AutoCloseable {

    private final Fm9WorkbenchController controller;
    private final boolean ownsController;
    private final Runnable onOpenSyncFxTab;
    private final Runnable onOpenAutomationTab;
    private final Fm9WorkbenchController.Listener controllerListener;
    private final Fm9WorkbenchController.StreamListener streamListener;
    private final java.util.function.Consumer<Integer> syncListener =
            bpm -> SwingUtilities.invokeLater(() -> updateSyncBpmPillText(bpm));
    private final java.util.function.Consumer<SyncStatusSnapshot> musicalSyncListener =
            snap -> SwingUtilities.invokeLater(() -> updateSyncKeyStrip(snap));
    private final java.util.function.Consumer<AutomationStatusSnapshot> automationListener =
            snap -> SwingUtilities.invokeLater(() -> updateAutomationOverflowAccent(snap));
    private final Fm9MiniChainBar miniChainBar;

    // Header widgets
    private final JLabel statusDot = new JLabel("●");
    private final JLabel presetLabel = new JLabel("FM9: checking...");
    private final JToggleButton syncBpmToggle = new JToggleButton("Sync BPM");
    private final JButton refreshBtn = new JButton("↺");
    private final JToggleButton[] sceneBtns = new JToggleButton[8];
    private final JButton undoBtn = new JButton("Undo");
    private final JButton abBtn = new JButton("A/B");
    private final JCheckBox wholeRigCheck = new JCheckBox("Whole Rig", false);

    // Compact 30 px Performance Sync FX Strip directly below Fm9MiniChainBar
    private final JToggleButton syncKeyToggle = new JToggleButton("Sync Key");
    private final JToggleButton[] bankSlotBtns = new JToggleButton[4];
    private final JButton bankOverflowBtn = new JButton("▾");

    // Center transcript / processing card + review card
    private final CardLayout centerCards = new CardLayout();
    private final JPanel centerCardPanel = new JPanel(centerCards);
    private final Fm9ProcessingStreamPanel processingPanel;
    private final JTextArea transcript = new JTextArea();
    private final JPanel reviewCard = new JPanel(new BorderLayout(0, 6));
    private final JButton traceBtn = new JButton("Trace");
    private final JTextArea reviewText = new JTextArea();
    private final JButton confirmSendBtn = new JButton("✓ Confirm & Send");
    private final JButton discardPlanBtn = new JButton("✕ Discard");

    // Footer prompt controls
    private final JCheckBox includeTrackCtxCheck = new JCheckBox("+ Track Key & BPM", true);
    private final JCheckBox headphonesCheck = new JCheckBox("Headphones", false);
    private final JButton voiceHpBtn = new JButton("Voice HP");
    private final JTextArea promptInput = new JTextArea(2, 24);
    private final JButton askChatBtn = new JButton("Ask");
    private final JButton planToneBtn = new JButton("Plan Tone");

    private boolean syncingUi = false;
    private boolean viewingTrace = false;
    private Fm9PlanProposal lastReviewProposal;
    private String activeCenterCard = "TRANSCRIPT";

    /** Legacy standalone constructor (creates a private controller owned and closed by this drawer). */
    public Fm9ToneDrawer(
            Fm9ToneService bridge,
            Fm9TempoSyncConductor tempoSync,
            Supplier<String> trackContextSupplier,
            Consumer<Boolean> onPersistSyncBpm,
            StudioEventBus bus
    ) {
        this(new Fm9WorkbenchController(bridge, tempoSync, trackContextSupplier, onPersistSyncBpm, bus),
                null, null, null, true);
    }

    /** Shared-controller constructor wired alongside {@code Fm9RigTabPanel} by {@code StudioApp}. */
    public Fm9ToneDrawer(Fm9WorkbenchController controller, Runnable onOpenGridTab) {
        this(controller, onOpenGridTab, onOpenGridTab, onOpenGridTab, false);
    }

    /** Shared-controller constructor with dedicated {@code Sync FX Profiles} tab jump hook. */
    public Fm9ToneDrawer(Fm9WorkbenchController controller, Runnable onOpenGridTab, Runnable onOpenSyncFxTab) {
        this(controller, onOpenGridTab, onOpenSyncFxTab, onOpenSyncFxTab, false);
    }

    /** Shared-controller constructor with dedicated {@code Sync FX Profiles} and {@code Automation} tab jump hooks. */
    public Fm9ToneDrawer(
            Fm9WorkbenchController controller,
            Runnable onOpenGridTab,
            Runnable onOpenSyncFxTab,
            Runnable onOpenAutomationTab
    ) {
        this(controller, onOpenGridTab, onOpenSyncFxTab, onOpenAutomationTab, false);
    }

    private Fm9ToneDrawer(
            Fm9WorkbenchController controller,
            Runnable onOpenGridTab,
            Runnable onOpenSyncFxTab,
            Runnable onOpenAutomationTab,
            boolean ownsController
    ) {
        super(new BorderLayout(0, 8));
        this.controller = Objects.requireNonNull(controller, "controller");
        this.ownsController = ownsController;
        this.onOpenSyncFxTab = onOpenSyncFxTab != null ? onOpenSyncFxTab : onOpenGridTab;
        this.onOpenAutomationTab = onOpenAutomationTab != null ? onOpenAutomationTab : this.onOpenSyncFxTab;
        this.miniChainBar = new Fm9MiniChainBar(controller, onOpenGridTab);
        this.processingPanel = new Fm9ProcessingStreamPanel(controller, true, this::exitTraceView);

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());
        setPreferredSize(new Dimension(368, 520));
        setMinimumSize(new Dimension(320, 400));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildCenterArea(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        this.controllerListener = c -> {
            if (SwingUtilities.isEventDispatchThread()) {
                syncFromController();
            } else {
                SwingUtilities.invokeLater(this::syncFromController);
            }
        };
        this.streamListener = state -> {
            if (SwingUtilities.isEventDispatchThread()) {
                onStreamUpdated(state);
            } else {
                SwingUtilities.invokeLater(() -> onStreamUpdated(state));
            }
        };
        controller.addListener(controllerListener);
        controller.addStreamListener(streamListener);
        controller.tempoSync().addSyncListener(syncListener);
        controller.musicalSync().addSyncListener(musicalSyncListener);
        controller.performanceAutomation().addStatusListener(automationListener);

        syncFromController();
    }

    public String bankOverflowButtonText() {
        return bankOverflowBtn.getText();
    }

    public String syncKeyStripBadgeText() {
        return syncKeyToggle.getText();
    }

    public JToggleButton bankSlotButton(int index0To3) {
        return bankSlotBtns[Math.clamp(index0To3, 0, 3)];
    }

    public Fm9WorkbenchController controller() {
        return controller;
    }

    public Fm9MiniChainBar miniChainBar() {
        return miniChainBar;
    }

    public void startPolling(long intervalMillis) {
        controller.startPolling(intervalMillis);
    }

    public void refreshNowAsync() {
        controller.refreshNowAsync();
    }

    public Fm9PlanProposal pendingProposal() {
        return controller.pendingProposal();
    }

    public String transcriptText() {
        return transcript.getText();
    }

    public JTextArea promptInput() {
        return promptInput;
    }

    public boolean isHeadphonesSelected() {
        return headphonesCheck.isSelected();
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
            if (!syncingUi) {
                controller.setSyncBpmEnabled(syncBpmToggle.isSelected());
                updateSyncBpmPillText(controller.tempoSync().lastSyncedBpm());
            }
        });

        refreshBtn.setFocusable(false);
        refreshBtn.setPreferredSize(new Dimension(28, 24));
        refreshBtn.setToolTipText("Refresh live FM9 6×14 grid, scenes, and Undo status");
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
            b.addActionListener(e -> {
                if (!syncingUi) {
                    updateSceneButtons(sceneNum, controller.rigState().scenes());
                    controller.selectSceneAsync(sceneNum);
                }
            });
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
        undoBtn.setToolTipText("Restore FM9 6×14 edit buffer to before the last applied change");
        undoBtn.addActionListener(e -> controller.undoAsync());

        abBtn.setFocusable(false);
        abBtn.setToolTipText("Compare current FM9 edit buffer against previous A/B snapshot");
        abBtn.addActionListener(e -> controller.toggleAbAsync());

        leftActions.add(undoBtn);
        leftActions.add(abBtn);

        wholeRigCheck.setOpaque(false);
        wholeRigCheck.setForeground(ThemeSupport.TEXT_MUTED);
        wholeRigCheck.setToolTipText(
                "Unchecked: tweak the currently loaded FM9 preset. Checked: wire a complete 6×14 multi-row rig.");
        wholeRigCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setWholeRigMode(wholeRigCheck.isSelected());
            }
        });

        actionRow.add(leftActions, BorderLayout.WEST);
        actionRow.add(wholeRigCheck, BorderLayout.EAST);

        box.add(row1);
        box.add(sceneGrid);
        box.add(actionRow);
        box.add(Box.createVerticalStrut(5));
        box.add(miniChainBar);
        box.add(Box.createVerticalStrut(4));
        box.add(buildSyncFxStrip());
        return box;
    }

    /** Compact 30 px Performance Sync FX Strip: {@code [♪ E Dor] [1:Harm] [2:Shim] [3:Arp] [4:Reso] [▾]}. */
    private JPanel buildSyncFxStrip() {
        JPanel strip = new JPanel(new BorderLayout(4, 0));
        strip.setOpaque(true);
        strip.setBackground(new Color(22, 28, 38));
        strip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(2, 4, 2, 4)));
        strip.setPreferredSize(new Dimension(340, 30));
        strip.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));

        syncKeyToggle.setFocusable(false);
        syncKeyToggle.setFont(syncKeyToggle.getFont().deriveFont(Font.BOLD, 10f));
        syncKeyToggle.setMargin(new Insets(1, 5, 1, 5));
        syncKeyToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        syncKeyToggle.setToolTipText("Toggle Live Musical Sync (PITCH Key/Scale, RESONATOR Chord/Hz, SYNTH Drone Hz)");
        syncKeyToggle.addActionListener(e -> {
            if (!syncingUi) {
                controller.setSyncKeyEnabled(syncKeyToggle.isSelected());
                updateSyncKeyStrip(controller.musicalSync().statusSnapshot());
            }
        });

        JPanel slots = new JPanel(new GridLayout(1, 4, 3, 0));
        slots.setOpaque(false);
        Fm9FxPerformanceBank bank = controller.activeBank();
        for (int i = 0; i < 4; i++) {
            final int slotIdx = i;
            String lbl = (bank != null && i < bank.slots().size())
                    ? ((i + 1) + ":" + bank.slots().get(i).shortLabel())
                    : String.valueOf(i + 1);
            JToggleButton b = new JToggleButton(lbl);
            b.setFocusable(false);
            b.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10).deriveFont(9.5f));
            b.setMargin(new Insets(1, 2, 1, 2));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.setToolTipText("Instant Tier-0 switch (click active slot again to bypass cleanly with spillover)");
            b.addActionListener(e -> {
                if (!syncingUi) {
                    controller.toggleBankSlotAsync(slotIdx);
                }
            });
            bankSlotBtns[i] = b;
            slots.add(b);
        }

        bankOverflowBtn.setFocusable(false);
        bankOverflowBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        bankOverflowBtn.setMargin(new Insets(1, 3, 1, 3));
        bankOverflowBtn.setPreferredSize(new Dimension(28, 22));
        bankOverflowBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        bankOverflowBtn.setToolTipText("All Sync FX Profiles, Performance Automation, or open Tab 5");
        bankOverflowBtn.addActionListener(e -> openSyncFxOverflowMenu());

        strip.add(syncKeyToggle, BorderLayout.WEST);
        strip.add(slots, BorderLayout.CENTER);
        strip.add(bankOverflowBtn, BorderLayout.EAST);
        return strip;
    }

    private void openSyncFxOverflowMenu() {
        JPopupMenu menu = new JPopupMenu();
        boolean ready = controller.rigState().connected() && !controller.isBusy() && !controller.isPlanStaged();

        // 1. Quick 4-slot Role Bank Switcher (Sync Key / Melodic Lead / Triad Comping)
        Fm9FxPerformanceBank curBank = controller.activeBank();
        String curId = curBank != null ? curBank.id() : "";
        for (Fm9FxPerformanceBank bank : Fm9BuiltinFxProfiles.builtinBanks()) {
            String prefix = bank.id().equals(curId) ? "✓ " : "   ";
            JMenuItem bankItem = new JMenuItem(prefix + "Strip: " + bank.name());
            bankItem.addActionListener(e -> controller.setActiveBank(bank));
            menu.add(bankItem);
        }

        menu.addSeparator();

        BankPreview lite = controller.previewPerformanceBank(BankTier.LITE);
        JMenuItem liteItem = new JMenuItem("Load " + (lite.feasible() ? lite.summary() : "Lite Bank (CPU limit)"));
        liteItem.setEnabled(ready && lite.feasible());
        liteItem.addActionListener(e -> controller.loadSyncPerformanceBankAsync(BankTier.LITE, false));
        menu.add(liteItem);

        BankPreview full = controller.previewPerformanceBank(BankTier.FULL);
        JMenuItem fullItem = new JMenuItem("Load " + (full.feasible() ? full.summary() : "Full Bank (CPU limit)"));
        fullItem.setEnabled(ready && full.feasible());
        fullItem.addActionListener(e -> controller.loadSyncPerformanceBankAsync(BankTier.FULL, false));
        menu.add(fullItem);

        menu.addSeparator();

        JMenu syncMenu = new JMenu("Sync Key FX");
        JMenu leadMenu = new JMenu("Melodic Lead FX");
        JMenu compMenu = new JMenu("Triad Comping FX");
        JMenu mtMenu = new JMenu("Multitap Delay FX");
        JMenu mixMenu = new JMenu("Mix / Headphone FX");
        JMenu userMenu = new JMenu("My Custom Profiles");

        for (Fm9FxProfile p : controller.fxProfileStore().listAll()) {
            String tier = controller.resolveProfileTier(p).badgeLabel();
            JMenuItem mi = new JMenuItem(p.name() + "  [" + tier + "]");
            mi.setEnabled(ready);
            mi.addActionListener(e -> controller.activateFxProfileAsync(p, false));
            if (!p.builtIn()) {
                userMenu.add(mi);
            } else if ("MULTITAP".equals(p.targetFamily())) {
                mtMenu.add(mi);
            } else if (Fm9FxProfile.CAT_LEAD.equals(p.category())) {
                leadMenu.add(mi);
            } else if (Fm9FxProfile.CAT_COMPING.equals(p.category())) {
                compMenu.add(mi);
            } else if (Fm9FxProfile.CAT_HEADPHONE_MIX.equals(p.category())) {
                mixMenu.add(mi);
            } else {
                syncMenu.add(mi);
            }
        }
        menu.add(syncMenu);
        menu.add(leadMenu);
        menu.add(compMenu);
        menu.add(mtMenu);
        menu.add(mixMenu);
        if (userMenu.getItemCount() > 0) {
            menu.add(userMenu);
        }

        // Performance Automation quick toggles + panic restore + jump link
        menu.addSeparator();
        Fm9PerformanceAutomationConfig autoCfg = controller.performanceAutomation().config();
        JMenu autoMenu = new JMenu("Performance Automation");
        JCheckBoxMenuItem energyItem = new JCheckBoxMenuItem("Sync Energy (" + autoCfg.energyMorphPreset().displayLabel() + ")",
                autoCfg.syncEnergyEnabled());
        energyItem.addActionListener(e -> controller.performanceAutomation().setConfig(
                autoCfg.withSyncEnergy(energyItem.isSelected(), autoCfg.energyMorphPreset(),
                        autoCfg.energyIntensityPct(), autoCfg.energyBeat1SceneEnabled())));
        JCheckBoxMenuItem phraseItem = new JCheckBoxMenuItem("Phrase & Tension FX",
                autoCfg.phraseFxEnabled());
        phraseItem.addActionListener(e -> controller.performanceAutomation().setConfig(
                autoCfg.withPhraseFx(phraseItem.isSelected(), autoCfg.turnaroundBloomEnabled(),
                        autoCfg.turnaroundSendMode(), autoCfg.auxSendIdleFloorPct(), autoCfg.phraseLengthMode(),
                        autoCfg.harmonicTensionEnabled(), autoCfg.harmonicTensionPreset(),
                        autoCfg.longArcEnabled(), autoCfg.longArcBars(), autoCfg.phraseIntensityPct())));
        JCheckBoxMenuItem fsItem = new JCheckBoxMenuItem("Footswitch Scene Remote",
                autoCfg.footswitchRemoteEnabled());
        fsItem.addActionListener(e -> controller.performanceAutomation().setConfig(
                autoCfg.withFootswitchRemoteEnabled(fsItem.isSelected())));
        JMenuItem panicItem = new JMenuItem("Panic: Disable Modulators & Restore Baseline");
        panicItem.addActionListener(e -> controller.performanceAutomation().panicDisableAll());
        autoMenu.add(energyItem);
        autoMenu.add(phraseItem);
        autoMenu.add(fsItem);
        autoMenu.addSeparator();
        autoMenu.add(panicItem);
        if (onOpenAutomationTab != null) {
            JMenuItem openAuto = new JMenuItem("Open Performance Automation Tab ↗");
            openAuto.addActionListener(e -> onOpenAutomationTab.run());
            autoMenu.add(openAuto);
        }
        menu.add(autoMenu);

        if (onOpenSyncFxTab != null) {
            menu.addSeparator();
            JMenuItem openTab = new JMenuItem("Open Sync FX Profiles Tab ↗");
            openTab.addActionListener(e -> onOpenSyncFxTab.run());
            menu.add(openTab);
        }
        menu.show(bankOverflowBtn, 0, bankOverflowBtn.getHeight());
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
        reviewScroll.setPreferredSize(new Dimension(330, 195));

        JPanel reviewBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        reviewBtns.setOpaque(false);
        confirmSendBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        confirmSendBtn.setFont(confirmSendBtn.getFont().deriveFont(Font.BOLD));
        confirmSendBtn.setToolTipText("Transmit reviewed changes to FM9 edit buffer & verify readback (⌘Enter)");
        confirmSendBtn.addActionListener(e -> confirmPendingPlanAsync());

        discardPlanBtn.setToolTipText("Discard this plan without sending anything to the FM9");
        discardPlanBtn.addActionListener(e -> controller.discardPendingPlan("Plan discarded — nothing sent to FM9."));

        reviewBtns.add(discardPlanBtn);
        reviewBtns.add(confirmSendBtn);

        JLabel reviewHeader = new JLabel("REVIEW PROPOSED FM9 CHANGES");
        reviewHeader.setFont(reviewHeader.getFont().deriveFont(Font.BOLD, 11f));
        reviewHeader.setForeground(ThemeSupport.ACCENT_AMBER);

        traceBtn.setFocusable(false);
        traceBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        traceBtn.setForeground(ThemeSupport.TEXT_MUTED);
        traceBtn.setMargin(new Insets(1, 6, 1, 6));
        traceBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        traceBtn.setToolTipText("Inspect the model reasoning, drafted changes, and repair trace for this plan");
        traceBtn.addActionListener(e -> openTraceView());
        traceBtn.setVisible(false);

        JPanel reviewTop = new JPanel(new BorderLayout(6, 0));
        reviewTop.setOpaque(false);
        reviewTop.add(reviewHeader, BorderLayout.WEST);
        reviewTop.add(traceBtn, BorderLayout.EAST);

        reviewCard.add(reviewTop, BorderLayout.NORTH);
        reviewCard.add(reviewScroll, BorderLayout.CENTER);
        reviewCard.add(reviewBtns, BorderLayout.SOUTH);
        reviewCard.setVisible(false);

        centerCardPanel.setOpaque(false);
        centerCardPanel.add(transcriptScroll, "TRANSCRIPT");
        centerCardPanel.add(processingPanel, "PROCESSING");
        showCenterCard("TRANSCRIPT");

        center.add(centerCardPanel, BorderLayout.CENTER);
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
        includeTrackCtxCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setIncludeTrackContext(includeTrackCtxCheck.isSelected());
            }
        });

        headphonesCheck.setOpaque(false);
        headphonesCheck.setForeground(ThemeSupport.TEXT_MUTED);
        headphonesCheck.setFont(headphonesCheck.getFont().deriveFont(11.5f));
        headphonesCheck.setToolTipText(
                "Optimize FM9 tone & layout plans for headphones (Cab Room/Air, warmer Hi-Cut, stereo width / Modern Enhancer, low ear fatigue)");
        headphonesCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setHeadphonesMode(headphonesCheck.isSelected());
            }
        });

        voiceHpBtn.setFocusable(false);
        voiceHpBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        voiceHpBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        voiceHpBtn.setMargin(new Insets(1, 6, 1, 6));
        voiceHpBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        voiceHpBtn.setToolTipText(
                "Zero-LLM instant CAB voicing for headphones (Room 16%, Air 8%, Hi-Cut ≤ 6.5 kHz, Lo-Cut ≥ 80 Hz) — auto-arms Undo");
        voiceHpBtn.addActionListener(e -> controller.applyHeadphoneVoicingAsync());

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
                Fm9PlanProposal prop = controller.pendingProposal();
                if (prop != null && prop.ok()) {
                    confirmPendingPlanAsync();
                } else {
                    submitPlanFromInput();
                }
            }
        });

        JScrollPane inputScroll = new JScrollPane(promptInput);
        inputScroll.setBorder(BorderFactory.createLineBorder(new Color(55, 65, 81), 1));

        JPanel checksRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        checksRow.setOpaque(false);
        checksRow.add(includeTrackCtxCheck);
        checksRow.add(headphonesCheck);
        checksRow.add(voiceHpBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightBtns.setOpaque(false);
        askChatBtn.setToolTipText("Discuss tone ideas grounded in your live FM9 rig with zero hardware actions");
        askChatBtn.addActionListener(e -> submitChatFromInput());
        planToneBtn.setFont(planToneBtn.getFont().deriveFont(Font.BOLD));
        planToneBtn.setToolTipText("Generate a concrete, validated FM9 parameter & layout plan for review (Enter)");
        planToneBtn.addActionListener(e -> submitPlanFromInput());

        rightBtns.add(askChatBtn);
        rightBtns.add(planToneBtn);

        JPanel btnRow = new JPanel(new BorderLayout(0, 3));
        btnRow.setOpaque(false);
        btnRow.add(checksRow, BorderLayout.NORTH);
        btnRow.add(rightBtns, BorderLayout.SOUTH);

        footer.add(inputScroll, BorderLayout.CENTER);
        footer.add(btnRow, BorderLayout.SOUTH);
        return footer;
    }

    public void submitPlanFromInput() {
        if (controller.isBusy()) {
            return;
        }
        String raw = NativeFm9ToneEngine.sanitizePrompt(promptInput.getText());
        if (raw.isEmpty()) {
            return;
        }
        promptInput.setText("");
        controller.submitPlanAsync(raw);
    }

    public void submitChatFromInput() {
        if (controller.isBusy()) {
            return;
        }
        String raw = NativeFm9ToneEngine.sanitizePrompt(promptInput.getText());
        if (raw.isEmpty()) {
            return;
        }
        promptInput.setText("");
        controller.submitChatAsync(raw);
    }

    public void confirmPendingPlanAsync() {
        controller.confirmPendingPlanAsync();
    }

    private void onStreamUpdated(Fm9StreamViewState state) {
        if (state != null && state.active()) {
            viewingTrace = false;
            processingPanel.updateState(state);
            showCenterCard("PROCESSING");
            reviewCard.setVisible(false);
        } else if (!viewingTrace) {
            processingPanel.updateState(Fm9StreamViewState.idle());
            showCenterCard("TRANSCRIPT");
            Fm9PlanProposal prop = controller.pendingProposal();
            reviewCard.setVisible(prop != null && prop.ok());
        }
    }

    public void openTraceView() {
        if (controller.isLlmStreaming() || !controller.hasStagedPlanTrace()) {
            return;
        }
        viewingTrace = true;
        processingPanel.updateState(controller.stagedPlanTrace());
        showCenterCard("PROCESSING");
        reviewCard.setVisible(false);
    }

    public void exitTraceView() {
        viewingTrace = false;
        if (controller.isLlmStreaming()) {
            processingPanel.updateState(controller.streamViewState());
            showCenterCard("PROCESSING");
            reviewCard.setVisible(false);
        } else {
            processingPanel.updateState(Fm9StreamViewState.idle());
            showCenterCard("TRANSCRIPT");
            Fm9PlanProposal prop = controller.pendingProposal();
            reviewCard.setVisible(prop != null && prop.ok());
        }
    }

    public String activeCenterCardName() {
        return activeCenterCard;
    }

    public Fm9ProcessingStreamPanel processingPanel() {
        return processingPanel;
    }

    public boolean isTraceButtonVisible() {
        return traceBtn.isVisible();
    }

    private void showCenterCard(String card) {
        this.activeCenterCard = card;
        centerCards.show(centerCardPanel, card);
    }

    private void syncFromController() {
        syncingUi = true;
        try {
            Fm9RigState state = controller.rigState();
            Fm9SnapshotStatus snaps = controller.snapshotStatus();
            Fm9PlanProposal prop = controller.pendingProposal();
            boolean busy = controller.isBusy();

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

            syncBpmToggle.setSelected(controller.tempoSync().isEnabled());
            updateSyncBpmPillText(controller.tempoSync().lastSyncedBpm());
            syncKeyToggle.setSelected(controller.musicalSync().isEnabled());
            updateSyncKeyStrip(controller.musicalSync().statusSnapshot());

            boolean slotReady = state.connected() && !busy && !controller.isPlanStaged();
            Fm9FxPerformanceBank bank = controller.activeBank();
            for (int i = 0; i < 4; i++) {
                boolean active = controller.isBankSlotActive(i);
                bankSlotBtns[i].setSelected(active);
                bankSlotBtns[i].setEnabled(slotReady);
                bankSlotBtns[i].setForeground(active ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_PRIMARY);
                if (bank != null && i < bank.slots().size()) {
                    BankSlotBinding sb = bank.slots().get(i);
                    bankSlotBtns[i].setText((i + 1) + ":" + sb.shortLabel());
                    String fullTitle = controller.fxProfileStore().findById(sb.profileId())
                            .map(Fm9FxProfile::name)
                            .orElse(sb.shortLabel());
                    bankSlotBtns[i].setToolTipText("Slot " + (i + 1) + ": " + fullTitle
                            + " — click to engage (click again to bypass with spillover)");
                }
            }
            bankOverflowBtn.setEnabled(state.connected() && !busy);

            undoBtn.setEnabled(state.connected() && snaps.undoAvailable() && !busy);
            undoBtn.setToolTipText(snaps.undoAvailable() && !snaps.undoSummary().isBlank()
                    ? "Undo: " + snaps.undoSummary()
                    : "Restore FM9 6×14 edit buffer to before the last applied change");
            abBtn.setEnabled(state.connected() && !busy);

            wholeRigCheck.setSelected(controller.isWholeRigMode());
            includeTrackCtxCheck.setSelected(controller.isIncludeTrackContext());
            headphonesCheck.setSelected(controller.isHeadphonesMode());

            String txt = controller.transcriptText();
            if (!txt.equals(transcript.getText())) {
                transcript.setText(txt);
                transcript.setCaretPosition(transcript.getDocument().getLength());
            }

            String suggested = controller.consumeSuggestedBuildPrompt();
            if (!suggested.isBlank() && promptInput.getText().isBlank()) {
                promptInput.setText(suggested);
            }

            if (prop != lastReviewProposal) {
                lastReviewProposal = prop;
                viewingTrace = false;
            }
            boolean hasTrace = controller.hasStagedPlanTrace();
            traceBtn.setVisible(hasTrace);

            String staleReason = controller.pendingPlanStaleReason();
            if (prop != null && prop.ok()) {
                // Only touch the text when it changed, so polling does not scroll a long plan back to the top.
                String review = Fm9ToneChatPanel.formatProposalReview(prop, staleReason);
                if (!review.equals(reviewText.getText())) {
                    reviewText.setText(review);
                    reviewText.setCaretPosition(0);
                }
            }

            if (controller.isLlmStreaming()) {
                viewingTrace = false;
                processingPanel.updateState(controller.streamViewState());
                showCenterCard("PROCESSING");
                reviewCard.setVisible(false);
            } else if (viewingTrace && prop != null && prop.ok() && hasTrace) {
                processingPanel.updateState(controller.stagedPlanTrace());
                showCenterCard("PROCESSING");
                reviewCard.setVisible(false);
            } else {
                viewingTrace = false;
                showCenterCard("TRANSCRIPT");
                reviewCard.setVisible(prop != null && prop.ok());
            }

            askChatBtn.setEnabled(!busy);
            planToneBtn.setEnabled(!busy);
            voiceHpBtn.setEnabled(state.connected() && !busy && !controller.isPlanStaged());
            confirmSendBtn.setEnabled(controller.canConfirmPendingPlan());
            confirmSendBtn.setToolTipText(staleReason.isEmpty()
                    ? "Transmit reviewed changes to FM9 edit buffer & verify readback (⌘Enter)"
                    : "Unavailable: " + staleReason + " since this plan was staged. Re-plan or Discard.");

            miniChainBar.refresh();
            updateAutomationOverflowAccent(controller.performanceAutomation().statusSnapshot());
            revalidate();
            repaint();
        } finally {
            syncingUi = false;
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

    private void updateSyncKeyStrip(SyncStatusSnapshot snap) {
        if (snap == null || !syncKeyToggle.isSelected()) {
            syncKeyToggle.setText("Key Off");
            syncKeyToggle.setForeground(ThemeSupport.TEXT_MUTED);
        } else if (snap.activeKeyMode() != null || snap.activeChord() != null) {
            syncKeyToggle.setText(snap.headerBadgeText());
            syncKeyToggle.setForeground(ThemeSupport.ACCENT_TEAL);
        } else {
            syncKeyToggle.setText("Sync Key");
            syncKeyToggle.setForeground(ThemeSupport.TEXT_PRIMARY);
        }
    }

    private void updateAutomationOverflowAccent(AutomationStatusSnapshot snap) {
        if (snap != null && snap.activeModulatorsRunning()) {
            bankOverflowBtn.setText("⚡▾");
            bankOverflowBtn.setForeground(ThemeSupport.ACCENT_TEAL);
            bankOverflowBtn.setToolTipText(snap.stripTooltipText());
        } else {
            bankOverflowBtn.setText("▾");
            bankOverflowBtn.setForeground(ThemeSupport.TEXT_PRIMARY);
            bankOverflowBtn.setToolTipText(snap != null && !snap.stripTooltipText().isBlank()
                    ? snap.stripTooltipText()
                    : "All Sync FX Profiles, Performance Automation, or open Tab 5");
        }
    }

    /** Test helper waiting for pending background requests. */
    public void awaitWorkerIdleForTest() throws Exception {
        controller.awaitWorkerIdleForTest();
    }

    @Override
    public void close() {
        controller.removeListener(controllerListener);
        controller.removeStreamListener(streamListener);
        controller.tempoSync().removeSyncListener(syncListener);
        controller.musicalSync().removeSyncListener(musicalSyncListener);
        controller.performanceAutomation().removeStatusListener(automationListener);
        processingPanel.close();
        if (ownsController) {
            controller.close();
        }
    }
}
