package com.studio.fm9;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.DelegatingLlmClient;
import com.javabot.ai.LlmClient;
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
import com.studio.fm9.Fm9Models.Fm9PlanBaseline;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RawEditBufferSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.TopologyApplyResult;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.BlockDiff;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.DiffKind;
import com.studio.fm9.planner.Fm9ContextBuilder;
import com.studio.fm9.planner.Fm9PlanCodec;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sysex.CoreMidiFm9Transport;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9DeviceClient.PendingWriteOp;
import com.studio.fm9.sysex.Fm9DiagnosticLog;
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
    private volatile boolean headphonesMode = false;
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
    public String llmDisplayLabel() {
        if (!llmHandle.available()) {
            return "";
        }
        String provider = llmHandle.provider();
        String model = llmHandle.defaultModel();
        if (model == null || model.isBlank() || "—".equals(model)) {
            return provider == null ? "" : provider;
        }
        return (provider == null || provider.isBlank()) ? model : (provider + " · " + model);
    }

    @Override
    public boolean isHeadphonesMode() {
        return headphonesMode;
    }

    @Override
    public void setHeadphonesMode(boolean enabled) {
        this.headphonesMode = enabled;
    }

    @Override
    public Fm9RigState fetchState() {
        return toRigState(deviceClient.readFullRigSnapshot());
    }

    /** One hardware read; the summary state is derived from the same snapshot it is returned with. */
    @Override
    public RigRead fetchRig() {
        FullRigSnapshot snap = deviceClient.readFullRigSnapshot();
        return new RigRead(toRigState(snap), snap);
    }

    private static Fm9RigState toRigState(FullRigSnapshot snap) {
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
        return chat(messages, null);
    }

    @Override
    public Fm9ChatReply chat(List<ChatMessage> messages, Consumer<Fm9StreamEvent> streamListener) {
        if (!llmHandle.available()) {
            return new Fm9ChatReply(false, "", "", NO_LLM_GUIDANCE);
        }
        if (messages == null || messages.isEmpty()) {
            return new Fm9ChatReply(false, "", "", "Enter a tone question first.");
        }
        try {
            emitStream(streamListener, new Fm9StreamEvent.Stage("Reading FM9 rig context…"));
            FullRigSnapshot rig = deviceClient.readCachedOrFreshRigSnapshot();
            if (Thread.currentThread().isInterrupted()) {
                return new Fm9ChatReply(false, "", "", "Chat cancelled.");
            }
            String latest = sanitizePrompt(messages.get(messages.size() - 1).content());
            String sys = contextBuilder.buildChatSystemPrompt(rig, latest, headphonesMode);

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
            emitStream(streamListener, new Fm9StreamEvent.AttemptStarted(1, 1, 1, llmDisplayLabel()));
            boolean useStream = streamListener != null && llmHandle.capabilities().streaming();
            ChatResponse resp = useStream
                    ? llmHandle.stream(req, chunk -> emitStream(streamListener, new Fm9StreamEvent.RawToken(chunk)))
                    : llmHandle.complete(req);
            if (Thread.currentThread().isInterrupted()) {
                return new Fm9ChatReply(false, "", "", "Chat cancelled.");
            }
            return new Fm9ChatReply(true, resp.text == null ? "" : resp.text.strip(), "", "");
        } catch (Exception e) {
            if (isInterruptedFailure(e)) {
                Thread.currentThread().interrupt();
                return new Fm9ChatReply(false, "", "", "Chat cancelled.");
            }
            LOG.warn("FM9 chat turn failed: {}", e.getMessage());
            return new Fm9ChatReply(false, "", "",
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    @Override
    public Fm9PlanProposal plan(String prompt, boolean wholeRig) {
        return plan(prompt, wholeRig, null);
    }

    @Override
    public Fm9PlanProposal plan(String prompt, boolean wholeRig, Consumer<Fm9StreamEvent> streamListener) {
        String cleanPrompt = sanitizePrompt(prompt);
        if (cleanPrompt.isEmpty()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    "Enter a tone prompt first.");
        }
        if (!llmHandle.available()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    NO_LLM_GUIDANCE);
        }

        emitStream(streamListener, new Fm9StreamEvent.Stage("Reading live FM9 6×14 rig…"));
        FullRigSnapshot rig = deviceClient.readFullRigSnapshot();
        if (Thread.currentThread().isInterrupted()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    "Plan cancelled.");
        }
        if (!rig.connected()) {
            return new Fm9PlanProposal(false, "", "", wholeRig, null, List.of(), List.of(), "[]",
                    "FM9 USB-MIDI is unplugged (" + rig.errorMessage() + "). Connect your FM9 and retry.");
        }

        try {
            boolean hpMode = this.headphonesMode;
            Fm9DiagnosticLog.info("FM9-PLAN", "Planning (" + (wholeRig ? "Whole Rig" : "Surgical")
                    + (hpMode ? " · Headphones" : "")
                    + ") on preset " + rig.presetLabel() + " \"" + rig.presetName()
                    + "\" Scene " + rig.activeScene() + ": " + cleanPrompt);
            emitStream(streamListener, new Fm9StreamEvent.Stage(
                    "Building FW 13.00 context (" + rig.blocks().size() + " blocks on grid"
                            + (hpMode ? " · Headphones" : "") + ")…"));

            int maxRepairs = wholeRig ? 3 : 2;
            int maxAttempts = maxRepairs + 1;
            int planMaxTokens = resolvePlanMaxTokens();
            String modelLabel = llmDisplayLabel();
            boolean useStream = streamListener != null && llmHandle.capabilities().streaming();
            Consumer<String> onToken = useStream
                    ? chunk -> emitStream(streamListener, new Fm9StreamEvent.RawToken(chunk))
                    : null;

            List<com.javabot.ai.ChatMessage> history = new ArrayList<>();
            String pass1Sys = contextBuilder.buildPlanSystemPrompt(rig, cleanPrompt, wholeRig, List.of(), hpMode);
            RepairLoop repairLoop = new RepairLoop(maxRepairs, RepairLoop.DEFAULT_REPAIR_TEMPLATE);

            RepairResult<ParsedPlanSpec> result = runObservedRepairPass(
                    1, maxAttempts, modelLabel, planMaxTokens, pass1Sys, history,
                    cleanPrompt, rig, true, repairLoop, onToken, streamListener);
            logRepairAttempts("pass1", result);

            // Optional Tier-2 inspect_requests bounce (ADR-4.3)
            if (result.success && result.artifact != null
                    && !result.artifact.inspectRequests().isEmpty()
                    && result.artifact.actions().isEmpty()) {
                String requestedSummary = result.artifact.inspectRequests().stream()
                        .map(ir -> ir.subtype().isBlank() ? ir.block() : (ir.block() + " (" + ir.subtype() + ")"))
                        .reduce((a, b) -> a + ", " + b)
                        .orElse("requested blocks");
                Fm9DiagnosticLog.info("FM9-PLAN", "Running Tier-2 inspect bounce for "
                        + result.artifact.inspectRequests().size() + " request(s)");
                emitStream(streamListener, new Fm9StreamEvent.Stage(
                        "Inspecting off-grid schema: " + requestedSummary + " — starting Pass 2…"));
                String pass2Sys = contextBuilder.buildPlanSystemPrompt(
                        rig, cleanPrompt, wholeRig, result.artifact.inspectRequests(), hpMode);
                result = runObservedRepairPass(
                        2, maxAttempts, modelLabel, planMaxTokens, pass2Sys, new ArrayList<>(),
                        cleanPrompt, rig, false, repairLoop, onToken, streamListener);
                logRepairAttempts("pass2", result);
            }

            if (Thread.currentThread().isInterrupted()) {
                return new Fm9PlanProposal(false, "", "", wholeRig, rig.presetNumber(), List.of(), List.of(), "[]",
                        "Plan cancelled.");
            }

            if (!result.success || result.artifact == null) {
                List<String> lastProblems = result.attempts.isEmpty()
                        ? List.of("Model returned no plan")
                        : result.attempts.get(result.attempts.size() - 1).problems;
                String errMsg = String.join(" | ", lastProblems);
                Fm9DiagnosticLog.warn("FM9-PLAN", "Plan rejected after " + result.attempts.size()
                        + " attempt(s): " + errMsg);
                return new Fm9PlanProposal(
                        false, "", "", wholeRig, rig.presetNumber(), List.of(), List.of(), "[]",
                        errMsg);
            }

            emitStream(streamListener, new Fm9StreamEvent.Stage("Finalizing 6×14 layout & diff overlay…"));
            ParsedPlanSpec spec = result.artifact;
            ValidatedPlan validated = Fm9PlanValidator.validate(spec, rig, catalog);
            if (!validated.ok()) {
                String errMsg = String.join(" | ", validated.blockingErrors());
                Fm9DiagnosticLog.warn("FM9-PLAN", "Final validation failed: " + errMsg);
                return new Fm9PlanProposal(
                        false, spec.summary(), "", wholeRig, rig.presetNumber(),
                        validated.actions(), validated.inheritedBlocks(), spec.rawActionsJson(),
                        errMsg);
            }

            String summary = spec.summary().isBlank()
                    ? ("Validated " + validated.actions().size() + " FM9 edit-buffer change(s) on "
                            + rig.presetLabel() + " " + rig.presetName())
                    : spec.summary();
            Fm9DiagnosticLog.info("FM9-PLAN", "Plan ready (" + validated.actions().size() + " action(s)"
                    + (validated.gridDiff() != null && validated.gridDiff().hasStructuralChanges()
                            ? ", topo=" + validated.gridDiff().humanSummary() : "")
                    + ", cpu=" + String.format(java.util.Locale.ROOT, "%.1f%%", validated.estimatedCpuPct()) + ")");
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
                    validated.estimatedCpuPct(),
                    Fm9PlanBaseline.capture(rig, catalog, effectIdsWrittenBy(validated.actions()))
            );
        } catch (Exception e) {
            if (isInterruptedFailure(e)) {
                Thread.currentThread().interrupt();
                return new Fm9PlanProposal(
                        false, "", "", wholeRig, rig.presetNumber(), List.of(), List.of(), "[]",
                        "Plan cancelled.");
            }
            LOG.warn("FM9 plan generation failed: {}", e.getMessage());
            return new Fm9PlanProposal(
                    false, "", "", wholeRig, rig.presetNumber(), List.of(), List.of(), "[]",
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    private RepairResult<ParsedPlanSpec> runObservedRepairPass(
            int pass,
            int maxAttempts,
            String modelLabel,
            int planMaxTokens,
            String systemPrompt,
            List<com.javabot.ai.ChatMessage> history,
            String cleanPrompt,
            FullRigSnapshot rig,
            boolean allowInspectRequests,
            RepairLoop repairLoop,
            Consumer<String> onToken,
            Consumer<Fm9StreamEvent> streamListener
    ) {
        AtomicInteger attemptCounter = new AtomicInteger(0);
        LlmClient observedClient = new ObservingLlmClient(llmHandle, pass, maxAttempts, modelLabel,
                attemptCounter, streamListener);
        LlmInstance inst = new LlmInstance(observedClient, systemPrompt, history, null, planMaxTokens, true);
        return repairLoop.run(
                inst,
                cleanPrompt,
                raw -> {
                    emitStream(streamListener, new Fm9StreamEvent.Stage(
                            "Validating 6×14 topology & FW 13.00 subtype rules…"));
                    try {
                        return Fm9PlanCodec.parse(raw);
                    } catch (Exception parseEx) {
                        String msg = parseEx.getMessage() != null
                                ? parseEx.getMessage()
                                : parseEx.getClass().getSimpleName();
                        emitStream(streamListener, new Fm9StreamEvent.AttemptRejected(
                                pass, Math.max(1, attemptCounter.get()),
                                List.of("JSON parse error: " + msg)));
                        throw parseEx;
                    }
                },
                spec -> {
                    List<String> problems = Fm9PlanValidator.validateForRepair(
                            spec, rig, catalog, allowInspectRequests);
                    if (!problems.isEmpty()) {
                        emitStream(streamListener, new Fm9StreamEvent.AttemptRejected(
                                pass, Math.max(1, attemptCounter.get()), problems));
                    }
                    return problems;
                },
                onToken
        );
    }

    private int resolvePlanMaxTokens() {
        int cap = llmHandle.capabilities().maxOutputTokens();
        if (cap > 0) {
            return Math.min(16_384, Math.max(4096, cap));
        }
        return 16_384;
    }

    private static void emitStream(Consumer<Fm9StreamEvent> listener, Fm9StreamEvent event) {
        if (listener == null || event == null) {
            return;
        }
        try {
            listener.accept(event);
        } catch (RuntimeException ignored) {
            // Listener failures must never abort planning or streaming.
        }
    }

    private static boolean isInterruptedFailure(Throwable t) {
        if (Thread.currentThread().isInterrupted()) {
            return true;
        }
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof InterruptedException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null && msg.toLowerCase(java.util.Locale.ROOT).contains("interrupted")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Per-pass {@link DelegatingLlmClient} observer that emits exact attempt boundaries and
     * {@code MAX_TOKENS} truncation notices (where {@link RepairLoop} skips calling the parser).
     */
    private static final class ObservingLlmClient extends DelegatingLlmClient {
        private final int pass;
        private final int maxAttempts;
        private final String modelLabel;
        private final AtomicInteger attemptCounter;
        private final Consumer<Fm9StreamEvent> streamListener;

        private ObservingLlmClient(
                LlmClient delegate,
                int pass,
                int maxAttempts,
                String modelLabel,
                AtomicInteger attemptCounter,
                Consumer<Fm9StreamEvent> streamListener
        ) {
            super(delegate);
            this.pass = pass;
            this.maxAttempts = maxAttempts;
            this.modelLabel = modelLabel;
            this.attemptCounter = attemptCounter;
            this.streamListener = streamListener;
        }

        @Override
        public ChatResponse complete(ChatRequest request) {
            int attempt = attemptCounter.incrementAndGet();
            emitStream(streamListener, new Fm9StreamEvent.AttemptStarted(pass, attempt, maxAttempts, modelLabel));
            ChatResponse resp = super.complete(request);
            reportTruncation(attempt, resp);
            return resp;
        }

        @Override
        public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
            int attempt = attemptCounter.incrementAndGet();
            emitStream(streamListener, new Fm9StreamEvent.AttemptStarted(pass, attempt, maxAttempts, modelLabel));
            ChatResponse resp = super.stream(request, onText);
            reportTruncation(attempt, resp);
            return resp;
        }

        private void reportTruncation(int attempt, ChatResponse resp) {
            if (resp != null && resp.truncated()) {
                emitStream(streamListener, new Fm9StreamEvent.AttemptRejected(
                        pass, attempt,
                        List.of("Response reached token limit (" + resp.stopReason + ") — retrying more concisely")));
            }
        }
    }

    @Override
    public Fm9ApplyReport applyPlan(Fm9PlanProposal proposal) {
        return applyPlan(proposal, false);
    }

    @Override
    public Fm9ApplyReport applyPlan(Fm9PlanProposal proposal, boolean preserveExistingUndo) {
        if (proposal == null || !proposal.ok() || proposal.actions().isEmpty()) {
            return Fm9ApplyReport.refused(0, "No confirmed FM9 actions to apply.");
        }
        if (proposal.hasBlockingErrors()) {
            return Fm9ApplyReport.refused(proposal.actions().size(),
                    "Refused apply: proposal has blocking validation errors.");
        }

        FullRigSnapshot preRig = deviceClient.readFullRigSnapshot();
        if (!preRig.connected()) {
            String why = deviceClient.isConnected() && !preRig.errorMessage().isBlank()
                    ? preRig.errorMessage()
                    : "FM9 disconnected";
            return Fm9ApplyReport.refused(proposal.actions().size(), why + " — nothing transmitted.");
        }
        if (proposal.expectedPreset() != null
                && preRig.presetNumber() >= 0
                && proposal.expectedPreset() != preRig.presetNumber()) {
            return Fm9ApplyReport.refused(
                    proposal.actions().size(),
                    "Preset changed on FM9 (expected #" + proposal.expectedPreset()
                            + ", now #" + preRig.presetNumber() + "). Re-plan before applying.");
        }

        // Human-in-command: the plan was reviewed as a diff against the rig it was staged on. If the rig
        // has moved since (manual grid edit, scene or channel switch, Undo, profile load), applying the
        // plan-time target would silently revert that change, so refuse and ask for a fresh plan.
        Optional<String> drift = proposal.driftAgainst(preRig, catalog);
        if (drift.isPresent()) {
            return Fm9ApplyReport.refused(
                    proposal.actions().size(),
                    "Rig changed since this plan was staged: " + drift.get()
                            + ". Nothing was sent. Re-plan to review the change against the current rig.");
        }

        // Arm lossless raw-wire16 Undo & Slot-A snapshot if plan mutates edit-buffer blocks. The Undo
        // point is taken from the same read the guards above just passed; without it nothing is sent.
        // When preserveExistingUndo is true and Undo is already armed, keep the existing Undo point
        // intact while holding a local rollback snapshot in case topology apply fails.
        boolean mutatesBlocks = proposal.actions().stream()
                .anyMatch(a -> !("set_tempo".equals(a.kind()) || "set_scene".equals(a.kind())));
        Optional<RawEditBufferSnapshot> undoPoint;
        if (!mutatesBlocks) {
            undoPoint = Optional.empty();
        } else if (preserveExistingUndo && deviceClient.snapshotStatus().undoAvailable()) {
            undoPoint = deviceClient.snapshotForLocalRollback(proposal.summary(), preRig);
        } else {
            undoPoint = deviceClient.armPreApplyUndoSnapshot(proposal.summary(), preRig);
        }
        if (mutatesBlocks && undoPoint.isEmpty()) {
            return Fm9ApplyReport.refused(
                    proposal.actions().size(),
                    "Could not capture an Undo point for the current rig — nothing transmitted.");
        }

        int applied = 0;
        int failed = 0;
        List<String> details = new ArrayList<>();
        Fm9DiagnosticLog.info("FM9-APPLY", "Applying plan (" + proposal.actions().size() + " action(s), hasTopo="
                + proposal.hasTopologyChanges() + ") on preset " + preRig.presetLabel());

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
                for (String td : topoRes.details()) {
                    if (td.startsWith("Residual mismatch:") || td.startsWith("✗")) {
                        details.add("    " + td);
                    }
                }
                deviceClient.invalidateCache();
                // A grid that is only partly rewired can have its signal path cut. Nothing else of the plan
                // is sent, and the rig is put back as it was rather than left like that.
                boolean putBack = undoPoint.isPresent() && deviceClient.restoreSnapshot(undoPoint.get());
                Fm9DiagnosticLog.warn("FM9-APPLY", "Topology apply failed (" + topoRes.summary()
                        + "); rollback putBack=" + putBack);
                deviceClient.invalidateCache();
                if (putBack) {
                    details.add("↺ The grid was put back as it was before this plan.");
                    return new Fm9ApplyReport(false, applied, failed,
                            "Topology update failed verification — the rig was returned to how it was before "
                                    + "the plan, and no parameters were written.", details);
                }
                details.add("⚠ The grid could not be put back automatically and may be partly updated. "
                        + "Undo is armed with the rig as it was before this plan.");
                return new Fm9ApplyReport(false, applied, failed,
                        "Topology update failed verification — the grid may be partly updated; no parameters "
                                + "were written. Press Undo to return to the previous rig.", details);
            }
        }

        int pendingBatchEffectId = -1;
        int stalledReads = 0;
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
                    stalledReads += counts[2];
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
                stalledReads += counts[2];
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
            stalledReads += counts[2];
        }

        deviceClient.invalidateCache();

        // Post-apply hardware DSP CPU overload / SysEx-starvation auto-rollback guard:
        // If this plan ADDED block(s) and either (a) 0x1F parameter reads actually timed out / came back
        // empty (classic FM9 CPU LIMIT stall) or (b) live 0x01 0x37 hardware CPU exceeds catalog ceiling + 1%,
        // immediately clear the added cell(s) and restore the pre-apply snapshot so audio & MIDI stay clean!
        List<GridCoord> addedCoords = collectAddedBlockCoords(proposal);
        if (appliedUnifiedTopology && !addedCoords.isEmpty() && undoPoint.isPresent()) {
            boolean stalledAfterAdd = stalledReads > 0;
            Optional<Double> postHwCpu = deviceClient.readHardwareCpuPct();
            double overloadPct = catalog.cpuCeilingPct() + 1.0;
            boolean hwOverloaded = postHwCpu.isPresent() && postHwCpu.get() >= overloadPct;
            if (stalledAfterAdd || hwOverloaded) {
                String cause = hwOverloaded
                        ? String.format(java.util.Locale.ROOT,
                                "FM9 live hardware CPU reached %.1f%% (CPU LIMIT danger zone >= %.0f%%)",
                                postHwCpu.get(), overloadPct)
                        : "FM9 stopped answering 0x1F parameter reads immediately after adding block(s) (likely CPU LIMIT)";
                Fm9DiagnosticLog.warn("FM9-APPLY", cause + " — rolling back added block(s) automatically");
                deviceClient.emergencyClearCells(addedCoords);
                boolean putBack = deviceClient.restoreSnapshot(undoPoint.get());
                deviceClient.invalidateCache();
                if (putBack) {
                    details.add("↺ Auto-rolled back: " + cause);
                    return new Fm9ApplyReport(false, 0, Math.max(1, failed),
                            "⚠ " + cause + " — automatically rolled back to protect FM9 audio & MIDI. "
                                    + "Free an unused block or switch to a lighter preset first.", details);
                }
                details.add("⚠ " + cause + " — automatic rollback could not confirm restore. "
                        + "Switch presets on the FM9 or press Undo to clear the overloaded edit buffer.");
                return new Fm9ApplyReport(false, 0, Math.max(1, failed),
                        "⚠ " + cause + " — switch presets on your FM9 or press Undo to recover.", details);
            }
        }

        boolean allOk = failed == 0 && applied > 0;
        String summary = allOk
                ? ("Verified " + applied + "/" + applied + " change(s) on FM9 edit buffer.")
                : ("Applied " + applied + ", failed " + failed + " verification(s) on FM9.");
        if (allOk) {
            Fm9DiagnosticLog.info("FM9-APPLY", summary);
        } else {
            Fm9DiagnosticLog.warn("FM9-APPLY", summary);
        }
        return new Fm9ApplyReport(allOk, applied, failed, summary, details);
    }

    private static List<GridCoord> collectAddedBlockCoords(Fm9PlanProposal proposal) {
        if (proposal == null || proposal.gridDiff() == null || proposal.gridDiff().blocks() == null) {
            return List.of();
        }
        List<GridCoord> out = new ArrayList<>();
        for (BlockDiff bd : proposal.gridDiff().blocks()) {
            if (bd.kind() == DiffKind.ADDED && bd.to() != null) {
                out.add(bd.to());
            }
        }
        return out;
    }

    private static void logRepairAttempts(String phase, RepairResult<ParsedPlanSpec> result) {
        if (result == null || result.attempts == null) {
            return;
        }
        for (int i = 0; i < result.attempts.size(); i++) {
            var att = result.attempts.get(i);
            if (att.problems != null && !att.problems.isEmpty()) {
                Fm9DiagnosticLog.info("FM9-PLAN", phase + " attempt #" + (i + 1) + " rejected ("
                        + att.problems.size() + " issue(s)): " + String.join(" | ", att.problems));
            }
        }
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

    /** Effect IDs of the blocks a plan's actions address (parameter, type, channel, bypass and cab writes). */
    private Set<Integer> effectIdsWrittenBy(List<Fm9Action> actions) {
        Set<Integer> out = new LinkedHashSet<>();
        for (Fm9Action a : actions) {
            if (a.block().isBlank()) {
                continue;
            }
            catalog.block(a.block()).ifPresent(b -> {
                int eid = b.effectIdForInstance(Math.max(1, a.instance())).orElse(-1);
                if (eid > 0) {
                    out.add(eid);
                }
            });
        }
        return out;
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
                int wireOrd = Fm9TaperLaws.enumOptionIndexToWire16(p, ord);
                yield new PendingWriteBundle(eid, List.of(
                        new PendingWriteOp(eid, p.pid(), p.name(), true, ord, wireOrd, p.optionAt(ord))));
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
        int stallCount = 0;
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
                    if (isEmpty0x1fStall(r) || isEmpty0x1fStall(r2)) {
                        stallCount++;
                    }
                    details.add("✗ " + (!r.ok() ? r.message() : r2.message()));
                }
                continue;
            }
            if (r.ok()) {
                okCount++;
                details.add("✓ " + act.humanLine() + " [readback=" + r.actualDescription() + "]");
            } else {
                failCount++;
                if (isEmpty0x1fStall(r)) {
                    stallCount++;
                }
                details.add("✗ " + r.message());
            }
        }
        return new int[] {okCount, failCount, stallCount};
    }

    private static boolean isEmpty0x1fStall(WriteVerificationResult r) {
        return r != null && !r.ok() && "Empty 0x1F readback".equals(r.actualDescription());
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
