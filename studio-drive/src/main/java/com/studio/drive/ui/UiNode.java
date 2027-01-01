package com.studio.drive.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compact description of one tagged control, including typed value metadata.
 *
 * <p>{@code value} is a stable key or a number in real units, never display text:
 * a combo reports the selected item's key, a slider its value times the declared scale.
 */
public record UiNode(
        String id,
        String role,
        String text,
        Object value,
        List<String> choices,
        Double min,
        Double max,
        Double step,
        String unit,
        boolean enabled,
        boolean visible,
        int matches
) {
    /** Returns the node as an ordered map with absent fields left out. */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("role", role);
        if (text != null) {
            map.put("text", text);
        }
        if (value != null) {
            map.put("value", value);
        }
        if (choices != null) {
            map.put("choices", choices);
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
        if (unit != null) {
            map.put("unit", unit);
        }
        map.put("enabled", enabled);
        map.put("visible", visible);
        if (matches > 1) {
            map.put("ambiguous", matches);
        }
        return map;
    }
}
