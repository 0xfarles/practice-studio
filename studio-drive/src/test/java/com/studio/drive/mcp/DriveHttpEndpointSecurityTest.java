package com.studio.drive.mcp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.DriveEngine;
import com.studio.drive.ToyApp;
import com.studio.drive.ToyScenarios;

/**
 * Security tests for {@link DriveHttpEndpoint} and {@link InstanceRegistry}: loopback binding,
 * auth, Origin/Host enforcement, HTTP method/path restrictions, streaming 1 MiB body ceiling,
 * bounded exchange timeout, token redaction/absence, 0600 permissions, symlink refusal, and
 * {@code instanceId}-verified unlink.
 */
class DriveHttpEndpointSecurityTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PING_BODY = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

    @TempDir
    Path dir;

    @Test
    void enforcesLoopbackBindStatusCodesHeadersBodyCapAndTokenAbsence() throws Exception {
        ToyApp app = ToyApp.create();
        Path scenarios = Files.createDirectory(dir.resolve("scenarios"));
        Path runs = dir.resolve("runs");
        Files.writeString(scenarios.resolve("toy-positive.json"), ToyScenarios.POSITIVE);

        try (DriveEngine engine = app.engine(dir);
             DriveHttpEndpoint endpoint = new DriveHttpEndpoint(
                     engine, new McpDispatcher(engine, new McpDispatcher.Config(scenarios, runs, "rev1")))) {

            // Strictly IPv4 127.0.0.1 on an ephemeral port.
            assertTrue(endpoint.address().getAddress().isLoopbackAddress());
            assertEquals("127.0.0.1", endpoint.address().getAddress().getHostAddress());
            assertTrue(endpoint.port() > 0);
            assertEquals(64, endpoint.token().length(), "32 CSPRNG bytes = 64 hex chars");

            int port = endpoint.port();
            String validHost = "127.0.0.1:" + port;
            String validAuth = "Bearer " + endpoint.token();

            // Unknown paths -> 404.
            assertEquals(404, rawHttp(port, "POST", "/other", validHost, validAuth, null, PING_BODY).status());
            assertEquals(404, rawHttp(port, "POST", "/mcp/extra", validHost, validAuth, null, PING_BODY).status());
            assertEquals(404, rawHttp(port, "POST", "/mcp?x=1", validHost, validAuth, null, PING_BODY).status());

            // Disallowed methods -> 405.
            assertEquals(405, rawHttp(port, "GET", "/mcp", validHost, validAuth, null, "").status());
            assertEquals(405, rawHttp(port, "DELETE", "/mcp", validHost, validAuth, null, "").status());
            assertEquals(405, rawHttp(port, "PUT", "/mcp", validHost, validAuth, null, PING_BODY).status());

            // Origin header -> 403.
            assertEquals(403, rawHttp(port, "POST", "/mcp", validHost, validAuth,
                    "https://evil.example", PING_BODY).status());
            assertEquals(403, rawHttp(port, "POST", "/mcp", validHost, validAuth, "null", PING_BODY).status());

            // Wrong, missing, or duplicate Host -> 403 / 400.
            assertEquals(400, rawHttp(port, "POST", "/mcp", null, validAuth, null, PING_BODY).status());
            assertEquals(403, rawHttp(port, "POST", "/mcp", "evil.example:" + port, validAuth, null, PING_BODY).status());
            assertEquals(403, rawHttp(port, "POST", "/mcp", "localhost:" + port, validAuth, null, PING_BODY).status());
            assertEquals(403, rawHttp(port, "POST", "/mcp", "127.0.0.1:1", validAuth, null, PING_BODY).status());
            int dupHostStatus = rawDuplicateHost(port, validHost, validAuth, PING_BODY).status();
            assertTrue(dupHostStatus == 400 || dupHostStatus == 403, "expected 400/403, got " + dupHostStatus);

            // Missing or wrong bearer token -> 401.
            assertEquals(401, rawHttp(port, "POST", "/mcp", validHost, null, null, PING_BODY).status());
            assertEquals(401, rawHttp(port, "POST", "/mcp", validHost, "Basic abc", null, PING_BODY).status());
            assertEquals(401, rawHttp(port, "POST", "/mcp", validHost, "Bearer " + "0".repeat(64),
                    null, PING_BODY).status());

            // Oversized Content-Length > 1 MiB -> 413 without buffering.
            HttpRes cl413 = rawOversizedContentLength(port, validHost, validAuth);
            assertEquals(413, cl413.status());

            // Oversized chunked body > 1 MiB (1,048,577 bytes) -> 413.
            HttpRes chunked413 = rawChunkedBody(port, validHost, validAuth, DriveHttpEndpoint.MAX_BODY_BYTES + 1);
            assertEquals(413, chunked413.status());

            // Valid authenticated scenario_run -> 200 and token never enters journal or evidence.
            String runReq = MAPPER.writeValueAsString(Map.of(
                    "jsonrpc", "2.0", "id", 10, "method", "tools/call",
                    "params", Map.of("name", "scenario_run",
                            "arguments", Map.of("scenario", "toy-positive.json"))));
            HttpRes ok = rawHttp(port, "POST", "/mcp", validHost, validAuth, null, runReq);
            assertEquals(200, ok.status());
            assertFalse(ok.body().contains(endpoint.token()));

            String journalJson = MAPPER.writeValueAsString(engine.journal());
            assertFalse(journalJson.contains(endpoint.token()), "token must never appear in journal");

            assertTrue(Files.isDirectory(runs));
            try (Stream<Path> walk = Files.walk(runs)) {
                List<Path> files = walk.filter(Files::isRegularFile).toList();
                assertFalse(files.isEmpty());
                for (Path file : files) {
                    String content = Files.readString(file);
                    assertFalse(content.contains(endpoint.token()), "token found in evidence file: " + file);
                }
            }
        }
    }

    @Test
    void exchangeExecutionIsBoundedByTimeout() throws Exception {
        ToyApp app = ToyApp.create();
        CountDownLatch block = new CountDownLatch(1);
        app.blockPress = block;
        try (DriveEngine engine = new DriveEngine(app.config(dir).edtTimeoutMs(5_000));
             DriveHttpEndpoint endpoint = new DriveHttpEndpoint(
                     engine, new McpDispatcher(engine, McpDispatcher.Config.defaults()), 250)) {
            String pressReq = MAPPER.writeValueAsString(Map.of(
                    "jsonrpc", "2.0", "id", 1, "method", "tools/call",
                    "params", Map.of("name", "ui_act",
                            "arguments", Map.of("action", "press", "target", "toy.hold"))));
            HttpRes res = rawHttp(endpoint.port(), "POST", "/mcp",
                    "127.0.0.1:" + endpoint.port(), "Bearer " + endpoint.token(), null, pressReq);
            assertEquals(504, res.status());
        } finally {
            app.blockPress = null;
            block.countDown();
            ToyApp.flushEdt();
        }
    }

    @Test
    void instanceRegistryEnforcesPermissionsSymlinkSafetyAndStaleUnlinkProtection() throws Exception {
        Path driveHome = Files.createDirectory(dir.resolve("home"));
        ToyApp app1 = ToyApp.create();
        ToyApp app2 = ToyApp.create();

        try (DriveEngine e1 = app1.engine(dir);
             DriveEngine e2 = app2.engine(dir)) {
            DriveHttpEndpoint ep1 = new DriveHttpEndpoint(e1, new McpDispatcher(e1, McpDispatcher.Config.defaults()));
            Path file1 = ep1.register(driveHome, "sim");

            assertEquals(PosixFilePermissions.fromString("rwx------"),
                    Files.getPosixFilePermissions(driveHome.resolve("instances")));
            assertEquals(PosixFilePermissions.fromString("rw-------"),
                    Files.getPosixFilePermissions(file1));

            JsonNode doc = MAPPER.readTree(Files.readString(file1));
            assertEquals("sim", doc.get("name").asText());
            assertEquals(ProcessHandle.current().pid(), doc.get("pid").asLong());
            assertEquals(ep1.port(), doc.get("port").asInt());
            assertEquals(ep1.token(), doc.get("token").asText());
            assertEquals(e1.instanceId(), doc.get("instanceId").asText());
            assertEquals("offscreen", doc.get("surface").asText());
            assertFalse(doc.get("startedAt").asText().isBlank());

            // Newer instance replaces sim.json; closing older ep1 must NOT unlink ep2's file.
            DriveHttpEndpoint ep2 = new DriveHttpEndpoint(e2, new McpDispatcher(e2, McpDispatcher.Config.defaults()));
            ep2.register(driveHome, "sim");
            ep1.close();
            assertTrue(Files.isRegularFile(file1), "stale shutdown must not unlink newer instanceId");
            assertEquals(e2.instanceId(), InstanceRegistry.read(driveHome, "sim").orElseThrow().instanceId());

            // Closing ep2 unlinks its own matching file.
            ep2.close();
            assertFalse(Files.exists(file1));

            // Symlinked instances directory is refused.
            Path linkedHome = Files.createDirectory(dir.resolve("linked-home"));
            Path foreign = Files.createDirectory(dir.resolve("foreign"));
            Files.createSymbolicLink(linkedHome.resolve("instances"), foreign);
            assertThrows(IOException.class, () -> InstanceRegistry.write(linkedHome,
                    new InstanceRegistry.InstanceInfo("sim", 1, 12345, "tok", "id", "offscreen", "2027-01-01T00:00:00Z")));

            // Symlinked target file is refused on read and write.
            Path targetLink = driveHome.resolve("instances").resolve("evil.json");
            Path secret = Files.writeString(dir.resolve("secret.txt"), "do-not-read");
            Files.createSymbolicLink(targetLink, secret);
            assertThrows(IOException.class, () -> InstanceRegistry.read(driveHome, "evil"));
            assertThrows(IOException.class, () -> InstanceRegistry.write(driveHome,
                    new InstanceRegistry.InstanceInfo("evil", 1, 12345, "tok", "id", "offscreen", "2027-01-01T00:00:00Z")));
            assertEquals("do-not-read", Files.readString(secret));
        }
    }

    // ------------------------------------------------------------------ raw socket helpers

    private record HttpRes(int status, Map<String, String> headers, String body) {
    }

    private static HttpRes rawHttp(int port, String method, String path, String host,
                                   String auth, String origin, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        StringBuilder req = new StringBuilder();
        req.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
        if (host != null) req.append("Host: ").append(host).append("\r\n");
        if (auth != null) req.append("Authorization: ").append(auth).append("\r\n");
        if (origin != null) req.append("Origin: ").append(origin).append("\r\n");
        req.append("Content-Type: application/json\r\n");
        req.append("Content-Length: ").append(bytes.length).append("\r\n");
        req.append("Connection: close\r\n\r\n");
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5_000);
            OutputStream out = socket.getOutputStream();
            out.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            out.write(bytes);
            out.flush();
            return readHttpResponse(socket);
        }
    }

    private static HttpRes rawDuplicateHost(int port, String host, String auth, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String req = "POST /mcp HTTP/1.1\r\n"
                + "Host: " + host + "\r\n"
                + "Host: evil.example:" + port + "\r\n"
                + "Authorization: " + auth + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5_000);
            OutputStream out = socket.getOutputStream();
            out.write(req.getBytes(StandardCharsets.ISO_8859_1));
            out.write(bytes);
            out.flush();
            return readHttpResponse(socket);
        }
    }

    private static HttpRes rawOversizedContentLength(int port, String host, String auth) throws IOException {
        String req = "POST /mcp HTTP/1.1\r\n"
                + "Host: " + host + "\r\n"
                + "Authorization: " + auth + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + (DriveHttpEndpoint.MAX_BODY_BYTES + 1) + "\r\n"
                + "Connection: close\r\n\r\n";
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5_000);
            socket.getOutputStream().write(req.getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();
            return readHttpResponse(socket);
        }
    }

    private static HttpRes rawChunkedBody(int port, String host, String auth, int totalBytes) throws IOException {
        String headers = "POST /mcp HTTP/1.1\r\n"
                + "Host: " + host + "\r\n"
                + "Authorization: " + auth + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Transfer-Encoding: chunked\r\n"
                + "Connection: close\r\n\r\n";
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5_000);
            OutputStream out = socket.getOutputStream();
            out.write(headers.getBytes(StandardCharsets.ISO_8859_1));
            byte[] chunk = new byte[16_384];
            java.util.Arrays.fill(chunk, (byte) 'a');
            int remaining = totalBytes;
            try {
                while (remaining > 0) {
                    int n = Math.min(remaining, chunk.length);
                    out.write((Integer.toHexString(n) + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
                    out.write(chunk, 0, n);
                    out.write("\r\n".getBytes(StandardCharsets.ISO_8859_1));
                    out.flush();
                    remaining -= n;
                }
                out.write("0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
            } catch (IOException earlyClose) {
                // Server may close the socket right after writing 413.
            }
            return readHttpResponse(socket);
        }
    }

    private static HttpRes readHttpResponse(Socket socket) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        String statusLine = reader.readLine();
        assertNotNull(statusLine, "Expected HTTP status line");
        int status = Integer.parseInt(statusLine.split(" ")[1]);
        Map<String, String> headers = new LinkedHashMap<>();
        String line;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toLowerCase(), line.substring(colon + 1).trim());
            }
        }
        StringBuilder body = new StringBuilder();
        if (headers.containsKey("content-length")) {
            int expected = Integer.parseInt(headers.get("content-length"));
            char[] buf = new char[Math.max(1, expected)];
            int remaining = expected;
            while (remaining > 0) {
                int n = reader.read(buf, 0, Math.min(buf.length, remaining));
                if (n == -1) {
                    break;
                }
                body.append(buf, 0, n);
                remaining -= n;
            }
        } else {
            char[] buf = new char[1024];
            int n;
            while ((n = reader.read(buf)) != -1) {
                body.append(buf, 0, n);
            }
        }
        return new HttpRes(status, headers, body.toString());
    }
}
