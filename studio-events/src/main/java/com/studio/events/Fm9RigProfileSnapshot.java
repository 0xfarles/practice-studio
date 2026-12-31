package com.studio.events;

import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Pure JSON-serializable volatile Fractal FM9 rig layout &amp; 4-channel tone snapshot
 * embedded inside {@code StudioProfileSnapshot}. Zero Swing/AWT references.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9RigProfileSnapshot(
        int presetNumber,
        String presetName,
        int activeScene,
        int tempoBpm,
        List<SavedGridCell> occupiedCells,
        List<SavedBlockState> blocks,
        String firmwareVersion
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SavedGridCell(
            int wireRow,
            int col,
            int effectId,
            boolean shunt,
            int inRowMask
    ) {
        public SavedGridCell {
            inRowMask = inRowMask & 0x3F;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SavedBlockState(
            int effectId,
            String family,
            int instance,
            boolean bypassed,
            int channelIndex,
            int channelsSupported,
            String activeSubtype,
            int channelStride,
            int[] allChannelsWire16
    ) {
        public SavedBlockState {
            family = family == null ? "" : family;
            activeSubtype = activeSubtype == null ? "" : activeSubtype;
            allChannelsWire16 = allChannelsWire16 == null
                    ? new int[0]
                    : Arrays.copyOf(allChannelsWire16, allChannelsWire16.length);
        }
    }

    public Fm9RigProfileSnapshot {
        presetName = presetName == null ? "" : presetName.strip();
        occupiedCells = occupiedCells == null ? List.of() : List.copyOf(occupiedCells);
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
        firmwareVersion = firmwareVersion == null ? "" : firmwareVersion.strip();
    }

    /** Snapshot without a firmware stamp (profiles saved before the stamp existed load this way). */
    public Fm9RigProfileSnapshot(
            int presetNumber,
            String presetName,
            int activeScene,
            int tempoBpm,
            List<SavedGridCell> occupiedCells,
            List<SavedBlockState> blocks
    ) {
        this(presetNumber, presetName, activeScene, tempoBpm, occupiedCells, blocks, "");
    }

    public boolean isEmpty() {
        return occupiedCells.isEmpty() && blocks.isEmpty();
    }

    /** Number of saved cells that hold a block or a shunt (cable-only cells do not count). */
    public int placedCellCount() {
        int n = 0;
        for (SavedGridCell c : occupiedCells) {
            if (c.effectId() > 0 || c.shunt()) {
                n++;
            }
        }
        return n;
    }

    /**
     * False for a rig that lists blocks but places nothing on the grid. That shape can only come
     * from an incomplete capture, and restoring it would clear the live grid.
     */
    public boolean hasUsableGrid() {
        return blocks.isEmpty() || placedCellCount() > 0;
    }

    public String shortTag() {
        if (isEmpty()) {
            return "";
        }
        String p = presetName.isBlank() ? ("Preset #" + presetNumber) : presetName;
        return "FM9: " + p + " (" + blocks.size() + " blocks)";
    }
}
