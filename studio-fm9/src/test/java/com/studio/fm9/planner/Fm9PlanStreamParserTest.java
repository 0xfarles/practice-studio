package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.fm9.planner.Fm9PlanStreamParser.Delta;

class Fm9PlanStreamParserTest {

    @Test
    void streamsEscapedThinkingSummaryAndNestedActionsAcrossOneCharChunks() {
        String raw = """
                ```json
                {
                  "thinking": "Use an \\"AC-20\\" voice \\u2014 warm chime.\\nSplit a parallel wet row for shimmer {clean dry}.",
                  "summary": "AC-20 ambient rig with parallel Plex shimmer",
                  "inspect_requests": [],
                  "actions": [
                    {
                      "kind": "set_topology",
                      "stages": [
                        {"lanes": [["COMP", "AMP", "CAB"]]},
                        {"lanes": [["DELAY"], {"blocks": ["PLEX"], "wet_only": true}]}
                      ],
                      "reason": "Parallel {wet} shimmer lane"
                    },
                    {
                      "kind": "set_type",
                      "block": "AMP",
                      "instance": 1,
                      "type_name": "AC-20 12AX7 Treble"
                    },
                    {
                      "kind": "set_param",
                      "block": "AMP",
                      "instance": 1,
                      "param": "DISTORT_PAHICUT",
                      "value": 5.25
                    },
                    {
                      "kind": "set_bypass",
                      "block": "PLEX",
                      "instance": 1,
                      "bypassed": false
                    }
                  ]
                }
                ```
                """;

        Fm9PlanStreamParser parser = new Fm9PlanStreamParser();
        StringBuilder thinking = new StringBuilder();
        StringBuilder summary = new StringBuilder();
        List<String> actions = new ArrayList<>();

        int firstThinkingChunk = -1;
        int firstActionChunk = -1;
        for (int i = 0; i < raw.length(); i++) {
            Delta d = parser.feed(raw.substring(i, i + 1));
            if (!d.thinkingDelta().isEmpty()) {
                if (firstThinkingChunk < 0) {
                    firstThinkingChunk = i;
                }
                thinking.append(d.thinkingDelta());
            }
            summary.append(d.summaryDelta());
            if (!d.completedActions().isEmpty()) {
                if (firstActionChunk < 0) {
                    firstActionChunk = i;
                }
                actions.addAll(d.completedActions());
            }
        }

        assertEquals(
                "Use an \"AC-20\" voice \u2014 warm chime.\nSplit a parallel wet row for shimmer {clean dry}.",
                thinking.toString());
        assertEquals("AC-20 ambient rig with parallel Plex shimmer", summary.toString());
        assertEquals(4, actions.size(), "Expected 4 completed action previews: " + actions);
        assertEquals("Topology: 2 stages (1 parallel), 5 blocks", actions.get(0));
        assertEquals("AMP 1 type → AC-20 12AX7 Treble", actions.get(1));
        assertEquals("AMP 1 DISTORT_PAHICUT = 5.25", actions.get(2));
        assertEquals("PLEX 1 engaged", actions.get(3));
        assertTrue(firstThinkingChunk >= 0 && firstThinkingChunk < firstActionChunk,
                "Thinking prose must stream live before the first action closes");
    }

    @Test
    void handlesArbitraryKeyOrderMissingThinkingAndCleanResetBetweenRepairAttempts() {
        Fm9PlanStreamParser parser = new Fm9PlanStreamParser();

        // Attempt 1: truncated partial JSON before reset
        Delta partial = parser.feed("{\"thinking\": \"Halfway thought that gets aborted");
        assertTrue(partial.thinkingDelta().startsWith("Halfway thought"));

        // Reset for Attempt 2 with actions before rationale and no markdown fence
        parser.reset();
        String attempt2 = """
                {
                  "actions": [
                    {"kind": "insert_block", "block": "PHASER", "instance": 1, "after": "COMP 1"},
                    {"kind": "remove_block", "block": "CHORUS", "instance": 1}
                  ],
                  "summary": "Swap Chorus for pre-amp Phaser",
                  "rationale": "Pre-amp phaser gives chewy funk motion."
                }
                """;
        Delta d = parser.feed(attempt2);
        assertEquals("Pre-amp phaser gives chewy funk motion.", d.thinkingDelta());
        assertEquals("Swap Chorus for pre-amp Phaser", d.summaryDelta());
        assertEquals(List.of("+ Insert PHASER 1 after COMP 1", "- Remove CHORUS 1"), d.completedActions());

        // Attempt 3: omitted thinking key still yields summary + actions cleanly
        parser.reset();
        Delta noThinking = parser.feed("""
                {"summary": "Quick tempo bump", "actions": [{"kind": "set_tempo", "value": 124}]}
                """);
        assertTrue(noThinking.thinkingDelta().isEmpty());
        assertEquals("Quick tempo bump", noThinking.summaryDelta());
        assertEquals(List.of("Tempo → 124 BPM"), noThinking.completedActions());
        assertFalse(noThinking.isEmpty());
    }
}
