package com.studio.drive.mcp;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JLabel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.DriveIds;
import com.studio.drive.ToyApp;
import com.studio.drive.ToyScenarios;

/**
 * Unit tests for {@link McpDispatcher} and {@link McpCatalog}: protocol revisions, {@code -32601}
 * fallback, flat schemas, omitted {@code ui_capture}, tool mappings, 200-node tree cap, canonical
 * scenario path boundary, structured {@code isError: true} errors, and client notice delivery.
 */
class McpDispatcherTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> FORBIDDEN_SCHEMA_KEYS =
            Set.of("oneOf", "anyOf", "allOf", "$ref", "$defs", "definitions", "additionalProperties");

    @TempDir
    Path dir;

    @Test
    void handshakeRevisionsFallbackAndStaticCatalogAreCompliantAndFlat() throws Exception {
        ToyApp app = ToyApp.create();
        Path scenarios = Files.createDirectory(dir.resolve("scenarios"));
        Path runs = dir.resolve("runs");
        try (DriveEngine engine = app.engine(dir); ClientContext client = engine.connect("mcp")) {
            McpDispatcher dispatcher = new McpDispatcher(engine, new McpDispatcher.Config(scenarios, runs, "abc1234"));

            for (String rev : List.of("2025-11-25", "2025-06-18", "2025-03-26")) {
                var init = dispatcher.dispatch(json(Map.of(
                        "jsonrpc", "2.0", "id", 1, "method", "initialize",
                        "params", Map.of("protocolVersion", rev, "capabilities", Map.of()))), client);
                assertTrue(init.hasResponse());
                JsonNode res = MAPPER.valueToTree(init.response()).get("result");
                assertEquals(rev, res.get("protocolVersion").asText());
                assertEquals("studiodrive", res.get("serverInfo").get("name").asText());
            }

            // Unknown protocol version negotiates to latest supported revision.
            var unknownRev = dispatcher.dispatch(json(Map.of(
                    "jsonrpc", "2.0", "id", 2, "method", "initialize",
                    "params", Map.of("protocolVersion", "2024-01-01"))), client);
            assertEquals("2025-11-25",
                    MAPPER.valueToTree(unknownRev.response()).get("result").get("protocolVersion").asText());

            // Notification produces no reply; ping returns empty object.
            assertFalse(dispatcher.dispatch(json(Map.of(
                    "jsonrpc", "2.0", "method", "notifications/initialized")), client).hasResponse());
            var ping = dispatcher.dispatch(json(Map.of("jsonrpc", "2.0", "id", "p1", "method", "ping")), client);
            assertTrue(MAPPER.valueToTree(ping.response()).get("result").isEmpty());

            // Unknown method (e.g. dual-revision server/discover) returns -32601.
            var discover = dispatcher.dispatch(json(Map.of(
                    "jsonrpc", "2.0", "id", 3, "method", "server/discover")), client);
            JsonNode err = MAPPER.valueToTree(discover.response()).get("error");
            assertEquals(-32601, err.get("code").asInt());

            // Static catalog exposes exactly 8 brand-free tools with flat schemas and no ui_capture.
            var list = dispatcher.dispatch(json(Map.of("jsonrpc", "2.0", "id", 4, "method", "tools/list")), client);
            JsonNode tools = MAPPER.valueToTree(list.response()).get("result").get("tools");
            assertEquals(8, tools.size());
            List<String> names = new ArrayList<>();
            for (JsonNode tool : tools) {
                names.add(tool.get("name").asText());
                assertFalse(tool.has("outputSchema"), "outputSchema must be omitted");
                assertFlatSchema(tool.get("inputSchema"), tool.get("name").asText());
            }
            assertEquals(List.of("drive_status", "fixture_load", "ui_tree", "ui_act",
                    "drive_observe", "audio_measure", "drive_sequence", "scenario_run"), names);
            assertFalse(names.contains("ui_capture"));
        }
    }

    @Test
    void allEightToolsMapCorrectlyEnforceLimitsAndDeliverNotices() throws Exception {
        ToyApp app = ToyApp.create();
        Path scenarios = Files.createDirectory(dir.resolve("scenarios"));
        Path runs = dir.resolve("runs");
        Files.writeString(scenarios.resolve("toy-positive.json"), ToyScenarios.POSITIVE);
        Path outside = Files.writeString(dir.resolve("outside.json"), ToyScenarios.POSITIVE);
        Files.createSymbolicLink(scenarios.resolve("escape.json"), outside);

        try (DriveEngine engine = new DriveEngine(app.config(dir).leases(150, 60_000));
             ClientContext client = engine.connect("mcp")) {
            McpDispatcher dispatcher = new McpDispatcher(engine, new McpDispatcher.Config(scenarios, runs, "deadbeef"));

            // 1. drive_status (includes live coverage and screenshotPolicy: omitted)
            JsonNode status = callOk(dispatcher, client, "drive_status", Map.of());
            assertEquals("sim", status.get("mode").asText());
            assertEquals("omitted", status.get("screenshotPolicy").asText());
            assertTrue(status.has("coverage"), "drive_status must report coverage");
            assertEquals(0, status.get("coverage").get("touchedControls").asInt());

            // 2. fixture_load
            JsonNode loaded = callOk(dispatcher, client, "fixture_load", Map.of("name", "toy.tones"));
            assertEquals(true, loaded.get("ok").asBoolean());
            assertEquals("domain", loaded.get("path").asText());

            // 3. ui_tree (redaction + 200-node cap)
            ToyApp.onEdt(() -> {
                app.status.setText("path " + System.getProperty("user.home") + "/secret");
                for (int i = 0; i < 205; i++) {
                    app.mainPage.add(DriveIds.tag(new JLabel("item-" + i), "toy.extra.n" + i));
                }
            });
            JsonNode tree = callOk(dispatcher, client, "ui_tree", Map.of());
            assertEquals(200, tree.get("nodes").size());
            assertTrue(tree.get("truncated").asBoolean());
            assertTrue(tree.get("total").asInt() >= 210);
            JsonNode statusTree = callOk(dispatcher, client, "ui_tree", Map.of("scope", "toy.status"));
            assertEquals(1, statusTree.get("nodes").size());
            assertFalse(statusTree.get("nodes").get(0).get("text").asText()
                    .contains(System.getProperty("user.home")));

            // 4. ui_act (click, select, set, press, release, release_owned)
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "click", "target", "toy.button")).get("ok").asBoolean());
            assertEquals(1, app.clicks);
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "select", "target", "toy.target", "option", "BOTH")).get("ok").asBoolean());
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "set", "target", "toy.depth", "value", -6.0)).get("ok").asBoolean());
            assertEquals(-6.0, app.engine.depthDb, 1e-6);

            // 5. drive_observe (prefix filter)
            JsonNode obs = callOk(dispatcher, client, "drive_observe", Map.of("prefix", "toy.depth"));
            assertEquals(-6.0, obs.get("state").get("toy.depthDb").asDouble(), 1e-6);
            assertEquals(1, obs.get("state").size());

            // 6. audio_measure (advance, capture, compareTo delta, unknown compareTo refusal without advancing)
            long frameBeforeBadCompare = app.engine.frames;
            JsonNode badCompare = callErr(dispatcher, client, "audio_measure",
                    Map.of("frames", 100, "compareTo", "nonexistent"));
            assertEquals("invalid_value", badCompare.get("error").get("code").asText());
            assertEquals(frameBeforeBadCompare, app.engine.frames, "unknown compareTo must not advance clock");

            assertTrue(callOk(dispatcher, client, "audio_measure",
                    Map.of("action", "advance", "frames", 100)).get("ok").asBoolean());
            JsonNode base = callOk(dispatcher, client, "audio_measure",
                    Map.of("frames", 100, "as", "base"));
            assertTrue(base.get("detail").get("taps").has("a"));

            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "select", "target", "toy.target", "option", "A_ONLY")).get("ok").asBoolean());
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "press", "target", "toy.hold", "holdMs", 5000)).get("ok").asBoolean());
            JsonNode held = callOk(dispatcher, client, "audio_measure",
                    Map.of("frames", 100, "as", "held", "compareTo", "base"));
            assertEquals(-6.0, held.get("delta").get("taps").get("a").get("changeDb").asDouble(), 0.05);
            assertTrue(held.get("delta").get("taps").get("b").get("bitExact").asBoolean());
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "release_owned")).get("ok").asBoolean());
            assertFalse(app.engine.held);

            // 7. drive_sequence (valid + setup.* refused)
            JsonNode setupRefused = callErr(dispatcher, client, "drive_sequence", Map.of(
                    "steps", List.of(Map.of("op", "setup.fixture", "name", "toy.tones"))));
            assertEquals("invalid_scenario", setupRefused.get("error").get("code").asText());

            JsonNode seq = callOk(dispatcher, client, "drive_sequence", Map.of(
                    "steps", List.of(
                            Map.of("op", "ui.press", "target", "toy.hold"),
                            Map.of("op", "measure.capture", "as", "seq_held", "frames", 100),
                            Map.of("op", "ui.release", "target", "toy.hold"))));
            assertEquals("completed_unverified", seq.get("result").asText());
            assertTrue(seq.get("captures").has("seq_held"));

            // 8. scenario_run (canonical path passes and writes evidence; traversal and symlink refused)
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "set", "target", "toy.depth", "value", -12.0)).get("ok").asBoolean());
            JsonNode run = callOk(dispatcher, client, "scenario_run",
                    Map.of("scenario", "toy-positive.json", "keepAudio", false));
            assertEquals("passed", run.get("result").asText());
            assertEquals("omitted", run.get("screenshotPolicy").asText());
            Path manifest = runs.resolve(run.get("runId").asText()).resolve("manifest.json");
            assertTrue(Files.isRegularFile(manifest));

            for (String badPath : List.of("../outside.json", outside.toString(), "escape.json",
                    "drive/scenarios/../outside.json")) {
                JsonNode refused = callErr(dispatcher, client, "scenario_run", Map.of("scenario", badPath));
                assertEquals("not_permitted", refused.get("error").get("code").asText(), badPath);
            }

            // Client notices: interactive press with 150 ms lease expires and attaches notice on next call.
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "press", "target", "toy.hold", "holdMs", 150)).get("ok").asBoolean());
            long deadline = System.nanoTime() + 3_000_000_000L;
            while (!((List<?>) engine.status().get("holds")).isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());
            JsonNode nextReply = callOk(dispatcher, client, "drive_status", Map.of());
            assertTrue(nextReply.has("notices"), "lease expiry notice must arrive on next call");
            assertTrue(nextReply.get("notices").toString().contains("lease_expired"));
            JsonNode secondReply = callOk(dispatcher, client, "drive_status", Map.of());
            assertFalse(secondReply.has("notices"), "notices are drained once");
        }
    }

    @Test
    void unknownToolAndInvalidArgumentsReturnStructuredIsErrorResponses() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir); ClientContext client = engine.connect("mcp")) {
            McpDispatcher dispatcher = new McpDispatcher(engine, McpDispatcher.Config.defaults());
            JsonNode unknown = callErr(dispatcher, client, "ui_capture", Map.of());
            assertEquals("unknown_tool", unknown.get("error").get("code").asText());

            JsonNode badAction = callErr(dispatcher, client, "ui_act", Map.of("action", "drag", "target", "toy.hold"));
            assertEquals("unsupported_action", badAction.get("error").get("code").asText());

            JsonNode missingTarget = callErr(dispatcher, client, "ui_act", Map.of("action", "click"));
            assertEquals("invalid_value", missingTarget.get("error").get("code").asText());
        }
    }

    @Test
    void freeplayBudgetAppearsInDriveStatusAndEnforcesStepLimitOverMcp() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = new DriveEngine(app.config(dir).freeplayBudget(2, 60_000));
             ClientContext client = engine.connect("mcp")) {
            McpDispatcher dispatcher = new McpDispatcher(engine, McpDispatcher.Config.defaults());
            JsonNode initial = callOk(dispatcher, client, "drive_status", Map.of());
            assertTrue(initial.has("freeplay"));
            assertEquals(2, initial.get("freeplay").get("remainingSteps").asInt());
            assertEquals(0, initial.get("coverage").get("touchedControls").asInt());

            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "click", "target", "toy.button")).get("ok").asBoolean());
            assertTrue(callOk(dispatcher, client, "ui_act",
                    Map.of("action", "select", "target", "toy.target", "option", "BOTH")).get("ok").asBoolean());

            JsonNode exhausted = callErr(dispatcher, client, "ui_act",
                    Map.of("action", "click", "target", "toy.button"));
            assertEquals("budget_exhausted", exhausted.get("error").get("code").asText());

            JsonNode after = callOk(dispatcher, client, "drive_status", Map.of());
            assertTrue(after.get("freeplay").get("terminated").asBoolean());
            assertEquals("step_budget_exhausted", after.get("freeplay").get("terminationReason").asText());
            assertEquals(2, after.get("coverage").get("touchedControls").asInt());
        }
    }

    private static JsonNode callOk(McpDispatcher dispatcher, ClientContext client,
                                   String tool, Map<String, Object> args) throws Exception {
        JsonNode result = callRaw(dispatcher, client, tool, args);
        assertFalse(result.get("isError").asBoolean(), () -> "Expected ok for " + tool + ": " + result);
        return MAPPER.readTree(result.get("content").get(0).get("text").asText());
    }

    private static JsonNode callErr(McpDispatcher dispatcher, ClientContext client,
                                    String tool, Map<String, Object> args) throws Exception {
        JsonNode result = callRaw(dispatcher, client, tool, args);
        assertTrue(result.get("isError").asBoolean(), () -> "Expected isError=true for " + tool + ": " + result);
        return MAPPER.readTree(result.get("content").get(0).get("text").asText());
    }

    private static JsonNode callRaw(McpDispatcher dispatcher, ClientContext client,
                                    String tool, Map<String, Object> args) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("jsonrpc", "2.0");
        req.put("id", 1);
        req.put("method", "tools/call");
        req.put("params", Map.of("name", tool, "arguments", args));
        var out = dispatcher.dispatch(json(req), client);
        assertTrue(out.hasResponse());
        JsonNode tree = MAPPER.valueToTree(out.response());
        assertFalse(tree.has("error"), () -> "Unexpected JSON-RPC error: " + tree);
        return tree.get("result");
    }

    private static void assertFlatSchema(JsonNode node, String context) {
        assertNotNull(node, context);
        if (node.isObject()) {
            node.fields().forEachRemaining(e -> {
                assertFalse(FORBIDDEN_SCHEMA_KEYS.contains(e.getKey()),
                        context + " must not contain " + e.getKey());
                assertFlatSchema(e.getValue(), context + "." + e.getKey());
            });
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                assertFlatSchema(child, context + "[]");
            }
        }
    }

    private static String json(Object value) throws Exception {
        return MAPPER.writeValueAsString(value);
    }
}
