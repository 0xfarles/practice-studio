package com.studio.drive.mcp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Hardened in-app loopback HTTP endpoint for MCP JSON-RPC 2.0 traffic.
 *
 * <p>Binds strictly to IPv4 {@code 127.0.0.1} on ephemeral port {@code 0}, exposes only
 * {@code POST /mcp}, enforces constant-time bearer auth, rejects any {@code Origin} header,
 * requires literal {@code Host: 127.0.0.1:<port>}, enforces a streaming 1 MiB body ceiling and a
 * bounded execution timeout ({@code <= 30 s}), maps each client session to its own
 * {@link ClientContext}, and unregisters its private instance file cleanly on shutdown.
 */
public final class DriveHttpEndpoint implements AutoCloseable {

    public static final String PATH_MCP = "/mcp";
    public static final String HEADER_SESSION = "X-Studio-Drive-Session";
    public static final String METHOD_SESSION_CLOSED = "notifications/session_closed";
    public static final int MAX_BODY_BYTES = 1_048_576;
    public static final long DEFAULT_EXCHANGE_TIMEOUT_MS = 30_000L;

    private static final int MAX_SESSIONS = 32;
    private static final ObjectMapper COMPACT = new ObjectMapper();

    private static final class SessionEntry {
        final ClientContext client;
        volatile long lastUsedNanos = System.nanoTime();

        SessionEntry(ClientContext client) {
            this.client = client;
        }

        void touch() {
            lastUsedNanos = System.nanoTime();
        }
    }

    private final DriveEngine engine;
    private final McpDispatcher dispatcher;
    private final long exchangeTimeoutMs;
    private final String token;
    private final byte[] tokenBytes;
    private final HttpServer server;
    private final InetSocketAddress boundAddress;
    private final String expectedHost;
    private final ExecutorService httpPool;
    private final ExecutorService dispatchPool;
    private final ConcurrentHashMap<String, SessionEntry> sessions = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile Path registeredHome;
    private volatile String registeredName;

    public DriveHttpEndpoint(DriveEngine engine, McpDispatcher dispatcher) throws IOException {
        this(engine, dispatcher, DEFAULT_EXCHANGE_TIMEOUT_MS);
    }

    public DriveHttpEndpoint(DriveEngine engine, McpDispatcher dispatcher, long exchangeTimeoutMs)
            throws IOException {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        if (exchangeTimeoutMs < 50 || exchangeTimeoutMs > DEFAULT_EXCHANGE_TIMEOUT_MS) {
            throw new IllegalArgumentException("exchangeTimeoutMs must be between 50 and " + DEFAULT_EXCHANGE_TIMEOUT_MS);
        }
        this.exchangeTimeoutMs = exchangeTimeoutMs;

        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        this.token = HexFormat.of().formatHex(raw);
        this.tokenBytes = token.getBytes(StandardCharsets.UTF_8);

        InetAddress loopbackV4 = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        if (!loopbackV4.isLoopbackAddress() || !"127.0.0.1".equals(loopbackV4.getHostAddress())) {
            throw new IllegalStateException("Expected IPv4 loopback 127.0.0.1");
        }
        this.server = HttpServer.create(new InetSocketAddress(loopbackV4, 0), 0);
        this.boundAddress = server.getAddress();
        this.expectedHost = "127.0.0.1:" + boundAddress.getPort();
        this.httpPool = Executors.newFixedThreadPool(4,
                Thread.ofPlatform().daemon().name("studio-drive-http-", 0).factory());
        this.dispatchPool = Executors.newFixedThreadPool(2,
                Thread.ofPlatform().daemon().name("studio-drive-mcp-worker-", 0).factory());

        server.createContext("/", this::handleExchange);
        server.setExecutor(httpPool);
        server.start();
    }

    /** Writes {@code <driveHome>/instances/<name>.json} with {@code 0600} permissions and remembers it for unlink. */
    public Path register(Path driveHome, String name) throws IOException {
        if (closed.get()) {
            throw new IllegalStateException("Endpoint is closed");
        }
        InstanceRegistry.validateName(name);
        InstanceRegistry.InstanceInfo info = new InstanceRegistry.InstanceInfo(
                name,
                ProcessHandle.current().pid(),
                port(),
                token,
                engine.instanceId(),
                engine.surface(),
                Instant.now().toString());
        Path file = InstanceRegistry.write(driveHome, info);
        this.registeredHome = driveHome;
        this.registeredName = name;
        return file;
    }

    public int port() {
        return boundAddress.getPort();
    }

    public InetSocketAddress address() {
        return boundAddress;
    }

    public URI endpointUri() {
        return URI.create("http://127.0.0.1:" + port() + PATH_MCP);
    }

    public String token() {
        return token;
    }

    public int activeSessionCount() {
        return sessions.size();
    }

    private void handleExchange(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (closed.get()) {
                sendJson(exchange, 503, Map.of("error", "endpoint_closed"));
                return;
            }
            // 1. Exact path check (no trailing segments or query string).
            if (!PATH_MCP.equals(exchange.getRequestURI().toString())) {
                sendJson(exchange, 404, Map.of("error", "not_found"));
                return;
            }
            // 2. Method check: POST only.
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "POST");
                sendJson(exchange, 405, Map.of("error", "method_not_allowed"));
                return;
            }
            Headers headers = exchange.getRequestHeaders();
            // 3. Refuse any Origin header to block browser/CSRF requests.
            if (headers.containsKey("Origin")) {
                sendJson(exchange, 403, Map.of("error", "origin_forbidden"));
                return;
            }
            // 4. Require literal Host: 127.0.0.1:<boundPort> to block DNS rebinding.
            List<String> hosts = headers.get("Host");
            if (hosts == null || hosts.isEmpty()) {
                sendJson(exchange, 400, Map.of("error", "missing_host"));
                return;
            }
            if (hosts.size() != 1 || !expectedHost.equals(hosts.get(0))) {
                sendJson(exchange, 403, Map.of("error", "invalid_host"));
                return;
            }
            // 5. Constant-time Bearer token check.
            if (!isAuthorized(headers)) {
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer realm=\"studiodrive\"");
                sendJson(exchange, 401, Map.of("error", "unauthorized"));
                return;
            }
            // 6. Content-Length pre-check and streaming 1 MiB body limit.
            List<String> contentLengths = headers.get("Content-Length");
            if (contentLengths != null && !contentLengths.isEmpty()) {
                if (contentLengths.size() != 1) {
                    sendJson(exchange, 400, Map.of("error", "invalid_content_length"));
                    return;
                }
                long declared;
                try {
                    declared = Long.parseLong(contentLengths.get(0).trim());
                } catch (NumberFormatException e) {
                    sendJson(exchange, 400, Map.of("error", "invalid_content_length"));
                    return;
                }
                if (declared < 0) {
                    sendJson(exchange, 400, Map.of("error", "invalid_content_length"));
                    return;
                }
                if (declared > MAX_BODY_BYTES) {
                    sendJson(exchange, 413, Map.of("error", "payload_too_large"));
                    return;
                }
            }
            // 7. Optional Content-Type check (must be application/json when provided).
            String contentType = headers.getFirst("Content-Type");
            if (contentType != null && !contentType.isBlank()) {
                String media = contentType.split(";", 2)[0].trim();
                if (!"application/json".equalsIgnoreCase(media)) {
                    sendJson(exchange, 415, Map.of("error", "unsupported_media_type"));
                    return;
                }
            }

            byte[] bodyBytes = readBoundedBody(exchange.getRequestBody());
            if (bodyBytes == null) {
                sendJson(exchange, 413, Map.of("error", "payload_too_large"));
                return;
            }
            String body = new String(bodyBytes, StandardCharsets.UTF_8);

            // 8. Handle bridge disconnect notification directly without waiting on opLock.
            if (isSessionClosedNotification(body)) {
                String sessionId = headers.getFirst(HEADER_SESSION);
                if (sessionId != null && !sessionId.isBlank()) {
                    closeSession(sessionId);
                }
                exchange.getResponseHeaders().set("Cache-Control", "no-store");
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            // 9. Resolve or create per-bridge ClientContext session.
            String requestedSession = headers.getFirst(HEADER_SESSION);
            ClientContext client;
            String issuedSessionHeader = null;
            if (requestedSession == null || requestedSession.isBlank()) {
                client = createSession();
                if (client == null) {
                    sendJson(exchange, 503, Map.of("error", "session_unavailable"));
                    return;
                }
                issuedSessionHeader = client.id();
            } else {
                SessionEntry entry = sessions.get(requestedSession);
                if (entry == null) {
                    sendUnknownSessionError(exchange, body);
                    return;
                }
                entry.touch();
                client = entry.client;
            }

            if (issuedSessionHeader != null) {
                exchange.getResponseHeaders().set(HEADER_SESSION, issuedSessionHeader);
            }

            // 10. Bounded execution (<= exchangeTimeoutMs, default 30 s).
            Future<McpDispatcher.DispatchResult> future =
                    dispatchPool.submit(() -> dispatcher.dispatch(body, client));
            McpDispatcher.DispatchResult result;
            try {
                result = future.get(exchangeTimeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException timeout) {
                future.cancel(true);
                sendJson(exchange, 504, Map.of("error", "request_timeout"));
                return;
            } catch (InterruptedException interrupted) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                sendJson(exchange, 503, Map.of("error", "interrupted"));
                return;
            } catch (ExecutionException exec) {
                sendJson(exchange, 500, Map.of("error", "internal_error"));
                return;
            }

            if (!result.hasResponse()) {
                exchange.getResponseHeaders().set("Cache-Control", "no-store");
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            int status = result.parseError() ? 400 : 200;
            sendJson(exchange, status, result.response());
        }
    }

    private boolean isAuthorized(Headers headers) {
        List<String> auths = headers.get("Authorization");
        if (auths == null || auths.size() != 1) {
            return false;
        }
        String value = auths.get(0);
        if (value == null || !value.startsWith("Bearer ")) {
            return false;
        }
        String supplied = value.substring("Bearer ".length());
        return MessageDigest.isEqual(tokenBytes, supplied.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns null if stream exceeds {@link #MAX_BODY_BYTES}. */
    private static byte[] readBoundedBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > MAX_BODY_BYTES) {
                return null;
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private static boolean isSessionClosedNotification(String body) {
        try {
            JsonNode node = COMPACT.readTree(body);
            return node != null && node.isObject()
                    && METHOD_SESSION_CLOSED.equals(node.path("method").asText(""));
        } catch (IOException e) {
            return false;
        }
    }

    private synchronized ClientContext createSession() {
        if (closed.get()) {
            return null;
        }
        if (sessions.size() >= MAX_SESSIONS) {
            evictIdleSession();
        }
        try {
            ClientContext client = engine.connect("mcp");
            sessions.put(client.id(), new SessionEntry(client));
            return client;
        } catch (DriveException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private void evictIdleSession() {
        List<Map<String, Object>> holds = (List<Map<String, Object>>) engine.status().get("holds");
        var holdOwners = holds == null ? java.util.Set.<String>of()
                : holds.stream().map(h -> String.valueOf(h.get("owner"))).collect(java.util.stream.Collectors.toSet());
        sessions.entrySet().stream()
                .filter(e -> !holdOwners.contains(e.getKey()))
                .min(Comparator.comparingLong(e -> e.getValue().lastUsedNanos))
                .ifPresent(oldest -> closeSession(oldest.getKey()));
    }

    private void closeSession(String sessionId) {
        SessionEntry removed = sessions.remove(sessionId);
        if (removed != null) {
            removed.client.close();
        }
    }

    private void sendUnknownSessionError(HttpExchange exchange, String body) throws IOException {
        Object id = null;
        boolean isToolCall = false;
        try {
            JsonNode node = COMPACT.readTree(body);
            if (node != null && node.isObject()) {
                JsonNode idNode = node.get("id");
                if (idNode != null && !idNode.isNull()) {
                    id = idNode.isTextual() ? idNode.asText()
                            : (idNode.isIntegralNumber() && idNode.canConvertToLong() ? idNode.asLong() : null);
                }
                isToolCall = "tools/call".equals(node.path("method").asText(""));
            }
        } catch (IOException ignored) {
            // Fall through with null id.
        }
        if (isToolCall) {
            Map<String, Object> payload = Map.of("ok", false,
                    "error", new DriveException(DriveError.NOT_PERMITTED, "Unknown or closed MCP session").toMap());
            sendJson(exchange, 200, McpDispatcher.resultResponse(id, McpDispatcher.toolContent(payload, true)));
        } else {
            sendJson(exchange, 200, McpDispatcher.errorResponse(id, -32001, "Unknown or closed MCP session"));
        }
    }

    private void sendJson(HttpExchange exchange, int status, Map<String, Object> body) throws IOException {
        String json = COMPACT.writeValueAsString(body);
        if (json.contains(token)) {
            throw new IllegalStateException("Refusing to emit bearer token in HTTP response");
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        if (status >= 400) {
            exchange.getResponseHeaders().set("Connection", "close");
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() throws IOException {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        IOException unregisterFailure = null;
        Path home = registeredHome;
        String name = registeredName;
        if (home != null && name != null) {
            try {
                InstanceRegistry.unregister(home, name, engine.instanceId());
            } catch (IOException e) {
                unregisterFailure = e;
            }
        }
        for (String id : List.copyOf(sessions.keySet())) {
            closeSession(id);
        }
        server.stop(0);
        httpPool.shutdownNow();
        dispatchPool.shutdownNow();
        awaitPool(httpPool);
        awaitPool(dispatchPool);
        if (unregisterFailure != null) {
            throw unregisterFailure;
        }
    }

    private static void awaitPool(ExecutorService pool) {
        try {
            pool.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
