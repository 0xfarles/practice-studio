package com.studio.fm9.planner;

import java.util.ArrayDeque;
import java.util.ArrayList;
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
 *   <li><b>Parallel Wet-Block Detection:</b> Exact graph reachability test identifying every
 *       {@code parallelWetCapable} block sitting on a parallel path alongside a dry path that
 *       rejoins downstream (so the planner enforces {@code Mix = 100%} + {@code MUTE FX IN/OUT}).</li>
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

    public record TopologyAudit(
            List<String> blockingErrors,
            List<String> warnings,
            Set<Integer> parallelWetEffectIds,
            double estimatedCpuPct
    ) {
        public TopologyAudit {
            blockingErrors = blockingErrors == null ? List.of() : List.copyOf(blockingErrors);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
            parallelWetEffectIds = parallelWetEffectIds == null ? Set.of() : Set.copyOf(parallelWetEffectIds);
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
        List<String> warnings = new ArrayList<>();
        if (grid == null || catalog == null) {
            return new TopologyAudit(List.of(), List.of(), Set.of(), 0.0);
        }

        // Index sources, sinks, FBSEND->FBRETURN semantic jumps, and duplicate/instance checks
        List<GridCoord> inputSources = new ArrayList<>();
        List<GridCoord> outputSinks = new ArrayList<>();
        Map<Integer, GridCoord> fbSendByInst = new HashMap<>();
        Map<Integer, GridCoord> fbReturnByInst = new HashMap<>();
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
            int inst = b.instanceForEffectId(cell.effectId());
            switch (b.family()) {
                case "INPUT" -> inputSources.add(cell.coord());
                case "OUTPUT" -> outputSinks.add(cell.coord());
                case "FBSEND" -> fbSendByInst.put(inst, cell.coord());
                case "FBRETURN" -> fbReturnByInst.put(inst, cell.coord());
                default -> { }
            }
        }

        // Check maxInstances per family
        for (Map.Entry<String, Integer> e : countByFamily.entrySet()) {
            catalog.block(e.getKey()).ifPresent(b -> {
                if (e.getValue() > b.maxInstances()) {
                    errors.add("Grid places " + e.getValue() + " " + b.family()
                            + " blocks, exceeding FM9 hardware max of " + b.maxInstances() + ".");
                }
            });
        }

        if (inputSources.isEmpty()) {
            errors.add("Topology has no INPUT block on the routing grid.");
        }
        if (outputSinks.isEmpty()) {
            errors.add("Topology has no OUTPUT block on the routing grid.");
        }

        // Build semantic forward adjacency (physical column-stepped cables + FBSEND k -> FBRETURN k)
        Map<GridCoord, List<GridCoord>> forward = buildForwardGraph(grid, fbSendByInst, fbReturnByInst);
        Map<GridCoord, List<GridCoord>> reverse = buildReverseGraph(forward);

        // 1. Signal Continuity & Reachability
        Set<GridCoord> reachableFromInput = bfs(inputSources, forward);
        Set<GridCoord> canReachOutput = bfs(outputSinks, reverse);

        for (GridCoord out : outputSinks) {
            if (!reachableFromInput.contains(out)) {
                String lbl = grid.cellAt(out.row(), out.col()).label();
                errors.add(lbl + " at " + out.displayTag()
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
                errors.add(cell.label() + " at " + coord.displayTag()
                        + " is orphaned (0 incoming cables — receives silence).");
            } else if (!reachableFromInput.contains(coord)) {
                errors.add(cell.label() + " at " + coord.displayTag()
                        + " is unreachable from any INPUT block.");
            }
            if (!hasOut && !"FBSEND".equals(fam) && !"LOOPER".equals(fam)) {
                errors.add(cell.label() + " at " + coord.displayTag()
                        + " is a dead end (0 outgoing cables — never reaches OUTPUT).");
            } else if (!canReachOutput.contains(coord) && !"LOOPER".equals(fam)) {
                errors.add(cell.label() + " at " + coord.displayTag()
                        + " has no connected path to any OUTPUT block.");
            }
        }

        // 2. Parallel Wet-Branch Detection (block B is parallel wet if removing B still leaves a split->merge path around it!)
        Set<Integer> parallelWetEffectIds = detectParallelWetBlocks(grid, forward, inputSources, outputSinks, catalog);

        // 3. Stereo / Mono-Summing Order Guard
        checkStereoOrdering(grid, reverse, catalog, errors, warnings);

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
            errors.add(String.format(Locale.ROOT,
                    "Estimated FM9 DSP load is %.1f%%, exceeding safe %.0f%% ceiling (FM9 mutes audio near 80-82%%). "
                            + "Heaviest blocks: %s. Remove a heavy block or lower Reverb Quality.",
                    cpuPct, catalog.cpuCeilingPct(), heaviest));
        } else if (cpuPct >= catalog.cpuWarningPct()) {
            warnings.add(String.format(Locale.ROOT,
                    "Estimated FM9 DSP load is %.1f%% (approaching %.0f%% ceiling).",
                    cpuPct, catalog.cpuCeilingPct()));
        }

        return new TopologyAudit(errors, warnings, parallelWetEffectIds, cpuPct);
    }

    /**
     * Identifies every {@code parallelWetCapable} block sitting on a parallel branch alongside
     * an alternative dry/sibling path that splits upstream and rejoins downstream.
     */
    public static Set<Integer> detectParallelWetBlocks(
            Fm9GridModel grid,
            Map<GridCoord, List<GridCoord>> forward,
            List<GridCoord> inputSources,
            List<GridCoord> outputSinks,
            Fm9UnifiedCatalog catalog
    ) {
        Set<Integer> result = new LinkedHashSet<>();
        if (inputSources.isEmpty() || outputSinks.isEmpty()) {
            return result;
        }
        for (CellState cell : grid.allCells()) {
            if (!cell.isBlock()) {
                continue;
            }
            boolean wetCapable = catalog.routingProfileByEffectId(cell.effectId())
                    .map(BlockRoutingProfile::parallelWetCapable)
                    .orElse(false);
            if (!wetCapable) {
                continue;
            }
            GridCoord target = cell.coord();
            // A block is in parallel with a dry/bypassing path iff:
            //   (a) target is on some INPUT -> OUTPUT path, AND
            //   (b) some OUTPUT reachable FROM target is ALSO reachable from an INPUT WITHOUT visiting target
            //       (and sharing a common split ancestor so completely separate Dual-Input -> Dual-Output rows don't false-trigger!)
            Set<GridCoord> downstreamOfTarget = bfs(List.of(target), forward);
            List<GridCoord> sharedOutputs = outputSinks.stream()
                    .filter(downstreamOfTarget::contains)
                    .toList();
            if (sharedOutputs.isEmpty()) {
                continue;
            }

            // Find all nodes reachable from inputs WITHOUT passing through target
            Set<GridCoord> reachableWithoutTarget = bfsExcluding(inputSources, forward, target);
            boolean sharesRejoin = sharedOutputs.stream().anyMatch(reachableWithoutTarget::contains);
            if (!sharesRejoin) {
                continue;
            }

            // Confirm at least one node on a path to target fans out (outDegree >= 2) into an alternate path
            // that reaches one of sharedOutputs without crossing target.
            // Musical law: if there is a pure dry (non-wet-block) alternate path around target, then target
            // is unambiguously a wet-only parallel block regardless of row. Otherwise (when the main spine row
            // carries serial dry+wet blocks like Delay/Reverb while an auxiliary row branches off in parallel),
            // only the off-spine branch (target.row() != anc.row()) is forced wet-only so the main spine never
            // loses its dry guitar signal!
            Map<GridCoord, List<GridCoord>> rev = buildReverseGraph(forward);
            Set<GridCoord> ancestors = bfs(List.of(target), rev);
            boolean hasParallelSplit = false;
            for (GridCoord anc : ancestors) {
                if (anc.equals(target)) {
                    continue;
                }
                List<GridCoord> outs = forward.getOrDefault(anc, List.of());
                if (outs.size() >= 2) {
                    boolean hasPureDryAlt = hasPureDryPath(grid, forward, anc, sharedOutputs, target, catalog);
                    if (hasPureDryAlt) {
                        hasParallelSplit = true;
                        break;
                    }
                    if (target.row() != anc.row()) {
                        Set<GridCoord> altReach = bfsExcluding(List.of(anc), forward, target);
                        if (sharedOutputs.stream().anyMatch(altReach::contains)) {
                            hasParallelSplit = true;
                            break;
                        }
                    }
                }
            }
            if (hasParallelSplit) {
                result.add(cell.effectId());
            }
        }
        return result;
    }

    /** Returns true iff {@code start} can reach one of {@code sinks} without crossing {@code excluded} or any wet-capable block. */
    private static boolean hasPureDryPath(
            Fm9GridModel grid,
            Map<GridCoord, List<GridCoord>> forward,
            GridCoord start,
            List<GridCoord> sinks,
            GridCoord excluded,
            Fm9UnifiedCatalog catalog
    ) {
        Set<GridCoord> sinkSet = new HashSet<>(sinks);
        Set<GridCoord> visited = new HashSet<>();
        Queue<GridCoord> q = new ArrayDeque<>();
        visited.add(start);
        q.add(start);
        while (!q.isEmpty()) {
            GridCoord cur = q.poll();
            for (GridCoord nxt : forward.getOrDefault(cur, List.of())) {
                if (nxt.equals(excluded) || !visited.add(nxt)) {
                    continue;
                }
                if (sinkSet.contains(nxt)) {
                    return true;
                }
                CellState st = grid.cellAt(nxt.row(), nxt.col());
                boolean wetCapable = st.isBlock()
                        && catalog.routingProfileByEffectId(st.effectId())
                                .map(BlockRoutingProfile::parallelWetCapable)
                                .orElse(false);
                if (!wetCapable) {
                    q.add(nxt);
                }
            }
        }
        return false;
    }

    private static void checkStereoOrdering(
            Fm9GridModel grid,
            Map<GridCoord, List<GridCoord>> reverse,
            Fm9UnifiedCatalog catalog,
            List<String> errors,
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
                    errors.add(upCell.label() + " sits upstream of mono-summing " + cell.label()
                            + " — stereo Haas/width processing is destroyed or comb-filtered into mono by AMP. "
                            + "Move ENHANCER post-CAB.");
                } else if (STEREO_WARN_FAMILIES.contains(upFam)) {
                    warnings.add(upCell.label() + " sits upstream of mono-summing " + cell.label()
                            + " (stereo image will sum to mono; intentional only for pre-amp tape echo / shoegaze).");
                }
            }
        }
    }

    private static Map<GridCoord, List<GridCoord>> buildForwardGraph(
            Fm9GridModel grid,
            Map<Integer, GridCoord> fbSendByInst,
            Map<Integer, GridCoord> fbReturnByInst
    ) {
        Map<GridCoord, List<GridCoord>> fwd = new HashMap<>();
        for (Fm9GridModel.CableEdge e : grid.cableEdges()) {
            GridCoord src = new GridCoord(e.srcRow(), e.srcCol());
            GridCoord dst = new GridCoord(e.dstRow(), e.dstCol());
            // Only traverse edges connecting non-empty cells (blocks or shunts)
            if (!grid.cellAt(src.row(), src.col()).isEmpty()
                    && !grid.cellAt(dst.row(), dst.col()).isEmpty()) {
                fwd.computeIfAbsent(src, k -> new ArrayList<>()).add(dst);
            }
        }
        // Semantic loopback link: FBSEND k -> FBRETURN k
        for (Map.Entry<Integer, GridCoord> entry : fbSendByInst.entrySet()) {
            GridCoord ret = fbReturnByInst.get(entry.getKey());
            if (ret != null) {
                fwd.computeIfAbsent(entry.getValue(), k -> new ArrayList<>()).add(ret);
            }
        }
        return fwd;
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
