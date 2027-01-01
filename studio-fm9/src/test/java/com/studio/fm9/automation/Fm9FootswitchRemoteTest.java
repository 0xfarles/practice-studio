package com.studio.fm9.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.DeckAction;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.GhostAnchorAction;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.SceneBinding;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.StemMixAction;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9WorkbenchController;

class Fm9FootswitchRemoteTest {

    @TempDir
    Path tempDir;

    @Test
    void autoDetectSceneNamesAndSmartFullRigPresetAndAtomicJsonPersistence() throws Exception {
        List<Fm9SceneInfo> scenes = List.of(
                new Fm9SceneInfo(1, "Clean Comp"),
                new Fm9SceneInfo(2, "Lead Solo"),
                new Fm9SceneInfo(3, "Crunch Drive"),
                new Fm9SceneInfo(4, "Ambient Swell"),
                new Fm9SceneInfo(5, "Acoustic Verse"),
                new Fm9SceneInfo(6, "Clean"),
                new Fm9SceneInfo(7, "Utility"),
                new Fm9SceneInfo(8, "Shred Boost")
        );

        // 1. Default auto-detect keeps Stem Mix / Ghost / FX Role Bank at Keep (Design §5.4)
        Fm9SceneRemoteConfig basic = Fm9SceneRemoteConfig.autoDetectFromSceneNames(scenes, false);
        assertEquals(DeckAction.COMP_CHORDS, basic.bindingForScene(1).deckAction());
        assertEquals("groove", basic.bindingForScene(1).ladderRungSpec());
        assertEquals(StemMixAction.KEEP, basic.bindingForScene(1).stemMixAction());
        assertEquals("", basic.bindingForScene(1).fxRoleBankId());

        assertEquals(DeckAction.SOLO_FRETBOARD, basic.bindingForScene(2).deckAction());
        assertEquals("peak", basic.bindingForScene(2).ladderRungSpec());
        assertEquals(StemMixAction.KEEP, basic.bindingForScene(2).stemMixAction());

        assertEquals(DeckAction.SOLO_FRETBOARD, basic.bindingForScene(3).deckAction());
        assertEquals("build", basic.bindingForScene(3).ladderRungSpec());

        assertEquals(DeckAction.KEEP, basic.bindingForScene(4).deckAction());
        assertEquals("quiet", basic.bindingForScene(4).ladderRungSpec());

        assertEquals(DeckAction.COMP_CHORDS, basic.bindingForScene(6).deckAction());
        assertEquals("quiet", basic.bindingForScene(6).ladderRungSpec());

        assertTrue(basic.bindingForScene(7).isUnbound());

        // 2. Smart Comp/Solo Full Rig couples Comp -> Keys Only + Triad Comping Bank & Solo -> Gtr+Keys + Melodic Lead Bank
        Fm9SceneRemoteConfig fullRig = Fm9SceneRemoteConfig.autoDetectFromSceneNames(scenes, true);
        assertEquals(StemMixAction.KEYS_ONLY, fullRig.bindingForScene(1).stemMixAction());
        assertEquals(Fm9BuiltinFxProfiles.triadCompingBank().id(), fullRig.bindingForScene(1).fxRoleBankId());
        assertEquals(StemMixAction.GUITAR_PLUS_KEYS, fullRig.bindingForScene(2).stemMixAction());
        assertEquals(Fm9BuiltinFxProfiles.melodicLeadBank().id(), fullRig.bindingForScene(2).fxRoleBankId());

        // 3. Atomic save & reload round-trip
        Path jsonFile = tempDir.resolve("fm9-scene-remote.json");
        Fm9SceneRemoteConfig custom = fullRig.withBinding(new SceneBinding(
                7, DeckAction.COMP_CHORDS, "groove", GhostAnchorAction.ON, StemMixAction.GUITAR_ONLY,
                Fm9BuiltinFxProfiles.defaultBank().id()));
        custom.saveAtomic(jsonFile);
        Fm9SceneRemoteConfig reloaded = Fm9SceneRemoteConfig.loadOrDefault(jsonFile);
        assertEquals(custom, reloaded);
    }

    @Test
    void hardwareSceneStompDispatchesCallbacksWhilePresetSwitchAndAppEchoTriggerNothing() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSceneNames("Clean Comp", "Lead Solo", "Ambient Pad", "Crunch", "S5", "S6", "S7", "S8");

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir.resolve("fs-profiles"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, store, () -> "", null, null, bus);

        AtomicLong clock = new AtomicLong(10_000_000_000L);
        controller.setNanoClockForTest(clock::get);

        Path cfgFile = tempDir.resolve("fm9-scene-remote.json");
        Fm9FootswitchRemote remote = new Fm9FootswitchRemote(cfgFile, true);
        controller.addHardwareSceneListener(remote);

        List<DeckAction> deckCalls = new ArrayList<>();
        List<String> rungCalls = new ArrayList<>();
        AtomicReference<Boolean> ghostCall = new AtomicReference<>();
        List<String> stemCalls = new ArrayList<>();
        List<String> bankCalls = new ArrayList<>();

        remote.setActions(new Fm9FootswitchRemote.Actions(
                deckCalls::add,
                rungCalls::add,
                ghostCall::set,
                stemCalls::add,
                bankCalls::add
        ));

        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();

            remote.autoDetectFromScenes(controller.rigState().scenes(), true);

            // 1. Hardware footswitch stomp Scene 1 -> Scene 2 ("Lead Solo")
            sim.simulateHardwareSceneSwitch(2);
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();

            assertEquals(List.of(DeckAction.SOLO_FRETBOARD), deckCalls);
            assertEquals(List.of("peak"), rungCalls);
            assertEquals(List.of("guitar_plus_keys"), stemCalls);
            assertEquals(List.of(Fm9BuiltinFxProfiles.melodicLeadBank().id()), bankCalls);
            assertTrue(remote.lastTriggeredSummary().contains("Sc 2 (Lead Solo)"));
            assertTrue(remote.lastTriggeredSummary().contains("Solo Fretboard"));

            // 2. App-initiated scene change to Scene 1 -> suppressed by 1.5s anti-echo (zero callbacks!)
            SwingUtilities.invokeAndWait(() -> controller.selectSceneAsync(1));
            controller.awaitWorkerIdleForTest();
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();
            assertEquals(1, deckCalls.size(), "App-initiated selectSceneAsync must NOT echo back to remote");

            // 3. Hardware preset change (17 -> 18, Scene 2) -> suppressed by 0x0D preset guard (zero callbacks!)
            clock.addAndGet(3_000_000_000L);
            sim.simulatePresetChange(18, "Shiver");
            sim.simulateHardwareSceneSwitch(2);
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();
            assertEquals(1, deckCalls.size(), "Preset switch must NEVER trigger Footswitch Remote callbacks");

            // 4. Disable Footswitch Remote -> stomp on same preset does nothing
            remote.setEnabled(false);
            sim.simulateHardwareSceneSwitch(1);
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();
            assertEquals(1, deckCalls.size(), "Disabled Footswitch Remote must dispatch zero callbacks");
            assertFalse(remote.isEnabled());
        } finally {
            controller.removeHardwareSceneListener(remote);
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }
}
