package com.studio.harmonic;

/**
 * Headless trigger SPI for the multi-section bar-quantized conductor.
 *
 * <p>Mirrors {@code com.mrt3.control.spi.TriggerTarget} so desktop hotkeys,
 * clickable section pills, and Phase 2 MIDI footswitches all route through one
 * uniform contract.
 */
public interface ConductorTriggerTarget {

    /** Queues {@code sectionIndex} for the next loop boundary (or cancels if already queued; cuts if stopped). */
    void queueSection(int sectionIndex);

    /** Queues the next section in the active arrangement (wrapping cleanly). */
    void queueNextSection();

    /** Queues the previous section in the active arrangement (wrapping cleanly). */
    void queuePrevSection();

    /** Cancels any pending queued section switch so the current section continues looping. */
    void cancelQueuedSection();

    /** Switches immediately to {@code sectionIndex} without waiting for the loop boundary. */
    void switchSectionNow(int sectionIndex);

    /** Toggles Ghost Anchor (Chords Only) mode ON/OFF. */
    void toggleGhostAnchor();

    /** Enables or disables Pre-Swell Ladder on Queue choreography. */
    void setPreSwellOnQueue(boolean enabled);
}
