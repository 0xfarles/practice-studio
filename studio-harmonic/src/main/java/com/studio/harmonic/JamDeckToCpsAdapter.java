package com.studio.harmonic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.jamdeck.core.model.Chord;
import com.jamdeck.core.model.Progression;
import com.javabot.cp.api.CpTitles;
import com.javabot.cp.shapes.PlayedForm;
import com.javabot.jamhunter.cps.CpsDocument;
import com.javabot.jamhunter.cps.CpsGenerator;
import com.javabot.jamhunter.cps.CpsPage;
import com.javabot.jamhunter.cps.CpsWriter;
import com.javabot.jamhunter.model.ChordType;

/**
 * Compiles any {@link Progression} from Jam Deck directly into a valid,
 * pure-ASCII CRLF ChordPulse {@code .cps} document and matching {@link PlayedForm},
 * enabling 1-click live ChordPulse playback with zero LLM round-trip.
 */
public final class JamDeckToCpsAdapter {

    public record CompiledJamVamp(
            Progression progression,
            String sanitizedTitle,
            byte[] cpsBytes,
            PlayedForm playedForm,
            int styleId,
            int bpm,
            int beatsPerChord,
            int pageZoom,
            Integer moneyNoteSemitone
    ) {
        public int loopTicks(boolean wholePages) {
            return wholePages
                    ? Math.max(playedForm.totalTicks(), pageZoom * PlayedForm.TICKS_PER_BAR)
                    : playedForm.totalTicks();
        }
    }

    private JamDeckToCpsAdapter() {
    }

    /**
     * Compiles {@code progression} into a single-page (up to 16-bar) {@code .cps} session.
     * Chords longer than 8 beats split greedily to respect ChordPulse's verified max block length.
     */
    public static CompiledJamVamp compile(
            Progression progression,
            int styleId,
            int bpm,
            int requestedBeatsPerChord
    ) {
        Objects.requireNonNull(progression, "progression");
        int clampedBpm = Math.clamp(bpm > 0 ? bpm : progression.bpm(), CpsGenerator.MIN_BPM, CpsGenerator.MAX_BPM);
        int beatsPerChord = Math.clamp(requestedBeatsPerChord, 1, 16);

        int maxBeats = CpsPage.BARS_16.capacityBeats(); // 64 beats (16 bars in 4/4)
        List<Chord> chords = progression.chords();

        // Automatically shrink beatsPerChord if needed so the entire vamp fits inside 16 bars.
        while (beatsPerChord > 1 && chords.size() * beatsPerChord > maxBeats) {
            beatsPerChord = Math.max(1, beatsPerChord / 2);
        }

        List<CpsDocument.ChordBlock> blocks = new ArrayList<>();
        int usedBeats = 0;
        for (Chord chord : chords) {
            if (usedBeats + beatsPerChord > maxBeats) {
                break;
            }
            ChordType cpsType = HarmonicAdapters.toCpsChordType(chord.quality());
            if (!cpsType.isCpsMappable()) {
                throw new IllegalStateException("Unmappable ChordType for " + chord.quality() + ": " + cpsType);
            }
            int keySemitone = chord.root().semitone();
            int remaining = beatsPerChord;
            while (remaining > 0) {
                int widthBeats = Math.min(remaining, CpsGenerator.MAX_BLOCK_BEATS);
                int lenTicks = widthBeats * CpsGenerator.TICKS_PER_BEAT;
                blocks.add(new CpsDocument.ChordBlock(
                        keySemitone,
                        cpsType.cpsVariant(),
                        0,
                        keySemitone,
                        true,
                        lenTicks
                ));
                remaining -= widthBeats;
            }
            usedBeats += beatsPerChord;
        }

        if (blocks.isEmpty()) {
            throw new IllegalArgumentException("Progression produced zero .cps blocks");
        }

        int totalTicks = usedBeats * CpsGenerator.TICKS_PER_BEAT;
        int pageZoom = CpsPage.zoomFor(totalTicks);
        CpsDocument doc = new CpsDocument(styleId, clampedBpm, List.copyOf(blocks), List.of(), pageZoom);
        byte[] bytes = CpsWriter.write(doc);
        assertPureAscii(bytes);

        String rawTitle = progression.title() + " " + progression.tonalCenter().keyDisplayName();
        String title = CpTitles.sanitize(rawTitle);
        PlayedForm form = PlayedForm.from(doc);
        Integer moneyNote = progression.mode().moneyNotePitch(progression.tonalCenter()).semitone();

        return new CompiledJamVamp(
                progression,
                title,
                bytes,
                form,
                styleId,
                clampedBpm,
                beatsPerChord,
                pageZoom,
                moneyNote
        );
    }

    private static void assertPureAscii(byte[] cps) {
        for (byte b : cps) {
            if (b < 0) {
                throw new IllegalStateException("Generated .cps contains non-ASCII byte");
            }
        }
    }
}
