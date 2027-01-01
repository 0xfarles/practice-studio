package com.studio.mixer;

import java.util.List;

/**
 * Target bus scope for the <i>Give me space</i> hold gesture (applied exclusively to the Model Send).
 *
 * <p>{@link #DRUMS_ONLY} is the default initial experiment: gradually withdrawing rhythmic direction
 * while maintaining the steady harmonic pad anchor for MRT3's bass.
 */
public enum GiveMeSpaceTarget {
    DRUMS_ONLY("Drums Only", "Withdraw percussion while keeping harmonic pad steady"),
    ALL_BACKING("All Backing", "Duck Pad + Drums + Real Loops together; Guitar unchanged"),
    PAD_ONLY("Pad Only", "Duck harmonic pad while keeping drum pulse steady"),
    CUSTOM_MASK("Custom Buses", "Custom per-bus bitmask target");

    private final String label;
    private final String description;

    GiveMeSpaceTarget(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    /** Computes the bitmask of bus indices in {@code topology} affected by this target preset. */
    public long resolveMask(List<BusDescriptor> topology, long customMask) {
        long mask = 0L;
        int n = Math.min(topology.size(), MixEngine.MAX_BUSES);
        for (int i = 0; i < n; i++) {
            BusDescriptor desc = topology.get(i);
            if (!desc.isBackingBus()) {
                // Guitar / player lead buses are NEVER ducked by Give Me Space
                continue;
            }
            boolean match = switch (this) {
                case DRUMS_ONLY -> desc.isPercussionBus();
                case ALL_BACKING -> desc.isBackingBus();
                case PAD_ONLY -> desc.role() == BusDescriptor.Role.HARMONY_PAD;
                case CUSTOM_MASK -> ((customMask >>> i) & 1L) != 0L;
            };
            if (match) {
                mask |= (1L << i);
            }
        }
        return mask;
    }

    @Override
    public String toString() {
        return label;
    }
}
