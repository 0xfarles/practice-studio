package com.studio.drive;

import java.util.Iterator;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/** Scenario text for the toy application, with helpers to derive variants. */
public final class ToyScenarios {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Holds the toy surface and proves from audio that only tap {@code a} dropped. */
    public static final String POSITIVE = """
            {
              "drive": 1,
              "name": "toy.hold-ducks-a",
              "requires": { "mode": "sim", "clock": "drive" },
              "setup": [ { "op": "setup.fixture", "name": "toy.tones" } ],
              "steps": [
                { "id": "target-both",  "op": "ui.select", "target": "toy.target", "option": "BOTH" },
                { "id": "advance-both", "op": "audio.advance", "frames": 100 },
                { "id": "engine-both",  "op": "assert.state", "path": "toy.targets", "equals": ["a", "b"] },
                { "id": "target-a",     "op": "ui.select", "target": "toy.target", "option": "A_ONLY" },
                { "id": "advance-a",    "op": "audio.advance", "frames": 100 },
                { "id": "engine-a",     "op": "assert.state", "path": "toy.targets", "equals": ["a"] },
                { "id": "baseline",     "op": "measure.capture", "as": "baseline", "frames": 1000 },
                { "id": "audible",      "op": "assert.nonSilent", "capture": "baseline", "taps": ["a", "b"], "minRmsDb": -40 },
                { "id": "press",        "op": "ui.press", "target": "toy.hold" },
                { "id": "ui-held",      "op": "assert.ui", "target": "toy.status", "text": "HELD" },
                { "id": "engine-held",  "op": "assert.state", "path": "toy.held", "equals": true },
                { "id": "held",         "op": "measure.capture", "as": "held", "frames": 1000 },
                { "id": "a-ducked",     "op": "assert.changeDb", "from": "baseline", "to": "held", "tap": "a", "expectDb": -12.0, "toleranceDb": 0.05 },
                { "id": "b-intact",     "op": "assert.unchanged", "from": "baseline", "to": "held", "taps": ["b"], "match": "bitExact" },
                { "id": "release",      "op": "ui.release", "target": "toy.hold" },
                { "id": "recovered",    "op": "measure.capture", "as": "recovered", "frames": 1000 },
                { "id": "back",         "op": "assert.unchanged", "from": "baseline", "to": "recovered", "taps": ["a", "b"], "match": "bitExact" }
              ],
              "finally": [ { "op": "ui.releaseOwnedHolds" } ]
            }
            """;

    /** The same check with the duck depth as a typed parameter. */
    public static final String DEPTH = """
            {
              "drive": 1,
              "name": "toy.hold-depth",
              "params": { "depthDb": { "type": "number", "unit": "dB", "min": -24, "max": -3, "step": 0.1, "default": -12 } },
              "setup": [ { "op": "setup.fixture", "name": "toy.tones" } ],
              "steps": [
                { "id": "set-depth", "op": "ui.set", "target": "toy.depth", "value": { "$param": "depthDb" } },
                { "id": "baseline",  "op": "measure.capture", "as": "baseline", "frames": 1000 },
                { "id": "press",     "op": "ui.press", "target": "toy.hold" },
                { "id": "held",      "op": "measure.capture", "as": "held", "frames": 1000 },
                { "id": "a-ducked",  "op": "assert.changeDb", "from": "baseline", "to": "held", "tap": "a", "expectDb": { "$param": "depthDb" }, "toleranceDb": 0.05 },
                { "id": "release",   "op": "ui.release", "target": "toy.hold" }
              ]
            }
            """;

    private ToyScenarios() {
    }

    public static Scenario positive() {
        return ScenarioParser.parse(POSITIVE, "toy-positive");
    }

    /** The positive scenario with the named steps removed. */
    public static Scenario positiveWithout(String... stepIds) {
        return ScenarioParser.parse(without(POSITIVE, stepIds), "toy-positive-variant");
    }

    public static String without(String json, String... stepIds) {
        try {
            ObjectNode root = (ObjectNode) MAPPER.readTree(json);
            Set<String> drop = Set.of(stepIds);
            ArrayNode steps = (ArrayNode) root.get("steps");
            for (Iterator<JsonNode> it = steps.iterator(); it.hasNext(); ) {
                if (drop.contains(it.next().path("id").asText())) {
                    it.remove();
                }
            }
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Replaces one field of one step. */
    public static String withStepField(String json, String stepId, String field, Object value) {
        try {
            ObjectNode root = (ObjectNode) MAPPER.readTree(json);
            for (JsonNode step : root.get("steps")) {
                if (stepId.equals(step.path("id").asText())) {
                    ((ObjectNode) step).set(field, MAPPER.valueToTree(value));
                }
            }
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String withoutSetup(String json) {
        try {
            ObjectNode root = (ObjectNode) MAPPER.readTree(json);
            root.remove("setup");
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
