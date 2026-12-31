package com.studio.fm9.gain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;

/**
 * Pure statistical calculator for live {@code INPUT 1} pickup noise-floor measurement and
 * optimal {@code INPUT_THRESH} noise-gate calibration.
 */
public final class Fm9NoiseGateCalibrator {

    public static final int MIN_SAMPLES = 6;
    /** Headroom margin placed above the measured 95th-percentile idle pickup hum floor. */
    public static final double GATE_MARGIN_DB = 5.0;
    /** Reject measurement if peak exceeds -35 dBFS (user accidentally strummed). */
    public static final double MAX_ALLOWED_IDLE_PEAK_DBFS = -35.0;
    /** Reject measurement if spread (p95 - p50) exceeds 12 dB (unstable/non-idle signal). */
    public static final double MAX_ALLOWED_SPREAD_DB = 12.0;

    public record GateRecommendation(
            boolean ok,
            String errorMessage,
            int sampleCount,
            double medianFloorDbfs,
            double p95FloorDbfs,
            double currentThresholdDb,
            double recommendedThresholdDb,
            double deltaDb,
            boolean alreadyOptimal,
            String explanation
    ) {
        public static GateRecommendation failure(String message, int count) {
            return new GateRecommendation(false, message == null ? "Calibration failed" : message,
                    count, Double.NaN, Double.NaN, Double.NaN, Double.NaN, 0.0, false, "");
        }
    }

    private Fm9NoiseGateCalibrator() {
    }

    public static GateRecommendation calibrate(List<Double> in1DbfsSamples, FullRigSnapshot rig) {
        if (rig == null || !rig.connected()) {
            return GateRecommendation.failure("FM9 is disconnected.", 0);
        }
        RigBlockSnapshot in1 = rig.blocks().stream()
                .filter(b -> "INPUT".equals(b.family()) && b.instance() == 1)
                .findFirst().orElse(null);
        if (in1 == null) {
            return GateRecommendation.failure("INPUT 1 block not present on grid.", 0);
        }
        DecodedParamValue curParam = in1.params().get("INPUT_THRESH");
        if (curParam == null) {
            return GateRecommendation.failure("INPUT_THRESH unavailable on INPUT 1.", 0);
        }

        List<Double> valid = new ArrayList<>();
        if (in1DbfsSamples != null) {
            for (Double d : in1DbfsSamples) {
                if (d != null && Double.isFinite(d)) {
                    valid.add(d);
                }
            }
        }
        if (valid.size() < MIN_SAMPLES) {
            return GateRecommendation.failure(
                    "Not enough Input 1 samples captured (" + valid.size() + "). Retry with FM9 connected.",
                    valid.size());
        }

        Collections.sort(valid);
        double peak = valid.get(valid.size() - 1);
        double median = percentileSorted(valid, 0.50);
        double p95 = percentileSorted(valid, 0.95);

        if (peak > MAX_ALLOWED_IDLE_PEAK_DBFS) {
            return GateRecommendation.failure(
                    String.format(Locale.ROOT,
                            "Peak signal hit %.1f dBFS during idle capture — mute strings lightly without playing and retry.",
                            peak),
                    valid.size());
        }
        if ((p95 - median) > MAX_ALLOWED_SPREAD_DB) {
            return GateRecommendation.failure(
                    String.format(Locale.ROOT,
                            "Input level fluctuated by %.1f dB during idle capture — hold strings quiet and retry.",
                            p95 - median),
                    valid.size());
        }

        double currentDb = curParam.numericValue();
        double recommendedDb;
        if (p95 <= -95.0) {
            // Guitar volume off or ultra-quiet pickups -> keep gentle -80 dB gate
            recommendedDb = -80.0;
        } else {
            recommendedDb = Fm9GainMeterMath.roundStep(
                    Math.clamp(p95 + GATE_MARGIN_DB, -90.0, -38.0), 0.5);
        }
        double deltaDb = Fm9GainMeterMath.roundStep(recommendedDb - currentDb, 0.5);
        boolean alreadyOptimal = Math.abs(deltaDb) <= 1.5;

        String explanation = alreadyOptimal
                ? String.format(Locale.ROOT,
                        "Idle pickup floor is %.1f dBFS (p95 %.1f dBFS); current Input 1 Gate (%.1f dB) is already optimal.",
                        median, p95, currentDb)
                : String.format(Locale.ROOT,
                        "Measured idle pickup floor %.1f dBFS (p95 %.1f dBFS) → Recommended Input 1 Gate: %.1f dB → %.1f dB (%+.1f dB, +5 dB above hum floor).",
                        median, p95, currentDb, recommendedDb, deltaDb);

        return new GateRecommendation(
                true, "", valid.size(), median, p95, currentDb, recommendedDb, deltaDb,
                alreadyOptimal, explanation);
    }

    private static double percentileSorted(List<Double> sorted, double pct) {
        int idx = (int) Math.round(Math.clamp(pct, 0.0, 1.0) * (sorted.size() - 1));
        return sorted.get(Math.clamp(idx, 0, sorted.size() - 1));
    }
}
