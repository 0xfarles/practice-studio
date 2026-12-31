package com.studio.fm9;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmClientHandle;
import com.javabot.ai.LlmInstance;
import com.javabot.ai.RepairLoop;
import com.javabot.ai.RepairResult;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.ChatMessage;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9BlockInfo;
import com.studio.fm9.Fm9Models.Fm9ChatReply;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.TopologyApplyResult;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.planner.Fm9ContextBuilder;
import com.studio.fm9.planner.Fm9PlanCodec;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sysex.CoreMidiFm9Transport;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9DeviceClient.PendingWriteOp;
import com.studio.fm9.sysex.Fm9MidiTransport;
import com.studio.fm9.sysex.Fm9TaperLaws;

/**
 * Pure-Java, subtype-aware, {@code blockdocs}-powered Fractal FM9 (FW 13.00)
 * Tone Engine.
 *
 * <p>Unifies {@link Fm9DeviceClient} (CoreMIDI / simulated USB SysEx + lossless
 * {@code wire16} snapshots), {@link Fm9UnifiedCatalog} (1,535 named FW 13.00 {@code pid}s,
 * subtype masks, Amp circuit topologies, and {@code blockdocs} prose), and
 * {@code javabot-core}'s {@link LlmClientHandle} + {@link RepairLoop}.
 */
public final class NativeFm9ToneEngine implements Fm9ToneService {

    private static final Logger LOG = LoggerFactory.getLogger(NativeFm9ToneEngine.class);
    public static final String NO_LLM_GUIDANCE =
            "No AI provider/API key configured yet. Open Studio -> AI Provider, API Key & Model... (⌘,) "
                    + "to configure Gemini, Claude, or OpenAI. (Live FM9 reads, Scene 1–8, Undo/A/B, and "
                    + "Sync BPM remain 100% active without an API key.)";

    private final Fm9DeviceClient deviceClient;
    private final Fm9UnifiedCatalog catalog;
    private final Fm9ContextBuilder contextBuilder;
    private final LlmClientHandle llmHandle;

    public NativeFm9ToneEngine(
            Fm9MidiTransport transport,
            Fm9UnifiedCatalog catalog,
            LlmClientHandle llmHandle,
            StudioEventBus eventBus
    ) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.deviceClient = new Fm9DeviceClient(
                Objects.requireNonNull(transport, "transport"),
                this.catalog,
                eventBus
        );
        this.contextBuilder = new Fm9ContextBuilder(this.catalog);
        this.llmHandle = llmHandle != null ? llmHandle : new LlmClientHandle(null);
    }

    public static NativeFm9ToneEngine createLiveCoreMidi(LlmClientHandle llmHandle, StudioEventBus eventBus) {
        return new NativeFm9ToneEngine(
                new CoreMidiFm9Transport(),
                Fm9UnifiedCatalog.loadDefault(),
                llmHandle,
                eventBus
        );
    }

    /** Direct zero-LLM hardware &amp; snapshot API ({@code ADR-5.2}). */
    public Fm9RigApi rigApi() {
        return deviceClient;
    }

    public Fm9DeviceClient deviceClient() {
        return deviceClient;
    }

    /** Direct FW 13.00 catalog &amp; subtype inspection API ({@code ADR-5.2}). */
    @Override
    public Fm9UnifiedCatalog catalog() {
        return catalog;
    }

    @Override
    public Optional<Fm9RigApi> directRigApi() {
        return Optional.of(deviceClient);
    }

    @Override
    public Optional<FullRigSnapshot> fetchFullSnapshot() {
        return Optional.of(deviceClient.readFullRigSnapshot());
    }

    @Override
    public boolean isLlmAvailable() {
        return llmHandle.available();
    }

    @Override
    public Fm9RigState fetchState() {
        FullRigSnapshot snap = deviceClient.readFullRigSnapshot();
        if (!snap.connected()) {
            return Fm9RigState.unplugged(snap.errorMessage());
        }
        List<Fm9BlockInfo> blockInfos = new ArrayList<>(snap.blocks().size());
        Map<String, String> summaryValues = new LinkedHashMap<>();
        summaryValues.put("FIRMWARE", snap.firmwareVersion());
        summaryValues.put("TEMPO_BPM", Integer.toString(snap.tempoBpm()));

        for (RigBlockSnapshot blk : snap.blocks()) {
            String label = blk.activeSubtype().isBlank()
                    ? (blk.gridLabel() + " " + blk.instance())
                    : (blk.gridLabel() + " " + blk.instance() + " [" + blk.activeSubtype() + "]");
            blockInfos.add(new Fm9BlockInfo(
                    blk.effectId(),
                    blk.family(),
                    blk.instance(),
                    label,
                    blk.bypassed(),
                    blk.channelLetter(),
                    blk.gridRow(),
                    blk.gridCol()
            ));

            String keyPrefix = blk.instance() == 1 ? "" : (blk.family() + blk.instance() + ".");
            if (!blk.activeSubtype().isBlank()) {
                summaryValues.put(blk.family() + blk.instance() + "_SUBTYPE", blk.activeSubtype());
                if ("AMP".equals(blk.family()) && blk.instance() == 1) {
                    summaryValues.put("AMP_MODEL", blk.activeSubtype());
                }
            }
            for (DecodedParamValue pv : blk.params().values()) {
                if (pv.activeOnSubtype()) {
                    summaryValues.putIfAbsent(keyPrefix + pv.name(), pv.formattedValue());
                }
            }
        }

        return new Fm9RigState(
                true,
                true,
                snap.presetNumber(),
                snap.presetLabel(),
                snap.presetName(),
                snap.activeScene(),
                snap.activeSceneName(),
                snap.scenes(),
                blockInfos,
                summaryValues,
                false,
                ""
        );
    }

    @Override
    public Fm9ChatReply chat(List<ChatMessage> messages) {
        if (!llmHandle.available()) {
            return new Fm9ChatReply(false, "", "", NO_LLM_GUIDANCE);
        }
        if (messages == null || messages.isEmpty()) {
            return new Fm9ChatReply(false, "", "", "Enter a tone question first.");
        }
        try {
            FullRigSnapshot rig = deviceClient.readCachedOrFreshRigSnapshot();
            String latest = sanitizePrompt(messages.get(messages.size() - 1).content());
            String sys = contextBuilder.buildChatSystemPrompt(rig, latest);

            ChatRequest req = ChatRequest.create()
                    .system(sys)
                    .maxTokens(4096)
                    .jsonOnly(false);
            for (ChatMessage m : messages) {
                if ("assistant".equalsIgnoreCase(m.role())) {
                    req.assistant(m.content());
                } else {
                    req.user(m.content());
                }
            }
            ChatResponse resp = llmHandle.complete(req);
            return new Fm9ChatReply(true, resp.text == null ? "" : resp.text.strip(), "", "");
        } catch (Exception e) {
            LOG.warn("FM9 chat turn failed: {}", e.getMessage());
            return new Fm9ChatReply(false, "", "",
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    @Override
    public Fm9PlanProposal plan(String prompt, boolean wholeRig) {
        String cleanPrompt = sanitizePrompt(prompt);
        if (cleanPrompt.isEmpty()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    "Enter a tone prompt first.");
        }
        if (!llmHandle.available()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    NO_LLM_GUIDANCE);
        }

        FullRigSnapshot rig = deviceClient.readFullRigSnapshot();
        if (!rig.connected()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    "FM9 USB-MIDI is unplugged (" + rig.errorMessage() + "). Connect your FM9 and retry.");
        }

        try {
            List<com.javabot.ai.ChatMessage> history = new ArrayList<>();
            String pass1Sys = contextBuilder.buildPlanSystemPrompt(rig, cleanPrompt, wholeRig, List.of());
            LlmInstance pass1Inst = new LlmInstance(llmHandle, pass1Sys, history, null, 8192, true);
            RepairLoop repairLoop = new RepairLoop(2, RepairLoop.DEFAULT_REPAIR_TEMPLATE);

            RepairResult<ParsedPlanSpec> result = repairLoop.run(
                    pass1Inst,
                    cleanPrompt,
                    Fm9PlanCodec::parse,
                    spec -> Fm9PlanValidator.validateForRepair(spec, rig, catalog, true)
            );

            // Optional Tier-2 inspect_requests bounce (ADR-4.3)
            if (result.success && result.artifact != null
                    && !result.artifact.inspectRequests().isEmpty()
                    && result.artifact.actions().isEmpty()) {
                String pass2Sys = contextBuilder.buildPlanSystemPrompt(
                        rig, cleanPrompt, wholeRig, result.artifact.inspectRequests());
                LlmInstance pass2Inst = new LlmInstance(
                        llmHandle, pass2Sys, new ArrayList<>(), null, 8192, true);
                result = repairLoop.run(
                        pass2Inst,
                        cleanPrompt,
                        Fm9PlanCodec::parse,
                        spec -> Fm9PlanValidator.validateForRepair(spec, rig, catalog, false)
                );
            }

            if (!result.success || result.artifact == null) {
                List<String> lastProblems = result.attempts.isEmpty()
                        ? List.of("Model returned no plan")
                        : result.attempts.get(result.attempts.size() - 1).problems;
                return new Fm9PlanProposal(
                        false, "", "", wholeRig, rig.presetNumber(), List.of(), List.of(), "[]",
                        String.join(" | ", lastProblems));
            }

            ParsedPlanSpec spec = result.artifact;
            ValidatedPlan validated = Fm9PlanValidator.validate(spec, rig, catalog);
            if (!validated.ok()) {
                return new Fm9PlanProposal(
                        false, spec.summary(), "", wholeRig, rig.presetNumber(),
                        validated.actions(), validated.inheritedBlocks(), spec.rawActionsJson(),
                        String.join(" | ", validated.blockingErrors()));
            }

            String summary = spec.summary().isBlank()
                    ? ("Validated " + validated.actions().size() + " FM9 edit-buffer change(s) on "
                            + rig.presetLabel() + " " + rig.presetName())
                    : spec.summary();
            return new Fm9PlanProposal(
                    true,
                    summary,
                    sha256Short(spec.rawActionsJson()),
                    wholeRig,
                    rig.presetNumber(),
                    validated.actions(),
                    validated.inheritedBlocks(),
                    spec.rawActionsJson(),
                    "",
                    validated.targetGrid(),
                    validated.gridDiff(),
                    validated.estimatedCpuPct()
            );
        } catch (Exception e) {
            LOG.warn("FM9 plan generation failed: {}", e.getMessage());
            return new Fm9PlanProposal(
                    false, "", "", wholeRig, rig.presetNumber(), List.of(), List.of(), "[]",
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    @Override
    public Fm9ApplyReport applyPlan(Fm9PlanProposal proposal) {
        if (proposal == null || !proposal.ok() || proposal.actions().isEmpty()) {
            return new Fm9ApplyReport(false, 0, 0, "No confirmed FM9 actions to apply.", List.of());
        }
        if (proposal.hasBlockingErrors()) {
            return new Fm9ApplyReport(false, 0, proposal.actions().size(),
                    "Refused apply: proposal has blocking validation errors.", List.of());
        }

        FullRigSnapshot preRig = deviceClient.readFullRigSnapshot();
        if (!preRig.connected()) {
            return new Fm9ApplyReport(false, 0, proposal.actions().size(),
                    "FM9 disconnected — nothing transmitted.", List.of());
        }
        if (proposal.expectedPreset() != null
                && preRig.presetNumber() >= 0
                && proposal.expectedPreset() != preRig.presetNumber()) {
            return new Fm9ApplyReport(
                    false, 0, proposal.actions().size(),
                    "Preset changed on FM9 (expected #" + proposal.expectedPreset()
                            + ", now #" + preRig.presetNumber() + "). Re-plan before applying.",
                    List.of());
        }

        // Arm lossless raw-wire16 Undo & Slot-A snapshot if plan mutates edit-buffer blocks
        boolean mutatesBlocks = proposal.actions().stream()
                .anyMatch(a -> !("set_tempo".equals(a.kind()) || "set_scene".equals(a.kind())));
        if (mutatesBlocks) {
            deviceClient.armPreApplyUndoSnapshot(proposal.summary());
        }

        int applied = 0;
        int failed = 0;
        List<String> details = new ArrayList<>();

        // Execute atomic minimal 6x14 topology diff ONCE up-front if the plan mutates grid layout or cables
        boolean appliedUnifiedTopology = false;
        if (proposal.hasTopologyChanges() && proposal.targetGrid() != null) {
            TopologyApplyResult topoRes = deviceClient.applyTargetGrid(proposal.targetGrid());
            appliedUnifiedTopology = true;
            if (topoRes.ok()) {
                applied++;
                details.add("✓ " + topoRes.summary());
                for (String td : topoRes.details()) {
                    details.add("    " + td);
                }
            } else {
                failed++;
                details.add("✗ " + topoRes.summary());
                deviceClient.invalidateCache();
                return new Fm9ApplyReport(false, applied, failed,
                        "Topology update failed verification — aborted parameter writes.", details);
            }
        }

        int pendingBatchEffectId = -1;
        List<PendingWriteOp> pendingBatch = new ArrayList<>();
        List<Fm9Action> pendingBatchActions = new ArrayList<>();

        for (Fm9Action action : proposal.actions()) {
            if (appliedUnifiedTopology && isTopologyActionKind(action.kind())) {
                continue;
            }
            PendingWriteBundle bundle = toPendingWriteOps(action);
            if (bundle != null) {
                if (pendingBatchEffectId >= 0 && pendingBatchEffectId != bundle.effectId()) {
                    int[] counts = flushBlockBatch(pendingBatchEffectId, pendingBatch, pendingBatchActions, details);
                    applied += counts[0];
                    failed += counts[1];
                    pendingBatch.clear();
                    pendingBatchActions.clear();
                }
                pendingBatchEffectId = bundle.effectId();
                pendingBatch.addAll(bundle.ops());
                for (int i = 0; i < bundle.ops().size(); i++) {
                    pendingBatchActions.add(action);
                }
                continue;
            }

            // Flush any queued parameter writes before structural / bypass / channel / scene / tempo actions
            if (pendingBatchEffectId >= 0 && !pendingBatch.isEmpty()) {
                int[] counts = flushBlockBatch(pendingBatchEffectId, pendingBatch, pendingBatchActions, details);
                applied += counts[0];
                failed += counts[1];
                pendingBatch.clear();
                pendingBatchActions.clear();
                pendingBatchEffectId = -1;
            }

            boolean ok = switch (action.kind()) {
                case "set_bypass" -> deviceClient.setBypass(
                        action.block(), action.instance(), Boolean.TRUE.equals(action.bypassed()));
                case "set_channel" -> deviceClient.setChannel(
                        action.block(), action.instance(),
                        !action.typeName().isBlank()
                                ? action.typeName()
                                : String.valueOf((char) ('A' + (action.value() == null ? 0 : action.value().intValue()))));
                case "set_scene" -> deviceClient.setScene(action.value() == null ? 1 : action.value().intValue());
                case "set_tempo" -> deviceClient.setTempo(action.value() == null ? 120 : action.value().intValue());
                case "add_block", "insert_block" -> {
                    WriteVerificationResult r = deviceClient.addBlock(
                            action.block(), action.instance(), action.position());
                    if (r.ok()) {
                        applied++;
                        details.add("✓ " + r.message());
                    } else {
                        failed++;
                        details.add("✗ " + r.message());
                    }
                    yield true; // already tallied
                }
                default -> false;
            };

            if (!"add_block".equals(action.kind()) && !"insert_block".equals(action.kind())) {
                if (ok) {
                    applied++;
                    details.add("✓ " + action.humanLine());
                } else {
                    failed++;
                    details.add("✗ Failed: " + action.humanLine());
                }
            }
        }

        if (pendingBatchEffectId >= 0 && !pendingBatch.isEmpty()) {
            int[] counts = flushBlockBatch(pendingBatchEffectId, pendingBatch, pendingBatchActions, details);
            applied += counts[0];
            failed += counts[1];
        }

        deviceClient.invalidateCache();
        boolean allOk = failed == 0 && applied > 0;
        String summary = allOk
                ? ("Verified " + applied + "/" + applied + " change(s) on FM9 edit buffer.")
                : ("Applied " + applied + ", failed " + failed + " verification(s) on FM9.");
        return new Fm9ApplyReport(allOk, applied, failed, summary, details);
    }

    @Override
    public boolean setTempo(int bpm) {
        return deviceClient.setTempo(bpm);
    }

    @Override
    public boolean setScene(int scene1Based) {
        return deviceClient.setScene(scene1Based);
    }

    @Override
    public Fm9SnapshotStatus fetchSnapshots() {
        return deviceClient.snapshotStatus();
    }

    @Override
    public boolean undo() {
        return deviceClient.undo();
    }

    @Override
    public boolean toggleAb() {
        return deviceClient.toggleAb();
    }

    @Override
    public void close() {
        deviceClient.close();
    }

    private static boolean isTopologyActionKind(String kind) {
        return switch (kind) {
            case "set_topology", "insert_block", "add_block", "remove_block",
                    "move_block", "add_parallel_branch" -> true;
            default -> false;
        };
    }

    /** Collapses multi-line or control-character prompts into clean single-line text. */
    public static String sanitizePrompt(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s{2,}", " ").strip();
    }

    private record PendingWriteBundle(int effectId, List<PendingWriteOp> ops) {
    }

    private PendingWriteBundle toPendingWriteOps(Fm9Action action) {
        return switch (action.kind()) {
            case "set_param" -> {
                BlockSpec b = catalog.block(action.block()).orElse(null);
                if (b == null || action.value() == null) {
                    yield null;
                }
                int eid = b.effectIdForInstance(Math.max(1, action.instance())).orElse(-1);
                ParamSpec p = b.findParam(action.param()).orElse(null);
                if (eid < 0 || p == null) {
                    yield null;
                }
                boolean discrete = Fm9TaperLaws.isDiscreteWireOrdinal(p);
                int ord = discrete ? Fm9TaperLaws.displayToWire16(p, action.value()) : 0;
                String exp = Fm9TaperLaws.formatWire16(p, Fm9TaperLaws.displayToWire16(p, action.value()));
                yield new PendingWriteBundle(eid, List.of(
                        new PendingWriteOp(eid, p.pid(), p.name(), discrete, action.value(), ord, exp)));
            }

            case "set_enum" -> {
                BlockSpec b = catalog.block(action.block()).orElse(null);
                if (b == null) {
                    yield null;
                }
                int eid = b.effectIdForInstance(Math.max(1, action.instance())).orElse(-1);
                ParamSpec p = b.findParam(action.param()).orElse(null);
                if (eid < 0 || p == null) {
                    yield null;
                }
                int ord = p.resolveOptionOrdinal(action.option());
                if (ord < 0 && action.value() != null) {
                    ord = action.value().intValue();
                }
                if (ord < 0) {
                    yield null;
                }
                yield new PendingWriteBundle(eid, List.of(
                        new PendingWriteOp(eid, p.pid(), p.name(), true, ord, ord, p.optionAt(ord))));
            }

            case "set_type" -> {
                BlockSpec b = catalog.block(action.block()).orElse(null);
                if (b == null) {
                    yield null;
                }
                int eid = b.effectIdForInstance(Math.max(1, action.instance())).orElse(-1);
                TypeResolution res = catalog.resolveType(b.family(), action.typeName()).orElse(null);
                if (eid < 0 || res == null) {
                    yield null;
                }
                ParamSpec tp = b.paramByPid(res.typePid()).orElse(null);
                if (tp == null) {
                    yield null;
                }
                yield new PendingWriteBundle(eid, List.of(
                        new PendingWriteOp(eid, res.typePid(), tp.name(), true,
                                res.ordinal(), res.ordinal(), res.wireOptionName())));
            }

            case "set_cab" -> {
                BlockSpec cab = catalog.block("CAB").orElse(null);
                if (cab == null || action.value() == null) {
                    yield null;
                }
                int eid = cab.effectIdForInstance(Math.max(1, action.instance())).orElse(-1);
                int slot = Math.clamp(action.slot(), 1, 2);
                int bank = action.bank() == null ? 0 : action.bank();
                int ord = Math.clamp(action.value().intValue(), 0, 1023);
                ParamSpec bp = cab.findParam("CABINET_BANK" + slot).orElse(null);
                ParamSpec tp = cab.findParam("CABINET_TYPE" + slot).orElse(null);
                if (eid < 0 || bp == null || tp == null) {
                    yield null;
                }
                String title = catalog.cabName(bank, ord);
                String desc = title.isEmpty() ? ("Bank " + bank + " #" + ord) : title;
                yield new PendingWriteBundle(eid, List.of(
                        new PendingWriteOp(eid, bp.pid(), bp.name(), true, bank, bank, bp.optionAt(bank)),
                        new PendingWriteOp(eid, tp.pid(), tp.name(), true, ord, ord, desc)
                ));
            }

            default -> null;
        };
    }

    private int[] flushBlockBatch(
            int effectId,
            List<PendingWriteOp> batch,
            List<Fm9Action> sourceActions,
            List<String> details
    ) {
        List<WriteVerificationResult> results = deviceClient.executeAndVerifyBlockBatch(effectId, batch);
        int okCount = 0;
        int failCount = 0;
        // set_cab emits 2 ops for 1 user action; collapse consecutive ops pointing to the same Fm9Action
        for (int i = 0; i < results.size(); i++) {
            WriteVerificationResult r = results.get(i);
            Fm9Action act = sourceActions.get(i);
            if (i + 1 < results.size() && sourceActions.get(i + 1) == act) {
                WriteVerificationResult r2 = results.get(i + 1);
                i++;
                if (r.ok() && r2.ok()) {
                    okCount++;
                    details.add("✓ " + act.humanLine() + " [verified]");
                } else {
                    failCount++;
                    details.add("✗ " + (!r.ok() ? r.message() : r2.message()));
                }
                continue;
            }
            if (r.ok()) {
                okCount++;
                details.add("✓ " + act.humanLine() + " [readback=" + r.actualDescription() + "]");
            } else {
                failCount++;
                details.add("✗ " + r.message());
            }
        }
        return new int[] {okCount, failCount};
    }

    private static String sha256Short(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(Objects.hashCode(text));
        }
    }
}
