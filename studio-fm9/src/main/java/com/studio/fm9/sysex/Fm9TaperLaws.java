package com.studio.fm9.sysex;

import java.util.Locale;

import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;

/**
 * Hardware-verified FW 13.00 parameter taper &amp; wire-encoding laws
 * mapping between human display units, normalized {@code [0.0..1.0]} floats,
 * and {@code 0x1F} bulk-dump {@code uint16} ({@code 0..65534}) wire words.
 */
public final class Fm9TaperLaws {

    public static final int MAX_WIRE16 = 65534;

    private Fm9TaperLaws() {
    }

    /**
     * Returns true when the parameter's {@code 0x1F} bulk-dump {@code wire16} slot holds
     * a direct integer ordinal rather than a {@code [0..65534]} normalized float.
     */
    public static boolean isDiscreteWireOrdinal(ParamSpec param) {
        if (param == null) {
            return false;
        }
        if (param.isEnum() || param.isNumericEnum()) {
            return true;
        }
        // Kind 32 (0x20: CABINET_TYPE1/2 0..1023) and kind 240 (0xF0: integer slots) store raw ints
        return param.kind() == 32 || param.kind() == 240;
    }

    public static double effectiveScale(ParamSpec param) {
        double s = param.scale();
        return (s == 0.0 || !Double.isFinite(s)) ? 1.0 : s;
    }

    /** Converts a display-space continuous value into a clamped {@code [0.0..1.0]} wire float. */
    public static double displayToNormalized(ParamSpec param, double displayValue) {
        double scale = effectiveScale(param);
        double unscaled = displayValue / scale;
        double rMin = param.rawMin();
        double rMax = param.rawMax();
        if (rMax <= rMin) {
            return 0.0;
        }
        if (param.isLogTaper()) {
            double clamped = Math.clamp(unscaled, rMin, rMax);
            double norm = Math.log(clamped / rMin) / Math.log(rMax / rMin);
            return clamp01(norm);
        }
        double norm = (unscaled - rMin) / (rMax - rMin);
        return clamp01(norm);
    }

    /** Converts a {@code [0.0..1.0]} normalized wire float into display units. */
    public static double normalizedToDisplay(ParamSpec param, double norm0To1) {
        double w = clamp01(norm0To1);
        double scale = effectiveScale(param);
        double rMin = param.rawMin();
        double rMax = param.rawMax();
        if (param.isLogTaper()) {
            return rMin * Math.pow(rMax / rMin, w) * scale;
        }
        return (rMin + w * (rMax - rMin)) * scale;
    }

    /**
     * Returns the lowest legal {@code 0x1F} {@code wire16} ordinal for an enum parameter.
     * Most FM9 enums are 0-based ({@code 0..N-1}), but 8 FW 13.00 enums (including
     * {@code PITCH_TRACKMODE [1..2]}, {@code PITCH_TEMPO [1..78]}, {@code DELAY_SVFTYPE [1..3]},
     * and {@code *_QUANTIZE [1..32]}) are 1-based on hardware ({@code min=1, max=N}).
     */
    public static int enumMinWireOrdinal(ParamSpec param) {
        if (param == null || !param.isEnum()) {
            return 0;
        }
        int minI = (int) Math.round(param.min());
        int maxI = (int) Math.round(param.max());
        if (minI > 0 && (maxI - minI + 1) == param.options().size()) {
            return minI;
        }
        return 0;
    }

    /** Maps a 0-based catalog option index to its exact {@code 0x1F} {@code wire16} value. */
    public static int enumOptionIndexToWire16(ParamSpec param, int optionIndex) {
        int maxIdx = Math.max(0, param.options().size() - 1);
        return enumMinWireOrdinal(param) + Math.clamp(optionIndex, 0, maxIdx);
    }

    /** Maps a {@code 0x1F} {@code wire16} enum value to its 0-based catalog option index. */
    public static int wire16ToEnumOptionIndex(ParamSpec param, int wire16) {
        int base = enumMinWireOrdinal(param);
        int maxIdx = Math.max(0, param.options().size() - 1);
        return Math.clamp(wire16 - base, 0, maxIdx);
    }

    /** Converts a {@code numeric_enum} display value into normalized {@code [0.0..1.0]} for {@code 0x01 0x52}. */
    public static double numericEnumToNormalized(ParamSpec param, double displayValue) {
        double span = param.max() - param.min();
        if (span <= 0.0) {
            return 0.0;
        }
        double clamped = Math.clamp(Math.round(displayValue), param.min(), param.max());
        return clamp01((clamped - param.min()) / span);
    }

    /** Converts a display-space value (or 0-based enum option index) into its {@code 0x1F} {@code wire16} word. */
    public static int displayToWire16(ParamSpec param, double displayValue) {
        if (param.isEnum()) {
            return enumOptionIndexToWire16(param, (int) Math.round(displayValue));
        }
        if (param.isNumericEnum()) {
            int minI = (int) Math.round(param.min());
            int maxI = (int) Math.round(param.max());
            int clamped = Math.clamp((int) Math.round(displayValue), minI, maxI);
            return clamped - minI;
        }
        if (isDiscreteWireOrdinal(param)) {
            int minI = (int) Math.round(param.min());
            int maxI = (int) Math.round(param.max());
            return Math.clamp((int) Math.round(displayValue), minI, maxI);
        }
        double norm = displayToNormalized(param, displayValue);
        return (int) Math.round(norm * MAX_WIRE16);
    }

    /** Decodes a {@code 0x1F} {@code wire16} word back into a numeric display value or 0-based enum option index. */
    public static double wire16ToDisplay(ParamSpec param, int wire16) {
        if (param.isEnum()) {
            int base = enumMinWireOrdinal(param);
            if (param.options().size() > 1 && wire16 > base + param.options().size() && wire16 <= MAX_WIRE16) {
                // Defensive fallback if an enum is ever encountered in normalized form
                return Math.round((wire16 / (double) MAX_WIRE16) * (param.options().size() - 1));
            }
            return wire16ToEnumOptionIndex(param, wire16);
        }
        if (param.isNumericEnum()) {
            int minI = (int) Math.round(param.min());
            int maxI = (int) Math.round(param.max());
            int span = Math.max(0, maxI - minI);
            if (wire16 > span && span > 0 && wire16 <= MAX_WIRE16) {
                return minI + Math.round((wire16 / (double) MAX_WIRE16) * span);
            }
            return Math.clamp(minI + wire16, minI, maxI);
        }
        if (isDiscreteWireOrdinal(param)) {
            return wire16;
        }
        double norm = clamp01(wire16 / (double) MAX_WIRE16);
        return normalizedToDisplay(param, norm);
    }

    /** Formats a {@code wire16} word into a clean human-readable display string. */
    public static String formatWire16(ParamSpec param, int wire16) {
        if (param.isEnum()) {
            int ord = (int) Math.round(wire16ToDisplay(param, wire16));
            String opt = param.optionAt(ord);
            return opt.isEmpty() ? Integer.toString(ord) : opt;
        }
        double val = wire16ToDisplay(param, wire16);
        if (param.isNumericEnum() || isDiscreteWireOrdinal(param)) {
            return Long.toString(Math.round(val));
        }
        String num;
        double abs = Math.abs(val);
        if (abs >= 1000.0) {
            num = String.format(Locale.ROOT, "%.0f", val);
        } else if (abs >= 100.0) {
            num = String.format(Locale.ROOT, "%.1f", val);
        } else {
            num = String.format(Locale.ROOT, "%.2f", val);
        }
        return param.unit().isBlank() ? num : (num + " " + param.unit());
    }

    /**
     * Computes readback verification tolerance in display units:
     * {@code max(2 * quantum, max(|target| * 0.02, 0.02))}.
     */
    public static double verificationTolerance(ParamSpec param, double targetDisplay) {
        double quantum = Math.abs(param.step());
        if (quantum <= 0.0) {
            double span = Math.abs(param.max() - param.min());
            quantum = span / MAX_WIRE16;
        }
        return Math.max(2.0 * quantum, Math.max(Math.abs(targetDisplay) * 0.02, 0.02));
    }

    private static double clamp01(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        return Math.clamp(v, 0.0, 1.0);
    }
}
