package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.TopologySpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * A plan is judged on what it does to the rig. A fault that was already there does not refuse an
 * unrelated edit; a fault the plan introduces does; and a plan that reads "insert" but would do
 * nothing is not passed off as done.
 */
class Fm9PlanBaselineFaultTest {

    private final Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

    private FullRigSnapshot preset017() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            return client.readFullRigSnapshot();
        }
    }

    /** Preset 017 with a Graphic EQ dropped on row 1 and never cabled: it receives and feeds nothing. */
    private FullRigSnapshot rigWithAStrayUncabledBlock() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            assertTrue(client.placeBlockAt("GEQ", 1, 0, 3).ok());
            FullRigSnapshot rig = client.readFullRigSnapshot();
            List<String> faults = Fm9TopologyValidator.audit(Fm9GridModel.fromSnapshot(rig, catalog), catalog, null)
                    .blockingErrors();
            assertTrue(faults.stream().anyMatch(f -> f.contains("orphaned")), String.valueOf(faults));
            return rig;
        }
    }

    private ValidatedPlan validate(FullRigSnapshot rig, String... actionJson) throws Exception {
        String json = "{\"summary\":\"t\",\"actions\":[" + String.join(",", actionJson) + "]}";
        return Fm9PlanValidator.validate(Fm9PlanCodec.parse(json), rig, catalog);
    }

    private static String warnings(ValidatedPlan plan) {
        return String.join(" | ", plan.actions().stream().flatMap(a -> a.validationWarnings().stream()).toList());
    }

    // ------------------------------------------------------------------
    // Faults that were already on the rig
    // ------------------------------------------------------------------

    @Test
    void aFaultThatWasAlreadyOnTheRigDoesNotRefuseAnUnrelatedEdit() throws Exception {
        ValidatedPlan plan = validate(rigWithAStrayUncabledBlock(), """
                {"kind":"insert_block","block":"FILTER","instance":1,"before":"DRIVE 1"}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        String warnings = warnings(plan);
        assertTrue(warnings.contains("Already the case before this plan"), warnings);
        assertTrue(warnings.contains("orphaned"), warnings);
        assertTrue(plan.targetGrid().findEffectId(catalog.resolveEffectId("GEQ", 1).orElseThrow()).isPresent(),
                "the stray block is left for the player to deal with");
    }

    @Test
    void aFaultThePlanIntroducesStillRefusesItEvenNextToAnOldOne() throws Exception {
        // Removing the drive without bridging the gap cuts the amp off from the input.
        ValidatedPlan plan = validate(rigWithAStrayUncabledBlock(), """
                {"kind":"remove_block","block":"DRIVE","instance":1,"bridge_with_shunt":false}""");

        assertFalse(plan.ok());
        String errors = String.join(" | ", plan.blockingErrors());
        String strayLabel = Fm9GridModel.labelFor(catalog.resolveEffectId("GEQ", 1).orElseThrow(), catalog);
        assertTrue(errors.contains("Amp 1"), errors);
        assertFalse(errors.contains(strayLabel), "the old fault is not what refuses the plan: " + errors);
        assertTrue(warnings(plan).contains("Already the case before this plan"), warnings(plan));
        assertTrue(warnings(plan).contains(strayLabel), warnings(plan));
    }

    @Test
    void aFullRebuildOwnsTheWholeGridAndGetsNoPassForWhatWasThereBefore() throws Exception {
        // The same fault on a clean rig is the plan's own: nothing to compare it with.
        ValidatedPlan onCleanRig = validate(preset017(), """
                {"kind":"remove_block","block":"DRIVE","instance":1,"bridge_with_shunt":false}""");
        assertFalse(onCleanRig.ok());
        assertFalse(warnings(onCleanRig).contains("Already the case before this plan"));
    }

    // ------------------------------------------------------------------
    // "insert" of a block that is already placed
    // ------------------------------------------------------------------

    @Test
    void insertingABlockThatAlreadySitsWhereTheAnchorSaysIsAHarmlessNoOp() throws Exception {
        // Preset 017: Reverb 1 is the next block behind Delay 1; Delay 1 is behind Plex 1 with a shunt between.
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"insert_block","block":"REVERB","instance":1,"after":"DELAY 1"}""", """
                {"kind":"insert_block","block":"DELAY","instance":1,"after":"PLEX 1"}""", """
                {"kind":"insert_block","block":"DELAY","instance":1,"before":"REVERB 1"}""", """
                {"kind":"add_block","block":"CHORUS","instance":1}""");

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        assertFalse(plan.gridDiff().hasStructuralChanges());
        assertTrue(warnings(plan).contains("already on the grid"), warnings(plan));
    }

    @Test
    void insertingABlockThatIsPlacedSomewhereElseIsRefusedWithTheWayToDoIt() throws Exception {
        ValidatedPlan plan = validate(preset017(), """
                {"kind":"insert_block","block":"REVERB","instance":1,"after":"CAB 1"}""");

        assertFalse(plan.ok(), "the review would read 'insert Reverb 1 after Cab 1' and nothing would move");
        String errors = String.join(" | ", plan.blockingErrors());
        assertTrue(errors.contains("already on the grid at R3:C12"), errors);
        assertTrue(errors.contains("not directly after CAB 1"), errors);
        assertTrue(errors.contains("move_block"), errors);
    }

    // ------------------------------------------------------------------
    // Layout JSON that cannot be read is an error, not a smaller layout
    // ------------------------------------------------------------------

    @Test
    void aStageOrLaneThatCannotBeReadFailsTheParseInsteadOfBeingDropped() {
        IllegalArgumentException noLanes = assertThrows(IllegalArgumentException.class, () -> Fm9PlanCodec.parse("""
                {"summary":"t","actions":[{"kind":"set_topology","stages":[
                  {"lanes":[["COMP","AMP","CAB"]]},
                  {"blocks":["DELAY","REVERB"]}
                ]}]}"""));
        assertTrue(noLanes.getMessage().contains("stage #2"), noLanes.getMessage());

        IllegalArgumentException badLane = assertThrows(IllegalArgumentException.class, () -> Fm9PlanCodec.parse("""
                {"summary":"t","actions":[{"kind":"set_topology","stages":[
                  {"lanes":[["AMP","CAB"],"REVERB"]}
                ]}]}"""));
        assertTrue(badLane.getMessage().contains("stage #1 lane #2"), badLane.getMessage());
    }

    @Test
    void laneRolesDefaultToOneDryLaneFirstAndSayWhenThePlanAsksForNone() throws Exception {
        assertEquals("[false, true]", roles(null, null));
        assertEquals("[false, true, true]", roles(null, null, null));
        assertEquals("[true, false]", roles(true, null), "the first lane is wet, so the unflagged one is the dry one");
        assertEquals("[false, false]", roles(null, false));
        assertEquals("[false]", roles((Boolean) null));
        assertEquals("[false]", roles(true), "a single lane is not parallel to anything");
        assertEquals("[true, true]", roles(true, true), "left as stated; the solver keeps one lane dry and warns");

        TopologySpec spec = Fm9PlanCodec.parse("""
                {"summary":"t","actions":[{"kind":"set_topology","stages":[
                  {"lanes":[["AMP","CAB"]]},
                  {"lanes":[{"blocks":["DELAY"],"wet_only":true},["REVERB"]]}
                ]}]}""").actions().get(0).topologySpec();
        List<LaneSpec> lanes = spec.stages().get(1).lanes();
        assertTrue(lanes.get(0).wetOnly());
        assertFalse(lanes.get(1).wetOnly());
    }

    private static String roles(Boolean... stated) {
        return Arrays.toString(Fm9PlanCodec.resolveLaneRoles(Arrays.asList(stated)));
    }
}
