package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.studio.app.StudioApp;
import com.studio.drive.ClientContext;
import com.studio.drive.DriveException;
import com.studio.drive.DriveIds;
import com.studio.drive.scenario.Step;
import com.studio.events.StudioSettings;
import com.studio.fm9.automation.Fm9SceneRemoteConfig;

/** Opt in with -Dtest=DriveWindowIT in a graphical session. A missing display must fail. */
@Timeout(60)
class DriveWindowIT {
    @TempDir Path dir;

    private DriveSimFixture open(String name) throws Exception {
        assertFalse(GraphicsEnvironment.isHeadless(), "The window tier needs a graphical session");
        var request = DriveScenarioMain.parse(new String[]{"--drive=sim", "--drive-name", name,
                "--drive-home", dir.toString(), "--fixtures", FIXTURES.toString()}, true);
        return DriveSimLauncher.open(request, false);
    }

    private static <T> T edt(Callable<T> task) throws Exception {
        var future = new FutureTask<>(task);
        SwingUtilities.invokeLater(future);
        return future.get(5, TimeUnit.SECONDS);
    }

    @Test
    void actualFrameAndRenamedTabsReplayTheSameReviewedScenarios() throws Exception {
        try (var sim = open("rename")) {
            var frame = sim.frame();
            var engine = sim.engine();
            assertEquals("window", engine.status().get("surface"));
            assertThrows(IllegalStateException.class, () -> sim.newEngine(FIXTURES, null));
            edt(() -> {
                assertEquals(StudioApp.DISPLAY_NAME + " [DRIVE SIM] rename", frame.getTitle());
                assertTrue(frame.isShowing());
                assertSame(frame.tabs(), frame.getContentPane());
                assertEquals(7, frame.tabs().getTabCount());
                assertTrue(SwingUtilities.isDescendingFrom(sim.runtime().studioMixerTab(), frame));
                frame.setTitle("Retitled");
                for (int i = 0; i < 7; i++) frame.tabs().setTitleAt(i, "Page " + i);
                return null;
            });
            var first = engine.run(scenario(GIVE_ME_SPACE), Map.of());
            assertTrue(first.passed(), () -> first.failedStep() + " " + first.failure());
            assertEquals("window", first.toManifest().get("surface"));
            assertTrue(edt(() -> sim.runtime().studioMixerTab().isShowing()));
            var depth = engine.run(scenario(GIVE_ME_SPACE_DEPTH), Map.of("depthDb", -12));
            assertTrue(depth.passed(), () -> depth.failedStep() + " " + depth.failure());
            assertEquals(24, captureHashes(first).size());
            assertEquals(captureHashes(first), captureHashes(depth));
        }
        assertNoRoots();
    }

    private static final String HOLD = "mixer.space.hold";
    private static final Step PRESS = Step.of("ui.press", Map.of("target", HOLD));
    private static final Step RELEASE = Step.of("ui.release", Map.of("target", HOLD));
    private static final Step ADVANCE = Step.of("audio.advance", Map.of("frames", 48000));

    private static Step select(String tab) {
        return Step.of("ui.select", Map.of("target", "studio.tabs", "option", tab));
    }

    private static Map<String, Object> apply(DriveSimFixture sim, ClientContext client, Step step) {
        var result = sim.engine().step(step, client);
        assertEquals(true, result.get("ok"), result::toString);
        return result;
    }

    private static void refused(String code, Map<String, Object> result) {
        assertEquals(false, result.get("ok"), result::toString);
        assertEquals(code, ((Map<?, ?>) result.get("error")).get("code"));
        assertFalse(((Map<?, ?>) result.get("stages")).containsKey("dispatched"));
    }

    private static Stream<Component> descendants(Component parent) {
        return parent instanceof Container container
                ? Stream.concat(Stream.of(parent), Stream.of(container.getComponents()).flatMap(DriveWindowIT::descendants))
                : Stream.of(parent);
    }

    private static JComponent hold(DriveSimFixture sim) {
        return (JComponent) descendants(sim.frame()).filter(c -> HOLD.equals(DriveIds.idOf(c))).findFirst().orElseThrow();
    }

    private void assertNoRoots() throws Exception {
        try (var files = Files.list(dir.resolve("sim-data"))) {
            assertEquals(List.of(), files.toList());
        }
    }

    @Test
    void concurrentWindowsKeepStoresControlsAndManualClocksPrivate() throws Exception {
        var sentinel = Files.writeString(dir.resolve("sentinel"), "preserve");
        var home = System.getProperty("user.home");
        var defaults = StudioSettings.defaultDataDir();
        try (var one = open("same"); var two = open("same")) {
            assertNotEquals(one.root(), two.root());
            assertNotEquals(one.engine().status().get("instanceId"), two.engine().status().get("instanceId"));
            for (var sim : List.of(one, two)) {
                var rt = sim.runtime();
                assertEquals(dir.resolve("sim-data"), sim.root().getParent());
                assertEquals(sim.root(), rt.profileManager().store().profilesDir().getParent());
                assertEquals(sim.root(), rt.fm9Controller().fxProfileStore().profilesDir().getParent());
                assertEquals(List.of(sim.root().resolve("real_loops")), rt.realLoopsRepo().scanRoots());
                assertNull(rt.settingsStore());
                edt(() -> {
                    var menu = sim.frame().studioMenuBar();
                    assertFalse(menu.getMenu(0).getItem(3).isEnabled());
                    assertFalse(menu.getMenu(0).getItem(4).isEnabled());
                    assertEquals("empty.sqlite", rt.roulettePanel().captureFilterState().dbFileName());
                    assertTrue(rt.studioMixerTab().isOfflineSimulation());
                    var unsafe = descendants(rt.studioMixerTab()).filter(JButton.class::isInstance)
                            .map(JButton.class::cast).filter(b -> List.of("WAV…", "○ DISARMED", "○ Arm Mon")
                                    .contains(String.valueOf(b.getText()))).toList();
                    assertEquals(6, unsafe.size());
                    assertTrue(unsafe.stream().noneMatch(Component::isEnabled));
                    sim.frame().setSize(1152, 720);
                    return null;
                });
                assertEquals(false, sim.engine().observe().get("mixer.output.armed"));
                assertEquals(false, sim.engine().observe().get("mixer.monitor.armed"));
            }
            one.runtime().realLoopsRepo().toggleFavorite("private");
            assertFalse(two.runtime().realLoopsRepo().isFavorite("private"));
            edt(() -> {
                var remote = one.runtime().fm9Controller().footswitchRemote();
                remote.setConfig(remote.config());
                return null;
            });
            assertTrue(Files.exists(one.root().resolve(Fm9SceneRemoteConfig.DEFAULT_FILE_NAME)));
            assertFalse(Files.exists(two.root().resolve(Fm9SceneRemoteConfig.DEFAULT_FILE_NAME)));
            one.close();
            assertFalse(Files.exists(one.root()));
            assertTrue(edt(() -> two.frame().isShowing()));
            assertEquals(0L, two.engine().status().get("frame"));
            assertTrue(two.engine().run(scenario(GIVE_ME_SPACE), Map.of()).passed());
        }
        // Allow the production placement debounce and outstanding window events to fire.
        var barrier = new CountDownLatch(1);
        edt(() -> {
            var timer = new javax.swing.Timer(650, e -> barrier.countDown());
            timer.setRepeats(false);
            timer.start();
            return null;
        });
        assertTrue(barrier.await(3, TimeUnit.SECONDS));
        assertNoRoots();
        assertEquals("preserve", Files.readString(sentinel));
        assertEquals(home, System.getProperty("user.home"));
        assertEquals(defaults, StudioSettings.defaultDataDir());
    }

    @Test
    void tabChangeReleasesOwnershipAndActualSignalAndHiddenFrameRefusesInput() throws Exception {
        try (var sim = open("tabs"); var client = sim.engine().connect("test")) {
            var engine = sim.engine();
            refused("not_visible", engine.step(PRESS, client));
            assertEquals(true, engine.loadFixture("mixer.separated-stems", client).get("ok"));
            apply(sim, client, select("mixer"));
            apply(sim, client, Step.of("measure.capture", Map.of("as", "base", "frames", 48000)));
            var press = apply(sim, client, PRESS);
            apply(sim, client, ADVANCE);
            assertEquals(-12.0, engine.observe().get("mixer.space.currentOffsetDb"));
            edt(() -> {
                sim.frame().selectPerformanceTab();
                return null;
            });
            assertFalse(edt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
            assertEquals(List.of(), engine.status().get("holds"));
            assertTrue(engine.journal().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && press.get("operationId").equals(e.get("pressOperationId"))));
            assertFalse(client.drainNotices().isEmpty());
            var recovered = engine.sequence(List.of(ADVANCE,
                    Step.of("measure.capture", Map.of("as", "after", "frames", 48000)),
                    Step.of("assert.unchanged", Map.of("from", "base", "to", "after",
                            "taps", List.of("model.left", "model.right", "monitor.left", "monitor.right"),
                            "match", "bitExact"))), client);
            assertTrue(recovered.passed(), () -> String.valueOf(recovered.failure()));
            edt(() -> {
                sim.frame().setVisible(false);
                return null;
            });
            refused("not_visible", engine.step(select("mixer"), client));
        }
    }

    @Test
    void realDocumentModalBlocksOnlyItsOwnerAndAllowsSafetyCleanup() throws Exception {
        try (var other = open("other"); var sim = open("modal");
             var a = sim.engine().connect("a"); var b = other.engine().connect("b")) {
            apply(sim, a, select("mixer"));
            apply(sim, a, PRESS);
            var opened = new CountDownLatch(1);
            var dialog = edt(() -> {
                var d = new JDialog(sim.frame(), "Blocking", Dialog.ModalityType.DOCUMENT_MODAL);
                d.setSize(220, 120);
                d.addWindowListener(new WindowAdapter() {
                    @Override public void windowOpened(WindowEvent event) { opened.countDown(); }
                });
                SwingUtilities.invokeLater(() -> d.setVisible(true));
                return d;
            });
            try {
                assertTrue(opened.await(4, TimeUnit.SECONDS));
                assertTrue(edt(dialog::isShowing));
                refused("blocked_by_modal", sim.engine().step(select("performance"), a));
                apply(sim, a, Step.of("ui.releaseOwnedHolds", Map.of()));
                refused("blocked_by_modal", sim.engine().step(PRESS, a));
                assertFalse(edt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
                assertEquals(List.of(), sim.engine().status().get("holds"));
                apply(other, b, select("mixer"));
                edt(() -> {
                    // Both panels have JVM-wide dispatchers. Neither owns the dialog's key input.
                    var event = new KeyEvent(dialog.getRootPane(), KeyEvent.KEY_PRESSED,
                            System.currentTimeMillis(), 0, KeyEvent.VK_SPACE, ' ');
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().dispatchEvent(event);
                    assertFalse(sim.runtime().studioMixerTab().isGiveMeSpaceHeld());
                    assertFalse(other.runtime().studioMixerTab().isGiveMeSpaceHeld());
                    return null;
                });
            } finally {
                edt(() -> { dialog.dispose(); return null; });
            }
            apply(sim, a, PRESS);
            apply(sim, a, RELEASE);
        }
    }

    @Test
    void focusLossRetiresTheOwnerAndPreservesOrdinaryMouseInputOnExplicitRelease() throws Exception {
        try (var sim = open("focus"); var client = sim.engine().connect("test")) {
            apply(sim, client, select("mixer"));
            var panel = sim.runtime().studioMixerTab();
            edt(() -> {
                mouse(sim, MouseEvent.MOUSE_PRESSED);
                assertTrue(panel.isGiveMeSpaceHeld());
                assertFalse(panel.isAutomatedHoldActive());
                return null;
            });
            apply(sim, client, PRESS);
            apply(sim, client, RELEASE);
            edt(() -> {
                assertTrue(panel.isGiveMeSpaceHeld());
                mouse(sim, MouseEvent.MOUSE_RELEASED);
                assertFalse(panel.isGiveMeSpaceHeld());
                return null;
            });
            apply(sim, client, PRESS);
            edt(() -> {
                assertTrue(panel.isAutomatedHoldActive());
                var frame = sim.frame();
                var loss = new WindowEvent(frame, WindowEvent.WINDOW_LOST_FOCUS);
                for (var listener : frame.getWindowFocusListeners()) listener.windowLostFocus(loss);
                assertFalse(panel.isGiveMeSpaceHeld());
                return null;
            });
            edt(() -> null);
            assertEquals(List.of(), sim.engine().status().get("holds"));
            assertFalse(client.drainNotices().isEmpty());
            apply(sim, client, PRESS);
            apply(sim, client, RELEASE);
        }
    }

    private static void mouse(DriveSimFixture sim, int id) {
        var c = hold(sim);
        c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), 0, 5, 5, 1, false, MouseEvent.BUTTON1));
    }

    @Test
    void componentReplacementNeverReleasesTheNewListenerOrStrandsTheOldHold() throws Exception {
        try (var sim = open("replace"); var client = sim.engine().connect("test")) {
            apply(sim, client, select("mixer"));
            var pressed = apply(sim, client, PRESS);
            var releases = new AtomicInteger();
            edt(() -> {
                var original = hold(sim);
                var parent = original.getParent();
                var replacement = DriveIds.tagHold(new JPanel(), HOLD);
                replacement.addMouseListener(new MouseAdapter() {
                    @Override public void mouseReleased(MouseEvent e) { releases.incrementAndGet(); }
                });
                parent.remove(original);
                parent.add(replacement, BorderLayout.WEST);
                parent.validate();
                return null;
            });
            client.close();
            edt(() -> null);
            assertEquals(0, releases.get());
            assertFalse(edt(() -> sim.runtime().studioMixerTab().isAutomatedHoldActive()));
            assertEquals(List.of(), sim.engine().status().get("holds"));
            assertTrue(sim.engine().journal().stream().anyMatch(e -> "domain_fallback".equals(e.get("cleanup"))
                    && pressed.get("operationId").equals(e.get("pressOperationId"))
                    && "stale_target".equals(((Map<?, ?>) e.get("error")).get("code"))));
        }
    }

    @Test
    void hiddenDisabledAndZeroSizeControlsCannotBePressed() throws Exception {
        try (var sim = open("visibility"); var client = sim.engine().connect("test")) {
            apply(sim, client, select("mixer"));
            edt(() -> {
                var target = hold(sim);
                target.setEnabled(false);
                refused("disabled", sim.engine().step(PRESS, client));
                target.setEnabled(true);
                target.setSize(0, 0);
                refused("not_visible", sim.engine().step(PRESS, client));
                assertFalse(sim.runtime().studioMixerTab().isGiveMeSpaceHeld());
                return null;
            });
            assertEquals(List.of(), sim.engine().status().get("holds"));
        }
    }

    @Test
    void leaseReleasesThroughTheListenerAndOnlyNotifiesItsOwner() throws Exception {
        try (var sim = open("lease"); var client = sim.engine().connect("same");
             var other = sim.engine().connect("same")) {
            apply(sim, client, select("mixer"));
            var released = new CountDownLatch(1);
            edt(() -> {
                hold(sim).addMouseListener(new MouseAdapter() {
                    @Override public void mouseReleased(MouseEvent e) { released.countDown(); }
                });
                return null;
            });
            apply(sim, client, Step.of("ui.press", Map.of("target", HOLD, "holdMs", 400)));
            refused("hold_not_owned", sim.engine().step(RELEASE, other));
            assertTrue(released.await(3, TimeUnit.SECONDS));
            assertFalse(edt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
            assertEquals(List.of(), sim.engine().status().get("holds"));
            assertTrue(client.drainNotices().stream().anyMatch(n -> n.contains("lease_expired")));
            assertEquals(List.of(), other.drainNotices());
        }
    }

    @Test
    void closingAnActiveSequenceCancelsItsWaitAndReleasesThePress() throws Exception {
        try (var sim = open("cancel"); var client = sim.engine().connect("test")) {
            apply(sim, client, select("mixer"));
            var pressed = new CountDownLatch(1);
            edt(() -> {
                hold(sim).addMouseListener(new MouseAdapter() {
                    @Override public void mousePressed(MouseEvent e) { pressed.countDown(); }
                });
                return null;
            });
            var run = java.util.concurrent.CompletableFuture.supplyAsync(() ->
                    sim.engine().sequence(List.of(PRESS, Step.of("await", Map.of("target", "mixer.space.status",
                            "text", "never", "timeoutMs", 5000))), client));
            assertTrue(pressed.await(3, TimeUnit.SECONDS));
            sim.close();
            var report = run.get(3, TimeUnit.SECONDS);
            assertEquals("error", report.result());
            assertTrue(Set.of("cancelled", "not_permitted").contains(report.failureCode()), report.failure()::toString);
            assertEquals(List.of(), sim.engine().status().get("holds"));
            assertFalse(edt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
            assertNoRoots();
        }
    }

    private static Set<Thread> workers() {
        return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName()
                .matches("roulette-io|real-loops-io|studio-.*|fm9-.*|mrt-.*")).collect(Collectors.toSet());
    }

    @Test
    void cancelledInstallationAndInterruptedFrameCloseLeaveNoPrivateData() throws Exception {
        try {
            Thread.currentThread().interrupt();
            assertThrows(InterruptedException.class, () -> open("cancelled"));
            assertNoRoots();
            try (var sim = open("interrupt")) {
                Thread.currentThread().interrupt();
                sim.frame().close();
                assertTrue(Thread.interrupted());
                assertFalse(edt(() -> sim.frame().isDisplayable()));
                assertNoRoots();
            }
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void twentyReplaysCloseFromWindowAndCallerWithoutSurvivingPeersWorkersOrHolds() throws Exception {
        var initial = workers();
        var normal = scenario(GIVE_ME_SPACE);
        Map<String, String> hashes = null;
        for (int i = 0; i < 20; i++) {
            try (var sim = open("cycle")) {
                var engine = sim.engine();
                var report = engine.run(normal, Map.of());
                assertTrue(report.passed(), () -> report.failedStep() + " " + report.failure());
                if (hashes == null) hashes = captureHashes(report);
                assertEquals(hashes, captureHashes(report));
                var client = engine.connect("closing");
                apply(sim, client, PRESS);
                if (i % 2 == 0) {
                    var closed = new CountDownLatch(1);
                    edt(() -> {
                        sim.frame().addWindowListener(new WindowAdapter() {
                            @Override public void windowClosed(WindowEvent e) { closed.countDown(); }
                        });
                        sim.frame().dispatchEvent(new WindowEvent(sim.frame(), WindowEvent.WINDOW_CLOSING));
                        return null;
                    });
                    assertTrue(closed.await(4, TimeUnit.SECONDS));
                    assertFalse(Files.exists(sim.root()));
                }
                sim.close();
                assertFalse(edt(() -> sim.frame().isDisplayable()));
                assertFalse(edt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
                assertThrows(DriveException.class, () -> engine.connect("closed"));
                assertEquals(List.of(), engine.status().get("holds"));
                assertTrue(engine.journal().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                        && client.id().equals(e.get("clientId")) && "released".equals(e.get("cleanup"))));
                assertThrows(DriveException.class, engine::observe);
                assertNoRoots();
                assertStopped(sim);
                var survivors = workers();
                survivors.removeAll(initial);
                for (Thread worker : survivors) worker.join(500);
                survivors.removeIf(t -> !t.isAlive());
                assertTrue(survivors.isEmpty(), survivors::toString);
            }
        }
    }

    @Test
    void interactiveBurstRecoversOnVisibleMixer() throws Exception {
        for (int count : List.of(511, 512, 2048)) {
            try (var sim = open("burst")) {
                DrivePhysicalHoldTest.burst(sim.engine(), count);
            }
        }
    }

    @Test
    void ordinaryMouseBurstDuringAutomationRecoversOnReleaseDisconnectAndExpiry() throws Exception {
        for (String mode : List.of("release", "disconnect", "expiry")) {
            try (var sim = open(mode); var a = sim.engine().connect("A"); var b = sim.engine().connect("B")) {
                var e = sim.engine();
                assertEquals(true, e.loadFixture("mixer.separated-stems", a).get("ok"));
                apply(sim, a, select("mixer"));
                var base = e.sequence(List.of(Step.of("measure.capture",
                        Map.of("as", "base", "frames", 48000))), a).captures().get("base");
                apply(sim, a, mode.equals("expiry")
                        ? Step.of("ui.press", Map.of("target", HOLD, "holdMs", 1000)) : PRESS);
                apply(sim, a, ADVANCE);
                var released = new CountDownLatch(1);
                edt(() -> {
                    var surface = hold(sim);
                    for (int i = 0; i < 512; i++) {
                        for (int id : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
                            surface.dispatchEvent(new MouseEvent(surface, id, System.currentTimeMillis(), 0,
                                    5, 5, 1, false, MouseEvent.BUTTON1));
                        }
                    }
                    assertTrue(sim.runtime().studioMixerTab().isAutomatedHoldActive());
                    surface.addMouseListener(new MouseAdapter() {
                        @Override public void mouseReleased(MouseEvent e) { released.countDown(); }
                    });
                    return null;
                });
                if (mode.equals("release")) apply(sim, a, RELEASE);
                if (mode.equals("disconnect")) a.close();
                assertTrue(released.await(4, TimeUnit.SECONDS));
                assertFalse(edt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
                assertEquals(List.of(), e.status().get("holds"));
                var late = e.sequence(List.of(ADVANCE, Step.of("measure.capture",
                        Map.of("as", "late", "frames", 48000))), b).captures().get("late");
                base.taps().keySet().forEach(t -> assertArrayEquals(base.tap(t), late.tap(t), mode + t));
            }
        }
    }

    @Test
    void negativePublishesLastBlockUntilExplicitReleaseRender() throws Exception {
        try (var sim = open("negative"); var client = sim.engine().connect("continue")) {
            var e = sim.engine();
            var report = e.run(com.studio.drive.scenario.ScenarioParser.parse(
                    NEGATIVE_SCENARIOS.resolve(ALL_BACKING_NEGATIVE)), Map.of());
            assertEquals("rest-intact", report.failedStep());
            assertEquals(192000L, e.status().get("frame"));
            assertEquals(true, e.observe().get("mixer.space.held"));
            assertEquals(List.of(), e.status().get("holds"));
            assertTrue(edt(() -> sim.runtime().studioMixerTab().confirmOfflineHold()
                    && !sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
            var next = e.sequence(List.of(Step.of("measure.capture", Map.of("as", "release", "frames", 48000)),
                    Step.of("measure.capture", Map.of("as", "after", "frames", 48000))), client);
            var base = report.captures().get("baseline");
            for (String tap : base.taps().keySet()) {
                float[] x = base.tap(tap), y = next.captures().get("release").tap(tap);
                assertArrayEquals(x, next.captures().get("after").tap(tap));
                if (tap.startsWith("monitor")) assertArrayEquals(x, y);
                else for (int i = 0; i < x.length; i++) {
                    assertEquals(x[i] * Math.pow(10, -12.0 * (47999-i) / 48000 / 20), y[i], 1e-7);
                }
            }
            assertEquals(false, e.observe().get("mixer.space.held"));
        }
    }

    @Test
    void disconnectInSecondaryLoopCannotRetireOuterPress() throws Exception {
        try (var sim = open("nested"); var a = sim.engine().connect("same"); var b = sim.engine().connect("same")) {
            var e = sim.engine();
            assertEquals(true, e.loadFixture("mixer.separated-stems", a).get("ok"));
            apply(sim, a, select("mixer"));
            var base = e.sequence(List.of(Step.of("measure.capture",
                    Map.of("as", "base", "frames", 48000))), a).captures().get("base");
            var releases = new AtomicInteger();
            var during = new java.util.concurrent.atomic.AtomicReference<Object>();
            edt(() -> {
                var c = hold(sim);
                var original = c.getMouseListeners();
                for (var listener : original) c.removeMouseListener(listener);
                c.addMouseListener(new MouseAdapter() {
                    @Override public void mousePressed(MouseEvent event) {
                        var loop = c.getToolkit().getSystemEventQueue().createSecondaryLoop();
                        SwingUtilities.invokeLater(() -> {
                            try {
                                a.close();
                                during.set(e.status().get("holds"));
                            } finally {
                                loop.exit();
                            }
                        });
                        loop.enter();
                    }
                    @Override public void mouseReleased(MouseEvent event) { releases.incrementAndGet(); }
                });
                for (var listener : original) c.addMouseListener(listener);
                return null;
            });
            var press = e.step(PRESS, a);
            assertEquals(false, press.get("ok"));
            assertEquals("dispatched", ((Map<?, ?>) press.get("error")).get("outcome"));
            assertTrue(((Map<?, ?>) press.get("stages")).containsKey("dispatched"));
            assertTrue(during.get().toString().contains("RELEASE_PENDING"));
            assertEquals(1, releases.get());
            var completed = e.journal().stream().filter(x -> "cleanup_complete".equals(x.get("event"))).toList();
            assertEquals(1, completed.size());
            assertEquals("disconnect", completed.getFirst().get("reason"));
            assertEquals(press.get("operationId"), completed.getFirst().get("pressOperationId"));
            assertEquals(List.of(), e.status().get("holds"));
            var mixer = sim.runtime().studioMixerTab();
            assertTrue(edt(() -> !mixer.isGiveMeSpaceHeld() && !mixer.isAutomatedHoldActive()
                    && mixer.confirmOfflineHold()));
            var late = e.sequence(List.of(ADVANCE, ADVANCE, Step.of("measure.capture",
                    Map.of("as", "late", "frames", 48000))), b).captures().get("late");
            base.taps().keySet().forEach(t -> assertArrayEquals(base.tap(t), late.tap(t)));
            assertEquals(false, e.observe().get("mixer.space.held"));
            assertEquals(true, e.loadFixture("mixer.separated-stems", b).get("ok"));
        }
    }

    @Test
    void closeAheadOfDisconnectCompletesTheSameReleaseBeforeDisposal() throws Exception {
        try (var sim = open("queued"); var client = sim.engine().connect("owner")) {
            var e = sim.engine();
            apply(sim, client, select("mixer"));
            var press = apply(sim, client, PRESS);
            var releases = new AtomicInteger();
            var live = new java.util.concurrent.atomic.AtomicBoolean();
            var close = new FutureTask<Void>(() -> {
                sim.close();
                assertEquals(List.of(), e.status().get("holds"));
                assertEquals(1, releases.get());
                assertTrue(live.get());
                assertFalse(Files.exists(sim.root()));
                return null;
            });
            var disconnect = edt(() -> {
                hold(sim).addMouseListener(new MouseAdapter() {
                    @Override public void mouseReleased(MouseEvent event) {
                        live.set(sim.frame().isDisplayable() && Files.exists(sim.root()));
                        releases.incrementAndGet();
                    }
                });
                SwingUtilities.invokeLater(close);
                var t = Thread.startVirtualThread(client::close);
                awaitQueued(t, "cleanup");
                assertTrue(e.status().get("holds").toString().contains("RELEASE_PENDING"));
                return t;
            });
            close.get(8, TimeUnit.SECONDS);
            assertTrue(disconnect.join(java.time.Duration.ofSeconds(3)));
            edt(() -> null);
            assertEquals(1, releases.get());
            assertEquals(1, e.journal().stream().filter(x -> "cleanup_complete".equals(x.get("event"))
                    && press.get("operationId").equals(x.get("pressOperationId"))).count());
        }
    }

    private static void awaitQueued(Thread thread, String method) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (Stream.of(thread.getStackTrace()).noneMatch(el -> el.getClassName().endsWith("EdtExecutor")
                && el.getMethodName().equals(method)) || thread.getState() != Thread.State.TIMED_WAITING) {
            assertTrue(thread.isAlive() && System.nanoTime() < until, "EDT task was not queued");
            Thread.yield();
        }
    }

    @Test
    void onlyGestureOwnerMayChangeCockpitOrClock() throws Exception {
        try (var sim = open("writer"); var a = sim.engine().connect("same"); var b = sim.engine().connect("same")) {
            var engine = sim.engine();
            assertEquals(true, engine.loadFixture("mixer.separated-stems", a).get("ok"));
            apply(sim, a, select("mixer"));
            apply(sim, a, PRESS);
            apply(sim, a, ADVANCE);
            refused("hold_not_owned", engine.step(RELEASE, b));
            for (var action : List.of(select("performance"),
                    Step.of("ui.set", Map.of("target", "mixer.space.depth", "value", -6)),
                    Step.of("ui.select", Map.of("target", "mixer.space.target", "option", "ALL_BACKING")),
                    Step.of("ui.click", Map.of("target", "mixer.master.model.mute")), PRESS,
                    ADVANCE, Step.of("measure.capture", Map.of("as", "stolen", "frames", 1)))) {
                var denied = engine.step(action, b);
                assertEquals("not_permitted", ((Map<?, ?>) denied.get("error")).get("code"), denied::toString);
            }
            assertEquals(false, engine.loadFixture("mixer.separated-stems", b).get("ok"));
            assertEquals("not_permitted", engine.sequence(List.of(ADVANCE), b).failureCode());
            assertFalse(engine.tree("mixer.space").isEmpty());
            apply(sim, b, Step.of("assert.state", Map.of("path", "mixer.space.held", "equals", true)));
            assertEquals(48000L, engine.status().get("frame"));
            assertEquals(1L, engine.status().get("fixtureGeneration"));
            assertEquals(-12.0, engine.observe().get("mixer.space.currentOffsetDb"));
            assertTrue(edt(() -> sim.runtime().studioMixerTab().isAutomatedHoldActive()));
            assertTrue(a.drainNotices().isEmpty());
            apply(sim, a, RELEASE);
            apply(sim, b, select("performance"));
        }
    }

    private static javax.swing.AbstractButton mute(DriveSimFixture sim) {
        return (javax.swing.AbstractButton) descendants(sim.frame())
                .filter(c -> "mixer.master.model.mute".equals(DriveIds.idOf(c))).findFirst().orElseThrow();
    }

    @Test
    void ordinaryInteractionAtFrameZeroDoesNotCertifyCleanState() throws Exception {
        try (var sim = open("ordinary")) {
            var e = sim.engine();
            edt(() -> {
                sim.frame().tabs().setSelectedComponent(sim.runtime().studioMixerTab());
                mute(sim).doClick(0);
                return null;
            });
            assertEquals(true, e.observe().get("mixer.master.muted"));
            assertEquals(0L, e.status().get("frame"));
            assertEquals(false, e.status().get("cleanStart"));
            assertTrue(e.run(scenario(GIVE_ME_SPACE), Map.of()).passed());
            assertEquals(false, e.observe().get("mixer.master.muted"));
        }
    }

    @Test
    void disconnectCancelsQueuedMutationsButDoesNotUndoDispatchedClick() throws Exception {
        try (var sim = open("disconnect"); var owner = sim.engine().connect("same")) {
            var e = sim.engine();
            assertEquals(true, e.loadFixture("mixer.separated-stems", owner).get("ok"));
            apply(sim, owner, select("mixer"));
            apply(sim, owner, Step.of("measure.capture", Map.of("as", "base", "frames", 48000)));
            var clicks = new AtomicInteger();
            edt(() -> { mute(sim).addActionListener(event -> clicks.incrementAndGet()); return null; });
            var click = Step.of("ui.click", Map.of("target", "mixer.master.model.mute"));
            for (var op : List.of(click, select("performance"), ADVANCE, PRESS,
                    Step.of("ui.set", Map.of("target", "mixer.space.depth", "value", -6)),
                    Step.of("setup.fixture", Map.of("name", "mixer.separated-stems")))) {
                var b = e.connect("same");
                var result = new FutureTask<Map<String,Object>>(() -> op.op().equals("setup.fixture")
                        ? e.loadFixture("mixer.separated-stems", b) : e.step(op, b));
                edt(() -> {
                    var thread = Thread.startVirtualThread(result);
                    awaitQueued(thread, "call");
                    b.close();
                    return null;
                });
                var entry = result.get(3, TimeUnit.SECONDS);
                assertEquals(false, entry.get("ok"), entry::toString);
                assertEquals("cancelled", ((Map<?, ?>) entry.get("error")).get("code"), entry::toString);
                assertEquals("not_started", ((Map<?, ?>) entry.get("error")).get("outcome"), entry::toString);
                assertTrue(e.journal().stream().noneMatch(event -> "cleanup_complete".equals(event.get("event"))));
                assertFalse(((Map<?, ?>) entry.getOrDefault("stages", Map.of())).containsKey("dispatched"));
            }
            assertEquals(0, clicks.get());
            assertEquals(48000L, e.status().get("frame"));
            assertEquals(1L, e.status().get("fixtureGeneration"));
            assertEquals(false, e.observe().get("mixer.master.muted"));
            apply(sim, owner, Step.of("assert.nonSilent", Map.of("capture", "base",
                    "taps", List.of("model.left"), "minRmsDb", -40)));
            var last = e.connect("same");
            edt(() -> { mute(sim).addActionListener(event -> last.close()); return null; });
            var completed = apply(sim, last, click);
            assertTrue(((Map<?, ?>) completed.get("stages")).containsKey("dispatched"));
            assertEquals(1, clicks.get());
            assertEquals(true, e.observe().get("mixer.master.muted"));
        }
    }

    @Test
    void savedPassingSequenceIncludesAutomaticReleaseInOrderButDoesNotReplayIt() throws Exception {
        try (var sim = open("evidence"); var a = sim.engine().connect("A")) {
            var e = sim.engine();
            assertEquals(true, e.loadFixture("mixer.separated-stems", a).get("ok"));
            apply(sim, a, select("mixer"));
            var report = e.sequence(com.studio.drive.scenario.ScenarioParser.parseSequence("""
                    [{"op":"ui.press","target":"mixer.space.hold"},{"op":"audio.advance","frames":48000},
                     {"op":"ui.select","target":"studio.tabs","option":"performance"},
                     {"op":"audio.advance","frames":48000},
                     {"op":"assert.state","path":"mixer.space.held","equals":false}]
                    """, "sequence"), a);
            assertTrue(report.passed(), () -> String.valueOf(report.failure()));
            assertEquals(1, report.cleanup().size());
            var release = report.cleanup().getFirst();
            assertEquals("surface_hidden", release.get("reason"));
            assertEquals("cleanup_complete", release.get("event"));
            assertEquals("released", release.get("cleanup"));
            assertEquals(report.steps().getFirst().get("operationId"), release.get("pressOperationId"));
            assertEquals(report.runId(), release.get("runId"));
            assertEquals(a.id(), release.get("clientId"));
            assertThrows(UnsupportedOperationException.class, () -> release.clear());
            var path = dir.resolve("published");
            com.studio.drive.evidence.EvidenceWriter.write(path, report, e.redactor(),
                    new com.studio.drive.evidence.EvidenceWriter.Options(false, "test", null));
            var events = Files.readAllLines(path.resolve("steps.jsonl"));
            assertEquals(6, events.size());
            assertTrue(events.get(3).contains(release.get("operationId").toString()));
            assertFalse(Files.readString(path.resolve("commands.json")).contains("ui.release"));
        }
    }

    @Test
    void focusAndDisconnectCompletionsSurviveRunFinalization() throws Exception {
        for (boolean disconnect : List.of(false, true)) {
            try (var sim = open("auto"); var a = sim.engine().connect("A")) {
                var e = sim.engine();
                apply(sim, a, select("mixer"));
                edt(() -> {
                    mute(sim).addActionListener(event -> {
                        if (disconnect) a.close();
                        else for (var listener : sim.frame().getWindowFocusListeners()) {
                            listener.windowLostFocus(new WindowEvent(sim.frame(), WindowEvent.WINDOW_LOST_FOCUS));
                        }
                    });
                    return null;
                });
                var report = e.sequence(List.of(PRESS,
                        Step.of("ui.click", Map.of("target", "mixer.master.model.mute")),
                        ADVANCE, ADVANCE), a);
                assertEquals(1, report.cleanup().size(), report.cleanup()::toString);
                var completion = report.cleanup().getFirst();
                assertEquals(disconnect ? "disconnect" : "focus_lost", completion.get("reason"));
                assertEquals("released", completion.get("cleanup"));
                assertEquals(report.steps().getFirst().get("operationId"), completion.get("pressOperationId"));
            }
        }
    }

    private static final class FailingFocusManager extends java.awt.DefaultKeyboardFocusManager {
        String failAdd, failRemove;

        @Override public void addKeyEventDispatcher(java.awt.KeyEventDispatcher key) {
            super.addKeyEventDispatcher(key);
            if (failAdd != null && key.getClass().getName().startsWith(failAdd)) {
                throw new IllegalStateException("injected registration failure");
            }
        }

        @Override public void removeKeyEventDispatcher(java.awt.KeyEventDispatcher key) {
            if (failRemove != null && key.getClass().getName().startsWith(failRemove)) {
                failRemove = null;
                throw new IllegalStateException("injected removal failure");
            }
            super.removeKeyEventDispatcher(key);
        }

        long active() {
            var dispatchers = getKeyEventDispatchers();
            return dispatchers == null ? 0 : dispatchers.stream()
                    .filter(k -> k.getClass().getName().startsWith("com.studio.")).count();
        }
    }

    private static void noLeaks(FailingFocusManager manager, Set<Thread> initial) throws Exception {
        if (manager != null) assertEquals(0L, edt(manager::active));
        assertTrue(edt(() -> Stream.of(java.awt.Window.getWindows()).noneMatch(java.awt.Window::isDisplayable)));
        var extra = workers();
        extra.removeAll(initial);
        for (var t : extra) t.join(1000);
        extra.removeIf(t -> !t.isAlive());
        assertTrue(extra.isEmpty(), extra::toString);
    }

    private static final String PERFORMANCE = "com.studio.app.PerformanceCockpitPanel";
    private static final String MIXER = "com.studio.mixer.ui.StudioMixerTabPanel";

    @Test
    void partialAssemblyUnwindsResourcesEvenWhenDispatcherRegistrationThrowsAfterAdding() throws Exception {
        var manager = new FailingFocusManager();
        var original = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var initial = workers();
        try {
            edt(() -> { KeyboardFocusManager.setCurrentKeyboardFocusManager(manager); return null; });
            for (String fault : List.of(PERFORMANCE, MIXER, MIXER)) {
                manager.failAdd = fault;
                var failure = assertThrows(java.util.concurrent.ExecutionException.class, () -> open("fault"));
                assertEquals("injected registration failure", failure.getCause().getMessage());
                noLeaks(manager, initial);
                assertNoRoots();
            }
        } finally {
            edt(() -> { KeyboardFocusManager.setCurrentKeyboardFocusManager(original); return null; });
        }
    }

    @Test
    void removalFailureIsSharedByAllOwnersWhileOtherCleanupStillRuns() throws Exception {
        var manager = new FailingFocusManager();
        var original = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var initial = workers();
        try {
            edt(() -> { KeyboardFocusManager.setCurrentKeyboardFocusManager(manager); return null; });
            for (String fault : List.of(PERFORMANCE, MIXER)) {
                var sim = open("failed-close");
                assertEquals(2L, edt(manager::active));
                manager.failRemove = fault;
                var close = new FutureTask<Void>(() -> { sim.frame().close(); return null; });
                var dispose = new FutureTask<Void>(() -> { sim.frame().dispose(); return null; });
                Thread.startVirtualThread(close);
                Thread.startVirtualThread(dispose);
                for (var result : List.of(close, dispose)) {
                    assertInstanceOf(IllegalStateException.class, assertThrows(java.util.concurrent.ExecutionException.class,
                            () -> result.get(8, TimeUnit.SECONDS)).getCause());
                }
                assertThrows(IllegalStateException.class, sim.frame()::close);
                assertThrows(IllegalStateException.class, sim::close);
                assertThrows(IllegalStateException.class, sim.runtime().shutdownAll()::run);
                assertTrue(Files.exists(sim.root().resolve(".sim-owner")));
                assertStopped(sim);
                noLeaks(manager, initial);
            }
        } finally {
            edt(() -> { KeyboardFocusManager.setCurrentKeyboardFocusManager(original); return null; });
        }
    }

    @Test
    void secondaryLoopCloseReportsPendingThenFinishesAfterRelease() throws Exception {
        try (var sim = open("deferred"); var client = sim.engine().connect("a")) {
            apply(sim, client, select("mixer"));
            var pending = new java.util.concurrent.atomic.AtomicBoolean();
            var closed = new CountDownLatch(1);
            edt(() -> {
                sim.frame().addWindowListener(new WindowAdapter() {
                    @Override public void windowClosed(WindowEvent event) { closed.countDown(); }
                });
                hold(sim).addMouseListener(new MouseAdapter() {
                    @Override public void mousePressed(MouseEvent event) {
                        var loop = sim.frame().getToolkit().getSystemEventQueue().createSecondaryLoop();
                        SwingUtilities.invokeLater(() -> {
                            try {
                                sim.frame().dispose();
                            } catch (IllegalStateException expected) {
                                pending.set(Files.exists(sim.root()) && sim.frame().isDisplayable()
                                        && !sim.engine().holdsDrained().toCompletableFuture().isDone());
                            } finally {
                                loop.exit();
                            }
                        });
                        loop.enter();
                    }
                });
                return null;
            });
            assertEquals(false, sim.engine().step(PRESS, client).get("ok"));
            assertTrue(pending.get());
            assertTrue(closed.await(5, TimeUnit.SECONDS));
            sim.close();
            assertFalse(Files.exists(sim.root()));
            assertEquals(List.of(), sim.engine().status().get("holds"));
        }
    }

    @Test
    void interruptedQueuedMountRetainsRollbackUntilSwingCompletes() throws Exception {
        var initial = workers();
        var task = new FutureTask<DriveSimFixture>(() -> open("cancel"));
        edt(() -> {
            var thread = Thread.ofPlatform().start(task);
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (thread.getState() != Thread.State.TIMED_WAITING || Stream.of(thread.getStackTrace())
                    .noneMatch(el -> el.getClassName().equals(DriveSimFixture.class.getName()))) {
                assertTrue(thread.isAlive() && System.nanoTime() < until);
                Thread.yield();
            }
            thread.interrupt();
            return null;
        });
        assertInstanceOf(InterruptedException.class, assertThrows(java.util.concurrent.ExecutionException.class,
                () -> task.get(10, TimeUnit.SECONDS)).getCause());
        assertNoRoots();
        noLeaks(null, initial);
    }

    // Observe actual application timers, including the one running offscreen.
    private static void assertStopped(DriveSimFixture sim) throws Exception {
        for (var resource : Map.of(sim.frame(), "renderClock", sim.runtime().roulettePanel(), "auditionUiTimer",
                sim.runtime().grooveLabTab(), "refresh", sim.runtime().studioMixerTab(), "uiRefreshTimer").entrySet()) {
            var field = resource.getKey().getClass().getDeclaredField(resource.getValue());
            field.setAccessible(true);
            var timer = (javax.swing.Timer) field.get(resource.getKey());
            assertFalse(edt(timer::isRunning), resource.getValue());
        }
    }

    @Test
    void blockedReleaseRetainsPeerAndRootAcrossCloseTimeout() throws Exception {
        try (var sim = open("stall"); var owner = sim.engine().connect("owner")) {
            apply(sim, owner, select("mixer"));
            apply(sim, owner, PRESS);
            var entered = new CountDownLatch(1);
            var resume = new CountDownLatch(1);
            edt(() -> {
                hold(sim).addMouseListener(new MouseAdapter() {
                    @Override public void mouseReleased(MouseEvent event) {
                        entered.countDown();
                        try {
                            if (!resume.await(12, TimeUnit.SECONDS)) throw new IllegalStateException("release stuck");
                        } catch (InterruptedException e) {
                            throw new AssertionError(e);
                        }
                    }
                });
                return null;
            });
            var closing = new FutureTask<Void>(() -> { sim.close(); return null; });
            Thread.startVirtualThread(closing);
            try {
                assertTrue(entered.await(3, TimeUnit.SECONDS));
                assertInstanceOf(IllegalStateException.class, assertThrows(java.util.concurrent.ExecutionException.class,
                        () -> closing.get(8, TimeUnit.SECONDS)).getCause());
                assertTrue(sim.engine().status().get("holds").toString().contains("RELEASE_PENDING"));
                assertTrue(sim.frame().isDisplayable());
                assertTrue(Files.isDirectory(sim.root()));
            } finally {
                resume.countDown();
            }
            sim.frame().close();
            assertFalse(Files.exists(sim.root()));
            assertEquals(List.of(), sim.engine().status().get("holds"));
            assertStopped(sim);
        }
    }

    @Test
    void persistentEntryReleasesEachClosedWindowAndUnwindsFailedOpens() throws Exception {
        var initial = workers();
        var request = DriveScenarioMain.parse(new String[]{"--drive=sim", "--drive-name", "persistent",
                "--drive-home", dir.toString(), "--fixtures", FIXTURES.toString()}, true);
        Path invalid = Files.writeString(dir.resolve("file"), "preserve");
        var bad = DriveScenarioMain.parse(new String[]{"--drive=sim", "--drive-home", invalid.toString()}, true);
        for (int i = 0; i < 4; i++) {
            assertThrows(java.io.IOException.class, () -> DriveSimLauncher.run(bad));
            assertEquals(0, DriveSimLauncher.run(request));
            Path instanceFile = dir.resolve("instances").resolve("persistent.json");
            assertTrue(Files.isRegularFile(instanceFile), "persistent window must publish 0600 instance file");
            assertEquals(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"),
                    Files.getPosixFilePermissions(instanceFile));
            var frame = edt(() -> Stream.of(java.awt.Window.getWindows()).filter(java.awt.Window::isShowing)
                    .filter(com.studio.app.StudioFrame.class::isInstance).map(com.studio.app.StudioFrame.class::cast)
                    .filter(w -> w.getTitle().endsWith("persistent")).findFirst().orElseThrow());
            if (i % 2 == 0) frame.dispose();
            else frame.close();
            assertFalse(Files.exists(instanceFile), "closing persistent window must unlink instance file");
            noLeaks(null, initial);
            assertNoRoots();
        }
        // One-shot scenario replay in a visible window must remain strictly zero-socket (no instance file).
        Path scenarioHome = Files.createDirectory(dir.resolve("scenario-home"));
        var scenarioReq = DriveScenarioMain.parse(new String[]{"--drive=sim", "--drive-name", "oneshot",
                "--drive-home", scenarioHome.toString(), "--fixtures", FIXTURES.toString(),
                "--scenario", SCENARIOS.resolve(GIVE_ME_SPACE).toString()}, true);
        assertEquals(0, DriveSimLauncher.run(scenarioReq));
        assertFalse(Files.exists(scenarioHome.resolve("instances")),
                "one-shot --scenario window replay must remain zero-socket");
        assertEquals("preserve", Files.readString(invalid));
    }

    @Test
    void releaseChecksActualLatchAndRecoversFromCounterCommandAndStaleWatchers() throws Exception {
        try (var sim = open("latch"); var a = sim.engine().connect("A")) {
            var engine = sim.engine();
            var mixer = sim.runtime().studioMixerTab();
            assertEquals(true, engine.loadFixture("mixer.separated-stems", a).get("ok"));
            apply(sim, a, select("mixer"));
            var base = engine.sequence(List.of(Step.of("measure.capture",
                    Map.of("as", "base", "frames", 48000))), a).captures().get("base");
            var before = edt(() -> List.of(sim.frame().getWindowFocusListeners()));
            apply(sim, a, PRESS);
            apply(sim, a, ADVANCE);
            var fault = new MouseAdapter() {
                @Override public void mouseReleased(MouseEvent event) {
                    // A silent later listener counteracts the real release. UI flags alone would lie.
                    mixer.engine().setGiveMeSpaceHeld(true);
                }
            };
            var stale = edt(() -> {
                hold(sim).addMouseListener(fault);
                return Stream.of(sim.frame().getWindowFocusListeners())
                        .filter(listener -> !before.contains(listener)).findFirst().orElseThrow();
            });
            var release = engine.step(RELEASE, a);
            assertEquals(false, release.get("ok"));
            assertEquals("domain_fallback", release.get("cleanup"));
            assertEquals(true, ((Map<?, ?>) release.get("stages")).get("accepted"));
            assertTrue(((Map<?, ?>) release.get("stages")).containsKey("dispatched"));
            assertEquals(List.of(), engine.status().get("holds"));
            edt(() -> { hold(sim).removeMouseListener(fault); return null; });
            var late = engine.sequence(List.of(ADVANCE, Step.of("measure.capture",
                    Map.of("as", "late", "frames", 48000))), a).captures().get("late");
            base.taps().keySet().forEach(t -> assertArrayEquals(base.tap(t), late.tap(t)));
            apply(sim, a, PRESS);
            edt(() -> {
                stale.windowLostFocus(new WindowEvent(sim.frame(), WindowEvent.WINDOW_LOST_FOCUS));
                return null;
            });
            assertTrue(edt(mixer::isAutomatedHoldActive));
            apply(sim, a, RELEASE);
        }
    }

    @Test
    void parameterBurstAppliesExactPcmDepthOnVisibleMixer() throws Exception {
        try (var sim = open("param-burst")) {
            DrivePhysicalHoldTest.parameterBurst(sim.engine(), sim.runtime().studioMixerTab(), 1024);
        }
    }

    @Test
    void interruptedAssemblyInSecondaryLoopUnwindsWorkersDispatchersAndStorage() throws Exception {
        var initial = workers();
        var previous = edt(KeyboardFocusManager::getCurrentKeyboardFocusManager);
        var caller = Thread.currentThread();
        var loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        var activeDispatchers = java.util.concurrent.ConcurrentHashMap.<java.awt.KeyEventDispatcher>newKeySet();
        var watchManager = new java.awt.DefaultKeyboardFocusManager() {
            @Override
            public void addKeyEventDispatcher(java.awt.KeyEventDispatcher dispatcher) {
                if (dispatcher != null) activeDispatchers.add(dispatcher);
                super.addKeyEventDispatcher(dispatcher);
                if (dispatcher != null && dispatcher.getClass().getName().startsWith("com.studio.mixer")) {
                    SwingUtilities.invokeLater(caller::interrupt);
                    var limit = new javax.swing.Timer(4000, ev -> loop.exit());
                    limit.setRepeats(false);
                    limit.start();
                    loop.enter();
                    limit.stop();
                }
            }

            @Override
            public void removeKeyEventDispatcher(java.awt.KeyEventDispatcher dispatcher) {
                if (dispatcher != null) activeDispatchers.remove(dispatcher);
                super.removeKeyEventDispatcher(dispatcher);
            }
        };
        edt(() -> {
            KeyboardFocusManager.setCurrentKeyboardFocusManager(watchManager);
            return null;
        });
        try {
            assertThrows(InterruptedException.class, () -> open("interrupted-mount"));
            Thread.interrupted();
            loop.exit();
            edt(() -> null);
            assertEquals(0, activeDispatchers.size());
            noLeaks(null, initial);
            assertNoRoots();
        } finally {
            loop.exit();
            Thread.interrupted();
            edt(() -> {
                KeyboardFocusManager.setCurrentKeyboardFocusManager(previous);
                return null;
            });
        }
    }

    @Test
    void closeInNestedClickLoopWaitsUntilOuterMutationCompletesBeforeDisposal() throws Exception {
        var initial = workers();
        var sim = open("nested-click");
        var engine = sim.engine();
        var mixer = sim.runtime().studioMixerTab();
        var aliveDuringNestedClose = new java.util.concurrent.atomic.AtomicBoolean();
        var nestedThrew = new java.util.concurrent.atomic.AtomicBoolean();
        try (var client = engine.connect("clicker")) {
            assertEquals(true, engine.loadFixture("mixer.separated-stems", client).get("ok"));
            apply(sim, client, select("mixer"));
            edt(() -> {
                var mute = (javax.swing.AbstractButton) descendants(sim.frame())
                        .filter(c -> "mixer.master.model.mute".equals(DriveIds.idOf(c))).findFirst().orElseThrow();
                mute.addActionListener(ev -> {
                    var loop = mute.getToolkit().getSystemEventQueue().createSecondaryLoop();
                    SwingUtilities.invokeLater(() -> {
                        try {
                            sim.close();
                        } catch (IllegalStateException pending) {
                            nestedThrew.set(true);
                            aliveDuringNestedClose.set(sim.frame().isDisplayable() && Files.isDirectory(sim.root()));
                        } finally {
                            loop.exit();
                        }
                    });
                    loop.enter();
                });
                return null;
            });
            var click = engine.step(Step.of("ui.click", Map.of("target", "mixer.master.model.mute")), client);
            assertEquals(true, click.get("ok"));
            assertTrue(nestedThrew.get());
            assertTrue(aliveDuringNestedClose.get());
            assertTrue(mixer.engine().latestTelemetry().masterMuted());
        }
        edt(() -> null);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (Files.exists(sim.root()) && System.nanoTime() < deadline) {
            edt(() -> null);
            Thread.sleep(15);
        }
        assertFalse(sim.frame().isDisplayable());
        assertFalse(Files.exists(sim.root()));
        noLeaks(null, initial);
        assertNoRoots();
    }

    @Test
    void repeatedReentrantClosePreservesSurfaceHiddenCleanupInVisibleSequence() throws Exception {
        try (var sim = open("rollover"); var client = sim.engine().connect("a")) {
            var engine = sim.engine();
            assertEquals(true, engine.loadFixture("mixer.separated-stems", client).get("ok"));
            apply(sim, client, select("mixer"));
            edt(() -> {
                hold(sim).addMouseListener(new MouseAdapter() {
                    int count;
                    @Override
                    public void mousePressed(MouseEvent ev) {
                        if (++count == 2) {
                            for (int i = 0; i < 2001; i++) {
                                engine.close();
                            }
                        }
                    }
                });
                return null;
            });
            var report = engine.sequence(List.of(PRESS, select("performance"), select("mixer"), PRESS), client);
            assertEquals(List.of(), engine.status().get("holds"));
            assertTrue(report.cleanup().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && "surface_hidden".equals(e.get("reason"))));
            assertTrue(report.cleanup().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && "shutdown".equals(e.get("reason"))));
        }
    }
}
