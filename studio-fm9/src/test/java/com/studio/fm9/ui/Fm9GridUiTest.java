package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmCapabilities;
import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.DiffKind;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9GridCanvas.CellFace;
import com.studio.fm9.ui.Fm9GridCanvas.CellKind;
import com.studio.fm9.ui.Fm9GridCanvas.ViewMode;

class Fm9GridUiTest {

    private static final String PARALLEL_DIFF_PLAN_JSON = """
            {
              "summary": "Insert Phaser 1 pre-amp, remove Chorus 1, move Plex 1 onto parallel Row 2, and tighten Amp 1 Bass.",
              "inspect_requests": [],
              "actions": [
                {
                  "kind": "insert_block",
                  "block": "PHASER",
                  "instance": 1,
                  "after": "COMP 1"
                },
                {
                  "kind": "remove_block",
                  "block": "CHORUS",
                  "instance": 1,
                  "bridge_with_shunt": true
                },
                {
                  "kind": "add_parallel_branch",
                  "split_after": "CAB 1",
                  "merge_into": "OUTPUT 1",
                  "blocks": ["PLEX 1"],
                  "wet_only": true
                },
                {
                  "kind": "set_param",
                  "block": "AMP",
                  "instance": 1,
                  "param": "DISTORT_BASS",
                  "value": 3.5
                },
                {
                  "kind": "set_type",
                  "block": "PLEX",
                  "instance": 1,
                  "type_name": "Shimmer Verb"
                },
                {
                  "kind": "set_param",
                  "block": "PLEX",
                  "instance": 1,
                  "param": "PLEX_MIX",
                  "value": 100.0
                },
                {
                  "kind": "set_enum",
                  "block": "PLEX",
                  "instance": 1,
                  "param": "PLEX_BYPASSMODE",
                  "option": "MUTE FX IN"
                },
                {
                  "kind": "set_param",
                  "block": "PLEX",
                  "instance": 1,
                  "param": "PLEX_LEVEL",
                  "value": -8.0
                }
              ]
            }
            """;

    private static LlmClient stubTopologyLlm() {
        return new LlmClient() {
            @Override
            public String provider() {
                return "test-stub";
            }

            @Override
            public String defaultModel() {
                return "stub";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                return new ChatResponse(PARALLEL_DIFF_PLAN_JSON, "end_turn", "stub", 100, 100, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, java.util.function.Consumer<String> onText) {
                return complete(request);
            }
        };
    }

    @Test
    void canvasFaceOfDiffOverlayDrawerAndTabStaySyncedAndConfirmUpdatesHardware() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        int phaser1Id = catalog.block("PHASER").orElseThrow().effectIdForInstance(1).orElseThrow();
        int chorus1Id = catalog.block("CHORUS").orElseThrow().effectIdForInstance(1).orElseThrow();
        int plex1Id = catalog.block("PLEX").orElseThrow().effectIdForInstance(1).orElseThrow();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        LlmClientHandle llmHandle = new LlmClientHandle(stubTopologyLlm());
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llmHandle, null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, true, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "Key E Dorian, 118 BPM", null, bus);

        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            drawerHolder[0] = new Fm9ToneDrawer(controller, () -> { });
            tabHolder[0] = new Fm9RigTabPanel(controller);
        });
        Fm9ToneDrawer drawer = drawerHolder[0];
        Fm9RigTabPanel rigTab = tabHolder[0];

        try {
            // 1. Hydrate live 6x14 grid from SimFM9 Preset 017
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                Fm9GridCanvas canvas = rigTab.gridCanvas();
                assertEquals(ViewMode.LIVE, canvas.viewMode());
                assertEquals("", canvas.provenanceCaption());

                CellFace ampFace = canvas.faceOf(2, 4);
                assertEquals(CellKind.BLOCK, ampFace.kind());
                assertEquals("Amp 1", ampFace.label());
                assertEquals("D", ampFace.channel());
                assertFalse(ampFace.bypassed());

                CellFace chorusFace = canvas.faceOf(2, 6);
                assertEquals("Cho 1", chorusFace.label());
                assertTrue(rigTab.cpuPillText().startsWith("CPU ") && rigTab.cpuPillText().endsWith("%"),
                        "Unexpected CPU pill: " + rigTab.cpuPillText());
            });

            // 2. Submit topology plan from the Performance Drawer -> Tab 5 auto-switches to DIFF_OVERLAY!
            SwingUtilities.invokeAndWait(() -> {
                controller.setWholeRigMode(true);
                drawer.promptInput().setText("Add parallel Plex shimmer on row 2 and insert Phaser 1 pre-amp");
                drawer.submitPlanFromInput();
            });
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertNotNull(drawer.pendingProposal(), "Expected pending proposal; transcript:\n" + drawer.transcriptText());
                assertNotNull(controller.pendingProposal());
                assertFalse(controller.pendingProposal().hasBlockingErrors(),
                        "Stub parallel plan must validate cleanly: " + controller.pendingProposal().actions());

                Fm9GridCanvas canvas = rigTab.gridCanvas();
                assertEquals(ViewMode.DIFF_OVERLAY, canvas.viewMode(),
                        "New proposal must auto-switch FM9 Rig canvas to DIFF_OVERLAY");
                assertEquals(Fm9GridCanvas.DIFF_CAPTION, canvas.provenanceCaption());

                // Verify +NEW (Phaser 1), REMOVED (Chorus 1 in diff), MOVED (Plex 1), and ✎MOD (Amp 1)
                boolean sawAddedPhaser = false;
                boolean sawRemovedChorus = controller.pendingProposal().gridDiff().blocks().stream()
                        .anyMatch(bd -> bd.effectId() == chorus1Id && bd.kind() == DiffKind.REMOVED);
                boolean sawMovedPlex = false;
                boolean sawModifiedAmp = false;
                for (int r = 0; r < 6; r++) {
                    for (int c = 0; c < 14; c++) {
                        CellFace f = canvas.faceOf(r, c);
                        if (f.kind() == CellKind.BLOCK) {
                            if (f.label().startsWith("Pha") && f.diffKind() == DiffKind.ADDED) {
                                sawAddedPhaser = true;
                            }
                            if (f.label().startsWith("Plex") && f.diffKind() == DiffKind.MOVED) {
                                sawMovedPlex = true;
                            }
                            if (f.label().equals("Amp 1") && f.modifiedParamCount() >= 1) {
                                sawModifiedAmp = true;
                            }
                        }
                    }
                }
                assertTrue(sawAddedPhaser, "Expected +NEW Phaser 1 badge on DIFF_OVERLAY");
                assertTrue(sawRemovedChorus, "Expected Chorus 1 REMOVED in proposed grid diff");
                assertTrue(sawMovedPlex, "Expected MOVED Plex 1 on DIFF_OVERLAY");
                assertTrue(sawModifiedAmp, "Expected ✎MOD count on Amp 1");

                // PROPOSED view mode renders explicit provenance caption
                canvas.setViewMode(ViewMode.PROPOSED);
                assertEquals(Fm9GridCanvas.PROPOSED_CAPTION, canvas.provenanceCaption());
                canvas.setViewMode(ViewMode.DIFF_OVERLAY);
            });

            // 3. Confirm from Drawer -> applies topology + params, arms Undo, clears diff, snaps back to LIVE!
            SwingUtilities.invokeAndWait(drawer::confirmPendingPlanAsync);
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertNull(controller.pendingProposal());
                assertEquals(ViewMode.LIVE, rigTab.gridCanvas().viewMode());
                assertTrue(controller.snapshotStatus().undoAvailable(), "Confirming plan must arm Undo");
                assertTrue(controller.liveGrid().findEffectId(phaser1Id).isPresent(), "Phaser 1 must be live on grid");
                assertTrue(controller.liveGrid().findEffectId(chorus1Id).isEmpty(), "Chorus 1 must be removed");
                GridCoord plexPos = controller.liveGrid().findEffectId(plex1Id).orElseThrow();
                assertTrue(plexPos.row() != 2, "Plex 1 must be moved off spine row 2 onto a parallel row");
            });

            // 4. Undo restores original 6x14 layout (Chorus 1 back, Phaser 1 gone, Plex 1 back on spine row 2)!
            SwingUtilities.invokeAndWait(controller::undoAsync);
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.liveGrid().findEffectId(chorus1Id).isPresent(), "Undo must restore Chorus 1");
                assertTrue(controller.liveGrid().findEffectId(phaser1Id).isEmpty(), "Undo must remove Phaser 1");
                assertEquals(2, controller.liveGrid().findEffectId(plex1Id).orElseThrow().row(),
                        "Undo must restore Plex 1 back to spine row 2");
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                drawer.close();
                rigTab.close();
            });
            controller.close();
            tempoSync.close();
            engine.close();
            llmHandle.close();
            bus.close();
        }
    }

    @Test
    void directManualEditAutoArmsUndoAndRestoresCleanly() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        int phaser1Id = catalog.block("PHASER").orElseThrow().effectIdForInstance(1).orElseThrow();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        LlmClientHandle llmHandle = new LlmClientHandle(null);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llmHandle, null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, true, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);

        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertFalse(controller.snapshotStatus().undoAvailable(), "Undo starts unarmed");
            assertTrue(controller.liveGrid().findEffectId(phaser1Id).isEmpty(), "Phaser 1 starts off-grid");

            // Direct manual block placement (Decision D6): applies immediately and auto-arms Undo!
            SwingUtilities.invokeAndWait(() -> controller.placeBlockAtAsync("PHASER", 1, 1, 4));
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertTrue(controller.snapshotStatus().undoAvailable(), "First direct manual edit must auto-arm Undo");
            assertEquals(new GridCoord(1, 4), controller.liveGrid().findEffectId(phaser1Id).orElseThrow());

            // Undo removes the manually placed block cleanly
            SwingUtilities.invokeAndWait(controller::undoAsync);
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertTrue(controller.liveGrid().findEffectId(phaser1Id).isEmpty(), "Undo must revert manual placement");
        } finally {
            controller.close();
            tempoSync.close();
            engine.close();
            llmHandle.close();
            bus.close();
        }
    }
}
