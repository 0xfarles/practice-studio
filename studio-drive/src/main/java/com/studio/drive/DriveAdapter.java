package com.studio.drive;

import java.util.Map;
import java.util.Set;

import com.studio.drive.audio.AudioProbe;

/**
 * Connects one area of the application to Drive without Drive depending on it.
 *
 * <p>All methods are called on the Swing event dispatch thread.
 */
public interface DriveAdapter {

    /** Prefix of every state path this adapter reports, for example {@code mixer}. */
    String namespace();

    /**
     * Returns the adapter's current state as flat paths to JSON-friendly values.
     * Must be read-only and cheap.
     */
    Map<String, Object> observe();

    /**
     * Returns the audio clock and capture source, or {@code null} when this adapter has none
     * or Drive does not own the clock in the current mode.
     */
    default AudioProbe audioProbe() {
        return null;
    }

    /**
     * Returns the domain setup operations this adapter accepts, as operation name to allowed
     * argument names. Setup operations bypass the UI and are reported as such.
     */
    default Map<String, Set<String>> setupOps() {
        return Map.of();
    }

    /** Fixture lifecycle, on the EDT. A failed load invalidates the previous generation. */
    default void resetFixture() {}
    default void validateFixture() {}

    /** Applies one setup operation named in {@link #setupOps()}. */
    default void applySetup(String op, Map<String, Object> args) {
        throw new DriveException(DriveError.INVALID_SCENARIO, "Unsupported setup operation: " + op);
    }

    /** Called after Drive has advanced the audio clock, so a visible UI can catch up. */
    default void afterAdvance() {
    }

    /** An adapter with local hold state can veto a release that failed to clear it. */
    default boolean releaseConfirmed(String targetId) {
        return true;
    }

    /**
     * Last-resort cleanup for a hold whose control has left the component tree, so the release
     * cannot go back through the UI.
     */
    default boolean releaseOrphanedHold(String targetId) {
        return false;
    }
}
