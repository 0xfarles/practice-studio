package com.studio.events;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lightweight, zero-Swing, typed pub/sub event bus with explicit threading lanes.
 *
 * <p>Callers inject the UI dispatcher (e.g. {@code SwingUtilities::invokeLater}
 * in {@code studio-app}, or {@code Runnable::run} in headless tests) so this
 * core contract module stays strictly UI-toolkit-independent.
 */
public final class StudioEventBus implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(StudioEventBus.class);

    private final Consumer<Runnable> uiDispatcher;
    private final ExecutorService asyncPool;
    private final ConcurrentHashMap<Class<?>, CopyOnWriteArrayList<Subscription<?>>> subscribers =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Class<?>, StudioEvent> latestByType = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /** Headless / inline-UI constructor for tests and non-Swing tools. */
    public StudioEventBus() {
        this(Runnable::run);
    }

    /** Production constructor injecting the UI thread dispatcher (e.g. SwingUtilities::invokeLater). */
    public StudioEventBus(Consumer<Runnable> uiDispatcher) {
        this.uiDispatcher = Objects.requireNonNull(uiDispatcher, "uiDispatcher");
        this.asyncPool = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "studio-event-worker");
            t.setDaemon(true);
            return t;
        });
    }

    /** Registers a typed listener on the specified delivery lane; close handle to unsubscribe. */
    public <T extends StudioEvent> AutoCloseable subscribe(
            Class<T> eventType,
            DeliveryMode mode,
            Consumer<T> listener
    ) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(listener, "listener");
        Subscription<T> sub = new Subscription<>(eventType, mode, listener);
        subscribers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>()).add(sub);
        return () -> {
            sub.cancelled.set(true);
            CopyOnWriteArrayList<Subscription<?>> list = subscribers.get(eventType);
            if (list != null) {
                list.remove(sub);
            }
        };
    }

    /** Publishes an immutable event to all matching subscribers (exact type + StudioEvent wildcard). */
    public <T extends StudioEvent> void publish(T event) {
        Objects.requireNonNull(event, "event");
        if (closed.get()) {
            return;
        }
        latestByType.put(event.getClass(), event);
        dispatchToList(subscribers.get(event.getClass()), event);
        if (event.getClass() != StudioEvent.class) {
            dispatchToList(subscribers.get(StudioEvent.class), event);
        }
    }

    /** Returns the most recently published event of {@code eventType}, or {@code null} if none yet. */
    @SuppressWarnings("unchecked")
    public <T extends StudioEvent> T latest(Class<T> eventType) {
        return (T) latestByType.get(eventType);
    }

    private void dispatchToList(List<Subscription<?>> list, StudioEvent event) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (Subscription<?> raw : list) {
            if (raw.cancelled.get()) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Subscription<StudioEvent> sub = (Subscription<StudioEvent>) raw;
            dispatchSingle(sub, event);
        }
    }

    private void dispatchSingle(Subscription<StudioEvent> sub, StudioEvent event) {
        switch (sub.mode) {
            case SYNC -> safeInvoke(sub, event);
            case ASYNC_WORKER -> {
                if (!asyncPool.isShutdown()) {
                    asyncPool.execute(() -> safeInvoke(sub, event));
                }
            }
            case EDT_ORDERED -> uiDispatcher.accept(() -> safeInvoke(sub, event));
            case EDT_COALESCED -> {
                sub.coalescedPending.set(event);
                if (sub.coalescedScheduled.compareAndSet(false, true)) {
                    uiDispatcher.accept(() -> drainCoalesced(sub));
                }
            }
        }
    }

    private void drainCoalesced(Subscription<StudioEvent> sub) {
        while (!sub.cancelled.get() && !closed.get()) {
            StudioEvent next = sub.coalescedPending.getAndSet(null);
            if (next != null) {
                safeInvoke(sub, next);
            }
            sub.coalescedScheduled.set(false);
            // Re-check race: if a publisher wrote after getAndSet(null) and before set(false), claim once more.
            if (sub.coalescedPending.get() == null || !sub.coalescedScheduled.compareAndSet(false, true)) {
                break;
            }
        }
    }

    private void safeInvoke(Subscription<StudioEvent> sub, StudioEvent event) {
        if (sub.cancelled.get() || closed.get()) {
            return;
        }
        try {
            sub.listener.accept(event);
        } catch (RuntimeException e) {
            LOG.warn("StudioEventBus listener failed for {}", event.getClass().getSimpleName(), e);
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            subscribers.clear();
            asyncPool.shutdownNow();
        }
    }

    private static final class Subscription<T extends StudioEvent> {
        final Class<T> eventType;
        final DeliveryMode mode;
        final Consumer<T> listener;
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicReference<T> coalescedPending = new AtomicReference<>();
        final AtomicBoolean coalescedScheduled = new AtomicBoolean(false);

        Subscription(Class<T> eventType, DeliveryMode mode, Consumer<T> listener) {
            this.eventType = eventType;
            this.mode = mode;
            this.listener = listener;
        }
    }
}
