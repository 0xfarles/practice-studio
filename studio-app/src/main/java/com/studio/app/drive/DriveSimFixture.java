package com.studio.app.drive;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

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
    private final Path root;
    private final boolean deleteRootOnClose;
    private final CockpitShutdown shutdown = new CockpitShutdown(this::shutdownOnEdt);
    private StudioRuntime runtime;
    private JTabbedPane tabs;
    private StudioFrame frame;
    private DriveEngine engine;
    private boolean closing;

    private DriveSimFixture(Path root, boolean deleteRootOnClose) {
        this.root = root;
        this.deleteRootOnClose = deleteRootOnClose;
    }

    /** Offscreen assembly. Leave theme installation off in a shared test JVM. */
    public static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose)
            throws Exception {
        return assemble(root, installTheme, deleteRootOnClose, null, null);
    }

    static DriveSimFixture window(Path root, boolean installTheme, Path fixturesDir, String name)
            throws Exception {
        return assemble(root, installTheme, true, fixturesDir, StudioApp.DISPLAY_NAME + " [DRIVE SIM] " + name);
    }

    private static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose,
                                             Path fixturesDir, String title) throws Exception {
        root = root.toAbsolutePath().normalize();
        Files.createDirectories(root);
        try (var existing = Files.list(root)) {
            if (Files.isSymbolicLink(root) || existing.findAny().isPresent()) {
                throw new IOException("Simulator needs an empty private directory");
            }
        }
        // Never delete anything unless the exclusive claim succeeded.
        Files.createFile(root.resolve(".sim-owner"));
        var sim = new DriveSimFixture(root, deleteRootOnClose);
        try {
            if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
            StudioSettings settings = sim.prepareStores();
            // Join even on interruption. An abandoned EDT task could install a runtime after cleanup.
            CompletableFuture.runAsync(() -> sim.mount(settings, installTheme, fixturesDir, title), task -> {
                if (SwingUtilities.isEventDispatchThread()) task.run();
                else SwingUtilities.invokeLater(task);
            }).join();
            if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
            return sim;
        } catch (Exception | Error e) {
            try {
                if (sim.runtime == null && deleteRootOnClose) deleteRecursively(root);
                else sim.close();
            } catch (RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private StudioSettings prepareStores() throws IOException {
        Path companion = Files.createDirectory(root.resolve("companion"));
        Path loops = Files.createDirectory(root.resolve("real_loops"));
        Path file = root.resolve("settings.json");
        new ObjectMapper().writeValue(file.toFile(), Map.of(
                "mrt3RepoDir", companion.toString(),
                "realLoopsDir", loops.toString(),
                "promptIndexDbPath", root.resolve("empty.sqlite").toString(),
                "a2aPresetsDir", root.resolve("presets").toString(),
                "helloA2aAppPath", "",
                "jamDeckCorpusPath", root.resolve("corpus").toString()));
        var settings = StudioSettings.loadOrDefault(file);
        if (!companion.toString().equals(settings.mrt3RepoDir())) {
            throw new IOException("Private simulator settings could not be loaded");
        }
        return settings;
    }

    private void mount(StudioSettings settings, boolean installTheme, Path fixturesDir, String title) {
        if (installTheme) ThemeSupport.installStandaloneTheme();
        runtime = StudioApp.assembleCockpit(
                settings, new FakeChordPulseApi(), new FakeMrtApi(), new FakeMusicCoCaBridge(),
                new FakeFm9ToneService(), new LlmClientHandle(null), null, null,
                ProgressionCorpus.loadBuiltInFallback(), new FavoritesStore(root.resolve("favorites.json")),
                Path.of(settings.promptIndexDbPath()), List.of(), Path.of(settings.a2aPresetsDir()),
                new RealLoopLibraryRepository(Path.of(settings.realLoopsDir()), List.of(),
                        root.resolve("real-loops-favorites.json")),
                "SIM", true, true, null, root);
        if (title == null) {
            tabs = runtime.buildOffscreenTabs();
            runtime.switchToPerfHook().set(() -> tabs.setSelectedComponent(runtime.performancePanel()));
            runtime.switchToFm9RigHook().set(() -> tabs.setSelectedComponent(runtime.fm9RigTab()));
        } else {
            runtime.studioMixerTab().restrictToSimulation();
            frame = runtime.buildFrame(title, () -> {
                if (!closing) close();
            });
            tabs = frame.tabs();
            newEngine(fixturesDir, StudioApp.DISPLAY_NAME);
            frame.setVisible(true);
            if (!frame.isShowing() || !tabs.isShowing()) throw new IllegalStateException("Simulator is not visible");
        }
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
        if (closing || engine != null) {
            throw new IllegalStateException("Simulator clock is closed or already claimed");
        }
        engine = StudioDriveHost.simEngine(this, fixturesDir, appDisplayName);
        return engine;
    }

    @Override
    public void close() {
        shutdown.run();
    }

    private void shutdownOnEdt() {
        synchronized (this) {
            closing = true;
        }
        try {
            if (engine != null) engine.close();
        } finally {
            try {
                if (frame != null) {
                    frame.close();
                    frame.dispose();
                }
            } finally {
                if (runtime != null) runtime.shutdownAll().run();
            }
        }
        if (deleteRootOnClose) deleteRecursively(root);
    }

    private static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException | UncheckedIOException e) {
            throw new IllegalStateException("Could not remove simulator data", e);
        }
    }
}
