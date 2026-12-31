package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmCapabilities;
import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9PlanValidatorAndRepairTest {

    @Test
    void rejectsInactivePresenceOnAc20RepairsToHiCutOnTurn2AppliesAndRestoresExactUndoWire16() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        AtomicInteger callCount = new AtomicInteger(0);
        AtomicReference<String> turn2RepairPrompt = new AtomicReference<>("");

        LlmClient repairingMock = new LlmClient() {
            @Override
            public String provider() {
                return "test-mock";
            }

            @Override
            public String defaultModel() {
                return "fm9-repair-test";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                int turn = callCount.incrementAndGet();
                if (turn == 1) {
                    // Turn 1: Faulty attempt writing inactive DISTORT_PRESENCE on AC-20 12AX7 Treble!
                    return new ChatResponse("""
                            {
                              "summary": "Tame top-end glassiness on AC-20",
                              "actions": [
                                {
                                  "kind": "set_param",
                                  "block": "AMP1",
                                  "instance": 1,
                                  "param": "DISTORT_PRESENCE",
                                  "value": 3.2,
                                  "reason": "Smooth top end"
                                }
                              ]
                            }
                            """, "end_turn", defaultModel(), 120, 80, null);
                }
                // Turn 2: Inspect repair feedback and fix to active Class-A Hi Cut (DISTORT_PAHICUT) + Preamp DISTORT_HICUT
                String lastUserMsg = request.messages.get(request.messages.size() - 1).text;
                turn2RepairPrompt.set(lastUserMsg);
                return new ChatResponse("""
                        {
                          "summary": "Roll off AC-20 Class-A top-end chime using active Hi Cut controls",
                          "actions": [
                            {
                              "kind": "set_param",
                              "block": "AMP1",
                              "instance": 1,
                              "param": "DISTORT_PAHICUT",
                              "value": 5.4,
                              "reason": "Authentic Class-A Hi Cut damping"
                            },
                            {
                              "kind": "set_param",
                              "block": "AMP1",
                              "instance": 1,
                              "param": "DISTORT_HICUT",
                              "value": 8500.0,
                              "reason": "Gentle preamp high-frequency rolloff"
                            }
                          ]
                        }
                        """, "end_turn", defaultModel(), 150, 95, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                return complete(request);
            }
        };

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(
                sim, catalog, new LlmClientHandle(repairingMock), null)) {

            FullRigSnapshot preSnap = engine.rigApi().readFullRigSnapshot();
            int prePaHiCutWire = preSnap.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow()
                    .params().get("DISTORT_PAHICUT").wire16();
            int preHiCutWire = preSnap.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow()
                    .params().get("DISTORT_HICUT").wire16();

            // 1. Plan runs Turn 1 -> rejects DISTORT_PRESENCE -> RepairLoop repairs on Turn 2
            Fm9PlanProposal proposal = engine.plan("Smooth the top end on my AC-20", false);
            assertTrue(proposal.ok(), "Expected auto-repaired plan to succeed: " + proposal.error());
            assertEquals(2, callCount.get(), "Expected exactly 1 repair turn after Turn-1 validation failure");
            assertTrue(turn2RepairPrompt.get().contains("DISTORT_PRESENCE is inactive"),
                    "Repair prompt must explain why DISTORT_PRESENCE was rejected: " + turn2RepairPrompt.get());
            assertTrue(turn2RepairPrompt.get().contains("DISTORT_PAHICUT"),
                    "Repair prompt must name active Class-A Hi Cut control");
            assertEquals(2, proposal.actions().size());
            assertFalse(proposal.hasBlockingErrors());

            // 2. Apply repaired plan -> verifies via 0x1F bulk_read
            Fm9ApplyReport report = engine.applyPlan(proposal);
            assertTrue(report.ok(), report.summary() + " " + report.details());
            assertEquals(2, report.appliedCount());
            assertEquals(0, report.failedCount());
            assertTrue(engine.fetchSnapshots().undoAvailable());

            FullRigSnapshot appliedSnap = engine.rigApi().readFullRigSnapshot();
            var ampApplied = appliedSnap.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow();
            assertEquals(5.4, ampApplied.params().get("DISTORT_PAHICUT").numericValue(), 0.02);
            assertEquals(8500.0, ampApplied.params().get("DISTORT_HICUT").numericValue(), 80.0);

            // 3. Undo restores exact pre-apply wire16 values!
            assertTrue(engine.undo());
            FullRigSnapshot undoneSnap = engine.rigApi().readFullRigSnapshot();
            var ampUndone = undoneSnap.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow();
            assertEquals(prePaHiCutWire, ampUndone.params().get("DISTORT_PAHICUT").wire16());
            assertEquals(preHiCutWire, ampUndone.params().get("DISTORT_HICUT").wire16());
        }
    }
}
