package com.studio.app;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import com.studio.events.StudioSettings;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.MonitorBusPumper;
import com.studio.harmonic.realloops.PcmAudioSink;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;

/**
 * Compact modal dialog for calibrating live Conductor, Ghost Anchor, and Real Loops Phase 2
 * settings stored in {@code ~/.practice-studio/studio.json} and applying them immediately.
 */
public final class StudioConductorSettingsDialog {

    private StudioConductorSettingsDialog() {
    }

    public static void open(
            Window owner,
            Path settingsFile,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            RealLoopLibraryRepository realLoopsRepo,
            Runnable onRealLoopsRescan
    ) {
        Path targetFile = settingsFile != null ? settingsFile : StudioSettings.defaultSettingsFile();
        StudioSettings current = StudioSettings.loadOrDefault(targetFile);

        JSpinner leadSpinner = new JSpinner(new SpinnerNumberModel(
                (int) current.sectionSwitchLeadMillis(), 0, 1500, 10));
        leadSpinner.setToolTipText("How early (ms) before the loop wrap ChordPulse loads the queued section.");

        JSpinner chordsLevelSpinner = new JSpinner(new SpinnerNumberModel(
                current.ghostAnchorChordsLevel(), 0.10, 1.00, 0.05));
        chordsLevelSpinner.setToolTipText("ChordPulse Chords fader level (0.10..1.00) when Ghost Anchor is ON.");

        JSpinner playheadOffsetSpinner = new JSpinner(new SpinnerNumberModel(
                (int) current.playheadOffsetMillis(), -500, 500, 10));
        playheadOffsetSpinner.setToolTipText("Visual playhead alignment offset (ms) relative to ChordPulse audio.");

        JTextField realLoopsDirField = new JTextField(current.realLoopsDir(), 28);
        realLoopsDirField.setToolTipText("Root directory scanned for Real Loops track.json bundles.");

        List<String> devices = coordinator != null
                ? coordinator.listAudioOutputDevices()
                : List.of(PcmAudioSink.SYSTEM_DEFAULT_DEVICE);

        JComboBox<String> audioDeviceCombo = new JComboBox<>();
        for (String d : devices) {
            audioDeviceCombo.addItem(d);
        }
        String savedDev = current.realLoopsAudioDevice().isBlank()
                ? PcmAudioSink.SYSTEM_DEFAULT_DEVICE
                : current.realLoopsAudioDevice();
        if (!devices.contains(savedDev)) {
            audioDeviceCombo.addItem(savedDev);
        }
        audioDeviceCombo.setSelectedItem(savedDev);

        JSpinner realGainSpinner = new JSpinner(new SpinnerNumberModel(
                current.realLoopsGainDb(), -18.0, 6.0, 1.0));

        JComboBox<String> monitorDeviceCombo = new JComboBox<>();
        monitorDeviceCombo.addItem(MonitorBusPumper.OFF_DEVICE);
        for (String d : devices) {
            monitorDeviceCombo.addItem(d);
        }
        String savedMon = current.realLoopsMonitorDevice().isBlank()
                ? MonitorBusPumper.OFF_DEVICE
                : current.realLoopsMonitorDevice();
        if (!MonitorBusPumper.OFF_DEVICE.equals(savedMon) && !devices.contains(savedMon)) {
            monitorDeviceCombo.addItem(savedMon);
        }
        monitorDeviceCombo.setSelectedItem(savedMon);

        JSpinner monitorGainSpinner = new JSpinner(new SpinnerNumberModel(
                current.realLoopsMonitorGainDb(), -48.0, 0.0, 1.0));
        monitorGainSpinner.setToolTipText("Default Room Monitor gain (-48 to 0 dB; sweet spot -9 to -18 dB).");

        JSpinner wanderCorridorSpinner = new JSpinner(new SpinnerNumberModel(
                current.realLoopsWanderCorridorPct(), 1.0, 12.0, 0.5));
        wanderCorridorSpinner.setToolTipText("Max ±% BPM wander corridor in Real Loops Type-II Wander mode.");

        JCheckBox ghostDefaultCheck = new JCheckBox("Enable Ghost Anchor (Chords Only) at launch",
                current.ghostAnchorDefaultOn());
        JCheckBox preSwellDefaultCheck = new JCheckBox("Enable Pre-Swell MRT3 Ladder on Queue by default",
                current.preSwellLadderOnQueue());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 16, 10, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 8);
        c.anchor = GridBagConstraints.WEST;

        int row = 0;
        addRow(form, c, row++, "Section switch lead (ms):", leadSpinner);
        addRow(form, c, row++, "Ghost Anchor chords level:", chordsLevelSpinner);
        addRow(form, c, row++, "Playhead offset (ms):", playheadOffsetSpinner);
        addRow(form, c, row++, "Real Loops library dir:", realLoopsDirField);
        addRow(form, c, row++, "Real Loops A2A Send output:", audioDeviceCombo);
        addRow(form, c, row++, "Real Loops A2A Send gain (dB):", realGainSpinner);
        addRow(form, c, row++, "Real Loops Room Monitor output:", monitorDeviceCombo);
        addRow(form, c, row++, "Real Loops Room Monitor gain (dB):", monitorGainSpinner);
        addRow(form, c, row++, "Type-II Wander corridor (±%):", wanderCorridorSpinner);

        c.gridx = 0;
        c.gridy = row++;
        c.gridwidth = 2;
        c.insets = new Insets(10, 4, 2, 4);
        form.add(ghostDefaultCheck, c);

        c.gridy = row++;
        c.insets = new Insets(2, 4, 6, 4);
        form.add(preSwellDefaultCheck, c);

        JLabel fileHint = new JLabel("Saved to: " + targetFile);
        fileHint.setEnabled(false);
        c.gridy = row;
        c.insets = new Insets(8, 4, 2, 4);
        form.add(fileHint, c);

        JDialog dialog = new JDialog(owner, "Conductor, Timing & Real Loops Settings",
                JDialog.ModalityType.APPLICATION_MODAL);
        JButton ok = new JButton("Save & Apply");
        JButton cancel = new JButton("Cancel");

        ok.addActionListener(e -> {
            long leadMs = ((Number) leadSpinner.getValue()).longValue();
            double chordsLvl = ((Number) chordsLevelSpinner.getValue()).doubleValue();
            long offsetMs = ((Number) playheadOffsetSpinner.getValue()).longValue();
            boolean ghostDefault = ghostDefaultCheck.isSelected();
            boolean preSwellDefault = preSwellDefaultCheck.isSelected();
            String loopsDir = realLoopsDirField.getText().strip();
            String chosenDev = (String) audioDeviceCombo.getSelectedItem();
            String saveDev = (chosenDev == null || PcmAudioSink.SYSTEM_DEFAULT_DEVICE.equals(chosenDev))
                    ? "" : chosenDev;
            double realGain = ((Number) realGainSpinner.getValue()).doubleValue();
            String chosenMon = (String) monitorDeviceCombo.getSelectedItem();
            String saveMon = (chosenMon == null || MonitorBusPumper.OFF_DEVICE.equals(chosenMon))
                    ? "" : chosenMon;
            double monGain = ((Number) monitorGainSpinner.getValue()).doubleValue();
            double wanderPct = ((Number) wanderCorridorSpinner.getValue()).doubleValue();

            StudioSettings updated = buildUpdatedSettings(
                    current, offsetMs, leadMs, ghostDefault, chordsLvl, preSwellDefault,
                    loopsDir, saveDev, realGain, saveMon, monGain,
                    coordinator != null && coordinator.realLooper().isMonitorMuted(), wanderPct);
            try {
                updated.save(targetFile);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(dialog,
                        "Could not save settings:\n" + ex.getMessage(),
                        "Settings Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            if (coordinator != null) {
                coordinator.chordPulse().setSectionSwitchLeadMillis(leadMs);
                coordinator.chordPulse().setGhostAnchorChordsLevel(chordsLvl);
                coordinator.chordPulse().setPlayheadOffsetMillis(offsetMs);
                coordinator.setPreSwellOnQueue(preSwellDefault);
                coordinator.setRealLoopsGainDb(realGain);
                try {
                    coordinator.setRealLoopsAudioDevice(chosenDev);
                } catch (IOException ignored) {
                }
                coordinator.setRealLoopsMonitorGainDb(monGain);
                coordinator.setRealLoopsMonitorDevice(saveMon);
            }
            if (tempoConductor != null) {
                tempoConductor.setWanderCorridorPct(wanderPct);
            }
            if (realLoopsRepo != null && !loopsDir.isBlank()) {
                Path fallbackPoc = Path.of(current.mrt3RepoDir()).resolve("data/eval/elevated_poc");
                realLoopsRepo.setScanRoots(Path.of(loopsDir), List.of(fallbackPoc));
                if (onRealLoopsRescan != null) {
                    onRealLoopsRescan.run();
                }
            }
            dialog.dispose();
        });
        cancel.addActionListener(e -> dialog.dispose());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 12));
        buttons.add(cancel);
        buttons.add(ok);

        JPanel root = new JPanel(new BorderLayout());
        root.add(form, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(ok);
        dialog.pack();
        dialog.setMinimumSize(dialog.getSize());
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    /** Preserves all non-dialog fields (including FM9 Musical Sync prefs) when saving Conductor settings. */
    static StudioSettings buildUpdatedSettings(
            StudioSettings current,
            long offsetMs,
            long leadMs,
            boolean ghostDefault,
            double chordsLvl,
            boolean preSwellDefault,
            String loopsDir,
            String saveDev,
            double realGain,
            String saveMon,
            double monGain,
            boolean monitorMuted,
            double wanderPct
    ) {
        return new StudioSettings(
                current.chordPulseUrl(),
                current.mrtBridgePort(),
                current.musicCoCaSidecarPort(),
                current.mrt3RepoDir(),
                current.promptIndexDbPath(),
                current.a2aPresetsDir(),
                current.helloA2aAppPath(),
                current.jamDeckCorpusPath(),
                offsetMs,
                current.playheadLoopsWholePage(),
                current.minimizeChordPulseOnConnect(),
                leadMs,
                ghostDefault,
                chordsLvl,
                preSwellDefault,
                loopsDir,
                saveDev,
                current.realLoopsDefaultStemMix(),
                realGain,
                saveMon,
                monGain,
                monitorMuted,
                wanderPct,
                current.rouletteNearBpmEnabled(),
                current.rouletteNearBpmTolerance(),
                current.fm9SyncBpmEnabled(),
                current.fm9HeadphonesMode(),
                current.fm9SyncKeyEnabled(),
                current.fm9PitchSyncMode(),
                current.fm9ResonatorSyncMode(),
                current.fm9SynthSyncMode(),
                current.fm9ResonatorRegister(),
                current.fm9SynthRegister(),
                current.fm9ResonatorSkipShortChords(),
                current.fm9MultitapSyncMode(),
                current.fm9AuxSyncMode()
        );
    }

    private static void addRow(JPanel panel, GridBagConstraints c, int row, String label, JComponent field) {
        c.gridwidth = 1;
        c.gridx = 0;
        c.gridy = row;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(label), c);

        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, c);
    }
}
