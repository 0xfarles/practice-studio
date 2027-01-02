package com.studio.drive.freeplay;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;

import com.studio.drive.ClientContext;
import com.studio.drive.DriveEngine;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.scenario.Step;

/**
 * Deterministic, seeded, model-free explorer for bounded simulation freeplay.
 *
 * <p>Exercises tagged interactive controls through the real UI path while checking safety
 * invariants after every step. On any stuck state or invariant breach, cleanly releases holds,
 * shrinks the recorded steps to a minimal reproducing sequence via {@link SequenceShrinker},
 * writes redacted evidence under {@code <driveHome>/runs/}, and quarantines any reproduced
 * minimal candidate strictly under {@code <driveHome>/candidates/}.
 */
public final class FreeplayExplorer {

    public static final String VERDICT_CLEAN = "clean";
    public static final String VERDICT_FAILURE_SHRUNK = "failure_shrunk";
    public static final String VERDICT_FAILURE_UNREPRODUCIBLE = "failure_unreproducible";
    public static final String VERDICT_ERROR = "error";

    private static final Set<String> FATAL_STEP_ERRORS = Set.of(
            DriveError.EDT_TIMEOUT.code(),
            DriveError.BLOCKED_BY_MODAL.code(),
            DriveError.AMBIGUOUS_TARGET.code(),
            DriveError.INTERNAL_ERROR.code(),
            DriveError.STALE_TARGET.code());

    /** Snapshot passed to safety invariants after every exploration step. */
    public record Observation(
            Map<String, Object> state,
            Map<String, Object> status,
            List<Map<String, Object>> tree,
            Map<String, Object> lastStepResult
    ) {
    }

    /** A safety property that must hold after every freeplay step. */
    public record Invariant(
            String name,
            Predicate<Observation> holds,
            Function<Observation, String> failureDetail
    ) {
        public static Invariant stateEquals(String name, String statePath, Object expected) {
            return new Invariant(
                    name,
                    obs -> Objects.equals(obs.state().get(statePath), expected),
                    obs -> "Expected state '" + statePath + "' == " + expected + ", observed "
                            + obs.state().get(statePath));
        }

        public static Invariant notDegraded() {
            return new Invariant(
                    "engine_not_degraded",
                    obs -> !Boolean.TRUE.equals(obs.status().get("degraded")),
                    obs -> "Engine reported degraded=true");
        }
    }

    /** Settings for one deterministic freeplay run. */
    public record Config(
            long seed,
            int maxSteps,
            long maxDurationMs,
            String fixtureName,
            String scope,
            List<Invariant> invariants,
            int shrinkMaxTrials,
            String gitCommit
    ) {
        public Config {
            if (maxSteps < 1 || maxSteps > 10_000) {
                throw new IllegalArgumentException("maxSteps must be between 1 and 10000");
            }
            if (maxDurationMs < 100 || maxDurationMs > 3_600_000) {
                throw new IllegalArgumentException("maxDurationMs must be between 100 and 3600000");
            }
            if (shrinkMaxTrials < 1 || shrinkMaxTrials > 10_000) {
                throw new IllegalArgumentException("shrinkMaxTrials must be between 1 and 10000");
            }
            invariants = invariants == null ? List.of() : List.copyOf(invariants);
        }
    }

    /** Final outcome of one freeplay exploration pass. */
    public record FreeplayReport(
            String runId,
            String verdict,
            long seed,
            int stepsExecuted,
            long durationMs,
            Map<String, Object> coverage,
            List<String> invariantsChecked,
            String failureCode,
            String failureMessage,
            List<Step> recordedSteps,
            SequenceShrinker.ShrinkResult shrinkResult,
            Path candidatePath,
            Path evidenceDir
    ) {
        public boolean clean() {
            return VERDICT_CLEAN.equals(verdict);
        }
    }

    private FreeplayExplorer() {
    }

    /**
     * Explores {@code engine} under {@code config}. If a failure occurs and {@code shrinkRunner}
     * is provided, minimizes the recorded step list and writes any reproduced candidate under
     * {@code <driveHome>/candidates/}.
     */
    public static FreeplayReport explore(
            DriveEngine engine,
            Config config,
            Function<List<Step>, SequenceShrinker.TrialOutcome> shrinkRunner,
            Path driveHome) throws IOException {
        Objects.requireNonNull(engine, "engine");
        Objects.requireNonNull(config, "config");

        long startNanos = System.nanoTime();
        long deadlineNanos = startNanos + TimeUnit.MILLISECONDS.toNanos(config.maxDurationMs());
        String runId = "freeplay-" + UUID.randomUUID();
        Random rng = new Random(config.seed());

        List<Invariant> invariants = new ArrayList<>();
        invariants.add(Invariant.notDegraded());
        invariants.addAll(config.invariants());
        List<String> invariantNames = invariants.stream().map(Invariant::name).toList();

        List<Step> recorded = new ArrayList<>();
        Set<String> touchedIds = new LinkedHashSet<>();
        Set<String> skipHoldIds = new LinkedHashSet<>();
        String failureCode = null;
        String failureMessage = null;
        int stepsExecuted = 0;

        String clockMode = String.valueOf(engine.status().getOrDefault("clock", "drive"));

        try (ClientContext client = engine.connect("freeplay")) {
            if (config.fixtureName() != null && !config.fixtureName().isBlank()) {
                Map<String, Object> loaded = engine.loadFixture(config.fixtureName(), client);
                if (!Boolean.TRUE.equals(loaded.get("ok"))) {
                    failureCode = errorCodeOf(loaded, DriveError.INTERNAL_ERROR.code());
                    failureMessage = errorMessageOf(loaded, "Failed to load fixture " + config.fixtureName());
                    return finalizeReport(runId, VERDICT_ERROR, config, 0, startNanos, engine, invariantNames,
                            failureCode, failureMessage, recorded, null, null, driveHome);
                }
            }

            while (stepsExecuted < config.maxSteps() && System.nanoTime() < deadlineNanos) {
                List<Map<String, Object>> visible = collectActionableControls(engine, config.scope(), skipHoldIds);
                if (visible.isEmpty()) {
                    break;
                }
                Map<String, Object> chosen = pickControl(visible, touchedIds, rng);
                List<Step> bundle = buildStepsForControl(chosen, config.scope(), clockMode, rng);
                if (bundle.isEmpty()) {
                    continue;
                }

                boolean stoppedByBudget = false;
                for (Step step : bundle) {
                    if (stepsExecuted >= config.maxSteps() || System.nanoTime() >= deadlineNanos) {
                        if (!"ui.release".equals(step.op())) {
                            stoppedByBudget = true;
                            break;
                        }
                    }
                    Map<String, Object> result = engine.step(step, client);
                    stepsExecuted++;

                    if (Boolean.TRUE.equals(result.get("ok"))) {
                        recorded.add(step);
                        if (step.get("target") instanceof String t) {
                            touchedIds.add(t);
                        }
                    } else {
                        String code = errorCodeOf(result, DriveError.INTERNAL_ERROR.code());
                        String msg = errorMessageOf(result, "Step failed: " + step.op());
                        if (DriveError.BUDGET_EXHAUSTED.code().equals(code)) {
                            Object freeplayObj = engine.status().get("freeplay");
                            String termReason = freeplayObj instanceof Map<?, ?> m
                                    && m.get("terminationReason") instanceof String s ? s : "";
                            if (termReason.startsWith("stuck_")) {
                                failureCode = termReason;
                                failureMessage = msg;
                            } else {
                                stoppedByBudget = true;
                            }
                            break;
                        }
                        if (DriveError.NO_LISTENER.code().equals(code) && step.get("target") instanceof String t) {
                            skipHoldIds.add(t);
                            break;
                        }
                        if (FATAL_STEP_ERRORS.contains(code)) {
                            recorded.add(step);
                            failureCode = code;
                            failureMessage = msg;
                            break;
                        }
                        // Expected UI constraint (disabled/not_visible between poll and act); skip step.
                        break;
                    }

                    // Check invariants after each successful step.
                    InvariantFailure breach = checkInvariants(engine, invariants, result);
                    if (breach != null) {
                        failureCode = "invariant_" + breach.name();
                        failureMessage = breach.detail();
                        break;
                    }
                }

                if (failureCode != null || stoppedByBudget) {
                    break;
                }
            }

            // Always release any owned holds before finalizing and verify no leaked holds remain.
            engine.step(Step.of("ui.releaseOwnedHolds", Map.of()), client);
            if (failureCode == null) {
                Map<String, Object> finalStatus = engine.status();
                if (finalStatus.get("holds") instanceof List<?> holds && !holds.isEmpty()) {
                    failureCode = "leaked_hold";
                    failureMessage = "Hold remained active after cleanup: " + holds;
                } else {
                    InvariantFailure finalBreach = checkInvariants(engine, invariants, Map.of());
                    if (finalBreach != null) {
                        failureCode = "invariant_" + finalBreach.name();
                        failureMessage = finalBreach.detail();
                    }
                }
            }
        } catch (DriveException e) {
            if (e.error() != DriveError.BUDGET_EXHAUSTED) {
                failureCode = e.error().code();
                failureMessage = e.getMessage();
            }
        }

        if (failureCode == null) {
            return finalizeReport(runId, VERDICT_CLEAN, config, stepsExecuted, startNanos, engine, invariantNames,
                    null, null, recorded, null, null, driveHome);
        }

        SequenceShrinker.ShrinkResult shrinkResult = null;
        Path candidatePath = null;
        String verdict = VERDICT_FAILURE_UNREPRODUCIBLE;
        if (shrinkRunner != null && !recorded.isEmpty()) {
            shrinkResult = SequenceShrinker.shrink(
                    recorded, config.fixtureName(), clockMode, config.shrinkMaxTrials(), shrinkRunner);
            if (shrinkResult.reproduced()) {
                verdict = VERDICT_FAILURE_SHRUNK;
                if (driveHome != null) {
                    String candidateName = "candidate-" + Long.toUnsignedString(config.seed())
                            + "-" + UUID.randomUUID().toString().substring(0, 8);
                    candidatePath = CandidateWriter.write(driveHome, candidateName, shrinkResult, engine.redactor());
                }
            }
        }
        return finalizeReport(runId, verdict, config, stepsExecuted, startNanos, engine, invariantNames,
                failureCode, failureMessage, recorded, shrinkResult, candidatePath, driveHome);
    }

    private static FreeplayReport finalizeReport(
            String runId,
            String verdict,
            Config config,
            int stepsExecuted,
            long startNanos,
            DriveEngine engine,
            List<String> invariantNames,
            String failureCode,
            String failureMessage,
            List<Step> recorded,
            SequenceShrinker.ShrinkResult shrinkResult,
            Path candidatePath,
            Path driveHome) throws IOException {
        Path evidenceDir = null;
        if (driveHome != null) {
            Path targetDir = driveHome.toAbsolutePath().normalize().resolve("runs").resolve(runId);
            FreeplayEvidenceWriter.write(targetDir, runId, engine, verdict, config.seed(),
                    failureCode, failureMessage, recorded, candidatePath, config.gitCommit());
            evidenceDir = targetDir;
        }
        long durationMs = TimeUnit.NANOSECONDS.toMillis(Math.max(0L, System.nanoTime() - startNanos));
        return new FreeplayReport(runId, verdict, config.seed(), stepsExecuted, durationMs,
                engine.coverage(), invariantNames, failureCode, failureMessage,
                List.copyOf(recorded), shrinkResult, candidatePath, evidenceDir);
    }

    private static List<Map<String, Object>> collectActionableControls(
            DriveEngine engine, String scope, Set<String> skipHoldIds) {
        List<Map<String, Object>> scoped = engine.tree(scope);
        List<Map<String, Object>> out = filterActionable(scoped, skipHoldIds);
        if (!out.isEmpty()) {
            return out;
        }
        if (scope != null && !scope.isBlank()) {
            // Allow switching tabs when a scoped subtree is currently on an unselected tab.
            List<Map<String, Object>> all = engine.tree(null);
            for (Map<String, Object> node : all) {
                if ("tabs".equals(node.get("role")) && isActionable(node, skipHoldIds)) {
                    out.add(node);
                }
            }
        }
        return out;
    }

    private static List<Map<String, Object>> filterActionable(
            List<Map<String, Object>> nodes, Set<String> skipHoldIds) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> node : nodes) {
            if (isActionable(node, skipHoldIds)) {
                out.add(node);
            }
        }
        return out;
    }

    private static boolean isActionable(Map<String, Object> node, Set<String> skipHoldIds) {
        if (!Boolean.TRUE.equals(node.get("enabled")) || !Boolean.TRUE.equals(node.get("visible"))) {
            return false;
        }
        if (!(node.get("id") instanceof String id) || !(node.get("role") instanceof String role)) {
            return false;
        }
        if ("hold".equals(role) && skipHoldIds.contains(id)) {
            return false;
        }
        return switch (role) {
            case "button", "toggle", "hold" -> true;
            case "tabs", "combo" -> node.get("choices") instanceof List<?> c && !c.isEmpty();
            case "slider" -> node.get("min") instanceof Number && node.get("max") instanceof Number;
            default -> false;
        };
    }

    private static Map<String, Object> pickControl(
            List<Map<String, Object>> candidates, Set<String> touchedIds, Random rng) {
        List<Map<String, Object>> untouched = new ArrayList<>();
        for (Map<String, Object> node : candidates) {
            if (!touchedIds.contains(node.get("id"))) {
                untouched.add(node);
            }
        }
        if (!untouched.isEmpty() && rng.nextInt(10) < 8) {
            return untouched.get(rng.nextInt(untouched.size()));
        }
        return candidates.get(rng.nextInt(candidates.size()));
    }

    private static List<Step> buildStepsForControl(Map<String, Object> node, String scope, String clockMode, Random rng) {
        String id = String.valueOf(node.get("id"));
        String role = String.valueOf(node.get("role"));
        return switch (role) {
            case "button", "toggle" -> List.of(Step.of("ui.click", Map.of("target", id)));
            case "tabs", "combo" -> {
                @SuppressWarnings("unchecked")
                List<String> choices = (List<String>) node.get("choices");
                Object current = node.get("value");
                String preferredTab = null;
                if ("tabs".equals(role) && scope != null && !scope.isBlank()) {
                    String head = scope.contains(".") ? scope.substring(0, scope.indexOf('.')) : scope;
                    if (choices.contains(head) && !Objects.equals(head, current)) {
                        preferredTab = head;
                    }
                }
                List<String> alternate = choices.stream().filter(c -> !Objects.equals(c, current)).toList();
                String pick = preferredTab != null ? preferredTab
                        : (alternate.isEmpty()
                                ? choices.get(rng.nextInt(choices.size()))
                                : alternate.get(rng.nextInt(alternate.size())));
                yield List.of(Step.of("ui.select", Map.of("target", id, "option", pick)));
            }
            case "slider" -> {
                double min = ((Number) node.get("min")).doubleValue();
                double max = ((Number) node.get("max")).doubleValue();
                double step = node.get("step") instanceof Number n && n.doubleValue() > 0 ? n.doubleValue() : 1.0;
                double val = pickGridValue(min, max, step, rng);
                yield List.of(Step.of("ui.set", Map.of("target", id, "value", val)));
            }
            case "hold" -> {
                List<Step> seq = new ArrayList<>();
                seq.add(Step.of("ui.press", Map.of("target", id)));
                if ("drive".equals(clockMode)) {
                    seq.add(Step.of("audio.advance", Map.of("frames", 4800)));
                }
                seq.add(Step.of("ui.release", Map.of("target", id)));
                yield seq;
            }
            default -> List.of();
        };
    }

    static double pickGridValue(double min, double max, double step, Random rng) {
        BigDecimal bdMin = BigDecimal.valueOf(min);
        BigDecimal bdMax = BigDecimal.valueOf(max);
        BigDecimal bdStep = BigDecimal.valueOf(step);
        long minTick = bdMin.divide(bdStep, 0, RoundingMode.CEILING).longValueExact();
        long maxTick = bdMax.divide(bdStep, 0, RoundingMode.FLOOR).longValueExact();
        if (maxTick <= minTick) {
            return bdMin.doubleValue();
        }
        long span = maxTick - minTick;
        long offset = span <= Integer.MAX_VALUE ? rng.nextInt((int) span + 1) : (Math.abs(rng.nextLong()) % (span + 1));
        return BigDecimal.valueOf(minTick + offset).multiply(bdStep).doubleValue();
    }

    private record InvariantFailure(String name, String detail) {
    }

    private static InvariantFailure checkInvariants(
            DriveEngine engine, List<Invariant> invariants, Map<String, Object> lastResult) {
        Map<String, Object> status = engine.status();
        Map<String, Object> state = Boolean.TRUE.equals(status.get("degraded")) ? Map.of() : engine.observe();
        List<Map<String, Object>> tree = Boolean.TRUE.equals(status.get("degraded")) ? List.of() : engine.tree(null);
        Observation obs = new Observation(state, status, tree, lastResult);
        for (Invariant inv : invariants) {
            if (!inv.holds().test(obs)) {
                return new InvariantFailure(inv.name(), inv.failureDetail().apply(obs));
            }
        }
        return null;
    }

    private static String errorCodeOf(Map<String, Object> entry, String fallback) {
        if (entry != null && entry.get("error") instanceof Map<?, ?> err && err.get("code") instanceof String s) {
            return s;
        }
        return fallback;
    }

    private static String errorMessageOf(Map<String, Object> entry, String fallback) {
        if (entry != null && entry.get("error") instanceof Map<?, ?> err && err.get("message") instanceof String s) {
            return s;
        }
        return fallback;
    }
}
