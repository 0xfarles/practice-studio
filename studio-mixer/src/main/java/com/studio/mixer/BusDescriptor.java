package com.studio.mixer;

import java.util.List;
import java.util.Objects;

/**
 * Data-driven channel bus descriptor enabling {@link MixEngine} to scale from the 4 standard
 * Milestone 4 buses ({@code Guitar}, {@code Pad}, {@code Drums}, {@code Real Loops}) to additional
 * per-piece percussion channels ({@code Hat}, {@code Snare}, {@code Kick}) without engine rewrites.
 */
public record BusDescriptor(
        String id,
        String title,
        String subtitle,
        Role role,
        boolean defaultMonitorMuted
) {
    public enum Role {
        GUITAR(false, false),
        HARMONY_PAD(true, false),
        PERCUSSION(true, true),
        BACKING_LOOP(true, false);

        private final boolean backing;
        private final boolean percussion;

        Role(boolean backing, boolean percussion) {
            this.backing = backing;
            this.percussion = percussion;
        }

        public boolean isBacking() {
            return backing;
        }

        public boolean isPercussion() {
            return percussion;
        }
    }

    public BusDescriptor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(subtitle, "subtitle");
        Objects.requireNonNull(role, "role");
        if (id.isBlank()) {
            throw new IllegalArgumentException("BusDescriptor id cannot be blank");
        }
    }

    public boolean isBackingBus() {
        return role.isBacking();
    }

    public boolean isPercussionBus() {
        return role.isPercussion();
    }

    /** Factory helper for future individual percussion channels (e.g. Hat, Snare, Kick). */
    public static BusDescriptor percussionChannel(String id, String title, String subtitle) {
        return new BusDescriptor(id, title, subtitle, Role.PERCUSSION, false);
    }

    public static final List<BusDescriptor> DEFAULT_TOPOLOGY = List.of(
            BusId.GUITAR.descriptor(),
            BusId.PAD.descriptor(),
            BusId.DRUMS.descriptor(),
            BusId.REAL_LOOPS.descriptor()
    );
}
