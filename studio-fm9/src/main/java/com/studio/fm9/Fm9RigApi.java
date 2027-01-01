package com.studio.fm9;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * Direct programmatic zero-LLM Java API for reading, mutating, snapshotting,
 * and restoring the Fractal FM9 volatile edit buffer over USB-MIDI.
 */
public interface Fm9RigApi extends AutoCloseable {

    int MIN_TEMPO_BPM = 30;
    int MAX_TEMPO_BPM = 250;
    int FM9_GRID_ROWS = 6;
    int FM9_GRID_COLS = 14;

    record GridCell(
            int row,
            int wireRow,
            int col,
            int effectId,
            boolean shunt,
            String label,
            int inRowMask
    ) {
        public GridCell {
            label = label == null ? "" : label;
            inRowMask = inRowMask & 0x3F;
        }

        public GridCell(int row, int wireRow, int col, int effectId, boolean shunt, String label) {
            this(row, wireRow, col, effectId, shunt, label, 0);
        }

        public boolean isEmpty() {
            return effectId == 0 && !shunt;
        }

        public boolean hasIncomingFrom(int srcRow) {
            return srcRow >= 0 && srcRow < FM9_GRID_ROWS && (inRowMask & (1 << srcRow)) != 0;
        }
    }

    record ModifierBinding(
            int slotEffectId,
            int sourceOrdinal,
            String sourceLabel,
            int targetEffectId,
            int targetPid
    ) {
        public ModifierBinding {
            sourceLabel = sourceLabel == null ? "" : sourceLabel;
        }
    }

    record DecodedParamValue(
            int pid,
            String name,
            String displayLabel,
            String type,
            int wire16,
            double numericValue,
            String optionLabel,
            String formattedValue,
            String unit,
            boolean activeOnSubtype,
            boolean modifierDriven,
            String modifierSource
    ) {
        public DecodedParamValue {
            name = name == null ? "" : name;
            displayLabel = displayLabel == null ? "" : displayLabel;
            type = type == null ? "cont" : type;
            optionLabel = optionLabel == null ? "" : optionLabel;
            formattedValue = formattedValue == null ? "" : formattedValue;
            unit = unit == null ? "" : unit;
            modifierSource = modifierSource == null ? "" : modifierSource;
        }
    }

    record RigBlockSnapshot(
            int effectId,
            String family,
            int instance,
            String gridLabel,
            boolean bypassed,
            int channelIndex,
            int channelsSupported,
            String activeSubtype,
            int gridRow,
            int gridCol,
            Map<String, DecodedParamValue> params,
            int[] rawAllChannelsWire16
    ) {
        public RigBlockSnapshot {
            family = family == null ? "" : family;
            gridLabel = gridLabel == null ? family : gridLabel;
            activeSubtype = activeSubtype == null ? "" : activeSubtype;
            params = params == null ? Map.of() : Collections.unmodifiableSequencedMap(new LinkedHashMap<>(params));
            rawAllChannelsWire16 = rawAllChannelsWire16 == null
                    ? new int[0]
                    : Arrays.copyOf(rawAllChannelsWire16, rawAllChannelsWire16.length);
        }

        public String channelLetter() {
            return String.valueOf((char) ('A' + Math.clamp(channelIndex, 0, 3)));
        }

        public int channelStride() {
            return channelsSupported <= 0 ? rawAllChannelsWire16.length
                    : rawAllChannelsWire16.length / Math.max(1, channelsSupported);
        }

        public int activeChannelWire16(int pid) {
            int stride = channelStride();
            int idx = channelIndex * stride + pid;
            return (idx >= 0 && idx < rawAllChannelsWire16.length) ? rawAllChannelsWire16[idx] : 0;
        }
    }

    record FullRigSnapshot(
            boolean connected,
            String firmwareVersion,
            int presetNumber,
            String presetName,
            int activeScene,
            String activeSceneName,
            List<Fm9Models.Fm9SceneInfo> scenes,
            int tempoBpm,
            List<GridCell> gridCells,
            List<RigBlockSnapshot> blocks,
            List<ModifierBinding> modifiers,
            long capturedAtNanos,
            String errorMessage,
            double hardwareCpuPct
    ) {
        public FullRigSnapshot {
            firmwareVersion = firmwareVersion == null ? "" : firmwareVersion;
            presetName = presetName == null ? "" : presetName;
            activeSceneName = activeSceneName == null ? "" : activeSceneName;
            scenes = scenes == null ? List.of() : List.copyOf(scenes);
            gridCells = gridCells == null ? List.of() : List.copyOf(gridCells);
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
            modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
            errorMessage = errorMessage == null ? "" : errorMessage;
            if (!Double.isFinite(hardwareCpuPct) || hardwareCpuPct < 0.0 || hardwareCpuPct > 100.0) {
                hardwareCpuPct = -1.0;
            }
        }

        public FullRigSnapshot(
                boolean connected,
                String firmwareVersion,
                int presetNumber,
                String presetName,
                int activeScene,
                String activeSceneName,
                List<Fm9Models.Fm9SceneInfo> scenes,
                int tempoBpm,
                List<GridCell> gridCells,
                List<RigBlockSnapshot> blocks,
                List<ModifierBinding> modifiers,
                long capturedAtNanos,
                String errorMessage
        ) {
            this(connected, firmwareVersion, presetNumber, presetName, activeScene, activeSceneName,
                    scenes, tempoBpm, gridCells, blocks, modifiers, capturedAtNanos, errorMessage, -1.0);
        }

        public static FullRigSnapshot disconnected(String reason) {
            return new FullRigSnapshot(
                    false, "", -1, "", 1, "",
                    List.of(), 120, List.of(), List.of(), List.of(),
                    System.nanoTime(), reason == null ? "FM9 disconnected" : reason, -1.0);
        }

        public boolean hasHardwareCpu() {
            return hardwareCpuPct >= 0.0 && hardwareCpuPct <= 100.0;
        }

        public String presetLabel() {
            return presetNumber >= 0 ? String.format(java.util.Locale.ROOT, "%03d", presetNumber) : "";
        }
    }

    /**
     * Real-time hardware telemetry read over passive USB-MIDI ({@code 0x01 0x37} CPU % and
     * {@code 0x01 0x10} live signal / Amp monitor PIDs). Unread channels carry {@code Double.NaN}
     * (or {@code -1.0} for {@code hardwareCpuPct}).
     */
    record Fm9LiveTelemetry(
            boolean connected,
            double hardwareCpuPct,
            double in1Linear,
            double out1LeftLinear,
            double out1RightLinear,
            double out2LeftLinear,
            double out2RightLinear,
            double ampVccMon,
            double ampGainMon,
            double ampInDynMon,
            double ampPlateLinear,
            long timestampNanos
    ) {
        public static Fm9LiveTelemetry disconnected() {
            return new Fm9LiveTelemetry(false, -1.0,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN, System.nanoTime());
        }

        public boolean hasHardwareCpu() {
            return Double.isFinite(hardwareCpuPct) && hardwareCpuPct >= 0.0 && hardwareCpuPct <= 100.0;
        }

        public boolean hasOut1() {
            return Double.isFinite(out1LeftLinear) || Double.isFinite(out1RightLinear);
        }

        public boolean hasIn1() {
            return Double.isFinite(in1Linear);
        }

        public boolean hasAmpMonitors() {
            return Double.isFinite(ampVccMon) || Double.isFinite(ampGainMon) || Double.isFinite(ampInDynMon);
        }
    }

    record RawBlockBuffer(
            int effectId,
            boolean bypassed,
            int channelIndex,
            int channelsSupported,
            int[] allChannelsWire16,
            int channelStride
    ) {
        public RawBlockBuffer {
            allChannelsWire16 = allChannelsWire16 == null
                    ? new int[0]
                    : Arrays.copyOf(allChannelsWire16, allChannelsWire16.length);
            int chCount = Math.max(1, channelsSupported);
            channelStride = channelStride > 0
                    ? channelStride
                    : (allChannelsWire16.length / chCount);
        }

        /** Backwards-compatible 5-arg constructor storing a single active-channel wire16 slice. */
        public RawBlockBuffer(
                int effectId,
                boolean bypassed,
                int channelIndex,
                int channelsSupported,
                int[] activeChannelWire16
        ) {
            this(effectId, bypassed, channelIndex, channelsSupported,
                    packSingleChannel(activeChannelWire16, channelIndex, channelsSupported),
                    activeChannelWire16 == null ? 0 : activeChannelWire16.length);
        }

        private static int[] packSingleChannel(int[] slice, int channelIndex, int channelsSupported) {
            if (slice == null || slice.length == 0) {
                return new int[0];
            }
            int chCount = Math.max(1, channelsSupported);
            int ch = Math.clamp(channelIndex, 0, chCount - 1);
            int[] all = new int[chCount * slice.length];
            System.arraycopy(slice, 0, all, ch * slice.length, slice.length);
            return all;
        }

        public int[] activeChannelWire16() {
            return channelWire16(channelIndex);
        }

        public int[] channelWire16(int ch0To3) {
            if (channelStride <= 0 || allChannelsWire16.length == 0) {
                return new int[0];
            }
            int ch = Math.clamp(ch0To3, 0, Math.max(1, channelsSupported) - 1);
            int start = ch * channelStride;
            int end = Math.min(allChannelsWire16.length, start + channelStride);
            return (start >= 0 && end > start)
                    ? Arrays.copyOfRange(allChannelsWire16, start, end)
                    : new int[0];
        }
    }

    record RawEditBufferSnapshot(
            String summary,
            int presetNumber,
            int activeScene,
            Map<Integer, RawBlockBuffer> blocksByEffectId,
            List<RawGridCell> rawWireGrid,
            long capturedAtNanos
    ) {
        public RawEditBufferSnapshot {
            summary = summary == null ? "" : summary;
            blocksByEffectId = blocksByEffectId == null ? Map.of() : Map.copyOf(blocksByEffectId);
            rawWireGrid = rawWireGrid == null ? List.of() : List.copyOf(rawWireGrid);
        }

        /** Backwards-compatible 5-arg constructor without raw grid cells. */
        public RawEditBufferSnapshot(
                String summary,
                int presetNumber,
                int activeScene,
                Map<Integer, RawBlockBuffer> blocksByEffectId,
                long capturedAtNanos
        ) {
            this(summary, presetNumber, activeScene, blocksByEffectId, List.of(), capturedAtNanos);
        }

        /** True when this snapshot carries the full {@code 6 × 14} wire grid (all 84 cells). */
        public boolean hasFullGrid() {
            return rawWireGrid.size() == FM9_GRID_ROWS * FM9_GRID_COLS;
        }

        /** Number of captured grid cells that hold a block or a shunt. */
        public int occupiedCellCount() {
            int n = 0;
            for (RawGridCell rc : rawWireGrid) {
                if (rc.effectId() > 0 || rc.shunt()) {
                    n++;
                }
            }
            return n;
        }

        /**
         * True when the snapshot came from one complete, successful rig read: a known preset and
         * all 84 grid cells. A truly empty preset (no blocks, empty grid) is complete; a snapshot
         * taken while the FM9 did not answer is not, and must never be armed as an Undo point.
         */
        public boolean isCompleteCapture() {
            return presetNumber >= 0 && hasFullGrid() && isSelfConsistent();
        }

        /**
         * False for the one shape that can only come from a failed or partial read: blocks were
         * captured but the grid shows nothing placed. Restoring that would wipe the live grid.
         */
        public boolean isSelfConsistent() {
            return rawWireGrid.isEmpty() || blocksByEffectId.isEmpty() || occupiedCellCount() > 0;
        }
    }

    record TopologyApplyResult(
            boolean ok,
            int cellsWritten,
            int cablesChanged,
            String summary,
            List<String> details
    ) {
        public TopologyApplyResult {
            summary = summary == null ? "" : summary;
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    record LiveParamWrite(
            int pid,
            boolean discreteOrdinal,
            int ordinal,
            double displayValue
    ) {
        public static LiveParamWrite discrete(int pid, int ordinal) {
            return new LiveParamWrite(pid, true, ordinal, ordinal);
        }

        public static LiveParamWrite continuous(int pid, double displayValue) {
            return new LiveParamWrite(pid, false, 0, displayValue);
        }
    }

    record SceneProbeResult(
            int scene1To8,
            int presetNumber
    ) {
    }

    record WriteVerificationResult(
            boolean ok,
            int effectId,
            int pid,
            String paramName,
            String expectedDescription,
            String actualDescription,
            int expectedWire16,
            int actualWire16,
            String message
    ) {
        public WriteVerificationResult {
            paramName = paramName == null ? "" : paramName;
            expectedDescription = expectedDescription == null ? "" : expectedDescription;
            actualDescription = actualDescription == null ? "" : actualDescription;
            message = message == null ? "" : message;
        }
    }

    boolean isConnected();

    String queryFirmwareVersion();

    FullRigSnapshot readFullRigSnapshot();

    /** Reads exact real-time hardware DSP CPU % via {@code 0x01 0x37} when supported. */
    default Optional<Double> readHardwareCpuPct() {
        return Optional.empty();
    }

    /**
     * Reads live hardware meters via passive {@code 0x01 0x10} + {@code 0x01 0x37} without mutating
     * the edit buffer or flipping {@code EDITED}.
     */
    default Optional<Fm9LiveTelemetry> readLiveTelemetry(
            boolean includeInput,
            boolean includeAmpMonitors,
            boolean includeOut2
    ) {
        return Optional.empty();
    }

    /**
     * Fast hardware scene heartbeat ({@code 0x0C 7F}, ~4 ms on FW 13.00), chaining a single
     * {@code 0x0D 7F 7F} preset check only when the scene changed or {@code expectedPresetNumber < 0}.
     */
    default Optional<SceneProbeResult> probeActiveSceneFast(int expectedPresetNumber) {
        return Optional.empty();
    }

    WriteVerificationResult setParam(String block, int instance, String param, double displayValue);

    WriteVerificationResult setEnum(String block, int instance, String param, String optionLabel);

    WriteVerificationResult setType(String block, int instance, String subtypeName);

    WriteVerificationResult setCab(int instance, int slot1To4, int bank, int ordinal);

    boolean setBypass(String block, int instance, boolean bypassed);

    boolean setChannel(String block, int instance, String channelAtoD);

    boolean setScene(int scene1To8);

    boolean setTempo(int bpm);

    /**
     * Low-latency fire-and-forget live parameter burst ({@code 0x01 0x09 / 0x52}) for real-time
     * musical sync. Never clobbers {@code Undo} or {@code A/B} snapshots and never blocks on
     * {@code 0x1F} bulk-read settle.
     */
    default boolean sendLiveParamsFast(int effectId, List<LiveParamWrite> writes) {
        return false;
    }

    WriteVerificationResult addBlock(String block, int instance, String position);

    TopologyApplyResult applyTargetGrid(Fm9GridModel targetGrid);

    WriteVerificationResult placeBlockAt(String block, int instance, int row, int col);

    WriteVerificationResult placeShuntAt(int row, int col);

    WriteVerificationResult deleteCell(int row, int col, boolean bridgeWithShunt);

    boolean setCable(int srcRow, int srcCol, int dstRow, int dstCol, boolean connect);

    RawEditBufferSnapshot captureSnapshot(String summary);

    boolean restoreSnapshot(RawEditBufferSnapshot snapshot);

    @Override
    void close();
}

/** Package helper to avoid extra import clutter for SequencedMap wrapping. */
final class Collections {
    private Collections() {
    }

    static <K, V> Map<K, V> unmodifiableSequencedMap(LinkedHashMap<K, V> map) {
        return java.util.Collections.unmodifiableMap(map);
    }
}
