package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.FIXTURES;
import static com.studio.app.drive.DriveTestSupport.GIVE_ME_SPACE;
import static com.studio.app.drive.DriveTestSupport.GIVE_ME_SPACE_DEPTH;
import static com.studio.app.drive.DriveTestSupport.GROOVE_MISSING_KIT;
import static com.studio.app.drive.DriveTestSupport.GROOVE_PLAY;
import static com.studio.app.drive.DriveTestSupport.SCENARIOS;
import static com.studio.app.drive.DriveTestSupport.captureHashes;
import static com.studio.app.drive.DriveTestSupport.detail;
import static com.studio.app.drive.DriveTestSupport.scenario;
import static com.studio.app.drive.DriveTestSupport.stages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.DriveEngine;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/**
 * Replays the reviewed scenarios against the real application, fully simulated, each from a
 * clean start: real panels, real listeners, the real mixer engine, and no model, network,
 * window or device.
 */
class DriveScenarioReplayTest {

    @TempDir
    Path tempDir;

    private int runs;

    @Test
    void everyReviewedScenarioPassesFromACleanStartAndWritesEvidence() throws Exception {
        List<Path> files;
        try (Stream<Path> listing = Files.list(SCENARIOS)) {
            files = listing.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertTrue(files.size() >= 4, "expected the reviewed scenarios under " + SCENARIOS.toAbsolutePath());
        for (Path file : files) {
            Scenario scenario = ScenarioParser.parse(file);
            Path evidence = tempDir.resolve("evidence-" + scenario.name());
            RunReport report = run(scenario, Map.of(), null, (engine, r) -> {
                try {
                    EvidenceWriter.write(evidence, r, engine.redactor(),
                            new EvidenceWriter.Options(false, null, null));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            assertEquals(RunReport.PASSED, report.result(),
                    file.getFileName() + " failed at " + report.failedStep() + ": " + report.failure());

            JsonNode manifest = new ObjectMapper().readTree(evidence.resolve("manifest.json").toFile());
            String expectedClock = scenario.requiredClock() == null ? "drive" : scenario.requiredClock();
            assertEquals("passed", manifest.get("result").asText());
            assertEquals("sim", manifest.get("mode").asText());
            assertEquals("offscreen", manifest.get("surface").asText());
            assertEquals(expectedClock, manifest.get("clock").get("mode").asText());
            if ("drive".equals(expectedClock)) {
                assertEquals(48_000, manifest.get("clock").get("sampleRate").asInt());
                assertTrue(manifest.get("fixtures").has("mixer.separated-stems"));
            }
            assertEquals("simulated", manifest.get("audio").asText());
            assertEquals("none", manifest.get("hardware").asText());
            assertFalse(Files.readString(evidence.resolve("manifest.json"))
                    .contains(System.getProperty("user.home")), "no personal path in the manifest");
        }
    }

    @Test
    void giveMeSpaceGoesThroughTheRealControlsAndIsProvenFromAudio() throws Exception {
        RunReport report = run(scenario(GIVE_ME_SPACE), Map.of(), null, null);
        assertEquals(RunReport.PASSED, report.result(), report.failedStep() + ": " + report.failure());

        assertEquals(5, report.counts().get("ui"), "open tab, two target changes, press, release");
        assertEquals(2, report.counts().get("domain"), "the fixture's two setup operations, counted apart");
        assertEquals(18, report.counts().get("assert"));
        for (String window : List.of("attack", "held", "release")) {
            var checked = detail(report, window + "-gain");
            assertTrue(((Number) checked.get("maxAbsoluteError")).doubleValue() <= 1e-7);
        }

        // The press reached the hold surface's own mouse listener.
        Map<String, Object> press = stages(report, "press");
        assertEquals(true, press.get("accepted"));
        assertEquals(1, ((Map<?, ?>) press.get("dispatched")).get("listeners"));
        assertTrue(press.containsKey("observed") && press.get("observed") == null);

        // Engine state was verified after each target change.
        assertEquals(true, stages(report, "engine-all").get("verified"));
        assertEquals(true, stages(report, "engine-drums").get("verified"));

        // The drop is measured from rendered PCM: 12 dB on drums, nothing else moved by a single bit.
        assertEquals(-12.0, ((Number) detail(report, "drums-ducked").get("measuredDb")).doubleValue(), 0.01);
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> untouched =
                (Map<String, Map<String, Object>>) detail(report, "rest-intact").get("taps");
        for (String tap : List.of("model.right", "monitor.left", "monitor.right")) {
            assertEquals(true, untouched.get(tap).get("bitExact"), tap);
        }
        assertEquals(336_000L, ((Number) report.step("back-to-baseline").get("frame")).longValue());
    }

    @Test
    void twoCleanRunsProduceIdenticalAudio() throws Exception {
        Map<String, String> first = captureHashes(run(scenario(GIVE_ME_SPACE), Map.of(), null, null));
        Map<String, String> second = captureHashes(run(scenario(GIVE_ME_SPACE), Map.of(), null, null));
        assertEquals(24, first.size(), "six captures of four taps");
        assertEquals(first, second);
    }

    @Test
    void theDepthSliderSetsTheMeasuredDropAtEachDepth() throws Exception {
        for (double depth : new double[]{-6.0, -12.0, -24.0}) {
            RunReport report = run(scenario(GIVE_ME_SPACE_DEPTH), Map.of("depthDb", depth), null, null);
            assertEquals(RunReport.PASSED, report.result(),
                    depth + " dB failed at " + report.failedStep() + ": " + report.failure());
            assertEquals(depth, report.params().get("depthDb"));
            assertEquals(depth, ((Number) detail(report, "drums-ducked").get("measuredDb")).doubleValue(), 0.01);
        }
    }

    @Test
    void parametersTheDeclarationOrTheSliderCannotTakeAreRefusedBeforeAnythingHappens() throws Exception {
        for (Object bad : new Object[]{-30.0, -6.05, "deep"}) {
            RunReport report = run(scenario(GIVE_ME_SPACE_DEPTH), Map.of("depthDb", bad), null, null);
            assertEquals(RunReport.ERROR, report.result(), String.valueOf(bad));
            assertEquals("invalid_parameter", report.failureCode(), String.valueOf(bad));
            assertTrue(report.steps().isEmpty(), bad + ": nothing ran");
        }
    }

    @Test
    void retitlingEveryTabDoesNotChangeTheResult() throws Exception {
        // Rename rehearsal: tabs are selected by stable key, so display titles are free to change.
        RunReport report = run(scenario(GIVE_ME_SPACE), Map.of(), fixture -> onEdt(() -> {
            JTabbedPane tabs = fixture.offscreenTabs();
            for (int i = 0; i < tabs.getTabCount(); i++) {
                tabs.setTitleAt(i, "Renamed " + i);
            }
        }), null);
        assertEquals(RunReport.PASSED, report.result(), report.failedStep() + ": " + report.failure());
    }

    @Test
    void aSimulatorRunNeverArmsAnOutputAndTheTabsCarryTheStableKeys() throws Exception {
        run(scenario(GIVE_ME_SPACE), Map.of(), null, (engine, report) -> {
            Map<String, Object> state = engine.observe("mixer.output", "mixer.monitor");
            assertEquals(false, state.get("mixer.output.armed"));
            assertEquals(false, state.get("mixer.monitor.armed"));

            List<Map<String, Object>> tabs = engine.tree("studio.tabs");
            assertEquals(1, tabs.size());
            assertEquals(List.of("performance", "roulette", "realloops", "jamdeck", "fm9rig", "groove", "mixer"),
                    tabs.get(0).get("choices"));
            assertEquals("mixer", tabs.get(0).get("value"));
        });
    }

    @Test
    void grooveLabScenariosPassTwentyConsecutiveWallClockRunsAndPreserveSourceIsolation() throws Exception {
        Scenario playScenario = scenario(GROOVE_PLAY);
        Scenario missingScenario = scenario(GROOVE_MISSING_KIT);
        for (int i = 0; i < 20; i++) {
            RunReport playReport = run(playScenario, Map.of(), null, null);
            assertEquals(RunReport.PASSED, playReport.result(),
                    "Groove play run #" + (i + 1) + " failed at " + playReport.failedStep() + ": "
                            + playReport.failure());
            @SuppressWarnings("unchecked")
            Map<String, Object> playClock = (Map<String, Object>) playReport.toManifest().get("clock");
            assertEquals("wall", playClock.get("mode"));

            RunReport missingReport = run(missingScenario, Map.of(), null, null);
            assertEquals(RunReport.PASSED, missingReport.result(),
                    "Groove missing-kit run #" + (i + 1) + " failed at " + missingReport.failedStep() + ": "
                            + missingReport.failure());
            @SuppressWarnings("unchecked")
            Map<String, Object> missingClock = (Map<String, Object>) missingReport.toManifest().get("clock");
            assertEquals("wall", missingClock.get("mode"));
        }

        // Also verify pre-staged synthetic kit assembly option and that Groove Stop cannot stop ChordPulse.
        Path simRoot = tempDir.resolve("groove-isolation-" + (++runs));
        try (DriveSimFixture sim = DriveSimFixture.assemble(simRoot, false, true, true);
             DriveEngine engine = sim.newEngine(FIXTURES, null, true)) {
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (!Boolean.TRUE.equals(engine.observe("groove.kit.ready").get("groove.kit.ready"))
                    && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertEquals(true, engine.observe("groove.kit.ready").get("groove.kit.ready"));
            var client = engine.connect("groove-test");
            engine.step(com.studio.drive.scenario.Step.of("ui.select",
                    Map.of("target", "studio.tabs", "option", "groove")), client);
            engine.step(com.studio.drive.scenario.Step.of("ui.click",
                    Map.of("target", "groove.transport.play")), client);
            assertEquals(true, engine.observe("groove.playing").get("groove.playing"));
            onEdt(() -> sim.runtime().jamDeckTab().pushCurrentVampToChordPulse(true));
            sim.runtime().coordinator().awaitChordPulseIdle();
            // Even if Stop is clicked before refresh disables it, Groove Lab must not stop ChordPulse.
            engine.step(com.studio.drive.scenario.Step.of("ui.click",
                    Map.of("target", "groove.transport.stop")), client);
            sim.runtime().coordinator().awaitChordPulseIdle();
            assertEquals(true, engine.observe("transport.chordpulse.playing").get("transport.chordpulse.playing"));
            assertEquals(false, engine.observe("groove.playing").get("groove.playing"));
        }
    }

    // ------------------------------------------------------------------ helpers

    private interface AfterRun {
        void accept(DriveEngine engine, RunReport report);
    }

    private RunReport run(Scenario scenario, Map<String, ?> params, Consumer<DriveSimFixture> beforeRun,
                          AfterRun afterRun) throws Exception {
        Path simRoot = tempDir.resolve("sim-" + (++runs));
        boolean wallClock = "wall".equals(scenario.requiredClock());
        try (DriveSimFixture fixture = DriveSimFixture.assemble(simRoot, false, true);
             DriveEngine engine = fixture.newEngine(FIXTURES, null, wallClock)) {
            if (beforeRun != null) {
                beforeRun.accept(fixture);
            }
            RunReport report = engine.run(scenario, params);
            if (afterRun != null) {
                afterRun.accept(engine, report);
            }
            return report;
        }
    }

    private static void onEdt(Runnable body) {
        try {
            SwingUtilities.invokeAndWait(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
