package com.studio.roulette;

/** Filter criteria for rolling or browsing Goose 10-second prompt windows. */
public record RollFilter(
        String sourceMode,
        Integer year,
        String vibe,
        boolean keysOnly,
        String query,
        double minQuality
) {
    public static RollFilter defaults() {
        return new RollFilter(PromptWindow.SOURCE_DEMIXED_ACCOMP, null, "all", false, "", 0.0);
    }
}
