package com.studio.fm9.automation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ParamDelta;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;

/**
 * Pure stateless music-theory harmonic tension analyzer (Phase D) scoring
 * {@code (ParsedKeyMode, ActiveChord current, ActiveChord next, CadenceMemory)}
 * across all 27 {@link ChordQualityKind} values and translating musical tension into
 * subtle, non-destructive FM9 spatial/color modulation deltas.
 */
public final class Fm9HarmonicTensionAnalyzer {

    // Verified FW 13.00 PIDs
    private static final int PID_DELAY_FEED = 14;
    private static final int PID_DELAY_MSTRFDBK = 32;
    private static final int PID_DELAY_DIFFUSE = 49;
    private static final int PID_REVERB_TIME = 11;
    private static final int PID_REVERB_DIFFUSION = 14;
    private static final int PID_PLEX_MIX = 73;
    private static final int PID_PLEX_LEVEL = 74;
    private static final int PID_PLEX_DIFFUSION = 57;
    private static final int PID_PITCH_LEVEL = 39;
    private static final int PID_RESONATOR_LEVEL = 34;
    private static final int PID_PHASER_MIX = 11;
    private static final int PID_PHASER_FEEDBACK = 6;

    public enum TensionPreset {
        SUBTLE_STUDIO("subtle_studio", "Subtle Studio", 0.45),
        AMBIENT_JAM("ambient_jam", "Ambient Jam", 1.00),
        PSYCHEDELIC_TENSION("psychedelic_tension", "Psychedelic Tension", 1.45),
        OFF("off", "Off", 0.0);

        private final String wireKey;
        private final String displayLabel;
        private final double gainScale;

        TensionPreset(String wireKey, String displayLabel, double gainScale) {
            this.wireKey = wireKey;
            this.displayLabel = displayLabel;
            this.gainScale = gainScale;
        }

        public String wireKey() {
            return wireKey;
        }

        public String displayLabel() {
            return displayLabel;
        }

        public double gainScale() {
            return gainScale;
        }

        public static TensionPreset fromWireKey(String key) {
            if (key == null || key.isBlank()) {
                return AMBIENT_JAM;
            }
            String k = key.strip().toLowerCase(Locale.ROOT);
            for (TensionPreset p : values()) {
                if (p.wireKey.equals(k) || p.name().equalsIgnoreCase(k)) {
                    return p;
                }
            }
            return AMBIENT_JAM;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public enum TensionRole {
        TONIC_SETTLED,
        DIATONIC_FLOW,
        SUSPENDED_FLOAT,
        MODAL_BORROWED,
        DIMINISHED_PASSING,
        DOMINANT_APPROACHING_TONIC,
        AUTHENTIC_RESOLUTION,
        DECEPTIVE_RESOLUTION
    }

    public record CadenceMemory(
            ActiveChord previousChord,
            TensionRole previousRole,
            boolean previousWasDominant
    ) {
        public static final CadenceMemory EMPTY = new CadenceMemory(null, TensionRole.TONIC_SETTLED, false);
    }

    public record TensionAssessment(
            TensionRole role,
            double tensionScore,
            String cadenceLabel,
            double delayFeedWeight,
            double shimmerWeight,
            double diffusionWeight,
            double phaserWeight,
            double reverbTimeWeight,
            CadenceMemory nextMemory
    ) {
        public static final TensionAssessment SETTLED = new TensionAssessment(
                TensionRole.TONIC_SETTLED, 0.0, "Settled",
                0.0, 0.0, 0.0, 0.0, 0.0, CadenceMemory.EMPTY);
    }

    private Fm9HarmonicTensionAnalyzer() {
    }

    /** Evaluates harmonic tension and cadence role across all 27 {@link ChordQualityKind} values. */
    public static TensionAssessment analyze(
            ParsedKeyMode keyMode,
            ActiveChord current,
            ActiveChord next,
            CadenceMemory prev
    ) {
        if (current == null) {
            return TensionAssessment.SETTLED;
        }
        CadenceMemory mem = prev == null ? CadenceMemory.EMPTY : prev;
        int tonic = keyMode != null ? keyMode.tonicSemitoneFromC() : current.rootSemitone();
        boolean minorKey = isMinorMode(keyMode);
        int deg = Math.floorMod(current.rootSemitone() - tonic, 12);
        ChordQualityKind q = current.quality();

        boolean resolvesDownFifth = next != null
                && Math.floorMod(current.rootSemitone() - next.rootSemitone(), 12) == 7;
        boolean nextIsTonic = next != null && Math.floorMod(next.rootSemitone() - tonic, 12) == 0;
        boolean dominantQuality = isDominantQuality(q)
                || (deg == 7 && !q.isMinor() && q != ChordQualityKind.MAJ7 && q != ChordQualityKind.MAJ9
                        && (nextIsTonic || resolvesDownFifth));

        // 1. Diminished / Half-Dim / Augmented passing tension
        if (q == ChordQualityKind.DIMINISHED || q == ChordQualityKind.DIM7
                || q == ChordQualityKind.HALF_DIM7 || q == ChordQualityKind.AUGMENTED
                || q == ChordQualityKind.AUG7) {
            double score = (q == ChordQualityKind.DIM7 || q == ChordQualityKind.AUG7) ? 0.88 : 0.80;
            String label = current.symbol() + (q == ChordQualityKind.AUGMENTED || q == ChordQualityKind.AUG7
                    ? " aug tension" : " dim tension");
            boolean countsAsDom = (q == ChordQualityKind.AUG7 || q == ChordQualityKind.DIM7);
            return new TensionAssessment(
                    TensionRole.DIMINISHED_PASSING, score, label,
                    0.75 * score, 0.55 * score, 0.85 * score, 1.00 * score, 0.65 * score,
                    new CadenceMemory(current, TensionRole.DIMINISHED_PASSING, countsAsDom));
        }

        // 2. Dominant approaching Tonic (or Secondary Dominant resolving down a 5th)
        if (dominantQuality && (deg == 7 || resolvesDownFifth)) {
            double score = nextIsTonic ? 0.94 : (resolvesDownFifth ? 0.86 : 0.82);
            String label = nextIsTonic
                    ? "V7→I"
                    : (next != null ? ("V7→" + next.symbol()) : "V7 lift");
            return new TensionAssessment(
                    TensionRole.DOMINANT_APPROACHING_TONIC, score, label,
                    1.00 * score, 0.95 * score, 0.85 * score, 0.35 * score, 0.70 * score,
                    new CadenceMemory(current, TensionRole.DOMINANT_APPROACHING_TONIC, true));
        }

        // 3. Deceptive resolution (V7 -> vi or V7 -> bVI): holds lush atmospheric bloom an extra bar!
        if (mem.previousWasDominant() && (deg == 9 || deg == 8)) {
            double score = 0.72;
            String label = deg == 9 ? "V7→vi (deceptive)" : "V7→bVI (deceptive)";
            return new TensionAssessment(
                    TensionRole.DECEPTIVE_RESOLUTION, score, label,
                    0.60 * score, 0.90 * score, 0.90 * score, 0.20 * score, 0.95 * score,
                    new CadenceMemory(current, TensionRole.DECEPTIVE_RESOLUTION, false));
        }

        // 4. Suspended / Add11 airy float
        if (q == ChordQualityKind.SUS2 || q == ChordQualityKind.SUS4
                || q == ChordQualityKind.SUS7 || q == ChordQualityKind.ADD11
                || q == ChordQualityKind.MINOR_ADD11) {
            double score = (q == ChordQualityKind.SUS7) ? 0.64 : 0.58;
            boolean domSus = (q == ChordQualityKind.SUS7 && (deg == 7 || resolvesDownFifth));
            String label = current.symbol() + " float";
            return new TensionAssessment(
                    TensionRole.SUSPENDED_FLOAT, score, label,
                    0.45 * score, 0.92 * score, 0.88 * score, 0.25 * score, 0.65 * score,
                    new CadenceMemory(current, TensionRole.SUSPENDED_FLOAT, domSus));
        }

        // 5. Tonic settled (or smooth authentic resolution release when arriving from V7)
        if (deg == 0 && !isDominantQuality(q)) {
            if (mem.previousWasDominant()) {
                double score = 0.16;
                return new TensionAssessment(
                        TensionRole.AUTHENTIC_RESOLUTION, score, "V7→I resolved",
                        0.20 * score, 0.35 * score, 0.40 * score, 0.0, 0.35 * score,
                        new CadenceMemory(current, TensionRole.AUTHENTIC_RESOLUTION, false));
            }
            if (q == ChordQualityKind.MIN_MAJ7) {
                double score = 0.62;
                return new TensionAssessment(
                        TensionRole.MODAL_BORROWED, score, current.symbol() + " noir",
                        0.45 * score, 0.70 * score, 0.85 * score, 0.45 * score, 0.75 * score,
                        new CadenceMemory(current, TensionRole.MODAL_BORROWED, false));
            }
            return new TensionAssessment(
                    TensionRole.TONIC_SETTLED, 0.0, minorKey ? "i settled" : "I settled",
                    0.0, 0.0, 0.0, 0.0, 0.0,
                    new CadenceMemory(current, TensionRole.TONIC_SETTLED, false));
        }

        // 6. Borrowed / Modal Interchange chords (bVII, bVI, bIII, iv in major; IV/V major, bII in minor)
        if (isModalBorrowed(deg, q, minorKey)) {
            double score = 0.54;
            String label = "Modal (" + current.symbol() + ")";
            return new TensionAssessment(
                    TensionRole.MODAL_BORROWED, score, label,
                    0.50 * score, 0.75 * score, 0.92 * score, 0.30 * score, 0.85 * score,
                    new CadenceMemory(current, TensionRole.MODAL_BORROWED, isDominantQuality(q)));
        }

        // 7. Standalone Dominant (e.g. Mixolydian I7 or blues IV7) or expressive jazz color
        if (isDominantQuality(q)) {
            double score = 0.48;
            return new TensionAssessment(
                    TensionRole.DIATONIC_FLOW, score, current.symbol() + " dom color",
                    0.55 * score, 0.50 * score, 0.55 * score, 0.20 * score, 0.40 * score,
                    new CadenceMemory(current, TensionRole.DIATONIC_FLOW, deg == 7));
        }

        // 8. Diatonic flow across remaining triad/6th/7th/9th/11th qualities
        double score = switch (q) {
            case MIN_MAJ7 -> 0.64;
            case MAJ7, MAJ9, MIN9, MIN11, ADD9, MINOR_ADD9 -> 0.28;
            case SIXTH, MINOR_SIXTH, MIN7 -> 0.22;
            case MAJOR, MINOR, POWER -> 0.16;
            default -> 0.22;
        };
        return new TensionAssessment(
                TensionRole.DIATONIC_FLOW, score, current.symbol(),
                0.25 * score, 0.40 * score, 0.45 * score, 0.0, 0.30 * score,
                new CadenceMemory(current, TensionRole.DIATONIC_FLOW, false));
    }

    /** Translates {@link TensionAssessment} into bounded non-destructive {@link ParamDelta}s for engaged FM9 blocks. */
    public static List<ParamDelta> buildTensionDeltas(
            FullRigSnapshot rig,
            Fm9GridModel grid,
            TensionAssessment assessment,
            TensionPreset preset,
            double intensity0To1
    ) {
        if (rig == null || !rig.connected() || assessment == null
                || preset == null || preset == TensionPreset.OFF) {
            return List.of();
        }
        double scale = Math.clamp(Double.isFinite(intensity0To1) ? intensity0To1 : 0.0, 0.0, 1.0)
                * preset.gainScale();
        if (scale <= 1e-4 || assessment.tensionScore() <= 1e-4) {
            return List.of();
        }

        List<ParamDelta> out = new ArrayList<>();
        for (RigBlockSnapshot blk : rig.blocks()) {
            if (blk.bypassed()) {
                continue;
            }
            int eid = blk.effectId();
            boolean parallelWet = Fm9ParameterArbitrator.isBlockParallelWetOnly(blk, grid);

            switch (blk.family()) {
                case "DELAY" -> {
                    double feedW = assessment.delayFeedWeight() * scale;
                    if (feedW > 0.01) {
                        DecodedParamValue feedPv = blk.params().get("DELAY_FEED");
                        if (feedPv != null && feedPv.activeOnSubtype()) {
                            out.add(ParamDelta.additive(eid, PID_DELAY_FEED, 12.0 * feedW));
                        } else {
                            addIfActive(out, blk, "DELAY_MSTRFDBK", PID_DELAY_MSTRFDBK, 18.0 * feedW);
                        }
                    }
                    double diffW = assessment.diffusionWeight() * scale;
                    if (diffW > 0.01) {
                        addIfActive(out, blk, "DELAY_DIFFUSE", PID_DELAY_DIFFUSE, 18.0 * diffW);
                    }
                }
                case "REVERB" -> {
                    double diffW = assessment.diffusionWeight() * scale;
                    if (diffW > 0.01) {
                        addIfActive(out, blk, "REVERB_DIFFUSION", PID_REVERB_DIFFUSION, 16.0 * diffW);
                    }
                    double timeW = assessment.reverbTimeWeight() * scale;
                    if (timeW > 0.01) {
                        addIfActive(out, blk, "REVERB_TIME", PID_REVERB_TIME, 1.4 * timeW);
                    }
                }
                case "PLEX" -> {
                    double shimW = assessment.shimmerWeight() * scale;
                    if (shimW > 0.01) {
                        if (!parallelWet) {
                            addIfActive(out, blk, "PLEX_MIX", PID_PLEX_MIX, 14.0 * shimW);
                        } else {
                            addIfActive(out, blk, "PLEX_LEVEL", PID_PLEX_LEVEL, 2.2 * shimW);
                        }
                    }
                    double diffW = assessment.diffusionWeight() * scale;
                    if (diffW > 0.01) {
                        addIfActive(out, blk, "PLEX_DIFFUSION", PID_PLEX_DIFFUSION, 18.0 * diffW);
                    }
                }
                case "PITCH" -> {
                    double shimW = assessment.shimmerWeight() * scale;
                    if (shimW > 0.01) {
                        addIfActive(out, blk, "PITCH_LEVEL", PID_PITCH_LEVEL, 2.0 * shimW);
                    }
                }
                case "RESONATOR" -> {
                    double shimW = assessment.shimmerWeight() * scale;
                    if (shimW > 0.01) {
                        addIfActive(out, blk, "RESONATOR_LEVEL", PID_RESONATOR_LEVEL, 2.2 * shimW);
                    }
                }
                case "PHASER" -> {
                    double phW = assessment.phaserWeight() * scale;
                    if (phW > 0.01) {
                        if (!parallelWet) {
                            addIfActive(out, blk, "PHASER_MIX", PID_PHASER_MIX, 16.0 * phW);
                        }
                        addIfActive(out, blk, "PHASER_FEEDBACK", PID_PHASER_FEEDBACK, 18.0 * phW);
                    }
                }
                default -> {
                }
            }
        }
        return out;
    }

    private static void addIfActive(
            List<ParamDelta> out,
            RigBlockSnapshot blk,
            String paramName,
            int pid,
            double delta
    ) {
        if (Math.abs(delta) < 1e-4) {
            return;
        }
        DecodedParamValue pv = blk.params().get(paramName);
        if (pv != null && pv.activeOnSubtype() && !pv.modifierDriven()) {
            out.add(ParamDelta.additive(blk.effectId(), pid, delta));
        }
    }

    private static boolean isDominantQuality(ChordQualityKind q) {
        return q == ChordQualityKind.DOM7
                || q == ChordQualityKind.DOM9
                || q == ChordQualityKind.ELEVENTH
                || q == ChordQualityKind.THIRTEENTH
                || q == ChordQualityKind.AUG7;
    }

    private static boolean isMinorMode(ParsedKeyMode keyMode) {
        if (keyMode == null) {
            return false;
        }
        return switch (keyMode.pitchScaleOrdinal()) {
            case Fm9MusicalMath.SCALE_AEOLIAN_MIN,
                 Fm9MusicalMath.SCALE_DORIAN,
                 Fm9MusicalMath.SCALE_PHRYGIAN,
                 Fm9MusicalMath.SCALE_LOCRIAN,
                 Fm9MusicalMath.SCALE_MEL_MINOR,
                 Fm9MusicalMath.SCALE_HARM_MINOR,
                 Fm9MusicalMath.SCALE_PENTA_MIN,
                 Fm9MusicalMath.SCALE_BLUES -> true;
            default -> false;
        };
    }

    private static boolean isModalBorrowed(int degreeSemitones, ChordQualityKind q, boolean minorKey) {
        if (!minorKey) {
            // In major: bVII (10), bVI (8), bIII (3), bII (1), or minor iv (5)
            return degreeSemitones == 10
                    || degreeSemitones == 8
                    || degreeSemitones == 3
                    || degreeSemitones == 1
                    || (degreeSemitones == 5 && q.isMinor());
        }
        // In minor: major IV (5), major V (7), bII (1), major VI (9)
        return degreeSemitones == 1
                || (degreeSemitones == 5 && !q.isMinor())
                || (degreeSemitones == 7 && !q.isMinor())
                || (degreeSemitones == 9 && !q.isMinor());
    }
}
