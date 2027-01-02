package com.studio.drive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.studio.drive.OperationExecutor.Context;
import com.studio.drive.audio.Capture;
import com.studio.drive.audio.PcmStats;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;
import com.studio.drive.ui.UiDriver;
import com.studio.drive.ui.UiNode;

final class AssertionEvaluator {
    private final EdtExecutor edt;
    private final UiDriver driver;
    private final Redactor redactor;
    private final Supplier<Map<String, Object>> observe;

    AssertionEvaluator(EdtExecutor edt, UiDriver driver, Redactor redactor, Supplier<Map<String, Object>> observe) {
        this.edt = edt;
        this.driver = driver;
        this.redactor = redactor;
        this.observe = observe;
    }

    void observeEffect(Step step, Context ctx, Map<String, Object> entry, Map<String, Object> stages) {
        boolean wait = step.op().equals("await");
        if (!wait && step.expect() == null) {
            stages.put("observed", null);
            return;
        }
        if (!wait) step = new Step(null, "expect", step.expect(), null);
        int timeoutMs = step.has("timeoutMs") ? step.integer("timeoutMs") : 0;
        if (timeoutMs < 0 || timeoutMs > 60_000) {
            throw new DriveException(DriveError.INVALID_VALUE, "'timeoutMs' must be between 0 and 60000");
        }
        Map<String, Object> predicate = new LinkedHashMap<>(step.args());
        predicate.remove("timeoutMs");
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        long started = System.nanoTime();
        Map<String, Object> last;
        while (true) {
            ctx.budget.check(ctx.client);
            last = evaluate(predicate);
            if (Boolean.TRUE.equals(last.get("ok"))) {
                stages.put("observed", true);
                entry.put(wait ? "detail" : "observation", Map.of("waitedMs",
                        (System.nanoTime() - started) / 1_000_000L, "predicate", last));
                return;
            }
            if (System.nanoTime() >= deadline) {
                stages.put("observed", false);
                throw new DriveException(wait ? DriveError.AWAIT_TIMEOUT : DriveError.NOT_OBSERVED,
                        "The condition did not become true within " + timeoutMs + " ms", last);
            }
            try {
                TimeUnit.NANOSECONDS.sleep(Math.min(25_000_000L, Math.max(0, deadline - System.nanoTime())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DriveException(DriveError.INTERNAL_ERROR, "Interrupted while waiting");
            }
        }
    }

    void executeAssert(Step step, Context ctx, Map<String, Object> entry, Map<String, Object> stages) {
        var references = new LinkedHashMap<String, String>();
        for (String key : List.of("from", "to", "capture")) {
            if (step.has(key)) {
                var capture = requireCapture(ctx, step.string(key));
                references.put(key, capture.id());
                if (ctx.report != null && !ctx.report.captures().containsKey(capture.name())) {
                    ctx.report.addCapture(capture);
                }
            }
        }
        if (!references.isEmpty()) entry.put("captureIds", references);
        Map<String, Object> detail;
        boolean ok;
        String message;
        switch (step.op()) {
            case "assert.ui", "assert.state" -> {
                detail = evaluate(step.args());
                ok = Boolean.TRUE.equals(detail.get("ok"));
                message = "Expected " + detail.get("expected") + " but found " + detail.get("actual");
            }
            case "assert.nonSilent" -> {
                Capture capture = requireCapture(ctx, step.string("capture"));
                double floor = step.number("minRmsDb");
                Map<String, Object> perTap = new LinkedHashMap<>();
                List<String> failing = new ArrayList<>();
                for (String tap : step.strings("taps")) {
                    double rmsDb = PcmStats.toDb(PcmStats.rms(requireTap(capture, tap)));
                    perTap.put(tap, PcmStats.round(rmsDb, 3));
                    if (rmsDb <= PcmStats.SILENCE_FLOOR_DB || rmsDb < floor) {
                        failing.add(tap);
                    }
                }
                detail = new LinkedHashMap<>();
                detail.put("rmsDb", perTap);
                detail.put("minRmsDb", floor);
                detail.put("failingTaps", failing);
                ok = failing.isEmpty();
                message = "Taps below " + floor + " dB RMS: " + failing;
            }
            case "assert.gainRamp" -> {
                Capture reference = requireCapture(ctx, step.string("from"));
                Capture actual = requireCapture(ctx, step.string("to"));
                String tap = step.string("tap");
                int ramp = step.integer("rampFrames");
                double start = step.number("startDb");
                double end = step.number("endDb");
                double tolerance = step.number("maxError");
                if (reference.frames() != actual.frames() || reference.sampleRate() != actual.sampleRate()
                        || actual.startFrame() <= reference.startFrame()
                        || (actual.startFrame() - reference.startFrame()) % reference.frames() != 0
                        || ramp > actual.frames()) {
                    throw new DriveException(DriveError.INVALID_VALUE, "Expected complete phase-aligned loop windows");
                }
                float[] baseline = requireTap(reference, tap);
                float[] measured = requireTap(actual, tap);
                // The first sample has taken one step, and sample ramp-1 reaches the endpoint.
                // Evaluate in closed form so the reference shares no implementation with the mixer.
                double worst = 0;
                int index = 0;
                for (int i = 0; i < measured.length; i++) {
                    double progress = Math.min(1.0, (i + 1.0) / ramp);
                    double db = start + (end - start) * progress;
                    double expected = baseline[i] * Math.pow(10.0, db / 20.0);
                    double error = Math.abs(measured[i] - expected);
                    if (error > worst) {
                        worst = error;
                        index = i;
                    }
                }
                boolean audible = PcmStats.rms(baseline) > 0;
                detail = Map.of("tap", tap, "rampFrames", ramp, "startDb", start, "endDb", end,
                        "maxError", tolerance, "maxAbsoluteError", worst, "worstFrame", actual.startFrame() + index,
                        "audibleReference", audible);
                ok = audible && worst <= tolerance;
                message = audible ? "Gain mismatch on " + tap + " at sample " + index + " (error " + worst + ")"
                        : "Silent gain reference on " + tap;
            }
            case "assert.changeDb" -> {
                Capture from = requireCapture(ctx, step.string("from"));
                Capture to = requireCapture(ctx, step.string("to"));
                String tap = step.string("tap");
                double expect = step.number("expectDb");
                double tolerance = step.number("toleranceDb");
                double measured = PcmStats.changeDb(requireTap(from, tap), requireTap(to, tap));
                detail = new LinkedHashMap<>();
                detail.put("tap", tap);
                detail.put("expectDb", expect);
                detail.put("toleranceDb", tolerance);
                detail.put("measuredDb", Double.isNaN(measured) ? null : PcmStats.round(measured, 4));
                ok = !Double.isNaN(measured) && Math.abs(measured - expect) <= tolerance;
                message = Double.isNaN(measured)
                        ? "The reference capture is silent on " + tap
                        : "Expected a change of " + expect + " dB on " + tap + " but measured "
                                + PcmStats.round(measured, 2) + " dB";
            }
            case "assert.unchanged" -> {
                Capture from = requireCapture(ctx, step.string("from"));
                Capture to = requireCapture(ctx, step.string("to"));
                boolean bitExact = step.has("match");
                Double maxResidual = bitExact ? null : step.number("maxResidualDb");
                Map<String, Object> perTap = new LinkedHashMap<>();
                List<String> failing = new ArrayList<>();
                for (String tap : step.strings("taps")) {
                    float[] a = requireTap(from, tap);
                    float[] b = requireTap(to, tap);
                    Map<String, Object> t = new LinkedHashMap<>();
                    boolean same = PcmStats.bitExact(a, b);
                    double residual = PcmStats.residualDb(a, b);
                    double change = PcmStats.changeDb(a, b);
                    t.put("bitExact", same);
                    t.put("residualDb", Double.isNaN(residual) ? null : PcmStats.round(residual, 2));
                    t.put("changeDb", Double.isNaN(change) ? null : PcmStats.round(change, 4));
                    boolean tapOk = bitExact ? same : same || (!Double.isNaN(residual) && residual <= maxResidual);
                    t.put("ok", tapOk);
                    perTap.put(tap, t);
                    if (!tapOk) {
                        failing.add(tap);
                    }
                }
                detail = new LinkedHashMap<>();
                detail.put("match", bitExact ? "bitExact" : "maxResidualDb " + maxResidual);
                detail.put("taps", perTap);
                detail.put("failingTaps", failing);
                ok = failing.isEmpty();
                message = "Taps that changed: " + failing;
            }
            default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown assertion " + step.op());
        }
        entry.put("detail", detail);
        if (!ok) {
            throw new DriveException(DriveError.ASSERTION_FAILED, message, detail);
        }
        stages.put("verified", true);
    }

    // ------------------------------------------------------------------ predicates and state

    /** Evaluates a control or state predicate. Returns ok, expected and actual. */
    private Map<String, Object> evaluate(Map<String, Object> predicate) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (predicate.get("target") instanceof String target) {
            UiNode node = edt.call("inspect " + target, () -> driver.describe(target));
            Map<String, Object> expected = new LinkedHashMap<>();
            Map<String, Object> actual = new LinkedHashMap<>();
            boolean ok = true;
            if (predicate.containsKey("text")) {
                expected.put("text", predicate.get("text"));
                actual.put("text", redactor.redact(node.text()));
                ok &= valuesEqual(predicate.get("text"), node.text());
            }
            if (predicate.containsKey("value")) {
                expected.put("value", predicate.get("value"));
                actual.put("value", node.value());
                ok &= valuesEqual(predicate.get("value"), node.value());
            }
            if (predicate.containsKey("enabled")) {
                expected.put("enabled", predicate.get("enabled"));
                actual.put("enabled", node.enabled());
                ok &= valuesEqual(predicate.get("enabled"), node.enabled());
            }
            out.put("ok", ok);
            out.put("target", target);
            out.put("expected", expected);
            out.put("actual", actual);
            return out;
        }
        String path = String.valueOf(predicate.get("path"));
        Map<String, Object> state = observe.get();
        Object actual = state.get(path);
        out.put("ok", state.containsKey(path) && valuesEqual(predicate.get("equals"), actual));
        out.put("path", path);
        out.put("expected", predicate.get("equals"));
        out.put("actual", state.containsKey(path) ? actual : "(no such state path)");
        return out;
    }

    static boolean valuesEqual(Object expected, Object actual) {
        if (expected instanceof Number a && actual instanceof Number b) {
            return Math.abs(a.doubleValue() - b.doubleValue()) <= 1e-9;
        }
        if (expected instanceof List<?> a && actual instanceof List<?> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!valuesEqual(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return Objects.equals(expected, actual);
    }

    private Capture requireCapture(Context ctx, String name) {
        Capture capture = ctx.captures.get(name);
        if (capture == null) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "No capture named '" + name + "' has been taken",
                    Map.of("captures", List.copyOf(ctx.captures.keySet())));
        }
        return capture;
    }

    private float[] requireTap(Capture capture, String tap) {
        float[] samples = capture.tap(tap);
        if (samples == null) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "Capture has no tap '" + tap + "'",
                    Map.of("taps", List.copyOf(capture.taps().keySet())));
        }
        return samples;
    }
}
