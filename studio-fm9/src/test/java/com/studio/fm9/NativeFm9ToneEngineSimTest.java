package com.studio.fm9;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class NativeFm9ToneEngineSimTest {

    @Test
    void multitapDeepPlanValidatesAppliesAndVerifiesTypeEnumsSubdivisionsAndContinuousKnobs() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        LlmClient multitapPlanner = new LlmClient() {
            @Override
            public String provider() {
                return "test-mock";
            }

            @Override
            public String defaultModel() {
                return "multitap-deep-test";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                // Verify Tier-2 context builder expanded MULTITAP schema into system prompt!
                assertTrue(request.system.contains("MULTITAP_LFOTYPE1"),
                        "Expected Tier-2 prompt expansion for MULTITAP");
                return new ChatResponse("""
                        {
                          "summary": "Engage MultiTap Diffusor wash with Triangle LFO and dotted-eighth Tap 1",
                          "actions": [
                            {
                              "kind": "set_type",
                              "block": "MULTITAP",
                              "instance": 1,
                              "type_name": "Diffusor",
                              "reason": "Switch MultiTap algorithm to lush 4-tap Diffusor"
                            },
                            {
                              "kind": "set_enum",
                              "block": "MULTITAP",
                              "instance": 1,
                              "param": "MULTITAP_LFOTYPE1",
                              "option": "Triangle",
                              "reason": "Smooth linear triangle LFO modulation"
                            },
                            {
                              "kind": "set_enum",
                              "block": "MULTITAP",
                              "instance": 1,
                              "param": "MULTITAP_TEMPO1",
                              "option": "1/8 Dot",
                              "reason": "Lock Tap 1 rhythmic bounce to dotted-eighth groove"
                            },
                            {
                              "kind": "set_param",
                              "block": "MULTITAP",
                              "instance": 1,
                              "param": "MULTITAP_RATE1",
                              "value": 0.35,
                              "reason": "Slow chorusing drift on LFO 1"
                            },
                            {
                              "kind": "set_param",
                              "block": "MULTITAP",
                              "instance": 1,
                              "param": "MULTITAP_DIFFMIX",
                              "value": 65.0,
                              "reason": "Rich smear density without drowning dry pick transient"
                            },
                            {
                              "kind": "set_bypass",
                              "block": "MULTITAP",
                              "instance": 1,
                              "bypassed": false,
                              "reason": "Engage MultiTap 1 on signal chain"
                            }
                          ]
                        }
                        """, "end_turn", defaultModel(), 300, 180, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                return complete(request);
            }
        };

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(
                sim, catalog, new LlmClientHandle(multitapPlanner), null)) {

            Fm9PlanProposal proposal = engine.plan(
                    "Set up a MultiTap Diffusor wash with Triangle LFO and 1/8 Dot tap tempo", false);
            assertTrue(proposal.ok(), "MultiTap plan must validate cleanly: " + proposal.error());
            assertEquals(6, proposal.actions().size());
            assertTrue(proposal.actions().get(1).humanLine().contains("TRIANGLE"),
                    "Expected humanLine to show set_enum option label: " + proposal.actions().get(1).humanLine());

            Fm9ApplyReport report = engine.applyPlan(proposal);
            assertTrue(report.ok(), report.summary() + " " + report.details());
            assertEquals(6, report.appliedCount());
            assertEquals(0, report.failedCount());

            FullRigSnapshot after = engine.rigApi().readFullRigSnapshot();
            RigBlockSnapshot mt = after.blocks().stream()
                    .filter(b -> "MULTITAP".equals(b.family())).findFirst().orElseThrow();
            assertFalse(mt.bypassed(), "MultiTap 1 must be engaged");
            assertEquals("Diffusor", mt.params().get("MULTITAP_BASETYPE").optionLabel());
            assertEquals("TRIANGLE", mt.params().get("MULTITAP_LFOTYPE1").optionLabel());
            assertEquals("1/8 DOT", mt.params().get("MULTITAP_TEMPO1").optionLabel());
            assertEquals(0.35, mt.params().get("MULTITAP_RATE1").numericValue(), 0.015);
            assertEquals(65.0, mt.params().get("MULTITAP_DIFFMIX").numericValue(), 0.5);
        }
    }

    @Test
    void hardwareReadsScenesTempoAndUndoRemainFunctionalWithoutConfiguredLlmKey() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(
                sim, catalog, new LlmClientHandle(null), null)) {
            assertFalse(engine.isLlmAvailable());
            assertTrue(engine.fetchState().connected());
            assertTrue(engine.setTempo(112));
            assertEquals(112, sim.tempoBpm());
            assertTrue(engine.setScene(4));
            assertEquals(4, engine.fetchState().activeScene());

            Fm9PlanProposal noKeyPlan = engine.plan("Add dotted eighth delay", false);
            assertFalse(noKeyPlan.ok());
            assertTrue(noKeyPlan.error().contains("AI Provider, API Key & Model"));
        }
    }
}
