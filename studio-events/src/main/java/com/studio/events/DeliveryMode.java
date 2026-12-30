package com.studio.events;

/** Controls which execution lane receives an event subscription callback. */
public enum DeliveryMode {
    /** Invoked immediately on the publisher's thread (fast memory updates & unit tests). */
    SYNC,
    /** Dispatched onto the event bus's background worker pool (logging, analytics, persistence). */
    ASYNC_WORKER,
    /** Every event delivered in FIFO order on the UI thread via the injected UI dispatcher. */
    EDT_ORDERED,
    /** Bursty events collapsed to the latest value before invoking the UI dispatcher once. */
    EDT_COALESCED
}
