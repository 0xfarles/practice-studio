package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.studio.events.Fm9RigProfileSnapshot;
import com.studio.fm9.Fm9Models.ChatMessage;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9ChatReply;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * The workbench's threading contract: one device worker, polls queued behind operations, the
 * busy flag always lowered, one rig read per refresh; and what a saved profile rig has to pass
 * before any of it is written to the FM9.
 */
class Fm9WorkbenchControllerTest {

    private static final String INSERT_FILTER_PLAN = """
            {
              "summary": "Add a filter in front of the drive",
              "actions": [
                {"kind": "insert_block", "block": "FILTER", "instance": 1, "before": "DRIVE 1"}
              ]
            }
            """;

    private static final int CHORUS_1 = 78;

    /** The real engine on the simulator, with switches to make one call throw, stall, or be counted. */
    private static final class SwitchableService implements Fm9ToneService {
        private final NativeFm9ToneEngine engine;
        final AtomicInteger rigReads = new AtomicInteger();
        final AtomicInteger separateReads = new AtomicInteger();
        volatile String throwIn = "";
        volatile CountDownLatch applyStarted;
        volatile CountDownLatch releaseApply;

        SwitchableService(NativeFm9ToneEngine engine) {
            this.engine = engine;
        }

        private void maybeThrow(String call) {
            if (call.equals(throwIn)) {
                throw new IllegalStateException("simulated " + call + " failure");
            }
        }

        @Override
        public Fm9RigState fetchState() {
            separateReads.incrementAndGet();
            return engine.fetchState();
        }

        @Override
        public Optional<FullRigSnapshot> fetchFullSnapshot() {
            separateReads.incrementAndGet();
            return engine.fetchFullSnapshot();
        }

        @Override
        public RigRead fetchRig() {
            rigReads.incrementAndGet();
            maybeThrow("fetchRig");
            return engine.fetchRig();
        }

        @Override
        public Optional<Fm9RigApi> directRigApi() {
            return engine.directRigApi();
        }

        @Override
        public Fm9UnifiedCatalog catalog() {
            return engine.catalog();
        }

        @Override
        public boolean isLlmAvailable() {
            return engine.isLlmAvailable();
        }

        @Override
        public Fm9ChatReply chat(List<ChatMessage> messages) {
            maybeThrow("chat");
            return engine.chat(messages);
        }

        @Override
        public Fm9PlanProposal plan(String prompt, boolean wholeRig) {
            maybeThrow("plan");
            return engine.plan(prompt, wholeRig);
        }

        @Override
        public Fm9ApplyReport applyPlan(Fm9PlanProposal proposal) {
            maybeThrow("applyPlan");
            CountDownLatch started = applyStarted;
            CountDownLatch release = releaseApply;
            if (started != null && release != null) {
                started.countDown();
                try {
                    assertTrue(release.await(15, TimeUnit.SECONDS), "test never released the apply");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
            return engine.applyPlan(proposal);
        }

        @Override
        public boolean setTempo(int bpm) {
            return engine.setTempo(bpm);
        }

        @Override
        public boolean setScene(int scene1Based) {
            maybeThrow("setScene");
            return engine.setScene(scene1Based);
        }

        @Override
        public Fm9SnapshotStatus fetchSnapshots() {
            return engine.fetchSnapshots();
        }

        @Override
        public boolean undo() {
            maybeThrow("undo");
            return engine.undo();
        }

        @Override
        public boolean toggleAb() {
            maybeThrow("toggleAb");
            return engine.toggleAb();
        }

        @Override
        public void close() {
            // the engine is closed by the workbench helper
        }
    }

    private static Fm9GridModel deviceGrid(SimWorkbench wb) {
        return Fm9GridModel.fromSnapshot(wb.engine().rigApi().readFullRigSnapshot(), wb.engine().catalog());
    }

    private static long framesWith(SimFm9MidiTransport sim, int function, int subFunction) {
        return sim.transmittedFrames().stream()
                .filter(f -> Fm9SysexProtocol.functionByte(f) == function
                        && (subFunction < 0 || Fm9SysexProtocol.subFunctionByte(f) == subFunction))
                .count();
    }

    private static long writeFrames(SimFm9MidiTransport sim) {
        return framesWith(sim, Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE)
                + framesWith(sim, Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_CABLE)
                + framesWith(sim, Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_SET_CONT)
                + framesWith(sim, Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_SET_DISCRETE)
                + framesWith(sim, Fm9SysexProtocol.FN_BYPASS, -1)
                + framesWith(sim, Fm9SysexProtocol.FN_CHANNEL, -1);
    }

    // ------------------------------------------------------------------
    // Busy flag and failure reporting
    // ------------------------------------------------------------------

    @Test
    void anOperationThatThrowsIsReportedAndNeverLeavesTheWorkbenchBusy() throws Exception {
        SwitchableService[] svc = new SwitchableService[1];
        try (SimWorkbench wb = SimWorkbench.openWith(e -> svc[0] = new SwitchableService(e), INSERT_FILTER_PLAN)) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();

            svc[0].throwIn = "plan";
            wb.run(() -> controller.submitPlanAsync("add a filter"));
            wb.onEdt(() -> {
                assertFalse(controller.isBusy(), "a failed plan must not lock the workbench");
                assertNull(controller.pendingProposal());
                assertTrue(controller.transcriptText().contains("Planning failed: simulated plan failure"),
                        controller.transcriptText());
            });

            svc[0].throwIn = "";
            wb.run(() -> controller.submitPlanAsync("add a filter"));
            wb.onEdt(() -> assertNotNull(controller.pendingProposal(), controller.transcriptText()));

            svc[0].throwIn = "applyPlan";
            wb.run(controller::confirmPendingPlanAsync);
            wb.onEdt(() -> {
                assertFalse(controller.isBusy());
                assertTrue(controller.transcriptText().contains("Apply failed: simulated applyPlan failure"),
                        controller.transcriptText());
                assertNotNull(controller.pendingProposal(), "nothing was sent, so the plan is still there to retry");
                assertTrue(controller.rigState().connected(), "the rig was read again after the failure");
            });
            wb.run(() -> controller.discardPendingPlan("discarded"));

            for (String call : List.of("undo", "toggleAb", "setScene")) {
                svc[0].throwIn = call;
                wb.run(() -> {
                    switch (call) {
                        case "undo" -> controller.undoAsync();
                        case "toggleAb" -> controller.toggleAbAsync();
                        default -> controller.selectSceneAsync(2);
                    }
                });
                wb.onEdt(() -> {
                    assertFalse(controller.isBusy(), call + " left the workbench busy");
                    assertTrue(controller.transcriptText().contains("failed: simulated " + call + " failure"),
                            controller.transcriptText());
                });
            }

            // A rig read that throws shows the FM9 as unavailable, and the next good read brings it back.
            svc[0].throwIn = "fetchRig";
            wb.refresh();
            wb.onEdt(() -> {
                assertFalse(controller.isBusy());
                assertFalse(controller.rigState().connected());
                assertTrue(controller.rigState().errorMessage().contains("simulated fetchRig failure"),
                        controller.rigState().errorMessage());
                assertEquals(Fm9GridModel.empty(), controller.liveGrid());
            });
            svc[0].throwIn = "";
            wb.refresh();
            wb.onEdt(() -> {
                assertTrue(controller.rigState().connected());
                assertTrue(controller.liveGrid().findEffectId(CHORUS_1).isPresent());
            });

            // And the workbench still works end to end.
            wb.run(() -> controller.submitPlanAsync("add a filter"));
            wb.run(controller::confirmPendingPlanAsync);
            wb.onEdt(() -> {
                assertNull(controller.pendingProposal(), controller.transcriptText());
                assertFalse(controller.isBusy());
            });
        }
    }

    // ------------------------------------------------------------------
    // One read per refresh; polls wait their turn
    // ------------------------------------------------------------------

    @Test
    void oneRefreshReadsTheRigOnceSoSceneAndGridComeFromTheSameInstant() throws Exception {
        SwitchableService[] svc = new SwitchableService[1];
        try (SimWorkbench wb = SimWorkbench.openWith(e -> svc[0] = new SwitchableService(e))) {
            wb.refresh();
            wb.sim().clearTransmittedFrames();
            int readsBefore = svc[0].rigReads.get();

            wb.refresh();

            assertEquals(1, svc[0].rigReads.get() - readsBefore);
            assertEquals(0, svc[0].separateReads.get(), "summary and snapshot are never fetched separately");
            assertEquals(1L, framesWith(wb.sim(), Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ),
                    "one grid read on the wire per refresh");
            assertEquals(1L, framesWith(wb.sim(), Fm9SysexProtocol.FN_STATUS_DUMP, -1));
            assertTrue(framesWith(wb.sim(), Fm9SysexProtocol.FN_FIRMWARE, -1) <= 1L);
            assertEquals(0L, writeFrames(wb.sim()), "a refresh only reads");
            wb.onEdt(() -> assertEquals(wb.controller().fullSnapshot().activeScene(),
                    wb.controller().rigState().activeScene()));
        }
    }

    @Test
    void pollsRequestedDuringAnOperationWaitForItAndThenShowItsResult() throws Exception {
        SwitchableService[] svc = new SwitchableService[1];
        try (SimWorkbench wb = SimWorkbench.openWith(e -> svc[0] = new SwitchableService(e), INSERT_FILTER_PLAN)) {
            Fm9WorkbenchController controller = wb.controller();
            int filter1 = wb.engine().catalog().resolveEffectId("FILTER", 1).orElseThrow();
            wb.refresh();
            wb.run(() -> controller.submitPlanAsync("add a filter"));
            wb.onEdt(() -> assertTrue(controller.canConfirmPendingPlan(), controller.transcriptText()));

            svc[0].applyStarted = new CountDownLatch(1);
            svc[0].releaseApply = new CountDownLatch(1);
            wb.onEdt(controller::confirmPendingPlanAsync);
            assertTrue(svc[0].applyStarted.await(15, TimeUnit.SECONDS), "apply never started");
            int readsWhileApplying = svc[0].rigReads.get();

            // The poll timer fires several times while the apply is still on the device worker.
            for (int i = 0; i < 5; i++) {
                wb.onEdt(controller::refreshNowAsync);
            }
            Thread.sleep(150);
            assertEquals(readsWhileApplying, svc[0].rigReads.get(),
                    "no rig read may run alongside an operation that is rewiring the grid");
            wb.onEdt(() -> {
                assertTrue(controller.isBusy());
                assertTrue(controller.liveGrid().findEffectId(filter1).isEmpty(), "still the pre-apply view");
            });

            svc[0].releaseApply.countDown();
            wb.settle();

            assertEquals(readsWhileApplying + 2, svc[0].rigReads.get(),
                    "one read after the apply, and the five poll requests collapsed into one");
            Fm9GridModel onDevice = deviceGrid(wb);
            wb.onEdt(() -> {
                assertFalse(controller.isBusy());
                assertNull(controller.pendingProposal(), controller.transcriptText());
                assertEquals(onDevice, controller.liveGrid(), "the last thing shown is the newest read");
                assertTrue(controller.liveGrid().findEffectId(filter1).isPresent());
            });
        }
    }

    // ------------------------------------------------------------------
    // Saved profile rig
    // ------------------------------------------------------------------

    @Test
    void aSavedProfileRigIsRestoredWithUndoAndReportsWhichPresetItCameFrom() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            Fm9RigProfileSnapshot[] saved = new Fm9RigProfileSnapshot[1];
            wb.onEdt(() -> saved[0] = controller.captureCachedProfileSnapshot());
            assertNotNull(saved[0]);
            assertTrue(saved[0].hasUsableGrid());
            assertFalse(saved[0].firmwareVersion().isBlank(), "stamped with the firmware it was read under");
            Fm9GridModel savedGrid = deviceGrid(wb);

            // The rig moves on: Chorus 1 is deleted and the delay mix changed.
            assertTrue(wb.engine().rigApi().deleteCell(2, 6, true).ok());
            assertTrue(wb.engine().rigApi().setParam("DELAY", 1, "DELAY_MIX", 40.0).ok());
            Fm9GridModel changedGrid = deviceGrid(wb);
            wb.refresh();

            wb.run(() -> controller.applyProfileSnapshotAsync(saved[0]));
            assertEquals(savedGrid, deviceGrid(wb));
            assertEquals(22.0, delayMix(wb), 0.01);
            wb.onEdt(() -> {
                assertFalse(controller.isBusy());
                assertTrue(controller.transcriptText().contains("✓ Applied profile FM9 volatile rig"),
                        controller.transcriptText());
                assertTrue(controller.transcriptText().contains("Undo returns to the rig as it was"));
                assertTrue(controller.snapshotStatus().undoAvailable());
                assertEquals(savedGrid, controller.liveGrid());
            });

            wb.run(controller::undoAsync);
            assertEquals(changedGrid, deviceGrid(wb), "Undo returns to the rig the profile was loaded over");
            assertEquals(40.0, delayMix(wb), 0.01);

            // The same rig loaded while another preset is up says so.
            wb.sim().simulatePresetChange(18, "Other Preset");
            wb.refresh();
            wb.run(() -> controller.applyProfileSnapshotAsync(saved[0]));
            wb.onEdt(() -> assertTrue(controller.transcriptText().contains("onto the loaded preset 018 Other Preset"),
                    controller.transcriptText()));
        }
    }

    @Test
    void aSavedProfileRigThatCannotBeTrustedIsNotWritten() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            Fm9RigProfileSnapshot[] holder = new Fm9RigProfileSnapshot[1];
            wb.onEdt(() -> holder[0] = controller.captureCachedProfileSnapshot());
            Fm9RigProfileSnapshot good = holder[0];
            assertNotNull(good);

            assertTrue(wb.engine().rigApi().deleteCell(2, 6, true).ok());
            wb.refresh();
            Fm9GridModel liveBefore = deviceGrid(wb);

            // 1. Captured while the grid could not be read: blocks, but nothing placed.
            Fm9RigProfileSnapshot noGrid = new Fm9RigProfileSnapshot(good.presetNumber(), good.presetName(),
                    good.activeScene(), good.tempoBpm(), List.of(), good.blocks(), good.firmwareVersion());
            assertFalse(noGrid.hasUsableGrid());
            wb.sim().clearTransmittedFrames();
            wb.run(() -> controller.applyProfileSnapshotAsync(noGrid));
            assertEquals(0L, writeFrames(wb.sim()));
            assertEquals(liveBefore, deviceGrid(wb), "the live grid must not be cleared");
            wb.onEdt(() -> assertTrue(controller.transcriptText().contains("not captured completely"),
                    controller.transcriptText()));

            // 2. Saved under another firmware: the stored raw values may mean something else now.
            Fm9RigProfileSnapshot otherFirmware = new Fm9RigProfileSnapshot(good.presetNumber(), good.presetName(),
                    good.activeScene(), good.tempoBpm(), good.occupiedCells(), good.blocks(), "9.99");
            wb.sim().clearTransmittedFrames();
            wb.run(() -> controller.applyProfileSnapshotAsync(otherFirmware));
            assertEquals(0L, writeFrames(wb.sim()));
            assertEquals(liveBefore, deviceGrid(wb));
            wb.onEdt(() -> assertTrue(controller.transcriptText().contains("saved under firmware 9.99"),
                    controller.transcriptText()));

            // 3. The live rig cannot be read, so there is nothing to Undo back to.
            wb.sim().dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 12);
            wb.sim().clearTransmittedFrames();
            wb.run(() -> controller.applyProfileSnapshotAsync(good));
            assertEquals(0L, writeFrames(wb.sim()));
            wb.onEdt(() -> {
                assertEquals(3, occurrences(controller.transcriptText(), "not applied"),
                        controller.transcriptText());
                assertFalse(controller.snapshotStatus().undoAvailable(), "no Undo point was made up");
                assertFalse(controller.isBusy());
            });
        }
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
    }

    @Test
    void aRigThatWasNotReadCompletelyIsNeverOfferedForSavingInAProfile() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            wb.sim().dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 12);
            wb.refresh();
            wb.onEdt(() -> {
                assertFalse(controller.rigState().connected(), "an unreadable grid is an unreadable rig");
                assertNull(controller.captureCachedProfileSnapshot());
            });
        }
    }

    private static double delayMix(SimWorkbench wb) {
        return wb.engine().rigApi().readFullRigSnapshot().blocks().stream()
                .filter(b -> "DELAY".equals(b.family()) && b.instance() == 1)
                .findFirst().orElseThrow()
                .params().get("DELAY_MIX").numericValue();
    }
}
