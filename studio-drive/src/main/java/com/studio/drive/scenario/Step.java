package com.studio.drive.scenario;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.studio.drive.Snapshots;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * One operation of a scenario, fixture or sequence: an operation name plus plain-data arguments.
 *
 * <p>{@code expect} is an optional predicate checked right after a UI action is dispatched.
 * It is what allows a step to report that its effect was observed.
 */
public record Step(String id, String op, Map<String, Object> args, Map<String, Object> expect) {

    public Step {
        args = args == null ? Map.of() : Snapshots.copy(args);
        expect = expect == null ? null : Snapshots.copy(expect);
    }

    public Map<String, Object> command() {
        var command = new LinkedHashMap<String, Object>();
        if (id != null) command.put("id", id);
        command.put("op", op);
        command.putAll(args);
        if (expect != null) command.put("expect", expect);
        return Snapshots.copy(command);
    }

    public static Step of(String op, Map<String, Object> args) {
        return new Step(null, op, args, null);
    }

    public boolean has(String key) {
        return args.containsKey(key);
    }

    public Object get(String key) {
        return args.get(key);
    }

    public String string(String key) {
        Object v = args.get(key);
        if (v instanceof String s && !s.isBlank()) {
            return s;
        }
        throw invalid("'" + key + "' must be a non-empty string");
    }

    public double number(String key) {
        Object v = args.get(key);
        if (v instanceof Number n && Double.isFinite(n.doubleValue())) {
            return n.doubleValue();
        }
        throw invalid("'" + key + "' must be a number");
    }

    public int integer(String key) {
        Object v = args.get(key);
        if (v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())
                && Math.abs(n.doubleValue()) <= Integer.MAX_VALUE) {
            return n.intValue();
        }
        throw invalid("'" + key + "' must be a whole number");
    }

    public List<String> strings(String key) {
        Object v = args.get(key);
        if (v instanceof List<?> list && !list.isEmpty() && list.stream().allMatch(String.class::isInstance)) {
            return list.stream().map(String.class::cast).toList();
        }
        throw invalid("'" + key + "' must be a non-empty list of strings");
    }

    /** Returns a copy with every parameter reference replaced by its resolved value. */
    public Step resolve(Map<String, Object> params) {
        return new Step(id, op, resolveMap(args, params), expect == null ? null : resolveMap(expect, params));
    }

    private Map<String, Object> resolveMap(Map<String, Object> in, Map<String, Object> params) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : in.entrySet()) {
            Object v = e.getValue();
            if (v instanceof ParamRef ref) {
                if (!params.containsKey(ref.name())) {
                    throw new DriveException(DriveError.INVALID_PARAMETER,
                            "No value for parameter '" + ref.name() + "'", Map.of("parameter", ref.name()));
                }
                v = params.get(ref.name());
            }
            out.put(e.getKey(), v);
        }
        return out;
    }

    DriveException invalid(String message) {
        return new DriveException(DriveError.INVALID_SCENARIO,
                "Step " + (id == null ? "" : "'" + id + "' ") + "(" + op + "): " + message);
    }
}
