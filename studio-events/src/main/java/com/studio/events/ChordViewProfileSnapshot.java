package com.studio.events;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Pure-Java snapshot of the lower-left {@code Chords} tab settings and all
 * per-chord pinned triad/shell/sus/full voicings and overrides.
 *
 * <p>Embedded inside every Studio Profile Snapshot so loading a profile
 * immediately restores your exact chord fingerings for that jam.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChordViewProfileSnapshot(
        String defaultViewMode,
        String defaultStringSet,
        boolean includeSusOptions,
        String dotLabels,
        boolean autoVoiceLead,
        boolean optionsStripExpanded,
        int conveyorCount,
        Map<String, ChordVoicingConfig> perChord,
        Boolean showEmbellishments
) {
    public static final String MODE_SMART_SMALL = "smart_small";
    public static final String MODE_CORE_TRIADS = "core_triads";
    public static final String MODE_UPPER_TRIADS = "upper_triads";
    public static final String MODE_SHELLS = "shells";
    public static final String MODE_SUS = "sus";
    public static final String MODE_FULL = "full";
    public static final String MODE_ALL = "all";

    public static final String STRING_SET_ALL = "all";
    public static final String LABELS_INTERVALS = "intervals";
    public static final String LABELS_NOTES = "notes";
    public static final String LABELS_DOTS = "dots";

    public static final int DEFAULT_CONVEYOR_COUNT = 4;

    public ChordViewProfileSnapshot {
        defaultViewMode = (defaultViewMode == null || defaultViewMode.isBlank())
                ? MODE_SMART_SMALL : defaultViewMode.strip();
        defaultStringSet = (defaultStringSet == null || defaultStringSet.isBlank())
                ? STRING_SET_ALL : defaultStringSet.strip();
        dotLabels = (dotLabels == null || dotLabels.isBlank())
                ? LABELS_INTERVALS : dotLabels.strip();
        conveyorCount = Math.clamp(conveyorCount <= 0 ? DEFAULT_CONVEYOR_COUNT : conveyorCount, 2, 5);
        if (perChord == null || perChord.isEmpty()) {
            perChord = Map.of();
        } else {
            LinkedHashMap<String, ChordVoicingConfig> clean = new LinkedHashMap<>();
            for (Map.Entry<String, ChordVoicingConfig> e : perChord.entrySet()) {
                if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null && !e.getValue().isEmpty()) {
                    clean.put(e.getKey().strip(), e.getValue());
                }
            }
            perChord = Collections.unmodifiableMap(clean);
        }
        // Boxed Boolean defaults cleanly to true when deserializing legacy profiles without this field
        showEmbellishments = showEmbellishments == null ? Boolean.TRUE : showEmbellishments;
    }

    /** Backwards-compatible 8-arg constructor defaulting {@code showEmbellishments} to {@code true}. */
    public ChordViewProfileSnapshot(
            String defaultViewMode,
            String defaultStringSet,
            boolean includeSusOptions,
            String dotLabels,
            boolean autoVoiceLead,
            boolean optionsStripExpanded,
            int conveyorCount,
            Map<String, ChordVoicingConfig> perChord
    ) {
        this(defaultViewMode, defaultStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, perChord, Boolean.TRUE);
    }

    public boolean embellishmentsEnabled() {
        return showEmbellishments == null || showEmbellishments;
    }

    public static ChordViewProfileSnapshot defaults() {
        return new ChordViewProfileSnapshot(
                MODE_SMART_SMALL,
                STRING_SET_ALL,
                true,
                LABELS_INTERVALS,
                true,
                true,
                DEFAULT_CONVEYOR_COUNT,
                Map.of(),
                Boolean.TRUE
        );
    }

    public ChordVoicingConfig configFor(String canonicalSymbol) {
        if (canonicalSymbol == null || canonicalSymbol.isBlank()) {
            return ChordVoicingConfig.empty();
        }
        return perChord.getOrDefault(canonicalSymbol.strip(), ChordVoicingConfig.empty());
    }

    public int pinnedChordCount() {
        int n = 0;
        for (ChordVoicingConfig c : perChord.values()) {
            if (c.hasPin()) {
                n++;
            }
        }
        return n;
    }

    public ChordViewProfileSnapshot withDefaultViewMode(String nextViewMode) {
        return new ChordViewProfileSnapshot(
                nextViewMode, defaultStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withDefaultStringSet(String nextStringSet) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, nextStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withIncludeSusOptions(boolean nextIncludeSus) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, nextIncludeSus, dotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withDotLabels(String nextDotLabels) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, includeSusOptions, nextDotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withAutoVoiceLead(boolean nextAutoVoiceLead) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, includeSusOptions, dotLabels,
                nextAutoVoiceLead, optionsStripExpanded, conveyorCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withOptionsStripExpanded(boolean nextExpanded) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, nextExpanded, conveyorCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withConveyorCount(int nextCount) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, optionsStripExpanded, nextCount, perChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withPerChord(Map<String, ChordVoicingConfig> nextPerChord) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, nextPerChord, showEmbellishments
        );
    }

    public ChordViewProfileSnapshot withShowEmbellishments(boolean nextShowEmbellishments) {
        return new ChordViewProfileSnapshot(
                defaultViewMode, defaultStringSet, includeSusOptions, dotLabels,
                autoVoiceLead, optionsStripExpanded, conveyorCount, perChord, nextShowEmbellishments
        );
    }

    public ChordViewProfileSnapshot withChordConfig(String canonicalSymbol, ChordVoicingConfig cfg) {
        if (canonicalSymbol == null || canonicalSymbol.isBlank()) {
            return this;
        }
        LinkedHashMap<String, ChordVoicingConfig> next = new LinkedHashMap<>(perChord);
        String key = canonicalSymbol.strip();
        if (cfg == null || cfg.isEmpty()) {
            next.remove(key);
        } else {
            next.put(key, cfg);
        }
        return withPerChord(next);
    }

    public ChordViewProfileSnapshot withGlobals(
            String viewMode,
            String stringSet,
            boolean includeSus,
            String labels,
            boolean voiceLead,
            boolean expanded,
            int count
    ) {
        return withGlobals(viewMode, stringSet, includeSus, labels, voiceLead, expanded, count,
                embellishmentsEnabled());
    }

    public ChordViewProfileSnapshot withGlobals(
            String viewMode,
            String stringSet,
            boolean includeSus,
            String labels,
            boolean voiceLead,
            boolean expanded,
            int count,
            boolean showEmbellishments
    ) {
        return new ChordViewProfileSnapshot(
                viewMode, stringSet, includeSus, labels, voiceLead, expanded, count, perChord, showEmbellishments
        );
    }
}
