package com.studio.fm9.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import com.studio.events.Fm9RigProfileSnapshot;
import com.studio.events.Fm9RigProfileSnapshot.SavedBlockState;
import com.studio.events.Fm9RigProfileSnapshot.SavedGridCell;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9Models.ChatMessage;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9ChatReply;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RawBlockBuffer;
import com.studio.fm9.Fm9RigApi.RawEditBufferSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * Shared UI state &amp; async I/O controller synchronizing the compact
 * {@link com.studio.fm9.Fm9ToneDrawer} (Tab 1: Performance) and the full-width
 * {@link Fm9RigTabPanel} (Tab 5: FM9 Rig) over one single worker + poller.
 *
 * <p>Direct manual mouse/inspector edits apply immediately to the FM9 volatile edit
 * buffer (auto-arming {@code Undo} on the first edit if not yet armed). LLM plans
 * always stay gated behind explicit {@link #confirmPendingPlanAsync()}.
 */
public final class Fm9WorkbenchController implements AutoCloseable {

    public interface Listener {
        void onWorkbenchChanged(Fm9WorkbenchController controller);
    }

    private final Fm9ToneService bridge;
    private final Fm9TempoSyncConductor tempoSync;
    private final Supplier<String> trackContextSupplier;
    private final Consumer<Boolean> onPersistSyncBpm;
    private final StudioEventBus bus;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-workbench-worker");
        t.setDaemon(true);
        return t;
    });
    private final ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-workbench-poller");
        t.setDaemon(true);
        return t;
    });

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<ChatMessage> chatHistory = new ArrayList<>();
    private final List<String> transcriptEntries = new ArrayList<>();

    private Fm9RigState rigState = Fm9RigState.unplugged("Checking FM9...");
    private FullRigSnapshot fullSnapshot = FullRigSnapshot.disconnected("Checking FM9...");
    private Fm9GridModel liveGrid = Fm9GridModel.empty();
    private Fm9SnapshotStatus snapshotStatus = new Fm9SnapshotStatus(false, "", false, false);
    private double liveEstimatedCpuPct = 14.0;

    private Fm9PlanProposal pendingProposal;
    private String lastSuggestedBuildPrompt = "";
    private GridCoord selectedCoord;
    private boolean includeTrackContext = true;
    private boolean wholeRigMode = false;
    private boolean lastConnected = false;
    private boolean busy = false;
    private String busyMessage = "";
    private boolean pollingStarted = false;
    private volatile boolean closed = false;

    public Fm9WorkbenchController(
            Fm9ToneService bridge,
            Fm9TempoSyncConductor tempoSync,
            Supplier<String> trackContextSupplier,
            Consumer<Boolean> onPersistSyncBpm,
            StudioEventBus bus
    ) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.tempoSync = Objects.requireNonNull(tempoSync, "tempoSync");
        this.trackContextSupplier = trackContextSupplier != null ? trackContextSupplier : () -> "";
        this.onPersistSyncBpm = onPersistSyncBpm;
        this.bus = bus;

        StringBuilder welcome = new StringBuilder(
                "FM9 Tone & 6×14 Grid Workbench (Pure-Java FW 13.00 USB-MIDI)\n"
                        + "• Subtype-aware continuous + enum + type + parallel layout synthesis across all 38 blocks.\n"
                        + "• Sync BPM keeps FM9 delays/tremolos locked to your active track.\n"
                        + "• LLM plans never touch the FM9 until you click ✓ Confirm & Send (⌘Enter)."
        );
        if (!bridge.isLlmAvailable()) {
            welcome.append("\n\n⚙ AI Planner not configured: open Studio -> AI Provider, API Key & Model... (⌘,) "
                    + "to enable Ask & Plan Tone. Live 6×14 grid reads, direct clicks, Scene 1–8, Undo/A/B, and "
                    + "Sync BPM work immediately.");
        }
        transcriptEntries.add(welcome.toString());
    }

    public Fm9ToneService service() {
        return bridge;
    }

    public Fm9TempoSyncConductor tempoSync() {
        return tempoSync;
    }

    public Fm9UnifiedCatalog catalog() {
        return bridge.catalog();
    }

    public void addListener(Listener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public synchronized void startPolling(long intervalMillis) {
        if (pollingStarted || closed) {
            return;
        }
        pollingStarted = true;
        long period = Math.max(1000L, intervalMillis);
        poller.scheduleWithFixedDelay(this::pollStateInBackground, 200L, period, TimeUnit.MILLISECONDS);
    }

    public void refreshNowAsync() {
        if (!closed) {
            worker.execute(this::pollStateInBackground);
        }
    }

    public Fm9RigState rigState() {
        return rigState;
    }

    public FullRigSnapshot fullSnapshot() {
        return fullSnapshot;
    }

    public Fm9GridModel liveGrid() {
        return liveGrid;
    }

    public Fm9SnapshotStatus snapshotStatus() {
        return snapshotStatus;
    }

    public double liveEstimatedCpuPct() {
        return liveEstimatedCpuPct;
    }

    public Fm9PlanProposal pendingProposal() {
        return pendingProposal;
    }

    public Fm9GridModel proposedGrid() {
        if (pendingProposal != null && pendingProposal.targetGrid() != null) {
            return pendingProposal.targetGrid();
        }
        return liveGrid;
    }

    public Fm9GridDiff pendingGridDiff() {
        if (pendingProposal == null) {
            return Fm9GridDiff.none();
        }
        if (pendingProposal.gridDiff() != null) {
            return pendingProposal.gridDiff();
        }
        if (pendingProposal.targetGrid() != null) {
            return Fm9TopologyDiffEngine.diff(liveGrid, pendingProposal.targetGrid(), catalog());
        }
        return Fm9GridDiff.none();
    }

    public GridCoord selectedCoord() {
        return selectedCoord;
    }

    public void setSelectedCoord(GridCoord coord) {
        if (!Objects.equals(this.selectedCoord, coord)) {
            this.selectedCoord = coord;
            notifyListeners();
        }
    }

    public Optional<RigBlockSnapshot> selectedLiveBlock() {
        if (selectedCoord == null || fullSnapshot == null || !fullSnapshot.connected()) {
            return Optional.empty();
        }
        int eid = liveGrid.cellAt(selectedCoord.row(), selectedCoord.col()).effectId();
        if (eid <= 0 && pendingProposal != null && pendingProposal.targetGrid() != null) {
            eid = pendingProposal.targetGrid().cellAt(selectedCoord.row(), selectedCoord.col()).effectId();
        }
        if (eid <= 0) {
            return Optional.empty();
        }
        int targetEid = eid;
        return fullSnapshot.blocks().stream().filter(b -> b.effectId() == targetEid).findFirst();
    }

    public boolean isIncludeTrackContext() {
        return includeTrackContext;
    }

    public void setIncludeTrackContext(boolean includeTrackContext) {
        if (this.includeTrackContext != includeTrackContext) {
            this.includeTrackContext = includeTrackContext;
            notifyListeners();
        }
    }

    public boolean isWholeRigMode() {
        return wholeRigMode;
    }

    public void setWholeRigMode(boolean wholeRigMode) {
        if (this.wholeRigMode != wholeRigMode) {
            this.wholeRigMode = wholeRigMode;
            notifyListeners();
        }
    }

    public void setSyncBpmEnabled(boolean enabled) {
        tempoSync.setEnabled(enabled);
        if (onPersistSyncBpm != null) {
            onPersistSyncBpm.accept(enabled);
        }
        notifyListeners();
    }

    public boolean isBusy() {
        return busy;
    }

    public String busyMessage() {
        return busyMessage;
    }

    public String transcriptText() {
        return String.join("\n\n", transcriptEntries);
    }

    public String consumeSuggestedBuildPrompt() {
        String s = this.lastSuggestedBuildPrompt;
        this.lastSuggestedBuildPrompt = "";
        return s;
    }

    // ------------------------------------------------------------------
    // Conversational Chat & Reviewed Plan Actions
    // ------------------------------------------------------------------

    public void submitPlanAsync(String rawPrompt) {
        if (busy || closed) {
            return;
        }
        String raw = NativeFm9ToneEngine.sanitizePrompt(rawPrompt);
        if (raw.isEmpty()) {
            return;
        }
        boolean wholeRig = this.wholeRigMode;
        String effectivePrompt = augmentWithTrackContext(raw);
        appendTranscriptOnEdt("You (Plan" + (wholeRig ? " · Whole Rig" : "") + "): " + raw);
        setBusyOnEdt(true, "Planning FM9 changes...");
        worker.execute(() -> {
            Fm9PlanProposal prop = bridge.plan(effectivePrompt, wholeRig);
            onEdt(() -> {
                setBusyOnEdt(false, "");
                if (!prop.ok()) {
                    appendTranscriptOnEdt("⚠ Plan error: " + prop.error());
                    return;
                }
                this.pendingProposal = prop;
                String topoTag = prop.hasTopologyChanges()
                        ? (" [" + prop.gridDiff().humanSummary() + "]")
                        : "";
                appendTranscriptOnEdt("Proposed " + prop.actions().size()
                        + " FM9 change(s)" + topoTag + " — review and click ✓ Confirm & Send (⌘Enter).");
                notifyListeners();
            });
        });
    }

    public void submitChatAsync(String rawPrompt) {
        if (busy || closed) {
            return;
        }
        String raw = NativeFm9ToneEngine.sanitizePrompt(rawPrompt);
        if (raw.isEmpty()) {
            return;
        }
        String effective = augmentWithTrackContext(raw);
        chatHistory.add(new ChatMessage("user", effective));
        appendTranscriptOnEdt("You (Ask): " + raw);
        List<ChatMessage> snapshot = List.copyOf(chatHistory);
        setBusyOnEdt(true, "Thinking...");
        worker.execute(() -> {
            Fm9ChatReply reply = bridge.chat(snapshot);
            onEdt(() -> {
                setBusyOnEdt(false, "");
                if (!reply.ok()) {
                    appendTranscriptOnEdt("⚠ Chat error: " + reply.error());
                    return;
                }
                chatHistory.add(new ChatMessage("assistant", reply.reply()));
                if (!reply.suggestedBuildPrompt().isBlank()) {
                    this.lastSuggestedBuildPrompt = reply.suggestedBuildPrompt();
                }
                appendTranscriptOnEdt("Tone AI: " + reply.reply());
            });
        });
    }

    public void confirmPendingPlanAsync() {
        Fm9PlanProposal prop = this.pendingProposal;
        if (busy || closed || prop == null || !prop.ok() || prop.hasBlockingErrors()) {
            return;
        }
        setBusyOnEdt(true, "Sending to FM9 & verifying readback...");
        worker.execute(() -> {
            Fm9ApplyReport report = bridge.applyPlan(prop);
            StateBundle bundle = fetchBundleOnWorker();
            onEdt(() -> {
                setBusyOnEdt(false, "");
                this.pendingProposal = null;
                applyStateBundleOnEdt(bundle);
                StringBuilder sb = new StringBuilder();
                sb.append(report.ok() ? "✓ " : "⚠ ").append(report.summary());
                for (String line : report.details()) {
                    sb.append("\n  ").append(line);
                }
                appendTranscriptOnEdt(sb.toString());
            });
        });
    }

    public void discardPendingPlan(String message) {
        this.pendingProposal = null;
        if (message != null && !message.isBlank()) {
            appendTranscriptOnEdt(message);
        } else {
            notifyListeners();
        }
    }

    // ------------------------------------------------------------------
    // Scene, Undo, A/B, & Direct D6 Grid / Inspector Manual Edits
    // ------------------------------------------------------------------

    public void selectSceneAsync(int scene1Based) {
        if (closed) {
            return;
        }
        worker.execute(() -> {
            boolean ok = bridge.setScene(scene1Based);
            StateBundle bundle = fetchBundleOnWorker();
            onEdt(() -> {
                applyStateBundleOnEdt(bundle);
                if (ok) {
                    appendTranscriptOnEdt("→ Switched to Scene " + scene1Based
                            + (bundle.rigState().activeSceneName().isBlank()
                                    ? "" : " (" + bundle.rigState().activeSceneName() + ")"));
                }
            });
        });
    }

    public void undoAsync() {
        if (busy || closed) {
            return;
        }
        setBusyOnEdt(true, "Restoring Undo snapshot...");
        worker.execute(() -> {
            boolean ok = bridge.undo();
            StateBundle bundle = fetchBundleOnWorker();
            onEdt(() -> {
                setBusyOnEdt(false, "");
                applyStateBundleOnEdt(bundle);
                appendTranscriptOnEdt(ok
                        ? "↺ Restored previous FM9 6×14 edit-buffer snapshot."
                        : "⚠ Undo refused or unavailable.");
            });
        });
    }

    public void toggleAbAsync() {
        if (busy || closed) {
            return;
        }
        setBusyOnEdt(true, "Swapping A/B...");
        worker.execute(() -> {
            boolean ok = bridge.toggleAb();
            StateBundle bundle = fetchBundleOnWorker();
            onEdt(() -> {
                setBusyOnEdt(false, "");
                applyStateBundleOnEdt(bundle);
                appendTranscriptOnEdt(ok
                        ? "⇄ Swapped A/B edit-buffer state."
                        : "⚠ A/B swap unavailable.");
            });
        });
    }

    public void toggleBypassAsync(String block, int instance, boolean targetBypassed) {
        runDirectManualEdit("Toggle " + block + " " + instance + " bypass", api -> {
            boolean ok = api.setBypass(block, instance, targetBypassed);
            return ok
                    ? ("✓ " + block + " " + instance + (targetBypassed ? " bypassed" : " engaged"))
                    : ("⚠ Failed toggling bypass on " + block + " " + instance);
        });
    }

    public void selectChannelAsync(String block, int instance, String channelAtoD) {
        runDirectManualEdit("Switch " + block + " " + instance + " -> Ch " + channelAtoD, api -> {
            boolean ok = api.setChannel(block, instance, channelAtoD);
            return ok
                    ? ("✓ " + block + " " + instance + " -> Channel " + channelAtoD)
                    : ("⚠ Failed switching channel on " + block + " " + instance);
        });
    }

    public void setTypeAsync(String block, int instance, String subtypeName) {
        runDirectManualEdit("Set " + block + " " + instance + " type -> " + subtypeName, api -> {
            WriteVerificationResult r = api.setType(block, instance, subtypeName);
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void setParamAsync(String block, int instance, String param, double displayValue) {
        runDirectManualEdit("Set " + block + " " + instance + " " + param, api -> {
            WriteVerificationResult r = api.setParam(block, instance, param, displayValue);
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void setEnumAsync(String block, int instance, String param, String optionLabel) {
        runDirectManualEdit("Set " + block + " " + instance + " " + param + " = " + optionLabel, api -> {
            WriteVerificationResult r = api.setEnum(block, instance, param, optionLabel);
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void placeBlockAtAsync(String block, int instance, int row, int col) {
        runDirectManualEdit("Place " + block + " " + instance + " at R" + (row + 1) + ":C" + (col + 1), api -> {
            WriteVerificationResult r = api.placeBlockAt(block, instance, row, col);
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void placeShuntAtAsync(int row, int col) {
        runDirectManualEdit("Place Shunt at R" + (row + 1) + ":C" + (col + 1), api -> {
            WriteVerificationResult r = api.placeShuntAt(row, col);
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void deleteCellAsync(int row, int col, boolean bridgeWithShunt) {
        runDirectManualEdit((bridgeWithShunt ? "Bridge " : "Clear ") + "R" + (row + 1) + ":C" + (col + 1), api -> {
            WriteVerificationResult r = api.deleteCell(row, col, bridgeWithShunt);
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void setCableAsync(int srcRow, int srcCol, int dstRow, int dstCol, boolean connect) {
        runDirectManualEdit((connect ? "Connect " : "Disconnect ") + "cable R" + (srcRow + 1) + ":C" + (srcCol + 1)
                + " -> R" + (dstRow + 1) + ":C" + (dstCol + 1), api -> {
            boolean ok = api.setCable(srcRow, srcCol, dstRow, dstCol, connect);
            return ok
                    ? ((connect ? "✓ Connected " : "✓ Disconnected ") + "R" + (srcRow + 1) + ":C" + (srcCol + 1)
                            + " -> R" + (dstRow + 1) + ":C" + (dstCol + 1))
                    : "⚠ Cable update failed";
        });
    }

    private void runDirectManualEdit(String undoSummary, java.util.function.Function<Fm9RigApi, String> op) {
        if (busy || closed) {
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        Fm9RigApi api = apiOpt.get();
        setBusyOnEdt(true, undoSummary + "...");
        worker.execute(() -> {
            String note;
            try {
                // Auto-arm Undo on first manual edit if not yet armed (Decision D6)
                if (api instanceof Fm9DeviceClient client && !client.snapshotStatus().undoAvailable()) {
                    client.armPreApplyUndoSnapshot("Before manual edit: " + undoSummary);
                }
                note = op.apply(api);
            } catch (Exception ex) {
                note = "⚠ " + ex.getMessage();
            }
            StateBundle bundle = fetchBundleOnWorker();
            String finalNote = note;
            onEdt(() -> {
                setBusyOnEdt(false, "");
                applyStateBundleOnEdt(bundle);
                appendTranscriptOnEdt(finalNote);
            });
        });
    }

    // ------------------------------------------------------------------
    // StudioProfileSnapshot Capture & Opt-In Volatile Restore (D4)
    // ------------------------------------------------------------------

    /** Captures a JSON-serializable volatile FM9 rig snapshot from the last known connected state (zero EDT MIDI). */
    public Fm9RigProfileSnapshot captureCachedProfileSnapshot() {
        FullRigSnapshot snap = this.fullSnapshot;
        if (snap == null || !snap.connected() || snap.blocks().isEmpty()) {
            return null;
        }
        List<SavedGridCell> cells = new ArrayList<>();
        for (RawGridCell rc : Fm9GridModel.fromSnapshot(snap, catalog()).toRawWireCells()) {
            if (rc.effectId() > 0 || rc.shunt() || rc.inRowMask() != 0) {
                cells.add(new SavedGridCell(rc.wireRow(), rc.col(), rc.effectId(), rc.shunt(), rc.inRowMask()));
            }
        }
        List<SavedBlockState> blks = new ArrayList<>(snap.blocks().size());
        for (RigBlockSnapshot blk : snap.blocks()) {
            blks.add(new SavedBlockState(
                    blk.effectId(),
                    blk.family(),
                    blk.instance(),
                    blk.bypassed(),
                    blk.channelIndex(),
                    blk.channelsSupported(),
                    blk.activeSubtype(),
                    blk.channelStride(),
                    blk.rawAllChannelsWire16()
            ));
        }
        return new Fm9RigProfileSnapshot(
                snap.presetNumber(), snap.presetName(), snap.activeScene(), snap.tempoBpm(), cells, blks);
    }

    /** Restores a saved {@link Fm9RigProfileSnapshot} purely into the FM9 volatile edit buffer (arming Undo first). */
    public void applyProfileSnapshotAsync(Fm9RigProfileSnapshot saved) {
        if (saved == null || saved.isEmpty() || closed) {
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        Fm9RigApi api = apiOpt.get();
        setBusyOnEdt(true, "Restoring profile FM9 volatile rig...");
        worker.execute(() -> {
            boolean ok = false;
            try {
                if (api instanceof Fm9DeviceClient client) {
                    client.armPreApplyUndoSnapshot("Before loading profile FM9 rig (" + saved.presetName() + ")");
                }
                Map<Integer, RawBlockBuffer> blkMap = new LinkedHashMap<>();
                for (SavedBlockState sb : saved.blocks()) {
                    blkMap.put(sb.effectId(), new RawBlockBuffer(
                            sb.effectId(), sb.bypassed(), sb.channelIndex(),
                            sb.channelsSupported(), sb.allChannelsWire16(), sb.channelStride()));
                }
                RawGridCell[][] fullMat = new RawGridCell[Fm9SysexProtocol.WIRE_GRID_ROWS][Fm9SysexProtocol.WIRE_GRID_COLS];
                for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
                    for (int c = 0; c < Fm9SysexProtocol.WIRE_GRID_COLS; c++) {
                        fullMat[r][c] = new RawGridCell(r, c, 0, false, 0);
                    }
                }
                for (SavedGridCell sc : saved.occupiedCells()) {
                    if (sc.wireRow() >= 0 && sc.wireRow() < Fm9SysexProtocol.WIRE_GRID_ROWS
                            && sc.col() >= 0 && sc.col() < Fm9SysexProtocol.WIRE_GRID_COLS) {
                        fullMat[sc.wireRow()][sc.col()] = new RawGridCell(
                                sc.wireRow(), sc.col(), sc.effectId(), sc.shunt(), sc.inRowMask());
                    }
                }
                List<RawGridCell> flat = new ArrayList<>(84);
                for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
                    for (int c = 0; c < Fm9SysexProtocol.WIRE_GRID_COLS; c++) {
                        flat.add(fullMat[r][c]);
                    }
                }
                RawEditBufferSnapshot snap = new RawEditBufferSnapshot(
                        "Profile: " + saved.presetName(),
                        saved.presetNumber(),
                        saved.activeScene(),
                        blkMap,
                        flat,
                        System.nanoTime());
                ok = api.restoreSnapshot(snap);
                if (ok && saved.tempoBpm() >= Fm9RigApi.MIN_TEMPO_BPM && saved.tempoBpm() <= Fm9RigApi.MAX_TEMPO_BPM) {
                    api.setTempo(saved.tempoBpm());
                }
            } catch (Exception ignored) {
                ok = false;
            }
            StateBundle bundle = fetchBundleOnWorker();
            boolean finalOk = ok;
            onEdt(() -> {
                setBusyOnEdt(false, "");
                applyStateBundleOnEdt(bundle);
                appendTranscriptOnEdt(finalOk
                        ? ("✓ Applied profile FM9 volatile rig (" + saved.presetName() + ") — Undo armed.")
                        : "⚠ Could not apply saved FM9 volatile rig (check USB connection).");
            });
        });
    }

    // ------------------------------------------------------------------
    // Internal Worker / EDT Helpers
    // ------------------------------------------------------------------

    private record StateBundle(Fm9RigState rigState, FullRigSnapshot fullSnapshot, Fm9SnapshotStatus snapshots) {
    }

    private StateBundle fetchBundleOnWorker() {
        Fm9RigState state = bridge.fetchState();
        FullRigSnapshot full = state.connected()
                ? bridge.fetchFullSnapshot().orElse(FullRigSnapshot.disconnected(""))
                : FullRigSnapshot.disconnected(state.errorMessage());
        Fm9SnapshotStatus snaps = state.connected()
                ? bridge.fetchSnapshots()
                : new Fm9SnapshotStatus(false, "", false, false);
        return new StateBundle(state, full, snaps);
    }

    private void pollStateInBackground() {
        if (closed) {
            return;
        }
        StateBundle bundle = fetchBundleOnWorker();
        onEdt(() -> {
            if (!closed) {
                applyStateBundleOnEdt(bundle);
            }
        });
    }

    private void applyStateBundleOnEdt(StateBundle bundle) {
        boolean wasConnected = this.lastConnected;
        this.lastConnected = bundle.rigState().connected();
        if (!wasConnected && bundle.rigState().connected()) {
            tempoSync.onFm9Reconnected();
        }
        this.rigState = bundle.rigState();
        this.fullSnapshot = bundle.fullSnapshot();
        this.snapshotStatus = bundle.snapshots();
        if (this.fullSnapshot != null && this.fullSnapshot.connected()) {
            this.liveGrid = Fm9GridModel.fromSnapshot(this.fullSnapshot, catalog());
            this.liveEstimatedCpuPct = catalog().estimateDspLoadPct(this.liveGrid.occupiedBlockEffectIds(), Map.of());
            // Auto-select AMP 1 (or first playable block) if nothing selected yet
            if (this.selectedCoord == null) {
                this.fullSnapshot.blocks().stream()
                        .filter(b -> "AMP".equals(b.family()))
                        .findFirst()
                        .or(() -> this.fullSnapshot.blocks().stream()
                                .filter(b -> !"INPUT".equals(b.family()) && !"OUTPUT".equals(b.family()))
                                .findFirst())
                        .ifPresent(b -> {
                            if (b.gridRow() >= 0 && b.gridCol() >= 0) {
                                this.selectedCoord = new GridCoord(b.gridRow(), b.gridCol());
                            }
                        });
            }
        } else {
            this.liveGrid = Fm9GridModel.empty();
            this.liveEstimatedCpuPct = 0.0;
        }

        if (bus != null) {
            Map<String, Map<String, String>> grouped = new LinkedHashMap<>();
            grouped.put("summary", this.rigState.values());
            bus.publish(new StudioEvent.RigStateUpdatedEvent(
                    this.rigState.connected(),
                    this.rigState.displayPresetTitle(),
                    this.rigState.activeScene(),
                    grouped,
                    "",
                    System.nanoTime()
            ));
        }
        notifyListeners();
    }

    private String augmentWithTrackContext(String userPrompt) {
        if (!includeTrackContext) {
            return userPrompt;
        }
        String ctx = NativeFm9ToneEngine.sanitizePrompt(trackContextSupplier.get());
        if (ctx.isBlank()) {
            return userPrompt;
        }
        return userPrompt + " (Active backing track context: " + ctx + ")";
    }

    private void setBusyOnEdt(boolean b, String note) {
        this.busy = b;
        this.busyMessage = note == null ? "" : note;
        if (note != null && !note.isBlank()) {
            transcriptEntries.add("… " + note);
        }
        notifyListeners();
    }

    private void appendTranscriptOnEdt(String text) {
        if (text != null && !text.isBlank()) {
            transcriptEntries.add(text);
        }
        notifyListeners();
    }

    private void notifyListeners() {
        for (Listener l : listeners) {
            try {
                l.onWorkbenchChanged(this);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void onEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    /** Test helper waiting for pending background requests. */
    public void awaitWorkerIdleForTest() throws Exception {
        worker.submit(() -> { }).get(3, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        closed = true;
        poller.shutdownNow();
        worker.shutdownNow();
    }
}
