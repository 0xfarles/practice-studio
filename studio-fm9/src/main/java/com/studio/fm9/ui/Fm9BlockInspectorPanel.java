package com.studio.fm9.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;

/**
 * Selected-block parameter inspector for the {@link Fm9RigTabPanel} workbench.
 *
 * <p>Displays subtype selector, Channel {@code A–D} buttons, Bypass toggle,
 * live vs. proposed values table, modifier pills, inline parameter editor bar,
 * and {@code blockdocs} {@code <functional>} / {@code <interdependencies>} prose.
 */
public final class Fm9BlockInspectorPanel extends JPanel {

    private record ParamRow(
            ParamSpec spec,
            String displayLabel,
            String liveFormatted,
            double liveNumeric,
            String proposedFormatted,
            String modifierSource,
            boolean activeOnSubtype
    ) {
    }

    private final Fm9WorkbenchController controller;

    // Header widgets
    private final JLabel blockTitleLabel = new JLabel("Select a block on the 6×14 grid");
    private final JLabel topologyBadge = new JLabel("");
    private final JComboBox<String> subtypeCombo = new JComboBox<>();
    private final JToggleButton[] channelBtns = new JToggleButton[4];
    private final JToggleButton bypassBtn = new JToggleButton("Engaged");

    // Filter bar
    private final JTextField searchField = new JTextField(14);
    private final JCheckBox activeOnlyCheck = new JCheckBox("Active Only", true);
    private final JCheckBox changedOnlyCheck = new JCheckBox("Changed in Plan", false);

    // Parameter table
    private final ParamTableModel tableModel = new ParamTableModel();
    private final JTable paramTable = new JTable(tableModel);

    // Inline quick-edit bar + blockdocs prose footer
    private final JLabel editParamLabel = new JLabel("Select a parameter row to inspect or edit");
    private final JSpinner editSpinner = new JSpinner(new SpinnerNumberModel(0.0, -1000.0, 20000.0, 0.1));
    private final JComboBox<String> editEnumCombo = new JComboBox<>();
    private final JButton applyEditBtn = new JButton("Apply");
    private final JTextArea blockDocsArea = new JTextArea(3, 40);

    private boolean syncingUi = false;
    private int currentEffectId = -1;
    private String currentFamily = "";
    private int currentInstance = 1;
    private ParamRow selectedParamRow;

    public Fm9BlockInspectorPanel(Fm9WorkbenchController controller) {
        super(new BorderLayout(0, 6));
        this.controller = controller;

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());

        add(buildHeader(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        wireControls();
    }

    private JPanel buildHeader() {
        JPanel top = new JPanel(new BorderLayout(0, 5));
        top.setOpaque(false);

        JPanel row1 = new JPanel(new BorderLayout(8, 0));
        row1.setOpaque(false);

        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleBox.setOpaque(false);
        blockTitleLabel.setFont(blockTitleLabel.getFont().deriveFont(Font.BOLD, 13f));
        blockTitleLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        topologyBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
        topologyBadge.setForeground(ThemeSupport.ACCENT_TEAL);
        titleBox.add(blockTitleLabel);
        titleBox.add(topologyBadge);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        controls.setOpaque(false);
        subtypeCombo.setPreferredSize(new Dimension(190, 24));
        subtypeCombo.setFocusable(false);
        controls.add(subtypeCombo);

        for (int i = 0; i < 4; i++) {
            String letter = String.valueOf((char) ('A' + i));
            JToggleButton cb = new JToggleButton(letter);
            cb.setFocusable(false);
            cb.setMargin(new java.awt.Insets(2, 6, 2, 6));
            cb.setFont(cb.getFont().deriveFont(Font.BOLD, 11f));
            channelBtns[i] = cb;
            controls.add(cb);
        }

        bypassBtn.setFocusable(false);
        bypassBtn.setFont(bypassBtn.getFont().deriveFont(Font.BOLD, 11f));
        controls.add(bypassBtn);

        row1.add(titleBox, BorderLayout.WEST);
        row1.add(controls, BorderLayout.EAST);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row2.setOpaque(false);
        JLabel fl = new JLabel("Filter:");
        fl.setForeground(ThemeSupport.TEXT_MUTED);
        activeOnlyCheck.setOpaque(false);
        activeOnlyCheck.setForeground(ThemeSupport.TEXT_MUTED);
        changedOnlyCheck.setOpaque(false);
        changedOnlyCheck.setForeground(ThemeSupport.TEXT_MUTED);
        row2.add(fl);
        row2.add(searchField);
        row2.add(activeOnlyCheck);
        row2.add(changedOnlyCheck);

        top.add(row1, BorderLayout.NORTH);
        top.add(row2, BorderLayout.SOUTH);
        return top;
    }

    private JScrollPane buildTableArea() {
        paramTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        paramTable.setRowHeight(22);
        paramTable.setShowHorizontalLines(true);
        paramTable.setGridColor(new Color(42, 50, 62));
        paramTable.setBackground(ThemeSupport.BG_APP);
        paramTable.setForeground(ThemeSupport.TEXT_PRIMARY);
        paramTable.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        paramTable.getTableHeader().setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));

        paramTable.getColumnModel().getColumn(0).setPreferredWidth(190);
        paramTable.getColumnModel().getColumn(1).setPreferredWidth(110);
        paramTable.getColumnModel().getColumn(2).setPreferredWidth(110);
        paramTable.getColumnModel().getColumn(3).setPreferredWidth(90);

        paramTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable t, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, col);
                ParamRow pr = tableModel.rowAt(row);
                if (!isSelected) {
                    setBackground(row % 2 == 0 ? ThemeSupport.BG_APP : new Color(24, 30, 39));
                    if (col == 2 && pr != null && !pr.proposedFormatted().isBlank()) {
                        setForeground(new Color(16, 185, 129));
                        setFont(getFont().deriveFont(Font.BOLD));
                    } else if (col == 3 && pr != null && !pr.modifierSource().isBlank()) {
                        setForeground(ThemeSupport.ACCENT_AMBER);
                        setFont(getFont().deriveFont(Font.BOLD));
                    } else if (pr != null && !pr.activeOnSubtype()) {
                        setForeground(ThemeSupport.TEXT_MUTED);
                    } else {
                        setForeground(ThemeSupport.TEXT_PRIMARY);
                    }
                }
                return this;
            }
        });

        JScrollPane scroll = new JScrollPane(paramTable);
        scroll.setColumnHeaderView(paramTable.getTableHeader());
        scroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1));
        return scroll;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(0, 5));
        footer.setOpaque(false);

        JPanel editBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        editBar.setOpaque(false);
        editParamLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        editParamLabel.setFont(editParamLabel.getFont().deriveFont(Font.BOLD, 11f));
        editSpinner.setPreferredSize(new Dimension(92, 24));
        editEnumCombo.setPreferredSize(new Dimension(170, 24));
        editSpinner.setVisible(false);
        editEnumCombo.setVisible(false);
        applyEditBtn.setEnabled(false);
        applyEditBtn.setFocusable(false);

        editBar.add(editParamLabel);
        editBar.add(editSpinner);
        editBar.add(editEnumCombo);
        editBar.add(applyEditBtn);

        blockDocsArea.setEditable(false);
        blockDocsArea.setLineWrap(true);
        blockDocsArea.setWrapStyleWord(true);
        blockDocsArea.setBackground(new Color(22, 28, 36));
        blockDocsArea.setForeground(new Color(185, 200, 218));
        blockDocsArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        blockDocsArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1),
                BorderFactory.createEmptyBorder(5, 7, 5, 7)));

        footer.add(editBar, BorderLayout.NORTH);
        footer.add(blockDocsArea, BorderLayout.CENTER);
        return footer;
    }

    private void wireControls() {
        subtypeCombo.addActionListener(e -> {
            if (syncingUi || currentFamily.isBlank()) {
                return;
            }
            String chosen = (String) subtypeCombo.getSelectedItem();
            if (chosen != null && !chosen.isBlank()) {
                controller.setTypeAsync(currentFamily, currentInstance, chosen);
            }
        });

        for (int i = 0; i < 4; i++) {
            final String letter = String.valueOf((char) ('A' + i));
            channelBtns[i].addActionListener(e -> {
                if (!syncingUi && !currentFamily.isBlank()) {
                    controller.selectChannelAsync(currentFamily, currentInstance, letter);
                }
            });
        }

        bypassBtn.addActionListener(e -> {
            if (!syncingUi && !currentFamily.isBlank()) {
                controller.toggleBypassAsync(currentFamily, currentInstance, bypassBtn.isSelected());
            }
        });

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh();
            }
        });
        activeOnlyCheck.addActionListener(e -> refresh());
        changedOnlyCheck.addActionListener(e -> refresh());

        paramTable.getSelectionModel().addListSelectionListener(e -> {
            if (!syncingUi && !e.getValueIsAdjusting()) {
                int idx = paramTable.getSelectedRow();
                onSelectParamRow(idx >= 0 ? tableModel.rowAt(idx) : null);
            }
        });

        applyEditBtn.addActionListener(e -> applySelectedParamEdit());
    }

    public int displayedRowCount() {
        return tableModel.getRowCount();
    }

    public String blockTitleText() {
        return blockTitleLabel.getText();
    }

    public void refresh() {
        syncingUi = true;
        try {
            GridCoord sel = controller.selectedCoord();
            Fm9UnifiedCatalog catalog = controller.catalog();
            int eid = 0;
            if (sel != null) {
                CellState liveCell = controller.liveGrid().cellAt(sel.row(), sel.col());
                eid = liveCell.effectId();
                if (eid <= 0) {
                    eid = controller.proposedGrid().cellAt(sel.row(), sel.col()).effectId();
                }
            }
            if (eid <= 0) {
                showEmptyState(sel);
                return;
            }

            Optional<BlockSpec> bsOpt = catalog.blockByEffectId(eid);
            if (bsOpt.isEmpty()) {
                showEmptyState(sel);
                return;
            }
            BlockSpec bs = bsOpt.get();
            int inst = bs.instanceForEffectId(eid);
            this.currentEffectId = eid;
            this.currentFamily = bs.family();
            this.currentInstance = inst;

            final int targetEid = eid;
            Optional<RigBlockSnapshot> liveOpt = controller.fullSnapshot() != null
                    ? controller.fullSnapshot().blocks().stream().filter(b -> b.effectId() == targetEid).findFirst()
                    : Optional.empty();
            RigBlockSnapshot live = liveOpt.orElse(null);

            Fm9PlanProposal prop = controller.pendingProposal();
            Map<String, String> proposedByParam = collectProposedParamsFor(prop, bs.family(), inst);
            String proposedSubtype = findProposedSubtypeFor(prop, bs.family(), inst);

            String activeSubtype = live != null
                    ? live.activeSubtype()
                    : (proposedSubtype != null ? proposedSubtype : "");
            Optional<SubtypeSpec> subSpec = bs.findSubtype(activeSubtype);

            blockTitleLabel.setText(bs.gridLabel() + " " + inst
                    + (sel != null ? ("  @ " + sel.displayTag()) : "")
                    + (live == null ? "  [PROPOSED +NEW]" : ""));
            String topo = subSpec.map(SubtypeSpec::topology).orElse("");
            topologyBadge.setText(topo.isBlank() ? "" : ("[" + topo + "]"));

            // Subtype combo
            subtypeCombo.removeAllItems();
            if (!bs.subtypes().isEmpty()) {
                subtypeCombo.setVisible(true);
                for (SubtypeSpec s : bs.subtypes()) {
                    subtypeCombo.addItem(s.name());
                }
                if (!activeSubtype.isBlank()) {
                    subtypeCombo.setSelectedItem(activeSubtype);
                }
                subtypeCombo.setEnabled(live != null && !controller.isBusy());
            } else {
                subtypeCombo.setVisible(false);
            }

            // Channel & Bypass buttons
            int activeCh = live != null ? live.channelIndex() : 0;
            int chSup = live != null ? live.channelsSupported() : 4;
            for (int i = 0; i < 4; i++) {
                channelBtns[i].setVisible(i < chSup);
                channelBtns[i].setSelected(i == activeCh);
                channelBtns[i].setEnabled(live != null && !controller.isBusy());
            }
            boolean bypassed = live != null && live.bypassed();
            bypassBtn.setVisible(true);
            bypassBtn.setSelected(bypassed);
            bypassBtn.setText(bypassed ? "Bypassed" : "Engaged");
            bypassBtn.setForeground(bypassed ? ThemeSupport.ACCENT_AMBER : ThemeSupport.ACCENT_TEAL);
            bypassBtn.setEnabled(live != null && !controller.isBusy());

            // Build filtered parameter rows
            String filter = searchField.getText() == null ? "" : searchField.getText().strip().toLowerCase(Locale.ROOT);
            boolean onlyActive = activeOnlyCheck.isSelected();
            boolean onlyChanged = changedOnlyCheck.isSelected();

            List<ParamRow> rows = new ArrayList<>();
            for (ParamSpec p : bs.params()) {
                if (p.hidden() || p.name().endsWith("_BYPASS") || p.name().endsWith("_SCENEIGNORE")) {
                    continue;
                }
                boolean active = subSpec.map(s -> s.isPidActive(p.pid())).orElse(true);
                if (onlyActive && !active) {
                    continue;
                }
                String label = subSpec.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                String propVal = proposedByParam.getOrDefault(p.name(), "");
                if (onlyChanged && propVal.isBlank()) {
                    continue;
                }
                if (!filter.isEmpty()
                        && !label.toLowerCase(Locale.ROOT).contains(filter)
                        && !p.name().toLowerCase(Locale.ROOT).contains(filter)) {
                    continue;
                }
                DecodedParamValue liveVal = live != null ? live.params().get(p.name()) : null;
                String liveFmt = liveVal != null ? liveVal.formattedValue() : "—";
                double liveNum = liveVal != null ? liveVal.numericValue() : p.min();
                String modSrc = liveVal != null && liveVal.modifierDriven() ? liveVal.modifierSource() : "";
                rows.add(new ParamRow(p, label, liveFmt, liveNum, propVal, modSrc, active));
            }
            tableModel.setRows(rows);

            if (subSpec.isPresent() && !subSpec.get().circuitNotes().isBlank() && selectedParamRow == null) {
                blockDocsArea.setText("Circuit Notes (" + subSpec.get().name() + "): " + subSpec.get().circuitNotes());
            } else if (rows.isEmpty()) {
                blockDocsArea.setText(bs.summary().isBlank() ? "No matching parameters." : bs.summary());
            }
        } finally {
            syncingUi = false;
        }
    }

    private void showEmptyState(GridCoord sel) {
        this.currentEffectId = -1;
        this.currentFamily = "";
        blockTitleLabel.setText(sel == null
                ? "Click any block on the 6×14 grid to inspect"
                : ("Cell " + sel.displayTag() + " (right-click grid to place a block, shunt, or cable)"));
        topologyBadge.setText("");
        subtypeCombo.setVisible(false);
        for (JToggleButton cb : channelBtns) {
            cb.setVisible(false);
        }
        bypassBtn.setVisible(false);
        tableModel.setRows(List.of());
        onSelectParamRow(null);
        blockDocsArea.setText("Select any block tile on the 6×14 routing grid to inspect live FW 13.00 parameters, "
                + "modifier bindings, proposed LLM changes, and blockdocs guidance.");
    }

    private void onSelectParamRow(ParamRow row) {
        this.selectedParamRow = row;
        if (row == null) {
            editParamLabel.setText("Select a parameter row to edit");
            editSpinner.setVisible(false);
            editEnumCombo.setVisible(false);
            applyEditBtn.setEnabled(false);
            return;
        }
        ParamSpec p = row.spec();
        editParamLabel.setText(row.displayLabel() + ":");
        if (p.isEnum() && !p.options().isEmpty()) {
            editSpinner.setVisible(false);
            editEnumCombo.removeAllItems();
            for (String opt : p.options()) {
                editEnumCombo.addItem(opt.strip());
            }
            editEnumCombo.setSelectedItem(row.liveFormatted());
            editEnumCombo.setVisible(true);
        } else {
            editEnumCombo.setVisible(false);
            double step = p.step() > 0.0 ? p.step() : Math.max(0.1, (p.max() - p.min()) / 100.0);
            double val = Math.clamp(row.liveNumeric(), p.min(), p.max());
            editSpinner.setModel(new SpinnerNumberModel(val, p.min(), p.max(), step));
            editSpinner.setVisible(true);
        }
        applyEditBtn.setEnabled(currentEffectId > 0 && !controller.isBusy());

        StringBuilder doc = new StringBuilder();
        doc.append(row.displayLabel()).append(" (").append(p.name()).append(")");
        if (!p.doc().functional().isBlank()) {
            doc.append(" — ").append(p.doc().functional());
        } else if (!p.doc().summary().isBlank()) {
            doc.append(" — ").append(p.doc().summary());
        }
        if (!p.doc().interdependencies().isBlank()) {
            doc.append("\nInteract: ").append(p.doc().interdependencies());
        }
        blockDocsArea.setText(doc.toString());
        blockDocsArea.setCaretPosition(0);
        revalidate();
        repaint();
    }

    private void applySelectedParamEdit() {
        if (selectedParamRow == null || currentFamily.isBlank()) {
            return;
        }
        ParamSpec p = selectedParamRow.spec();
        if (p.isEnum() && !p.options().isEmpty()) {
            String opt = (String) editEnumCombo.getSelectedItem();
            if (opt != null && !opt.isBlank()) {
                controller.setEnumAsync(currentFamily, currentInstance, p.name(), opt);
            }
        } else {
            double val = ((Number) editSpinner.getValue()).doubleValue();
            controller.setParamAsync(currentFamily, currentInstance, p.name(), val);
        }
    }

    private static String findProposedSubtypeFor(Fm9PlanProposal prop, String family, int instance) {
        if (prop == null) {
            return null;
        }
        for (Fm9Action a : prop.actions()) {
            if ("set_type".equals(a.kind())
                    && family.equalsIgnoreCase(a.block())
                    && a.instance() == instance
                    && !a.typeName().isBlank()) {
                return a.typeName();
            }
        }
        return null;
    }

    private static Map<String, String> collectProposedParamsFor(Fm9PlanProposal prop, String family, int instance) {
        Map<String, String> out = new LinkedHashMap<>();
        if (prop == null) {
            return out;
        }
        for (Fm9Action a : prop.actions()) {
            if (!family.equalsIgnoreCase(a.block()) || a.instance() != instance) {
                continue;
            }
            if ("set_param".equals(a.kind()) && a.value() != null) {
                String unit = a.typeName().isBlank() ? "" : (" " + a.typeName());
                out.put(a.param(), String.format(Locale.ROOT, "→ %.2f%s", a.value(), unit));
            } else if ("set_enum".equals(a.kind())) {
                out.put(a.param(), "→ " + a.option());
            }
        }
        return out;
    }

    private static final class ParamTableModel extends AbstractTableModel {
        private static final String[] COLS = {"Parameter", "Live Value", "Proposed", "Modifier"};
        private List<ParamRow> rows = List.of();

        void setRows(List<ParamRow> next) {
            this.rows = next == null ? List.of() : List.copyOf(next);
            fireTableDataChanged();
        }

        ParamRow rowAt(int idx) {
            return (idx >= 0 && idx < rows.size()) ? rows.get(idx) : null;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ParamRow r = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> r.displayLabel();
                case 1 -> r.liveFormatted();
                case 2 -> r.proposedFormatted();
                case 3 -> r.modifierSource();
                default -> "";
            };
        }
    }
}
