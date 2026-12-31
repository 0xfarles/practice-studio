package com.studio.fm9;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

import com.javabot.ai.LlmClientHandle;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9TopologyValidator;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.SimFm9MidiTransport;
import com.studio.fm9.testsupport.RequestDroppingTransport;
import com.studio.fm9.testsupport.ScriptedLlm;

/**
 * When the FM9 does not take a grid change, the rig must not be left half rewired: the cell that was
 * cleared for the new block would cut the signal path. The plan's parameters are not sent, and the
 * grid is put back as it was.
 */
class Fm9FailedTopologyApplyTest {

    private static final String INSERT_FILTER_AND_SET_IT_UP = """
            {
              "summary": "Add a filter in front of the drive",
              "actions": [
                {"kind": "insert_block", "block": "FILTER", "instance": 1, "before": "DRIVE 1"},
                {"kind": "set_param", "block": "AMP", "instance": 1, "param": "DISTORT_BASS", "value": 3.5}
              ]
            }
            """;

    /** Matches "place this in a cell" requests by what is being placed (0 = clear the cell). */
    private static Predicate<byte[]> placementsWhere(IntPredicate effectId) {
        return frame -> {
            if (Fm9SysexProtocol.functionByte(frame) != Fm9SysexProtocol.FN_MULTI
                    || Fm9SysexProtocol.subFunctionByte(frame) != Fm9SysexProtocol.SUB_GRID_PLACE) {
                return false;
            }
            byte[] full = Fm9SysexProtocol.fromTransport(frame);
            return effectId.test(Fm9SysexProtocol.unpack14(full[8], full[9]));
        };
    }

    private static Fm9GridModel liveGrid(NativeFm9ToneEngine engine) {
        return Fm9GridModel.fromSnapshot(engine.rigApi().readFullRigSnapshot(), engine.catalog());
    }

    private static double ampBass(NativeFm9ToneEngine engine) {
        return engine.rigApi().readFullRigSnapshot().blocks().stream()
                .filter(b -> "AMP".equals(b.family()) && b.instance() == 1)
                .findFirst().orElseThrow()
                .params().get("DISTORT_BASS").numericValue();
    }

    @Test
    void aGridChangeTheFm9DoesNotTakeIsRolledBackAndNoParametersAreWritten() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        RequestDroppingTransport transport = new RequestDroppingTransport(sim);
        int filter1 = catalog.resolveEffectId("FILTER", 1).orElseThrow();
        try (LlmClientHandle llm = ScriptedLlm.handle(INSERT_FILTER_AND_SET_IT_UP);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(transport, catalog, llm, null)) {
            Fm9GridModel before = liveGrid(engine);
            double bassBefore = ampBass(engine);
            Fm9PlanProposal plan = engine.plan("add a filter before the drive", false);
            assertTrue(plan.ok(), plan.error());

            // The FM9 ignores every attempt to place Filter 1 (as it does when a block cannot be added).
            transport.lose(placementsWhere(id -> id == filter1));
            Fm9ApplyReport report = engine.applyPlan(plan);

            assertFalse(report.ok());
            assertTrue(report.transmitted());
            assertTrue(report.summary().contains("returned to how it was before the plan"), report.summary());
            assertTrue(report.details().stream().anyMatch(d -> d.contains("put back")), String.valueOf(report.details()));
            Fm9GridModel after = liveGrid(engine);
            assertEquals(before, after, "the cell cleared for the filter is a shunt again");
            assertTrue(Fm9TopologyValidator.hasDryPath(after, catalog, Set.of()), "the signal path is whole");
            assertEquals(bassBefore, ampBass(engine), 1e-9, "the rest of the plan was not sent");
            assertTrue(engine.fetchSnapshots().undoAvailable());
        }
    }

    @Test
    void whenTheGridCannotBePutBackTheReportSaysSoAndUndoStaysArmed() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        RequestDroppingTransport transport = new RequestDroppingTransport(sim);
        // Move Reverb 1 before Delay 1: clears Reverb 1's old cell first (eid == 0) before placing moved blocks.
        String movePlan = """
                {
                  "summary": "Move Reverb 1 before Delay 1",
                  "actions": [
                    {"kind": "move_block", "block": "REVERB", "instance": 1, "before": "DELAY 1"},
                    {"kind": "set_param", "block": "AMP", "instance": 1, "param": "DISTORT_BASS", "value": 3.5}
                  ]
                }
                """;
        try (LlmClientHandle llm = ScriptedLlm.handle(movePlan);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(transport, catalog, llm, null)) {
            Fm9GridModel before = liveGrid(engine);
            double bassBefore = ampBass(engine);
            Fm9PlanProposal plan = engine.plan("move reverb before delay", false);
            assertTrue(plan.ok(), plan.error());

            // Cells can still be cleared, but nothing can be placed any more: Reverb 1 is cleared from its
            // old cell, never placed at its new cell, and rollback cannot put it back either.
            transport.lose(placementsWhere(id -> id != 0));
            Fm9ApplyReport report = engine.applyPlan(plan);

            assertFalse(report.ok());
            assertTrue(report.summary().contains("may be partly updated"), report.summary());
            assertTrue(report.summary().contains("Undo"), report.summary());
            assertFalse(liveGrid(engine).equals(before), "this is the half-rewired state the report warns about");
            assertEquals(bassBefore, ampBass(engine), 1e-9);
            assertTrue(engine.fetchSnapshots().undoAvailable(), "the way back is still there");

            // Once the FM9 takes placements again, Undo returns to the rig the plan started from.
            transport.loseNothing();
            assertTrue(engine.undo());
            assertEquals(before, liveGrid(engine));
        }
    }

    @Test
    void aGridChangeThatNeverLeftTheAppLeavesTheRigAsItWasAndSaysSo() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        RequestDroppingTransport transport = new RequestDroppingTransport(sim);
        try (LlmClientHandle llm = ScriptedLlm.handle(INSERT_FILTER_AND_SET_IT_UP);
                NativeFm9ToneEngine engine = new NativeFm9ToneEngine(transport, catalog, llm, null)) {
            Fm9GridModel before = liveGrid(engine);
            Fm9PlanProposal plan = engine.plan("add a filter before the drive", false);
            assertTrue(plan.ok(), plan.error());

            transport.lose(placementsWhere(id -> true)); // not even a clear gets through
            Fm9ApplyReport report = engine.applyPlan(plan);

            assertFalse(report.ok());
            assertTrue(report.summary().contains("returned to how it was before the plan"), report.summary());
            assertEquals(before, liveGrid(engine));
        }
    }
}
