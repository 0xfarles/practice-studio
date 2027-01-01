package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridLayoutSolver;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ParallelBranchSpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * The parallel wet-only guard: a time/mod block that runs alongside the dry signal is set to 100% wet
 * so the dry signal is not doubled. It must never take the dry signal away, never touch a block the
 * plan did not place, and never mistake a second amp lane for a "dry path".
 */
class Fm9ParallelWetGuardTest {

    private static final String GUARD = "Auto-injected";

    private final Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

    private FullRigSnapshot preset017() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            return client.readFullRigSnapshot();
        }
    }

    /** Preset 017 plus Reverb 2 on its own shunted FM9-Edit parallel row from Cab 1 to Output 1, dialled in by hand. */
    private FullRigSnapshot rigWithParallelReverb2(double mixPct, double levelDb, String bypassMode) {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            Fm9GridModel live = Fm9GridModel.fromSnapshot(client.readFullRigSnapshot(), catalog);
            Fm9GridModel.Builder tb = live.toBuilder();
            tb.setShunt(1, 6).connect(2, 5, 1, 6);
            tb.setBlock(1, 7, 67, "Rev 2").connect(1, 6, 1, 7);
            for (int c = 8; c <= 12; c++) {
                tb.setShunt(1, c).connect(1, c - 1, 1, c);
            }
            tb.connect(1, 12, 2, 13);
            assertTrue(client.applyTargetGrid(tb.build()).ok());
            assertTrue(client.setParam("REVERB", 2, "REVERB_MIX", mixPct).ok());
            assertTrue(client.setParam("REVERB", 2, "REVERB_LEVEL", levelDb).ok());
            assertTrue(client.setEnum("REVERB", 2, "REVERB_BYPASSMODE", bypassMode).ok());
            FullRigSnapshot rig = client.readFullRigSnapshot();
            assertTrue(Fm9GridModel.fromSnapshot(rig, catalog).findEffectId(67).orElseThrow().row() != 2);
            return rig;
        }
    }

    private ValidatedPlan validate(FullRigSnapshot rig, String... actionJson) throws Exception {
        String json = "{\"summary\":\"t\",\"actions\":[" + String.join(",", actionJson) + "]}";
        return Fm9PlanValidator.validate(Fm9PlanCodec.parse(json), rig, catalog);
    }

    private static List<Fm9Action> guardActions(ValidatedPlan plan) {
        return plan.actions().stream().filter(a -> a.reason().startsWith(GUARD)).toList();
    }

    private static boolean guards(ValidatedPlan plan, String block, int instance, String param) {
        return guardActions(plan).stream().anyMatch(
                a -> a.block().equals(block) && a.instance() == instance && a.param().equals(param));
    }

    private static Set<String> guardedBlocks(ValidatedPlan plan) {
        return guardActions(plan).stream()
                .map(a -> a.block() + " " + a.instance())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static List<String> allWarnings(ValidatedPlan plan) {
        return plan.actions().stream().flatMap(a -> a.validationWarnings().stream()).toList();
    }

    /** The blocks the guard makes wet-only, as effect IDs, for the dry-path check. */
    private Set<Integer> wetOnlyEffectIds(ValidatedPlan plan) {
        Set<Integer> out = new LinkedHashSet<>();
        for (Fm9Action a : guardActions(plan)) {
            out.add(catalog.resolveEffectId(a.block(), a.instance()).orElseThrow());
        }
        return out;
    }

    private void assertDrySignalStillReachesTheOutput(ValidatedPlan plan) {
        assertTrue(Fm9TopologyValidator.hasDryPath(plan.targetGrid(), catalog, wetOnlyEffectIds(plan)),
                "the guard made " + guardedBlocks(plan) + " wet-only and left no dry path to the output");
    }

    // ------------------------------------------------------------------
    // What the guard does
    // ------------------------------------------------------------------

    @Test
    void aBlockPlacedOnAWetBranchIsMadeWetOnlyAndTheMainRowIsLeftAlone() throws Exception {
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"add_parallel_branch","split_from":"CAB 1","merge_into":"OUTPUT 1",
                 "blocks":["PLEX 1"],"wet_only":true}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of("PLEX 1"), guardedBlocks(plan));
        assertTrue(guards(plan, "PLEX", 1, "PLEX_MIX"));
        assertTrue(guards(plan, "PLEX", 1, "PLEX_BYPASSMODE"));
        assertTrue(guards(plan, "PLEX", 1, "PLEX_LEVEL"));
        assertDrySignalStillReachesTheOutput(plan);
    }

    @Test
    void anExplicitMixBelowFullWetOnAWetBranchIsStillABlockingError() throws Exception {
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"add_parallel_branch","split_from":"CAB 1","merge_into":"OUTPUT 1",
                 "blocks":["PLEX 1"],"wet_only":true}""", """
                {"kind":"set_param","block":"PLEX","instance":1,"param":"PLEX_MIX","value":25}""", """
                {"kind":"set_enum","block":"PLEX","instance":1,"param":"PLEX_BYPASSMODE","option":"THRU"}""");

        assertFalse(plan.ok());
        String errors = String.join(" ", plan.blockingErrors());
        assertTrue(errors.contains("+6 dB dry doubling"), errors);
        assertTrue(errors.contains("THRU"), errors);
    }

    // ------------------------------------------------------------------
    // It never takes the dry signal away
    // ------------------------------------------------------------------

    @Test
    void theLaneDeclaredDryStaysDryBehindADualAmpStage() throws Exception {
        // [Amp1 Cab1 | Amp2 Cab2] feeds [Delay 1 (dry lane) | Reverb 1]. Every lane of the first stage is
        // cabled to every lane of the second, which used to make both Delay 1 and Reverb 1 look "parallel wet".
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"set_topology","stages":[
                  {"lanes":[["COMP 1","DRIVE 1"]]},
                  {"lanes":[["AMP 1","CAB 1"],["AMP 2","CAB 2"]]},
                  {"lanes":[{"blocks":["DELAY 1"],"wet_only":false},["REVERB 1"]]}
                ]}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of("REVERB 1"), guardedBlocks(plan), "only the wet lane is made wet-only");
        assertDrySignalStillReachesTheOutput(plan);
    }

    @Test
    void whenNoLaneIsDeclaredDryOneLaneStillCarriesTheDrySignal() throws Exception {
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"set_topology","stages":[
                  {"lanes":[["AMP 1","CAB 1"]]},
                  {"lanes":[{"blocks":["DELAY 1"],"wet_only":true},{"blocks":["REVERB 1"],"wet_only":true}]}
                ]}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(1, guardedBlocks(plan).size(), "one lane wet-only, the other keeps the guitar: " + guardedBlocks(plan));
        assertDrySignalStillReachesTheOutput(plan);
        assertTrue(allWarnings(plan).stream().anyMatch(w -> w.contains("dry")), String.valueOf(allWarnings(plan)));
    }

    @Test
    void anUnflaggedLaneIsTheDryOneWhenTheOtherIsExplicitlyWet() throws Exception {
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"set_topology","stages":[
                  {"lanes":[["AMP 1","CAB 1"]]},
                  {"lanes":[{"blocks":["REVERB 1"],"wet_only":true},["DELAY 1"]]}
                ]}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of("REVERB 1"), guardedBlocks(plan));
        assertDrySignalStillReachesTheOutput(plan);
    }

    @Test
    void twoWetBranchesAroundTheMainRowAreBothWetOnly() throws Exception {
        // Give Preset 017 headroom below the 78% safe add ceiling so both parallel branches (+11%) fit cleanly
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.setSimulatedHardwareCpuPct(55.0);
        FullRigSnapshot rig;
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            rig = client.readFullRigSnapshot();
        }
        ValidatedPlan plan = validate(rig, """
                {"kind":"add_parallel_branch","split_from":"PLEX 1","merge_into":"OUTPUT 1",
                 "blocks":["REVERB 2"],"wet_only":true}""", """
                {"kind":"add_parallel_branch","split_from":"PLEX 1","merge_into":"OUTPUT 1",
                 "blocks":["DELAY 2"],"wet_only":true}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of("REVERB 2", "DELAY 2"), guardedBlocks(plan));
        assertDrySignalStillReachesTheOutput(plan);
    }

    // ------------------------------------------------------------------
    // A second amp lane is not a dry path
    // ------------------------------------------------------------------

    @Test
    void aDelayInFrontOfAnAmpOnItsOwnLaneKeepsItsMix() throws Exception {
        // Dual amp: [Drive 1, Amp 1 | Delay 1, Amp 2]. Forcing Delay 1 to 100% wet would feed Amp 2 echoes only.
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"set_topology","stages":[
                  {"lanes":[["DRIVE 1","AMP 1"],["DELAY 1","AMP 2"]]},
                  {"lanes":[["CAB 1"]]}
                ]}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(plan));
    }

    @Test
    void anEffectBehindTheSecondAmpOnItsLaneKeepsItsMixToo() throws Exception {
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"set_topology","stages":[
                  {"lanes":[["AMP 1","CAB 1"],["AMP 2","CAB 2","REVERB 1"]]},
                  {"lanes":[["DELAY 1"]]}
                ]}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(plan));
    }

    // ------------------------------------------------------------------
    // It never rewrites blocks the plan did not place
    // ------------------------------------------------------------------

    @Test
    void aHandBalancedParallelBlockIsNotTouchedByAnUnrelatedEdit() throws Exception {
        FullRigSnapshot rig = rigWithParallelReverb2(100.0, -14.0, "MUTE FX IN");

        ValidatedPlan plan = validate(rig, """
                {"kind":"insert_block","block":"FILTER","instance":1,"after":"COMP 1"}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(1, plan.actions().size(), "the insert and nothing else: " + plan.actions());
        assertEquals(Set.of(), guardedBlocks(plan), "Reverb 2's Mix, Level and Bypass Mode are the player's");
    }

    @Test
    void anExistingParallelBlockThatLeaksDryIsReportedNotRewritten() throws Exception {
        FullRigSnapshot rig = rigWithParallelReverb2(35.0, -3.0, "THRU");

        ValidatedPlan plan = validate(rig, """
                {"kind":"insert_block","block":"FILTER","instance":1,"after":"COMP 1"}""");

        assertTrue(plan.ok(), "something that was already there must not block a new plan: " + plan.blockingErrors());
        assertEquals(Set.of(), guardedBlocks(plan));
        assertTrue(allWarnings(plan).stream().anyMatch(w -> w.contains("Rev 2") && w.contains("dry")),
                String.valueOf(allWarnings(plan)));

        // The same goes for a plan that only nudges that block's mix.
        ValidatedPlan nudge = validate(rig, """
                {"kind":"set_param","block":"REVERB","instance":2,"param":"REVERB_MIX","value":40}""");
        assertTrue(nudge.ok(), String.valueOf(nudge.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(nudge));
    }

    @Test
    void addingABranchNeverTurnsTheBlocksOnTheMainRowWetOnly() throws Exception {
        // A parallel compressor lane carries dry signal too. That is no reason to make the delay and
        // reverb on the main row 100% wet (tight 1-column span needs zero pass-through hops).
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"add_parallel_branch","split_from":"CAB 1","merge_into":"MULTITAP 1",
                 "blocks":["COMP 2"],"wet_only":false}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(plan));
        assertEquals(1, plan.actions().size());
    }

    @Test
    void makingABlockThatIsWetOnlyTodayLeakDryIsABlockingError() throws Exception {
        FullRigSnapshot rig = rigWithParallelReverb2(100.0, -14.0, "MUTE FX IN");

        ValidatedPlan lowerMix = validate(rig, """
                {"kind":"set_param","block":"REVERB","instance":2,"param":"REVERB_MIX","value":30}""");
        assertFalse(lowerMix.ok(), "this plan would introduce the dry doubling");
        assertTrue(String.join(" ", lowerMix.blockingErrors()).contains("+6 dB dry doubling"),
                String.valueOf(lowerMix.blockingErrors()));

        ValidatedPlan thru = validate(rig, """
                {"kind":"set_enum","block":"REVERB","instance":2,"param":"REVERB_BYPASSMODE","option":"THRU"}""");
        assertFalse(thru.ok());

        // Changing anything else on it is fine, and adds nothing.
        ValidatedPlan level = validate(rig, """
                {"kind":"set_param","block":"REVERB","instance":2,"param":"REVERB_LEVEL","value":-11}""");
        assertTrue(level.ok(), String.valueOf(level.blockingErrors()));
        assertEquals(1, level.actions().size());
    }

    // ------------------------------------------------------------------
    // Only the block that actually passes dry signal is changed
    // ------------------------------------------------------------------

    @Test
    void onlyTheFirstBlockOfAWetLaneIsMadeWetOnly() throws Exception {
        // Wet lane: Plex -> Chorus. Once the Plex is 100% wet there is no dry signal left for the chorus
        // to pass, so its mix stays a matter of taste.
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"set_topology","stages":[
                  {"lanes":[["AMP 1","CAB 1"]]},
                  {"lanes":[["DELAY 1","REVERB 1"],{"blocks":["PLEX 1","CHORUS 1"],"wet_only":true}]}
                ]}""", """
                {"kind":"set_param","block":"CHORUS","instance":1,"param":"CHORUS_MIX","value":40}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of("PLEX 1"), guardedBlocks(plan));
        assertDrySignalStillReachesTheOutput(plan);
    }

    @Test
    void aBlockInsertedOnABranchIsJudgedByWhetherDrySignalPassesThroughIt() throws Exception {
        // Behind a block that is already 100% wet: no dry signal arrives, nothing to do.
        ValidatedPlan behindWet = validate(rigWithParallelReverb2(100.0, -14.0, "MUTE FX IN"), """
                {"kind":"insert_block","block":"CHORUS","instance":2,"after":"REVERB 2"}""");
        assertTrue(behindWet.ok(), String.valueOf(behindWet.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(behindWet));

        // In front of it: its dry output is swallowed by the wet-only reverb. Nothing to do either.
        ValidatedPlan inFrontOfWet = validate(rigWithParallelReverb2(100.0, -14.0, "MUTE FX IN"), """
                {"kind":"insert_block","block":"CHORUS","instance":2,"before":"REVERB 2"}""");
        assertTrue(inFrontOfWet.ok(), String.valueOf(inFrontOfWet.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(inFrontOfWet));

        // On a branch that does pass dry signal, the new block would double it.
        ValidatedPlan onLeakyBranch = validate(rigWithParallelReverb2(35.0, -3.0, "THRU"), """
                {"kind":"insert_block","block":"CHORUS","instance":2,"before":"REVERB 2"}""");
        assertTrue(onLeakyBranch.ok(), String.valueOf(onLeakyBranch.blockingErrors()));
        assertEquals(Set.of("CHORUS 2"), guardedBlocks(onLeakyBranch));
        assertDrySignalStillReachesTheOutput(onLeakyBranch);
    }

    @Test
    void aBlockInsertedOnTheMainRowIsNeverMadeWetOnly() throws Exception {
        ValidatedPlan plan = validate(rigWithParallelReverb2(35.0, -3.0, "THRU"), """
                {"kind":"insert_block","block":"DELAY","instance":2,"after":"DELAY 1"}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertEquals(Set.of(), guardedBlocks(plan), "the main row carries the guitar");
    }

    @Test
    void theInjectedLevelIsNotAppliedToABlockThatIsAlreadyBalancedWetOnly() throws Exception {
        // Reverb 2 is already 100% wet at -14 dB on its branch. Moving it to a different branch keeps that balance.
        FullRigSnapshot rig = rigWithParallelReverb2(100.0, -14.0, "MUTE FX IN");

        ValidatedPlan plan = validate(rig, """
                {"kind":"add_parallel_branch","split_from":"PLEX 1","merge_into":"OUTPUT 1",
                 "blocks":["REVERB 2"],"wet_only":true}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertFalse(guards(plan, "REVERB", 2, "REVERB_LEVEL"), "the -14 dB the player set must survive");
        assertFalse(guards(plan, "REVERB", 2, "REVERB_MIX"), "already 100%: nothing to write");
    }
}
