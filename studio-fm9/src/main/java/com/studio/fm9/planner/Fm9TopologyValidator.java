package com.studio.fm9.planner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.IoBehavior;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;

/**
 * Total-collector electrical, musical, and DSP validator for proposed FM9 {@code 6 × 14}
 * routing topologies (Decision D2):
 * <ol>
 *   <li><b>Signal Continuity &amp; Reachability:</b> BFS from {@code INPUT}/{@code FBRETURN}
 *       (including semantic {@code FBSEND k -> FBRETURN k} row-wrap jumps) verifying every
 *       {@code OUTPUT} is reachable and zero blocks are orphaned.</li>
 *   <li><b>Parallel wet-only guard:</b> {@link #decideWetOnly} follows the dry signal through the
 *       graph and names the blocks that must be 100% wet because dry signal passes through them
 *       <em>and</em> around them. It only ever names blocks the plan placed (or that are wet-only
 *       already), never a lane that carries its own amp or cab, and never the last dry route to an
 *       output.</li>
 *   <li><b>Stereo / Mono-Summing Order Guard:</b> Blocks {@code ENHANCER} upstream of mono-summing
 *       {@code AMP}; emits amber warnings for stereo time/mod effects upstream of {@code AMP}/{@code DRIVE}.</li>
 *   <li><b>FM9 Instance &amp; DSP CPU Budget Guard:</b> Blocks {@code > 80%} estimated DSP load
 *       (naming the heaviest blocks for {@code RepairLoop}); warns at {@code 72..80%}.</li>
 * </ol>
 */
public final class Fm9TopologyValidator {

    private static final Set<String> STEREO_WARN_FAMILIES = Set.of(
            "DELAY", "REVERB", "MULTITAP", "PLEX", "MEGATAP", "TENTAP", "CHORUS"
    );

    /** A block whose Mix is at or above this passes no dry signal. */
    public static final double WET_ONLY_MIX_PCT = 99.0;

    /** Key of the DSP-load fault in {@link TopologyAudit#faultKeys()}. */
    public static final String FAULT_CPU = "cpu";

    /**
     * @param faultKeys one key per entry of {@code blockingErrors}, in the same order. A key names the
     *                  fault and the block it is about, not the cell the block sits in, so a fault can be
     *                  recognised as the same one before and after a plan has moved things around.
     */
    public record TopologyAudit(
            List<String> blockingErrors,
            List<String> warnings,
            Set<Integer> parallelWetEffectIds,
            double estimatedCpuPct,
            List<String> faultKeys
    ) {
        public TopologyAudit {
            blockingErrors = blockingErrors == null ? List.of() : List.copyOf(blockingErrors);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
            parallelWetEffectIds = parallelWetEffectIds == null ? Set.of() : Set.copyOf(parallelWetEffectIds);
            faultKeys = faultKeys == null || faultKeys.size() != blockingErrors.size()
                    ? blockingErrors
                    : List.copyOf(faultKeys);
        }

        public TopologyAudit(
                List<String> blockingErrors,
                List<String> warnings,
                Set<Integer> parallelWetEffectIds,
                double estimatedCpuPct
        ) {
            this(blockingErrors, warnings, parallelWetEffectIds, estimatedCpuPct, null);
        }

        public boolean ok() {
            return blockingErrors.isEmpty();
        }
    }

    private Fm9TopologyValidator() {
    }

    public static TopologyAudit audit(
            Fm9GridModel grid,
            Fm9UnifiedCatalog catalog,
            Map<Integer, String> reverbQualities
    ) {
        List<String> errors = new ArrayList<>();
        List<String> faultKeys = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (grid == null || catalog == null) {
            return new TopologyAudit(List.of(), List.of(), Set.of(), 0.0);
        }
        BiConsumer<String, String> fault = (key, message) -> {
            faultKeys.add(key);
            errors.add(message);
        };

        // Index sources, sinks, FBSEND->FBRETURN semantic jumps, and duplicate/instance checks
        List<GridCoord> inputSources = new ArrayList<>();
        List<GridCoord> outputSinks = new ArrayList<>();
        Map<String, Integer> countByFamily = new LinkedHashMap<>();

        for (CellState cell : grid.allCells()) {
            if (!cell.isBlock()) {
                continue;
            }
            Optional<BlockSpec> specOpt = catalog.blockByEffectId(cell.effectId());
            if (specOpt.isEmpty()) {
                continue;
            }
            BlockSpec b = specOpt.get();
            countByFamily.merge(b.family(), 1, Integer::sum);
            switch (b.family()) {
                case "INPUT" -> inputSources.add(cell.coord());
                case "OUTPUT" -> outputSinks.add(cell.coord());
                default -> { }
            }
        }

        // Check maxInstances per family
        for (Map.Entry<String, Integer> e : countByFamily.entrySet()) {
            catalog.block(e.getKey()).ifPresent(b -> {
                if (e.getValue() > b.maxInstances()) {
                    fault.accept("max-instances:" + b.family(), "Grid places " + e.getValue() + " " + b.family()
                            + " blocks, exceeding FM9 hardware max of " + b.maxInstances() + ".");
                }
            });
        }

        if (inputSources.isEmpty()) {
            fault.accept("no-input", "Topology has no INPUT block on the routing grid.");
        }
        if (outputSinks.isEmpty()) {
            fault.accept("no-output", "Topology has no OUTPUT block on the routing grid.");
        }

        // Build semantic forward adjacency (physical column-stepped cables + FBSEND k -> FBRETURN k)
        SignalGraph graph = SignalGraph.of(grid, catalog);
        Map<GridCoord, List<GridCoord>> forward = graph.forward;
        Map<GridCoord, List<GridCoord>> reverse = graph.reverse;

        // 1. Signal Continuity & Reachability
        Set<GridCoord> reachableFromInput = bfs(inputSources, forward);
        Set<GridCoord> canReachOutput = bfs(outputSinks, reverse);

        for (GridCoord out : outputSinks) {
            if (!reachableFromInput.contains(out)) {
                CellState outCell = grid.cellAt(out.row(), out.col());
                fault.accept("output-silent:" + outCell.effectId(), outCell.label() + " at " + out.displayTag()
                        + " has NO connected signal path from any INPUT block (would output silence).");
            }
        }

        for (CellState cell : grid.allCells()) {
            if (!cell.isBlock()) {
                continue;
            }
            Optional<BlockSpec> specOpt = catalog.blockByEffectId(cell.effectId());
            if (specOpt.isEmpty()) {
                continue;
            }
            String fam = specOpt.get().family();
            GridCoord coord = cell.coord();
            if ("INPUT".equals(fam) || "OUTPUT".equals(fam) || "CONTROLLERS".equals(fam)) {
                continue;
            }
            boolean hasIn = !reverse.getOrDefault(coord, List.of()).isEmpty();
            boolean hasOut = !forward.getOrDefault(coord, List.of()).isEmpty();
            if (!hasIn && !"FBRETURN".equals(fam)) {
                fault.accept("orphaned:" + cell.effectId(), cell.label() + " at " + coord.displayTag()
                        + " is orphaned (0 incoming cables — receives silence).");
            } else if (!reachableFromInput.contains(coord)) {
                fault.accept("unreachable:" + cell.effectId(), cell.label() + " at " + coord.displayTag()
                        + " is unreachable from any INPUT block.");
            }
            if (!hasOut && !"FBSEND".equals(fam) && !"LOOPER".equals(fam)) {
                fault.accept("dead-end:" + cell.effectId(), cell.label() + " at " + coord.displayTag()
                        + " is a dead end (0 outgoing cables — never reaches OUTPUT).");
            } else if (!canReachOutput.contains(coord) && !"LOOPER".equals(fam)) {
                fault.accept("no-path-to-output:" + cell.effectId(), cell.label() + " at " + coord.displayTag()
                        + " has no connected path to any OUTPUT block.");
            }
        }

        // 2. Blocks on a branch row that pass dry signal alongside another dry path (structure only: every
        //    block is taken to pass dry, as nothing is known here about its Mix).
        Set<Integer> parallelWetEffectIds = new LinkedHashSet<>(
                decideWetOnly(graph, WetGuardRequest.structureOnly()).leakingDry());

        // 3. Stereo / Mono-Summing Order Guard
        checkStereoOrdering(grid, reverse, catalog, fault, warnings);

        // 4. FM9 3-Core DSP CPU Budget Guard
        double cpuPct = catalog.estimateDspLoadPct(grid.occupiedBlockEffectIds(), reverbQualities);
        if (cpuPct > catalog.cpuCeilingPct()) {
            String heaviest = grid.occupiedBlockEffectIds().stream()
                    .map(eid -> {
                        String lbl = Fm9GridModel.labelFor(eid, catalog);
                        double w = catalog.routingProfileByEffectId(eid)
                                .map(BlockRoutingProfile::fm9CpuWeightPct).orElse(2.0);
                        return Map.entry(lbl, w);
                    })
                    .sorted(Comparator.<Map.Entry<String, Double>>comparingDouble(Map.Entry::getValue).reversed())
                    .limit(4)
                    .map(e -> String.format(Locale.ROOT, "%s (~%.0f%%)", e.getKey(), e.getValue()))
                    .collect(Collectors.joining(", "));
            fault.accept(FAULT_CPU, String.format(Locale.ROOT,
                    "Estimated FM9 DSP load is %.1f%%, exceeding safe %.0f%% ceiling (FM9 mutes audio near 80-82%%). "
                            + "Heaviest blocks: %s. Remove a heavy block or lower Reverb Quality.",
                    cpuPct, catalog.cpuCeilingPct(), heaviest));
        } else if (cpuPct >= catalog.cpuWarningPct()) {
            warnings.add(String.format(Locale.ROOT,
                    "Estimated FM9 DSP load is %.1f%% (approaching %.0f%% ceiling).",
                    cpuPct, catalog.cpuCeilingPct()));
        }

        return new TopologyAudit(errors, warnings, parallelWetEffectIds, cpuPct, faultKeys);
    }

    // ------------------------------------------------------------------
    // Parallel wet-only guard
    // ------------------------------------------------------------------

    /**
     * What a plan did that matters to the wet-only guard.
     *
     * @param declaredWetOnly  blocks the plan put on a lane it declared wet-only
     * @param placedByPlan     blocks the plan inserted or moved without declaring a lane role
     * @param wetOnlyBeforePlan blocks that are already 100% wet on the live rig
     * @param mixPctAfterPlan  each block's Mix once the plan has run, where it is known: the plan's own
     *                         write, else the live value. A block missing here is taken to pass dry signal.
     */
    public record WetGuardRequest(
            Set<Integer> declaredWetOnly,
            Set<Integer> placedByPlan,
            Set<Integer> wetOnlyBeforePlan,
            Map<Integer, Double> mixPctAfterPlan
    ) {
        public WetGuardRequest {
            declaredWetOnly = declaredWetOnly == null ? Set.of() : Set.copyOf(declaredWetOnly);
            placedByPlan = placedByPlan == null ? Set.of() : Set.copyOf(placedByPlan);
            wetOnlyBeforePlan = wetOnlyBeforePlan == null ? Set.of() : Set.copyOf(wetOnlyBeforePlan);
            mixPctAfterPlan = mixPctAfterPlan == null ? Map.of() : Map.copyOf(mixPctAfterPlan);
        }

        /** Nothing placed, nothing known about any Mix: the grid is judged by its shape alone. */
        public static WetGuardRequest structureOnly() {
            return new WetGuardRequest(Set.of(), Set.of(), Set.of(), Map.of());
        }
    }

    /**
     * @param mustBeWetOnly blocks that have to be 100% wet, in signal order. Includes blocks that already are.
     * @param leakingDry    blocks on a branch row that pass dry signal alongside another dry path and that
     *                      the plan neither placed nor found wet-only: an existing condition, to be reported
     * @param notes         why a block that looked like a candidate was left alone
     */
    public record WetGuardDecision(
            List<Integer> mustBeWetOnly,
            List<Integer> leakingDry,
            List<String> notes
    ) {
        public WetGuardDecision {
            mustBeWetOnly = mustBeWetOnly == null ? List.of() : List.copyOf(mustBeWetOnly);
            leakingDry = leakingDry == null ? List.of() : List.copyOf(leakingDry);
            notes = notes == null ? List.of() : List.copyOf(notes);
        }
    }

    /**
     * Decides which blocks must be 100% wet so that the dry signal is not doubled.
     *
     * <p>A block doubles the dry signal when dry signal arrives at it, leaves it, and meets dry signal
     * that went around it. Blocks are visited in signal order and each decision feeds the next, so:
     * <ul>
     *   <li>a block behind (or in front of) a 100%-wet block on the same lane is left alone, because no
     *       dry signal gets through that lane any more;</li>
     *   <li>when every lane holds an effect and none was declared dry, the last lane visited is left to
     *       carry the dry signal: making a block wet-only is refused if it would take the dry signal away
     *       from an output that has it;</li>
     *   <li>a lane with its own amp or cab is a second voice, not a copy of the dry signal, and is skipped;</li>
     *   <li>a block the plan neither placed nor found wet-only is never named: it is listed in
     *       {@link WetGuardDecision#leakingDry()} instead.</li>
     * </ul>
     */
    public static WetGuardDecision decideWetOnly(
            Fm9GridModel grid,
            Fm9UnifiedCatalog catalog,
            WetGuardRequest request
    ) {
        if (grid == null || catalog == null) {
            return new WetGuardDecision(List.of(), List.of(), List.of());
        }
        return decideWetOnly(SignalGraph.of(grid, catalog), request == null ? WetGuardRequest.structureOnly() : request);
    }

    private static WetGuardDecision decideWetOnly(SignalGraph graph, WetGuardRequest request) {
        List<Integer> mustBeWetOnly = new ArrayList<>();
        List<Integer> leakingDry = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        if (graph.inputs.isEmpty() || graph.outputs.isEmpty()) {
            return new WetGuardDecision(mustBeWetOnly, leakingDry, notes);
        }

        // Blocks that let no dry signal through, as far as is known.
        Set<GridCoord> wetOnly = new HashSet<>();
        for (Map.Entry<Integer, Double> e : request.mixPctAfterPlan().entrySet()) {
            if (e.getValue() != null && e.getValue() >= WET_ONLY_MIX_PCT) {
                graph.grid.findEffectId(e.getKey()).ifPresent(wetOnly::add);
            }
        }

        for (CellState cell : graph.wetCapableBlocksInSignalOrder()) {
            int effectId = cell.effectId();
            GridCoord at = cell.coord();
            boolean declared = request.declaredWetOnly().contains(effectId);
            boolean placed = request.placedByPlan().contains(effectId);
            boolean wetBefore = request.wetOnlyBeforePlan().contains(effectId);

            // Judge this block as if it passed dry signal, whatever its own Mix is.
            Set<GridCoord> others = new HashSet<>(wetOnly);
            others.remove(at);
            Set<GridCoord> dryFromInputs = graph.reach(graph.inputs, others);
            if (!dryFromInputs.contains(at)) {
                continue; // no dry signal arrives here: something upstream on its lane is already wet-only
            }
            Set<GridCoord> othersAndThis = new HashSet<>(others);
            othersAndThis.add(at);
            Set<GridCoord> dryAround = graph.reach(graph.inputs, othersAndThis);
            Set<GridCoord> dryThrough = graph.reach(List.of(at), others);
            dryThrough.remove(at);
            boolean doubled = intersects(dryThrough, dryAround);

            if (graph.laneHasItsOwnAmpOrCab(at)) {
                continue; // a second voice, not a wet/dry pair
            }
            if (!doubled) {
                if (declared && intersects(dryThrough, graph.outputs)) {
                    notes.add(cell.label() + " was put on a lane declared wet-only, but no other path carries "
                            + "the dry signal past it, so it keeps its own Mix.");
                }
                continue;
            }
            if (!declared && !graph.isOnBranchRow(at)) {
                continue; // on the main row next to a branch: the branch is the wet side, not this block
            }
            if (!declared && !placed && !wetBefore) {
                if (!wetOnly.contains(at)) {
                    leakingDry.add(effectId);
                }
                continue;
            }
            // Never take the dry signal away from an output that has it.
            List<GridCoord> losingDry = new ArrayList<>();
            for (GridCoord out : graph.outputs) {
                if (dryFromInputs.contains(out) && !dryAround.contains(out)) {
                    losingDry.add(out);
                }
            }
            if (!losingDry.isEmpty()) {
                String outs = losingDry.stream()
                        .map(o -> graph.grid.cellAt(o.row(), o.col()).label())
                        .collect(Collectors.joining(", "));
                notes.add(cell.label() + " runs alongside a dry path but is also the only dry route to " + outs
                        + ", so it keeps its own Mix.");
                continue;
            }
            mustBeWetOnly.add(effectId);
            wetOnly.add(at);
        }
        return new WetGuardDecision(mustBeWetOnly, leakingDry, notes);
    }

    /**
     * True when the signal of some INPUT reaches some OUTPUT without passing through any of
     * {@code wetOnlyEffectIds}, i.e. the rig still carries dry guitar when those blocks are 100% wet.
     */
    public static boolean hasDryPath(Fm9GridModel grid, Fm9UnifiedCatalog catalog, Set<Integer> wetOnlyEffectIds) {
        if (grid == null || catalog == null) {
            return false;
        }
        SignalGraph graph = SignalGraph.of(grid, catalog);
        Set<GridCoord> blocked = new HashSet<>();
        if (wetOnlyEffectIds != null) {
            for (int effectId : wetOnlyEffectIds) {
                grid.findEffectId(effectId).ifPresent(blocked::add);
            }
        }
        return intersects(graph.reach(graph.inputs, blocked), graph.outputs);
    }

    /**
     * Shunt-only lanes that run alongside another path: each is a second copy of whatever enters it.
     * Returned as the cells of each lane, in signal order.
     */
    public static List<List<GridCoord>> bareParallelLanes(Fm9GridModel grid, Fm9UnifiedCatalog catalog) {
        if (grid == null || catalog == null) {
            return List.of();
        }
        SignalGraph graph = SignalGraph.of(grid, catalog);
        List<List<GridCoord>> lanes = new ArrayList<>();
        Set<GridCoord> seen = new HashSet<>();
        for (CellState cell : grid.allCells()) {
            if (!cell.shunt() || seen.contains(cell.coord())) {
                continue;
            }
            List<GridCoord> lane = graph.laneOf(cell.coord());
            seen.addAll(lane);
            boolean shuntsOnly = lane.stream().allMatch(c -> grid.cellAt(c.row(), c.col()).shunt());
            if (!shuntsOnly) {
                continue;
            }
            GridCoord first = lane.get(0);
            GridCoord last = lane.get(lane.size() - 1);
            List<GridCoord> entries = graph.reverse.getOrDefault(first, List.of());
            List<GridCoord> exits = graph.forward.getOrDefault(last, List.of());
            if (entries.isEmpty() || exits.isEmpty()) {
                continue; // not carrying signal anywhere
            }
            // Some entry must reach some exit without using this lane.
            Set<GridCoord> around = graph.reach(entries, new HashSet<>(lane));
            if (intersects(around, exits)) {
                lanes.add(lane);
            }
        }
        return lanes;
    }

    private static boolean intersects(Collection<GridCoord> a, Collection<GridCoord> b) {
        for (GridCoord c : b) {
            if (a.contains(c)) {
                return true;
            }
        }
        return false;
    }

    private static void checkStereoOrdering(
            Fm9GridModel grid,
            Map<GridCoord, List<GridCoord>> reverse,
            Fm9UnifiedCatalog catalog,
            BiConsumer<String, String> fault,
            List<String> warnings
    ) {
        for (CellState cell : grid.allCells()) {
            if (!cell.isBlock()) {
                continue;
            }
            Optional<BlockRoutingProfile> rp = catalog.routingProfileByEffectId(cell.effectId());
            if (rp.isEmpty() || rp.get().ioBehavior() != IoBehavior.MONO_SUM) {
                continue;
            }
            String monoFam = rp.get().family();
            if (!"AMP".equals(monoFam) && !"DRIVE".equals(monoFam)) {
                continue;
            }
            Set<GridCoord> upstream = bfs(List.of(cell.coord()), reverse);
            for (GridCoord up : upstream) {
                if (up.equals(cell.coord())) {
                    continue;
                }
                CellState upCell = grid.cellAt(up.row(), up.col());
                if (!upCell.isBlock()) {
                    continue;
                }
                String upFam = catalog.blockByEffectId(upCell.effectId()).map(BlockSpec::family).orElse("");
                if ("ENHANCER".equals(upFam) && "AMP".equals(monoFam)) {
                    fault.accept("stereo-into-mono:" + upCell.effectId() + ">" + cell.effectId(),
                            upCell.label() + " sits upstream of mono-summing " + cell.label()
                            + " — stereo Haas/width processing is destroyed or comb-filtered into mono by AMP. "
                            + "Move ENHANCER post-CAB.");
                } else if (STEREO_WARN_FAMILIES.contains(upFam)) {
                    warnings.add(upCell.label() + " sits upstream of mono-summing " + cell.label()
                            + " (stereo image will sum to mono; intentional only for pre-amp tape echo / shoegaze).");
                }
            }
        }
    }

    /**
     * The grid as a directed signal graph: one node per occupied cell, one edge per cable, plus the
     * jump from each {@code FBSEND k} to its {@code FBRETURN k}.
     */
    static final class SignalGraph {
        final Fm9GridModel grid;
        final Fm9UnifiedCatalog catalog;
        final Map<GridCoord, List<GridCoord>> forward;
        final Map<GridCoord, List<GridCoord>> reverse;
        final List<GridCoord> inputs;
        final List<GridCoord> outputs;

        private SignalGraph(
                Fm9GridModel grid,
                Fm9UnifiedCatalog catalog,
                Map<GridCoord, List<GridCoord>> forward,
                List<GridCoord> inputs,
                List<GridCoord> outputs
        ) {
            this.grid = grid;
            this.catalog = catalog;
            this.forward = forward;
            this.reverse = buildReverseGraph(forward);
            this.inputs = List.copyOf(inputs);
            this.outputs = List.copyOf(outputs);
        }

        static SignalGraph of(Fm9GridModel grid, Fm9UnifiedCatalog catalog) {
            List<GridCoord> inputs = new ArrayList<>();
            List<GridCoord> outputs = new ArrayList<>();
            Map<Integer, GridCoord> fbSendByInst = new HashMap<>();
            Map<Integer, GridCoord> fbReturnByInst = new HashMap<>();
            for (CellState cell : grid.allCells()) {
                if (!cell.isBlock()) {
                    continue;
                }
                Optional<BlockSpec> spec = catalog.blockByEffectId(cell.effectId());
                if (spec.isEmpty()) {
                    continue;
                }
                int inst = spec.get().instanceForEffectId(cell.effectId());
                switch (spec.get().family()) {
                    case "INPUT" -> inputs.add(cell.coord());
                    case "OUTPUT" -> outputs.add(cell.coord());
                    case "FBSEND" -> fbSendByInst.put(inst, cell.coord());
                    case "FBRETURN" -> fbReturnByInst.put(inst, cell.coord());
                    default -> { }
                }
            }

            Map<GridCoord, List<GridCoord>> fwd = new HashMap<>();
            for (Fm9GridModel.CableEdge e : grid.cableEdges()) {
                GridCoord src = new GridCoord(e.srcRow(), e.srcCol());
                GridCoord dst = new GridCoord(e.dstRow(), e.dstCol());
                // Only cables between occupied cells carry signal.
                if (!grid.cellAt(src.row(), src.col()).isEmpty()
                        && !grid.cellAt(dst.row(), dst.col()).isEmpty()) {
                    fwd.computeIfAbsent(src, k -> new ArrayList<>()).add(dst);
                }
            }
            for (Map.Entry<Integer, GridCoord> entry : fbSendByInst.entrySet()) {
                GridCoord ret = fbReturnByInst.get(entry.getKey());
                if (ret != null) {
                    fwd.computeIfAbsent(entry.getValue(), k -> new ArrayList<>()).add(ret);
                }
            }
            return new SignalGraph(grid, catalog, fwd, inputs, outputs);
        }

        /** Every node reachable from {@code starts} without entering a node in {@code blocked}. */
        Set<GridCoord> reach(Collection<GridCoord> starts, Set<GridCoord> blocked) {
            Set<GridCoord> visited = new HashSet<>();
            Queue<GridCoord> queue = new ArrayDeque<>();
            for (GridCoord s : starts) {
                if (s != null && !blocked.contains(s) && visited.add(s)) {
                    queue.add(s);
                }
            }
            while (!queue.isEmpty()) {
                GridCoord cur = queue.poll();
                for (GridCoord nxt : forward.getOrDefault(cur, List.of())) {
                    if (!blocked.contains(nxt) && visited.add(nxt)) {
                        queue.add(nxt);
                    }
                }
            }
            return visited;
        }

        /**
         * The lane a cell sits on: the unbranched run of cells through it, stopping short of the split that
         * feeds it and of the merge it ends in. In signal order.
         */
        List<GridCoord> laneOf(GridCoord at) {
            ArrayDeque<GridCoord> lane = new ArrayDeque<>();
            Set<GridCoord> seen = new HashSet<>();
            lane.add(at);
            seen.add(at);
            GridCoord cur = at;
            while (true) {
                List<GridCoord> preds = reverse.getOrDefault(cur, List.of());
                if (preds.size() != 1) {
                    break;
                }
                GridCoord p = preds.get(0);
                if (forward.getOrDefault(p, List.of()).size() != 1 || !seen.add(p)) {
                    break;
                }
                lane.addFirst(p);
                cur = p;
            }
            cur = at;
            while (true) {
                List<GridCoord> succs = forward.getOrDefault(cur, List.of());
                if (succs.size() != 1) {
                    break;
                }
                GridCoord n = succs.get(0);
                if (reverse.getOrDefault(n, List.of()).size() != 1 || !seen.add(n)) {
                    break;
                }
                lane.addLast(n);
                cur = n;
            }
            return List.copyOf(lane);
        }

        boolean laneHasItsOwnAmpOrCab(GridCoord at) {
            for (GridCoord c : laneOf(at)) {
                CellState st = grid.cellAt(c.row(), c.col());
                if (st.isBlock() && isAmpOrCab(st.effectId(), catalog)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * True when the cell is on a branch: of the nearest splits that feed a path around it, none is on
         * its row. The lane that continues a split's own row is taken to be the main one.
         */
        boolean isOnBranchRow(GridCoord at) {
            Set<GridCoord> downstream = reach(List.of(at), Set.of());
            downstream.remove(at);
            Set<GridCoord> seen = new HashSet<>();
            seen.add(at);
            List<GridCoord> layer = List.of(at);
            while (!layer.isEmpty()) {
                List<GridCoord> next = new ArrayList<>();
                for (GridCoord n : layer) {
                    for (GridCoord p : reverse.getOrDefault(n, List.of())) {
                        if (seen.add(p)) {
                            next.add(p);
                        }
                    }
                }
                List<GridCoord> splits = new ArrayList<>();
                for (GridCoord p : next) {
                    if (forward.getOrDefault(p, List.of()).size() < 2) {
                        continue;
                    }
                    Set<GridCoord> around = reach(List.of(p), Set.of(at));
                    around.remove(p);
                    if (intersects(around, downstream)) {
                        splits.add(p);
                    }
                }
                if (!splits.isEmpty()) {
                    return splits.stream().noneMatch(s -> s.row() == at.row());
                }
                layer = next;
            }
            return false;
        }

        /** Wet-capable blocks with a Mix control, upstream first. */
        List<CellState> wetCapableBlocksInSignalOrder() {
            Map<GridCoord, Integer> depth = new HashMap<>();
            List<CellState> out = new ArrayList<>();
            for (CellState cell : grid.allCells()) {
                if (!cell.isBlock()) {
                    continue;
                }
                boolean candidate = catalog.routingProfileByEffectId(cell.effectId())
                        .map(rp -> rp.parallelWetCapable() && !rp.mixParam().isBlank())
                        .orElse(false);
                if (candidate) {
                    out.add(cell);
                }
            }
            out.sort(Comparator
                    .comparingInt((CellState c) -> depthOf(c.coord(), depth, new HashSet<>()))
                    .thenComparingInt(CellState::col)
                    .thenComparingInt(CellState::row));
            return out;
        }

        /** Longest cable distance from a node with nothing feeding it. Loops (which a grid cannot wire) count once. */
        private int depthOf(GridCoord node, Map<GridCoord, Integer> memo, Set<GridCoord> onPath) {
            Integer known = memo.get(node);
            if (known != null) {
                return known;
            }
            if (!onPath.add(node)) {
                return 0;
            }
            int best = 0;
            for (GridCoord p : reverse.getOrDefault(node, List.of())) {
                best = Math.max(best, depthOf(p, memo, onPath) + 1);
            }
            onPath.remove(node);
            memo.put(node, best);
            return best;
        }
    }

    private static boolean isAmpOrCab(int effectId, Fm9UnifiedCatalog catalog) {
        String family = catalog.blockByEffectId(effectId).map(BlockSpec::family).orElse("");
        return "AMP".equals(family) || "CAB".equals(family);
    }

    private static Map<GridCoord, List<GridCoord>> buildReverseGraph(Map<GridCoord, List<GridCoord>> forward) {
        Map<GridCoord, List<GridCoord>> rev = new HashMap<>();
        for (Map.Entry<GridCoord, List<GridCoord>> e : forward.entrySet()) {
            for (GridCoord dst : e.getValue()) {
                rev.computeIfAbsent(dst, k -> new ArrayList<>()).add(e.getKey());
            }
        }
        return rev;
    }

    private static Set<GridCoord> bfs(List<GridCoord> starts, Map<GridCoord, List<GridCoord>> graph) {
        return bfsExcluding(starts, graph, null);
    }

    private static Set<GridCoord> bfsExcluding(
            List<GridCoord> starts,
            Map<GridCoord, List<GridCoord>> graph,
            GridCoord excluded
    ) {
        Set<GridCoord> visited = new HashSet<>();
        Queue<GridCoord> q = new ArrayDeque<>();
        for (GridCoord s : starts) {
            if (s != null && !s.equals(excluded) && visited.add(s)) {
                q.add(s);
            }
        }
        while (!q.isEmpty()) {
            GridCoord cur = q.poll();
            for (GridCoord nxt : graph.getOrDefault(cur, List.of())) {
                if (!nxt.equals(excluded) && visited.add(nxt)) {
                    q.add(nxt);
                }
            }
        }
        return visited;
    }
}
