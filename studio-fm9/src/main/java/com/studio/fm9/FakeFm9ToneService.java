package com.studio.fm9;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.studio.fm9.Fm9Models.ChatMessage;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9ApplyReport;
import com.studio.fm9.Fm9Models.Fm9BlockInfo;
import com.studio.fm9.Fm9Models.Fm9ChatReply;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9Models.Fm9RigState;
import com.studio.fm9.Fm9Models.Fm9SnapshotStatus;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/**
 * Lightweight in-memory {@link Fm9ToneService} stub used for fast isolated UI/conductor unit tests.
 */
public final class FakeFm9ToneService implements Fm9ToneService {

    private volatile boolean connected = true;
    private volatile int activeScene = 1;
    private volatile int currentTempoBpm = 120;
    private volatile boolean undoAvailable = false;
    private volatile String undoSummary = "";
    private volatile boolean onSlotA = true;
    private final List<Integer> tempoHistory = new ArrayList<>();
    private final SimFm9MidiTransport simTransport = new SimFm9MidiTransport();
    private final Fm9DeviceClient simClient = new Fm9DeviceClient(simTransport, Fm9UnifiedCatalog.loadDefault(), null);
    private final Map<String, String> values = new LinkedHashMap<>(Map.of(
            "AMP_MODEL", "AC-20 12AX7 Treble",
            "DISTORT_DRIVE", "6.0",
            "DISTORT_BASS", "5.0",
            "DISTORT_MID", "5.0",
            "DISTORT_TREBLE", "5.0",
            "DISTORT_PAHICUT", "3.5",
            "DELAY_TIME1", "360"
    ));

    private static final List<Fm9Models.Fm9SceneInfo> DEFAULT_SCENES = List.of(
            new Fm9Models.Fm9SceneInfo(1, "12AX7 Treble"),
            new Fm9Models.Fm9SceneInfo(2, "12AX7 Bass"),
            new Fm9Models.Fm9SceneInfo(3, "EF86 Treble"),
            new Fm9Models.Fm9SceneInfo(4, "EF86 Bass"),
            new Fm9Models.Fm9SceneInfo(5, "Delay>Amp"),
            new Fm9Models.Fm9SceneInfo(6, "Amp>Delay"),
            new Fm9Models.Fm9SceneInfo(7, "Shimmer"),
            new Fm9Models.Fm9SceneInfo(8, "EF86 Treble Dry Comp")
    );

    public void setConnected(boolean connected) {
        this.connected = connected;
        this.simTransport.setConnected(connected);
    }

    @Override
    public Optional<FullRigSnapshot> fetchFullSnapshot() {
        return Optional.of(connected
                ? simClient.readFullRigSnapshot()
                : FullRigSnapshot.disconnected("SIMULATOR disconnected"));
    }

    @Override
    public Optional<Fm9RigApi> directRigApi() {
        return Optional.of(simClient);
    }

    public int currentTempoBpm() {
        return currentTempoBpm;
    }

    public synchronized List<Integer> tempoHistory() {
        return List.copyOf(tempoHistory);
    }

    @Override
    public Fm9RigState fetchState() {
        if (!connected) {
            return Fm9RigState.unplugged("SIMULATOR disconnected");
        }
        String sceneName = DEFAULT_SCENES.get(Math.clamp(activeScene - 1, 0, DEFAULT_SCENES.size() - 1)).name();
        List<Fm9BlockInfo> blocks = List.of(
                new Fm9BlockInfo(37, "INPUT", 1, "In 1", false, "A"),
                new Fm9BlockInfo(118, "DRIVE", 1, "Drv 1 [Tube Drive 3-Knob]", true, "A"),
                new Fm9BlockInfo(58, "AMP", 1, "Amp 1 [AC-20 12AX7 Treble]", false, "D"),
                new Fm9BlockInfo(62, "CAB", 1, "Cab 1 [LEGACY]", false, "B"),
                new Fm9BlockInfo(74, "MULTITAP", 1, "MultDly 1 [Quad Diffusor]", false, "A"),
                new Fm9BlockInfo(70, "DELAY", 1, "Dly 1 [Stereo Mind Guy]", false, "A"),
                new Fm9BlockInfo(66, "REVERB", 1, "Rev 1 [Room: Medium Room]", false, "A"),
                new Fm9BlockInfo(42, "OUTPUT", 1, "Out 1", false, "A")
        );
        Map<String, String> snapVals;
        synchronized (this) {
            snapVals = new LinkedHashMap<>(values);
        }
        return new Fm9RigState(
                true, true, 17, "017", "AC-20 Deluxe",
                activeScene, sceneName, DEFAULT_SCENES, blocks, snapVals, false, "");
    }

    @Override
    public Fm9ChatReply chat(List<ChatMessage> messages) {
        String last = messages == null || messages.isEmpty()
                ? ""
                : messages.get(messages.size() - 1).content();
        return new Fm9ChatReply(
                true,
                "On AC-20 12AX7 Treble (Ch D), backing Bass down to 3.6, shaping Class-A Hi Cut to 4.8, "
                        + "and locking dotted-eighth MultiTap Diffusor to " + currentTempoBpm
                        + " BPM keeps chords articulate. (Asked: " + last + ")",
                last,
                ""
        );
    }

    @Override
    public Fm9PlanProposal plan(String prompt, boolean wholeRig) {
        List<Fm9Action> actions = List.of(
                new Fm9Action("set_param", "AMP", 1, "DISTORT_BASS", 3.6, null, "", "",
                        "[AC-20 12AX7 Treble] Bass", null, null,
                        "Tighten AC-20 low-end bloom", List.of(), List.of(),
                        "{\"kind\":\"set_param\",\"block\":\"AMP\",\"instance\":1,\"param\":\"DISTORT_BASS\",\"value\":3.6}"),
                new Fm9Action("set_param", "AMP", 1, "DISTORT_PAHICUT", 4.8, null, "", "",
                        "[AC-20 12AX7 Treble] Hi Cut", null, null,
                        "Smooth Class-A EL84 top-end chime", List.of(), List.of(),
                        "{\"kind\":\"set_param\",\"block\":\"AMP\",\"instance\":1,\"param\":\"DISTORT_PAHICUT\",\"value\":4.8}"),
                new Fm9Action("set_enum", "MULTITAP", 1, "MULTITAP_LFOTYPE1", 1.0, null, "TRIANGLE", "",
                        "[Quad Diffusor] LFO 1 Type", null, null,
                        "Smooth linear chorusing modulation", List.of(), List.of(),
                        "{\"kind\":\"set_enum\",\"block\":\"MULTITAP\",\"instance\":1,\"param\":\"MULTITAP_LFOTYPE1\",\"option\":\"TRIANGLE\"}"),
                new Fm9Action("set_tempo", "", 1, "", (double) currentTempoBpm, null, "", "", "", null, null,
                        "Sync FM9 tempo to active studio track", List.of(), List.of(),
                        "{\"kind\":\"set_tempo\",\"value\":" + currentTempoBpm + "}")
        );
        String rawJson = "[" + String.join(",", actions.stream().map(Fm9Action::rawJson).toList()) + "]";
        return new Fm9PlanProposal(
                true,
                "Tightened AC-20 low end, smoothed Class-A Hi Cut, set MultiTap LFO 1 to Triangle, and locked tempo to "
                        + currentTempoBpm + " BPM.",
                "simdigest12345678",
                wholeRig,
                17,
                actions,
                List.of("Cab 1", "Rev 1"),
                rawJson,
                ""
        );
    }

    @Override
    public synchronized Fm9ApplyReport applyPlan(Fm9PlanProposal proposal) {
        return applyPlan(proposal, false);
    }

    @Override
    public synchronized Fm9ApplyReport applyPlan(Fm9PlanProposal proposal, boolean preserveExistingUndo) {
        if (!connected) {
            return new Fm9ApplyReport(false, 0, proposal.actions().size(), "FM9 disconnected", List.of());
        }
        for (Fm9Action a : proposal.actions()) {
            if ("set_param".equals(a.kind()) && a.value() != null) {
                values.put(a.param(), Double.toString(a.value()));
            } else if ("set_enum".equals(a.kind()) && !a.option().isBlank()) {
                values.put(a.param(), a.option());
            } else if ("set_tempo".equals(a.kind()) && a.value() != null) {
                currentTempoBpm = Math.clamp((int) Math.round(a.value()), MIN_TEMPO_BPM, MAX_TEMPO_BPM);
            }
        }
        if (!preserveExistingUndo || !undoAvailable) {
            undoAvailable = true;
            undoSummary = proposal.actions().size() + " parameters on 017 AC-20 Deluxe";
        }
        return new Fm9ApplyReport(
                true,
                proposal.actions().size(),
                0,
                "Verified " + proposal.actions().size() + "/" + proposal.actions().size() + " changes on FM9.",
                proposal.actions().stream().map(a -> "✓ " + a.humanLine()).toList()
        );
    }

    @Override
    public synchronized boolean setTempo(int bpm) {
        if (!connected) {
            return false;
        }
        int clamped = Math.clamp(bpm, MIN_TEMPO_BPM, MAX_TEMPO_BPM);
        this.currentTempoBpm = clamped;
        this.tempoHistory.add(clamped);
        return true;
    }

    @Override
    public boolean setScene(int scene1Based) {
        if (!connected || scene1Based < 1 || scene1Based > 8) {
            return false;
        }
        this.activeScene = scene1Based;
        return true;
    }

    @Override
    public Fm9SnapshotStatus fetchSnapshots() {
        return new Fm9SnapshotStatus(undoAvailable, undoSummary, true, !onSlotA);
    }

    @Override
    public synchronized boolean undo() {
        if (!connected || !undoAvailable) {
            return false;
        }
        values.put("DISTORT_BASS", "5.0");
        values.put("DISTORT_PAHICUT", "3.5");
        undoAvailable = false;
        undoSummary = "";
        return true;
    }

    @Override
    public synchronized boolean toggleAb() {
        if (!connected) {
            return false;
        }
        onSlotA = !onSlotA;
        return true;
    }

    @Override
    public void close() {
        simClient.close();
    }
}
