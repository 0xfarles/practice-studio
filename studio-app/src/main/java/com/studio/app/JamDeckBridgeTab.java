package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

import com.jamdeck.core.model.Progression;
import com.jamdeck.ui.JamDeckPanel;
import com.javabot.cp.style.CpStyle;
import com.mrt3.control.api.MrtDriver;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.harmonic.JamDeckToCpsAdapter;
import com.studio.harmonic.StudioHarmonicCoordinator;

/**
 * Tab 3 — Wraps {@link JamDeckPanel} with a lightweight studio bridge bar that
 * pushes any rolled or mutated Jam Deck vamp straight into ChordPulse ({@code .cps})
 * or sends its harmonic vibe as a live text prompt into MRT3 Hello A2A.
 */
public final class JamDeckBridgeTab extends JPanel {

    private final JamDeckPanel jamDeckPanel;
    private final StudioHarmonicCoordinator coordinator;
    private final MrtDriver mrtDriver;
    private final Runnable switchToPerformance;

    private final JComboBox<Integer> beatsPerChordBox = new JComboBox<>(new Integer[]{2, 4, 8});
    private final JComboBox<CpStyle> styleBox = new JComboBox<>();
    private final JSpinner bpmSpinner = new JSpinner(new SpinnerNumberModel(104, 30, 220, 1));
    private final JCheckBox autoSwitchCheck = new JCheckBox("Jump to Performance", true);
    private final JLabel feedbackLabel = new JLabel("Roll any vamp below and push straight to ChordPulse");

    public JamDeckBridgeTab(
            JamDeckPanel jamDeckPanel,
            StudioHarmonicCoordinator coordinator,
            MrtDriver mrtDriver,
            Runnable switchToPerformance
    ) {
        super(new BorderLayout(0, 6));
        this.jamDeckPanel = jamDeckPanel;
        this.coordinator = coordinator;
        this.mrtDriver = mrtDriver;
        this.switchToPerformance = switchToPerformance;

        setBackground(ThemeSupport.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 6, 10));

        beatsPerChordBox.setSelectedItem(4);
        populateStyles();

        add(buildBridgeBar(), BorderLayout.NORTH);
        add(jamDeckPanel, BorderLayout.CENTER);

        // Publish initial Jam Deck focus so Main Performance View has an immediate chord context
        Progression initial = jamDeckPanel.currentProgression();
        if (initial != null) {
            bpmSpinner.setValue(Math.clamp(initial.bpm(), 30, 220));
            coordinator.publishManualJamDeckFocus(initial, jamDeckPanel.focusedChordIndex());
        }
    }

    public JamDeckPanel jamDeckPanel() {
        return jamDeckPanel;
    }

    /** Programmatic helper for tests and button clicks: compiles &amp; loads current Jam Deck vamp into ChordPulse. */
    public JamDeckToCpsAdapter.CompiledJamVamp pushCurrentVampToChordPulse(boolean autoPlay) {
        Progression prog = jamDeckPanel.currentProgression();
        if (prog == null) {
            feedbackLabel.setText("No Jam Deck progression loaded.");
            return null;
        }
        CpStyle style = (CpStyle) styleBox.getSelectedItem();
        int styleId = style != null ? style.id() : 0;
        int bpm = ((Number) bpmSpinner.getValue()).intValue();
        int beats = (Integer) beatsPerChordBox.getSelectedItem();

        JamDeckToCpsAdapter.CompiledJamVamp compiled =
                coordinator.loadJamDeckProgression(prog, styleId, bpm, beats, autoPlay);
        feedbackLabel.setText(String.format("Loaded '%s' (%d bars @ %d BPM) -> ChordPulse",
                compiled.sanitizedTitle(), compiled.playedForm().bars(), compiled.bpm()));
        if (autoSwitchCheck.isSelected() && switchToPerformance != null) {
            switchToPerformance.run();
        }
        return compiled;
    }

    private JPanel buildBridgeBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setBackground(ThemeSupport.BG_CARD);
        bar.setBorder(ThemeSupport.cardBorder());

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        left.setOpaque(false);

        JLabel title = new JLabel("STUDIO BRIDGE:");
        title.setForeground(ThemeSupport.ACCENT_TEAL);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 11.5f));

        styleBox.setPreferredSize(new Dimension(190, 26));
        styleBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof CpStyle s) {
                    setText(s.name() + " (" + s.defaultBpm() + ")");
                }
                return this;
            }
        });
        bpmSpinner.setPreferredSize(new Dimension(66, 26));
        autoSwitchCheck.setOpaque(false);
        autoSwitchCheck.setForeground(ThemeSupport.TEXT_MUTED);

        JButton playCpBtn = new JButton("Play in ChordPulse");
        playCpBtn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 45));
        playCpBtn.setForeground(ThemeSupport.TEXT_PRIMARY);
        playCpBtn.addActionListener(e -> pushCurrentVampToChordPulse(true));

        JButton pushMrtBtn = new JButton("Vibe -> MRT3");
        pushMrtBtn.addActionListener(e -> pushVibeToMrt());

        left.add(title);
        left.add(new JLabel("Beats:"));
        left.add(beatsPerChordBox);
        left.add(new JLabel("Style:"));
        left.add(styleBox);
        left.add(new JLabel("BPM:"));
        left.add(bpmSpinner);
        left.add(playCpBtn);
        left.add(pushMrtBtn);
        left.add(autoSwitchCheck);

        feedbackLabel.setForeground(ThemeSupport.TEXT_MUTED);
        feedbackLabel.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        bar.add(left, BorderLayout.WEST);
        bar.add(feedbackLabel, BorderLayout.CENTER);
        return bar;
    }

    private void pushVibeToMrt() {
        Progression prog = jamDeckPanel.currentProgression();
        if (prog == null) {
            return;
        }
        int bpm = ((Number) bpmSpinner.getValue()).intValue();
        String prompt = prog.tonalCenter().keyDisplayName() + " " + prog.mode().displayName()
                + " jam band groove, " + prog.chordSummary() + ", " + bpm + " BPM";
        mrtDriver.submit(api -> api.prompt(prompt), reply -> feedbackLabel.setText(
                reply.ok() ? "Sent MRT3 prompt: " + prompt : "MRT3 prompt failed: " + reply.describe()));
    }

    private void populateStyles() {
        CpStyle preferred = null;
        for (CpStyle s : coordinator.styleCatalog().withBeatsPerBar(4)) {
            styleBox.addItem(s);
            if (preferred == null && s.category().toLowerCase().contains("funk")) {
                preferred = s;
            }
        }
        if (preferred != null) {
            styleBox.setSelectedItem(preferred);
        }
    }
}
