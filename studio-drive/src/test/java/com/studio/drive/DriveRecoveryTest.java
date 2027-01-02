package com.studio.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Step;

class DriveRecoveryTest {
    @TempDir Path dir;
    final ToyApp app = ToyApp.create();
    final Step press = Step.of("ui.press", Map.of("target", "toy.hold"));
    final Step release = Step.of("ui.release", Map.of("target", "toy.hold"));
    final CountDownLatch gate = new CountDownLatch(1);

    private void block() {
        try {
            assertTrue(gate.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void blockedReleaseRemainsOwnedUntilItReachesTheListener() throws Exception {
        try (var engine = new DriveEngine(app.config(dir).edtTimeoutMs(100))) {
            var client = engine.connect("agent");
            assertEquals(true, engine.step(press, client).get("ok"));
            SwingUtilities.invokeLater(this::block);
            try {
                var result = engine.step(release, client);
                assertEquals("pending", result.get("cleanup"));
                assertEquals(true, engine.status().get("degraded"));
                assertEquals(1, ((List<?>) engine.status().get("holds")).size());
            } finally {
                gate.countDown();
            }
            ToyApp.flushEdt();
            assertFalse(app.engine.held);
            assertEquals(List.of(), engine.status().get("holds"));
            assertTrue(engine.journal().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && Boolean.TRUE.equals(e.get("ok")) && !e.containsKey("error")));
        }
    }

    @Test
    void listenerFailureAfterPressCannotStrandAHold() throws Exception {
        ToyApp.onEdt(() -> app.hold.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { throw new IllegalStateException("after press"); }
        }));
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            assertEquals(false, engine.step(press, client).get("ok"));
            ToyApp.flushEdt();
            assertFalse(app.engine.held);
        }
    }

    @Test
    void clientsCannotReleaseOrCompareEachOthersCaptures() throws Exception {
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            var other = engine.connect("agent");
            engine.loadFixture("toy.tones", client);
            engine.step(Step.of("measure.capture", Map.of("as", "private", "frames", 100)), client);
            assertEquals(true, engine.step(press, client).get("ok"));
            assertEquals(false, engine.step(release, other).get("ok"));
            assertTrue(app.engine.held);
            engine.step(release, client);
            assertEquals("invalid_scenario", engine.sequence(List.of(Step.of("assert.nonSilent",
                    Map.of("capture", "private", "taps", List.of("a"), "minRmsDb", -40))), other).failureCode());
        }
    }

    @Test
    void blockedScenarioKeepsOriginalFailureAndLateCleanup() throws Exception {
        try (var engine = new DriveEngine(app.config(dir).edtTimeoutMs(500))) {
            app.blockPress = gate;
            try {
                RunReport report = engine.run(ToyScenarios.positive(), Map.of());
                assertEquals("edt_timeout", report.failureCode());
                assertEquals("in_flight", report.failure().get("outcome"));
                assertFalse(report.cleanup().isEmpty());
            } finally {
                gate.countDown();
            }
            ToyApp.flushEdt();
            assertFalse(app.engine.held);
            assertTrue(engine.journal().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && Boolean.TRUE.equals(e.get("ok")) && !e.containsKey("error")));
        }
    }

    @Test
    void leaseCanExpireInsideAwait() throws Exception {
        try (var engine = new DriveEngine(app.config(dir).leases(120, 1000))) {
            var client = engine.connect("agent");
            engine.step(press, client);
            assertEquals(true, engine.step(Step.of("await", Map.of(
                    "path", "toy.held", "equals", false, "timeoutMs", 650)), client).get("ok"));
        }
    }

    @Test
    void replacementNeverReceivesOriginalRelease() throws Exception {
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            engine.step(press, client);
            ToyApp.onEdt(() -> {
                app.mainPage.remove(app.hold);
                JPanel next = new JPanel();
                DriveIds.tagHold(next, "toy.hold");
                next.addMouseListener(new MouseAdapter() {
                    @Override public void mouseReleased(MouseEvent e) { app.clicks++; }
                });
                app.mainPage.add(next);
            });
            assertEquals(false, engine.step(release, client).get("ok"));
            assertEquals(0, app.clicks);
            assertFalse(app.engine.held);
        }
    }

    @Test
    void disconnectReleasesOnlyThatClientAndRejectsReuse() throws Exception {
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            var other = engine.connect("agent");
            engine.step(press, client);
            other.close();
            assertTrue(app.engine.held);
            client.close();
            assertFalse(app.engine.held);
            assertThrows(DriveException.class, () -> engine.step(press, client));
        }
    }

    @Test
    void interruptedPressRecoversEvenAfterShutdown() throws Exception {
        var entered = new CountDownLatch(1);
        ToyApp.onEdt(() -> app.hold.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                entered.countDown();
                block();
            }
        }));
        try (var engine = new DriveEngine(app.config(dir).edtTimeoutMs(500))) {
            var client = engine.connect("agent");
            var thread = Thread.startVirtualThread(() -> engine.step(press, client));
            try {
                assertTrue(entered.await(2, TimeUnit.SECONDS));
                thread.interrupt();
                thread.join(1000);
                assertFalse(thread.isAlive());
                engine.close();
                assertEquals(true, engine.status().get("degraded"));
            } finally {
                gate.countDown();
            }
            ToyApp.flushEdt();
            assertFalse(app.engine.held);
            assertEquals(List.of(), engine.status().get("holds"));
        }
    }

    @Test
    void failedFallbackBlocksActionsAndCanBeRetried() throws Exception {
        try (var engine = new DriveEngine(app.config(dir).adapters(List.of()))) {
            var client = engine.connect("agent");
            engine.step(press, client);
            ToyApp.onEdt(() -> app.mainPage.remove(app.hold));
            assertEquals("recovery_failed", engine.step(release, client).get("cleanup"));
            assertEquals(true, engine.status().get("degraded"));
            engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client);
            assertEquals(0, app.clicks);
            ToyApp.onEdt(() -> app.mainPage.add(app.hold));
            assertEquals(true, engine.step(release, client).get("ok"));
            assertFalse(app.engine.held);
        }
    }

    @Test
    void expiredLeaseCannotClaimSuccessWhileReleaseListenerIsBlocked() throws Exception {
        var entered = new CountDownLatch(1);
        ToyApp.onEdt(() -> app.hold.addMouseListener(new MouseAdapter() {
            @Override public void mouseReleased(MouseEvent e) {
                entered.countDown();
                block();
            }
        }));
        try (var engine = new DriveEngine(app.config(dir).leases(120, 1000).edtTimeoutMs(100))) {
            var client = engine.connect("agent");
            var other = engine.connect("agent");
            engine.step(press, client);
            try {
                assertTrue(entered.await(2, TimeUnit.SECONDS));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (engine.journal().stream().noneMatch(e -> "pending".equals(e.get("cleanup")))) {
                    assertTrue(System.nanoTime() < deadline);
                    Thread.sleep(10);
                }
                assertTrue(client.drainNotices().isEmpty());
                assertEquals(true, engine.status().get("degraded"));
            } finally {
                gate.countDown();
            }
            ToyApp.flushEdt();
            assertEquals(1, client.drainNotices().size());
            assertTrue(other.drainNotices().isEmpty());
        }
    }

    @Test
    void lateSequenceCleanupCorrelatesWithTheTimedOutPress() throws Exception {
        try (var engine = new DriveEngine(app.config(dir).edtTimeoutMs(150))) {
            app.blockPress = gate;
            var client = engine.connect("agent");
            RunReport report;
            try {
                report = engine.sequence(List.of(press), client);
                assertEquals("edt_timeout", report.failureCode());
                assertEquals("pending", report.steps().getFirst().get("cleanup"));
                assertEquals("pending", report.cleanup().getFirst().get("cleanup"));
            } finally {
                gate.countDown();
            }
            ToyApp.flushEdt();
            var operation = report.steps().getFirst().get("operationId");
            assertTrue(engine.journal().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && operation.equals(e.get("pressOperationId")) && report.runId().equals(e.get("runId"))));
            assertTrue(engine.journal().stream().anyMatch(e -> "late_completion".equals(e.get("event"))
                    && operation.equals(e.get("operationId")) && client.id().equals(e.get("clientId"))));
            assertFalse(app.engine.held);
        }
    }

    @Test
    void explicitReleaseAndItsCompletionShareTheReleaseOperationAndLinkToPress() throws Exception {
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            var first = engine.step(press, client);
            var last = engine.step(release, client);
            var completed = engine.journal().stream().filter(e -> "cleanup_complete".equals(e.get("event")))
                    .findFirst().orElseThrow();
            assertEquals(last.get("operationId"), completed.get("operationId"));
            assertEquals(last.get("runId"), completed.get("runId"));
            assertEquals(first.get("operationId"), last.get("pressOperationId"));
            assertEquals(first.get("operationId"), completed.get("pressOperationId"));
        }
    }

    @Test
    void postDispatchListenerFailureReportsAcceptedStageAndOutcome() throws Exception {
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            ToyApp.onEdt(() -> {
                var orig = app.button.getActionListeners();
                for (var l : orig) app.button.removeActionListener(l);
                app.button.addActionListener(ev -> {
                    client.close();
                    throw new IllegalStateException("after real click");
                });
                for (var l : orig) app.button.addActionListener(l);
            });
            var out = engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client);
            assertEquals(false, out.get("ok"));
            assertEquals(1, app.clicks, "Real listener ran before post-dispatch failure");
            assertEquals(true, ((Map<?, ?>) out.get("stages")).get("accepted"));
            assertEquals("dispatched_listener_failed", ((Map<?, ?>) out.get("error")).get("outcome"));
        }
    }

    @Test
    void repeatedReentrantEngineCloseAndJournalRolloverRetainRunScopedCleanupEvidence() throws Exception {
        try (var engine = app.engine(dir)) {
            var client = engine.connect("agent");
            ToyApp.onEdt(() -> app.hold.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    for (int i = 0; i < 2001; i++) {
                        engine.close();
                    }
                }
            }));
            RunReport report = engine.sequence(List.of(press), client);
            assertEquals(List.of(), engine.status().get("holds"));
            assertTrue(engine.journal().size() < 20, "Idempotent close must not flood the bounded journal");
            assertTrue(report.cleanup().stream().anyMatch(e -> "cleanup_complete".equals(e.get("event"))
                    && "shutdown".equals(e.get("reason"))),
                    () -> "Expected run-scoped shutdown cleanup in report: " + report.cleanup());
        }

        // Also verify ExecutionJournal retains active-run cleanup_complete across >2,000 ring evictions.
        var redactor = new com.studio.drive.evidence.Redactor();
        var journal = new ExecutionJournal(redactor);
        String runId = "rollover-run";
        String clientId = java.util.UUID.randomUUID().toString();
        journal.startRun(runId);
        try {
            var report = new RunReport(runId, "sequence", null, "agent");
            report.origin(journal.instanceId, clientId, 0, 0L);
            journal.record(Map.of(
                    "event", "cleanup_complete",
                    "runId", runId,
                    "clientId", clientId,
                    "operationId", "op-1",
                    "hold", "h1",
                    "reason", "surface_hidden",
                    "ok", true
            ));
            for (int i = 0; i < 2050; i++) {
                journal.record(Map.of("event", "diagnostic_noise", "seq", i));
            }
            assertEquals(2000, journal.events().size());
            assertTrue(journal.events().stream().noneMatch(e -> "cleanup_complete".equals(e.get("event"))));
            journal.finish(report, 0L);
            assertEquals(1, report.cleanup().size());
            assertEquals("surface_hidden", report.cleanup().getFirst().get("reason"));
        } finally {
            journal.endRun(runId);
        }
    }
}
