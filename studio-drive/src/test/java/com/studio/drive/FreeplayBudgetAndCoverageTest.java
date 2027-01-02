package com.studio.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.scenario.Step;

class FreeplayBudgetAndCoverageTest {

    @TempDir
    Path dir;

    @Test
    @SuppressWarnings("unchecked")
    void coverageTracksDispatchedControlsAndUpdatesStatus() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir); ClientContext client = engine.connect("agent")) {
            Map<String, Object> before = (Map<String, Object>) engine.status().get("coverage");
            assertNotNull(before);
            assertEquals(0, before.get("touchedControls"));
            assertTrue(((Number) before.get("interactiveControls")).intValue() >= 6);
            assertTrue(((List<?>) before.get("untouchedControls")).contains("toy.button"));

            assertEquals(true, engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client).get("ok"));
            assertEquals(true, engine.step(Step.of("ui.select",
                    Map.of("target", "toy.target", "option", "BOTH")), client).get("ok"));
            assertEquals(true, engine.step(Step.of("ui.set",
                    Map.of("target", "toy.depth", "value", -6.0)), client).get("ok"));

            Map<String, Object> after = (Map<String, Object>) engine.status().get("coverage");
            assertEquals(3, after.get("touchedControls"));
            assertEquals(3, after.get("totalUiDispatches"));
            assertFalse(((List<?>) after.get("untouchedControls")).contains("toy.button"));
            Map<String, Object> byControl = (Map<String, Object>) after.get("byControl");
            Map<String, Object> targetInfo = (Map<String, Object>) byControl.get("toy.target");
            assertEquals(List.of("ui.select"), targetInfo.get("actions"));
            assertEquals(List.of("BOTH"), targetInfo.get("options"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void stepBudgetRefusesExcessMutationsWhileAllowingReleasesAndReads() throws Exception {
        ToyApp app = ToyApp.create();
        AtomicReference<FreeplayBudget.Termination> terminated = new AtomicReference<>();
        DriveEngine.Config cfg = app.config(dir).freeplayBudget(2, 60_000, terminated::set);

        try (DriveEngine engine = new DriveEngine(cfg); ClientContext client = engine.connect("agent")) {
            assertEquals(true, engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client).get("ok"));
            assertEquals(true, engine.step(Step.of("ui.press", Map.of("target", "toy.hold")), client).get("ok"));
            assertTrue(app.engine.held);

            // Step 3 exceeds maxSteps=2 -> refused with budget_exhausted.
            Map<String, Object> refused = engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client);
            assertEquals(false, refused.get("ok"));
            assertEquals("budget_exhausted", ((Map<?, ?>) refused.get("error")).get("code"));
            assertNotNull(terminated.get());
            assertEquals(FreeplayBudget.REASON_STEP_BUDGET, terminated.get().reason());

            // Read-only status/tree/observe and safety release remain permitted even after budget exhaustion.
            Map<String, Object> fp = (Map<String, Object>) engine.status().get("freeplay");
            assertEquals(true, fp.get("terminated"));
            assertEquals(FreeplayBudget.REASON_STEP_BUDGET, fp.get("terminationReason"));
            assertEquals(0, fp.get("remainingSteps"));
            assertFalse(engine.tree("toy").isEmpty());
            assertFalse(engine.observe().isEmpty());

            Map<String, Object> released = engine.step(Step.of("ui.releaseOwnedHolds", Map.of()), client);
            assertEquals(true, released.get("ok"));
            assertFalse(app.engine.held);

            // Sequences are also refused once terminated.
            var seqReport = engine.sequence(List.of(Step.of("ui.click", Map.of("target", "toy.button"))), client);
            assertEquals("budget_exhausted", seqReport.failureCode());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void timeBudgetExhaustionTerminatesCleanlyAndFiresCallback() throws Exception {
        ToyApp app = ToyApp.create();
        AtomicReference<FreeplayBudget.Termination> terminated = new AtomicReference<>();
        DriveEngine.Config cfg = app.config(dir).freeplayBudget(50, 120, terminated::set);

        try (DriveEngine engine = new DriveEngine(cfg); ClientContext client = engine.connect("agent")) {
            Thread.sleep(160);
            Map<String, Object> refused = engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client);
            assertEquals(false, refused.get("ok"));
            assertEquals("budget_exhausted", ((Map<?, ?>) refused.get("error")).get("code"));
            assertNotNull(terminated.get());
            assertEquals(FreeplayBudget.REASON_TIME_BUDGET, terminated.get().reason());

            Map<String, Object> fp = (Map<String, Object>) engine.status().get("freeplay");
            assertEquals(FreeplayBudget.REASON_TIME_BUDGET, fp.get("terminationReason"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void stuckModalTerminatesFreeplayAndReleasesHeldControls() throws Exception {
        ToyApp app = ToyApp.create();
        boolean[] modalShowing = {false};
        AtomicReference<FreeplayBudget.Termination> terminated = new AtomicReference<>();
        DriveEngine.Config cfg = app.config(dir)
                .modalProbe(target -> modalShowing[0] ? "Unexpected Modal" : null)
                .freeplayBudget(50, 60_000, terminated::set);

        try (DriveEngine engine = new DriveEngine(cfg); ClientContext client = engine.connect("agent")) {
            assertEquals(true, engine.step(Step.of("ui.press", Map.of("target", "toy.hold")), client).get("ok"));
            assertTrue(app.engine.held);

            modalShowing[0] = true;
            Map<String, Object> blocked = engine.step(Step.of("ui.click", Map.of("target", "toy.button")), client);
            assertEquals(false, blocked.get("ok"));
            assertEquals("blocked_by_modal", ((Map<?, ?>) blocked.get("error")).get("code"));

            assertNotNull(terminated.get());
            assertEquals(FreeplayBudget.REASON_STUCK_MODAL, terminated.get().reason());
            assertFalse(app.engine.held, "Stuck termination must release owned holds");

            Map<String, Object> fp = (Map<String, Object>) engine.status().get("freeplay");
            assertEquals(true, fp.get("terminated"));
            assertEquals(FreeplayBudget.REASON_STUCK_MODAL, fp.get("terminationReason"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void stuckEdtTimeoutTerminatesFreeplayWithoutBlockingStatus() throws Exception {
        ToyApp app = ToyApp.create();
        CountDownLatch block = new CountDownLatch(1);
        app.blockPress = block;
        AtomicReference<FreeplayBudget.Termination> terminated = new AtomicReference<>();
        DriveEngine.Config cfg = app.config(dir)
                .edtTimeoutMs(150)
                .freeplayBudget(50, 60_000, terminated::set);

        try (DriveEngine engine = new DriveEngine(cfg); ClientContext client = engine.connect("agent")) {
            Map<String, Object> timedOut = engine.step(Step.of("ui.press", Map.of("target", "toy.hold")), client);
            assertEquals(false, timedOut.get("ok"));
            assertEquals("edt_timeout", ((Map<?, ?>) timedOut.get("error")).get("code"));

            assertNotNull(terminated.get());
            assertEquals(FreeplayBudget.REASON_STUCK_EDT, terminated.get().reason());

            // status() must respond immediately without waiting on the blocked EDT.
            long start = System.nanoTime();
            Map<String, Object> status = engine.status();
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMs < 1_000, "status() must not hang while EDT is blocked: " + elapsedMs + " ms");
            assertEquals(true, status.get("degraded"));
            Map<String, Object> fp = (Map<String, Object>) status.get("freeplay");
            assertEquals(FreeplayBudget.REASON_STUCK_EDT, fp.get("terminationReason"));
        } finally {
            block.countDown();
            ToyApp.flushEdt();
        }
    }
}
