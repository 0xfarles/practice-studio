package com.studio.app.drive;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.studio.drive.DriveEngine;
import com.studio.drive.FreeplayBudget;
import com.studio.drive.freeplay.FreeplayEvidenceWriter;
import com.studio.drive.freeplay.SequenceShrinker;
import com.studio.drive.mcp.DriveHttpEndpoint;
import com.studio.drive.mcp.McpDispatcher;

/** Only a simulated assembly with an exclusively claimed manual clock can bind Drive. */
final class StudioDriveHost {
    private StudioDriveHost() {
    }

    static DriveEngine simEngine(DriveSimFixture sim, Path fixturesDir, String appDisplayName) {
        return simEngine(sim, fixturesDir, appDisplayName, null, null);
    }

    static DriveEngine simEngine(DriveSimFixture sim, Path fixturesDir, String appDisplayName,
                                 DriveScenarioMain.FreeplayOptions freeplay, Path driveHome) {
        var window = sim.frame();
        var mixer = sim.runtime().studioMixerTab();
        var config = new DriveEngine.Config()
                .roots(List.of(window == null ? sim.offscreenTabs() : window))
                .adapters(List.of(new MixerDriveAdapter(mixer), new GrooveDriveAdapter(sim)))
                .fixturesDir(fixturesDir)
                .surface(window == null ? "offscreen" : "window")
                .appDisplayName(appDisplayName);
        AtomicReference<DriveEngine> engineRef = new AtomicReference<>();
        if (freeplay != null) {
            config.freeplayBudget(freeplay.maxSteps(), freeplay.maxDurationMs(), termination -> {
                DriveEngine eng = engineRef.get();
                if (eng == null || driveHome == null) {
                    return;
                }
                writeFreeplayTerminationEvidence(eng, driveHome, termination);
            });
        }
        DriveEngine engine = new DriveEngine(config);
        engineRef.set(engine);
        return engine;
    }

    private static void writeFreeplayTerminationEvidence(
            DriveEngine engine, Path driveHome, FreeplayBudget.Termination termination) {
        try {
            String runId = "freeplay-" + UUID.randomUUID();
            Path outDir = driveHome.toAbsolutePath().normalize().resolve("runs").resolve(runId);
            var extracted = SequenceShrinker.extractReplayableSteps(engine.journal());
            String verdict = termination.reason().startsWith("stuck_") ? "stuck" : "budget_exhausted";
            FreeplayEvidenceWriter.write(
                    outDir,
                    runId,
                    engine,
                    verdict,
                    null,
                    termination.triggerErrorCode(),
                    termination.triggerMessage(),
                    extracted.replayable() ? extracted.steps() : List.of(),
                    null,
                    System.getProperty("studio.drive.git"));
            FreeplayBudget budget = engine.freeplayBudget();
            if (budget != null) {
                budget.recordArtifacts(engine.redactor().redact(outDir.toString()), null);
            }
            System.out.println("[DRIVE SIM] freeplay terminated: reason=" + termination.reason()
                    + ", usedSteps=" + termination.usedSteps() + "/" + termination.maxSteps()
                    + ", evidence=" + outDir);
        } catch (Exception e) {
            System.err.println("[DRIVE SIM] failed to write freeplay termination evidence: " + e.getMessage());
        }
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
