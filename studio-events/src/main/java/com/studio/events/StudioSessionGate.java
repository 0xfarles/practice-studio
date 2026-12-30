package com.studio.events;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Pure-Java UI-thread confinement and restore-window gate (zero Swing imports).
 *
 * <p>Solves two cross-subsystem concurrency hazards:
 * <ol>
 *   <li>Any non-UI thread (worker, MIDI receiver, audio relay) funnels state-changing
 *       installations onto the UI thread via {@link #execute(Runnable)}.</li>
 *   <li>Opening a restore window via {@link #beginRestore()} increments an EDT-confined
 *       nesting depth whose decrement is intentionally <em>deferred</em> through
 *       {@code uiDispatcher}. Any {@link DeliveryMode#EDT_ORDERED} bus events queued
 *       during the restore therefore execute while {@link #restoring()} is still
 *       {@code true}, suppressing duplicate prompt pushes, per-track pin clobbers,
 *       and mid-restore autosaves.</li>
 * </ol>
 */
public final class StudioSessionGate {

    /** Unchecked {@link AutoCloseable} token returned by {@link #beginRestore()}. */
    public interface RestoreToken extends AutoCloseable {
        @Override
        void close();
    }

    private final Consumer<Runnable> uiDispatcher;
    private final BooleanSupplier onUiThread;
    private int restoreDepth; // touched on the UI thread only

    public StudioSessionGate(Consumer<Runnable> uiDispatcher, BooleanSupplier onUiThread) {
        this.uiDispatcher = Objects.requireNonNull(uiDispatcher, "uiDispatcher");
        this.onUiThread = Objects.requireNonNull(onUiThread, "onUiThread");
    }

    /** Convenience gate for synchronous headless unit tests. */
    public static StudioSessionGate inline() {
        return new StudioSessionGate(Runnable::run, () -> true);
    }

    /** Runs a state-changing command on the UI thread, immediately if already on it. */
    public void execute(Runnable command) {
        if (command == null) {
            return;
        }
        if (onUiThread.getAsBoolean()) {
            command.run();
        } else {
            uiDispatcher.accept(command);
        }
    }

    /**
     * Opens a nested restore window on the UI thread.
     *
     * <p>Closing the returned token schedules the depth decrement onto {@code uiDispatcher}
     * so every {@link DeliveryMode#EDT_ORDERED} event published during the restore runs
     * before {@link #restoring()} returns to {@code false}.
     */
    public RestoreToken beginRestore() {
        if (!onUiThread.getAsBoolean()) {
            throw new IllegalStateException("StudioSessionGate.beginRestore() must be called on the UI thread");
        }
        restoreDepth++;
        return new RestoreToken() {
            private boolean closed;

            @Override
            public void close() {
                if (closed) {
                    return;
                }
                closed = true;
                uiDispatcher.accept(() -> {
                    if (restoreDepth > 0) {
                        restoreDepth--;
                    }
                });
            }
        };
    }

    /** Returns {@code true} while a restore is active or its queued UI events are draining. */
    public boolean restoring() {
        return restoreDepth > 0;
    }

    /** Returns {@code true} when invoked on the configured UI thread. */
    public boolean isOnUiThread() {
        return onUiThread.getAsBoolean();
    }
}
