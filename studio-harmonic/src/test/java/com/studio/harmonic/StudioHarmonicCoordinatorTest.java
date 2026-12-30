package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jamdeck.core.corpus.ChordParser;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.Progression;
import com.javabot.cp.api.FakeChordPulseApi;
import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.realloops.FakePcmAudioSink;
import com.studio.harmonic.realloops.RealLoopAudioDecoderTest;
import com.studio.harmonic.realloops.RealLoopChordParser;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.harmonic.realloops.WavSectionLooperEngine;

class StudioHarmonicCoordinatorTest {

    @TempDir
    Path tempDir;

    @Test
    void enforcesStrictMutualExclusionBetweenChordPulseAndRealLoops() throws Exception {
        Path gWav = tempDir.resolve("g.wav");
        Path oWav = tempDir.resolve("o.wav");
        RealLoopAudioDecoderTest.writePcm16Wav(gWav, 48_000, 2, 4096, 0.3f);
        RealLoopAudioDecoderTest.writePcm16Wav(oWav, 48_000, 2, 4096, 0.2f);

        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        RealLoopSection secA = new RealLoopSection("A", "A Section", 1, "groove", 0.5, gWav, oWav, false,
                List.of(new RealLoopChord(0, 0, 4, "Emaj7", emaj7)));
        RealLoopTrack track = new RealLoopTrack("t1", "Real Groove", "Elevated", "", "B", "Ionian", 115.0, 4,
                List.of(), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, gWav, List.of(secA));

        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakePcmAudioSink sink = new FakePcmAudioSink();
        AudiationController audiation = new AudiationController();

        List<StudioEvent.HarmonicEngineChangedEvent> engineEvents = new ArrayList<>();
        List<StudioEvent.TransportStateEvent> transportEvents = new ArrayList<>();

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             HarmonicBridgeService cp = new HarmonicBridgeService(
                     cpApi, bus, Runnable::run, System::nanoTime, audiation,
                     0L, false, false, 120L, false, 0.70, true);
             WavSectionLooperEngine looper = new WavSectionLooperEngine(
                     sink, bus, System::nanoTime, audiation, "System Default",
                     StemMixMode.GUITAR_PLUS_KEYS, 0.0, true);
             StudioHarmonicCoordinator coord = new StudioHarmonicCoordinator(
                     cp, looper, audiation, bus, System::nanoTime)) {

            bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.SYNC, engineEvents::add);
            bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, transportEvents::add);

            // 1. Start in ChordPulse mode playing a Jam Deck vamp
            Progression prog = ChordParser.parse("Am D", MusicalMode.DORIAN, ProgressionCorpus.loadBuiltInFallback());
            coord.loadJamDeckProgression(prog, 0, 110, 4, true);
            coord.awaitChordPulseIdle();
            assertFalse(coord.isRealLoopsActive());
            assertTrue(cpApi.status().isPlaying());

            // 2. Load a Real Loop track -> stops ChordPulse and suppresses ChordPulse bus events!
            coord.loadRealLoopTrack(track, true);
            coord.awaitChordPulseIdle();
            assertTrue(coord.isRealLoopsActive());
            assertFalse(cpApi.status().isPlaying(), "ChordPulse must be stopped when Real Loops takes over");
            assertTrue(looper.isPlaying());
            assertTrue(cp.isEventsSuppressed(), "ChordPulse polling must be suppressed while Real Loops is active");
            assertEquals(HarmonicSource.REAL_STEM_LOOPER,
                    engineEvents.get(engineEvents.size() - 1).activeSource());

            // Simulate a stray ChordPulse command/poll reply while Real Loops is active -> ZERO transport clobber!
            int transportCountBefore = transportEvents.size();
            cp.setTempo(105);
            coord.awaitChordPulseIdle();
            assertEquals(transportCountBefore, transportEvents.size(),
                    "Suppressed ChordPulse driver replies must NOT emit TransportStateEvent during Real Loops");

            // 3. Push a Jam Deck vamp -> stops Real Loops and cleanly restores ChordPulse!
            coord.loadJamDeckProgression(prog, 0, 112, 4, true);
            coord.awaitChordPulseIdle();
            assertFalse(coord.isRealLoopsActive());
            assertFalse(looper.isPlaying(), "Real Loops audio must stop when ChordPulse takes over");
            assertFalse(cp.isEventsSuppressed());
            assertTrue(looper.isEventsSuppressed());
            assertTrue(cpApi.status().isPlaying());
        }
    }
}
