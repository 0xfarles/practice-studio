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
        stub.createContext("/api/build_ladder", ex -> respond(ex, 200, "application/json",
                "{\"ok\":true,\"ladder_id\":\"goose_arcadia\",\"ladder_title\":\"Goose: Arcadia\",\"message\":\"built\"}"));
        stub.start();
        try {
            int port = stub.getAddress().getPort();
            try (HttpMusicCoCaSidecar client = new HttpMusicCoCaSidecar("http://127.0.0.1:" + port)) {
                assertTrue(client.isReachable());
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

                // Switching to Spafford DB immediately terminates the old sidecar process
                sidecar.setIndexDbPath(spaffordDb);
                assertEquals(spaffordDb, sidecar.indexDbPath());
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

        StubProcess(AtomicBoolean serverOnline) {
            this.serverOnline = serverOnline;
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
        public boolean waitFor(long timeout, TimeUnit unit) {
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
            alive.set(false);
            serverOnline.set(false);
        }

        @Override
        public Process destroyForcibly() {
            destroy();
            return this;
        }
    }
}
