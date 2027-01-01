package com.studio.drive.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.ToyApp;

/** A caller that has been told "timed out" is never surprised by the action running later. */
class EdtExecutorTest {

    private final List<String> dropped = new CopyOnWriteArrayList<>();
    private final List<String> late = new CopyOnWriteArrayList<>();
    private final EdtExecutor edt = new EdtExecutor(150, new EdtExecutor.Listener() {
        @Override
        public void droppedAfterTimeout(String label) {
            dropped.add(label);
        }

        @Override
        public void lateCompletion(String label, Throwable failureOrNull) {
            late.add(label);
        }
    });

    @Test
    void anActionThatTimedOutBeforeStartingNeverRuns() throws Exception {
        CountDownLatch unblock = new CountDownLatch(1);
        SwingUtilities.invokeLater(() -> await(unblock));
        AtomicInteger sideEffects = new AtomicInteger();

        DriveException e = assertThrows(DriveException.class,
                () -> edt.call("press", sideEffects::incrementAndGet));
        assertEquals(DriveError.EDT_TIMEOUT, e.error());
        assertEquals(EdtExecutor.OUTCOME_NOT_STARTED, e.details().get("outcome"));
        assertFalse(edt.degraded(), "nothing is in flight, so Drive is not degraded");

        unblock.countDown();
        ToyApp.flushEdt();
        assertEquals(0, sideEffects.get(), "the cancelled action must not run once the UI thread is free");
        assertEquals(List.of("press"), dropped);

        assertEquals(7, edt.call("next", () -> 7), "later actions work normally");
    }

    @Test
    void anActionStillRunningAtItsTimeoutIsReportedAsIndeterminateAndBlocksFurtherActions() throws Exception {
        CountDownLatch insideTask = new CountDownLatch(1);
        CountDownLatch unblock = new CountDownLatch(1);
        AtomicInteger sideEffects = new AtomicInteger();

        DriveException e = assertThrows(DriveException.class, () -> edt.call("slow press", () -> {
            insideTask.countDown();
            await(unblock);
            return sideEffects.incrementAndGet();
        }));
        assertTrue(insideTask.await(1, TimeUnit.SECONDS));
        assertEquals(DriveError.EDT_TIMEOUT, e.error());
        assertEquals(EdtExecutor.OUTCOME_IN_FLIGHT, e.details().get("outcome"));
        assertTrue(edt.degraded());
        assertEquals("slow press", edt.inFlightLabel());

        DriveException busy = assertThrows(DriveException.class, () -> edt.call("another", () -> 1));
        assertEquals(DriveError.BUSY, busy.error());

        unblock.countDown();
        ToyApp.flushEdt();
        assertEquals(1, sideEffects.get(), "the in-flight action did complete");
        assertEquals(List.of("slow press"), late);
        assertFalse(edt.degraded());
        assertEquals(2, edt.call("after", () -> 2));
        assertTrue(dropped.isEmpty());
    }

    @Test
    void failuresInsideTheTaskReachTheCallerUnchanged() {
        DriveException e = assertThrows(DriveException.class, () -> edt.call("fails", () -> {
            throw new DriveException(DriveError.DISABLED, "nope");
        }));
        assertEquals(DriveError.DISABLED, e.error());

        DriveException wrapped = assertThrows(DriveException.class, () -> edt.call("crashes", () -> {
            throw new IllegalStateException("boom");
        }));
        assertEquals(DriveError.INTERNAL_ERROR, wrapped.error());
    }

    @Test
    void shutdownCancelsApplicationWorkButStillDeliversCleanup() {
        var calls = new AtomicInteger();
        SwingUtilities.invokeLater(edt::stop);
        DriveException cancelled = assertThrows(DriveException.class,
                () -> edt.call("press", calls::incrementAndGet));
        assertEquals(DriveError.CANCELLED, cancelled.error());
        assertEquals(0, calls.get());
        assertTrue(edt.cleanup("release", calls::incrementAndGet, 1000));
        assertEquals(1, calls.get());
    }

    @Test
    void cleanupIsAllowedToRunLate() throws Exception {
        CountDownLatch unblock = new CountDownLatch(1);
        SwingUtilities.invokeLater(() -> await(unblock));
        AtomicInteger released = new AtomicInteger();

        assertFalse(edt.cleanup("release", released::incrementAndGet, 100), "still queued at the bound");
        assertEquals(0, released.get());

        unblock.countDown();
        ToyApp.flushEdt();
        assertEquals(1, released.get(), "cleanup ran once the UI thread was free");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
