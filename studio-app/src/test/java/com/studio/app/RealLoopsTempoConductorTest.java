package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.cp.api.FakeChordPulseApi;
import com.studio.events.ActiveChord;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.HarmonicBridgeService;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.FakeLoopTimeStretcher;
import com.studio.harmonic.realloops.FakePcmAudioSink;
import com.studio.harmonic.realloops.LoopStretchManager;
import com.studio.harmonic.realloops.PaddedWrapStretcher;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopChordParser;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.RealLoopsBpmMode;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.harmonic.realloops.WavSectionLooperEngine;

class RealLoopsTempoConductorTest {

    @TempDir
    Path tempDir;

    @Test
    void pureTempoMappingFunctionsFoldOctavesClampAndMapFollowPeakEnergy() {
        // Octave-aware Match Prompt
        assertEquals(115.0, RealLoopsTempoConductor.matchPromptBpm(115.0, 230.0), 1e-6);
        assertEquals(116.0, RealLoopsTempoConductor.matchPromptBpm(115.0, 58.0), 1e-6);
        assertEquals(132.0, RealLoopsTempoConductor.matchPromptBpm(115.0, 160.0), 0.5); // +15% clamp (~132.25 -> 132.0)
        assertEquals(98.0, RealLoopsTempoConductor.matchPromptBpm(115.0, 82.0), 0.5);   // -15% clamp (~97.75 -> 98.0)

        // Follow Peak: Quiet (0.0 -> -5%), Groove (0.45 -> 0%), Peak (1.0 -> +6%)
        assertEquals(114.0, RealLoopsTempoConductor.followPeakBpmForEnergy(120.0, 0.0), 1e-6);
        assertEquals(120.0, RealLoopsTempoConductor.followPeakBpmForEnergy(120.0, 0.45), 1e-6);
        assertEquals(127.0, RealLoopsTempoConductor.followPeakBpmForEnergy(120.0, 1.0), 0.5);
    }

    @Test
    void typeIIWanderStaysInCorridorFreezesOnGrooveLockAndFollowPeakAndMatchPromptReact() throws Exception {
        AtomicLong clock = new AtomicLong(1_000_000L);
        AudiationController audiation = new AudiationController();
        FakePcmAudioSink sink = new FakePcmAudioSink(clock::get, false, List.of("System Default", "BlackHole 2ch"));
        LoopStretchManager stretchMgr = new LoopStretchManager(new FakeLoopTimeStretcher());

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             HarmonicBridgeService cp = new HarmonicBridgeService(
                     new FakeChordPulseApi(), bus, Runnable::run, clock::get, audiation,
                     0L, false, false, 120L, false, 0.70, true);
             WavSectionLooperEngine looper = new WavSectionLooperEngine(
                     sink, null, stretchMgr, bus, clock::get, audiation,
                     "BlackHole 2ch", StemMixMode.GUITAR_PLUS_KEYS, 0.0, true);
             StudioHarmonicCoordinator coordinator = new StudioHarmonicCoordinator(
                     cp, looper, audiation, bus, clock::get)) {

            AtomicBoolean grooveLocked = new AtomicBoolean(false);
            try (RealLoopsTempoConductor conductor = new RealLoopsTempoConductor(
                    coordinator, null, grooveLocked::get, bus, 5.0, new Random(42L))) {

                // Load a 2-bar 120 BPM synthetic Real Loop (stopped to avoid real-time pump races)
                int frames = PaddedWrapStretcher.computeTargetFrames(2, 4, 120.0);
                Path wav = tempDir.resolve("g.wav");
                writeWav(wav, frames);
                ActiveChord chord = RealLoopChordParser.parseChord("Em7", 2, 0, 0, 8);
                RealLoopSection diskSec = new RealLoopSection("A", "A", 2, "groove", 0.5, wav, wav, false,
                        List.of(new RealLoopChord(0, 0, 8, "Em7", chord)));
                RealLoopTrack diskTrack = new RealLoopTrack("t1", "Wander Test", "Test", "", "E", "Dorian",
                        120.0, 4, List.of("groove"), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, wav, List.of(diskSec));
                coordinator.loadRealLoopTrack(diskTrack, false);

                // 1. TYPE_II_WANDER: simulate 24 bars -> must wander AND stay strictly within ±5% (114..126)
                conductor.setMode(RealLoopsBpmMode.TYPE_II_WANDER);
                boolean observedChange = false;
                for (int bar = 0; bar < 24; bar++) {
                    bus.publish(new StudioEvent.BeatTickEvent(0, 384, bar % 8, 0, 0.0, 4.0, 120, true, false, bar));
                    looper.awaitStretchIdle();
                    double target = coordinator.realLoopsTargetBpm();
                    assertTrue(target >= 114.0 && target <= 126.0,
                            "Type-II Wander must stay inside ±5% corridor (114..126), got " + target);
                    if (Math.abs(target - 120.0) >= 0.5) {
                        observedChange = true;
                    }
                }
                assertTrue(observedChange, "Type-II Wander should nudge BPM across 24 bars");

                // 2. Engage Groove Lock -> tempo MUST freeze completely across next 16 bars!
                grooveLocked.set(true);
                double frozenBpm = coordinator.realLoopsTargetBpm();
                for (int bar = 24; bar < 40; bar++) {
                    bus.publish(new StudioEvent.BeatTickEvent(0, 384, bar % 8, 0, 0.0, 4.0, 120, true, false, bar));
                    looper.awaitStretchIdle();
                    assertEquals(frozenBpm, coordinator.realLoopsTargetBpm(), 1e-6,
                            "Groove Lock MUST freeze Type-II Wander completely");
                }
                grooveLocked.set(false);

                // 3. FOLLOW_PEAK reacts to energy shifts on 4-bar phrases
                conductor.setObservedGlideEnergyForTest(1.0); // Peak (+6% -> 127.0)
                conductor.setMode(RealLoopsBpmMode.FOLLOW_PEAK);
                looper.awaitStretchIdle();
                assertEquals(127.0, coordinator.realLoopsTargetBpm(), 0.5);

                conductor.setObservedGlideEnergyForTest(0.0); // Quiet (-5% -> 114.0)
                for (int bar = 40; bar < 46; bar++) {
                    bus.publish(new StudioEvent.BeatTickEvent(0, 384, bar % 8, 0, 0.0, 4.0, 120, true, false, bar));
                }
                looper.awaitStretchIdle();
                assertEquals(114.0, coordinator.realLoopsTargetBpm(), 0.5);

                // 4. MATCH_PROMPT folds double-time prompt (256 BPM -> 128 BPM) reactively
                conductor.setMode(RealLoopsBpmMode.MATCH_PROMPT);
                bus.publish(new StudioEvent.PromptSelectedEvent(
                        7L, "trk", "Hungersite", "2025-11-14", "peak", "p1", false, true, "ok", 256.0, 999L));
                looper.awaitStretchIdle();
                assertEquals(128.0, coordinator.realLoopsTargetBpm(), 1e-6);
            }
        }
    }

    private static void writeWav(Path file, int frames) throws Exception {
        int dataBytes = frames * 4;
        java.nio.ByteBuffer hdr = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes());
        hdr.putInt(36 + dataBytes);
        hdr.put("WAVE".getBytes());
        hdr.put("fmt ".getBytes());
        hdr.putInt(16);
        hdr.putShort((short) 1);
        hdr.putShort((short) 2);
        hdr.putInt(48_000);
        hdr.putInt(48_000 * 4);
        hdr.putShort((short) 4);
        hdr.putShort((short) 16);
        hdr.put("data".getBytes());
        hdr.putInt(dataBytes);
        byte[] all = new byte[44 + dataBytes];
        System.arraycopy(hdr.array(), 0, all, 0, 44);
        java.nio.file.Files.write(file, all);
    }
}
