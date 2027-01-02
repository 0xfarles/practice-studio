package com.studio.drive.freeplay;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.ToyApp;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

class FreeplayExplorerTest {

    @TempDir
    Path dir;

    @Test
    void seededExplorationCoversControlsLeavesNoHoldsAndWritesOmittedEvidence() throws Exception {
        ToyApp app = ToyApp.create();
        Path driveHome = dir.resolve("drive-home");
        try (DriveEngine engine = app.engine(dir)) {
            var config = new FreeplayExplorer.Config(
                    42L, 30, 15_000L, "toy.tones", null,
                    List.of(FreeplayExplorer.Invariant.stateEquals("playing_stays_true", "toy.playing", true)),
                    64, "testcommit");
            var report = FreeplayExplorer.explore(engine, config, null, driveHome);

            assertEquals(FreeplayExplorer.VERDICT_CLEAN, report.verdict());
            assertTrue(report.stepsExecuted() >= 10);
            assertTrue(((Number) report.coverage().get("touchedControls")).intValue() >= 4,
                    () -> "Expected >= 4 touched controls, got " + report.coverage());
            assertFalse(app.engine.held, "No hold may leak after exploration");
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());

            assertNotNull(report.evidenceDir());
            assertTrue(Files.isRegularFile(report.evidenceDir().resolve("manifest.json")));
            assertTrue(Files.isRegularFile(report.evidenceDir().resolve("coverage.json")));
            assertTrue(Files.readString(report.evidenceDir().resolve("manifest.json"))
                    .contains("\"screenshotPolicy\" : \"omitted\""));
            try (var files = Files.walk(report.evidenceDir())) {
                assertTrue(files.noneMatch(p -> p.toString().endsWith(".png")), "Freeplay runs must write zero PNGs");
            }
        }
    }

    @Test
    void faultInjectedInvariantViolationShrinksAndWritesReproducingCandidate() throws Exception {
        Path driveHome = dir.resolve("drive-home");
        // Invariant: toy.target must never be BOTH -> deterministically violated as soon as combo selects BOTH.
        var forbidBoth = FreeplayExplorer.Invariant.stateEquals("forbid_both", "toy.target", "A_ONLY");
        var config = new FreeplayExplorer.Config(
                17L, 40, 15_000L, "toy.tones", null, List.of(forbidBoth), 64, "testcommit");

        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var report = FreeplayExplorer.explore(engine, config, steps -> {
                try {
                    ToyApp fresh = ToyApp.create();
                    try (DriveEngine e2 = fresh.engine(dir); ClientContext c2 = e2.connect("shrink")) {
                        e2.loadFixture("toy.tones", c2);
                        RunReport r = e2.sequence(steps, c2);
                        if (RunReport.FAILED.equals(r.result()) || RunReport.ERROR.equals(r.result())) {
                            return SequenceShrinker.TrialOutcome.failed(r.failureCode(), "seq error");
                        }
                        var obs = new FreeplayExplorer.Observation(e2.observe(), e2.status(), e2.tree(null), Map.of());
                        if (!forbidBoth.holds().test(obs)) {
                            return SequenceShrinker.TrialOutcome.failed(
                                    "invariant_" + forbidBoth.name(), forbidBoth.failureDetail().apply(obs));
                        }
                        return SequenceShrinker.TrialOutcome.passed();
                    }
                } catch (Exception ex) {
                    return SequenceShrinker.TrialOutcome.failed("internal_error", ex.getMessage());
                }
            }, driveHome);

            assertEquals(FreeplayExplorer.VERDICT_FAILURE_SHRUNK, report.verdict());
            assertEquals("invariant_forbid_both", report.failureCode());
            assertNotNull(report.shrinkResult());
            assertTrue(report.shrinkResult().reproduced());
            assertEquals(1, report.shrinkResult().shrunkLength(),
                    () -> "Expected 1-step minimal reproducer, got: " + report.shrinkResult().minimalSteps());
            assertEquals("ui.select", report.shrinkResult().minimalSteps().getFirst().op());
            assertNotNull(report.candidatePath());
            assertTrue(Files.isRegularFile(report.candidatePath()));
            assertTrue(report.candidatePath().startsWith(driveHome.toRealPath().resolve("candidates")));

            // Written candidate must parse as valid v1 Scenario JSON.
            Scenario candidate = ScenarioParser.parse(report.candidatePath());
            assertEquals(1, candidate.steps().size());
        }
    }
}
