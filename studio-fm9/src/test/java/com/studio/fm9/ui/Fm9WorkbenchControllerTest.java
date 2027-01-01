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

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.Fm9RigProfileSnapshot;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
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
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sysex.Fm9DeviceClient.PendingWriteOp;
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

    @Test
    void h2_channelSwitchOffHarmonicPeqWithChordDuringBusyLeavesOtherChannelUntouched() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            var client = wb.engine().deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("PEQ", 1, "post").ok());
            // Ch A = Harmonic Bank (Peaking, Q=5.0); Ch B = Standard EQ (Q=0.8, PEQ_FREQ1 = 100 Hz)
            assertTrue(client.setChannel("PEQ", 1, "B"));
            assertTrue(client.setParam("PEQ", 1, "PEQ_Q2", 0.8).ok());
            assertTrue(client.setParam("PEQ", 1, "PEQ_FREQ1", 100.0).ok());
            assertTrue(client.setChannel("PEQ", 1, "A"));
            for (int i = 1; i <= 5; i++) {
                assertTrue(client.setEnum("PEQ", 1, "PEQ_TYPE" + i, "Peaking").ok());
                assertTrue(client.setParam("PEQ", 1, "PEQ_Q" + i, 5.0).ok());
            }
            assertTrue(client.setBypass("PEQ", 1, false));
            wb.refresh();
            wb.onEdt(() -> controller.setSyncKeyEnabled(true));

            // Slow listener on EDT makes any premature onPauseReleased() before applyStateBundleOnEdt() deterministic!
            java.util.concurrent.atomic.AtomicBoolean delayOnNextUnbusy = new java.util.concurrent.atomic.AtomicBoolean(false);
            controller.addListener(c -> {
                if (!c.isBusy() && delayOnNextUnbusy.compareAndSet(true, false)) {
                    try {
                        Thread.sleep(120L);
                    } catch (InterruptedException ignored) {
                    }
                }
            });

            // Switch PEQ 1 -> Ch B, and fire a live chord while busy (before Ch B snapshot reaches EDT)
            ActiveChord a7 = ActiveChord.of(9, "A7", ChordQualityKind.DOM7, "", null, null, 0, 0, 4.0);
            wb.onEdt(() -> {
                delayOnNextUnbusy.set(true);
                controller.selectChannelAsync("PEQ", 1, "B");
                wb.bus().publish(new StudioEvent.ChordChangedEvent(
                        "", a7, null, 1, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            });
            wb.settle();
            controller.musicalSync().awaitIdleForTest();

            var peqAfter = client.readFullRigSnapshot().blocks().stream()
                    .filter(b -> "PEQ".equals(b.family())).findFirst().orElseThrow();
            assertEquals("B", peqAfter.channelLetter());
            assertEquals(100.0, peqAfter.params().get("PEQ_FREQ1").numericValue(), 2.0,
                    "H2: Stale Ch A harmonic-bank target must not overwrite Ch B standard EQ PEQ_FREQ1");
        }
    }

    @Test
    void m3_undoAcrossKeyChangeResyncsPitchToCurrentKey() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            var client = wb.engine().deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_KEY", "E").ok());
            assertTrue(client.setBypass("PITCH", 1, false));
            wb.refresh();
            wb.onEdt(() -> controller.setSyncKeyEnabled(true));

            // Lock E Dorian, make a manual edit (arms Undo with PITCH_KEY = E)
            wb.bus().publish(new StudioEvent.KeyContextChangedEvent(
                    "E", "Dorian", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            controller.musicalSync().awaitIdleForTest();
            wb.run(() -> controller.setParamAsync("DELAY", 1, "DELAY_MIX", 33.0));
            assertTrue(controller.snapshotStatus().undoAvailable());

            // Now change key to G Mixolydian (live sync pushes PITCH_KEY = G without touching Undo!)
            wb.bus().publish(new StudioEvent.KeyContextChangedEvent(
                    "G", "Mixolydian", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            controller.musicalSync().awaitIdleForTest();
            assertEquals("G", client.readFullRigSnapshot().blocks().stream()
                    .filter(b -> "PITCH".equals(b.family())).findFirst().orElseThrow()
                    .params().get("PITCH_KEY").optionLabel());

            // Undo reverts DELAY_MIX and hardware PITCH_KEY -> E; musicalSync must immediately resync PITCH_KEY -> G!
            wb.run(controller::undoAsync);
            controller.musicalSync().awaitIdleForTest();
            assertEquals("G", client.readFullRigSnapshot().blocks().stream()
                    .filter(b -> "PITCH".equals(b.family())).findFirst().orElseThrow()
                    .params().get("PITCH_KEY").optionLabel(),
                    "M3: Undo across a key change must resync PITCH_KEY back to the current key (G)");
        }
    }

    @Test
    void l6_reconcileDropsParkedSlotWhenEffectReturnsElsewhereOnGrid() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            GridCoord chorusCoord = controller.liveGrid().findEffectId(CHORUS_1).orElseThrow();

            // Park Chorus 1 at R3:C7 -> cell becomes a shunt and parked slot is cached
            wb.run(() -> controller.shuntAndParkBlockAsync(chorusCoord));
            wb.onEdt(() -> assertNotNull(controller.parkedBlockAt(chorusCoord)));

            // Place Chorus 1 back on the grid at a DIFFERENT cell (R2:C7) while R3:C7 stays a shunt!
            assertTrue(wb.engine().deviceClient().placeBlockAt("CHORUS", 1, 1, chorusCoord.col()).ok());
            wb.refresh();

            wb.onEdt(() -> assertNull(controller.parkedBlockAt(chorusCoord),
                    "L6: Parked slot must be dropped once its effectId is back on the grid elsewhere"));
        }
    }

    @Test
    void s2_transientFailedRigReadPreservesParkedBlocks() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            GridCoord chorusCoord = controller.liveGrid().findEffectId(CHORUS_1).orElseThrow();

            wb.run(() -> controller.shuntAndParkBlockAsync(chorusCoord));
            wb.onEdt(() -> assertNotNull(controller.parkedBlockAt(chorusCoord)));

            // Simulate ONE missed grid reply -> controller receives a disconnected bundle
            wb.sim().dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 12);
            wb.refresh();

            // Next good read reconnects: parked slot must NOT have been wiped by the transient failure!
            wb.refresh();
            wb.onEdt(() -> assertNotNull(controller.parkedBlockAt(chorusCoord),
                    "S2: Transient failed rig read must not wipe parkedBlocks"));
        }
    }

    @Test
    void s7_toggleAbDoesNotDiscardEditsMadeWhileSlotAIsLive() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            var client = wb.engine().deviceClient();
            int delayEid = wb.engine().catalog().block("DELAY").orElseThrow().effectIdForInstance(1).orElseThrow();
            assertTrue(client.setParam("DELAY", 1, "DELAY_MIX", 20.0).ok());

            // Arm A = 20%, make B = 40%
            assertTrue(client.armPreApplyUndoSnapshot("Before edit").isPresent());
            assertTrue(client.setParam("DELAY", 1, "DELAY_MIX", 40.0).ok());

            // Toggle A/B -> now hearing A (20%), currentlyOnSlotA == true, slotBSnapshot == 40%
            assertTrue(client.toggleAb());
            assertEquals(20.0, delayMix(wb), 0.5);

            // Make a preserve-Undo edit (applyBlockDeltaFast) while A is live -> DELAY_MIX = 55%
            var mixParam = wb.engine().catalog().block("DELAY").orElseThrow().findParam("DELAY_MIX").orElseThrow();
            client.applyBlockDeltaFast(delayEid,
                    List.of(new PendingWriteOp(delayEid, mixParam.pid(), mixParam.name(), false, 55.0, 0, "55.0%")),
                    true, "Preserve Undo edit", true);
            assertEquals(55.0, delayMix(wb), 0.5);

            // Toggle A/B -> should capture 55% as new B and jump to A (20%), NOT silently overwrite 55% with stale 40%!
            assertTrue(client.toggleAb());
            assertEquals(20.0, delayMix(wb), 0.5, "S7: Toggling A/B after editing on A should switch to A (20%)");
            assertTrue(client.toggleAb());
            assertEquals(55.0, delayMix(wb), 0.5, "S7: Toggling back to B must recall the 55% edit, not stale 40%");
        }
    }

    @Test
    void s13_applyMacroEditDebouncedDoesNotWriteWhenUndoArmFails() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9WorkbenchController controller = wb.controller();
            wb.refresh();
            assertFalse(controller.snapshotStatus().undoAvailable());

            // Wait past Fm9DeviceClient's 2.5 s snapshot cache TTL so Undo capture must re-read hardware,
            // then drop 0x01 0x2E grid replies so Undo capture returns Optional.empty() while setParam could still send.
            Thread.sleep(2600L);
            wb.sim().dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 12);
            wb.engine().deviceClient().invalidateCache();
            wb.sim().clearTransmittedFrames();

            MacroKnobSpec mixMacro = MacroKnobSpec.continuous("Mix %", "DELAY_MIX", 0.0, 100.0, 1.0);
            wb.onEdt(() -> controller.applyMacroEditDebounced("DELAY", 1, mixMacro, 60.0, null));
            Thread.sleep(160L);
            wb.settle();

            assertFalse(controller.snapshotStatus().undoAvailable(),
                    "Precondition: Undo capture must have failed when 0x01 0x2E replies were dropped");
            long paramWrites = framesWith(wb.sim(), Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_SET_CONT)
                    + framesWith(wb.sim(), Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_SET_DISCRETE);
            assertEquals(0L, paramWrites, "S13: Macro edit must not transmit parameter write when Undo capture fails");
        }
    }
}
