package com.studio.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.swing.JLabel;
import javax.swing.Timer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.audio.Capture;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;

class DriveContractsTest {
    @TempDir Path dir;
    final ToyApp app = ToyApp.create();
    final Step click = Step.of("ui.click", Map.of("target", "toy.button"));
    final Step capture = Step.of("measure.capture", Map.of("as", "base", "frames", 100));

    @Test
    void ambiguousAssertion() throws Exception {
        ToyApp.onEdt(() -> app.mainPage.add(DriveIds.tag(new JLabel("other"), "toy.status")));
        try (var engine = app.engine(dir)) {
            assertEquals("ambiguous_target", engine.sequence(List.of(Step.of("assert.ui",
                    Map.of("target", "toy.status", "text", "IDLE"))), engine.connect("a")).failureCode());
        }
    }

    @Test
    void hiddenAssertion() throws Exception {
        try (var engine = app.engine(dir)) {
            assertEquals("not_visible", engine.sequence(List.of(Step.of("assert.ui",
                    Map.of("target", "toy.hidden_button", "enabled", true))), engine.connect("a")).failureCode());
        }
    }

    @Test
    void expectAlsoAppliesToReleaseAll() throws Exception {
        try (var engine = app.engine(dir)) {
            var result = engine.step(new Step("release", "ui.releaseOwnedHolds", Map.of(),
                    Map.of("path", "toy.held", "equals", true)), engine.connect("a"));
            assertEquals(false, result.get("ok"));
        }
    }

    @Test
    void expectWaitsForDelayedEffect() throws Exception {
        ToyApp.onEdt(() -> app.button.addActionListener(event -> {
            var timer = new Timer(180, e -> app.status.setText("ready"));
            timer.setRepeats(false);
            timer.start();
        }));
        try (var engine = app.engine(dir)) {
            var result = engine.step(new Step("click", click.op(), click.args(),
                    Map.of("target", "toy.status", "text", "ready", "timeoutMs", 1000)), engine.connect("a"));
            assertEquals(true, result.get("ok"));
        }
    }

    @Test
    void exactClock() throws Exception {
        var wall = ScenarioParser.parse(ToyScenarios.POSITIVE.replace("\"clock\": \"drive\"", "\"clock\": \"wall\""), "wall");
        try (var engine = app.engine(dir)) {
            assertEquals("not_permitted", engine.run(wall, Map.of()).failureCode());
        }
    }

    @Test
    void aggregateLimitCheckedBeforeDispatch() throws Exception {
        try (var engine = app.engine(dir)) {
            var report = engine.sequence(List.of(click, Step.of("audio.advance", Map.of("frames", 1440000)), capture),
                    engine.connect("a"));
            assertEquals("not_permitted", report.failureCode());
            assertEquals(0, app.clicks);
            assertEquals(0, app.engine.frames);
        }
    }

    @Test
    void offGridLaterValuePreventsEarlierClick() throws Exception {
        try (var engine = app.engine(dir)) {
            var report = engine.sequence(List.of(click, Step.of("ui.set",
                    Map.of("target", "toy.depth", "value", -6.05))), engine.connect("a"));
            assertEquals("invalid_value", report.failureCode());
            assertEquals(0, app.clicks);
        }
    }

    @Test
    void malformedPcmIsRejected() {
        for (var data : List.of(new float[]{Float.NaN, 1}, new float[]{1}, new float[]{0, Float.POSITIVE_INFINITY})) {
            assertThrows(IllegalArgumentException.class, () -> new Capture("invalid", 0, 2, 48000, Map.of("x", data)));
        }
    }

    @Test
    void duplicateNamesAreRefused() throws Exception {
        try (var engine = app.engine(dir)) {
            var report = engine.sequence(List.of(capture, capture), engine.connect("a"));
            assertEquals("invalid_value", report.failureCode());
            assertEquals(0, app.engine.frames);
        }
    }

    @Test
    void samplesAndNestedJournalResultsAreSnapshots() throws Exception {
        try (var engine = app.engine(dir)) {
            var report = engine.run(ToyScenarios.positive(), Map.of());
            var c = report.captures().get("held");
            float before = c.tap("a")[1];
            c.tap("a")[1] = 1;
            c.taps().get("a")[1] = 2;
            assertEquals(before, c.tap("a")[1]);
            assertThrows(UnsupportedOperationException.class, () -> report.steps().clear());
            assertThrows(UnsupportedOperationException.class, () -> report.failureSnapshot(null, null));
            var result = engine.step(click, engine.connect("a"));
            assertThrows(UnsupportedOperationException.class, () -> ((Map<?, ?>) result.get("stages")).clear());
            assertThrows(UnsupportedOperationException.class, () -> engine.journal().getFirst().clear());
        }
    }

    @Test
    void independentEnginesNeverReuseIds() throws Exception {
        try (var a = app.engine(dir); var b = ToyApp.create().engine(dir)) {
            assertNotEquals(a.run(ToyScenarios.positive(), Map.of()).runId(), b.run(ToyScenarios.positive(), Map.of()).runId());
        }
    }

    @Test
    void failedEvidenceCannotBeOverlaid() throws Exception {
        Path out = dir.resolve("evidence");
        try (var engine = app.engine(dir)) {
            var options = new EvidenceWriter.Options(false, null, null);
            var bad = engine.sequence(List.of(Step.of("assert.state", Map.of("path", "toy.held", "equals", true))),
                    engine.connect("a"));
            var file = EvidenceWriter.write(out, bad, engine.redactor(), options);
            var original = Files.readString(file);
            var good = engine.run(ToyScenarios.positive(), Map.of());
            assertThrows(IOException.class, () -> EvidenceWriter.write(out, good, engine.redactor(), options));
            assertEquals(original, Files.readString(file));
        }
    }

    @Test
    void privatePixelsNeverReachDisk() throws Exception {
        ToyApp.onEdt(() -> app.status.setText(System.getProperty("user.home") + "/private"));
        try (var engine = app.engine(dir)) {
            var bad = engine.sequence(List.of(Step.of("assert.state", Map.of("path", "toy.held", "equals", true))),
                    engine.connect("a"));
            Path out = dir.resolve("private");
            EvidenceWriter.write(out, bad, engine.redactor(), new EvidenceWriter.Options(false, null, null));
            assertFalse(Files.exists(out.resolve("failure.png")));
        }
    }

    @Test
    void replayResolvedCommandsAgainstFreshFixture() throws Exception {
        var steps = ScenarioParser.parseSequence("""
                [
                  {"op":"ui.select","target":"toy.target","option":"BOTH","expect":{"path":"toy.target","equals":"BOTH"}},
                  {"op":"ui.set","target":"toy.depth","value":-6},
                  {"op":"measure.capture","as":"base","frames":100},
                  {"op":"ui.press","target":"toy.hold"},
                  {"op":"measure.capture","as":"held","frames":100},
                  {"op":"ui.release","target":"toy.hold"},
                  {"op":"assert.changeDb","from":"base","to":"held","tap":"a","expectDb":-6,"toleranceDb":0.01}
                ]
                """, "record");
        try (var a = app.engine(dir); var b = ToyApp.create().engine(dir)) {
            var first = a.connect("a");
            var second = b.connect("b");
            a.loadFixture("toy.tones", first);
            b.loadFixture("toy.tones", second);
            var recorded = a.sequence(steps, first);
            assertTrue(recorded.passed());
            var commands = a.journal().stream().filter(e -> recorded.runId().equals(e.get("runId")))
                    .filter(e -> "SEQUENCE".equals(e.get("block"))).map(e -> e.get("command")).toList();
            Path evidence = dir.resolve("workflow");
            EvidenceWriter.write(evidence, recorded, a.redactor(), new EvidenceWriter.Options(true, null, null));
            var mapper = new ObjectMapper();
            assertEquals(mapper.valueToTree(commands), mapper.readTree(evidence.resolve("commands.json").toFile()));
            for (var event : recorded.steps()) {
                for (String key : List.of("operationId", "clientId", "runId", "instanceId", "version", "startFrame",
                        "endFrame", "startNanos", "endNanos", "actor", "block")) assertNotNull(event.get(key), key);
            }
            assertEquals(recorded.steps().get(4).get("operationId"), recorded.captures().get("held").operationId());
            var parsed = ScenarioParser.parseSequence(new ObjectMapper().writeValueAsString(commands), "journal");
            var replay = b.sequence(parsed, second);
            assertTrue(replay.passed());
            assertEquals(a.observe(), b.observe());
            for (String name : recorded.captures().keySet()) {
                assertEquals(recorded.captures().get(name).summary().get("taps"),
                        replay.captures().get(name).summary().get("taps"));
            }
        }
    }

    @Test
    void deadlineStopsWaitingAndStillReleases() throws Exception {
        try (var engine = new DriveEngine(app.config(dir).timeoutMs(250))) {
            var report = engine.sequence(List.of(Step.of("ui.press", Map.of("target", "toy.hold")),
                    Step.of("await", Map.of("path", "toy.held", "equals", false, "timeoutMs", 5000))),
                    engine.connect("a"));
            assertEquals("deadline_exceeded", report.failureCode());
            assertFalse(app.engine.held);
            assertTrue(report.durationMs() < 2000);
        }
    }

    @Test
    void rejectedPcmNeverEntersAReportOrVerifies() throws Exception {
        for (var bad : List.of(new float[99], new float[100])) {
            bad[1] = Float.NaN;
            var adapter = new DriveAdapter() {
                @Override public String namespace() { return "broken"; }
                @Override public Map<String, Object> observe() { return Map.of(); }
                @Override public com.studio.drive.audio.AudioProbe audioProbe() {
                    return new com.studio.drive.audio.AudioProbe() {
                        long frames;
                        public int sampleRate() { return 48000; }
                        public List<String> taps() { return List.of("a"); }
                        public long framePosition() { return frames; }
                        public Map<String, float[]> advance(int n) {
                            frames += n;
                            return Map.of("a", bad);
                        }
                    };
                }
            };
            try (var engine = new DriveEngine(app.config(dir).adapters(List.of(adapter)))) {
                var result = engine.sequence(List.of(capture, Step.of("assert.unchanged", Map.of(
                        "from", "base", "to", "base", "taps", List.of("a"), "maxResidualDb", -120))), engine.connect("a"));
                assertEquals("invalid_value", result.failureCode());
                assertTrue(result.captures().isEmpty());
            }
        }
    }

    @Test
    void sensitiveCommandsAreNotSilentlyRewrittenForReplay() throws Exception {
        try (var engine = app.engine(dir)) {
            var result = engine.step(new Step(null, "assert.ui", Map.of("target", "toy.status",
                    "text", "Bearer test-secret"), null), engine.connect("a"));
            assertFalse(result.toString().contains("test-secret"));
            assertFalse(result.containsKey("command"));
            assertEquals(false, result.get("replayable"));
        }
    }

    @Test
    void stagedWriteFailureDoesNotPublishPartialArtifacts() throws Exception {
        var report = new com.studio.drive.scenario.RunReport("staging", "test", null, "local");
        report.addCapture(new Capture("../escape", 0, 1, 48000, Map.of("a", new float[1])));
        report.finish(1L);
        Path target = dir.resolve("failed-write");
        assertThrows(IOException.class, () -> EvidenceWriter.write(target, report,
                new com.studio.drive.evidence.Redactor(), new EvidenceWriter.Options(true, null, null)));
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
    }
}
