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
 * <p>Empirically tuned to real FM9 FW 13.00 SysEx laws (where {@code 0x01 0x32} cannot create
 * multiple shunts):
 * <ul>
 *   <li><b>Declarative topologies ({@link #solveFullTopology}):</b> packs {@code INPUT 1 -> stages -> OUTPUT 1}
 *       (and any {@code extra_outputs} / {@code extra_inputs}) into consecutive columns with
 *       <b>zero trailing shunts</b>. Ragged parallel lanes automatically bridge via unused unity
 *       {@code VOLPAN} pass-through hops ({@code VOLPAN 4..1}) so every fan-out and rejoin obeys
 *       Fractal's column-stepped {@code dstCol == srcCol + 1} cable law without inventing unbuildable shunts.</li>
 *   <li><b>Surgical grid edits:</b> {@link #applyInsertBlock}, {@link #applyRemoveBlock},
 *       {@link #applyMoveBlock}, and {@link #applyAddParallelBranch} over any existing live grid —
 *       reusing existing shunts when present, shifting into trailing empty columns on compact chains,
 *       and compacting rows on removals/moves with zero new shunts.</li>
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

    /**
     * @param parallelWetEffectIds     blocks placed on a lane that was declared wet-only (and that has no amp or
     *                                 cab of its own). Whether each one really has to be 100% wet is decided
     *                                 from the finished grid by the plan validator.
     * @param warnings                 things the caller should tell the user about a layout that was accepted
     * @param autoPassThroughEffectIds unused {@code VOLPAN} blocks automatically inserted as unity stereo
     *                                 pass-through hops to bridge ragged parallel columns without shunts
     */
    public record SolveResult(
            boolean ok,
            Fm9GridModel grid,
            Set<Integer> parallelWetEffectIds,
            List<String> errors,
            List<String> warnings,
            Set<Integer> autoPassThroughEffectIds
    ) {
        public SolveResult {
            parallelWetEffectIds = parallelWetEffectIds == null ? Set.of() : Set.copyOf(parallelWetEffectIds);
            errors = errors == null ? List.of() : List.copyOf(errors);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
            autoPassThroughEffectIds = autoPassThroughEffectIds == null ? Set.of() : Set.copyOf(autoPassThroughEffectIds);
        }

        public SolveResult(
                boolean ok,
                Fm9GridModel grid,
                Set<Integer> parallelWetEffectIds,
                List<String> errors,
                List<String> warnings
        ) {
            this(ok, grid, parallelWetEffectIds, errors, warnings, Set.of());
        }

        public static SolveResult success(Fm9GridModel grid, Set<Integer> parallelWetIds) {
            return new SolveResult(true, grid, parallelWetIds, List.of(), List.of(), Set.of());
        }

        public static SolveResult success(Fm9GridModel grid, Set<Integer> parallelWetIds, List<String> warnings) {
            return new SolveResult(true, grid, parallelWetIds, List.of(), warnings, Set.of());
        }

        public static SolveResult success(
                Fm9GridModel grid,
                Set<Integer> parallelWetIds,
                List<String> warnings,
                Set<Integer> autoPassThroughIds
        ) {
            return new SolveResult(true, grid, parallelWetIds, List.of(), warnings, autoPassThroughIds);
        }

        public static SolveResult failure(List<String> errors) {
            return new SolveResult(false, null, Set.of(), errors, List.of(), Set.of());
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

        // Build compact 6x14 grid (zero trailing shunts; ragged parallel lanes bridge via unity VOLPAN hops)
        Fm9GridModel.Builder b = new Fm9GridModel.Builder();
        Set<Integer> parallelWetIds = new LinkedHashSet<>();
        Set<Integer> autoPassThroughIds = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();

        // Place root input at (SPINE_ROW, 0)
        b.setBlock(Fm9GridModel.SPINE_ROW, 0, rootEid, Fm9GridModel.labelFor(rootEid, catalog));
        List<GridCoord> prevEnds = List.of(new GridCoord(Fm9GridModel.SPINE_ROW, 0));

        int col = 1;
        for (int s = 0; s < rawStages.size(); s++) {
            StageSpec st = rawStages.get(s);
            List<List<Integer>> laneEids = stageLaneEids.get(s);
            int span = st.span();
            boolean[] wetLane = wetLanes(st, laneEids, s + 1, catalog, warnings);
            int[] rows = assignStageRows(st, wetLane);

            List<GridCoord> stageStarts = new ArrayList<>();
            List<GridCoord> stageEnds = new ArrayList<>();

            for (int l = 0; l < st.lanes().size(); l++) {
                int row = rows[l];
                List<Integer> eids = laneEids.get(l);
                for (int k = 0; k < span; k++) {
                    int c = col + k;
                    if (k < eids.size()) {
                        int eid = eids.get(k);
                        b.setBlock(row, c, eid, Fm9GridModel.labelFor(eid, catalog));
                        if (wetLane[l] && isParallelWetCapable(eid, catalog)) {
                            parallelWetIds.add(eid);
                        }
                    } else {
                        // Bridge ragged parallel lane with an unused unity VOLPAN pass-through hop
                        // (FM9 FW 13.00 cannot insert multiple shunts via SysEx 0x01 0x32).
                        int hopEid = allocatePassThroughHop(
                                allocator, catalog, autoPassThroughIds, warnings,
                                "stage #" + (s + 1) + " lane #" + (l + 1) + " (row R" + (row + 1) + ")");
                        if (hopEid < 0) {
                            errors.add("FM9 cannot insert multiple shunts via SysEx, and all 4 VOLPAN pass-through "
                                    + "blocks are in use (stage #" + (s + 1) + " lane #" + (l + 1) + "). "
                                    + "Balance parallel lane lengths so shorter lanes match the stage span.");
                        } else {
                            b.setBlock(row, c, hopEid, Fm9GridModel.labelFor(hopEid, catalog));
                        }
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

        // Place terminalOutput/FBSEND immediately at column `col` (compact, zero trailing shunts!)
        b.setBlock(Fm9GridModel.SPINE_ROW, col, termEid, Fm9GridModel.labelFor(termEid, catalog));
        for (GridCoord from : prevEnds) {
            b.connect(from.row(), from.col(), Fm9GridModel.SPINE_ROW, col);
        }

        Fm9GridModel current = b.build();

        // Apply any additional declarative parallelBranches (including nested splits!).
        // The allocator reports into `errors` itself, so a failed step's messages are added only once.
        for (ParallelBranchSpec branch : spec.parallelBranches()) {
            SolveResult brRes = applyAddParallelBranch(current, branch, catalog, allocator);
            if (!brRes.ok()) {
                addDistinct(errors, brRes.errors());
            } else {
                current = brRes.grid();
                parallelWetIds.addAll(brRes.parallelWetEffectIds());
                autoPassThroughIds.addAll(brRes.autoPassThroughEffectIds());
                warnings.addAll(brRes.warnings());
            }
        }

        // Apply extra_outputs (e.g., OUTPUT 2 stage amp tap / Wet-Dry-Wet)
        for (ExtraOutputSpec eo : spec.extraOutputs()) {
            SolveResult eoRes = applyExtraOutput(current, eo, catalog, allocator);
            if (!eoRes.ok()) {
                addDistinct(errors, eoRes.errors());
            } else {
                current = eoRes.grid();
            }
        }

        // Apply extra_inputs (e.g., INPUT 2 piezo/4CM or FBRETURN 1 row-wrap!)
        for (ExtraInputSpec ei : spec.extraInputs()) {
            SolveResult eiRes = applyExtraInput(current, ei, catalog, allocator);
            if (!eiRes.ok()) {
                addDistinct(errors, eiRes.errors());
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
        return SolveResult.success(current, parallelWetIds, warnings, autoPassThroughIds);
    }

    /**
     * Which lanes of a stage are wet-only lanes: the ones declared so, except that
     * <ul>
     *   <li>a stage always keeps one lane for the dry signal, even when every lane was declared wet-only
     *       (a lane without any time/mod block is preferred, else the first lane);</li>
     *   <li>a lane with its own amp or cab is a second voice and is never a wet-only lane.</li>
     * </ul>
     */
    private static boolean[] wetLanes(
            StageSpec stage,
            List<List<Integer>> laneEids,
            int stageNumber,
            Fm9UnifiedCatalog catalog,
            List<String> warnings
    ) {
        List<LaneSpec> lanes = stage.lanes();
        boolean[] wet = new boolean[lanes.size()];
        if (lanes.size() < 2) {
            return wet;
        }
        boolean anyDry = false;
        for (int i = 0; i < lanes.size(); i++) {
            wet[i] = lanes.get(i).wetOnly();
            anyDry |= !wet[i];
        }
        if (!anyDry) {
            int carrier = 0;
            for (int i = 0; i < lanes.size(); i++) {
                if (laneEids.get(i).stream().noneMatch(eid -> isParallelWetCapable(eid, catalog))) {
                    carrier = i;
                    break;
                }
            }
            wet[carrier] = false;
            warnings.add("Stage #" + stageNumber + " declares every lane wet-only, which would leave no dry signal: "
                    + "lane #" + (carrier + 1) + " is kept as the dry lane.");
        }
        for (int i = 0; i < lanes.size(); i++) {
            if (wet[i] && laneEids.get(i).stream().anyMatch(eid -> isAmpOrCab(eid, catalog))) {
                wet[i] = false;
                String kept = laneEids.get(i).stream()
                        .filter(eid -> isParallelWetCapable(eid, catalog))
                        .map(eid -> Fm9GridModel.labelFor(eid, catalog))
                        .collect(java.util.stream.Collectors.joining(", "));
                if (!kept.isEmpty()) {
                    warnings.add("Stage #" + stageNumber + " lane #" + (i + 1) + " has its own amp or cab, so it is a "
                            + "second voice rather than a wet-only lane: " + kept + " keeps its own Mix.");
                }
            }
        }
        return wet;
    }

    private static int[] assignStageRows(StageSpec stage, boolean[] wetLane) {
        List<LaneSpec> lanes = stage.lanes();
        // The first lane that carries the dry signal goes on SPINE_ROW.
        int spineLane = 0;
        for (int i = 0; i < lanes.size(); i++) {
            if (!wetLane[i]) {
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

    private static void addDistinct(List<String> into, List<String> more) {
        for (String m : more) {
            if (!into.contains(m)) {
                into.add(m);
            }
        }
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

        boolean hasAfter = afterRef != null && !afterRef.family().isBlank();
        boolean hasBefore = beforeRef != null && !beforeRef.family().isBlank();
        Optional<GridCoord> afterCoord = hasAfter ? resolveOnGrid(current, afterRef, catalog) : Optional.empty();
        Optional<GridCoord> beforeCoord = hasBefore ? resolveOnGrid(current, beforeRef, catalog) : Optional.empty();
        if (hasAfter && afterCoord.isEmpty()) {
            return SolveResult.failure(List.of("insert_block 'after' target '" + afterRef.displayName()
                    + "' is not currently on the FM9 grid."));
        }
        if (hasBefore && beforeCoord.isEmpty()) {
            return SolveResult.failure(List.of("insert_block 'before' target '" + beforeRef.displayName()
                    + "' is not currently on the FM9 grid."));
        }

        String label = Fm9GridModel.labelFor(eid, catalog);
        String what = spec.family() + " " + inst;
        Insertion insertion = new Insertion(current, eid, label);

        if (hasAfter && hasBefore) {
            return insertBetween(insertion, what, afterRef, afterCoord.get(), beforeRef, beforeCoord.get());
        }
        if (hasAfter) {
            Fm9GridModel placed = insertion.directlyAfter(afterCoord.get());
            return placed != null
                    ? SolveResult.success(placed, Set.of())
                    : SolveResult.failure(List.of(noRoomMessage(what, "after", afterRef, afterCoord.get())));
        }
        if (hasBefore) {
            Fm9GridModel placed = insertion.directlyBefore(beforeCoord.get());
            return placed != null
                    ? SolveResult.success(placed, Set.of())
                    : SolveResult.failure(List.of(noRoomMessage(what, "before", beforeRef, beforeCoord.get())));
        }
        return insertByPosition(insertion, what, position, catalog);
    }

    /** Both anchors given: the block has to end up behind {@code after} and in front of {@code before}. */
    private static SolveResult insertBetween(
            Insertion insertion,
            String what,
            BlockRef afterRef,
            GridCoord after,
            BlockRef beforeRef,
            GridCoord before
    ) {
        Fm9GridModel grid = insertion.grid;
        String contradiction = "insert_block cannot place " + what + " after " + afterRef.displayName()
                + " (" + after.displayTag() + ") and before " + beforeRef.displayName() + " (" + before.displayTag()
                + "): " + beforeRef.displayName() + " is not downstream of " + afterRef.displayName()
                + ". Give one anchor, or two that are in signal order.";
        if (after.equals(before) || isDownstream(grid, before, after)) {
            return SolveResult.failure(List.of(contradiction));
        }
        if (!isDownstream(grid, after, before)) {
            return SolveResult.failure(List.of("insert_block cannot place " + what + " after "
                    + afterRef.displayName() + " and before " + beforeRef.displayName()
                    + ": no cable path leads from one to the other. Give one anchor."));
        }

        // A free slot strictly between the two on their shared row, nearest the 'after' anchor.
        if (after.row() == before.row() && isRowRun(grid, after.row(), after.col(), before.col())) {
            for (int c = after.col() + 1; c < before.col(); c++) {
                if (c >= 1 && c <= Fm9GridModel.COLS - 2 && grid.cellAt(after.row(), c).shunt()) {
                    return SolveResult.success(insertion.place(after.row(), c), Set.of());
                }
            }
            Fm9GridModel placed = insertion.directlyAfter(after);
            if (placed == null) {
                placed = insertion.directlyBefore(before);
            }
            return placed != null
                    ? SolveResult.success(placed, Set.of())
                    : SolveResult.failure(List.of(noRoomMessage(what, "after", afterRef, after)));
        }

        // Anchors on different rows: the 'before' anchor names the lane; the result must still be downstream of 'after'.
        Fm9GridModel placed = insertion.directlyBefore(before);
        if (placed != null) {
            GridCoord afterNow = placed.findEffectId(grid.cellAt(after.row(), after.col()).effectId()).orElse(after);
            GridCoord newBlock = placed.findEffectId(insertion.effectId).orElseThrow();
            if (isDownstream(placed, afterNow, newBlock)) {
                return SolveResult.success(placed, Set.of());
            }
        }
        placed = insertion.directlyAfter(after);
        return placed != null
                ? SolveResult.success(placed, Set.of())
                : SolveResult.failure(List.of(noRoomMessage(what, "before", beforeRef, before)));
    }

    /** No anchor: place by {@code position} ("pre" = in front of the amp, "post" = behind the cab, else anywhere). */
    private static SolveResult insertByPosition(
            Insertion insertion,
            String what,
            String position,
            Fm9UnifiedCatalog catalog
    ) {
        Fm9GridModel current = insertion.grid;
        String pos = position == null ? "any" : position.strip().toLowerCase(Locale.ROOT);
        Optional<GridCoord> amp = resolveOnGrid(current, new BlockRef("AMP", 1), catalog);
        Optional<GridCoord> cab = resolveOnGrid(current, new BlockRef("CAB", 1), catalog);

        int targetRow = Fm9GridModel.SPINE_ROW;
        int minCol = 1;
        int maxCol = Fm9GridModel.COLS - 2;
        if ("pre".equals(pos)) {
            targetRow = amp.map(GridCoord::row).orElse(targetRow);
            maxCol = Math.max(1, amp.map(GridCoord::col).orElse(5) - 1);
        } else if ("post".equals(pos)) {
            GridCoord anchor = cab.or(() -> amp).orElse(null);
            targetRow = anchor != null ? anchor.row() : targetRow;
            int afterCol = cab.map(GridCoord::col).orElse(amp.map(c -> c.col()).orElse(5));
            minCol = Math.min(Fm9GridModel.COLS - 2, afterCol + 1);
        }

        // 1. A free shunt inside the window that already carries the row's signal.
        for (int c = minCol; c <= maxCol; c++) {
            if (insertion.isSignalShunt(targetRow, c)) {
                return SolveResult.success(insertion.place(targetRow, c), Set.of());
            }
        }
        // 2. Make room next to the amp or cab.
        Fm9GridModel placed = null;
        if ("pre".equals(pos) && amp.isPresent()) {
            placed = insertion.directlyBefore(amp.get());
        } else if ("post".equals(pos) && cab.or(() -> amp).isPresent()) {
            placed = insertion.directlyAfter(cab.or(() -> amp).get());
        }
        if (placed != null) {
            return SolveResult.success(placed, Set.of());
        }
        // 3. "any": any shunt on the row that carries signal.
        if (!"pre".equals(pos) && !"post".equals(pos)) {
            for (int c = 1; c <= Fm9GridModel.COLS - 2; c++) {
                if (insertion.isSignalShunt(targetRow, c)) {
                    return SolveResult.success(insertion.place(targetRow, c), Set.of());
                }
            }
        }
        return SolveResult.failure(List.of("No free shunt slot or shiftable space on Row R" + (targetRow + 1)
                + " to insert " + what + ". Remove an unused block or move an effect into a parallel branch."));
    }

    private static String noRoomMessage(String what, String side, BlockRef anchorRef, GridCoord anchor) {
        return "Cannot insert " + what + " directly " + side + " " + anchorRef.displayName() + " ("
                + anchor.displayTag() + "): the neighbouring cell is taken and the row has no free shunt to shift "
                + "into without re-routing a split or a merge. Remove an unused block on that row, pick another "
                + "anchor, or rebuild the chain with set_topology.";
    }

    /**
     * Puts one new block next to an anchor without changing what feeds what.
     *
     * <p>Cables belong to cells, so sliding a run of blocks one cell sideways along its row keeps every
     * cable in place. That is only the same signal chain when no cable from another row enters or leaves
     * the cells that slide, which is what the two {@code find…Shunt} scans check.
     */
    private static final class Insertion {
        private static final int FIRST_COL = 1;
        private static final int LAST_COL = Fm9GridModel.COLS - 2;

        private final Fm9GridModel grid;
        private final int effectId;
        private final String label;

        Insertion(Fm9GridModel grid, int effectId, String label) {
            this.grid = grid;
            this.effectId = effectId;
            this.label = label;
        }

        Fm9GridModel place(int row, int col) {
            return grid.toBuilder().setBlock(row, col, effectId, label).build();
        }

        boolean isSignalShunt(int row, int col) {
            CellState cell = grid.cellAt(row, col);
            return cell.shunt() && cell.inRowMask() != 0 && !grid.outgoingNeighbors(row, col).isEmpty();
        }

        /** The new block directly behind {@code anchor} on its row, or null when that cannot be done. */
        Fm9GridModel directlyAfter(GridCoord anchor) {
            int row = anchor.row();
            int next = anchor.col() + 1;
            boolean rowContinues = next <= Fm9GridModel.COLS - 1
                    && !grid.cellAt(row, next).isEmpty()
                    && grid.cellAt(row, next).hasIncomingFrom(row);
            boolean freeNext = rowContinues && next <= LAST_COL && grid.cellAt(row, next).shunt();

            // 1. The next cell is a free shunt fed only by the anchor: take it.
            if (freeNext && !hasCrossRowIn(row, next)) {
                return place(row, next);
            }
            // 2. Make room: slide what follows to the right, or the anchor and what precedes it to the left.
            int rightShunt = rowContinues && next <= LAST_COL && !freeNext ? findRightShunt(row, next, false) : -1;
            boolean anchorAlsoFeedsOtherRows = rowContinues && hasCrossRowOut(row, anchor.col());
            int leftShunt = anchor.col() >= FIRST_COL && anchor.col() <= LAST_COL && !anchorAlsoFeedsOtherRows
                    ? findLeftShunt(row, anchor.col(), true) : -1;
            int rightMoves = rightShunt < 0 ? Integer.MAX_VALUE : rightShunt - next;
            int leftMoves = leftShunt < 0 ? Integer.MAX_VALUE : anchor.col() - leftShunt;
            if (rightShunt >= 0 && rightMoves <= leftMoves) {
                return shiftRightInto(row, next, rightShunt);
            }
            if (leftShunt >= 0) {
                return shiftLeftInto(row, leftShunt, anchor.col());
            }
            // 3. The next cell is a shunt where other rows merge in: the block then sits behind that merge.
            if (freeNext) {
                return place(row, next);
            }
            return null;
        }

        /** The new block directly in front of {@code anchor} on its row, or null when that cannot be done. */
        Fm9GridModel directlyBefore(GridCoord anchor) {
            int row = anchor.row();
            int prev = anchor.col() - 1;
            boolean rowFed = prev >= 0
                    && grid.cellAt(row, anchor.col()).hasIncomingFrom(row)
                    && !grid.cellAt(row, prev).isEmpty();
            boolean freePrev = rowFed && prev >= FIRST_COL && grid.cellAt(row, prev).shunt();

            // 1. The cell in front is a free shunt that feeds only the anchor: take it.
            if (freePrev && !hasCrossRowOut(row, prev)) {
                return place(row, prev);
            }
            // 2. Make room: slide what precedes to the left, or the anchor and what follows it to the right.
            int leftShunt = rowFed && prev >= FIRST_COL && !freePrev ? findLeftShunt(row, prev, false) : -1;
            boolean anchorAlsoFedByOtherRows = rowFed && hasCrossRowIn(row, anchor.col());
            int rightShunt = anchor.col() >= FIRST_COL && anchor.col() <= LAST_COL && !anchorAlsoFedByOtherRows
                    ? findRightShunt(row, anchor.col(), true) : -1;
            int leftMoves = leftShunt < 0 ? Integer.MAX_VALUE : prev - leftShunt;
            int rightMoves = rightShunt < 0 ? Integer.MAX_VALUE : rightShunt - anchor.col();
            if (leftShunt >= 0 && leftMoves <= rightMoves) {
                return shiftLeftInto(row, leftShunt, prev);
            }
            if (rightShunt >= 0) {
                return shiftRightInto(row, anchor.col(), rightShunt);
            }
            // 3. The cell in front is a shunt that also feeds other rows: the block then sits in front of that split.
            if (freePrev) {
                return place(row, prev);
            }
            return null;
        }

        /**
         * The nearest free slot at or right of {@code fromCol} that the blocks in {@code [fromCol, slot)}
         * can slide into, or -1: either an existing shunt ({@code <= LAST_COL}) or an empty trailing cell
         * right past the end of a compact row (allowing {@code OUTPUT 1} to slide right with zero shunts!).
         * Cables from other rows may enter at {@code fromCol} only when the new block is meant to take
         * over everything that feeds the block now there.
         */
        private int findRightShunt(int row, int fromCol, boolean newBlockTakesOverInputsAtFrom) {
            for (int c = fromCol; c < Fm9GridModel.COLS; c++) {
                CellState cell = grid.cellAt(row, c);
                if (cell.isEmpty()) {
                    // Compact zero-shunt row: we can slide [fromCol .. c - 1] right into empty cell c!
                    return c > fromCol ? c : -1;
                }
                if (c > fromCol && !cell.hasIncomingFrom(row)) {
                    return -1; // the row's chain ends before a free cell is reached
                }
                if (hasCrossRowIn(row, c) && !(c == fromCol && newBlockTakesOverInputsAtFrom)) {
                    return -1; // a merge here would end up feeding a different block
                }
                if (cell.shunt() && c <= LAST_COL) {
                    return c == fromCol ? -1 : c;
                }
                if (hasCrossRowOut(row, c)) {
                    return -1; // a split here would end up tapping a different block
                }
            }
            return -1;
        }

        /**
         * The nearest shunt left of {@code toCol} that the blocks in {@code (shunt, toCol]} can slide into, or -1.
         * Cables to other rows may leave {@code toCol} only when the new block is meant to take over everything
         * the block now there feeds.
         */
        private int findLeftShunt(int row, int toCol, boolean newBlockTakesOverOutputsAtTo) {
            for (int c = toCol; c >= FIRST_COL; c--) {
                CellState cell = grid.cellAt(row, c);
                if (cell.isEmpty()) {
                    return -1;
                }
                boolean crossOut = hasCrossRowOut(row, c);
                if (cell.shunt()) {
                    return (c == toCol || crossOut) ? -1 : c;
                }
                if (crossOut && !(c == toCol && newBlockTakesOverOutputsAtTo)) {
                    return -1;
                }
                if (hasCrossRowIn(row, c) || !cell.hasIncomingFrom(row)) {
                    return -1;
                }
            }
            return -1;
        }

        /** Slides the cells in {@code [fromCol, targetCol)} one column right and puts the new block at {@code fromCol}. */
        private Fm9GridModel shiftRightInto(int row, int fromCol, int targetCol) {
            Fm9GridModel.Builder b = grid.toBuilder();
            boolean targetWasEmpty = grid.cellAt(row, targetCol).isEmpty();
            for (int c = targetCol; c > fromCol; c--) {
                copyContent(b, row, c - 1, c);
            }
            if (targetWasEmpty && targetCol > 0) {
                b.connect(row, targetCol - 1, row, targetCol);
            }
            b.setBlock(row, fromCol, effectId, label);
            return b.build();
        }

        /** Slides the cells in {@code (shuntCol, toCol]} one column left and puts the new block at {@code toCol}. */
        private Fm9GridModel shiftLeftInto(int row, int shuntCol, int toCol) {
            Fm9GridModel.Builder b = grid.toBuilder();
            for (int c = shuntCol; c < toCol; c++) {
                copyContent(b, row, c + 1, c);
            }
            b.setBlock(row, toCol, effectId, label);
            return b.build();
        }

        /** Copies what a cell holds, not its cables: those stay with the destination cell. */
        private void copyContent(Fm9GridModel.Builder b, int row, int fromCol, int toCol) {
            CellState from = grid.cellAt(row, fromCol);
            if (from.shunt()) {
                b.setShunt(row, toCol);
            } else {
                b.setBlock(row, toCol, from.effectId(), from.label());
            }
        }

        private boolean hasCrossRowIn(int row, int col) {
            return (grid.cellAt(row, col).inRowMask() & ~(1 << row)) != 0;
        }

        private boolean hasCrossRowOut(int row, int col) {
            if (col >= Fm9GridModel.COLS - 1) {
                return false;
            }
            for (int other = 0; other < Fm9GridModel.ROWS; other++) {
                if (other != row && grid.cellAt(other, col + 1).hasIncomingFrom(row)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** True when every cell in {@code (fromCol, toCol]} on the row is occupied and fed by its left neighbour. */
    private static boolean isRowRun(Fm9GridModel grid, int row, int fromCol, int toCol) {
        for (int c = fromCol + 1; c <= toCol; c++) {
            CellState cell = grid.cellAt(row, c);
            if (cell.isEmpty() || !cell.hasIncomingFrom(row)) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when {@code to} is the next block behind {@code from}: a cable path leads from one to the
     * other with nothing but shunts in between.
     */
    public static boolean isNextBlockBehind(Fm9GridModel grid, GridCoord from, GridCoord to) {
        if (grid == null || from == null || to == null || from.equals(to)) {
            return false;
        }
        Set<GridCoord> seen = new LinkedHashSet<>();
        List<GridCoord> frontier = new ArrayList<>();
        frontier.add(from);
        seen.add(from);
        while (!frontier.isEmpty()) {
            List<GridCoord> next = new ArrayList<>();
            for (GridCoord cur : frontier) {
                for (GridCoord out : grid.outgoingNeighbors(cur.row(), cur.col())) {
                    if (out.equals(to)) {
                        return true;
                    }
                    if (grid.cellAt(out.row(), out.col()).shunt() && seen.add(out)) {
                        next.add(out);
                    }
                }
            }
            frontier = next;
        }
        return false;
    }

    /** True when a cable path leads from {@code from} to {@code to}. */
    private static boolean isDownstream(Fm9GridModel grid, GridCoord from, GridCoord to) {
        if (from.equals(to)) {
            return false;
        }
        Set<GridCoord> seen = new LinkedHashSet<>();
        List<GridCoord> frontier = new ArrayList<>();
        frontier.add(from);
        seen.add(from);
        while (!frontier.isEmpty()) {
            List<GridCoord> next = new ArrayList<>();
            for (GridCoord cur : frontier) {
                if (grid.cellAt(cur.row(), cur.col()).isEmpty()) {
                    continue;
                }
                for (GridCoord out : grid.outgoingNeighbors(cur.row(), cur.col())) {
                    if (out.equals(to)) {
                        return true;
                    }
                    if (!grid.cellAt(out.row(), out.col()).isEmpty() && seen.add(out)) {
                        next.add(out);
                    }
                }
            }
            frontier = next;
        }
        return false;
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

        if (!bridgeWithShunt || !hasUpstream || !hasDownstream) {
            next.clearCell(coord.row(), coord.col(), false);
            next.clearAllCablesAt(coord.row(), coord.col());
            pruneOrphanedShunts(next);
            return SolveResult.success(next.build(), Set.of());
        }

        // Real FM9 FW 13.00 cannot create new shunts reliably via 0x01 0x32: bridge by compacting
        // blocks left (or upstream blocks right if a parallel split sits downstream), falling back to
        // a unity VOLPAN pass-through hop only when locked between cross-row cables on both sides.
        Fm9GridModel compactedDown = tryCompactDownstreamLeft(current, coord);
        if (compactedDown != null) {
            return SolveResult.success(compactedDown, Set.of());
        }
        Fm9GridModel compactedUp = tryCompactUpstreamRight(current, coord);
        if (compactedUp != null) {
            return SolveResult.success(compactedUp, Set.of());
        }

        // Locked between cross-row splits/merges on both sides: insert an unused unity VOLPAN hop
        List<String> allocErrs = new ArrayList<>();
        InstanceAllocator allocator = InstanceAllocator.seededFromGrid(current, catalog, allocErrs);
        Set<Integer> autoPassThrough = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();
        int hopEid = allocatePassThroughHop(
                allocator, catalog, autoPassThrough, warnings,
                "bridging removed " + target.displayName() + " at " + coord.displayTag());
        if (hopEid > 0) {
            next.setBlock(coord.row(), coord.col(), hopEid, Fm9GridModel.labelFor(hopEid, catalog));
            return SolveResult.success(next.build(), Set.of(), warnings, autoPassThrough);
        }
        return SolveResult.failure(List.of("Cannot remove " + target.displayName() + " at " + coord.displayTag()
                + " without breaking parallel splits/merges (FM9 cannot insert shunts via SysEx and all 4 VOLPAN "
                + "pass-through blocks are in use). Rebuild the layout with set_topology or pass bridge_with_shunt=false."));
    }

    /**
     * Compacts the contiguous single-row run strictly to the right of {@code removed} left by 1 column
     * (dropping any shunts along that clean tail so zero new shunts are created), or returns {@code null}
     * if cross-row splits/merges prevent shifting.
     */
    private static Fm9GridModel tryCompactDownstreamLeft(Fm9GridModel grid, GridCoord removed) {
        int r = removed.row();
        int c = removed.col();
        if (hasCrossRowOutStatic(grid, r, c)) {
            return null;
        }
        int endCol = c;
        for (int k = c + 1; k < Fm9GridModel.COLS; k++) {
            CellState cell = grid.cellAt(r, k);
            if (cell.isEmpty() || !cell.hasIncomingFrom(r)) {
                break;
            }
            if (hasCrossRowInStatic(grid, r, k) || hasCrossRowOutStatic(grid, r, k)) {
                return null;
            }
            endCol = k;
        }
        if (endCol <= c) {
            return null;
        }
        List<CellState> blocks = new ArrayList<>();
        for (int k = c + 1; k <= endCol; k++) {
            CellState cell = grid.cellAt(r, k);
            if (cell.isBlock()) {
                blocks.add(cell);
            }
        }
        if (blocks.isEmpty()) {
            return null;
        }
        Fm9GridModel.Builder b = grid.toBuilder();
        for (int i = 0; i < blocks.size(); i++) {
            CellState blk = blocks.get(i);
            int dstCol = c + i;
            b.setBlock(r, dstCol, blk.effectId(), blk.label());
            if (i > 0) {
                b.connect(r, dstCol - 1, r, dstCol);
            }
        }
        for (int k = c + blocks.size(); k <= endCol; k++) {
            b.clearCell(r, k, false);
            b.clearAllCablesAt(r, k);
        }
        return b.build();
    }

    /**
     * Compacts the contiguous single-row run strictly to the left of {@code removed} right into
     * {@code removed} (dropping any shunts along that clean head so zero new shunts are created),
     * preserving all outgoing cables from {@code removed} (including downstream splits).
     */
    private static Fm9GridModel tryCompactUpstreamRight(Fm9GridModel grid, GridCoord removed) {
        int r = removed.row();
        int c = removed.col();
        if (hasCrossRowInStatic(grid, r, c)) {
            return null;
        }
        int startCol = c;
        for (int k = c - 1; k >= 0; k--) {
            CellState cell = grid.cellAt(r, k);
            if (cell.isEmpty() || !grid.cellAt(r, k + 1).hasIncomingFrom(r)) {
                break;
            }
            if (hasCrossRowInStatic(grid, r, k) || hasCrossRowOutStatic(grid, r, k)) {
                return null;
            }
            startCol = k;
        }
        if (startCol >= c) {
            return null;
        }
        // The head of the run must not have incoming cables from col - 1
        if (grid.cellAt(r, startCol).inRowMask() != 0) {
            return null;
        }
        List<CellState> blocks = new ArrayList<>();
        for (int k = startCol; k < c; k++) {
            CellState cell = grid.cellAt(r, k);
            if (cell.isBlock()) {
                blocks.add(cell);
            }
        }
        if (blocks.isEmpty()) {
            return null;
        }
        Fm9GridModel.Builder b = grid.toBuilder();
        int firstDst = c - blocks.size() + 1;
        for (int k = startCol; k < firstDst; k++) {
            b.clearCell(r, k, false);
            b.clearAllCablesAt(r, k);
        }
        // Clear incoming cables into firstDst since it is now the row head
        b.setInRowMask(r, firstDst, 0);
        for (int i = 0; i < blocks.size(); i++) {
            CellState blk = blocks.get(i);
            int dstCol = firstDst + i;
            b.setBlock(r, dstCol, blk.effectId(), blk.label());
            if (i > 0) {
                b.connect(r, dstCol - 1, r, dstCol);
            }
        }
        return b.build();
    }

    private static boolean hasCrossRowInStatic(Fm9GridModel grid, int row, int col) {
        return (grid.cellAt(row, col).inRowMask() & ~(1 << row)) != 0;
    }

    private static boolean hasCrossRowOutStatic(Fm9GridModel grid, int row, int col) {
        if (col >= Fm9GridModel.COLS - 1) {
            return false;
        }
        for (int other = 0; other < Fm9GridModel.ROWS; other++) {
            if (other != row && grid.cellAt(other, col + 1).hasIncomingFrom(row)) {
                return true;
            }
        }
        return false;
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
        BlockRef self = new BlockRef(spec.get().family(), inst);
        boolean hasAfter = afterRef != null && !afterRef.family().isBlank();
        boolean hasBefore = beforeRef != null && !beforeRef.family().isBlank();
        if (!hasAfter && !hasBefore) {
            return SolveResult.failure(List.of("move_block for " + self.displayName()
                    + " needs an 'after' or a 'before' block to move it next to."));
        }
        for (BlockRef anchor : new BlockRef[] {hasAfter ? afterRef : null, hasBefore ? beforeRef : null}) {
            if (anchor != null && resolveOnGrid(current, anchor, catalog).filter(oldCoord.get()::equals).isPresent()) {
                return SolveResult.failure(List.of("Cannot move " + self.displayName() + " next to itself."));
            }
        }
        // Step 1: vacate old slot cleanly (shunt-free compaction!)
        SolveResult removed = applyRemoveBlock(current, self, true, catalog);
        if (!removed.ok()) {
            return removed;
        }
        // Step 2: insert directly next to the anchor
        SolveResult inserted = applyInsertBlock(removed.grid(), self, afterRef, beforeRef, "any", catalog);
        if (!inserted.ok()) {
            return inserted;
        }
        Set<Integer> hops = new LinkedHashSet<>(removed.autoPassThroughEffectIds());
        hops.addAll(inserted.autoPassThroughEffectIds());
        List<String> warns = new ArrayList<>(removed.warnings());
        warns.addAll(inserted.warnings());
        return SolveResult.success(inserted.grid(), inserted.parallelWetEffectIds(), warns, hops);
    }

    public static SolveResult applyAddParallelBranch(
            Fm9GridModel current,
            ParallelBranchSpec branch,
            Fm9UnifiedCatalog catalog
    ) {
        // The allocator's own messages are picked up by the private overload below.
        InstanceAllocator allocator = InstanceAllocator.seededFromGrid(current, catalog, new ArrayList<>());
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

        // Resolve/allocate branch block effectIds (allow moving an existing on-grid block shunt-free!)
        Fm9GridModel working = current;
        List<Integer> branchEids = new ArrayList<>(branch.blocks().size());
        Set<Integer> autoPassThroughIds = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();
        int allocatorErrorsBefore = allocator.errors().size();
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
                if (branchEids.contains(eid)) {
                    errors.add(ref.displayName() + " is listed twice in the same parallel branch.");
                    continue;
                }
                // If already on grid on another row, vacate its old slot shunt-free!
                Optional<GridCoord> existing = working.findEffectId(eid);
                if (existing.isPresent()) {
                    GridCoord curSplit = resolveOnGrid(working, branch.splitFrom(), catalog).orElse(split);
                    GridCoord curMerge = resolveOnGrid(working, branch.mergeInto(), catalog).orElse(merge);
                    if (existing.get().equals(curSplit) || existing.get().equals(curMerge)) {
                        errors.add(ref.displayName() + " is this branch's own split or merge point and cannot also "
                                + "sit on the branch.");
                        continue;
                    }
                    // If the block already sits on an off-spine parallel branch row, vacate it without
                    // leaving a bare dry-doubling bridge (and prune any orphaned VOLPAN hops on that row).
                    boolean onOffSpineBranch = existing.get().row() != curSplit.row()
                            && existing.get().row() != Fm9GridModel.SPINE_ROW;
                    SolveResult vacated = applyRemoveBlock(
                            working, new BlockRef(bs.family(), ref.instance()), !onOffSpineBranch, catalog);
                    if (!vacated.ok()) {
                        errors.addAll(vacated.errors());
                        continue;
                    }
                    working = onOffSpineBranch
                            ? pruneOrphanedBranchVolpans(vacated.grid(), existing.get().row(), catalog, allocator)
                            : vacated.grid();
                    autoPassThroughIds.addAll(vacated.autoPassThroughEffectIds());
                    warnings.addAll(vacated.warnings());
                    for (int hop : vacated.autoPassThroughEffectIds()) {
                        catalog.blockByEffectId(hop).ifPresent(hb ->
                                allocator.markUsed(hb.family(), hb.instanceForEffectId(hop), hop));
                    }
                } else {
                    allocator.markUsed(bs.family(), ref.instance(), eid);
                }
            } else {
                eid = allocator.allocate(ref, "parallel branch");
                if (eid <= 0) {
                    continue; // the allocator recorded why (unknown block, no free instance left, ...)
                }
            }
            branchEids.add(eid);
        }
        // A block that could not be resolved must fail the branch: placing the rest would leave a lane of
        // bare pass-throughs, which is a second copy of the dry signal around whatever sits between split and merge.
        List<String> allocatorErrors = allocator.errors();
        if (!errors.isEmpty() || allocatorErrors.size() > allocatorErrorsBefore
                || branchEids.size() != branch.blocks().size()) {
            List<String> all = new ArrayList<>(errors);
            addDistinct(all, allocatorErrors.subList(allocatorErrorsBefore, allocatorErrors.size()));
            if (all.isEmpty()) {
                all.add("Parallel branch " + branch.splitFrom().displayName() + " -> "
                        + branch.mergeInto().displayName() + " has a block that could not be placed.");
            }
            return SolveResult.failure(all);
        }

        // Re-resolve split & merge after any shunt-free compaction above
        split = resolveOnGrid(working, branch.splitFrom(), catalog).orElse(split);
        merge = resolveOnGrid(working, branch.mergeInto(), catalog).orElse(merge);
        span = merge.col() - split.col() - 1;

        // Compact any existing spine shunts between split and merge whenever the branch would otherwise
        // spend VOLPAN pass-through hops, keeping branches tight and preserving VOLPAN budget for sibling lanes.
        int freeHops = countFreeVolpanHops(allocator, catalog);
        if (span > branchEids.size() && split.row() == merge.row()) {
            Fm9GridModel tightened = tryCompactShuntsBetween(working, split, merge);
            if (tightened != null) {
                working = tightened;
                split = resolveOnGrid(working, branch.splitFrom(), catalog).orElse(split);
                merge = resolveOnGrid(working, branch.mergeInto(), catalog).orElse(merge);
                span = merge.col() - split.col() - 1;
            }
        }

        if (span < branchEids.size()) {
            return SolveResult.failure(List.of("Parallel branch needs " + branchEids.size()
                    + " column(s) between " + branch.splitFrom().displayName() + " (" + split.displayTag()
                    + ") and " + branch.mergeInto().displayName() + " (" + merge.displayTag()
                    + "), but only " + span + " column(s) remain."));
        }
        int neededHops = span - branchEids.size();
        if (neededHops > freeHops) {
            return SolveResult.failure(List.of("FM9 cannot insert multiple shunts via SysEx: parallel branch from "
                    + branch.splitFrom().displayName() + " (" + split.displayTag() + ") to "
                    + branch.mergeInto().displayName() + " (" + merge.displayTag() + ") spans " + span
                    + " column(s) for " + branchEids.size() + " block(s) (needs " + neededHops
                    + " pass-through hop(s), only " + freeHops + " unused VOLPAN block(s) available). "
                    + "Choose closer split_from/merge_into anchors (1..4 column span) or rebuild with set_topology."));
        }

        // Find a free row across [split.col + 1 .. merge.col - 1]
        int chosenRow = findFreeRowInterval(working, split.col() + 1, merge.col() - 1, split.row());
        if (chosenRow < 0) {
            return SolveResult.failure(List.of("All 6 FM9 grid rows are occupied across columns C"
                    + (split.col() + 2) + "..C" + merge.col() + "; cannot attach another parallel branch."));
        }

        // A branch with its own amp or cab is a second voice, not a wet-only lane.
        boolean ownVoice = branchEids.stream().anyMatch(eid -> isAmpOrCab(eid, catalog));
        Fm9GridModel.Builder b = working.toBuilder();
        Set<Integer> parallelWetIds = new LinkedHashSet<>();
        for (int k = 0; k < span; k++) {
            int c = split.col() + 1 + k;
            if (k < branchEids.size()) {
                int eid = branchEids.get(k);
                b.setBlock(chosenRow, c, eid, Fm9GridModel.labelFor(eid, catalog));
                if (branch.wetOnly() && !ownVoice && isParallelWetCapable(eid, catalog)) {
                    parallelWetIds.add(eid);
                }
            } else {
                int hopEid = allocatePassThroughHop(
                        allocator, catalog, autoPassThroughIds, warnings,
                        "parallel branch on row R" + (chosenRow + 1));
                b.setBlock(chosenRow, c, hopEid, Fm9GridModel.labelFor(hopEid, catalog));
            }
            if (k == 0) {
                b.connect(split.row(), split.col(), chosenRow, c);
            } else {
                b.connect(chosenRow, c - 1, chosenRow, c);
            }
        }
        b.connect(chosenRow, merge.col() - 1, merge.row(), merge.col());
        if (branch.wetOnly() && ownVoice) {
            String kept = branchEids.stream()
                    .filter(eid -> isParallelWetCapable(eid, catalog))
                    .map(eid -> Fm9GridModel.labelFor(eid, catalog))
                    .collect(java.util.stream.Collectors.joining(", "));
            if (!kept.isEmpty()) {
                warnings.add("The branch from " + branch.splitFrom().displayName() + " has its own amp or cab, so it "
                        + "is a second voice rather than a wet-only lane: " + kept + " keeps its own Mix.");
            }
        }
        return SolveResult.success(b.build(), parallelWetIds, warnings, autoPassThroughIds);
    }

    /**
     * Compacts existing shunts out of a clean single-row tail starting after {@code split} through the
     * end of the row (when no cross-row cables interfere), bringing {@code merge} closer to {@code split}
     * without creating any new shunts.
     */
    private static Fm9GridModel tryCompactShuntsBetween(Fm9GridModel grid, GridCoord split, GridCoord merge) {
        int r = split.row();
        int endCol = split.col();
        boolean sawShunt = false;
        for (int k = split.col() + 1; k < Fm9GridModel.COLS; k++) {
            CellState cell = grid.cellAt(r, k);
            if (cell.isEmpty() || !cell.hasIncomingFrom(r)) {
                break;
            }
            if (hasCrossRowInStatic(grid, r, k) || hasCrossRowOutStatic(grid, r, k)) {
                return null;
            }
            if (cell.shunt() && k < merge.col()) {
                sawShunt = true;
            }
            endCol = k;
        }
        if (!sawShunt || endCol < merge.col()) {
            return null;
        }
        List<CellState> blocks = new ArrayList<>();
        for (int k = split.col() + 1; k <= endCol; k++) {
            CellState cell = grid.cellAt(r, k);
            if (cell.isBlock()) {
                blocks.add(cell);
            }
        }
        Fm9GridModel.Builder b = grid.toBuilder();
        for (int i = 0; i < blocks.size(); i++) {
            CellState blk = blocks.get(i);
            int dstCol = split.col() + 1 + i;
            b.setBlock(r, dstCol, blk.effectId(), blk.label());
            b.connect(r, dstCol - 1, r, dstCol);
        }
        for (int k = split.col() + 1 + blocks.size(); k <= endCol; k++) {
            b.clearCell(r, k, false);
            b.clearAllCablesAt(r, k);
        }
        return b.build();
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
        int outCol = split.col() + 1 + eo.blocks().size();
        if (outCol >= Fm9GridModel.COLS) {
            return SolveResult.failure(List.of("extra_outputs row needs " + (eo.blocks().size() + 1)
                    + " columns after " + split.displayTag() + ", exceeding C14."));
        }

        String outFamily = catalog.block(eo.output().family()).map(BlockSpec::family).orElse("");
        if (!"OUTPUT".equals(outFamily) && !"FBSEND".equals(outFamily)) {
            return SolveResult.failure(List.of("extra_outputs 'output' must be an OUTPUT (or FBSEND) block, got '"
                    + eo.output().displayName() + "'."));
        }
        int allocatorErrorsBefore = allocator.errors().size();
        int outEid = allocator.allocate(eo.output(), "extra_outputs");
        List<Integer> eids = new ArrayList<>();
        for (BlockRef ref : eo.blocks()) {
            eids.add(allocator.allocate(ref, "extra_outputs"));
        }
        if (allocator.errors().size() > allocatorErrorsBefore) {
            return SolveResult.failure(new ArrayList<>(
                    allocator.errors().subList(allocatorErrorsBefore, allocator.errors().size())));
        }

        int chosenRow = findFreeRowInterval(current, split.col() + 1, outCol, split.row());
        if (chosenRow < 0) {
            errors.add("No free FM9 row available for extra output " + eo.output().displayName() + ".");
            return SolveResult.failure(errors);
        }

        // Pack extra output compactly right after split_from (zero trailing shunts!)
        Fm9GridModel.Builder b = current.toBuilder();
        for (int k = 0; k < eids.size(); k++) {
            int c = split.col() + 1 + k;
            int eid = eids.get(k);
            b.setBlock(chosenRow, c, eid, Fm9GridModel.labelFor(eid, catalog));
            if (k == 0) {
                b.connect(split.row(), split.col(), chosenRow, c);
            } else {
                b.connect(chosenRow, c - 1, chosenRow, c);
            }
        }
        b.setBlock(chosenRow, outCol, outEid, Fm9GridModel.labelFor(outEid, catalog));
        if (eids.isEmpty()) {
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
        String inFamily = catalog.block(ei.input().family()).map(BlockSpec::family).orElse("");
        if (!"INPUT".equals(inFamily) && !"FBRETURN".equals(inFamily)) {
            return SolveResult.failure(List.of("extra_inputs 'input' must be an INPUT (or FBRETURN) block, got '"
                    + ei.input().displayName() + "'."));
        }
        int allocatorErrorsBefore = allocator.errors().size();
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
        int startCol;
        int endCol;
        if (hasMerge) {
            Optional<GridCoord> mc = resolveOnGrid(current, ei.mergeInto(), catalog);
            if (mc.isEmpty()) {
                return SolveResult.failure(List.of("extra_inputs merge_into '" + ei.mergeInto().displayName()
                        + "' is not on the grid."));
            }
            mergeCoord = mc.get();
            // Right-align INPUT -> blocks directly before mergeCoord (zero shunts!)
            endCol = mergeCoord.col() - 1;
            startCol = endCol - eids.size();
            if (startCol < 0) {
                return SolveResult.failure(List.of("extra_inputs row has " + eids.size()
                        + " block(s) plus input, exceeding " + mergeCoord.col()
                        + " column(s) before " + ei.mergeInto().displayName() + "."));
            }
        } else {
            outEid = allocator.allocate(ei.output(), "extra_inputs output");
            startCol = 0;
            endCol = 1 + eids.size();
            if (endCol >= Fm9GridModel.COLS) {
                return SolveResult.failure(List.of("extra_inputs row needs " + (endCol + 1)
                        + " columns, exceeding FM9's 14-column grid."));
            }
        }
        if (allocator.errors().size() > allocatorErrorsBefore) {
            return SolveResult.failure(new ArrayList<>(
                    allocator.errors().subList(allocatorErrorsBefore, allocator.errors().size())));
        }

        int chosenRow = findFreeRowInterval(current, startCol, endCol, Fm9GridModel.SPINE_ROW);
        if (chosenRow < 0) {
            return SolveResult.failure(List.of("No free FM9 row available for extra input "
                    + ei.input().displayName() + "."));
        }

        Fm9GridModel.Builder b = current.toBuilder();
        b.setBlock(chosenRow, startCol, inEid, Fm9GridModel.labelFor(inEid, catalog));
        for (int k = 0; k < eids.size(); k++) {
            int c = startCol + 1 + k;
            int eid = eids.get(k);
            b.setBlock(chosenRow, c, eid, Fm9GridModel.labelFor(eid, catalog));
            b.connect(chosenRow, c - 1, chosenRow, c);
        }
        if (hasMerge) {
            b.connect(chosenRow, endCol, mergeCoord.row(), mergeCoord.col());
        } else {
            b.setBlock(chosenRow, endCol, outEid, Fm9GridModel.labelFor(outEid, catalog));
            b.connect(chosenRow, endCol - 1, chosenRow, endCol);
        }
        return SolveResult.success(b.build(), Set.of());
    }

    private static int countFreeVolpanHops(InstanceAllocator allocator, Fm9UnifiedCatalog catalog) {
        Optional<BlockSpec> volOpt = catalog.block("VOLPAN");
        if (volOpt.isEmpty()) {
            return 0;
        }
        BlockSpec vol = volOpt.get();
        int free = 0;
        for (int inst = vol.maxInstances(); inst >= 1; inst--) {
            if (!allocator.isUsed("VOLPAN", inst)) {
                free++;
            }
        }
        return free;
    }

    /**
     * Allocates the highest-numbered unused {@code VOLPAN} instance ({@code 4 -> 3 -> 2 -> 1}) as a
     * unity stereo pass-through bridge so we never steal a player's {@code VOLPAN 1} pedal.
     */
    private static int allocatePassThroughHop(
            InstanceAllocator allocator,
            Fm9UnifiedCatalog catalog,
            Set<Integer> autoPassThroughEids,
            List<String> warnings,
            String where
    ) {
        Optional<BlockSpec> volOpt = catalog.block("VOLPAN");
        if (volOpt.isEmpty()) {
            return -1;
        }
        BlockSpec vol = volOpt.get();
        for (int inst = vol.maxInstances(); inst >= 1; inst--) {
            if (!allocator.isUsed("VOLPAN", inst)) {
                int eid = vol.effectIdForInstance(inst).orElse(-1);
                if (eid > 0) {
                    allocator.markUsed("VOLPAN", inst, eid);
                    autoPassThroughEids.add(eid);
                    warnings.add("Placed unity Vol/Pan " + inst + " as a stereo pass-through hop for " + where
                            + " (FM9 cannot insert multiple shunts via SysEx).");
                    return eid;
                }
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // Internal Shifting & Row-Allocation Helpers
    // ------------------------------------------------------------------

    /**
     * After removing a block from an off-spine parallel row, clears any now-orphaned {@code VOLPAN}
     * pass-through hops left on that row (0 incoming or 0 outgoing cables) and returns them to {@code allocator}.
     */
    private static Fm9GridModel pruneOrphanedBranchVolpans(
            Fm9GridModel grid,
            int row,
            Fm9UnifiedCatalog catalog,
            InstanceAllocator allocator
    ) {
        Fm9GridModel.Builder b = grid.toBuilder();
        boolean changed = true;
        while (changed) {
            changed = false;
            Fm9GridModel snap = b.build();
            for (int c = 0; c < Fm9GridModel.COLS; c++) {
                CellState st = snap.cellAt(row, c);
                if (!st.isBlock()) {
                    continue;
                }
                Optional<BlockSpec> spec = catalog.blockByEffectId(st.effectId());
                if (spec.isEmpty() || !"VOLPAN".equals(spec.get().family())) {
                    continue;
                }
                boolean hasIn = !snap.incomingNeighbors(row, c).isEmpty();
                boolean hasOut = !snap.outgoingNeighbors(row, c).isEmpty();
                if (!hasIn || !hasOut) {
                    b.clearCell(row, c, false);
                    b.clearAllCablesAt(row, c);
                    allocator.release("VOLPAN", spec.get().instanceForEffectId(st.effectId()), st.effectId());
                    changed = true;
                }
            }
        }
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

    private static boolean isAmpOrCab(int effectId, Fm9UnifiedCatalog catalog) {
        String family = catalog.blockByEffectId(effectId).map(BlockSpec::family).orElse("");
        return "AMP".equals(family) || "CAB".equals(family);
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

        boolean isUsed(String family, int inst) {
            return usedInstances.getOrDefault(family, Set.of()).contains(inst);
        }

        void release(String family, int inst, int eid) {
            Set<Integer> s = usedInstances.get(family);
            if (s != null) {
                s.remove(inst);
            }
            usedEffectIds.remove(eid);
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
