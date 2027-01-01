package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.grid.Fm9GridLayoutSolver;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.SolveResult;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9TopologyValidator.TopologyAudit;
import com.studio.fm9.planner.Fm9TopologyValidator.WetGuardDecision;
import com.studio.fm9.planner.Fm9TopologyValidator.WetGuardRequest;

/**
 * Deterministic subtype-aware &amp; topology-aware semantic validator for proposed FM9
 * action plans (Decisions D1, D2, D7).
 *
 * <p>Tracks simulated {@code 6 × 14} grid state, per-block active channel ({@code A..D}),
 * per-(block, channel) active subtype, parallel wet-only guards, mono-summing order,
 * and FM9 3-core DSP CPU budget in one total-collector pass for {@link com.javabot.ai.RepairLoop}.
 */
public final class Fm9PlanValidator {

    private static final Set<String> VALID_KINDS = Set.of(
            "set_param", "set_enum", "set_type", "set_cab",
            "set_bypass", "set_channel", "set_scene", "set_tempo",
            "add_block", "insert_block", "remove_block", "move_block",
            "add_parallel_branch", "set_topology"
    );

    public record ValidatedPlan(
            List<Fm9Action> actions,
            List<String> blockingErrors,
            List<String> inheritedBlocks,
            Fm9GridModel targetGrid,
            Fm9GridDiff gridDiff,
            double estimatedCpuPct
    ) {
        public ValidatedPlan(List<Fm9Action> actions, List<String> blockingErrors, List<String> inheritedBlocks) {
            this(actions, blockingErrors, inheritedBlocks, null, null, 0.0);
        }

        public boolean ok() {
            return blockingErrors.isEmpty();
        }
    }

    private Fm9PlanValidator() {
    }

    /** Adapter returning flat error strings for {@link com.javabot.ai.RepairLoop}. */
    public static List<String> validateForRepair(
            ParsedPlanSpec spec,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog,
            boolean allowInspectBounce
    ) {
        if (allowInspectBounce && !spec.inspectRequests().isEmpty() && spec.actions().isEmpty()) {
            List<String> errs = new ArrayList<>();
            for (var ir : spec.inspectRequests()) {
                if (catalog.block(ir.block()).isEmpty()) {
                    errs.add("Unknown block '" + ir.block() + "' in inspect_requests.");
                }
            }
            return errs;
        }
        return validate(spec, rig, catalog).blockingErrors();
    }

    public static ValidatedPlan validate(
            ParsedPlanSpec spec,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog
    ) {
        List<String> allBlockingErrors = new ArrayList<>();
        if (spec == null || spec.actions().isEmpty()) {
            allBlockingErrors.add("Plan contains 0 actions — provide at least 1 valid FM9 action in 'actions'.");
            return new ValidatedPlan(List.of(), allBlockingErrors, List.of());
        }

        // Seed simulated 6x14 grid, active channels (A-D), and per-(eid, ch) subtypes from live rig
        boolean hasLiveGrid = rig != null && rig.connected() && !rig.gridCells().isEmpty();
        Fm9GridModel initialGrid = hasLiveGrid ? Fm9GridModel.fromSnapshot(rig, catalog) : Fm9GridModel.empty();
        Fm9GridModel simGrid = initialGrid;

        Set<Integer> onGridEffectIds = new HashSet<>();
        Map<Integer, Integer> activeChannelByEffectId = new HashMap<>();
        Map<String, String> activeSubtypeByEidCh = new HashMap<>();
        Map<Integer, RigBlockSnapshot> liveBlockByEffectId = new HashMap<>();
        Map<Integer, String> reverbQualityByEid = new HashMap<>();

        if (rig != null && rig.connected()) {
            for (RigBlockSnapshot blk : rig.blocks()) {
                onGridEffectIds.add(blk.effectId());
                activeChannelByEffectId.put(blk.effectId(), blk.channelIndex());
                activeSubtypeByEidCh.put(chKey(blk.effectId(), blk.channelIndex()), blk.activeSubtype());
                liveBlockByEffectId.put(blk.effectId(), blk);
                // Decode other channels' active subtypes from rawAllChannelsWire16 so multi-channel plans know them!
                seedAllChannelSubtypes(blk, catalog, activeSubtypeByEidCh);
                if ("REVERB".equals(blk.family())) {
                    DecodedParamValue q = blk.params().get("REVERB_QUALITY");
                    if (q != null && !q.optionLabel().isBlank()) {
                        reverbQualityByEid.put(blk.effectId(), q.optionLabel());
                    }
                }
            }
        } else {
            for (BlockSpec b : catalog.blocks()) {
                onGridEffectIds.addAll(b.effectIds());
            }
        }

        Set<Integer> touchedEffectIds = new LinkedHashSet<>();
        // Blocks this plan put on a lane it declared wet-only, and blocks it inserted or moved without
        // saying anything about the lane. Only these may be given wet-only settings by the guard.
        Set<Integer> solverMarkedParallelWetIds = new LinkedHashSet<>();
        Set<Integer> autoPassThroughEffectIds = new LinkedHashSet<>();
        Set<Integer> planPlacedEffectIds = new LinkedHashSet<>();
        // Cells this plan emptied (a block removed or moved away, a shunt left in its place).
        Set<GridCoord> vacatedCoords = new LinkedHashSet<>();
        Map<Integer, Double> writtenMixByEid = new HashMap<>();
        Map<Integer, String> writtenBypassModeByEid = new HashMap<>();
        Set<Integer> writtenLevelEids = new HashSet<>();
        Set<Integer> scenesVisited = new LinkedHashSet<>();
        if (rig != null && rig.connected()) {
            scenesVisited.add(rig.activeScene());
        }
        boolean mutatedSceneLevelState = false;
        boolean sawTopologyAction = false;
        boolean sawFullRebuild = false;
        Map<Integer, String> liveReverbQualityByEid = new HashMap<>(reverbQualityByEid);
        Map<Integer, Double> placedSubtypeSurchargeByEid = new HashMap<>();

        List<Fm9Action> validatedActions = new ArrayList<>(spec.actions().size());

        int actionNum = 0;
        for (RawActionItem rawItem : spec.actions()) {
            RawActionItem item = rawItem;
            actionNum++;
            String prefix = "Action #" + actionNum + " (" + item.kind() + "): ";
            List<String> itemErrors = new ArrayList<>();
            List<String> itemWarnings = new ArrayList<>();

            String kind = item.kind();
            if (!VALID_KINDS.contains(kind)) {
                itemErrors.add(prefix + "Unknown action kind '" + kind + "'. Valid kinds: " + VALID_KINDS);
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", item.param(), item.typeName(), item.value(),
                        "", itemErrors, itemWarnings));
                continue;
            }

            if ("set_tempo".equals(kind)) {
                if (item.value() == null) {
                    itemErrors.add(prefix + "set_tempo requires numeric 'value' in [30..250] BPM.");
                } else {
                    int bpm = (int) Math.round(item.value());
                    if (bpm < Fm9RigApi.MIN_TEMPO_BPM || bpm > Fm9RigApi.MAX_TEMPO_BPM) {
                        itemErrors.add(prefix + "Tempo " + bpm + " BPM is outside FM9 hardware bounds [30..250] BPM.");
                    }
                }
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", "", "", item.value(), "", itemErrors, itemWarnings));
                continue;
            }

            if ("set_scene".equals(kind)) {
                if (item.value() == null) {
                    itemErrors.add(prefix + "set_scene requires numeric 'value' in [1..8].");
                } else {
                    int sc = (int) Math.round(item.value());
                    if (sc < 1 || sc > 8) {
                        itemErrors.add(prefix + "Scene " + sc + " is outside valid FM9 scene numbers [1..8].");
                    } else {
                        scenesVisited.add(sc);
                    }
                }
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", "", "", item.value(), "", itemErrors, itemWarnings));
                continue;
            }

            // Declarative full topology build
            if ("set_topology".equals(kind)) {
                sawTopologyAction = true;
                SolveResult sr = Fm9GridLayoutSolver.solveFullTopology(item.topologySpec(), catalog);
                if (!sr.ok()) {
                    for (String e : sr.errors()) {
                        itemErrors.add(prefix + e);
                    }
                } else {
                    simGrid = sr.grid();
                    onGridEffectIds.clear();
                    onGridEffectIds.addAll(simGrid.occupiedBlockEffectIds());
                    sawFullRebuild = true;
                    // A full rebuild replaces whatever earlier actions in this plan laid out.
                    solverMarkedParallelWetIds.clear();
                    autoPassThroughEffectIds.clear();
                    planPlacedEffectIds.clear();
                    placedSubtypeSurchargeByEid.clear();
                    vacatedCoords.clear();
                    solverMarkedParallelWetIds.addAll(sr.parallelWetEffectIds());
                    autoPassThroughEffectIds.addAll(sr.autoPassThroughEffectIds());
                    itemWarnings.addAll(sr.warnings());
                    for (int eid : onGridEffectIds) {
                        seedDefaultSubtypeIfMissing(eid, activeChannelByEffectId, activeSubtypeByEidCh, catalog);
                        touchedEffectIds.add(eid);
                    }
                }
                String desc = sr.ok()
                        ? (Fm9TopologyDiffEngine.diff(initialGrid, simGrid, catalog).humanSummary())
                        : "invalid topology";
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", "", "", null, desc, itemErrors, itemWarnings));
                continue;
            }

            // Surgical parallel branch attachment
            if ("add_parallel_branch".equals(kind)) {
                sawTopologyAction = true;
                SolveResult sr = Fm9GridLayoutSolver.applyAddParallelBranch(simGrid, item.parallelBranch(), catalog);
                if (!sr.ok()) {
                    for (String e : sr.errors()) {
                        itemErrors.add(prefix + e);
                    }
                } else {
                    noteVacatedCells(simGrid, sr.grid(), vacatedCoords);
                    simGrid = sr.grid();
                    onGridEffectIds.clear();
                    onGridEffectIds.addAll(simGrid.occupiedBlockEffectIds());
                    solverMarkedParallelWetIds.addAll(sr.parallelWetEffectIds());
                    autoPassThroughEffectIds.addAll(sr.autoPassThroughEffectIds());
                    itemWarnings.addAll(sr.warnings());
                    for (int eid : onGridEffectIds) {
                        seedDefaultSubtypeIfMissing(eid, activeChannelByEffectId, activeSubtypeByEidCh, catalog);
                    }
                    if (item.parallelBranch() != null) {
                        Fm9GridModel withBranch = sr.grid();
                        for (BlockRef ref : item.parallelBranch().blocks()) {
                            Fm9GridLayoutSolver.resolveOnGrid(withBranch, ref, catalog)
                                    .map(c -> withBranch.cellAt(c.row(), c.col()).effectId())
                                    .ifPresent(touchedEffectIds::add);
                        }
                    }
                }
                String desc = item.parallelBranch() != null
                        ? (item.parallelBranch().splitFrom().displayName() + " -> ["
                                + item.parallelBranch().blocks().stream()
                                        .map(BlockRef::displayName).collect(Collectors.joining(" -> "))
                                + "] -> " + item.parallelBranch().mergeInto().displayName())
                        : "";
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", "", "", null, desc, itemErrors, itemWarnings));
                continue;
            }

            // Remaining action kinds target a specific (block, instance)
            String rawBlock = "set_cab".equals(kind) && item.block().isBlank() ? "CAB" : item.block();
            Optional<BlockSpec> bOpt = catalog.block(rawBlock);
            if (bOpt.isEmpty()) {
                itemErrors.add(prefix + "Unknown FM9 block '" + rawBlock + "'. Valid blocks include: "
                        + catalog.blocks().stream().map(BlockSpec::family).limit(24).collect(Collectors.joining(", ")));
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, rawBlock, item.param(), item.typeName(), item.value(),
                        "", itemErrors, itemWarnings));
                continue;
            }
            BlockSpec b = bOpt.get();
            if ("CONTROLLERS".equals(b.family()) && ("add_block".equals(kind) || "insert_block".equals(kind))) {
                itemErrors.add(prefix + "CONTROLLERS is an internal system table and cannot be placed on the grid.");
            }
            // Which instance: the "instance" field, else the number in the block token ("DELAY 2"), else 1.
            int tokenInst = instanceInToken(rawBlock);
            if (tokenInst < 0 || (item.instance() > 0 && tokenInst > 0 && item.instance() != tokenInst)) {
                itemErrors.add(prefix + (tokenInst < 0
                        ? "Block token '" + rawBlock + "' ends in a number that is not an FM9 instance (1.."
                                + b.maxInstances() + " for " + b.family() + ")."
                        : "Block token '" + rawBlock + "' names instance " + tokenInst + " but \"instance\" is "
                                + item.instance() + ". Say which one is meant, e.g. {\"block\":\"" + b.family()
                                + "\",\"instance\":" + tokenInst + "}."));
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), item.param(), item.typeName(), item.value(),
                        "", itemErrors, itemWarnings));
                continue;
            }
            int inst = item.instance() > 0 ? item.instance() : (tokenInst > 0 ? tokenInst : 1);
            item = withInstance(item, inst);
            int eid = b.effectIdForInstance(inst).orElse(-1);
            if (eid < 0) {
                itemErrors.add(prefix + "Block " + b.family() + " supports instances 1.." + b.maxInstances()
                        + " on FM9 (got instance " + inst + ").");
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), item.param(), item.typeName(), item.value(),
                        "", itemErrors, itemWarnings));
                continue;
            }

            if ("add_block".equals(kind) || "insert_block".equals(kind)) {
                sawTopologyAction = true;
                String pos = item.position().isBlank() ? "any" : item.position().toLowerCase(Locale.ROOT);
                if (!Set.of("pre", "post", "any").contains(pos)) {
                    itemErrors.add(prefix + kind + " 'position' must be 'pre', 'post', or 'any' (got '" + item.position() + "').");
                }
                if (onGridEffectIds.contains(eid)) {
                    // Nothing is inserted. That is only what was asked for when the block already sits where
                    // the anchors say: otherwise the reviewed plan would read "insert after X" and do nothing.
                    Optional<GridCoord> at = simGrid.findEffectId(eid);
                    String misplaced = at.isEmpty() ? "" : misplacedAgainstAnchors(simGrid, at.get(), item, catalog);
                    if (!misplaced.isEmpty()) {
                        itemErrors.add(prefix + b.gridLabel() + " " + inst + " is already on the grid at "
                                + at.get().displayTag() + ", " + misplaced + ". Use move_block to reposition it "
                                + "(" + kind + " only adds a block that is not on the grid yet).");
                    } else {
                        itemWarnings.add(b.gridLabel() + " " + inst + " is already on the grid (safe no-op).");
                    }
                } else if (hasLiveGrid || !simGrid.occupiedBlockEffectIds().isEmpty()) {
                    BlockRef afterRef = item.afterBlock().isBlank() ? null : BlockRef.parse(item.afterBlock());
                    BlockRef beforeRef = item.beforeBlock().isBlank() ? null : BlockRef.parse(item.beforeBlock());
                    SolveResult sr = Fm9GridLayoutSolver.applyInsertBlock(
                            simGrid, new BlockRef(b.family(), inst), afterRef, beforeRef, pos, catalog);
                    if (!sr.ok()) {
                        for (String e : sr.errors()) {
                            itemErrors.add(prefix + e);
                        }
                    } else {
                        simGrid = sr.grid();
                        onGridEffectIds.add(eid);
                        planPlacedEffectIds.add(eid);
                        itemWarnings.addAll(sr.warnings());
                        seedDefaultSubtypeIfMissing(eid, activeChannelByEffectId, activeSubtypeByEidCh, catalog);
                    }
                } else {
                    onGridEffectIds.add(eid);
                    seedDefaultSubtypeIfMissing(eid, activeChannelByEffectId, activeSubtypeByEidCh, catalog);
                }
                touchedEffectIds.add(eid);
                String locDesc = !item.afterBlock().isBlank() ? ("after " + item.afterBlock())
                        : (!item.beforeBlock().isBlank() ? ("before " + item.beforeBlock()) : pos);
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), "", "", null, locDesc, itemErrors, itemWarnings));
                continue;
            }

            if ("remove_block".equals(kind)) {
                sawTopologyAction = true;
                boolean bridge = item.bridgeWithShunt() == null || item.bridgeWithShunt();
                SolveResult sr = Fm9GridLayoutSolver.applyRemoveBlock(
                        simGrid, new BlockRef(b.family(), inst), bridge, catalog);
                if (!sr.ok()) {
                    for (String e : sr.errors()) {
                        itemErrors.add(prefix + e);
                    }
                } else {
                    noteVacatedCells(simGrid, sr.grid(), vacatedCoords);
                    simGrid = sr.grid();
                    onGridEffectIds.clear();
                    onGridEffectIds.addAll(simGrid.occupiedBlockEffectIds());
                    planPlacedEffectIds.remove(eid);
                    solverMarkedParallelWetIds.remove(eid);
                    autoPassThroughEffectIds.addAll(sr.autoPassThroughEffectIds());
                    itemWarnings.addAll(sr.warnings());
                }
                touchedEffectIds.add(eid);
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), "", "", null,
                        bridge ? "bridge with shunt" : "leave open", itemErrors, itemWarnings));
                continue;
            }

            if ("move_block".equals(kind)) {
                sawTopologyAction = true;
                BlockRef afterRef = item.afterBlock().isBlank() ? null : BlockRef.parse(item.afterBlock());
                BlockRef beforeRef = item.beforeBlock().isBlank() ? null : BlockRef.parse(item.beforeBlock());
                SolveResult sr = Fm9GridLayoutSolver.applyMoveBlock(
                        simGrid, new BlockRef(b.family(), inst), afterRef, beforeRef, catalog);
                if (!sr.ok()) {
                    for (String e : sr.errors()) {
                        itemErrors.add(prefix + e);
                    }
                } else {
                    noteVacatedCells(simGrid, sr.grid(), vacatedCoords);
                    simGrid = sr.grid();
                    onGridEffectIds.clear();
                    onGridEffectIds.addAll(simGrid.occupiedBlockEffectIds());
                    // Wherever it was declared to be before, its lane is now whatever it was moved onto.
                    solverMarkedParallelWetIds.remove(eid);
                    planPlacedEffectIds.add(eid);
                    autoPassThroughEffectIds.addAll(sr.autoPassThroughEffectIds());
                    itemWarnings.addAll(sr.warnings());
                }
                touchedEffectIds.add(eid);
                String destDesc = !item.afterBlock().isBlank() ? ("after " + item.afterBlock())
                        : (!item.beforeBlock().isBlank() ? ("before " + item.beforeBlock()) : "");
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), "", "", null, destDesc, itemErrors, itemWarnings));
                continue;
            }

            // Verify block is present on grid (either already loaded or placed earlier in this plan!)
            if (!"CONTROLLERS".equals(b.family()) && !onGridEffectIds.contains(eid)) {
                itemErrors.add(prefix + b.family() + " " + inst + " is NOT currently on the FM9 routing grid. "
                        + "Emit {\"kind\":\"insert_block\",\"block\":\"" + b.family() + "\",\"instance\":" + inst
                        + ",\"position\":\"pre\"|\"post\"} or \"set_topology\" BEFORE configuring " + b.family() + ".");
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), item.param(), item.typeName(), item.value(),
                        "", itemErrors, itemWarnings));
                continue;
            }
            touchedEffectIds.add(eid);
            int curCh = activeChannelByEffectId.getOrDefault(eid, 0);

            switch (kind) {
                case "set_bypass" -> {
                    mutatedSceneLevelState = true;
                    if (item.bypassed() == null) {
                        itemErrors.add(prefix + "set_bypass requires boolean 'bypassed' (true = bypass, false = engage).");
                    }
                    validatedActions.add(toDomainAction(item, b.family(), "", "", null, "", itemErrors, itemWarnings));
                }

                case "set_channel" -> {
                    mutatedSceneLevelState = true;
                    String ch = item.channel().toUpperCase(Locale.ROOT);
                    if (ch.length() != 1 || ch.charAt(0) < 'A' || ch.charAt(0) > 'D') {
                        itemErrors.add(prefix + "set_channel requires 'channel' in [\"A\", \"B\", \"C\", \"D\"] (got '"
                                + item.channel() + "').");
                        validatedActions.add(toDomainAction(item, b.family(), "", item.channel(), null,
                                "", itemErrors, itemWarnings));
                    } else {
                        int chIdx = ch.charAt(0) - 'A';
                        activeChannelByEffectId.put(eid, chIdx);
                        seedDefaultSubtypeIfMissing(eid, activeChannelByEffectId, activeSubtypeByEidCh, catalog);
                        validatedActions.add(toDomainAction(item, b.family(), "", ch, (double) chIdx,
                                "", itemErrors, itemWarnings));
                    }
                }

                case "set_cab" -> {
                    if (!"CAB".equals(b.family())) {
                        itemErrors.add(prefix + "set_cab can only target block 'CAB' (got '" + b.family() + "').");
                    }
                    int slot = item.slot() == null ? 1 : item.slot();
                    int bank = item.bank() == null ? 0 : item.bank();
                    if (slot < 1 || slot > 2) {
                        itemErrors.add(prefix + "FM9 CAB block supports slot 1 or 2 (got slot " + slot + ").");
                    }
                    if (!Set.of(0, 1, 3).contains(bank)) {
                        itemErrors.add(prefix + "set_cab 'bank' must be 0 (Factory 1), 1 (Factory 2), or 3 (Legacy); "
                                + "user cab bank 2 is restricted.");
                    }
                    String resolvedCabTitle = "";
                    if (item.value() == null) {
                        itemErrors.add(prefix + "set_cab requires integer cab ordinal 'value' (0..1023).");
                    } else {
                        int ord = (int) Math.round(item.value());
                        int maxOrd = bank == 3 ? 188 : 1023;
                        if (ord < 0 || ord > maxOrd) {
                            itemErrors.add(prefix + "Cab ordinal " + ord + " out of bounds [0.." + maxOrd
                                    + "] for bank " + bank + ".");
                        } else {
                            resolvedCabTitle = catalog.cabName(bank, ord);
                        }
                    }
                    validatedActions.add(new Fm9Action(
                            "set_cab", "CAB", inst, "", item.value(), null,
                            resolvedCabTitle, "", "", bank, slot, item.reason(),
                            itemErrors, itemWarnings, item.rawJson()));
                }

                case "set_type" -> {
                    if (b.primaryTypePid() == null && b.secondaryTypePid() == null) {
                        itemErrors.add(prefix + "Block " + b.family() + " does not have selectable subtypes.");
                        validatedActions.add(toDomainAction(item, b.family(), "", item.typeName(), null,
                                "", itemErrors, itemWarnings));
                    } else if (item.typeName().isBlank()) {
                        itemErrors.add(prefix + "set_type requires non-empty 'type_name'.");
                        validatedActions.add(toDomainAction(item, b.family(), "", "", null, "", itemErrors, itemWarnings));
                    } else {
                        Optional<TypeResolution> resOpt = catalog.resolveType(b.family(), item.typeName());
                        if (resOpt.isEmpty()) {
                            String examples = b.subtypes().stream().map(SubtypeSpec::name).limit(20)
                                    .collect(Collectors.joining(", "));
                            itemErrors.add(prefix + "Unknown subtype '" + item.typeName() + "' for block "
                                    + b.family() + ". Valid subtypes include: [" + examples + "]");
                            validatedActions.add(toDomainAction(item, b.family(), "", item.typeName(), null,
                                    "", itemErrors, itemWarnings));
                        } else {
                            TypeResolution res = resOpt.get();
                            String newActive = res.subtypeSpec() != null ? res.subtypeSpec().name() : res.wireOptionName();
                            activeSubtypeByEidCh.put(chKey(eid, curCh), newActive);
                            if (planPlacedEffectIds.contains(eid)) {
                                double surcharge = catalog.estimateSubtypeCpuSurchargePct(b.family(), newActive);
                                if (surcharge > 0.0) {
                                    placedSubtypeSurchargeByEid.merge(eid, surcharge, Math::max);
                                }
                            }
                            validatedActions.add(toDomainAction(
                                    item, b.family(), "", res.wireOptionName(), (double) res.ordinal(),
                                    "", itemErrors, itemWarnings));
                        }
                    }
                }

                case "set_param" -> {
                    Optional<ParamSpec> pOpt = b.findParam(item.param());
                    String activeSubName = activeSubtypeByEidCh.getOrDefault(chKey(eid, curCh), "");
                    Optional<SubtypeSpec> subOpt = b.findSubtype(activeSubName);

                    if (pOpt.isEmpty()) {
                        itemErrors.add(prefix + "Unknown parameter '" + item.param() + "' on block " + b.family()
                                + ". Active parameters include: " + sampleActiveNames(b, subOpt.orElse(null)));
                        validatedActions.add(toDomainAction(item, b.family(), item.param(), "", item.value(),
                                "", itemErrors, itemWarnings));
                    } else {
                        ParamSpec p = pOpt.get();
                        String humanLabel = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                        if (p.isEnum() && !p.options().isEmpty()) {
                            itemErrors.add(prefix + p.name() + " ('" + humanLabel
                                    + "') is an enum selector, not a continuous parameter. "
                                    + "Change 'kind' to \"set_enum\" and set \"option\" to one of: "
                                    + formatOptionSample(p.options()));
                        } else if (subOpt.isPresent() && !subOpt.get().isPidActive(p.pid())) {
                            itemErrors.add(prefix + buildInactiveSubtypeMessage(b, subOpt.get(), p));
                        } else if (item.value() == null || !Double.isFinite(item.value())) {
                            itemErrors.add(prefix + "set_param on " + p.name() + " requires a finite numeric 'value' in ["
                                    + p.min() + " .. " + p.max() + (p.unit().isBlank() ? "" : " " + p.unit()) + "].");
                        } else {
                            double val = item.value();
                            double eps = Math.max(1e-4, Math.abs(p.max() - p.min()) * 0.001);
                            if (val < p.min() - eps || val > p.max() + eps) {
                                itemErrors.add(prefix + "Value " + val + " for " + p.name() + " ('" + humanLabel
                                        + "') is out of range [" + p.min() + " .. " + p.max()
                                        + (p.unit().isBlank() ? "" : " " + p.unit()) + "].");
                            } else {
                                Optional<BlockRoutingProfile> rp = catalog.routingProfile(b.family());
                                if (rp.isPresent()) {
                                    if (p.name().equalsIgnoreCase(rp.get().mixParam())) {
                                        writtenMixByEid.put(eid, val);
                                    }
                                    if (p.name().equalsIgnoreCase(rp.get().levelParam())) {
                                        writtenLevelEids.add(eid);
                                    }
                                }
                            }
                        }
                        checkModifierWarning(liveBlockByEffectId.get(eid), p, itemWarnings);
                        String displayRef = formatParamDisplayRef(p, humanLabel, activeSubName);
                        validatedActions.add(new Fm9Action(
                                "set_param", b.family(), inst, p.name(), item.value(), null,
                                p.unit(), "", displayRef, null, null, item.reason(),
                                itemErrors, itemWarnings, item.rawJson()));
                    }
                }

                case "set_enum" -> {
                    Optional<ParamSpec> pOpt = b.findParam(item.param());
                    String activeSubName = activeSubtypeByEidCh.getOrDefault(chKey(eid, curCh), "");
                    Optional<SubtypeSpec> subOpt = b.findSubtype(activeSubName);

                    if (pOpt.isEmpty()) {
                        itemErrors.add(prefix + "Unknown parameter '" + item.param() + "' on block " + b.family()
                                + ". Active parameters include: " + sampleActiveNames(b, subOpt.orElse(null)));
                        validatedActions.add(toDomainAction(item, b.family(), item.param(), item.option(), null,
                                "", itemErrors, itemWarnings));
                    } else {
                        ParamSpec p = pOpt.get();
                        String humanLabel = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                        if (!p.isEnum() || p.options().isEmpty()) {
                            itemErrors.add(prefix + p.name() + " ('" + humanLabel
                                    + "') is a continuous parameter [" + p.min() + ".." + p.max()
                                    + "], not an enum. Use \"kind\": \"set_param\" with numeric \"value\".");
                            validatedActions.add(toDomainAction(item, b.family(), p.name(), item.option(), null,
                                    "", itemErrors, itemWarnings));
                        } else if (subOpt.isPresent() && !subOpt.get().isPidActive(p.pid())) {
                            itemErrors.add(prefix + buildInactiveSubtypeMessage(b, subOpt.get(), p));
                            validatedActions.add(toDomainAction(item, b.family(), p.name(), item.option(), null,
                                    "", itemErrors, itemWarnings));
                        } else {
                            int ord = p.resolveOptionOrdinal(item.option());
                            if (ord < 0) {
                                itemErrors.add(prefix + "Invalid option '" + item.option() + "' for " + p.name()
                                        + " ('" + humanLabel + "'). Valid options: " + formatOptionSample(p.options()));
                                validatedActions.add(toDomainAction(item, b.family(), p.name(), item.option(), null,
                                        "", itemErrors, itemWarnings));
                            } else {
                                checkModifierWarning(liveBlockByEffectId.get(eid), p, itemWarnings);
                                String canonicalOpt = p.optionAt(ord);
                                if ("REVERB_QUALITY".equalsIgnoreCase(p.name())) {
                                    reverbQualityByEid.put(eid, canonicalOpt);
                                }
                                Optional<BlockRoutingProfile> rp = catalog.routingProfile(b.family());
                                if (rp.isPresent() && p.name().equalsIgnoreCase(rp.get().bypassModeParam())) {
                                    writtenBypassModeByEid.put(eid, canonicalOpt);
                                }
                                String displayRef = formatParamDisplayRef(p, humanLabel, activeSubName);
                                validatedActions.add(new Fm9Action(
                                        "set_enum", b.family(), inst, p.name(), (double) ord, null,
                                        canonicalOpt, "", displayRef, null, null, item.reason(),
                                        itemErrors, itemWarnings, item.rawJson()));
                            }
                        }
                    }
                }
                default -> {
                }
            }

            allBlockingErrors.addAll(itemErrors);
        }

        // What is known about each time/mod block's Mix once the plan has run: the plan's own write,
        // else the live value. A block missing here is taken to pass dry signal.
        Map<Integer, Double> mixAfterPlan = new HashMap<>();
        Set<Integer> wetOnlyBeforePlan = new LinkedHashSet<>();
        for (int eid : simGrid.occupiedBlockEffectIds()) {
            Optional<BlockRoutingProfile> rp = catalog.routingProfileByEffectId(eid);
            if (rp.isEmpty() || !rp.get().parallelWetCapable() || rp.get().mixParam().isBlank()) {
                continue;
            }
            Double live = liveNumeric(liveBlockByEffectId.get(eid), rp.get().mixParam());
            if (live != null && live >= Fm9TopologyValidator.WET_ONLY_MIX_PCT) {
                wetOnlyBeforePlan.add(eid);
            }
            Double written = writtenMixByEid.get(eid);
            Double effective = written != null ? written : live;
            if (effective != null) {
                mixAfterPlan.put(eid, effective);
            }
        }

        List<String> planWarnings = new ArrayList<>();

        // A block that was removed or moved away must not leave a branch of bare shunts behind: an empty
        // branch is a second copy of the dry signal (+6 dB) that nobody asked for.
        if (sawTopologyAction && !vacatedCoords.isEmpty()) {
            simGrid = pruneBranchesLeftBare(simGrid, vacatedCoords, mixAfterPlan, catalog, planWarnings);
        }

        // Run total-collector Fm9TopologyValidator whenever topology changed or grid is populated
        Fm9GridDiff gridDiff = hasLiveGrid || sawTopologyAction
                ? Fm9TopologyDiffEngine.diff(initialGrid, simGrid, catalog)
                : Fm9GridDiff.none();
        double estimatedCpuPct = catalog.estimateDspLoadPct(simGrid.occupiedBlockEffectIds(), reverbQualityByEid);

        if (sawTopologyAction || (hasLiveGrid && !simGrid.occupiedBlockEffectIds().isEmpty())) {
            TopologyAudit audit = Fm9TopologyValidator.audit(simGrid, catalog, reverbQualityByEid);
            estimatedCpuPct = audit.estimatedCpuPct();
            if (sawTopologyAction) {
                // A fault that was on the rig before this plan, and that the plan does not make worse, must not
                // refuse the plan: otherwise one stray block blocks every edit and pushes the planner towards
                // deleting blocks nobody asked it to touch. A full rebuild owns the whole grid, so it gets no pass.
                TopologyAudit before = hasLiveGrid && !sawFullRebuild
                        ? Fm9TopologyValidator.audit(initialGrid, catalog, liveReverbQualityByEid)
                        : null;
                boolean useLiveHwCpu = before != null && rig != null && rig.connected() && rig.hasHardwareCpu();
                double subtypeSurcharge = 0.0;
                for (int eid : planPlacedEffectIds) {
                    if (simGrid.occupiedBlockEffectIds().contains(eid)) {
                        subtypeSurcharge += placedSubtypeSurchargeByEid.getOrDefault(eid, 0.0);
                    }
                }
                double addedCpu = before != null
                        ? (audit.estimatedCpuPct() - before.estimatedCpuPct() + subtypeSurcharge)
                        : subtypeSurcharge;
                double projectedHwCpu = useLiveHwCpu
                        ? Math.max(0.0, rig.hardwareCpuPct() + addedCpu)
                        : (audit.estimatedCpuPct() + subtypeSurcharge);
                if (useLiveHwCpu) {
                    estimatedCpuPct = projectedHwCpu;
                } else if (subtypeSurcharge > 0.0) {
                    estimatedCpuPct = audit.estimatedCpuPct() + subtypeSurcharge;
                }
                boolean addedCpuErrorFromAudit = false;
                for (int i = 0; i < audit.blockingErrors().size(); i++) {
                    String key = audit.faultKeys().get(i);
                    String message = audit.blockingErrors().get(i);
                    if (useLiveHwCpu && Fm9TopologyValidator.FAULT_CPU.equals(key)) {
                        // Exact live 0x01 0x37 hardware CPU is authoritative over the uncalibrated static sum.
                        continue;
                    }
                    boolean alreadyThere = before != null && before.faultKeys().contains(key)
                            && (!Fm9TopologyValidator.FAULT_CPU.equals(key)
                                    || audit.estimatedCpuPct() <= before.estimatedCpuPct() + 0.05);
                    if (alreadyThere) {
                        planWarnings.add("Already the case before this plan, and not changed by it: " + message);
                    } else {
                        allBlockingErrors.add(message);
                        if (Fm9TopologyValidator.FAULT_CPU.equals(key)) {
                            addedCpuErrorFromAudit = true;
                        }
                    }
                }
                double safeAddCeiling = Math.min(Fm9UnifiedCatalog.SAFE_ADD_CPU_CEILING_PCT, catalog.cpuCeilingPct());
                if (before != null && addedCpu > 0.05 && projectedHwCpu > safeAddCeiling && !addedCpuErrorFromAudit) {
                    allBlockingErrors.add(String.format(Locale.ROOT,
                            "Estimated FM9 DSP load %.1f%% (%s%.1f%% + %.1f%% added) exceeds %.0f%% safe add ceiling. "
                                    + "Remove an unused heavy block before adding new effects.",
                            projectedHwCpu,
                            useLiveHwCpu ? "live " : "est. ",
                            useLiveHwCpu ? rig.hardwareCpuPct() : before.estimatedCpuPct(),
                            addedCpu, safeAddCeiling));
                }
                planWarnings.addAll(audit.warnings());
            }

            // D2 Parallel Wet-Only Guard. The decision follows the dry signal through the finished grid; see
            // Fm9TopologyValidator.decideWetOnly. Settings are only ever injected for blocks this plan placed.
            Set<Integer> declaredWetOnGrid = new LinkedHashSet<>(solverMarkedParallelWetIds);
            declaredWetOnGrid.retainAll(simGrid.occupiedBlockEffectIds());
            Set<Integer> placedOnGrid = new LinkedHashSet<>(planPlacedEffectIds);
            placedOnGrid.retainAll(simGrid.occupiedBlockEffectIds());
            WetGuardDecision guard = Fm9TopologyValidator.decideWetOnly(simGrid, catalog,
                    new WetGuardRequest(declaredWetOnGrid, placedOnGrid, wetOnlyBeforePlan, mixAfterPlan));
            planWarnings.addAll(guard.notes());

            Set<Integer> madeWetOnlyByGuard = new LinkedHashSet<>();
            for (int eid : guard.mustBeWetOnly()) {
                Optional<BlockSpec> bsOpt = catalog.blockByEffectId(eid);
                Optional<BlockRoutingProfile> rpOpt = catalog.routingProfileByEffectId(eid);
                if (bsOpt.isEmpty() || rpOpt.isEmpty()) {
                    continue;
                }
                BlockSpec bs = bsOpt.get();
                BlockRoutingProfile rp = rpOpt.get();
                int inst = bs.instanceForEffectId(eid);
                String blkTag = bs.family() + " " + inst;
                boolean placedByThisPlan = declaredWetOnGrid.contains(eid) || placedOnGrid.contains(eid);
                RigBlockSnapshot liveBlock = liveBlockByEffectId.get(eid);
                boolean mixInjected = false;

                // 1. Mix: an explicit value below full wet is the plan's mistake; an omitted one is filled in.
                Double explicitMix = writtenMixByEid.get(eid);
                if (explicitMix != null && explicitMix < Fm9TopologyValidator.WET_ONLY_MIX_PCT) {
                    allBlockingErrors.add("Parallel Wet-Only Guard: " + blkTag
                            + " sits on a parallel branch alongside a dry path — setting " + rp.mixParam()
                            + " = " + explicitMix + "% causes +6 dB dry doubling and comb filtering. "
                            + "Set " + rp.mixParam() + " = 100.0 and blend wet level via " + rp.levelParam()
                            + " (e.g. -10 to -6 dB), with " + rp.bypassModeParam() + " = \""
                            + rp.preferredParallelBypassMode() + "\".");
                } else if (explicitMix == null && placedByThisPlan) {
                    Double liveMix = liveNumeric(liveBlock, rp.mixParam());
                    Optional<ParamSpec> mp = bs.findParam(rp.mixParam());
                    // A block that is already (as good as) fully wet is left exactly as it was balanced.
                    if (mp.isPresent() && (liveMix == null || liveMix < Fm9TopologyValidator.WET_ONLY_MIX_PCT)) {
                        validatedActions.add(new Fm9Action(
                                "set_param", bs.family(), inst, mp.get().name(), 100.0, null,
                                "%", "", mp.get().displayLabel(), null, null,
                                "Auto-injected parallel wet-only guard (100% wet prevents +6 dB dry doubling)",
                                List.of(), List.of(),
                                "{\"kind\":\"set_param\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                        + ",\"param\":\"" + mp.get().name() + "\",\"value\":100.0}"));
                        mixInjected = true;
                        madeWetOnlyByGuard.add(eid);
                    }
                }

                // 2. Bypass mode: THRU lets the dry signal through the branch whenever the block is bypassed.
                if (!rp.bypassModeParam().isBlank() && !rp.preferredParallelBypassMode().isBlank()) {
                    String explicitByp = writtenBypassModeByEid.get(eid);
                    if (explicitByp != null && "THRU".equalsIgnoreCase(explicitByp)) {
                        allBlockingErrors.add("Parallel Wet-Only Guard: " + blkTag
                                + " sits on a parallel wet branch — setting " + rp.bypassModeParam()
                                + " = \"THRU\" leaks a second dry signal (+6 dB boost / comb filter) when bypassed. "
                                + "Use \"" + rp.preferredParallelBypassMode() + "\".");
                    } else if (explicitByp == null && placedByThisPlan) {
                        Optional<ParamSpec> bp = bs.findParam(rp.bypassModeParam());
                        int ord = bp.map(x -> x.resolveOptionOrdinal(rp.preferredParallelBypassMode())).orElse(-1);
                        String liveMode = liveOption(liveBlock, rp.bypassModeParam());
                        if (ord >= 0 && !bp.get().optionAt(ord).equalsIgnoreCase(liveMode)) {
                            String opt = bp.get().optionAt(ord);
                            validatedActions.add(new Fm9Action(
                                    "set_enum", bs.family(), inst, bp.get().name(), (double) ord, null,
                                    opt, "", bp.get().displayLabel(), null, null,
                                    "Auto-injected parallel wet-only guard (prevents dry leak on bypass)",
                                    List.of(), List.of(),
                                    "{\"kind\":\"set_enum\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                            + ",\"param\":\"" + bp.get().name() + "\",\"option\":\"" + opt + "\"}"));
                        }
                    }
                }

                // 3. Level: a starting blend for a block that has just been made wet-only. A block that was
                //    wet-only already keeps the level it was balanced at, and so does one the plan set.
                if (mixInjected && !rp.levelParam().isBlank() && !writtenLevelEids.contains(eid)) {
                    Optional<ParamSpec> lp = bs.findParam(rp.levelParam());
                    if (lp.isPresent()) {
                        validatedActions.add(new Fm9Action(
                                "set_param", bs.family(), inst, lp.get().name(), -9.0, null,
                                "dB", "", lp.get().displayLabel(), null, null,
                                "Auto-injected parallel wet blend (-9 dB at 100% wet)",
                                List.of(), List.of(),
                                "{\"kind\":\"set_param\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                        + ",\"param\":\"" + lp.get().name() + "\",\"value\":-9.0}"));
                    }
                }
            }

            // Configure any auto-inserted VOLPAN pass-through hops as transparent unity stereo bridges
            // (so a preset's stale Volume=0 or Auto-Swell state can never mute a parallel lane).
            Set<Integer> liveAutoPassThrough = new LinkedHashSet<>(autoPassThroughEffectIds);
            liveAutoPassThrough.retainAll(simGrid.occupiedBlockEffectIds());
            for (int hopEid : liveAutoPassThrough) {
                Optional<BlockSpec> bsOpt = catalog.blockByEffectId(hopEid);
                if (bsOpt.isEmpty()) {
                    continue;
                }
                BlockSpec bs = bsOpt.get();
                int inst = bs.instanceForEffectId(hopEid);
                String bridgeReason = "Unity pass-through bridge (FM9 cannot insert multiple shunts via SysEx)";
                bs.findParam("VOLUME_TYPE").ifPresent(tp -> {
                    int ord = tp.resolveOptionOrdinal("VOLUME");
                    if (ord >= 0) {
                        validatedActions.add(new Fm9Action(
                                "set_enum", bs.family(), inst, tp.name(), (double) ord, null,
                                tp.optionAt(ord), "", tp.displayLabel(), null, null, bridgeReason,
                                List.of(), List.of(),
                                "{\"kind\":\"set_enum\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                        + ",\"param\":\"" + tp.name() + "\",\"option\":\"" + tp.optionAt(ord) + "\"}"));
                    }
                });
                bs.findParam("VOLUME_GAIN").ifPresent(gp -> validatedActions.add(new Fm9Action(
                        "set_param", bs.family(), inst, gp.name(), 10.0, null,
                        gp.unit(), "", gp.displayLabel(), null, null, bridgeReason,
                        List.of(), List.of(),
                        "{\"kind\":\"set_param\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                + ",\"param\":\"" + gp.name() + "\",\"value\":10.0}")));
                bs.findParam("VOLUME_LEVEL").ifPresent(lp -> validatedActions.add(new Fm9Action(
                        "set_param", bs.family(), inst, lp.name(), 0.0, null,
                        lp.unit(), "", lp.displayLabel(), null, null, bridgeReason,
                        List.of(), List.of(),
                        "{\"kind\":\"set_param\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                + ",\"param\":\"" + lp.name() + "\",\"value\":0.0}")));
                bs.findParam("VOLUME_BYPASSMODE").ifPresent(bp -> {
                    int ord = bp.resolveOptionOrdinal("THRU");
                    if (ord >= 0) {
                        validatedActions.add(new Fm9Action(
                                "set_enum", bs.family(), inst, bp.name(), (double) ord, null,
                                bp.optionAt(ord), "", bp.displayLabel(), null, null, bridgeReason,
                                List.of(), List.of(),
                                "{\"kind\":\"set_enum\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                        + ",\"param\":\"" + bp.name() + "\",\"option\":\"" + bp.optionAt(ord) + "\"}"));
                    }
                });
                validatedActions.add(new Fm9Action(
                        "set_bypass", bs.family(), inst, "", null, Boolean.FALSE,
                        "", "", "", null, null, bridgeReason,
                        List.of(), List.of(),
                        "{\"kind\":\"set_bypass\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                + ",\"bypassed\":false}"));
            }

            // Something that was like this before the plan is reported, not rewritten.
            for (int eid : guard.leakingDry()) {
                if (!sawTopologyAction && !touchedEffectIds.contains(eid)) {
                    continue;
                }
                Double mix = mixAfterPlan.get(eid);
                planWarnings.add(Fm9GridModel.labelFor(eid, catalog) + " runs on a parallel row alongside the dry "
                        + "signal" + (mix != null ? String.format(Locale.ROOT, " at Mix %.0f%%", mix) : "")
                        + ", so the dry signal is doubled there. This plan leaves it as it is; set its Mix to 100% "
                        + "and blend with its Level to fix that.");
            }

            // The guard must never be the reason the guitar disappears; a plan that sets every path to
            // 100% wet itself is told so.
            if (sawTopologyAction || !writtenMixByEid.isEmpty()) {
                Set<Integer> wetByMix = new LinkedHashSet<>();
                mixAfterPlan.forEach((eid, mix) -> {
                    if (mix >= Fm9TopologyValidator.WET_ONLY_MIX_PCT) {
                        wetByMix.add(eid);
                    }
                });
                Set<Integer> wetAfterPlan = new LinkedHashSet<>(wetByMix);
                wetAfterPlan.addAll(madeWetOnlyByGuard);
                if (!Fm9TopologyValidator.hasDryPath(simGrid, catalog, wetAfterPlan)) {
                    if (Fm9TopologyValidator.hasDryPath(simGrid, catalog, wetByMix)) {
                        allBlockingErrors.add("Parallel Wet-Only Guard: making "
                                + labels(madeWetOnlyByGuard, catalog) + " wet-only would leave no dry signal path "
                                + "from INPUT to OUTPUT. Keep one lane dry (\"wet_only\": false).");
                    } else if (!wetByMix.isEmpty()
                            && Fm9TopologyValidator.hasDryPath(simGrid, catalog, Set.of())) {
                        planWarnings.add("After this plan no dry signal reaches the output: every path runs through a "
                                + "block at 100% Mix (" + labels(wetByMix, catalog) + "). Lower one Mix or keep a "
                                + "dry lane unless a fully wet sound is intended.");
                    }
                }
            }
        }

        if (!planWarnings.isEmpty() && !validatedActions.isEmpty()) {
            Fm9Action first = validatedActions.get(0);
            List<String> mergedWarnings = new ArrayList<>(first.validationWarnings());
            for (String w : planWarnings) {
                if (!mergedWarnings.contains(w)) {
                    mergedWarnings.add(w);
                }
            }
            validatedActions.set(0, withWarnings(first, mergedWarnings));
        }

        // D7 Scene Revert warning when mutating bypass/channel across multiple scenes
        if (scenesVisited.size() > 1 && mutatedSceneLevelState && !validatedActions.isEmpty()) {
            Fm9Action first = validatedActions.get(0);
            List<String> w = new ArrayList<>(first.validationWarnings());
            w.add("Multi-scene edits require FM9 Setup -> MIDI/Remote -> Scene Revert = OFF so volatile scene edits persist.");
            validatedActions.set(0, withWarnings(first, w));
        }

        // Compute untouched on-grid blocks ("inherits")
        List<String> inherits = new ArrayList<>();
        if (rig != null && rig.connected()) {
            for (RigBlockSnapshot blk : rig.blocks()) {
                if (!touchedEffectIds.contains(blk.effectId())
                        && !"INPUT".equals(blk.family())
                        && !"OUTPUT".equals(blk.family())) {
                    inherits.add(blk.gridLabel() + " " + blk.instance());
                }
            }
        }

        return new ValidatedPlan(
                List.copyOf(validatedActions),
                List.copyOf(allBlockingErrors),
                List.copyOf(inherits),
                simGrid,
                gridDiff,
                estimatedCpuPct
        );
    }

    /**
     * The instance number a block token carries: {@code "DELAY 2"} and {@code "DELAY2"} give 2. Returns 0 when
     * the token has no number and -1 when it ends in a number the FM9 has no instance for.
     */
    static int instanceInToken(String blockToken) {
        if (blockToken == null) {
            return 0;
        }
        String s = blockToken.strip();
        int digits = 0;
        while (digits < s.length() && Character.isDigit(s.charAt(s.length() - 1 - digits))) {
            digits++;
        }
        if (digits == 0 || digits == s.length()) {
            return 0;
        }
        if (digits > 1) {
            return -1;
        }
        int inst = s.charAt(s.length() - 1) - '0';
        return inst >= 1 && inst <= 4 ? inst : -1;
    }

    private static RawActionItem withInstance(RawActionItem item, int instance) {
        return new RawActionItem(
                item.kind(), item.block(), instance, item.param(), item.value(), item.option(), item.typeName(),
                item.bypassed(), item.channel(), item.bank(), item.slot(), item.position(), item.reason(),
                item.rawJson(), item.afterBlock(), item.beforeBlock(), item.bridgeWithShunt(),
                item.parallelBranch(), item.topologySpec());
    }

    /** Why a block that is already placed is not where an insert's anchors want it ({@code ""} when it is). */
    private static String misplacedAgainstAnchors(
            Fm9GridModel grid,
            GridCoord at,
            RawActionItem item,
            Fm9UnifiedCatalog catalog
    ) {
        if (!item.afterBlock().isBlank()) {
            Optional<GridCoord> anchor = Fm9GridLayoutSolver.resolveOnGrid(grid, BlockRef.parse(item.afterBlock()), catalog);
            if (anchor.isEmpty() || !Fm9GridLayoutSolver.isNextBlockBehind(grid, anchor.get(), at)) {
                return "not directly after " + item.afterBlock();
            }
        }
        if (!item.beforeBlock().isBlank()) {
            Optional<GridCoord> anchor = Fm9GridLayoutSolver.resolveOnGrid(grid, BlockRef.parse(item.beforeBlock()), catalog);
            if (anchor.isEmpty() || !Fm9GridLayoutSolver.isNextBlockBehind(grid, at, anchor.get())) {
                return "not directly before " + item.beforeBlock();
            }
        }
        return "";
    }

    /** Records the cells that held a block before a grid edit and hold a shunt after it. */
    private static void noteVacatedCells(Fm9GridModel before, Fm9GridModel after, Set<GridCoord> vacated) {
        for (CellState was : before.allCells()) {
            if (was.isBlock() && after.cellAt(was.row(), was.col()).shunt()) {
                vacated.add(was.coord());
            }
        }
    }

    /**
     * Removes branches that this plan left with nothing but shunts on them.
     *
     * <p>A branch is only removed when it leaves its split on another row (the lane that continues the
     * split's own row is the main one and stays bridged) and when the dry signal still reaches the output
     * without it, so the one lane that carries the guitar is never taken away.
     */
    private static Fm9GridModel pruneBranchesLeftBare(
            Fm9GridModel grid,
            Set<GridCoord> vacated,
            Map<Integer, Double> mixAfterPlan,
            Fm9UnifiedCatalog catalog,
            List<String> notes
    ) {
        Set<Integer> wetOnly = new LinkedHashSet<>();
        mixAfterPlan.forEach((eid, mix) -> {
            if (mix >= Fm9TopologyValidator.WET_ONLY_MIX_PCT) {
                wetOnly.add(eid);
            }
        });
        Fm9GridModel current = grid;
        boolean pruned = true;
        while (pruned) {
            pruned = false;
            for (List<GridCoord> lane : Fm9TopologyValidator.bareParallelLanes(current, catalog)) {
                GridCoord first = lane.get(0);
                boolean emptiedByThisPlan = lane.stream().anyMatch(vacated::contains);
                boolean leavesItsSplitOnAnotherRow = current.incomingNeighbors(first.row(), first.col()).stream()
                        .noneMatch(src -> src.row() == first.row());
                if (!emptiedByThisPlan || !leavesItsSplitOnAnotherRow) {
                    continue;
                }
                Fm9GridModel.Builder b = current.toBuilder();
                for (GridCoord c : lane) {
                    b.clearCell(c.row(), c.col(), false);
                    b.clearAllCablesAt(c.row(), c.col());
                }
                Fm9GridModel without = b.build();
                if (Fm9TopologyValidator.hasDryPath(current, catalog, wetOnly)
                        && !Fm9TopologyValidator.hasDryPath(without, catalog, wetOnly)) {
                    continue; // it is the lane that carries the dry signal
                }
                notes.add("The branch on row R" + (first.row() + 1) + " was left with no blocks on it and is "
                        + "removed too: an empty branch would be a second copy of the dry signal.");
                current = without;
                pruned = true;
                break;
            }
        }
        return current;
    }

    private static Double liveNumeric(RigBlockSnapshot liveBlock, String paramName) {
        if (liveBlock == null || paramName == null || paramName.isBlank()) {
            return null;
        }
        DecodedParamValue v = liveBlock.params().get(paramName);
        return v == null || !Double.isFinite(v.numericValue()) ? null : Double.valueOf(v.numericValue());
    }

    private static String liveOption(RigBlockSnapshot liveBlock, String paramName) {
        if (liveBlock == null || paramName == null || paramName.isBlank()) {
            return "";
        }
        DecodedParamValue v = liveBlock.params().get(paramName);
        return v == null ? "" : v.optionLabel().strip();
    }

    private static String labels(Set<Integer> effectIds, Fm9UnifiedCatalog catalog) {
        return effectIds.stream().map(eid -> Fm9GridModel.labelFor(eid, catalog)).collect(Collectors.joining(", "));
    }

    private static void seedAllChannelSubtypes(
            RigBlockSnapshot blk,
            Fm9UnifiedCatalog catalog,
            Map<String, String> out
    ) {
        Optional<BlockSpec> bOpt = catalog.blockByEffectId(blk.effectId());
        if (bOpt.isEmpty() || bOpt.get().primaryTypePid() == null) {
            return;
        }
        BlockSpec b = bOpt.get();
        int tPid = b.primaryTypePid();
        Optional<ParamSpec> tp = b.paramByPid(tPid);
        if (tp.isEmpty()) {
            return;
        }
        int stride = blk.channelStride();
        int[] words = blk.rawAllChannelsWire16();
        for (int ch = 0; ch < blk.channelsSupported(); ch++) {
            int idx = ch * stride + tPid;
            if (idx >= 0 && idx < words.length) {
                String name = tp.get().optionAt(words[idx]);
                if (!name.isBlank()) {
                    out.putIfAbsent(chKey(blk.effectId(), ch), name);
                }
            }
        }
    }

    private static void seedDefaultSubtypeIfMissing(
            int eid,
            Map<Integer, Integer> activeChannelByEid,
            Map<String, String> activeSubtypeByEidCh,
            Fm9UnifiedCatalog catalog
    ) {
        int ch = activeChannelByEid.computeIfAbsent(eid, k -> 0);
        String key = chKey(eid, ch);
        if (!activeSubtypeByEidCh.containsKey(key)) {
            catalog.blockByEffectId(eid).ifPresent(b -> {
                if (!b.subtypes().isEmpty()) {
                    activeSubtypeByEidCh.put(key, b.subtypes().get(0).name());
                }
            });
        }
    }

    private static String chKey(int eid, int ch) {
        return eid + ":" + ch;
    }

    private static Fm9Action withWarnings(Fm9Action a, List<String> warnings) {
        return new Fm9Action(
                a.kind(), a.block(), a.instance(), a.param(), a.value(), a.bypassed(),
                a.typeName(), a.position(), a.ref(), a.bank(), a.pedal(), a.reason(),
                a.validationErrors(), warnings, a.rawJson());
    }

    private static String buildInactiveSubtypeMessage(BlockSpec b, SubtypeSpec sub, ParamSpec p) {
        String custom = sub.repairHintFor(p.name());
        if (!custom.isBlank()) {
            return p.name() + " is inactive on subtype '" + sub.name() + "' — '" + sub.name() + "' " + custom;
        }
        return p.name() + " ('" + p.displayLabel() + "') is inactive on " + b.family() + " subtype '"
                + sub.name() + "'. Active controls on '" + sub.name() + "' are: " + sampleActiveNames(b, sub);
    }

    private static String sampleActiveNames(BlockSpec b, SubtypeSpec sub) {
        List<ParamSpec> active = sub != null ? b.activeParamsFor(sub.name()) : b.params();
        return active.stream()
                .filter(p -> !p.hidden() && !p.name().endsWith("_BYPASS") && !p.name().endsWith("_SCENEIGNORE"))
                .limit(22)
                .map(p -> p.name() + " ('" + (sub != null ? sub.effectiveLabel(p) : p.displayLabel()) + "')")
                .collect(Collectors.joining(", "));
    }

    private static String formatOptionSample(List<String> options) {
        List<String> clean = options.stream().map(String::strip).toList();
        if (clean.size() <= 30) {
            return clean.toString();
        }
        List<String> sample = new ArrayList<>(clean.subList(0, 12));
        for (String musical : List.of("1/16", "1/8 TRIP", "1/8", "1/8 DOT", "1/4 TRIP", "1/4", "1/4 DOT", "1/2")) {
            if (clean.contains(musical) && !sample.contains(musical)) {
                sample.add(musical);
            }
        }
        return sample + " ... (" + clean.size() + " options total)";
    }

    private static void checkModifierWarning(RigBlockSnapshot liveBlock, ParamSpec p, List<String> warnings) {
        if (liveBlock == null) {
            return;
        }
        DecodedParamValue pv = liveBlock.params().get(p.name());
        if (pv != null && pv.modifierDriven()) {
            warnings.add(p.name() + " is currently controlled by modifier " + pv.modifierSource());
        }
    }

    private static String formatParamDisplayRef(ParamSpec p, String humanLabel, String activeSubtype) {
        String base = humanLabel + " (" + p.name() + ")";
        if (activeSubtype != null && !activeSubtype.isBlank()) {
            return "[" + activeSubtype + "] " + humanLabel;
        }
        return base;
    }

    private static Fm9Action toDomainAction(
            RawActionItem item,
            String resolvedBlock,
            String resolvedParam,
            String typeOrOption,
            Double value,
            String ref,
            List<String> errors,
            List<String> warnings
    ) {
        return new Fm9Action(
                item.kind(),
                resolvedBlock,
                Math.max(1, item.instance()),
                resolvedParam,
                value,
                item.bypassed(),
                typeOrOption,
                item.position(),
                ref,
                item.bank(),
                item.slot(),
                item.reason(),
                errors,
                warnings,
                item.rawJson()
        );
    }
}
