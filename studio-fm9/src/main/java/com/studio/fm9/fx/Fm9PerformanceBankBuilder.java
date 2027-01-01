package com.studio.fm9.fx;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.studio.events.ActiveChord;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9PlanBaseline;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.LiveParamWrite;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockRoutingProfile;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.fx.Fm9FxProfileRouter.ParallelAnchor;
import com.studio.fm9.grid.Fm9GridLayoutSolver;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ParallelBranchSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.SolveResult;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9DeviceClient.PendingWriteOp;
import com.studio.fm9.sysex.Fm9TaperLaws;

/**
 * 1-Click Zero-LLM Performance Sync FX Bank pre-stager.
 *
 * <p>Stages parallel wet-only {@code PITCH 1} (Ch A–D), {@code RESONATOR 1} (Ch A–D), and for
 * {@link BankTier#FULL}, {@code SYNTH 1} (Ch A–D merging upstream of {@code REVERB 1}) onto the
 * active preset with hardware CPU ceiling protection ({@code <= 80%}) and single-click {@code Undo}
 * preservation — turning every mid-jam profile switch into a {@code ~6–15 ms} Tier-0 switch.
 */
public final class Fm9PerformanceBankBuilder {

    public enum BankTier {
        LITE("Lite Bank (Pitch + Resonator)"),
        FULL("Full Bank (Pitch + Resonator + Synth)");

        private final String label;

        BankTier(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record BankPreview(
            boolean feasible,
            double currentCpuPct,
            double projectedCpuPct,
            List<String> blocksToAdd,
            String summary,
            String errorMessage
    ) {
        public BankPreview {
            blocksToAdd = blocksToAdd == null ? List.of() : List.copyOf(blocksToAdd);
            summary = summary == null ? "" : summary;
            errorMessage = errorMessage == null ? "" : errorMessage;
        }
    }

    public record BankLoadResult(
            boolean ok,
            String summary,
            Fm9PlanProposal stagedProposal,
            List<String> details
    ) {
        public BankLoadResult {
            summary = summary == null ? "" : summary;
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    private Fm9PerformanceBankBuilder() {
    }

    /** Estimates DSP CPU &amp; missing blocks for {@code tier} without transmitting any MIDI. */
    public static BankPreview preview(
            BankTier tier,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog
    ) {
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(catalog, "catalog");
        if (rig == null || !rig.connected()) {
            return new BankPreview(false, 0.0, 0.0, List.of(), "", "FM9 is unplugged.");
        }
        Fm9GridModel liveGrid = Fm9GridModel.fromSnapshot(rig, catalog);
        double estCpu = catalog.estimateDspLoadPct(liveGrid.occupiedBlockEffectIds(), Map.of());
        double curCpu = rig.hasHardwareCpu()
                ? rig.hardwareCpuPct()
                : (estCpu + Fm9FxProfileRouter.UNKNOWN_HW_CPU_MARGIN_PCT);

        List<String> targetFamilies = tier == BankTier.FULL
                ? List.of("PITCH", "RESONATOR", "SYNTH")
                : List.of("PITCH", "RESONATOR");

        List<String> toAdd = new ArrayList<>();
        double addCpu = 0.0;
        for (String fam : targetFamilies) {
            boolean present = Fm9FxProfileRouter.findLiveBlock(rig, fam, 1).isPresent();
            if (!present) {
                toAdd.add(fam + " 1");
                // Bank stages Quad Diatonic Delay in PITCH Ch B, so budget worst-case real FM9 Pitch DSP!
                String worstSubtype = "PITCH".equals(fam) ? "Quad Diatonic Delay" : "";
                addCpu += Fm9FxProfileRouter.estimateAddedBlockCpuPct(fam, worstSubtype, catalog);
            }
        }
        double projected = curCpu + addCpu;
        double safeCeiling = Math.min(Fm9FxProfileRouter.SAFE_ADD_CPU_CEILING_PCT, catalog.cpuCeilingPct());
        boolean feasible = projected <= safeCeiling;
        String sum = String.format(Locale.ROOT, "%s · CPU %.0f%% → %.0f%%",
                tier == BankTier.FULL ? "Full Bank" : "Lite Bank", curCpu, projected);
        String advice = feasible ? "" : Fm9FxProfileRouter.suggestRemovableHeavyBlocks(rig, catalog);
        String err = feasible ? "" : String.format(Locale.ROOT,
                "Refused %s: projected FM9 DSP load %.1f%% exceeds %.0f%% safe limit.%s",
                tier == BankTier.FULL ? "Full Bank" : "Lite Bank", projected, safeCeiling,
                advice.isEmpty() ? " Switch to a lighter preset or free heavy blocks first."
                        : (" Free unused block(s) first (e.g., " + advice + ") or use a lighter preset."));
        return new BankPreview(feasible, curCpu, projected, toAdd, sum, err);
    }

    /**
     * Stages the requested Performance Bank onto the active FM9 preset (zero LLM calls),
     * auto-arming {@code Undo} if unarmed and leaving all bank blocks bypassed on Channel A
     * ready for instant Tier-0 engagement.
     */
    public static BankLoadResult loadBank(
            BankTier tier,
            Fm9ToneService service,
            FullRigSnapshot cachedRig,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode keyMode,
            ActiveChord chord,
            Fm9MusicalSyncConfig syncConfig,
            boolean stageOnly
    ) {
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(catalog, "catalog");

        FullRigSnapshot fresh = service.fetchFullSnapshot().orElse(cachedRig);
        BankPreview prev = preview(tier, fresh, catalog);
        if (!prev.feasible()) {
            return new BankLoadResult(false, prev.errorMessage(), null, List.of());
        }

        List<String> targetFamilies = tier == BankTier.FULL
                ? List.of("PITCH", "RESONATOR", "SYNTH")
                : List.of("PITCH", "RESONATOR");

        // 1. Build validated topology placement proposal for any missing bank blocks
        if (stageOnly) {
            Fm9PlanProposal fullStaged = buildFullStagedBankProposal(
                    tier, targetFamilies, fresh, catalog, keyMode, chord, syncConfig);
            if (fullStaged != null && fullStaged.ok()) {
                return new BankLoadResult(true, "Staged " + prev.summary() + " on Diff Overlay.", fullStaged, List.of());
            }
            return new BankLoadResult(false,
                    fullStaged != null ? fullStaged.error() : "Could not build staged Performance Bank proposal.",
                    null, List.of());
        }
        Fm9PlanProposal topoProp = buildTopologyPlacementProposal(tier, targetFamilies, fresh, catalog);

        Fm9DeviceClient client = service.directRigApi()
                .filter(Fm9DeviceClient.class::isInstance)
                .map(Fm9DeviceClient.class::cast)
                .orElse(null);
        if (client == null) {
            return new BankLoadResult(false, "Direct FM9 hardware API unavailable.", null, List.of());
        }

        // Auto-arm Undo once before touching topology or channels (preserving any existing Undo point!)
        if (client.armPreApplyUndoIfUnarmed("Before Load " + prev.summary(), fresh).isEmpty()) {
            return new BankLoadResult(false, "Could not capture Undo point — nothing changed.", null, List.of());
        }

        List<String> details = new ArrayList<>();
        if (topoProp != null) {
            if (!topoProp.ok()) {
                return new BankLoadResult(false, topoProp.error(), null, List.of());
            }
            Fm9ApplyReport applyRes = service.applyPlan(topoProp, true);
            details.addAll(applyRes.details());
            if (!applyRes.ok()) {
                return new BankLoadResult(false, "Bank topology placement failed: " + applyRes.summary(), null, details);
            }
        }

        // Re-read grid to confirm exact serial vs. parallel placement of each bank block
        FullRigSnapshot postTopo = client.readFullRigSnapshot();
        Fm9GridModel grid = Fm9GridModel.fromSnapshot(postTopo, catalog);

        // 2. Populate Channels A..D on each bank block, then park on Ch A + bypassed for instant Tier 0!
        Map<String, List<Fm9FxProfile>> bankChannelProfiles = buildChannelProfiles(tier);
        int channelsPopulated = 0;
        int channelFailures = 0;

        for (String fam : targetFamilies) {
            Optional<RigBlockSnapshot> blkOpt = Fm9FxProfileRouter.findLiveBlock(postTopo, fam, 1);
            if (blkOpt.isEmpty()) {
                channelFailures++;
                details.add("✗ " + fam + " 1 missing after placement");
                continue;
            }
            RigBlockSnapshot blk = blkOpt.get();
            boolean parallel = Fm9FxProfileRouter.isBlockOnParallelLane(blk, grid);
            List<Fm9FxProfile> fourChannels = bankChannelProfiles.getOrDefault(fam, List.of());

            for (int chIdx = 0; chIdx < Math.min(4, fourChannels.size()); chIdx++) {
                String chLetter = String.valueOf((char) ('A' + chIdx));
                Fm9FxProfile prof = fourChannels.get(chIdx);
                if (!client.setChannel(fam, 1, chLetter)) {
                    channelFailures++;
                    details.add("✗ Could not select " + fam + " 1 Ch " + chLetter);
                    continue;
                }
                List<PendingWriteOp> ops = buildFullChannelOps(
                        prof, blk.effectId(), fam, catalog, parallel, keyMode, chord, syncConfig);
                List<WriteVerificationResult> vr = client.executeAndVerifyBlockBatch(blk.effectId(), ops);
                boolean chOk = vr.stream().allMatch(WriteVerificationResult::ok);
                if (chOk) {
                    channelsPopulated++;
                    details.add("✓ " + blk.gridLabel() + " 1 Ch " + chLetter + " ← " + prof.name());
                } else {
                    channelFailures++;
                    details.add("⚠ " + blk.gridLabel() + " 1 Ch " + chLetter + " had unverified param(s)");
                }
            }

            // Return each bank block to Channel A & bypassed (ready for instant ~6-15ms Tier 0 engagement!)
            client.setChannel(fam, 1, "A");
            client.setBypass(fam, 1, true);
        }

        boolean ok = channelFailures == 0 && channelsPopulated > 0;
        String summary = ok
                ? ("✓ Loaded " + prev.summary() + " (" + channelsPopulated + " Tier-0 channels staged; Undo armed)")
                : ("⚠ Loaded " + prev.summary() + " with " + channelFailures + " issue(s)");
        return new BankLoadResult(ok, summary, null, details);
    }

    /**
     * Builds a complete single-proposal {@code Stage Diff} Performance Bank plan that places any missing
     * blocks AND populates Channels {@code A–D} (with live musical-sync values baked in), parking every
     * bank block on Channel A bypassed so confirming Diff Overlay immediately unlocks Tier 0 switching.
     */
    private static Fm9PlanProposal buildFullStagedBankProposal(
            BankTier tier,
            List<String> targetFamilies,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode keyMode,
            ActiveChord chord,
            Fm9MusicalSyncConfig syncConfig
    ) {
        Fm9GridModel workingGrid = Fm9GridModel.fromSnapshot(rig, catalog);
        List<RawActionItem> items = new ArrayList<>();
        Map<String, Boolean> parallelByFamily = new LinkedHashMap<>();

        for (String fam : targetFamilies) {
            Optional<RigBlockSnapshot> existing = Fm9FxProfileRouter.findLiveBlock(rig, fam, 1);
            if (existing.isPresent()) {
                parallelByFamily.put(fam, Fm9FxProfileRouter.isBlockOnParallelLane(existing.get(), workingGrid));
                continue;
            }
            BlockSpec spec = catalog.block(fam).orElse(null);
            if (spec == null) {
                continue;
            }
            BlockRef ref = new BlockRef(fam, 1);
            Optional<ParallelAnchor> anchor = Fm9FxProfileRouter.chooseBestParallelAnchor(workingGrid, ref, fam, catalog);
            if (anchor.isPresent()) {
                ParallelAnchor a = anchor.get();
                ParallelBranchSpec branch = new ParallelBranchSpec(a.splitFrom(), a.mergeInto(), List.of(ref), true);
                SolveResult sr = Fm9GridLayoutSolver.applyAddParallelBranch(workingGrid, branch, catalog);
                if (sr.ok()) {
                    workingGrid = sr.grid();
                    parallelByFamily.put(fam, true);
                    items.add(Fm9FxProfileRouter.parallelBranchItem(
                            a.splitFrom(), a.mergeInto(), List.of(ref),
                            "Stage " + spec.gridLabel() + " 1 on parallel wet-only bank lane"));
                    continue;
                }
            }
            SolveResult ins = Fm9GridLayoutSolver.applyInsertBlock(
                    workingGrid, ref, new BlockRef("CAB", 1), null, "post", catalog);
            if (!ins.ok()) {
                return new Fm9PlanProposal(false, "", "", false, rig.presetNumber(), List.of(), List.of(), "[]",
                        "No grid space available to place " + fam + " 1 for Performance Bank.");
            }
            workingGrid = ins.grid();
            parallelByFamily.put(fam, false);
            items.add(Fm9FxProfileRouter.insertBlockItem(fam, 1, "CAB 1", "post", "Stage " + fam + " 1"));
        }

        // Append Channels A..D configuration for every bank block, then return to Channel A bypassed
        Map<String, List<Fm9FxProfile>> bankChannelProfiles = buildChannelProfiles(tier);
        for (String fam : targetFamilies) {
            BlockSpec blkSpec = catalog.block(fam).orElse(null);
            if (blkSpec == null) {
                continue;
            }
            boolean parallel = parallelByFamily.getOrDefault(fam, false);
            List<Fm9FxProfile> fourChannels = bankChannelProfiles.getOrDefault(fam, List.of());
            for (int chIdx = 0; chIdx < Math.min(4, fourChannels.size()); chIdx++) {
                String chLetter = String.valueOf((char) ('A' + chIdx));
                Fm9FxProfile prof = fourChannels.get(chIdx);
                items.add(Fm9FxProfileRouter.channelItem(
                        fam, 1, chLetter, "Select " + blkSpec.gridLabel() + " 1 Ch " + chLetter + " (" + prof.name() + ")"));
                if (!prof.subtype().isBlank() && blkSpec.primaryTypePid() != null) {
                    items.add(Fm9FxProfileRouter.typeItem(fam, 1, prof.subtype(), prof.name()));
                }
                Set<String> drivenParams = prof.syncBinding() != null
                        ? prof.syncBinding().drivenParamNames()
                        : Set.of();
                Map<String, String> enums = Fm9FxProfileRouter.adaptEnumsForPlacement(prof, blkSpec, catalog, parallel);
                for (Map.Entry<String, String> e : enums.entrySet()) {
                    if (!drivenParams.contains(e.getKey())) {
                        items.add(Fm9FxProfileRouter.enumItem(fam, 1, e.getKey(), e.getValue(), prof.name()));
                    }
                }
                Map<String, Double> params = Fm9FxProfileRouter.adaptParamsForPlacement(prof, blkSpec, catalog, parallel);
                for (Map.Entry<String, Double> e : params.entrySet()) {
                    if (!drivenParams.contains(e.getKey())) {
                        items.add(Fm9FxProfileRouter.paramItem(fam, 1, e.getKey(), e.getValue(), prof.name()));
                    }
                }
                Double f1 = prof.staticParams().get("RESONATOR_FDBK1");
                Boolean negHint = f1 == null ? null : (f1 < 0.0);
                List<LiveParamWrite> syncWrites = Fm9FxProfileRouter.computeDynamicSyncWrites(
                        prof, null, keyMode, chord, syncConfig, negHint);
                for (LiveParamWrite w : syncWrites) {
                    Optional<ParamSpec> pOpt = blkSpec.paramByPid(w.pid());
                    if (pOpt.isEmpty()) {
                        continue;
                    }
                    ParamSpec p = pOpt.get();
                    if (p.isEnum()) {
                        items.add(Fm9FxProfileRouter.enumItem(fam, 1, p.name(), p.optionAt(w.ordinal()), "Live Musical Sync"));
                    } else {
                        items.add(Fm9FxProfileRouter.paramItem(fam, 1, p.name(), w.displayValue(), "Live Musical Sync"));
                    }
                }
            }
            items.add(Fm9FxProfileRouter.channelItem(fam, 1, "A", "Park " + blkSpec.gridLabel() + " 1 on Ch A"));
            items.add(Fm9FxProfileRouter.bypassItem(fam, 1, true, "Start bypassed for Tier-0 engagement"));
        }

        String summary = "Stage " + (tier == BankTier.FULL ? "Full" : "Lite") + " Sync FX Performance Bank (Ch A–D)";
        ParsedPlanSpec planSpec = new ParsedPlanSpec(summary, List.of(), items, "[]");
        ValidatedPlan validated = Fm9PlanValidator.validate(planSpec, rig, catalog);
        if (!validated.ok()) {
            return new Fm9PlanProposal(false, summary, "", false, rig.presetNumber(),
                    validated.actions(), validated.inheritedBlocks(), "[]",
                    String.join(" | ", validated.blockingErrors()));
        }
        Set<Integer> touched = new LinkedHashSet<>();
        for (Fm9Action a : validated.actions()) {
            catalog.block(a.block())
                    .ifPresent(b -> b.effectIdForInstance(Math.max(1, a.instance())).ifPresent(touched::add));
        }
        return new Fm9PlanProposal(
                true,
                summary,
                sha256Short(summary + ":" + validated.actions().size()),
                false,
                rig.presetNumber(),
                validated.actions(),
                validated.inheritedBlocks(),
                "[]",
                "",
                validated.targetGrid(),
                validated.gridDiff(),
                validated.estimatedCpuPct(),
                Fm9PlanBaseline.capture(rig, catalog, touched)
        );
    }

    private static Fm9PlanProposal buildTopologyPlacementProposal(
            BankTier tier,
            List<String> targetFamilies,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog
    ) {
        Fm9GridModel workingGrid = Fm9GridModel.fromSnapshot(rig, catalog);
        List<RawActionItem> items = new ArrayList<>();

        for (String fam : targetFamilies) {
            if (Fm9FxProfileRouter.findLiveBlock(rig, fam, 1).isPresent()) {
                continue;
            }
            BlockSpec spec = catalog.block(fam).orElse(null);
            if (spec == null) {
                continue;
            }
            BlockRef ref = new BlockRef(fam, 1);
            Optional<ParallelAnchor> anchor = Fm9FxProfileRouter.chooseBestParallelAnchor(workingGrid, ref, fam, catalog);
            if (anchor.isPresent()) {
                ParallelAnchor a = anchor.get();
                ParallelBranchSpec branch = new ParallelBranchSpec(a.splitFrom(), a.mergeInto(), List.of(ref), true);
                SolveResult sr = Fm9GridLayoutSolver.applyAddParallelBranch(workingGrid, branch, catalog);
                if (sr.ok()) {
                    workingGrid = sr.grid();
                    items.add(Fm9FxProfileRouter.parallelBranchItem(
                            a.splitFrom(), a.mergeInto(), List.of(ref),
                            "Stage " + spec.gridLabel() + " 1 on parallel wet-only bank lane"));
                    // Parallel wet-only safety params + initial bypass
                    catalog.routingProfile(fam).ifPresent(rp -> {
                        if (!rp.mixParam().isBlank()) {
                            items.add(Fm9FxProfileRouter.paramItem(fam, 1, rp.mixParam(), 100.0, "Parallel wet-only"));
                        }
                        if (!rp.levelParam().isBlank()) {
                            items.add(Fm9FxProfileRouter.paramItem(fam, 1, rp.levelParam(), -7.0, "Parallel wet level"));
                        }
                        if (!rp.bypassModeParam().isBlank() && !rp.preferredParallelBypassMode().isBlank()) {
                            items.add(Fm9FxProfileRouter.enumItem(
                                    fam, 1, rp.bypassModeParam(), rp.preferredParallelBypassMode(), "Parallel bypass"));
                        }
                        if (!rp.killDryParam().isBlank()) {
                            spec.findParam(rp.killDryParam()).ifPresent(kp -> {
                                if (kp.isEnum()) {
                                    items.add(Fm9FxProfileRouter.enumItem(fam, 1, kp.name(), "ON", "Kill Dry"));
                                }
                            });
                        }
                    });
                    items.add(Fm9FxProfileRouter.bypassItem(fam, 1, true, "Start bypassed for Tier-0 engagement"));
                    continue;
                }
            }
            // Fallback: post-Cab series insertion if parallel rows are completely full
            SolveResult ins = Fm9GridLayoutSolver.applyInsertBlock(
                    workingGrid, ref, new BlockRef("CAB", 1), null, "post", catalog);
            if (!ins.ok()) {
                return new Fm9PlanProposal(false, "", "", false, rig.presetNumber(), List.of(), List.of(), "[]",
                        "No grid space available to place " + fam + " 1 for Performance Bank.");
            }
            workingGrid = ins.grid();
            items.add(Fm9FxProfileRouter.insertBlockItem(fam, 1, "CAB 1", "post", "Stage " + fam + " 1"));
            items.add(Fm9FxProfileRouter.bypassItem(fam, 1, true, "Start bypassed for Tier-0 engagement"));
        }

        if (items.isEmpty()) {
            return null; // All bank blocks are already on the grid!
        }

        String summary = "Stage " + (tier == BankTier.FULL ? "Full" : "Lite") + " Sync FX Performance Bank";
        ParsedPlanSpec planSpec = new ParsedPlanSpec(summary, List.of(), items, "[]");
        ValidatedPlan validated = Fm9PlanValidator.validate(planSpec, rig, catalog);
        if (!validated.ok()) {
            return new Fm9PlanProposal(false, summary, "", false, rig.presetNumber(),
                    validated.actions(), validated.inheritedBlocks(), "[]",
                    String.join(" | ", validated.blockingErrors()));
        }
        Set<Integer> touched = new LinkedHashSet<>();
        for (Fm9Action a : validated.actions()) {
            catalog.block(a.block())
                    .ifPresent(b -> b.effectIdForInstance(Math.max(1, a.instance())).ifPresent(touched::add));
        }
        return new Fm9PlanProposal(
                true,
                summary,
                sha256Short(summary + ":" + validated.actions().size()),
                false,
                rig.presetNumber(),
                validated.actions(),
                validated.inheritedBlocks(),
                "[]",
                "",
                validated.targetGrid(),
                validated.gridDiff(),
                validated.estimatedCpuPct(),
                Fm9PlanBaseline.capture(rig, catalog, touched)
        );
    }

    private static Map<String, List<Fm9FxProfile>> buildChannelProfiles(BankTier tier) {
        Map<String, List<Fm9FxProfile>> map = new LinkedHashMap<>();

        // PITCH 1 Channels A..D
        Fm9FxProfile pA = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC).orElseThrow();
        Fm9FxProfile pB = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARP_SHIMMER).orElseThrow();
        Fm9FxProfile pC = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SPACE_ARP).orElseThrow();
        Fm9FxProfile pD = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_QUAD_CHOIR).orElseThrow();
        map.put("PITCH", List.of(pA, pB, pC, pD));

        // RESONATOR 1 Channels A..D
        Fm9FxProfile rA = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
        Fm9FxProfile rB = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_ACOUSTIC).orElseThrow();
        Fm9FxProfile rC = rA.asEditableClone("bank-reso-sub", "Deep Sub-Drone Halo")
                .withUpdatedParam("RESONATOR_MASTERFREQ", 0.5, null);
        Fm9FxProfile rD = rA.asEditableClone("bank-reso-wash", "Ambient Resonator Wash")
                .withUpdatedParam("RESONATOR_FDBK1", -84.0, null)
                .withUpdatedParam("RESONATOR_FDBK2", -84.0, null)
                .withUpdatedParam("RESONATOR_LEVEL", -6.0, null);
        map.put("RESONATOR", List.of(rA, rB, rC, rD));

        if (tier == BankTier.FULL) {
            // SYNTH 1 Channels A..D
            Fm9FxProfile sA = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SYNTH_DRONE).orElseThrow();
            Fm9FxProfile sB = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SYNTH_CHORD_PAD).orElseThrow();
            Fm9FxProfile sC = sA.asEditableClone("bank-synth-sine", "Warm Sine Sub-Organ")
                    .withUpdatedParam("SYNTH_TYPE1", null, "SINE")
                    .withUpdatedParam("SYNTH_TYPE2", null, "TRIANGLE")
                    .withUpdatedParam("SYNTH_TYPE3", null, "SINE")
                    .withUpdatedParam("SYNTH_ATTACK1", 300.0, null)
                    .withUpdatedParam("SYNTH_HICUT2", 650.0, null);
            Fm9FxProfile sD = sA.asEditableClone("bank-synth-saw", "Bright Saw Poly-Bloom")
                    .withUpdatedParam("SYNTH_TYPE1", null, "SAWTOOTH")
                    .withUpdatedParam("SYNTH_TYPE2", null, "SAWTOOTH")
                    .withUpdatedParam("SYNTH_ATTACK1", 650.0, null)
                    .withUpdatedParam("SYNTH_HICUT2", 1600.0, null);
            map.put("SYNTH", List.of(sA, sB, sC, sD));
        }
        return map;
    }

    private static List<PendingWriteOp> buildFullChannelOps(
            Fm9FxProfile profile,
            int effectId,
            String family,
            Fm9UnifiedCatalog catalog,
            boolean parallel,
            ParsedKeyMode keyMode,
            ActiveChord chord,
            Fm9MusicalSyncConfig syncConfig
    ) {
        BlockSpec blkSpec = catalog.block(family).orElseThrow();
        List<PendingWriteOp> ops = new ArrayList<>();
        Set<Integer> written = new LinkedHashSet<>();

        if (!profile.subtype().isBlank() && blkSpec.primaryTypePid() != null) {
            Optional<TypeResolution> trOpt = catalog.resolveType(family, profile.subtype());
            if (trOpt.isPresent()) {
                TypeResolution tr = trOpt.get();
                ParamSpec tp = blkSpec.paramByPid(tr.typePid()).orElseThrow();
                ops.add(new PendingWriteOp(effectId, tp.pid(), tp.name(), true, tr.ordinal(), tr.ordinal(), tr.wireOptionName()));
                written.add(tp.pid());
            }
        }

        Map<String, String> enums = Fm9FxProfileRouter.adaptEnumsForPlacement(profile, blkSpec, catalog, parallel);
        for (Map.Entry<String, String> e : enums.entrySet()) {
            Optional<ParamSpec> pOpt = blkSpec.findParam(e.getKey());
            if (pOpt.isEmpty() || written.contains(pOpt.get().pid())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            int ord = p.resolveOptionOrdinal(e.getValue());
            if (ord >= 0) {
                int wireOrd = Fm9TaperLaws.enumOptionIndexToWire16(p, ord);
                ops.add(new PendingWriteOp(effectId, p.pid(), p.name(), true, ord, wireOrd, p.optionAt(ord)));
                written.add(p.pid());
            }
        }

        Map<String, Double> params = Fm9FxProfileRouter.adaptParamsForPlacement(profile, blkSpec, catalog, parallel);
        for (Map.Entry<String, Double> e : params.entrySet()) {
            Optional<ParamSpec> pOpt = blkSpec.findParam(e.getKey());
            if (pOpt.isEmpty() || written.contains(pOpt.get().pid())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            boolean discrete = Fm9TaperLaws.isDiscreteWireOrdinal(p);
            int w16 = Fm9TaperLaws.displayToWire16(p, e.getValue());
            ops.add(new PendingWriteOp(effectId, p.pid(), p.name(), discrete, e.getValue(),
                    discrete ? w16 : 0, Fm9TaperLaws.formatWire16(p, w16)));
            written.add(p.pid());
        }

        // Pre-sync dynamic Key / Scale / Resonator Hz & Chord / Synth Hz
        Double f1 = profile.staticParams().get("RESONATOR_FDBK1");
        Boolean negHint = f1 == null ? null : (f1 < 0.0);
        List<LiveParamWrite> syncWrites = Fm9FxProfileRouter.computeDynamicSyncWrites(
                profile, null, keyMode, chord, syncConfig, negHint);
        for (LiveParamWrite w : syncWrites) {
            Optional<ParamSpec> pOpt = blkSpec.paramByPid(w.pid());
            if (pOpt.isEmpty() || written.contains(w.pid())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            if (w.discreteOrdinal() || Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
                int ord = w.discreteOrdinal() ? w.ordinal() : Fm9TaperLaws.displayToWire16(p, w.displayValue());
                int wireOrd = p.isEnum() ? Fm9TaperLaws.enumOptionIndexToWire16(p, ord) : ord;
                ops.add(new PendingWriteOp(effectId, p.pid(), p.name(), true, ord, wireOrd,
                        p.isEnum() ? p.optionAt(ord) : Integer.toString(ord)));
            } else {
                int w16 = Fm9TaperLaws.displayToWire16(p, w.displayValue());
                ops.add(new PendingWriteOp(effectId, p.pid(), p.name(), false, w.displayValue(), 0,
                        Fm9TaperLaws.formatWire16(p, w16)));
            }
            written.add(p.pid());
        }

        return ops;
    }

    private static String sha256Short(String text) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(dig).substring(0, 12);
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
