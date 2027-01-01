package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationFrame;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationSlot;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ParamDelta;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.fx.Fm9FxProfileRouter;
import com.studio.fm9.fx.Fm9FxProfileRouter.SwitchTier;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9WorkbenchController.HardwareSceneChangeEvent;

class Fm9S10AndSceneProbeTest {

    @TempDir
    Path tempDir;

    /**
     * Bundled S10 + Guardrail 4:
     * 1. Tier-1 bank slot writes honor {@code BankSlotBinding.preferredChannel} (A..D) instead of clobbering Ch A.
     * 2. Active slot highlighting stays stable across Live Macro tweaks and live Arbitrator sweeps.
     * 3. Out-of-band FM9 front-panel subtype change evicts the S10 channel profile lease cleanly on next poll.
     */
    @Test
    void s10PreferredChannelLeaseSurvivesMacroAndArbitratorAndEvictsOnSubtypeDrift() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        // Free heavy blocks so PITCH 1 fits cleanly if needed; place DELAY 1 already on grid on Preset 017
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(true), 0L);
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir.resolve("s10-profiles"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, store, () -> "", null, null, bus);

        try {
            // Custom 4-slot bank targeting DELAY 1 across preferred channels A, B, C, D
            Fm9FxPerformanceBank delayBank = new Fm9FxPerformanceBank(
                    1,
                    "test-delay-s10",
                    "Delay Channels Test",
                    List.of(
                            new BankSlotBinding(0, "Duck", Fm9BuiltinFxProfiles.ID_DUCKING_LEAD_DELAY, "A"),
                            new BankSlotBinding(1, "Tape", Fm9BuiltinFxProfiles.ID_TAPE_LEAD_DELAY, "B"),
                            new BankSlotBinding(2, "Ping", Fm9BuiltinFxProfiles.ID_DUB_PINGPONG, "C"),
                            new BankSlotBinding(3, "Duck2", Fm9BuiltinFxProfiles.ID_DUCKING_LEAD_DELAY, "D")
                    ));
            SwingUtilities.invokeAndWait(() -> controller.setActiveBank(delayBank));

            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();

            // Click Slot 0 (preferredChannel = A) -> writes Ducking Delay into Ch A
            SwingUtilities.invokeAndWait(() -> controller.toggleBankSlotAsync(0));
            controller.awaitWorkerIdleForTest();
            assertEquals("A", controller.fullSnapshot().blocks().stream()
                    .filter(b -> b.effectId() == 70).findFirst().orElseThrow().channelLetter());
            assertTrue(controller.isBankSlotActive(0), "Slot 0 must be active on Ch A");

            // Click Slot 1 (preferredChannel = B) -> Tier-1 MUST switch to Ch B instead of clobbering Ch A!
            SwingUtilities.invokeAndWait(() -> controller.toggleBankSlotAsync(1));
            controller.awaitWorkerIdleForTest();
            var dlyAfterSlot1 = controller.fullSnapshot().blocks().stream()
                    .filter(b -> b.effectId() == 70).findFirst().orElseThrow();
            assertEquals("B", dlyAfterSlot1.channelLetter(),
                    "S10: Tier-1 bank slot write must honor preferredChannel='B'");
            assertTrue(controller.isBankSlotActive(1), "Slot 1 must be active on Ch B");
            assertFalse(controller.isBankSlotActive(0));

            // Verify Ch A was preserved -> Slot 0 now resolves directly to Tier 0 (Ch A)!
            var prof0 = store.findById(Fm9BuiltinFxProfiles.ID_DUCKING_LEAD_DELAY).orElseThrow();
            var match0 = Fm9FxProfileRouter.resolveTier(prof0, controller.fullSnapshot(), catalog);
            assertEquals(SwitchTier.TIER_0_INSTANT, match0.tier(),
                    "Slot 0 on Ch A must survive Slot 1 Tier-1 write onto Ch B");
            assertEquals("A", match0.matchedChannel());

            // Live Arbitrator parameter sweep on DELAY_MIX (pid 0) & macro tweak MUST NOT un-highlight Slot 1!
            controller.parameterArbitrator().setSlotContribution(ModulationSlot.ENERGY,
                    ModulationFrame.of(List.of(ParamDelta.additive(70, 0, 14.0))));
            controller.parameterArbitrator().tickNowForTest();
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            assertTrue(controller.isBankSlotActive(1),
                    "S10 lease must keep Slot 1 highlighted during live Arbitrator parameter sweeps");

            // Guardrail 4: out-of-band front-panel subtype change on DELAY 1 Ch B MUST evict the S10 lease!
            sim.simulateHardwareSubtypeChange(70, 1, "Digital Mono");
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            assertFalse(controller.isBankSlotActive(1),
                    "Out-of-band FM9 front-panel subtype change must evict the stale S10 channel profile lease");
        } finally {
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }

    /**
     * Guardrails 2 & 3:
     * - Scene probe is OFF until enabled.
     * - App-commanded scene changes (including Beat-1 {@code setSceneFromAutomationAsync}) suppress echo for 1.5 s.
     * - Genuine hardware footswitch stomps on same preset fire {@link HardwareSceneChangeEvent} and arm 20 s hold.
     * - Hardware preset changes trigger ZERO {@link HardwareSceneChangeEvent} callbacks.
     */
    @Test
    void fastSceneProbeHandlesHardwareStompPresetGuardAntiEchoAndTakeoverHold() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSceneNames("Clean Comp", "Lead Solo", "Ambient Pad", "Crunch", "S5", "S6", "S7", "S8");

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir.resolve("probe-profiles"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, store, () -> "", null, null, bus);

        AtomicLong clock = new AtomicLong(10_000_000_000L);
        controller.setNanoClockForTest(clock::get);

        List<HardwareSceneChangeEvent> hwEvents = new ArrayList<>();
        controller.addHardwareSceneListener(hwEvents::add);

        try {
            assertFalse(controller.isSceneProbeEnabled(), "Guardrail 3: scene probe defaults OFF until enabled");
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            assertEquals(1, controller.rigState().activeScene());

            // 1. Beat-1 automation scene switch -> stamps anti-echo & refreshes full snapshot
            SwingUtilities.invokeAndWait(() -> controller.setSceneFromAutomationAsync(2, "Sync Energy"));
            controller.awaitWorkerIdleForTest();
            assertEquals(2, controller.rigState().activeScene());
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();
            assertTrue(hwEvents.isEmpty(), "App-initiated Beat-1 scene switch must NOT trigger HardwareSceneListener");
            assertEquals(0.0, controller.footswitchManualHoldRemainingSec(), 1e-6);

            // 2. Physical FM9 footswitch stomp to Scene 3 after anti-echo window -> fires event + arms 20s hold!
            clock.addAndGet(2_000_000_000L);
            sim.simulateHardwareSceneSwitch(3);
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();

            assertEquals(1, hwEvents.size(), "Physical FM9 footswitch stomp must fire HardwareSceneListener");
            assertEquals(17, hwEvents.get(0).presetNumber());
            assertEquals(2, hwEvents.get(0).previousScene());
            assertEquals(3, hwEvents.get(0).newScene());
            assertEquals("Ambient Pad", hwEvents.get(0).sceneName());
            assertTrue(controller.footswitchManualHoldRemainingSec() > 19.0,
                    "Physical stomp must arm 20s takeover hold");

            // After 20.5 s, takeover hold expires naturally
            clock.addAndGet(20_500_000_000L);
            assertEquals(0.0, controller.footswitchManualHoldRemainingSec(), 1e-6);

            // 3. Hardware preset change (Preset 17 -> 18, Scene 1) must NEVER fire HardwareSceneListener!
            sim.simulatePresetChange(18, "Shiver");
            sim.simulateHardwareSceneSwitch(1);
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();

            assertEquals(1, hwEvents.size(), "Hardware preset change must trigger ZERO footswitch remote events");
            assertEquals(18, controller.fullSnapshot().presetNumber());
        } finally {
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }
}
