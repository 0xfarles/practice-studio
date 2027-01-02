package com.studio.drive.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.DriveEngine;
import com.studio.drive.ToyApp;
import com.studio.drive.ToyScenarios;
import com.studio.drive.audio.Capture;

/**
 * Scenarios pass only on evidence, fail at the step that detects the fault, always clean up,
 * and give the same result every time.
 */
class ScenarioRunnerTest {

    @TempDir
    Path dir;

    @Test
    void thePositiveScenarioPassesAndReportsWhatItActuallyChecked() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            RunReport report = engine.run(ToyScenarios.positive(), Map.of());

            assertEquals(RunReport.PASSED, report.result(), String.valueOf(report.failure()));
            assertEquals(4, report.counts().get("ui"), "two target changes, press, release");
            assertEquals(1, report.counts().get("domain"), "the fixture's one setup operation");
            assertEquals(5, report.counts().get("audio"));
            assertEquals(8, report.counts().get("assert"));

            Map<String, Object> press = stages(report, "press");
            assertEquals(true, press.get("accepted"));
            assertEquals(1, ((Map<?, ?>) press.get("dispatched")).get("listeners"));
            assertTrue(press.containsKey("observed") && press.get("observed") == null,
                    "no expectation was stated, so nothing is claimed as observed");
            assertEquals(true, stages(report, "a-ducked").get("verified"));

            assertEquals("scenario", report.step("press").get("actor"));
            assertEquals(1200L, ((Number) report.step("press").get("frame")).longValue());
            assertFalse(app.engine.held, "the run leaves nothing held");
        }
    }

    @Test
    void twoFreshRunsProduceIdenticalAudio() throws Exception {
        assertEquals(hashes(runFresh()), hashes(runFresh()));
    }

    @Test
    void aRunWithoutAssertionsIsNotReportedAsPassed() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            Scenario noAsserts = ToyScenarios.positiveWithout("engine-both", "engine-a", "audible", "ui-held",
                    "engine-held", "a-ducked", "b-intact", "back");
            RunReport report = engine.run(noAsserts, Map.of());
            assertEquals(RunReport.COMPLETED_UNVERIFIED, report.result());
            assertFalse(report.passed());
        }
    }

    @Test
    void aBrokenUiToEngineLinkFailsAtTheEngineCheckAlthoughTheUiLooksRight() throws Exception {
        ToyApp app = ToyApp.create();
        app.forwardHold = false;
        try (DriveEngine engine = app.engine(dir)) {
            RunReport report = engine.run(ToyScenarios.positive(), Map.of());
            assertEquals(RunReport.FAILED, report.result());
            assertEquals("engine-held", report.failedStep());
            assertEquals("assertion_failed", report.failureCode());
            assertEquals(true, report.step("ui-held").get("ok"), "the label alone would have been a false positive");

            // With the engine check removed, the audio measurement still catches it.
            ToyApp app2 = ToyApp.create();
            app2.forwardHold = false;
            try (DriveEngine engine2 = app2.engine(dir)) {
                RunReport audio = engine2.run(ToyScenarios.positiveWithout("engine-held"), Map.of());
                assertEquals("a-ducked", audio.failedStep());
                assertEquals(0.0, ((Number) detail(audio, "a-ducked").get("measuredDb")).doubleValue(), 1e-9);
            }
        }
    }

    @Test
    void aBrokenTargetListenerFailsAtTheFirstEngineTargetCheckBeforeAnyAudioIsCaptured() throws Exception {
        ToyApp app = ToyApp.create();
        app.forwardTarget = false;
        try (DriveEngine engine = app.engine(dir)) {
            RunReport report = engine.run(ToyScenarios.positive(), Map.of());
            assertEquals("engine-both", report.failedStep());
            assertEquals("assertion_failed", report.failureCode());
            assertNull(report.step("baseline"), "the run stops before capturing audio");
            assertTrue(report.captures().isEmpty());
        }
    }

    @Test
    void theWrongTargetIsCaughtByAudioEvenWhenUiAndEngineStateAgree() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            // Leave the target on BOTH: the state checks for A_ONLY are removed, so only audio can object.
            Scenario wrongBus = ToyScenarios.positiveWithout("target-a", "advance-a", "engine-a");
            RunReport report = engine.run(wrongBus, Map.of());
            assertEquals(RunReport.FAILED, report.result());
            assertEquals("b-intact", report.failedStep());
            assertEquals(List.of("b"), report.failure().get("failingTaps"));
            assertEquals(true, report.step("a-ducked").get("ok"));
        }
    }

    @Test
    void withoutTheFixtureTheRunFailsAtTheSilenceCheck() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            Scenario noFixture = ScenarioParser.parse(ToyScenarios.withoutSetup(ToyScenarios.POSITIVE), "no-fixture");
            RunReport report = engine.run(noFixture, Map.of());
            assertEquals("audible", report.failedStep());
            assertEquals(List.of("a", "b"), report.failure().get("failingTaps"));
        }
    }

    @Test
    void cleanupRunsAfterAFailureMidHoldAndReleasesThroughTheUi() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            String wrongExpectation =
                    ToyScenarios.withStepField(ToyScenarios.POSITIVE, "a-ducked", "expectDb", -6.0);
            RunReport report = engine.run(ScenarioParser.parse(wrongExpectation, "mid-hold"), Map.of());

            assertEquals("a-ducked", report.failedStep(), "the original failure is preserved");
            assertEquals(RunReport.FAILED, report.result());
            assertFalse(report.cleanup().isEmpty());
            assertFalse(app.engine.held, "the hold was released");
            assertEquals("IDLE", app.status.getText(), "and it was released through the UI listener");
            assertNotNull(report.atFailure(), "state was captured at the moment of failure, before cleanup");
            assertEquals(true, ((Map<?, ?>) report.atFailure().get("state")).get("toy.held"));
            assertEquals(false, ((Map<?, ?>) report.after().get("state")).get("toy.held"));
        }
    }

    @Test
    void anExpectationOnAnActionDistinguishesDispatchedFromObserved() throws Exception {
        String withExpect = ToyScenarios.withStepField(ToyScenarios.POSITIVE, "press", "expect",
                Map.of("path", "toy.held", "equals", true));

        ToyApp working = ToyApp.create();
        try (DriveEngine engine = working.engine(dir)) {
            RunReport report = engine.run(ScenarioParser.parse(withExpect, "expect"), Map.of());
            assertEquals(RunReport.PASSED, report.result());
            assertEquals(true, stages(report, "press").get("observed"));
        }

        ToyApp broken = ToyApp.create();
        broken.forwardHold = false;
        try (DriveEngine engine = broken.engine(dir)) {
            RunReport report = engine.run(ScenarioParser.parse(withExpect, "expect"), Map.of());
            assertEquals("press", report.failedStep());
            assertEquals("not_observed", report.failureCode());
            Map<String, Object> stages = stages(report, "press");
            assertNotNull(stages.get("dispatched"), "the event was delivered");
            assertEquals(false, stages.get("observed"), "but its effect was not seen");
        }
    }

    @Test
    void aParameterizedScenarioPassesAtEachDeclaredValue() throws Exception {
        for (double depth : new double[]{-6.0, -12.0, -24.0}) {
            ToyApp app = ToyApp.create();
            try (DriveEngine engine = app.engine(dir)) {
                RunReport report = engine.run(ScenarioParser.parse(ToyScenarios.DEPTH, "depth"),
                        Map.of("depthDb", depth));
                assertEquals(RunReport.PASSED, report.result(), depth + " dB: " + report.failure());
                assertEquals(depth, report.params().get("depthDb"));
                assertEquals(depth, app.engine.depthDb, 1e-12);
            }
        }
        // A value given as text, as from a command line, and the default.
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            assertTrue(engine.run(ScenarioParser.parse(ToyScenarios.DEPTH, "depth"), Map.of("depthDb", "-18")).passed());
        }
        ToyApp defaults = ToyApp.create();
        try (DriveEngine engine = defaults.engine(dir)) {
            RunReport report = engine.run(ScenarioParser.parse(ToyScenarios.DEPTH, "depth"), Map.of());
            assertTrue(report.passed());
            assertEquals(-12.0, report.params().get("depthDb"));
        }
    }

    @Test
    void invalidParametersAreRefusedBeforeAnythingIsDispatched() throws Exception {
        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("undeclared", Map.of("notDeclared", 1));
        bad.put("not a number", Map.of("depthDb", "loud"));
        bad.put("out of range", Map.of("depthDb", -30.0));
        bad.put("off the declared grid", Map.of("depthDb", -6.05));
        for (Map.Entry<String, Object> e : bad.entrySet()) {
            ToyApp app = ToyApp.create();
            try (DriveEngine engine = app.engine(dir)) {
                @SuppressWarnings("unchecked")
                Map<String, Object> params = (Map<String, Object>) e.getValue();
                RunReport report = engine.run(ScenarioParser.parse(ToyScenarios.DEPTH, "depth"), params);
                assertEquals(RunReport.ERROR, report.result(), e.getKey());
                assertEquals("invalid_parameter", report.failureCode(), e.getKey());
                assertTrue(report.steps().isEmpty(), e.getKey() + ": no step ran");
                assertEquals(0, app.engine.setHeldCalls);
                assertEquals(-12.0, app.engine.depthDb, 1e-12);
                assertFalse(app.engine.playing, "not even setup ran");
            }
        }
    }

    @Test
    void aValueTheControlCannotRepresentIsRefusedByTheControlWithoutRounding() throws Exception {
        String coarseDeclaration = ToyScenarios.DEPTH.replace("\"step\": 0.1", "\"step\": 0.05");
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            RunReport report = engine.run(ScenarioParser.parse(coarseDeclaration, "depth"), Map.of("depthDb", -6.05));
            assertEquals("set-depth", report.failedStep());
            assertEquals("invalid_value", report.failureCode());
            assertEquals(-12.0, app.engine.depthDb, 1e-12, "nothing was dispatched");
            assertTrue(report.steps().isEmpty(), "preflight refuses setup too");
            assertFalse(app.engine.playing);
        }
    }

    @Test
    void aSequenceGivesTheSameAudioHoweverLongTheCallerWaitsBetweenCalls() throws Exception {
        List<Step> pressMeasureRelease = ScenarioParser.parseSequence("""
                [
                  { "op": "ui.press", "target": "toy.hold" },
                  { "op": "measure.capture", "as": "held", "frames": 1000 },
                  { "op": "ui.release", "target": "toy.hold" },
                  { "op": "measure.capture", "as": "after", "frames": 1000 }
                ]
                """, "sequence");
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            assertEquals(true, engine.loadFixture("toy.tones", client).get("ok"));

            RunReport first = engine.sequence(pressMeasureRelease, client);
            Thread.sleep(350);
            client.close();
            client = engine.connect("agent");
            RunReport second = engine.sequence(pressMeasureRelease, client);

            assertEquals(RunReport.COMPLETED_UNVERIFIED, first.result(), "no assertions were stated");
            assertEquals(hashes(first), hashes(second));
            assertTrue(engine.status().get("holds") instanceof List<?> holds && holds.isEmpty());
            assertFalse(app.engine.held);
            assertTrue(client.drainNotices().isEmpty(), "sequence holds have no lease to expire");

            double ducked = com.studio.drive.audio.PcmStats.changeDb(
                    first.captures().get("after").tap("a"), first.captures().get("held").tap("a"));
            assertEquals(-12.0, ducked, 0.01);
        }
    }

    @Test
    void aSequenceReleasesAHoldItForgotToRelease() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            RunReport report = engine.sequence(ScenarioParser.parseSequence(
                    "[{ \"op\": \"ui.press\", \"target\": \"toy.hold\" }]", "sequence"), client);
            assertFalse(app.engine.held);
            assertEquals("IDLE", app.status.getText());
            assertEquals("run_end", report.cleanup().get(0).get("reason"));
        }
    }

    @Test
    void sequencesCannotContainSetupAndAreBounded() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            RunReport setup = engine.sequence(List.of(Step.of("setup.toy.play", Map.of())), client);
            assertEquals("invalid_scenario", setup.failureCode());
            assertFalse(app.engine.playing);

            List<Step> tooMany = new ArrayList<>();
            for (int i = 0; i <= DriveEngine.MAX_SEQUENCE_STEPS; i++) {
                tooMany.add(Step.of("audio.advance", Map.of("frames", 100)));
            }
            RunReport bounded = engine.sequence(tooMany, client);
            assertEquals("not_permitted", bounded.failureCode());
            assertEquals(0, app.engine.frames);
        }
    }

    @Test
    void awaitSucceedsWhenTheConditionArrivesAndTimesOutWhenItDoesNot() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            javax.swing.Timer later = new javax.swing.Timer(120, e -> app.status.setText("READY"));
            later.setRepeats(false);
            ToyApp.onEdt(later::start);

            Map<String, Object> waited = engine.step(new Step("w", "await",
                    Map.of("target", "toy.status", "text", "READY", "timeoutMs", 2000), null), client);
            assertEquals(true, waited.get("ok"), String.valueOf(waited.get("error")));

            Map<String, Object> never = engine.step(new Step("w2", "await",
                    Map.of("target", "toy.status", "text", "NEVER", "timeoutMs", 150), null), client);
            assertEquals(false, never.get("ok"));
            assertEquals("await_timeout", ((Map<?, ?>) never.get("error")).get("code"));
        }
    }

    // ------------------------------------------------------------------ helpers

    private RunReport runFresh() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            RunReport report = engine.run(ToyScenarios.positive(), Map.of());
            assertTrue(report.passed());
            return report;
        }
    }

    private static Map<String, String> hashes(RunReport report) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Capture c : report.captures().values()) {
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> taps = (Map<String, Map<String, Object>>) c.summary().get("taps");
            taps.forEach((tap, stats) -> out.put(c.name() + "/" + tap, String.valueOf(stats.get("pcmSha256"))));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> stages(RunReport report, String stepId) {
        return (Map<String, Object>) report.step(stepId).get("stages");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> detail(RunReport report, String stepId) {
        return (Map<String, Object>) report.step(stepId).get("detail");
    }
}
