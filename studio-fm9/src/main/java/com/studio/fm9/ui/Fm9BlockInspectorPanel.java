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
import java.util.Objects;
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
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.Fm9LiveTelemetry;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ProtipSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.gain.Fm9GainMeterMath;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.ui.Fm9WorkbenchController.ParkedBlockSlot;

/**
 * Selected-block parameter inspector for the {@link Fm9RigTabPanel} workbench.
 *
 * <p>Displays subtype selector, Channel {@code A–D} buttons, Bypass toggle,
 * live vs. proposed values table, modifier pills, inline parameter editor bar,
 * live Amp Sag/GR strip (when live telemetry is enabled), and {@code blockdocs}
 * {@code <functional>} / {@code <interdependencies>} prose.
 */
public final class Fm9BlockInspectorPanel extends JPanel implements AutoCloseable {

    private record ParamRow(
            ParamSpec spec,
            String displayLabel,
            String liveFormatted,
            double liveNumeric,
            String liveOption,
            String proposedFormatted,
            String modifierSource,
            boolean activeOnSubtype
    ) {
    }

    private final Fm9WorkbenchController controller;
    private final Fm9WorkbenchController.TelemetryListener telemetryListener;

    // Header widgets
    private final JLabel blockTitleLabel = new JLabel("Select a block on the 6×14 grid");
    private final JLabel topologyBadge = new JLabel("");
    private final JComboBox<String> subtypeCombo = new JComboBox<>();
    private final JToggleButton[] channelBtns = new JToggleButton[4];
    private final JToggleButton bypassBtn = new JToggleButton("Engaged");
    private final JButton shuntActionBtn = new JButton("Shunt");
    private final JButton discardParkedBtn = new JButton("✕");

    // Filter bar
    private final JTextField searchField = new JTextField(14);
    private final JCheckBox activeOnlyCheck = new JCheckBox("Active Only", true);
    private final JCheckBox changedOnlyCheck = new JCheckBox("Changed in Plan", false);

    // Parameter table
    private final ParamTableModel tableModel = new ParamTableModel();
    private final JTable paramTable = new JTable(tableModel);

    // Inline quick-edit bar + live amp monitor micro-strip + blockdocs prose footer
    private final JLabel editParamLabel = new JLabel("Select a parameter row to inspect or edit");
    private final JSpinner editSpinner = new JSpinner(new SpinnerNumberModel(0.0, -1000.0, 20000.0, 0.1));
    private final JComboBox<String> editEnumCombo = new JComboBox<>();
    private final JButton applyEditBtn = new JButton("Apply");
    private final JLabel liveAmpDynLabel = new JLabel();
    private final JTextArea blockDocsArea = new JTextArea(3, 40);

    private boolean syncingUi = false;
    private int currentEffectId = -1;
    private String currentFamily = "";
    private int currentInstance = 1;
    private GridCoord selectedParkedCoord = null;
    /** False for a block that only exists in the staged plan: there is nothing on the FM9 to edit yet. */
    private boolean currentBlockIsLive = false;
    private ParamRow selectedParamRow;
    /**
     * The block the edit bar is bound to. The bar is cleared whenever another block is shown, so a value
     * picked for one block can never be applied to the next one that is clicked.
     */
    private int editBarEffectId = -1;
    /** What the editor was last filled with, to tell a value the user is preparing from a stale display. */
    private double editSeedNumeric = Double.NaN;
    private String editSeedOption = "";
    private String subtypeComboFamily = "";

    public Fm9BlockInspectorPanel(Fm9WorkbenchController controller) {
        super(new BorderLayout(0, 6));
        this.controller = controller;

        setBackground(ThemeSupport.BG_CARD);
        setBorder(ThemeSupport.cardBorder());

        add(buildHeader(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        wireControls();

        this.telemetryListener = tel -> {
            if (SwingUtilities.isEventDispatchThread()) {
                updateAmpDynamicsStrip(tel);
            } else {
                SwingUtilities.invokeLater(() -> updateAmpDynamicsStrip(tel));
            }
        };
        controller.addTelemetryListener(telemetryListener);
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

        shuntActionBtn.setFocusable(false);
        shuntActionBtn.setMargin(new java.awt.Insets(2, 7, 2, 7));
        shuntActionBtn.setFont(shuntActionBtn.getFont().deriveFont(Font.BOLD, 11f));
        shuntActionBtn.setVisible(false);
        controls.add(shuntActionBtn);

        discardParkedBtn.setFocusable(false);
        discardParkedBtn.setMargin(new java.awt.Insets(2, 5, 2, 5));
        discardParkedBtn.setFont(discardParkedBtn.getFont().deriveFont(Font.PLAIN, 10f));
        discardParkedBtn.setForeground(ThemeSupport.TEXT_MUTED);
        discardParkedBtn.setToolTipText("Discard cached block from memory (leaves pass-through shunt on FM9)");
        discardParkedBtn.setVisible(false);
        controls.add(discardParkedBtn);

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

        liveAmpDynLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
        liveAmpDynLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        liveAmpDynLabel.setBorder(BorderFactory.createEmptyBorder(1, 2, 1, 2));
        liveAmpDynLabel.setVisible(false);

        JPanel topFooter = new JPanel(new BorderLayout(0, 3));
        topFooter.setOpaque(false);
        topFooter.add(editBar, BorderLayout.NORTH);
        topFooter.add(liveAmpDynLabel, BorderLayout.SOUTH);

        footer.add(topFooter, BorderLayout.NORTH);
        footer.add(blockDocsArea, BorderLayout.CENTER);
        return footer;
    }

    private void updateAmpDynamicsStrip(Fm9LiveTelemetry tel) {
        boolean show = "AMP".equals(currentFamily)
                && controller.isLiveTelemetryEnabled()
                && tel != null && tel.connected() && tel.hasAmpMonitors();
        liveAmpDynLabel.setVisible(show);
        if (show) {
            double sag = Fm9GainMeterMath.ampSagPercent(tel.ampVccMon());
            double gr = Fm9GainMeterMath.ampGainReductionDb(tel.ampGainMon());
            double indyn = Fm9GainMeterMath.ampGainReductionDb(tel.ampInDynMon());
            liveAmpDynLabel.setText(String.format(Locale.ROOT,
                    "Live Amp Telemetry · B+ Sag: %.1f%% · Out Comp GR: %.1f dB · In Dyn: %.1f dB",
                    sag, gr, indyn));
        }
    }

    @Override
    public void close() {
        controller.removeTelemetryListener(telemetryListener);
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

        shuntActionBtn.addActionListener(e -> {
            if (syncingUi) {
                return;
            }
            if (selectedParkedCoord != null) {
                controller.restoreParkedBlockAsync(selectedParkedCoord);
            } else if (controller.selectedCoord() != null && currentBlockIsLive) {
                controller.shuntAndParkBlockAsync(controller.selectedCoord());
            }
        });

        discardParkedBtn.addActionListener(e -> {
            if (!syncingUi && selectedParkedCoord != null) {
                controller.discardParkedBlock(selectedParkedCoord);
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

        editEnumCombo.addActionListener(e -> {
            if (!syncingUi && selectedParamRow != null) {
                String selOpt = (String) editEnumCombo.getSelectedItem();
                renderParamDocs(selectedParamRow, selOpt);
            }
        });
    }

    public int displayedRowCount() {
        return tableModel.getRowCount();
    }

    public String blockTitleText() {
        return blockTitleLabel.getText();
    }

    /** The parameter the edit bar is bound to, or {@code ""}. */
    String selectedParamName() {
        return selectedParamRow == null ? "" : selectedParamRow.spec().name();
    }

    String editBarLabelText() {
        return editParamLabel.getText();
    }

    String blockDocsText() {
        return blockDocsArea.getText();
    }

    JTable paramTable() {
        return paramTable;
    }

    JSpinner editSpinner() {
        return editSpinner;
    }

    JComboBox<String> editEnumCombo() {
        return editEnumCombo;
    }

    JButton applyEditButton() {
        return applyEditBtn;
    }

    JComboBox<String> subtypeCombo() {
        return subtypeCombo;
    }

    /** Selects the row of {@code paramName} as a click on it would. Returns false when it is not listed. */
    boolean selectParam(String paramName) {
        for (int i = 0; i < tableModel.getRowCount(); i++) {
            if (tableModel.rowAt(i).spec().name().equals(paramName)) {
                paramTable.setRowSelectionInterval(i, i);
                return true;
            }
        }
        return false;
    }

    /**
     * Redraws the panel from the controller. Runs on every controller notification, including each
     * background poll, so it must leave alone whatever the user is in the middle of: the selected row,
     * a value being prepared in the edit bar, an open subtype list, the scroll position of the notes.
     */
    public void refresh() {
        syncingUi = true;
        try {
            GridCoord sel = controller.selectedCoord();
            ParkedBlockSlot parked = sel != null ? controller.parkedBlockAt(sel) : null;
            if (parked != null) {
                showParkedState(parked);
                return;
            }
            this.selectedParkedCoord = null;
            discardParkedBtn.setVisible(false);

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
            if (eid != currentEffectId) {
                clearEditBar(); // another block: nothing prepared for the previous one carries over
            }
            this.currentEffectId = eid;
            this.currentFamily = bs.family();
            this.currentInstance = inst;

            final int targetEid = eid;
            Optional<RigBlockSnapshot> liveOpt = controller.fullSnapshot() != null
                    ? controller.fullSnapshot().blocks().stream().filter(b -> b.effectId() == targetEid).findFirst()
                    : Optional.empty();
            RigBlockSnapshot live = liveOpt.orElse(null);
            this.currentBlockIsLive = live != null;
            boolean editable = editBlockedReason().isEmpty();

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

            // Subtype combo: its list is rebuilt only when another kind of block is shown.
            if (bs.subtypes().isEmpty()) {
                subtypeCombo.setVisible(false);
            } else {
                if (!bs.family().equals(subtypeComboFamily) || subtypeCombo.getItemCount() != bs.subtypes().size()) {
                    subtypeCombo.removeAllItems();
                    for (SubtypeSpec st : bs.subtypes()) {
                        subtypeCombo.addItem(st.name());
                    }
                    subtypeComboFamily = bs.family();
                }
                if (!Objects.equals(subtypeCombo.getSelectedItem(), activeSubtype)) {
                    subtypeCombo.setSelectedItem(activeSubtype);
                    if (!Objects.equals(subtypeCombo.getSelectedItem(), activeSubtype)) {
                        subtypeCombo.setSelectedIndex(-1); // unknown or not read yet: show none rather than the first
                    }
                }
                subtypeCombo.setVisible(true);
                subtypeCombo.setEnabled(editable);
            }

            // Channel & Bypass buttons
            int activeCh = live != null ? live.channelIndex() : 0;
            int chSup = live != null ? live.channelsSupported() : 4;
            for (int i = 0; i < 4; i++) {
                channelBtns[i].setVisible(i < chSup);
                channelBtns[i].setSelected(i == activeCh);
                channelBtns[i].setEnabled(editable);
            }
            boolean bypassed = live != null && live.bypassed();
            bypassBtn.setVisible(true);
            bypassBtn.setSelected(bypassed);
            bypassBtn.setText(bypassed ? "Bypassed" : "Engaged");
            bypassBtn.setForeground(bypassed ? ThemeSupport.ACCENT_AMBER : ThemeSupport.ACCENT_TEAL);
            bypassBtn.setEnabled(editable);

            boolean canShunt = live != null && Fm9WorkbenchController.canParkBlockFamily(bs.family());
            shuntActionBtn.setVisible(canShunt);
            if (canShunt) {
                shuntActionBtn.setText("Shunt");
                shuntActionBtn.setForeground(new Color(120, 178, 195));
                shuntActionBtn.setEnabled(editable);
                shuntActionBtn.setToolTipText(
                        "Replace " + bs.gridLabel() + " " + inst + " with a pass-through shunt on FM9 "
                                + "(keeps connections intact & caches all 4 channels in memory for 1-click ← Back restore)");
            }

            // Build filtered parameter rows
            String filter = searchField.getText() == null ? "" : searchField.getText().strip().toLowerCase(Locale.ROOT);
            boolean onlyActive = activeOnlyCheck.isSelected();
            boolean onlyChanged = changedOnlyCheck.isSelected();

            List<ParamRow> rows = new ArrayList<>();
            for (ParamSpec p : bs.params()) {
                if (p.hidden() || p.name().endsWith("_BYPASS") || p.name().endsWith("_SCENEIGNORE")) {
                    continue;
                }
                String propVal = proposedByParam.getOrDefault(p.name(), "");
                boolean changedInPlan = !propVal.isBlank();
                boolean active = subSpec.map(st -> st.isPidActive(p.pid())).orElse(true);
                // A value the plan changes is always listed: it may only become active under the type the
                // plan switches to, and a change that is hidden cannot be reviewed.
                if (onlyActive && !active && !changedInPlan) {
                    continue;
                }
                if (onlyChanged && !changedInPlan) {
                    continue;
                }
                String label = subSpec.map(st -> st.effectiveLabel(p)).orElse(p.displayLabel());
                if (!filter.isEmpty()
                        && !label.toLowerCase(Locale.ROOT).contains(filter)
                        && !p.name().toLowerCase(Locale.ROOT).contains(filter)) {
                    continue;
                }
                DecodedParamValue liveVal = live != null ? live.params().get(p.name()) : null;
                String liveFmt = liveVal != null ? liveVal.formattedValue() : "—";
                double liveNum = liveVal != null ? liveVal.numericValue() : p.min();
                String liveOption = liveVal != null ? liveVal.optionLabel().strip() : "";
                String modSrc = liveVal != null && liveVal.modifierDriven() ? liveVal.modifierSource() : "";
                rows.add(new ParamRow(p, label, liveFmt, liveNum, liveOption, propVal, modSrc, active));
            }
            showRows(rows);
            updateAmpDynamicsStrip(controller.liveTelemetry());

            if (selectedParamRow == null) {
                StringBuilder summaryBuf = new StringBuilder();
                String notes = subSpec.map(SubtypeSpec::circuitNotes).orElse("");
                if (!notes.isBlank()) {
                    summaryBuf.append("Circuit Notes (").append(subSpec.get().name()).append("): ").append(notes);
                }
                String overview = !bs.overview().isBlank() ? bs.overview() : bs.summary();
                if (!overview.isBlank()) {
                    if (!summaryBuf.isEmpty()) {
                        summaryBuf.append("\n\n");
                    }
                    summaryBuf.append(overview);
                }
                if (!bs.protips().isEmpty()) {
                    StringBuilder tips = new StringBuilder();
                    int lim = Math.min(bs.protips().size(), 3);
                    for (int i = 0; i < lim; i++) {
                        ProtipSpec pt = bs.protips().get(i);
                        if (i > 0) {
                            tips.append(" · ");
                        }
                        tips.append(pt.title());
                    }
                    if (!summaryBuf.isEmpty()) {
                        summaryBuf.append('\n');
                    }
                    summaryBuf.append("Pro Tips: ").append(tips);
                }
                if (summaryBuf.isEmpty()) {
                    setTextIfChanged(blockDocsArea, rows.isEmpty() ? "No matching parameters." : "");
                } else {
                    setTextIfChanged(blockDocsArea, summaryBuf.toString());
                }
            }
        } finally {
            syncingUi = false;
        }
    }

    /**
     * Shows the rows and keeps the selected parameter selected when it is still listed. Replacing a
     * table's rows drops its selection, so without this every poll would leave the edit bar pointing at
     * a row that is no longer highlighted.
     */
    private void showRows(List<ParamRow> rows) {
        String keep = selectedParamRow != null && editBarEffectId == currentEffectId
                ? selectedParamRow.spec().name()
                : null;
        if (!rows.equals(tableModel.rows())) {
            tableModel.setRows(rows);
        }
        int idx = -1;
        if (keep != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).spec().name().equals(keep)) {
                    idx = i;
                    break;
                }
            }
        }
        if (idx < 0) {
            paramTable.clearSelection();
            clearEditBar(); // the parameter is no longer listed (filtered out, or another block)
        } else {
            if (paramTable.getSelectedRow() != idx) {
                paramTable.setRowSelectionInterval(idx, idx);
            }
            followLiveValue(rows.get(idx));
        }
        updateEditAvailability();
    }

    private void showParkedState(ParkedBlockSlot parked) {
        this.selectedParkedCoord = parked.coord();
        this.currentEffectId = -1;
        this.currentFamily = "";
        this.currentBlockIsLive = false;

        blockTitleLabel.setText(parked.gridLabel() + "  @ " + parked.coord().displayTag() + "  [SHUNTED]");
        topologyBadge.setText(parked.usesVolpanBridge() ? "[VOLPAN WIRE · CACHED]" : "[0% DSP · CACHED]");
        subtypeCombo.setVisible(false);
        for (JToggleButton cb : channelBtns) {
            cb.setVisible(false);
        }
        bypassBtn.setVisible(false);

        boolean canEdit = controller.manualEditBlockedReason().isEmpty();
        shuntActionBtn.setVisible(true);
        shuntActionBtn.setText("← Back");
        shuntActionBtn.setForeground(ThemeSupport.ACCENT_TEAL);
        shuntActionBtn.setEnabled(canEdit);
        shuntActionBtn.setToolTipText("Restore " + parked.gridLabel()
                + " from memory back onto FM9 (all 4 channels & cables restored)");
        discardParkedBtn.setVisible(true);
        discardParkedBtn.setEnabled(canEdit);

        if (tableModel.getRowCount() > 0) {
            tableModel.setRows(List.of());
        }
        clearEditBar();
        String sub = parked.activeSubtype().isBlank() ? parked.family() : parked.activeSubtype();
        setTextIfChanged(blockDocsArea, String.format(Locale.ROOT,
                "%s (%s · Ch %s) is shunted off the FM9 (freed ~%.0f%% DSP CPU) while keeping your signal chain connected.\n"
                        + "All 4 channels are cached in memory — click ← Back (or double-click its tile on the grid) "
                        + "to restore it onto the FM9 immediately.",
                parked.gridLabel(), sub, parked.channelLetter(), parked.savedCpuPct()));
    }

    /** Test accessors for headless Swing verification. */
    public String shuntButtonText() {
        return shuntActionBtn.getText();
    }

    public boolean isShuntButtonVisible() {
        return shuntActionBtn.isVisible();
    }

    public void clickShuntButton() {
        shuntActionBtn.doClick();
    }

    private void showEmptyState(GridCoord sel) {
        this.selectedParkedCoord = null;
        this.currentEffectId = -1;
        this.currentFamily = "";
        this.currentBlockIsLive = false;
        blockTitleLabel.setText(sel == null
                ? "Click any block on the 6×14 grid to inspect"
                : ("Cell " + sel.displayTag() + " (right-click grid to place a block, shunt, or cable)"));
        topologyBadge.setText("");
        subtypeCombo.setVisible(false);
        for (JToggleButton cb : channelBtns) {
            cb.setVisible(false);
        }
        bypassBtn.setVisible(false);
        shuntActionBtn.setVisible(false);
        discardParkedBtn.setVisible(false);
        if (tableModel.getRowCount() > 0) {
            tableModel.setRows(List.of());
        }
        clearEditBar();
        setTextIfChanged(blockDocsArea,
                "Select any block tile on the 6×14 routing grid to inspect live FW 13.00 parameters, "
                        + "modifier bindings, proposed LLM changes, and blockdocs guidance.");
    }

    /** Why the selected block cannot be edited from here right now ({@code ""} when it can). */
    private String editBlockedReason() {
        if (currentEffectId <= 0 || currentFamily.isBlank()) {
            return "No block selected.";
        }
        if (!currentBlockIsLive) {
            return "This block is not on the FM9 yet. Confirm the plan to place it first.";
        }
        return controller.manualEditBlockedReason();
    }

    private void updateEditAvailability() {
        String blocked = editBlockedReason();
        boolean bound = selectedParamRow != null && editBarEffectId == currentEffectId;
        applyEditBtn.setEnabled(bound && blocked.isEmpty());
        applyEditBtn.setToolTipText(bound && !blocked.isEmpty() ? blocked : null);
        // A block that is not on the FM9 has no value to start from, so there is nothing to prepare.
        editSpinner.setEnabled(currentBlockIsLive);
        editEnumCombo.setEnabled(currentBlockIsLive);
    }

    private void clearEditBar() {
        boolean wasBound = selectedParamRow != null;
        this.selectedParamRow = null;
        this.editBarEffectId = -1;
        this.editSeedNumeric = Double.NaN;
        this.editSeedOption = "";
        editParamLabel.setText("Select a parameter row to edit");
        editSpinner.setVisible(false);
        editEnumCombo.setVisible(false);
        applyEditBtn.setEnabled(false);
        applyEditBtn.setToolTipText(null);
        if (wasBound) {
            revalidate();
            repaint();
        }
    }

    /** The user picked a row (or cleared the selection): bind the edit bar to it. */
    private void onSelectParamRow(ParamRow row) {
        if (row == null) {
            clearEditBar();
            return;
        }
        this.selectedParamRow = row;
        this.editBarEffectId = currentEffectId;
        ParamSpec p = row.spec();
        editParamLabel.setText(row.displayLabel() + ":");
        boolean wasSyncing = syncingUi;
        syncingUi = true;
        try {
            if (p.isEnum() && !p.options().isEmpty()) {
                editSpinner.setVisible(false);
                editEnumCombo.removeAllItems();
                for (String opt : p.options()) {
                    editEnumCombo.addItem(opt.strip());
                }
                selectOption(liveOptionOf(row));
                editSeedOption = (String) editEnumCombo.getSelectedItem();
                editSeedNumeric = Double.NaN;
                editEnumCombo.setVisible(true);
            } else {
                editEnumCombo.setVisible(false);
                double step = p.step() > 0.0 ? p.step() : Math.max(0.1, (p.max() - p.min()) / 100.0);
                double val = Math.clamp(row.liveNumeric(), p.min(), p.max());
                editSpinner.setModel(new SpinnerNumberModel(val, p.min(), p.max(), step));
                editSeedNumeric = val;
                editSeedOption = "";
                editSpinner.setVisible(true);
            }
        } finally {
            syncingUi = wasSyncing;
        }
        updateEditAvailability();

        String currentOpt = p.isEnum() ? (String) editEnumCombo.getSelectedItem() : "";
        renderParamDocs(row, currentOpt);
        revalidate();
        repaint();
    }

    private void renderParamDocs(ParamRow row, String activeEnumOption) {
        ParamSpec p = row.spec();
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
        if (p.isEnum() && activeEnumOption != null && !activeEnumOption.isBlank()) {
            String optDoc = p.doc().enumDocFor(activeEnumOption);
            if (!optDoc.isBlank()) {
                doc.append("\nOption \"").append(activeEnumOption.strip()).append("\": ").append(optDoc);
            }
        }
        setTextIfChanged(blockDocsArea, doc.toString());
    }

    /**
     * The bound parameter was read again. The editor follows the new live value unless the user has put
     * something else in it, in which case what they are preparing is kept.
     */
    private void followLiveValue(ParamRow fresh) {
        ParamRow previous = selectedParamRow;
        this.selectedParamRow = fresh;
        if (previous == null || !previous.displayLabel().equals(fresh.displayLabel())) {
            editParamLabel.setText(fresh.displayLabel() + ":");
        }
        ParamSpec p = fresh.spec();
        if (p.isEnum() && !p.options().isEmpty()) {
            boolean untouched = Objects.equals(editEnumCombo.getSelectedItem(), editSeedOption);
            if (untouched && !editEnumCombo.isPopupVisible()) {
                String prev = editSeedOption;
                selectOption(liveOptionOf(fresh));
                editSeedOption = (String) editEnumCombo.getSelectedItem();
                if (!Objects.equals(prev, editSeedOption)) {
                    renderParamDocs(fresh, editSeedOption);
                }
            }
        } else {
            double shown = ((Number) editSpinner.getValue()).doubleValue();
            boolean untouched = Double.isNaN(editSeedNumeric) || Math.abs(shown - editSeedNumeric) < 1e-9;
            boolean typing = editSpinner.getEditor() instanceof JSpinner.DefaultEditor ed
                    && ed.getTextField().isFocusOwner();
            double live = Math.clamp(fresh.liveNumeric(), p.min(), p.max());
            if (untouched && !typing && Math.abs(shown - live) >= 1e-9) {
                editSpinner.setValue(live);
            }
            if (untouched && !typing) {
                editSeedNumeric = live;
            }
        }
    }

    private static String liveOptionOf(ParamRow row) {
        return row.liveOption().isBlank() ? row.liveFormatted().strip() : row.liveOption();
    }

    /** Selects the option with this label (case and surrounding space ignored), or none when there is no such option. */
    private void selectOption(String label) {
        int match = -1;
        for (int i = 0; i < editEnumCombo.getItemCount(); i++) {
            if (editEnumCombo.getItemAt(i).equalsIgnoreCase(label == null ? "" : label.strip())) {
                match = i;
                break;
            }
        }
        editEnumCombo.setSelectedIndex(match);
    }

    private void applySelectedParamEdit() {
        // Checked again at the moment of the click: the button's state is only as fresh as the last refresh.
        if (selectedParamRow == null || editBarEffectId != currentEffectId || !editBlockedReason().isEmpty()) {
            updateEditAvailability();
            return;
        }
        ParamSpec p = selectedParamRow.spec();
        if (p.isEnum() && !p.options().isEmpty()) {
            String opt = (String) editEnumCombo.getSelectedItem();
            if (opt != null && !opt.isBlank()) {
                editSeedOption = opt; // what the block should read back as from now on
                controller.setEnumAsync(currentFamily, currentInstance, p.name(), opt);
            }
        } else {
            try {
                editSpinner.commitEdit(); // take a number that was typed but not yet entered
            } catch (java.text.ParseException notANumber) {
                editSpinner.setToolTipText(String.format(Locale.ROOT, "Enter a number from %s to %s.",
                        trimNumber(p.min()), trimNumber(p.max())));
                return;
            }
            editSpinner.setToolTipText(null);
            double val = ((Number) editSpinner.getValue()).doubleValue();
            editSeedNumeric = val;
            controller.setParamAsync(currentFamily, currentInstance, p.name(), val);
        }
    }

    private static String trimNumber(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static void setTextIfChanged(JTextArea area, String text) {
        if (!Objects.equals(area.getText(), text)) {
            area.setText(text);
            area.setCaretPosition(0);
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

        List<ParamRow> rows() {
            return rows;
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
