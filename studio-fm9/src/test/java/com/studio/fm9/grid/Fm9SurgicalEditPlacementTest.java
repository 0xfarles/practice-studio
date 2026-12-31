package com.studio.fm9.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ParallelBranchSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.SolveResult;
import com.studio.fm9.grid.Fm9GridLayoutSolver.StageSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.TopologySpec;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.DiffKind;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.planner.Fm9TopologyValidator;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * "Insert X after Y" must put X directly behind Y, and "move X before Y" directly in front of it.
 *
 * <p>The grid used here is the simulator's preset 017:
 * <pre>
 * R3: In1 Comp1 shunt Drv1 Amp1 Cab1 Cho1 MultDly1 PlexDly1 shunt Dly1 Rev1 shunt Out1
 * </pre>
 */
class Fm9SurgicalEditPlacementTest {

    private static final int INPUT_1 = 37;
    private static final int OUTPUT_1 = 42;
    private static final int COMP_1 = 46;
    private static final int GEQ_1 = 50;
    private static final int AMP_1 = 58;
    private static final int CAB_1 = 62;
    private static final int REVERB_1 = 66;
    private static final int DELAY_1 = 70;
    private static final int MULTITAP_1 = 74;
    private static final int CHORUS_1 = 78;
    private static final int PHASER_1 = 90;
    private static final int WAH_1 = 94;
    private static final int FILTER_1 = 114;
    private static final int DRIVE_1 = 118;
    private static final int PLEX_1 = 178;

    private final Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

    private Fm9GridModel preset017() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            return Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
        }
    }

    /** Effect IDs of the blocks on one row, in signal (column) order. */
    private static List<Integer> blocksOnRow(Fm9GridModel grid, int row) {
        List<Integer> out = new ArrayList<>();
        for (int c = 0; c < Fm9GridModel.COLS; c++) {
            CellState cell = grid.cellAt(row, c);
            if (cell.isBlock()) {
                out.add(cell.effectId());
            }
        }
        return out;
    }

    private static GridCoord at(Fm9GridModel grid, int effectId) {
        return grid.findEffectId(effectId).orElseThrow(() -> new AssertionError("effect " + effectId + " not on grid"));
    }

    private void assertDirectlyBehind(Fm9GridModel grid, int upstreamId, int downstreamId) {
        GridCoord up = at(grid, upstreamId);
        GridCoord down = at(grid, downstreamId);
        assertEquals(up.row(), down.row(), "same row");
        assertEquals(up.col() + 1, down.col(),
                Fm9GridModel.labelFor(downstreamId, catalog) + " must sit directly behind "
                        + Fm9GridModel.labelFor(upstreamId, catalog));
        assertTrue(grid.cellAt(down.row(), down.col()).hasIncomingFrom(up.row()), "and be cabled to it");
    }

    private void assertSound(Fm9GridModel grid) {
        var audit = Fm9TopologyValidator.audit(grid, catalog, Map.of());
        assertTrue(audit.ok(), "the edited grid must still be one connected chain: " + audit.blockingErrors());
    }

    private long movedBlocks(Fm9GridModel before, Fm9GridModel after) {
        Fm9GridDiff diff = Fm9TopologyDiffEngine.diff(before, after, catalog);
        return diff.blocks().stream().filter(b -> b.kind() == DiffKind.MOVED).count();
    }

    // ------------------------------------------------------------------
    // insert_block
    // ------------------------------------------------------------------

    @Test
    void insertAfterAnAnchorLandsDirectlyBehindItNotAtTheFirstFreeSlotDownstream() {
        Fm9GridModel before = preset017();

        // There is a free shunt five blocks downstream (after the Plex). It is not "after Drive 1".
        SolveResult res = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("FILTER 1"), BlockRef.parse("DRIVE 1"), null, "any", catalog);

        assertTrue(res.ok(), String.valueOf(res.errors()));
        assertDirectlyBehind(res.grid(), DRIVE_1, FILTER_1);
        assertDirectlyBehind(res.grid(), FILTER_1, AMP_1);
        assertEquals(List.of(INPUT_1, COMP_1, DRIVE_1, FILTER_1, AMP_1, CAB_1, CHORUS_1, MULTITAP_1, PLEX_1,
                DELAY_1, REVERB_1, OUTPUT_1), blocksOnRow(res.grid(), 2));
        assertEquals(1, movedBlocks(before, res.grid()),
                "the shunt in front of Drive 1 makes room with one move; Amp and Cab stay where they are");
        assertSound(res.grid());
    }

    @Test
    void insertAfterTheCabGoesBetweenCabAndChorus() {
        Fm9GridModel before = preset017();

        SolveResult res = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("WAH 1"), BlockRef.parse("CAB 1"), null, "any", catalog);

        assertTrue(res.ok(), String.valueOf(res.errors()));
        assertDirectlyBehind(res.grid(), CAB_1, WAH_1);
        assertDirectlyBehind(res.grid(), WAH_1, CHORUS_1);
        assertEquals(List.of(INPUT_1, COMP_1, DRIVE_1, AMP_1, CAB_1, WAH_1, CHORUS_1, MULTITAP_1, PLEX_1,
                DELAY_1, REVERB_1, OUTPUT_1), blocksOnRow(res.grid(), 2));
        assertEquals(at(before, CAB_1), at(res.grid(), CAB_1), "the anchor and everything upstream stay put");
        assertEquals(at(before, AMP_1), at(res.grid(), AMP_1));
        assertSound(res.grid());
    }

    @Test
    void insertBeforeAnAnchorLandsDirectlyInFrontOfIt() {
        Fm9GridModel before = preset017();

        SolveResult res = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("PHASER 1"), null, BlockRef.parse("AMP 1"), "any", catalog);

        assertTrue(res.ok(), String.valueOf(res.errors()));
        assertDirectlyBehind(res.grid(), DRIVE_1, PHASER_1);
        assertDirectlyBehind(res.grid(), PHASER_1, AMP_1);
        assertEquals(at(before, AMP_1), at(res.grid(), AMP_1), "the anchor itself does not move");
        assertSound(res.grid());
    }

    @Test
    void aFreeSlotNextToTheAnchorIsUsedWithoutMovingAnything() {
        Fm9GridModel before = preset017();

        SolveResult afterPlex = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("PHASER 1"), BlockRef.parse("PLEX 1"), null, "any", catalog);
        assertTrue(afterPlex.ok(), String.valueOf(afterPlex.errors()));
        assertDirectlyBehind(afterPlex.grid(), PLEX_1, PHASER_1);
        assertEquals(0, movedBlocks(before, afterPlex.grid()));

        SolveResult beforeDrive = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("WAH 1"), null, BlockRef.parse("DRIVE 1"), "any", catalog);
        assertTrue(beforeDrive.ok(), String.valueOf(beforeDrive.errors()));
        assertDirectlyBehind(beforeDrive.grid(), WAH_1, DRIVE_1);
        assertEquals(0, movedBlocks(before, beforeDrive.grid()));
    }

    @Test
    void withBothAnchorsTheBlockLandsBetweenThem() {
        Fm9GridModel before = preset017();

        // Adjacent anchors: room has to be made, and the new block ends up touching both.
        SolveResult tight = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("GEQ 1"), BlockRef.parse("CAB 1"), BlockRef.parse("CHORUS 1"), "any", catalog);
        assertTrue(tight.ok(), String.valueOf(tight.errors()));
        assertDirectlyBehind(tight.grid(), CAB_1, GEQ_1);
        assertDirectlyBehind(tight.grid(), GEQ_1, CHORUS_1);
        assertSound(tight.grid());

        // Anchors with a free slot between them: that slot is taken and nothing moves.
        SolveResult loose = Fm9GridLayoutSolver.applyInsertBlock(
                before, BlockRef.parse("GEQ 1"), BlockRef.parse("PLEX 1"), BlockRef.parse("DELAY 1"), "any", catalog);
        assertTrue(loose.ok(), String.valueOf(loose.errors()));
        assertDirectlyBehind(loose.grid(), PLEX_1, GEQ_1);
        assertDirectlyBehind(loose.grid(), GEQ_1, DELAY_1);
        assertEquals(0, movedBlocks(before, loose.grid()));
    }

    @Test
    void anchorsThatContradictEachOtherAreRejected() {
        SolveResult res = Fm9GridLayoutSolver.applyInsertBlock(
                preset017(), BlockRef.parse("GEQ 1"), BlockRef.parse("REVERB 1"), BlockRef.parse("DELAY 1"),
                "any", catalog);

        assertFalse(res.ok(), "nothing can be after Reverb 1 and before Delay 1: the delay comes first");
        String msg = String.join(" ", res.errors());
        assertTrue(msg.contains("REVERB 1") && msg.contains("DELAY 1"), msg);
    }

    @Test
    void theTightChainStillMakesRoomByShiftingIntoTheTrailingShunts() {
        TopologySpec spec = new TopologySpec(
                List.of(new StageSpec(List.of(new LaneSpec(List.of(
                        BlockRef.parse("COMP 1"), BlockRef.parse("DRIVE 1"), BlockRef.parse("AMP 1"),
                        BlockRef.parse("CAB 1"), BlockRef.parse("DELAY 1")), false)))),
                List.of(), List.of(), List.of());
        Fm9GridModel tight = Fm9GridLayoutSolver.solveFullTopology(spec, catalog).grid();

        SolveResult res = Fm9GridLayoutSolver.applyInsertBlock(
                tight, BlockRef.parse("WAH 1"), null, BlockRef.parse("DRIVE 1"), "pre", catalog);

        assertTrue(res.ok(), String.valueOf(res.errors()));
        assertDirectlyBehind(res.grid(), COMP_1, WAH_1);
        assertDirectlyBehind(res.grid(), WAH_1, DRIVE_1);
        assertEquals(List.of(INPUT_1, COMP_1, WAH_1, DRIVE_1, AMP_1, CAB_1, DELAY_1, OUTPUT_1),
                blocksOnRow(res.grid(), 2));
        assertSound(res.grid());
    }

    @Test
    void insertingNextToASplitKeepsTheParallelBranchIntact() {
        // Preset 017 with an existing FM9-Edit shunted parallel branch splitting from Cab 1 -> R2:C7(Plex 1) -> shunts -> Output 1
        Fm9GridModel.Builder wb = preset017().toBuilder();
        wb.setShunt(2, 8);
        wb.setBlock(1, 6, PLEX_1, "PlexDly 1").connect(2, 5, 1, 6);
        for (int c = 7; c <= 12; c++) {
            wb.setShunt(1, c).connect(1, c - 1, 1, c);
        }
        wb.connect(1, 12, 2, 13);
        Fm9GridModel withBranch = wb.build();
        GridCoord plex = at(withBranch, PLEX_1);
        assertTrue(plex.row() != 2, "Plex 1 sits on its own row");

        // Behind the split point, on the main row.
        SolveResult onSpine = Fm9GridLayoutSolver.applyInsertBlock(
                withBranch, BlockRef.parse("WAH 1"), BlockRef.parse("CAB 1"), null, "any", catalog);
        assertTrue(onSpine.ok(), String.valueOf(onSpine.errors()));
        assertDirectlyBehind(onSpine.grid(), CAB_1, WAH_1);
        assertEquals(plex, at(onSpine.grid(), PLEX_1), "the branch is where it was");
        assertTrue(onSpine.grid().cellAt(plex.row(), plex.col()).hasIncomingFrom(2), "and still fed by Cab 1");
        assertSound(onSpine.grid());

        // Behind a block on the branch: stays on the branch row.
        SolveResult onBranch = Fm9GridLayoutSolver.applyInsertBlock(
                withBranch, BlockRef.parse("PHASER 1"), BlockRef.parse("PLEX 1"), null, "any", catalog);
        assertTrue(onBranch.ok(), String.valueOf(onBranch.errors()));
        assertDirectlyBehind(onBranch.grid(), PLEX_1, PHASER_1);
        assertEquals(blocksOnRow(withBranch, 2), blocksOnRow(onBranch.grid(), 2), "the main row is untouched");
        assertSound(onBranch.grid());
    }

    @Test
    void anInsertThatWouldHaveToReRouteAMergeIsRefusedInsteadOfLandingSomewhereElse() {
        // Comp Drive Amp Cab -> [Delay | Reverb] -> Chorus: the two lanes merge straight into the chorus.
        TopologySpec spec = new TopologySpec(
                List.of(
                        new StageSpec(List.of(new LaneSpec(List.of(BlockRef.parse("COMP 1"), BlockRef.parse("DRIVE 1"),
                                BlockRef.parse("AMP 1"), BlockRef.parse("CAB 1")), false))),
                        new StageSpec(List.of(
                                new LaneSpec(List.of(BlockRef.parse("DELAY 1")), false),
                                new LaneSpec(List.of(BlockRef.parse("REVERB 1")), true))),
                        new StageSpec(List.of(new LaneSpec(List.of(BlockRef.parse("CHORUS 1")), false)))),
                List.of(), List.of(), List.of());
        Fm9GridModel grid = Fm9GridLayoutSolver.solveFullTopology(spec, catalog).grid();

        SolveResult res = Fm9GridLayoutSolver.applyInsertBlock(
                grid, BlockRef.parse("PHASER 1"), BlockRef.parse("DELAY 1"), null, "any", catalog);

        assertFalse(res.ok(), "there is no cell between Delay 1 and the merge, and none can be made");
        assertTrue(String.join(" ", res.errors()).contains("DELAY 1"), String.valueOf(res.errors()));
    }

    // ------------------------------------------------------------------
    // move_block
    // ------------------------------------------------------------------

    @Test
    void moveBeforeAnAnchorLandsDirectlyInFrontOfItNotInFrontOfTheAmp() {
        Fm9GridModel before = preset017();

        SolveResult res = Fm9GridLayoutSolver.applyMoveBlock(
                before, BlockRef.parse("REVERB 1"), null, BlockRef.parse("DELAY 1"), catalog);

        assertTrue(res.ok(), String.valueOf(res.errors()));
        assertDirectlyBehind(res.grid(), REVERB_1, DELAY_1);
        assertEquals(List.of(INPUT_1, COMP_1, DRIVE_1, AMP_1, CAB_1, CHORUS_1, MULTITAP_1, PLEX_1,
                REVERB_1, DELAY_1, OUTPUT_1), blocksOnRow(res.grid(), 2));
        assertSound(res.grid());
    }

    @Test
    void moveAfterAnAnchorLandsDirectlyBehindIt() {
        Fm9GridModel before = preset017();

        SolveResult res = Fm9GridLayoutSolver.applyMoveBlock(
                before, BlockRef.parse("CHORUS 1"), BlockRef.parse("DELAY 1"), null, catalog);

        assertTrue(res.ok(), String.valueOf(res.errors()));
        assertDirectlyBehind(res.grid(), DELAY_1, CHORUS_1);
        assertDirectlyBehind(res.grid(), CHORUS_1, REVERB_1);
        assertSound(res.grid());
    }

    @Test
    void movingABlockNextToItselfIsRejected() {
        SolveResult res = Fm9GridLayoutSolver.applyMoveBlock(
                preset017(), BlockRef.parse("DELAY 1"), BlockRef.parse("DELAY 1"), null, catalog);
        assertFalse(res.ok());
    }

    // ------------------------------------------------------------------
    // add_parallel_branch
    // ------------------------------------------------------------------

    @Test
    void aBranchWhoseBlockCannotBeAllocatedFailsInsteadOfLeavingABareBypassLane() {
        // Both reverbs are already on the grid, so "a reverb" for the branch does not exist.
        Fm9GridModel bothReverbs = Fm9GridLayoutSolver.applyInsertBlock(
                preset017(), BlockRef.parse("REVERB 2"), BlockRef.parse("REVERB 1"), null, "any", catalog).grid();

        SolveResult res = Fm9GridLayoutSolver.applyAddParallelBranch(
                bothReverbs,
                new ParallelBranchSpec(BlockRef.parse("AMP 1"), BlockRef.parse("CHORUS 1"),
                        List.of(BlockRef.parse("REVERB")), true),
                catalog);

        assertFalse(res.ok(), "an empty lane from Amp 1 to Chorus 1 would bypass Cab 1 in parallel");
        assertTrue(String.join(" ", res.errors()).contains("REVERB"), String.valueOf(res.errors()));
    }

    @Test
    void aBranchWithAnUnknownBlockFailsAndABranchThatFitsStillWorks() {
        Fm9GridModel grid = preset017();

        SolveResult unknown = Fm9GridLayoutSolver.applyAddParallelBranch(
                grid,
                new ParallelBranchSpec(BlockRef.parse("CAB 1"), BlockRef.parse("OUTPUT 1"),
                        List.of(BlockRef.parse("SPARKLE")), true),
                catalog);
        assertFalse(unknown.ok());
        assertTrue(String.join(" ", unknown.errors()).contains("SPARKLE"), String.valueOf(unknown.errors()));

        SolveResult fits = Fm9GridLayoutSolver.applyAddParallelBranch(
                grid,
                new ParallelBranchSpec(BlockRef.parse("CAB 1"), BlockRef.parse("OUTPUT 1"),
                        List.of(BlockRef.parse("REVERB")), true),
                catalog);
        assertTrue(fits.ok(), String.valueOf(fits.errors()));
        assertTrue(fits.grid().findEffectId(67).isPresent(), "the free instance, Reverb 2, is allocated");
        assertSound(fits.grid());
    }

    @Test
    void aBranchCannotContainItsOwnSplitOrMergeBlock() {
        SolveResult res = Fm9GridLayoutSolver.applyAddParallelBranch(
                preset017(),
                new ParallelBranchSpec(BlockRef.parse("CAB 1"), BlockRef.parse("DELAY 1"),
                        List.of(BlockRef.parse("DELAY 1")), true),
                catalog);
        assertFalse(res.ok());
    }

    @Test
    void anOverfullTopologyReportsEachProblemOnce() {
        TopologySpec spec = new TopologySpec(
                List.of(new StageSpec(List.of(new LaneSpec(List.of(
                        BlockRef.parse("AMP"), BlockRef.parse("CAB"), BlockRef.parse("REVERB"),
                        BlockRef.parse("REVERB")), false)))),
                List.of(new ParallelBranchSpec(BlockRef.parse("CAB 1"), BlockRef.parse("OUTPUT 1"),
                        List.of(BlockRef.parse("REVERB")), true)),
                List.of(), List.of());

        SolveResult res = Fm9GridLayoutSolver.solveFullTopology(spec, catalog);

        assertFalse(res.ok());
        long reverbErrors = res.errors().stream().filter(e -> e.contains("REVERB")).count();
        assertEquals(1, reverbErrors, "one message for the third reverb: " + res.errors());
        assertEquals(res.errors().size(), res.errors().stream().distinct().count(), "no duplicated messages");
    }
}
