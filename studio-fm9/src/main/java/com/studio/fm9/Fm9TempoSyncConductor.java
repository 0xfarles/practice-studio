package com.studio.fm9;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;

/**
 * Automatic Track → Fractal FM9 BPM synchronizer.
 *
 * <p>Listens to Practice Studio's harmonic &amp; Real Loops events and keeps the FM9's
 * hardware tempo (SysEx {@code 0x14}, {@code [30..250]} BPM) locked to the active
 * backing track so tempo-synced Delays, Tremolos, Choruses, and Plex Delays stay
 * right in the pocket:
 * <ul>
 *   <li><b>Real Loops load / engine switch:</b> syncs immediately on {@link StudioEvent.HarmonicEngineChangedEvent}.</li>
 *   <li><b>Real Loops BPM stretch / Wander / Follow Peak:</b> syncs when {@code !stretching} on
 *       {@link StudioEvent.LoopTempoStateEvent} (matching the Beat-1 audio buffer swap).</li>
 *   <li><b>ChordPulse / Jam Deck progressions:</b> syncs on {@link StudioEvent.ChordChangedEvent} and
 *       {@link StudioEvent.TransportStateEvent} whenever Real Loops is not the active engine.</li>
 * </ul>
 *
 * <p>All network/MIDI I/O runs off the Swing EDT on a single daemon worker with
 * deduplication and configurable debounce coalescing.
 */
public final class Fm9TempoSyncConductor implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9TempoSyncConductor.class);
    public static final long DEFAULT_DEBOUNCE_MILLIS = 180L;

    private final Fm9ToneService bridge;
    private final BooleanSupplier realLoopsActiveSupplier;
    private final long debounceMillis;
    private final ScheduledExecutorService worker;
    private final List<AutoCloseable> subscriptions;
    private final List<Consumer<Integer>> syncListeners = new CopyOnWriteArrayList<>();

    private final Object lock = new Object();
    private boolean enabled;
    private int latestDesiredBpm = 0;
    private int lastSyncedBpm = -1;
    private ScheduledFuture<?> pendingTask;
    private volatile boolean closed;

    public Fm9TempoSyncConductor(
            Fm9ToneService bridge,
            StudioEventBus bus,
            BooleanSupplier realLoopsActiveSupplier,
            boolean initialEnabled
    ) {
        this(bridge, bus, realLoopsActiveSupplier, initialEnabled, DEFAULT_DEBOUNCE_MILLIS);
    }

    public Fm9TempoSyncConductor(
            Fm9ToneService bridge,
            StudioEventBus bus,
            BooleanSupplier realLoopsActiveSupplier,
            boolean initialEnabled,
            long debounceMillis
    ) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        Objects.requireNonNull(bus, "bus");
        this.realLoopsActiveSupplier = realLoopsActiveSupplier != null ? realLoopsActiveSupplier : () -> false;
        this.enabled = initialEnabled;
        this.debounceMillis = Math.max(0L, debounceMillis);
        this.worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "fm9-tempo-sync");
            t.setDaemon(true);
            return t;
        });

        this.subscriptions = List.of(
                bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.SYNC,
                        ev -> {
                            if (ev.bpm() > 0.0) {
                                onTrackBpmObserved(ev.bpm());
                            }
                        }),
                bus.subscribe(StudioEvent.LoopTempoStateEvent.class, DeliveryMode.SYNC,
                        ev -> {
                            if (!ev.stretching() && ev.activeBpm() > 0.0) {
                                onTrackBpmObserved(ev.activeBpm());
                            }
                        }),
                bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC,
                        ev -> {
                            if (ev.bpm() > 0) {
                                onTrackBpmObserved(ev.bpm());
                            }
                        }),
                bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC,
                        ev -> {
                            if (!this.realLoopsActiveSupplier.getAsBoolean()
                                    && ev.bpm() != null && ev.bpm() > 0) {
                                onTrackBpmObserved(ev.bpm());
                            }
                        })
        );
    }

    public void addSyncListener(Consumer<Integer> listener) {
        if (listener != null) {
            syncListeners.add(listener);
        }
    }

    /** A panel that is closed must take its listener with it, or the conductor keeps the panel alive. */
    public void removeSyncListener(Consumer<Integer> listener) {
        syncListeners.remove(listener);
    }

    public boolean isEnabled() {
        synchronized (lock) {
            return enabled;
        }
    }

    public int lastSyncedBpm() {
        synchronized (lock) {
            return lastSyncedBpm;
        }
    }

    public int latestDesiredBpm() {
        synchronized (lock) {
            return latestDesiredBpm;
        }
    }

    public void setEnabled(boolean enabled) {
        int pushNow = -1;
        synchronized (lock) {
            this.enabled = enabled;
            if (enabled && latestDesiredBpm > 0 && latestDesiredBpm != lastSyncedBpm) {
                pushNow = latestDesiredBpm;
            }
        }
        if (pushNow > 0) {
            scheduleTransmit(pushNow, true);
        }
    }

    /** Called when a track BPM is observed or when the FM9 transitions to connected. */
    public void onTrackBpmObserved(double rawBpm) {
        if (!Double.isFinite(rawBpm) || rawBpm <= 0.0 || closed) {
            return;
        }
        int clamped = clampFm9Bpm(rawBpm);
        boolean shouldSend;
        synchronized (lock) {
            this.latestDesiredBpm = clamped;
            shouldSend = this.enabled && clamped != this.lastSyncedBpm;
        }
        if (shouldSend) {
            scheduleTransmit(clamped, false);
        }
    }

    /** Re-pushes the active track BPM when the FM9 reconnects mid-session. */
    public void onFm9Reconnected() {
        int pushNow = -1;
        synchronized (lock) {
            this.lastSyncedBpm = -1;
            if (enabled && latestDesiredBpm > 0) {
                pushNow = latestDesiredBpm;
            }
        }
        if (pushNow > 0) {
            scheduleTransmit(pushNow, true);
        }
    }

    public static int clampFm9Bpm(double rawBpm) {
        int rounded = (int) Math.round(rawBpm);
        return Math.clamp(rounded, Fm9ToneService.MIN_TEMPO_BPM, Fm9ToneService.MAX_TEMPO_BPM);
    }

    private void scheduleTransmit(int targetBpm, boolean immediate) {
        if (closed) {
            return;
        }
        synchronized (lock) {
            if (pendingTask != null) {
                pendingTask.cancel(false);
                pendingTask = null;
            }
            long delay = immediate ? 0L : debounceMillis;
            pendingTask = worker.schedule(() -> transmitLatest(), delay, TimeUnit.MILLISECONDS);
        }
    }

    private void transmitLatest() {
        if (closed) {
            return;
        }
        int target;
        synchronized (lock) {
            if (!enabled || latestDesiredBpm <= 0 || latestDesiredBpm == lastSyncedBpm) {
                return;
            }
            target = latestDesiredBpm;
        }
        boolean ok = bridge.setTempo(target);
        if (ok) {
            synchronized (lock) {
                lastSyncedBpm = target;
            }
            LOG.info("Synced FM9 tempo to {} BPM", target);
            for (Consumer<Integer> l : syncListeners) {
                try {
                    l.accept(target);
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Test helper waiting for any pending debounced sync transmission to drain. */
    public void awaitIdleForTest() throws Exception {
        ScheduledFuture<?> pending;
        synchronized (lock) {
            pending = this.pendingTask;
        }
        if (pending != null && !pending.isDone()) {
            try {
                pending.get(3, TimeUnit.SECONDS);
            } catch (java.util.concurrent.CancellationException ignored) {
            }
        }
        worker.submit(() -> { }).get(3, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        closed = true;
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
        worker.shutdownNow();
    }
}
