package com.studio.fm9.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9FxProfile.PlacementStrategy;
import com.studio.fm9.fx.Fm9FxProfileRouter.ActivationResult;
import com.studio.fm9.fx.Fm9FxProfileRouter.SwitchTier;
import com.studio.fm9.fx.Fm9FxProfileRouter.TierMatch;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankLoadResult;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankPreview;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankTier;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanCodec;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.Fm9MidiTransport;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9FxProfileRouterAndBankTest {

    @Test
    void fullPerformanceBankStagesChannelsAndEnablesZeroReadbackTierZeroSpilloverSwitching() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        ParsedKeyMode eDor = Fm9MusicalMath.parseKeyAndMode("E", "Dorian");
        ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
        Fm9MusicalSyncConfig cfg = Fm9MusicalSyncConfig.defaults();

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            // Preset 017 AC-20 Deluxe includes heavy PLEX 1 (+12%) & MULTITAP 1 (+9%) = 67.5% base CPU:
            // Both Lite Bank (+23% real FM9 Pitch+Reso) and Full Bank (+29.5%) must be refused until heavy FX are freed.
            FullRigSnapshot heavySnap = engine.deviceClient().readFullRigSnapshot();
            assertFalse(Fm9PerformanceBankBuilder.preview(BankTier.LITE, heavySnap, catalog).feasible());
            assertFalse(Fm9PerformanceBankBuilder.preview(BankTier.FULL, heavySnap, catalog).feasible());

            // Free PLEX 1 (R3:C9 -> row 2, col 8) & MULTITAP 1 (R3:C8 -> row 2, col 7) to model a ~46.5% live preset!
            assertTrue(engine.deviceClient().deleteCell(2, 8, true).ok());
            assertTrue(engine.deviceClient().deleteCell(2, 7, true).ok());
            FullRigSnapshot beforeBank = engine.deviceClient().readFullRigSnapshot();
            Fm9GridModel originalGrid = Fm9GridModel.fromSnapshot(beforeBank, catalog);

            // 1. Preview & Load Full Bank (PITCH + RESONATOR + SYNTH)
            BankPreview preview = Fm9PerformanceBankBuilder.preview(BankTier.FULL, beforeBank, catalog);
            assertTrue(preview.feasible(), preview.errorMessage());
            assertEquals(3, preview.blocksToAdd().size());

            BankLoadResult loadRes = Fm9PerformanceBankBuilder.loadBank(
                    BankTier.FULL, engine, beforeBank, catalog, eDor, em7, cfg, false);
            assertTrue(loadRes.ok(), loadRes.summary() + " " + loadRes.details());
            assertTrue(engine.fetchSnapshots().undoAvailable(), "Undo must be armed before bank load");

            FullRigSnapshot postBank = engine.deviceClient().readFullRigSnapshot();
            RigBlockSnapshot pitch = findBlock(postBank, "PITCH");
            RigBlockSnapshot reso = findBlock(postBank, "RESONATOR");
            RigBlockSnapshot synth = findBlock(postBank, "SYNTH");
            assertTrue(pitch.bypassed() && reso.bypassed() && synth.bypassed(),
                    "Bank blocks must start bypassed ready for Tier-0 engagement");
            // SYNTH 1 should be placed upstream of REVERB 1 so Reverb supplies its ambient release tail
            RigBlockSnapshot reverb = findBlock(postBank, "REVERB");
            assertTrue(synth.gridCol() < reverb.gridCol(),
                    "SYNTH 1 (col " + synth.gridCol() + ") should sit upstream of REVERB 1 (col " + reverb.gridCol() + ")");

            // 2. Verify all 4 Pitch profiles + Resonator + Synth match Tier 0 via channel fingerprint!
            Fm9FxProfile twin = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC).orElseThrow();
            Fm9FxProfile shimmer = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARP_SHIMMER).orElseThrow();
            Fm9FxProfile arp = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SPACE_ARP).orElseThrow();
            Fm9FxProfile choir = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_QUAD_CHOIR).orElseThrow();
            Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
            Fm9FxProfile drone = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SYNTH_DRONE).orElseThrow();

            assertEquals("A", Fm9FxProfileRouter.resolveTier(twin, postBank, catalog).matchedChannel());
            assertEquals("B", Fm9FxProfileRouter.resolveTier(shimmer, postBank, catalog).matchedChannel());
            assertEquals("C", Fm9FxProfileRouter.resolveTier(arp, postBank, catalog).matchedChannel());
            assertEquals("D", Fm9FxProfileRouter.resolveTier(choir, postBank, catalog).matchedChannel());
            assertEquals("A", Fm9FxProfileRouter.resolveTier(halo, postBank, catalog).matchedChannel());
            assertEquals("A", Fm9FxProfileRouter.resolveTier(drone, postBank, catalog).matchedChannel());

            // 3. Activate Shimmer (Ch B) at Tier 0 -> assert ZERO 0x1F bulk reads!
            List<BlockRef> bankRefs = List.of(
                    new BlockRef("PITCH", 1), new BlockRef("RESONATOR", 1), new BlockRef("SYNTH", 1));
            sim.clearTransmittedFrames();
            ActivationResult t0Shim = Fm9FxProfileRouter.activateProfile(
                    shimmer, engine, postBank, catalog, eDor, em7, cfg, bankRefs, false, true);
            assertTrue(t0Shim.ok(), t0Shim.summary());
            assertEquals(SwitchTier.TIER_0_INSTANT, t0Shim.tierUsed());
            long bulkReads = sim.transmittedFrames().stream()
                    .filter(f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BULK_READ)
                    .count();
            assertEquals(0L, bulkReads, "Tier 0 must execute zero 0x1F bulk reads!");

            // 4. Cross-block Tier-0 switch PITCH -> RESONATOR obeys spillover order (engage RESO BEFORE bypass PITCH!)
            FullRigSnapshot afterShim = engine.deviceClient().readFullRigSnapshot();
            sim.clearTransmittedFrames();
            ActivationResult t0Reso = Fm9FxProfileRouter.activateProfile(
                    halo, engine, afterShim, catalog, eDor, em7, cfg, bankRefs, false, true);
            assertTrue(t0Reso.ok(), t0Reso.summary());
            assertEquals(SwitchTier.TIER_0_INSTANT, t0Reso.tierUsed());

            List<byte[]> bypassFrames = sim.transmittedFrames().stream()
                    .filter(f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BYPASS)
                    .toList();
            assertEquals(2, bypassFrames.size(), "Expected engage RESO + bypass PITCH");
            assertEquals(162, Fm9SysexProtocol.unpack14(bypassFrames.get(0)[6], bypassFrames.get(0)[7]),
                    "Entering RESONATOR 1 (eid=162) must engage FIRST for spillover");
            assertEquals(0, bypassFrames.get(0)[8] & 0x7F, "RESONATOR 1 must be engaged (0)");
            assertEquals(110, Fm9SysexProtocol.unpack14(bypassFrames.get(1)[6], bypassFrames.get(1)[7]),
                    "Leaving PITCH 1 (eid=110) must bypass SECOND");
            assertEquals(1, bypassFrames.get(1)[8] & 0x7F, "PITCH 1 must be bypassed (1)");

            // 5. Single Undo restores the exact pre-bank 6x14 grid!
            assertTrue(engine.undo(), "Single Undo must restore pre-bank rig cleanly");
            Fm9GridModel restoredGrid = Fm9GridModel.fromSnapshot(engine.deviceClient().readFullRigSnapshot(), catalog);
            assertEquals(originalGrid, restoredGrid);
        }
    }

    @Test
    void sequentialTierTwoAndTierOneAuditionsOnPackedZeroShuntPresetUnwindInSingleUndo() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018(); // Packed 14-block zero-shunt preset!
        sim.setSimulatedHardwareCpuPct(64.0); // Realistic headroom so Resonator (+4.5%) + Synth (+6.5%) stay <= 78%
        ParsedKeyMode gMixo = Fm9MusicalMath.parseKeyAndMode("G", "Mixolydian");
        ActiveChord g7 = ActiveChord.of(7, "G7", ChordQualityKind.DOM7, "", null, null, 0, 0, 4.0);
        Fm9MusicalSyncConfig cfg = Fm9MusicalSyncConfig.defaults();

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            FullRigSnapshot original = engine.deviceClient().readFullRigSnapshot();
            Fm9GridModel originalGrid = Fm9GridModel.fromSnapshot(original, catalog);

            // 1. Tier 2: Install Resonator Halo on packed 14-block preset (parallel branch, 0 shunts!)
            Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
            ActivationResult r1 = Fm9FxProfileRouter.activateProfile(
                    halo, engine, original, catalog, gMixo, g7, cfg, List.of(), false, true);
            assertTrue(r1.ok(), r1.summary());
            assertEquals(SwitchTier.TIER_2_TOPOLOGY, r1.tierUsed());
            assertTrue(engine.fetchSnapshots().undoAvailable());
            String armedUndoSummary = engine.fetchSnapshots().undoSummary();

            // 2. Tier 1: Switch Resonator in-place to Bright Acoustic Resonator (positive feedback!)
            sim.setSimulatedHardwareCpuPct(68.5);
            FullRigSnapshot afterHalo = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile bright = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_ACOUSTIC).orElseThrow();
            TierMatch m = Fm9FxProfileRouter.resolveTier(bright, afterHalo, catalog);
            assertEquals(SwitchTier.TIER_1_DELTA, m.tier());

            ActivationResult r2 = Fm9FxProfileRouter.activateProfile(
                    bright, engine, afterHalo, catalog, gMixo, g7, cfg, List.of(), false, true);
            assertTrue(r2.ok(), r2.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, r2.tierUsed());

            // 3. Tier 2: Install Synth Drone Pad upstream of Reverb 1 (68.5% + 6.5% = 75% <= 78% safe limit)
            FullRigSnapshot afterBright = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile drone = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SYNTH_DRONE).orElseThrow();
            ActivationResult r3 = Fm9FxProfileRouter.activateProfile(
                    drone, engine, afterBright, catalog, gMixo, g7, cfg, List.of(), false, true);
            assertTrue(r3.ok(), r3.summary());
            assertEquals(SwitchTier.TIER_2_TOPOLOGY, r3.tierUsed());

            // Original Undo summary was preserved across ALL 3 sequential auditions!
            assertEquals(armedUndoSummary, engine.fetchSnapshots().undoSummary());

            // 4. Single Undo restores exact original packed 14-block Preset 018!
            assertTrue(engine.undo());
            Fm9GridModel restored = Fm9GridModel.fromSnapshot(engine.deviceClient().readFullRigSnapshot(), catalog);
            assertEquals(originalGrid, restored);
        }
    }

    @Test
    void preset018RealHardwareCpuBlocksQuadDiatonicPitchUpfrontWithRemovableBlockAdvice() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        // Exact empirically measured Preset 018 Shiver hardware CPU (66.10% from golden 0x01 0x37 capture!)
        sim.setSimulatedHardwareCpuPct(66.1);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            FullRigSnapshot snap = engine.deviceClient().readFullRigSnapshot();
            Fm9GridModel originalGrid = Fm9GridModel.fromSnapshot(snap, catalog);

            Fm9FxProfile shimmer = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARP_SHIMMER).orElseThrow();
            sim.clearTransmittedFrames();
            ActivationResult blocked = Fm9FxProfileRouter.activateProfile(
                    shimmer, engine, snap, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);

            assertFalse(blocked.ok(), "Quad Diatonic Delay (+18.5%) on 66.1% Preset 018 must be blocked upfront");
            assertTrue(blocked.summary().contains("78%"), "Must cite safe ceiling: " + blocked.summary());
            assertTrue(blocked.summary().contains("MultDly 1"),
                    "Must advise which heavy/bypassed block to free: " + blocked.summary());

            // Grid must remain completely untouched
            Fm9GridModel after = Fm9GridModel.fromSnapshot(engine.deviceClient().readFullRigSnapshot(), catalog);
            assertEquals(originalGrid, after);
        }
    }

    @Test
    void postApplyHardwareCpuOverloadAutomaticallyRollsBackAddedBlock() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        // Simulate a preset whose pre-check looked fine (60%), then unexpectedly spikes to 84.5% once block is added
        sim.setSimulatedHardwareCpuPct(60.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            FullRigSnapshot before = engine.deviceClient().readFullRigSnapshot();
            Fm9GridModel originalGrid = Fm9GridModel.fromSnapshot(before, catalog);

            Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
            var prop = Fm9FxProfileRouter.buildProposal(
                    halo, before, catalog, null, null, Fm9MusicalSyncConfig.defaults());
            assertTrue(prop.ok(), prop.error());

            // Simulate FM9 crossing CPU LIMIT (84.5%) immediately after adding the block
            sim.setSimulatedHardwareCpuPct(84.5);
            var report = engine.applyPlan(prop, true);
            assertFalse(report.ok(), "Post-apply >= 81% CPU must trigger automatic rollback");
            assertTrue(report.summary().contains("rolled back"), "Expected rollback notice: " + report.summary());

            // Reset sim CPU and confirm grid was restored cleanly with zero stranded blocks
            sim.setSimulatedHardwareCpuPct(60.0);
            Fm9GridModel restored = Fm9GridModel.fromSnapshot(engine.deviceClient().readFullRigSnapshot(), catalog);
            assertEquals(originalGrid, restored, "Auto-rollback must remove the overloaded block cleanly");
        }
    }

    @Test
    void performanceBankRefusesCleanlyWhenProjectedCpuExceedsCeiling() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(74.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            FullRigSnapshot snap = engine.deviceClient().readFullRigSnapshot();
            BankPreview prev = Fm9PerformanceBankBuilder.preview(BankTier.FULL, snap, catalog);
            assertFalse(prev.feasible());
            assertTrue(prev.errorMessage().contains("78%"), "Expected 78% safe limit: " + prev.errorMessage());

            sim.clearTransmittedFrames();
            BankLoadResult res = Fm9PerformanceBankBuilder.loadBank(
                    BankTier.FULL, engine, snap, catalog, null, null, Fm9MusicalSyncConfig.defaults(), false);
            assertFalse(res.ok());
        }
    }

    @Test
    void oneBasedEnumsAndSignedNumericEnumsVerifyCleanlyOnRealHardwareWireLaws() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(45.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            // Place PITCH 1 on grid, then verify 1-based enums (PITCH_TRACKMODE [1..2], PITCH_TEMPO [1..78])
            // AND signed numeric_enums (PITCH_STEP2..8 [-24..24]) verify 100% cleanly on Tier 1 without fallback!
            assertTrue(engine.deviceClient().deleteCell(2, 8, true).ok());
            assertTrue(engine.deviceClient().deleteCell(2, 7, true).ok());
            FullRigSnapshot base = engine.deviceClient().readFullRigSnapshot();

            Fm9FxProfile twin = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC).orElseThrow();
            ActivationResult rTwin = Fm9FxProfileRouter.activateProfile(
                    twin, engine, base, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rTwin.ok(), rTwin.summary());

            FullRigSnapshot afterTwin = engine.deviceClient().readFullRigSnapshot();
            RigBlockSnapshot pitchTwin = findBlock(afterTwin, "PITCH");
            assertEquals("NOTES", pitchTwin.params().get("PITCH_TRACKMODE").optionLabel());
            assertEquals(1, pitchTwin.params().get("PITCH_TRACKMODE").wire16(),
                    "PITCH_TRACKMODE (min=1..2) must store NOTES at wire16=1");

            // Flip to CHORDS (wire16=2) and back to NOTES (wire16=1)
            assertTrue(engine.rigApi().setEnum("PITCH", 1, "PITCH_TRACKMODE", "CHORDS").ok());
            assertEquals(2, findBlock(engine.deviceClient().readFullRigSnapshot(), "PITCH")
                    .params().get("PITCH_TRACKMODE").wire16());
            assertTrue(engine.rigApi().setEnum("PITCH", 1, "PITCH_TRACKMODE", "NOTES").ok());
            assertEquals(1, findBlock(engine.deviceClient().readFullRigSnapshot(), "PITCH")
                    .params().get("PITCH_TRACKMODE").wire16());

            // Switch to Space-Jam Arpeggiator on Tier 1: verifies PITCH_STEP2..8 (signed [-24..24])
            // via 0x01 0x52 normalized float AND PITCH_TEMPO = "1/16" (1-based wire16 = 8)!
            FullRigSnapshot preArp = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile arp = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SPACE_ARP).orElseThrow();
            ActivationResult rArp = Fm9FxProfileRouter.activateProfile(
                    arp, engine, preArp, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rArp.ok(), rArp.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rArp.tierUsed(),
                    "Space-Jam Arpeggiator must verify on Tier 1 without falling back to Tier 2");

            RigBlockSnapshot pitchArp = findBlock(engine.deviceClient().readFullRigSnapshot(), "PITCH");
            assertEquals("1/16", pitchArp.params().get("PITCH_TEMPO").optionLabel());
            assertEquals(8, pitchArp.params().get("PITCH_TEMPO").wire16(),
                    "PITCH_TEMPO (min=1..78) must store 1/16 at wire16=8 (option index 7 + min 1)");
            assertEquals(2.0, pitchArp.params().get("PITCH_STEP2").numericValue(), 0.01);
            assertEquals(4.0, pitchArp.params().get("PITCH_STEP3").numericValue(), 0.01);
            assertEquals(7.0, pitchArp.params().get("PITCH_STEP4").numericValue(), 0.01);
            assertEquals(9.0, pitchArp.params().get("PITCH_STEP5").numericValue(), 0.01);
        }
    }

    @Test
    void synthDroneInstallsCleanlyWhenLiveHardwareCpuIsBelowLimitEvenIfStaticEstimateIsHigh() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();
        // Reproduce exact user rig at 14:54:11: Preset 018 with Chorus replaced by shunt, Pitch 1 + Reso 1
        // already on parallel rows (static catalog sum ~82.5%!), while real FM9 0x01 0x37 live CPU is 69.0%!
        sim.setSimulatedHardwareCpuPct(55.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            assertTrue(engine.deviceClient().deleteCell(2, 7, true).ok()); // Shunt Chorus 1
            FullRigSnapshot rig0 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile twin = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC).orElseThrow();
            Fm9FxProfile halo = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO).orElseThrow();
            assertTrue(Fm9FxProfileRouter.activateProfile(
                    twin, engine, rig0, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true).ok());
            FullRigSnapshot rig1 = engine.deviceClient().readFullRigSnapshot();
            assertTrue(Fm9FxProfileRouter.activateProfile(
                    halo, engine, rig1, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true).ok());

            // Now live hardware CPU reads 69.0% (69.0% + 6.5% SYNTH = 75.5% <= 78% safe limit!),
            // even though static catalog sum is ~89% > 80%!
            sim.setSimulatedHardwareCpuPct(69.0);
            FullRigSnapshot rig2 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile synthDrone = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SYNTH_DRONE).orElseThrow();
            ParsedKeyMode eDor = Fm9MusicalMath.parseKeyAndMode("E", "Dorian");

            ActivationResult res = Fm9FxProfileRouter.activateProfile(
                    synthDrone, engine, rig2, catalog, eDor, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(res.ok(), "SYNTH 1 must install when live hardware CPU (69% + 6.5% = 75.5%) is safe: " + res.summary());
            assertEquals(SwitchTier.TIER_2_TOPOLOGY, res.tierUsed());

            FullRigSnapshot after = engine.deviceClient().readFullRigSnapshot();
            RigBlockSnapshot synth = findBlock(after, "SYNTH");
            assertFalse(synth.bypassed(), "SYNTH 1 must be engaged after activation");
            assertEquals("ENV ONLY", synth.params().get("SYNTH_TRACK1").optionLabel());
        }
    }

    @Test
    void leadAndCompingProfilesAdaptParallelDelayToSeriesAndConfigureExistingPresetBlocksCleanly() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018(); // Has COMP 1, FILTER 1, PHASER 1, CHORUS 1, DELAY 1 already in series!
        sim.setSimulatedHardwareCpuPct(55.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            // 1. Ducking Stereo Lead Delay on existing in-series DELAY 1 -> Tier 1, DELAY_KILLDRY=0, DELAY_MIX=26, THRU!
            FullRigSnapshot rig0 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile duck = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_DUCKING_LEAD_DELAY).orElseThrow();
            ActivationResult rDuck = Fm9FxProfileRouter.activateProfile(
                    duck, engine, rig0, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rDuck.ok(), rDuck.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rDuck.tierUsed());
            RigBlockSnapshot delayBlk = findBlock(engine.deviceClient().readFullRigSnapshot(), "DELAY");
            assertEquals("Ducking Delay", delayBlk.activeSubtype());
            assertEquals(0.0, delayBlk.params().get("DELAY_KILLDRY").numericValue(), 0.01,
                    "In-series DELAY 1 must automatically adapt DELAY_KILLDRY to 0 (OFF)");
            assertEquals(26.0, delayBlk.params().get("DELAY_MIX").numericValue(), 0.5,
                    "In-series DELAY 1 must automatically adapt DELAY_MIX to 26%");
            assertEquals("THRU", delayBlk.params().get("DELAY_BYPASSMODE").optionLabel());
            assertEquals("1/8 DOT", delayBlk.params().get("DELAY_TEMPO").optionLabel());

            // 2. Funk Snap Triad Comp on existing pre-amp COMP 1 -> Tier 1, Dynami-Comp Modern
            FullRigSnapshot rig1 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile snapComp = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP).orElseThrow();
            ActivationResult rComp = Fm9FxProfileRouter.activateProfile(
                    snapComp, engine, rig1, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rComp.ok(), rComp.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rComp.tierUsed());
            RigBlockSnapshot compBlk = findBlock(engine.deviceClient().readFullRigSnapshot(), "COMP");
            assertEquals("Dynami-Comp Modern", compBlk.activeSubtype());
            assertEquals(4.5, compBlk.params().get("COMP_SUSTAIN").numericValue(), 0.2);

            // 3. Solo Mid-Push & Boost (FILTER 1) is absent on packed 14-col Preset 018 -> advises clicking Shunt;
            //    after shunting bypassed ROTARY 1 (R3:C12), FILTER 1 installs cleanly with Peaking +3.0 dB boost!
            FullRigSnapshot rig2 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile boost = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SOLO_MID_BOOST).orElseThrow();
            ActivationResult rBoostFull = Fm9FxProfileRouter.activateProfile(
                    boost, engine, rig2, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertFalse(rBoostFull.ok(), "Packed 14-col row with zero shunts must refuse serial FILTER 1");
            assertTrue(rBoostFull.summary().contains("Click Shunt"), rBoostFull.summary());

            assertTrue(engine.deviceClient().replaceCellWithShunt(2, 11).ok(), "Shunt bypassed ROTARY 1");
            FullRigSnapshot rig2Shunted = engine.deviceClient().readFullRigSnapshot();
            ActivationResult rBoost = Fm9FxProfileRouter.activateProfile(
                    boost, engine, rig2Shunted, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rBoost.ok(), rBoost.summary());
            assertEquals(SwitchTier.TIER_2_TOPOLOGY, rBoost.tierUsed());
            RigBlockSnapshot fltBlk = findBlock(engine.deviceClient().readFullRigSnapshot(), "FILTER");
            assertEquals("Peaking", fltBlk.activeSubtype());
            assertEquals(3.0, fltBlk.params().get("FILTER_LEVEL").numericValue(), 0.2);

            // 3b. Script 90 Vibe (PHASER 1) & CE-2 Triad Sparkle (CHORUS 1) activate in-place on Tier 1
            FullRigSnapshot rig2b = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile vibe = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SCRIPT90_VIBE).orElseThrow();
            ActivationResult rVibe = Fm9FxProfileRouter.activateProfile(
                    vibe, engine, rig2b, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rVibe.ok(), rVibe.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rVibe.tierUsed());
            assertEquals("Script 90", findBlock(engine.deviceClient().readFullRigSnapshot(), "PHASER").activeSubtype());

            FullRigSnapshot rig2c = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile ce2 = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_CE2_TRIAD_SPARKLE).orElseThrow();
            ActivationResult rCe2 = Fm9FxProfileRouter.activateProfile(
                    ce2, engine, rig2c, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rCe2.ok(), rCe2.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rCe2.tierUsed());
            assertEquals("Japan CE-2", findBlock(engine.deviceClient().readFullRigSnapshot(), "CHORUS").activeSubtype());

            // 4. Synth Lead Tracker (Horn) installs SYNTH 1 on parallel lane in PITCH+ENV mode
            FullRigSnapshot rig3 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile horn = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_SYNTH_LEAD_TRACKER).orElseThrow();
            ActivationResult rHorn = Fm9FxProfileRouter.activateProfile(
                    horn, engine, rig3, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rHorn.ok(), rHorn.summary());
            RigBlockSnapshot synBlk = findBlock(engine.deviceClient().readFullRigSnapshot(), "SYNTH");
            assertEquals("PITCH+ENV", synBlk.params().get("SYNTH_TRACK1").optionLabel());

            // 5. Micro-Pitch Stereo Lead installs PITCH 1 on parallel lane in Dual Detune (uses PITCH_TIME1/2)
            FullRigSnapshot rig4 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile micro = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_MICROPITCH_LEAD).orElseThrow();
            ActivationResult rMicro = Fm9FxProfileRouter.activateProfile(
                    micro, engine, rig4, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(rMicro.ok(), rMicro.summary());
            RigBlockSnapshot pitchBlk = findBlock(engine.deviceClient().readFullRigSnapshot(), "PITCH");
            assertEquals("Dual Detune", pitchBlk.activeSubtype());
            assertEquals(12.0, pitchBlk.params().get("PITCH_TIME1").numericValue(), 0.5);
            assertEquals(18.0, pitchBlk.params().get("PITCH_TIME2").numericValue(), 0.5);
        }
    }

    @Test
    void multitapProfilesRunInPlaceAtZeroExtraCpuAndSyncCombBandAndBellChordsLive() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018(); // Has bypassed MULTITAP 1 already in series on Row 3!
        sim.setSimulatedHardwareCpuPct(66.1); // Even at 66.1%, in-place Multitap uses 0% extra CPU!
        ParsedKeyMode eDor = Fm9MusicalMath.parseKeyAndMode("E", "Dorian");
        ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
        Fm9MusicalSyncConfig cfg = Fm9MusicalSyncConfig.defaults();

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            // 1. Holdsworth Ducked Lead Cloud -> Tier 1 in-place on existing MULTITAP 1 (series MIX=32%, KILLDRY=OFF!)
            FullRigSnapshot rig0 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile holdsworth = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_MT_HOLDSWORTH_LEAD).orElseThrow();
            ActivationResult rHolds = Fm9FxProfileRouter.activateProfile(
                    holdsworth, engine, rig0, catalog, eDor, em7, cfg, List.of(), false, true);
            assertTrue(rHolds.ok(), rHolds.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rHolds.tierUsed());
            RigBlockSnapshot mtHolds = findBlock(engine.deviceClient().readFullRigSnapshot(), "MULTITAP");
            assertEquals("A.H. Lead Long", mtHolds.activeSubtype());
            assertEquals(32.0, mtHolds.params().get("MULTITAP_MIX").numericValue(), 0.5);
            assertEquals("OFF", mtHolds.params().get("MULTITAP_KILLDRY").optionLabel());
            assertEquals("THRU", mtHolds.params().get("MULTITAP_BYPASSMODE").optionLabel());
            assertFalse(mtHolds.bypassed());

            // 2. Chord-Tuned Comb Echoes -> Tier 1 in-place + tunes COMBTIME1..4 to Em7 (E2, G2, B2, D3 -> 12.1, 10.2, 8.1, 6.8 ms)
            FullRigSnapshot rig1 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile comb = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_MT_CHORD_COMB).orElseThrow();
            ActivationResult rComb = Fm9FxProfileRouter.activateProfile(
                    comb, engine, rig1, catalog, eDor, em7, cfg, List.of(), false, true);
            assertTrue(rComb.ok(), rComb.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, rComb.tierUsed());
            RigBlockSnapshot mtComb = findBlock(engine.deviceClient().readFullRigSnapshot(), "MULTITAP");
            assertEquals("Comb Filter Delay", mtComb.activeSubtype());
            assertEquals(12.13, mtComb.params().get("MULTITAP_COMBTIME1").numericValue(), 0.15, "Tap 1 = E2 (82.4 Hz -> 12.13 ms)");
            assertEquals(10.20, mtComb.params().get("MULTITAP_COMBTIME2").numericValue(), 0.15, "Tap 2 = G2 (98.0 Hz -> 10.20 ms)");
            assertEquals(8.10, mtComb.params().get("MULTITAP_COMBTIME3").numericValue(), 0.15, "Tap 3 = B2 (123.5 Hz -> 8.10 ms)");
            assertEquals(6.81, mtComb.params().get("MULTITAP_COMBTIME4").numericValue(), 0.15, "Tap 4 = D3 (146.8 Hz -> 6.81 ms)");

            // 3. Chord-Singing Filter Echoes -> tunes FREQ1..4 to Em7 vocal formant freqs (E4, G4, B4, D5)
            FullRigSnapshot rig2 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile bands = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_MT_CHORD_BANDS).orElseThrow();
            ActivationResult rBands = Fm9FxProfileRouter.activateProfile(
                    bands, engine, rig2, catalog, eDor, em7, cfg, List.of(), false, true);
            assertTrue(rBands.ok(), rBands.summary());
            RigBlockSnapshot mtBands = findBlock(engine.deviceClient().readFullRigSnapshot(), "MULTITAP");
            assertEquals("Quad Tap Band Delay", mtBands.activeSubtype());
            assertEquals(329.6, mtBands.params().get("MULTITAP_FREQ1").numericValue(), 4.0, "Tap 1 = E4");
            assertEquals(392.0, mtBands.params().get("MULTITAP_FREQ2").numericValue(), 5.0, "Tap 2 = G4");
            assertEquals(493.9, mtBands.params().get("MULTITAP_FREQ3").numericValue(), 6.0, "Tap 3 = B4");
            assertEquals(587.3, mtBands.params().get("MULTITAP_FREQ4").numericValue(), 8.0, "Tap 4 = D5");

            // 4. Glassy In-Key Bell Echoes -> tunes RINGFREQ1..4 to consonant E3, B3, E4, G4 bells
            FullRigSnapshot rig3 = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile bells = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_MT_INKEY_BELLS).orElseThrow();
            ActivationResult rBells = Fm9FxProfileRouter.activateProfile(
                    bells, engine, rig3, catalog, eDor, em7, cfg, List.of(), false, true);
            assertTrue(rBells.ok(), rBells.summary());
            RigBlockSnapshot mtBells = findBlock(engine.deviceClient().readFullRigSnapshot(), "MULTITAP");
            assertEquals("Pealing Bells", mtBells.activeSubtype());
            assertEquals(164.8, mtBells.params().get("MULTITAP_RINGFREQ1").numericValue(), 2.0, "Bell 1 = E3");
            assertEquals(246.9, mtBells.params().get("MULTITAP_RINGFREQ2").numericValue(), 2.0, "Bell 2 = B3");
            assertEquals(329.6, mtBells.params().get("MULTITAP_RINGFREQ3").numericValue(), 2.0, "Bell 3 = E4");
            assertEquals(392.0, mtBells.params().get("MULTITAP_RINGFREQ4").numericValue(), 2.0, "Bell 4 = G4");
        }
    }

    @Test
    void wave1ProfilesInstallAndBakeLiveChordFrequenciesCleanly() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(50.0);
        ParsedKeyMode dDor = Fm9MusicalMath.parseKeyAndMode("D", "Dorian");
        ActiveChord dm9 = ActiveChord.of(2, "Dm9", ChordQualityKind.MIN9, "", null, null, 0, 0, 4.0);
        Fm9MusicalSyncConfig cfg = Fm9MusicalSyncConfig.defaults();

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            // 1. Rich Jazz / Sus Resonator (MANUAL) -> Dm9 (D3, F3, C4, E4 with 2x neg-fdbk!)
            Fm9FxProfile richReso = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_RICH_MANUAL).orElseThrow();
            ActivationResult r1 = Fm9FxProfileRouter.activateProfile(
                    richReso, engine, engine.deviceClient().readFullRigSnapshot(), catalog, dDor, dm9, cfg, List.of(), false, true);
            assertTrue(r1.ok(), r1.summary());
            RigBlockSnapshot reso = findBlock(engine.deviceClient().readFullRigSnapshot(), "RESONATOR");
            assertEquals("MANUAL", reso.activeSubtype());
            assertEquals(293.7, reso.params().get("RESONATOR_FREQ1").numericValue(), 4.0, "Dm9 Root D3 (2x)");
            assertEquals(349.2, reso.params().get("RESONATOR_FREQ2").numericValue(), 4.5, "Dm9 b3 F3 (2x)");
            assertEquals(523.3, reso.params().get("RESONATOR_FREQ3").numericValue(), 6.0, "Dm9 b7 C4 (2x)");
            assertEquals(659.3, reso.params().get("RESONATOR_FREQ4").numericValue(), 8.0, "Dm9 9th E4 (2x)");

            // 2. Tonic Comb Mini-Resonator (1.5% CPU FILTER Feedback Comb)
            Fm9FxProfile combMini = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_FILTER_COMB_MINI).orElseThrow();
            ActivationResult r2 = Fm9FxProfileRouter.activateProfile(
                    combMini, engine, engine.deviceClient().readFullRigSnapshot(), catalog, dDor, dm9, cfg, List.of(), false, true);
            assertTrue(r2.ok(), r2.summary());
            RigBlockSnapshot flt = findBlock(engine.deviceClient().readFullRigSnapshot(), "FILTER");
            assertEquals("Feedback Comb", flt.activeSubtype());
            assertEquals(6.81, flt.params().get("FILTER_COMBTIME").numericValue(), 0.2, "D3 (146.8 Hz) -> 6.81 ms");

            // 3. In-Key Harmonic Ring Mod & SSB Upper Bell Shifter (2% CPU)
            Fm9FxProfile ringHarm = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RINGMOD_HARMONIC).orElseThrow();
            ActivationResult r3 = Fm9FxProfileRouter.activateProfile(
                    ringHarm, engine, engine.deviceClient().readFullRigSnapshot(), catalog, dDor, dm9, cfg, List.of(), false, true);
            assertTrue(r3.ok(), r3.summary());
            RigBlockSnapshot rm = findBlock(engine.deviceClient().readFullRigSnapshot(), "RINGMOD");
            assertEquals("CLASSIC", rm.activeSubtype());
            assertEquals(293.7, rm.params().get("RINGMOD_COARSE").numericValue(), 3.0, "Dm9 root D4 in Mid register");

            Fm9FxProfile ssb = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RINGMOD_SSB_BELLS).orElseThrow();
            ActivationResult r4 = Fm9FxProfileRouter.activateProfile(
                    ssb, engine, engine.deviceClient().readFullRigSnapshot(), catalog, dDor, dm9, cfg, List.of(), false, true);
            assertTrue(r4.ok(), r4.summary());
            assertEquals(SwitchTier.TIER_1_DELTA, r4.tierUsed());
            assertEquals("SSB UPPER", findBlock(engine.deviceClient().readFullRigSnapshot(), "RINGMOD").activeSubtype());

            // 4. Chord Clarity & De-Mud PEQ (2% CPU: Band 1 = -3.5 dB @ D4 mud, Bands 2-5 = upper harmonic chime!)
            Fm9FxProfile peqHarm = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_PEQ_CHORD_SCULPTOR).orElseThrow();
            ActivationResult r5 = Fm9FxProfileRouter.activateProfile(
                    peqHarm, engine, engine.deviceClient().readFullRigSnapshot(), catalog, dDor, dm9, cfg, List.of(), false, true);
            assertTrue(r5.ok(), r5.summary());
            RigBlockSnapshot peq = findBlock(engine.deviceClient().readFullRigSnapshot(), "PEQ");
            assertEquals("Peaking", peq.params().get("PEQ_TYPE1").optionLabel());
            assertEquals(-3.5, peq.params().get("PEQ_GAIN1").numericValue(), 0.2, "Band 1 live mud carve");
            assertEquals(4.5, peq.params().get("PEQ_Q2").numericValue(), 0.2);
            assertEquals(293.7, peq.params().get("PEQ_FREQ1").numericValue(), 4.0, "Band 1 mud carve on D4");
            assertEquals(587.3, peq.params().get("PEQ_FREQ2").numericValue(), 8.0, "Band 2 upper chime on D5");
            assertEquals(698.5, peq.params().get("PEQ_FREQ3").numericValue(), 9.0, "Band 3 upper chime on F5");
        }
    }

    @Test
    void m4_tierZeroActivationArmsUndoWhenUnarmedAndUndoRevertsSwitch() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(45.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            assertTrue(engine.deviceClient().deleteCell(2, 8, true).ok());
            assertTrue(engine.deviceClient().deleteCell(2, 7, true).ok());
            FullRigSnapshot base = engine.deviceClient().readFullRigSnapshot();
            BankLoadResult loaded = Fm9PerformanceBankBuilder.loadBank(
                    BankTier.LITE, engine, base, catalog, null, null, Fm9MusicalSyncConfig.defaults(), false);
            assertTrue(loaded.ok(), loaded.summary());

            // Simulate a fresh session where channels A-D are already staged on FM9 flash, so Undo is unarmed!
            // Clear Undo by simulating preset reload via fresh engine on the same sim state
        }
        try (NativeFm9ToneEngine freshEngine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            assertFalse(freshEngine.fetchSnapshots().undoAvailable(), "Fresh engine starts with Undo unarmed");
            FullRigSnapshot staged = freshEngine.deviceClient().readFullRigSnapshot();
            assertEquals("A", findBlock(staged, "PITCH").channelLetter());
            assertTrue(findBlock(staged, "PITCH").bypassed());

            Fm9FxProfile shimmer = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARP_SHIMMER).orElseThrow();
            ActivationResult res = Fm9FxProfileRouter.activateProfile(
                    shimmer, freshEngine, staged, catalog, null, null, Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(res.ok(), res.summary());
            assertEquals(SwitchTier.TIER_0_INSTANT, res.tierUsed());
            assertTrue(freshEngine.fetchSnapshots().undoAvailable(), "M4: Tier 0 must arm Undo when unarmed");

            assertTrue(freshEngine.undo(), "M4: Undo must revert Tier 0 channel & bypass switch");
            RigBlockSnapshot reverted = findBlock(freshEngine.deviceClient().readFullRigSnapshot(), "PITCH");
            assertEquals("A", reverted.channelLetter());
            assertTrue(reverted.bypassed());
        }
    }

    @Test
    void m5_standardPeqCaptureKeepsFreqsNoneBindingProfileDoesNotFalseMatchAndLiveSyncWinsDelta() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            var client = engine.deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("PEQ", 1, "post").ok());
            assertTrue(client.setParam("PEQ", 1, "PEQ_Q2", 0.8).ok());
            assertTrue(client.setParam("PEQ", 1, "PEQ_FREQ1", 125.0).ok());
            assertTrue(client.setParam("PEQ", 1, "PEQ_FREQ2", 650.0).ok());

            FullRigSnapshot stdSnap = client.readFullRigSnapshot();
            RigBlockSnapshot stdPeq = findBlock(stdSnap, "PEQ");
            Fm9FxProfile capturedStd = Fm9FxProfileCapture.captureFromLiveBlock(
                    stdPeq, Fm9GridModel.fromSnapshot(stdSnap, catalog), catalog, "My Tone EQ", "");
            assertFalse(capturedStd.syncBinding().hasAnyBinding(), "Standard low-Q PEQ must have NONE binding");
            assertTrue(capturedStd.staticParams().containsKey("PEQ_FREQ1"),
                    "M5: Standard PEQ capture must preserve PEQ_FREQ1");
            assertEquals(125.0, capturedStd.staticParams().get("PEQ_FREQ1"), 1.5);

            // Different static PEQ_FREQ1 on a NONE-binding profile must NOT Tier-0 fingerprint-match!
            Fm9FxProfile otherEq = capturedStd.withUpdatedParam("PEQ_FREQ1", 320.0, null);
            assertEquals(SwitchTier.TIER_1_DELTA,
                    Fm9FxProfileRouter.resolveTier(otherEq, stdSnap, catalog).tier(),
                    "M5: NONE-binding PEQ profile with different PEQ_FREQ1 must not Tier-0 match");

            // Harmonic-bank PEQ capture MUST strip PEQ_FREQ1..5
            for (int i = 1; i <= 5; i++) {
                assertTrue(client.setEnum("PEQ", 1, "PEQ_TYPE" + i, "Peaking").ok());
                assertTrue(client.setParam("PEQ", 1, "PEQ_Q" + i, 5.0).ok());
            }
            FullRigSnapshot harmSnap = client.readFullRigSnapshot();
            Fm9FxProfile capturedHarm = Fm9FxProfileCapture.captureFromLiveBlock(
                    findBlock(harmSnap, "PEQ"), Fm9GridModel.fromSnapshot(harmSnap, catalog), catalog, "My Harm PEQ", "");
            assertTrue(capturedHarm.syncBinding().hasAnyBinding());
            assertFalse(capturedHarm.staticParams().containsKey("PEQ_FREQ1"),
                    "M5: Harmonic-bank PEQ capture must strip driven PEQ_FREQ1");

            // Live sync must win in computeDeltaOps even if a profile contains a stale static value for a driven param
            Fm9FxProfile haloWithStaleChord = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_RESONATOR_HALO)
                    .orElseThrow().withUpdatedParam("RESONATOR_CHORD", null, "MAJOR");
            assertTrue(client.addBlock("RESONATOR", 1, "post").ok());
            FullRigSnapshot withReso = client.readFullRigSnapshot();
            ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
            ActivationResult r = Fm9FxProfileRouter.activateProfile(
                    haloWithStaleChord, engine, withReso, catalog,
                    Fm9MusicalMath.parseKeyAndMode("E", "Dorian"), em7, Fm9MusicalSyncConfig.defaults(),
                    List.of(), false, true);
            assertTrue(r.ok(), r.summary());
            assertEquals("MINOR 7", findBlock(client.readFullRigSnapshot(), "RESONATOR")
                    .params().get("RESONATOR_CHORD").optionLabel(),
                    "M5: Live sync must beat stale static RESONATOR_CHORD during Tier 1 delta");
        }
    }

    @Test
    void l3_undoRestoreFallsBackToRawSigned0x09WhenFirst0x52DropsNegativePitchStep() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        AtomicBoolean dropFirstStep2Continuous = new AtomicBoolean(false);
        int pitchStep2Pid = catalog.block("PITCH").orElseThrow().findParam("PITCH_STEP2").orElseThrow().pid();

        Fm9MidiTransport flaky = new Fm9MidiTransport() {
            @Override public boolean isConnected() { return sim.isConnected(); }
            @Override public String portDescription() { return sim.portDescription(); }
            @Override public void send(byte[] sysexFrame) {
                if (dropFirstStep2Continuous.get()
                        && Fm9SysexProtocol.subFunctionByte(sysexFrame) == Fm9SysexProtocol.SUB_SET_CONT
                        && sysexFrame.length >= 12) {
                    int eid = Fm9SysexProtocol.unpack14(sysexFrame[8], sysexFrame[9]);
                    int pid = Fm9SysexProtocol.unpack14(sysexFrame[10], sysexFrame[11]);
                    if (eid == 110 && pid == pitchStep2Pid && dropFirstStep2Continuous.compareAndSet(true, false)) {
                        return; // Drop initial 0x52 during Undo restore to force 0x09 fallback!
                    }
                }
                sim.send(sysexFrame);
            }
            @Override public List<byte[]> transact(byte[] req, java.util.function.Predicate<byte[]> stop, long t, long q) {
                return sim.transact(req, stop, t, q);
            }
            @Override public long postWriteSettleMillis() { return 0L; }
            @Override public long topologyCellPaceMillis() { return 0L; }
            @Override public long postTopologySettleMillis() { return 0L; }
            @Override public void close() { sim.close(); }
        };

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(flaky, catalog, null, null)) {
            var client = engine.deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Arpeggiator").ok());
            assertTrue(client.setParam("PITCH", 1, "PITCH_STEP2", -12.0).ok());

            assertTrue(client.armPreApplyUndoSnapshot("Before step change").isPresent());
            assertTrue(client.setParam("PITCH", 1, "PITCH_STEP2", 7.0).ok());

            dropFirstStep2Continuous.set(true);
            assertTrue(client.undo(), "L3: Undo restore with 0x09 fallback on negative PITCH_STEP2 must succeed");
            assertEquals(-12.0, findBlock(client.readFullRigSnapshot(), "PITCH")
                    .params().get("PITCH_STEP2").numericValue(), 0.01,
                    "L3: 0x09 fallback must restore raw signed display value -12, not shifted wire ordinal +12");
        }
    }

    @Test
    void l7_planValidatorBlocksQuadPitchAddAtSubtypeAware78PctCeiling() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        // Live CPU 62.0%: static PITCH weight (+14% -> 76% <= 80%) passes old validator,
        // but Quad Diatonic Delay (+18.5% -> 80.5% > 78%) must be blocked!
        sim.setSimulatedHardwareCpuPct(62.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            FullRigSnapshot rig = engine.deviceClient().readFullRigSnapshot();
            var spec = Fm9PlanCodec.parse("""
                    {
                      "summary": "Add Quad Diatonic Delay",
                      "actions": [
                        {"kind": "insert_block", "block": "PITCH", "instance": 1, "after": "CAB 1"},
                        {"kind": "set_type", "block": "PITCH", "instance": 1, "type_name": "Quad Diatonic Delay"}
                      ]
                    }
                    """);
            var validated = Fm9PlanValidator.validate(spec, rig, catalog);
            assertFalse(validated.ok(),
                    "L7: Validator must block Quad Diatonic Delay at 62% + 18.5% = 80.5% > 78% ceiling");
        }
    }

    @Test
    void s4_failedShuntWithNoFreeVolpanRestoresOriginalBlockAndCables() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setStrictFm9SingleShunt(true);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            var client = engine.deviceClient();
            // Occupy all 4 VOLPAN instances on row 1 so no fallback bridge is available (Preset 017 already has shunts!)
            assertTrue(client.placeBlockAt("VOLPAN", 1, 0, 1).ok());
            assertTrue(client.placeBlockAt("VOLPAN", 2, 0, 2).ok());
            assertTrue(client.placeBlockAt("VOLPAN", 3, 0, 3).ok());
            assertTrue(client.placeBlockAt("VOLPAN", 4, 0, 4).ok());

            FullRigSnapshot before = client.readFullRigSnapshot();
            RigBlockSnapshot chorus = findBlock(before, "CHORUS");
            int row = chorus.gridRow();
            int col = chorus.gridCol();

            var res = client.replaceCellWithShunt(row, col);
            assertFalse(res.ok(), "Shunt must fail when hardware shunt slot and all 4 VOLPANs are used");

            Fm9GridModel after = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            assertEquals(chorus.effectId(), after.cellAt(row, col).effectId(),
                    "S4: Failed shunt must restore original CHORUS 1 instead of leaving a cut gap");
            assertFalse(after.incomingNeighbors(row, col).isEmpty(), "S4: Incoming cable must remain intact");
            assertFalse(after.outgoingNeighbors(row, col).isEmpty(), "S4: Outgoing cable must remain intact");
        }
    }

    @Test
    void s6_singleReadbackMismatchAfterAddingBlockDoesNotTriggerFalseCpuLimitRollback() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(55.0);
        // Drop writes to FILTER_GAIN (pid 3) so that single param fails readback while 0x1F still answers!
        int filterGainPid = catalog.block("FILTER").orElseThrow().findParam("FILTER_GAIN").orElseThrow().pid();
        int filterEid = catalog.block("FILTER").orElseThrow().effectIdForInstance(1).orElseThrow();
        Fm9MidiTransport dropOneParam = new Fm9MidiTransport() {
            @Override public boolean isConnected() { return sim.isConnected(); }
            @Override public String portDescription() { return sim.portDescription(); }
            @Override public void send(byte[] f) {
                if ((Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_SET_CONT
                        || Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_SET_DISCRETE)
                        && f.length >= 12
                        && Fm9SysexProtocol.unpack14(f[8], f[9]) == filterEid
                        && Fm9SysexProtocol.unpack14(f[10], f[11]) == filterGainPid) {
                    return; // Simulate 1 parameter failing readback verification (NOT a 0x1F stall / CPU LIMIT!)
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

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(dropOneParam, catalog, null, null)) {
            FullRigSnapshot rig = engine.deviceClient().readFullRigSnapshot();
            var spec = Fm9PlanCodec.parse("""
                    {
                      "summary": "Add Filter with 1 param",
                      "actions": [
                        {"kind": "insert_block", "block": "FILTER", "instance": 1, "after": "CAB 1"},
                        {"kind": "set_param", "block": "FILTER", "instance": 1, "param": "FILTER_GAIN", "value": 4.0}
                      ]
                    }
                    """);
            var val = Fm9PlanValidator.validate(spec, rig, catalog);
            assertTrue(val.ok(), String.join("; ", val.blockingErrors()));
            var prop = new com.studio.fm9.Fm9Models.Fm9PlanProposal(
                    true, "Add Filter", "h1", false, rig.presetNumber(), val.actions(),
                    val.inheritedBlocks(), "[]", "", val.targetGrid(), val.gridDiff(), val.estimatedCpuPct(),
                    com.studio.fm9.Fm9Models.Fm9PlanBaseline.capture(rig, catalog, java.util.Set.of(filterEid)));

            var rep = engine.applyPlan(prop, false);
            assertFalse(rep.ok());
            assertFalse(rep.summary().contains("CPU LIMIT") || rep.summary().contains("rolled back"),
                    "S6: Single param mismatch with healthy 55% CPU & valid 0x1F dump must NOT roll back as CPU LIMIT: " + rep.summary());
            assertTrue(Fm9GridModel.fromSnapshot(engine.deviceClient().readFullRigSnapshot(), catalog)
                    .findEffectId(filterEid).isPresent(), "S6: Added FILTER 1 must remain on grid");
        }
    }

    @Test
    void s8_userCapturedCabProfileAppliesCapturedSettingsInsteadOfHeadphoneVoicer() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            var client = engine.deviceClient();
            assertTrue(client.setParam("CAB", 1, "CABINET_HICUT", 4200.0).ok());
            assertTrue(client.setParam("CAB", 1, "CABINET_ROOMMIX", 5.0).ok());

            FullRigSnapshot capSnap = client.readFullRigSnapshot();
            Fm9FxProfile capturedCab = Fm9FxProfileCapture.captureFromLiveBlock(
                    findBlock(capSnap, "CAB"), Fm9GridModel.fromSnapshot(capSnap, catalog), catalog, "Dark Warm Cab", "");
            assertEquals(PlacementStrategy.IN_PLACE_ONLY, capturedCab.placement());

            // Change CAB to bright values, then activate our captured user CAB profile
            assertTrue(client.setParam("CAB", 1, "CABINET_HICUT", 10000.0).ok());
            assertTrue(client.setParam("CAB", 1, "CABINET_ROOMMIX", 25.0).ok());

            ActivationResult res = Fm9FxProfileRouter.activateProfile(
                    capturedCab, engine, client.readFullRigSnapshot(), catalog, null, null,
                    Fm9MusicalSyncConfig.defaults(), List.of(), false, true);
            assertTrue(res.ok(), res.summary());

            RigBlockSnapshot after = findBlock(client.readFullRigSnapshot(), "CAB");
            assertEquals(4200.0, after.params().get("CABINET_HICUT").numericValue(), 60.0,
                    "S8: Captured user CAB profile must apply 4200 Hz, NOT Headphone Voicer's 6500 Hz");
            assertEquals(5.0, after.params().get("CABINET_ROOMMIX").numericValue(), 0.5,
                    "S8: Captured user CAB profile must apply 5% Room, NOT Headphone Voicer's 16%");
        }
    }

    @Test
    void s9_saveLiveBlockTwiceWithSameNameCreatesUniqueProfilesWithoutOverwriting(@TempDir Path tempDir) throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        var bus = new com.studio.events.StudioEventBus(javax.swing.SwingUtilities::invokeLater);
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             var tempo = new com.studio.fm9.Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
             var sync = new com.studio.fm9.sync.Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L)) {
            Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir);
            try (var controller = new com.studio.fm9.ui.Fm9WorkbenchController(
                    engine, tempo, sync, store, () -> "", null, null, bus)) {
                controller.refreshNowAsync();
                controller.awaitWorkerIdleForTest();
                int delayEid = catalog.block("DELAY").orElseThrow().effectIdForInstance(1).orElseThrow();
                var coord = controller.liveGrid().findEffectId(delayEid).orElseThrow();

                Fm9FxProfile[] saved = new Fm9FxProfile[2];
                javax.swing.SwingUtilities.invokeAndWait(() -> {
                    controller.setSelectedCoord(coord);
                    saved[0] = controller.captureSelectedBlockAsProfile("My Delay", "first").orElseThrow();
                    saved[1] = controller.captureSelectedBlockAsProfile("My Delay", "second").orElseThrow();
                });
                assertFalse(saved[0].id().equals(saved[1].id()),
                        "S9: Saving twice with same name must generate a unique slug instead of overwriting");
                assertEquals(2, store.listUserProfiles().size(), "S9: Both user profiles must exist on disk");
            }
        } finally {
            bus.close();
        }
    }

    @Test
    void s11_stageOnlyPerformanceBankPopulatesChannelsADWhenConfirmed() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(45.0);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null)) {
            assertTrue(engine.deviceClient().deleteCell(2, 8, true).ok());
            assertTrue(engine.deviceClient().deleteCell(2, 7, true).ok());
            FullRigSnapshot base = engine.deviceClient().readFullRigSnapshot();

            BankLoadResult staged = Fm9PerformanceBankBuilder.loadBank(
                    BankTier.LITE, engine, base, catalog,
                    Fm9MusicalMath.parseKeyAndMode("E", "Dorian"), null, Fm9MusicalSyncConfig.defaults(), true);
            assertTrue(staged.ok(), staged.summary());
            assertTrue(staged.stagedProposal() != null && staged.stagedProposal().ok());

            // Confirming the staged proposal must populate PITCH Ch A..D (not just place empty blocks!)
            var rep = engine.applyPlan(staged.stagedProposal(), true);
            assertTrue(rep.ok(), rep.summary() + " " + rep.details());

            FullRigSnapshot post = engine.deviceClient().readFullRigSnapshot();
            Fm9FxProfile shimmer = Fm9BuiltinFxProfiles.findById(Fm9BuiltinFxProfiles.ID_HARP_SHIMMER).orElseThrow();
            assertEquals("B", Fm9FxProfileRouter.resolveTier(shimmer, post, catalog).matchedChannel(),
                    "S11: Stage-Diff bank confirmation must populate PITCH Ch B (Harp Shimmer)");
        }
    }

    private static RigBlockSnapshot findBlock(FullRigSnapshot snap, String family) {
        return snap.blocks().stream()
                .filter(b -> family.equals(b.family()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing block " + family));
    }
}
