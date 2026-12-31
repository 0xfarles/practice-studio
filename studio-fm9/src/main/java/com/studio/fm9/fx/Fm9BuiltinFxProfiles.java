package com.studio.fm9.fx;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.AuxSyncMode;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.MultitapSyncMode;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.SynthVoiceMode;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.fx.Fm9FxProfile.PlacementStrategy;
import com.studio.fm9.fx.Fm9FxProfile.SyncCadence;

/**
 * Compiled, read-only library of 32 FW 13.00 catalog-verified built-in FM9 effect profiles
 * (9 Live Musical Sync showcases &amp; variations + 7 Melodic Lead soloing + 6 Rhythmic Triad Comping
 * + 8 Curated Multitap Delay Lead/Comping/Key-Synced presets + 2 headphone/stereo mix macros)
 * plus 4 role-oriented 4-slot Performance Banks.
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

    // Melodic Lead Soloing (+7)
    public static final String ID_SYNTH_LEAD_TRACKER = "factory-synth-lead-tracker";
    public static final String ID_MICROPITCH_LEAD = "factory-micropitch-lead";
    public static final String ID_OCTAVE_VIOLIN_LEAD = "factory-octave-violin-lead";
    public static final String ID_DUCKING_LEAD_DELAY = "factory-ducking-lead-delay";
    public static final String ID_TAPE_LEAD_DELAY = "factory-tape-lead-delay";
    public static final String ID_SOLO_MID_BOOST = "factory-solo-mid-boost";
    public static final String ID_SINGING_SUSTAINER = "factory-singing-sustainer";

    // Rhythmic Triad Comping (+6)
    public static final String ID_HARMONIC_TREM = "factory-harmonic-trem";
    public static final String ID_AUTO_PANNER = "factory-auto-panner";
    public static final String ID_FUNK_SNAP_COMP = "factory-funk-snap-comp";
    public static final String ID_SCRIPT90_VIBE = "factory-script90-vibe";
    public static final String ID_DUB_PINGPONG = "factory-dub-pingpong";
    public static final String ID_CE2_TRIAD_SPARKLE = "factory-ce2-triad-sparkle";

    // Curated Multitap Delay Showcase — 0% extra CPU on presets with MultDly 1 (+8)
    public static final String ID_MT_HOLDSWORTH_LEAD = "factory-mt-holdsworth-lead";
    public static final String ID_MT_AUTO_SWELL = "factory-mt-auto-swell";
    public static final String ID_MT_DIFFUSED_TAPE = "factory-mt-diffused-tape";
    public static final String ID_MT_CIRCULAR_GROOVE = "factory-mt-circular-groove";
    public static final String ID_MT_TC1210_WIDE = "factory-mt-tc1210-wide";
    public static final String ID_MT_CHORD_COMB = "factory-mt-chord-comb";
    public static final String ID_MT_CHORD_BANDS = "factory-mt-chord-bands";
    public static final String ID_MT_INKEY_BELLS = "factory-mt-inkey-bells";

    // Wave 1 Ultra-Low-CPU Key/Chord-Synced Engines (+5)
    public static final String ID_RESONATOR_RICH_MANUAL = "factory-resonator-rich-manual";
    public static final String ID_FILTER_COMB_MINI = "factory-filter-comb-mini";
    public static final String ID_RINGMOD_HARMONIC = "factory-ringmod-harmonic";
    public static final String ID_RINGMOD_SSB_BELLS = "factory-ringmod-ssb-bells";
    public static final String ID_PEQ_CHORD_SCULPTOR = "factory-peq-chord-sculptor";

    // Headphone / Stereo Mix (+2)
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
            buildResonatorRichManual(),
            buildSynthDrone(),
            buildSynthChordPad(),
            buildSynthLeadTracker(),
            buildMicroPitchLead(),
            buildOctaveViolinLead(),
            buildDuckingLeadDelay(),
            buildTapeLeadDelay(),
            buildSoloMidBoost(),
            buildSingingSustainer(),
            buildHarmonicTrem(),
            buildAutoPanner(),
            buildFunkSnapComp(),
            buildScript90Vibe(),
            buildDubPingPong(),
            buildCe2TriadSparkle(),
            buildMtHoldsworthLead(),
            buildMtAutoSwell(),
            buildMtDiffusedTape(),
            buildMtCircularGroove(),
            buildMtTc1210Wide(),
            buildMtChordComb(),
            buildMtChordBands(),
            buildMtInKeyBells(),
            buildFilterCombMini(),
            buildRingModHarmonic(),
            buildRingModSsbBells(),
            buildPeqChordSculptor(),
            buildHeadphoneStereoizer(),
            buildHeadphoneCabMacro()
    );

    private static final Fm9FxPerformanceBank DEFAULT_BANK = new Fm9FxPerformanceBank(
            Fm9FxProfile.CURRENT_SCHEMA_VERSION,
            "default-sync-fx-bank",
            "Sync Key Bank",
            List.of(
                    new BankSlotBinding(0, "Harm", ID_TWIN_DIATONIC, "A"),
                    new BankSlotBinding(1, "Shim", ID_HARP_SHIMMER, "B"),
                    new BankSlotBinding(2, "Arp", ID_SPACE_ARP, "C"),
                    new BankSlotBinding(3, "Reso", ID_RESONATOR_HALO, "A")
            )
    );

    private static final Fm9FxPerformanceBank MELODIC_LEAD_BANK = new Fm9FxPerformanceBank(
            Fm9FxProfile.CURRENT_SCHEMA_VERSION,
            "melodic-lead-bank",
            "Melodic Lead Bank",
            List.of(
                    new BankSlotBinding(0, "Boost", ID_SOLO_MID_BOOST, "A"),
                    new BankSlotBinding(1, "Duck", ID_DUCKING_LEAD_DELAY, "A"),
                    new BankSlotBinding(2, "Wide", ID_MICROPITCH_LEAD, "A"),
                    new BankSlotBinding(3, "SynLd", ID_SYNTH_LEAD_TRACKER, "A")
            )
    );

    private static final Fm9FxPerformanceBank TRIAD_COMPING_BANK = new Fm9FxPerformanceBank(
            Fm9FxProfile.CURRENT_SCHEMA_VERSION,
            "triad-comping-bank",
            "Triad Comping Bank",
            List.of(
                    new BankSlotBinding(0, "Snap", ID_FUNK_SNAP_COMP, "A"),
                    new BankSlotBinding(1, "Trem", ID_HARMONIC_TREM, "A"),
                    new BankSlotBinding(2, "Vibe", ID_SCRIPT90_VIBE, "A"),
                    new BankSlotBinding(3, "Ping", ID_DUB_PINGPONG, "A")
            )
    );

    private static final Fm9FxPerformanceBank MULTITAP_BANK = new Fm9FxPerformanceBank(
            Fm9FxProfile.CURRENT_SCHEMA_VERSION,
            "multitap-showcase-bank",
            "Multitap Bank",
            List.of(
                    new BankSlotBinding(0, "Holds", ID_MT_HOLDSWORTH_LEAD, "A"),
                    new BankSlotBinding(1, "Swell", ID_MT_AUTO_SWELL, "B"),
                    new BankSlotBinding(2, "Circ", ID_MT_CIRCULAR_GROOVE, "C"),
                    new BankSlotBinding(3, "CombK", ID_MT_CHORD_COMB, "D")
            )
    );

    private static final List<Fm9FxPerformanceBank> BUILTIN_BANKS = List.of(
            DEFAULT_BANK,
            MELODIC_LEAD_BANK,
            TRIAD_COMPING_BANK,
            MULTITAP_BANK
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

    public static Fm9FxPerformanceBank melodicLeadBank() {
        return MELODIC_LEAD_BANK;
    }

    public static Fm9FxPerformanceBank triadCompingBank() {
        return TRIAD_COMPING_BANK;
    }

    public static Fm9FxPerformanceBank multitapShowcaseBank() {
        return MULTITAP_BANK;
    }

    public static List<Fm9FxPerformanceBank> builtinBanks() {
        return BUILTIN_BANKS;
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

    /** 10. Melodic Lead — Real-Time Melody-Tracking Synth Horn / Flute (SYNTH 1 PITCH+ENV). */
    private static Fm9FxProfile buildSynthLeadTracker() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("SYNTH_SHIFT1", 0.0);
        params.put("SYNTH_SHIFT2", 0.0);
        params.put("SYNTH_DETUNE2", 6.0);
        params.put("SYNTH_ATTACK1", 35.0);
        params.put("SYNTH_ATTACK2", 45.0);
        params.put("SYNTH_HICUT1", 1450.0);
        params.put("SYNTH_HICUT2", 1750.0);
        params.put("SYNTH_Q1", 1.4);
        params.put("SYNTH_Q2", 1.4);
        params.put("SYNTH_LEVEL1", 95.0);
        params.put("SYNTH_LEVEL2", 72.0);
        params.put("SYNTH_LEVEL3", 0.0);
        params.put("SYNTH_PAN1", -25.0);
        params.put("SYNTH_PAN2", 25.0);
        params.put("SYNTH_MIX", 100.0);
        params.put("SYNTH_LEVEL", -6.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("SYNTH_TRACK1", "PITCH+ENV");
        enums.put("SYNTH_TRACK2", "PITCH+ENV");
        enums.put("SYNTH_TRACK3", "OFF");
        enums.put("SYNTH_TYPE1", "TRIANGLE");
        enums.put("SYNTH_TYPE2", "SAWTOOTH");
        enums.put("SYNTH_BYPASSMODE", "MUTE OUT");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SYNTH_LEAD_TRACKER,
                "Synth Lead Tracker (Horn)",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — real-time PITCH+ENV horn/flute voice blending smoothly behind your dry lead",
                true,
                "SYNTH",
                1,
                "",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "SYNTH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("HiCut Hz", "SYNTH_HICUT1", 400.0, 5000.0, 50.0),
                        MacroKnobSpec.continuous("Attack ms", "SYNTH_ATTACK1", 5.0, 250.0, 5.0),
                        MacroKnobSpec.enumKnob("V2 Wave", "SYNTH_TYPE2", CURATED_SYNTH_WAVES)
                ),
                "C",
                0L
        );
    }

    /** 11. Melodic Lead — Studio Micro-Pitch Stereo Lead (H3000-style -9/+9 ct Dual Detune). */
    private static Fm9FxProfile buildMicroPitchLead() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_DETUNE1", -9.0);
        params.put("PITCH_DETUNE2", 9.0);
        params.put("PITCH_TIME1", 12.0);
        params.put("PITCH_TIME2", 18.0);
        params.put("PITCH_LEVEL1", 100.0);
        params.put("PITCH_LEVEL2", 100.0);
        params.put("PITCH_PAN1", -100.0);
        params.put("PITCH_PAN2", 100.0);
        params.put("PITCH_HPFREQ", 140.0);
        params.put("PITCH_LPFREQ", 6800.0);
        params.put("PITCH_MIX", 100.0);
        params.put("PITCH_LEVEL", -7.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_KILLDRY", "ON");
        enums.put("PITCH_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MICROPITCH_LEAD,
                "Micro-Pitch Stereo Lead (H3000)",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — classic -9/+9 ct micro-detuned wide stereo doubling with 12/18 ms Haas spread",
                true,
                "PITCH",
                1,
                "Dual Detune",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Detune L", "PITCH_DETUNE1", -25.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Detune R", "PITCH_DETUNE2", 0.0, 25.0, 0.5),
                        MacroKnobSpec.continuous("Time L ms", "PITCH_TIME1", 0.0, 40.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "PITCH_LPFREQ", 2500.0, 12000.0, 100.0)
                ),
                "A",
                0L
        );
    }

    /** 12. Melodic Lead — Octave-Up Violin Lead (Dual Diatonic +8ve with warm 5.5 kHz hi-cut). */
    private static Fm9FxProfile buildOctaveViolinLead() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PITCH_LEVEL1", 100.0);
        params.put("PITCH_LEVEL2", 0.0);
        params.put("PITCH_DETUNE1", 5.0);
        params.put("PITCH_DELAY1", 14.0);
        params.put("PITCH_PAN1", 0.0);
        params.put("PITCH_GLIDE", 12.0);
        params.put("PITCH_HPFREQ", 150.0);
        params.put("PITCH_LPFREQ", 5500.0);
        params.put("PITCH_MIX", 38.0);
        params.put("PITCH_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PITCH_SOURCE", "INPUT 1");
        enums.put("PITCH_TRACKMODE", "NOTES");
        enums.put("PITCH_HARM1", "8");
        enums.put("PITCH_HARM2", "1");
        enums.put("PITCH_TEMPERAMENT", "JUST");
        enums.put("PITCH_FORMANT", "ON");
        enums.put("PITCH_KILLDRY", "OFF");
        enums.put("PITCH_BYPASSMODE", "THRU");

        DynamicSyncBinding sync = new DynamicSyncBinding(
                SyncCadence.SMART_CHORDS, true, true, false, false, 2, false, SynthVoiceMode.NONE, false);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_OCTAVE_VIOLIN_LEAD,
                "Octave-Up Violin Lead",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — singing +1 octave upper voice with Formant ON & smooth 5.5 kHz hi-cut",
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
                        MacroKnobSpec.continuous("Mix %", "PITCH_MIX", 10.0, 65.0, 1.0),
                        MacroKnobSpec.continuous("Glide ms", "PITCH_GLIDE", 1.0, 80.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "PITCH_LPFREQ", 2000.0, 10000.0, 100.0)
                ),
                "D",
                0L
        );
    }

    /** 13. Melodic Lead — Ducking Stereo Lead Delay (stays clean during fast lines, blooms on phrase ends). */
    private static Fm9FxProfile buildDuckingLeadDelay() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("DELAY_RATIO", 75.0);
        params.put("DELAY_FEED", 32.0);
        params.put("DELAY_LOCUT", 140.0);
        params.put("DELAY_HICUT", 4800.0);
        params.put("DELAY_ATTEN", 12.0);
        params.put("DELAY_THRESH", -35.0);
        params.put("DELAY_RELEASE", 160.0);
        params.put("DELAY_SPREAD", 80.0);
        params.put("DELAY_MIX", 100.0);
        params.put("DELAY_LEVEL", -6.5);
        params.put("DELAY_KILLDRY", 1.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("DELAY_TEMPO", "1/8 DOT");
        enums.put("DELAY_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_DUCKING_LEAD_DELAY,
                "Ducking Stereo Lead Delay",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — tempo-synced 1/8 DOT repeats duck cleanly while picking and bloom between phrases",
                true,
                "DELAY",
                1,
                "Ducking Delay",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tempo", "DELAY_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Feed %", "DELAY_FEED", 5.0, 75.0, 1.0),
                        MacroKnobSpec.continuous("Duck dB", "DELAY_ATTEN", 0.0, 30.0, 0.5),
                        MacroKnobSpec.continuous("Hi Cut Hz", "DELAY_HICUT", 1500.0, 10000.0, 100.0),
                        MacroKnobSpec.continuous("Level dB", "DELAY_LEVEL", -20.0, 3.0, 0.5)
                ),
                "A",
                0L
        );
    }

    /** 14. Melodic Lead — Warm Stereo Tape Lead Delay (dark 3.2 kHz repeats with gentle tape flutter). */
    private static Fm9FxProfile buildTapeLeadDelay() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("DELAY_RATIO", 75.0);
        params.put("DELAY_FEED", 32.0);
        params.put("DELAY_LOCUT", 150.0);
        params.put("DELAY_HICUT", 3200.0);
        params.put("DELAY_DEPTH1", 14.0);
        params.put("DELAY_RATE1", 0.55);
        params.put("DELAY_SPREAD", 75.0);
        params.put("DELAY_MIX", 100.0);
        params.put("DELAY_LEVEL", -7.0);
        params.put("DELAY_KILLDRY", 1.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("DELAY_TEMPO", "1/8 DOT");
        enums.put("DELAY_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_TAPE_LEAD_DELAY,
                "Warm Stereo Tape Lead",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — warm 3.2 kHz Stereo Tape repeats with subtle modulation that never fight your tone",
                true,
                "DELAY",
                1,
                "Stereo Tape",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tempo", "DELAY_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Feed %", "DELAY_FEED", 5.0, 75.0, 1.0),
                        MacroKnobSpec.continuous("Mod %", "DELAY_DEPTH1", 0.0, 50.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "DELAY_HICUT", 1200.0, 8000.0, 100.0),
                        MacroKnobSpec.continuous("Level dB", "DELAY_LEVEL", -20.0, 3.0, 0.5)
                ),
                "B",
                0L
        );
    }

    /** 15. Melodic Lead — Solo Mid-Push & Boost (post-Cab Peaking Filter: +3 dB lift & +2.5 dB @ 800 Hz). */
    private static Fm9FxProfile buildSoloMidBoost() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("FILTER_FREQ", 800.0);
        params.put("FILTER_Q", 1.2);
        params.put("FILTER_GAIN", 2.5);
        params.put("FILTER_LEVEL", 3.0);
        params.put("FILTER_LOWCUT", 90.0);
        params.put("FILTER_HICUT", 6500.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("FILTER_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SOLO_MID_BOOST,
                "Solo Mid-Push & Boost",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — clean +3 dB post-Cab solo lift with vocal +2.5 dB mid hump @ 800 Hz (~1.5% CPU)",
                true,
                "FILTER",
                1,
                "Peaking",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Boost dB", "FILTER_LEVEL", 0.0, 8.0, 0.5),
                        MacroKnobSpec.continuous("Mid dB", "FILTER_GAIN", -3.0, 8.0, 0.5),
                        MacroKnobSpec.continuous("Freq Hz", "FILTER_FREQ", 400.0, 2200.0, 25.0),
                        MacroKnobSpec.continuous("Q", "FILTER_Q", 0.4, 3.5, 0.1)
                ),
                "A",
                0L
        );
    }

    /** 16. Melodic Lead — Singing Lead Sustainer (pre-Amp Optical Compressor with 75% parallel blend). */
    private static Fm9FxProfile buildSingingSustainer() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("COMP_SUSTAIN", 5.5);
        params.put("COMP_ATTACK", 18.0);
        params.put("COMP_RELEASE", 160.0);
        params.put("COMP_MIX", 75.0);
        params.put("COMP_LEVEL", 1.5);
        params.put("COMP_LOWCUT", 80.0);
        params.put("COMP_TONE", 5.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("COMP_KNEE", "SOFT");
        enums.put("COMP_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SINGING_SUSTAINER,
                "Singing Lead Sustainer",
                Fm9FxProfile.CAT_LEAD,
                "Melodic solos — pre-Amp Optical sustain with 75% mix so pick attack stays expressive",
                true,
                "COMP",
                1,
                "Optical Compressor",
                PlacementStrategy.SERIAL_PRE_AMP,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Sustain", "COMP_SUSTAIN", 0.0, 10.0, 0.25),
                        MacroKnobSpec.continuous("Mix %", "COMP_MIX", 20.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Attack ms", "COMP_ATTACK", 1.0, 60.0, 1.0),
                        MacroKnobSpec.continuous("Level dB", "COMP_LEVEL", -6.0, 8.0, 0.5)
                ),
                "A",
                0L
        );
    }

    /** 17. Triad Comping — Tempo-Locked Harmonic Tremolo Groove (swirling low/high phase-split pulse). */
    private static Fm9FxProfile buildHarmonicTrem() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("TREMOLO_DEPTH", 62.0);
        params.put("TREMOLO_XOVER", 650.0);
        params.put("TREMOLO_DUCKING", 1.5);
        params.put("TREMOLO_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("TREMOLO_TEMPO", "1/8");
        enums.put("TREMOLO_LFOTYPE", "SINE");
        enums.put("TREMOLO_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_HARMONIC_TREM,
                "Harmonic Tremolo Groove",
                Fm9FxProfile.CAT_COMPING,
                "Triad comping — lush brownface Harmonic Tremolo locked to Sync BPM 1/8th notes (~1.5% CPU)",
                true,
                "TREMOLO",
                1,
                "Harmonic Trem",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tempo", "TREMOLO_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Depth %", "TREMOLO_DEPTH", 10.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Xover Hz", "TREMOLO_XOVER", 250.0, 1600.0, 25.0),
                        MacroKnobSpec.continuous("Ducking", "TREMOLO_DUCKING", 0.0, 10.0, 0.25)
                ),
                "A",
                0L
        );
    }

    /** 18. Triad Comping — Stereo 1/8 Auto-Panner (wide Rhodes-style rhythmic sway in headphones). */
    private static Fm9FxProfile buildAutoPanner() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("TREMOLO_DEPTH", 65.0);
        params.put("TREMOLO_WIDTH", 100.0);
        params.put("TREMOLO_DUCKING", 1.0);
        params.put("TREMOLO_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("TREMOLO_TEMPO", "1/8");
        enums.put("TREMOLO_LFOTYPE", "SINE");
        enums.put("TREMOLO_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_AUTO_PANNER,
                "Stereo 1/8 Auto-Panner",
                Fm9FxProfile.CAT_COMPING,
                "Triad comping — tempo-locked Rhodes stereo L/R sweep leaving space down the center (~1.5% CPU)",
                true,
                "TREMOLO",
                1,
                "Panner",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tempo", "TREMOLO_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Depth %", "TREMOLO_DEPTH", 10.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Width %", "TREMOLO_WIDTH", 25.0, 200.0, 5.0),
                        MacroKnobSpec.continuous("Ducking", "TREMOLO_DUCKING", 0.0, 10.0, 0.25)
                ),
                "B",
                0L
        );
    }

    /** 19. Triad Comping — Funk Snap Triad Comp (fast-attack Dynami-Comp Modern for snappy chord stabs). */
    private static Fm9FxProfile buildFunkSnapComp() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("COMP_SUSTAIN", 4.5);
        params.put("COMP_ATTACK", 8.0);
        params.put("COMP_RELEASE", 85.0);
        params.put("COMP_MIX", 70.0);
        params.put("COMP_LEVEL", 1.0);
        params.put("COMP_LOWCUT", 90.0);
        params.put("COMP_TONE", 6.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("COMP_KNEE", "MED-HARD");
        enums.put("COMP_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_FUNK_SNAP_COMP,
                "Funk Snap Triad Comp",
                Fm9FxProfile.CAT_COMPING,
                "Triad comping — punchy Nile-Rodgers / funk transient snap with 70% parallel blend (~3% CPU)",
                true,
                "COMP",
                1,
                "Dynami-Comp Modern",
                PlacementStrategy.SERIAL_PRE_AMP,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Sustain", "COMP_SUSTAIN", 0.0, 10.0, 0.25),
                        MacroKnobSpec.continuous("Attack ms", "COMP_ATTACK", 1.0, 40.0, 0.5),
                        MacroKnobSpec.continuous("Mix %", "COMP_MIX", 20.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Tone", "COMP_TONE", 0.0, 10.0, 0.25)
                ),
                "B",
                0L
        );
    }

    /** 20. Triad Comping — Tempo-Locked Script 90 Vibe (slow 1/2-note psychedelic sweep). */
    private static Fm9FxProfile buildScript90Vibe() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PHASER_DEPTH", 5.5);
        params.put("PHASER_FEEDBACK", 25.0);
        params.put("PHASER_MIX", 45.0);
        params.put("PHASER_TONE", 0.5);
        params.put("PHASER_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PHASER_TEMPO", "1/2");
        enums.put("PHASER_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_SCRIPT90_VIBE,
                "Tempo-Locked Script 90 Vibe",
                Fm9FxProfile.CAT_COMPING,
                "Triad comping — classic 4-stage Script 90 sweep locked to Sync BPM 1/2-note pulse (~3% CPU)",
                true,
                "PHASER",
                1,
                "Script 90",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tempo", "PHASER_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Depth", "PHASER_DEPTH", 0.5, 10.0, 0.25),
                        MacroKnobSpec.continuous("Mix %", "PHASER_MIX", 10.0, 80.0, 2.0),
                        MacroKnobSpec.continuous("Feed %", "PHASER_FEEDBACK", -70.0, 70.0, 2.0)
                ),
                "A",
                0L
        );
    }

    /** 21. Triad Comping — Dub / Counterpoint Ping-Pong (band-passed 1/8 DOT stabs bouncing L↔R). */
    private static Fm9FxProfile buildDubPingPong() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("DELAY_RATIO", 100.0);
        params.put("DELAY_FEED", 24.0);
        params.put("DELAY_LOCUT", 250.0);
        params.put("DELAY_HICUT", 3500.0);
        params.put("DELAY_SPREAD", 100.0);
        params.put("DELAY_MIX", 100.0);
        params.put("DELAY_LEVEL", -7.5);
        params.put("DELAY_KILLDRY", 1.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("DELAY_TEMPO", "1/8 DOT");
        enums.put("DELAY_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_DUB_PINGPONG,
                "Dub / Counterpoint Ping-Pong",
                Fm9FxProfile.CAT_COMPING,
                "Triad comping — tight 1/8 DOT band-passed repeats bouncing L↔R for syncopated chord stabs",
                true,
                "DELAY",
                1,
                "Ping-Pong",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tempo", "DELAY_TEMPO", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Feed %", "DELAY_FEED", 5.0, 65.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "DELAY_HICUT", 1200.0, 8000.0, 100.0),
                        MacroKnobSpec.continuous("Level dB", "DELAY_LEVEL", -20.0, 3.0, 0.5)
                ),
                "C",
                0L
        );
    }

    /** 22. Triad Comping — CE-2 Triad Sparkle (lush analog shimmer for clean/edge-of-breakup triads). */
    private static Fm9FxProfile buildCe2TriadSparkle() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("CHORUS_RATE", 0.85);
        params.put("CHORUS_DEPTH", 45.0);
        params.put("CHORUS_MIX", 42.0);
        params.put("CHORUS_LOWCUT", 140.0);
        params.put("CHORUS_HICUT", 6500.0);
        params.put("CHORUS_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("CHORUS_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_CE2_TRIAD_SPARKLE,
                "CE-2 Triad Sparkle",
                Fm9FxProfile.CAT_COMPING,
                "Triad comping — warm Japan CE-2 shimmer with 140 Hz low-cut so bass notes stay punchy (~3.5% CPU)",
                true,
                "CHORUS",
                1,
                "Japan CE-2",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Rate Hz", "CHORUS_RATE", 0.1, 4.0, 0.05),
                        MacroKnobSpec.continuous("Depth %", "CHORUS_DEPTH", 5.0, 90.0, 2.0),
                        MacroKnobSpec.continuous("Mix %", "CHORUS_MIX", 10.0, 80.0, 2.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "CHORUS_HICUT", 2000.0, 12000.0, 100.0)
                ),
                "A",
                0L
        );
    }

    /** 23. Multitap Lead — Allan Holdsworth Ducked Lead Cloud (A.H. Lead Long, 0% extra CPU on MultDly presets). */
    private static Fm9FxProfile buildMtHoldsworthLead() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_DIFFMIX", 55.0);
        params.put("MULTITAP_DIFFTIME", 50.0);
        params.put("MULTITAP_FEEDBACK", 30.0);
        params.put("MULTITAP_LOWCUT", 150.0);
        params.put("MULTITAP_HIGHCUT", 4800.0);
        params.put("MULTITAP_ATTEN", 10.0);
        params.put("MULTITAP_THRESH", -34.0);
        params.put("MULTITAP_RELEASE", 180.0);
        params.put("MULTITAP_MSTRDEPTH", 30.0);
        params.put("MULTITAP_MIX", 100.0);
        params.put("MULTITAP_LEVEL", -6.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_KILLDRY", "ON");
        enums.put("MULTITAP_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_HOLDSWORTH_LEAD,
                "Holdsworth Ducked Lead Cloud",
                Fm9FxProfile.CAT_LEAD,
                "Multitap Lead — legendary 4-tap diffused stereo cloud that ducks during fast legato and blooms on held notes",
                true,
                "MULTITAP",
                1,
                "A.H. Lead Long",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 10.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Duck dB", "MULTITAP_ATTEN", 0.0, 28.0, 0.5),
                        MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 75.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1500.0, 10000.0, 100.0)
                ),
                "A",
                0L
        );
    }

    /** 24. Multitap Lead — Auto-Swell Violin Cloud (A.H. Swell Long, built-in envelope swell without a pedal). */
    private static Fm9FxProfile buildMtAutoSwell() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_ENVTHRESH", -45.0);
        params.put("MULTITAP_ENVATTACK", 320.0);
        params.put("MULTITAP_ENVRELEASE", 250.0);
        params.put("MULTITAP_DIFFMIX", 75.0);
        params.put("MULTITAP_DIFFTIME", 65.0);
        params.put("MULTITAP_FEEDBACK", 38.0);
        params.put("MULTITAP_LOWCUT", 160.0);
        params.put("MULTITAP_HIGHCUT", 4200.0);
        params.put("MULTITAP_MSTRDEPTH", 35.0);
        params.put("MULTITAP_MIX", 46.0);
        params.put("MULTITAP_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_KILLDRY", "OFF");
        enums.put("MULTITAP_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_AUTO_SWELL,
                "Auto-Swell Violin Cloud (No Pedal)",
                Fm9FxProfile.CAT_LEAD,
                "Multitap Lead — envelope auto-swell + 75% diffusion turns held melody notes into bowed string swells",
                true,
                "MULTITAP",
                1,
                "A.H. Swell Long",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Swell ms", "MULTITAP_ENVATTACK", 40.0, 1200.0, 10.0),
                        MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 15.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 75.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1500.0, 9000.0, 100.0)
                ),
                "B",
                0L
        );
    }

    /** 25. Multitap Lead — Tempo-Synced Diffused Cloud (Quad Diffusor locked to Sync BPM 1/8..1/4 DOT). */
    private static Fm9FxProfile buildMtDiffusedTape() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_PAN1", -85.0);
        params.put("MULTITAP_PAN2", 85.0);
        params.put("MULTITAP_PAN3", -45.0);
        params.put("MULTITAP_PAN4", 45.0);
        params.put("MULTITAP_DIFFMIX", 60.0);
        params.put("MULTITAP_DIFFTIME", 55.0);
        params.put("MULTITAP_FEEDBACK", 34.0);
        params.put("MULTITAP_LOWCUT", 150.0);
        params.put("MULTITAP_HIGHCUT", 3400.0);
        params.put("MULTITAP_MSTRDEPTH", 28.0);
        params.put("MULTITAP_ATTEN", 8.0);
        params.put("MULTITAP_THRESH", -36.0);
        params.put("MULTITAP_MIX", 100.0);
        params.put("MULTITAP_LEVEL", -6.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_TEMPO1", "1/8");
        enums.put("MULTITAP_TEMPO2", "1/8 DOT");
        enums.put("MULTITAP_TEMPO3", "1/4");
        enums.put("MULTITAP_TEMPO4", "1/4 DOT");
        enums.put("MULTITAP_KILLDRY", "ON");
        enums.put("MULTITAP_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_DIFFUSED_TAPE,
                "Tempo-Synced Diffused Cloud",
                Fm9FxProfile.CAT_LEAD,
                "Multitap Lead — dark 3.4 kHz 4-tap cascading wash locked to Sync BPM with gentle ducking",
                true,
                "MULTITAP",
                1,
                "Quad Diffusor",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tap 1", "MULTITAP_TEMPO1", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 75.0, 1.0),
                        MacroKnobSpec.continuous("Mod %", "MULTITAP_MSTRDEPTH", 0.0, 80.0, 2.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1200.0, 8000.0, 100.0)
                ),
                "A",
                0L
        );
    }

    /** 26. Multitap Comping — Lexicon Circular Triad Groove (Circular Delays locked to Sync BPM). */
    private static Fm9FxProfile buildMtCircularGroove() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_PAN1", -100.0);
        params.put("MULTITAP_PAN2", -35.0);
        params.put("MULTITAP_PAN3", 35.0);
        params.put("MULTITAP_PAN4", 100.0);
        params.put("MULTITAP_DIFFMIX", 15.0);
        params.put("MULTITAP_FEEDBACK", 28.0);
        params.put("MULTITAP_LOWCUT", 180.0);
        params.put("MULTITAP_HIGHCUT", 4500.0);
        params.put("MULTITAP_MIX", 100.0);
        params.put("MULTITAP_LEVEL", -7.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_TEMPO1", "1/16");
        enums.put("MULTITAP_TEMPO2", "1/8");
        enums.put("MULTITAP_TEMPO3", "1/8 DOT");
        enums.put("MULTITAP_TEMPO4", "1/4");
        enums.put("MULTITAP_KILLDRY", "ON");
        enums.put("MULTITAP_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_CIRCULAR_GROOVE,
                "Lexicon Circular Triad Groove",
                Fm9FxProfile.CAT_COMPING,
                "Multitap Comping — 4 tempo-locked echoes sweeping L → C → R around your triad stabs",
                true,
                "MULTITAP",
                1,
                "Circular Delays",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.enumKnob("Tap 1", "MULTITAP_TEMPO1", CURATED_TEMPOS),
                        MacroKnobSpec.enumKnob("Tap 2", "MULTITAP_TEMPO2", CURATED_TEMPOS),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 70.0, 1.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1500.0, 9000.0, 100.0),
                        MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 10.0, 100.0, 2.0)
                ),
                "C",
                0L
        );
    }

    /** 27. Multitap Comping — TC 1210 Wide Triad Expander (classic 80s studio stereo chorus-expander). */
    private static Fm9FxProfile buildMtTc1210Wide() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_LOWCUT", 140.0);
        params.put("MULTITAP_HIGHCUT", 7500.0);
        params.put("MULTITAP_MSTRDEPTH", 45.0);
        params.put("MULTITAP_MSTRRATE", 35.0);
        params.put("MULTITAP_DIFFMIX", 12.0);
        params.put("MULTITAP_MIX", 42.0);
        params.put("MULTITAP_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_KILLDRY", "OFF");
        enums.put("MULTITAP_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_TC1210_WIDE,
                "TC 1210 Wide Triad Expander",
                Fm9FxProfile.CAT_COMPING,
                "Multitap Comping — studio 4-voice TC 1210 spatial chorus adding lush stereo width without rhythm wash",
                true,
                "MULTITAP",
                1,
                "1210",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.NONE,
                List.of(
                        MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 10.0, 80.0, 2.0),
                        MacroKnobSpec.continuous("Mod Depth", "MULTITAP_MSTRDEPTH", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Mod Rate", "MULTITAP_MSTRRATE", 5.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 2500.0, 14000.0, 100.0)
                ),
                "B",
                0L
        );
    }

    /** 28. Multitap Sync Key — Chord-Tuned Comb Echoes (COMBTIME1..4 live-tracked to active chord tones!). */
    private static Fm9FxProfile buildMtChordComb() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_MSTRCOMBTIME", 100.0);
        params.put("MULTITAP_MSTRCOMBGAIN", 100.0);
        params.put("MULTITAP_COMBGAIN1", 72.0);
        params.put("MULTITAP_COMBGAIN2", 72.0);
        params.put("MULTITAP_COMBGAIN3", 70.0);
        params.put("MULTITAP_COMBGAIN4", 68.0);
        params.put("MULTITAP_PAN1", -90.0);
        params.put("MULTITAP_PAN2", -30.0);
        params.put("MULTITAP_PAN3", 30.0);
        params.put("MULTITAP_PAN4", 90.0);
        params.put("MULTITAP_DIFFMIX", 30.0);
        params.put("MULTITAP_FEEDBACK", 30.0);
        params.put("MULTITAP_LOWCUT", 120.0);
        params.put("MULTITAP_HIGHCUT", 5200.0);
        params.put("MULTITAP_MIX", 100.0);
        params.put("MULTITAP_LEVEL", -6.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_COMBTYPE", "FEEDBACK");
        enums.put("MULTITAP_TEMPO1", "1/8");
        enums.put("MULTITAP_TEMPO2", "1/8 DOT");
        enums.put("MULTITAP_TEMPO3", "1/4");
        enums.put("MULTITAP_TEMPO4", "1/4 DOT");
        enums.put("MULTITAP_KILLDRY", "ON");
        enums.put("MULTITAP_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_CHORD_COMB,
                "Chord-Tuned Comb Echoes (Key Sync)",
                Fm9FxProfile.CAT_COMPING,
                "Key-Synced Multitap — 4 comb resonators tuned live to Root/3rd/5th/7th (0% extra CPU on MultDly presets)",
                true,
                "MULTITAP",
                1,
                "Comb Filter Delay",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.multitap(SyncCadence.LIVE_CHORDS, MultitapSyncMode.COMB_TIME),
                List.of(
                        MacroKnobSpec.continuous("Comb Gain", "MULTITAP_MSTRCOMBGAIN", -100.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 70.0, 1.0),
                        MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 10.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1500.0, 10000.0, 100.0)
                ),
                "D",
                0L
        );
    }

    /** 29. Multitap Sync Key — Chord-Singing Filter Echoes (FREQ1..4 bandpass taps tuned live to active chord!). */
    private static Fm9FxProfile buildMtChordBands() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_MSTRFREQ", 1.0);
        params.put("MULTITAP_MSTRQ", 1.0);
        params.put("MULTITAP_Q1", 4.5);
        params.put("MULTITAP_Q2", 4.5);
        params.put("MULTITAP_Q3", 4.5);
        params.put("MULTITAP_Q4", 4.5);
        params.put("MULTITAP_PAN1", -90.0);
        params.put("MULTITAP_PAN2", -35.0);
        params.put("MULTITAP_PAN3", 35.0);
        params.put("MULTITAP_PAN4", 90.0);
        params.put("MULTITAP_DIFFMIX", 25.0);
        params.put("MULTITAP_FEEDBACK", 34.0);
        params.put("MULTITAP_LOWCUT", 140.0);
        params.put("MULTITAP_HIGHCUT", 6500.0);
        params.put("MULTITAP_MIX", 100.0);
        params.put("MULTITAP_LEVEL", -5.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_TEMPO1", "1/8");
        enums.put("MULTITAP_TEMPO2", "1/8 DOT");
        enums.put("MULTITAP_TEMPO3", "1/4");
        enums.put("MULTITAP_TEMPO4", "1/4 DOT");
        enums.put("MULTITAP_KILLDRY", "ON");
        enums.put("MULTITAP_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_CHORD_BANDS,
                "Chord-Singing Filter Echoes (Key Sync)",
                Fm9FxProfile.CAT_COMPING,
                "Key-Synced Multitap — 4 resonant bandpass taps tuned live to Root/3rd/5th/7th vocal overtones",
                true,
                "MULTITAP",
                1,
                "Quad Tap Band Delay",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.multitap(SyncCadence.LIVE_CHORDS, MultitapSyncMode.BAND_FREQ),
                List.of(
                        MacroKnobSpec.continuous("Filter Q", "MULTITAP_MSTRQ", 0.3, 4.0, 0.1),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 75.0, 1.0),
                        MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 10.0, 100.0, 2.0),
                        MacroKnobSpec.enumKnob("Tap 1", "MULTITAP_TEMPO1", CURATED_TEMPOS)
                ),
                "D",
                0L
        );
    }

    /** 30. Multitap Sync Key — Glassy In-Key Bell Echoes (Pealing Bells RINGFREQ1..4 tuned live to chord tones!). */
    private static Fm9FxProfile buildMtInKeyBells() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("MULTITAP_MSTRRINGFREQ", 100.0);
        params.put("MULTITAP_MSTRRINGMIX", 100.0);
        params.put("MULTITAP_RINGMIX1", 38.0);
        params.put("MULTITAP_RINGMIX2", 38.0);
        params.put("MULTITAP_RINGMIX3", 35.0);
        params.put("MULTITAP_RINGMIX4", 35.0);
        params.put("MULTITAP_PAN1", -85.0);
        params.put("MULTITAP_PAN2", 85.0);
        params.put("MULTITAP_PAN3", -40.0);
        params.put("MULTITAP_PAN4", 40.0);
        params.put("MULTITAP_DIFFMIX", 45.0);
        params.put("MULTITAP_FEEDBACK", 30.0);
        params.put("MULTITAP_LOWCUT", 200.0);
        params.put("MULTITAP_HIGHCUT", 5500.0);
        params.put("MULTITAP_ATTEN", 10.0);
        params.put("MULTITAP_THRESH", -35.0);
        params.put("MULTITAP_MIX", 100.0);
        params.put("MULTITAP_LEVEL", -7.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("MULTITAP_TEMPO1", "1/8 DOT");
        enums.put("MULTITAP_TEMPO2", "1/4");
        enums.put("MULTITAP_TEMPO3", "1/4 DOT");
        enums.put("MULTITAP_TEMPO4", "1/2");
        enums.put("MULTITAP_KILLDRY", "ON");
        enums.put("MULTITAP_BYPASSMODE", "MUTE FX IN");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_MT_INKEY_BELLS,
                "Glassy In-Key Bell Echoes (Key Sync)",
                Fm9FxProfile.CAT_LEAD,
                "Key-Synced Multitap — 4 harmonic ring-mod bells locked live to Root/5th/8ve/+3rd with lead ducking",
                true,
                "MULTITAP",
                1,
                "Pealing Bells",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.multitap(SyncCadence.LIVE_CHORDS, MultitapSyncMode.RING_FREQ),
                List.of(
                        MacroKnobSpec.continuous("Bell Mix %", "MULTITAP_MSTRRINGMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 70.0, 1.0),
                        MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Duck dB", "MULTITAP_ATTEN", 0.0, 28.0, 0.5),
                        MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1500.0, 10000.0, 100.0)
                ),
                "D",
                0L
        );
    }

    /** Wave 1 — Rich Jazz / Sus Resonator (MANUAL mode: 4 independent strings tracking all 27 chord qualities). */
    private static Fm9FxProfile buildResonatorRichManual() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("RESONATOR_MASTERFREQ", 1.0);
        params.put("RESONATOR_FDBK1", -76.0);
        params.put("RESONATOR_FDBK2", -76.0);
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
        params.put("RESONATOR_LEVEL3", 92.0);
        params.put("RESONATOR_LEVEL4", 88.0);
        params.put("RESONATOR_PAN1", -80.0);
        params.put("RESONATOR_PAN2", -35.0);
        params.put("RESONATOR_PAN3", 35.0);
        params.put("RESONATOR_PAN4", 80.0);
        params.put("RESONATOR_MASTERPAN", 100.0);
        params.put("RESONATOR_MIX", 100.0);
        params.put("RESONATOR_LEVEL", -7.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("RESONATOR_MODE", "MANUAL");
        enums.put("RESONATOR_INPUTMODE", "MONO");
        enums.put("RESONATOR_LOC1", "PRE");
        enums.put("RESONATOR_LOC2", "PRE");
        enums.put("RESONATOR_LOC3", "PRE");
        enums.put("RESONATOR_LOC4", "PRE");
        enums.put("RESONATOR_BYPASSMODE", "MUTE OUT");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_RESONATOR_RICH_MANUAL,
                "Rich Jazz / Sus Resonator (Manual)",
                Fm9FxProfile.CAT_RESONATOR,
                "Key-Synced Resonator — unlocks true sus2, sus4, add9, maj9, m9, m11 & m7b5 voicings via MANUAL mode",
                true,
                "RESONATOR",
                1,
                "MANUAL",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.RESONATOR_MANUAL, true),
                List.of(
                        MacroKnobSpec.continuous("Wet dB", "RESONATOR_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Master Fdbk", "RESONATOR_MASTERFDBK", -100.0, 100.0, 2.0),
                        MacroKnobSpec.continuous("Master Q", "RESONATOR_MASTERQ", 0.1, 2.5, 0.05),
                        MacroKnobSpec.continuous("In Gain %", "RESONATOR_INGAIN", 20.0, 100.0, 2.0)
                ),
                "C",
                0L
        );
    }

    /** Wave 1 — Tonic Comb Mini-Resonator (FILTER Feedback Comb, ultra-lightweight 1.5% CPU). */
    private static Fm9FxProfile buildFilterCombMini() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("FILTER_BETA", 7.2);
        params.put("FILTER_MIX", 32.0);
        params.put("FILTER_LOWCUT", 100.0);
        params.put("FILTER_HICUT", 4800.0);
        params.put("FILTER_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("FILTER_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_FILTER_COMB_MINI,
                "Tonic Comb Mini-Resonator (1.5% CPU)",
                Fm9FxProfile.CAT_COMPING,
                "Key-Synced Filter — single-string sympathetic sitar/tube drone tracking chord roots at just 1.5% CPU",
                true,
                "FILTER",
                1,
                "Feedback Comb",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.FILTER_COMB, false),
                List.of(
                        MacroKnobSpec.continuous("Resonance", "FILTER_BETA", 0.0, 9.5, 0.2),
                        MacroKnobSpec.continuous("Mix %", "FILTER_MIX", 5.0, 75.0, 2.0),
                        MacroKnobSpec.continuous("Hi Cut Hz", "FILTER_HICUT", 1500.0, 10000.0, 100.0),
                        MacroKnobSpec.continuous("Level dB", "FILTER_LEVEL", -12.0, 6.0, 0.5)
                ),
                "A",
                0L
        );
    }

    /** Wave 1 — In-Key Harmonic Ring Mod (RINGMOD CLASSIC locked live to chord root Hz, 2% CPU). */
    private static Fm9FxProfile buildRingModHarmonic() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("RINGMOD_FINE", 1.0);
        params.put("RINGMOD_HICUT", 4500.0);
        params.put("RINGMOD_MIX", 100.0);
        params.put("RINGMOD_LEVEL", -7.5);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("RINGMOD_TRACK", "OFF");
        enums.put("RINGMOD_BYPASSMODE", "MUTE OUT");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_RINGMOD_HARMONIC,
                "In-Key Harmonic Ring Mod (2% CPU)",
                Fm9FxProfile.CAT_LEAD,
                "Key-Synced RingMod — Moog-style organ/bell sidebands locked live to the active chord root (2% CPU)",
                true,
                "RINGMOD",
                1,
                "CLASSIC",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.RINGMOD_CARRIER, false),
                List.of(
                        MacroKnobSpec.continuous("Fine Mult", "RINGMOD_FINE", 0.5, 2.0, 0.05),
                        MacroKnobSpec.continuous("Wet dB", "RINGMOD_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Hi Cut Hz", "RINGMOD_HICUT", 1200.0, 10000.0, 100.0),
                        MacroKnobSpec.continuous("Mix %", "RINGMOD_MIX", 10.0, 100.0, 2.0)
                ),
                "D",
                0L
        );
    }

    /** Wave 1 — SSB Upper Bell Shifter (RINGMOD SSB UPPER frequency shifter locked live to chord root, 2% CPU). */
    private static Fm9FxProfile buildRingModSsbBells() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("RINGMOD_FINE", 1.0);
        params.put("RINGMOD_HICUT", 5200.0);
        params.put("RINGMOD_MIX", 100.0);
        params.put("RINGMOD_LEVEL", -8.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("RINGMOD_TRACK", "OFF");
        enums.put("RINGMOD_BYPASSMODE", "MUTE OUT");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_RINGMOD_SSB_BELLS,
                "SSB Upper Bell Shifter (2% CPU)",
                Fm9FxProfile.CAT_LEAD,
                "Key-Synced RingMod — crystalline single-sideband FM bell overtones locked to live chords (2% CPU)",
                true,
                "RINGMOD",
                1,
                "SSB UPPER",
                PlacementStrategy.PARALLEL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.RINGMOD_CARRIER, false),
                List.of(
                        MacroKnobSpec.continuous("Fine Mult", "RINGMOD_FINE", 0.5, 2.0, 0.05),
                        MacroKnobSpec.continuous("Wet dB", "RINGMOD_LEVEL", -24.0, 0.0, 0.5),
                        MacroKnobSpec.continuous("Hi Cut Hz", "RINGMOD_HICUT", 1200.0, 10000.0, 100.0),
                        MacroKnobSpec.continuous("Mix %", "RINGMOD_MIX", 10.0, 100.0, 2.0)
                ),
                "D",
                0L
        );
    }

    /** Wave 1 — Chord Clarity & De-Mud PEQ (Band 1 live mud-carve + Bands 2–5 upper-harmonic chime, 2% CPU). */
    private static Fm9FxProfile buildPeqChordSculptor() {
        Map<String, Double> params = new LinkedHashMap<>();
        params.put("PEQ_Q1", 1.2);
        params.put("PEQ_Q2", 4.5);
        params.put("PEQ_Q3", 4.5);
        params.put("PEQ_Q4", 4.5);
        params.put("PEQ_Q5", 4.5);
        params.put("PEQ_GAIN1", -3.5);
        params.put("PEQ_GAIN2", 3.5);
        params.put("PEQ_GAIN3", 4.2);
        params.put("PEQ_GAIN4", 3.8);
        params.put("PEQ_GAIN5", 3.5);
        params.put("PEQ_LEVEL", 0.0);

        Map<String, String> enums = new LinkedHashMap<>();
        enums.put("PEQ_TYPE1", "Peaking");
        enums.put("PEQ_TYPE2", "Peaking");
        enums.put("PEQ_TYPE3", "Peaking");
        enums.put("PEQ_TYPE4", "Peaking");
        enums.put("PEQ_TYPE5", "Peaking");
        enums.put("PEQ_BYPASSMODE", "THRU");

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                ID_PEQ_CHORD_SCULPTOR,
                "Chord Clarity & De-Mud PEQ (2% CPU)",
                Fm9FxProfile.CAT_COMPING,
                "Key-Synced PEQ — Band 1 scoops -3.5 dB of low-mid mud live while Bands 2–5 lift upper chord chime (330–1,800 Hz)",
                true,
                "PEQ",
                1,
                "",
                PlacementStrategy.SERIAL_POST_CAB,
                List.of(),
                params,
                enums,
                DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.PEQ_HARMONIC, false),
                List.of(
                        MacroKnobSpec.continuous("Mud Cut dB", "PEQ_GAIN1", -10.0, 6.0, 0.5),
                        MacroKnobSpec.continuous("3rd Chime", "PEQ_GAIN3", 0.0, 10.0, 0.5),
                        MacroKnobSpec.continuous("7th/8ve dB", "PEQ_GAIN5", 0.0, 10.0, 0.5),
                        MacroKnobSpec.continuous("Focus Q", "PEQ_Q3", 3.5, 10.0, 0.25),
                        MacroKnobSpec.continuous("Level dB", "PEQ_LEVEL", -8.0, 6.0, 0.5)
                ),
                "A",
                0L
        );
    }

    /** 31. Mix Macro — Headphone Stereoizer Width (ENHANCER 1 Modern post-Cab, mono-safe low cut). */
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
