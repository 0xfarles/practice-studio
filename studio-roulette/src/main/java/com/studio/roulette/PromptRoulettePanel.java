package com.studio.roulette;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSettings;

/**
 * Isolated Prompt Roulette tab querying {@code prompt_index.sqlite} directly
 * off-EDT and pushing selected 10-second MusicCoCa presets into Hello A2A via
 * {@link MusicCoCaBridge}.
 */
public final class PromptRoulettePanel extends JPanel implements AutoCloseable {

    private static final double REFERENCE_BPM_DEADBAND = 2.0;

    private final PromptIndexRepository repo;
    private final MusicCoCaBridge musicCoCa;
    private final StudioEventBus bus;
    private final BiConsumer<Boolean, Integer> onNearBpmSettingsChanged;
    private final List<AutoCloseable> busSubscriptions;
    private final AudioSnippetPlayer player = new AudioSnippetPlayer();
    private final Random rng = new Random();
    private final ExecutorService ioWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "roulette-io");
        t.setDaemon(true);
        return t;
    });

    private final JComboBox<PathItem> dbPicker = new JComboBox<>();
    private final JComboBox<String> sourceBox = new JComboBox<>(new String[]{
            PromptWindow.SOURCE_DEMIXED_ACCOMP, PromptWindow.SOURCE_RAW_FLAC, "all"});
    private final JComboBox<String> vibeBox = new JComboBox<>(new String[]{"all", "groove", "build", "quiet", "peak"});
    private final JComboBox<String> yearBox = new JComboBox<>(new String[]{"All Years"});
    private final JCheckBox keysOnlyCheck = new JCheckBox("Keys Active");
    private final JCheckBox nearBpmCheck = new JCheckBox("Near BPM");
    private final JSpinner nearBpmTolSpinner = new JSpinner(new SpinnerNumberModel(
            StudioSettings.DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE,
            StudioSettings.MIN_ROULETTE_NEAR_BPM_TOLERANCE,
            StudioSettings.MAX_ROULETTE_NEAR_BPM_TOLERANCE,
            1));
    private final JTextField searchField = new JTextField(10);
    private final JLabel summaryLabel = new JLabel("Loading SQLite index...");

    private final JLabel songTitleLabel = new JLabel("Click Roll to draw a 10s band pocket");
    private final JLabel showMetaLabel = new JLabel(" ");
    private final JLabel badgeLabel = new JLabel(" ");
    private final TrackTimelineCanvas timelineCanvas = new TrackTimelineCanvas();

    private final JButton rollBtn = new JButton("Roll Pocket");
    private final JButton randomSendBtn = new JButton("✦ Random -> A2A");
    private final JButton auditionBtn = new JButton("Play 10s");
    private final JButton dismissBtn = new JButton("Dismiss");
    private final JButton undoDismissBtn = new JButton("Undo");
    private final JSlider keysBoostSlider = new JSlider(-12, 12, 0);
    private final JLabel keysBoostValue = new JLabel("0 dB");

    private final JTextField customLabelField = new JTextField(16);
    private final JCheckBox pinRolesCheck = new JCheckBox("Pin Roles", true);
    private final JButton sendLiveBtn = new JButton("Send to Hello A2A");
    private final JButton keepPresetBtn = new JButton("Save Named Preset");
    private final JButton buildLadderBtn = new JButton("Build 3-Rung Gain Ladder");
    private final JLabel statusLabel = new JLabel("Ready");

    private final WindowTableModel tableModel = new WindowTableModel();
    private final JTable browseTable = new JTable(tableModel);

    private PromptWindow currentWindow;
    private Long lastDismissedWindowId;
    private double referenceBpm;
    private boolean realLoopsWanderActive;
    private boolean tableLoadedOnce;
    private boolean busy;
    private boolean syncingFilters;
    private String pendingRestoredYear;
    private boolean suppressingTableSelection;
    private volatile boolean closed;
    private final Timer auditionUiTimer;

    private record PathItem(String label, Path path) {
        @Override
        public String toString() {
            return label;
        }
    }

    public PromptRoulettePanel(
            PromptIndexRepository repo,
            MusicCoCaBridge musicCoCa,
            StudioEventBus bus,
            List<Path> candidateDbPaths
    ) {
        this(repo, musicCoCa, bus, candidateDbPaths,
                StudioSettings.DEFAULT_ROULETTE_NEAR_BPM_ENABLED,
                StudioSettings.DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE,
                0.0,
                null);
    }

    public PromptRoulettePanel(
            PromptIndexRepository repo,
            MusicCoCaBridge musicCoCa,
            StudioEventBus bus,
            List<Path> candidateDbPaths,
            boolean initialNearBpmEnabled,
            int initialNearBpmTolerance,
            double initialReferenceBpm,
            BiConsumer<Boolean, Integer> onNearBpmSettingsChanged
    ) {
        super(new BorderLayout(0, 10));
        this.repo = repo;
        this.musicCoCa = musicCoCa;
        this.bus = bus;
        this.onNearBpmSettingsChanged = onNearBpmSettingsChanged;

        setBackground(ThemeSupport.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        syncingFilters = true;
        try {
            nearBpmCheck.setSelected(initialNearBpmEnabled);
            int clampedTol = Math.clamp(
                    initialNearBpmTolerance,
                    StudioSettings.MIN_ROULETTE_NEAR_BPM_TOLERANCE,
                    StudioSettings.MAX_ROULETTE_NEAR_BPM_TOLERANCE);
            nearBpmTolSpinner.setValue(clampedTol);
            if (Double.isFinite(initialReferenceBpm) && initialReferenceBpm > 0.0) {
                this.referenceBpm = initialReferenceBpm;
            }
            refreshNearBpmLabel();
        } finally {
            syncingFilters = false;
        }

        populateDbChoices(candidateDbPaths);

        add(buildFilterCard(), BorderLayout.NORTH);
        add(buildCenterArea(), BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        wireInteractions();

        this.busSubscriptions = bus == null ? List.of() : List.of(
                bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onHarmonicEngineChanged),
                bus.subscribe(StudioEvent.LoopTempoStateEvent.class, DeliveryMode.EDT_COALESCED,
                        this::onLoopTempoStateChanged),
                bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.EDT_COALESCED,
                        this::onTransportStateChanged)
        );

        auditionUiTimer = new Timer(60, e -> {
            if (player.isPlaying()) {
                auditionBtn.setText(String.format("Stop (%.0f%%)", player.positionFraction() * 100.0));
                timelineCanvas.setPlayheadFraction(player.positionFraction());
            } else {
                auditionBtn.setText("Play 10s");
                timelineCanvas.setPlayheadFraction(-1.0);
            }
        });
        auditionUiTimer.start();

        player.setOnPlaybackStopped(() -> SwingUtilities.invokeLater(() -> {
            auditionBtn.setText("Play 10s");
            timelineCanvas.setPlayheadFraction(-1.0);
        }));

        reloadSummaryAndBrowse(true);
    }

    private void populateDbChoices(List<Path> candidatePaths) {
        List<Path> seen = new ArrayList<>();
        addDbChoice(repo.dbPath(), seen);
        if (candidatePaths != null) {
            for (Path p : candidatePaths) {
                addDbChoice(p, seen);
            }
        }
    }

    private void addDbChoice(Path p, List<Path> seen) {
        if (p == null) {
            return;
        }
        Path norm = p.toAbsolutePath().normalize();
        if (seen.contains(norm)) {
            return;
        }
        seen.add(norm);
        String tag = Files.isRegularFile(norm) ? "" : " (missing)";
        dbPicker.addItem(new PathItem(norm.getFileName().toString() + tag, norm));
    }

    private JPanel buildFilterCard() {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setBorder(ThemeSupport.cardBorder());

        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setOpaque(false);
        JLabel title = new JLabel("PROMPT ROULETTE — 10s Band Pockets -> MusicCoCa");
        title.setForeground(ThemeSupport.TEXT_PRIMARY);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        summaryLabel.setForeground(ThemeSupport.TEXT_MUTED);
        topRow.add(title, BorderLayout.WEST);
        topRow.add(summaryLabel, BorderLayout.EAST);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        filters.setOpaque(false);
        filters.add(mutedLabel("DB:"));
        filters.add(dbPicker);
        filters.add(mutedLabel("Source:"));
        filters.add(sourceBox);
        filters.add(mutedLabel("Vibe:"));
        filters.add(vibeBox);
        filters.add(mutedLabel("Year:"));
        filters.add(yearBox);
        keysOnlyCheck.setOpaque(false);
        keysOnlyCheck.setForeground(ThemeSupport.TEXT_PRIMARY);
        filters.add(keysOnlyCheck);

        nearBpmCheck.setOpaque(false);
        nearBpmCheck.setForeground(ThemeSupport.TEXT_PRIMARY);
        nearBpmTolSpinner.setPreferredSize(new Dimension(52, 24));
        nearBpmTolSpinner.setToolTipText("BPM tolerance (±2..40 BPM) when Near BPM is checked");
        filters.add(nearBpmCheck);
        filters.add(mutedLabel("±"));
        filters.add(nearBpmTolSpinner);

        filters.add(mutedLabel("Search:"));
        searchField.putClientProperty("JTextField.placeholderText", "Song / venue / date...");
        filters.add(searchField);

        JButton refreshBtn = new JButton("Filter");
        refreshBtn.addActionListener(e -> reloadSummaryAndBrowse(false));
        filters.add(refreshBtn);

        card.add(topRow, BorderLayout.NORTH);
        card.add(filters, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildCenterArea() {
        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setOpaque(false);
        center.add(buildCurrentPocketCard(), BorderLayout.NORTH);
        center.add(buildBrowseCard(), BorderLayout.CENTER);
        return center;
    }

    private JPanel buildCurrentPocketCard() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setBorder(ThemeSupport.cardBorder());

        songTitleLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        songTitleLabel.setFont(songTitleLabel.getFont().deriveFont(Font.BOLD, 20f));
        songTitleLabel.setAlignmentX(LEFT_ALIGNMENT);

        showMetaLabel.setForeground(ThemeSupport.TEXT_MUTED);
        showMetaLabel.setFont(showMetaLabel.getFont().deriveFont(Font.PLAIN, 12.5f));
        showMetaLabel.setAlignmentX(LEFT_ALIGNMENT);

        badgeLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        badgeLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        badgeLabel.setAlignmentX(LEFT_ALIGNMENT);

        timelineCanvas.setAlignmentX(LEFT_ALIGNMENT);
        timelineCanvas.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));

        // Row 1: Roll + Audition + Keys Gain + Dismiss
        JPanel playRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        playRow.setOpaque(false);
        playRow.setAlignmentX(LEFT_ALIGNMENT);
        styleAccentButton(rollBtn, ThemeSupport.ACCENT_BLUE);
        styleAccentButton(randomSendBtn, ThemeSupport.ACCENT_VIOLET);
        randomSendBtn.setToolTipText("Pick a random 10s pocket from the filtered table below and send straight to Hello A2A");
        styleAccentButton(auditionBtn, ThemeSupport.ACCENT_TEAL);
        undoDismissBtn.setEnabled(false);

        keysBoostSlider.setPreferredSize(new Dimension(110, 24));
        keysBoostSlider.setOpaque(false);
        keysBoostValue.setForeground(ThemeSupport.TEXT_PRIMARY);
        keysBoostValue.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));

        playRow.add(rollBtn);
        playRow.add(randomSendBtn);
        playRow.add(auditionBtn);
        playRow.add(Box.createHorizontalStrut(8));
        playRow.add(mutedLabel("Keys Boost:"));
        playRow.add(keysBoostSlider);
        playRow.add(keysBoostValue);
        playRow.add(Box.createHorizontalStrut(8));
        playRow.add(dismissBtn);
        playRow.add(undoDismissBtn);

        // Row 2: MusicCoCa Dispatch -> Hello A2A
        JPanel dispatchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        dispatchRow.setOpaque(false);
        dispatchRow.setAlignmentX(LEFT_ALIGNMENT);
        customLabelField.putClientProperty("JTextField.placeholderText", "Optional preset/ladder label...");
        pinRolesCheck.setOpaque(false);
        pinRolesCheck.setForeground(ThemeSupport.TEXT_PRIMARY);
        styleAccentButton(sendLiveBtn, ThemeSupport.STATUS_GREEN);
        styleAccentButton(buildLadderBtn, ThemeSupport.ACCENT_AMBER);

        dispatchRow.add(mutedLabel("Label:"));
        dispatchRow.add(customLabelField);
        dispatchRow.add(pinRolesCheck);
        dispatchRow.add(sendLiveBtn);
        dispatchRow.add(keepPresetBtn);
        dispatchRow.add(buildLadderBtn);

        card.add(songTitleLabel);
        card.add(Box.createVerticalStrut(2));
        card.add(showMetaLabel);
        card.add(Box.createVerticalStrut(4));
        card.add(badgeLabel);
        card.add(Box.createVerticalStrut(8));
        card.add(timelineCanvas);
        card.add(Box.createVerticalStrut(8));
        card.add(playRow);
        card.add(Box.createVerticalStrut(4));
        card.add(dispatchRow);
        return card;
    }

    private JPanel buildBrowseCard() {
        JPanel card = new JPanel(new BorderLayout(0, 6));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setBorder(ThemeSupport.cardBorder());

        JLabel header = new JLabel("TOP MATCHING POCKETS (click any row to audition or send)");
        header.setForeground(ThemeSupport.TEXT_MUTED);
        header.setFont(header.getFont().deriveFont(Font.BOLD, 11f));

        browseTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        browseTable.setRowHeight(24);
        browseTable.setBackground(ThemeSupport.BG_CARD);
        browseTable.setForeground(ThemeSupport.TEXT_PRIMARY);
        browseTable.setGridColor(ThemeSupport.BORDER_SUBTLE);
        browseTable.setFillsViewportHeight(true);

        JScrollPane scroll = new JScrollPane(browseTable);
        scroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE));
        card.add(header, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        statusLabel.setForeground(ThemeSupport.TEXT_MUTED);
        bar.add(statusLabel, BorderLayout.WEST);
        return bar;
    }

    private void wireInteractions() {
        dbPicker.addActionListener(e -> {
            if (syncingFilters || closed) {
                return;
            }
            PathItem item = (PathItem) dbPicker.getSelectedItem();
            Path current = repo.dbPath() == null ? null : repo.dbPath().toAbsolutePath().normalize();
            if (item != null && !item.path().equals(current)) {
                pendingRestoredYear = null;
                repo.setDbPath(item.path());
                musicCoCa.setIndexDbPath(item.path());
                syncingFilters = true;
                try {
                    if (yearBox.getItemCount() > 0) {
                        yearBox.setSelectedIndex(0);
                    }
                } finally {
                    syncingFilters = false;
                }
                reloadSummaryAndBrowse(true);
            }
        });
        sourceBox.addActionListener(e -> {
            if (!syncingFilters && !closed) {
                reloadSummaryAndBrowse(false);
            }
        });
        vibeBox.addActionListener(e -> {
            if (!syncingFilters && !closed) {
                reloadSummaryAndBrowse(false);
            }
        });
        yearBox.addActionListener(e -> {
            if (!syncingFilters && !closed) {
                pendingRestoredYear = null;
                reloadSummaryAndBrowse(false);
            }
        });
        keysOnlyCheck.addActionListener(e -> {
            if (!syncingFilters && !closed) {
                reloadSummaryAndBrowse(false);
            }
        });
        nearBpmCheck.addActionListener(e -> {
            if (!syncingFilters && !closed) {
                refreshNearBpmLabel();
                notifyNearBpmSettingsChanged();
                reloadSummaryAndBrowse(false);
            }
        });
        nearBpmTolSpinner.addChangeListener(e -> {
            if (!syncingFilters && !closed) {
                refreshNearBpmLabel();
                notifyNearBpmSettingsChanged();
                if (nearBpmCheck.isSelected()) {
                    reloadSummaryAndBrowse(false);
                }
            }
        });
        searchField.addActionListener(e -> {
            if (!syncingFilters && !closed) {
                reloadSummaryAndBrowse(false);
            }
        });

        rollBtn.addActionListener(e -> rollNow());
        randomSendBtn.addActionListener(e -> sendRandomFromTableToA2a());
        auditionBtn.addActionListener(e -> toggleAudition());
        dismissBtn.addActionListener(e -> dismissCurrent());
        undoDismissBtn.addActionListener(e -> undoLastDismiss());

        keysBoostSlider.addChangeListener(e -> keysBoostValue.setText(keysBoostSlider.getValue() + " dB"));

        sendLiveBtn.addActionListener(e -> dispatchToA2a(false));
        keepPresetBtn.addActionListener(e -> dispatchToA2a(true));
        buildLadderBtn.addActionListener(e -> buildGainLadder());

        timelineCanvas.setOnWindowClicked(w -> selectWindow(w, false));
        browseTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !suppressingTableSelection) {
                int row = browseTable.getSelectedRow();
                if (row >= 0 && row < tableModel.windows.size()) {
                    selectWindow(tableModel.windows.get(row), true);
                }
            }
        });
    }

    private RollFilter currentFilter() {
        String source = (String) sourceBox.getSelectedItem();
        String vibe = (String) vibeBox.getSelectedItem();
        Integer year = null;
        String yearSel = pendingRestoredYear != null
                ? pendingRestoredYear
                : (String) yearBox.getSelectedItem();
        if (yearSel != null && yearSel.matches("\\d{4}")) {
            year = Integer.valueOf(yearSel);
        }
        Double nearRef = (nearBpmCheck.isSelected() && referenceBpm > 0.0) ? referenceBpm : null;
        double nearTol = nearRef != null ? nearBpmTolerance() : 0.0;
        return new RollFilter(source, year, vibe, keysOnlyCheck.isSelected(), searchField.getText(), 0.0,
                nearRef, nearTol);
    }

    /** Updates the live reference BPM (with 2 BPM deadband unless {@code bypassDeadband} is true). */
    public void setReferenceBpm(double bpm) {
        setReferenceBpm(bpm, false);
    }

    public void setReferenceBpm(double bpm, boolean bypassDeadband) {
        if (!Double.isFinite(bpm) || bpm <= 0.0) {
            return;
        }
        Runnable task = () -> updateReferenceBpmOnEdt(bpm, bypassDeadband);
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    public boolean isNearBpmEnabled() {
        return nearBpmCheck.isSelected();
    }

    public int nearBpmTolerance() {
        return Math.clamp(
                ((Number) nearBpmTolSpinner.getValue()).intValue(),
                StudioSettings.MIN_ROULETTE_NEAR_BPM_TOLERANCE,
                StudioSettings.MAX_ROULETTE_NEAR_BPM_TOLERANCE);
    }

    public void setNearBpmFilter(boolean enabled, int tolerance) {
        int clampedTol = Math.clamp(
                tolerance,
                StudioSettings.MIN_ROULETTE_NEAR_BPM_TOLERANCE,
                StudioSettings.MAX_ROULETTE_NEAR_BPM_TOLERANCE);
        syncingFilters = true;
        try {
            nearBpmCheck.setSelected(enabled);
            nearBpmTolSpinner.setValue(clampedTol);
            refreshNearBpmLabel();
        } finally {
            syncingFilters = false;
        }
        notifyNearBpmSettingsChanged();
        reloadSummaryAndBrowse(false);
    }

    private void onHarmonicEngineChanged(StudioEvent.HarmonicEngineChangedEvent ev) {
        if (closed || ev == null) {
            return;
        }
        if (!ev.isRealLoopsActive()) {
            realLoopsWanderActive = false;
        }
        if (ev.bpm() > 0.0) {
            updateReferenceBpmOnEdt(ev.bpm(), true);
        }
    }

    private void onLoopTempoStateChanged(StudioEvent.LoopTempoStateEvent ev) {
        if (closed || ev == null) {
            return;
        }
        // Keep reference anchored to stable native BPM during Type-II Wander so the table doesn't flicker
        boolean wander = "type_ii_wander".equalsIgnoreCase(ev.bpmMode());
        realLoopsWanderActive = wander;
        double candidate = wander
                ? ev.nativeBpm()
                : (ev.targetBpm() > 0.0 ? ev.targetBpm() : ev.activeBpm());
        if (candidate > 0.0) {
            updateReferenceBpmOnEdt(candidate, false);
        }
    }

    private void onTransportStateChanged(StudioEvent.TransportStateEvent ev) {
        if (closed || ev == null || realLoopsWanderActive) {
            return;
        }
        if (ev.bpm() != null && ev.bpm() > 0) {
            updateReferenceBpmOnEdt(ev.bpm(), false);
        }
    }

    private void updateReferenceBpmOnEdt(double incomingBpm, boolean force) {
        if (closed || !Double.isFinite(incomingBpm) || incomingBpm <= 0.0) {
            return;
        }
        if (referenceBpm > 0.0 && !force && Math.abs(incomingBpm - referenceBpm) < REFERENCE_BPM_DEADBAND) {
            return;
        }
        boolean changed = Math.abs(incomingBpm - referenceBpm) >= 0.05;
        referenceBpm = incomingBpm;
        refreshNearBpmLabel();
        if (changed && nearBpmCheck.isSelected()) {
            reloadSummaryAndBrowse(false);
        }
    }

    private void refreshNearBpmLabel() {
        int tol = nearBpmTolerance();
        if (referenceBpm > 0.0) {
            nearBpmCheck.setText(String.format("Near %.0f", referenceBpm));
            nearBpmCheck.setToolTipText(String.format(
                    "Filter pockets to Near %.0f ±%d BPM (window.bpm > 0 and |bpm - ref| <= %d)",
                    referenceBpm, tol, tol));
        } else {
            nearBpmCheck.setText("Near BPM");
            nearBpmCheck.setToolTipText(String.format(
                    "Filter pockets near active song BPM (±%d BPM once tempo is known)", tol));
        }
    }

    private void notifyNearBpmSettingsChanged() {
        if (onNearBpmSettingsChanged != null) {
            onNearBpmSettingsChanged.accept(nearBpmCheck.isSelected(), nearBpmTolerance());
        }
    }

    private String noMatchesMessage() {
        if (nearBpmCheck.isSelected() && referenceBpm > 0.0) {
            return String.format("No pockets match Near %.0f ±%d BPM — widen tolerance or uncheck Near BPM.",
                    referenceBpm, nearBpmTolerance());
        }
        return "No matching pockets for active filters.";
    }

    private void reloadSummaryAndBrowse(boolean autoRollInitial) {
        if (closed || ioWorker.isShutdown()) {
            return;
        }
        RollFilter filter = currentFilter();
        ioWorker.execute(() -> {
            if (closed) {
                return;
            }
            try {
                PromptIndexSummary sum = repo.summary();
                List<PromptWindow> top = repo.browse(filter, 120);
                PromptWindow initial = (autoRollInitial && sum.activeWindows() > 0)
                        ? repo.roll(filter, rng)
                        : null;
                List<PromptWindow> siblings = initial != null ? repo.trackWindows(initial.trackId()) : List.of();
                SwingUtilities.invokeLater(() -> {
                    if (closed) {
                        return;
                    }
                    updateSummaryUi(sum);
                    tableModel.setWindows(top);
                    tableLoadedOnce = true;
                    if (initial != null) {
                        displayWindow(initial, siblings);
                    } else if (sum.activeWindows() == 0) {
                        setStatus("No active windows in " + repo.dbPath().getFileName()
                                + " (select another DB or run prompt_roulette.py index).");
                    } else if (top.isEmpty()) {
                        setStatus(noMatchesMessage());
                    } else if (nearBpmCheck.isSelected() && referenceBpm > 0.0) {
                        setStatus(String.format("Showing %d pockets matching Near %.0f ±%d BPM.",
                                top.size(), referenceBpm, nearBpmTolerance()));
                    }
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    if (!closed) {
                        setStatus("SQLite error: " + ex.getMessage());
                    }
                });
            }
        });
    }

    public void rollNow() {
        RollFilter filter = currentFilter();
        setStatus("Rolling...");
        ioWorker.execute(() -> {
            try {
                PromptWindow rolled = repo.roll(filter, rng);
                if (rolled == null) {
                    SwingUtilities.invokeLater(() -> setStatus("No matching windows for active filters."));
                    return;
                }
                List<PromptWindow> siblings = repo.trackWindows(rolled.trackId());
                SwingUtilities.invokeLater(() -> {
                    displayWindow(rolled, siblings);
                    setStatus("Rolled " + rolled.song() + " (" + rolled.vibe() + " @ " + rolled.formattedStart() + ")");
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> setStatus("Roll failed: " + ex.getMessage()));
            }
        });
    }

    private void selectWindow(PromptWindow w, boolean loadTrackSiblings) {
        if (w == null) {
            return;
        }
        if (!loadTrackSiblings) {
            displayWindow(w, timelineCanvas.trackWindows);
            return;
        }
        ioWorker.execute(() -> {
            try {
                List<PromptWindow> siblings = repo.trackWindows(w.trackId());
                SwingUtilities.invokeLater(() -> displayWindow(w, siblings));
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> displayWindow(w, List.of(w)));
            }
        });
    }

    private void displayWindow(PromptWindow w, List<PromptWindow> siblings) {
        player.stop();
        this.currentWindow = w;
        songTitleLabel.setText(w.song());
        showMetaLabel.setText(String.format("%s  ·  %s  ·  @ %s (%.0fs window / %.0fs total)",
                w.showDate(), w.venue(), w.formattedStart(), w.durationSec(), w.durationTotalSec()));
        String keysTag = w.keysActive() ? "KEYS ACTIVE" : "keys quiet";
        String modeTag = w.isDemixedAccomp() ? "ACCOMP ONLY" : "RAW MIX";
        badgeLabel.setText(String.format("[%s]  [%s]  %.0f BPM  ·  Quality %.2f  ·  %s  ·  Rolls %d",
                w.vibe().toUpperCase(), modeTag, w.bpm(), w.qualityScore(), keysTag, w.rollCount()));
        timelineCanvas.setTrackWindows(w.durationTotalSec(), siblings, w);
        buildLadderBtn.setEnabled(w.isDemixedAccomp() && !busy);
    }

    private void toggleAudition() {
        if (player.isPlaying()) {
            player.stop();
            setStatus("Stopped audition.");
            return;
        }
        PromptWindow target = currentWindow;
        if (target == null) {
            setStatus("Roll or pick a pocket first.");
            return;
        }
        double gainDb = keysBoostSlider.getValue();
        setStatus("Loading 48 kHz snippet...");
        ioWorker.execute(() -> {
            try {
                player.playWindow(target, gainDb, musicCoCa);
                SwingUtilities.invokeLater(() -> setStatus("Playing " + target.song() + " @ " + target.formattedStart()));
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> setStatus("Audition failed: " + ex.getMessage()));
            }
        });
    }

    private void dismissCurrent() {
        PromptWindow target = currentWindow;
        if (target == null) {
            return;
        }
        ioWorker.execute(() -> {
            try {
                boolean ok = repo.dismissWindow(target.windowId());
                if (ok) {
                    SwingUtilities.invokeLater(() -> {
                        lastDismissedWindowId = target.windowId();
                        undoDismissBtn.setEnabled(true);
                        setStatus("Dismissed window #" + target.windowId() + " (persisted).");
                        rollNow();
                    });
                }
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> setStatus("Dismiss failed: " + ex.getMessage()));
            }
        });
    }

    private void undoLastDismiss() {
        Long id = lastDismissedWindowId;
        if (id == null) {
            return;
        }
        ioWorker.execute(() -> {
            try {
                boolean ok = repo.undoDismissWindow(id);
                SwingUtilities.invokeLater(() -> {
                    if (ok) {
                        lastDismissedWindowId = null;
                        undoDismissBtn.setEnabled(false);
                        setStatus("Restored dismissed window #" + id + ".");
                        reloadSummaryAndBrowse(false);
                    }
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> setStatus("Undo failed: " + ex.getMessage()));
            }
        });
    }

    /**
     * Picks a random 10-second pocket from the currently displayed/filtered
     * {@code TOP MATCHING POCKETS} table (avoiding repeating the active pocket
     * when multiple rows exist), highlights it in the table, and dispatches it
     * live to Hello A2A via MusicCoCa. Falls back to {@code repo.roll(...)} if
     * the table has not populated yet.
     */
    public boolean sendRandomFromTableToA2a() {
        if (closed || busy) {
            return false;
        }
        List<PromptWindow> rows = tableModel.windows;
        if (!rows.isEmpty()) {
            List<Integer> candidateIndices = new ArrayList<>(rows.size());
            Long currentId = currentWindow != null ? currentWindow.windowId() : null;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.size() == 1 || currentId == null || rows.get(i).windowId() != currentId) {
                    candidateIndices.add(i);
                }
            }
            if (candidateIndices.isEmpty()) {
                candidateIndices.add(0);
            }
            int pickedRow = candidateIndices.get(rng.nextInt(candidateIndices.size()));
            PromptWindow chosen = rows.get(pickedRow);

            suppressingTableSelection = true;
            try {
                browseTable.setRowSelectionInterval(pickedRow, pickedRow);
                browseTable.scrollRectToVisible(browseTable.getCellRect(pickedRow, 0, true));
            } finally {
                suppressingTableSelection = false;
            }
            selectWindow(chosen, true);
            dispatchWindowToA2a(chosen, false);
            return true;
        }

        if (tableLoadedOnce) {
            setStatus(noMatchesMessage());
            return false;
        }

        // Initial table load still in flight -> roll directly against active filters (including Near BPM)
        RollFilter filter = currentFilter();
        double gainDb = keysBoostSlider.getValue();
        boolean pinRoles = pinRolesCheck.isSelected();
        String label = customLabelField.getText();
        setBusy(true, "Rolling random pocket & encoding via MusicCoCa (:8766)...");
        ioWorker.execute(() -> {
            try {
                PromptWindow rolled = repo.roll(filter, rng);
                if (rolled == null) {
                    SwingUtilities.invokeLater(() -> setBusy(false, noMatchesMessage()));
                    return;
                }
                List<PromptWindow> siblings = repo.trackWindows(rolled.trackId());
                SwingUtilities.invokeLater(() -> displayWindow(rolled, siblings));
                MusicCoCaBridge.SendResult res = musicCoCa.sendToA2a(new MusicCoCaBridge.SendRequest(
                        rolled.trackId(), rolled.startSec(), 10.0, gainDb, rolled.vibe(), label, false, pinRoles));
                if (res.ok()) {
                    bus.publish(new StudioEvent.PromptSelectedEvent(
                            rolled.windowId(), rolled.trackId(), rolled.song(), rolled.showDate(),
                            rolled.vibe(), res.presetId(), false, res.sentLive(), res.message(),
                            rolled.bpm(), System.nanoTime()));
                }
                SwingUtilities.invokeLater(() -> setBusy(false, res.message()));
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> setBusy(false, "Random send failed: " + ex.getMessage()));
            }
        });
        return true;
    }

    private void dispatchToA2a(boolean keepPreset) {
        dispatchWindowToA2a(currentWindow, keepPreset);
    }

    private void dispatchWindowToA2a(PromptWindow target, boolean keepPreset) {
        if (target == null || busy) {
            return;
        }
        String label = customLabelField.getText();
        double gainDb = keysBoostSlider.getValue();
        boolean pinRoles = pinRolesCheck.isSelected();
        setBusy(true, "Encoding " + target.song() + " (" + target.vibe() + ") via MusicCoCa (:8766)...");
        ioWorker.execute(() -> {
            MusicCoCaBridge.SendResult res = musicCoCa.sendToA2a(new MusicCoCaBridge.SendRequest(
                    target.trackId(), target.startSec(), 10.0, gainDb, target.vibe(), label, keepPreset, pinRoles));
            if (res.ok()) {
                bus.publish(new StudioEvent.PromptSelectedEvent(
                        target.windowId(), target.trackId(), target.song(), target.showDate(),
                        target.vibe(), res.presetId(), false, res.sentLive(), res.message(),
                        target.bpm(), System.nanoTime()));
            }
            SwingUtilities.invokeLater(() -> setBusy(false, res.message()));
        });
    }

    private void buildGainLadder() {
        PromptWindow target = currentWindow;
        if (target == null || busy || !target.isDemixedAccomp()) {
            return;
        }
        String label = customLabelField.getText();
        setBusy(true, "Building 3-rung gain ladder (-12 / -6 / 0 dB) via MusicCoCa (:8766)...");
        ioWorker.execute(() -> {
            MusicCoCaBridge.LadderResult res = musicCoCa.buildGainLadder(
                    target.trackId(), target.startSec(), label, 15);
            if (res.ok()) {
                bus.publish(new StudioEvent.PromptSelectedEvent(
                        target.windowId(), target.trackId(), target.song(), target.showDate(),
                        target.vibe(), res.ladderId(), true, false, res.message(),
                        target.bpm(), System.nanoTime()));
            }
            SwingUtilities.invokeLater(() -> setBusy(false, res.message()));
        });
    }

    /** Portable snapshot of active Prompt Roulette DB &amp; filters for Studio Profiles. */
    public record RouletteFilterState(
            String dbFileName,
            String sourceMode,
            String vibe,
            String year,
            boolean keysOnly,
            boolean nearBpmEnabled,
            int nearBpmTolerance,
            String searchQuery
    ) {
    }

    /** Captures current Prompt Roulette DB selection and filter controls (call on EDT). */
    public RouletteFilterState captureFilterState() {
        Path p = repo.dbPath();
        String dbName = p == null ? "" : p.getFileName().toString();
        String effectiveYear = pendingRestoredYear != null
                ? pendingRestoredYear
                : String.valueOf(yearBox.getSelectedItem());
        return new RouletteFilterState(
                dbName,
                String.valueOf(sourceBox.getSelectedItem()),
                String.valueOf(vibeBox.getSelectedItem()),
                effectiveYear,
                keysOnlyCheck.isSelected(),
                nearBpmCheck.isSelected(),
                nearBpmTolerance(),
                searchField.getText() == null ? "" : searchField.getText()
        );
    }

    /**
     * Restores Prompt Roulette DB selection and filter controls from a Studio Profile (call on EDT).
     *
     * <p><b>No-Race Contract:</b> strictly updates DB &amp; table filters without dispatching any live
     * prompt to Hello A2A, so it never races with {@code MrtConsolePanel.restoreSnapshot(...)}.
     */
    public void applyFilterState(RouletteFilterState state) {
        if (state == null || closed) {
            return;
        }
        syncingFilters = true;
        try {
            pendingRestoredYear = null;
            if (state.dbFileName() != null && !state.dbFileName().isBlank()) {
                for (int i = 0; i < dbPicker.getItemCount(); i++) {
                    PathItem item = dbPicker.getItemAt(i);
                    if (item != null && item.path().getFileName().toString().equals(state.dbFileName())) {
                        dbPicker.setSelectedIndex(i);
                        Path cur = repo.dbPath() == null ? null : repo.dbPath().toAbsolutePath().normalize();
                        if (!item.path().equals(cur)) {
                            repo.setDbPath(item.path());
                            musicCoCa.setIndexDbPath(item.path());
                        }
                        break;
                    }
                }
            }
            if (state.sourceMode() != null && !state.sourceMode().isBlank()) {
                sourceBox.setSelectedItem(state.sourceMode());
            }
            if (state.vibe() != null && !state.vibe().isBlank()) {
                vibeBox.setSelectedItem(state.vibe());
            }
            if (state.year() != null && !state.year().isBlank()) {
                String wantedYear = state.year().strip();
                yearBox.setSelectedItem(wantedYear);
                if (!"All Years".equals(wantedYear) && !wantedYear.equals(yearBox.getSelectedItem())) {
                    pendingRestoredYear = wantedYear;
                }
            }
            keysOnlyCheck.setSelected(state.keysOnly());
            nearBpmCheck.setSelected(state.nearBpmEnabled());
            int tol = Math.clamp(
                    state.nearBpmTolerance() > 0 ? state.nearBpmTolerance()
                            : StudioSettings.DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE,
                    StudioSettings.MIN_ROULETTE_NEAR_BPM_TOLERANCE,
                    StudioSettings.MAX_ROULETTE_NEAR_BPM_TOLERANCE);
            nearBpmTolSpinner.setValue(tol);
            searchField.setText(state.searchQuery() == null ? "" : state.searchQuery());
            refreshNearBpmLabel();
        } finally {
            syncingFilters = false;
        }
        reloadSummaryAndBrowse(false);
    }

    /** Selects a database by path (adding it to the picker if not already listed). */
    public void selectDatabase(Path dbPath) {
        if (dbPath == null) {
            return;
        }
        Path norm = dbPath.toAbsolutePath().normalize();
        for (int i = 0; i < dbPicker.getItemCount(); i++) {
            PathItem item = dbPicker.getItemAt(i);
            if (item != null && item.path().equals(norm)) {
                dbPicker.setSelectedIndex(i);
                return;
            }
        }
        String tag = Files.isRegularFile(norm) ? "" : " (missing)";
        PathItem added = new PathItem(norm.getFileName().toString() + tag, norm);
        dbPicker.addItem(added);
        dbPicker.setSelectedItem(added);
    }

    /** Package-private test inspection helper returning current year-filter items. */
    List<String> yearFilterItems() {
        List<String> out = new ArrayList<>(yearBox.getItemCount());
        for (int i = 0; i < yearBox.getItemCount(); i++) {
            out.add(yearBox.getItemAt(i));
        }
        return out;
    }

    /** Package-private test inspection helper returning current selected year filter. */
    String selectedYearFilter() {
        return (String) yearBox.getSelectedItem();
    }

    /** Package-private test helper for selecting a year filter item. */
    void selectYearFilter(String year) {
        yearBox.setSelectedItem(year);
    }

    private void updateSummaryUi(PromptIndexSummary sum) {
        summaryLabel.setText(String.format("%,d tracks · %,d songs · %,d active windows",
                sum.totalTracks(), sum.uniqueSongs(), sum.activeWindows()));
        String wantedYear = pendingRestoredYear;
        pendingRestoredYear = null;
        boolean needFallbackReload = false;
        syncingFilters = true;
        try {
            List<String> desired = new ArrayList<>();
            desired.add("All Years");
            for (Integer y : sum.years()) {
                desired.add(String.valueOf(y));
            }
            if (!comboItemsEqual(yearBox, desired)) {
                String prev = (String) yearBox.getSelectedItem();
                yearBox.removeAllItems();
                for (String item : desired) {
                    yearBox.addItem(item);
                }
                if (wantedYear != null && desired.contains(wantedYear)) {
                    yearBox.setSelectedItem(wantedYear);
                } else if (wantedYear != null) {
                    if (yearBox.getItemCount() > 0) {
                        yearBox.setSelectedIndex(0);
                    }
                    needFallbackReload = true;
                } else if (prev != null && desired.contains(prev)) {
                    yearBox.setSelectedItem(prev);
                } else if (yearBox.getItemCount() > 0) {
                    yearBox.setSelectedIndex(0);
                }
            } else if (wantedYear != null) {
                if (desired.contains(wantedYear)) {
                    yearBox.setSelectedItem(wantedYear);
                } else {
                    if (yearBox.getItemCount() > 0) {
                        yearBox.setSelectedIndex(0);
                    }
                    needFallbackReload = true;
                }
            }
        } finally {
            syncingFilters = false;
        }
        if (needFallbackReload && !closed) {
            reloadSummaryAndBrowse(false);
        }
    }

    private static boolean comboItemsEqual(JComboBox<String> box, List<String> desired) {
        if (box.getItemCount() != desired.size()) {
            return false;
        }
        for (int i = 0; i < desired.size(); i++) {
            if (!Objects.equals(box.getItemAt(i), desired.get(i))) {
                return false;
            }
        }
        return true;
    }

    private void setBusy(boolean busy, String message) {
        this.busy = busy;
        randomSendBtn.setEnabled(!busy);
        sendLiveBtn.setEnabled(!busy);
        keepPresetBtn.setEnabled(!busy);
        buildLadderBtn.setEnabled(!busy && currentWindow != null && currentWindow.isDemixedAccomp());
        setStatus(message);
    }

    /** Package-private test inspection helper returning current table row count. */
    int tableRowCount() {
        return tableModel.getRowCount();
    }

    /** Package-private test inspection helper returning immutable copy of visible table rows. */
    List<PromptWindow> visibleTableWindows() {
        return List.copyOf(tableModel.windows);
    }

    /** Package-private test inspection helper returning current Near BPM checkbox label. */
    String nearBpmLabelText() {
        return nearBpmCheck.getText();
    }

    /** Package-private test inspection helper returning current status bar message. */
    String statusText() {
        return statusLabel.getText();
    }

    private void setStatus(String msg) {
        statusLabel.setText(msg == null ? "" : msg);
    }

    private static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(ThemeSupport.TEXT_MUTED);
        return l;
    }

    private static void styleAccentButton(JButton btn, Color accent) {
        btn.setBackground(ThemeSupport.withAlpha(accent, 42));
        btn.setForeground(ThemeSupport.TEXT_PRIMARY);
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.withAlpha(accent, 145), 1, true),
                BorderFactory.createEmptyBorder(5, 11, 5, 11)));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public boolean awaitWorker(long timeoutMs) throws InterruptedException {
        return ioWorker.awaitTermination(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    @Override
    public void close() {
        closed = true;
        auditionUiTimer.stop();
        for (AutoCloseable sub : busSubscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
        player.close();
        ioWorker.shutdownNow();
    }

    private static final class WindowTableModel extends AbstractTableModel {
        private static final String[] COLS = {"Song", "Date", "Vibe", "Start", "BPM", "Keys", "Quality"};
        private List<PromptWindow> windows = List.of();

        void setWindows(List<PromptWindow> rows) {
            this.windows = rows == null ? List.of() : List.copyOf(rows);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return windows.size();
        }

        @Override
        public int getColumnCount() {
            return COLS.length;
        }

        @Override
        public String getColumnName(int col) {
            return COLS[col];
        }

        @Override
        public Object getValueAt(int row, int col) {
            PromptWindow w = windows.get(row);
            return switch (col) {
                case 0 -> w.song();
                case 1 -> w.showDate();
                case 2 -> w.vibe();
                case 3 -> w.formattedStart();
                case 4 -> Math.round(w.bpm());
                case 5 -> w.keysActive() ? "Yes" : "-";
                case 6 -> String.format("%.2f", w.qualityScore());
                default -> "";
            };
        }
    }

    private static final class TrackTimelineCanvas extends JPanel {
        private double totalSec = 180.0;
        private List<PromptWindow> trackWindows = List.of();
        private PromptWindow selected;
        private double playheadFrac = -1.0;
        private java.util.function.Consumer<PromptWindow> onWindowClicked;

        TrackTimelineCanvas() {
            setPreferredSize(new Dimension(760, 36));
            setMinimumSize(new Dimension(400, 32));
            setBackground(ThemeSupport.BG_APP);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (trackWindows.isEmpty() || totalSec <= 0.0 || onWindowClicked == null) {
                        return;
                    }
                    double clickSec = (e.getX() / (double) Math.max(1, getWidth())) * totalSec;
                    PromptWindow closest = null;
                    double bestDist = Double.MAX_VALUE;
                    for (PromptWindow w : trackWindows) {
                        double mid = w.startSec() + w.durationSec() * 0.5;
                        double d = Math.abs(mid - clickSec);
                        if (d < bestDist) {
                            bestDist = d;
                            closest = w;
                        }
                    }
                    if (closest != null) {
                        onWindowClicked.accept(closest);
                    }
                }
            });
        }

        void setOnWindowClicked(java.util.function.Consumer<PromptWindow> cb) {
            this.onWindowClicked = cb;
        }

        void setTrackWindows(double totalSec, List<PromptWindow> windows, PromptWindow selected) {
            this.totalSec = Math.max(10.0, totalSec);
            this.trackWindows = windows == null ? List.of() : List.copyOf(windows);
            this.selected = selected;
            repaint();
        }

        void setPlayheadFraction(double frac) {
            this.playheadFrac = frac;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(ThemeSupport.BG_APP);
            g2.fillRoundRect(0, 0, w, h, 8, 8);
            g2.setColor(ThemeSupport.BORDER_SUBTLE);
            g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);

            for (PromptWindow win : trackWindows) {
                int x1 = (int) Math.round((win.startSec() / totalSec) * w);
                int x2 = (int) Math.max(x1 + 6, Math.round(((win.startSec() + win.durationSec()) / totalSec) * w));
                boolean isSel = selected != null && win.windowId() == selected.windowId();
                Color c = switch (win.vibe()) {
                    case "peak" -> ThemeSupport.ACCENT_CORAL;
                    case "build" -> ThemeSupport.ACCENT_AMBER;
                    case "quiet" -> ThemeSupport.ACCENT_BLUE;
                    default -> ThemeSupport.ACCENT_TEAL;
                };
                g2.setColor(ThemeSupport.withAlpha(c, isSel ? 185 : 65));
                g2.fillRoundRect(x1, 4, x2 - x1, h - 8, 5, 5);
                if (isSel) {
                    g2.setColor(Color.WHITE);
                    g2.drawRoundRect(x1, 4, x2 - x1, h - 8, 5, 5);
                    if (playheadFrac >= 0.0) {
                        int px = x1 + (int) Math.round(playheadFrac * (x2 - x1));
                        g2.setColor(ThemeSupport.STATUS_GREEN);
                        g2.fillRect(px - 1, 3, 2, h - 6);
                    }
                }
            }
            g2.dispose();
        }
    }
}
