package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSettings;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9FxProfile;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankTier;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.PitchSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.Register;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.ResonatorSyncMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig.SynthSyncMode;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9MusicalSyncUiTest {

    @TempDir
    Path tempDir;

    @Test
    void tab5AndDrawerShareMusicalSyncBankSlotsCaptureAndUndo() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);

        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(true), 0L);
        Fm9FxProfileStore profileStore = new Fm9FxProfileStore(tempDir.resolve("fx-profiles"));

        AtomicReference<Fm9MusicalSyncConfig> persistedConfig = new AtomicReference<>();
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, profileStore, () -> "Key E Dorian",
                null, persistedConfig::set, bus);

        AtomicInteger openSyncFxTabCount = new AtomicInteger();
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];

        try {
            SwingUtilities.invokeAndWait(() -> {
                tabHolder[0] = new Fm9RigTabPanel(controller);
                drawerHolder[0] = new Fm9ToneDrawer(
                        controller,
                        () -> { },
                        () -> {
                            openSyncFxTabCount.incrementAndGet();
                            tabHolder[0].selectSyncFxProfilesTab();
                        }
                );
            });
            Fm9RigTabPanel rigTab = tabHolder[0];
            Fm9ToneDrawer drawer = drawerHolder[0];

            // Hydrate live FM9 grid
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            flushEdt();

            // 1. Tab 5 shows all 11 factory profiles & syncs Track Key badge in BOTH Tab 5 and Drawer strip
            SwingUtilities.invokeAndWait(() -> {
                rigTab.selectSyncFxProfilesTab();
                assertEquals(11, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "All 11 FW 13.00 factory profiles must be listed");
                assertEquals("1:Harm", drawer.bankSlotButton(0).getText());
                assertEquals("2:Shim", drawer.bankSlotButton(1).getText());
                assertEquals("3:Arp", drawer.bankSlotButton(2).getText());
                assertEquals("4:Reso", drawer.bankSlotButton(3).getText());
            });

            // Publish ArrangementLoadedEvent with E Dorian -> header pills & context summary update live
            JamSectionSummary sec = new JamSectionSummary(
                    "s1", "Dark Groove", "groove", "E", "Dorian", 8, 110, "", null, "Em7 | A7");
            bus.publish(new StudioEvent.ArrangementLoadedEvent(
                    "E Dorian Vamp", List.of(sec), 0, System.nanoTime()));
            musicalSync.awaitIdleForTest();
            flushEdt();

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(rigTab.syncKeyPillText().contains("E Dor"),
                        "Tab 5 Sync Key pill must reflect E Dorian: " + rigTab.syncKeyPillText());
                assertTrue(drawer.syncKeyStripBadgeText().contains("E Dor"),
                        "Drawer 30 px strip badge must reflect E Dorian: " + drawer.syncKeyStripBadgeText());
                assertTrue(rigTab.fxProfilePanel().contextSummaryText().contains("E Dor"),
                        "Sync FX Panel summary must show E Dor: " + rigTab.fxProfilePanel().contextSummaryText());
            });

            // 2. Manual override via KeyContextChangedEvent updates both panels
            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    "G", "MIXOLYDIAN", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            musicalSync.awaitIdleForTest();
            flushEdt();

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(rigTab.syncKeyPillText().contains("G Mixo"),
                        "Manual override must update Tab 5 pill: " + rigTab.syncKeyPillText());
                assertTrue(drawer.syncKeyStripBadgeText().contains("G Mixo"),
                        "Manual override must update Drawer badge: " + drawer.syncKeyStripBadgeText());
                assertTrue(rigTab.fxProfilePanel().contextSummaryText().contains("Manual: G Mixo"),
                        "Manual override must be labeled Manual: " + rigTab.fxProfilePanel().contextSummaryText());
            });

            // 3. Free heavy PLEX 1 + MULTITAP 1 on Preset 017 to model a typical ~46.5% preset, then load Lite Bank!
            int pitch1Eid = catalog.block("PITCH").orElseThrow().effectIdForInstance(1).orElseThrow();
            assertTrue(controller.liveGrid().findEffectId(pitch1Eid).isEmpty(),
                    "Preset 017 baseline should not have PITCH 1 yet");
            assertTrue(engine.deviceClient().deleteCell(2, 8, true).ok(), "Free PLEX 1");
            assertTrue(engine.deviceClient().deleteCell(2, 7, true).ok(), "Free MULTITAP 1");
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            flushEdt();

            SwingUtilities.invokeAndWait(() -> controller.loadSyncPerformanceBankAsync(BankTier.LITE, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();

            assertTrue(controller.liveGrid().findEffectId(pitch1Eid).isPresent(),
                    "Lite Bank must place PITCH 1 on the grid");
            assertTrue(controller.snapshotStatus().undoAvailable(),
                    "Bank load must arm Undo cleanly");

            // Slot 0 (1:Harm) activates via Tier 0 -> isBankSlotActive(0) == true
            SwingUtilities.invokeAndWait(() -> controller.toggleBankSlotAsync(0));
            controller.awaitWorkerIdleForTest();
            flushEdt();

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isBankSlotActive(0), "Slot 0 (1:Harm) must be active after toggle");
                assertTrue(drawer.bankSlotButton(0).isSelected());
                assertFalse(drawer.bankSlotButton(1).isSelected());
            });

            // Switch to Slot 1 (2:Shim) -> Tier 0 channel flip on PITCH 1
            SwingUtilities.invokeAndWait(() -> controller.toggleBankSlotAsync(1));
            controller.awaitWorkerIdleForTest();
            flushEdt();

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isBankSlotActive(1), "Slot 1 (2:Shim) must be active");
                assertFalse(controller.isBankSlotActive(0), "Slot 0 must deactivate when switching to Slot 1");
                assertTrue(drawer.bankSlotButton(1).isSelected());
            });

            // Clicking active Slot 1 again bypasses PITCH 1 cleanly
            SwingUtilities.invokeAndWait(() -> controller.toggleBankSlotAsync(1));
            controller.awaitWorkerIdleForTest();
            flushEdt();

            SwingUtilities.invokeAndWait(() -> {
                assertFalse(controller.isBankSlotActive(1), "Re-clicking active slot must bypass it");
                assertFalse(drawer.bankSlotButton(1).isSelected());
            });

            // 4. "+ Save Live Block" captures selected block cleanly into disk store (zero LLM)
            GridCoord pitchCoord = controller.liveGrid().findEffectId(pitch1Eid).orElseThrow();
            SwingUtilities.invokeAndWait(() -> {
                controller.setSelectedCoord(pitchCoord);
                Fm9FxProfile captured = controller.captureSelectedBlockAsProfile(
                        "My Live Shimmer", "Captured from PITCH 1").orElse(null);
                assertNotNull(captured, "Capturing selected PITCH 1 must succeed");
                assertEquals("PITCH", captured.targetFamily());
                assertEquals(12, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "User-captured profile must appear immediately in Tab 5 library");
            });

            Fm9FxProfileStore reloaded = new Fm9FxProfileStore(tempDir.resolve("fx-profiles"));
            assertTrue(reloaded.listAll().stream()
                    .anyMatch(p -> "My Live Shimmer".equals(p.name())),
                    "Captured user profile must persist across store reload");

            // 5. Updating Sync Key config fires persistence callback
            SwingUtilities.invokeAndWait(() -> controller.setMusicalSyncConfig(
                    controller.musicalSync().config().withPitchMode(PitchSyncMode.EVERY_CHORD)));
            assertNotNull(persistedConfig.get());
            assertEquals(PitchSyncMode.EVERY_CHORD, persistedConfig.get().pitchMode());

            // 6. Single Undo unwinds Lite Bank + Tier 0 switches cleanly back to baseline Preset 017!
            SwingUtilities.invokeAndWait(controller::undoAsync);
            controller.awaitWorkerIdleForTest();
            flushEdt();

            assertTrue(controller.liveGrid().findEffectId(pitch1Eid).isEmpty(),
                    "Single Undo must remove Lite Bank PITCH 1 and restore pre-bank baseline");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (drawerHolder[0] != null) {
                    drawerHolder[0].close();
                }
                if (tabHolder[0] != null) {
                    tabHolder[0].close();
                }
            });
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }

    @Test
    void studioSettingsRoundTripsMusicalSyncFieldsAndMigratesLegacyJson() throws Exception {
        Path legacyFile = tempDir.resolve("legacy-studio.json");
        Files.writeString(legacyFile, """
                {
                  "chordPulseUrl": "http://127.0.0.1:8765",
                  "fm9SyncBpmEnabled": true,
                  "fm9HeadphonesMode": true
                }
                """);

        // Legacy file without musical-sync keys loads exact approved defaults
        StudioSettings migrated = StudioSettings.loadOrDefault(legacyFile);
        assertTrue(migrated.fm9SyncBpmEnabled());
        assertTrue(migrated.fm9HeadphonesMode());
        assertTrue(migrated.fm9SyncKeyEnabled());
        assertEquals("smart_chords", migrated.fm9PitchSyncMode());
        assertEquals("live_chords", migrated.fm9ResonatorSyncMode());
        assertEquals("song_key_drone", migrated.fm9SynthSyncMode());
        assertEquals("low", migrated.fm9ResonatorRegister());
        assertEquals("low", migrated.fm9SynthRegister());
        assertTrue(migrated.fm9ResonatorSkipShortChords());

        // Save customized musical sync config and reload
        StudioSettings updated = migrated.withFm9MusicalSync(
                false,
                PitchSyncMode.EVERY_CHORD.wireKey(),
                ResonatorSyncMode.SONG_KEY.wireKey(),
                SynthSyncMode.LIVE_CHORDS_TRIAD.wireKey(),
                Register.MID.wireKey(),
                Register.HIGH.wireKey(),
                false
        );
        Path savedFile = tempDir.resolve("updated-studio.json");
        updated.save(savedFile);

        StudioSettings reloaded = StudioSettings.loadOrDefault(savedFile);
        Fm9MusicalSyncConfig cfg = Fm9MusicalSyncConfig.fromSettings(reloaded);
        assertFalse(cfg.enabled());
        assertEquals(PitchSyncMode.EVERY_CHORD, cfg.pitchMode());
        assertEquals(ResonatorSyncMode.SONG_KEY, cfg.resonatorMode());
        assertEquals(SynthSyncMode.LIVE_CHORDS_TRIAD, cfg.synthMode());
        assertEquals(Register.MID, cfg.resonatorRegister());
        assertEquals(Register.HIGH, cfg.synthRegister());
        assertFalse(cfg.resonatorSkipShortChords());
    }

    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> { });
    }
}
