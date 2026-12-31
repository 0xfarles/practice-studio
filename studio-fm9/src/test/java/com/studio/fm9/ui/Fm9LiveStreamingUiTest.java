package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmCapabilities;
import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;
import com.javabot.ai.LlmException;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9LiveStreamingUiTest {

    @Test
    void planStreamsLiveRationaleAndRepairsThenAutoFlipsToReviewWithTracePeek() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        CountDownLatch attempt2MidStream = new CountDownLatch(1);
        CountDownLatch releaseAttempt2 = new CountDownLatch(1);
        AtomicInteger callCount = new AtomicInteger(0);

        String attempt1Faulty = """
                {
                  "thinking": "Try adjusting Presence first.",
                  "summary": "Faulty presence tweak",
                  "actions": [
                    {
                      "kind": "set_param",
                      "block": "AMP",
                      "instance": 1,
                      "param": "DISTORT_PRESENCE",
                      "value": 3.0
                    }
                  ]
                }
                """;
        String attempt2PartA = """
                {
                  "thinking": "AC-20 lacks NFB Presence, so I'll shape Class-A Hi Cut and preamp Hi Cut instead.",
                  "summary": "Tame AC-20 chime using active Hi Cut controls",
                  "actions": [
                    {
                      "kind": "set_param",
                      "block": "AMP",
                      "instance": 1,
                      "param": "DISTORT_PAHICUT",
                      "value": 5.4
                    }""";
        String attempt2PartB = """
                    ,
                    {
                      "kind": "set_param",
                      "block": "AMP",
                      "instance": 1,
                      "param": "DISTORT_HICUT",
                      "value": 8500.0
                    }
                  ]
                }
                """;

        LlmClient streamingRepairLlm = new LlmClient() {
            @Override
            public String provider() {
                return "gemini";
            }

            @Override
            public String defaultModel() {
                return "gemini-4-carbon";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                return stream(request, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                int turn = callCount.incrementAndGet();
                if (turn == 1) {
                    if (onText != null) {
                        onText.accept(attempt1Faulty);
                    }
                    return new ChatResponse(attempt1Faulty, "STOP", defaultModel(), 120, 80, null);
                }
                if (onText != null) {
                    // Emit Part A in small chunks to exercise incremental parser + coalescing
                    for (int i = 0; i < attempt2PartA.length(); i += 19) {
                        onText.accept(attempt2PartA.substring(i, Math.min(attempt2PartA.length(), i + 19)));
                    }
                }
                attempt2MidStream.countDown();
                try {
                    assertTrue(releaseAttempt2.await(10, TimeUnit.SECONDS), "Test must release attempt2 latch");
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new LlmException("interrupted", ie);
                }
                if (onText != null) {
                    onText.accept(attempt2PartB);
                }
                return new ChatResponse(attempt2PartA + attempt2PartB, "STOP", defaultModel(), 160, 120, null);
            }
        };

        LlmClientHandle llmHandle = new LlmClientHandle(streamingRepairLlm);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, llmHandle, null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);

        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            drawerHolder[0] = new Fm9ToneDrawer(controller, () -> { });
            tabHolder[0] = new Fm9RigTabPanel(controller);
        });
        Fm9ToneDrawer drawer = drawerHolder[0];
        Fm9RigTabPanel rigTab = tabHolder[0];
        Fm9ToneChatPanel chatPanel = rigTab.chatPanel();

        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            // Submit plan and wait until Attempt 2 is paused mid-stream
            SwingUtilities.invokeAndWait(() -> controller.submitPlanAsync("Smooth the AC-20 top end"));
            assertTrue(attempt2MidStream.await(10, TimeUnit.SECONDS), "Expected Attempt 2 to start streaming");

            // Wait briefly for 50ms coalesced EDT flush so Part A is visible on both panels
            awaitCondition(2000, () -> {
                String[] text = new String[1];
                SwingUtilities.invokeAndWait(() -> text[0] = chatPanel.processingPanel().displayedText());
                return text[0].contains("DISTORT_PAHICUT = 5.4");
            });

            // 1. Mid-stream assertions on BOTH Tab 5 and Tab 1
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isLlmStreaming());
                assertEquals("PROCESSING", chatPanel.activeCardName());
                assertEquals("PROCESSING", drawer.activeCenterCardName());
                assertTrue(chatPanel.processingPanel().headerText().contains("Attempt 2/3"),
                        "Header: " + chatPanel.processingPanel().headerText());
                assertTrue(chatPanel.processingPanel().isCancelVisible());
                assertFalse(chatPanel.processingPanel().isBackToReviewVisible());

                String body = chatPanel.processingPanel().displayedText();
                assertTrue(body.contains("MODEL REASONING"), body);
                assertTrue(body.contains("AC-20 lacks NFB Presence"), body);
                assertTrue(body.contains("DRAFTED CHANGES (1)"), body);
                assertTrue(body.contains("AMP 1 DISTORT_PAHICUT = 5.4"), body);
                assertTrue(body.contains("PIPELINE & REPAIR LOG"), body);
                assertTrue(body.contains("DISTORT_PRESENCE"), body);

                // Toggle Raw mode inside Processing card
                chatPanel.processingPanel().setRawModeSelected(true);
                assertTrue(chatPanel.processingPanel().displayedText().contains("\"thinking\""));
                chatPanel.processingPanel().setRawModeSelected(false);
                assertTrue(chatPanel.processingPanel().displayedText().contains("MODEL REASONING"));
            });

            // 2. Release Attempt 2 -> auto-flips straight back to normal REVIEW / TRANSCRIPT output
            releaseAttempt2.countDown();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertFalse(controller.isLlmStreaming());
                assertNotNull(controller.pendingProposal());
                assertTrue(controller.pendingProposal().ok());
                assertEquals("REVIEW", chatPanel.activeCardName());
                assertEquals("TRANSCRIPT", drawer.activeCenterCardName());

                // Normal output contains zero thinking tokens and zero transient "… Planning" filler
                String transcript = controller.transcriptText();
                assertFalse(transcript.contains("AC-20 lacks NFB Presence"), transcript);
                assertFalse(transcript.contains("Planning FM9 changes"), transcript);
                String review = Fm9ToneChatPanel.formatProposalReview(controller.pendingProposal());
                assertFalse(review.contains("AC-20 lacks NFB Presence"), review);

                // 3. Muted Trace button is available and peeks back at completed reasoning & repair log
                assertTrue(controller.hasStagedPlanTrace());
                assertTrue(chatPanel.isTraceButtonVisible());
                assertTrue(drawer.isTraceButtonVisible());

                chatPanel.openTraceView();
                assertEquals("PROCESSING", chatPanel.activeCardName());
                assertTrue(chatPanel.processingPanel().headerText().contains("LAST PLAN TRACE"));
                assertTrue(chatPanel.processingPanel().isBackToReviewVisible());
                assertFalse(chatPanel.processingPanel().isCancelVisible());
                String traceBody = chatPanel.processingPanel().displayedText();
                assertTrue(traceBody.contains("AC-20 lacks NFB Presence"), traceBody);
                assertTrue(traceBody.contains("AMP 1 DISTORT_HICUT = 8500"), traceBody);
                assertTrue(traceBody.contains("DISTORT_PRESENCE"), traceBody);

                // Return to Review Card
                chatPanel.processingPanel().triggerBackToReview();
                assertEquals("REVIEW", chatPanel.activeCardName());

                // Discard clears staged plan + trace cleanly
                controller.discardPendingPlan("Discarded.");
                assertFalse(controller.hasStagedPlanTrace());
                assertFalse(chatPanel.isTraceButtonVisible());
                assertEquals("TRANSCRIPT", chatPanel.activeCardName());
            });
        } finally {
            releaseAttempt2.countDown();
            SwingUtilities.invokeAndWait(() -> {
                drawer.close();
                rigTab.close();
            });
            controller.close();
            tempoSync.close();
            engine.close();
        }
    }

    @Test
    void askStreamsWhileUnpluggedAndReturnsCleanlyToTranscript() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setConnected(false); // Explicitly verify offline/unplugged Ask streaming!

        CountDownLatch firstChunkSent = new CountDownLatch(1);
        CountDownLatch releaseReply = new CountDownLatch(1);

        LlmClient askStreamLlm = new LlmClient() {
            @Override
            public String provider() {
                return "gemini";
            }

            @Override
            public String defaultModel() {
                return "gemini-4-carbon";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                return stream(request, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                if (onText != null) {
                    onText.accept("Keep AC-20 Hi Cut near 5.0 ");
                }
                firstChunkSent.countDown();
                try {
                    assertTrue(releaseReply.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new LlmException("interrupted", ie);
                }
                if (onText != null) {
                    onText.accept("for smooth chime.");
                }
                return new ChatResponse("Keep AC-20 Hi Cut near 5.0 for smooth chime.", "STOP",
                        defaultModel(), 50, 20, null);
            }
        };

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(askStreamLlm), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);

        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            drawerHolder[0] = new Fm9ToneDrawer(controller, () -> { });
            tabHolder[0] = new Fm9RigTabPanel(controller);
        });
        Fm9ToneDrawer drawer = drawerHolder[0];
        Fm9RigTabPanel rigTab = tabHolder[0];
        Fm9ToneChatPanel chatPanel = rigTab.chatPanel();

        try {
            SwingUtilities.invokeAndWait(() -> controller.submitChatAsync("How do I tame AC-20 top end?"));
            assertTrue(firstChunkSent.await(10, TimeUnit.SECONDS));

            awaitCondition(2000, () -> {
                String[] text = new String[1];
                SwingUtilities.invokeAndWait(() -> text[0] = chatPanel.processingPanel().displayedText());
                return text[0].contains("Keep AC-20 Hi Cut near 5.0");
            });

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isLlmStreaming());
                assertEquals("PROCESSING", chatPanel.activeCardName());
                assertEquals("PROCESSING", drawer.activeCenterCardName());
                assertTrue(drawer.processingPanel().displayedText().contains("Keep AC-20 Hi Cut near 5.0"));
            });

            releaseReply.countDown();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertFalse(controller.isLlmStreaming());
                assertEquals("TRANSCRIPT", chatPanel.activeCardName());
                assertEquals("TRANSCRIPT", drawer.activeCenterCardName());
                assertTrue(controller.transcriptText().contains("Tone AI: Keep AC-20 Hi Cut near 5.0 for smooth chime."));
                assertFalse(controller.transcriptText().contains("… Thinking..."));
            });
        } finally {
            releaseReply.countDown();
            SwingUtilities.invokeAndWait(() -> {
                drawer.close();
                rigTab.close();
            });
            controller.close();
            tempoSync.close();
            engine.close();
        }
    }

    @Test
    void cancelActiveLlmAbortsStreamingCleanlyAndRestoresTranscriptCard() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        CountDownLatch insideStream = new CountDownLatch(1);
        LlmClient blockingLlm = new LlmClient() {
            @Override
            public String provider() {
                return "gemini";
            }

            @Override
            public String defaultModel() {
                return "gemini-4-carbon";
            }

            @Override
            public LlmCapabilities capabilities() {
                return LlmCapabilities.PERMISSIVE;
            }

            @Override
            public ChatResponse complete(ChatRequest request) {
                return stream(request, null);
            }

            @Override
            public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
                if (onText != null) {
                    onText.accept("{\"thinking\": \"Starting long ambient chain...");
                }
                insideStream.countDown();
                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new LlmException("interrupted", ie);
                }
                return new ChatResponse("{}", "STOP", defaultModel(), 10, 10, null);
            }
        };

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(blockingLlm), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);

        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        SwingUtilities.invokeAndWait(() -> tabHolder[0] = new Fm9RigTabPanel(controller));
        Fm9RigTabPanel rigTab = tabHolder[0];
        Fm9ToneChatPanel chatPanel = rigTab.chatPanel();

        try {
            SwingUtilities.invokeAndWait(() -> controller.submitPlanAsync("Build huge ambient rig"));
            assertTrue(insideStream.await(10, TimeUnit.SECONDS));

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isLlmStreaming());
                assertEquals("PROCESSING", chatPanel.activeCardName());
                controller.cancelActiveLlm();
            });

            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertFalse(controller.isLlmStreaming());
                assertNull(controller.pendingProposal());
                assertFalse(controller.hasStagedPlanTrace());
                assertEquals("TRANSCRIPT", chatPanel.activeCardName());
                assertTrue(controller.transcriptText().contains("Plan cancelled."));
            });
        } finally {
            SwingUtilities.invokeAndWait(rigTab::close);
            controller.close();
            tempoSync.close();
            engine.close();
        }
    }

    @FunctionalInterface
    private interface Check {
        boolean test() throws Exception;
    }

    private static void awaitCondition(long timeoutMs, Check check) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (check.test()) {
                return;
            }
            Thread.sleep(20);
        }
        assertTrue(check.test(), "Timed out waiting for streaming UI condition");
    }
}
