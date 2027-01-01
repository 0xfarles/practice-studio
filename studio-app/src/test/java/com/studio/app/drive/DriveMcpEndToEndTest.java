package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.FIXTURES;
import static com.studio.app.drive.DriveTestSupport.SCENARIOS;
import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.DriveEngine;
import com.studio.drive.mcp.DriveHttpEndpoint;
import com.studio.drive.mcp.McpDispatcher;

/**
 * End-to-end MCP verification against the real simulated cockpit, real mixer engine, real loopback
 * {@link DriveHttpEndpoint}, and a real {@code StdioBridge} subprocess speaking JSON-RPC 2.0 over
 * OS {@code stdin}/{@code stdout} pipes.
 *
 * <p>Covers plan §8 tests 16, 21, 22 and 23 plus {@code scenario_run} evidence and path-traversal
 * enforcement.
 */
@Timeout(60)
class DriveMcpEndToEndTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path dir;

    @Test
    void fixtureLoadAudioMeasureSequenceDeterminismAndScenarioRunWorkEndToEnd() throws Exception {
        Path driveHome = Files.createDirectory(dir.resolve("drive-home"));
        Path simRoot = dir.resolve("sim-e2e");
        try (DriveSimFixture sim = DriveSimFixture.assemble(simRoot, false, true);
             DriveEngine engine = sim.newEngine(FIXTURES, "Studio");
             DriveHttpEndpoint endpoint = startRegistered(engine, driveHome, "e2e");
             BridgeProcess bridge = BridgeProcess.start(driveHome, "e2e")) {

            // Handshake and static 8-tool catalog.
            JsonNode init = bridge.request(1, "initialize", Map.of(
                    "protocolVersion", "2025-11-25",
                    "capabilities", Map.of(),
                    "clientInfo", Map.of("name", "e2e-test", "version", "1.0")));
            assertEquals("2025-11-25", init.get("result").get("protocolVersion").asText());
            assertEquals("studiodrive", init.get("result").get("serverInfo").get("name").asText());
            bridge.notify("notifications/initialized", Map.of());

            JsonNode list = bridge.request(2, "tools/list", Map.of());
            assertEquals(8, list.get("result").get("tools").size());

            // Plan §8 test 23: fixture_load without scenario_run -> audio_measure non-silent on all 4 taps.
            JsonNode loaded = bridge.callOk("fixture_load", Map.of("name", "mixer.separated-stems"));
            assertEquals("domain", loaded.get("path").asText());
            assertEquals("mcp", loaded.get("actor").asText());

            JsonNode measured = bridge.callOk("audio_measure", Map.of("frames", 48_000, "as", "baseline"));
            JsonNode taps = measured.get("detail").get("taps");
            for (String tap : List.of("model.left", "model.right", "monitor.left", "monitor.right")) {
                assertTrue(taps.has(tap), "missing tap " + tap);
                assertTrue(taps.get(tap).get("rmsDb").asDouble() > -40.0, tap + " must be non-silent");
                assertEquals(64, taps.get(tap).get("pcmSha256").asText().length());
            }
            assertTrue(engine.journal().stream().anyMatch(e -> "domain".equals(e.get("path"))
                    && "mcp".equals(e.get("actor"))));
            assertTrue(engine.journal().stream().noneMatch(e -> "scenario".equals(e.get("actor"))),
                    "no scenario_run occurred");

            // Plan §8 test 22: two identical drive_sequence runs on fresh fixtures with a pause between calls
            // produce bit-identical PCM SHA-256 hashes and leave zero holds owned.
            List<Map<String, Object>> sequenceSteps = List.of(
                    Map.of("op", "ui.select", "target", "studio.tabs", "option", "mixer"),
                    Map.of("op", "measure.capture", "as", "base", "frames", 48_000),
                    Map.of("op", "ui.press", "target", "mixer.space.hold"),
                    Map.of("op", "audio.advance", "frames", 48_000),
                    Map.of("op", "measure.capture", "as", "held", "frames", 48_000),
                    Map.of("op", "ui.release", "target", "mixer.space.hold"),
                    Map.of("op", "audio.advance", "frames", 96_000),
                    Map.of("op", "measure.capture", "as", "recovered", "frames", 48_000),
                    Map.of("op", "assert.changeDb", "from", "base", "to", "held",
                            "tap", "model.left", "expectDb", -12.0, "toleranceDb", 0.05),
                    Map.of("op", "assert.unchanged", "from", "base", "to", "held",
                            "taps", List.of("model.right", "monitor.left", "monitor.right"), "match", "bitExact"),
                    Map.of("op", "assert.unchanged", "from", "base", "to", "recovered",
                            "taps", List.of("model.left", "model.right", "monitor.left", "monitor.right"),
                            "match", "bitExact"));

            bridge.callOk("fixture_load", Map.of("name", "mixer.separated-stems"));
            JsonNode seq1 = bridge.callOk("drive_sequence", Map.of("steps", sequenceSteps));
            assertEquals("passed", seq1.get("result").asText());
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());

            Thread.sleep(250);

            bridge.callOk("fixture_load", Map.of("name", "mixer.separated-stems"));
            JsonNode seq2 = bridge.callOk("drive_sequence", Map.of("steps", sequenceSteps));
            assertEquals("passed", seq2.get("result").asText());
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());
            assertEquals(extractCaptureHashes(seq1.get("captures")), extractCaptureHashes(seq2.get("captures")));

            // scenario_run writes redacted evidence with zero token leakage and refuses path traversal.
            JsonNode runRes = bridge.callOk("scenario_run",
                    Map.of("scenario", "mixer-give-me-space-drums-only.json"));
            assertEquals("passed", runRes.get("result").asText());
            Path evidenceDir = driveHome.resolve("runs").resolve(runRes.get("runId").asText());
            assertTrue(Files.isRegularFile(evidenceDir.resolve("manifest.json")));
            try (Stream<Path> files = Files.walk(evidenceDir)) {
                for (Path f : files.filter(Files::isRegularFile).toList()) {
                    assertFalse(Files.readString(f).contains(endpoint.token()), "token leaked into " + f);
                }
            }
            JsonNode traversal = bridge.callErr("scenario_run",
                    Map.of("scenario", "../fixtures/mixer.separated-stems.json"));
            assertEquals("not_permitted", traversal.get("error").get("code").asText());
        }
    }

    @Test
    void interactivePressLeaseExpiryDeliversNoticeAndRecoversAudio() throws Exception {
        // Plan §8 test 21
        Path driveHome = Files.createDirectory(dir.resolve("drive-lease"));
        Path simRoot = dir.resolve("sim-lease");
        try (DriveSimFixture sim = DriveSimFixture.assemble(simRoot, false, true);
             DriveEngine engine = sim.newEngine(FIXTURES, "Studio");
             DriveHttpEndpoint endpoint = startRegistered(engine, driveHome, "lease");
             BridgeProcess bridge = BridgeProcess.start(driveHome, "lease")) {

            bridge.callOk("fixture_load", Map.of("name", "mixer.separated-stems"));
            bridge.callOk("ui_act", Map.of("action", "select", "target", "studio.tabs", "option", "mixer"));
            bridge.callOk("audio_measure", Map.of("frames", 48_000, "as", "base"));
            bridge.callOk("ui_act", Map.of("action", "press", "target", "mixer.space.hold", "holdMs", 250));
            bridge.callOk("audio_measure", Map.of("action", "advance", "frames", 48_000));

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!((List<?>) engine.status().get("holds")).isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty(), "lease should have expired");

            // Next MCP call receives the lease-expiry notice.
            JsonNode advanced = bridge.callOk("audio_measure", Map.of("action", "advance", "frames", 96_000));
            assertTrue(advanced.has("notices"), "lease expiry notice must arrive on next MCP call");
            assertTrue(advanced.get("notices").toString().contains("lease_expired"));

            // Measurement taken after lease recovery matches baseline bit-for-bit.
            JsonNode after = bridge.callOk("audio_measure",
                    Map.of("frames", 48_000, "as", "after", "compareTo", "base"));
            assertTrue(after.get("delta").get("taps").get("model.left").get("bitExact").asBoolean());
            assertTrue(after.get("delta").get("taps").get("model.right").get("bitExact").asBoolean());
        }
    }

    @Test
    void bridgeStdinEofDisconnectReleasesActiveHoldWithinOneSecond() throws Exception {
        // Plan §8 test 16
        Path driveHome = Files.createDirectory(dir.resolve("drive-eof"));
        Path simRoot = dir.resolve("sim-eof");
        try (DriveSimFixture sim = DriveSimFixture.assemble(simRoot, false, true);
             DriveEngine engine = sim.newEngine(FIXTURES, "Studio");
             DriveHttpEndpoint endpoint = startRegistered(engine, driveHome, "eof")) {

            BridgeProcess bridge = BridgeProcess.start(driveHome, "eof");
            BridgeProcess otherBridge = BridgeProcess.start(driveHome, "eof");
            try {
                bridge.callOk("fixture_load", Map.of("name", "mixer.separated-stems"));
                bridge.callOk("ui_act", Map.of("action", "select", "target", "studio.tabs", "option", "mixer"));
                // Long 30 s lease ensures only disconnect recovery (not lease expiry) can release in < 1 s.
                bridge.callOk("ui_act", Map.of("action", "press", "target", "mixer.space.hold", "holdMs", 30_000));
                assertEquals(1, ((List<?>) engine.status().get("holds")).size());
                assertTrue(onEdt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));

                // A distinct bridge process maps to its own ClientContext and cannot steal or release the hold.
                JsonNode crossRelease = otherBridge.callErr("ui_act",
                        Map.of("action", "release", "target", "mixer.space.hold"));
                assertEquals("hold_not_owned", crossRelease.get("error").get("code").asText());

                long started = System.nanoTime();
                bridge.closeStdin();
                assertTrue(bridge.waitForExit(1_000), "bridge should exit promptly on stdin EOF");

                long deadline = started + TimeUnit.MILLISECONDS.toNanos(1_000);
                while (!((List<?>) engine.status().get("holds")).isEmpty() && System.nanoTime() < deadline) {
                    Thread.sleep(10);
                }
                long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
                assertTrue(((List<?>) engine.status().get("holds")).isEmpty(),
                        "hold was not released within 1 s (elapsed " + elapsedMs + " ms)");
                assertTrue(elapsedMs < 1_000, "disconnect hold release took " + elapsedMs + " ms");
                assertFalse(onEdt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
                assertTrue(engine.journal().stream().anyMatch(e -> "disconnect".equals(e.get("reason"))
                        && "released".equals(e.get("cleanup"))));

                // Verify SIGTERM also triggers disconnect hold release within < 1 s.
                otherBridge.callOk("ui_act", Map.of("action", "press", "target", "mixer.space.hold", "holdMs", 30_000));
                assertTrue(onEdt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
                long termStart = System.nanoTime();
                otherBridge.sendSigterm();
                assertTrue(otherBridge.waitForExit(1_000), "bridge should exit promptly on SIGTERM");
                long termDeadline = termStart + TimeUnit.MILLISECONDS.toNanos(1_000);
                while (!((List<?>) engine.status().get("holds")).isEmpty() && System.nanoTime() < termDeadline) {
                    Thread.sleep(10);
                }
                long termElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - termStart);
                assertTrue(((List<?>) engine.status().get("holds")).isEmpty(),
                        "SIGTERM hold release failed within 1 s (" + termElapsedMs + " ms, exit="
                                + otherBridge.exitCode() + ", stderr=" + otherBridge.stderr() + ")");
                assertTrue(termElapsedMs < 1_000, "SIGTERM hold release took " + termElapsedMs + " ms");
                assertFalse(onEdt(() -> sim.runtime().studioMixerTab().isGiveMeSpaceHeld()));
            } finally {
                otherBridge.close();
                bridge.close();
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private static DriveHttpEndpoint startRegistered(DriveEngine engine, Path driveHome, String name)
            throws IOException {
        McpDispatcher dispatcher = new McpDispatcher(engine,
                new McpDispatcher.Config(SCENARIOS, driveHome.resolve("runs"), "testrev"));
        DriveHttpEndpoint endpoint = new DriveHttpEndpoint(engine, dispatcher);
        endpoint.register(driveHome, name);
        return endpoint;
    }

    private static Map<String, String> extractCaptureHashes(JsonNode captures) {
        Map<String, String> hashes = new LinkedHashMap<>();
        captures.fields().forEachRemaining(cap ->
                cap.getValue().get("taps").fields().forEachRemaining(tap ->
                        hashes.put(cap.getKey() + "/" + tap.getKey(),
                                tap.getValue().get("pcmSha256").asText())));
        return hashes;
    }

    private static boolean onEdt(java.util.concurrent.Callable<Boolean> task) throws Exception {
        boolean[] out = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = task.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return out[0];
    }

    private static final class BridgeProcess implements AutoCloseable {
        private final Process process;
        private final BufferedWriter writer;
        private final BufferedReader reader;
        private int nextId = 100;

        private BridgeProcess(Process process) {
            this.process = process;
            this.writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            this.reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        }

        static BridgeProcess start(Path driveHome, String name) throws IOException {
            String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            ProcessBuilder pb = new ProcessBuilder(
                    javaBin,
                    "-Djava.awt.headless=true",
                    "-Dfm9.log.disableFile=true",
                    "-cp", System.getProperty("java.class.path"),
                    "com.studio.drive.mcp.StdioBridge",
                    "--drive-home", driveHome.toAbsolutePath().toString(),
                    "--drive-name", name);
            pb.redirectErrorStream(false);
            return new BridgeProcess(pb.start());
        }

        JsonNode request(int id, String method, Map<String, Object> params) throws Exception {
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("jsonrpc", "2.0");
            req.put("id", id);
            req.put("method", method);
            if (params != null) {
                req.put("params", params);
            }
            writer.write(MAPPER.writeValueAsString(req));
            writer.newLine();
            writer.flush();
            String line = reader.readLine();
            assertNotNull(line, "bridge closed stdout unexpectedly");
            return MAPPER.readTree(line);
        }

        void notify(String method, Map<String, Object> params) throws Exception {
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("jsonrpc", "2.0");
            req.put("method", method);
            if (params != null && !params.isEmpty()) {
                req.put("params", params);
            }
            writer.write(MAPPER.writeValueAsString(req));
            writer.newLine();
            writer.flush();
        }

        JsonNode callOk(String tool, Map<String, Object> args) throws Exception {
            JsonNode resp = request(++nextId, "tools/call", Map.of("name", tool, "arguments", args));
            assertFalse(resp.has("error"), () -> "Unexpected JSON-RPC error: " + resp);
            JsonNode result = resp.get("result");
            assertFalse(result.get("isError").asBoolean(), () -> "Expected ok for " + tool + ": " + result);
            return MAPPER.readTree(result.get("content").get(0).get("text").asText());
        }

        JsonNode callErr(String tool, Map<String, Object> args) throws Exception {
            JsonNode resp = request(++nextId, "tools/call", Map.of("name", tool, "arguments", args));
            assertFalse(resp.has("error"), () -> "Unexpected JSON-RPC error: " + resp);
            JsonNode result = resp.get("result");
            assertTrue(result.get("isError").asBoolean(), () -> "Expected isError=true for " + tool + ": " + result);
            return MAPPER.readTree(result.get("content").get(0).get("text").asText());
        }

        void closeStdin() throws IOException {
            writer.close();
        }

        void sendSigterm() {
            process.destroy();
        }

        int exitCode() {
            return process.isAlive() ? -999 : process.exitValue();
        }

        String stderr() {
            try {
                return new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException closed) {
                return "(closed)";
            }
        }

        boolean waitForExit(long timeoutMs) throws InterruptedException {
            return process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
        }

        @Override
        public void close() throws IOException {
            try {
                writer.close();
            } catch (IOException ignored) {
                // Already closed.
            }
            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
    }
}
