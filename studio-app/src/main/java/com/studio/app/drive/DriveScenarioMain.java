package com.studio.app.drive;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.studio.drive.DriveEngine;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/**
 * Runs one scenario from a clean start, with no model, no network and no window.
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
        int code;
        try {
            code = run(args);
        } catch (DriveException e) {
            System.err.println("ERROR " + e.error().code() + ": " + e.getMessage());
            code = EXIT_ERROR;
        } catch (Exception e) {
            Throwable cause = e;
            while (cause.getCause() != null && cause instanceof java.lang.reflect.InvocationTargetException) {
                cause = cause.getCause();
            }
            System.err.println("ERROR: " + cause);
            if (Boolean.getBoolean("studio.drive.debug")) {
                cause.printStackTrace();
            }
            code = EXIT_ERROR;
        }
        // The simulated application starts worker threads; do not wait on them.
        System.exit(code);
    }

    static int run(String[] args) throws Exception {
        Path scenarioFile = null;
        Path evidenceDir = null;
        Path driveHome = Path.of(".drive");
        Path fixturesDir = null;
        boolean keepAudio = false;
        Map<String, String> params = new LinkedHashMap<>();
        List<String> positional = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--param" -> {
                    String pair = value(args, ++i, arg);
                    int eq = pair.indexOf('=');
                    if (eq <= 0) {
                        throw new IllegalArgumentException("--param expects name=value, got: " + pair);
                    }
                    params.put(pair.substring(0, eq), pair.substring(eq + 1));
                }
                case "--keep-audio" -> keepAudio = true;
                case "--evidence" -> evidenceDir = Path.of(value(args, ++i, arg));
                case "--drive-home" -> driveHome = Path.of(value(args, ++i, arg));
                case "--fixtures" -> fixturesDir = Path.of(value(args, ++i, arg));
                case "--scenario" -> scenarioFile = Path.of(value(args, ++i, arg));
                default -> {
                    if (arg.startsWith("--")) {
                        throw new IllegalArgumentException("Unknown option: " + arg);
                    }
                    positional.add(arg);
                }
            }
        }
        if (scenarioFile == null && positional.size() == 1) {
            scenarioFile = Path.of(positional.get(0));
        }
        if (scenarioFile == null) {
            System.err.println("Usage: drive-run <scenario.json> [--param name=value]... [--keep-audio] "
                    + "[--evidence <dir>] [--drive-home <dir>] [--fixtures <dir>]");
            return EXIT_ERROR;
        }
        if (!Files.isRegularFile(scenarioFile)) {
            System.err.println("ERROR: no such scenario file: " + scenarioFile);
            return EXIT_ERROR;
        }
        if (fixturesDir == null) {
            fixturesDir = Path.of("drive", "fixtures");
        }

        Scenario scenario = ScenarioParser.parse(scenarioFile);
        String stamp = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String runName = stamp + "-" + scenario.name() + "-" + suffix;
        if (evidenceDir == null) {
            evidenceDir = driveHome.resolve("runs").resolve(runName);
        }
        Path simRoot = driveHome.resolve("sim-data").resolve(runName);

        RunReport report;
        try (DriveSimFixture fixture = DriveSimFixture.assemble(simRoot, true, true);
             DriveEngine engine = fixture.newEngine(fixturesDir, null)) {
            report = engine.run(scenario, params);
            EvidenceWriter.write(evidenceDir, report, engine.redactor(),
                    new EvidenceWriter.Options(keepAudio, System.getProperty("studio.drive.git"), null));
        }

        printSummary(report, evidenceDir);
        return switch (report.result()) {
            case RunReport.PASSED -> EXIT_PASSED;
            case RunReport.FAILED -> EXIT_FAILED;
            case RunReport.COMPLETED_UNVERIFIED -> EXIT_UNVERIFIED;
            default -> EXIT_ERROR;
        };
    }

    private static void printSummary(RunReport report, Path evidenceDir) {
        Map<String, Integer> counts = report.counts();
        System.out.println(report.result().toUpperCase() + "  " + report.name()
                + (report.params().isEmpty() ? "" : "  params=" + report.params()));
        System.out.println("  steps: " + counts.get("ui") + " UI, " + counts.get("domain") + " domain setup, "
                + counts.get("audio") + " audio, " + counts.get("assert") + " assertions, "
                + report.durationMs() + " ms");
        System.out.println("  evidence class: simulated audio, offscreen UI, no hardware, no listening");
        if (report.failedStep() != null) {
            System.out.println("  failed at step: " + report.failedStep());
            if (report.failure() != null) {
                System.out.println("  " + report.failure().get("code") + ": " + report.failure().get("message"));
            }
        }
        System.out.println("  evidence: " + evidenceDir);
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }
}
