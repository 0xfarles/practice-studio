package com.studio.drive.scenario;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * A typed scenario parameter: {@code number}, {@code integer}, {@code choice} or {@code boolean}.
 *
 * <p>Supplied values are checked against the declaration before anything runs.
 */
public record ParamDecl(String name, String type, Double min, Double max, Double step, String unit,
                        List<String> choices, Object defaultValue) {

    public static final List<String> TYPES = List.of("number", "integer", "choice", "boolean");

    /** Converts and validates a supplied value (typed, or a string from a command line). */
    public Object resolve(Object supplied) {
        Object raw = supplied == null ? defaultValue : supplied;
        if (raw == null) {
            throw invalid("has no value and no default");
        }
        return switch (type) {
            case "number" -> checkRange(toDouble(raw));
            case "integer" -> {
                double d = checkRange(toDouble(raw));
                if (d != Math.rint(d)) {
                    throw invalid("must be a whole number, got " + raw);
                }
                yield (long) d;
            }
            case "boolean" -> {
                if (raw instanceof Boolean b) {
                    yield b;
                }
                String s = String.valueOf(raw);
                if (s.equals("true") || s.equals("false")) {
                    yield Boolean.parseBoolean(s);
                }
                throw invalid("must be true or false, got " + raw);
            }
            case "choice" -> {
                String s = String.valueOf(raw);
                if (choices == null || !choices.contains(s)) {
                    throw invalid("must be one of " + choices + ", got " + raw);
                }
                yield s;
            }
            default -> throw invalid("has unknown type " + type);
        };
    }

    private double toDouble(Object raw) {
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw invalid("must be a number, got " + raw);
        }
    }

    private double checkRange(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw invalid("must be a finite number");
        }
        if (min != null && value < min - 1e-9) {
            throw invalid("must be at least " + min + ", got " + value);
        }
        if (max != null && value > max + 1e-9) {
            throw invalid("must be at most " + max + ", got " + value);
        }
        if (step != null && step > 0) {
            double origin = min != null ? min : 0.0;
            double steps = (value - origin) / step;
            if (Math.abs(steps - Math.rint(steps)) > 1e-6) {
                throw invalid("must be a multiple of " + step + " from " + origin + ", got " + value);
            }
        }
        return value;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", type);
        if (unit != null) {
            map.put("unit", unit);
        }
        if (min != null) {
            map.put("min", min);
        }
        if (max != null) {
            map.put("max", max);
        }
        if (step != null) {
            map.put("step", step);
        }
        if (choices != null) {
            map.put("choices", choices);
        }
        if (defaultValue != null) {
            map.put("default", defaultValue);
        }
        return map;
    }

    private DriveException invalid(String message) {
        return new DriveException(DriveError.INVALID_PARAMETER, "Parameter '" + name + "' " + message,
                Map.of("parameter", name));
    }
}
