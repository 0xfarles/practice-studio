package com.studio.app;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.swing.SwingUtilities;

import com.studio.harmonic.realloops.WavSectionLooperEngine;
import com.studio.roulette.PromptRoulettePanel;

/** One cleanup task shared by the window, screenshot and offscreen runtime owners. */
final class CockpitShutdown implements Runnable {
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

    @Override
    public void run() {
        if (SwingUtilities.isEventDispatchThread()) {
            cleanup.run();
        } else {
            SwingUtilities.invokeLater(cleanup);
        }
        try {
            cleanup.get(6, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during application shutdown", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Incomplete application shutdown", e);
        }
    }
}
