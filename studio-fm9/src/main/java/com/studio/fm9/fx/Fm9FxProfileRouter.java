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
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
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
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.AuxSyncMode;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.MultitapSyncMode;
import com.studio.fm9.fx.Fm9FxProfile.DynamicSyncBinding.SynthVoiceMode;
import com.studio.fm9.fx.Fm9FxProfile.PlacementStrategy;
import com.studio.fm9.gain.Fm9HeadphoneVoicer;
import com.studio.fm9.grid.Fm9GridLayoutSolver;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ParallelBranchSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.SolveResult;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.FilterCombTarget;
import com.studio.fm9.sync.Fm9MusicalMath.MultitapSyncEngine;
import com.studio.fm9.sync.Fm9MusicalMath.MultitapTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalMath.PeqHarmonicTarget;
import com.studio.fm9.sync.Fm9MusicalMath.PitchTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ResonatorManualTarget;
import com.studio.fm9.sync.Fm9MusicalMath.ResonatorTarget;
import com.studio.fm9.sync.Fm9MusicalMath.RingModTarget;
import com.studio.fm9.sync.Fm9MusicalMath.SynthTarget;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.PitchSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.ResonatorSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.SynthSyncMode;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9DeviceClient.PendingWriteOp;
import com.studio.fm9.sysex.Fm9DiagnosticLog;
import com.studio.fm9.sysex.Fm9TaperLaws;

/**
 * Zero-LLM Three-Tier Instant FX Profile Router for Fractal FM9 (FW 13.00):
 * <ul>
 *   <li><b>Tier 0 (~6–15 ms, zero audio gap):</b> Hardware Channel {@code A–D} fingerprint match
 *       ({@code setChannel 0x0B} + spillover-ordered {@code setBypass 0x0A} + dirty live Key/Hz burst).</li>
 *   <li><b>Tier 1 (~50–150 ms audible):</b> Single-block delta write via
 *       {@link Fm9DeviceClient#applyBlockDeltaFast} auto-arming {@code Undo} only if unarmed, syncing
 *       Key/Scale/Hz in the same burst, with optional single-block {@code 0x1F} verification.</li>
 *   <li><b>Tier 2 (~400–800 ms, zero LLM):</b> Deterministic {@link Fm9GridLayoutSolver} +
 *       {@link Fm9PlanValidator} placement applied via {@code applyPlan(prop, preserveExistingUndo = true)}.</li>
 * </ul>
 */
public final class Fm9FxProfileRouter {

    private static final int CONTINUOUS_WIRE_TOLERANCE = 32;
    /** Safe pre-install ceiling leaving dynamic headroom below FM9's ~82% CPU LIMIT trip point (with USB Audio). */
    public static final double SAFE_ADD_CPU_CEILING_PCT = Fm9UnifiedCatalog.SAFE_ADD_CPU_CEILING_PCT;
    /** Uncertainty surcharge added to static catalog estimates when live 0x01 0x37 CPU readout is unavailable. */
    public static final double UNKNOWN_HW_CPU_MARGIN_PCT = Fm9UnifiedCatalog.UNKNOWN_HW_CPU_MARGIN_PCT;

    public record CleanupResult(boolean ok, int bridgeEffectId) {
    }

    public enum SwitchTier {
        TIER_0_INSTANT,
        TIER_1_DELTA,
        TIER_2_TOPOLOGY
    }

    public record TierMatch(
            SwitchTier tier,
            String matchedChannel,
            String badgeLabel
    ) {
        public TierMatch {
            matchedChannel = matchedChannel == null ? "" : matchedChannel;
            badgeLabel = badgeLabel == null ? "" : badgeLabel;
        }
    }

    public record ActivationResult(
            boolean ok,
            SwitchTier tierUsed,
            long elapsedMillis,
            String summary,
            Fm9PlanProposal stagedProposal,
            List<String> details
    ) {
        public ActivationResult {
            summary = summary == null ? "" : summary;
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    public record ParallelAnchor(BlockRef splitFrom, BlockRef mergeInto, int extraHops) {
    }

    private Fm9FxProfileRouter() {
    }

    /**
     * Inspects {@code liveSnapshot} in memory (zero MIDI I/O) and classifies how fast {@code profile}
     * can switch: Tier 0 ({@code ⚡ Ch A..D}), Tier 1 ({@code ● Ready}), or Tier 2 ({@code + Install}).
     */
    public static TierMatch resolveTier(
            Fm9FxProfile profile,
            FullRigSnapshot liveSnapshot,
            Fm9UnifiedCatalog catalog
    ) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(catalog, "catalog");
        if (liveSnapshot == null || !liveSnapshot.connected()) {
            return new TierMatch(SwitchTier.TIER_2_TOPOLOGY, "", "+ Install");
        }
        Optional<RigBlockSnapshot> blkOpt = findLiveBlock(liveSnapshot, profile.targetFamily(), profile.preferredInstance());
        if (blkOpt.isEmpty()) {
            return new TierMatch(SwitchTier.TIER_2_TOPOLOGY, "", "+ Install");
        }
        if (Fm9BuiltinFxProfiles.ID_HP_CAB_MACRO.equals(profile.id())) {
            return new TierMatch(SwitchTier.TIER_1_DELTA, "", "● Ready");
        }
        RigBlockSnapshot blk = blkOpt.get();
        Fm9GridModel grid = Fm9GridModel.fromSnapshot(liveSnapshot, catalog);
        boolean liveParallel = isBlockOnParallelLane(blk, grid);

        Optional<String> matchedCh = findMatchingChannel(profile, blk, catalog, liveParallel);
        if (matchedCh.isPresent()) {
            return new TierMatch(SwitchTier.TIER_0_INSTANT, matchedCh.get(), "⚡ Ch " + matchedCh.get());
        }
        return new TierMatch(SwitchTier.TIER_1_DELTA, "", "● Ready");
    }

    /**
     * Activates {@code profile} using the fastest safe tier (Tier 0 → Tier 1 → Tier 2) with
     * {@code preserveExistingUndo = true}, or builds a Diff-Overlay proposal when {@code stageOnly = true}.
     */
    public static ActivationResult activateProfile(
            Fm9FxProfile profile,
            Fm9ToneService service,
            FullRigSnapshot cachedSnapshot,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            Fm9MusicalSyncConfig syncConfig,
            List<BlockRef> bankBlocksToBypassAfterEngage,
            boolean stageOnly,
            boolean verifyTier1Readback
    ) {
        return activateProfile(profile, service, cachedSnapshot, catalog, activeKeyMode, activeChord,
                syncConfig, bankBlocksToBypassAfterEngage, stageOnly, verifyTier1Readback, -1);
    }

    /**
     * Activates {@code profile} using the fastest safe tier (Tier 0 → Tier 1 → Tier 2) with
     * {@code preserveExistingUndo = true}, optionally replacing an existing disposable serial slot
     * ({@code replaceSerialEffectId > 0}) in-place during Tier 2 to avoid shunt/VOLPAN bridge leaks.
     */
    public static ActivationResult activateProfile(
            Fm9FxProfile profile,
            Fm9ToneService service,
            FullRigSnapshot cachedSnapshot,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            Fm9MusicalSyncConfig syncConfig,
            List<BlockRef> bankBlocksToBypassAfterEngage,
            boolean stageOnly,
            boolean verifyTier1Readback,
            int replaceSerialEffectId
    ) {
        return activateProfile(profile, service, cachedSnapshot, catalog, activeKeyMode, activeChord,
                syncConfig, bankBlocksToBypassAfterEngage, stageOnly, verifyTier1Readback,
                replaceSerialEffectId, "");
    }

    /**
     * Activates {@code profile} using the fastest safe tier (Tier 0 → Tier 1 → Tier 2) with
     * {@code preserveExistingUndo = true}, optionally honoring {@code preferredChannel} ({@code "A".."D"})
     * on Tier-1 bank-slot writes (S10) so repeated bank clicks populate distinct hardware channels
     * instead of overwriting Channel A.
     */
    public static ActivationResult activateProfile(
            Fm9FxProfile profile,
            Fm9ToneService service,
            FullRigSnapshot cachedSnapshot,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            Fm9MusicalSyncConfig syncConfig,
            List<BlockRef> bankBlocksToBypassAfterEngage,
            boolean stageOnly,
            boolean verifyTier1Readback,
            int replaceSerialEffectId,
            String preferredChannel
    ) {
        long startNanos = System.nanoTime();
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(catalog, "catalog");

        Fm9DeviceClient client = service.directRigApi()
                .filter(Fm9DeviceClient.class::isInstance)
                .map(Fm9DeviceClient.class::cast)
                .orElse(null);

        if (stageOnly) {
            FullRigSnapshot fresh = service.fetchFullSnapshot().orElse(cachedSnapshot);
            Fm9PlanProposal prop = buildProposal(
                    profile, fresh, catalog, activeKeyMode, activeChord, syncConfig, replaceSerialEffectId);
            long ms = elapsedMs(startNanos);
            return new ActivationResult(
                    prop.ok(),
                    SwitchTier.TIER_2_TOPOLOGY,
                    ms,
                    prop.ok() ? ("Staged " + profile.name() + " for Diff Overlay review.") : prop.error(),
                    prop.ok() ? prop : null,
                    List.of()
            );
        }

        // Special Headphone Cab Voicer macro delegates strictly by built-in profile ID (never hijacks user CAB captures!)
        if (Fm9BuiltinFxProfiles.ID_HP_CAB_MACRO.equals(profile.id())) {
            FullRigSnapshot fresh = service.fetchFullSnapshot().orElse(cachedSnapshot);
            Fm9PlanProposal prop = Fm9HeadphoneVoicer.buildProposal(fresh, catalog);
            if (!prop.ok()) {
                return new ActivationResult(true, SwitchTier.TIER_1_DELTA, elapsedMs(startNanos),
                        prop.error(), null, List.of());
            }
            Fm9ApplyReport rep = service.applyPlan(prop, true);
            return new ActivationResult(rep.ok(), SwitchTier.TIER_1_DELTA, elapsedMs(startNanos),
                    rep.summary(), null, rep.details());
        }

        FullRigSnapshot snap = (cachedSnapshot != null && cachedSnapshot.connected())
                ? cachedSnapshot
                : service.fetchFullSnapshot().orElse(null);
        if (snap == null || !snap.connected()) {
            return new ActivationResult(false, SwitchTier.TIER_2_TOPOLOGY, elapsedMs(startNanos),
                    "FM9 is unplugged — connect your FM9 to activate " + profile.name() + ".", null, List.of());
        }

        TierMatch match = resolveTier(profile, snap, catalog);
        Optional<RigBlockSnapshot> liveBlkOpt = findLiveBlock(snap, profile.targetFamily(), profile.preferredInstance());

        // ---------------- TIER 0: Instant Channel & Spillover Bypass Switch (~6-15 ms) ----------------
        if (match.tier() == SwitchTier.TIER_0_INSTANT && client != null && liveBlkOpt.isPresent()) {
            if (client.armPreApplyUndoIfUnarmed("Before FX profile: " + profile.name(), snap).isPresent()) {
                RigBlockSnapshot blk = liveBlkOpt.get();
                String wantCh = match.matchedChannel();
                boolean chOk = wantCh.equals(blk.channelLetter())
                        || client.setChannel(blk.family(), blk.instance(), wantCh);
                if (chOk) {
                    // Spillover rule: engage entering block FIRST, then bypass leaving bank blocks!
                    boolean engageOk = !blk.bypassed() || client.setBypass(blk.family(), blk.instance(), false);
                    if (engageOk) {
                        bypassOtherBankBlocks(client, blk.family(), blk.instance(), bankBlocksToBypassAfterEngage, snap);
                        List<LiveParamWrite> syncWrites = computeDynamicSyncWrites(
                                profile, blk, activeKeyMode, activeChord, syncConfig, null);
                        if (!syncWrites.isEmpty()) {
                            client.sendLiveParamsFast(blk.effectId(), syncWrites);
                        }
                        long ms = elapsedMs(startNanos);
                        return new ActivationResult(
                                true,
                                SwitchTier.TIER_0_INSTANT,
                                ms,
                                String.format(Locale.ROOT, "⚡ Tier 0: %s → %s %d Ch %s (%d ms)",
                                        profile.name(), blk.gridLabel(), blk.instance(), wantCh, ms),
                                null,
                                List.of("Channel " + wantCh + " matched live hardware fingerprint (zero audio gap).")
                        );
                    }
                }
            }
            // If Undo could not arm or Tier 0 write failed, fall through cleanly to Tier 2 (which refuses safely).
        }

        // ---------------- TIER 1: Fast Single-Block Delta Write (~50-150 ms audible) ----------------
        if (match.tier() == SwitchTier.TIER_1_DELTA && client != null && liveBlkOpt.isPresent()) {
            RigBlockSnapshot blk = liveBlkOpt.get();
            Fm9GridModel grid = Fm9GridModel.fromSnapshot(snap, catalog);
            boolean liveParallel = isBlockOnParallelLane(blk, grid);

            // S10: honor BankSlotBinding.preferredChannel ("A".."D") before writing Tier-1 delta
            // so Tab 1 bank slots populate Channels A..D rather than overwriting Channel A.
            RigBlockSnapshot targetBlk = blk;
            boolean channelPrepOk = true;
            String normalizedPrefCh = normalizeChannelLetter(preferredChannel);
            if (!normalizedPrefCh.isEmpty()) {
                int targetChIdx = normalizedPrefCh.charAt(0) - 'A';
                if (targetChIdx >= 0 && targetChIdx < blk.channelsSupported() && targetChIdx != blk.channelIndex()) {
                    if (client.armPreApplyUndoIfUnarmed("Before FX profile: " + profile.name(), snap).isPresent()
                            && client.setChannel(blk.family(), blk.instance(), normalizedPrefCh)) {
                        targetBlk = reprojectBlockChannel(blk, targetChIdx, catalog);
                    } else {
                        channelPrepOk = false;
                    }
                }
            }

            if (channelPrepOk) {
                List<PendingWriteOp> deltaOps = computeDeltaOps(
                        profile, targetBlk, catalog, liveParallel, activeKeyMode, activeChord, syncConfig);
                boolean allOk = true;
                List<String> details = new ArrayList<>();
                if (!deltaOps.isEmpty()) {
                    List<WriteVerificationResult> results = client.applyBlockDeltaFast(
                            targetBlk.effectId(),
                            deltaOps,
                            true,
                            "Before FX profile: " + profile.name(),
                            verifyTier1Readback
                    );
                    for (WriteVerificationResult r : results) {
                        if (!r.ok()) {
                            allOk = false;
                            details.add("✗ " + r.message());
                        }
                    }
                } else {
                    // Even if params already match, arm Undo before toggling bypass if unarmed
                    client.armPreApplyUndoIfUnarmed("Before FX profile: " + profile.name(), snap);
                }
                if (allOk) {
                    if (blk.bypassed()) {
                        client.setBypass(targetBlk.family(), targetBlk.instance(), false);
                    }
                    bypassOtherBankBlocks(client, targetBlk.family(), targetBlk.instance(), bankBlocksToBypassAfterEngage, snap);
                    long ms = elapsedMs(startNanos);
                    return new ActivationResult(
                            true,
                            SwitchTier.TIER_1_DELTA,
                            ms,
                            String.format(Locale.ROOT, "● Tier 1: %s → %s %d Ch %s (%d param(s), %d ms)",
                                    profile.name(), targetBlk.gridLabel(), targetBlk.instance(),
                                    targetBlk.channelLetter(), deltaOps.size(), ms),
                            null,
                            details
                    );
                }
            }
            // Fall through cleanly to Tier 2 if cache was stale or Undo could not arm from cache
        }

        // ---------------- TIER 2: Deterministic Zero-LLM Topology Placement (~400-800 ms) ----------------
        FullRigSnapshot fresh = service.fetchFullSnapshot().orElse(snap);
        Fm9PlanProposal prop = buildProposal(
                profile, fresh, catalog, activeKeyMode, activeChord, syncConfig, replaceSerialEffectId);
        if (!prop.ok()) {
            return new ActivationResult(false, SwitchTier.TIER_2_TOPOLOGY, elapsedMs(startNanos),
                    prop.error(), null, List.of());
        }
        Fm9ApplyReport report = service.applyPlan(prop, true);
        if (report.ok() && client != null) {
            bypassOtherBankBlocks(client, profile.targetFamily(), profile.preferredInstance(),
                    bankBlocksToBypassAfterEngage, fresh);
        }
        long ms = elapsedMs(startNanos);
        return new ActivationResult(
                report.ok(),
                SwitchTier.TIER_2_TOPOLOGY,
                ms,
                (report.ok() ? "✓ Tier 2: " : "⚠ Tier 2: ") + profile.name() + " — " + report.summary()
                        + " (" + ms + " ms)",
                null,
                report.details()
        );
    }

    /**
     * Builds a 100% {@link Fm9PlanValidator}-validated zero-LLM {@link Fm9PlanProposal} placing
     * (if absent) and configuring {@code profile} with live musical-sync values baked in.
     */
    public static Fm9PlanProposal buildProposal(
            Fm9FxProfile profile,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            Fm9MusicalSyncConfig syncConfig
    ) {
        return buildProposal(profile, rig, catalog, activeKeyMode, activeChord, syncConfig, -1);
    }

    /**
     * Builds a 100% {@link Fm9PlanValidator}-validated zero-LLM {@link Fm9PlanProposal} placing
     * (if absent) and configuring {@code profile} with live musical-sync values baked in.
     * When {@code replaceSerialEffectId > 0} and {@code profile} wants a serial slot, replaces that
     * spine block in-place inside the same grid diff (zero new shunts / zero VOLPAN bridge leaks).
     */
    public static Fm9PlanProposal buildProposal(
            Fm9FxProfile profile,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            Fm9MusicalSyncConfig syncConfig,
            int replaceSerialEffectId
    ) {
        if (rig == null || !rig.connected()) {
            return invalidProposal("FM9 is unplugged — connect your FM9 first.", null);
        }
        if (Fm9BuiltinFxProfiles.ID_HP_CAB_MACRO.equals(profile.id())) {
            return Fm9HeadphoneVoicer.buildProposal(rig, catalog);
        }
        Optional<BlockSpec> blkSpecOpt = catalog.block(profile.targetFamily());
        if (blkSpecOpt.isEmpty()) {
            return invalidProposal("Unknown FM9 block family: " + profile.targetFamily(), rig.presetNumber());
        }
        BlockSpec blkSpec = blkSpecOpt.get();
        int inst = profile.preferredInstance();
        int eid = blkSpec.effectIdForInstance(inst).orElse(-1);
        if (eid < 0) {
            return invalidProposal("Invalid instance " + inst + " for " + blkSpec.family(), rig.presetNumber());
        }

        Fm9GridModel liveGrid = Fm9GridModel.fromSnapshot(rig, catalog);
        Optional<RigBlockSnapshot> existing = findLiveBlock(rig, blkSpec.family(), inst);
        boolean onGrid = existing.isPresent();
        boolean placedParallel;

        // Detect whether we can replace a disposable serial block / VOLPAN bridge in-place!
        RigBlockSnapshot replaceSerialBlk = null;
        if (!onGrid && !profile.isParallelPlacement()
                && profile.placement() != PlacementStrategy.IN_PLACE_ONLY
                && replaceSerialEffectId > 0 && replaceSerialEffectId != eid) {
            replaceSerialBlk = rig.blocks().stream()
                    .filter(b -> b.effectId() == replaceSerialEffectId && !isBlockOnParallelLane(b, liveGrid))
                    .findFirst()
                    .orElse(null);
        }

        // CPU budget pre-check when adding a new block (subtype-aware real FM9 hardware weights + 78% safe ceiling)
        if (!onGrid) {
            double estCpu = catalog.estimateDspLoadPct(liveGrid.occupiedBlockEffectIds(), Map.of());
            double curCpu = rig.hasHardwareCpu()
                    ? rig.hardwareCpuPct()
                    : (estCpu + UNKNOWN_HW_CPU_MARGIN_PCT);
            double addCpu = estimateAddedBlockCpuPct(blkSpec.family(), profile.subtype(), catalog);
            double freedCpu = replaceSerialBlk != null
                    ? estimateAddedBlockCpuPct(replaceSerialBlk.family(), replaceSerialBlk.activeSubtype(), catalog)
                    : 0.0;
            double projected = Math.max(0.0, curCpu - freedCpu + addCpu);
            double safeCeiling = Math.min(SAFE_ADD_CPU_CEILING_PCT, catalog.cpuCeilingPct());
            if (projected > safeCeiling) {
                String advice = suggestRemovableHeavyBlocks(rig, catalog);
                String msg = String.format(Locale.ROOT,
                        "Blocked %s: FM9 is at %.1f%% %s and %s %d (%s) needs ~%.1f%% (projected ~%.1f%% > %.0f%% safe limit).%s",
                        profile.name(), curCpu, rig.hasHardwareCpu() ? "live CPU" : "est. CPU",
                        blkSpec.gridLabel(), inst,
                        profile.subtype().isBlank() ? blkSpec.family() : profile.subtype(),
                        addCpu, projected, safeCeiling,
                        advice.isEmpty() ? " Switch to a lighter preset or remove an unused effect block first."
                                : (" Free an unused block first (e.g., " + advice + ") or switch to a lighter preset."));
                Fm9DiagnosticLog.warn("FM9-FX", msg);
                return invalidProposal(msg, rig.presetNumber());
            }
            Fm9DiagnosticLog.info("FM9-FX", String.format(Locale.ROOT,
                    "CPU pre-check OK for %s (%s %d): cur=%.1f%% (%s) + add=%.1f%% -> %.1f%% <= %.0f%%",
                    profile.name(), blkSpec.gridLabel(), inst, curCpu,
                    rig.hasHardwareCpu() ? "hw" : "est+margin", addCpu - freedCpu, projected, safeCeiling));
        }

        List<RawActionItem> items = new ArrayList<>();
        if (onGrid) {
            placedParallel = isBlockOnParallelLane(existing.get(), liveGrid);
        } else {
            boolean wantParallel = profile.isParallelPlacement();
            boolean wantPreAmp = profile.placement() == PlacementStrategy.SERIAL_PRE_AMP;
            boolean parallelCapable = catalog.routingProfile(blkSpec.family())
                    .map(BlockRoutingProfile::parallelWetCapable)
                    .orElse(false);

            if (wantParallel) {
                Optional<ParallelAnchor> anchor = chooseBestParallelAnchor(
                        liveGrid, new BlockRef(blkSpec.family(), inst), blkSpec.family(), catalog);
                if (anchor.isPresent()) {
                    ParallelAnchor a = anchor.get();
                    items.add(parallelBranchItem(
                            a.splitFrom(), a.mergeInto(), List.of(new BlockRef(blkSpec.family(), inst)),
                            "Place " + blkSpec.gridLabel() + " " + inst + " on parallel wet-only lane"));
                    placedParallel = true;
                } else {
                    // Clean fallback to post-Cab series insert if no parallel row is free
                    items.add(insertBlockItem(blkSpec.family(), inst, findSeriesAfterAnchor(liveGrid, catalog),
                            "post", "Place " + blkSpec.gridLabel() + " " + inst + " post-Cab (parallel lane full)"));
                    placedParallel = false;
                }
            } else {
                String afterAnchor = wantPreAmp
                        ? findSeriesPreAmpAnchor(liveGrid, catalog)
                        : findSeriesAfterAnchor(liveGrid, catalog);
                String pos = wantPreAmp ? "pre" : "post";

                // Prefer replacing an existing disposable serial audition block / VOLPAN bridge directly in-place!
                boolean replacedInPlace = false;
                if (replaceSerialBlk != null) {
                    BlockRef remRef = new BlockRef(replaceSerialBlk.family(), replaceSerialBlk.instance());
                    SolveResult remRes = Fm9GridLayoutSolver.applyRemoveBlock(liveGrid, remRef, true, catalog);
                    if (remRes.ok()) {
                        String exactAfter = leftNeighborBlockRef(liveGrid, replaceSerialBlk, catalog);
                        BlockRef exactAfterRef = exactAfter.isBlank() ? null : BlockRef.parse(exactAfter);
                        SolveResult insRes = Fm9GridLayoutSolver.applyInsertBlock(
                                remRes.grid(), new BlockRef(blkSpec.family(), inst), exactAfterRef, null, "any", catalog);
                        if (insRes.ok()) {
                            items.add(removeBlockItem(replaceSerialBlk.family(), replaceSerialBlk.instance(), true,
                                    "Reuse serial slot from " + replaceSerialBlk.gridLabel() + " " + replaceSerialBlk.instance()));
                            items.add(insertBlockItem(blkSpec.family(), inst, exactAfter, "any",
                                    "Place " + blkSpec.gridLabel() + " " + inst + " in-place"));
                            replacedInPlace = true;
                        }
                    }
                }
                if (replacedInPlace) {
                    placedParallel = false;
                } else {
                    BlockRef afterRef = afterAnchor.isBlank() ? null : BlockRef.parse(afterAnchor);
                    SolveResult serialCheck = Fm9GridLayoutSolver.applyInsertBlock(
                            liveGrid, new BlockRef(blkSpec.family(), inst), afterRef, null, pos, catalog);
                    if (serialCheck.ok()) {
                        items.add(insertBlockItem(blkSpec.family(), inst, afterAnchor, pos,
                                "Insert " + blkSpec.gridLabel() + " " + inst + (wantPreAmp ? " pre-Amp" : " post-Cab")));
                        placedParallel = false;
                    } else if (afterRef != null && Fm9GridLayoutSolver.applyInsertBlock(
                            liveGrid, new BlockRef(blkSpec.family(), inst), null, null, pos, catalog).ok()) {
                        // Anchor cell has an adjacent parallel split/merge, so place cleanly in the nearest free shunt on the spine
                        items.add(insertBlockItem(blkSpec.family(), inst, "", pos,
                                "Insert " + blkSpec.gridLabel() + " " + inst + (wantPreAmp ? " pre-Amp" : " post-Cab")));
                        placedParallel = false;
                    } else if (parallelCapable) {
                        // Packed 14-column spine (e.g. Preset 018): fall back seamlessly to parallel wet lane!
                        Optional<ParallelAnchor> anchor = chooseBestParallelAnchor(
                                liveGrid, new BlockRef(blkSpec.family(), inst), blkSpec.family(), catalog);
                        if (anchor.isPresent()) {
                            ParallelAnchor a = anchor.get();
                            items.add(parallelBranchItem(
                                    a.splitFrom(), a.mergeInto(), List.of(new BlockRef(blkSpec.family(), inst)),
                                    "Place " + blkSpec.gridLabel() + " " + inst + " on parallel lane (main row full)"));
                            placedParallel = true;
                        } else {
                            items.add(insertBlockItem(blkSpec.family(), inst, afterAnchor, pos,
                                    "Insert " + blkSpec.gridLabel() + " " + inst));
                            placedParallel = false;
                        }
                    } else {
                        String advice = suggestRemovableHeavyBlocks(rig, catalog);
                        String hint = advice.isEmpty()
                                ? "Click Shunt on an unused block in the 6×14 grid to free a serial slot."
                                : ("Click Shunt on an unused block (e.g., " + advice + ") to free a serial slot.");
                        return invalidProposal(
                                "Main row is full — cannot insert " + blkSpec.gridLabel() + " " + inst
                                        + " in series. " + hint,
                                rig.presetNumber());
                    }
                }
            }
        }

        // Subtype first (if block has primaryTypePid and profile specifies subtype)
        if (!profile.subtype().isBlank() && blkSpec.primaryTypePid() != null) {
            items.add(typeItem(blkSpec.family(), inst, profile.subtype(), "Set " + profile.name() + " subtype"));
        }

        // Static enums + continuous params adapted cleanly to actual serial vs. parallel placement
        Set<String> drivenParams = profile.syncBinding() != null ? profile.syncBinding().drivenParamNames() : Set.of();
        Map<String, String> effectiveEnums = adaptEnumsForPlacement(profile, blkSpec, catalog, placedParallel);
        Map<String, Double> effectiveParams = adaptParamsForPlacement(profile, blkSpec, catalog, placedParallel);

        for (Map.Entry<String, String> e : effectiveEnums.entrySet()) {
            if (!drivenParams.contains(e.getKey()) && !isModifierDriven(existing.orElse(null), e.getKey())) {
                items.add(enumItem(blkSpec.family(), inst, e.getKey(), e.getValue(), profile.name()));
            }
        }
        for (Map.Entry<String, Double> e : effectiveParams.entrySet()) {
            if (!drivenParams.contains(e.getKey()) && !isModifierDriven(existing.orElse(null), e.getKey())) {
                items.add(paramItem(blkSpec.family(), inst, e.getKey(), e.getValue(), profile.name()));
            }
        }

        // Bake live musical-sync values directly into the proposal!
        Boolean negFdbkHint = inferProfileNegativeFeedback(profile);
        List<LiveParamWrite> syncWrites = computeDynamicSyncWrites(
                profile, existing.orElse(null), activeKeyMode, activeChord, syncConfig, negFdbkHint);
        for (LiveParamWrite w : syncWrites) {
            Optional<ParamSpec> pOpt = blkSpec.paramByPid(w.pid());
            if (pOpt.isEmpty() || isModifierDriven(existing.orElse(null), pOpt.get().name())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            if (p.isEnum()) {
                items.add(enumItem(blkSpec.family(), inst, p.name(), p.optionAt(w.ordinal()), "Live Musical Sync"));
            } else {
                items.add(paramItem(blkSpec.family(), inst, p.name(), w.displayValue(), "Live Musical Sync"));
            }
        }

        // Engage block
        items.add(bypassItem(blkSpec.family(), inst, false, "Engage " + profile.name()));

        String summary = "FX Profile: " + profile.name();
        ParsedPlanSpec spec = new ParsedPlanSpec(summary, List.of(), items, "[]");
        ValidatedPlan validated = Fm9PlanValidator.validate(spec, rig, catalog);
        if (!validated.ok()) {
            String err = String.join(" | ", validated.blockingErrors());
            Fm9DiagnosticLog.warn("FM9-FX", "Profile proposal rejected by validator (" + profile.name() + "): " + err);
            return new Fm9PlanProposal(
                    false, summary, "", false, rig.presetNumber(),
                    validated.actions(), validated.inheritedBlocks(), "[]",
                    err);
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

    /**
     * Selects the cleanest parallel wet-only anchor pair {@code (splitFrom, mergeInto)} on {@code grid}
     * prioritizing zero-{@code VOLPAN} 1-hop branches upstream of {@code REVERB 1} (so {@code SYNTH 1}
     * and {@code RESONATOR 1} inherit a smooth downstream Reverb release tail at 0% extra CPU!).
     */
    public static Optional<ParallelAnchor> chooseBestParallelAnchor(
            Fm9GridModel grid,
            BlockRef newBlock,
            String family,
            Fm9UnifiedCatalog catalog
    ) {
        int spineRow = findSpineRow(grid);
        int cabCol = findFamilyColOnRow(grid, catalog, "CAB", spineRow);
        if (cabCol < 0) {
            cabCol = findFamilyColOnRow(grid, catalog, "AMP", spineRow);
        }
        if (cabCol < 0) {
            cabCol = 0;
        }
        int revCol = findFamilyColOnRow(grid, catalog, "REVERB", spineRow);
        int dlyCol = findFamilyColOnRow(grid, catalog, "DELAY", spineRow);
        int outCol = findFamilyColOnRow(grid, catalog, "OUTPUT", spineRow);
        if (outCol < 0) {
            outCol = Fm9GridModel.COLS - 1;
        }

        // Collect all non-empty block refs on the spine from cabCol..outCol
        List<BlockRefAtCol> spineBlocks = new ArrayList<>();
        for (int c = cabCol; c <= outCol; c++) {
            final int col = c;
            CellState cell = grid.cellAt(spineRow, col);
            if (cell.effectId() > 0 && !cell.shunt()) {
                int eid = cell.effectId();
                catalog.blockByEffectId(eid).ifPresent(b ->
                        spineBlocks.add(new BlockRefAtCol(new BlockRef(b.family(), b.instanceForEffectId(eid)), col)));
            }
        }
        if (spineBlocks.size() < 2) {
            return Optional.empty();
        }

        // Target merge ceiling: for SYNTH/RESONATOR, prefer merging into or strictly upstream of REVERB 1
        // (falling back to DELAY 1, then OUTPUT 1) so Reverb supplies a natural release tail.
        int preferredMergeCeiling = ("SYNTH".equals(family) || "RESONATOR".equals(family))
                ? (revCol > cabCol + 1 ? revCol : (dlyCol > cabCol + 1 ? dlyCol : outCol))
                : outCol;

        ParallelAnchor best = null;
        int bestScore = Integer.MAX_VALUE;

        for (BlockRefAtCol split : spineBlocks) {
            if (split.col() < cabCol) {
                continue;
            }
            for (BlockRefAtCol merge : spineBlocks) {
                int span = merge.col() - split.col();
                if (span < 2) {
                    continue;
                }
                ParallelBranchSpec branch = new ParallelBranchSpec(
                        split.ref(), merge.ref(), List.of(newBlock), true);
                SolveResult sr = Fm9GridLayoutSolver.applyAddParallelBranch(grid, branch, catalog);
                if (!sr.ok()) {
                    continue;
                }
                int hops = sr.autoPassThroughEffectIds().size();
                // Scoring: strongly favor 0 extra VOLPAN hops, merging into/before REVERB 1, and splitting near CAB 1
                int score = hops * 100;
                if (merge.col() > preferredMergeCeiling) {
                    score += 40;
                }
                if ("SYNTH".equals(family) && revCol > 0 && merge.col() == revCol) {
                    score -= 15; // ideal: directly into REVERB 1!
                } else if ("SYNTH".equals(family) && revCol > 0 && merge.col() < revCol) {
                    score -= 10; // still flows cleanly into REVERB 1 downstream!
                }
                if (split.col() == cabCol) {
                    score -= 5;
                }
                score += span;
                if (score < bestScore) {
                    bestScore = score;
                    best = new ParallelAnchor(split.ref(), merge.ref(), hops);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** Delegates subtype-aware FM9 hardware DSP weight estimation to {@link Fm9UnifiedCatalog}. */
    public static double estimateAddedBlockCpuPct(String family, String subtype, Fm9UnifiedCatalog catalog) {
        return catalog.estimateAddedBlockCpuPct(family, subtype);
    }

    /** Formats top 3 removable heavy blocks on the grid (prioritizing bypassed effects first). */
    public static String suggestRemovableHeavyBlocks(FullRigSnapshot rig, Fm9UnifiedCatalog catalog) {
        if (rig == null || rig.blocks() == null || rig.blocks().isEmpty()) {
            return "";
        }
        record Candidate(String label, double cpu, boolean bypassed) {
        }
        List<Candidate> cands = new ArrayList<>();
        for (RigBlockSnapshot b : rig.blocks()) {
            String f = b.family();
            if ("INPUT".equals(f) || "OUTPUT".equals(f) || "AMP".equals(f) || "CAB".equals(f)
                    || "CONTROLLERS".equals(f)) {
                continue;
            }
            double cpu = catalog.routingProfile(f).map(BlockRoutingProfile::fm9CpuWeightPct).orElse(2.0);
            if (cpu >= 3.0) {
                String lbl = b.gridLabel() + " " + b.instance()
                        + String.format(Locale.ROOT, " (~%.0f%%%s)", cpu, b.bypassed() ? ", bypassed" : "");
                cands.add(new Candidate(lbl, cpu, b.bypassed()));
            }
        }
        cands.sort((a, b) -> {
            if (a.bypassed() != b.bypassed()) {
                return a.bypassed() ? -1 : 1;
            }
            return Double.compare(b.cpu(), a.cpu());
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, cands.size()); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(cands.get(i).label());
        }
        return sb.toString();
    }

    private record BlockRefAtCol(BlockRef ref, int col) {
    }

    /** Re-decodes {@code blk} onto another hardware channel {@code targetChIdx} from {@code rawAllChannelsWire16()}. */
    static RigBlockSnapshot reprojectBlockChannel(
            RigBlockSnapshot blk,
            int targetChIdx,
            Fm9UnifiedCatalog catalog
    ) {
        if (blk == null || targetChIdx == blk.channelIndex()) {
            return blk;
        }
        Optional<BlockSpec> bOpt = catalog.block(blk.family());
        int[] words = blk.rawAllChannelsWire16();
        int chCount = Math.max(1, blk.channelsSupported());
        int stride = blk.channelStride();
        int ch = Math.clamp(targetChIdx, 0, chCount - 1);
        int base = ch * stride;
        if (bOpt.isEmpty() || stride <= 0 || base >= words.length) {
            return new RigBlockSnapshot(
                    blk.effectId(), blk.family(), blk.instance(), blk.gridLabel(),
                    blk.bypassed(), ch, chCount, "", blk.gridRow(), blk.gridCol(),
                    Map.of(), words);
        }
        BlockSpec b = bOpt.get();
        String activeSubtype = "";
        Fm9UnifiedCatalog.SubtypeSpec subtypeSpec = null;
        if (b.primaryTypePid() != null) {
            int tPid = b.primaryTypePid();
            if (base + tPid < words.length) {
                int ord = words[base + tPid];
                Optional<ParamSpec> tp = b.paramByPid(tPid);
                if (tp.isPresent()) {
                    activeSubtype = tp.get().optionAt(ord);
                }
                subtypeSpec = b.subtypeByOrdinal(ord).orElse(null);
            }
        }
        Map<String, DecodedParamValue> decoded = new LinkedHashMap<>();
        for (ParamSpec p : b.params()) {
            if (p.hidden() || base + p.pid() >= words.length) {
                continue;
            }
            int w16 = words[base + p.pid()];
            double num = Fm9TaperLaws.wire16ToDisplay(p, w16);
            String opt = p.isEnum() ? p.optionAt((int) Math.round(num)) : "";
            String fmt = Fm9TaperLaws.formatWire16(p, w16);
            boolean active = subtypeSpec == null || subtypeSpec.isPidActive(p.pid());
            String label = subtypeSpec != null ? subtypeSpec.effectiveLabel(p) : p.displayLabel();
            DecodedParamValue origPv = blk.params().get(p.name());
            boolean modDriven = origPv != null && origPv.modifierDriven();
            String modSrc = origPv != null ? origPv.modifierSource() : "";
            decoded.put(p.name(), new DecodedParamValue(
                    p.pid(), p.name(), label, p.type(), w16, num, opt, fmt, p.unit(),
                    active, modDriven, modSrc));
        }
        return new RigBlockSnapshot(
                blk.effectId(), blk.family(), blk.instance(), blk.gridLabel(),
                blk.bypassed(), ch, chCount, activeSubtype,
                blk.gridRow(), blk.gridCol(), decoded, words);
    }

    private static String normalizeChannelLetter(String ch) {
        if (ch == null || ch.isBlank()) {
            return "";
        }
        char c = Character.toUpperCase(ch.strip().charAt(0));
        return (c >= 'A' && c <= 'D') ? String.valueOf(c) : "";
    }

    /** Computes minimal delta {@link PendingWriteOp}s between {@code profile} and {@code liveBlock}'s active channel. */
    static List<PendingWriteOp> computeDeltaOps(
            Fm9FxProfile profile,
            RigBlockSnapshot liveBlock,
            Fm9UnifiedCatalog catalog,
            boolean liveParallel,
            ParsedKeyMode activeKeyMode,
            ActiveChord activeChord,
            Fm9MusicalSyncConfig syncConfig
    ) {
        BlockSpec blkSpec = catalog.block(liveBlock.family()).orElseThrow();
        List<PendingWriteOp> ops = new ArrayList<>();
        Set<Integer> writtenPids = new LinkedHashSet<>();
        int eid = liveBlock.effectId();

        // 1. Primary subtype first if it differs
        boolean subtypeChanging = false;
        if (!profile.subtype().isBlank() && blkSpec.primaryTypePid() != null) {
            Optional<TypeResolution> trOpt = catalog.resolveType(blkSpec.family(), profile.subtype());
            if (trOpt.isPresent()) {
                TypeResolution tr = trOpt.get();
                if (!tr.wireOptionName().equalsIgnoreCase(liveBlock.activeSubtype())) {
                    ParamSpec tp = blkSpec.paramByPid(tr.typePid()).orElseThrow();
                    ops.add(new PendingWriteOp(eid, tp.pid(), tp.name(), true, tr.ordinal(), tr.ordinal(), tr.wireOptionName()));
                    writtenPids.add(tp.pid());
                    subtypeChanging = true;
                }
            }
        }

        // 2. Adapted static enums (skipping sync-driven params so step 4 live sync always wins)
        Set<String> drivenParams = profile.syncBinding() != null ? profile.syncBinding().drivenParamNames() : Set.of();
        Map<String, String> enums = adaptEnumsForPlacement(profile, blkSpec, catalog, liveParallel);
        for (Map.Entry<String, String> e : enums.entrySet()) {
            if (drivenParams.contains(e.getKey())) {
                continue;
            }
            Optional<ParamSpec> pOpt = blkSpec.findParam(e.getKey());
            if (pOpt.isEmpty() || writtenPids.contains(pOpt.get().pid())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            DecodedParamValue livePv = liveBlock.params().get(p.name());
            if (livePv != null && livePv.modifierDriven()) {
                continue;
            }
            int wantOrd = p.resolveOptionOrdinal(e.getValue());
            if (wantOrd < 0) {
                continue;
            }
            int wantWire = Fm9TaperLaws.enumOptionIndexToWire16(p, wantOrd);
            if (subtypeChanging || livePv == null || livePv.wire16() != wantWire) {
                ops.add(new PendingWriteOp(eid, p.pid(), p.name(), true, wantOrd, wantWire, p.optionAt(wantOrd)));
                writtenPids.add(p.pid());
            }
        }

        // 3. Adapted static continuous / numeric_enum params (skipping sync-driven params)
        Map<String, Double> params = adaptParamsForPlacement(profile, blkSpec, catalog, liveParallel);
        for (Map.Entry<String, Double> e : params.entrySet()) {
            if (drivenParams.contains(e.getKey())) {
                continue;
            }
            Optional<ParamSpec> pOpt = blkSpec.findParam(e.getKey());
            if (pOpt.isEmpty() || writtenPids.contains(pOpt.get().pid())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            DecodedParamValue livePv = liveBlock.params().get(p.name());
            if (livePv != null && livePv.modifierDriven()) {
                continue;
            }
            boolean discrete = Fm9TaperLaws.isDiscreteWireOrdinal(p);
            int wantWire = Fm9TaperLaws.displayToWire16(p, e.getValue());
            if (subtypeChanging || livePv == null || Math.abs(livePv.wire16() - wantWire) > (discrete ? 0 : 8)) {
                String fmt = Fm9TaperLaws.formatWire16(p, wantWire);
                ops.add(new PendingWriteOp(eid, p.pid(), p.name(), discrete, e.getValue(),
                        discrete ? wantWire : 0, fmt));
                writtenPids.add(p.pid());
            }
        }

        // 4. Live dynamic Key / Scale / Resonator Hz & Chord / Synth Hz in the exact same burst!
        Boolean negFdbkHint = inferProfileNegativeFeedback(profile);
        List<LiveParamWrite> syncWrites = computeDynamicSyncWrites(
                profile, liveBlock, activeKeyMode, activeChord, syncConfig, negFdbkHint);
        for (LiveParamWrite w : syncWrites) {
            Optional<ParamSpec> pOpt = blkSpec.paramByPid(w.pid());
            if (pOpt.isEmpty() || writtenPids.contains(w.pid())) {
                continue;
            }
            ParamSpec p = pOpt.get();
            DecodedParamValue livePv = liveBlock.params().get(p.name());
            if (livePv != null && livePv.modifierDriven()) {
                continue;
            }
            if (w.discreteOrdinal() || Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
                int ord = w.discreteOrdinal() ? w.ordinal() : Fm9TaperLaws.displayToWire16(p, w.displayValue());
                int wantWire = p.isEnum() ? Fm9TaperLaws.enumOptionIndexToWire16(p, ord) : ord;
                if (subtypeChanging || livePv == null || livePv.wire16() != wantWire) {
                    ops.add(new PendingWriteOp(eid, p.pid(), p.name(), true, ord, wantWire,
                            p.isEnum() ? p.optionAt(ord) : Integer.toString(ord)));
                    writtenPids.add(p.pid());
                }
            } else {
                int wantWire = Fm9TaperLaws.displayToWire16(p, w.displayValue());
                if (subtypeChanging || livePv == null || Math.abs(livePv.wire16() - wantWire) > 8) {
                    ops.add(new PendingWriteOp(eid, p.pid(), p.name(), false, w.displayValue(), 0,
                            Fm9TaperLaws.formatWire16(p, wantWire)));
                    writtenPids.add(p.pid());
                }
            }
        }

        return ops;
    }

    /**
     * Checks channels {@code A..D} of {@code liveBlock} against {@code profile}'s subtype and static
     * parameters using {@link RigBlockSnapshot#rawAllChannelsWire16()} (ignoring dynamic Key/Scale/Hz
     * and parallel-adapted routing params). Checks the currently active channel first.
     */
    public static Optional<String> findMatchingChannel(
            Fm9FxProfile profile,
            RigBlockSnapshot liveBlock,
            Fm9UnifiedCatalog catalog,
            boolean liveParallel
    ) {
        Optional<BlockSpec> bOpt = catalog.block(liveBlock.family());
        if (bOpt.isEmpty() || liveBlock.rawAllChannelsWire16().length == 0) {
            return Optional.empty();
        }
        BlockSpec blkSpec = bOpt.get();
        int chCount = Math.max(1, liveBlock.channelsSupported());
        int stride = liveBlock.channelStride();
        if (stride <= 0) {
            return Optional.empty();
        }

        // Check active channel first, then remaining channels 0..chCount-1
        List<Integer> order = new ArrayList<>(chCount);
        order.add(Math.clamp(liveBlock.channelIndex(), 0, chCount - 1));
        for (int ch = 0; ch < chCount; ch++) {
            if (!order.contains(ch)) {
                order.add(ch);
            }
        }

        Set<String> routingRelaxedParams = routingParamsIfCrossPlacement(profile, blkSpec, catalog, liveParallel);
        Map<String, String> wantEnums = adaptEnumsForPlacement(profile, blkSpec, catalog, liveParallel);
        Map<String, Double> wantParams = adaptParamsForPlacement(profile, blkSpec, catalog, liveParallel);

        for (int ch : order) {
            if (channelMatchesProfile(ch, stride, liveBlock.rawAllChannelsWire16(),
                    profile, blkSpec, catalog, wantEnums, wantParams, routingRelaxedParams)) {
                return Optional.of(String.valueOf((char) ('A' + ch)));
            }
        }
        return Optional.empty();
    }

    private static boolean channelMatchesProfile(
            int ch,
            int stride,
            int[] allWords,
            Fm9FxProfile profile,
            BlockSpec blkSpec,
            Fm9UnifiedCatalog catalog,
            Map<String, String> wantEnums,
            Map<String, Double> wantParams,
            Set<String> relaxedRoutingParams
    ) {
        int base = ch * stride;
        if (base >= allWords.length) {
            return false;
        }
        // Check primary subtype via catalog.resolveType + wire16 conversion (unmatched subtype = no match!)
        if (!profile.subtype().isBlank() && blkSpec.primaryTypePid() != null) {
            Optional<TypeResolution> trOpt = catalog.resolveType(blkSpec.family(), profile.subtype());
            if (trOpt.isEmpty()) {
                return false;
            }
            TypeResolution tr = trOpt.get();
            int tPid = tr.typePid();
            if (base + tPid >= allWords.length) {
                return false;
            }
            Optional<ParamSpec> tp = blkSpec.paramByPid(tPid);
            if (tp.isEmpty()) {
                return false;
            }
            int wantWire = Fm9TaperLaws.enumOptionIndexToWire16(tp.get(), tr.ordinal());
            if (allWords[base + tPid] != wantWire) {
                return false;
            }
        }

        Set<String> drivenParams = profile.syncBinding() != null ? profile.syncBinding().drivenParamNames() : Set.of();

        for (Map.Entry<String, String> e : wantEnums.entrySet()) {
            if (drivenParams.contains(e.getKey()) || relaxedRoutingParams.contains(e.getKey())) {
                continue;
            }
            Optional<ParamSpec> pOpt = blkSpec.findParam(e.getKey());
            if (pOpt.isEmpty()) {
                continue;
            }
            ParamSpec p = pOpt.get();
            if (base + p.pid() >= allWords.length) {
                return false;
            }
            int wantOrd = p.resolveOptionOrdinal(e.getValue());
            int wantWire = wantOrd >= 0 ? Fm9TaperLaws.enumOptionIndexToWire16(p, wantOrd) : -1;
            if (wantWire >= 0 && allWords[base + p.pid()] != wantWire) {
                return false;
            }
        }

        for (Map.Entry<String, Double> e : wantParams.entrySet()) {
            if (drivenParams.contains(e.getKey()) || relaxedRoutingParams.contains(e.getKey())) {
                continue;
            }
            Optional<ParamSpec> pOpt = blkSpec.findParam(e.getKey());
            if (pOpt.isEmpty()) {
                continue;
            }
            ParamSpec p = pOpt.get();
            if (base + p.pid() >= allWords.length) {
                return false;
            }
            int wantWire = Fm9TaperLaws.displayToWire16(p, e.getValue());
            int actualWire = allWords[base + p.pid()];
            int tol = Fm9TaperLaws.isDiscreteWireOrdinal(p) ? 0 : CONTINUOUS_WIRE_TOLERANCE;
            if (Math.abs(actualWire - wantWire) > tol) {
                return false;
            }
        }
        return true;
    }

    /** Computes dynamic Key / Scale / Resonator Hz &amp; Chord / Synth Hz writes for a profile activation. */
    public static List<LiveParamWrite> computeDynamicSyncWrites(
            Fm9FxProfile profile,
            RigBlockSnapshot liveBlock,
            ParsedKeyMode keyMode,
            ActiveChord liveChord,
            Fm9MusicalSyncConfig syncConfig,
            Boolean negativeFeedbackOverride
    ) {
        DynamicSyncBinding binding = profile.syncBinding();
        if (binding == null || !binding.hasAnyBinding()) {
            return List.of();
        }
        Fm9MusicalSyncConfig cfg = syncConfig != null ? syncConfig : Fm9MusicalSyncConfig.defaults();
        List<LiveParamWrite> writes = new ArrayList<>();

        if (binding.bindPitchKey() || binding.bindPitchScale()) {
            PitchSyncMode mode = cfg.pitchMode() != PitchSyncMode.OFF
                    ? cfg.pitchMode()
                    : switch (binding.defaultCadence()) {
                        case SONG_KEY -> PitchSyncMode.SONG_KEY;
                        case LIVE_CHORDS -> PitchSyncMode.EVERY_CHORD;
                        default -> PitchSyncMode.SMART_CHORDS;
                    };
            PitchTarget target = Fm9MusicalMath.resolvePitchTarget(keyMode, liveChord, mode);
            if (target != null) {
                if (binding.bindPitchKey()) {
                    writes.add(LiveParamWrite.discrete(Fm9MusicalMath.PID_PITCH_KEY, target.keyOrdinal()));
                }
                if (binding.bindPitchScale()) {
                    writes.add(LiveParamWrite.discrete(Fm9MusicalMath.PID_PITCH_SCALE, target.scaleOrdinal()));
                }
            }
        }

        if (binding.bindResonatorRootHz() || binding.bindResonatorChord()) {
            ResonatorSyncMode mode = cfg.resonatorMode() != ResonatorSyncMode.OFF
                    ? cfg.resonatorMode()
                    : (binding.defaultCadence() == Fm9FxProfile.SyncCadence.SONG_KEY
                            ? ResonatorSyncMode.SONG_KEY
                            : ResonatorSyncMode.LIVE_CHORDS);
            boolean negFdbk;
            if (negativeFeedbackOverride != null) {
                negFdbk = negativeFeedbackOverride;
            } else if (liveBlock != null && liveBlock.params().containsKey("RESONATOR_FDBK1")) {
                double f1 = liveBlock.params().get("RESONATOR_FDBK1").numericValue();
                double mf = liveBlock.params().containsKey("RESONATOR_MASTERFDBK")
                        ? liveBlock.params().get("RESONATOR_MASTERFDBK").numericValue()
                        : 100.0;
                negFdbk = mf == 0.0 ? (f1 < 0.0) : ((f1 * mf) < 0.0);
            } else {
                negFdbk = binding.compensateNegFeedback2x();
            }
            ResonatorTarget target = Fm9MusicalMath.resolveResonatorTarget(
                    keyMode, liveChord, mode, cfg.resonatorRegister(), negFdbk, cfg.resonatorSkipShortChords());
            if (target != null) {
                if (binding.bindResonatorRootHz()) {
                    writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RESONATOR_FREQ, target.freqHz()));
                }
                if (binding.bindResonatorChord()) {
                    writes.add(LiveParamWrite.discrete(Fm9MusicalMath.PID_RESONATOR_CHORD, target.chordOrdinal()));
                }
            }
        }

        if (binding.synthVoiceMode() != SynthVoiceMode.NONE) {
            SynthSyncMode mode = switch (binding.synthVoiceMode()) {
                case LIVE_CHORD_TRIAD, LIVE_CHORD_SEVENTH -> SynthSyncMode.LIVE_CHORDS_TRIAD;
                case ROOT_FIFTH_OCTAVE -> cfg.synthMode().followsChords()
                        ? SynthSyncMode.LIVE_CHORDS_DRONE
                        : SynthSyncMode.SONG_KEY_DRONE;
                default -> cfg.synthMode();
            };
            SynthTarget target = Fm9MusicalMath.resolveSynthTarget(keyMode, liveChord, mode, cfg.synthRegister());
            if (target != null) {
                writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_SYNTH_FREQ1, target.freq1Hz()));
                writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_SYNTH_FREQ2, target.freq2Hz()));
                writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_SYNTH_FREQ3, target.freq3Hz()));
            }
        }

        if (binding.multitapSyncMode() != MultitapSyncMode.NONE) {
            MultitapSyncEngine engine = switch (binding.multitapSyncMode()) {
                case COMB_TIME -> MultitapSyncEngine.COMB_TIME;
                case BAND_FREQ -> MultitapSyncEngine.BAND_FREQ;
                case RING_FREQ -> MultitapSyncEngine.RING_FREQ;
                case NONE -> MultitapSyncEngine.NONE;
            };
            ResonatorSyncMode mode = cfg.multitapMode() != ResonatorSyncMode.OFF
                    ? cfg.multitapMode()
                    : (binding.defaultCadence() == Fm9FxProfile.SyncCadence.SONG_KEY
                            ? ResonatorSyncMode.SONG_KEY
                            : ResonatorSyncMode.LIVE_CHORDS);
            boolean negComb = false;
            if (engine == MultitapSyncEngine.COMB_TIME) {
                Double g1 = profile.staticParams().get("MULTITAP_COMBGAIN1");
                Double mg = profile.staticParams().get("MULTITAP_MSTRCOMBGAIN");
                if (g1 != null) {
                    double effMg = mg != null ? mg : 100.0;
                    negComb = effMg == 0.0 ? (g1 < 0.0) : ((g1 * effMg) < 0.0);
                }
            }
            MultitapTarget target = Fm9MusicalMath.resolveMultitapTarget(
                    keyMode, liveChord, mode, engine, cfg.resonatorRegister(),
                    negComb, cfg.resonatorSkipShortChords());
            if (target != null) {
                int[] pids = switch (engine) {
                    case COMB_TIME -> new int[] {
                            Fm9MusicalMath.PID_MULTITAP_COMBTIME1, Fm9MusicalMath.PID_MULTITAP_COMBTIME2,
                            Fm9MusicalMath.PID_MULTITAP_COMBTIME3, Fm9MusicalMath.PID_MULTITAP_COMBTIME4
                    };
                    case BAND_FREQ -> new int[] {
                            Fm9MusicalMath.PID_MULTITAP_FREQ1, Fm9MusicalMath.PID_MULTITAP_FREQ2,
                            Fm9MusicalMath.PID_MULTITAP_FREQ3, Fm9MusicalMath.PID_MULTITAP_FREQ4
                    };
                    case RING_FREQ -> new int[] {
                            Fm9MusicalMath.PID_MULTITAP_RINGFREQ1, Fm9MusicalMath.PID_MULTITAP_RINGFREQ2,
                            Fm9MusicalMath.PID_MULTITAP_RINGFREQ3, Fm9MusicalMath.PID_MULTITAP_RINGFREQ4
                    };
                    case NONE -> new int[0];
                };
                double[] vals = { target.tap1(), target.tap2(), target.tap3(), target.tap4() };
                for (int i = 0; i < pids.length; i++) {
                    writes.add(LiveParamWrite.continuous(pids[i], vals[i]));
                }
            }
        }

        if (binding.auxSyncMode() != AuxSyncMode.NONE) {
            switch (binding.auxSyncMode()) {
                case RESONATOR_MANUAL -> {
                    ResonatorSyncMode mode = cfg.resonatorMode() != ResonatorSyncMode.OFF
                            ? cfg.resonatorMode()
                            : (binding.defaultCadence() == Fm9FxProfile.SyncCadence.SONG_KEY
                                    ? ResonatorSyncMode.SONG_KEY
                                    : ResonatorSyncMode.LIVE_CHORDS);
                    boolean negFdbk = negativeFeedbackOverride != null
                            ? negativeFeedbackOverride
                            : binding.compensateNegFeedback2x();
                    ResonatorManualTarget target = Fm9MusicalMath.resolveResonatorManualTarget(
                            keyMode, liveChord, mode, cfg.resonatorRegister(), negFdbk, cfg.resonatorSkipShortChords());
                    if (target != null) {
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RESONATOR_FREQ1, target.freq1Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RESONATOR_FREQ2, target.freq2Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RESONATOR_FREQ3, target.freq3Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RESONATOR_FREQ4, target.freq4Hz()));
                    }
                }
                case FILTER_COMB -> {
                    ResonatorSyncMode mode = cfg.auxMode() != ResonatorSyncMode.OFF
                            ? cfg.auxMode() : ResonatorSyncMode.LIVE_CHORDS;
                    FilterCombTarget target = Fm9MusicalMath.resolveFilterCombTarget(
                            keyMode, liveChord, mode, cfg.resonatorRegister(), cfg.resonatorSkipShortChords());
                    if (target != null) {
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_FILTER_COMBTIME, target.combTimeMs()));
                    }
                }
                case RINGMOD_CARRIER -> {
                    ResonatorSyncMode mode = cfg.auxMode() != ResonatorSyncMode.OFF
                            ? cfg.auxMode() : ResonatorSyncMode.LIVE_CHORDS;
                    double fine = profile.staticParams().getOrDefault("RINGMOD_FINE", 1.0);
                    RingModTarget target = Fm9MusicalMath.resolveRingModTarget(
                            keyMode, liveChord, mode, Fm9MusicalSyncConfig.Register.MID,
                            fine, cfg.resonatorSkipShortChords());
                    if (target != null) {
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_RINGMOD_COARSE, target.coarseHz()));
                    }
                }
                case PEQ_HARMONIC -> {
                    ResonatorSyncMode mode = cfg.auxMode() != ResonatorSyncMode.OFF
                            ? cfg.auxMode() : ResonatorSyncMode.LIVE_CHORDS;
                    PeqHarmonicTarget target = Fm9MusicalMath.resolvePeqHarmonicTarget(
                            keyMode, liveChord, mode, cfg.resonatorSkipShortChords());
                    if (target != null) {
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_PEQ_FREQ1, target.freq1Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_PEQ_FREQ2, target.freq2Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_PEQ_FREQ3, target.freq3Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_PEQ_FREQ4, target.freq4Hz()));
                        writes.add(LiveParamWrite.continuous(Fm9MusicalMath.PID_PEQ_FREQ5, target.freq5Hz()));
                    }
                }
                case NONE -> {
                }
            }
        }

        return writes;
    }

    /** Adapts parallel-wet vs. series Mix/Level/numeric-KillDry parameters cleanly to match the actual grid lane. */
    static Map<String, Double> adaptParamsForPlacement(
            Fm9FxProfile profile,
            BlockSpec blkSpec,
            Fm9UnifiedCatalog catalog,
            boolean targetParallel
    ) {
        Map<String, Double> out = new LinkedHashMap<>(profile.staticParams());
        Optional<BlockRoutingProfile> rpOpt = catalog.routingProfile(blkSpec.family());
        if (rpOpt.isEmpty() || !rpOpt.get().parallelWetCapable()) {
            return out;
        }
        BlockRoutingProfile rp = rpOpt.get();
        if (targetParallel) {
            if (!rp.mixParam().isBlank()) {
                out.put(rp.mixParam(), 100.0);
            }
            if (!rp.levelParam().isBlank()) {
                double curLvl = out.getOrDefault(rp.levelParam(), 0.0);
                if (curLvl >= -1.0 && !profile.isParallelPlacement()) {
                    out.put(rp.levelParam(), -6.0);
                }
            }
            if (!rp.killDryParam().isBlank()) {
                blkSpec.findParam(rp.killDryParam()).ifPresent(kp -> {
                    if (!kp.isEnum()) {
                        out.put(kp.name(), 1.0);
                    }
                });
            }
        } else if (profile.isParallelPlacement()) {
            // Parallel profile placed in series: drop Mix from 100% so dry guitar punches cleanly out front
            if (!rp.mixParam().isBlank()) {
                double seriesMix = switch (blkSpec.family()) {
                    case "DELAY" -> 26.0;
                    case "RINGMOD" -> 30.0;
                    case "MULTITAP" -> 32.0;
                    default -> 38.0;
                };
                out.put(rp.mixParam(), seriesMix);
            }
            if (!rp.levelParam().isBlank()) {
                out.put(rp.levelParam(), 0.0);
            }
            if (!rp.killDryParam().isBlank()) {
                blkSpec.findParam(rp.killDryParam()).ifPresent(kp -> {
                    if (!kp.isEnum()) {
                        out.put(kp.name(), 0.0);
                    }
                });
            }
        }
        return out;
    }

    /** Adapts parallel-wet vs. series BypassMode and KillDry enums cleanly to match the actual grid lane. */
    static Map<String, String> adaptEnumsForPlacement(
            Fm9FxProfile profile,
            BlockSpec blkSpec,
            Fm9UnifiedCatalog catalog,
            boolean targetParallel
    ) {
        Map<String, String> out = new LinkedHashMap<>(profile.staticEnums());
        Optional<BlockRoutingProfile> rpOpt = catalog.routingProfile(blkSpec.family());
        if (rpOpt.isEmpty() || !rpOpt.get().parallelWetCapable()) {
            return out;
        }
        BlockRoutingProfile rp = rpOpt.get();
        if (targetParallel) {
            if (!rp.bypassModeParam().isBlank() && !rp.preferredParallelBypassMode().isBlank()) {
                out.put(rp.bypassModeParam(), rp.preferredParallelBypassMode());
            }
            if (!rp.killDryParam().isBlank()) {
                blkSpec.findParam(rp.killDryParam()).ifPresent(kp -> {
                    if (kp.isEnum()) {
                        out.put(kp.name(), "ON");
                    }
                });
            }
        } else if (profile.isParallelPlacement()) {
            if (!rp.bypassModeParam().isBlank()) {
                out.put(rp.bypassModeParam(), "THRU");
            }
            if (!rp.killDryParam().isBlank()) {
                blkSpec.findParam(rp.killDryParam()).ifPresent(kp -> {
                    if (kp.isEnum()) {
                        out.put(kp.name(), "OFF");
                    }
                });
            }
        }
        return out;
    }

    private static Set<String> routingParamsIfCrossPlacement(
            Fm9FxProfile profile,
            BlockSpec blkSpec,
            Fm9UnifiedCatalog catalog,
            boolean liveParallel
    ) {
        if (profile.isParallelPlacement() == liveParallel) {
            return Set.of();
        }
        Optional<BlockRoutingProfile> rpOpt = catalog.routingProfile(blkSpec.family());
        if (rpOpt.isEmpty()) {
            return Set.of();
        }
        BlockRoutingProfile rp = rpOpt.get();
        Set<String> s = new LinkedHashSet<>();
        if (!rp.mixParam().isBlank()) {
            s.add(rp.mixParam());
        }
        if (!rp.levelParam().isBlank()) {
            s.add(rp.levelParam());
        }
        if (!rp.bypassModeParam().isBlank()) {
            s.add(rp.bypassModeParam());
        }
        if (!rp.killDryParam().isBlank()) {
            s.add(rp.killDryParam());
        }
        return s;
    }

    private static void bypassOtherBankBlocks(
            Fm9DeviceClient client,
            String engagedFamily,
            int engagedInstance,
            List<BlockRef> bankBlocks,
            FullRigSnapshot snap
    ) {
        if (bankBlocks == null || bankBlocks.isEmpty()) {
            return;
        }
        for (BlockRef ref : bankBlocks) {
            int inst = Math.max(1, ref.instance());
            if (ref.family().equalsIgnoreCase(engagedFamily) && inst == engagedInstance) {
                continue;
            }
            Optional<RigBlockSnapshot> other = findLiveBlock(snap, ref.family(), inst);
            if (other.isPresent() && !other.get().bypassed()) {
                client.setBypass(other.get().family(), other.get().instance(), true);
            }
        }
    }

    public static Optional<RigBlockSnapshot> findLiveBlock(FullRigSnapshot snap, String family, int instance) {
        if (snap == null || family == null) {
            return Optional.empty();
        }
        return snap.blocks().stream()
                .filter(b -> family.equalsIgnoreCase(b.family()) && b.instance() == instance)
                .findFirst();
    }

    public static boolean isBlockOnParallelLane(RigBlockSnapshot blk, Fm9GridModel grid) {
        if (blk == null || grid == null || blk.gridRow() < 0) {
            return false;
        }
        return blk.gridRow() != findSpineRow(grid);
    }

    private static Boolean inferProfileNegativeFeedback(Fm9FxProfile profile) {
        Double f1 = profile.staticParams().get("RESONATOR_FDBK1");
        if (f1 == null) {
            return null;
        }
        double mf = profile.staticParams().getOrDefault("RESONATOR_MASTERFDBK", 100.0);
        return mf == 0.0 ? (f1 < 0.0) : ((f1 * mf) < 0.0);
    }

    private static boolean isModifierDriven(RigBlockSnapshot blk, String paramName) {
        if (blk == null || paramName == null) {
            return false;
        }
        DecodedParamValue pv = blk.params().get(paramName);
        return pv != null && pv.modifierDriven();
    }

    private static int findSpineRow(Fm9GridModel grid) {
        for (int r = 0; r < Fm9GridModel.ROWS; r++) {
            if (grid.cellAt(r, 0).effectId() == 37) {
                return r;
            }
        }
        return 2;
    }

    private static int findFamilyColOnRow(Fm9GridModel grid, Fm9UnifiedCatalog catalog, String family, int row) {
        Optional<BlockSpec> spec = catalog.block(family);
        if (spec.isEmpty()) {
            return -1;
        }
        for (int c = 0; c < Fm9GridModel.COLS; c++) {
            int eid = grid.cellAt(row, c).effectId();
            if (eid > 0 && spec.get().effectIds().contains(eid)) {
                return c;
            }
        }
        return -1;
    }

    /**
     * Cleans up a previously auditioned effect block when Audition Swap mode switches to a different
     * block family:
     * <ul>
     *   <li>If {@code installedByAudition == true}, removes the block from the FM9 grid (clearing its
     *       parallel branch cleanly, or bridging its serial cell with a cable-preserving shunt) so DSP CPU
     *       never creeps upward while auditioning profiles.</li>
     *   <li>If {@code installedByAudition == false} (an original preset block), never removes it —
     *       simply bypasses it cleanly.</li>
     * </ul>
     */
    public static boolean cleanupAuditionBlock(
            Fm9DeviceClient client,
            Fm9UnifiedCatalog catalog,
            FullRigSnapshot snap,
            int effectId,
            boolean installedByAudition
    ) {
        return cleanupAuditionBlockDetailed(client, catalog, snap, effectId, installedByAudition).ok();
    }

    /** Cleans up a previously auditioned block and reports any fallback VOLPAN bridge effectId created. */
    public static CleanupResult cleanupAuditionBlockDetailed(
            Fm9DeviceClient client,
            Fm9UnifiedCatalog catalog,
            FullRigSnapshot snap,
            int effectId,
            boolean installedByAudition
    ) {
        if (client == null || catalog == null || snap == null || !snap.connected() || effectId <= 0) {
            return new CleanupResult(false, 0);
        }
        RigBlockSnapshot blk = snap.blocks().stream()
                .filter(b -> b.effectId() == effectId)
                .findFirst()
                .orElse(null);
        if (blk == null) {
            return new CleanupResult(false, 0);
        }
        if (!installedByAudition) {
            boolean ok = blk.bypassed() || client.setBypass(blk.family(), blk.instance(), true);
            return new CleanupResult(ok, 0);
        }
        if (blk.gridRow() < 0 || blk.gridCol() < 0) {
            return new CleanupResult(false, 0);
        }
        Fm9GridModel grid = Fm9GridModel.fromSnapshot(snap, catalog);
        boolean parallel = isBlockOnParallelLane(blk, grid);
        if (parallel) {
            WriteVerificationResult res = client.deleteCell(blk.gridRow(), blk.gridCol(), false);
            Fm9DiagnosticLog.info("FM9-FX", "Audition swap removed parallel " + blk.gridLabel() + " "
                    + blk.instance() + ": " + res.message());
            return new CleanupResult(res.ok(), 0);
        }
        Fm9DeviceClient.ShuntBridgeResult res = client.replaceCellWithShunt(blk.gridRow(), blk.gridCol());
        Fm9DiagnosticLog.info("FM9-FX", "Audition swap bridged serial " + blk.gridLabel() + " "
                + blk.instance() + ": " + res.message());
        return new CleanupResult(res.ok(), res.bridgeEffectId());
    }

    private static String leftNeighborBlockRef(Fm9GridModel grid, RigBlockSnapshot blk, Fm9UnifiedCatalog catalog) {
        if (grid == null || blk == null || blk.gridRow() < 0 || blk.gridCol() <= 0) {
            return "";
        }
        for (int c = blk.gridCol() - 1; c >= 0; c--) {
            CellState cell = grid.cellAt(blk.gridRow(), c);
            if (cell.effectId() > 0 && !cell.shunt()) {
                Optional<BlockSpec> bOpt = catalog.blockByEffectId(cell.effectId());
                if (bOpt.isPresent()) {
                    BlockSpec b = bOpt.get();
                    return b.family() + " " + b.instanceForEffectId(cell.effectId());
                }
            }
        }
        return "";
    }

    private static String findSeriesPreAmpAnchor(Fm9GridModel grid, Fm9UnifiedCatalog catalog) {
        int spine = findSpineRow(grid);
        if (findFamilyColOnRow(grid, catalog, "INPUT", spine) >= 0) {
            return "INPUT 1";
        }
        return "";
    }

    private static String findSeriesAfterAnchor(Fm9GridModel grid, Fm9UnifiedCatalog catalog) {
        int spine = findSpineRow(grid);
        if (findFamilyColOnRow(grid, catalog, "CAB", spine) >= 0) {
            return "CAB 1";
        }
        if (findFamilyColOnRow(grid, catalog, "AMP", spine) >= 0) {
            return "AMP 1";
        }
        return "";
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    private static Fm9PlanProposal invalidProposal(String error, Integer presetNumber) {
        return new Fm9PlanProposal(false, "", "", false, presetNumber, List.of(), List.of(), "[]", error);
    }

    static RawActionItem insertBlockItem(String block, int inst, String afterBlock, String pos, String reason) {
        return new RawActionItem(
                "insert_block", block, inst, "", null, "", "", null,
                "", null, null, pos == null ? "" : pos, reason, "",
                afterBlock == null ? "" : afterBlock, "", null, null, null);
    }

    static RawActionItem parallelBranchItem(
            BlockRef splitFrom,
            BlockRef mergeInto,
            List<BlockRef> blocks,
            String reason
    ) {
        return new RawActionItem(
                "add_parallel_branch", "", 1, "", null, "", "", null,
                "", null, null, "", reason, "",
                "", "", null,
                new ParallelBranchSpec(splitFrom, mergeInto, blocks, true), null);
    }

    static RawActionItem typeItem(String block, int inst, String subtype, String reason) {
        return new RawActionItem(
                "set_type", block, inst, "", null, "", subtype, null,
                "", null, null, "", reason, "",
                "", "", null, null, null);
    }

    static RawActionItem enumItem(String block, int inst, String param, String option, String reason) {
        return new RawActionItem(
                "set_enum", block, inst, param, null, option, "", null,
                "", null, null, "", reason, "",
                "", "", null, null, null);
    }

    static RawActionItem paramItem(String block, int inst, String param, double value, String reason) {
        return new RawActionItem(
                "set_param", block, inst, param, value, "", "", null,
                "", null, null, "", reason, "",
                "", "", null, null, null);
    }

    static RawActionItem bypassItem(String block, int inst, boolean bypassed, String reason) {
        return new RawActionItem(
                "set_bypass", block, inst, "", null, "", "", bypassed,
                "", null, null, "", reason, "",
                "", "", null, null, null);
    }

    static RawActionItem channelItem(String block, int inst, String channel, String reason) {
        return new RawActionItem(
                "set_channel", block, inst, "", null, "", "", null,
                channel, null, null, "", reason, "",
                "", "", null, null, null);
    }

    static RawActionItem removeBlockItem(String block, int inst, boolean bridgeWithShunt, String reason) {
        return new RawActionItem(
                "remove_block", block, inst, "", null, "", "", null,
                "", null, null, "", reason, "",
                "", "", bridgeWithShunt, null, null);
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
