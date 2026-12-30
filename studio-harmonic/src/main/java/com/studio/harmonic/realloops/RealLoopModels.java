package com.studio.harmonic.realloops;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import com.studio.events.ActiveChord;
import com.studio.events.JamSectionSummary;

/** Immutable domain models for Real Loops track bundles ({@code track.json} + 48 kHz stems). */
public final class RealLoopModels {

    private RealLoopModels() {
    }

    public record RealLoopChord(
            int bar,
            double beat,
            double beats,
            String symbol,
            ActiveChord activeChord
    ) {
        public RealLoopChord {
            if (bar < 0) {
                throw new IllegalArgumentException("bar must be >= 0: " + bar);
            }
            if (beat < 0.0) {
                throw new IllegalArgumentException("beat must be >= 0: " + beat);
            }
            if (!(beats > 0.0)) {
                throw new IllegalArgumentException("beats must be > 0: " + beats);
            }
            symbol = Objects.requireNonNull(symbol, "symbol").strip();
            Objects.requireNonNull(activeChord, "activeChord");
        }

        public double startBeat(int beatsPerBar) {
            return bar * (double) beatsPerBar + beat;
        }

        public double endBeat(int beatsPerBar) {
            return startBeat(beatsPerBar) + beats;
        }
    }

    public record RealLoopSection(
            String id,
            String name,
            int bars,
            String recommendedRung,
            Double recommendedEnergy,
            Path guitarStemPath,
            Path otherStemPath,
            boolean singleBed,
            List<RealLoopChord> chords
    ) {
        public RealLoopSection {
            id = (id == null || id.isBlank()) ? "A" : id.strip();
            name = (name == null || name.isBlank()) ? id : name.strip();
            if (bars <= 0) {
                throw new IllegalArgumentException("bars must be > 0: " + bars);
            }
            recommendedRung = recommendedRung == null ? "" : recommendedRung.strip();
            if (recommendedEnergy != null) {
                recommendedEnergy = Math.clamp(recommendedEnergy, 0.0, 1.0);
            }
            if (guitarStemPath == null && otherStemPath == null) {
                throw new IllegalArgumentException("Section '" + name + "' must provide at least one audio stem");
            }
            chords = chords == null ? List.of() : List.copyOf(chords);
        }

        public boolean hasGuitarStem() {
            return guitarStemPath != null && !singleBed;
        }

        public boolean hasOtherStem() {
            return otherStemPath != null;
        }

        public String chordSummary() {
            if (chords.isEmpty()) {
                return "—";
            }
            return chords.stream().map(RealLoopChord::symbol).collect(Collectors.joining(" · "));
        }
    }

    public record RealLoopTrack(
            String id,
            String title,
            String source,
            String videoId,
            String key,
            String mode,
            double bpm,
            int beatsPerBar,
            List<String> tags,
            StemMixMode defaultStemMix,
            String notes,
            Path trackDir,
            Path manifestPath,
            List<RealLoopSection> sections
    ) {
        public RealLoopTrack {
            id = Objects.requireNonNull(id, "id").strip();
            title = (title == null || title.isBlank()) ? id : title.strip();
            source = source == null ? "" : source.strip();
            videoId = videoId == null ? "" : videoId.strip();
            key = key == null ? "" : key.strip();
            mode = mode == null ? "" : mode.strip();
            if (!(bpm > 0.0)) {
                throw new IllegalArgumentException("bpm must be > 0: " + bpm);
            }
            beatsPerBar = beatsPerBar > 0 ? beatsPerBar : 4;
            tags = tags == null ? List.of() : List.copyOf(tags);
            defaultStemMix = defaultStemMix == null ? StemMixMode.GUITAR_PLUS_KEYS : defaultStemMix;
            notes = notes == null ? "" : notes.strip();
            Objects.requireNonNull(trackDir, "trackDir");
            if (sections == null || sections.isEmpty()) {
                throw new IllegalArgumentException("Track '" + title + "' must have at least 1 section");
            }
            sections = List.copyOf(sections);
        }

        public boolean hasAnyGuitarStem() {
            return sections.stream().anyMatch(RealLoopSection::hasGuitarStem);
        }

        public boolean hasAnyOtherStem() {
            return sections.stream().anyMatch(RealLoopSection::hasOtherStem);
        }

        public boolean isSingleBedOnly() {
            return sections.stream().allMatch(RealLoopSection::singleBed);
        }

        public String stemSummary() {
            if (isSingleBedOnly()) {
                return "Chord Bed";
            }
            boolean g = hasAnyGuitarStem();
            boolean o = hasAnyOtherStem();
            if (g && o) {
                return "Guitar + Keys";
            }
            return g ? "Guitar Only" : "Keys Only";
        }

        public String keyModeDisplay() {
            if (key.isBlank()) {
                return mode;
            }
            return mode.isBlank() ? key : key + " " + mode;
        }

        public String sectionNamesSummary() {
            return sections.stream()
                    .map(s -> s.name() + " (" + s.bars() + "b)")
                    .collect(Collectors.joining(" · "));
        }

        public JamSectionSummary toSectionSummary(RealLoopSection sec) {
            return new JamSectionSummary(
                    sec.id(),
                    sec.name(),
                    notes,
                    key,
                    mode,
                    sec.bars(),
                    (int) Math.round(bpm),
                    sec.recommendedRung(),
                    sec.recommendedEnergy(),
                    sec.chordSummary()
            );
        }

        public List<JamSectionSummary> allSectionSummaries() {
            return sections.stream().map(this::toSectionSummary).toList();
        }
    }
}
