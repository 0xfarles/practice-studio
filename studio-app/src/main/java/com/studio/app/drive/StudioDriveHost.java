package com.studio.app.drive;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.studio.drive.DriveEngine;
import com.studio.drive.mcp.DriveHttpEndpoint;
import com.studio.drive.mcp.McpDispatcher;

/** Only a simulated assembly with an exclusively claimed manual clock can bind Drive. */
final class StudioDriveHost {
    private StudioDriveHost() {
    }

    static DriveEngine simEngine(DriveSimFixture sim, Path fixturesDir, String appDisplayName) {
        var window = sim.frame();
        var mixer = sim.runtime().studioMixerTab();
        return new DriveEngine(new DriveEngine.Config()
                .roots(List.of(window == null ? sim.offscreenTabs() : window))
                .adapters(List.of(new MixerDriveAdapter(mixer), new GrooveDriveAdapter(sim)))
                .fixturesDir(fixturesDir)
                .surface(window == null ? "offscreen" : "window")
                .appDisplayName(appDisplayName));
    }

    /** Wall-clock simulation engine for scenarios declaring {@code clock: wall} (no AudioProbe). */
    static DriveEngine wallClockEngine(DriveSimFixture sim, Path fixturesDir, String appDisplayName) {
        var window = sim.frame();
        var mixer = sim.runtime().studioMixerTab();
        return new DriveEngine(new DriveEngine.Config()
                .roots(List.of(window == null ? sim.offscreenTabs() : window))
                .adapters(List.of(new GrooveDriveAdapter(sim), MixerDriveAdapter.observeOnly(mixer)))
                .fixturesDir(fixturesDir)
                .surface(window == null ? "offscreen" : "window")
                .appDisplayName(appDisplayName));
    }

    static DriveHttpEndpoint startMcpEndpoint(DriveSimFixture sim, Path driveHome, String name, Path scenariosDir)
            throws IOException {
        var dispatcher = new McpDispatcher(sim.engine(), new McpDispatcher.Config(
                scenariosDir, driveHome.resolve("runs"), System.getProperty("studio.drive.git")));
        var endpoint = new DriveHttpEndpoint(sim.engine(), dispatcher);
        try {
            endpoint.register(driveHome, name);
            sim.attachCloseable(endpoint);
            return endpoint;
        } catch (Exception | Error failure) {
            try {
                endpoint.close();
            } catch (Exception cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }
}
