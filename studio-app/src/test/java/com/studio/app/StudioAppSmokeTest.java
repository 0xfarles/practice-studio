package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jamdeck.core.corpus.FavoritesStore;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.javabot.ai.LlmClientHandle;
import com.javabot.cp.api.CpFader;
import com.javabot.cp.api.FakeChordPulseApi;
import com.javabot.workbench.settings.AppSettingsStore;
import com.mrt3.control.api.FakeMrtApi;
import com.studio.app.profile.StudioProfileSnapshot;
import com.studio.events.StudioEvent;
import com.studio.events.StudioSettings;
import com.studio.fm9.FakeFm9ToneService;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.RealLoopsBpmMode;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.roulette.FakeMusicCoCaBridge;

class StudioAppSmokeTest {

    @TempDir
    Path tempDir;

    @Test
    void studioCockpitWiresChordPulseRealLoopsMutualExclusionGhostAnchorAndMenuBarEndToEnd() throws Exception {
        // Create a synthetic 2-section 48 kHz Real Loop track bundle on disk
        Path loopsDir = tempDir.resolve("real_loops");
        Path trackDir = loopsDir.resolve("poc_track");
        Files.createDirectories(trackDir);
        writeStereo48kWav(trackDir.resolve("secA_g.wav"), 4096, 0.35f);
        writeStereo48kWav(trackDir.resolve("secA_o.wav"), 4096, 0.25f);
        writeStereo48kWav(trackDir.resolve("secB_g.wav"), 4096, 0.45f);
        writeStereo48kWav(trackDir.resolve("secB_o.wav"), 4096, 0.20f);
        Files.writeString(trackDir.resolve("track.json"), """
                {
                  "schemaVersion": 1,
                  "id": "poc_track",
                  "title": "Deep Gliding Groove in B",
                  "source": "Elevated Jam Tracks",
                  "key": "B",
                  "mode": "Ionian",
                  "bpm": 115.0,
                  "beatsPerBar": 4,
                  "tags": ["groove"],
                  "defaultStemMix": "guitar_plus_keys",
                  "sections": [
                    {
                      "id": "A", "name": "A Section", "bars": 8, "recommendedRung": "groove", "recommendedEnergy": 0.45,
                      "stems": {"guitar": "secA_g.wav", "other": "secA_o.wav"},
                      "chords": [
                        {"bar": 0, "beat": 0, "beats": 8, "symbol": "Emaj7"},
                        {"bar": 2, "beat": 0, "beats": 4, "symbol": "F#add11"}
                      ]
                    },
                    {
                      "id": "B", "name": "B Section", "bars": 8, "recommendedRung": "peak", "recommendedEnergy": 0.85,
                      "stems": {"guitar": "secB_g.wav", "other": "secB_o.wav"},
                      "chords": [
                        {"bar": 0, "beat": 0, "beats": 8, "symbol": "Badd11"}
                      ]
                    }
                  ]
                }
                """);

        StudioSettings settings = StudioSettings.defaults();
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        ProgressionCorpus corpus = ProgressionCorpus.loadBuiltInFallback();
        FavoritesStore favorites = new FavoritesStore(tempDir.resolve("favorites.json"));
        LlmClientHandle llmHandle = new LlmClientHandle(new DemoJamArchitectLlm());
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs.json"));

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> {
            holder[0] = StudioApp.assembleCockpit(
                    settings, cpApi, mrtApi, musicCoCa, llmHandle, null, null, corpus, favorites,
                    tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets"),
                    realLoopsRepo, "SIM", true, true, null);
        });

        StudioApp.StudioRuntime rt = holder[0];
        try {
            // 1. Push a Jam Deck vamp into ChordPulse -> Performance displays chord
            SwingUtilities.invokeAndWait(() -> {
                var compiled = rt.jamDeckTab().pushCurrentVampToChordPulse(true);
                assertNotNull(compiled);
            });
            rt.coordinator().awaitChordPulseIdle();
            rt.coordinator().pollPlayheadTick();
            SwingUtilities.invokeAndWait(() -> {
                assertFalse(rt.performancePanel().heroPanel().displayedSymbol().isBlank());
                assertFalse(rt.performancePanel().isRealLoopsCardVisible());
            });

            // 2. Enable Ghost Anchor + build 4-section arrangement via DemoJamArchitectLlm
            rt.coordinator().setGhostAnchorEnabled(true);
            rt.coordinator().awaitChordPulseIdle();
            JamArchitectSession.BuildOutcome built =
                    rt.performancePanel().aiDrawer().session().buildSections("Type-II E Dorian arc", true);
            assertTrue(built.ok());
            rt.coordinator().awaitChordPulseIdle();
            rt.coordinator().pollPlayheadTick();

            assertEquals(0.0, cpApi.mixerNow().get(CpFader.DRUMS), 1e-3);
            assertEquals(0.0, cpApi.mixerNow().get(CpFader.BASS), 1e-3);
            assertEquals(0.70, cpApi.mixerNow().get(CpFader.CHORDS), 1e-2);

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(rt.performancePanel().isGhostAnchorSelected());
                assertEquals(4, rt.performancePanel().sectionStrip().pillCount());
            });

            // 3. Load Real Loop track -> strict mutual exclusion stops ChordPulse & switches Performance card
            List<RealLoopTrack> scanned = realLoopsRepo.scanTracks();
            assertEquals(1, scanned.size());
            rt.coordinator().loadRealLoopTrack(scanned.get(0), true);
            rt.coordinator().awaitChordPulseIdle();
            rt.coordinator().pollPlayheadTick();

            assertTrue(rt.coordinator().isRealLoopsActive());
            assertFalse(cpApi.status().isPlaying(), "ChordPulse must stop when Real Loops loads");
            assertTrue(rt.realLooper().isPlaying());
            rt.coordinator().setRealLoopsStemMix(StemMixMode.GUITAR_ONLY);
            assertEquals(StemMixMode.GUITAR_ONLY, rt.realLooper().stemMixMode());

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(rt.performancePanel().isRealLoopsCardVisible());
                assertTrue(rt.performancePanel().isRealLoopsSubStripVisible(),
                        "Real Loops Audio/Monitor sub-strip must show in Real Loops mode");
                assertEquals(2, rt.performancePanel().lowerStageDeck().tabCount(),
                        "Lower stage deck must expose Chords + Fretboard tabs");
                assertTrue(rt.performancePanel().lowerStageDeck().fretboardComponent()
                                instanceof com.studio.app.fretboard.FretboardScaleTabPanel,
                        "Tab 2 must mount FretboardScaleTabPanel");
                assertFalse(rt.performancePanel().chordsTab().visibleConveyorCards().isEmpty(),
                        "Chords tab conveyor must populate live voicings for Real Loops");
                assertEquals("Emaj7", rt.performancePanel().fretboardTab().currentModel().activeChord().symbol(),
                        "Fretboard tab must track live Real Loops active chord");
                assertNotNull(rt.performancePanel().fretboardTab().currentModel().activeVoicing(),
                        "Fretboard tab must couple to active Chords-tab voicing");
                assertTrue(rt.performancePanel().fretboardTab().keyContextPillText().contains("B Major"),
                        "Fretboard tab must reflect B Ionian section key context");
                assertEquals(2, rt.performancePanel().sectionStrip().pillCount());
                assertEquals("Emaj7", rt.performancePanel().heroPanel().displayedSymbol());
            });

            // 3b. Exercise Phase 2 Dual-Bus Monitor + Ghost Mute + Live BPM + BPM Mode
            rt.coordinator().setRealLoopsMonitorDevice("MacBook Pro Speakers");
            rt.coordinator().setRealLoopsMonitorGainDb(-12.0);
            rt.coordinator().toggleGhostAnchor(); // toggles Room Monitor Ghost Mute in Real Loops mode
            assertTrue(rt.realLooper().isMonitorMuted());
            rt.tempoConductor().setMode(RealLoopsBpmMode.TYPE_II_WANDER);
            assertEquals(RealLoopsBpmMode.TYPE_II_WANDER, rt.tempoConductor().mode());
            double stretched = rt.coordinator().setRealLoopsTargetBpm(122.0);
            assertEquals(122.0, stretched, 1e-6);
            rt.realLooper().awaitStretchIdle();
            rt.tempoConductor().resetToNativeBpm();
            rt.realLooper().awaitStretchIdle();
            assertEquals(115.0, rt.coordinator().realLoopsTargetBpm(), 1e-6);

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(rt.performancePanel().isGhostMuteSelected());
                assertEquals(RealLoopsBpmMode.TYPE_II_WANDER, rt.performancePanel().selectedBpmMode());
            });

            // 4. Switch back to ChordPulse via Jam Deck -> stops Real Loops audio & collapses sub-strip cleanly
            SwingUtilities.invokeAndWait(() -> rt.jamDeckTab().pushCurrentVampToChordPulse(true));
            rt.coordinator().awaitChordPulseIdle();
            assertFalse(rt.coordinator().isRealLoopsActive());
            assertFalse(rt.realLooper().isPlaying());
            assertTrue(cpApi.status().isPlaying());
            SwingUtilities.invokeAndWait(() -> {
                assertFalse(rt.performancePanel().isRealLoopsSubStripVisible(),
                        "Real Loops sub-strip must collapse to 0 px in ChordPulse mode");
                assertNotNull(rt.performancePanel().fretboardTab().currentModel().activeChord(),
                        "Fretboard tab must continue tracking ChordPulse chord changes");
            });

            // 5. Verify StudioMenuBar reflects live LlmClientHandle swaps & Ghost Anchor
            AppSettingsStore settingsStore = AppSettingsStore.at(tempDir.resolve("javabot"));
            StudioMenuBar[] menuHolder = new StudioMenuBar[1];
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.JTabbedPane tabs = new javax.swing.JTabbedPane();
                tabs.addTab("Performance", rt.performancePanel());
                menuHolder[0] = new StudioMenuBar(
                        tabs, rt.performancePanel(), rt.coordinator(), realLoopsRepo, null,
                        llmHandle, settingsStore, rt.bus(), null);
                assertTrue(menuHolder[0].aiStatusText().contains("demo-simulator"));
                assertTrue(menuHolder[0].isGhostAnchorChecked());
            });
            llmHandle.set(null);
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(menuHolder[0].aiStatusText().contains("Set API Key"));
                menuHolder[0].close();
            });

            // 6. Publish PromptSelectedEvent cleanly
            rt.bus().publish(new StudioEvent.PromptSelectedEvent(
                    1L, "t1", "Leave the Light On", "2025-11-14", "groove",
                    "roulette_live", true, true, "live", System.nanoTime()));
            SwingUtilities.invokeAndWait(() -> assertTrue(rt.performancePanel().heroPanel().isVisible()));
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    /** B6 (Review 2 Finding 4): Random action wrapper calls beginExternalPromptTakeover() before roulette send. */
    @Test
    void randomActionWrapperStopsGlideEngineBeforeRouletteSend() throws Exception {
        StudioSettings settings = StudioSettings.defaults();
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                tempDir.resolve("empty_loops"), List.of(), tempDir.resolve("rl_favs_b6.json"));

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                settings, cpApi, mrtApi, musicCoCa, new LlmClientHandle(new DemoJamArchitectLlm()),
                null, null, ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_b6.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets_b6"),
                realLoopsRepo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];
        try {
            // Ensure MrtConsolePanel / LadderPanel has received its connected state on EDT
            var connectedLatch = new java.util.concurrent.CountDownLatch(1);
            rt.mrtDriver().submit(com.mrt3.control.api.MrtApi::status, r -> connectedLatch.countDown());
            assertTrue(connectedLatch.await(3, java.util.concurrent.TimeUnit.SECONDS),
                    "Timed out waiting for FakeMrtApi initial status");
            SwingUtilities.invokeAndWait(() -> { });

            rt.glideEngine().start();
            assertTrue(rt.glideEngine().snapshot().running(), "Precondition: GlideEngine LFO is running");

            SwingUtilities.invokeAndWait(() -> rt.mrtConsole().selectRandomPreset());

            assertFalse(rt.glideEngine().snapshot().running(),
                    "Pressing Random (R) must call beginExternalPromptTakeover() and stop GlideEngine");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    @Test
    void cockpitSyncsTrackAndStretchedBpmToFm9AndSwitchesEastDrawersCleanly() throws Exception {
        Path loopsDir = tempDir.resolve("fm9_loops");
        Path trackDir = loopsDir.resolve("fm9_track");
        Files.createDirectories(trackDir);
        writeStereo48kWav(trackDir.resolve("secA_g.wav"), 4096, 0.30f);
        writeStereo48kWav(trackDir.resolve("secA_o.wav"), 4096, 0.20f);
        Files.writeString(trackDir.resolve("track.json"), """
                {
                  "schemaVersion": 1,
                  "id": "fm9_track",
                  "title": "Arcadia Groove in E",
                  "source": "Practice Studio",
                  "key": "E",
                  "mode": "Dorian",
                  "bpm": 115.0,
                  "beatsPerBar": 4,
                  "tags": ["groove"],
                  "defaultStemMix": "guitar_plus_keys",
                  "sections": [
                    {
                      "id": "A", "name": "Groove", "bars": 8, "recommendedRung": "groove", "recommendedEnergy": 0.5,
                      "stems": {"guitar": "secA_g.wav", "other": "secA_o.wav"},
                      "chords": [{"bar": 0, "beat": 0, "beats": 16, "symbol": "Em7"}]
                    }
                  ]
                }
                """);

        StudioSettings settings = StudioSettings.defaults();
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        FakeFm9ToneService fakeFm9 = new FakeFm9ToneService();
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_fm9.json"));

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                settings, cpApi, mrtApi, musicCoCa, fakeFm9,
                new LlmClientHandle(new DemoJamArchitectLlm()), null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_fm9.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets_fm9"),
                realLoopsRepo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];
        try {
            // 1. Load 115 BPM Real Loop -> FM9 tempo syncs to 115 BPM automatically without clobbering Undo
            List<RealLoopTrack> scanned = realLoopsRepo.scanTracks();
            assertEquals(1, scanned.size());
            rt.coordinator().loadRealLoopTrack(scanned.get(0), true);
            rt.fm9TempoSync().awaitIdleForTest();
            assertEquals(115, fakeFm9.currentTempoBpm());
            assertFalse(fakeFm9.fetchSnapshots().undoAvailable(),
                    "Automatic BPM sync must never arm or overwrite FM9 edit-buffer undo snapshot");

            // 2. Stretch Real Loop to 122 BPM -> once Beat-1 audio swap publishes LoopTempoStateEvent, FM9 syncs to 122
            rt.coordinator().setRealLoopsTargetBpm(122.0);
            rt.realLooper().awaitStretchIdle();
            long swapDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
            while (rt.fm9TempoSync().latestDesiredBpm() != 122
                    && System.nanoTime() < swapDeadline) {
                Thread.sleep(15L);
            }
            assertEquals(122, rt.fm9TempoSync().latestDesiredBpm(),
                    "Expected Beat-1 audio swap to publish LoopTempoStateEvent(122 BPM) to Fm9TempoSyncConductor");
            rt.fm9TempoSync().awaitIdleForTest();
            assertEquals(122, fakeFm9.currentTempoBpm());

            // 3. FM9 Tone drawer & AI Architect drawer toggle mutually exclusively in BorderLayout.EAST
            SwingUtilities.invokeAndWait(() -> {
                assertNotNull(rt.performancePanel().fm9Drawer());
                rt.performancePanel().setFm9DrawerVisible(true);
                assertTrue(rt.performancePanel().fm9Drawer().isVisible());
                assertFalse(rt.performancePanel().aiDrawer().isVisible());

                rt.performancePanel().setAiDrawerVisible(true);
                assertTrue(rt.performancePanel().aiDrawer().isVisible());
                assertFalse(rt.performancePanel().fm9Drawer().isVisible());

                rt.performancePanel().setFm9DrawerVisible(true);
                assertTrue(rt.performancePanel().fm9Drawer().isVisible());
            });
            rt.performancePanel().fm9Drawer().awaitWorkerIdleForTest();

            String ctx = StudioApp.formatFm9TrackContext(rt.coordinator());
            assertTrue(ctx.contains("Tempo 122 BPM"), "Expected 122 BPM in FM9 context: " + ctx);
            assertTrue(ctx.contains("Key E Dorian"), "Expected E Dorian in FM9 context: " + ctx);
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
                rt.fm9RigTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    @Test
    void studioFrameMountsFifthFm9RigTabAndProfileOptInRestoresVolatileRig() throws Exception {
        StudioSettings settings = StudioSettings.defaults();
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        LlmClientHandle llmHandle = new LlmClientHandle(new DemoJamArchitectLlm());
        NativeFm9ToneEngine fm9Engine = new NativeFm9ToneEngine(sim, catalog, llmHandle, null);
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                tempDir.resolve("empty_loops_fm9"), List.of(), tempDir.resolve("rl_favs_tab5.json"));

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                settings, cpApi, mrtApi, musicCoCa, fm9Engine, llmHandle, null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_tab5.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets_tab5"),
                realLoopsRepo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];
        try {
            // Hydrate live 6x14 grid through the shared Fm9WorkbenchController
            rt.fm9Controller().refreshNowAsync();
            rt.fm9Controller().awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            // Verify Tab 5 panel & Drawer share the exact same controller instance
            SwingUtilities.invokeAndWait(() -> {
                assertNotNull(rt.fm9RigTab());
                assertEquals(rt.fm9Controller(), rt.performancePanel().fm9Drawer().controller());
                assertEquals(new GridCoord(2, 4), rt.fm9Controller().liveGrid().findEffectId(58).orElseThrow());
            });

            // Save named Studio Profile -> captures Fm9RigProfileSnapshot
            StudioProfileSnapshot saved = rt.profileManager().saveNamedProfile("AC20 Baseline");
            assertNotNull(saved.fm9Rig(), "Named profile must capture live Fm9RigProfileSnapshot");
            assertFalse(saved.fm9Rig().isEmpty());
            assertTrue(saved.shortSummary().contains("FM9:"), "Summary must show FM9 preset tag: " + saved.shortSummary());

            int phaser1Id = catalog.block("PHASER").orElseThrow().effectIdForInstance(1).orElseThrow();

            // Mutate live FM9 grid manually (place Phaser 1 at R2:C5)
            SwingUtilities.invokeAndWait(() -> rt.fm9Controller().placeBlockAtAsync("PHASER", 1, 1, 4));
            rt.fm9Controller().awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });
            assertTrue(rt.fm9Controller().liveGrid().findEffectId(phaser1Id).isPresent());

            // Default Load Profile (applyFm9Rig=false) leaves FM9 grid untouched (Decision D4!)
            SwingUtilities.invokeAndWait(() -> rt.profileManager().loadProfile(saved, false));
            rt.fm9Controller().awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });
            assertTrue(rt.fm9Controller().liveGrid().findEffectId(phaser1Id).isPresent(),
                    "Default Load Profile must NOT touch FM9 hardware unless user opts in");

            // Opt-in Load Profile (applyFm9Rig=true) restores saved volatile grid (Phaser 1 gone!)
            SwingUtilities.invokeAndWait(() -> rt.profileManager().loadProfile(saved, false, true));
            rt.fm9Controller().awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });
            assertTrue(rt.fm9Controller().liveGrid().findEffectId(phaser1Id).isEmpty(),
                    "Opt-in Load Profile must restore saved FM9 volatile 6x14 layout");
            assertTrue(rt.fm9Controller().snapshotStatus().undoAvailable(),
                    "Opt-in FM9 profile restore must arm Undo before overwriting volatile buffer");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
                rt.fm9RigTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    @Test
    void fretboardAndFm9MusicalSyncStaySynchronizedViaKeyContextEventWithoutEchoLoops() throws Exception {
        StudioSettings settings = StudioSettings.defaults();
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        LlmClientHandle llmHandle = new LlmClientHandle(new DemoJamArchitectLlm());
        NativeFm9ToneEngine fm9Engine = new NativeFm9ToneEngine(sim, catalog, llmHandle, null);
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                tempDir.resolve("empty_loops_keysync"), List.of(), tempDir.resolve("rl_favs_keysync.json"));

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                settings, cpApi, mrtApi, musicCoCa, fm9Engine, llmHandle, null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_keysync.json")),
                tempDir.resolve("empty_keysync.sqlite"), List.of(), tempDir.resolve("presets_keysync"),
                realLoopsRepo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];
        try {
            assertNotNull(rt.fm9MusicalSync());
            assertEquals(rt.fm9MusicalSync(), rt.fm9Controller().musicalSync());

            // 1. Fretboard manual override -> KeyContextChangedEvent -> FM9 Musical Sync Conductor
            SwingUtilities.invokeAndWait(() -> rt.fretboardViewService().setKeyOverride("D", "Dorian"));
            SwingUtilities.invokeAndWait(() -> { });
            rt.fm9MusicalSync().awaitIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertNotNull(rt.fm9MusicalSync().activeKeyMode());
            assertEquals("D", rt.fm9MusicalSync().activeKeyMode().keyDisplay());
            assertEquals("DORIAN", rt.fm9MusicalSync().activeKeyMode().pitchScaleOption());

            // 2. FM9 manual override with FM9-specific mode ("HARM. MINOR") -> normalizes to Fretboard "Natural Minor"
            //    WITHOUT echoing back and overwriting FM9's "HARM. MINOR"!
            SwingUtilities.invokeAndWait(() ->
                    rt.fm9MusicalSync().setManualOverride("E", "HARM. MINOR", null, true));
            SwingUtilities.invokeAndWait(() -> { });
            SwingUtilities.invokeAndWait(() -> { });
            rt.fm9MusicalSync().awaitIdleForTest();

            var fretSnap = rt.fretboardViewService().captureSnapshot();
            assertEquals("E", fretSnap.keyOverrideTonic());
            assertEquals("Natural Minor", fretSnap.keyOverrideMode());
            assertEquals("HARM. MINOR", rt.fm9MusicalSync().activeKeyMode().pitchScaleOption(),
                    "Echo guard must preserve FM9's exact HARM. MINOR mode without Fretboard overwriting it");

            // 3. Clearing FM9 manual override clears Fretboard override too
            SwingUtilities.invokeAndWait(() -> rt.fm9MusicalSync().clearManualOverride(true));
            SwingUtilities.invokeAndWait(() -> { });
            SwingUtilities.invokeAndWait(() -> { });

            assertEquals("", rt.fretboardViewService().captureSnapshot().keyOverrideTonic());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
                rt.fm9RigTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    @Test
    void s1_conductorSettingsDialogPreservesAllFm9MusicalSyncPreferences() {
        StudioSettings customized = StudioSettings.defaults().withFm9MusicalSync(
                false, "every_chord", "song_key", "live_chords_triad", "mid", "high", false, "off", "song_key");
        StudioSettings saved = StudioConductorSettingsDialog.buildUpdatedSettings(
                customized, 45L, 150L, true, 0.80, false,
                "/tmp/loops", "Built-in", -2.0, "Headphones", -10.0, true, 7.5);
        assertFalse(saved.fm9SyncKeyEnabled());
        assertEquals("every_chord", saved.fm9PitchSyncMode());
        assertEquals("song_key", saved.fm9ResonatorSyncMode());
        assertEquals("live_chords_triad", saved.fm9SynthSyncMode());
        assertEquals("mid", saved.fm9ResonatorRegister());
        assertEquals("high", saved.fm9SynthRegister());
        assertFalse(saved.fm9ResonatorSkipShortChords());
        assertEquals("off", saved.fm9MultitapSyncMode());
        assertEquals("song_key", saved.fm9AuxSyncMode());
        assertEquals(45L, saved.playheadOffsetMillis());
        assertEquals(150L, saved.sectionSwitchLeadMillis());
    }

    @Test
    void phaseB_fm9HardwareFootswitchSwitchesCompSoloDeckAndJumpsMrtLadderEndToEnd() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSceneNames("Clean Comp", "Lead Solo", "Ambient Pad", "Crunch", "S5", "S6", "S7", "S8");
        NativeFm9ToneEngine fm9Engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);

        StudioSettings settings = StudioSettings.defaults();
        FakeChordPulseApi cpApi = new FakeChordPulseApi();
        FakeMrtApi mrtApi = new FakeMrtApi();
        RealLoopLibraryRepository realLoopsRepo = new RealLoopLibraryRepository(
                tempDir.resolve("fs_loops"), List.of(), tempDir.resolve("rl_favs_fs.json"));

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                settings, cpApi, mrtApi, new FakeMusicCoCaBridge(), fm9Engine, new LlmClientHandle(null),
                null, null, ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_fs.json")),
                tempDir.resolve("empty_fs.sqlite"), List.of(), tempDir.resolve("presets_fs"),
                realLoopsRepo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];
        try {
            rt.fm9Controller().refreshNowAsync();
            rt.fm9Controller().awaitWorkerIdleForTest();
            rt.fm9Controller().footswitchRemote().autoDetectFromScenes(
                    rt.fm9Controller().rigState().scenes(), true);

            // Start on Tab 0 (Chords / Comp)
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().lowerStageDeck().showChordsDeck();
                assertEquals(LowerStageDeckPanel.DeckMode.CHORDS_COMP,
                        rt.performancePanel().lowerStageDeck().activeDeckMode());
            });

            // Stomp Scene 2 ("Lead Solo") -> flips Tab 1 lower deck to Fretboard (Solo) + Melodic Lead Bank!
            sim.simulateHardwareSceneSwitch(2);
            rt.fm9Controller().probeSceneOnceAsync();
            rt.fm9Controller().awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertEquals(LowerStageDeckPanel.DeckMode.FRETBOARD_SOLO,
                        rt.performancePanel().lowerStageDeck().activeDeckMode());
                assertEquals("melodic-lead-bank", rt.fm9Controller().activeBank().id());
            });

            // Stomp Scene 1 ("Clean Comp") -> flips back to Chords (Comp) + Triad Comping Bank!
            sim.simulateHardwareSceneSwitch(1);
            rt.fm9Controller().probeSceneOnceAsync();
            rt.fm9Controller().awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                assertEquals(LowerStageDeckPanel.DeckMode.CHORDS_COMP,
                        rt.performancePanel().lowerStageDeck().activeDeckMode());
                assertEquals("triad-comping-bank", rt.fm9Controller().activeBank().id());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
                rt.fm9RigTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    private static void writeStereo48kWav(Path file, int frames, float val) throws IOException {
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
        ByteBuffer pcm = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        short s = (short) Math.round(val * 32767.0f);
        for (int i = 0; i < frames * 2; i++) {
            pcm.putShort(s);
        }
        out.writeBytes(pcm.array());
        Files.write(file, out.toByteArray());
    }
}
