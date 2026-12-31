package com.studio.app.fretboard;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.ChordVoicingService;
import com.studio.app.chords.ChordVoicingService.ActiveVoicingState;
import com.studio.app.chords.StudioChordBoxPainter;
import com.studio.events.ActiveChord;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.fretboard.FretboardOverlayModel;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretboardPaintKey;
import com.studio.harmonic.fretboard.FretboardOverlaySolver;
import com.studio.harmonic.fretboard.FretboardVoicingShape;

/**
 * Tab B ({@code Fretboard}) inside {@link com.studio.app.LowerStageDeckPanel}:
 * compact single-row control bar + {@code View ▾} non-modal popover + decoupled
 * {@link DynamicFretboardCanvas}.
 */
public final class FretboardScaleTabPanel extends JPanel implements AutoCloseable {

    private record ChoiceOption(String key, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private static final ChoiceOption[] FLOOR_OPTIONS = {
            new ChoiceOption(FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC, "Key Pent"),
            new ChoiceOption(FretboardViewProfileSnapshot.FLOOR_KEY_MODE, "Key Mode"),
            new ChoiceOption(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES, "Hybrid"),
            new ChoiceOption(FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC, "Chord Pent"),
            new ChoiceOption(FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY, "Chord Tones")
    };

    private static final ChoiceOption[] BASE_FOCUS_OPTIONS = {
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_FULL, "Full"),
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_FOLLOW_VOICING, "Follow Voicing"),
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_BOX_1, "Box 1"),
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_BOX_2, "Box 2"),
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_BOX_3, "Box 3"),
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_BOX_4, "Box 4"),
            new ChoiceOption(FretboardViewProfileSnapshot.FOCUS_BOX_5, "Box 5")
    };

    private static final String[] OVERRIDE_TONICS = {
            "C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"
    };

    private final FretboardViewService viewService;
    private final ChordVoicingService voicingService;
    private final Runnable viewServiceListener;
    private final Runnable activeVoicingListener;

    private final JComboBox<ChoiceOption> floorCombo = new JComboBox<>(FLOOR_OPTIONS);
    private final JComboBox<ChoiceOption> focusCombo = new JComboBox<>(BASE_FOCUS_OPTIONS);
    private final JButton nextModeBtn = new JButton("Next: 3/7");
    private final JToggleButton voicingToggle = new JToggleButton("Voicing", true);
    private final JToggleButton moneyToggle = new JToggleButton("★", true);
    private final JLabel keyContextPill = new JLabel("Auto");
    private final JLabel borrowedBadge = new JLabel("Borrowed");
    private final JButton viewPopoverBtn = new JButton("View ▾");
    private final DynamicFretboardCanvas canvas = new DynamicFretboardCanvas();

    // Live harmonic & transport state (EDT-confined)
    private HarmonicKeyContext sectionKeyContext;
    private ActiveChord activeChord;
    private ActiveChord nextChord;
    private boolean playing;
    private double beatsUntilChange = -1.0;
    private int activeBpm = 120;
    private boolean audiationBlanked;
    private boolean lastLookaheadActive;
    private boolean borrowedActive;
    private boolean hasSolvedOnce;
    private boolean syncingUi;

    public FretboardScaleTabPanel(FretboardViewService viewService, ChordVoicingService voicingService) {
        super(new BorderLayout(0, 4));
        this.viewService = Objects.requireNonNull(viewService, "viewService");
        this.voicingService = Objects.requireNonNull(voicingService, "voicingService");
        this.sectionKeyContext = voicingService.activeKeyContext();

        setBackground(ThemeSupport.BG_CARD);
        setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

        add(buildToolbar(), BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);

        canvas.setOnFretHeaderClicked(this.viewService::toggleCustomZoneCenteredAt);

        syncToolbarFromSnapshot();
        wireControls();
        recomputeOverlay();

        this.viewServiceListener = () -> runOnEdt(() -> {
            syncToolbarFromSnapshot();
            recomputeOverlay();
        });
        this.viewService.addChangeListener(viewServiceListener);

        this.activeVoicingListener = () -> runOnEdt(this::onActiveVoicingChanged);
        this.voicingService.addActiveVoicingListener(activeVoicingListener);
    }

    public DynamicFretboardCanvas canvas() {
        return canvas;
    }

    public FretboardViewService viewService() {
        return viewService;
    }

    public FretboardOverlayModel currentModel() {
        return canvas.currentModel();
    }

    public String keyContextPillText() {
        return keyContextPill.getText();
    }

    public boolean isBorrowedBadgeVisible() {
        return borrowedActive;
    }

    // --------------------------------------------------- Live EDT Event Handlers

    public void onSectionContextChanged(String keyLabel, String modeLabel, Integer moneyNoteSemitone) {
        HarmonicKeyContext next = HarmonicKeyContext.parse(keyLabel, modeLabel, moneyNoteSemitone);
        if (!Objects.equals(this.sectionKeyContext, next)) {
            this.sectionKeyContext = next;
            recomputeOverlay();
        }
    }

    public void onChordChanged(StudioEvent.ChordChangedEvent ev, List<ActiveChord> allFormChords) {
        if (ev == null) {
            return;
        }
        ActiveChord curr = ev.current();
        ActiveChord next = ev.next();
        if (next == null && allFormChords != null && allFormChords.size() > 1 && ev.chordIndex() >= 0) {
            next = allFormChords.get((ev.chordIndex() + 1) % allFormChords.size());
        }
        this.activeChord = curr;
        this.nextChord = next;
        // Reset lookahead countdown immediately so chord transitions never inherit the prior chord's ~0 beatsUntilChange
        this.beatsUntilChange = Double.NaN;
        if (ev.bpm() > 0) {
            this.activeBpm = ev.bpm();
        }
        this.audiationBlanked = ev.audiationBlanked();
        recomputeOverlay();
    }

    /** Clears stale chord/key state when switching harmonic engines (e.g. to an empty engine). */
    public void onHarmonicEngineChanged(List<ActiveChord> activeChords, JamSectionSummary activeSection) {
        HarmonicKeyContext nextCtx = activeSection != null
                ? HarmonicKeyContext.parse(activeSection.keyLabel(), activeSection.modeLabel(), null)
                : HarmonicKeyContext.NONE;
        this.sectionKeyContext = nextCtx;
        if (activeChords == null || activeChords.isEmpty()) {
            this.activeChord = null;
            this.nextChord = null;
            this.beatsUntilChange = Double.NaN;
        } else {
            this.activeChord = activeChords.get(0);
            this.nextChord = activeChords.size() > 1 ? activeChords.get(1) : null;
            this.beatsUntilChange = Double.NaN;
        }
        recomputeOverlay();
    }

    /**
     * Fast-path 60 Hz beat tick handler: checks the O(1) lookahead boolean edge BEFORE
     * allocating or re-solving an overlay model, guaranteeing 0 repaints while stopped
     * and 0 repaints on steady beats outside lookahead transitions.
     */
    public void onBeatTick(StudioEvent.BeatTickEvent tick) {
        if (tick == null) {
            return;
        }
        this.playing = tick.playing();
        this.beatsUntilChange = tick.beatsUntilChordChange();
        if (tick.bpm() > 0) {
            this.activeBpm = tick.bpm();
        }
        FretboardViewProfileSnapshot prefs = viewService.captureSnapshot();
        boolean nextLookahead = FretboardOverlaySolver.isLookaheadActive(
                activeChord, nextChord, playing, beatsUntilChange, activeBpm, prefs);
        if (hasSolvedOnce && nextLookahead == lastLookaheadActive) {
            return;
        }
        recomputeOverlay();
    }

    public void onTransportPlayingChanged(boolean isPlaying) {
        if (this.playing == isPlaying) {
            return;
        }
        this.playing = isPlaying;
        if (!isPlaying && lastLookaheadActive) {
            recomputeOverlay();
        }
    }

    public void onAudiationChanged(StudioEvent.AudiationVisibilityEvent ev) {
        if (ev == null) {
            return;
        }
        if (this.audiationBlanked != ev.blanked()) {
            this.audiationBlanked = ev.blanked();
            recomputeOverlay();
        }
    }

    /** Syncs paused chord-pill inspection from {@code HarmonicHeroPanel} alongside Tab A. */
    public void inspectChordAt(int chordIndex, List<ActiveChord> allFormChords) {
        if (allFormChords == null || allFormChords.isEmpty()) {
            return;
        }
        int idx = Math.floorMod(chordIndex, allFormChords.size());
        this.activeChord = allFormChords.get(idx);
        this.nextChord = allFormChords.size() > 1 ? allFormChords.get((idx + 1) % allFormChords.size()) : null;
        recomputeOverlay();
    }

    private void onActiveVoicingChanged() {
        ActiveVoicingState state = voicingService.activeVoicingState();
        if (activeChord == null || state.activeIdentity() == null) {
            recomputeOverlay();
            return;
        }
        // Refresh when the authoritative voicing updated for our exact canonical chord identity
        // (including slash bass, so D -> D/F# never triggers a wasted mid-transition solve).
        String currentCanonical = ChordVoicingService.resolveIdentity(activeChord).canonicalKey();
        if (state.activeIdentity().canonicalKey().equals(currentCanonical)) {
            recomputeOverlay();
        }
    }

    private void recomputeOverlay() {
        FretboardViewProfileSnapshot prefs = viewService.captureSnapshot();
        FretboardVoicingShape voicingShape = ChordVoicingService.toFretboardShape(voicingService.activeVoicing());

        FretboardOverlayModel model = FretboardOverlaySolver.solve(
                activeChord,
                nextChord,
                sectionKeyContext,
                voicingShape,
                playing,
                beatsUntilChange,
                activeBpm,
                audiationBlanked,
                prefs,
                List.of()
        );
        FretboardPaintKey paintKey = FretboardOverlaySolver.buildPaintKey(
                activeChord,
                nextChord,
                model.lookaheadActive(),
                voicingShape,
                model.focusWindow(),
                model.effectiveKeyContext(),
                model.borrowedChord(),
                prefs,
                audiationBlanked,
                0L
        );
        this.lastLookaheadActive = model.lookaheadActive();
        this.hasSolvedOnce = true;

        updateStatusPills(model);
        canvas.setOverlay(model, paintKey);
    }

    // --------------------------------------------------- Compact Control Bar & View Popover

    private JPanel buildToolbar() {
        floorCombo.setPreferredSize(new Dimension(92, 24));
        floorCombo.setFocusable(false);
        floorCombo.setToolTipText("Scale floor anchor: steady key pentatonic/mode/hybrid, follow-chord pentatonic, or chord tones only");

        focusCombo.setPreferredSize(new Dimension(102, 24));
        focusCombo.setFocusable(false);
        focusCombo.setToolTipText("Position spotlight: Full neck, Follow active Chords voicing, Box 1–5, or click any fret number");

        nextModeBtn.setFocusable(false);
        nextModeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        nextModeBtn.setFont(nextModeBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        nextModeBtn.setToolTipText("Next-chord lookahead ghosts (click to cycle Off → 3/7 Guides → All)");

        voicingToggle.setFocusable(false);
        voicingToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        voicingToggle.setFont(voicingToggle.getFont().deriveFont(Font.BOLD, 10.5f));
        voicingToggle.setToolTipText("Outline the active Chords-tab voicing dots on the fretboard");

        moneyToggle.setFocusable(false);
        moneyToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        moneyToggle.setFont(moneyToggle.getFont().deriveFont(Font.BOLD, 11f));
        moneyToggle.setToolTipText("Highlight the modal ★ Money Note (suppressed automatically on avoid notes)");

        keyContextPill.setOpaque(true);
        keyContextPill.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        keyContextPill.setBackground(ThemeSupport.BG_ELEVATED);
        keyContextPill.setForeground(ThemeSupport.TEXT_PRIMARY);
        keyContextPill.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(2, 6, 2, 6)));

        // Reserve a permanent fixed slot for the Borrowed badge so chord changes never reflow or jump the canvas
        borrowedBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
        borrowedBadge.setHorizontalAlignment(JLabel.CENTER);
        borrowedBadge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 165), 1, true),
                BorderFactory.createEmptyBorder(2, 5, 2, 5)));
        Dimension fixedBorrowedSize = borrowedBadge.getPreferredSize();
        borrowedBadge.setPreferredSize(fixedBorrowedSize);
        borrowedBadge.setMinimumSize(fixedBorrowedSize);
        borrowedBadge.setMaximumSize(fixedBorrowedSize);
        applyBorrowedBadgeVisual(false);

        viewPopoverBtn.setFocusable(false);
        viewPopoverBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        viewPopoverBtn.setFont(viewPopoverBtn.getFont().deriveFont(Font.BOLD, 10.5f));
        viewPopoverBtn.setToolTipText("Configure fret range, dot labels, lookahead lead beats, arrows, and manual key override");

        List<Component> leftItems = List.of(
                mutedLabel("Floor:"),
                floorCombo,
                mutedLabel("Focus:"),
                focusCombo,
                nextModeBtn,
                voicingToggle,
                moneyToggle
        );
        List<Component> rightItems = List.of(
                borrowedBadge,
                keyContextPill,
                viewPopoverBtn
        );
        return new ResponsiveToolbarPanel(leftItems, rightItems, 3, 3);
    }

    private void applyBorrowedBadgeVisual(boolean active) {
        this.borrowedActive = active;
        if (active) {
            borrowedBadge.setText("Borrowed");
            borrowedBadge.setOpaque(true);
            borrowedBadge.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 44));
            borrowedBadge.setForeground(ThemeSupport.ACCENT_AMBER);
            borrowedBadge.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 165), 1, true),
                    BorderFactory.createEmptyBorder(2, 5, 2, 5)));
            borrowedBadge.setToolTipText("Current chord contains tone(s) borrowed outside the section's key mode");
        } else {
            borrowedBadge.setText("");
            borrowedBadge.setOpaque(false);
            borrowedBadge.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
            borrowedBadge.setToolTipText(null);
        }
        borrowedBadge.repaint();
    }

    private void wireControls() {
        floorCombo.addActionListener(e -> {
            if (syncingUi) {
                return;
            }
            ChoiceOption opt = (ChoiceOption) floorCombo.getSelectedItem();
            if (opt != null) {
                viewService.setFloorMode(opt.key());
            }
        });
        focusCombo.addActionListener(e -> {
            if (syncingUi) {
                return;
            }
            ChoiceOption opt = (ChoiceOption) focusCombo.getSelectedItem();
            if (opt != null && !FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE.equals(opt.key())) {
                viewService.setFocusMode(opt.key());
            }
        });
        nextModeBtn.addActionListener(e -> {
            if (!syncingUi) {
                viewService.cycleNextChordMode();
            }
        });
        voicingToggle.addActionListener(e -> {
            if (!syncingUi) {
                viewService.setShowActiveVoicing(voicingToggle.isSelected());
            }
        });
        moneyToggle.addActionListener(e -> {
            if (!syncingUi) {
                viewService.setShowMoneyNote(moneyToggle.isSelected());
            }
        });
        viewPopoverBtn.addActionListener(e -> showViewPopover());
    }

    private void syncToolbarFromSnapshot() {
        syncingUi = true;
        try {
            FretboardViewProfileSnapshot snap = viewService.captureSnapshot();
            selectOption(floorCombo, snap.floorMode());

            // Rebuild transient Custom Zone entry only when custom_zone is active
            while (focusCombo.getItemCount() > BASE_FOCUS_OPTIONS.length) {
                focusCombo.removeItemAt(focusCombo.getItemCount() - 1);
            }
            if (FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE.equals(snap.focusMode())) {
                int lo = Math.clamp(snap.customZoneStartFret(), snap.startFret(), Math.max(snap.startFret(), snap.endFret() - 4));
                int hi = Math.min(snap.endFret(), lo + 4);
                ChoiceOption customOpt = new ChoiceOption(
                        FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE, "Zone " + lo + "–" + hi);
                focusCombo.addItem(customOpt);
                focusCombo.setSelectedItem(customOpt);
            } else {
                selectOption(focusCombo, snap.focusMode());
            }

            switch (snap.nextChordMode()) {
                case FretboardViewProfileSnapshot.NEXT_OFF -> {
                    nextModeBtn.setText("Next: Off");
                    stylePillButton(nextModeBtn, false, ThemeSupport.ACCENT_AMBER);
                }
                case FretboardViewProfileSnapshot.NEXT_ALL -> {
                    nextModeBtn.setText("Next: All");
                    stylePillButton(nextModeBtn, true, ThemeSupport.ACCENT_AMBER);
                }
                default -> {
                    nextModeBtn.setText("Next: 3/7");
                    stylePillButton(nextModeBtn, true, ThemeSupport.ACCENT_AMBER);
                }
            }

            voicingToggle.setSelected(snap.showActiveVoicing());
            stylePillButton(voicingToggle, snap.showActiveVoicing(), ThemeSupport.ACCENT_TEAL);

            moneyToggle.setSelected(snap.showMoneyNote());
            stylePillButton(moneyToggle, snap.showMoneyNote(), StudioChordBoxPainter.EMBELLISH_MONEY);
        } finally {
            syncingUi = false;
        }
    }

    private void updateStatusPills(FretboardOverlayModel model) {
        HarmonicKeyContext ctx = model.effectiveKeyContext();
        String text;
        if (ctx != null && ctx.hasKeyAndMode()) {
            String base = ctx.displayLabel() + (model.keyOverridden() ? "*" : "");
            if (ctx.moneyNoteSemitone() != null) {
                boolean flats = FretboardOverlaySolver.useFlatsFor(ctx, model.activeChord());
                String mn = FretboardOverlaySolver.pitchName(ctx.moneyNoteSemitone(), flats);
                text = base + " · ★ " + mn;
            } else {
                text = base;
            }
            keyContextPill.setForeground(model.keyOverridden() ? ThemeSupport.ACCENT_TEAL : ThemeSupport.TEXT_PRIMARY);
            keyContextPill.setToolTipText(model.keyOverridden()
                    ? "Manual key/mode override active (change or reset to Auto in View ▾)"
                    : "Active section key & mode (Auto from track/section)");
        } else {
            text = "Key: Auto";
            keyContextPill.setForeground(ThemeSupport.TEXT_MUTED);
            keyContextPill.setToolTipText("No section key detected — falling back to Chord Pentatonic (override in View ▾)");
        }
        keyContextPill.setText(text);

        boolean showBorrowed = model.borrowedChord();
        if (this.borrowedActive != showBorrowed) {
            applyBorrowedBadgeVisual(showBorrowed);
        }
    }

    /** Builds and opens the non-modal {@code View ▾} popover for secondary fretboard settings. */
    JPopupMenu buildViewPopoverMenu() {
        FretboardViewProfileSnapshot snap = viewService.captureSnapshot();
        JPopupMenu menu = new JPopupMenu();

        // 1. Fret range presets
        menu.add(sectionHeader("FRET RANGE"));
        ButtonGroup rangeGroup = new ButtonGroup();
        int[][] presets = { { 0, 12 }, { 0, 15 }, { 0, 17 }, { 0, 22 } };
        for (int[] r : presets) {
            boolean selected = snap.startFret() == r[0] && snap.endFret() == r[1];
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(r[0] + "–" + r[1] + " frets", selected);
            item.addActionListener(e -> viewService.setFretRange(r[0], r[1]));
            rangeGroup.add(item);
            menu.add(item);
        }

        menu.addSeparator();

        // 2. Dot labels
        menu.add(sectionHeader("DOT LABELS"));
        ButtonGroup labelGroup = new ButtonGroup();
        ChoiceOption[] labelOpts = {
                new ChoiceOption(FretboardViewProfileSnapshot.LABELS_CHORD_DEGREES, "Chord Degrees (R, 3, 5, 7)"),
                new ChoiceOption(FretboardViewProfileSnapshot.LABELS_NOTES, "Note Names (E, G#, B)"),
                new ChoiceOption(FretboardViewProfileSnapshot.LABELS_KEY_DEGREES, "Key Degrees (1, 2, b3, 4)"),
                new ChoiceOption(FretboardViewProfileSnapshot.LABELS_OFF, "Off (Pure Dots)")
        };
        for (ChoiceOption opt : labelOpts) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(opt.label(), opt.key().equals(snap.labelMode()));
            item.addActionListener(e -> viewService.setLabelMode(opt.key()));
            labelGroup.add(item);
            menu.add(item);
        }

        menu.addSeparator();

        // 3. Lookahead timing & voice-leading arrows
        menu.add(sectionHeader("LOOKAHEAD LEAD"));
        ButtonGroup leadGroup = new ButtonGroup();
        for (int beats : new int[] { 1, 2, 4 }) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(
                    beats == 1 ? "1 beat before change" : beats + " beats before change",
                    snap.nextChordLeadBeats() == beats);
            item.addActionListener(e -> viewService.setNextChordLeadBeats(beats));
            leadGroup.add(item);
            menu.add(item);
        }
        JCheckBoxMenuItem arrowsItem = new JCheckBoxMenuItem(
                "Voice-Leading Arrows (1–2 frets)", snap.showVoiceLeadArrows());
        arrowsItem.addActionListener(e -> viewService.setShowVoiceLeadArrows(arrowsItem.isSelected()));
        menu.add(arrowsItem);

        menu.addSeparator();

        // 4. Manual Key / Mode Override (native radio submenus avoid JComboBox popup dismissal)
        menu.add(sectionHeader("KEY / MODE OVERRIDE"));
        PitchClass overrideTonic = snap.hasKeyOverride()
                ? HarmonicKeyContext.parsePitchClass(snap.keyOverrideTonic())
                : null;
        MusicalMode overrideMode = snap.hasKeyOverride()
                ? HarmonicKeyContext.parseModeAlias(snap.keyOverrideMode())
                : null;
        MusicalMode preselectedMode = overrideMode != null
                ? overrideMode
                : (sectionKeyContext != null && sectionKeyContext.hasKeyAndMode()
                        ? sectionKeyContext.mode()
                        : MusicalMode.MAJOR);
        String fallbackTonicForModePick = overrideTonic != null
                ? overrideTonic.keyDisplayName()
                : (sectionKeyContext != null && sectionKeyContext.hasKeyAndMode()
                        ? sectionKeyContext.tonic().keyDisplayName()
                        : (activeChord != null
                                ? FretboardOverlaySolver.pitchName(activeChord.rootSemitone(), false)
                                : "C"));

        JRadioButtonMenuItem autoItem = new JRadioButtonMenuItem(
                "Auto (Track / Section)", !snap.hasKeyOverride());
        autoItem.addActionListener(e -> viewService.clearKeyOverride());
        menu.add(autoItem);

        JMenu tonicMenu = new JMenu("Tonic");
        ButtonGroup tonicGroup = new ButtonGroup();
        JRadioButtonMenuItem tonicAuto = new JRadioButtonMenuItem("Auto", !snap.hasKeyOverride());
        tonicAuto.addActionListener(e -> viewService.clearKeyOverride());
        tonicGroup.add(tonicAuto);
        tonicMenu.add(tonicAuto);
        tonicMenu.addSeparator();
        for (String tonicName : OVERRIDE_TONICS) {
            PitchClass itemPc = HarmonicKeyContext.parsePitchClass(tonicName);
            boolean selected = overrideTonic != null && overrideTonic == itemPc;
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(tonicName, selected);
            item.addActionListener(e -> viewService.setKeyOverride(tonicName, preselectedMode.displayName()));
            tonicGroup.add(item);
            tonicMenu.add(item);
        }
        menu.add(tonicMenu);

        JMenu modeMenu = new JMenu("Mode");
        ButtonGroup modeGroup = new ButtonGroup();
        for (MusicalMode mode : MusicalMode.values()) {
            boolean selected = mode == preselectedMode;
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(mode.displayName(), selected);
            item.addActionListener(e -> viewService.setKeyOverride(fallbackTonicForModePick, mode.displayName()));
            modeGroup.add(item);
            modeMenu.add(item);
        }
        menu.add(modeMenu);

        return menu;
    }

    private void showViewPopover() {
        JPopupMenu menu = buildViewPopoverMenu();
        menu.show(viewPopoverBtn, viewPopoverBtn.getWidth() - menu.getPreferredSize().width,
                viewPopoverBtn.getHeight() + 2);
    }

    private static JLabel sectionHeader(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(ThemeSupport.TEXT_MUTED);
        l.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
        l.setBorder(BorderFactory.createEmptyBorder(4, 10, 2, 10));
        return l;
    }

    private static void stylePillButton(javax.swing.AbstractButton btn, boolean active, Color accent) {
        if (active) {
            btn.setBackground(ThemeSupport.withAlpha(accent, 46));
            btn.setForeground(accent);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(accent, 175), 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        } else {
            btn.setBackground(ThemeSupport.BG_ELEVATED);
            btn.setForeground(ThemeSupport.TEXT_MUTED);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        }
    }

    private static void selectOption(JComboBox<ChoiceOption> box, String key) {
        if (key == null) {
            return;
        }
        for (int i = 0; i < box.getItemCount(); i++) {
            ChoiceOption opt = box.getItemAt(i);
            if (opt != null && opt.key().equalsIgnoreCase(key)) {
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

    private static void runOnEdt(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    @Override
    public void close() {
        viewService.removeChangeListener(viewServiceListener);
        voicingService.removeActiveVoicingListener(activeVoicingListener);
    }

    /**
     * Single-row left/right control bar at full cockpit width that wraps cleanly without
     * overlapping controls whenever the host panel narrows (e.g. AI Architect drawer open).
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
}
