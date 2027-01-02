package com.studio.app;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

import com.javabot.ai.LlmClientHandle;
import com.javabot.cp.style.CpStyle;
import com.javabot.eventlog.EventStore;
import com.javabot.workbench.settings.AppSettingsStore;
import com.mrt3.control.ui.MrtConsolePanel;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.ChordVoicingService;
import com.studio.app.chords.ChordVoicingsTabPanel;
import com.studio.app.fretboard.FretboardScaleTabPanel;
import com.studio.app.fretboard.FretboardViewService;
import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.MonitorBusPumper;
import com.studio.harmonic.realloops.PaddedWrapStretcher;
import com.studio.harmonic.realloops.RealLoopsBpmMode;
import com.studio.harmonic.realloops.StemMixMode;

/**
 * Tab 1 — Main Performance View: distraction-free live playing cockpit shared seamlessly
 * across both <b>ChordPulse Ghost Anchor</b> and <b>Real Loops 48 kHz WAV/FLAC (Phase 2)</b> engines.
 */
public final class PerformanceCockpitPanel extends JPanel implements AutoCloseable {

    private static final String CARD_CHORDPULSE = "CP";
    private static final String CARD_REAL_LOOPER = "REAL";
    private static final String EAST_CARD_AI = "AI";
    private static final String EAST_CARD_FM9 = "FM9";

    private final StudioHarmonicCoordinator coordinator;
    private final RealLoopsTempoConductor tempoConductor;
    private final Runnable onPersistAudioSettings;
    private final StudioEventBus bus;
    private final MrtConsolePanel mrtConsole;
    private final SectionStripPanel sectionStrip;
    private final HarmonicHeroPanel heroPanel = new HarmonicHeroPanel();
    private final AiProgressionDrawer aiDrawer;
    private final Fm9ToneDrawer fm9Drawer;
    private final CardLayout eastDrawerCards = new CardLayout();
    private final JPanel eastDrawerHost = new JPanel(eastDrawerCards);
    private final LowerStageDeckPanel lowerStageDeck;
    private final ChordVoicingService voicingService;
    private final FretboardViewService fretboardViewService;
    private final Runnable fretboardKeyListener;
    private final FretboardScaleTabPanel fretboardTab;
    private final JSplitPane stageSplit;
    private volatile boolean syncingKeyContextFromBus;
    private volatile String lastKeyOverridePair = "|";

    // Unified transport controls (Row 1)
    private final JLabel statusLamp = new JLabel("●");
    private final JLabel statusLabel = new JLabel("ChordPulse: checking...");
    private final JButton playBtn = new JButton("Play");
    private final JButton fromStartBtn = new JButton("From Start");
    private final JButton stopBtn = new JButton("Stop");
    private final JButton syncBtn = new JButton("Sync");
    private final JButton nudgeBackBtn = new JButton("-1b");
    private final JButton nudgeFwdBtn = new JButton("+1b");

    // Engine-specific center strip (CardLayout: ChordPulse vs Real Loops Row 1)
    private final CardLayout engineCards = new CardLayout();
    private final JPanel engineStrip = new JPanel(engineCards);

    // ChordPulse card controls
    private final JComboBox<CpStyle> styleCombo = new JComboBox<>();
    private final JCheckBox keepTempoCheck = new JCheckBox("Keep BPM", true);
    private final JSpinner tempoSpinner = new JSpinner(new SpinnerNumberModel(108, 20, 220, 1));
    private final JToggleButton ghostAnchorToggle = new JToggleButton("Ghost Anchor");

    // Real Loops Row 1 controls (BPM + Native Reset + BPM Mode + Stem Mix + CP return)
    private final SpinnerNumberModel realBpmModel = new SpinnerNumberModel(115.0, 20.0, 240.0, 0.5);
    private final JSpinner realBpmSpinner = new JSpinner(realBpmModel);
    private final JButton resetBpmBtn = new JButton("↺");
    private final JComboBox<RealLoopsBpmMode> bpmModeCombo = new JComboBox<>(RealLoopsBpmMode.values());
    private final JToggleButton mixBothBtn = new JToggleButton("Gtr+Keys");
    private final JToggleButton mixGuitarBtn = new JToggleButton("Guitar");
    private final JToggleButton mixKeysBtn = new JToggleButton("Keys");
    private final JButton switchToCpBtn = new JButton("CP");

    // Real Loops Row 2 sub-strip (34 px Dual-Bus A2A Send + Room Monitor + Stretcher Pill; hidden in CP mode)
    private final JPanel realLoopsAudioSubStrip = new JPanel(new BorderLayout(8, 0));
    private final JComboBox<String> audioOutCombo = new JComboBox<>();
    private final JSpinner realGainSpinner = new JSpinner(new SpinnerNumberModel(0.0, -18.0, 6.0, 1.0));
    private final JComboBox<String> monitorOutCombo = new JComboBox<>();
    private final JSlider monitorGainSlider = new JSlider(-48, 0, -12);
    private final JLabel monitorGainLabel = new JLabel("-12 dB");
    private final JToggleButton ghostMuteBtn = new JToggleButton("Ghost Mute");
    private final JLabel tempoStatusPill = new JLabel("R3 · Native");

    // Right global toggles
    private final JToggleButton audiationToggle = new JToggleButton("Audiation");
    private final JToggleButton fm9DrawerToggle = new JToggleButton("FM9 Tone");
    private final JToggleButton aiDrawerToggle = new JToggleButton("AI Architect");

    private final List<AutoCloseable> subscriptions;
    private final KeyEventDispatcher hotkeyDispatcher;
    private boolean syncingControls;

    public PerformanceCockpitPanel(
            StudioHarmonicCoordinator coordinator,
            MrtConsolePanel mrtConsole,
            MrtLadderConductor ladderConductor,
            RealLoopsTempoConductor tempoConductor,
            ChordVoicingService voicingService,
            Runnable onPersistAudioSettings,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            StudioEventBus bus
    ) {
        this(coordinator, mrtConsole, ladderConductor, tempoConductor, voicingService,
                new FretboardViewService(), onPersistAudioSettings, llmHandle, settingsStore, jamEventStore, bus);
    }

    public PerformanceCockpitPanel(
            StudioHarmonicCoordinator coordinator,
            MrtConsolePanel mrtConsole,
            MrtLadderConductor ladderConductor,
            RealLoopsTempoConductor tempoConductor,
            ChordVoicingService voicingService,
            FretboardViewService fretboardViewService,
            Runnable onPersistAudioSettings,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            StudioEventBus bus
    ) {
        this(coordinator, mrtConsole, ladderConductor, tempoConductor, voicingService, fretboardViewService,
                onPersistAudioSettings, llmHandle, settingsStore, jamEventStore, null, bus);
    }

    public PerformanceCockpitPanel(
            StudioHarmonicCoordinator coordinator,
            MrtConsolePanel mrtConsole,
            MrtLadderConductor ladderConductor,
            RealLoopsTempoConductor tempoConductor,
            ChordVoicingService voicingService,
            FretboardViewService fretboardViewService,
            Runnable onPersistAudioSettings,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            Fm9ToneDrawer fm9Drawer,
            StudioEventBus bus
    ) {
        super(new BorderLayout(8, 8));
        this.coordinator = coordinator;
        this.tempoConductor = tempoConductor;
        this.onPersistAudioSettings = onPersistAudioSettings;
        this.mrtConsole = mrtConsole;
        this.bus = bus;
        this.sectionStrip = new SectionStripPanel(
                coordinator, ladderConductor, coordinator.isPreSwellOnQueue());
        ChordVoicingService effectiveVoicings = voicingService != null ? voicingService : new ChordVoicingService();
        this.voicingService = effectiveVoicings;
        FretboardViewService effectiveFretboardView = fretboardViewService != null
                ? fretboardViewService : new FretboardViewService();
        this.fretboardViewService = effectiveFretboardView;
        FretboardViewProfileSnapshot initFret = effectiveFretboardView.captureSnapshot();
        this.lastKeyOverridePair = safeTrim(initFret.keyOverrideTonic()) + "|" + safeTrim(initFret.keyOverrideMode());
        this.fretboardKeyListener = this::onFretboardViewChanged;
        this.fretboardViewService.addChangeListener(this.fretboardKeyListener);
        this.lowerStageDeck = new LowerStageDeckPanel(new ChordVoicingsTabPanel(effectiveVoicings));
        this.fretboardTab = new FretboardScaleTabPanel(effectiveFretboardView, effectiveVoicings);
        this.lowerStageDeck.mountFretboardComponent(this.fretboardTab);
        this.aiDrawer = new AiProgressionDrawer(
                llmHandle,
                settingsStore,
                jamEventStore,
                coordinator,
                () -> ladderConductor != null ? ladderConductor.buildStudioContext(coordinator, tempoConductor) : ""
        );
        this.aiDrawer.setVisible(false);
        this.fm9Drawer = fm9Drawer;
        this.eastDrawerHost.setOpaque(false);
        this.eastDrawerHost.add(this.aiDrawer, EAST_CARD_AI);
        if (this.fm9Drawer != null) {
            this.fm9Drawer.setVisible(false);
            this.eastDrawerHost.add(this.fm9Drawer, EAST_CARD_FM9);
        }
        this.eastDrawerHost.setVisible(false);

        setBackground(ThemeSupport.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        populateStyles();
        populateAudioDevices();

        heroPanel.setOnChordPillClicked((idx, rightClick) -> {
            List<ActiveChord> form = coordinator.activeChords();
            if (idx < 0 || idx >= form.size()) {
                return;
            }
            if (rightClick) {
                lowerStageDeck.chordsTab().openConfigPopupFor(form.get(idx), heroPanel);
            } else {
                this.voicingService.updateActiveConveyor(form, idx);
                lowerStageDeck.chordsTab().inspectChordAt(idx, form);
                fretboardTab.inspectChordAt(idx, form);
            }
        });

        // Left performance column: Section Strip -> Harmonic Hero -> Lower Tabbed Practice Deck (Chords / Fretboard)
        JPanel heroAndDeck = new JPanel(new BorderLayout(0, 8));
        heroAndDeck.setOpaque(false);
        heroAndDeck.add(heroPanel, BorderLayout.NORTH);
        heroAndDeck.add(lowerStageDeck, BorderLayout.CENTER);

        JPanel leftColumn = new JPanel(new BorderLayout(0, 8));
        leftColumn.setOpaque(false);
        leftColumn.add(sectionStrip, BorderLayout.NORTH);
        leftColumn.add(heroAndDeck, BorderLayout.CENTER);

        // Main center split: Performance Stage (left) | Compact MRT3 Live Console (right)
        mrtConsole.setPreferredSize(new Dimension(485, 620));
        mrtConsole.setMinimumSize(new Dimension(470, 420));
        this.stageSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftColumn, mrtConsole);
        stageSplit.setResizeWeight(0.55);
        stageSplit.setContinuousLayout(true);
        stageSplit.setBorder(BorderFactory.createEmptyBorder());
        stageSplit.setDividerSize(6);
        stageSplit.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                rebalanceStageSplit();
            }
        });

        add(buildTransportBar(), BorderLayout.NORTH);
        add(stageSplit, BorderLayout.CENTER);
        add(eastDrawerHost, BorderLayout.EAST);

        wireControls();
        syncGhostAnchorUi(coordinator.isGhostAnchorEnabled());
        syncRealMixButtons(coordinator.realLooper().stemMixMode(), true, true, false);
        syncMonitorBusUi(
                coordinator.realLooper().monitorDevice(),
                coordinator.realLooper().monitorGainDb(),
                coordinator.realLooper().isMonitorMuted(),
                coordinator.realLooper().monitorStatusNote());
        boolean realActive = coordinator.isRealLoopsActive();
        engineCards.show(engineStrip, realActive ? CARD_REAL_LOOPER : CARD_CHORDPULSE);
        realLoopsAudioSubStrip.setVisible(realActive);

        this.hotkeyDispatcher = this::dispatchConductorHotkey;

        this.subscriptions = List.of(
                bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            List<ActiveChord> form = coordinator.activeChords();
                            if (form != null && !form.isEmpty() && ev.chordIndex() >= 0) {
                                this.voicingService.updateActiveConveyor(form, ev.chordIndex());
                            } else if (ev.current() != null) {
                                this.voicingService.updateActiveConveyor(List.of(ev.current()), 0);
                            } else {
                                this.voicingService.clearActiveConveyor();
                            }
                            heroPanel.onChordChanged(ev, form);
                            lowerStageDeck.chordsTab().onChordChanged(ev, form);
                            fretboardTab.onChordChanged(ev, form);
                        }),
                bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.EDT_COALESCED,
                        tick -> {
                            heroPanel.onBeatTick(tick);
                            sectionStrip.onBeatTick(tick);
                            lowerStageDeck.chordsTab().onBeatTick(tick);
                            fretboardTab.onBeatTick(tick);
                        }),
                bus.subscribe(StudioEvent.AudiationVisibilityEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            lowerStageDeck.chordsTab().onAudiationChanged(ev);
                            fretboardTab.onAudiationChanged(ev);
                        }),
                bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.EDT_COALESCED,
                        this::onTransportState),
                bus.subscribe(StudioEvent.ArrangementLoadedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            sectionStrip.onArrangementLoaded(ev);
                            if (ev.sections() != null && !ev.sections().isEmpty()) {
                                int idx = Math.max(0, Math.min(ev.activeSectionIndex(), ev.sections().size() - 1));
                                var sec = ev.sections().get(idx);
                                lowerStageDeck.chordsTab().onSectionContextChanged(sec.keyLabel(), sec.modeLabel(), null);
                                fretboardTab.onSectionContextChanged(sec.keyLabel(), sec.modeLabel(), null);
                            }
                        }),
                bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.EDT_ORDERED,
                        sectionStrip::onSectionQueued),
                bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            sectionStrip.onSectionChanged(ev);
                            if (ev.activeSection() != null) {
                                lowerStageDeck.chordsTab().onSectionContextChanged(
                                        ev.activeSection().keyLabel(), ev.activeSection().modeLabel(), null);
                                fretboardTab.onSectionContextChanged(
                                        ev.activeSection().keyLabel(), ev.activeSection().modeLabel(), null);
                            }
                        }),
                bus.subscribe(StudioEvent.KeyContextChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onKeyContextChanged),
                bus.subscribe(StudioEvent.GhostAnchorChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> syncGhostAnchorUi(ev.enabled())),
                bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onHarmonicEngineChanged),
                bus.subscribe(StudioEvent.StemMixChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onStemMixChanged),
                bus.subscribe(StudioEvent.MonitorBusChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onMonitorBusChanged),
                bus.subscribe(StudioEvent.LoopTempoStateEvent.class, DeliveryMode.EDT_ORDERED,
                        this::onLoopTempoStateChanged),
                bus.subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            heroPanel.onPromptSelected(ev);
                            if (ev.ladderCreated()) {
                                mrtConsole.reloadLadders();
                            }
                        })
        );
        try {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(hotkeyDispatcher);
        } catch (RuntimeException | Error failure) {
            try {
                close();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public HarmonicHeroPanel heroPanel() {
        return heroPanel;
    }

    public SectionStripPanel sectionStrip() {
        return sectionStrip;
    }

    public AiProgressionDrawer aiDrawer() {
        return aiDrawer;
    }

    public Fm9ToneDrawer fm9Drawer() {
        return fm9Drawer;
    }

    public void setAiDrawerVisible(boolean visible) {
        aiDrawerToggle.setSelected(visible);
        if (visible) {
            fm9DrawerToggle.setSelected(false);
            if (fm9Drawer != null) {
                fm9Drawer.setVisible(false);
            }
            aiDrawer.setVisible(true);
            eastDrawerCards.show(eastDrawerHost, EAST_CARD_AI);
            eastDrawerHost.setVisible(true);
        } else {
            aiDrawer.setVisible(false);
            if (fm9Drawer == null || !fm9DrawerToggle.isSelected()) {
                eastDrawerHost.setVisible(false);
            }
        }
        revalidate();
        rebalanceStageSplit();
        repaint();
    }

    public void setFm9DrawerVisible(boolean visible) {
        if (fm9Drawer == null) {
            return;
        }
        fm9DrawerToggle.setSelected(visible);
        if (visible) {
            aiDrawerToggle.setSelected(false);
            aiDrawer.setVisible(false);
            fm9Drawer.setVisible(true);
            eastDrawerCards.show(eastDrawerHost, EAST_CARD_FM9);
            eastDrawerHost.setVisible(true);
            fm9Drawer.refreshNowAsync();
        } else {
            fm9Drawer.setVisible(false);
            if (!aiDrawerToggle.isSelected()) {
                eastDrawerHost.setVisible(false);
            }
        }
        revalidate();
        rebalanceStageSplit();
        repaint();
    }

    /** Keeps MRT3 Console at least ~485px wide whenever stageSplit has room. */
    public void rebalanceStageSplit() {
        int splitW = stageSplit.getWidth();
        if (splitW <= 0) {
            return;
        }
        int desiredMrtW = eastDrawerHost.isVisible() ? 485 : Math.max(485, (int) Math.round(splitW * 0.38));
        int leftW = Math.max(460, splitW - desiredMrtW - stageSplit.getDividerSize());
        if (stageSplit.getDividerLocation() != leftW) {
            stageSplit.setDividerLocation(leftW);
        }
    }

    public boolean isGhostAnchorSelected() {
        return ghostAnchorToggle.isSelected();
    }

    public boolean isRealLoopsCardVisible() {
        return coordinator.isRealLoopsActive();
    }

    public boolean isRealLoopsSubStripVisible() {
        return realLoopsAudioSubStrip.isVisible();
    }

    public boolean isGhostMuteSelected() {
        return ghostMuteBtn.isSelected();
    }

    public String tempoStatusPillText() {
        return tempoStatusPill.getText();
    }

    public RealLoopsBpmMode selectedBpmMode() {
        return (RealLoopsBpmMode) bpmModeCombo.getSelectedItem();
    }

    public LowerStageDeckPanel lowerStageDeck() {
        return lowerStageDeck;
    }

    public ChordVoicingsTabPanel chordsTab() {
        return lowerStageDeck.chordsTab();
    }

    public FretboardScaleTabPanel fretboardTab() {
        return fretboardTab;
    }

    /** Phase 2 mount point for {@code DynamicFretboardCanvas}. */
    public void mountFretboardComponent(Component comp) {
        lowerStageDeck.mountFretboardComponent(comp);
    }

    private JPanel buildTransportBar() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 4));
        wrapper.setBackground(ThemeSupport.BG_CARD);
        wrapper.setBorder(ThemeSupport.cardBorder());

        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        topRow.setOpaque(false);

        // Left: Shared transport buttons
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        left.setOpaque(false);
        statusLamp.setFont(statusLamp.getFont().deriveFont(Font.BOLD, 16f));
        statusLamp.setForeground(ThemeSupport.STATUS_RED);
        statusLabel.setForeground(ThemeSupport.TEXT_MUTED);
        nudgeBackBtn.setToolTipText("Nudge playhead back 1 beat");
        nudgeFwdBtn.setToolTipText("Nudge playhead forward 1 beat");

        left.add(statusLamp);
        left.add(statusLabel);
        left.add(playBtn);
        left.add(fromStartBtn);
        left.add(stopBtn);
        left.add(syncBtn);
        left.add(nudgeBackBtn);
        left.add(nudgeFwdBtn);

        // Center: CardLayout switching cleanly between ChordPulse & Real Loops controls
        engineStrip.setOpaque(false);
        engineStrip.add(buildChordPulseCard(), CARD_CHORDPULSE);
        engineStrip.add(buildRealLoopsCard(), CARD_REAL_LOOPER);

        // Right: Global Audiation + FM9 Tone + AI Architect
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        right.setOpaque(false);
        audiationToggle.setFocusable(false);
        audiationToggle.setToolTipText("Audiation Lock (4 bars visible / 4 bars hidden)");
        fm9DrawerToggle.setFocusable(false);
        fm9DrawerToggle.setToolTipText("Fractal FM9 Tone Chat & Automatic Track BPM Sync (⌘')");
        aiDrawerToggle.setFocusable(false);
        aiDrawerToggle.setToolTipText("AI Jam Architect Progression Builder (⌘\\)");
        right.add(audiationToggle);
        if (fm9Drawer != null) {
            right.add(fm9DrawerToggle);
        }
        right.add(aiDrawerToggle);

        topRow.add(left, BorderLayout.WEST);
        topRow.add(engineStrip, BorderLayout.CENTER);
        topRow.add(right, BorderLayout.EAST);

        wrapper.add(topRow, BorderLayout.NORTH);
        wrapper.add(buildRealLoopsAudioSubStrip(), BorderLayout.SOUTH);
        return wrapper;
    }

    private JPanel buildChordPulseCard() {
        JPanel card = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        card.setOpaque(false);

        styleCombo.setPreferredSize(new Dimension(165, 26));
        styleCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof CpStyle s) {
                    setText(s.name() + " · " + s.category() + " (" + s.defaultBpm() + ")");
                }
                return this;
            }
        });
        keepTempoCheck.setOpaque(false);
        keepTempoCheck.setForeground(ThemeSupport.TEXT_MUTED);
        tempoSpinner.setPreferredSize(new Dimension(60, 26));

        ghostAnchorToggle.setFocusable(false);
        ghostAnchorToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        ghostAnchorToggle.setToolTipText(
                "Ghost Anchor (Chords Only): mutes ChordPulse Drums & Bass (0.0) and sets Chords to 0.70 (Alt+G)");

        card.add(styleCombo);
        card.add(keepTempoCheck);
        card.add(new JLabel("BPM:"));
        card.add(tempoSpinner);
        card.add(ghostAnchorToggle);
        return card;
    }

    private JPanel buildRealLoopsCard() {
        JPanel card = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        card.setOpaque(false);

        realBpmSpinner.setPreferredSize(new Dimension(74, 26));
        realBpmSpinner.setEditor(new JSpinner.NumberEditor(realBpmSpinner, "0.0"));
        realBpmSpinner.setToolTipText("Live stretched BPM (clamped ±15% of native track BPM, swaps on Beat 1)");

        resetBpmBtn.setFocusable(false);
        resetBpmBtn.setPreferredSize(new Dimension(30, 26));
        resetBpmBtn.setToolTipText("Reset tempo to native track BPM (zero DSP)");

        bpmModeCombo.setPreferredSize(new Dimension(126, 26));
        bpmModeCombo.setFocusable(false);
        bpmModeCombo.setToolTipText("Tempo behavior: Locked, Type-II Wander, Follow Peak, or Match Prompt");
        bpmModeCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof RealLoopsBpmMode m) {
                    setText(m.displayLabel());
                    setToolTipText(m.tooltip());
                }
                return this;
            }
        });

        for (JToggleButton btn : List.of(mixBothBtn, mixGuitarBtn, mixKeysBtn)) {
            btn.setFocusable(false);
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setFont(btn.getFont().deriveFont(Font.BOLD, 11f));
        }

        switchToCpBtn.setFocusable(false);
        switchToCpBtn.setToolTipText("Stop Real Loops and switch control back to ChordPulse");

        JLabel bpmLbl = new JLabel("BPM:");
        bpmLbl.setForeground(ThemeSupport.TEXT_MUTED);
        card.add(bpmLbl);
        card.add(realBpmSpinner);
        card.add(resetBpmBtn);
        card.add(bpmModeCombo);
        card.add(mixBothBtn);
        card.add(mixGuitarBtn);
        card.add(mixKeysBtn);
        card.add(switchToCpBtn);
        return card;
    }

    private JPanel buildRealLoopsAudioSubStrip() {
        realLoopsAudioSubStrip.setOpaque(false);
        realLoopsAudioSubStrip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeSupport.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(5, 2, 1, 2)));

        JPanel routing = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        routing.setOpaque(false);

        JLabel a2aLbl = new JLabel("A2A Send:");
        a2aLbl.setForeground(ThemeSupport.TEXT_MUTED);
        a2aLbl.setFont(a2aLbl.getFont().deriveFont(Font.BOLD, 11f));

        audioOutCombo.setPreferredSize(new Dimension(176, 24));
        audioOutCombo.setToolTipText("Primary steady feed to Hello A2A (e.g. BlackHole 2ch @ 0 dB)");

        realGainSpinner.setPreferredSize(new Dimension(54, 24));
        realGainSpinner.setToolTipText("Primary A2A Send trim gain (-18 to +6 dB; keep ~0 dB for rock-solid MRT3 lock)");
        JLabel a2aDbLbl = new JLabel("dB");
        a2aDbLbl.setForeground(ThemeSupport.TEXT_MUTED);

        JLabel sep = new JLabel("|");
        sep.setForeground(ThemeSupport.BORDER_SUBTLE);

        JLabel monLbl = new JLabel("Monitor:");
        monLbl.setForeground(ThemeSupport.TEXT_MUTED);
        monLbl.setFont(monLbl.getFont().deriveFont(Font.BOLD, 11f));

        monitorOutCombo.setPreferredSize(new Dimension(184, 24));
        monitorOutCombo.setToolTipText(
                "Optional independent Room Monitor sink (e.g. MacBook Pro Speakers or FM9 headphones)");

        monitorGainSlider.setPreferredSize(new Dimension(108, 22));
        monitorGainSlider.setOpaque(false);
        monitorGainSlider.setFocusable(false);
        monitorGainSlider.setToolTipText("Room Monitor gain (-48 to 0 dB; sweet spot -9 to -18 dB; A2A Send untouched)");

        monitorGainLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        monitorGainLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        monitorGainLabel.setPreferredSize(new Dimension(48, 22));

        ghostMuteBtn.setFocusable(false);
        ghostMuteBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        ghostMuteBtn.setFont(ghostMuteBtn.getFont().deriveFont(Font.BOLD, 11f));
        ghostMuteBtn.setToolTipText(
                "Ghost Mute: silences Room Monitor (10 ms click-free ramp) while keeping A2A Send hot (Alt+G)");

        routing.add(a2aLbl);
        routing.add(audioOutCombo);
        routing.add(realGainSpinner);
        routing.add(a2aDbLbl);
        routing.add(sep);
        routing.add(monLbl);
        routing.add(monitorOutCombo);
        routing.add(monitorGainSlider);
        routing.add(monitorGainLabel);
        routing.add(ghostMuteBtn);

        // Right-aligned stretcher & BPM mode status pill
        tempoStatusPill.setOpaque(true);
        tempoStatusPill.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        styleStatusPill(false, false, coordinator.realLoopsStretcherBackend() + " · Native");

        JPanel rightPill = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        rightPill.setOpaque(false);
        rightPill.add(tempoStatusPill);

        realLoopsAudioSubStrip.add(routing, BorderLayout.CENTER);
        realLoopsAudioSubStrip.add(rightPill, BorderLayout.EAST);
        return realLoopsAudioSubStrip;
    }

    private void populateStyles() {
        for (CpStyle s : coordinator.styleCatalog().withBeatsPerBar(4)) {
            styleCombo.addItem(s);
        }
    }

    private void populateAudioDevices() {
        syncingControls = true;
        try {
            audioOutCombo.removeAllItems();
            monitorOutCombo.removeAllItems();
            monitorOutCombo.addItem(MonitorBusPumper.OFF_DEVICE);

            List<String> devices = coordinator.listAudioOutputDevices();
            for (String dev : devices) {
                audioOutCombo.addItem(dev);
                monitorOutCombo.addItem(dev);
            }
            String active = coordinator.realLooper().audioDevice();
            if (active != null && !active.isBlank()) {
                if (!devices.contains(active)) {
                    audioOutCombo.addItem(active);
                }
                audioOutCombo.setSelectedItem(active);
            }
            String monDev = coordinator.realLooper().monitorDevice();
            if (monDev == null || monDev.isBlank()) {
                monitorOutCombo.setSelectedItem(MonitorBusPumper.OFF_DEVICE);
            } else {
                if (!devices.contains(monDev)) {
                    monitorOutCombo.addItem(monDev);
                }
                monitorOutCombo.setSelectedItem(monDev);
            }
            realGainSpinner.setValue(coordinator.realLooper().gainDb());
            int monDb = (int) Math.round(coordinator.realLooper().monitorGainDb());
            monitorGainSlider.setValue(Math.clamp(monDb, -48, 0));
            updateMonitorGainLabel(monDb, coordinator.realLooper().isMonitorMuted());
        } finally {
            syncingControls = false;
        }
    }

    private void wireControls() {
        playBtn.addActionListener(e -> coordinator.play());
        fromStartBtn.addActionListener(e -> coordinator.playFromStart());
        stopBtn.addActionListener(e -> coordinator.stop());
        syncBtn.addActionListener(e -> coordinator.syncPlayheadToTop());
        nudgeBackBtn.addActionListener(e -> coordinator.nudgePlayheadBeats(-1));
        nudgeFwdBtn.addActionListener(e -> coordinator.nudgePlayheadBeats(1));

        styleCombo.addActionListener(e -> {
            if (syncingControls) {
                return;
            }
            CpStyle selected = (CpStyle) styleCombo.getSelectedItem();
            if (selected != null) {
                coordinator.setStyle(selected.id(), keepTempoCheck.isSelected());
            }
        });

        tempoSpinner.addChangeListener(e -> {
            if (syncingControls) {
                return;
            }
            int bpm = ((Number) tempoSpinner.getValue()).intValue();
            coordinator.setTempo(bpm);
        });

        ghostAnchorToggle.addActionListener(e -> {
            if (syncingControls) {
                return;
            }
            coordinator.setGhostAnchorEnabled(ghostAnchorToggle.isSelected());
        });

        // Real Loops Row 1 controls
        realBpmSpinner.addChangeListener(e -> {
            if (syncingControls) {
                return;
            }
            double req = ((Number) realBpmSpinner.getValue()).doubleValue();
            if (tempoConductor != null) {
                tempoConductor.setManualTargetBpm(req);
            } else {
                coordinator.setRealLoopsTargetBpm(req);
            }
        });

        resetBpmBtn.addActionListener(e -> {
            if (tempoConductor != null) {
                tempoConductor.resetToNativeBpm();
            } else {
                coordinator.resetRealLoopsBpm();
            }
        });

        bpmModeCombo.addActionListener(e -> {
            if (syncingControls || tempoConductor == null) {
                return;
            }
            RealLoopsBpmMode chosen = (RealLoopsBpmMode) bpmModeCombo.getSelectedItem();
            if (chosen != null) {
                tempoConductor.setMode(chosen);
            }
        });

        mixBothBtn.addActionListener(e -> {
            if (!syncingControls) {
                coordinator.setRealLoopsStemMix(StemMixMode.GUITAR_PLUS_KEYS);
            }
        });
        mixGuitarBtn.addActionListener(e -> {
            if (!syncingControls) {
                coordinator.setRealLoopsStemMix(StemMixMode.GUITAR_ONLY);
            }
        });
        mixKeysBtn.addActionListener(e -> {
            if (!syncingControls) {
                coordinator.setRealLoopsStemMix(StemMixMode.KEYS_ONLY);
            }
        });

        // Real Loops Row 2 dual-bus audio controls
        realGainSpinner.addChangeListener(e -> {
            if (!syncingControls) {
                double db = ((Number) realGainSpinner.getValue()).doubleValue();
                coordinator.setRealLoopsGainDb(db);
                persistAudioSettingsQuietly();
            }
        });

        audioOutCombo.addActionListener(e -> {
            if (syncingControls) {
                return;
            }
            String dev = (String) audioOutCombo.getSelectedItem();
            if (dev != null) {
                try {
                    coordinator.setRealLoopsAudioDevice(dev);
                    persistAudioSettingsQuietly();
                } catch (IOException ex) {
                    statusLamp.setForeground(ThemeSupport.STATUS_RED);
                    statusLabel.setText("Audio err");
                    statusLabel.setToolTipText(ex.getMessage());
                }
            }
        });

        monitorOutCombo.addActionListener(e -> {
            if (syncingControls) {
                return;
            }
            String dev = (String) monitorOutCombo.getSelectedItem();
            coordinator.setRealLoopsMonitorDevice(MonitorBusPumper.OFF_DEVICE.equals(dev) ? "" : dev);
            persistAudioSettingsQuietly();
        });

        monitorGainSlider.addChangeListener(e -> {
            if (syncingControls) {
                return;
            }
            int db = monitorGainSlider.getValue();
            updateMonitorGainLabel(db, ghostMuteBtn.isSelected());
            coordinator.setRealLoopsMonitorGainDb(db);
            if (!monitorGainSlider.getValueIsAdjusting()) {
                persistAudioSettingsQuietly();
            }
        });

        ghostMuteBtn.addActionListener(e -> {
            if (syncingControls) {
                return;
            }
            coordinator.setRealLoopsMonitorMuted(ghostMuteBtn.isSelected());
            persistAudioSettingsQuietly();
        });

        switchToCpBtn.addActionListener(e -> coordinator.activateChordPulse());

        audiationToggle.addActionListener(e -> {
            boolean on = audiationToggle.isSelected();
            coordinator.audiation().configure(on, 4, 4);
            bus.publish(coordinator.audiation().snapshot(System.nanoTime()));
            coordinator.pollPlayheadTick();
        });

        fm9DrawerToggle.addActionListener(e -> {
            setFm9DrawerVisible(fm9DrawerToggle.isSelected());
            SwingUtilities.invokeLater(this::rebalanceStageSplit);
        });

        aiDrawerToggle.addActionListener(e -> {
            setAiDrawerVisible(aiDrawerToggle.isSelected());
            SwingUtilities.invokeLater(this::rebalanceStageSplit);
        });
    }

    private void persistAudioSettingsQuietly() {
        if (onPersistAudioSettings != null) {
            onPersistAudioSettings.run();
        }
    }

    private void onHarmonicEngineChanged(StudioEvent.HarmonicEngineChangedEvent ev) {
        boolean real = ev.isRealLoopsActive();
        engineCards.show(engineStrip, real ? CARD_REAL_LOOPER : CARD_CHORDPULSE);
        realLoopsAudioSubStrip.setVisible(real);
        heroPanel.setRealLoopsActive(real);
        if (real) {
            double nativeBpm = coordinator.realLoopsNativeBpm();
            syncBpmSpinnerBoundsAndValue(nativeBpm, coordinator.realLoopsTargetBpm());
            syncRealMixButtons(StemMixMode.fromKey(ev.activeStemMix()),
                    ev.hasGuitarStem(), ev.hasOtherStem(), ev.singleBed());
            syncRealGainAndDevice(ev.gainDb(), ev.audioDevice());
            syncMonitorBusUi(
                    coordinator.realLooper().monitorDevice(),
                    coordinator.realLooper().monitorGainDb(),
                    coordinator.realLooper().isMonitorMuted(),
                    coordinator.realLooper().monitorStatusNote());
        }
        List<ActiveChord> activeChords = coordinator.activeChords();
        if (activeChords == null || activeChords.isEmpty()) {
            this.voicingService.clearActiveConveyor();
        }
        fretboardTab.onHarmonicEngineChanged(activeChords, coordinator.activeSectionSummary());
        revalidate();
        repaint();
    }

    private void onStemMixChanged(StudioEvent.StemMixChangedEvent ev) {
        boolean hasG = true;
        boolean hasO = true;
        boolean bed = false;
        var track = coordinator.realLooper().loadedTrack();
        int idx = coordinator.realLooper().activeSectionIndex();
        if (track != null && idx >= 0 && idx < track.sections().size()) {
            var sec = track.sections().get(idx);
            hasG = sec.hasGuitarStem();
            hasO = sec.hasOtherStem();
            bed = sec.singleBed();
        }
        syncRealMixButtons(StemMixMode.fromKey(ev.stemMix()), hasG, hasO, bed);
        syncRealGainAndDevice(ev.gainDb(), ev.audioDevice());
    }

    private void onMonitorBusChanged(StudioEvent.MonitorBusChangedEvent ev) {
        syncMonitorBusUi(ev.monitorDevice(), ev.monitorGainDb(), ev.muted(), ev.statusNote());
    }

    private void onLoopTempoStateChanged(StudioEvent.LoopTempoStateEvent ev) {
        syncBpmSpinnerBoundsAndValue(ev.nativeBpm(), ev.targetBpm());
        syncingControls = true;
        try {
            RealLoopsBpmMode parsedMode = RealLoopsBpmMode.fromKey(ev.bpmMode());
            if (bpmModeCombo.getSelectedItem() != parsedMode) {
                bpmModeCombo.setSelectedItem(parsedMode);
            }
        } finally {
            syncingControls = false;
        }

        if (coordinator.realLooper().isLiveBed()) {
            styleStatusPill(false, true, String.format("Groove Lab · %.2f BPM", ev.activeBpm()));
            tempoStatusPill.setToolTipText("Change the destination and pace in Groove Lab");
            return;
        }
        boolean hasError = ev.statusNote().startsWith("Stretch error");
        boolean frozen = ev.statusNote().toLowerCase().contains("frozen");
        String backend = ev.stretcherBackend().isBlank() ? "off" : ev.stretcherBackend();
        boolean atempoFallback = isAtempoFallbackBackend(backend);
        String text = formatTempoStatusText(ev);
        boolean activeStretch = !ev.stretching() && Math.abs(ev.activeBpm() - ev.nativeBpm()) >= 0.05;
        styleStatusPill(ev.stretching() || hasError || frozen || atempoFallback, activeStretch && !atempoFallback, text);
        tempoStatusPill.setToolTipText(String.format(
                "Stretcher: %s%s | Native: %.1f BPM | Active: %.1f BPM | Target: %.1f BPM%s",
                backend, atempoFallback ? " (fallback)" : "",
                ev.nativeBpm(), ev.activeBpm(), ev.targetBpm(),
                ev.statusNote().isBlank() ? "" : " | " + ev.statusNote()));
    }

    static boolean isAtempoFallbackBackend(String backend) {
        return backend != null && backend.toLowerCase(java.util.Locale.ROOT).contains("atempo");
    }

    static String formatTempoStatusText(StudioEvent.LoopTempoStateEvent ev) {
        boolean hasError = ev.statusNote().startsWith("Stretch error");
        boolean frozen = ev.statusNote().toLowerCase(java.util.Locale.ROOT).contains("frozen");
        String backend = ev.stretcherBackend().isBlank() ? "off" : ev.stretcherBackend();
        boolean atempoFallback = isAtempoFallbackBackend(backend);
        String displayBackend = atempoFallback ? "ffmpeg atempo (fallback)" : backend;
        if (ev.stretching()) {
            return atempoFallback
                    ? String.format("%s · Stretching %.1f BPM…", displayBackend, ev.targetBpm())
                    : String.format("Stretching %.1f BPM…", ev.targetBpm());
        } else if (hasError || frozen) {
            return atempoFallback
                    ? displayBackend + " · " + ev.statusNote()
                    : ev.statusNote();
        } else if (!ev.statusNote().isBlank()) {
            return displayBackend + " · " + ev.statusNote();
        } else if (Math.abs(ev.activeBpm() - ev.nativeBpm()) < 0.05) {
            return String.format("%s · Native %.0f", displayBackend, ev.nativeBpm());
        } else {
            double pct = ((ev.activeBpm() - ev.nativeBpm()) / Math.max(1.0, ev.nativeBpm())) * 100.0;
            return String.format("%s · %.1f (%+.1f%%)", displayBackend, ev.activeBpm(), pct);
        }
    }

    private void syncBpmSpinnerBoundsAndValue(double nativeBpm, double targetBpm) {
        syncingControls = true;
        try {
            boolean live = coordinator.realLooper().isLiveBed();
            realBpmSpinner.setEnabled(!live);
            bpmModeCombo.setEnabled(!live);
            realBpmSpinner.setToolTipText(live ? "Set tempo in Groove Lab" : "Live stretched BPM (±15% of native)");
            double minBpm = live ? 60 : PaddedWrapStretcher.minAllowedBpm(nativeBpm);
            double maxBpm = live ? 180 : PaddedWrapStretcher.maxAllowedBpm(nativeBpm);
            if (live) targetBpm = coordinator.realLooper().activeBpm();
            double clamped = Math.clamp(targetBpm, minBpm, maxBpm);
            realBpmModel.setMinimum(minBpm);
            realBpmModel.setMaximum(maxBpm);
            if (Math.abs(((Number) realBpmModel.getValue()).doubleValue() - clamped) > 0.05) {
                realBpmModel.setValue(clamped);
            }
            resetBpmBtn.setEnabled(!live && Math.abs(clamped - nativeBpm) >= 0.05);
            resetBpmBtn.setToolTipText(String.format("Reset to native %.1f BPM (zero DSP)", nativeBpm));
        } finally {
            syncingControls = false;
        }
    }

    private void syncMonitorBusUi(String monitorDevice, double gainDb, boolean muted, String statusNote) {
        syncingControls = true;
        try {
            String displayDev = (monitorDevice == null || monitorDevice.isBlank())
                    ? MonitorBusPumper.OFF_DEVICE
                    : monitorDevice;
            boolean found = false;
            for (int i = 0; i < monitorOutCombo.getItemCount(); i++) {
                if (displayDev.equals(monitorOutCombo.getItemAt(i))) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                monitorOutCombo.addItem(displayDev);
            }
            if (!displayDev.equals(monitorOutCombo.getSelectedItem())) {
                monitorOutCombo.setSelectedItem(displayDev);
            }
            int intDb = Math.clamp((int) Math.round(gainDb), -48, 0);
            if (!monitorGainSlider.getValueIsAdjusting() && monitorGainSlider.getValue() != intDb) {
                monitorGainSlider.setValue(intDb);
            }
            boolean enabled = !MonitorBusPumper.OFF_DEVICE.equals(displayDev);
            monitorGainSlider.setEnabled(enabled);
            ghostMuteBtn.setEnabled(enabled);
            ghostMuteBtn.setSelected(muted);
            updateMonitorGainLabel(intDb, muted);
            styleGhostMuteButton(muted, enabled);

            boolean warning = statusNote != null && !statusNote.isBlank();
            monitorOutCombo.setToolTipText(warning
                    ? statusNote
                    : "Optional independent Room Monitor sink (e.g. MacBook Pro Speakers or FM9 headphones)");
            if (warning) {
                monitorGainLabel.setForeground(ThemeSupport.ACCENT_AMBER);
                monitorGainLabel.setText("DUP!");
                monitorGainLabel.setToolTipText(statusNote);
            } else {
                monitorGainLabel.setToolTipText(null);
            }
        } finally {
            syncingControls = false;
        }
    }

    private void updateMonitorGainLabel(int db, boolean muted) {
        if (muted) {
            monitorGainLabel.setText("GHOST");
            monitorGainLabel.setForeground(ThemeSupport.ACCENT_TEAL);
        } else if (db <= -48) {
            monitorGainLabel.setText("-∞ dB");
            monitorGainLabel.setForeground(ThemeSupport.TEXT_MUTED);
        } else {
            monitorGainLabel.setText(db + " dB");
            monitorGainLabel.setForeground(ThemeSupport.TEXT_PRIMARY);
        }
    }

    private void styleGhostMuteButton(boolean muted, boolean enabled) {
        if (!enabled) {
            ghostMuteBtn.setText("Ghost Mute");
            ghostMuteBtn.setBackground(ThemeSupport.BG_ELEVATED);
            ghostMuteBtn.setForeground(ThemeSupport.BORDER_SUBTLE);
            ghostMuteBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        } else if (muted) {
            ghostMuteBtn.setText("Ghost: MUTED");
            ghostMuteBtn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 55));
            ghostMuteBtn.setForeground(ThemeSupport.ACCENT_TEAL);
            ghostMuteBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.ACCENT_TEAL, 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        } else {
            ghostMuteBtn.setText("Ghost Mute");
            ghostMuteBtn.setBackground(ThemeSupport.BG_ELEVATED);
            ghostMuteBtn.setForeground(ThemeSupport.TEXT_MUTED);
            ghostMuteBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        }
    }

    private void styleStatusPill(boolean amber, boolean teal, String text) {
        tempoStatusPill.setText(text);
        if (amber) {
            tempoStatusPill.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 42));
            tempoStatusPill.setForeground(ThemeSupport.ACCENT_AMBER);
            tempoStatusPill.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 165), 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        } else if (teal) {
            tempoStatusPill.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 38));
            tempoStatusPill.setForeground(ThemeSupport.ACCENT_TEAL);
            tempoStatusPill.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 150), 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        } else {
            tempoStatusPill.setBackground(ThemeSupport.BG_ELEVATED);
            tempoStatusPill.setForeground(ThemeSupport.TEXT_MUTED);
            tempoStatusPill.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(2, 7, 2, 7)));
        }
    }

    private void syncRealMixButtons(StemMixMode active, boolean hasGuitar, boolean hasOther, boolean singleBed) {
        syncingControls = true;
        try {
            mixBothBtn.setEnabled(hasGuitar && hasOther && !singleBed);
            mixGuitarBtn.setEnabled(hasGuitar && !singleBed);
            mixKeysBtn.setEnabled(hasOther);
            mixKeysBtn.setText(singleBed ? "Bed" : "Keys");

            mixBothBtn.setSelected(active == StemMixMode.GUITAR_PLUS_KEYS && hasGuitar && hasOther);
            mixGuitarBtn.setSelected(active == StemMixMode.GUITAR_ONLY && hasGuitar);
            mixKeysBtn.setSelected(active == StemMixMode.KEYS_ONLY || singleBed);

            styleMixButton(mixBothBtn);
            styleMixButton(mixGuitarBtn);
            styleMixButton(mixKeysBtn);
        } finally {
            syncingControls = false;
        }
    }

    private void syncRealGainAndDevice(double gainDb, String device) {
        syncingControls = true;
        try {
            if (Math.abs(((Number) realGainSpinner.getValue()).doubleValue() - gainDb) > 0.05) {
                realGainSpinner.setValue(gainDb);
            }
            if (device != null && !device.isBlank()) {
                boolean found = false;
                for (int i = 0; i < audioOutCombo.getItemCount(); i++) {
                    if (device.equals(audioOutCombo.getItemAt(i))) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    audioOutCombo.addItem(device);
                }
                if (!device.equals(audioOutCombo.getSelectedItem())) {
                    audioOutCombo.setSelectedItem(device);
                }
            }
        } finally {
            syncingControls = false;
        }
    }

    private static void styleMixButton(JToggleButton btn) {
        if (btn.isSelected() && btn.isEnabled()) {
            btn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 55));
            btn.setForeground(ThemeSupport.ACCENT_TEAL);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.ACCENT_TEAL, 1, true),
                    BorderFactory.createEmptyBorder(3, 7, 3, 7)));
        } else {
            btn.setBackground(ThemeSupport.BG_ELEVATED);
            btn.setForeground(btn.isEnabled() ? ThemeSupport.TEXT_MUTED : ThemeSupport.BORDER_SUBTLE);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(3, 7, 3, 7)));
        }
    }

    private void syncGhostAnchorUi(boolean enabled) {
        syncingControls = true;
        try {
            ghostAnchorToggle.setSelected(enabled);
        } finally {
            syncingControls = false;
        }
        if (enabled) {
            ghostAnchorToggle.setText("Ghost Anchor: ON");
            ghostAnchorToggle.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 55));
            ghostAnchorToggle.setForeground(ThemeSupport.ACCENT_TEAL);
            ghostAnchorToggle.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.ACCENT_TEAL, 1, true),
                    BorderFactory.createEmptyBorder(4, 9, 4, 9)));
        } else {
            ghostAnchorToggle.setText("Ghost Anchor");
            ghostAnchorToggle.setBackground(ThemeSupport.BG_ELEVATED);
            ghostAnchorToggle.setForeground(ThemeSupport.TEXT_MUTED);
            ghostAnchorToggle.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(4, 9, 4, 9)));
        }
        heroPanel.setGhostAnchorEnabled(enabled);
    }

    private boolean dispatchConductorHotkey(KeyEvent e) {
        if (e.getID() != KeyEvent.KEY_PRESSED || !isShowing()) {
            return false;
        }
        if (e.isControlDown() || e.isMetaDown()) {
            return false;
        }
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus == null || !SwingUtilities.isDescendingFrom(focus, this)) {
            return false;
        }
        if (focus instanceof JTextComponent) {
            return false;
        }

        boolean alt = e.isAltDown();
        boolean inMrtConsole = SwingUtilities.isDescendingFrom(focus, mrtConsole);
        if (!alt && inMrtConsole) {
            return false;
        }

        int code = e.getKeyCode();
        if (alt && code == KeyEvent.VK_G) {
            coordinator.toggleGhostAnchor();
            return true;
        }
        if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_8) {
            int idx = code - KeyEvent.VK_1;
            if (e.isShiftDown()) {
                coordinator.switchSectionNow(idx);
            } else {
                coordinator.queueSection(idx);
            }
            return true;
        }
        if (code == KeyEvent.VK_OPEN_BRACKET) {
            coordinator.queuePrevSection();
            return true;
        }
        if (code == KeyEvent.VK_CLOSE_BRACKET) {
            coordinator.queueNextSection();
            return true;
        }
        return false;
    }

    private void onTransportState(StudioEvent.TransportStateEvent ev) {
        if (!ev.reachable()) {
            statusLamp.setForeground(ThemeSupport.STATUS_RED);
            boolean portSquatter = ev.statusMessage() != null && ev.statusMessage().contains("not ChordPulse");
            statusLabel.setText(portSquatter ? "Port 8765 busy" : "CP offline (:8765)");
        } else if (ev.dialogOpen()) {
            statusLamp.setForeground(ThemeSupport.ACCENT_AMBER);
            statusLabel.setText("Dialog open");
        } else {
            statusLamp.setForeground(ev.playing() ? ThemeSupport.STATUS_GREEN : ThemeSupport.ACCENT_BLUE);
            statusLabel.setText(ev.playing() ? "Playing" : "Ready");
        }
        statusLabel.setToolTipText(ev.statusMessage().isBlank() ? null : ev.statusMessage());

        if (!coordinator.isRealLoopsActive()) {
            fretboardTab.onTransportPlayingChanged(ev.reachable() && ev.playing());
            syncingControls = true;
            try {
                if (ev.bpm() != null && ev.bpm() >= 20 && ev.bpm() <= 220) {
                    if (!ev.bpm().equals(tempoSpinner.getValue())) {
                        tempoSpinner.setValue(ev.bpm());
                    }
                }
                if (ev.styleId() != null) {
                    for (int i = 0; i < styleCombo.getItemCount(); i++) {
                        if (styleCombo.getItemAt(i).id() == ev.styleId()) {
                            if (styleCombo.getSelectedIndex() != i) {
                                styleCombo.setSelectedIndex(i);
                            }
                            break;
                        }
                    }
                }
            } finally {
                syncingControls = false;
            }
        }
    }

    private void onFretboardViewChanged() {
        if (syncingKeyContextFromBus) {
            return;
        }
        FretboardViewProfileSnapshot snap = fretboardViewService.captureSnapshot();
        String tonic = safeTrim(snap.keyOverrideTonic());
        String mode = safeTrim(snap.keyOverrideMode());
        String pair = tonic + "|" + mode;
        if (pair.equals(lastKeyOverridePair)) {
            return;
        }
        lastKeyOverridePair = pair;
        boolean manual = !tonic.isBlank();
        HarmonicSource src = coordinator.isRealLoopsActive()
                ? HarmonicSource.REAL_STEM_LOOPER
                : HarmonicSource.CHORDPULSE_LLM;
        bus.publish(new StudioEvent.KeyContextChangedEvent(tonic, mode, src, manual, System.nanoTime()));
    }

    private void onKeyContextChanged(StudioEvent.KeyContextChangedEvent ev) {
        if (ev == null) {
            return;
        }
        if (ev.manualOverride() && !ev.keyLabel().isBlank()) {
            String tonic = ev.keyLabel().strip();
            String mode = normalizeModeForFretboard(ev.modeLabel());
            String pair = tonic + "|" + mode;
            if (pair.equals(lastKeyOverridePair)) {
                return;
            }
            syncingKeyContextFromBus = true;
            try {
                lastKeyOverridePair = pair;
                fretboardViewService.setKeyOverride(tonic, mode);
            } finally {
                syncingKeyContextFromBus = false;
            }
        } else if (!ev.manualOverride() && ev.keyLabel().isBlank()) {
            if ("|".equals(lastKeyOverridePair)) {
                return;
            }
            syncingKeyContextFromBus = true;
            try {
                lastKeyOverridePair = "|";
                fretboardViewService.clearKeyOverride();
            } finally {
                syncingKeyContextFromBus = false;
            }
        }
    }

    static String normalizeModeForFretboard(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return "Major";
        }
        String norm = rawMode.strip().toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .replace('-', ' ')
                .replaceAll("\\s+", " ");
        return switch (norm) {
            case "ionian maj", "ionian", "major", "maj", "penta. maj", "penta maj" -> "Major";
            case "aeolian min", "aeolian", "minor", "min", "natural minor",
                    "harm. minor", "harm minor", "harmonic minor",
                    "mel. minor", "mel minor", "melodic minor",
                    "penta. min", "penta min", "locrian" -> "Natural Minor";
            case "dorian" -> "Dorian";
            case "mixolydian", "mixo", "dom. seven", "dom seven",
                    "dim. whole", "dim whole", "whole tone", "diminished" -> "Mixolydian";
            case "lydian" -> "Lydian";
            case "phrygian" -> "Phrygian";
            case "blues" -> "Blues";
            case "blues rock" -> "Blues Rock";
            default -> rawMode.strip();
        };
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.strip();
    }

    @Override
    public void close() {
        CockpitShutdown.all(this::unregisterHotkeys,
                () -> fretboardViewService.removeChangeListener(fretboardKeyListener),
                () -> CockpitShutdown.all(subscriptions.toArray(AutoCloseable[]::new)),
                lowerStageDeck::close, aiDrawer::close, fm9Drawer);
    }

    private void unregisterHotkeys() {
        var manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        try {
            manager.removeKeyEventDispatcher(hotkeyDispatcher);
        } catch (RuntimeException failure) {
            // Removal is idempotent. Retry a transient failure but preserve its outcome.
            try {
                manager.removeKeyEventDispatcher(hotkeyDispatcher);
            } catch (RuntimeException retry) {
                failure.addSuppressed(retry);
            }
            throw failure;
        }
    }
}
