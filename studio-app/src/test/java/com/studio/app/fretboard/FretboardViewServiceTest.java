package com.studio.app.fretboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.app.profile.StudioProfileSnapshot;
import com.studio.events.FretboardViewProfileSnapshot;

class FretboardViewServiceTest {

    @Test
    void mutationsUpdateAtomicallyFireOnlyOnActualChangeAndToggleCustomZone() {
        FretboardViewService svc = new FretboardViewService();
        AtomicInteger notifications = new AtomicInteger();
        svc.addChangeListener(notifications::incrementAndGet);

        // No-op mutation must not fire listeners
        svc.setFloorMode(FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC);
        assertEquals(0, notifications.get());

        svc.setFloorMode(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES);
        assertEquals(1, notifications.get());
        assertEquals(FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES, svc.captureSnapshot().floorMode());

        // Cycle next-chord mode: guides -> all -> off -> guides
        svc.cycleNextChordMode();
        assertEquals(FretboardViewProfileSnapshot.NEXT_ALL, svc.captureSnapshot().nextChordMode());
        svc.cycleNextChordMode();
        assertEquals(FretboardViewProfileSnapshot.NEXT_OFF, svc.captureSnapshot().nextChordMode());
        svc.cycleNextChordMode();
        assertEquals(FretboardViewProfileSnapshot.NEXT_GUIDES, svc.captureSnapshot().nextChordMode());

        // Click fret 7 -> Custom Zone centered at 7 (starts at fret 5: 5..9); clicking again clears to Full
        svc.toggleCustomZoneCenteredAt(7);
        assertEquals(FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE, svc.captureSnapshot().focusMode());
        assertEquals(5, svc.captureSnapshot().customZoneStartFret());

        svc.toggleCustomZoneCenteredAt(7);
        assertEquals(FretboardViewProfileSnapshot.FOCUS_FULL, svc.captureSnapshot().focusMode());

        // Manual key override set and clear
        svc.setKeyOverride("E", "Dorian");
        assertTrue(svc.captureSnapshot().hasKeyOverride());
        svc.clearKeyOverride();
        assertFalse(svc.captureSnapshot().hasKeyOverride());
    }

    @Test
    void legacyStudioProfileJsonWithoutFretboardViewDeserializesToDefaults() throws Exception {
        String legacyJson = """
                {
                  "schemaVersion": 1,
                  "profileId": "legacy-jam",
                  "name": "Legacy Jam",
                  "savedAtEpochMs": 1700000000000
                }
                """;
        StudioProfileSnapshot snap = new ObjectMapper().readValue(legacyJson, StudioProfileSnapshot.class);
        assertEquals(FretboardViewProfileSnapshot.defaults(), snap.fretboardView());
        assertEquals("Legacy Jam", snap.name());
    }
}
