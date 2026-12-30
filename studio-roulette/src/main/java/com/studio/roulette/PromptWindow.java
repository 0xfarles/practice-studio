package com.studio.roulette;

/** Immutable prompt window row matching {@code prompt_index.sqlite}'s joined {@code windows + tracks} schema. */
public record PromptWindow(
        long windowId,
        String trackId,
        String sourceMode,
        String sourcePath,
        double durationTotalSec,
        Integer year,
        String showDate,
        String venue,
        String song,
        double startSec,
        double durationSec,
        String vibe,
        double qualityScore,
        double pulseScore,
        double bpm,
        double rmsDbfs,
        double bassPct,
        double midPct,
        double highPct,
        boolean keysActive,
        Double keysRelDb,
        boolean dismissed,
        int rollCount
) {
    public static final String SOURCE_DEMIXED_ACCOMP = "demixed_accomp";
    public static final String SOURCE_RAW_FLAC = "raw_flac";

    public String formattedStart() {
        int total = Math.max(0, (int) Math.round(startSec));
        return String.format("%02d:%02d", total / 60, total % 60);
    }

    public boolean isDemixedAccomp() {
        return SOURCE_DEMIXED_ACCOMP.equals(sourceMode);
    }
}
