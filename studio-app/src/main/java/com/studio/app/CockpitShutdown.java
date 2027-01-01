package com.studio.app;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.swing.SwingUtilities;

import com.studio.harmonic.realloops.WavSectionLooperEngine;
import com.studio.roulette.PromptRoulettePanel;

/** One cleanup task shared by the window, screenshot and offscreen runtime owners. */
public final class CockpitShutdown implements Runnable {
    private final FutureTask<Void> cleanup;

    CockpitShutdown(Runnable close, PromptRoulettePanel roulette, RealLoopsTabPanel loops,
                    WavSectionLooperEngine looper) {
        cleanup = new FutureTask<>(() -> {
            close.run();
            if (!roulette.awaitWorker(1000)) throw new IllegalStateException("roulette-io did not terminate");
            if (!loops.awaitWorker(1000)) throw new IllegalStateException("Real Loops workers did not terminate");
            if (!looper.pumpStopped()) throw new IllegalStateException("Audio pump did not terminate");
            return null;
        });
    }

    /** Run once on the EDT. Concurrent owners join the same result, including failures. */
    public CockpitShutdown(Runnable close) {
        cleanup = new FutureTask<>(close, null);
    }

    @Override
    public void run() {
        if (SwingUtilities.isEventDispatchThread()) {
            cleanup.run();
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
