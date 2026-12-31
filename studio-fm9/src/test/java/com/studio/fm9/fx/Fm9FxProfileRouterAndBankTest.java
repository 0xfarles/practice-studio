package com.studio.fm9.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9FxProfileRouter.ActivationResult;
import com.studio.fm9.fx.Fm9FxProfileRouter.SwitchTier;
import com.studio.fm9.fx.Fm9FxProfileRouter.TierMatch;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankLoadResult;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankPreview;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankTier;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sync.Fm9MusicalMath;
import com.studio.fm9.sync.Fm9MusicalMath.ParsedKeyMode;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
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

    private static RigBlockSnapshot findBlock(FullRigSnapshot snap, String family) {
        return snap.blocks().stream()
                .filter(b -> family.equals(b.family()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing block " + family));
    }
}
