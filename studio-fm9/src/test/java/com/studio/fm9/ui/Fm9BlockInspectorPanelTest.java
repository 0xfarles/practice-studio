package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * The inspector is redrawn on every controller notification, including each background poll.
 * What the user has selected and is preparing in the edit bar has to survive that, and it must
 * never end up pointing at a different block from the one it was picked on.
 */
class Fm9BlockInspectorPanelTest {

    private static final GridCoord DELAY_1_CELL = new GridCoord(2, 10);
    private static final GridCoord DELAY_2_CELL = new GridCoord(2, 9);
    private static final GridCoord REVERB_1_CELL = new GridCoord(2, 11);
    private static final GridCoord AMP_1_CELL = new GridCoord(2, 4);

    private static final String INSERT_FILTER_PLAN = """
            {
              "summary": "Add a filter in front of the drive",
              "actions": [
                {"kind": "insert_block", "block": "FILTER", "instance": 1, "before": "DRIVE 1"}
              ]
            }
            """;

    /** The simulator's amp is an AC-20, which has no Presence control; the plan switches to an amp that has one. */
    private static final String NEW_AMP_WITH_PRESENCE_PLAN = """
            {
              "summary": "Switch to a Mark-style lead amp and set its presence",
              "actions": [
                {"kind": "set_type", "block": "AMP", "instance": 1, "type_name": "USA MK IIC+"},
                {"kind": "set_param", "block": "AMP", "instance": 1, "param": "DISTORT_PRESENCE", "value": 6.0}
              ]
            }
            """;

    private static Fm9BlockInspectorPanel inspectorOn(SimWorkbench wb) throws Exception {
        Fm9BlockInspectorPanel[] holder = new Fm9BlockInspectorPanel[1];
        wb.onEdt(() -> {
            holder[0] = new Fm9BlockInspectorPanel(wb.controller());
            // As Fm9RigTabPanel does: every controller notification redraws the inspector.
            wb.controller().addListener(c -> holder[0].refresh());
        });
        return holder[0];
    }

    private static double liveValue(SimWorkbench wb, int effectId, String param) {
        RigBlockSnapshot block = wb.engine().rigApi().readFullRigSnapshot().blocks().stream()
                .filter(b -> b.effectId() == effectId)
                .findFirst().orElseThrow();
        return block.params().get(param).numericValue();
    }

    private static long continuousWrites(SimFm9MidiTransport sim) {
        return sim.transmittedFrames().stream()
                .filter(f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_SET_CONT)
                .count();
    }

    private static double spinnerValue(Fm9BlockInspectorPanel inspector) {
        return ((Number) inspector.editSpinner().getValue()).doubleValue();
    }

    @Test
    void theSelectedParameterStaysSelectedAcrossBackgroundPolls() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_1_CELL);
                assertTrue(inspector.blockTitleText().startsWith("Dly 1"), inspector.blockTitleText());
                assertTrue(inspector.selectParam("DELAY_MIX"));
                assertEquals("DELAY_MIX", inspector.selectedParamName());
                assertTrue(inspector.applyEditButton().isEnabled());
            });
            int selectedRow = inspector.paramTable().getSelectedRow();
            assertTrue(selectedRow >= 0);

            for (int poll = 0; poll < 3; poll++) {
                wb.refresh();
            }

            wb.onEdt(() -> {
                assertEquals(selectedRow, inspector.paramTable().getSelectedRow(), "the row is still highlighted");
                assertEquals("DELAY_MIX", inspector.selectedParamName());
                assertEquals("Mix:", inspector.editBarLabelText());
                assertTrue(inspector.editSpinner().isVisible());
                assertTrue(inspector.applyEditButton().isEnabled());
            });
        }
    }

    @Test
    void aValueBeingPreparedSurvivesAPollAndAnUntouchedEditorFollowsTheRig() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();
            int delay1 = wb.engine().catalog().resolveEffectId("DELAY", 1).orElseThrow();
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_1_CELL);
                assertTrue(inspector.selectParam("DELAY_MIX"));
            });
            assertEquals(22.0, spinnerValue(inspector), 0.01, "starts at the live value");

            // Not touched by the user: a change made on the FM9 itself shows up in the editor.
            assertTrue(wb.engine().rigApi().setParam("DELAY", 1, "DELAY_MIX", 40.0).ok());
            wb.refresh();
            assertEquals(40.0, spinnerValue(inspector), 0.01);

            // The user dials in a value but has not applied it yet: polls leave it alone.
            wb.onEdt(() -> inspector.editSpinner().setValue(33.0));
            wb.refresh();
            wb.refresh();
            assertEquals(33.0, spinnerValue(inspector), 1e-9);
            assertEquals(40.0, liveValue(wb, delay1, "DELAY_MIX"), 0.01, "nothing was written by looking");

            // Apply writes exactly that value to exactly that block.
            wb.run(() -> inspector.applyEditButton().doClick());
            assertEquals(33.0, liveValue(wb, delay1, "DELAY_MIX"), 0.01);
            wb.onEdt(() -> assertTrue(wb.controller().transcriptText().contains("✓"),
                    wb.controller().transcriptText()));
        }
    }

    @Test
    void clickingAnotherBlockClearsTheEditBarSoApplyCannotHitTheWrongBlock() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            // A second delay next to the first: same family, same parameter names.
            assertTrue(wb.engine().rigApi().placeBlockAt("DELAY", 2, DELAY_2_CELL.row(), DELAY_2_CELL.col()).ok());
            int delay2 = wb.engine().catalog().resolveEffectId("DELAY", 2).orElseThrow();
            double delay2MixBefore = liveValue(wb, delay2, "DELAY_MIX");

            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_1_CELL);
                assertTrue(inspector.selectParam("DELAY_MIX"));
                inspector.editSpinner().setValue(77.0);
            });
            wb.refresh(); // a poll in between, as in normal use

            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_2_CELL);
                assertTrue(inspector.blockTitleText().startsWith("Dly 2"), inspector.blockTitleText());
                assertEquals("", inspector.selectedParamName(), "nothing is carried over from Dly 1");
                assertEquals(-1, inspector.paramTable().getSelectedRow());
                assertFalse(inspector.editSpinner().isVisible());
                assertFalse(inspector.applyEditButton().isEnabled());
            });

            wb.sim().clearTransmittedFrames();
            wb.run(() -> inspector.applyEditButton().doClick());
            assertEquals(0L, continuousWrites(wb.sim()), "no parameter write left the app");
            assertEquals(delay2MixBefore, liveValue(wb, delay2, "DELAY_MIX"), 1e-9);

            // Picking the row on the new block starts from that block's own value.
            wb.onEdt(() -> assertTrue(inspector.selectParam("DELAY_MIX")));
            assertEquals(delay2MixBefore, spinnerValue(inspector), 0.01);

            // The same holds for a block of another kind, and for clicking an empty cell.
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(REVERB_1_CELL);
                assertEquals("", inspector.selectedParamName());
                assertFalse(inspector.applyEditButton().isEnabled());
                assertTrue(inspector.selectParam("REVERB_MIX"));
                wb.controller().setSelectedCoord(new GridCoord(0, 0));
                assertEquals("", inspector.selectedParamName());
                assertEquals(0, inspector.displayedRowCount());
                assertFalse(inspector.applyEditButton().isEnabled());
            });
        }
    }

    @Test
    void nothingCanBeAppliedWhileAPlanIsStagedOrToABlockThatIsOnlyProposed() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open(INSERT_FILTER_PLAN)) {
            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();
            int delay1 = wb.engine().catalog().resolveEffectId("DELAY", 1).orElseThrow();
            int filter1 = wb.engine().catalog().resolveEffectId("FILTER", 1).orElseThrow();
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_1_CELL);
                assertTrue(inspector.selectParam("DELAY_MIX"));
                inspector.editSpinner().setValue(55.0);
                assertTrue(inspector.applyEditButton().isEnabled());
            });

            wb.run(() -> wb.controller().submitPlanAsync("add a filter before the drive"));
            wb.onEdt(() -> {
                assertNotNull(wb.controller().pendingProposal(), wb.controller().transcriptText());
                // Still bound to Dly 1 / Mix, but the workbench is in review now.
                assertEquals("DELAY_MIX", inspector.selectedParamName());
                assertFalse(inspector.applyEditButton().isEnabled());
                assertTrue(inspector.applyEditButton().getToolTipText().contains("plan is staged"),
                        inspector.applyEditButton().getToolTipText());
            });
            wb.sim().clearTransmittedFrames();
            wb.run(() -> inspector.applyEditButton().doClick());
            assertEquals(0L, continuousWrites(wb.sim()));
            assertEquals(22.0, liveValue(wb, delay1, "DELAY_MIX"), 0.01);

            // The block the plan adds exists only on the proposed grid: it can be looked at, not edited.
            GridCoord filterCell = wb.controller().proposedGrid().findEffectId(filter1).orElseThrow();
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(filterCell);
                assertTrue(inspector.blockTitleText().contains("[PROPOSED +NEW]"), inspector.blockTitleText());
                assertTrue(inspector.displayedRowCount() > 0);
                inspector.paramTable().setRowSelectionInterval(0, 0);
                assertFalse(inspector.selectedParamName().isEmpty());
                assertFalse(inspector.applyEditButton().isEnabled());
                assertFalse(inspector.editSpinner().isEnabled() && inspector.editSpinner().isVisible(),
                        "there is no live value to start from");
            });
            wb.run(() -> inspector.applyEditButton().doClick());
            assertEquals(0L, continuousWrites(wb.sim()));

            // Discarding the plan gives the inspector back.
            wb.run(() -> wb.controller().discardPendingPlan("discarded"));
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_1_CELL);
                assertTrue(inspector.selectParam("DELAY_MIX"));
                assertTrue(inspector.applyEditButton().isEnabled());
            });
        }
    }

    @Test
    void aChangeThePlanMakesIsListedEvenWhenTheParameterIsInactiveOnTheLiveSubtype() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open(NEW_AMP_WITH_PRESENCE_PLAN)) {
            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(AMP_1_CELL);
                assertTrue(inspector.blockTitleText().startsWith("Amp 1"), inspector.blockTitleText());
                // "Active Only" is on by default and the AC-20 has no Presence control.
                assertFalse(inspector.selectParam("DISTORT_PRESENCE"));
            });

            wb.run(() -> wb.controller().submitPlanAsync("mark-style lead amp"));
            wb.onEdt(() -> {
                assertNotNull(wb.controller().pendingProposal(), wb.controller().transcriptText());
                assertTrue(wb.controller().pendingProposal().ok(), wb.controller().pendingProposal().error());
                assertTrue(inspector.selectParam("DISTORT_PRESENCE"),
                        "the plan sets Presence, so the row must be there to review");
                int row = inspector.paramTable().getSelectedRow();
                assertEquals("→ 6.00", String.valueOf(inspector.paramTable().getValueAt(row, 2)).strip());
            });
        }
    }

    @Test
    void theSubtypeListIsNotRebuiltByAPoll() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();
            wb.onEdt(() -> wb.controller().setSelectedCoord(AMP_1_CELL));
            Object model = inspector.subtypeCombo().getModel();
            int[] itemChanges = new int[1];
            wb.onEdt(() -> {
                assertEquals("AC-20 12AX7 Treble", inspector.subtypeCombo().getSelectedItem());
                inspector.subtypeCombo().getModel().addListDataListener(new javax.swing.event.ListDataListener() {
                    @Override
                    public void intervalAdded(javax.swing.event.ListDataEvent e) {
                        itemChanges[0]++;
                    }

                    @Override
                    public void intervalRemoved(javax.swing.event.ListDataEvent e) {
                        itemChanges[0]++;
                    }

                    @Override
                    public void contentsChanged(javax.swing.event.ListDataEvent e) {
                        // selection changes report here; only item list changes are counted
                    }
                });
            });

            wb.refresh();
            wb.refresh();

            wb.onEdt(() -> {
                assertEquals(0, itemChanges[0], "an open list would have been closed and reset");
                assertEquals(model, inspector.subtypeCombo().getModel());
                assertEquals("AC-20 12AX7 Treble", inspector.subtypeCombo().getSelectedItem());
            });
        }
    }

    @Test
    void inspectorShowsBlockOverviewProtipsAndLiveEnumOptionDocs() throws Exception {
        try (SimWorkbench wb = SimWorkbench.open()) {
            Fm9BlockInspectorPanel inspector = inspectorOn(wb);
            wb.refresh();

            // Selecting Amp 1 without picking a parameter row shows subtype circuit notes, block overview & Pro Tips
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(AMP_1_CELL);
                String ampDocs = inspector.blockDocsText();
                assertTrue(ampDocs.contains("Circuit Notes (AC-20 12AX7 Treble):"), ampDocs);
                assertTrue(ampDocs.contains("Pro Tips:"), ampDocs);
            });

            // Selecting Delay 1 shows Delay overview + Pro Tips, then selecting an enum row appends Option "..." prose
            wb.onEdt(() -> {
                wb.controller().setSelectedCoord(DELAY_1_CELL);
                String delayOverview = inspector.blockDocsText();
                assertFalse(delayOverview.isBlank());
                assertTrue(delayOverview.contains("Pro Tips:"), delayOverview);

                assertTrue(inspector.selectParam("DELAY_BYPASSMODE"));
                String enumDocs = inspector.blockDocsText();
                assertTrue(enumDocs.contains("DELAY_BYPASSMODE"), enumDocs);
                assertTrue(enumDocs.contains("Option \""), "Selected enum must show active option prose: " + enumDocs);

                // Picking a different enum option in the combo updates the Option "..." note live
                int count = inspector.editEnumCombo().getItemCount();
                assertTrue(count >= 2);
                String current = String.valueOf(inspector.editEnumCombo().getSelectedItem());
                String nextOpt = null;
                for (int i = 0; i < count; i++) {
                    String candidate = inspector.editEnumCombo().getItemAt(i);
                    if (!candidate.equalsIgnoreCase(current)) {
                        nextOpt = candidate;
                        break;
                    }
                }
                assertNotNull(nextOpt);
                inspector.editEnumCombo().setSelectedItem(nextOpt);
                String updatedDocs = inspector.blockDocsText();
                assertTrue(updatedDocs.contains("Option \"" + nextOpt + "\":"),
                        "Expected live enum option doc for " + nextOpt + ", got: " + updatedDocs);
            });
        }
    }
}
