package com.studio.events;

import java.util.Objects;

/**
 * Pure Java, UI-independent summary of one compiled section inside a
 * multi-section jam arrangement. Carried over {@link StudioEventBus} to
 * drive the Performance Section Strip and MRT3 ladder pairing.
 */
public record JamSectionSummary(
        String id,
        String label,
        String vibeNote,
        String keyLabel,
        String modeLabel,
        int bars,
        int bpm,
        String recommendedRung,
        Double recommendedEnergy,
        String chordSummary
) {
    public JamSectionSummary {
        id = id == null ? "" : id.strip();
        label = (label == null || label.isBlank()) ? (id.isEmpty() ? "Section" : id) : label.strip();
        vibeNote = vibeNote == null ? "" : vibeNote.strip();
        keyLabel = keyLabel == null ? "" : keyLabel.strip();
        modeLabel = modeLabel == null ? "" : modeLabel.strip();
        bars = Math.max(1, bars);
        bpm = Math.clamp(bpm <= 0 ? 120 : bpm, 20, 220);
        recommendedRung = recommendedRung == null ? "" : recommendedRung.strip();
        if (recommendedEnergy != null) {
            recommendedEnergy = Math.clamp(recommendedEnergy, 0.0, 1.0);
        }
        chordSummary = chordSummary == null ? "" : chordSummary.strip();
        Objects.requireNonNull(label);
    }

    public boolean hasLadderPairing() {
        return !recommendedRung.isBlank() || recommendedEnergy != null;
    }
}
