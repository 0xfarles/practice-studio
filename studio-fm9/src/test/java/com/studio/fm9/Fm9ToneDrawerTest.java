package com.studio.fm9;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.studio.events.StudioEventBus;

class Fm9ToneDrawerTest {

    @Test
    void enforcesReviewBeforeConfirmAndInjectsTrackKeyBpmContext() throws Exception {
        AtomicReference<String> capturedPrompt = new AtomicReference<>("");
        FakeFm9ToneService delegate = new FakeFm9ToneService();
        Fm9ToneService spyingBridge = new Fm9ToneService() {
            @Override
            public Fm9Models.Fm9RigState fetchState() {
                return delegate.fetchState();
            }

            @Override
            public Fm9Models.Fm9ChatReply chat(java.util.List<Fm9Models.ChatMessage> messages) {
                return delegate.chat(messages);
            }

            @Override
            public Fm9Models.Fm9PlanProposal plan(String prompt, boolean wholeRig) {
                capturedPrompt.set(prompt);
                return delegate.plan(prompt, wholeRig);
            }

            @Override
            public Fm9Models.Fm9ApplyReport applyPlan(Fm9Models.Fm9PlanProposal proposal) {
                return delegate.applyPlan(proposal);
            }

            @Override
            public boolean setTempo(int bpm) {
                return delegate.setTempo(bpm);
            }

            @Override
            public boolean setScene(int scene1Based) {
                return delegate.setScene(scene1Based);
            }

            @Override
            public Fm9Models.Fm9SnapshotStatus fetchSnapshots() {
                return delegate.fetchSnapshots();
            }

            @Override
            public boolean undo() {
                return delegate.undo();
            }

            @Override
            public boolean toggleAb() {
                return delegate.toggleAb();
            }

            @Override
            public void close() {
                delegate.close();
            }
        };

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(spyingBridge, bus, () -> true, true, 0L);
        Fm9ToneDrawer[] holder = new Fm9ToneDrawer[1];
        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new Fm9ToneDrawer(
                    spyingBridge,
                    tempoSync,
                    () -> "Key E Dorian, 115.0 BPM, Chord Em7",
                    null,
                    bus
            );
        });
        Fm9ToneDrawer drawer = holder[0];
        try {
            // 1. Submit a multi-line prompt -> must plan (with track context) and NOT auto-apply
            SwingUtilities.invokeAndWait(() -> {
                drawer.promptInput().setText("tighten low end\nand lock dotted-eighth delay");
                drawer.submitPlanFromInput();
            });
            drawer.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertTrue(capturedPrompt.get().contains("Key E Dorian, 115.0 BPM"));
            assertFalse(capturedPrompt.get().contains("\n"));
            assertNotNull(drawer.pendingProposal());
            // Before confirmation, Undo is still false (nothing applied to hardware yet!)
            assertFalse(delegate.fetchSnapshots().undoAvailable());

            // 2. Human confirms -> applies & arms Undo
            SwingUtilities.invokeAndWait(drawer::confirmPendingPlanAsync);
            drawer.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertNull(drawer.pendingProposal());
            assertTrue(delegate.fetchSnapshots().undoAvailable());
            assertEquals("3.6", delegate.fetchState().values().get("DISTORT_BASS"));
        } finally {
            SwingUtilities.invokeAndWait(drawer::close);
            tempoSync.close();
            bus.close();
        }
    }
}
