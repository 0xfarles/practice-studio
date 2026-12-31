package com.studio.fm9.gain;

import java.util.Locale;

/**
 * Pure DSP math &amp; formatting helpers for Fractal FM9 live hardware telemetry
 * ({@code 0x01 0x10} passive meter floats and {@code 0x01 0x37} CPU %).
 */
public final class Fm9GainMeterMath {

    /**
     * Digital reference level corresponding to {@code 0.0 dB} on Fractal's Preset Leveling
     * VU meter ({@code -20 .. +10 dB} scale with {@code 0 dB} red line = {@code -12 dBFS}
     * nominal operating level, leaving 12 dB of digital peak headroom before clipping).
     */
    public static final double DEFAULT_VU_ZERO_REF_DBFS = -12.0;

    /** Minimum displayed dBFS floor for silent / denormal readings. */
    public static final double FLOOR_DBFS = -120.0;

    /** Output digital clip warning threshold in dBFS (matches -0.5 dBFS near full scale). */
    public static final double OUTPUT_CLIP_DBFS = -0.5;

    /** Fractal Preset Leveling VU bar display range in dB relative to the 0 dB red line. */
    public static final double VU_MIN_DB = -20.0;
    public static final double VU_MAX_DB = 10.0;

    private Fm9GainMeterMath() {
    }

    /** Converts a positive linear amplitude float from FM9 telemetry into dBFS (floored at {@link #FLOOR_DBFS}). */
    public static double linearToDbfs(double linear) {
        if (!Double.isFinite(linear) || linear <= 1e-6) {
            return FLOOR_DBFS;
        }
        double db = 20.0 * Math.log10(linear);
        return Math.max(FLOOR_DBFS, db);
    }

    /** Converts a dBFS level into linear amplitude. */
    public static double dbfsToLinear(double dbfs) {
        if (!Double.isFinite(dbfs) || dbfs <= FLOOR_DBFS) {
            return 0.0;
        }
        return Math.pow(10.0, dbfs / 20.0);
    }

    /** Converts dBFS to Fractal's Preset Leveling VU scale ({@code 0.0 dB} = red line). */
    public static double dbfsToFractalVuDb(double dbfs) {
        return dbfsToFractalVuDb(dbfs, DEFAULT_VU_ZERO_REF_DBFS);
    }

    /** Converts dBFS to Fractal VU scale using a custom reference offset. */
    public static double dbfsToFractalVuDb(double dbfs, double vuZeroRefDbfs) {
        if (!Double.isFinite(dbfs) || dbfs <= FLOOR_DBFS) {
            return VU_MIN_DB - 20.0;
        }
        return dbfs - vuZeroRefDbfs;
    }

    /** Computes stereo max dBFS from Left/Right linear readings (tolerating one NaN side). */
    public static double stereoMaxDbfs(double leftLinear, double rightLinear) {
        boolean hasL = Double.isFinite(leftLinear);
        boolean hasR = Double.isFinite(rightLinear);
        if (!hasL && !hasR) {
            return FLOOR_DBFS;
        }
        double peak = Math.max(hasL ? leftLinear : 0.0, hasR ? rightLinear : 0.0);
        return linearToDbfs(peak);
    }

    /** True when either L or R output linear amplitude is within 0.5 dB of digital full scale. */
    public static boolean isOutputClipping(double leftLinear, double rightLinear) {
        return stereoMaxDbfs(leftLinear, rightLinear) >= OUTPUT_CLIP_DBFS;
    }

    /** Converts {@code DISTORT_VCCMON} ({@code 1.0} = no sag) into B+ power-supply sag percentage. */
    public static double ampSagPercent(double vccMon) {
        if (!Double.isFinite(vccMon)) {
            return 0.0;
        }
        return Math.clamp((1.0 - vccMon) * 100.0, 0.0, 50.0);
    }

    /**
     * Converts {@code DISTORT_GAINMON} / {@code DISTORT_INDYNMON} ({@code 1.0} = 0 dB gain reduction)
     * into attenuation in dB ({@code <= 0.0 dB}).
     */
    public static double ampGainReductionDb(double monitorNormalized) {
        if (!Double.isFinite(monitorNormalized) || monitorNormalized >= 0.999) {
            return 0.0;
        }
        return Math.max(-40.0, 20.0 * Math.log10(Math.max(1e-4, monitorNormalized)));
    }

    /** Normalizes a Fractal VU dB value ({@code -20 .. +10 dB}) onto {@code [0.0 .. 1.0]} for bar painting. */
    public static double vuNormalizedPosition(double vuDb) {
        if (!Double.isFinite(vuDb)) {
            return 0.0;
        }
        return Math.clamp((vuDb - VU_MIN_DB) / (VU_MAX_DB - VU_MIN_DB), 0.0, 1.0);
    }

    /** Normalizes an input dBFS value ({@code -80 .. 0 dBFS}) onto {@code [0.0 .. 1.0]} for bar painting. */
    public static double inputDbfsNormalizedPosition(double dbfs) {
        if (!Double.isFinite(dbfs)) {
            return 0.0;
        }
        return Math.clamp((dbfs - (-80.0)) / 80.0, 0.0, 1.0);
    }

    public static String formatSignedDb(double db) {
        if (!Double.isFinite(db) || db <= FLOOR_DBFS + 1.0) {
            return "-∞ dB";
        }
        return String.format(Locale.ROOT, "%+.1f dB", db);
    }

    public static String formatDbfs(double dbfs) {
        if (!Double.isFinite(dbfs) || dbfs <= FLOOR_DBFS + 1.0) {
            return "-∞ dBFS";
        }
        return String.format(Locale.ROOT, "%.1f dBFS", dbfs);
    }

    /** Rounds a dB value cleanly to the nearest 0.1 dB (or 0.5 dB when {@code step = 0.5}). */
    public static double roundStep(double value, double step) {
        if (!Double.isFinite(value) || step <= 0.0) {
            return value;
        }
        return Math.round(value / step) * step;
    }
}
