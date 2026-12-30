package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.studio.events.StudioEvent;

class PerformanceCockpitTempoStatusTest {

    @Test
    void showsFfmpegAtempoFallbackBackendNameAcrossAllTempoStatusStates() {
        StudioEvent.LoopTempoStateEvent nativeEv = new StudioEvent.LoopTempoStateEvent(
                120.0, 120.0, 120.0, "locked", false, "atempo", "", 1L);
        StudioEvent.LoopTempoStateEvent stretchingEv = new StudioEvent.LoopTempoStateEvent(
                120.0, 120.0, 132.0, "locked", true, "atempo", "", 2L);
        StudioEvent.LoopTempoStateEvent shiftedEv = new StudioEvent.LoopTempoStateEvent(
                120.0, 132.0, 132.0, "locked", false, "atempo", "", 3L);
        StudioEvent.LoopTempoStateEvent frozenEv = new StudioEvent.LoopTempoStateEvent(
                120.0, 124.0, 124.0, "type_ii_wander", false, "atempo", "Wander frozen (Groove Lock)", 4L);
        StudioEvent.LoopTempoStateEvent r3Ev = new StudioEvent.LoopTempoStateEvent(
                120.0, 126.0, 126.0, "locked", false, "R3", "", 5L);

        assertTrue(PerformanceCockpitPanel.isAtempoFallbackBackend("atempo"));
        assertFalse(PerformanceCockpitPanel.isAtempoFallbackBackend("R3"));

        for (StudioEvent.LoopTempoStateEvent ev : new StudioEvent.LoopTempoStateEvent[]{
                nativeEv, stretchingEv, shiftedEv, frozenEv}) {
            String text = PerformanceCockpitPanel.formatTempoStatusText(ev);
            assertTrue(text.contains("ffmpeg atempo"),
                    "Tempo status line must clearly display ffmpeg atempo fallback: " + text);
        }

        String r3Text = PerformanceCockpitPanel.formatTempoStatusText(r3Ev);
        assertTrue(r3Text.startsWith("R3"), "R3 status line should display R3 badge: " + r3Text);
        assertFalse(r3Text.contains("fallback"), "R3 should not be labeled fallback: " + r3Text);
    }
}
