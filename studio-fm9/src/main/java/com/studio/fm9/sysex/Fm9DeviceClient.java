package com.studio.fm9.sysex;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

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

    private FullRigSnapshot cachedRigSnapshot;
    private int lastKnownTempoBpm = 120;

    // Volatile edit-buffer snapshot slots (never clobbered by setTempo / setScene)
    private RawEditBufferSnapshot undoSnapshot;
    private RawEditBufferSnapshot slotASnapshot;
    private RawEditBufferSnapshot slotBSnapshot;
    private boolean currentlyOnSlotA = true;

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

                // Preset number + name
                PresetInfo preset = new PresetInfo(0, "");
                for (byte[] f : transport.transact(
                        Fm9SysexProtocol.buildQueryCurrentPreset(),
                        x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_PRESET_NAME,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS)) {
                    if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_PRESET_NAME) {
                        preset = Fm9SysexProtocol.parsePresetInfo(f);
                    }
                }

                // Active scene (0..7 -> 1..8) + all 8 scene names
                int activeScene0 = 0;
                for (byte[] f : transport.transact(
                        Fm9SysexProtocol.buildQueryScene(),
                        x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_SCENE,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS)) {
                    if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_SCENE) {
                        activeScene0 = Fm9SysexProtocol.parseScene(f);
                    }
                }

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

                // Grid status dump (0x13)
                List<StatusRow> statusRows = List.of();
                for (byte[] f : transport.transact(
                        Fm9SysexProtocol.buildStatusDump(),
                        x -> Fm9SysexProtocol.functionByte(x) == Fm9SysexProtocol.FN_STATUS_DUMP,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS)) {
                    if (Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_STATUS_DUMP) {
                        statusRows = Fm9SysexProtocol.parseStatusDump(f);
                    }
                }

                // Routing grid layout (0x01 0x2E)
                List<RawGridCell> rawCells = List.of();
                for (byte[] f : transport.transact(
                        Fm9SysexProtocol.buildGridRead(),
                        x -> Fm9SysexProtocol.subFunctionByte(x) == Fm9SysexProtocol.SUB_GRID_READ,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS)) {
                    if (Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_READ) {
                        rawCells = Fm9SysexProtocol.parseGridRead(f, statusRows);
                    }
                }

                // Read 32 modifier slots (0x1F on modifier effectIds) to flag modifierDriven params
                List<ModifierBinding> modifiers = readModifierBindingsLocked();
                Map<String, String> modifierByBlockPid = new HashMap<>();
                for (ModifierBinding mb : modifiers) {
                    modifierByBlockPid.put(mb.targetEffectId() + ":" + mb.targetPid(), mb.sourceLabel());
                }

                // Project 4x14 FM9 grid cells (wire rows 1..4 on FM9; include row 0 if occupied)
                boolean row0Occupied = rawCells.stream().anyMatch(c -> c.wireRow() == 0 && (c.effectId() > 0 || c.shunt()));
                int baseWireRow = row0Occupied ? 0 : 1;
                Map<Integer, int[]> coordsByEffectId = new HashMap<>();
                List<GridCell> projectedGrid = new ArrayList<>(FM9_GRID_ROWS * FM9_GRID_COLS);
                for (RawGridCell rc : rawCells) {
                    if (rc.effectId() > 0) {
                        int dispRow = Math.clamp(rc.wireRow() - baseWireRow, 0, FM9_GRID_ROWS - 1);
                        coordsByEffectId.put(rc.effectId(), new int[] {dispRow, rc.col(), rc.wireRow()});
                    }
                    if (rc.wireRow() >= baseWireRow && rc.wireRow() < baseWireRow + FM9_GRID_ROWS) {
                        int dispRow = rc.wireRow() - baseWireRow;
                        String lbl = rc.shunt() ? "Shunt" : labelForEffectId(rc.effectId());
                        projectedGrid.add(new GridCell(dispRow, rc.wireRow(), rc.col(), rc.effectId(), rc.shunt(), lbl));
                    }
                }

                // Bulk-read every playable block present in statusRows
                List<RigBlockSnapshot> blockSnapshots = new ArrayList<>();
                for (StatusRow sr : statusRows) {
                    Optional<BlockSpec> bOpt = catalog.blockByEffectId(sr.effectId());
                    if (bOpt.isEmpty() || "CONTROLLERS".equals(bOpt.get().family())) {
                        continue;
                    }
                    BlockSpec b = bOpt.get();
                    BulkDumpResult dump = bulkReadLocked(sr.effectId());
                    int[] coords = coordsByEffectId.getOrDefault(sr.effectId(), new int[] {-1, -1, -1});
                    blockSnapshots.add(decodeBlockSnapshot(b, sr, dump.words(), coords[0], coords[1], modifierByBlockPid));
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
                        ""
                );
                cachedRigSnapshot = snap;
            } catch (Exception e) {
                LOG.warn("Failed reading full FM9 rig snapshot: {}", e.getMessage());
                cachedRigSnapshot = null;
                return FullRigSnapshot.disconnected(e.getMessage());
            }
        }

        publishRigStateEvent(snap);
        return snap;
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
        PendingWriteOp op = new PendingWriteOp(eid, p.pid(), p.name(), true, ord, ord, p.optionAt(ord));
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
            return !r.isEmpty();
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
            return !r.isEmpty();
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
            return !r.isEmpty();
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

    @Override
    public WriteVerificationResult addBlock(String block, int instance, String position) {
        BlockSpec b = catalog.block(block)
                .orElseThrow(() -> new IllegalArgumentException("Unknown FM9 block: " + block));
        int eid = b.effectIdForInstance(Math.max(1, instance))
                .orElseThrow(() -> new IllegalArgumentException("Invalid instance " + instance + " for " + b.family()));

        synchronized (lock) {
            FullRigSnapshot snap = readFullRigSnapshot();
            if (!snap.connected()) {
                return new WriteVerificationResult(false, eid, -1, b.family(), "On grid", "Disconnected", 0, 0,
                        "FM9 disconnected");
            }
            if (snap.blocks().stream().anyMatch(x -> x.effectId() == eid)) {
                return new WriteVerificationResult(true, eid, -1, b.family(), "On grid", "Already on grid", eid, eid,
                        b.gridLabel() + " " + instance + " is already placed on the grid");
            }

            int ampCol = snap.blocks().stream()
                    .filter(x -> "AMP".equals(x.family()))
                    .mapToInt(RigBlockSnapshot::gridCol)
                    .findFirst()
                    .orElse(5);
            int cabCol = snap.blocks().stream()
                    .filter(x -> "CAB".equals(x.family()))
                    .mapToInt(RigBlockSnapshot::gridCol)
                    .findFirst()
                    .orElse(ampCol + 1);

            String pos = position == null ? "any" : position.strip().toLowerCase(Locale.ROOT);
            GridCell chosenShunt = null;
            for (GridCell cell : snap.gridCells()) {
                if (!cell.shunt()) {
                    continue;
                }
                if ("pre".equals(pos) && cell.col() < ampCol) {
                    chosenShunt = cell;
                    break;
                } else if ("post".equals(pos) && cell.col() > cabCol) {
                    chosenShunt = cell;
                    break;
                } else if ("any".equals(pos) || pos.isBlank()) {
                    chosenShunt = cell;
                    break;
                }
            }
            if (chosenShunt == null) {
                // Fallback to any available shunt on the active chain
                chosenShunt = snap.gridCells().stream().filter(GridCell::shunt).findFirst().orElse(null);
            }
            if (chosenShunt == null) {
                return new WriteVerificationResult(false, eid, -1, b.family(), "Shunt slot", "No free shunt", 0, 0,
                        "No free shunt cell available on active FM9 signal path for " + b.family());
            }

            int cellIdx = chosenShunt.col() * Fm9SysexProtocol.WIRE_GRID_ROWS + chosenShunt.wireRow();
            transport.transact(
                    Fm9SysexProtocol.buildGridSelectCell(cellIdx),
                    f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_SELECT,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            transport.transact(
                    Fm9SysexProtocol.buildGridPlaceBlock(eid, cellIdx),
                    f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_PLACE,
                    REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
            sleepQuietly(transport.postWriteSettleMillis());
            cachedRigSnapshot = null;

            FullRigSnapshot after = readFullRigSnapshot();
            boolean placed = after.blocks().stream().anyMatch(x -> x.effectId() == eid);
            return new WriteVerificationResult(
                    placed, eid, -1, b.family(),
                    "Row " + (chosenShunt.row() + 1) + " Col " + (chosenShunt.col() + 1),
                    placed ? "Placed" : "Not found in 0x13 status dump",
                    eid, placed ? eid : 0,
                    placed
                            ? ("Placed " + b.gridLabel() + " " + instance + " at Row "
                                    + (chosenShunt.row() + 1) + ", Col " + (chosenShunt.col() + 1))
                            : ("FM9 did not confirm placement of " + b.gridLabel() + " " + instance));
        }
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
                    transmitWriteOpLocked(b, op);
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
            return List.copyOf(resultsByIndex.values());
        }
    }

    private void transmitWriteOpLocked(BlockSpec b, PendingWriteOp op) {
        if (op.discreteOrdinal()) {
            transport.send(Fm9SysexProtocol.buildDiscreteOrdinalSet(op.effectId(), op.pid(), op.targetOrdinal()));
        } else {
            ParamSpec p = b.paramByPid(op.pid()).orElseThrow();
            float norm = (float) Fm9TaperLaws.displayToNormalized(p, op.targetDisplayValue());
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

    /** Arms the Undo &amp; Slot-A buffer immediately prior to a confirmed plan apply. */
    public RawEditBufferSnapshot armPreApplyUndoSnapshot(String summary) {
        synchronized (lock) {
            RawEditBufferSnapshot snap = captureSnapshot(summary);
            if (snap != null && !snap.blocksByEffectId().isEmpty()) {
                this.undoSnapshot = snap;
                this.slotASnapshot = snap;
                this.slotBSnapshot = null;
                this.currentlyOnSlotA = false; // post-apply state becomes the new B state!
            }
            return snap;
        }
    }

    public Fm9SnapshotStatus snapshotStatus() {
        synchronized (lock) {
            boolean undoOk = undoSnapshot != null && !undoSnapshot.blocksByEffectId().isEmpty();
            String sum = undoOk ? undoSnapshot.summary() : "";
            boolean aOk = slotASnapshot != null;
            boolean bOk = slotBSnapshot != null || (!currentlyOnSlotA && slotASnapshot != null);
            return new Fm9SnapshotStatus(undoOk, sum, aOk, bOk);
        }
    }

    public boolean undo() {
        synchronized (lock) {
            if (undoSnapshot == null || !transport.isConnected()) {
                return false;
            }
            boolean ok = restoreSnapshot(undoSnapshot);
            if (ok) {
                undoSnapshot = null;
                currentlyOnSlotA = true;
            }
            return ok;
        }
    }

    public boolean toggleAb() {
        synchronized (lock) {
            if (!transport.isConnected() || slotASnapshot == null) {
                return false;
            }
            if (!currentlyOnSlotA) {
                // Currently hearing post-apply (B); capture live state into slotBSnapshot and switch to A
                this.slotBSnapshot = captureSnapshot("Slot B");
                boolean ok = restoreSnapshot(slotASnapshot);
                if (ok) {
                    currentlyOnSlotA = true;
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

    @Override
    public RawEditBufferSnapshot captureSnapshot(String summary) {
        synchronized (lock) {
            FullRigSnapshot rig = readFullRigSnapshot();
            if (!rig.connected()) {
                return new RawEditBufferSnapshot(summary, -1, 1, Map.of(), System.nanoTime());
            }
            Map<Integer, RawBlockBuffer> map = new LinkedHashMap<>();
            for (RigBlockSnapshot blk : rig.blocks()) {
                int stride = blk.channelStride();
                int start = blk.channelIndex() * stride;
                int end = Math.min(blk.rawAllChannelsWire16().length, start + stride);
                int[] chSlice = (start >= 0 && end > start)
                        ? Arrays.copyOfRange(blk.rawAllChannelsWire16(), start, end)
                        : new int[0];
                map.put(blk.effectId(), new RawBlockBuffer(
                        blk.effectId(), blk.bypassed(), blk.channelIndex(), blk.channelsSupported(), chSlice));
            }
            return new RawEditBufferSnapshot(summary, rig.presetNumber(), rig.activeScene(), map, System.nanoTime());
        }
    }

    @Override
    public boolean restoreSnapshot(RawEditBufferSnapshot snapshot) {
        if (snapshot == null || snapshot.blocksByEffectId().isEmpty()) {
            return false;
        }
        synchronized (lock) {
            if (!transport.isConnected()) {
                return false;
            }
            boolean allOk = true;
            for (RawBlockBuffer target : snapshot.blocksByEffectId().values()) {
                Optional<BlockSpec> bOpt = catalog.blockByEffectId(target.effectId());
                if (bOpt.isEmpty()) {
                    continue;
                }
                BlockSpec b = bOpt.get();

                // Restore channel and bypass first
                transport.transact(
                        Fm9SysexProtocol.buildSetChannel(target.effectId(), target.channelIndex()),
                        f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_CHANNEL,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);
                transport.transact(
                        Fm9SysexProtocol.buildSetBypass(target.effectId(), target.bypassed()),
                        f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_BYPASS,
                        REPLY_TIMEOUT_MS, QUIET_TIMEOUT_MS);

                BulkDumpResult curDump = bulkReadLocked(target.effectId());
                int stride = Math.max(1, curDump.words().length / Math.max(1, target.channelsSupported()));
                int base = target.channelIndex() * stride;

                List<Integer> changedPids = new ArrayList<>();
                for (ParamSpec p : b.params()) {
                    int pid = p.pid();
                    if (pid >= target.activeChannelWire16().length || base + pid >= curDump.words().length) {
                        continue;
                    }
                    int wantWire = target.activeChannelWire16()[pid];
                    int curWire = curDump.words()[base + pid];
                    if (wantWire == curWire) {
                        continue;
                    }
                    changedPids.add(pid);
                    // Primary restore attempt: use 0x52 wire/65534f for cont or 0, 0x09 (float)wire for known discrete>0
                    if (Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
                        transport.send(Fm9SysexProtocol.buildDiscreteOrdinalSet(target.effectId(), pid, wantWire));
                    } else {
                        transport.send(Fm9SysexProtocol.buildContinuousSet(
                                target.effectId(), pid, wantWire / (float) Fm9TaperLaws.MAX_WIRE16));
                    }
                }

                if (!changedPids.isEmpty()) {
                    sleepQuietly(transport.postWriteSettleMillis());
                    BulkDumpResult afterDump = bulkReadLocked(target.effectId());
                    List<Integer> fallback09 = new ArrayList<>();
                    for (int pid : changedPids) {
                        int wantWire = target.activeChannelWire16()[pid];
                        int gotWire = (base + pid < afterDump.words().length) ? afterDump.words()[base + pid] : -1;
                        if (Math.abs(gotWire - wantWire) > 1 && wantWire > 0) {
                            // ADR-3.3 lossless fallback: retry via 0x09 (float) wantWire for integer ordinals
                            fallback09.add(pid);
                            transport.send(Fm9SysexProtocol.buildRawSet(
                                    Fm9SysexProtocol.SUB_SET_DISCRETE, target.effectId(), pid, (float) wantWire));
                        }
                    }
                    if (!fallback09.isEmpty()) {
                        sleepQuietly(transport.postWriteSettleMillis());
                        BulkDumpResult finalDump = bulkReadLocked(target.effectId());
                        for (int pid : fallback09) {
                            int wantWire = target.activeChannelWire16()[pid];
                            int gotWire = (base + pid < finalDump.words().length) ? finalDump.words()[base + pid] : -1;
                            if (Math.abs(gotWire - wantWire) > 1) {
                                allOk = false;
                            }
                        }
                    }
                }
            }
            cachedRigSnapshot = null;
            return allOk;
        }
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
