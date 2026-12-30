package com.studio.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.javabot.ai.ChatMessage;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmClientHandle;
import com.javabot.ai.LlmInstance;
import com.javabot.ai.RepairLoop;
import com.javabot.ai.RepairResult;
import com.javabot.eventlog.ConversationMeta;
import com.javabot.eventlog.ConversationState;
import com.javabot.eventlog.Event;
import com.javabot.eventlog.EventStore;
import com.javabot.eventlog.EventTypes;
import com.javabot.cp.style.CpStyleCatalog;
import com.studio.harmonic.HarmonicBridgeService;
import com.studio.harmonic.JamArrangementCodec;
import com.studio.harmonic.JamArrangementSpec;
import com.studio.harmonic.JamSection;
import com.studio.harmonic.StudioHarmonicCoordinator;

/**
 * Pure headless session controller for the Two-Mode Conversational Jam Architect,
 * built directly on {@code javabot-core} plumbing:
 * <ul>
 *   <li>{@link LlmClientHandle} for zero-restart live provider/model swaps,</li>
 *   <li>{@link LlmInstance} sharing one {@code List<ChatMessage>} by reference across
 *       conversational {@code Chat} ({@code jsonOnly=false}) and structured
 *       {@code Build Sections} ({@code jsonOnly=true}),</li>
 *   <li>{@link RepairLoop} for up to 2 automated validation-repair turns over
 *       {@link JamArrangementCodec},</li>
 *   <li>{@link EventStore} for append-only JSONL thread persistence and zero-LLM
 *       arrangement replay.</li>
 * </ul>
 */
public final class JamArchitectSession {

    private static final Logger LOG = LoggerFactory.getLogger(JamArchitectSession.class);
    public static final String RESPONSE_TYPE_ARRANGEMENT = "JamArrangementSpec";
    public static final String KIND_JAM_ARCHITECT = "jam-architect";

    public record ChatOutcome(boolean ok, String reply, String error) {
        public static ChatOutcome success(String reply) {
            return new ChatOutcome(true, reply, "");
        }

        public static ChatOutcome failure(String error) {
            return new ChatOutcome(false, "", error == null ? "Unknown error" : error);
        }
    }

    public record BuildOutcome(
            boolean ok,
            JamArrangementCodec.CompiledArrangement arrangement,
            int repairs,
            List<String> problems
    ) {
        public static BuildOutcome success(JamArrangementCodec.CompiledArrangement arr, int repairs) {
            return new BuildOutcome(true, arr, repairs, List.of());
        }

        public static BuildOutcome failure(List<String> problems) {
            return new BuildOutcome(false, null, 0, problems == null ? List.of() : List.copyOf(problems));
        }
    }

    public record LoadedThread(
            String conversationId,
            String title,
            List<String> transcriptLines,
            JamArrangementSpec latestSpec
    ) {
    }

    private interface ArrangementTarget {
        CpStyleCatalog styleCatalog();
        int currentStyleId();
        void loadArrangement(String title, List<JamSection> sections, boolean autoPlay);
    }

    private final LlmClientHandle llmHandle;
    private final ArrangementTarget target;
    private final Supplier<String> studioContextSupplier;
    private final EventStore eventStore;

    private final List<ChatMessage> sharedHistory = new ArrayList<>();
    private String currentConversationId;
    private boolean titledFromUser;
    private JamArrangementSpec lastCompiledSpec;

    public JamArchitectSession(
            LlmClientHandle llmHandle,
            HarmonicBridgeService harmonicService,
            Supplier<String> studioContextSupplier,
            EventStore eventStore
    ) {
        Objects.requireNonNull(harmonicService, "harmonicService");
        this.llmHandle = Objects.requireNonNull(llmHandle, "llmHandle");
        this.target = new ArrangementTarget() {
            @Override
            public CpStyleCatalog styleCatalog() {
                return harmonicService.styleCatalog();
            }

            @Override
            public int currentStyleId() {
                return harmonicService.currentStyleId();
            }

            @Override
            public void loadArrangement(String title, List<JamSection> sections, boolean autoPlay) {
                harmonicService.loadArrangement(title, sections, autoPlay);
            }
        };
        this.studioContextSupplier = studioContextSupplier == null ? () -> "" : studioContextSupplier;
        this.eventStore = eventStore;
    }

    public JamArchitectSession(
            LlmClientHandle llmHandle,
            StudioHarmonicCoordinator coordinator,
            Supplier<String> studioContextSupplier,
            EventStore eventStore
    ) {
        Objects.requireNonNull(coordinator, "coordinator");
        this.llmHandle = Objects.requireNonNull(llmHandle, "llmHandle");
        this.target = new ArrangementTarget() {
            @Override
            public CpStyleCatalog styleCatalog() {
                return coordinator.styleCatalog();
            }

            @Override
            public int currentStyleId() {
                return coordinator.currentStyleId();
            }

            @Override
            public void loadArrangement(String title, List<JamSection> sections, boolean autoPlay) {
                coordinator.loadArrangement(title, sections, autoPlay);
            }
        };
        this.studioContextSupplier = studioContextSupplier == null ? () -> "" : studioContextSupplier;
        this.eventStore = eventStore;
    }

    public LlmClientHandle llmHandle() {
        return llmHandle;
    }

    public synchronized List<ChatMessage> historySnapshot() {
        return List.copyOf(sharedHistory);
    }

    public synchronized JamArrangementSpec lastCompiledSpec() {
        return lastCompiledSpec;
    }

    public synchronized String currentConversationId() {
        return currentConversationId;
    }

    /** Clears active history and starts a fresh thread (lazily persisted on first turn). */
    public synchronized void startNewThread() {
        sharedHistory.clear();
        currentConversationId = null;
        titledFromUser = false;
        lastCompiledSpec = null;
    }

    /** Lists saved Jam Architect threads most-recently-updated first. */
    public List<ConversationMeta> listSavedThreads() {
        if (eventStore == null) {
            return List.of();
        }
        try {
            return eventStore.list();
        } catch (IOException e) {
            LOG.warn("Failed to list Jam Architect threads", e);
            return List.of();
        }
    }

    /** Replays a saved {@link EventStore} conversation back into shared history. */
    public synchronized LoadedThread openThread(String conversationId) throws IOException {
        if (eventStore == null || conversationId == null || conversationId.isBlank()) {
            throw new IllegalStateException("EventStore unavailable");
        }
        ConversationState state = eventStore.loadConversation(conversationId);
        sharedHistory.clear();
        currentConversationId = conversationId;
        titledFromUser = true;
        lastCompiledSpec = null;

        List<String> lines = new ArrayList<>();
        for (ConversationState.Message m : state.contextMessages()) {
            String text = m.text();
            if (text == null) {
                continue;
            }
            if (m.isUser()) {
                sharedHistory.add(ChatMessage.user(text));
                lines.add("You: " + text);
            } else {
                sharedHistory.add(ChatMessage.assistant(text));
                if (RESPONSE_TYPE_ARRANGEMENT.equals(m.responseType())) {
                    try {
                        JamArrangementSpec spec = JamArrangementCodec.parse(text);
                        lastCompiledSpec = spec;
                        int count = spec.sections == null ? 0 : spec.sections.size();
                        lines.add("[Compiled " + count + " sections] " + spec.title + " (" + spec.bpm + " BPM)");
                    } catch (Exception e) {
                        lines.add("Architect: [Saved arrangement JSON could not be parsed]");
                    }
                } else {
                    lines.add("Architect: " + text);
                }
            }
        }
        String title = state.title == null ? "Untitled Jam" : state.title;
        return new LoadedThread(conversationId, title, List.copyOf(lines), lastCompiledSpec);
    }

    /**
     * Free-form conversational brainstorming turn ({@code jsonOnly = false}).
     * Makes ZERO side effects on ChordPulse or Hello A2A.
     */
    public synchronized ChatOutcome sendChat(String userText, Consumer<String> onStreamDelta) {
        String prompt = userText == null ? "" : userText.strip();
        if (prompt.isEmpty()) {
            return ChatOutcome.failure("Enter a message to chat.");
        }
        if (!llmHandle.available()) {
            return ChatOutcome.failure("No LLM configured. Click Settings to choose a provider.");
        }
        try {
            String sys = chatSystemPrompt(studioContextSupplier.get());
            LlmInstance inst = new LlmInstance(llmHandle, sys, sharedHistory, null, 4096, false);
            ChatResponse resp = inst.sendMessage(prompt, onStreamDelta);
            persistTurn(prompt, resp.text, null, true, resp.model, resp.inputTokens, resp.outputTokens, 0, null);
            return ChatOutcome.success(resp.text);
        } catch (Exception e) {
            return ChatOutcome.failure(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    /**
     * Explicit structured compilation turn ({@code jsonOnly = true}) over the entire
     * accumulated {@link #sharedHistory} using {@code javabot-core}'s {@link RepairLoop}.
     */
    public synchronized BuildOutcome buildSections(String optionalGuidance, boolean autoPlay) {
        if (!llmHandle.available()) {
            return BuildOutcome.failure(List.of("No LLM configured. Click Settings to choose a provider."));
        }
        String trimmed = optionalGuidance == null ? "" : optionalGuidance.strip();
        if (trimmed.isEmpty() && sharedHistory.isEmpty()) {
            return BuildOutcome.failure(List.of(
                    "Describe a jam arc first (or chat to brainstorm), then click Build Sections."));
        }

        String compilePrompt = trimmed.isEmpty()
                ? "Compile the multi-section jam arc we just discussed into a single validated "
                        + "JamArrangementSpec JSON object matching the JSON Schema."
                : trimmed + "\n\nCompile this into a single validated JamArrangementSpec JSON object "
                        + "matching the JSON Schema.";

        String sys = JamArrangementCodec.compilationSystemPrompt(studioContextSupplier.get());
        LlmInstance buildInst = new LlmInstance(llmHandle, sys, sharedHistory, null, 16_000, true);
        RepairLoop repairLoop = new RepairLoop(2, RepairLoop.DEFAULT_REPAIR_TEMPLATE);

        try {
            RepairResult<JamArrangementSpec> res = repairLoop.run(
                    buildInst,
                    compilePrompt,
                    JamArrangementCodec::parse,
                    spec -> JamArrangementCodec.validate(spec, target.styleCatalog())
            );

            if (!res.success || res.artifact == null) {
                List<String> errs = res.attempts.isEmpty()
                        ? List.of("No response from model")
                        : res.attempts.get(res.attempts.size() - 1).problems;
                return BuildOutcome.failure(errs);
            }

            JamArrangementSpec spec = res.artifact;
            int fallbackStyle = target.currentStyleId();
            JamArrangementCodec.CompiledArrangement compiled =
                    JamArrangementCodec.compile(spec, fallbackStyle, target.styleCatalog());
            target.loadArrangement(compiled.title(), compiled.sections(), autoPlay);
            this.lastCompiledSpec = spec;

            String canonicalJson = JamArrangementCodec.toJson(spec);
            persistTurn(
                    compilePrompt,
                    canonicalJson,
                    RESPONSE_TYPE_ARRANGEMENT,
                    false,
                    llmHandle.defaultModel(),
                    res.totalInputTokens,
                    res.totalOutputTokens,
                    res.repairs(),
                    compiled.title()
            );
            return BuildOutcome.success(compiled, res.repairs());
        } catch (Exception e) {
            return BuildOutcome.failure(List.of(
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    /** Recompiles and reloads the last compiled arrangement in this thread with zero LLM calls. */
    public synchronized BuildOutcome reloadLastArrangement(boolean autoPlay) {
        if (lastCompiledSpec == null) {
            return BuildOutcome.failure(List.of("No compiled arrangement in this thread yet."));
        }
        try {
            JamArrangementCodec.CompiledArrangement compiled = JamArrangementCodec.compile(
                    lastCompiledSpec, target.currentStyleId(), target.styleCatalog());
            target.loadArrangement(compiled.title(), compiled.sections(), autoPlay);
            return BuildOutcome.success(compiled, 0);
        } catch (Exception e) {
            return BuildOutcome.failure(List.of(e.getMessage()));
        }
    }

    /** Conversational brainstorm system prompt with live MRT3 / ChordPulse studio context. */
    public static String chatSystemPrompt(String liveStudioContext) {
        String ctx = (liveStudioContext == null || liveStudioContext.isBlank())
                ? ""
                : "\n\n" + liveStudioContext.strip();
        return """
                You are the Jam Architect inside Personal Guitar Practice Studio (v2), a live
                improvisation partner helping a guitarist brainstorm multi-section jam-band arcs.

                CHAT MODE RULES:
                - Respond in concise, practical musical prose (DO NOT output raw JSON in Chat mode).
                - Help plan keys, modes, chord progressions, modulations (like Type-II modal shifts),
                  bar counts, tempos, and which rungs of the active MRT3 Accomp-Only ladder fit each section.
                - Remind yourself that ChordPulse acts as a clean Chords-Only Ghost Anchor (drums/bass muted)
                  while MRT3 improvises live drums, bass, and keys.
                - When the user is happy with the plan, they will press Build Sections (Cmd+Enter) to
                  compile the conversation into runnable ChordPulse sections.
                """ + ctx;
    }

    private void persistTurn(
            String userText,
            String assistantText,
            String responseType,
            boolean showInChat,
            String model,
            long inTokens,
            long outTokens,
            int repairs,
            String forcedTitle
    ) {
        if (eventStore == null) {
            return;
        }
        try {
            if (currentConversationId == null) {
                String initialTitle = forcedTitle != null && !forcedTitle.isBlank()
                        ? forcedTitle
                        : summarizeTitle(userText);
                currentConversationId = eventStore.createConversation(initialTitle);
                eventStore.append(currentConversationId, Event.of(
                        EventTypes.KIND_CHANGED, Map.of("kind", KIND_JAM_ARCHITECT)));
                titledFromUser = true;
            } else if (forcedTitle != null && !forcedTitle.isBlank()) {
                eventStore.append(currentConversationId, Event.of(
                        EventTypes.TITLE_CHANGED, Map.of("title", forcedTitle)));
                titledFromUser = true;
            } else if (!titledFromUser) {
                eventStore.append(currentConversationId, Event.of(
                        EventTypes.TITLE_CHANGED, Map.of("title", summarizeTitle(userText))));
                titledFromUser = true;
            }

            Map<String, Object> userPayload = new LinkedHashMap<>();
            userPayload.put("text", userText);
            eventStore.append(currentConversationId, Event.of(EventTypes.USER_MESSAGE, userPayload));

            Map<String, Object> asstPayload = new LinkedHashMap<>();
            asstPayload.put("text", assistantText == null ? "" : assistantText);
            asstPayload.put("chat", showInChat);
            if (model != null) {
                asstPayload.put("model", model);
            }
            if (responseType != null) {
                asstPayload.put("schemaType", responseType);
                asstPayload.put("responseType", responseType);
            }
            if (inTokens >= 0) {
                asstPayload.put("inTokens", inTokens);
            }
            if (outTokens >= 0) {
                asstPayload.put("outTokens", outTokens);
            }
            if (repairs > 0) {
                asstPayload.put("repairs", repairs);
            }
            eventStore.append(currentConversationId, Event.of(EventTypes.ASSISTANT_MESSAGE, asstPayload));
        } catch (IOException e) {
            LOG.warn("Failed to append Jam Architect turn to EventStore", e);
        }
    }

    private static String summarizeTitle(String text) {
        if (text == null || text.isBlank()) {
            return "Untitled Jam";
        }
        String singleLine = text.replaceAll("\\s+", " ").strip();
        return singleLine.length() <= 42 ? singleLine : singleLine.substring(0, 39) + "...";
    }
}
