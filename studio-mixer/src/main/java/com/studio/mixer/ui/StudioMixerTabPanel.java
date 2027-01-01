package com.studio.mixer.ui;

import java.awt.AWTEvent;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JSlider;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.JTextComponent;

import com.studio.mixer.AudioConstants;
import com.studio.mixer.LivePcmStreamRing;
import com.studio.mixer.MixEngine;
import com.studio.mixer.MixerTelemetrySnapshot;
import com.studio.mixer.SimulatedAudioSources;
import com.studio.mixer.StereoMeterReading;
import com.studio.mixer.StereoPcmBuffer;
import com.studio.mixer.StripId;
import com.studio.mixer.StripTelemetry;
import com.studio.mixer.WavFileLoader;
import com.studio.mixer.WavLoadException;
import com.studio.mixer.ffm.AudioOutputBackend;
import com.studio.mixer.ffm.AudioOutputDevice;
import com.studio.mixer.ffm.OutputSessionController;
import com.studio.mixer.ffm.PortAudioFfmBackend;

/**
 * First-class Practice Studio FlatDarkLaf mixer panel ({@code Studio Mixer}, {@code ⌘7}).
 *
 * <p>Provides independent 48 kHz Guitar and Guide strips (supporting WAV files, built-in simulated
 * 48 kHz sources, and an optional in-memory Live Studio Guide tap from Groove Lab / Real Loops),
 * sample-smoothed trims, mutes, dirty-rect stereo RMS/peak meters, pre-protection Master overload
 * latch, large Master Mute, explicit {@code BlackHole 2ch} output arming, and the hold-to-duck
 * <i>Give me space</i> gesture with automatic focus-loss recovery.
 */
public final class StudioMixerTabPanel extends JPanel implements AutoCloseable {

    private static final Color BG_ROOT = new Color(20, 22, 27);
    private static final Color BG_CARD = new Color(30, 33, 41);
    private static final Color BG_INSET = new Color(18, 20, 25);
    private static final Color BORDER_SUBTLE = new Color(56, 61, 74);
    private static final Color ACCENT_GUITAR = new Color(56, 171, 250);
    private static final Color ACCENT_GUIDE = new Color(158, 122, 250);
    private static final Color ACCENT_MASTER = new Color(250, 194, 61);
    private static final Color COLOR_GREEN = new Color(46, 204, 113);
    private static final Color COLOR_AMBER = new Color(243, 156, 18);
    private static final Color COLOR_RED = new Color(231, 76, 60);
    private static final Color TEXT_PRIMARY = new Color(238, 240, 245);
    private static final Color TEXT_MUTED = new Color(154, 160, 175);

    private static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    private static final Font FONT_SUB = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
    private static final Font FONT_MONO_BOLD = new Font(Font.MONOSPACED, Font.BOLD, 12);
    private static final Font FONT_MONO_SMALL = new Font(Font.MONOSPACED, Font.BOLD, 10);

    private record DeviceChoice(String deviceId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final MixEngine engine;
    private final OutputSessionController outputSession;
    private final LivePcmStreamRing liveStudioGuideRing;
    private final Consumer<Boolean> liveGuideTapToggle;
    private final Path fixtureDirectory;
    private final List<Path> discoveredFixtures;

    private final StripWidgets guitarWidgets;
    private final StripWidgets guideWidgets;

    // Routing bar controls
    private final JComboBox<DeviceChoice> deviceCombo = new JComboBox<>();
    private boolean syncingDeviceCombo = false;
    private final JButton armButton = new JButton("DISARMED");
    private final JLabel statusBannerLabel = new JLabel();
    private final JPanel statusBannerPanel = new JPanel(new BorderLayout(10, 0));

    // Master controls
    private final JLabel masterModeBadge = new JLabel("PREVIEW");
    private final JButton overloadLatchBtn = new JButton();
    private final JLabel masterTrimValueLabel = new JLabel("0.0 dB");
    private final JSlider masterTrimSlider = new JSlider(-480, 120, 0);
    private boolean syncingMasterControls = false;
    private final JLabel masterLeftPeakLabel = new JLabel("-∞ dB");
    private final JLabel masterRightPeakLabel = new JLabel("-∞ dB");
    private final JLabel masterSumRmsLabel = new JLabel("-∞ dB");
    private final JButton masterMuteBtn = new JButton("MASTER MUTE");
    private final StereoMeterCanvas masterMeterCanvas = new StereoMeterCanvas(215);

    // Give Me Space controls
    private final JPanel giveMeSpaceHoldSurface = new JPanel(new BorderLayout(10, 0));
    private final JLabel giveMeSpaceTitleLabel = new JLabel("HOLD · GIVE ME SPACE");
    private final JLabel giveMeSpaceOffsetReadout = new JLabel("0.0 dB");
    private final JProgressBar giveMeSpaceBar = new JProgressBar(0, 1000);
    private final JLabel giveMeSpaceSavedNote = new JLabel("Saved Guide fader (0.0 dB) stays intact");
    private final JSlider spaceOffsetSlider = new JSlider(-240, 0, -120);
    private final JLabel spaceOffsetValueLabel = new JLabel("-12.0 dB");
    private final JSlider spaceAttackSlider = new JSlider(50, 2500, 500);
    private final JLabel spaceAttackValueLabel = new JLabel("500 ms");
    private final JSlider spaceReleaseSlider = new JSlider(100, 4000, 1000);
    private final JLabel spaceReleaseValueLabel = new JLabel("1.00 s");

    private boolean buttonHeld = false;
    private boolean spaceKeyHeld = false;
    private boolean liveStudioGuideActive = false;

    private final Timer uiRefreshTimer;
    private final KeyEventDispatcher keyDispatcher;
    private final WindowFocusListener windowFocusListener;
    private Window attachedWindow;
    private boolean closed = false;

    public StudioMixerTabPanel(
            Path walkFixtureDirectory,
            LivePcmStreamRing liveStudioGuideRing,
            Consumer<Boolean> liveGuideTapToggle,
            boolean fakeAudioMode
    ) {
        this(
                new MixEngine(),
                fakeAudioMode ? new OfflineStubBackend() : new PortAudioFfmBackend(),
                walkFixtureDirectory,
                liveStudioGuideRing,
                liveGuideTapToggle,
                !fakeAudioMode
        );
    }

    public StudioMixerTabPanel(
            MixEngine engine,
            AudioOutputBackend backend,
            Path walkFixtureDirectory,
            LivePcmStreamRing liveStudioGuideRing,
            Consumer<Boolean> liveGuideTapToggle,
            boolean enableLiveTimers
    ) {
        super(new BorderLayout(10, 10));
        this.engine = Objects.requireNonNull(engine, "engine");
        this.outputSession = new OutputSessionController(engine, backend, enableLiveTimers);
        this.liveStudioGuideRing = liveStudioGuideRing != null ? liveStudioGuideRing : new LivePcmStreamRing();
        this.liveGuideTapToggle = liveGuideTapToggle;
        this.fixtureDirectory = walkFixtureDirectory;
        this.discoveredFixtures = discoverWavFixtures(walkFixtureDirectory);

        setBackground(BG_ROOT);
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        this.guitarWidgets = new StripWidgets(StripId.GUITAR, ACCENT_GUITAR, false);
        this.guideWidgets = new StripWidgets(StripId.GUIDE, ACCENT_GUIDE, true);

        JPanel topStack = new JPanel(new BorderLayout(0, 8));
        topStack.setOpaque(false);
        topStack.add(buildHeaderRoutingBar(), BorderLayout.NORTH);
        topStack.add(buildStatusBanner(), BorderLayout.SOUTH);
        add(topStack, BorderLayout.NORTH);

        JPanel centerConsole = new JPanel(new GridBagLayout());
        centerConsole.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        gbc.gridx = 0;
        gbc.weightx = 0.37;
        gbc.insets = new Insets(0, 0, 0, 10);
        centerConsole.add(guitarWidgets.cardPanel, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.37;
        gbc.insets = new Insets(0, 0, 0, 10);
        centerConsole.add(guideWidgets.cardPanel, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0.26;
        gbc.insets = new Insets(0, 0, 0, 0);
        centerConsole.add(buildMasterColumn(), gbc);

        add(centerConsole, BorderLayout.CENTER);
        add(buildGiveMeSpaceBar(), BorderLayout.SOUTH);

        this.outputSession.setOnStateChange(() -> SwingUtilities.invokeLater(this::syncOutputSessionUi));
        rebuildDeviceCombo();
        syncOutputSessionUi();
        refreshTelemetryUi();

        this.uiRefreshTimer = new Timer(33, e -> {
            if (isShowing() && !closed) {
                refreshTelemetryUi();
            }
        });
        if (enableLiveTimers) {
            this.uiRefreshTimer.start();
        }

        this.windowFocusListener = new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent e) {
                handleFocusLost();
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                handleFocusLost();
            }
        };

        this.keyDispatcher = this::dispatchSpacebarHoldEvent;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this.keyDispatcher);

        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (!isShowing()) {
                    handleFocusLost();
                } else {
                    attachWindowFocusWatcher();
                    refreshTelemetryUi();
                }
            }
        });
    }

    public MixEngine engine() {
        return engine;
    }

    public OutputSessionController outputSession() {
        return outputSession;
    }

    public LivePcmStreamRing liveStudioGuideRing() {
        return liveStudioGuideRing;
    }

    public boolean isLiveStudioGuideActive() {
        return liveStudioGuideActive;
    }

    public String stripErrorMessage(StripId strip) {
        return (strip == StripId.GUITAR ? guitarWidgets : guideWidgets).errorMessage;
    }

    public String stripSourceLabel(StripId strip) {
        return (strip == StripId.GUITAR ? guitarWidgets : guideWidgets).sourceLabel.getText();
    }

    // --------------------------------------------------------- Public Actions & Demo Loaders

    public void loadWav(Path path, StripId strip, boolean autoPlay) {
        if (strip == StripId.GUIDE && liveStudioGuideActive) {
            deactivateLiveStudioGuideTap();
        }
        StripWidgets w = strip == StripId.GUITAR ? guitarWidgets : guideWidgets;
        try {
            StereoPcmBuffer buf = WavFileLoader.load(path);
            engine.setSource(buf, strip, true);
            if (autoPlay) {
                engine.play(strip);
            }
            w.setLoadedMetadata(
                    path.getFileName().toString(),
                    String.format(Locale.ROOT, "48.0 kHz · 2 ch PCM · %.1f s", buf.durationSeconds()),
                    null
            );
        } catch (WavLoadException ex) {
            engine.clearSource(strip);
            String fileName = path == null ? "<missing>" : path.getFileName().toString();
            w.setLoadedMetadata("Invalid / Missing WAV (Silent)", fileName, ex.getMessage());
        }
        refreshTelemetryUi();
    }

    public void loadSimulatedSource(SimulatedAudioSources.Kind kind, StripId strip, boolean autoPlay) {
        if (strip == StripId.GUIDE && liveStudioGuideActive) {
            deactivateLiveStudioGuideTap();
        }
        StereoPcmBuffer buf = SimulatedAudioSources.makeBuffer(kind);
        engine.setSource(buf, strip, true);
        if (autoPlay) {
            engine.play(strip);
        }
        StripWidgets w = strip == StripId.GUITAR ? guitarWidgets : guideWidgets;
        w.setLoadedMetadata(
                kind.displayName(),
                String.format(Locale.ROOT, "48.0 kHz · 2 ch Simulated · %.1f s loop", buf.durationSeconds()),
                null
        );
        refreshTelemetryUi();
    }

    public void activateLiveStudioGuideTap() {
        liveStudioGuideActive = true;
        liveStudioGuideRing.clear();
        if (liveGuideTapToggle != null) {
            liveGuideTapToggle.accept(true);
        }
        engine.setLiveStreamSource(liveStudioGuideRing, StripId.GUIDE);
        engine.play(StripId.GUIDE);
        guideWidgets.setLoadedMetadata(
                "Live Studio Guide (Groove Lab / Real Loops)",
                "48.0 kHz In-Memory Tap · Studio Room Monitor Independent",
                null
        );
        refreshTelemetryUi();
    }

    private void deactivateLiveStudioGuideTap() {
        liveStudioGuideActive = false;
        if (liveGuideTapToggle != null) {
            liveGuideTapToggle.accept(false);
        }
    }

    public void clearStripSource(StripId strip) {
        if (strip == StripId.GUIDE && liveStudioGuideActive) {
            deactivateLiveStudioGuideTap();
        }
        engine.clearSource(strip);
        StripWidgets w = strip == StripId.GUITAR ? guitarWidgets : guideWidgets;
        w.setLoadedMetadata("Empty (Silent)", "Select a 48 kHz stereo WAV or simulated source", null);
        refreshTelemetryUi();
    }

    public void loadWalkStandInPair(boolean autoPlay) {
        if (fixtureDirectory != null) {
            Path half = fixtureDirectory.resolve("half.wav");
            Path pad = fixtureDirectory.resolve("pad.wav");
            if (Files.isRegularFile(half) && Files.isRegularFile(pad)) {
                loadWav(half, StripId.GUITAR, autoPlay);
                loadWav(pad, StripId.GUIDE, autoPlay);
                return;
            }
        }
        loadSimulatedPair(autoPlay);
    }

    public void loadSimulatedPair(boolean autoPlay) {
        loadSimulatedSource(SimulatedAudioSources.Kind.GUITAR_ARPEGGIO, StripId.GUITAR, autoPlay);
        loadSimulatedSource(SimulatedAudioSources.Kind.GUIDE_HARMONIC_PAD, StripId.GUIDE, autoPlay);
    }

    public void setGiveMeSpaceButtonHeld(boolean held) {
        if (this.buttonHeld == held) {
            return;
        }
        this.buttonHeld = held;
        engine.setGiveMeSpaceHeld(isGiveMeSpaceHeld());
        updateGiveMeSpaceButtonVisual();
    }

    public void setGiveMeSpaceKeyHeld(boolean held) {
        if (this.spaceKeyHeld == held) {
            return;
        }
        this.spaceKeyHeld = held;
        engine.setGiveMeSpaceHeld(isGiveMeSpaceHeld());
        updateGiveMeSpaceButtonVisual();
    }

    public boolean isGiveMeSpaceHeld() {
        return buttonHeld || spaceKeyHeld;
    }

    public void handleFocusLost() {
        if (buttonHeld || spaceKeyHeld) {
            buttonHeld = false;
            spaceKeyHeld = false;
            updateGiveMeSpaceButtonVisual();
        }
        engine.handleFocusLost();
    }

    public void refreshTelemetryUi() {
        engine.flushPendingCommands();
        MixerTelemetrySnapshot snap = engine.latestTelemetry();
        guitarWidgets.applyTelemetry(snap.guitar(), null);
        guideWidgets.applyTelemetry(snap.guide(), snap.giveMeSpaceCurrentOffsetDb());
        applyMasterTelemetry(snap);
        applyGiveMeSpaceTelemetry(snap);
    }

    // --------------------------------------------------------- UI Construction

    private JPanel buildHeaderRoutingBar() {
        JPanel bar = createCardPanel(new BorderLayout(12, 0));
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)
        ));

        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleRow.setOpaque(false);
        JLabel title = new JLabel("STUDIO MIXER");
        title.setFont(FONT_TITLE);
        title.setForeground(TEXT_PRIMARY);
        JLabel pill = createBadgeLabel("48 kHz STEREO · FFM PORTAUDIO", new Color(60, 68, 84), TEXT_PRIMARY);
        titleRow.add(title);
        titleRow.add(pill);

        JLabel subtitle = new JLabel("Guitar + Guide → Master → BlackHole 2ch → Hello A2A  •  Mixer Monitor: OFF");
        subtitle.setFont(FONT_SUB);
        subtitle.setForeground(TEXT_MUTED);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleBox.add(titleRow);
        titleBox.add(Box.createVerticalStrut(2));
        titleBox.add(subtitle);

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightControls.setOpaque(false);

        if (!discoveredFixtures.isEmpty()) {
            JButton walkBtn = new JButton("Walk WAVs");
            walkBtn.setToolTipText("Load half.wav on Guitar and pad.wav on Guide");
            walkBtn.addActionListener(e -> loadWalkStandInPair(false));
            rightControls.add(walkBtn);
        }

        JButton simBtn = new JButton("Sim Pair");
        simBtn.setToolTipText("Load built-in 48 kHz simulated Guitar riff and Guide chord pad");
        simBtn.addActionListener(e -> loadSimulatedPair(false));
        rightControls.add(simBtn);

        JButton playAllBtn = new JButton("▶ Play All");
        playAllBtn.addActionListener(e -> {
            engine.play(StripId.GUITAR);
            engine.play(StripId.GUIDE);
            refreshTelemetryUi();
        });
        rightControls.add(playAllBtn);

        JButton stopAllBtn = new JButton("■ Stop All");
        stopAllBtn.addActionListener(e -> {
            engine.stop(StripId.GUITAR, true);
            engine.stop(StripId.GUIDE, true);
            refreshTelemetryUi();
        });
        rightControls.add(stopAllBtn);

        deviceCombo.setPreferredSize(new Dimension(245, 28));
        deviceCombo.addActionListener(e -> {
            if (syncingDeviceCombo) {
                return;
            }
            DeviceChoice chosen = (DeviceChoice) deviceCombo.getSelectedItem();
            outputSession.selectDevice(chosen == null ? null : chosen.deviceId());
            syncOutputSessionUi();
        });
        rightControls.add(deviceCombo);

        JButton refreshDevsBtn = new JButton("↻");
        refreshDevsBtn.setToolTipText("Refresh CoreAudio / PortAudio output devices (read-only)");
        refreshDevsBtn.addActionListener(e -> {
            outputSession.refreshDevices();
            rebuildDeviceCombo();
            syncOutputSessionUi();
        });
        rightControls.add(refreshDevsBtn);

        armButton.setFont(FONT_MONO_BOLD);
        armButton.setFocusPainted(false);
        armButton.addActionListener(e -> {
            if (outputSession.isArmed()) {
                outputSession.disarm();
            } else {
                outputSession.armOutput();
            }
            syncOutputSessionUi();
        });
        rightControls.add(armButton);

        bar.add(titleBox, BorderLayout.WEST);
        bar.add(rightControls, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildStatusBanner() {
        statusBannerPanel.setBackground(new Color(28, 38, 56));
        statusBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(62, 110, 180), 1, true),
                BorderFactory.createEmptyBorder(5, 12, 5, 12)
        ));

        statusBannerLabel.setFont(FONT_SUB);
        statusBannerLabel.setForeground(TEXT_PRIMARY);
        statusBannerPanel.add(statusBannerLabel, BorderLayout.CENTER);

        JButton presetsBtn = new JButton("Balance Presets ▾");
        presetsBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        presetsBtn.addActionListener(e -> {
            JPopupMenu menu = new JPopupMenu();
            JMenuItem unity = new JMenuItem("Unity Reference (Guitar 0 dB · Guide 0 dB · Master 0 dB)");
            unity.addActionListener(ev -> applyBalancePreset(0.0, 0.0, 0.0));
            JMenuItem safe = new JMenuItem("Headroom Safe (Guitar -3 dB · Guide -3 dB · Master 0 dB)");
            safe.addActionListener(ev -> applyBalancePreset(-3.0, -3.0, 0.0));
            JMenuItem gtr6 = new JMenuItem("Hypothesis +6 dB Guitar Over Guide (Guitar -3 dB · Guide -9 dB)");
            gtr6.addActionListener(ev -> applyBalancePreset(-3.0, -9.0, 0.0));
            menu.add(unity);
            menu.add(safe);
            menu.add(gtr6);
            menu.show(presetsBtn, 0, presetsBtn.getHeight());
        });
        statusBannerPanel.add(presetsBtn, BorderLayout.EAST);
        return statusBannerPanel;
    }

    private void applyBalancePreset(double gtrDb, double gdeDb, double mstDb) {
        guitarWidgets.setTrimDbFromUi(gtrDb);
        guideWidgets.setTrimDbFromUi(gdeDb);
        setMasterTrimFromUi(mstDb);
        refreshTelemetryUi();
    }

    private JPanel buildMasterColumn() {
        JPanel card = createCardPanel(new BorderLayout(0, 10));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));

        // Header
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel titles = new JPanel(new GridLayout(2, 1));
        titles.setOpaque(false);
        JLabel title = new JLabel("MASTER SUM");
        title.setFont(FONT_TITLE);
        title.setForeground(ACCENT_MASTER);
        JLabel sub = new JLabel("Pre-Protection Stereo Bus → A2A");
        sub.setFont(FONT_SUB);
        sub.setForeground(TEXT_MUTED);
        titles.add(title);
        titles.add(sub);
        header.add(titles, BorderLayout.WEST);

        masterModeBadge.setFont(FONT_MONO_SMALL);
        masterModeBadge.setOpaque(true);
        masterModeBadge.setBorder(BorderFactory.createEmptyBorder(2, 7, 2, 7));
        JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
        badgeWrap.setOpaque(false);
        badgeWrap.add(masterModeBadge);
        header.add(badgeWrap, BorderLayout.EAST);

        // Overload latch button + controls + stereo meter
        JPanel body = new JPanel(new BorderLayout(10, 10));
        body.setOpaque(false);

        overloadLatchBtn.setHorizontalAlignment(SwingConstants.LEFT);
        overloadLatchBtn.setFont(FONT_MONO_SMALL);
        overloadLatchBtn.setFocusPainted(false);
        overloadLatchBtn.setToolTipText("Click to clear latched pre-protection overload indicator");
        overloadLatchBtn.addActionListener(e -> {
            engine.clearOverloadLatch();
            refreshTelemetryUi();
        });
        body.add(overloadLatchBtn, BorderLayout.NORTH);

        JPanel controlsCol = new JPanel();
        controlsCol.setOpaque(false);
        controlsCol.setLayout(new BoxLayout(controlsCol, BoxLayout.Y_AXIS));

        JPanel trimHeader = new JPanel(new BorderLayout());
        trimHeader.setOpaque(false);
        JLabel trimTitle = new JLabel("MASTER TRIM");
        trimTitle.setFont(FONT_MONO_SMALL);
        trimTitle.setForeground(TEXT_MUTED);
        masterTrimValueLabel.setFont(FONT_MONO_BOLD);
        masterTrimValueLabel.setForeground(TEXT_PRIMARY);
        masterTrimValueLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        masterTrimValueLabel.setToolTipText("Click to reset Master trim to 0.0 dB");
        masterTrimValueLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                setMasterTrimFromUi(0.0);
            }
        });
        trimHeader.add(trimTitle, BorderLayout.WEST);
        trimHeader.add(masterTrimValueLabel, BorderLayout.EAST);
        controlsCol.add(trimHeader);
        controlsCol.add(Box.createVerticalStrut(4));

        masterTrimSlider.setOpaque(false);
        masterTrimSlider.addChangeListener(e -> {
            if (!syncingMasterControls) {
                double db = masterTrimSlider.getValue() / 10.0;
                masterTrimValueLabel.setText(AudioConstants.formatTrimDb(db));
                engine.setMasterTrimDb(db);
            }
        });
        controlsCol.add(masterTrimSlider);

        JPanel quickRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        quickRow.setOpaque(false);
        for (int presetDb : new int[]{-12, -6, -3, 0}) {
            JButton b = new JButton(presetDb == 0 ? "0" : String.format(Locale.ROOT, "%+d", presetDb));
            b.setFont(FONT_MONO_SMALL);
            b.setMargin(new Insets(1, 5, 1, 5));
            b.addActionListener(e -> setMasterTrimFromUi(presetDb));
            quickRow.add(b);
        }
        controlsCol.add(quickRow);
        controlsCol.add(Box.createVerticalStrut(8));

        JPanel readouts = new JPanel(new GridLayout(3, 2, 6, 4));
        readouts.setBackground(BG_INSET);
        readouts.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        addReadoutRow(readouts, "L PEAK", masterLeftPeakLabel);
        addReadoutRow(readouts, "R PEAK", masterRightPeakLabel);
        addReadoutRow(readouts, "SUM RMS", masterSumRmsLabel);
        controlsCol.add(readouts);
        controlsCol.add(Box.createVerticalGlue());
        controlsCol.add(Box.createVerticalStrut(10));

        // Large Master Mute
        masterMuteBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        masterMuteBtn.setForeground(Color.WHITE);
        masterMuteBtn.setBackground(new Color(92, 30, 36));
        masterMuteBtn.setOpaque(true);
        masterMuteBtn.setFocusPainted(false);
        masterMuteBtn.setPreferredSize(new Dimension(180, 54));
        masterMuteBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
        masterMuteBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        masterMuteBtn.addActionListener(e -> {
            boolean nextMuted = !engine.latestTelemetry().masterMuted();
            engine.setMasterMuted(nextMuted);
            refreshTelemetryUi();
        });
        JPanel muteWrap = new JPanel(new BorderLayout());
        muteWrap.setOpaque(false);
        muteWrap.add(masterMuteBtn, BorderLayout.CENTER);
        controlsCol.add(muteWrap);

        body.add(controlsCol, BorderLayout.CENTER);
        body.add(masterMeterCanvas, BorderLayout.EAST);

        card.add(header, BorderLayout.NORTH);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildGiveMeSpaceBar() {
        JPanel bar = createCardPanel(new BorderLayout(16, 0));
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));

        // Press-and-hold tactile button surface
        giveMeSpaceHoldSurface.setPreferredSize(new Dimension(300, 54));
        giveMeSpaceHoldSurface.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        giveMeSpaceHoldSurface.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ACCENT_GUIDE, 1, true),
                BorderFactory.createEmptyBorder(8, 14, 8, 14)
        ));

        JPanel holdTextCol = new JPanel(new GridLayout(2, 1));
        holdTextCol.setOpaque(false);
        giveMeSpaceTitleLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        giveMeSpaceTitleLabel.setForeground(Color.WHITE);
        JLabel holdHint = new JLabel("Hold mouse or Spacebar · Release to recover Guide smoothly");
        holdHint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        holdHint.setForeground(new Color(220, 215, 245));
        holdTextCol.add(giveMeSpaceTitleLabel);
        holdTextCol.add(holdHint);
        giveMeSpaceHoldSurface.add(holdTextCol, BorderLayout.CENTER);

        giveMeSpaceHoldSurface.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    setGiveMeSpaceButtonHeld(true);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    setGiveMeSpaceButtonHeld(false);
                }
            }
        });
        updateGiveMeSpaceButtonVisual();

        // Center live offset meter
        JPanel telemetryCol = new JPanel(new BorderLayout(0, 4));
        telemetryCol.setOpaque(false);
        JPanel offsetTop = new JPanel(new BorderLayout());
        offsetTop.setOpaque(false);
        JLabel offLbl = new JLabel("Guide Duck Offset");
        offLbl.setFont(FONT_SUB);
        offLbl.setForeground(TEXT_MUTED);
        giveMeSpaceOffsetReadout.setFont(FONT_MONO_BOLD);
        giveMeSpaceOffsetReadout.setForeground(TEXT_PRIMARY);
        offsetTop.add(offLbl, BorderLayout.WEST);
        offsetTop.add(giveMeSpaceOffsetReadout, BorderLayout.EAST);

        giveMeSpaceBar.setForeground(ACCENT_GUIDE);
        giveMeSpaceBar.setBackground(BG_INSET);
        giveMeSpaceBar.setPreferredSize(new Dimension(180, 10));

        giveMeSpaceSavedNote.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        giveMeSpaceSavedNote.setForeground(TEXT_MUTED);

        telemetryCol.add(offsetTop, BorderLayout.NORTH);
        telemetryCol.add(giveMeSpaceBar, BorderLayout.CENTER);
        telemetryCol.add(giveMeSpaceSavedNote, BorderLayout.SOUTH);

        // Editable starting values (-12 dB, 500 ms, 1.00 s)
        JPanel paramsRow = new JPanel(new GridLayout(1, 3, 12, 0));
        paramsRow.setOpaque(false);
        paramsRow.setPreferredSize(new Dimension(410, 50));

        spaceOffsetSlider.addChangeListener(e -> {
            double db = spaceOffsetSlider.getValue() / 10.0;
            spaceOffsetValueLabel.setText(String.format(Locale.ROOT, "%.1f dB", db));
            engine.configureGiveMeSpace(db, null, null);
        });
        spaceAttackSlider.addChangeListener(e -> {
            int ms = spaceAttackSlider.getValue();
            spaceAttackValueLabel.setText(ms + " ms");
            engine.configureGiveMeSpace(null, ms / 1000.0, null);
        });
        spaceReleaseSlider.addChangeListener(e -> {
            double sec = spaceReleaseSlider.getValue() / 1000.0;
            spaceReleaseValueLabel.setText(String.format(Locale.ROOT, "%.2f s", sec));
            engine.configureGiveMeSpace(null, null, sec);
        });

        paramsRow.add(buildMiniSliderCol("Offset", spaceOffsetValueLabel, spaceOffsetSlider));
        paramsRow.add(buildMiniSliderCol("Ease Down", spaceAttackValueLabel, spaceAttackSlider));
        paramsRow.add(buildMiniSliderCol("Release", spaceReleaseValueLabel, spaceReleaseSlider));

        bar.add(giveMeSpaceHoldSurface, BorderLayout.WEST);
        bar.add(telemetryCol, BorderLayout.CENTER);
        bar.add(paramsRow, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildMiniSliderCol(String name, JLabel valLabel, JSlider slider) {
        JPanel col = new JPanel(new BorderLayout(0, 2));
        col.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel title = new JLabel(name);
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        title.setForeground(TEXT_MUTED);
        valLabel.setFont(FONT_MONO_SMALL);
        valLabel.setForeground(TEXT_PRIMARY);
        top.add(title, BorderLayout.WEST);
        top.add(valLabel, BorderLayout.EAST);
        slider.setOpaque(false);
        col.add(top, BorderLayout.NORTH);
        col.add(slider, BorderLayout.CENTER);
        return col;
    }

    // --------------------------------------------------------- Strip Column Widget Group

    private final class StripWidgets {
        final StripId strip;
        final Color accent;
        final boolean allowLiveStudioTap;
        final JPanel cardPanel;

        final JLabel statusBadge = new JLabel("SILENT");
        final JLabel sourceLabel = new JLabel("Empty (Silent)");
        final JLabel detailLabel = new JLabel("Select a 48 kHz stereo WAV or simulated source");
        final JLabel errorLabel = new JLabel();
        final JProgressBar progressBar = new JProgressBar(0, 1000);
        final JLabel positionLabel = new JLabel("0:00.0 / 0:00.0");

        final JButton playBtn = new JButton("▶ Play");
        final JButton stopBtn = new JButton("■ Stop");
        final JButton restartBtn = new JButton("|<");
        final JToggleButton loopToggle = new JToggleButton("Loop", true);

        final JLabel trimValueLabel = new JLabel("0.0 dB");
        final JSlider trimSlider = new JSlider(-480, 120, 0);
        final JLabel effectiveSendLabel = new JLabel(" ");
        final JLabel rmsValueLabel = new JLabel("-∞ dB");
        final JLabel peakValueLabel = new JLabel("-∞ dB");
        final JButton muteBtn = new JButton("MUTE");
        final StereoMeterCanvas meterCanvas = new StereoMeterCanvas(165);

        boolean syncingControls = false;
        String errorMessage = null;
        String lastPaintSig = "";

        StripWidgets(StripId strip, Color accent, boolean allowLiveStudioTap) {
            this.strip = strip;
            this.accent = accent;
            this.allowLiveStudioTap = allowLiveStudioTap;
            this.cardPanel = createCardPanel(new BorderLayout(0, 9));
            this.cardPanel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(10, 12, 10, 12)
            ));

            installWavDropHandler(this.cardPanel);

            // 1. Header
            JPanel header = new JPanel(new BorderLayout());
            header.setOpaque(false);
            JPanel titles = new JPanel(new GridLayout(2, 1));
            titles.setOpaque(false);
            JLabel title = new JLabel(strip.title().toUpperCase(Locale.ROOT));
            title.setFont(FONT_TITLE);
            title.setForeground(accent);
            JLabel sub = new JLabel(strip.subtitle());
            sub.setFont(FONT_SUB);
            sub.setForeground(TEXT_MUTED);
            titles.add(title);
            titles.add(sub);
            header.add(titles, BorderLayout.WEST);

            statusBadge.setFont(FONT_MONO_SMALL);
            statusBadge.setOpaque(true);
            statusBadge.setBorder(BorderFactory.createEmptyBorder(2, 7, 2, 7));
            JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
            badgeWrap.setOpaque(false);
            badgeWrap.add(statusBadge);
            header.add(badgeWrap, BorderLayout.EAST);

            // 2. Source card + transport
            JPanel upperBox = new JPanel();
            upperBox.setOpaque(false);
            upperBox.setLayout(new BoxLayout(upperBox, BoxLayout.Y_AXIS));

            JPanel sourceCard = new JPanel();
            sourceCard.setBackground(BG_INSET);
            sourceCard.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(8, 9, 8, 9)
            ));
            sourceCard.setLayout(new BoxLayout(sourceCard, BoxLayout.Y_AXIS));

            sourceLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            sourceLabel.setForeground(TEXT_PRIMARY);
            sourceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            detailLabel.setFont(FONT_MONO_SMALL);
            detailLabel.setForeground(TEXT_MUTED);
            detailLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            errorLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
            errorLabel.setForeground(new Color(255, 120, 120));
            errorLabel.setVisible(false);
            errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            progressBar.setForeground(accent);
            progressBar.setBackground(new Color(38, 42, 52));
            progressBar.setPreferredSize(new Dimension(100, 5));
            progressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 5));
            progressBar.setAlignmentX(Component.LEFT_ALIGNMENT);

            JPanel posRow = new JPanel(new BorderLayout());
            posRow.setOpaque(false);
            posRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            positionLabel.setFont(FONT_MONO_SMALL);
            positionLabel.setForeground(TEXT_MUTED);
            JLabel dropHint = new JLabel("Drop 48k WAV");
            dropHint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 9));
            dropHint.setForeground(new Color(115, 122, 138));
            posRow.add(positionLabel, BorderLayout.WEST);
            posRow.add(dropHint, BorderLayout.EAST);

            JPanel pickerRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            pickerRow.setOpaque(false);
            pickerRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            JButton wavBtn = new JButton("WAV…");
            wavBtn.addActionListener(e -> openWavFileChooser(strip));
            JButton sourcesMenuBtn = new JButton("Sources ▾");
            sourcesMenuBtn.addActionListener(e -> showSourcesPopup(sourcesMenuBtn));
            pickerRow.add(wavBtn);
            pickerRow.add(sourcesMenuBtn);

            sourceCard.add(sourceLabel);
            sourceCard.add(Box.createVerticalStrut(2));
            sourceCard.add(detailLabel);
            sourceCard.add(errorLabel);
            sourceCard.add(Box.createVerticalStrut(5));
            sourceCard.add(progressBar);
            sourceCard.add(Box.createVerticalStrut(3));
            sourceCard.add(posRow);
            sourceCard.add(Box.createVerticalStrut(6));
            sourceCard.add(pickerRow);

            JPanel transportRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
            transportRow.setOpaque(false);
            transportRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            playBtn.addActionListener(e -> {
                engine.play(strip);
                refreshTelemetryUi();
            });
            stopBtn.addActionListener(e -> {
                engine.stop(strip, true);
                refreshTelemetryUi();
            });
            restartBtn.setToolTipText("Restart strip from sample 0 without disturbing the other strip");
            restartBtn.addActionListener(e -> {
                engine.restart(strip, true);
                refreshTelemetryUi();
            });
            loopToggle.addActionListener(e -> engine.setLooping(loopToggle.isSelected(), strip));
            transportRow.add(playBtn);
            transportRow.add(stopBtn);
            transportRow.add(restartBtn);
            transportRow.add(loopToggle);

            sourceCard.setAlignmentX(Component.LEFT_ALIGNMENT);
            upperBox.add(sourceCard);
            upperBox.add(Box.createVerticalStrut(4));
            upperBox.add(transportRow);

            // 3. Lower Fader + Meter section
            JPanel lowerBody = new JPanel(new BorderLayout(10, 0));
            lowerBody.setOpaque(false);

            JPanel faderCol = new JPanel();
            faderCol.setOpaque(false);
            faderCol.setLayout(new BoxLayout(faderCol, BoxLayout.Y_AXIS));

            JPanel trimTop = new JPanel(new BorderLayout());
            trimTop.setOpaque(false);
            JLabel trimTitle = new JLabel("TRIM");
            trimTitle.setFont(FONT_MONO_SMALL);
            trimTitle.setForeground(TEXT_MUTED);
            trimValueLabel.setFont(FONT_MONO_BOLD);
            trimValueLabel.setForeground(TEXT_PRIMARY);
            trimValueLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            trimValueLabel.setToolTipText("Click to reset strip trim to 0.0 dB");
            trimValueLabel.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    setTrimDbFromUi(0.0);
                }
            });
            trimTop.add(trimTitle, BorderLayout.WEST);
            trimTop.add(trimValueLabel, BorderLayout.EAST);
            faderCol.add(trimTop);

            trimSlider.setOpaque(false);
            trimSlider.addChangeListener(e -> {
                if (!syncingControls) {
                    double db = trimSlider.getValue() / 10.0;
                    trimValueLabel.setText(AudioConstants.formatTrimDb(db));
                    engine.setStripTrimDb(db, strip);
                }
            });
            faderCol.add(trimSlider);

            JPanel quickTrims = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            quickTrims.setOpaque(false);
            for (int presetDb : new int[]{-12, -6, 0, 6}) {
                JButton b = new JButton(presetDb == 0 ? "0" : String.format(Locale.ROOT, "%+d", presetDb));
                b.setFont(FONT_MONO_SMALL);
                b.setMargin(new Insets(1, 5, 1, 5));
                b.addActionListener(e -> setTrimDbFromUi(presetDb));
                quickTrims.add(b);
            }
            faderCol.add(quickTrims);

            if (allowLiveStudioTap) {
                effectiveSendLabel.setFont(FONT_MONO_SMALL);
                effectiveSendLabel.setForeground(ACCENT_GUIDE);
                JPanel effRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 2));
                effRow.setOpaque(false);
                effRow.add(effectiveSendLabel);
                faderCol.add(effRow);
            }

            faderCol.add(Box.createVerticalGlue());

            JPanel readouts = new JPanel(new GridLayout(2, 2, 6, 3));
            readouts.setBackground(BG_INSET);
            readouts.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
            addReadoutRow(readouts, "RMS", rmsValueLabel);
            addReadoutRow(readouts, "PEAK", peakValueLabel);
            faderCol.add(readouts);
            faderCol.add(Box.createVerticalStrut(8));

            muteBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            muteBtn.setForeground(Color.WHITE);
            muteBtn.setBackground(new Color(52, 56, 68));
            muteBtn.setOpaque(true);
            muteBtn.setFocusPainted(false);
            muteBtn.addActionListener(e -> {
                StripTelemetry cur = strip == StripId.GUITAR
                        ? engine.latestTelemetry().guitar()
                        : engine.latestTelemetry().guide();
                engine.setStripMuted(!cur.muted(), strip);
                refreshTelemetryUi();
            });
            JPanel muteWrap = new JPanel(new BorderLayout());
            muteWrap.setOpaque(false);
            muteWrap.add(muteBtn, BorderLayout.CENTER);
            faderCol.add(muteWrap);

            lowerBody.add(faderCol, BorderLayout.CENTER);
            lowerBody.add(meterCanvas, BorderLayout.EAST);

            JPanel contentStack = new JPanel(new BorderLayout(0, 8));
            contentStack.setOpaque(false);
            contentStack.add(upperBox, BorderLayout.NORTH);
            contentStack.add(lowerBody, BorderLayout.CENTER);

            this.cardPanel.add(header, BorderLayout.NORTH);
            this.cardPanel.add(contentStack, BorderLayout.CENTER);
        }

        void setLoadedMetadata(String label, String detail, String err) {
            sourceLabel.setText(label);
            detailLabel.setText(detail);
            errorMessage = err;
            if (err != null && !err.isBlank()) {
                errorLabel.setText(err);
                errorLabel.setVisible(true);
            } else {
                errorLabel.setText("");
                errorLabel.setVisible(false);
            }
        }

        void setTrimDbFromUi(double db) {
            double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
            syncingControls = true;
            try {
                trimSlider.setValue((int) Math.round(clamped * 10.0));
                trimValueLabel.setText(AudioConstants.formatTrimDb(clamped));
            } finally {
                syncingControls = false;
            }
            engine.setStripTrimDb(clamped, strip);
        }

        private void showSourcesPopup(JComponent anchor) {
            JPopupMenu menu = new JPopupMenu();
            if (allowLiveStudioTap) {
                JMenuItem liveTap = new JMenuItem("★ Live Studio Guide (Groove Lab / Real Loops Tap)");
                liveTap.addActionListener(e -> activateLiveStudioGuideTap());
                menu.add(liveTap);
                menu.addSeparator();
            }
            if (!discoveredFixtures.isEmpty()) {
                for (Path wav : discoveredFixtures) {
                    JMenuItem item = new JMenuItem("WAV · " + wav.getFileName());
                    item.addActionListener(e -> loadWav(wav, strip, false));
                    menu.add(item);
                }
                menu.addSeparator();
            }
            for (SimulatedAudioSources.Kind kind : SimulatedAudioSources.Kind.values()) {
                JMenuItem simItem = new JMenuItem(kind.displayName());
                simItem.addActionListener(e -> loadSimulatedSource(kind, strip, false));
                menu.add(simItem);
            }
            menu.addSeparator();
            JMenuItem clear = new JMenuItem("Clear Source (Silent)");
            clear.addActionListener(e -> clearStripSource(strip));
            menu.add(clear);
            menu.show(anchor, 0, anchor.getHeight());
        }

        private void installWavDropHandler(JComponent target) {
            target.setTransferHandler(new TransferHandler() {
                @Override
                public boolean canImport(TransferSupport support) {
                    return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
                }

                @Override
                @SuppressWarnings("unchecked")
                public boolean importData(TransferSupport support) {
                    if (!canImport(support)) {
                        return false;
                    }
                    try {
                        List<File> files = (List<File>) support.getTransferable()
                                .getTransferData(DataFlavor.javaFileListFlavor);
                        if (files != null && !files.isEmpty()) {
                            loadWav(files.get(0).toPath(), strip, false);
                            return true;
                        }
                    } catch (Exception ignored) {
                    }
                    return false;
                }
            });
        }

        void applyTelemetry(StripTelemetry t, Double spaceOffsetDb) {
            boolean hasSource = t.liveStreamMode() || t.frameCount() > 0;
            playBtn.setEnabled(hasSource);
            stopBtn.setEnabled(hasSource);
            restartBtn.setEnabled(hasSource && !t.liveStreamMode());
            loopToggle.setEnabled(!t.liveStreamMode());

            if (errorMessage != null) {
                setBadge(statusBadge, "INVALID FILE", COLOR_RED);
            } else if (t.muted()) {
                setBadge(statusBadge, "MUTED", COLOR_RED);
            } else if (t.liveStreamMode() && t.playing()) {
                setBadge(statusBadge, "LIVE TAP", COLOR_GREEN);
            } else if (t.playing()) {
                setBadge(statusBadge, "PLAYING", COLOR_GREEN);
            } else if (hasSource) {
                setBadge(statusBadge, "READY", TEXT_MUTED);
            } else {
                setBadge(statusBadge, "SILENT", TEXT_MUTED);
            }

            if (t.liveStreamMode()) {
                int fillPermille = Math.clamp((t.liveRingAvailableFrames() * 1000) / 4096, 0, 1000);
                progressBar.setValue(fillPermille);
                positionLabel.setText("Live buffer: " + t.liveRingAvailableFrames() + " fr");
            } else if (t.frameCount() > 0) {
                int permille = Math.clamp((int) Math.round(1000.0 * t.playheadFrame() / (double) t.frameCount()), 0, 1000);
                progressBar.setValue(permille);
                positionLabel.setText(formatPosition(t.playheadFrame(), t.frameCount()));
            } else {
                progressBar.setValue(0);
                positionLabel.setText("0:00.0 / 0:00.0");
            }

            if (allowLiveStudioTap && spaceOffsetDb != null) {
                String eff = t.muted()
                        ? "Effective Send: MUTED"
                        : ("Effective Send: " + AudioConstants.formatTrimDb(t.trimDb() + spaceOffsetDb));
                if (!eff.equals(effectiveSendLabel.getText())) {
                    effectiveSendLabel.setText(eff);
                }
            }

            String rmsTxt = AudioConstants.formatDb(t.ballisticMeter().combinedRmsDb());
            String peakTxt = AudioConstants.formatDb(t.ballisticMeter().maxPeakDb());
            if (!rmsTxt.equals(rmsValueLabel.getText())) {
                rmsValueLabel.setText(rmsTxt);
            }
            if (!peakTxt.equals(peakValueLabel.getText())) {
                peakValueLabel.setText(peakTxt);
                peakValueLabel.setForeground(t.ballisticMeter().maxPeakDb() >= 0.0 ? COLOR_RED : TEXT_PRIMARY);
            }

            String wantMuteText = t.muted() ? "MUTED" : "MUTE";
            if (!wantMuteText.equals(muteBtn.getText())) {
                muteBtn.setText(wantMuteText);
                muteBtn.setBackground(t.muted() ? COLOR_RED : new Color(52, 56, 68));
            }

            meterCanvas.updateReading(t.ballisticMeter(), false, false);
        }
    }

    // --------------------------------------------------------- Dirty-Rect Vertical Stereo Meter Canvas

    private static final class StereoMeterCanvas extends JComponent {
        private static final double MIN_DB = -60.0;
        private static final double MAX_DB = 6.0;

        private final int barHeight;
        private StereoMeterReading reading = StereoMeterReading.SILENT;
        private boolean overloadL = false;
        private boolean overloadR = false;
        private int lastPaintKey = Integer.MIN_VALUE;

        StereoMeterCanvas(int barHeight) {
            this.barHeight = barHeight;
            setOpaque(false);
            Dimension d = new Dimension(66, barHeight + 30);
            setPreferredSize(d);
            setMinimumSize(d);
        }

        void updateReading(StereoMeterReading next, boolean ovL, boolean ovR) {
            int qRmsL = quantizePixel(next.rmsLeftDb());
            int qRmsR = quantizePixel(next.rmsRightDb());
            int qPkL = quantizePixel(next.peakLeftDb());
            int qPkR = quantizePixel(next.peakRightDb());
            int key = (((((qRmsL * 31 + qRmsR) * 31 + qPkL) * 31 + qPkR) * 4)
                    + (ovL ? 2 : 0) + (ovR ? 1 : 0));

            this.reading = next;
            this.overloadL = ovL;
            this.overloadR = ovR;
            if (key != lastPaintKey) {
                lastPaintKey = key;
                repaint();
            }
        }

        private int quantizePixel(double db) {
            return Math.round(normalized(db) * barHeight);
        }

        private static float normalized(double db) {
            if (!Double.isFinite(db)) {
                return 0.0f;
            }
            double c = Math.clamp(db, MIN_DB, MAX_DB);
            return (float) ((c - MIN_DB) / (MAX_DB - MIN_DB));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int topY = 14;
                int h = Math.max(80, getHeight() - 30);

                // Scale ticks
                g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
                drawTickLabel(g2, "+6", 6.0, topY, h, TEXT_MUTED);
                drawTickLabel(g2, " 0", 0.0, topY, h, COLOR_RED);
                drawTickLabel(g2, "-6", -6.0, topY, h, COLOR_AMBER);
                drawTickLabel(g2, "-18", -18.0, topY, h, TEXT_MUTED);
                drawTickLabel(g2, "-36", -36.0, topY, h, TEXT_MUTED);
                drawTickLabel(g2, "-60", -60.0, topY, h, TEXT_MUTED);

                drawBar(g2, 26, topY, 14, h, "L",
                        reading.rmsLeftDb(), reading.peakLeftDb(),
                        overloadL || reading.peakLeftDb() >= 0.0);
                drawBar(g2, 45, topY, 14, h, "R",
                        reading.rmsRightDb(), reading.peakRightDb(),
                        overloadR || reading.peakRightDb() >= 0.0);
            } finally {
                g2.dispose();
            }
        }

        private static void drawTickLabel(Graphics2D g2, String txt, double db, int topY, int h, Color color) {
            int y = topY + h - Math.round(normalized(db) * h);
            g2.setColor(color);
            g2.drawString(txt, 0, Math.clamp(y + 3, topY + 7, topY + h));
        }

        private static void drawBar(
                Graphics2D g2, int x, int topY, int w, int h, String label,
                double rmsDb, double peakDb, boolean overloaded
        ) {
            g2.setColor(overloaded ? COLOR_RED : new Color(64, 68, 80));
            g2.fillOval(x + 3, 2, 8, 8);

            g2.setColor(new Color(12, 13, 17));
            g2.fillRoundRect(x, topY, w, h, 4, 4);

            int rmsPx = Math.round(normalized(rmsDb) * h);
            if (rmsPx > 0) {
                GradientPaint gp = new GradientPaint(
                        x, topY + h, COLOR_GREEN,
                        x, topY, COLOR_RED);
                g2.setPaint(gp);
                g2.fillRoundRect(x + 1, topY + h - rmsPx, w - 2, rmsPx, 3, 3);
            }

            if (peakDb > MIN_DB + 0.5) {
                int pkY = topY + h - Math.round(normalized(peakDb) * h);
                g2.setColor(peakDb >= 0.0 ? COLOR_RED : Color.WHITE);
                g2.setStroke(new BasicStroke(2.0f));
                int clampedY = Math.clamp(pkY, topY + 1, topY + h - 1);
                g2.drawLine(x, clampedY, x + w, clampedY);
            }

            // 0 dBFS clip line & -6 dBFS headroom line
            int zeroY = topY + h - Math.round(normalized(0.0) * h);
            g2.setColor(new Color(231, 76, 60, 185));
            g2.setStroke(new BasicStroke(1.0f));
            g2.drawLine(x, zeroY, x + w, zeroY);

            int headroomY = topY + h - Math.round(normalized(-6.0) * h);
            g2.setColor(new Color(243, 156, 18, 170));
            g2.drawLine(x, headroomY, x + w, headroomY);

            g2.setColor(TEXT_MUTED);
            g2.setFont(FONT_MONO_SMALL);
            g2.drawString(label, x + 4, topY + h + 13);
        }
    }

    // --------------------------------------------------------- Telemetry & Helpers

    private void applyMasterTelemetry(MixerTelemetrySnapshot snap) {
        StereoMeterReading m = snap.masterBallisticMeter();

        if (snap.isOverloadLatched()) {
            String ch = (snap.overloadLeftLatched() && snap.overloadRightLatched())
                    ? "L+R" : (snap.overloadLeftLatched() ? "L" : "R");
            String txt = "OVERLOAD LATCHED (" + ch + ") · Peak "
                    + AudioConstants.formatDb(snap.maxLatchedPeakDb()) + " · Click to Reset";
            if (!txt.equals(overloadLatchBtn.getText())) {
                overloadLatchBtn.setText(txt);
                overloadLatchBtn.setBackground(COLOR_RED);
                overloadLatchBtn.setForeground(Color.WHITE);
            }
        } else {
            double margin = Math.min(60.0, snap.headroomMarginDb());
            String txt = String.format(Locale.ROOT, "HEADROOM OK · Margin %.1f dB below 0 dBFS", margin);
            if (!txt.equals(overloadLatchBtn.getText())) {
                overloadLatchBtn.setText(txt);
                overloadLatchBtn.setBackground(BG_INSET);
                overloadLatchBtn.setForeground(COLOR_GREEN);
            }
        }

        updateDbLabel(masterLeftPeakLabel, m.peakLeftDb());
        updateDbLabel(masterRightPeakLabel, m.peakRightDb());
        updateDbLabel(masterSumRmsLabel, m.combinedRmsDb());

        String muteText = snap.masterMuted() ? "MASTER MUTED (CLICK TO UNMUTE)" : "MASTER MUTE";
        if (!muteText.equals(masterMuteBtn.getText())) {
            masterMuteBtn.setText(muteText);
            masterMuteBtn.setBackground(snap.masterMuted() ? COLOR_RED : new Color(92, 30, 36));
        }

        masterMeterCanvas.updateReading(m, snap.overloadLeftLatched(), snap.overloadRightLatched());
    }

    private void applyGiveMeSpaceTelemetry(MixerTelemetrySnapshot snap) {
        double curOff = snap.giveMeSpaceCurrentOffsetDb();
        double targetOff = snap.giveMeSpaceTargetOffsetDb();
        String offStr = AudioConstants.formatTrimDb(curOff);
        if (!offStr.equals(giveMeSpaceOffsetReadout.getText())) {
            giveMeSpaceOffsetReadout.setText(offStr);
            giveMeSpaceOffsetReadout.setForeground(Math.abs(curOff) > 0.05 ? ACCENT_GUIDE : TEXT_PRIMARY);
        }

        int permille = targetOff < -0.01
                ? Math.clamp((int) Math.round(1000.0 * (curOff / targetOff)), 0, 1000)
                : 0;
        if (giveMeSpaceBar.getValue() != permille) {
            giveMeSpaceBar.setValue(permille);
        }

        String note = snap.guide().muted()
                ? "Guide is MUTED (stays silent during gesture)"
                : ("Saved Guide fader (" + AudioConstants.formatTrimDb(snap.guide().trimDb()) + ") stays intact");
        if (!note.equals(giveMeSpaceSavedNote.getText())) {
            giveMeSpaceSavedNote.setText(note);
        }
    }

    private void updateGiveMeSpaceButtonVisual() {
        boolean held = isGiveMeSpaceHeld();
        giveMeSpaceTitleLabel.setText(held ? "GIVING SPACE (HOLDING)" : "HOLD · GIVE ME SPACE");
        giveMeSpaceHoldSurface.setBackground(held ? new Color(112, 64, 210) : new Color(45, 42, 64));
        giveMeSpaceHoldSurface.repaint();
    }

    private void setMasterTrimFromUi(double db) {
        double clamped = Math.clamp(db, AudioConstants.MIN_TRIM_DB, AudioConstants.MAX_TRIM_DB);
        syncingMasterControls = true;
        try {
            masterTrimSlider.setValue((int) Math.round(clamped * 10.0));
            masterTrimValueLabel.setText(AudioConstants.formatTrimDb(clamped));
        } finally {
            syncingMasterControls = false;
        }
        engine.setMasterTrimDb(clamped);
    }

    private void rebuildDeviceCombo() {
        syncingDeviceCombo = true;
        try {
            DefaultComboBoxModel<DeviceChoice> model = new DefaultComboBoxModel<>();
            DeviceChoice offlineChoice = new DeviceChoice(null, "Offline Preview (No Hardware Out)");
            model.addElement(offlineChoice);

            String currentSelectedId = outputSession.selectedDeviceId();
            DeviceChoice selectedChoice = offlineChoice;

            for (AudioOutputDevice dev : outputSession.devices()) {
                DeviceChoice choice = new DeviceChoice(dev.id(), dev.summaryLabel());
                model.addElement(choice);
                if (Objects.equals(dev.id(), currentSelectedId)) {
                    selectedChoice = choice;
                }
            }
            deviceCombo.setModel(model);
            deviceCombo.setSelectedItem(selectedChoice);
        } finally {
            syncingDeviceCombo = false;
        }
    }

    private void syncOutputSessionUi() {
        boolean armed = outputSession.isArmed();
        boolean err = outputSession.isErrorStatus();
        armButton.setText(armed ? "● ARMED" : "○ DISARMED");
        armButton.setBackground(armed ? new Color(32, 112, 64) : new Color(50, 54, 66));
        armButton.setForeground(Color.WHITE);

        setBadge(masterModeBadge, armed ? "LIVE OUT" : "PREVIEW", armed ? COLOR_GREEN : ACCENT_GUITAR);

        AudioOutputDevice sel = outputSession.selectedDevice();
        boolean caution = sel != null && !sel.isBlackHole2ch();

        statusBannerLabel.setText(outputSession.statusMessage());
        if (err) {
            statusBannerPanel.setBackground(new Color(68, 26, 30));
        } else if (caution) {
            statusBannerPanel.setBackground(new Color(68, 48, 22));
        } else if (armed) {
            statusBannerPanel.setBackground(new Color(24, 58, 40));
        } else {
            statusBannerPanel.setBackground(new Color(28, 38, 56));
        }
    }

    private void openWavFileChooser(StripId strip) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select 48 kHz Stereo PCM WAV for " + strip.title());
        chooser.setFileFilter(new FileNameExtensionFilter("48 kHz Stereo WAV (*.wav)", "wav"));
        if (fixtureDirectory != null && Files.isDirectory(fixtureDirectory)) {
            chooser.setCurrentDirectory(fixtureDirectory.toFile());
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
            loadWav(chooser.getSelectedFile().toPath(), strip, false);
        }
    }

    private boolean dispatchSpacebarHoldEvent(KeyEvent e) {
        if (closed || !isShowing() || e.getKeyCode() != KeyEvent.VK_SPACE) {
            return false;
        }
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focusOwner instanceof JTextComponent) {
            return false;
        }
        if (e.getID() == KeyEvent.KEY_PRESSED) {
            if (!spaceKeyHeld) {
                setGiveMeSpaceKeyHeld(true);
            }
            return true;
        } else if (e.getID() == KeyEvent.KEY_RELEASED) {
            if (spaceKeyHeld) {
                setGiveMeSpaceKeyHeld(false);
            }
            return true;
        }
        return false;
    }

    private void attachWindowFocusWatcher() {
        Window win = SwingUtilities.getWindowAncestor(this);
        if (win == attachedWindow) {
            return;
        }
        if (attachedWindow != null) {
            attachedWindow.removeWindowFocusListener(windowFocusListener);
        }
        attachedWindow = win;
        if (attachedWindow != null) {
            attachedWindow.addWindowFocusListener(windowFocusListener);
        }
    }

    private static List<Path> discoverWavFixtures(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        List<Path> out = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".wav"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(out::add);
        } catch (Exception ignored) {
        }
        return List.copyOf(out);
    }

    private static JPanel createCardPanel(java.awt.LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setBackground(BG_CARD);
        return p;
    }

    private static JLabel createBadgeLabel(String text, Color bg, Color fg) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_MONO_SMALL);
        l.setOpaque(true);
        l.setBackground(bg);
        l.setForeground(fg);
        l.setBorder(BorderFactory.createEmptyBorder(2, 7, 2, 7));
        return l;
    }

    private static void setBadge(JLabel badge, String text, Color color) {
        if (!text.equals(badge.getText())) {
            badge.setText(text);
        }
        badge.setForeground(color);
        badge.setBackground(new Color(color.getRed(), color.getGreen(), color.getBlue(), 42));
    }

    private static void addReadoutRow(JPanel grid, String title, JLabel valLabel) {
        JLabel k = new JLabel(title);
        k.setFont(FONT_MONO_SMALL);
        k.setForeground(TEXT_MUTED);
        valLabel.setFont(FONT_MONO_BOLD);
        valLabel.setForeground(TEXT_PRIMARY);
        valLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        grid.add(k);
        grid.add(valLabel);
    }

    private static void updateDbLabel(JLabel lbl, double db) {
        String txt = AudioConstants.formatDb(db);
        if (!txt.equals(lbl.getText())) {
            lbl.setText(txt);
            lbl.setForeground(db >= 0.0 ? COLOR_RED : (db >= -3.0 ? COLOR_AMBER : TEXT_PRIMARY));
        }
    }

    private static String formatPosition(int frame, int totalFrames) {
        double cur = frame / AudioConstants.SAMPLE_RATE_DOUBLE;
        double tot = totalFrames / AudioConstants.SAMPLE_RATE_DOUBLE;
        return formatTime(cur) + " / " + formatTime(tot);
    }

    private static String formatTime(double seconds) {
        int mins = (int) (seconds / 60.0);
        double rem = seconds - mins * 60.0;
        return String.format(Locale.ROOT, "%d:%04.1f", mins, rem);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        uiRefreshTimer.stop();
        handleFocusLost();
        if (liveStudioGuideActive) {
            deactivateLiveStudioGuideTap();
        }
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keyDispatcher);
        if (attachedWindow != null) {
            attachedWindow.removeWindowFocusListener(windowFocusListener);
            attachedWindow = null;
        }
        outputSession.close();
    }

    /** Offline stub backend for {@code --fake-all}, screenshots, and unit tests. */
    private static final class OfflineStubBackend implements AudioOutputBackend {
        private static final List<AudioOutputDevice> SIM_DEVICES = List.of(
                new AudioOutputDevice("BlackHole2ch_SIM", "BlackHole2ch_SIM", "BlackHole 2ch", 0, 2, 48_000.0, true)
        );
        private boolean running = false;
        private String activeId = null;

        @Override
        public List<AudioOutputDevice> availableOutputDevices() {
            return SIM_DEVICES;
        }

        @Override
        public void startOutput(String deviceId, MixEngine engine, Consumer<String> onUnexpectedDisconnect) {
            this.running = true;
            this.activeId = deviceId;
        }

        @Override
        public void stopOutput() {
            this.running = false;
            this.activeId = null;
        }

        @Override
        public boolean isRunningHardwareOutput() {
            return running;
        }

        @Override
        public String activeDeviceId() {
            return activeId;
        }
    }
}
