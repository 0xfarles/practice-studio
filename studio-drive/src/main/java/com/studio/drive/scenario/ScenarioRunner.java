package com.studio.drive.scenario;

import java.util.List;
import java.util.Map;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * Runs an ordered list of steps against an executor and records what happened.
 *
 * <p>The run stops at the first step that fails, captures evidence at that moment, and then
 * always runs cleanup. A cleanup problem never replaces the original failure. The same runner
 * serves scenario files and ad-hoc sequences, so there is one execution path.
 */
public final class ScenarioRunner {

    /** What the runner needs from the engine. */
    public interface Executor {
        /**
         * Executes one step. Expected failures are returned as an entry with {@code ok: false}
         * and an {@code error}; this does not throw for them.
         */
        Map<String, Object> execute(Step step, ScenarioOps.Block block);

        /** Current control tree and state, for before, after and failure evidence. */
        Map<String, Object> snapshot();

        /** Check resolved inputs and reserve aggregate resources before any operation runs. */
        void validate(Step step, ScenarioOps.Block block);

        /** Releases every hold this run still owns. Returns one entry per release. */
        List<Map<String, Object>> releaseOwnedHolds();

        /** Optional post-step hook invoked after a successful step (used by offline guide generation). */
        default void afterStep(Step step, Map<String, Object> entry) {
        }
    }

    private ScenarioRunner() {
    }

    public static void run(Scenario scenario, Map<String, ?> suppliedParams, Executor executor, RunReport report) {
        Map<String, Object> params;
        try {
            params = scenario.resolveParams(suppliedParams);
        } catch (DriveException e) {
            report.fail(RunReport.ERROR, "(parameters)", e.toMap());
            return;
        }
        report.params(params);
        if (!validate(scenario.setup(), ScenarioOps.Block.SETUP, params, executor, report)
                || !validate(scenario.steps(), ScenarioOps.Block.STEPS, params, executor, report)
                || !validate(scenario.cleanup(), ScenarioOps.Block.CLEANUP, params, executor, report)) return;
        report.snapshots(safeSnapshot(executor), null);
        try {
            if (runBlock(scenario.setup(), ScenarioOps.Block.SETUP, params, executor, report)) {
                runBlock(scenario.steps(), ScenarioOps.Block.STEPS, params, executor, report);
            }
        } finally {
            cleanup(scenario.cleanup(), params, executor, report);
            report.snapshots(null, safeSnapshot(executor));
        }
    }

    public static void runSequence(List<Step> steps, Executor executor, RunReport report) {
        if (!validate(steps, ScenarioOps.Block.SEQUENCE, Map.of(), executor, report)) return;
        report.snapshots(safeSnapshot(executor), null);
        try {
            runBlock(steps, ScenarioOps.Block.SEQUENCE, Map.of(), executor, report);
        } finally {
            cleanup(List.of(), Map.of(), executor, report);
            report.snapshots(null, safeSnapshot(executor));
        }
    }

    private static boolean validate(List<Step> steps, ScenarioOps.Block block, Map<String, Object> params,
                                    Executor executor, RunReport report) {
        for (Step raw : steps) {
            try {
                executor.validate(raw.resolve(params), block);
            } catch (DriveException e) {
                report.fail(RunReport.ERROR, raw.id(), e.toMap());
                return false;
            }
        }
        return true;
    }

    /** Runs steps in order. Returns false as soon as one fails. */
    private static boolean runBlock(List<Step> steps, ScenarioOps.Block block, Map<String, Object> params,
                                    Executor executor, RunReport report) {
        for (Step raw : steps) {
            Step resolved = raw.resolve(params);
            Map<String, Object> entry;
            try {
                entry = executor.execute(resolved, block);
            } catch (DriveException e) {
                report.fail(verdict(e.toMap()), raw.id(), e.toMap());
                captureFailure(executor, report);
                return false;
            }
            report.addStep(entry);
            if (!Boolean.TRUE.equals(entry.get("ok"))) {
                @SuppressWarnings("unchecked")
                Map<String, Object> error = entry.get("error") instanceof Map<?, ?> m
                        ? (Map<String, Object>) m
                        : Map.of("code", DriveError.INTERNAL_ERROR.code(), "message", "Step failed without an error");
                report.fail(verdict(error), raw.id(), error);
                captureFailure(executor, report);
                return false;
            }
            try {
                executor.afterStep(resolved, entry);
            } catch (DriveException e) {
                report.fail(RunReport.ERROR, raw.id(), e.toMap());
                captureFailure(executor, report);
                return false;
            }
        }
        return true;
    }

    private static void cleanup(List<Step> cleanupSteps, Map<String, Object> params, Executor executor,
                                RunReport report) {
        String firstCleanupFailure = null;
        Map<String, Object> firstCleanupError = null;
        for (Step raw : cleanupSteps) {
            Map<String, Object> entry;
            try {
                entry = executor.execute(raw.resolve(params), ScenarioOps.Block.CLEANUP);
            } catch (DriveException e) {
                entry = Map.of("step", String.valueOf(raw.id()), "op", raw.op(), "ok", false, "error", e.toMap());
            }
            report.addCleanup(entry);
            if (!Boolean.TRUE.equals(entry.get("ok")) && firstCleanupFailure == null) {
                firstCleanupFailure = raw.id();
                firstCleanupError = errorOf(entry);
            }
        }
        try {
            for (Map<String, Object> entry : executor.releaseOwnedHolds()) {
                report.addCleanup(entry);
                if (!Boolean.TRUE.equals(entry.get("ok")) && firstCleanupFailure == null) {
                    firstCleanupFailure = "(release owned holds)";
                    firstCleanupError = errorOf(entry);
                }
            }
        } catch (DriveException e) {
            if (firstCleanupFailure == null) {
                firstCleanupFailure = "(release owned holds)";
                firstCleanupError = e.toMap();
            }
        }
        // Recorded only if nothing failed earlier: the original failure is preserved.
        if (firstCleanupFailure != null) {
            report.fail(RunReport.ERROR, firstCleanupFailure, firstCleanupError);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> errorOf(Map<String, Object> entry) {
        return entry.get("error") instanceof Map<?, ?> m
                ? (Map<String, Object>) m
                : Map.of("code", DriveError.INTERNAL_ERROR.code(), "message", "Cleanup failed without an error");
    }

    private static String verdict(Map<String, Object> error) {
        Object code = error.get("code");
        for (DriveError e : DriveError.values()) {
            if (e.code().equals(code)) {
                return e.isExpectationFailure() ? RunReport.FAILED : RunReport.ERROR;
            }
        }
        return RunReport.ERROR;
    }

    private static void captureFailure(Executor executor, RunReport report) {
        report.failureSnapshot(safeSnapshot(executor), null);
    }

    private static Map<String, Object> safeSnapshot(Executor executor) {
        try {
            return executor.snapshot();
        } catch (RuntimeException e) {
            return Map.of("unavailable", String.valueOf(e.getMessage()));
        }
    }
}
