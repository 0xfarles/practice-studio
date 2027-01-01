package com.studio.fm9.fx;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Pure JSON-serializable, zero-LLM Fractal FM9 (FW 13.00) programmable effect profile
 * and Performance Bank contract.
 *
 * <p>Stored under {@code ~/.practice-studio/fm9-fx-profiles/<slug>.fx.json} (user profiles)
 * alongside compiled read-only built-in factory profiles ({@link Fm9BuiltinFxProfiles}).
 * Zero Swing/AWT or LLM dependencies.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9FxProfile(
        int schemaVersion,
        String id,
        String name,
        String category,
        String notes,
        boolean builtIn,
        String targetFamily,
        int preferredInstance,
        String subtype,
        PlacementStrategy placement,
        List<CompanionBlockSpec> companionBlocks,
        Map<String, Double> staticParams,
        Map<String, String> staticEnums,
        DynamicSyncBinding syncBinding,
        List<MacroKnobSpec> macros,
        String preferredBankSlot,
        long updatedAtEpochMs
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static final String CAT_HARMONY = "HARMONY";
    public static final String CAT_SHIMMER = "SHIMMER";
    public static final String CAT_ARP = "ARP";
    public static final String CAT_RESONATOR = "RESONATOR";
    public static final String CAT_SYNTH_PAD = "SYNTH_PAD";
    public static final String CAT_LEAD = "LEAD";
    public static final String CAT_COMPING = "COMPING";
    public static final String CAT_HEADPHONE_MIX = "HEADPHONE_MIX";

    public enum PlacementStrategy {
        /** Insert inline pre-Amp (after INPUT 1, e.g. Compressor). */
        SERIAL_PRE_AMP,
        /** Insert inline after CAB 1 (e.g. Dual Diatonic, Enhancer, Filter, Tremolo). */
        SERIAL_POST_CAB,
        /** Parallel wet-only branch splitting after CAB 1 and merging upstream of REVERB/DELAY/OUTPUT 1. */
        PARALLEL_POST_CAB,
        /** Parallel pre-amp branch splitting after INPUT 1/COMP 1 (falls back to PARALLEL_POST_CAB if span exceeds FM9 shunt-free budget). */
        PARALLEL_PRE_AMP,
        /** Never modifies grid topology; configures existing on-grid block(s) in place (e.g. Headphone CAB macro). */
        IN_PLACE_ONLY
    }

    public enum SyncCadence {
        OFF,
        /** Updates on track/section load and manual key overrides. */
        SONG_KEY,
        /** PITCH: holds Song Key across diatonic chords and shifts only on borrowed/outside chords (e.g. V7 -> HARM. MINOR). */
        SMART_CHORDS,
        /** Updates on ChordChangedEvent (respecting >= 2-beat guard on Resonator) with Song Key fallback. */
        LIVE_CHORDS
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DynamicSyncBinding(
            SyncCadence defaultCadence,
            boolean bindPitchKey,
            boolean bindPitchScale,
            boolean bindResonatorRootHz,
            boolean compensateNegFeedback2x,
            int rootRegisterOctave,
            boolean bindResonatorChord,
            SynthVoiceMode synthVoiceMode,
            boolean bindTempoDivisionFromProfile,
            MultitapSyncMode multitapSyncMode,
            AuxSyncMode auxSyncMode
    ) {
        public enum SynthVoiceMode {
            NONE,
            ROOT_FIFTH_OCTAVE,
            LIVE_CHORD_TRIAD,
            LIVE_CHORD_SEVENTH
        }

        public enum MultitapSyncMode {
            NONE,
            COMB_TIME,
            BAND_FREQ,
            RING_FREQ
        }

        public enum AuxSyncMode {
            NONE,
            RESONATOR_MANUAL,
            FILTER_COMB,
            RINGMOD_CARRIER,
            PEQ_HARMONIC
        }

        public static final DynamicSyncBinding NONE = new DynamicSyncBinding(
                SyncCadence.OFF, false, false, false, false, 2, false,
                SynthVoiceMode.NONE, false, MultitapSyncMode.NONE, AuxSyncMode.NONE);

        public DynamicSyncBinding {
            defaultCadence = defaultCadence == null ? SyncCadence.OFF : defaultCadence;
            rootRegisterOctave = Math.clamp(rootRegisterOctave <= 0 ? 2 : rootRegisterOctave, 1, 5);
            synthVoiceMode = synthVoiceMode == null ? SynthVoiceMode.NONE : synthVoiceMode;
            multitapSyncMode = multitapSyncMode == null ? MultitapSyncMode.NONE : multitapSyncMode;
            auxSyncMode = auxSyncMode == null ? AuxSyncMode.NONE : auxSyncMode;
        }

        /** Backwards-compatible 9-arg constructor. */
        public DynamicSyncBinding(
                SyncCadence defaultCadence,
                boolean bindPitchKey,
                boolean bindPitchScale,
                boolean bindResonatorRootHz,
                boolean compensateNegFeedback2x,
                int rootRegisterOctave,
                boolean bindResonatorChord,
                SynthVoiceMode synthVoiceMode,
                boolean bindTempoDivisionFromProfile
        ) {
            this(defaultCadence, bindPitchKey, bindPitchScale, bindResonatorRootHz,
                    compensateNegFeedback2x, rootRegisterOctave, bindResonatorChord,
                    synthVoiceMode, bindTempoDivisionFromProfile, MultitapSyncMode.NONE, AuxSyncMode.NONE);
        }

        /** Backwards-compatible 10-arg constructor. */
        public DynamicSyncBinding(
                SyncCadence defaultCadence,
                boolean bindPitchKey,
                boolean bindPitchScale,
                boolean bindResonatorRootHz,
                boolean compensateNegFeedback2x,
                int rootRegisterOctave,
                boolean bindResonatorChord,
                SynthVoiceMode synthVoiceMode,
                boolean bindTempoDivisionFromProfile,
                MultitapSyncMode multitapSyncMode
        ) {
            this(defaultCadence, bindPitchKey, bindPitchScale, bindResonatorRootHz,
                    compensateNegFeedback2x, rootRegisterOctave, bindResonatorChord,
                    synthVoiceMode, bindTempoDivisionFromProfile, multitapSyncMode, AuxSyncMode.NONE);
        }

        public static DynamicSyncBinding multitap(SyncCadence cadence, MultitapSyncMode mode) {
            return new DynamicSyncBinding(
                    cadence == null ? SyncCadence.LIVE_CHORDS : cadence,
                    false, false, false, false, 2, false,
                    SynthVoiceMode.NONE, true, mode == null ? MultitapSyncMode.NONE : mode, AuxSyncMode.NONE);
        }

        public static DynamicSyncBinding aux(SyncCadence cadence, AuxSyncMode mode, boolean negFeedback2x) {
            return new DynamicSyncBinding(
                    cadence == null ? SyncCadence.LIVE_CHORDS : cadence,
                    false, false, false, negFeedback2x, 2, false,
                    SynthVoiceMode.NONE, false, MultitapSyncMode.NONE, mode == null ? AuxSyncMode.NONE : mode);
        }

        public boolean hasAnyBinding() {
            return bindPitchKey
                    || bindPitchScale
                    || bindResonatorRootHz
                    || bindResonatorChord
                    || synthVoiceMode != SynthVoiceMode.NONE
                    || multitapSyncMode != MultitapSyncMode.NONE
                    || auxSyncMode != AuxSyncMode.NONE;
        }

        /** Returns the exact uppercase FM9 parameter names actively driven by live musical sync for this binding. */
        public Set<String> drivenParamNames() {
            if (!hasAnyBinding()) {
                return Set.of();
            }
            Set<String> out = new LinkedHashSet<>();
            if (bindPitchKey) {
                out.add("PITCH_KEY");
            }
            if (bindPitchScale) {
                out.add("PITCH_SCALE");
            }
            if (bindResonatorRootHz) {
                out.add("RESONATOR_FREQ");
            }
            if (bindResonatorChord) {
                out.add("RESONATOR_CHORD");
            }
            if (synthVoiceMode != SynthVoiceMode.NONE) {
                out.add("SYNTH_FREQ1");
                out.add("SYNTH_FREQ2");
                out.add("SYNTH_FREQ3");
            }
            switch (multitapSyncMode) {
                case COMB_TIME -> {
                    out.add("MULTITAP_COMBTIME1");
                    out.add("MULTITAP_COMBTIME2");
                    out.add("MULTITAP_COMBTIME3");
                    out.add("MULTITAP_COMBTIME4");
                }
                case BAND_FREQ -> {
                    out.add("MULTITAP_FREQ1");
                    out.add("MULTITAP_FREQ2");
                    out.add("MULTITAP_FREQ3");
                    out.add("MULTITAP_FREQ4");
                }
                case RING_FREQ -> {
                    out.add("MULTITAP_RINGFREQ1");
                    out.add("MULTITAP_RINGFREQ2");
                    out.add("MULTITAP_RINGFREQ3");
                    out.add("MULTITAP_RINGFREQ4");
                }
                case NONE -> { }
            }
            switch (auxSyncMode) {
                case RESONATOR_MANUAL -> {
                    out.add("RESONATOR_FREQ1");
                    out.add("RESONATOR_FREQ2");
                    out.add("RESONATOR_FREQ3");
                    out.add("RESONATOR_FREQ4");
                }
                case FILTER_COMB -> out.add("FILTER_COMBTIME");
                case RINGMOD_CARRIER -> out.add("RINGMOD_COARSE");
                case PEQ_HARMONIC -> {
                    out.add("PEQ_FREQ1");
                    out.add("PEQ_FREQ2");
                    out.add("PEQ_FREQ3");
                    out.add("PEQ_FREQ4");
                    out.add("PEQ_FREQ5");
                }
                case NONE -> { }
            }
            return Collections.unmodifiableSet(out);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CompanionBlockSpec(
            String family,
            int preferredInstance,
            String subtype,
            Map<String, Double> staticParams,
            Map<String, String> staticEnums
    ) {
        public CompanionBlockSpec {
            family = family == null ? "" : family.strip().toUpperCase(Locale.ROOT);
            preferredInstance = Math.max(1, preferredInstance);
            subtype = subtype == null ? "" : subtype.strip();
            staticParams = staticParams == null ? Map.of() : unmodifiableCopy(staticParams);
            staticEnums = staticEnums == null ? Map.of() : unmodifiableCopy(staticEnums);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MacroKnobSpec(
            String label,
            String paramName,
            String controlKind,
            Double minOverride,
            Double maxOverride,
            Double stepOverride,
            List<String> curatedOptions
    ) {
        public static final String KIND_CONTINUOUS = "CONTINUOUS";
        public static final String KIND_ENUM = "ENUM";
        public static final String KIND_NUMERIC_ENUM = "NUMERIC_ENUM";

        public MacroKnobSpec {
            label = (label == null || label.isBlank()) ? (paramName == null ? "Param" : paramName) : label.strip();
            paramName = Objects.requireNonNull(paramName, "paramName").strip().toUpperCase(Locale.ROOT);
            controlKind = (controlKind == null || controlKind.isBlank())
                    ? KIND_CONTINUOUS
                    : controlKind.strip().toUpperCase(Locale.ROOT);
            curatedOptions = curatedOptions == null ? List.of() : List.copyOf(curatedOptions);
        }

        public static MacroKnobSpec continuous(String label, String paramName, double min, double max, double step) {
            return new MacroKnobSpec(label, paramName, KIND_CONTINUOUS, min, max, step, List.of());
        }

        public static MacroKnobSpec numericEnum(String label, String paramName, double min, double max, double step) {
            return new MacroKnobSpec(label, paramName, KIND_NUMERIC_ENUM, min, max, step, List.of());
        }

        public static MacroKnobSpec enumKnob(String label, String paramName, List<String> curatedOptions) {
            return new MacroKnobSpec(label, paramName, KIND_ENUM, null, null, null,
                    curatedOptions == null ? List.of() : curatedOptions);
        }

        public static MacroKnobSpec enumKnob(String label, String paramName) {
            return enumKnob(label, paramName, List.of());
        }
    }

    /** One slot inside a 4-button Performance Sync FX Bank (bound to a profile & optional hardware channel). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BankSlotBinding(
            int slotIndex,
            String shortLabel,
            String profileId,
            String preferredChannel
    ) {
        public BankSlotBinding {
            slotIndex = Math.clamp(slotIndex, 0, 3);
            shortLabel = (shortLabel == null || shortLabel.isBlank()) ? ("Slot " + (slotIndex + 1)) : shortLabel.strip();
            profileId = profileId == null ? "" : profileId.strip();
            preferredChannel = normalizeChannel(preferredChannel);
        }
    }

    /** Configurable 4-slot Performance Bank driving the 30 px Tab 1 drawer strip & Tier-0 switching. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fm9FxPerformanceBank(
            int schemaVersion,
            String id,
            String name,
            List<BankSlotBinding> slots
    ) {
        public Fm9FxPerformanceBank {
            schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
            id = (id == null || id.isBlank()) ? "default-bank" : id.strip();
            name = (name == null || name.isBlank()) ? "Default Sync FX Bank" : name.strip();
            slots = slots == null ? List.of() : List.copyOf(slots);
        }
    }

    public Fm9FxProfile {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
        id = (id == null || id.isBlank()) ? "profile" : id.strip();
        name = (name == null || name.isBlank()) ? id : name.strip();
        category = (category == null || category.isBlank()) ? CAT_HARMONY : category.strip().toUpperCase(Locale.ROOT);
        notes = notes == null ? "" : notes.strip();
        targetFamily = (targetFamily == null || targetFamily.isBlank())
                ? "PITCH"
                : targetFamily.strip().toUpperCase(Locale.ROOT);
        preferredInstance = Math.max(1, preferredInstance);
        // FM9 hardware hosts 1 SYNTH instance (eid 130, 4 channels); always clamp SYNTH to instance 1.
        if ("SYNTH".equals(targetFamily)) {
            preferredInstance = 1;
        }
        subtype = subtype == null ? "" : subtype.strip();
        placement = placement == null ? PlacementStrategy.SERIAL_POST_CAB : placement;
        companionBlocks = companionBlocks == null ? List.of() : List.copyOf(companionBlocks);
        staticParams = staticParams == null ? Map.of() : unmodifiableCopy(staticParams);
        staticEnums = staticEnums == null ? Map.of() : unmodifiableCopy(staticEnums);
        syncBinding = syncBinding == null ? DynamicSyncBinding.NONE : syncBinding;
        macros = macros == null ? List.of() : List.copyOf(macros);
        preferredBankSlot = normalizeChannel(preferredBankSlot);
    }

    public boolean isParallelPlacement() {
        return placement == PlacementStrategy.PARALLEL_POST_CAB
                || placement == PlacementStrategy.PARALLEL_PRE_AMP;
    }

    /** Returns an editable user clone with updated id/name and {@code builtIn = false}. */
    public Fm9FxProfile asEditableClone(String newId, String newName) {
        return new Fm9FxProfile(
                CURRENT_SCHEMA_VERSION,
                newId,
                newName,
                category,
                notes,
                false,
                targetFamily,
                preferredInstance,
                subtype,
                placement,
                companionBlocks,
                staticParams,
                staticEnums,
                syncBinding,
                macros,
                preferredBankSlot,
                System.currentTimeMillis()
        );
    }

    /** Returns a copy with one static continuous/numeric_enum or enum parameter updated. */
    public Fm9FxProfile withUpdatedParam(String paramName, Double numericValue, String enumOption) {
        String key = Objects.requireNonNull(paramName, "paramName").strip().toUpperCase(Locale.ROOT);
        Map<String, Double> nextParams = new LinkedHashMap<>(staticParams);
        Map<String, String> nextEnums = new LinkedHashMap<>(staticEnums);
        if (enumOption != null && !enumOption.isBlank()) {
            nextEnums.put(key, enumOption.strip());
            nextParams.remove(key);
        } else if (numericValue != null && Double.isFinite(numericValue)) {
            nextParams.put(key, numericValue);
            nextEnums.remove(key);
        }
        return new Fm9FxProfile(
                CURRENT_SCHEMA_VERSION, id, name, category, notes, builtIn,
                targetFamily, preferredInstance, subtype, placement, companionBlocks,
                nextParams, nextEnums, syncBinding, macros, preferredBankSlot,
                System.currentTimeMillis());
    }

    private static String normalizeChannel(String ch) {
        if (ch == null || ch.isBlank()) {
            return "";
        }
        char c = Character.toUpperCase(ch.strip().charAt(0));
        return (c >= 'A' && c <= 'D') ? String.valueOf(c) : "";
    }

    private static <K, V> Map<K, V> unmodifiableCopy(Map<K, V> src) {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(src));
    }
}
