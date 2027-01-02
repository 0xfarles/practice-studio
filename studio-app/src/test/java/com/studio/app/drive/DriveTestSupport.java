package com.studio.app.drive;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studio.drive.audio.Capture;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/** Shared locations and helpers for the Drive tests that run against the real application. */
final class DriveTestSupport {

    /** Reviewed scenarios that must pass. Maven runs tests from the module directory. */
    static final Path SCENARIOS = Path.of("..", "drive", "scenarios");
    static final Path NEGATIVE_SCENARIOS = SCENARIOS.resolve("negative");
    static final Path FIXTURES = Path.of("..", "drive", "fixtures");

    static final String GIVE_ME_SPACE = "mixer-give-me-space-drums-only.json";
    static final String GIVE_ME_SPACE_DEPTH = "mixer-give-me-space-depth.json";
    static final String ALL_BACKING_NEGATIVE = "mixer-give-me-space-all-backing.json";
    static final String GROOVE_PLAY = "groove-play-in-studio.json";
    static final String GROOVE_MISSING_KIT = "groove-missing-kit.json";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DriveTestSupport() {
    }

    static Scenario scenario(String fileName) throws Exception {
        return ScenarioParser.parse(SCENARIOS.resolve(fileName));
    }

    /** The named scenario with some steps removed, so a test can show which check catches a fault. */
    static Scenario scenarioWithout(String fileName, String... stepIds) throws Exception {
        ObjectNode root = (ObjectNode) MAPPER.readTree(Files.readString(SCENARIOS.resolve(fileName)));
        Set<String> drop = Set.of(stepIds);
        ArrayNode steps = (ArrayNode) root.get("steps");
        for (Iterator<JsonNode> it = steps.iterator(); it.hasNext(); ) {
            if (drop.contains(it.next().path("id").asText())) {
                it.remove();
            }
        }
        return ScenarioParser.parse(MAPPER.writeValueAsString(root), fileName + " (variant)");
    }

    /** The named scenario with its setup block removed, so no fixture is loaded. */
    static Scenario scenarioWithoutSetup(String fileName) throws Exception {
        ObjectNode root = (ObjectNode) MAPPER.readTree(Files.readString(SCENARIOS.resolve(fileName)));
        root.remove("setup");
        return ScenarioParser.parse(MAPPER.writeValueAsString(root), fileName + " (no setup)");
    }

    /** Capture name and tap to PCM hash, for comparing two runs. */
    static Map<String, String> captureHashes(RunReport report) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Capture c : report.captures().values()) {
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> taps = (Map<String, Map<String, Object>>) c.summary().get("taps");
            taps.forEach((tap, stats) -> out.put(c.name() + "/" + tap, String.valueOf(stats.get("pcmSha256"))));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> stages(RunReport report, String stepId) {
        return (Map<String, Object>) report.step(stepId).get("stages");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> detail(RunReport report, String stepId) {
        return (Map<String, Object>) report.step(stepId).get("detail");
    }
}
