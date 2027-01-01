package com.studio.mixer;

public enum StripId {
    GUITAR("Guitar", "FM9 Stand-In / 48 kHz WAV"),
    GUIDE("Guide", "Live Studio Guide / 48 kHz WAV");

    private final String title;
    private final String subtitle;

    StripId(String title, String subtitle) {
        this.title = title;
        this.subtitle = subtitle;
    }

    public String title() {
        return title;
    }

    public String subtitle() {
        return subtitle;
    }
}
