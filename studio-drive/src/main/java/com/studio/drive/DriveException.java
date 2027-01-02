package com.studio.drive;

import java.util.LinkedHashMap;
import java.util.Map;

/** A Drive operation that was refused or failed, with a stable code and structured details. */
public final class DriveException extends RuntimeException {

    private final DriveError error;
    private final Map<String, Object> details;

    public DriveException(DriveError error, String message) {
        this(error, message, Map.of());
    }

    public DriveException(DriveError error, String message, Map<String, ?> details) {
        super(message);
        this.error = error;
        this.details = new LinkedHashMap<>(details);
    }

    public DriveError error() {
        return error;
    }

    public Map<String, Object> details() {
        return details;
    }

    /** Returns the error in the shape used by results and journals. */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("code", error.code());
        map.put("message", getMessage());
        map.putAll(details);
        return map;
    }
}
