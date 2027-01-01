package com.studio.drive.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Tracks which hold surfaces Drive has pressed and on whose behalf.
 *
 * <p>A hold with a lease is released by a timer if its owner does not release it first, which
 * covers a stalled or disconnected client. A hold without a lease belongs to a scenario or
 * sequence, lives for exactly the audio that run advances, and is released by that run.
 * The registry only keeps records and timers; releasing through the UI is the engine's job.
 */
public final class HoldRegistry implements AutoCloseable {

    /** One pressed hold surface. {@code leaseMs} is 0 when the hold has no wall-clock lease. */
    public record Hold(String holdId, String target, String owner, long leaseMs, long expiresAtNanos,
                       boolean possiblyHeld) {

        public long remainingLeaseMs() {
            if (leaseMs <= 0) {
                return 0;
            }
            return Math.max(0, TimeUnit.NANOSECONDS.toMillis(expiresAtNanos - System.nanoTime()));
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", holdId);
            map.put("target", target);
            map.put("owner", owner);
            if (leaseMs > 0) {
                map.put("leaseMs", leaseMs);
                map.put("remainingLeaseMs", remainingLeaseMs());
            }
            if (possiblyHeld) {
                map.put("possiblyHeld", true);
            }
            return map;
        }
    }

    private final Map<String, Hold> byTarget = new LinkedHashMap<>();
    private final Map<String, ScheduledFuture<?>> timers = new LinkedHashMap<>();
    private final ScheduledExecutorService scheduler;
    private final Consumer<Hold> onLeaseExpired;
    private int nextId = 1;

    /** @param onLeaseExpired called on the timer thread when a lease runs out */
    public HoldRegistry(Consumer<Hold> onLeaseExpired) {
        this.onLeaseExpired = onLeaseExpired;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "studio-drive-hold-lease");
            t.setDaemon(true);
            return t;
        });
    }

    /** Records a press. {@code leaseMs} of 0 means no wall-clock lease. */
    public synchronized Hold register(String target, String owner, long leaseMs, boolean possiblyHeld) {
        cancelTimer(target);
        long expires = leaseMs > 0 ? System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(leaseMs) : 0L;
        Hold hold = new Hold("h" + nextId++, target, owner, leaseMs, expires, possiblyHeld);
        byTarget.put(target, hold);
        if (leaseMs > 0) {
            timers.put(target, scheduler.schedule(() -> expire(hold), leaseMs, TimeUnit.MILLISECONDS));
        }
        return hold;
    }

    public synchronized Hold get(String target) {
        return byTarget.get(target);
    }

    /** Forgets the hold on {@code target} and cancels its lease. Returns it, or null if none. */
    public synchronized Hold remove(String target) {
        cancelTimer(target);
        return byTarget.remove(target);
    }

    /** Holds owned by {@code owner}, or every hold when {@code owner} is null. */
    public synchronized List<Hold> owned(String owner) {
        List<Hold> out = new ArrayList<>();
        for (Hold h : byTarget.values()) {
            if (owner == null || owner.equals(h.owner())) {
                out.add(h);
            }
        }
        return out;
    }

    private void expire(Hold hold) {
        synchronized (this) {
            // Only the hold this timer was created for; a later press replaces it.
            if (byTarget.get(hold.target()) != hold) {
                return;
            }
        }
        onLeaseExpired.accept(hold);
    }

    private void cancelTimer(String target) {
        ScheduledFuture<?> timer = timers.remove(target);
        if (timer != null) {
            timer.cancel(false);
        }
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
