package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

class WavSectionLooperEngineTest {

    @TempDir
    Path tempDir;

    @Test
    void loopsIndefinitelySwitchesQueuedSectionOnExactBeat1AndMixesStemsLive() throws Exception {
        // Short synthetic 2-section track: 1 bar = 4 beats = 4096 frames (8 chunks of 512)
        int secFrames = 4096;
        float[] gA = constantStereo(secFrames, 0.40f);
        float[] oA = constantStereo(secFrames, 0.20f);
        float[] gB = constantStereo(secFrames, 0.60f);
        float[] oB = constantStereo(secFrames, 0.10f);

        Path dummy = tempDir.resolve("dummy.wav");
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 2);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 0, 2, 2);
        ActiveChord bAdd11 = RealLoopChordParser.parseChord("Badd11", 3, 0, 0, 4);

        RealLoopSection secA = new RealLoopSection("A", "A Section", 1, "groove", 0.45, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, 2, "Emaj7", emaj7), new RealLoopChord(0, 2, 2, "G#m", gsm)));
        RealLoopSection secB = new RealLoopSection("B", "B Section", 1, "peak", 0.85, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, 4, "Badd11", bAdd11)));

        RealLoopTrack track = new RealLoopTrack(
                "test_track", "Test Groove", "Test", "", "B", "Ionian", 120.0, 4,
                List.of("groove"), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, dummy, List.of(secA, secB));

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        AudiationController audiation = new AudiationController();

        List<StudioEvent.SectionQueuedEvent> queuedEvents = new ArrayList<>();
        List<StudioEvent.SectionChangedEvent> changedEvents = new ArrayList<>();
        List<StudioEvent.ChordChangedEvent> chordEvents = new ArrayList<>();

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, bus, clock::get, audiation, "BlackHole 2ch",
                     StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {

            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.SYNC, queuedEvents::add);
            bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, changedEvents::add);
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, chordEvents::add);

            engine.loadPreDecodedTrack(track, List.of(
                    new LoadedSectionAudio(secA, secFrames, gA, oA),
                    new LoadedSectionAudio(secB, secFrames, gB, oB)
            ), true);

            assertEquals(0, engine.activeSectionIndex());
            assertEquals("Emaj7", chordEvents.get(chordEvents.size() - 1).current().symbol());

            // Pump 12 chunks (1.5 full loops of Section A with nothing queued -> loops Section A indefinitely!)
            for (int i = 0; i < 12; i++) {
                engine.pumpOneChunkForTest();
                engine.pollPlayheadTick();
            }
            assertEquals(0, engine.activeSectionIndex(), "Must stay on Section A indefinitely when nothing queued");
            assertTrue(chordEvents.stream().anyMatch(e -> e.current().symbol().equals("G#m")),
                    "Should transition from Emaj7 -> G#m at beat 2");

            // Test live stem-mix ramp: Guitar+Keys (~0.60) -> Keys Only (~0.20)
            double peakBoth = sink.lastChunkPeak();
            engine.setStemMixMode(StemMixMode.KEYS_ONLY);
            engine.pumpOneChunkForTest(); // 10 ms ramp completes
            engine.pumpOneChunkForTest(); // steady state at Keys Only
            double peakKeysOnly = sink.lastChunkPeak();
            assertTrue(peakKeysOnly < peakBoth * 0.5,
                    "Keys Only peak (" + peakKeysOnly + ") should drop well below Gtr+Keys (" + peakBoth + ")");

            // Queue Section B mid-loop: Pre-Swell event fires immediately, still on Section A until boundary!
            engine.queueSection(1);
            assertEquals(1, queuedEvents.size());
            assertEquals(1, queuedEvents.get(0).queuedSectionIndex());
            assertTrue(queuedEvents.get(0).preSwellEnabled());
            assertEquals(0, engine.activeSectionIndex());

            // Pump remaining 2 chunks to cross exact Beat-1 frame boundary -> Section B becomes active!
            engine.pumpOneChunkForTest();
            engine.pumpOneChunkForTest();
            engine.pumpOneChunkForTest();
            engine.pollPlayheadTick();

            assertEquals(1, engine.activeSectionIndex(), "Should switch to Section B on exact loop wrap");
            assertNull(engine.queuedSectionIndex());
            StudioEvent.SectionChangedEvent switched = changedEvents.get(changedEvents.size() - 1);
            assertEquals(1, switched.activeSectionIndex());
            assertTrue(switched.preSwellAlreadyFired(), "Pre-Swell already fired on queue");
            assertEquals("Badd11", chordEvents.get(chordEvents.size() - 1).current().symbol());

            // Live primary A2A Send device switch while playing must reopen sink on new device!
            engine.setAudioDevice("System Default");
            assertEquals("System Default", engine.audioDevice());
            assertEquals("System Default", sink.activeDeviceName());
            assertTrue(engine.isPlaying());

            // Immediate cut back to Section A
            engine.switchSectionNow(0);
            assertEquals(0, engine.activeSectionIndex());
            assertTrue(changedEvents.get(changedEvents.size() - 1).immediateCut());
        }
    }

    @Test
    void beat1BarBoundaryTempoSwapMultiSectionPreStretchAndDualBusMonitorStayLocked() throws Exception {
        // 2-bar sections @ 120 BPM = 2 * 4 * 0.5 s * 48000 = 192,000 frames (Bar 1 starts at 96,000)
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(2, 4, 120.0);
        float[] gA = constantStereo(nativeFrames, 0.50f);
        float[] oA = constantStereo(nativeFrames, 0.30f);
        float[] gB = constantStereo(nativeFrames, 0.45f);
        float[] oB = constantStereo(nativeFrames, 0.25f);

        Path dummy = tempDir.resolve("dummy2.wav");
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 1, 0, 4);
        ActiveChord bAdd11 = RealLoopChordParser.parseChord("Badd11", 3, 0, 0, 8);

        RealLoopSection secA = new RealLoopSection("A", "A Section", 2, "groove", 0.45, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, 4, "Emaj7", emaj7), new RealLoopChord(1, 0, 4, "G#m", gsm)));
        RealLoopSection secB = new RealLoopSection("B", "B Section", 2, "peak", 0.85, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, 8, "Badd11", bAdd11)));

        RealLoopTrack track = new RealLoopTrack(
                "tempo_track", "Tempo Groove", "Test", "", "B", "Ionian", 120.0, 4,
                List.of("groove"), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, dummy, List.of(secA, secB));

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink a2aSink = new FakePcmAudioSink(
                clock::get, false, List.of("System Default", "BlackHole 2ch", "MacBook Pro Speakers"));
        FakePcmAudioSink monitorSink = new FakePcmAudioSink(
                clock::get, false, List.of("System Default", "BlackHole 2ch", "MacBook Pro Speakers"));
        MonitorBusPumper monitorBus = new MonitorBusPumper(
                monitorSink, "BlackHole 2ch", "MacBook Pro Speakers", -12.0, false, false);
        LoopStretchManager stretchMgr = new LoopStretchManager(new FakeLoopTimeStretcher());

        List<StudioEvent.BeatTickEvent> beats = new ArrayList<>();
        List<StudioEvent.LoopTempoStateEvent> tempoEvents = new ArrayList<>();

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     a2aSink, monitorBus, stretchMgr, bus, clock::get, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {

            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, beats::add);
            bus.subscribe(StudioEvent.LoopTempoStateEvent.class, DeliveryMode.SYNC, tempoEvents::add);

            engine.loadPreDecodedTrack(track, List.of(
                    new LoadedSectionAudio(secA, nativeFrames, gA, oA),
                    new LoadedSectionAudio(secB, nativeFrames, gB, oB)
            ), true);

            // Pump 40 chunks into Bar 0 (~20,480 frames < 96,000 Bar-1 boundary)
            for (int i = 0; i < 40; i++) {
                engine.pumpOneChunkForTest();
                monitorBus.pumpOneChunkForTest();
            }
            assertTrue(a2aSink.lastChunkPeak() > 0.70, "Primary A2A Send stays hot at ~0 dB");
            assertTrue(monitorSink.lastChunkPeak() > 0.15 && monitorSink.lastChunkPeak() < 0.30,
                    "Room Monitor receives independent -12 dB level");

            // Request +10% BPM stretch (120 -> 132 BPM) mid-Bar-0
            double clamped = engine.requestTargetBpm(132.0);
            assertEquals(132.0, clamped, 1e-6);
            engine.awaitStretchIdle();

            // Must NOT swap mid-bar! Active BPM stays 120 until exact Bar 1 Beat 1
            assertEquals(120.0, engine.activeBpm(), 1e-6, "Must defer BPM swap until Beat 1 of next bar");

            // Pump across Bar 1 Beat 1 (frame 96,000 = chunk 187.5 -> pump 155 more chunks = 195 total)
            for (int i = 0; i < 155; i++) {
                engine.pumpOneChunkForTest();
                monitorBus.pumpOneChunkForTest();
            }
            engine.pollPlayheadTick();

            assertEquals(132.0, engine.activeBpm(), 1e-6, "Active BPM must swap atomically at Bar 1 Beat 1");
            StudioEvent.BeatTickEvent latestBeat = beats.get(beats.size() - 1);
            assertEquals(132, latestBeat.bpm(), "BeatTickEvent must report updated audible 132 BPM");
            assertEquals(1, latestBeat.barIndex(), "Playhead must stay sample-locked in Bar 1 after swap");

            // Queue Section B and finish Bar 1 -> Section B enters ALREADY stretched at 132 BPM!
            engine.queueSection(1);
            for (int i = 0; i < 200; i++) {
                engine.pumpOneChunkForTest();
                monitorBus.pumpOneChunkForTest();
            }
            engine.pollPlayheadTick();
            assertEquals(1, engine.activeSectionIndex());
            assertEquals(132.0, engine.activeBpm(), 1e-6,
                    "Pre-stretched Section B must enter at 132 BPM without snapping back to native 120");

            // Ghost Mute (toggleGhostAnchor) silences Room Monitor while A2A Send stays hot!
            engine.toggleGhostAnchor();
            assertTrue(engine.isMonitorMuted());
            for (int i = 0; i < 4; i++) {
                engine.pumpOneChunkForTest();
                monitorBus.pumpOneChunkForTest();
            }
            assertEquals(0.0, monitorSink.lastChunkPeak(), 1e-4, "Room Monitor muted via Ghost Mute");
            assertTrue(a2aSink.lastChunkPeak() > 0.60, "Primary A2A Send must remain hot while Monitor muted");
            assertTrue(tempoEvents.stream().anyMatch(e -> Math.abs(e.activeBpm() - 132.0) < 0.05));
        }
    }

    private static float[] constantStereo(int frames, float val) {
        float[] buf = new float[frames * 2];
        Arrays.fill(buf, val);
        return buf;
    }
}
