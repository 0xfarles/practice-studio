package com.studio.roulette;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

class HttpMusicCoCaSidecarContractTest {

    @TempDir
    Path tempDir;

    @Test
    void sendsPresetAndBuildsLadderAgainstLoopbackServer() throws Exception {
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/api/meta", ex -> respond(ex, 200, "application/json", "{\"ok\":true}"));
        stub.createContext("/api/send_a2a", ex -> respond(ex, 200, "application/json",
                "{\"ok\":true,\"preset_id\":\"roulette_live\",\"title\":\"Arcadia\",\"delivered\":true,"
                        + "\"verified_applied\":true,\"sent_live\":true,\"tokens\":[1,2,3,4],\"message\":\"live\"}"));
        stub.createContext("/api/prompt_glide", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            respond(ex, 200, "application/json", "{\"ok\":true," + body.substring(1));
        });
        stub.createContext("/api/build_ladder", ex -> respond(ex, 200, "application/json",
                "{\"ok\":true,\"ladder_id\":\"goose_arcadia\",\"ladder_title\":\"Goose: Arcadia\",\"message\":\"built\"}"));
        stub.start();
        try {
            int port = stub.getAddress().getPort();
            try (HttpMusicCoCaSidecar client = new HttpMusicCoCaSidecar("http://127.0.0.1:" + port)) {
                assertTrue(client.isReachable());
                assertTrue(client.setPromptGlide(8));
                assertTrue(client.setPromptGlide(0));
                MusicCoCaBridge.SendResult send = client.sendToA2a(
                        new MusicCoCaBridge.SendRequest("t1", 30.0, 10.0, 0.0, "groove", "", false, true));
                assertTrue(send.ok());
                assertTrue(send.sentLive());
                assertEquals("roulette_live", send.presetId());
                assertEquals(List.of(1, 2, 3, 4), send.tokens());

                MusicCoCaBridge.LadderResult lad = client.buildGainLadder("t1", 30.0, "Arcadia", 15);
                assertTrue(lad.ok());
                assertEquals("goose_arcadia", lad.ladderId());
            }
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void switchingIndexDbStopsPriorSidecarAndRelaunchesWithNewIndexFlag() throws Exception {
        AtomicBoolean serverOnline = new AtomicBoolean(false);
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/api/meta", ex -> {
            if (serverOnline.get()) {
                respond(ex, 200, "application/json", "{\"ok\":true}");
            } else {
                respond(ex, 503, "application/json", "{\"ok\":false}");
            }
        });
        stub.createContext("/api/send_a2a", ex -> respond(ex, 200, "application/json",
                "{\"ok\":true,\"preset_id\":\"roulette_live\",\"title\":\"Spafford\",\"delivered\":true,"
                        + "\"verified_applied\":true,\"sent_live\":true,\"tokens\":[9,8,7],\"message\":\"live\"}"));
        stub.start();
        try {
            int port = stub.getAddress().getPort();
            Path gooseDb = tempDir.resolve("prompt_index.sqlite").toAbsolutePath().normalize();
            Path spaffordDb = tempDir.resolve("prompt_index_spafford.sqlite").toAbsolutePath().normalize();

            List<List<String>> launchedCommands = new ArrayList<>();
            List<StubProcess> launchedProcs = new ArrayList<>();

            HttpMusicCoCaSidecar.ProcessStarter fakeStarter = (cmd, workDir) -> {
                launchedCommands.add(List.copyOf(cmd));
                StubProcess proc = new StubProcess(serverOnline);
                launchedProcs.add(proc);
                serverOnline.set(true);
                return proc;
            };

            try (HttpMusicCoCaSidecar sidecar = new HttpMusicCoCaSidecar(
                    tempDir, gooseDb, tempDir.resolve("presets"), port, "http://127.0.0.1:62422", fakeStarter)) {

                assertEquals(gooseDb, sidecar.indexDbPath());

                // First call launches sidecar pointing at Goose DB
                MusicCoCaBridge.SendResult r1 = sidecar.sendToA2a(
                        new MusicCoCaBridge.SendRequest("g1", 10.0, 10.0, 0.0, "groove", "", false, true));
                assertTrue(r1.ok());
                assertEquals(1, launchedCommands.size());
                assertEquals(gooseDb.toString(), argAfter(launchedCommands.get(0), "--index"));
                assertTrue(launchedProcs.get(0).isAlive());

                // Switching to identical DB path does NOT restart process
                sidecar.setIndexDbPath(gooseDb);
                assertTrue(launchedProcs.get(0).isAlive());

                // Switching to Spafford DB stops the old sidecar process asynchronously (without blocking caller)
                sidecar.setIndexDbPath(spaffordDb);
                assertEquals(spaffordDb, sidecar.indexDbPath());
                long stopDeadline = System.currentTimeMillis() + 5000L;
                while (launchedProcs.get(0).isAlive() && System.currentTimeMillis() < stopDeadline) {
                    Thread.sleep(20L);
                }
                assertFalse(launchedProcs.get(0).isAlive(), "Old Goose sidecar process must be stopped on DB switch");
                assertFalse(serverOnline.get());

                // Next encode relaunches sidecar with --index pointing at Spafford DB
                MusicCoCaBridge.SendResult r2 = sidecar.sendToA2a(
                        new MusicCoCaBridge.SendRequest("sp1", 25.0, 10.0, 0.0, "peak", "", false, true));
                assertTrue(r2.ok());
                assertEquals(2, launchedCommands.size());
                assertEquals(spaffordDb.toString(), argAfter(launchedCommands.get(1), "--index"));
                assertTrue(launchedProcs.get(1).isAlive());
            }
            assertFalse(launchedProcs.get(1).isAlive(), "close() must stop active sidecar process");
        } finally {
            stub.stop(0);
        }
    }

    /** B8 (Review 2 R12 & Silent Failure 10): cancel_morph(mode=finish) runs before destroy and setIndexDbPath never blocks EDT. */
    @Test
    void stopCallsCancelMorphFinishBeforeDestroyAndSetIndexDbPathDoesNotBlockEdt() throws Exception {
        AtomicBoolean serverOnline = new AtomicBoolean(false);
        List<String> events = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicReference<String> cancelBody = new java.util.concurrent.atomic.AtomicReference<>("");

        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/api/meta", ex -> {
            if (serverOnline.get()) {
                respond(ex, 200, "application/json", "{\"ok\":true}");
            } else {
                respond(ex, 503, "application/json", "{\"ok\":false}");
            }
        });
        stub.createContext("/api/send_a2a", ex -> respond(ex, 200, "application/json",
                "{\"ok\":true,\"preset_id\":\"roulette_live\",\"title\":\"Goose\",\"delivered\":true,"
                        + "\"verified_applied\":true,\"sent_live\":true,\"tokens\":[1,2,3],\"message\":\"live\"}"));
        stub.createContext("/api/cancel_morph", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            cancelBody.set(body);
            events.add("cancel_morph");
            try {
                Thread.sleep(350L); // simulate slow final morph push
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            respond(ex, 200, "application/json", "{\"ok\":true,\"was_active\":true,\"mode\":\"finish\"}");
        });
        stub.start();
        try {
            int port = stub.getAddress().getPort();
            Path gooseDb = tempDir.resolve("prompt_index_b8.sqlite").toAbsolutePath().normalize();
            Path spaffordDb = tempDir.resolve("prompt_index_spafford_b8.sqlite").toAbsolutePath().normalize();

            List<StubProcess> procs = new ArrayList<>();
            HttpMusicCoCaSidecar.ProcessStarter starter = (cmd, workDir) -> {
                StubProcess p = new StubProcess(serverOnline, () -> events.add("destroy"), 350L);
                procs.add(p);
                serverOnline.set(true);
                return p;
            };

            try (HttpMusicCoCaSidecar sidecar = new HttpMusicCoCaSidecar(
                    tempDir, gooseDb, tempDir.resolve("presets"), port, "http://127.0.0.1:62422", starter)) {
                assertTrue(sidecar.sendToA2a(
                        new MusicCoCaBridge.SendRequest("g1", 10.0, 10.0, 0.0, "groove", "", false, true)).ok());
                assertTrue(procs.get(0).isAlive());

                // Call setIndexDbPath ON THE EDT -> must return fast (< 150 ms) instead of blocking for 700ms+!
                long[] elapsedMs = new long[1];
                javax.swing.SwingUtilities.invokeAndWait(() -> {
                    long t0 = System.nanoTime();
                    sidecar.setIndexDbPath(spaffordDb);
                    elapsedMs[0] = (System.nanoTime() - t0) / 1_000_000L;
                });
                assertTrue(elapsedMs[0] < 150L,
                        "setIndexDbPath must not block the EDT, took " + elapsedMs[0] + " ms");

                // Wait for background shutdown to complete
                long deadline = System.currentTimeMillis() + 5000L;
                while (procs.get(0).isAlive() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(25L);
                }
                assertFalse(procs.get(0).isAlive(), "Old sidecar process must be stopped in background");
                assertTrue(cancelBody.get().contains("\"finish\""),
                        "cancel_morph must be called with mode='finish', got: " + cancelBody.get());
                assertEquals(List.of("cancel_morph", "destroy"), events,
                        "cancel_morph(finish) must complete BEFORE process.destroy()");
            }
            assertEquals(java.time.Duration.ofSeconds(3), HttpMusicCoCaSidecar.CANCEL_MORPH_TIMEOUT,
                    "Default cancel_morph bound before sidecar termination must be 3 seconds");
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void hangingCancelMorphRespectsTimeoutBoundAndStillTerminatesSidecar() throws Exception {
        AtomicBoolean serverOnline = new AtomicBoolean(false);
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/api/meta", ex -> respond(ex, serverOnline.get() ? 200 : 503, "application/json", "{}"));
        stub.createContext("/api/send_a2a", ex -> respond(ex, 200, "application/json",
                "{\"ok\":true,\"preset_id\":\"roulette_live\",\"title\":\"Hang\",\"delivered\":true,"
                        + "\"verified_applied\":true,\"sent_live\":true,\"tokens\":[1],\"message\":\"live\"}"));
        stub.createContext("/api/cancel_morph", ex -> {
            try {
                Thread.sleep(5000L); // hang much longer than bound
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            respond(ex, 200, "application/json", "{\"ok\":true}");
        });
        stub.start();
        try {
            int port = stub.getAddress().getPort();
            Path db = tempDir.resolve("prompt_index_hang.sqlite").toAbsolutePath().normalize();
            List<StubProcess> procs = new ArrayList<>();
            HttpMusicCoCaSidecar.ProcessStarter starter = (cmd, workDir) -> {
                StubProcess p = new StubProcess(serverOnline);
                procs.add(p);
                serverOnline.set(true);
                return p;
            };
            HttpMusicCoCaSidecar sidecar = new HttpMusicCoCaSidecar(
                    tempDir, db, tempDir.resolve("presets"), port, "http://127.0.0.1:62422",
                    starter, java.time.Duration.ofMillis(250));
            assertTrue(sidecar.sendToA2a(
                    new MusicCoCaBridge.SendRequest("g1", 10.0, 10.0, 0.0, "groove", "", false, true)).ok());
            assertTrue(procs.get(0).isAlive());

            long t0 = System.nanoTime();
            sidecar.close();
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

            assertFalse(procs.get(0).isAlive(), "Process must still be destroyed after cancel_morph timeout");
            assertTrue(elapsedMs < 2000L, "close() must enforce cancel_morph timeout bound, took " + elapsedMs + " ms");
        } finally {
            stub.stop(0);
        }
    }

    private static String argAfter(List<String> cmd, String flag) {
        int idx = cmd.indexOf(flag);
        return (idx >= 0 && idx + 1 < cmd.size()) ? cmd.get(idx + 1) : null;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange ex, int code, String ctype, String body)
            throws java.io.IOException {
        byte[] raw = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", ctype);
        ex.sendResponseHeaders(code, raw.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(raw);
        }
        ex.close();
    }

    private static final class StubProcess extends Process {
        private final AtomicBoolean alive = new AtomicBoolean(true);
        private final AtomicBoolean serverOnline;
        private final Runnable onDestroy;
        private final long waitDelayMs;

        StubProcess(AtomicBoolean serverOnline) {
            this(serverOnline, null, 0L);
        }

        StubProcess(AtomicBoolean serverOnline, Runnable onDestroy, long waitDelayMs) {
            this.serverOnline = serverOnline;
            this.onDestroy = onDestroy;
            this.waitDelayMs = waitDelayMs;
        }

        @Override
        public OutputStream getOutputStream() {
            return new ByteArrayOutputStream();
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override
        public InputStream getErrorStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
            if (waitDelayMs > 0L) {
                Thread.sleep(Math.min(waitDelayMs, unit.toMillis(timeout)));
            }
            return !alive.get();
        }

        @Override
        public int exitValue() {
            if (alive.get()) {
                throw new IllegalThreadStateException("still alive");
            }
            return 0;
        }

        @Override
        public boolean isAlive() {
            return alive.get();
        }

        @Override
        public void destroy() {
            if (alive.compareAndSet(true, false)) {
                serverOnline.set(false);
                if (onDestroy != null) {
                    onDestroy.run();
                }
            }
        }

        @Override
        public Process destroyForcibly() {
            destroy();
            return this;
        }
    }
}
