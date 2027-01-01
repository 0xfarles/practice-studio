package com.studio.harmonic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

import com.jamdeck.core.model.Chord;
import com.jamdeck.core.model.Progression;
import com.javabot.cp.api.ChordPulseApi;
import com.javabot.cp.api.ChordPulseDriver;
import com.javabot.cp.api.CpFader;
import com.javabot.cp.api.CpReply;
import com.javabot.cp.playhead.PlayheadClock;
import com.javabot.cp.playhead.PlayheadTracker;
import com.javabot.cp.session.CpSession;
import com.javabot.cp.shapes.PlayedChord;
import com.javabot.cp.shapes.PlayedForm;
import com.javabot.cp.style.CpStyle;
import com.javabot.cp.style.CpStyleCatalog;
import com.studio.events.ActiveChord;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSettings;

/**
 * Unified harmonic ground-truth bridge and multi-section bar-quantized conductor.
 *
 * <p>Wraps ChordPulse ({@link ChordPulseDriver}, {@link PlayheadClock},
 * {@link PlayheadTracker}, {@link PlayedForm}) and Jam Deck ({@link JamDeckToCpsAdapter}),
 * publishing deterministic {@link StudioEvent.ChordChangedEvent},
 * {@link StudioEvent.BeatTickEvent}, {@link StudioEvent.ArrangementLoadedEvent},
 * {@link StudioEvent.SectionQueuedEvent}, {@link StudioEvent.SectionChangedEvent}, and
 * {@link StudioEvent.GhostAnchorChangedEvent} streams onto {@link StudioEventBus}.
 *
 * <p><b>Locking invariant:</b> {@code StudioEventBus.publish(...)} is ALWAYS invoked
 * strictly outside {@code synchronized (stateLock)}.
 */
public final class HarmonicBridgeService implements ConductorTriggerTarget, AutoCloseable {

    private final ChordPulseDriver driver;
    private final StudioEventBus bus;
    private final LongSupplier nanoClock;
    private final PlayheadClock clock;
    private final PlayheadTracker tracker;
    private final CpStyleCatalog styleCatalog = CpStyleCatalog.bundled();
    private final AudiationController audiation;

    private final Object stateLock = new Object();
    private volatile boolean eventsSuppressed;
    private boolean loopWholePages;
    private long sectionSwitchLeadMillis;
    private boolean ghostAnchorEnabled;
    private double ghostAnchorChordsLevel;
    private boolean preSwellOnQueue;
    private boolean ghostEnforceInFlight;
    private boolean cpConnected;
    private boolean lastKnownPlaying;
    private int consecutiveNonCpReplies;

    private String arrangementTitle = "";
    private List<JamSection> arrangement = List.of();
    private int activeSectionIndex = -1;
    private Integer queuedSectionIndex;
    private boolean queuedPreSwellFired;
    private boolean switchInFlight;
    private double lastPosTicks = -1.0;

    private String activeTitle = "";
    private HarmonicSource activeSource = HarmonicSource.NONE;
    private PlayedForm activeForm;
    private Integer activeMoneyNoteSemitone;
    private int activeBeatsPerBar = 4;
    private int activeBpm = 120;
    private int activeStyleId = 0;
    private int lastPublishedChordIndex = Integer.MIN_VALUE;
    private int lastPublishedBar = Integer.MIN_VALUE;
    private boolean lastPublishedBlanked;
    private String lastSessionKey = "";

    public HarmonicBridgeService(
            ChordPulseApi api,
            StudioEventBus bus,
            Consumer<Runnable> driverDelivery,
            LongSupplier nanoClock,
            long playheadOffsetMillis,
            boolean loopWholePages,
            boolean minimizeOnConnect
    ) {
        this(api, bus, driverDelivery, nanoClock, playheadOffsetMillis, loopWholePages, minimizeOnConnect,
                StudioSettings.DEFAULT_SECTION_SWITCH_LEAD_MS, false,
                StudioSettings.DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL, true);
    }

    public HarmonicBridgeService(
            ChordPulseApi api,
            StudioEventBus bus,
            Consumer<Runnable> driverDelivery,
            LongSupplier nanoClock,
            long playheadOffsetMillis,
            boolean loopWholePages,
            boolean minimizeOnConnect,
            long sectionSwitchLeadMillis,
            boolean ghostAnchorDefaultOn,
            double ghostAnchorChordsLevel,
            boolean preSwellOnQueue
    ) {
        this(api, bus, driverDelivery, nanoClock, new AudiationController(),
                playheadOffsetMillis, loopWholePages, minimizeOnConnect,
                sectionSwitchLeadMillis, ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellOnQueue);
    }

    public HarmonicBridgeService(
            ChordPulseApi api,
            StudioEventBus bus,
            Consumer<Runnable> driverDelivery,
            LongSupplier nanoClock,
            AudiationController sharedAudiation,
            long playheadOffsetMillis,
            boolean loopWholePages,
            boolean minimizeOnConnect,
            long sectionSwitchLeadMillis,
            boolean ghostAnchorDefaultOn,
            double ghostAnchorChordsLevel,
            boolean preSwellOnQueue
    ) {
        this.bus = Objects.requireNonNull(bus, "bus");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.audiation = sharedAudiation != null ? sharedAudiation : new AudiationController();
        this.loopWholePages = loopWholePages;
        this.sectionSwitchLeadMillis = Math.clamp(sectionSwitchLeadMillis, 0L, 1500L);
        this.ghostAnchorEnabled = ghostAnchorDefaultOn;
        this.ghostAnchorChordsLevel = Math.clamp(
                Double.isFinite(ghostAnchorChordsLevel) && ghostAnchorChordsLevel > 0.0
                        ? ghostAnchorChordsLevel
                        : StudioSettings.DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL,
                0.10, 1.00);
        this.preSwellOnQueue = preSwellOnQueue;
        this.clock = new PlayheadClock(nanoClock);
        this.clock.setOffsetMillis(playheadOffsetMillis);
        this.tracker = new PlayheadTracker(clock);
        this.driver = new ChordPulseDriver(Objects.requireNonNull(api, "api"),
                driverDelivery == null ? Runnable::run : driverDelivery);
        this.driver.minimizeOnConnect(minimizeOnConnect);
        this.driver.onState(this::onDriverReply);
    }

    public CpStyleCatalog styleCatalog() {
        return styleCatalog;
    }

    public AudiationController audiation() {
        return audiation;
    }

    /** Suppresses bus publications while another harmonic engine (e.g. Real Loops) owns the stage. */
    public void setEventsSuppressed(boolean suppressed) {
        this.eventsSuppressed = suppressed;
    }

    public boolean isEventsSuppressed() {
        return eventsSuppressed;
    }

    /**
     * Exports the currently loaded ChordPulse arrangement (AI Architect or Jam Deck vamp)
     * as a portable {@link JamArrangementSpec} for Studio Profile Snapshots, or {@code null} if empty.
     */
    public JamArrangementSpec exportArrangementSpec() {
        synchronized (stateLock) {
            if (arrangement.isEmpty()) {
                return null;
            }
            JamArrangementSpec spec = new JamArrangementSpec();
            spec.title = arrangementTitle.isBlank() ? activeTitle : arrangementTitle;
            spec.bpm = activeBpm;
            spec.styleId = activeStyleId;
            List<JamArrangementSpec.JamSectionSpec> secs = new ArrayList<>(arrangement.size());
            for (JamSection s : arrangement) {
                JamArrangementSpec.JamSectionSpec sec = new JamArrangementSpec.JamSectionSpec();
                sec.id = s.id().isBlank() ? "section_" + (secs.size() + 1) : s.id();
                sec.label = s.label();
                sec.vibeNote = s.vibeNote();
                sec.key = s.keyLabel().isBlank() ? "C" : s.keyLabel();
                sec.mode = s.modeLabel().isBlank() ? "major" : s.modeLabel();
                sec.bpm = s.bpm();
                sec.recommendedRung = s.recommendedRung();
                sec.recommendedEnergy = s.recommendedEnergy();
                List<JamArrangementSpec.ChordBeatSpec> chordSpecs = new ArrayList<>();
                for (PlayedChord pc : s.playedForm().chords()) {
                    int beats = Math.max(1, (int) Math.round(pc.lenTicks() / (double) PlayedForm.TICKS_PER_BEAT));
                    JamArrangementSpec.ChordBeatSpec cb = new JamArrangementSpec.ChordBeatSpec();
                    cb.symbol = pc.symbol();
                    cb.beats = beats;
                    chordSpecs.add(cb);
                }
                if (!chordSpecs.isEmpty()) {
                    sec.chords = chordSpecs;
                    secs.add(sec);
                }
            }
            if (secs.isEmpty()) {
                return null;
            }
            spec.sections = secs;
            return spec;
        }
    }

    /** Re-publishes ChordPulse's current arrangement, chord, Ghost Anchor, and transport state. */
    public void reemitCurrentState() {
        long now = nanoClock.getAsLong();
        StudioEvent.ArrangementLoadedEvent arrEv = null;
        StudioEvent.ChordChangedEvent chordEv = null;
        StudioEvent.GhostAnchorChangedEvent ghostEv;
        StudioEvent.TransportStateEvent transEv;
        synchronized (stateLock) {
            if (!arrangement.isEmpty()) {
                arrEv = new StudioEvent.ArrangementLoadedEvent(
                        arrangementTitle,
                        arrangement.stream().map(JamSection::toSummary).toList(),
                        Math.max(0, activeSectionIndex),
                        now
                );
            }
            if (activeForm != null && !activeForm.chords().isEmpty()) {
                int idx = Math.max(0, Math.min(activeForm.chords().size() - 1,
                        lastPublishedChordIndex < 0 ? 0 : lastPublishedChordIndex));
                chordEv = buildChordEventLocked(idx, audiation.isBlanked(), now);
            }
            ghostEv = new StudioEvent.GhostAnchorChangedEvent(ghostAnchorEnabled, ghostAnchorChordsLevel, now);
            String styleName = styleCatalog.byId(activeStyleId).map(CpStyle::name).orElse("");
            transEv = new StudioEvent.TransportStateEvent(
                    cpConnected,
                    cpConnected && lastKnownPlaying,
                    false,
                    cpConnected ? activeStyleId : null,
                    styleName,
                    cpConnected ? activeBpm : null,
                    cpConnected ? activeBeatsPerBar : null,
                    activeTitle,
                    cpConnected ? (lastKnownPlaying ? "playing" : "stopped") : "ChordPulse not reachable",
                    now
            );
        }
        publishIfActive(ghostEv);
        if (arrEv != null) {
            publishIfActive(arrEv);
        }
        if (chordEv != null) {
            publishIfActive(chordEv);
        }
        publishIfActive(transEv);
    }

    private void publishIfActive(StudioEvent event) {
        if (event != null && !eventsSuppressed) {
            bus.publish(event);
        }
    }

    public void startPolling(long periodMillis) {
        driver.startPolling(periodMillis);
    }

    public void awaitIdle() {
        driver.awaitIdle();
    }

    public int currentBpm() {
        synchronized (stateLock) {
            return clock.running() ? clock.bpm() : activeBpm;
        }
    }

    public int currentStyleId() {
        synchronized (stateLock) {
            return activeStyleId;
        }
    }

    public boolean isGhostAnchorEnabled() {
        synchronized (stateLock) {
            return ghostAnchorEnabled;
        }
    }

    public double ghostAnchorChordsLevel() {
        synchronized (stateLock) {
            return ghostAnchorChordsLevel;
        }
    }

    public boolean isPreSwellOnQueue() {
        synchronized (stateLock) {
            return preSwellOnQueue;
        }
    }

    public long sectionSwitchLeadMillis() {
        synchronized (stateLock) {
            return sectionSwitchLeadMillis;
        }
    }

    public void setSectionSwitchLeadMillis(long leadMillis) {
        synchronized (stateLock) {
            this.sectionSwitchLeadMillis = Math.clamp(leadMillis, 0L, 1500L);
        }
    }

    public void setPlayheadOffsetMillis(long offsetMillis) {
        synchronized (stateLock) {
            this.clock.setOffsetMillis(offsetMillis);
        }
    }

    public void setGhostAnchorChordsLevel(double chordsLevel) {
        double clamped = Math.clamp(
                Double.isFinite(chordsLevel) ? chordsLevel : StudioSettings.DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL,
                0.10, 1.00);
        boolean enabled;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            this.ghostAnchorChordsLevel = clamped;
            enabled = this.ghostAnchorEnabled;
        }
        if (enabled) {
            driver.submit(api -> api.mixer(CpsMixerPatcher.ghostAnchorMix(clamped), false), null);
            publishIfActive(new StudioEvent.GhostAnchorChangedEvent(true, clamped, now));
        }
    }

    /** Returns immutable summaries of all loaded sections (empty when no arrangement loaded). */
    public List<JamSectionSummary> arrangementSummaries() {
        synchronized (stateLock) {
            return arrangement.stream().map(JamSection::toSummary).toList();
        }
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

    public String arrangementTitle() {
        synchronized (stateLock) {
            return arrangementTitle;
        }
    }

    // ------------------------------------------------- Ghost Anchor & Pre-Swell

    /** Enables or disables Ghost Anchor (Chords Only) mode and immediately updates ChordPulse mixer. */
    public void setGhostAnchorEnabled(boolean enabled) {
        double chordsLevel;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            this.ghostAnchorEnabled = enabled;
            this.ghostEnforceInFlight = false;
            chordsLevel = this.ghostAnchorChordsLevel;
        }
        if (enabled) {
            driver.submit(api -> api.mixer(CpsMixerPatcher.ghostAnchorMix(chordsLevel), false), null);
        } else {
            driver.submit(api -> api.mixer(Map.of(), true), null);
        }
        publishIfActive(new StudioEvent.GhostAnchorChangedEvent(enabled, chordsLevel, now));
    }

    @Override
    public void toggleGhostAnchor() {
        setGhostAnchorEnabled(!isGhostAnchorEnabled());
    }

    @Override
    public void setPreSwellOnQueue(boolean enabled) {
        synchronized (stateLock) {
            this.preSwellOnQueue = enabled;
        }
    }

    // ------------------------------------------------------ Loading Progressions

    /** Loads a multi-section arrangement (1..N sections), activating Section 0 immediately. */
    public void loadArrangement(String title, List<JamSection> sections, boolean autoPlay) {
        loadArrangement(title, sections, autoPlay, 0);
    }

    /**
     * Loads a multi-section arrangement (1..N sections), activating {@code initialSectionIndex}
     * directly with a single {@link StudioEvent.SectionChangedEvent}.
     */
    public void loadArrangement(
            String title,
            List<JamSection> sections,
            boolean autoPlay,
            int initialSectionIndex
    ) {
        Objects.requireNonNull(sections, "sections");
        if (sections.isEmpty()) {
            throw new IllegalArgumentException("Arrangement must contain at least 1 section");
        }
        long now = nanoClock.getAsLong();
        List<JamSection> copy = List.copyOf(sections);
        int startIdx = Math.clamp(initialSectionIndex, 0, copy.size() - 1);
        JamSection initial = copy.get(startIdx);
        byte[] effectiveCps;
        StudioEvent.ArrangementLoadedEvent arrEvent;
        StudioEvent.SectionChangedEvent secEvent;
        StudioEvent.ChordChangedEvent chordEvent;

        synchronized (stateLock) {
            this.arrangementTitle = title == null ? "" : title.strip();
            this.arrangement = copy;
            this.activeSectionIndex = startIdx;
            this.queuedSectionIndex = null;
            this.queuedPreSwellFired = false;
            this.switchInFlight = false;
            this.lastPosTicks = 0.0;
            this.activeStyleId = initial.styleId();
            chordEvent = installFormLocked(
                    initial.label(),
                    initial.playedForm(),
                    initial.loopTicks(loopWholePages),
                    initial.bpm(),
                    initial.moneyNoteSemitone(),
                    HarmonicSource.CHORDPULSE_LLM,
                    now
            );
            effectiveCps = effectiveCpsBytesLocked(initial.cpsBytes());
            arrEvent = new StudioEvent.ArrangementLoadedEvent(
                    this.arrangementTitle,
                    copy.stream().map(JamSection::toSummary).toList(),
                    startIdx,
                    now
            );
            secEvent = new StudioEvent.SectionChangedEvent(-1, startIdx, initial.toSummary(), true, false, now);
        }

        publishIfActive(arrEvent);
        publishIfActive(secEvent);
        if (chordEvent != null) {
            publishIfActive(chordEvent);
        }
        submitLoad(effectiveCps, initial.sanitizedTitle(), autoPlay);
    }

    /** Loads an AI-generated {@link CpSession} into ChordPulse as a 1-section arrangement. */
    public void loadCpSession(CpSession session, boolean autoPlay) {
        Objects.requireNonNull(session, "session");
        PlayedForm form = session.form(loopWholePages);
        int bpm = session.progression().tempoBpm;
        String keyLabel = session.progression().keyRoot != null ? session.progression().keyRoot.display() : "";
        String modeLabel = session.progression().keyMode != null ? session.progression().keyMode.name() : "";
        String chords = form.chords().stream().map(PlayedChord::symbol).collect(Collectors.joining(" · "));
        JamSection single = new JamSection(
                "main",
                session.title(),
                "",
                keyLabel,
                modeLabel,
                session.title(),
                session.cps(),
                form,
                session.styleId(),
                bpm,
                session.pageZoom(),
                null,
                "",
                null,
                chords
        );
        loadArrangement(session.title(), List.of(single), autoPlay);
    }

    /** Compiles a Jam Deck {@link Progression} into {@code .cps} and loads it into ChordPulse. */
    public JamDeckToCpsAdapter.CompiledJamVamp loadJamDeckProgression(
            Progression progression,
            int styleId,
            int bpm,
            int beatsPerChord,
            boolean autoPlay
    ) {
        JamDeckToCpsAdapter.CompiledJamVamp compiled =
                JamDeckToCpsAdapter.compile(progression, styleId, bpm, beatsPerChord);
        long now = nanoClock.getAsLong();
        JamSection single = new JamSection(
                "vamp",
                compiled.sanitizedTitle(),
                "",
                progression.tonalCenter().keyDisplayName(),
                progression.mode().displayName(),
                compiled.sanitizedTitle(),
                compiled.cpsBytes(),
                compiled.playedForm(),
                compiled.styleId(),
                compiled.bpm(),
                compiled.pageZoom(),
                compiled.moneyNoteSemitone(),
                "",
                null,
                progression.chordSummary()
        );
        byte[] effectiveCps;
        StudioEvent.ArrangementLoadedEvent arrEvent;
        StudioEvent.ChordChangedEvent chordEvent;
        synchronized (stateLock) {
            this.arrangementTitle = compiled.sanitizedTitle();
            this.arrangement = List.of(single);
            this.activeSectionIndex = 0;
            this.queuedSectionIndex = null;
            this.queuedPreSwellFired = false;
            this.switchInFlight = false;
            this.lastPosTicks = 0.0;
            this.activeStyleId = compiled.styleId();
            chordEvent = installFormLocked(
                    compiled.sanitizedTitle(),
                    compiled.playedForm(),
                    compiled.loopTicks(loopWholePages),
                    compiled.bpm(),
                    compiled.moneyNoteSemitone(),
                    HarmonicSource.CHORDPULSE_JAMDECK,
                    now
            );
            effectiveCps = effectiveCpsBytesLocked(compiled.cpsBytes());
            arrEvent = new StudioEvent.ArrangementLoadedEvent(
                    this.arrangementTitle, List.of(single.toSummary()), 0, now);
        }
        publishIfActive(arrEvent);
        if (chordEvent != null) {
            publishIfActive(chordEvent);
        }
        submitLoad(effectiveCps, compiled.sanitizedTitle(), autoPlay);
        return compiled;
    }

    /** Publishes a manual chord focus from Jam Deck when ChordPulse is not playing. */
    public void publishManualJamDeckFocus(Progression progression, int focusedIndex) {
        if (progression == null || progression.chords().isEmpty()) {
            return;
        }
        StudioEvent.ChordChangedEvent ev;
        synchronized (stateLock) {
            if (clock.running()) {
                return;
            }
            List<Chord> chords = progression.chords();
            int n = chords.size();
            int idx = Math.floorMod(focusedIndex, n);
            int nextIdx = (idx + 1) % n;
            ActiveChord curr = HarmonicAdapters.fromJamDeckChord(
                    chords.get(idx), progression.tonalCenter(), progression.mode(), idx, 0, 4.0);
            ActiveChord next = n > 1
                    ? HarmonicAdapters.fromJamDeckChord(
                            chords.get(nextIdx), progression.tonalCenter(), progression.mode(), nextIdx, 0, 4.0)
                    : null;
            ev = new StudioEvent.ChordChangedEvent(
                    progression.headline(),
                    curr,
                    next,
                    idx,
                    n,
                    progression.bpm(),
                    4,
                    HarmonicSource.JAMDECK_MANUAL,
                    audiation.isBlanked(),
                    nanoClock.getAsLong()
            );
        }
        publishIfActive(ev);
    }

    // ----------------------------------------- ConductorTriggerTarget (Queueing)

    @Override
    public void queueSection(int sectionIndex) {
        boolean shouldSwitchNow = false;
        StudioEvent.SectionQueuedEvent queuedEvent = null;
        StudioEvent.ChordChangedEvent refreshedChordEv = null;
        long now = nanoClock.getAsLong();

        synchronized (stateLock) {
            if (sectionIndex < 0 || sectionIndex >= arrangement.size()) {
                return;
            }
            if (!clock.running()) {
                // Stopped: switch immediately (preview without surprise auto-play)
                shouldSwitchNow = true;
            } else if (Objects.equals(queuedSectionIndex, sectionIndex)) {
                // Clicking the already-queued section cancels the queue
                queuedSectionIndex = null;
                queuedPreSwellFired = false;
                queuedEvent = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
                refreshedChordEv = refreshFinalChordLookaheadLocked(now);
            } else if (sectionIndex == activeSectionIndex) {
                // Clicking the currently active section clears any pending queue
                if (queuedSectionIndex != null) {
                    queuedSectionIndex = null;
                    queuedPreSwellFired = false;
                    queuedEvent = new StudioEvent.SectionQueuedEvent(
                            activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
                    refreshedChordEv = refreshFinalChordLookaheadLocked(now);
                }
            } else {
                queuedSectionIndex = sectionIndex;
                queuedPreSwellFired = preSwellOnQueue;
                double remTicks = Math.max(0.0, clock.loopTicks() - clock.positionTicks());
                double beatsRem = remTicks / (double) PlayheadClock.TICKS_PER_BEAT;
                queuedEvent = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex,
                        sectionIndex,
                        arrangement.get(sectionIndex).toSummary(),
                        beatsRem,
                        preSwellOnQueue,
                        now
                );
                refreshedChordEv = refreshFinalChordLookaheadLocked(now);
            }
        }

        if (shouldSwitchNow) {
            executeSectionSwitch(sectionIndex, true, false, false);
        } else {
            if (queuedEvent != null) {
                publishIfActive(queuedEvent);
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
            if (arrangement.size() <= 1) {
                return;
            }
            int base = queuedSectionIndex != null ? queuedSectionIndex : Math.max(0, activeSectionIndex);
            next = (base + 1) % arrangement.size();
        }
        queueSection(next);
    }

    @Override
    public void queuePrevSection() {
        int prev;
        synchronized (stateLock) {
            if (arrangement.size() <= 1) {
                return;
            }
            int base = queuedSectionIndex != null ? queuedSectionIndex : Math.max(0, activeSectionIndex);
            prev = Math.floorMod(base - 1, arrangement.size());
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
        boolean wasRunning;
        synchronized (stateLock) {
            if (sectionIndex < 0 || sectionIndex >= arrangement.size()) {
                return;
            }
            queuedSectionIndex = null;
            queuedPreSwellFired = false;
            wasRunning = clock.running();
        }
        executeSectionSwitch(sectionIndex, true, false, wasRunning);
    }

    // --------------------------------------------------------- Transport Controls

    public void play() {
        driver.submit(ChordPulseApi::play, reply -> {
            synchronized (stateLock) {
                boolean wasRunning = clock.running();
                tracker.onStarted(reply, !wasRunning);
                if (!wasRunning && reply.isPlaying()) {
                    lastPosTicks = 0.0;
                }
            }
            pollPlayheadTick();
        });
    }

    public void playFromStart() {
        driver.submit(ChordPulseApi::playFromStart, reply -> {
            synchronized (stateLock) {
                tracker.onStarted(reply, true);
                lastPosTicks = 0.0;
            }
            pollPlayheadTick();
        });
    }

    public void stop() {
        StudioEvent.SectionQueuedEvent cleared = null;
        long now = nanoClock.getAsLong();
        synchronized (stateLock) {
            if (queuedSectionIndex != null) {
                queuedSectionIndex = null;
                queuedPreSwellFired = false;
                cleared = new StudioEvent.SectionQueuedEvent(
                        activeSectionIndex, null, null, 0.0, preSwellOnQueue, now);
            }
            switchInFlight = false;
        }
        if (cleared != null) {
            publishIfActive(cleared);
        }
        driver.submit(ChordPulseApi::stop, reply -> pollPlayheadTick());
    }

    public void setStyle(int styleId, boolean keepTempo) {
        synchronized (stateLock) {
            this.activeStyleId = styleId;
        }
        driver.submit(api -> api.style(styleId, keepTempo), null);
    }

    public void setTempo(int bpm) {
        driver.submit(api -> api.tempo(bpm), reply -> {
            if (reply.ok() && reply.bpm() != null) {
                synchronized (stateLock) {
                    activeBpm = reply.bpm();
                    clock.setBpm(reply.bpm());
                }
            }
        });
    }

    public void setMixer(Map<CpFader, Double> faders, boolean reset) {
        driver.submit(api -> api.mixer(faders, reset), null);
    }

    public void syncPlayheadToTop() {
        synchronized (stateLock) {
            tracker.syncToTopNow();
            lastPosTicks = 0.0;
        }
        pollPlayheadTick();
    }

    public void nudgePlayheadBeats(int beats) {
        synchronized (stateLock) {
            clock.nudgeBeats(beats);
        }
        pollPlayheadTick();
    }

    /** Returns an immutable list of all chords in the currently loaded form. */
    public List<ActiveChord> activeChords() {
        synchronized (stateLock) {
            if (activeForm == null) {
                return List.of();
            }
            List<ActiveChord> out = new ArrayList<>(activeForm.chords().size());
            for (PlayedChord pc : activeForm.chords()) {
                out.add(HarmonicAdapters.fromPlayedChord(pc, activeMoneyNoteSemitone, activeBeatsPerBar));
            }
            return List.copyOf(out);
        }
    }

    /**
     * 60 Hz playhead evaluation (pure {@code nanoTime} math, zero network I/O).
     * Emits {@link StudioEvent.BeatTickEvent} every call, triggers quantized
     * section switches on loop boundaries (with configurable lead time + wrap catch),
     * and emits {@link StudioEvent.ChordChangedEvent} strictly on edge transitions.
     */
    public void pollPlayheadTick() {
        long now = nanoClock.getAsLong();
        StudioEvent.BeatTickEvent beatEvent;
        StudioEvent.AudiationVisibilityEvent audEvent = null;
        StudioEvent.ChordChangedEvent chordEvent = null;
        Integer triggerSectionIdx = null;
        boolean triggerPreSwelled = false;

        synchronized (stateLock) {
            double posTicks = clock.positionTicks();
            int loopTicks = clock.loopTicks();
            int bpb = Math.max(1, activeBeatsPerBar);
            double totalBeats = posTicks / (double) PlayheadClock.TICKS_PER_BEAT;
            int wholeBeats = (int) Math.floor(Math.max(0.0, totalBeats));
            int barIndex = wholeBeats / bpb;
            int beatInBar = wholeBeats % bpb;
            double beatFrac = totalBeats - wholeBeats;

            // Check bar-quantized section switch trigger (lead window OR caught wrap)
            if (clock.running() && loopTicks > 0) {
                double ticksRemaining = Math.max(0.0, loopTicks - posTicks);
                double leadTicks = Math.clamp(
                        sectionSwitchLeadMillis * (clock.bpm() * PlayheadClock.TICKS_PER_BEAT / 60_000.0),
                        0.5,
                        Math.max(0.5, loopTicks * 0.25)
                );
                boolean wrapped = (lastPosTicks >= 0.0)
                        && (posTicks < lastPosTicks)
                        && (lastPosTicks > loopTicks * 0.5);
                lastPosTicks = posTicks;

                if (queuedSectionIndex != null && !switchInFlight
                        && (ticksRemaining <= leadTicks || wrapped)) {
                    triggerSectionIdx = queuedSectionIndex;
                    triggerPreSwelled = queuedPreSwellFired;
                    queuedSectionIndex = null;
                    queuedPreSwellFired = false;
                    switchInFlight = true;
                }
            } else {
                lastPosTicks = -1.0;
            }

            double ticksUntilChange = activeForm != null
                    ? activeForm.ticksUntilChange(posTicks, loopTicks)
                    : 0.0;
            double beatsUntilChange = ticksUntilChange / (double) PlayheadClock.TICKS_PER_BEAT;

            beatEvent = new StudioEvent.BeatTickEvent(
                    posTicks,
                    loopTicks,
                    barIndex,
                    beatInBar,
                    beatFrac,
                    beatsUntilChange,
                    clock.running() ? clock.bpm() : activeBpm,
                    clock.running(),
                    tracker.approximate(),
                    now
            );

            if (barIndex != lastPublishedBar) {
                lastPublishedBar = barIndex;
                audEvent = audiation.onBar(barIndex, now);
            }

            boolean blanked = audiation.isBlanked();
            if (activeForm != null && !activeForm.chords().isEmpty()) {
                int idx = activeForm.indexAt(posTicks);
                int resolvedIdx = idx >= 0 ? idx : 0;
                String sessionKey = activeTitle + ":" + activeForm.totalTicks() + ":" + activeForm.chords().size();
                if (resolvedIdx != lastPublishedChordIndex
                        || blanked != lastPublishedBlanked
                        || !sessionKey.equals(lastSessionKey)) {
                    lastPublishedChordIndex = resolvedIdx;
                    lastPublishedBlanked = blanked;
                    lastSessionKey = sessionKey;
                    chordEvent = buildChordEventLocked(resolvedIdx, blanked, now);
                }
            }
        }

        if (audEvent != null) {
            publishIfActive(audEvent);
        }
        if (chordEvent != null) {
            publishIfActive(chordEvent);
        }
        publishIfActive(beatEvent);

        if (triggerSectionIdx != null) {
            executeSectionSwitch(triggerSectionIdx, false, triggerPreSwelled, true);
        }
    }

    // ------------------------------------------------------------- internals

    private void executeSectionSwitch(
            int targetIdx,
            boolean immediateCut,
            boolean preSwellAlreadyFired,
            boolean playOnLoad
    ) {
        JamSection target;
        byte[] effectiveCps;
        int prevIdx;
        synchronized (stateLock) {
            if (targetIdx < 0 || targetIdx >= arrangement.size()) {
                switchInFlight = false;
                return;
            }
            prevIdx = activeSectionIndex;
            target = arrangement.get(targetIdx);
            effectiveCps = effectiveCpsBytesLocked(target.cpsBytes());
            switchInFlight = true;
        }

        driver.submit(api -> api.loadText(effectiveCps, target.sanitizedTitle(), playOnLoad), reply -> {
            long now = nanoClock.getAsLong();
            StudioEvent.SectionChangedEvent secEv = null;
            StudioEvent.ChordChangedEvent chordEv = null;
            synchronized (stateLock) {
                switchInFlight = false;
                if (reply.ok() || !playOnLoad) {
                    activeSectionIndex = targetIdx;
                    activeStyleId = target.styleId();
                    chordEv = installFormLocked(
                            target.label(),
                            target.playedForm(),
                            target.loopTicks(loopWholePages),
                            target.bpm(),
                            target.moneyNoteSemitone(),
                            activeSource == HarmonicSource.NONE ? HarmonicSource.CHORDPULSE_LLM : activeSource,
                            now
                    );
                    if (reply.ok() && playOnLoad && reply.isPlaying()) {
                        tracker.onStarted(reply, true);
                        lastPosTicks = 0.0;
                    }
                    secEv = new StudioEvent.SectionChangedEvent(
                            prevIdx, targetIdx, target.toSummary(), immediateCut, preSwellAlreadyFired, now);
                }
            }
            if (secEv != null) {
                publishIfActive(secEv);
            }
            if (chordEv != null) {
                publishIfActive(chordEv);
            }
            pollPlayheadTick();
        });
    }

    private StudioEvent.ChordChangedEvent installFormLocked(
            String title,
            PlayedForm form,
            int loopTicks,
            int bpm,
            Integer moneyNoteSemitone,
            HarmonicSource source,
            long now
    ) {
        this.activeTitle = title == null ? "" : title;
        this.activeForm = form;
        this.activeMoneyNoteSemitone = moneyNoteSemitone;
        this.activeSource = source;
        this.activeBpm = bpm > 0 ? bpm : activeBpm;
        this.clock.setLoopTicks(loopTicks);
        this.clock.reset();
        this.tracker.setFallbackBpm(this.activeBpm);
        this.lastPublishedChordIndex = 0;
        this.lastPublishedBar = 0;
        this.lastPublishedBlanked = audiation.isBlanked();
        this.lastSessionKey = activeTitle + ":" + form.totalTicks() + ":" + form.chords().size();
        return form.chords().isEmpty() ? null : buildChordEventLocked(0, lastPublishedBlanked, now);
    }

    private byte[] effectiveCpsBytesLocked(byte[] baseCps) {
        return ghostAnchorEnabled
                ? CpsMixerPatcher.applyGhostAnchor(baseCps, ghostAnchorChordsLevel)
                : baseCps;
    }

    private void submitLoad(byte[] cpsBytes, String title, boolean autoPlay) {
        driver.submit(api -> api.loadText(cpsBytes, title, autoPlay), reply -> {
            synchronized (stateLock) {
                if (reply.ok() && autoPlay && reply.isPlaying()) {
                    tracker.onStarted(reply, true);
                    lastPosTicks = 0.0;
                }
            }
            pollPlayheadTick();
        });
    }

    private void onDriverReply(CpReply reply) {
        long now = nanoClock.getAsLong();
        String titleSnap;
        boolean needGhostReassert = false;
        double ghostChords = 0.70;
        boolean connectedSnap;
        boolean playingSnap;
        boolean dialogSnap;
        String detail;
        synchronized (stateLock) {
            if (!reply.reachable()) {
                cpConnected = false;
                lastKnownPlaying = false;
                consecutiveNonCpReplies = 0;
                tracker.onState(reply);
                detail = reply.describe();
            } else if (reply.playing() != null || reply.dialogOpen()) {
                // Genuine ChordPulse state reply (/status, /play, /stop, /load, 409 dialog)
                cpConnected = true;
                lastKnownPlaying = reply.isPlaying();
                consecutiveNonCpReplies = 0;
                tracker.onState(reply);
                detail = reply.describe();
            } else if (reply.ok() && reply.mixer() != null) {
                // Genuine ChordPulse /mixer reply (omits playing; preserve lastKnownPlaying)
                cpConnected = true;
                consecutiveNonCpReplies = 0;
                detail = lastKnownPlaying ? "playing" : "stopped";
            } else if (reply.ok()) {
                // e.g. /window reply {"ok":true} without playing/mixer; keep prior connection state
                detail = cpConnected ? (lastKnownPlaying ? "playing" : "stopped")
                        : "Port 8765 is not ChordPulse (" + reply.describe() + ")";
            } else {
                // Non-ok HTTP reply without playing/dialogOpen (e.g., another app on :8765 returning 404,
                // or cpapi 0.2 returning 404 on /mixer). Treat as offline if never connected or >=2 in a row.
                consecutiveNonCpReplies++;
                if (!cpConnected || consecutiveNonCpReplies >= 2) {
                    cpConnected = false;
                    lastKnownPlaying = false;
                    tracker.onState(CpReply.unreachable("non-ChordPulse HTTP " + reply.httpStatus()));
                    detail = "Port 8765 is not ChordPulse (" + reply.describe() + ")";
                } else {
                    detail = lastKnownPlaying ? "playing" : "stopped";
                }
            }

            if (cpConnected) {
                if (reply.bpm() != null && reply.bpm() > 0) {
                    activeBpm = reply.bpm();
                }
                if (reply.beatsPerBar() != null && reply.beatsPerBar() > 0) {
                    activeBeatsPerBar = reply.beatsPerBar();
                }
                if (reply.style() != null) {
                    activeStyleId = reply.style();
                }
                // Poll-time Ghost Anchor drift guard: if ChordPulse reports unmuted drums/bass while armed, re-mute once
                if (ghostAnchorEnabled && reply.mixer() != null && !ghostEnforceInFlight) {
                    Double drums = reply.mixer().get(CpFader.DRUMS);
                    Double bass = reply.mixer().get(CpFader.BASS);
                    if ((drums != null && drums > 0.001) || (bass != null && bass > 0.001)) {
                        ghostEnforceInFlight = true;
                        needGhostReassert = true;
                        ghostChords = ghostAnchorChordsLevel;
                    }
                }
            }
            connectedSnap = cpConnected;
            playingSnap = connectedSnap && lastKnownPlaying;
            dialogSnap = connectedSnap && reply.dialogOpen();
            titleSnap = activeTitle;
        }
        if (needGhostReassert) {
            double level = ghostChords;
            driver.submit(api -> api.mixer(CpsMixerPatcher.ghostAnchorMix(level), false), r -> {
                synchronized (stateLock) {
                    ghostEnforceInFlight = false;
                }
            });
        }
        String styleName = "";
        if (connectedSnap && reply.style() != null) {
            styleName = styleCatalog.byId(reply.style()).map(CpStyle::name).orElse("Style #" + reply.style());
        }
        publishIfActive(new StudioEvent.TransportStateEvent(
                connectedSnap,
                playingSnap,
                dialogSnap,
                connectedSnap ? reply.style() : null,
                styleName,
                connectedSnap ? reply.bpm() : null,
                connectedSnap ? reply.beatsPerBar() : null,
                titleSnap,
                detail,
                now
        ));
    }

    private StudioEvent.ChordChangedEvent refreshFinalChordLookaheadLocked(long now) {
        if (!clock.running() || activeForm == null || activeForm.chords().isEmpty()) {
            return null;
        }
        int n = activeForm.chords().size();
        int curIdx = Math.clamp(lastPublishedChordIndex, 0, n - 1);
        if (curIdx != n - 1) {
            return null;
        }
        return buildChordEventLocked(curIdx, audiation.isBlanked(), now);
    }

    private StudioEvent.ChordChangedEvent buildChordEventLocked(int idx, boolean blanked, long now) {
        List<PlayedChord> chords = activeForm.chords();
        int n = chords.size();
        ActiveChord curr = HarmonicAdapters.fromPlayedChord(chords.get(idx), activeMoneyNoteSemitone, activeBeatsPerBar);
        ActiveChord next = null;
        if (idx == n - 1
                && queuedSectionIndex != null
                && queuedSectionIndex >= 0
                && queuedSectionIndex < arrangement.size()) {
            JamSection queuedSec = arrangement.get(queuedSectionIndex);
            List<PlayedChord> queuedChords = queuedSec.playedForm().chords();
            if (!queuedChords.isEmpty()) {
                next = HarmonicAdapters.fromPlayedChord(
                        queuedChords.get(0), queuedSec.moneyNoteSemitone(), activeBeatsPerBar);
            }
        }
        if (next == null && n > 1) {
            int nextIdx = activeForm.next(idx);
            if (nextIdx >= 0 && nextIdx < n) {
                next = HarmonicAdapters.fromPlayedChord(chords.get(nextIdx), activeMoneyNoteSemitone, activeBeatsPerBar);
            }
        }
        return new StudioEvent.ChordChangedEvent(
                activeTitle,
                curr,
                next,
                idx,
                n,
                clock.running() ? clock.bpm() : activeBpm,
                activeBeatsPerBar,
                activeSource,
                blanked,
                now
        );
    }

    @Override
    public void close() {
        try {
            driver.submit(ChordPulseApi::stop, null);
        } catch (Exception ignored) {
        }
        driver.close();
    }
}
