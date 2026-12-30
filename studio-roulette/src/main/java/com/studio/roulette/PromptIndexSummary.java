package com.studio.roulette;

import java.util.List;
import java.util.Map;

/** Aggregate statistics for an indexed {@code prompt_index.sqlite} database. */
public record PromptIndexSummary(
        int totalTracks,
        int uniqueSongs,
        int activeWindows,
        int dismissedWindows,
        List<Integer> years,
        Map<String, Integer> sourceModes,
        Map<String, Integer> vibes
) {
    public PromptIndexSummary {
        years = years == null ? List.of() : List.copyOf(years);
        sourceModes = sourceModes == null ? Map.of() : Map.copyOf(sourceModes);
        vibes = vibes == null ? Map.of() : Map.copyOf(vibes);
    }

    public static PromptIndexSummary empty() {
        return new PromptIndexSummary(0, 0, 0, 0, List.of(), Map.of(), Map.of());
    }
}
