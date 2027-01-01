package com.studio.mixer;

import java.io.IOException;

public final class WavLoadException extends IOException {

    public enum Reason {
        FILE_NOT_FOUND,
        UNREADABLE_FILE,
        NOT_RIFF_WAVE,
        MISSING_FORMAT_CHUNK,
        MISSING_DATA_CHUNK,
        UNSUPPORTED_ENCODING,
        UNSUPPORTED_SAMPLE_RATE,
        UNSUPPORTED_CHANNEL_COUNT,
        EMPTY_AUDIO,
        CORRUPT_DATA_CHUNK
    }

    private final Reason reason;

    public WavLoadException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public WavLoadException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
