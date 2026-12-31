package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.TopologyApplyResult;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;

/**
 * Grid edits against a virtual FM9 that behaves the way the hardware reference says real units
 * may: placing onto an occupied cell is refused, shunt IDs come from a sparse pool, a moved block
 * comes back reset, ACKs and requests get lost. Plus the Undo and A/B guards that keep a restore
 * from landing on the wrong preset or scene.
 */
class Fm9HardwareBehaviourSimTest {

    private static List<Integer> placedIds(SimFm9MidiTransport sim) {
        return sim.transmittedFrames().stream()
                .filter(f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_PLACE)
                .map(f -> Fm9SysexProtocol.unpack14(f[8], f[9]))
                .toList();
    }

    private static RigBlockSnapshot block(FullRigSnapshot rig, String family) {
        return rig.blocks().stream().filter(b -> family.equals(b.family())).findFirst().orElseThrow();
    }

    @Test
    void aBlockReplacesAShuntDirectlyOnFw13AndFallsBackToClearWhenUnitRefusesOccupied() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        // 1. Real FM9 FW 13.00 default: direct shunt-to-block overwrite succeeds in 1 frame, preserving cables.
        SimFm9MidiTransport fw13 = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(fw13, catalog, null)) {
            fw13.clearTransmittedFrames();
            WriteVerificationResult direct = client.placeBlockAt("PHASER", 1, 2, 2);
            assertTrue(direct.ok(), direct.message());
            assertEquals(List.of(90), placedIds(fw13),
                    "direct shunt overwrite avoids destroying the shunt up front");
            Fm9GridModel after = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertEquals(new GridCoord(2, 2), after.findEffectId(90).orElseThrow());
            assertTrue(after.cellAt(2, 2).hasIncomingFrom(2), "incoming cable preserved");
            assertTrue(after.cellAt(2, 3).hasIncomingFrom(2), "outgoing cable preserved");
        }

        // 2. Unit that refuses placing onto occupied cells (0x02): falls back to clear(0) + place(90) and reconnects cables.
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setRejectPlaceOnOccupied(true);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertTrue(before.cellAt(2, 2).shunt(), "R3:C3 starts as a shunt");

            sim.clearTransmittedFrames();
            WriteVerificationResult res = client.placeBlockAt("PHASER", 1, 2, 2);

            assertTrue(res.ok(), res.message());
            assertEquals(List.of(90, 0, 90), placedIds(sim),
                    "tries direct overwrite, sees 0x02, clears the shunt and places the block");
            Fm9GridModel after = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertEquals(new GridCoord(2, 2), after.findEffectId(90).orElseThrow());
            assertTrue(after.cellAt(2, 2).hasIncomingFrom(2), "Phase 4 reconnects the incoming cable");
            assertTrue(after.cellAt(2, 3).hasIncomingFrom(2), "Phase 4 reconnects the outgoing cable");
        }
    }

    @Test
    void swapsAndMovesWorkWhenOccupiedCellsRefusePlacement() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setRejectPlaceOnOccupied(true);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            // Swap Delay 1 / Reverb 1, put Phaser 1 on the pre-amp shunt, and remove Chorus 1 (clear + reconnect).
            Fm9GridModel target = before.toBuilder()
                    .setBlock(2, 10, 66, "Rev 1")
                    .setBlock(2, 11, 70, "Dly 1")
                    .setBlock(2, 2, 90, "Pha 1")
                    .build();

            TopologyApplyResult res = client.applyTargetGrid(target);

            assertTrue(res.ok(), res.summary() + " " + res.details());
            assertEquals(target, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));
        }
    }

    @Test
    void strictFw13SingleShuntRuleAcceptsFirst1024AndReportsRefusalOnSecondWithoutProbingUnsafeIds() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        sim.setStrictFm9SingleShunt(true);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            Fm9GridModel target = before.toBuilder().setShunt(0, 3).setShunt(0, 4).build();

            sim.clearTransmittedFrames();
            TopologyApplyResult res = client.applyTargetGrid(target);

            assertFalse(res.ok(), "FM9 FW 13.00 allows at most one shunt via 0x01 0x32 (1024)");
            assertTrue(res.summary().contains("mismatch"), res.summary());
            assertTrue(res.details().stream().anyMatch(d -> d.contains("Shunt refused")),
                    String.join(" | ", res.details()));
            assertTrue(res.details().stream().anyMatch(d -> d.contains("Residual mismatch:") && d.contains("R1:C5")),
                    String.join(" | ", res.details()));
            assertTrue(placedIds(sim).stream().allMatch(id -> id == Fm9SysexProtocol.SHUNT_EFFECT_ID_BASE),
                    "must NEVER probe IDs > 1024 (1061..1087 place real blocks on FW 13.00): " + placedIds(sim));
        }
    }

    @Test
    void packedZeroShuntPreset018RebuildsToCompactParallelRigAndUndoesBitForBit() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        sim.setStrictFm9SingleShunt(true);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel before = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertEquals(14, before.occupiedBlockEffectIds().size(), "018 Shiver starts with 14 packed blocks");
            assertTrue(client.armPreApplyUndoSnapshot("Before jam-band rig").isPresent());

            // Compact jam-band topology: In1 -> Comp1 -> Filter1 -> Drive1 -> Amp1 -> Cab1 -> [Delay1 || Reverb1] -> Out1
            var solved = com.studio.fm9.grid.Fm9GridLayoutSolver.solveFullTopology(
                    new com.studio.fm9.grid.Fm9GridLayoutSolver.TopologySpec(
                            List.of(
                                    new com.studio.fm9.grid.Fm9GridLayoutSolver.StageSpec(List.of(
                                            new com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec(List.of(
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("COMP 1"),
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("FILTER 1"),
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("DRIVE 1"),
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("AMP 1"),
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("CAB 1")
                                            ), false))),
                                    new com.studio.fm9.grid.Fm9GridLayoutSolver.StageSpec(List.of(
                                            new com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec(List.of(
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("DELAY 1")), false),
                                            new com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec(List.of(
                                                    com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef.parse("REVERB 1")), true)))
                            ),
                            List.of(), List.of(), List.of()),
                    catalog);
            assertTrue(solved.ok(), String.valueOf(solved.errors()));
            assertEquals(0L, solved.grid().allCells().stream().filter(c -> c.shunt()).count(),
                    "zero shunts required for balanced jam-band topology");

            TopologyApplyResult res = client.applyTargetGrid(solved.grid());
            assertTrue(res.ok(), res.summary() + " " + res.details());
            assertEquals(solved.grid(), Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));

            // 1-click Undo restores all 14 blocks & cables bit-for-bit with zero shunts!
            assertTrue(client.undo());
            assertEquals(before, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));
        }
    }

    @Test
    void aLostPlaceAckIsResolvedByReadingTheGridNotByGuessing() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            // The shunt lands, but its ACK never arrives.
            sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE, 1);
            sim.clearTransmittedFrames();
            assertTrue(client.placeShuntAt(0, 5).ok());
            assertEquals(List.of(Fm9SysexProtocol.SHUNT_EFFECT_ID_BASE), placedIds(sim),
                    "the grid showed the shunt in place, so no second ID was fired at the cell");

            // Same for a block: the readback verification decides, and the missing ACK is on record.
            sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE, 1);
            Fm9GridModel target = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog)
                    .toBuilder().setBlock(0, 6, 90, "Pha 1").build();
            TopologyApplyResult res = client.applyTargetGrid(target);
            assertTrue(res.ok(), res.summary());
            assertTrue(res.details().stream().anyMatch(d -> d.contains("no place ACK")),
                    String.join(" | ", res.details()));
        }
    }

    @Test
    void aGridEditTheUnitDroppedIsCaughtByVerificationAndSentAgain() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            // The unit swallows the delete (as it does when grid edits arrive too fast).
            sim.dropNextRequests(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE, 1);

            WriteVerificationResult res = client.deleteCell(2, 6, false);

            assertTrue(res.ok(), res.message());
            Fm9GridModel after = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertTrue(after.cellAt(2, 6).isEmpty(), "Chorus 1 is gone after the automatic second pass");
            assertTrue(after.findEffectId(78).isEmpty());
        }
    }

    @Test
    void aMovedBlockKeepsAllFourChannelsWhenTheUnitResetsBlocksOnPlacement() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setResetBlockOnPlace(true);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            // Give Delay 1 distinct settings on two channels, leave it on channel C and bypassed.
            assertTrue(client.setParam("DELAY", 1, "DELAY_MIX", 37.0).ok());
            assertTrue(client.setChannel("DELAY", 1, "C"));
            assertTrue(client.setParam("DELAY", 1, "DELAY_MIX", 61.0).ok());
            assertTrue(client.setBypass("DELAY", 1, true));
            FullRigSnapshot beforeRig = client.readFullRigSnapshot();
            int[] delayBefore = block(beforeRig, "DELAY").rawAllChannelsWire16();
            int[] reverbBefore = block(beforeRig, "REVERB").rawAllChannelsWire16();

            Fm9GridModel before = Fm9GridModel.fromSnapshot(beforeRig, catalog);
            Fm9GridModel swapped = before.toBuilder()
                    .setBlock(2, 10, 66, "Rev 1")
                    .setBlock(2, 11, 70, "Dly 1")
                    .build();
            TopologyApplyResult res = client.applyTargetGrid(swapped);
            assertTrue(res.ok(), res.summary() + " " + res.details());

            FullRigSnapshot afterRig = client.readFullRigSnapshot();
            RigBlockSnapshot delayAfter = block(afterRig, "DELAY");
            assertArrayEquals(delayBefore, delayAfter.rawAllChannelsWire16(),
                    "a move must not cost the block its channel A-D settings");
            assertEquals("C", delayAfter.channelLetter());
            assertTrue(delayAfter.bypassed(), "nor its bypass state");
            assertArrayEquals(reverbBefore, block(afterRig, "REVERB").rawAllChannelsWire16());
        }
    }

    @Test
    void undoAndAbAreRefusedAndDroppedOnceThePresetChanges() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            assertTrue(client.armPreApplyUndoSnapshot("on preset 017").isPresent());
            assertTrue(client.placeShuntAt(0, 5).ok());

            // The player turns the preset knob. What is on the unit is now a different rig entirely.
            sim.simulatePresetChange(18, "Other Rig");
            Fm9GridModel otherRig = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertFalse(client.snapshotStatus().undoAvailable(), "seeing the new preset drops the old Undo point");
            assertTrue(client.consumeLastSnapshotNote().contains("017"));

            sim.clearTransmittedFrames();
            assertFalse(client.undo());
            assertFalse(client.toggleAb());
            assertTrue(placedIds(sim).isEmpty(), "nothing from preset 017 may be written onto preset 018");
            assertEquals(otherRig, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));
        }
    }

    @Test
    void undoRefusesAcrossAPresetChangeEvenBeforeAnyPollHasNoticedIt() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            assertTrue(client.armPreApplyUndoSnapshot("on preset 017").isPresent());
            assertTrue(client.placeShuntAt(0, 5).ok());
            sim.simulatePresetChange(18, "Other Rig");

            sim.clearTransmittedFrames();
            assertFalse(client.undo(), "Undo checks the live preset itself before writing anything");
            assertTrue(placedIds(sim).isEmpty());
            assertFalse(client.snapshotStatus().undoAvailable());
        }
    }

    @Test
    void undoReturnsToTheSceneItWasTakenInInsteadOfOverwritingAnotherScene() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            // Scene 2 has its own states: Drive 1 engaged there, bypassed in scene 1.
            assertTrue(client.setScene(2));
            assertTrue(client.setBypass("DRIVE", 1, false));
            assertTrue(client.setChannel("AMP", 1, "A"));
            assertTrue(client.setScene(1));
            assertTrue(block(client.readFullRigSnapshot(), "DRIVE").bypassed());

            assertTrue(client.armPreApplyUndoSnapshot("in scene 1").isPresent());
            assertTrue(client.setParam("AMP", 1, "DISTORT_DRIVE", 2.5).ok());

            // The player moves to scene 2, then presses Undo.
            assertTrue(client.setScene(2));
            assertTrue(client.undo());

            FullRigSnapshot back = client.readFullRigSnapshot();
            assertEquals(1, back.activeScene(), "Undo goes back to the scene the snapshot belongs to");
            assertTrue(block(back, "DRIVE").bypassed());
            assertEquals("D", block(back, "AMP").channelLetter());

            assertTrue(client.setScene(2));
            FullRigSnapshot sceneTwo = client.readFullRigSnapshot();
            assertFalse(block(sceneTwo, "DRIVE").bypassed(), "scene 2 keeps its own bypass state");
            assertEquals("A", block(sceneTwo, "AMP").channelLetter(), "and its own channel");
        }
    }

    @Test
    void aFailedAbSwapNeverCapturesAHalfRestoredRigAsSlotB() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel slotA = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertTrue(client.armPreApplyUndoSnapshot("A").isPresent());
            assertTrue(client.placeShuntAt(0, 5).ok());
            Fm9GridModel slotB = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertNotEquals(slotA, slotB);

            // While swapping to A the live rig cannot be captured as B: the swap must not happen at all.
            sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 3);
            assertFalse(client.toggleAb());
            assertEquals(slotB, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "the rig is still B, untouched");

            assertTrue(client.toggleAb());
            assertEquals(slotA, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog));
            assertTrue(client.toggleAb());
            assertEquals(slotB, Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog),
                    "B is still the real B, not something captured mid-failure");
        }
    }
}
