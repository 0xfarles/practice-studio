package com.studio.drive.mcp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Standalone lightweight stdio-to-loopback MCP bridge.
 *
 * <p>Speaks line-delimited JSON-RPC 2.0 on {@code stdin}/{@code stdout}. {@code stdout} emits only
 * valid single-line JSON-RPC messages; all diagnostics go strictly to {@code stderr}. Handles
 * {@code initialize}, {@code notifications/initialized}, {@code ping}, and static {@code tools/list}
 * locally even when no simulator instance is running, forwards {@code tools/call} to the live
 * loopback instance described in {@code <driveHome>/instances/<name>.json}, maintains a single
 * per-process server session, and sends a bounded disconnect notification on {@code stdin} EOF or
 * {@code SIGTERM} so active holds release within {@code < 1 s}.
 */
public final class StdioBridge {

    private static final int CONNECT_TIMEOUT_MS = 2_000;
    private static final int READ_TIMEOUT_MS = 32_000;
    private static final int DISCONNECT_CONNECT_TIMEOUT_MS = 300;
    private static final int DISCONNECT_READ_TIMEOUT_MS = 600;

    private static final ObjectMapper STRICT = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final ObjectMapper COMPACT = new ObjectMapper();
    private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Path driveHome;
    private final String driveName;
    private final boolean customHome;
    private final boolean customName;
    private final InputStream in;
    private final PrintStream out;
    private final PrintStream err;

    private boolean disconnectSent;
    private volatile InstanceRegistry.InstanceInfo activeInstance;
    private volatile String activeSessionId;

    public StdioBridge(Path driveHome, String driveName, InputStream in, PrintStream out, PrintStream err) {
        this(driveHome, driveName, false, false, in, out, err);
    }

    StdioBridge(Path driveHome, String driveName, boolean customHome, boolean customName,
                InputStream in, PrintStream out, PrintStream err) {
        InstanceRegistry.validateName(driveName);
        this.driveHome = driveHome;
        this.driveName = driveName;
        this.customHome = customHome;
        this.customName = customName;
        this.in = in;
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        PrintStream rpcOut = System.out;
        try {
            Options opts = parseArgs(args);
            if (opts.printConfig() != null) {
                rpcOut.println(renderClientConfig(opts));
                rpcOut.flush();
                return;
            }
            // Guarantee stdout can never be polluted by any library or accidental System.out call.
            System.setOut(System.err);
            StdioBridge bridge = new StdioBridge(
                    opts.driveHome(), opts.driveName(), opts.customHome(), opts.customName(),
                    System.in, rpcOut, System.err);
            Thread hook = new Thread(bridge::notifyDisconnect, "studio-drive-bridge-disconnect");
            Runtime.getRuntime().addShutdownHook(hook);
            try {
                bridge.run();
            } finally {
                bridge.notifyDisconnect();
                try {
                    Runtime.getRuntime().removeShutdownHook(hook);
                } catch (IllegalStateException shuttingDown) {
                    // Shutdown already in progress.
                }
            }
        } catch (IllegalArgumentException e) {
            System.err.println("ERROR: " + e.getMessage());
            System.exit(2);
        } catch (Exception e) {
            System.err.println("ERROR: " + e.getMessage());
            System.exit(1);
        }
    }

    record Options(Path driveHome, String driveName, boolean customHome, boolean customName, String printConfig) {
    }

    static Options parseArgs(String[] args) {
        Path driveHome = Path.of(".drive");
        String driveName = "sim";
        boolean customHome = false;
        boolean customName = false;
        String printConfig = null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--drive-home" -> {
                    driveHome = Path.of(requireValue(args, ++i, arg));
                    customHome = true;
                }
                case "--drive-name" -> {
                    driveName = requireValue(args, ++i, arg);
                    InstanceRegistry.validateName(driveName);
                    customName = true;
                }
                case "--print-config" -> {
                    printConfig = requireValue(args, ++i, arg);
                    if (!"claude".equals(printConfig) && !"antigravity".equals(printConfig)) {
                        throw new IllegalArgumentException(
                                "--print-config supports 'claude' or 'antigravity', got: " + printConfig);
                    }
                }
                default -> throw new IllegalArgumentException("Unknown option: " + arg);
            }
        }
        return new Options(driveHome, driveName, customHome, customName, printConfig);
    }

    static String renderClientConfig(Options opts) throws JsonProcessingException {
        String scriptProp = System.getProperty("studio.drive.mcp.script");
        String command = (scriptProp != null && !scriptProp.isBlank())
                ? scriptProp
                : Path.of("scripts", "studio-drive-mcp.sh").toAbsolutePath().normalize().toString();
        List<String> bridgeArgs = new ArrayList<>();
        if (opts.customHome()) {
            bridgeArgs.add("--drive-home");
            bridgeArgs.add(opts.driveHome().toString());
        }
        if (opts.customName()) {
            bridgeArgs.add("--drive-name");
            bridgeArgs.add(opts.driveName());
        }
        Map<String, Object> server = new LinkedHashMap<>();
        server.put("command", command);
        server.put("args", bridgeArgs);

        Map<String, Object> servers = new LinkedHashMap<>();
        servers.put(McpCatalog.SERVER_NAME, server);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("mcpServers", servers);
        return PRETTY.writeValueAsString(root);
    }

    /** Processes JSON-RPC lines until {@code in} hits EOF, then notifies the server of disconnect. */
    public void run() throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String reply = handleLine(line);
                if (reply != null) {
                    out.println(reply);
                    out.flush();
                }
            }
        } finally {
            notifyDisconnect();
        }
    }

    String handleLine(String line) {
        JsonNode root;
        try {
            root = STRICT.readTree(line);
        } catch (JsonProcessingException e) {
            return serialize(McpDispatcher.errorResponse(null, McpDispatcher.ERR_PARSE, "Parse error"));
        }
        if (root == null || !root.isObject()) {
            return serialize(McpDispatcher.errorResponse(null, McpDispatcher.ERR_INVALID_REQUEST, "Invalid Request"));
        }
        boolean hasId = root.has("id");
        Object id = hasId ? jsonId(root.get("id")) : null;
        if (hasId && !isValidId(root.get("id"))) {
            return serialize(McpDispatcher.errorResponse(null, McpDispatcher.ERR_INVALID_REQUEST, "Invalid 'id'"));
        }
        if (!"2.0".equals(textOrNull(root.get("jsonrpc")))) {
            return serialize(McpDispatcher.errorResponse(id, McpDispatcher.ERR_INVALID_REQUEST, "Expected jsonrpc 2.0"));
        }
        String method = textOrNull(root.get("method"));
        if (method == null || method.isBlank()) {
            return serialize(McpDispatcher.errorResponse(id, McpDispatcher.ERR_INVALID_REQUEST, "Missing 'method'"));
        }
        JsonNode params = root.get("params");

        return switch (method) {
            case "initialize" -> {
                if (!hasId) {
                    yield null;
                }
                if (params != null && !params.isObject()) {
                    yield serialize(McpDispatcher.errorResponse(
                            id, McpDispatcher.ERR_INVALID_PARAMS, "'params' must be an object"));
                }
                String requested = params == null ? null : textOrNull(params.get("protocolVersion"));
                String negotiated = McpCatalog.negotiateProtocolVersion(requested);
                String clientName = params != null && params.has("clientInfo") && params.get("clientInfo").isObject()
                        ? params.get("clientInfo").path("name").asText("unknown")
                        : "unknown";
                err.println("[studiodrive] initialize client=" + clientName
                        + " requested=" + (requested == null ? "none" : requested)
                        + " negotiated=" + negotiated);
                yield serialize(McpDispatcher.resultResponse(id, McpCatalog.initializeResult(requested, null)));
            }
            case "notifications/initialized" -> hasId
                    ? serialize(McpDispatcher.resultResponse(id, Map.of()))
                    : null;
            case "ping" -> hasId
                    ? serialize(McpDispatcher.resultResponse(id, Map.of()))
                    : null;
            case "tools/list" -> hasId
                    ? serialize(McpDispatcher.resultResponse(id, Map.of("tools", McpCatalog.tools())))
                    : null;
            case "tools/call" -> {
                if (!hasId) {
                    yield null;
                }
                yield forwardToolCall(id, params, line);
            }
            default -> hasId
                    ? serialize(McpDispatcher.errorResponse(
                            id, McpDispatcher.ERR_METHOD_NOT_FOUND, "Method not found: " + method))
                    : null;
        };
    }

    private String forwardToolCall(Object id, JsonNode params, String rawRequestLine) {
        if (params == null || !params.isObject()) {
            return serialize(McpDispatcher.errorResponse(
                    id, McpDispatcher.ERR_INVALID_PARAMS, "'params' must be an object"));
        }
        String toolName = textOrNull(params.get("name"));
        if (toolName == null || toolName.isBlank()) {
            return serialize(McpDispatcher.errorResponse(
                    id, McpDispatcher.ERR_INVALID_PARAMS, "Missing tool 'name'"));
        }
        JsonNode argsNode = params.get("arguments");
        if (argsNode != null && !argsNode.isNull() && !argsNode.isObject()) {
            return serialize(McpDispatcher.errorResponse(
                    id, McpDispatcher.ERR_INVALID_PARAMS, "'arguments' must be an object"));
        }

        Optional<InstanceRegistry.InstanceInfo> discovered;
        try {
            discovered = InstanceRegistry.read(driveHome, driveName);
        } catch (IOException e) {
            return noInstanceResponse(id, "unreadable_instance");
        }
        if (discovered.isEmpty()) {
            clearSession();
            return noInstanceResponse(id, "missing_instance_file");
        }
        InstanceRegistry.InstanceInfo instance = discovered.get();
        if (!isPidAlive(instance.pid())) {
            clearSession();
            return noInstanceResponse(id, "stale_pid");
        }
        if (activeInstance == null || !activeInstance.instanceId().equals(instance.instanceId())) {
            synchronized (this) {
                activeInstance = instance;
                activeSessionId = null;
                disconnectSent = false;
            }
        }

        try {
            HttpReply reply = postLoopback(instance, activeSessionId, rawRequestLine,
                    CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
            if (reply.sessionHeader() != null && !reply.sessionHeader().isBlank()) {
                activeSessionId = reply.sessionHeader();
            }
            if (reply.status() == 200 && reply.body() != null && !reply.body().isBlank()) {
                // Parse and re-emit compact single-line JSON so stdout stays strictly single-line JSON-RPC.
                JsonNode parsed = COMPACT.readTree(reply.body());
                return COMPACT.writeValueAsString(parsed);
            }
            if (reply.status() == 401) {
                clearSession();
                return toolErrorResponse(id, "unauthorized",
                        "Simulator rejected bridge credentials; restart the simulator if needed.");
            }
            return toolErrorResponse(id, "transport_error",
                    "Simulator loopback endpoint returned HTTP " + reply.status());
        } catch (ConnectException deadPort) {
            clearSession();
            return noInstanceResponse(id, "dead_port");
        } catch (IOException io) {
            clearSession();
            return toolErrorResponse(id, "transport_error",
                    "Failed to reach simulator loopback endpoint: " + io.getClass().getSimpleName());
        }
    }

    /**
     * Sends a best-effort bounded disconnect notification so active holds release in {@code < 1 s}.
     * Synchronized so a {@code SIGTERM} shutdown hook waits for an in-flight {@code stdin}-EOF
     * notification to finish before the JVM halts.
     */
    public synchronized void notifyDisconnect() {
        InstanceRegistry.InstanceInfo instance = activeInstance;
        String sessionId = activeSessionId;
        if (disconnectSent || instance == null || sessionId == null || sessionId.isBlank()) {
            return;
        }
        disconnectSent = true;
        activeSessionId = null;
        try {
            String body = "{\"jsonrpc\":\"2.0\",\"method\":\"" + DriveHttpEndpoint.METHOD_SESSION_CLOSED + "\"}";
            postLoopback(instance, sessionId, body, DISCONNECT_CONNECT_TIMEOUT_MS, DISCONNECT_READ_TIMEOUT_MS);
        } catch (IOException e) {
            err.println("[studiodrive] disconnect notify failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void clearSession() {
        activeInstance = null;
        activeSessionId = null;
    }

    private record HttpReply(int status, String sessionHeader, String body) {
    }

    private static HttpReply postLoopback(InstanceRegistry.InstanceInfo instance, String sessionId,
                                          String body, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        URI uri = URI.create("http://127.0.0.1:" + instance.port() + DriveHttpEndpoint.PATH_MCP);
        HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("Authorization", "Bearer " + instance.token());
        if (sessionId != null && !sessionId.isBlank()) {
            conn.setRequestProperty(DriveHttpEndpoint.HEADER_SESSION, sessionId);
        }
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(payload.length);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload);
        }
        int status = conn.getResponseCode();
        String responseSession = conn.getHeaderField(DriveHttpEndpoint.HEADER_SESSION);
        InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String responseBody = "";
        if (stream != null) {
            try (InputStream s = stream) {
                responseBody = new String(s.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        conn.disconnect();
        return new HttpReply(status, responseSession, responseBody);
    }

    private String noInstanceResponse(Object id, String reason) {
        String launch = buildLaunchCommand();
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("code", "no_instance");
        err.put("message", "No running simulator instance named '" + driveName + "' is available. "
                + "Start one with: " + launch);
        err.put("instance", driveName);
        err.put("reason", reason);
        err.put("launch", launch);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ok", false);
        payload.put("error", err);
        return serialize(McpDispatcher.resultResponse(id, McpDispatcher.toolContent(payload, true)));
    }

    private String toolErrorResponse(Object id, String code, String message) {
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("code", code);
        err.put("message", message);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ok", false);
        payload.put("error", err);
        return serialize(McpDispatcher.resultResponse(id, McpDispatcher.toolContent(payload, true)));
    }

    private String buildLaunchCommand() {
        StringBuilder sb = new StringBuilder("./scripts/run-drive-sim.sh");
        if (customName) {
            sb.append(" --drive-name ").append(driveName);
        }
        if (customHome) {
            sb.append(" --drive-home ").append(driveHome);
        }
        return sb.toString();
    }

    private static boolean isPidAlive(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }

    private static String serialize(Map<String, Object> response) {
        try {
            return COMPACT.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length || args[index].isBlank() || args[index].startsWith("--")) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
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
