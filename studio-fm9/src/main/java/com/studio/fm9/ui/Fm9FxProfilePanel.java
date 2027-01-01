package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.fx.Fm9FxProfile;
import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.fx.Fm9FxProfileRouter;
import com.studio.fm9.fx.Fm9FxProfileRouter.SwitchTier;
import com.studio.fm9.fx.Fm9FxProfileRouter.TierMatch;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankPreview;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankTier;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalSyncConductor.BlockSyncStatus;
import com.studio.fm9.sync.Fm9MusicalSyncConductor.SyncStatusSnapshot;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.PitchSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.Register;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.ResonatorSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.SynthSyncMode;

/**
 * Tab 5 3rd lower-left sub-tab ({@code Sync FX Profiles}) mounted beside
 * {@link Fm9BlockInspectorPanel} and {@link Fm9GainLevelingPanel}:
 * <ul>
 *   <li>Zero-LLM programmable FX profile library (11 factory + user {@code .fx.json}) with live
 *       Tier badges ({@code ⚡ Ch A} / {@code ● Ready} / {@code + Install}), 1-click {@code Load Sync Bank ▾},
 *       and {@code + Save Live Block} capture.</li>
 *   <li>Dynamic 3–5 live {@link MacroKnobSpec} sliders/combos for sculpting &amp; saving custom profiles.</li>
 *   <li>Per-engine Live Musical Sync matrix ({@code PITCH}, {@code RESONATOR}, {@code SYNTH}) + interactive
 *       manual Key/Mode &amp; chord-progression test strip.</li>
 * </ul>
 */
public final class Fm9FxProfilePanel extends JPanel implements AutoCloseable {

    private static final Color CARD_INNER_BG = new Color(22, 28, 38);
    private static final Color COL_BLUE = new Color(56, 189, 248);

    private final Fm9WorkbenchController controller;
    private final java.util.function.Consumer<SyncStatusSnapshot> syncListener;

    // Header
    private final JCheckBox auditionSwapCheck = new JCheckBox("Swap FX", true);
    private final JCheckBox stageDiffCheck = new JCheckBox("Stage Diff", false);
    private final JButton saveLiveBlockBtn = new JButton("+ Save Block");
    private final JButton loadBankBtn = new JButton("Bank ▾");

    // Filter + Profile Library
    private String activeCategoryFilter = "ALL";
    private final JPanel profileRowsPanel = new JPanel();
    private final JButton pinSlotBtn = new JButton("Pin ▾");
    private final JButton cloneProfileBtn = new JButton("Clone");
    private final JButton deleteProfileBtn = new JButton("Delete");

    // Live Macro Controls
    private final JLabel macroHeaderLabel = new JLabel("LIVE MACROS");
    private final JButton activeBypassBtn = new JButton("Live");
    private final JPanel macroControlsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
    private final JPanel intervalPillsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
    private final JButton saveMacroBtn = new JButton("Save Profile");

    // Per-Engine Sync Matrix
    private final JLabel pitchStatusLbl = new JLabel("Not on grid");
    private final JComboBox<PitchSyncMode> pitchModeCombo = new JComboBox<>(PitchSyncMode.values());
    private final JButton pitchBypassBtn = new JButton("Engage");

    private final JLabel resoStatusLbl = new JLabel("Not on grid");
    private final JComboBox<ResonatorSyncMode> resoModeCombo = new JComboBox<>(ResonatorSyncMode.values());
    private final JComboBox<Register> resoRegCombo = new JComboBox<>(Register.values());
    private final JCheckBox resoSkipShortCheck = new JCheckBox("Skip <2b", true);
    private final JButton resoBypassBtn = new JButton("Engage");

    private final JLabel synthStatusLbl = new JLabel("Not on grid");
    private final JComboBox<SynthSyncMode> synthModeCombo = new JComboBox<>(SynthSyncMode.values());
    private final JComboBox<Register> synthRegCombo = new JComboBox<>(Register.values());
    private final JButton synthBypassBtn = new JButton("Engage");

    private final JLabel multitapStatusLbl = new JLabel("Not on grid");
    private final JComboBox<ResonatorSyncMode> multitapModeCombo = new JComboBox<>(ResonatorSyncMode.values());
    private final JButton multitapBypassBtn = new JButton("Engage");

    private final JLabel auxStatusLbl = new JLabel("No Comb / Ring / PEQ active");
    private final JComboBox<ResonatorSyncMode> auxModeCombo = new JComboBox<>(ResonatorSyncMode.values());
    private final JButton auxBypassBtn = new JButton("Engage");
    private String activeAuxFamily = "";

    // Manual Key/Chord Test Strip
    private final JComboBox<String> manualKeyCombo = new JComboBox<>(
            Fm9MusicalMath.allPitchKeyLabels().toArray(new String[0]));
    private final JComboBox<String> manualScaleCombo = new JComboBox<>(
            Fm9MusicalMath.allMusicalScaleOptions().toArray(new String[0]));
    private final JButton applyManualKeyBtn = new JButton("Lock Key");
    private final JButton followTrackBtn = new JButton("Follow Track");
    private final JLabel contextSummaryLabel = new JLabel("Track: —");

    private boolean syncingUi = false;
    private String lastMacroRenderedProfileKey = "";
    private String lastProfileRowsSignature = "";

    public Fm9FxProfilePanel(Fm9WorkbenchController controller) {
        super(new BorderLayout(0, 6));
        this.controller = Objects.requireNonNull(controller, "controller");

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());

        add(buildHeader(), BorderLayout.NORTH);

        JPanel stack = new JPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setOpaque(false);
        stack.add(buildLibraryCard());
        stack.add(Box.createVerticalStrut(6));
        stack.add(buildMacrosCard());
        stack.add(Box.createVerticalStrut(6));
        stack.add(buildSyncMatrixCard());

        JScrollPane scroll = new JScrollPane(stack);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(14);
        add(scroll, BorderLayout.CENTER);

        wireSyncMatrixControls();

        this.syncListener = snap -> SwingUtilities.invokeLater(() -> updateSyncStatus(snap));
        controller.musicalSync().addSyncListener(syncListener);

        refresh();
    }

    private JPanel buildHeader() {
        JPanel hdr = new JPanel(new BorderLayout(6, 0));
        hdr.setOpaque(false);

        JLabel title = new JLabel("SYNC FX PROFILES");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 11.5f));
        title.setForeground(ThemeSupport.TEXT_PRIMARY);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);

        auditionSwapCheck.setOpaque(false);
        auditionSwapCheck.setForeground(ThemeSupport.ACCENT_TEAL);
        auditionSwapCheck.setFont(auditionSwapCheck.getFont().deriveFont(Font.BOLD, 10.5f));
        auditionSwapCheck.setToolTipText(
                "Auto-swap: clicking a new profile cleans up the previously auditioned block (never deletes original preset blocks). Uncheck to Stack multiple FX.");
        auditionSwapCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setAuditionSwapMode(auditionSwapCheck.isSelected());
            }
        });

        stageDiffCheck.setOpaque(false);
        stageDiffCheck.setForeground(ThemeSupport.TEXT_MUTED);
        stageDiffCheck.setFont(stageDiffCheck.getFont().deriveFont(Font.PLAIN, 10.5f));
        stageDiffCheck.setToolTipText("When checked (or Shift+Click), stage profile changes in Diff Overlay before sending");

        loadBankBtn.setFocusable(false);
        loadBankBtn.setFont(loadBankBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        loadBankBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        loadBankBtn.setMargin(new Insets(2, 7, 2, 7));
        loadBankBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        loadBankBtn.setToolTipText("Switch Tab 1 Strip Role Bank (Sync Key / Lead / Comping) or pre-stage Channels A–D");
        loadBankBtn.addActionListener(e -> openLoadBankMenu());

        saveLiveBlockBtn.setFocusable(false);
        saveLiveBlockBtn.setFont(saveLiveBlockBtn.getFont().deriveFont(Font.PLAIN, 10.5f));
        saveLiveBlockBtn.setMargin(new Insets(2, 7, 2, 7));
        saveLiveBlockBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        saveLiveBlockBtn.setToolTipText("Capture the currently selected live FM9 block into a reusable .fx.json profile (zero LLM)");
        saveLiveBlockBtn.addActionListener(e -> onSaveLiveBlock());

        right.add(auditionSwapCheck);
        right.add(stageDiffCheck);
        right.add(saveLiveBlockBtn);
        right.add(loadBankBtn);

        hdr.add(title, BorderLayout.WEST);
        hdr.add(right, BorderLayout.EAST);
        return hdr;
    }

    private JPanel buildLibraryCard() {
        JPanel card = createSectionCard("PROGRAMMABLE FX PROFILES (ZERO-LLM · CLICK TO AUDITION · SHIFT+CLICK = DIFF)");
        JPanel body = new JPanel(new BorderLayout(0, 4));
        body.setOpaque(false);

        JPanel filterBar = new JPanel(new BorderLayout(4, 0));
        filterBar.setOpaque(false);

        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        pills.setOpaque(false);
        ButtonGroup bg = new ButtonGroup();
        List<String[]> cats = List.of(
                new String[] { "ALL", "All" },
                new String[] { "LEAD", "Lead" },
                new String[] { "COMPING", "Comping" },
                new String[] { "MULTITAP", "Multitap" },
                new String[] { "SYNC_KEY", "Sync Key" },
                new String[] { "MIX", "Mix / HP" }
        );
        for (String[] c : cats) {
            JToggleButton tb = new JToggleButton(c[1], "ALL".equals(c[0]));
            tb.setFocusable(false);
            tb.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
            tb.setMargin(new Insets(1, 6, 1, 6));
            tb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            tb.addActionListener(e -> {
                activeCategoryFilter = c[0];
                rebuildProfileRows();
            });
            bg.add(tb);
            pills.add(tb);
        }

        JPanel crud = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        crud.setOpaque(false);
        pinSlotBtn.setFocusable(false);
        pinSlotBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        pinSlotBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        pinSlotBtn.setMargin(new Insets(1, 6, 1, 6));
        pinSlotBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pinSlotBtn.setToolTipText("Pin the selected FX profile to Tab 1 Performance Strip Slot 1–4");
        pinSlotBtn.addActionListener(e -> openPinSlotMenu());

        cloneProfileBtn.setFocusable(false);
        cloneProfileBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        cloneProfileBtn.setMargin(new Insets(1, 6, 1, 6));
        cloneProfileBtn.addActionListener(e -> onCloneActiveProfile());

        deleteProfileBtn.setFocusable(false);
        deleteProfileBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        deleteProfileBtn.setMargin(new Insets(1, 6, 1, 6));
        deleteProfileBtn.addActionListener(e -> onDeleteActiveProfile());

        crud.add(pinSlotBtn);
        crud.add(cloneProfileBtn);
        crud.add(deleteProfileBtn);

        filterBar.add(pills, BorderLayout.WEST);
        filterBar.add(crud, BorderLayout.EAST);

        profileRowsPanel.setLayout(new BoxLayout(profileRowsPanel, BoxLayout.Y_AXIS));
        profileRowsPanel.setOpaque(false);

        JScrollPane listScroll = new JScrollPane(profileRowsPanel);
        listScroll.setOpaque(false);
        listScroll.getViewport().setOpaque(false);
        listScroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1));
        listScroll.setPreferredSize(new Dimension(420, 132));
        listScroll.getVerticalScrollBar().setUnitIncrement(12);

        body.add(filterBar, BorderLayout.NORTH);
        body.add(listScroll, BorderLayout.CENTER);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildMacrosCard() {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setBackground(CARD_INNER_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel hdr = new JPanel(new BorderLayout(6, 0));
        hdr.setOpaque(false);
        macroHeaderLabel.setFont(macroHeaderLabel.getFont().deriveFont(Font.BOLD, 10f));
        macroHeaderLabel.setForeground(ThemeSupport.TEXT_MUTED);

        JPanel hdrRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        hdrRight.setOpaque(false);

        activeBypassBtn.setFocusable(false);
        activeBypassBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        activeBypassBtn.setMargin(new Insets(1, 6, 1, 6));
        activeBypassBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        activeBypassBtn.setToolTipText("Toggle bypass on this profile's live hardware block");
        activeBypassBtn.addActionListener(e -> controller.toggleActiveProfileBypassAsync());
        activeBypassBtn.setVisible(false);

        saveMacroBtn.setFocusable(false);
        saveMacroBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        saveMacroBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        saveMacroBtn.setMargin(new Insets(1, 6, 1, 6));
        saveMacroBtn.setToolTipText("Persist live hardware tweaks back to this user profile (or clone built-in)");
        saveMacroBtn.addActionListener(e -> onSaveMacroTweaks());

        hdrRight.add(activeBypassBtn);
        hdrRight.add(saveMacroBtn);

        hdr.add(macroHeaderLabel, BorderLayout.WEST);
        hdr.add(hdrRight, BorderLayout.EAST);

        macroControlsPanel.setOpaque(false);
        intervalPillsPanel.setOpaque(false);
        intervalPillsPanel.setVisible(false);

        JPanel center = new JPanel();
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        center.setOpaque(false);
        macroControlsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        intervalPillsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        center.add(macroControlsPanel);
        center.add(intervalPillsPanel);

        card.add(hdr, BorderLayout.NORTH);
        card.add(center, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildSyncMatrixCard() {
        JPanel card = createSectionCard("LIVE MUSICAL SYNC ENGINE MATRIX & MANUAL AUDITION TRIGGER");
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        body.add(buildEngineRow("PITCH", pitchModeCombo, null, null, pitchStatusLbl, pitchBypassBtn));
        body.add(Box.createVerticalStrut(3));
        body.add(buildEngineRow("RESO ", resoModeCombo, resoRegCombo, resoSkipShortCheck, resoStatusLbl, resoBypassBtn));
        body.add(Box.createVerticalStrut(3));
        body.add(buildEngineRow("SYNTH", synthModeCombo, synthRegCombo, null, synthStatusLbl, synthBypassBtn));
        body.add(Box.createVerticalStrut(3));
        body.add(buildEngineRow("MULTI", multitapModeCombo, null, null, multitapStatusLbl, multitapBypassBtn));
        body.add(Box.createVerticalStrut(3));
        body.add(buildEngineRow("AUX  ", auxModeCombo, null, null, auxStatusLbl, auxBypassBtn));
        body.add(Box.createVerticalStrut(6));

        // Manual key / chord audition strip
        JPanel manualRow1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1));
        manualRow1.setOpaque(false);
        manualRow1.setAlignmentX(Component.LEFT_ALIGNMENT);

        contextSummaryLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11).deriveFont(10.5f));
        contextSummaryLabel.setForeground(ThemeSupport.ACCENT_TEAL);

        manualKeyCombo.setFocusable(false);
        manualKeyCombo.setSelectedItem("E");
        manualKeyCombo.setFont(manualKeyCombo.getFont().deriveFont(Font.BOLD, 10.5f));
        manualScaleCombo.setFocusable(false);
        manualScaleCombo.setSelectedItem("DORIAN");
        manualScaleCombo.setFont(manualScaleCombo.getFont().deriveFont(Font.PLAIN, 10.5f));

        applyManualKeyBtn.setFocusable(false);
        applyManualKeyBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        applyManualKeyBtn.setMargin(new Insets(1, 6, 1, 6));
        applyManualKeyBtn.addActionListener(e -> {
            String k = (String) manualKeyCombo.getSelectedItem();
            String s = (String) manualScaleCombo.getSelectedItem();
            controller.musicalSync().setManualOverride(k, s, null, true);
        });

        followTrackBtn.setFocusable(false);
        followTrackBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        followTrackBtn.setMargin(new Insets(1, 6, 1, 6));
        followTrackBtn.addActionListener(e -> controller.musicalSync().clearManualOverride(true));

        manualRow1.add(contextSummaryLabel);
        manualRow1.add(manualKeyCombo);
        manualRow1.add(manualScaleCombo);
        manualRow1.add(applyManualKeyBtn);
        manualRow1.add(followTrackBtn);

        JPanel manualRow2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1));
        manualRow2.setOpaque(false);
        manualRow2.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel trigLbl = new JLabel("Test Chord:");
        trigLbl.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        trigLbl.setForeground(ThemeSupport.TEXT_MUTED);
        manualRow2.add(trigLbl);

        record ChordTestSpec(String label, int semitoneOffset, ChordQualityKind quality) {
        }
        List<ChordTestSpec> testChords = List.of(
                new ChordTestSpec("I", 0, ChordQualityKind.MAJ7),
                new ChordTestSpec("i7", 0, ChordQualityKind.MIN7),
                new ChordTestSpec("IV", 5, ChordQualityKind.MAJOR),
                new ChordTestSpec("V7", 7, ChordQualityKind.DOM7),
                new ChordTestSpec("vi", 9, ChordQualityKind.MIN7),
                new ChordTestSpec("bVII", 10, ChordQualityKind.MAJOR)
        );
        for (ChordTestSpec tc : testChords) {
            JButton b = new JButton(tc.label());
            b.setFocusable(false);
            b.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
            b.setMargin(new Insets(1, 6, 1, 6));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.addActionListener(e -> {
                ParsedKeyMode km = controller.musicalSync().activeKeyMode();
                int tonicSemi = km != null
                        ? km.tonicSemitoneFromC()
                        : Fm9MusicalMath.parsePitchClassFromC((String) manualKeyCombo.getSelectedItem());
                if (tonicSemi < 0) {
                    tonicSemi = 4; // E default
                }
                int root = Math.floorMod(tonicSemi + tc.semitoneOffset(), 12);
                ActiveChord chord = ActiveChord.of(root, "", tc.quality(), "", null, null, 0, 0, 4.0);
                controller.musicalSync().triggerAuditionChord(chord);
            });
            manualRow2.add(b);
        }

        body.add(manualRow1);
        body.add(manualRow2);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildEngineRow(
            String label,
            JComboBox<?> modeCombo,
            JComboBox<Register> regCombo,
            JCheckBox extraCheck,
            JLabel statusLbl,
            JButton bypassBtn
    ) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel name = new JLabel(label);
        name.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11).deriveFont(10.5f));
        name.setForeground(ThemeSupport.TEXT_PRIMARY);
        name.setPreferredSize(new Dimension(42, 20));

        modeCombo.setFocusable(false);
        modeCombo.setFont(modeCombo.getFont().deriveFont(Font.PLAIN, 10.5f));

        row.add(name);
        row.add(modeCombo);
        if (regCombo != null) {
            regCombo.setFocusable(false);
            regCombo.setFont(regCombo.getFont().deriveFont(Font.PLAIN, 10f));
            row.add(regCombo);
        }
        if (extraCheck != null) {
            extraCheck.setOpaque(false);
            extraCheck.setForeground(ThemeSupport.TEXT_MUTED);
            extraCheck.setFont(extraCheck.getFont().deriveFont(Font.PLAIN, 10f));
            extraCheck.setToolTipText("Ignore rapid passing chords shorter than 2 beats on Resonator");
            row.add(extraCheck);
        }

        bypassBtn.setFocusable(false);
        bypassBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        bypassBtn.setMargin(new Insets(1, 5, 1, 5));
        bypassBtn.setVisible(false);
        row.add(bypassBtn);

        statusLbl.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
        statusLbl.setForeground(ThemeSupport.TEXT_MUTED);
        row.add(statusLbl);
        return row;
    }

    private void wireSyncMatrixControls() {
        pitchModeCombo.addActionListener(e -> {
            if (!syncingUi && pitchModeCombo.getSelectedItem() instanceof PitchSyncMode m) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withPitchMode(m));
            }
        });
        resoModeCombo.addActionListener(e -> {
            if (!syncingUi && resoModeCombo.getSelectedItem() instanceof ResonatorSyncMode m) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withResonatorMode(m));
            }
        });
        resoRegCombo.addActionListener(e -> {
            if (!syncingUi && resoRegCombo.getSelectedItem() instanceof Register r) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withResonatorRegister(r));
            }
        });
        resoSkipShortCheck.addActionListener(e -> {
            if (!syncingUi) {
                controller.setMusicalSyncConfig(
                        controller.musicalSync().config().withResonatorSkipShortChords(resoSkipShortCheck.isSelected()));
            }
        });
        synthModeCombo.addActionListener(e -> {
            if (!syncingUi && synthModeCombo.getSelectedItem() instanceof SynthSyncMode m) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withSynthMode(m));
            }
        });
        synthRegCombo.addActionListener(e -> {
            if (!syncingUi && synthRegCombo.getSelectedItem() instanceof Register r) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withSynthRegister(r));
            }
        });
        multitapModeCombo.addActionListener(e -> {
            if (!syncingUi && multitapModeCombo.getSelectedItem() instanceof ResonatorSyncMode m) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withMultitapMode(m));
            }
        });
        auxModeCombo.addActionListener(e -> {
            if (!syncingUi && auxModeCombo.getSelectedItem() instanceof ResonatorSyncMode m) {
                controller.setMusicalSyncConfig(controller.musicalSync().config().withAuxMode(m));
            }
        });

        pitchBypassBtn.addActionListener(e -> toggleLiveFamilyBypass("PITCH"));
        resoBypassBtn.addActionListener(e -> toggleLiveFamilyBypass("RESONATOR"));
        synthBypassBtn.addActionListener(e -> toggleLiveFamilyBypass("SYNTH"));
        multitapBypassBtn.addActionListener(e -> toggleLiveFamilyBypass("MULTITAP"));
        auxBypassBtn.addActionListener(e -> {
            if (!activeAuxFamily.isBlank()) {
                toggleLiveFamilyBypass(activeAuxFamily);
            }
        });
    }

    private void toggleLiveFamilyBypass(String family) {
        Fm9FxProfileRouter.findLiveBlock(controller.fullSnapshot(), family, 1)
                .ifPresent(b -> controller.toggleBypassAsync(b.family(), b.instance(), !b.bypassed()));
    }

    private void openLoadBankMenu() {
        JPopupMenu menu = new JPopupMenu();

        Fm9FxPerformanceBank curBank = controller.activeBank();
        String curId = curBank != null ? curBank.id() : "";
        for (Fm9FxPerformanceBank bank : Fm9BuiltinFxProfiles.builtinBanks()) {
            StringBuilder slotsDesc = new StringBuilder();
            for (BankSlotBinding sb : bank.slots()) {
                if (slotsDesc.length() > 0) {
                    slotsDesc.append(" | ");
                }
                slotsDesc.append(sb.shortLabel());
            }
            String prefix = bank.id().equals(curId) ? "✓ " : "   ";
            JMenuItem bankItem = new JMenuItem(prefix + "Tab 1 Strip: " + bank.name() + "  (" + slotsDesc + ")");
            bankItem.addActionListener(e -> controller.setActiveBank(bank));
            menu.add(bankItem);
        }

        menu.addSeparator();

        BankPreview lite = controller.previewPerformanceBank(BankTier.LITE);
        BankPreview full = controller.previewPerformanceBank(BankTier.FULL);
        boolean stageOnly = stageDiffCheck.isSelected();

        JMenuItem liteItem = new JMenuItem(lite.feasible()
                ? ("Pre-Stage " + lite.summary() + " (Pitch Ch A–D + Resonator Ch A–D)")
                : ("Lite Bank unavailable: " + lite.errorMessage()));
        liteItem.setEnabled(lite.feasible() && controller.rigState().connected() && !controller.isBusy());
        liteItem.addActionListener(e -> controller.loadSyncPerformanceBankAsync(BankTier.LITE, stageOnly));
        menu.add(liteItem);

        JMenuItem fullItem = new JMenuItem(full.feasible()
                ? ("Pre-Stage " + full.summary() + " (+ Synth Ch A–D upstream of Reverb)")
                : ("Full Bank unavailable: " + full.errorMessage()));
        fullItem.setEnabled(full.feasible() && controller.rigState().connected() && !controller.isBusy());
        fullItem.addActionListener(e -> controller.loadSyncPerformanceBankAsync(BankTier.FULL, stageOnly));
        menu.add(fullItem);

        menu.show(loadBankBtn, 0, loadBankBtn.getHeight());
    }

    private void openPinSlotMenu() {
        Optional<Fm9FxProfile> profOpt = controller.fxProfileStore().findById(controller.activeFxProfileId());
        if (profOpt.isEmpty()) {
            return;
        }
        Fm9FxProfile prof = profOpt.get();
        String shortLbl = Fm9WorkbenchController.defaultShortLabelForProfile(prof);
        Fm9FxPerformanceBank cur = controller.activeBank();

        JPopupMenu menu = new JPopupMenu();
        for (int i = 0; i < 4; i++) {
            final int slotIdx = i;
            String curSlot = (cur != null && i < cur.slots().size())
                    ? ((i + 1) + ":" + cur.slots().get(i).shortLabel())
                    : ("Slot " + (i + 1));
            JMenuItem item = new JMenuItem("Pin to Tab 1 Slot " + (i + 1) + "  (replaces " + curSlot
                    + " → " + (i + 1) + ":" + shortLbl + ")");
            item.addActionListener(e -> controller.pinProfileToBankSlot(slotIdx, prof, shortLbl));
            menu.add(item);
        }
        menu.show(pinSlotBtn, 0, pinSlotBtn.getHeight());
    }

    private void onSaveLiveBlock() {
        Optional<RigBlockSnapshot> sel = controller.selectedLiveBlock();
        if (sel.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Select a live block on the 6×14 grid first to capture it as a reusable FX profile.",
                    "Save Live Block", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String defaultName = sel.get().activeSubtype().isBlank()
                ? (sel.get().gridLabel() + " " + sel.get().instance() + " Custom")
                : (sel.get().activeSubtype() + " Custom");
        String name = JOptionPane.showInputDialog(this, "Profile name:", defaultName);
        if (name != null && !name.isBlank()) {
            controller.captureSelectedBlockAsProfile(name.strip(), "");
            refresh();
        }
    }

    private void onCloneActiveProfile() {
        Optional<Fm9FxProfile> profOpt = controller.fxProfileStore().findById(controller.activeFxProfileId());
        if (profOpt.isEmpty()) {
            return;
        }
        Fm9FxProfile src = profOpt.get();
        String name = JOptionPane.showInputDialog(this, "Clone profile as:", src.name() + " (Custom)");
        if (name == null || name.isBlank()) {
            return;
        }
        try {
            Fm9FxProfile cloned = controller.fxProfileStore().cloneToUser(src, name.strip());
            controller.setActiveFxProfileId(cloned.id());
            refresh();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed cloning profile: " + ex.getMessage(),
                    "Clone Profile", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onDeleteActiveProfile() {
        Optional<Fm9FxProfile> profOpt = controller.fxProfileStore().findById(controller.activeFxProfileId());
        if (profOpt.isEmpty() || profOpt.get().builtIn()) {
            return;
        }
        Fm9FxProfile prof = profOpt.get();
        int choice = JOptionPane.showConfirmDialog(
                this,
                "Delete custom FX profile \"" + prof.name() + "\"?",
                "Delete Profile",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            controller.deleteUserProfile(prof.id());
            refresh();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed deleting profile: " + ex.getMessage(),
                    "Delete Profile", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onSaveMacroTweaks() {
        Optional<Fm9FxProfile> profOpt = controller.fxProfileStore().findById(controller.activeFxProfileId());
        if (profOpt.isEmpty()) {
            return;
        }
        Fm9FxProfile prof = profOpt.get();
        Optional<RigBlockSnapshot> liveBlk = Fm9FxProfileRouter.findLiveBlock(
                controller.fullSnapshot(), prof.targetFamily(), prof.preferredInstance());
        if (liveBlk.isEmpty()) {
            return;
        }
        Set<String> drivenParams = prof.syncBinding() != null
                ? prof.syncBinding().drivenParamNames()
                : Set.of();
        Fm9FxProfile updated = prof;
        for (MacroKnobSpec m : prof.macros()) {
            if (drivenParams.contains(m.paramName())) {
                continue;
            }
            DecodedParamValue pv = liveBlk.get().params().get(m.paramName());
            if (pv == null) {
                continue;
            }
            if ("enum".equals(pv.type())) {
                updated = updated.withUpdatedParam(m.paramName(), null, pv.optionLabel());
            } else {
                updated = updated.withUpdatedParam(m.paramName(), pv.numericValue(), null);
            }
        }
        try {
            if (updated.builtIn()) {
                String name = JOptionPane.showInputDialog(this,
                        "Built-in profiles are read-only. Save customized copy as:",
                        updated.name() + " (Custom)");
                if (name == null || name.isBlank()) {
                    return;
                }
                Fm9FxProfile cloned = controller.fxProfileStore().cloneToUser(updated, name.strip());
                controller.setActiveFxProfileId(cloned.id());
            } else {
                controller.fxProfileStore().saveUser(updated);
            }
            refresh();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed saving profile tweaks: " + ex.getMessage(),
                    "Save Profile", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void refresh() {
        boolean connected = controller.rigState().connected();
        boolean busy = controller.isBusy();
        syncingUi = true;
        try {
            auditionSwapCheck.setSelected(controller.isAuditionSwapMode());
        } finally {
            syncingUi = false;
        }
        loadBankBtn.setEnabled(true);
        saveLiveBlockBtn.setEnabled(connected && !busy && controller.selectedLiveBlock().isPresent());

        Optional<Fm9FxProfile> activeOpt = controller.fxProfileStore().findById(controller.activeFxProfileId());
        pinSlotBtn.setEnabled(activeOpt.isPresent());
        cloneProfileBtn.setEnabled(activeOpt.isPresent());
        deleteProfileBtn.setEnabled(activeOpt.isPresent() && !activeOpt.get().builtIn());

        Optional<RigBlockSnapshot> activeLiveBlk = activeOpt.flatMap(p -> Fm9FxProfileRouter.findLiveBlock(
                controller.fullSnapshot(), p.targetFamily(), p.preferredInstance()));
        saveMacroBtn.setEnabled(connected && activeLiveBlk.isPresent());
        if (connected && activeLiveBlk.isPresent()) {
            boolean bypassed = activeLiveBlk.get().bypassed();
            activeBypassBtn.setVisible(true);
            activeBypassBtn.setEnabled(!busy && !controller.isPlanStaged());
            activeBypassBtn.setText(bypassed ? "Bypassed" : "Live");
            activeBypassBtn.setForeground(bypassed ? ThemeSupport.TEXT_MUTED : ThemeSupport.ACCENT_TEAL);
        } else {
            activeBypassBtn.setVisible(false);
        }

        rebuildProfileRows();
        rebuildMacrosIfNeeded(activeOpt.orElse(null));
        updateSyncStatus(controller.musicalSync().statusSnapshot());
    }

    private void rebuildProfileRows() {
        boolean connected = controller.rigState().connected();
        boolean busy = controller.isBusy();
        String activeId = controller.activeFxProfileId();

        List<Fm9FxProfile> matching = new java.util.ArrayList<>();
        List<TierMatch> tiers = new java.util.ArrayList<>();
        StringBuilder sig = new StringBuilder(512);
        sig.append(activeCategoryFilter).append('|').append(activeId).append('|')
                .append(connected).append('|').append(busy);
        for (Fm9FxProfile prof : controller.fxProfileStore().listAll()) {
            if (!matchesCategory(prof, activeCategoryFilter)) {
                continue;
            }
            TierMatch tm = controller.resolveProfileTier(prof);
            matching.add(prof);
            tiers.add(tm);
            sig.append(';').append(prof.id()).append(':').append(prof.name())
                    .append(':').append(prof.builtIn()).append(':').append(tm.badgeLabel());
        }
        String signature = sig.toString();
        if (signature.equals(lastProfileRowsSignature)) {
            return;
        }
        lastProfileRowsSignature = signature;

        profileRowsPanel.removeAll();
        for (int i = 0; i < matching.size(); i++) {
            Fm9FxProfile prof = matching.get(i);
            TierMatch tm = tiers.get(i);
            boolean selected = prof.id().equals(activeId);

            JPanel row = new JPanel(new BorderLayout(6, 0));
            row.setOpaque(true);
            row.setBackground(selected ? new Color(34, 48, 64) : ThemeSupport.BG_APP);
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeSupport.BORDER_SUBTLE),
                    BorderFactory.createEmptyBorder(2, 6, 2, 6)));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));

            JButton activateBtn = new JButton(prof.name() + (prof.builtIn() ? "" : " ★"));
            activateBtn.setFocusable(false);
            activateBtn.setHorizontalAlignment(JButton.LEFT);
            activateBtn.setBorderPainted(false);
            activateBtn.setContentAreaFilled(false);
            activateBtn.setFont(activateBtn.getFont().deriveFont(selected ? Font.BOLD : Font.PLAIN, 11f));
            activateBtn.setForeground(selected ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_PRIMARY);
            activateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            activateBtn.setToolTipText(prof.notes() + "  (Shift+Click to preview Diff Overlay)");
            activateBtn.setEnabled(connected && !busy);
            activateBtn.addActionListener(e -> {
                boolean shift = (e.getModifiers() & ActionEvent.SHIFT_MASK) != 0;
                controller.activateFxProfileAsync(prof, stageDiffCheck.isSelected() || shift);
            });

            JPanel rightTags = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
            rightTags.setOpaque(false);

            JLabel blockLbl = new JLabel(prof.targetFamily() + " " + prof.preferredInstance());
            blockLbl.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10).deriveFont(9.5f));
            blockLbl.setForeground(ThemeSupport.TEXT_MUTED);

            JLabel tierPill = new JLabel(tm.badgeLabel());
            tierPill.setOpaque(true);
            tierPill.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10).deriveFont(9.5f));
            Color pillFg = switch (tm.tier()) {
                case TIER_0_INSTANT -> ThemeSupport.ACCENT_TEAL;
                case TIER_1_DELTA -> COL_BLUE;
                case TIER_2_TOPOLOGY -> ThemeSupport.TEXT_MUTED;
            };
            tierPill.setForeground(pillFg);
            tierPill.setBackground(ThemeSupport.withAlpha(pillFg, 28));
            tierPill.setBorder(BorderFactory.createEmptyBorder(1, 5, 1, 5));

            rightTags.add(blockLbl);
            rightTags.add(tierPill);

            row.add(activateBtn, BorderLayout.CENTER);
            row.add(rightTags, BorderLayout.EAST);
            profileRowsPanel.add(row);
        }

        profileRowsPanel.revalidate();
        profileRowsPanel.repaint();
    }

    private void rebuildMacrosIfNeeded(Fm9FxProfile prof) {
        if (prof == null) {
            macroControlsPanel.removeAll();
            intervalPillsPanel.removeAll();
            intervalPillsPanel.setVisible(false);
            macroHeaderLabel.setText("LIVE MACROS");
            lastMacroRenderedProfileKey = "";
            return;
        }
        Optional<RigBlockSnapshot> liveBlk = Fm9FxProfileRouter.findLiveBlock(
                controller.fullSnapshot(), prof.targetFamily(), prof.preferredInstance());
        String liveHarm1 = liveBlk
                .map(b -> b.params().get("PITCH_HARM1"))
                .map(DecodedParamValue::optionLabel)
                .orElse("");
        boolean editable = liveBlk.isPresent() && controller.rigState().connected() && !controller.isBusy();
        String key = prof.id() + "|" + liveBlk.map(b -> b.channelLetter() + ":" + b.activeSubtype() + ":" + liveHarm1).orElse("off");
        if (key.equals(lastMacroRenderedProfileKey)) {
            setMacroInputsEnabled(editable);
            return;
        }
        lastMacroRenderedProfileKey = key;
        macroHeaderLabel.setText("LIVE MACROS — " + prof.name().toUpperCase(Locale.ROOT)
                + (liveBlk.isPresent() ? (" (" + liveBlk.get().gridLabel() + " " + liveBlk.get().instance()
                        + " Ch " + liveBlk.get().channelLetter() + ")") : " (activate to edit live)"));

        macroControlsPanel.removeAll();
        BlockSpec blkSpec = controller.catalog().block(prof.targetFamily()).orElse(null);

        for (MacroKnobSpec m : prof.macros()) {
            ParamSpec ps = blkSpec != null ? blkSpec.findParam(m.paramName()).orElse(null) : null;
            if (ps == null) {
                continue;
            }
            JPanel cell = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
            cell.setOpaque(false);
            JLabel lbl = new JLabel(m.label() + ":");
            lbl.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            lbl.setForeground(ThemeSupport.TEXT_MUTED);
            cell.add(lbl);

            DecodedParamValue livePv = liveBlk.map(b -> b.params().get(ps.name())).orElse(null);

            if (ps.isEnum()) {
                List<String> opts = !m.curatedOptions().isEmpty() ? m.curatedOptions() : ps.options();
                JComboBox<String> cb = new JComboBox<>(opts.stream().map(String::strip).toArray(String[]::new));
                cb.setFocusable(false);
                cb.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
                String initial = livePv != null && !livePv.optionLabel().isBlank()
                        ? livePv.optionLabel()
                        : prof.staticEnums().getOrDefault(ps.name(), opts.isEmpty() ? "" : opts.get(0).strip());
                cb.setSelectedItem(initial);
                cb.setEnabled(editable);
                cb.addActionListener(e -> {
                    Object sel = cb.getSelectedItem();
                    if (sel != null) {
                        controller.applyMacroEditDebounced(
                                prof.targetFamily(), prof.preferredInstance(), m, null, sel.toString());
                    }
                });
                cell.add(cb);
            } else {
                double min = m.minOverride() != null ? Math.max(ps.min(), m.minOverride()) : ps.min();
                double max = m.maxOverride() != null ? Math.min(ps.max(), m.maxOverride()) : ps.max();
                double step = m.stepOverride() != null && m.stepOverride() > 0.0
                        ? m.stepOverride()
                        : (ps.isNumericEnum() ? 1.0 : Math.max(0.1, (max - min) / 100.0));
                double cur = livePv != null
                        ? livePv.numericValue()
                        : prof.staticParams().getOrDefault(ps.name(), min);
                cur = Math.clamp(cur, min, max);
                JSpinner sp = new JSpinner(new SpinnerNumberModel(cur, min, max, step));
                sp.setPreferredSize(new Dimension(66, 22));
                sp.setEnabled(editable);
                sp.addChangeListener(e -> {
                    Object val = sp.getValue();
                    if (val instanceof Number n) {
                        controller.applyMacroEditDebounced(
                                prof.targetFamily(), prof.preferredInstance(), m, n.doubleValue(), null);
                    }
                });
                cell.add(sp);
            }
            macroControlsPanel.add(cell);
        }

        // Harmony Interval Quick-Pills when a Diatonic PITCH profile is selected
        intervalPillsPanel.removeAll();
        boolean isDiatonicPitch = "PITCH".equals(prof.targetFamily())
                && prof.subtype().toLowerCase(Locale.ROOT).contains("diatonic");
        if (isDiatonicPitch) {
            JLabel iLbl = new JLabel("Harm 1 Quick:");
            iLbl.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            iLbl.setForeground(ThemeSupport.TEXT_MUTED);
            intervalPillsPanel.add(iLbl);

            String currentHarm = !liveHarm1.isBlank()
                    ? liveHarm1.strip()
                    : prof.staticEnums().getOrDefault("PITCH_HARM1", "3").strip();
            List<String[]> intervals = List.of(
                    new String[] { "3", "+3rd" },
                    new String[] { "5", "+5th" },
                    new String[] { "6", "+6th" },
                    new String[] { "8", "+8ve" },
                    new String[] { "-3", "-3rd" },
                    new String[] { "-6", "-6th" }
            );
            for (String[] iv : intervals) {
                JButton pill = new JButton(iv[1]);
                pill.setFocusable(false);
                pill.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
                pill.setMargin(new Insets(1, 5, 1, 5));
                pill.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                boolean isCur = iv[0].equals(currentHarm);
                pill.setForeground(isCur ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_PRIMARY);
                pill.setEnabled(editable);
                pill.setToolTipText("Set PITCH Voice 1 harmony interval to " + iv[1]);
                pill.addActionListener(e -> controller.setEnumAsync(
                        prof.targetFamily(), prof.preferredInstance(), "PITCH_HARM1", iv[0]));
                intervalPillsPanel.add(pill);
            }
            intervalPillsPanel.setVisible(true);
        } else {
            intervalPillsPanel.setVisible(false);
        }

        macroControlsPanel.revalidate();
        macroControlsPanel.repaint();
        intervalPillsPanel.revalidate();
        intervalPillsPanel.repaint();
    }

    private void setMacroInputsEnabled(boolean editable) {
        for (Component cell : macroControlsPanel.getComponents()) {
            if (cell instanceof java.awt.Container c) {
                for (Component child : c.getComponents()) {
                    if (child instanceof JComboBox<?> || child instanceof JSpinner) {
                        child.setEnabled(editable);
                    }
                }
            }
        }
        for (Component child : intervalPillsPanel.getComponents()) {
            if (child instanceof JButton) {
                child.setEnabled(editable);
            }
        }
    }

    private void updateSyncStatus(SyncStatusSnapshot snap) {
        if (snap == null) {
            return;
        }
        syncingUi = true;
        try {
            Fm9MusicalSyncConfig cfg = snap.config();
            pitchModeCombo.setSelectedItem(cfg.pitchMode());
            resoModeCombo.setSelectedItem(cfg.resonatorMode());
            resoRegCombo.setSelectedItem(cfg.resonatorRegister());
            resoSkipShortCheck.setSelected(cfg.resonatorSkipShortChords());
            synthModeCombo.setSelectedItem(cfg.synthMode());
            synthRegCombo.setSelectedItem(cfg.synthRegister());
            multitapModeCombo.setSelectedItem(cfg.multitapMode());
            auxModeCombo.setSelectedItem(cfg.auxMode());

            StringBuilder ctx = new StringBuilder();
            if (snap.activeKeyMode() != null) {
                ctx.append(snap.manualOverride() ? "Manual: " : "Track: ")
                        .append(snap.activeKeyMode().shortBadge());
            } else {
                ctx.append("Track: —");
            }
            if (snap.activeChord() != null) {
                ctx.append(" · ").append(snap.activeChord().symbol());
            }
            contextSummaryLabel.setText(ctx.toString());
            followTrackBtn.setEnabled(snap.manualOverride());

            for (BlockSyncStatus bs : snap.blockStatuses()) {
                switch (bs.family()) {
                    case "PITCH" -> applyBlockStatus(bs, pitchStatusLbl, pitchBypassBtn);
                    case "RESONATOR" -> applyBlockStatus(bs, resoStatusLbl, resoBypassBtn);
                    case "SYNTH" -> applyBlockStatus(bs, synthStatusLbl, synthBypassBtn);
                    case "MULTITAP" -> applyBlockStatus(bs, multitapStatusLbl, multitapBypassBtn);
                    case "AUX" -> {
                        String famTag = bs.subtypeOrMode().isBlank() ? "" : bs.subtypeOrMode().split("\\s+")[0];
                        this.activeAuxFamily = bs.presentOnGrid() ? famTag : "";
                        applyBlockStatus(bs, auxStatusLbl, auxBypassBtn);
                    }
                    default -> {
                    }
                }
            }
        } finally {
            syncingUi = false;
        }
    }

    private static void applyBlockStatus(BlockSyncStatus bs, JLabel statusLbl, JButton bypassBtn) {
        if (!bs.presentOnGrid()) {
            statusLbl.setText("Not on grid");
            statusLbl.setForeground(ThemeSupport.TEXT_MUTED);
            bypassBtn.setVisible(false);
            return;
        }
        bypassBtn.setVisible(true);
        bypassBtn.setText(bs.bypassed() ? "Bypassed" : "Live");
        bypassBtn.setForeground(bs.bypassed() ? ThemeSupport.TEXT_MUTED : ThemeSupport.ACCENT_TEAL);
        if (!bs.skipReason().isBlank()) {
            statusLbl.setText(bs.skipReason());
            statusLbl.setForeground(ThemeSupport.ACCENT_AMBER);
        } else if (!bs.lastSyncedSummary().isBlank()) {
            statusLbl.setText("✓ " + bs.lastSyncedSummary());
            statusLbl.setForeground(ThemeSupport.ACCENT_TEAL);
        } else {
            statusLbl.setText(bs.subtypeOrMode().isBlank() ? "Ready" : bs.subtypeOrMode());
            statusLbl.setForeground(ThemeSupport.TEXT_PRIMARY);
        }
    }

    private static boolean matchesCategory(Fm9FxProfile prof, String filter) {
        if ("ALL".equals(filter)) {
            return true;
        }
        return switch (filter) {
            case "LEAD" -> Fm9FxProfile.CAT_LEAD.equals(prof.category())
                    || Fm9FxProfile.CAT_HARMONY.equals(prof.category())
                    || Fm9FxProfile.CAT_SHIMMER.equals(prof.category())
                    || Fm9FxProfile.CAT_ARP.equals(prof.category());
            case "COMPING" -> Fm9FxProfile.CAT_COMPING.equals(prof.category())
                    || Fm9FxProfile.CAT_RESONATOR.equals(prof.category())
                    || Fm9FxProfile.CAT_SYNTH_PAD.equals(prof.category());
            case "SYNC_KEY" -> prof.syncBinding() != null && prof.syncBinding().hasAnyBinding();
            case "MIX" -> Fm9FxProfile.CAT_HEADPHONE_MIX.equals(prof.category());
            default -> filter.equalsIgnoreCase(prof.targetFamily());
        };
    }

    private static JPanel createSectionCard(String title) {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setBackground(CARD_INNER_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel hdr = new JLabel(title);
        hdr.setFont(hdr.getFont().deriveFont(Font.BOLD, 10f));
        hdr.setForeground(ThemeSupport.TEXT_MUTED);
        card.add(hdr, BorderLayout.NORTH);
        return card;
    }

    /** Test accessors for headless Swing verification. */
    public String contextSummaryText() {
        return contextSummaryLabel.getText();
    }

    public int visibleProfileRowCount() {
        return profileRowsPanel.getComponentCount();
    }

    public void setCategoryFilterForTest(String filter) {
        this.activeCategoryFilter = filter == null ? "ALL" : filter;
        rebuildProfileRows();
    }

    public JCheckBox auditionSwapCheckBox() {
        return auditionSwapCheck;
    }

    public JButton activeBypassButton() {
        return activeBypassBtn;
    }

    public boolean isIntervalPillsVisible() {
        return intervalPillsPanel.isVisible();
    }

    @Override
    public void close() {
        controller.musicalSync().removeSyncListener(syncListener);
    }
}
