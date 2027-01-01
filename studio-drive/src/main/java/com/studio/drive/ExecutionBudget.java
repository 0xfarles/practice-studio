package com.studio.drive;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import com.studio.drive.audio.Capture;
import com.studio.drive.scenario.ScenarioOps;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;
import com.studio.drive.ui.UiDriver;

/** Validates the resolved request as a whole before the first mutation. */
final class ExecutionBudget {
    static final long MAX_BYTES = 32L << 20;
    final long deadline;
    private final Set<String> names = new HashSet<>();
    private final Set<String> ids = new HashSet<>();
    private int operations;
    private long frames;
    private long bytes;

    ExecutionBudget(long timeoutMs, Map<String, Capture> existing) {
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        names.addAll(existing.keySet());
        bytes = existing.values().stream().mapToLong(Capture::bytes).sum();
    }

    long captureBytes() { return bytes; }

    void check(ClientContext client) {
        if (client.disconnected || Thread.currentThread().isInterrupted()) {
            throw new DriveException(DriveError.CANCELLED, "Operation cancelled");
        }
        if (System.nanoTime() >= deadline) {
            throw new DriveException(DriveError.DEADLINE, "Execution deadline exceeded");
        }
    }

    void validate(Step step, ScenarioOps.Block block, EdtExecutor edt, UiDriver driver, int channels) {
        ScenarioOps.validate(step, block);
        if (block == ScenarioOps.Block.SETUP && operations > 0) throw limit("Only one fixture per run");
        if (++operations > 128) throw limit("Too many operations");
        if (step.id() != null && !ids.add(step.id())) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "Duplicate step id");
        }
        if (step.expect() != null) validatePredicate(new Step(null, "expect", step.expect(), null));
        if (step.has("target")) step.string("target");
        if (step.has("holdMs") && block != ScenarioOps.Block.INTERACTIVE) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "Leases are interactive only");
        }
        switch (step.op()) {
            case "ui.set", "ui.select" -> edt.call("validate " + step.op(), () -> {
                if (step.op().equals("ui.set")) driver.validateSet(step.string("target"), step.number("value"));
                else driver.validateSelect(step.string("target"), step.string("option"));
                return null;
            });
            case "setup.fixture" -> step.string("name");
            case "measure.capture", "audio.advance" -> {
                int count = step.integer("frames");
                if (count < 1 || count > DriveEngine.MAX_ADVANCE_FRAMES) throw invalid("Invalid frame count");
                frames += count;
                if (frames > DriveEngine.MAX_ADVANCE_FRAMES) throw limit("Aggregate audio exceeds 30 seconds");
                if (channels == 0) throw new DriveException(DriveError.NO_AUDIO_PROBE, "No audio probe");
                if (step.op().equals("measure.capture")) {
                    String name = step.string("as");
                    if (!ScenarioParser.isValidName(name) || !names.add(name)) throw invalid("Invalid or reused capture name");
                    bytes += (long) count * channels * Float.BYTES;
                    if (names.size() > 16 || bytes > MAX_BYTES) throw limit("Capture storage exhausted");
                }
            }
            case "assert.ui", "assert.state", "await" -> validatePredicate(step);
            case "assert.gainRamp", "assert.changeDb", "assert.unchanged", "assert.nonSilent" -> {
                for (String key : new String[]{"capture", "from", "to"}) {
                    if (step.has(key) && !names.contains(step.string(key))) {
                        throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown capture " + step.string(key));
                    }
                }
                if (step.has("taps")) step.strings("taps");
                if (step.has("tap")) step.string("tap");
                for (String key : new String[]{"minRmsDb", "expectDb", "maxResidualDb", "toleranceDb"}) {
                    if (step.has(key)) step.number(key);
                }
                if (step.op().equals("assert.gainRamp")) {
                    int ramp = step.integer("rampFrames");
                    if (ramp < 1 || ramp > DriveEngine.MAX_ADVANCE_FRAMES || Math.abs(step.number("startDb")) > 200
                            || Math.abs(step.number("endDb")) > 200 || step.number("maxError") < 0) {
                        throw invalid("Invalid gain trajectory");
                    }
                }
                if (step.has("toleranceDb") && step.number("toleranceDb") < 0) throw invalid("Negative tolerance");
            }
            default -> { }
        }
    }

    private void validatePredicate(Step predicate) {
        for (String key : new String[]{"target", "path"}) {
            if (predicate.has(key)) predicate.string(key);
        }
        if (predicate.has("text") && !(predicate.get("text") instanceof String)) throw invalid("Expected text");
        if (predicate.has("enabled") && !(predicate.get("enabled") instanceof Boolean)) throw invalid("Expected boolean");
        if (predicate.has("timeoutMs")) {
            int ms = predicate.integer("timeoutMs");
            if (ms < 0 || ms > 60000) throw invalid("Invalid timeoutMs");
        }
    }

    private static DriveException invalid(String reason) {
        return new DriveException(DriveError.INVALID_VALUE, reason);
    }

    private static DriveException limit(String reason) {
        return new DriveException(DriveError.NOT_PERMITTED, reason);
    }
}
