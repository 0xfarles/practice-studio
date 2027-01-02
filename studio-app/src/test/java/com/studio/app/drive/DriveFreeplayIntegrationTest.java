package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.FIXTURES;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.freeplay.FreeplayExplorer;
import com.studio.drive.freeplay.SequenceShrinker;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

class DriveFreeplayIntegrationTest {

    @TempDir
    Path dir;

    @Test
    void boundedExplorationOverSimulatedMixerCoversControlsAndPreservesSafetyInvariants() throws Exception {
        Path driveHome = dir.resolve("drive-home");
        try (DriveSimFixture sim = DriveSimFixture.assemble(SimulatorDirectory.newRoot(driveHome), false, true)) {
            DriveEngine engine = sim.newEngine(FIXTURES, null, false);
            var config = new FreeplayExplorer.Config(
                    42L, 35, 20_000L, "mixer.separated-stems", "mixer",
                    DriveFreeplayMain.defaultSafetyInvariants(), 32, "test-rev");

            var report = FreeplayExplorer.explore(engine, config, null, driveHome);
            assertEquals(FreeplayExplorer.VERDICT_CLEAN, report.verdict(),
                    () -> "Unexpected failure: " + report.failureCode() + " - " + report.failureMessage());
            assertTrue(report.stepsExecuted() >= 15);
            assertTrue(((Number) report.coverage().get("touchedControls")).intValue() >= 6,
                    () -> "Expected >= 6 touched mixer controls, got " + report.coverage());
            assertEquals(false, engine.observe("mixer.output.armed").get("mixer.output.armed"));
            assertEquals(false, engine.observe("mixer.monitor.armed").get("mixer.monitor.armed"));
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());

            assertNotNull(report.evidenceDir());
            assertTrue(Files.isRegularFile(report.evidenceDir().resolve("manifest.json")));
            assertTrue(Files.isRegularFile(report.evidenceDir().resolve("coverage.json")));
            try (var files = Files.walk(report.evidenceDir())) {
                assertTrue(files.noneMatch(p -> p.toString().endsWith(".png")));
            }
        }
    }

    @Test
    void faultInjectedMixerInvariantShrinksToMinimalCandidateUnderDriveCandidates() throws Exception {
        Path driveHome = dir.resolve("drive-home");
        // Synthetic invariant: master model bus must never be muted -> triggers when explorer clicks master mute.
        var forbidMasterMute = FreeplayExplorer.Invariant.stateEquals(
                "master_unmuted", "mixer.master.muted", false);
        var config = new FreeplayExplorer.Config(
                99L, 80, 25_000L, "mixer.separated-stems", "mixer.master",
                List.of(forbidMasterMute), 32, "test-rev");

        try (DriveSimFixture sim = DriveSimFixture.assemble(SimulatorDirectory.newRoot(driveHome), false, true)) {
            DriveEngine engine = sim.newEngine(FIXTURES, null, false);
            var report = FreeplayExplorer.explore(engine, config, candidateSteps -> {
                try (DriveSimFixture fresh = DriveSimFixture.assemble(
                        SimulatorDirectory.newRoot(driveHome), false, true)) {
                    DriveEngine e2 = fresh.newEngine(FIXTURES, null, false);
                    try (ClientContext c2 = e2.connect("shrink")) {
                        e2.loadFixture("mixer.separated-stems", c2);
                        RunReport r = e2.sequence(candidateSteps, c2);
                        if (RunReport.FAILED.equals(r.result()) || RunReport.ERROR.equals(r.result())) {
                            return SequenceShrinker.TrialOutcome.failed(r.failureCode(), "step error");
                        }
                        var obs = new FreeplayExplorer.Observation(e2.observe(), e2.status(), e2.tree(null), Map.of());
                        if (!forbidMasterMute.holds().test(obs)) {
                            return SequenceShrinker.TrialOutcome.failed(
                                    "invariant_" + forbidMasterMute.name(),
                                    forbidMasterMute.failureDetail().apply(obs));
                        }
                        return SequenceShrinker.TrialOutcome.passed();
                    }
                } catch (Exception ex) {
                    return SequenceShrinker.TrialOutcome.failed("internal_error", ex.getMessage());
                }
            }, driveHome);

            assertEquals(FreeplayExplorer.VERDICT_FAILURE_SHRUNK, report.verdict());
            assertEquals("invariant_master_unmuted", report.failureCode());
            assertNotNull(report.shrinkResult());
            assertTrue(report.shrinkResult().reproduced());
            assertEquals(2, report.shrinkResult().shrunkLength(),
                    () -> "Expected 2 steps (open mixer + click master mute), got "
                            + report.shrinkResult().minimalSteps());
            assertNotNull(report.candidatePath());
            assertTrue(Files.isRegularFile(report.candidatePath()));
            assertTrue(report.candidatePath().startsWith(driveHome.toRealPath().resolve("candidates")));

            // Re-parse written candidate and confirm it runs cleanly on a fresh simulator.
            Scenario candidate = ScenarioParser.parse(report.candidatePath());
            try (DriveSimFixture verifySim = DriveSimFixture.assemble(
                    SimulatorDirectory.newRoot(driveHome), false, true)) {
                DriveEngine verifyEngine = verifySim.newEngine(FIXTURES, null, false);
                RunReport verifyRun = verifyEngine.run(candidate, Map.of());
                assertEquals(RunReport.COMPLETED_UNVERIFIED, verifyRun.result());
                assertEquals(true, verifyEngine.observe("mixer.master.muted").get("mixer.master.muted"));
            }
        }
    }

    @Test
    void cliParsersValidateFreeplayFlagsAndRejectScenarioCombinations() throws Exception {
        var req = DriveScenarioMain.parse(new String[]{
                "--drive=sim", "--freeplay", "--max-steps", "50", "--max-seconds", "90"}, true);
        assertNotNull(req.freeplay());
        assertEquals(50, req.freeplay().maxSteps());
        assertEquals(90_000L, req.freeplay().maxDurationMs());

        assertThrows(IllegalArgumentException.class, () -> DriveScenarioMain.parse(new String[]{
                "--drive=sim", "--freeplay", "--scenario",
                DriveTestSupport.SCENARIOS.resolve(DriveTestSupport.GIVE_ME_SPACE).toString()}, true));
        assertThrows(IllegalArgumentException.class, () -> DriveScenarioMain.parse(new String[]{
                "--freeplay", DriveTestSupport.SCENARIOS.resolve(DriveTestSupport.GIVE_ME_SPACE).toString()}, false));

        var fpOpts = DriveFreeplayMain.parse(new String[]{
                "--seed", "123", "--max-steps", "25", "--max-seconds", "45", "--scope", "mixer"});
        assertEquals(123L, fpOpts.seed());
        assertEquals(25, fpOpts.maxSteps());
        assertEquals(45, fpOpts.maxSeconds());
        assertEquals("mixer", fpOpts.scope());
        assertThrows(IllegalArgumentException.class, () -> DriveFreeplayMain.parse(
                new String[]{"--fixture", "mixer.separated-stems", "--no-fixture"}));
    }
}
