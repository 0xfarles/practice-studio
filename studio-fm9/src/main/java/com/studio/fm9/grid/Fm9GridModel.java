package com.studio.fm9.grid;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.GridCell;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * Immutable representation of the Fractal FM9 {@code 6 × 14} ({@code 84}-cell)
 * routing grid, including placed block {@code effectId}s, shunts, and explicit
 * column-stepped {@code 0x01 0x35} incoming-cable bitmasks ({@code inRowMask6}).
 *
 * <p>Coordinates are 0-based internally ({@code row ∈ [0..5]}, {@code col ∈ [0..13]})
 * matching {@code wireRow == row} directly with zero projection loss; the factory
 * main signal spine sits at {@link #SPINE_ROW} ({@code 2}, displayed as {@code R3}).
 */
public final class Fm9GridModel {

    public static final int ROWS = Fm9SysexProtocol.WIRE_GRID_ROWS; // 6
    public static final int COLS = Fm9SysexProtocol.WIRE_GRID_COLS; // 14
    /** Factory main signal chain row (0-based index 2 = UI Row 3). */
    public static final int SPINE_ROW = 2;
    /** Row assignment spread order: spine, nearest alternating above/below, R6 headroom last. */
    public static final int[] ROW_SPREAD_ORDER = {2, 1, 3, 0, 4, 5};

    public record GridCoord(int row, int col) {
        public GridCoord {
            if (row < 0 || row >= ROWS || col < 0 || col >= COLS) {
                throw new IllegalArgumentException(
                        "Grid coordinate out of 6x14 bounds: row=" + row + ", col=" + col);
            }
        }

        public int cellIndex() {
            return col * ROWS + row;
        }

        public String displayTag() {
            return "R" + (row + 1) + ":C" + (col + 1);
        }
    }

    public record CableEdge(int srcRow, int srcCol, int dstRow, int dstCol) {
        public CableEdge {
            if (srcRow < 0 || srcRow >= ROWS || dstRow < 0 || dstRow >= ROWS
                    || srcCol < 0 || srcCol >= COLS - 1 || dstCol != srcCol + 1) {
                throw new IllegalArgumentException(
                        "Illegal column-stepped cable edge: R" + (srcRow + 1) + ":C" + (srcCol + 1)
                                + " -> R" + (dstRow + 1) + ":C" + (dstCol + 1));
            }
        }
    }

    public record CellState(
            int row,
            int col,
            int effectId,
            boolean shunt,
            int inRowMask,
            String label
    ) {
        public CellState {
            inRowMask = inRowMask & 0x3F;
            label = label == null ? "" : label;
        }

        public boolean isEmpty() {
            return effectId == 0 && !shunt;
        }

        public boolean isBlock() {
            return effectId > 0 && !shunt;
        }

        public boolean hasIncomingFrom(int srcRow) {
            return srcRow >= 0 && srcRow < ROWS && (inRowMask & (1 << srcRow)) != 0;
        }

        public GridCoord coord() {
            return new GridCoord(row, col);
        }
    }

    private final CellState[][] grid;
    private final Map<Integer, GridCoord> coordByEffectId;

    private Fm9GridModel(CellState[][] cells) {
        this.grid = new CellState[ROWS][COLS];
        Map<Integer, GridCoord> idx = new LinkedHashMap<>();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                CellState st = cells[r][c] != null
                        ? cells[r][c]
                        : new CellState(r, c, 0, false, 0, "");
                this.grid[r][c] = st;
                if (st.isBlock()) {
                    idx.put(st.effectId(), new GridCoord(r, c));
                }
            }
        }
        this.coordByEffectId = Map.copyOf(idx);
    }

    public static Fm9GridModel empty() {
        return new Builder().build();
    }

    public static Fm9GridModel fromRawCells(List<RawGridCell> rawCells, Fm9UnifiedCatalog catalog) {
        Builder b = new Builder();
        if (rawCells != null) {
            for (RawGridCell rc : rawCells) {
                if (rc.wireRow() < 0 || rc.wireRow() >= ROWS || rc.col() < 0 || rc.col() >= COLS) {
                    continue;
                }
                if (rc.shunt()) {
                    b.setShunt(rc.wireRow(), rc.col());
                } else if (rc.effectId() > 0) {
                    b.setBlock(rc.wireRow(), rc.col(), rc.effectId(), labelFor(rc.effectId(), catalog));
                }
                b.setInRowMask(rc.wireRow(), rc.col(), rc.inRowMask());
            }
        }
        return b.build();
    }

    public static Fm9GridModel fromGridCells(List<GridCell> cells, Fm9UnifiedCatalog catalog) {
        Builder b = new Builder();
        if (cells != null) {
            for (GridCell gc : cells) {
                int r = (gc.wireRow() >= 0 && gc.wireRow() < ROWS) ? gc.wireRow() : gc.row();
                int c = gc.col();
                if (r < 0 || r >= ROWS || c < 0 || c >= COLS) {
                    continue;
                }
                if (gc.shunt()) {
                    b.setShunt(r, c);
                } else if (gc.effectId() > 0) {
                    String lbl = gc.label().isBlank() ? labelFor(gc.effectId(), catalog) : gc.label();
                    b.setBlock(r, c, gc.effectId(), lbl);
                }
                b.setInRowMask(r, c, gc.inRowMask());
            }
        }
        return b.build();
    }

    public static Fm9GridModel fromSnapshot(FullRigSnapshot snap, Fm9UnifiedCatalog catalog) {
        if (snap == null || !snap.connected()) {
            return empty();
        }
        return fromGridCells(snap.gridCells(), catalog);
    }

    public CellState cellAt(int row, int col) {
        if (row < 0 || row >= ROWS || col < 0 || col >= COLS) {
            throw new IllegalArgumentException("Cell out of 6x14 bounds: row=" + row + ", col=" + col);
        }
        return grid[row][col];
    }

    public Optional<GridCoord> findEffectId(int effectId) {
        return Optional.ofNullable(coordByEffectId.get(effectId));
    }

    public Set<Integer> occupiedBlockEffectIds() {
        return coordByEffectId.keySet();
    }

    public Map<Integer, GridCoord> blockCoordsByEffectId() {
        return coordByEffectId;
    }

    public List<CellState> allCells() {
        List<CellState> out = new ArrayList<>(ROWS * COLS);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                out.add(grid[r][c]);
            }
        }
        return List.copyOf(out);
    }

    public List<CableEdge> cableEdges() {
        List<CableEdge> edges = new ArrayList<>();
        for (int c = 1; c < COLS; c++) {
            for (int dstRow = 0; dstRow < ROWS; dstRow++) {
                int mask = grid[dstRow][c].inRowMask();
                if (mask == 0) {
                    continue;
                }
                for (int srcRow = 0; srcRow < ROWS; srcRow++) {
                    if ((mask & (1 << srcRow)) != 0) {
                        edges.add(new CableEdge(srcRow, c - 1, dstRow, c));
                    }
                }
            }
        }
        return List.copyOf(edges);
    }

    public List<GridCoord> incomingNeighbors(int row, int col) {
        if (col <= 0) {
            return List.of();
        }
        int mask = grid[row][col].inRowMask();
        if (mask == 0) {
            return List.of();
        }
        List<GridCoord> out = new ArrayList<>();
        for (int srcRow = 0; srcRow < ROWS; srcRow++) {
            if ((mask & (1 << srcRow)) != 0) {
                out.add(new GridCoord(srcRow, col - 1));
            }
        }
        return List.copyOf(out);
    }

    public List<GridCoord> outgoingNeighbors(int row, int col) {
        if (col >= COLS - 1) {
            return List.of();
        }
        int bit = 1 << row;
        List<GridCoord> out = new ArrayList<>();
        for (int dstRow = 0; dstRow < ROWS; dstRow++) {
            if ((grid[dstRow][col + 1].inRowMask() & bit) != 0) {
                out.add(new GridCoord(dstRow, col + 1));
            }
        }
        return List.copyOf(out);
    }

    public List<RawGridCell> toRawWireCells() {
        List<RawGridCell> out = new ArrayList<>(ROWS * COLS);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                CellState st = grid[r][c];
                out.add(new RawGridCell(r, c, st.effectId(), st.shunt(), st.inRowMask()));
            }
        }
        return List.copyOf(out);
    }

    public List<GridCell> toGridCells() {
        List<GridCell> out = new ArrayList<>(ROWS * COLS);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                CellState st = grid[r][c];
                out.add(new GridCell(r, r, c, st.effectId(), st.shunt(), st.label(), st.inRowMask()));
            }
        }
        return List.copyOf(out);
    }

    public Builder toBuilder() {
        Builder b = new Builder();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                CellState st = grid[r][c];
                b.cells[r][c] = st;
            }
        }
        return b;
    }

    /**
     * Renders a compact, LLM-friendly 2D ASCII view of the {@code 6 × 14} routing grid
     * alongside explicit split/merge edge descriptions and placed instance counts.
     */
    public String renderAsciiGrid(FullRigSnapshot snap, Fm9UnifiedCatalog catalog) {
        Map<Integer, Boolean> bypassedByEid = new LinkedHashMap<>();
        if (snap != null) {
            for (RigBlockSnapshot blk : snap.blocks()) {
                bypassedByEid.put(blk.effectId(), blk.bypassed());
            }
        }

        StringBuilder sb = new StringBuilder(1024);
        sb.append("Col:  ");
        for (int c = 0; c < COLS; c++) {
            sb.append(String.format(Locale.ROOT, "C%02d      ", c + 1));
        }
        sb.append('\n');

        for (int r = 0; r < ROWS; r++) {
            sb.append("R").append(r + 1).append(":   ");
            for (int c = 0; c < COLS; c++) {
                CellState st = grid[r][c];
                String token;
                if (st.shunt()) {
                    token = "[shunt]";
                } else if (st.isBlock()) {
                    boolean byp = Boolean.TRUE.equals(bypassedByEid.get(st.effectId()));
                    String shortLbl = compactLabel(st.effectId(), st.label(), catalog);
                    token = "[" + shortLbl + (byp ? "*" : "") + "]";
                } else {
                    token = ".";
                }
                sb.append(String.format(Locale.ROOT, "%-9s", token));
            }
            sb.append('\n');
        }
        sb.append("(* = BYPASSED)\n");

        // Summarize signal flow & splits/merges concisely
        List<String> splits = new ArrayList<>();
        List<String> merges = new ArrayList<>();
        for (int c = 0; c < COLS; c++) {
            for (int r = 0; r < ROWS; r++) {
                CellState st = grid[r][c];
                if (st.isEmpty()) {
                    continue;
                }
                List<GridCoord> outs = outgoingNeighbors(r, c);
                if (outs.size() > 1) {
                    String targets = outs.stream()
                            .map(g -> nodeDesc(g, catalog))
                            .collect(Collectors.joining(", "));
                    splits.add(nodeDesc(st.coord(), catalog) + " -> {" + targets + "}");
                }
                List<GridCoord> ins = incomingNeighbors(r, c);
                if (ins.size() > 1) {
                    String srcs = ins.stream()
                            .map(g -> nodeDesc(g, catalog))
                            .collect(Collectors.joining(", "));
                    merges.add("{" + srcs + "} -> " + nodeDesc(st.coord(), catalog));
                }
            }
        }
        if (!splits.isEmpty()) {
            sb.append("Parallel Splits: ").append(String.join(" | ", splits)).append('\n');
        }
        if (!merges.isEmpty()) {
            sb.append("Parallel Merges: ").append(String.join(" | ", merges)).append('\n');
        }
        if (splits.isEmpty() && merges.isEmpty()) {
            List<String> serial = new ArrayList<>();
            for (int c = 0; c < COLS; c++) {
                for (int r = 0; r < ROWS; r++) {
                    CellState st = grid[r][c];
                    if (st.isBlock()) {
                        serial.add(compactLabel(st.effectId(), st.label(), catalog) + "(R" + (r + 1) + ":C" + (c + 1) + ")");
                    }
                }
            }
            if (!serial.isEmpty()) {
                sb.append("Signal Chain: ").append(String.join(" -> ", serial)).append('\n');
            }
        }

        // Placed instances summary
        if (catalog != null) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (int eid : coordByEffectId.keySet()) {
                catalog.blockByEffectId(eid).ifPresent(b -> counts.merge(b.family(), 1, Integer::sum));
            }
            if (!counts.isEmpty()) {
                String instLine = counts.entrySet().stream()
                        .map(e -> {
                            int max = catalog.block(e.getKey()).map(BlockSpec::maxInstances).orElse(1);
                            return e.getKey() + "(" + e.getValue() + "/" + max + ")";
                        })
                        .collect(Collectors.joining(", "));
                sb.append("Placed Instances: ").append(instLine).append('\n');
            }
        }
        return sb.toString().stripTrailing();
    }

    private String nodeDesc(GridCoord coord, Fm9UnifiedCatalog catalog) {
        CellState st = grid[coord.row()][coord.col()];
        String name = st.shunt() ? "shunt"
                : st.isBlock() ? compactLabel(st.effectId(), st.label(), catalog)
                : "empty";
        return name + "(" + coord.displayTag() + ")";
    }

    private static String compactLabel(int eid, String fallback, Fm9UnifiedCatalog catalog) {
        if (catalog != null) {
            Optional<BlockSpec> spec = catalog.blockByEffectId(eid);
            if (spec.isPresent()) {
                BlockSpec b = spec.get();
                return b.gridLabel() + b.instanceForEffectId(eid);
            }
        }
        return fallback.isBlank() ? ("ID" + eid) : fallback.replace(" ", "");
    }

    public static String labelFor(int effectId, Fm9UnifiedCatalog catalog) {
        if (effectId <= 0) {
            return "";
        }
        if (catalog != null) {
            Optional<BlockSpec> b = catalog.blockByEffectId(effectId);
            if (b.isPresent()) {
                return b.get().gridLabel() + " " + b.get().instanceForEffectId(effectId);
            }
        }
        return "ID " + effectId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Fm9GridModel other)) {
            return false;
        }
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                CellState a = this.grid[r][c];
                CellState b = other.grid[r][c];
                if (a.effectId() != b.effectId()
                        || a.shunt() != b.shunt()
                        || a.inRowMask() != b.inRowMask()) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int h = 1;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                CellState st = grid[r][c];
                h = 31 * h + Objects.hash(st.effectId(), st.shunt(), st.inRowMask());
            }
        }
        return h;
    }

    public static final class Builder {
        private final CellState[][] cells = new CellState[ROWS][COLS];

        public Builder() {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    cells[r][c] = new CellState(r, c, 0, false, 0, "");
                }
            }
        }

        public CellState get(int row, int col) {
            return cells[row][col];
        }

        public Builder setBlock(int row, int col, int effectId, String label) {
            int mask = cells[row][col].inRowMask();
            cells[row][col] = new CellState(row, col, effectId, false, mask, label);
            return this;
        }

        public Builder setShunt(int row, int col) {
            int mask = cells[row][col].inRowMask();
            cells[row][col] = new CellState(row, col, 0, true, mask, "Shunt");
            return this;
        }

        public Builder clearCell(int row, int col, boolean keepInMask) {
            int mask = keepInMask ? cells[row][col].inRowMask() : 0;
            cells[row][col] = new CellState(row, col, 0, false, mask, "");
            return this;
        }

        public Builder setInRowMask(int row, int col, int mask) {
            CellState prev = cells[row][col];
            cells[row][col] = new CellState(row, col, prev.effectId(), prev.shunt(), mask & 0x3F, prev.label());
            return this;
        }

        public Builder connect(int srcRow, int srcCol, int dstRow, int dstCol) {
            if (dstCol != srcCol + 1 || srcCol < 0 || dstCol >= COLS
                    || srcRow < 0 || srcRow >= ROWS || dstRow < 0 || dstRow >= ROWS) {
                throw new IllegalArgumentException(
                        "Cable must connect adjacent columns (col -> col+1) within 6x14: "
                                + "R" + (srcRow + 1) + ":C" + (srcCol + 1)
                                + " -> R" + (dstRow + 1) + ":C" + (dstCol + 1));
            }
            CellState dst = cells[dstRow][dstCol];
            int mask = dst.inRowMask() | (1 << srcRow);
            cells[dstRow][dstCol] = new CellState(dstRow, dstCol, dst.effectId(), dst.shunt(), mask, dst.label());
            return this;
        }

        public Builder disconnect(int srcRow, int srcCol, int dstRow, int dstCol) {
            if (dstCol != srcCol + 1 || srcCol < 0 || dstCol >= COLS
                    || srcRow < 0 || srcRow >= ROWS || dstRow < 0 || dstRow >= ROWS) {
                return this;
            }
            CellState dst = cells[dstRow][dstCol];
            int mask = dst.inRowMask() & ~(1 << srcRow);
            cells[dstRow][dstCol] = new CellState(dstRow, dstCol, dst.effectId(), dst.shunt(), mask, dst.label());
            return this;
        }

        public Builder clearAllCablesAt(int row, int col) {
            setInRowMask(row, col, 0);
            if (col < COLS - 1) {
                for (int dstRow = 0; dstRow < ROWS; dstRow++) {
                    disconnect(row, col, dstRow, col + 1);
                }
            }
            return this;
        }

        public Set<Integer> occupiedEffectIds() {
            Set<Integer> out = new LinkedHashSet<>();
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (cells[r][c].isBlock()) {
                        out.add(cells[r][c].effectId());
                    }
                }
            }
            return out;
        }

        public Fm9GridModel build() {
            return new Fm9GridModel(cells);
        }
    }
}
