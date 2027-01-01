package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JToggleButton;
import javax.swing.Scrollable;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyBand;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyMorphPreset;
import com.studio.fm9.automation.Fm9EnergySyncEngine.SceneBandMap;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionPreset;
import com.studio.fm9.automation.Fm9PerformanceAutomationConfig;
import com.studio.fm9.automation.Fm9PerformanceAutomationCoordinator.AutomationStatusSnapshot;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.PhraseLengthMode;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.TurnaroundSendMode;
import com.studio.fm9.automation.Fm9SceneRemoteConfig;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.DeckAction;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.GhostAnchorAction;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.SceneBinding;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.StemMixAction;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;

/**
 * 4th lower-left sub-tab ({@code "Automation"}) in {@link Fm9RigTabPanel}:
 * <ul>
 *   <li><b>Card 1:</b> Sync Energy (MRT3 Glide → FM9 Tone Morph + Beat-1 Scene Switching)</li>
 *   <li><b>Card 2:</b> Phrase &amp; Harmonic Tension FX (Turnaround Bloom / Console Aux-Send Throw / Tension / Type-II Long Arcs)</li>
 *   <li><b>Card 3:</b> FM9 Footswitch Scene Remote (Scenes 1–8 → Comp/Solo Deck, Ladder, Stem Mix, Ghost, FX Bank)</li>
 * </ul>
 */
public final class Fm9PerformanceAutomationPanel extends JPanel implements AutoCloseable {

    private static final String[] LADDER_RUNG_CHOICES = { "", "quiet", "groove", "build", "peak" };
    private static final String[] LADDER_RUNG_LABELS = { "Keep", "Quiet", "Groove", "Build", "Peak" };
    private static final Integer[] LONG_ARC_BAR_OPTIONS = { 4, 8, 16, 32 };

    private final Fm9WorkbenchController controller;
    private final Consumer<AutomationStatusSnapshot> statusListener;
    private boolean syncingUi = false;

    // Card 1 — Sync Energy
    private final JCheckBox syncEnergyCheck = new JCheckBox("Enable Sync Energy");
    private final JComboBox<EnergyMorphPreset> energyPresetCombo = new JComboBox<>(EnergyMorphPreset.values());
    private final JSlider energyIntensitySlider = new JSlider(0, 100, 65);
    private final JLabel energyIntensityLbl = new JLabel("65%");
    private final JProgressBar energyMeterBar = new JProgressBar(0, 100);
    private final JLabel energyRungLbl = new JLabel("Groove · 45%");
    private final JCheckBox beat1SceneCheck = new JCheckBox("Beat-1 Scene Switch");
    private final JComboBox<String>[] bandSceneCombos = createSceneComboArray(4);
    private final JLabel footswitchHoldLbl = new JLabel("");
    private final JButton resumeHoldBtn = new JButton("Resume");

    // Card 2 — Phrase & Harmonic Tension FX
    private final JCheckBox phraseFxCheck = new JCheckBox("Enable Phrase & Tension FX");
    private final JLabel liveTelemetryLbl = new JLabel("Phrase & Tension FX Off");
    private final JCheckBox turnaroundCheck = new JCheckBox("Turnaround & Pre-Swell");
    private final JComboBox<PhraseLengthMode> phraseLengthCombo = new JComboBox<>(PhraseLengthMode.values());
    private final JToggleButton baselineModeBtn = new JToggleButton("Baseline-Relative");
    private final JToggleButton auxSendModeBtn = new JToggleButton("Aux-Send Throw");
    private final JSpinner auxFloorSpinner = new JSpinner(new SpinnerNumberModel(25, 10, 60, 5));
    private final JCheckBox tensionCheck = new JCheckBox("Harmonic Tension");
    private final JComboBox<TensionPreset> tensionPresetCombo = new JComboBox<>(TensionPreset.values());
    private final JCheckBox longArcCheck = new JCheckBox("Type-II Long Arc");
    private final JComboBox<Integer> longArcBarsCombo = new JComboBox<>(LONG_ARC_BAR_OPTIONS);
    private final JSlider phraseIntensitySlider = new JSlider(0, 100, 65);
    private final JLabel phraseIntensityLbl = new JLabel("65%");

    // Card 3 — FM9 Footswitch Scene Remote
    private final JCheckBox footswitchRemoteCheck = new JCheckBox("Enable Footswitch Remote");
    private final JButton autoDetectBtn = new JButton("Auto-Detect");
    private final JButton fullRigPresetBtn = new JButton("Smart Comp/Solo Full Rig");
    private final JButton panicBtn = new JButton("Panic Off");
    private final JLabel footswitchSummaryLbl = new JLabel("Ready — stomp FM9 Scenes 1–8");

    private final List<BankChoice> bankChoices = buildBankChoices();
    private final JLabel[] sceneNameLabels = new JLabel[8];
    private final JComboBox<DeckAction>[] sceneDeckCombos = createDeckComboArray();
    private final JComboBox<String>[] sceneLadderCombos = createSceneComboArray(8);
    private final JComboBox<StemMixAction>[] sceneStemCombos = createStemComboArray();
    private final JComboBox<GhostAnchorAction>[] sceneGhostCombos = createGhostComboArray();
    private final JComboBox<BankChoice>[] sceneBankCombos = createBankComboArray();

    private record BankChoice(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public Fm9PerformanceAutomationPanel(Fm9WorkbenchController controller) {
        super(new BorderLayout());
        this.controller = Objects.requireNonNull(controller, "controller");

        setBackground(ThemeSupport.BG_APP);

        JPanel stack = new ViewportWidthPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setBackground(ThemeSupport.BG_APP);
        stack.setBorder(BorderFactory.createEmptyBorder(6, 6, 8, 6));

        stack.add(buildSyncEnergyCard());
        stack.add(Box.createVerticalStrut(8));
        stack.add(buildPhraseAndTensionCard());
        stack.add(Box.createVerticalStrut(8));
        stack.add(buildFootswitchRemoteCard());
        stack.add(Box.createVerticalGlue());

        JScrollPane scroll = new JScrollPane(
                stack,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.getViewport().setBackground(ThemeSupport.BG_APP);
        add(scroll, BorderLayout.CENTER);

        this.statusListener = snap -> SwingUtilities.invokeLater(() -> applySnapshotOnEdt(snap));
        controller.performanceAutomation().addStatusListener(this.statusListener);

        refresh();
    }

    // ---- Test & UI inspection helpers ----

    public JCheckBox syncEnergyCheck() {
        return syncEnergyCheck;
    }

    public JCheckBox phraseFxCheck() {
        return phraseFxCheck;
    }

    public JCheckBox footswitchRemoteCheck() {
        return footswitchRemoteCheck;
    }

    public String liveTelemetryText() {
        return liveTelemetryLbl.getText();
    }

    public String footswitchSummaryText() {
        return footswitchSummaryLbl.getText();
    }

    public int sceneRowCount() {
        return sceneNameLabels.length;
    }

    public void refresh() {
        applySnapshotOnEdt(controller.performanceAutomation().statusSnapshot());
    }

    // ------------------------------------------------------------------
    // Card 1 — Sync Energy (MRT3 Glide -> FM9 Morph & Beat-1 Scene)
    // ------------------------------------------------------------------

    private JPanel buildSyncEnergyCard() {
        JPanel card = createCard("SYNC ENERGY (MRT3 GLIDE → FM9 MORPH & BEAT-1 SCENE)");

        JPanel row1 = flowRow();
        styleCheck(syncEnergyCheck);
        syncEnergyCheck.addActionListener(e -> pushEnergyConfigFromUi());

        energyPresetCombo.setFocusable(false);
        energyPresetCombo.setToolTipText("Ambient Bloom (default): wet/spatial only. Dynamic Lead Push: opt-in Drive/Amp + inverse Level trim.");
        energyPresetCombo.addActionListener(e -> pushEnergyConfigFromUi());

        energyIntensitySlider.setOpaque(false);
        energyIntensitySlider.setPreferredSize(new Dimension(96, 22));
        energyIntensitySlider.addChangeListener(e -> {
            energyIntensityLbl.setText(energyIntensitySlider.getValue() + "%");
            if (!syncingUi && !energyIntensitySlider.getValueIsAdjusting()) {
                pushEnergyConfigFromUi();
            }
        });
        energyIntensityLbl.setForeground(ThemeSupport.TEXT_MUTED);
        energyIntensityLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));

        row1.add(syncEnergyCheck);
        row1.add(energyPresetCombo);
        row1.add(mutedLabel("Depth:"));
        row1.add(energyIntensitySlider);
        row1.add(energyIntensityLbl);

        // Live MRT3 Energy meter row
        JPanel row2 = new JPanel(new BorderLayout(8, 0));
        row2.setOpaque(false);
        row2.setAlignmentX(LEFT_ALIGNMENT);
        row2.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        energyMeterBar.setValue(45);
        energyMeterBar.setPreferredSize(new Dimension(180, 14));
        energyMeterBar.setForeground(ThemeSupport.ACCENT_TEAL);
        energyMeterBar.setBackground(ThemeSupport.BG_APP);
        energyRungLbl.setForeground(ThemeSupport.ACCENT_TEAL);
        energyRungLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        row2.add(mutedLabel("MRT3 Glide:"), BorderLayout.WEST);
        row2.add(energyMeterBar, BorderLayout.CENTER);
        row2.add(energyRungLbl, BorderLayout.EAST);

        // Beat-1 Scene Switch + 4-band selectors + 20s Footswitch Hold pill
        JPanel row3 = flowRow();
        styleCheck(beat1SceneCheck);
        beat1SceneCheck.setToolTipText("Quantize FM9 scene changes strictly to Beat 1 (yields 20 s on physical FM9 footswitch stomps)");
        beat1SceneCheck.addActionListener(e -> pushEnergyConfigFromUi());
        row3.add(beat1SceneCheck);

        EnergyBand[] bands = EnergyBand.values();
        for (int i = 0; i < 4; i++) {
            final EnergyBand band = bands[i];
            JComboBox<String> cb = new JComboBox<>(new String[] { "Keep", "S1", "S2", "S3", "S4", "S5", "S6", "S7", "S8" });
            cb.setFocusable(false);
            cb.setFont(cb.getFont().deriveFont(10.5f));
            cb.addActionListener(e -> {
                if (!syncingUi) {
                    int sc = cb.getSelectedIndex(); // 0 = Keep, 1..8 = S1..S8
                    SceneBandMap cur = controller.performanceAutomation().energySync().status().sceneBandMap();
                    controller.performanceAutomation().energySync().setSceneBandMap(cur.withBandScene(band, sc));
                }
            });
            bandSceneCombos[i] = cb;
            row3.add(mutedLabel(band.label() + ":"));
            row3.add(cb);
        }

        footswitchHoldLbl.setForeground(ThemeSupport.ACCENT_AMBER);
        footswitchHoldLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11).deriveFont(10.5f));
        footswitchHoldLbl.setVisible(false);
        resumeHoldBtn.setFocusable(false);
        resumeHoldBtn.setMargin(new Insets(1, 6, 1, 6));
        resumeHoldBtn.setFont(resumeHoldBtn.getFont().deriveFont(Font.BOLD, 10f));
        resumeHoldBtn.setVisible(false);
        resumeHoldBtn.addActionListener(e -> controller.clearFootswitchManualHold());
        row3.add(footswitchHoldLbl);
        row3.add(resumeHoldBtn);

        card.add(row1);
        card.add(row2);
        card.add(row3);
        return card;
    }

    // ------------------------------------------------------------------
    // Card 2 — Phrase & Harmonic Tension FX
    // ------------------------------------------------------------------

    private JPanel buildPhraseAndTensionCard() {
        JPanel card = createCard("PHRASE & HARMONIC TENSION FX");

        JPanel row1 = new JPanel(new BorderLayout(8, 0));
        row1.setOpaque(false);
        row1.setAlignmentX(LEFT_ALIGNMENT);
        styleCheck(phraseFxCheck);
        phraseFxCheck.addActionListener(e -> pushPhraseConfigFromUi());

        liveTelemetryLbl.setOpaque(true);
        liveTelemetryLbl.setBackground(ThemeSupport.BG_APP);
        liveTelemetryLbl.setForeground(ThemeSupport.ACCENT_TEAL);
        liveTelemetryLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11).deriveFont(10.5f));
        liveTelemetryLbl.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(2, 6, 2, 6)));

        row1.add(phraseFxCheck, BorderLayout.WEST);
        row1.add(liveTelemetryLbl, BorderLayout.EAST);

        // Turnaround & Pre-Swell row
        JPanel row2 = flowRow();
        styleCheck(turnaroundCheck);
        turnaroundCheck.addActionListener(e -> pushPhraseConfigFromUi());
        phraseLengthCombo.setFocusable(false);
        phraseLengthCombo.addActionListener(e -> pushPhraseConfigFromUi());

        ButtonGroup sendGroup = new ButtonGroup();
        for (JToggleButton b : List.of(baselineModeBtn, auxSendModeBtn)) {
            b.setFocusable(false);
            b.setMargin(new Insets(1, 6, 1, 6));
            b.setFont(b.getFont().deriveFont(Font.BOLD, 10.5f));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            sendGroup.add(b);
            b.addActionListener(e -> pushPhraseConfigFromUi());
        }
        baselineModeBtn.setSelected(true);
        baselineModeBtn.setToolTipText("Baseline-Relative (Default): swells Mix/Feedback/Time above hardware baseline with zero dry-out");
        auxSendModeBtn.setToolTipText("Console Aux-Send Throw: holds wet Input Gain at idle floor (e.g. 25%) and throws to 100% on turnarounds, snapping closed on Beat 1 for pure tail spillover!");

        auxFloorSpinner.setPreferredSize(new Dimension(56, 22));
        auxFloorSpinner.addChangeListener(e -> {
            if (!syncingUi) {
                pushPhraseConfigFromUi();
            }
        });

        row2.add(turnaroundCheck);
        row2.add(phraseLengthCombo);
        row2.add(baselineModeBtn);
        row2.add(auxSendModeBtn);
        row2.add(mutedLabel("Idle %:"));
        row2.add(auxFloorSpinner);

        // Harmonic Tension row
        JPanel row3 = flowRow();
        styleCheck(tensionCheck);
        tensionCheck.addActionListener(e -> pushPhraseConfigFromUi());
        tensionPresetCombo.setFocusable(false);
        tensionPresetCombo.addActionListener(e -> pushPhraseConfigFromUi());
        row3.add(tensionCheck);
        row3.add(tensionPresetCombo);

        // Type-II Long Arc + Phrase Intensity row
        JPanel row4 = flowRow();
        styleCheck(longArcCheck);
        longArcCheck.setToolTipText("8–32 bar raised-cosine motion on Formant, Filter/Plex/Multitap Hz (skips Musical-Sync Comb/PEQ), Phaser Bias & Diffusion");
        longArcCheck.addActionListener(e -> pushPhraseConfigFromUi());
        longArcBarsCombo.setFocusable(false);
        longArcBarsCombo.setRenderer((list, val, idx, sel, foc) -> {
            JLabel l = new JLabel(val == null ? "" : (val + " bars"));
            l.setOpaque(true);
            l.setBackground(sel ? ThemeSupport.BG_ELEVATED : ThemeSupport.BG_CARD);
            l.setForeground(ThemeSupport.TEXT_PRIMARY);
            l.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
            return l;
        });
        longArcBarsCombo.addActionListener(e -> pushPhraseConfigFromUi());

        phraseIntensitySlider.setOpaque(false);
        phraseIntensitySlider.setPreferredSize(new Dimension(96, 22));
        phraseIntensitySlider.addChangeListener(e -> {
            phraseIntensityLbl.setText(phraseIntensitySlider.getValue() + "%");
            if (!syncingUi && !phraseIntensitySlider.getValueIsAdjusting()) {
                pushPhraseConfigFromUi();
            }
        });
        phraseIntensityLbl.setForeground(ThemeSupport.TEXT_MUTED);
        phraseIntensityLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));

        row4.add(longArcCheck);
        row4.add(longArcBarsCombo);
        row4.add(mutedLabel("Intensity:"));
        row4.add(phraseIntensitySlider);
        row4.add(phraseIntensityLbl);

        card.add(row1);
        card.add(row2);
        card.add(row3);
        card.add(row4);
        return card;
    }

    // ------------------------------------------------------------------
    // Card 3 — FM9 Footswitch Scene Remote (Scenes 1-8 -> Studio)
    // ------------------------------------------------------------------

    private JPanel buildFootswitchRemoteCard() {
        JPanel card = createCard("FM9 FOOTSWITCH SCENE REMOTE (SCENES 1–8 → PRACTICE STUDIO)");

        JPanel top = flowRow();
        styleCheck(footswitchRemoteCheck);
        footswitchRemoteCheck.addActionListener(e -> {
            if (!syncingUi) {
                Fm9PerformanceAutomationConfig cur = controller.performanceAutomation().config();
                controller.performanceAutomation().setConfig(
                        cur.withFootswitchRemoteEnabled(footswitchRemoteCheck.isSelected()));
            }
        });

        autoDetectBtn.setFocusable(false);
        autoDetectBtn.setFont(autoDetectBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        autoDetectBtn.setToolTipText("Infer Comp/Solo Deck + Ladder Rungs from live FM9 scene names (Stem Mix / Ghost / FX Bank stay Keep)");
        autoDetectBtn.addActionListener(e ->
                controller.footswitchRemote().autoDetectFromScenes(controller.rigState().scenes(), false));

        fullRigPresetBtn.setFocusable(false);
        fullRigPresetBtn.setFont(fullRigPresetBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        fullRigPresetBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        fullRigPresetBtn.setToolTipText("1-click Full Rig: Comp → Chords + Keys Only + Triad Comping Bank | Solo → Fretboard + Gtr+Keys + Melodic Lead Bank");
        fullRigPresetBtn.addActionListener(e ->
                controller.footswitchRemote().autoDetectFromScenes(controller.rigState().scenes(), true));

        panicBtn.setFocusable(false);
        panicBtn.setFont(panicBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        panicBtn.setForeground(ThemeSupport.ACCENT_AMBER);
        panicBtn.setToolTipText("Immediately disable Sync Energy & Phrase/Tension FX and restore exact FM9 hardware baselines");
        panicBtn.addActionListener(e -> controller.performanceAutomation().panicDisableAll());

        top.add(footswitchRemoteCheck);
        top.add(autoDetectBtn);
        top.add(fullRigPresetBtn);
        top.add(panicBtn);

        JPanel statusRow = new JPanel(new BorderLayout());
        statusRow.setOpaque(false);
        statusRow.setAlignmentX(LEFT_ALIGNMENT);
        statusRow.setBorder(BorderFactory.createEmptyBorder(2, 2, 4, 2));
        footswitchSummaryLbl.setForeground(ThemeSupport.ACCENT_TEAL);
        footswitchSummaryLbl.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11).deriveFont(10.5f));
        statusRow.add(footswitchSummaryLbl, BorderLayout.WEST);

        // Compact 8-row Scene mapping grid
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        grid.setAlignmentX(LEFT_ALIGNMENT);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 3, 2, 3);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy = 0;

        String[] headers = { "FM9 Scene", "Deck", "MRT3 Ladder", "Stem Mix", "Ghost", "FX Role Bank" };
        double[] weights = { 0.24, 0.16, 0.13, 0.15, 0.10, 0.22 };
        for (int col = 0; col < headers.length; col++) {
            c.gridx = col;
            c.weightx = weights[col];
            JLabel h = new JLabel(headers[col]);
            h.setForeground(ThemeSupport.TEXT_MUTED);
            h.setFont(h.getFont().deriveFont(Font.BOLD, 10f));
            grid.add(h, c);
        }

        for (int i = 0; i < 8; i++) {
            final int sceneNum = i + 1;
            c.gridy = i + 1;

            JLabel nameLbl = new JLabel("S" + sceneNum + ": Scene " + sceneNum);
            nameLbl.setForeground(ThemeSupport.TEXT_PRIMARY);
            nameLbl.setFont(nameLbl.getFont().deriveFont(Font.BOLD, 10.5f));
            sceneNameLabels[i] = nameLbl;

            JComboBox<DeckAction> deckCb = new JComboBox<>(DeckAction.values());
            deckCb.setFocusable(false);
            deckCb.setFont(deckCb.getFont().deriveFont(10f));
            deckCb.addActionListener(e -> pushSceneRowBinding(sceneNum));
            sceneDeckCombos[i] = deckCb;

            JComboBox<String> ladderCb = new JComboBox<>(LADDER_RUNG_LABELS);
            ladderCb.setFocusable(false);
            ladderCb.setFont(ladderCb.getFont().deriveFont(10f));
            ladderCb.addActionListener(e -> pushSceneRowBinding(sceneNum));
            sceneLadderCombos[i] = ladderCb;

            JComboBox<StemMixAction> stemCb = new JComboBox<>(StemMixAction.values());
            stemCb.setFocusable(false);
            stemCb.setFont(stemCb.getFont().deriveFont(10f));
            stemCb.addActionListener(e -> pushSceneRowBinding(sceneNum));
            sceneStemCombos[i] = stemCb;

            JComboBox<GhostAnchorAction> ghostCb = new JComboBox<>(GhostAnchorAction.values());
            ghostCb.setFocusable(false);
            ghostCb.setFont(ghostCb.getFont().deriveFont(10f));
            ghostCb.addActionListener(e -> pushSceneRowBinding(sceneNum));
            sceneGhostCombos[i] = ghostCb;

            JComboBox<BankChoice> bankCb = new JComboBox<>(bankChoices.toArray(new BankChoice[0]));
            bankCb.setFocusable(false);
            bankCb.setFont(bankCb.getFont().deriveFont(10f));
            bankCb.addActionListener(e -> pushSceneRowBinding(sceneNum));
            sceneBankCombos[i] = bankCb;

            c.gridx = 0; c.weightx = weights[0]; grid.add(nameLbl, c);
            c.gridx = 1; c.weightx = weights[1]; grid.add(deckCb, c);
            c.gridx = 2; c.weightx = weights[2]; grid.add(ladderCb, c);
            c.gridx = 3; c.weightx = weights[3]; grid.add(stemCb, c);
            c.gridx = 4; c.weightx = weights[4]; grid.add(ghostCb, c);
            c.gridx = 5; c.weightx = weights[5]; grid.add(bankCb, c);
        }

        card.add(top);
        card.add(statusRow);
        card.add(grid);
        return card;
    }

    // ------------------------------------------------------------------
    // UI <-> Controller Sync
    // ------------------------------------------------------------------

    private void pushEnergyConfigFromUi() {
        if (syncingUi) {
            return;
        }
        Fm9PerformanceAutomationConfig cur = controller.performanceAutomation().config();
        EnergyMorphPreset preset = (EnergyMorphPreset) energyPresetCombo.getSelectedItem();
        controller.performanceAutomation().setConfig(cur.withSyncEnergy(
                syncEnergyCheck.isSelected(),
                preset == null ? EnergyMorphPreset.AMBIENT_BLOOM : preset,
                energyIntensitySlider.getValue(),
                beat1SceneCheck.isSelected()
        ));
    }

    private void pushPhraseConfigFromUi() {
        if (syncingUi) {
            return;
        }
        Fm9PerformanceAutomationConfig cur = controller.performanceAutomation().config();
        PhraseLengthMode len = (PhraseLengthMode) phraseLengthCombo.getSelectedItem();
        TensionPreset tp = (TensionPreset) tensionPresetCombo.getSelectedItem();
        Integer arcBars = (Integer) longArcBarsCombo.getSelectedItem();
        TurnaroundSendMode mode = auxSendModeBtn.isSelected()
                ? TurnaroundSendMode.AUX_SEND_THROW
                : TurnaroundSendMode.BASELINE_RELATIVE;
        int floor = ((Number) auxFloorSpinner.getValue()).intValue();
        controller.performanceAutomation().setConfig(cur.withPhraseFx(
                phraseFxCheck.isSelected(),
                turnaroundCheck.isSelected(),
                mode,
                floor,
                len == null ? PhraseLengthMode.EIGHT_BARS : len,
                tensionCheck.isSelected(),
                tp == null ? TensionPreset.AMBIENT_JAM : tp,
                longArcCheck.isSelected(),
                arcBars == null ? 16 : arcBars,
                phraseIntensitySlider.getValue()
        ));
    }

    private void pushSceneRowBinding(int sceneNum) {
        if (syncingUi) {
            return;
        }
        int i = sceneNum - 1;
        DeckAction deck = (DeckAction) sceneDeckCombos[i].getSelectedItem();
        int ladderIdx = Math.clamp(sceneLadderCombos[i].getSelectedIndex(), 0, LADDER_RUNG_CHOICES.length - 1);
        StemMixAction stem = (StemMixAction) sceneStemCombos[i].getSelectedItem();
        GhostAnchorAction ghost = (GhostAnchorAction) sceneGhostCombos[i].getSelectedItem();
        BankChoice bank = (BankChoice) sceneBankCombos[i].getSelectedItem();

        controller.footswitchRemote().updateSceneBinding(new SceneBinding(
                sceneNum,
                deck == null ? DeckAction.KEEP : deck,
                LADDER_RUNG_CHOICES[ladderIdx],
                ghost == null ? GhostAnchorAction.KEEP : ghost,
                stem == null ? StemMixAction.KEEP : stem,
                bank == null ? "" : bank.id()
        ));
    }

    private void applySnapshotOnEdt(AutomationStatusSnapshot snap) {
        if (snap == null) {
            return;
        }
        syncingUi = true;
        try {
            Fm9PerformanceAutomationConfig cfg = snap.config();

            // Card 1 — Sync Energy
            syncEnergyCheck.setSelected(cfg.syncEnergyEnabled());
            energyPresetCombo.setSelectedItem(cfg.energyMorphPreset());
            energyIntensitySlider.setValue(cfg.energyIntensityPct());
            energyIntensityLbl.setText(cfg.energyIntensityPct() + "%");
            beat1SceneCheck.setSelected(cfg.energyBeat1SceneEnabled());

            int pct = (int) Math.round(snap.energyStatus().smoothedEnergy() * 100.0);
            energyMeterBar.setValue(Math.clamp(pct, 0, 100));
            String rung = snap.energyStatus().activeRungLabel().isBlank()
                    ? snap.energyStatus().activeBand().label()
                    : snap.energyStatus().activeRungLabel();
            String pend = snap.energyStatus().pendingBeat1Scene() > 0
                    ? (" → S" + snap.energyStatus().pendingBeat1Scene() + " @B1")
                    : "";
            energyRungLbl.setText(rung + " · " + pct + "%" + pend);

            SceneBandMap bmap = snap.energyStatus().sceneBandMap();
            EnergyBand[] bands = EnergyBand.values();
            for (int i = 0; i < 4; i++) {
                bandSceneCombos[i].setSelectedIndex(bmap.sceneFor(bands[i]));
                bandSceneCombos[i].setEnabled(cfg.syncEnergyEnabled() && cfg.energyBeat1SceneEnabled());
            }

            double holdSec = snap.energyStatus().footswitchHoldRemainingSec();
            boolean holding = holdSec > 0.1;
            footswitchHoldLbl.setVisible(holding);
            resumeHoldBtn.setVisible(holding);
            if (holding) {
                footswitchHoldLbl.setText(String.format(Locale.ROOT, "Footswitch Hold (%.0fs)", Math.ceil(holdSec)));
            }

            // Card 2 — Phrase & Tension FX
            phraseFxCheck.setSelected(cfg.phraseFxEnabled());
            liveTelemetryLbl.setText(snap.phraseStatus().telemetrySummary());
            turnaroundCheck.setSelected(cfg.turnaroundBloomEnabled());
            phraseLengthCombo.setSelectedItem(cfg.phraseLengthMode());
            boolean auxThrow = cfg.turnaroundSendMode() == TurnaroundSendMode.AUX_SEND_THROW;
            auxSendModeBtn.setSelected(auxThrow);
            baselineModeBtn.setSelected(!auxThrow);
            auxFloorSpinner.setValue(cfg.auxSendIdleFloorPct());
            auxFloorSpinner.setEnabled(auxThrow && cfg.phraseFxEnabled() && cfg.turnaroundBloomEnabled());
            tensionCheck.setSelected(cfg.harmonicTensionEnabled());
            tensionPresetCombo.setSelectedItem(cfg.harmonicTensionPreset());
            longArcCheck.setSelected(cfg.longArcEnabled());
            longArcBarsCombo.setSelectedItem(cfg.longArcBars());
            phraseIntensitySlider.setValue(cfg.phraseIntensityPct());
            phraseIntensityLbl.setText(cfg.phraseIntensityPct() + "%");

            // Card 3 — Footswitch Scene Remote
            footswitchRemoteCheck.setSelected(cfg.footswitchRemoteEnabled());
            footswitchSummaryLbl.setText(snap.footswitchLastSummary());

            List<Fm9SceneInfo> liveScenes = controller.rigState().scenes();
            Fm9SceneRemoteConfig remoteCfg = controller.footswitchRemote().config();
            int activeScene = controller.rigState().activeScene();
            for (int i = 0; i < 8; i++) {
                int scNum = i + 1;
                String sName = "Scene " + scNum;
                if (liveScenes != null) {
                    for (Fm9SceneInfo info : liveScenes) {
                        if (info.number() == scNum && !info.name().isBlank()) {
                            sName = info.name();
                            break;
                        }
                    }
                }
                sceneNameLabels[i].setText("S" + scNum + ": " + trimEllipsis(sName, 16));
                sceneNameLabels[i].setForeground(scNum == activeScene
                        ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_PRIMARY);

                SceneBinding b = remoteCfg.bindingForScene(scNum);
                sceneDeckCombos[i].setSelectedItem(b.deckAction());
                sceneLadderCombos[i].setSelectedIndex(ladderChoiceIndex(b.ladderRungSpec()));
                sceneStemCombos[i].setSelectedItem(b.stemMixAction());
                sceneGhostCombos[i].setSelectedItem(b.ghostAnchorAction());
                sceneBankCombos[i].setSelectedIndex(bankChoiceIndex(b.fxRoleBankId()));
            }
        } finally {
            syncingUi = false;
        }
    }

    private int ladderChoiceIndex(String spec) {
        if (spec == null || spec.isBlank()) {
            return 0;
        }
        for (int i = 1; i < LADDER_RUNG_CHOICES.length; i++) {
            if (LADDER_RUNG_CHOICES[i].equalsIgnoreCase(spec.strip())) {
                return i;
            }
        }
        return 0;
    }

    private int bankChoiceIndex(String bankId) {
        if (bankId == null || bankId.isBlank()) {
            return 0;
        }
        for (int i = 1; i < bankChoices.size(); i++) {
            if (bankChoices.get(i).id().equalsIgnoreCase(bankId.strip())) {
                return i;
            }
        }
        return 0;
    }

    private static List<BankChoice> buildBankChoices() {
        List<BankChoice> list = new ArrayList<>();
        list.add(new BankChoice("", "Keep"));
        for (Fm9FxPerformanceBank b : Fm9BuiltinFxProfiles.builtinBanks()) {
            list.add(new BankChoice(b.id(), b.name()));
        }
        return List.copyOf(list);
    }

    private static JPanel createCard(String title) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(7, 9, 7, 9)));

        JLabel hdr = new JLabel(title);
        hdr.setForeground(ThemeSupport.TEXT_MUTED);
        hdr.setFont(hdr.getFont().deriveFont(Font.BOLD, 10.5f));
        hdr.setAlignmentX(LEFT_ALIGNMENT);
        hdr.setBorder(BorderFactory.createEmptyBorder(0, 0, 5, 0));
        card.add(hdr);
        return card;
    }

    private static JPanel flowRow() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        p.setOpaque(false);
        p.setAlignmentX(LEFT_ALIGNMENT);
        return p;
    }

    /** Scrollable container locked to viewport width so BoxLayout cards never overflow horizontally. */
    private static final class ViewportWidthPanel extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(32, visibleRect.height - 24);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private static void styleCheck(JCheckBox cb) {
        cb.setOpaque(false);
        cb.setFocusable(false);
        cb.setForeground(ThemeSupport.TEXT_PRIMARY);
        cb.setFont(cb.getFont().deriveFont(Font.BOLD, 11f));
    }

    private static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(ThemeSupport.TEXT_MUTED);
        l.setFont(l.getFont().deriveFont(10.5f));
        return l;
    }

    private static String trimEllipsis(String s, int max) {
        if (s == null || s.length() <= max) {
            return s == null ? "" : s;
        }
        return s.substring(0, max - 1) + "…";
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<String>[] createSceneComboArray(int n) {
        return new JComboBox[n];
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<DeckAction>[] createDeckComboArray() {
        return new JComboBox[8];
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<StemMixAction>[] createStemComboArray() {
        return new JComboBox[8];
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<GhostAnchorAction>[] createGhostComboArray() {
        return new JComboBox[8];
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<BankChoice>[] createBankComboArray() {
        return new JComboBox[8];
    }

    @Override
    public void close() {
        controller.performanceAutomation().removeStatusListener(statusListener);
    }
}
