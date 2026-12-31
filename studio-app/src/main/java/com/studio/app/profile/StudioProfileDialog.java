package com.studio.app.profile;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;

import com.mrt3.control.ui.ThemeSupport;

/**
 * Modal Save / Load dialogs for {@link StudioProfileSnapshot}s
 * (bundling Chord View pinned voicings, Harmonic track/arrangement, MRT3 Console, and Prompt Roulette).
 */
public final class StudioProfileDialog {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private StudioProfileDialog() {
    }

    public static void openSaveDialog(Window owner, StudioProfileManager manager, String suggestedTitle) {
        if (manager == null) {
            return;
        }
        String defaultName = !"Session".equals(manager.activeProfileName())
                ? manager.activeProfileName()
                : (suggestedTitle != null && !suggestedTitle.isBlank() ? suggestedTitle : "My Jam Profile");

        JDialog dialog = new JDialog(owner, "Save Studio Profile", JDialog.ModalityType.APPLICATION_MODAL);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));

        StudioProfileSnapshot preview = manager.captureCurrent(defaultName);

        JPanel form = new JPanel(new BorderLayout(8, 8));
        JTextField nameField = new JTextField(defaultName, 28);
        JPanel nameRow = new JPanel(new BorderLayout(8, 0));
        nameRow.add(new JLabel("Profile name:"), BorderLayout.WEST);
        nameRow.add(nameField, BorderLayout.CENTER);

        JLabel summary = new JLabel("Includes: " + preview.shortSummary());
        summary.setForeground(ThemeSupport.ACCENT_TEAL);
        summary.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        JLabel pathHint = new JLabel("Saved to: " + manager.store().profilesDir());
        pathHint.setForeground(ThemeSupport.TEXT_MUTED);

        form.add(nameRow, BorderLayout.NORTH);
        form.add(summary, BorderLayout.CENTER);
        form.add(pathHint, BorderLayout.SOUTH);

        JButton saveBtn = new JButton("Save Profile");
        JButton cancelBtn = new JButton("Cancel");
        saveBtn.addActionListener(e -> {
            String name = nameField.getText().strip();
            if (name.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "Enter a profile name.", "Save Profile",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            try {
                manager.saveNamedProfile(name);
                dialog.dispose();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(dialog, "Could not save profile:\n" + ex.getMessage(),
                        "Save Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        cancelBtn.addActionListener(e -> dialog.dispose());

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.add(cancelBtn);
        btns.add(saveBtn);

        root.add(form, BorderLayout.CENTER);
        root.add(btns, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(saveBtn);
        dialog.pack();
        dialog.setMinimumSize(dialog.getSize());
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    public static void openLoadDialog(Window owner, StudioProfileManager manager) {
        if (manager == null) {
            return;
        }
        JDialog dialog = new JDialog(owner, "Load Studio Profile", JDialog.ModalityType.APPLICATION_MODAL);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));

        DefaultListModel<StudioProfileSnapshot> model = new DefaultListModel<>();
        List<StudioProfileSnapshot> profiles = manager.listProfiles();
        for (StudioProfileSnapshot p : profiles) {
            model.addElement(p);
        }

        JList<StudioProfileSnapshot> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    JList<?> l, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(l, value, index, isSelected, cellHasFocus);
                if (value instanceof StudioProfileSnapshot p) {
                    String when = p.savedAtEpochMs() > 0L
                            ? TIME_FMT.format(Instant.ofEpochMilli(p.savedAtEpochMs())) : "";
                    setText("<html><b>" + escape(p.name()) + "</b> &nbsp;<span style='color:#8899aa'>"
                            + escape(when) + "</span><br><span style='color:#77bbcc'>"
                            + escape(p.shortSummary()) + "</span></html>");
                    setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
                }
                return this;
            }
        });
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
        }

        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(540, 260));

        JCheckBox switchModelCheck = new JCheckBox("Switch MRT3 model in Hello A2A if different", false);
        JCheckBox applyFm9Check = new JCheckBox(
                "Also apply saved FM9 volatile rig layout & tone (edit buffer only)", false);
        StudioProfileSnapshot initialSel = list.getSelectedValue();
        boolean initialHasFm9 = initialSel != null && initialSel.fm9Rig() != null && !initialSel.fm9Rig().isEmpty();
        applyFm9Check.setEnabled(initialHasFm9);
        applyFm9Check.setToolTipText(
                "Restores the saved 6×14 FM9 grid & 4-channel block buffers purely into volatile RAM (Undo is armed first)");

        JPanel optionsPanel = new JPanel();
        optionsPanel.setLayout(new BoxLayout(optionsPanel, BoxLayout.Y_AXIS));
        optionsPanel.add(switchModelCheck);
        optionsPanel.add(applyFm9Check);

        JLabel emptyHint = new JLabel(profiles.isEmpty()
                ? "No saved profiles yet — use Studio -> Save Profile (⌘S) to save your current jam & pinned chords."
                : "Restores pinned chord voicings, harmonic track/arrangement, MRT3 console, and Prompt Roulette filters.");
        emptyHint.setForeground(ThemeSupport.TEXT_MUTED);

        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.add(emptyHint, BorderLayout.NORTH);
        center.add(scroll, BorderLayout.CENTER);
        center.add(optionsPanel, BorderLayout.SOUTH);

        JButton loadBtn = new JButton("Load Profile");
        JButton deleteBtn = new JButton("Delete");
        JButton cancelBtn = new JButton("Cancel");
        loadBtn.setEnabled(!profiles.isEmpty());
        deleteBtn.setEnabled(!profiles.isEmpty());

        list.addListSelectionListener(e -> {
            StudioProfileSnapshot sel = list.getSelectedValue();
            boolean hasSel = sel != null;
            boolean hasFm9 = hasSel && sel.fm9Rig() != null && !sel.fm9Rig().isEmpty();
            loadBtn.setEnabled(hasSel);
            deleteBtn.setEnabled(hasSel);
            applyFm9Check.setEnabled(hasFm9);
            if (!hasFm9) {
                applyFm9Check.setSelected(false);
            }
        });

        loadBtn.addActionListener(e -> {
            StudioProfileSnapshot sel = list.getSelectedValue();
            if (sel != null) {
                manager.loadProfileAsync(
                        sel, switchModelCheck.isSelected(), applyFm9Check.isSelected(), null);
                dialog.dispose();
            }
        });
        deleteBtn.addActionListener(e -> {
            StudioProfileSnapshot sel = list.getSelectedValue();
            if (sel != null) {
                try {
                    manager.deleteProfile(sel.profileId());
                    model.removeElement(sel);
                } catch (IOException ex) {
                    JOptionPane.showMessageDialog(dialog, "Could not delete profile:\n" + ex.getMessage(),
                            "Delete Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        });
        cancelBtn.addActionListener(e -> dialog.dispose());

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.add(deleteBtn);
        btns.add(cancelBtn);
        btns.add(loadBtn);

        root.add(center, BorderLayout.CENTER);
        root.add(btns, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(loadBtn);
        dialog.pack();
        dialog.setMinimumSize(dialog.getSize());
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
