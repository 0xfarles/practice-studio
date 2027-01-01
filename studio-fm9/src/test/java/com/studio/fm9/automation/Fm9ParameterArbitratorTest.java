package com.studio.fm9.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import com.javabot.ai.LlmClientHandle;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9ParameterArbitrator.BaselineKey;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationFrame;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ModulationSlot;
import com.studio.fm9.automation.Fm9ParameterArbitrator.ParamDelta;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.sysex.Fm9TaperLaws;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9ParameterArbitratorTest {

    /**
     * Guardrail 4: Verifies every single parameter name, PID, range, and taper in the
     * approved FW 13.00 catalog table against {@link Fm9UnifiedCatalog#loadDefault()}.
     */
    @Test
    void verifiesAllFw13AutomationCatalogParametersPidsRangesAndTapers() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();

        record ExpectedParam(String family, String name, int pid, String taper, double min, double max) {
        }
        List<ExpectedParam> expected = List.of(
                // Aux-Send Throw (Input Gain PIDs)
                new ExpectedParam("DELAY", "DELAY_GAIN", 27, "linear", 0.0, 100.0),
                new ExpectedParam("REVERB", "REVERB_GAIN", 23, "linear", 0.0, 100.0),
                new ExpectedParam("PLEX", "PLEX_INGAIN", 50, "linear", 0.0, 100.0),
                new ExpectedParam("MULTITAP", "MULTITAP_INGAIN", 36, "linear", 0.0, 100.0),
                new ExpectedParam("PITCH", "PITCH_GAIN", 43, "linear", 0.0, 100.0),
                new ExpectedParam("RESONATOR", "RESONATOR_INGAIN", 2, "linear", 0.0, 100.0),
                // Ambient / Baseline
                new ExpectedParam("DELAY", "DELAY_MIX", 0, "linear", 0.0, 100.0),
                new ExpectedParam("DELAY", "DELAY_FEED", 14, "linear", -100.0, 100.0),
                new ExpectedParam("DELAY", "DELAY_MSTRFDBK", 32, "linear", 0.0, 200.0),
                new ExpectedParam("DELAY", "DELAY_DIFFUSE", 49, "linear", 0.0, 100.0),
                new ExpectedParam("REVERB", "REVERB_MIX", 0, "linear", 0.0, 100.0),
                new ExpectedParam("REVERB", "REVERB_TIME", 11, "linear", 0.1, 100.0),
                new ExpectedParam("REVERB", "REVERB_DIFFUSION", 14, "linear", 0.0, 100.0),
                new ExpectedParam("PLEX", "PLEX_MIX", 73, "linear", 0.0, 100.0),
                new ExpectedParam("PLEX", "PLEX_DECAY", 56, "linear", 0.01, 60.0),
                new ExpectedParam("PLEX", "PLEX_DIFFUSION", 57, "linear", 0.0, 100.0),
                new ExpectedParam("PLEX", "PLEX_LEVEL", 74, "linear", -80.0, 20.0),
                new ExpectedParam("MULTITAP", "MULTITAP_MIX", 31, "linear", 0.0, 100.0),
                new ExpectedParam("MULTITAP", "MULTITAP_DIFFMIX", 38, "linear", 0.0, 100.0),
                new ExpectedParam("MULTITAP", "MULTITAP_MSTRFDBK", 46, "linear", 0.0, 100.0),
                new ExpectedParam("PITCH", "PITCH_MIX", 38, "linear", 0.0, 100.0),
                new ExpectedParam("PITCH", "PITCH_LEVEL", 39, "linear", -80.0, 20.0),
                new ExpectedParam("RESONATOR", "RESONATOR_LEVEL", 34, "linear", -80.0, 20.0),
                new ExpectedParam("SYNTH", "SYNTH_LEVEL", 24, "linear", -80.0, 20.0),
                // Opt-in Gain Morph
                new ExpectedParam("DRIVE", "FUZZ_DRIVE", 1, "linear", 0.0, 10.0),
                new ExpectedParam("DRIVE", "FUZZ_LEVEL", 3, "linear", 0.0, 10.0),
                new ExpectedParam("AMP", "DISTORT_DRIVE", 11, "linear", 0.0, 10.0),
                new ExpectedParam("AMP", "DISTORT_TRIM", 53, "log", 0.1, 10.0),
                new ExpectedParam("AMP", "DISTORT_LEVEL", 1, "linear", -80.0, 20.0),
                // Type-II Long Arcs & Tension
                new ExpectedParam("FORMANT", "FORMANT_CTRL", 4, "linear", 0.0, 100.0),
                new ExpectedParam("FILTER", "FILTER_FREQ", 1, "log", 20.0, 20000.0),
                new ExpectedParam("PLEX", "PLEX_FILTERFREQ", 83, "log", 20.0, 20000.0),
                new ExpectedParam("MULTITAP", "MULTITAP_FREQ", 107, "log", 100.0, 10000.0),
                new ExpectedParam("PHASER", "PHASER_BIAS", 10, "linear", -1.0, 1.0),
                new ExpectedParam("PHASER", "PHASER_MIX", 11, "linear", 0.0, 100.0),
                new ExpectedParam("PHASER", "PHASER_FEEDBACK", 6, "linear", -99.99, 99.99)
        );

        for (ExpectedParam ep : expected) {
            BlockSpec blk = cat.block(ep.family()).orElseThrow(
                    () -> new AssertionError("Missing catalog block: " + ep.family()));
            ParamSpec p = blk.findParam(ep.name()).orElseThrow(
                    () -> new AssertionError("Missing catalog param: " + ep.family() + "." + ep.name()));
            assertEquals(ep.pid(), p.pid(), ep.family() + "." + ep.name() + " PID mismatch");
            assertTrue(p.isContinuous(), ep.family() + "." + ep.name() + " must be continuous");
            assertEquals(ep.taper(), p.taper().toLowerCase(java.util.Locale.ROOT),
                    ep.family() + "." + ep.name() + " taper mismatch");
            assertEquals(ep.min(), p.min(), 0.05, ep.family() + "." + ep.name() + " min mismatch");
            assertEquals(ep.max(), p.max(), 0.05, ep.family() + "." + ep.name() + " max mismatch");
        }

        // Verify DELAY_FEED (14) vs DELAY_MSTRFDBK (32) subtype visibility invariant
        BlockSpec dly = cat.block("DELAY").orElseThrow();
        SubtypeSpec dualDelay = dly.subtypes().stream()
                .filter(s -> "Dual Delay".equalsIgnoreCase(s.name())).findFirst().orElseThrow();
        assertFalse(dualDelay.isPidActive(14), "Dual Delay must NOT expose DELAY_FEED (14)");
        assertTrue(dualDelay.isPidActive(32), "Dual Delay MUST expose DELAY_MSTRFDBK (32)");

        SubtypeSpec stereoMindGuy = dly.subtypes().stream()
                .filter(s -> "Stereo Mind Guy".equalsIgnoreCase(s.name())).findFirst().orElseThrow();
        assertTrue(stereoMindGuy.isPidActive(14), "Stereo Mind Guy MUST expose DELAY_FEED (14)");
    }

    @Test
    void composesMultiSlotDeltasPreservesUndoAndRestoresExactHardwareBaseline() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        // Set Delay 1 Mix = 22%, Delay 1 Feedback = 40%, Delay 1 Input Gain = 100%
        sim.simulateHardwareParamChange(70, 0, "DELAY_MIX", 22.0);
        sim.simulateHardwareParamChange(70, 0, "DELAY_FEED", 40.0);
        sim.simulateHardwareParamChange(70, 0, "DELAY_GAIN", 100.0);

        AtomicLong clock = new AtomicLong(10_000_000_000L);
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 6, clock::get)) {

            FullRigSnapshot snap = engine.rigApi().readFullRigSnapshot();
            int baseMixWire = sim.currentWire16(70, 0, 0);
            int baseFeedWire = sim.currentWire16(70, 0, 14);
            int baseGainWire = sim.currentWire16(70, 0, 27);
            var undoBefore = engine.fetchSnapshots();

            arb.onRigSnapshotUpdated(snap);

            // Compose ENERGY (+10%) + PHRASE_FORM (+8%) + HARMONIC_TENSION (+4%) + Phase E GUITAR_REACTIVE (+3%) = +25% -> 47%
            arb.setSlotContribution(ModulationSlot.ENERGY,
                    ModulationFrame.of(List.of(ParamDelta.additive(70, 0, 10.0))));
            arb.setSlotContribution(ModulationSlot.PHRASE_FORM,
                    ModulationFrame.of(List.of(
                            ParamDelta.additive(70, 0, 8.0),
                            ParamDelta.auxSendThrow(70, 27, 0.5, 25.0, Fm9ParameterArbitrator.PRIORITY_HIGH))));
            arb.setSlotContribution(ModulationSlot.HARMONIC_TENSION,
                    ModulationFrame.of(List.of(
                            ParamDelta.additive(70, 0, 4.0),
                            ParamDelta.additive(70, 14, 55.0)))); // 40 + 55 = 95 -> clamped to safe ceiling 78%!
            arb.setGuitarReactiveSource((rig, now) ->
                    ModulationFrame.of(List.of(ParamDelta.additive(70, 0, 3.0))));

            int sent = arb.tickNowForTest();
            assertEquals(3, sent, "Expected DELAY_MIX, DELAY_FEED, DELAY_GAIN writes");
            assertEquals(47.0, sim.currentDisplayValue(70, 0, "DELAY_MIX"), 0.25);
            assertEquals(78.0, sim.currentDisplayValue(70, 0, "DELAY_FEED"), 0.25,
                    "DELAY_FEED must clamp to 78% safety ceiling to prevent runaway self-oscillation");
            assertEquals(62.5, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.25,
                    "Aux-Send Throw alpha=0.5 between floor 25% and baseline 100% must equal 62.5%");

            // Undo & A/B status must be 100% untouched!
            assertEquals(undoBefore, engine.fetchSnapshots(),
                    "Arbitrator live writes must NEVER mutate Undo or A/B status");

            // Clear Phase E source and restore all baselines synchronously -> exact initial wire16 restored!
            arb.setGuitarReactiveSource(null);
            arb.restoreAllBaselinesSynchronously();

            assertEquals(baseMixWire, sim.currentWire16(70, 0, 0), 1);
            assertEquals(baseFeedWire, sim.currentWire16(70, 0, 14), 1);
            assertEquals(baseGainWire, sim.currentWire16(70, 0, 27), 1);
            assertEquals(0, arb.stats().displacedParamCount());
        }
    }

    /**
     * Guardrail 1: Drift-proof 1.0 s recent-sent window prevents a 2.5 s rig poll straddling a
     * Bar-8 bloom -> Beat-1 Aux-Send snap (100% -> 25%) from falsely adopting a mid-bloom value
     * as the permanent baseline, while still adopting genuine manual edits outside ±48 LSBs.
     */
    @Test
    void recentSentWindowProtectsBaselineAcrossStraddlingPollAndAdoptsTrueManualKnobEdits() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        sim.simulateHardwareParamChange(70, 0, "DELAY_GAIN", 100.0);

        AtomicLong clock = new AtomicLong(100_000_000_000L);
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 6, clock::get)) {

            FullRigSnapshot initialSnap = engine.rigApi().readFullRigSnapshot();
            arb.onRigSnapshotUpdated(initialSnap);
            BaselineKey gainKey = new BaselineKey(initialSnap.presetNumber(), 70, 0, 27);
            assertEquals(100.0, arb.baselineDisplayFor(gainKey).orElseThrow(), 0.2);

            // Bar 8 ramp: 25% -> 75% -> 100%, then Beat-1 snap 100% -> 25% within 600 ms
            arb.setSlotContribution(ModulationSlot.PHRASE_FORM,
                    ModulationFrame.of(List.of(ParamDelta.auxSendThrow(70, 27, 0.0, 25.0, 100))));
            arb.tickNowForTest();
            clock.addAndGet(200_000_000L);

            arb.setSlotContribution(ModulationSlot.PHRASE_FORM,
                    ModulationFrame.of(List.of(ParamDelta.auxSendThrow(70, 27, 0.6667, 25.0, 100))));
            arb.tickNowForTest(); // sends ~75%
            FullRigSnapshot straddlingPollSnap = engine.rigApi().readFullRigSnapshot(); // captured mid-bloom at ~75%!

            clock.addAndGet(200_000_000L);
            arb.setSlotContribution(ModulationSlot.PHRASE_FORM,
                    ModulationFrame.of(List.of(ParamDelta.auxSendThrow(70, 27, 1.0, 25.0, 100))));
            arb.tickNowForTest(); // sends 100%

            clock.addAndGet(150_000_000L);
            arb.setSlotContribution(ModulationSlot.PHRASE_FORM,
                    ModulationFrame.of(List.of(ParamDelta.auxSendThrow(70, 27, 0.0, 25.0, 100))));
            arb.tickNowForTest(); // Beat-1 snaps closed to 25%!
            assertEquals(25.0, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.25);

            // Now the slow 250 ms poll that started mid-bloom arrives with liveWire16 = ~75%!
            // A naive single-latest comparator would compare 75% vs 25% and corrupt baseline to 75%.
            // The 1.0 s recent-sent window [25%..100%] recognizes 75% as Arbitrator-caused!
            clock.addAndGet(100_000_000L);
            arb.onRigSnapshotUpdated(straddlingPollSnap);
            assertEquals(100.0, arb.baselineDisplayFor(gainKey).orElseThrow(), 0.2,
                    "Straddling poll at mid-bloom 75% MUST NOT corrupt clean 100% baseline");

            // Now advance 2.5 s so the 1.0 s window expires (steady hold at 25%), then user manually turns knob to 60%!
            clock.addAndGet(2_500_000_000L);
            sim.simulateHardwareParamChange(70, 0, "DELAY_GAIN", 60.0);
            FullRigSnapshot manualSnap = engine.rigApi().readFullRigSnapshot();
            arb.onRigSnapshotUpdated(manualSnap);
            assertEquals(60.0, arb.baselineDisplayFor(gainKey).orElseThrow(), 0.25,
                    "Manual knob turn outside [minSent-48, maxSent+48] MUST be adopted as new clean baseline");
        }
    }

    /**
     * Guardrail 3: Caps Arbitrator bursts to {@code <= 6} param writes per 100 ms tick and
     * strictly prioritizes Beat-1 Aux-Send snaps ahead of normal additive deltas.
     */
    @Test
    void capsBurstToSixWritesPerTickAndPrioritizesBeat1AuxSendSnaps() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        // Engage Plex 1 (178) & MultiTap 1 (74) alongside Delay 1 (70) & Reverb 1 (66) on Preset 017
        sim.simulateHardwareParamChange(70, 0, "DELAY_GAIN", 100.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_GAIN", 100.0);
        sim.simulateHardwareParamChange(70, 0, "DELAY_MIX", 20.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_MIX", 20.0);

        AtomicLong clock = new AtomicLong(50_000_000_000L);
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 6, clock::get)) {

            engine.rigApi().setBypass("PLEX", 1, false);
            engine.rigApi().setBypass("MULTITAP", 1, false);
            sim.simulateHardwareParamChange(178, 0, "PLEX_INGAIN", 100.0);
            sim.simulateHardwareParamChange(74, 0, "MULTITAP_INGAIN", 100.0);
            sim.simulateHardwareParamChange(178, 0, "PLEX_MIX", 25.0);
            sim.simulateHardwareParamChange(74, 0, "MULTITAP_MIX", 25.0);

            arb.onRigSnapshotUpdated(engine.rigApi().readFullRigSnapshot());

            // Queue 10 simultaneous deltas: 2 Beat-1 snaps (priority 100) + 8 normal deltas (priority 10)
            List<ParamDelta> deltas = new ArrayList<>();
            deltas.add(ParamDelta.additive(70, 0, 12.0));    // DELAY_MIX
            deltas.add(ParamDelta.additive(70, 14, 15.0));   // DELAY_FEED
            deltas.add(ParamDelta.additive(70, 49, 18.0));   // DELAY_DIFFUSE
            deltas.add(ParamDelta.additive(66, 0, 12.0));    // REVERB_MIX
            deltas.add(ParamDelta.additive(66, 11, 2.0));    // REVERB_TIME
            deltas.add(ParamDelta.additive(66, 14, 15.0));   // REVERB_DIFFUSION
            deltas.add(ParamDelta.additive(178, 73, 14.0));  // PLEX_MIX
            deltas.add(ParamDelta.additive(74, 31, 14.0));   // MULTITAP_MIX
            // High-priority Beat-1 Aux-Send snaps placed at the END of the list to prove priority sorting!
            deltas.add(ParamDelta.auxSendThrow(70, 27, 0.0, 25.0, Fm9ParameterArbitrator.PRIORITY_BEAT1_SNAP));
            deltas.add(ParamDelta.auxSendThrow(66, 23, 0.0, 25.0, Fm9ParameterArbitrator.PRIORITY_BEAT1_SNAP));

            arb.setSlotContribution(ModulationSlot.PHRASE_FORM, ModulationFrame.of(deltas));

            int tick1Sent = arb.tickNowForTest();
            assertEquals(6, tick1Sent, "Tick 1 must cap burst strictly at <= 6 param writes");
            // Both Beat-1 Aux-Send snaps MUST have executed in tick 1!
            assertEquals(25.0, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.25,
                    "DELAY_GAIN Beat-1 snap must fire in tick 1");
            assertEquals(25.0, sim.currentDisplayValue(66, 0, "REVERB_GAIN"), 0.25,
                    "REVERB_GAIN Beat-1 snap must fire in tick 1");

            // Remaining 4 deltas cleanly flush on tick 2
            int tick2Sent = arb.tickNowForTest();
            assertEquals(4, tick2Sent, "Remaining 4 dirty params must drain on tick 2");
            assertEquals(0, arb.tickNowForTest(), "Tick 3 must dedup to 0 writes once converged");
        }
    }

    @Test
    void respectsModifierDrivenParallelWetMixMusicalSyncOwnerAndPauseGuards() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        // Attach Pedal 1 modifier to DELAY_MIX (eid 70, pid 0)
        sim.attachModifier(0, 10, 70, 0);
        // Make REVERB 1 (eid 66) wet-only parallel (MIX = 100%)
        sim.simulateHardwareParamChange(66, 0, "REVERB_MIX", 100.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_TIME", 2.0);
        // Engage MULTITAP 1 (eid 74) and simulate musical-sync ownership on MULTITAP_FREQ (pid 107)
        sim.simulateHardwareParamChange(74, 0, "MULTITAP_FREQ", 1000.0);

        AtomicBoolean paused = new AtomicBoolean(true);
        AtomicLong clock = new AtomicLong(1_000_000_000L);
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 6, clock::get)) {

            engine.rigApi().setBypass("MULTITAP", 1, false);
            arb.setPausedSupplier(paused::get);
            arb.setMusicalSyncOwnedPredicate((eid, pid) -> eid == 74 && pid == 107);
            arb.onRigSnapshotUpdated(engine.rigApi().readFullRigSnapshot());

            int dlyMixBefore = sim.currentWire16(70, 0, 0);
            int revMixBefore = sim.currentWire16(66, 0, 0);
            int mtFreqBefore = sim.currentWire16(74, 0, 107);

            arb.setSlotContribution(ModulationSlot.ENERGY, ModulationFrame.of(List.of(
                    ParamDelta.additive(70, 0, 20.0),    // modifierDriven -> skip!
                    ParamDelta.additive(66, 0, -30.0),   // parallel wet-only MIX == 100% -> skip!
                    ParamDelta.logOctave(74, 107, 1.0),  // musicalSync owned -> skip!
                    ParamDelta.additive(66, 11, 1.5)     // REVERB_TIME -> ALLOWED!
            )));

            // While paused -> ZERO writes
            assertEquals(0, arb.tickNowForTest(), "Arbitrator must transmit 0 writes while paused");

            // Release pause -> ONLY REVERB_TIME transmits
            paused.set(false);
            int sent = arb.tickNowForTest();
            assertEquals(1, sent, "Only non-guarded REVERB_TIME should transmit");
            assertEquals(dlyMixBefore, sim.currentWire16(70, 0, 0), "modifierDriven DELAY_MIX must be skipped");
            assertEquals(revMixBefore, sim.currentWire16(66, 0, 0), "parallel wet-only REVERB_MIX must be skipped");
            assertEquals(mtFreqBefore, sim.currentWire16(74, 0, 107), "musicalSync-owned MULTITAP_FREQ must be skipped");
            assertEquals(3.5, sim.currentDisplayValue(66, 0, "REVERB_TIME"), 0.15);
        }
    }
}
