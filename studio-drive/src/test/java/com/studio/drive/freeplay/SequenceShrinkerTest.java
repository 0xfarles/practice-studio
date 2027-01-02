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
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.ToyApp;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;

class SequenceShrinkerTest {

    @TempDir
    Path dir;

    @Test
    void shrinksNoisyFailingSequenceToMinimalCorePreservingFailureCode() throws Exception {
        List<Step> noisy = List.of(
                Step.of("ui.click", Map.of("target", "toy.button")),
                Step.of("ui.set", Map.of("target", "toy.depth", "value", -6.0)),
                Step.of("audio.advance", Map.of("frames", 100)),
                Step.of("ui.click", Map.of("target", "toy.toggle")),
                Step.of("ui.select", Map.of("target", "toy.target", "option", "BOTH")),
                Step.of("ui.click", Map.of("target", "toy.button")),
                Step.of("ui.set", Map.of("target", "toy.depth", "value", -18.0)),
                Step.of("assert.state", Map.of("path", "toy.target", "equals", "A_ONLY")),
                Step.of("ui.click", Map.of("target", "toy.button")));

        SequenceShrinker.ShrinkResult shrunk = SequenceShrinker.shrink(
                noisy, "toy.tones", "drive", 128, candidate -> replayOnFreshToy(candidate));

        assertTrue(shrunk.reproduced());
        assertEquals(noisy.size(), shrunk.originalLength());
        assertEquals(2, shrunk.shrunkLength(), () -> "Expected 2-step core, got: " + shrunk.minimalSteps());
        assertEquals("assertion_failed", shrunk.failureCode());
        assertEquals("ui.select", shrunk.minimalSteps().get(0).op());
        assertEquals("assert.state", shrunk.minimalSteps().get(1).op());
    }

    @Test
    void preservesCaptureProducerConsumerAndHoldPairingDuringShrinking() throws Exception {
        List<Step> noisy = List.of(
                Step.of("ui.click", Map.of("target", "toy.button")),
                Step.of("ui.set", Map.of("target", "toy.depth", "value", -6.0)),
                Step.of("measure.capture", Map.of("as", "base", "frames", 100)),
                Step.of("ui.click", Map.of("target", "toy.toggle")),
                Step.of("ui.press", Map.of("target", "toy.hold")),
                Step.of("audio.advance", Map.of("frames", 100)),
                Step.of("measure.capture", Map.of("as", "held", "frames", 100)),
                Step.of("ui.release", Map.of("target", "toy.hold")),
                // Expects -12 dB when slider was set to -6 dB -> fails with assertion_failed!
                Step.of("assert.changeDb", Map.of(
                        "from", "base", "to", "held", "tap", "a", "expectDb", -12.0, "toleranceDb", 0.05)));

        SequenceShrinker.ShrinkResult shrunk = SequenceShrinker.shrink(
                noisy, "toy.tones", "drive", 128, candidate -> replayOnFreshToy(candidate));

        assertTrue(shrunk.reproduced());
        assertTrue(shrunk.shrunkLength() < noisy.size(), "Expected reduction from " + noisy.size());
        assertEquals("assertion_failed", shrunk.failureCode());
        // Must retain base capture, held capture, and assert.changeDb (and drop irrelevant clicks/advance).
        List<String> ops = shrunk.minimalSteps().stream().map(Step::op).toList();
        assertTrue(ops.contains("measure.capture"));
        assertTrue(ops.contains("assert.changeDb"));
        assertFalse(ops.contains("ui.click"));
        assertFalse(ops.contains("audio.advance"));
    }

    @Test
    void refusesUnreproducibleFailureAndRedactedJournalCommands() throws Exception {
        List<Step> passing = List.of(Step.of("ui.click", Map.of("target", "toy.button")));
        SequenceShrinker.ShrinkResult result = SequenceShrinker.shrink(
                passing, "toy.tones", "drive", 32, candidate -> SequenceShrinker.TrialOutcome.passed());
        assertFalse(result.reproduced());
        assertEquals(1, result.trialsUsed());

        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir); ClientContext client = engine.connect("a")) {
            engine.step(new Step(null, "assert.ui",
                    Map.of("target", "toy.status", "text", "Bearer secret-token"), null), client);
            var extraction = SequenceShrinker.extractReplayableSteps(engine.journal());
            assertFalse(extraction.replayable());
        }
    }

    @Test
    void candidateWriterPublishesValidV1ScenarioAndRefusesScenariosDirectory() throws Exception {
        List<Step> core = List.of(
                Step.of("ui.select", Map.of("target", "toy.target", "option", "BOTH")),
                Step.of("assert.state", Map.of("path", "toy.target", "equals", "A_ONLY")));
        var result = new SequenceShrinker.ShrinkResult(
                true, 9, 2, 11, "assertion_failed", "target mismatch", core, "toy.tones", "drive");

        Path driveHome = dir.resolve("drive-home");
        Path written = CandidateWriter.write(driveHome, "candidate-test-1", result, new Redactor());
        assertTrue(Files.isRegularFile(written));
        assertTrue(written.startsWith(driveHome.toRealPath().resolve("candidates")));

        // Round-trip parse and replay against fresh ToyApp confirms exact failure reproduction.
        Scenario parsed = ScenarioParser.parse(written);
        assertEquals("candidate-test-1", parsed.name());
        assertEquals(1, parsed.setup().size());
        assertEquals(2, parsed.steps().size());
        ToyApp fresh = ToyApp.create();
        try (DriveEngine engine = fresh.engine(dir)) {
            RunReport report = engine.run(parsed, Map.of());
            assertEquals("assertion_failed", report.failureCode());
        }

        // Refuses writing inside drive/scenarios/.
        Path forbidden = dir.resolve("drive").resolve("scenarios");
        Files.createDirectories(forbidden);
        DriveException ex = assertThrows(DriveException.class,
                () -> CandidateWriter.write(forbidden, "illegal-candidate", result, new Redactor()));
        assertEquals(DriveError.NOT_PERMITTED, ex.error());
    }

    private SequenceShrinker.TrialOutcome replayOnFreshToy(List<Step> candidate) {
        try {
            ToyApp fresh = ToyApp.create();
            try (DriveEngine engine = fresh.engine(dir); ClientContext client = engine.connect("shrink")) {
                engine.loadFixture("toy.tones", client);
                RunReport report = engine.sequence(candidate, client);
                if (RunReport.FAILED.equals(report.result()) || RunReport.ERROR.equals(report.result())) {
                    return SequenceShrinker.TrialOutcome.failed(
                            report.failureCode(),
                            report.failure() == null ? "" : String.valueOf(report.failure().get("message")));
                }
                return SequenceShrinker.TrialOutcome.passed();
            }
        } catch (Exception e) {
            return SequenceShrinker.TrialOutcome.failed("internal_error", e.getMessage());
        }
    }
}
