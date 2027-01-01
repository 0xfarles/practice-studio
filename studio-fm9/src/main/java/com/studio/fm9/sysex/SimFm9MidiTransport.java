package com.studio.fm9.sysex;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.sysex.Fm9SysexProtocol.CableCommand;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * Stateful offline virtual FM9 (FW 13.00) SysEx hardware simulator backed directly
 * by {@link Fm9UnifiedCatalog}.
 *
 * <p>Faithfully models all 38 catalog blocks, 4 channels ({@code A..D}), 8 scenes,
 * {@code 0x13} status dumps, {@code 0x01 0x2E} 755-byte grid reads (including {@code >= 128}
 * {@code PLEX1} {@code effectId = 178} and shunts), {@code 0x1F} {@code 0x74/0x75/0x76}
 * 3-septet {@code wire16} bulk dumps, 32 modifier slots, and the real FM9's
 * <b>{@code 0x01 0x09} zero-float GET-no-op quirk</b> so any ordinal-0 regression
 * fails immediately in offline JUnit tests.
 */
public final class SimFm9MidiTransport implements Fm9MidiTransport {

    private static final class VirtualBlockState {
        final int effectId;
        final BlockSpec spec;
        final int channelsSupported;
        final int stride;
        final int[] allChannelsWire16;
        boolean onGrid;
        boolean bypassed;
        int activeChannel;

        VirtualBlockState(int effectId, BlockSpec spec, int channelsSupported, int stride) {
            this.effectId = effectId;
            this.spec = spec;
            this.channelsSupported = channelsSupported;
            this.stride = stride;
            this.allChannelsWire16 = new int[channelsSupported * stride];
        }

        void setParam(int channel, int pid, int wire16) {
            if (channel >= 0 && channel < channelsSupported && pid >= 0 && pid < stride) {
                allChannelsWire16[channel * stride + pid] = Math.clamp(wire16, 0, Fm9TaperLaws.MAX_WIRE16);
            }
        }

        int getParam(int channel, int pid) {
            if (channel >= 0 && channel < channelsSupported && pid >= 0 && pid < stride) {
                return allChannelsWire16[channel * stride + pid];
            }
            return 0;
        }
    }

    private final Fm9UnifiedCatalog catalog;
    private final Map<Integer, VirtualBlockState> blocks = new LinkedHashMap<>();
    private final Map<Integer, int[]> modifierSlots = new LinkedHashMap<>();
    private final RawGridCell[][] grid =
            new RawGridCell[Fm9SysexProtocol.WIRE_GRID_ROWS][Fm9SysexProtocol.WIRE_GRID_COLS];
    private final int[][] shuntIdAtCell =
            new int[Fm9SysexProtocol.WIRE_GRID_ROWS][Fm9SysexProtocol.WIRE_GRID_COLS];
    private final List<byte[]> transmittedFrames = new ArrayList<>();

    private volatile boolean connected = true;
    private boolean requireDistinctShuntIds = false;
    private boolean strictFm9SingleShunt = false;
    private boolean sceneRevertEnabled = false;

    // Fault injection and hardware-behaviour toggles (all off by default)
    private static final int ANY_SUB_FUNCTION = -1;
    /** Each rule is {@code {function, subFunction or -1, remaining, requestLost ? 1 : 0}}. */
    private final List<int[]> dropRules = new ArrayList<>();
    private final List<byte[]> unsolicitedFrames = new ArrayList<>();
    /** Stray frames held for one kind of request: {@code {function, subFunction or -1}} with the frame to deliver. */
    private final List<Map.Entry<int[], byte[]>> targetedStrays = new ArrayList<>();
    private boolean resetBlockOnPlace = false;
    private boolean rejectPlaceOnOccupied = false;
    private Set<Integer> validShuntIds = null;
    private final Map<Integer, Map<Integer, int[]>> savedSceneBlockStates = new LinkedHashMap<>();
    private final Map<Integer, Map<Integer, int[]>> liveSceneBlockStates = new LinkedHashMap<>();
    private String firmwareMajorMinor = "13.00";
    private int presetNumber = 17;
    private String presetName = "AC-20 Deluxe";
    private int activeScene0Based = 0;
    private final String[] sceneNames = {
            "12AX7 Treble",
            "12AX7 Bass",
            "EF86 Treble",
            "EF86 Bass",
            "Delay>Amp",
            "Amp>Delay",
            "Shimmer",
            "EF86 Treble Dry Comp"
    };
    private int tempoBpm = 120;
    private int selectedGridCellIndex = 0;

    // Live hardware telemetry simulation (0x01 0x37 CPU + 0x01 0x10 IN1/OUT1/OUT2/AMP1 meters)
    private double simulatedHardwareCpuPct = -1.0;
    private double simulatedIn1Dbfs = -58.0;
    private double simulatedOut1BaseDbfs = -16.0;
    private double simulatedAmpBaselineLevelDb = Double.NaN;
    private double simulatedOut1BaselineLevelDb = Double.NaN;
    private double simulatedOut1BaselineSceneDb = Double.NaN;
    private double simulatedAmpVccMon = 0.96;
    private double simulatedAmpGainMon = 0.89;
    private double simulatedAmpInDynMon = 1.0;
    private double simulatedAmpPlateDbfs = -28.0;

    public SimFm9MidiTransport() {
        this(Fm9UnifiedCatalog.loadDefault());
    }

    public SimFm9MidiTransport(Fm9UnifiedCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        initBlocksAndDefaults();
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    public synchronized int tempoBpm() {
        return tempoBpm;
    }

    public synchronized int activeScene1Based() {
        return activeScene0Based + 1;
    }

    public synchronized List<byte[]> transmittedFrames() {
        return List.copyOf(transmittedFrames);
    }

    public synchronized void clearTransmittedFrames() {
        transmittedFrames.clear();
    }

    /** When enabled, simulates Axe-Fx III / distinct-pool shunt ID behavior on {@code 0x01 0x32}. */
    public synchronized void setRequireDistinctShuntIds(boolean requireDistinctShuntIds) {
        this.requireDistinctShuntIds = requireDistinctShuntIds;
    }

    /**
     * When enabled, models real FM9 FW 13.00 shunt limits strictly: {@code 0x01 0x32 (1024)}
     * succeeds only if zero shunts exist on the grid, and returns {@code 0x02} once any shunt is active.
     */
    public synchronized void setStrictFm9SingleShunt(boolean strictFm9SingleShunt) {
        this.strictFm9SingleShunt = strictFm9SingleShunt;
    }

    /**
     * Loads a realistic packed 14-block zero-shunt preset modeled on real FM9 Preset 018 ("Shiver"):
     * {@code In1 -> Comp1 -> Wah1 -> Pha1 -> Drv1 -> Amp1 -> Cab1 -> Cho1 -> Flg1 -> Dly1 -> MultDly1 -> Rot1 -> Rev1 -> Out1}.
     */
    public synchronized void loadPackedZeroShuntPreset018() {
        for (VirtualBlockState st : blocks.values()) {
            st.onGrid = false;
        }
        for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
            for (int c = 0; c < Fm9SysexProtocol.WIRE_GRID_COLS; c++) {
                grid[r][c] = new RawGridCell(r, c, 0, false, 0);
                shuntIdAtCell[r][c] = 0;
            }
        }
        this.presetNumber = 18;
        this.presetName = "Shiver";
        this.activeScene0Based = 0;
        int spineMask = 1 << 2;
        int[] eids = {37, 46, 94, 90, 118, 58, 62, 78, 82, 70, 74, 86, 66, 42};
        boolean[] bypassed = {false, true, true, true, true, false, false, true, true, false, true, true, false, false};
        for (int c = 0; c < eids.length; c++) {
            placeOnGrid(2, c, eids[c], bypassed[c], 0, c == 0 ? 0 : spineMask);
        }
        setDisplayValue(58, 0, "DISTORT_TYPE", "Shiver Clean");
        setDisplayValue(70, 0, "DELAY_MODEL", "Stereo Tape");
        setDisplayValue(66, 0, "REVERB_TYPE", "Hall: Medium Hall");
    }

    /** Simulates FM9's global {@code Scene Revert} setting when switching scenes via {@code 0x0C}. */
    public synchronized void setSceneRevertEnabled(boolean sceneRevertEnabled) {
        this.sceneRevertEnabled = sceneRevertEnabled;
    }

    /**
     * Loses the replies to the next {@code count} matching requests. The request still takes effect
     * on the virtual unit, as when a reply is dropped or arrives after the caller stopped waiting.
     *
     * @param function    top-level function byte of the request (e.g. {@code FN_MULTI}, {@code FN_STATUS_DUMP})
     * @param subFunction {@code 0x01} sub-function to match, or {@code -1} for any
     */
    public synchronized void dropNextReplies(int function, int subFunction, int count) {
        if (count > 0) {
            dropRules.add(new int[] {function, subFunction, count, 0});
        }
    }

    /**
     * Loses the next {@code count} matching requests outright: nothing changes on the virtual unit
     * and nothing is answered, as when the device drops unpaced grid edits.
     */
    public synchronized void dropNextRequests(int function, int subFunction, int count) {
        if (count > 0) {
            dropRules.add(new int[] {function, subFunction, count, 1});
        }
    }

    /** Delivers {@code frame} ahead of the replies to the next transaction (realtime SysEx, a late reply…). */
    public synchronized void injectUnsolicitedFrame(byte[] frame) {
        byte[] full = Fm9SysexProtocol.fromTransport(frame);
        unsolicitedFrames.add(Arrays.copyOf(full, full.length));
    }

    /**
     * Delivers {@code frame} ahead of the reply to the next request with this function (and
     * sub-function, or {@code -1} for any), so a test can put a stray frame in front of one
     * specific answer.
     */
    public synchronized void injectUnsolicitedFrameBefore(int function, int subFunction, byte[] frame) {
        byte[] full = Fm9SysexProtocol.fromTransport(frame);
        targetedStrays.add(Map.entry(new int[] {function, subFunction}, Arrays.copyOf(full, full.length)));
    }

    /** When enabled, placing a block resets all of its channels to defaults (channel A, engaged). */
    public synchronized void setResetBlockOnPlace(boolean resetBlockOnPlace) {
        this.resetBlockOnPlace = resetBlockOnPlace;
    }

    /** When enabled, {@code 0x01 0x32} onto a cell that holds a block or shunt is a no-op ({@code flag 0x02}). */
    public synchronized void setRejectPlaceOnOccupied(boolean rejectPlaceOnOccupied) {
        this.rejectPlaceOnOccupied = rejectPlaceOnOccupied;
    }

    /**
     * Restricts which IDs the unit accepts as shunts, like the sparse pool ({@code 1027, 1029, 1032…})
     * documented for the Axe-Fx III. No arguments restores the default (every ID in {@code 1024..1151}).
     */
    public synchronized void restrictShuntPool(int... validIds) {
        if (validIds == null || validIds.length == 0) {
            this.validShuntIds = null;
            return;
        }
        Set<Integer> ids = new TreeSet<>();
        for (int id : validIds) {
            ids.add(id);
        }
        this.validShuntIds = ids;
    }

    /** Simulates the player changing presets on the unit: the preset number and name change under the client. */
    public synchronized void simulatePresetChange(int presetNumber, String presetName) {
        this.presetNumber = presetNumber;
        this.presetName = presetName == null ? "" : presetName;
    }

    /** Simulates the player physically stomping an FM9 Scene footswitch (1..8) without host TX. */
    public synchronized void simulateHardwareSceneSwitch(int scene1To8) {
        int dd = Math.clamp(scene1To8 - 1, 0, 7);
        if (dd == activeScene0Based) {
            return;
        }
        Map<Integer, int[]> outLive = liveSceneBlockStates.computeIfAbsent(
                activeScene0Based, k -> new LinkedHashMap<>());
        for (VirtualBlockState st : blocks.values()) {
            if (st.onGrid) {
                outLive.put(st.effectId, new int[] {st.bypassed ? 1 : 0, st.activeChannel});
            }
        }
        activeScene0Based = dd;
        Map<Integer, int[]> incoming = sceneRevertEnabled
                ? savedSceneBlockStates.getOrDefault(dd, Map.of())
                : liveSceneBlockStates.getOrDefault(dd, Map.of());
        for (Map.Entry<Integer, int[]> e : incoming.entrySet()) {
            VirtualBlockState st = blocks.get(e.getKey());
            if (st != null && st.onGrid) {
                st.bypassed = e.getValue()[0] != 0;
                st.activeChannel = Math.clamp(e.getValue()[1], 0, st.channelsSupported - 1);
            }
        }
    }

    /** Replaces the simulated scene names (indices 0..7) for offline scene-remote and auto-detect tests. */
    public synchronized void setSceneNames(String... names) {
        if (names == null) {
            return;
        }
        for (int i = 0; i < Math.min(8, names.length); i++) {
            if (names[i] != null && !names[i].isBlank()) {
                sceneNames[i] = names[i].strip();
            }
        }
    }

    /** Simulates an out-of-band FM9 front-panel parameter knob turn on {@code (effectId, channel)}. */
    public synchronized void simulateHardwareParamChange(int effectId, int channel, String paramName, double displayValue) {
        setDisplayValue(effectId, channel, paramName, displayValue);
    }

    /** Simulates an out-of-band FM9 front-panel subtype change on {@code (effectId, channel)}. */
    public synchronized void simulateHardwareSubtypeChange(int effectId, int channel, String subtypeName) {
        VirtualBlockState st = blocks.get(effectId);
        if (st == null || st.spec.primaryTypePid() == null) {
            return;
        }
        catalog.resolveType(st.spec.family(), subtypeName).ifPresent(tr -> {
            st.spec.paramByPid(tr.typePid()).ifPresent(tp ->
                    st.setParam(channel, tr.typePid(), Fm9TaperLaws.enumOptionIndexToWire16(tp, tr.ordinal())));
        });
    }

    /** Returns the current simulated {@code wire16} word on {@code (effectId, channel, pid)} without USB traffic. */
    public synchronized int currentWire16(int effectId, int channel, int pid) {
        VirtualBlockState st = blocks.get(effectId);
        return st == null ? 0 : st.getParam(channel, pid);
    }

    /** Returns the current simulated display value on {@code (effectId, channel, paramName)} without USB traffic. */
    public synchronized double currentDisplayValue(int effectId, int channel, String paramName) {
        VirtualBlockState st = blocks.get(effectId);
        if (st == null) {
            return Double.NaN;
        }
        return st.spec.findParam(paramName)
                .map(p -> Fm9TaperLaws.wire16ToDisplay(p, st.getParam(channel, p.pid())))
                .orElse(Double.NaN);
    }

    /** Sets an explicit hardware CPU % returned by {@code 0x01 0x37} (negative restores auto estimate). */
    public synchronized void setSimulatedHardwareCpuPct(double cpuPct) {
        this.simulatedHardwareCpuPct = cpuPct;
    }

    /**
     * Configures simulated live telemetry for {@code IN 1 pid 8} and {@code OUT 1 pid 16/17}.
     * Subsequent adjustments to {@code AMP 1 DISTORT_LEVEL}, {@code OUTPUT 1 OUTPUT_LEVEL}, or
     * {@code OUTPUT 1 OUTPUT_SCENE<active>} dynamically shift the simulated {@code OUT 1} VU reading
     * dB-for-dB so closed-loop auto-leveling tests verify real hardware convergence.
     */
    public synchronized void setSimulatedTelemetrySignal(double in1Dbfs, double out1DbfsAtCurrentLevels) {
        this.simulatedIn1Dbfs = in1Dbfs;
        this.simulatedOut1BaseDbfs = out1DbfsAtCurrentLevels;
        this.simulatedAmpBaselineLevelDb = currentDisplayValueLocked(58, "DISTORT_LEVEL");
        this.simulatedOut1BaselineLevelDb = currentDisplayValueLocked(42, "OUTPUT_LEVEL");
        this.simulatedOut1BaselineSceneDb = currentDisplayValueLocked(42, "OUTPUT_SCENE" + (activeScene0Based + 1));
    }

    public synchronized void setSimulatedAmpMonitors(double vccMon, double gainMon, double inDynMon, double plateDbfs) {
        this.simulatedAmpVccMon = vccMon;
        this.simulatedAmpGainMon = gainMon;
        this.simulatedAmpInDynMon = inDynMon;
        this.simulatedAmpPlateDbfs = plateDbfs;
    }

    /** The shunt ID stored at a cell ({@code 0} when the cell is not a shunt). */
    public synchronized int shuntIdAt(int wireRow, int col) {
        return shuntIdAtCell[wireRow][col];
    }

    /** Attaches a simulated modifier slot (e.g. {@code sourceOrd = 10} for {@code PEDAL 1}). */
    public synchronized void attachModifier(int slotIndex0To31, int sourceOrd, int targetEffectId, int targetPid) {
        List<Integer> modIds = catalog.modifierEffectIds();
        if (slotIndex0To31 < 0 || slotIndex0To31 >= modIds.size()) {
            return;
        }
        int[] words = modifierSlots.get(modIds.get(slotIndex0To31));
        words[0] = sourceOrd;
        words[8] = targetEffectId;
        words[9] = targetPid;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public String portDescription() {
        return connected ? "SimFM9 (Virtual FW " + firmwareMajorMinor + ")" : "SimFM9 (Unplugged)";
    }

    @Override
    public long postWriteSettleMillis() {
        return 0L;
    }

    @Override
    public synchronized void send(byte[] frame) {
        byte[] full = Fm9SysexProtocol.fromTransport(frame);
        Fm9WireGuard.assertSafe(full);
        if (!connected) {
            throw new IllegalStateException("SimFM9 disconnected");
        }
        transmittedFrames.add(Arrays.copyOf(full, full.length));
        if (consumeDropRuleLocked(full) == DropKind.REQUEST_LOST) {
            return;
        }
        handleRequestLocked(full);
    }

    @Override
    public synchronized List<byte[]> transact(
            byte[] request,
            Predicate<byte[]> isTerminalReply,
            long firstReplyTimeoutMs,
            long quietTimeoutMs
    ) {
        byte[] full = Fm9SysexProtocol.fromTransport(request);
        Fm9WireGuard.assertSafe(full);
        if (!connected) {
            return List.of();
        }
        transmittedFrames.add(Arrays.copyOf(full, full.length));
        DropKind drop = consumeDropRuleLocked(full);
        List<byte[]> replies = drop == DropKind.REQUEST_LOST ? List.of() : handleRequestLocked(full);
        if (drop != DropKind.NONE) {
            replies = List.of();
        }
        List<byte[]> strays = new ArrayList<>(unsolicitedFrames);
        unsolicitedFrames.clear();
        int fn = full.length > 5 ? (full[5] & 0xFF) : -1;
        int sub = (fn == Fm9SysexProtocol.FN_MULTI && full.length > 6) ? (full[6] & 0xFF) : ANY_SUB_FUNCTION;
        for (Iterator<Map.Entry<int[], byte[]>> it = targetedStrays.iterator(); it.hasNext(); ) {
            Map.Entry<int[], byte[]> stray = it.next();
            int[] target = stray.getKey();
            if (target[0] == fn && (target[1] == ANY_SUB_FUNCTION || target[1] == sub)) {
                strays.add(stray.getValue());
                it.remove();
            }
        }
        if (strays.isEmpty()) {
            return replies;
        }
        strays.addAll(replies);
        return strays;
    }

    private enum DropKind {
        NONE,
        REPLY_LOST,
        REQUEST_LOST
    }

    private DropKind consumeDropRuleLocked(byte[] full) {
        int fn = full.length > 5 ? (full[5] & 0xFF) : -1;
        int sub = (fn == Fm9SysexProtocol.FN_MULTI && full.length > 6) ? (full[6] & 0xFF) : ANY_SUB_FUNCTION;
        for (Iterator<int[]> it = dropRules.iterator(); it.hasNext(); ) {
            int[] rule = it.next();
            if (rule[0] != fn || (rule[1] != ANY_SUB_FUNCTION && rule[1] != sub)) {
                continue;
            }
            if (--rule[2] <= 0) {
                it.remove();
            }
            return rule[3] != 0 ? DropKind.REQUEST_LOST : DropKind.REPLY_LOST;
        }
        return DropKind.NONE;
    }

    @Override
    public void close() {
    }

    private void initBlocksAndDefaults() {
        for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
            for (int c = 0; c < Fm9SysexProtocol.WIRE_GRID_COLS; c++) {
                grid[r][c] = new RawGridCell(r, c, 0, false, 0);
                shuntIdAtCell[r][c] = 0;
            }
        }
        for (int modEid : catalog.modifierEffectIds()) {
            modifierSlots.put(modEid, new int[25]);
        }

        for (BlockSpec b : catalog.blocks()) {
            int maxPid = b.params().stream().mapToInt(ParamSpec::pid).max().orElse(0);
            int stride = Math.max(16, maxPid + 1);
            int chSupported = ("LOOPER".equals(b.family()) || "CONTROLLERS".equals(b.family())) ? 1 : 4;

            for (int eid : b.effectIds()) {
                VirtualBlockState st = new VirtualBlockState(eid, b, chSupported, stride);
                // Seed mid-range defaults for continuous params so readbacks are realistic
                for (ParamSpec p : b.params()) {
                    int defaultWire = defaultWireFor(p);
                    for (int ch = 0; ch < chSupported; ch++) {
                        st.setParam(ch, p.pid(), defaultWire);
                    }
                }
                blocks.put(eid, st);
            }
        }

        // Wire realistic Preset 017 "AC-20 Deluxe" along spine wireRow = 2 (FM9 Row 3)
        // with explicit horizontal incoming-cable masks (bit 2 = 0x04 for cols 1..13)
        int spineMask = 1 << 2;
        placeOnGrid(2, 0, 37, false, 0, 0);          // Input 1 (source: inRowMask = 0)
        placeOnGrid(2, 1, 46, false, 0, spineMask);  // Comp 1 (Ch A)
        placeShunt(2, 2, spineMask, 1024);           // Free pre-amp shunt
        placeOnGrid(2, 3, 118, true, 0, spineMask);  // Drive 1 (bypassed, Ch A)
        placeOnGrid(2, 4, 58, false, 3, spineMask);  // Amp 1 (Ch D = AC-20 12AX7 Treble)
        placeOnGrid(2, 5, 62, false, 1, spineMask);  // Cab 1 (Ch B)
        placeOnGrid(2, 6, 78, true, 0, spineMask);   // Chorus 1 (bypassed)
        placeOnGrid(2, 7, 74, true, 0, spineMask);   // MultiTap 1 (bypassed)
        placeOnGrid(2, 8, 178, true, 0, spineMask);  // Plex 1 (effectId 178 >= 128!)
        placeShunt(2, 9, spineMask, 1025);           // Free post-cab shunt
        placeOnGrid(2, 10, 70, false, 0, spineMask); // Delay 1
        placeOnGrid(2, 11, 66, false, 0, spineMask); // Reverb 1
        placeShunt(2, 12, spineMask, 1026);          // Shunt
        placeOnGrid(2, 13, 42, false, 0, spineMask); // Output 1

        // Seed initial per-scene stored & live state snapshot across all 8 scenes
        for (int sc = 0; sc < 8; sc++) {
            Map<Integer, int[]> stored = new LinkedHashMap<>();
            Map<Integer, int[]> live = new LinkedHashMap<>();
            for (VirtualBlockState st : blocks.values()) {
                if (st.onGrid) {
                    stored.put(st.effectId, new int[] {st.bypassed ? 1 : 0, st.activeChannel});
                    live.put(st.effectId, new int[] {st.bypassed ? 1 : 0, st.activeChannel});
                }
            }
            savedSceneBlockStates.put(sc, stored);
            liveSceneBlockStates.put(sc, live);
        }

        // Seed specific musical values on Preset 017 AC-20 Deluxe
        setDisplayValue(46, 0, "COMP_TYPE", "Classic VCA Compressor");
        setDisplayValue(46, 0, "COMP_THRESH", -36.0);
        setDisplayValue(46, 0, "COMP_RATIO", 2.5);

        setDisplayValue(118, 0, "FUZZ_TYPE", "Tube Drive 3-Knob");
        setDisplayValue(118, 0, "FUZZ_DRIVE", 3.0);

        // Amp 1 Ch D -> AC-20 12AX7 Treble
        setDisplayValue(58, 3, "DISTORT_TYPE", "AC-20 12AX7 Treble");
        setDisplayValue(58, 3, "DISTORT_DRIVE", 6.0);
        setDisplayValue(58, 3, "DISTORT_BASS", 5.0);
        setDisplayValue(58, 3, "DISTORT_MID", 5.0);
        setDisplayValue(58, 3, "DISTORT_TREBLE", 5.0);
        setDisplayValue(58, 3, "DISTORT_MASTER", 9.5);
        setDisplayValue(58, 3, "DISTORT_PAHICUT", 3.5);
        setDisplayValue(58, 3, "DISTORT_HICUT", 12000.0);
        setDisplayValue(58, 3, "DISTORT_LEVEL", -10.0);

        // Cab 1 Ch B -> Factory 1 cab #105
        setDisplayValue(62, 1, "CABINET_MODE", "LEGACY");
        setDisplayValue(62, 1, "CABINET_BANK1", "FACTORY 1");
        setDisplayValue(62, 1, "CABINET_TYPE1", 105.0);

        // Delay 1 Ch A -> Stereo Mind Guy 360 ms
        setDisplayValue(70, 0, "DELAY_MODEL", "Stereo Mind Guy");
        setDisplayValue(70, 0, "DELAY_TIME1", 360.0);
        setDisplayValue(70, 0, "DELAY_MIX", 22.0);

        // Reverb 1 Ch A -> Room: Medium Room
        setDisplayValue(66, 0, "REVERB_TYPE", "Room: Medium Room");
        setDisplayValue(66, 0, "REVERB_TIME", 1.8);
        setDisplayValue(66, 0, "REVERB_MIX", 20.0);

        // Plex 1 Ch A -> Shimmer Verb
        setDisplayValue(178, 0, "PLEX_PRESETS", "Shimmer Verb");
        setDisplayValue(178, 0, "PLEX_BASETYPE", "Shimmer Verb");
    }

    private static void resetToDefaultsLocked(VirtualBlockState st) {
        Arrays.fill(st.allChannelsWire16, 0);
        for (ParamSpec p : st.spec.params()) {
            int defaultWire = defaultWireFor(p);
            for (int ch = 0; ch < st.channelsSupported; ch++) {
                st.setParam(ch, p.pid(), defaultWire);
            }
        }
        st.activeChannel = 0;
        st.bypassed = false;
    }

    private void placeOnGrid(int wireRow, int col, int effectId, boolean bypassed, int activeCh, int inRowMask) {
        VirtualBlockState st = blocks.get(effectId);
        if (st != null) {
            st.onGrid = true;
            st.bypassed = bypassed;
            st.activeChannel = Math.clamp(activeCh, 0, st.channelsSupported - 1);
        }
        grid[wireRow][col] = new RawGridCell(wireRow, col, effectId, false, inRowMask & 0x3F);
        shuntIdAtCell[wireRow][col] = 0;
    }

    private void placeShunt(int wireRow, int col, int inRowMask, int shuntId) {
        grid[wireRow][col] = new RawGridCell(wireRow, col, 0, true, inRowMask & 0x3F);
        shuntIdAtCell[wireRow][col] = shuntId;
    }

    private void setDisplayValue(int effectId, int channel, String paramName, Object val) {
        VirtualBlockState st = blocks.get(effectId);
        if (st == null) {
            return;
        }
        st.spec.findParam(paramName).ifPresent(p -> {
            if (val instanceof String s && p.isEnum()) {
                int ord = p.resolveOptionOrdinal(s);
                if (ord >= 0) {
                    st.setParam(channel, p.pid(), Fm9TaperLaws.enumOptionIndexToWire16(p, ord));
                }
            } else if (val instanceof Number n) {
                st.setParam(channel, p.pid(), Fm9TaperLaws.displayToWire16(p, n.doubleValue()));
            }
        });
    }

    private static int defaultWireFor(ParamSpec p) {
        if (p.isEnum()) {
            return Fm9TaperLaws.enumMinWireOrdinal(p);
        }
        if (p.isNumericEnum()) {
            if (p.min() <= 0.0 && p.max() >= 0.0) {
                return Fm9TaperLaws.displayToWire16(p, 0.0);
            }
            return 0;
        }
        if (Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
            return 0;
        }
        if (p.min() <= 0.0 && p.max() >= 0.0) {
            return Fm9TaperLaws.displayToWire16(p, 0.0);
        }
        double mid = p.isLogTaper() ? Math.sqrt(p.min() * p.max()) : (0.5 * (p.min() + p.max()));
        return Fm9TaperLaws.displayToWire16(p, mid);
    }

    private List<byte[]> handleRequestLocked(byte[] full) {
        int fn = full[5] & 0xFF;
        return switch (fn) {
            case Fm9SysexProtocol.FN_FIRMWARE -> List.of(Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_FIRMWARE, 13, 0));

            case Fm9SysexProtocol.FN_BYPASS -> {
                int eid = Fm9SysexProtocol.unpack14(full[6], full[7]);
                int dd = full[8] & 0x7F;
                VirtualBlockState st = blocks.get(eid);
                if (st != null && dd != 0x7F) {
                    st.bypassed = (dd != 0);
                }
                int cur = (st != null && st.bypassed) ? 1 : 0;
                int[] blk = Fm9SysexProtocol.pack14(eid);
                yield List.of(Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_BYPASS, blk[0], blk[1], cur));
            }

            case Fm9SysexProtocol.FN_CHANNEL -> {
                int eid = Fm9SysexProtocol.unpack14(full[6], full[7]);
                int dd = full[8] & 0x7F;
                VirtualBlockState st = blocks.get(eid);
                if (st != null && dd <= 3) {
                    st.activeChannel = Math.min(dd, st.channelsSupported - 1);
                }
                int cur = st != null ? st.activeChannel : 0;
                int[] blk = Fm9SysexProtocol.pack14(eid);
                yield List.of(Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_CHANNEL, blk[0], blk[1], cur));
            }

            case Fm9SysexProtocol.FN_SCENE -> {
                int dd = full[6] & 0x7F;
                if (dd <= 7 && dd != activeScene0Based) {
                    // Save outgoing scene's live bypass/channel map
                    Map<Integer, int[]> outLive = liveSceneBlockStates.computeIfAbsent(
                            activeScene0Based, k -> new LinkedHashMap<>());
                    for (VirtualBlockState st : blocks.values()) {
                        if (st.onGrid) {
                            outLive.put(st.effectId, new int[] {st.bypassed ? 1 : 0, st.activeChannel});
                        }
                    }
                    activeScene0Based = dd;
                    Map<Integer, int[]> incoming = sceneRevertEnabled
                            ? savedSceneBlockStates.getOrDefault(dd, Map.of())
                            : liveSceneBlockStates.getOrDefault(dd, Map.of());
                    for (Map.Entry<Integer, int[]> e : incoming.entrySet()) {
                        VirtualBlockState st = blocks.get(e.getKey());
                        if (st != null && st.onGrid) {
                            st.bypassed = e.getValue()[0] != 0;
                            st.activeChannel = Math.clamp(e.getValue()[1], 0, st.channelsSupported - 1);
                        }
                    }
                }
                yield List.of(Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_SCENE, activeScene0Based));
            }

            case Fm9SysexProtocol.FN_PRESET_NAME -> {
                int reqSlot = Fm9SysexProtocol.unpack14(full[6], full[7]);
                int num = (full[6] == 0x7F && full[7] == 0x7F) ? presetNumber : reqSlot;
                String nm = (num == presetNumber) ? presetName : ("Preset " + num);
                yield List.of(buildAsciiReply(Fm9SysexProtocol.FN_PRESET_NAME, Fm9SysexProtocol.pack14(num), nm));
            }

            case Fm9SysexProtocol.FN_SCENE_NAME -> {
                int sc = full[6] & 0x7F;
                int idx = (sc == 0x7F) ? activeScene0Based : Math.clamp(sc, 0, 7);
                yield List.of(buildAsciiReply(Fm9SysexProtocol.FN_SCENE_NAME, new int[] {idx}, sceneNames[idx]));
            }

            case Fm9SysexProtocol.FN_STATUS_DUMP -> {
                List<Integer> body = new ArrayList<>();
                body.add(Fm9SysexProtocol.FN_STATUS_DUMP);
                for (VirtualBlockState st : blocks.values()) {
                    if (!st.onGrid) {
                        continue;
                    }
                    int[] blk = Fm9SysexProtocol.pack14(st.effectId);
                    int stateByte = (st.bypassed ? 1 : 0)
                            | ((st.activeChannel & 0x7) << 1)
                            | ((st.channelsSupported & 0x7) << 4);
                    body.add(blk[0]);
                    body.add(blk[1]);
                    body.add(stateByte);
                }
                yield List.of(Fm9SysexProtocol.frame(body.stream().mapToInt(Integer::intValue).toArray()));
            }

            case Fm9SysexProtocol.FN_TEMPO -> {
                if ((full[6] & 0x7F) == 0x7F && (full[7] & 0x7F) == 0x7F) {
                    int[] t = Fm9SysexProtocol.pack14(tempoBpm);
                    yield List.of(Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_TEMPO, t[0], t[1]));
                }
                // Fire-and-forget tempo SET: real FM9 sends NO reply frame!
                tempoBpm = Math.clamp(Fm9SysexProtocol.unpack14(full[6], full[7]), 30, 250);
                yield List.of();
            }

            case Fm9SysexProtocol.FN_BULK_READ -> {
                int eid = Fm9SysexProtocol.unpack14(full[6], full[7]);
                if (modifierSlots.containsKey(eid)) {
                    yield Fm9SysexProtocol.encodeBulkDumpBurst(eid, modifierSlots.get(eid));
                }
                VirtualBlockState st = blocks.get(eid);
                if (st == null) {
                    yield List.of(Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_NAK, Fm9SysexProtocol.FN_BULK_READ, 1));
                }
                yield Fm9SysexProtocol.encodeBulkDumpBurst(eid, st.allChannelsWire16);
            }

            case Fm9SysexProtocol.FN_MULTI -> handleMultiLocked(full);

            default -> List.of();
        };
    }

    private List<byte[]> handleMultiLocked(byte[] full) {
        int sub = full[6] & 0xFF;
        return switch (sub) {
            case Fm9SysexProtocol.SUB_GRID_READ -> {
                List<RawGridCell> flat = new ArrayList<>(Fm9SysexProtocol.WIRE_GRID_ROWS * Fm9SysexProtocol.WIRE_GRID_COLS);
                for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
                    flat.addAll(Arrays.asList(grid[r]));
                }
                yield List.of(Fm9SysexProtocol.encodeSyntheticGridReply(flat));
            }

            case Fm9SysexProtocol.SUB_GRID_SELECT -> {
                if (full.length < Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH) {
                    // Empirically verified FM9 FW 13.00: truncated 0x30 returns status 0x05 without moving cursor
                    yield List.of(Fm9SysexProtocol.frame(
                            Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_SELECT, 0x00,
                            0x00, 0x00, 0x00, 0x00,
                            0x00, 0x00, 0x00, 0x00, 0x00,
                            0x05, 0x00, 0x00, 0x00));
                }
                selectedGridCellIndex = Fm9SysexProtocol.decodeUint32Septets(
                        full[12], full[13], full[14], full[15], full[16]);
                int[] pos5 = Fm9SysexProtocol.encodeUint32Septets(selectedGridCellIndex);
                yield List.of(Fm9SysexProtocol.frame(
                        Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_SELECT, 0x00,
                        0x00, 0x00, 0x00, 0x00,
                        pos5[0], pos5[1], pos5[2], pos5[3], pos5[4],
                        0x00, 0x00, 0x00, 0x00));
            }

            case Fm9SysexProtocol.SUB_GRID_PLACE -> {
                int eid = Fm9SysexProtocol.unpack14(full[8], full[9]);
                int[] blk = Fm9SysexProtocol.pack14(eid);
                if (full.length < Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH) {
                    yield List.of(Fm9SysexProtocol.frame(
                            Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE, 0x00,
                            blk[0], blk[1], 0x00, 0x00,
                            0x19, 0x00, 0x00, 0x00, 0x00,
                            0x05, 0x00, 0x00, 0x00));
                }
                // Empirically verified FM9 FW 13.00: 0x01 0x32 acts on the cursor moved by 0x01 0x30!
                int cellIdx = selectedGridCellIndex;
                int col = cellIdx / Fm9SysexProtocol.WIRE_GRID_ROWS;
                int row = cellIdx % Fm9SysexProtocol.WIRE_GRID_ROWS;
                int flag = 0x02;
                if (row >= 0 && row < Fm9SysexProtocol.WIRE_GRID_ROWS
                        && col >= 0 && col < Fm9SysexProtocol.WIRE_GRID_COLS) {
                    RawGridCell prev = grid[row][col];
                    int preservedMask = prev.inRowMask();
                    boolean occupied = prev.effectId() > 0 || prev.shunt();
                    if (eid != 0 && rejectPlaceOnOccupied && occupied) {
                        flag = 0x02;
                    } else if (eid == 0) {
                        // Empirically verified FM9 FW 13.00: clearing a cell removes the block/shunt AND
                        // wipes both its incoming cables and its outgoing cables into col + 1!
                        if (prev.effectId() > 0 && blocks.containsKey(prev.effectId())) {
                            blocks.get(prev.effectId()).onGrid = false;
                        }
                        grid[row][col] = new RawGridCell(row, col, 0, false, 0);
                        shuntIdAtCell[row][col] = 0;
                        if (col + 1 < Fm9SysexProtocol.WIRE_GRID_COLS) {
                            int bit = 1 << row;
                            for (int dr = 0; dr < Fm9SysexProtocol.WIRE_GRID_ROWS; dr++) {
                                RawGridCell nxt = grid[dr][col + 1];
                                if ((nxt.inRowMask() & bit) != 0) {
                                    grid[dr][col + 1] = new RawGridCell(
                                            nxt.wireRow(), nxt.col(), nxt.effectId(), nxt.shunt(),
                                            nxt.inRowMask() & ~bit);
                                }
                            }
                        }
                        flag = 0x00;
                    } else if (Fm9SysexProtocol.isShuntEffectId(eid)
                            || (validShuntIds != null && Fm9SysexProtocol.isLegacyShuntPoolId(eid))) {
                        boolean blockedBySingleShunt = strictFm9SingleShunt && anyShuntActiveElsewhere(row, col);
                        boolean alreadyUsed = requireDistinctShuntIds && isShuntIdActiveElsewhere(eid, row, col);
                        boolean inPool = validShuntIds == null || validShuntIds.contains(eid);
                        if (!blockedBySingleShunt && !alreadyUsed && inPool) {
                            if (prev.effectId() > 0 && blocks.containsKey(prev.effectId())) {
                                blocks.get(prev.effectId()).onGrid = false;
                            }
                            grid[row][col] = new RawGridCell(row, col, 0, true, preservedMask);
                            shuntIdAtCell[row][col] = eid;
                            flag = 0x00;
                        }
                    } else {
                        VirtualBlockState st = blocks.get(eid);
                        if (st != null && !st.onGrid) {
                            if (prev.effectId() > 0 && blocks.containsKey(prev.effectId())) {
                                blocks.get(prev.effectId()).onGrid = false;
                            }
                            st.onGrid = true;
                            st.bypassed = false;
                            if (resetBlockOnPlace) {
                                resetToDefaultsLocked(st);
                            }
                            grid[row][col] = new RawGridCell(row, col, eid, false, preservedMask);
                            shuntIdAtCell[row][col] = 0;
                            flag = 0x00;
                        }
                    }
                }
                yield List.of(Fm9SysexProtocol.frame(
                        Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_PLACE, 0x00,
                        blk[0], blk[1], 0x00, 0x00,
                        0x19, 0x00, 0x00, 0x00, 0x00,
                        flag, 0x00, 0x00, 0x00));
            }

            case Fm9SysexProtocol.SUB_GRID_CABLE -> {
                CableCommand cmd = Fm9SysexProtocol.parseGridCableCommand(full);
                int flag = 0x06;
                if (cmd.dstCol() == cmd.srcCol() + 1
                        && cmd.srcWireRow() >= 0 && cmd.srcWireRow() < Fm9SysexProtocol.WIRE_GRID_ROWS
                        && cmd.dstWireRow() >= 0 && cmd.dstWireRow() < Fm9SysexProtocol.WIRE_GRID_ROWS
                        && cmd.dstCol() >= 1 && cmd.dstCol() < Fm9SysexProtocol.WIRE_GRID_COLS) {
                    RawGridCell src = grid[cmd.srcWireRow()][cmd.srcCol()];
                    RawGridCell dst = grid[cmd.dstWireRow()][cmd.dstCol()];
                    boolean srcOccupied = src.effectId() > 0 || src.shunt();
                    boolean dstOccupied = dst.effectId() > 0 || dst.shunt();
                    if (!cmd.connect() || (srcOccupied && dstOccupied)) {
                        int bit = 1 << cmd.srcWireRow();
                        int nextMask = cmd.connect() ? (dst.inRowMask() | bit) : (dst.inRowMask() & ~bit);
                        grid[cmd.dstWireRow()][cmd.dstCol()] = new RawGridCell(
                                dst.wireRow(), dst.col(), dst.effectId(), dst.shunt(), nextMask);
                        flag = 0x00;
                    }
                }
                yield List.of(Fm9SysexProtocol.frame(
                        Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_CABLE, 0x00,
                        0x00, 0x00, 0x00, 0x00,
                        0x19, 0x00, 0x00, 0x00, 0x00,
                        flag, 0x00, 0x00, 0x00));
            }

            case Fm9SysexProtocol.SUB_SET_DISCRETE -> {
                int eid = Fm9SysexProtocol.unpack14(full[8], full[9]);
                int pid = Fm9SysexProtocol.unpack14(full[10], full[11]);
                float val = Fm9SysexProtocol.decodeFloat32Septets(full[12], full[13], full[14], full[15], full[16]);
                VirtualBlockState st = blocks.get(eid);
                // CRITICAL HARDWARE QUIRK: sub=0x09 with 0.0f is FM9's GET query no-op!
                if (st != null && val != 0.0f) {
                    ParamSpec p = st.spec.paramByPid(pid).orElse(null);
                    if (p != null && p.isNumericEnum()) {
                        // Real FM9 FW 13.00 rejects shifted ordinals > max on 0x09 (e.g. PITCH_STEP2=26 > +24)!
                        if (val >= p.min() && val <= p.max()) {
                            st.setParam(st.activeChannel, pid, Fm9TaperLaws.displayToWire16(p, val));
                        }
                    } else if (p != null && Fm9TaperLaws.isDiscreteWireOrdinal(p)) {
                        int minOrd = Fm9TaperLaws.enumMinWireOrdinal(p);
                        int rounded = Math.round(val);
                        if (rounded >= minOrd) {
                            st.setParam(st.activeChannel, pid, rounded);
                        }
                    } else {
                        st.setParam(st.activeChannel, pid,
                                (int) Math.round(Math.clamp(val, 0.0f, 1.0f) * Fm9TaperLaws.MAX_WIRE16));
                    }
                    syncDualTypePidsIfNeeded(st, pid);
                }
                yield List.of();
            }

            case Fm9SysexProtocol.SUB_SET_CONT -> {
                int eid = Fm9SysexProtocol.unpack14(full[8], full[9]);
                int pid = Fm9SysexProtocol.unpack14(full[10], full[11]);
                float val = Fm9SysexProtocol.decodeFloat32Septets(full[12], full[13], full[14], full[15], full[16]);
                VirtualBlockState st = blocks.get(eid);
                if (st != null) {
                    ParamSpec p = st.spec.paramByPid(pid).orElse(null);
                    if (p != null && p.isNumericEnum()) {
                        double span = Math.max(0.0, p.max() - p.min());
                        st.setParam(st.activeChannel, pid, (int) Math.round(Math.clamp(val, 0.0f, 1.0f) * span));
                    } else if (p != null && p.isEnum() && val == 0.0f) {
                        st.setParam(st.activeChannel, pid, Fm9TaperLaws.enumMinWireOrdinal(p));
                    } else if (p != null && Fm9TaperLaws.isDiscreteWireOrdinal(p) && val == 0.0f) {
                        st.setParam(st.activeChannel, pid, 0);
                    } else {
                        st.setParam(st.activeChannel, pid,
                                (int) Math.round(Math.clamp(val, 0.0f, 1.0f) * Fm9TaperLaws.MAX_WIRE16));
                    }
                    syncDualTypePidsIfNeeded(st, pid);
                }
                yield List.of();
            }

            case Fm9SysexProtocol.SUB_CPU_READ -> {
                double cpu = simulatedHardwareCpuPct >= 0.0
                        ? simulatedHardwareCpuPct
                        : computeSimulatedCpuLocked();
                int[] f5 = Fm9SysexProtocol.encodeFloat32Septets((float) cpu);
                yield List.of(Fm9SysexProtocol.frame(
                        Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_CPU_READ, 0x00,
                        0x00, 0x00, 0x00, 0x00,
                        f5[0], f5[1], f5[2], f5[3], f5[4],
                        0x00, 0x00, 0x00, 0x00));
            }

            case Fm9SysexProtocol.SUB_DISPLAY_READ -> {
                int eid = Fm9SysexProtocol.unpack14(full[8], full[9]);
                int pid = Fm9SysexProtocol.unpack14(full[10], full[11]);
                Float simMeter = resolveSimulatedMeterLocked(eid, pid);
                if (simMeter != null) {
                    yield List.of(buildDisplayReadReply(eid, pid, simMeter, ""));
                }
                VirtualBlockState st = blocks.get(eid);
                if (st == null) {
                    yield List.of();
                }
                int w16 = st.getParam(st.activeChannel, pid);
                ParamSpec p = st.spec.paramByPid(pid).orElse(null);
                String text = p != null ? Fm9TaperLaws.formatWire16(p, w16) : Integer.toString(w16);
                float norm = (p != null && Fm9TaperLaws.isDiscreteWireOrdinal(p))
                        ? (float) w16
                        : (w16 / (float) Fm9TaperLaws.MAX_WIRE16);
                yield List.of(buildDisplayReadReply(eid, pid, norm, text));
            }

            default -> List.of();
        };
    }

    private double computeSimulatedCpuLocked() {
        List<Integer> eids = new ArrayList<>();
        for (VirtualBlockState st : blocks.values()) {
            if (st.onGrid) {
                eids.add(st.effectId);
            }
        }
        return Math.clamp(catalog.estimateDspLoadPct(eids, Map.of()), 10.0, 99.0);
    }

    private Float resolveSimulatedMeterLocked(int eid, int pid) {
        if (eid == 37 && pid == Fm9SysexProtocol.IN_LEVEL_PID) {
            return (float) Math.pow(10.0, simulatedIn1Dbfs / 20.0);
        }
        if ((eid == 42 || eid == 43)
                && (pid == Fm9SysexProtocol.OUT_VU_LEFT_PID || pid == Fm9SysexProtocol.OUT_VU_RIGHT_PID)) {
            double db = simulatedOut1BaseDbfs;
            if (Double.isFinite(simulatedAmpBaselineLevelDb)) {
                double curAmp = currentDisplayValueLocked(58, "DISTORT_LEVEL");
                if (Double.isFinite(curAmp)) {
                    db += (curAmp - simulatedAmpBaselineLevelDb);
                }
            }
            if (Double.isFinite(simulatedOut1BaselineLevelDb)) {
                double curOut = currentDisplayValueLocked(42, "OUTPUT_LEVEL");
                if (Double.isFinite(curOut)) {
                    db += (curOut - simulatedOut1BaselineLevelDb);
                }
            }
            if (Double.isFinite(simulatedOut1BaselineSceneDb)) {
                double curSc = currentDisplayValueLocked(42, "OUTPUT_SCENE" + (activeScene0Based + 1));
                if (Double.isFinite(curSc)) {
                    db += (curSc - simulatedOut1BaselineSceneDb);
                }
            }
            return (float) Math.pow(10.0, db / 20.0);
        }
        if (eid == 58) {
            return switch (pid) {
                case Fm9SysexProtocol.AMP_VCCMON_PID -> (float) simulatedAmpVccMon;
                case Fm9SysexProtocol.AMP_GAINMON_PID -> (float) simulatedAmpGainMon;
                case Fm9SysexProtocol.AMP_INDYNMON_PID -> (float) simulatedAmpInDynMon;
                case Fm9SysexProtocol.AMP_VPLATEMON_PID -> (float) Math.pow(10.0, simulatedAmpPlateDbfs / 20.0);
                default -> null;
            };
        }
        return null;
    }

    private double currentDisplayValueLocked(int eid, String paramName) {
        VirtualBlockState st = blocks.get(eid);
        if (st == null || !st.onGrid) {
            return Double.NaN;
        }
        ParamSpec p = st.spec.findParam(paramName).orElse(null);
        if (p == null) {
            return Double.NaN;
        }
        int w16 = st.getParam(st.activeChannel, p.pid());
        return Fm9TaperLaws.wire16ToDisplay(p, w16);
    }

    private boolean isShuntIdActiveElsewhere(int shuntId, int targetRow, int targetCol) {
        for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
            for (int c = 0; c < Fm9SysexProtocol.WIRE_GRID_COLS; c++) {
                if (r == targetRow && c == targetCol) {
                    continue;
                }
                if (grid[r][c].shunt() && shuntIdAtCell[r][c] == shuntId) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean anyShuntActiveElsewhere(int targetRow, int targetCol) {
        for (int r = 0; r < Fm9SysexProtocol.WIRE_GRID_ROWS; r++) {
            for (int c = 0; c < Fm9SysexProtocol.WIRE_GRID_COLS; c++) {
                if (r == targetRow && c == targetCol) {
                    continue;
                }
                if (grid[r][c].shunt()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * When MULTITAP_BASETYPE (pid 0, e.g. "Diffusor") or PLEX_BASETYPE (pid 0) changes on hardware,
     * keep primaryTypePid aligned if matching so activeSubtype display stays coherent.
     */
    private static void syncDualTypePidsIfNeeded(VirtualBlockState st, int writtenPid) {
        Integer prim = st.spec.primaryTypePid();
        Integer sec = st.spec.secondaryTypePid();
        if (prim != null && sec != null && writtenPid == sec) {
            ParamSpec secP = st.spec.paramByPid(sec).orElse(null);
            ParamSpec primP = st.spec.paramByPid(prim).orElse(null);
            if (secP != null && primP != null) {
                String baseOpt = secP.optionAt(st.getParam(st.activeChannel, sec));
                int matchOrd = primP.resolveOptionOrdinal(baseOpt);
                if (matchOrd < 0 && "Diffusor".equalsIgnoreCase(baseOpt)) {
                    matchOrd = primP.resolveOptionOrdinal("Quad Diffusor");
                }
                if (matchOrd >= 0) {
                    st.setParam(st.activeChannel, prim, matchOrd);
                }
            }
        }
    }

    private static byte[] buildAsciiReply(int fn, int[] headerIds, String text) {
        byte[] ascii = (text == null ? "" : text).getBytes(StandardCharsets.US_ASCII);
        int len = Math.min(32, ascii.length);
        int[] payload = new int[1 + headerIds.length + 32];
        int p = 0;
        payload[p++] = fn;
        for (int h : headerIds) {
            payload[p++] = h & 0x7F;
        }
        for (int i = 0; i < 32; i++) {
            payload[p++] = i < len ? (ascii[i] & 0x7F) : 0x00;
        }
        return Fm9SysexProtocol.frame(payload);
    }

    private static byte[] buildDisplayReadReply(int eid, int pid, float norm, String text) {
        int[] blk = Fm9SysexProtocol.pack14(eid);
        int[] prm = Fm9SysexProtocol.pack14(pid);
        int[] flt = Fm9SysexProtocol.encodeFloat32Septets(norm);
        int[] len14 = Fm9SysexProtocol.pack14(text.length());
        int[] t7 = Fm9SysexProtocol.encodeText7(text);
        int[] payload = new int[16 + t7.length + 2];
        int p = 0;
        payload[p++] = Fm9SysexProtocol.FN_MULTI;
        payload[p++] = Fm9SysexProtocol.SUB_DISPLAY_READ;
        payload[p++] = 0x00;
        payload[p++] = blk[0];
        payload[p++] = blk[1];
        payload[p++] = prm[0];
        payload[p++] = prm[1];
        for (int f : flt) {
            payload[p++] = f;
        }
        payload[p++] = 0x00;
        payload[p++] = 0x00;
        payload[p++] = len14[0];
        payload[p++] = len14[1];
        for (int b : t7) {
            payload[p++] = b;
        }
        return Fm9SysexProtocol.frame(payload);
    }
}
