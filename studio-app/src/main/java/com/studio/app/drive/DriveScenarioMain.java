package com.studio.app.drive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

import com.studio.drive.DriveEngine;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/**
 * Shared scenario command and evidence publication. The standalone entry point runs offscreen.
 *
 * <pre>
 * DriveScenarioMain &lt;scenario.json&gt; [--param name=value]... [--keep-audio]
 *                   [--evidence &lt;dir&gt;] [--drive-home &lt;dir&gt;] [--fixtures &lt;dir&gt;]
 * </pre>
 *
 * <p>Each run assembles a fresh simulated application under its own data directory, runs the
 * scenario, writes evidence, and removes the simulator data. Exit codes: 0 passed, 1 failed (an
 * expectation about the application was not met), 2 error (the run could not be carried out),
 * 3 completed without any assertion.
 */
public final class DriveScenarioMain {

    public static final int EXIT_PASSED = 0;
    public static final int EXIT_FAILED = 1;
    public static final int EXIT_ERROR = 2;
    public static final int EXIT_UNVERIFIED = 3;

    private DriveScenarioMain() {
    }

    public static void main(String[] args) {
        System.exit(execute(args, false));
    }

    static int execute(String[] args, boolean window) {
        try {
            Request request = parse(args, window);
            if (window) return DriveSimLauncher.run(request);
            boolean wallClock = request.scenario() != null && "wall".equals(request.scenario().requiredClock());
            try (var sim = DriveSimFixture.assemble(request.newRoot(), true, true)) {
                return request.replay(sim.newEngine(request.fixturesDir(), null, wallClock));
            }
        } catch (DriveException e) {
            System.err.println("ERROR " + e.error().code() + ": " + e.getMessage());
            return EXIT_ERROR;
        } catch (Exception e) {
            Throwable cause = e;
            while (cause.getCause() != null && cause instanceof java.lang.reflect.InvocationTargetException) {
                cause = cause.getCause();
            }
            System.err.println("ERROR: " + cause);
            if (Boolean.getBoolean("studio.drive.debug")) {
                cause.printStackTrace();
            }
            return EXIT_ERROR;
        }
    }

    static Request parse(String[] args, boolean window) throws Exception {
        var seen = new HashSet<String>();
        String name = "sim";
        Path scenarioFile = null;
        Path evidenceDir = null;
        Path driveHome = Path.of(".drive");
        Path fixturesDir = Path.of("drive", "fixtures");
        Path scenariosDir = null;
        boolean keepAudio = false;
        boolean freeplayFlag = false;
        Integer freeplayMaxSteps = null;
        Integer freeplayMaxSeconds = null;
        Map<String, String> params = new LinkedHashMap<>();

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--") && !"--param".equals(arg) && !seen.add(arg)) {
                throw new IllegalArgumentException("Duplicate option: " + arg);
            }
            switch (arg) {
                case "--drive=sim" -> {
                    if (!window) throw new IllegalArgumentException("Use run-drive-sim.sh for a window");
                }
                case "--drive-name" -> {
                    name = value(args, ++i, arg);
                    if (!window || !name.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")) {
                        throw new IllegalArgumentException("Invalid simulator name");
                    }
                }
                case "--freeplay" -> freeplayFlag = true;
                case "--max-steps" -> {
                    freeplayFlag = true;
                    freeplayMaxSteps = parseBoundedInt(value(args, ++i, arg), "--max-steps", 1, 10_000);
                }
                case "--max-seconds" -> {
                    freeplayFlag = true;
                    freeplayMaxSeconds = parseBoundedInt(value(args, ++i, arg), "--max-seconds", 1, 3_600);
                }
                case "--param" -> {
                    String pair = value(args, ++i, arg);
                    int eq = pair.indexOf('=');
                    if (eq <= 0) {
                        throw new IllegalArgumentException("--param expects name=value, got: " + pair);
                    }
                    if (params.putIfAbsent(pair.substring(0, eq), pair.substring(eq + 1)) != null) {
                        throw new IllegalArgumentException("Duplicate parameter: " + pair.substring(0, eq));
                    }
                }
                case "--keep-audio" -> keepAudio = true;
                case "--evidence" -> evidenceDir = Path.of(value(args, ++i, arg));
                case "--drive-home" -> driveHome = Path.of(value(args, ++i, arg));
                case "--fixtures" -> fixturesDir = Path.of(value(args, ++i, arg));
                case "--scenarios" -> scenariosDir = Path.of(value(args, ++i, arg));
                default -> {
                    if (arg.startsWith("-") && !arg.equals("--scenario")) {
                        throw new IllegalArgumentException("Unknown option: " + arg);
                    }
                    if (scenarioFile != null) throw new IllegalArgumentException("Only one scenario is allowed");
                    scenarioFile = Path.of(arg.equals("--scenario") ? value(args, ++i, arg) : arg);
                }
            }
        }
        if (window && !seen.contains("--drive=sim")) {
            throw new IllegalArgumentException("The only supported Drive mode is --drive=sim");
        }
        if (freeplayFlag && (!window || scenarioFile != null)) {
            throw new IllegalArgumentException("--freeplay / --max-steps / --max-seconds apply only to persistent interactive simulator windows");
        }
        if (scenarioFile == null && (!window || keepAudio || evidenceDir != null || !params.isEmpty())) {
            throw new IllegalArgumentException("A scenario file is required");
        }
        if (scenarioFile != null && !Files.isRegularFile(scenarioFile)) {
            throw new IllegalArgumentException("No such scenario file: " + scenarioFile);
        }
        if (scenariosDir == null) {
            Path defaultScenarios = Path.of("drive", "scenarios");
            Path siblingScenarios = fixturesDir.getParent() == null
                    ? null : fixturesDir.getParent().resolve("scenarios");
            scenariosDir = Files.isDirectory(defaultScenarios)
                    ? defaultScenarios
                    : (siblingScenarios != null && Files.isDirectory(siblingScenarios)
                            ? siblingScenarios : defaultScenarios);
        }
        FreeplayOptions freeplay = freeplayFlag
                ? new FreeplayOptions(
                        freeplayMaxSteps == null ? 200 : freeplayMaxSteps,
                        (freeplayMaxSeconds == null ? 300 : freeplayMaxSeconds) * 1000L)
                : null;
        return new Request(driveHome, fixturesDir, scenariosDir, name,
                scenarioFile == null ? null : ScenarioParser.parse(scenarioFile),
                Map.copyOf(params), keepAudio, evidenceDir, freeplay);
    }

    record FreeplayOptions(int maxSteps, long maxDurationMs) {
    }

    record Request(Path home, Path fixturesDir, Path scenariosDir, String name, Scenario scenario,
                   Map<String, String> params, boolean keepAudio, Path evidenceDir,
                   FreeplayOptions freeplay) {
        Path newRoot() throws IOException {
            return SimulatorDirectory.newRoot(home);
        }

        int replay(DriveEngine engine) throws IOException {
            RunReport report = engine.run(scenario, params);
            Path destination = evidenceDir == null ? home.resolve("runs").resolve(report.runId()) : evidenceDir;
            EvidenceWriter.write(destination, report, engine.redactor(), new EvidenceWriter.Options(
                    keepAudio, System.getProperty("studio.drive.git"), engine.appDisplayName()));
            printSummary(report, destination, engine.surface());
            return switch (report.result()) {
                case RunReport.PASSED -> EXIT_PASSED;
                case RunReport.FAILED -> EXIT_FAILED;
                case RunReport.COMPLETED_UNVERIFIED -> EXIT_UNVERIFIED;
                default -> EXIT_ERROR;
            };
        }
    }

    private static void printSummary(RunReport report, Path evidenceDir, String surface) {
        Map<String, Integer> counts = report.counts();
        System.out.println(report.result().toUpperCase() + "  " + report.name()
                + (report.params().isEmpty() ? "" : "  params=" + report.params()));
        System.out.println("  steps: " + counts.get("ui") + " UI, " + counts.get("domain") + " domain setup, "
                + counts.get("audio") + " audio, " + counts.get("assert") + " assertions, "
                + report.durationMs() + " ms");
        System.out.println("  evidence class: simulated audio, " + surface
                + " UI, no hardware, no listening");
        if (report.failedStep() != null) {
            System.out.println("  failed at step: " + report.failedStep());
            if (report.failure() != null) {
                System.out.println("  " + report.failure().get("code") + ": " + report.failure().get("message"));
            }
        }
        System.out.println("  evidence: " + evidenceDir);
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length || args[index].isBlank() || args[index].startsWith("--")) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }

    private static int parseBoundedInt(String raw, String option, int min, int max) {
        try {
            int v = Integer.parseInt(raw.trim());
            if (v < min || v > max) {
                throw new IllegalArgumentException(option + " must be between " + min + " and " + max);
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " must be an integer, got: " + raw);
        }
    }
}
