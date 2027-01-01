package com.studio.drive.evidence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.DriveEngine;
import com.studio.drive.ToyApp;
import com.studio.drive.ToyScenarios;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.ScenarioParser;

/** Evidence is complete, self-describing, and free of personal paths. */
class EvidenceWriterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path dir;

    @Test
    void aPassingRunWritesAManifestStepsAndSnapshotsButNoAudioUnlessAsked() throws Exception {
        RunReport report = run(ToyScenarios.POSITIVE);
        Path out = dir.resolve("run-pass");
        EvidenceWriter.write(out, report, new Redactor(), new EvidenceWriter.Options(false, "abc1234", "Toy App"));

        JsonNode manifest = MAPPER.readTree(out.resolve("manifest.json").toFile());
        assertEquals("passed", manifest.get("result").asText());
        assertEquals("toy.hold-ducks-a", manifest.get("scenario").get("name").asText());
        assertEquals(64, manifest.get("scenario").get("sha256").asText().length());
        assertEquals("sim", manifest.get("mode").asText());
        assertEquals("offscreen", manifest.get("surface").asText());
        assertEquals("drive", manifest.get("clock").get("mode").asText());
        assertEquals(48_000, manifest.get("clock").get("sampleRate").asInt());
        assertEquals(3200, manifest.get("clock").get("endFrame").asInt());
        assertEquals("simulated", manifest.get("audio").asText());
        assertEquals("none", manifest.get("hardware").asText());
        assertEquals("abc1234", manifest.get("build").get("gitCommit").asText());
        assertEquals("Toy App", manifest.get("app").get("displayName").asText());
        assertEquals(4, manifest.get("counts").get("ui").asInt());
        assertTrue(manifest.get("fixtures").has("toy.tones"));
        assertEquals(64, manifest.get("captures").get("held").get("taps").get("a").get("pcmSha256").asText().length());

        assertEquals(18, Files.readAllLines(out.resolve("steps.jsonl")).stream()
                .filter(l -> !l.contains("\"phase\":\"cleanup\"")).count(), "one setup line and 17 steps");
        assertTrue(Files.exists(out.resolve("tree-before.json")));
        assertTrue(Files.exists(out.resolve("state-after.json")));
        assertFalse(Files.exists(out.resolve("audio")), "audio is not kept for a passing run by default");
        assertFalse(Files.exists(out.resolve("failure.png")));

        for (JsonNode artifact : manifest.get("artifacts")) {
            Path file = out.resolve(artifact.get("path").asText());
            assertEquals(EvidenceWriter.sha256(file), artifact.get("sha256").asText(), artifact.get("id").asText());
            assertEquals(Files.size(file), artifact.get("bytes").asLong());
        }
    }

    @Test
    void keptAudioIsListedWithItsFramesAndHashesAndIsIdenticalAcrossRuns() throws Exception {
        Path first = dir.resolve("run-1");
        Path second = dir.resolve("run-2");
        EvidenceWriter.write(first, run(ToyScenarios.POSITIVE), new Redactor(),
                new EvidenceWriter.Options(true, null, null));
        EvidenceWriter.write(second, run(ToyScenarios.POSITIVE), new Redactor(),
                new EvidenceWriter.Options(true, null, null));

        JsonNode manifest = MAPPER.readTree(first.resolve("manifest.json").toFile());
        assertEquals("unknown", manifest.get("build").get("gitCommit").asText());
        JsonNode audio = null;
        for (JsonNode artifact : manifest.get("artifacts")) {
            if (artifact.get("id").asText().equals("capture.held.a")) {
                audio = artifact;
            }
        }
        assertTrue(audio != null, "the held capture of tap a is listed");
        assertTrue(audio.get("kind").asText().startsWith("audio/wav; float32; 48000 Hz"));
        assertEquals(1000, audio.get("frames").asInt());
        assertEquals(1200, audio.get("startFrame").asInt());

        assertEquals(EvidenceWriter.sha256(first.resolve("audio/held.a.wav")),
                EvidenceWriter.sha256(second.resolve("audio/held.a.wav")), "same run, same bytes");
    }

    @Test
    void aFailingRunKeepsItsAudioAndTheStateAtTheMomentOfFailure() throws Exception {
        String failing = ToyScenarios.withStepField(ToyScenarios.POSITIVE, "a-ducked", "expectDb", -6.0);
        RunReport report = run(failing);
        Path out = dir.resolve("run-fail");
        EvidenceWriter.write(out, report, new Redactor(), new EvidenceWriter.Options(false, null, null));

        JsonNode manifest = MAPPER.readTree(out.resolve("manifest.json").toFile());
        assertEquals("failed", manifest.get("result").asText());
        assertEquals("a-ducked", manifest.get("failedStep").asText());
        assertEquals("assertion_failed", manifest.get("failure").get("code").asText());
        assertTrue(Files.exists(out.resolve("audio/held.a.wav")), "audio is kept when a run fails");
        assertFalse(Files.exists(out.resolve("failure.png")));
        assertTrue(MAPPER.readTree(out.resolve("state-at-failure.json").toFile()).get("toy.held").asBoolean());
        assertTrue(Files.readString(out.resolve("steps.jsonl")).contains("\"phase\":\"cleanup\""));
    }

    @Test
    void personalPathsAndLongTextNeverReachEvidence() throws Exception {
        String home = System.getProperty("user.home");
        Redactor redactor = new Redactor();
        assertEquals("~/music/take.wav", redactor.redact(home + "/music/take.wav"));
        assertEquals(Redactor.MAX_TEXT + 1, redactor.redact("x".repeat(1000)).length());
        Map<String, Object> deep = redactor.redact(Map.of("a", List.of(Map.of("p", home + "/x"))));
        assertFalse(deep.toString().contains(home));

        ToyApp app = ToyApp.create();
        ToyApp.onEdt(() -> app.status.setText("Build the kit in " + home + "/git/somewhere"));
        RunReport report;
        try (DriveEngine engine = app.engine(dir)) {
            report = engine.run(ScenarioParser.parse("""
                    { "drive": 1, "name": "toy.path", "steps": [
                      { "id": "label", "op": "assert.ui", "target": "toy.status", "text": "Ready" } ] }
                    """, "path"), Map.of());
        }
        Path out = dir.resolve("run-redact");
        EvidenceWriter.write(out, report, redactor, new EvidenceWriter.Options(true, null, null));
        try (Stream<Path> files = Files.walk(out)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json") || p.toString().endsWith(".jsonl"))
                    .toList()) {
                assertFalse(Files.readString(file).contains(home), file + " contains the home directory");
            }
        }
        assertTrue(Files.readString(out.resolve("steps.jsonl")).contains("~/git/somewhere"));
    }

    private RunReport run(String scenarioJson) throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            return engine.run(ScenarioParser.parse(scenarioJson, "test"), Map.of());
        }
    }
}
