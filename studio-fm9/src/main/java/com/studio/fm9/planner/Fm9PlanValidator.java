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
import com.studio.fm9.grid.Fm9TopologyDiffEngine;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9TopologyValidator.TopologyAudit;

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
        Set<Integer> solverMarkedParallelWetIds = new LinkedHashSet<>();
        Map<Integer, Double> writtenMixByEid = new HashMap<>();
        Map<Integer, String> writtenBypassModeByEid = new HashMap<>();
        Set<Integer> writtenLevelEids = new HashSet<>();
        Set<Integer> scenesVisited = new LinkedHashSet<>();
        if (rig != null && rig.connected()) {
            scenesVisited.add(rig.activeScene());
        }
        boolean mutatedSceneLevelState = false;
        boolean sawTopologyAction = false;

        List<Fm9Action> validatedActions = new ArrayList<>(spec.actions().size());

        int actionNum = 0;
        for (RawActionItem item : spec.actions()) {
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
                    solverMarkedParallelWetIds.addAll(sr.parallelWetEffectIds());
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
                    simGrid = sr.grid();
                    onGridEffectIds.clear();
                    onGridEffectIds.addAll(simGrid.occupiedBlockEffectIds());
                    solverMarkedParallelWetIds.addAll(sr.parallelWetEffectIds());
                    for (int eid : onGridEffectIds) {
                        seedDefaultSubtypeIfMissing(eid, activeChannelByEffectId, activeSubtypeByEidCh, catalog);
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
            int inst = item.instance() > 0 ? item.instance() : Fm9UnifiedCatalog.extractTrailingInstance(rawBlock);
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
                    itemWarnings.add(b.gridLabel() + " " + inst + " is already on the grid (safe no-op).");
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
                    simGrid = sr.grid();
                    onGridEffectIds.remove(eid);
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
                    simGrid = sr.grid();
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

        // Run total-collector Fm9TopologyValidator whenever topology changed or grid is populated
        Fm9GridDiff gridDiff = hasLiveGrid || sawTopologyAction
                ? Fm9TopologyDiffEngine.diff(initialGrid, simGrid, catalog)
                : Fm9GridDiff.none();
        double estimatedCpuPct = catalog.estimateDspLoadPct(simGrid.occupiedBlockEffectIds(), reverbQualityByEid);

        if (sawTopologyAction || (hasLiveGrid && !simGrid.occupiedBlockEffectIds().isEmpty())) {
            TopologyAudit audit = Fm9TopologyValidator.audit(simGrid, catalog, reverbQualityByEid);
            estimatedCpuPct = audit.estimatedCpuPct();
            if (sawTopologyAction) {
                allBlockingErrors.addAll(audit.blockingErrors());
                if (!audit.warnings().isEmpty() && !validatedActions.isEmpty()) {
                    Fm9Action first = validatedActions.get(0);
                    List<String> mergedWarnings = new ArrayList<>(first.validationWarnings());
                    mergedWarnings.addAll(audit.warnings());
                    validatedActions.set(0, withWarnings(first, mergedWarnings));
                }
            }

            // D2 Parallel Wet-Only Guard (blocks explicit Mix < 99% or THRU bypass; auto-injects omitted wet-only settings!)
            Set<Integer> parallelWetIds = new LinkedHashSet<>(solverMarkedParallelWetIds);
            if (sawTopologyAction) {
                parallelWetIds.addAll(audit.parallelWetEffectIds());
            } else {
                // Even without structural change, guard any block already on a parallel wet branch that this plan edits!
                for (int eid : audit.parallelWetEffectIds()) {
                    if (touchedEffectIds.contains(eid)) {
                        parallelWetIds.add(eid);
                    }
                }
            }

            for (int eid : parallelWetIds) {
                Optional<BlockSpec> bsOpt = catalog.blockByEffectId(eid);
                Optional<BlockRoutingProfile> rpOpt = catalog.routingProfileByEffectId(eid);
                if (bsOpt.isEmpty() || rpOpt.isEmpty()) {
                    continue;
                }
                BlockSpec bs = bsOpt.get();
                BlockRoutingProfile rp = rpOpt.get();
                int inst = bs.instanceForEffectId(eid);
                String blkTag = bs.family() + " " + inst;

                // 1. Check explicit Mix violation
                if (!rp.mixParam().isBlank()) {
                    Double explicitMix = writtenMixByEid.get(eid);
                    if (explicitMix != null && explicitMix < 99.0) {
                        allBlockingErrors.add("Parallel Wet-Only Guard: " + blkTag
                                + " sits on a parallel branch alongside a dry path — setting " + rp.mixParam()
                                + " = " + explicitMix + "% causes +6 dB dry doubling and comb filtering. "
                                + "Set " + rp.mixParam() + " = 100.0 and blend wet level via " + rp.levelParam()
                                + " (e.g. -10 to -6 dB), with " + rp.bypassModeParam() + " = \""
                                + rp.preferredParallelBypassMode() + "\".");
                    } else if (explicitMix == null && sawTopologyAction) {
                        // Auto-inject Mix = 100% cleanly!
                        Optional<ParamSpec> mp = bs.findParam(rp.mixParam());
                        if (mp.isPresent()) {
                            validatedActions.add(new Fm9Action(
                                    "set_param", bs.family(), inst, mp.get().name(), 100.0, null,
                                    "%", "", mp.get().displayLabel(), null, null,
                                    "Auto-injected parallel wet-only guard (100% wet prevents +6 dB dry doubling)",
                                    List.of(), List.of(),
                                    "{\"kind\":\"set_param\",\"block\":\"" + bs.family() + "\",\"instance\":" + inst
                                            + ",\"param\":\"" + mp.get().name() + "\",\"value\":100.0}"));
                        }
                    }
                }

                // 2. Check explicit Bypass Mode violation
                if (!rp.bypassModeParam().isBlank() && !rp.preferredParallelBypassMode().isBlank()) {
                    String explicitByp = writtenBypassModeByEid.get(eid);
                    if (explicitByp != null && "THRU".equalsIgnoreCase(explicitByp)) {
                        allBlockingErrors.add("Parallel Wet-Only Guard: " + blkTag
                                + " sits on a parallel wet branch — setting " + rp.bypassModeParam()
                                + " = \"THRU\" leaks a second dry signal (+6 dB boost / comb filter) when bypassed. "
                                + "Use \"" + rp.preferredParallelBypassMode() + "\".");
                    } else if (explicitByp == null && sawTopologyAction) {
                        Optional<ParamSpec> bp = bs.findParam(rp.bypassModeParam());
                        if (bp.isPresent()) {
                            int ord = bp.get().resolveOptionOrdinal(rp.preferredParallelBypassMode());
                            if (ord >= 0) {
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
                }

                // 3. Auto-inject tasteful -9 dB wet level if Mix was auto-injected & Level was omitted
                if (!rp.levelParam().isBlank() && !writtenLevelEids.contains(eid)
                        && writtenMixByEid.get(eid) == null && sawTopologyAction) {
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
                item.instance(),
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
