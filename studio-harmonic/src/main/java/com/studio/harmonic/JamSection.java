package com.studio.harmonic;

import java.util.Objects;
import java.util.stream.Collectors;

import com.javabot.cp.shapes.PlayedChord;
import com.javabot.cp.shapes.PlayedForm;
import com.studio.events.JamSectionSummary;

/**
 * Compiled, playback-ready musical section holding its unpatched base {@code .cps}
 * bytes, deterministic {@link PlayedForm}, harmonic metadata, and optional MRT3
 * ladder rung pairing.
 */
public record JamSection(
        String id,
        String label,
        String vibeNote,
        String keyLabel,
        String modeLabel,
        String sanitizedTitle,
        byte[] cpsBytes,
        PlayedForm playedForm,
        int styleId,
        int bpm,
        int pageZoom,
        Integer moneyNoteSemitone,
        String recommendedRung,
        Double recommendedEnergy,
        String chordSummary
) {
    public JamSection {
        id = id == null ? "" : id.strip();
        label = (label == null || label.isBlank()) ? (id.isEmpty() ? "Section" : id) : label.strip();
        vibeNote = vibeNote == null ? "" : vibeNote.strip();
        keyLabel = keyLabel == null ? "" : keyLabel.strip();
        modeLabel = modeLabel == null ? "" : modeLabel.strip();
        sanitizedTitle = Objects.requireNonNull(sanitizedTitle, "sanitizedTitle");
        cpsBytes = Objects.requireNonNull(cpsBytes, "cpsBytes").clone();
        playedForm = Objects.requireNonNull(playedForm, "playedForm");
        recommendedRung = recommendedRung == null ? "" : recommendedRung.strip();
        if (recommendedEnergy != null) {
            recommendedEnergy = Math.clamp(recommendedEnergy, 0.0, 1.0);
        }
        if (chordSummary == null || chordSummary.isBlank()) {
            chordSummary = playedForm.chords().stream()
                    .map(PlayedChord::symbol)
                    .collect(Collectors.joining(" · "));
        }
    }

    @Override
    public byte[] cpsBytes() {
        return cpsBytes.clone();
    }

    public int loopTicks(boolean wholePages) {
        return wholePages
                ? Math.max(playedForm.totalTicks(), pageZoom * PlayedForm.TICKS_PER_BAR)
                : playedForm.totalTicks();
    }

    public JamSectionSummary toSummary() {
        return new JamSectionSummary(
                id,
                label,
                vibeNote,
                keyLabel,
                modeLabel,
                Math.max(1, playedForm.bars()),
                bpm,
                recommendedRung,
                recommendedEnergy,
                chordSummary
        );
    }
}
