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
                isolatedStore, rt.voicingService(), rt.fretboardViewService(), rt.coordinator(), rt.tempoConductor(),
                realLoopsRepo, rt.realLoopsTab()::cachedTracks, rt.mrtConsole(), rt.ladderConductor(),
                rt.roulettePanel(), rt.bus(), rt.sessionGate(), true);

        AtomicInteger roulettePromptPushes = new AtomicInteger();
        rt.bus().subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.SYNC,
                ev -> roulettePromptPushes.incrementAndGet());

        try {
            // 1. Load Track A and pin a high-fret (~fret 12) Am triad
            rt.coordinator().loadRealLoopTrack(trackA, false);
            flushEdt();
            ActiveChord am = rt.coordinator().activeChords().get(0);
            var amId = ChordVoicingService.resolveIdentity(am);
            VoicingOption highAm = rt.voicingService().optionsForChord(amId, false).stream()
                    .filter(o -> o.centerFret() >= 9.0)
                    .findFirst()
                    .orElseThrow();
            rt.voicingService().pinOption(amId, highAm);
            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());

            // Configure Near BPM in Roulette and custom Fretboard settings before saving Profile
            SwingUtilities.invokeAndWait(() -> rt.roulettePanel().setNearBpmFilter(true, 12));
            rt.fretboardViewService().setFloorMode(com.studio.events.FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES);
            rt.fretboardViewService().setFocusMode(com.studio.events.FretboardViewProfileSnapshot.FOCUS_BOX_2);
            rt.fretboardViewService().setFretRange(0, 22);
            rt.fretboardViewService().setNextChordMode(com.studio.events.FretboardViewProfileSnapshot.NEXT_ALL);
            rt.fretboardViewService().setNextChordLeadBeats(4);
            rt.fretboardViewService().setShowVoiceLeadArrows(false);
            rt.fretboardViewService().setShowActiveVoicing(false);
            rt.fretboardViewService().setShowMoneyNote(false);
            rt.fretboardViewService().setLabelMode(com.studio.events.FretboardViewProfileSnapshot.LABELS_NOTES);
            rt.fretboardViewService().setKeyOverride("E", "Dorian");
            var savedFretboardExpected = rt.fretboardViewService().captureSnapshot();

            // 2. Save named Profile for Track A
            StudioProfileSnapshot savedA = mgr.saveNamedProfile("Track A High Triads");
            assertEquals(1, savedA.chordView().pinnedChordCount());
            assertEquals(highAm.fretSignature(), savedA.chordView().configFor(amId.canonicalKey()).pinnedFrets());
            assertEquals(savedFretboardExpected, savedA.fretboardView());
            assertTrue(savedA.roulette().nearBpmEnabled());
            assertEquals(12, savedA.roulette().nearBpmTolerance());

            // 3. Switch to Track B -> Track A's fret-12 Am pin MUST NOT bleed into Track B,
            //    manual key override CLEARS on track switch, and all other global fretboard preferences STAY intact!
            rt.coordinator().loadRealLoopTrack(trackB, false);
            flushEdt();
            assertFalse(rt.voicingService().configFor(amId).hasPin(),
                    "Loading Track B should clear Track A's per-track Am pin rather than leaking it");
            assertEquals(savedFretboardExpected.withKeyOverride("", ""), rt.fretboardViewService().captureSnapshot(),
                    "Global fretboard view preferences must survive track switches while manual key override clears");

            // Pin a different low-fret Am triad on Track B
            VoicingOption lowAm = rt.voicingService().optionsForChord(amId, false).stream()
                    .filter(o -> o.centerFret() <= 6.0)
                    .findFirst()
                    .orElseThrow();
            rt.voicingService().pinOption(amId, lowAm);
            assertEquals(lowAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());

            // 4. Switch back to Track A -> per-track auto-saved highAm pin returns automatically!
            rt.coordinator().loadRealLoopTrack(trackA, false);
            flushEdt();
            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets(),
                    "Returning to Track A must restore Track A's auto-saved Am pin");

            // 5. Clear pins, reset fretboard prefs & change Roulette filter, then Load Named Profile A on EDT
            rt.voicingService().clearAllPins();
            rt.fretboardViewService().loadSnapshot(com.studio.events.FretboardViewProfileSnapshot.defaults());
            SwingUtilities.invokeAndWait(() -> rt.roulettePanel().setNearBpmFilter(false, 6));
            // Poll once so MrtConsolePanel knows FakeMrtApi is connected before restore
            rt.mrtDriver().submit(com.mrt3.control.api.MrtApi::status);
            rt.mrtDriver().awaitIdle();
            flushEdt();

            int pushesBeforeLoad = roulettePromptPushes.get();
            int mrtCallsBeforeLoad = mrtApi.recordedCalls().size();

            StudioProfileSnapshot reloadedFromDisk = isolatedStore.loadById(savedA.profileId()).orElseThrow();
            SwingUtilities.invokeAndWait(() -> mgr.loadProfile(reloadedFromDisk, false));
            flushEdt();
            rt.mrtDriver().awaitIdle();
            flushEdt();

            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());
            assertEquals(savedFretboardExpected, rt.fretboardViewService().captureSnapshot(),
                    "Loading a Profile must restore every FretboardViewProfileSnapshot field cleanly");
            assertTrue(rt.roulettePanel().isNearBpmEnabled());
            assertEquals(12, rt.roulettePanel().nearBpmTolerance());
            assertEquals(pushesBeforeLoad, roulettePromptPushes.get(),
                    "Loading a Profile must restore Roulette filters without triggering a duplicate A2A prompt push");

            // Finding 9 (B5): assert directly on FakeMrtApi's call log -> exactly ONE preset/prompt push
            List<String> newCalls = mrtApi.recordedCalls().subList(mrtCallsBeforeLoad, mrtApi.recordedCalls().size());
            List<String> promptPushes = newCalls.stream()
                    .filter(c -> c.startsWith("preset:") || c.startsWith("prompt:"))
                    .toList();
            assertEquals(1, promptPushes.size(),
                    "Profile restore must issue exactly 1 preset/prompt push to MRT API, got calls: " + newCalls);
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

    /** Test 5 (R5): Pins made before any Real Loops load survive loading a Real Loops track and come back. */
    @Test
    void pinsMadeBeforeAnyRealLoopsLoadSurviveTrackLoadAndReturn() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_r5");
        createTrack(loopsDir.resolve("track_a"), "track_a", "Track A in Am", 115.0, "Am", "G");
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_r5.json"));
        RealLoopTrack trackA = repo.scanTracks().get(0);

        StudioApp.StudioRuntime rt = assembleIsolatedRuntime(repo);
        rt.profileManager().close();
        StudioProfileStore isolatedStore = new StudioProfileStore(tempDir.resolve("profiles_r5"));
        StudioProfileManager mgr = new StudioProfileManager(
                isolatedStore, rt.voicingService(), rt.fretboardViewService(), rt.coordinator(), rt.tempoConductor(),
                repo, rt.realLoopsTab()::cachedTracks, rt.mrtConsole(), rt.ladderConductor(),
                rt.roulettePanel(), rt.bus(), rt.sessionGate(), true);
        try {
            ActiveChord am = com.studio.harmonic.realloops.RealLoopChordParser.parseChord("Am", null, 0, 0, 4);
            var amId = ChordVoicingService.resolveIdentity(am);
            VoicingOption highAm = rt.voicingService().optionsForChord(amId, false).stream()
                    .filter(o -> o.centerFret() >= 9.0)
                    .findFirst().orElseThrow();

            // Pin Am BEFORE any Real Loops track is loaded (ChordPulse / initial session mode)
            rt.voicingService().pinOption(amId, highAm);
            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets());

            // Load Real Loops Track A -> Track A starts clean (no leaked pin)
            rt.coordinator().loadRealLoopTrack(trackA, false);
            flushEdt();
            assertFalse(rt.voicingService().configFor(amId).hasPin());

            // Switch back to ChordPulse -> the pre-Real-Loops pin MUST come back!
            rt.coordinator().activateChordPulse();
            flushEdt();
            assertEquals(highAm.fretSignature(), rt.voicingService().configFor(amId).pinnedFrets(),
                    "Pins made before any Real Loops load must survive and return when leaving Real Loops");
        } finally {
            closeRuntime(mgr, rt);
        }
    }

    /** Test 6 (R6): Real Loops -> ChordPulse: a pin made in ChordPulse mode does not pollute the Real Loops track file. */
    @Test
    void realLoopsToChordPulsePinDoesNotPolluteRealLoopsTrackFile() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_r6");
        createTrack(loopsDir.resolve("track_a"), "track_a", "Track A in Am", 115.0, "Am", "G");
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_r6.json"));
        RealLoopTrack trackA = repo.scanTracks().get(0);

        StudioApp.StudioRuntime rt = assembleIsolatedRuntime(repo);
        rt.profileManager().close();
        StudioProfileStore isolatedStore = new StudioProfileStore(tempDir.resolve("profiles_r6"));
        StudioProfileManager mgr = new StudioProfileManager(
                isolatedStore, rt.voicingService(), rt.fretboardViewService(), rt.coordinator(), rt.tempoConductor(),
                repo, rt.realLoopsTab()::cachedTracks, rt.mrtConsole(), rt.ladderConductor(),
                rt.roulettePanel(), rt.bus(), rt.sessionGate(), true);
        try {
            rt.coordinator().loadRealLoopTrack(trackA, false);
            flushEdt();
            ActiveChord am = rt.coordinator().activeChords().get(0);
            var amId = ChordVoicingService.resolveIdentity(am);
            List<VoicingOption> opts = rt.voicingService().optionsForChord(amId, false);
            VoicingOption trackAPin = opts.stream().filter(o -> o.centerFret() >= 9.0).findFirst().orElseThrow();
            VoicingOption cpPin = opts.stream().filter(o -> o.centerFret() <= 5.0).findFirst().orElseThrow();

            rt.voicingService().pinOption(amId, trackAPin);
            mgr.saveLastSessionNow();
            assertEquals(trackAPin.fretSignature(),
                    isolatedStore.loadTrackChordView("realloop:track_a").orElseThrow()
                            .configFor(amId.canonicalKey()).pinnedFrets());

            // Switch Real Loops -> ChordPulse and pin a different voicing
            rt.coordinator().activateChordPulse();
            flushEdt();
            rt.voicingService().pinOption(amId, cpPin);
            mgr.saveLastSessionNow();

            // Track A's file MUST still hold trackAPin, NEVER cpPin!
            assertEquals(trackAPin.fretSignature(),
                    isolatedStore.loadTrackChordView("realloop:track_a").orElseThrow()
                            .configFor(amId.canonicalKey()).pinnedFrets(),
                    "ChordPulse pin edits must not overwrite the previous Real Loops track's pin file");
        } finally {
            closeRuntime(mgr, rt);
        }
    }

    /** Test 7 (R7, R8, R10): Missing track leaves scope & pin file untouched; flush preserves recent edits; loadProfile updates last-profile.json. */
    @Test
    void missingTrackProfileLeavesScopeAndPinFileUntouchedAndFlushesRecentEditsAndUpdatesLastSession() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_r7");
        createTrack(loopsDir.resolve("track_a"), "track_a", "Track A in Am", 115.0, "Am", "G");
        createTrack(loopsDir.resolve("track_b"), "track_b", "Track B in Am", 122.0, "Am", "F");
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_r7.json"));
        List<RealLoopTrack> tracks = repo.scanTracks();
        RealLoopTrack trackA = tracks.stream().filter(t -> t.id().equals("track_a")).findFirst().orElseThrow();
        RealLoopTrack trackB = tracks.stream().filter(t -> t.id().equals("track_b")).findFirst().orElseThrow();

        StudioApp.StudioRuntime rt = assembleIsolatedRuntime(repo);
        rt.profileManager().close();
        StudioProfileStore isolatedStore = new StudioProfileStore(tempDir.resolve("profiles_r7"));
        StudioProfileManager mgr = new StudioProfileManager(
                isolatedStore, rt.voicingService(), rt.fretboardViewService(), rt.coordinator(), rt.tempoConductor(),
                repo, rt.realLoopsTab()::cachedTracks, rt.mrtConsole(), rt.ladderConductor(),
                rt.roulettePanel(), rt.bus(), rt.sessionGate(), true);
        try {
            ActiveChord am = com.studio.harmonic.realloops.RealLoopChordParser.parseChord("Am", null, 0, 0, 4);
            var amId = ChordVoicingService.resolveIdentity(am);
            List<VoicingOption> opts = rt.voicingService().optionsForChord(amId, false);
            VoicingOption highAm = opts.stream().filter(o -> o.centerFret() >= 9.0).findFirst().orElseThrow();
            VoicingOption lowAm = opts.stream().filter(o -> o.centerFret() <= 5.0).findFirst().orElseThrow();

            // Pre-populate a pin file for a track that is now missing on disk
            var existingMissingPins = com.studio.events.ChordViewProfileSnapshot.defaults()
                    .withChordConfig(amId.canonicalKey(),
                            com.studio.events.ChordVoicingConfig.empty().withPin(lowAm.fretSignature(), lowAm.badge(), false));
            isolatedStore.saveTrackChordView("realloop:ghost_track", existingMissingPins);

            // Load Track A, make a pin edit (R8: < 1.2s ago, timer still pending)
            rt.coordinator().loadRealLoopTrack(trackA, false);
            flushEdt();
            rt.voicingService().pinOption(amId, highAm);

            // Build a named profile pointing to Track B (so we can verify R8 flush + R10 last-profile write)
            var profileB = new StudioProfileSnapshot(
                    StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                    "profile-b", "Profile B", System.currentTimeMillis(),
                    com.studio.events.ChordViewProfileSnapshot.defaults().withChordConfig(
                            amId.canonicalKey(),
                            com.studio.events.ChordVoicingConfig.empty().withPin(lowAm.fretSignature(), lowAm.badge(), false)),
                    new StudioProfileSnapshot.HarmonicProfileState(
                            "REAL_LOOPER", "track_b", "Track B in Am", 0,
                            "guitar_plus_keys", 122.0, "locked", 0.0, -12.0, false,
                            null, 0, 120, true, 0.72, false, false),
                    null, null);

            // Load Profile B on EDT right away before the 1.2s autosave timer fires:
            // R8: Track A's pending pin edit MUST have been flushed before loading Profile B!
            // R10: last-profile.json MUST be updated immediately by loadProfile!
            SwingUtilities.invokeAndWait(() -> mgr.loadProfile(profileB, false));
            flushEdt();
            assertEquals(highAm.fretSignature(),
                    isolatedStore.loadTrackChordView("realloop:track_a").orElseThrow()
                            .configFor(amId.canonicalKey()).pinnedFrets(),
                    "R8: pending autosave on outgoing Track A must flush before profile load");
            assertEquals("Profile B",
                    isolatedStore.loadLastSession().orElseThrow().name(),
                    "R10: loadProfile must persist last-profile.json instead of skipping behind restoring flag");

            // Now load a profile whose Real Loop track is missing ("ghost_track"):
            var missingProfile = new StudioProfileSnapshot(
                    StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                    "ghost-profile", "Ghost Profile", System.currentTimeMillis(),
                    com.studio.events.ChordViewProfileSnapshot.defaults().withChordConfig(
                            amId.canonicalKey(),
                            com.studio.events.ChordVoicingConfig.empty().withPin(highAm.fretSignature(), highAm.badge(), false)),
                    new StudioProfileSnapshot.HarmonicProfileState(
                            "REAL_LOOPER", "ghost_track", "Missing Track", 0,
                            "guitar_plus_keys", 115.0, "locked", 0.0, -12.0, false,
                            null, 0, 120, true, 0.72, false, false),
                    null, null);
            String[] msgHolder = new String[1];
            SwingUtilities.invokeAndWait(() -> msgHolder[0] = mgr.loadProfile(missingProfile, false));
            flushEdt();
            assertTrue(msgHolder[0].contains("not found"));

            // R7: ghost_track's pin file on disk MUST remain untouched (still lowAm, not overwritten with highAm)
            assertEquals(lowAm.fretSignature(),
                    isolatedStore.loadTrackChordView("realloop:ghost_track").orElseThrow()
                            .configFor(amId.canonicalKey()).pinnedFrets(),
                    "R7: missing track's pin file must not be overwritten");
            // And scope must still be Track B (not claimed as ghost_track)
            assertEquals("realloop:track_b", mgr.activeTrackScopeKey(),
                    "R7: scope key must remain unchanged when profile track is missing");

            // F11: toggling a fretboard setting after a missing-track profile load must NOT overwrite Track B's pin file!
            rt.fretboardViewService().setShowMoneyNote(false);
            mgr.saveLastSessionNow();
            assertEquals(lowAm.fretSignature(),
                    isolatedStore.loadTrackChordView("realloop:track_b").orElseThrow()
                            .configFor(amId.canonicalKey()).pinnedFrets(),
                    "F11: missing-track profile pins must never overwrite the previous track's pin file on fretboard toggle");
        } finally {
            closeRuntime(mgr, rt);
        }
    }

    /** A8 & A9: persistence failures surface in profile chip; profile load uses cached track list without rescan. */
    @Test
    void persistenceFailureShowsWarningInProfileChipAndProfileLoadSkipsLibraryRescan() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_a89");
        createTrack(loopsDir.resolve("track_a"), "track_a", "Track A in Am", 115.0, "Am", "G");
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_a89.json"));
        List<RealLoopTrack> scanned = repo.scanTracks();
        assertEquals(1, scanned.size());

        StudioApp.StudioRuntime rt = assembleIsolatedRuntime(repo);
        rt.profileManager().close();
        // Wait for RealLoopsTabPanel's initial async scan to complete
        long deadline = System.currentTimeMillis() + 5000L;
        while (rt.realLoopsTab().cachedTracks().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20L);
        }
        assertEquals(1, rt.realLoopsTab().cachedTracks().size());

        // Point store at a regular file so saving track pins / last-profile throws IOException (A8)
        Path blockedRoot = tempDir.resolve("not_a_directory");
        Files.writeString(blockedRoot, "blocking-file");
        StudioProfileStore failingStore = new StudioProfileStore(blockedRoot);
        StudioProfileManager mgr = new StudioProfileManager(
                failingStore, rt.voicingService(), rt.coordinator(), rt.tempoConductor(),
                repo, rt.realLoopsTab()::cachedTracks, rt.mrtConsole(), rt.roulettePanel(), rt.bus(), true);

        com.studio.app.StudioMenuBar[] menuHolder = new com.studio.app.StudioMenuBar[1];
        SwingUtilities.invokeAndWait(() -> menuHolder[0] = new com.studio.app.StudioMenuBar(
                null, rt.performancePanel(), rt.coordinator(), rt.tempoConductor(), mgr,
                repo, null, rt.llmHandle(), null, rt.bus(), null));
        try {
            int scansBeforeLoad = repo.scanCount();
            var profileA = new StudioProfileSnapshot(
                    StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                    "profile-a", "Profile A", System.currentTimeMillis(),
                    com.studio.events.ChordViewProfileSnapshot.defaults(),
                    new StudioProfileSnapshot.HarmonicProfileState(
                            "REAL_LOOPER", "track_a", "Track A in Am", 0,
                            "guitar_plus_keys", 115.0, "locked", 0.0, -12.0, false,
                            null, 0, 120, true, 0.72, false, false),
                    null, null);

            SwingUtilities.invokeAndWait(() -> mgr.loadProfile(profileA, false));
            SwingUtilities.invokeAndWait(() -> { }); // flush profileListener invokeLater

            // A9: zero library rescans triggered during loadProfile
            assertEquals(scansBeforeLoad, repo.scanCount(),
                    "loadProfile must look up track from cached list instead of rescanning library");
            assertEquals("track_a", rt.coordinator().realLooper().loadedTrack().id());

            // A8: persistence failure recorded on manager and surfaced in profile chip
            assertFalse(mgr.lastPersistenceWarning().isBlank(),
                    "Persistence failure must populate lastPersistenceWarning()");
            assertTrue(menuHolder[0].profileButtonText().contains("save error"),
                    "Profile chip must surface persistence warning, got: " + menuHolder[0].profileButtonText());
        } finally {
            SwingUtilities.invokeAndWait(() -> menuHolder[0].close());
            closeRuntime(mgr, rt);
        }
    }

    /** Test 14 (R1, R2): onHarmonicEngineChanged runs on the UI dispatcher when published from a non-UI thread. */
    @Test
    void onHarmonicEngineChangedRunsOnUiDispatcherWhenPublishedOffUiThread() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_t14");
        createTrack(loopsDir.resolve("track_a"), "track_a", "Track A in Am", 115.0, "Am", "G");
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_t14.json"));
        RealLoopTrack trackA = repo.scanTracks().get(0);

        List<Runnable> uiQueue = new java.util.concurrent.CopyOnWriteArrayList<>();
        com.studio.events.StudioEventBus injectableBus = new com.studio.events.StudioEventBus(uiQueue::add);
        com.studio.harmonic.AudiationController audiation = new com.studio.harmonic.AudiationController();
        com.studio.harmonic.HarmonicBridgeService cp = new com.studio.harmonic.HarmonicBridgeService(
                new FakeChordPulseApi(), injectableBus, uiQueue::add, System::nanoTime, audiation,
                0L, false, false, 120L, true, 0.72, false);
        com.studio.harmonic.realloops.WavSectionLooperEngine looper =
                new com.studio.harmonic.realloops.WavSectionLooperEngine(
                        new com.studio.harmonic.realloops.FakePcmAudioSink(), injectableBus, System::nanoTime,
                        audiation, "System Default",
                        com.studio.harmonic.realloops.StemMixMode.GUITAR_PLUS_KEYS, 0.0, false);
        com.studio.harmonic.StudioHarmonicCoordinator coord = new com.studio.harmonic.StudioHarmonicCoordinator(
                cp, looper, audiation, injectableBus, System::nanoTime);

        ChordVoicingService voicing = new ChordVoicingService();
        StudioProfileStore store = new StudioProfileStore(tempDir.resolve("profiles_t14"));
        StudioProfileManager mgr = new StudioProfileManager(
                store, voicing, coord, null, repo, null, null, null, injectableBus, false);
        try {
            // Publish from a background worker thread (like audio relay / real-loops-io)
            Thread worker = new Thread(() -> {
                try {
                    coord.loadRealLoopTrack(trackA, false);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }, "test-non-ui-publisher");
            worker.start();
            worker.join(5000L);

            // BEFORE draining the UI dispatcher queue, onHarmonicEngineChanged MUST NOT have run on the worker thread!
            assertEquals(StudioProfileManager.SESSION_SCOPE_KEY, mgr.activeTrackScopeKey(),
                    "onHarmonicEngineChanged must NOT run synchronously on the publishing non-UI thread");
            assertFalse(uiQueue.isEmpty(), "Expected EDT_ORDERED tasks queued for UI dispatcher");

            // Drain UI dispatcher -> NOW scope switches to track_a cleanly on the UI thread!
            while (!uiQueue.isEmpty()) {
                List<Runnable> batch = List.copyOf(uiQueue);
                uiQueue.clear();
                for (Runnable r : batch) {
                    r.run();
                }
            }
            assertEquals("realloop:track_a", mgr.activeTrackScopeKey(),
                    "Draining UI dispatcher must execute onHarmonicEngineChanged and switch scope");
        } finally {
            mgr.close();
            voicing.close();
            coord.close();
            injectableBus.close();
        }
    }

    /**
     * Test 1 (Q2.2, B3): Restore sends exactly one prompt decision both when connected and when offline
     * during load and connected afterwards, and syncs GlideEngine activePresetId without extra dispatch.
     */
    @Test
    void restoreSendsExactlyOnePromptBothConnectedAndOfflineAndFallsBackToSingleSectionRung() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_b3");
        createMultiSectionTrack(loopsDir.resolve("multi"), "multi", "Multi Section Jam", 112.0);
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_b3.json"));
        repo.scanTracks();

        FakeMrtApi mrtApi = new FakeMrtApi();
        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                StudioSettings.defaults(), new FakeChordPulseApi(), mrtApi, new FakeMusicCoCaBridge(),
                new LlmClientHandle(new DemoJamArchitectLlm()), null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_b3.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets_b3"),
                repo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];
        try {
            // Prime connected status in MrtConsolePanel
            rt.mrtDriver().submit(com.mrt3.control.api.MrtApi::status);
            rt.mrtDriver().awaitIdle();
            flushEdt();

            // Capture a baseline snapshot, then build a profile with an explicit saved preset ("pocket_gain_quiet")
            // while saved section index 2 recommends "peak" -> saved preset MUST win with exactly 1 push!
            var baseMrt = rt.mrtConsole().captureSnapshot();
            var mrtWithPreset = new com.mrt3.control.model.MrtConsoleSnapshot(
                    baseMrt.schemaVersion(), baseMrt.modelName(), baseMrt.ladderId(),
                    "pocket_gain_quiet", "", baseMrt.pinRoles(), baseMrt.promptGlide(),
                    baseMrt.knobGlideFromId(), baseMrt.knobGlideToId(), baseMrt.knobGlide(),
                    baseMrt.knobs(), baseMrt.roles(), baseMrt.knobGlideExpanded(), baseMrt.advancedKnobsExpanded());
            var profileWithPreset = new StudioProfileSnapshot(
                    StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                    "saved-preset", "Saved Preset Wins", System.currentTimeMillis(),
                    com.studio.events.ChordViewProfileSnapshot.defaults(),
                    new StudioProfileSnapshot.HarmonicProfileState(
                            "REAL_LOOPER", "multi", "Multi Section Jam", 2,
                            "guitar_plus_keys", 112.0, "locked", 0.0, -12.0, false,
                            null, 0, 120, true, 0.72, false, false),
                    mrtWithPreset, null);

            // Case 1A: Connected during loadProfile
            int before1 = mrtApi.recordedCalls().size();
            SwingUtilities.invokeAndWait(() -> rt.profileManager().loadProfile(profileWithPreset, false));
            flushEdt();
            rt.mrtDriver().awaitIdle();
            flushEdt();

            List<String> calls1 = mrtApi.recordedCalls().subList(before1, mrtApi.recordedCalls().size());
            List<String> pushes1 = calls1.stream()
                    .filter(c -> c.startsWith("preset:") || c.startsWith("prompt:"))
                    .toList();
            assertEquals(1, pushes1.size(), "Connected restore must issue exactly 1 prompt push, got " + calls1);
            assertTrue(pushes1.get(0).startsWith("preset:pocket_gain_quiet"),
                    "Saved preset must win over section rung, got " + pushes1);
            assertEquals("pocket_gain_quiet", rt.glideEngine().snapshot().activePresetId(),
                    "GlideEngine must mark saved preset active without dispatching");

            // Case 1B: Offline during loadProfile, then connected afterwards
            mrtApi.setConnected(false);
            rt.mrtDriver().submit(com.mrt3.control.api.MrtApi::status);
            rt.mrtDriver().awaitIdle();
            flushEdt();

            // Put a different preset in GlideEngine first so we verify sync
            rt.glideEngine().markActivePreset("pocket_gain_peak");
            int before2 = mrtApi.recordedCalls().size();
            SwingUtilities.invokeAndWait(() -> rt.profileManager().loadProfile(profileWithPreset, false));
            flushEdt();
            rt.mrtDriver().awaitIdle();
            flushEdt();

            // While offline, zero presets applied yet; now reconnect and poll status
            mrtApi.setConnected(true);
            rt.mrtDriver().submit(com.mrt3.control.api.MrtApi::status);
            rt.mrtDriver().awaitIdle();
            flushEdt();
            rt.mrtDriver().awaitIdle();
            flushEdt();

            List<String> calls2 = mrtApi.recordedCalls().subList(before2, mrtApi.recordedCalls().size());
            List<String> pushes2 = calls2.stream()
                    .filter(c -> c.startsWith("preset:") || c.startsWith("prompt:"))
                    .toList();
            assertEquals(1, pushes2.size(),
                    "Offline->connected restore must issue exactly 1 prompt push, got " + calls2);
            assertTrue(pushes2.get(0).startsWith("preset:pocket_gain_quiet"));
            assertEquals("pocket_gain_quiet", rt.glideEngine().snapshot().activePresetId());

            // Case 1C: Profile with NO saved preset/text prompt -> falls back to 1 explicit applySectionRung (section 2 = peak)
            var mrtNoPrompt = new com.mrt3.control.model.MrtConsoleSnapshot(
                    baseMrt.schemaVersion(), baseMrt.modelName(), baseMrt.ladderId(),
                    "", "", baseMrt.pinRoles(), baseMrt.promptGlide(),
                    baseMrt.knobGlideFromId(), baseMrt.knobGlideToId(), baseMrt.knobGlide(),
                    baseMrt.knobs(), baseMrt.roles(), baseMrt.knobGlideExpanded(), baseMrt.advancedKnobsExpanded());
            var profileNoPrompt = new StudioProfileSnapshot(
                    StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                    "no-prompt", "Section Rung Fallback", System.currentTimeMillis(),
                    com.studio.events.ChordViewProfileSnapshot.defaults(),
                    new StudioProfileSnapshot.HarmonicProfileState(
                            "REAL_LOOPER", "multi", "Multi Section Jam", 2,
                            "guitar_plus_keys", 112.0, "locked", 0.0, -12.0, false,
                            null, 0, 120, true, 0.72, false, false),
                    mrtNoPrompt, null);

            int before3 = mrtApi.recordedCalls().size();
            SwingUtilities.invokeAndWait(() -> rt.profileManager().loadProfile(profileNoPrompt, false));
            flushEdt();
            rt.mrtDriver().awaitIdle();
            flushEdt();

            List<String> calls3 = mrtApi.recordedCalls().subList(before3, mrtApi.recordedCalls().size());
            List<String> pushes3 = calls3.stream()
                    .filter(c -> c.startsWith("preset:") || c.startsWith("prompt:"))
                    .toList();
            assertEquals(1, pushes3.size(),
                    "Profile without saved prompt must issue exactly 1 applySectionRung push, got " + calls3);
            assertTrue(pushes3.get(0).startsWith("preset:pocket_gain_peak"),
                    "Fallback push must target saved section 2's peak rung, got " + pushes3);
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    /**
     * Test 2 (Q2.2 invariants 2 & 3, B3 & B4): Restoring a profile at saved section index > 0
     * publishes exactly ONE SectionChangedEvent (-1 -> savedIndex) and does NOT start a stone walk.
     */
    @Test
    void restoreAtSavedSectionGreaterThanZeroEmitsOneSectionEventAndStartsNoStoneWalk() throws Exception {
        Path loopsDir = tempDir.resolve("real_loops_b4");
        createMultiSectionTrack(loopsDir.resolve("multi"), "multi", "Multi Section Jam", 112.0);
        RealLoopLibraryRepository repo = new RealLoopLibraryRepository(
                loopsDir, List.of(), tempDir.resolve("rl_favs_b4.json"));
        repo.scanTracks();

        FakeMrtApi mrtApi = new FakeMrtApi();
        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                StudioSettings.defaults(), new FakeChordPulseApi(), mrtApi, new FakeMusicCoCaBridge(),
                new LlmClientHandle(new DemoJamArchitectLlm()), null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_b4.json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets_b4"),
                repo, "SIM", true, true, null));
        StudioApp.StudioRuntime rt = holder[0];

        List<StudioEvent.SectionChangedEvent> sectionEvents = new java.util.concurrent.CopyOnWriteArrayList<>();
        rt.bus().subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, sectionEvents::add);
        try {
            rt.mrtDriver().submit(com.mrt3.control.api.MrtApi::status);
            rt.mrtDriver().awaitIdle();
            flushEdt();

            // Put GlideEngine on rung 0 with smoothTransitions + useGlideStones ON (the exact condition for a 6s stone walk!)
            rt.glideEngine().setConfig(com.mrt3.control.glide.GlideConfig.DEFAULT
                    .withSmoothTransitions(true).withUseGlideStones(true));
            rt.glideEngine().markActivePreset("pocket_gain_quiet");

            var baseMrt = rt.mrtConsole().captureSnapshot();
            var mrtNoPrompt = new com.mrt3.control.model.MrtConsoleSnapshot(
                    baseMrt.schemaVersion(), baseMrt.modelName(), baseMrt.ladderId(),
                    "", "", baseMrt.pinRoles(),
                    com.mrt3.control.glide.GlideConfig.DEFAULT.withSmoothTransitions(true).withUseGlideStones(true),
                    baseMrt.knobGlideFromId(), baseMrt.knobGlideToId(), baseMrt.knobGlide(),
                    baseMrt.knobs(), baseMrt.roles(), baseMrt.knobGlideExpanded(), baseMrt.advancedKnobsExpanded());
            var profileSec2 = new StudioProfileSnapshot(
                    StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                    "sec2", "Section 2 Restore", System.currentTimeMillis(),
                    com.studio.events.ChordViewProfileSnapshot.defaults(),
                    new StudioProfileSnapshot.HarmonicProfileState(
                            "REAL_LOOPER", "multi", "Multi Section Jam", 2,
                            "guitar_plus_keys", 112.0, "locked", 0.0, -12.0, false,
                            null, 0, 120, true, 0.72, false, false),
                    mrtNoPrompt, null);

            sectionEvents.clear();
            SwingUtilities.invokeAndWait(() -> rt.profileManager().loadProfile(profileSec2, false));
            flushEdt();
            rt.mrtDriver().awaitIdle();
            flushEdt();

            // B4: Exactly ONE SectionChangedEvent directly into section 2 (not 0 then 2)
            assertEquals(1, sectionEvents.size(),
                    "Restore at section 2 must emit exactly 1 SectionChangedEvent, got " + sectionEvents);
            assertEquals(-1, sectionEvents.get(0).previousSectionIndex());
            assertEquals(2, sectionEvents.get(0).activeSectionIndex());
            assertEquals(2, rt.coordinator().realLooper().activeSectionIndex());

            // Test 2: No stepping-stone walk started on restore!
            assertFalse(rt.glideEngine().snapshot().transitioning(),
                    "Restoring saved section > 0 must NOT start a stepping-stone walk");

            // Also verify loadProfileAsync decodes off-EDT and installs via StudioSessionGate cleanly
            var asyncResult = rt.profileManager()
                    .loadProfileAsync(profileSec2, false, null)
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
            flushEdt();
            assertTrue(asyncResult.contains("Section 2 Restore"), "Unexpected async result: " + asyncResult);
            assertEquals(2, rt.coordinator().realLooper().activeSectionIndex());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                rt.performancePanel().close();
                rt.roulettePanel().close();
                rt.realLoopsTab().close();
            });
            rt.shutdownAll().run();
        }
    }

    private static void createMultiSectionTrack(Path dir, String id, String title, double bpm) throws IOException {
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
                      "id": "A", "name": "Quiet Intro", "bars": 2, "recommendedRung": "quiet", "recommendedEnergy": 0.20,
                      "stems": {"guitar": "g.wav", "other": "o.wav"},
                      "chords": [{"bar": 0, "beat": 0, "beats": 8, "symbol": "Am"}]
                    },
                    {
                      "id": "B", "name": "Groove", "bars": 2, "recommendedRung": "groove", "recommendedEnergy": 0.50,
                      "stems": {"guitar": "g.wav", "other": "o.wav"},
                      "chords": [{"bar": 0, "beat": 0, "beats": 8, "symbol": "G"}]
                    },
                    {
                      "id": "C", "name": "Peak Hose", "bars": 2, "recommendedRung": "peak", "recommendedEnergy": 0.95,
                      "stems": {"guitar": "g.wav", "other": "o.wav"},
                      "chords": [{"bar": 0, "beat": 0, "beats": 8, "symbol": "F"}]
                    }
                  ]
                }
                """, id, title, bpm));
    }

    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> { });
    }

    private StudioApp.StudioRuntime assembleIsolatedRuntime(RealLoopLibraryRepository repo) throws Exception {
        StudioApp.StudioRuntime[] holder = new StudioApp.StudioRuntime[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = StudioApp.assembleCockpit(
                StudioSettings.defaults(), new FakeChordPulseApi(), new FakeMrtApi(), new FakeMusicCoCaBridge(),
                new LlmClientHandle(new DemoJamArchitectLlm()), null, null,
                ProgressionCorpus.loadBuiltInFallback(),
                new FavoritesStore(tempDir.resolve("favs_" + System.nanoTime() + ".json")),
                tempDir.resolve("empty.sqlite"), List.of(), tempDir.resolve("presets"),
                repo, "SIM", true, true, null));
        return holder[0];
    }

    private static void closeRuntime(StudioProfileManager mgr, StudioApp.StudioRuntime rt) throws Exception {
        mgr.close();
        SwingUtilities.invokeAndWait(() -> {
            rt.performancePanel().close();
            rt.roulettePanel().close();
            rt.realLoopsTab().close();
        });
        rt.shutdownAll().run();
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
