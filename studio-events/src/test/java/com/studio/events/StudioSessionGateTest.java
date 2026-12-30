package com.studio.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

class StudioSessionGateTest {

    @Test
    void deferredCloseKeepsRestoringTrueUntilQueuedEdtOrderedEventsDrain() {
        Queue<Runnable> uiQueue = new ArrayDeque<>();
        AtomicBoolean onUi = new AtomicBoolean(true);
        StudioSessionGate gate = new StudioSessionGate(uiQueue::add, onUi::get);
        StudioEventBus bus = new StudioEventBus(uiQueue::add);
        List<Boolean> observedRestoring = new ArrayList<>();

        try {
            bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.EDT_ORDERED,
                    ev -> observedRestoring.add(gate.restoring()));

            assertFalse(gate.restoring());
            try (StudioSessionGate.RestoreToken t1 = gate.beginRestore()) {
                assertTrue(gate.restoring());
                // Nested token stays active until both deferred closes drain
                try (StudioSessionGate.RestoreToken t2 = gate.beginRestore()) {
                    assertTrue(gate.restoring());
                    bus.publish(new StudioEvent.SectionChangedEvent(-1, 0, null, true, false, 1L));
                }
                assertTrue(gate.restoring());
                bus.publish(new StudioEvent.SectionChangedEvent(0, 1, null, true, false, 2L));
                t1.close(); // idempotent double close must not over-decrement
            }

            // Still restoring until deferred decrements execute behind queued bus events
            assertTrue(gate.restoring());
            while (!uiQueue.isEmpty()) {
                uiQueue.poll().run();
            }
            assertFalse(gate.restoring());
            assertEquals(List.of(true, true), observedRestoring,
                    "Every EDT_ORDERED event published inside beginRestore() must observe restoring() == true");

            // Event published AFTER restore drains observes restoring() == false
            bus.publish(new StudioEvent.SectionChangedEvent(1, 2, null, false, false, 3L));
            while (!uiQueue.isEmpty()) {
                uiQueue.poll().run();
            }
            assertEquals(List.of(true, true, false), observedRestoring);
        } finally {
            bus.close();
        }
    }

    @Test
    void executeRunsInlineOnUiThreadAndDispatchesOffUiThreadAndRejectsOffThreadBeginRestore() {
        Queue<Runnable> uiQueue = new ArrayDeque<>();
        AtomicBoolean onUi = new AtomicBoolean(false);
        StudioSessionGate gate = new StudioSessionGate(uiQueue::add, onUi::get);

        assertThrows(IllegalStateException.class, gate::beginRestore);

        List<String> log = new ArrayList<>();
        gate.execute(() -> log.add("from-worker"));
        assertTrue(log.isEmpty());
        assertEquals(1, uiQueue.size());

        onUi.set(true);
        gate.execute(() -> log.add("from-ui"));
        assertEquals(List.of("from-ui"), log);

        uiQueue.poll().run();
        assertEquals(List.of("from-ui", "from-worker"), log);
    }
}
