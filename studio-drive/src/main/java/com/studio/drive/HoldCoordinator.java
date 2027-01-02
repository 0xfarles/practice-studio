package com.studio.drive;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import javax.swing.JComponent;

import com.studio.drive.ui.EdtExecutor;
import com.studio.drive.ui.UiDriver;

/**
 * Only registry transitions take the coordinator monitor. No thread waits for Swing under it,
 * and lease expiry and disconnect never need the caller's operation lock.
 */
final class HoldCoordinator implements AutoCloseable {
    private enum State { PRESSING, HELD, RELEASE_PENDING, RECOVERY_FAILED, RELEASED }

    static final class Hold {
        final String id;
        final String target;
        final ClientContext client;
        final long leaseMs;
        final String runId;
        final String pressId;
        private volatile State state = State.PRESSING;
        private volatile JComponent component;
        private Runnable stopWatching;
        private boolean dispatchingPress;
        private Release pending;
        private long expiry;
        private ScheduledFuture<?> timer;

        Hold(String id, String target, ClientContext client, long leaseMs, String runId, String pressId) {
            this.id = id;
            this.target = target;
            this.client = client;
            this.leaseMs = leaseMs;
            this.runId = runId;
            this.pressId = pressId;
        }

        Map<String, Object> toMap() {
            var map = new LinkedHashMap<String, Object>();
            map.put("id", id);
            map.put("target", target);
            map.put("owner", client.id);
            map.put("state", state.name());
            if (state != State.HELD) {
                map.put("possiblyHeld", true);
            }
            if (leaseMs > 0) {
                map.put("leaseMs", leaseMs);
                map.put("remainingLeaseMs", Math.max(0, TimeUnit.NANOSECONDS.toMillis(expiry - System.nanoTime())));
            }
            return map;
        }
    }

    /** One attempt per hold, shared by the initiator, queued task and any EDT shutdown. */
    private static final class Release {
        final Map<String, Object> event;
        final CompletableFuture<Map<String, Object>> result = new CompletableFuture<>();
        boolean started;

        Release(Map<String, Object> event) {
            this.event = event;
        }
    }

    private final Map<String, Hold> active = new LinkedHashMap<>();
    private final java.util.concurrent.ScheduledExecutorService leases =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("studio-drive-hold-lease").factory());
    private final UiDriver driver;
    private final EdtExecutor edt;
    private final List<DriveAdapter> adapters;
    private final ExecutionJournal journal;
    private int next;
    private boolean closed;
    private final CompletableFuture<Void> drained = new CompletableFuture<>();

    java.util.concurrent.CompletionStage<Void> drained() {
        return drained.minimalCompletionStage();
    }

    HoldCoordinator(UiDriver driver, EdtExecutor edt, List<DriveAdapter> adapters,
                    ExecutionJournal journal) {
        this.driver = driver;
        this.edt = edt;
        this.adapters = adapters;
        this.journal = journal;
    }

    synchronized List<Hold> owned(ClientContext client) {
        return active.values().stream().filter(h -> client == null || h.client == client).toList();
    }

    synchronized boolean recovering() {
        return active.values().stream().anyMatch(h -> h.state == State.RELEASE_PENDING || h.state == State.RECOVERY_FAILED);
    }

    synchronized Hold require(String target, ClientContext client) {
        Hold hold = active.get(target);
        if (hold == null || hold.client != client) {
            throw new DriveException(DriveError.HOLD_NOT_OWNED, "No owned hold on " + target);
        }
        return hold;
    }

    Map<String, Object> press(String target, ClientContext client, long leaseMs, String runId,
                              Map<String, Object> entry, Map<String, Object> stages) {
        Hold hold;
        synchronized (this) {
            if (closed || client.disconnected || active.containsKey(target)) {
                throw new DriveException(DriveError.NOT_PERMITTED, "Cannot acquire hold on " + target);
            }
            hold = new Hold("h" + ++next, target, client, leaseMs, runId, (String) entry.get("operationId"));
            active.put(target, hold);
        }
        try {
            var dispatched = edt.call("ui.press " + target, () -> {
                try {
                    return driver.press(target, component -> {
                        synchronized (this) {
                            if (hold.state != State.PRESSING || client.disconnected || closed) {
                                throw new DriveException(DriveError.CANCELLED, "Press cancelled",
                                        Map.of("outcome", EdtExecutor.OUTCOME_NOT_STARTED));
                            }
                            hold.component = component;
                            hold.dispatchingPress = true;
                        }
                        stages.put("accepted", true);
                        hold.stopWatching = driver.watchHold(component, reason -> release(hold, "window", reason));
                    });
                } finally {
                    // A nested event loop can run disconnect/close before the real listener.
                    // Retain ownership through the whole dispatch, including its exceptional exit.
                    Release deferred;
                    synchronized (this) {
                        hold.dispatchingPress = false;
                        deferred = hold.pending;
                    }
                    if (deferred != null) dispatchIfReady(hold, deferred);
                }
            });
            stages.put("accepted", true);
            stages.put("dispatched", dispatched);
            synchronized (this) {
                if (hold.state != State.PRESSING || client.disconnected || closed) {
                    throw new DriveException(DriveError.CANCELLED, "Press cancelled after dispatch",
                            Map.of("outcome", "dispatched"));
                }
                hold.state = State.HELD;
                if (leaseMs > 0) {
                    hold.expiry = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(leaseMs);
                    hold.timer = leases.schedule(() -> release(hold, "lease", "lease_expired"), leaseMs, TimeUnit.MILLISECONDS);
                }
                entry.put("hold", hold.toMap());
            }
            return dispatched;
        } catch (RuntimeException failure) {
            synchronized (this) {
                // Disarm even a running task that hasn't reached the dispatch boundary yet.
                if (hold.component == null) {
                    forget(hold);
                    throw failure;
                }
            }
            entry.put("hold", hold.toMap());
            entry.put("cleanup", release(hold, "system", "press_failed").get("cleanup"));
            throw failure;
        }
    }

    private synchronized void forget(Hold hold) {
        if (hold.timer != null) {
            hold.timer.cancel(false);
        }
        hold.state = State.RELEASED;
        active.remove(hold.target, hold);
        if (closed && active.isEmpty()) drained.complete(null);
    }

    Map<String, Object> release(Hold hold, String actor, String reason) {
        return release(hold, actor, reason, hold.runId, java.util.UUID.randomUUID().toString());
    }

    Map<String, Object> release(Hold hold, String actor, String reason, String runId, String operationId) {
        var event = new LinkedHashMap<String, Object>();
        event.put("operationId", operationId);
        event.put("pressOperationId", hold.pressId);
        event.put("startNanos", System.nanoTime());
        event.put("block", "CLEANUP");
        event.put("op", "ui.release");
        event.put("actor", actor);
        event.put("clientId", hold.client.id);
        event.put("runId", runId);
        event.put("target", hold.target);
        event.put("path", "ui");
        event.put("hold", hold.id);
        event.put("reason", reason);
        Release attempt;
        boolean first;
        synchronized (this) {
            if ("explicit".equals(reason) && hold.state == State.RELEASED) {
                throw new DriveException(DriveError.HOLD_NOT_OWNED, "Release already completed");
            }
            if (hold.state == State.PRESSING && hold.component == null) {
                // The dispatch guard and cancellation share this monitor. There is
                // nothing to release, even if Swing has already begun resolving the target.
                forget(hold);
                return Map.of("ok", true, "cleanup", "not_started");
            }
            if (hold.state == State.RELEASED || ("press_failed".equals(reason)
                    && hold.state == State.RECOVERY_FAILED)) {
                return hold.pending == null ? Map.of("ok", true, "cleanup", "not_started")
                        : hold.pending.result.join();
            }
            first = hold.state != State.RELEASE_PENDING;
            if (first) {
                hold.state = State.RELEASE_PENDING;
                hold.pending = new Release(event);
            }
            attempt = hold.pending;
        }
        if (first || javax.swing.SwingUtilities.isEventDispatchThread()) {
            edt.cleanup("release " + hold.target, () -> dispatchIfReady(hold, attempt), edt.defaultTimeoutMs());
        }
        synchronized (this) {
            if (attempt.result.isDone()) return attempt.result.join();
            return journal.record(pending(new LinkedHashMap<>(attempt.event)));
        }
    }

    private void dispatchIfReady(Hold hold, Release attempt) {
        synchronized (this) {
            if (hold.pending != attempt || attempt.started || hold.dispatchingPress) return;
            attempt.started = true;
        }
        complete(hold, new LinkedHashMap<>(attempt.event), attempt.result);
    }

    private Map<String, Object> pending(Map<String, Object> entry) {
        entry.put("cleanup", "pending");
        entry.put("ok", false);
        entry.put("error", new DriveException(DriveError.EDT_TIMEOUT, "Release pending on the UI thread",
                Map.of("outcome", "cleanup_pending")).toMap());
        return entry;
    }

    private void complete(Hold hold, Map<String, Object> result,
                          CompletableFuture<Map<String, Object>> completion) {
        boolean released = false;
        try {
            if (hold.stopWatching != null) {
                hold.stopWatching.run();
                hold.stopWatching = null;
            }
            if (hold.component != null) {
                result.put("dispatched", driver.release(hold.target, hold.component));
                for (var adapter : adapters) {
                    if (!adapter.releaseConfirmed(hold.target)) {
                        throw new DriveException(DriveError.INTERNAL_ERROR, "Release listener did not clear hold");
                    }
                }
            }
            result.put("ok", true);
            result.put("cleanup", "released");
            released = true;
        } catch (Throwable failure) {
            result.put("ok", false);
            result.put("error", failure instanceof DriveException de ? de.toMap() :
                    new DriveException(DriveError.INTERNAL_ERROR, "Release listener failed").toMap());
            for (var adapter : adapters) {
                try {
                    if (adapter.releaseOrphanedHold(hold.target)) {
                        released = true;
                        break;
                    }
                } catch (Throwable ignored) {
                    // Keep ownership if no adapter can confirm the fallback.
                }
            }
            result.put("cleanup", released ? "domain_fallback" : "recovery_failed");
        }
        synchronized (this) {
            result.put("event", "cleanup_complete");
            var recorded = journal.record(result);
            String reason = (String) result.get("reason");
            if ("lease_expired".equals(reason) || "focus_lost".equals(reason) || "surface_hidden".equals(reason)
                    || !released) {
                hold.client.notice("Hold " + hold.id + " on " + hold.target + " (" + result.get("reason") + ") "
                        + (released ? "was released automatically." : "could not be released. Recovery required."));
            }
            if (released) {
                forget(hold);
            } else {
                hold.state = State.RECOVERY_FAILED;
            }
            completion.complete(recorded);
        }
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            if (active.isEmpty()) drained.complete(null);
        }
        leases.shutdownNow();
        owned(null).forEach(h -> release(h, "shutdown", "shutdown"));
    }
}
