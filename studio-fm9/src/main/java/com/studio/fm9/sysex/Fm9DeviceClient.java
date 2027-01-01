package com.studio.fm9.sysex;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.grid.Fm9GridLayoutSolver;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.SolveResult;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.CableEdge;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.BlockDiff;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.DiffKind;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.ShuntDiff;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.WireCableOp;
import com.studio.fm9.sysex.Fm9SysexProtocol.BulkDumpResult;
import com.studio.fm9.sysex.Fm9SysexProtocol.PresetInfo;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;
import com.studio.fm9.sysex.Fm9SysexProtocol.SceneNameInfo;
import com.studio.fm9.sysex.Fm9SysexProtocol.StatusRow;

/**
 * Hardware-verified pure-Java FM9 device client implementing {@link Fm9RigApi}:
 * <ul>
 *   <li>Full-rig {@code 0x1F} bulk-read decoding across all active blocks + 32 modifier slots,</li>
 *   <li>Batched same-block writes + post-settle single {@code 0x1F} readback verification
 *       (with 1 automatic straggler retry),</li>
 *   <li>Lossless raw-{@code wire16} volatile edit-buffer {@code Undo} &amp; {@code A/B} snapshots
 *       (never clobbered by {@link #setTempo(int)} or {@link #setScene(int)}).</li>
 * </ul>
 */
public final class Fm9DeviceClient implements Fm9RigApi {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9DeviceClient.class);
    private static final long REPLY_TIMEOUT_MS = 1200L;
    private static final long QUIET_TIMEOUT_MS = 90L;
    private static final long SNAPSHOT_CACHE_TTL_NANOS = 2_500_000_000L;

    /**
     * Reads that everything else is built on (preset, scene, block status, routing grid) are tried
     * this many times before the rig is reported as unreadable. A missing reply must never be
     * mistaken for "empty": an unread grid looks exactly like a grid with nothing on it.
     */
    private static final int CRITICAL_READ_ATTEMPTS = 3;
    private static final long CRITICAL_READ_BACKOFF_MS = 60L;

    /** {@code 0x01 0x32} ACK flag values, plus a local marker for "no ACK frame arrived". */
    private static final int PLACE_ACK_PLACED = 0x00;
    private static final int PLACE_ACK_MISSING = -1;

    public record PendingWriteOp(
            int effectId,
            int pid,
            String paramName,
            boolean discreteOrdinal,
            double targetDisplayValue,
            int targetOrdinal,
            String expectedDescription
    ) {
    }

    private final Fm9MidiTransport transport;
    private final Fm9UnifiedCatalog catalog;
    private final StudioEventBus eventBus;
    private final Object lock = new Object();
    /** Requests that had to be sent again because no usable reply came back. */
    private final java.util.concurrent.atomic.AtomicLong readRetries = new java.util.concurrent.atomic.AtomicLong();

    private FullRigSnapshot cachedRigSnapshot;
    private int lastKnownTempoBpm = 120;
    private int lastObservedScene1To8 = -1;
    private int lastObservedPresetNumber = -1;
    private double lastHardwareCpuPct = -1.0;
    private long lastHardwareCpuNanos = 0L;

    // Volatile edit-buffer snapshot slots (never clobbered by setTempo / setScene)
    private RawEditBufferSnapshot undoSnapshot;
    private RawEditBufferSnapshot slotASnapshot;
    private RawEditBufferSnapshot slotBSnapshot;
    private boolean currentlyOnSlotA = true;
    /** True after an A/B swap failed part-way and could not be rolled back (live state is neither A nor B). */
    private boolean abStateUncertain = false;
    private String lastSnapshotNote = "";

    public Fm9DeviceClient(Fm9MidiTransport transport, Fm9UnifiedCatalog catalog, StudioEventBus eventBus) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.eventBus = eventBus;
    }

    public Fm9MidiTransport transport() {
        return transport;
    }

    public Fm9UnifiedCatalog catalog() {
        return catalog;
    }

    @Override
    public boolean isConnected() {
        return transport.isConnected();
    }

    @Override
    public String queryFirmwareVersion() {
        synchronized (lock) {
            if (!transport.isConnected()) {
                return "";
            }
            for (byte[] req : List.of(
                    Fm9SysexProtocol.buildFirmwareQuery(),
                    Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_FIRMWARE, 0x00))) {
                List<byte[]> r = transport.transact(
                        req,
                        f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_FIRMWARE
                                || Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_NAK,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
                for (byte[] f : r) {
                    if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_FIRMWARE) {
                        return Fm9SysexProtocol.parseFirmwareVersion(f);
                    }
                }
            }
            return "";
        }
    }

    /** Returns a cached rig snapshot if younger than 2.5s, otherwise reads fresh from hardware. */
    public FullRigSnapshot readCachedOrFreshRigSnapshot() {
        synchronized (lock) {
            if (cachedRigSnapshot != null
                    && cachedRigSnapshot.connected()
                    && (System.nanoTime() - cachedRigSnapshot.capturedAtNanos()) < SNAPSHOT_CACHE_TTL_NANOS) {
                return cachedRigSnapshot;
            }
            return readFullRigSnapshot();
        }
    }

    public void invalidateCache() {
        synchronized (lock) {
            cachedRigSnapshot = null;
        }
    }

    @Override
    public FullRigSnapshot readFullRigSnapshot() {
        FullRigSnapshot snap;
        synchronized (lock) {
            if (!transport.isConnected()) {
                cachedRigSnapshot = null;
                return FullRigSnapshot.disconnected(transport.portDescription());
            }
            try {
                String fw = queryFirmwareVersion();
                if (fw.isEmpty()) {
                    cachedRigSnapshot = null;
                    return FullRigSnapshot.disconnected("FM9 did not answer 0x08 firmware query");
                }

                // Preset number + name. Critical: Undo, A/B and staged-plan guards key on the preset
                // number, so a missing reply fails the whole read instead of defaulting to preset 0.
                Optional<PresetInfo> presetOpt = readCurrentPresetLocked();
                if (presetOpt.isEmpty()) {
                    return failedRigReadLocked("the current preset query");
                }
                PresetInfo preset = presetOpt.get();

                // Active scene (0..7 -> 1..8). Critical for the same reason: per-scene channel and
                // bypass writes land in whichever scene is active.
                Optional<byte[]> sceneReply = transactForReplyLocked(
                        Fm9SysexProtocol.buildQueryScene(),
                        x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_SCENE,
                        REPLY_TIMEOUT_MS);
                if (sceneReply.isEmpty()) {
                    return failedRigReadLocked("the active scene query");
                }
                int activeScene0 = Fm9SysexProtocol.parseScene(sceneReply.get());

                // All 8 scene names (cosmetic: a missing reply keeps the "Scene N" placeholder)

                List<Fm9SceneInfo> scenes = new ArrayList<>(8);
                for (int sc = 0; sc < 8; sc++) {
                    String sName = "Scene " + (sc + 1);
                    for (byte[] f : transport.transact(
                            Fm9SysexProtocol.buildQuerySceneName(sc),
                            x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_SCENE_NAME,
                            REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS)) {
                        if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_SCENE_NAME) {
                            SceneNameInfo info = Fm9SysexProtocol.parseSceneName(f);
                            if (!info.name().isEmpty()) {
                                sName = info.name();
                            }
                        }
                    }
                    scenes.add(new Fm9SceneInfo(sc + 1, sName));
                }
                String activeSceneName = scenes.get(Math.clamp(activeScene0, 0, 7)).name();

                // Query current tempo if supported (0x14 7F 7F)
                for (byte[] f : transport.transact(
                        Fm9SysexProtocol.buildQueryTempo(),
                        x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_TEMPO,
                        350L, QUIET_TIMEOUT_MS)) {
                    if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_TEMPO) {
                        int t = Fm9SysexProtocol.parseTempo(f);
                        if (t >= MIN_TEMPO_BPM && t <= MAX_TEMPO_BPM) {
                            lastKnownTempoBpm = t;
                        }
                    }
                }

                // Block status dump (0x13) + routing grid layout (0x01 0x2E). Both are critical and
                // must agree with each other; a missing or inconsistent pair fails the whole read.
                GridRead gridRead = readGridWithStatusLocked();
                if (!gridRead.ok()) {
                    return failedRigReadLocked(gridRead.failure());
                }
                List<StatusRow> statusRows = gridRead.status();
                List<RawGridCell> rawCells = gridRead.cells();

                // Read 32 modifier slots (0x1F on modifier effectIds) to flag modifierDriven params
                List<ModifierBinding> modifiers = readModifierBindingsLocked();
                Map<String, String> modifierByBlockPid = new HashMap<>();
                for (ModifierBinding mb : modifiers) {
                    modifierByBlockPid.put(mb.targetEffectId() + ":" + mb.targetPid(), mb.sourceLabel());
                }

                // Project full 6x14 FM9 grid cells (displayRow == wireRow, preserving 6-bit cable mask)
                Map<Integer, int[]> coordsByEffectId = new HashMap<>();
                List<GridCell> projectedGrid = new ArrayList<>(FM9_GRID_ROWS * FM9_GRID_COLS);
                for (RawGridCell rc : rawCells) {
                    int r = rc.wireRow();
                    int c = rc.col();
                    if (r < 0 || r >= FM9_GRID_ROWS || c < 0 || c >= FM9_GRID_COLS) {
                        continue;
                    }
                    if (rc.effectId() > 0 && !rc.shunt()) {
                        coordsByEffectId.put(rc.effectId(), new int[] {r, c});
                    }
                    String lbl = rc.shunt() ? "Shunt" : labelForEffectId(rc.effectId());
                    projectedGrid.add(new GridCell(r, r, c, rc.effectId(), rc.shunt(), lbl, rc.inRowMask()));
                }

                // Bulk-read every playable block present in statusRows
                List<RigBlockSnapshot> blockSnapshots = new ArrayList<>();
                for (StatusRow sr : statusRows) {
                    Optional<BlockSpec> bOpt = catalog.blockByEffectId(sr.effectId());
                    if (bOpt.isEmpty() || "CONTROLLERS".equals(bOpt.get().family())) {
                        continue;
                    }
                    BlockSpec b = bOpt.get();
                    Optional<BulkDumpResult> dump = bulkReadListedBlockLocked(sr.effectId());
                    if (dump.isEmpty()) {
                        // A block the FM9 itself lists stayed silent. Its parameters are unknown, so the
                        // snapshot could not be used for Undo, A/B or a profile: fail the read as a whole.
                        return failedRigReadLocked("the 0x1F parameter read of " + labelForEffectId(sr.effectId()));
                    }
                    int[] coords = coordsByEffectId.getOrDefault(sr.effectId(), new int[] {-1, -1, -1});
                    blockSnapshots.add(decodeBlockSnapshot(
                            b, sr, dump.get().words(), coords[0], coords[1], modifierByBlockPid));
                }

                // Sort blocks in signal-chain grid order (col ascending, then row ascending)
                blockSnapshots.sort((a, b) -> {
                    int ca = a.gridCol() < 0 ? 999 : a.gridCol();
                    int cb = b.gridCol() < 0 ? 999 : b.gridCol();
                    if (ca != cb) {
                        return Integer.compare(ca, cb);
                    }
                    return Integer.compare(a.gridRow(), b.gridRow());
                });

                double hwCpuPct = readHardwareCpuLocked().orElse(-1.0);

                snap = new FullRigSnapshot(
                        true,
                        fw,
                        preset.presetNumber(),
                        preset.name(),
                        activeScene0 + 1,
                        activeSceneName,
                        scenes,
                        lastKnownTempoBpm,
                        projectedGrid,
                        blockSnapshots,
                        modifiers,
                        System.nanoTime(),
                        "",
                        hwCpuPct
                );
                cachedRigSnapshot = snap;
                lastObservedScene1To8 = snap.activeScene();
                lastObservedPresetNumber = snap.presetNumber();
                dropSnapshotsFromOtherPresetLocked(snap.presetNumber());
            } catch (Exception e) {
                LOG.warn("Failed reading full FM9 rig snapshot: {}", e.getMessage());
                cachedRigSnapshot = null;
                return FullRigSnapshot.disconnected(e.getMessage());
            }
        }

        publishRigStateEvent(snap);
        return snap;
    }

    @Override
    public Optional<Double> readHardwareCpuPct() {
        synchronized (lock) {
            if (!transport.isConnected()) {
                return Optional.empty();
            }
            return readHardwareCpuLocked();
        }
    }

    @Override
    public Optional<Fm9LiveTelemetry> readLiveTelemetry(
            boolean includeInput,
            boolean includeAmpMonitors,
            boolean includeOut2
    ) {
        synchronized (lock) {
            if (!transport.isConnected()) {
                return Optional.empty();
            }
            FullRigSnapshot cached = cachedRigSnapshot;
            int in1Eid = resolveEffectId("INPUT", 1);
            int out1Eid = resolveEffectId("OUTPUT", 1);
            int out2Eid = resolveEffectId("OUTPUT", 2);
            int amp1Eid = resolveEffectId("AMP", 1);

            boolean hasOut2OnGrid = includeOut2 && cached != null && cached.connected()
                    && cached.blocks().stream().anyMatch(b -> b.effectId() == out2Eid);
            boolean hasAmp1OnGrid = includeAmpMonitors && cached != null && cached.connected()
                    && cached.blocks().stream().anyMatch(b -> b.effectId() == amp1Eid);

            long nowNanos = System.nanoTime();
            double cpu;
            if (includeAmpMonitors || lastHardwareCpuPct < 0.0
                    || (nowNanos - lastHardwareCpuNanos) > 400_000_000L) {
                cpu = readHardwareCpuLocked().orElse(-1.0);
                if (cpu >= 0.0) {
                    lastHardwareCpuPct = cpu;
                    lastHardwareCpuNanos = nowNanos;
                }
            } else {
                cpu = lastHardwareCpuPct;
            }
            double in1 = (includeInput && in1Eid > 0)
                    ? readPassiveMeterFloatLocked(in1Eid, Fm9SysexProtocol.IN_LEVEL_PID)
                    : Double.NaN;
            double out1L = out1Eid > 0
                    ? readPassiveMeterFloatLocked(out1Eid, Fm9SysexProtocol.OUT_VU_LEFT_PID)
                    : Double.NaN;
            double out1R = out1Eid > 0
                    ? readPassiveMeterFloatLocked(out1Eid, Fm9SysexProtocol.OUT_VU_RIGHT_PID)
                    : Double.NaN;
            double out2L = hasOut2OnGrid
                    ? readPassiveMeterFloatLocked(out2Eid, Fm9SysexProtocol.OUT_VU_LEFT_PID)
                    : Double.NaN;
            double out2R = hasOut2OnGrid
                    ? readPassiveMeterFloatLocked(out2Eid, Fm9SysexProtocol.OUT_VU_RIGHT_PID)
                    : Double.NaN;
            double vcc = hasAmp1OnGrid
                    ? readPassiveMeterFloatLocked(amp1Eid, Fm9SysexProtocol.AMP_VCCMON_PID)
                    : Double.NaN;
            double gainMon = hasAmp1OnGrid
                    ? readPassiveMeterFloatLocked(amp1Eid, Fm9SysexProtocol.AMP_GAINMON_PID)
                    : Double.NaN;
            double inDyn = hasAmp1OnGrid
                    ? readPassiveMeterFloatLocked(amp1Eid, Fm9SysexProtocol.AMP_INDYNMON_PID)
                    : Double.NaN;
            double vPlate = hasAmp1OnGrid
                    ? readPassiveMeterFloatLocked(amp1Eid, Fm9SysexProtocol.AMP_VPLATEMON_PID)
                    : Double.NaN;

            if (cpu < 0.0 && Double.isNaN(out1L) && Double.isNaN(out1R) && Double.isNaN(in1)) {
                return Optional.empty();
            }
            return Optional.of(new Fm9LiveTelemetry(
                    true, cpu, in1, out1L, out1R, out2L, out2R, vcc, gainMon, inDyn, vPlate,
                    System.nanoTime()));
        }
    }

    private Optional<Double> readHardwareCpuLocked() {
        try {
            List<byte[]> replies = transport.transact(
                    Fm9SysexProtocol.buildCpuRead(),
                    x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_MULTI
                            && Fm9SysexProtocol.subFunctionByte(x) == Fm9SysexProtocol.SUB_CPU_READ,
                    250L,
                    40L);
            for (byte[] f : replies) {
                if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_MULTI
                        && Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_CPU_READ) {
                    return Optional.of(Fm9SysexProtocol.parseCpuRead(f));
                }
            }
        } catch (RuntimeException ignored) {
            // Best-effort: older firmware/mocks without 0x37 fall back cleanly to catalog estimates.
        }
        return Optional.empty();
    }

    private double readPassiveMeterFloatLocked(int effectId, int pid) {
        try {
            List<byte[]> replies = transport.transact(
                    Fm9SysexProtocol.buildDisplayRead(effectId, pid),
                    x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_MULTI
                            && Fm9SysexProtocol.subFunctionByte(x) == Fm9SysexProtocol.SUB_DISPLAY_READ,
                    200L,
                    30L);
            for (byte[] f : replies) {
                if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_MULTI
                        && Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_DISPLAY_READ) {
                    return Fm9SysexProtocol.parseDisplayRead(f).wireFloat();
                }
            }
        } catch (RuntimeException ignored) {
            // Non-fatal: unread channel reports NaN.
        }
        return Double.NaN;
    }

    private int resolveEffectId(String family, int instance) {
        return catalog.block(family)
                .map(b -> b.effectIdForInstance(instance).orElse(-1))
                .orElse(-1);
    }

    // ------------------------------------------------------------------
    // Direct Single-Gesture Hardware Writes (Fm9RigApi)
    // ------------------------------------------------------------------

    @Override
    public WriteVerificationResult setParam(String block, int instance, String param, double displayValue) {
        BlockSpec b = catalog.block(block)
                .orElseThrow(() -> new IllegalArgumentException("Unknown FM9 block: " + block));
        int eid = b.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid instance " + instance + " for " + b.family()));
        ParamSpec p = b.findParam(param)
                .orElseThrow(() -> new IllegalArgumentException("Unknown parameter '" + param + "' on " + b.family()));
        if (p.isEnum() && !p.options().isEmpty()) {
            throw new IllegalArgumentException(p.name() + " is an enum selector; use setEnum(...)");
        }
        boolean discrete = Fm9TaperLaws.isDiscreteWireOrdinal(p);
        int ord = discrete ? Fm9TaperLaws.displayToWire16(p, displayValue) : 0;
        String expected = Fm9TaperLaws.formatWire16(p, Fm9TaperLaws.displayToWire16(p, displayValue));
        PendingWriteOp op = new PendingWriteOp(eid, p.pid(), p.name(), discrete, displayValue, ord, expected);
        return executeAndVerifyBlockBatch(eid, List.of(op)).get(0);
    }

    @Override
    public WriteVerificationResult setEnum(String block, int instance, String param, String optionLabel) {
        BlockSpec b = catalog.block(block)
                .orElseThrow(() -> new IllegalArgumentException("Unknown FM9 block: " + block));
        int eid = b.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid instance " + instance + " for " + b.family()));
        ParamSpec p = b.findParam(param)
                .orElseThrow(() -> new IllegalArgumentException("Unknown parameter '" + param + "' on " + b.family()));
        if (!p.isEnum() || p.options().isEmpty()) {
            throw new IllegalArgumentException(p.name() + " is not an enum parameter");
        }
        int ord = p.resolveOptionOrdinal(optionLabel);
        if (ord < 0) {
            throw new IllegalArgumentException(
                    "Invalid option '" + optionLabel + "' for " + p.name() + "; valid: " + p.options());
        }
        int wireOrd = Fm9TaperLaws.enumOptionIndexToWire16(p, ord);
        PendingWriteOp op = new PendingWriteOp(eid, p.pid(), p.name(), true, ord, wireOrd, p.optionAt(ord));
        return executeAndVerifyBlockBatch(eid, List.of(op)).get(0);
    }

    @Override
    public WriteVerificationResult setType(String block, int instance, String subtypeName) {
        BlockSpec b = catalog.block(block)
                .orElseThrow(() -> new IllegalArgumentException("Unknown FM9 block: " + block));
        int eid = b.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid instance " + instance + " for " + b.family()));
        TypeResolution res = catalog.resolveType(b.family(), subtypeName)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown subtype '" + subtypeName + "' for block " + b.family()));
        ParamSpec typeParam = b.paramByPid(res.typePid()).orElseThrow();
        PendingWriteOp op = new PendingWriteOp(
                eid, res.typePid(), typeParam.name(), true, res.ordinal(), res.ordinal(), res.wireOptionName());
        return executeAndVerifyBlockBatch(eid, List.of(op)).get(0);
    }

    @Override
    public WriteVerificationResult setCab(int instance, int slot1To4, int bank, int ordinal) {
        BlockSpec cab = catalog.block("CAB").orElseThrow();
        int eid = cab.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid CAB instance: " + instance));
        // FM9 Cab block supports 2 IR slots (slots 1..2; clamp 3..4 or reject cleanly)
        if (slot1To4 < 1 || slot1To4 > 2) {
            throw new IllegalArgumentException("FM9 CAB block supports slots 1..2 (got slot " + slot1To4 + ")");
        }
        if (bank == 2) {
            throw new IllegalArgumentException("User cab bank (2) writes are restricted; use Factory 1 (0), Factory 2 (1), or Legacy (3)");
        }
        ParamSpec bankParam = cab.findParam("CABINET_BANK" + slot1To4).orElseThrow();
        ParamSpec typeParam = cab.findParam("CABINET_TYPE" + slot1To4).orElseThrow();
        int clampedOrd = Math.clamp(ordinal, 0, 1023);
        String cabTitle = catalog.cabName(bank, clampedOrd);
        String desc = cabTitle.isEmpty() ? ("Bank " + bank + " #" + clampedOrd) : cabTitle;

        List<PendingWriteOp> ops = List.of(
                new PendingWriteOp(eid, bankParam.pid(), bankParam.name(), true, bank, bank, bankParam.optionAt(bank)),
                new PendingWriteOp(eid, typeParam.pid(), typeParam.name(), true, clampedOrd, clampedOrd, desc)
        );
        List<WriteVerificationResult> results = executeAndVerifyBlockBatch(eid, ops);
        return results.get(results.size() - 1);
    }

    @Override
    public boolean setBypass(String block, int instance, boolean bypassed) {
        Optional<BlockSpec> bOpt = catalog.block(block);
        if (bOpt.isEmpty()) {
            return false;
        }
        int eid = bOpt.get().effectIdForInstance(Math.max(1, instance)).orElse(-1);
        if (eid < 0) {
            return false;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            List<byte[]> r = transport.transact(
                    Fm9SysexProtocol.buildSetBypass(eid, bypassed),
                    f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BYPASS,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            cachedRigSnapshot = null;
            if (!r.isEmpty()) {
                markLiveDivergedFromSlotALocked();
                return true;
            }
            return false;
        }
    }

    @Override
    public boolean setChannel(String block, int instance, String channelAtoD) {
        Optional<BlockSpec> bOpt = catalog.block(block);
        if (bOpt.isEmpty() || channelAtoD == null || channelAtoD.isBlank()) {
            return false;
        }
        int eid = bOpt.get().effectIdForInstance(Math.max(1, instance)).orElse(-1);
        if (eid < 0) {
            return false;
        }
        char ch = Character.toUpperCase(channelAtoD.strip().charAt(0));
        int chIdx = (ch >= 'A' && ch <= 'D') ? (ch - 'A') : -1;
        if (chIdx < 0) {
            return false;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            List<byte[]> r = transport.transact(
                    Fm9SysexProtocol.buildSetChannel(eid, chIdx),
                    f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_CHANNEL,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            cachedRigSnapshot = null;
            if (!r.isEmpty()) {
                markLiveDivergedFromSlotALocked();
                return true;
            }
            return false;
        }
    }

    /** Fast 1-action scene switch (1..8) preserving Undo &amp; A/B snapshot buffers! */
    @Override
    public boolean setScene(int scene1To8) {
        if (scene1To8 < 1 || scene1To8 > 8) {
            return false;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            List<byte[]> r = transport.transact(
                    Fm9SysexProtocol.buildSetScene(scene1To8 - 1),
                    f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_SCENE,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            cachedRigSnapshot = null;
            if (!r.isEmpty()) {
                lastObservedScene1To8 = scene1To8;
                return true;
            }
            return false;
        }
    }

    @Override
    public Optional<SceneProbeResult> probeActiveSceneFast(int expectedPresetNumber) {
        synchronized (lock) {
            if (!transport.isConnected()) {
                return Optional.empty();
            }
            try {
                List<byte[]> sceneReplies = transport.transact(
                        Fm9SysexProtocol.buildQueryScene(),
                        x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_SCENE,
                        350L,
                        20L);
                int scene1To8 = -1;
                for (byte[] f : sceneReplies) {
                    if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_SCENE) {
                        scene1To8 = Fm9SysexProtocol.parseScene(f) + 1;
                        break;
                    }
                }
                if (scene1To8 < 1 || scene1To8 > 8) {
                    return Optional.empty();
                }

                int resolvedPreset = lastObservedPresetNumber >= 0 ? lastObservedPresetNumber : expectedPresetNumber;
                boolean sceneTransitioned = lastObservedScene1To8 > 0 && scene1To8 != lastObservedScene1To8;
                if (sceneTransitioned || expectedPresetNumber < 0 || resolvedPreset < 0) {
                    List<byte[]> presetReplies = transport.transact(
                            Fm9SysexProtocol.buildQueryCurrentPreset(),
                            x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_PRESET_NAME,
                            350L,
                            20L);
                    for (byte[] f : presetReplies) {
                        if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_PRESET_NAME) {
                            PresetInfo pInfo = Fm9SysexProtocol.parsePresetInfo(f);
                            resolvedPreset = pInfo.presetNumber();
                            lastObservedPresetNumber = resolvedPreset;
                            break;
                        }
                    }
                }
                lastObservedScene1To8 = scene1To8;
                return Optional.of(new SceneProbeResult(scene1To8, resolvedPreset));
            } catch (RuntimeException e) {
                LOG.debug("Fast scene probe failed: {}", e.getMessage());
                return Optional.empty();
            }
        }
    }

    /** Fast fire-and-forget tempo write (SysEx 0x14, [30..250] BPM) preserving Undo &amp; A/B! */
    @Override
    public boolean setTempo(int bpm) {
        int clamped = Math.clamp(bpm, MIN_TEMPO_BPM, MAX_TEMPO_BPM);
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            try {
                transport.send(Fm9SysexProtocol.buildSetTempo(clamped));
                lastKnownTempoBpm = clamped;
                return true;
            } catch (Exception e) {
                LOG.warn("Failed sending FM9 tempo {} BPM: {}", clamped, e.getMessage());
                return false;
            }
        }
    }

    /**
     * Fast fire-and-forget live musical-sync parameter burst ({@code 0x01 0x09 / 0x52}).
     * Obeys the FM9 ordinal-0 ({@code 0x01 0x52 0.0f}) law and {@link Fm9WireGuard}, skips
     * {@code 0x1F} settle latency, and preserves {@code Undo} and {@code A/B} snapshots 100%.
     */
    @Override
    public boolean sendLiveParamsFast(int effectId, List<LiveParamWrite> writes) {
        if (writes == null || writes.isEmpty()) {
            return true;
        }
        Optional<BlockSpec> bOpt = catalog.blockByEffectId(effectId);
        if (bOpt.isEmpty()) {
            return false;
        }
        BlockSpec b = bOpt.get();
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            try {
                int sent = 0;
                for (LiveParamWrite w : writes) {
                    if (w == null) {
                        continue;
                    }
                    Optional<ParamSpec> pOpt = b.paramByPid(w.pid());
                    if (pOpt.isEmpty()) {
                        continue;
                    }
                    ParamSpec p = pOpt.get();
                    if (p.isNumericEnum()) {
                        float norm = (float) Fm9TaperLaws.numericEnumToNormalized(p, w.displayValue());
                        transport.send(Fm9SysexProtocol.buildContinuousSet(effectId, p.pid(), norm));
                    } else if (w.discreteOrdinal() || Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
                        int rawOrd = w.discreteOrdinal()
                                ? Math.max(0, w.ordinal())
                                : Fm9TaperLaws.displayToWire16(p, w.displayValue());
                        int wireOrd = (w.discreteOrdinal() && p.isEnum())
                                ? Fm9TaperLaws.enumOptionIndexToWire16(p, rawOrd)
                                : rawOrd;
                        transport.send(Fm9SysexProtocol.buildDiscreteOrdinalSet(effectId, p.pid(), wireOrd));
                    } else {
                        float norm = (float) Fm9TaperLaws.displayToNormalized(p, w.displayValue());
                        transport.send(Fm9SysexProtocol.buildContinuousSet(effectId, p.pid(), norm));
                    }
                    sent++;
                }
                if (sent > 0) {
                    cachedRigSnapshot = null;
                }
                return sent > 0;
            } catch (Exception e) {
                LOG.warn("Failed sending live sync burst to {} (eid={}): {}", b.family(), effectId, e.getMessage());
                return false;
            }
        }
    }

    @Override
    public WriteVerificationResult addBlock(String block, int instance, String position) {
        BlockSpec b = catalog.block(block)
                .orElseThrow(() -> new IllegalArgumentException("Unknown FM9 block: " + block));
        int eid = b.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid instance " + instance + " for " + b.family()));

        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new WriteVerificationResult(false, eid, -1, b.family(), "On grid", "Not read", 0, 0,
                        unreadableReason(snap));
            }
            if (snap.blocks().stream().anyMatch(x -> x.effectId() == eid)) {
                return new WriteVerificationResult(true, eid, -1, b.family(), "On grid", "Already on grid", eid, eid,
                        b.gridLabel() + " " + instance + " is already placed on the grid");
            }

            Fm9GridModel currentGrid = Fm9GridModel.fromSnapshot(snap, catalog);
            SolveResult sr = Fm9GridLayoutSolver.applyInsertBlock(
                    currentGrid, new BlockRef(b.family(), Math.max(1, instance)), null, null, position, catalog);
            if (!sr.ok()) {
                return new WriteVerificationResult(false, eid, -1, b.family(), "On grid", "No space", 0, 0,
                        String.join(" | ", sr.errors()));
            }
            TopologyApplyResult applyRes = applyRawGridDiffLocked(sr.grid().toRawWireCells());
            if (applyRes.ok()) {
                markLiveDivergedFromSlotALocked();
            }
            Optional<GridCoord> placedCoord = sr.grid().findEffectId(eid);
            String coordStr = placedCoord.map(GridCoord::displayTag).orElse("On grid");
            return new WriteVerificationResult(
                    applyRes.ok(), eid, -1, b.family(),
                    coordStr,
                    applyRes.ok() ? "Placed" : "Failed verification",
                    eid, applyRes.ok() ? eid : 0,
                    applyRes.ok()
                            ? ("Placed " + b.gridLabel() + " " + instance + " at " + coordStr)
                            : applyRes.summary());
        }
    }

    // ------------------------------------------------------------------
    // Minimal Glitch-Safe Topology Diff Execution (6x14 Grid + Cables)
    // ------------------------------------------------------------------

    @Override
    public TopologyApplyResult applyTargetGrid(Fm9GridModel targetGrid) {
        Objects.requireNonNull(targetGrid, "targetGrid");
        synchronized (lock) {
            if (!transport.isConnected()) {
                return new TopologyApplyResult(false, 0, 0, "FM9 disconnected.", List.of());
            }
            markLiveDivergedFromSlotALocked();
            return applyRawGridDiffLocked(targetGrid.toRawWireCells());
        }
    }

    /**
     * Fast direct cell-clear ({@code 0x01 0x30} + {@code 0x01 0x32 eid=0}) used to immediately yank the
     * FM9 out of {@code CPU LIMIT} if a newly added block pushes DSP over the hardware limit before
     * running full snapshot rollback.
     */
    public void emergencyClearCells(List<GridCoord> cells) {
        if (cells == null || cells.isEmpty()) {
            return;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return;
            }
            long pace = Math.max(40L, transport.topologyCellPaceMillis());
            for (GridCoord coord : cells) {
                if (coord == null) {
                    continue;
                }
                try {
                    placeCellLocked(0, coord.cellIndex());
                    sleepQuietly(pace);
                } catch (RuntimeException ignored) {
                    // Best-effort CPU relief before full snapshot restore
                }
            }
            sleepQuietly(Math.max(200L, transport.postTopologySettleMillis()));
            cachedRigSnapshot = null;
        }
    }

    @Override
    public WriteVerificationResult placeBlockAt(String block, int instance, int row, int col) {
        BlockSpec b = catalog.block(block)
                .orElseThrow(() -> new IllegalArgumentException("Unknown FM9 block: " + block));
        int eid = b.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid instance " + instance + " for " + b.family()));
        if (row < 0 || row >= FM9_GRID_ROWS || col < 0 || col >= FM9_GRID_COLS) {
            throw new IllegalArgumentException("Cell out of 6x14 bounds: row=" + row + ", col=" + col);
        }
        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new WriteVerificationResult(false, eid, -1, b.family(), "Placed", "Not read", 0, 0,
                        unreadableReason(snap));
            }
            Fm9GridModel cur = Fm9GridModel.fromSnapshot(snap, catalog);
            Fm9GridModel.Builder next = cur.toBuilder();
            cur.findEffectId(eid).ifPresent(old -> next.clearCell(old.row(), old.col(), true));
            next.setBlock(row, col, eid, b.gridLabel() + " " + instance);
            TopologyApplyResult res = applyRawGridDiffLocked(next.build().toRawWireCells());
            if (res.ok()) {
                markLiveDivergedFromSlotALocked();
            }
            return new WriteVerificationResult(
                    res.ok(), eid, -1, b.family(),
                    "R" + (row + 1) + ":C" + (col + 1),
                    res.ok() ? "Placed" : "Failed",
                    eid, res.ok() ? eid : 0,
                    res.ok()
                            ? ("Placed " + b.gridLabel() + " " + instance + " at R" + (row + 1) + ":C" + (col + 1))
                            : res.summary());
        }
    }

    /** Result of replacing a grid cell with a pass-through shunt (or unity VOLPAN bridge). */
    public record ShuntBridgeResult(boolean ok, int bridgeEffectId, String message) {
        public boolean usedVolpanBridge() {
            return bridgeEffectId > 0;
        }
    }

    @Override
    public WriteVerificationResult placeShuntAt(int row, int col) {
        if (row < 0 || row >= FM9_GRID_ROWS || col < 0 || col >= FM9_GRID_COLS) {
            throw new IllegalArgumentException("Cell out of 6x14 bounds: row=" + row + ", col=" + col);
        }
        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new WriteVerificationResult(false, 0, -1, "SHUNT", "Shunt", "Not read", 0, 0,
                        unreadableReason(snap));
            }
            Fm9GridModel cur = Fm9GridModel.fromSnapshot(snap, catalog);
            ShuntBridgeResult res = bridgeCellWithShuntOrPassThroughLocked(snap, cur, row, col, true);
            if (res.ok()) {
                markLiveDivergedFromSlotALocked();
            }
            int targetEid = res.usedVolpanBridge() ? res.bridgeEffectId() : Fm9SysexProtocol.SHUNT_EFFECT_ID_BASE;
            return new WriteVerificationResult(
                    res.ok(), 0, -1, res.usedVolpanBridge() ? "VOLPAN" : "SHUNT",
                    "R" + (row + 1) + ":C" + (col + 1),
                    res.ok() ? (res.usedVolpanBridge() ? "Shunt Bridge" : "Shunt") : "Failed",
                    targetEid, res.ok() ? targetEid : 0,
                    res.message());
        }
    }

    @Override
    public WriteVerificationResult deleteCell(int row, int col, boolean bridgeWithShunt) {
        if (row < 0 || row >= FM9_GRID_ROWS || col < 0 || col >= FM9_GRID_COLS) {
            throw new IllegalArgumentException("Cell out of 6x14 bounds: row=" + row + ", col=" + col);
        }
        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new WriteVerificationResult(false, 0, -1, "CELL", "Cleared", "Not read", 0, 0,
                        unreadableReason(snap));
            }
            Fm9GridModel cur = Fm9GridModel.fromSnapshot(snap, catalog);
            if (bridgeWithShunt) {
                ShuntBridgeResult res = bridgeCellWithShuntOrPassThroughLocked(snap, cur, row, col, false);
                if (res.ok()) {
                    markLiveDivergedFromSlotALocked();
                }
                return new WriteVerificationResult(
                        res.ok(), 0, -1, "CELL",
                        res.usedVolpanBridge() ? "Shunt Bridge" : "Shunt",
                        res.ok() ? "Bridged with Shunt" : "Failed",
                        0, 0,
                        res.message());
            }
            Fm9GridModel.Builder next = cur.toBuilder();
            next.clearCell(row, col, false);
            next.clearAllCablesAt(row, col);
            TopologyApplyResult res = applyRawGridDiffLocked(next.build().toRawWireCells());
            if (res.ok()) {
                markLiveDivergedFromSlotALocked();
            }
            return new WriteVerificationResult(
                    res.ok(), 0, -1, "CELL",
                    "Empty",
                    res.ok() ? "Deleted" : "Failed",
                    0, 0,
                    res.ok()
                            ? ("Cleared R" + (row + 1) + ":C" + (col + 1))
                            : res.summary());
        }
    }

    /**
     * Replaces the block at {@code (row, col)} with a pass-through shunt while keeping every incoming
     * and outgoing cable connected. Automatically falls back to an unused unity-gain bypassed
     * {@code VOLPAN (THRU)} bridge if FM9 FW 13.00 refuses a second SysEx shunt ({@code ACK = 0x02}).
     */
    public ShuntBridgeResult replaceCellWithShunt(int row, int col) {
        if (row < 0 || row >= FM9_GRID_ROWS || col < 0 || col >= FM9_GRID_COLS) {
            throw new IllegalArgumentException("Cell out of 6x14 bounds: row=" + row + ", col=" + col);
        }
        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new ShuntBridgeResult(false, 0, unreadableReason(snap));
            }
            Fm9GridModel cur = Fm9GridModel.fromSnapshot(snap, catalog);
            ShuntBridgeResult res = bridgeCellWithShuntOrPassThroughLocked(snap, cur, row, col, true);
            if (res.ok()) {
                markLiveDivergedFromSlotALocked();
            }
            return res;
        }
    }

    /**
     * Restores a parked block (from an in-memory {@link RawBlockBuffer}) back into {@code (row, col)},
     * preserving all incoming &amp; outgoing cables and restoring all 4 channels + bypass bit-for-bit.
     */
    public WriteVerificationResult restoreParkedBlockAt(int row, int col, RawBlockBuffer rawBuffer) {
        Objects.requireNonNull(rawBuffer, "rawBuffer");
        if (row < 0 || row >= FM9_GRID_ROWS || col < 0 || col >= FM9_GRID_COLS) {
            throw new IllegalArgumentException("Cell out of 6x14 bounds: row=" + row + ", col=" + col);
        }
        Optional<BlockSpec> bOpt = catalog.blockByEffectId(rawBuffer.effectId());
        if (bOpt.isEmpty()) {
            return new WriteVerificationResult(false, rawBuffer.effectId(), -1, "", "Restored", "Unknown",
                    0, 0, "Unknown cached effectId: " + rawBuffer.effectId());
        }
        BlockSpec b = bOpt.get();
        int inst = b.instanceForEffectId(rawBuffer.effectId());
        String label = b.gridLabel() + " " + inst;
        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new WriteVerificationResult(false, rawBuffer.effectId(), -1, b.family(), "Restored",
                        "Not read", 0, 0, unreadableReason(snap));
            }
            Fm9GridModel cur = Fm9GridModel.fromSnapshot(snap, catalog);
            Fm9GridModel.Builder next = cur.toBuilder();
            cur.findEffectId(rawBuffer.effectId()).ifPresent(old -> {
                if (old.row() != row || old.col() != col) {
                    next.clearCell(old.row(), old.col(), true);
                }
            });
            // Keep existing incoming/outgoing cables at (row, col); auto-connect neighbors if detached
            connectAdjacentIfDetached(cur, next, row, col);
            next.setBlock(row, col, rawBuffer.effectId(), label);
            TopologyApplyResult topo = applyRawGridDiffLocked(next.build().toRawWireCells());
            if (!topo.ok()) {
                return new WriteVerificationResult(false, rawBuffer.effectId(), -1, b.family(),
                        "R" + (row + 1) + ":C" + (col + 1), "Failed", rawBuffer.effectId(), 0,
                        "Could not place " + label + " back at R" + (row + 1) + ":C" + (col + 1)
                                + ": " + topo.summary());
            }
            boolean chRestored = restoreBlockChannelsIfDifferLocked(rawBuffer);
            markLiveDivergedFromSlotALocked();
            cachedRigSnapshot = null;
            return new WriteVerificationResult(
                    true, rawBuffer.effectId(), -1, b.family(),
                    "R" + (row + 1) + ":C" + (col + 1),
                    chRestored ? "Restored" : "Restored (partial)",
                    rawBuffer.effectId(), rawBuffer.effectId(),
                    chRestored
                            ? ("Restored " + label + " at R" + (row + 1) + ":C" + (col + 1) + " (all 4 channels & cables intact)")
                            : ("Placed " + label + " at R" + (row + 1) + ":C" + (col + 1) + " (some channel params could not be confirmed)"));
        }
    }

    private ShuntBridgeResult bridgeCellWithShuntOrPassThroughLocked(
            FullRigSnapshot preSnap,
            Fm9GridModel cur,
            int row,
            int col,
            boolean autoConnectIfDetached
    ) {
        int origEid = cur.cellAt(row, col).effectId();
        RawBlockBuffer origBuf = null;
        if (origEid > 0 && preSnap != null) {
            origBuf = preSnap.blocks().stream()
                    .filter(b -> b.effectId() == origEid)
                    .findFirst()
                    .map(b -> new RawBlockBuffer(b.effectId(), b.bypassed(), b.channelIndex(),
                            b.channelsSupported(), b.rawAllChannelsWire16(), b.channelStride()))
                    .orElse(null);
        }

        Fm9GridModel.Builder shuntBuilder = cur.toBuilder();
        shuntBuilder.setShunt(row, col);
        if (autoConnectIfDetached) {
            connectAdjacentIfDetached(cur, shuntBuilder, row, col);
        }
        Fm9GridModel shuntTarget = shuntBuilder.build();
        TopologyApplyResult shuntRes = applyRawGridDiffLocked(shuntTarget.toRawWireCells());
        if (shuntRes.ok()) {
            return new ShuntBridgeResult(true, 0,
                    "Replaced R" + (row + 1) + ":C" + (col + 1) + " with Shunt (connections preserved)");
        }

        // FM9 FW 13.00 allows at most one SysEx shunt (0x01 0x32 eid=1024 returns ACK=0x02 if another exists).
        // Fall back seamlessly to an unused unity-gain bypassed VOLPAN (THRU, ~1% CPU) keeping ALL cables connected!
        Optional<BlockSpec> volpanSpecOpt = catalog.block("VOLPAN");
        if (volpanSpecOpt.isPresent()) {
            BlockSpec vp = volpanSpecOpt.get();
            for (int inst = vp.maxInstances(); inst >= 1; inst--) {
                int vpEid = vp.effectIdForInstance(inst).orElse(-1);
                if (vpEid > 0 && cur.findEffectId(vpEid).isEmpty()) {
                    Fm9GridModel.Builder vpBuilder = cur.toBuilder();
                    vpBuilder.setBlock(row, col, vpEid, vp.gridLabel() + " " + inst);
                    if (autoConnectIfDetached) {
                        connectAdjacentIfDetached(cur, vpBuilder, row, col);
                    }
                    TopologyApplyResult vpRes = applyRawGridDiffLocked(vpBuilder.build().toRawWireCells());
                    if (vpRes.ok()) {
                        // Configure unity-gain THRU bypass and bypass it -> bit-exact 0 dB stereo wire!
                        vp.findParam("VOLUME_BYPASSMODE").ifPresent(bp -> {
                            int thruOrd = bp.resolveOptionOrdinal("THRU");
                            if (thruOrd >= 0) {
                                int w = Fm9TaperLaws.enumOptionIndexToWire16(bp, thruOrd);
                                transport.send(Fm9SysexProtocol.buildDiscreteOrdinalSet(vpEid, bp.pid(), w));
                            }
                        });
                        transport.transact(
                                Fm9SysexProtocol.buildSetBypass(vpEid, true),
                                f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BYPASS,
                                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
                        cachedRigSnapshot = null;
                        Fm9DiagnosticLog.info("FM9-TOPO", "Bridged R" + (row + 1) + ":C" + (col + 1)
                                + " with bypassed " + vp.gridLabel() + " " + inst
                                + " (THRU pass-through; hardware shunt slot already in use)");
                        return new ShuntBridgeResult(true, vpEid,
                                "Bridged R" + (row + 1) + ":C" + (col + 1) + " with bypassed "
                                        + vp.gridLabel() + " " + inst + " (THRU wire; connections preserved)");
                    }
                }
            }
        }

        // Neither shunt nor VOLPAN succeeded — restore the pre-change grid & block so the signal chain is never cut!
        TopologyApplyResult rollbackRes = applyRawGridDiffLocked(cur.toRawWireCells());
        if (rollbackRes.ok() && origBuf != null) {
            restoreBlockChannelsIfDifferLocked(origBuf);
        }
        cachedRigSnapshot = null;
        return new ShuntBridgeResult(false, 0, shuntRes.summary()
                + (rollbackRes.ok() ? " (restored original cell to keep signal chain intact)" : ""));
    }

    private static void connectAdjacentIfDetached(Fm9GridModel cur, Fm9GridModel.Builder target, int row, int col) {
        boolean hasIn = !cur.incomingNeighbors(row, col).isEmpty();
        boolean hasOut = !cur.outgoingNeighbors(row, col).isEmpty();
        if (!hasIn && col > 0 && !cur.cellAt(row, col - 1).isEmpty()) {
            target.connect(row, col - 1, row, col);
        }
        if (!hasOut && col < FM9_GRID_COLS - 1 && !cur.cellAt(row, col + 1).isEmpty()) {
            target.connect(row, col, row, col + 1);
        }
    }

    @Override
    public boolean setCable(int srcRow, int srcCol, int dstRow, int dstCol, boolean connect) {
        if (dstCol != srcCol + 1 || srcCol < 0 || dstCol >= FM9_GRID_COLS
                || srcRow < 0 || srcRow >= FM9_GRID_ROWS || dstRow < 0 || dstRow >= FM9_GRID_ROWS) {
            return false;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            List<byte[]> r = transport.transact(
                    Fm9SysexProtocol.buildGridCable(srcCol, srcRow, dstCol, dstRow, connect),
                    f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_CABLE,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            cachedRigSnapshot = null;
            for (byte[] f : r) {
                if (Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_CABLE) {
                    markLiveDivergedFromSlotALocked();
                    return true; // only the cable ACK counts as an answer
                }
            }
            return false;
        }
    }

    private TopologyApplyResult applyRawGridDiffLocked(List<RawGridCell> targetRawCells) {
        try {
            return applyRawGridDiffGuardedLocked(targetRawCells);
        } catch (RuntimeException e) {
            LOG.warn("FM9 topology update aborted: {}", e.getMessage());
            return new TopologyApplyResult(false, 0, 0,
                    "Topology update aborted (" + e.getMessage() + ") — re-read the rig before continuing.",
                    List.of());
        } finally {
            // Whatever happened, the cached snapshot no longer describes the hardware.
            cachedRigSnapshot = null;
        }
    }

    private TopologyApplyResult applyRawGridDiffGuardedLocked(List<RawGridCell> targetRawCells) {
        // Without the live grid there is nothing to diff against. An unread grid looks empty, which
        // would turn this into "remove everything that is not in the target", so stop before sending.
        GridRead pre = readGridWithStatusLocked();
        if (!pre.ok()) {
            return new TopologyApplyResult(false, 0, 0,
                    "FM9 did not answer " + pre.failure() + " — nothing was changed.", List.of());
        }
        List<StatusRow> preStatus = pre.status();
        Fm9GridModel preModel = Fm9GridModel.fromRawCells(pre.cells(), catalog);
        Fm9GridModel targetModel = Fm9GridModel.fromRawCells(targetRawCells, catalog);
        Fm9GridDiff diff = Fm9TopologyDiffEngine.diff(preModel, targetModel, catalog);
        if (!diff.hasStructuralChanges()) {
            return new TopologyApplyResult(true, 0, 0, "Grid already matches target topology.", List.of());
        }

        List<String> details = new ArrayList<>();
        int cellsWritten = 0;
        int cablesChanged = 0;
        List<GridCoord> initialClears = Fm9TopologyDiffEngine.cellsToClearBeforePlacement(diff, preModel);
        Fm9DiagnosticLog.info("FM9-TOPO", "Apply starting: " + diff.humanSummary()
                + " (disconnects=" + diff.disconnects().size()
                + ", clears=" + initialClears.size()
                + ", shunts=" + diff.shunts().size()
                + ", diffConnects=" + diff.connects().size() + ")");

        // Snapshot pre-move 4-channel state for any MOVED blocks so moves are 100% lossless
        Map<Integer, RawBlockBuffer> movedBackups = new LinkedHashMap<>();
        Map<Integer, String> movedLabels = new HashMap<>();
        Map<Integer, StatusRow> statusByEid = new HashMap<>();
        for (StatusRow sr : preStatus) {
            statusByEid.put(sr.effectId(), sr);
        }
        for (BlockDiff bd : diff.blocks()) {
            if (bd.kind() == DiffKind.MOVED) {
                StatusRow sr = statusByEid.get(bd.effectId());
                if (sr != null) {
                    BulkDumpResult dump = bulkReadLocked(bd.effectId());
                    int chCount = Math.max(1, sr.channelsSupported());
                    int stride = dump.words().length > 0 ? (dump.words().length / chCount) : 0;
                    movedBackups.put(bd.effectId(), new RawBlockBuffer(
                            bd.effectId(), sr.bypassed(), sr.channel(), chCount, dump.words(), stride));
                    movedLabels.put(bd.effectId(), bd.label());
                }
            }
        }

        // Phase 1: Disconnect obsolete cables (0x01 0x35 flag=0x02)
        for (WireCableOp op : diff.disconnects()) {
            throwIfInterrupted();
            sendCableOpLocked(op);
            cablesChanged++;
        }

        // Phase 2: Clear REMOVED, MOVED-source and SHUNT_REMOVED cells (breaks swap cycles!).
        // Track every touched cell because FM9 FW 13.00 clears both incoming and outgoing cables
        // when a cell is cleared via 0x01 0x32 (effectId = 0).
        Set<GridCoord> touchedCells = new LinkedHashSet<>();
        long cellPace = transport.topologyCellPaceMillis();
        for (GridCoord coord : initialClears) {
            throwIfInterrupted();
            placeCellLocked(0, coord.cellIndex());
            touchedCells.add(coord);
            cellsWritten++;
            sleepQuietly(cellPace);
        }

        // Phase 3: Place ADDED & MOVED blocks, and SHUNT_ADDED shunts
        for (BlockDiff bd : diff.blocks()) {
            if ((bd.kind() == DiffKind.ADDED || bd.kind() == DiffKind.MOVED) && bd.to() != null) {
                throwIfInterrupted();
                int flag = placeCellLocked(bd.effectId(), bd.to().cellIndex());
                // Fallback if a unit rejects direct shunt-to-block overwrite with ACK 0x02:
                // clear the shunt cell first and retry placement.
                if (flag == 0x02 && preModel.cellAt(bd.to().row(), bd.to().col()).shunt()) {
                    Fm9DiagnosticLog.info("FM9-TOPO", "Direct shunt overwrite refused (0x02) at "
                            + bd.to().displayTag() + " — clearing shunt and retrying " + bd.label());
                    placeCellLocked(0, bd.to().cellIndex());
                    sleepQuietly(cellPace);
                    flag = placeCellLocked(bd.effectId(), bd.to().cellIndex());
                }
                touchedCells.add(bd.to());
                cellsWritten++;
                details.add((bd.kind() == DiffKind.ADDED ? "+ " : "⇄ ") + bd.label() + " -> " + bd.to().displayTag()
                        + describePlaceFlag(flag));
                sleepQuietly(cellPace);
            }
        }
        for (ShuntDiff sd : diff.shunts()) {
            if (sd.added()) {
                throwIfInterrupted();
                boolean placed = placeShuntCellLocked(sd.coord());
                touchedCells.add(sd.coord());
                cellsWritten++;
                details.add((placed ? "+ Shunt -> " : "✗ Shunt refused at ") + sd.coord().displayTag());
                sleepQuietly(cellPace);
            }
        }

        // Phase 4: Connect new cables AND re-connect every target cable touching a cleared/placed cell
        // (0x01 0x35 CONNECT is idempotent; clearing a cell on FM9 FW 13.00 wipes its incident cables).
        for (WireCableOp op : collectTargetCablesToConnect(diff.connects(), targetModel, touchedCells)) {
            throwIfInterrupted();
            sendCableOpLocked(op);
            cablesChanged++;
        }

        // Phase 5: Settle + 0x01 0x2E / 0x13 readback verify + 1 automatic straggler retry
        sleepQuietly(transport.postTopologySettleMillis());
        Optional<VerifiedGrid> verified = verifyTopologyLocked(targetModel);
        if (verified.isPresent() && verified.get().residual().hasStructuralChanges()) {
            Fm9GridDiff residual = verified.get().residual();
            Fm9GridModel actualNow = verified.get().actual();
            Fm9DiagnosticLog.warn("FM9-TOPO", "Pass-1 verify mismatch (" + residual.humanSummary()
                    + "): " + Fm9TopologyDiffEngine.describeResidual(residual) + " — running retry pass");
            Set<GridCoord> retryTouched = new LinkedHashSet<>();
            for (WireCableOp op : residual.disconnects()) {
                throwIfInterrupted();
                sendCableOpLocked(op);
            }
            for (GridCoord coord : Fm9TopologyDiffEngine.cellsToClearBeforePlacement(residual, actualNow)) {
                throwIfInterrupted();
                placeCellLocked(0, coord.cellIndex());
                retryTouched.add(coord);
                sleepQuietly(cellPace);
            }
            for (BlockDiff bd : residual.blocks()) {
                if ((bd.kind() == DiffKind.ADDED || bd.kind() == DiffKind.MOVED) && bd.to() != null) {
                    throwIfInterrupted();
                    int flag = placeCellLocked(bd.effectId(), bd.to().cellIndex());
                    if (flag == 0x02 && actualNow.cellAt(bd.to().row(), bd.to().col()).shunt()) {
                        placeCellLocked(0, bd.to().cellIndex());
                        sleepQuietly(cellPace);
                        placeCellLocked(bd.effectId(), bd.to().cellIndex());
                    }
                    retryTouched.add(bd.to());
                    sleepQuietly(cellPace);
                }
            }
            for (ShuntDiff sd : residual.shunts()) {
                if (sd.added()) {
                    throwIfInterrupted();
                    placeShuntCellLocked(sd.coord());
                    retryTouched.add(sd.coord());
                    sleepQuietly(cellPace);
                }
            }
            for (WireCableOp op : collectTargetCablesToConnect(residual.connects(), targetModel, retryTouched)) {
                throwIfInterrupted();
                sendCableOpLocked(op);
            }
            sleepQuietly(transport.postTopologySettleMillis());
            verified = verifyTopologyLocked(targetModel);
        }

        // Restore moved blocks' 4-channel state if hardware reset them across delete+place
        for (RawBlockBuffer moved : movedBackups.values()) {
            if (!restoreBlockChannelsIfDifferLocked(moved)) {
                details.add("⚠ " + movedLabels.getOrDefault(moved.effectId(), "Moved block")
                        + ": channel data could not be confirmed after the move — check its settings.");
            }
        }

        if (verified.isEmpty()) {
            Fm9DiagnosticLog.warn("FM9-TOPO", "Verification grid read failed after sending "
                    + cellsWritten + " cell ops and " + cablesChanged + " cable ops");
            return new TopologyApplyResult(false, cellsWritten, cablesChanged,
                    "Topology frames were sent but the FM9 did not answer the verification read — "
                            + "the grid on the hardware is unconfirmed.", details);
        }
        Fm9GridDiff residual = verified.get().residual();
        boolean ok = !residual.hasStructuralChanges();
        if (ok) {
            Fm9DiagnosticLog.info("FM9-TOPO", "Verified topology update (" + diff.humanSummary()
                    + "; cells=" + cellsWritten + ", cables=" + cablesChanged + ")");
        } else {
            String residualDesc = Fm9TopologyDiffEngine.describeResidual(residual);
            Fm9DiagnosticLog.warn("FM9-TOPO", "Topology verification FAILED (" + residual.humanSummary()
                    + "): " + residualDesc);
            details.add("Residual mismatch: " + residualDesc);
        }
        String summary = ok
                ? ("Verified topology update (" + diff.humanSummary() + ").")
                : ("Topology verification mismatch remaining: " + residual.humanSummary());
        return new TopologyApplyResult(ok, cellsWritten, cablesChanged, summary, details);
    }

    /** The grid as read back after a topology write, and what still differs from the target. */
    private record VerifiedGrid(Fm9GridModel actual, Fm9GridDiff residual) {
    }

    /** Empty when the verification read itself failed (the grid on the hardware is then unknown). */
    private Optional<VerifiedGrid> verifyTopologyLocked(Fm9GridModel targetModel) {
        GridRead read = readGridWithStatusLocked();
        if (!read.ok()) {
            return Optional.empty();
        }
        Fm9GridModel actual = Fm9GridModel.fromRawCells(read.cells(), catalog);
        return Optional.of(new VerifiedGrid(actual, Fm9TopologyDiffEngine.diff(actual, targetModel, catalog)));
    }

    private static void throwIfInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            // Past this point pacing sleeps return immediately and replies are no longer awaited, so
            // carrying on would fire the remaining frames blind. Stop and let the caller re-read.
            throw new IllegalStateException("interrupted mid-update; the grid may be partially applied");
        }
    }

    /** What the place ACK said, when it was anything other than "placed". The readback verify decides the outcome. */
    private static String describePlaceFlag(int flag) {
        if (flag == PLACE_ACK_PLACED) {
            return "";
        }
        if (flag == PLACE_ACK_MISSING) {
            return " (no place ACK received)";
        }
        return String.format(Locale.ROOT, " (place ACK flag 0x%02X: not newly placed)", flag);
    }

    /**
     * Collects every {@code 0x01 0x35 CONNECT} op needed after cell clears/placements:
     * all new cables in {@code diffConnects} plus every target cable whose source OR destination
     * cell was cleared or placed (since clearing a cell on FM9 FW 13.00 wipes its incident cables).
     */
    private static List<WireCableOp> collectTargetCablesToConnect(
            List<WireCableOp> diffConnects,
            Fm9GridModel targetModel,
            Set<GridCoord> touchedCells
    ) {
        Map<CableEdge, WireCableOp> unique = new LinkedHashMap<>();
        for (WireCableOp op : diffConnects) {
            unique.put(op.toEdge(), op);
        }
        if (touchedCells != null && !touchedCells.isEmpty()) {
            for (CableEdge edge : targetModel.cableEdges()) {
                GridCoord src = new GridCoord(edge.srcRow(), edge.srcCol());
                GridCoord dst = new GridCoord(edge.dstRow(), edge.dstCol());
                if (touchedCells.contains(src) || touchedCells.contains(dst)) {
                    unique.putIfAbsent(edge,
                            new WireCableOp(edge.srcCol(), edge.srcRow(), edge.dstCol(), edge.dstRow(), true));
                }
            }
        }
        List<WireCableOp> out = new ArrayList<>(unique.values());
        out.sort(Comparator.comparingInt(WireCableOp::dstCol)
                .thenComparingInt(WireCableOp::dstRow)
                .thenComparingInt(WireCableOp::srcRow));
        return out;
    }

    /**
     * Selects {@code cellIdx} and places {@code effectId} there ({@code 0} deletes the cell).
     *
     * @return the {@code 0x01 0x32} ACK status byte ({@code full[17]}: {@code 0x00} = placed,
     *         {@code 0x02} = refused/already on grid/occupied), or {@link #PLACE_ACK_MISSING} when
     *         no ACK frame arrived.
     */
    private int placeCellLocked(int effectId, int cellIdx) {
        int selStatus = selectCellLocked(cellIdx);
        if (selStatus != PLACE_ACK_PLACED) {
            // Retry cell select once before giving up: without a valid 0x30 cursor move, 0x32 lands on R1:C1!
            selStatus = selectCellLocked(cellIdx);
            if (selStatus != PLACE_ACK_PLACED) {
                Fm9DiagnosticLog.warn("FM9-TOPO", String.format(Locale.ROOT,
                        "0x01 0x30 select cellIdx=%d (%s) returned status=%s before place eid=%d",
                        cellIdx, formatCellIdx(cellIdx), formatAck(selStatus), effectId));
            }
        }
        List<byte[]> ack = transport.transact(
                Fm9SysexProtocol.buildGridPlaceBlock(effectId, cellIdx),
                f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_PLACE,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
        for (byte[] f : ack) {
            int status = Fm9SysexProtocol.parseGridAckStatus(f, Fm9SysexProtocol.SUB_GRID_PLACE);
            if (status >= 0) {
                if (status != PLACE_ACK_PLACED) {
                    Fm9DiagnosticLog.warn("FM9-TOPO", String.format(Locale.ROOT,
                            "0x01 0x32 place eid=%d at %s returned ACK status=0x%02X",
                            effectId, formatCellIdx(cellIdx), status));
                }
                return status;
            }
        }
        Fm9DiagnosticLog.warn("FM9-TOPO", String.format(Locale.ROOT,
                "0x01 0x32 place eid=%d at %s received no ACK frame", effectId, formatCellIdx(cellIdx)));
        return PLACE_ACK_MISSING;
    }

    private int selectCellLocked(int cellIdx) {
        List<byte[]> rx = transport.transact(
                Fm9SysexProtocol.buildGridSelectCell(cellIdx),
                f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_SELECT,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
        for (byte[] f : rx) {
            int status = Fm9SysexProtocol.parseGridAckStatus(f, Fm9SysexProtocol.SUB_GRID_SELECT);
            if (status >= 0) {
                return status;
            }
        }
        return PLACE_ACK_MISSING;
    }

    /**
     * Attempts to place a shunt at {@code coord} using FM9's sole shunt ID ({@code 1024 = 0x0400}).
     *
     * <p>Empirically verified on FM9 FW 13.00: {@code 1024} places at most one shunt (returning
     * {@code 0x02} if another shunt is already active), and {@code 1025..1151} must NEVER be probed
     * because {@code 1061..1087} actually place real blocks ({@code INPUT 1..CAB 2}) on the grid!
     */
    private boolean placeShuntCellLocked(GridCoord coord) {
        throwIfInterrupted();
        int flag = placeCellLocked(Fm9SysexProtocol.SHUNT_EFFECT_ID_BASE, coord.cellIndex());
        if (flag == PLACE_ACK_PLACED) {
            return true;
        }
        if (flag == PLACE_ACK_MISSING) {
            Optional<List<RawGridCell>> cells = readRawGridLocked(List.of());
            if (cells.isEmpty()) {
                return false;
            }
            for (RawGridCell rc : cells.get()) {
                if (rc.wireRow() == coord.row() && rc.col() == coord.col() && rc.shunt()) {
                    return true;
                }
            }
        }
        Fm9DiagnosticLog.warn("FM9-TOPO", "FM9 refused shunt placement (1024) at " + coord.displayTag()
                + " (ACK=" + formatAck(flag) + "; FM9 FW 13.00 allows at most one SysEx shunt)");
        return false;
    }

    private void sendCableOpLocked(WireCableOp op) {
        List<byte[]> rx = transport.transact(
                Fm9SysexProtocol.buildGridCable(op.srcCol(), op.srcRow(), op.dstCol(), op.dstRow(), op.connect()),
                f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_CABLE,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
        int status = PLACE_ACK_MISSING;
        for (byte[] f : rx) {
            int s = Fm9SysexProtocol.parseGridAckStatus(f, Fm9SysexProtocol.SUB_GRID_CABLE);
            if (s >= 0) {
                status = s;
                break;
            }
        }
        if (status != PLACE_ACK_PLACED && status != PLACE_ACK_MISSING) {
            Fm9DiagnosticLog.warn("FM9-TOPO", String.format(Locale.ROOT,
                    "0x01 0x35 %s R%d:C%d->R%d:C%d returned ACK status=0x%02X",
                    op.connect() ? "CONNECT" : "DISCONNECT",
                    op.srcRow() + 1, op.srcCol() + 1, op.dstRow() + 1, op.dstCol() + 1, status));
        }
    }

    private static String formatCellIdx(int cellIdx) {
        int c = cellIdx / FM9_GRID_ROWS;
        int r = cellIdx % FM9_GRID_ROWS;
        return "R" + (r + 1) + ":C" + (c + 1);
    }

    private static String formatAck(int status) {
        return status < 0 ? "MISSING" : String.format(Locale.ROOT, "0x%02X", status);
    }

    // ------------------------------------------------------------------
    // Critical Reads (a missing reply is a failure, never "empty")
    // ------------------------------------------------------------------

    /**
     * How many read requests have had to be repeated since this client was created. On a healthy link
     * this stays at zero; it rising is the early sign of replies being lost or arriving late.
     */
    public long readRetryCount() {
        return readRetries.get();
    }

    /**
     * Sends {@code request} until a frame matching {@code isReply} arrives, up to
     * {@link #CRITICAL_READ_ATTEMPTS} times with a short growing backoff.
     */
    private Optional<byte[]> transactForReplyLocked(byte[] request, Predicate<byte[]> isReply, long firstReplyTimeoutMs) {
        for (int attempt = 0; attempt < CRITICAL_READ_ATTEMPTS; attempt++) {
            if (attempt > 0) {
                if (Thread.currentThread().isInterrupted() || !transport.isConnected()) {
                    break;
                }
                readRetries.incrementAndGet();
                sleepQuietly(CRITICAL_READ_BACKOFF_MS * attempt);
            }
            for (byte[] f : transport.transact(request, isReply, firstReplyTimeoutMs, QUIET_TIMEOUT_MS)) {
                if (isReply.test(f)) {
                    return Optional.of(f);
                }
            }
        }
        return Optional.empty();
    }

    private Optional<PresetInfo> readCurrentPresetLocked() {
        Optional<byte[]> reply = transactForReplyLocked(
                Fm9SysexProtocol.buildQueryCurrentPreset(),
                x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_PRESET_NAME,
                REPLY_TIMEOUT_MS);
        try {
            return reply.map(Fm9SysexProtocol::parsePresetInfo);
        } catch (IllegalArgumentException malformed) {
            LOG.warn("Discarding malformed FM9 preset reply: {}", malformed.getMessage());
            return Optional.empty();
        }
    }

    /** Empty when the FM9 did not answer; an answered dump with no rows is a present, empty list. */
    private Optional<List<StatusRow>> readStatusDumpLocked() {
        Optional<byte[]> reply = transactForReplyLocked(
                Fm9SysexProtocol.buildStatusDump(),
                x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_STATUS_DUMP,
                REPLY_TIMEOUT_MS);
        try {
            return reply.map(Fm9SysexProtocol::parseStatusDump);
        } catch (IllegalArgumentException malformed) {
            LOG.warn("Discarding malformed FM9 status dump: {}", malformed.getMessage());
            return Optional.empty();
        }
    }

    /** Empty when the FM9 did not answer with a well-formed 84-cell grid; never an "empty grid" stand-in. */
    private Optional<List<RawGridCell>> readRawGridLocked(List<StatusRow> statusRows) {
        Optional<byte[]> reply = transactForReplyLocked(
                Fm9SysexProtocol.buildGridRead(),
                x -> Fm9SysexProtocol.subFunctionByte(x) == Fm9SysexProtocol.SUB_GRID_READ,
                REPLY_TIMEOUT_MS);
        if (reply.isEmpty()) {
            return Optional.empty();
        }
        try {
            List<RawGridCell> cells = Fm9SysexProtocol.parseGridRead(reply.get(), statusRows);
            return cells.size() == FM9_GRID_ROWS * FM9_GRID_COLS ? Optional.of(cells) : Optional.empty();
        } catch (IllegalArgumentException malformed) {
            LOG.warn("Discarding malformed FM9 grid reply: {}", malformed.getMessage());
            return Optional.empty();
        }
    }

    /** A status dump and the grid read right after it, or the reason the pair could not be trusted. */
    private record GridRead(List<StatusRow> status, List<RawGridCell> cells, String failure) {
        boolean ok() {
            return failure == null;
        }

        static GridRead failed(String what) {
            return new GridRead(List.of(), List.of(), what);
        }
    }

    /**
     * Reads the block status dump and the routing grid and checks that they describe the same rig.
     * The two are read at different instants, so one extra round is allowed before giving up.
     */
    private GridRead readGridWithStatusLocked() {
        for (int round = 0; round < 2; round++) {
            Optional<List<StatusRow>> status = readStatusDumpLocked();
            if (status.isEmpty()) {
                return GridRead.failed("the 0x13 block status dump");
            }
            Optional<List<RawGridCell>> cells = readRawGridLocked(status.get());
            if (cells.isEmpty()) {
                return GridRead.failed("the 0x01 0x2E routing grid read");
            }
            if (gridAgreesWithStatus(cells.get(), status.get())) {
                return new GridRead(status.get(), cells.get(), null);
            }
        }
        return GridRead.failed("with a routing grid that matches its block status dump");
    }

    /**
     * Cheap cross-check between the two reads: at least one block the status dump lists must be on
     * the grid, or both must be empty. "Blocks exist but the grid is blank" is what a bad grid read
     * looks like. It is deliberately loose, so a block the catalog does not know cannot fail a read.
     */
    private boolean gridAgreesWithStatus(List<RawGridCell> cells, List<StatusRow> statusRows) {
        Set<Integer> onGrid = new HashSet<>();
        for (RawGridCell rc : cells) {
            if (rc.effectId() > 0 && !rc.shunt()) {
                onGrid.add(rc.effectId());
            }
        }
        boolean anyPlayable = false;
        for (StatusRow sr : statusRows) {
            Optional<BlockSpec> b = catalog.blockByEffectId(sr.effectId());
            if (b.isEmpty() || "CONTROLLERS".equals(b.get().family())) {
                continue;
            }
            anyPlayable = true;
            if (onGrid.contains(sr.effectId())) {
                return true;
            }
        }
        return !anyPlayable && onGrid.isEmpty();
    }

    /** Why a mutation was refused when the rig could not be read: the read's own reason, not a blanket "disconnected". */
    private String unreadableReason(FullRigSnapshot snap) {
        if (!transport.isConnected()) {
            return "FM9 disconnected";
        }
        String why = snap == null ? "" : snap.errorMessage();
        return (why == null || why.isBlank()) ? "FM9 rig could not be read; nothing was changed" : why;
    }

    private FullRigSnapshot failedRigReadLocked(String what) {
        cachedRigSnapshot = null;
        String reason = "FM9 did not answer " + what + " — rig state unknown, nothing was changed";
        LOG.warn(reason);
        return FullRigSnapshot.disconnected(reason);
    }

    // ------------------------------------------------------------------
    // Batched Block Writes + Single 0x1F Bulk-Read Verification
    // ------------------------------------------------------------------

    public List<WriteVerificationResult> executeAndVerifyBlockBatch(int effectId, List<PendingWriteOp> ops) {
        if (ops == null || ops.isEmpty()) {
            return List.of();
        }
        BlockSpec b = catalog.blockByEffectId(effectId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown effectId: " + effectId));

        synchronized (lock) {
            if (!transport.isConnected()) {
                return ops.stream()
                        .map(op -> new WriteVerificationResult(
                                false, effectId, op.pid(), op.paramName(), op.expectedDescription(),
                                "Disconnected", 0, 0, "FM9 disconnected"))
                        .toList();
            }

            // 1. Burst all parameter writes targeting this block
            markLiveDivergedFromSlotALocked();
            for (PendingWriteOp op : ops) {
                transmitWriteOpLocked(b, op);
            }
            sleepQuietly(transport.postWriteSettleMillis());

            // 2. Single 0x1F bulk_read + active channel check
            int activeChannel = queryBlockActiveChannelLocked(effectId);
            BulkDumpResult dump = bulkReadLocked(effectId);

            // 3. Verify every target; collect stragglers for 1 automatic retry
            List<PendingWriteOp> stragglers = new ArrayList<>();
            Map<Integer, WriteVerificationResult> resultsByIndex = new LinkedHashMap<>();
            for (int i = 0; i < ops.size(); i++) {
                PendingWriteOp op = ops.get(i);
                WriteVerificationResult ver = checkWriteVerification(b, activeChannel, dump, op);
                if (!ver.ok()) {
                    stragglers.add(op);
                }
                resultsByIndex.put(i, ver);
            }

            if (!stragglers.isEmpty()) {
                for (PendingWriteOp op : stragglers) {
                    ParamSpec p = b.paramByPid(op.pid()).orElse(null);
                    if (p != null && p.isNumericEnum() && op.targetDisplayValue() != 0.0) {
                        // Fallback if a numeric_enum rejects normalized 0x52 and expects raw signed 0x09
                        transport.send(Fm9SysexProtocol.buildRawSet(
                                Fm9SysexProtocol.SUB_SET_DISCRETE, op.effectId(), op.pid(),
                                (float) op.targetDisplayValue()));
                    } else {
                        transmitWriteOpLocked(b, op);
                    }
                }
                sleepQuietly(transport.postWriteSettleMillis());
                BulkDumpResult retryDump = bulkReadLocked(effectId);
                for (int i = 0; i < ops.size(); i++) {
                    if (!resultsByIndex.get(i).ok()) {
                        resultsByIndex.put(i, checkWriteVerification(b, activeChannel, retryDump, ops.get(i)));
                    }
                }
            }

            cachedRigSnapshot = null;
            for (WriteVerificationResult r : resultsByIndex.values()) {
                if (!r.ok()) {
                    Fm9DiagnosticLog.warn("FM9-PARAM", "Write verification failed on " + b.family()
                            + " (eid=" + effectId + "): " + r.message());
                }
            }
            return List.copyOf(resultsByIndex.values());
        }
    }

    private void transmitWriteOpLocked(BlockSpec b, PendingWriteOp op) {
        ParamSpec p = b.paramByPid(op.pid()).orElse(null);
        if (p != null && p.isNumericEnum()) {
            // FM9 FW 13.00 numeric_enum knobs (e.g. PITCH_STEP1..16 [-24..24], SYNTH_SHIFT1..3)
            // reject shifted ordinals > max on 0x09; normalized [0..1] via 0x52 works across full signed range.
            float norm = (float) Fm9TaperLaws.numericEnumToNormalized(p, op.targetDisplayValue());
            transport.send(Fm9SysexProtocol.buildContinuousSet(op.effectId(), op.pid(), norm));
        } else if (op.discreteOrdinal()) {
            transport.send(Fm9SysexProtocol.buildDiscreteOrdinalSet(op.effectId(), op.pid(), op.targetOrdinal()));
        } else {
            ParamSpec cont = p != null ? p : b.paramByPid(op.pid()).orElseThrow();
            float norm = (float) Fm9TaperLaws.displayToNormalized(cont, op.targetDisplayValue());
            transport.send(Fm9SysexProtocol.buildContinuousSet(op.effectId(), op.pid(), norm));
        }
    }

    private WriteVerificationResult checkWriteVerification(
            BlockSpec b,
            int activeChannel,
            BulkDumpResult dump,
            PendingWriteOp op
    ) {
        ParamSpec p = b.paramByPid(op.pid()).orElse(null);
        if (p == null || dump.words().length == 0) {
            return new WriteVerificationResult(
                    false, op.effectId(), op.pid(), op.paramName(), op.expectedDescription(),
                    "Empty 0x1F readback", 0, 0, "No 0x1F bulk_read words returned");
        }
        int chCount = ("LOOPER".equals(b.family()) || "CONTROLLERS".equals(b.family())) ? 1 : 4;
        int stride = dump.words().length >= chCount * (op.pid() + 1)
                ? (dump.words().length / chCount)
                : dump.words().length;
        int idx = Math.min(activeChannel, chCount - 1) * stride + op.pid();
        if (idx < 0 || idx >= dump.words().length) {
            return new WriteVerificationResult(
                    false, op.effectId(), op.pid(), op.paramName(), op.expectedDescription(),
                    "Out of range", 0, 0, "pid " + op.pid() + " outside bulk dump length " + dump.words().length);
        }
        int actualWire = dump.words()[idx];
        String actualFmt = Fm9TaperLaws.formatWire16(p, actualWire);

        if (op.discreteOrdinal()) {
            boolean ok = (actualWire == op.targetOrdinal());
            return new WriteVerificationResult(
                    ok, op.effectId(), op.pid(), op.paramName(), op.expectedDescription(), actualFmt,
                    op.targetOrdinal(), actualWire,
                    ok
                            ? ("Verified " + op.paramName() + " = " + op.expectedDescription())
                            : ("Readback mismatch on " + op.paramName() + ": expected ordinal "
                                    + op.targetOrdinal() + " (" + op.expectedDescription()
                                    + "), got " + actualWire + " (" + actualFmt + ")"));
        }

        int expectedWire = Fm9TaperLaws.displayToWire16(p, op.targetDisplayValue());
        double actualDisplay = Fm9TaperLaws.wire16ToDisplay(p, actualWire);
        double tol = Fm9TaperLaws.verificationTolerance(p, op.targetDisplayValue());
        boolean ok = Math.abs(actualDisplay - op.targetDisplayValue()) <= tol
                || Math.abs(actualWire - expectedWire) <= 3;
        return new WriteVerificationResult(
                ok, op.effectId(), op.pid(), op.paramName(), op.expectedDescription(), actualFmt,
                expectedWire, actualWire,
                ok
                        ? ("Verified " + op.paramName() + " = " + actualFmt)
                        : ("Readback mismatch on " + op.paramName() + ": expected "
                                + op.expectedDescription() + ", got " + actualFmt));
    }

    // ------------------------------------------------------------------
    // Lossless Raw-wire16 Volatile Edit-Buffer Snapshots (Undo & A/B)
    // ------------------------------------------------------------------

    /**
     * Fast Tier-1 single-block delta write: optionally arms {@code Undo} from a fresh cached
     * snapshot ONLY if not yet armed (preserving existing Undo across sequential auditions),
     * bursts changed PIDs immediately (~14 ms/frame), and optionally verifies via single-block
     * {@code 0x1F} readback with 1 straggler retry.
     */
    public List<WriteVerificationResult> applyBlockDeltaFast(
            int effectId,
            List<PendingWriteOp> deltaOps,
            boolean armUndoIfUnarmed,
            String undoSummary,
            boolean verifyReadback
    ) {
        if (deltaOps == null || deltaOps.isEmpty()) {
            return List.of();
        }
        BlockSpec b = catalog.blockByEffectId(effectId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown effectId: " + effectId));

        synchronized (lock) {
            if (!transport.isConnected()) {
                return deltaOps.stream()
                        .map(op -> new WriteVerificationResult(
                                false, effectId, op.pid(), op.paramName(), op.expectedDescription(),
                                "Disconnected", 0, 0, "FM9 disconnected"))
                        .toList();
            }
            if (armUndoIfUnarmed && undoSnapshot == null) {
                Optional<RawEditBufferSnapshot> armed = armPreApplyUndoIfUnarmed(undoSummary, cachedRigSnapshot);
                if (armed.isEmpty()) {
                    return deltaOps.stream()
                            .map(op -> new WriteVerificationResult(
                                    false, effectId, op.pid(), op.paramName(), op.expectedDescription(),
                                    "Undo capture failed", 0, 0,
                                    "Could not capture Undo point before delta write"))
                            .toList();
                }
            }
            if (!verifyReadback) {
                markLiveDivergedFromSlotALocked();
                for (PendingWriteOp op : deltaOps) {
                    transmitWriteOpLocked(b, op);
                }
                cachedRigSnapshot = null;
                return deltaOps.stream()
                        .map(op -> new WriteVerificationResult(
                                true, effectId, op.pid(), op.paramName(), op.expectedDescription(),
                                op.expectedDescription(), op.targetOrdinal(), op.targetOrdinal(),
                                "Sent " + op.paramName() + " = " + op.expectedDescription()))
                        .toList();
            }
        }
        return executeAndVerifyBlockBatch(effectId, deltaOps);
    }

    /**
     * Arms {@code Undo} from {@code justRead} (or a fresh read) ONLY if {@code Undo} is not already
     * armed; returns the held Undo snapshot (existing or newly armed), or empty if capture failed.
     */
    public Optional<RawEditBufferSnapshot> armPreApplyUndoIfUnarmed(String summary, FullRigSnapshot justRead) {
        synchronized (lock) {
            if (undoSnapshot != null) {
                markLiveDivergedFromSlotALocked();
                return Optional.of(undoSnapshot);
            }
            return armPreApplyUndoSnapshot(summary, justRead);
        }
    }

    /** Marks Slot B as live and drops any stale B snapshot when an edit runs while Slot A is audible. */
    private void markLiveDivergedFromSlotALocked() {
        if (currentlyOnSlotA && slotASnapshot != null) {
            currentlyOnSlotA = false;
            slotBSnapshot = null;
        }
    }

    /**
     * Builds a complete raw edit-buffer snapshot from {@code justRead} strictly for local rollback
     * protection without mutating the armed {@code Undo} / {@code A/B} slots.
     */
    public Optional<RawEditBufferSnapshot> snapshotForLocalRollback(String summary, FullRigSnapshot justRead) {
        synchronized (lock) {
            boolean fresh = justRead != null && justRead.connected()
                    && (System.nanoTime() - justRead.capturedAtNanos()) < SNAPSHOT_CACHE_TTL_NANOS;
            RawEditBufferSnapshot snap = fresh ? toEditBufferSnapshot(justRead, summary) : captureSnapshot(summary);
            return snap.isCompleteCapture() ? Optional.of(snap) : Optional.empty();
        }
    }

    /**
     * Arms the Undo &amp; Slot-A buffer from one fresh, complete rig read, immediately before a change.
     *
     * @return the armed snapshot, or empty when the rig could not be read completely. In that case
     *         nothing is armed (an earlier Undo point is left untouched) and the caller must not go
     *         on to change the rig: there would be nothing valid to return to.
     */
    public Optional<RawEditBufferSnapshot> armPreApplyUndoSnapshot(String summary) {
        synchronized (lock) {
            return armUndoLocked(captureSnapshot(summary));
        }
    }

    /**
     * Arms the Undo point from a rig snapshot the caller has just read and checked, so the guards it
     * ran and the state Undo returns to describe the same instant. A snapshot that is not fresh is
     * ignored and the rig is read again.
     */
    public Optional<RawEditBufferSnapshot> armPreApplyUndoSnapshot(String summary, FullRigSnapshot justRead) {
        synchronized (lock) {
            boolean fresh = justRead != null && justRead.connected()
                    && (System.nanoTime() - justRead.capturedAtNanos()) < SNAPSHOT_CACHE_TTL_NANOS;
            return armUndoLocked(fresh ? toEditBufferSnapshot(justRead, summary) : captureSnapshot(summary));
        }
    }

    private Optional<RawEditBufferSnapshot> armUndoLocked(RawEditBufferSnapshot snap) {
        if (!snap.isCompleteCapture()) {
            return Optional.empty(); // the caller reports it; an earlier Undo point is left as it was
        }
        this.undoSnapshot = snap;
        this.slotASnapshot = snap;
        this.slotBSnapshot = null;
        this.currentlyOnSlotA = false; // post-apply state becomes the new B state!
        this.abStateUncertain = false;
        return Optional.of(snap);
    }

    public Fm9SnapshotStatus snapshotStatus() {
        synchronized (lock) {
            boolean undoOk = undoSnapshot != null;
            String sum = undoOk ? undoSnapshot.summary() : "";
            boolean aOk = slotASnapshot != null;
            boolean bOk = slotBSnapshot != null || (!currentlyOnSlotA && slotASnapshot != null);
            return new Fm9SnapshotStatus(undoOk, sum, aOk, bOk);
        }
    }

    /** Returns and clears the reason the last Undo / A-B / arm request was refused ({@code ""} if none). */
    public String consumeLastSnapshotNote() {
        synchronized (lock) {
            String note = lastSnapshotNote;
            lastSnapshotNote = "";
            return note;
        }
    }

    public boolean undo() {
        synchronized (lock) {
            if (undoSnapshot == null || !transport.isConnected()) {
                return false;
            }
            if (!livePresetMatchesLocked(undoSnapshot)) {
                return false;
            }
            boolean ok = restoreSnapshot(undoSnapshot);
            if (ok) {
                undoSnapshot = null;
                currentlyOnSlotA = true;
                abStateUncertain = false;
            }
            return ok;
        }
    }

    public boolean toggleAb() {
        synchronized (lock) {
            if (!transport.isConnected() || slotASnapshot == null) {
                return false;
            }
            if (!livePresetMatchesLocked(slotASnapshot)) {
                return false;
            }
            if (abStateUncertain) {
                // An earlier swap failed part-way and could not be rolled back, so what is on the FM9
                // is neither A nor B. Return to the last captured B instead of capturing this as B.
                if (slotBSnapshot == null) {
                    return false;
                }
                boolean back = restoreSnapshot(slotBSnapshot);
                if (back) {
                    abStateUncertain = false;
                    currentlyOnSlotA = false;
                }
                return back;
            }
            if (!currentlyOnSlotA) {
                // Currently hearing post-apply (B); capture live state into slotBSnapshot and switch to A
                RawEditBufferSnapshot liveB = captureSnapshot("Slot B");
                if (!liveB.isCompleteCapture()) {
                    lastSnapshotNote = "A/B swap skipped: the current rig could not be captured as B.";
                    return false; // never leave a state that could not be captured
                }
                this.slotBSnapshot = liveB;
                boolean ok = restoreSnapshot(slotASnapshot);
                if (ok) {
                    currentlyOnSlotA = true;
                } else {
                    // Half-restored A: go back to the B just captured so the rig is in a known state.
                    abStateUncertain = !restoreSnapshot(liveB);
                    lastSnapshotNote = abStateUncertain
                            ? "A/B swap failed part-way; the next swap returns to B."
                            : "A/B swap failed; the rig was returned to B.";
                }
                return ok;
            } else {
                if (slotBSnapshot == null) {
                    return false;
                }
                boolean ok = restoreSnapshot(slotBSnapshot);
                if (ok) {
                    currentlyOnSlotA = false;
                }
                return ok;
            }
        }
    }

    /**
     * Undo and A/B points belong to the preset they were captured in. Replaying one onto another
     * preset would overwrite that preset's edit buffer with an unrelated rig, so a mismatch (or a
     * preset that cannot be read) refuses the restore, and stale points are dropped.
     */
    private boolean livePresetMatchesLocked(RawEditBufferSnapshot snapshot) {
        Optional<PresetInfo> live = readCurrentPresetLocked();
        if (live.isEmpty()) {
            lastSnapshotNote = "The FM9 did not answer the preset query, so nothing was restored.";
            return false;
        }
        if (live.get().presetNumber() != snapshot.presetNumber()) {
            dropSnapshotsFromOtherPresetLocked(live.get().presetNumber());
            return false;
        }
        return true;
    }

    private void dropSnapshotsFromOtherPresetLocked(int livePresetNumber) {
        if (livePresetNumber < 0) {
            return;
        }
        RawEditBufferSnapshot held = undoSnapshot != null ? undoSnapshot : slotASnapshot;
        if (held == null || held.presetNumber() == livePresetNumber) {
            return;
        }
        lastSnapshotNote = String.format(Locale.ROOT,
                "Undo and A/B points were dropped: they belong to preset %03d and the FM9 is now on preset %03d.",
                held.presetNumber(), livePresetNumber);
        LOG.info(lastSnapshotNote);
        undoSnapshot = null;
        slotASnapshot = null;
        slotBSnapshot = null;
        currentlyOnSlotA = true;
        abStateUncertain = false;
    }

    @Override
    public RawEditBufferSnapshot captureSnapshot(String summary) {
        synchronized (lock) {
            return toEditBufferSnapshot(readFullRigSnapshot(), summary);
        }
    }

    /** An unreadable rig becomes an explicitly incomplete snapshot (preset {@code -1}, no grid), never an empty one. */
    private RawEditBufferSnapshot toEditBufferSnapshot(FullRigSnapshot rig, String summary) {
        if (rig == null || !rig.connected()) {
            return new RawEditBufferSnapshot(summary, -1, 1, Map.of(), List.of(), System.nanoTime());
        }
        Map<Integer, RawBlockBuffer> map = new LinkedHashMap<>();
        for (RigBlockSnapshot blk : rig.blocks()) {
            map.put(blk.effectId(), new RawBlockBuffer(
                    blk.effectId(),
                    blk.bypassed(),
                    blk.channelIndex(),
                    blk.channelsSupported(),
                    blk.rawAllChannelsWire16(),
                    blk.channelStride()
            ));
        }
        List<RawGridCell> rawWireGrid = Fm9GridModel.fromSnapshot(rig, catalog).toRawWireCells();
        return new RawEditBufferSnapshot(
                summary, rig.presetNumber(), rig.activeScene(), map, rawWireGrid, System.nanoTime());
    }

    /**
     * Writes {@code snapshot} into the volatile edit buffer. Callers that hold a snapshot of the
     * live preset ({@link #undo()}, {@link #toggleAb()}) check the preset first; this entry point
     * deliberately does not, so a saved rig can be applied onto whichever preset is loaded.
     */
    @Override
    public boolean restoreSnapshot(RawEditBufferSnapshot snapshot) {
        if (snapshot == null || (snapshot.blocksByEffectId().isEmpty() && snapshot.rawWireGrid().isEmpty())) {
            return false;
        }
        if (!snapshot.rawWireGrid().isEmpty() && !snapshot.hasFullGrid()) {
            LOG.warn("Refusing to restore an FM9 snapshot with a partial grid ({} cells)", snapshot.rawWireGrid().size());
            return false;
        }
        if (!snapshot.isSelfConsistent()) {
            // Blocks captured but nothing on the grid: the shape of a failed capture. Applying it would
            // remove every block from the live grid.
            LOG.warn("Refusing to restore an FM9 snapshot that lists blocks but an empty grid");
            synchronized (lock) {
                lastSnapshotNote = "Snapshot refused: it lists blocks but an empty grid (incomplete capture).";
            }
            return false;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            try {
                // Step 0: Return to the scene the snapshot was taken in. Bypass and channel are stored
                // per scene, so restoring them while another scene is active would overwrite that
                // scene's states with this one's.
                if (!snapshot.blocksByEffectId().isEmpty() && !ensureSceneLocked(snapshot.activeScene())) {
                    lastSnapshotNote = "Nothing was restored: the FM9 did not confirm scene "
                            + snapshot.activeScene() + ".";
                    return false;
                }
                boolean allOk = true;

                // Step 1: Restore full 6x14 grid layout, shunts & cables if captured
                if (!snapshot.rawWireGrid().isEmpty()) {
                    TopologyApplyResult topoRes = applyRawGridDiffLocked(snapshot.rawWireGrid());
                    if (!topoRes.ok()) {
                        allOk = false;
                    }
                }

                // Step 2: Diff and restore all modified channels (A..D), then active channel & bypass
                for (RawBlockBuffer target : snapshot.blocksByEffectId().values()) {
                    if (Thread.currentThread().isInterrupted()) {
                        return false; // stop instead of racing through the rest without pacing or replies
                    }
                    if (!restoreBlockChannelsIfDifferLocked(target)) {
                        allOk = false;
                    }
                }
                return allOk;
            } finally {
                cachedRigSnapshot = null;
            }
        }
    }

    /** Makes {@code scene1To8} the active scene, switching only when needed; false when it cannot be confirmed. */
    private boolean ensureSceneLocked(int scene1To8) {
        if (scene1To8 < 1 || scene1To8 > 8) {
            return true; // snapshot carries no usable scene; leave the unit where it is
        }
        Predicate<byte[]> isSceneReply = f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_SCENE;
        try {
            Optional<byte[]> live = transactForReplyLocked(
                    Fm9SysexProtocol.buildQueryScene(), isSceneReply, REPLY_TIMEOUT_MS);
            if (live.isEmpty()) {
                return false;
            }
            if (Fm9SysexProtocol.parseScene(live.get()) == scene1To8 - 1) {
                return true;
            }
            Optional<byte[]> switched = transactForReplyLocked(
                    Fm9SysexProtocol.buildSetScene(scene1To8 - 1), isSceneReply, REPLY_TIMEOUT_MS);
            cachedRigSnapshot = null;
            if (switched.isEmpty() || Fm9SysexProtocol.parseScene(switched.get()) != scene1To8 - 1) {
                return false;
            }
            sleepQuietly(transport.postWriteSettleMillis());
            return true;
        } catch (IllegalArgumentException malformed) {
            LOG.warn("Discarding malformed FM9 scene reply: {}", malformed.getMessage());
            return false;
        }
    }

    private boolean restoreBlockChannelsIfDifferLocked(RawBlockBuffer target) {
        Optional<BlockSpec> bOpt = catalog.blockByEffectId(target.effectId());
        if (bOpt.isEmpty()) {
            return true;
        }
        BlockSpec b = bOpt.get();
        BulkDumpResult curDump = bulkReadLocked(target.effectId());
        int chCount = Math.max(1, target.channelsSupported());
        boolean targetHasData = target.allChannelsWire16().length > 0;
        if (curDump.words().length == 0) {
            // Nothing could be read for this block (it is not on the grid, or the FM9 did not answer),
            // so nothing was compared or written. That is only "restored" if there was nothing to restore.
            return !targetHasData;
        }
        int curStride = Math.max(1, curDump.words().length / chCount);
        int tgtStride = target.channelStride();
        if (targetHasData && tgtStride > 0 && tgtStride != curStride) {
            // The buffer was captured under a different parameter layout (other firmware or catalog).
            // Values are addressed by index, so writing them would land on the wrong parameters.
            LOG.warn("Not restoring effect {}: saved channel stride {} differs from live stride {}",
                    target.effectId(), tgtStride, curStride);
            return false;
        }
        boolean blockOk = true;

        // Check every channel 0..chCount-1; only switch channel via 0x0B when that channel actually differs!
        for (int ch = 0; ch < chCount; ch++) {
            int[] wantSlice = target.channelWire16(ch);
            if (wantSlice.length == 0) {
                continue;
            }
            int curBase = ch * curStride;
            List<ParamSpec> differingParams = new ArrayList<>();
            for (ParamSpec p : b.params()) {
                int pid = p.pid();
                if (pid >= wantSlice.length || curBase + pid >= curDump.words().length) {
                    continue;
                }
                if (wantSlice[pid] != curDump.words()[curBase + pid]) {
                    differingParams.add(p);
                }
            }
            if (differingParams.isEmpty()) {
                continue;
            }

            // Select channel ch before writing its differing words
            transport.transact(
                    Fm9SysexProtocol.buildSetChannel(target.effectId(), ch),
                    f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_CHANNEL,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);

            for (ParamSpec p : differingParams) {
                int pid = p.pid();
                int wantWire = wantSlice[pid];
                if (p.isNumericEnum()) {
                    double span = Math.max(1.0, p.max() - p.min());
                    transport.send(Fm9SysexProtocol.buildContinuousSet(
                            target.effectId(), pid, (float) (wantWire / span)));
                } else if (Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
                    transport.send(Fm9SysexProtocol.buildDiscreteOrdinalSet(target.effectId(), pid, wantWire));
                } else {
                    transport.send(Fm9SysexProtocol.buildContinuousSet(
                            target.effectId(), pid, wantWire / (float) Fm9TaperLaws.MAX_WIRE16));
                }
            }

            sleepQuietly(transport.postWriteSettleMillis());
            BulkDumpResult afterDump = bulkReadLocked(target.effectId());
            List<ParamSpec> fallback09 = new ArrayList<>();
            for (ParamSpec p : differingParams) {
                int pid = p.pid();
                int wantWire = wantSlice[pid];
                int gotWire = (curBase + pid < afterDump.words().length) ? afterDump.words()[curBase + pid] : -1;
                if (Math.abs(gotWire - wantWire) > 1) {
                    if (p.isNumericEnum()) {
                        double rawDisplay = p.min() + wantWire;
                        if (rawDisplay != 0.0) {
                            fallback09.add(p);
                            transport.send(Fm9SysexProtocol.buildRawSet(
                                    Fm9SysexProtocol.SUB_SET_DISCRETE, target.effectId(), pid, (float) rawDisplay));
                        } else {
                            // 0x09 with 0.0f is FM9 GET no-op; report the miss rather than claiming success.
                            blockOk = false;
                        }
                    } else if (wantWire > 0) {
                        fallback09.add(p);
                        transport.send(Fm9SysexProtocol.buildRawSet(
                                Fm9SysexProtocol.SUB_SET_DISCRETE, target.effectId(), pid, (float) wantWire));
                    } else {
                        // The 0x09 fallback cannot express a zero target. Report the miss rather than
                        // letting the restore claim success with this value still wrong.
                        blockOk = false;
                    }
                }
            }
            if (!fallback09.isEmpty()) {
                sleepQuietly(transport.postWriteSettleMillis());
                BulkDumpResult finalDump = bulkReadLocked(target.effectId());
                for (ParamSpec p : fallback09) {
                    int pid = p.pid();
                    int wantWire = wantSlice[pid];
                    int gotWire = (curBase + pid < finalDump.words().length) ? finalDump.words()[curBase + pid] : -1;
                    if (Math.abs(gotWire - wantWire) > 1) {
                        blockOk = false;
                    }
                }
            }
        }

        // Finally restore active channel and bypass state
        transport.transact(
                Fm9SysexProtocol.buildSetChannel(target.effectId(), target.channelIndex()),
                f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_CHANNEL,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
        transport.transact(
                Fm9SysexProtocol.buildSetBypass(target.effectId(), target.bypassed()),
                f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BYPASS,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
        return blockOk;
    }

    // ------------------------------------------------------------------
    // Internal Helpers
    // ------------------------------------------------------------------

    private BulkDumpResult bulkReadLocked(int effectId) {
        List<byte[]> frames = transport.transact(
                Fm9SysexProtocol.buildBulkRead(effectId),
                f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_DUMP_END
                        || Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_NAK,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
        return Fm9SysexProtocol.parseBulkDump(frames);
    }

    /**
     * Bulk read for a block the status dump lists. Silence is retried and then reported as empty;
     * an explicit NAK is an answer ("no dump for this block") and comes back as zero words.
     */
    private Optional<BulkDumpResult> bulkReadListedBlockLocked(int effectId) {
        for (int attempt = 0; attempt < CRITICAL_READ_ATTEMPTS; attempt++) {
            if (attempt > 0) {
                if (Thread.currentThread().isInterrupted() || !transport.isConnected()) {
                    break;
                }
                readRetries.incrementAndGet();
                sleepQuietly(CRITICAL_READ_BACKOFF_MS * attempt);
            }
            List<byte[]> frames = transport.transact(
                    Fm9SysexProtocol.buildBulkRead(effectId),
                    f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_DUMP_END
                            || Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_NAK,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            BulkDumpResult dump = Fm9SysexProtocol.parseBulkDump(frames);
            if (dump.words().length > 0) {
                return Optional.of(dump);
            }
            for (byte[] f : frames) {
                if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_NAK) {
                    return Optional.of(dump);
                }
            }
        }
        return Optional.empty();
    }

    private int queryBlockActiveChannelLocked(int effectId) {
        for (byte[] f : transport.transact(
                Fm9SysexProtocol.buildStatusDump(),
                x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_STATUS_DUMP,
                REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS)) {
            if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_STATUS_DUMP) {
                for (StatusRow sr : Fm9SysexProtocol.parseStatusDump(f)) {
                    if (sr.effectId() == effectId) {
                        return sr.channel();
                    }
                }
            }
        }
        return 0;
    }

    private List<ModifierBinding> readModifierBindingsLocked() {
        List<ModifierBinding> out = new ArrayList<>();
        List<String> modSourceNames = catalog.block("CONTROLLERS")
                .map(b -> List.<String>of())
                .orElse(List.of());
        for (int modEid : catalog.modifierEffectIds()) {
            BulkDumpResult dump = bulkReadLocked(modEid);
            int[] w = dump.words();
            if (w.length >= 10 && w[8] > 0) {
                int srcOrd = w[0];
                String srcLbl = modifierSourceName(srcOrd, modSourceNames);
                out.add(new ModifierBinding(modEid, srcOrd, srcLbl, w[8], w[9]));
            }
        }
        return List.copyOf(out);
    }

    private static String modifierSourceName(int srcOrd, List<String> table) {
        if (srcOrd >= 0 && srcOrd < table.size()) {
            return table.get(srcOrd);
        }
        return switch (srcOrd) {
            case 0 -> "NONE";
            case 1 -> "LFO 1A";
            case 2 -> "LFO 1B";
            case 3 -> "LFO 2A";
            case 4 -> "LFO 2B";
            case 5 -> "SEQUENCER";
            case 6 -> "ENVELOPE";
            case 7 -> "ADSR 1";
            case 8 -> "ADSR 2";
            case 9 -> "PITCH";
            case 10 -> "PEDAL 1";
            case 11 -> "PEDAL 2";
            case 12 -> "PEDAL 3";
            default -> "SRC #" + srcOrd;
        };
    }

    private RigBlockSnapshot decodeBlockSnapshot(
            BlockSpec b,
            StatusRow sr,
            int[] words,
            int gridRow,
            int gridCol,
            Map<String, String> modifierByBlockPid
    ) {
        int chCount = Math.max(1, sr.channelsSupported());
        int stride = words.length > 0 ? (words.length / chCount) : 0;
        int ch = Math.clamp(sr.channel(), 0, chCount - 1);
        int base = ch * stride;

        String activeSubtype = "";
        SubtypeSpec subtypeSpec = null;
        if (b.primaryTypePid() != null) {
            int tPid = b.primaryTypePid();
            if (base + tPid < words.length) {
                int ord = words[base + tPid];
                Optional<ParamSpec> tp = b.paramByPid(tPid);
                if (tp.isPresent()) {
                    activeSubtype = tp.get().optionAt(ord);
                }
                subtypeSpec = b.subtypeByOrdinal(ord).orElse(null);
            }
        }

        Map<String, DecodedParamValue> decoded = new LinkedHashMap<>();
        for (ParamSpec p : b.params()) {
            if (p.hidden() || base + p.pid() >= words.length) {
                continue;
            }
            int w16 = words[base + p.pid()];
            double num = Fm9TaperLaws.wire16ToDisplay(p, w16);
            String opt = p.isEnum() ? p.optionAt((int) Math.round(num)) : "";
            String fmt = Fm9TaperLaws.formatWire16(p, w16);
            boolean active = subtypeSpec == null || subtypeSpec.isPidActive(p.pid());
            String label = subtypeSpec != null ? subtypeSpec.effectiveLabel(p) : p.displayLabel();
            String modSrc = modifierByBlockPid.getOrDefault(sr.effectId() + ":" + p.pid(), "");
            decoded.put(p.name(), new DecodedParamValue(
                    p.pid(), p.name(), label, p.type(), w16, num, opt, fmt, p.unit(),
                    active, !modSrc.isEmpty(), modSrc));
        }

        int inst = b.instanceForEffectId(sr.effectId());
        return new RigBlockSnapshot(
                sr.effectId(),
                b.family(),
                inst,
                b.gridLabel(),
                sr.bypassed(),
                ch,
                chCount,
                activeSubtype,
                gridRow,
                gridCol,
                decoded,
                words
        );
    }

    private String labelForEffectId(int eid) {
        if (eid <= 0) {
            return "";
        }
        return catalog.blockByEffectId(eid)
                .map(b -> b.gridLabel() + " " + b.instanceForEffectId(eid))
                .orElse("ID " + eid);
    }

    private void publishRigStateEvent(FullRigSnapshot snap) {
        if (eventBus == null) {
            return;
        }
        Map<String, Map<String, String>> byBlock = new LinkedHashMap<>();
        for (RigBlockSnapshot blk : snap.blocks()) {
            Map<String, String> kvs = new LinkedHashMap<>();
            if (!blk.activeSubtype().isBlank()) {
                kvs.put("_subtype", blk.activeSubtype());
            }
            kvs.put("_channel", blk.channelLetter());
            kvs.put("_bypassed", Boolean.toString(blk.bypassed()));
            for (DecodedParamValue pv : blk.params().values()) {
                if (pv.activeOnSubtype()) {
                    kvs.put(pv.name(), pv.formattedValue());
                }
            }
            byBlock.put(blk.family() + blk.instance(), Map.copyOf(kvs));
        }
        String presetTitle = snap.presetName().isBlank()
                ? snap.presetLabel()
                : (snap.presetLabel() + " " + snap.presetName()).strip();
        eventBus.publish(new StudioEvent.RigStateUpdatedEvent(
                snap.connected(),
                presetTitle,
                snap.activeScene(),
                byBlock,
                "{\"firmware\":\"" + snap.firmwareVersion() + "\",\"tempoBpm\":" + snap.tempoBpm() + "}",
                snap.capturedAtNanos()
        ));
    }

    private static void sleepQuietly(long millis) {
        if (millis <= 0L) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        transport.close();
    }
}
