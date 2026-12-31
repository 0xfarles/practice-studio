package com.studio.app.chords;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.ChordVoicingService.ChordIdentity;
import com.studio.app.chords.ChordVoicingService.ConveyorCard;
import com.studio.events.ActiveChord;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.events.ChordVoicingConfig;
import com.studio.events.StudioEvent;
import com.studio.harmonic.HarmonicKeyContext;

/**
 * Tab A ({@code Chords}) inside {@link com.studio.app.LowerStageDeckPanel}:
 * <ul>
 *   <li><b>Top Row — Right-to-Left Progression Conveyor:</b> shows {@code NOW} plus the next 2–3
 *       upcoming chords with each chord's single {@code ★ Pinned} (or auto voice-led) voicing,
 *       gliding smoothly right-to-left on Beat 1 with a beat countdown on {@code NEXT}.</li>
 *   <li><b>Bottom Row — Collapsible Current-Chord Options Strip:</b> horizontal scrollable row
 *       showing all playable {@code Shell (R-3-7)}, {@code Upper 3-5-7 Triad}, {@code Core Triad},
 *       {@code Sus2/Sus4}, and {@code Full} options for the active chord; 1-click pins straight
 *       to the top conveyor row &amp; active profile.</li>
 * </ul>
 */
public final class ChordVoicingsTabPanel extends JPanel implements AutoCloseable {

    static final long SLIDE_ANIM_NANOS = 160_000_000L; // max 160 ms ease-out shift on Beat 1
    static final double MIN_STRIP_FOLLOW_SEC = 1.0;
    private static final int HOLD_RELEASE_DELAY_MS = 350;
    private static final int UNDO_BANNER_DURATION_MS = 4500;

    private record HeldStrip(ActiveChord chord, ChordIdentity identity, List<VoicingOption> options) {
    }

    private record UndoPinState(ChordIdentity identity, ChordVoicingConfig previousConfig) {
    }

    private record ModeOption(String key, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private static final ModeOption[] VIEW_MODES = {
            new ModeOption(ChordViewProfileSnapshot.MODE_SMART_SMALL, "Smart Small"),
            new ModeOption(ChordViewProfileSnapshot.MODE_CORE_TRIADS, "Core Triads"),
            new ModeOption(ChordViewProfileSnapshot.MODE_UPPER_TRIADS, "Upper 3-5-7"),
            new ModeOption(ChordViewProfileSnapshot.MODE_SHELLS, "Shells R-3-7"),
            new ModeOption(ChordViewProfileSnapshot.MODE_SUS, "Sus2 / Sus4"),
            new ModeOption(ChordViewProfileSnapshot.MODE_FULL, "Full Grips"),
            new ModeOption(ChordViewProfileSnapshot.MODE_ALL, "All")
    };

    private static final ModeOption[] STRING_SETS = {
            new ModeOption("all", "All Sets"),
            new ModeOption("top_3", "G-B-e"),
            new ModeOption("mid_3", "D-G-B"),
            new ModeOption("low_mid_3", "A-D-G"),
            new ModeOption("bottom_3", "E-A-D"),
            new ModeOption("shells", "Shells")
    };

    private static final ModeOption[] LABEL_MODES = {
            new ModeOption(ChordViewProfileSnapshot.LABELS_INTERVALS, "Intervals"),
            new ModeOption(ChordViewProfileSnapshot.LABELS_NOTES, "Notes"),
            new ModeOption(ChordViewProfileSnapshot.LABELS_DOTS, "Dots")
    };

    private final ChordVoicingService service;
    private final Runnable serviceListener;

    private final JComboBox<ModeOption> viewModeCombo = new JComboBox<>(VIEW_MODES);
    private final JComboBox<ModeOption> stringSetCombo = new JComboBox<>(STRING_SETS);
    private final JCheckBox includeSusCheck = new JCheckBox("+Sus", true);
    private final JCheckBox showEmbellishmentsCheck = new JCheckBox("H/P", true);
    private final JComboBox<ModeOption> labelsCombo = new JComboBox<>(LABEL_MODES);
    private final JCheckBox voiceLeadCheck = new JCheckBox("Lead", true);
    private final JToggleButton toggleOptionsBtn = new JToggleButton("▾ Opts", true);
    private final JButton clearPinsBtn = new JButton("Clear Pins");
    private final JButton configureNowBtn = new JButton("⚙ Chords");

    private final ConveyorCanvas conveyorCanvas = new ConveyorCanvas();
    private final JPanel optionsWrapper = new JPanel(new BorderLayout(0, 2));
    private final JLabel optionsHeaderLabel = new JLabel("OPTIONS — click any voicing to ★ Pin to conveyor");
    private final JPanel undoPinPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
    private final JLabel undoPinLabel = new JLabel();
    private final JButton undoPinBtn = new JButton("Undo");
    private final OptionsStripCanvas optionsCanvas = new OptionsStripCanvas();
    private final JScrollPane optionsScroll;
    private final Timer holdReleaseTimer;
    private final Timer undoBannerTimer;

    private List<ActiveChord> formChords = List.of();
    private int activeChordIndex = -1;
    private boolean audiationBlanked;
    private double beatsUntilChange = -1.0;
    private double beatFraction;
    private boolean playing;
    private int activeBpm = 120;
    private long slideStartNanos;
    private long slideDurationNanos = SLIDE_ANIM_NANOS;

    private List<ConveyorCard> currentCards = List.of();
    private List<VoicingOption> currentOptions = List.of();
    private ChordIdentity currentNowIdentity;
    private ActiveChord displayedStripChord;
    private ChordIdentity displayedStripIdentity;
    private List<VoicingOption> displayedStripOptions = List.of();
    private HeldStrip heldStrip;
    private UndoPinState lastPinUndo;
    private ChordVoicingConfigPopup openPopup;
    private boolean syncingUi;

    public ChordVoicingsTabPanel(ChordVoicingService service) {
        super(new BorderLayout(0, 4));
        this.service = Objects.requireNonNull(service, "service");

        setBackground(ThemeSupport.BG_CARD);
        setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

        this.optionsScroll = new JScrollPane(optionsCanvas,
                JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        optionsScroll.setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true));
        optionsScroll.getHorizontalScrollBar().setUnitIncrement(24);
        optionsScroll.setPreferredSize(new Dimension(540, 114));

        this.holdReleaseTimer = new Timer(HOLD_RELEASE_DELAY_MS, e -> releaseHeldStripNow());
        this.holdReleaseTimer.setRepeats(false);

        this.undoBannerTimer = new Timer(UNDO_BANNER_DURATION_MS, e -> hideUndoPinBanner());
        this.undoBannerTimer.setRepeats(false);

        add(buildToolbar(), BorderLayout.NORTH);
        add(conveyorCanvas, BorderLayout.CENTER);
        add(buildOptionsWrapper(), BorderLayout.SOUTH);

        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "releaseHeldStrip");
        getActionMap().put("releaseHeldStrip", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                releaseHeldStripNow();
            }
        });

        syncToolbarFromSnapshot();
        wireControls();

        this.serviceListener = () -> SwingUtilities.invokeLater(() -> {
            syncToolbarFromSnapshot();
            recomputeView(false, false);
        });
        this.service.addChangeListener(serviceListener);
    }

    static long computeSlideDurationNanos(double durationBeats, int bpm) {
        if (bpm <= 0 || durationBeats <= 0.0) {
            return SLIDE_ANIM_NANOS;
        }
        double chordSec = (durationBeats * 60.0) / bpm;
        long scaled = Math.round(chordSec * 0.20 * 1_000_000_000.0);
        return Math.max(1L, Math.min(SLIDE_ANIM_NANOS, scaled));
    }

    static boolean isTooShortToFollow(ActiveChord chord, int bpm) {
        if (chord == null || bpm <= 0 || chord.durationBeats() <= 0.0) {
            return false;
        }
        double chordSec = (chord.durationBeats() * 60.0) / bpm;
        return chordSec < MIN_STRIP_FOLLOW_SEC;
    }

    ChordIdentity visibleOptionsIdentity() {
        return displayedStripIdentity;
    }

    boolean isOptionsStripHeld() {
        return heldStrip != null;
    }

    boolean isUndoPinBannerVisible() {
        return undoPinPanel.isVisible();
    }

    String undoPinBannerText() {
        return undoPinLabel.getText();
    }

    void triggerUndoLastPin() {
        UndoPinState undo = lastPinUndo;
        hideUndoPinBanner();
        if (undo != null) {
            service.restoreChordConfig(undo.identity(), undo.previousConfig());
        }
    }

    void releaseHeldStripNow() {
        holdReleaseTimer.stop();
        if (heldStrip != null) {
            heldStrip = null;
            recomputeView(false, false);
        }
    }

    private void showUndoPinBanner(ChordIdentity identity, ChordVoicingConfig previousConfig) {
        this.lastPinUndo = new UndoPinState(identity, previousConfig);
        undoPinLabel.setText("Pinned ★ for " + identity.displaySymbol() + " —");
        undoPinPanel.setVisible(true);
        undoBannerTimer.restart();
    }

    private void hideUndoPinBanner() {
        undoBannerTimer.stop();
        this.lastPinUndo = null;
        undoPinPanel.setVisible(false);
    }

    public ChordVoicingService service() {
        return service;
    }

    public List<ConveyorCard> visibleConveyorCards() {
        return currentCards;
    }

    public List<VoicingOption> visibleCurrentOptions() {
        return currentOptions;
    }

    public boolean isOptionsStripExpanded() {
        return optionsWrapper.isVisible();
    }

    public boolean isAudiationBlanked() {
        return audiationBlanked;
    }

    public void setOptionsStripExpanded(boolean expanded) {
        service.setOptionsStripExpanded(expanded);
    }

    public boolean isShowEmbellishments() {
        return service.showEmbellishments();
    }

    public void setShowEmbellishments(boolean show) {
        service.setShowEmbellishments(show);
    }

    /** Updates live section key/mode context for diatonic embellishment filtering &amp; Money Note tagging. */
    public void onSectionContextChanged(String keyLabel, String modeLabel, Integer moneyNoteSemitone) {
        service.setHarmonicKeyContext(HarmonicKeyContext.parse(keyLabel, modeLabel, moneyNoteSemitone));
    }

    /** Called on EDT whenever the active harmonic progression chord changes. */
    public void onChordChanged(StudioEvent.ChordChangedEvent ev, List<ActiveChord> allFormChords) {
        if (ev == null) {
            return;
        }
        List<ActiveChord> nextForm = (allFormChords != null && !allFormChords.isEmpty())
                ? List.copyOf(allFormChords)
                : (ev.current() != null ? List.of(ev.current()) : List.of());

        if (ev.current() != null && ev.current().moneyNoteSemitone() != null) {
            HarmonicKeyContext cur = service.activeKeyContext();
            if (!cur.hasKeyAndMode() && !Objects.equals(cur.moneyNoteSemitone(), ev.current().moneyNoteSemitone())) {
                service.setHarmonicKeyContext(new HarmonicKeyContext(null, null, ev.current().moneyNoteSemitone()));
            }
        }

        if (ev.bpm() > 0) {
            this.activeBpm = ev.bpm();
        }
        boolean formChanged = !nextForm.equals(this.formChords);
        boolean indexAdvanced = !formChanged && this.activeChordIndex >= 0
                && ev.chordIndex() != this.activeChordIndex && playing;

        this.formChords = nextForm;
        this.activeChordIndex = ev.chordIndex();
        this.audiationBlanked = ev.audiationBlanked();
        if (indexAdvanced) {
            double durBeats = ev.current() != null ? ev.current().durationBeats() : 0.0;
            this.slideDurationNanos = computeSlideDurationNanos(durBeats, this.activeBpm);
            this.slideStartNanos = System.nanoTime();
        }
        if (formChanged && !nextForm.isEmpty()) {
            service.preSolveAsync(nextForm);
        }
        recomputeView(formChanged, false);
    }

    /** Called on EDT at 60 Hz for beat countdown &amp; smooth right-to-left nudge. */
    public void onBeatTick(StudioEvent.BeatTickEvent tick) {
        if (tick == null) {
            return;
        }
        this.beatsUntilChange = tick.beatsUntilChordChange();
        this.beatFraction = tick.beatFraction();
        this.playing = tick.playing();
        if (tick.bpm() > 0) {
            this.activeBpm = tick.bpm();
        }
        if (slideStartNanos > 0L) {
            long elapsed = System.nanoTime() - slideStartNanos;
            if (elapsed >= 0L && elapsed < Math.max(1L, slideDurationNanos)) {
                conveyorCanvas.repaint();
                return;
            }
            slideStartNanos = 0L;
            conveyorCanvas.invalidateBeatPaintKey();
            conveyorCanvas.repaint();
            return;
        }
        conveyorCanvas.onSteadyBeatTick(playing, activeChordIndex, beatsUntilChange, beatFraction, audiationBlanked);
    }

    /** Called on EDT when Audiation Lock toggles visibility. */
    public void onAudiationChanged(StudioEvent.AudiationVisibilityEvent ev) {
        if (ev == null) {
            return;
        }
        if (this.audiationBlanked != ev.blanked()) {
            this.audiationBlanked = ev.blanked();
            recomputeView(false, false);
        }
    }

    /** Lets clicking a chord pill in {@code HarmonicHeroPanel} while paused inspect its options. */
    public void inspectChordAt(int chordIndex, List<ActiveChord> allFormChords) {
        if (allFormChords == null || allFormChords.isEmpty()) {
            return;
        }
        int idx = Math.floorMod(chordIndex, allFormChords.size());
        this.formChords = List.copyOf(allFormChords);
        this.activeChordIndex = idx;
        this.heldStrip = null;
        this.holdReleaseTimer.stop();
        service.preSolveAsync(this.formChords);
        recomputeView(false, true);
    }

    /** Opens (or replaces) the non-modal per-chord configuration popup locked to {@code chord}. */
    public ChordVoicingConfigPopup openConfigPopupFor(ActiveChord chord, Component anchor) {
        if (chord == null) {
            return null;
        }
        if (openPopup != null && openPopup.isDisplayable()) {
            openPopup.dispose();
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        openPopup = new ChordVoicingConfigPopup(owner, service, chord, anchor != null ? anchor : this);
        openPopup.setVisible(true);
        return openPopup;
    }

    private JPanel buildToolbar() {
        viewModeCombo.setPreferredSize(new Dimension(108, 24));
        viewModeCombo.setFocusable(false);
        viewModeCombo.setToolTipText("Voicing filter: Smart Small shows actual-7th Shells & Upper 3-5-7 Triads for 7th chords");

        stringSetCombo.setPreferredSize(new Dimension(86, 24));
        stringSetCombo.setFocusable(false);
        stringSetCombo.setToolTipText("Filter triads to a specific 3-string set (G-B-e, D-G-B, A-D-G, E-A-D)");

        includeSusCheck.setOpaque(false);
        includeSusCheck.setFocusable(false);
        includeSusCheck.setForeground(ThemeSupport.ACCENT_VIOLET);
        includeSusCheck.setFont(includeSusCheck.getFont().deriveFont(Font.BOLD, 11f));
        includeSusCheck.setToolTipText("Include Sus2 / Sus4 / 7sus4 color voicings alongside triads");

        showEmbellishmentsCheck.setOpaque(false);
        showEmbellishmentsCheck.setFocusable(false);
        showEmbellishmentsCheck.setForeground(StudioChordBoxPainter.EMBELLISH_SKY);
        showEmbellishmentsCheck.setFont(showEmbellishmentsCheck.getFont().deriveFont(Font.BOLD, 11f));
        showEmbellishmentsCheck.setToolTipText("Show playable hammer-on / pull-off embellishment diamonds (◆ Sky = diatonic fill, ◆ Rose = ★ Money Note, ◇ Coral = blues b3→3)");

        labelsCombo.setPreferredSize(new Dimension(88, 24));
        labelsCombo.setFocusable(false);
        labelsCombo.setToolTipText("Inside-dot labels: Intervals (R·3·5·7), Note names, or clean Dots");

        voiceLeadCheck.setOpaque(false);
        voiceLeadCheck.setFocusable(false);
        voiceLeadCheck.setForeground(ThemeSupport.TEXT_MUTED);
        voiceLeadCheck.setFont(voiceLeadCheck.getFont().deriveFont(Font.PLAIN, 11f));
        voiceLeadCheck.setToolTipText("Auto voice-lead unpinned chords to the nearest fret position from the prior chord");

        toggleOptionsBtn.setFocusable(false);
        toggleOptionsBtn.setFont(toggleOptionsBtn.getFont().deriveFont(Font.BOLD, 11f));
        toggleOptionsBtn.setToolTipText("Collapse/expand bottom options strip (collapse for larger conveyor chord boxes)");

        clearPinsBtn.setFocusable(false);
        clearPinsBtn.setFont(clearPinsBtn.getFont().deriveFont(Font.PLAIN, 11f));
        clearPinsBtn.setToolTipText("Clear all ★ pinned chord voicings for the current track / profile");

        configureNowBtn.setFocusable(false);
        configureNowBtn.setFont(configureNowBtn.getFont().deriveFont(Font.BOLD, 11f));
        configureNowBtn.setToolTipText("Open configurable per-chord voicing popup for the active chord");

        List<Component> leftItems = List.of(
                mutedLabel("View:"),
                viewModeCombo,
                stringSetCombo,
                includeSusCheck,
                showEmbellishmentsCheck,
                labelsCombo,
                voiceLeadCheck);
        List<Component> rightItems = List.of(
                toggleOptionsBtn,
                clearPinsBtn,
                configureNowBtn);

        return new ResponsiveToolbarPanel(leftItems, rightItems, 4, 3);
    }

    /**
     * Single-row left/right toolbar at full cockpit width that cleanly wraps into two non-overlapping
     * rows whenever the host panel narrows (e.g. when the collapsible AI Jam Architect drawer opens).
     */
    private static final class ResponsiveToolbarPanel extends JPanel {
        private final List<Component> leftItems;
        private final List<Component> rightItems;
        private final int hgap;
        private final int vgap;

        ResponsiveToolbarPanel(List<Component> leftItems, List<Component> rightItems, int hgap, int vgap) {
            super(null);
            this.leftItems = List.copyOf(leftItems);
            this.rightItems = List.copyOf(rightItems);
            this.hgap = hgap;
            this.vgap = vgap;
            setOpaque(false);
            for (Component c : this.leftItems) {
                add(c);
            }
            for (Component c : this.rightItems) {
                add(c);
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Container parent = getParent();
            int availW = 0;
            if (parent != null && parent.getWidth() > 0) {
                Insets pi = parent.getInsets();
                availW = Math.max(1, parent.getWidth() - pi.left - pi.right);
            } else if (getWidth() > 0) {
                availW = getWidth();
            }
            return layoutItems(availW, false);
        }

        @Override
        public void doLayout() {
            layoutItems(getWidth(), true);
        }

        private Dimension layoutItems(int containerW, boolean applyBounds) {
            Insets in = getInsets();
            int innerW = Math.max(0, containerW - in.left - in.right);

            int leftW = rowWidth(leftItems);
            int rightW = rowWidth(rightItems);
            int singleRowW = leftW + (leftW > 0 && rightW > 0 ? hgap * 2 : 0) + rightW;
            int singleRowH = Math.max(rowHeight(leftItems), rowHeight(rightItems));

            if (innerW <= 0 || innerW >= singleRowW) {
                if (applyBounds) {
                    int x = in.left;
                    for (Component c : leftItems) {
                        if (!c.isVisible()) {
                            continue;
                        }
                        Dimension d = c.getPreferredSize();
                        c.setBounds(x, in.top + (singleRowH - d.height) / 2, d.width, d.height);
                        x += d.width + hgap;
                    }
                    int rx = in.left + Math.max(innerW, singleRowW) - rightW;
                    for (Component c : rightItems) {
                        if (!c.isVisible()) {
                            continue;
                        }
                        Dimension d = c.getPreferredSize();
                        c.setBounds(rx, in.top + (singleRowH - d.height) / 2, d.width, d.height);
                        rx += d.width + hgap;
                    }
                }
                return new Dimension(singleRowW + in.left + in.right, singleRowH + in.top + in.bottom);
            }

            // Narrow width: wrap leftItems flush-left, then place rightItems flush-right on a clean row below.
            int y = in.top;
            y = placeWrappedRows(leftItems, in.left, innerW, y, false, applyBounds);
            if (!leftItems.isEmpty() && !rightItems.isEmpty()) {
                y += vgap;
            }
            y = placeWrappedRows(rightItems, in.left, innerW, y, true, applyBounds);
            return new Dimension(Math.max(1, containerW), y + in.bottom);
        }

        private int placeWrappedRows(
                List<Component> items, int startX, int maxW, int startY, boolean alignRight, boolean applyBounds) {
            List<List<Component>> rows = new ArrayList<>();
            List<Integer> rowWidths = new ArrayList<>();
            List<Integer> rowHeights = new ArrayList<>();

            List<Component> curRow = new ArrayList<>();
            int curW = 0;
            int curH = 0;
            for (Component c : items) {
                if (!c.isVisible()) {
                    continue;
                }
                Dimension d = c.getPreferredSize();
                int nextW = curRow.isEmpty() ? d.width : curW + hgap + d.width;
                if (!curRow.isEmpty() && nextW > maxW) {
                    rows.add(curRow);
                    rowWidths.add(curW);
                    rowHeights.add(curH);
                    curRow = new ArrayList<>();
                    curW = d.width;
                    curH = d.height;
                } else {
                    curW = nextW;
                    curH = Math.max(curH, d.height);
                }
                curRow.add(c);
            }
            if (!curRow.isEmpty()) {
                rows.add(curRow);
                rowWidths.add(curW);
                rowHeights.add(curH);
            }

            int y = startY;
            for (int r = 0; r < rows.size(); r++) {
                if (r > 0) {
                    y += vgap;
                }
                List<Component> row = rows.get(r);
                int rw = rowWidths.get(r);
                int rh = rowHeights.get(r);
                if (applyBounds) {
                    int x = alignRight ? startX + Math.max(0, maxW - rw) : startX;
                    for (Component c : row) {
                        Dimension d = c.getPreferredSize();
                        c.setBounds(x, y + (rh - d.height) / 2, d.width, d.height);
                        x += d.width + hgap;
                    }
                }
                y += rh;
            }
            return y;
        }

        private int rowWidth(List<Component> items) {
            int total = 0;
            int count = 0;
            for (Component c : items) {
                if (!c.isVisible()) {
                    continue;
                }
                total += c.getPreferredSize().width;
                count++;
            }
            return count > 1 ? total + hgap * (count - 1) : total;
        }

        private static int rowHeight(List<Component> items) {
            int h = 0;
            for (Component c : items) {
                if (c.isVisible()) {
                    h = Math.max(h, c.getPreferredSize().height);
                }
            }
            return h;
        }
    }

    private JPanel buildOptionsWrapper() {
        optionsWrapper.setOpaque(false);
        optionsWrapper.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));

        JPanel headerRow = new JPanel(new BorderLayout(8, 0));
        headerRow.setOpaque(false);
        optionsHeaderLabel.setForeground(ThemeSupport.TEXT_MUTED);
        optionsHeaderLabel.setFont(optionsHeaderLabel.getFont().deriveFont(Font.BOLD, 10.5f));
        headerRow.add(optionsHeaderLabel, BorderLayout.CENTER);

        undoPinPanel.setOpaque(false);
        undoPinLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        undoPinLabel.setFont(undoPinLabel.getFont().deriveFont(Font.BOLD, 10.5f));
        undoPinBtn.setFocusable(false);
        undoPinBtn.setMargin(new java.awt.Insets(1, 6, 1, 6));
        undoPinBtn.setFont(undoPinBtn.getFont().deriveFont(Font.BOLD, 10f));
        undoPinBtn.addActionListener(e -> triggerUndoLastPin());
        undoPinPanel.add(undoPinLabel);
        undoPinPanel.add(undoPinBtn);
        undoPinPanel.setVisible(false);
        headerRow.add(undoPinPanel, BorderLayout.EAST);

        optionsWrapper.add(headerRow, BorderLayout.NORTH);
        optionsWrapper.add(optionsScroll, BorderLayout.CENTER);
        return optionsWrapper;
    }

    private void wireControls() {
        Runnable pushGlobals = () -> {
            if (syncingUi) {
                return;
            }
            ModeOption m = (ModeOption) viewModeCombo.getSelectedItem();
            ModeOption s = (ModeOption) stringSetCombo.getSelectedItem();
            ModeOption l = (ModeOption) labelsCombo.getSelectedItem();
            ChordViewProfileSnapshot cur = service.captureSnapshot();
            service.setGlobals(
                    m == null ? cur.defaultViewMode() : m.key(),
                    s == null ? cur.defaultStringSet() : s.key(),
                    includeSusCheck.isSelected(),
                    l == null ? cur.dotLabels() : l.key(),
                    voiceLeadCheck.isSelected(),
                    toggleOptionsBtn.isSelected(),
                    cur.conveyorCount(),
                    showEmbellishmentsCheck.isSelected()
            );
        };
        viewModeCombo.addActionListener(e -> pushGlobals.run());
        stringSetCombo.addActionListener(e -> pushGlobals.run());
        includeSusCheck.addActionListener(e -> pushGlobals.run());
        showEmbellishmentsCheck.addActionListener(e -> pushGlobals.run());
        labelsCombo.addActionListener(e -> pushGlobals.run());
        voiceLeadCheck.addActionListener(e -> pushGlobals.run());
        toggleOptionsBtn.addActionListener(e -> {
            if (!syncingUi) {
                service.setOptionsStripExpanded(toggleOptionsBtn.isSelected());
            }
        });
        clearPinsBtn.addActionListener(e -> service.clearAllPins());
        configureNowBtn.addActionListener(e -> {
            if (!currentCards.isEmpty()) {
                openConfigPopupFor(currentCards.get(0).chord(), configureNowBtn);
            }
        });
    }

    private void syncToolbarFromSnapshot() {
        syncingUi = true;
        try {
            ChordViewProfileSnapshot snap = service.captureSnapshot();
            selectMode(viewModeCombo, snap.defaultViewMode());
            selectMode(stringSetCombo, snap.defaultStringSet());
            includeSusCheck.setSelected(snap.includeSusOptions());
            showEmbellishmentsCheck.setSelected(snap.embellishmentsEnabled());
            selectMode(labelsCombo, snap.dotLabels());
            voiceLeadCheck.setSelected(snap.autoVoiceLead());
            toggleOptionsBtn.setSelected(snap.optionsStripExpanded());
            toggleOptionsBtn.setText(snap.optionsStripExpanded() ? "▾ Opts" : "▸ Opts");
            int pins = snap.pinnedChordCount();
            clearPinsBtn.setEnabled(pins > 0);
            clearPinsBtn.setText(pins > 0 ? "Clear ★" + pins : "Clear Pins");
            optionsWrapper.setVisible(snap.optionsStripExpanded() && !audiationBlanked);
        } finally {
            syncingUi = false;
        }
    }

    private void recomputeView(boolean formChanged, boolean forceStripUpdate) {
        boolean stripContentChanged = false;
        if (formChords.isEmpty() || activeChordIndex < 0) {
            service.clearActiveConveyor();
            currentCards = List.of();
            currentOptions = List.of();
            currentNowIdentity = null;
            displayedStripChord = null;
            displayedStripIdentity = null;
            displayedStripOptions = List.of();
            heldStrip = null;
            holdReleaseTimer.stop();
            configureNowBtn.setText("⚙ Chords");
            configureNowBtn.setEnabled(false);
            optionsHeaderLabel.setText("Load a Real Loop, ChordPulse arrangement, or Jam Deck vamp to view triad & shell voicings");
            stripContentChanged = true;
        } else {
            currentCards = service.updateActiveConveyor(formChords, activeChordIndex);
            ConveyorCard nowCard = currentCards.get(0);
            currentNowIdentity = nowCard.identity();
            configureNowBtn.setText("⚙ " + currentNowIdentity.displaySymbol());
            configureNowBtn.setEnabled(true);

            if (heldStrip != null) {
                List<VoicingOption> refreshedHeld = service.optionsForChord(heldStrip.identity(), false);
                if (!refreshedHeld.equals(heldStrip.options())) {
                    heldStrip = new HeldStrip(heldStrip.chord(), heldStrip.identity(), refreshedHeld);
                    stripContentChanged = true;
                }
                displayedStripChord = heldStrip.chord();
                displayedStripIdentity = heldStrip.identity();
                displayedStripOptions = heldStrip.options();
                currentOptions = displayedStripOptions;
                updateOptionsHeader();
            } else {
                boolean followNow = forceStripUpdate
                        || formChanged
                        || displayedStripIdentity == null
                        || !playing
                        || !isTooShortToFollow(nowCard.chord(), activeBpm);
                if (followNow) {
                    if (!Objects.equals(displayedStripIdentity, currentNowIdentity)) {
                        stripContentChanged = true;
                    }
                    displayedStripChord = nowCard.chord();
                    displayedStripIdentity = currentNowIdentity;
                }
                List<VoicingOption> nextOpts = service.optionsForChord(displayedStripIdentity, false);
                if (!nextOpts.equals(displayedStripOptions)) {
                    displayedStripOptions = nextOpts;
                    stripContentChanged = true;
                }
                currentOptions = displayedStripOptions;
                updateOptionsHeader();
            }
        }

        boolean showOpts = service.captureSnapshot().optionsStripExpanded() && !audiationBlanked;
        if (optionsWrapper.isVisible() != showOpts) {
            optionsWrapper.setVisible(showOpts);
            revalidate();
        }
        if (stripContentChanged) {
            optionsCanvas.syncPreferredSize();
        }
        conveyorCanvas.repaint();
        optionsCanvas.repaint();
    }

    private void updateOptionsHeader() {
        if (heldStrip != null) {
            ChordVoicingConfig cfg = service.configFor(heldStrip.identity());
            String pinStatus = cfg.hasPin() ? "★ Pinned " + cfg.pinnedFrets() : "Auto voice-led";
            optionsHeaderLabel.setText(String.format(
                    "Options for %s — held while pointer is here  (%d shapes · %s · Esc to release)",
                    heldStrip.identity().displaySymbol(), heldStrip.options().size(), pinStatus));
            return;
        }
        if (displayedStripIdentity == null) {
            return;
        }
        ChordVoicingConfig cfg = service.configFor(displayedStripIdentity);
        String pinStatus = cfg.hasPin() ? "★ Pinned " + cfg.pinnedFrets() : "Auto voice-led";
        if (currentNowIdentity != null && !Objects.equals(displayedStripIdentity, currentNowIdentity)) {
            optionsHeaderLabel.setText(String.format(
                    "OPTIONS FOR %s  (holding across brief %s · %d shapes · %s)",
                    displayedStripIdentity.displaySymbol(), currentNowIdentity.displaySymbol(),
                    displayedStripOptions.size(), pinStatus));
        } else {
            optionsHeaderLabel.setText(String.format(
                    "OPTIONS FOR %s  (%d shapes · %s)  —  click any box to ★ Pin to conveyor · right-click for popup",
                    displayedStripIdentity.displaySymbol(), displayedStripOptions.size(), pinStatus));
        }
    }

    private static void selectMode(JComboBox<ModeOption> box, String key) {
        if (key == null) {
            return;
        }
        for (int i = 0; i < box.getItemCount(); i++) {
            ModeOption m = box.getItemAt(i);
            if (m != null && m.key().equalsIgnoreCase(key)) {
                box.setSelectedIndex(i);
                return;
            }
        }
    }

    private static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(ThemeSupport.TEXT_MUTED);
        l.setFont(l.getFont().deriveFont(Font.PLAIN, 11f));
        return l;
    }

    @Override
    public void close() {
        holdReleaseTimer.stop();
        undoBannerTimer.stop();
        service.removeChangeListener(serviceListener);
        if (openPopup != null && openPopup.isDisplayable()) {
            openPopup.dispose();
        }
    }

    // --------------------------------------------------- Top Row: Right-to-Left Conveyor

    private final class ConveyorCanvas extends JPanel {
        private static final Font FONT_MONO_10 = new Font(Font.MONOSPACED, Font.PLAIN, 10);

        private final List<Rectangle> cardRects = new ArrayList<>();
        private int hoveredIdx = -1;

        // Cached derived fonts (Finding 8 / Q3.1)
        private Font cachedBaseFont;
        private Font fontAudiation16;
        private Font fontWaiting13;
        private Font fontArrow12;
        private Font fontTag105;
        private Font fontSymNow15;
        private Font fontSymOther135;
        private Font fontBadge10;

        // Paint-key & small dirty rectangles for steady beat ticks
        private boolean hasLastBeatKey;
        private boolean lastPlaying;
        private int lastChordIdx;
        private boolean lastAudiation;
        private int lastTenths = -1;
        private int lastPulseBucket;
        private int lastUrgencyBucket = -1;
        private Rectangle nowPulseDotRect;
        private Rectangle nextCountdownRect;
        private Rectangle nextUrgencyBarRect;

        void invalidateBeatPaintKey() {
            hasLastBeatKey = false;
        }

        void onSteadyBeatTick(
                boolean isPlaying,
                int chordIdx,
                double beatsRemaining,
                double beatFrac,
                boolean isAudiation
        ) {
            int tenths = (isPlaying && beatsRemaining > 0.0) ? (int) Math.round(beatsRemaining * 10.0) : -1;
            int pulseBucket = isPlaying ? (int) Math.floor(Math.clamp(beatFrac, 0.0, 0.9999) * 8.0) : 0;
            int urgencyBucket = (isPlaying && beatsRemaining > 0.0 && beatsRemaining <= 2.0)
                    ? (int) Math.round(beatsRemaining * 10.0)
                    : -1;

            if (hasLastBeatKey
                    && isPlaying == lastPlaying
                    && chordIdx == lastChordIdx
                    && isAudiation == lastAudiation
                    && tenths == lastTenths
                    && pulseBucket == lastPulseBucket
                    && urgencyBucket == lastUrgencyBucket) {
                return;
            }
            boolean playingChanged = !hasLastBeatKey || isPlaying != lastPlaying;
            boolean chordOrAudiationChanged = !hasLastBeatKey
                    || chordIdx != lastChordIdx
                    || isAudiation != lastAudiation;
            boolean tenthsChanged = playingChanged || tenths != lastTenths;
            boolean pulseChanged = playingChanged || pulseBucket != lastPulseBucket;
            boolean urgencyChanged = playingChanged || urgencyBucket != lastUrgencyBucket;

            hasLastBeatKey = true;
            lastPlaying = isPlaying;
            lastChordIdx = chordIdx;
            lastAudiation = isAudiation;
            lastTenths = tenths;
            lastPulseBucket = pulseBucket;
            lastUrgencyBucket = urgencyBucket;

            if (currentCards.isEmpty() || isAudiation) {
                if (chordOrAudiationChanged) {
                    repaint();
                }
                return;
            }
            if (chordOrAudiationChanged) {
                repaint();
                return;
            }

            Rectangle dirty = null;
            if (pulseChanged && nowPulseDotRect != null) {
                dirty = new Rectangle(nowPulseDotRect);
            }
            if (tenthsChanged && nextCountdownRect != null) {
                dirty = (dirty == null) ? new Rectangle(nextCountdownRect) : dirty.union(nextCountdownRect);
            }
            if (urgencyChanged && nextUrgencyBarRect != null) {
                dirty = (dirty == null) ? new Rectangle(nextUrgencyBarRect) : dirty.union(nextUrgencyBarRect);
            }
            if (dirty != null) {
                repaint(dirty);
            } else {
                repaint();
            }
        }

        private void ensureCachedFonts() {
            Font base = getFont();
            if (base != null && base.equals(cachedBaseFont)) {
                return;
            }
            cachedBaseFont = base;
            Font ref = base != null ? base : FONT_MONO_10;
            fontAudiation16 = ref.deriveFont(Font.BOLD, 16f);
            fontWaiting13 = ref.deriveFont(Font.ITALIC, 13f);
            fontArrow12 = ref.deriveFont(Font.BOLD, 12f);
            fontTag105 = ref.deriveFont(Font.BOLD, 10.5f);
            fontSymNow15 = ref.deriveFont(Font.BOLD, 15f);
            fontSymOther135 = ref.deriveFont(Font.BOLD, 13.5f);
            fontBadge10 = ref.deriveFont(Font.BOLD, 10f);
        }

        ConveyorCanvas() {
            setOpaque(true);
            setBackground(ThemeSupport.BG_APP);
            setMinimumSize(new Dimension(420, 128));
            setPreferredSize(new Dimension(540, 152));
            setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Top progression conveyor (NOW + upcoming pinned/voice-led chords). Click any card to configure that chord.");

            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int idx = hitTest(e.getPoint());
                    if (idx != hoveredIdx) {
                        hoveredIdx = idx;
                        updateConveyorTooltip(idx);
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    if (hoveredIdx != -1) {
                        hoveredIdx = -1;
                        updateConveyorTooltip(-1);
                        repaint();
                    }
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    int idx = hitTest(e.getPoint());
                    if (idx >= 0 && idx < currentCards.size() && !audiationBlanked) {
                        openConfigPopupFor(currentCards.get(idx).chord(), ConveyorCanvas.this);
                    }
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        private void updateConveyorTooltip(int idx) {
            if (idx < 0 || idx >= currentCards.size() || audiationBlanked) {
                setToolTipText("Top progression conveyor (NOW + upcoming pinned/voice-led chords). Click any card to configure.");
                return;
            }
            ConveyorCard c = currentCards.get(idx);
            VoicingOption v = c.voicing();
            if (v == null) {
                setToolTipText(c.identity().displaySymbol() + " — click to configure");
                return;
            }
            List<EmbellishmentHint> hints = service.embellishmentsFor(v, c.identity(), 2);
            String hp = formatEmbellishmentCues(hints);
            setToolTipText(c.identity().displaySymbol() + " · " + v.badge() + " [" + v.fretSignature() + "]"
                    + (hp.isEmpty() ? "" : "  |  H/P: " + hp) + "  (click to configure)");
        }

        private int hitTest(Point p) {
            for (int i = 0; i < cardRects.size(); i++) {
                if (cardRects.get(i).contains(p)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            ensureCachedFonts();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                g2.setColor(ThemeSupport.BG_APP);
                g2.fillRect(0, 0, w, h);

                if (audiationBlanked) {
                    nowPulseDotRect = null;
                    nextCountdownRect = null;
                    nextUrgencyBarRect = null;
                    g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 26));
                    g2.fillRoundRect(14, 14, w - 28, h - 28, 10, 10);
                    g2.setColor(ThemeSupport.ACCENT_AMBER);
                    g2.setFont(fontAudiation16);
                    String msg = "AUDIATION LOCK — CHORD FINGERINGS HIDDEN";
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, h / 2 + 5);
                    cardRects.clear();
                    return;
                }

                if (currentCards.isEmpty()) {
                    nowPulseDotRect = null;
                    nextCountdownRect = null;
                    nextUrgencyBarRect = null;
                    g2.setColor(ThemeSupport.TEXT_MUTED);
                    g2.setFont(fontWaiting13);
                    String msg = "Waiting for progression — load a Real Loop, ChordPulse jam, or Jam Deck vamp";
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, h / 2 + 4);
                    cardRects.clear();
                    return;
                }

                // Subtle scaled ease-out right-to-left nudge on Beat 1 chord transition
                double slideOffsetPx = 0.0;
                if (slideStartNanos > 0L) {
                    long elapsed = System.nanoTime() - slideStartNanos;
                    long dur = Math.max(1L, slideDurationNanos);
                    if (elapsed >= 0L && elapsed < dur) {
                        double t = 1.0 - (elapsed / (double) dur);
                        double eased = t * t * t; // cubic ease-out
                        slideOffsetPx = eased * 32.0;
                    } else {
                        slideStartNanos = 0L;
                    }
                }

                int count = currentCards.size();
                int padX = 10;
                int padY = 8;
                int arrowGap = 18;
                int availW = Math.max(120, w - padX * 2 - Math.max(0, count - 1) * arrowGap);
                // NOW card gets slightly more width (~1.18x) so it dominates cleanly on the left
                double totalUnits = count == 1 ? 1.0 : 1.18 + (count - 1);
                int cardH = Math.max(88, h - padY * 2);
                String labelMode = service.captureSnapshot().dotLabels();

                nowPulseDotRect = null;
                nextCountdownRect = null;
                nextUrgencyBarRect = null;
                cardRects.clear();
                double curX = padX + slideOffsetPx;
                for (int i = 0; i < count; i++) {
                    double units = (i == 0 && count > 1) ? 1.18 : 1.0;
                    int cardW = (int) Math.round((availW * units) / totalUnits);
                    int x = (int) Math.round(curX);
                    Rectangle rect = new Rectangle(x, padY, cardW, cardH);
                    cardRects.add(rect);

                    paintConveyorCard(g2, rect, currentCards.get(i), i, i == hoveredIdx, labelMode);

                    if (i + 1 < count) {
                        // Subtle right-to-left chevron indicating incoming progression flow
                        int ax = x + cardW + arrowGap / 2;
                        int ay = padY + cardH / 2;
                        g2.setColor(ThemeSupport.withAlpha(ThemeSupport.TEXT_MUTED, 130));
                        g2.setFont(fontArrow12);
                        g2.drawString("◀", ax - 4, ay + 4);
                    }
                    curX += cardW + arrowGap;
                }
            } finally {
                g2.dispose();
            }
        }

        private void paintConveyorCard(
                Graphics2D g2,
                Rectangle r,
                ConveyorCard card,
                int slot,
                boolean hovered,
                String labelMode
        ) {
            boolean isNow = (slot == 0);
            boolean isNext = (slot == 1);
            boolean dimmed = slot >= 2;

            Color bg = isNow
                    ? ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, hovered ? 36 : 24)
                    : (hovered ? ThemeSupport.BG_ELEVATED : ThemeSupport.BG_CARD);
            g2.setColor(bg);
            g2.fillRoundRect(r.x, r.y, r.width, r.height, 9, 9);

            Color border = isNow
                    ? ThemeSupport.ACCENT_TEAL
                    : (hovered ? ThemeSupport.ACCENT_BLUE
                            : (isNext ? ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 130)
                                    : ThemeSupport.BORDER_SUBTLE));
            g2.setColor(border);
            g2.setStroke(new BasicStroke(isNow ? 1.8f : 1.0f));
            g2.drawRoundRect(r.x, r.y, r.width, r.height, 9, 9);

            // Header row: slot badge + chord symbol
            int headY = r.y + 16;
            String slotTag;
            Color tagColor;
            if (isNow) {
                slotTag = "● NOW";
                tagColor = ThemeSupport.ACCENT_TEAL;
            } else if (isNext) {
                if (playing && beatsUntilChange > 0.0) {
                    slotTag = String.format("NEXT %.1fb", beatsUntilChange);
                } else {
                    slotTag = "NEXT";
                }
                tagColor = ThemeSupport.ACCENT_AMBER;
                nextCountdownRect = new Rectangle(r.x + 2, r.y + 2, Math.max(24, r.width - 4), 20);
            } else {
                slotTag = "+" + slot;
                tagColor = ThemeSupport.TEXT_MUTED;
            }

            g2.setFont(fontTag105);
            g2.setColor(tagColor);
            g2.drawString(slotTag, r.x + 8, headY);
            int tagW = g2.getFontMetrics().stringWidth(slotTag);

            g2.setFont(isNow ? fontSymNow15 : fontSymOther135);
            g2.setColor(dimmed ? ThemeSupport.TEXT_MUTED : ThemeSupport.TEXT_PRIMARY);
            String sym = ChordVoicingConfigPopup.fitText(
                    card.identity().displaySymbol(), g2.getFontMetrics(), Math.max(24, r.width - tagW - 22));
            g2.drawString(sym, r.x + 14 + tagW, headY);

            // Voicing badge line (★ pinned vs auto voice-led)
            VoicingOption v = card.voicing();
            int subY = headY + 14;
            if (v != null) {
                g2.setFont(fontBadge10);
                String badge = (card.pinned() ? "★ " : "") + v.badge();
                g2.setColor(card.pinned() ? ThemeSupport.ACCENT_TEAL
                        : (dimmed ? ThemeSupport.TEXT_MUTED : ChordVoicingConfigPopup.badgeColor(v.category())));
                String fitBadge = ChordVoicingConfigPopup.fitText(badge, g2.getFontMetrics(), r.width - 14);
                g2.drawString(fitBadge, r.x + 8, subY);

                // Vertical chord box centered horizontally inside card
                int boxTop = subY + 4;
                int captionH = 17;
                int boxH = Math.max(40, r.height - (boxTop - r.y) - captionH - 4);
                int boxW = Math.min(r.width - 14, Math.max(66, (int) Math.round(boxH * 1.12)));
                int boxX = r.x + (r.width - boxW) / 2;
                List<EmbellishmentHint> hints = service.embellishmentsFor(v, card.identity(), 2);
                StudioChordBoxPainter.paint(g2, boxX, boxTop, boxW, boxH, v, labelMode, dimmed, hints);

                // Bottom fret notation caption
                g2.setFont(FONT_MONO_10);
                g2.setColor(ThemeSupport.TEXT_MUTED);
                FontMetrics cfm = g2.getFontMetrics();
                String frets = v.fretSignature();
                g2.drawString(frets, r.x + (r.width - cfm.stringWidth(frets)) / 2, r.y + r.height - 6);
            }

            // Record targeted dirty rectangles for beat-tick animations
            if (isNow) {
                nowPulseDotRect = new Rectangle(r.x + r.width - 18, r.y + 4, 15, 15);
            }
            if (isNext) {
                nextUrgencyBarRect = new Rectangle(r.x + 4, r.y + r.height - 6, Math.max(12, r.width - 8), 6);
            }

            // Subtle countdown urgency pulse along bottom edge of NEXT card during final 2 beats
            if (isNext && playing && beatsUntilChange > 0.0 && beatsUntilChange <= 2.0) {
                double frac = 1.0 - Math.clamp(beatsUntilChange / 2.0, 0.0, 1.0);
                int barW = (int) Math.round((r.width - 12) * frac);
                g2.setColor(ThemeSupport.ACCENT_AMBER);
                g2.fillRoundRect(r.x + 6, r.y + r.height - 3, barW, 2, 2, 2);
            } else if (isNow && playing) {
                // Live beat pulse dot on top-right of NOW card
                int alpha = (int) Math.round(230 - 150 * Math.clamp(beatFraction, 0.0, 1.0));
                g2.setColor(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, alpha));
                g2.fillOval(r.x + r.width - 14, r.y + 8, 7, 7);
            }
        }
    }

    // --------------------------------------------------- Bottom Row: Current Chord Options Strip

    private final class OptionsStripCanvas extends JPanel {
        private static final int TILE_W = 104;
        private static final int TILE_H = 108;
        private static final int GAP = 7;
        private static final int PAD = 6;
        private static final Font FONT_MONO_9 = new Font(Font.MONOSPACED, Font.PLAIN, 9);

        private int hoveredIdx = -1;
        private Font cachedBaseFont;
        private Font fontBadge95;

        OptionsStripCanvas() {
            setOpaque(true);
            setBackground(ThemeSupport.BG_APP);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Left-click any voicing to ★ Pin it to the top conveyor · Right-click to open full per-chord popup");

            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    holdReleaseTimer.stop();
                    if (heldStrip == null && displayedStripIdentity != null && displayedStripChord != null) {
                        heldStrip = new HeldStrip(
                                displayedStripChord,
                                displayedStripIdentity,
                                List.copyOf(displayedStripOptions));
                        updateOptionsHeader();
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    int idx = indexAt(e.getX());
                    if (idx != hoveredIdx) {
                        hoveredIdx = idx;
                        updateOptionTooltip(idx);
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    if (hoveredIdx != -1) {
                        hoveredIdx = -1;
                        updateOptionTooltip(-1);
                        repaint();
                    }
                    if (heldStrip != null) {
                        holdReleaseTimer.restart();
                    }
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    HeldStrip target = activeStripTarget();
                    if (target == null) {
                        return;
                    }
                    if (SwingUtilities.isRightMouseButton(e)) {
                        openConfigPopupFor(target.chord(), OptionsStripCanvas.this);
                        return;
                    }
                    int idx = indexAt(e.getX());
                    if (idx >= 0 && idx < target.options().size()) {
                        ChordVoicingConfig prevCfg = service.configFor(target.identity());
                        service.pinOption(target.identity(), target.options().get(idx));
                        showUndoPinBanner(target.identity(), prevCfg);
                    }
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        private HeldStrip activeStripTarget() {
            if (heldStrip != null) {
                return heldStrip;
            }
            if (displayedStripIdentity == null || displayedStripChord == null) {
                return null;
            }
            return new HeldStrip(displayedStripChord, displayedStripIdentity, displayedStripOptions);
        }

        private void updateOptionTooltip(int idx) {
            HeldStrip target = activeStripTarget();
            if (target == null || idx < 0 || idx >= target.options().size()) {
                setToolTipText("Left-click any voicing to ★ Pin it to the top conveyor · Right-click to open full per-chord popup");
                return;
            }
            VoicingOption opt = target.options().get(idx);
            List<EmbellishmentHint> hints = service.embellishmentsFor(opt, target.identity(), 2);
            String hp = formatEmbellishmentCues(hints);
            setToolTipText(opt.badge() + " [" + opt.fretSignature() + "]"
                    + (hp.isEmpty() ? "" : "  |  H/P: " + hp)
                    + "  (click to ★ Pin · right-click popup)");
        }

        void syncPreferredSize() {
            int count = Math.max(1, displayedStripOptions.size());
            int prefW = PAD * 2 + count * TILE_W + Math.max(0, count - 1) * GAP;
            setPreferredSize(new Dimension(prefW, TILE_H + PAD * 2));
            revalidate();
        }

        private int indexAt(int px) {
            if (px < PAD) {
                return -1;
            }
            int cell = TILE_W + GAP;
            int idx = (px - PAD) / cell;
            int offset = (px - PAD) % cell;
            if (idx >= 0 && idx < displayedStripOptions.size() && offset <= TILE_W) {
                return idx;
            }
            return -1;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                g2.setColor(ThemeSupport.BG_APP);
                g2.fillRect(0, 0, getWidth(), getHeight());

                HeldStrip target = activeStripTarget();
                if (target == null || target.options().isEmpty()) {
                    return;
                }
                ChordIdentity stripId = target.identity();
                List<VoicingOption> opts = target.options();
                ChordVoicingConfig cfg = service.configFor(stripId);
                String labelMode = service.captureSnapshot().dotLabels();

                for (int i = 0; i < opts.size(); i++) {
                    VoicingOption opt = opts.get(i);
                    int x = PAD + i * (TILE_W + GAP);
                    int y = PAD;
                    boolean pinned = cfg.hasPin() && cfg.pinnedFrets().equals(opt.fretSignature());
                    boolean hovered = (i == hoveredIdx);

                    g2.setColor(pinned
                            ? ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 36)
                            : (hovered ? ThemeSupport.BG_ELEVATED : ThemeSupport.BG_CARD));
                    g2.fillRoundRect(x, y, TILE_W, TILE_H, 7, 7);
                    g2.setColor(pinned ? ThemeSupport.ACCENT_TEAL
                            : (hovered ? ThemeSupport.ACCENT_BLUE : ThemeSupport.BORDER_SUBTLE));
                    g2.setStroke(new BasicStroke(pinned ? 1.6f : 1.0f));
                    g2.drawRoundRect(x, y, TILE_W, TILE_H, 7, 7);

                    // Top badge
                    String badge = pinned ? "★ " + opt.badge() : opt.badge();
                    Font base = getFont();
                    if (base != null && !base.equals(cachedBaseFont)) {
                        cachedBaseFont = base;
                        fontBadge95 = base.deriveFont(Font.BOLD, 9.5f);
                    }
                    g2.setFont(fontBadge95 != null ? fontBadge95 : FONT_MONO_9);
                    g2.setColor(pinned ? ThemeSupport.ACCENT_TEAL
                            : ChordVoicingConfigPopup.badgeColor(opt.category()));
                    String fit = ChordVoicingConfigPopup.fitText(badge, g2.getFontMetrics(), TILE_W - 10);
                    g2.drawString(fit, x + 5, y + 13);

                    // Box
                    List<EmbellishmentHint> hints = service.embellishmentsFor(opt, stripId, 2);
                    StudioChordBoxPainter.paint(g2, x + 6, y + 16, TILE_W - 12, TILE_H - 31, opt, labelMode, false, hints);

                    // Caption
                    g2.setFont(FONT_MONO_9);
                    g2.setColor(ThemeSupport.TEXT_MUTED);
                    FontMetrics cfm = g2.getFontMetrics();
                    String frets = opt.fretSignature();
                    g2.drawString(frets, x + (TILE_W - cfm.stringWidth(frets)) / 2, y + TILE_H - 4);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    static String formatEmbellishmentCues(List<EmbellishmentHint> hints) {
        if (hints == null || hints.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hints.size(); i++) {
            if (i > 0) {
                sb.append(" · ");
            }
            sb.append(hints.get(i).compactCue());
        }
        return sb.toString();
    }
}
