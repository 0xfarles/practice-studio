package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.javabot.ai.LlmClientHandle;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.RawEditBufferSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.testsupport.ScriptedLlm;
import com.studio.fm9.ui.Fm9GridCanvas.ViewMode;

/**
 * Human-in-command: what was reviewed is what gets applied. A staged plan is a diff against the
 * rig it was planned on, so once that rig has moved, Confirm must refuse rather than quietly
 * rebuild the plan-time grid over the change.
 */
class Fm9StagedPlanGuardTest {

    private static final String INSERT_FILTER_PLAN = """
            {
              "summary": "Add a filter in front of the drive",
              "actions": [
                {"kind": "insert_block", "block": "FILTER", "instance": 1, "before": "DRIVE 1"}
              ]
            }
            """;

    private static final String DELAY_MIX_PLAN = """
            {
              "summary": "More delay",
              "actions": [
                {"kind": "set_param", "block": "DELAY", "instance": 1, "param": "DELAY_MIX", "value": 30}
              ]
            }
            """;

    private static final int CHORUS_1 = 78;
    private static final int FILTER_1_ROW = 2;

    private static long gridWriteFrames(SimFm9MidiTransport sim) {
        return sim.transmittedFrames().stream()
                .mapToInt(Fm9SysexProtocol::subFunctionByte)
                .filter(sub -> sub == Fm9SysexProtocol.SUB_GRID_PLACE || sub == Fm9SysexProtocol.SUB_GRID_CABLE)
                .count();
    }

    private static Fm9GridModel liveGrid(NativeFm9ToneEngine engine) {
        return Fm9GridModel.fromSnapshot(engine.rigApi().readFullRigSnapshot(), engine.catalog());
    }

    // ------------------------------------------------------------------
    // Engine: the authoritative check, made immediately before anything is sent
    // ------------------------------------------------------------------

    @Test
    void confirmRefusesAfterAManualGridEditInsteadOfRevertingIt() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (LlmClientHandle llm = ScriptedLlm.handle(INSERT_FILTER_PLAN);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llm, null)) {
            Fm9PlanProposal plan = engine.plan("add a filter before the drive", false);
            assertTrue(plan.ok(), plan.error());
            assertNotNull(plan.baseline());
            assertEquals("+1 block", plan.gridDiff().humanSummary().split(",")[0]);

            // After the review, the player deletes Chorus 1 by hand (bridged with a shunt).
            assertTrue(engine.rigApi().deleteCell(2, 6, true).ok());
            Fm9GridModel afterManualEdit = liveGrid(engine);
            assertTrue(afterManualEdit.findEffectId(CHORUS_1).isEmpty());

            sim.clearTransmittedFrames();
            Fm9ApplyReport report = engine.applyPlan(plan);

            assertFalse(report.ok());
            assertFalse(report.transmitted(), "refused before anything was sent");
            assertTrue(report.summary().contains("Rig changed since this plan was staged"), report.summary());
            assertTrue(report.summary().contains("routing grid changed"), report.summary());
            assertEquals(0L, gridWriteFrames(sim));
            assertEquals(afterManualEdit, liveGrid(engine), "Chorus 1 must not come back");

            // A fresh plan sees the current rig and applies cleanly.
            Fm9PlanProposal replanned = engine.plan("add a filter before the drive", false);
            Fm9ApplyReport applied = engine.applyPlan(replanned);
            assertTrue(applied.ok(), applied.summary() + " " + applied.details());
            assertTrue(liveGrid(engine).findEffectId(CHORUS_1).isEmpty(), "the manual delete is respected");
        }
    }

    @Test
    void confirmRefusesAfterASceneChangeAndWorksAgainOnceTheSceneIsBack() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (LlmClientHandle llm = ScriptedLlm.handle(DELAY_MIX_PLAN);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llm, null)) {
            Fm9PlanProposal plan = engine.plan("more delay", false);
            assertTrue(plan.ok(), plan.error());

            assertTrue(engine.setScene(3));
            Fm9ApplyReport refused = engine.applyPlan(plan);
            assertFalse(refused.ok());
            assertFalse(refused.transmitted());
            assertTrue(refused.summary().contains("the scene changed from 1 to 3"), refused.summary());

            assertTrue(engine.setScene(1));
            Fm9ApplyReport applied = engine.applyPlan(plan);
            assertTrue(applied.ok(), applied.summary() + " " + applied.details());
            assertTrue(applied.transmitted());
        }
    }

    @Test
    void confirmRefusesWhenABlockThePlanWritesToSwitchedChannelButNotForUnrelatedBlocks() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (LlmClientHandle llm = ScriptedLlm.handle(DELAY_MIX_PLAN);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llm, null)) {
            Fm9PlanProposal plan = engine.plan("more delay", false);
            assertTrue(plan.ok(), plan.error());

            // The amp is not part of this plan: switching its channel changes nothing about the review.
            assertTrue(engine.rigApi().setChannel("AMP", 1, "B"));
            // Delay 1 is: on channel B the reviewed "Mix -> 30" would land somewhere else.
            assertTrue(engine.rigApi().setChannel("DELAY", 1, "B"));

            Fm9ApplyReport refused = engine.applyPlan(plan);
            assertFalse(refused.ok());
            assertFalse(refused.transmitted());
            assertTrue(refused.summary().contains("switched from channel A to B"), refused.summary());

            assertTrue(engine.rigApi().setChannel("DELAY", 1, "A"));
            Fm9ApplyReport applied = engine.applyPlan(plan);
            assertTrue(applied.ok(), applied.summary() + " " + applied.details());
        }
    }

    @Test
    void confirmSendsNothingWhenNoUndoPointCanBeCaptured() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (LlmClientHandle llm = ScriptedLlm.handle(INSERT_FILTER_PLAN);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llm, null)) {
            Fm9PlanProposal plan = engine.plan("add a filter before the drive", false);
            assertTrue(plan.ok(), plan.error());
            Fm9GridModel before = liveGrid(engine);

            sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 3);
            sim.clearTransmittedFrames();
            Fm9ApplyReport report = engine.applyPlan(plan);

            assertFalse(report.ok());
            assertFalse(report.transmitted());
            assertEquals(0L, gridWriteFrames(sim));
            assertFalse(engine.fetchSnapshots().undoAvailable());
            assertEquals(before, liveGrid(engine));

            // The same plan is still good once the rig can be read again.
            assertTrue(engine.applyPlan(plan).ok());
            assertTrue(engine.fetchSnapshots().undoAvailable());
        }
    }

    // ------------------------------------------------------------------
    // SimWorkbench: Confirm availability, review mode and the grid canvas
    // ------------------------------------------------------------------

    @Test
    void confirmIsUnavailableWhileTheRigDiffersFromTheReviewAndAvailableAgainWhenItMatches() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open(INSERT_FILTER_PLAN)) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            RawEditBufferSnapshot reviewedRig = wb.engine().rigApi().captureSnapshot("as reviewed");

            wb.run(() -> controller.submitPlanAsync("add a filter before the drive"));
            wb.onEdt(() -> {
                assertNotNull(controller.pendingProposal(), controller.transcriptText());
                assertTrue(controller.canConfirmPendingPlan());
                assertEquals("", controller.pendingPlanStaleReason());
            });

            // The rig changes underneath the staged plan (front panel, another editor…).
            assertTrue(wb.engine().rigApi().deleteCell(2, 6, true).ok());
            wb.refresh();
            wb.onEdt(() -> {
                assertFalse(controller.canConfirmPendingPlan(), "the reviewed diff no longer describes the rig");
                assertTrue(controller.pendingPlanStaleReason().contains("routing grid changed"),
                        controller.pendingPlanStaleReason());
                assertTrue(controller.transcriptText().contains("staged plan is out of date"));
            });

            // Pressing Confirm anyway (⌘Enter still routes here) sends nothing and keeps the plan for review.
            Fm9GridModel changedRig = liveGrid(wb.engine());
            wb.sim().clearTransmittedFrames();
            wb.run(controller::confirmPendingPlanAsync);
            assertEquals(0L, gridWriteFrames(wb.sim()));
            assertEquals(changedRig, liveGrid(wb.engine()));
            wb.onEdt(() -> assertNotNull(controller.pendingProposal()));

            // Put the rig back exactly as it was reviewed: the plan is valid again, with no re-plan.
            assertTrue(wb.engine().rigApi().restoreSnapshot(reviewedRig));
            wb.refresh();
            wb.onEdt(() -> {
                assertEquals("", controller.pendingPlanStaleReason());
                assertTrue(controller.canConfirmPendingPlan());
            });

            wb.run(controller::confirmPendingPlanAsync);
            wb.onEdt(() -> {
                assertNull(controller.pendingProposal(), controller.transcriptText());
                assertTrue(controller.transcriptText().contains("✓ Verified"), controller.transcriptText());
                assertTrue(controller.liveGrid().findEffectId(CHORUS_1).isPresent());
                assertEquals(FILTER_1_ROW, controller.liveGrid()
                        .findEffectId(wb.engine().catalog().resolveEffectId("FILTER", 1).orElseThrow())
                        .orElseThrow().row());
            });
        }
    }

    @Test
    void directEditsAreRefusedWhileAPlanIsStagedAndTheCanvasOffersNoneOutsideLiveView() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open(INSERT_FILTER_PLAN)) {
            Fm9WorkbenchController controller = wb.controller();
            Fm9GridCanvas[] canvasHolder = new Fm9GridCanvas[1];
            wb.onEdt(() -> canvasHolder[0] = new Fm9GridCanvas(controller, null));
            Fm9GridCanvas canvas = canvasHolder[0];
            wb.refresh();
            GridCoord chorusCell = new GridCoord(2, 6);

            // No plan, Live view: the full edit menu.
            wb.onEdt(() -> {
                assertEquals("", canvas.directEditBlockedReason());
                JPopupMenu menu = canvas.buildContextMenu(chorusCell);
                assertTrue(menu.getComponentCount() > 3, "bypass, channel, delete, cables…");
            });

            wb.run(() -> controller.submitPlanAsync("add a filter before the drive"));
            Fm9GridModel reviewedRig = liveGrid(wb.engine());

            // Plan staged: every direct edit path is closed, whatever the view.
            for (ViewMode mode : List.of(ViewMode.LIVE, ViewMode.PROPOSED, ViewMode.DIFF_OVERLAY)) {
                wb.onEdt(() -> {
                    canvas.setViewMode(mode);
                    assertFalse(canvas.directEditBlockedReason().isEmpty(), "blocked in " + mode);
                    JPopupMenu menu = canvas.buildContextMenu(chorusCell);
                    assertEquals(1, menu.getComponentCount(), "only the explanation in " + mode);
                    assertFalse(menu.getComponent(0).isEnabled());
                });
            }

            wb.sim().clearTransmittedFrames();
            wb.run(() -> {
                controller.setSelectedCoord(chorusCell);
                canvas.setViewMode(ViewMode.PROPOSED);
                canvas.toggleSelectedBypass();
                canvas.setViewMode(ViewMode.LIVE);
                canvas.toggleSelectedBypass();
                controller.deleteCellAsync(2, 6, true);
                controller.setParamAsync("DELAY", 1, "DELAY_MIX", 55.0);
            });
            assertEquals(0L, gridWriteFrames(wb.sim()));
            assertTrue(wb.sim().transmittedFrames().stream()
                            .noneMatch(f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BYPASS),
                    "Space must not toggle bypass while a plan is staged");
            assertEquals(reviewedRig, liveGrid(wb.engine()));
            wb.onEdt(() -> {
                assertTrue(controller.transcriptText().contains("staged for review"), controller.transcriptText());
                assertTrue(controller.canConfirmPendingPlan(), "the plan is untouched and still confirmable");
            });

            // Discard: direct edits are back, but only in Live view (the others are not showing the live rig).
            wb.run(() -> controller.discardPendingPlan(""));
            wb.onEdt(() -> {
                canvas.setViewMode(ViewMode.PROPOSED);
                assertFalse(canvas.directEditBlockedReason().isEmpty());
                canvas.setViewMode(ViewMode.LIVE);
                assertEquals("", canvas.directEditBlockedReason());
            });
            wb.run(() -> controller.deleteCellAsync(2, 6, true));
            assertTrue(liveGrid(wb.engine()).findEffectId(CHORUS_1).isEmpty());
        }
    }

    @Test
    void aRefusedConfirmKeepsThePlanStagedSoItCanBeSentOnceTheFm9IsBack() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open(DELAY_MIX_PLAN)) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            wb.run(() -> controller.submitPlanAsync("more delay"));
            wb.onEdt(() -> assertTrue(controller.canConfirmPendingPlan()));

            // The cable comes out between review and Confirm.
            wb.sim().setConnected(false);
            wb.run(controller::confirmPendingPlanAsync);
            wb.onEdt(() -> {
                assertNotNull(controller.pendingProposal(), "nothing was sent, so nothing was consumed");
                assertFalse(controller.canConfirmPendingPlan(), "no FM9, no Confirm");
                assertFalse(controller.isBusy());
            });

            wb.sim().setConnected(true);
            wb.refresh();
            wb.onEdt(() -> assertTrue(controller.canConfirmPendingPlan()));
            wb.run(controller::confirmPendingPlanAsync);
            wb.onEdt(() -> {
                assertNull(controller.pendingProposal(), controller.transcriptText());
                assertTrue(controller.snapshotStatus().undoAvailable());
            });
        }
    }
}
