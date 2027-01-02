package com.studio.app.drive;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jamdeck.core.corpus.FavoritesStore;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.javabot.ai.LlmClientHandle;
import com.javabot.cp.api.FakeChordPulseApi;
import com.mrt3.control.api.FakeMrtApi;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.CockpitShutdown;
import com.studio.app.StudioApp;
import com.studio.app.StudioApp.StudioRuntime;
import com.studio.app.StudioFrame;
import com.studio.drive.DriveEngine;
import com.studio.events.StudioSettings;
import com.studio.fm9.FakeFm9ToneService;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.roulette.FakeMusicCoCaBridge;

/**
 * The whole application assembled for simulation, with nothing real behind it.
 *
 * <p>Every service is a fake: no ChordPulse, no model bridge, no sidecar, no MIDI, no audio
 * device. Every path the assembly is given lies under one directory owned by this fixture,
 * including an empty stand-in for the companion repository, so no library, kit, preset, profile
 * or favourite of the user's is read. The seven tabs are mounted exactly once, either offscreen
 * or in the application's own frame.
 */
public final class DriveSimFixture implements AutoCloseable {
    private final SimulatorDirectory storage;
    private final Path root;
    private final boolean deleteRootOnClose;
    private final CockpitShutdown shutdown = new CockpitShutdown(this::shutdownOnEdt);
    private StudioRuntime runtime;
    private FakeChordPulseApi fakeChordPulse;
    private JTabbedPane tabs;
    private StudioFrame frame;
    private DriveEngine engine;
    private boolean mounting;
    private boolean closing;
    private boolean deferred;
    private boolean rollbackFailed;
    private Runnable discardFrame;
    private AutoCloseable extraCloseable;
    private final CompletableFuture<Void> disposed = new CompletableFuture<>();

    void afterDisposal(Runnable action) {
        disposed.thenRun(action);
    }

    synchronized void attachCloseable(AutoCloseable closeable) {
        if (closing) {
            try {
                closeable.close();
            } catch (Exception e) {
                throw new IllegalStateException("Simulator already closing", e);
            }
            throw new IllegalStateException("Simulator already closing");
        }
        if (this.extraCloseable != null) {
            throw new IllegalStateException("Closeable already attached");
        }
        this.extraCloseable = closeable;
    }

    private DriveSimFixture(SimulatorDirectory storage, boolean deleteRootOnClose) {
        this.storage = storage;
        this.root = storage.path;
        this.deleteRootOnClose = deleteRootOnClose;
    }

    /** Offscreen assembly. Leave theme installation off in a shared test JVM. */
    public static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose)
            throws Exception {
        return assemble(root, installTheme, deleteRootOnClose, false);
    }

    /** Offscreen assembly with optional pre-staged synthetic 6-voice Groove Lab kit. */
    public static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose,
                                           boolean syntheticGrooveKit) throws Exception {
        return assemble(root, installTheme, deleteRootOnClose, null, null, false, syntheticGrooveKit);
    }

    static DriveSimFixture window(Path root, boolean installTheme, Path fixturesDir, String name)
            throws Exception {
        return window(root, installTheme, fixturesDir, name, false);
    }

    static DriveSimFixture window(Path root, boolean installTheme, Path fixturesDir, String name, boolean wallClock)
            throws Exception {
        return window(root, installTheme, fixturesDir, name, wallClock, null, null);
    }

    static DriveSimFixture window(Path root, boolean installTheme, Path fixturesDir, String name, boolean wallClock,
                                  DriveScenarioMain.FreeplayOptions freeplay, Path driveHome)
            throws Exception {
        return assemble(root, installTheme, true, fixturesDir,
                StudioApp.DISPLAY_NAME + " [DRIVE SIM] " + name, wallClock, false, freeplay, driveHome);
    }

    private static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose,
                                             Path fixturesDir, String title, boolean wallClock,
                                             boolean syntheticGrooveKit) throws Exception {
        return assemble(root, installTheme, deleteRootOnClose, fixturesDir, title, wallClock,
                syntheticGrooveKit, null, null);
    }

    private static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose,
                                             Path fixturesDir, String title, boolean wallClock,
                                             boolean syntheticGrooveKit, DriveScenarioMain.FreeplayOptions freeplay,
                                             Path driveHome) throws Exception {
        if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
        var sim = new DriveSimFixture(SimulatorDirectory.claim(root), deleteRootOnClose);
        try {
            if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
            StudioSettings settings = sim.prepareStores(syntheticGrooveKit);
            var mount = CompletableFuture.runAsync(() -> {
                boolean shouldMount;
                synchronized (sim) {
                    shouldMount = !sim.closing;
                    if (shouldMount) {
                        sim.mounting = true;
                    }
                }
                if (!shouldMount) {
                    return;
                }
                Throwable mountFailure = null;
                try {
                    sim.mount(settings, installTheme, fixturesDir, title, wallClock, freeplay, driveHome);
                } catch (RuntimeException | Error failure) {
                    mountFailure = failure;
                    sim.rollbackFailed = failure.getSuppressed().length != 0;
                    throw failure;
                } finally {
                    boolean closeAfterMount;
                    synchronized (sim) {
                        sim.mounting = false;
                        closeAfterMount = sim.closing;
                    }
                    if (closeAfterMount) {
                        try {
                            sim.closeOnEdt();
                        } catch (RuntimeException cleanup) {
                            if (mountFailure != null) {
                                mountFailure.addSuppressed(cleanup);
                            }
                        }
                    }
                }
            }, task -> {
                if (SwingUtilities.isEventDispatchThread()) task.run();
                else SwingUtilities.invokeLater(task);
            });
            // Even on timeout/interruption the rollback below is queued behind installation.
            mount.get(6, java.util.concurrent.TimeUnit.SECONDS);
            if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
            return sim;
        } catch (Exception | Error e) {
            try {
                sim.close();
            } catch (RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private StudioSettings prepareStores(boolean syntheticGrooveKit) throws IOException {
        Path companion = Files.createDirectory(root.resolve("companion"));
        if (syntheticGrooveKit) {
            writeSyntheticGrooveKit(root);
        }
        Path loops = Files.createDirectory(root.resolve("real_loops"));
        Path file = root.resolve("settings.json");
        Files.write(file, new ObjectMapper().writeValueAsBytes(Map.of(
                "mrt3RepoDir", companion.toString(),
                "realLoopsDir", loops.toString(),
                "promptIndexDbPath", root.resolve("empty.sqlite").toString(),
                "a2aPresetsDir", root.resolve("presets").toString(),
                "helloA2aAppPath", "",
                "jamDeckCorpusPath", root.resolve("corpus").toString())), java.nio.file.StandardOpenOption.CREATE_NEW);
        storage.verify();
        var settings = StudioSettings.loadOrDefault(file);
        if (!companion.toString().equals(settings.mrt3RepoDir())) {
            throw new IOException("Private simulator settings could not be loaded");
        }
        return settings;
    }

    static Path grooveKitDir(Path simRoot) {
        return simRoot.resolve("companion").resolve("data/eval/jfugue/groove_v1");
    }

    /** Writes 6 deterministic 4-second stereo 48 kHz 16-bit WAV stems strictly inside {@code simRoot}. */
    static void writeSyntheticGrooveKit(Path simRoot) throws IOException {
        Path kitDir = Files.createDirectories(grooveKitDir(simRoot));
        List<String> voices = List.of("common", "am7", "d9", "hat", "snare", "kick");
        for (int i = 0; i < voices.size(); i++) {
            writeStereo48kWav(kitDir.resolve(voices.get(i) + ".wav"), 4 * 48_000, 0.04f, 110.0 * (i + 1));
        }
    }

    static void clearSyntheticGrooveKit(Path simRoot) throws IOException {
        Path kitDir = grooveKitDir(simRoot);
        if (!Files.isDirectory(kitDir)) {
            return;
        }
        try (var stream = Files.list(kitDir)) {
            for (Path entry : stream.toList()) {
                Files.deleteIfExists(entry);
            }
        }
        Files.deleteIfExists(kitDir);
    }

    private static void writeStereo48kWav(Path file, int frames, float amp, double hz) throws IOException {
        int dataBytes = frames * 4;
        var out = java.nio.ByteBuffer.allocate(44 + dataBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        out.put((byte) 'R').put((byte) 'I').put((byte) 'F').put((byte) 'F');
        out.putInt(36 + dataBytes);
        out.put((byte) 'W').put((byte) 'A').put((byte) 'V').put((byte) 'E');
        out.put((byte) 'f').put((byte) 'm').put((byte) 't').put((byte) ' ');
        out.putInt(16);
        out.putShort((short) 1);
        out.putShort((short) 2);
        out.putInt(48_000);
        out.putInt(48_000 * 4);
        out.putShort((short) 4);
        out.putShort((short) 16);
        out.put((byte) 'd').put((byte) 'a').put((byte) 't').put((byte) 'a');
        out.putInt(dataBytes);
        double step = 2.0 * Math.PI * hz / 48_000.0;
        for (int i = 0; i < frames; i++) {
            short sample = (short) Math.round(amp * Math.sin(step * i) * 32767.0);
            out.putShort(sample);
            out.putShort(sample);
        }
        Files.write(file, out.array());
    }

    private void mount(StudioSettings settings, boolean installTheme, Path fixturesDir, String title,
                       boolean wallClock, DriveScenarioMain.FreeplayOptions freeplay, Path driveHome) {
        if (installTheme) ThemeSupport.installStandaloneTheme();
        fakeChordPulse = new FakeChordPulseApi();
        runtime = StudioApp.assembleCockpit(
                settings, fakeChordPulse, new FakeMrtApi(), new FakeMusicCoCaBridge(),
                new FakeFm9ToneService(), new LlmClientHandle(null), null, null,
                ProgressionCorpus.loadBuiltInFallback(), new FavoritesStore(root.resolve("favorites.json")),
                Path.of(settings.promptIndexDbPath()), List.of(), Path.of(settings.a2aPresetsDir()),
                new RealLoopLibraryRepository(Path.of(settings.realLoopsDir()), List.of(),
                        root.resolve("real-loops-favorites.json")),
                "SIM", true, true, null, root);
        if (isClosing()) {
            return;
        }
        if (title == null) {
            tabs = runtime.buildOffscreenTabs();
            runtime.switchToPerfHook().set(() -> tabs.setSelectedComponent(runtime.performancePanel()));
            runtime.switchToFm9RigHook().set(() -> tabs.setSelectedComponent(runtime.fm9RigTab()));
        } else {
            runtime.studioMixerTab().restrictToSimulation();
            frame = runtime.buildFrame(title, null);
            discardFrame = frame.ownDisposal(this::close);
            tabs = frame.tabs();
            newEngine(fixturesDir, StudioApp.DISPLAY_NAME, wallClock, freeplay, driveHome);
            frame.setVisible(true);
            if (!frame.isShowing() || !tabs.isShowing()) throw new IllegalStateException("Simulator is not visible");
        }
    }

    FakeChordPulseApi fakeChordPulse() {
        return fakeChordPulse;
    }

    public StudioRuntime runtime() {
        return runtime;
    }

    public JTabbedPane offscreenTabs() {
        if (frame != null) throw new IllegalStateException("The simulator is windowed");
        return tabs;
    }

    StudioFrame frame() {
        return frame;
    }

    DriveEngine engine() {
        return engine;
    }

    public Path root() {
        return root;
    }

    public synchronized DriveEngine newEngine(Path fixturesDir, String appDisplayName) {
        return newEngine(fixturesDir, appDisplayName, false);
    }

    public synchronized DriveEngine newEngine(Path fixturesDir, String appDisplayName, boolean wallClock) {
        return newEngine(fixturesDir, appDisplayName, wallClock, null, null);
    }

    synchronized DriveEngine newEngine(Path fixturesDir, String appDisplayName, boolean wallClock,
                                       DriveScenarioMain.FreeplayOptions freeplay, Path driveHome) {
        if (closing || engine != null) {
            throw new IllegalStateException("Simulator clock is closed or already claimed");
        }
        engine = wallClock
                ? StudioDriveHost.wallClockEngine(this, fixturesDir, appDisplayName)
                : StudioDriveHost.simEngine(this, fixturesDir, appDisplayName, freeplay, driveHome);
        return engine;
    }

    @Override
    public void close() {
        if (SwingUtilities.isEventDispatchThread()) closeOnEdt();
        else new CockpitShutdown(this::closeOnEdt).run();
    }

    private synchronized boolean isClosing() {
        return closing;
    }

    private void closeOnEdt() {
        boolean stillMounting;
        synchronized (this) {
            closing = true;
            stillMounting = mounting;
        }
        if (stillMounting) {
            throw new IllegalStateException("Simulator shutdown pending assembly completion");
        }
        if (engine != null) {
            engine.close();
            var drained = engine.holdsDrained().toCompletableFuture();
            if (!drained.isDone()) {
                // We may be inside a secondary loop in the very press/release we
                // must wait for. Do not consume the one-shot disposal task yet.
                if (!deferred) {
                    deferred = true;
                    drained.thenRun(() -> {
                        if (SwingUtilities.isEventDispatchThread()) {
                            close();
                        } else {
                            SwingUtilities.invokeLater(this::close);
                        }
                    });
                }
                throw new IllegalStateException("Simulator shutdown pending input recovery");
            }
        }
        shutdown.run();
    }

    private void shutdownOnEdt() {
        AutoCloseable attached;
        synchronized (this) {
            attached = extraCloseable;
        }
        try (storage) {
            CockpitShutdown.all(attached,
                    discardFrame == null ? null : discardFrame::run,
                    runtime == null ? null : runtime.shutdownAll()::run);
            if (rollbackFailed) throw new IllegalStateException("Incomplete assembly rollback");
            if (deleteRootOnClose) storage.remove();
        } catch (IOException e) {
            throw new UncheckedIOException("Incomplete simulator storage cleanup", e);
        } finally {
            disposed.complete(null);
        }
    }
}
