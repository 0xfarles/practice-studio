package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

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
    void liveClockDrivesChordsAndBothBusesUntilAFileTakesOver() throws Exception {
        Path file = tempDir.resolve("pad.wav");
        var section = new RealLoopSection("A", "Live", 4, "", null, null, file, true, List.of(
                new RealLoopChord(0, 0, 8, "Am7", RealLoopChordParser.parseChord("Am7", null, 0, 0, 8)),
                new RealLoopChord(2, 0, 8, "D9", RealLoopChordParser.parseChord("D9", null, 2, 0, 8))));
        var track = new RealLoopTrack("live", "Live", "", "", "A", "Dorian", 120, 4,
                List.of(), StemMixMode.KEYS_ONLY, "", tempDir, null, List.of(section));
        var source = new RealLoopAudioDecoder.LiveBed() {
            int frames;
            public void renderStereo(float[] stereo, int count) {
                Arrays.fill(stereo, 0.25f);
                frames += count;
            }
            public void rewind() { frames = 0; }
            public double beat() { return frames / 32_000.0; }
            public double bpm() { return 90; }
            public double targetBpm() { return 88; }
        };
        var devices = List.of("Send", "Room");
        var primary = new FakePcmAudioSink(System::nanoTime, false, devices);
        var room = new FakePcmAudioSink(System::nanoTime, false, devices);
        var monitor = new MonitorBusPumper(room, "Send", "Room", 0, false, false);
        var chords = new ArrayList<StudioEvent.ChordChangedEvent>();
        var ticks = new ArrayList<StudioEvent.BeatTickEvent>();
        try (var bus = new StudioEventBus(Runnable::run);
             var looper = new WavSectionLooperEngine(primary, monitor, null, bus, System::nanoTime,
                     new AudiationController(), "Send", StemMixMode.KEYS_ONLY, 0, true, false)) {
            looper.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, chords::add);
            bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, ticks::add);
            looper.loadPreDecodedTrack(track, List.of(LoadedSectionAudio.live(section, source)), true);
            assertTrue(looper.isLiveBed());
            assertEquals(88, looper.requestTargetBpm(132));
            looper.queueSection(0);
            assertNull(looper.queuedSectionIndex());
            for (int i = 0; i < 499; i++) {
                looper.pumpOneChunkForTest();
                monitor.pumpOneChunkForTest();
                if (i == 100) {
                    assertTrue(room.lastChunkPeak() > 0.2);
                    looper.setMonitorMuted(true);
                }
            }
            looper.pollPlayheadTick();
            assertEquals("Am7", chords.getLast().current().symbol());
            assertEquals(0, room.lastChunkPeak(), 1e-4);
            assertTrue(primary.lastChunkPeak() > 0.2);
            looper.pumpOneChunkForTest(); // 500 × 512 = 8 beats at 90 BPM
            looper.pollPlayheadTick();
            assertEquals("D9", chords.getLast().current().symbol());
            assertEquals(2, ticks.getLast().barIndex());
            assertEquals(90, looper.currentBpm());
            looper.stop();
            assertEquals(0, looper.pumpOneChunkForTest());
            assertEquals(8, source.beat());
            looper.playFromStart();
            assertEquals(0, source.beat());
            assertEquals("Am7", chords.getLast().current().symbol());
            looper.loadPreDecodedTrack(track, List.of(
                    new LoadedSectionAudio(section, 4096, null, constantStereo(4096, 0.1f))), true);
            looper.pumpOneChunkForTest();
            assertFalse(looper.isLiveBed());
            assertEquals(120, looper.currentBpm());
            assertEquals(0, source.beat());
        }
    }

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

    @Test
    void secondTrackLoadRebasesPlayheadEpochToRunningSinkPosition() throws Exception {
        // B1: 1-bar section @ 120 BPM = 4 beats = 96,000 frames -> exactly 24,000 frames/beat
        int secFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, 120.0);
        assertEquals(96_000, secFrames);

        RealLoopTrack trackA = singleSectionTrack("track_a", "Track A", 1, 120.0);
        RealLoopTrack trackB = singleSectionTrack("track_b", "Track B", 1, 120.0);
        LoadedSectionAudio audioA = new LoadedSectionAudio(
                trackA.sections().get(0), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));
        LoadedSectionAudio audioB = new LoadedSectionAudio(
                trackB.sections().get(0), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        List<StudioEvent.BeatTickEvent> beats = new ArrayList<>();

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, bus, clock::get, new AudiationController(), "BlackHole 2ch",
                     StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, beats::add);

            // Load track A and play 51,200 frames (100 chunks of 512)
            engine.loadPreDecodedTrack(trackA, List.of(audioA), true);
            for (int i = 0; i < 100; i++) {
                engine.pumpOneChunkForTest();
            }
            engine.pollPlayheadTick();
            StudioEvent.BeatTickEvent tickA = beats.get(beats.size() - 1);
            assertEquals(0, tickA.barIndex());
            assertEquals(2, tickA.beatInBar());
            assertEquals(51_200.0 / 24_000.0 - 2.0, tickA.beatFraction(), 1e-3);

            // Load track B (sink stays open with running counter at 51,200) and play 5,120 frames (10 chunks)
            engine.loadPreDecodedTrack(trackB, List.of(audioB), true);
            for (int i = 0; i < 10; i++) {
                engine.pumpOneChunkForTest();
            }
            engine.pollPlayheadTick();
            StudioEvent.BeatTickEvent tickB = beats.get(beats.size() - 1);
            double beatPosB = tickB.barIndex() * 4.0 + tickB.beatInBar() + tickB.beatFraction();
            assertEquals(5_120.0 / 24_000.0, beatPosB, 1e-3,
                    "After loading track B and playing 5,120 frames, playhead must be at beat 0.213");
        }
    }

    @Test
    void latePumpWriteAfterStopIsFlushedAndRebasedBeforeNextPlay() throws Exception {
        // B4 (INFERRED reproduction): pump releases stateLock, stop() runs and flushes, then pump's
        // late writePcm16 puts 512 stale frames into the stopped sink before the next play().
        int secFrames = PaddedWrapStretcher.computeTargetFrames(1, 4, 120.0); // 96,000 frames (24,000/beat)
        RealLoopTrack track = singleSectionTrack("track_b4", "Track B4", 1, 120.0);
        LoadedSectionAudio audio = new LoadedSectionAudio(
                track.sections().get(0), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));

        CountDownLatch enteredWrite = new CountDownLatch(1);
        CountDownLatch allowLateWrite = new CountDownLatch(1);
        AtomicBoolean interceptNextWrite = new AtomicBoolean(false);
        AtomicInteger staleFramesQueuedWhileStopped = new AtomicInteger(0);
        AtomicLong writtenFrames = new AtomicLong(0L);
        AtomicLong audibleFrames = new AtomicLong(0L);
        AtomicBoolean running = new AtomicBoolean(false);

        PcmAudioSink bufferedSink = new PcmAudioSink() {
            @Override
            public void open(String deviceName, int sampleRate, int channels, int bufferFrames) {
                writtenFrames.set(0L);
                audibleFrames.set(0L);
                staleFramesQueuedWhileStopped.set(0);
            }

            @Override
            public void start() {
                running.set(true);
                // Any stale frames left unflushed in the line buffer play immediately on start!
                int stale = staleFramesQueuedWhileStopped.getAndSet(0);
                if (stale > 0) {
                    audibleFrames.addAndGet(stale);
                }
            }

            @Override
            public void stop() {
                running.set(false);
            }

            @Override
            public void flush() {
                staleFramesQueuedWhileStopped.set(0);
                audibleFrames.set(writtenFrames.get());
            }

            @Override
            public int writePcm16(byte[] pcmBytes, int offset, int length) {
                if (interceptNextWrite.compareAndSet(true, false)) {
                    enteredWrite.countDown();
                    try {
                        allowLateWrite.await(2, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                int frames = length / 4;
                long total = writtenFrames.addAndGet(frames);
                if (running.get()) {
                    audibleFrames.set(total);
                } else {
                    // Like JavaSound SourceDataLine, writing to a stopped open line queues frames in the buffer
                    staleFramesQueuedWhileStopped.addAndGet(frames);
                }
                return length;
            }

            @Override
            public long audibleFramePosition() {
                return audibleFrames.get();
            }

            @Override
            public String activeDeviceName() {
                return "BlackHole 2ch";
            }

            @Override
            public List<String> listOutputDevices() {
                return List.of("System Default", "BlackHole 2ch");
            }

            @Override
            public void close() {
                running.set(false);
            }
        };

        AtomicLong clock = new AtomicLong(1_000_000L);
        List<StudioEvent.BeatTickEvent> beats = new ArrayList<>();
        ExecutorService exec = Executors.newSingleThreadExecutor();
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     bufferedSink, bus, clock::get, new AudiationController(), "BlackHole 2ch",
                     StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, beats::add);
            engine.loadPreDecodedTrack(track, List.of(audio), true);

            // Pump 10 normal chunks (5,120 frames)
            for (int i = 0; i < 10; i++) {
                engine.pumpOneChunkForTest();
            }

            // Pump 11th chunk on background thread, pausing right inside writePcm16 after stateLock release
            interceptNextWrite.set(true);
            Future<Integer> latePump = exec.submit(engine::pumpOneChunkForTest);
            assertTrue(enteredWrite.await(2, TimeUnit.SECONDS));

            // Stop runs while late pump is between stateLock release and writePcm16
            engine.stop();
            allowLateWrite.countDown();
            assertEquals(WavSectionLooperEngine.CHUNK_FRAMES, latePump.get(2, TimeUnit.SECONDS));
            assertEquals(512, staleFramesQueuedWhileStopped.get(), "Late write queued 512 stale frames while stopped");

            // Resume playback: play() must flush stale frames and rebase writtenLineFrames before start()
            engine.play();
            engine.pollPlayheadTick();
            StudioEvent.BeatTickEvent resumed = beats.get(beats.size() - 1);
            double resumedBeat = resumed.barIndex() * 4.0 + resumed.beatInBar() + resumed.beatFraction();
            // Engine rendered 11 chunks (5,632 frames); playhead on resume must be at 5,632 / 24,000, NOT 6,144 / 24,000!
            assertEquals(5_632.0 / 24_000.0, resumedBeat, 1e-4,
                    "Playhead after stop/play must not lead by the 512-frame late write");
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void pendingTempoSwapSurvivesQueuedSectionSwitchAndReturnsAtNewTempo() throws Exception {
        // B2: Stage pending swap for A, queue B, pump through wrap, queue A, pump through wrap -> A at new tempo!
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(2, 4, 120.0); // 192,000 frames (bar 1 @ 96,000)
        RealLoopTrack track = twoSectionTrack("b2_track", "B2 Track", 2, 120.0);
        LoadedSectionAudio audioA = new LoadedSectionAudio(
                track.sections().get(0), nativeFrames, constantStereo(nativeFrames, 0.5f), constantStereo(nativeFrames, 0.3f));
        LoadedSectionAudio audioB = new LoadedSectionAudio(
                track.sections().get(1), nativeFrames, constantStereo(nativeFrames, 0.4f), constantStereo(nativeFrames, 0.2f));

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        LoopStretchManager stretchMgr = new LoopStretchManager(new FakeLoopTimeStretcher());

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, null, stretchMgr, bus, clock::get, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            engine.loadPreDecodedTrack(track, List.of(audioA, audioB), true);

            // Advance into A's last bar (bar 1: frame 102,400 > 96,000) so the next bar line IS the loop wrap
            for (int i = 0; i < 200; i++) {
                engine.pumpOneChunkForTest();
            }
            assertEquals(0, engine.activeSectionIndex());

            // Request 132 BPM -> stages pendingActiveSwap for A and installs stretched B immediately
            engine.requestTargetBpm(132.0);
            engine.awaitStretchIdle();
            assertEquals(120.0, engine.activeBpm(), 1e-6);

            // Queue B before the wrap and pump through A's wrap into B
            engine.queueSection(1);
            for (int i = 0; i < 200; i++) {
                engine.pumpOneChunkForTest();
            }
            assertEquals(1, engine.activeSectionIndex());
            assertEquals(132.0, engine.activeBpm(), 1e-6);

            // Queue A and pump through B's wrap back into A
            engine.queueSection(0);
            for (int i = 0; i < 400; i++) {
                engine.pumpOneChunkForTest();
            }
            assertEquals(0, engine.activeSectionIndex());
            assertEquals(132.0, engine.activeBpm(), 1e-6,
                    "Returning to Section A after a queued switch must play A at the new 132 BPM");
        }
    }

    @Test
    void pendingTempoSwapSurvivesImmediateSwitchSectionNow() throws Exception {
        // B3: Stage pending swap for A, call switchSectionNow(0) -> A plays at new tempo!
        int nativeFrames = PaddedWrapStretcher.computeTargetFrames(2, 4, 120.0);
        RealLoopTrack track = twoSectionTrack("b3_track", "B3 Track", 2, 120.0);
        LoadedSectionAudio audioA = new LoadedSectionAudio(
                track.sections().get(0), nativeFrames, constantStereo(nativeFrames, 0.5f), constantStereo(nativeFrames, 0.3f));
        LoadedSectionAudio audioB = new LoadedSectionAudio(
                track.sections().get(1), nativeFrames, constantStereo(nativeFrames, 0.4f), constantStereo(nativeFrames, 0.2f));

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        LoopStretchManager stretchMgr = new LoopStretchManager(new FakeLoopTimeStretcher());

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, null, stretchMgr, bus, clock::get, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            engine.loadPreDecodedTrack(track, List.of(audioA, audioB), true);

            for (int i = 0; i < 10; i++) {
                engine.pumpOneChunkForTest();
            }
            engine.requestTargetBpm(132.0);
            engine.awaitStretchIdle();
            assertEquals(120.0, engine.activeBpm(), 1e-6);

            engine.switchSectionNow(0);
            assertEquals(0, engine.activeSectionIndex());
            assertEquals(132.0, engine.activeBpm(), 1e-6,
                    "switchSectionNow(A) must install A's pending tempo swap rather than dropping it");
        }
    }

    @Test
    void zeroWriteSinkBacksOffAndStopsTransportWithAudioOutputLost() throws Exception {
        // B5: Fake sink returning 0 must not spin the pump and must stop transport after ~200 ms
        int secFrames = 4096;
        RealLoopTrack track = singleSectionTrack("b5_track", "B5 Track", 1, 120.0);
        LoadedSectionAudio audio = new LoadedSectionAudio(
                track.sections().get(0), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));

        AtomicInteger writeCalls = new AtomicInteger(0);
        PcmAudioSink zeroWriteSink = new PcmAudioSink() {
            @Override public void open(String d, int sr, int ch, int buf) { }
            @Override public void start() { }
            @Override public void stop() { }
            @Override public void flush() { }
            @Override public int writePcm16(byte[] pcmBytes, int offset, int length) {
                writeCalls.incrementAndGet();
                return 0;
            }
            @Override public long audibleFramePosition() { return 0L; }
            @Override public String activeDeviceName() { return "Dead Device"; }
            @Override public List<String> listOutputDevices() { return List.of("System Default", "Dead Device"); }
            @Override public void close() { }
        };

        CountDownLatch stoppedLatch = new CountDownLatch(1);
        AtomicReference<String> stoppedStatus = new AtomicReference<>("");

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     zeroWriteSink, null, null, bus, System::nanoTime, new AudiationController(),
                     "Dead Device", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, true)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, ev -> {
                if (!ev.playing() && ev.statusMessage().toLowerCase().contains("audio output lost")) {
                    stoppedStatus.set(ev.statusMessage());
                    stoppedLatch.countDown();
                }
            });

            engine.loadPreDecodedTrack(track, List.of(audio), true);

            assertTrue(stoppedLatch.await(1500, TimeUnit.MILLISECONDS),
                    "Engine must stop transport after ~200 ms of zero-progress writes (writeCalls=" + writeCalls.get() + ")");
            assertFalse(engine.isPlaying(), "Transport must be stopped after audio output is lost");
            assertTrue(stoppedStatus.get().toLowerCase().contains("audio output lost"),
                    "Status message should mention audio output lost: " + stoppedStatus.get());
            assertTrue(writeCalls.get() < 150,
                    "Pump must back off (~5 ms) rather than spinning at CPU speed (writeCalls=" + writeCalls.get() + ")");
        }
    }

    @Test
    void deviceOpenFailurePublishesTransportEventOutsideStateLock() throws Exception {
        // B6: play() device-open failure path must not hold stateLock when publishing TransportStateEvent
        int secFrames = 4096;
        RealLoopTrack track = singleSectionTrack("b6_track", "B6 Track", 1, 120.0);
        LoadedSectionAudio audio = new LoadedSectionAudio(
                track.sections().get(0), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));

        PcmAudioSink failingSink = new PcmAudioSink() {
            @Override public void open(String d, int sr, int ch, int buf) throws IOException {
                throw new IOException("Simulated device missing");
            }
            @Override public void start() { }
            @Override public void stop() { }
            @Override public void flush() { }
            @Override public int writePcm16(byte[] pcmBytes, int offset, int length) { return 0; }
            @Override public long audibleFramePosition() { return 0L; }
            @Override public String activeDeviceName() { return "Missing Device"; }
            @Override public List<String> listOutputDevices() { return List.of("System Default"); }
            @Override public void close() { }
        };

        ExecutorService probeExec = Executors.newSingleThreadExecutor();
        AtomicBoolean sawFailureEvent = new AtomicBoolean(false);
        AtomicBoolean lockWasFreeDuringPublish = new AtomicBoolean(false);

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     failingSink, bus, System::nanoTime, new AudiationController(),
                     "Missing Device", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            engine.loadPreDecodedTrack(track, List.of(audio), false);

            bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, ev -> {
                if (ev.statusMessage().contains("Audio output error")) {
                    sawFailureEvent.set(true);
                    Future<Boolean> probe = probeExec.submit(engine::isPlaying);
                    try {
                        probe.get(300, TimeUnit.MILLISECONDS);
                        lockWasFreeDuringPublish.set(true);
                    } catch (Exception timedOut) {
                        lockWasFreeDuringPublish.set(false);
                    }
                }
            });

            engine.play();
            assertTrue(sawFailureEvent.get(), "Device-open failure must publish TransportStateEvent");
            assertTrue(lockWasFreeDuringPublish.get(),
                    "stateLock must NOT be held while publishing TransportStateEvent on device-open failure");
        } finally {
            probeExec.shutdownNow();
        }
    }

    @Test
    void pumpPublishedEventsNeverRunSyncSubscribersOnPumpThread() throws Exception {
        // B7: A SYNC subscriber of a pump-published event must never execute on studio-wav-looper
        int secFrames = 4096;
        RealLoopTrack track = twoSectionTrack("b7_track", "B7 Track", 1, 120.0);
        LoadedSectionAudio audioA = new LoadedSectionAudio(
                track.sections().get(0), secFrames, constantStereo(secFrames, 0.4f), constantStereo(secFrames, 0.2f));
        LoadedSectionAudio audioB = new LoadedSectionAudio(
                track.sections().get(1), secFrames, constantStereo(secFrames, 0.5f), constantStereo(secFrames, 0.1f));

        PcmAudioSink fastPacedSink = new PcmAudioSink() {
            private final AtomicLong frames = new AtomicLong();
            @Override public void open(String d, int sr, int ch, int buf) { frames.set(0); }
            @Override public void start() { }
            @Override public void stop() { }
            @Override public void flush() { }
            @Override public int writePcm16(byte[] pcmBytes, int offset, int length) {
                try { Thread.sleep(1L); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                frames.addAndGet(length / 4);
                return length;
            }
            @Override public long audibleFramePosition() { return frames.get(); }
            @Override public String activeDeviceName() { return "BlackHole 2ch"; }
            @Override public List<String> listOutputDevices() { return List.of("System Default", "BlackHole 2ch"); }
            @Override public void close() { }
        };

        CountDownLatch switchedLatch = new CountDownLatch(1);
        AtomicReference<String> subscriberThreadName = new AtomicReference<>("");

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     fastPacedSink, null, null, bus, System::nanoTime, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, true)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, ev -> {
                if (!ev.immediateCut() && ev.activeSectionIndex() == 1) {
                    subscriberThreadName.set(Thread.currentThread().getName());
                    switchedLatch.countDown();
                }
            });

            engine.loadPreDecodedTrack(track, List.of(audioA, audioB), true);
            engine.queueSection(1);

            assertTrue(switchedLatch.await(2, TimeUnit.SECONDS), "Queued section switch should fire on pump");
            assertNotEquals("studio-wav-looper", subscriberThreadName.get(),
                    "SYNC subscriber of pump-published event must not run on the audio pump thread");
            assertEquals("studio-wav-looper-events", subscriberThreadName.get(),
                    "Default production relay should deliver pump events on the dedicated relay thread");
        }

        // Verify injectable inline relay works synchronously for deterministic tests
        AtomicReference<String> inlineThreadName = new AtomicReference<>("");
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine inlineEngine = new WavSectionLooperEngine(
                     new FakePcmAudioSink(System::nanoTime, false, List.of("System Default", "BlackHole 2ch")),
                     null, null, bus, System::nanoTime, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false, Runnable::run)) {
            inlineEngine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, ev -> {
                if (!ev.immediateCut() && ev.activeSectionIndex() == 1) {
                    inlineThreadName.set(Thread.currentThread().getName());
                }
            });
            inlineEngine.loadPreDecodedTrack(track, List.of(audioA, audioB), true);
            inlineEngine.queueSection(1);
            for (int i = 0; i < 10; i++) {
                inlineEngine.pumpOneChunkForTest();
            }
            assertEquals(Thread.currentThread().getName(), inlineThreadName.get(),
                    "Injected Runnable::run relay must deliver pump events inline on the test thread");
        }
    }

    @Test
    void pollPlayheadTickReadsAudiblePositionOnceAcrossEpochBoundary() throws Exception {
        // B8 (INFERRED reproduction): if audibleFramePosition advances across an epoch boundary between
        // two reads inside pollPlayheadTick, the tick pairs Section A's epoch with Section B's frame (0)
        // and flashes the wrong chord (Emaj7 instead of G#m / Badd11).
        int secFrames = 4096;
        RealLoopTrack track = twoSectionTrack("b8_track", "B8 Track", 1, 120.0);
        LoadedSectionAudio audioA = new LoadedSectionAudio(
                track.sections().get(0), secFrames, constantStereo(secFrames, 0.4f), constantStereo(secFrames, 0.2f));
        LoadedSectionAudio audioB = new LoadedSectionAudio(
                track.sections().get(1), secFrames, constantStereo(secFrames, 0.5f), constantStereo(secFrames, 0.1f));

        AtomicLong written = new AtomicLong(0L);
        AtomicBoolean stepAcrossBoundary = new AtomicBoolean(false);
        AtomicInteger boundaryReads = new AtomicInteger(0);

        PcmAudioSink steppingSink = new PcmAudioSink() {
            @Override public void open(String d, int sr, int ch, int buf) { written.set(0); }
            @Override public void start() { }
            @Override public void stop() { }
            @Override public void flush() { }
            @Override public int writePcm16(byte[] pcmBytes, int offset, int length) {
                written.addAndGet(length / 4);
                return length;
            }
            @Override public long audibleFramePosition() {
                if (stepAcrossBoundary.get()) {
                    int call = boundaryReads.incrementAndGet();
                    return call == 1 ? 4090L : 4100L;
                }
                return written.get();
            }
            @Override public String activeDeviceName() { return "BlackHole 2ch"; }
            @Override public List<String> listOutputDevices() { return List.of("System Default", "BlackHole 2ch"); }
            @Override public void close() { }
        };

        AtomicLong clock = new AtomicLong(1_000_000L);
        List<StudioEvent.BeatTickEvent> beats = new ArrayList<>();
        List<StudioEvent.ChordChangedEvent> chords = new ArrayList<>();

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     steppingSink, bus, clock::get, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, beats::add);
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, chords::add);

            engine.loadPreDecodedTrack(track, List.of(audioA, audioB), true);
            // Pump 6 chunks into Section A (3,072 frames -> chord G#m at beat 3.0)
            for (int i = 0; i < 6; i++) {
                engine.pumpOneChunkForTest();
            }
            engine.pollPlayheadTick();
            assertEquals("G#m", chords.get(chords.size() - 1).current().symbol());

            // Queue Section B and pump 3 chunks (total 4,608 frames -> Epoch 0 @ 0 [A], Epoch 1 @ 4096 [B])
            engine.queueSection(1);
            for (int i = 0; i < 3; i++) {
                engine.pumpOneChunkForTest();
            }

            // Arm stepping sink: 1st read returns 4090 (end of A), 2nd read returns 4100 (start of B)
            chords.clear();
            beats.clear();
            boundaryReads.set(0);
            stepAcrossBoundary.set(true);
            engine.pollPlayheadTick();

            assertEquals(1, boundaryReads.get(), "pollPlayheadTick must read audibleFramePosition exactly once");
            StudioEvent.BeatTickEvent tick = beats.get(beats.size() - 1);
            // At frame 4090 (Epoch 0, Section A), beat is 4090 / 1024 = 3.994 (beat 3, NOT beat 0!)
            assertEquals(3, tick.beatInBar(), "Tick at frame 4090 must remain at beat 3 of Section A, not wrap to beat 0");
            assertTrue(chords.isEmpty() || !"Emaj7".equals(chords.get(chords.size() - 1).current().symbol()),
                    "Tick must never flash Emaj7 (beat 0 of Section A) across the A->B epoch boundary");
        }
    }

    @Test
    void concurrentRequestTargetBpmCallsAlwaysReachFinalTarget() throws Exception {
        // B10 (INFERRED reproduction): two threads interleaving requestTargetBpm with distinct non-native BPMs
        // can leave targetBpm and LoopStretchManager's generation mismatched so the engine never reaches targetBpm.
        int nativeFrames = 4096;
        RealLoopTrack track = singleSectionTrack("b10_track", "B10 Track", 1, 120.0);
        LoadedSectionAudio audio = new LoadedSectionAudio(
                track.sections().get(0), nativeFrames, constantStereo(nativeFrames, 0.4f), constantStereo(nativeFrames, 0.2f));

        LoopTimeStretcher fastFakeStretcher = new FakeLoopTimeStretcher();

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try (LoopStretchManager stretchMgr = new LoopStretchManager(fastFakeStretcher);
             StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, null, stretchMgr, bus, clock::get, new AudiationController(),
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            engine.loadPreDecodedTrack(track, List.of(audio), false);

            // Run concurrent pairs of distinct uncached BPM requests from two threads, checking after each pair
            // that activeBpm converges to targetBpm once stretching settles.
            for (int round = 0; round < 2000; round++) {
                stretchMgr.onTrackLoaded("b10_round_" + round);
                double bpmA = 104.0 + (round % 15);
                double bpmB = 122.0 + (round % 15);
                CyclicBarrier start = new CyclicBarrier(2);
                Future<?> f1 = pool.submit(() -> {
                    try { start.await(1, TimeUnit.SECONDS); } catch (Exception ignored) { }
                    engine.requestTargetBpm(bpmA);
                });
                Future<?> f2 = pool.submit(() -> {
                    try { start.await(1, TimeUnit.SECONDS); } catch (Exception ignored) { }
                    engine.requestTargetBpm(bpmB);
                });
                f1.get(2, TimeUnit.SECONDS);
                f2.get(2, TimeUnit.SECONDS);
                engine.awaitStretchIdle();

                assertEquals(engine.targetBpm(), engine.activeBpm(), 0.05,
                        "Round " + round + ": engine wedged with activeBpm=" + engine.activeBpm()
                                + " != targetBpm=" + engine.targetBpm());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void crossSectionChordLookaheadResolvesQueuedNextChordIncludingOneChordVamps() throws Exception {
        int secFrames = 4096;
        RealLoopTrack track = twoSectionTrack("xsec_lookahead", "Cross Section Track", 1, 120.0);
        LoadedSectionAudio aAudio = new LoadedSectionAudio(
                track.sections().get(0), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));
        LoadedSectionAudio bAudio = new LoadedSectionAudio(
                track.sections().get(1), secFrames, constantStereo(secFrames, 0.3f), constantStereo(secFrames, 0.2f));

        AtomicLong clock = new AtomicLong(1_000_000L);
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        List<StudioEvent.ChordChangedEvent> chordEvents = new ArrayList<>();

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, bus, clock::get, new AudiationController(), "BlackHole 2ch",
                     StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, chordEvents::add);

            // Start directly on 1-chord vamp Section B (Badd11 only, next == null while unqueued)
            engine.loadPreDecodedTrack(track, List.of(aAudio, bAudio), true, 1);
            StudioEvent.ChordChangedEvent initial = chordEvents.get(chordEvents.size() - 1);
            assertEquals("Badd11", initial.current().symbol());
            assertNull(initial.next(), "1-chord vamp with no queued section preserves next == null");

            // Queue Section A while playing 1-chord Section B -> immediately resolves next == Emaj7!
            engine.queueSection(0);
            StudioEvent.ChordChangedEvent queued = chordEvents.get(chordEvents.size() - 1);
            assertEquals("Badd11", queued.current().symbol());
            assertEquals("Emaj7", queued.next().symbol(),
                    "Queueing Section A on 1-chord vamp must resolve next lookahead to Section A's first chord");

            // Cancel queued section -> immediately reverts next back to null!
            engine.cancelQueuedSection();
            StudioEvent.ChordChangedEvent cancelled = chordEvents.get(chordEvents.size() - 1);
            assertEquals("Badd11", cancelled.current().symbol());
            assertNull(cancelled.next(), "Cancelling queued section on 1-chord vamp must revert next to null");

            // Switch to 2-chord Section A, advance onto final chord G#m, then queue Section B -> next == Badd11!
            engine.switchSectionNow(0);
            for (int i = 0; i < 5; i++) {
                engine.pumpOneChunkForTest();
            }
            engine.pollPlayheadTick();
            assertEquals("G#m", chordEvents.get(chordEvents.size() - 1).current().symbol());
            assertEquals("Emaj7", chordEvents.get(chordEvents.size() - 1).next().symbol());

            engine.queueSection(1);
            StudioEvent.ChordChangedEvent queuedB = chordEvents.get(chordEvents.size() - 1);
            assertEquals("G#m", queuedB.current().symbol());
            assertEquals("Badd11", queuedB.next().symbol(),
                    "Queueing Section B on final chord G#m must resolve next lookahead to Badd11");
        }
    }

    private RealLoopTrack singleSectionTrack(String id, String title, int bars, double bpm) {
        Path dummy = tempDir.resolve(id + ".wav");
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, bars * 4);
        RealLoopSection secA = new RealLoopSection("A", "A Section", bars, "groove", 0.5, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, bars * 4, "Emaj7", emaj7)));
        return new RealLoopTrack(
                id, title, "Test", "", "E", "Ionian", bpm, 4,
                List.of("groove"), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, dummy, List.of(secA));
    }

    private RealLoopTrack twoSectionTrack(String id, String title, int bars, double bpm) {
        Path dummy = tempDir.resolve(id + ".wav");
        int halfBeats = Math.max(1, (bars * 4) / 2);
        ActiveChord emaj7 = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, halfBeats);
        ActiveChord gsm = RealLoopChordParser.parseChord("G#m", 3, 0, halfBeats, bars * 4 - halfBeats);
        ActiveChord bAdd11 = RealLoopChordParser.parseChord("Badd11", 3, 0, 0, bars * 4);
        RealLoopSection secA = new RealLoopSection("A", "A Section", bars, "groove", 0.45, dummy, dummy, false,
                List.of(
                        new RealLoopChord(0, 0, halfBeats, "Emaj7", emaj7),
                        new RealLoopChord(halfBeats / 4, halfBeats % 4, bars * 4 - halfBeats, "G#m", gsm)));
        RealLoopSection secB = new RealLoopSection("B", "B Section", bars, "peak", 0.85, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, bars * 4, "Badd11", bAdd11)));
        return new RealLoopTrack(
                id, title, "Test", "", "B", "Ionian", bpm, 4,
                List.of("groove"), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, dummy, List.of(secA, secB));
    }

    private static float[] constantStereo(int frames, float val) {
        float[] buf = new float[frames * 2];
        Arrays.fill(buf, val);
        return buf;
    }
}
