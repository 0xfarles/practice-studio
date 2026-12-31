package com.studio.fm9.gain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9RigApi.Fm9LiveTelemetry;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.LevelRecommendation;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.TargetPreset;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.TrimMode;
import com.studio.fm9.gain.Fm9NoiseGateCalibrator.GateRecommendation;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.ui.Fm9RigTabPanel;
import com.studio.fm9.ui.Fm9WorkbenchController;

class Fm9AutoLevelAndGateTest {

    @Test
    void closedLoopAutoLevelConvergesToZeroDbVuWithoutTouchingMasterVolumeAndUndoRestores() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(66.1);

        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        // Set initial AMP 1 Level to -12.0 dB and Master Volume to 4.2 (must remain untouched!)
        assertTrue(engine.rigApi().setParam("AMP", 1, "DISTORT_LEVEL", -12.0).ok());
        assertTrue(engine.rigApi().setParam("AMP", 1, "DISTORT_MASTER", 4.2).ok());
        assertTrue(engine.rigApi().setParam("INPUT", 1, "INPUT_THRESH", -45.0).ok());
        // Simulate steady guitar chord reading -16.5 dBFS (-4.5 dB VU) at current levels, idle noise floor -62 dBFS
        sim.setSimulatedTelemetrySignal(-62.0, -16.5);
        sim.setSimulatedAmpMonitors(0.94, 0.79, 1.0, -24.0);

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> true, false, 0L);
        Fm9WorkbenchController controller = new Fm9WorkbenchController(engine, tempoSync, () -> "", null, bus);
        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        SwingUtilities.invokeAndWait(() -> tabHolder[0] = new Fm9RigTabPanel(controller));
        Fm9RigTabPanel rigTab = tabHolder[0];

        try {
            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            // 1. Exact hardware CPU % (0x01 0x37) surfaces on Tab 5 header pill (no "~" estimate tilde!)
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(controller.isHardwareCpuLive());
                assertEquals(66.1, controller.displayedLiveCpuPct(), 0.2);
                assertEquals("CPU 66%", rigTab.cpuPillText());
            });

            // 2. Sample live telemetry over passive 0x01 0x10 and compute Strum-to-Target leveling trim
            List<Double> out1Samples = new ArrayList<>();
            List<Double> in1Samples = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                Fm9LiveTelemetry tel = engine.rigApi().readLiveTelemetry(true, true, false).orElseThrow();
                assertTrue(tel.hasOut1());
                assertTrue(tel.hasIn1());
                assertTrue(tel.hasAmpMonitors());
                out1Samples.add(Fm9GainMeterMath.stereoMaxDbfs(tel.out1LeftLinear(), tel.out1RightLinear()));
                in1Samples.add(Fm9GainMeterMath.linearToDbfs(tel.in1Linear()));
            }

            FullRigSnapshot preSnap = engine.rigApi().readFullRigSnapshot();
            double mvBefore = preSnap.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow()
                    .params().get("DISTORT_MASTER").numericValue();

            LevelRecommendation rec = Fm9AutoLevelCalculator.compute(
                    out1Samples, preSnap, TargetPreset.CLEAN_RHYTHM.targetVuDb(),
                    TrimMode.AUTO, false, Fm9GainMeterMath.DEFAULT_VU_ZERO_REF_DBFS);
            assertTrue(rec.ok(), rec.errorMessage());
            assertFalse(rec.withinTolerance());
            assertEquals("AMP", rec.targetBlock());
            assertEquals("DISTORT_LEVEL", rec.targetParam());
            assertEquals(-4.5, rec.measuredVuDb(), 0.2);
            assertEquals(-7.5, rec.proposedValueDb(), 0.2);
            assertEquals(4.5, rec.deltaDb(), 0.2);

            // 3. Apply trim via controller -> auto-arms Undo, writes AMP Level, Master Volume stays untouched!
            SwingUtilities.invokeAndWait(() -> controller.applyLevelRecommendationAsync(rec));
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            assertTrue(controller.snapshotStatus().undoAvailable(), "Undo must be auto-armed on auto-level apply");
            FullRigSnapshot postSnap = engine.rigApi().readFullRigSnapshot();
            double mvAfter = postSnap.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow()
                    .params().get("DISTORT_MASTER").numericValue();
            assertEquals(mvBefore, mvAfter, 0.05, "Auto-leveler must NEVER alter Master Volume");

            // 4. Re-sample live OUT 1 VU -> closed loop converged to 0.0 dB VU!
            Fm9LiveTelemetry postTel = engine.rigApi().readLiveTelemetry(false, false, false).orElseThrow();
            double postVu = Fm9GainMeterMath.dbfsToFractalVuDb(
                    Fm9GainMeterMath.stereoMaxDbfs(postTel.out1LeftLinear(), postTel.out1RightLinear()));
            assertEquals(0.0, postVu, 0.25, "Closed-loop OUT 1 VU should land on 0.0 dB red line");

            // 5. Undo returns OUT 1 VU back to -4.5 dB cleanly
            SwingUtilities.invokeAndWait(controller::undoAsync);
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });
            Fm9LiveTelemetry undoneTel = engine.rigApi().readLiveTelemetry(false, false, false).orElseThrow();
            double undoneVu = Fm9GainMeterMath.dbfsToFractalVuDb(
                    Fm9GainMeterMath.stereoMaxDbfs(undoneTel.out1LeftLinear(), undoneTel.out1RightLinear()));
            assertEquals(-4.5, undoneVu, 0.25);

            // 6. Shared Amp channel fallback -> trims OUTPUT 1 OUTPUT_SCENE1 instead of AMP 1 Level
            LevelRecommendation sharedRec = Fm9AutoLevelCalculator.compute(
                    out1Samples, preSnap, 0.0, TrimMode.AUTO, true, Fm9GainMeterMath.DEFAULT_VU_ZERO_REF_DBFS);
            assertTrue(sharedRec.ok());
            assertEquals("OUTPUT", sharedRec.targetBlock());
            assertEquals("OUTPUT_SCENE1", sharedRec.targetParam());

            // 7. Noise-Floor Gate Calibration on -62 dBFS idle floor -> recommends -57.0 dB (+5 dB margin)
            GateRecommendation gateRec = Fm9NoiseGateCalibrator.calibrate(in1Samples, preSnap);
            assertTrue(gateRec.ok(), gateRec.errorMessage());
            assertEquals(-57.0, gateRec.recommendedThresholdDb(), 0.5);

            // Accidental strum (-20 dBFS peak) is rejected cleanly
            GateRecommendation noisyRec = Fm9NoiseGateCalibrator.calibrate(
                    List.of(-62.0, -61.5, -20.0, -60.0, -61.0, -62.0), preSnap);
            assertFalse(noisyRec.ok());

            // 8. Switching away from Gain & Leveling tab automatically turns live telemetry OFF
            SwingUtilities.invokeAndWait(() -> {
                rigTab.selectGainLevelingTab(true);
                controller.setLiveTelemetryEnabled(true);
                assertTrue(controller.isLiveTelemetryEnabled());
                rigTab.selectGainLevelingTab(false);
                assertFalse(controller.isLiveTelemetryEnabled());
            });
        } finally {
            SwingUtilities.invokeAndWait(rigTab::close);
            controller.close();
            tempoSync.close();
            engine.close();
        }
    }
}
