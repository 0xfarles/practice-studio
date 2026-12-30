package com.studio.roulette;

/** Filter criteria for rolling or browsing 10-second band prompt windows. */
public record RollFilter(
        String sourceMode,
        Integer year,
        String vibe,
        boolean keysOnly,
        String query,
        double minQuality,
        Double nearBpmReference,
        double nearBpmTolerance
) {
    /** Backwards-compatible 6-arg constructor with Near BPM disabled. */
    public RollFilter(
            String sourceMode,
            Integer year,
            String vibe,
            boolean keysOnly,
            String query,
            double minQuality
    ) {
        this(sourceMode, year, vibe, keysOnly, query, minQuality, null, 0.0);
    }

    public boolean hasNearBpmFilter() {
        return nearBpmReference != null
                && Double.isFinite(nearBpmReference)
                && nearBpmReference > 0.0
                && Double.isFinite(nearBpmTolerance)
                && nearBpmTolerance > 0.0;
    }

    public static RollFilter defaults() {
        return new RollFilter(PromptWindow.SOURCE_DEMIXED_ACCOMP, null, "all", false, "", 0.0, null, 0.0);
    }
}
