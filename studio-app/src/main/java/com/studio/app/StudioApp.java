package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

import com.jamdeck.core.corpus.FavoritesStore;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.jamdeck.ui.JamDeckPanel;
import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;
import com.javabot.cp.api.ChordPulseApi;
import com.javabot.cp.api.FakeChordPulseApi;
import com.javabot.cp.api.HttpChordPulseApi;
import com.javabot.eventlog.EventStore;
import com.javabot.workbench.settings.AppSettings;
import com.javabot.workbench.settings.AppSettingsStore;
import com.javabot.workbench.settings.LlmClients;
import com.mrt3.control.api.FakeMrtApi;
import com.mrt3.control.api.HttpMrtApi;
import com.mrt3.control.api.MrtApi;
import com.mrt3.control.api.MrtDriver;
import com.mrt3.control.bridge.MrtBridgeServer;
import com.mrt3.control.glide.GlideEngine;
import com.mrt3.control.preset.PresetStore;
import com.mrt3.control.ui.MrtConsolePanel;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.ChordVoicingService;
import com.studio.app.chords.VoicingOption;
import com.studio.app.drive.DriveSimLauncher;
import com.studio.app.fretboard.FretboardViewService;
import com.studio.app.profile.StudioProfileManager;
import com.studio.app.profile.StudioProfileStore;
import com.studio.events.ActiveChord;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSessionGate;
import com.studio.events.StudioSettings;
import com.studio.fm9.FakeFm9ToneService;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9PerformanceAutomationConfig;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9RigTabPanel;
import com.studio.fm9.ui.Fm9WorkbenchController;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.HarmonicBridgeService;
import com.studio.harmonic.JamArrangementCodec;
import com.studio.harmonic.JamArrangementSpec;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.FakeLoopTimeStretcher;
import com.studio.harmonic.realloops.FakePcmAudioSink;
import com.studio.harmonic.realloops.JavaSoundPcmSink;
import com.studio.harmonic.realloops.LoopStretchManager;
import com.studio.harmonic.realloops.LoopTimeStretcher;
import com.studio.harmonic.realloops.MonitorBusPumper;
import com.studio.harmonic.realloops.PcmAudioSink;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.RealLoopsBpmMode;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.harmonic.realloops.WavSectionLooperEngine;
import com.studio.mixer.LivePcmStreamRing;
import com.studio.mixer.ui.StudioMixerTabPanel;
import com.studio.roulette.FakeMusicCoCaBridge;
import com.studio.roulette.HttpMusicCoCaSidecar;
import com.studio.roulette.MusicCoCaBridge;
import com.studio.roulette.PromptIndexRepository;
import com.studio.roulette.PromptRoulettePanel;

/**
 * Main launcher for Personal Guitar Practice Studio (v2).
 *
 * <p>CLI flags:
 * <ul>
 *   <li>{@code --drive=sim} — isolated, visible Studio Drive simulation</li>
 *   <li>{@code --fake-all} — offline simulation of ChordPulse, MRT3, MusicCoCa sidecar, Real Loops audio, &amp; LLM</li>
 *   <li>{@code --fake-cp} — simulate ChordPulse API only</li>
 *   <li>{@code --fake-mrt} — simulate MRT3 &amp; MusicCoCa sidecar only</li>
 *   <li>{@code --no-bridge} — skip starting embedded {@link MrtBridgeServer} on :62422</li>
 *   <li>{@code --db <path>} — override {@code prompt_index.sqlite} path</li>
 *   <li>{@code --screenshot <path.png>} — render a 2× HiDPI FlatDarkLaf screenshot and exit</li>
 *   <li>{@code --tab <performance|roulette|realloops|jamdeck|fm9rig>} — initial tab for {@code --screenshot}</li>
 *   <li>{@code --drawer} — open the AI Jam Architect drawer in {@code --screenshot}</li>
 *   <li>{@code --fm9-drawer} — open the FM9 Tone Control drawer in {@code --screenshot}</li>
 *   <li>{@code --fm9-diff} — stage a multi-row parallel FM9 layout diff overlay in {@code --tab fm9rig} {@code --screenshot}</li>
 *   <li>{@code --realloop} — load the first discovered Real Loop track in Performance {@code --screenshot}</li>
 * </ul>
 */
public final class StudioApp {

    public static final String DISPLAY_NAME = "Personal Guitar Practice Studio (v2)";

    private StudioApp() {
    }

    public static void main(String[] args) throws Exception {
        List<String> flags = splitArgs(args);
        // Reserve the entire option family, including misspellings and unsupported modes.
        // Nothing on the normal path (even settings or bridge discovery) is safe as a fallback.
        if (flags.stream().anyMatch(flag -> flag.startsWith("--drive"))) {
            DriveSimLauncher.main(flags.toArray(String[]::new));
            return;
        }
        boolean fakeAll = flags.contains("--fake-all");
        boolean fakeCp = fakeAll || flags.contains("--fake-cp");
        boolean fakeMrt = fakeAll || flags.contains("--fake-mrt");
        boolean fakeFm9 = fakeAll || flags.contains("--fake-fm9");
        boolean noBridge = flags.contains("--no-bridge");
        boolean openDrawer = flags.contains("--drawer");
        boolean openFm9Drawer = flags.contains("--fm9-drawer");
        boolean fm9Diff = flags.contains("--fm9-diff");
        boolean fm9SyncFx = flags.contains("--fm9-sync-fx");
        boolean fm9Automation = flags.contains("--fm9-automation");
        boolean showcaseRealLoop = flags.contains("--realloop");
        boolean showcaseFretboard = flags.contains("--fretboard");
        String dbOverride = flagValue(flags, "--db");
        String screenshotPath = flagValue(flags, "--screenshot");
        String tabArg = flagValue(flags, "--tab");

        StudioSettings settings = StudioSettings.loadOrDefault(StudioSettings.defaultSettingsFile());

        // Single-owner MrtBridgeServer on :62422 (started BEFORE UI so Hello A2A connects immediately)
        MrtBridgeServer bridge = null;
        String bridgeNote = "";
        MrtApi mrtApi;
        if (fakeMrt) {
            mrtApi = new FakeMrtApi();
            bridgeNote = "SIMULATOR";
            System.out.println("--fake-mrt active: offline MRT3 simulator running.");
        } else {
            mrtApi = new HttpMrtApi("http://127.0.0.1:" + settings.mrtBridgePort());
            if (!noBridge) {
                try {
                    Path uiDir = MrtBridgeServer.findHelloA2aUi(settings.helloA2aAppPath());
                    if (uiDir == null) {
                        bridgeNote = "Hello A2A.app not found";
                    } else {
                        bridge = new MrtBridgeServer(uiDir, settings.mrtBridgePort(), true, true);
                        bridge.start();
                        System.out.println("MrtBridgeServer listening on " + bridge.baseUrl()
                                + " (single-owner bridge for Studio v2 + Hello A2A).");
                    }
                } catch (IOException e) {
                    bridgeNote = "Using existing bridge :" + settings.mrtBridgePort();
                    System.out.println(bridgeNote + " (" + e.getMessage() + ")");
                }
            }
        }

        ChordPulseApi cpApi = fakeCp
                ? new FakeChordPulseApi()
                : new HttpChordPulseApi(settings.chordPulseUrl());
        if (fakeCp) {
            System.out.println("--fake-cp active: offline ChordPulse simulator running.");
        }

        Path dbPath = dbOverride != null && !dbOverride.isBlank()
                ? Path.of(dbOverride)
                : Path.of(settings.promptIndexDbPath());
        Path mrt3Repo = Path.of(settings.mrt3RepoDir());
        Path presetsDir = Path.of(settings.a2aPresetsDir());

        MusicCoCaBridge musicCoCa = fakeMrt
                ? new FakeMusicCoCaBridge()
                : new HttpMusicCoCaSidecar(
                        mrt3Repo,
                        dbPath,
                        presetsDir,
                        settings.musicCoCaSidecarPort(),
                        "http://127.0.0.1:" + settings.mrtBridgePort()
                );
        musicCoCa.setIndexDbPath(dbPath);

        Path javabotRoot = Path.of(System.getProperty("user.home"), ".javabot");
        AppSettingsStore settingsStore = AppSettingsStore.at(javabotRoot);
        LlmClient initialLlm;
        if (fakeAll || screenshotPath != null) {
            initialLlm = new DemoJamArchitectLlm();
        } else {
            LlmClient loaded = null;
            try {
                AppSettings shared = settingsStore.load();
                loaded = LlmClients.fromSettings(shared);
            } catch (Exception ignored) {
            }
            initialLlm = loaded;
        }
        LlmClientHandle llmHandle = new LlmClientHandle(initialLlm);

        EventStore jamEventStore = screenshotPath != null
                ? null
                : openEventStoreQuietly(StudioSettings.defaultDataDir().resolve("jam-architect"));

        ProgressionCorpus corpus = loadJamDeckCorpus(settings.jamDeckCorpusPath(), fakeAll);
        FavoritesStore favorites = new FavoritesStore();
        List<Path> candidateDbs = discoverPromptDatabases(mrt3Repo, dbPath);

        Path realLoopsPrimary = settings.realLoopsDir().isBlank()
                ? mrt3Repo.resolve("data/real_loops")
                : Path.of(settings.realLoopsDir());
        Path elevatedPocFallback = mrt3Repo.resolve("data/eval/elevated_poc");
        Path realLoopsFavs = StudioSettings.defaultDataDir().resolve("real-loops-favorites.json");
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                realLoopsPrimary, List.of(elevatedPocFallback), realLoopsFavs);

        boolean fakeAudio = fakeAll || screenshotPath != null;
        Fm9ToneService fm9Service = (fakeFm9 || screenshotPath != null)
                ? new NativeFm9ToneEngine(
                        new SimFm9MidiTransport(),
                        Fm9UnifiedCatalog.loadDefault(),
                        llmHandle,
                        null
                )
                : NativeFm9ToneEngine.createLiveCoreMidi(llmHandle, null);

        MrtBridgeServer finalBridge = bridge;
        String finalBridgeNote = bridgeNote;

        if (screenshotPath != null) {
            renderScreenshot(
                    settings, cpApi, mrtApi, musicCoCa, fm9Service, llmHandle, settingsStore, null,
                    corpus, favorites, dbPath, candidateDbs, presetsDir, realLoopsRepo,
                    finalBridgeNote, fakeMrt, fakeAudio, tabArg, openDrawer, openFm9Drawer,
                    fm9Diff, fm9SyncFx, fm9Automation,
                    showcaseRealLoop, showcaseFretboard, Path.of(screenshotPath));
            if (finalBridge != null) {
                finalBridge.close();
            }
            return;
        }

        SwingUtilities.invokeLater(() -> {
            ThemeSupport.installStandaloneTheme();
            StudioRuntime runtime = assembleCockpit(
                    settings, cpApi, mrtApi, musicCoCa, fm9Service, llmHandle, settingsStore, jamEventStore,
                    corpus, favorites, dbPath, candidateDbs, presetsDir, realLoopsRepo,
                    finalBridgeNote, fakeMrt, fakeAudio, finalBridge);
            String title = fakeAll ? DISPLAY_NAME + " [SIMULATOR]" : DISPLAY_NAME;
            StudioFrame frame = runtime.buildFrame(title);
            if ("groove".equalsIgnoreCase(tabArg)) frame.tabs().setSelectedComponent(runtime.grooveLabTab());
            else if ("mixer".equalsIgnoreCase(tabArg)) frame.tabs().setSelectedComponent(runtime.studioMixerTab());
            runtime.startBackgroundPolling();
            frame.setVisible(true);
        });
    }

    /** Holds wired Studio v2 services &amp; panels (reused by live launcher, screenshots, and smoke tests). */
    public record StudioRuntime(
            StudioEventBus bus,
            StudioSessionGate sessionGate,
            StudioHarmonicCoordinator coordinator,
            HarmonicBridgeService harmonicService,
            WavSectionLooperEngine realLooper,
            RealLoopsTempoConductor tempoConductor,
            ChordVoicingService voicingService,
            FretboardViewService fretboardViewService,
            StudioProfileManager profileManager,
            RealLoopLibraryRepository realLoopsRepo,
            MrtDriver mrtDriver,
            GlideEngine glideEngine,
            MrtLadderConductor ladderConductor,
            Fm9TempoSyncConductor fm9TempoSync,
            Fm9MusicalSyncConductor fm9MusicalSync,
            Fm9WorkbenchController fm9Controller,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            MrtConsolePanel mrtConsole,
            PerformanceCockpitPanel performancePanel,
            PromptRoulettePanel roulettePanel,
            RealLoopsTabPanel realLoopsTab,
            GrooveLabTabPanel grooveLabTab,
            StudioMixerTabPanel studioMixerTab,
            JamDeckBridgeTab jamDeckTab,
            Fm9RigTabPanel fm9RigTab,
            AtomicReference<Runnable> switchToPerfHook,
            AtomicReference<Runnable> switchToFm9RigHook,
            Runnable shutdownAll
    ) {
        public StudioFrame buildFrame(String title) {
            return buildFrame(title, shutdownAll);
        }

        /** A simulator owns the engine and private stores as well as the cockpit. */
        public StudioFrame buildFrame(String title, Runnable onShutdown) {
            StudioFrame frame = new StudioFrame(
                    title, performancePanel, roulettePanel, realLoopsTab, jamDeckTab, fm9RigTab,
                    coordinator, tempoConductor, profileManager, realLoopsRepo, llmHandle,
                    settingsStore, bus, onShutdown);
            try {
                frame.tabs().addTab("Groove Lab", grooveLabTab);
                frame.tabs().addTab("Studio Mixer", studioMixerTab);
                StudioTabKeys.key(grooveLabTab, StudioTabKeys.GROOVE);
                StudioTabKeys.key(studioMixerTab, StudioTabKeys.MIXER);
                switchToPerfHook.set(frame::selectPerformanceTab);
                switchToFm9RigHook.set(frame::selectFm9RigTab);
                return frame;
            } catch (RuntimeException | Error failure) {
                try {
                    frame.discard();
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }

        /**
         * Builds the seven main tabs without a window, in the same order and with the same titles
         * and stable keys as {@link #buildFrame}. Used for offscreen rendering and automation.
         */
        public JTabbedPane buildOffscreenTabs() {
            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Performance", performancePanel);
            tabs.addTab("Prompt Roulette", roulettePanel);
            tabs.addTab("Real Loops", realLoopsTab);
            tabs.addTab("Jam Deck", jamDeckTab);
            tabs.addTab("FM9 Rig", fm9RigTab);
            tabs.addTab("Groove Lab", grooveLabTab);
            tabs.addTab("Studio Mixer", studioMixerTab);
            StudioTabKeys.tagTabs(tabs);
            StudioTabKeys.key(performancePanel, StudioTabKeys.PERFORMANCE);
            StudioTabKeys.key(roulettePanel, StudioTabKeys.ROULETTE);
            StudioTabKeys.key(realLoopsTab, StudioTabKeys.REAL_LOOPS);
            StudioTabKeys.key(jamDeckTab, StudioTabKeys.JAM_DECK);
            StudioTabKeys.key(fm9RigTab, StudioTabKeys.FM9_RIG);
            StudioTabKeys.key(grooveLabTab, StudioTabKeys.GROOVE);
            StudioTabKeys.key(studioMixerTab, StudioTabKeys.MIXER);
            return tabs;
        }

        public void startBackgroundPolling() {
            coordinator.startChordPulsePolling(1000L);
            mrtDriver.startPolling(350L);
            fm9Controller.startPolling(2500L);
        }
    }

    public static StudioRuntime assembleCockpit(
            StudioSettings settings,
            ChordPulseApi cpApi,
            MrtApi mrtApi,
            MusicCoCaBridge musicCoCa,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            ProgressionCorpus corpus,
            FavoritesStore favorites,
            Path dbPath,
            List<Path> candidateDbs,
            Path presetsDir,
            RealLoopLibraryRepository realLoopsRepo,
            String bridgeNote,
            boolean demoLadders,
            boolean fakeAudioMode,
            MrtBridgeServer ownedBridge
    ) {
        return assembleCockpit(
                settings, cpApi, mrtApi, musicCoCa, new FakeFm9ToneService(),
                llmHandle, settingsStore, jamEventStore, corpus, favorites,
                dbPath, candidateDbs, presetsDir, realLoopsRepo, bridgeNote,
                demoLadders, fakeAudioMode, ownedBridge
        );
    }

    public static StudioRuntime assembleCockpit(
            StudioSettings settings,
            ChordPulseApi cpApi,
            MrtApi mrtApi,
            MusicCoCaBridge musicCoCa,
            Fm9ToneService fm9Service,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            ProgressionCorpus corpus,
            FavoritesStore favorites,
            Path dbPath,
            List<Path> candidateDbs,
            Path presetsDir,
            RealLoopLibraryRepository realLoopsRepo,
            String bridgeNote,
            boolean demoLadders,
            boolean fakeAudioMode,
            MrtBridgeServer ownedBridge
    ) {
        Path dataRoot = fakeAudioMode
                ? Path.of(System.getProperty("java.io.tmpdir"), "studio-sim-" + java.util.UUID.randomUUID())
                : StudioSettings.defaultDataDir();
        return assembleCockpit(settings, cpApi, mrtApi, musicCoCa, fm9Service, llmHandle,
                settingsStore, jamEventStore, corpus, favorites, dbPath, candidateDbs, presetsDir,
                realLoopsRepo, bridgeNote, demoLadders, fakeAudioMode, ownedBridge, dataRoot);
    }

    public static StudioRuntime assembleCockpit(
            StudioSettings settings,
            ChordPulseApi cpApi,
            MrtApi mrtApi,
            MusicCoCaBridge musicCoCa,
            Fm9ToneService fm9Service,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            ProgressionCorpus corpus,
            FavoritesStore favorites,
            Path dbPath,
            List<Path> candidateDbs,
            Path presetsDir,
            RealLoopLibraryRepository realLoopsRepo,
            String bridgeNote,
            boolean demoLadders,
            boolean fakeAudioMode,
            MrtBridgeServer ownedBridge,
            Path dataRoot
    ) {
        try (var pending = new CockpitShutdown.Assembly()) {
            var runtime = assembleCockpit(settings, cpApi, mrtApi, musicCoCa, fm9Service, llmHandle,
                    settingsStore, jamEventStore, corpus, favorites, dbPath, candidateDbs, presetsDir,
                    realLoopsRepo, bridgeNote, demoLadders, fakeAudioMode, ownedBridge, dataRoot, pending);
            pending.published();
            return runtime;
        }
    }

    private static StudioRuntime assembleCockpit(
            StudioSettings settings,
            ChordPulseApi cpApi,
            MrtApi mrtApi,
            MusicCoCaBridge musicCoCa,
            Fm9ToneService fm9Service,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            ProgressionCorpus corpus,
            FavoritesStore favorites,
            Path dbPath,
            List<Path> candidateDbs,
            Path presetsDir,
            RealLoopLibraryRepository realLoopsRepo,
            String bridgeNote,
            boolean demoLadders,
            boolean fakeAudioMode,
            MrtBridgeServer ownedBridge,
            Path dataRoot,
            CockpitShutdown.Assembly pending
    ) {
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        pending.own(bus);
        if (ownedBridge != null) pending.own(ownedBridge::close);
        if (jamEventStore != null) pending.own(jamEventStore::close);
        pending.own(musicCoCa::close);
        StudioSessionGate sessionGate = new StudioSessionGate(
                SwingUtilities::invokeLater, SwingUtilities::isEventDispatchThread);
        AudiationController sharedAudiation = new AudiationController();

        HarmonicBridgeService harmonicService = new HarmonicBridgeService(
                cpApi,
                bus,
                SwingUtilities::invokeLater,
                System::nanoTime,
                sharedAudiation,
                settings.playheadOffsetMillis(),
                settings.playheadLoopsWholePage(),
                settings.minimizeChordPulseOnConnect(),
                settings.sectionSwitchLeadMillis(),
                settings.ghostAnchorDefaultOn(),
                settings.ghostAnchorChordsLevel(),
                settings.preSwellLadderOnQueue()
        );
        pending.own(harmonicService);

        PcmAudioSink rawPrimarySink = fakeAudioMode ? new FakePcmAudioSink() : new JavaSoundPcmSink();
        LivePcmStreamRing mixerPadRing = new LivePcmStreamRing();
        LivePcmStreamRing mixerDrumsRing = new LivePcmStreamRing();
        LivePcmStreamRing mixerRealLoopsRing = new LivePcmStreamRing();
        StudioGuideTapSink pcmSink = new StudioGuideTapSink(rawPrimarySink, null, fakeAudioMode);
        pending.own(pcmSink);
        PcmAudioSink monitorSink = fakeAudioMode ? new FakePcmAudioSink() : new JavaSoundPcmSink();
        pending.own(monitorSink);
        MonitorBusPumper monitorBus = new MonitorBusPumper(
                monitorSink,
                settings.realLoopsAudioDevice(),
                settings.realLoopsMonitorDevice(),
                settings.realLoopsMonitorGainDb(),
                settings.realLoopsMonitorMuted()
        );
        pending.transfer(monitorSink);
        pending.own(monitorBus);
        LoopTimeStretcher stretcher = fakeAudioMode
                ? new FakeLoopTimeStretcher()
                : LoopTimeStretcher.autoDetect();
        LoopStretchManager stretchManager = new LoopStretchManager(stretcher);
        pending.own(stretchManager);

        WavSectionLooperEngine realLooper = new WavSectionLooperEngine(
                pcmSink,
                monitorBus,
                stretchManager,
                bus,
                System::nanoTime,
                sharedAudiation,
                settings.realLoopsAudioDevice(),
                StemMixMode.fromKey(settings.realLoopsDefaultStemMix()),
                settings.realLoopsGainDb(),
                settings.preSwellLadderOnQueue()
        );
        pending.transfer(pcmSink, monitorBus, stretchManager);
        pending.own(realLooper);

        StudioHarmonicCoordinator coordinator = new StudioHarmonicCoordinator(
                harmonicService, realLooper, sharedAudiation, bus, System::nanoTime);
        pending.transfer(harmonicService, realLooper);
        pending.own(() -> checkPump(realLooper));
        pending.own(coordinator);

        MrtDriver mrtDriver = new MrtDriver(mrtApi, SwingUtilities::invokeLater);
        pending.own(mrtDriver);
        PresetStore presetStore = new PresetStore(presetsDir);
        AtomicReference<MrtConsolePanel> consoleRef = new AtomicReference<>();
        GlideEngine glideEngine = new GlideEngine(
                mrtDriver,
                () -> {
                    MrtConsolePanel p = consoleRef.get();
                    return p == null ? null : p.activeRoles();
                },
                SwingUtilities::invokeLater
        );

        pending.own(glideEngine::close);
        MrtConsolePanel mrtConsole = new MrtConsolePanel(
                mrtDriver,
                presetStore,
                glideEngine,
                MrtConsolePanel.LayoutMode.COMPACT,
                bridgeNote,
                demoLadders
        );
        pending.own(mrtConsole);
        consoleRef.set(mrtConsole);

        MrtLadderConductor ladderConductor = new MrtLadderConductor(glideEngine, mrtDriver, bus, sessionGate);
        pending.own(ladderConductor);
        AtomicReference<String> lastEnergyGlideSignature = new AtomicReference<>("");
        java.util.function.Consumer<com.mrt3.control.glide.GlideSnapshot> energyGlidePublisher = snap -> {
            if (snap == null) {
                return;
            }
            double e = Double.isFinite(snap.normalizedPos()) ? Math.clamp(snap.normalizedPos(), 0.0, 1.0) : 0.45;
            int qEnergy = (int) Math.round(e * 1000.0);
            String presetId = snap.activePresetId() == null ? "" : snap.activePresetId();
            String rungLabel = snap.activeRungLabel() == null ? "" : snap.activeRungLabel();
            String superseded = snap.supersededByOwner() == null ? "" : snap.supersededByOwner();
            String sig = qEnergy + "|" + snap.activeStepIndex() + "|" + snap.totalSteps()
                    + "|" + snap.running() + "|" + snap.holding() + "|" + snap.transitioning()
                    + "|" + presetId + "|" + rungLabel + "|" + superseded;
            if (!sig.equals(lastEnergyGlideSignature.getAndSet(sig))) {
                bus.publish(new StudioEvent.EnergyGlideEvent(
                        e,
                        snap.activeStepIndex(),
                        snap.totalSteps(),
                        presetId,
                        rungLabel,
                        superseded,
                        snap.running(),
                        snap.holding(),
                        snap.transitioning(),
                        System.nanoTime()
                ));
            }
        };
        glideEngine.addListener(energyGlidePublisher);
        pending.own(() -> glideEngine.removeListener(energyGlidePublisher));
        energyGlidePublisher.accept(glideEngine.snapshot());
        RealLoopsTempoConductor tempoConductor = new RealLoopsTempoConductor(
                coordinator,
                glideEngine,
                mrtConsole::isGrooveLockActive,
                bus,
                settings.realLoopsWanderCorridorPct()
        );
        pending.own(tempoConductor);
        LlmClientHandle effectiveHandle = llmHandle != null ? llmHandle : new LlmClientHandle(null);
        pending.own(effectiveHandle);

        Runnable persistAudioSettings = fakeAudioMode
                ? null
                : () -> persistRealLoopsAudioSettings(coordinator);

        ChordVoicingService voicingService = new ChordVoicingService();
        pending.own(voicingService);
        FretboardViewService fretboardViewService = new FretboardViewService();

        AtomicReference<Runnable> switchToPerf = new AtomicReference<>(() -> { });
        AtomicReference<Runnable> switchToFm9Rig = new AtomicReference<>(() -> { });

        Fm9ToneService effectiveFm9 = fm9Service != null ? fm9Service : new FakeFm9ToneService();
        pending.own(effectiveFm9);
        Fm9TempoSyncConductor fm9TempoSync = new Fm9TempoSyncConductor(
                effectiveFm9,
                bus,
                coordinator::isRealLoopsActive,
                settings.fm9SyncBpmEnabled()
        );
        pending.own(fm9TempoSync);
        Fm9MusicalSyncConductor fm9MusicalSync = new Fm9MusicalSyncConductor(
                effectiveFm9,
                bus,
                coordinator::activeSectionSummary,
                Fm9MusicalSyncConfig.fromSettings(settings)
        );
        pending.own(fm9MusicalSync);
        Fm9FxProfileStore fm9FxProfileStore = new Fm9FxProfileStore(dataRoot.resolve("fm9-fx-profiles"));
        Fm9WorkbenchController fm9Controller = new Fm9WorkbenchController(
                effectiveFm9,
                fm9TempoSync,
                fm9MusicalSync,
                fm9FxProfileStore,
                () -> formatFm9TrackContext(coordinator),
                fakeAudioMode ? null : StudioApp::persistFm9SyncBpmSettings,
                fakeAudioMode ? null : StudioApp::persistFm9MusicalSyncSettings,
                bus
        );
        pending.own(fm9Controller);
        fm9Controller.configureHeadphonesMode(
                settings.fm9HeadphonesMode(),
                fakeAudioMode ? null : StudioApp::persistFm9HeadphonesSettings
        );
        fm9Controller.configurePerformanceAutomation(
                Fm9PerformanceAutomationConfig.fromSettings(settings),
                fakeAudioMode ? null : StudioApp::persistFm9PerformanceAutomationSettings
        );
        Fm9RigTabPanel fm9RigTab = new Fm9RigTabPanel(fm9Controller);
        pending.own(fm9RigTab);
        Fm9ToneDrawer fm9Drawer = new Fm9ToneDrawer(
                fm9Controller,
                () -> switchToFm9Rig.get().run(),
                () -> {
                    switchToFm9Rig.get().run();
                    fm9RigTab.selectSyncFxProfilesTab();
                },
                () -> {
                    switchToFm9Rig.get().run();
                    fm9RigTab.selectAutomationTab();
                }
        );

        pending.own(fm9Drawer);
        PerformanceCockpitPanel perfPanel = new PerformanceCockpitPanel(
                coordinator, mrtConsole, ladderConductor, tempoConductor, voicingService, fretboardViewService,
                persistAudioSettings, effectiveHandle, settingsStore, jamEventStore, fm9Drawer, bus);
        pending.transfer(fm9Drawer);
        pending.own(perfPanel);

        // Phase B: wire FM9 Footswitch Scene Remote (Scenes 1-8 -> Comp/Solo Deck, MRT3 Ladder, Ghost, Stem Mix, FX Bank)
        fm9Controller.setFootswitchRemoteActions(new com.studio.fm9.automation.Fm9FootswitchRemote.Actions(
                deckAction -> SwingUtilities.invokeLater(() -> {
                    if (deckAction == com.studio.fm9.automation.Fm9SceneRemoteConfig.DeckAction.COMP_CHORDS) {
                        perfPanel.lowerStageDeck().showChordsDeck();
                    } else if (deckAction == com.studio.fm9.automation.Fm9SceneRemoteConfig.DeckAction.SOLO_FRETBOARD) {
                        perfPanel.lowerStageDeck().showFretboardDeck();
                    }
                }),
                rungSpec -> SwingUtilities.invokeLater(() -> ladderConductor.applyFootswitchRung(rungSpec)),
                ghostOn -> SwingUtilities.invokeLater(() -> coordinator.setGhostAnchorEnabled(Boolean.TRUE.equals(ghostOn))),
                stemWireKey -> SwingUtilities.invokeLater(() -> coordinator.setRealLoopsStemMix(StemMixMode.fromKey(stemWireKey))),
                bankId -> SwingUtilities.invokeLater(() -> fm9Controller.setActiveBankById(bankId))
        ));

        PromptIndexRepository repo = new PromptIndexRepository(dbPath);
        PromptRoulettePanel roulettePanel = new PromptRoulettePanel(
                repo,
                musicCoCa,
                bus,
                candidateDbs,
                settings.rouletteNearBpmEnabled(),
                settings.rouletteNearBpmTolerance(),
                coordinator.currentBpm(),
                fakeAudioMode ? null : StudioApp::persistRouletteNearBpmSettings
        );
        pending.own(() -> checkRoulette(roulettePanel));
        pending.own(roulettePanel);
        mrtConsole.setRandomPromptAction(
                () -> {
                    // Review 2 Finding 4 (B6): stop ladder LFO, pending restore & dip before roulette send
                    mrtConsole.beginExternalPromptTakeover();
                    roulettePanel.sendRandomFromTableToA2a();
                },
                "Pick a random 10s pocket from Prompt Roulette's currently filtered table (respects Near BPM) and send live to Hello A2A (R)");

        RealLoopsTabPanel realLoopsTab = new RealLoopsTabPanel(
                realLoopsRepo, coordinator, () -> switchToPerf.get().run(), fakeAudioMode, sessionGate);
        pending.own(() -> checkLoops(realLoopsTab));
        pending.own(realLoopsTab);

        GrooveLabTabPanel grooveLabTab = new GrooveLabTabPanel(
                Path.of(settings.mrt3RepoDir()).resolve("data/eval/jfugue/groove_v1"),
                coordinator, () -> switchToPerf.get().run(), sessionGate, fakeAudioMode,
                !fakeAudioMode && musicCoCa instanceof HttpMusicCoCaSidecar sidecar
                        ? sidecar::setPromptGlide : null);
        pending.own(grooveLabTab);

        StudioMixerTabPanel studioMixerTab = new StudioMixerTabPanel(
                Path.of(settings.mrt3RepoDir()).resolve("data/eval/elevated_poc/jfugue_walk_v1"),
                mixerPadRing,
                mixerDrumsRing,
                mixerRealLoopsRing,
                pcmSink::setInterceptToMixer,
                realLooper::setExternalMonitorOwnerActive,
                pcmSink::notifyMixerOutputStateChanged,
                fakeAudioMode
        );
        pending.own(studioMixerTab);
        pcmSink.setArmedMixerDeviceNameSupplier(studioMixerTab::armedModelDeviceName);
        realLooper.setFloatStemTap(studioMixerTab::onStudioFloatStemChunk);
        pending.own(() -> realLooper.setFloatStemTap(null));

        StudioProfileManager profileManager = new StudioProfileManager(
                new StudioProfileStore(dataRoot),
                voicingService,
                fretboardViewService,
                coordinator,
                tempoConductor,
                realLoopsRepo,
                realLoopsTab::cachedTracks,
                mrtConsole,
                ladderConductor,
                roulettePanel,
                bus,
                sessionGate,
                !fakeAudioMode
        );
        pending.own(profileManager);
        profileManager.setFm9ProfileHooks(
                fm9Controller::captureCachedProfileSnapshot,
                fm9Controller::applyProfileSnapshotAsync
        );
        if (!fakeAudioMode) {
            profileManager.restoreLastSessionAtStartup(false);
        }

        JamDeckPanel jamDeckPanel = new JamDeckPanel(corpus, favorites, new Random());
        JamDeckBridgeTab jamDeckTab = new JamDeckBridgeTab(
                jamDeckPanel, coordinator, mrtDriver, () -> switchToPerf.get().run());

        // Preserve ordinary application shutdown order. Failure in one panel must
        // never prevent shutdown of unrelated workers, subscriptions or timers.
        Runnable shutdownAll = new CockpitShutdown(() -> CockpitShutdown.all(
                perfPanel, roulettePanel, realLoopsTab, () -> realLooper.setFloatStemTap(null),
                studioMixerTab, grooveLabTab, profileManager, voicingService, tempoConductor,
                ladderConductor, mrtConsole, () -> glideEngine.removeListener(energyGlidePublisher),
                glideEngine::close, mrtDriver, coordinator, fm9RigTab, fm9Controller, fm9MusicalSync,
                fm9TempoSync, effectiveFm9, musicCoCa::close, jamEventStore == null ? null : jamEventStore::close,
                effectiveHandle, ownedBridge == null ? null : ownedBridge::close, bus,
                () -> checkRoulette(roulettePanel), () -> checkLoops(realLoopsTab), () -> checkPump(realLooper)));

        return new StudioRuntime(
                bus, sessionGate, coordinator, harmonicService, realLooper, tempoConductor,
                voicingService, fretboardViewService, profileManager,
                realLoopsRepo, mrtDriver, glideEngine, ladderConductor,
                fm9TempoSync, fm9MusicalSync, fm9Controller,
                effectiveHandle, settingsStore,
                mrtConsole, perfPanel, roulettePanel, realLoopsTab, grooveLabTab, studioMixerTab, jamDeckTab, fm9RigTab,
                switchToPerf, switchToFm9Rig, shutdownAll);
    }

    private static void checkRoulette(PromptRoulettePanel panel) throws InterruptedException {
        if (!panel.awaitWorker(1000)) throw new IllegalStateException("roulette-io did not terminate");
    }

    private static void checkLoops(RealLoopsTabPanel panel) throws InterruptedException {
        if (!panel.awaitWorker(1000)) throw new IllegalStateException("Real Loops workers did not terminate");
    }

    private static void checkPump(WavSectionLooperEngine looper) {
        if (!looper.pumpStopped()) throw new IllegalStateException("Audio pump did not terminate");
    }

    static String formatFm9TrackContext(StudioHarmonicCoordinator coordinator) {
        if (coordinator == null) {
            return "";
        }
        double bpm = coordinator.isRealLoopsActive()
                ? coordinator.realLoopsActiveBpm()
                : coordinator.currentBpm();
        String title = coordinator.arrangementTitle();
        var sections = coordinator.arrangementSummaries();
        StringBuilder sb = new StringBuilder();
        if (title != null && !title.isBlank()) {
            sb.append("Track \"").append(title.strip()).append("\", ");
        }
        if (bpm > 0.0) {
            sb.append("Tempo ").append(Math.round(bpm)).append(" BPM");
        }
        if (sections != null && !sections.isEmpty()) {
            var sec = sections.get(0);
            if (!sec.keyLabel().isBlank()) {
                sb.append(", Key ").append(sec.keyLabel());
                if (!sec.modeLabel().isBlank()) {
                    sb.append(' ').append(sec.modeLabel());
                }
            }
            if (!sec.chordSummary().isBlank()) {
                sb.append(", Chords ").append(sec.chordSummary());
            }
        }
        return sb.toString().strip();
    }

    private static void persistRealLoopsAudioSettings(StudioHarmonicCoordinator coordinator) {
        Path file = StudioSettings.defaultSettingsFile();
        StudioSettings cur = StudioSettings.loadOrDefault(file);
        String a2aDev = coordinator.realLooper().audioDevice();
        String saveA2a = (a2aDev == null || PcmAudioSink.SYSTEM_DEFAULT_DEVICE.equals(a2aDev)) ? "" : a2aDev;
        String monDev = coordinator.realLooper().monitorDevice();
        String saveMon = (monDev == null || MonitorBusPumper.OFF_DEVICE.equalsIgnoreCase(monDev)) ? "" : monDev;
        StudioSettings updated = cur.withRealLoopsAudio(
                saveA2a,
                coordinator.realLooper().stemMixMode().wireKey(),
                coordinator.realLooper().gainDb(),
                saveMon,
                coordinator.realLooper().monitorGainDb(),
                coordinator.realLooper().isMonitorMuted()
        );
        try {
            updated.save(file);
        } catch (IOException ignored) {
        }
    }

    private static void persistRouletteNearBpmSettings(boolean enabled, int tolerance) {
        Path file = StudioSettings.defaultSettingsFile();
        StudioSettings updated = StudioSettings.loadOrDefault(file).withRouletteNearBpm(enabled, tolerance);
        try {
            updated.save(file);
        } catch (IOException ignored) {
        }
    }

    private static void persistFm9SyncBpmSettings(boolean enabled) {
        Path file = StudioSettings.defaultSettingsFile();
        StudioSettings updated = StudioSettings.loadOrDefault(file).withFm9SyncBpm(enabled);
        try {
            updated.save(file);
        } catch (IOException ignored) {
        }
    }

    private static void persistFm9HeadphonesSettings(boolean enabled) {
        Path file = StudioSettings.defaultSettingsFile();
        StudioSettings updated = StudioSettings.loadOrDefault(file).withFm9HeadphonesMode(enabled);
        try {
            updated.save(file);
        } catch (IOException ignored) {
        }
    }

    private static void persistFm9MusicalSyncSettings(Fm9MusicalSyncConfig cfg) {
        if (cfg == null) {
            return;
        }
        Path file = StudioSettings.defaultSettingsFile();
        StudioSettings updated = StudioSettings.loadOrDefault(file).withFm9MusicalSync(
                cfg.enabled(),
                cfg.pitchMode().wireKey(),
                cfg.resonatorMode().wireKey(),
                cfg.synthMode().wireKey(),
                cfg.resonatorRegister().wireKey(),
                cfg.synthRegister().wireKey(),
                cfg.resonatorSkipShortChords(),
                cfg.multitapMode().wireKey(),
                cfg.auxMode().wireKey()
        );
        try {
            updated.save(file);
        } catch (IOException ignored) {
        }
    }

    private static void persistFm9PerformanceAutomationSettings(Fm9PerformanceAutomationConfig cfg) {
        if (cfg == null) {
            return;
        }
        Path file = StudioSettings.defaultSettingsFile();
        StudioSettings updated = cfg.applyToSettings(StudioSettings.loadOrDefault(file));
        try {
            updated.save(file);
        } catch (IOException ignored) {
        }
    }

    private static void renderScreenshot(
            StudioSettings settings,
            ChordPulseApi cpApi,
            MrtApi mrtApi,
            MusicCoCaBridge musicCoCa,
            Fm9ToneService fm9Service,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            EventStore jamEventStore,
            ProgressionCorpus corpus,
            FavoritesStore favorites,
            Path dbPath,
            List<Path> candidateDbs,
            Path presetsDir,
            RealLoopLibraryRepository realLoopsRepo,
            String bridgeNote,
            boolean demoLadders,
            boolean fakeAudioMode,
            String tabArg,
            boolean openDrawer,
            boolean openFm9Drawer,
            boolean fm9Diff,
            boolean fm9SyncFx,
            boolean fm9Automation,
            boolean showcaseRealLoop,
            boolean showcaseFretboard,
            Path outputPath
    ) throws Exception {
        StudioRuntime[] rtHolder = new StudioRuntime[1];
        JPanel[] rootHolder = new JPanel[1];
        StudioMenuBar[] menuHolder = new StudioMenuBar[1];
        Exception[] err = new Exception[1];

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeSupport.installStandaloneTheme();
                StudioRuntime rt = assembleCockpit(
                        settings, cpApi, mrtApi, musicCoCa, fm9Service, llmHandle, settingsStore, jamEventStore,
                        corpus, favorites, dbPath, candidateDbs, presetsDir, realLoopsRepo,
                        bridgeNote, demoLadders, fakeAudioMode, null);
                rtHolder[0] = rt;

                JTabbedPane tabs = rt.buildOffscreenTabs();
                rt.switchToFm9RigHook().set(() -> tabs.setSelectedIndex(4));
                if ("roulette".equalsIgnoreCase(tabArg)) {
                    tabs.setSelectedIndex(1);
                } else if ("realloops".equalsIgnoreCase(tabArg)) {
                    tabs.setSelectedIndex(2);
                } else if ("jamdeck".equalsIgnoreCase(tabArg)) {
                    tabs.setSelectedIndex(3);
                } else if ("fm9rig".equalsIgnoreCase(tabArg)) {
                    tabs.setSelectedIndex(4);
                } else if ("groove".equalsIgnoreCase(tabArg)) {
                    tabs.setSelectedComponent(rt.grooveLabTab());
                } else if ("mixer".equalsIgnoreCase(tabArg)) {
                    tabs.setSelectedComponent(rt.studioMixerTab());
                    rt.studioMixerTab().loadWalkStandInPair(true);
                    rt.studioMixerTab().engine().renderOffline(48_000);
                    rt.studioMixerTab().setGiveMeSpaceButtonHeld(true);
                    rt.studioMixerTab().engine().renderOffline(12_000);
                    rt.studioMixerTab().refreshTelemetryUi();
                }

                StudioMenuBar menuBar = new StudioMenuBar(
                        tabs, rt.performancePanel(), rt.coordinator(), rt.tempoConductor(), rt.profileManager(),
                        realLoopsRepo, rt.realLoopsTab()::rescanAsync, rt.llmHandle(), settingsStore, rt.bus(), null);
                menuHolder[0] = menuBar;

                JPanel root = new JPanel(new BorderLayout());
                root.add(menuBar, BorderLayout.NORTH);
                root.add(tabs, BorderLayout.CENTER);
                rootHolder[0] = root;

                if (showcaseFretboard) {
                    rt.performancePanel().lowerStageDeck().tabs().setSelectedIndex(1);
                }

                rt.mrtDriver().submit(MrtApi::status);
                rt.fm9Controller().refreshNowAsync();

                if ("jamdeck".equalsIgnoreCase(tabArg)) {
                    rt.jamDeckTab().pushCurrentVampToChordPulse(true);
                } else if (showcaseRealLoop) {
                    List<RealLoopTrack> tracks = realLoopsRepo.scanTracks();
                    if (!tracks.isEmpty()) {
                        RealLoopTrack first = tracks.get(0);
                        rt.coordinator().loadRealLoopTrack(first, true);
                        rt.coordinator().setRealLoopsAudioDevice("BlackHole 2ch");
                        rt.coordinator().setRealLoopsMonitorDevice("MacBook Pro Speakers");
                        rt.coordinator().setRealLoopsMonitorGainDb(-12.0);
                        rt.tempoConductor().setMode(RealLoopsBpmMode.TYPE_II_WANDER);
                        rt.coordinator().setRealLoopsTargetBpm(first.bpm() + 6.0);
                        // Pin a representative triad on chord 0 so the ★ pinned badge & Profile chip shine in screenshots
                        List<ActiveChord> loadedChords = rt.coordinator().activeChords();
                        if (!loadedChords.isEmpty()) {
                            var id = ChordVoicingService.resolveIdentity(loadedChords.get(0));
                            List<VoicingOption> opts = rt.voicingService().optionsForChord(id, false);
                            if (!opts.isEmpty()) {
                                rt.voicingService().pinOption(id, opts.get(0));
                            }
                        }
                    }
                    if (openFm9Drawer && rt.performancePanel().fm9Drawer() != null) {
                        rt.performancePanel().setFm9DrawerVisible(true);
                    }
                } else if ("fm9rig".equalsIgnoreCase(tabArg) && fm9Automation) {
                    JamArrangementSpec spec = JamArrangementCodec.parse(DemoJamArchitectLlm.demoArrangementJson());
                    JamArrangementCodec.CompiledArrangement arr = JamArrangementCodec.compile(
                            spec, rt.coordinator().currentStyleId(), rt.coordinator().styleCatalog());
                    rt.coordinator().loadArrangement(arr.title(), arr.sections(), true);
                    Fm9PerformanceAutomationConfig demoCfg = Fm9PerformanceAutomationConfig.defaults()
                            .withFootswitchRemoteEnabled(true)
                            .withSyncEnergy(true, com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyMorphPreset.AMBIENT_BLOOM, 70, true)
                            .withPhraseFx(true, true,
                                    com.studio.fm9.automation.Fm9PhraseClockAndArcs.TurnaroundSendMode.AUX_SEND_THROW,
                                    25,
                                    com.studio.fm9.automation.Fm9PhraseClockAndArcs.PhraseLengthMode.EIGHT_BARS,
                                    true,
                                    com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionPreset.AMBIENT_JAM,
                                    true, 16, 70);
                    rt.fm9Controller().performanceAutomation().setConfig(demoCfg);
                    rt.fm9RigTab().selectAutomationTab();
                } else if ("fm9rig".equalsIgnoreCase(tabArg) && fm9SyncFx) {
                    JamArrangementSpec spec = JamArrangementCodec.parse(DemoJamArchitectLlm.demoArrangementJson());
                    JamArrangementCodec.CompiledArrangement arr = JamArrangementCodec.compile(
                            spec, rt.coordinator().currentStyleId(), rt.coordinator().styleCatalog());
                    rt.coordinator().loadArrangement(arr.title(), arr.sections(), false);
                    rt.fm9Controller().setSyncKeyEnabled(true);
                    rt.fm9RigTab().selectSyncFxProfilesTab();
                } else if (!"realloops".equalsIgnoreCase(tabArg) && !"fm9rig".equalsIgnoreCase(tabArg)
                        && !"groove".equalsIgnoreCase(tabArg) && !"mixer".equalsIgnoreCase(tabArg)) {
                    JamArrangementSpec spec = JamArrangementCodec.parse(DemoJamArchitectLlm.demoArrangementJson());
                    JamArrangementCodec.CompiledArrangement arr = JamArrangementCodec.compile(
                            spec, rt.coordinator().currentStyleId(), rt.coordinator().styleCatalog());
                    rt.coordinator().setGhostAnchorEnabled(true);
                    rt.coordinator().loadArrangement(arr.title(), arr.sections(), true);

                    if (openFm9Drawer && rt.performancePanel().fm9Drawer() != null) {
                        if (fm9SyncFx) {
                            rt.fm9Controller().setSyncKeyEnabled(true);
                        }
                        rt.performancePanel().setFm9DrawerVisible(true);
                    } else if (openDrawer) {
                        rt.performancePanel().setAiDrawerVisible(true);
                        rt.performancePanel().aiDrawer().seedDemoTranscript(
                                "Design a 4-section E Dorian -> Bb Major Type-II jam paired with our active ladder",
                                "Here's a 4-section arc at 106 BPM optimized for Ghost Anchor + Pre-Swell:\n"
                                        + "1. Dark Groove (Em7 -> A7) [groove]\n"
                                        + "2. Tension Build (Gm7/D lift) [build]\n"
                                        + "3. Bliss Peak (Tritone -> Bbmaj7) [peak]\n"
                                        + "4. Space Reset (Em7 -> D) [quiet]",
                                "[Loaded -> Section Strip & ChordPulse]\nE Dorian -> Bb Bliss Type-II Arc (4 sections)"
                        );
                    }
                }
            } catch (Exception e) {
                err[0] = e;
            }
        });
        if (err[0] != null) {
            throw err[0];
        }

        // Phase B: settle live FM9 snapshot first, then submit any demo FM9 plans so Grid/MiniChainBar are hydrated
        StudioRuntime rt = rtHolder[0];
        rt.fm9Controller().awaitWorkerIdleForTest();
        SwingUtilities.invokeAndWait(() -> {
            if ("fm9rig".equalsIgnoreCase(tabArg) && fm9Diff) {
                rt.fm9Controller().setWholeRigMode(true);
                rt.fm9Controller().submitPlanAsync(
                        "Add a parallel wet-only Plex Shimmer row splitting after Cab 1 into Output 1, "
                                + "insert Phaser 1 pre-amp, remove Chorus 1, and tighten AC-20 Bass & Hi Cut");
            } else if (openFm9Drawer && rt.performancePanel().fm9Drawer() != null) {
                rt.performancePanel().fm9Drawer().promptInput().setText(
                        "Tighten low end for groove and lock dotted-eighth delay");
                rt.performancePanel().fm9Drawer().submitPlanFromInput();
            }
        });
        rt.fm9Controller().awaitWorkerIdleForTest();
        SwingUtilities.invokeAndWait(() -> { });

        rt.coordinator().awaitChordPulseIdle();
        rt.mrtDriver().awaitIdle();
        Thread.sleep(450L);
        if (!"jamdeck".equalsIgnoreCase(tabArg) && !"roulette".equalsIgnoreCase(tabArg)
                && !"realloops".equalsIgnoreCase(tabArg) && !"fm9rig".equalsIgnoreCase(tabArg)
                        && !"groove".equalsIgnoreCase(tabArg) && !"mixer".equalsIgnoreCase(tabArg)) {
            SwingUtilities.invokeAndWait(() -> {
                rt.coordinator().pollPlayheadTick();
                rt.coordinator().queueSection(1);
            });
            rt.mrtDriver().awaitIdle();
        }
        Thread.sleep(300L);
        SwingUtilities.invokeAndWait(() -> rt.coordinator().pollPlayheadTick());
        Thread.sleep(100L);

        // Phase C: layout, paint 2x HiDPI PNG, and cleanly tear down on EDT
        SwingUtilities.invokeAndWait(() -> {
            try {
                JPanel root = rootHolder[0];
                int width = 1400;
                int height = 840;
                root.setSize(width, height);
                layoutTree(root);
                rt.performancePanel().rebalanceStageSplit();
                layoutTree(root);

                int scale = 2;
                BufferedImage img = new BufferedImage(width * scale, height * scale, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                g2.scale(scale, scale);
                root.paint(g2);
                g2.dispose();

                Path parent = outputPath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                ImageIO.write(img, "png", outputPath.toFile());
            } catch (Exception e) {
                err[0] = e;
            } finally {
                if (menuHolder[0] != null) {
                    menuHolder[0].close();
                }
                rt.shutdownAll().run();
            }
        });
        if (err[0] != null) {
            throw err[0];
        }
    }

    private static EventStore openEventStoreQuietly(Path root) {
        try {
            return new EventStore(root);
        } catch (IOException e) {
            System.err.println("Warning: could not open Jam Architect EventStore at " + root + ": " + e.getMessage());
            return null;
        }
    }

    private static void layoutTree(java.awt.Component c) {
        if (c instanceof java.awt.Container ct) {
            ct.validate();
        }
        c.doLayout();
        if (c instanceof java.awt.Container ct) {
            for (java.awt.Component child : ct.getComponents()) {
                layoutTree(child);
            }
        }
    }

    private static ProgressionCorpus loadJamDeckCorpus(String path, boolean preferFastFallback) {
        if (path != null && !path.isBlank() && Files.isRegularFile(Path.of(path))) {
            try {
                return ProgressionCorpus.loadFromPath(Path.of(path));
            } catch (IOException ignored) {
            }
        }
        return preferFastFallback ? ProgressionCorpus.loadBuiltInFallback() : ProgressionCorpus.loadDefault();
    }

    private static List<Path> discoverPromptDatabases(Path mrt3Repo, Path primaryDb) {
        List<Path> dbs = new ArrayList<>();
        dbs.add(primaryDb);
        Path dataDir = mrt3Repo.resolve("data");
        if (Files.isDirectory(dataDir)) {
            try (var stream = Files.list(dataDir)) {
                stream.filter(p -> p.getFileName().toString().endsWith(".sqlite"))
                        .sorted()
                        .forEach(dbs::add);
            } catch (IOException ignored) {
            }
        }
        return dbs;
    }

    private static List<String> splitArgs(String[] args) {
        List<String> out = new ArrayList<>();
        if (args == null) {
            return out;
        }
        for (String arg : args) {
            if (arg == null || arg.isBlank()) {
                continue;
            }
            if (arg.startsWith("--") && arg.contains(" ")) {
                for (String part : arg.trim().split("\\s+")) {
                    if (!part.isBlank()) {
                        out.add(part);
                    }
                }
            } else {
                out.add(arg.trim());
            }
        }
        return out;
    }

    private static String flagValue(List<String> flags, String key) {
        for (int i = 0; i < flags.size() - 1; i++) {
            if (flags.get(i).equals(key)) {
                return flags.get(i + 1);
            }
        }
        return null;
    }
}
