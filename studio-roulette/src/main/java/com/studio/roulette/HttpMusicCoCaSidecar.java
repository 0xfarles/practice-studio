package com.studio.roulette;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Managed loopback HTTP client + lazy subprocess launcher for the Python
 * {@code mrt3-goose} MusicCoCa encoder ({@code scripts/prompt_roulette.py serve}).
 *
 * <p>Binds port {@code 8766} by default so it never collides with ChordPulse
 * {@code cpapi.dll} on port {@code 8765}, and points its Hello A2A bridge URL
 * at Studio v2's single-owner {@code MrtBridgeServer} on port {@code 62422}.
 *
 * <p>Supports dynamic database switching via {@link #setIndexDbPath(Path)} (e.g.,
 * Goose {@code prompt_index.sqlite} vs Spafford {@code prompt_index_spafford.sqlite}),
 * cleanly recycling any managed sidecar process launched on a different DB.
 */
public final class HttpMusicCoCaSidecar implements MusicCoCaBridge {

    private static final Logger LOG = LoggerFactory.getLogger(HttpMusicCoCaSidecar.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    public static final int DEFAULT_PORT = 8766;
    static final Duration CANCEL_MORPH_TIMEOUT = Duration.ofSeconds(3);

    @FunctionalInterface
    interface ProcessStarter {
        Process start(List<String> command, Path workingDir) throws IOException;
    }

    private final String baseUrl;
    private final Path mrt3RepoDir;
    private final Path presetsDir;
    private final String bridgeUrl;
    private final int port;
    private final boolean autoLaunch;
    private final HttpClient http;
    private final ProcessStarter processStarter;
    private final Duration cancelMorphTimeout;
    private final Object processLock = new Object();
    private final ExecutorService lifecycleWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "musiccoca-sidecar-lifecycle");
        t.setDaemon(true);
        return t;
    });

    private volatile Path indexDbPath;
    private volatile Path launchedDbPath;
    private volatile Process managedProcess;
    private volatile boolean closed;

    /** Connects to an already-running or externally managed server (ideal for tests). */
    public HttpMusicCoCaSidecar(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.mrt3RepoDir = null;
        this.indexDbPath = null;
        this.presetsDir = null;
        this.bridgeUrl = null;
        this.port = DEFAULT_PORT;
        this.autoLaunch = false;
        this.processStarter = HttpMusicCoCaSidecar::defaultStartProcess;
        this.cancelMorphTimeout = CANCEL_MORPH_TIMEOUT;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    /** Lazy auto-launching sidecar targeting {@code 127.0.0.1:<port>}. */
    public HttpMusicCoCaSidecar(
            Path mrt3RepoDir,
            Path indexDbPath,
            Path presetsDir,
            int port,
            String mrtBridgeUrl
    ) {
        this(mrt3RepoDir, indexDbPath, presetsDir, port, mrtBridgeUrl,
                HttpMusicCoCaSidecar::defaultStartProcess, CANCEL_MORPH_TIMEOUT);
    }

    /** Package-private test constructor allowing custom {@link ProcessStarter} injection. */
    HttpMusicCoCaSidecar(
            Path mrt3RepoDir,
            Path indexDbPath,
            Path presetsDir,
            int port,
            String mrtBridgeUrl,
            ProcessStarter processStarter
    ) {
        this(mrt3RepoDir, indexDbPath, presetsDir, port, mrtBridgeUrl, processStarter, CANCEL_MORPH_TIMEOUT);
    }

    /** Package-private test constructor allowing custom {@link ProcessStarter} and cancel timeout. */
    HttpMusicCoCaSidecar(
            Path mrt3RepoDir,
            Path indexDbPath,
            Path presetsDir,
            int port,
            String mrtBridgeUrl,
            ProcessStarter processStarter,
            Duration cancelMorphTimeout
    ) {
        if (port == 8765) {
            throw new IllegalArgumentException("Port 8765 is reserved for ChordPulse cpapi; use 8766 or another port.");
        }
        this.port = port > 0 ? port : DEFAULT_PORT;
        this.baseUrl = "http://127.0.0.1:" + this.port;
        this.mrt3RepoDir = mrt3RepoDir;
        this.indexDbPath = normalize(indexDbPath);
        this.presetsDir = presetsDir;
        this.bridgeUrl = mrtBridgeUrl;
        this.autoLaunch = true;
        this.processStarter = Objects.requireNonNull(processStarter, "processStarter");
        this.cancelMorphTimeout = cancelMorphTimeout != null ? cancelMorphTimeout : CANCEL_MORPH_TIMEOUT;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public void setIndexDbPath(Path dbPath) {
        Path normalized = normalize(dbPath);
        this.indexDbPath = normalized;
        Process cur = this.managedProcess;
        Path curDb = this.launchedDbPath;
        if (autoLaunch && !closed && cur != null && cur.isAlive()
                && !Objects.equals(curDb, normalized)) {
            LOG.info("Prompt index DB changed ({} -> {}); restarting MusicCoCa sidecar asynchronously.",
                    curDb, normalized);
            try {
                lifecycleWorker.execute(() -> {
                    synchronized (processLock) {
                        if (!closed && managedProcess != null && managedProcess.isAlive()
                                && !Objects.equals(launchedDbPath, indexDbPath)) {
                            stopManagedProcessLocked("db-switch");
                        }
                    }
                });
            } catch (RejectedExecutionException ignored) {
                // Already closing
            }
        }
    }

    @Override
    public Path indexDbPath() {
        return indexDbPath;
    }

    @Override
    public boolean isReachable() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/meta"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    /** Set timing for future switches on the same sidecar that serves Prompt Roulette. */
    public boolean setPromptGlide(int seconds) throws IOException, InterruptedException {
        String launchError = ensureRunning();
        if (launchError != null) throw new IOException(launchError);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("span_sec", seconds == 0 ? null : seconds);
        var reply = postJson("/api/prompt_glide", body, Duration.ofSeconds(3));
        if (reply.statusCode() != 200) return false;
        JsonNode json = MAPPER.readTree(reply.body());
        JsonNode span = json.path("span_sec");
        return json.path("ok").asBoolean() && (seconds == 0 ? span.isNull() : span.asDouble() == seconds);
    }

    @Override
    public SendResult sendToA2a(SendRequest request) {
        String launchError = ensureRunning();
        if (launchError != null) {
            return SendResult.error(launchError);
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("track_id", request.trackId());
            body.put("start_sec", request.startSec());
            body.put("duration_sec", request.durationSec());
            body.put("other_gain_db", request.otherGainDb());
            body.put("vibe", request.vibe());
            body.put("custom_label", request.customLabel() == null ? "" : request.customLabel());
            body.put("keep_preset", request.keepPreset());
            body.put("pin_roles", request.pinRoles());

            HttpResponse<String> resp = postJson("/api/send_a2a", body, Duration.ofSeconds(90));
            JsonNode json = MAPPER.readTree(resp.body());
            if (resp.statusCode() != 200 || !json.path("ok").asBoolean(false)) {
                return SendResult.error(json.path("error").asText("HTTP " + resp.statusCode()));
            }
            List<Integer> tokens = new ArrayList<>();
            JsonNode tokArr = json.path("tokens");
            if (tokArr.isArray()) {
                for (JsonNode t : tokArr) {
                    tokens.add(t.asInt());
                }
            }
            return new SendResult(
                    true,
                    json.path("preset_id").asText(""),
                    json.path("title").asText(""),
                    json.path("delivered").asBoolean(false),
                    json.path("verified_applied").asBoolean(false),
                    json.path("sent_live").asBoolean(false),
                    List.copyOf(tokens),
                    json.path("message").asText("Preset sent")
            );
        } catch (Exception e) {
            return SendResult.error("MusicCoCa sidecar error: " + e.getMessage());
        }
    }

    @Override
    public LadderResult buildGainLadder(String trackId, double startSec, String customLabel, int glideSteps) {
        String launchError = ensureRunning();
        if (launchError != null) {
            return LadderResult.error(launchError);
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("track_id", trackId);
            body.put("start_sec", startSec);
            body.put("custom_label", customLabel == null ? "" : customLabel);
            body.put("glide_steps", glideSteps);

            HttpResponse<String> resp = postJson("/api/build_ladder", body, Duration.ofSeconds(120));
            JsonNode json = MAPPER.readTree(resp.body());
            if (resp.statusCode() != 200 || !json.path("ok").asBoolean(false)) {
                return LadderResult.error(json.path("error").asText("HTTP " + resp.statusCode()));
            }
            return new LadderResult(
                    true,
                    json.path("ladder_id").asText(""),
                    json.path("ladder_title").asText(""),
                    json.path("message").asText("Gain ladder built")
            );
        } catch (Exception e) {
            return LadderResult.error("Gain ladder build failed: " + e.getMessage());
        }
    }

    @Override
    public byte[] fetchSnippetWav(String trackId, double startSec, double durationSec, double otherGainDb)
            throws IOException, InterruptedException {
        String launchError = ensureRunning();
        if (launchError != null) {
            throw new IOException(launchError);
        }
        String url = baseUrl + "/api/snippet?track_id=" + URLEncoder.encode(trackId, StandardCharsets.UTF_8)
                + "&start=" + startSec
                + "&duration=" + durationSec
                + "&other_gain_db=" + otherGainDb;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        HttpResponse<byte[]> resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() != 200) {
            throw new IOException("Snippet fetch failed (HTTP " + resp.statusCode() + ")");
        }
        return resp.body();
    }

    private String ensureRunning() {
        synchronized (processLock) {
            if (closed) return "MusicCoCa sidecar closed";
            if (autoLaunch && managedProcess != null && managedProcess.isAlive()
                    && !Objects.equals(launchedDbPath, indexDbPath)) {
                stopManagedProcessLocked("db-switch");
            }
            if (isReachable()) {
                return null;
            }
            if (!autoLaunch) {
                return "MusicCoCa sidecar not reachable at " + baseUrl;
            }
            if (mrt3RepoDir == null || !Files.isDirectory(mrt3RepoDir)) {
                return "mrt3-goose repo directory not found: " + mrt3RepoDir;
            }
            if (managedProcess == null || !managedProcess.isAlive()) {
                Path targetDb = indexDbPath;
                List<String> cmd = buildLaunchCommand(targetDb);
                try {
                    LOG.info("Starting MusicCoCa sidecar on port {} with index {} ...", port, targetDb);
                    managedProcess = processStarter.start(cmd, mrt3RepoDir);
                    launchedDbPath = targetDb;
                    // Drain output asynchronously so subprocess stdout buffer never fills
                    Process p = managedProcess;
                    Thread drain = new Thread(() -> {
                        try (var reader = p.inputReader()) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                LOG.debug("[musiccoca:{}] {}", port, line);
                            }
                        } catch (IOException ignored) {
                        }
                    }, "musiccoca-sidecar-log");
                    drain.setDaemon(true);
                    drain.start();
                } catch (IOException e) {
                    launchedDbPath = null;
                    return "Failed to start MusicCoCa sidecar: " + e.getMessage();
                }
            }

            long deadline = System.currentTimeMillis() + 15_000L;
            while (System.currentTimeMillis() < deadline) {
                if (isReachable()) {
                    return null;
                }
                if (managedProcess != null && !managedProcess.isAlive()) {
                    int exit = managedProcess.exitValue();
                    managedProcess = null;
                    launchedDbPath = null;
                    return "MusicCoCa sidecar exited early (code " + exit + ")";
                }
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return "Interrupted waiting for MusicCoCa sidecar";
                }
            }
            return "Timed out waiting for MusicCoCa sidecar on " + baseUrl;
        }
    }

    private List<String> buildLaunchCommand(Path targetDb) {
        Path venvPython = mrt3RepoDir.resolve(".venv/bin/python");
        List<String> cmd = new ArrayList<>();
        if (Files.isExecutable(venvPython)) {
            cmd.add(venvPython.toString());
        } else {
            cmd.add("uv");
            cmd.add("run");
            cmd.add("python");
        }
        cmd.add("scripts/prompt_roulette.py");
        cmd.add("serve");
        cmd.add("--host");
        cmd.add("127.0.0.1");
        cmd.add("--port");
        cmd.add(String.valueOf(port));
        if (targetDb != null) {
            cmd.add("--index");
            cmd.add(targetDb.toString());
        }
        if (presetsDir != null) {
            cmd.add("--presets-dir");
            cmd.add(presetsDir.toString());
        }
        if (bridgeUrl != null && !bridgeUrl.isBlank()) {
            cmd.add("--bridge-url");
            cmd.add(bridgeUrl);
        }
        return cmd;
    }

    private static Process defaultStartProcess(List<String> cmd, Path workingDir) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(workingDir.toFile());
        pb.redirectErrorStream(true);
        return pb.start();
    }

    private void stopManagedProcessLocked(String reason) {
        Process p = managedProcess;
        if (p != null && p.isAlive()) {
            // Review 2 R12: finish any active SLERP morph within a 3 s bound before terminating the sidecar
            cancelMorphFinishBounded(reason);
        }
        managedProcess = null;
        launchedDbPath = null;
        if (p != null && p.isAlive()) {
            LOG.info("Stopping managed MusicCoCa sidecar on port {}", port);
            p.destroy();
            try {
                if (!p.waitFor(3, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    p.waitFor(1, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                p.destroyForcibly();
            }
        }
    }

    private void cancelMorphFinishBounded(String reason) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("mode", "finish");
            body.put("reason", reason == null ? "sidecar-stop" : reason);
            postJson("/api/cancel_morph", body, cancelMorphTimeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.debug("cancel_morph(finish) interrupted on port {}: {}", port, e.getMessage());
        } catch (Exception e) {
            LOG.debug("cancel_morph(finish) before sidecar stop skipped on port {}: {}", port, e.getMessage());
        }
    }

    private HttpResponse<String> postJson(String path, Map<String, Object> payload, Duration timeout)
            throws IOException, InterruptedException {
        String json = MAPPER.writeValueAsString(payload);
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static Path normalize(Path p) {
        return p == null ? null : p.toAbsolutePath().normalize();
    }

    @Override
    public void close() {
        closed = true;
        lifecycleWorker.shutdown();
        synchronized (processLock) {
            stopManagedProcessLocked("shutdown");
        }
        lifecycleWorker.shutdownNow();
    }
}
