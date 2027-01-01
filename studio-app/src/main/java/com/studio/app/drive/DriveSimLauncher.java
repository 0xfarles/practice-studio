package com.studio.app.drive;

import java.awt.GraphicsEnvironment;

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
        return DriveSimFixture.window(request.newRoot(), installTheme, request.fixturesDir(), request.name());
    }

    static int run(DriveScenarioMain.Request request) throws Exception {
        var sim = open(request, true);
        var hook = new Thread(sim::close, "studio-drive-shutdown");
        try {
            Runtime.getRuntime().addShutdownHook(hook);
        } catch (RuntimeException failure) {
            sim.close();
            throw failure;
        }
        System.out.println("[DRIVE SIM] " + request.name() + " ready, pid=" + ProcessHandle.current().pid()
                + ", surface=window, clock=drive, audio=simulated, hardware=none");
        if (request.scenario() == null) return 0;
        try (sim) {
            return request.replay(sim.engine());
        } finally {
            Runtime.getRuntime().removeShutdownHook(hook);
        }
    }
}
