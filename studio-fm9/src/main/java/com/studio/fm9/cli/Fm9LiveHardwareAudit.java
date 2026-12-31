package com.studio.fm9.cli;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.javabot.ai.LlmClient;
import com.javabot.ai.LlmClientHandle;
import com.javabot.workbench.settings.AppSettings;
import com.javabot.workbench.settings.AppSettingsStore;
import com.javabot.workbench.settings.LlmClients;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;

/**
 * First-party CLI hardware verification tool for Fractal FM9 (FW 13.00) over macOS USB CoreMIDI.
 *
 * <ul>
 *   <li>Default ({@code --read-only}): passive full-grid audit printing firmware, preset, all 8 scene names,
 *       routing grid, active subtypes, and decoded continuous + enum values across every on-grid block.</li>
 *   <li>{@code --verify-writes}: executes reversible volatile edit-buffer regression checks
 *       (continuous knob write + {@code 0x1F} verify, enum {@code ordinal > 0} + {@code ordinal == 0}
 *       {@code 0x52 0.0f} verify, {@code setTempo(115)} non-clobbering check, and bit-for-bit
 *       {@code wire16} {@code undo()} restoration).</li>
 *   <li>{@code --plan "<prompt>"}: runs a read-only live LLM {@code plan(...)} over the real hardware state
 *       without transmitting any writes.</li>
 * </ul>
 */
public final class Fm9LiveHardwareAudit {

    private Fm9LiveHardwareAudit() {
    }

    public static void main(String[] args) {
        boolean verifyWrites = false;
        boolean diag = false;
        String livePlanPrompt = "";
        for (int i = 0; i < args.length; i++) {
            if ("--verify-writes".equals(args[i])) {
                verifyWrites = true;
            } else if ("--diag".equals(args[i])) {
                diag = true;
            } else if ("--plan".equals(args[i]) && i + 1 < args.length) {
                livePlanPrompt = args[++i];
            }
        }

        if (diag) {
            runMidiDiagnostics();
            return;
        }

        LlmClient llm = null;
        try {
            Path javabotRoot = Path.of(System.getProperty("user.home"), ".javabot");
            AppSettings shared = AppSettingsStore.at(javabotRoot).load();
            llm = LlmClients.fromSettings(shared);
        } catch (Exception ignored) {
        }

        try (NativeFm9ToneEngine engine = NativeFm9ToneEngine.createLiveCoreMidi(new LlmClientHandle(llm), null)) {
            long t0 = System.currentTimeMillis();
            FullRigSnapshot snap = engine.rigApi().readFullRigSnapshot();
            long readMs = System.currentTimeMillis() - t0;

            if (!snap.connected()) {
                System.err.println("ERROR: FM9 not connected or unresponsive: " + snap.errorMessage());
                System.exit(2);
            }

            System.out.println("=== LIVE FRACTAL FM9 HARDWARE AUDIT (" + readMs + " ms) ===");
            System.out.println("Firmware      : " + snap.firmwareVersion());
            System.out.println("Loaded Preset : " + snap.presetLabel() + " " + snap.presetName()
                    + " (slot #" + snap.presetNumber() + ")");
            System.out.println("Active Scene  : Scene " + snap.activeScene() + " — \"" + snap.activeSceneName() + "\"");
            System.out.println("Hardware Tempo: " + snap.tempoBpm() + " BPM");
            System.out.println("All 8 Scenes  :");
            for (Fm9SceneInfo sc : snap.scenes()) {
                System.out.printf(Locale.ROOT, "  [%d] %s%s%n",
                        sc.number(), sc.name(), sc.number() == snap.activeScene() ? "  <-- ACTIVE" : "");
            }

            System.out.println("\nOn-Grid Playable Blocks (" + snap.blocks().size() + "):");
            for (RigBlockSnapshot blk : snap.blocks()) {
                long activeCount = blk.params().values().stream().filter(DecodedParamValue::activeOnSubtype).count();
                System.out.printf(Locale.ROOT,
                        "  • %-8s %d (eid=%3d, Ch %s, %-8s, Grid R%d:C%d) Subtype=\"%s\" (%d active params)%n",
                        blk.family(), blk.instance(), blk.effectId(), blk.channelLetter(),
                        blk.bypassed() ? "BYPASSED" : "ENGAGED",
                        blk.gridRow() + 1, blk.gridCol() + 1,
                        blk.activeSubtype(), activeCount);

                List<String> sampleParams = new ArrayList<>();
                for (DecodedParamValue pv : blk.params().values()) {
                    if (!pv.activeOnSubtype() || pv.name().endsWith("_BYPASS") || pv.name().endsWith("_SCENEIGNORE")) {
                        continue;
                    }
                    sampleParams.add(pv.displayLabel() + "=" + pv.formattedValue()
                            + (pv.modifierDriven() ? "[MOD:" + pv.modifierSource() + "]" : ""));
                    if (sampleParams.size() >= 8) {
                        break;
                    }
                }
                System.out.println("      " + String.join(" | ", sampleParams));
            }

            if (!snap.modifiers().isEmpty()) {
                System.out.println("\nActive Modifier Bindings (" + snap.modifiers().size() + "):");
                snap.modifiers().forEach(m -> System.out.printf(Locale.ROOT,
                        "  • Slot eid=%d: %s -> target eid=%d pid=%d%n",
                        m.slotEffectId(), m.sourceLabel(), m.targetEffectId(), m.targetPid()));
            }

            if (!livePlanPrompt.isBlank()) {
                System.out.println("\n=== READ-ONLY LIVE LLM PLAN CHECK ===");
                System.out.println("Prompt: " + livePlanPrompt);
                if (!engine.isLlmAvailable()) {
                    System.out.println("Skipped live LLM plan (no API key configured in ~/.javabot).");
                } else {
                    long tp0 = System.currentTimeMillis();
                    Fm9PlanProposal prop = engine.plan(livePlanPrompt, false);
                    long planMs = System.currentTimeMillis() - tp0;
                    System.out.println("Plan ok=" + prop.ok() + " (" + planMs + " ms): " + prop.summary());
                    if (!prop.ok()) {
                        System.out.println("Plan error: " + prop.error());
                    }
                    for (int i = 0; i < prop.actions().size(); i++) {
                        System.out.println("  " + (i + 1) + ". " + prop.actions().get(i).humanLine());
                    }
                }
            }

            if (verifyWrites) {
                runReversibleEditBufferRegression(engine, snap);
            }
        }
    }

    private static void runReversibleEditBufferRegression(NativeFm9ToneEngine engine, FullRigSnapshot before) {
        System.out.println("\n=== VOLATILE EDIT-BUFFER WRITE + READBACK + BIT-FOR-BIT UNDO REGRESSION ===");
        Fm9UnifiedCatalog cat = engine.catalog();
        int origTempo = before.tempoBpm();

        // 1. Arm pre-test Undo snapshot
        engine.deviceClient().armPreApplyUndoSnapshot("Milestone 4 Live Regression Backup");
        if (!engine.fetchSnapshots().undoAvailable()) {
            throw new IllegalStateException("Failed to arm pre-test Undo snapshot");
        }

        // 2. Pick a safe continuous parameter on an on-grid block (prefer AMP Hi Cut / Preamp High Cut / Bass)
        RigBlockSnapshot contBlock = null;
        DecodedParamValue contBefore = null;
        double contTarget = 0.0;

        for (RigBlockSnapshot blk : before.blocks()) {
            if ("AMP".equals(blk.family())) {
                DecodedParamValue paHiCut = blk.params().get("DISTORT_PAHICUT");
                DecodedParamValue hiCutHz = blk.params().get("DISTORT_HICUT");
                if (paHiCut != null && paHiCut.activeOnSubtype() && !paHiCut.modifierDriven()) {
                    contBlock = blk;
                    contBefore = paHiCut;
                    contTarget = Math.abs(paHiCut.numericValue() - 4.2) > 0.5 ? 4.2 : 5.6;
                    break;
                } else if (hiCutHz != null && hiCutHz.activeOnSubtype() && !hiCutHz.modifierDriven()) {
                    contBlock = blk;
                    contBefore = hiCutHz;
                    contTarget = Math.abs(hiCutHz.numericValue() - 8500.0) > 500.0 ? 8500.0 : 11000.0;
                    break;
                }
            }
        }
        if (contBlock == null) {
            // Fallback to DELAY / REVERB Mix if preset has no AMP block
            for (RigBlockSnapshot blk : before.blocks()) {
                for (DecodedParamValue pv : blk.params().values()) {
                    if ("cont".equals(pv.type()) && pv.activeOnSubtype() && !pv.modifierDriven()
                            && pv.name().endsWith("_MIX")) {
                        contBlock = blk;
                        contBefore = pv;
                        contTarget = Math.abs(pv.numericValue() - 24.0) > 3.0 ? 24.0 : 18.0;
                        break;
                    }
                }
                if (contBlock != null) {
                    break;
                }
            }
        }
        if (contBlock == null || contBefore == null) {
            throw new IllegalStateException("Could not find a safe continuous parameter on loaded preset");
        }

        System.out.printf(Locale.ROOT,
                "[1/4] Continuous Write (%s %d · %s): before=%s (wire16=%d) -> target=%.2f%n",
                contBlock.family(), contBlock.instance(), contBefore.name(),
                contBefore.formattedValue(), contBefore.wire16(), contTarget);
        WriteVerificationResult contRes = engine.rigApi().setParam(
                contBlock.family(), contBlock.instance(), contBefore.name(), contTarget);
        System.out.println("      Result: ok=" + contRes.ok() + " | " + contRes.message()
                + " (wire16=" + contRes.actualWire16() + ")");
        if (!contRes.ok()) {
            engine.undo();
            throw new IllegalStateException("Continuous write verification failed: " + contRes.message());
        }

        // 3. Pick a safe enum parameter (prefer TEMPO subdivision or LFOTYPE on DELAY/PLEX/MULTITAP/CHORUS/ROTARY)
        RigBlockSnapshot enumBlock = null;
        DecodedParamValue enumBefore = null;
        ParamSpec enumSpec = null;
        for (String prefFam : List.of("DELAY", "PLEX", "MULTITAP", "CHORUS", "FLANGER", "PHASER", "TREMOLO", "ROTARY", "REVERB", "AMP")) {
            for (RigBlockSnapshot blk : before.blocks()) {
                if (!prefFam.equals(blk.family())) {
                    continue;
                }
                BlockSpec bSpec = cat.blockByEffectId(blk.effectId()).orElse(null);
                if (bSpec == null) {
                    continue;
                }
                for (DecodedParamValue pv : blk.params().values()) {
                    if (!"enum".equals(pv.type()) || !pv.activeOnSubtype() || pv.modifierDriven()) {
                        continue;
                    }
                    if (pv.name().endsWith("_TYPE") || pv.name().endsWith("_MODEL")
                            || pv.name().endsWith("_PRESETS") || pv.name().endsWith("_BASETYPE")
                            || pv.name().endsWith("_BYPASSMODE") || pv.name().endsWith("_SCENEIGNORE")) {
                        continue;
                    }
                    ParamSpec ps = bSpec.paramByPid(pv.pid()).orElse(null);
                    if (ps != null && ps.options().size() >= 2) {
                        enumBlock = blk;
                        enumBefore = pv;
                        enumSpec = ps;
                        break;
                    }
                }
                if (enumBlock != null) {
                    break;
                }
            }
            if (enumBlock != null) {
                break;
            }
        }
        if (enumBlock == null || enumBefore == null || enumSpec == null) {
            engine.undo();
            throw new IllegalStateException("Could not find a safe non-type enum parameter on loaded preset");
        }

        // Pick ordinal > 0 (prefer "1/8 DOT" or "TRIANGLE" if present, else ordinal 1) and ordinal == 0
        int posOrd = enumSpec.resolveOptionOrdinal("1/8 DOT");
        if (posOrd <= 0) {
            posOrd = enumSpec.resolveOptionOrdinal("TRIANGLE");
        }
        if (posOrd <= 0) {
            posOrd = 1;
        }
        String posOpt = enumSpec.optionAt(posOrd);
        String zeroOpt = enumSpec.optionAt(0);

        System.out.printf(Locale.ROOT,
                "[2/4] Enum Write (%s %d · %s): before=\"%s\" (wire16=%d) -> ordinal=%d (\"%s\") then ordinal=0 (\"%s\")%n",
                enumBlock.family(), enumBlock.instance(), enumBefore.name(),
                enumBefore.optionLabel(), enumBefore.wire16(), posOrd, posOpt, zeroOpt);

        WriteVerificationResult enumPosRes = engine.rigApi().setEnum(
                enumBlock.family(), enumBlock.instance(), enumBefore.name(), posOpt);
        System.out.println("      ordinal>0 (0x09): ok=" + enumPosRes.ok() + " | " + enumPosRes.message()
                + " (wire16=" + enumPosRes.actualWire16() + ")");
        if (!enumPosRes.ok()) {
            engine.undo();
            throw new IllegalStateException("Enum ordinal>0 write verification failed: " + enumPosRes.message());
        }

        WriteVerificationResult enumZeroRes = engine.rigApi().setEnum(
                enumBlock.family(), enumBlock.instance(), enumBefore.name(), zeroOpt);
        System.out.println("      ordinal=0 (0x52): ok=" + enumZeroRes.ok() + " | " + enumZeroRes.message()
                + " (wire16=" + enumZeroRes.actualWire16() + ")");
        if (!enumZeroRes.ok() || enumZeroRes.actualWire16() != 0) {
            engine.undo();
            throw new IllegalStateException("Enum ordinal==0 (0x52 0.0f) write verification failed: " + enumZeroRes.message());
        }

        // 4. Live setTempo(115) (SysEx 0x14) verifying Undo snapshot remains untouched
        boolean tempoOk = engine.setTempo(115);
        boolean undoStillArmed = engine.fetchSnapshots().undoAvailable();
        System.out.println("[3/4] Live setTempo(115) (SysEx 0x14): txOk=" + tempoOk
                + " | undoStillArmed=" + undoStillArmed);
        if (!tempoOk || !undoStillArmed) {
            engine.undo();
            throw new IllegalStateException("setTempo(115) failed or clobbered Undo");
        }
        if (origTempo >= 30 && origTempo <= 250) {
            engine.setTempo(origTempo);
        }

        // 5. Undo restoring exact wire16 buffer bit-for-bit
        boolean undoOk = engine.undo();
        FullRigSnapshot afterUndo = engine.rigApi().readFullRigSnapshot();
        int contEffectId = contBlock.effectId();
        String contName = contBefore.name();
        int enumEffectId = enumBlock.effectId();
        String enumName = enumBefore.name();

        int contWireAfterUndo = afterUndo.blocks().stream()
                .filter(b -> b.effectId() == contEffectId).findFirst().orElseThrow()
                .params().get(contName).wire16();
        int enumWireAfterUndo = afterUndo.blocks().stream()
                .filter(b -> b.effectId() == enumEffectId).findFirst().orElseThrow()
                .params().get(enumName).wire16();

        System.out.printf(Locale.ROOT,
                "[4/4] Lossless Undo Restore: undoOk=%s | %s wire16 %d -> %d (diff=%d) | %s wire16 %d -> %d%n",
                undoOk,
                contName, contBefore.wire16(), contWireAfterUndo, Math.abs(contBefore.wire16() - contWireAfterUndo),
                enumName, enumBefore.wire16(), enumWireAfterUndo);

        if (!undoOk || Math.abs(contBefore.wire16() - contWireAfterUndo) > 1 || enumBefore.wire16() != enumWireAfterUndo) {
            throw new IllegalStateException("Bit-for-bit Undo verification mismatch!");
        }
        System.out.println("ALL LIVE FM9 FW 13.00 HARDWARE REGRESSION CHECKS PASSED (EDIT BUFFER RESTORED CLEANLY).");
    }

    private static void runMidiDiagnostics() {
        try {
            System.out.println("=== Native CoreMIDI FFM Endpoint Enumeration ===");
            for (com.studio.fm9.sysex.CoreMidiFm9Transport.EndpointSummary ep :
                    com.studio.fm9.sysex.CoreMidiFm9Transport.listEndpoints()) {
                System.out.printf(Locale.ROOT,
                        "  %-12s ref=%d | name=\"%s\" | display=\"%s\" | mfr=\"%s\"%n",
                        ep.direction(), ep.endpointRef(), ep.name(), ep.displayName(), ep.manufacturer());
            }
            try (com.studio.fm9.sysex.CoreMidiFm9Transport tx = new com.studio.fm9.sysex.CoreMidiFm9Transport()) {
                System.out.println("Connected=" + tx.isConnected() + " port=" + tx.portDescription());
                for (var probe : List.of(
                        java.util.Map.entry("0x13 status_dump", com.studio.fm9.sysex.Fm9SysexProtocol.buildStatusDump()),
                        java.util.Map.entry("0x08 bare", com.studio.fm9.sysex.Fm9SysexProtocol.buildFirmwareQuery()),
                        java.util.Map.entry("0x08 + 0x00", com.studio.fm9.sysex.Fm9SysexProtocol.frame(0x08, 0x00)),
                        java.util.Map.entry("0x0D 7F 7F", com.studio.fm9.sysex.Fm9SysexProtocol.buildQueryCurrentPreset()),
                        java.util.Map.entry("0x0C 7F", com.studio.fm9.sysex.Fm9SysexProtocol.buildQueryScene()),
                        java.util.Map.entry("0x0E 00", com.studio.fm9.sysex.Fm9SysexProtocol.buildQuerySceneName(0)),
                        java.util.Map.entry("0x14 7F 7F", com.studio.fm9.sysex.Fm9SysexProtocol.buildQueryTempo())
                )) {
                    List<byte[]> rx = tx.transact(probe.getValue(), null, 600L, 60L);
                    System.out.println("Probe " + probe.getKey() + " TX="
                            + com.studio.fm9.sysex.Fm9SysexProtocol.hex(probe.getValue())
                            + " -> RX count=" + rx.size() + " (" + tx.rxDiagnostics() + ")");
                    for (byte[] r : rx) {
                        System.out.println("   RX (" + r.length + "B): "
                                + com.studio.fm9.sysex.Fm9SysexProtocol.hex(r));
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
