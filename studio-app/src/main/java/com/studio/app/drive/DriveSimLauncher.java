package com.studio.app.drive;

import java.awt.GraphicsEnvironment;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Isolated application entry point. No bridge, endpoint, device or production bootstrap. */
public final class DriveSimLauncher {
    private DriveSimLauncher() {}

    public static void main(String[] args) {
        System.setProperty("fm9.log.disableFile", "true");
        int code = DriveScenarioMain.execute(args, true);
        // A persistent window keeps AWT alive. A successful replay must exit by ordinary disposal.
        if (code != 0) System.exit(code);
    }

    static DriveSimFixture open(DriveScenarioMain.Request request, boolean installTheme) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Drive simulation needs a graphical session");
        }
        boolean wallClock = request.scenario() != null && "wall".equals(request.scenario().requiredClock());
        return DriveSimFixture.window(request.newRoot(), installTheme, request.fixturesDir(),
                request.name(), wallClock, request.freeplay(), request.home());
    }

    static int run(DriveScenarioMain.Request request) throws Exception {
        // TERM can arrive between claiming the directory and showing the frame. Join installation
        // before cleanup so no queued Swing task can recreate a retired simulator.
        var startup = new CompletableFuture<DriveSimFixture>();
        var hook = new Thread(() -> {
            var installed = startup.orTimeout(6, TimeUnit.SECONDS).join();
            if (installed != null) installed.close();
        }, "studio-drive-shutdown");
        Runtime.getRuntime().addShutdownHook(hook);
        DriveSimFixture sim;
        com.studio.drive.mcp.DriveHttpEndpoint endpoint = null;
        try {
            sim = open(request, true);
            try {
                if (request.scenario() == null) {
                    endpoint = StudioDriveHost.startMcpEndpoint(
                            sim, request.home(), request.name(), request.scenariosDir());
                }
            } catch (Exception | Error failure) {
                try {
                    sim.close();
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
            startup.complete(sim);
            sim.afterDisposal(() -> retire(hook));
        } catch (Exception | Error failure) {
            startup.complete(null);
            retire(hook);
            throw failure;
        }
        String ready = "[DRIVE SIM] " + request.name() + " ready, pid=" + ProcessHandle.current().pid()
                + ", surface=window, clock=drive, audio=simulated, hardware=none";
        if (endpoint != null) {
            ready += ", mcp=127.0.0.1:" + endpoint.port();
        }
        if (request.freeplay() != null) {
            ready += ", freeplay=" + request.freeplay().maxSteps() + "steps/"
                    + (request.freeplay().maxDurationMs() / 1000L) + "s";
        }
        System.out.println(ready);
        if (request.scenario() == null) return 0;
        try (sim) {
            return request.replay(sim.engine());
        }
    }

    private static void retire(Thread hook) {
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException shuttingDown) {
            // TERM already started. The hook and any concurrent caller share disposal.
        }
    }
}
