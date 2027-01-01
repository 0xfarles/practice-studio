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

import javax.swing.JButton;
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

    @Test
    void grooveLabSwitchesOnlyOnPlayAndCannotStopAnotherSource() throws Exception {
        Path kit = Files.createDirectories(tempDir.resolve("data/eval/jfugue/groove_v1"));
        for (String voice : List.of("common", "am7", "d9", "hat", "snare", "kick")) {
            writeStereo48kWav(kit.resolve(voice + ".wav"), 4 * 48_000, 0.02f);
        }
        Path config = tempDir.resolve("studio.json");
        Files.writeString(config, "{\"mrt3RepoDir\":\"" + tempDir + "\"}");
        var cp = new FakeChordPulseApi();
        var holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                StudioSettings.loadOrDefault(config), cp, new FakeMrtApi(), new FakeMusicCoCaBridge(),
                new LlmClientHandle(null), null, null, ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favorites.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets"),
                new RealLoopLibraryRepository(tempDir.resolve("loops"), List.of(), tempDir.resolve("fav.json")),
                "SIM", true, true, null));
        var rt = holder[0];
        var panel = rt.grooveLabTab();
        try {
            SwingUtilities.invokeAndWait(() -> rt.jamDeckTab().pushCurrentVampToChordPulse(true));
            rt.coordinator().awaitChordPulseIdle();
            var ready = new java.util.concurrent.atomic.AtomicBoolean();
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (!ready.get() && System.nanoTime() < deadline) {
                SwingUtilities.invokeAndWait(() -> ready.set(button(panel, "Play in Studio").isEnabled()));
                if (!ready.get()) Thread.sleep(10);
            }
            assertTrue(ready.get(), "Stereo kit must load in the background");
            assertFalse(rt.coordinator().isRealLoopsActive());
            assertTrue(cp.status().isPlaying());
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(button(panel, "Apply to Roulette") == null);
                button(panel, "Play in Studio").doClick(0);
                button(panel, "To B").doClick(0);
                button(panel, "Mute room").doClick(0);
            });
            rt.coordinator().awaitChordPulseIdle();
            assertFalse(cp.status().isPlaying());
            assertTrue(rt.realLooper().isLiveBed());
            assertTrue(rt.realLooper().isPlaying());
            assertTrue(rt.realLooper().isMonitorMuted());
            SwingUtilities.invokeAndWait(() -> {
                assertEquals("Am7", rt.performancePanel().heroPanel().displayedSymbol());
                button(panel, "Stop").doClick(0);
                assertFalse(rt.realLooper().isPlaying());
                button(panel, "Restart").doClick(0);
                assertTrue(rt.realLooper().isPlaying());
                rt.jamDeckTab().pushCurrentVampToChordPulse(true);
                button(panel, "Stop").doClick(0);
            });
            rt.coordinator().awaitChordPulseIdle();
            assertFalse(rt.realLooper().isPlaying());
            assertTrue(cp.status().isPlaying());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
                rt.shutdownAll().run();
            });
        }
    }

    @Test
    void studioMixerTabMountsDisarmedTapsLiveRealLoopsAndGrooveStemsAndPreservesSingleMonitorOwner() throws Exception {
        Path loopsDir = Files.createDirectories(tempDir.resolve("mixer_loops"));
        Path trackDir = Files.createDirectories(loopsDir.resolve("tap_track"));
        writeStereo48kWav(trackDir.resolve("bed.wav"), 4096, 0.30f);
        Files.writeString(trackDir.resolve("track.json"), """
                {
                  "schemaVersion": 1,
                  "id": "tap_track",
                  "title": "Mixer Tap Groove",
                  "source": "Test",
                  "key": "A",
                  "mode": "Dorian",
                  "bpm": 120.0,
                  "beatsPerBar": 4,
                  "tags": ["groove"],
                  "defaultStemMix": "keys_only",
                  "sections": [
                    {
                      "id": "A", "name": "Groove", "bars": 4, "recommendedRung": "groove",
                      "stems": {"other": "bed.wav"},
                      "chords": [{"bar": 0, "beat": 0, "beats": 16, "symbol": "Am7"}]
                    }
                  ]
                }
                """);

        Path grooveKit = Files.createDirectories(tempDir.resolve("data/eval/jfugue/groove_v1"));
        for (String voice : List.of("common", "am7", "d9", "hat", "snare", "kick")) {
            writeStereo48kWav(grooveKit.resolve(voice + ".wav"), 4 * 48_000, 0.08f);
        }

        Path walkDir = Files.createDirectories(tempDir.resolve("data/eval/elevated_poc/jfugue_walk_v1"));
        writeStereo48kWav(walkDir.resolve("half.wav"), 4096, 0.25f);
        writeStereo48kWav(walkDir.resolve("pad.wav"), 4096, 0.20f);
        writeStereo48kWav(walkDir.resolve("step.wav"), 4096, 0.35f);
        Path config = tempDir.resolve("studio_mixer.json");
        Files.writeString(config, "{\"mrt3RepoDir\":\"" + tempDir + "\"}");

        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                StudioSettings.loadOrDefault(config), new FakeChordPulseApi(), new FakeMrtApi(),
                new FakeMusicCoCaBridge(), new LlmClientHandle(null), null, null,
                ProgressionCorpus.loadBuiltInFallback(), new FavoritesStore(tempDir.resolve("favs_m.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets"),
                new RealLoopLibraryRepository(loopsDir, List.of(), tempDir.resolve("rl_favs_m.json")),
                "SIM", true, true, null));

        StudioApp.StudioRuntime rt = holder[0];
        try {
            assertNotNull(rt.studioMixerTab());
            assertFalse(rt.studioMixerTab().outputSession().isArmed(), "Model Send must start disarmed");
            assertFalse(rt.studioMixerTab().monitorSession().isArmed(), "Room Monitor must start disarmed");
            assertFalse(rt.realLooper().isExternalMonitorOwnerActive(), "Studio built-in monitor must remain active");

            // 1. Exercise 3-bus Walk WAVs (Guitar + Pad + Drums) with default DRUMS_ONLY Give Me Space
            SwingUtilities.invokeAndWait(() -> {
                rt.studioMixerTab().loadWalkStandInPair(true);
                rt.studioMixerTab().setGiveMeSpaceButtonHeld(true);
            });
            var walkRender = rt.studioMixerTab().engine().renderOffline(12_000);
            assertEquals(com.studio.mixer.GiveMeSpaceTarget.DRUMS_ONLY, walkRender.snapshot().giveMeSpaceTarget());
            assertEquals(-6.0, walkRender.snapshot().giveMeSpaceCurrentOffsetDb(), 0.02);
            assertTrue(walkRender.snapshot().bus(com.studio.mixer.BusId.DRUMS).targetedByGiveMeSpace());
            assertFalse(walkRender.snapshot().bus(com.studio.mixer.BusId.PAD).targetedByGiveMeSpace());
            SwingUtilities.invokeAndWait(() -> rt.studioMixerTab().handleFocusLost());

            // 2. Activate Live Studio Taps -> Real Loops feeds REAL_LOOPS bus in float32
            SwingUtilities.invokeAndWait(() -> rt.studioMixerTab().activateAllLiveBackingTaps());
            assertTrue(rt.studioMixerTab().isAnyLiveStudioTapActive());

            List<RealLoopTrack> tracks = rt.realLoopsRepo().scanTracks();
            assertEquals(1, tracks.size());
            rt.coordinator().loadRealLoopTrack(tracks.get(0), true);

            long deadline = System.nanoTime() + 2_000_000_000L;
            while (rt.studioMixerTab().liveRealLoopsRing().availableToRead() < 512
                    && System.nanoTime() < deadline) {
                Thread.sleep(10L);
            }
            assertTrue(rt.studioMixerTab().liveRealLoopsRing().availableToRead() >= 512);

            var liveLoopMix = rt.studioMixerTab().engine().renderOffline(512);
            assertTrue(liveLoopMix.snapshot().bus(com.studio.mixer.BusId.REAL_LOOPS).windowMeter().maxPeak() > 0.05f);
            assertTrue(liveLoopMix.snapshot().bus(com.studio.mixer.BusId.GUITAR).windowMeter().maxPeak() > 0.05f);

            // 3. Single-owner Room Monitor handoff: arming Speakers_SIM hands monitor ownership to Studio Mixer;
            //    disarming restores Studio's built-in monitor immediately
            rt.studioMixerTab().monitorSession().selectDevice("Speakers_SIM");
            assertTrue(rt.studioMixerTab().monitorSession().armMonitor());
            assertTrue(rt.realLooper().isExternalMonitorOwnerActive());
            rt.studioMixerTab().monitorSession().disarm();
            assertFalse(rt.realLooper().isExternalMonitorOwnerActive());

            // 4. Switch to Groove Lab live -> feeds separate single-pass float32 PAD and DRUMS rings!
            var grooveReady = new java.util.concurrent.atomic.AtomicBoolean();
            long grooveDeadline = System.nanoTime() + 5_000_000_000L;
            while (!grooveReady.get() && System.nanoTime() < grooveDeadline) {
                SwingUtilities.invokeAndWait(() ->
                        grooveReady.set(button(rt.grooveLabTab(), "Play in Studio").isEnabled()));
                if (!grooveReady.get()) Thread.sleep(10L);
            }
            assertTrue(grooveReady.get());
            rt.studioMixerTab().livePadRing().clear();
            rt.studioMixerTab().liveDrumsRing().clear();
            SwingUtilities.invokeAndWait(() -> button(rt.grooveLabTab(), "Play in Studio").doClick(0));

            long stemDeadline = System.nanoTime() + 2_000_000_000L;
            while ((rt.studioMixerTab().livePadRing().availableToRead() < 512
                    || rt.studioMixerTab().liveDrumsRing().availableToRead() < 512)
                    && System.nanoTime() < stemDeadline) {
                Thread.sleep(10L);
            }
            assertTrue(rt.studioMixerTab().livePadRing().availableToRead() >= 512);
            assertTrue(rt.studioMixerTab().liveDrumsRing().availableToRead() >= 512);

            rt.studioMixerTab().engine().resetMeasurementWindows();
            var grooveMix = rt.studioMixerTab().engine().renderOffline(512);
            assertTrue(grooveMix.snapshot().bus(com.studio.mixer.BusId.PAD).windowMeter().maxPeak() > 0.01f);
            assertTrue(grooveMix.snapshot().bus(com.studio.mixer.BusId.DRUMS).windowMeter().maxPeak() > 0.01f);

            // 5. Stop Studio's guide -> Guitar continues flowing through Studio Mixer uninterrupted!
            rt.coordinator().stop();
            rt.studioMixerTab().livePadRing().clear();
            rt.studioMixerTab().liveDrumsRing().clear();
            rt.studioMixerTab().liveRealLoopsRing().clear();
            rt.studioMixerTab().engine().resetMeasurementWindows();
            var guitarOnlyAfterStop = rt.studioMixerTab().engine().renderOffline(512);
            assertTrue(guitarOnlyAfterStop.snapshot().bus(com.studio.mixer.BusId.GUITAR).playing());
            assertTrue(guitarOnlyAfterStop.snapshot().bus(com.studio.mixer.BusId.GUITAR).windowMeter().maxPeak() > 0.20f);
            assertEquals(0.0f, guitarOnlyAfterStop.snapshot().bus(com.studio.mixer.BusId.PAD).windowMeter().maxPeak(), 1e-6f);
            assertEquals(0.0f, guitarOnlyAfterStop.snapshot().bus(com.studio.mixer.BusId.DRUMS).windowMeter().maxPeak(), 1e-6f);
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
                rt.shutdownAll().run();
            });
        }
    }

    private static JButton button(java.awt.Container root, String text) {
        for (var child : root.getComponents()) {
            if (child instanceof JButton b && text.equals(b.getText())) return b;
            if (child instanceof java.awt.Container container) {
                var found = button(container, text);
                if (found != null) return found;
            }
        }
        return null;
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
