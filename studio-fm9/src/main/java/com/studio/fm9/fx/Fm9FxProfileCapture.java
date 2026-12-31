package com.studio.fm9.fx;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.AuxSyncMode;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.MultitapSyncMode;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.SynthVoiceMode;
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.fx.Fm9FxProfile.PlacementStrategy;
import com.studio.fm9.fx.Fm9FxProfile.SyncCadence;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;

/**
 * Zero-LLM hardware block capture ("+ Save Live Block") turning any currently selected
 * {@link RigBlockSnapshot} on the FM9 grid into a reusable {@link Fm9FxProfile}.
 *
 * <p>Filters to {@code activeOnSubtype() && !modifierDriven()}, strips block bypass and
 * dynamic musical-sync parameters (binding them to {@link DynamicSyncBinding} instead),
 * auto-detects serial vs. parallel placement from the live {@code 6 × 14} grid, and attaches
 * sensible default live {@link MacroKnobSpec} controls.
 */
public final class Fm9FxProfileCapture {

    private static final Set<String> DYNAMIC_SYNC_PARAMS = Set.of(
            "PITCH_KEY", "PITCH_SCALE",
            "RESONATOR_FREQ", "RESONATOR_CHORD",
            "RESONATOR_FREQ1", "RESONATOR_FREQ2", "RESONATOR_FREQ3", "RESONATOR_FREQ4",
            "SYNTH_FREQ1", "SYNTH_FREQ2", "SYNTH_FREQ3",
            "MULTITAP_COMBTIME1", "MULTITAP_COMBTIME2", "MULTITAP_COMBTIME3", "MULTITAP_COMBTIME4",
            "MULTITAP_FREQ1", "MULTITAP_FREQ2", "MULTITAP_FREQ3", "MULTITAP_FREQ4",
            "MULTITAP_RINGFREQ1", "MULTITAP_RINGFREQ2", "MULTITAP_RINGFREQ3", "MULTITAP_RINGFREQ4",
            "FILTER_COMBTIME",
            "RINGMOD_COARSE",
            "PEQ_FREQ1", "PEQ_FREQ2", "PEQ_FREQ3", "PEQ_FREQ4", "PEQ_FREQ5"
    );

    private static final Set<String> DIATONIC_PITCH_SUBTYPES = Set.of(
            "DUAL DIATONIC", "QUAD DIATONIC", "QUAD DIATONIC DELAY", "ARPEGGIATOR"
    );

    private Fm9FxProfileCapture() {
    }

    public static Fm9FxProfile captureFromLiveBlock(
            RigBlockSnapshot block,
            Fm9GridModel liveGrid,
            Fm9UnifiedCatalog catalog,
            String customName,
            String notes
    ) {
        Objects.requireNonNull(block, "block");
        Objects.requireNonNull(catalog, "catalog");

        String family = block.family().toUpperCase(Locale.ROOT);
        BlockSpec spec = catalog.block(family).orElse(null);
        Integer primaryTypePid = spec != null ? spec.primaryTypePid() : null;

        Map<String, Double> staticParams = new LinkedHashMap<>();
        Map<String, String> staticEnums = new LinkedHashMap<>();

        for (DecodedParamValue pv : block.params().values()) {
            if (!pv.activeOnSubtype() || pv.modifierDriven()) {
                continue;
            }
            String name = pv.name().toUpperCase(Locale.ROOT);
            // Skip bypass flag & primary type selector (stored cleanly on profile.subtype)
            if (name.endsWith("_BYPASS") || name.endsWith("_SCENEIGNORE")) {
                continue;
            }
            if (primaryTypePid != null && pv.pid() == primaryTypePid) {
                continue;
            }
            if (DYNAMIC_SYNC_PARAMS.contains(name)) {
                continue;
            }
            if ("enum".equals(pv.type())) {
                if (!pv.optionLabel().isBlank()) {
                    staticEnums.put(name, pv.optionLabel());
                }
            } else {
                staticParams.put(name, roundClean(pv.numericValue()));
            }
        }

        PlacementStrategy placement = detectPlacement(block, liveGrid, catalog);
        DynamicSyncBinding binding = inferSyncBinding(block);
        String category = inferCategory(family, block.activeSubtype());
        String displayName = (customName == null || customName.isBlank())
                ? defaultCaptureName(block)
                : customName.strip();
        String effectiveNotes = (notes == null || notes.isBlank())
                ? ("Captured from live FM9 " + block.gridLabel() + " " + block.instance()
                        + " (Ch " + block.channelLetter() + ")")
                : notes.strip();
        List<MacroKnobSpec> macros = defaultMacrosFor(family, block.activeSubtype(), block);

        return new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                Fm9FxProfileStore.slugify("user-" + displayName),
                displayName,
                category,
                effectiveNotes,
                false,
                family,
                "SYNTH".equals(family) ? 1 : Math.max(1, block.instance()),
                block.activeSubtype(),
                placement,
                List.of(),
                staticParams,
                staticEnums,
                binding,
                macros,
                block.channelLetter(),
                System.currentTimeMillis()
        );
    }

    private static PlacementStrategy detectPlacement(
            RigBlockSnapshot block,
            Fm9GridModel grid,
            Fm9UnifiedCatalog catalog
    ) {
        if ("CAB".equals(block.family()) || "AMP".equals(block.family())) {
            return PlacementStrategy.IN_PLACE_ONLY;
        }
        Optional<BlockRoutingProfile> rp = catalog.routingProfile(block.family());
        boolean parallelCapable = rp.map(BlockRoutingProfile::parallelWetCapable).orElse(false);
        if (!parallelCapable) {
            return PlacementStrategy.SERIAL_POST_CAB;
        }
        if (grid != null && block.gridRow() >= 0 && block.gridCol() >= 0) {
            int spineRow = findSpineRow(grid);
            if (block.gridRow() != spineRow) {
                Optional<GridCoord> ampCoord = findFamilyCoord(grid, catalog, "AMP");
                if (ampCoord.isPresent() && block.gridCol() < ampCoord.get().col()) {
                    return PlacementStrategy.PARALLEL_PRE_AMP;
                }
                return PlacementStrategy.PARALLEL_POST_CAB;
            }
        }
        // Check wet-only mix hint as secondary indicator
        String mixParam = rp.map(BlockRoutingProfile::mixParam).orElse("");
        if (!mixParam.isBlank()) {
            DecodedParamValue mix = block.params().get(mixParam);
            if (mix != null && mix.numericValue() >= 99.0) {
                return PlacementStrategy.PARALLEL_POST_CAB;
            }
        }
        return PlacementStrategy.SERIAL_POST_CAB;
    }

    private static DynamicSyncBinding inferSyncBinding(RigBlockSnapshot block) {
        String fam = block.family().toUpperCase(Locale.ROOT);
        if ("PITCH".equals(fam)) {
            String sub = block.activeSubtype().toUpperCase(Locale.ROOT);
            if (DIATONIC_PITCH_SUBTYPES.contains(sub)) {
                SyncCadence cadence = "DUAL DIATONIC".equals(sub)
                        ? SyncCadence.SMART_CHORDS
                        : SyncCadence.SONG_KEY;
                return new DynamicSyncBinding(
                        cadence, true, true, false, false, 2, false, SynthVoiceMode.NONE,
                        "QUAD DIATONIC DELAY".equals(sub) || "ARPEGGIATOR".equals(sub));
            }
            if ("CUSTOM SHIFTER".equals(sub)) {
                return new DynamicSyncBinding(
                        SyncCadence.SONG_KEY, true, false, false, false, 2, false, SynthVoiceMode.NONE, false);
            }
            return DynamicSyncBinding.NONE;
        }
        if ("RESONATOR".equals(fam)) {
            DecodedParamValue fdbk1 = block.params().get("RESONATOR_FDBK1");
            DecodedParamValue mFdbk = block.params().get("RESONATOR_MASTERFDBK");
            double f1 = fdbk1 != null ? fdbk1.numericValue() : -80.0;
            double mf = mFdbk != null ? mFdbk.numericValue() : 100.0;
            boolean neg = (f1 * mf) < 0.0;
            if ("CHORDAL".equalsIgnoreCase(block.activeSubtype())) {
                return new DynamicSyncBinding(
                        SyncCadence.LIVE_CHORDS, false, false, true, neg, 2, true, SynthVoiceMode.NONE, false);
            }
            if ("MANUAL".equalsIgnoreCase(block.activeSubtype())) {
                return DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.RESONATOR_MANUAL, neg);
            }
            return DynamicSyncBinding.NONE;
        }
        if ("SYNTH".equals(fam)) {
            boolean anyEnvOrOff = false;
            for (int v = 1; v <= 3; v++) {
                DecodedParamValue trk = block.params().get("SYNTH_TRACK" + v);
                DecodedParamValue typ = block.params().get("SYNTH_TYPE" + v);
                if (trk != null && typ != null && !"OFF".equalsIgnoreCase(typ.optionLabel())
                        && ("ENV ONLY".equalsIgnoreCase(trk.optionLabel())
                        || "OFF".equalsIgnoreCase(trk.optionLabel()))) {
                    anyEnvOrOff = true;
                    break;
                }
            }
            if (anyEnvOrOff) {
                return new DynamicSyncBinding(
                        SyncCadence.SONG_KEY, false, false, false, false, 2, false,
                        SynthVoiceMode.ROOT_FIFTH_OCTAVE, false);
            }
            return DynamicSyncBinding.NONE;
        }
        if ("MULTITAP".equals(fam)) {
            return switch (Fm9MusicalSyncConductor.detectMultitapEngine(block)) {
                case COMB_TIME -> DynamicSyncBinding.multitap(SyncCadence.LIVE_CHORDS, MultitapSyncMode.COMB_TIME);
                case BAND_FREQ -> DynamicSyncBinding.multitap(SyncCadence.LIVE_CHORDS, MultitapSyncMode.BAND_FREQ);
                case RING_FREQ -> DynamicSyncBinding.multitap(SyncCadence.LIVE_CHORDS, MultitapSyncMode.RING_FREQ);
                case NONE -> DynamicSyncBinding.NONE;
            };
        }
        if ("FILTER".equals(fam) && Fm9MusicalSyncConductor.isFilterCombSyncable(block)) {
            return DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.FILTER_COMB, false);
        }
        if ("RINGMOD".equals(fam) && Fm9MusicalSyncConductor.isRingModSyncable(block)) {
            return DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.RINGMOD_CARRIER, false);
        }
        if ("PEQ".equals(fam) && Fm9MusicalSyncConductor.isPeqHarmonicBank(block)) {
            return DynamicSyncBinding.aux(SyncCadence.LIVE_CHORDS, AuxSyncMode.PEQ_HARMONIC, false);
        }
        return DynamicSyncBinding.NONE;
    }

    private static String inferCategory(String family, String subtype) {
        return switch (family) {
            case "PITCH" -> {
                String s = subtype == null ? "" : subtype.toUpperCase(Locale.ROOT);
                if (s.contains("ARPEGG")) {
                    yield Fm9FxProfile.CAT_ARP;
                }
                if (s.contains("DELAY") || s.contains("CRYSTAL")) {
                    yield Fm9FxProfile.CAT_SHIMMER;
                }
                yield Fm9FxProfile.CAT_HARMONY;
            }
            case "RESONATOR" -> Fm9FxProfile.CAT_RESONATOR;
            case "SYNTH" -> Fm9FxProfile.CAT_SYNTH_PAD;
            case "ENHANCER", "CAB" -> Fm9FxProfile.CAT_HEADPHONE_MIX;
            default -> Fm9FxProfile.CAT_SHIMMER;
        };
    }

    private static String defaultCaptureName(RigBlockSnapshot block) {
        if (!block.activeSubtype().isBlank()) {
            return block.activeSubtype() + " (" + block.gridLabel() + " " + block.instance() + ")";
        }
        return block.gridLabel() + " " + block.instance() + " Ch " + block.channelLetter();
    }

    private static List<MacroKnobSpec> defaultMacrosFor(String family, String subtype, RigBlockSnapshot block) {
        List<MacroKnobSpec> out = new ArrayList<>();
        switch (family) {
            case "PITCH" -> {
                String s = subtype == null ? "" : subtype.toUpperCase(Locale.ROOT);
                if (s.contains("ARPEGG")) {
                    addIfActive(out, block, MacroKnobSpec.enumKnob("Rate", "PITCH_TEMPO"));
                    addIfActive(out, block, MacroKnobSpec.numericEnum("Steps", "PITCH_NUMSTEPS", 2.0, 16.0, 1.0));
                    addIfActive(out, block, MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5));
                    addIfActive(out, block, MacroKnobSpec.continuous("Mix %", "PITCH_MIX", 0.0, 100.0, 1.0));
                } else if (s.contains("DIATONIC")) {
                    addIfActive(out, block, MacroKnobSpec.enumKnob("Harm 1", "PITCH_HARM1"));
                    addIfActive(out, block, MacroKnobSpec.continuous("Mix %", "PITCH_MIX", 0.0, 100.0, 1.0));
                    addIfActive(out, block, MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5));
                    addIfActive(out, block, MacroKnobSpec.continuous("Hi Cut Hz", "PITCH_LPFREQ", 2000.0, 12000.0, 100.0));
                } else {
                    addIfActive(out, block, MacroKnobSpec.continuous("Mix %", "PITCH_MIX", 0.0, 100.0, 1.0));
                    addIfActive(out, block, MacroKnobSpec.continuous("Wet dB", "PITCH_LEVEL", -24.0, 0.0, 0.5));
                }
            }
            case "RESONATOR" -> {
                addIfActive(out, block, MacroKnobSpec.continuous("Wet dB", "RESONATOR_LEVEL", -24.0, 0.0, 0.5));
                addIfActive(out, block, MacroKnobSpec.continuous("Master Fdbk", "RESONATOR_MASTERFDBK", -100.0, 100.0, 2.0));
                addIfActive(out, block, MacroKnobSpec.continuous("Master Q", "RESONATOR_MASTERQ", 0.1, 2.5, 0.05));
                addIfActive(out, block, MacroKnobSpec.enumKnob("Chord", "RESONATOR_CHORD"));
            }
            case "MULTITAP" -> {
                addIfActive(out, block, MacroKnobSpec.continuous("Mix %", "MULTITAP_MIX", 10.0, 100.0, 2.0));
                addIfActive(out, block, MacroKnobSpec.continuous("Feed %", "MULTITAP_FEEDBACK", 0.0, 75.0, 1.0));
                addIfActive(out, block, MacroKnobSpec.continuous("Diffuse %", "MULTITAP_DIFFMIX", 0.0, 100.0, 2.0));
                addIfActive(out, block, MacroKnobSpec.continuous("Hi Cut Hz", "MULTITAP_HIGHCUT", 1200.0, 10000.0, 100.0));
            }
            case "SYNTH" -> {
                addIfActive(out, block, MacroKnobSpec.continuous("Wet dB", "SYNTH_LEVEL", -24.0, 0.0, 0.5));
                addIfActive(out, block, MacroKnobSpec.continuous("Attack ms", "SYNTH_ATTACK1", 50.0, 900.0, 10.0));
                addIfActive(out, block, MacroKnobSpec.continuous("V2 HiCut", "SYNTH_HICUT2", 300.0, 3500.0, 25.0));
                addIfActive(out, block, MacroKnobSpec.enumKnob("V2 Wave", "SYNTH_TYPE2"));
            }
            case "ENHANCER" -> {
                addIfActive(out, block, MacroKnobSpec.continuous("Width %", "ENHANCER_WIDTH", 0.0, 100.0, 1.0));
                addIfActive(out, block, MacroKnobSpec.continuous("Depth %", "ENHANCER_DEPTH", 0.0, 100.0, 1.0));
                addIfActive(out, block, MacroKnobSpec.continuous("Low Cut Hz", "ENHANCER_LOWCUT", 80.0, 600.0, 10.0));
            }
            default -> {
                for (DecodedParamValue pv : block.params().values()) {
                    if (out.size() >= 4) {
                        break;
                    }
                    if (!pv.activeOnSubtype() || pv.modifierDriven()) {
                        continue;
                    }
                    if (pv.name().endsWith("_MIX") || pv.name().endsWith("_LEVEL")
                            || pv.name().endsWith("_TIME") || pv.name().endsWith("_FEEDBACK")) {
                        out.add(new MacroKnobSpec(pv.displayLabel(), pv.name(),
                                "enum".equals(pv.type()) ? MacroKnobSpec.KIND_ENUM : MacroKnobSpec.KIND_CONTINUOUS,
                                null, null, null, List.of()));
                    }
                }
            }
        }
        return out;
    }

    private static void addIfActive(List<MacroKnobSpec> out, RigBlockSnapshot block, MacroKnobSpec spec) {
        DecodedParamValue pv = block.params().get(spec.paramName());
        if (pv != null && pv.activeOnSubtype()) {
            out.add(spec);
        }
    }

    private static int findSpineRow(Fm9GridModel grid) {
        for (int r = 0; r < Fm9GridModel.ROWS; r++) {
            if (grid.cellAt(r, 0).effectId() == 37) { // INPUT 1
                return r;
            }
        }
        return 2;
    }

    private static Optional<GridCoord> findFamilyCoord(
            Fm9GridModel grid,
            Fm9UnifiedCatalog catalog,
            String family
    ) {
        Optional<BlockSpec> spec = catalog.block(family);
        if (spec.isEmpty()) {
            return Optional.empty();
        }
        for (int eid : spec.get().effectIds()) {
            Optional<GridCoord> c = grid.findEffectId(eid);
            if (c.isPresent()) {
                return c;
            }
        }
        return Optional.empty();
    }

    private static double roundClean(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
