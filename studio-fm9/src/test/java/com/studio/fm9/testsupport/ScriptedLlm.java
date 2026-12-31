package com.studio.fm9.testsupport;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmCapabilities;
import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;

/**
 * A stand-in planner model for tests: answers each turn with the next queued JSON plan and repeats
 * the last one once the queue runs out.
 */
public final class ScriptedLlm implements LlmClient {

    private final Deque<String> replies = new ArrayDeque<>();
    private final AtomicInteger turns = new AtomicInteger();
    private String last = "{\"summary\":\"\",\"actions\":[]}";

    public ScriptedLlm(String... jsonReplies) {
        for (String r : jsonReplies) {
            replies.add(r);
        }
    }

    /** A handle the engine accepts, backed by a model that returns {@code jsonReplies} in order. */
    public static LlmClientHandle handle(String... jsonReplies) {
        return new LlmClientHandle(new ScriptedLlm(jsonReplies));
    }

    public synchronized ScriptedLlm thenReply(String json) {
        replies.add(json);
        return this;
    }

    public int turns() {
        return turns.get();
    }

    @Override
    public String provider() {
        return "test-scripted";
    }

    @Override
    public String defaultModel() {
        return "scripted-plan";
    }

    @Override
    public LlmCapabilities capabilities() {
        return LlmCapabilities.PERMISSIVE;
    }

    @Override
    public synchronized ChatResponse complete(ChatRequest request) {
        turns.incrementAndGet();
        if (!replies.isEmpty()) {
            last = replies.poll();
        }
        return new ChatResponse(last, "end_turn", defaultModel(), 200, 150, null);
    }

    @Override
    public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
        return complete(request);
    }
}
