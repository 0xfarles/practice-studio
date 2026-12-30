package com.studio.app.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jamdeck.core.corpus.FavoritesStore;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.javabot.ai.LlmClientHandle;
import com.javabot.cp.api.FakeChordPulseApi;
import com.mrt3.control.api.FakeMrtApi;
import com.studio.app.DemoJamArchitectLlm;
import com.studio.app.StudioApp;
import com.studio.app.chords.ChordVoicingService;
import com.studio.app.chords.VoicingOption;
import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioSettings;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.roulette.FakeMusicCoCaBridge;

class StudioProfileManagerTest {

    @TempDir
    Path tempDir;

    @Test
    void profileSavesAndRestoresPinnedChordsWithoutDuplicatePromptPushAndScopesPinsPerTrack() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops");
        createTrack(loopsDir.resolve("track_a"), "track_a", "Track A in Am", 115.0, "Am", "G");
        createTrack(loopsDir.resolve("track_b"), "track_b", "Track B in Am", 122.0, "Am", "F");

        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs.json"));
        List<RealLoopTrack> tracks = realLoopsRepo.scanTracks();
        assertEquals(2, tracks.size());
        RealLoopTrack trackA = tracks.stream().filter(t -> t.id().equals("track_a")).findFirst().orElseThrow();
        RealLoopTrack trackB = tracks.stream().filter(t -> t.id().equals("track_b")).findFirst().orElseThrow();

        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                StudioSettings.defaults(), cpApi, mrtApi, musicCoCa,
                new LlmClientHandle(new DemoJamArchitectLlm()), null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets"),
                realLoopsRepo, "SIM", true, true, null));

        StudioApp.StudioRuntime rt = holder[0];
        // Detach the runtime's default sim profile manager so this test exercises the isolated tempDir store only
        rt.profileManager().close();
        StudioProfileStore isolatedStore = new StudioProfileStore(tempDir.resolve("profiles_root"));
        StudioProfileManager mgr = new StudioProfileManager(
                isolatedStore, rt.voicingService(), rt.coordinator(), rt.tempoConductor(),
                realLoopsRepo, rt.mrtConsole(), rt.roulettePanel(), rt.bus(), true);

        AtomicInteger roulettePromptPushes = new AtomicInteger();
        rt.bus().subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.SYNC,
                ev -> roulettePromptPushes.incrementAndGet());

        try {
            // 1. Load Track A and pin a high-fret (~fret 12) Am triad
            rt.coordinator().loadRealLoopTrack(trackA, false);
            ActiveChord am = rt.coordinator().activeChords().get(0);
            var amId = ChordVoicingService.resolveIdentity(am);
            VoicingOption highAm = rt.voicingService().optionsForChord(amId, false).stream()
                    .filter(o -> o.centerFret() >= 9.0)
                    .findFirst()
                    .orElseThrow();
            rt.voicingService().pinOption(amId, highAm);
            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());

            // Configure Near BPM in Roulette before saving Profile
            SwingUtilities.invokeAndWait(() -> rt.roulettePanel().setNearBpmFilter(true, 12));

            // 2. Save named Profile for Track A
            StudioProfileSnapshot savedA = mgr.saveNamedProfile("Track A High Triads");
            assertEquals(1, savedA.chordView().pinnedChordCount());
            assertEquals(highAm.fretSignature(), savedA.chordView().configFor(amId.canonicalKey()).pinnedFrets());
            assertTrue(savedA.roulette().nearBpmEnabled());
            assertEquals(12, savedA.roulette().nearBpmTolerance());

            // 3. Switch to Track B -> Track A's fret-12 Am pin MUST NOT bleed into Track B!
            rt.coordinator().loadRealLoopTrack(trackB, false);
            assertFalse(rt.voicingService().configFor(amId).hasPin(),
                    "Loading Track B should clear Track A's per-track Am pin rather than leaking it");

            // Pin a different low-fret Am triad on Track B
            VoicingOption lowAm = rt.voicingService().optionsForChord(amId, false).stream()
                    .filter(o -> o.centerFret() <= 6.0)
                    .findFirst()
                    .orElseThrow();
            rt.voicingService().pinOption(amId, lowAm);
            assertEquals(lowAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());

            // 4. Switch back to Track A -> per-track auto-saved highAm pin returns automatically!
            rt.coordinator().loadRealLoopTrack(trackA, false);
            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets(),
                    "Returning to Track A must restore Track A's auto-saved Am pin");

            // 5. Clear pins & change Roulette filter, then Load Named Profile A -> restores everything with ZERO A2A prompt push!
            rt.voicingService().clearAllPins();
            SwingUtilities.invokeAndWait(() -> rt.roulettePanel().setNearBpmFilter(false, 6));
            int pushesBeforeLoad = roulettePromptPushes.get();

            StudioProfileSnapshot reloadedFromDisk = isolatedStore.loadById(savedA.profileId()).orElseThrow();
            mgr.loadProfile(reloadedFromDisk, false);
            SwingUtilities.invokeAndWait(() -> { });

            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());
            assertTrue(rt.roulettePanel().isNearBpmEnabled());
            assertEquals(12, rt.roulettePanel().nearBpmTolerance());
            assertEquals(pushesBeforeLoad, roulettePromptPushes.get(),
                    "Loading a Profile must restore Roulette filters without triggering a duplicate A2A prompt push");
        } finally {
            mgr.close();
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    private static void createTrack(Path dir, String id, String title, double bpm, String c1, String c2)
            throws IOException {
        Files.createDirectories(dir);
        writeStereo48kWav(dir.resolve("g.wav"), 4096);
        writeStereo48kWav(dir.resolve("o.wav"), 4096);
        Files.writeString(dir.resolve("track.json"), String.format("""
                {
                  "schemaVersion": 1,
                  "id": "%s",
                  "title": "%s",
                  "source": "Test",
                  "key": "A",
                  "mode": "Aeolian",
                  "bpm": %.1f,
                  "beatsPerBar": 4,
                  "tags": ["groove"],
                  "defaultStemMix": "guitar_plus_keys",
                  "sections": [
                    {
                      "id": "A", "name": "A Section", "bars": 2, "recommendedRung": "groove", "recommendedEnergy": 0.45,
                      "stems": {"guitar": "g.wav", "other": "o.wav"},
                      "chords": [
                        {"bar": 0, "beat": 0, "beats": 4, "symbol": "%s"},
                        {"bar": 1, "beat": 0, "beats": 4, "symbol": "%s"}
                      ]
                    }
                  ]
                }
                """, id, title, bpm, c1, c2));
    }

    private static void writeStereo48kWav(Path file, int frames) throws IOException {
        int dataBytes = frames * 4;
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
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
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataBytes);
        out.writeBytes(hdr.array());
        out.writeBytes(new byte[dataBytes]);
        Files.write(file, out.toByteArray());
    }
}
