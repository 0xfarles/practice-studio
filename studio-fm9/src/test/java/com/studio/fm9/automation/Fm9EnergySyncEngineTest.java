package com.studio.fm9.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyBand;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyMorphPreset;
import com.studio.fm9.automation.Fm9EnergySyncEngine.SceneBandMap;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9WorkbenchController;

class Fm9EnergySyncEngineTest {

    @TempDir
    Path tempDir;

    @Test
    void neutralAtGrooveZeroDriveInAmbientBloomAndOptInDynamicLeadPushWithInverseLevelComp() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        sim.simulateHardwareParamChange(70, 0, "DELAY_MIX", 22.0);
        sim.simulateHardwareParamChange(70, 0, "DELAY_FEED", 35.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_MIX", 20.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_TIME", 1.8);
        sim.simulateHardwareParamChange(118, 0, "FUZZ_DRIVE", 3.0);
        sim.simulateHardwareParamChange(58, 3, "DISTORT_DRIVE", 6.0);
        sim.simulateHardwareParamChange(58, 3, "DISTORT_TRIM", 1.0);
        sim.simulateHardwareParamChange(58, 3, "DISTORT_LEVEL", -10.0);

        AtomicLong clock = new AtomicLong(10_000_000_000L);
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 12, clock::get);
             Fm9EnergySyncEngine energy = new Fm9EnergySyncEngine(
                     arb, cat, bus, sc -> { }, () -> 0.0, clock::get, false)) {

            // Engage Drive 1 so we can prove Ambient Bloom NEVER mutates Drive or Amp!
            engine.rigApi().setBypass("DRIVE", 1, false);
            var rig = engine.rigApi().readFullRigSnapshot();
            arb.onRigSnapshotUpdated(rig);
            energy.onRigSnapshotUpdated(rig);

            int ampDriveBaseWire = sim.currentWire16(58, 3, 11);
            int ampTrimBaseWire = sim.currentWire16(58, 3, 53);
            int ampLevelBaseWire = sim.currentWire16(58, 3, 1);
            int fuzzDriveBaseWire = sim.currentWire16(118, 0, 1);

            // 1. Neutral Groove = 0.45 -> 0.0 bipolar factor -> 0 writes!
            assertEquals(0.0, Fm9EnergySyncEngine.computeBipolarFactor(0.45), 1e-6);
            energy.configure(true, EnergyMorphPreset.AMBIENT_BLOOM, 100, false);
            bus.publish(new StudioEvent.EnergyGlideEvent(0.45, 1, 4, "p2", "Groove", "", false, false, false, clock.get()));
            energy.snapSmoothingForTest();
            assertEquals(0, arb.tickNowForTest(), "Neutral Groove = 0.45 must produce zero offset writes");

            // 2. Peak = 1.0 in Ambient Bloom -> wet Delay/Reverb swell, ZERO Drive/Amp mutation!
            bus.publish(new StudioEvent.EnergyGlideEvent(1.0, 3, 4, "p4", "Peak", "", false, false, false, clock.get()));
            energy.snapSmoothingForTest();
            int sentAmbient = arb.tickNowForTest();
            assertTrue(sentAmbient >= 4, "Ambient Bloom must modulate Delay & Reverb at Peak");
            assertEquals(36.0, sim.currentDisplayValue(70, 0, "DELAY_MIX"), 0.3);
            assertEquals(49.0, sim.currentDisplayValue(70, 0, "DELAY_FEED"), 0.3);
            assertEquals(32.0, sim.currentDisplayValue(66, 0, "REVERB_MIX"), 0.3);
            assertEquals(3.6, sim.currentDisplayValue(66, 0, "REVERB_TIME"), 0.15);
            assertEquals(ampDriveBaseWire, sim.currentWire16(58, 3, 11), "Ambient Bloom must NOT touch AMP Drive");
            assertEquals(ampTrimBaseWire, sim.currentWire16(58, 3, 53), "Ambient Bloom must NOT touch AMP Trim");
            assertEquals(ampLevelBaseWire, sim.currentWire16(58, 3, 1), "Ambient Bloom must NOT touch AMP Level");
            assertEquals(fuzzDriveBaseWire, sim.currentWire16(118, 0, 1), "Ambient Bloom must NOT touch DRIVE");

            // 3. Opt-in Dynamic Lead Push at Peak -> Drive/Amp push + conservative inverse DISTORT_LEVEL trim (-1.5 dB)!
            energy.setMorphPreset(EnergyMorphPreset.DYNAMIC_LEAD_PUSH);
            int sentLead = arb.tickNowForTest();
            assertTrue(sentLead >= 4, "Dynamic Lead Push must modulate Drive + Amp Drive/Trim/Level");
            assertEquals(4.8, sim.currentDisplayValue(118, 0, "FUZZ_DRIVE"), 0.15);
            assertEquals(7.5, sim.currentDisplayValue(58, 3, "DISTORT_DRIVE"), 0.15);
            assertEquals(1.45, sim.currentDisplayValue(58, 3, "DISTORT_TRIM"), 0.08);
            assertEquals(-11.5, sim.currentDisplayValue(58, 3, "DISTORT_LEVEL"), 0.15,
                    "Peak drive push must apply inverse -1.5 dB DISTORT_LEVEL trim to prevent USB clipping");

            // 4. Disable Sync Energy -> restores exact clean baselines!
            energy.setEnabled(false);
            arb.restoreAllBaselinesSynchronously();
            assertEquals(22.0, sim.currentDisplayValue(70, 0, "DELAY_MIX"), 0.2);
            assertEquals(6.0, sim.currentDisplayValue(58, 3, "DISTORT_DRIVE"), 0.1);
            assertEquals(-10.0, sim.currentDisplayValue(58, 3, "DISTORT_LEVEL"), 0.1);
        }
    }

    @Test
    void beat1QuantizedSceneSwitchingYields20sOnFootswitchStompAndNeverEchoLoops() throws Exception {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        sim.setSceneNames("Clean Comp", "Lead Solo", "Crunch Drive", "Ambient Pad", "S5", "S6", "S7", "S8");

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir.resolve("energy-profiles"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, store, () -> "", null, null, bus);

        AtomicLong clock = new AtomicLong(100_000_000_000L);
        controller.setNanoClockForTest(clock::get);

        List<String> remoteEvents = new ArrayList<>();
        controller.footswitchRemote().setEnabled(true);
        controller.footswitchRemote().setActions(new Fm9FootswitchRemote.Actions(
                d -> remoteEvents.add("deck:" + d),
                r -> remoteEvents.add("rung:" + r),
                null, null, null
        ));

        Fm9EnergySyncEngine energy = new Fm9EnergySyncEngine(
                controller.parameterArbitrator(),
                cat,
                bus,
                sc -> controller.setSceneFromAutomationAsync(sc, "Sync Energy"),
                controller::footswitchManualHoldRemainingSec,
                clock::get,
                false
        );

        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            controller.footswitchRemote().autoDetectFromScenes(controller.rigState().scenes(), false);
            energy.onRigSnapshotUpdated(controller.fullSnapshot());
            energy.setSceneBandMap(new SceneBandMap(1, 1, 3, 2)); // Quiet/Groove=1, Build=3, Peak=2
            energy.configure(true, EnergyMorphPreset.AMBIENT_BLOOM, 65, true);

            // Seed playing on Bar 0 Beat 1 (not a downbeat transition yet)
            bus.publish(new StudioEvent.BeatTickEvent(480, 3840, 0, 1, 0.2, 2.8, 120, true, false, clock.get()));

            // 1. Energy jumps to Peak (0.95) mid-bar -> MUST queue Scene 2, NOT switch mid-bar!
            bus.publish(new StudioEvent.EnergyGlideEvent(0.95, 3, 4, "p4", "Peak", "", false, false, false, clock.get()));
            assertEquals(EnergyBand.PEAK, energy.status().activeBand());
            assertEquals(2, energy.status().pendingBeat1Scene());
            assertEquals(1, sim.activeScene1Based(), "Beat-1 Scene Switching must NEVER fire mid-bar");

            // Beat 3 of Bar 0 -> still mid-bar!
            bus.publish(new StudioEvent.BeatTickEvent(1440, 3840, 0, 3, 0.0, 1.0, 120, true, false, clock.get()));
            assertEquals(1, sim.activeScene1Based());

            // Exact Bar 1 Beat 1 -> fires setSceneFromAutomationAsync(2) + anti-echo token!
            bus.publish(new StudioEvent.BeatTickEvent(1920, 3840, 1, 0, 0.0, 4.0, 120, true, false, clock.get()));
            controller.awaitWorkerIdleForTest();
            assertEquals(2, sim.activeScene1Based(), "Beat-1 downbeat must fire queued Scene 2");
            assertEquals(2, controller.rigState().activeScene());
            energy.onRigSnapshotUpdated(controller.fullSnapshot());

            // Immediate 0x0C scene probe right after Beat-1 switch MUST NOT echo into Footswitch Remote!
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();
            assertTrue(remoteEvents.isEmpty(),
                    "Beat-1 Scene Switch must suppress 0x0C anti-echo so zero feedback loop occurs");

            // 2. Physical guitarist footswitch stomp to Scene 1 after 3 s -> fires remote & arms 20 s yield!
            clock.addAndGet(3_000_000_000L);
            sim.simulateHardwareSceneSwitch(1);
            controller.probeSceneOnceAsync();
            controller.awaitWorkerIdleForTest();
            energy.onRigSnapshotUpdated(controller.fullSnapshot());
            assertFalse(remoteEvents.isEmpty(), "Physical footswitch stomp must fire Footswitch Remote");
            assertTrue(controller.footswitchManualHoldRemainingSec() > 19.0);

            // While within 20 s hold (t + 5 s): energy Peak -> Bar 2 Beat 1 MUST YIELD (stay on Scene 1)!
            clock.addAndGet(5_000_000_000L);
            bus.publish(new StudioEvent.EnergyGlideEvent(0.95, 3, 4, "p4", "Peak", "", false, false, false, clock.get()));
            bus.publish(new StudioEvent.BeatTickEvent(3840, 7680, 2, 0, 0.0, 4.0, 120, true, false, clock.get()));
            controller.awaitWorkerIdleForTest();
            assertEquals(1, sim.activeScene1Based(), "Beat-1 Scene Switching must yield during 20 s footswitch hold");

            // After 20 s hold expires (t + 16 s -> total 21 s): Bar 3 Beat 1 resumes automatic Scene 2 switch!
            clock.addAndGet(16_000_000_000L);
            assertEquals(0.0, controller.footswitchManualHoldRemainingSec(), 1e-6);
            bus.publish(new StudioEvent.BeatTickEvent(5760, 7680, 3, 0, 0.0, 4.0, 120, true, false, clock.get()));
            controller.awaitWorkerIdleForTest();
            assertEquals(2, sim.activeScene1Based(), "Beat-1 Scene Switching must resume after 20 s hold expires");
        } finally {
            energy.close();
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }

    private static void assertFalse(boolean cond, String msg) {
        org.junit.jupiter.api.Assertions.assertFalse(cond, msg);
    }
}
