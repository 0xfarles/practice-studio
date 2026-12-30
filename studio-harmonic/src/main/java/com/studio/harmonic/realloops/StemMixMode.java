package com.studio.harmonic.realloops;

import java.util.Locale;

/** Live stem mix routing options for Real Loops sections. */
public enum StemMixMode {
    GUITAR_PLUS_KEYS("guitar_plus_keys", "Gtr+Keys", 1.0f, 1.0f),
    GUITAR_ONLY("guitar_only", "Guitar", 1.0f, 0.0f),
    KEYS_ONLY("keys_only", "Keys", 0.0f, 1.0f);

    private final String wireKey;
    private final String displayLabel;
    private final float guitarWeight;
    private final float otherWeight;

    StemMixMode(String wireKey, String displayLabel, float guitarWeight, float otherWeight) {
        this.wireKey = wireKey;
        this.displayLabel = displayLabel;
        this.guitarWeight = guitarWeight;
        this.otherWeight = otherWeight;
    }

    public String wireKey() {
        return wireKey;
    }

    public String displayLabel() {
        return displayLabel;
    }

    public float guitarWeight() {
        return guitarWeight;
    }

    public float otherWeight() {
        return otherWeight;
    }

    @Override
    public String toString() {
        return displayLabel;
    }

    public static StemMixMode fromKey(String key) {
        if (key == null || key.isBlank()) {
            return GUITAR_PLUS_KEYS;
        }
        String norm = key.strip().toLowerCase(Locale.ROOT);
        for (StemMixMode m : values()) {
            if (m.wireKey.equals(norm) || m.name().equalsIgnoreCase(norm)) {
                return m;
            }
        }
        if (norm.contains("guitar") && !norm.contains("key") && !norm.contains("other")) {
            return GUITAR_ONLY;
        }
        if (norm.contains("key") || norm.contains("other") || norm.contains("bed")) {
            return KEYS_ONLY;
        }
        return GUITAR_PLUS_KEYS;
    }

    /** Coerces a requested mix mode to the closest available stem combination on a section. */
    public StemMixMode resolveAvailable(boolean hasGuitar, boolean hasOther) {
        if (hasGuitar && hasOther) {
            return this;
        }
        if (hasGuitar) {
            return GUITAR_ONLY;
        }
        return KEYS_ONLY;
    }
}
