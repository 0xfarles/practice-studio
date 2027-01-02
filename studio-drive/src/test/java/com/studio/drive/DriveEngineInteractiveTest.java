package com.studio.drive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Step;

/** One step at a time: leases, ownership, fixtures, timeouts and what the engine reports about itself. */
class DriveEngineInteractiveTest {

    @TempDir
    Path dir;

    @Test
    void anInteractiveHoldIsReleasedThroughTheUiWhenItsLeaseExpiresAndSaysSo() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = new DriveEngine(app.config(dir).leases(150, 60_000))) {
            var client = engine.connect("agent");
            engine.loadFixture("toy.tones", client);
            Map<String, Object> press = engine.step(press("toy.hold"), client);
            assertEquals(true, press.get("ok"));
            assertEquals(150L, ((Number) ((Map<?, ?>) press.get("hold")).get("leaseMs")).longValue());
            assertTrue(app.engine.held);

            waitUntil(() -> engine.status().get("holds").equals(List.of()), 3_000);
            ToyApp.flushEdt();
            assertEquals("IDLE", app.status.getText(), "the release went through the UI listener");

            List<String> notices = client.drainNotices();
            assertEquals(1, notices.size());
            assertTrue(notices.get(0).contains("toy.hold") && notices.get(0).contains("lease"), notices.get(0));
            assertTrue(client.drainNotices().isEmpty(), "a notice is delivered once");
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());
            assertTrue(engine.journal().stream().anyMatch(e -> "lease_expired".equals(e.get("reason"))
                    && "lease".equals(e.get("actor"))));

            // A measurement taken after the lease ran out shows the release, not a hold.
            Map<String, Object> measured = engine.step(capture("late", 1000), client);
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> taps =
                    (Map<String, Map<String, Object>>) ((Map<?, ?>) measured.get("detail")).get("taps");
            assertEquals(-9.031, ((Number) taps.get("a").get("rmsDb")).doubleValue(), 0.01, "unducked level of tap a");
        }
    }

    @Test
    void aHoldCanBeReleasedOnlyByItsOwnerAndARunRefusesToStartOverOne() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            assertEquals("hold_not_owned", errorCode(engine.step(release("toy.hold"), client)));

            assertEquals(true, engine.step(press("toy.hold"), client).get("ok"));
            assertEquals("not_permitted", errorCode(engine.step(press("toy.hold"), client)), "already held");

            RunReport refused = engine.run(ToyScenarios.positive(), Map.of());
            assertEquals(RunReport.ERROR, refused.result());
            assertEquals("not_permitted", refused.failureCode());
            assertTrue(refused.steps().isEmpty());

            assertEquals(true, engine.step(release("toy.hold"), client).get("ok"));
            assertTrue(engine.run(ToyScenarios.positive(), Map.of()).passed());
        }
    }

    @Test
    void aHeldControlThatLeavesTheTreeIsReportedStaleAndHandedToTheAdapter() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            engine.step(press("toy.hold"), client);
            ToyApp.onEdt(() -> app.mainPage.remove(app.hold));

            Map<String, Object> released = engine.step(release("toy.hold"), client);
            assertEquals("stale_target", errorCode(released));
            assertEquals("domain_fallback", released.get("cleanup"));
            assertEquals(1, app.orphanReleases);
            assertFalse(app.engine.held);
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());
        }
    }

    @Test
    void aPressThatTimedOutBeforeStartingNeverLands() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = new DriveEngine(app.config(dir).edtTimeoutMs(150))) {
            var client = engine.connect("agent");
            CountDownLatch unblock = new CountDownLatch(1);
            SwingUtilities.invokeLater(() -> await(unblock));

            Map<String, Object> press = engine.step(press("toy.hold"), client);
            assertEquals("edt_timeout", errorCode(press));
            assertEquals("not_started", ((Map<?, ?>) press.get("error")).get("outcome"));

            unblock.countDown();
            ToyApp.flushEdt();
            assertFalse(app.engine.held, "the cancelled press must not land later");
            assertEquals(0, app.engine.setHeldCalls);
            assertTrue(engine.journal().stream().anyMatch(e -> "dropped_after_timeout".equals(e.get("event"))));
            assertTrue(((List<?>) engine.status().get("holds")).isEmpty());
        }
    }

    @Test
    void aPressStuckInsideItsListenerIsIndeterminateBlocksFurtherActionsAndIsCleanedUp() throws Exception {
        ToyApp app = ToyApp.create();
        DriveEngine engine = new DriveEngine(app.config(dir).edtTimeoutMs(150));
        try {
            CountDownLatch unblock = new CountDownLatch(1);
            var client = engine.connect("agent");
            app.blockPress = unblock;

            Map<String, Object> press = engine.step(press("toy.hold"), client);
            assertEquals("edt_timeout", errorCode(press));
            assertEquals("in_flight", ((Map<?, ?>) press.get("error")).get("outcome"));
            assertEquals(true, engine.status().get("degraded"));
            List<?> holds = (List<?>) engine.status().get("holds");
            assertEquals(1, holds.size());
            assertEquals(true, ((Map<?, ?>) holds.get(0)).get("possiblyHeld"));

            assertEquals("busy", errorCode(engine.step(click("toy.button"), client)), "a second action is refused");
            assertEquals(0, app.clicks);

            app.blockPress = null;
            unblock.countDown();
            ToyApp.flushEdt();
            assertFalse(app.engine.held, "the late press was immediately released");
            assertEquals(false, engine.status().get("degraded"));
            assertTrue(client.drainNotices().stream().anyMatch(n -> n.contains("finished after")));
            assertTrue(engine.journal().stream().anyMatch(e -> "late_completion".equals(e.get("event"))));
        } finally {
            engine.close();
        }
        ToyApp.flushEdt();
        assertFalse(app.engine.held, "shutdown released the possibly-held control");
        assertEquals("IDLE", app.status.getText());
    }

    @Test
    void fixturesLoadWithoutAScenarioAndAreReportedAsDomainSetup() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            Map<String, Object> status = engine.status();
            assertEquals(true, status.get("cleanStart"));
            assertEquals(List.of("toy.tones"), status.get("fixturesAvailable"));
            assertEquals("drive", status.get("clock"));
            assertEquals("offscreen", status.get("surface"));

            assertEquals("fixture_mismatch", errorCode(engine.loadFixture("no.such.fixture", client)));
            assertEquals("invalid_value", errorCode(engine.loadFixture("../escape", client)));

            Map<String, Object> loaded = engine.loadFixture("toy.tones", client);
            assertEquals(true, loaded.get("ok"));
            assertEquals("domain", loaded.get("path"));
            assertEquals("agent", loaded.get("actor"));
            assertEquals(1, ((Map<?, ?>) loaded.get("detail")).get("ops"));
            assertTrue(app.engine.playing);

            assertEquals(false, engine.status().get("cleanStart"));
            assertEquals(List.of("toy.tones"), engine.status().get("fixturesLoaded"));

            Map<String, Object> measured = engine.step(capture("first", 1000), client);
            assertEquals(true, measured.get("ok"));
            assertTrue(engine.journal().stream().noneMatch(e -> "scenario".equals(e.get("actor"))),
                    "no scenario was run to get here");
        }
    }

    @Test
    void setupIsNotAvailableAsAnInteractiveStep() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            assertEquals("invalid_scenario", errorCode(engine.step(Step.of("setup.toy.play", Map.of()), client)));
            assertFalse(app.engine.playing);
        }
    }

    @Test
    void withoutAnAudioProbeAudioStepsAndDriveClockScenariosAreRefused() throws Exception {
        ToyApp app = ToyApp.create();
        app.provideProbe = false;
        try (DriveEngine engine = app.engine(dir)) {
            var client = engine.connect("agent");
            assertEquals("wall", engine.status().get("clock"));
            assertEquals("no_audio_probe", errorCode(engine.step(capture("x", 100), client)));
            RunReport report = engine.run(ToyScenarios.positive(), Map.of());
            assertEquals("no_audio_probe", report.failureCode());
            assertEquals("(requirements)", report.failedStep());
        }
    }

    @Test
    void treeAndObserveAreScopedAndReadOnly() throws Exception {
        ToyApp app = ToyApp.create();
        try (DriveEngine engine = app.engine(dir)) {
            List<Map<String, Object>> tree = engine.tree("toy.depth");
            assertEquals(1, tree.size());
            assertEquals("dB", tree.get(0).get("unit"));
            assertEquals(Map.of("toy.held", false), engine.observe("toy.held"));
            assertTrue(engine.observe().containsKey("toy.frames"));
            assertEquals(true, engine.status().get("cleanStart"), "looking does not count as touching");
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Step press(String target) {
        return new Step(null, "ui.press", Map.of("target", target), null);
    }

    private static Step release(String target) {
        return new Step(null, "ui.release", Map.of("target", target), null);
    }

    private static Step click(String target) {
        return new Step(null, "ui.click", Map.of("target", target), null);
    }

    private static Step capture(String name, int frames) {
        return new Step(null, "measure.capture", Map.of("as", name, "frames", frames), null);
    }

    private static String errorCode(Map<String, Object> entry) {
        return entry.get("error") instanceof Map<?, ?> m ? String.valueOf(m.get("code")) : null;
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition, long timeoutMs) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertTrue(condition.getAsBoolean(), "condition not reached within " + timeoutMs + " ms");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
