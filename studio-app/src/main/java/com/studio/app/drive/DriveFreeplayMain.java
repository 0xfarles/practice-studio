package com.studio.app.drive;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.DriveException;
import com.studio.drive.freeplay.FreeplayExplorer;
import com.studio.drive.freeplay.SequenceShrinker;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Step;

/**
 * Zero-socket offscreen CLI entry point for deterministic bounded freeplay exploration and
 * failing-sequence shrinking.
 *
 * <pre>
 * DriveFreeplayMain [--seed N] [--max-steps N] [--max-seconds S] [--fixture NAME | --no-fixture]
 *                   [--scope PREFIX] [--drive-home DIR] [--fixtures DIR]
 * </pre>
 *
 * <p>Exit codes: {@code 0} clean exploration within budget, {@code 1} failure detected (shrunk
 * candidate written to {@code <driveHome>/candidates/} if reproducible), {@code 2} error.
 */
public final class DriveFreeplayMain {

    public static final int EXIT_CLEAN = 0;
    public static final int EXIT_FAILURE = 1;
    public static final int EXIT_ERROR = 2;

    private DriveFreeplayMain() {
    }

    public static void main(String[] args) {
        System.exit(execute(args));
    }

    static int execute(String[] args) {
        try {
            Options opts = parse(args);
            List<FreeplayExplorer.Invariant> invariants = defaultSafetyInvariants();
            FreeplayExplorer.Config config = new FreeplayExplorer.Config(
                    opts.seed(),
                    opts.maxSteps(),
                    opts.maxSeconds() * 1000L,
                    opts.fixtureName(),
                    opts.scope(),
                    invariants,
                    SequenceShrinker.DEFAULT_MAX_TRIALS,
                    System.getProperty("studio.drive.git"));

            try (DriveSimFixture sim = DriveSimFixture.assemble(
                    SimulatorDirectory.newRoot(opts.driveHome()), false, true)) {
                DriveEngine engine = sim.newEngine(
                        opts.fixturesDir(),
                        null,
                        false,
                        new DriveScenarioMain.FreeplayOptions(
                                Math.min(10_000, opts.maxSteps() + 4),
                                Math.min(3_600_000L, opts.maxSeconds() * 1000L + 5_000L)),
                        null);

                var report = FreeplayExplorer.explore(
                        engine,
                        config,
                        steps -> replayCandidate(steps, opts, invariants),
                        opts.driveHome());
                printSummary(report);
                return report.clean() ? EXIT_CLEAN : EXIT_FAILURE;
            }
        } catch (DriveException e) {
            System.err.println("ERROR " + e.error().code() + ": " + e.getMessage());
            return EXIT_ERROR;
        } catch (Exception e) {
            System.err.println("ERROR: " + e.getMessage());
            if (Boolean.getBoolean("studio.drive.debug")) {
                e.printStackTrace();
            }
            return EXIT_ERROR;
        }
    }

    static List<FreeplayExplorer.Invariant> defaultSafetyInvariants() {
        return List.of(
                FreeplayExplorer.Invariant.stateEquals("mixer_output_unarmed", "mixer.output.armed", false),
                FreeplayExplorer.Invariant.stateEquals("mixer_monitor_unarmed", "mixer.monitor.armed", false));
    }

    private static SequenceShrinker.TrialOutcome replayCandidate(
            List<Step> candidateSteps, Options opts, List<FreeplayExplorer.Invariant> invariants) {
        try (DriveSimFixture sim = DriveSimFixture.assemble(
                SimulatorDirectory.newRoot(opts.driveHome()), false, true)) {
            DriveEngine engine = sim.newEngine(opts.fixturesDir(), null, false);
            try (ClientContext client = engine.connect("freeplay-shrink")) {
                if (opts.fixtureName() != null && !opts.fixtureName().isBlank()) {
                    Map<String, Object> loaded = engine.loadFixture(opts.fixtureName(), client);
                    if (!Boolean.TRUE.equals(loaded.get("ok"))) {
                        return SequenceShrinker.TrialOutcome.passed();
                    }
                }
                RunReport report = engine.sequence(candidateSteps, client);
                if (RunReport.FAILED.equals(report.result()) || RunReport.ERROR.equals(report.result())) {
                    String msg = report.failure() == null ? "step failed"
                            : String.valueOf(report.failure().get("message"));
                    return SequenceShrinker.TrialOutcome.failed(report.failureCode(), msg);
                }
                Map<String, Object> status = engine.status();
                if (Boolean.TRUE.equals(status.get("degraded"))) {
                    return SequenceShrinker.TrialOutcome.failed("stuck_edt_timeout", "Engine degraded");
                }
                Map<String, Object> state = engine.observe();
                FreeplayExplorer.Observation obs = new FreeplayExplorer.Observation(
                        state, status, engine.tree(null), Map.of());
                for (FreeplayExplorer.Invariant inv : invariants) {
                    if (!inv.holds().test(obs)) {
                        return SequenceShrinker.TrialOutcome.failed(
                                "invariant_" + inv.name(), inv.failureDetail().apply(obs));
                    }
                }
                return SequenceShrinker.TrialOutcome.passed();
            }
        } catch (Exception e) {
            return SequenceShrinker.TrialOutcome.failed("internal_error", e.getMessage());
        }
    }

    record Options(long seed, int maxSteps, int maxSeconds, String fixtureName, String scope,
                   Path driveHome, Path fixturesDir) {
    }

    static Options parse(String[] args) {
        var seen = new HashSet<String>();
        long seed = 42L;
        int maxSteps = 60;
        int maxSeconds = 60;
        String fixtureName = "mixer.separated-stems";
        boolean noFixture = false;
        String scope = null;
        Path driveHome = Path.of(".drive");
        Path fixturesDir = Path.of("drive", "fixtures");

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--") && !seen.add(arg)) {
                throw new IllegalArgumentException("Duplicate option: " + arg);
            }
            switch (arg) {
                case "--seed" -> seed = Long.parseLong(value(args, ++i, arg));
                case "--max-steps" -> maxSteps = parseInt(value(args, ++i, arg), arg, 1, 10_000);
                case "--max-seconds" -> maxSeconds = parseInt(value(args, ++i, arg), arg, 1, 3_600);
                case "--fixture" -> fixtureName = value(args, ++i, arg);
                case "--no-fixture" -> noFixture = true;
                case "--scope" -> scope = value(args, ++i, arg);
                case "--drive-home" -> driveHome = Path.of(value(args, ++i, arg));
                case "--fixtures" -> fixturesDir = Path.of(value(args, ++i, arg));
                default -> throw new IllegalArgumentException("Unknown option: " + arg);
            }
        }
        if (noFixture && seen.contains("--fixture")) {
            throw new IllegalArgumentException("Cannot combine --fixture and --no-fixture");
        }
        return new Options(seed, maxSteps, maxSeconds, noFixture ? null : fixtureName, scope, driveHome, fixturesDir);
    }

    private static void printSummary(FreeplayExplorer.FreeplayReport report) {
        Map<String, Object> cov = report.coverage();
        System.out.println(report.verdict().toUpperCase() + "  freeplay  seed=" + report.seed());
        System.out.println("  steps: " + report.stepsExecuted() + " (" + report.durationMs() + " ms)");
        System.out.println("  coverage: " + cov.get("touchedControls") + "/" + cov.get("interactiveControls")
                + " interactive controls (" + cov.get("totalUiDispatches") + " UI dispatches)");
        System.out.println("  invariants: " + String.join(", ", report.invariantsChecked()));
        System.out.println("  evidence class: simulated audio, offscreen UI, no hardware, screenshotPolicy=omitted");
        if (report.failureCode() != null) {
            System.out.println("  failure: " + report.failureCode() + " - " + report.failureMessage());
        }
        if (report.shrinkResult() != null && report.shrinkResult().reproduced()) {
            System.out.println("  shrunk: " + report.shrinkResult().originalLength()
                    + " -> " + report.shrinkResult().shrunkLength()
                    + " steps (" + report.shrinkResult().trialsUsed() + " trials)");
        }
        if (report.candidatePath() != null) {
            System.out.println("  candidate: " + report.candidatePath());
        }
        if (report.evidenceDir() != null) {
            System.out.println("  evidence: " + report.evidenceDir());
        }
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length || args[index].isBlank() || args[index].startsWith("--")) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }

    private static int parseInt(String raw, String option, int min, int max) {
        int v = Integer.parseInt(raw.trim());
        if (v < min || v > max) {
            throw new IllegalArgumentException(option + " must be between " + min + " and " + max);
        }
        return v;
    }
}
