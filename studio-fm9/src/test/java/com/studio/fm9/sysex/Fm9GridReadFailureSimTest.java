package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RawBlockBuffer;
import com.studio.fm9.Fm9RigApi.RawEditBufferSnapshot;
import com.studio.fm9.Fm9RigApi.TopologyApplyResult;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * A missed {@code 0x01 0x2E} routing-grid reply must never be read as "the grid is empty".
 *
 * <p>Before this was fixed, one dropped reply made a single shunt placement delete every block and
 * cable, armed an Undo point that restored an empty grid, and made a no-op apply rebuild the rig.
 */
class Fm9GridReadFailureSimTest {

    /** Every attempt of one critical read (the client tries three times). */
    private static final int ALL_ATTEMPTS = 3;

    private static long gridWriteFrames(SimFm9MidiTransport sim) {
        return sim.transmittedFrames().stream()
                .mapToInt(Fm9SysexProtocol::subFunctionByte)
                .filter(sub -> sub == Fm9SysexProtocol.SUB_GRID_PLACE || sub == Fm9SysexProtocol.SUB_GRID_CABLE)
                .count();
    }

    private static void dropGridReplies(SimFm9MidiTransport sim, int count) {
        sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, count);
    }

    @Test
    void oneMissedGridReplyIsRetriedAndTheEditAppliesToTheRealGrid() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertEquals(11, before.occupiedBlockEffectIds().size());

            dropGridReplies(sim, 1);
            WriteVerificationResult res = client.placeShuntAt(0, 5);

            assertTrue(res.ok(), res.message());
            Fm9GridModel after = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertEquals(before.toBuilder().setShunt(0, 5).build(), after,
                    "only the new shunt may differ: every block and cable must still be there");
        }
    }

    @Test
    void anUnreadableGridFailsTheReadAndNoEditIsSent() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);

            dropGridReplies(sim, ALL_ATTEMPTS);
            FullRigSnapshot unread = client.readFullRigSnapshot();
            assertFalse(unread.connected(), "a rig whose grid was not read is not a valid snapshot");
            assertTrue(unread.errorMessage().contains("0x2E"), unread.errorMessage());
            assertTrue(unread.gridCells().isEmpty());

            for (Runnable edit : List.<Runnable>of(
                    () -> assertFalse(client.placeShuntAt(0, 5).ok()),
                    () -> assertFalse(client.placeBlockAt("PHASER", 1, 0, 5).ok()),
                    () -> assertFalse(client.deleteCell(2, 6, true).ok()),
                    () -> assertFalse(client.addBlock("PHASER", 1, "").ok()))) {
                dropGridReplies(sim, ALL_ATTEMPTS);
                sim.clearTransmittedFrames();
                edit.run();
                assertEquals(0L, gridWriteFrames(sim), "nothing may be written when the grid was not read");
            }

            WriteVerificationResult refused;
            dropGridReplies(sim, ALL_ATTEMPTS);
            refused = client.placeShuntAt(0, 5);
            assertTrue(refused.message().contains("nothing was changed"), refused.message());

            assertEquals(before, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "the rig must be exactly as it was");
        }
    }

    @Test
    void undoIsNeverArmedFromAnUnreadGridAndAnEarlierUndoPointSurvives() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);

            dropGridReplies(sim, ALL_ATTEMPTS);
            assertTrue(client.armPreApplyUndoSnapshot("unreadable").isEmpty());
            assertFalse(client.snapshotStatus().undoAvailable());
            assertFalse(client.undo(), "there is nothing valid to return to");

            // A good Undo point, then a failed attempt to arm another: the good one must be kept.
            RawEditBufferSnapshot good = client.armPreApplyUndoSnapshot("good point").orElseThrow();
            assertTrue(good.isCompleteCapture());
            assertEquals(84, good.rawWireGrid().size());
            assertEquals(14, good.occupiedCellCount(), "11 blocks and 3 shunts");
            assertTrue(client.placeShuntAt(0, 5).ok());

            dropGridReplies(sim, ALL_ATTEMPTS);
            assertTrue(client.armPreApplyUndoSnapshot("second, unreadable").isEmpty());
            assertEquals("good point", client.snapshotStatus().undoSummary());

            assertTrue(client.undo());
            assertEquals(before, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));
        }
    }

    @Test
    void applyingTheGridThatIsAlreadyThereSendsNothingEvenAcrossAMissedRead() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel same = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);

            dropGridReplies(sim, 1);
            sim.clearTransmittedFrames();
            TopologyApplyResult retried = client.applyTargetGrid(same);
            assertTrue(retried.ok(), retried.summary());
            assertEquals(0L, gridWriteFrames(sim), "an identical grid is a no-op, not a rebuild");

            dropGridReplies(sim, ALL_ATTEMPTS);
            sim.clearTransmittedFrames();
            TopologyApplyResult unread = client.applyTargetGrid(same);
            assertFalse(unread.ok());
            assertTrue(unread.summary().contains("nothing was changed"), unread.summary());
            assertEquals(0L, gridWriteFrames(sim));
        }
    }

    @Test
    void aTopologyUpdateWhoseVerificationReadFailsIsReportedAsUnconfirmed() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel target = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog)
                    .toBuilder().setShunt(0, 5).build();

            // The pre-read (1st grid read) answers; the verification reads after the writes do not.
            TopologyApplyResult res = applyWithVerificationReadsDropped(sim, client, target);

            assertFalse(res.ok(), "frames were sent, but a result nobody read back is not 'verified'");
            assertTrue(res.summary().contains("unconfirmed"), res.summary());
        }
    }

    private static TopologyApplyResult applyWithVerificationReadsDropped(
            SimFm9MidiTransport sim, Fm9DeviceClient client, Fm9GridModel target) {
        // Let exactly one grid read through (the pre-read), then drop every attempt of the verify read.
        Fm9MidiTransport passFirstGridRead = new Fm9MidiTransport() {
            private int gridReads = 0;

            @Override
            public boolean isConnected() {
                return sim.isConnected();
            }

            @Override
            public String portDescription() {
                return sim.portDescription();
            }

            @Override
            public long postWriteSettleMillis() {
                return 0L;
            }

            @Override
            public void send(byte[] frame) {
                sim.send(frame);
            }

            @Override
            public List<byte[]> transact(byte[] request, java.util.function.Predicate<byte[]> isTerminalReply,
                    long firstReplyTimeoutMs, long quietTimeoutMs) {
                List<byte[]> replies = sim.transact(request, isTerminalReply, firstReplyTimeoutMs, quietTimeoutMs);
                if (Fm9SysexProtocol.subFunctionByte(request) == Fm9SysexProtocol.SUB_GRID_READ && ++gridReads > 1) {
                    return List.of();
                }
                return replies;
            }

            @Override
            public void close() {
            }
        };
        try (Fm9DeviceClient viaWrapper = new Fm9DeviceClient(passFirstGridRead, client.catalog(), null)) {
            return viaWrapper.applyTargetGrid(target);
        }
    }

    @Test
    void restoreRefusesASnapshotThatListsBlocksButAnEmptyGrid() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            RawEditBufferSnapshot real = client.captureSnapshot("real");
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);

            // The shape a missed grid read used to produce: all the blocks, 84 cells, nothing placed.
            List<RawGridCell> blank = Fm9GridModel.empty().toRawWireCells();
            Map<Integer, RawBlockBuffer> blocks = new LinkedHashMap<>(real.blocksByEffectId());
            RawEditBufferSnapshot poisoned = new RawEditBufferSnapshot(
                    "poisoned", real.presetNumber(), real.activeScene(), blocks, blank, System.nanoTime());
            assertFalse(poisoned.isSelfConsistent());
            assertFalse(poisoned.isCompleteCapture());

            sim.clearTransmittedFrames();
            assertFalse(client.restoreSnapshot(poisoned));
            assertEquals(0L, gridWriteFrames(sim));
            assertEquals(before, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));

            // A genuinely empty preset (no blocks, empty grid) is a different thing and stays valid.
            RawEditBufferSnapshot emptyPreset = new RawEditBufferSnapshot(
                    "empty preset", real.presetNumber(), real.activeScene(), Map.of(), blank, System.nanoTime());
            assertTrue(emptyPreset.isCompleteCapture());
        }
    }

    @Test
    void aMissedStatusDumpPresetOrSceneReplyAlsoFailsTheReadInsteadOfDefaulting() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            sim.dropNextReplies(Fm9SysexProtocol.FN_STATUS_DUMP, -1, ALL_ATTEMPTS);
            assertFalse(client.readFullRigSnapshot().connected(), "no status dump: block list unknown");

            sim.dropNextReplies(Fm9SysexProtocol.FN_PRESET_NAME, -1, ALL_ATTEMPTS);
            FullRigSnapshot noPreset = client.readFullRigSnapshot();
            assertFalse(noPreset.connected(), "no preset reply must not become 'preset 0'");
            assertEquals(-1, noPreset.presetNumber());

            sim.dropNextReplies(Fm9SysexProtocol.FN_SCENE, -1, ALL_ATTEMPTS);
            assertFalse(client.readFullRigSnapshot().connected(), "no scene reply must not become 'scene 1'");

            // One miss of each is absorbed by the retry.
            sim.dropNextReplies(Fm9SysexProtocol.FN_STATUS_DUMP, -1, 1);
            sim.dropNextReplies(Fm9SysexProtocol.FN_PRESET_NAME, -1, 1);
            sim.dropNextReplies(Fm9SysexProtocol.FN_SCENE, -1, 1);
            FullRigSnapshot ok = client.readFullRigSnapshot();
            assertTrue(ok.connected(), ok.errorMessage());
            assertEquals(17, ok.presetNumber());
            assertEquals(11, ok.blocks().size());
        }
    }

    @Test
    void aStrayFrameAheadOfAReplyIsNotMistakenForTheReply() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            // A long frame in front of the place ACK. Reading the ACK flag from "the first frame" would
            // see a non-zero byte, take the placement for a refusal, and fire a second shunt ID at the cell.
            byte[] sceneName = Fm9SysexProtocol.frame(
                    Fm9SysexProtocol.FN_SCENE_NAME, 0, 'S', 'o', 'l', 'o', ' ', 'L', 'e', 'a', 'd');
            sim.injectUnsolicitedFrameBefore(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE, sceneName);
            sim.injectUnsolicitedFrameBefore(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, sceneName);
            sim.injectUnsolicitedFrameBefore(Fm9SysexProtocol.FN_STATUS_DUMP, -1, sceneName);

            sim.clearTransmittedFrames();
            assertTrue(client.placeShuntAt(0, 5).ok());

            assertEquals(Fm9SysexProtocol.SHUNT_EFFECT_ID_BASE, sim.shuntIdAt(0, 5),
                    "the first shunt ID was accepted, so no second one may be tried");
            long placeFrames = sim.transmittedFrames().stream()
                    .filter(f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_PLACE)
                    .count();
            assertEquals(1L, placeFrames);
        }
    }
}
