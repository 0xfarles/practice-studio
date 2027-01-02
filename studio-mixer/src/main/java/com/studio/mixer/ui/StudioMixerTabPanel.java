package com.studio.mixer.ui;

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
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import com.studio.mixer.BusId;
import com.studio.mixer.GiveMeSpaceTarget;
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
import com.studio.mixer.ffm.MonitorOutputSessionController;
import com.studio.mixer.ffm.OutputSessionController;
import com.studio.mixer.ffm.PortAudioFfmBackend;

/**
 * Milestone 4 Multi-Bus Practice Studio Mixer ({@code Studio Mixer}, {@code ⌘7}).
 *
 * <p>Exposes 4 independent 48 kHz float32 instrument buses ({@code Guitar}, {@code Pad}, {@code Drums},
 * {@code Real Loops}) with separate Model Send vs. Room Monitor Send controls, live unclipped float32
 * Groove Lab Pad/Kit &amp; Real Loops taps, single-owner Room Monitor handoff, pre-protection Master
 * overload latch, and targetable <i>Give me space</i> defaulting to {@link GiveMeSpaceTarget#DRUMS_ONLY}.
 */
public final class StudioMixerTabPanel extends JPanel implements AutoCloseable {

    private static final Color BG_ROOT = new Color(20, 22, 27);
    private static final Color BG_CARD = new Color(30, 33, 41);
    private static final Color BG_INSET = new Color(18, 20, 25);
    private static final Color BORDER_SUBTLE = new Color(56, 61, 74);

    private static final Color ACCENT_GUITAR = new Color(56, 171, 250);
    private static final Color ACCENT_PAD = new Color(162, 122, 252);
    private static final Color ACCENT_DRUMS = new Color(45, 212, 191);
    private static final Color ACCENT_LOOPS = new Color(245, 158, 11);
    private static final Color ACCENT_MASTER = new Color(250, 194, 61);

    private static final Color COLOR_GREEN = new Color(46, 204, 113);
    private static final Color COLOR_AMBER = new Color(243, 156, 18);
    private static final Color COLOR_RED = new Color(231, 76, 60);
    private static final Color TEXT_PRIMARY = new Color(238, 240, 245);
    private static final Color TEXT_MUTED = new Color(154, 160, 175);

    private static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    private static final Font FONT_SUB = new Font(Font.SANS_SERIF, Font.PLAIN, 10);
    private static final Font FONT_MONO_BOLD = new Font(Font.MONOSPACED, Font.BOLD, 11);
    private static final Font FONT_MONO_SMALL = new Font(Font.MONOSPACED, Font.BOLD, 10);

    // Stable automation identifiers read by Studio Drive. They are plain client properties, so this
    // module needs no dependency on it. An ID is a contract: it is never display text, and a control
    // without one cannot be operated by automation (arming, device selection, file dialogs, presets).
    private static final String DRIVE_ID = "studio.drive.id";
    private static final String DRIVE_ROLE = "studio.drive.role";
    private static final String DRIVE_UNIT = "studio.drive.unit";
    private static final String DRIVE_SCALE = "studio.drive.scale";

    private static void driveId(JComponent component, String id) {
        component.putClientProperty(DRIVE_ID, id);
    }

    /** Tags a slider whose integer steps are {@code scale} of {@code unit} apart. */
    private static void driveNumeric(JComponent component, String id, String unit, double scale) {
        component.putClientProperty(DRIVE_ID, id);
        component.putClientProperty(DRIVE_UNIT, unit);
        component.putClientProperty(DRIVE_SCALE, scale);
    }

    private record DeviceChoice(String deviceId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final MixEngine engine;
    private final OutputSessionController outputSession;
    private final MonitorOutputSessionController monitorSession;

    private final LivePcmStreamRing livePadRing;
    private final LivePcmStreamRing liveDrumsRing;
    private final LivePcmStreamRing liveRealLoopsRing;
    private final Consumer<Boolean> liveTapActiveListener;
    private final Runnable onModelOutputStateListener;

    private final Path fixtureDirectory;
    private final List<Path> discoveredFixtures;

    private final Map<BusId, BusWidgets> busWidgets = new EnumMap<>(BusId.class);
    private final Map<BusId, Boolean> busLiveTapFlags = new EnumMap<>(BusId.class);

    // Model Send routing controls
    private final JComboBox<DeviceChoice> deviceCombo = new JComboBox<>();
    private boolean syncingDeviceCombo = false;
    private final JButton refreshDevsBtn = new JButton("↻");
    private final JButton armButton = new JButton("○ DISARMED");
    private final JLabel statusBannerLabel = new JLabel();
    private final JPanel statusBannerPanel = new JPanel(new BorderLayout(10, 0));

    // Room Monitor routing controls
    private final JComboBox<DeviceChoice> monitorDeviceCombo = new JComboBox<>();
    private boolean syncingMonitorCombo = false;
    private final JButton armMonitorButton = new JButton("Mon: Studio");
    private final JToggleButton muteMonitorMasterButton = new JToggleButton("Mute Mon");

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
    private final StereoMeterCanvas masterMeterCanvas = new StereoMeterCanvas(190);

    // Give Me Space controls
    private final JPanel giveMeSpaceHoldSurface = new JPanel(new BorderLayout(8, 0));
    private final JLabel giveMeSpaceTitleLabel = new JLabel("HOLD · GIVE ME SPACE");
    private final JComboBox<GiveMeSpaceTarget> giveMeSpaceTargetCombo = new JComboBox<>(
            new GiveMeSpaceTarget[]{
                    GiveMeSpaceTarget.DRUMS_ONLY,
                    GiveMeSpaceTarget.ALL_BACKING,
                    GiveMeSpaceTarget.PAD_ONLY
            }
    );
    private boolean syncingTargetCombo = false;
    private boolean syncingSpaceSliders = false;
    private final JLabel giveMeSpaceOffsetReadout = new JLabel("0.0 dB");
    private final JProgressBar giveMeSpaceBar = new JProgressBar(0, 1000);
    private final JLabel giveMeSpaceSavedNote = new JLabel("Model Send only · Room Monitor & saved faders stay intact");
    private final JSlider spaceOffsetSlider = new JSlider(-240, 0, -120);
    private final JLabel spaceOffsetValueLabel = new JLabel("-12.0 dB");
    private final JSlider spaceAttackSlider = new JSlider(50, 2500, 500);
    private final JLabel spaceAttackValueLabel = new JLabel("500 ms");
    private final JSlider spaceReleaseSlider = new JSlider(100, 4000, 1000);
    private final JLabel spaceReleaseValueLabel = new JLabel("1.00 s");

    private boolean automatedHold;
    private volatile boolean manualHoldDelivery;
    private boolean buttonHeld = false;
    private boolean spaceKeyHeld = false;

    private final Timer uiRefreshTimer;
    private final boolean offlineSimulation;
    private boolean isolatedWindow;
    private final KeyEventDispatcher keyDispatcher;
    private final WindowFocusListener windowFocusListener;
    private Window attachedWindow;
    private boolean closed = false;

    /** Backwards-compatible single-ring constructor used by existing tests. */
    public StudioMixerTabPanel(
            Path walkFixtureDirectory,
            LivePcmStreamRing livePadRing,
            Consumer<Boolean> liveGuideTapToggle,
            boolean fakeAudioMode
    ) {
        this(
                new MixEngine(),
                fakeAudioMode ? new OfflineStubBackend() : new PortAudioFfmBackend(),
                fakeAudioMode ? new OfflineStubBackend() : new PortAudioFfmBackend(),
                walkFixtureDirectory,
                livePadRing,
                new LivePcmStreamRing(),
                new LivePcmStreamRing(),
                liveGuideTapToggle,
                null,
                null,
                !fakeAudioMode
        );
    }

    /** Full Milestone 4 constructor wiring Pad/Drums/RealLoops float taps and single-owner Room Monitor handoff. */
    public StudioMixerTabPanel(
            Path walkFixtureDirectory,
            LivePcmStreamRing livePadRing,
            LivePcmStreamRing liveDrumsRing,
            LivePcmStreamRing liveRealLoopsRing,
            Consumer<Boolean> liveTapActiveListener,
            Consumer<Boolean> onMonitorOwnerActiveChanged,
            Runnable onModelOutputStateListener,
            boolean fakeAudioMode
    ) {
        this(
                new MixEngine(),
                fakeAudioMode ? new OfflineStubBackend() : new PortAudioFfmBackend(),
                fakeAudioMode ? new OfflineStubBackend() : new PortAudioFfmBackend(),
                walkFixtureDirectory,
                livePadRing,
                liveDrumsRing,
                liveRealLoopsRing,
                liveTapActiveListener,
                onMonitorOwnerActiveChanged,
                onModelOutputStateListener,
                !fakeAudioMode
        );
    }

    public StudioMixerTabPanel(
            MixEngine engine,
            AudioOutputBackend modelBackend,
            AudioOutputBackend monitorBackend,
            Path walkFixtureDirectory,
            LivePcmStreamRing livePadRing,
            LivePcmStreamRing liveDrumsRing,
            LivePcmStreamRing liveRealLoopsRing,
            Consumer<Boolean> liveTapActiveListener,
            Consumer<Boolean> onMonitorOwnerActiveChanged,
            Runnable onModelOutputStateListener,
            boolean enableLiveTimers
    ) {
        super(new BorderLayout(8, 8));
        this.engine = Objects.requireNonNull(engine, "engine");
        this.offlineSimulation = !enableLiveTimers && modelBackend instanceof OfflineStubBackend
                && monitorBackend instanceof OfflineStubBackend;
        this.outputSession = new OutputSessionController(engine, modelBackend, enableLiveTimers);
        this.monitorSession = new MonitorOutputSessionController(
                engine,
                monitorBackend,
                outputSession::isArmed,
                outputSession::selectedDeviceId,
                () -> {
                    AudioOutputDevice d = outputSession.selectedDevice();
                    return d != null ? d.name() : null;
                },
                onMonitorOwnerActiveChanged
        );
        this.outputSession.setExternalClockActiveSupplier(this.monitorSession::isArmed);

        this.livePadRing = livePadRing != null ? livePadRing : new LivePcmStreamRing();
        this.liveDrumsRing = liveDrumsRing != null ? liveDrumsRing : new LivePcmStreamRing();
        this.liveRealLoopsRing = liveRealLoopsRing != null ? liveRealLoopsRing : new LivePcmStreamRing();
        this.liveTapActiveListener = liveTapActiveListener;
        this.onModelOutputStateListener = onModelOutputStateListener;
        this.fixtureDirectory = walkFixtureDirectory;
        this.discoveredFixtures = discoverWavFixtures(walkFixtureDirectory);

        for (BusId b : BusId.values()) {
            busLiveTapFlags.put(b, false);
        }

        setBackground(BG_ROOT);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        busWidgets.put(BusId.GUITAR, new BusWidgets(BusId.GUITAR, ACCENT_GUITAR, null));
        busWidgets.put(BusId.PAD, new BusWidgets(BusId.PAD, ACCENT_PAD, "★ Live Groove Lab Pad Tap"));
        busWidgets.put(BusId.DRUMS, new BusWidgets(BusId.DRUMS, ACCENT_DRUMS, "★ Live Groove Lab Kit Tap"));
        busWidgets.put(BusId.REAL_LOOPS, new BusWidgets(BusId.REAL_LOOPS, ACCENT_LOOPS, "★ Live Real Loops Stem Tap"));

        JPanel topStack = new JPanel(new BorderLayout(0, 6));
        topStack.setOpaque(false);
        topStack.add(buildHeaderRoutingBar(), BorderLayout.NORTH);
        topStack.add(buildStatusAndMonitorBar(), BorderLayout.SOUTH);
        add(topStack, BorderLayout.NORTH);

        JPanel centerConsole = new JPanel(new GridBagLayout());
        centerConsole.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        BusId[] order = {BusId.GUITAR, BusId.PAD, BusId.DRUMS, BusId.REAL_LOOPS};
        for (int i = 0; i < order.length; i++) {
            gbc.gridx = i;
            gbc.weightx = 0.195;
            gbc.insets = new Insets(0, 0, 0, 8);
            centerConsole.add(busWidgets.get(order[i]).cardPanel, gbc);
        }

        gbc.gridx = 4;
        gbc.weightx = 0.22;
        gbc.insets = new Insets(0, 0, 0, 0);
        centerConsole.add(buildMasterColumn(), gbc);

        add(centerConsole, BorderLayout.CENTER);
        add(buildGiveMeSpaceBar(), BorderLayout.SOUTH);

        this.outputSession.setOnStateChange(() -> SwingUtilities.invokeLater(() -> {
            syncOutputSessionUi();
            if (this.onModelOutputStateListener != null) {
                this.onModelOutputStateListener.run();
            }
        }));
        this.monitorSession.setOnStateChange(() -> SwingUtilities.invokeLater(this::syncOutputSessionUi));

        rebuildDeviceCombos();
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
        try {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keyDispatcher);
        } catch (RuntimeException | Error failure) {
            try {
                close();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public MixEngine engine() {
        return engine;
    }

    public OutputSessionController outputSession() {
        return outputSession;
    }

    public MonitorOutputSessionController monitorSession() {
        return monitorSession;
    }

    public LivePcmStreamRing livePadRing() {
        return livePadRing;
    }

    public LivePcmStreamRing liveDrumsRing() {
        return liveDrumsRing;
    }

    public LivePcmStreamRing liveRealLoopsRing() {
        return liveRealLoopsRing;
    }

    /** Backwards-compatible alias for {@link #livePadRing()}. */
    public LivePcmStreamRing liveStudioGuideRing() {
        return livePadRing;
    }

    public String armedModelDeviceName() {
        if (!outputSession.isArmed()) {
            return null;
        }
        AudioOutputDevice dev = outputSession.selectedDevice();
        return dev != null ? dev.name() : null;
    }

    public boolean isAnyLiveStudioTapActive() {
        for (Boolean active : busLiveTapFlags.values()) {
            if (Boolean.TRUE.equals(active)) {
                return true;
            }
        }
        return false;
    }

    /** Backwards-compatible alias checking if any live Studio tap is active. */
    public boolean isLiveStudioGuideActive() {
        return isAnyLiveStudioTapActive();
    }

    public boolean isBusLiveTapActive(BusId bus) {
        return Boolean.TRUE.equals(busLiveTapFlags.get(bus));
    }

    public String stripErrorMessage(StripId strip) {
        return busErrorMessage(strip.toBusId());
    }

    public String busErrorMessage(BusId bus) {
        return busWidgets.get(bus).errorMessage;
    }

    public String stripSourceLabel(StripId strip) {
        return busSourceLabel(strip.toBusId());
    }

    public String busSourceLabel(BusId bus) {
        return busWidgets.get(bus).sourceLabel.getText();
    }

    /** Receives raw float32 stem chunks directly from {@code WavSectionLooperEngine.FloatStemTap}. */
    public void onStudioFloatStemChunk(
            boolean grooveLabLiveBed,
            float[] padOrLoopInterleaved,
            float[] drumsInterleaved,
            int frameCount,
            double beat,
            double bpm
    ) {
        engine.updateMusicalClock(beat, bpm, true);
        if (grooveLabLiveBed) {
            if (isBusLiveTapActive(BusId.PAD) && padOrLoopInterleaved != null) {
                livePadRing.writeInterleaved(padOrLoopInterleaved, 0, frameCount);
            }
            if (isBusLiveTapActive(BusId.DRUMS) && drumsInterleaved != null) {
                liveDrumsRing.writeInterleaved(drumsInterleaved, 0, frameCount);
            }
        } else {
            if (isBusLiveTapActive(BusId.REAL_LOOPS) && padOrLoopInterleaved != null) {
                liveRealLoopsRing.writeInterleaved(padOrLoopInterleaved, 0, frameCount);
            }
        }
    }

    // --------------------------------------------------------- Source Loading & Live Taps

    public void loadWav(Path path, StripId strip, boolean autoPlay) {
        loadWav(path, strip.toBusId(), autoPlay);
    }

    public void loadWav(Path path, BusId bus, boolean autoPlay) {
        deactivateBusLiveTap(bus);
        BusWidgets w = busWidgets.get(bus);
        try {
            StereoPcmBuffer buf = WavFileLoader.load(path);
            engine.setSource(buf, bus, true);
            if (autoPlay) {
                engine.play(bus);
            }
            w.setLoadedMetadata(
                    path.getFileName().toString(),
                    String.format(Locale.ROOT, "48k · 2 ch · %.1f s", buf.durationSeconds()),
                    null
            );
        } catch (WavLoadException ex) {
            engine.clearSource(bus);
            String fileName = path == null ? "<missing>" : path.getFileName().toString();
            w.setLoadedMetadata("Invalid / Missing WAV", fileName, ex.getMessage());
        }
        refreshTelemetryUi();
    }

    public void loadSimulatedSource(SimulatedAudioSources.Kind kind, StripId strip, boolean autoPlay) {
        loadSimulatedSource(kind, strip.toBusId(), autoPlay);
    }

    public void loadSimulatedSource(SimulatedAudioSources.Kind kind, BusId bus, boolean autoPlay) {
        deactivateBusLiveTap(bus);
        StereoPcmBuffer buf = SimulatedAudioSources.makeBuffer(kind);
        engine.setSource(buf, bus, true);
        if (autoPlay) {
            engine.play(bus);
        }
        busWidgets.get(bus).setLoadedMetadata(
                kind.displayName(),
                String.format(Locale.ROOT, "48k Sim · %.1f s loop", buf.durationSeconds()),
                null
        );
        refreshTelemetryUi();
    }

    /** Activates the live float32 tap on a specific backing bus ({@code PAD}, {@code DRUMS}, or {@code REAL_LOOPS}). */
    public void activateBusLiveTap(BusId bus) {
        LivePcmStreamRing ring = switch (bus) {
            case PAD -> livePadRing;
            case DRUMS -> liveDrumsRing;
            case REAL_LOOPS -> liveRealLoopsRing;
            case GUITAR -> null;
        };
        if (ring == null) {
            return;
        }
        ring.clear();
        busLiveTapFlags.put(bus, true);
        notifyLiveTapState();

        engine.setLiveStreamSource(ring, bus);
        engine.play(bus);

        String label = switch (bus) {
            case PAD -> "Live Groove Lab Pad";
            case DRUMS -> "Live Groove Lab Kit";
            case REAL_LOOPS -> "Live Real Loops Stem";
            case GUITAR -> "Empty";
        };
        busWidgets.get(bus).setLoadedMetadata(label, "48.0 kHz Float32 Tap", null);
        refreshTelemetryUi();
    }

    /** Activates live Studio taps across all three backing buses ({@code PAD}, {@code DRUMS}, {@code REAL_LOOPS}). */
    public void activateAllLiveBackingTaps() {
        activateBusLiveTap(BusId.PAD);
        activateBusLiveTap(BusId.DRUMS);
        activateBusLiveTap(BusId.REAL_LOOPS);
    }

    /** Backwards-compatible alias activating all backing taps so both Groove Lab and Real Loops route cleanly. */
    public void activateLiveStudioGuideTap() {
        activateAllLiveBackingTaps();
    }

    private void deactivateBusLiveTap(BusId bus) {
        if (Boolean.TRUE.equals(busLiveTapFlags.put(bus, false))) {
            notifyLiveTapState();
        }
    }

    private void notifyLiveTapState() {
        if (liveTapActiveListener != null) {
            liveTapActiveListener.accept(isAnyLiveStudioTapActive());
        }
    }

    public void clearStripSource(StripId strip) {
        clearBusSource(strip.toBusId());
    }

    public void clearBusSource(BusId bus) {
        deactivateBusLiveTap(bus);
        engine.clearSource(bus);
        busWidgets.get(bus).setLoadedMetadata("Empty (Silent)", "48 kHz WAV / Sim / Tap", null);
        refreshTelemetryUi();
    }

    public void loadWalkStandInPair(boolean autoPlay) {
        if (fixtureDirectory != null) {
            Path half = fixtureDirectory.resolve("half.wav");
            Path pad = fixtureDirectory.resolve("pad.wav");
            Path step = fixtureDirectory.resolve("step.wav");
            if (Files.isRegularFile(half) && Files.isRegularFile(pad)) {
                loadWav(half, BusId.GUITAR, autoPlay);
                loadWav(pad, BusId.PAD, autoPlay);
                if (Files.isRegularFile(step)) {
                    loadWav(step, BusId.DRUMS, autoPlay);
                } else {
                    loadSimulatedSource(SimulatedAudioSources.Kind.DRUM_BACKBEAT, BusId.DRUMS, autoPlay);
                }
                return;
            }
        }
        loadSimulatedPair(autoPlay);
    }

    public void loadSimulatedPair(boolean autoPlay) {
        loadSimulatedSource(SimulatedAudioSources.Kind.GUITAR_ARPEGGIO, BusId.GUITAR, autoPlay);
        loadSimulatedSource(SimulatedAudioSources.Kind.GUIDE_HARMONIC_PAD, BusId.PAD, autoPlay);
        loadSimulatedSource(SimulatedAudioSources.Kind.DRUM_BACKBEAT, BusId.DRUMS, autoPlay);
    }

    public void setGiveMeSpaceTarget(GiveMeSpaceTarget target) {
        Objects.requireNonNull(target, "target");
        syncingTargetCombo = true;
        try {
            giveMeSpaceTargetCombo.setSelectedItem(target);
        } finally {
            syncingTargetCombo = false;
        }
        submitOfflineCommand(() -> engine.setGiveMeSpaceTarget(target));
        refreshTelemetryUi();
    }

    public void setGiveMeSpaceButtonHeld(boolean held) {
        setGiveMeSpaceButtonHeld(held, false);
    }

    private void setGiveMeSpaceButtonHeld(boolean held, boolean automated) {
        if ((automated ? automatedHold : buttonHeld) == held) return;
        boolean aggregate = held || spaceKeyHeld || (automated ? buttonHeld : automatedHold);
        if (manualHoldDelivery) submitOfflineHold(aggregate);
        if (automated) {
            automatedHold = held;
        } else {
            buttonHeld = held;
        }
        if (!manualHoldDelivery) engine.setGiveMeSpaceHeld(isGiveMeSpaceHeld());
        updateGiveMeSpaceButtonVisual();
    }

    public void setGiveMeSpaceKeyHeld(boolean held) {
        if (this.spaceKeyHeld == held) {
            return;
        }
        if (manualHoldDelivery) submitOfflineHold(held || buttonHeld || automatedHold);
        this.spaceKeyHeld = held;
        if (!manualHoldDelivery) engine.setGiveMeSpaceHeld(isGiveMeSpaceHeld());
        updateGiveMeSpaceButtonVisual();
    }

    public boolean isGiveMeSpaceHeld() {
        return buttonHeld || spaceKeyHeld || automatedHold;
    }

    public boolean isAutomatedHoldActive() {
        return automatedHold;
    }

    public void releaseAutomatedHold() {
        if (manualHoldDelivery && !automatedHold) {
            submitOfflineHold(isGiveMeSpaceHeld());
        } else {
            setGiveMeSpaceButtonHeld(false, true);
        }
    }

    private void onHoldEvent(MouseEvent event, boolean held) {
        boolean automated = giveMeSpaceHoldSurface.getClientProperty("studio.drive.mouseEvent") == event;
        setGiveMeSpaceButtonHeld(held, automated);
    }

    /** Opt in only for a manually clocked simulator. Ordinary fake and live panels are unchanged. */
    public void enableManualHoldDelivery() {
        if (!isOfflineSimulation()) throw new IllegalStateException("Offline simulation required");
        manualHoldDelivery = true;
    }

    /** Read the actual latch after the entire listener stack, including other input. */
    public boolean confirmOfflineHold() {
        checkManualClock();
        return engine.synchronizeOfflineHold() == isGiveMeSpaceHeld();
    }

    private void checkManualClock() {
        if (!manualHoldDelivery || !SwingUtilities.isEventDispatchThread() || !offlineSimulation
                || outputSession.isArmed() || monitorSession.isArmed()) {
            throw new IllegalStateException("Expected exclusive offline mixer on Swing");
        }
    }

    private void submitOfflineCommand(Runnable enqueue) {
        if (!manualHoldDelivery) {
            enqueue.run();
            return;
        }
        checkManualClock();
        long droppedBefore = engine.droppedCommandCount();
        engine.drainOfflineCommands();
        enqueue.run();
        engine.drainOfflineCommands();
        if (engine.droppedCommandCount() != droppedBefore) {
            throw new IllegalStateException("Offline mixer rejected queued command");
        }
    }

    private void submitOfflineHold(boolean aggregate) {
        checkManualClock();
        // Swing is the sole writer and consumer here. Empty the queue immediately BEFORE
        // the single enqueue, with no callbacks in between. Commit input flags only after
        // submission. The new edge belongs to the next block, including on release.
        engine.synchronizeOfflineHold();
        engine.setGiveMeSpaceHeld(aggregate);
        if (engine.synchronizeOfflineHold() != aggregate) {
            throw new IllegalStateException("Offline mixer rejected hold transition");
        }
    }

    public void handleFocusLost() {
        if (manualHoldDelivery) submitOfflineHold(false);
        if (isGiveMeSpaceHeld()) {
            automatedHold = false;
            buttonHeld = false;
            spaceKeyHeld = false;
            updateGiveMeSpaceButtonVisual();
        }
        if (!manualHoldDelivery) engine.handleFocusLost();
    }

    public boolean isOfflineSimulation() {
        return offlineSimulation && !closed;
    }

    /** An isolated offline window allows no file imports, device changes or output arming. */
    public void restrictToSimulation() {
        if (!isOfflineSimulation()) throw new IllegalStateException("Offline simulation required");
        isolatedWindow = true;
        deviceCombo.setEnabled(false);
        monitorDeviceCombo.setEnabled(false);
        refreshDevsBtn.setEnabled(false);
        armButton.setEnabled(false);
        armMonitorButton.setEnabled(false);
        for (BusWidgets widgets : busWidgets.values()) {
            widgets.wavBtn.setEnabled(false);
            widgets.cardPanel.setTransferHandler(null);
        }
    }

    /** Synchronize controls which normally only write their value to the engine. */
    public void resetSimulationControls() {
        if (!isOfflineSimulation() || isGiveMeSpaceHeld()) {
            throw new IllegalStateException("The simulated mixer must be idle");
        }
        masterTrimSlider.setValue(0);
        spaceOffsetSlider.setValue(-120);
        spaceAttackSlider.setValue(500);
        spaceReleaseSlider.setValue(1000);
        for (BusWidgets widgets : busWidgets.values()) {
            widgets.trimSlider.setValue(0);
            widgets.monitorTrimSlider.setValue(0);
            widgets.loopToggle.setSelected(true);
        }
    }

    public void refreshTelemetryUi() {
        engine.flushPendingCommands();
        MixerTelemetrySnapshot snap = engine.latestTelemetry();
        for (BusId bus : BusId.values()) {
            busWidgets.get(bus).applyTelemetry(snap.bus(bus), snap.giveMeSpaceCurrentOffsetDb());
        }
        applyMasterTelemetry(snap);
        applyGiveMeSpaceTelemetry(snap);
    }

    // --------------------------------------------------------- UI Construction

    private JPanel buildHeaderRoutingBar() {
        JPanel bar = createCardPanel(new BorderLayout(10, 0));
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(7, 10, 7, 10)
        ));

        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleRow.setOpaque(false);
        JLabel title = new JLabel("STUDIO MIXER");
        title.setFont(FONT_TITLE);
        title.setForeground(TEXT_PRIMARY);
        JLabel pill = createBadgeLabel("4-BUS 48 kHz FLOAT32 · FFM", new Color(60, 68, 84), TEXT_PRIMARY);
        titleRow.add(title);
        titleRow.add(pill);

        JLabel subtitle = new JLabel("Guitar + Pad + Drums + Real Loops → Model Master → BlackHole 2ch → Hello A2A");
        subtitle.setFont(FONT_SUB);
        subtitle.setForeground(TEXT_MUTED);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleBox.add(titleRow);
        titleBox.add(Box.createVerticalStrut(2));
        titleBox.add(subtitle);

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        rightControls.setOpaque(false);

        JButton tapStudioBtn = new JButton("★ Tap Live Studio");
        tapStudioBtn.setToolTipText("Route Groove Lab (Pad + Kit) and Real Loops directly into Pad, Drums, and Real Loops buses");
        tapStudioBtn.addActionListener(e -> activateAllLiveBackingTaps());
        rightControls.add(tapStudioBtn);

        if (!discoveredFixtures.isEmpty()) {
            JButton walkBtn = new JButton("Walk WAVs");
            walkBtn.setToolTipText("Load half.wav (Guitar), pad.wav (Pad), and step.wav (Drums)");
            walkBtn.addActionListener(e -> loadWalkStandInPair(false));
            rightControls.add(walkBtn);
        }

        JButton simBtn = new JButton("Sim Ensemble");
        simBtn.setToolTipText("Load 48 kHz simulated Guitar riff, Chord Pad, and Drum Backbeat");
        simBtn.addActionListener(e -> loadSimulatedPair(false));
        rightControls.add(simBtn);

        JButton playAllBtn = new JButton("▶ All");
        playAllBtn.addActionListener(e -> {
            submitOfflineCommand(() -> {
                for (BusId b : BusId.values()) {
                    engine.play(b);
                }
            });
            refreshTelemetryUi();
        });
        rightControls.add(playAllBtn);

        JButton stopAllBtn = new JButton("■ All");
        stopAllBtn.addActionListener(e -> {
            submitOfflineCommand(() -> {
                for (BusId b : BusId.values()) {
                    engine.stop(b, true);
                }
            });
            refreshTelemetryUi();
        });
        rightControls.add(stopAllBtn);

        deviceCombo.setPreferredSize(new Dimension(220, 26));
        deviceCombo.addActionListener(e -> {
            if (syncingDeviceCombo) {
                return;
            }
            DeviceChoice chosen = (DeviceChoice) deviceCombo.getSelectedItem();
            outputSession.selectDevice(chosen == null ? null : chosen.deviceId());
            syncOutputSessionUi();
        });
        rightControls.add(deviceCombo);

        refreshDevsBtn.setMargin(new Insets(2, 6, 2, 6));
        refreshDevsBtn.setToolTipText("Refresh CoreAudio / PortAudio output devices (read-only)");
        refreshDevsBtn.addActionListener(e -> {
            outputSession.refreshDevices();
            monitorSession.refreshDevices();
            rebuildDeviceCombos();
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

    private JPanel buildStatusAndMonitorBar() {
        statusBannerPanel.setBackground(new Color(28, 38, 56));
        statusBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(62, 110, 180), 1, true),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)
        ));

        statusBannerLabel.setFont(FONT_SUB);
        statusBannerLabel.setForeground(TEXT_PRIMARY);
        statusBannerPanel.add(statusBannerLabel, BorderLayout.CENTER);

        JPanel rightGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightGroup.setOpaque(false);

        JLabel monLbl = new JLabel("Room Mon:");
        monLbl.setFont(FONT_MONO_SMALL);
        monLbl.setForeground(TEXT_MUTED);
        rightGroup.add(monLbl);

        monitorDeviceCombo.setPreferredSize(new Dimension(185, 24));
        monitorDeviceCombo.addActionListener(e -> {
            if (syncingMonitorCombo) {
                return;
            }
            DeviceChoice chosen = (DeviceChoice) monitorDeviceCombo.getSelectedItem();
            monitorSession.selectDevice(chosen == null ? null : chosen.deviceId());
            syncOutputSessionUi();
        });
        rightGroup.add(monitorDeviceCombo);

        armMonitorButton.setFont(FONT_MONO_SMALL);
        armMonitorButton.setMargin(new Insets(2, 7, 2, 7));
        armMonitorButton.setToolTipText("Arm independent Room Monitor (Studio's existing monitor stays active until armed)");
        armMonitorButton.addActionListener(e -> {
            if (monitorSession.isArmed()) {
                monitorSession.disarm();
            } else {
                monitorSession.armMonitor();
            }
            syncOutputSessionUi();
        });
        rightGroup.add(armMonitorButton);

        muteMonitorMasterButton.setFont(FONT_MONO_SMALL);
        muteMonitorMasterButton.setMargin(new Insets(2, 7, 2, 7));
        muteMonitorMasterButton.addActionListener(e -> {
            submitOfflineCommand(() -> engine.setMonitorMasterMuted(muteMonitorMasterButton.isSelected()));
            refreshTelemetryUi();
        });
        rightGroup.add(muteMonitorMasterButton);

        JButton presetsBtn = new JButton("Presets ▾");
        presetsBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        presetsBtn.setMargin(new Insets(2, 7, 2, 7));
        presetsBtn.addActionListener(e -> {
            JPopupMenu menu = new JPopupMenu();
            JMenuItem unity = new JMenuItem("Unity Reference (All Buses 0 dB · Master 0 dB)");
            unity.addActionListener(ev -> applyBalancePreset(0.0, 0.0, 0.0, 0.0, 0.0));
            JMenuItem safe = new JMenuItem("Headroom Safe (All Buses -3 dB · Master 0 dB)");
            safe.addActionListener(ev -> applyBalancePreset(-3.0, -3.0, -3.0, -3.0, 0.0));
            JMenuItem gtr6 = new JMenuItem("Hypothesis +6 dB Guitar Over Backing (Guitar -3 dB · Pad/Drums/Loops -9 dB)");
            gtr6.addActionListener(ev -> applyBalancePreset(-3.0, -9.0, -9.0, -9.0, 0.0));
            menu.add(unity);
            menu.add(safe);
            menu.add(gtr6);
            menu.show(presetsBtn, 0, presetsBtn.getHeight());
        });
        rightGroup.add(presetsBtn);

        statusBannerPanel.add(rightGroup, BorderLayout.EAST);
        return statusBannerPanel;
    }

    private void applyBalancePreset(double gtrDb, double padDb, double drmDb, double loopDb, double mstDb) {
        busWidgets.get(BusId.GUITAR).setTrimDbFromUi(gtrDb);
        busWidgets.get(BusId.PAD).setTrimDbFromUi(padDb);
        busWidgets.get(BusId.DRUMS).setTrimDbFromUi(drmDb);
        busWidgets.get(BusId.REAL_LOOPS).setTrimDbFromUi(loopDb);
        setMasterTrimFromUi(mstDb);
        refreshTelemetryUi();
    }

    private JPanel buildMasterColumn() {
        JPanel card = createCardPanel(new BorderLayout(0, 8));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(9, 10, 9, 10)
        ));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel titles = new JPanel(new GridLayout(2, 1));
        titles.setOpaque(false);
        JLabel title = new JLabel("MODEL MASTER");
        title.setFont(FONT_TITLE);
        title.setForeground(ACCENT_MASTER);
        JLabel sub = new JLabel("Float32 Sum → BlackHole 2ch");
        sub.setFont(FONT_SUB);
        sub.setForeground(TEXT_MUTED);
        titles.add(title);
        titles.add(sub);
        header.add(titles, BorderLayout.WEST);

        masterModeBadge.setFont(FONT_MONO_SMALL);
        masterModeBadge.setOpaque(true);
        masterModeBadge.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
        badgeWrap.setOpaque(false);
        badgeWrap.add(masterModeBadge);
        header.add(badgeWrap, BorderLayout.EAST);

        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setOpaque(false);

        overloadLatchBtn.setHorizontalAlignment(SwingConstants.LEFT);
        overloadLatchBtn.setFont(FONT_MONO_SMALL);
        overloadLatchBtn.setFocusPainted(false);
        overloadLatchBtn.setToolTipText("Pre-clamp overload latch (>= 0 dBFS) · Click to reset");
        overloadLatchBtn.addActionListener(e -> {
            submitOfflineCommand(engine::clearOverloadLatch);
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
        masterTrimValueLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                setMasterTrimFromUi(0.0);
            }
        });
        trimHeader.add(trimTitle, BorderLayout.WEST);
        trimHeader.add(masterTrimValueLabel, BorderLayout.EAST);
        controlsCol.add(trimHeader);
        controlsCol.add(Box.createVerticalStrut(3));

        masterTrimSlider.setOpaque(false);
        masterTrimSlider.addChangeListener(e -> {
            if (!syncingMasterControls) {
                double db = masterTrimSlider.getValue() / 10.0;
                masterTrimValueLabel.setText(AudioConstants.formatTrimDb(db));
                submitOfflineCommand(() -> engine.setMasterTrimDb(db));
            }
        });
        controlsCol.add(masterTrimSlider);

        JPanel quickRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 2));
        quickRow.setOpaque(false);
        for (int presetDb : new int[]{-12, -6, -3, 0}) {
            JButton b = new JButton(presetDb == 0 ? "0" : String.format(Locale.ROOT, "%+d", presetDb));
            b.setFont(FONT_MONO_SMALL);
            b.setMargin(new Insets(1, 4, 1, 4));
            b.addActionListener(e -> setMasterTrimFromUi(presetDb));
            quickRow.add(b);
        }
        controlsCol.add(quickRow);
        controlsCol.add(Box.createVerticalStrut(6));

        JPanel readouts = new JPanel(new GridLayout(3, 2, 4, 3));
        readouts.setBackground(BG_INSET);
        readouts.setBorder(BorderFactory.createEmptyBorder(6, 7, 6, 7));
        addReadoutRow(readouts, "L PEAK", masterLeftPeakLabel);
        addReadoutRow(readouts, "R PEAK", masterRightPeakLabel);
        addReadoutRow(readouts, "SUM RMS", masterSumRmsLabel);
        controlsCol.add(readouts);
        controlsCol.add(Box.createVerticalGlue());
        controlsCol.add(Box.createVerticalStrut(8));

        driveId(masterMuteBtn, "mixer.master.model.mute");
        masterMuteBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        masterMuteBtn.setForeground(Color.WHITE);
        masterMuteBtn.setBackground(new Color(92, 30, 36));
        masterMuteBtn.setOpaque(true);
        masterMuteBtn.setFocusPainted(false);
        masterMuteBtn.setPreferredSize(new Dimension(160, 50));
        masterMuteBtn.addActionListener(e -> {
            boolean nextMuted = !engine.latestTelemetry().masterMuted();
            submitOfflineCommand(() -> engine.setMasterMuted(nextMuted));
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
        JPanel bar = createCardPanel(new BorderLayout(12, 0));
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));

        driveId(giveMeSpaceHoldSurface, "mixer.space.hold");
        giveMeSpaceHoldSurface.putClientProperty(DRIVE_ROLE, "hold");
        driveId(giveMeSpaceTitleLabel, "mixer.space.status");
        driveId(giveMeSpaceTargetCombo, "mixer.space.target");
        driveId(giveMeSpaceOffsetReadout, "mixer.space.readout");
        driveId(giveMeSpaceSavedNote, "mixer.space.note");
        driveNumeric(spaceOffsetSlider, "mixer.space.depth", "dB", 0.1);
        driveNumeric(spaceAttackSlider, "mixer.space.attack", "ms", 1.0);
        driveNumeric(spaceReleaseSlider, "mixer.space.release", "ms", 1.0);

        giveMeSpaceHoldSurface.setPreferredSize(new Dimension(265, 50));
        giveMeSpaceHoldSurface.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        giveMeSpaceHoldSurface.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ACCENT_DRUMS, 1, true),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)
        ));

        JPanel holdTextCol = new JPanel(new GridLayout(2, 1));
        holdTextCol.setOpaque(false);
        giveMeSpaceTitleLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        giveMeSpaceTitleLabel.setForeground(Color.WHITE);
        JLabel holdHint = new JLabel("Hold mouse or Spacebar · Smooth release");
        holdHint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        holdHint.setForeground(new Color(215, 242, 238));
        holdTextCol.add(giveMeSpaceTitleLabel);
        holdTextCol.add(holdHint);
        giveMeSpaceHoldSurface.add(holdTextCol, BorderLayout.CENTER);

        giveMeSpaceHoldSurface.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    onHoldEvent(e, true);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    onHoldEvent(e, false);
                }
            }
        });
        updateGiveMeSpaceButtonVisual();

        // Target selector + live offset progress bar
        JPanel centerCol = new JPanel(new BorderLayout(10, 0));
        centerCol.setOpaque(false);

        JPanel targetBox = new JPanel(new BorderLayout(0, 3));
        targetBox.setOpaque(false);
        JLabel tgtLbl = new JLabel("Space Target (Model Only)");
        tgtLbl.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        tgtLbl.setForeground(TEXT_MUTED);
        giveMeSpaceTargetCombo.setSelectedItem(GiveMeSpaceTarget.DRUMS_ONLY);
        giveMeSpaceTargetCombo.setPreferredSize(new Dimension(140, 26));
        giveMeSpaceTargetCombo.addActionListener(e -> {
            if (!syncingTargetCombo) {
                GiveMeSpaceTarget t = (GiveMeSpaceTarget) giveMeSpaceTargetCombo.getSelectedItem();
                if (t != null) {
                    submitOfflineCommand(() -> engine.setGiveMeSpaceTarget(t));
                    refreshTelemetryUi();
                }
            }
        });
        targetBox.add(tgtLbl, BorderLayout.NORTH);
        targetBox.add(giveMeSpaceTargetCombo, BorderLayout.CENTER);
        centerCol.add(targetBox, BorderLayout.WEST);

        JPanel telemetryCol = new JPanel(new BorderLayout(0, 4));
        telemetryCol.setOpaque(false);
        JPanel offsetTop = new JPanel(new BorderLayout());
        offsetTop.setOpaque(false);
        JLabel offLbl = new JLabel("Model Duck Offset");
        offLbl.setFont(FONT_SUB);
        offLbl.setForeground(TEXT_MUTED);
        giveMeSpaceOffsetReadout.setFont(FONT_MONO_BOLD);
        giveMeSpaceOffsetReadout.setForeground(TEXT_PRIMARY);
        offsetTop.add(offLbl, BorderLayout.WEST);
        offsetTop.add(giveMeSpaceOffsetReadout, BorderLayout.EAST);

        giveMeSpaceBar.setForeground(ACCENT_DRUMS);
        giveMeSpaceBar.setBackground(BG_INSET);
        giveMeSpaceBar.setPreferredSize(new Dimension(160, 10));

        giveMeSpaceSavedNote.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        giveMeSpaceSavedNote.setForeground(TEXT_MUTED);

        telemetryCol.add(offsetTop, BorderLayout.NORTH);
        telemetryCol.add(giveMeSpaceBar, BorderLayout.CENTER);
        telemetryCol.add(giveMeSpaceSavedNote, BorderLayout.SOUTH);
        centerCol.add(telemetryCol, BorderLayout.CENTER);

        JPanel paramsRow = new JPanel(new GridLayout(1, 3, 10, 0));
        paramsRow.setOpaque(false);
        paramsRow.setPreferredSize(new Dimension(380, 48));

        spaceOffsetSlider.addChangeListener(e -> {
            if (!syncingSpaceSliders) {
                double db = spaceOffsetSlider.getValue() / 10.0;
                spaceOffsetValueLabel.setText(String.format(Locale.ROOT, "%.1f dB", db));
                submitOfflineCommand(() -> engine.configureGiveMeSpace(db, null, null));
            }
        });
        spaceAttackSlider.addChangeListener(e -> {
            if (!syncingSpaceSliders) {
                int ms = spaceAttackSlider.getValue();
                spaceAttackValueLabel.setText(ms + " ms");
                submitOfflineCommand(() -> engine.configureGiveMeSpace(null, ms / 1000.0, null));
            }
        });
        spaceReleaseSlider.addChangeListener(e -> {
            if (!syncingSpaceSliders) {
                double sec = spaceReleaseSlider.getValue() / 1000.0;
                spaceReleaseValueLabel.setText(String.format(Locale.ROOT, "%.2f s", sec));
                submitOfflineCommand(() -> engine.configureGiveMeSpace(null, null, sec));
            }
        });

        paramsRow.add(buildMiniSliderCol("Offset", spaceOffsetValueLabel, spaceOffsetSlider));
        paramsRow.add(buildMiniSliderCol("Ease Down", spaceAttackValueLabel, spaceAttackSlider));
        paramsRow.add(buildMiniSliderCol("Release", spaceReleaseValueLabel, spaceReleaseSlider));

        bar.add(giveMeSpaceHoldSurface, BorderLayout.WEST);
        bar.add(centerCol, BorderLayout.CENTER);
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

    // --------------------------------------------------------- Per-Bus Console Strip

    private final class BusWidgets {
        final BusId bus;
        final Color accent;
        final String liveTapMenuLabel;
        final JPanel cardPanel;

        final JLabel spaceTargetBadge = new JLabel("SPACE");
        final JLabel statusBadge = new JLabel("SILENT");
        final JLabel sourceLabel = new JLabel("Empty (Silent)");
        final JLabel detailLabel = new JLabel("48 kHz WAV / Sim / Tap");
        final JLabel errorLabel = new JLabel();
        final JProgressBar progressBar = new JProgressBar(0, 1000);
        final JLabel positionLabel = new JLabel("0:00.0 / 0:00.0");

        final JButton wavBtn = new JButton("WAV…");
        final JButton playBtn = new JButton("▶");
        final JButton stopBtn = new JButton("■");
        final JButton restartBtn = new JButton("|<");
        final JToggleButton loopToggle = new JToggleButton("⟳", true);

        final JLabel trimValueLabel = new JLabel("0.0 dB");
        final JSlider trimSlider = new JSlider(-480, 120, 0);
        final JLabel effectiveSendLabel = new JLabel(" ");

        final JSlider monitorTrimSlider = new JSlider(-480, 60, 0);
        final JToggleButton monitorMuteToggle;

        final JLabel rmsValueLabel = new JLabel("-∞ dB");
        final JLabel peakValueLabel = new JLabel("-∞ dB");
        final JButton muteBtn = new JButton("MUTE");
        final JButton soloBtn = new JButton("S");
        final StereoMeterCanvas meterCanvas = new StereoMeterCanvas(145);

        boolean syncingControls = false;
        String errorMessage = null;

        BusWidgets(BusId bus, Color accent, String liveTapMenuLabel) {
            this.bus = bus;
            this.accent = accent;
            this.liveTapMenuLabel = liveTapMenuLabel;
            this.monitorMuteToggle = new JToggleButton("Mon", !bus.descriptor().defaultMonitorMuted());

            String busScope = "mixer.bus." + bus.id();
            driveId(playBtn, busScope + ".transport.play");
            driveId(stopBtn, busScope + ".transport.stop");
            driveId(muteBtn, busScope + ".model.mute");
            driveId(soloBtn, busScope + ".model.solo");
            driveId(monitorMuteToggle, busScope + ".monitor.mute");

            this.cardPanel = createCardPanel(new BorderLayout(0, 7));
            this.cardPanel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(8, 9, 8, 9)
            ));
            installWavDropHandler(this.cardPanel);

            // Header
            JPanel header = new JPanel(new BorderLayout(4, 0));
            header.setOpaque(false);
            JPanel titles = new JPanel(new GridLayout(2, 1));
            titles.setOpaque(false);
            JLabel title = new JLabel(bus.title().toUpperCase(Locale.ROOT));
            title.setFont(FONT_TITLE);
            title.setForeground(accent);
            JLabel sub = new JLabel(bus.subtitle());
            sub.setFont(FONT_SUB);
            sub.setForeground(TEXT_MUTED);
            titles.add(title);
            titles.add(sub);
            header.add(titles, BorderLayout.WEST);

            JPanel badges = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
            badges.setOpaque(false);
            spaceTargetBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
            spaceTargetBadge.setOpaque(true);
            spaceTargetBadge.setBackground(new Color(45, 212, 191, 45));
            spaceTargetBadge.setForeground(ACCENT_DRUMS);
            spaceTargetBadge.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
            spaceTargetBadge.setVisible(false);

            statusBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
            statusBadge.setOpaque(true);
            statusBadge.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            badges.add(spaceTargetBadge);
            badges.add(statusBadge);
            header.add(badges, BorderLayout.EAST);

            // Source Card + Transport
            JPanel upperBox = new JPanel();
            upperBox.setOpaque(false);
            upperBox.setLayout(new BoxLayout(upperBox, BoxLayout.Y_AXIS));

            JPanel sourceCard = new JPanel();
            sourceCard.setBackground(BG_INSET);
            sourceCard.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(6, 7, 6, 7)
            ));
            sourceCard.setLayout(new BoxLayout(sourceCard, BoxLayout.Y_AXIS));

            sourceLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            sourceLabel.setForeground(TEXT_PRIMARY);
            sourceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            detailLabel.setFont(FONT_MONO_SMALL);
            detailLabel.setForeground(TEXT_MUTED);
            detailLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            errorLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
            errorLabel.setForeground(new Color(255, 120, 120));
            errorLabel.setVisible(false);
            errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            progressBar.setForeground(accent);
            progressBar.setBackground(new Color(38, 42, 52));
            progressBar.setPreferredSize(new Dimension(80, 4));
            progressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 4));
            progressBar.setAlignmentX(Component.LEFT_ALIGNMENT);

            positionLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 9));
            positionLabel.setForeground(TEXT_MUTED);
            positionLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            JPanel pickerRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            pickerRow.setOpaque(false);
            pickerRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            wavBtn.setMargin(new Insets(2, 6, 2, 6));
            wavBtn.addActionListener(e -> openWavFileChooser(bus));
            JButton sourcesMenuBtn = new JButton("Sources ▾");
            sourcesMenuBtn.setMargin(new Insets(2, 6, 2, 6));
            sourcesMenuBtn.addActionListener(e -> showSourcesPopup(sourcesMenuBtn));
            pickerRow.add(wavBtn);
            pickerRow.add(sourcesMenuBtn);

            sourceCard.add(sourceLabel);
            sourceCard.add(Box.createVerticalStrut(2));
            sourceCard.add(detailLabel);
            sourceCard.add(errorLabel);
            sourceCard.add(Box.createVerticalStrut(4));
            sourceCard.add(progressBar);
            sourceCard.add(Box.createVerticalStrut(2));
            sourceCard.add(positionLabel);
            sourceCard.add(Box.createVerticalStrut(5));
            sourceCard.add(pickerRow);

            JPanel transportRow = new JPanel(new GridLayout(1, 4, 3, 0));
            transportRow.setOpaque(false);
            transportRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            for (javax.swing.AbstractButton ab : new javax.swing.AbstractButton[]{playBtn, stopBtn, restartBtn, loopToggle}) {
                ab.setMargin(new Insets(2, 4, 2, 4));
            }
            playBtn.setToolTipText("Play bus");
            playBtn.addActionListener(e -> {
                submitOfflineCommand(() -> engine.play(bus));
                refreshTelemetryUi();
            });
            stopBtn.setToolTipText("Stop bus");
            stopBtn.addActionListener(e -> {
                submitOfflineCommand(() -> engine.stop(bus, true));
                refreshTelemetryUi();
            });
            restartBtn.setToolTipText("Restart bus from sample 0");
            restartBtn.addActionListener(e -> {
                submitOfflineCommand(() -> engine.restart(bus, true));
                refreshTelemetryUi();
            });
            loopToggle.setToolTipText("Loop bus continuously");
            loopToggle.addActionListener(e -> {
                if (!syncingControls) {
                    submitOfflineCommand(() -> engine.setLooping(loopToggle.isSelected(), bus));
                }
            });
            transportRow.add(playBtn);
            transportRow.add(stopBtn);
            transportRow.add(restartBtn);
            transportRow.add(loopToggle);

            sourceCard.setAlignmentX(Component.LEFT_ALIGNMENT);
            upperBox.add(sourceCard);
            upperBox.add(Box.createVerticalStrut(4));
            upperBox.add(transportRow);

            // Lower Fader + Monitor Send + Meter
            JPanel lowerBody = new JPanel(new BorderLayout(6, 0));
            lowerBody.setOpaque(false);

            JPanel faderCol = new JPanel();
            faderCol.setOpaque(false);
            faderCol.setLayout(new BoxLayout(faderCol, BoxLayout.Y_AXIS));

            JPanel trimTop = new JPanel(new BorderLayout());
            trimTop.setOpaque(false);
            JLabel trimTitle = new JLabel("MODEL SEND");
            trimTitle.setFont(FONT_MONO_SMALL);
            trimTitle.setForeground(TEXT_MUTED);
            trimValueLabel.setFont(FONT_MONO_BOLD);
            trimValueLabel.setForeground(TEXT_PRIMARY);
            trimValueLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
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
                    submitOfflineCommand(() -> engine.setBusTrimDb(db, bus));
                }
            });
            faderCol.add(trimSlider);

            JPanel quickTrims = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
            quickTrims.setOpaque(false);
            for (int presetDb : new int[]{-12, -6, 0, 6}) {
                JButton b = new JButton(presetDb == 0 ? "0" : String.format(Locale.ROOT, "%+d", presetDb));
                b.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
                b.setMargin(new Insets(1, 3, 1, 3));
                b.addActionListener(e -> setTrimDbFromUi(presetDb));
                quickTrims.add(b);
            }
            faderCol.add(quickTrims);

            effectiveSendLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
            effectiveSendLabel.setForeground(ACCENT_DRUMS);
            JPanel effWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 1, 1));
            effWrap.setOpaque(false);
            effWrap.add(effectiveSendLabel);
            faderCol.add(effWrap);

            // Compact Room Monitor Send row
            JPanel monRow = new JPanel(new BorderLayout(4, 0));
            monRow.setOpaque(false);
            monitorMuteToggle.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
            monitorMuteToggle.setMargin(new Insets(1, 4, 1, 4));
            monitorMuteToggle.setToolTipText(bus == BusId.GUITAR
                    ? "Room Monitor send (OFF by default on Guitar so FM9 direct monitoring is never doubled)"
                    : "Enable/mute this bus in Studio Mixer's independent Room Monitor");
            monitorMuteToggle.addActionListener(e -> {
                submitOfflineCommand(() -> engine.setBusMonitorMuted(!monitorMuteToggle.isSelected(), bus));
                refreshTelemetryUi();
            });
            monitorTrimSlider.setOpaque(false);
            monitorTrimSlider.setToolTipText("Room Monitor send trim (independent of Model Send & Give Me Space)");
            monitorTrimSlider.addChangeListener(e -> {
                if (!syncingControls) {
                    submitOfflineCommand(() -> engine.setBusMonitorTrimDb(monitorTrimSlider.getValue() / 10.0, bus));
                }
            });
            monRow.add(monitorMuteToggle, BorderLayout.WEST);
            monRow.add(monitorTrimSlider, BorderLayout.CENTER);
            faderCol.add(monRow);

            faderCol.add(Box.createVerticalGlue());

            JPanel readouts = new JPanel(new GridLayout(2, 2, 4, 2));
            readouts.setBackground(BG_INSET);
            readouts.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
            addReadoutRow(readouts, "RMS", rmsValueLabel);
            addReadoutRow(readouts, "PEAK", peakValueLabel);
            faderCol.add(readouts);
            faderCol.add(Box.createVerticalStrut(6));

            JPanel muteSoloRow = new JPanel(new BorderLayout(4, 0));
            muteSoloRow.setOpaque(false);
            muteBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            muteBtn.setForeground(Color.WHITE);
            muteBtn.setBackground(new Color(52, 56, 68));
            muteBtn.setOpaque(true);
            muteBtn.setFocusPainted(false);
            muteBtn.addActionListener(e -> {
                StripTelemetry cur = engine.latestTelemetry().bus(bus);
                submitOfflineCommand(() -> engine.setBusMuted(!cur.muted(), bus));
                refreshTelemetryUi();
            });

            soloBtn.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
            soloBtn.setForeground(Color.WHITE);
            soloBtn.setBackground(new Color(52, 56, 68));
            soloBtn.setOpaque(true);
            soloBtn.setFocusPainted(false);
            soloBtn.setMargin(new Insets(4, 8, 4, 8));
            soloBtn.setToolTipText("Solo this bus on Model Send (leaves Room Monitor untouched)");
            soloBtn.addActionListener(e -> {
                StripTelemetry cur = engine.latestTelemetry().bus(bus);
                submitOfflineCommand(() -> engine.setBusSoloed(!cur.soloed(), bus));
                refreshTelemetryUi();
            });
            muteSoloRow.add(muteBtn, BorderLayout.CENTER);
            muteSoloRow.add(soloBtn, BorderLayout.EAST);
            faderCol.add(muteSoloRow);

            lowerBody.add(faderCol, BorderLayout.CENTER);
            lowerBody.add(meterCanvas, BorderLayout.EAST);

            JPanel contentStack = new JPanel(new BorderLayout(0, 6));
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
            submitOfflineCommand(() -> engine.setBusTrimDb(clamped, bus));
        }

        private void showSourcesPopup(JComponent anchor) {
            JPopupMenu menu = new JPopupMenu();
            if (liveTapMenuLabel != null) {
                JMenuItem liveTap = new JMenuItem(liveTapMenuLabel);
                liveTap.addActionListener(e -> activateBusLiveTap(bus));
                menu.add(liveTap);
                menu.addSeparator();
            }
            if (!discoveredFixtures.isEmpty()) {
                for (Path wav : discoveredFixtures) {
                    JMenuItem item = new JMenuItem("WAV · " + wav.getFileName());
                    item.addActionListener(e -> loadWav(wav, bus, false));
                    menu.add(item);
                }
                menu.addSeparator();
            }
            for (SimulatedAudioSources.Kind kind : SimulatedAudioSources.Kind.values()) {
                JMenuItem simItem = new JMenuItem(kind.displayName());
                simItem.addActionListener(e -> loadSimulatedSource(kind, bus, false));
                menu.add(simItem);
            }
            menu.addSeparator();
            JMenuItem clear = new JMenuItem("Clear Source (Silent)");
            clear.addActionListener(e -> clearBusSource(bus));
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
                            loadWav(files.get(0).toPath(), bus, false);
                            return true;
                        }
                    } catch (Exception ignored) {
                    }
                    return false;
                }
            });
        }

        void applyTelemetry(StripTelemetry t, double spaceOffsetDb) {
            boolean hasSource = t.liveStreamMode() || t.frameCount() > 0;
            playBtn.setEnabled(hasSource);
            stopBtn.setEnabled(hasSource);
            restartBtn.setEnabled(hasSource && !t.liveStreamMode());
            loopToggle.setEnabled(!t.liveStreamMode());

            spaceTargetBadge.setVisible(t.targetedByGiveMeSpace());

            if (errorMessage != null) {
                setBadge(statusBadge, "ERROR", COLOR_RED);
            } else if (t.muted()) {
                setBadge(statusBadge, "MUTED", COLOR_RED);
            } else if (t.soloed()) {
                setBadge(statusBadge, "SOLO", ACCENT_MASTER);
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
                positionLabel.setText("Live ring: " + t.liveRingAvailableFrames() + " fr");
            } else if (t.frameCount() > 0) {
                int permille = Math.clamp((int) Math.round(1000.0 * t.playheadFrame() / (double) t.frameCount()), 0, 1000);
                progressBar.setValue(permille);
                positionLabel.setText(formatPosition(t.playheadFrame(), t.frameCount()));
            } else {
                progressBar.setValue(0);
                positionLabel.setText("0:00.0 / 0:00.0");
            }

            String effTxt = " ";
            if (t.targetedByGiveMeSpace()) {
                effTxt = t.muted()
                        ? "Send: MUTED"
                        : ("Effective: " + AudioConstants.formatTrimDb(t.trimDb() + spaceOffsetDb));
            }
            if (!effTxt.equals(effectiveSendLabel.getText())) {
                effectiveSendLabel.setText(effTxt);
            }

            boolean monOn = !t.monitorMuted();
            if (monitorMuteToggle.isSelected() != monOn) {
                monitorMuteToggle.setSelected(monOn);
            }

            if (!engine.hasPendingCommands()) {
                syncingControls = true;
                try {
                    if (!trimSlider.getValueIsAdjusting()) {
                        int wantTrim = Math.clamp((int) Math.round(t.trimDb() * 10.0),
                                trimSlider.getMinimum(), trimSlider.getMaximum());
                        if (trimSlider.getValue() != wantTrim) {
                            trimSlider.setValue(wantTrim);
                            trimValueLabel.setText(AudioConstants.formatTrimDb(wantTrim / 10.0));
                        }
                    }
                    if (!monitorTrimSlider.getValueIsAdjusting()) {
                        int wantMonTrim = Math.clamp((int) Math.round(t.monitorTrimDb() * 10.0),
                                monitorTrimSlider.getMinimum(), monitorTrimSlider.getMaximum());
                        if (monitorTrimSlider.getValue() != wantMonTrim) {
                            monitorTrimSlider.setValue(wantMonTrim);
                        }
                    }
                    if (loopToggle.isSelected() != t.looping()) {
                        loopToggle.setSelected(t.looping());
                    }
                } finally {
                    syncingControls = false;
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

            Color wantSoloBg = t.soloed() ? new Color(190, 138, 22) : new Color(52, 56, 68);
            if (!wantSoloBg.equals(soloBtn.getBackground())) {
                soloBtn.setBackground(wantSoloBg);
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
            Dimension d = new Dimension(58, barHeight + 28);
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
                int topY = 13;
                int h = Math.max(70, getHeight() - 28);

                g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 8));
                drawTickLabel(g2, "+6", 6.0, topY, h, TEXT_MUTED);
                drawTickLabel(g2, " 0", 0.0, topY, h, COLOR_RED);
                drawTickLabel(g2, "-6", -6.0, topY, h, COLOR_AMBER);
                drawTickLabel(g2, "-18", -18.0, topY, h, TEXT_MUTED);
                drawTickLabel(g2, "-36", -36.0, topY, h, TEXT_MUTED);
                drawTickLabel(g2, "-60", -60.0, topY, h, TEXT_MUTED);

                drawBar(g2, 23, topY, 13, h, "L",
                        reading.rmsLeftDb(), reading.peakLeftDb(),
                        overloadL || reading.peakLeftDb() >= 0.0);
                drawBar(g2, 40, topY, 13, h, "R",
                        reading.rmsRightDb(), reading.peakRightDb(),
                        overloadR || reading.peakRightDb() >= 0.0);
            } finally {
                g2.dispose();
            }
        }

        private static void drawTickLabel(Graphics2D g2, String txt, double db, int topY, int h, Color color) {
            int y = topY + h - Math.round(normalized(db) * h);
            g2.setColor(color);
            g2.drawString(txt, 0, Math.clamp(y + 3, topY + 6, topY + h));
        }

        private static void drawBar(
                Graphics2D g2, int x, int topY, int w, int h, String label,
                double rmsDb, double peakDb, boolean overloaded
        ) {
            g2.setColor(overloaded ? COLOR_RED : new Color(64, 68, 80));
            g2.fillOval(x + 3, 2, 7, 7);

            g2.setColor(new Color(12, 13, 17));
            g2.fillRoundRect(x, topY, w, h, 4, 4);

            int rmsPx = Math.round(normalized(rmsDb) * h);
            if (rmsPx > 0) {
                GradientPaint gp = new GradientPaint(x, topY + h, COLOR_GREEN, x, topY, COLOR_RED);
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

            int zeroY = topY + h - Math.round(normalized(0.0) * h);
            g2.setColor(new Color(231, 76, 60, 185));
            g2.setStroke(new BasicStroke(1.0f));
            g2.drawLine(x, zeroY, x + w, zeroY);

            int headroomY = topY + h - Math.round(normalized(-6.0) * h);
            g2.setColor(new Color(243, 156, 18, 170));
            g2.drawLine(x, headroomY, x + w, headroomY);

            g2.setColor(TEXT_MUTED);
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9));
            g2.drawString(label, x + 3, topY + h + 12);
        }
    }

    // --------------------------------------------------------- Telemetry & Helpers

    private void applyMasterTelemetry(MixerTelemetrySnapshot snap) {
        StereoMeterReading m = snap.masterBallisticMeter();

        if (snap.isOverloadLatched()) {
            String ch = (snap.overloadLeftLatched() && snap.overloadRightLatched())
                    ? "L+R" : (snap.overloadLeftLatched() ? "L" : "R");
            String txt = "OVERLOAD LATCHED (" + ch + ") · "
                    + AudioConstants.formatDb(snap.maxLatchedPeakDb()) + " · Reset";
            if (!txt.equals(overloadLatchBtn.getText())) {
                overloadLatchBtn.setText(txt);
                overloadLatchBtn.setBackground(COLOR_RED);
                overloadLatchBtn.setForeground(Color.WHITE);
            }
        } else {
            double margin = Math.min(60.0, snap.headroomMarginDb());
            String txt = String.format(Locale.ROOT, "HEADROOM OK · %.1f dB below 0 dBFS", margin);
            if (!txt.equals(overloadLatchBtn.getText())) {
                overloadLatchBtn.setText(txt);
                overloadLatchBtn.setBackground(BG_INSET);
                overloadLatchBtn.setForeground(COLOR_GREEN);
            }
        }

        updateDbLabel(masterLeftPeakLabel, m.peakLeftDb());
        updateDbLabel(masterRightPeakLabel, m.peakRightDb());
        updateDbLabel(masterSumRmsLabel, m.combinedRmsDb());

        String muteText = snap.masterMuted() ? "MASTER MUTED (UNMUTE)" : "MASTER MUTE";
        if (!muteText.equals(masterMuteBtn.getText())) {
            masterMuteBtn.setText(muteText);
            masterMuteBtn.setBackground(snap.masterMuted() ? COLOR_RED : new Color(92, 30, 36));
        }

        if (muteMonitorMasterButton.isSelected() != snap.monitorMasterMuted()) {
            muteMonitorMasterButton.setSelected(snap.monitorMasterMuted());
        }

        if (!engine.hasPendingCommands() && !masterTrimSlider.getValueIsAdjusting()) {
            int wantMasterTrim = Math.clamp((int) Math.round(snap.masterTrimDb() * 10.0),
                    masterTrimSlider.getMinimum(), masterTrimSlider.getMaximum());
            if (masterTrimSlider.getValue() != wantMasterTrim) {
                syncingMasterControls = true;
                try {
                    masterTrimSlider.setValue(wantMasterTrim);
                    masterTrimValueLabel.setText(AudioConstants.formatTrimDb(wantMasterTrim / 10.0));
                } finally {
                    syncingMasterControls = false;
                }
            }
        }

        masterMeterCanvas.updateReading(m, snap.overloadLeftLatched(), snap.overloadRightLatched());
    }

    private void applyGiveMeSpaceTelemetry(MixerTelemetrySnapshot snap) {
        double curOff = snap.giveMeSpaceCurrentOffsetDb();
        double targetOff = snap.giveMeSpaceTargetOffsetDb();
        String offStr = AudioConstants.formatTrimDb(curOff);
        if (!offStr.equals(giveMeSpaceOffsetReadout.getText())) {
            giveMeSpaceOffsetReadout.setText(offStr);
            giveMeSpaceOffsetReadout.setForeground(Math.abs(curOff) > 0.05 ? ACCENT_DRUMS : TEXT_PRIMARY);
        }

        int permille = targetOff < -0.01
                ? Math.clamp((int) Math.round(1000.0 * (curOff / targetOff)), 0, 1000)
                : 0;
        if (giveMeSpaceBar.getValue() != permille) {
            giveMeSpaceBar.setValue(permille);
        }

        GiveMeSpaceTarget activeTgt = snap.giveMeSpaceTarget();
        if (activeTgt != GiveMeSpaceTarget.CUSTOM_MASK && giveMeSpaceTargetCombo.getSelectedItem() != activeTgt) {
            syncingTargetCombo = true;
            try {
                giveMeSpaceTargetCombo.setSelectedItem(activeTgt);
            } finally {
                syncingTargetCombo = false;
            }
        }

        String note = "Target: " + activeTgt.label() + " · Model Send only · Room Monitor & faders intact";
        if (!note.equals(giveMeSpaceSavedNote.getText())) {
            giveMeSpaceSavedNote.getText();
            giveMeSpaceSavedNote.setText(note);
        }

        if (!engine.hasPendingCommands()) {
            syncingSpaceSliders = true;
            try {
                if (!spaceOffsetSlider.getValueIsAdjusting()) {
                    int wantOffset = Math.clamp((int) Math.round(targetOff * 10.0),
                            spaceOffsetSlider.getMinimum(), spaceOffsetSlider.getMaximum());
                    if (spaceOffsetSlider.getValue() != wantOffset) {
                        spaceOffsetSlider.setValue(wantOffset);
                        spaceOffsetValueLabel.setText(String.format(Locale.ROOT, "%.1f dB", wantOffset / 10.0));
                    }
                }
                if (!spaceAttackSlider.getValueIsAdjusting()) {
                    int wantAttack = Math.clamp((int) Math.round(snap.giveMeSpaceAttackSeconds() * 1000.0),
                            spaceAttackSlider.getMinimum(), spaceAttackSlider.getMaximum());
                    if (spaceAttackSlider.getValue() != wantAttack) {
                        spaceAttackSlider.setValue(wantAttack);
                        spaceAttackValueLabel.setText(wantAttack + " ms");
                    }
                }
                if (!spaceReleaseSlider.getValueIsAdjusting()) {
                    int wantRelease = Math.clamp((int) Math.round(snap.giveMeSpaceReleaseSeconds() * 1000.0),
                            spaceReleaseSlider.getMinimum(), spaceReleaseSlider.getMaximum());
                    if (spaceReleaseSlider.getValue() != wantRelease) {
                        spaceReleaseSlider.setValue(wantRelease);
                        spaceReleaseValueLabel.setText(String.format(Locale.ROOT, "%.2f s", wantRelease / 1000.0));
                    }
                }
            } finally {
                syncingSpaceSliders = false;
            }
        }
    }

    private void updateGiveMeSpaceButtonVisual() {
        boolean held = isGiveMeSpaceHeld();
        giveMeSpaceTitleLabel.setText(held ? "GIVING SPACE (HOLDING)" : "HOLD · GIVE ME SPACE");
        giveMeSpaceHoldSurface.setBackground(held ? new Color(24, 138, 124) : new Color(36, 52, 58));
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
        submitOfflineCommand(() -> engine.setMasterTrimDb(clamped));
    }

    private void rebuildDeviceCombos() {
        syncingDeviceCombo = true;
        try {
            DefaultComboBoxModel<DeviceChoice> model = new DefaultComboBoxModel<>();
            DeviceChoice offlineChoice = new DeviceChoice(null, "Offline Preview (No Hardware Out)");
            model.addElement(offlineChoice);
            String curId = outputSession.selectedDeviceId();
            DeviceChoice sel = offlineChoice;
            for (AudioOutputDevice dev : outputSession.devices()) {
                DeviceChoice c = new DeviceChoice(dev.id(), dev.summaryLabel());
                model.addElement(c);
                if (Objects.equals(dev.id(), curId)) {
                    sel = c;
                }
            }
            deviceCombo.setModel(model);
            deviceCombo.setSelectedItem(sel);
        } finally {
            syncingDeviceCombo = false;
        }

        syncingMonitorCombo = true;
        try {
            DefaultComboBoxModel<DeviceChoice> monModel = new DefaultComboBoxModel<>();
            DeviceChoice studioDefault = new DeviceChoice(null, "Keep Studio Built-In Monitor");
            monModel.addElement(studioDefault);
            String curMonId = monitorSession.selectedDeviceId();
            DeviceChoice selMon = studioDefault;
            for (AudioOutputDevice dev : monitorSession.devices()) {
                if (dev.isBlackHoleFamily()) {
                    continue;
                }
                DeviceChoice c = new DeviceChoice(dev.id(), dev.name());
                monModel.addElement(c);
                if (Objects.equals(dev.id(), curMonId)) {
                    selMon = c;
                }
            }
            monitorDeviceCombo.setModel(monModel);
            monitorDeviceCombo.setSelectedItem(selMon);
        } finally {
            syncingMonitorCombo = false;
        }
    }

    private void syncOutputSessionUi() {
        boolean armed = outputSession.isArmed();
        boolean err = outputSession.isErrorStatus() || monitorSession.isErrorStatus();
        armButton.setText(armed ? "● ARMED" : "○ DISARMED");
        armButton.setBackground(armed ? new Color(32, 112, 64) : new Color(50, 54, 66));
        armButton.setForeground(Color.WHITE);

        boolean monArmed = monitorSession.isArmed();
        armMonitorButton.setText(monArmed ? "● Mon Armed" : "○ Arm Mon");
        armMonitorButton.setBackground(monArmed ? new Color(32, 112, 64) : new Color(50, 54, 66));
        armMonitorButton.setForeground(Color.WHITE);

        setBadge(masterModeBadge, armed ? "LIVE OUT" : "PREVIEW", armed ? COLOR_GREEN : ACCENT_GUITAR);

        AudioOutputDevice sel = outputSession.selectedDevice();
        boolean caution = sel != null && !sel.isBlackHole2ch();

        String combinedMsg = monitorSession.isErrorStatus()
                ? monitorSession.statusMessage()
                : (outputSession.statusMessage() + (monArmed ? "  |  " + monitorSession.statusMessage() : ""));
        statusBannerLabel.setText(combinedMsg);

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

    private void openWavFileChooser(BusId bus) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select 48 kHz Stereo PCM WAV for " + bus.title());
        chooser.setFileFilter(new FileNameExtensionFilter("48 kHz Stereo WAV (*.wav)", "wav"));
        if (fixtureDirectory != null && Files.isDirectory(fixtureDirectory)) {
            chooser.setCurrentDirectory(fixtureDirectory.toFile());
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
            loadWav(chooser.getSelectedFile().toPath(), bus, false);
        }
    }

    private boolean dispatchSpacebarHoldEvent(KeyEvent e) {
        if (closed || !isShowing() || e.getKeyCode() != KeyEvent.VK_SPACE) {
            return false;
        }
        // The dispatcher is JVM-wide. A different simulator or an owned dialog can have focus.
        if (isolatedWindow && (attachedWindow == null || !attachedWindow.isFocused()
                || SwingUtilities.getWindowAncestor(e.getComponent()) != attachedWindow)) {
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
        l.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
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
        Throwable failure = null;
        failure = runCleanup(failure, uiRefreshTimer::stop);
        failure = runCleanup(failure, this::handleFocusLost);
        failure = runCleanup(failure, () -> {
            for (BusId b : BusId.values()) {
                busLiveTapFlags.put(b, false);
            }
            notifyLiveTapState();
        });
        failure = runCleanup(failure, () -> {
            var manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            try {
                manager.removeKeyEventDispatcher(keyDispatcher);
            } catch (RuntimeException first) {
                try {
                    manager.removeKeyEventDispatcher(keyDispatcher);
                } catch (RuntimeException retry) {
                    first.addSuppressed(retry);
                }
                throw first;
            }
        });
        failure = runCleanup(failure, () -> {
            if (attachedWindow != null) {
                Window win = attachedWindow;
                attachedWindow = null;
                win.removeWindowFocusListener(windowFocusListener);
            }
        });
        failure = runCleanup(failure, monitorSession::close);
        failure = runCleanup(failure, outputSession::close);
        if (failure instanceof RuntimeException re) {
            throw re;
        }
        if (failure instanceof Error err) {
            throw err;
        }
    }

    private static Throwable runCleanup(Throwable prior, Runnable step) {
        try {
            step.run();
            return prior;
        } catch (RuntimeException | Error failure) {
            if (prior == null) {
                return failure;
            }
            prior.addSuppressed(failure);
            return prior;
        }
    }

    /** Offline stub backend for {@code --fake-all}, screenshots, and unit tests. */
    private static final class OfflineStubBackend implements AudioOutputBackend {
        private static final List<AudioOutputDevice> SIM_DEVICES = List.of(
                new AudioOutputDevice("BlackHole2ch_SIM", "BlackHole2ch_SIM", "BlackHole 2ch", 0, 2, 48_000.0, true),
                new AudioOutputDevice("Speakers_SIM", "Speakers_SIM", "MacBook Pro Speakers", 1, 2, 48_000.0, true)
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
        public void startPullOutput(String deviceId, InterleavedAudioPuller puller, Consumer<String> onUnexpectedDisconnect) {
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
