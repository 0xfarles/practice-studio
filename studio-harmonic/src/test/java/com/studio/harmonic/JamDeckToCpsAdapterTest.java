package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.corpus.ChordParser;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.jamdeck.core.model.ChordQuality;
import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.Progression;
import com.javabot.jamhunter.model.ChordType;

class JamDeckToCpsAdapterTest {

    @Test
    void everyJamDeckQualityMapsToVerifiedCpsChordType() {
        for (ChordQuality q : ChordQuality.values()) {
            ChordType mapped = HarmonicAdapters.toCpsChordType(q);
            assertTrue(mapped.isCpsMappable(), "Unmappable ChordType for " + q + ": " + mapped);
        }
    }

    @Test
    void compilesJamDeckProgressionToPureAsciiCpsAndRoundTripsPlayedForm() {
        ProgressionCorpus fallback = ProgressionCorpus.loadBuiltInFallback();
        Progression prog = ChordParser.parse("Am7 D7 Gmaj7 Em7", MusicalMode.DORIAN, fallback);

        JamDeckToCpsAdapter.CompiledJamVamp compiled = JamDeckToCpsAdapter.compile(prog, 240, 104, 4);

        String cpsText = new String(compiled.cpsBytes(), StandardCharsets.US_ASCII);
        assertTrue(cpsText.contains("style=240\r\n"));
        assertTrue(cpsText.contains("bpm=104\r\n"));
        assertEquals(4, compiled.playedForm().chords().size());
        assertEquals(4, compiled.playedForm().bars());
        assertEquals(List.of("Am7", "D7", "GM7", "Em7"),
                compiled.playedForm().chords().stream().map(c -> c.symbol()).toList());
        assertEquals(8, compiled.pageZoom());
    }
}
