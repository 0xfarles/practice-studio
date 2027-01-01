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
}
