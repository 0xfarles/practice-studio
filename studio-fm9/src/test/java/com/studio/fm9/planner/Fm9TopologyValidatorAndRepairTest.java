package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9TopologyValidatorAndRepairTest {

    @Test
    void rejectsDryDoublingParallelMixRepairsOnTurn2AppliesTopologyAndRestoresOnUndo() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        AtomicInteger turns = new AtomicInteger(0);
        AtomicReference<String> repairFeedback = new AtomicReference<>("");

        LlmClient mock = new LlmClient() {
            @Override
            public String provider() {
                return "test-mock";
            }

            @Override
            public String defaultModel() {
                return "topo-repair-test";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                // Verify 2D 6x14 ASCII grid was injected into system prompt!
                assertTrue(request.system.contains("LIVE FM9 6x14 ROUTING GRID"),
                        "Context builder must inject 6x14 ASCII routing grid");
                int t = turns.incrementAndGet();
                if (t == 1) {
                    // Turn 1: Faulty parallel wet Plex with Mix = 25% & THRU bypass (+6 dB dry doubling!)
                    return new ChatResponse("""
                            {
                              "summary": "Move Plex 1 onto parallel shimmer branch",
                              "actions": [
                                {
                                  "kind": "add_parallel_branch",
                                  "split_from": "CAB 1",
                                  "merge_into": "OUTPUT 1",
                                  "blocks": ["PLEX 1"],
                                  "wet_only": true,
                                  "reason": "Parallel shimmer wash"
                                },
                                {
                                  "kind": "set_param",
                                  "block": "PLEX",
                                  "instance": 1,
                                  "param": "PLEX_MIX",
                                  "value": 25.0,
                                  "reason": "Blend shimmer"
                                },
                                {
                                  "kind": "set_enum",
                                  "block": "PLEX",
                                  "instance": 1,
                                  "param": "PLEX_BYPASSMODE",
                                  "option": "THRU",
                                  "reason": "Bypass"
                                },
                                {
                                  "kind": "set_bypass",
                                  "block": "PLEX",
                                  "instance": 1,
                                  "bypassed": false,
                                  "reason": "Engage Plex"
                                }
                              ]
                            }
                            """, "end_turn", defaultModel(), 200, 150, null);
                }
                repairFeedback.set(request.messages.get(request.messages.size() - 1).text);
                return new ChatResponse("""
                        {
                          "summary": "Move Plex 1 onto parallel wet-only shimmer branch (100% wet, MUTE FX IN)",
                          "actions": [
                            {
                              "kind": "add_parallel_branch",
                              "split_from": "CAB 1",
                              "merge_into": "OUTPUT 1",
                              "blocks": ["PLEX 1"],
                              "wet_only": true,
                              "reason": "Parallel shimmer wash"
                            },
                            {
                              "kind": "set_param",
                              "block": "PLEX",
                              "instance": 1,
                              "param": "PLEX_MIX",
                              "value": 100.0,
                              "reason": "100% wet prevents +6 dB dry doubling"
                            },
                            {
                              "kind": "set_param",
                              "block": "PLEX",
                              "instance": 1,
                              "param": "PLEX_LEVEL",
                              "value": -8.0,
                              "reason": "Control shimmer blend cleanly via Level"
                            },
                            {
                              "kind": "set_enum",
                              "block": "PLEX",
                              "instance": 1,
                              "param": "PLEX_BYPASSMODE",
                              "option": "MUTE FX IN",
                              "reason": "Allow tails to ring out without dry leak"
                            },
                            {
                              "kind": "set_bypass",
                              "block": "PLEX",
                              "instance": 1,
                              "bypassed": false,
                              "reason": "Engage Plex"
                            }
                          ]
                        }
                        """, "end_turn", defaultModel(), 220, 170, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                return complete(request);
            }
        };

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(mock), null)) {
            Fm9GridModel initialGrid = Fm9GridModel.fromSnapshot(engine.rigApi().readFullRigSnapshot(), catalog);

            Fm9PlanProposal prop = engine.plan("Move Plex 1 to a parallel wet shimmer row", false);
            assertTrue(prop.ok(), "Expected repaired parallel plan to succeed: " + prop.error());
            assertEquals(2, turns.get(), "Expected 1 repair turn after Mix=25% / THRU rejection");
            assertTrue(repairFeedback.get().contains("+6 dB dry doubling"),
                    "Repair prompt must explain dry doubling: " + repairFeedback.get());
            assertTrue(prop.hasTopologyChanges());
            assertNotNull(prop.targetGrid());
            assertNotNull(prop.gridDiff());

            Fm9ApplyReport report = engine.applyPlan(prop);
            assertTrue(report.ok(), report.summary() + " " + report.details());

            FullRigSnapshot after = engine.rigApi().readFullRigSnapshot();
            RigBlockSnapshot plex = after.blocks().stream()
                    .filter(b -> "PLEX".equals(b.family())).findFirst().orElseThrow();
            assertFalse(plex.bypassed());
            assertEquals(100.0, plex.params().get("PLEX_MIX").numericValue(), 0.2);
            assertEquals(-8.0, plex.params().get("PLEX_LEVEL").numericValue(), 0.2);
            assertEquals("MUTE FX IN", plex.params().get("PLEX_BYPASSMODE").optionLabel());

            // 1-click Undo restores original serial grid bit-for-bit!
            assertTrue(engine.undo());
            Fm9GridModel undoneGrid = Fm9GridModel.fromSnapshot(engine.rigApi().readFullRigSnapshot(), catalog);
            assertEquals(initialGrid, undoneGrid, "Undo must restore original serial layout bit-for-bit");
        }
    }

    @Test
    void autoInjectsParallelWetGuardsBlocksEnhancerPreAmpBlocksCpuOverloadAndValidatesMultiChannel() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        FullRigSnapshot rig;
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null)) {
            rig = engine.rigApi().readFullRigSnapshot();
        }

        // 1. Omitted Mix/BypassMode/Level on parallel wet branch -> auto-injected cleanly!
        var omittedSpec = Fm9PlanCodec.parse("""
                {
                  "summary": "Parallel shimmer branch with defaults",
                  "actions": [
                    {
                      "kind": "add_parallel_branch",
                      "split_from": "CAB 1",
                      "merge_into": "OUTPUT 1",
                      "blocks": ["PLEX 1"],
                      "wet_only": true
                    }
                  ]
                }
                """);
        var autoVal = Fm9PlanValidator.validate(omittedSpec, rig, catalog);
        assertTrue(autoVal.ok(), "Expected auto-injected wet guards to validate: " + autoVal.blockingErrors());
        assertTrue(autoVal.actions().stream().anyMatch(a -> "PLEX_MIX".equals(a.param()) && Double.valueOf(100.0).equals(a.value())));
        assertTrue(autoVal.actions().stream().anyMatch(a -> "PLEX_BYPASSMODE".equals(a.param()) && "MUTE FX IN".equals(a.option())));
        assertTrue(autoVal.actions().stream().anyMatch(a -> "PLEX_LEVEL".equals(a.param()) && Double.valueOf(-9.0).equals(a.value())));
        assertFalse(autoVal.actions().stream().anyMatch(a -> "DELAY_MIX".equals(a.param())),
                "Main dry spine Delay 1 must NOT be forced to 100% wet when an off-spine parallel row is added");
        assertFalse(autoVal.actions().stream().anyMatch(a -> "REVERB_MIX".equals(a.param())),
                "Main dry spine Reverb 1 must NOT be forced to 100% wet when an off-spine parallel row is added");

        // 2. ENHANCER before AMP -> blocking error; DELAY before AMP -> amber warning only!
        var badEnhancer = Fm9PlanCodec.parse("""
                {
                  "summary": "Enhancer before amp",
                  "actions": [
                    {
                      "kind": "set_topology",
                      "stages": [{"lanes": [["ENHANCER", "AMP", "CAB"]]}]
                    }
                  ]
                }
                """);
        var enhVal = Fm9PlanValidator.validate(badEnhancer, rig, catalog);
        assertFalse(enhVal.ok(), "ENHANCER upstream of mono AMP must be blocked");
        assertTrue(String.join(" ", enhVal.blockingErrors()).contains("ENHANCER"));

        var preAmpDelay = Fm9PlanCodec.parse("""
                {
                  "summary": "Vintage pre-amp tape echo",
                  "actions": [
                    {
                      "kind": "set_topology",
                      "stages": [{"lanes": [["DELAY", "AMP", "CAB"]]}]
                    }
                  ]
                }
                """);
        var dlyVal = Fm9PlanValidator.validate(preAmpDelay, rig, catalog);
        assertTrue(dlyVal.ok(), "Pre-amp DELAY must be allowed with warning: " + dlyVal.blockingErrors());
        assertTrue(dlyVal.actions().get(0).validationWarnings().stream().anyMatch(w -> w.contains("mono-summing")));

        // 3. FM9 DSP CPU > 80% overload -> blocked cleanly!
        var cpuOverload = Fm9PlanCodec.parse("""
                {
                  "summary": "Massive DSP overload",
                  "actions": [
                    {
                      "kind": "set_topology",
                      "stages": [
                        {"lanes": [["DRIVE", "DRIVE", "AMP", "CAB"]]},
                        {"lanes": [
                          ["PLEX", "MULTITAP"],
                          ["PLEX", "MULTITAP"],
                          ["PITCH", "MEGATAP"],
                          ["PITCH", "TENTAP"],
                          ["NAMPLAYER", "REVERB"]
                        ]}
                      ]
                    }
                  ]
                }
                """);
        var cpuVal = Fm9PlanValidator.validate(cpuOverload, rig, catalog);
        assertFalse(cpuVal.ok(), "Overloaded >80% DSP rig must be rejected");
        assertTrue(String.join(" ", cpuVal.blockingErrors()).contains("DSP load"),
                "Expected DSP load error: " + cpuVal.blockingErrors());

        // 4. Multi-channel A-D voicing: switch AMP 1 Ch B -> USA MK IIC+ -> set 5-band Mark EQ -> return Ch D!
        var multiChSpec = Fm9PlanCodec.parse("""
                {
                  "summary": "Voice AMP 1 Ch B as Mesa Mark IIC+ lead while keeping Ch D AC-20",
                  "actions": [
                    {"kind": "set_channel", "block": "AMP", "instance": 1, "channel": "B"},
                    {"kind": "set_type", "block": "AMP", "instance": 1, "type_name": "USA MK IIC+"},
                    {"kind": "set_enum", "block": "AMP", "instance": 1, "param": "DISTORT_EQONOFF", "option": "ON"},
                    {"kind": "set_param", "block": "AMP", "instance": 1, "param": "DISTORT_EQ1", "value": 4.5},
                    {"kind": "set_channel", "block": "AMP", "instance": 1, "channel": "D"},
                    {"kind": "set_param", "block": "AMP", "instance": 1, "param": "DISTORT_PAHICUT", "value": 4.2}
                  ]
                }
                """);
        var multiChVal = Fm9PlanValidator.validate(multiChSpec, rig, catalog);
        assertTrue(multiChVal.ok(), "Multi-channel A-D subtype tracking must validate cleanly: " + multiChVal.blockingErrors());
        assertEquals(6, multiChVal.actions().size());
        for (Fm9Action a : multiChVal.actions()) {
            assertTrue(a.validationErrors().isEmpty());
        }
    }
}
