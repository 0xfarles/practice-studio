package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.javabot.cp.playhead.PlayheadClock;
import com.studio.events.ActiveChord;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.ConductorTriggerTarget;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

/**
 * Native 48 kHz stereo sample-accurate WAV/FLAC Section Looper (Phase 2).
 *
 * <p>Pre-loads all sections of the active {@link RealLoopTrack} into memory and runs a
 * dedicated high-priority daemon audio pump writing 512-frame ({@code 10.67 ms}) chunks:
 * <ul>
 *   <li><b>Dual-Bus Output Routing:</b> Primary {@code A2A Send} sink stays steady at {@code ~0 dB}
 *       while an optional clock-isolated {@link MonitorBusPumper} feeds independent room speakers/headphones
 *       at {@code -48..0 dB} with 1-click click-free {@code Ghost Mute}.</li>
 *   <li><b>Live Background BPM Time-Stretch:</b> {@link LoopStretchManager} performs padded-wrap
 *       {@code ±15%} time-stretching on a background CPU thread ({@code 0%} GPU), caches across sections,
 *       and swaps atomically on Beat 1 of the next bar with a {@code 20 ms} equal-power crossfade.</li>
 *   <li><b>Sample-Locked Visual Sync:</b> Maps {@link PcmAudioSink#audibleFramePosition()} through
 *       {@link PlayEpoch} records so 60 Hz {@link StudioEvent.BeatTickEvent} and
 *       {@link StudioEvent.ChordChangedEvent} streams lock cleanly across section switches and BPM swaps.</li>
 * </ul>
 *
 * <p><b>Locking invariant:</b> {@code StudioEventBus.publish(...)} and DAC writes are ALWAYS
 * invoked strictly outside {@code synchronized (stateLock)}.
 */
public final class WavSectionLooperEngine implements ConductorTriggerTarget, AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(WavSectionLooperEngine.class);
    public static final int CHUNK_FRAMES = 512;
    public static final int BUFFER_FRAMES = 2048;
    private static final int RAMP_FRAMES = 480; // 10 ms at 48 kHz
    private static final int BOUNDARY_XFADE_FRAMES = 480; // 10 ms
    private static final int CUT_XFADE_FRAMES = 720; // 15 ms
    private static final int TEMPO_SWAP_XFADE_FRAMES = 960; // 20 ms equal-power Beat-1 BPM swap
    private static final int MAX_XFADE_FRAMES = TEMPO_SWAP_XFADE_FRAMES;
    private static final long WRITE_RETRY_SLEEP_MS = 5L;
    private static final long WRITE_STALL_TIMEOUT_NS = 200_000_000L; // ~200 ms without write progress

    private record PlayEpoch(
            long lineFrameStart,
            int sectionIndex,
            int sectionFrameStart,
            int sectionLengthFrames,
            double sectionBpm
    ) {
    }

    private record PendingBpmSwap(
            int sectionIndex,
            double bpm,
            LoadedSectionAudio audio,
            long requestSeq
    ) {
    }

    /**
     * Non-blocking float32 stem tap invoked outside {@code stateLock} on each rendered chunk,
     * preserving full unclipped floating-point headroom before {@code softClip} / PCM16 conversion.
     */
    @FunctionalInterface
    public interface FloatStemTap {
        void onChunk(
                boolean grooveLabLiveBed,
                float[] padOrLoopInterleaved,
                float[] drumsInterleaved,
                int frameCount,
                double beat,
                double bpm
        );
    }

    private final PcmAudioSink sink;
    private final MonitorBusPumper monitorBus;
    private final LoopStretchManager stretchManager;
    private final StudioEventBus bus;
    private final LongSupplier nanoClock;
    private final AudiationController audiation;
    private final Executor pumpEventRelay;
    private final ExecutorService ownedPumpEventExecutor;

    private final Object stateLock = new Object();
    private final Object tempoRequestLock = new Object();
    private final Object playSignal = new Object();
    private final Deque<PlayEpoch> epochs = new ArrayDeque<>();

    private boolean eventsSuppressed = true;
    private boolean preSwellOnQueue;
    private boolean closed;
    private boolean playing;
    private boolean sinkOpen;
    private String requestedAudioDevice;
    private StemMixMode stemMixMode;
    private double gainDb;

    // Track & multi-section buffers (native immutable vs active/stretched)
    private RealLoopTrack loadedTrack;
    private List<LoadedSectionAudio> nativeSections = List.of();
    private LoadedSectionAudio[] activeSections = new LoadedSectionAudio[0];
    private double[] activeSectionBpms = new double[0];
    private PendingBpmSwap pendingActiveSwap;
    private int activeSectionIndex = -1;
    private Integer queuedSectionIndex;
    private boolean queuedPreSwellFired;

    // Tempo & stretch state
    private double targetBpm = 120.0;
    private double activeBpm = 120.0;
    private long tempoRequestSeq;
    private boolean stretching;
    private double lastLiveBpm, lastLiveTarget;
    private String bpmModeName = RealLoopsBpmMode.LOCKED.wireKey();
    private String tempoStatusNote = "";

    // Audio-pump owned frame & DSP state (accessed under stateLock during chunk render)
    private int sectionFramePos;
    private long writtenLineFrames;
    private float curGuitarGain = 1.0f;
    private float curOtherGain = 1.0f;
    private float curMasterGain = 1.0f;
    private final float[] xfadeTail = new float[MAX_XFADE_FRAMES * RealLoopAudioDecoder.CHANNELS];
    private int xfadePos;
    private int xfadeTotal;

    // Edge tracking for 60 Hz UI publisher
    private int lastPublishedSection = Integer.MIN_VALUE;
    private int lastPublishedChordIndex = Integer.MIN_VALUE;
    private int lastPublishedBar = Integer.MIN_VALUE;
    private boolean lastPublishedBlanked;
    private String lastTrackKey = "";

    private volatile FloatStemTap floatStemTap;
    private volatile boolean externalMonitorOwnerActive = false;

    private final Thread pumpThread;

    /** Phase-1 backwards-compatible constructor (single bus, no background time-stretcher). */
    public WavSectionLooperEngine(
            PcmAudioSink sink,
            StudioEventBus bus,
            LongSupplier nanoClock,
            AudiationController sharedAudiation,
            String initialAudioDevice,
            StemMixMode initialStemMix,
            double initialGainDb,
            boolean preSwellOnQueue
    ) {
        this(sink, null, null, bus, nanoClock, sharedAudiation, initialAudioDevice,
                initialStemMix, initialGainDb, preSwellOnQueue, true);
    }

    /** Phase-2 production constructor with optional Dual-Bus Room Monitor and live BPM Time-Stretcher. */
    public WavSectionLooperEngine(
            PcmAudioSink sink,
            MonitorBusPumper monitorBus,
            LoopStretchManager stretchManager,
            StudioEventBus bus,
            LongSupplier nanoClock,
            AudiationController sharedAudiation,
            String initialAudioDevice,
            StemMixMode initialStemMix,
            double initialGainDb,
            boolean preSwellOnQueue
    ) {
        this(sink, monitorBus, stretchManager, bus, nanoClock, sharedAudiation, initialAudioDevice,
                initialStemMix, initialGainDb, preSwellOnQueue, true);
    }

    /** Package-private Phase-1 deterministic constructor for existing unit tests. */
    WavSectionLooperEngine(
            PcmAudioSink sink,
            StudioEventBus bus,
            LongSupplier nanoClock,
            AudiationController sharedAudiation,
            String initialAudioDevice,
            StemMixMode initialStemMix,
            double initialGainDb,
            boolean preSwellOnQueue,
            boolean autoStartPumpThread
    ) {
        this(sink, null, null, bus, nanoClock, sharedAudiation, initialAudioDevice,
                initialStemMix, initialGainDb, preSwellOnQueue, autoStartPumpThread);
    }

    /** Package-private Phase-2 deterministic constructor allowing manual chunk stepping in tests. */
    WavSectionLooperEngine(
            PcmAudioSink sink,
            MonitorBusPumper monitorBus,
            LoopStretchManager stretchManager,
            StudioEventBus bus,
            LongSupplier nanoClock,
            AudiationController sharedAudiation,
            String initialAudioDevice,
            StemMixMode initialStemMix,
            double initialGainDb,
            boolean preSwellOnQueue,
            boolean autoStartPumpThread
    ) {
        this(sink, monitorBus, stretchManager, bus, nanoClock, sharedAudiation, initialAudioDevice,
                initialStemMix, initialGainDb, preSwellOnQueue, autoStartPumpThread, null);
    }

    /**
     * Package-private constructor allowing injectable pump-event relay (outbox) for tests.
     * When {@code pumpEventRelay} is {@code null}, production instances ({@code autoStartPumpThread == true})
     * run a single ordered daemon relay thread ({@code studio-wav-looper-events}), while manual-step test
     * instances default to inline delivery ({@code Runnable::run}).
     */
    WavSectionLooperEngine(
            PcmAudioSink sink,
            MonitorBusPumper monitorBus,
            LoopStretchManager stretchManager,
            StudioEventBus bus,
            LongSupplier nanoClock,
            AudiationController sharedAudiation,
            String initialAudioDevice,
            StemMixMode initialStemMix,
            double initialGainDb,
            boolean preSwellOnQueue,
            boolean autoStartPumpThread,
            Executor pumpEventRelay
    ) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.monitorBus = monitorBus;
        this.stretchManager = stretchManager;
        this.bus = Objects.requireNonNull(bus, "bus");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.audiation = sharedAudiation != null ? sharedAudiation : new AudiationController();
        this.requestedAudioDevice = (initialAudioDevice == null || initialAudioDevice.isBlank())
                ? PcmAudioSink.SYSTEM_DEFAULT_DEVICE
                : initialAudioDevice.strip();
        this.stemMixMode = initialStemMix == null ? StemMixMode.GUITAR_PLUS_KEYS : initialStemMix;
        this.gainDb = Math.clamp(Double.isFinite(initialGainDb) ? initialGainDb : 0.0, -18.0, 6.0);
        this.preSwellOnQueue = preSwellOnQueue;
        this.curMasterGain = dbToLinear(this.gainDb);

        if (pumpEventRelay != null) {
            this.ownedPumpEventExecutor = null;
            this.pumpEventRelay = pumpEventRelay;
        } else if (autoStartPumpThread) {
            ExecutorService relayExec = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "studio-wav-looper-events");
                t.setDaemon(true);
                return t;
            });
            this.ownedPumpEventExecutor = relayExec;
            this.pumpEventRelay = relayExec;
        } else {
            this.ownedPumpEventExecutor = null;
            this.pumpEventRelay = Runnable::run;
        }

        if (this.monitorBus != null) {
            this.monitorBus.setPrimaryDevice(this.requestedAudioDevice);
        }

        if (autoStartPumpThread) {
            this.pumpThread = new Thread(this::pumpLoop, "studio-wav-looper");
            this.pumpThread.setDaemon(true);
            this.pumpThread.setPriority(Math.min(Thread.MAX_PRIORITY, Thread.NORM_PRIORITY + 2));
            this.pumpThread.start();
        } else {
            this.pumpThread = null;
        }
    }

    public void setEventsSuppressed(boolean suppressed) {
        synchronized (stateLock) {
            this.eventsSuppressed = suppressed;
        }
    }

    public boolean isEventsSuppressed() {
        synchronized (stateLock) {
            return eventsSuppressed;
        }
    }

    public boolean isPlaying() {
        synchronized (stateLock) {
            return playing;
        }
    }

    public boolean isLiveBed() {
        synchronized (stateLock) {
            LoadedSectionAudio current = activeLoadedLocked();
            return current != null && current.liveBed() != null;
        }
    }

    public boolean hasLoadedTrack() {
        synchronized (stateLock) {
            return loadedTrack != null && activeSections.length > 0;
        }
    }

    public RealLoopTrack loadedTrack() {
        synchronized (stateLock) {
            return loadedTrack;
        }
    }

    public StemMixMode stemMixMode() {
        synchronized (stateLock) {
            return stemMixMode;
        }
    }

    public double gainDb() {
        synchronized (stateLock) {
            return gainDb;
        }
    }

    public String audioDevice() {
        synchronized (stateLock) {
            return sinkOpen ? sink.activeDeviceName() : requestedAudioDevice;
        }
    }

    public List<String> listOutputDevices() {
        return sink.listOutputDevices();
    }

    public int activeSectionIndex() {
        synchronized (stateLock) {
            return activeSectionIndex;
        }
    }

    public Integer queuedSectionIndex() {
        synchronized (stateLock) {
            return queuedSectionIndex;
        }
    }

    public List<JamSectionSummary> arrangementSummaries() {
        synchronized (stateLock) {
            return loadedTrack == null ? List.of() : loadedTrack.allSectionSummaries();
        }
    }

    public String arrangementTitle() {
        synchronized (stateLock) {
            return loadedTrack == null ? "" : loadedTrack.title();
        }
    }

    public int currentBpm() {
        synchronized (stateLock) {
            return loadedTrack == null ? 120 : (int) Math.round(activeBpm);
        }
    }

    public double nativeBpm() {
        synchronized (stateLock) {
            return loadedTrack == null ? 120.0 : loadedTrack.bpm();
        }
    }

    public double activeBpm() {
        synchronized (stateLock) {
            return activeBpm;
        }
    }

    public double targetBpm() {
        synchronized (stateLock) {
            return targetBpm;
        }
    }

    public boolean isStretching() {
        synchronized (stateLock) {
            return stretching;
        }
    }

    public String stretcherBackendName() {
        return stretchManager != null ? stretchManager.backendName() : "off";
    }

    public boolean isPreSwellOnQueue() {
        synchronized (stateLock) {
            return preSwellOnQueue;
        }
    }

    // --------------------------------------------------------- Dual-Bus Monitor

    public String monitorDevice() {
        return monitorBus == null ? "" : monitorBus.requestedDevice();
    }

    public double monitorGainDb() {
        return monitorBus == null ? -12.0 : monitorBus.gainDb();
    }

    public boolean isMonitorMuted() {
        return monitorBus != null && monitorBus.isMuted();
    }

    public boolean isMonitorActive() {
        return monitorBus != null && monitorBus.isActive();
    }

    public String monitorStatusNote() {
        return monitorBus == null ? "" : monitorBus.statusNote();
    }

    public void setMonitorDevice(String deviceName) {
        if (monitorBus == null) {
            return;
        }
        monitorBus.setPrimaryDevice(audioDevice());
        monitorBus.setDevice(deviceName);
        publishIfActive(buildMonitorEvent(nanoClock.getAsLong()));
    }

    public void setMonitorGainDb(double monitorGainDb) {
        if (monitorBus == null) {
            return;
        }
        monitorBus.setGainDb(monitorGainDb);
        publishIfActive(buildMonitorEvent(nanoClock.getAsLong()));
    }

    public void setMonitorMuted(boolean muted) {
        if (monitorBus == null) {
            return;
        }
        monitorBus.setMuted(muted);
        publishIfActive(buildMonitorEvent(nanoClock.getAsLong()));
    }

    public void toggleMonitorMuted() {
        if (monitorBus == null) {
            return;
        }
        monitorBus.setMuted(!monitorBus.isMuted());
        publishIfActive(buildMonitorEvent(nanoClock.getAsLong()));
    }

    // --------------------------------------------------------- Live BPM Stretch

    /**
     * Requests a live tempo shift (clamped safely to {@code nativeBpm ± 15%}, {@code 0.5 BPM} steps).
     * Stretches the active section first on a background CPU thread and swaps atomically on Beat 1
     * of the next bar; pre-stretches all remaining sections into the LRU cache right after.
     */
    public double requestTargetBpm(double requestedBpm) {
        StudioEvent.LoopTempoStateEvent disabledEv = null;
        double finalTarget;
        long now = nanoClock.getAsLong();

        synchronized (tempoRequestLock) {
            RealLoopTrack track;
            List<LoadedSectionAudio> natives;
            int curSec;
            double clamped;
            long reqSeq;

            synchronized (stateLock) {
                if (loadedTrack == null || nativeSections.isEmpty()) {
                    return 120.0;
                }
                if (isLiveBed()) return targetBpm; // The renderer owns tempo and pitch.
                track = loadedTrack;
                natives = nativeSections;
                curSec = Math.max(0, activeSectionIndex);
                clamped = PaddedWrapStretcher.clampAndQuantizeBpm(track.bpm(), requestedBpm);
                reqSeq = ++this.tempoRequestSeq;
                if (stretchManager == null) {
                    this.stretching = false;
                    this.tempoStatusNote = "Time-stretcher disabled";
                    clamped = track.bpm();
                    this.targetBpm = track.bpm();
                    disabledEv = buildTempoEventLocked(now);
                } else {
                    this.targetBpm = clamped;
                }
            }

            finalTarget = clamped;
            if (stretchManager != null) {
                String trackId = track.id();
                long requestId = reqSeq;
                stretchManager.requestTrackStretch(track, natives, curSec, finalTarget, new LoopStretchManager.StretchCallback() {
                    @Override
                    public void onSectionReady(int sectionIndex, double readyBpm, LoadedSectionAudio audio, boolean activeFlag) {
                        handleStretchedSectionReady(trackId, requestId, sectionIndex, readyBpm, audio);
                    }

                    @Override
                    public void onStretchingChanged(boolean isStretching, double reqBpm, String errorMessage) {
                        StudioEvent.LoopTempoStateEvent ev;
                        long ts = nanoClock.getAsLong();
                        synchronized (stateLock) {
                            if (loadedTrack == null || !trackId.equals(loadedTrack.id()) || requestId != tempoRequestSeq) {
                                return;
                            }
                            stretching = isStretching;
                            if (errorMessage != null && !errorMessage.isBlank()) {
                                tempoStatusNote = errorMessage;
                            } else if (!isStretching && tempoStatusNote.startsWith("Stretch error")) {
                                tempoStatusNote = "";
                            }
                            ev = buildTempoEventLocked(ts);
                        }
                        publishIfActive(ev);
                    }
                });
            }
        }

        if (disabledEv != null) {
            publishIfActive(disabledEv);
        }
        return finalTarget;
    }

    public double resetToNativeBpm() {
        double nat = nativeBpm();
        return requestTargetBpm(nat);
    }

    /** Updates displayed BPM mode / status badge from {@code RealLoopsTempoConductor}. */
    public void setBpmModeStatus(String bpmModeKey, String statusNote) {
        StudioEvent.LoopTempoStateEvent ev;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            if (bpmModeKey != null && !bpmModeKey.isBlank()) {
                this.bpmModeName = bpmModeKey;
            }
            this.tempoStatusNote = statusNote == null ? "" : statusNote;
            ev = buildTempoEventLocked(now);
        }
        publishIfActive(ev);
    }

    /** Waits for any queued background stretches to settle (used by deterministic tests). */
    public void awaitStretchIdle() {
        if (stretchManager != null) {
            stretchManager.awaitIdle();
        }
    }

    private void handleStretchedSectionReady(
            String trackId,
            long requestId,
            int sectionIndex,
            double readyBpm,
            LoadedSectionAudio audio
    ) {
        StudioEvent.LoopTempoStateEvent tempoEv = null;
        StudioEvent.TransportStateEvent transEv = null;
        long now = nanoClock.getAsLong();

        synchronized (stateLock) {
            if (closed || loadedTrack == null || !trackId.equals(loadedTrack.id())) {
                return;
            }
            if (requestId != tempoRequestSeq) {
                return;
            }
            if (sectionIndex < 0 || sectionIndex >= activeSections.length) {
                return;
            }
            if (Math.abs(targetBpm - readyBpm) > 0.1) {
                return;
            }

            if (sectionIndex != activeSectionIndex) {
                // Non-playing section: install immediately so future Beat-1 section switch is already stretched!
                activeSections[sectionIndex] = audio;
                activeSectionBpms[sectionIndex] = readyBpm;
                return;
            }

            // Active section is already using this exact buffer
            if (activeSections[sectionIndex] == audio && Math.abs(activeBpm - readyBpm) < 0.05) {
                pendingActiveSwap = null;
                tempoEv = buildTempoEventLocked(now);
            } else if (!playing) {
                // Stopped: install immediately and rescale position proportionally
                int oldFrames = Math.max(1, activeSections[sectionIndex].frameCount());
                activeSections[sectionIndex] = audio;
                activeSectionBpms[sectionIndex] = readyBpm;
                activeBpm = readyBpm;
                pendingActiveSwap = null;
                sectionFramePos = Math.clamp(
                        (int) Math.round(sectionFramePos * (audio.frameCount() / (double) oldFrames)),
                        0, audio.frameCount() - 1);
                tempoEv = buildTempoEventLocked(now);
                transEv = buildTransportEventLocked(false, "Ready", now);
            } else {
                // Playing: stage atomic Beat-1 next-bar swap!
                pendingActiveSwap = new PendingBpmSwap(sectionIndex, readyBpm, audio, requestId);
                tempoEv = buildTempoEventLocked(now);
            }
        }

        if (tempoEv != null) {
            publishIfActive(tempoEv);
        }
        if (transEv != null) {
            publishIfActive(transEv);
        }
    }

    // --------------------------------------------------------- Loading Tracks

    /**
     * Decodes all section stems for {@code track} (call off-EDT for large WAV/FLACs),
     * installs Section 0 as active, emits initial conductor/chord events, and optionally starts playback.
     */
    public void loadTrack(RealLoopTrack track, boolean autoPlay) throws IOException {
        loadTrack(track, autoPlay, 0);
    }

    /** Decodes and loads {@code track} directly at {@code initialSectionIndex} with a single section event. */
    public void loadTrack(RealLoopTrack track, boolean autoPlay, int initialSectionIndex) throws IOException {
        Objects.requireNonNull(track, "track");
        List<LoadedSectionAudio> decoded = RealLoopAudioDecoder.decodeTrack(track);
        loadPreDecodedTrack(track, decoded, autoPlay, initialSectionIndex);
    }

    /** Installs already-decoded section buffers at Section 0 (used internally and by unit tests). */
    public void loadPreDecodedTrack(
            RealLoopTrack track,
            List<LoadedSectionAudio> decodedSections,
            boolean autoPlay
    ) throws IOException {
        loadPreDecodedTrack(track, decodedSections, autoPlay, 0);
    }

    /** Installs already-decoded section buffers directly at {@code initialSectionIndex} (one SectionChangedEvent). */
    public void loadPreDecodedTrack(
            RealLoopTrack track,
            List<LoadedSectionAudio> decodedSections,
            boolean autoPlay,
            int initialSectionIndex
    ) throws IOException {
        Objects.requireNonNull(track, "track");
        Objects.requireNonNull(decodedSections, "decodedSections");
        if (decodedSections.isEmpty()) {
            throw new IllegalArgumentException("Track has no decoded sections");
        }
        if (decodedSections.stream().anyMatch(section -> section.liveBed() != null)
                && (decodedSections.size() != 1 || track.sections().size() != 1)) {
            throw new IllegalArgumentException("A live bed owns a single continuous section");
        }
        int startIdx = Math.clamp(initialSectionIndex, 0, decodedSections.size() - 1);

        pauseSinkLocked(true);

        long now = nanoClock.getAsLong();
        StudioEvent.ArrangementLoadedEvent arrEv;
        StudioEvent.SectionChangedEvent secEv;
        StudioEvent.ChordChangedEvent chordEv;
        StudioEvent.TransportStateEvent transEv;
        StudioEvent.HarmonicEngineChangedEvent engEv;
        StudioEvent.LoopTempoStateEvent tempoEv;
        StudioEvent.MonitorBusChangedEvent monEv;

        synchronized (tempoRequestLock) {
            if (stretchManager != null) {
                stretchManager.onTrackLoaded(track.id());
            }
            synchronized (stateLock) {
                this.loadedTrack = track;
                this.nativeSections = List.copyOf(decodedSections);
                this.activeSections = decodedSections.toArray(new LoadedSectionAudio[0]);
                this.activeSectionBpms = new double[decodedSections.size()];
                Arrays.fill(this.activeSectionBpms, track.bpm());
                this.pendingActiveSwap = null;
                this.tempoRequestSeq++;
                this.targetBpm = track.bpm();
                this.activeBpm = track.bpm();
                this.stretching = false;
                this.tempoStatusNote = "";

                this.activeSectionIndex = startIdx;
                this.queuedSectionIndex = null;
                this.queuedPreSwellFired = false;
                this.sectionFramePos = 0;
                this.xfadeTotal = 0;
                this.xfadePos = 0;
                this.epochs.clear();

                LoadedSectionAudio initial = activeSections[startIdx];
                if (initial.liveBed() != null) {
                    initial.liveBed().rewind();
                    activeBpm = initial.liveBed().bpm();
                    targetBpm = initial.liveBed().targetBpm();
                }
                lastLiveBpm = activeBpm;
                lastLiveTarget = targetBpm;
                this.stemMixMode = track.defaultStemMix().resolveAvailable(
                        initial.guitarPcm() != null && !initial.section().singleBed(),
                        initial.otherPcm() != null);
                this.curGuitarGain = targetGuitarGainLocked(initial);
                this.curOtherGain = targetOtherGainLocked(initial);
                this.curMasterGain = dbToLinear(this.gainDb);

                this.lastTrackKey = track.id() + ":" + track.sections().size();
                this.lastPublishedSection = startIdx;
                this.lastPublishedChordIndex = 0;
                this.lastPublishedBar = 0;
                this.lastPublishedBlanked = audiation.isBlanked();

                JamSectionSummary initialSum = track.toSectionSummary(initial.section());
                arrEv = new StudioEvent.ArrangementLoadedEvent(
                        track.title(), track.allSectionSummaries(), startIdx, now);
                secEv = new StudioEvent.SectionChangedEvent(-1, startIdx, initialSum, true, false, now);
                chordEv = buildChordEventLocked(startIdx, 0, lastPublishedBlanked, now);
                engEv = buildEngineChangedEventLocked(now);
                tempoEv = buildTempoEventLocked(now);
                transEv = buildTransportEventLocked(autoPlay, "Ready (" + track.stemSummary() + ")", now);
            }
        }
        monEv = buildMonitorEvent(now);

        publishIfActive(engEv);
        publishIfActive(tempoEv);
        publishIfActive(monEv);
        publishIfActive(arrEv);
        publishIfActive(secEv);
        if (chordEv != null) {
            publishIfActive(chordEv);
        }
        if (autoPlay) {
            play();
        } else {
            publishIfActive(transEv);
        }
    }

    // --------------------------------------------------- Live Mix & Device API

    /** Registers or clears the unclipped float32 stem tap feeding {@code studio-mixer}. */
    public void setFloatStemTap(FloatStemTap tap) {
        this.floatStemTap = tap;
    }

    /**
     * Marks whether an explicitly armed external Room Monitor (such as {@code Studio Mixer}'s
     * FFM Room Monitor) has taken ownership of headphone/speaker monitoring. When {@code false}
     * (the default), Practice Studio's built-in {@link MonitorBusPumper} remains active.
     */
    public void setExternalMonitorOwnerActive(boolean active) {
        this.externalMonitorOwnerActive = active;
    }

    public boolean isExternalMonitorOwnerActive() {
        return externalMonitorOwnerActive;
    }

    public void setStemMixMode(StemMixMode mode) {
        if (mode == null) {
            return;
        }
        StudioEvent.StemMixChangedEvent ev;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            LoadedSectionAudio active = activeLoadedLocked();
            if (active != null) {
                this.stemMixMode = mode.resolveAvailable(
                        active.guitarPcm() != null && !active.section().singleBed(),
                        active.otherPcm() != null);
            } else {
                this.stemMixMode = mode;
            }
            ev = new StudioEvent.StemMixChangedEvent(
                    this.stemMixMode.wireKey(), this.gainDb, audioDeviceLocked(), now);
        }
        publishIfActive(ev);
    }

    public void setGainDb(double gainDb) {
        double clamped = Math.clamp(Double.isFinite(gainDb) ? gainDb : 0.0, -18.0, 6.0);
        StudioEvent.StemMixChangedEvent ev;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            this.gainDb = clamped;
            ev = new StudioEvent.StemMixChangedEvent(
                    this.stemMixMode.wireKey(), this.gainDb, audioDeviceLocked(), now);
        }
        publishIfActive(ev);
    }

    /** Changes primary A2A Send audio output device live (reopens sink cleanly preserving position). */
    public void setAudioDevice(String deviceName) throws IOException {
        String normalized = (deviceName == null || deviceName.isBlank())
                ? PcmAudioSink.SYSTEM_DEFAULT_DEVICE
                : deviceName.strip();
        boolean wasPlaying;
        synchronized (stateLock) {
            this.requestedAudioDevice = normalized;
            wasPlaying = this.playing;
        }
        if (wasPlaying) {
            stopInternal(false);
            synchronized (stateLock) {
                if (sinkOpen) {
                    sink.close();
                    sinkOpen = false;
                }
            }
            if (monitorBus != null) {
                monitorBus.setPrimaryDevice(normalized);
            }
            play();
        } else {
            synchronized (stateLock) {
                if (sinkOpen) {
                    sink.close();
                    sinkOpen = false;
                }
            }
            if (monitorBus != null) {
                monitorBus.setPrimaryDevice(normalized);
            }
        }
        long now = nanoClock.getAsLong();
        StudioEvent.StemMixChangedEvent ev;
        synchronized (stateLock) {
            ev = new StudioEvent.StemMixChangedEvent(
                    this.stemMixMode.wireKey(), this.gainDb, audioDeviceLocked(), now);
        }
        publishIfActive(ev);
        if (monitorBus != null) {
            publishIfActive(buildMonitorEvent(now));
        }
    }

    // ------------------------------------------------------ Transport Controls

    public void play() {
        long now = nanoClock.getAsLong();
        StudioEvent.TransportStateEvent transEv = null;
        StudioEvent.TransportStateEvent openFailedEv = null;
        String resolvedPrimary = null;
        boolean startedNow = false;
        synchronized (stateLock) {
            if (closed || loadedTrack == null || activeSections.length == 0 || activeSectionIndex < 0) {
                return;
            }
            if (!sinkOpen) {
                try {
                    sink.open(requestedAudioDevice, RealLoopAudioDecoder.SAMPLE_RATE,
                            RealLoopAudioDecoder.CHANNELS, BUFFER_FRAMES);
                    sinkOpen = true;
                    writtenLineFrames = 0L;
                    epochs.clear();
                } catch (IOException e) {
                    LOG.error("Failed to open Real Loops audio output '{}': {}", requestedAudioDevice, e.getMessage());
                    openFailedEv = buildTransportEventLocked(false, "Audio output error: " + e.getMessage(), now);
                }
            }
            if (openFailedEv == null) {
                resolvedPrimary = sink.activeDeviceName();
                if (!playing) {
                    // Flush stale bytes written after last stop (B4) and rebase to running line counter (B1)
                    sink.flush();
                    writtenLineFrames = sink.audibleFramePosition();
                    epochs.clear();
                    sink.start();
                    playing = true;
                    startedNow = true;
                    LoadedSectionAudio active = activeSections[activeSectionIndex];
                    recordEpochLocked(writtenLineFrames, activeSectionIndex, sectionFramePos,
                            active.frameCount(), activeSectionBpms[activeSectionIndex]);
                }
                transEv = buildTransportEventLocked(true, "Playing (" + resolvedPrimary + ")", now);
            }
        }
        if (openFailedEv != null) {
            publishIfActive(openFailedEv);
            return;
        }
        if (monitorBus != null) {
            monitorBus.setPrimaryDevice(resolvedPrimary);
            if (startedNow) {
                monitorBus.startPlayback();
            }
        }
        synchronized (playSignal) {
            playSignal.notifyAll();
        }
        publishIfActive(transEv);
        if (monitorBus != null) {
            publishIfActive(buildMonitorEvent(now));
        }
        pollPlayheadTick();
    }

    public void playFromStart() {
        synchronized (stateLock) {
            if (activeSections.length == 0 || activeSectionIndex < 0) {
                return;
            }
            var live = activeSections[activeSectionIndex].liveBed();
            if (live != null) live.rewind();
            sectionFramePos = 0;
            xfadeTotal = 0;
            xfadePos = 0;
            if (sinkOpen) {
                sink.flush();
                writtenLineFrames = sink.audibleFramePosition();
                epochs.clear();
                LoadedSectionAudio active = activeSections[activeSectionIndex];
                recordEpochLocked(writtenLineFrames, activeSectionIndex, 0,
                        active.frameCount(), activeSectionBpms[activeSectionIndex]);
            }
        }
        if (monitorBus != null) {
            monitorBus.fadeOutFlushAndPrefill();
        }
        play();
    }

    public void stop() {
        stopInternal(true);
    }

    private void stopInternal(boolean clearQueue) {
        long now = nanoClock.getAsLong();
        StudioEvent.SectionQueuedEvent clearedEv = null;
        StudioEvent.TransportStateEvent transEv;
        synchronized (stateLock) {
            playing = false;
            if (clearQueue && queuedSectionIndex != null) {
                queuedSectionIndex = null;
                queuedPreSwellFired = false;
                clearedEv = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
            }
            if (sinkOpen) {
                sink.stop();
                sink.flush();
                writtenLineFrames = sink.audibleFramePosition();
                epochs.clear();
            }
            transEv = buildTransportEventLocked(false, "Ready", now);
        }
        if (monitorBus != null) {
            monitorBus.stopPlayback();
        }
        if (clearedEv != null) {
            publishIfActive(clearedEv);
        }
        publishIfActive(transEv);
        pollPlayheadTick();
    }

    public void syncPlayheadToTop() {
        synchronized (stateLock) {
            if (activeSectionIndex < 0 || activeSectionIndex >= activeSections.length) {
                return;
            }
            LoadedSectionAudio active = activeSections[activeSectionIndex];
            if (active.liveBed() != null) active.liveBed().rewind();
            else captureDryCrossfadeTailLocked(active, sectionFramePos, BOUNDARY_XFADE_FRAMES);
            sectionFramePos = 0;
            recordEpochLocked(writtenLineFrames, activeSectionIndex, 0,
                    active.frameCount(), activeSectionBpms[activeSectionIndex]);
        }
        if (monitorBus != null) {
            monitorBus.fadeOutFlushAndPrefill();
        }
        pollPlayheadTick();
    }

    public void nudgePlayheadBeats(int deltaBeats) {
        synchronized (stateLock) {
            if (loadedTrack == null || activeSectionIndex < 0 || activeSectionIndex >= activeSections.length) {
                return;
            }
            LoadedSectionAudio active = activeSections[activeSectionIndex];
            if (active.liveBed() != null) return;
            int totalBeats = active.section().bars() * loadedTrack.beatsPerBar();
            double framesPerBeat = active.frameCount() / (double) Math.max(1, totalBeats);
            int deltaFrames = (int) Math.round(deltaBeats * framesPerBeat);
            captureDryCrossfadeTailLocked(active, sectionFramePos, BOUNDARY_XFADE_FRAMES);
            sectionFramePos = Math.floorMod(sectionFramePos + deltaFrames, active.frameCount());
            recordEpochLocked(writtenLineFrames, activeSectionIndex, sectionFramePos,
                    active.frameCount(), activeSectionBpms[activeSectionIndex]);
        }
        if (monitorBus != null) {
            monitorBus.fadeOutFlushAndPrefill();
        }
        pollPlayheadTick();
    }

    // ----------------------------------------- ConductorTriggerTarget (Queueing)

    @Override
    public void queueSection(int sectionIndex) {
        boolean immediateSwitch = false;
        StudioEvent.SectionQueuedEvent queuedEv = null;
        StudioEvent.ChordChangedEvent refreshedChordEv = null;
        long now = nanoClock.getAsLong();

        synchronized (stateLock) {
            if (loadedTrack == null || sectionIndex < 0 || sectionIndex >= activeSections.length || isLiveBed()) {
                return;
            }
            if (!playing) {
                immediateSwitch = true;
            } else if (Objects.equals(queuedSectionIndex, sectionIndex)) {
                queuedSectionIndex = null;
                queuedPreSwellFired = false;
                queuedEv = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
                refreshedChordEv = refreshFinalChordLookaheadLocked(now);
            } else if (sectionIndex == activeSectionIndex) {
                if (queuedSectionIndex != null) {
                    queuedSectionIndex = null;
                    queuedPreSwellFired = false;
                    queuedEv = new StudioEvent.SectionQueuedEvent(
                            activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
                    refreshedChordEv = refreshFinalChordLookaheadLocked(now);
                }
            } else {
                queuedSectionIndex = sectionIndex;
                queuedPreSwellFired = preSwellOnQueue;
                LoadedSectionAudio cur = activeSections[activeSectionIndex];
                int totalBeats = cur.section().bars() * loadedTrack.beatsPerBar();
                double framesPerBeat = cur.frameCount() / (double) Math.max(1, totalBeats);
                long audLine = sinkOpen ? sink.audibleFramePosition() : 0L;
                PlayEpoch audEp = sinkOpen ? activeAudibleEpochLocked(audLine) : null;
                int audFrame = audibleSectionFrameLocked(audEp, audLine);
                double beatsRem = Math.max(0.0, (cur.frameCount() - audFrame) / framesPerBeat);
                queuedEv = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex,
                        sectionIndex,
                        loadedTrack.toSectionSummary(activeSections[sectionIndex].section()),
                        beatsRem,
                        preSwellOnQueue,
                        now
                );
                refreshedChordEv = refreshFinalChordLookaheadLocked(now);
            }
        }

        if (immediateSwitch) {
            switchSectionNow(sectionIndex);
        } else {
            if (queuedEv != null) {
                publishIfActive(queuedEv);
            }
            if (refreshedChordEv != null) {
                publishIfActive(refreshedChordEv);
            }
        }
    }

    @Override
    public void queueNextSection() {
        int next;
        synchronized (stateLock) {
            if (activeSections.length <= 1) {
                return;
            }
            int base = queuedSectionIndex != null ? queuedSectionIndex : Math.max(0, activeSectionIndex);
            next = (base + 1) % activeSections.length;
        }
        queueSection(next);
    }

    @Override
    public void queuePrevSection() {
        int prev;
        synchronized (stateLock) {
            if (activeSections.length <= 1) {
                return;
            }
            int base = queuedSectionIndex != null ? queuedSectionIndex : Math.max(0, activeSectionIndex);
            prev = Math.floorMod(base - 1, activeSections.length);
        }
        queueSection(prev);
    }

    @Override
    public void cancelQueuedSection() {
        StudioEvent.SectionQueuedEvent cancelEv = null;
        StudioEvent.ChordChangedEvent refreshedChordEv = null;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            if (queuedSectionIndex != null) {
                queuedSectionIndex = null;
                queuedPreSwellFired = false;
                cancelEv = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
                refreshedChordEv = refreshFinalChordLookaheadLocked(now);
            }
        }
        if (cancelEv != null) {
            publishIfActive(cancelEv);
        }
        if (refreshedChordEv != null) {
            publishIfActive(refreshedChordEv);
        }
    }

    @Override
    public void switchSectionNow(int sectionIndex) {
        long now = nanoClock.getAsLong();
        StudioEvent.SectionChangedEvent secEv;
        StudioEvent.ChordChangedEvent chordEv;
        StudioEvent.HarmonicEngineChangedEvent engEv;
        StudioEvent.LoopTempoStateEvent tempoEv;
        synchronized (stateLock) {
            if (loadedTrack == null || sectionIndex < 0 || sectionIndex >= activeSections.length || isLiveBed()) {
                return;
            }
            int prevIdx = activeSectionIndex;
            if (playing && prevIdx >= 0 && prevIdx < activeSections.length) {
                captureDryCrossfadeTailLocked(activeSections[prevIdx], sectionFramePos, CUT_XFADE_FRAMES);
            }
            installAndClearPendingSwapLocked();
            activeSectionIndex = sectionIndex;
            queuedSectionIndex = null;
            queuedPreSwellFired = false;
            sectionFramePos = 0;

            LoadedSectionAudio next = activeSections[sectionIndex];
            activeBpm = activeSectionBpms[sectionIndex];
            this.stemMixMode = this.stemMixMode.resolveAvailable(
                    next.guitarPcm() != null && !next.section().singleBed(),
                    next.otherPcm() != null);
            if (playing) {
                recordEpochLocked(writtenLineFrames, sectionIndex, 0, next.frameCount(), activeBpm);
            } else {
                epochs.clear();
            }
            lastPublishedSection = sectionIndex;
            lastPublishedChordIndex = 0;
            lastPublishedBar = 0;
            lastPublishedBlanked = audiation.isBlanked();
            secEv = new StudioEvent.SectionChangedEvent(
                    prevIdx, sectionIndex, loadedTrack.toSectionSummary(next.section()), true, false, now);
            chordEv = buildChordEventLocked(sectionIndex, 0, lastPublishedBlanked, now);
            engEv = buildEngineChangedEventLocked(now);
            tempoEv = buildTempoEventLocked(now);
        }
        publishIfActive(engEv);
        publishIfActive(tempoEv);
        publishIfActive(secEv);
        if (chordEv != null) {
            publishIfActive(chordEv);
        }
        pollPlayheadTick();
    }

    @Override
    public void toggleGhostAnchor() {
        // In Real Loops mode, Ghost Anchor (Alt+G) toggles Room Monitor Ghost Mute while A2A Send stays hot!
        toggleMonitorMuted();
    }

    @Override
    public void setPreSwellOnQueue(boolean enabled) {
        synchronized (stateLock) {
            this.preSwellOnQueue = enabled;
        }
    }

    /** Returns immutable active chords for the currently active section. */
    public List<ActiveChord> activeChords() {
        synchronized (stateLock) {
            LoadedSectionAudio active = activeLoadedLocked();
            if (active == null) {
                return List.of();
            }
            return active.section().chords().stream().map(RealLoopChord::activeChord).toList();
        }
    }

    /** Re-emits full current state onto {@link StudioEventBus} when returning to Real Loops mode. */
    public void reemitCurrentState() {
        long now = nanoClock.getAsLong();
        StudioEvent.HarmonicEngineChangedEvent engEv = null;
        StudioEvent.LoopTempoStateEvent tempoEv = null;
        StudioEvent.ArrangementLoadedEvent arrEv = null;
        StudioEvent.ChordChangedEvent chordEv = null;
        StudioEvent.TransportStateEvent transEv;
        synchronized (stateLock) {
            if (loadedTrack != null && activeSectionIndex >= 0 && activeSectionIndex < activeSections.length) {
                engEv = buildEngineChangedEventLocked(now);
                tempoEv = buildTempoEventLocked(now);
                arrEv = new StudioEvent.ArrangementLoadedEvent(
                        loadedTrack.title(), loadedTrack.allSectionSummaries(), activeSectionIndex, now);
                int chordIdx = Math.max(0, lastPublishedChordIndex);
                chordEv = buildChordEventLocked(activeSectionIndex, chordIdx, audiation.isBlanked(), now);
                transEv = buildTransportEventLocked(playing, playing ? "Playing" : "Ready", now);
            } else {
                transEv = buildTransportEventLocked(false, "No Real Loop loaded", now);
            }
        }
        if (engEv != null) {
            publishIfActive(engEv);
        }
        if (tempoEv != null) {
            publishIfActive(tempoEv);
        }
        publishIfActive(buildMonitorEvent(now));
        if (arrEv != null) {
            publishIfActive(arrEv);
        }
        if (chordEv != null) {
            publishIfActive(chordEv);
        }
        publishIfActive(transEv);
    }

    // --------------------------------------------------- 60 Hz UI Playhead Tick

    public void pollPlayheadTick() {
        StudioEvent.LoopTempoStateEvent liveTempo = null;
        long now = nanoClock.getAsLong();
        StudioEvent.BeatTickEvent beatEv = null;
        StudioEvent.AudiationVisibilityEvent audEv = null;
        StudioEvent.ChordChangedEvent chordEv = null;

        synchronized (stateLock) {
            if (eventsSuppressed || loadedTrack == null || activeSectionIndex < 0
                    || activeSectionIndex >= activeSections.length) {
                return;
            }
            long audLine = (playing && sinkOpen) ? sink.audibleFramePosition() : 0L;
            PlayEpoch ep = (playing && sinkOpen) ? activeAudibleEpochLocked(audLine) : null;
            int audSecIdx = ep != null ? ep.sectionIndex() : activeSectionIndex;
            if (audSecIdx < 0 || audSecIdx >= activeSections.length) {
                audSecIdx = activeSectionIndex;
            }
            LoadedSectionAudio secAudio = activeSections[audSecIdx];
            RealLoopSection sec = secAudio.section();
            int bpb = Math.max(1, loadedTrack.beatsPerBar());
            int totalBeats = Math.max(1, sec.bars() * bpb);
            int epochLen = (ep != null && ep.sectionLengthFrames() > 0)
                    ? ep.sectionLengthFrames() : secAudio.frameCount();
            double framesPerBeat = epochLen / (double) totalBeats;
            double audibleBpm = (ep != null && ep.sectionBpm() > 0.0) ? ep.sectionBpm() : activeBpm;

            int audFrame = audibleSectionFrameLocked(ep, audLine);
            double curBeat = Math.max(0.0, Math.min(totalBeats - 1e-6, audFrame / framesPerBeat));
            if (secAudio.liveBed() != null) {
                // The renderer is ahead of the speaker by the buffered frames. Approximate their
                // duration in beats at the current fractional tempo, including during a slow walk.
                long ahead = playing && sinkOpen ? Math.max(0L, writtenLineFrames - audLine) : 0L;
                audibleBpm = activeBpm;
                double queuedBeats = ahead * audibleBpm / (60.0 * RealLoopAudioDecoder.SAMPLE_RATE);
                curBeat = Math.max(0, secAudio.liveBed().beat() - queuedBeats) % totalBeats;
                if (targetBpm != lastLiveTarget || Math.abs(activeBpm - lastLiveBpm) >= 0.05
                        || (activeBpm == targetBpm && activeBpm != lastLiveBpm)) {
                    lastLiveBpm = activeBpm;
                    lastLiveTarget = targetBpm;
                    liveTempo = buildTempoEventLocked(now);
                }
            }
            int wholeBeats = (int) Math.floor(curBeat);
            int barIndex = wholeBeats / bpb;
            int beatInBar = wholeBeats % bpb;
            double beatFrac = curBeat - wholeBeats;

            double posTicks = curBeat * PlayheadClock.TICKS_PER_BEAT;
            int loopTicks = totalBeats * PlayheadClock.TICKS_PER_BEAT;

            int chordIdx = chordIndexAtBeat(sec, bpb, curBeat);
            double beatsUntilChange = beatsUntilNextChord(sec, bpb, totalBeats, curBeat, chordIdx);

            beatEv = new StudioEvent.BeatTickEvent(
                    posTicks,
                    loopTicks,
                    barIndex,
                    beatInBar,
                    beatFrac,
                    beatsUntilChange,
                    (int) Math.round(audibleBpm),
                    playing,
                    false,
                    now
            );

            if (barIndex != lastPublishedBar || audSecIdx != lastPublishedSection) {
                lastPublishedBar = barIndex;
                audEv = audiation.onBar(barIndex, now);
            }

            boolean blanked = audiation.isBlanked();
            if (!sec.chords().isEmpty()) {
                String trackKey = loadedTrack.id() + ":" + audSecIdx;
                if (chordIdx != lastPublishedChordIndex
                        || audSecIdx != lastPublishedSection
                        || blanked != lastPublishedBlanked
                        || !trackKey.equals(lastTrackKey)) {
                    lastPublishedSection = audSecIdx;
                    lastPublishedChordIndex = chordIdx;
                    lastPublishedBlanked = blanked;
                    lastTrackKey = trackKey;
                    chordEv = buildChordEventLocked(audSecIdx, chordIdx, blanked, now);
                }
            }
        }

        if (liveTempo != null) publishIfActive(liveTempo);
        if (audEv != null) {
            publishIfActive(audEv);
        }
        if (chordEv != null) {
            publishIfActive(chordEv);
        }
        if (beatEv != null) {
            publishIfActive(beatEv);
        }
    }

    // --------------------------------------------------- Audio Pump & Rendering

    private void pumpLoop() {
        byte[] pcmBuf = new byte[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS * 2];
        float[] dryMonitorBuf = new float[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS];
        float[] padScratch = new float[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS];
        float[] drumScratch = new float[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS];
        while (true) {
            synchronized (playSignal) {
                while (!closed && !playing) {
                    try {
                        playSignal.wait(100L);
                    } catch (InterruptedException e) {
                        if (closed) {
                            return;
                        }
                    }
                }
                if (closed) {
                    return;
                }
            }
            pumpOneChunk(pcmBuf, dryMonitorBuf, padScratch, drumScratch);
        }
    }

    /** Package-private deterministic single-chunk render seam for unit tests. */
    int pumpOneChunkForTest() {
        return pumpOneChunk(
                new byte[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS * 2],
                new float[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS],
                new float[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS],
                new float[CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS]);
    }

    private int pumpOneChunk(byte[] pcmBuf, float[] dryMonitorBuf, float[] padScratch, float[] drumScratch) {
        List<StudioEvent> pendingEvents = null;
        int framesRendered = 0;
        boolean liveBedChunk = false;
        double tapBeat = 0.0;
        double tapBpm = 120.0;

        synchronized (stateLock) {
            if (closed || !playing || loadedTrack == null || activeSectionIndex < 0
                    || activeSectionIndex >= activeSections.length) {
                return 0;
            }
            LoadedSectionAudio active = activeSections[activeSectionIndex];
            if (active.liveBed() != null) {
                liveBedChunk = true;
                var source = active.liveBed();
                boolean split = source.renderSplitStems(padScratch, drumScratch, CHUNK_FRAMES);
                float[] combined = active.otherPcm();
                int totalSamples = CHUNK_FRAMES * RealLoopAudioDecoder.CHANNELS;
                if (split) {
                    for (int s = 0; s < totalSamples; s++) {
                        combined[s] = padScratch[s] + drumScratch[s];
                    }
                } else {
                    System.arraycopy(padScratch, 0, combined, 0, totalSamples);
                }
                activeBpm = source.bpm();
                targetBpm = source.targetBpm();
                tapBeat = source.beat();
                tapBpm = activeBpm;
            }
            int bars = Math.max(1, active.section().bars());
            int nextBarIdx = computeNextBarIndex(sectionFramePos, active.frameCount(), bars);
            int nextBarFrame = barStartFrame(nextBarIdx, bars, active.frameCount());

            float targetG = targetGuitarGainLocked(active);
            float targetO = targetOtherGainLocked(active);
            float targetM = dbToLinear(gainDb);
            float rampStep = 1.0f / RAMP_FRAMES;

            for (int f = 0; f < CHUNK_FRAMES; f++) {
                // 1. Check exact Beat-1 loop wrap / queued section switch / Bar-0 tempo swap
                if (sectionFramePos >= active.frameCount()) {
                    if (queuedSectionIndex != null && queuedSectionIndex >= 0
                            && queuedSectionIndex < activeSections.length) {
                        int prevIdx = activeSectionIndex;
                        int nextIdx = queuedSectionIndex;
                        boolean preSwelled = queuedPreSwellFired;
                        captureDryBoundaryTailLocked(active, BOUNDARY_XFADE_FRAMES);
                        installAndClearPendingSwapLocked();
                        activeSectionIndex = nextIdx;
                        queuedSectionIndex = null;
                        queuedPreSwellFired = false;
                        sectionFramePos = 0;
                        active = activeSections[nextIdx];
                        activeBpm = activeSectionBpms[nextIdx];
                        bars = Math.max(1, active.section().bars());
                        nextBarIdx = computeNextBarIndex(0, active.frameCount(), bars);
                        nextBarFrame = barStartFrame(nextBarIdx, bars, active.frameCount());

                        this.stemMixMode = this.stemMixMode.resolveAvailable(
                                active.guitarPcm() != null && !active.section().singleBed(),
                                active.otherPcm() != null);
                        targetG = targetGuitarGainLocked(active);
                        targetO = targetOtherGainLocked(active);
                        recordEpochLocked(writtenLineFrames + f, nextIdx, 0, active.frameCount(), activeBpm);

                        if (pendingEvents == null) {
                            pendingEvents = new ArrayList<>(3);
                        }
                        long now = nanoClock.getAsLong();
                        pendingEvents.add(buildEngineChangedEventLocked(now));
                        pendingEvents.add(buildTempoEventLocked(now));
                        pendingEvents.add(new StudioEvent.SectionChangedEvent(
                                prevIdx, nextIdx, loadedTrack.toSectionSummary(active.section()),
                                false, preSwelled, now));
                    } else if (pendingActiveSwap != null
                            && pendingActiveSwap.sectionIndex() == activeSectionIndex) {
                        // Atomic Beat-1 BPM swap at Bar 0 loop wrap!
                        PendingBpmSwap swap = pendingActiveSwap;
                        pendingActiveSwap = null;
                        captureDryCrossfadeTailLocked(active, 0, TEMPO_SWAP_XFADE_FRAMES);
                        activeSections[activeSectionIndex] = swap.audio();
                        activeSectionBpms[activeSectionIndex] = swap.bpm();
                        activeBpm = swap.bpm();
                        active = swap.audio();
                        sectionFramePos = 0;
                        bars = Math.max(1, active.section().bars());
                        nextBarIdx = computeNextBarIndex(0, active.frameCount(), bars);
                        nextBarFrame = barStartFrame(nextBarIdx, bars, active.frameCount());
                        recordEpochLocked(writtenLineFrames + f, activeSectionIndex, 0,
                                active.frameCount(), activeBpm);

                        if (pendingEvents == null) {
                            pendingEvents = new ArrayList<>(2);
                        }
                        long now = nanoClock.getAsLong();
                        pendingEvents.add(buildTempoEventLocked(now));
                        pendingEvents.add(buildTransportEventLocked(true,
                                "Playing (" + audioDeviceLocked() + ")", now));
                    } else {
                        sectionFramePos = 0;
                        nextBarIdx = computeNextBarIndex(0, active.frameCount(), bars);
                        nextBarFrame = barStartFrame(nextBarIdx, bars, active.frameCount());
                        recordEpochLocked(writtenLineFrames + f, activeSectionIndex, 0,
                                active.frameCount(), activeBpm);
                    }
                } else if (pendingActiveSwap != null
                        && pendingActiveSwap.sectionIndex() == activeSectionIndex
                        && sectionFramePos == nextBarFrame
                        && nextBarIdx > 0 && nextBarIdx < bars) {
                    // 2. Atomic Beat-1 interior bar-boundary BPM swap (20 ms equal-power crossfade)!
                    PendingBpmSwap swap = pendingActiveSwap;
                    pendingActiveSwap = null;
                    captureDryCrossfadeTailLocked(active, sectionFramePos, TEMPO_SWAP_XFADE_FRAMES);
                    activeSections[activeSectionIndex] = swap.audio();
                    activeSectionBpms[activeSectionIndex] = swap.bpm();
                    activeBpm = swap.bpm();
                    active = swap.audio();
                    sectionFramePos = Math.clamp(
                            barStartFrame(nextBarIdx, bars, active.frameCount()),
                            0, active.frameCount() - 1);
                    nextBarIdx = computeNextBarIndex(sectionFramePos, active.frameCount(), bars);
                    nextBarFrame = barStartFrame(nextBarIdx, bars, active.frameCount());
                    recordEpochLocked(writtenLineFrames + f, activeSectionIndex, sectionFramePos,
                            active.frameCount(), activeBpm);

                    if (pendingEvents == null) {
                        pendingEvents = new ArrayList<>(2);
                    }
                    long now = nanoClock.getAsLong();
                    pendingEvents.add(buildTempoEventLocked(now));
                    pendingEvents.add(buildTransportEventLocked(true,
                            "Playing (" + audioDeviceLocked() + ")", now));
                } else if (sectionFramePos >= nextBarFrame && nextBarIdx < bars) {
                    nextBarIdx++;
                    nextBarFrame = barStartFrame(nextBarIdx, bars, active.frameCount());
                }

                // Smooth 10 ms per-sample stem & A2A Send gain ramping
                curGuitarGain = stepToward(curGuitarGain, targetG, rampStep);
                curOtherGain = stepToward(curOtherGain, targetO, rampStep);
                curMasterGain = stepToward(curMasterGain, targetM, rampStep);

                int idx = sectionFramePos * 2;
                float gL = active.guitarPcm() != null ? active.guitarPcm()[idx] : 0.0f;
                float gR = active.guitarPcm() != null ? active.guitarPcm()[idx + 1] : 0.0f;
                float oL = active.otherPcm() != null ? active.otherPcm()[idx] : 0.0f;
                float oR = active.otherPcm() != null ? active.otherPcm()[idx + 1] : 0.0f;

                // Dry stem-mixed signal (shared cleanly between A2A Send and independent Room Monitor)
                float dryL = gL * curGuitarGain + oL * curOtherGain;
                float dryR = gR * curGuitarGain + oR * curOtherGain;

                // Optional equal-power section-switch or Beat-1 tempo-swap crossfade
                if (xfadePos < xfadeTotal) {
                    double u = (xfadePos + 0.5) / (double) xfadeTotal;
                    float fadeIn = (float) Math.sin(u * (Math.PI * 0.5));
                    float fadeOut = (float) Math.cos(u * (Math.PI * 0.5));
                    int ti = xfadePos * 2;
                    dryL = xfadeTail[ti] * fadeOut + dryL * fadeIn;
                    dryR = xfadeTail[ti + 1] * fadeOut + dryR * fadeIn;
                    xfadePos++;
                }

                // Feed independent Room Monitor copy (pre-A2A-gain)
                dryMonitorBuf[f * 2] = dryL;
                dryMonitorBuf[f * 2 + 1] = dryR;

                // Primary A2A Send bus applies its own steady trim gain
                short sL = floatToPcm16(softClip(dryL * curMasterGain));
                short sR = floatToPcm16(softClip(dryR * curMasterGain));
                int outOff = f * 4;
                pcmBuf[outOff] = (byte) (sL & 0xFF);
                pcmBuf[outOff + 1] = (byte) ((sL >> 8) & 0xFF);
                pcmBuf[outOff + 2] = (byte) (sR & 0xFF);
                pcmBuf[outOff + 3] = (byte) ((sR >> 8) & 0xFF);

                sectionFramePos++;
                framesRendered++;
            }
            // Live scratch is exactly one block. It never wraps as a musical loop.
            if (active.liveBed() != null) {
                sectionFramePos = 0;
            } else {
                int bpb = Math.max(1, loadedTrack.beatsPerBar());
                int totalBeats = Math.max(1, active.section().bars() * bpb);
                tapBeat = (sectionFramePos / (double) Math.max(1, active.frameCount())) * totalBeats;
                tapBpm = activeBpm;
            }
            writtenLineFrames += framesRendered;
        }

        // Unclipped float32 stem tap for Studio Mixer (runs strictly outside stateLock!)
        FloatStemTap tap = this.floatStemTap;
        if (tap != null && framesRendered > 0) {
            if (liveBedChunk) {
                tap.onChunk(true, padScratch, drumScratch, framesRendered, tapBeat, tapBpm);
            } else {
                tap.onChunk(false, dryMonitorBuf, null, framesRendered, tapBeat, tapBpm);
            }
        }

        // Non-blocking push to clock-isolated Room Monitor bus (preserved until external mixer monitor is armed!)
        if (monitorBus != null && framesRendered > 0 && !externalMonitorOwnerActive) {
            monitorBus.offerStereo(dryMonitorBuf, framesRendered);
        }

        // Write primary A2A Send PCM strictly outside stateLock with short-write backoff (B5)
        boolean outputLost = false;
        int bytes = framesRendered * 4;
        if (bytes > 0) {
            outputLost = !writeChunkWithBackoff(pcmBuf, bytes);
        }

        // Enqueue section/tempo switch events onto the ordered relay thread; pump never calls bus.publish (B7)
        if (pendingEvents != null) {
            for (StudioEvent ev : pendingEvents) {
                publishFromPump(ev);
            }
        }
        if (outputLost) {
            handleAudioOutputLost();
        }
        return framesRendered;
    }

    /**
     * Writes a full PCM16 chunk to the primary sink. On a short/zero write while still playing,
     * sleeps {@value #WRITE_RETRY_SLEEP_MS} ms; after ~{@code 200 ms} with no progress returns
     * {@code false} so transport stops with an "Audio output lost" status (B5).
     */
    private boolean writeChunkWithBackoff(byte[] pcmBuf, int bytes) {
        int offset = 0;
        long noProgressStartNs = 0L;
        while (offset < bytes) {
            int written = sink.writePcm16(pcmBuf, offset, bytes - offset);
            if (written > 0) {
                offset += written;
                noProgressStartNs = 0L;
                if (offset >= bytes) {
                    return true;
                }
            }
            boolean stillPlaying;
            synchronized (stateLock) {
                stillPlaying = playing && !closed;
            }
            if (!stillPlaying) {
                return true;
            }
            long nowWall = System.nanoTime();
            if (noProgressStartNs == 0L) {
                noProgressStartNs = nowWall;
            } else if (nowWall - noProgressStartNs >= WRITE_STALL_TIMEOUT_NS) {
                return false;
            }
            try {
                Thread.sleep(WRITE_RETRY_SLEEP_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return true;
            }
        }
        return true;
    }

    private void handleAudioOutputLost() {
        long now = nanoClock.getAsLong();
        StudioEvent.TransportStateEvent transEv;
        synchronized (stateLock) {
            if (!playing || closed) {
                return;
            }
            playing = false;
            if (sinkOpen) {
                try {
                    sink.stop();
                    sink.flush();
                } catch (Exception ignored) {
                }
                try {
                    sink.close();
                } catch (Exception ignored) {
                }
                sinkOpen = false;
            }
            epochs.clear();
            transEv = buildTransportEventLocked(false, "Audio output lost", now);
        }
        LOG.warn("Real Loops audio output stalled for >= {} ms; stopping transport",
                WRITE_STALL_TIMEOUT_NS / 1_000_000L);
        if (monitorBus != null) {
            monitorBus.stopPlayback();
        }
        publishFromPump(transEv);
    }

    private void installAndClearPendingSwapLocked() {
        if (pendingActiveSwap != null) {
            int swapIdx = pendingActiveSwap.sectionIndex();
            if (swapIdx >= 0 && swapIdx < activeSections.length
                    && pendingActiveSwap.requestSeq() == tempoRequestSeq
                    && Math.abs(pendingActiveSwap.bpm() - targetBpm) <= 0.1) {
                activeSections[swapIdx] = pendingActiveSwap.audio();
                activeSectionBpms[swapIdx] = pendingActiveSwap.bpm();
            }
            pendingActiveSwap = null;
        }
    }

    // ------------------------------------------------------------- internals

    private static int computeNextBarIndex(int framePos, int totalFrames, int bars) {
        if (bars <= 1 || totalFrames <= 0) {
            return Math.max(1, bars);
        }
        for (int b = 1; b < bars; b++) {
            int start = barStartFrame(b, bars, totalFrames);
            if (start > framePos) {
                return b;
            }
        }
        return bars;
    }

    private static int barStartFrame(int barIndex, int bars, int totalFrames) {
        if (barIndex <= 0) {
            return 0;
        }
        if (barIndex >= bars) {
            return totalFrames;
        }
        return (int) Math.round(barIndex * (totalFrames / (double) bars));
    }

    private void captureDryCrossfadeTailLocked(LoadedSectionAudio outgoing, int fromFrame, int xfadeFrames) {
        int len = Math.min(xfadeFrames, MAX_XFADE_FRAMES);
        int totalFrames = outgoing.frameCount();
        for (int i = 0; i < len; i++) {
            int srcFrame = Math.floorMod(fromFrame + i, totalFrames);
            int idx = srcFrame * 2;
            float gL = outgoing.guitarPcm() != null ? outgoing.guitarPcm()[idx] : 0.0f;
            float gR = outgoing.guitarPcm() != null ? outgoing.guitarPcm()[idx + 1] : 0.0f;
            float oL = outgoing.otherPcm() != null ? outgoing.otherPcm()[idx] : 0.0f;
            float oR = outgoing.otherPcm() != null ? outgoing.otherPcm()[idx + 1] : 0.0f;
            xfadeTail[i * 2] = gL * curGuitarGain + oL * curOtherGain;
            xfadeTail[i * 2 + 1] = gR * curGuitarGain + oR * curOtherGain;
        }
        xfadePos = 0;
        xfadeTotal = len;
    }

    private void captureDryBoundaryTailLocked(LoadedSectionAudio outgoing, int xfadeFrames) {
        captureDryCrossfadeTailLocked(outgoing, 0, xfadeFrames);
    }

    private void recordEpochLocked(
            long lineFrameStart, int secIdx, int secFrameStart, int secLenFrames, double secBpm
    ) {
        epochs.addLast(new PlayEpoch(lineFrameStart, secIdx, secFrameStart, secLenFrames, secBpm));
        while (epochs.size() > 24) {
            epochs.removeFirst();
        }
    }

    private PlayEpoch activeAudibleEpochLocked(long audLine) {
        if (epochs.isEmpty()) {
            return null;
        }
        PlayEpoch match = epochs.peekFirst();
        for (PlayEpoch ep : epochs) {
            if (ep.lineFrameStart() <= audLine) {
                match = ep;
            } else {
                break;
            }
        }
        return match;
    }

    private int audibleSectionFrameLocked(PlayEpoch ep, long audLine) {
        if (!playing || !sinkOpen) {
            return sectionFramePos;
        }
        if (ep == null || ep.sectionLengthFrames() <= 0) {
            return sectionFramePos;
        }
        long delta = Math.max(0L, audLine - ep.lineFrameStart());
        return (int) Math.floorMod(ep.sectionFrameStart() + delta, ep.sectionLengthFrames());
    }

    private LoadedSectionAudio activeLoadedLocked() {
        if (activeSectionIndex < 0 || activeSectionIndex >= activeSections.length) {
            return null;
        }
        return activeSections[activeSectionIndex];
    }

    private float targetGuitarGainLocked(LoadedSectionAudio sec) {
        if (sec.guitarPcm() == null) {
            return 0.0f;
        }
        return stemMixMode.guitarWeight();
    }

    private float targetOtherGainLocked(LoadedSectionAudio sec) {
        if (sec.otherPcm() == null) {
            return 0.0f;
        }
        return sec.section().singleBed() ? 1.0f : stemMixMode.otherWeight();
    }

    private String audioDeviceLocked() {
        return sinkOpen ? sink.activeDeviceName() : requestedAudioDevice;
    }

    private StudioEvent.MonitorBusChangedEvent buildMonitorEvent(long now) {
        if (monitorBus == null) {
            return new StudioEvent.MonitorBusChangedEvent("", -12.0, false, false, "", now);
        }
        return new StudioEvent.MonitorBusChangedEvent(
                monitorBus.requestedDevice(),
                monitorBus.gainDb(),
                monitorBus.isMuted(),
                monitorBus.isActive(),
                monitorBus.statusNote(),
                now
        );
    }

    private StudioEvent.LoopTempoStateEvent buildTempoEventLocked(long now) {
        double nat = loadedTrack == null ? 120.0 : loadedTrack.bpm();
        return new StudioEvent.LoopTempoStateEvent(
                nat,
                activeBpm,
                targetBpm,
                bpmModeName,
                stretching,
                stretcherBackendName(),
                isLiveBed() ? "Tempo controlled by Groove Lab" : tempoStatusNote,
                now
        );
    }

    private StudioEvent.HarmonicEngineChangedEvent buildEngineChangedEventLocked(long now) {
        LoadedSectionAudio active = activeLoadedLocked();
        boolean hasG = active != null && active.guitarPcm() != null && !active.section().singleBed();
        boolean hasO = active != null && active.otherPcm() != null;
        boolean singleBed = active != null && active.section().singleBed();
        return new StudioEvent.HarmonicEngineChangedEvent(
                HarmonicSource.REAL_STEM_LOOPER,
                loadedTrack == null ? "" : loadedTrack.title(),
                loadedTrack == null ? 120.0 : activeBpm,
                hasG,
                hasO,
                singleBed,
                stemMixMode.wireKey(),
                gainDb,
                audioDeviceLocked(),
                now
        );
    }

    private StudioEvent.TransportStateEvent buildTransportEventLocked(boolean isPlaying, String statusMsg, long now) {
        int bpm = loadedTrack == null ? 120 : (int) Math.round(activeBpm);
        int bpb = loadedTrack == null ? 4 : loadedTrack.beatsPerBar();
        String title = loadedTrack == null ? "" : loadedTrack.title();
        return new StudioEvent.TransportStateEvent(
                true,
                isPlaying,
                false,
                null,
                "Real Loops",
                bpm,
                bpb,
                title,
                statusMsg,
                now
        );
    }

    private StudioEvent.ChordChangedEvent refreshFinalChordLookaheadLocked(long now) {
        if (!playing || loadedTrack == null || activeSectionIndex < 0 || activeSectionIndex >= activeSections.length) {
            return null;
        }
        List<RealLoopChord> chords = activeSections[activeSectionIndex].section().chords();
        if (chords.isEmpty()) {
            return null;
        }
        int curChordIdx = lastPublishedSection == activeSectionIndex
                ? Math.floorMod(Math.max(0, lastPublishedChordIndex), chords.size())
                : 0;
        if (curChordIdx != chords.size() - 1) {
            return null;
        }
        return buildChordEventLocked(activeSectionIndex, curChordIdx, audiation.isBlanked(), now);
    }

    private StudioEvent.ChordChangedEvent buildChordEventLocked(int secIdx, int chordIdx, boolean blanked, long now) {
        if (loadedTrack == null || secIdx < 0 || secIdx >= activeSections.length) {
            return null;
        }
        RealLoopSection sec = activeSections[secIdx].section();
        List<RealLoopChord> chords = sec.chords();
        if (chords.isEmpty()) {
            return null;
        }
        int safeIdx = Math.floorMod(chordIdx, chords.size());
        ActiveChord curr = chords.get(safeIdx).activeChord();
        ActiveChord next = null;
        if (secIdx == activeSectionIndex
                && safeIdx == chords.size() - 1
                && queuedSectionIndex != null
                && queuedSectionIndex >= 0
                && queuedSectionIndex < activeSections.length) {
            List<RealLoopChord> queuedChords = activeSections[queuedSectionIndex].section().chords();
            if (!queuedChords.isEmpty()) {
                next = queuedChords.get(0).activeChord();
            }
        }
        if (next == null && chords.size() > 1) {
            next = chords.get((safeIdx + 1) % chords.size()).activeChord();
        }
        String header = loadedTrack.title() + " — " + sec.name();
        return new StudioEvent.ChordChangedEvent(
                header,
                curr,
                next,
                safeIdx,
                chords.size(),
                (int) Math.round(activeBpm),
                loadedTrack.beatsPerBar(),
                HarmonicSource.REAL_STEM_LOOPER,
                blanked,
                now
        );
    }

    private static int chordIndexAtBeat(RealLoopSection sec, int beatsPerBar, double beat) {
        List<RealLoopChord> chords = sec.chords();
        if (chords.isEmpty()) {
            return 0;
        }
        int match = 0;
        for (int i = 0; i < chords.size(); i++) {
            RealLoopChord c = chords.get(i);
            if (beat + 1e-6 >= c.startBeat(beatsPerBar)) {
                match = i;
            }
        }
        return match;
    }

    private static double beatsUntilNextChord(
            RealLoopSection sec, int beatsPerBar, int totalBeats, double curBeat, int chordIdx
    ) {
        List<RealLoopChord> chords = sec.chords();
        if (chords.isEmpty()) {
            return Math.max(0.0, totalBeats - curBeat);
        }
        if (chordIdx + 1 < chords.size()) {
            return Math.max(0.0, chords.get(chordIdx + 1).startBeat(beatsPerBar) - curBeat);
        }
        return Math.max(0.0, totalBeats - curBeat);
    }

    private void pauseSinkLocked(boolean flush) {
        synchronized (stateLock) {
            playing = false;
            if (sinkOpen) {
                sink.stop();
                if (flush) {
                    sink.flush();
                }
            }
        }
        if (monitorBus != null) {
            monitorBus.stopPlayback();
        }
    }

    private void publishFromPump(StudioEvent ev) {
        if (ev == null) {
            return;
        }
        try {
            pumpEventRelay.execute(() -> publishIfActive(ev));
        } catch (RejectedExecutionException ignored) {
            // Engine is shutting down
        }
    }

    private void publishIfActive(StudioEvent ev) {
        if (ev == null) {
            return;
        }
        boolean suppressed;
        synchronized (stateLock) {
            suppressed = eventsSuppressed;
        }
        if (!suppressed) {
            bus.publish(ev);
        }
    }

    private static float dbToLinear(double db) {
        return (float) Math.pow(10.0, db / 20.0);
    }

    private static float stepToward(float cur, float target, float step) {
        if (Math.abs(target - cur) <= step) {
            return target;
        }
        return cur + (target > cur ? step : -step);
    }

    private static float softClip(float v) {
        if (v > 0.92f) {
            return 0.92f + 0.07f * (float) Math.tanh((v - 0.92f) / 0.07f);
        }
        if (v < -0.92f) {
            return -0.92f + 0.07f * (float) Math.tanh((v + 0.92f) / 0.07f);
        }
        return v;
    }

    private static short floatToPcm16(float v) {
        float clamped = Math.max(-1.0f, Math.min(1.0f, v));
        return (short) Math.round(clamped * 32767.0f);
    }

    public boolean pumpStopped() {
        return pumpThread == null || !pumpThread.isAlive();
    }

    @Override
    public void close() {
        synchronized (stateLock) {
            if (closed) {
                return;
            }
            closed = true;
            playing = false;
        }
        synchronized (playSignal) {
            playSignal.notifyAll();
        }
        if (pumpThread != null) {
            pumpThread.interrupt();
            try {
                pumpThread.join(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (ownedPumpEventExecutor != null) {
            ownedPumpEventExecutor.shutdown();
            try {
                if (!ownedPumpEventExecutor.awaitTermination(250L, TimeUnit.MILLISECONDS)) {
                    ownedPumpEventExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                ownedPumpEventExecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        if (monitorBus != null) {
            monitorBus.close();
        }
        if (stretchManager != null) {
            stretchManager.close();
        }
        synchronized (stateLock) {
            sink.close();
            sinkOpen = false;
        }
    }
}
