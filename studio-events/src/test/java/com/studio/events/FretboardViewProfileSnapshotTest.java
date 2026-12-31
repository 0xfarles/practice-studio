package com.studio.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class FretboardViewProfileSnapshotTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void defaultsMatchPrePlanSpecAndRoundTripThroughJson() throws Exception {
        FretboardViewProfileSnapshot def = FretboardViewProfileSnapshot.defaults();
        assertEquals(FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC, def.floorMode());
        assertEquals(FretboardViewProfileSnapshot.FOCUS_FULL, def.focusMode());
        assertEquals(5, def.customZoneStartFret());
        assertEquals(0, def.startFret());
        assertEquals(15, def.endFret());
        assertEquals(FretboardViewProfileSnapshot.NEXT_GUIDES, def.nextChordMode());
        assertEquals(2, def.nextChordLeadBeats());
        assertTrue(def.showVoiceLeadArrows());
        assertTrue(def.showActiveVoicing());
        assertTrue(def.showMoneyNote());
        assertEquals(FretboardViewProfileSnapshot.LABELS_CHORD_DEGREES, def.labelMode());
        assertEquals("", def.keyOverrideTonic());
        assertEquals("", def.keyOverrideMode());
        assertFalse(def.hasKeyOverride());

        FretboardViewProfileSnapshot custom = def
                .withFloorMode(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES)
                .withFocusMode(FretboardViewProfileSnapshot.FOCUS_FOLLOW_VOICING)
                .withCustomZoneStartFret(7)
                .withFretRange(0, 22)
                .withNextChordMode(FretboardViewProfileSnapshot.NEXT_ALL)
                .withNextChordLeadBeats(4)
                .withShowVoiceLeadArrows(false)
                .withShowActiveVoicing(false)
                .withShowMoneyNote(false)
                .withLabelMode(FretboardViewProfileSnapshot.LABELS_NOTES)
                .withKeyOverride("E", "Dorian");
        assertTrue(custom.hasKeyOverride());

        String json = MAPPER.writeValueAsString(custom);
        FretboardViewProfileSnapshot decoded = MAPPER.readValue(json, FretboardViewProfileSnapshot.class);
        assertEquals(custom, decoded);
    }

    @Test
    void compactConstructorNormalizesInvalidValuesAndIgnoresUnknownJsonFields() throws Exception {
        String raw = """
                {
                  "floorMode": "unknown_mode",
                  "focusMode": "bogus",
                  "customZoneStartFret": 99,
                  "startFret": -3,
                  "endFret": 0,
                  "nextChordMode": "weird",
                  "nextChordLeadBeats": 3,
                  "showVoiceLeadArrows": true,
                  "showActiveVoicing": true,
                  "showMoneyNote": true,
                  "labelMode": "invalid",
                  "keyOverrideTonic": "  Bb ",
                  "keyOverrideMode": " Mixolydian ",
                  "futureField": 123
                }
                """;
        FretboardViewProfileSnapshot snap = MAPPER.readValue(raw, FretboardViewProfileSnapshot.class);
        assertEquals(FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC, snap.floorMode());
        assertEquals(FretboardViewProfileSnapshot.FOCUS_FULL, snap.focusMode());
        assertEquals(18, snap.customZoneStartFret());
        assertEquals(0, snap.startFret());
        assertEquals(15, snap.endFret());
        assertEquals(FretboardViewProfileSnapshot.NEXT_GUIDES, snap.nextChordMode());
        assertEquals(2, snap.nextChordLeadBeats());
        assertEquals(FretboardViewProfileSnapshot.LABELS_CHORD_DEGREES, snap.labelMode());
        assertEquals("Bb", snap.keyOverrideTonic());
        assertEquals("Mixolydian", snap.keyOverrideMode());

        // Start fret high -> endFret clamped to at least startFret + 5 (and <= 22)
        FretboardViewProfileSnapshot highRange = snap.withFretRange(10, 11);
        assertEquals(10, highRange.startFret());
        assertEquals(15, highRange.endFret());
    }

    @Test
    void partialJsonObjectWithMissingFieldsUsesDefaultValuesRatherThanZeroOrFalse() throws Exception {
        String partial = """
                {
                  "floorMode": "hybrid_blues"
                }
                """;
        FretboardViewProfileSnapshot snap = MAPPER.readValue(partial, FretboardViewProfileSnapshot.class);
        FretboardViewProfileSnapshot def = FretboardViewProfileSnapshot.defaults();
        assertEquals(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES, snap.floorMode());
        assertEquals(def.focusMode(), snap.focusMode());
        assertEquals(FretboardViewProfileSnapshot.DEFAULT_CUSTOM_ZONE_START_FRET, snap.customZoneStartFret());
        assertEquals(def.startFret(), snap.startFret());
        assertEquals(def.endFret(), snap.endFret());
        assertEquals(def.nextChordMode(), snap.nextChordMode());
        assertEquals(def.nextChordLeadBeats(), snap.nextChordLeadBeats());
        assertTrue(snap.showVoiceLeadArrows(), "Missing showVoiceLeadArrows must default to true");
        assertTrue(snap.showActiveVoicing(), "Missing showActiveVoicing must default to true");
        assertTrue(snap.showMoneyNote(), "Missing showMoneyNote must default to true");
        assertEquals(def.labelMode(), snap.labelMode());
        assertEquals("", snap.keyOverrideTonic());
        assertEquals("", snap.keyOverrideMode());
    }
}
