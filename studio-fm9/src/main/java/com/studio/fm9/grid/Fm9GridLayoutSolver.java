package com.studio.fm9.grid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;

/**
 * Deterministic coordinate-free DAG → {@code 6 × 14} FM9 grid layout compiler.
 *
 * <p>Supports BOTH:
 * <ul>
 *   <li><b>Declarative topologies ({@link #solveFullTopology}):</b> coordinate-free
 *       {@code stages / lanes} (plus optional {@code parallel_branches}, {@code extra_outputs},
 *       and {@code extra_inputs} including {@code FBSEND -> FBRETURN} row wraps). Unlike
 *       GUI-drag builders that must refuse ragged parallel lanes, direct SysEx shunt placement
 *       allows automatic shunt padding across shorter parallel lanes so every fan-out and rejoin
 *       strictly obeys Fractal's column-stepped {@code dstCol == srcCol + 1} cable law.</li>
 *   <li><b>Surgical grid edits:</b> {@link #applyInsertBlock}, {@link #applyRemoveBlock},
 *       {@link #applyMoveBlock}, and {@link #applyAddParallelBranch} over any existing live grid,
 *       automatically shifting trailing/leading shunts cleanly when no free shunt sits in place.</li>
 * </ul>
 */
public final class Fm9GridLayoutSolver {

    /** Preferred row spread for parallel stages: spine first, alternating above/below, R6 headroom last. */
    private static final int[] STAGE_SPREAD = {2, 1, 3, 0, 4}; // 5 parallel lanes max (R6 reserved for extra I/O)
    private static final int[] BRANCH_ROW_ORDER = {1, 3, 0, 4, 5, 2};

    public record BlockRef(String family, int instance) {
        public BlockRef {
            family = family == null ? "" : family.strip();
            instance = Math.max(0, instance);
        }

        /** Parses tokens like {@code "AMP 1"}, {@code "PLEX1"}, {@code "Delay"}, {@code "INPUT 2"}. */
        public static BlockRef parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return new BlockRef("", 0);
            }
            String s = raw.strip();
            int len = s.length();
            int idx = len - 1;
            while (idx >= 0 && Character.isDigit(s.charAt(idx))) {
                idx--;
            }
            if (idx < len - 1 && idx >= 0) {
                String numPart = s.substring(idx + 1);
                String namePart = s.substring(0, idx + 1).strip();
                try {
                    int inst = Integer.parseInt(numPart);
                    if (inst >= 1 && inst <= 4 && !namePart.isEmpty()) {
                        return new BlockRef(namePart, inst);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return new BlockRef(s, 0);
        }

        public String displayName() {
            return instance > 0 ? (family + " " + instance) : family;
        }
    }

    public record LaneSpec(List<BlockRef> blocks, boolean wetOnly) {
        public LaneSpec {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
        }
    }

    public record StageSpec(List<LaneSpec> lanes) {
        public StageSpec {
            lanes = lanes == null ? List.of() : List.copyOf(lanes);
        }

        public int span() {
            int max = 0;
            for (LaneSpec l : lanes) {
                max = Math.max(max, l.blocks().size());
            }
            return max;
        }
    }

    public record ParallelBranchSpec(
            BlockRef splitFrom,
            BlockRef mergeInto,
            List<BlockRef> blocks,
            boolean wetOnly
    ) {
        public ParallelBranchSpec {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
        }
    }

    public record ExtraOutputSpec(
            BlockRef splitFrom,
            BlockRef output,
            List<BlockRef> blocks
    ) {
        public ExtraOutputSpec {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
        }
    }

    public record ExtraInputSpec(
            BlockRef input,
            List<BlockRef> blocks,
            BlockRef mergeInto,
            BlockRef output
    ) {
        public ExtraInputSpec {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
        }
    }

    public record TopologySpec(
            List<StageSpec> stages,
            List<ParallelBranchSpec> parallelBranches,
            List<ExtraOutputSpec> extraOutputs,
            List<ExtraInputSpec> extraInputs
    ) {
        public TopologySpec {
            stages = stages == null ? List.of() : List.copyOf(stages);
            parallelBranches = parallelBranches == null ? List.of() : List.copyOf(parallelBranches);
            extraOutputs = extraOutputs == null ? List.of() : List.copyOf(extraOutputs);
            extraInputs = extraInputs == null ? List.of() : List.copyOf(extraInputs);
        }
    }

    public record SolveResult(
            boolean ok,
            Fm9GridModel grid,
            Set<Integer> parallelWetEffectIds,
            List<String> errors
    ) {
        public SolveResult {
            parallelWetEffectIds = parallelWetEffectIds == null ? Set.of() : Set.copyOf(parallelWetEffectIds);
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        public static SolveResult success(Fm9GridModel grid, Set<Integer> parallelWetIds) {
            return new SolveResult(true, grid, parallelWetIds, List.of());
        }

        public static SolveResult failure(List<String> errors) {
            return new SolveResult(false, null, Set.of(), errors);
        }
    }

    private Fm9GridLayoutSolver() {
    }

    // ------------------------------------------------------------------
    // Declarative Full-Topology Compiler (stages/lanes + branches + I/O)
    // ------------------------------------------------------------------

    public static SolveResult solveFullTopology(TopologySpec spec, Fm9UnifiedCatalog catalog) {
        List<String> errors = new ArrayList<>();
        if (spec == null || spec.stages().isEmpty()) {
            return SolveResult.failure(List.of("Topology must contain at least one stage in 'stages' or 'main_chain'."));
        }

        // Normalize stages: strip explicit leading INPUT 1 and trailing OUTPUT 1 if already present on single-lane bookends
        List<StageSpec> rawStages = new ArrayList<>(spec.stages());
        BlockRef rootInput = new BlockRef("INPUT", 1);
        BlockRef terminalOutput = new BlockRef("OUTPUT", 1);
        boolean terminalIsFbSend = false;

        StageSpec firstStage = rawStages.get(0);
        if (firstStage.lanes().size() == 1 && !firstStage.lanes().get(0).blocks().isEmpty()) {
            BlockRef firstRef = firstStage.lanes().get(0).blocks().get(0);
            Optional<BlockSpec> firstSpec = catalog.block(firstRef.family());
            if (firstSpec.isPresent() && ("INPUT".equals(firstSpec.get().family()) || "FBRETURN".equals(firstSpec.get().family()))) {
                rootInput = new BlockRef(firstSpec.get().family(), Math.max(1, firstRef.instance()));
                List<BlockRef> rest = firstStage.lanes().get(0).blocks().subList(1, firstStage.lanes().get(0).blocks().size());
                if (rest.isEmpty()) {
                    rawStages.remove(0);
                } else {
                    rawStages.set(0, new StageSpec(List.of(new LaneSpec(rest, firstStage.lanes().get(0).wetOnly()))));
                }
            }
        }
        if (!rawStages.isEmpty()) {
            int lastIdx = rawStages.size() - 1;
            StageSpec lastStage = rawStages.get(lastIdx);
            if (lastStage.lanes().size() == 1 && !lastStage.lanes().get(0).blocks().isEmpty()) {
                List<BlockRef> blks = lastStage.lanes().get(0).blocks();
                BlockRef lastRef = blks.get(blks.size() - 1);
                Optional<BlockSpec> lastSpec = catalog.block(lastRef.family());
                if (lastSpec.isPresent() && ("OUTPUT".equals(lastSpec.get().family()) || "FBSEND".equals(lastSpec.get().family()))) {
                    terminalOutput = new BlockRef(lastSpec.get().family(), Math.max(1, lastRef.instance()));
                    terminalIsFbSend = "FBSEND".equals(lastSpec.get().family());
                    List<BlockRef> init = blks.subList(0, blks.size() - 1);
                    if (init.isEmpty()) {
                        rawStages.remove(lastIdx);
                    } else {
                        rawStages.set(lastIdx, new StageSpec(List.of(new LaneSpec(init, lastStage.lanes().get(0).wetOnly()))));
                    }
                }
            }
        }

        // Pre-validate stage lane counts and total span (total collector!)
        int innerSpan = 0;
        for (int s = 0; s < rawStages.size(); s++) {
            StageSpec st = rawStages.get(s);
            if (st.lanes().isEmpty()) {
                errors.add("Stage #" + (s + 1) + " has 0 lanes.");
                continue;
            }
            if (st.lanes().size() > STAGE_SPREAD.length) {
                errors.add("Stage #" + (s + 1) + " has " + st.lanes().size()
                        + " parallel lanes (max " + STAGE_SPREAD.length + " concurrent lanes per stage on FM9).");
            }
            int span = st.span();
            if (span == 0) {
                errors.add("Stage #" + (s + 1) + " has empty lanes.");
            }
            innerSpan += span;
        }
        int neededCols = innerSpan + 2; // rootInput at C1 + innerSpan + terminalOutput at C14
        if (neededCols > Fm9GridModel.COLS) {
            errors.add("Main topology requires " + neededCols + " columns (Input + " + innerSpan
                    + " stage columns + Output), exceeding FM9's 14-column grid. "
                    + "Move " + (neededCols - Fm9GridModel.COLS)
                    + " post-cab block(s) into a parallel lane, drop a block, or wrap via FBSEND 1 -> FBRETURN 1.");
        }

        // Allocate instances and validate block identities across all stages
        InstanceAllocator allocator = new InstanceAllocator(catalog, errors);
        int rootEid = allocator.allocate(rootInput, "root input");
        int termEid = allocator.allocate(terminalOutput, "terminal output");

        List<List<List<Integer>>> stageLaneEids = new ArrayList<>();
        for (int s = 0; s < rawStages.size(); s++) {
            StageSpec st = rawStages.get(s);
            List<List<Integer>> laneEids = new ArrayList<>();
            for (int l = 0; l < st.lanes().size(); l++) {
                LaneSpec lane = st.lanes().get(l);
                if (lane.blocks().isEmpty()) {
                    errors.add("Stage #" + (s + 1) + " lane #" + (l + 1) + " is empty.");
                    laneEids.add(List.of());
                    continue;
                }
                List<Integer> eids = new ArrayList<>(lane.blocks().size());
                for (BlockRef ref : lane.blocks()) {
                    int eid = allocator.allocate(ref, "stage " + (s + 1) + " lane " + (l + 1));
                    eids.add(eid);
                }
                laneEids.add(eids);
            }
            stageLaneEids.add(laneEids);
        }

        if (!errors.isEmpty()) {
            return SolveResult.failure(errors);
        }

        // Build 6x14 grid!
        Fm9GridModel.Builder b = new Fm9GridModel.Builder();
        Set<Integer> parallelWetIds = new LinkedHashSet<>();

        // Place root input at (SPINE_ROW, 0)
        b.setBlock(Fm9GridModel.SPINE_ROW, 0, rootEid, Fm9GridModel.labelFor(rootEid, catalog));
        List<GridCoord> prevEnds = List.of(new GridCoord(Fm9GridModel.SPINE_ROW, 0));

        int col = 1;
        for (int s = 0; s < rawStages.size(); s++) {
            StageSpec st = rawStages.get(s);
            List<List<Integer>> laneEids = stageLaneEids.get(s);
            int span = st.span();
            int[] rows = assignStageRows(st);
            boolean isParallelStage = st.lanes().size() > 1;
            boolean hasDryLane = st.lanes().stream().anyMatch(l -> !l.wetOnly());

            List<GridCoord> stageStarts = new ArrayList<>();
            List<GridCoord> stageEnds = new ArrayList<>();

            for (int l = 0; l < st.lanes().size(); l++) {
                int row = rows[l];
                LaneSpec lane = st.lanes().get(l);
                List<Integer> eids = laneEids.get(l);
                for (int k = 0; k < span; k++) {
                    int c = col + k;
                    if (k < eids.size()) {
                        int eid = eids.get(k);
                        b.setBlock(row, c, eid, Fm9GridModel.labelFor(eid, catalog));
                        if (isParallelStage && lane.wetOnly() && hasDryLane && isParallelWetCapable(eid, catalog)) {
                            parallelWetIds.add(eid);
                        }
                    } else {
                        // Auto-pad ragged parallel lane with wired shunts!
                        b.setShunt(row, c);
                    }
                    if (k > 0) {
                        b.connect(row, c - 1, row, c);
                    }
                }
                stageStarts.add(new GridCoord(row, col));
                stageEnds.add(new GridCoord(row, col + span - 1));
            }

            // Crossbar connect previous stage ends -> current stage starts
            for (GridCoord from : prevEnds) {
                for (GridCoord to : stageStarts) {
                    b.connect(from.row(), from.col(), to.row(), to.col());
                }
            }
            prevEnds = stageEnds;
            col += span;
        }

        // Pad trailing shunts on SPINE_ROW up to col=12, then place terminalOutput/FBSEND at col=13
        int endCol = Fm9GridModel.COLS - 1;
        if (col < endCol) {
            for (int c = col; c < endCol; c++) {
                b.setShunt(Fm9GridModel.SPINE_ROW, c);
                if (c == col) {
                    for (GridCoord from : prevEnds) {
                        b.connect(from.row(), from.col(), Fm9GridModel.SPINE_ROW, c);
                    }
                } else {
                    b.connect(Fm9GridModel.SPINE_ROW, c - 1, Fm9GridModel.SPINE_ROW, c);
                }
            }
            prevEnds = List.of(new GridCoord(Fm9GridModel.SPINE_ROW, endCol - 1));
        }

        b.setBlock(Fm9GridModel.SPINE_ROW, endCol, termEid, Fm9GridModel.labelFor(termEid, catalog));
        for (GridCoord from : prevEnds) {
            b.connect(from.row(), from.col(), Fm9GridModel.SPINE_ROW, endCol);
        }

        Fm9GridModel current = b.build();

        // Apply any additional declarative parallelBranches (including nested splits!)
        for (ParallelBranchSpec branch : spec.parallelBranches()) {
            SolveResult brRes = applyAddParallelBranch(current, branch, catalog, allocator);
            if (!brRes.ok()) {
                errors.addAll(brRes.errors());
            } else {
                current = brRes.grid();
                parallelWetIds.addAll(brRes.parallelWetEffectIds());
            }
        }

        // Apply extra_outputs (e.g., OUTPUT 2 stage amp tap / Wet-Dry-Wet)
        for (ExtraOutputSpec eo : spec.extraOutputs()) {
            SolveResult eoRes = applyExtraOutput(current, eo, catalog, allocator);
            if (!eoRes.ok()) {
                errors.addAll(eoRes.errors());
            } else {
                current = eoRes.grid();
            }
        }

        // Apply extra_inputs (e.g., INPUT 2 piezo/4CM or FBRETURN 1 row-wrap!)
        for (ExtraInputSpec ei : spec.extraInputs()) {
            SolveResult eiRes = applyExtraInput(current, ei, catalog, allocator);
            if (!eiRes.ok()) {
                errors.addAll(eiRes.errors());
            } else {
                current = eiRes.grid();
            }
        }

        if (terminalIsFbSend && spec.extraInputs().isEmpty()) {
            errors.add("Main chain terminates in " + terminalOutput.displayName()
                    + " without a matching FBRETURN in 'extra_inputs'.");
        }

        if (!errors.isEmpty()) {
            return SolveResult.failure(errors);
        }
        return SolveResult.success(current, parallelWetIds);
    }

    private static int[] assignStageRows(StageSpec stage) {
        List<LaneSpec> lanes = stage.lanes();
        // Put the first non-wetOnly lane (or shortest lane if all same) on SPINE_ROW
        int spineLane = 0;
        for (int i = 0; i < lanes.size(); i++) {
            if (!lanes.get(i).wetOnly()) {
                spineLane = i;
                break;
            }
        }
        int[] rows = new int[lanes.size()];
        int spreadIdx = 1;
        for (int i = 0; i < lanes.size(); i++) {
            rows[i] = (i == spineLane) ? STAGE_SPREAD[0] : STAGE_SPREAD[spreadIdx++];
        }
        return rows;
    }

    // ------------------------------------------------------------------
    // Surgical Grid Operations
    // ------------------------------------------------------------------

    public static SolveResult applyInsertBlock(
            Fm9GridModel current,
            BlockRef target,
            BlockRef afterRef,
            BlockRef beforeRef,
            String position,
            Fm9UnifiedCatalog catalog
    ) {
        List<String> errors = new ArrayList<>();
        Optional<BlockSpec> bOpt = catalog.block(target.family());
        if (bOpt.isEmpty()) {
            return SolveResult.failure(List.of("Unknown FM9 block '" + target.family() + "' for insert_block."));
        }
        BlockSpec spec = bOpt.get();
        if ("CONTROLLERS".equals(spec.family())) {
            return SolveResult.failure(List.of("CONTROLLERS cannot be placed on the routing grid."));
        }
        int inst = target.instance() > 0 ? target.instance() : firstFreeInstance(current, spec);
        int eid = spec.effectIdForInstance(inst).orElse(-1);
        if (eid < 0) {
            return SolveResult.failure(List.of("Block " + spec.family() + " supports instances 1.."
                    + spec.maxInstances() + " (no free instance available)."));
        }
        if (current.findEffectId(eid).isPresent()) {
            // Already on grid: safe idempotent no-op
            return SolveResult.success(current, Set.of());
        }

        // Determine target row and preferred column window [minCol..maxCol]
        int targetRow = Fm9GridModel.SPINE_ROW;
        int minCol = 1;
        int maxCol = Fm9GridModel.COLS - 2;

        Optional<GridCoord> afterCoord = resolveOnGrid(current, afterRef, catalog);
        Optional<GridCoord> beforeCoord = resolveOnGrid(current, beforeRef, catalog);
        if (afterRef != null && !afterRef.family().isBlank() && afterCoord.isEmpty()) {
            return SolveResult.failure(List.of("insert_block 'after' target '" + afterRef.displayName()
                    + "' is not currently on the FM9 grid."));
        }
        if (beforeRef != null && !beforeRef.family().isBlank() && beforeCoord.isEmpty()) {
            return SolveResult.failure(List.of("insert_block 'before' target '" + beforeRef.displayName()
                    + "' is not currently on the FM9 grid."));
        }

        if (afterCoord.isPresent()) {
            targetRow = afterCoord.get().row();
            minCol = Math.min(Fm9GridModel.COLS - 2, afterCoord.get().col() + 1);
        }
        if (beforeCoord.isPresent()) {
            targetRow = beforeCoord.get().row();
            maxCol = Math.max(1, beforeCoord.get().col() - 1);
        }

        if (afterCoord.isEmpty() && beforeCoord.isEmpty()) {
            String pos = position == null ? "any" : position.strip().toLowerCase(Locale.ROOT);
            int ampCol = findFamilyCol(current, "AMP", catalog).orElse(5);
            int cabCol = findFamilyCol(current, "CAB", catalog).orElse(Math.min(Fm9GridModel.COLS - 2, ampCol + 1));
            if ("pre".equals(pos)) {
                maxCol = Math.max(1, ampCol - 1);
            } else if ("post".equals(pos)) {
                minCol = Math.min(Fm9GridModel.COLS - 2, cabCol + 1);
            }
        }

        String label = Fm9GridModel.labelFor(eid, catalog);

        // 1. Direct free shunt inside [minCol..maxCol] on targetRow
        if (minCol <= maxCol) {
            for (int c = minCol; c <= maxCol; c++) {
                if (current.cellAt(targetRow, c).shunt()) {
                    Fm9GridModel next = current.toBuilder().setBlock(targetRow, c, eid, label).build();
                    return SolveResult.success(next, Set.of());
                }
            }
        }

        // 2. Shift blocks rightward on targetRow into a downstream shunt (preserving cables!)
        int insertCol = Math.clamp(afterCoord.isPresent() ? afterCoord.get().col() + 1
                : (beforeCoord.isPresent() ? beforeCoord.get().col() : minCol), 1, Fm9GridModel.COLS - 2);
        int rightShuntCol = -1;
        for (int c = insertCol; c <= Fm9GridModel.COLS - 2; c++) {
            if (current.cellAt(targetRow, c).shunt()) {
                rightShuntCol = c;
                break;
            }
        }
        if (rightShuntCol >= insertCol) {
            Fm9GridModel shifted = shiftRowRightAndInsert(current, targetRow, insertCol, rightShuntCol, eid, label);
            if (shifted != null) {
                return SolveResult.success(shifted, Set.of());
            }
        }

        // 3. Shift blocks leftward into an upstream shunt on targetRow
        int leftBoundary = Math.clamp(beforeCoord.isPresent() ? beforeCoord.get().col() - 1 : maxCol, 1, Fm9GridModel.COLS - 2);
        int leftShuntCol = -1;
        for (int c = leftBoundary; c >= 1; c--) {
            if (current.cellAt(targetRow, c).shunt()) {
                leftShuntCol = c;
                break;
            }
        }
        if (leftShuntCol >= 1 && leftShuntCol <= leftBoundary) {
            Fm9GridModel shifted = shiftRowLeftAndInsert(current, targetRow, leftShuntCol, leftBoundary, eid, label);
            if (shifted != null) {
                return SolveResult.success(shifted, Set.of());
            }
        }

        // 4. Fallback when position=="any": any shunt anywhere on targetRow
        if (afterCoord.isEmpty() && beforeCoord.isEmpty()) {
            for (int c = 1; c <= Fm9GridModel.COLS - 2; c++) {
                if (current.cellAt(targetRow, c).shunt()) {
                    Fm9GridModel next = current.toBuilder().setBlock(targetRow, c, eid, label).build();
                    return SolveResult.success(next, Set.of());
                }
            }
        }

        errors.add("No free shunt slot or shiftable space on Row R" + (targetRow + 1) + " to insert "
                + spec.family() + " " + inst
                + ". Remove an unused block or move an effect into a parallel branch.");
        return SolveResult.failure(errors);
    }

    public static SolveResult applyRemoveBlock(
            Fm9GridModel current,
            BlockRef target,
            boolean bridgeWithShunt,
            Fm9UnifiedCatalog catalog
    ) {
        Optional<GridCoord> coordOpt = resolveOnGrid(current, target, catalog);
        if (coordOpt.isEmpty()) {
            return SolveResult.failure(List.of("Cannot remove '" + target.displayName()
                    + "': block is not currently on the FM9 grid."));
        }
        GridCoord coord = coordOpt.get();
        Fm9GridModel.Builder next = current.toBuilder();

        boolean hasUpstream = !current.incomingNeighbors(coord.row(), coord.col()).isEmpty();
        boolean hasDownstream = !current.outgoingNeighbors(coord.row(), coord.col()).isEmpty();

        if (bridgeWithShunt && hasUpstream && hasDownstream) {
            next.setShunt(coord.row(), coord.col());
        } else {
            next.clearCell(coord.row(), coord.col(), false);
            next.clearAllCablesAt(coord.row(), coord.col());
            pruneOrphanedShunts(next);
        }
        return SolveResult.success(next.build(), Set.of());
    }

    public static SolveResult applyMoveBlock(
            Fm9GridModel current,
            BlockRef target,
            BlockRef afterRef,
            BlockRef beforeRef,
            Fm9UnifiedCatalog catalog
    ) {
        Optional<GridCoord> oldCoord = resolveOnGrid(current, target, catalog);
        if (oldCoord.isEmpty()) {
            return SolveResult.failure(List.of("Cannot move '" + target.displayName()
                    + "': block is not currently on the FM9 grid."));
        }
        CellState oldCell = current.cellAt(oldCoord.get().row(), oldCoord.get().col());
        Optional<BlockSpec> spec = catalog.blockByEffectId(oldCell.effectId());
        if (spec.isEmpty()) {
            return SolveResult.failure(List.of("Unknown effectId " + oldCell.effectId()));
        }
        int inst = spec.get().instanceForEffectId(oldCell.effectId());
        // Step 1: bridge old slot with a shunt
        SolveResult removed = applyRemoveBlock(current, new BlockRef(spec.get().family(), inst), true, catalog);
        if (!removed.ok()) {
            return removed;
        }
        // Step 2: insert at new anchor
        return applyInsertBlock(removed.grid(), new BlockRef(spec.get().family(), inst), afterRef, beforeRef, "any", catalog);
    }

    public static SolveResult applyAddParallelBranch(
            Fm9GridModel current,
            ParallelBranchSpec branch,
            Fm9UnifiedCatalog catalog
    ) {
        List<String> errors = new ArrayList<>();
        InstanceAllocator allocator = InstanceAllocator.seededFromGrid(current, catalog, errors);
        return applyAddParallelBranch(current, branch, catalog, allocator);
    }

    private static SolveResult applyAddParallelBranch(
            Fm9GridModel current,
            ParallelBranchSpec branch,
            Fm9UnifiedCatalog catalog,
            InstanceAllocator allocator
    ) {
        List<String> errors = new ArrayList<>();
        if (branch == null || branch.blocks().isEmpty()) {
            return SolveResult.failure(List.of("add_parallel_branch requires at least one block in 'blocks'."));
        }
        Optional<GridCoord> splitOpt = resolveOnGrid(current, branch.splitFrom(), catalog);
        Optional<GridCoord> mergeOpt = resolveOnGrid(current, branch.mergeInto(), catalog);
        if (splitOpt.isEmpty()) {
            errors.add("Parallel branch split_from '" + branch.splitFrom().displayName() + "' is not on the grid.");
        }
        if (mergeOpt.isEmpty()) {
            errors.add("Parallel branch merge_into '" + branch.mergeInto().displayName() + "' is not on the grid.");
        }
        if (!errors.isEmpty()) {
            return SolveResult.failure(errors);
        }

        GridCoord split = splitOpt.get();
        GridCoord merge = mergeOpt.get();
        if (merge.col() <= split.col()) {
            return SolveResult.failure(List.of("Parallel branch merge_into (" + branch.mergeInto().displayName()
                    + " at " + merge.displayTag() + ") must sit strictly to the right of split_from ("
                    + branch.splitFrom().displayName() + " at " + split.displayTag() + ")."));
        }

        int span = merge.col() - split.col() - 1;
        if (span < branch.blocks().size()) {
            return SolveResult.failure(List.of("Parallel branch needs " + branch.blocks().size()
                    + " column(s) between " + branch.splitFrom().displayName() + " (" + split.displayTag()
                    + ") and " + branch.mergeInto().displayName() + " (" + merge.displayTag()
                    + "), but only " + span + " column(s) exist. Choose an earlier split_from or later merge_into."));
        }

        // Resolve/allocate branch block effectIds (allow moving an existing on-grid block if explicitly requested!)
        Fm9GridModel.Builder b = current.toBuilder();
        List<Integer> branchEids = new ArrayList<>(branch.blocks().size());
        for (BlockRef ref : branch.blocks()) {
            Optional<BlockSpec> bsOpt = catalog.block(ref.family());
            if (bsOpt.isEmpty()) {
                errors.add("Unknown block '" + ref.family() + "' in parallel branch.");
                continue;
            }
            BlockSpec bs = bsOpt.get();
            int eid;
            if (ref.instance() > 0) {
                eid = bs.effectIdForInstance(ref.instance()).orElse(-1);
                if (eid < 0) {
                    errors.add(bs.family() + " instance " + ref.instance() + " exceeds max " + bs.maxInstances());
                    continue;
                }
                // If already on grid on another row, vacate its old slot with a shunt!
                Optional<GridCoord> existing = current.findEffectId(eid);
                if (existing.isPresent()) {
                    b.setShunt(existing.get().row(), existing.get().col());
                } else {
                    allocator.markUsed(bs.family(), ref.instance(), eid);
                }
            } else {
                eid = allocator.allocate(ref, "parallel branch");
            }
            if (eid > 0) {
                branchEids.add(eid);
            }
        }
        if (!errors.isEmpty()) {
            return SolveResult.failure(errors);
        }

        // Find a free row across [split.col + 1 .. merge.col - 1]
        int chosenRow = findFreeRowInterval(b.build(), split.col() + 1, merge.col() - 1, split.row());
        if (chosenRow < 0) {
            return SolveResult.failure(List.of("All 6 FM9 grid rows are occupied across columns C"
                    + (split.col() + 2) + "..C" + merge.col() + "; cannot attach another parallel branch."));
        }

        Set<Integer> parallelWetIds = new LinkedHashSet<>();
        for (int k = 0; k < span; k++) {
            int c = split.col() + 1 + k;
            if (k < branchEids.size()) {
                int eid = branchEids.get(k);
                b.setBlock(chosenRow, c, eid, Fm9GridModel.labelFor(eid, catalog));
                if (branch.wetOnly() && isParallelWetCapable(eid, catalog)) {
                    parallelWetIds.add(eid);
                }
            } else {
                b.setShunt(chosenRow, c);
            }
            if (k == 0) {
                b.connect(split.row(), split.col(), chosenRow, c);
            } else {
                b.connect(chosenRow, c - 1, chosenRow, c);
            }
        }
        b.connect(chosenRow, merge.col() - 1, merge.row(), merge.col());
        return SolveResult.success(b.build(), parallelWetIds);
    }

    private static SolveResult applyExtraOutput(
            Fm9GridModel current,
            ExtraOutputSpec eo,
            Fm9UnifiedCatalog catalog,
            InstanceAllocator allocator
    ) {
        List<String> errors = new ArrayList<>();
        Optional<GridCoord> splitOpt = resolveOnGrid(current, eo.splitFrom(), catalog);
        if (splitOpt.isEmpty()) {
            return SolveResult.failure(List.of("extra_outputs split_from '" + eo.splitFrom().displayName()
                    + "' is not on the grid."));
        }
        GridCoord split = splitOpt.get();
        int outCol = Fm9GridModel.COLS - 1;
        int span = outCol - split.col() - 1;
        if (span < eo.blocks().size()) {
            return SolveResult.failure(List.of("extra_outputs row needs " + eo.blocks().size()
                    + " columns after " + split.displayTag() + ", but only " + span + " remain before C14."));
        }

        int outEid = allocator.allocate(eo.output(), "extra_outputs");
        List<Integer> eids = new ArrayList<>();
        for (BlockRef ref : eo.blocks()) {
            eids.add(allocator.allocate(ref, "extra_outputs"));
        }
        if (!allocator.errors().isEmpty()) {
            return SolveResult.failure(allocator.errors());
        }

        int chosenRow = findFreeRowInterval(current, split.col() + 1, outCol, split.row());
        if (chosenRow < 0) {
            errors.add("No free FM9 row available for extra output " + eo.output().displayName() + ".");
            return SolveResult.failure(errors);
        }

        Fm9GridModel.Builder b = current.toBuilder();
        for (int k = 0; k < span; k++) {
            int c = split.col() + 1 + k;
            if (k < eids.size()) {
                int eid = eids.get(k);
                b.setBlock(chosenRow, c, eid, Fm9GridModel.labelFor(eid, catalog));
            } else {
                b.setShunt(chosenRow, c);
            }
            if (k == 0) {
                b.connect(split.row(), split.col(), chosenRow, c);
            } else {
                b.connect(chosenRow, c - 1, chosenRow, c);
            }
        }
        b.setBlock(chosenRow, outCol, outEid, Fm9GridModel.labelFor(outEid, catalog));
        if (span == 0) {
            b.connect(split.row(), split.col(), chosenRow, outCol);
        } else {
            b.connect(chosenRow, outCol - 1, chosenRow, outCol);
        }
        return SolveResult.success(b.build(), Set.of());
    }

    private static SolveResult applyExtraInput(
            Fm9GridModel current,
            ExtraInputSpec ei,
            Fm9UnifiedCatalog catalog,
            InstanceAllocator allocator
    ) {
        int inEid = allocator.allocate(ei.input(), "extra_inputs");
        List<Integer> eids = new ArrayList<>();
        for (BlockRef ref : ei.blocks()) {
            eids.add(allocator.allocate(ref, "extra_inputs"));
        }
        boolean hasMerge = ei.mergeInto() != null && !ei.mergeInto().family().isBlank();
        boolean hasOut = ei.output() != null && !ei.output().family().isBlank();
        if (!hasMerge && !hasOut) {
            return SolveResult.failure(List.of("extra_inputs for '" + ei.input().displayName()
                    + "' must specify either 'merge_into' or 'output'."));
        }

        GridCoord mergeCoord = null;
        int outEid = -1;
        int endCol;
        if (hasMerge) {
            Optional<GridCoord> mc = resolveOnGrid(current, ei.mergeInto(), catalog);
            if (mc.isEmpty()) {
                return SolveResult.failure(List.of("extra_inputs merge_into '" + ei.mergeInto().displayName()
                        + "' is not on the grid."));
            }
            mergeCoord = mc.get();
            endCol = mergeCoord.col() - 1;
        } else {
            outEid = allocator.allocate(ei.output(), "extra_inputs output");
            endCol = Fm9GridModel.COLS - 1;
        }
        if (!allocator.errors().isEmpty()) {
            return SolveResult.failure(allocator.errors());
        }

        int innerSpan = hasMerge ? (endCol) : (endCol - 1);
        if (eids.size() > innerSpan) {
            return SolveResult.failure(List.of("extra_inputs row has " + eids.size()
                    + " blocks but only " + innerSpan + " column(s) available."));
        }

        int chosenRow = findFreeRowInterval(current, 0, endCol, Fm9GridModel.SPINE_ROW);
        if (chosenRow < 0) {
            return SolveResult.failure(List.of("No free FM9 row available for extra input "
                    + ei.input().displayName() + "."));
        }

        Fm9GridModel.Builder b = current.toBuilder();
        b.setBlock(chosenRow, 0, inEid, Fm9GridModel.labelFor(inEid, catalog));
        int lastInnerCol = hasMerge ? endCol : (endCol - 1);
        for (int c = 1; c <= lastInnerCol; c++) {
            int k = c - 1;
            if (k < eids.size()) {
                int eid = eids.get(k);
                b.setBlock(chosenRow, c, eid, Fm9GridModel.labelFor(eid, catalog));
            } else {
                b.setShunt(chosenRow, c);
            }
            b.connect(chosenRow, c - 1, chosenRow, c);
        }
        if (hasMerge) {
            b.connect(chosenRow, lastInnerCol, mergeCoord.row(), mergeCoord.col());
        } else {
            b.setBlock(chosenRow, endCol, outEid, Fm9GridModel.labelFor(outEid, catalog));
            b.connect(chosenRow, lastInnerCol, chosenRow, endCol);
        }
        return SolveResult.success(b.build(), Set.of());
    }

    // ------------------------------------------------------------------
    // Internal Shifting & Row-Allocation Helpers
    // ------------------------------------------------------------------

    private static Fm9GridModel shiftRowRightAndInsert(
            Fm9GridModel current,
            int row,
            int insertCol,
            int rightShuntCol,
            int newEid,
            String newLabel
    ) {
        // Ensure no cross-row split/merge cables attach inside the shifted slice [insertCol..rightShuntCol]
        for (int c = insertCol; c <= rightShuntCol; c++) {
            if ((current.cellAt(row, c).inRowMask() & ~(1 << row)) != 0) {
                return null;
            }
            if (c < Fm9GridModel.COLS - 1) {
                for (int otherRow = 0; otherRow < Fm9GridModel.ROWS; otherRow++) {
                    if (otherRow != row && current.cellAt(otherRow, c + 1).hasIncomingFrom(row)) {
                        return null;
                    }
                }
            }
        }
        Fm9GridModel.Builder b = current.toBuilder();
        for (int c = rightShuntCol; c > insertCol; c--) {
            CellState prev = current.cellAt(row, c - 1);
            if (prev.shunt()) {
                b.setShunt(row, c);
            } else if (prev.isBlock()) {
                b.setBlock(row, c, prev.effectId(), prev.label());
            } else {
                b.clearCell(row, c, true);
            }
            b.connect(row, c - 1, row, c);
        }
        b.setBlock(row, insertCol, newEid, newLabel);
        if (insertCol > 0) {
            b.connect(row, insertCol - 1, row, insertCol);
        }
        return b.build();
    }

    private static Fm9GridModel shiftRowLeftAndInsert(
            Fm9GridModel current,
            int row,
            int leftShuntCol,
            int insertCol,
            int newEid,
            String newLabel
    ) {
        for (int c = leftShuntCol; c <= insertCol; c++) {
            if ((current.cellAt(row, c).inRowMask() & ~(1 << row)) != 0) {
                return null;
            }
            if (c < Fm9GridModel.COLS - 1) {
                for (int otherRow = 0; otherRow < Fm9GridModel.ROWS; otherRow++) {
                    if (otherRow != row && current.cellAt(otherRow, c + 1).hasIncomingFrom(row)) {
                        return null;
                    }
                }
            }
        }
        Fm9GridModel.Builder b = current.toBuilder();
        for (int c = leftShuntCol; c < insertCol; c++) {
            CellState nextCell = current.cellAt(row, c + 1);
            if (nextCell.shunt()) {
                b.setShunt(row, c);
            } else if (nextCell.isBlock()) {
                b.setBlock(row, c, nextCell.effectId(), nextCell.label());
            } else {
                b.clearCell(row, c, true);
            }
            b.connect(row, c, row, c + 1);
        }
        b.setBlock(row, insertCol, newEid, newLabel);
        return b.build();
    }

    private static void pruneOrphanedShunts(Fm9GridModel.Builder b) {
        boolean changed = true;
        while (changed) {
            changed = false;
            Fm9GridModel snap = b.build();
            for (int r = 0; r < Fm9GridModel.ROWS; r++) {
                for (int c = 0; c < Fm9GridModel.COLS; c++) {
                    CellState st = snap.cellAt(r, c);
                    if (!st.shunt()) {
                        continue;
                    }
                    boolean hasIn = !snap.incomingNeighbors(r, c).isEmpty();
                    boolean hasOut = !snap.outgoingNeighbors(r, c).isEmpty();
                    if (!hasIn || !hasOut) {
                        b.clearCell(r, c, false);
                        b.clearAllCablesAt(r, c);
                        changed = true;
                    }
                }
            }
        }
    }

    private static int findFreeRowInterval(Fm9GridModel grid, int fromCol, int toCol, int avoidRow) {
        // Prefer rows adjacent to avoidRow, falling back across all 6 FM9 rows
        List<Integer> order = new ArrayList<>(Fm9GridModel.ROWS);
        for (int delta : new int[] {-1, 1, -2, 2, -3, 3, 4, -4, 5, -5}) {
            int cand = avoidRow + delta;
            if (cand >= 0 && cand < Fm9GridModel.ROWS && !order.contains(cand)) {
                order.add(cand);
            }
        }
        for (int r : BRANCH_ROW_ORDER) {
            if (!order.contains(r)) {
                order.add(r);
            }
        }
        for (int r : order) {
            boolean free = true;
            for (int c = fromCol; c <= toCol; c++) {
                if (!grid.cellAt(r, c).isEmpty()) {
                    free = false;
                    break;
                }
            }
            if (free) {
                return r;
            }
        }
        return -1;
    }

    public static Optional<GridCoord> resolveOnGrid(Fm9GridModel grid, BlockRef ref, Fm9UnifiedCatalog catalog) {
        if (grid == null || ref == null || ref.family().isBlank()) {
            return Optional.empty();
        }
        Optional<BlockSpec> bOpt = catalog.block(ref.family());
        if (bOpt.isEmpty()) {
            return Optional.empty();
        }
        BlockSpec b = bOpt.get();
        if (ref.instance() > 0) {
            int eid = b.effectIdForInstance(ref.instance()).orElse(-1);
            return eid > 0 ? grid.findEffectId(eid) : Optional.empty();
        }
        for (int eid : b.effectIds()) {
            Optional<GridCoord> c = grid.findEffectId(eid);
            if (c.isPresent()) {
                return c;
            }
        }
        return Optional.empty();
    }

    private static Optional<Integer> findFamilyCol(Fm9GridModel grid, String family, Fm9UnifiedCatalog catalog) {
        return resolveOnGrid(grid, new BlockRef(family, 1), catalog).map(GridCoord::col);
    }

    private static int firstFreeInstance(Fm9GridModel grid, BlockSpec spec) {
        for (int i = 1; i <= spec.maxInstances(); i++) {
            int eid = spec.effectIdForInstance(i).orElse(-1);
            if (eid > 0 && grid.findEffectId(eid).isEmpty()) {
                return i;
            }
        }
        return spec.maxInstances() + 1;
    }

    private static boolean isParallelWetCapable(int effectId, Fm9UnifiedCatalog catalog) {
        return catalog.routingProfileByEffectId(effectId)
                .map(BlockRoutingProfile::parallelWetCapable)
                .orElse(false);
    }

    private static final class InstanceAllocator {
        private final Fm9UnifiedCatalog catalog;
        private final List<String> errors;
        private final Map<String, Set<Integer>> usedInstances = new HashMap<>();
        private final Set<Integer> usedEffectIds = new LinkedHashSet<>();

        InstanceAllocator(Fm9UnifiedCatalog catalog, List<String> errors) {
            this.catalog = catalog;
            this.errors = errors;
        }

        static InstanceAllocator seededFromGrid(Fm9GridModel grid, Fm9UnifiedCatalog catalog, List<String> errors) {
            InstanceAllocator a = new InstanceAllocator(catalog, errors);
            for (int eid : grid.occupiedBlockEffectIds()) {
                catalog.blockByEffectId(eid).ifPresent(b -> a.markUsed(b.family(), b.instanceForEffectId(eid), eid));
            }
            return a;
        }

        void markUsed(String family, int inst, int eid) {
            usedInstances.computeIfAbsent(family, k -> new LinkedHashSet<>()).add(inst);
            usedEffectIds.add(eid);
        }

        List<String> errors() {
            return errors;
        }

        int allocate(BlockRef ref, String where) {
            Optional<BlockSpec> bOpt = catalog.block(ref.family());
            if (bOpt.isEmpty()) {
                errors.add("Unknown FM9 block '" + ref.family() + "' in " + where + ".");
                return -1;
            }
            BlockSpec b = bOpt.get();
            if ("CONTROLLERS".equals(b.family())) {
                errors.add("CONTROLLERS cannot be placed on the routing grid (" + where + ").");
                return -1;
            }
            Set<Integer> used = usedInstances.computeIfAbsent(b.family(), k -> new LinkedHashSet<>());
            int inst = ref.instance();
            if (inst <= 0) {
                for (int cand = 1; cand <= b.maxInstances(); cand++) {
                    if (!used.contains(cand)) {
                        inst = cand;
                        break;
                    }
                }
                if (inst <= 0) {
                    errors.add("Topology exceeds FM9 instance limit for " + b.family()
                            + " (max " + b.maxInstances() + " on FM9) at " + where + ".");
                    return -1;
                }
            } else {
                if (inst > b.maxInstances()) {
                    errors.add(b.family() + " instance " + inst + " exceeds FM9 max " + b.maxInstances()
                            + " at " + where + ".");
                    return -1;
                }
                if (used.contains(inst)) {
                    errors.add("Duplicate placement of " + b.family() + " " + inst + " at " + where + ".");
                    return -1;
                }
            }
            int eid = b.effectIdForInstance(inst).orElse(-1);
            if (eid < 0) {
                errors.add("No hardware effectId for " + b.family() + " " + inst + ".");
                return -1;
            }
            used.add(inst);
            usedEffectIds.add(eid);
            return eid;
        }
    }
}
