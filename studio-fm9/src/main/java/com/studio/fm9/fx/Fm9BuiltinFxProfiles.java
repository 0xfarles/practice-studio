package com.studio.fm9.fx;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.SynthVoiceMode;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.fx.Fm9FxProfile.PlacementStrategy;
import com.studio.fm9.fx.Fm9FxProfile.SyncCadence;

/**
 * Compiled, read-only library of 11 FW 13.00 catalog-verified built-in FM9 effect profiles
 * (5 core showcases + 4 key variations + 2 headphone/stereo mix macros) plus the default
 * 4-slot Performance Sync FX Bank.
 *
 * <p>Every parameter name, enum option, numeric bound, and subtype visibility mask is verified
 * 1:1 against {@code fm9_fw13_unified_catalog.json} and {@code fm9_block_routing_metadata.json}.
 */
public final class Fm9BuiltinFxProfiles {

    public static final String ID_TWIN_DIATONIC = "factory-twin-diatonic";
    public static final String ID_THREE_PART_HARMONY = "factory-three-part-harmony";
    public static final String ID_HARP_SHIMMER = "factory-harp-shimmer";
    public static final String ID_SPACE_ARP = "factory-space-arp";
    public static final String ID_QUAD_CHOIR = "factory-quad-choir";
    public static final String ID_RESONATOR_HALO = "factory-resonator-halo";
    public static final String ID_RESONATOR_ACOUSTIC = "factory-resonator-acoustic";
    public static final String ID_SYNTH_DRONE = "factory-synth-drone";
    public static final String ID_SYNTH_CHORD_PAD = "factory-synth-chord-pad";
    public static final String ID_HP_STEREOIZER = "factory-hp-stereoizer";
    public static final String ID_HP_CAB_MACRO = "factory-hp-cab-macro";

    private static final List<String> CURATED_HARM_INTERVALS = List.of(
            "-8", "-6", "-5", "-4", "-3", "1", "3", "4", "5", "6", "8");
    private static final List<String> CURATED_TEMPOS = List.of(
            "1/16", "1/8 TRIP", "1/8", "1/8 DOT", "1/4 TRIP", "1/4", "1/4 DOT", "1/2");
    private static final List<String> CURATED_SYNTH_WAVES = List.of(
            "SINE", "TRIANGLE", "SQUARE", "SAWTOOTH");

    private static final List<Fm9FxProfile> ALL = List.of(
            buildTwinDiatonic(),
            buildThreePartHarmony(),
            buildHarpShimmer(),
            buildSpaceArp(),
            buildQuadChoir(),
            buildResonatorHalo(),
            buildResonatorAcoustic(),
            buildSynthDrone(),
            buildSynthChordPad(),
            buildHeadphoneStereoizer(),
            buildHeadphoneCabMacro()
    );

    private static final Fm9FxPerformanceBank DEFAULT_BANK = new Fm9FxPerformanceBank(
            Fm9FxProfile.CURRENT_SCHEMA_VERSION,
            "default-sync-fx-bank",
            "Default Sync FX Bank",
            List.of(
                    new BankSlotBinding(0, "Harm", ID_TWIN_DIATONIC, "A"),
                    new BankSlotBinding(1, "Shim", ID_HARP_SHIMMER, "B"),
                    new BankSlotBinding(2, "Arp", ID_SPACE_ARP, "C"),
                    new BankSlotBinding(3, "Reso", ID_RESONATOR_HALO, "A")
            )
    );

    private Fm9BuiltinFxProfiles() {
    }

    public static List<Fm9FxProfile> all() {
        return ALL;
    }

    public static Optional<Fm9FxProfile> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String want = id.strip();
        for (Fm9FxProfile p : ALL) {
            if (p.id().equalsIgnoreCase(want)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    public static Fm9FxPerformanceBank defaultBank() {
        return DEFAULT_BANK;
    }

    /** 1. Showcase 1 — Twin-Guitar Key-Locked Diatonic Lead (Single-note leads, post-Cab with Input 1 sidechain). */
    private static Fm9FxProfile buildTwinDiatonic() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_LEVEL1", 100.0);
        params.put("PITCH_LEVEL2", 0.0);
        params.put("PITCH_DETUNE1", 4.0);
        params.put("PITCH_DELAY1", 12.0);
        params.put("PITCH_PAN1", 35.0);
        params.put("PITCH_GLIDE", 5.0);
        params.put("PITCH_HPFREQ", 120.0);
        params.put("PITCH_LPFREQ", 7000.0);
        params.put("PITCH_MIX", 42.0);
        params.put("PITCH_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_SOURCE", "INPUT 1");
        enums.put("PITCH_TRACKMODE", "NOTES");
        enums.put("PITCH_HARM1", "3");
        enums.put("PITCH_HARM2", "1");
        enums.put("PITCH_TEMPERAMENT", "JUST");
        enums.put("PITCH_FORMANT", "ON");
        enums.put("PITCH_KILLDRY", "OFF");
        enums.put("PITCH_BYPASSMODE", "THRU");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SMART_CHORDS, true, true, false, false, 2, false, SynthVoiceMode.NONE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_TWIN_DIATONIC,
                "Twin-Guitar Diatonic Lead",
                Fm9FxProfile.CAT_HARMONY,
                "Single-note leads — post-Cab + INPUT 1 dry sidechain, Just intonation & Formant ON",
                true,
                "PITCH",
                1,
                "Dual Diatonic",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.enumKnob("Harm 1", "PITCH_HARM1", CURATED_HARM_INTERVALS),
                        MacroKnobSpec.continuous("Mix %", "PITCH_MIX", 15.0, 65.0, 1.0),
                        MacroKnobSpec.continuous("Delay ms", "PITCH_DELAY1", 0.0, 35.0, 1.0),
                        MacroKnobSpec.continuous("Detune ct", "PITCH_DETUNE1", -15.0, 15.0, 0.5),
                        MacroKnobSpec.continuous("Hi Cut Hz", "PITCH_LPFREQ", 2500.0, 12000.0, 100.0)
                ),
                "A",
                0L
        );
    }

    /** 2. Variation — 3-Part Twin Harmony (Dual Diatonic with Harm 1 = +3rd & Harm 2 = -6th). */
    private static Fm9FxProfile buildThreePartHarmony() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_LEVEL1", 100.0);
        params.put("PITCH_LEVEL2", 80.0);
        params.put("PITCH_DETUNE1", 4.0);
        params.put("PITCH_DETUNE2", -4.0);
        params.put("PITCH_DELAY1", 12.0);
        params.put("PITCH_DELAY2", 18.0);
        params.put("PITCH_PAN1", 40.0);
        params.put("PITCH_PAN2", -40.0);
        params.put("PITCH_GLIDE", 6.0);
        params.put("PITCH_HPFREQ", 120.0);
        params.put("PITCH_LPFREQ", 6800.0);
        params.put("PITCH_MIX", 44.0);
        params.put("PITCH_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_SOURCE", "INPUT 1");
        enums.put("PITCH_TRACKMODE", "NOTES");
        enums.put("PITCH_HARM1", "3");
        enums.put("PITCH_HARM2", "-6");
        enums.put("PITCH_TEMPERAMENT", "JUST");
        enums.put("PITCH_FORMANT", "ON");
        enums.put("PITCH_KILLDRY", "OFF");
        enums.put("PITCH_BYPASSMODE", "THRU");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SMART_CHORDS, true, true, false, false, 2, false, SynthVoiceMode.NONE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_THREE_PART_HARMONY,
                "3-Part Twin Harmony",
                Fm9FxProfile.CAT_HARMONY,
                "Single-note leads — stereo +3rd / -6th dual harmony voices around centered dry guitar",
                true,
                "PITCH",
                1,
                "Dual Diatonic",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.enumKnob("Harm 1", "PITCH_HARM1", CURATED_HARM_INTERVALS),
                        MacroKnobSpec.enumKnob("Harm 2", "PITCH_HARM2", CURATED_HARM_INTERVALS),
                        MacroKnobSpec.continuous("Voice 2 %", "PITCH_LEVEL2", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Mix %", "PITCH_MIX", 15.0, 65.0, 1.0)
                ),
                "A",
                0L
        );
    }

    /** 3. Showcase 2 — Cascading Key-Locked Harp Shimmer (Quad Diatonic Delay, parallel wet-only). */
    private static Fm9FxProfile buildHarpShimmer() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_LEVEL1", 100.0);
        params.put("PITCH_LEVEL2", 90.0);
        params.put("PITCH_LEVEL3", 75.0);
        params.put("PITCH_LEVEL4", 65.0);
        params.put("PITCH_DETUNE1", 5.0);
        params.put("PITCH_DETUNE2", -5.0);
        params.put("PITCH_PAN1", -65.0);
        params.put("PITCH_PAN2", 65.0);
        params.put("PITCH_PAN3", -90.0);
        params.put("PITCH_PAN4", 90.0);
        params.put("PITCH_FEEDBACK1", 32.0);
        params.put("PITCH_FEEDBACK2", 32.0);
        params.put("PITCH_FEEDBACK3", 24.0);
        params.put("PITCH_FEEDBACK4", 18.0);
        params.put("PITCH_GLIDE", 8.0);
        params.put("PITCH_HPFREQ", 170.0);
        params.put("PITCH_LPFREQ", 5000.0);
        params.put("PITCH_MIX", 100.0);
        params.put("PITCH_LEVEL", -8.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_SOURCE", "INPUT 1");
        enums.put("PITCH_TRACKMODE", "NOTES");
        enums.put("PITCH_HARM1", "3");
        enums.put("PITCH_HARM2", "5");
        enums.put("PITCH_HARM3", "8");
        enums.put("PITCH_HARM4", "-8");
        enums.put("PITCH_DTEMPO1", "1/8 DOT");
        enums.put("PITCH_DTEMPO2", "1/4");
        enums.put("PITCH_DTEMPO3", "1/4 DOT");
        enums.put("PITCH_DTEMPO4", "1/2");
        enums.put("PITCH_FDBKMODE", "INDIVIDUAL");
        enums.put("PITCH_TEMPERAMENT", "JUST");
        enums.put("PITCH_FORMANT", "ON");
        enums.put("PITCH_KILLDRY", "ON");
        enums.put("PITCH_BYPASSMODE", "MUTE FX IN");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SONG_KEY, true, true, false, false, 2, false, SynthVoiceMode.NONE, true);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_HARP_SHIMMER,
                "Cascading Harp Shimmer",
                Fm9FxProfile.CAT_SHIMMER,
                "Solos & sparse arpeggios — non-cascading post-shift Quad Diatonic Delay on parallel wet lane",
                true,
                "PITCH",
                1,
                "Quad Diatonic Delay",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Fdbk 1 %", "PITCH_FEEDBACK1", 0.0, 65.0, 1.0),
                        MacroKnobSpec.enumKnob("Tempo 1", "PITCH_DTEMPO1", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Hi Cut Hz", "PITCH_LPFREQ", 2000.0, 10000.0, 100.0)
                ),
                "B",
                0L
        );
    }

    /** 4. Showcase 5 — Tempo + Key-Locked Space-Jam Arpeggiator (parallel wet-only). */
    private static Fm9FxProfile buildSpaceArp() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_NUMSTEPS", 8.0);
        params.put("PITCH_NUMREPEATS", 31.0);
        params.put("PITCH_STEP1", 0.0);
        params.put("PITCH_STEP2", 2.0);
        params.put("PITCH_STEP3", 4.0);
        params.put("PITCH_STEP4", 7.0);
        params.put("PITCH_STEP5", 9.0);
        params.put("PITCH_STEP6", 7.0);
        params.put("PITCH_STEP7", 4.0);
        params.put("PITCH_STEP8", 2.0);
        params.put("PITCH_THRESH", -42.0);
        params.put("PITCH_AMPALPHA", 45.0);
        params.put("PITCH_PANALPHA", 80.0);
        params.put("PITCH_GLIDE", 8.0);
        params.put("PITCH_HPFREQ", 160.0);
        params.put("PITCH_LPFREQ", 5500.0);
        params.put("PITCH_MIX", 100.0);
        params.put("PITCH_LEVEL", -7.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_SOURCE", "INPUT 1");
        enums.put("PITCH_ARPRUN", "ON");
        enums.put("PITCH_TEMPO", "1/16");
        enums.put("PITCH_AMPSHAPE", "UP / DOWN");
        enums.put("PITCH_PANSHAPE", "SINE");
        enums.put("PITCH_TEMPERAMENT", "JUST");
        enums.put("PITCH_FORMANT", "ON");
        enums.put("PITCH_KILLDRY", "ON");
        enums.put("PITCH_BYPASSMODE", "MUTE FX IN");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SONG_KEY, true, true, false, false, 2, false, SynthVoiceMode.NONE, true);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SPACE_ARP,
                "Space-Jam Arpeggiator",
                Fm9FxProfile.CAT_ARP,
                "Sustained single notes & swells — 8-step diatonic arch locked to Sync BPM + Sync Key",
                true,
                "PITCH",
                1,
                "Arpeggiator",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.enumKnob("Rate", "PITCH_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.numericEnum("Steps", "PITCH_NUMSTEPS", 2.0, 16.0, 1.0),
                        MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Thresh dB", "PITCH_THRESH", -100.0, -15.0, 1.0),
                        MacroKnobSpec.continuous("Glide ms", "PITCH_GLIDE", 1.0, 150.0, 1.0)
                ),
                "C",
                0L
        );
    }

    /** 5. Variation — 4-Voice Choir / Horn Swell (Quad Diatonic, parallel wet-only). */
    private static Fm9FxProfile buildQuadChoir() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_LEVEL1", 75.0);
        params.put("PITCH_LEVEL2", 85.0);
        params.put("PITCH_LEVEL3", 100.0);
        params.put("PITCH_LEVEL4", 85.0);
        params.put("PITCH_DETUNE1", -5.0);
        params.put("PITCH_DETUNE2", 4.0);
        params.put("PITCH_DETUNE3", -4.0);
        params.put("PITCH_DETUNE4", 6.0);
        params.put("PITCH_PAN1", -80.0);
        params.put("PITCH_PAN2", -35.0);
        params.put("PITCH_PAN3", 35.0);
        params.put("PITCH_PAN4", 80.0);
        params.put("PITCH_GLIDE", 25.0);
        params.put("PITCH_HPFREQ", 140.0);
        params.put("PITCH_LPFREQ", 6000.0);
        params.put("PITCH_MIX", 100.0);
        params.put("PITCH_LEVEL", -7.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_SOURCE", "INPUT 1");
        enums.put("PITCH_TRACKMODE", "NOTES");
        enums.put("PITCH_HARM1", "-8");
        enums.put("PITCH_HARM2", "-3");
        enums.put("PITCH_HARM3", "3");
        enums.put("PITCH_HARM4", "5");
        enums.put("PITCH_TEMPERAMENT", "JUST");
        enums.put("PITCH_FORMANT", "ON");
        enums.put("PITCH_KILLDRY", "ON");
        enums.put("PITCH_BYPASSMODE", "MUTE FX IN");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SONG_KEY, true, true, false, false, 2, false, SynthVoiceMode.NONE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_QUAD_CHOIR,
                "4-Voice Choir Swell",
                Fm9FxProfile.CAT_HARMONY,
                "Volume swells & soaring leads — 4-voice Brian May guitar choir (-8, -3, +3, +5)",
                true,
                "PITCH",
                1,
                "Quad Diatonic",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Glide ms", "PITCH_GLIDE", 1.0, 200.0, 1.0),
                        MacroKnobSpec.enumKnob("Harm 3", "PITCH_HARM3", CURATED_HARM_INTERVALS),
                        MacroKnobSpec.continuous("Hi Cut Hz", "PITCH_LPFREQ", 2500.0, 12000.0, 100.0)
                ),
                "D",
                0L
        );
    }

    /** 6. Showcase 3 — Sympathetic Resonator Halo (CHORDAL negative-feedback 2x octave rule, parallel wet-only). */
    private static Fm9FxProfile buildResonatorHalo() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("RESONATOR_MASTERFREQ", 1.0);
        params.put("RESONATOR_FDBK1", -78.0);
        params.put("RESONATOR_FDBK2", -78.0);
        params.put("RESONATOR_FDBK3", -72.0);
        params.put("RESONATOR_FDBK4", -72.0);
        params.put("RESONATOR_Q1", 0.15);
        params.put("RESONATOR_Q2", 0.15);
        params.put("RESONATOR_Q3", 0.15);
        params.put("RESONATOR_Q4", 0.15);
        params.put("RESONATOR_MASTERQ", 1.0);
        params.put("RESONATOR_MASTERFDBK", 100.0);
        params.put("RESONATOR_INGAIN", 80.0);
        params.put("RESONATOR_LEVEL1", 100.0);
        params.put("RESONATOR_LEVEL2", 95.0);
        params.put("RESONATOR_LEVEL3", 90.0);
        params.put("RESONATOR_LEVEL4", 85.0);
        params.put("RESONATOR_PAN1", -80.0);
        params.put("RESONATOR_PAN2", -35.0);
        params.put("RESONATOR_PAN3", 35.0);
        params.put("RESONATOR_PAN4", 80.0);
        params.put("RESONATOR_MASTERPAN", 100.0);
        params.put("RESONATOR_MIX", 100.0);
        params.put("RESONATOR_LEVEL", -7.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("RESONATOR_MODE", "CHORDAL");
        enums.put("RESONATOR_INPUTMODE", "MONO");
        enums.put("RESONATOR_LOC1", "PRE");
        enums.put("RESONATOR_LOC2", "PRE");
        enums.put("RESONATOR_LOC3", "PRE");
        enums.put("RESONATOR_LOC4", "PRE");
        enums.put("RESONATOR_BYPASSMODE", "MUTE OUT");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.LIVE_CHORDS, false, false, true, true, 2, true, SynthVoiceMode.NONE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_RESONATOR_HALO,
                "Sympathetic Resonator Halo",
                Fm9FxProfile.CAT_RESONATOR,
                "Chords & solos — open-piano/sitar chordal halo tracking live chords (2x neg-feedback pitch law)",
                true,
                "RESONATOR",
                1,
                "CHORDAL",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "RESONATOR_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Master Fdbk", "RESONATOR_MASTERFDBK", -100.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Master Q", "RESONATOR_MASTERQ", 0.1, 2.5, 0.05),
                        MacroKnobSpec.enumKnob("Chord", "RESONATOR_CHORD")
                ),
                "A",
                0L
        );
    }

    /** 7. Variation — Bright Acoustic Resonator (CHORDAL positive feedback, 1x Hz pitch law). */
    private static Fm9FxProfile buildResonatorAcoustic() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("RESONATOR_MASTERFREQ", 1.0);
        params.put("RESONATOR_FDBK1", 70.0);
        params.put("RESONATOR_FDBK2", 70.0);
        params.put("RESONATOR_FDBK3", 65.0);
        params.put("RESONATOR_FDBK4", 65.0);
        params.put("RESONATOR_Q1", 0.20);
        params.put("RESONATOR_Q2", 0.20);
        params.put("RESONATOR_Q3", 0.20);
        params.put("RESONATOR_Q4", 0.20);
        params.put("RESONATOR_MASTERQ", 1.0);
        params.put("RESONATOR_MASTERFDBK", 100.0);
        params.put("RESONATOR_INGAIN", 78.0);
        params.put("RESONATOR_LEVEL1", 100.0);
        params.put("RESONATOR_LEVEL2", 95.0);
        params.put("RESONATOR_LEVEL3", 90.0);
        params.put("RESONATOR_LEVEL4", 85.0);
        params.put("RESONATOR_PAN1", -75.0);
        params.put("RESONATOR_PAN2", -30.0);
        params.put("RESONATOR_PAN3", 30.0);
        params.put("RESONATOR_PAN4", 75.0);
        params.put("RESONATOR_MASTERPAN", 100.0);
        params.put("RESONATOR_MIX", 100.0);
        params.put("RESONATOR_LEVEL", -8.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("RESONATOR_MODE", "CHORDAL");
        enums.put("RESONATOR_INPUTMODE", "MONO");
        enums.put("RESONATOR_LOC1", "PRE");
        enums.put("RESONATOR_LOC2", "PRE");
        enums.put("RESONATOR_LOC3", "PRE");
        enums.put("RESONATOR_LOC4", "PRE");
        enums.put("RESONATOR_BYPASSMODE", "MUTE OUT");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SONG_KEY, false, false, true, false, 2, true, SynthVoiceMode.NONE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_RESONATOR_ACOUSTIC,
                "Bright Acoustic Resonator",
                Fm9FxProfile.CAT_RESONATOR,
                "Chords & solos — full-harmonic positive-feedback resonance (+70%, 1x direct pitch)",
                true,
                "RESONATOR",
                1,
                "CHORDAL",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "RESONATOR_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Master Fdbk", "RESONATOR_MASTERFDBK", -100.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Master Freq", "RESONATOR_MASTERFREQ", 0.5, 2.0, 0.05),
                        MacroKnobSpec.enumKnob("Chord", "RESONATOR_CHORD")
                ),
                "B",
                0L
        );
    }

    /** 8. Showcase 4 — Dynamics-Swelling Moog / Organ Root-5th-Octave Drone Pad (SYNTH 1, merges upstream of Reverb). */
    private static Fm9FxProfile buildSynthDrone() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("SYNTH_SHIFT1", 0.0);
        params.put("SYNTH_SHIFT2", 0.0);
        params.put("SYNTH_SHIFT3", 0.0);
        params.put("SYNTH_DETUNE1", 0.0);
        params.put("SYNTH_DETUNE2", 7.0);
        params.put("SYNTH_DETUNE3", -7.0);
        params.put("SYNTH_ATTACK1", 450.0);
        params.put("SYNTH_ATTACK2", 550.0);
        params.put("SYNTH_ATTACK3", 600.0);
        params.put("SYNTH_HICUT1", 750.0);
        params.put("SYNTH_HICUT2", 950.0);
        params.put("SYNTH_HICUT3", 1100.0);
        params.put("SYNTH_Q1", 1.8);
        params.put("SYNTH_Q2", 1.8);
        params.put("SYNTH_Q3", 1.8);
        params.put("SYNTH_LEVEL1", 90.0);
        params.put("SYNTH_LEVEL2", 70.0);
        params.put("SYNTH_LEVEL3", 65.0);
        params.put("SYNTH_PAN1", 0.0);
        params.put("SYNTH_PAN2", -65.0);
        params.put("SYNTH_PAN3", 65.0);
        params.put("SYNTH_MIX", 100.0);
        params.put("SYNTH_LEVEL", -9.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("SYNTH_TRACK1", "ENV ONLY");
        enums.put("SYNTH_TRACK2", "ENV ONLY");
        enums.put("SYNTH_TRACK3", "ENV ONLY");
        enums.put("SYNTH_TYPE1", "TRIANGLE");
        enums.put("SYNTH_TYPE2", "SAWTOOTH");
        enums.put("SYNTH_TYPE3", "TRIANGLE");
        enums.put("SYNTH_BYPASSMODE", "MUTE OUT");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SONG_KEY, false, false, false, false, 2, false,
                SynthVoiceMode.ROOT_FIFTH_OCTAVE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SYNTH_DRONE,
                "Moog / Organ Drone Pad",
                Fm9FxProfile.CAT_SYNTH_PAD,
                "Chords & solos — dynamics-responsive Root+5th+Octave ENV ONLY drone feeding downstream Reverb",
                true,
                "SYNTH",
                1,
                "",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "SYNTH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Attack ms", "SYNTH_ATTACK1", 50.0, 900.0, 10.0),
                        MacroKnobSpec.continuous("V2 HiCut", "SYNTH_HICUT2", 300.0, 3500.0, 25.0),
                        MacroKnobSpec.enumKnob("V2 Wave", "SYNTH_TYPE2", CURATED_SYNTH_WAVES)
                ),
                "A",
                0L
        );
    }

    /** 9. Variation — Chord-Following Synth Pad (SYNTH 1 ENV ONLY, LIVE_CHORD_TRIAD). */
    private static Fm9FxProfile buildSynthChordPad() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("SYNTH_SHIFT1", 0.0);
        params.put("SYNTH_SHIFT2", 0.0);
        params.put("SYNTH_SHIFT3", 0.0);
        params.put("SYNTH_DETUNE1", 0.0);
        params.put("SYNTH_DETUNE2", 5.0);
        params.put("SYNTH_DETUNE3", -5.0);
        params.put("SYNTH_ATTACK1", 380.0);
        params.put("SYNTH_ATTACK2", 420.0);
        params.put("SYNTH_ATTACK3", 460.0);
        params.put("SYNTH_HICUT1", 850.0);
        params.put("SYNTH_HICUT2", 1000.0);
        params.put("SYNTH_HICUT3", 1150.0);
        params.put("SYNTH_Q1", 1.5);
        params.put("SYNTH_Q2", 1.5);
        params.put("SYNTH_Q3", 1.5);
        params.put("SYNTH_LEVEL1", 85.0);
        params.put("SYNTH_LEVEL2", 75.0);
        params.put("SYNTH_LEVEL3", 75.0);
        params.put("SYNTH_PAN1", 0.0);
        params.put("SYNTH_PAN2", -60.0);
        params.put("SYNTH_PAN3", 60.0);
        params.put("SYNTH_MIX", 100.0);
        params.put("SYNTH_LEVEL", -9.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("SYNTH_TRACK1", "ENV ONLY");
        enums.put("SYNTH_TRACK2", "ENV ONLY");
        enums.put("SYNTH_TRACK3", "ENV ONLY");
        enums.put("SYNTH_TYPE1", "TRIANGLE");
        enums.put("SYNTH_TYPE2", "SAWTOOTH");
        enums.put("SYNTH_TYPE3", "TRIANGLE");
        enums.put("SYNTH_BYPASSMODE", "MUTE OUT");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.LIVE_CHORDS, false, false, false, false, 2, false,
                SynthVoiceMode.LIVE_CHORD_TRIAD, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SYNTH_CHORD_PAD,
                "Chord-Following Synth Pad",
                Fm9FxProfile.CAT_SYNTH_PAD,
                "Chords & solos — 3-voice Root+3rd+5th ENV ONLY triad pad following live chord changes",
                true,
                "SYNTH",
                1,
                "",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                sync,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "SYNTH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Attack ms", "SYNTH_ATTACK1", 50.0, 900.0, 10.0),
                        MacroKnobSpec.continuous("V2 HiCut", "SYNTH_HICUT2", 300.0, 3500.0, 25.0),
                        MacroKnobSpec.enumKnob("V1 Wave", "SYNTH_TYPE1", CURATED_SYNTH_WAVES)
                ),
                "B",
                0L
        );
    }

    /** 10. Mix Macro — Headphone Stereoizer Width (ENHANCER 1 Modern post-Cab, mono-safe low cut). */
    private static Fm9FxProfile buildHeadphoneStereoizer() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("ENHANCER_WIDTH", 55.0);
        params.put("ENHANCER_DEPTH", 45.0);
        params.put("ENHANCER_LOWCUT", 220.0);
        params.put("ENHANCER_LEVEL", 0.0);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_HP_STEREOIZER,
                "Headphone Stereoizer Width",
                Fm9FxProfile.CAT_HEADPHONE_MIX,
                "Headphones — post-Cab Modern Enhancer with 220 Hz mono bass anchor (never pre-Amp)",
                true,
                "ENHANCER",
                1,
                "Modern",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                Map.of(),
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Type", "ENHANCER_TYPE"),
                        MacroKnobSpec.continuous("Width %", "ENHANCER_WIDTH", 0.0, 100.0, 1.0),
                        MacroKnobSpec.continuous("Depth %", "ENHANCER_DEPTH", 0.0, 100.0, 1.0),
                        MacroKnobSpec.continuous("Low Cut Hz", "ENHANCER_LOWCUT", 80.0, 600.0, 10.0)
                ),
                "",
                0L
        );
    }

    /** 11. Mix Macro — Headphone Cab Room & Cuts (wraps Fm9HeadphoneVoicer in-place on active CAB blocks). */
    private static Fm9FxProfile buildHeadphoneCabMacro() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("CABINET_ROOMMIX", 16.0);
        params.put("CABINET_ROOMSIZE", 10.0);
        params.put("CABINET_DIFFUSION", 50.0);
        params.put("CABINET_AIR", 8.0);
        params.put("CABINET_AIRFREQ", 3000.0);
        params.put("CABINET_HICUT", 6500.0);
        params.put("CABINET_LOCUT", 80.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("CABINET_ROOMSHAPE", "ROOM");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_HP_CAB_MACRO,
                "Headphone Cab Room & Cuts",
                Fm9FxProfile.CAT_HEADPHONE_MIX,
                "Headphones — in-place CAB Room 16%, Air 8%, HiCut 6.5 kHz, LoCut 80 Hz (zero grid changes)",
                true,
                "CAB",
                1,
                "",
                PlacementStrategy.IN_PLACE_ONLY,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Room %", "CABINET_ROOMMIX", 0.0, 40.0, 1.0),
                        MacroKnobSpec.continuous("Air %", "CABINET_AIR", 0.0, 30.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "CABINET_HICUT", 4000.0, 12000.0, 100.0),
                        MacroKnobSpec.continuous("Lo Cut Hz", "CABINET_LOCUT", 40.0, 160.0, 5.0)
                ),
                "",
                0L
        );
    }
}
