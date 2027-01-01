package com.studio.mixer;

/**
 * Standard 4-bus topology indices for Practice Studio Milestone 4.
 *
 * <p>{@link MixEngine} also accepts custom {@link BusDescriptor} topologies (up to 32 buses)
 * for per-piece percussion experiments ({@code Hat}, {@code Snare}, {@code Kick}).
 */
public enum BusId {
    GUITAR(0, new BusDescriptor(
            "guitar", "Guitar", "FM9 Stand-In / 48 kHz WAV",
            BusDescriptor.Role.GUITAR, true)),
    PAD(1, new BusDescriptor(
            "pad", "Pad", "Groove Lab Harmony / WAV",
            BusDescriptor.Role.HARMONY_PAD, false)),
    DRUMS(2, new BusDescriptor(
            "drums", "Drums", "Groove Lab Kit / WAV",
            BusDescriptor.Role.PERCUSSION, false)),
    REAL_LOOPS(3, new BusDescriptor(
            "real_loops", "Real Loops", "Live Stem Tap / WAV",
            BusDescriptor.Role.BACKING_LOOP, false));

    private final int defaultIndex;
    private final BusDescriptor descriptor;

    BusId(int defaultIndex, BusDescriptor descriptor) {
        this.defaultIndex = defaultIndex;
        this.descriptor = descriptor;
    }

    public int index() {
        return defaultIndex;
    }

    public String id() {
        return descriptor.id();
    }

    public String title() {
        return descriptor.title();
    }

    public String subtitle() {
        return descriptor.subtitle();
    }

    public BusDescriptor descriptor() {
        return descriptor;
    }
}
