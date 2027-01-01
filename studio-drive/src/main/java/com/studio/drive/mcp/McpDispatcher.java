package com.studio.drive.mcp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;

/**
 * Pure JSON-RPC 2.0 and MCP tool dispatcher backed by a {@link DriveEngine}.
 *
 * <p>Handles the MCP handshake ({@code initialize}, {@code notifications/initialized}, {@code ping},
 * {@code tools/list}, {@code tools/call}), maps the 8 structured brand-free tools onto
 * {@link DriveEngine}, enforces the 200-node tree cap and canonical {@code drive/scenarios/} path
 * boundary, redacts all responses, and drains client notices onto every tool reply.
 */
public final class McpDispatcher {

    public static final int MAX_TREE_NODES = 200;
    public static final int ERR_PARSE = -32700;
    public static final int ERR_INVALID_REQUEST = -32600;
    public static final int ERR_METHOD_NOT_FOUND = -32601;
    public static final int ERR_INVALID_PARAMS = -32602;
    public static final int ERR_INTERNAL = -32603;

    private static final long MAX_SCENARIO_BYTES = 1_048_576L;

    private static final ObjectMapper STRICT = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final ObjectMapper COMPACT = new ObjectMapper();

    public record Config(Path scenariosDir, Path runsDir, String gitCommit) {
        public static Config defaults() {
            return new Config(Path.of("drive", "scenarios"), Path.of(".drive", "runs"), null);
        }
    }

    public record DispatchResult(Map<String, Object> response, boolean parseError) {
        public static DispatchResult notification() {
            return new DispatchResult(null, false);
        }

        public boolean hasResponse() {
            return response != null;
        }
    }

    private final DriveEngine engine;
    private final Config config;
    private final AtomicInteger autoCaptureCounter = new AtomicInteger();

    public McpDispatcher(DriveEngine engine, Config config) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.config = config == null ? Config.defaults() : config;
    }

    /** Dispatches a single JSON-RPC 2.0 message string on behalf of {@code client}. */
    public DispatchResult dispatch(String rawJson, ClientContext client) {
        JsonNode root;
        try {
            root = STRICT.readTree(rawJson == null ? "" : rawJson);
        } catch (JsonProcessingException e) {
            return new DispatchResult(errorResponse(null, ERR_PARSE, "Parse error"), true);
        }
        if (root == null || !root.isObject()) {
            return new DispatchResult(errorResponse(null, ERR_INVALID_REQUEST, "Invalid Request"), false);
        }
        boolean hasId = root.has("id");
        Object id = hasId ? jsonId(root.get("id")) : null;
        if (hasId && !isValidId(root.get("id"))) {
            return new DispatchResult(errorResponse(null, ERR_INVALID_REQUEST, "Invalid 'id'"), false);
        }
        if (!"2.0".equals(textOrNull(root.get("jsonrpc")))) {
            return new DispatchResult(errorResponse(id, ERR_INVALID_REQUEST, "Expected jsonrpc 2.0"), false);
        }
        String method = textOrNull(root.get("method"));
        if (method == null || method.isBlank()) {
            return new DispatchResult(errorResponse(id, ERR_INVALID_REQUEST, "Missing 'method'"), false);
        }
        JsonNode params = root.get("params");

        return switch (method) {
            case "initialize" -> {
                if (!hasId) {
                    yield DispatchResult.notification();
                }
                if (params != null && !params.isObject()) {
                    yield new DispatchResult(errorResponse(id, ERR_INVALID_PARAMS, "'params' must be an object"), false);
                }
                String requested = params == null ? null : textOrNull(params.get("protocolVersion"));
                yield new DispatchResult(
                        resultResponse(id, McpCatalog.initializeResult(requested, engine.appDisplayName())), false);
            }
            case "notifications/initialized" -> hasId
                    ? new DispatchResult(resultResponse(id, Map.of()), false)
                    : DispatchResult.notification();
            case "ping" -> hasId
                    ? new DispatchResult(resultResponse(id, Map.of()), false)
                    : DispatchResult.notification();
            case "tools/list" -> hasId
                    ? new DispatchResult(resultResponse(id, Map.of("tools", McpCatalog.tools())), false)
                    : DispatchResult.notification();
            case "tools/call" -> {
                if (!hasId) {
                    yield DispatchResult.notification();
                }
                yield new DispatchResult(handleToolCall(id, params, client), false);
            }
            default -> hasId
                    ? new DispatchResult(errorResponse(id, ERR_METHOD_NOT_FOUND, "Method not found: " + method), false)
                    : DispatchResult.notification();
        };
    }

    private Map<String, Object> handleToolCall(Object id, JsonNode params, ClientContext client) {
        if (params == null || !params.isObject()) {
            return errorResponse(id, ERR_INVALID_PARAMS, "'params' must be an object");
        }
        String toolName = textOrNull(params.get("name"));
        if (toolName == null || toolName.isBlank()) {
            return errorResponse(id, ERR_INVALID_PARAMS, "Missing tool 'name'");
        }
        JsonNode argsNode = params.get("arguments");
        if (argsNode != null && !argsNode.isNull() && !argsNode.isObject()) {
            return errorResponse(id, ERR_INVALID_PARAMS, "'arguments' must be an object");
        }
        JsonNode args = (argsNode == null || argsNode.isNull()) ? COMPACT.createObjectNode() : argsNode;
        if (client == null) {
            return resultResponse(id, toolError(
                    new DriveException(DriveError.NOT_PERMITTED, "No active MCP client session"), List.of()));
        }

        Map<String, Object> payload;
        boolean isError;
        try {
            ToolOutcome outcome = executeTool(toolName, args, client);
            payload = new LinkedHashMap<>(outcome.payload());
            isError = outcome.isError();
        } catch (DriveException e) {
            payload = new LinkedHashMap<>();
            payload.put("ok", false);
            payload.put("error", e.toMap());
            isError = true;
        } catch (Exception e) {
            payload = new LinkedHashMap<>();
            payload.put("ok", false);
            payload.put("error", new DriveException(DriveError.INTERNAL_ERROR,
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()).toMap());
            isError = true;
        }

        List<String> notices = client.drainNotices();
        if (!notices.isEmpty()) {
            payload.put("notices", notices);
        }
        Map<String, Object> redacted = engine.redactor().redact(payload);
        return resultResponse(id, toolContent(redacted, isError));
    }

    private record ToolOutcome(Map<String, Object> payload, boolean isError) {
    }

    private ToolOutcome executeTool(String toolName, JsonNode args, ClientContext client) throws IOException {
        return switch (toolName) {
            case "drive_status" -> executeStatus(args);
            case "fixture_load" -> executeFixtureLoad(args, client);
            case "ui_tree" -> executeUiTree(args);
            case "ui_act" -> executeUiAct(args, client);
            case "drive_observe" -> executeObserve(args);
            case "audio_measure" -> executeAudioMeasure(args, client);
            case "drive_sequence" -> executeSequence(args, client);
            case "scenario_run" -> executeScenarioRun(args);
            default -> {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", Map.of("code", "unknown_tool", "message", "Unknown tool: " + toolName));
                yield new ToolOutcome(err, true);
            }
        };
    }

    private ToolOutcome executeStatus(JsonNode args) {
        rejectUnknownFields(args, Set.of());
        Map<String, Object> status = new LinkedHashMap<>(engine.status());
        status.put("screenshotPolicy", "omitted");
        return new ToolOutcome(status, false);
    }

    private ToolOutcome executeFixtureLoad(JsonNode args, ClientContext client) {
        rejectUnknownFields(args, Set.of("name"));
        String name = requireString(args, "name");
        Map<String, Object> result = engine.loadFixture(name, client);
        return new ToolOutcome(result, !Boolean.TRUE.equals(result.get("ok")));
    }

    private ToolOutcome executeUiTree(JsonNode args) {
        rejectUnknownFields(args, Set.of("scope"));
        String scope = optionalString(args, "scope");
        List<Map<String, Object>> all = engine.tree(scope);
        int total = all.size();
        boolean truncated = total > MAX_TREE_NODES;
        List<Map<String, Object>> nodes = truncated ? new ArrayList<>(all.subList(0, MAX_TREE_NODES)) : all;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        if (scope != null && !scope.isBlank()) {
            out.put("scope", scope);
        }
        out.put("total", total);
        out.put("truncated", truncated);
        out.put("nodes", nodes);
        return new ToolOutcome(out, false);
    }

    private ToolOutcome executeUiAct(JsonNode args, ClientContext client) {
        rejectUnknownFields(args, Set.of("action", "target", "option", "value", "holdMs"));
        String action = requireString(args, "action");
        Step step = switch (action) {
            case "click" -> {
                rejectPresent(args, "option", "value", "holdMs");
                yield Step.of("ui.click", Map.of("target", requireString(args, "target")));
            }
            case "select" -> {
                rejectPresent(args, "value", "holdMs");
                yield Step.of("ui.select", Map.of(
                        "target", requireString(args, "target"),
                        "option", requireString(args, "option")));
            }
            case "set" -> {
                rejectPresent(args, "option", "holdMs");
                yield Step.of("ui.set", Map.of(
                        "target", requireString(args, "target"),
                        "value", requireNumber(args, "value")));
            }
            case "press" -> {
                rejectPresent(args, "option", "value");
                Map<String, Object> stepArgs = new LinkedHashMap<>();
                stepArgs.put("target", requireString(args, "target"));
                if (hasNonNull(args, "holdMs")) {
                    stepArgs.put("holdMs", requireInteger(args, "holdMs"));
                }
                yield Step.of("ui.press", stepArgs);
            }
            case "release" -> {
                rejectPresent(args, "option", "value", "holdMs");
                yield Step.of("ui.release", Map.of("target", requireString(args, "target")));
            }
            case "release_owned" -> {
                rejectPresent(args, "target", "option", "value", "holdMs");
                yield Step.of("ui.releaseOwnedHolds", Map.of());
            }
            default -> throw new DriveException(DriveError.UNSUPPORTED_ACTION,
                    "Unsupported ui_act action: " + action);
        };
        Map<String, Object> result = engine.step(step, client);
        return new ToolOutcome(result, !Boolean.TRUE.equals(result.get("ok")));
    }

    private ToolOutcome executeObserve(JsonNode args) {
        rejectUnknownFields(args, Set.of("prefix", "prefixes"));
        List<String> prefixes = new ArrayList<>();
        String single = optionalString(args, "prefix");
        if (single != null && !single.isBlank()) {
            prefixes.add(single);
        }
        if (hasNonNull(args, "prefixes")) {
            JsonNode arr = args.get("prefixes");
            if (!arr.isArray()) {
                throw new DriveException(DriveError.INVALID_VALUE, "'prefixes' must be an array of strings");
            }
            for (JsonNode item : arr) {
                if (!item.isTextual() || item.asText().isBlank()) {
                    throw new DriveException(DriveError.INVALID_VALUE, "Each entry in 'prefixes' must be a non-empty string");
                }
                prefixes.add(item.asText());
            }
        }
        Map<String, Object> state = prefixes.isEmpty()
                ? engine.observe()
                : engine.observe(prefixes.toArray(String[]::new));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("state", state);
        return new ToolOutcome(out, false);
    }

    private ToolOutcome executeAudioMeasure(JsonNode args, ClientContext client) {
        rejectUnknownFields(args, Set.of("action", "frames", "as", "compareTo"));
        String action = optionalString(args, "action");
        if (action == null) {
            action = "capture";
        }
        int frames = requireInteger(args, "frames");
        if ("advance".equals(action)) {
            rejectPresent(args, "as", "compareTo");
            Map<String, Object> result = engine.step(Step.of("audio.advance", Map.of("frames", frames)), client);
            return new ToolOutcome(result, !Boolean.TRUE.equals(result.get("ok")));
        }
        if (!"capture".equals(action)) {
            throw new DriveException(DriveError.INVALID_VALUE, "'action' must be \"capture\" or \"advance\"");
        }
        String compareTo = optionalString(args, "compareTo");
        if (compareTo != null) {
            if (compareTo.isBlank()) {
                throw new DriveException(DriveError.INVALID_VALUE, "'compareTo' must be non-empty");
            }
            if (!engine.hasCapture(client, compareTo)) {
                throw new DriveException(DriveError.INVALID_VALUE, "Unknown capture '" + compareTo + "'");
            }
        }
        String as = optionalString(args, "as");
        if (as == null) {
            as = "measure-" + autoCaptureCounter.incrementAndGet();
        }
        Map<String, Object> result = engine.step(
                Step.of("measure.capture", Map.of("as", as, "frames", frames)), client);
        boolean ok = Boolean.TRUE.equals(result.get("ok"));
        Map<String, Object> out = new LinkedHashMap<>(result);
        if (ok && compareTo != null) {
            out.put("delta", engine.compareCaptures(client, compareTo, as));
        }
        return new ToolOutcome(out, !ok);
    }

    private ToolOutcome executeSequence(JsonNode args, ClientContext client) throws IOException {
        rejectUnknownFields(args, Set.of("steps"));
        JsonNode stepsNode = args.get("steps");
        if (stepsNode == null || !stepsNode.isArray() || stepsNode.isEmpty()) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "'steps' must be a non-empty array");
        }
        List<Step> steps = ScenarioParser.parseSequence(COMPACT.writeValueAsString(stepsNode), "mcp-sequence");
        RunReport report = engine.sequence(steps, client);
        Map<String, Object> manifest = report.toManifest();
        Map<String, Object> out = new LinkedHashMap<>();
        boolean isError = RunReport.FAILED.equals(report.result()) || RunReport.ERROR.equals(report.result());
        out.put("ok", !isError);
        out.put("result", report.result());
        out.put("runId", report.runId());
        out.put("surface", manifest.get("surface"));
        out.put("clock", manifest.get("clock"));
        out.put("counts", manifest.get("counts"));
        out.put("durationMs", report.durationMs());
        out.put("screenshotPolicy", manifest.get("screenshotPolicy"));
        out.put("captures", manifest.get("captures"));
        out.put("steps", report.steps());
        if (!report.cleanup().isEmpty()) {
            out.put("cleanup", report.cleanup());
        }
        if (report.failedStep() != null) {
            out.put("failedStep", report.failedStep());
        }
        if (report.failure() != null) {
            out.put("failure", report.failure());
        }
        return new ToolOutcome(out, isError);
    }

    private ToolOutcome executeScenarioRun(JsonNode args) throws IOException {
        rejectUnknownFields(args, Set.of("scenario", "params", "keepAudio"));
        String rawPath = requireString(args, "scenario");
        Path realFile = resolveScenarioFile(rawPath);

        Map<String, Object> suppliedParams = Map.of();
        if (hasNonNull(args, "params")) {
            JsonNode paramsNode = args.get("params");
            if (!paramsNode.isObject()) {
                throw new DriveException(DriveError.INVALID_PARAMETER, "'params' must be an object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> converted = COMPACT.convertValue(paramsNode, LinkedHashMap.class);
            suppliedParams = converted;
        }
        boolean keepAudio = false;
        if (hasNonNull(args, "keepAudio")) {
            JsonNode ka = args.get("keepAudio");
            if (!ka.isBoolean()) {
                throw new DriveException(DriveError.INVALID_VALUE, "'keepAudio' must be a boolean");
            }
            keepAudio = ka.asBoolean();
        }

        Scenario scenario = ScenarioParser.parse(realFile);
        RunReport report = engine.run(scenario, suppliedParams);
        Path runsDir = config.runsDir() == null ? Path.of(".drive", "runs") : config.runsDir();
        Path evidenceDir = runsDir.toAbsolutePath().normalize().resolve(report.runId());
        EvidenceWriter.write(evidenceDir, report, engine.redactor(),
                new EvidenceWriter.Options(keepAudio, config.gitCommit(), engine.appDisplayName()));

        Map<String, Object> manifest = report.toManifest();
        boolean isError = RunReport.FAILED.equals(report.result()) || RunReport.ERROR.equals(report.result());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", !isError);
        out.put("result", report.result());
        out.put("runId", report.runId());
        out.put("scenario", manifest.get("scenario"));
        out.put("params", manifest.get("params"));
        out.put("fixtures", manifest.get("fixtures"));
        out.put("surface", manifest.get("surface"));
        out.put("clock", manifest.get("clock"));
        out.put("counts", manifest.get("counts"));
        out.put("durationMs", report.durationMs());
        out.put("screenshotPolicy", manifest.get("screenshotPolicy"));
        out.put("captures", manifest.get("captures"));
        if (report.failedStep() != null) {
            out.put("failedStep", report.failedStep());
        }
        if (report.failure() != null) {
            out.put("failure", report.failure());
        }
        out.put("evidence", formatEvidencePath(evidenceDir));
        return new ToolOutcome(out, isError);
    }

    private Path resolveScenarioFile(String raw) throws IOException {
        if (config.scenariosDir() == null || !Files.isDirectory(config.scenariosDir())) {
            throw new DriveException(DriveError.NOT_PERMITTED, "No scenarios directory is configured");
        }
        if (raw.indexOf('\0') >= 0 || raw.indexOf('\\') >= 0) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Invalid scenario path");
        }
        Path canonicalRoot = config.scenariosDir().toRealPath();
        String trimmed = raw.strip();
        if (!trimmed.startsWith("/") && trimmed.startsWith("drive/scenarios/")) {
            trimmed = trimmed.substring("drive/scenarios/".length());
        }
        if (trimmed.isEmpty()) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Scenario path must name a file inside drive/scenarios/");
        }
        Path requested;
        try {
            requested = Path.of(trimmed);
        } catch (IllegalArgumentException e) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Invalid scenario path");
        }
        for (Path part : requested) {
            if ("..".equals(part.toString())) {
                throw new DriveException(DriveError.NOT_PERMITTED,
                        "Scenario path traversal outside drive/scenarios/ is refused");
            }
        }
        Path candidate = requested.isAbsolute() ? requested : canonicalRoot.resolve(requested);
        if (!candidate.normalize().startsWith(canonicalRoot) || candidate.normalize().equals(canonicalRoot)) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Scenario path must lie inside drive/scenarios/");
        }
        if (Files.isSymbolicLink(candidate)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Symlinked scenario files are not permitted");
        }
        if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
            // Check whether an intermediate symlink escaped the scenarios root even if target is missing.
            Path parent = candidate.getParent();
            while (parent != null && !Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                parent = parent.getParent();
            }
            if (parent != null && !parent.toRealPath().startsWith(canonicalRoot)) {
                throw new DriveException(DriveError.NOT_PERMITTED,
                        "Scenario path must lie inside drive/scenarios/");
            }
            throw new DriveException(DriveError.INVALID_SCENARIO, "No such scenario file: " + raw);
        }
        if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Scenario path must refer to a regular file");
        }
        Path realFile = candidate.toRealPath();
        if (!realFile.startsWith(canonicalRoot) || realFile.equals(canonicalRoot)) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Canonical scenario path must lie inside drive/scenarios/");
        }
        if (!realFile.getFileName().toString().endsWith(".json")) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Scenario file must end with .json");
        }
        if (Files.size(realFile) > MAX_SCENARIO_BYTES) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Scenario file exceeds 1 MiB limit");
        }
        return realFile;
    }

    private String formatEvidencePath(Path evidenceDir) {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (evidenceDir.startsWith(cwd)) {
            return cwd.relativize(evidenceDir).toString();
        }
        return engine.redactor().redact(evidenceDir.toString());
    }

    // ------------------------------------------------------------------ JSON helpers

    public static Map<String, Object> resultResponse(Object id, Object result) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);
        resp.put("result", result);
        return resp;
    }

    public static Map<String, Object> errorResponse(Object id, int code, String message) {
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("code", code);
        err.put("message", message);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);
        resp.put("error", err);
        return resp;
    }

    public static Map<String, Object> toolContent(Map<String, Object> payload, boolean isError) {
        String text;
        try {
            text = COMPACT.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize MCP tool payload", e);
        }
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("type", "text");
        block.put("text", text);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("content", List.of(block));
        res.put("isError", isError);
        return res;
    }

    private Map<String, Object> toolError(DriveException e, List<String> notices) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ok", false);
        payload.put("error", e.toMap());
        if (!notices.isEmpty()) {
            payload.put("notices", notices);
        }
        return toolContent(engine.redactor().redact(payload), true);
    }

    private static void rejectUnknownFields(JsonNode args, Set<String> allowed) {
        args.fieldNames().forEachRemaining(field -> {
            if (!allowed.contains(field)) {
                throw new DriveException(DriveError.INVALID_VALUE, "Unknown argument '" + field + "'");
            }
        });
    }

    private static void rejectPresent(JsonNode args, String... forbidden) {
        for (String key : forbidden) {
            if (hasNonNull(args, key)) {
                throw new DriveException(DriveError.INVALID_VALUE,
                        "Argument '" + key + "' is not allowed for this action");
            }
        }
    }

    private static boolean hasNonNull(JsonNode args, String key) {
        return args.has(key) && !args.get(key).isNull();
    }

    private static String requireString(JsonNode args, String key) {
        JsonNode n = args.get(key);
        if (n == null || !n.isTextual() || n.asText().isBlank()) {
            throw new DriveException(DriveError.INVALID_VALUE, "'" + key + "' must be a non-empty string");
        }
        return n.asText();
    }

    private static String optionalString(JsonNode args, String key) {
        if (!hasNonNull(args, key)) {
            return null;
        }
        JsonNode n = args.get(key);
        if (!n.isTextual()) {
            throw new DriveException(DriveError.INVALID_VALUE, "'" + key + "' must be a string");
        }
        return n.asText();
    }

    private static double requireNumber(JsonNode args, String key) {
        JsonNode n = args.get(key);
        if (n == null || !n.isNumber() || !Double.isFinite(n.asDouble())) {
            throw new DriveException(DriveError.INVALID_VALUE, "'" + key + "' must be a finite number");
        }
        return n.asDouble();
    }

    private static int requireInteger(JsonNode args, String key) {
        JsonNode n = args.get(key);
        if (n == null || !n.isNumber() || !n.canConvertToInt() || n.asDouble() != Math.rint(n.asDouble())) {
            throw new DriveException(DriveError.INVALID_VALUE, "'" + key + "' must be a whole integer");
        }
        return n.asInt();
    }

    private static String textOrNull(JsonNode node) {
        return node != null && node.isTextual() ? node.asText() : null;
    }

    private static boolean isValidId(JsonNode idNode) {
        return idNode == null || idNode.isNull() || idNode.isTextual() || idNode.isIntegralNumber();
    }

    private static Object jsonId(JsonNode idNode) {
        if (idNode == null || idNode.isNull()) {
            return null;
        }
        if (idNode.isTextual()) {
            return idNode.asText();
        }
        if (idNode.canConvertToLong()) {
            return idNode.asLong();
        }
        return idNode.numberValue();
    }
}
