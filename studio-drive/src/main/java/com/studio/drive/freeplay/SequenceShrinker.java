package com.studio.drive.freeplay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;

/**
 * Deterministic failing-sequence minimizer using structure-aware delta debugging ({@code ddmin})
 * followed by single-step and matched-pair pruning.
 *
 * <p>Replays candidate step subsets through a caller-supplied fresh-baseline runner and returns
 * a minimal sequence reproducing the same failure code. Never fabricates a candidate if the
 * original sequence does not reproduce.
 */
public final class SequenceShrinker {

    public static final int DEFAULT_MAX_TRIALS = 128;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Outcome of replaying one candidate step sequence on a fresh fixture. */
    public record TrialOutcome(boolean reproduced, String failureCode, String failureMessage) {
        public static TrialOutcome passed() {
            return new TrialOutcome(false, null, null);
        }

        public static TrialOutcome failed(String failureCode, String failureMessage) {
            return new TrialOutcome(true, failureCode, failureMessage);
        }
    }

    /** Result of shrinking a failing step sequence. */
    public record ShrinkResult(
            boolean reproduced,
            int originalLength,
            int shrunkLength,
            int trialsUsed,
            String failureCode,
            String failureMessage,
            List<Step> minimalSteps,
            String fixtureName,
            String clockMode
    ) {
        public ShrinkResult {
            minimalSteps = minimalSteps == null ? List.of() : List.copyOf(minimalSteps);
        }
    }

    /** Replayable commands extracted from an engine journal. */
    public record ReplayableExtraction(
            boolean replayable,
            String reason,
            String fixtureName,
            List<Step> steps
    ) {
        public ReplayableExtraction {
            steps = steps == null ? List.of() : List.copyOf(steps);
        }
    }

    private SequenceShrinker() {
    }

    /**
     * Extracts the replayable step sequence following the last loaded fixture from journal events.
     * Refuses to silently rewrite or drop steps marked {@code replayable: false}.
     */
    public static ReplayableExtraction extractReplayableSteps(List<Map<String, Object>> journalEvents) {
        if (journalEvents == null || journalEvents.isEmpty()) {
            return new ReplayableExtraction(false, "Journal is empty", null, List.of());
        }
        String fixtureName = null;
        List<Map<String, Object>> rawCommands = new ArrayList<>();
        for (Map<String, Object> event : journalEvents) {
            if ("system".equals(event.get("actor")) || "CLEANUP".equals(event.get("block"))) {
                continue;
            }
            if (Boolean.FALSE.equals(event.get("replayable")) || !(event.get("command") instanceof Map<?, ?> cmdObj)) {
                return new ReplayableExtraction(false,
                        "Journal contains a redacted or non-replayable command", fixtureName, List.of());
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> cmd = (Map<String, Object>) cmdObj;
            String op = String.valueOf(cmd.get("op"));
            if ("setup.fixture".equals(op)) {
                Object name = cmd.get("name");
                if (name instanceof String s && !s.isBlank()) {
                    fixtureName = s;
                }
                rawCommands.clear();
                continue;
            }
            if (op.startsWith("setup.")) {
                return new ReplayableExtraction(false,
                        "Journal contains a non-fixture setup operation: " + op, fixtureName, List.of());
            }
            rawCommands.add(cmd);
        }
        if (rawCommands.isEmpty()) {
            return new ReplayableExtraction(false, "No replayable steps after last fixture load",
                    fixtureName, List.of());
        }
        try {
            List<Step> parsed = ScenarioParser.parseSequence(MAPPER.writeValueAsString(rawCommands), "journal-extract");
            return new ReplayableExtraction(true, null, fixtureName, parsed);
        } catch (Exception e) {
            return new ReplayableExtraction(false, "Could not parse journal commands: " + e.getMessage(),
                    fixtureName, List.of());
        }
    }

    /**
     * Minimizes {@code originalSteps} while preserving the reproduced failure code.
     */
    public static ShrinkResult shrink(
            List<Step> originalSteps,
            String fixtureName,
            String clockMode,
            int maxTrials,
            Function<List<Step>, TrialOutcome> runner) {
        Objects.requireNonNull(originalSteps, "originalSteps");
        Objects.requireNonNull(runner, "runner");
        if (originalSteps.isEmpty()) {
            throw new DriveException(DriveError.INVALID_VALUE, "Cannot shrink an empty step sequence");
        }
        if (maxTrials < 1 || maxTrials > 10_000) {
            throw new DriveException(DriveError.INVALID_VALUE, "maxTrials must be between 1 and 10000");
        }

        List<Step> steps = List.copyOf(originalSteps);
        String resolvedClock = (clockMode == null || clockMode.isBlank()) ? "drive" : clockMode;
        int[] trials = {0};
        Map<List<Integer>, TrialOutcome> cache = new HashMap<>();

        List<Integer> fullIndices = new ArrayList<>(steps.size());
        for (int i = 0; i < steps.size(); i++) {
            fullIndices.add(i);
        }

        TrialOutcome baseline = evaluate(fullIndices, steps, runner, cache, trials, maxTrials);
        if (baseline == null || !baseline.reproduced()) {
            return new ShrinkResult(false, steps.size(), steps.size(), trials[0],
                    baseline == null ? null : baseline.failureCode(),
                    baseline == null ? "Failure did not reproduce on fresh baseline" : baseline.failureMessage(),
                    steps, fixtureName, resolvedClock);
        }

        String targetCode = baseline.failureCode();
        String latestMessage = baseline.failureMessage();
        List<Integer> current = fullIndices;

        // Phase A: ddmin (chunk complement removal, then single chunk isolation).
        int n = 2;
        while (current.size() > 1 && trials[0] < maxTrials) {
            List<List<Integer>> chunks = splitChunks(current, n);
            boolean reduced = false;

            for (int i = 0; i < chunks.size() && trials[0] < maxTrials; i++) {
                List<Integer> complement = complementOf(current, chunks.get(i));
                TrialOutcome outcome = tryCandidate(complement, steps, targetCode, runner, cache, trials, maxTrials);
                if (outcome != null) {
                    current = complement;
                    latestMessage = outcome.failureMessage();
                    n = Math.max(2, n - 1);
                    reduced = true;
                    break;
                }
            }
            if (reduced) {
                continue;
            }

            if (n > 2) {
                for (int i = 0; i < chunks.size() && trials[0] < maxTrials; i++) {
                    List<Integer> chunk = chunks.get(i);
                    TrialOutcome outcome = tryCandidate(chunk, steps, targetCode, runner, cache, trials, maxTrials);
                    if (outcome != null) {
                        current = chunk;
                        latestMessage = outcome.failureMessage();
                        n = 2;
                        reduced = true;
                        break;
                    }
                }
                if (reduced) {
                    continue;
                }
            }

            if (n >= current.size()) {
                break;
            }
            n = Math.min(current.size(), n * 2);
        }

        // Phase B: 1-minimal and matched-pair cleanup (press/release, capture/consumer).
        boolean improved = true;
        while (improved && current.size() > 1 && trials[0] < maxTrials) {
            improved = false;
            for (int pos = current.size() - 1; pos >= 0 && trials[0] < maxTrials; pos--) {
                List<Integer> withoutOne = withoutPositions(current, Set.of(pos));
                TrialOutcome outcome = tryCandidate(withoutOne, steps, targetCode, runner, cache, trials, maxTrials);
                if (outcome != null) {
                    current = withoutOne;
                    latestMessage = outcome.failureMessage();
                    improved = true;
                    break;
                }
            }
            if (improved || current.size() <= 2) {
                continue;
            }
            for (int[] pair : removablePairs(current, steps)) {
                if (trials[0] >= maxTrials) {
                    break;
                }
                List<Integer> withoutPair = withoutPositions(current, Set.of(pair[0], pair[1]));
                TrialOutcome outcome = tryCandidate(withoutPair, steps, targetCode, runner, cache, trials, maxTrials);
                if (outcome != null) {
                    current = withoutPair;
                    latestMessage = outcome.failureMessage();
                    improved = true;
                    break;
                }
            }
        }

        List<Step> minimal = materialize(current, steps);
        return new ShrinkResult(true, steps.size(), minimal.size(), trials[0],
                targetCode, latestMessage, minimal, fixtureName, resolvedClock);
    }

    /** Checks basic capture and hold pairing validity before burning a replay trial. */
    static boolean isStructurallyValid(List<Step> candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return false;
        }
        Set<String> captures = new HashSet<>();
        Set<String> heldTargets = new HashSet<>();
        for (Step step : candidate) {
            String op = step.op();
            switch (op) {
                case "measure.capture" -> {
                    Object as = step.get("as");
                    if (!(as instanceof String name) || !captures.add(name)) {
                        return false;
                    }
                }
                case "assert.nonSilent" -> {
                    if (!(step.get("capture") instanceof String name) || !captures.contains(name)) {
                        return false;
                    }
                }
                case "assert.changeDb", "assert.unchanged", "assert.gainRamp" -> {
                    if (!(step.get("from") instanceof String from) || !captures.contains(from)
                            || !(step.get("to") instanceof String to) || !captures.contains(to)) {
                        return false;
                    }
                }
                case "ui.press" -> {
                    if (!(step.get("target") instanceof String target) || !heldTargets.add(target)) {
                        return false;
                    }
                }
                case "ui.release" -> {
                    if (!(step.get("target") instanceof String target) || !heldTargets.remove(target)) {
                        return false;
                    }
                }
                case "ui.releaseOwnedHolds" -> heldTargets.clear();
                default -> {
                }
            }
        }
        return true;
    }

    private static TrialOutcome tryCandidate(
            List<Integer> indices,
            List<Step> steps,
            String targetCode,
            Function<List<Step>, TrialOutcome> runner,
            Map<List<Integer>, TrialOutcome> cache,
            int[] trials,
            int maxTrials) {
        if (indices.isEmpty()) {
            return null;
        }
        List<Step> materialized = materialize(indices, steps);
        if (!isStructurallyValid(materialized)) {
            return null;
        }
        TrialOutcome outcome = evaluate(indices, steps, runner, cache, trials, maxTrials);
        if (outcome != null && outcome.reproduced()
                && (targetCode == null || Objects.equals(targetCode, outcome.failureCode()))) {
            return outcome;
        }
        return null;
    }

    private static TrialOutcome evaluate(
            List<Integer> indices,
            List<Step> steps,
            Function<List<Step>, TrialOutcome> runner,
            Map<List<Integer>, TrialOutcome> cache,
            int[] trials,
            int maxTrials) {
        List<Integer> key = List.copyOf(indices);
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        if (trials[0] >= maxTrials) {
            return null;
        }
        trials[0]++;
        TrialOutcome outcome = runner.apply(materialize(key, steps));
        TrialOutcome safe = outcome == null ? TrialOutcome.passed() : outcome;
        cache.put(key, safe);
        return safe;
    }

    private static List<int[]> removablePairs(List<Integer> current, List<Step> steps) {
        List<int[]> pairs = new ArrayList<>();
        Map<String, Integer> openPressPos = new HashMap<>();
        Map<String, Integer> capturePos = new HashMap<>();
        for (int pos = 0; pos < current.size(); pos++) {
            Step step = steps.get(current.get(pos));
            switch (step.op()) {
                case "ui.press" -> {
                    if (step.get("target") instanceof String t) {
                        openPressPos.put(t, pos);
                    }
                }
                case "ui.release" -> {
                    if (step.get("target") instanceof String t && openPressPos.containsKey(t)) {
                        pairs.add(new int[]{openPressPos.remove(t), pos});
                    }
                }
                case "measure.capture" -> {
                    if (step.get("as") instanceof String name) {
                        capturePos.put(name, pos);
                    }
                }
                case "assert.nonSilent" -> {
                    if (step.get("capture") instanceof String name && capturePos.containsKey(name)) {
                        pairs.add(new int[]{capturePos.get(name), pos});
                    }
                }
                case "assert.changeDb", "assert.unchanged", "assert.gainRamp" -> {
                    for (String k : List.of("from", "to")) {
                        if (step.get(k) instanceof String name && capturePos.containsKey(name)) {
                            pairs.add(new int[]{capturePos.get(name), pos});
                        }
                    }
                }
                default -> {
                }
            }
        }
        return pairs;
    }

    private static List<List<Integer>> splitChunks(List<Integer> list, int n) {
        List<List<Integer>> chunks = new ArrayList<>(n);
        int size = list.size();
        int base = size / n;
        int rem = size % n;
        int offset = 0;
        for (int i = 0; i < n; i++) {
            int len = base + (i < rem ? 1 : 0);
            if (len > 0) {
                chunks.add(List.copyOf(list.subList(offset, offset + len)));
                offset += len;
            }
        }
        return chunks;
    }

    private static List<Integer> complementOf(List<Integer> all, List<Integer> excluded) {
        Set<Integer> drop = new LinkedHashSet<>(excluded);
        List<Integer> out = new ArrayList<>(all.size() - excluded.size());
        for (Integer idx : all) {
            if (!drop.contains(idx)) {
                out.add(idx);
            }
        }
        return out;
    }

    private static List<Integer> withoutPositions(List<Integer> list, Set<Integer> dropPositions) {
        List<Integer> out = new ArrayList<>(list.size() - dropPositions.size());
        for (int i = 0; i < list.size(); i++) {
            if (!dropPositions.contains(i)) {
                out.add(list.get(i));
            }
        }
        return out;
    }

    private static List<Step> materialize(List<Integer> indices, List<Step> steps) {
        List<Step> out = new ArrayList<>(indices.size());
        for (Integer idx : indices) {
            out.add(steps.get(idx));
        }
        return out;
    }
}
