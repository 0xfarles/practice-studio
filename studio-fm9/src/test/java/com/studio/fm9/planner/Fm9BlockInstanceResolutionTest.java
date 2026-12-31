package com.studio.fm9.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * Which instance an action targets: the explicit {@code "instance"} field, else the number in the
 * block token ({@code "DELAY 2"}), else 1. A token and a field that disagree are an error, never a guess.
 */
class Fm9BlockInstanceResolutionTest {

    private final Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

    /** Preset 017 with Delay 2 added behind Delay 1, so both instances are on the grid. */
    private FullRigSnapshot rigWithBothDelays() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            assertTrue(client.addBlock("DELAY", 2, "post").ok());
            FullRigSnapshot rig = client.readFullRigSnapshot();
            assertEquals(2, rig.blocks().stream().filter(b -> "DELAY".equals(b.family())).count());
            return rig;
        }
    }

    private ValidatedPlan validate(String actionJson, FullRigSnapshot rig) throws Exception {
        return Fm9PlanValidator.validate(
                Fm9PlanCodec.parse("{\"summary\":\"t\",\"actions\":[" + actionJson + "]}"), rig, catalog);
    }

    @Test
    void theNumberInTheBlockTokenSelectsTheInstance() throws Exception {
        ValidatedPlan plan = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY 2\",\"param\":\"DELAY_MIX\",\"value\":30}",
                rigWithBothDelays());

        assertTrue(plan.ok(), String.valueOf(plan.blockingErrors()));
        Fm9Action action = plan.actions().get(0);
        assertEquals("DELAY", action.block());
        assertEquals(2, action.instance(), "\"DELAY 2\" means Delay 2, not Delay 1");
    }

    @Test
    void theTokenFormsTheModelUsesAllResolve() throws Exception {
        FullRigSnapshot rig = rigWithBothDelays();
        for (String token : new String[] {"DELAY 2", "DELAY2", "Delay 2", "delay 2"}) {
            ValidatedPlan plan = validate(
                    "{\"kind\":\"set_bypass\",\"block\":\"" + token + "\",\"bypassed\":true}", rig);
            assertTrue(plan.ok(), token + ": " + plan.blockingErrors());
            assertEquals(2, plan.actions().get(0).instance(), token);
        }
    }

    @Test
    void anExplicitInstanceFieldStillWorksAndUnspecifiedMeansOne() throws Exception {
        FullRigSnapshot rig = rigWithBothDelays();

        ValidatedPlan explicit = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY\",\"instance\":2,\"param\":\"DELAY_MIX\",\"value\":30}", rig);
        assertTrue(explicit.ok(), String.valueOf(explicit.blockingErrors()));
        assertEquals(2, explicit.actions().get(0).instance());

        ValidatedPlan agreeing = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY 2\",\"instance\":2,\"param\":\"DELAY_MIX\",\"value\":30}", rig);
        assertTrue(agreeing.ok(), String.valueOf(agreeing.blockingErrors()));
        assertEquals(2, agreeing.actions().get(0).instance());

        ValidatedPlan unspecified = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY\",\"param\":\"DELAY_MIX\",\"value\":30}", rig);
        assertTrue(unspecified.ok(), String.valueOf(unspecified.blockingErrors()));
        assertEquals(1, unspecified.actions().get(0).instance());
    }

    @Test
    void aTokenAndAFieldThatDisagreeAreABlockingError() throws Exception {
        ValidatedPlan plan = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY 2\",\"instance\":1,\"param\":\"DELAY_MIX\",\"value\":30}",
                rigWithBothDelays());

        assertFalse(plan.ok(), "the plan must say which delay it means");
        String errors = String.join(" ", plan.blockingErrors());
        assertTrue(errors.contains("DELAY 2") && errors.contains("instance"), errors);
    }

    @Test
    void aTokenForAnInstanceThatIsNotOnTheGridIsReportedForThatInstance() throws Exception {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        FullRigSnapshot rig;
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            rig = client.readFullRigSnapshot(); // Delay 1 only
        }

        ValidatedPlan plan = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY 2\",\"param\":\"DELAY_MIX\",\"value\":30}", rig);

        assertFalse(plan.ok(), "Delay 2 is not on the grid; quietly editing Delay 1 instead is the bug");
        assertTrue(String.join(" ", plan.blockingErrors()).contains("DELAY 2 is NOT currently on the FM9 routing grid"),
                String.valueOf(plan.blockingErrors()));
    }

    @Test
    void topologyActionsUseTheSameRule() throws Exception {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        FullRigSnapshot rig;
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            rig = client.readFullRigSnapshot();
        }

        ValidatedPlan inserted = validate(
                "{\"kind\":\"insert_block\",\"block\":\"DELAY 2\",\"after\":\"DELAY 1\"},"
                        + "{\"kind\":\"set_param\",\"block\":\"DELAY 2\",\"param\":\"DELAY_MIX\",\"value\":30}", rig);
        assertTrue(inserted.ok(), String.valueOf(inserted.blockingErrors()));
        assertTrue(inserted.targetGrid().findEffectId(71).isPresent(), "Delay 2 (effect 71) was placed");
        assertEquals(2, inserted.actions().get(0).instance());
        assertEquals(2, inserted.actions().get(1).instance());

        ValidatedPlan removed = validate("{\"kind\":\"remove_block\",\"block\":\"DRIVE 2\"}", rig);
        assertFalse(removed.ok(), "Drive 2 is not on the grid, and Drive 1 must not be removed in its place");
        assertTrue(removed.targetGrid() == null || removed.targetGrid().findEffectId(118).isPresent());
    }

    @Test
    void anInstanceNumberTheBlockDoesNotHaveIsRejected() throws Exception {
        ValidatedPlan plan = validate(
                "{\"kind\":\"set_param\",\"block\":\"DELAY\",\"instance\":3,\"param\":\"DELAY_MIX\",\"value\":30}",
                rigWithBothDelays());
        assertFalse(plan.ok());
        assertTrue(String.join(" ", plan.blockingErrors()).contains("instances 1..2"),
                String.valueOf(plan.blockingErrors()));
    }
}
