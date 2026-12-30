package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmCapabilities;
import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;
import com.javabot.cp.api.FakeChordPulseApi;
import com.javabot.eventlog.EventStore;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.HarmonicBridgeService;

class AiProgressionDrawerLogicTest {

    @TempDir
    Path tempDir;

    @Test
    void chatSharesHistoryWithBuildSectionsRepairsInvalidFirstJsonAndReplaysZeroLlmFromEventStore() throws Exception {
        List<ChatRequest> recordedRequests = new ArrayList<>();
        AtomicInteger buildAttempts = new AtomicInteger(0);

        LlmClient mockLlm = new LlmClient() {
            @Override
            public String provider() {
                return "mock";
            }

            @Override
            public String defaultModel() {
                return "mock-architect";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                recordedRequests.add(request);
                if (!request.jsonOnly) {
                    return new ChatResponse(
                            "Let's build an E Dorian -> Bb Major Type-II arc paired with groove, build, peak, and quiet!",
                            "end_turn", defaultModel(), 50, 40, null);
                }
                int attempt = buildAttempts.incrementAndGet();
                if (attempt == 1) {
                    // Intentionally invalid JSON (non-bar-aligned 3 beats + invalid chord symbol) to exercise RepairLoop
                    return new ChatResponse("""
                            {
                              "title": "Broken Draft",
                              "bpm": 106,
                              "sections": [
                                {
                                  "id": "s1",
                                  "label": "Broken",
                                  "key": "E",
                                  "mode": "dorian",
                                  "chords": [{"symbol": "Eweird99", "beats": 3}]
                                }
                              ]
                            }
                            """, "end_turn", defaultModel(), 80, 60, null);
                }
                // Repair attempt 1 returns valid 4-section arrangement
                return new ChatResponse(DemoJamArchitectLlm.demoArrangementJson(),
                        "end_turn", defaultModel(), 110, 260, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                ChatResponse r = complete(request);
                if (onText != null) {
                    onText.accept(r.text);
                }
                return r;
            }
        };

        StudioEventBus bus = new StudioEventBus(Runnable::run);
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        HarmonicBridgeService harmonic = new HarmonicBridgeService(
                cpApi, bus, Runnable::run, System::nanoTime, 0L, false, false, 120L, true, 0.70, true);
        LlmClientHandle handle = new LlmClientHandle(mockLlm);
        EventStore store = new EventStore(tempDir.resolve("jam-architect"));

        try {
            String liveContext = "LIVE STUDIO CONTEXT:\n- Active Prompt Ladder: \"Spafford: Ghostbusters\"\n- Current Studio Tempo: 106 BPM | Ghost Anchor: ON";
            JamArchitectSession session = new JamArchitectSession(handle, harmonic, () -> liveContext, store);

            // 1. Free-form Chat turn: jsonOnly=false, injects live studio context, ZERO ChordPulse side effects
            StringBuilder streamed = new StringBuilder();
            JamArchitectSession.ChatOutcome chat = session.sendChat(
                    "Let's brainstorm an E Dorian to Bb Major Type-II jam at 106 BPM", streamed::append);
            assertTrue(chat.ok());
            assertFalse(streamed.isEmpty());
            assertEquals(1, recordedRequests.size());
            assertFalse(recordedRequests.get(0).jsonOnly, "Chat turn must have jsonOnly=false");
            assertTrue(recordedRequests.get(0).system.contains("Spafford: Ghostbusters"));
            assertTrue(harmonic.arrangementSummaries().isEmpty(), "Chat mode must have ZERO side effects on ChordPulse");
            assertEquals(0, cpApi.calls().size(), "Chat mode must not call ChordPulse");

            // 2. Explicit Build Sections turn: jsonOnly=true, carries full prior chat history, repairs invalid attempt 1
            JamArchitectSession.BuildOutcome built = session.buildSections("", true);
            assertTrue(built.ok(), "RepairLoop should fix invalid attempt 1 on repair turn 1: " + built.problems());
            assertEquals(1, built.repairs(), "Should record exactly 1 repair turn");
            assertEquals(4, built.arrangement().sections().size());

            // Verify Build request 1 carried the prior Chat messages in shared history
            ChatRequest firstBuildReq = recordedRequests.get(1);
            assertTrue(firstBuildReq.jsonOnly, "Build Sections turn must have jsonOnly=true");
            assertTrue(firstBuildReq.messages.size() >= 3,
                    "Build turn must include prior Chat user+assistant messages plus compile prompt");
            assertTrue(firstBuildReq.messages.get(0).text.contains("E Dorian to Bb Major"));

            // Verify Repair request 2 carried concrete validation error feedback
            ChatRequest repairReq = recordedRequests.get(2);
            String repairPrompt = repairReq.messages.get(repairReq.messages.size() - 1).text;
            assertTrue(repairPrompt.contains("Eweird99") || repairPrompt.contains("multiple of 4"));

            // Verify sections actually loaded into HarmonicBridgeService + Ghost Anchor persisted
            harmonic.awaitIdle();
            assertEquals(4, harmonic.arrangementSummaries().size());
            assertEquals("Dark Groove", harmonic.arrangementSummaries().get(0).label());

            // 3. Reopen saved conversation from EventStore in a brand-new session & reload with ZERO LLM calls
            String convId = session.currentConversationId();
            assertNotNull(convId);
            assertEquals(1, store.list().size());

            int callsBeforeReplay = recordedRequests.size();
            JamArchitectSession replayedSession = new JamArchitectSession(handle, harmonic, () -> liveContext, store);
            JamArchitectSession.LoadedThread loaded = replayedSession.openThread(convId);
            assertNotNull(loaded.latestSpec());
            assertEquals(4, loaded.latestSpec().sections.size());

            JamArchitectSession.BuildOutcome reloaded = replayedSession.reloadLastArrangement(false);
            assertTrue(reloaded.ok());
            assertEquals(callsBeforeReplay, recordedRequests.size(),
                    "Reloading a saved thread's arrangement must make ZERO LLM calls");
        } finally {
            store.close();
            handle.close();
            harmonic.close();
            bus.close();
        }
    }

    @Test
    void demoJamArchitectLlmHandlesBothChatAndBuildModesOffline() throws Exception {
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        HarmonicBridgeService harmonic = new HarmonicBridgeService(
                new FakeChordPulseApi(), bus, Runnable::run, System::nanoTime, 0L, false, false);
        LlmClientHandle handle = new LlmClientHandle(new DemoJamArchitectLlm());
        try {
            JamArchitectSession session = new JamArchitectSession(
                    handle, harmonic, () -> "Active Prompt Ladder: \"Demo Ladder\"", null);
            assertTrue(session.sendChat("Suggest a Type-II jam", null).ok());
            JamArchitectSession.BuildOutcome out = session.buildSections("", true);
            assertTrue(out.ok());
            assertEquals(0, out.repairs());
            assertEquals(4, out.arrangement().sections().size());
        } finally {
            handle.close();
            harmonic.close();
            bus.close();
        }
    }
}
