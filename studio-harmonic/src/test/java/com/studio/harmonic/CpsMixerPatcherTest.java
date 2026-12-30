package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.corpus.ChordParser;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.Progression;
import com.javabot.cp.api.CpFader;
import com.javabot.cp.api.FakeChordPulseApi;

class CpsMixerPatcherTest {

    @Test
    void patchesGhostAnchorHeaderPreservingAsciiCrlfAndAppliesInChordPulse() {
        Progression prog = ChordParser.parse("Em7 A7", MusicalMode.DORIAN, ProgressionCorpus.loadBuiltInFallback());
        byte[] base = JamDeckToCpsAdapter.compile(prog, 240, 106, 4).cpsBytes();

        byte[] patched = CpsMixerPatcher.applyGhostAnchor(base, 0.70);
        String text = new String(patched, StandardCharsets.US_ASCII);

        assertTrue(text.contains("volDrums=0\r\n"));
        assertTrue(text.contains("volBass=0\r\n"));
        assertTrue(text.contains("volChords=0.700\r\n"));
        assertTrue(text.contains("<chord page 0>\r\n"));

        FakeChordPulseApi fake = new FakeChordPulseApi();
        fake.loadText(patched, "GhostTest", true);
        Map<CpFader, Double> mix = fake.mixerNow();
        assertEquals(0.0, mix.get(CpFader.DRUMS), 1e-6);
        assertEquals(0.0, mix.get(CpFader.BASS), 1e-6);
        assertEquals(0.70, mix.get(CpFader.CHORDS), 1e-3);
    }
}
