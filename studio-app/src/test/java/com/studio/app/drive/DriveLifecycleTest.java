package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.studio.drive.scenario.Step;
import com.studio.mixer.BusId;

class DriveLifecycleTest {
    @TempDir Path dir;

    private Set<Thread> workers() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().matches("roulette-io|real-loops-io|studio-wav-looper|studio-drive-hold-lease"))
                .collect(Collectors.toSet());
    }

    @Test
    void twentyCyclesLeaveNoNewApplicationWorkers() throws Exception {
        var original = workers();
        var scenario = scenario(GIVE_ME_SPACE);
        Map<String, String> hashes = null;
        for (int i = 0; i < 20; i++) {
            Path root = dir.resolve("cycle-" + i);
            try (var sim = DriveSimFixture.assemble(root, false, true);
                 var engine = sim.newEngine(FIXTURES, null)) {
                var report = engine.run(scenario, Map.of());
                assertTrue(report.passed(), () -> String.valueOf(report.failure()));
                if (hashes == null) hashes = captureHashes(report);
                assertEquals(hashes, captureHashes(report));
                engine.step(Step.of("ui.press", Map.of("target", "mixer.space.hold")), engine.connect("lease"));
            }
            assertFalse(Files.exists(root));
            var survivors = workers();
            survivors.removeAll(original);
            for (var t : survivors) t.join(500);
            survivors.removeIf(t -> !t.isAlive());
            assertTrue(survivors.isEmpty(), () -> "Surviving workers " + survivors);
        }
    }

    @Test
    void concurrentSimulatorsHaveIndependentStoresAndIdempotentClose() throws Exception {
        Path marker = Files.writeString(dir.resolve("sentinel"), "unchanged");
        try (var first = DriveSimFixture.assemble(dir.resolve("one"), false, true);
             var second = DriveSimFixture.assemble(dir.resolve("two"), false, true)) {
            for (var sim : List.of(first, second)) {
                var fx = sim.runtime().fm9Controller().fxProfileStore().profilesDir();
                assertTrue(fx.getParent().startsWith(sim.root()), "scene remote must also be private");
                assertTrue(sim.runtime().profileManager().store().profilesDir().startsWith(sim.root()));
                Files.createDirectories(fx);
                Files.writeString(fx.resolve("private.txt"), sim.root().getFileName().toString());
            }
            first.close();
            first.close();
            SwingUtilities.invokeAndWait(() -> {});
            assertEquals("two", Files.readString(second.runtime().fm9Controller().fxProfileStore()
                    .profilesDir().resolve("private.txt")));
            assertFalse(Files.exists(first.root()));
        }
        assertEquals("unchanged", Files.readString(marker));
    }

    @Test
    void fixtureResetsAfterDepthDirtyControlsAndFailedRun() throws Exception {
        try (var sim = DriveSimFixture.assemble(dir.resolve("dirty"), false, true);
             var engine = sim.newEngine(FIXTURES, null)) {
            var normal = scenario(GIVE_ME_SPACE);
            var first = engine.run(normal, Map.of());
            assertTrue(first.passed());
            assertTrue(engine.run(scenario(GIVE_ME_SPACE_DEPTH), Map.of("depthDb", -6)).passed());
            var second = engine.run(normal, Map.of());
            assertTrue(second.passed(), () -> String.valueOf(second.failure()));
            assertEquals(captureHashes(first), captureHashes(second));
            var wrong = com.studio.drive.scenario.ScenarioParser.parse(NEGATIVE_SCENARIOS.resolve(ALL_BACKING_NEGATIVE));
            assertEquals("rest-intact", engine.run(wrong, Map.of()).failedStep());
            var client = engine.connect("dirty");
            for (String id : List.of("attack", "release")) {
                assertEquals(true, engine.step(Step.of("ui.set", Map.of(
                        "target", "mixer.space." + id, "value", 100)), client).get("ok"));
            }
            SwingUtilities.invokeAndWait(() -> {
                var mixer = sim.runtime().studioMixerTab().engine();
                mixer.setMasterMuted(true);
                mixer.setBusSoloed(true, BusId.GUITAR);
                mixer.setBusMonitorMuted(true, BusId.DRUMS);
                mixer.setBusTrimDb(-18, BusId.PAD);
                mixer.setMonitorMasterTrimDb(-20);
                mixer.setBusMuted(true, BusId.DRUMS);
            });
            var reset = engine.run(normal, Map.of());
            assertTrue(reset.passed(), () -> String.valueOf(reset.failure()));
            assertEquals(captureHashes(first), captureHashes(reset));
            assertEquals(500.0, engine.observe().get("mixer.space.attackMs"));
            assertEquals(1000.0, engine.observe().get("mixer.space.releaseMs"));
        }
    }

    @Test
    void fixtureGenerationInvalidatesOtherClientsPriorAudio() throws Exception {
        try (var sim = DriveSimFixture.assemble(dir.resolve("generation"), false, true);
             var engine = sim.newEngine(FIXTURES, null)) {
            var a = engine.connect("a");
            var b = engine.connect("b");
            engine.step(Step.of("audio.advance", Map.of("frames", 1)), a);
            assertEquals(false, engine.status().get("cleanStart"));
            engine.loadFixture("mixer.separated-stems", a);
            engine.step(Step.of("measure.capture", Map.of("as", "old", "frames", 100)), a);
            engine.loadFixture("mixer.separated-stems", b);
            assertEquals(false, engine.step(Step.of("assert.nonSilent",
                    Map.of("capture", "old", "taps", List.of("model.left"), "minRmsDb", -40)), a).get("ok"));
        }
    }

    @Test
    void continuingGesturesRepeatWithAnExplicitReleaseWindow() throws Exception {
        try (var sim = DriveSimFixture.assemble(dir.resolve("gestures"), false, true);
             var engine = sim.newEngine(FIXTURES, null)) {
            assertThrows(IllegalStateException.class, () -> sim.newEngine(FIXTURES, null));
            var client = engine.connect("gestures");
            engine.loadFixture("mixer.separated-stems", client);
            engine.step(Step.of("ui.select", Map.of("target", "studio.tabs", "option", "mixer")), client);
            var target = Map.<String, Object>of("target", "mixer.space.hold");
            float[] reference = null;
            for (int i = 0; i < 3; i++) {
                var report = engine.sequence(List.of(
                        Step.of("ui.press", target),
                        Step.of("audio.advance", Map.of("frames", 12000)),
                        Step.of("measure.capture", Map.of("as", "gesture" + i, "frames", 36000)),
                        Step.of("ui.release", target),
                        Step.of("audio.advance", Map.of("frames", 48000))), client);
                assertEquals("completed_unverified", report.result());
                assertEquals(i * 96000L, ((Map<?, ?>) report.before().get("state")).get("mixer.clock.frames"));
                var samples = report.captures().get("gesture" + i).tap("model.left");
                if (reference == null) reference = samples;
                assertArrayEquals(reference, samples);
            }
        }
    }

    @Test
    void cancellationStillCompletesTeardownAndPreservesInterruption() throws Exception {
        Path root = dir.resolve("cancel");
        var sim = DriveSimFixture.assemble(root, false, true);
        try {
            Thread.currentThread().interrupt();
            sim.close();
            assertTrue(Thread.currentThread().isInterrupted());
            assertFalse(Files.exists(root));
        } finally {
            Thread.interrupted();
            sim.close();
        }
    }
}
