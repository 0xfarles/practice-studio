package com.studio.harmonic.realloops;

import java.util.Locale;

/**
 * Live tempo control mode for Real Loops Phase 2.
 */
public enum RealLoopsBpmMode {
    LOCKED("locked", "Locked",
            "Fixed native or manual BPM (supports spinner & footswitch nudges)"),
    TYPE_II_WANDER("type_ii_wander", "Type-II Wander",
            "Organic phrase-quantized ±1–2 BPM nudges every 4–8 bars (auto-freezes under MRT3 Groove Lock)"),
    FOLLOW_PEAK("follow_peak", "Follow Peak",
            "Couples tempo smoothly to MRT3 Prompt Glide / Ladder energy (Quiet -5% -> Peak +6%)"),
    MATCH_PROMPT("match_prompt", "Match Prompt",
            "Matches tempo to active Prompt Roulette window BPM (octave-aware, clamped ±15%)");

    private final String wireKey;
    private final String displayLabel;
    private final String tooltip;

    RealLoopsBpmMode(String wireKey, String displayLabel, String tooltip) {
        this.wireKey = wireKey;
        this.displayLabel = displayLabel;
        this.tooltip = tooltip;
    }

    public String wireKey() {
        return wireKey;
    }

    public String displayLabel() {
        return displayLabel;
    }

    public String tooltip() {
        return tooltip;
    }

    @Override
    public String toString() {
        return displayLabel;
    }

    public static RealLoopsBpmMode fromKey(String key) {
        if (key == null || key.isBlank()) {
            return LOCKED;
        }
        String norm = key.strip().toLowerCase(Locale.ROOT);
        for (RealLoopsBpmMode m : values()) {
            if (m.wireKey.equals(norm) || m.name().equalsIgnoreCase(norm)
                    || m.displayLabel.equalsIgnoreCase(norm)) {
                return m;
            }
        }
        return LOCKED;
    }
}
