package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9RigApi.Fm9LiveTelemetry;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.gain.Fm9AutoLevelCalculator;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.LevelRecommendation;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.TargetPreset;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.TrimMode;
import com.studio.fm9.gain.Fm9GainMeterMath;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainAuditReport;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainFinding;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Severity;
import com.studio.fm9.gain.Fm9NoiseGateCalibrator;
import com.studio.fm9.gain.Fm9NoiseGateCalibrator.GateRecommendation;

/**
 * Interactive FM9 Live Hardware Metering, Strum-to-Target Preset/Scene Auto-Leveler,
 * Pickup Noise-Floor Gate Calibrator, and Static Gain-Staging Audit panel.
 *
 * <p>Mounted beside {@link Fm9BlockInspectorPanel} in Tab 5 ({@link Fm9RigTabPanel}).
 * Opt-in live USB-MIDI telemetry (~12 Hz via passive {@code 0x01 0x10} + {@code 0x01 0x37})
 * runs only while this panel is active and {@code Live Meters} is toggled on.
 */
public final class Fm9GainLevelingPanel extends JPanel implements AutoCloseable {

    private static final Color COL_GREEN = new Color(16, 185, 129);
    private static final Color COL_RED = new Color(239, 68, 68);
    private static final Color CARD_INNER_BG = new Color(22, 28, 38);
    private static final long LEVEL_CAPTURE_MS = 2500L;
    private static final long GATE_CAPTURE_MS = 2000L;

    private enum CaptureKind {
        NONE,
        LEVEL_STRUM,
        GATE_IDLE
    }

    private final Fm9WorkbenchController controller;
    private final Fm9WorkbenchController.TelemetryListener telemetryListener;

    // Header controls
    private final JToggleButton liveMetersToggle = new JToggleButton("Live Meters");
    private final JLabel cpuLabel = new JLabel("CPU --%");

    // Live meter bars
    private final MeterBar in1Bar = new MeterBar(false);
    private final JLabel in1Readout = new JLabel("— dBFS");
    private final JButton calibrateGateBtn = new JButton("Calibrate Gate (2s)");
    private final MeterBar out1LBar = new MeterBar(true);
    private final JLabel out1LReadout = new JLabel("— dB VU");
    private final MeterBar out1RBar = new MeterBar(true);
    private final JLabel out1RReadout = new JLabel("— dB VU");
    private final JLabel clipBadge = new JLabel("IDLE");
    private final JLabel ampDynLabel = new JLabel("AMP 1: Live Meters off");

    // Noise gate recommendation strip
    private final JPanel gateResultStrip = new JPanel(new BorderLayout(6, 0));
    private final JLabel gateResultLabel = new JLabel();
    private final JButton applyGateBtn = new JButton("Apply Gate");

    // Strum-to-Target Scene Auto-Leveler controls
    private final JLabel activeSceneLabel = new JLabel("Scene 1");
    private final JComboBox<TargetPreset> targetPresetCombo = new JComboBox<>(TargetPreset.values());
    private final JComboBox<TrimMode> trimModeCombo = new JComboBox<>(TrimMode.values());
    private final JButton measureSceneBtn = new JButton("▶ Measure Scene (2.5s)");
    private final JButton nextSceneBtn = new JButton("Next Scene →");
    private final JTextArea levelResultArea = new JTextArea(2, 36);
    private final JButton stageLevelBtn = new JButton("Stage in Review");
    private final JButton applyLevelBtn = new JButton("✓ Apply & Re-Check");

    // Static Gain-Staging Audit list
    private final JLabel auditHeaderLabel = new JLabel("STATIC GAIN-STAGING AUDIT");
    private final JButton stageAllFixesBtn = new JButton("Stage All Fixes");
    private final JPanel findingsListPanel = new JPanel();

    // Capture session state (EDT-owned)
    private final Timer captureTimer;
    private CaptureKind activeCapture = CaptureKind.NONE;
    private long captureEndMillis = 0L;
    private boolean autoEnabledTelemetryForCapture = false;
    private final List<Double> capturedOut1Dbfs = new ArrayList<>();
    private final List<Double> capturedIn1Dbfs = new ArrayList<>();
    private LevelRecommendation lastLevelRec;
    private GateRecommendation lastGateRec;
    private Fm9GainAuditReport lastRenderedAudit;
    private boolean syncingUi = false;

    public Fm9GainLevelingPanel(Fm9WorkbenchController controller) {
        super(new BorderLayout(0, 6));
        this.controller = Objects.requireNonNull(controller, "controller");

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());

        add(buildHeader(), BorderLayout.NORTH);

        JPanel stack = new JPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setOpaque(false);
        stack.add(buildLiveMetersCard());
        stack.add(Box.createVerticalStrut(6));
        stack.add(buildAutoLevelCard());
        stack.add(Box.createVerticalStrut(6));
        stack.add(buildAuditCard());

        JScrollPane scroll = new JScrollPane(stack);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(14);
        add(scroll, BorderLayout.CENTER);

        this.captureTimer = new Timer(100, e -> onCaptureTick());
        this.captureTimer.setRepeats(true);

        this.telemetryListener = tel -> {
            if (SwingUtilities.isEventDispatchThread()) {
                onTelemetryUpdated(tel);
            } else {
                SwingUtilities.invokeLater(() -> onTelemetryUpdated(tel));
            }
        };
        controller.addTelemetryListener(telemetryListener);

        refresh();
    }

    private JPanel buildHeader() {
        JPanel hdr = new JPanel(new BorderLayout(8, 0));
        hdr.setOpaque(false);

        JLabel title = new JLabel("GAIN STAGING & PRESET LEVELING");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 11.5f));
        title.setForeground(ThemeSupport.TEXT_PRIMARY);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);

        cpuLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        cpuLabel.setForeground(ThemeSupport.ACCENT_TEAL);

        liveMetersToggle.setFocusable(false);
        liveMetersToggle.setFont(liveMetersToggle.getFont().deriveFont(Font.BOLD, 10.5f));
        liveMetersToggle.setMargin(new Insets(2, 8, 2, 8));
        liveMetersToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        liveMetersToggle.setToolTipText("Poll live FM9 IN 1, OUT 1 Stereo VU, AMP 1 Sag/GR, and hardware CPU % (~12 Hz)");
        liveMetersToggle.addActionListener(e -> {
            if (!syncingUi) {
                if (!liveMetersToggle.isSelected()) {
                    cancelActiveCapture();
                }
                controller.setLiveTelemetryEnabled(liveMetersToggle.isSelected());
            }
        });

        right.add(cpuLabel);
        right.add(liveMetersToggle);

        hdr.add(title, BorderLayout.WEST);
        hdr.add(right, BorderLayout.EAST);
        return hdr;
    }

    private JPanel buildLiveMetersCard() {
        JPanel card = createSectionCard("LIVE HARDWARE METERS (OUT 1 VU · 0 dB RED LINE = -12 dBFS)");
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        // IN 1 row
        calibrateGateBtn.setFocusable(false);
        calibrateGateBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        calibrateGateBtn.setMargin(new Insets(1, 6, 1, 6));
        calibrateGateBtn.setToolTipText("Measure 2 seconds of idle guitar pickup hum and recommend optimal Input 1 Gate threshold");
        calibrateGateBtn.addActionListener(e -> startCapture(CaptureKind.GATE_IDLE));

        body.add(buildMeterRow("IN 1 ", in1Bar, in1Readout, calibrateGateBtn));
        body.add(Box.createVerticalStrut(4));

        // OUT 1 L & R rows
        clipBadge.setOpaque(true);
        clipBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
        clipBadge.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
        styleBadge(clipBadge, ThemeSupport.BG_ELEVATED, ThemeSupport.TEXT_MUTED);

        body.add(buildMeterRow("OUT L", out1LBar, out1LReadout, null));
        body.add(Box.createVerticalStrut(3));
        body.add(buildMeterRow("OUT R", out1RBar, out1RReadout, clipBadge));
        body.add(Box.createVerticalStrut(5));

        // Amp dynamics micro-row
        ampDynLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
        ampDynLabel.setForeground(ThemeSupport.TEXT_MUTED);
        ampDynLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(ampDynLabel);

        // Noise gate recommendation strip (hidden until calibrated)
        gateResultStrip.setOpaque(true);
        gateResultStrip.setBackground(new Color(26, 36, 48));
        gateResultStrip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        gateResultLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        gateResultLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        applyGateBtn.setFocusable(false);
        applyGateBtn.setFont(applyGateBtn.getFont().deriveFont(Font.BOLD, 10f));
        applyGateBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        applyGateBtn.setMargin(new Insets(1, 7, 1, 7));
        applyGateBtn.addActionListener(e -> {
            if (lastGateRec != null && lastGateRec.ok()) {
                controller.applyNoiseGateRecommendationAsync(lastGateRec);
                gateResultStrip.setVisible(false);
            }
        });
        gateResultStrip.add(gateResultLabel, BorderLayout.CENTER);
        gateResultStrip.add(applyGateBtn, BorderLayout.EAST);
        gateResultStrip.setVisible(false);
        gateResultStrip.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(Box.createVerticalStrut(4));
        body.add(gateResultStrip);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildMeterRow(String label, MeterBar bar, JLabel readout, Component trailing) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lbl = new JLabel(label);
        lbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
        lbl.setForeground(ThemeSupport.TEXT_MUTED);
        lbl.setPreferredSize(new Dimension(42, 18));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        right.setOpaque(false);
        readout.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
        readout.setForeground(ThemeSupport.TEXT_PRIMARY);
        readout.setPreferredSize(new Dimension(68, 18));
        right.add(readout);
        if (trailing != null) {
            right.add(trailing);
        }

        row.add(lbl, BorderLayout.WEST);
        row.add(bar, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private JPanel buildAutoLevelCard() {
        JPanel card = createSectionCard("STRUM-TO-TARGET SCENE AUTO-LEVELER (NEVER TOUCHES MASTER VOLUME)");
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        row1.setOpaque(false);
        row1.setAlignmentX(Component.LEFT_ALIGNMENT);
        activeSceneLabel.setFont(activeSceneLabel.getFont().deriveFont(Font.BOLD, 11f));
        activeSceneLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        targetPresetCombo.setFocusable(false);
        targetPresetCombo.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        trimModeCombo.setFocusable(false);
        trimModeCombo.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        row1.add(activeSceneLabel);
        row1.add(targetPresetCombo);
        row1.add(trimModeCombo);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        row2.setOpaque(false);
        row2.setAlignmentX(Component.LEFT_ALIGNMENT);
        measureSceneBtn.setFocusable(false);
        measureSceneBtn.setFont(measureSceneBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        measureSceneBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        measureSceneBtn.addActionListener(e -> startCapture(CaptureKind.LEVEL_STRUM));

        nextSceneBtn.setFocusable(false);
        nextSceneBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        nextSceneBtn.setToolTipText("Advance to the next FM9 scene (1..8) for fast whole-preset leveling");
        nextSceneBtn.addActionListener(e -> {
            cancelActiveCapture();
            int next = (controller.rigState().activeScene() % 8) + 1;
            controller.selectSceneAsync(next);
        });

        stageLevelBtn.setFocusable(false);
        stageLevelBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        stageLevelBtn.setEnabled(false);
        stageLevelBtn.addActionListener(e -> {
            if (lastLevelRec != null && lastLevelRec.ok() && !lastLevelRec.withinTolerance()) {
                controller.stageLevelRecommendation(lastLevelRec);
            }
        });

        applyLevelBtn.setFocusable(false);
        applyLevelBtn.setFont(applyLevelBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        applyLevelBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        applyLevelBtn.setEnabled(false);
        applyLevelBtn.setToolTipText("Auto-arm Undo, write transparent Level trim, verify 0x1F readback");
        applyLevelBtn.addActionListener(e -> {
            if (lastLevelRec != null && lastLevelRec.ok() && !lastLevelRec.withinTolerance()) {
                controller.applyLevelRecommendationAsync(lastLevelRec);
                levelResultArea.setText("Applied trim (" + lastLevelRec.targetLabel()
                        + " → " + String.format(Locale.ROOT, "%.1f dB", lastLevelRec.proposedValueDb())
                        + "). Strum and click Measure again to verify green 0 dB!");
                stageLevelBtn.setEnabled(false);
                applyLevelBtn.setEnabled(false);
            }
        });

        row2.add(measureSceneBtn);
        row2.add(nextSceneBtn);
        row2.add(stageLevelBtn);
        row2.add(applyLevelBtn);

        levelResultArea.setEditable(false);
        levelResultArea.setLineWrap(true);
        levelResultArea.setWrapStyleWord(true);
        levelResultArea.setBackground(ThemeSupport.BG_APP);
        levelResultArea.setForeground(ThemeSupport.TEXT_MUTED);
        levelResultArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        levelResultArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        levelResultArea.setText("Click '▶ Measure Scene (2.5s)' and strum a steady chord to measure Output 1 VU "
                + "and compute an exact tone-preserving Level trim.");
        levelResultArea.setAlignmentX(Component.LEFT_ALIGNMENT);

        body.add(row1);
        body.add(row2);
        body.add(Box.createVerticalStrut(3));
        body.add(levelResultArea);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildAuditCard() {
        JPanel card = new JPanel(new BorderLayout(0, 5));
        card.setBackground(CARD_INNER_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel hdr = new JPanel(new BorderLayout(6, 0));
        hdr.setOpaque(false);
        auditHeaderLabel.setFont(auditHeaderLabel.getFont().deriveFont(Font.BOLD, 10.5f));
        auditHeaderLabel.setForeground(ThemeSupport.ACCENT_AMBER);

        stageAllFixesBtn.setFocusable(false);
        stageAllFixesBtn.setFont(stageAllFixesBtn.getFont().deriveFont(Font.BOLD, 10f));
        stageAllFixesBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        stageAllFixesBtn.setMargin(new Insets(1, 7, 1, 7));
        stageAllFixesBtn.setEnabled(false);
        stageAllFixesBtn.addActionListener(e ->
                controller.stageGainAuditFixes(controller.gainAuditReport().findings()));

        hdr.add(auditHeaderLabel, BorderLayout.WEST);
        hdr.add(stageAllFixesBtn, BorderLayout.EAST);

        findingsListPanel.setLayout(new BoxLayout(findingsListPanel, BoxLayout.Y_AXIS));
        findingsListPanel.setOpaque(false);

        card.add(hdr, BorderLayout.NORTH);
        card.add(findingsListPanel, BorderLayout.CENTER);
        return card;
    }

    private static JPanel createSectionCard(String title) {
        JPanel card = new JPanel(new BorderLayout(0, 5));
        card.setBackground(CARD_INNER_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel hdr = new JLabel(title);
        hdr.setFont(hdr.getFont().deriveFont(Font.BOLD, 10f));
        hdr.setForeground(ThemeSupport.TEXT_MUTED);
        card.add(hdr, BorderLayout.NORTH);
        return card;
    }

    /** Called by {@link Fm9RigTabPanel} when the user switches to/from the Gain &amp; Leveling tab. */
    public void setTabActive(boolean active) {
        if (!active) {
            cancelActiveCapture();
            if (controller.isLiveTelemetryEnabled()) {
                controller.setLiveTelemetryEnabled(false);
            }
        }
    }

    private void startCapture(CaptureKind kind) {
        if (!controller.rigState().connected() || controller.isBusy() || controller.isPlanStaged()) {
            return;
        }
        cancelActiveCapture();
        activeCapture = kind;
        capturedOut1Dbfs.clear();
        capturedIn1Dbfs.clear();
        long duration = kind == CaptureKind.LEVEL_STRUM ? LEVEL_CAPTURE_MS : GATE_CAPTURE_MS;
        captureEndMillis = System.currentTimeMillis() + duration;

        if (!controller.isLiveTelemetryEnabled()) {
            autoEnabledTelemetryForCapture = true;
            controller.setLiveTelemetryEnabled(true);
        } else {
            autoEnabledTelemetryForCapture = false;
        }

        if (kind == CaptureKind.LEVEL_STRUM) {
            levelResultArea.setForeground(ThemeSupport.ACCENT_TEAL);
            levelResultArea.setText("Strum a steady chord now… measuring Output 1 VU (2.5s)");
            stageLevelBtn.setEnabled(false);
            applyLevelBtn.setEnabled(false);
        } else {
            gateResultStrip.setVisible(true);
            gateResultLabel.setText("Rest hands lightly on strings (no playing)… measuring pickup hum (2.0s)");
            applyGateBtn.setVisible(false);
        }
        captureTimer.start();
        refresh();
    }

    private void onCaptureTick() {
        if (activeCapture == CaptureKind.NONE) {
            captureTimer.stop();
            return;
        }
        long rem = captureEndMillis - System.currentTimeMillis();
        if (rem <= 0L) {
            finishActiveCapture();
            return;
        }
        double sec = rem / 1000.0;
        if (activeCapture == CaptureKind.LEVEL_STRUM) {
            levelResultArea.setText(String.format(Locale.ROOT,
                    "Strum a steady chord now… %.1fs left (%d samples)", sec, capturedOut1Dbfs.size()));
        } else if (activeCapture == CaptureKind.GATE_IDLE) {
            gateResultLabel.setText(String.format(Locale.ROOT,
                    "Hold strings quiet… %.1fs left (%d samples)", sec, capturedIn1Dbfs.size()));
        }
    }

    private void finishActiveCapture() {
        CaptureKind kind = activeCapture;
        activeCapture = CaptureKind.NONE;
        captureTimer.stop();

        FullRigSnapshot snap = controller.fullSnapshot();
        if (kind == CaptureKind.LEVEL_STRUM) {
            TargetPreset target = (TargetPreset) targetPresetCombo.getSelectedItem();
            TrimMode mode = (TrimMode) trimModeCombo.getSelectedItem();
            double targetDb = target != null ? target.targetVuDb() : 0.0;
            LevelRecommendation rec = Fm9AutoLevelCalculator.compute(
                    capturedOut1Dbfs, snap, targetDb, mode,
                    controller.isActiveAmp1ChannelSharedWithAnotherScene(),
                    Fm9GainMeterMath.DEFAULT_VU_ZERO_REF_DBFS);
            applyLevelRecommendationUi(rec);
        } else if (kind == CaptureKind.GATE_IDLE) {
            GateRecommendation rec = Fm9NoiseGateCalibrator.calibrate(capturedIn1Dbfs, snap);
            applyGateRecommendationUi(rec);
        }

        if (autoEnabledTelemetryForCapture) {
            autoEnabledTelemetryForCapture = false;
            // Keep meters live if user stays on tab so they can immediately see live VU while verifying!
        }
        refresh();
    }

    private void cancelActiveCapture() {
        if (activeCapture != CaptureKind.NONE) {
            activeCapture = CaptureKind.NONE;
            captureTimer.stop();
        }
    }

    private void applyLevelRecommendationUi(LevelRecommendation rec) {
        this.lastLevelRec = rec;
        if (!rec.ok()) {
            levelResultArea.setForeground(ThemeSupport.ACCENT_AMBER);
            levelResultArea.setText("⚠ " + rec.errorMessage());
            stageLevelBtn.setEnabled(false);
            applyLevelBtn.setEnabled(false);
            return;
        }
        levelResultArea.setForeground(rec.withinTolerance() ? COL_GREEN : ThemeSupport.TEXT_PRIMARY);
        levelResultArea.setText(rec.explanation());
        boolean actionable = !rec.withinTolerance() && !controller.isBusy() && !controller.isPlanStaged();
        stageLevelBtn.setEnabled(actionable);
        applyLevelBtn.setEnabled(actionable);
    }

    private void applyGateRecommendationUi(GateRecommendation rec) {
        this.lastGateRec = rec;
        gateResultStrip.setVisible(true);
        if (!rec.ok()) {
            gateResultLabel.setForeground(ThemeSupport.ACCENT_AMBER);
            gateResultLabel.setText("⚠ " + rec.errorMessage());
            applyGateBtn.setVisible(false);
            return;
        }
        gateResultLabel.setForeground(rec.alreadyOptimal() ? COL_GREEN : ThemeSupport.TEXT_PRIMARY);
        gateResultLabel.setText(rec.explanation());
        applyGateBtn.setVisible(!rec.alreadyOptimal());
        applyGateBtn.setText(String.format(Locale.ROOT, "Set Gate %.1f dB", rec.recommendedThresholdDb()));
    }

    private void onTelemetryUpdated(Fm9LiveTelemetry tel) {
        if (tel == null || !tel.connected()) {
            in1Bar.reset();
            out1LBar.reset();
            out1RBar.reset();
            in1Readout.setText("— dBFS");
            out1LReadout.setText("— dB VU");
            out1RReadout.setText("— dB VU");
            styleBadge(clipBadge, ThemeSupport.BG_ELEVATED, ThemeSupport.TEXT_MUTED);
            clipBadge.setText("IDLE");
            ampDynLabel.setText("AMP 1: Live Meters off");
            return;
        }

        if (tel.hasHardwareCpu()) {
            cpuLabel.setText(String.format(Locale.ROOT, "CPU %.1f%%", tel.hardwareCpuPct()));
        }

        if (tel.hasIn1()) {
            double inDbfs = Fm9GainMeterMath.linearToDbfs(tel.in1Linear());
            in1Bar.setNormalized(Fm9GainMeterMath.inputDbfsNormalizedPosition(inDbfs), false);
            in1Readout.setText(Fm9GainMeterMath.formatDbfs(inDbfs));
            if (activeCapture == CaptureKind.GATE_IDLE) {
                capturedIn1Dbfs.add(inDbfs);
            }
        }

        if (tel.hasOut1()) {
            double lDbfs = Fm9GainMeterMath.linearToDbfs(tel.out1LeftLinear());
            double rDbfs = Fm9GainMeterMath.linearToDbfs(tel.out1RightLinear());
            double lVu = Fm9GainMeterMath.dbfsToFractalVuDb(lDbfs);
            double rVu = Fm9GainMeterMath.dbfsToFractalVuDb(rDbfs);
            boolean clip = Fm9GainMeterMath.isOutputClipping(tel.out1LeftLinear(), tel.out1RightLinear());
            out1LBar.setNormalized(Fm9GainMeterMath.vuNormalizedPosition(lVu), clip);
            out1RBar.setNormalized(Fm9GainMeterMath.vuNormalizedPosition(rVu), clip);
            out1LReadout.setText(lDbfs <= -100.0 ? "-∞ VU" : String.format(Locale.ROOT, "%+.1f VU", lVu));
            out1RReadout.setText(rDbfs <= -100.0 ? "-∞ VU" : String.format(Locale.ROOT, "%+.1f VU", rVu));
            if (clip) {
                styleBadge(clipBadge, ThemeSupport.withAlpha(COL_RED, 55), COL_RED);
                clipBadge.setText("CLIP!");
            } else if (Math.max(lVu, rVu) >= -2.0 && Math.max(lVu, rVu) <= 1.5) {
                styleBadge(clipBadge, ThemeSupport.withAlpha(COL_GREEN, 45), COL_GREEN);
                clipBadge.setText("SWEET");
            } else {
                styleBadge(clipBadge, ThemeSupport.BG_ELEVATED, ThemeSupport.ACCENT_TEAL);
                clipBadge.setText("OK");
            }
            if (activeCapture == CaptureKind.LEVEL_STRUM) {
                capturedOut1Dbfs.add(Fm9GainMeterMath.stereoMaxDbfs(tel.out1LeftLinear(), tel.out1RightLinear()));
            }
        }

        if (tel.hasAmpMonitors()) {
            double sag = Fm9GainMeterMath.ampSagPercent(tel.ampVccMon());
            double gr = Fm9GainMeterMath.ampGainReductionDb(tel.ampGainMon());
            double indyn = Fm9GainMeterMath.ampGainReductionDb(tel.ampInDynMon());
            ampDynLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
            ampDynLabel.setText(String.format(Locale.ROOT,
                    "AMP 1  B+ Sag: %.1f%%  ·  Out Comp GR: %.1f dB  ·  In Dyn: %.1f dB", sag, gr, indyn));
        } else {
            ampDynLabel.setForeground(ThemeSupport.TEXT_MUTED);
            ampDynLabel.setText("AMP 1: not active on current grid");
        }
    }

    public void refresh() {
        syncingUi = true;
        try {
            boolean connected = controller.rigState().connected();
            boolean editable = connected && !controller.isBusy() && !controller.isPlanStaged();
            boolean capturing = activeCapture != CaptureKind.NONE;

            liveMetersToggle.setSelected(controller.isLiveTelemetryEnabled());
            liveMetersToggle.setEnabled(connected);

            if (controller.isHardwareCpuLive()) {
                cpuLabel.setText(String.format(Locale.ROOT, "CPU %.1f%%", controller.displayedLiveCpuPct()));
                cpuLabel.setToolTipText("Exact live FM9 hardware DSP load (SysEx 0x01 0x37)");
            } else {
                cpuLabel.setText(String.format(Locale.ROOT, "CPU ~%.0f%%", controller.displayedLiveCpuPct()));
                cpuLabel.setToolTipText("Estimated FM9 DSP load");
            }

            String sceneName = controller.rigState().activeSceneName();
            activeSceneLabel.setText("S" + controller.rigState().activeScene()
                    + (sceneName.isBlank() ? "" : " " + sceneName));

            measureSceneBtn.setEnabled(editable && !capturing);
            calibrateGateBtn.setEnabled(editable && !capturing);
            nextSceneBtn.setEnabled(connected && !capturing);
            boolean hasActionableLevel = lastLevelRec != null && lastLevelRec.ok()
                    && !lastLevelRec.withinTolerance() && editable;
            stageLevelBtn.setEnabled(hasActionableLevel);
            applyLevelBtn.setEnabled(hasActionableLevel);

            Fm9GainAuditReport report = controller.gainAuditReport();
            if (report != lastRenderedAudit) {
                lastRenderedAudit = report;
                rebuildAuditFindingsUi(report, editable);
            } else {
                stageAllFixesBtn.setEnabled(editable && report.hasAutoFixes());
            }
        } finally {
            syncingUi = false;
        }
    }

    private void rebuildAuditFindingsUi(Fm9GainAuditReport report, boolean editable) {
        findingsListPanel.removeAll();
        int count = report.findings().size();
        if (count == 0) {
            auditHeaderLabel.setForeground(COL_GREEN);
            auditHeaderLabel.setText("STATIC GAIN-STAGING AUDIT · ✓ CLEAN");
            stageAllFixesBtn.setEnabled(false);

            JLabel ok = new JLabel("No parallel dry-doubling, hot amp levels, or high gate traps detected.");
            ok.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            ok.setForeground(ThemeSupport.TEXT_MUTED);
            ok.setAlignmentX(Component.LEFT_ALIGNMENT);
            findingsListPanel.add(ok);
        } else {
            auditHeaderLabel.setForeground(report.criticalCount() > 0 ? COL_RED : ThemeSupport.ACCENT_AMBER);
            auditHeaderLabel.setText("STATIC GAIN-STAGING AUDIT (" + count
                    + (count == 1 ? " finding)" : " findings)"));
            stageAllFixesBtn.setEnabled(editable && report.hasAutoFixes());

            for (Fm9GainFinding f : report.findings()) {
                findingsListPanel.add(buildFindingRow(f, editable));
                findingsListPanel.add(Box.createVerticalStrut(4));
            }
        }
        findingsListPanel.revalidate();
        findingsListPanel.repaint();
    }

    private JPanel buildFindingRow(Fm9GainFinding f, boolean editable) {
        JPanel row = new JPanel(new BorderLayout(6, 2));
        row.setBackground(ThemeSupport.BG_APP);
        Color accent = switch (f.severity()) {
            case CRITICAL -> COL_RED;
            case WARNING -> ThemeSupport.ACCENT_AMBER;
            case INFO -> ThemeSupport.ACCENT_TEAL;
        };
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
                BorderFactory.createEmptyBorder(4, 7, 4, 6)));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        String glyph = switch (f.severity()) {
            case CRITICAL -> "✗ ";
            case WARNING -> "⚠ ";
            case INFO -> "ℹ ";
        };
        JLabel title = new JLabel(glyph + f.blockLabel() + " — " + f.title());
        title.setFont(title.getFont().deriveFont(Font.BOLD, 10.5f));
        title.setForeground(accent);

        JTextArea detail = new JTextArea(f.detail());
        detail.setEditable(false);
        detail.setLineWrap(true);
        detail.setWrapStyleWord(true);
        detail.setOpaque(false);
        detail.setForeground(ThemeSupport.TEXT_MUTED);
        detail.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));

        JPanel textCol = new JPanel(new BorderLayout(0, 2));
        textCol.setOpaque(false);
        textCol.add(title, BorderLayout.NORTH);
        textCol.add(detail, BorderLayout.CENTER);
        row.add(textCol, BorderLayout.CENTER);

        if (f.hasAutoFix()) {
            JButton fixBtn = new JButton("Stage Fix");
            fixBtn.setFocusable(false);
            fixBtn.setFont(fixBtn.getFont().deriveFont(Font.BOLD, 10f));
            fixBtn.setForeground(ThemeSupport.ACCENT_TEAL);
            fixBtn.setMargin(new Insets(1, 6, 1, 6));
            fixBtn.setEnabled(editable);
            fixBtn.addActionListener(e -> controller.stageGainAuditFixes(List.of(f)));
            JPanel btnWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            btnWrap.setOpaque(false);
            btnWrap.add(fixBtn);
            row.add(btnWrap, BorderLayout.EAST);
        }
        return row;
    }

    private static void styleBadge(JLabel lbl, Color bg, Color fg) {
        lbl.setBackground(bg);
        lbl.setForeground(fg);
    }

    // Test inspection hooks
    public boolean isLiveMetersSelected() {
        return liveMetersToggle.isSelected();
    }

    public String auditHeaderText() {
        return auditHeaderLabel.getText();
    }

    public LevelRecommendation lastLevelRecommendation() {
        return lastLevelRec;
    }

    public GateRecommendation lastGateRecommendation() {
        return lastGateRec;
    }

    /** Deterministic test helper feeding a captured sample window directly into the UI recommendation path. */
    public void evaluateLevelWindowForTest(List<Double> out1Dbfs, TargetPreset preset, TrimMode mode) {
        targetPresetCombo.setSelectedItem(preset);
        trimModeCombo.setSelectedItem(mode);
        LevelRecommendation rec = Fm9AutoLevelCalculator.compute(
                out1Dbfs, controller.fullSnapshot(), preset.targetVuDb(), mode,
                controller.isActiveAmp1ChannelSharedWithAnotherScene(),
                Fm9GainMeterMath.DEFAULT_VU_ZERO_REF_DBFS);
        applyLevelRecommendationUi(rec);
    }

    @Override
    public void close() {
        cancelActiveCapture();
        controller.removeTelemetryListener(telemetryListener);
        if (controller.isLiveTelemetryEnabled()) {
            controller.setLiveTelemetryEnabled(false);
        }
    }

    /** Custom 2× HiDPI horizontal VU / dBFS meter bar with 0 dB red reference tick &amp; peak hold. */
    private static final class MeterBar extends JPanel {
        private final boolean vuScale;
        private double value = 0.0;
        private double peak = 0.0;
        private boolean clipping = false;

        MeterBar(boolean vuScale) {
            this.vuScale = vuScale;
            setOpaque(false);
            setPreferredSize(new Dimension(160, 14));
            setMinimumSize(new Dimension(80, 12));
        }

        void setNormalized(double norm, boolean clip) {
            double clamped = Math.clamp(norm, 0.0, 1.0);
            this.value = clamped;
            this.clipping = clip;
            if (clamped >= this.peak) {
                this.peak = clamped;
            } else {
                this.peak = Math.max(clamped, this.peak - 0.025);
            }
            repaint();
        }

        void reset() {
            this.value = 0.0;
            this.peak = 0.0;
            this.clipping = false;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int y = Math.max(1, (h - 10) / 2);
                int barH = Math.min(10, h - 2);

                g2.setColor(ThemeSupport.BG_APP);
                g2.fillRoundRect(0, y, w, barH, 4, 4);
                g2.setColor(ThemeSupport.BORDER_SUBTLE);
                g2.drawRoundRect(0, y, w - 1, barH - 1, 4, 4);

                int fillW = (int) Math.round(value * (w - 2));
                if (fillW > 0) {
                    Color fillCol;
                    if (clipping || (vuScale && value > 0.85)) {
                        fillCol = COL_RED;
                    } else if (vuScale && value > 0.72) {
                        fillCol = ThemeSupport.ACCENT_AMBER;
                    } else if (vuScale && value >= 0.58) {
                        fillCol = COL_GREEN;
                    } else {
                        fillCol = ThemeSupport.ACCENT_TEAL;
                    }
                    g2.setColor(fillCol);
                    g2.fillRoundRect(1, y + 1, fillW, Math.max(1, barH - 2), 3, 3);
                }

                // Peak hold marker
                if (peak > 0.02) {
                    int px = Math.clamp((int) Math.round(peak * (w - 2)), 1, w - 2);
                    g2.setColor(Color.WHITE);
                    g2.fillRect(px, y + 1, 2, Math.max(1, barH - 2));
                }

                // Fractal 0 dB red reference line (at 20/30 = 66.7% of -20..+10 dB VU scale)
                if (vuScale) {
                    int zeroX = (int) Math.round((20.0 / 30.0) * (w - 2));
                    g2.setColor(COL_RED);
                    g2.fillRect(zeroX, Math.max(0, y - 1), 2, Math.min(h, barH + 2));
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
