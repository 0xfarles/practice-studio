package com.studio.fm9.ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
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
import com.studio.fm9.Fm9RigApi.Fm9LiveTelemetry;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RawBlockBuffer;
import com.studio.fm9.Fm9RigApi.RawEditBufferSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.SceneProbeResult;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.Fm9StreamEvent;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneService;
import com.studio.fm9.Fm9ToneService.RigRead;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9FootswitchRemote;
import com.studio.fm9.automation.Fm9ParameterArbitrator;
import com.studio.fm9.automation.Fm9PerformanceAutomationConfig;
import com.studio.fm9.automation.Fm9PerformanceAutomationCoordinator;
import com.studio.fm9.automation.Fm9SceneRemoteConfig;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.fx.Fm9FxProfile;
import com.studio.fm9.fx.Fm9FxProfile.BankSlotBinding;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;
import com.studio.fm9.fx.Fm9FxProfile.MacroKnobSpec;
import com.studio.fm9.fx.Fm9FxProfileCapture;
import com.studio.fm9.fx.Fm9FxProfileRouter;
import com.studio.fm9.fx.Fm9FxProfileRouter.ActivationResult;
import com.studio.fm9.fx.Fm9FxProfileRouter.TierMatch;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankLoadResult;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankPreview;
import com.studio.fm9.fx.Fm9PerformanceBankBuilder.BankTier;
import com.studio.fm9.gain.Fm9AutoLevelCalculator.LevelRecommendation;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainAuditReport;
import com.studio.fm9.gain.Fm9GainStagingAnalyzer.Fm9GainFinding;
import com.studio.fm9.gain.Fm9HeadphoneVoicer;
import com.studio.fm9.gain.Fm9NoiseGateCalibrator.GateRecommendation;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9GridModel.GridCoord;
import com.studio.fm9.grid.Fm9TopologyDiffEngine;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9PlanStreamParser;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;

/**
 * Shared UI state &amp; async I/O controller synchronizing the compact
 * {@link com.studio.fm9.Fm9ToneDrawer} (Tab 1: Performance) and the full-width
 * {@link Fm9RigTabPanel} (Tab 5: FM9 Rig).
 *
 * <p>Threading: UI state lives on the EDT. Every device read and write runs on one worker
 * thread, in the order it was requested; the poll timer only asks that worker for a read. Rig
 * state therefore reaches the EDT in the order it was read, and a slow background poll can never
 * overwrite the result of the operation that finished after it. LLM calls run on their own
 * thread so a long plan does not hold up polling or scene changes.
 *
 * <p>Direct manual mouse/inspector edits apply immediately to the FM9 volatile edit
 * buffer (auto-arming {@code Undo} on the first edit if not yet armed). LLM plans
 * always stay gated behind explicit {@link #confirmPendingPlanAsync()}, and a staged plan can
 * only be confirmed while the rig still matches the state it was reviewed against.
 */
public final class Fm9WorkbenchController implements AutoCloseable {

    public interface Listener {
        void onWorkbenchChanged(Fm9WorkbenchController controller);
    }

    /** Lightweight listener receiving coalesced live-stream snapshots without repainting the 6×14 grid. */
    public interface StreamListener {
        void onStreamUpdated(Fm9StreamViewState state);
    }

    /** Lightweight listener receiving live hardware meters (~12 Hz) without repainting the 6×14 grid. */
    public interface TelemetryListener {
        void onTelemetryUpdated(Fm9LiveTelemetry telemetry);
    }

    /** Hardware-initiated FM9 Scene footswitch transition verified on the same preset (anti-echo filtered). */
    public record HardwareSceneChangeEvent(
            int presetNumber,
            int previousScene,
            int newScene,
            String sceneName,
            long timestampNanos
    ) {
        public HardwareSceneChangeEvent {
            sceneName = sceneName == null ? "" : sceneName;
        }
    }

    /** Listener notified immediately (< 180 ms) when the player physically stomps an FM9 scene footswitch. */
    public interface HardwareSceneListener {
        void onHardwareSceneChanged(HardwareSceneChangeEvent event);
    }

    /** S10 per-channel profile lease retaining active slot highlighting across live macro &amp; Arbitrator tweaks. */
    private record ChannelLease(String profileId, String subtypeAtLease) {
    }

    /**
     * In-memory cached effect block temporarily replaced by a pass-through shunt (or unity
     * {@code VOLPAN} bridge) on the FM9 to free DSP CPU while keeping cables intact and allowing
     * 1-click restoration with all 4 channels bit-for-bit preserved.
     */
    public record ParkedBlockSlot(
            int presetNumber,
            GridCoord coord,
            int effectId,
            String family,
            int instance,
            String gridLabel,
            String activeSubtype,
            int channelIndex,
            boolean wasBypassed,
            double savedCpuPct,
            RawBlockBuffer rawBuffer,
            int bridgeEffectId
    ) {
        public boolean usesVolpanBridge() {
            return bridgeEffectId > 0;
        }

        public String channelLetter() {
            int idx = Math.clamp(channelIndex, 0, 3);
            return String.valueOf((char) ('A' + idx));
        }
    }

    private final Fm9ToneService bridge;
    private final Fm9TempoSyncConductor tempoSync;
    private final Fm9MusicalSyncConductor musicalSync;
    private final Fm9ParameterArbitrator parameterArbitrator;
    private final Fm9FootswitchRemote footswitchRemote;
    private final Fm9PerformanceAutomationCoordinator performanceAutomation;
    private final boolean ownsMusicalSync;
    private final Fm9FxProfileStore fxProfileStore;
    private final Supplier<String> trackContextSupplier;
    private final Consumer<Boolean> onPersistSyncBpm;
    private final Consumer<Fm9MusicalSyncConfig> onPersistMusicalSync;
    private Consumer<Boolean> onPersistHeadphonesMode;
    private final StudioEventBus bus;

    private static final int MAX_TRANSCRIPT_ENTRIES = 400;
    private static final int MAX_RAW_STREAM_CHARS = 65_536;
    private static final long STREAM_COALESCE_MILLIS = 50L;
    private static final long TELEMETRY_POLL_MILLIS = 80L;
    public static final long SCENE_PROBE_POLL_MILLIS = 180L;
    public static final long APP_SCENE_ECHO_WINDOW_NANOS = 1_500_000_000L;
    public static final double FOOTSWITCH_TAKEOVER_HOLD_SEC = 20.0;
    private static final long MACRO_DEBOUNCE_MILLIS = 80L;
    private static final long CLOSE_GRACE_MILLIS = 4000L;
    private static final Fm9SnapshotStatus NO_SNAPSHOTS = new Fm9SnapshotStatus(false, "", false, false);

    /** The only thread that talks to the FM9: operations and polls run here, strictly in request order. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-workbench-worker");
        t.setDaemon(true);
        return t;
    });
    /** Plan and chat turns: slow, and no reason to hold the device thread while a model thinks. */
    private final ExecutorService llm = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-workbench-llm");
        t.setDaemon(true);
        return t;
    });
    /** Timer only: asks the worker for a poll, never reads the device itself. */
    private final ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "studio-fm9-workbench-poller");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean pollQueued = new AtomicBoolean(false);
    private final AtomicBoolean telemetryQueued = new AtomicBoolean(false);
    private final AtomicBoolean sceneProbeQueued = new AtomicBoolean(false);
    private final AtomicLong bundleSequence = new AtomicLong();

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<StreamListener> streamListeners = new CopyOnWriteArrayList<>();
    private final List<TelemetryListener> telemetryListeners = new CopyOnWriteArrayList<>();
    private final List<HardwareSceneListener> hardwareSceneListeners = new CopyOnWriteArrayList<>();
    private final List<ChatMessage> chatHistory = new ArrayList<>();
    private final List<String> transcriptEntries = new ArrayList<>();

    private Fm9RigState rigState = Fm9RigState.unplugged("Checking FM9...");
    private FullRigSnapshot fullSnapshot = FullRigSnapshot.disconnected("Checking FM9...");
    private Fm9GridModel liveGrid = Fm9GridModel.empty();
    private Fm9SnapshotStatus snapshotStatus = new Fm9SnapshotStatus(false, "", false, false);
    private double liveEstimatedCpuPct = 14.0;
    private double liveHardwareCpuPct = -1.0;
    private Fm9GainAuditReport gainAuditReport = Fm9GainAuditReport.empty();
    private Fm9LiveTelemetry liveTelemetry = Fm9LiveTelemetry.disconnected();
    private volatile boolean liveTelemetryEnabled = false;
    private ScheduledFuture<?> telemetryTask;
    private volatile boolean sceneProbeEnabled = false;
    private ScheduledFuture<?> sceneProbeTask;
    private volatile LongSupplier nanoClock = System::nanoTime;
    private final Object sceneSyncLock = new Object();
    private int lastAppCommandedScene = -1;
    private long lastAppCommandedSceneNanos = Long.MIN_VALUE;
    private long lastHardwareFootswitchStompNanos = Long.MIN_VALUE;
    private volatile int lastKnownSceneForProbe = -1;
    private volatile int lastKnownPresetForProbe = -1;
    private final java.util.concurrent.atomic.AtomicInteger telemetryCycleCounter = new java.util.concurrent.atomic.AtomicInteger(0);
    private int seenAmpChannelsPresetNumber = -1;
    private final Map<Integer, Integer> seenAmp1ChannelByScene = new LinkedHashMap<>();

    private volatile Fm9PlanProposal pendingProposal;
    /** Frozen stream/reasoning trace for the currently staged LLM plan (null when none or cleared). */
    private Fm9StreamViewState stagedPlanTrace;
    /** Why the staged plan no longer matches the live rig ({@code ""} while it does). */
    private String pendingStaleReason = "";
    private StreamAccumulator activeStream;
    private volatile Future<?> activeLlmFuture;
    private Fm9StreamViewState streamViewState = Fm9StreamViewState.idle();
    private long lastAppliedBundleSequence = -1L;
    private int busyDepth = 0;
    private String lastSuggestedBuildPrompt = "";
    private GridCoord selectedCoord;
    private boolean includeTrackContext = true;
    private boolean wholeRigMode = false;
    private boolean headphonesMode = false;
    private boolean lastConnected = false;
    private volatile boolean busy = false;
    private String busyMessage = "";
    private boolean pollingStarted = false;
    private volatile boolean closed = false;
    private Fm9FxPerformanceBank activeBank;
    private String activeFxProfileId = Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC;
    private boolean auditionSwapMode = true;
    private final Set<Integer> auditionInstalledEffectIds = new LinkedHashSet<>();
    private final Set<Integer> auditionVolpanBridgeEffectIds = new LinkedHashSet<>();
    private int lastAuditionedEffectId = -1;
    private final AtomicInteger rigRefreshDepth = new AtomicInteger(0);
    private final Map<String, ScheduledFuture<?>> pendingMacroWrites = new LinkedHashMap<>();
    private final Map<GridCoord, ParkedBlockSlot> parkedBlocks = new LinkedHashMap<>();
    private int parkedBlocksPresetNumber = -1;
    /** S10: {@code presetNumber:effectId:channelIndex -> ChannelLease}. */
    private final Map<String, ChannelLease> activeChannelProfileLease = new LinkedHashMap<>();

    public Fm9WorkbenchController(
            Fm9ToneService bridge,
            Fm9TempoSyncConductor tempoSync,
            Supplier<String> trackContextSupplier,
            Consumer<Boolean> onPersistSyncBpm,
            StudioEventBus bus
    ) {
        this(bridge, tempoSync, null, null, trackContextSupplier, onPersistSyncBpm, null, bus);
    }

    public Fm9WorkbenchController(
            Fm9ToneService bridge,
            Fm9TempoSyncConductor tempoSync,
            Fm9MusicalSyncConductor musicalSync,
            Fm9FxProfileStore fxProfileStore,
            Supplier<String> trackContextSupplier,
            Consumer<Boolean> onPersistSyncBpm,
            Consumer<Fm9MusicalSyncConfig> onPersistMusicalSync,
            StudioEventBus bus
    ) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.tempoSync = Objects.requireNonNull(tempoSync, "tempoSync");
        this.ownsMusicalSync = musicalSync == null;
        this.musicalSync = musicalSync != null
                ? musicalSync
                : new Fm9MusicalSyncConductor(
                        bridge, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(false), 0L);
        this.fxProfileStore = fxProfileStore != null ? fxProfileStore : Fm9FxProfileStore.defaultStore();
        this.activeBank = this.fxProfileStore.loadActiveBank();
        this.trackContextSupplier = trackContextSupplier != null ? trackContextSupplier : () -> "";
        this.onPersistSyncBpm = onPersistSyncBpm;
        this.onPersistMusicalSync = onPersistMusicalSync;
        this.bus = bus;

        this.musicalSync.setPausedSupplier(
                () -> this.busy || this.pendingProposal != null || this.rigRefreshDepth.get() > 0);
        this.parameterArbitrator = new Fm9ParameterArbitrator(bridge);
        this.parameterArbitrator.setPausedSupplier(
                () -> this.busy || this.pendingProposal != null || this.rigRefreshDepth.get() > 0);
        this.parameterArbitrator.setMusicalSyncOwnedPredicate(this.musicalSync::isBlockPidOwned);
        this.footswitchRemote = new Fm9FootswitchRemote(
                resolveSceneRemoteFile(this.fxProfileStore),
                false
        );
        this.hardwareSceneListeners.add(this.footswitchRemote);
        this.performanceAutomation = new Fm9PerformanceAutomationCoordinator(
                this.parameterArbitrator,
                this.footswitchRemote,
                this.bridge.catalog(),
                this.bus,
                sc -> setSceneFromAutomationAsync(sc, "Sync Energy"),
                this::footswitchManualHoldRemainingSec,
                this::setSceneProbeEnabled
        );

        StringBuilder welcome = new StringBuilder(
                "FM9 Tone & 6×14 Grid Workbench (Pure-Java FW 13.00 USB-MIDI)\n"
                        + "• Subtype-aware continuous + enum + type + parallel layout synthesis across all 38 blocks.\n"
                        + "• Sync BPM & Sync Key keep FM9 delays, harmonies, resonators & drone pads locked live.\n"
                        + "• LLM plans never touch the FM9 until you click ✓ Confirm & Send (⌘Enter)."
        );
        if (!bridge.isLlmAvailable()) {
            welcome.append("\n\n⚙ AI Planner not configured: open Studio -> AI Provider, API Key & Model... (⌘,) "
                    + "to enable Ask & Plan Tone. Live 6×14 grid reads, direct clicks, Scene 1–8, Undo/A/B, "
                    + "Sync BPM, Sync Key, and Zero-LLM Sync FX Profiles work immediately.");
        }
        transcriptEntries.add(welcome.toString());
    }

    public Fm9ToneService service() {
        return bridge;
    }

    public Fm9TempoSyncConductor tempoSync() {
        return tempoSync;
    }

    public Fm9MusicalSyncConductor musicalSync() {
        return musicalSync;
    }

    public Fm9ParameterArbitrator parameterArbitrator() {
        return parameterArbitrator;
    }

    public Fm9FootswitchRemote footswitchRemote() {
        return footswitchRemote;
    }

    public Fm9PerformanceAutomationCoordinator performanceAutomation() {
        return performanceAutomation;
    }

    /** Configures initial persisted Performance Automation settings &amp; persistence callback. */
    public void configurePerformanceAutomation(
            Fm9PerformanceAutomationConfig initialConfig,
            Consumer<Fm9PerformanceAutomationConfig> onPersist
    ) {
        performanceAutomation.configureInitial(initialConfig, onPersist);
        notifyListeners();
    }

    public void setFootswitchRemoteActions(Fm9FootswitchRemote.Actions actions) {
        footswitchRemote.setActions(actions);
    }

    private static java.nio.file.Path resolveSceneRemoteFile(Fm9FxProfileStore store) {
        if (store != null && store.profilesDir() != null && store.profilesDir().getParent() != null) {
            return store.profilesDir().getParent().resolve(Fm9SceneRemoteConfig.DEFAULT_FILE_NAME);
        }
        return Fm9SceneRemoteConfig.defaultFile();
    }

    public Fm9FxProfileStore fxProfileStore() {
        return fxProfileStore;
    }

    public Fm9FxPerformanceBank activeBank() {
        return activeBank;
    }

    /** Switches the 4-slot Tab 1 Performance Strip bank (reloading any saved per-bank custom pins). */
    public void setActiveBank(Fm9FxPerformanceBank bank) {
        if (bank == null || bank.slots().isEmpty()) {
            return;
        }
        boolean isUnmodifiedBuiltin = Fm9BuiltinFxProfiles.builtinBanks().stream()
                .anyMatch(b -> b.equals(bank));
        Fm9FxPerformanceBank effective = isUnmodifiedBuiltin
                ? fxProfileStore.loadBankOrDefault(bank)
                : bank;
        saveAndActivateBank(effective);
    }

    /** Switches the Tab 1 Performance Strip bank by built-in bank ID (no-op if blank or unknown). */
    public boolean setActiveBankById(String bankId) {
        if (bankId == null || bankId.isBlank()) {
            return false;
        }
        String want = bankId.strip();
        Optional<Fm9FxPerformanceBank> found = Fm9BuiltinFxProfiles.builtinBanks().stream()
                .filter(b -> b.id().equalsIgnoreCase(want))
                .findFirst();
        if (found.isEmpty()) {
            return false;
        }
        setActiveBank(found.get());
        return true;
    }

    private void saveAndActivateBank(Fm9FxPerformanceBank bank) {
        this.activeBank = bank;
        try {
            fxProfileStore.saveActiveBank(bank);
        } catch (IOException ignored) {
        }
        notifyListeners();
    }

    /** Deletes a user-created FX profile and resets any active-bank slot pinned to it back to default. */
    public boolean deleteUserProfile(String profileId) throws IOException {
        if (profileId == null || profileId.isBlank()) {
            return false;
        }
        boolean deleted = fxProfileStore.deleteUser(profileId);
        if (!deleted) {
            return false;
        }
        if (profileId.equals(this.activeFxProfileId)) {
            List<Fm9FxProfile> remaining = fxProfileStore.listAll();
            this.activeFxProfileId = remaining.isEmpty() ? "" : remaining.get(0).id();
        }
        if (this.activeBank != null
                && this.activeBank.slots().stream().anyMatch(s -> profileId.equals(s.profileId()))) {
            Fm9FxPerformanceBank base = Fm9BuiltinFxProfiles.builtinBanks().stream()
                    .filter(b -> b.id().equals(this.activeBank.id()))
                    .findFirst()
                    .orElse(Fm9BuiltinFxProfiles.defaultBank());
            List<BankSlotBinding> repaired = new ArrayList<>(this.activeBank.slots().size());
            for (int i = 0; i < this.activeBank.slots().size(); i++) {
                BankSlotBinding curSlot = this.activeBank.slots().get(i);
                if (profileId.equals(curSlot.profileId())) {
                    repaired.add(i < base.slots().size()
                            ? base.slots().get(i)
                            : Fm9BuiltinFxProfiles.defaultBank().slots().get(Math.min(i, 3)));
                } else {
                    repaired.add(curSlot);
                }
            }
            saveAndActivateBank(new Fm9FxPerformanceBank(
                    Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                    this.activeBank.id(),
                    this.activeBank.name(),
                    repaired));
        } else {
            notifyListeners();
        }
        return true;
    }

    /** Pins {@code profile} into Tab 1 Performance Strip slot {@code 0..3} and persists the updated bank. */
    public void pinProfileToBankSlot(int slotIndex0To3, Fm9FxProfile profile, String shortLabel) {
        if (profile == null) {
            return;
        }
        int idx = Math.clamp(slotIndex0To3, 0, 3);
        String label = (shortLabel == null || shortLabel.isBlank())
                ? defaultShortLabelForProfile(profile)
                : shortLabel.strip();
        Fm9FxPerformanceBank cur = this.activeBank != null ? this.activeBank : Fm9BuiltinFxProfiles.defaultBank();
        List<BankSlotBinding> nextSlots = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            if (i == idx) {
                nextSlots.add(new BankSlotBinding(i, label, profile.id(), profile.preferredBankSlot()));
            } else if (i < cur.slots().size()) {
                nextSlots.add(cur.slots().get(i));
            } else {
                nextSlots.add(Fm9BuiltinFxProfiles.defaultBank().slots().get(i));
            }
        }
        Fm9FxPerformanceBank updated = new Fm9FxPerformanceBank(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                cur.id(),
                cur.name(),
                nextSlots
        );
        saveAndActivateBank(updated);
        appendTranscriptOnEdt("✓ Pinned \"" + profile.name() + "\" to Tab 1 Slot " + (idx + 1)
                + " (" + (idx + 1) + ":" + label + ").");
    }

    /** Generates a compact 4–5 char label for the 30 px Tab 1 Performance Strip buttons. */
    public static String defaultShortLabelForProfile(Fm9FxProfile profile) {
        if (profile == null) {
            return "FX";
        }
        return switch (profile.id()) {
            case Fm9BuiltinFxProfiles.ID_TWIN_DIATONIC -> "Harm";
            case Fm9BuiltinFxProfiles.ID_THREE_PART_HARMONY -> "3Pt";
            case Fm9BuiltinFxProfiles.ID_HARP_SHIMMER -> "Shim";
            case Fm9BuiltinFxProfiles.ID_SPACE_ARP -> "Arp";
            case Fm9BuiltinFxProfiles.ID_QUAD_CHOIR -> "Choir";
            case Fm9BuiltinFxProfiles.ID_RESONATOR_HALO -> "Reso";
            case Fm9BuiltinFxProfiles.ID_RESONATOR_ACOUSTIC -> "AcRes";
            case Fm9BuiltinFxProfiles.ID_RESONATOR_RICH_MANUAL -> "JzRes";
            case Fm9BuiltinFxProfiles.ID_FILTER_COMB_MINI -> "Comb1";
            case Fm9BuiltinFxProfiles.ID_RINGMOD_HARMONIC -> "RingK";
            case Fm9BuiltinFxProfiles.ID_RINGMOD_SSB_BELLS -> "SSBK";
            case Fm9BuiltinFxProfiles.ID_PEQ_CHORD_SCULPTOR -> "PeqK";
            case Fm9BuiltinFxProfiles.ID_SYNTH_DRONE -> "Drone";
            case Fm9BuiltinFxProfiles.ID_SYNTH_CHORD_PAD -> "Pad";
            case Fm9BuiltinFxProfiles.ID_SYNTH_LEAD_TRACKER -> "SynLd";
            case Fm9BuiltinFxProfiles.ID_MICROPITCH_LEAD -> "Wide";
            case Fm9BuiltinFxProfiles.ID_OCTAVE_VIOLIN_LEAD -> "Octv";
            case Fm9BuiltinFxProfiles.ID_DUCKING_LEAD_DELAY -> "Duck";
            case Fm9BuiltinFxProfiles.ID_TAPE_LEAD_DELAY -> "Tape";
            case Fm9BuiltinFxProfiles.ID_SOLO_MID_BOOST -> "Boost";
            case Fm9BuiltinFxProfiles.ID_SINGING_SUSTAINER -> "Sust";
            case Fm9BuiltinFxProfiles.ID_HARMONIC_TREM -> "Trem";
            case Fm9BuiltinFxProfiles.ID_AUTO_PANNER -> "Pan";
            case Fm9BuiltinFxProfiles.ID_FUNK_SNAP_COMP -> "Snap";
            case Fm9BuiltinFxProfiles.ID_SCRIPT90_VIBE -> "Vibe";
            case Fm9BuiltinFxProfiles.ID_DUB_PINGPONG -> "Ping";
            case Fm9BuiltinFxProfiles.ID_CE2_TRIAD_SPARKLE -> "CE2";
            case Fm9BuiltinFxProfiles.ID_MT_HOLDSWORTH_LEAD -> "Holds";
            case Fm9BuiltinFxProfiles.ID_MT_AUTO_SWELL -> "Swell";
            case Fm9BuiltinFxProfiles.ID_MT_DIFFUSED_TAPE -> "Cloud";
            case Fm9BuiltinFxProfiles.ID_MT_CIRCULAR_GROOVE -> "Circ";
            case Fm9BuiltinFxProfiles.ID_MT_TC1210_WIDE -> "1210";
            case Fm9BuiltinFxProfiles.ID_MT_CHORD_COMB -> "CombK";
            case Fm9BuiltinFxProfiles.ID_MT_CHORD_BANDS -> "BandK";
            case Fm9BuiltinFxProfiles.ID_MT_INKEY_BELLS -> "Bells";
            case Fm9BuiltinFxProfiles.ID_HP_STEREOIZER -> "Width";
            case Fm9BuiltinFxProfiles.ID_HP_CAB_MACRO -> "CabHP";
            default -> {
                String clean = profile.name().replaceAll("[^A-Za-z0-9]", "");
                if (clean.isEmpty()) {
                    yield profile.targetFamily().length() <= 5
                            ? profile.targetFamily()
                            : profile.targetFamily().substring(0, 5);
                }
                yield clean.length() <= 5 ? clean : clean.substring(0, 5);
            }
        };
    }

    /** True when clicking a new profile in Tab 5 automatically swaps out the previous auditioned block. */
    public boolean isAuditionSwapMode() {
        return auditionSwapMode;
    }

    public void setAuditionSwapMode(boolean enabled) {
        if (this.auditionSwapMode != enabled) {
            this.auditionSwapMode = enabled;
            notifyListeners();
        }
    }

    /** Toggles bypass on the currently selected FX profile's hardware block if present on the grid. */
    public void toggleActiveProfileBypassAsync() {
        fxProfileStore.findById(activeFxProfileId)
                .flatMap(p -> Fm9FxProfileRouter.findLiveBlock(fullSnapshot, p.targetFamily(), p.preferredInstance()))
                .ifPresent(b -> toggleBypassAsync(b.family(), b.instance(), !b.bypassed()));
    }

    public String activeFxProfileId() {
        return activeFxProfileId;
    }

    public void setActiveFxProfileId(String profileId) {
        if (profileId != null && !profileId.isBlank() && !profileId.equals(this.activeFxProfileId)) {
            this.activeFxProfileId = profileId;
            notifyListeners();
        }
    }

    public void setSyncKeyEnabled(boolean enabled) {
        setMusicalSyncConfig(musicalSync.config().withEnabled(enabled));
    }

    public void setMusicalSyncConfig(Fm9MusicalSyncConfig next) {
        if (next == null) {
            return;
        }
        musicalSync.setConfig(next);
        if (onPersistMusicalSync != null) {
            onPersistMusicalSync.accept(next);
        }
        notifyListeners();
    }

    public TierMatch resolveProfileTier(Fm9FxProfile profile) {
        return Fm9FxProfileRouter.resolveTier(profile, fullSnapshot, catalog());
    }

    public BankPreview previewPerformanceBank(BankTier tier) {
        return Fm9PerformanceBankBuilder.preview(tier, fullSnapshot, catalog());
    }

    /** True when the Performance Bank slot's target block + channel is currently live and engaged on the grid. */
    public boolean isBankSlotActive(int slotIndex) {
        if (fullSnapshot == null || !fullSnapshot.connected() || activeBank == null) {
            return false;
        }
        if (slotIndex < 0 || slotIndex >= activeBank.slots().size()) {
            return false;
        }
        BankSlotBinding slot = activeBank.slots().get(slotIndex);
        Optional<Fm9FxProfile> profOpt = fxProfileStore.findById(slot.profileId());
        if (profOpt.isEmpty()) {
            return false;
        }
        Fm9FxProfile prof = profOpt.get();
        Optional<RigBlockSnapshot> blkOpt = Fm9FxProfileRouter.findLiveBlock(
                fullSnapshot, prof.targetFamily(), prof.preferredInstance());
        if (blkOpt.isEmpty() || blkOpt.get().bypassed()) {
            return false;
        }
        RigBlockSnapshot blk = blkOpt.get();
        // S10: honor active channel profile lease first so macro tweaks & live Arbitrator sweeps never flicker Tab 1
        ChannelLease lease = activeChannelProfileLease.get(
                leaseKey(fullSnapshot.presetNumber(), blk.effectId(), blk.channelIndex()));
        if (lease != null) {
            return prof.id().equals(lease.profileId());
        }
        TierMatch tm = Fm9FxProfileRouter.resolveTier(prof, fullSnapshot, catalog());
        return tm.tier() == Fm9FxProfileRouter.SwitchTier.TIER_0_INSTANT
                && blk.channelLetter().equals(tm.matchedChannel());
    }

    /**
     * Activates a zero-LLM FX profile via Three-Tier Instant Switching (Tier 0 → Tier 1 → Tier 2),
     * preserving existing Undo across sequential auditions (or stages in Diff Overlay when {@code stageOnly = true}).
     */
    public void activateFxProfileAsync(Fm9FxProfile profile, boolean stageOnly) {
        activateFxProfileInternal(profile, List.of(), stageOnly, "");
    }

    /**
     * Mid-jam 1-click bank slot toggle (Tab 1 30 px strip): clicking an already-active engaged slot
     * bypasses it cleanly; clicking any other slot switches at Tier 0/1/2 with spillover bypass order.
     */
    public void toggleBankSlotAsync(int slotIndex) {
        if (busy || closed || pendingProposal != null || !rigState.connected() || activeBank == null) {
            return;
        }
        if (slotIndex < 0 || slotIndex >= activeBank.slots().size()) {
            return;
        }
        BankSlotBinding slot = activeBank.slots().get(slotIndex);
        Optional<Fm9FxProfile> profOpt = fxProfileStore.findById(slot.profileId());
        if (profOpt.isEmpty()) {
            return;
        }
        Fm9FxProfile prof = profOpt.get();
        if (isBankSlotActive(slotIndex)) {
            toggleBypassAsync(prof.targetFamily(), prof.preferredInstance(), true);
            return;
        }
        List<BlockRef> bankRefs = collectBankBlockRefs();
        activateFxProfileInternal(prof, bankRefs, false, slot.preferredChannel());
    }

    private record AuditionActivationOutcome(
            ActivationResult activation,
            boolean removedPrevInstalled,
            int removedPrevEffectId,
            boolean targetOnGridNow,
            int createdBridgeEffectId,
            int reusedBridgeEffectId
    ) {
    }

    private void activateFxProfileInternal(
            Fm9FxProfile profile,
            List<BlockRef> bankBlocksToBypassAfterEngage,
            boolean stageOnly,
            String preferredChannel
    ) {
        if (profile == null || busy || closed || !rigState.connected()) {
            return;
        }
        if (pendingProposal != null && !stageOnly) {
            appendTranscriptOnEdt("⚠ " + profile.name() + " skipped: " + manualEditBlockedReason());
            return;
        }
        this.activeFxProfileId = profile.id();
        FullRigSnapshot snapAtClick = this.fullSnapshot;
        Fm9GridModel gridAtClick = this.liveGrid;
        var keyMode = musicalSync.activeKeyMode();
        var chord = musicalSync.activeChord();
        var cfg = musicalSync.config();

        int targetEid = catalog().block(profile.targetFamily())
                .map(b -> b.effectIdForInstance(profile.preferredInstance()).orElse(-1))
                .orElse(-1);
        boolean swapEligible = this.auditionSwapMode
                && !stageOnly
                && bankBlocksToBypassAfterEngage.isEmpty()
                && profile.placement() != Fm9FxProfile.PlacementStrategy.IN_PLACE_ONLY;
        int prevAuditionEid = (swapEligible && this.lastAuditionedEffectId > 0
                && this.lastAuditionedEffectId != targetEid)
                ? this.lastAuditionedEffectId
                : -1;
        boolean prevWasInstalledByAudition = prevAuditionEid > 0
                && this.auditionInstalledEffectIds.contains(prevAuditionEid);
        boolean targetAlreadyOnGrid = targetEid > 0 && snapAtClick != null && snapAtClick.connected()
                && snapAtClick.blocks().stream().anyMatch(b -> b.effectId() == targetEid);

        RigBlockSnapshot prevBlkAtClick = (prevAuditionEid > 0 && snapAtClick != null && snapAtClick.connected())
                ? snapAtClick.blocks().stream().filter(b -> b.effectId() == prevAuditionEid).findFirst().orElse(null)
                : null;
        boolean prevIsSerial = prevBlkAtClick != null
                && !Fm9FxProfileRouter.isBlockOnParallelLane(prevBlkAtClick, gridAtClick);
        boolean targetWantsSerial = !targetAlreadyOnGrid
                && !profile.isParallelPlacement()
                && profile.placement() != Fm9FxProfile.PlacementStrategy.IN_PLACE_ONLY;
        // Serial audition -> serial audition replaces the previous block directly in-place (zero shunts / zero VOLPANs!)
        boolean atomicSerialReplace = prevWasInstalledByAudition && prevIsSerial && targetWantsSerial;
        int reusableBridgeEid = (!atomicSerialReplace && targetWantsSerial && snapAtClick != null && snapAtClick.connected())
                ? this.auditionVolpanBridgeEffectIds.stream()
                        .filter(beid -> snapAtClick.blocks().stream().anyMatch(b -> b.effectId() == beid))
                        .findFirst()
                        .orElse(-1)
                : -1;

        String busyLabel = stageOnly
                ? ("Staging " + profile.name() + "…")
                : ("Switching → " + profile.name() + "…");

        runTask(worker, busyLabel, !stageOnly, "FX Profile " + profile.name(),
                () -> {
                    FullRigSnapshot workingSnap = snapAtClick;
                    Fm9DeviceClient client = bridge.directRigApi()
                            .filter(Fm9DeviceClient.class::isInstance)
                            .map(Fm9DeviceClient.class::cast)
                            .orElse(null);

                    if (atomicSerialReplace) {
                        ActivationResult res = Fm9FxProfileRouter.activateProfile(
                                profile, bridge, workingSnap, catalog(),
                                keyMode, chord, cfg, bankBlocksToBypassAfterEngage, stageOnly, true,
                                prevAuditionEid, preferredChannel);
                        FullRigSnapshot postSnap = bridge.fetchFullSnapshot().orElse(workingSnap);
                        boolean targetNowOnGrid = targetEid > 0 && postSnap != null && postSnap.connected()
                                && postSnap.blocks().stream().anyMatch(b -> b.effectId() == targetEid);
                        boolean prevRemovedNow = prevAuditionEid > 0 && postSnap != null && postSnap.connected()
                                && postSnap.blocks().stream().noneMatch(b -> b.effectId() == prevAuditionEid);
                        return new AuditionActivationOutcome(res, prevRemovedNow, prevAuditionEid,
                                targetNowOnGrid, 0, 0);
                    }

                    boolean removedPrev = false;
                    int createdBridgeEid = 0;
                    Optional<RawEditBufferSnapshot> preSwapRollback = Optional.empty();
                    boolean cleanedPrev = false;
                    if (prevAuditionEid > 0 && client != null) {
                        preSwapRollback = client.snapshotForLocalRollback(
                                "Before FX swap: " + profile.name(), workingSnap);
                        client.armPreApplyUndoIfUnarmed("Before FX profile: " + profile.name(), workingSnap);
                        Fm9FxProfileRouter.CleanupResult cr = Fm9FxProfileRouter.cleanupAuditionBlockDetailed(
                                client, catalog(), workingSnap, prevAuditionEid, prevWasInstalledByAudition);
                        cleanedPrev = cr.ok();
                        if (cleanedPrev) {
                            removedPrev = prevWasInstalledByAudition;
                            createdBridgeEid = cr.bridgeEffectId();
                            workingSnap = bridge.fetchFullSnapshot().orElse(workingSnap);
                        }
                    }

                    ActivationResult res = Fm9FxProfileRouter.activateProfile(
                            profile, bridge, workingSnap, catalog(),
                            keyMode, chord, cfg, bankBlocksToBypassAfterEngage, stageOnly, true,
                            reusableBridgeEid, preferredChannel);

                    if (stageOnly) {
                        return new AuditionActivationOutcome(res, false, prevAuditionEid, targetAlreadyOnGrid, 0, 0);
                    }

                    FullRigSnapshot postSnap = bridge.fetchFullSnapshot().orElse(workingSnap);
                    boolean targetNowOnGrid = targetEid > 0 && postSnap != null && postSnap.connected()
                            && postSnap.blocks().stream().anyMatch(b -> b.effectId() == targetEid);

                    // S3 guard: if cleanup removed the previous audition block and the new profile was refused
                    // (CPU/grid space) without landing on the grid, restore the pre-swap block cleanly!
                    if (!res.ok() && !targetNowOnGrid && cleanedPrev && preSwapRollback.isPresent() && client != null) {
                        if (client.restoreSnapshot(preSwapRollback.get())) {
                            removedPrev = false;
                            createdBridgeEid = 0;
                        }
                    }

                    int reusedDone = (reusableBridgeEid > 0 && postSnap != null && postSnap.connected()
                            && postSnap.blocks().stream().noneMatch(b -> b.effectId() == reusableBridgeEid))
                            ? reusableBridgeEid
                            : 0;
                    return new AuditionActivationOutcome(res, removedPrev, prevAuditionEid,
                            targetNowOnGrid, createdBridgeEid, reusedDone);
                },
                (outcome, bundle) -> {
                    if (outcome.removedPrevInstalled()) {
                        this.auditionInstalledEffectIds.remove(outcome.removedPrevEffectId());
                    }
                    if (outcome.createdBridgeEffectId() > 0) {
                        this.auditionVolpanBridgeEffectIds.add(outcome.createdBridgeEffectId());
                    }
                    if (outcome.reusedBridgeEffectId() > 0) {
                        this.auditionVolpanBridgeEffectIds.remove(outcome.reusedBridgeEffectId());
                    }
                    ActivationResult res = outcome.activation();
                    if (!stageOnly
                            && profile.placement() != Fm9FxProfile.PlacementStrategy.IN_PLACE_ONLY
                            && targetEid > 0) {
                        // S3: track newly installed block whenever topology landed, even if 1 param failed readback!
                        if (!targetAlreadyOnGrid && outcome.targetOnGridNow()) {
                            this.auditionInstalledEffectIds.add(targetEid);
                        }
                        if (res.ok() || (!targetAlreadyOnGrid && outcome.targetOnGridNow())) {
                            this.lastAuditionedEffectId = targetEid;
                        }
                    }
                    if (!stageOnly && res.ok() && bundle != null
                            && bundle.fullSnapshot() != null && bundle.fullSnapshot().connected()) {
                        stampActiveProfileLeaseOnEdt(profile, bundle.fullSnapshot());
                        parameterArbitrator.invalidateBaselines();
                    }
                    if (stageOnly && res.stagedProposal() != null && res.stagedProposal().ok()) {
                        this.pendingProposal = res.stagedProposal();
                        this.stagedPlanTrace = null;
                        this.pendingStaleReason = "";
                        appendTranscriptOnEdt("Staged FX Profile \"" + profile.name()
                                + "\" — review Diff Overlay and click ✓ Confirm & Send (⌘Enter).");
                    } else {
                        StringBuilder sb = new StringBuilder(res.summary());
                        for (String d : res.details()) {
                            sb.append("\n  ").append(d);
                        }
                        appendTranscriptOnEdt(sb.toString());
                    }
                });
    }

    /** Stages a Lite (+11% CPU) or Full (+16.5% CPU) Sync FX Performance Bank onto the active preset. */
    public void loadSyncPerformanceBankAsync(BankTier tier, boolean stageOnly) {
        if (tier == null || busy || closed || !rigState.connected()) {
            return;
        }
        if (pendingProposal != null && !stageOnly) {
            appendTranscriptOnEdt("⚠ Load Sync Bank skipped: " + manualEditBlockedReason());
            return;
        }
        FullRigSnapshot snapAtClick = this.fullSnapshot;
        var keyMode = musicalSync.activeKeyMode();
        var chord = musicalSync.activeChord();
        var cfg = musicalSync.config();

        runTask(worker, "Staging " + (tier == BankTier.FULL ? "Full" : "Lite") + " Sync FX Bank…",
                !stageOnly, "Load Sync FX Bank",
                () -> Fm9PerformanceBankBuilder.loadBank(
                        tier, bridge, snapAtClick, catalog(), keyMode, chord, cfg, stageOnly),
                (res, bundle) -> {
                    if (stageOnly && res.stagedProposal() != null && res.stagedProposal().ok()) {
                        this.pendingProposal = res.stagedProposal();
                        this.stagedPlanTrace = null;
                        this.pendingStaleReason = "";
                        appendTranscriptOnEdt(res.summary() + " Click ✓ Confirm & Send (⌘Enter) to apply.");
                    } else {
                        if (res.ok()) {
                            this.auditionInstalledEffectIds.clear();
                            this.auditionVolpanBridgeEffectIds.clear();
                            this.lastAuditionedEffectId = -1;
                            if (bundle != null && bundle.fullSnapshot() != null && bundle.fullSnapshot().connected()) {
                                stampBankChannelLeasesOnEdt(tier, bundle.fullSnapshot());
                            }
                            parameterArbitrator.invalidateBaselines();
                        }
                        StringBuilder sb = new StringBuilder(res.summary());
                        for (String d : res.details()) {
                            sb.append("\n  ").append(d);
                        }
                        appendTranscriptOnEdt(sb.toString());
                    }
                });
    }

    /** Zero-LLM "+ Save Live Block": captures the selected hardware block as a reusable {@code .fx.json} profile. */
    public Optional<Fm9FxProfile> captureSelectedBlockAsProfile(String customName, String notes) {
        Optional<RigBlockSnapshot> selOpt = selectedLiveBlock();
        if (selOpt.isEmpty()) {
            appendTranscriptOnEdt("⚠ Select a live block on the 6×14 grid before saving a block profile.");
            return Optional.empty();
        }
        Fm9FxProfile captured = Fm9FxProfileCapture.captureFromLiveBlock(
                selOpt.get(), liveGrid, catalog(), customName, notes);
        try {
            Fm9FxProfile saved = fxProfileStore.saveUserUnique(captured);
            this.activeFxProfileId = saved.id();
            appendTranscriptOnEdt("✓ Saved live block profile \"" + saved.name() + "\" ("
                    + saved.targetFamily() + (saved.subtype().isBlank() ? "" : " · " + saved.subtype()) + ").");
            return Optional.of(saved);
        } catch (Exception e) {
            appendTranscriptOnEdt("⚠ Could not save FX profile: " + describe(e));
            return Optional.empty();
        }
    }

    /** Debounced (~80 ms) live macro knob write preserving Undo (Decision D6) for zero-LLM sculpting. */
    public void applyMacroEditDebounced(
            String family,
            int instance,
            MacroKnobSpec macro,
            Double numericValue,
            String enumOption
    ) {
        if (closed || busy || pendingProposal != null || !rigState.connected() || macro == null) {
            return;
        }
        String key = family + ":" + instance + ":" + macro.paramName();
        synchronized (pendingMacroWrites) {
            ScheduledFuture<?> prev = pendingMacroWrites.remove(key);
            if (prev != null) {
                prev.cancel(false);
            }
            try {
                ScheduledFuture<?> task = poller.schedule(() -> {
                    synchronized (pendingMacroWrites) {
                        pendingMacroWrites.remove(key);
                    }
                    worker.execute(() -> {
                        if (closed || pendingProposal != null) {
                            return;
                        }
                        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
                        if (apiOpt.isEmpty()) {
                            return;
                        }
                        Fm9RigApi api = apiOpt.get();
                        if (api instanceof Fm9DeviceClient client
                                && client.armPreApplyUndoIfUnarmed(
                                        "Before macro tweak: " + macro.label(), fullSnapshot).isEmpty()) {
                            return;
                        }
                        if (enumOption != null && !enumOption.isBlank()) {
                            api.setEnum(family, instance, macro.paramName(), enumOption);
                        } else if (numericValue != null && Double.isFinite(numericValue)) {
                            api.setParam(family, instance, macro.paramName(), numericValue);
                        }
                        parameterArbitrator.invalidateBaselines();
                        requestPoll();
                    });
                }, MACRO_DEBOUNCE_MILLIS, TimeUnit.MILLISECONDS);
                pendingMacroWrites.put(key, task);
            } catch (RejectedExecutionException ignored) {
            }
        }
    }

    private List<BlockRef> collectBankBlockRefs() {
        List<BlockRef> refs = new ArrayList<>();
        if (activeBank == null) {
            return refs;
        }
        for (BankSlotBinding slot : activeBank.slots()) {
            fxProfileStore.findById(slot.profileId()).ifPresent(p -> {
                BlockRef ref = new BlockRef(p.targetFamily(), p.preferredInstance());
                if (!refs.contains(ref)) {
                    refs.add(ref);
                }
            });
        }
        return refs;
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

    public void addStreamListener(StreamListener listener) {
        if (listener != null) {
            streamListeners.add(listener);
        }
    }

    public void removeStreamListener(StreamListener listener) {
        streamListeners.remove(listener);
    }

    public void addTelemetryListener(TelemetryListener listener) {
        if (listener != null) {
            telemetryListeners.add(listener);
        }
    }

    public void removeTelemetryListener(TelemetryListener listener) {
        telemetryListeners.remove(listener);
    }

    public void addHardwareSceneListener(HardwareSceneListener listener) {
        if (listener != null) {
            hardwareSceneListeners.add(listener);
        }
    }

    public void removeHardwareSceneListener(HardwareSceneListener listener) {
        hardwareSceneListeners.remove(listener);
    }

    /** Test hook for deterministic anti-echo &amp; 20 s footswitch takeover clock assertions. */
    public void setNanoClockForTest(LongSupplier clock) {
        this.nanoClock = clock != null ? clock : System::nanoTime;
    }

    public boolean isSceneProbeEnabled() {
        return sceneProbeEnabled;
    }

    /**
     * Enables or disables the {@code 180 ms} {@code 0x0C} scene heartbeat (Guardrail 3: only active
     * when Footswitch Scene Remote or Beat-1 Scene Switching is ON so USB MIDI stays quiet when idle).
     */
    public synchronized void setSceneProbeEnabled(boolean enabled) {
        if (closed) {
            return;
        }
        if (this.sceneProbeEnabled == enabled) {
            return;
        }
        this.sceneProbeEnabled = enabled;
        updateSceneProbeScheduleLocked();
    }

    private void updateSceneProbeScheduleLocked() {
        if (sceneProbeTask != null) {
            sceneProbeTask.cancel(false);
            sceneProbeTask = null;
        }
        if (!closed && pollingStarted && sceneProbeEnabled) {
            try {
                sceneProbeTask = poller.scheduleWithFixedDelay(
                        this::requestSceneProbe,
                        SCENE_PROBE_POLL_MILLIS,
                        SCENE_PROBE_POLL_MILLIS,
                        TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException ignored) {
            }
        }
    }

    /** Triggers one immediate fast {@code 0x0C + 0x0D} scene probe on the device worker (used by tests &amp; timer). */
    public void probeSceneOnceAsync() {
        requestSceneProbe();
    }

    private void requestSceneProbe() {
        if (closed || !lastConnected || busy || pendingProposal != null || rigRefreshDepth.get() > 0) {
            return;
        }
        if (!sceneProbeQueued.compareAndSet(false, true)) {
            return;
        }
        try {
            worker.execute(() -> {
                sceneProbeQueued.set(false);
                if (!closed) {
                    probeSceneOnWorker();
                }
            });
        } catch (RejectedExecutionException shuttingDown) {
            sceneProbeQueued.set(false);
        }
    }

    private void probeSceneOnWorker() {
        if (closed || !lastConnected || busy || pendingProposal != null || rigRefreshDepth.get() > 0) {
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        int expectedPreset = this.lastKnownPresetForProbe;
        int currentScene = this.lastKnownSceneForProbe;
        Optional<SceneProbeResult> resOpt = apiOpt.get().probeActiveSceneFast(expectedPreset);
        if (resOpt.isEmpty() || closed) {
            return;
        }
        SceneProbeResult res = resOpt.get();
        if (res.presetNumber() >= 0 && expectedPreset >= 0 && res.presetNumber() != expectedPreset) {
            // Hardware preset switched on FM9 floor unit: NEVER fire scene-remote actions, just refresh rig!
            this.lastKnownPresetForProbe = res.presetNumber();
            this.lastKnownSceneForProbe = res.scene1To8();
            requestPoll();
            return;
        }
        if (currentScene <= 0) {
            this.lastKnownSceneForProbe = res.scene1To8();
            return;
        }
        if (res.scene1To8() == currentScene) {
            return;
        }
        long now = nanoClock.getAsLong();
        if (isAppCommandedSceneEcho(res.scene1To8(), now)) {
            this.lastKnownSceneForProbe = res.scene1To8();
            return;
        }

        // Genuine hardware FM9 footswitch stomp on the same preset!
        int prevScene = currentScene;
        int newScene = res.scene1To8();
        int presetNum = res.presetNumber() >= 0 ? res.presetNumber() : expectedPreset;
        this.lastKnownSceneForProbe = newScene;
        synchronized (sceneSyncLock) {
            this.lastHardwareFootswitchStompNanos = now;
        }
        onEdt(() -> {
            if (closed) {
                return;
            }
            String newSceneName = resolveSceneNameOnEdt(newScene);
            Fm9RigState cur = this.rigState;
            if (cur != null && cur.connected()) {
                this.rigState = new Fm9RigState(
                        cur.sidecarReachable(), cur.connected(), cur.wirePresetNumber(), cur.presetLabel(),
                        cur.presetName(), newScene, newSceneName, cur.scenes(), cur.blocks(),
                        cur.values(), cur.gigMode(), cur.errorMessage());
            }
            HardwareSceneChangeEvent ev = new HardwareSceneChangeEvent(
                    presetNum, prevScene, newScene, newSceneName, now);
            for (HardwareSceneListener l : hardwareSceneListeners) {
                try {
                    l.onHardwareSceneChanged(ev);
                } catch (RuntimeException ignored) {
                }
            }
            notifyListeners();
        });
        // Sync full 6x14 per-scene channels, bypass states, and Arbitrator baselines right behind it
        requestPoll();
    }

    private String resolveSceneNameOnEdt(int scene1To8) {
        if (rigState != null && rigState.scenes() != null) {
            for (var sc : rigState.scenes()) {
                if (sc.number() == scene1To8 && !sc.name().isBlank()) {
                    return sc.name();
                }
            }
        }
        return "Scene " + scene1To8;
    }

    /** Stamps an app-initiated scene change ({@code 1..8}, or {@code <= 0} wildcard for Undo/A-B/Restore) for 1.5 s anti-echo. */
    public void stampAppCommandedScene(int scene1To8) {
        synchronized (sceneSyncLock) {
            this.lastAppCommandedScene = scene1To8;
            this.lastAppCommandedSceneNanos = nanoClock.getAsLong();
        }
    }

    private boolean isAppCommandedSceneEcho(int observedScene1To8, long nowNanos) {
        synchronized (sceneSyncLock) {
            if (lastAppCommandedSceneNanos == Long.MIN_VALUE) {
                return false;
            }
            long age = nowNanos - lastAppCommandedSceneNanos;
            if (age < 0L || age > APP_SCENE_ECHO_WINDOW_NANOS) {
                return false;
            }
            return lastAppCommandedScene <= 0 || lastAppCommandedScene == observedScene1To8;
        }
    }

    /** Remaining seconds of the 20 s hardware footswitch manual takeover hold on Beat-1 Scene Switching. */
    public double footswitchManualHoldRemainingSec() {
        long stomp;
        synchronized (sceneSyncLock) {
            stomp = lastHardwareFootswitchStompNanos;
        }
        if (stomp == Long.MIN_VALUE) {
            return 0.0;
        }
        double elapsedSec = (nanoClock.getAsLong() - stomp) / 1_000_000_000.0;
        if (elapsedSec < 0.0 || elapsedSec >= FOOTSWITCH_TAKEOVER_HOLD_SEC) {
            return 0.0;
        }
        return FOOTSWITCH_TAKEOVER_HOLD_SEC - elapsedSec;
    }

    /** Clears the 20 s hardware footswitch hold early (e.g., clicking [Resume] in Tab 5). */
    public void clearFootswitchManualHold() {
        synchronized (sceneSyncLock) {
            lastHardwareFootswitchStompNanos = Long.MIN_VALUE;
        }
        onEdt(this::notifyListeners);
    }

    /** True when exact live hardware CPU % ({@code 0x01 0x37}) is available from the FM9. */
    public boolean isHardwareCpuLive() {
        return liveHardwareCpuPct >= 0.0 && liveHardwareCpuPct <= 100.0;
    }

    /** Exact hardware CPU % when connected &amp; supported, otherwise catalog estimate. */
    public double displayedLiveCpuPct() {
        return isHardwareCpuLive() ? liveHardwareCpuPct : liveEstimatedCpuPct;
    }

    public Fm9GainAuditReport gainAuditReport() {
        return gainAuditReport;
    }

    public Fm9LiveTelemetry liveTelemetry() {
        return liveTelemetry;
    }

    public boolean isLiveTelemetryEnabled() {
        return liveTelemetryEnabled;
    }

    /**
     * Enables or disables opt-in ~12 Hz passive live hardware metering ({@code 0x01 0x10} +
     * {@code 0x01 0x37}) on the single-threaded device worker. Automatically pauses during busy
     * operations or staged review and stops cleanly on disable/close.
     */
    public synchronized void setLiveTelemetryEnabled(boolean enabled) {
        if (closed) {
            return;
        }
        if (this.liveTelemetryEnabled == enabled) {
            return;
        }
        this.liveTelemetryEnabled = enabled;
        if (telemetryTask != null) {
            telemetryTask.cancel(false);
            telemetryTask = null;
        }
        if (enabled) {
            telemetryCycleCounter.set(0);
            try {
                telemetryTask = poller.scheduleWithFixedDelay(
                        this::requestTelemetrySample, 40L, TELEMETRY_POLL_MILLIS, TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException shuttingDown) {
                this.liveTelemetryEnabled = false;
            }
        } else {
            this.liveTelemetry = Fm9LiveTelemetry.disconnected();
            onEdt(() -> notifyTelemetryListeners(this.liveTelemetry));
        }
        onEdt(this::notifyListeners);
    }

    /** Triggers one immediate live telemetry sample on the worker (used by tests &amp; UI). */
    public void sampleTelemetryOnceAsync() {
        if (closed || !rigState.connected()) {
            return;
        }
        if (!telemetryQueued.compareAndSet(false, true)) {
            return;
        }
        try {
            worker.execute(() -> {
                telemetryQueued.set(false);
                sampleTelemetryOnWorker();
            });
        } catch (RejectedExecutionException shuttingDown) {
            telemetryQueued.set(false);
        }
    }

    private void requestTelemetrySample() {
        if (closed || !liveTelemetryEnabled || busy || pendingProposal != null || !rigState.connected()) {
            return;
        }
        if (!telemetryQueued.compareAndSet(false, true)) {
            return;
        }
        try {
            worker.execute(() -> {
                telemetryQueued.set(false);
                if (!closed && liveTelemetryEnabled) {
                    sampleTelemetryOnWorker();
                }
            });
        } catch (RejectedExecutionException shuttingDown) {
            telemetryQueued.set(false);
        }
    }

    private void sampleTelemetryOnWorker() {
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        // Decimate slow CPU + AMP dynamics reads to every 4th tick (~3.5 Hz) so fast IN 1 + OUT 1 L/R
        // VU meters run at ~12 Hz (~63 ms round-trip on live FM9 FW 13.00 hardware).
        boolean includeAmp = (telemetryCycleCounter.getAndIncrement() % 4) == 0;
        Optional<Fm9LiveTelemetry> opt = apiOpt.get().readLiveTelemetry(true, includeAmp, false);
        if (opt.isEmpty() || closed) {
            return;
        }
        Fm9LiveTelemetry sample = opt.get();
        onEdt(() -> {
            if (closed) {
                return;
            }
            Fm9LiveTelemetry merged = sample;
            if (!includeAmp && this.liveTelemetry != null && this.liveTelemetry.connected()
                    && this.liveTelemetry.hasAmpMonitors()) {
                merged = new Fm9LiveTelemetry(
                        true,
                        sample.hasHardwareCpu() ? sample.hardwareCpuPct() : this.liveTelemetry.hardwareCpuPct(),
                        sample.in1Linear(),
                        sample.out1LeftLinear(),
                        sample.out1RightLinear(),
                        sample.out2LeftLinear(),
                        sample.out2RightLinear(),
                        this.liveTelemetry.ampVccMon(),
                        this.liveTelemetry.ampGainMon(),
                        this.liveTelemetry.ampInDynMon(),
                        this.liveTelemetry.ampPlateLinear(),
                        sample.timestampNanos());
            }
            this.liveTelemetry = merged;
            if (merged.hasHardwareCpu()) {
                this.liveHardwareCpuPct = merged.hardwareCpuPct();
            }
            notifyTelemetryListeners(merged);
        });
    }

    /**
     * True when another visited scene on the current preset shares the active {@code AMP 1}
     * channel (so Scene Leveling should prefer {@code OUTPUT 1 OUTPUT_SCENE<N>} over {@code AMP 1 Level}).
     */
    public boolean isActiveAmp1ChannelSharedWithAnotherScene() {
        if (fullSnapshot == null || !fullSnapshot.connected()) {
            return false;
        }
        int activeScene = fullSnapshot.activeScene();
        Integer curCh = seenAmp1ChannelByScene.get(activeScene);
        if (curCh == null) {
            return false;
        }
        for (Map.Entry<Integer, Integer> e : seenAmp1ChannelByScene.entrySet()) {
            if (e.getKey() != activeScene && e.getValue().equals(curCh)) {
                return true;
            }
        }
        return false;
    }

    /** Stages deterministic static gain-staging fixes through the standard Human-in-Command Review Card. */
    public void stageGainAuditFixes(List<Fm9GainFinding> findings) {
        if (busy || closed) {
            return;
        }
        Fm9PlanProposal prop = Fm9GainStagingAnalyzer.buildFixProposal(findings, fullSnapshot, catalog());
        if (!prop.ok()) {
            appendTranscriptOnEdt("⚠ Gain audit fix unavailable: " + prop.error());
            return;
        }
        this.pendingProposal = prop;
        this.stagedPlanTrace = null;
        this.pendingStaleReason = "";
        appendTranscriptOnEdt("Staged " + prop.actions().size()
                + " gain-staging fix(es) — review and click ✓ Confirm & Send (⌘Enter).");
    }

    /** Stages a Strum-to-Target leveling recommendation on the Human-in-Command Review Card. */
    public void stageLevelRecommendation(LevelRecommendation rec) {
        if (busy || closed || rec == null || !rec.ok() || rec.withinTolerance()) {
            return;
        }
        String raw = String.format(java.util.Locale.ROOT,
                "{\"kind\":\"set_param\",\"block\":\"%s\",\"instance\":%d,\"param\":\"%s\",\"value\":%.2f,\"reason\":\"%s\"}",
                rec.targetBlock(), rec.targetInstance(), rec.targetParam(), rec.proposedValueDb(),
                rec.explanation().replace("\"", "'"));
        RawActionItem item = new RawActionItem(
                "set_param", rec.targetBlock(), rec.targetInstance(), rec.targetParam(),
                rec.proposedValueDb(), "", "", null, "", null, null, "",
                "Auto-level Scene " + rigState.activeScene() + " to "
                        + String.format(java.util.Locale.ROOT, "%+.1f dB VU", rec.targetVuDb()),
                raw);
        Fm9GainFinding synthetic = new Fm9GainFinding(
                Fm9GainStagingAnalyzer.Severity.INFO, "AUTO_LEVEL", 0,
                rec.targetLabel(), rec.targetLabel(), rec.explanation(), List.of(item));
        stageGainAuditFixes(List.of(synthetic));
    }

    /** Applies a Strum-to-Target leveling trim directly with Undo auto-armed and 0x1F readback verified. */
    public void applyLevelRecommendationAsync(LevelRecommendation rec) {
        if (rec == null || !rec.ok() || rec.withinTolerance()) {
            return;
        }
        setParamAsync(rec.targetBlock(), rec.targetInstance(), rec.targetParam(), rec.proposedValueDb());
    }

    /** Applies a calibrated Input 1 noise-gate threshold with Undo auto-armed and 0x1F readback verified. */
    public void applyNoiseGateRecommendationAsync(GateRecommendation rec) {
        if (rec == null || !rec.ok()) {
            return;
        }
        setParamAsync("INPUT", 1, "INPUT_THRESH", rec.recommendedThresholdDb());
    }

    /** True while an LLM {@code Plan} or {@code Ask} turn is actively running. */
    public boolean isLlmStreaming() {
        return streamViewState.active();
    }

    /** Current live stream view snapshot (or {@link Fm9StreamViewState#idle()} when not streaming). */
    public Fm9StreamViewState streamViewState() {
        return streamViewState;
    }

    /** Completed reasoning/repair trace belonging to the currently staged LLM plan, or {@code null}. */
    public Fm9StreamViewState stagedPlanTrace() {
        return stagedPlanTrace;
    }

    /** True when the currently staged plan has a completed reasoning/repair trace available to inspect. */
    public boolean hasStagedPlanTrace() {
        return pendingProposal != null
                && pendingProposal.ok()
                && stagedPlanTrace != null
                && stagedPlanTrace.hasTraceContent();
    }

    /** Cancels an in-flight LLM Plan or Ask request cleanly without touching FM9 hardware writes. */
    public void cancelActiveLlm() {
        StreamAccumulator acc = this.activeStream;
        if (acc != null) {
            acc.markCancelRequested();
        }
        Future<?> f = this.activeLlmFuture;
        if (f != null) {
            f.cancel(true);
        }
    }

    public synchronized void startPolling(long intervalMillis) {
        if (pollingStarted || closed) {
            return;
        }
        pollingStarted = true;
        long period = Math.max(1000L, intervalMillis);
        poller.scheduleWithFixedDelay(this::requestPoll, 200L, period, TimeUnit.MILLISECONDS);
        updateSceneProbeScheduleLocked();
    }

    public void refreshNowAsync() {
        requestPoll();
    }

    /**
     * Queues one rig read on the device worker. If one is already waiting there this is a no-op, so
     * a slow device cannot pile up polls behind a long operation.
     */
    private void requestPoll() {
        if (closed || !pollQueued.compareAndSet(false, true)) {
            return;
        }
        try {
            worker.execute(() -> {
                pollQueued.set(false);
                pollStateOnWorker();
            });
        } catch (RejectedExecutionException shuttingDown) {
            pollQueued.set(false);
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

    /** True while a plan is staged for review (confirmable or not). */
    public boolean isPlanStaged() {
        return pendingProposal != null;
    }

    /**
     * Why the staged plan can no longer be confirmed ({@code ""} when it still matches the live
     * rig or nothing is staged). The reason is recomputed on every rig read, so it clears by
     * itself if the rig returns to the state the plan was reviewed against.
     */
    public String pendingPlanStaleReason() {
        return pendingProposal == null ? "" : pendingStaleReason;
    }

    /** The one place that decides whether ✓ Confirm &amp; Send is available. */
    public boolean canConfirmPendingPlan() {
        Fm9PlanProposal prop = pendingProposal;
        return !busy && !closed
                && prop != null && prop.ok() && !prop.hasBlockingErrors()
                && rigState.connected()
                && pendingStaleReason.isEmpty();
    }

    /**
     * Why a direct edit from the grid or inspector is not accepted right now ({@code ""} when it is).
     * While a plan is staged the workbench is in review: the views show proposed state, so a click
     * would not act on what is drawn, and any change to the rig would invalidate the plan.
     */
    public String manualEditBlockedReason() {
        if (closed) {
            return "The FM9 workbench is closed.";
        }
        if (pendingProposal != null) {
            return "A plan is staged for review. Confirm or Discard it before editing the rig by hand.";
        }
        if (busy) {
            return "Busy: " + (busyMessage.isBlank() ? "working…" : busyMessage);
        }
        return "";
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

    /** True when FM9 chat/planning should optimize patches for headphone monitoring. */
    public boolean isHeadphonesMode() {
        return headphonesMode;
    }

    /** Configures initial persisted state &amp; persistence callback for headphone monitoring mode. */
    public void configureHeadphonesMode(boolean initialEnabled, Consumer<Boolean> onPersist) {
        this.onPersistHeadphonesMode = onPersist;
        this.headphonesMode = initialEnabled;
        bridge.setHeadphonesMode(initialEnabled);
        notifyListeners();
    }

    public void setHeadphonesMode(boolean enabled) {
        if (this.headphonesMode != enabled) {
            this.headphonesMode = enabled;
            bridge.setHeadphonesMode(enabled);
            if (onPersistHeadphonesMode != null) {
                onPersistHeadphonesMode.accept(enabled);
            }
            notifyListeners();
        }
    }

    /**
     * Zero-LLM 1-click headphone cab voicer: reads the fresh FM9 edit buffer, builds a
     * deterministic {@code CAB} Room/Air/Hi-Cut/Lo-Cut proposal, auto-arms {@code Undo},
     * writes in a single batch, and verifies {@code 0x1F} readback.
     */
    public void applyHeadphoneVoicingAsync() {
        if (busy || closed || !rigState.connected() || pendingProposal != null) {
            return;
        }
        runTask(worker, "Voicing CAB for headphones...", true, "Voice HP",
                () -> {
                    FullRigSnapshot fresh = bridge.fetchFullSnapshot().orElse(this.fullSnapshot);
                    Fm9PlanProposal prop = Fm9HeadphoneVoicer.buildProposal(fresh, catalog());
                    if (!prop.ok()) {
                        return new Fm9ApplyReport(true, 0, 0, prop.error(), List.of(), false);
                    }
                    return bridge.applyPlan(prop);
                },
                (report, bundle) -> {
                    StringBuilder sb = new StringBuilder();
                    if (report.transmitted()) {
                        sb.append(report.ok() ? "✓ " : "⚠ ").append(report.summary());
                        if (report.ok()) {
                            sb.append(" (Undo armed — click Undo or A/B to compare)");
                        }
                        for (String line : report.details()) {
                            sb.append("\n  ").append(line);
                        }
                    } else {
                        sb.append("ℹ ").append(report.summary());
                    }
                    appendTranscriptOnEdt(sb.toString());
                });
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

    private void addTranscriptEntry(String text) {
        transcriptEntries.add(text);
        while (transcriptEntries.size() > MAX_TRANSCRIPT_ENTRIES) {
            transcriptEntries.remove(0);
        }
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
        boolean headphones = this.headphonesMode;
        bridge.setHeadphonesMode(headphones);
        String effectivePrompt = augmentWithTrackContext(raw);
        appendTranscriptOnEdt("You (Plan" + (wholeRig ? " · Whole Rig" : "")
                + (headphones ? " · Headphones" : "") + "): " + raw);
        runLlmStreamTask(
                Fm9StreamViewState.Mode.PLAN,
                raw,
                "Planning FM9 changes...",
                "Planning",
                listener -> bridge.plan(effectivePrompt, wholeRig, listener),
                (prop, completedTrace, cancelled) -> {
                    if (cancelled) {
                        appendTranscriptOnEdt("Plan cancelled.");
                        return;
                    }
                    if (!prop.ok()) {
                        if ("Plan cancelled.".equals(prop.error())) {
                            appendTranscriptOnEdt("Plan cancelled.");
                        } else {
                            appendTranscriptOnEdt("⚠ Plan error: " + prop.error());
                        }
                        return;
                    }
                    this.pendingProposal = prop;
                    this.stagedPlanTrace = completedTrace != null && completedTrace.hasTraceContent()
                            ? completedTrace : null;
                    this.pendingStaleReason = "";
                    String topoTag = prop.hasTopologyChanges()
                            ? (" [" + prop.gridDiff().humanSummary() + "]")
                            : "";
                    appendTranscriptOnEdt("Proposed " + prop.actions().size()
                            + " FM9 change(s)" + topoTag + " — review and click ✓ Confirm & Send (⌘Enter).");
                    // The plan read the rig itself; bring the views up to that read (or newer) as well.
                    requestPoll();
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
        boolean headphones = this.headphonesMode;
        bridge.setHeadphonesMode(headphones);
        String effective = augmentWithTrackContext(raw);
        List<ChatMessage> snapshot = new ArrayList<>(chatHistory);
        snapshot.add(new ChatMessage("user", effective));
        List<ChatMessage> requestMessages = List.copyOf(snapshot);
        appendTranscriptOnEdt("You (Ask" + (headphones ? " · Headphones" : "") + "): " + raw);
        runLlmStreamTask(
                Fm9StreamViewState.Mode.ASK,
                raw,
                "Thinking...",
                "Chat",
                listener -> bridge.chat(requestMessages, listener),
                (reply, completedTrace, cancelled) -> {
                    if (cancelled) {
                        appendTranscriptOnEdt("Chat cancelled.");
                        return;
                    }
                    if (!reply.ok()) {
                        if ("Chat cancelled.".equals(reply.error())) {
                            appendTranscriptOnEdt("Chat cancelled.");
                        } else {
                            appendTranscriptOnEdt("⚠ Chat error: " + reply.error());
                        }
                        return;
                    }
                    chatHistory.add(new ChatMessage("user", effective));
                    chatHistory.add(new ChatMessage("assistant", reply.reply()));
                    if (!reply.suggestedBuildPrompt().isBlank()) {
                        this.lastSuggestedBuildPrompt = reply.suggestedBuildPrompt();
                    }
                    appendTranscriptOnEdt("Tone AI: " + reply.reply());
                });
    }

    public void confirmPendingPlanAsync() {
        Fm9PlanProposal prop = this.pendingProposal;
        if (busy || closed || prop == null || !prop.ok() || prop.hasBlockingErrors()) {
            return;
        }
        if (!pendingStaleReason.isEmpty()) {
            appendTranscriptOnEdt("⚠ Not sent: " + pendingStaleReason
                    + " since this plan was staged. Re-plan to review it against the current rig, or Discard.");
            return;
        }
        stampAppCommandedScene(0);
        runTask(worker, "Sending to FM9 & verifying readback...", true, "Apply",
                () -> bridge.applyPlan(prop),
                (report, bundle) -> {
                    // A refusal before anything was sent leaves the rig untouched, so the plan stays staged
                    // (the engine re-checks it against the live rig on every Confirm).
                    if (report.transmitted() && this.pendingProposal == prop) {
                        this.pendingProposal = null;
                        this.stagedPlanTrace = null;
                        this.pendingStaleReason = "";
                        this.activeChannelProfileLease.clear();
                        parameterArbitrator.invalidateBaselines();
                        musicalSync.resyncAll();
                        releaseMusicalSyncPauseIfIdle();
                    }
                    StringBuilder sb = new StringBuilder();
                    sb.append(report.ok() ? "✓ " : "⚠ ").append(report.summary());
                    for (String line : report.details()) {
                        sb.append("\n  ").append(line);
                    }
                    appendTranscriptOnEdt(sb.toString());
                });
    }

    public void discardPendingPlan(String message) {
        this.pendingProposal = null;
        this.stagedPlanTrace = null;
        this.pendingStaleReason = "";
        releaseMusicalSyncPauseIfIdle();
        if (message != null && !message.isBlank()) {
            appendTranscriptOnEdt(message);
        } else {
            notifyListeners();
        }
    }

    // ------------------------------------------------------------------
    // Scene, Undo, A/B, & Direct D6 Grid / Inspector Manual Edits
    // ------------------------------------------------------------------

    /**
     * Scene changes stay available at all times (they are a performance control, and the player can
     * change scene on the unit anyway). They queue behind whatever the worker is doing; a staged plan
     * is marked out of date until the rig is back on the scene it was reviewed in.
     */
    public void selectSceneAsync(int scene1Based) {
        if (closed) {
            return;
        }
        stampAppCommandedScene(scene1Based);
        runTask(worker, null, true, "Scene change",
                () -> bridge.setScene(scene1Based),
                (ok, bundle) -> {
                    if (ok) {
                        String name = bundle == null ? "" : bundle.rigState().activeSceneName();
                        appendTranscriptOnEdt("→ Switched to Scene " + scene1Based
                                + (name.isBlank() ? "" : " (" + name + ")"));
                    } else {
                        appendTranscriptOnEdt("⚠ Scene " + scene1Based + " was not confirmed by the FM9.");
                    }
                });
    }

    /**
     * Beat-1 quantized scene switch invoked by {@code Fm9EnergySyncEngine}.
     *
     * <p>Stamps the 1.5 s anti-echo token AND routes through {@code runTask(..., refreshRigAfter = true)}
     * (holding {@code rigRefreshDepth > 0}) so {@link Fm9ParameterArbitrator} stays paused until the
     * incoming scene's fresh {@link FullRigSnapshot} &amp; channel baselines finish loading (Guardrail 2).
     */
    public void setSceneFromAutomationAsync(int scene1Based, String sourceLabel) {
        if (closed || scene1Based < 1 || scene1Based > 8) {
            return;
        }
        stampAppCommandedScene(scene1Based);
        String tag = (sourceLabel == null || sourceLabel.isBlank()) ? "Sync Energy" : sourceLabel.strip();
        runTask(worker, null, true, "Auto Scene " + scene1Based,
                () -> bridge.setScene(scene1Based),
                (ok, bundle) -> {
                    if (ok) {
                        String name = bundle == null ? "" : bundle.rigState().activeSceneName();
                        appendTranscriptOnEdt("⚡ " + tag + " → Scene " + scene1Based
                                + (name.isBlank() ? "" : " (" + name + ")"));
                    }
                });
    }

    public void undoAsync() {
        if (busy || closed) {
            return;
        }
        stampAppCommandedScene(0);
        runTask(worker, "Restoring Undo snapshot...", true, "Undo",
                bridge::undo,
                (ok, bundle) -> {
                    if (ok) {
                        this.auditionInstalledEffectIds.clear();
                        this.auditionVolpanBridgeEffectIds.clear();
                        this.lastAuditionedEffectId = -1;
                        this.activeChannelProfileLease.clear();
                        parameterArbitrator.invalidateBaselines();
                        musicalSync.resyncAll();
                    }
                    appendTranscriptOnEdt(ok
                            ? "↺ Restored previous FM9 6×14 edit-buffer snapshot."
                            : "⚠ Undo refused or unavailable.");
                });
    }

    public void toggleAbAsync() {
        if (busy || closed) {
            return;
        }
        stampAppCommandedScene(0);
        runTask(worker, "Swapping A/B...", true, "A/B swap",
                bridge::toggleAb,
                (ok, bundle) -> {
                    if (ok) {
                        this.activeChannelProfileLease.clear();
                        parameterArbitrator.invalidateBaselines();
                        musicalSync.resyncAll();
                    }
                    appendTranscriptOnEdt(ok
                            ? "⇄ Swapped A/B edit-buffer state."
                            : "⚠ A/B swap unavailable.");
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
        int targetEid = catalog().block(block)
                .map(b -> b.effectIdForInstance(Math.max(1, instance)).orElse(-1))
                .orElse(-1);
        runDirectManualEdit("Set " + block + " " + instance + " type -> " + subtypeName, api -> {
            WriteVerificationResult r = api.setType(block, instance, subtypeName);
            if (r.ok()) {
                parameterArbitrator.invalidateBaselines();
                if (targetEid > 0) {
                    onEdt(() -> clearLeasesForEffectIdOnEdt(targetEid));
                }
            }
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void setParamAsync(String block, int instance, String param, double displayValue) {
        runDirectManualEdit("Set " + block + " " + instance + " " + param, api -> {
            WriteVerificationResult r = api.setParam(block, instance, param, displayValue);
            if (r.ok()) {
                parameterArbitrator.invalidateBaselines();
            }
            return (r.ok() ? "✓ " : "⚠ ") + r.message();
        });
    }

    public void setEnumAsync(String block, int instance, String param, String optionLabel) {
        runDirectManualEdit("Set " + block + " " + instance + " " + param + " = " + optionLabel, api -> {
            WriteVerificationResult r = api.setEnum(block, instance, param, optionLabel);
            if (r.ok()) {
                parameterArbitrator.invalidateBaselines();
            }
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

    /** Returns the cached block parked at {@code coord}, or {@code null} if none is parked there. */
    public ParkedBlockSlot parkedBlockAt(GridCoord coord) {
        return coord == null ? null : parkedBlocks.get(coord);
    }

    public Map<GridCoord, ParkedBlockSlot> parkedBlocks() {
        return Map.copyOf(parkedBlocks);
    }

    public static boolean canParkBlockFamily(String family) {
        if (family == null || family.isBlank()) {
            return false;
        }
        return !("INPUT".equalsIgnoreCase(family)
                || "OUTPUT".equalsIgnoreCase(family)
                || "CONTROLLERS".equalsIgnoreCase(family));
    }

    /** Removes a parked ghost tile from memory without modifying FM9 hardware. */
    public void discardParkedBlock(GridCoord coord) {
        if (coord != null && parkedBlocks.remove(coord) != null) {
            notifyListeners();
        }
    }

    /**
     * Replaces the live block at {@code coord} with a pass-through shunt (keeping ALL incoming and
     * outgoing cables intact) and caches its lossless 4-channel state in memory for 1-click Back/Restore.
     */
    public void shuntAndParkBlockAsync(GridCoord coord) {
        if (coord == null || busy || closed || !rigState.connected()) {
            return;
        }
        if (pendingProposal != null) {
            appendTranscriptOnEdt("⚠ Shunt skipped: " + manualEditBlockedReason());
            return;
        }
        if (parkedBlocks.containsKey(coord)) {
            return;
        }
        int eid = liveGrid.cellAt(coord.row(), coord.col()).effectId();
        if (eid <= 0 || fullSnapshot == null || !fullSnapshot.connected()) {
            return;
        }
        RigBlockSnapshot liveBlk = fullSnapshot.blocks().stream()
                .filter(b -> b.effectId() == eid)
                .findFirst()
                .orElse(null);
        if (liveBlk == null || !canParkBlockFamily(liveBlk.family())) {
            appendTranscriptOnEdt("⚠ Input/Output blocks cannot be shunted off the grid.");
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty() || !(apiOpt.get() instanceof Fm9DeviceClient client)) {
            return;
        }

        int presetNum = fullSnapshot.presetNumber();
        String label = liveBlk.gridLabel() + " " + liveBlk.instance();
        RawBlockBuffer rawBuf = new RawBlockBuffer(
                liveBlk.effectId(),
                liveBlk.bypassed(),
                liveBlk.channelIndex(),
                liveBlk.channelsSupported(),
                liveBlk.rawAllChannelsWire16(),
                liveBlk.channelStride()
        );
        double blockCpu = Fm9FxProfileRouter.estimateAddedBlockCpuPct(
                liveBlk.family(), liveBlk.activeSubtype(), catalog());

        runTask(worker, "Shunting " + label + "…", true, "Shunt " + label,
                () -> {
                    if (!client.snapshotStatus().undoAvailable()
                            && client.armPreApplyUndoSnapshot("Before shunting " + label).isEmpty()) {
                        return new Fm9DeviceClient.ShuntBridgeResult(false, 0,
                                "Could not capture Undo point before shunting " + label + " — nothing changed.");
                    }
                    return client.replaceCellWithShunt(coord.row(), coord.col());
                },
                (res, bundle) -> {
                    if (res.ok()) {
                        double netSaved = Math.max(0.0, blockCpu - (res.usedVolpanBridge() ? 1.0 : 0.0));
                        ParkedBlockSlot slot = new ParkedBlockSlot(
                                presetNum, coord, liveBlk.effectId(), liveBlk.family(), liveBlk.instance(),
                                label, liveBlk.activeSubtype(), liveBlk.channelIndex(), liveBlk.bypassed(),
                                netSaved, rawBuf, res.bridgeEffectId());
                        this.parkedBlocksPresetNumber = presetNum;
                        this.parkedBlocks.put(coord, slot);
                        this.selectedCoord = coord;
                        appendTranscriptOnEdt(String.format(java.util.Locale.ROOT,
                                "✓ Shunted %s at %s (freed ~%.0f%% CPU · cached in memory — click ← Back to restore).",
                                label, coord.displayTag(), netSaved));
                    } else {
                        appendTranscriptOnEdt("⚠ Could not shunt " + label + ": " + res.message());
                    }
                });
    }

    /** Restores a parked block from memory back onto the FM9 at {@code coord}, preserving all cables &amp; 4 channels. */
    public void restoreParkedBlockAsync(GridCoord coord) {
        if (coord == null || busy || closed || !rigState.connected()) {
            return;
        }
        if (pendingProposal != null) {
            appendTranscriptOnEdt("⚠ Restore skipped: " + manualEditBlockedReason());
            return;
        }
        ParkedBlockSlot slot = parkedBlocks.get(coord);
        if (slot == null) {
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty() || !(apiOpt.get() instanceof Fm9DeviceClient client)) {
            return;
        }

        // Pre-check CPU headroom before restoring (keeping 80% catalog ceiling; est+margin when hw CPU absent)
        if (fullSnapshot != null && fullSnapshot.connected()) {
            double curCpu = fullSnapshot.hasHardwareCpu()
                    ? fullSnapshot.hardwareCpuPct()
                    : (liveEstimatedCpuPct + Fm9UnifiedCatalog.UNKNOWN_HW_CPU_MARGIN_PCT);
            double projected = curCpu + slot.savedCpuPct();
            if (projected > catalog().cpuCeilingPct()) {
                appendTranscriptOnEdt(String.format(java.util.Locale.ROOT,
                        "⚠ Cannot restore %s yet: FM9 is at %.1f%% %s (+%.1f%% → ~%.1f%% > %.0f%% limit). "
                                + "Shunt another block first to make room.",
                        slot.gridLabel(), curCpu, fullSnapshot.hasHardwareCpu() ? "CPU" : "est. CPU",
                        slot.savedCpuPct(), projected, catalog().cpuCeilingPct()));
                return;
            }
        }

        runTask(worker, "Restoring " + slot.gridLabel() + "…", true, "Restore " + slot.gridLabel(),
                () -> client.restoreParkedBlockAt(coord.row(), coord.col(), slot.rawBuffer()),
                (res, bundle) -> {
                    if (res.ok()) {
                        this.parkedBlocks.remove(coord);
                        this.selectedCoord = coord;
                        appendTranscriptOnEdt("✓ " + res.message());
                    } else {
                        appendTranscriptOnEdt("⚠ " + res.message());
                    }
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
        if (pendingProposal != null) {
            // Review mode: the views show the proposal, and any change here would invalidate it.
            appendTranscriptOnEdt("⚠ " + undoSummary + " skipped: " + manualEditBlockedReason());
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        Fm9RigApi api = apiOpt.get();
        runTask(worker, undoSummary + "...", true, undoSummary,
                () -> {
                    // Auto-arm Undo on first manual edit if not yet armed (Decision D6). Without a
                    // complete Undo point the edit is not attempted: there would be nothing to return to.
                    if (api instanceof Fm9DeviceClient client
                            && !client.snapshotStatus().undoAvailable()
                            && client.armPreApplyUndoSnapshot("Before manual edit: " + undoSummary).isEmpty()) {
                        return "⚠ " + undoSummary + " skipped: could not capture an Undo point "
                                + "(the FM9 rig was not read completely). Nothing was changed.";
                    }
                    return op.apply(api);
                },
                (note, bundle) -> appendTranscriptOnEdt(note));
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
        Fm9RigProfileSnapshot saved = new Fm9RigProfileSnapshot(
                snap.presetNumber(), snap.presetName(), snap.activeScene(), snap.tempoBpm(), cells, blks,
                snap.firmwareVersion());
        // Never store the one shape that would wipe the grid on restore (blocks listed, nothing placed).
        return saved.hasUsableGrid() ? saved : null;
    }

    /**
     * Restores a saved {@link Fm9RigProfileSnapshot} purely into the FM9 volatile edit buffer.
     * Nothing is written unless the saved rig is usable, was saved under the firmware the unit is
     * running, and a complete Undo point for the live rig has been armed first.
     */
    public void applyProfileSnapshotAsync(Fm9RigProfileSnapshot saved) {
        if (saved == null || saved.isEmpty() || closed) {
            return;
        }
        Optional<Fm9RigApi> apiOpt = bridge.directRigApi();
        if (apiOpt.isEmpty()) {
            return;
        }
        Fm9RigApi api = apiOpt.get();
        stampAppCommandedScene(saved.activeScene() >= 1 && saved.activeScene() <= 8 ? saved.activeScene() : 0);
        runTask(worker, "Restoring profile FM9 volatile rig...", true, "Profile FM9 rig restore",
                () -> applyProfileSnapshotOnWorker(api, saved),
                (note, bundle) -> {
                    this.activeChannelProfileLease.clear();
                    parameterArbitrator.invalidateBaselines();
                    appendTranscriptOnEdt(note);
                });
    }

    private static String applyProfileSnapshotOnWorker(Fm9RigApi api, Fm9RigProfileSnapshot saved) {
        String savedTag = describePreset(saved.presetNumber(), saved.presetName());
        if (!saved.hasUsableGrid()) {
            return "⚠ Saved FM9 rig (" + savedTag + ") not applied: it lists " + saved.blocks().size()
                    + " block(s) but no grid, so it was not captured completely.";
        }
        FullRigSnapshot live = api.readFullRigSnapshot();
        if (!live.connected()) {
            return "⚠ Saved FM9 rig (" + savedTag + ") not applied: "
                    + (live.errorMessage().isBlank() ? "the FM9 is not connected" : live.errorMessage()) + ".";
        }
        if (!saved.firmwareVersion().isBlank() && !saved.firmwareVersion().equals(live.firmwareVersion())) {
            return "⚠ Saved FM9 rig (" + savedTag + ") not applied: it was saved under firmware "
                    + saved.firmwareVersion() + " and the FM9 is running " + live.firmwareVersion()
                    + ", so its stored parameter values may not line up.";
        }
        if (api instanceof Fm9DeviceClient client
                && client.armPreApplyUndoSnapshot("Before loading profile FM9 rig (" + savedTag + ")", live).isEmpty()) {
            return "⚠ Saved FM9 rig (" + savedTag + ") not applied: could not capture an Undo point for the live rig.";
        }
        boolean undoArmed = api instanceof Fm9DeviceClient;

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
        boolean ok = api.restoreSnapshot(snap);
        if (ok && saved.tempoBpm() >= Fm9RigApi.MIN_TEMPO_BPM && saved.tempoBpm() <= Fm9RigApi.MAX_TEMPO_BPM) {
            api.setTempo(saved.tempoBpm());
        }

        String liveTag = describePreset(live.presetNumber(), live.presetName());
        String onto = saved.presetNumber() == live.presetNumber()
                ? "(" + savedTag + ")"
                : "from " + savedTag + " onto the loaded preset " + liveTag;
        String undoNote = undoArmed ? " Undo returns to the rig as it was." : "";
        return ok
                ? "✓ Applied profile FM9 volatile rig " + onto + " — edit buffer only." + undoNote
                : "⚠ Saved FM9 rig " + onto + " was only partly applied (some writes were not confirmed)."
                        + undoNote;
    }

    private static String describePreset(int presetNumber, String presetName) {
        String num = presetNumber >= 0 ? String.format(java.util.Locale.ROOT, "%03d", presetNumber) : "?";
        return presetName == null || presetName.isBlank() ? num : (num + " " + presetName);
    }

    // ------------------------------------------------------------------
    // Internal Worker / EDT Helpers
    // ------------------------------------------------------------------

    /** One rig read: summary state, full snapshot and Undo status, stamped in the order it was taken. */
    private record StateBundle(
            long sequence,
            Fm9RigState rigState,
            FullRigSnapshot fullSnapshot,
            Fm9SnapshotStatus snapshots,
            String deviceNote
    ) {
    }

    @FunctionalInterface
    private interface Work<T> {
        T run() throws Exception;
    }

    /**
     * Runs {@code work} off the EDT and delivers the outcome back on it.
     *
     * <p>Whatever happens in {@code work} (a result, an exception, an error, a rejected
     * submission) the busy flag raised here is lowered again, so one failed call can never leave
     * the workbench locked.
     *
     * @param busyNote        shown while running and marks the workbench busy; {@code null} runs without it
     * @param refreshRigAfter read the rig once the work is done and apply it right after {@code onDone}
     * @param failureLabel    names the operation in the transcript if it throws
     */
    private <T> void runTask(
            ExecutorService executor,
            String busyNote,
            boolean refreshRigAfter,
            String failureLabel,
            Work<T> work,
            BiConsumer<T, StateBundle> onDone
    ) {
        boolean marksBusy = busyNote != null;
        if (marksBusy) {
            setBusyOnEdt(true, busyNote);
        }
        if (refreshRigAfter) {
            rigRefreshDepth.incrementAndGet();
        }
        try {
            executor.execute(() -> {
                T result = null;
                String failure = null;
                StateBundle bundle = null;
                try {
                    result = work.run();
                } catch (Exception e) {
                    failure = describe(e);
                } catch (Error e) {
                    failure = describe(e);
                    throw e;
                } finally {
                    if (refreshRigAfter && !closed) {
                        bundle = fetchBundleOnWorker();
                    }
                    T finalResult = result;
                    String finalFailure = failure == null && result == null ? "no result" : failure;
                    StateBundle finalBundle = bundle;
                    onEdt(() -> {
                        if (marksBusy) {
                            setBusyOnEdt(false, "");
                        }
                        try {
                            if (finalFailure != null) {
                                appendTranscriptOnEdt("⚠ " + failureLabel + " failed: " + finalFailure);
                            } else {
                                onDone.accept(finalResult, finalBundle);
                            }
                        } finally {
                            try {
                                if (finalBundle != null && !closed) {
                                    applyStateBundleOnEdt(finalBundle);
                                }
                            } finally {
                                if (refreshRigAfter) {
                                    rigRefreshDepth.decrementAndGet();
                                }
                                releaseMusicalSyncPauseIfIdle();
                            }
                        }
                    });
                }
            });
        } catch (RejectedExecutionException shuttingDown) {
            if (refreshRigAfter) {
                rigRefreshDepth.decrementAndGet();
            }
            if (marksBusy) {
                setBusyOnEdt(false, "");
            } else {
                releaseMusicalSyncPauseIfIdle();
            }
        }
    }

    private static String describe(Throwable t) {
        String msg = t.getMessage();
        return (msg == null || msg.isBlank()) ? t.getClass().getSimpleName() : msg;
    }

    /** Reads the rig once on the worker thread. Never throws: a failed read is an unplugged bundle. */
    private StateBundle fetchBundleOnWorker() {
        long sequence = bundleSequence.incrementAndGet();
        try {
            RigRead read = bridge.fetchRig();
            Fm9SnapshotStatus snaps = read.state().connected() ? bridge.fetchSnapshots() : NO_SNAPSHOTS;
            String deviceNote = bridge.directRigApi()
                    .filter(Fm9DeviceClient.class::isInstance)
                    .map(api -> ((Fm9DeviceClient) api).consumeLastSnapshotNote())
                    .orElse("");
            return new StateBundle(sequence, read.state(), read.full(), snaps, deviceNote);
        } catch (RuntimeException e) {
            String why = describe(e);
            return new StateBundle(sequence, Fm9RigState.unplugged(why), FullRigSnapshot.disconnected(why),
                    NO_SNAPSHOTS, "");
        }
    }

    private void pollStateOnWorker() {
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
        if (bundle.sequence() < lastAppliedBundleSequence) {
            return; // an older read must never replace a newer one
        }
        lastAppliedBundleSequence = bundle.sequence();

        boolean wasConnected = this.lastConnected;
        this.lastConnected = bundle.rigState().connected();
        if (!wasConnected && bundle.rigState().connected()) {
            tempoSync.onFm9Reconnected();
            musicalSync.onFm9Reconnected();
        }
        this.rigState = bundle.rigState();
        this.fullSnapshot = bundle.fullSnapshot();
        this.snapshotStatus = bundle.snapshots();
        musicalSync.onRigSnapshotUpdated(this.fullSnapshot);
        performanceAutomation.onRigSnapshotUpdated(this.fullSnapshot);
        if (this.fullSnapshot != null && this.fullSnapshot.connected()) {
            this.lastKnownPresetForProbe = this.fullSnapshot.presetNumber();
            this.lastKnownSceneForProbe = this.fullSnapshot.activeScene();
            this.liveGrid = Fm9GridModel.fromSnapshot(this.fullSnapshot, catalog());
            this.liveEstimatedCpuPct = catalog().estimateDspLoadPct(this.liveGrid.occupiedBlockEffectIds(), Map.of());
            this.liveHardwareCpuPct = this.fullSnapshot.hasHardwareCpu()
                    ? this.fullSnapshot.hardwareCpuPct()
                    : -1.0;
            this.gainAuditReport = Fm9GainStagingAnalyzer.analyze(this.fullSnapshot, this.liveGrid, catalog());
            if (this.fullSnapshot.presetNumber() != this.seenAmpChannelsPresetNumber) {
                this.seenAmpChannelsPresetNumber = this.fullSnapshot.presetNumber();
                this.seenAmp1ChannelByScene.clear();
                this.telemetryCycleCounter.set(0);
                this.auditionInstalledEffectIds.clear();
                this.auditionVolpanBridgeEffectIds.clear();
                this.lastAuditionedEffectId = -1;
                this.activeChannelProfileLease.clear();
            }
            reconcileChannelProfileLeasesOnEdt(this.fullSnapshot);
            reconcileParkedBlocksOnEdt(this.fullSnapshot.presetNumber(), this.liveGrid);
            this.fullSnapshot.blocks().stream()
                    .filter(b -> "AMP".equals(b.family()) && b.instance() == 1 && !b.bypassed())
                    .findFirst()
                    .ifPresent(amp -> this.seenAmp1ChannelByScene.put(
                            this.fullSnapshot.activeScene(), amp.channelIndex()));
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
            this.liveHardwareCpuPct = -1.0;
            this.gainAuditReport = Fm9GainAuditReport.empty();
            this.liveTelemetry = Fm9LiveTelemetry.disconnected();
            notifyTelemetryListeners(this.liveTelemetry);
            // Keep parkedBlocks and audition tracking across transient unreadable bundles; reconcile on next good read.
        }
        refreshPendingPlanStalenessOnEdt();
        if (!bundle.deviceNote().isBlank()) {
            addTranscriptEntry("ℹ " + bundle.deviceNote());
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

    private static String leaseKey(int presetNumber, int effectId, int channelIndex) {
        return presetNumber + ":" + effectId + ":" + channelIndex;
    }

    private void stampActiveProfileLeaseOnEdt(Fm9FxProfile profile, FullRigSnapshot postSnap) {
        if (profile == null || postSnap == null || !postSnap.connected()) {
            return;
        }
        Fm9FxProfileRouter.findLiveBlock(postSnap, profile.targetFamily(), profile.preferredInstance())
                .ifPresent(blk -> activeChannelProfileLease.put(
                        leaseKey(postSnap.presetNumber(), blk.effectId(), blk.channelIndex()),
                        new ChannelLease(profile.id(), blk.activeSubtype())));
    }

    private void stampBankChannelLeasesOnEdt(BankTier tier, FullRigSnapshot postSnap) {
        if (tier == null || postSnap == null || !postSnap.connected()) {
            return;
        }
        Map<String, List<Fm9FxProfile>> profilesByFam = Fm9PerformanceBankBuilder.buildChannelProfiles(tier);
        for (Map.Entry<String, List<Fm9FxProfile>> e : profilesByFam.entrySet()) {
            Fm9FxProfileRouter.findLiveBlock(postSnap, e.getKey(), 1).ifPresent(blk -> {
                List<Fm9FxProfile> four = e.getValue();
                for (int ch = 0; ch < Math.min(4, four.size()); ch++) {
                    Fm9FxProfile p = four.get(ch);
                    String resolvedSub = p.subtype();
                    if (!resolvedSub.isBlank()) {
                        resolvedSub = catalog().resolveType(blk.family(), resolvedSub)
                                .map(Fm9UnifiedCatalog.TypeResolution::wireOptionName)
                                .orElse(resolvedSub);
                    }
                    activeChannelProfileLease.put(
                            leaseKey(postSnap.presetNumber(), blk.effectId(), ch),
                            new ChannelLease(p.id(), resolvedSub));
                }
            });
        }
    }

    private void clearLeasesForEffectIdOnEdt(int effectId) {
        String marker = ":" + effectId + ":";
        activeChannelProfileLease.keySet().removeIf(k -> k.contains(marker));
    }

    /**
     * Guardrail 4 (S10 subtype drift invariant): evicts a block channel's active profile lease
     * whenever a rig poll observes its {@code activeSubtype} changed out-of-band on the FM9 front panel,
     * or when the block is no longer on the grid.
     */
    private void reconcileChannelProfileLeasesOnEdt(FullRigSnapshot snap) {
        if (activeChannelProfileLease.isEmpty() || snap == null || !snap.connected()) {
            return;
        }
        int preset = snap.presetNumber();
        String presetPrefix = preset + ":";
        Set<Integer> liveEffectIds = new LinkedHashSet<>();
        for (RigBlockSnapshot blk : snap.blocks()) {
            liveEffectIds.add(blk.effectId());
            String key = leaseKey(preset, blk.effectId(), blk.channelIndex());
            ChannelLease lease = activeChannelProfileLease.get(key);
            if (lease != null && !lease.subtypeAtLease().isBlank()
                    && !lease.subtypeAtLease().equalsIgnoreCase(blk.activeSubtype())) {
                activeChannelProfileLease.remove(key);
            }
        }
        activeChannelProfileLease.entrySet().removeIf(entry -> {
            String k = entry.getKey();
            if (!k.startsWith(presetPrefix)) {
                return true;
            }
            String[] parts = k.split(":");
            if (parts.length != 3) {
                return true;
            }
            try {
                int eid = Integer.parseInt(parts[1]);
                return !liveEffectIds.contains(eid);
            } catch (NumberFormatException nfe) {
                return true;
            }
        });
    }

    private void reconcileParkedBlocksOnEdt(int currentPreset, Fm9GridModel grid) {
        if (parkedBlocks.isEmpty()) {
            return;
        }
        if (parkedBlocksPresetNumber >= 0 && currentPreset != parkedBlocksPresetNumber) {
            parkedBlocks.clear();
            parkedBlocksPresetNumber = -1;
            return;
        }
        parkedBlocks.entrySet().removeIf(e -> {
            GridCoord c = e.getKey();
            ParkedBlockSlot slot = e.getValue();
            if (grid.findEffectId(slot.effectId()).isPresent()) {
                return true;
            }
            var cell = grid.cellAt(c.row(), c.col());
            boolean stillShunt = !slot.usesVolpanBridge() && cell.shunt();
            boolean stillBridge = slot.usesVolpanBridge() && cell.effectId() == slot.bridgeEffectId();
            return !(stillShunt || stillBridge);
        });
    }

    /**
     * Compares the staged plan's baseline with the rig just read. Called for every bundle, so the
     * plan goes out of date as soon as the rig moves and becomes confirmable again if it moves back.
     */
    private void refreshPendingPlanStalenessOnEdt() {
        Fm9PlanProposal prop = this.pendingProposal;
        if (prop == null) {
            this.pendingStaleReason = "";
            return;
        }
        FullRigSnapshot live = this.fullSnapshot;
        if (live == null || !live.connected()) {
            return; // unknown while the rig cannot be read; Confirm is unavailable for that reason alone
        }
        if (prop.baseline() != null && prop.baseline().isNewerThan(live)) {
            return; // this read predates the plan's own read of the rig
        }
        String now = prop.driftAgainst(live, catalog()).orElse("");
        if (now.equals(this.pendingStaleReason)) {
            return;
        }
        boolean wasStale = !this.pendingStaleReason.isEmpty();
        this.pendingStaleReason = now;
        if (!now.isEmpty()) {
            addTranscriptEntry("⚠ The staged plan is out of date: " + now
                    + ". Confirm is unavailable until you re-plan (or the rig is back as it was).");
        } else if (wasStale) {
            addTranscriptEntry("✓ The rig matches the staged plan again. Confirm is available.");
        }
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

    @FunctionalInterface
    private interface StreamWork<T> {
        T run(Consumer<Fm9StreamEvent> streamListener) throws Exception;
    }

    @FunctionalInterface
    private interface StreamCompletion<T> {
        void accept(T result, Fm9StreamViewState completedTrace, boolean cancelled);
    }

    /**
     * Runs an LLM {@code Plan} or {@code Ask} turn on the dedicated {@link #llm} thread with
     * coalesced live-stream callbacks delivered solely to {@link #streamListeners} so the 6×14
     * grid canvas is never repainted mid-stream.
     */
    private <T> void runLlmStreamTask(
            Fm9StreamViewState.Mode mode,
            String promptPreview,
            String busyNote,
            String failureLabel,
            StreamWork<T> work,
            StreamCompletion<T> onDone
    ) {
        String initialStage = mode == Fm9StreamViewState.Mode.PLAN
                ? "Reading live FM9 6×14 rig…"
                : "Reading FM9 rig context…";
        StreamAccumulator acc = new StreamAccumulator(
                mode, promptPreview, bridge.llmDisplayLabel(), initialStage);
        this.activeStream = acc;
        this.streamViewState = acc.snapshot(true, false, 0L);
        notifyStreamListeners(this.streamViewState);
        setBusyOnEdt(true, busyNote, false);

        try {
            this.activeLlmFuture = llm.submit(() -> {
                T result = null;
                String failure = null;
                try {
                    result = work.run(acc::accept);
                } catch (Exception e) {
                    if (!acc.isCancelRequested()) {
                        failure = describe(e);
                    }
                } catch (Error e) {
                    failure = describe(e);
                    throw e;
                } finally {
                    boolean cancelled = acc.isCancelRequested();
                    String doneStage = cancelled
                            ? (mode == Fm9StreamViewState.Mode.PLAN ? "Plan cancelled" : "Chat cancelled")
                            : (failure != null ? (failureLabel + " failed") : "Completed");
                    Fm9StreamViewState completedTrace = acc.finish(doneStage);
                    T finalResult = result;
                    String finalFailure = (!cancelled && failure == null && result == null) ? "no result" : failure;
                    onEdt(() -> {
                        if (this.activeStream == acc) {
                            this.activeStream = null;
                            this.activeLlmFuture = null;
                            this.streamViewState = Fm9StreamViewState.idle();
                            notifyStreamListeners(this.streamViewState);
                        }
                        setBusyOnEdt(false, "", false);
                        if (finalFailure != null) {
                            appendTranscriptOnEdt("⚠ " + failureLabel + " failed: " + finalFailure);
                        } else {
                            onDone.accept(finalResult, completedTrace, cancelled);
                        }
                    });
                }
            });
        } catch (RejectedExecutionException shuttingDown) {
            if (this.activeStream == acc) {
                this.activeStream = null;
                this.activeLlmFuture = null;
                this.streamViewState = Fm9StreamViewState.idle();
                notifyStreamListeners(this.streamViewState);
            }
            setBusyOnEdt(false, "", false);
        }
    }

    /** Busy is a depth, not a flag, so two overlapping tasks cannot clear each other's busy state. */
    private void setBusyOnEdt(boolean b, String note) {
        setBusyOnEdt(b, note, true);
    }

    private void setBusyOnEdt(boolean b, String note, boolean appendToTranscript) {
        if (b) {
            busyDepth++;
            this.busyMessage = note == null ? "" : note;
            if (appendToTranscript && note != null && !note.isBlank()) {
                addTranscriptEntry("… " + note);
            }
        } else {
            busyDepth = Math.max(0, busyDepth - 1);
            if (busyDepth == 0) {
                this.busyMessage = "";
            }
        }
        this.busy = busyDepth > 0;
        releaseMusicalSyncPauseIfIdle();
        notifyListeners();
    }

    private void releaseMusicalSyncPauseIfIdle() {
        if (!this.busy && this.pendingProposal == null && this.rigRefreshDepth.get() == 0) {
            musicalSync.onPauseReleased();
            performanceAutomation.onPauseReleased();
        }
    }

    private void appendTranscriptOnEdt(String text) {
        if (text != null && !text.isBlank()) {
            addTranscriptEntry(text);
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

    private void notifyStreamListeners(Fm9StreamViewState state) {
        for (StreamListener l : streamListeners) {
            try {
                l.onStreamUpdated(state);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void notifyTelemetryListeners(Fm9LiveTelemetry telemetry) {
        for (TelemetryListener l : telemetryListeners) {
            try {
                l.onTelemetryUpdated(telemetry);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * Thread-safe accumulator receiving {@link Fm9StreamEvent} callbacks from the {@link #llm} thread
     * and publishing coalesced {@link Fm9StreamViewState} snapshots onto the EDT.
     */
    private final class StreamAccumulator {
        private final Fm9StreamViewState.Mode mode;
        private final String promptPreview;
        private final long startedEpochMs = System.currentTimeMillis();
        private final Fm9PlanStreamParser planParser = new Fm9PlanStreamParser();
        private final StringBuilder thinkingBuf = new StringBuilder();
        private final StringBuilder summaryBuf = new StringBuilder();
        private final List<String> draftedActions = new ArrayList<>();
        private final List<String> repairLog = new ArrayList<>();
        private final StringBuilder rawBuf = new StringBuilder();
        private final AtomicBoolean delayedFlushQueued = new AtomicBoolean(false);
        private final AtomicBoolean cancelRequested = new AtomicBoolean(false);

        private String modelLabel;
        private String stageLabel;
        private int pass = 1;
        private int attempt = 0;
        private int maxAttempts = 1;
        private boolean firstTokenReceived = false;
        private int charsReceived = 0;
        private boolean finished = false;
        private long lastDispatchNanos = 0L;

        private StreamAccumulator(
                Fm9StreamViewState.Mode mode,
                String promptPreview,
                String modelLabel,
                String initialStage
        ) {
            this.mode = mode;
            this.promptPreview = promptPreview == null ? "" : promptPreview;
            this.modelLabel = modelLabel == null ? "" : modelLabel;
            this.stageLabel = initialStage == null ? "" : initialStage;
        }

        void markCancelRequested() {
            cancelRequested.set(true);
            synchronized (this) {
                if (finished) {
                    return;
                }
                stageLabel = "Cancelling…";
            }
            dispatchToEdt(true);
        }

        boolean isCancelRequested() {
            return cancelRequested.get();
        }

        void accept(Fm9StreamEvent event) {
            if (event == null) {
                return;
            }
            boolean immediate = false;
            synchronized (this) {
                if (finished) {
                    return;
                }
                if (event instanceof Fm9StreamEvent.Stage st) {
                    if (!st.label().isBlank()) {
                        stageLabel = st.label();
                        if (st.label().contains("Inspecting") || st.label().contains("Pass 2")) {
                            repairLog.add("▸ " + st.label());
                        }
                    }
                    immediate = true;
                } else if (event instanceof Fm9StreamEvent.AttemptStarted as) {
                    boolean retryOrNextPass = this.attempt > 0 || as.pass() > 1;
                    this.pass = as.pass();
                    this.attempt = as.attempt();
                    this.maxAttempts = as.maxAttempts();
                    if (!as.modelLabel().isBlank()) {
                        this.modelLabel = as.modelLabel();
                    }
                    this.firstTokenReceived = false;
                    if (retryOrNextPass) {
                        planParser.reset();
                        thinkingBuf.setLength(0);
                        summaryBuf.setLength(0);
                        draftedActions.clear();
                        appendRaw("\n--- Pass " + as.pass() + " · Attempt " + as.attempt() + " ---\n");
                        if (as.attempt() > 1) {
                            repairLog.add("→ Requesting repair (Attempt " + as.attempt() + "/" + as.maxAttempts() + ")…");
                        }
                    }
                    stageLabel = mode == Fm9StreamViewState.Mode.PLAN
                            ? (retryOrNextPass ? "Waiting for repaired plan…" : "Waiting for model reasoning…")
                            : "Waiting for reply…";
                    immediate = true;
                } else if (event instanceof Fm9StreamEvent.RawToken rt) {
                    String chunk = rt.text();
                    if (chunk.isEmpty()) {
                        return;
                    }
                    boolean wasFirst = !firstTokenReceived;
                    firstTokenReceived = true;
                    charsReceived += chunk.length();
                    appendRaw(chunk);
                    if (mode == Fm9StreamViewState.Mode.PLAN) {
                        Fm9PlanStreamParser.Delta delta = planParser.feed(chunk);
                        if (!delta.thinkingDelta().isEmpty()) {
                            thinkingBuf.append(delta.thinkingDelta());
                        }
                        if (!delta.summaryDelta().isEmpty()) {
                            summaryBuf.append(delta.summaryDelta());
                        }
                        if (!delta.completedActions().isEmpty()) {
                            draftedActions.addAll(delta.completedActions());
                        }
                        if (!draftedActions.isEmpty()) {
                            int n = draftedActions.size();
                            stageLabel = "Streaming plan (" + n + (n == 1 ? " action" : " actions")
                                    + " drafted · " + charsReceived + " chars)…";
                        } else if (thinkingBuf.length() > 0) {
                            stageLabel = "Streaming design rationale (" + charsReceived + " chars)…";
                        } else {
                            stageLabel = "Streaming plan (" + charsReceived + " chars)…";
                        }
                    } else {
                        thinkingBuf.append(chunk);
                        stageLabel = "Streaming reply (" + charsReceived + " chars)…";
                    }
                    immediate = wasFirst;
                } else if (event instanceof Fm9StreamEvent.AttemptRejected ar) {
                    List<String> probs = ar.problems();
                    repairLog.add("↻ Attempt " + ar.attempt() + " rejected (" + probs.size()
                            + (probs.size() == 1 ? " issue):" : " issues):"));
                    int shown = Math.min(6, probs.size());
                    for (int i = 0; i < shown; i++) {
                        repairLog.add("  • " + probs.get(i));
                    }
                    if (probs.size() > shown) {
                        repairLog.add("  • … and " + (probs.size() - shown) + " more");
                    }
                    stageLabel = "Attempt " + ar.attempt() + " rejected — preparing repair…";
                    immediate = true;
                }
            }
            dispatchToEdt(immediate);
        }

        Fm9StreamViewState finish(String finalStage) {
            synchronized (this) {
                finished = true;
                if (finalStage != null && !finalStage.isBlank()) {
                    stageLabel = finalStage;
                }
                long elapsed = Math.max(0L, System.currentTimeMillis() - startedEpochMs);
                return snapshot(false, true, elapsed);
            }
        }

        synchronized Fm9StreamViewState snapshot(boolean active, boolean completed, long elapsedMillis) {
            return new Fm9StreamViewState(
                    active,
                    completed,
                    mode,
                    promptPreview,
                    modelLabel,
                    startedEpochMs,
                    elapsedMillis,
                    stageLabel,
                    pass,
                    attempt,
                    maxAttempts,
                    firstTokenReceived,
                    charsReceived,
                    thinkingBuf.toString(),
                    summaryBuf.toString(),
                    List.copyOf(draftedActions),
                    List.copyOf(repairLog),
                    rawBuf.toString()
            );
        }

        private void appendRaw(String s) {
            int remaining = MAX_RAW_STREAM_CHARS - rawBuf.length();
            if (remaining <= 0) {
                return;
            }
            if (s.length() <= remaining) {
                rawBuf.append(s);
            } else {
                rawBuf.append(s, 0, remaining);
            }
        }

        private void dispatchToEdt(boolean immediate) {
            if (closed) {
                return;
            }
            long now = System.nanoTime();
            long elapsedMs = (now - lastDispatchNanos) / 1_000_000L;
            if (immediate || elapsedMs >= STREAM_COALESCE_MILLIS) {
                lastDispatchNanos = now;
                flushSnapshotToEdt();
                return;
            }
            if (delayedFlushQueued.compareAndSet(false, true)) {
                try {
                    poller.schedule(() -> {
                        delayedFlushQueued.set(false);
                        lastDispatchNanos = System.nanoTime();
                        flushSnapshotToEdt();
                    }, STREAM_COALESCE_MILLIS, TimeUnit.MILLISECONDS);
                } catch (RejectedExecutionException shuttingDown) {
                    delayedFlushQueued.set(false);
                }
            }
        }

        private void flushSnapshotToEdt() {
            Fm9StreamViewState snap;
            synchronized (this) {
                if (finished) {
                    return;
                }
                snap = snapshot(true, false, Math.max(0L, System.currentTimeMillis() - startedEpochMs));
            }
            onEdt(() -> {
                if (!closed && Fm9WorkbenchController.this.activeStream == this) {
                    Fm9WorkbenchController.this.streamViewState = snap;
                    notifyStreamListeners(snap);
                }
            });
        }
    }

    private static void onEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    /**
     * Test helper: waits until the LLM thread, the device worker and the EDT hand-offs between them
     * have run everything queued so far, including follow-up work one stage queues on another.
     */
    public void awaitWorkerIdleForTest() throws Exception {
        for (int round = 0; round < 3; round++) {
            llm.submit(() -> { }).get(15, TimeUnit.SECONDS);
            flushEdtForTest();
            worker.submit(() -> { }).get(15, TimeUnit.SECONDS);
            flushEdtForTest();
        }
    }

    private static void flushEdtForTest() throws Exception {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /**
     * Stops polling and LLM work at once, but lets a device operation that is already running finish
     * (within a grace period): cutting a grid update off half-way would leave the FM9 partly rewired.
     */
    @Override
    public void close() {
        closed = true;
        liveTelemetryEnabled = false;
        sceneProbeEnabled = false;
        synchronized (this) {
            if (telemetryTask != null) {
                telemetryTask.cancel(false);
                telemetryTask = null;
            }
            if (sceneProbeTask != null) {
                sceneProbeTask.cancel(false);
                sceneProbeTask = null;
            }
        }
        performanceAutomation.close();
        parameterArbitrator.close();
        synchronized (pendingMacroWrites) {
            for (ScheduledFuture<?> f : pendingMacroWrites.values()) {
                f.cancel(false);
            }
            pendingMacroWrites.clear();
        }
        if (ownsMusicalSync) {
            musicalSync.close();
        }
        poller.shutdownNow();
        llm.shutdownNow();
        worker.shutdown();
        try {
            if (!worker.awaitTermination(CLOSE_GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
                worker.shutdownNow();
            }
        } catch (InterruptedException ie) {
            worker.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
