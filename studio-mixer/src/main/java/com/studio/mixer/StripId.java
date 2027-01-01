package com.studio.mixer;

/**
 * Backwards-compatible 2-strip identifier from Milestone 1 mapping cleanly onto {@link BusId}.
 */
public enum StripId {
    GUITAR("Guitar", "FM9 Stand-In / 48 kHz WAV", BusId.GUITAR),
    GUIDE("Guide", "Live Studio Guide / 48 kHz WAV", BusId.PAD);

    private final String title;
    private final String subtitle;
    private final BusId busId;

    StripId(String title, String subtitle, BusId busId) {
        this.title = title;
        this.subtitle = subtitle;
        this.busId = busId;
    }

    public String title() {
        return title;
    }

    public String subtitle() {
        return subtitle;
    }

    public BusId toBusId() {
        return busId;
    }

    public int busIndex() {
        return busId.index();
    }
}
