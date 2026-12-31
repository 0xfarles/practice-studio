package com.studio.fm9.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ExtraInputSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ExtraOutputSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ParallelBranchSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.SolveResult;
import com.studio.fm9.grid.Fm9GridLayoutSolver.StageSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.TopologySpec;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.planner.Fm9TopologyValidator;
import com.studio.fm9.planner.Fm9TopologyValidator.TopologyAudit;

class Fm9GridLayoutSolverTest {

    private final Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

    @Test
    void solvesRaggedMultiRowParallelLanesWithAutoShuntPaddingAndDeterminism() {
        // Ragged 3-lane stage: [DELAY, REVERB] (len 2) || [PLEX] (len 1) || [CHORUS] (len 1)
        // Unlike GUI drag builders, our SysEx solver auto-pads shorter lanes with wired shunts!
        TopologySpec spec = new TopologySpec(
                List.of(
                        new StageSpec(List.of(new LaneSpec(
                                List.of(BlockRef.parse("COMP"), BlockRef.parse("DRIVE"),
                                        BlockRef.parse("AMP"), BlockRef.parse("CAB")),
                                false))),
                        new StageSpec(List.of(
                                new LaneSpec(List.of(BlockRef.parse("DELAY"), BlockRef.parse("REVERB")), false),
                                new LaneSpec(List.of(BlockRef.parse("PLEX")), true),
                                new LaneSpec(List.of(BlockRef.parse("CHORUS")), true)
                        ))
                ),
                List.of(),
                List.of(),
                List.of()
        );

        SolveResult r1 = Fm9GridLayoutSolver.solveFullTopology(spec, catalog);
        SolveResult r2 = Fm9GridLayoutSolver.solveFullTopology(spec, catalog);
        assertTrue(r1.ok(), "Expected ragged 3-lane topology to solve cleanly: " + r1.errors());
        assertEquals(r1.grid(), r2.grid(), "Solver must be 100% deterministic");

        Fm9GridModel g = r1.grid();
        // Compact spine = row 2 (R3): IN1 C1, COMP C2, DRV C3, AMP C4, CAB C5, DLY C6, REV C7, OUT1 C8 (ZERO trailing shunts!)
        assertEquals(37, g.cellAt(2, 0).effectId());
        assertEquals(42, g.cellAt(2, 7).effectId(), "OUTPUT 1 packs compactly at C8 with zero trailing shunts");
        assertEquals(0L, g.allCells().stream().filter(c -> c.shunt()).count(),
                "solveFullTopology must emit zero unbuildable new shunts");
        // Parallel wet lanes on R2 (row 1) and R4 (row 3), each bridged with an unused unity VOLPAN hop at col 6!
        assertEquals(178, g.cellAt(1, 5).effectId(), "PLEX 1 on row 1 col 5");
        assertEquals(105, g.cellAt(1, 6).effectId(), "Shorter PLEX lane bridges via unity VOLPAN 4 at col 6");
        assertTrue(g.cellAt(1, 6).hasIncomingFrom(1));
        assertEquals(78, g.cellAt(3, 5).effectId(), "CHORUS 1 on row 3 col 5");
        assertEquals(104, g.cellAt(3, 6).effectId(), "Shorter CHORUS lane bridges via unity VOLPAN 3 at col 6");
        assertTrue(r1.autoPassThroughEffectIds().contains(105));
        assertTrue(r1.autoPassThroughEffectIds().contains(104));
        // All 3 lanes merge directly into OUTPUT 1 at (row 2, col 7)
        assertTrue(g.cellAt(2, 7).hasIncomingFrom(1));
        assertTrue(g.cellAt(2, 7).hasIncomingFrom(2));
        assertTrue(g.cellAt(2, 7).hasIncomingFrom(3));

        // PLEX 1 and CHORUS 1 must be flagged as parallelWetEffectIds
        assertTrue(r1.parallelWetEffectIds().contains(178));
        assertTrue(r1.parallelWetEffectIds().contains(78));

        // Topology validator must pass with 0 continuity/orphan errors!
        TopologyAudit audit = Fm9TopologyValidator.audit(g, catalog, Map.of());
        assertTrue(audit.ok(), "Solved grid must pass Fm9TopologyValidator: " + audit.blockingErrors());
    }

    @Test
    void solvesDualAmpStereoMultiOutputMultiInputAndFbSendReturnRowWrap() {
        // 1. Dual-Amp + Extra Output (FOH Out1 + Stage Power-Amp Out2) + Extra Input (Piezo In2)
        TopologySpec dualRig = new TopologySpec(
                List.of(
                        new StageSpec(List.of(new LaneSpec(List.of(BlockRef.parse("DRIVE")), false))),
                        new StageSpec(List.of(
                                new LaneSpec(List.of(BlockRef.parse("AMP"), BlockRef.parse("CAB")), false),
                                new LaneSpec(List.of(BlockRef.parse("AMP"), BlockRef.parse("CAB")), false)
                        )),
                        new StageSpec(List.of(new LaneSpec(List.of(BlockRef.parse("DELAY")), false)))
                ),
                List.of(),
                List.of(new ExtraOutputSpec(BlockRef.parse("AMP 1"), BlockRef.parse("OUTPUT 2"), List.of())),
                List.of(new ExtraInputSpec(BlockRef.parse("INPUT 2"), List.of(BlockRef.parse("PEQ 1")),
                        BlockRef.parse("OUTPUT 1"), null))
        );

        SolveResult res = Fm9GridLayoutSolver.solveFullTopology(dualRig, catalog);
        assertTrue(res.ok(), "Dual-amp + multi-I/O must solve cleanly: " + res.errors());
        Fm9GridModel g = res.grid();
        // Encounter-order allocated AMP 1 (58), AMP 2 (59), CAB 1 (62), CAB 2 (63), OUT 2 (43), IN 2 (38)
        assertTrue(g.findEffectId(58).isPresent());
        assertTrue(g.findEffectId(59).isPresent());
        assertTrue(g.findEffectId(62).isPresent());
        assertTrue(g.findEffectId(63).isPresent());
        assertTrue(g.findEffectId(43).isPresent());
        assertTrue(g.findEffectId(38).isPresent());
        TopologyAudit audit = Fm9TopologyValidator.audit(g, catalog, Map.of());
        assertTrue(audit.ok(), "Dual-amp + multi-I/O must pass continuity audit: " + audit.blockingErrors());

        // 2. >14-block row wrap via FBSEND 1 -> FBRETURN 1
        TopologySpec wrappedRig = new TopologySpec(
                List.of(new StageSpec(List.of(new LaneSpec(List.of(
                        BlockRef.parse("INPUT 1"), BlockRef.parse("COMP 1"), BlockRef.parse("WAH 1"),
                        BlockRef.parse("PHASER 1"), BlockRef.parse("DRIVE 1"), BlockRef.parse("DRIVE 2"),
                        BlockRef.parse("AMP 1"), BlockRef.parse("CAB 1"), BlockRef.parse("GEQ 1"),
                        BlockRef.parse("CHORUS 1"), BlockRef.parse("FLANGER 1"), BlockRef.parse("DELAY 1"),
                        BlockRef.parse("FBSEND 1")
                ), false)))),
                List.of(),
                List.of(),
                List.of(new ExtraInputSpec(
                        BlockRef.parse("FBRETURN 1"),
                        List.of(BlockRef.parse("REVERB 1"), BlockRef.parse("ENHANCER 1")),
                        null,
                        BlockRef.parse("OUTPUT 1")
                ))
        );

        SolveResult wrapRes = Fm9GridLayoutSolver.solveFullTopology(wrappedRig, catalog);
        assertTrue(wrapRes.ok(), "FBSEND->FBRETURN wrap must solve cleanly: " + wrapRes.errors());
        TopologyAudit wrapAudit = Fm9TopologyValidator.audit(wrapRes.grid(), catalog, Map.of());
        assertTrue(wrapAudit.ok(), "FBSEND->FBRETURN wrap must be recognized as continuous: " + wrapAudit.blockingErrors());
    }

    @Test
    void surgicalInsertShiftsTrailingShuntAndRemoveBridgesOrPrunesParallelBranch() {
        // Start with tight pre-amp chain (NO free shunt before AMP 1, only trailing shunts after CAB 1)
        TopologySpec baseSpec = new TopologySpec(
                List.of(new StageSpec(List.of(new LaneSpec(List.of(
                        BlockRef.parse("COMP 1"), BlockRef.parse("DRIVE 1"),
                        BlockRef.parse("AMP 1"), BlockRef.parse("CAB 1"),
                        BlockRef.parse("DELAY 1")
                ), false)))),
                List.of(), List.of(), List.of()
        );
        Fm9GridModel base = Fm9GridLayoutSolver.solveFullTopology(baseSpec, catalog).grid();

        // Insert WAH 1 BEFORE DRIVE 1 -> must shift DRIVE 1, AMP 1, CAB 1, DELAY 1 right into trailing shunt!
        SolveResult inserted = Fm9GridLayoutSolver.applyInsertBlock(
                base, BlockRef.parse("WAH 1"), null, BlockRef.parse("DRIVE 1"), "pre", catalog);
        assertTrue(inserted.ok(), "insert_block must shift right cleanly: " + inserted.errors());
        GridCoord wahPos = inserted.grid().findEffectId(94).orElseThrow();
        GridCoord drvPos = inserted.grid().findEffectId(118).orElseThrow();
        assertTrue(wahPos.col() < drvPos.col(), "WAH 1 must sit upstream of DRIVE 1");
        assertTrue(Fm9TopologyValidator.audit(inserted.grid(), catalog, Map.of()).ok());

        // Attach parallel wet branch with PLEX 1 splitting after CAB 1 and merging into OUTPUT 1
        SolveResult withPar = Fm9GridLayoutSolver.applyAddParallelBranch(
                inserted.grid(),
                new ParallelBranchSpec(BlockRef.parse("CAB 1"), BlockRef.parse("OUTPUT 1"),
                        List.of(BlockRef.parse("PLEX 1")), true),
                catalog);
        assertTrue(withPar.ok(), "add_parallel_branch must succeed: " + withPar.errors());
        assertTrue(withPar.parallelWetEffectIds().contains(178));
        assertTrue(Fm9TopologyValidator.audit(withPar.grid(), catalog, Map.of()).ok());

        // Remove WAH 1 with bridge=true -> compacts upstream blocks right without creating any new shunt!
        SolveResult bridged = Fm9GridLayoutSolver.applyRemoveBlock(withPar.grid(), BlockRef.parse("WAH 1"), true, catalog);
        assertTrue(bridged.ok(), String.valueOf(bridged.errors()));
        assertTrue(bridged.grid().findEffectId(94).isEmpty(), "WAH 1 removed");
        assertEquals(0L, bridged.grid().allCells().stream().filter(c -> c.shunt()).count(),
                "Shunt-free remove must not create any new shunt");
        assertTrue(Fm9TopologyValidator.audit(bridged.grid(), catalog, Map.of()).ok());

        // Remove PLEX 1 with bridge=false -> prunes parallel branch cleanly!
        SolveResult pruned = Fm9GridLayoutSolver.applyRemoveBlock(bridged.grid(), BlockRef.parse("PLEX 1"), false, catalog);
        assertTrue(pruned.ok());
        assertTrue(pruned.grid().findEffectId(178).isEmpty());
        assertTrue(Fm9TopologyValidator.audit(pruned.grid(), catalog, Map.of()).ok());
    }

    @Test
    void reportsActionableDiagnosticsForOverflowAndExcessInstances() {
        // 13 inner blocks + Input + Output = 15 columns (> 14) AND 4 Drives (> FM9 max 3)
        TopologySpec tooBig = new TopologySpec(
                List.of(new StageSpec(List.of(new LaneSpec(List.of(
                        BlockRef.parse("COMP"), BlockRef.parse("WAH"), BlockRef.parse("DRIVE"),
                        BlockRef.parse("DRIVE"), BlockRef.parse("DRIVE"), BlockRef.parse("DRIVE"),
                        BlockRef.parse("AMP"), BlockRef.parse("CAB"), BlockRef.parse("GEQ"),
                        BlockRef.parse("CHORUS"), BlockRef.parse("FLANGER"), BlockRef.parse("DELAY"),
                        BlockRef.parse("REVERB")
                ), false)))),
                List.of(), List.of(), List.of()
        );
        SolveResult res = Fm9GridLayoutSolver.solveFullTopology(tooBig, catalog);
        assertFalse(res.ok());
        String joined = String.join(" | ", res.errors());
        assertTrue(joined.contains("15 columns"), "Expected column overflow diagnostic: " + joined);
        assertTrue(joined.contains("DRIVE"), "Expected DRIVE max-3 instance diagnostic in same total pass: " + joined);
    }
}
