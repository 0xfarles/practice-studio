package com.studio.drive.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Static MCP protocol metadata and the 8 brand-free structured tool definitions.
 *
 * <p>All schemas are flat JSON Schema objects with no {@code oneOf}, {@code anyOf}, {@code allOf},
 * {@code $ref}, or {@code additionalProperties}. Raw Swing pixel capture is intentionally omitted
 * ({@code screenshotPolicy: omitted}).
 */
public final class McpCatalog {

    public static final String SERVER_NAME = "studiodrive";
    public static final String SERVER_VERSION = "0.1.0";
    public static final String LATEST_PROTOCOL_VERSION = "2025-11-25";
    public static final List<String> SUPPORTED_PROTOCOL_VERSIONS =
            List.of("2025-11-25", "2025-06-18", "2025-03-26");

    private static final List<Map<String, Object>> TOOLS = buildTools();

    private McpCatalog() {
    }

    public static String negotiateProtocolVersion(String requested) {
        if (requested != null && SUPPORTED_PROTOCOL_VERSIONS.contains(requested)) {
            return requested;
        }
        return LATEST_PROTOCOL_VERSION;
    }

    public static Map<String, Object> initializeResult(String requestedVersion, String appDisplayName) {
        Map<String, Object> serverInfo = new LinkedHashMap<>();
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", SERVER_VERSION);
        if (appDisplayName != null && !appDisplayName.isBlank()) {
            serverInfo.put("title", appDisplayName);
        }
        Map<String, Object> toolsCap = new LinkedHashMap<>();
        toolsCap.put("listChanged", false);
        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("tools", toolsCap);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", negotiateProtocolVersion(requestedVersion));
        result.put("capabilities", capabilities);
        result.put("serverInfo", serverInfo);
        return result;
    }

    public static List<Map<String, Object>> tools() {
        return TOOLS;
    }

    private static List<Map<String, Object>> buildTools() {
        return List.of(
                tool("drive_status",
                        "Return simulator mode, surface, audio clock, active holds with remaining leases, "
                                + "available and loaded fixtures, live control coverage, optional freeplay budget, "
                                + "and permission boundaries.",
                        schema(Map.of(), List.of())),
                tool("fixture_load",
                        "Simulation only: load a named fixture from drive/fixtures/ to establish a known audio "
                                + "baseline. Recorded as domain setup.",
                        schema(ordered(
                                "name", prop("string",
                                        "Fixture name without .json extension (for example: mixer.separated-stems).")),
                                List.of("name"))),
                tool("ui_tree",
                        "Inspect tagged UI controls, optionally filtered by an ID prefix. Returns typed value "
                                + "metadata, redacted and capped at 200 nodes.",
                        schema(ordered(
                                "scope", prop("string",
                                        "Optional ID or dotted prefix to filter controls (for example: mixer.space).")),
                                List.of())),
                tool("ui_act",
                        "Operate a tagged control through its real UI listener: click, select, set, press "
                                + "(with optional holdMs lease), release, or release_owned.",
                        schema(ordered(
                                "action", enumProp(
                                        List.of("click", "select", "set", "press", "release", "release_owned"),
                                        "UI action to perform."),
                                "target", prop("string",
                                        "Stable control ID (required for all actions except release_owned)."),
                                "option", prop("string",
                                        "Stable option key for select (tab key or combo option name)."),
                                "value", prop("number",
                                        "Numeric value in real control units for set."),
                                "holdMs", prop("integer",
                                        "Optional wall-clock hold lease in milliseconds for press (1 to 60000; default 5000).")),
                                List.of("action"))),
                tool("drive_observe",
                        "Read current adapter state paths, optionally filtered by one or more key prefixes.",
                        schema(ordered(
                                "prefix", prop("string",
                                        "Optional single state key prefix filter (for example: mixer.space)."),
                                "prefixes", arrayProp("string",
                                        "Optional list of state key prefix filters.")),
                                List.of())),
                tool("audio_measure",
                        "Simulation only: advance the manual audio clock by N frames, or capture N frames returning "
                                + "per-tap RMS, peak, PCM SHA-256, and an optional delta against an earlier capture.",
                        schema(ordered(
                                "action", enumProp(
                                        List.of("capture", "advance"),
                                        "Whether to capture PCM metrics (default) or advance frames without storing a capture."),
                                "frames", prop("integer",
                                        "Number of 48 kHz frames to render (1 to 1440000)."),
                                "as", prop("string",
                                        "Optional capture name when action is capture (auto-generated if omitted)."),
                                "compareTo", prop("string",
                                        "Optional name of an earlier capture to compare against (returns per-tap changeDb, residualDb, bitExact).")),
                                List.of("frames"))),
                tool("drive_sequence",
                        "Simulation only: run an ordered list of v1 Drive steps on the manual audio clock in one call, "
                                + "releasing owned holds at the end. Bounded at 32 steps and 30 s of audio; setup.* is refused.",
                        schema(ordered(
                                "steps", arrayProp("object",
                                        "Ordered list of v1 Drive step objects (ui.*, audio.advance, measure.capture, assert.*). "
                                                + "At most 32 steps; no setup.* operations.")),
                                List.of("steps"))),
                tool("scenario_run",
                        "Run a reviewed v1 scenario file strictly inside drive/scenarios/ with optional parameters, "
                                + "writing redacted evidence under the Drive home runs directory.",
                        schema(ordered(
                                "scenario", prop("string",
                                        "Relative path of a scenario JSON file inside drive/scenarios/ "
                                                + "(for example: mixer-give-me-space-drums-only.json)."),
                                "params", prop("object",
                                        "Optional map of parameter values declared by the scenario."),
                                "keepAudio", prop("boolean",
                                        "Optional: retain 48 kHz float32 WAV captures in the evidence directory even on pass (default false).")),
                                List.of("scenario")))
        );
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> inputSchema) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("name", name);
        t.put("description", description);
        t.put("inputSchema", inputSchema);
        return java.util.Collections.unmodifiableMap(t);
    }

    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("type", "object");
        s.put("properties", properties);
        if (!required.isEmpty()) {
            s.put("required", required);
        }
        return java.util.Collections.unmodifiableMap(s);
    }

    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", type);
        p.put("description", description);
        return java.util.Collections.unmodifiableMap(p);
    }

    private static Map<String, Object> enumProp(List<String> values, String description) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "string");
        p.put("enum", values);
        p.put("description", description);
        return java.util.Collections.unmodifiableMap(p);
    }

    private static Map<String, Object> arrayProp(String itemType, String description) {
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("type", itemType);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "array");
        p.put("items", java.util.Collections.unmodifiableMap(items));
        p.put("description", description);
        return java.util.Collections.unmodifiableMap(p);
    }

    private static Map<String, Object> ordered(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return java.util.Collections.unmodifiableMap(m);
    }
}
