package com.studio.drive;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable copies of the nullable JSON objects used by commands, reports and events. */
public final class Snapshots {
    private Snapshots() {}

    public static Map<String, Object> copy(Map<String, ?> source) {
        if (source == null) return null;
        var result = new LinkedHashMap<String, Object>();
        source.forEach((key, value) -> result.put(key, freeze(value)));
        return Collections.unmodifiableMap(result);
    }

    @SuppressWarnings("unchecked")
    private static Object freeze(Object value) {
        if (value instanceof Map<?, ?> map) return copy((Map<String, ?>) map);
        if (value instanceof List<?> list) return list.stream().map(Snapshots::freeze).toList();
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof com.studio.drive.scenario.ParamRef) return value;
        throw new IllegalArgumentException("Expected JSON data");
    }
}
