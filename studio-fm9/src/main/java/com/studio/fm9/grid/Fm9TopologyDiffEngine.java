package com.studio.fm9.grid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.grid.Fm9GridModel.CableEdge;
import com.studio.fm9.grid.Fm9GridModel.CellState;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * Pure minimal topological diff engine between two FM9 {@code 6 × 14} routing grids.
 *
 * <p>Single source of truth consumed by BOTH:
 * <ul>
 *   <li>{@link com.studio.fm9.sysex.Fm9DeviceClient} — glitch-safe minimal {@code 0x01 0x32} /
 *       {@code 0x01 0x35} hardware execution (zero traffic to untouched blocks, preserving Channels B–D);</li>
 *   <li>{@code Fm9GridCanvas} — visual proposed diff overlay ({@code +NEW}, {@code −DEL},
 *       {@code ⇄MOVE}, and dashed added/removed cables).</li>
 * </ul>
 */
public final class Fm9TopologyDiffEngine {

    public enum DiffKind {
        UNCHANGED,
        ADDED,
        REMOVED,
        MOVED
    }

    public record BlockDiff(
            int effectId,
            String family,
            int instance,
            String label,
            DiffKind kind,
            GridCoord from,
            GridCoord to
    ) {
        public BlockDiff {
            family = family == null ? "" : family;
            label = label == null ? family : label;
        }
    }

    public record ShuntDiff(int row, int col, boolean added) {
        public GridCoord coord() {
            return new GridCoord(row, col);
        }
    }

    public record WireCableOp(int srcCol, int srcRow, int dstCol, int dstRow, boolean connect) {
        public CableEdge toEdge() {
            return new CableEdge(srcRow, srcCol, dstRow, dstCol);
        }
    }

    public record Fm9GridDiff(
            List<BlockDiff> blocks,
            List<ShuntDiff> shunts,
            List<WireCableOp> disconnects,
            List<WireCableOp> connects,
            boolean hasStructuralChanges,
            String humanSummary
    ) {
        public Fm9GridDiff {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
            shunts = shunts == null ? List.of() : List.copyOf(shunts);
            disconnects = disconnects == null ? List.of() : List.copyOf(disconnects);
            connects = connects == null ? List.of() : List.copyOf(connects);
            humanSummary = humanSummary == null ? "" : humanSummary;
        }

        public static Fm9GridDiff none() {
            return new Fm9GridDiff(List.of(), List.of(), List.of(), List.of(), false, "No topology changes.");
        }

        public Optional<BlockDiff> blockDiffAtTarget(int row, int col) {
            for (BlockDiff bd : blocks) {
                if (bd.to() != null && bd.to().row() == row && bd.to().col() == col) {
                    return Optional.of(bd);
                }
            }
            return Optional.empty();
        }

        public Optional<BlockDiff> blockDiffAtSource(int row, int col) {
            for (BlockDiff bd : blocks) {
                if (bd.from() != null && bd.from().row() == row && bd.from().col() == col
                        && (bd.kind() == DiffKind.REMOVED || bd.kind() == DiffKind.MOVED)) {
                    return Optional.of(bd);
                }
            }
            return Optional.empty();
        }

        public Optional<ShuntDiff> shuntDiffAt(int row, int col) {
            for (ShuntDiff sd : shunts) {
                if (sd.row() == row && sd.col() == col) {
                    return Optional.of(sd);
                }
            }
            return Optional.empty();
        }

        public boolean isCableAdded(CableEdge edge) {
            for (WireCableOp op : connects) {
                if (op.srcCol() == edge.srcCol() && op.srcRow() == edge.srcRow()
                        && op.dstCol() == edge.dstCol() && op.dstRow() == edge.dstRow()) {
                    return true;
                }
            }
            return false;
        }

        public boolean isCableRemoved(CableEdge edge) {
            for (WireCableOp op : disconnects) {
                if (op.srcCol() == edge.srcCol() && op.srcRow() == edge.srcRow()
                        && op.dstCol() == edge.dstCol() && op.dstRow() == edge.dstRow()) {
                    return true;
                }
            }
            return false;
        }
    }

    private Fm9TopologyDiffEngine() {
    }

    public static Fm9GridDiff diffRaw(
            List<RawGridCell> currentRaw,
            List<RawGridCell> targetRaw,
            Fm9UnifiedCatalog catalog
    ) {
        return diff(
                Fm9GridModel.fromRawCells(currentRaw, catalog),
                Fm9GridModel.fromRawCells(targetRaw, catalog),
                catalog
        );
    }

    public static Fm9GridDiff diff(
            Fm9GridModel current,
            Fm9GridModel target,
            Fm9UnifiedCatalog catalog
    ) {
        Fm9GridModel cur = current != null ? current : Fm9GridModel.empty();
        Fm9GridModel tgt = target != null ? target : Fm9GridModel.empty();

        Map<Integer, GridCoord> curBlocks = cur.blockCoordsByEffectId();
        Map<Integer, GridCoord> tgtBlocks = tgt.blockCoordsByEffectId();

        Set<Integer> allEffectIds = new LinkedHashSet<>();
        allEffectIds.addAll(curBlocks.keySet());
        allEffectIds.addAll(tgtBlocks.keySet());

        List<BlockDiff> blockDiffs = new ArrayList<>();
        int addedCount = 0;
        int removedCount = 0;
        int movedCount = 0;

        for (int eid : allEffectIds) {
            GridCoord from = curBlocks.get(eid);
            GridCoord to = tgtBlocks.get(eid);
            String family = catalog != null
                    ? catalog.blockByEffectId(eid).map(BlockSpec::family).orElse("BLOCK")
                    : "BLOCK";
            int inst = catalog != null
                    ? catalog.blockByEffectId(eid).map(b -> b.instanceForEffectId(eid)).orElse(1)
                    : 1;
            String label = Fm9GridModel.labelFor(eid, catalog);

            DiffKind kind;
            if (from != null && to != null) {
                if (from.equals(to)) {
                    kind = DiffKind.UNCHANGED;
                } else {
                    kind = DiffKind.MOVED;
                    movedCount++;
                }
            } else if (to != null) {
                kind = DiffKind.ADDED;
                addedCount++;
            } else {
                kind = DiffKind.REMOVED;
                removedCount++;
            }
            blockDiffs.add(new BlockDiff(eid, family, inst, label, kind, from, to));
        }

        List<ShuntDiff> shuntDiffs = new ArrayList<>();
        int shuntsAdded = 0;
        int shuntsRemoved = 0;
        for (int r = 0; r < Fm9GridModel.ROWS; r++) {
            for (int c = 0; c < Fm9GridModel.COLS; c++) {
                CellState a = cur.cellAt(r, c);
                CellState b = tgt.cellAt(r, c);
                if (!a.shunt() && b.shunt()) {
                    shuntDiffs.add(new ShuntDiff(r, c, true));
                    shuntsAdded++;
                } else if (a.shunt() && b.isEmpty()) {
                    // Only emit explicit shunt removal when the target cell is truly empty. A shunt that a
                    // block replaces is not a ShuntDiff; cellsToClearBeforePlacement clears it first.
                    shuntDiffs.add(new ShuntDiff(r, c, false));
                    shuntsRemoved++;
                }
            }
        }

        List<WireCableOp> disconnects = new ArrayList<>();
        List<WireCableOp> connects = new ArrayList<>();
        for (int c = 1; c < Fm9GridModel.COLS; c++) {
            for (int dstRow = 0; dstRow < Fm9GridModel.ROWS; dstRow++) {
                int maskCur = cur.cellAt(dstRow, c).inRowMask();
                int maskTgt = tgt.cellAt(dstRow, c).inRowMask();
                int diffBits = maskCur ^ maskTgt;
                if (diffBits == 0) {
                    continue;
                }
                for (int srcRow = 0; srcRow < Fm9GridModel.ROWS; srcRow++) {
                    int bit = 1 << srcRow;
                    if ((diffBits & bit) == 0) {
                        continue;
                    }
                    if ((maskTgt & bit) != 0) {
                        connects.add(new WireCableOp(c - 1, srcRow, c, dstRow, true));
                    } else {
                        disconnects.add(new WireCableOp(c - 1, srcRow, c, dstRow, false));
                    }
                }
            }
        }

        disconnects.sort(Comparator.comparingInt(WireCableOp::dstCol)
                .thenComparingInt(WireCableOp::dstRow)
                .thenComparingInt(WireCableOp::srcRow));
        connects.sort(Comparator.comparingInt(WireCableOp::dstCol)
                .thenComparingInt(WireCableOp::dstRow)
                .thenComparingInt(WireCableOp::srcRow));

        boolean hasChanges = addedCount > 0 || removedCount > 0 || movedCount > 0
                || shuntsAdded > 0 || shuntsRemoved > 0
                || !disconnects.isEmpty() || !connects.isEmpty();

        List<String> summaryParts = new ArrayList<>();
        if (addedCount > 0) {
            summaryParts.add("+" + addedCount + " block" + (addedCount == 1 ? "" : "s"));
        }
        if (removedCount > 0) {
            summaryParts.add("-" + removedCount + " block" + (removedCount == 1 ? "" : "s"));
        }
        if (movedCount > 0) {
            summaryParts.add("⇄" + movedCount + " moved");
        }
        if (shuntsAdded > 0 || shuntsRemoved > 0) {
            summaryParts.add("shunts +" + shuntsAdded + "/-" + shuntsRemoved);
        }
        if (!connects.isEmpty() || !disconnects.isEmpty()) {
            summaryParts.add("cables +" + connects.size() + "/-" + disconnects.size());
        }
        String summary = summaryParts.isEmpty()
                ? "No topology changes."
                : String.join(", ", summaryParts);

        return new Fm9GridDiff(blockDiffs, shuntDiffs, disconnects, connects, hasChanges, summary);
    }

    /**
     * Computes the exact set of grid cells that must be cleared (deleted via {@code effectId=0})
     * before placements: every REMOVED and MOVED source, and every removed shunt.
     *
     * <p>Cells that hold a shunt being replaced by a block are intentionally NOT cleared up front:
     * empirically verified on FM9 FW 13.00, placing a block directly onto a shunt cell succeeds
     * ({@code ACK = 0x00}) and preserves both incoming and outgoing cables, while keeping the
     * existing shunt intact if the placement is refused or dropped (spending a shunt is one-way
     * on presets that already hold shunts). If a unit ever rejects placing onto an occupied shunt
     * ({@code ACK = 0x02}), {@link com.studio.fm9.sysex.Fm9DeviceClient} clears that cell and retries.
     *
     * @param current the grid the diff was computed from (kept for signature compatibility)
     */
    public static List<GridCoord> cellsToClearBeforePlacement(Fm9GridDiff diff, Fm9GridModel current) {
        Map<Integer, GridCoord> unique = new LinkedHashMap<>();
        for (BlockDiff bd : diff.blocks()) {
            if ((bd.kind() == DiffKind.REMOVED || bd.kind() == DiffKind.MOVED) && bd.from() != null) {
                unique.put(bd.from().cellIndex(), bd.from());
            }
        }
        for (ShuntDiff sd : diff.shunts()) {
            if (!sd.added()) {
                GridCoord coord = sd.coord();
                unique.put(coord.cellIndex(), coord);
            }
        }
        List<GridCoord> out = new ArrayList<>(unique.values());
        out.sort(Comparator.comparingInt(GridCoord::col).thenComparingInt(GridCoord::row));
        return List.copyOf(out);
    }

    /** Formats concrete mismatched blocks, shunts, and cables for diagnostic logs and failure reports. */
    public static String describeResidual(Fm9GridDiff residual) {
        if (residual == null || !residual.hasStructuralChanges()) {
            return "none";
        }
        List<String> items = new ArrayList<>();
        for (BlockDiff bd : residual.blocks()) {
            switch (bd.kind()) {
                case ADDED -> items.add("missing " + bd.label() + "@" + (bd.to() != null ? bd.to().displayTag() : "?"));
                case REMOVED -> items.add("extra " + bd.label() + "@" + (bd.from() != null ? bd.from().displayTag() : "?"));
                case MOVED -> items.add("misplaced " + bd.label() + "("
                        + (bd.from() != null ? bd.from().displayTag() : "?") + "->"
                        + (bd.to() != null ? bd.to().displayTag() : "?") + ")");
                case UNCHANGED -> { }
            }
        }
        for (ShuntDiff sd : residual.shunts()) {
            items.add((sd.added() ? "missing shunt@" : "extra shunt@") + sd.coord().displayTag());
        }
        for (WireCableOp op : residual.connects()) {
            items.add("missing cable R" + (op.srcRow() + 1) + ":C" + (op.srcCol() + 1)
                    + "->R" + (op.dstRow() + 1) + ":C" + (op.dstCol() + 1));
        }
        for (WireCableOp op : residual.disconnects()) {
            items.add("extra cable R" + (op.srcRow() + 1) + ":C" + (op.srcCol() + 1)
                    + "->R" + (op.dstRow() + 1) + ":C" + (op.dstCol() + 1));
        }
        return String.join(", ", items);
    }
}
