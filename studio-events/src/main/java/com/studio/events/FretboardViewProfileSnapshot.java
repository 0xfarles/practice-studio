package com.studio.events;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Pure-Java snapshot of Tab B ({@code Fretboard}) scale floor, focus spotlight,
 * next-chord lookahead, active-voicing halo, label mode, and optional manual key override.
 *
 * <p>Embedded inside {@code StudioProfileSnapshot} so saved profiles restore every
 * fretboard view preference with full backwards compatibility for older JSON files.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FretboardViewProfileSnapshot(
        String floorMode,
        String focusMode,
        int customZoneStartFret,
        int startFret,
        int endFret,
        String nextChordMode,
        int nextChordLeadBeats,
        boolean showVoiceLeadArrows,
        boolean showActiveVoicing,
        boolean showMoneyNote,
        String labelMode,
        String keyOverrideTonic,
        String keyOverrideMode
) {
    public static final String FLOOR_KEY_PENTATONIC = "key_pentatonic";
    public static final String FLOOR_KEY_MODE = "key_mode";
    public static final String FLOOR_HYBRID_BLUES = "hybrid_blues";
    public static final String FLOOR_CHORD_PENTATONIC = "chord_pentatonic";
    public static final String FLOOR_CHORD_TONES_ONLY = "chord_tones_only";

    public static final String FOCUS_FULL = "full";
    public static final String FOCUS_FOLLOW_VOICING = "follow_voicing";
    public static final String FOCUS_BOX_1 = "box_1";
    public static final String FOCUS_BOX_2 = "box_2";
    public static final String FOCUS_BOX_3 = "box_3";
    public static final String FOCUS_BOX_4 = "box_4";
    public static final String FOCUS_BOX_5 = "box_5";
    public static final String FOCUS_CUSTOM_ZONE = "custom_zone";

    public static final String NEXT_OFF = "off";
    public static final String NEXT_GUIDES = "guides";
    public static final String NEXT_ALL = "all";

    public static final String LABELS_CHORD_DEGREES = "chord_degrees";
    public static final String LABELS_NOTES = "notes";
    public static final String LABELS_KEY_DEGREES = "key_degrees";
    public static final String LABELS_OFF = "off";

    public static final int DEFAULT_CUSTOM_ZONE_START_FRET = 5;
    public static final int DEFAULT_START_FRET = 0;
    public static final int DEFAULT_END_FRET = 15;
    public static final int DEFAULT_NEXT_CHORD_LEAD_BEATS = 2;

    public FretboardViewProfileSnapshot {
        floorMode = normalizeFloorMode(floorMode);
        focusMode = normalizeFocusMode(focusMode);
        customZoneStartFret = Math.clamp(customZoneStartFret, 0, 18);
        startFret = Math.clamp(startFret, 0, 12);
        int rawEnd = endFret <= 0 ? DEFAULT_END_FRET : endFret;
        endFret = Math.clamp(rawEnd, Math.max(startFret + 5, 12), 22);
        nextChordMode = normalizeNextChordMode(nextChordMode);
        nextChordLeadBeats = normalizeLeadBeats(nextChordLeadBeats);
        labelMode = normalizeLabelMode(labelMode);
        keyOverrideTonic = keyOverrideTonic == null ? "" : keyOverrideTonic.strip();
        keyOverrideMode = keyOverrideMode == null ? "" : keyOverrideMode.strip();
    }

    /**
     * Explicit JSON factory using boxed primitives so partial {@code fretboardView} JSON
     * objects (e.g., older profiles missing newly added default-on booleans or zone start)
     * deserialize missing fields to their {@link #defaults()} values rather than {@code false}/{@code 0}.
     */
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static FretboardViewProfileSnapshot fromJson(
            @JsonProperty("floorMode") String floorMode,
            @JsonProperty("focusMode") String focusMode,
            @JsonProperty("customZoneStartFret") Integer customZoneStartFret,
            @JsonProperty("startFret") Integer startFret,
            @JsonProperty("endFret") Integer endFret,
            @JsonProperty("nextChordMode") String nextChordMode,
            @JsonProperty("nextChordLeadBeats") Integer nextChordLeadBeats,
            @JsonProperty("showVoiceLeadArrows") Boolean showVoiceLeadArrows,
            @JsonProperty("showActiveVoicing") Boolean showActiveVoicing,
            @JsonProperty("showMoneyNote") Boolean showMoneyNote,
            @JsonProperty("labelMode") String labelMode,
            @JsonProperty("keyOverrideTonic") String keyOverrideTonic,
            @JsonProperty("keyOverrideMode") String keyOverrideMode
    ) {
        return new FretboardViewProfileSnapshot(
                floorMode,
                focusMode,
                customZoneStartFret == null ? DEFAULT_CUSTOM_ZONE_START_FRET : customZoneStartFret,
                startFret == null ? DEFAULT_START_FRET : startFret,
                endFret == null ? DEFAULT_END_FRET : endFret,
                nextChordMode,
                nextChordLeadBeats == null ? DEFAULT_NEXT_CHORD_LEAD_BEATS : nextChordLeadBeats,
                showVoiceLeadArrows == null ? true : showVoiceLeadArrows,
                showActiveVoicing == null ? true : showActiveVoicing,
                showMoneyNote == null ? true : showMoneyNote,
                labelMode,
                keyOverrideTonic,
                keyOverrideMode
        );
    }

    public static FretboardViewProfileSnapshot defaults() {
        return new FretboardViewProfileSnapshot(
                FLOOR_KEY_PENTATONIC,
                FOCUS_FULL,
                DEFAULT_CUSTOM_ZONE_START_FRET,
                DEFAULT_START_FRET,
                DEFAULT_END_FRET,
                NEXT_GUIDES,
                DEFAULT_NEXT_CHORD_LEAD_BEATS,
                true,
                true,
                true,
                LABELS_CHORD_DEGREES,
                "",
                ""
        );
    }

    public boolean hasKeyOverride() {
        return !keyOverrideTonic.isBlank() && !keyOverrideMode.isBlank();
    }

    public FretboardViewProfileSnapshot withFloorMode(String nextFloorMode) {
        return new FretboardViewProfileSnapshot(
                nextFloorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withFocusMode(String nextFocusMode) {
        return new FretboardViewProfileSnapshot(
                floorMode, nextFocusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withCustomZone(int nextStartFret) {
        return new FretboardViewProfileSnapshot(
                floorMode, FOCUS_CUSTOM_ZONE, nextStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withCustomZoneStartFret(int nextStartFret) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, nextStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withFretRange(int nextStartFret, int nextEndFret) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, nextStartFret, nextEndFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withNextChordMode(String nextMode) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withNextChordLeadBeats(int nextLeadBeats) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withShowVoiceLeadArrows(boolean nextShowArrows) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, nextShowArrows, showActiveVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withShowActiveVoicing(boolean nextShowVoicing) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, nextShowVoicing,
                showMoneyNote, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withShowMoneyNote(boolean nextShowMoney) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                nextShowMoney, labelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withLabelMode(String nextLabelMode) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, nextLabelMode, keyOverrideTonic, keyOverrideMode
        );
    }

    public FretboardViewProfileSnapshot withKeyOverride(String nextTonic, String nextMode) {
        return new FretboardViewProfileSnapshot(
                floorMode, focusMode, customZoneStartFret, startFret, endFret,
                nextChordMode, nextChordLeadBeats, showVoiceLeadArrows, showActiveVoicing,
                showMoneyNote, labelMode, nextTonic, nextMode
        );
    }

    private static String normalizeFloorMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return FLOOR_KEY_PENTATONIC;
        }
        return switch (raw.strip().toLowerCase(Locale.ROOT)) {
            case FLOOR_KEY_PENTATONIC -> FLOOR_KEY_PENTATONIC;
            case FLOOR_KEY_MODE -> FLOOR_KEY_MODE;
            case FLOOR_HYBRID_BLUES -> FLOOR_HYBRID_BLUES;
            case FLOOR_CHORD_PENTATONIC -> FLOOR_CHORD_PENTATONIC;
            case FLOOR_CHORD_TONES_ONLY -> FLOOR_CHORD_TONES_ONLY;
            default -> FLOOR_KEY_PENTATONIC;
        };
    }

    private static String normalizeFocusMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return FOCUS_FULL;
        }
        return switch (raw.strip().toLowerCase(Locale.ROOT)) {
            case FOCUS_FULL -> FOCUS_FULL;
            case FOCUS_FOLLOW_VOICING -> FOCUS_FOLLOW_VOICING;
            case FOCUS_BOX_1 -> FOCUS_BOX_1;
            case FOCUS_BOX_2 -> FOCUS_BOX_2;
            case FOCUS_BOX_3 -> FOCUS_BOX_3;
            case FOCUS_BOX_4 -> FOCUS_BOX_4;
            case FOCUS_BOX_5 -> FOCUS_BOX_5;
            case FOCUS_CUSTOM_ZONE -> FOCUS_CUSTOM_ZONE;
            default -> FOCUS_FULL;
        };
    }

    private static String normalizeNextChordMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return NEXT_GUIDES;
        }
        return switch (raw.strip().toLowerCase(Locale.ROOT)) {
            case NEXT_OFF -> NEXT_OFF;
            case NEXT_GUIDES -> NEXT_GUIDES;
            case NEXT_ALL -> NEXT_ALL;
            default -> NEXT_GUIDES;
        };
    }

    private static int normalizeLeadBeats(int raw) {
        if (raw <= 0) {
            return DEFAULT_NEXT_CHORD_LEAD_BEATS;
        }
        if (raw == 1) {
            return 1;
        }
        if (raw <= 3) {
            return 2;
        }
        return 4;
    }

    private static String normalizeLabelMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return LABELS_CHORD_DEGREES;
        }
        return switch (raw.strip().toLowerCase(Locale.ROOT)) {
            case LABELS_CHORD_DEGREES -> LABELS_CHORD_DEGREES;
            case LABELS_NOTES -> LABELS_NOTES;
            case LABELS_KEY_DEGREES -> LABELS_KEY_DEGREES;
            case LABELS_OFF -> LABELS_OFF;
            default -> LABELS_CHORD_DEGREES;
        };
    }
}
