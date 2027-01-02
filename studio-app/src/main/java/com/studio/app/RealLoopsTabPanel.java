package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSessionGate;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.FakePcmAudioSink;
import com.studio.harmonic.realloops.JavaSoundPcmSink;
import com.studio.harmonic.realloops.PcmAudioSink;
import com.studio.harmonic.realloops.RealLoopAudioDecoder;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.harmonic.realloops.WavSectionLooperEngine;

/**
 * Tab 3 — Dedicated Real Loops library browser &amp; audition desk for prepared 48 kHz
 * demixed studio jam tracks ({@code track.json} + WAV/FLAC stems).
 *
 * <p>Mirrors {@code PromptRoulettePanel}'s FlatDarkLaf card layout and scales cleanly
 * from 2 manually prepared POC tracks up to 1,700+ overnight batch-processed tracks.
 */
public final class RealLoopsTabPanel extends JPanel implements AutoCloseable {

    private final RealLoopLibraryRepository repo;
    private final StudioHarmonicCoordinator coordinator;
    private final StudioSessionGate sessionGate;
    private final Runnable switchToPerformance;
    private final StudioEventBus previewBus;
    private final WavSectionLooperEngine previewEngine;
    private final ExecutorService ioWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "real-loops-io");
        t.setDaemon(true);
        return t;
    });

    private final JTextField searchField = new JTextField(16);
    private final JComboBox<String> keyBox = new JComboBox<>(new String[]{"All Keys"});
    private final JComboBox<String> modeBox = new JComboBox<>(new String[]{"All Modes"});
    private final JComboBox<String> bpmBox = new JComboBox<>(new String[]{
            "All BPM", "< 90", "90–110", "110–130", "130+"});
    private final JComboBox<String> sourceBox = new JComboBox<>(new String[]{"All Sources"});
    private final JCheckBox favoritesOnlyCheck = new JCheckBox("★ Favorites");
    private final JButton rescanBtn = new JButton("↻ Rescan");
    private final JLabel summaryLabel = new JLabel("Scanning Real Loops library...");

    private final JLabel titleLabel = new JLabel("Select a Real Loop track to preview or load");
    private final JLabel metaLabel = new JLabel(" ");
    private final JLabel notesLabel = new JLabel(" ");
    private final JPanel sectionsPreviewRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3)) {
        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            int avail = getParent() != null && getParent().getWidth() > 0
                    ? Math.max(280, getParent().getWidth() - 28)
                    : 960;
            int x = 0;
            int rows = 1;
            int rowH = 26;
            for (var c : getComponents()) {
                Dimension cd = c.getPreferredSize();
                rowH = Math.max(rowH, cd.height);
                if (x > 0 && x + cd.width > avail) {
                    rows++;
                    x = cd.width;
                } else {
                    x += (x > 0 ? 6 : 0) + cd.width;
                }
            }
            return new Dimension(d.width, rows * rowH + Math.max(0, rows - 1) * 4 + 8);
        }
    };
    private final JComboBox<StemMixMode> previewMixBox = new JComboBox<>(StemMixMode.values());
    private final JButton auditionBtn = new JButton("▶ Audition");
    private final JButton favoriteBtn = new JButton("☆ Favorite");
    private final JButton loadPerfBtn = new JButton("Load into Performance");
    private final JLabel statusLabel = new JLabel("Ready");

    private final TrackTableModel tableModel = new TrackTableModel();
    private final JTable trackTable = new JTable(tableModel);

    private volatile List<RealLoopTrack> allTracks = List.of();
    private RealLoopTrack selectedTrack;
    private int selectedPreviewSection;
    private boolean syncingFilters;
    private boolean busy;
    private volatile boolean closed;

    public RealLoopsTabPanel(
            RealLoopLibraryRepository repo,
            StudioHarmonicCoordinator coordinator,
            Runnable switchToPerformance,
            boolean fakeAudioMode
    ) {
        this(repo, coordinator, switchToPerformance, fakeAudioMode,
                new StudioSessionGate(SwingUtilities::invokeLater, SwingUtilities::isEventDispatchThread));
    }

    public RealLoopsTabPanel(
            RealLoopLibraryRepository repo,
            StudioHarmonicCoordinator coordinator,
            Runnable switchToPerformance,
            boolean fakeAudioMode,
            StudioSessionGate sessionGate
    ) {
        super(new BorderLayout(0, 10));
        this.repo = Objects.requireNonNull(repo, "repo");
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.sessionGate = Objects.requireNonNull(sessionGate, "sessionGate");
        this.switchToPerformance = switchToPerformance;

        this.previewBus = new StudioEventBus(Runnable::run);
        PcmAudioSink previewSink = fakeAudioMode ? new FakePcmAudioSink() : new JavaSoundPcmSink();
        this.previewEngine = new WavSectionLooperEngine(
                previewSink, previewBus, System::nanoTime, new AudiationController(),
                PcmAudioSink.SYSTEM_DEFAULT_DEVICE, StemMixMode.GUITAR_PLUS_KEYS, 0.0, false);
        try {
            this.previewEngine.setEventsSuppressed(true);

            setBackground(ThemeSupport.BG_APP);
            setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

            add(buildFilterCard(), BorderLayout.NORTH);
            add(buildCenterArea(), BorderLayout.CENTER);
            add(buildStatusBar(), BorderLayout.SOUTH);

            wireInteractions();
            rescanAsync();
        } catch (RuntimeException | Error failure) {
            try {
                close();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public int visibleTrackCount() {
        return tableModel.rows.size();
    }

    public int totalTrackCount() {
        return allTracks.size();
    }

    /** Returns the already-scanned immutable track list held by this tab (zero disk I/O). */
    public List<RealLoopTrack> cachedTracks() {
        return allTracks;
    }

    public RealLoopTrack selectedTrack() {
        return selectedTrack;
    }

    /** Stops any active in-tab audition playback (called on tab switch or Load). */
    public void stopAudition() {
        if (previewEngine.isPlaying()) {
            previewEngine.stop();
        }
        SwingUtilities.invokeLater(() -> auditionBtn.setText("▶ Audition"));
    }

    /** Re-scans configured Real Loops library directories off-EDT. */
    public void rescanAsync() {
        if (closed || ioWorker.isShutdown()) {
            return;
        }
        setStatus("Scanning Real Loops folders...");
        ioWorker.execute(() -> {
            if (closed) {
                return;
            }
            List<RealLoopTrack> scanned = repo.scanTracks();
            SwingUtilities.invokeLater(() -> {
                if (closed) {
                    return;
                }
                this.allTracks = scanned;
                rebuildFilterOptions(scanned);
                applyFilters();
                if (scanned.isEmpty()) {
                    setStatus("No track.json bundles found in " + repo.scanRoots()
                            + " — drop a prepared track folder and click Rescan.");
                } else {
                    setStatus("Ready · Loaded " + scanned.size() + " Real Loop track(s).");
                }
            });
        });
    }

    /** Loads the currently selected track into the Performance tab's WAV Section Looper. */
    public void loadSelectedTrackIntoPerformance(boolean autoPlay) {
        RealLoopTrack track = selectedTrack;
        if (track == null || busy) {
            return;
        }
        stopAudition();
        setBusy(true, "Loading 48 kHz stems for '" + track.title() + "'...");
        ioWorker.execute(() -> {
            try {
                // Decode 48 kHz stems off-EDT, then install through StudioSessionGate on UI thread (Q3.2, Q5)
                List<LoadedSectionAudio> decoded = RealLoopAudioDecoder.decodeTrack(track);
                sessionGate.execute(() -> {
                    if (closed) {
                        return;
                    }
                    try {
                        coordinator.loadPreDecodedRealLoopTrack(track, decoded, autoPlay);
                        setBusy(false, "Loaded '" + track.title() + "' (" + track.sections().size()
                                + " sections @ " + formatBpm(track.bpm()) + " BPM) into Performance.");
                        if (switchToPerformance != null) {
                            switchToPerformance.run();
                        }
                    } catch (Exception ex) {
                        setBusy(false, "Load failed: " + ex.getMessage());
                    }
                });
            } catch (Exception ex) {
                sessionGate.execute(() -> {
                    if (!closed) {
                        setBusy(false, "Load failed: " + ex.getMessage());
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------- UI Builders

    private JPanel buildFilterCard() {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setBorder(ThemeSupport.cardBorder());

        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setOpaque(false);
        JLabel title = new JLabel("REAL LOOPS — 48 kHz Demixed Studio Stems -> Performance Conductor");
        title.setForeground(ThemeSupport.TEXT_PRIMARY);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        summaryLabel.setForeground(ThemeSupport.TEXT_MUTED);
        topRow.add(title, BorderLayout.WEST);
        topRow.add(summaryLabel, BorderLayout.EAST);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        filters.setOpaque(false);
        searchField.putClientProperty("JTextField.placeholderText", "Search title / tags / source...");
        favoritesOnlyCheck.setOpaque(false);
        favoritesOnlyCheck.setForeground(ThemeSupport.TEXT_PRIMARY);
        rescanBtn.setFocusable(false);

        filters.add(mutedLabel("Search:"));
        filters.add(searchField);
        filters.add(mutedLabel("Key:"));
        filters.add(keyBox);
        filters.add(mutedLabel("Mode:"));
        filters.add(modeBox);
        filters.add(mutedLabel("BPM:"));
        filters.add(bpmBox);
        filters.add(mutedLabel("Source:"));
        filters.add(sourceBox);
        filters.add(favoritesOnlyCheck);
        filters.add(rescanBtn);

        card.add(topRow, BorderLayout.NORTH);
        card.add(filters, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildCenterArea() {
        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setOpaque(false);
        center.add(buildPreviewHeroCard(), BorderLayout.NORTH);
        center.add(buildLibraryTableCard(), BorderLayout.CENTER);
        return center;
    }

    private JPanel buildPreviewHeroCard() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setBorder(ThemeSupport.cardBorder());

        titleLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 20f));
        titleLabel.setAlignmentX(LEFT_ALIGNMENT);

        metaLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        metaLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        metaLabel.setAlignmentX(LEFT_ALIGNMENT);

        notesLabel.setForeground(ThemeSupport.TEXT_MUTED);
        notesLabel.setFont(notesLabel.getFont().deriveFont(Font.PLAIN, 12f));
        notesLabel.setAlignmentX(LEFT_ALIGNMENT);

        sectionsPreviewRow.setOpaque(false);
        sectionsPreviewRow.setAlignmentX(LEFT_ALIGNMENT);

        JPanel actionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        actionsRow.setOpaque(false);
        actionsRow.setAlignmentX(LEFT_ALIGNMENT);

        previewMixBox.setPreferredSize(new Dimension(108, 26));
        styleAccentButton(auditionBtn, ThemeSupport.ACCENT_BLUE);
        styleAccentButton(loadPerfBtn, ThemeSupport.ACCENT_TEAL);
        loadPerfBtn.setFont(loadPerfBtn.getFont().deriveFont(Font.BOLD, 12.5f));
        favoriteBtn.setFocusable(false);

        actionsRow.add(mutedLabel("Preview Mix:"));
        actionsRow.add(previewMixBox);
        actionsRow.add(auditionBtn);
        actionsRow.add(favoriteBtn);
        actionsRow.add(Box.createHorizontalStrut(10));
        actionsRow.add(loadPerfBtn);

        card.add(titleLabel);
        card.add(Box.createVerticalStrut(3));
        card.add(metaLabel);
        card.add(Box.createVerticalStrut(3));
        card.add(notesLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(sectionsPreviewRow);
        card.add(Box.createVerticalStrut(6));
        card.add(actionsRow);
        return card;
    }

    private JPanel buildLibraryTableCard() {
        JPanel card = new JPanel(new BorderLayout(0, 6));
        card.setBackground(ThemeSupport.BG_CARD);
        card.setBorder(ThemeSupport.cardBorder());

        JLabel header = new JLabel("REAL LOOPS LIBRARY (double-click or press Enter to load into Performance)");
        header.setForeground(ThemeSupport.TEXT_MUTED);
        header.setFont(header.getFont().deriveFont(Font.BOLD, 11f));

        trackTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        trackTable.setAutoCreateRowSorter(true);
        trackTable.setRowHeight(25);
        trackTable.setBackground(ThemeSupport.BG_CARD);
        trackTable.setForeground(ThemeSupport.TEXT_PRIMARY);
        trackTable.setGridColor(ThemeSupport.BORDER_SUBTLE);
        trackTable.setFillsViewportHeight(true);
        trackTable.getTableHeader().setBackground(ThemeSupport.BG_ELEVATED);
        trackTable.getTableHeader().setForeground(ThemeSupport.TEXT_PRIMARY);
        trackTable.getTableHeader().setFont(trackTable.getTableHeader().getFont().deriveFont(Font.BOLD, 11.5f));

        // Set crisp initial column widths
        int[] widths = {28, 240, 56, 84, 62, 165, 105, 150, 150};
        for (int i = 0; i < widths.length && i < trackTable.getColumnCount(); i++) {
            trackTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        JScrollPane scroll = new JScrollPane(trackTable);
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

    // ------------------------------------------------------------- Wiring

    private void wireInteractions() {
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilters();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilters();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilters();
            }
        });
        keyBox.addActionListener(e -> {
            if (!syncingFilters) {
                applyFilters();
            }
        });
        modeBox.addActionListener(e -> {
            if (!syncingFilters) {
                applyFilters();
            }
        });
        bpmBox.addActionListener(e -> {
            if (!syncingFilters) {
                applyFilters();
            }
        });
        sourceBox.addActionListener(e -> {
            if (!syncingFilters) {
                applyFilters();
            }
        });
        favoritesOnlyCheck.addActionListener(e -> {
            if (!syncingFilters) {
                applyFilters();
            }
        });
        rescanBtn.addActionListener(e -> rescanAsync());

        previewMixBox.addActionListener(e -> {
            StemMixMode m = (StemMixMode) previewMixBox.getSelectedItem();
            if (m != null) {
                previewEngine.setStemMixMode(m);
            }
        });
        auditionBtn.addActionListener(e -> toggleAudition());
        favoriteBtn.addActionListener(e -> toggleSelectedFavorite());
        loadPerfBtn.addActionListener(e -> loadSelectedTrackIntoPerformance(true));

        trackTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int viewRow = trackTable.getSelectedRow();
                if (viewRow >= 0) {
                    int modelRow = trackTable.convertRowIndexToModel(viewRow);
                    if (modelRow >= 0 && modelRow < tableModel.rows.size()) {
                        selectTrack(tableModel.rows.get(modelRow));
                    }
                }
            }
        });

        trackTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && trackTable.getSelectedRow() >= 0) {
                    loadSelectedTrackIntoPerformance(true);
                }
            }
        });

        trackTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && trackTable.getSelectedRow() >= 0) {
                    e.consume();
                    loadSelectedTrackIntoPerformance(true);
                }
            }
        });
    }

    private void rebuildFilterOptions(List<RealLoopTrack> tracks) {
        syncingFilters = true;
        try {
            Set<String> keys = new LinkedHashSet<>();
            Set<String> modes = new LinkedHashSet<>();
            Set<String> sources = new LinkedHashSet<>();
            for (RealLoopTrack t : tracks) {
                if (!t.key().isBlank()) {
                    keys.add(t.key());
                }
                if (!t.mode().isBlank()) {
                    modes.add(t.mode());
                }
                if (!t.source().isBlank()) {
                    sources.add(t.source());
                }
            }
            refillCombo(keyBox, "All Keys", keys);
            refillCombo(modeBox, "All Modes", modes);
            refillCombo(sourceBox, "All Sources", sources);
        } finally {
            syncingFilters = false;
        }
    }

    private static void refillCombo(JComboBox<String> box, String allLabel, Set<String> items) {
        String prev = (String) box.getSelectedItem();
        box.removeAllItems();
        box.addItem(allLabel);
        items.stream().sorted(String.CASE_INSENSITIVE_ORDER).forEach(box::addItem);
        if (prev != null) {
            box.setSelectedItem(prev);
        }
        if (box.getSelectedIndex() < 0) {
            box.setSelectedIndex(0);
        }
    }

    private void applyFilters() {
        String query = searchField.getText() == null ? "" : searchField.getText().strip().toLowerCase(Locale.ROOT);
        String keySel = (String) keyBox.getSelectedItem();
        String modeSel = (String) modeBox.getSelectedItem();
        String bpmSel = (String) bpmBox.getSelectedItem();
        String sourceSel = (String) sourceBox.getSelectedItem();
        boolean favOnly = favoritesOnlyCheck.isSelected();

        List<RealLoopTrack> filtered = new ArrayList<>();
        int totalSections = 0;
        for (RealLoopTrack t : allTracks) {
            totalSections += t.sections().size();
            if (favOnly && !repo.isFavorite(t.id())) {
                continue;
            }
            if (keySel != null && !keySel.equals("All Keys") && !t.key().equalsIgnoreCase(keySel)) {
                continue;
            }
            if (modeSel != null && !modeSel.equals("All Modes") && !t.mode().equalsIgnoreCase(modeSel)) {
                continue;
            }
            if (sourceSel != null && !sourceSel.equals("All Sources") && !t.source().equalsIgnoreCase(sourceSel)) {
                continue;
            }
            if (bpmSel != null && !matchesBpmBand(t.bpm(), bpmSel)) {
                continue;
            }
            if (!query.isEmpty() && !matchesQuery(t, query)) {
                continue;
            }
            filtered.add(t);
        }

        summaryLabel.setText(String.format("%,d / %,d tracks · %,d sections",
                filtered.size(), allTracks.size(), totalSections));
        tableModel.setRows(filtered, repo.favoriteIds());

        if (!filtered.isEmpty()) {
            int keepIdx = 0;
            if (selectedTrack != null) {
                for (int i = 0; i < filtered.size(); i++) {
                    if (filtered.get(i).id().equals(selectedTrack.id())) {
                        keepIdx = i;
                        break;
                    }
                }
            }
            trackTable.setRowSelectionInterval(keepIdx, keepIdx);
            selectTrack(filtered.get(keepIdx));
        } else {
            selectTrack(null);
        }
    }

    private void selectTrack(RealLoopTrack track) {
        if (selectedTrack != null && (track == null || !track.id().equals(selectedTrack.id()))) {
            stopAudition();
        }
        this.selectedTrack = track;
        this.selectedPreviewSection = 0;

        if (track == null) {
            titleLabel.setText("No matching Real Loop tracks");
            metaLabel.setText(" ");
            notesLabel.setText("Drop a folder with track.json + 48 kHz WAV/FLAC stems and click Rescan.");
            sectionsPreviewRow.removeAll();
            sectionsPreviewRow.revalidate();
            sectionsPreviewRow.repaint();
            auditionBtn.setEnabled(false);
            favoriteBtn.setEnabled(false);
            loadPerfBtn.setEnabled(false);
            return;
        }

        titleLabel.setText(track.title());
        metaLabel.setText(String.format("[%s]  ·  %s BPM (%d/4)  ·  [%s]  ·  %s",
                track.keyModeDisplay().isBlank() ? "Key —" : track.keyModeDisplay(),
                formatBpm(track.bpm()),
                track.beatsPerBar(),
                track.stemSummary().toUpperCase(Locale.ROOT),
                track.source().isBlank() ? "Local Library" : track.source()));
        notesLabel.setText(track.notes().isBlank()
                ? "Tags: " + (track.tags().isEmpty() ? "—" : String.join(", ", track.tags()))
                : track.notes());

        previewMixBox.setSelectedItem(track.defaultStemMix().resolveAvailable(
                track.hasAnyGuitarStem(), track.hasAnyOtherStem()));

        sectionsPreviewRow.removeAll();
        for (int i = 0; i < track.sections().size(); i++) {
            int idx = i;
            RealLoopSection sec = track.sections().get(i);
            String rungHint = sec.recommendedRung().isBlank() ? "" : " · " + sec.recommendedRung();
            JButton chip = new JButton(String.format("%s (%db%s): %s",
                    sec.name(), sec.bars(), rungHint, sec.chordSummary()));
            chip.setFocusable(false);
            chip.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            chip.setBackground(ThemeSupport.BG_ELEVATED);
            chip.setForeground(ThemeSupport.TEXT_PRIMARY);
            chip.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(3, 8, 3, 8)));
            chip.addActionListener(e -> {
                selectedPreviewSection = idx;
                if (previewEngine.isPlaying()) {
                    previewEngine.switchSectionNow(idx);
                }
            });
            sectionsPreviewRow.add(chip);
        }
        sectionsPreviewRow.revalidate();
        sectionsPreviewRow.repaint();

        boolean fav = repo.isFavorite(track.id());
        favoriteBtn.setText(fav ? "★ Favorited" : "☆ Favorite");
        auditionBtn.setEnabled(!busy);
        favoriteBtn.setEnabled(true);
        loadPerfBtn.setEnabled(!busy);
    }

    private void toggleAudition() {
        if (previewEngine.isPlaying()) {
            stopAudition();
            setStatus("Stopped audition.");
            return;
        }
        RealLoopTrack track = selectedTrack;
        if (track == null || busy) {
            return;
        }
        int startSec = Math.max(0, Math.min(selectedPreviewSection, track.sections().size() - 1));
        StemMixMode mix = (StemMixMode) previewMixBox.getSelectedItem();
        setStatus("Auditioning '" + track.title() + "'...");
        ioWorker.execute(() -> {
            try {
                // Pause Performance audio if playing so audition doesn't double-play
                if (coordinator.isRealLoopsActive() && coordinator.realLooper().isPlaying()) {
                    coordinator.stop();
                }
                previewEngine.setAudioDevice(coordinator.realLooper().audioDevice());
                previewEngine.setGainDb(coordinator.realLooper().gainDb());
                previewEngine.loadTrack(track, false);
                if (mix != null) {
                    previewEngine.setStemMixMode(mix);
                }
                if (startSec > 0) {
                    previewEngine.switchSectionNow(startSec);
                }
                previewEngine.play();
                SwingUtilities.invokeLater(() -> {
                    auditionBtn.setText("■ Stop Audition");
                    setStatus("Auditioning '" + track.title() + "' — " + track.sections().get(startSec).name());
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    auditionBtn.setText("▶ Audition");
                    setStatus("Audition failed: " + ex.getMessage());
                });
            }
        });
    }

    private void toggleSelectedFavorite() {
        if (selectedTrack == null) {
            return;
        }
        boolean nowFav = repo.toggleFavorite(selectedTrack.id());
        favoriteBtn.setText(nowFav ? "★ Favorited" : "☆ Favorite");
        applyFilters();
    }

    private void setBusy(boolean nextBusy, String msg) {
        this.busy = nextBusy;
        auditionBtn.setEnabled(!nextBusy && selectedTrack != null);
        loadPerfBtn.setEnabled(!nextBusy && selectedTrack != null);
        rescanBtn.setEnabled(!nextBusy);
        setStatus(msg);
    }

    private void setStatus(String msg) {
        statusLabel.setText(msg == null ? "" : msg);
    }

    private static boolean matchesBpmBand(double bpm, String band) {
        return switch (band) {
            case "< 90" -> bpm < 90.0;
            case "90–110" -> bpm >= 90.0 && bpm < 110.0;
            case "110–130" -> bpm >= 110.0 && bpm <= 130.0;
            case "130+" -> bpm > 130.0;
            default -> true;
        };
    }

    private static boolean matchesQuery(RealLoopTrack t, String q) {
        if (t.title().toLowerCase(Locale.ROOT).contains(q)
                || t.source().toLowerCase(Locale.ROOT).contains(q)
                || t.keyModeDisplay().toLowerCase(Locale.ROOT).contains(q)
                || t.notes().toLowerCase(Locale.ROOT).contains(q)) {
            return true;
        }
        for (String tag : t.tags()) {
            if (tag.toLowerCase(Locale.ROOT).contains(q)) {
                return true;
            }
        }
        return false;
    }

    private static String formatBpm(double bpm) {
        return Math.abs(bpm - Math.rint(bpm)) < 0.05
                ? String.valueOf((int) Math.rint(bpm))
                : String.format(Locale.ROOT, "%.1f", bpm);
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
                BorderFactory.createLineBorder(ThemeSupport.withAlpha(accent, 155), 1, true),
                BorderFactory.createEmptyBorder(5, 11, 5, 11)));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public boolean awaitWorker(long timeoutMs) throws InterruptedException {
        return ioWorker.awaitTermination(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                && previewEngine.pumpStopped();
    }

    @Override
    public void close() {
        closed = true;
        CockpitShutdown.all(previewEngine, previewBus, ioWorker::shutdownNow);
    }

    private static final class TrackTableModel extends AbstractTableModel {
        private static final String[] COLS = {
                "★", "Title", "Key", "Mode", "BPM", "Sections", "Stems", "Source", "Tags"
        };
        private List<RealLoopTrack> rows = List.of();
        private Set<String> favs = Set.of();

        void setRows(List<RealLoopTrack> rows, Set<String> favs) {
            this.rows = rows == null ? List.of() : List.copyOf(rows);
            this.favs = favs == null ? Set.of() : Set.copyOf(favs);
            fireTableDataChanged();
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
        public String getColumnName(int col) {
            return COLS[col];
        }

        @Override
        public Object getValueAt(int row, int col) {
            RealLoopTrack t = rows.get(row);
            return switch (col) {
                case 0 -> favs.contains(t.id()) ? "★" : "";
                case 1 -> t.title();
                case 2 -> t.key();
                case 3 -> t.mode();
                case 4 -> formatBpm(t.bpm());
                case 5 -> t.sectionNamesSummary();
                case 6 -> t.stemSummary();
                case 7 -> t.source();
                case 8 -> String.join(", ", t.tags());
                default -> "";
            };
        }
    }
}
