package com.studio.fm9.gain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;

/**
 * Pure closed-loop Strum-to-Target Scene &amp; Preset Leveling calculator.
 *
 * <p>Filters silence frames from a 2.5-second live {@code OUT 1} Stereo VU capture, computes
 * trimmed steady-state VU level and peak headroom, and recommends an exact dB trim on
 * {@code AMP 1 DISTORT_LEVEL} (never touching {@code Master Volume}, preserving amp tone &amp;
 * power-amp compression) or {@code OUTPUT 1 OUTPUT_SCENE<N>} when no Amp is active or when
 * scenes share an Amp channel.
 */
public final class Fm9AutoLevelCalculator {

    /** Minimum linear-derived dBFS frame counted as active guitar playing (ignores silence). */
    public static final double ACTIVE_SIGNAL_GATE_DBFS = -45.0;
    /** Minimum active samples needed for a trustworthy leveling measurement. */
    public static final int MIN_ACTIVE_SAMPLES = 5;
    /** Maximum single-step automated level trim in dB for safety. */
    public static final double MAX_SINGLE_STEP_DB = 12.0;
    /** Deadband tolerance within which the scene is already considered cleanly leveled. */
    public static final double TOLERANCE_DB = 0.6;

    public enum TrimMode {
        AUTO("Auto (Amp Level / Scene Level)"),
        AMP_LEVEL("Amp 1 Level (DISTORT_LEVEL)"),
        OUTPUT_SCENE_LEVEL("Output 1 Scene Level");

        private final String label;

        TrimMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum TargetPreset {
        CLEAN_RHYTHM("Clean / Rhythm (0.0 dB VU)", 0.0),
        CRUNCH("Crunch / Edge (+0.5 dB VU)", 0.5),
        LEAD_SOLO("Lead / Solo (+2.5 dB VU)", 2.5),
        HOT_LEAD("Hot Solo (+3.5 dB VU)", 3.5),
        GENTLE_PAD("Ambient / Pad (-1.5 dB VU)", -1.5);

        private final String label;
        private final double targetVuDb;

        TargetPreset(String label, double targetVuDb) {
            this.label = label;
            this.targetVuDb = targetVuDb;
        }

        public double targetVuDb() {
            return targetVuDb;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public record LevelRecommendation(
            boolean ok,
            String errorMessage,
            int activeSampleCount,
            double measuredVuDb,
            double peakDbfs,
            boolean clipped,
            double targetVuDb,
            String targetBlock,
            int targetInstance,
            String targetParam,
            String targetLabel,
            double currentValueDb,
            double proposedValueDb,
            double deltaDb,
            boolean withinTolerance,
            String explanation
    ) {
        public static LevelRecommendation failure(String message, int activeSamples) {
            return new LevelRecommendation(false, message == null ? "Measurement failed" : message,
                    activeSamples, Double.NaN, Double.NaN, false, 0.0,
                    "", 1, "", "", Double.NaN, Double.NaN, 0.0, false, "");
        }
    }

    private Fm9AutoLevelCalculator() {
    }

    /**
     * Evaluates a captured window of live {@code OUT 1} stereo linear samples against
     * {@code targetVuDb} and computes the exact safe parameter trim.
     *
     * @param out1StereoDbfsSamples live {@code stereoMaxDbfs(L, R)} samples collected during strum
     * @param rig                   current live rig snapshot
     * @param targetVuDb            desired Fractal VU level (e.g. {@code 0.0} for rhythm, {@code +2.5} for lead)
     * @param trimMode              automatic or explicit target control choice
     * @param ampChannelShared      true when the active Amp channel is known to be shared with another scene
     * @param vuZeroRefDbfs         digital reference corresponding to {@code 0.0 dB} VU (default {@code -12.0})
     */
    public static LevelRecommendation compute(
            List<Double> out1StereoDbfsSamples,
            FullRigSnapshot rig,
            double targetVuDb,
            TrimMode trimMode,
            boolean ampChannelShared,
            double vuZeroRefDbfs
    ) {
        if (rig == null || !rig.connected()) {
            return LevelRecommendation.failure("FM9 is disconnected.", 0);
        }
        List<Double> activeDbfs = new ArrayList<>();
        double peakDbfs = Fm9GainMeterMath.FLOOR_DBFS;
        if (out1StereoDbfsSamples != null) {
            for (Double d : out1StereoDbfsSamples) {
                if (d == null || !Double.isFinite(d)) {
                    continue;
                }
                if (d > peakDbfs) {
                    peakDbfs = d;
                }
                if (d >= ACTIVE_SIGNAL_GATE_DBFS) {
                    activeDbfs.add(d);
                }
            }
        }
        if (activeDbfs.size() < MIN_ACTIVE_SAMPLES) {
            return LevelRecommendation.failure(
                    "Not enough guitar signal detected (" + activeDbfs.size() + " active samples) — "
                            + "strum a steady chord throughout the measurement window.",
                    activeDbfs.size());
        }

        // Trimmed mean (middle 60% of active dBFS readings) resists initial pick transient & tail decay
        Collections.sort(activeDbfs);
        int trim = activeDbfs.size() >= 10 ? Math.max(1, activeDbfs.size() / 5) : 0;
        double sum = 0.0;
        int count = 0;
        for (int i = trim; i < activeDbfs.size() - trim; i++) {
            sum += activeDbfs.get(i);
            count++;
        }
        double steadyDbfs = count > 0 ? (sum / count) : activeDbfs.get(activeDbfs.size() / 2);
        double measuredVuDb = Fm9GainMeterMath.dbfsToFractalVuDb(steadyDbfs, vuZeroRefDbfs);
        boolean clipped = peakDbfs >= Fm9GainMeterMath.OUTPUT_CLIP_DBFS;

        // Choose safe trim target (NEVER Master Volume!)
        RigBlockSnapshot amp1 = findEngagedBlock(rig, "AMP", 1);
        RigBlockSnapshot out1 = findBlock(rig, "OUTPUT", 1);
        TrimMode effectiveMode = trimMode == null ? TrimMode.AUTO : trimMode;

        String targetBlock;
        int targetInst = 1;
        String targetParam;
        String targetLabel;
        double currentDb;
        double minBound;
        double maxBound;
        String note;

        boolean useAmp = (effectiveMode == TrimMode.AMP_LEVEL && amp1 != null)
                || (effectiveMode == TrimMode.AUTO && amp1 != null && !ampChannelShared);

        if (useAmp) {
            DecodedParamValue ampLvl = amp1.params().get("DISTORT_LEVEL");
            if (ampLvl == null) {
                return LevelRecommendation.failure("AMP 1 DISTORT_LEVEL unavailable in snapshot.", activeDbfs.size());
            }
            targetBlock = "AMP";
            targetParam = "DISTORT_LEVEL";
            targetLabel = "Amp 1 Level (Ch " + amp1.channelLetter() + ")";
            currentDb = ampLvl.numericValue();
            minBound = -40.0;
            maxBound = 6.0;
            note = "Trims transparent Amp Level only — Master Volume & tone stay 100% unchanged.";
        } else {
            if (out1 == null) {
                return LevelRecommendation.failure("No active AMP 1 or OUTPUT 1 block found on grid.", activeDbfs.size());
            }
            int scene = Math.clamp(rig.activeScene(), 1, 8);
            String sceneParam = "OUTPUT_SCENE" + scene;
            DecodedParamValue scLvl = out1.params().get(sceneParam);
            if (scLvl == null) {
                return LevelRecommendation.failure("OUTPUT 1 " + sceneParam + " unavailable in snapshot.", activeDbfs.size());
            }
            targetBlock = "OUTPUT";
            targetParam = sceneParam;
            targetLabel = "Output 1 Scene " + scene + " Level";
            currentDb = scLvl.numericValue();
            minBound = -20.0;
            maxBound = 20.0;
            note = amp1 == null
                    ? "No engaged Amp 1 block — trimming Output 1 Scene " + scene + " Level."
                    : (ampChannelShared
                            ? "Scene " + scene + " shares Amp 1 Ch " + amp1.channelLetter()
                                    + " — trimming Output 1 Scene " + scene + " Level to avoid shifting other scenes."
                            : "Trimming Output 1 Scene " + scene + " Level cleanly.");
        }

        double rawDelta = targetVuDb - measuredVuDb;
        // If digital clipping was detected, bias downward at least enough to leave 2 dB peak headroom
        if (clipped && rawDelta > -(peakDbfs + 2.0)) {
            rawDelta = Math.min(rawDelta, -(peakDbfs + 2.0));
        }
        double clampedDelta = Math.clamp(rawDelta, -MAX_SINGLE_STEP_DB, MAX_SINGLE_STEP_DB);
        double proposedDb = Fm9GainMeterMath.roundStep(
                Math.clamp(currentDb + clampedDelta, minBound, maxBound), 0.1);
        double effectiveDelta = Fm9GainMeterMath.roundStep(proposedDb - currentDb, 0.1);
        boolean withinTol = !clipped && Math.abs(targetVuDb - measuredVuDb) <= TOLERANCE_DB;

        String explanation;
        if (withinTol) {
            explanation = String.format(Locale.ROOT,
                    "Scene %d is already cleanly leveled at %+.1f dB VU (target %+.1f dB, peak %.1f dBFS).",
                    rig.activeScene(), measuredVuDb, targetVuDb, peakDbfs);
        } else {
            explanation = String.format(Locale.ROOT,
                    "Measured %+.1f dB VU (peak %.1f dBFS%s) vs target %+.1f dB → %s: %.1f dB → %.1f dB (%+.1f dB). %s",
                    measuredVuDb, peakDbfs, clipped ? " CLIP!" : "", targetVuDb,
                    targetLabel, currentDb, proposedDb, effectiveDelta, note);
        }

        return new LevelRecommendation(
                true, "", activeDbfs.size(), measuredVuDb, peakDbfs, clipped, targetVuDb,
                targetBlock, targetInst, targetParam, targetLabel,
                currentDb, proposedDb, effectiveDelta, withinTol, explanation);
    }

    private static RigBlockSnapshot findEngagedBlock(FullRigSnapshot rig, String family, int instance) {
        for (RigBlockSnapshot b : rig.blocks()) {
            if (family.equals(b.family()) && b.instance() == instance && !b.bypassed()) {
                return b;
            }
        }
        return null;
    }

    private static RigBlockSnapshot findBlock(FullRigSnapshot rig, String family, int instance) {
        for (RigBlockSnapshot b : rig.blocks()) {
            if (family.equals(b.family()) && b.instance() == instance) {
                return b;
            }
        }
        return null;
    }
}
