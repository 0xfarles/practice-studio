package com.studio.app.drive;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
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
import com.studio.app.StudioApp;
import com.studio.app.StudioApp.StudioRuntime;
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
 * or favourite of the user's is read. The seven tabs are mounted on an offscreen root with no
 * window.
 *
 * <p>This is the clean start that scenario runs and tests begin from.
 */
public final class DriveSimFixture implements AutoCloseable {

    private DriveEngine engine;
    private boolean closed;
    private final Path root;
    private final boolean deleteRootOnClose;
    private final StudioRuntime runtime;
    private final JTabbedPane tabs;

    private DriveSimFixture(Path root, boolean deleteRootOnClose, StudioRuntime runtime, JTabbedPane tabs) {
        this.root = root;
        this.deleteRootOnClose = deleteRootOnClose;
        this.runtime = runtime;
        this.tabs = tabs;
    }

    /**
     * Assembles the simulated application under {@code root}, which must be a directory this
     * run may fill and, if {@code deleteRootOnClose}, remove.
     *
     * @param installTheme install the application's look and feel first; leave false inside a
     *                     shared test JVM, where it would change other tests' rendering
     */
    public static DriveSimFixture assemble(Path root, boolean installTheme, boolean deleteRootOnClose)
            throws Exception {
        if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
        root = root.toAbsolutePath().normalize();
        Files.createDirectories(root);
        try (var existing = Files.list(root)) {
            if (Files.isSymbolicLink(root) || existing.findAny().isPresent()) {
                throw new IOException("Simulator needs an empty private directory");
            }
        }
        // Atomically claim even an existing empty root so concurrent assemblies cannot share it.
        Files.createFile(root.resolve(".sim-owner"));
        Path companion = Files.createDirectories(root.resolve("companion"));
        Path realLoops = Files.createDirectories(root.resolve("real_loops"));
        Path settingsFile = root.resolve("settings.json");
        Files.writeString(settingsFile,
                new ObjectMapper().writeValueAsString(Map.of("mrt3RepoDir", companion.toString())));

        StudioRuntime[] runtimeHolder = new StudioRuntime[1];
        JTabbedPane[] tabsHolder = new JTabbedPane[1];
        try {
            assembleOnEdt(root, realLoops, settingsFile, installTheme, runtimeHolder, tabsHolder);
        } catch (Exception | Error e) {
            if (runtimeHolder[0] != null) {
                runtimeHolder[0].shutdownAll().run();
            }
            if (deleteRootOnClose) {
                deleteRecursively(root);
            }
            throw e;
        }
        return new DriveSimFixture(root, deleteRootOnClose, runtimeHolder[0], tabsHolder[0]);
    }

    private static void assembleOnEdt(Path root, Path realLoops, Path settingsFile, boolean installTheme,
                                      StudioRuntime[] runtimeHolder, JTabbedPane[] tabsHolder) throws Exception {
        // Join the installation even on interruption. Deleting the root while a queued EDT
        // task can still start would leave an unowned runtime behind.
        CompletableFuture.runAsync(() -> {
            if (installTheme) {
                ThemeSupport.installStandaloneTheme();
            }
            StudioRuntime rt = StudioApp.assembleCockpit(
                    StudioSettings.loadOrDefault(settingsFile),
                    new FakeChordPulseApi(),
                    new FakeMrtApi(),
                    new FakeMusicCoCaBridge(),
                    new FakeFm9ToneService(),
                    new LlmClientHandle(null),
                    null,
                    null,
                    ProgressionCorpus.loadBuiltInFallback(),
                    new FavoritesStore(root.resolve("favorites.json")),
                    root.resolve("empty.sqlite"),
                    List.of(),
                    root.resolve("presets"),
                    new RealLoopLibraryRepository(realLoops, List.of(), root.resolve("real-loops-favorites.json")),
                    "SIM",
                    true,
                    true,
                    null, root);
            runtimeHolder[0] = rt;
            JTabbedPane offscreen = rt.buildOffscreenTabs();
            rt.switchToPerfHook().set(() -> offscreen.setSelectedComponent(rt.performancePanel()));
            rt.switchToFm9RigHook().set(() -> offscreen.setSelectedComponent(rt.fm9RigTab()));
            tabsHolder[0] = offscreen;
        }, task -> {
            if (SwingUtilities.isEventDispatchThread()) task.run();
            else SwingUtilities.invokeLater(task);
        }).join();
        if (Thread.interrupted()) throw new InterruptedException("Simulator assembly cancelled");
    }

    public StudioRuntime runtime() {
        return runtime;
    }

    /** The seven main tabs with no window behind them. */
    public JTabbedPane offscreenTabs() {
        return tabs;
    }

    public Path root() {
        return root;
    }

    /** Creates a Drive engine over this fixture's offscreen tabs. */
    public synchronized DriveEngine newEngine(Path fixturesDir, String appDisplayName) {
        if (closed || engine != null) {
            throw new IllegalStateException("Simulator clock is closed or already claimed");
        }
        engine = StudioDriveHost.simEngine(this, fixturesDir, appDisplayName);
        return engine;
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        if (engine != null) engine.close();
        runtime.shutdownAll().run();
        if (deleteRootOnClose) {
            deleteRecursively(root);
        }
        closed = true;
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
