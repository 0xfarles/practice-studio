package com.studio.app;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.swing.SwingUtilities;

/** One cleanup task shared by the window, screenshot and offscreen runtime owners. */
public final class CockpitShutdown implements Runnable {
    private final FutureTask<Void> cleanup;

    /** Always attempt independent actions and retain all failures for every caller. */
    public static void all(AutoCloseable... actions) {
        IllegalStateException incomplete = null;
        for (var action : actions) {
            if (action == null) continue;
            try {
                action.close();
            } catch (Throwable failure) {
                if (incomplete == null) incomplete = new IllegalStateException("Incomplete resource cleanup", failure);
                else incomplete.addSuppressed(failure);
            }
        }
        if (incomplete != null) throw incomplete;
    }

    /** Before runtime publication, every acquisition has a reverse-order rollback. */
    static final class Assembly implements AutoCloseable {
        private final java.util.Deque<AutoCloseable> pending = new java.util.ArrayDeque<>();

        void own(AutoCloseable action) { pending.push(action); }
        void transfer(AutoCloseable... children) {
            for (var child : children) pending.remove(child);
        }
        void published() { pending.clear(); }

        @Override public void close() {
            all(pending.toArray(AutoCloseable[]::new));
        }
    }

    /** Run once on the EDT. Concurrent owners join the same result, including failures. */
    public CockpitShutdown(Runnable close) {
        cleanup = new FutureTask<>(close, null);
    }

    @Override
    public void run() {
        if (SwingUtilities.isEventDispatchThread()) {
            cleanup.run();
            if (!cleanup.isDone()) {
                throw new IllegalStateException("Shutdown pending in an outer Swing callback");
            }
        } else if (!cleanup.isDone()) {
            SwingUtilities.invokeLater(cleanup);
        }
        boolean interrupted = false;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        try {
            // A cancelled caller must still join teardown before deleting the private data root.
            while (true) {
                try {
                    cleanup.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Incomplete application shutdown", e);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
