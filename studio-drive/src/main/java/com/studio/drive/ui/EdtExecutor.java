package com.studio.drive.ui;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.SwingUtilities;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * Runs Drive work on the Swing event dispatch thread with a bound on how long the caller waits.
 *
 * <p>The guarantee that matters: once a caller has been told an action timed out without
 * starting, that action never runs. Each task carries a claim flag. The dispatch thread claims
 * the task when it begins; the caller cancels it on timeout. Exactly one of them wins.
 *
 * <ul>
 *   <li>Caller wins: {@code edt_timeout} with outcome {@code not_started}. When the dispatch
 *       thread later reaches the task it does nothing and reports it as dropped.</li>
 *   <li>Dispatch thread already started: {@code edt_timeout} with outcome {@code in_flight}.
 *       The result is not known. Further calls are refused with {@code busy} until the task
 *       finishes, and its completion is reported to the listener.</li>
 * </ul>
 *
 * <p>{@link #cleanup} is the one path allowed to run late, because it only returns controls
 * to rest.
 */
public final class EdtExecutor {

    /** Receives events that happen after a caller has already been given a timeout. */
    public interface Listener {
        default Listener forTask() { return this; }

        /** A task that timed out before starting was reached by the dispatch thread and skipped. */
        void droppedAfterTimeout(String label);

        /** A task that was in flight at its timeout has now finished. */
        void lateCompletion(String label, Throwable failureOrNull);
    }

    public static final String OUTCOME_NOT_STARTED = "not_started";
    public static final String OUTCOME_IN_FLIGHT = "in_flight";

    private static final int PENDING = 0;
    private static final int RUNNING = 1;
    private static final int CANCELLED = 2;

    private final long defaultTimeoutMs;
    private final ThreadLocal<Long> deadline = new ThreadLocal<>();

    public void deadline(Long nanos) {
        if (nanos == null) deadline.remove();
        else deadline.set(nanos);
    }

    private final Listener listener;
    private volatile boolean stopped;
    private volatile CompletableFuture<?> inFlight;
    private volatile String inFlightLabel;
    private int activeCalls;
    private final CompletableFuture<Void> drained = new CompletableFuture<>();

    public EdtExecutor(long defaultTimeoutMs, Listener listener) {
        this.defaultTimeoutMs = defaultTimeoutMs;
        this.listener = listener;
    }

    public long defaultTimeoutMs() {
        return defaultTimeoutMs;
    }

    /** Cancel queued and future application work. Safety cleanup remains available. */
    public void stop() {
        boolean idle;
        synchronized (this) {
            stopped = true;
            idle = activeCalls == 0;
        }
        if (idle) {
            drained.complete(null);
        }
    }

    /** Completes once {@link #stop()} has been called and every in-progress EDT dispatch has exited. */
    public CompletableFuture<Void> drained() {
        return drained;
    }

    private synchronized void beginActiveCall() {
        activeCalls++;
    }

    private void endActiveCall(boolean topLevel) {
        boolean nowIdle;
        synchronized (this) {
            activeCalls--;
            nowIdle = stopped && activeCalls == 0;
        }
        if (nowIdle) {
            if (topLevel) {
                drained.complete(null);
            } else {
                SwingUtilities.invokeLater(() -> drained.complete(null));
            }
        }
    }

    private void checkRunning() {
        if (stopped) throw new DriveException(DriveError.CANCELLED, "Drive has been shut down");
    }

    /** True while a task that outlived its timeout is still running on the dispatch thread. */
    public boolean degraded() {
        CompletableFuture<?> f = inFlight;
        return f != null && !f.isDone();
    }

    public String inFlightLabel() {
        return degraded() ? inFlightLabel : null;
    }

    public <T> T call(String label, Callable<T> task) {
        return call(label, task, defaultTimeoutMs);
    }

    /**
     * Runs {@code task} on the dispatch thread and returns its result.
     *
     * @throws DriveException {@code edt_timeout} if it did not finish in time, {@code busy} if an
     *         earlier task is still in flight, or whatever the task itself threw
     */
    public <T> T call(String label, Callable<T> task, long timeoutMs) {
        checkRunning();
        if (deadline.get() != null) {
            long remaining = deadline.get() - System.nanoTime();
            if (remaining <= 0) throw new DriveException(DriveError.DEADLINE, "Execution deadline exceeded");
            timeoutMs = Math.min(timeoutMs, Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
        }
        if (degraded()) {
            throw new DriveException(DriveError.BUSY,
                    "An earlier action is still running on the UI thread: " + inFlightLabel,
                    Map.of("inFlight", String.valueOf(inFlightLabel)));
        }
        if (SwingUtilities.isEventDispatchThread()) {
            beginActiveCall();
            try {
                return task.call();
            } catch (Exception e) {
                throw unwrap(e);
            } finally {
                endActiveCall(false);
            }
        }

        Listener taskListener = listener.forTask();
        AtomicInteger state = new AtomicInteger(PENDING);
        CompletableFuture<T> future = new CompletableFuture<>();
        SwingUtilities.invokeLater(() -> {
            if (!state.compareAndSet(PENDING, RUNNING)) {
                taskListener.droppedAfterTimeout(label);
                return;
            }
            T value = null;
            Throwable failure = null;
            beginActiveCall();
            try {
                checkRunning();
                value = task.call();
            } catch (Throwable t) {
                failure = t;
            } finally {
                endActiveCall(true);
            }
            if (failure != null) {
                future.completeExceptionally(failure);
            } else {
                future.complete(value);
            }
        });

        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            if (state.compareAndSet(PENDING, CANCELLED)) {
                throw new DriveException(DriveError.EDT_TIMEOUT,
                        "The UI thread did not start '" + label + "' within " + timeoutMs
                                + " ms. It was cancelled and will not run.",
                        Map.of("outcome", OUTCOME_NOT_STARTED, "timeoutMs", timeoutMs));
            }
            if (future.isDone()) {
                return join(future);
            }
            inFlightLabel = label;
            inFlight = future;
            future.whenComplete((value, failure) -> taskListener.lateCompletion(label, failure));
            throw new DriveException(DriveError.EDT_TIMEOUT,
                    "'" + label + "' started on the UI thread but did not finish within " + timeoutMs
                            + " ms. Its result is not known yet.",
                    Map.of("outcome", OUTCOME_IN_FLIGHT, "timeoutMs", timeoutMs));
        } catch (ExecutionException e) {
            throw unwrap(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // Make sure an interrupted caller does not leave a task that might still run.
            boolean cancelled = state.compareAndSet(PENDING, CANCELLED);
            if (!cancelled) {
                if (future.isDone()) {
                    try {
                        return future.join();
                    } catch (java.util.concurrent.CompletionException failure) {
                        throw unwrap(failure.getCause());
                    }
                }
                inFlightLabel = label;
                inFlight = future;
                future.whenComplete((value, failure) -> taskListener.lateCompletion(label, failure));
            }
            throw new DriveException(DriveError.INTERNAL_ERROR, "Interrupted while waiting for the UI thread",
                    Map.of("outcome", cancelled ? OUTCOME_NOT_STARTED : OUTCOME_IN_FLIGHT));
        }
    }

    /**
     * Queues cleanup that is allowed to run late. Returns true if it completed within the bound,
     * false if it is still queued or running and will complete later.
     */
    public boolean cleanup(String label, Runnable task, long timeoutMs) {
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
            return true;
        }
        CompletableFuture<Void> future = new CompletableFuture<>();
        SwingUtilities.invokeLater(() -> {
            try {
                task.run();
                future.complete(null);
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS);
            return true;
        } catch (TimeoutException e) {
            return false;
        } catch (ExecutionException e) {
            throw unwrap(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static <T> T join(CompletableFuture<T> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            throw unwrap(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DriveException(DriveError.INTERNAL_ERROR, "Interrupted while waiting for the UI thread");
        }
    }

    private static DriveException unwrap(Throwable t) {
        if (t instanceof DriveException de) {
            return de;
        }
        String message = t == null ? "Unknown failure" : t.getClass().getSimpleName() + ": " + t.getMessage();
        DriveException wrapped = new DriveException(DriveError.INTERNAL_ERROR, message);
        if (t != null) {
            wrapped.initCause(t);
        }
        return wrapped;
    }
}
