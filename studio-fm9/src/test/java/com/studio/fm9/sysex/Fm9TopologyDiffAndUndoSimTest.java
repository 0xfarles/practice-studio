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
    void buildsMultiRowParallelRigWithSwapAndZeroNewShuntsEmitsMinimalFramesAndRestoresBitForBitOnUndo() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        sim.setStrictFm9SingleShunt(true); // Enforce real FM9 FW 13.00 single-shunt & cable-wipe-on-clear rules!

        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            FullRigSnapshot initial = client.readFullRigSnapshot();
            Fm9GridModel initialGrid = Fm9GridModel.fromSnapshot(initial, catalog);
            assertEquals(84, initial.gridCells().size(), "FM9 grid must project all 6x14 = 84 cells");

            // Customize AMP1 Channel B BEFORE arming undo so we prove all 4 channels survive!
            assertTrue(client.setChannel("AMP", 1, "B"));
            assertTrue(client.setParam("AMP", 1, "DISTORT_DRIVE", 8.25).ok());
            assertTrue(client.setChannel("AMP", 1, "A"));

            FullRigSnapshot baseline = client.readFullRigSnapshot();
            int[] ampBaselineAllCh = baseline.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow()
                    .rawAllChannelsWire16();

            // Arm full structural + 4-channel Undo snapshot
            client.armPreApplyUndoSnapshot("Build Parallel Shimmer + Swap Delay/Reverb (zero shunts)");
            sim.clearTransmittedFrames();

            // Construct a target 6x14 grid over 018 Shiver (In1 Comp1 Wah1 Pha1 Drv1 Amp1 Cab1 Cho1 Flg1 Dly1 MultDly1 Rot1 Rev1 Out1):
            // - Keeps IN1(R3:C1), COMP1(R3:C2), WAH1(R3:C3), PHA1(R3:C4), DRV1(R3:C5), AMP1(R3:C6), CAB1(R3:C7), OUT1(R3:C14) UNTOUCHED
            // - Swaps CHORUS 1 (R3:C8) and FLANGER 1 (R3:C9) in place (tests cycle-breaking delete-before-place + cable reconnect!)
            // - Adds PLEX 1 (178) on parallel Row 2 (R2:C11) bridged with unity VOLPAN 4 (105) at R2:C12 and VOLPAN 3 (104) at R2:C13 -> OUT1(R3:C14)
            Fm9GridModel.Builder b = initialGrid.toBuilder();
            // Swap Chorus 1 (78) and Flanger 1 (82) between C8 and C9
            b.setBlock(2, 7, 82, "Flg 1");
            b.setBlock(2, 8, 78, "Cho 1");
            // Attach parallel wet branch splitting after Delay 1 (R3:C10) -> R2:C11(Plex1) -> R2:C12(Vol4) -> R2:C13(Vol3) -> R3:C14(Out1)
            b.setBlock(1, 10, 178, "PlexDly 1").connect(2, 9, 1, 10);
            b.setBlock(1, 11, 105, "Vol 4").connect(1, 10, 1, 11);
            b.setBlock(1, 12, 104, "Vol 3").connect(1, 11, 1, 12);
            b.connect(1, 12, 2, 13);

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

            // Also mutate AMP1 Channel B + A after topology build to verify 4-channel undo!
            assertTrue(client.setChannel("AMP", 1, "B"));
            assertTrue(client.setParam("AMP", 1, "DISTORT_DRIVE", 2.0).ok());
            assertTrue(client.setChannel("AMP", 1, "A"));
            assertTrue(client.setParam("AMP", 1, "DISTORT_TREBLE", 4.5).ok());

            FullRigSnapshot afterBuild = client.readFullRigSnapshot();
            Fm9GridModel afterGrid = Fm9GridModel.fromSnapshot(afterBuild, catalog);
            assertEquals(targetGrid, afterGrid, "Verified hardware grid must equal target 6x14 grid bit-for-bit");
            assertEquals(new GridCoord(1, 10), afterGrid.findEffectId(178).orElseThrow());
            assertEquals(new GridCoord(2, 7), afterGrid.findEffectId(82).orElseThrow());
            assertEquals(new GridCoord(2, 8), afterGrid.findEffectId(78).orElseThrow());
            assertTrue(afterGrid.cellAt(2, 13).hasIncomingFrom(1), "OUT1 must receive parallel merge from R2");
            assertTrue(afterGrid.cellAt(2, 13).hasIncomingFrom(2), "OUT1 must receive main spine from R3");

            // A/B toggle -> Slot A (original 14-block serial grid!) -> Slot B (parallel grid!)
            assertTrue(client.toggleAb());
            assertEquals(initialGrid, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "Slot A must restore original grid bit-for-bit");

            assertTrue(client.toggleAb());
            assertEquals(targetGrid, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "Slot B must restore parallel grid bit-for-bit");

            // Undo -> restores original 6x14 grid, Chorus/Flanger order, cables, AND AMP1 Channels A & B!
            assertTrue(client.undo());
            assertFalse(client.snapshotStatus().undoAvailable());

            FullRigSnapshot undone = client.readFullRigSnapshot();
            assertEquals(initialGrid, Fm9GridModel.fromSnapshot(undone, catalog),
                    "Undo must restore original 6x14 grid & cables bit-for-bit");
            RigBlockSnapshot ampUndone = undone.blocks().stream()
                    .filter(x -> "AMP".equals(x.family())).findFirst().orElseThrow();
            assertEquals("A", ampUndone.channelLetter());
            assertArrayEquals(ampBaselineAllCh, ampUndone.rawAllChannelsWire16(),
                    "Undo must restore ALL 4 channels (A-D) of AMP1 bit-for-bit");
        }
    }
}
