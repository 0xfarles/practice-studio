package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSettings;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.gain.Fm9HeadphoneVoicer;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9ToneChatPanel;
import com.studio.fm9.ui.Fm9WorkbenchController;

class Fm9HeadphonesModeTest {

    @Test
    void contextBuilderInjectsHeadphoneVoicingAndPromotesCabAndEnhancerOnlyWhenEnabled() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        FullRigSnapshot rig = engine.rigApi().readFullRigSnapshot();
        Fm9ContextBuilder builder = new Fm9ContextBuilder(catalog);

        String offPlan = builder.buildPlanSystemPrompt(rig, "add a subtle delay", false, List.of(), false);
        assertFalse(offPlan.contains("MONITORING TARGET: HEADPHONES"));

        String onSurgical = builder.buildPlanSystemPrompt(rig, "add a subtle delay", false, List.of(), true);
        assertTrue(onSurgical.contains("MONITORING TARGET: HEADPHONES"));
        assertTrue(onSurgical.contains("CABINET_ROOMMIX"));
        assertTrue(onSurgical.contains("CABINET_AIR"));
        assertTrue(onSurgical.contains("CABINET_HICUT"));
        // CAB must be promoted to Tier A even though prompt only mentioned delay
        int tierAIdx = onSurgical.indexOf("TIER A: FOCUSED ON-GRID BLOCKS");
        int tierBIdx = onSurgical.indexOf("TIER B: BACKGROUND ON-GRID BLOCKS");
        int cabIdx = onSurgical.indexOf("[CAB 1]");
        assertTrue(cabIdx > tierAIdx && (tierBIdx < 0 || cabIdx < tierBIdx),
                "CAB 1 should be promoted into Tier A when Headphones mode is active");

        String onWholeRig = builder.buildPlanSystemPrompt(rig, "warm ambient clean tone", true, List.of(), true);
        assertTrue(onWholeRig.contains("MONITORING TARGET: HEADPHONES"));
        assertTrue(onWholeRig.contains("ENHANCER"), "Whole-Rig Headphones mode should include ENHANCER schema");
        assertTrue(onWholeRig.contains("ENHANCER_WIDTH"));

        String onChat = builder.buildChatSystemPrompt(rig, "why does my tone sound harsh?", true);
        assertTrue(onChat.contains("MONITORING TARGET: HEADPHONES"));
    }

    @Test
    void controllerSyncsHeadphonesCheckboxAcrossTab5AndDrawerAndPersists(@TempDir Path tempDir) throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);

        AtomicBoolean persisted = new AtomicBoolean(false);
        Path settingsFile = tempDir.resolve("studio.json");
        controller.configureHeadphonesMode(false, enabled -> {
            persisted.set(enabled);
            try {
                StudioSettings.defaults().withFm9HeadphonesMode(enabled).save(settingsFile);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        Fm9ToneChatPanel[] chatHolder = new Fm9ToneChatPanel[1];
        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];
        SwingUtilities.invokeAndWait(() -> {
            chatHolder[0] = new Fm9ToneChatPanel(controller);
            drawerHolder[0] = new Fm9ToneDrawer(controller, () -> { });
        });

        try {
            SwingUtilities.invokeAndWait(() -> {
                assertFalse(chatHolder[0].isHeadphonesSelected());
                assertFalse(drawerHolder[0].isHeadphonesSelected());
                assertFalse(engine.isHeadphonesMode());

                controller.setHeadphonesMode(true);
                chatHolder[0].refresh();
            });
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isHeadphonesMode());
                assertTrue(engine.isHeadphonesMode());
                assertTrue(persisted.get());
                assertTrue(chatHolder[0].isHeadphonesSelected());
                assertTrue(drawerHolder[0].isHeadphonesSelected());
            });

            StudioSettings reloaded = StudioSettings.loadOrDefault(settingsFile);
            assertTrue(reloaded.fm9HeadphonesMode(), "Headphones preference must round-trip through studio.json");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                chatHolder[0].close();
                drawerHolder[0].close();
            });
            controller.close();
            tempoSync.close();
            engine.close();
        }
    }

    @Test
    void localZeroLlmHeadphoneVoicerAppliesCabRoomAirCutsWithUndoAndIdempotency() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        // Zero LLM configured (null) — proves Voice HP runs 100% locally with zero LLM calls!
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        // Put CAB 1 in typical dry FRFR state: Room 0%, Air 0%, HiCut 10000 Hz, LoCut 40 Hz
        assertTrue(engine.rigApi().setParam("CAB", 1, "CABINET_ROOMMIX", 0.0).ok());
        assertTrue(engine.rigApi().setParam("CAB", 1, "CABINET_AIR", 0.0).ok());
        assertTrue(engine.rigApi().setParam("CAB", 1, "CABINET_HICUT", 10000.0).ok());
        assertTrue(engine.rigApi().setParam("CAB", 1, "CABINET_LOCUT", 40.0).ok());

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);
        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(controller::applyHeadphoneVoicingAsync);
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertTrue(controller.snapshotStatus().undoAvailable(), "Voice HP must auto-arm Undo");
            RigBlockSnapshot cabAfter = engine.rigApi().readFullRigSnapshot().blocks().stream()
                    .filter(b -> "CAB".equals(b.family())).findFirst().orElseThrow();
            assertEquals(16.0, cabAfter.params().get("CABINET_ROOMMIX").numericValue(), 0.5);
            assertEquals(10.0, cabAfter.params().get("CABINET_ROOMSIZE").numericValue(), 0.5);
            assertEquals("ROOM", cabAfter.params().get("CABINET_ROOMSHAPE").optionLabel());
            assertEquals(8.0, cabAfter.params().get("CABINET_AIR").numericValue(), 0.5);
            assertEquals(6500.0, cabAfter.params().get("CABINET_HICUT").numericValue(), 250.0);
            assertEquals(80.0, cabAfter.params().get("CABINET_LOCUT").numericValue(), 5.0);

            // Second run is a clean idempotent no-op (already headphone-voiced)
            assertFalse(Fm9HeadphoneVoicer.buildProposal(engine.rigApi().readFullRigSnapshot(), catalog).ok());

            // Undo restores dry FRFR CAB 1 cleanly
            SwingUtilities.invokeAndWait(controller::undoAsync);
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });
            RigBlockSnapshot cabUndone = engine.rigApi().readFullRigSnapshot().blocks().stream()
                    .filter(b -> "CAB".equals(b.family())).findFirst().orElseThrow();
            assertEquals(0.0, cabUndone.params().get("CABINET_ROOMMIX").numericValue(), 0.5);
            assertEquals(10000.0, cabUndone.params().get("CABINET_HICUT").numericValue(), 300.0);
        } finally {
            controller.close();
            tempoSync.close();
            engine.close();
        }
    }
}
