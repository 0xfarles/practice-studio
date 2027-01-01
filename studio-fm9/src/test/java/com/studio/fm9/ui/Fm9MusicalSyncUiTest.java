package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JComboBox;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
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
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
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

            // 1. Tab 5 shows all 37 factory profiles & syncs Track Key badge in BOTH Tab 5 and Drawer strip
            SwingUtilities.invokeAndWait(() -> {
                rigTab.selectSyncFxProfilesTab();
                assertEquals(37, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "All 37 FW 13.00 factory profiles must be listed");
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
                assertEquals(38, rigTab.fxProfilePanel().visibleProfileRowCount(),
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
        assertEquals("live_chords", migrated.fm9MultitapSyncMode());
        assertEquals("live_chords", migrated.fm9AuxSyncMode());

        // Save customized musical sync config and reload
        StudioSettings updated = migrated.withFm9MusicalSync(
                false,
                PitchSyncMode.EVERY_CHORD.wireKey(),
                ResonatorSyncMode.SONG_KEY.wireKey(),
                SynthSyncMode.LIVE_CHORDS_TRIAD.wireKey(),
                Register.MID.wireKey(),
                Register.HIGH.wireKey(),
                false,
                ResonatorSyncMode.OFF.wireKey(),
                ResonatorSyncMode.SONG_KEY.wireKey()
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
        assertEquals(ResonatorSyncMode.OFF, cfg.multitapMode());
        assertEquals(ResonatorSyncMode.SONG_KEY, cfg.auxMode());
    }

    @Test
    void shuntButtonParksEffectInMemoryPreservingCablesAndBackButtonRestoresWithStrictSingleShuntFallback() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        sim.setStrictFm9SingleShunt(true); // Enforce real FM9 FW 13.00 1-SysEx-shunt hardware limit!
        sim.setResetBlockOnPlace(true);    // Hardware resets newly placed block -> proves 4-ch cache restores it!

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore profileStore = new Fm9FxProfileStore(tempDir.resolve("fx-profiles-shunt"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, profileStore, () -> "", null, null, bus);
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];

        try {
            SwingUtilities.invokeAndWait(() -> tabHolder[0] = new Fm9RigTabPanel(controller));
            Fm9RigTabPanel rigTab = tabHolder[0];

            // Customize Chorus 1 (R3:C8 -> row 2, col 7) Mix to 37% so we can verify bit-exact restore from memory!
            assertTrue(engine.rigApi().setParam("CHORUS", 1, "CHORUS_MIX", 37.0).ok());

            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            flushEdt();

            int chorusEid = catalog.block("CHORUS").orElseThrow().effectIdForInstance(1).orElseThrow();
            int flangerEid = catalog.block("FLANGER").orElseThrow().effectIdForInstance(1).orElseThrow();
            GridCoord chorusCoord = controller.liveGrid().findEffectId(chorusEid).orElseThrow();
            GridCoord flangerCoord = controller.liveGrid().findEffectId(flangerEid).orElseThrow();

            // 1. Select Chorus 1 -> Inspector shows "Shunt" button -> click it!
            SwingUtilities.invokeAndWait(() -> {
                controller.setSelectedCoord(chorusCoord);
                assertTrue(rigTab.inspectorPanel().isShuntButtonVisible());
                assertEquals("Shunt", rigTab.inspectorPanel().shuntButtonText());
                rigTab.inspectorPanel().clickShuntButton();
            });
            controller.awaitWorkerIdleForTest();
            flushEdt();

            // Chorus 1 is OFF hardware, replaced by true 0%-CPU Shunt with BOTH incoming & outgoing cables intact!
            assertTrue(controller.liveGrid().findEffectId(chorusEid).isEmpty(), "Chorus 1 must be off FM9");
            assertTrue(controller.liveGrid().cellAt(chorusCoord.row(), chorusCoord.col()).shunt(),
                    "1st shunted cell must use real hardware Shunt");
            assertFalse(controller.liveGrid().incomingNeighbors(chorusCoord.row(), chorusCoord.col()).isEmpty(),
                    "Incoming cable into shunted cell must stay connected");
            assertFalse(controller.liveGrid().outgoingNeighbors(chorusCoord.row(), chorusCoord.col()).isEmpty(),
                    "Outgoing cable out of shunted cell must stay connected");

            // UI still displays cached Chorus 1 ghost tile & Inspector flips to "← Back"!
            SwingUtilities.invokeAndWait(() -> {
                assertNotNull(controller.parkedBlockAt(chorusCoord));
                assertEquals(Fm9GridCanvas.CellKind.PARKED_SHUNT,
                        rigTab.gridCanvas().faceOf(chorusCoord.row(), chorusCoord.col()).kind());
                assertEquals("← Back", rigTab.inspectorPanel().shuntButtonText());
            });

            // 2. Shunt a SECOND block (Flanger 1) under strictFm9SingleShunt -> automatic VOLPAN bridge keeping cables!
            SwingUtilities.invokeAndWait(() -> {
                controller.setSelectedCoord(flangerCoord);
                assertEquals("Shunt", rigTab.inspectorPanel().shuntButtonText());
                rigTab.inspectorPanel().clickShuntButton();
            });
            controller.awaitWorkerIdleForTest();
            flushEdt();

            assertTrue(controller.liveGrid().findEffectId(flangerEid).isEmpty(), "Flanger 1 must be off FM9");
            assertFalse(controller.liveGrid().incomingNeighbors(flangerCoord.row(), flangerCoord.col()).isEmpty(),
                    "2nd shunted cell must keep incoming cable via VOLPAN bridge");
            assertFalse(controller.liveGrid().outgoingNeighbors(flangerCoord.row(), flangerCoord.col()).isEmpty(),
                    "2nd shunted cell must keep outgoing cable via VOLPAN bridge");
            SwingUtilities.invokeAndWait(() -> {
                assertNotNull(controller.parkedBlockAt(flangerCoord));
                assertTrue(controller.parkedBlockAt(flangerCoord).usesVolpanBridge(),
                        "2nd shunt under FM9 1-shunt limit must transparently use bypassed VOLPAN bridge");
                assertEquals(Fm9GridCanvas.CellKind.PARKED_SHUNT,
                        rigTab.gridCanvas().faceOf(flangerCoord.row(), flangerCoord.col()).kind());
                assertEquals("← Back", rigTab.inspectorPanel().shuntButtonText());
            });

            // 3. Click "← Back" on Flanger 1, then on Chorus 1 -> both restore with cables & Chorus Mix=37% intact!
            SwingUtilities.invokeAndWait(() -> rigTab.inspectorPanel().clickShuntButton());
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(flangerEid).isPresent(), "Flanger 1 must restore");

            SwingUtilities.invokeAndWait(() -> {
                controller.setSelectedCoord(chorusCoord);
                assertEquals("← Back", rigTab.inspectorPanel().shuntButtonText());
                rigTab.inspectorPanel().clickShuntButton();
            });
            controller.awaitWorkerIdleForTest();
            flushEdt();

            assertTrue(controller.liveGrid().findEffectId(chorusEid).isPresent(), "Chorus 1 must restore");
            assertFalse(controller.liveGrid().incomingNeighbors(chorusCoord.row(), chorusCoord.col()).isEmpty());
            assertFalse(controller.liveGrid().outgoingNeighbors(chorusCoord.row(), chorusCoord.col()).isEmpty());
            var restoredChorus = controller.fullSnapshot().blocks().stream()
                    .filter(b -> b.effectId() == chorusEid).findFirst().orElseThrow();
            assertEquals(37.0, restoredChorus.params().get("CHORUS_MIX").numericValue(), 0.5,
                    "Cached Chorus 1 Mix=37% must restore bit-for-bit from memory even after resetBlockOnPlace");
            SwingUtilities.invokeAndWait(() -> {
                assertEquals("Shunt", rigTab.inspectorPanel().shuntButtonText());
                assertEquals(Fm9GridCanvas.CellKind.BLOCK,
                        rigTab.gridCanvas().faceOf(chorusCoord.row(), chorusCoord.col()).kind());
            });

            // 4. Plain delete-open + placeShuntAt on empty cell between neighbors auto-connects both cables!
            assertTrue(engine.deviceClient().deleteCell(chorusCoord.row(), chorusCoord.col(), false).ok());
            assertTrue(engine.deviceClient().placeShuntAt(chorusCoord.row(), chorusCoord.col()).ok());
            var afterPlace = com.studio.fm9.grid.Fm9GridModel.fromSnapshot(
                    engine.deviceClient().readFullRigSnapshot(), catalog);
            assertFalse(afterPlace.incomingNeighbors(chorusCoord.row(), chorusCoord.col()).isEmpty(),
                    "placeShuntAt must auto-connect left neighbor");
            assertFalse(afterPlace.outgoingNeighbors(chorusCoord.row(), chorusCoord.col()).isEmpty(),
                    "placeShuntAt must auto-connect right neighbor");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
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
    void auditionSwapRemovesInstalledFxStackKeepsBothAndRoleBanksPinToDrawerStrip() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(50.0); // Plenty of headroom on default Preset 017 (has DELAY 1, no TREM/RESO/FILTER)
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);

        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore profileStore = new Fm9FxProfileStore(tempDir.resolve("fx-profiles-swap"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, profileStore, () -> "", null, null, bus);

        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];

        try {
            SwingUtilities.invokeAndWait(() -> {
                tabHolder[0] = new Fm9RigTabPanel(controller);
                drawerHolder[0] = new Fm9ToneDrawer(controller, () -> { }, () -> { });
            });
            Fm9RigTabPanel rigTab = tabHolder[0];
            Fm9ToneDrawer drawer = drawerHolder[0];

            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            flushEdt();

            int tremEid = catalog.block("TREMOLO").orElseThrow().effectIdForInstance(1).orElseThrow();
            int resoEid = catalog.block("RESONATOR").orElseThrow().effectIdForInstance(1).orElseThrow();
            int delayEid = catalog.block("DELAY").orElseThrow().effectIdForInstance(1).orElseThrow();
            int filterEid = catalog.block("FILTER").orElseThrow().effectIdForInstance(1).orElseThrow();

            assertTrue(controller.liveGrid().findEffectId(delayEid).isPresent(), "Preset 017 starts with DELAY 1");
            assertTrue(controller.liveGrid().findEffectId(tremEid).isEmpty(), "Preset 017 has no TREMOLO 1");
            assertTrue(controller.liveGrid().findEffectId(resoEid).isEmpty(), "Preset 017 has no RESONATOR 1");
            assertTrue(controller.liveGrid().findEffectId(filterEid).isEmpty(), "Preset 017 has no FILTER 1");

            // 1. Verify role filters & Audition Swap default ON
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isAuditionSwapMode(), "Audition Swap must default ON");
                assertTrue(rigTab.fxProfilePanel().auditionSwapCheckBox().isSelected());
                rigTab.fxProfilePanel().setCategoryFilterForTest("LEAD");
                assertEquals(18, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "Lead filter: 7 Lead + 4 Multitap Lead + 2 RingMod + 3 Harmony + 1 Shimmer + 1 Arp = 18");
                rigTab.fxProfilePanel().setCategoryFilterForTest("COMPING");
                assertEquals(17, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "Comping filter: 6 Comping + 4 Multitap Comping + 2 Filter/PEQ + 3 Resonator + 2 Synth Pad = 17");
                rigTab.fxProfilePanel().setCategoryFilterForTest("MULTITAP");
                assertEquals(8, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "Multitap filter: 8 curated Multitap Delay profiles");
                rigTab.fxProfilePanel().setCategoryFilterForTest("SYNC_KEY");
                assertEquals(18, rigTab.fxProfilePanel().visibleProfileRowCount(),
                        "Sync Key filter: 10 original + 3 Multitap + 5 Wave 1 = 18");
                rigTab.fxProfilePanel().setCategoryFilterForTest("MIX");
                assertEquals(2, rigTab.fxProfilePanel().visibleProfileRowCount());
                rigTab.fxProfilePanel().setCategoryFilterForTest("ALL");
                assertEquals(37, rigTab.fxProfilePanel().visibleProfileRowCount());
            });

            // 2. Audition Swap ON: Install Harmonic Tremolo -> then switch to Resonator Halo -> TREMOLO 1 auto-removed!
            Fm9FxProfile trem = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARMONIC_TREM).orElseThrow();
            Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
            Fm9FxProfile duck = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_DUCKING_LEAD_DELAY).orElseThrow();
            Fm9FxProfile boost = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SOLO_MID_BOOST).orElseThrow();
            Fm9FxProfile snapComp = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP).orElseThrow();

            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(trem, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(tremEid).isPresent(), "Harmonic Tremolo installed");

            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(halo, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(tremEid).isEmpty(),
                    "Audition Swap must auto-remove previously table-installed TREMOLO 1");
            assertTrue(controller.liveGrid().findEffectId(resoEid).isPresent(), "Resonator Halo installed");

            // 3. Switch to Ducking Delay (original preset DELAY 1!) -> RESONATOR 1 auto-removed; DELAY 1 live!
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(duck, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(resoEid).isEmpty(),
                    "Audition Swap must auto-remove parallel RESONATOR 1");
            assertTrue(controller.liveGrid().findEffectId(delayEid).isPresent());
            assertFalse(controller.fullSnapshot().blocks().stream()
                    .filter(b -> b.effectId() == delayEid).findFirst().orElseThrow().bypassed());

            // 4. Switch to Solo Mid-Push (FILTER 1) -> original preset DELAY 1 is NEVER deleted, only bypassed!
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(boost, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(delayEid).isPresent(),
                    "Original preset DELAY 1 must NEVER be removed by Audition Swap");
            assertTrue(controller.fullSnapshot().blocks().stream()
                    .filter(b -> b.effectId() == delayEid).findFirst().orElseThrow().bypassed(),
                    "Original preset DELAY 1 should be cleanly bypassed on swap");
            assertTrue(controller.liveGrid().findEffectId(filterEid).isPresent(), "FILTER 1 installed");

            // 5. Stack mode (Audition Swap OFF): installing Resonator Halo keeps FILTER 1 on the grid too!
            SwingUtilities.invokeAndWait(() -> {
                controller.setAuditionSwapMode(false);
                controller.activateFxProfileAsync(halo, false);
            });
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(filterEid).isPresent(),
                    "Stack mode must keep FILTER 1 on the grid");
            assertTrue(controller.liveGrid().findEffectId(resoEid).isPresent(),
                    "Stack mode must also install RESONATOR 1");

            // 6. Role Bank Switcher + Pin to Slot 1-4 updates Tab 1 Drawer live & persists to disk!
            SwingUtilities.invokeAndWait(() -> {
                controller.setActiveBank(Fm9BuiltinFxProfiles.melodicLeadBank());
                assertEquals("1:Boost", drawer.bankSlotButton(0).getText());
                assertEquals("2:Duck", drawer.bankSlotButton(1).getText());
                assertEquals("3:Wide", drawer.bankSlotButton(2).getText());
                assertEquals("4:SynLd", drawer.bankSlotButton(3).getText());

                controller.pinProfileToBankSlot(0, snapComp, null);
                assertEquals("1:Snap", drawer.bankSlotButton(0).getText());
            });

            Fm9FxProfileStore reloaded = new Fm9FxProfileStore(tempDir.resolve("fx-profiles-swap"));
            assertEquals(Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP,
                    reloaded.loadActiveBank().slots().get(0).profileId(),
                    "Pinned slot must persist across Fm9FxProfileStore reload");

            // 7. Single Undo restores the entire original Preset 017 cleanly!
            SwingUtilities.invokeAndWait(controller::undoAsync);
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(filterEid).isEmpty());
            assertTrue(controller.liveGrid().findEffectId(resoEid).isEmpty());
            assertTrue(controller.liveGrid().findEffectId(tremEid).isEmpty());
            assertTrue(controller.liveGrid().findEffectId(delayEid).isPresent());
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

    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    void l2_noOpRefreshPreservesProfileRowComponentIdentity() throws Exception {
        withReviewRigPanel("fx-profiles-l2", false, (sim, catalog, controller, panel) -> {
            SwingUtilities.invokeAndWait(() -> {
                Component firstRowBefore = findProfileRowsContainer(panel).getComponent(0);
                panel.refresh();
                assertSame(firstRowBefore, findProfileRowsContainer(panel).getComponent(0),
                        "L2: No-op refresh() must preserve profile row component identity");
            });
        });
    }

    @Test
    void l1_macrosStayEnabledAfterSwitchingBetweenSameSubtypeOnGridProfiles() throws Exception {
        withReviewRigPanel("fx-profiles-l1", false, (sim, catalog, controller, panel) -> {
            Fm9FxProfile twin = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC).orElseThrow();
            Fm9FxProfile threePart = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_THREE_PART_HARMONY).orElseThrow();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(twin, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(threePart, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            SwingUtilities.invokeAndWait(() -> {
                List<Component> macroInputs = findMacroInputs(panel);
                assertFalse(macroInputs.isEmpty(), "Expected live macro controls");
                for (Component c : macroInputs) {
                    assertTrue(c.isEnabled(),
                            "L1: Live Macro controls must stay enabled after switching between same-subtype on-grid profiles");
                }
            });
        });
    }

    @Test
    void s3_swapFxDoesNotRemoveActiveAuditionBlockWhenNextProfileFailsCpuCheck() throws Exception {
        withReviewRigPanel("fx-profiles-s3", false, (sim, catalog, controller, panel) -> {
            Fm9FxProfile twin = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC).orElseThrow();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(twin, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();

            int pitchEid = catalog.block("PITCH").orElseThrow().effectIdForInstance(1).orElseThrow();
            int resoEid = catalog.block("RESONATOR").orElseThrow().effectIdForInstance(1).orElseThrow();
            assertTrue(controller.liveGrid().findEffectId(pitchEid).isPresent());

            // Live CPU 76% -> adding Resonator (+4.5% -> 80.5% > 78%) must be refused WITHOUT removing PITCH 1!
            sim.setSimulatedHardwareCpuPct(76.0);
            Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(halo, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(pitchEid).isPresent(),
                    "S3: Swap FX must not remove previous PITCH 1 when new profile fails CPU pre-check");
            assertTrue(controller.liveGrid().findEffectId(resoEid).isEmpty());
        });
    }

    @Test
    void s3_swapFxStillTracksInstalledBlockWhenOneParameterVerificationFails() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(45.0);
        int filterGainPid = catalog.block("FILTER").orElseThrow().findParam("FILTER_GAIN").orElseThrow().pid();
        int filterEid = catalog.block("FILTER").orElseThrow().effectIdForInstance(1).orElseThrow();
        int tremEid = catalog.block("TREMOLO").orElseThrow().effectIdForInstance(1).orElseThrow();

        // Drop FILTER_GAIN writes so Solo Mid-Boost installs FILTER 1 onto the grid with 1 failed param readback
        com.studio.fm9.sysex.Fm9MidiTransport dropOne = new com.studio.fm9.sysex.Fm9MidiTransport() {
            @Override public boolean isConnected() { return sim.isConnected(); }
            @Override public String portDescription() { return sim.portDescription(); }
            @Override public void send(byte[] f) {
                if ((com.studio.fm9.sysex.Fm9SysexProtocol.subFunctionByte(f) == com.studio.fm9.sysex.Fm9SysexProtocol.SUB_SET_CONT
                        || com.studio.fm9.sysex.Fm9SysexProtocol.subFunctionByte(f) == com.studio.fm9.sysex.Fm9SysexProtocol.SUB_SET_DISCRETE)
                        && f.length >= 12
                        && com.studio.fm9.sysex.Fm9SysexProtocol.unpack14(f[8], f[9]) == filterEid
                        && com.studio.fm9.sysex.Fm9SysexProtocol.unpack14(f[10], f[11]) == filterGainPid) {
                    return;
                }
                sim.send(f);
            }
            @Override public List<byte[]> transact(byte[] r, java.util.function.Predicate<byte[]> s, long t, long q) {
                return sim.transact(r, s, t, q);
            }
            @Override public long postWriteSettleMillis() { return 0L; }
            @Override public long topologyCellPaceMillis() { return 0L; }
            @Override public long postTopologySettleMillis() { return 0L; }
            @Override public void close() { sim.close(); }
        };

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(dropOne, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir.resolve("fx-profiles-s3-partial"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, store, () -> "", null, null, bus);
        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            flushEdt();

            Fm9FxProfile boost = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SOLO_MID_BOOST).orElseThrow();
            Fm9FxProfile trem = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARMONIC_TREM).orElseThrow();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(boost, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(filterEid).isPresent(),
                    "FILTER 1 must remain on grid after partial param failure (S6)");

            // Swap FX to Tremolo -> must clean up FILTER 1 because it was tracked even though res.ok() was false!
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(trem, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            assertTrue(controller.liveGrid().findEffectId(tremEid).isPresent(), "TREMOLO 1 installed");
            assertTrue(controller.liveGrid().findEffectId(filterEid).isEmpty(),
                    "S3: Swap FX must clean up previous block even if its initial install had 1 failed param verification");
        } finally {
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }

    @Test
    void s5_serialSwapFxUnderStrictSingleShuntDoesNotLeakVolpanBridges() throws Exception {
        withReviewRigPanel("fx-profiles-s5", true, (sim, catalog, controller, panel) -> {
            sim.setSimulatedHardwareCpuPct(45.0);
            Fm9FxProfile trem = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARMONIC_TREM).orElseThrow();
            Fm9FxProfile boost = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SOLO_MID_BOOST).orElseThrow();
            Fm9FxProfile peq = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_PEQ_CHORD_SCULPTOR).orElseThrow();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(trem, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(boost, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            SwingUtilities.invokeAndWait(() -> controller.activateFxProfileAsync(peq, false));
            controller.awaitWorkerIdleForTest();
            flushEdt();
            long volpanCount = controller.fullSnapshot().blocks().stream()
                    .filter(b -> "VOLPAN".equals(b.family())).count();
            assertEquals(0L, volpanCount,
                    "S5: Sequential serial swaps must reuse the slot instead of leaking bypassed VOLPAN bridges");
        });
    }

    @Test
    void s16_switchingRoleBanksAndBackPreservesCustomPins() throws Exception {
        withReviewRigPanel("fx-profiles-s16", false, (sim, catalog, controller, panel) -> {
            Fm9FxProfile snapComp = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP).orElseThrow();
            SwingUtilities.invokeAndWait(() -> {
                controller.setActiveBank(Fm9BuiltinFxProfiles.melodicLeadBank());
                controller.pinProfileToBankSlot(0, snapComp, "Snap");
                controller.setActiveBank(Fm9BuiltinFxProfiles.triadCompingBank());
                controller.setActiveBank(Fm9BuiltinFxProfiles.melodicLeadBank());
                assertEquals(Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP,
                        controller.activeBank().slots().get(0).profileId(),
                        "S16: Custom pin on Melodic Lead Bank must survive switching to another bank and back");
            });
        });
    }

    @Test
    void s15_deletingPinnedUserProfileResetsDeadBankSlotToDefault() throws Exception {
        withReviewRigPanel("fx-profiles-s15", false, (sim, catalog, controller, panel) -> {
            Fm9FxProfile base = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP).orElseThrow();
            Fm9FxProfile custom = controller.fxProfileStore().cloneToUser(base, "My Temp Comp");
            SwingUtilities.invokeAndWait(() -> {
                controller.pinProfileToBankSlot(0, custom, "Temp");
                assertEquals(custom.id(), controller.activeBank().slots().get(0).profileId());
                try {
                    assertTrue(controller.deleteUserProfile(custom.id()));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                assertFalse(custom.id().equals(controller.activeBank().slots().get(0).profileId()),
                        "S15: Deleting a pinned user profile must reset its bank slot instead of leaving a dead pin");
                assertTrue(controller.fxProfileStore().findById(controller.activeBank().slots().get(0).profileId()).isPresent(),
                        "S15: Reset slot must resolve to a valid profile");
            });
        });
    }

    @FunctionalInterface
    private interface ReviewPanelBody {
        void run(SimFm9MidiTransport sim, Fm9UnifiedCatalog catalog,
                 Fm9WorkbenchController controller, Fm9FxProfilePanel panel) throws Exception;
    }

    private void withReviewRigPanel(String storeDirName, boolean strictSingleShunt, ReviewPanelBody body)
            throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(50.0);
        sim.setStrictFm9SingleShunt(strictSingleShunt);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);

        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore profileStore = new Fm9FxProfileStore(tempDir.resolve(storeDirName));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, profileStore, () -> "", null, null, bus);
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];

        try {
            SwingUtilities.invokeAndWait(() -> tabHolder[0] = new Fm9RigTabPanel(controller));
            Fm9RigTabPanel rigTab = tabHolder[0];
            Fm9FxProfilePanel panel = rigTab.fxProfilePanel();
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            flushEdt();
            body.run(sim, catalog, controller, panel);
        } finally {
            SwingUtilities.invokeAndWait(() -> {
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

    private static Container findProfileRowsContainer(Container root) {
        List<JScrollPane> scrolls = new ArrayList<>();
        collectByType(root, JScrollPane.class, scrolls);
        for (JScrollPane sp : scrolls) {
            Component view = sp.getViewport().getView();
            if (view instanceof Container c && c.getComponentCount() >= 20) {
                return c;
            }
        }
        throw new AssertionError("Could not locate profileRowsPanel");
    }

    private static List<Component> findMacroInputs(Container root) {
        List<Component> out = new ArrayList<>();
        collectByType(root, JSpinner.class, out);
        // Include macro JComboBoxes (inside macroControlsPanel: those whose parent has a ":" label)
        List<JComboBox> combos = new ArrayList<>();
        collectByType(root, JComboBox.class, combos);
        for (JComboBox<?> cb : combos) {
            if (cb.getParent() instanceof Container p && p.getComponentCount() == 2) {
                out.add(cb);
            }
        }
        return out;
    }

    private static <T extends Component> void collectByType(Container root, Class<T> type, List<? super T> out) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                out.add(type.cast(c));
            }
            if (c instanceof Container sub) {
                collectByType(sub, type, out);
            }
        }
    }
}
