package com.studio.app.chords;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.ChordVoicingService.ChordIdentity;
import com.studio.events.ActiveChord;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.events.ChordVoicingConfig;

/**
 * Non-modal floating per-chord voicing configuration popup locked strictly to one
 * {@link ChordIdentity} even while live playback advances underneath.
 *
 * <p>Allows configuring per-chord Triad / Upper 3–5–7 / Shell / Sus / Full overrides,
 * string-set &amp; fret-zone filters, 1-click {@code ★ Pin} promotion to the live
 * conveyor row, {@code ✕ Hide} for unwanted grips, and live-validated custom fret input.
 */
public final class ChordVoicingConfigPopup extends JDialog {

    private record ChoiceItem(String key, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private static final ChoiceItem[] MODE_ITEMS = {
            new ChoiceItem("", "Use Profile Default"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_SMART_SMALL, "Smart Small (7th + Triads)"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_CORE_TRIADS, "Core Triads (R-3-5)"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_UPPER_TRIADS, "Upper Triads (3-5-7)"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_SHELLS, "Shells (R-3-7)"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_SUS, "Sus (Sus2 / Sus4 / 7sus4)"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_FULL, "Full Grips"),
            new ChoiceItem(ChordViewProfileSnapshot.MODE_ALL, "All Voicings")
    };

    private static final ChoiceItem[] STRING_SET_ITEMS = {
            new ChoiceItem("", "Use Profile Default"),
            new ChoiceItem("all", "All String Sets"),
            new ChoiceItem("top_3", "G-B-e (Top 3)"),
            new ChoiceItem("mid_3", "D-G-B (Mid 3)"),
            new ChoiceItem("low_mid_3", "A-D-G (Low-Mid 3)"),
            new ChoiceItem("bottom_3", "E-A-D (Bass 3)"),
            new ChoiceItem("shells", "Shells (E/A-D-G)")
    };

    private static final ChoiceItem[] ZONE_ITEMS = {
            new ChoiceItem("", "Use Default (All Frets)"),
            new ChoiceItem("all", "All Frets (0–15)"),
            new ChoiceItem("0-4", "Open / Frets 0–4"),
            new ChoiceItem("5-8", "Frets 5–8"),
            new ChoiceItem("7-12", "Frets 7–12"),
            new ChoiceItem("9-15", "Frets 9–15")
    };

    private static final ChoiceItem[] SUS_ITEMS = {
            new ChoiceItem("", "Inherit"),
            new ChoiceItem("on", "On"),
            new ChoiceItem("off", "Off")
    };

    private final ChordVoicingService service;
    private final ChordIdentity identity;

    private final JComboBox<ChoiceItem> modeCombo = new JComboBox<>(MODE_ITEMS);
    private final JComboBox<ChoiceItem> stringSetCombo = new JComboBox<>(STRING_SET_ITEMS);
    private final JComboBox<ChoiceItem> zoneCombo = new JComboBox<>(ZONE_ITEMS);
    private final JComboBox<ChoiceItem> susCombo = new JComboBox<>(SUS_ITEMS);
    private final JCheckBox showHiddenCheck = new JCheckBox("Show Hidden");
    private final JLabel pinnedSummaryLabel = new JLabel();
    private final JPanel galleryGrid = new JPanel(new GridLayout(0, 5, 8, 8));

    private final JTextField customFretsField = new JTextField(12);
    private final JCheckBox trustedOverrideCheck = new JCheckBox("Allow override");
    private final JLabel feedbackLabel = new JLabel(" ");

    private boolean syncing;

    public ChordVoicingConfigPopup(
            Window owner,
            ChordVoicingService service,
            ActiveChord chord,
            Component anchor
    ) {
        super(owner, "Configure Voicings — " + chord.symbol(), ModalityType.MODELESS);
        this.service = Objects.requireNonNull(service, "service");
        this.identity = ChordVoicingService.resolveIdentity(chord);

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(ThemeSupport.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        root.add(buildHeader(chord), BorderLayout.NORTH);
        root.add(buildGalleryScroll(), BorderLayout.CENTER);
        root.add(buildFooter(), BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(
                e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        syncControlsFromService();
        wireControls();
        rebuildGallery();

        setPreferredSize(new Dimension(690, 520));
        pack();
        setMinimumSize(new Dimension(560, 420));
        if (anchor != null && anchor.isShowing()) {
            setLocationRelativeTo(anchor);
        } else {
            setLocationRelativeTo(owner);
        }
    }

    public ChordIdentity targetIdentity() {
        return identity;
    }

    private JPanel buildHeader(ActiveChord chord) {
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setBackground(ThemeSupport.BG_CARD);
        header.setBorder(ThemeSupport.cardBorder());

        // Row 1: Chord title + tones + legend + actions
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);

        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleBox.setOpaque(false);
        JLabel sym = new JLabel(identity.displaySymbol());
        sym.setFont(sym.getFont().deriveFont(Font.BOLD, 20f));
        sym.setForeground(ThemeSupport.TEXT_PRIMARY);

        String tones = chord.chordTonePitchClasses().stream()
                .map(ActiveChord::pitchName)
                .reduce((a, b) -> a + " · " + b)
                .orElse("");
        JLabel tonesLbl = new JLabel("(" + tones + ")");
        tonesLbl.setForeground(ThemeSupport.TEXT_MUTED);
        tonesLbl.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));

        pinnedSummaryLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        pinnedSummaryLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));

        titleBox.add(sym);
        titleBox.add(tonesLbl);
        titleBox.add(Box.createHorizontalStrut(6));
        titleBox.add(pinnedSummaryLabel);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        rightBtns.setOpaque(false);
        JButton unpinBtn = new JButton("Unpin");
        unpinBtn.setFocusable(false);
        unpinBtn.addActionListener(e -> {
            service.unpinChord(identity);
            syncControlsFromService();
            rebuildGallery();
            feedbackLabel.setText("Cleared pin for " + identity.displaySymbol() + " (using voice-led default).");
        });
        JButton resetBtn = new JButton("Reset Chord");
        resetBtn.setFocusable(false);
        resetBtn.addActionListener(e -> {
            service.resetChordConfig(identity);
            syncControlsFromService();
            rebuildGallery();
            feedbackLabel.setText("Reset all per-chord overrides & pins for " + identity.displaySymbol() + ".");
        });
        rightBtns.add(unpinBtn);
        rightBtns.add(resetBtn);

        top.add(titleBox, BorderLayout.WEST);
        top.add(rightBtns, BorderLayout.EAST);

        // Row 2: Per-chord overrides (persisted in Studio Profile Snapshot!)
        JPanel overrides = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        overrides.setOpaque(false);
        overrides.add(mutedLabel("View:"));
        overrides.add(modeCombo);
        overrides.add(mutedLabel("Strings:"));
        overrides.add(stringSetCombo);
        overrides.add(mutedLabel("Zone:"));
        overrides.add(zoneCombo);
        overrides.add(mutedLabel("+Sus:"));
        overrides.add(susCombo);
        showHiddenCheck.setOpaque(false);
        showHiddenCheck.setForeground(ThemeSupport.TEXT_MUTED);
        overrides.add(showHiddenCheck);

        // Row 3: Legend
        JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 9, 0));
        legend.setOpaque(false);
        legend.add(colorKey("● Root", ThemeSupport.ACCENT_TEAL));
        legend.add(colorKey("● 3rd/7th", ThemeSupport.ACCENT_AMBER));
        legend.add(colorKey("● Sus/Ext", ThemeSupport.ACCENT_VIOLET));
        legend.add(colorKey("◆ H/P Fill", StudioChordBoxPainter.EMBELLISH_SKY));
        legend.add(colorKey("◆ ★ Money", StudioChordBoxPainter.EMBELLISH_MONEY));
        legend.add(colorKey("◇ b3→3 Blues", StudioChordBoxPainter.EMBELLISH_BLUES));
        legend.add(mutedLabel("Click box to ★ Pin · ✕ hides"));

        header.add(top, BorderLayout.NORTH);
        header.add(overrides, BorderLayout.CENTER);
        header.add(legend, BorderLayout.SOUTH);
        return header;
    }

    private JScrollPane buildGalleryScroll() {
        galleryGrid.setBackground(ThemeSupport.BG_APP);
        galleryGrid.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(ThemeSupport.BG_APP);
        wrapper.add(galleryGrid, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(wrapper);
        scroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true));
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(0, 4));
        footer.setBackground(ThemeSupport.BG_CARD);
        footer.setBorder(ThemeSupport.cardBorder());

        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row.setOpaque(false);
        customFretsField.putClientProperty("JTextField.placeholderText", "e.g. x-x-x-4-5-4");
        trustedOverrideCheck.setOpaque(false);
        trustedOverrideCheck.setForeground(ThemeSupport.TEXT_MUTED);
        trustedOverrideCheck.setToolTipText("Allow wide stretches or non-standard physical grips");
        JButton pinCustomBtn = new JButton("+ Pin Custom");
        pinCustomBtn.setFocusable(false);
        pinCustomBtn.addActionListener(e -> submitCustomGrip());
        customFretsField.addActionListener(e -> submitCustomGrip());

        JButton doneBtn = new JButton("Done");
        doneBtn.setFocusable(false);
        doneBtn.addActionListener(e -> dispose());

        row.add(mutedLabel("Custom grip:"));
        row.add(customFretsField);
        row.add(trustedOverrideCheck);
        row.add(pinCustomBtn);

        JPanel bottomBar = new JPanel(new BorderLayout(8, 0));
        bottomBar.setOpaque(false);
        feedbackLabel.setForeground(ThemeSupport.TEXT_MUTED);
        feedbackLabel.setFont(feedbackLabel.getFont().deriveFont(Font.PLAIN, 11.5f));
        bottomBar.add(feedbackLabel, BorderLayout.CENTER);
        bottomBar.add(doneBtn, BorderLayout.EAST);

        footer.add(row, BorderLayout.NORTH);
        footer.add(bottomBar, BorderLayout.SOUTH);
        return footer;
    }

    private void submitCustomGrip() {
        var res = service.validateAndPinCustomFrets(
                identity, customFretsField.getText(), trustedOverrideCheck.isSelected());
        feedbackLabel.setForeground(res.ok() ? ThemeSupport.ACCENT_TEAL : ThemeSupport.ACCENT_AMBER);
        feedbackLabel.setText(res.message());
        if (res.ok()) {
            customFretsField.setText("");
            syncControlsFromService();
            rebuildGallery();
        }
    }

    private void wireControls() {
        Runnable applyOverrides = () -> {
            if (syncing) {
                return;
            }
            ChoiceItem m = (ChoiceItem) modeCombo.getSelectedItem();
            ChoiceItem s = (ChoiceItem) stringSetCombo.getSelectedItem();
            ChoiceItem z = (ChoiceItem) zoneCombo.getSelectedItem();
            ChoiceItem sus = (ChoiceItem) susCombo.getSelectedItem();
            Boolean susVal = sus == null || sus.key().isEmpty()
                    ? null : "on".equals(sus.key());
            service.setPerChordOverrides(
                    identity,
                    m == null ? "" : m.key(),
                    s == null ? "" : s.key(),
                    z == null ? "" : z.key(),
                    susVal
            );
            rebuildGallery();
        };
        modeCombo.addActionListener(e -> applyOverrides.run());
        stringSetCombo.addActionListener(e -> applyOverrides.run());
        zoneCombo.addActionListener(e -> applyOverrides.run());
        susCombo.addActionListener(e -> applyOverrides.run());
        showHiddenCheck.addActionListener(e -> rebuildGallery());
    }

    private void syncControlsFromService() {
        syncing = true;
        try {
            ChordVoicingConfig cfg = service.configFor(identity);
            selectChoice(modeCombo, cfg.viewModeOverride());
            selectChoice(stringSetCombo, cfg.stringSetOverride());
            selectChoice(zoneCombo, cfg.fretZoneOverride());
            selectChoice(susCombo, cfg.includeSusOverride() == null ? ""
                    : (cfg.includeSusOverride() ? "on" : "off"));

            if (cfg.hasPin()) {
                pinnedSummaryLabel.setText("★ Pinned: " + cfg.pinnedFrets()
                        + (cfg.pinnedLabel().isBlank() ? "" : " (" + cfg.pinnedLabel() + ")"));
            } else {
                pinnedSummaryLabel.setText("Auto (Voice-Led)");
            }
        } finally {
            syncing = false;
        }
    }

    private void rebuildGallery() {
        galleryGrid.removeAll();
        ChordVoicingConfig cfg = service.configFor(identity);
        String labels = service.captureSnapshot().dotLabels();
        List<VoicingOption> options = service.optionsForChord(identity, showHiddenCheck.isSelected());

        if (options.isEmpty()) {
            JLabel none = new JLabel("No voicings match these filters — try 'All Frets' or 'All Voicings'.");
            none.setForeground(ThemeSupport.TEXT_MUTED);
            galleryGrid.add(none);
        } else {
            for (VoicingOption opt : options) {
                boolean pinned = cfg.hasPin() && cfg.pinnedFrets().equals(opt.fretSignature());
                boolean hidden = cfg.hiddenFrets().contains(opt.fretSignature());
                galleryGrid.add(new VoicingTile(opt, labels, pinned, hidden));
            }
        }
        galleryGrid.revalidate();
        galleryGrid.repaint();
    }

    private static void selectChoice(JComboBox<ChoiceItem> box, String key) {
        String target = key == null ? "" : key;
        for (int i = 0; i < box.getItemCount(); i++) {
            ChoiceItem item = box.getItemAt(i);
            if (item != null && item.key().equalsIgnoreCase(target)) {
                box.setSelectedIndex(i);
                return;
            }
        }
        if (box.getItemCount() > 0) {
            box.setSelectedIndex(0);
        }
    }

    private static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(ThemeSupport.TEXT_MUTED);
        l.setFont(l.getFont().deriveFont(Font.PLAIN, 11.5f));
        return l;
    }

    private static JLabel colorKey(String text, Color color) {
        JLabel l = new JLabel(text);
        l.setForeground(color);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 11f));
        return l;
    }

    private final class VoicingTile extends JPanel {
        private final VoicingOption option;
        private final String labelMode;
        private final boolean pinned;
        private final boolean hidden;
        private boolean hovered;
        private Rectangle hideHit = new Rectangle();

        VoicingTile(VoicingOption option, String labelMode, boolean pinned, boolean hidden) {
            this.option = option;
            this.labelMode = labelMode;
            this.pinned = pinned;
            this.hidden = hidden;
            setPreferredSize(new Dimension(118, 140));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            List<EmbellishmentHint> tileHints = service.embellishmentsFor(option, identity, 3);
            String hp = ChordVoicingsTabPanel.formatEmbellishmentCues(tileHints);
            setToolTipText(option.detailNote() + "  [" + option.fretSignature() + "]"
                    + (hp.isEmpty() ? "" : "  |  H/P: " + hp));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    Point p = e.getPoint();
                    if (hideHit.contains(p)) {
                        service.toggleHideFrets(identity, option.fretSignature());
                        syncControlsFromService();
                        rebuildGallery();
                        feedbackLabel.setForeground(ThemeSupport.TEXT_MUTED);
                        feedbackLabel.setText((hidden ? "Restored " : "Hidden ") + option.fretSignature());
                    } else {
                        service.pinOption(identity, option);
                        syncControlsFromService();
                        rebuildGallery();
                        feedbackLabel.setForeground(ThemeSupport.ACCENT_TEAL);
                        feedbackLabel.setText("★ Pinned " + option.badge() + " (" + option.fretSignature()
                                + ") for " + identity.displaySymbol());
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                Color bg = pinned
                        ? ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 34)
                        : (hovered ? ThemeSupport.BG_ELEVATED : ThemeSupport.BG_CARD);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, w - 1, h - 1, 8, 8);
                g2.setColor(pinned ? ThemeSupport.ACCENT_TEAL
                        : (hovered ? ThemeSupport.ACCENT_BLUE : ThemeSupport.BORDER_SUBTLE));
                g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);

                // Top badge
                String badge = pinned ? "★ " + option.badge() : option.badge();
                g2.setFont(getFont().deriveFont(Font.BOLD, 10f));
                g2.setColor(pinned ? ThemeSupport.ACCENT_TEAL
                        : (hidden ? ThemeSupport.TEXT_MUTED : badgeColor(option.category())));
                FontMetrics fm = g2.getFontMetrics();
                String trimmed = fitText(badge, fm, w - 24);
                g2.drawString(trimmed, 6, 14);

                // Top-right hide / restore micro-button
                hideHit = new Rectangle(w - 18, 2, 16, 16);
                g2.setColor(hovered ? ThemeSupport.TEXT_PRIMARY : ThemeSupport.TEXT_MUTED);
                g2.setFont(getFont().deriveFont(Font.BOLD, 10f));
                g2.drawString(hidden ? "+" : "×", w - 13, 13);

                // Chord box (up to 3 playable H/P fills in enlarged popup tile)
                List<EmbellishmentHint> tileHints = service.embellishmentsFor(option, identity, 3);
                StudioChordBoxPainter.paint(g2, 4, 18, w - 8, h - 38, option, labelMode, hidden, tileHints);

                // Fret string caption
                g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
                g2.setColor(ThemeSupport.TEXT_MUTED);
                FontMetrics cfm = g2.getFontMetrics();
                String frets = option.fretSignature();
                g2.drawString(frets, (w - cfm.stringWidth(frets)) / 2, h - 6);
            } finally {
                g2.dispose();
            }
        }
    }

    static Color badgeColor(VoicingOption.Category cat) {
        return switch (cat) {
            case SHELL, UPPER_TRIAD -> ThemeSupport.ACCENT_AMBER;
            case SUS_TRIAD -> ThemeSupport.ACCENT_VIOLET;
            case CORE_TRIAD -> ThemeSupport.ACCENT_TEAL;
            case FULL, CUSTOM -> ThemeSupport.TEXT_PRIMARY;
        };
    }

    static String fitText(String text, FontMetrics fm, int maxWidth) {
        if (text == null || fm.stringWidth(text) <= maxWidth) {
            return text == null ? "" : text;
        }
        String s = text;
        while (s.length() > 2 && fm.stringWidth(s + "…") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "…";
    }
}
