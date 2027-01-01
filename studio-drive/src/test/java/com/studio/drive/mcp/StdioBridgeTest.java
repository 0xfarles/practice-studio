package com.studio.drive.mcp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit tests for {@link StdioBridge}: offline {@code tools/list}, {@code no_instance} handling
 * (missing file, dead PID, dead port), pure-JSON {@code stdout}, {@code -32601} fallback, and
 * {@code --print-config}.
 */
class StdioBridgeTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path dir;

    @Test
    void toolsListSucceedsWithoutInstanceCallsReturnNoInstanceAndStdoutIsPureJson() throws Exception {
        String input = String.join("\n",
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-11-25\",\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"1\"}}}",
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"server/discover\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/list\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"drive_status\",\"arguments\":{}}}")
                + "\n";

        RunOut out = runBridge(dir, "sim", input);
        List<JsonNode> replies = parseAllStdoutJsonLines(out.stdout());
        assertEquals(5, replies.size(), "notifications/initialized produces no reply");

        assertEquals(1, replies.get(0).get("id").asInt());
        assertEquals("2025-11-25", replies.get(0).get("result").get("protocolVersion").asText());
        assertEquals("studiodrive", replies.get(0).get("result").get("serverInfo").get("name").asText());

        assertEquals(2, replies.get(1).get("id").asInt());
        assertTrue(replies.get(1).get("result").isEmpty());

        assertEquals(3, replies.get(2).get("id").asInt());
        assertEquals(-32601, replies.get(2).get("error").get("code").asInt());

        assertEquals(4, replies.get(3).get("id").asInt());
        assertEquals(8, replies.get(3).get("result").get("tools").size());

        assertEquals(5, replies.get(4).get("id").asInt());
        JsonNode callResult = replies.get(4).get("result");
        assertTrue(callResult.get("isError").asBoolean());
        JsonNode payload = MAPPER.readTree(callResult.get("content").get(0).get("text").asText());
        assertEquals("no_instance", payload.get("error").get("code").asText());
        assertTrue(payload.get("error").get("launch").asText().contains("./scripts/run-drive-sim.sh"));

        // Diagnostics went strictly to stderr, never stdout.
        assertTrue(out.stderr().contains("2025-11-25"));
    }

    @Test
    void stalePidAndDeadPortReturnStructuredNoInstanceError() throws Exception {
        Path home = Files.createDirectory(dir.resolve("home"));
        String call = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"drive_status\",\"arguments\":{}}}\n";

        // 1. Dead PID (short-lived process that has already exited).
        Process exited = new ProcessBuilder("/usr/bin/true").start();
        long deadPid = exited.pid();
        assertEquals(0, exited.waitFor());
        InstanceRegistry.write(home, new InstanceRegistry.InstanceInfo(
                "sim", deadPid, 65001, "a".repeat(64), "stale-inst", "window", Instant.now().toString()));
        JsonNode staleReply = parseAllStdoutJsonLines(runBridge(home, "sim", call).stdout()).get(0);
        assertTrue(staleReply.get("result").get("isError").asBoolean());
        JsonNode stalePayload = MAPPER.readTree(staleReply.get("result").get("content").get(0).get("text").asText());
        assertEquals("no_instance", stalePayload.get("error").get("code").asText());
        assertEquals("stale_pid", stalePayload.get("error").get("reason").asText());
        assertTrue(stalePayload.get("error").get("launch").asText().contains("./scripts/run-drive-sim.sh"));

        // 2. Alive PID (current JVM) pointing at a guaranteed-closed loopback port.
        int closedPort;
        try (ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}))) {
            closedPort = ss.getLocalPort();
        }
        InstanceRegistry.write(home, new InstanceRegistry.InstanceInfo(
                "sim", ProcessHandle.current().pid(), closedPort, "b".repeat(64), "dead-port-inst",
                "window", Instant.now().toString()));
        JsonNode deadPortReply = parseAllStdoutJsonLines(runBridge(home, "sim", call).stdout()).get(0);
        assertTrue(deadPortReply.get("result").get("isError").asBoolean());
        JsonNode deadPortPayload = MAPPER.readTree(
                deadPortReply.get("result").get("content").get(0).get("text").asText());
        assertEquals("no_instance", deadPortPayload.get("error").get("code").asText());
        assertEquals("dead_port", deadPortPayload.get("error").get("reason").asText());
        assertFalse(deadPortReply.toString().contains("b".repeat(64)), "token must not leak");
    }

    @Test
    void printConfigEmitsPasteReadyJsonForClaudeAndAntigravity() throws Exception {
        for (String target : List.of("claude", "antigravity")) {
            StdioBridge.Options opts = StdioBridge.parseArgs(new String[]{
                    "--drive-home", "/private/tmp/custom", "--drive-name", "alt", "--print-config", target});
            String rendered = StdioBridge.renderClientConfig(opts);
            JsonNode tree = MAPPER.readTree(rendered);
            JsonNode server = tree.get("mcpServers").get("studiodrive");
            assertNotNull(server);
            assertTrue(server.get("command").asText().endsWith("scripts/studio-drive-mcp.sh"));
            assertEquals(List.of("--drive-home", "/private/tmp/custom", "--drive-name", "alt"),
                    MAPPER.convertValue(server.get("args"), List.class));
        }
        assertThrows(IllegalArgumentException.class,
                () -> StdioBridge.parseArgs(new String[]{"--print-config", "unknown"}));
    }

    private record RunOut(String stdout, String stderr) {
    }

    private static RunOut runBridge(Path home, String name, String input) throws Exception {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        StdioBridge bridge = new StdioBridge(home, name,
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8));
        bridge.run();
        return new RunOut(outBuf.toString(StandardCharsets.UTF_8), errBuf.toString(StandardCharsets.UTF_8));
    }

    private static List<JsonNode> parseAllStdoutJsonLines(String stdout) throws Exception {
        List<JsonNode> out = new java.util.ArrayList<>();
        for (String line : stdout.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            JsonNode node = MAPPER.readTree(line);
            assertTrue(node.isObject(), "stdout line must be a JSON-RPC object: " + line);
            assertEquals("2.0", node.get("jsonrpc").asText());
            out.add(node);
        }
        return out;
    }
}
