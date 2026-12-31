package com.studio.fm9.gain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.javabot.ai.LlmClientHandle;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainAuditReport;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Severity;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9GainStagingAnalyzerTest {

    @Test
    void detectsParallelDryDoublingHotAmpAndHighGateThenAutoFixesCleanly() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.loadPackedZeroShuntPreset018();

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null)) {
            // 1. On serial packed 018 Shiver with normal settings, Reverb Mix=25% is serial -> zero false positive!
            engine.rigApi().setParam("REVERB", 1, "REVERB_MIX", 25.0);
            engine.rigApi().setEnum("REVERB", 1, "REVERB_BYPASSMODE", "THRU");
            engine.rigApi().setParam("AMP", 1, "DISTORT_LEVEL", -8.0);
            engine.rigApi().setParam("INPUT", 1, "INPUT_THRESH", -65.0);

            FullRigSnapshot serialSnap = engine.rigApi().readFullRigSnapshot();
            Fm9GainAuditReport serialAudit = Fm9GainStagingAnalyzer.analyze(
                    serialSnap, Fm9GridModel.fromSnapshot(serialSnap, catalog), catalog);
            assertEquals(0, serialAudit.criticalCount(), "Serial Reverb must not trigger parallel dry-doubling");
            assertEquals(0, serialAudit.warningCount(), "Clean nominal rig should have 0 warnings: " + serialAudit.findings());

            // 2. Introduce parallel Row 2 Reverb with Mix=30% & THRU + hot Amp Level (+4.5 dB) + high Gate (-42 dB)
            int revEid = catalog.block("REVERB").orElseThrow().effectIdForInstance(1).orElseThrow();
            int cabEid = catalog.block("CAB").orElseThrow().effectIdForInstance(1).orElseThrow();
            // Move Reverb 1 onto parallel Row 2 splitting from col 11 -> merging into Output 1 at col 13
            assertTrue(engine.rigApi().deleteCell(2, 12, true).ok());
            assertTrue(engine.rigApi().placeBlockAt("REVERB", 1, 1, 12).ok());
            assertTrue(engine.rigApi().setCable(2, 11, 1, 12, true));
            assertTrue(engine.rigApi().setCable(1, 12, 2, 13, true));
            assertTrue(engine.rigApi().setParam("REVERB", 1, "REVERB_MIX", 30.0).ok());
            assertTrue(engine.rigApi().setEnum("REVERB", 1, "REVERB_BYPASSMODE", "THRU").ok());
            assertTrue(engine.rigApi().setParam("REVERB", 1, "REVERB_LEVEL", 0.0).ok());
            assertTrue(engine.rigApi().setParam("AMP", 1, "DISTORT_LEVEL", 4.5).ok());
            assertTrue(engine.rigApi().setParam("INPUT", 1, "INPUT_THRESH", -42.0).ok());
            assertTrue(cabEid > 0);

            FullRigSnapshot broken = engine.rigApi().readFullRigSnapshot();
            Fm9GainAuditReport report = Fm9GainStagingAnalyzer.analyze(
                    broken, Fm9GridModel.fromSnapshot(broken, catalog), catalog);

            assertEquals(1, report.criticalCount(), "Expected 1 critical parallel dry-doubling finding: " + report.findings());
            assertTrue(report.findings().stream().anyMatch(f -> "PARALLEL_DRY_DOUBLING".equals(f.code())));
            assertTrue(report.findings().stream().anyMatch(f -> "AMP_LEVEL_HOT".equals(f.code())));
            assertTrue(report.findings().stream().anyMatch(f -> "INPUT_GATE_HIGH".equals(f.code())));
            assertEquals("DRY+6!", report.tileBadgeByEffectId().get(revEid));
            assertEquals(Severity.CRITICAL, report.worstSeverityByEffectId().get(revEid));
            assertTrue(report.hasAutoFixes());

            // 3. Compile fixes into a standard Human-in-Command proposal and apply to SimFM9
            Fm9PlanProposal fixProp = Fm9GainStagingAnalyzer.buildFixProposal(report.findings(), broken, catalog);
            assertTrue(fixProp.ok(), "Auto-fix proposal must validate cleanly: " + fixProp.error());
            assertFalse(fixProp.actions().isEmpty());

            Fm9ApplyReport applied = engine.applyPlan(fixProp);
            assertTrue(applied.ok(), "Auto-fix apply must succeed: " + applied.summary() + " " + applied.details());

            // 4. Re-audit -> all critical & warning traps resolved!
            FullRigSnapshot fixed = engine.rigApi().readFullRigSnapshot();
            Fm9GainAuditReport after = Fm9GainStagingAnalyzer.analyze(
                    fixed, Fm9GridModel.fromSnapshot(fixed, catalog), catalog);
            assertEquals(0, after.criticalCount(), "Expected 0 critical findings after auto-fix: " + after.findings());
            assertEquals(0, after.warningCount(), "Expected 0 warnings after auto-fix: " + after.findings());

            // Empty findings yields clean non-ok proposal
            Fm9PlanProposal emptyProp = Fm9GainStagingAnalyzer.buildFixProposal(List.of(), fixed, catalog);
            assertFalse(emptyProp.ok());
        }
    }
}
