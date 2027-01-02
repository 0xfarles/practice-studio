package com.studio.app.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.studio.drive.DriveEngine;
import com.studio.drive.scenario.Step;
import com.studio.mixer.LivePcmStreamRing;
import com.studio.mixer.ui.StudioMixerTabPanel;

class DrivePhysicalHoldTest {
    @Test
    void releasingAutomationPreservesButtonAndKeyInput(@TempDir Path dir) throws Exception {
        StudioMixerTabPanel[] panel = new StudioMixerTabPanel[1];
        SwingUtilities.invokeAndWait(() ->
                panel[0] = new StudioMixerTabPanel(dir, new LivePcmStreamRing(), on -> {}, true));
        var mixer = panel[0];
        try (var engine = new DriveEngine(new DriveEngine.Config().roots(List.of(mixer))
                .adapters(List.of(new MixerDriveAdapter(mixer))))) {
            var client = engine.connect("agent");
            SwingUtilities.invokeAndWait(() -> mixer.setGiveMeSpaceButtonHeld(true));
            var target = Map.<String, Object>of("target", "mixer.space.hold");
            engine.step(Step.of("ui.press", target), client);
            engine.step(Step.of("ui.release", target), client);
            assertTrue(mixer.isGiveMeSpaceHeld());
            SwingUtilities.invokeAndWait(() -> mixer.setGiveMeSpaceButtonHeld(false));
            assertEquals(true, engine.step(Step.of("ui.press", target), client).get("ok"));
            SwingUtilities.invokeAndWait(() -> mixer.setGiveMeSpaceKeyHeld(true));
            assertEquals(true, engine.step(Step.of("ui.release", target), client).get("ok"));
            assertTrue(mixer.isGiveMeSpaceHeld());
        } finally {
            SwingUtilities.invokeAndWait(mixer::close);
        }
    }

    @Test
    void timedOutMixerReleaseRestoresTheActualPcm(@TempDir Path dir) throws Exception {
        try (var sim = DriveSimFixture.assemble(dir.resolve("app"), false, true)) {
            var mixer = sim.runtime().studioMixerTab();
            var gate = new CountDownLatch(1);
            try (var engine = new DriveEngine(new DriveEngine.Config()
                    .roots(List.of(sim.offscreenTabs())).fixturesDir(DriveTestSupport.FIXTURES)
                    .adapters(List.of(new MixerDriveAdapter(mixer))).leases(650, 5000).edtTimeoutMs(150))) {
                var client = engine.connect("recovery");
                assertEquals(true, engine.loadFixture("mixer.separated-stems", client).get("ok"));
                var target = Map.<String, Object>of("target", "mixer.space.hold");
                var advance = Step.of("audio.advance", Map.of("frames", 48000));
                var baseline = engine.sequence(List.of(
                        Step.of("ui.select", Map.of("target", "studio.tabs", "option", "mixer")),
                        Step.of("measure.capture", Map.of("as", "baseline", "frames", 48000))), client);
                assertEquals("completed_unverified", baseline.result());
                assertEquals(true, engine.step(Step.of("ui.press", target), client).get("ok"));
                engine.step(advance, client);
                assertEquals(-12.0, engine.observe().get("mixer.space.currentOffsetDb"));
                SwingUtilities.invokeLater(() -> {
                    try {
                        gate.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                try {
                    assertEquals("pending", engine.step(Step.of("ui.release", target), client).get("cleanup"));
                    assertEquals(true, engine.status().get("degraded"));
                } finally {
                    gate.countDown();
                }
                SwingUtilities.invokeAndWait(() -> assertFalse(mixer.isGiveMeSpaceHeld()));
                var recovered = engine.sequence(List.of(advance,
                        Step.of("measure.capture", Map.of("as", "after", "frames", 48000)),
                        Step.of("assert.unchanged", Map.of("from", "baseline", "to", "after",
                                "taps", List.of("model.left", "model.right", "monitor.left", "monitor.right"),
                                "match", "bitExact"))), client);
                assertTrue(recovered.passed(), () -> String.valueOf(recovered.failure()));
                assertEquals(baseline.captures().get("baseline").id(), recovered.captures().get("baseline").id());
                assertEquals(0.0, engine.observe().get("mixer.space.currentOffsetDb"));
            }
        }
    }

    @Test
    void interactiveBurstRecoversOffline(@TempDir Path dir) throws Exception {
        for (int count : List.of(511, 512, 2048)) {
            try (var sim = DriveSimFixture.assemble(dir.resolve("burst-" + count), false, true)) {
                burst(sim.newEngine(DriveTestSupport.FIXTURES, null), count);
            }
        }
    }

    static void burst(DriveEngine engine, int count) {
        try (var client = engine.connect("burst")) {
            var target = Map.<String, Object>of("target", "mixer.space.hold");
            var down = Step.of("ui.press", target);
            var up = Step.of("ui.release", target);
            var advance = Step.of("audio.advance", Map.of("frames", 48000));
            java.util.function.Consumer<Step> apply = step -> {
                var result = engine.step(step, client);
                assertEquals(true, result.get("ok"), result::toString);
                if (step == up) assertEquals("released", result.get("cleanup"));
            };
            assertEquals(true, engine.loadFixture("mixer.separated-stems", client).get("ok"));
            apply.accept(Step.of("ui.select", Map.of("target", "studio.tabs", "option", "mixer")));
            var base = engine.sequence(List.of(Step.of("measure.capture",
                    Map.of("as", "base", "frames", 48000))), client).captures().get("base");
            apply.accept(down);
            apply.accept(advance);
            assertEquals(-12.0, engine.observe().get("mixer.space.currentOffsetDb"));
            apply.accept(up);
            for (int i = 0; i < count; i++) {
                apply.accept(down);
                apply.accept(up);
            }
            assertEquals(96000L, engine.status().get("frame"));
            assertEquals(List.of(), engine.status().get("holds"));
            var late = engine.sequence(List.of(advance, advance, Step.of("measure.capture",
                    Map.of("as", "late", "frames", 48000))), client).captures().get("late");
            assertEquals(240000L, engine.status().get("frame"));
            base.taps().keySet().forEach(t -> assertArrayEquals(base.tap(t), late.tap(t), t + " " + count));
            assertEquals(false, engine.observe().get("mixer.space.held"));
        }
    }

    @Test
    void parameterBurstBeyondQueueCapacityAppliesExactDepthAndReconcilesSliders(@TempDir Path dir) throws Exception {
        for (int count : List.of(1024, 4096)) {
            try (var sim = DriveSimFixture.assemble(dir.resolve("param-" + count), false, true)) {
                var mixer = sim.runtime().studioMixerTab();
                parameterBurst(sim.newEngine(DriveTestSupport.FIXTURES, null), mixer, count);
            }
        }
    }

    static void parameterBurst(DriveEngine engine, StudioMixerTabPanel mixer, int count) throws Exception {
        try (var client = engine.connect("param-burst")) {
            assertEquals(true, engine.loadFixture("mixer.separated-stems", client).get("ok"));
            assertEquals(true, engine.step(Step.of("ui.select",
                    Map.of("target", "studio.tabs", "option", "mixer")), client).get("ok"));
            var base = engine.sequence(List.of(Step.of("measure.capture",
                    Map.of("as", "base", "frames", 48000))), client).captures().get("base");

            for (int i = 0; i < count; i++) {
                int depth = (i % 2 == 0) ? -6 : -24;
                assertEquals(true, engine.step(Step.of("ui.set",
                        Map.of("target", "mixer.space.depth", "value", depth)), client).get("ok"));
            }
            assertEquals(true, engine.step(Step.of("ui.set",
                    Map.of("target", "mixer.space.depth", "value", -9)), client).get("ok"));
            assertEquals(true, engine.step(Step.of("assert.ui",
                    Map.of("target", "mixer.space.depth", "value", -9)), client).get("ok"));

            var advance = Step.of("audio.advance", Map.of("frames", 48000));
            var target = Map.<String, Object>of("target", "mixer.space.hold");
            var report = engine.sequence(List.of(
                    Step.of("ui.press", target),
                    advance,
                    Step.of("measure.capture", Map.of("as", "held", "frames", 48000)),
                    Step.of("assert.changeDb", Map.of("from", "base", "to", "held",
                            "tap", "model.left", "expectDb", -9.0, "toleranceDb", 0.05)),
                    Step.of("ui.release", target),
                    advance,
                    Step.of("measure.capture", Map.of("as", "recovered", "frames", 48000)),
                    Step.of("assert.unchanged", Map.of("from", "base", "to", "recovered",
                            "taps", List.of("model.left", "model.right", "monitor.left", "monitor.right"),
                            "match", "bitExact"))
            ), client);
            assertTrue(report.passed(), () -> report.failedStep() + " " + report.failure());
            assertEquals(-9.0, engine.observe().get("mixer.space.depthDb"));
            assertEquals(0L, mixer.engine().droppedCommandCount());

            // Cross-control verification after another >1,024 unrendered slider changes.
            for (int i = 0; i < 1024; i++) {
                assertEquals(true, engine.step(Step.of("ui.set",
                        Map.of("target", "mixer.space.attack", "value", 200 + (i % 400))), client).get("ok"));
            }
            assertEquals(true, engine.step(Step.of("ui.click",
                    Map.of("target", "mixer.master.model.mute")), client).get("ok"));
            assertEquals(true, engine.observe().get("mixer.master.muted"));
            assertEquals(true, engine.step(Step.of("ui.click",
                    Map.of("target", "mixer.master.model.mute")), client).get("ok"));
            assertEquals(false, engine.observe().get("mixer.master.muted"));

            // Telemetry slider reconciliation: if engine state changes directly, refresh reconciles UI
            // so a subsequent identical ui.set(-9) fires changed=true and restores -9 dB.
            SwingUtilities.invokeAndWait(() -> {
                mixer.engine().configureGiveMeSpace(-24.0, null, null);
                mixer.refreshTelemetryUi();
            });
            assertEquals(true, engine.step(Step.of("assert.ui",
                    Map.of("target", "mixer.space.depth", "value", -24)), client).get("ok"));
            var retry = engine.step(Step.of("ui.set",
                    Map.of("target", "mixer.space.depth", "value", -9)), client);
            assertEquals(true, retry.get("ok"));
            assertEquals(true, ((Map<?, ?>) ((Map<?, ?>) retry.get("stages")).get("dispatched")).get("changed"));
            engine.step(advance, client);
            assertEquals(-9.0, engine.observe().get("mixer.space.depthDb"));
        }
    }

    @Test
    void panelCloseUnregistersDispatcherEvenWhenPropertyListenerThrows(@TempDir Path dir) throws Exception {
        var previous = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var activeDispatchers = java.util.concurrent.ConcurrentHashMap.<java.awt.KeyEventDispatcher>newKeySet();
        var watchManager = new java.awt.DefaultKeyboardFocusManager() {
            @Override
            public void addKeyEventDispatcher(java.awt.KeyEventDispatcher dispatcher) {
                if (dispatcher != null) activeDispatchers.add(dispatcher);
                super.addKeyEventDispatcher(dispatcher);
            }

            @Override
            public void removeKeyEventDispatcher(java.awt.KeyEventDispatcher dispatcher) {
                if (dispatcher != null) activeDispatchers.remove(dispatcher);
                super.removeKeyEventDispatcher(dispatcher);
            }
        };
        SwingUtilities.invokeAndWait(() ->
                java.awt.KeyboardFocusManager.setCurrentKeyboardFocusManager(watchManager));
        try {
            var sim = DriveSimFixture.assemble(dir.resolve("fault-close"), false, true);
            var mixer = sim.runtime().studioMixerTab();
            sim.newEngine(DriveTestSupport.FIXTURES, null);
            assertEquals(2, activeDispatchers.size());
            SwingUtilities.invokeAndWait(() -> {
                mixer.setGiveMeSpaceButtonHeld(true);
                java.util.Objects.requireNonNull(findById(mixer, "mixer.space.status"), "mixer.space.status")
                        .addPropertyChangeListener("text", ev -> {
                            throw new IllegalStateException("simulated listener fault");
                        });
            });
            assertThrows(IllegalStateException.class, sim::close);
            assertEquals(0, activeDispatchers.size(), "Global KeyEventDispatchers must be removed despite listener throw");
            assertTrue(java.nio.file.Files.exists(sim.root()), "Terminal cleanup failure retains root fail-closed");
        } finally {
            SwingUtilities.invokeAndWait(() ->
                    java.awt.KeyboardFocusManager.setCurrentKeyboardFocusManager(previous));
        }
    }

    private static java.awt.Component findById(java.awt.Container root, String id) {
        if (id.equals(com.studio.drive.DriveIds.idOf(root))) return root;
        for (java.awt.Component child : root.getComponents()) {
            if (id.equals(com.studio.drive.DriveIds.idOf(child))) return child;
            if (child instanceof java.awt.Container c) {
                java.awt.Component found = findById(c, id);
                if (found != null) return found;
            }
        }
        return null;
    }
}
