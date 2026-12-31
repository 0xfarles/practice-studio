package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.TopologyApplyResult;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;

class Fm9TopologyDiffAndUndoSimTest {

    @Test
    void buildsMultiRowParallelRigWithSwapAndDistinctShuntsEmitsMinimalFramesAndRestoresBitForBitOnUndo() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setRequireDistinctShuntIds(true); // Exercise self-adapting shunt pool allocator!

        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            FullRigSnapshot initial = client.readFullRigSnapshot();
            Fm9GridModel initialGrid = Fm9GridModel.fromSnapshot(initial, catalog);
            assertEquals(84, initial.gridCells().size(), "FM9 grid must project all 6x14 = 84 cells");

            // Also customize AMP1 Channel B BEFORE arming undo so we prove all 4 channels survive!
            assertTrue(client.setChannel("AMP", 1, "B"));
            assertTrue(client.setParam("AMP", 1, "DISTORT_DRIVE", 8.25).ok());
            assertTrue(client.setChannel("AMP", 1, "D"));

            FullRigSnapshot baseline = client.readFullRigSnapshot();
            int[] ampBaselineAllCh = baseline.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow()
                    .rawAllChannelsWire16();

            // Arm full structural + 4-channel Undo snapshot
            client.armPreApplyUndoSnapshot("Build Parallel Shimmer + Swap Delay/Reverb + Delete Chorus");
            sim.clearTransmittedFrames();

            // Construct a target 6x14 grid that:
            // - Keeps IN1(R3:C1), COMP1(R3:C2), DRV1(R3:C4), AMP1(R3:C5), CAB1(R3:C6), OUT1(R3:C14) UNTOUCHED
            // - Removes CHORUS 1 (R3:C7 -> replaced by shunt)
            // - Swaps DELAY 1 (R3:C11) and REVERB 1 (R3:C12) in place (tests cycle-breaking delete-before-place!)
            // - Moves PLEX 1 (178) from R3:C9 to parallel Row 2 (R2:C9), padded by shunts R2:C7..C8 & R2:C10..C13
            // - Adds new PHASER 1 (90) on pre-amp shunt R3:C3
            Fm9GridModel.Builder b = initialGrid.toBuilder();
            // Place Phaser 1 at R3:C3 (replacing pre-amp shunt)
            b.setBlock(2, 2, 90, "Pha 1");
            // Remove Chorus 1 at R3:C7 -> shunt
            b.setShunt(2, 6);
            // Move Plex 1 off R3:C9 -> shunt on R3:C9, place Plex 1 on parallel Row 2 (row=1)
            b.setShunt(2, 8);
            b.setShunt(1, 6).connect(2, 5, 1, 6);     // Split from CAB 1 (R3:C6) -> R2:C7
            b.setShunt(1, 7).connect(1, 6, 1, 7);
            b.setBlock(1, 8, 178, "PlexDly 1").connect(1, 7, 1, 8);
            b.setShunt(1, 9).connect(1, 8, 1, 9);
            b.setShunt(1, 10).connect(1, 9, 1, 10);
            b.setShunt(1, 11).connect(1, 10, 1, 11);
            b.setShunt(1, 12).connect(1, 11, 1, 12);
            b.connect(1, 12, 2, 13);                  // Merge into OUTPUT 1 (R3:C14)
            // Swap Delay 1 (70) and Reverb 1 (66) between C11 and C12
            b.setBlock(2, 10, 66, "Rev 1");
            b.setBlock(2, 11, 70, "Dly 1");

            Fm9GridModel targetGrid = b.build();
            TopologyApplyResult res = client.applyTargetGrid(targetGrid);
            assertTrue(res.ok(), res.summary() + " " + res.details());

            // Verify ZERO 0x01 0x32 frames touched AMP 1 (58) or CAB 1 (62) (minimal diff invariant!)
            List<byte[]> sent = sim.transmittedFrames();
            long ampCabPlaceFrames = sent.stream()
                    .filter(f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_PLACE)
                    .mapToInt(f -> Fm9SysexProtocol.unpack14(f[8], f[9]))
                    .filter(eid -> eid == 58 || eid == 62)
                    .count();
            assertEquals(0L, ampCabPlaceFrames, "Untouched AMP1 and CAB1 must emit zero 01 32 frames");

            // Also mutate AMP1 Channel B + D after topology build to verify 4-channel undo!
            assertTrue(client.setChannel("AMP", 1, "B"));
            assertTrue(client.setParam("AMP", 1, "DISTORT_DRIVE", 2.0).ok());
            assertTrue(client.setChannel("AMP", 1, "D"));
            assertTrue(client.setParam("AMP", 1, "DISTORT_PAHICUT", 7.5).ok());

            FullRigSnapshot afterBuild = client.readFullRigSnapshot();
            Fm9GridModel afterGrid = Fm9GridModel.fromSnapshot(afterBuild, catalog);
            assertEquals(targetGrid, afterGrid, "Verified hardware grid must equal target 6x14 grid bit-for-bit");
            assertEquals(new GridCoord(1, 8), afterGrid.findEffectId(178).orElseThrow());
            assertEquals(new GridCoord(2, 10), afterGrid.findEffectId(66).orElseThrow());
            assertEquals(new GridCoord(2, 11), afterGrid.findEffectId(70).orElseThrow());
            assertTrue(afterGrid.cellAt(2, 13).hasIncomingFrom(1), "OUT1 must receive parallel merge from R2");
            assertTrue(afterGrid.cellAt(2, 13).hasIncomingFrom(2), "OUT1 must receive main spine from R3");

            // A/B toggle -> Slot A (original serial grid!) -> Slot B (parallel grid!)
            assertTrue(client.toggleAb());
            assertEquals(initialGrid, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "Slot A must restore original grid bit-for-bit");

            assertTrue(client.toggleAb());
            assertEquals(targetGrid, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "Slot B must restore parallel grid bit-for-bit");

            // Undo -> restores original 6x14 grid, Chorus 1, Delay/Reverb order, cables, AND AMP1 Channels B & D!
            assertTrue(client.undo());
            assertFalse(client.snapshotStatus().undoAvailable());

            FullRigSnapshot undone = client.readFullRigSnapshot();
            assertEquals(initialGrid, Fm9GridModel.fromSnapshot(undone, catalog),
                    "Undo must restore original 6x14 grid & cables bit-for-bit");
            RigBlockSnapshot ampUndone = undone.blocks().stream()
                    .filter(x -> "AMP".equals(x.family())).findFirst().orElseThrow();
            assertEquals("D", ampUndone.channelLetter());
            assertArrayEquals(ampBaselineAllCh, ampUndone.rawAllChannelsWire16(),
                    "Undo must restore ALL 4 channels (A-D) of AMP1 bit-for-bit");
        }
    }
}
