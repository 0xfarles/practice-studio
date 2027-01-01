package com.studio.mixer;

import java.util.Locale;

/**
 * Shared 48 kHz stereo constants and dB/linear conversion utilities for {@code studio-mixer}.
 */
public final class AudioConstants {

    public static final int SAMPLE_RATE = 48_000;
    public static final double SAMPLE_RATE_DOUBLE = 48_000.0;
    public static final int CHANNELS = 2;

    public static final double DEFAULT_TRIM_SMOOTHING_SECONDS = 0.010; // 10 ms = 480 frames @ 48 kHz
    public static final double DEFAULT_GIVE_ME_SPACE_OFFSET_DB = -12.0;
    public static final double DEFAULT_GIVE_ME_SPACE_ATTACK_SECONDS = 0.500; // 500 ms
    public static final double DEFAULT_GIVE_ME_SPACE_RELEASE_SECONDS = 1.000; // 1.0 s

    public static final double MIN_TRIM_DB = -48.0;
    public static final double MAX_TRIM_DB = 12.0;
    public static final double METER_FLOOR_DB = -96.0;
    private static final double METER_FLOOR_LINEAR = Math.pow(10.0, METER_FLOOR_DB / 20.0);

    private AudioConstants() {
    }

    public static double dbToLinear(double db) {
        return Math.pow(10.0, db / 20.0);
    }

    public static double linearToDb(double linear) {
        if (!Double.isFinite(linear) || linear <= METER_FLOOR_LINEAR) {
            return METER_FLOOR_DB;
        }
        return 20.0 * Math.log10(linear);
    }

    public static String formatDb(double db) {
        if (!Double.isFinite(db) || db <= -90.0) {
            return "-∞ dB";
        }
        if (Math.abs(db) < 0.05) {
            return "0.0 dB";
        }
        return String.format(Locale.ROOT, "%+.1f dB", db);
    }

    public static String formatTrimDb(double db) {
        if (Math.abs(db) < 0.05) {
            return "0.0 dB";
        }
        return String.format(Locale.ROOT, "%+.1f dB", db);
    }
}
