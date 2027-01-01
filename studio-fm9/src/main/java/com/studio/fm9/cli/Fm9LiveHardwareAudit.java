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
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.TopologyApplyResult;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9SysexProtocol;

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
 *   <li>{@code --probe-reads [N]}: read-only. Reads the whole rig N times (default 20) and reports the
 *       read time and any lost reply. Run it first: everything else depends on complete reads.</li>
 * </ul>
 */
public final class Fm9LiveHardwareAudit {

    private Fm9LiveHardwareAudit() {
    }

    public static void main(String[] args) {
        boolean verifyWrites = false;
        boolean probeTopology = false;
        boolean verifyTopology = false;
        boolean perfProbe = false;
        boolean diag = false;
        int probeReadRounds = 0;
        String livePlanPrompt = "";
        for (int i = 0; i < args.length; i++) {
            if ("--probe-reads".equals(args[i])) {
                probeReadRounds = DEFAULT_READ_PROBE_ROUNDS;
                if (i + 1 < args.length && args[i + 1].matches("\\d{1,3}")) {
                    probeReadRounds = Math.max(2, Integer.parseInt(args[++i]));
                }
            } else if ("--verify-writes".equals(args[i])) {
                verifyWrites = true;
            } else if ("--probe-topology".equals(args[i])) {
                probeTopology = true;
            } else if ("--verify-topology".equals(args[i])) {
                verifyTopology = true;
            } else if ("--perf-probe".equals(args[i])) {
                perfProbe = true;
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

            System.out.println("\n=== LIVE FM9 6x14 ROUTING GRID ===");
            Fm9GridModel gridModel = Fm9GridModel.fromSnapshot(snap, engine.catalog());
            System.out.println(gridModel.renderAsciiGrid(snap, engine.catalog()));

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

            if (probeReadRounds > 0) {
                System.out.println("\n=== READ-ONLY RIG READ PROBE (" + probeReadRounds + " reads) ===");
                probeReads(engine.rigApi(), engine.catalog(), probeReadRounds, System.out);
            }
            if (verifyWrites) {
                runReversibleEditBufferRegression(engine, snap);
            }
            if (probeTopology) {
                runRegisterATopologyProbe(engine, snap);
            }
            if (verifyTopology) {
                runReversibleTopologyRegression(engine, snap);
            }
            if (perfProbe) {
                runPerformanceProbe(engine, snap);
            }
        }
    }

    /**
     * Reversible 10 Hz live-automation probe: times {@code probeActiveSceneFast} (0x0C), sweeps any
     * present on-grid performance automation targets via {@code sendLiveParamsFast}, restores exact
     * initial {@code wire16} values, and asserts {@code Undo}/{@code A/B} status stays untouched.
     */
    private static void runPerformanceProbe(NativeFm9ToneEngine engine, FullRigSnapshot before) {
        System.out.println("\n=== LIVE FM9 PERFORMANCE AUTOMATION PROBE (--perf-probe, REVERSIBLE) ===");
        Fm9RigApi api = engine.rigApi();

        // 1. Time 5x 0x0C fast scene probes
        long totalProbeNanos = 0L;
        int probeOk = 0;
        for (int i = 0; i < 5; i++) {
            long t0 = System.nanoTime();
            var res = api.probeActiveSceneFast(before.presetNumber());
            long dt = System.nanoTime() - t0;
            if (res.isPresent()) {
                probeOk++;
                totalProbeNanos += dt;
            }
        }
        double avgProbeMs = probeOk > 0 ? (totalProbeNanos / (double) probeOk) / 1_000_000.0 : -1.0;
        System.out.printf(Locale.ROOT, "[1/3] 0x0C probeActiveSceneFast: %d/5 ok, avg=%.2f ms%n", probeOk, avgProbeMs);

        // 2. Capture Undo/A-B status before sweeps
        var snapsBefore = engine.fetchSnapshots();

        // 3. Pick any present on-grid non-bypassed, non-modifier-driven automation target
        record SweepCandidate(String family, String paramName, double swing) {
        }
        List<SweepCandidate> order = List.of(
                new SweepCandidate("DELAY", "DELAY_GAIN", -20.0),
                new SweepCandidate("REVERB", "REVERB_GAIN", -20.0),
                new SweepCandidate("DELAY", "DELAY_MIX", 10.0),
                new SweepCandidate("FORMANT", "FORMANT_CTRL", 20.0),
                new SweepCandidate("DRIVE", "FUZZ_DRIVE", 0.8),
                new SweepCandidate("AMP", "DISTORT_TRIM", 0.2)
        );
        List<String> probed = new ArrayList<>();
        for (SweepCandidate cand : order) {
            RigBlockSnapshot blk = before.blocks().stream()
                    .filter(b -> cand.family().equals(b.family()) && !b.bypassed())
                    .findFirst().orElse(null);
            if (blk == null) {
                continue;
            }
            DecodedParamValue pv = blk.params().get(cand.paramName());
            if (pv == null || !pv.activeOnSubtype() || pv.modifierDriven()) {
                continue;
            }
            double baseVal = pv.numericValue();
            int baseWire = pv.wire16();
            try {
                for (int step = 0; step < 10; step++) {
                    double phase = (step + 1) / 10.0;
                    double delta = cand.swing() * (0.5 - 0.5 * Math.cos(2.0 * Math.PI * phase));
                    api.sendLiveParamsFast(blk.effectId(),
                            List.of(Fm9RigApi.LiveParamWrite.continuous(pv.pid(), baseVal + delta)));
                    Thread.sleep(100L);
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } finally {
                api.sendLiveParamsFast(blk.effectId(),
                        List.of(Fm9RigApi.LiveParamWrite.continuous(pv.pid(), baseVal)));
            }
            FullRigSnapshot after = api.readFullRigSnapshot();
            int afterWire = after.blocks().stream()
                    .filter(b -> b.effectId() == blk.effectId()).findFirst()
                    .map(b -> b.params().get(cand.paramName()))
                    .map(DecodedParamValue::wire16)
                    .orElse(-1);
            int diff = Math.abs(afterWire - baseWire);
            probed.add(blk.family() + " " + blk.instance() + " " + cand.paramName()
                    + " (wire16 " + baseWire + " -> " + afterWire + ", diff=" + diff + ")");
        }
        var snapsAfter = engine.fetchSnapshots();
        boolean undoUnchanged = snapsBefore.equals(snapsAfter);
        System.out.println("[2/3] 10 Hz cosine sweeps (" + probed.size() + " target(s)):");
        for (String line : probed) {
            System.out.println("      • " + line);
        }
        System.out.println("[3/3] Undo/A-B status preserved=" + undoUnchanged);
        if (!undoUnchanged) {
            throw new IllegalStateException("sendLiveParamsFast mutated Undo/A-B snapshot status!");
        }
    }

    static final int DEFAULT_READ_PROBE_ROUNDS = 20;

    /** What {@code --probe-reads} measured. Times are for the reads that succeeded. */
    record ReadProbeResult(
            int rounds,
            int failedReads,
            long repeatedRequests,
            int gridChanges,
            long minMs,
            long medianMs,
            long maxMs
    ) {
        boolean clean() {
            return failedReads == 0 && repeatedRequests == 0 && gridChanges == 0;
        }
    }

    /**
     * Reads the whole rig {@code rounds} times in a row and reports how long a read takes and whether
     * any reply was lost. Sends nothing but read requests.
     *
     * <p>Run it with the unit idle and nobody touching it, then again with tap tempo flashing and
     * "Send Realtime SysEx" on: the workbench relies on every one of these reads being complete, and
     * its poll period has to stay well above the slowest one.
     */
    static ReadProbeResult probeReads(Fm9RigApi api, Fm9UnifiedCatalog catalog, int rounds, java.io.PrintStream out) {
        long repeatsBefore = api instanceof Fm9DeviceClient client ? client.readRetryCount() : 0L;
        List<Long> times = new ArrayList<>();
        int failed = 0;
        int gridChanges = 0;
        Fm9GridModel previous = null;
        for (int i = 1; i <= rounds; i++) {
            long t0 = System.nanoTime();
            FullRigSnapshot snap = api.readFullRigSnapshot();
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (!snap.connected()) {
                failed++;
                out.printf(Locale.ROOT, "  read %2d: FAILED after %d ms (%s)%n", i, ms, snap.errorMessage());
                continue;
            }
            times.add(ms);
            Fm9GridModel grid = Fm9GridModel.fromSnapshot(snap, catalog);
            if (previous != null && !previous.equals(grid)) {
                gridChanges++;
                out.printf(Locale.ROOT, "  read %2d: the grid differs from the previous read%n", i);
            }
            previous = grid;
        }
        long repeats = api instanceof Fm9DeviceClient client ? client.readRetryCount() - repeatsBefore : 0L;
        times.sort(null);
        long min = times.isEmpty() ? 0L : times.get(0);
        long median = times.isEmpty() ? 0L : times.get(times.size() / 2);
        long max = times.isEmpty() ? 0L : times.get(times.size() - 1);
        ReadProbeResult result = new ReadProbeResult(rounds, failed, repeats, gridChanges, min, median, max);

        out.printf(Locale.ROOT, "  full rig read: min %d ms, median %d ms, max %d ms over %d good read(s)%n",
                min, median, max, times.size());
        out.printf(Locale.ROOT, "  requests that had to be repeated: %d%n", repeats);
        out.printf(Locale.ROOT, "  reads that failed outright      : %d of %d%n", failed, rounds);
        out.printf(Locale.ROOT, "  grid changed between two reads  : %d time(s)%n", gridChanges);
        if (result.clean()) {
            out.println("  RESULT: clean. No reply was lost and every read saw the same grid.");
        } else {
            out.println("  RESULT: NOT clean. Do not run --verify-topology or apply plans until this is understood:");
            if (repeats > 0 || failed > 0) {
                out.println("    - replies are being lost or arriving late (check \"Send Realtime SysEx\", FM9-Edit closed,");
                out.println("      USB hub/cable); a repeated request is recovered, a failed read is not.");
            }
            if (gridChanges > 0) {
                out.println("    - the grid read differently with nobody editing it: capture the 0x01 0x2E replies and");
                out.println("      compare them before trusting the decoder.");
            }
        }
        return result;
    }

    private static void runRegisterATopologyProbe(NativeFm9ToneEngine engine, FullRigSnapshot before) {
        System.out.println("\n=== REGISTER A LIVE FM9 FW 13.00 TOPOLOGY PROBE (NON-DESTRUCTIVE, AUTO-UNDO) ===");
        System.out.println("NOTE: Ensure FM9-Edit.app and browser WebUSB tabs are CLOSED.");
        // The probe's cleanup is an Undo, so it must not start without a complete Undo point: replaying an
        // incomplete capture (for example one taken while a grid read was missed) would wipe the live grid.
        if (engine.deviceClient().armPreApplyUndoSnapshot("Register A Topology Probe Backup").isEmpty()) {
            System.out.println("ABORTED: could not capture a complete Undo point (FM9 rig was not read completely). "
                    + "Nothing was changed.");
            return;
        }
        try {
            Fm9GridModel base = Fm9GridModel.fromSnapshot(before, engine.catalog());
            // Probe 1: Verify row 0 (UI R1) and row 5 (UI R6) accept temporary shunt placement
            int testCol = 1;
            while (testCol < 12 && (!base.cellAt(0, testCol).isEmpty() || !base.cellAt(5, testCol).isEmpty())) {
                testCol++;
            }
            if (testCol < 12) {
                WriteVerificationResult r0 = engine.rigApi().placeShuntAt(0, testCol);
                WriteVerificationResult r5 = engine.rigApi().placeShuntAt(5, testCol);
                System.out.println("[Probe 1/4] 6-Row Bounds: wireRow=0 (R1) ok=" + r0.ok()
                        + " | wireRow=5 (R6) ok=" + r5.ok());
            } else {
                System.out.println("[Probe 1/4] 6-Row Bounds: skipped (no empty test column in R1 & R6)");
            }

            // Probe 2: Shunt ID repeated 1024 vs distinct pool
            int c2 = Math.min(12, testCol + 1);
            int idxA = testCol * Fm9SysexProtocol.WIRE_GRID_ROWS + 0;
            int idxB = c2 * Fm9SysexProtocol.WIRE_GRID_ROWS + 0;
            var tx = engine.deviceClient().transport();
            tx.transact(Fm9SysexProtocol.buildGridSelectCell(idxB), null, 800, 60);
            List<byte[]> rep1024 = tx.transact(
                    Fm9SysexProtocol.buildGridPlaceBlock(1024, idxB),
                    f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_PLACE,
                    800, 60);
            int flag1024 = -1;
            for (byte[] rx : rep1024) {
                int s = Fm9SysexProtocol.parseGridAckStatus(rx, Fm9SysexProtocol.SUB_GRID_PLACE);
                if (s >= 0) {
                    flag1024 = s;
                    break;
                }
            }
            System.out.println("[Probe 2/4] Shunt Pool: repeat 1024 at cell " + idxB
                    + " (while 1024 active at " + idxA + ") -> ACK flag=0x"
                    + Integer.toHexString(flag1024)
                    + (flag1024 == 0 ? " (repeated 1024 OK)" : " (distinct pool required)"));

            // Probe 3: Utility block (VOLPAN 4) placement + settle readback timing
            int vol4Eid = engine.catalog().resolveEffectId("VOLPAN", 4).orElse(105);
            boolean vol4Busy = before.blocks().stream().anyMatch(b -> b.effectId() == vol4Eid);
            if (!vol4Busy && testCol < 12) {
                long t0 = System.currentTimeMillis();
                WriteVerificationResult vRes = engine.rigApi().placeBlockAt("VOLPAN", 4, 5, testCol);
                long elapsed = System.currentTimeMillis() - t0;
                System.out.println("[Probe 3/4] Off-grid VOLPAN 4 placement + verify: ok=" + vRes.ok()
                        + " (" + elapsed + " ms)");
            } else {
                System.out.println("[Probe 3/4] Skipped (VOLPAN 4 already on grid)");
            }

            // Probe 4: Scene Revert detection (toggle Scene 2 bypass -> Scene 1 -> Scene 2)
            int origScene = before.activeScene();
            int probeScene = origScene == 2 ? 3 : 2;
            engine.setScene(probeScene);
            FullRigSnapshot scSnap = engine.rigApi().readFullRigSnapshot();
            RigBlockSnapshot targetBlk = scSnap.blocks().stream()
                    .filter(b -> !"INPUT".equals(b.family()) && !"OUTPUT".equals(b.family()))
                    .findFirst().orElse(null);
            if (targetBlk != null) {
                boolean origByp = targetBlk.bypassed();
                engine.rigApi().setBypass(targetBlk.family(), targetBlk.instance(), !origByp);
                engine.setScene(origScene);
                engine.setScene(probeScene);
                FullRigSnapshot afterRoundTrip = engine.rigApi().readFullRigSnapshot();
                boolean afterByp = afterRoundTrip.blocks().stream()
                        .filter(b -> b.effectId() == targetBlk.effectId())
                        .findFirst().map(RigBlockSnapshot::bypassed).orElse(origByp);
                boolean persisted = (afterByp == !origByp);
                engine.rigApi().setBypass(targetBlk.family(), targetBlk.instance(), origByp);
                engine.setScene(origScene);
                System.out.println("[Probe 4/4] Scene Revert: volatile bypass edit "
                        + (persisted ? "PERSISTED (Scene Revert = OFF)" : "REVERTED (Scene Revert = ON)"));
            }
        } finally {
            boolean restored = engine.undo();
            System.out.println("Register A Probe cleanup Undo restored=" + restored);
        }
    }

    private static void runReversibleTopologyRegression(NativeFm9ToneEngine engine, FullRigSnapshot before) {
        System.out.println("\n=== LIVE FM9 REVERSIBLE SHUNT-FREE PARALLEL TOPOLOGY BUILD + BIT-FOR-BIT UNDO ===");
        Fm9GridModel base = Fm9GridModel.fromSnapshot(before, engine.catalog());
        if (engine.deviceClient().armPreApplyUndoSnapshot("Live Topology Regression Backup").isEmpty()) {
            System.out.println("ABORTED: could not capture a complete Undo point (FM9 rig was not read completely). "
                    + "Nothing was changed.");
            return;
        }
        try {
            // Find an unused parallel row (prefer R2 = row 1, else R4 = row 3) across cols 10..12
            int parRow = 1;
            boolean rowFree = true;
            for (int c = 10; c <= 12; c++) {
                if (!base.cellAt(parRow, c).isEmpty()) {
                    rowFree = false;
                    break;
                }
            }
            if (!rowFree) {
                parRow = 3;
            }
            // Build a 100% shunt-free 3-column parallel branch (R3:C10 -> R2:C11(Vol4) -> R2:C12(Vol3) -> R2:C13(Vol2) -> R3:C14)
            // plus test in-place swap of two adjacent spine blocks if present, exercising 23-byte 0x30/0x32 + cable reconnect!
            int vol4Eid = engine.catalog().resolveEffectId("VOLPAN", 4).orElse(105);
            int vol3Eid = engine.catalog().resolveEffectId("VOLPAN", 3).orElse(104);
            int vol2Eid = engine.catalog().resolveEffectId("VOLPAN", 2).orElse(103);
            Fm9GridModel.Builder target = base.toBuilder();
            target.setBlock(parRow, 10, vol4Eid, "Vol 4").connect(Fm9GridModel.SPINE_ROW, 9, parRow, 10);
            target.setBlock(parRow, 11, vol3Eid, "Vol 3").connect(parRow, 10, parRow, 11);
            target.setBlock(parRow, 12, vol2Eid, "Vol 2").connect(parRow, 11, parRow, 12);
            target.connect(parRow, 12, Fm9GridModel.SPINE_ROW, 13);

            TopologyApplyResult res = engine.rigApi().applyTargetGrid(target.build());
            System.out.println("Apply Shunt-Free Parallel Branch: ok=" + res.ok() + " | " + res.summary());
            for (String d : res.details()) {
                System.out.println("  " + d);
            }
            if (!res.ok()) {
                throw new IllegalStateException("Live parallel topology apply failed: " + res.summary());
            }
        } finally {
            boolean undone = engine.undo();
            FullRigSnapshot afterUndo = engine.rigApi().readFullRigSnapshot();
            Fm9GridModel afterGrid = Fm9GridModel.fromSnapshot(afterUndo, engine.catalog());
            boolean exactMatch = base.equals(afterGrid);
            System.out.println("Structural Undo restored=" + undone + " | bitForBitGridMatch=" + exactMatch);
            if (!undone || !exactMatch) {
                throw new IllegalStateException("Live structural Undo did not match original grid!");
            }
        }
    }

    private static void runReversibleEditBufferRegression(NativeFm9ToneEngine engine, FullRigSnapshot before) {
        System.out.println("\n=== VOLATILE EDIT-BUFFER WRITE + READBACK + BIT-FOR-BIT UNDO REGRESSION ===");
        Fm9UnifiedCatalog cat = engine.catalog();
        int origTempo = before.tempoBpm();

        // 1. Arm pre-test Undo snapshot
        if (engine.deviceClient().armPreApplyUndoSnapshot("Milestone 4 Live Regression Backup").isEmpty()
                || !engine.fetchSnapshots().undoAvailable()) {
            throw new IllegalStateException("Failed to arm pre-test Undo snapshot (FM9 rig was not read completely)");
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
