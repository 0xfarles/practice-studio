package com.studio.fm9.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.CadenceMemory;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionAssessment;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionPreset;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionRole;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.PhraseLengthMode;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.TurnaroundSendMode;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9PhraseAndTensionFxTest {

    @Test
    void turnaroundBloomCurveAndAuxSendThrowVsBaselineRelativeAndPreSwellAndStopDecay() {
        // 1. Verify pure canonical turnaround bloom curve across 8-bar phrase
        assertEquals(0.0, Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(0, 8, 0.5), 1e-6);
        assertEquals(0.0, Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(5, 8, 0.9), 1e-6);
        assertEquals(0.14, Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(6, 8, 0.5), 1e-3);
        double bar8Start = Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(7, 8, 0.0);
        double bar8Mid = Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(7, 8, 0.5);
        double bar8End = Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(7, 8, 1.0);
        assertEquals(0.28, bar8Start, 1e-3);
        assertTrue(bar8Mid > bar8Start && bar8Mid < bar8End, "Bar 8 swell must rise monotonically");
        assertEquals(1.0, bar8End, 1e-3);
        // Bar 9 wraps to Bar 1 Beat 1 -> snaps cleanly to 0.0!
        assertEquals(0.0, Fm9PhraseClockAndArcs.computeTurnaroundBloomAlpha(8, 8, 0.0), 1e-6);

        // 2. End-to-end offline simulator test: Console Aux-Send Throw + Pre-Swell + 400 ms Stop Decay
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        sim.simulateHardwareParamChange(70, 0, "DELAY_GAIN", 100.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_GAIN", 100.0);
        sim.simulateHardwareParamChange(70, 0, "DELAY_MIX", 22.0);
        sim.simulateHardwareParamChange(66, 0, "REVERB_MIX", 20.0);

        AtomicLong clock = new AtomicLong(10_000_000_000L);
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 12, clock::get);
             Fm9PhraseClockAndArcs phrase = new Fm9PhraseClockAndArcs(arb, cat, bus, clock::get, false)) {

            // Engage Plex 1 (178) & MultiTap 1 (74) so we exercise 4 Aux-Send Input Gain PIDs!
            engine.rigApi().setBypass("PLEX", 1, false);
            engine.rigApi().setBypass("MULTITAP", 1, false);
            sim.simulateHardwareParamChange(178, 0, "PLEX_INGAIN", 100.0);
            sim.simulateHardwareParamChange(74, 0, "MULTITAP_INGAIN", 100.0);

            var rig = engine.rigApi().readFullRigSnapshot();
            arb.onRigSnapshotUpdated(rig);
            phrase.onRigSnapshotUpdated(rig);

            // Enable Console Aux-Send Throw (4-bar phrase, 25% idle floor)
            phrase.configure(true, true, TurnaroundSendMode.AUX_SEND_THROW, 25,
                    PhraseLengthMode.FOUR_BARS, false, TensionPreset.OFF, false, 16, 100);

            // Bar 1 Beat 1 -> Aux Sends sit cleanly at 25% idle floor; MIX stays untouched at 22%/20%!
            bus.publish(new StudioEvent.BeatTickEvent(0, 7680, 0, 0, 0.0, 4.0, 120, true, false, clock.get()));
            arb.tickNowForTest();
            assertEquals(25.0, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.3);
            assertEquals(25.0, sim.currentDisplayValue(66, 0, "REVERB_GAIN"), 0.3);
            assertEquals(25.0, sim.currentDisplayValue(178, 0, "PLEX_INGAIN"), 0.3);
            assertEquals(25.0, sim.currentDisplayValue(74, 0, "MULTITAP_INGAIN"), 0.3);
            assertEquals(22.0, sim.currentDisplayValue(70, 0, "DELAY_MIX"), 0.2,
                    "Aux-Send Throw mode must NOT touch DELAY_MIX");

            // Advance into Bar 4 Beat 4 (turnaround climax) -> Aux Sends throw up near 100%!
            bus.publish(new StudioEvent.BeatTickEvent(1920, 7680, 1, 0, 0.0, 4.0, 120, true, false, clock.get()));
            bus.publish(new StudioEvent.BeatTickEvent(3840, 7680, 2, 0, 0.0, 4.0, 120, true, false, clock.get()));
            bus.publish(new StudioEvent.BeatTickEvent(7600, 7680, 3, 3, 0.99, 0.01, 120, true, false, clock.get()));
            arb.tickNowForTest();
            assertTrue(sim.currentDisplayValue(70, 0, "DELAY_GAIN") > 95.0,
                    "Bar 4 climax must throw DELAY_GAIN toward 100%");
            assertTrue(sim.currentDisplayValue(66, 0, "REVERB_GAIN") > 95.0,
                    "Bar 4 climax must throw REVERB_GAIN toward 100%");

            // Bar 5 Beat 1 -> snaps crisply closed back to 25% for natural tail spillover!
            bus.publish(new StudioEvent.BeatTickEvent(0, 7680, 4, 0, 0.0, 4.0, 120, true, false, clock.get()));
            arb.tickNowForTest();
            assertEquals(25.0, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.3,
                    "Beat 1 must snap DELAY_GAIN closed to 25% idle floor");

            // Queue Section Pre-Swell (4 beats remaining) on Bar 1 -> ramps bloomAlpha cleanly to 1.0!
            JamSectionSummary nextSec = new JamSectionSummary("B", "Peak", "peak", "C", "Major", 8, 120, "peak", 0.9, "C");
            bus.publish(new StudioEvent.SectionQueuedEvent(0, 1, nextSec, 4.0, true, clock.get()));
            bus.publish(new StudioEvent.BeatTickEvent(960, 7680, 4, 2, 0.0, 2.0, 120, true, false, clock.get()));
            arb.tickNowForTest();
            assertEquals(62.5, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 1.0,
                    "Pre-Swell halfway across 4 beats must ramp DELAY_GAIN to ~62.5%");

            // Transport Stop -> smooth 400 ms decay restores Aux-Send Input Gains back to 100% baseline!
            bus.publish(new StudioEvent.TransportStateEvent(true, false, false, null, "", 120, 4, "", "", clock.get()));
            clock.addAndGet(200_000_000L);
            phrase.tickWatchdogForTest();
            arb.tickNowForTest();
            double midDecayGain = sim.currentDisplayValue(70, 0, "DELAY_GAIN");
            assertTrue(midDecayGain > 62.5 && midDecayGain < 100.0,
                    "Mid-decay at 200 ms must smoothly ramp back toward 100% baseline (got " + midDecayGain + ")");

            clock.addAndGet(250_000_000L); // > 400 ms total
            phrase.tickWatchdogForTest();
            arb.tickNowForTest();
            assertEquals(100.0, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.25,
                    "Completed 400 ms stop-decay must restore DELAY_GAIN to exact 100% baseline");
            assertEquals(100.0, sim.currentDisplayValue(66, 0, "REVERB_GAIN"), 0.25);

            // Switch to Baseline-Relative Mode (Default): Bar 4 swells DELAY_MIX & REVERB_TIME while DELAY_GAIN stays 100%!
            phrase.configure(true, true, TurnaroundSendMode.BASELINE_RELATIVE, 25,
                    PhraseLengthMode.FOUR_BARS, false, TensionPreset.OFF, false, 16, 100);
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, nextSec, true, false, clock.get()));
            for (int bar = 0; bar < 3; bar++) {
                bus.publish(new StudioEvent.BeatTickEvent(bar * 1920, 7680, bar, 0, 0.0, 4.0, 120, true, false, clock.get()));
            }
            bus.publish(new StudioEvent.BeatTickEvent(7600, 7680, 3, 3, 0.99, 0.01, 120, true, false, clock.get()));
            arb.tickNowForTest();
            assertEquals(100.0, sim.currentDisplayValue(70, 0, "DELAY_GAIN"), 0.2,
                    "Baseline-Relative mode must NEVER attenuate DELAY_GAIN");
            assertTrue(sim.currentDisplayValue(70, 0, "DELAY_MIX") > 34.0,
                    "Baseline-Relative mode must swell DELAY_MIX on turnaround climax");
        }
    }

    @Test
    void harmonicTensionScoresAll27QualitiesAndDistinguishesAuthenticVsDeceptiveResolutions() {
        ParsedKeyMode cMajor = Fm9MusicalMath.parseKeyAndMode("C", "Ionian");

        // Every one of the 27 ChordQualityKind enum values must score cleanly in [0..1]
        for (ChordQualityKind kind : ChordQualityKind.values()) {
            ActiveChord c = ActiveChord.of(0, "", kind, "", null, null, 0, 0, 4.0);
            TensionAssessment res = Fm9HarmonicTensionAnalyzer.analyze(cMajor, c, null, CadenceMemory.EMPTY);
            assertNotNull(res);
            assertTrue(res.tensionScore() >= 0.0 && res.tensionScore() <= 1.0,
                    "Score out of bounds for " + kind + ": " + res.tensionScore());
        }

        ActiveChord cMaj = ActiveChord.of(0, "C", ChordQualityKind.MAJOR, "", null, null, 0, 0, 4.0);
        ActiveChord g7 = ActiveChord.of(7, "G7", ChordQualityKind.DOM7, "", null, null, 1, 0, 4.0);
        ActiveChord am7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "", null, null, 2, 0, 4.0);
        ActiveChord dSus4 = ActiveChord.of(2, "Dsus4", ChordQualityKind.SUS4, "", null, null, 0, 0, 4.0);
        ActiveChord fsDim7 = ActiveChord.of(6, "F#dim7", ChordQualityKind.DIM7, "", null, null, 0, 0, 4.0);
        ActiveChord bbMaj = ActiveChord.of(10, "Bb", ChordQualityKind.MAJOR, "", null, null, 0, 0, 4.0);

        // 1. Tonic settled = 0.0
        TensionAssessment tonic = Fm9HarmonicTensionAnalyzer.analyze(cMajor, cMaj, g7, CadenceMemory.EMPTY);
        assertEquals(TensionRole.TONIC_SETTLED, tonic.role());
        assertEquals(0.0, tonic.tensionScore(), 1e-6);

        // 2. V7 -> I approaching tonic = high tension (>= 0.9)
        TensionAssessment v7ToI = Fm9HarmonicTensionAnalyzer.analyze(cMajor, g7, cMaj, tonic.nextMemory());
        assertEquals(TensionRole.DOMINANT_APPROACHING_TONIC, v7ToI.role());
        assertTrue(v7ToI.tensionScore() >= 0.90);
        assertTrue(v7ToI.cadenceLabel().contains("V7→I"));

        // 3. Authentic resolution V7 -> I settles cleanly (< 0.25)
        TensionAssessment resolved = Fm9HarmonicTensionAnalyzer.analyze(cMajor, cMaj, null, v7ToI.nextMemory());
        assertEquals(TensionRole.AUTHENTIC_RESOLUTION, resolved.role());
        assertTrue(resolved.tensionScore() < 0.25);

        // 4. Deceptive resolution V7 -> vi HOLDS atmospheric bloom (>= 0.70)!
        TensionAssessment deceptive = Fm9HarmonicTensionAnalyzer.analyze(cMajor, am7, null, v7ToI.nextMemory());
        assertEquals(TensionRole.DECEPTIVE_RESOLUTION, deceptive.role());
        assertTrue(deceptive.tensionScore() >= 0.70);
        assertTrue(deceptive.cadenceLabel().contains("deceptive"));

        // 5. Sus4 float, Dim7 passing, Modal bVII
        assertEquals(TensionRole.SUSPENDED_FLOAT,
                Fm9HarmonicTensionAnalyzer.analyze(cMajor, dSus4, null, CadenceMemory.EMPTY).role());
        assertEquals(TensionRole.DIMINISHED_PASSING,
                Fm9HarmonicTensionAnalyzer.analyze(cMajor, fsDim7, null, CadenceMemory.EMPTY).role());
        assertEquals(TensionRole.MODAL_BORROWED,
                Fm9HarmonicTensionAnalyzer.analyze(cMajor, bbMaj, null, CadenceMemory.EMPTY).role());
    }

    @Test
    void typeIILongArcSweepsLogHzAndSkipsMusicalSyncOwnedCombMultitapBlocks() {
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(cat);
        // Set PLEX 1 filter freq to 1000 Hz, MULTITAP 1 to "Comb Filter Delay" (owned by Musical Sync!)
        sim.simulateHardwareParamChange(178, 0, "PLEX_FILTERFREQ", 1000.0);
        sim.simulateHardwareParamChange(178, 0, "PLEX_DIFFUSION", 30.0);
        sim.simulateHardwareSubtypeChange(74, 0, "Comb Filter Delay");
        sim.simulateHardwareParamChange(74, 0, "MULTITAP_FREQ", 1200.0);

        AtomicLong clock = new AtomicLong(20_000_000_000L);
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, cat, new LlmClientHandle(null), null);
             Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(true), 0L);
             Fm9ParameterArbitrator arb = new Fm9ParameterArbitrator(engine, 0L, 12, clock::get);
             Fm9PhraseClockAndArcs phrase = new Fm9PhraseClockAndArcs(arb, cat, bus, clock::get, false)) {

            engine.rigApi().setBypass("PLEX", 1, false);
            engine.rigApi().setBypass("MULTITAP", 1, false);
            var rig = engine.rigApi().readFullRigSnapshot();

            musicalSync.onRigSnapshotUpdated(rig);
            arb.setMusicalSyncOwnedPredicate(musicalSync::isBlockPidOwned);
            arb.onRigSnapshotUpdated(rig);
            phrase.onRigSnapshotUpdated(rig);

            assertTrue(musicalSync.isBlockPidOwned(74, 107),
                    "Comb Filter Delay MULTITAP_FREQ (107) must be owned by Fm9MusicalSyncConductor");
            assertFalse(musicalSync.isBlockPidOwned(178, 83),
                    "PLEX_FILTERFREQ (83) is NOT owned by Fm9MusicalSyncConductor");

            int mtFreqBefore = sim.currentWire16(74, 0, 107);

            // Enable 8-bar Type-II Long Arc at 100% intensity (turnaround off so only Long Arc acts)
            phrase.configure(true, false, TurnaroundSendMode.BASELINE_RELATIVE, 25,
                    PhraseLengthMode.EIGHT_BARS, false, TensionPreset.OFF, true, 8, 100);

            // Advance 2 bars (quarter cycle of 8-bar arc -> sin(pi/2) = +1.0 -> +1.25 octaves on PLEX_FILTERFREQ!)
            bus.publish(new StudioEvent.BeatTickEvent(0, 15360, 0, 0, 0.0, 4.0, 120, true, false, clock.get()));
            bus.publish(new StudioEvent.BeatTickEvent(1920, 15360, 1, 0, 0.0, 4.0, 120, true, false, clock.get()));
            bus.publish(new StudioEvent.BeatTickEvent(3840, 15360, 2, 0, 0.0, 4.0, 120, true, false, clock.get()));
            arb.tickNowForTest();

            double expectedHz = 1000.0 * Math.pow(2.0, 1.25); // ~2378.4 Hz
            assertEquals(expectedHz, sim.currentDisplayValue(178, 0, "PLEX_FILTERFREQ"), 60.0,
                    "PLEX_FILTERFREQ must sweep +1.25 octaves in log2 space at quarter-cycle");
            assertEquals(mtFreqBefore, sim.currentWire16(74, 0, 107),
                    "Musical-Sync-owned MULTITAP Comb block MUST be skipped by Type-II Long Arcs");
            assertEquals(40.0, sim.currentDisplayValue(178, 0, "PLEX_DIFFUSION"), 0.5,
                    "PLEX_DIFFUSION must drift +10% (half of +20% raised-cosine) at quarter-cycle");
        }
    }
}
