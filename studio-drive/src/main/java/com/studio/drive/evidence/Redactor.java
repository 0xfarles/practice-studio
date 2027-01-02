package com.studio.drive.evidence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps personal paths and oversized text out of results, journals and evidence.
 *
 * <p>The user's home directory is rewritten to {@code ~}, and long strings are cut short.
 */
public final class Redactor {

    public static final int MAX_TEXT = 240;

    private final String home;

    public Redactor() {
        this(System.getProperty("user.home", ""));
    }

    public Redactor(String home) {
        this.home = home == null ? "" : home.strip();
    }

    public String redact(String text) {
        if (text == null) {
            return null;
        }
        String out = stripSensitive(text);
        if (out.length() > MAX_TEXT) {
            out = out.substring(0, MAX_TEXT) + "…";
        }
        return out;
    }

    /** Returns true when {@code text} contains a home path or credential pattern that must not leak. */
    public boolean containsSensitive(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return !stripSensitive(text).equals(text);
    }

    private String stripSensitive(String text) {
        String out = text;
        if (home.length() > 1) {
            out = out.replace(home, "~");
        }
        return out.replaceAll("/(?:Users|home)/[^/\\s]+", "~")
                .replaceAll("(?i)bearer\\s+[^\\s]+", "[redacted]")
                .replaceAll("(?i)(password|token|api[_-]?key)\\s*[=:]\\s*[^\\s]+", "[redacted]");
    }

    /** Returns a deep copy with every string value redacted. Credential fields are suppressed. */
    public Map<String, Object> redact(Map<String, ?> map) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : map.entrySet()) {
            String key = e.getKey();
            out.put(redact(key), key.matches("(?i)(password|token|authorization|api[_-]?key|secret)")
                    ? "[redacted]" : redactValue(e.getValue()));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private Object redactValue(Object value) {
        if (value instanceof String s) {
            return redact(s);
        }
        if (value instanceof Map<?, ?> m) {
            return redact((Map<String, ?>) m);
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(redactValue(item));
            }
            return out;
        }
        return value;
    }
}
