package com.studio.harmonic;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

import com.jamdeck.core.model.Progression;
import com.javabot.cp.api.CpFader;
import com.javabot.cp.session.CpSession;
import com.javabot.cp.style.CpStyleCatalog;
import com.studio.events.ActiveChord;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.realloops.RealLoopAudioDecoder;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.harmonic.realloops.WavSectionLooperEngine;

/**
 * Single-owner harmonic engine coordinator enforcing strict mutual exclusion between:
 * <ul>
 *   <li><b>ChordPulse</b> ({@link HarmonicBridgeService}) — AI Jam Architect &amp; Jam Deck vamps</li>
 *   <li><b>Real Loops</b> ({@link WavSectionLooperEngine}) — 48 kHz sample-accurate demixed studio stems</li>
 * </ul>
 *
 * <p>Guarantees that background ChordPulse polling on {@code :8765} can never overwrite
 * {@link StudioEvent.TransportStateEvent} or {@link StudioEvent.ChordChangedEvent} while
 * Real Loops owns the Performance stage, while keeping {@link ConductorTriggerTarget},
 * {@link AudiationController}, hotkeys, {@code SectionStripPanel}, and {@code MrtLadderConductor}
 * 100% unified across both engines.
 */
public final class StudioHarmonicCoordinator implements ConductorTriggerTarget, AutoCloseable {

    public enum ActiveEngine {
        CHORDPULSE,
        REAL_LOOPER
    }

    private final HarmonicBridgeService chordPulse;
    private final WavSectionLooperEngine realLooper;
    private final AudiationController audiation;
    private final StudioEventBus bus;
    private final LongSupplier nanoClock;

    private final Object switchLock = new Object();
    private volatile ActiveEngine activeEngine = ActiveEngine.CHORDPULSE;

    public StudioHarmonicCoordinator(
            HarmonicBridgeService chordPulse,
            WavSectionLooperEngine realLooper,
            AudiationController sharedAudiation,
            StudioEventBus bus,
            LongSupplier nanoClock
    ) {
        this.chordPulse = Objects.requireNonNull(chordPulse, "chordPulse");
        this.realLooper = Objects.requireNonNull(realLooper, "realLooper");
        this.audiation = Objects.requireNonNull(sharedAudiation, "sharedAudiation");
        this.bus = Objects.requireNonNull(bus, "bus");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");

        // ChordPulse starts as the default active engine; Real Loops starts suppressed
        this.chordPulse.setEventsSuppressed(false);
        this.realLooper.setEventsSuppressed(true);
    }

    public ActiveEngine activeEngine() {
        return activeEngine;
    }

    public boolean isRealLoopsActive() {
        return activeEngine == ActiveEngine.REAL_LOOPER;
    }

    public HarmonicBridgeService chordPulse() {
        return chordPulse;
    }

    public WavSectionLooperEngine realLooper() {
        return realLooper;
    }

    public AudiationController audiation() {
        return audiation;
    }

    public CpStyleCatalog styleCatalog() {
        return chordPulse.styleCatalog();
    }

    // --------------------------------------------------- Mutual Exclusion Switches

    /**
     * Loads a prepared {@link RealLoopTrack} into the 48 kHz WAV looper, stopping ChordPulse
     * and suppressing ChordPulse bus events so only Real Loops drives the Performance stage.
     */
    public void loadRealLoopTrack(RealLoopTrack track, boolean autoPlay) throws IOException {
        loadRealLoopTrack(track, autoPlay, 0);
    }

    public void loadRealLoopTrack(RealLoopTrack track, boolean autoPlay, int initialSectionIndex) throws IOException {
        Objects.requireNonNull(track, "track");
        List<LoadedSectionAudio> decoded = RealLoopAudioDecoder.decodeTrack(track);
        loadPreDecodedRealLoopTrack(track, decoded, autoPlay, initialSectionIndex);
    }

    /**
     * Installs already-decoded 48 kHz section buffers into the WAV looper (call on the UI thread
     * after decoding off-EDT via {@link RealLoopAudioDecoder#decodeTrack(RealLoopTrack)}).
     */
    public void loadPreDecodedRealLoopTrack(
            RealLoopTrack track,
            List<LoadedSectionAudio> decodedSections,
            boolean autoPlay
    ) throws IOException {
        loadPreDecodedRealLoopTrack(track, decodedSections, autoPlay, 0);
    }

    /** Installs already-decoded section buffers directly at {@code initialSectionIndex} (one section event). */
    public void loadPreDecodedRealLoopTrack(
            RealLoopTrack track,
            List<LoadedSectionAudio> decodedSections,
            boolean autoPlay,
            int initialSectionIndex
    ) throws IOException {
        Objects.requireNonNull(track, "track");
        Objects.requireNonNull(decodedSections, "decodedSections");
        synchronized (switchLock) {
            if (activeEngine != ActiveEngine.REAL_LOOPER) {
                chordPulse.setEventsSuppressed(true);
                chordPulse.stop();
                activeEngine = ActiveEngine.REAL_LOOPER;
            }
            realLooper.setEventsSuppressed(false);
        }
        realLooper.loadPreDecodedTrack(track, decodedSections, autoPlay, initialSectionIndex);
    }

    /** Switches control cleanly back to ChordPulse, stopping any active Real Loops audio. */
    public void activateChordPulse() {
        boolean switched;
        long now = nanoClock.getAsLong();
        synchronized (switchLock) {
            switched = activeEngine != ActiveEngine.CHORDPULSE;
            if (switched) {
                realLooper.setEventsSuppressed(true);
                realLooper.stop();
                activeEngine = ActiveEngine.CHORDPULSE;
                chordPulse.setEventsSuppressed(false);
            }
        }
        if (switched) {
            bus.publish(new StudioEvent.HarmonicEngineChangedEvent(
                    HarmonicSource.CHORDPULSE_LLM,
                    chordPulse.arrangementTitle(),
                    chordPulse.currentBpm(),
                    false,
                    false,
                    false,
                    "",
                    0.0,
                    "",
                    now
            ));
            chordPulse.reemitCurrentState();
        }
    }

    // --------------------------------------------------- ChordPulse Loaders

    public void loadArrangement(String title, List<JamSection> sections, boolean autoPlay) {
        loadArrangement(title, sections, autoPlay, 0);
    }

    public void loadArrangement(
            String title,
            List<JamSection> sections,
            boolean autoPlay,
            int initialSectionIndex
    ) {
        prepareForChordPulseLoad();
        chordPulse.loadArrangement(title, sections, autoPlay, initialSectionIndex);
    }

    public void loadCpSession(CpSession session, boolean autoPlay) {
        prepareForChordPulseLoad();
        chordPulse.loadCpSession(session, autoPlay);
    }

    public JamDeckToCpsAdapter.CompiledJamVamp loadJamDeckProgression(
            Progression progression, int styleId, int bpm, int beatsPerChord, boolean autoPlay
    ) {
        prepareForChordPulseLoad();
        return chordPulse.loadJamDeckProgression(progression, styleId, bpm, beatsPerChord, autoPlay);
    }

    public void publishManualJamDeckFocus(Progression progression, int focusedIndex) {
        if (activeEngine == ActiveEngine.CHORDPULSE) {
            chordPulse.publishManualJamDeckFocus(progression, focusedIndex);
        }
    }

    private void prepareForChordPulseLoad() {
        boolean switched;
        long now = nanoClock.getAsLong();
        synchronized (switchLock) {
            switched = activeEngine != ActiveEngine.CHORDPULSE;
            if (switched) {
                realLooper.setEventsSuppressed(true);
                realLooper.stop();
                activeEngine = ActiveEngine.CHORDPULSE;
                chordPulse.setEventsSuppressed(false);
            }
        }
        if (switched) {
            bus.publish(new StudioEvent.HarmonicEngineChangedEvent(
                    HarmonicSource.CHORDPULSE_LLM, "", chordPulse.currentBpm(),
                    false, false, false, "", 0.0, "", now));
        }
    }

    // ----------------------------------------------- Unified Transport & Polling

    public void startChordPulsePolling(long periodMillis) {
        chordPulse.startPolling(periodMillis);
    }

    public void awaitChordPulseIdle() {
        chordPulse.awaitIdle();
    }

    public void play() {
        if (isRealLoopsActive()) {
            realLooper.play();
        } else {
            chordPulse.play();
        }
    }

    public void playFromStart() {
        if (isRealLoopsActive()) {
            realLooper.playFromStart();
        } else {
            chordPulse.playFromStart();
        }
    }

    public void stop() {
        if (isRealLoopsActive()) {
            realLooper.stop();
        } else {
            chordPulse.stop();
        }
    }

    public void syncPlayheadToTop() {
        if (isRealLoopsActive()) {
            realLooper.syncPlayheadToTop();
        } else {
            chordPulse.syncPlayheadToTop();
        }
    }

    public void nudgePlayheadBeats(int beats) {
        if (isRealLoopsActive()) {
            realLooper.nudgePlayheadBeats(beats);
        } else {
            chordPulse.nudgePlayheadBeats(beats);
        }
    }

    public void pollPlayheadTick() {
        if (isRealLoopsActive()) {
            realLooper.pollPlayheadTick();
        } else {
            chordPulse.pollPlayheadTick();
        }
    }

    public List<ActiveChord> activeChords() {
        return isRealLoopsActive() ? realLooper.activeChords() : chordPulse.activeChords();
    }

    public List<JamSectionSummary> arrangementSummaries() {
        return isRealLoopsActive() ? realLooper.arrangementSummaries() : chordPulse.arrangementSummaries();
    }

    /** Returns the currently active section summary for whichever engine is active, or {@code null} if none. */
    public JamSectionSummary activeSectionSummary() {
        List<JamSectionSummary> summaries = arrangementSummaries();
        int idx = isRealLoopsActive() ? realLooper.activeSectionIndex() : chordPulse.activeSectionIndex();
        if (idx >= 0 && idx < summaries.size()) {
            return summaries.get(idx);
        }
        return null;
    }

    public String arrangementTitle() {
        return isRealLoopsActive() ? realLooper.arrangementTitle() : chordPulse.arrangementTitle();
    }

    public int currentBpm() {
        return isRealLoopsActive() ? realLooper.currentBpm() : chordPulse.currentBpm();
    }

    public int currentStyleId() {
        return chordPulse.currentStyleId();
    }

    public boolean isPreSwellOnQueue() {
        return isRealLoopsActive() ? realLooper.isPreSwellOnQueue() : chordPulse.isPreSwellOnQueue();
    }

    public boolean isGhostAnchorEnabled() {
        return chordPulse.isGhostAnchorEnabled();
    }

    public void setGhostAnchorEnabled(boolean enabled) {
        chordPulse.setGhostAnchorEnabled(enabled);
    }

    public void setStyle(int styleId, boolean keepTempo) {
        chordPulse.setStyle(styleId, keepTempo);
    }

    public void setTempo(int bpm) {
        chordPulse.setTempo(bpm);
    }

    public void setMixer(Map<CpFader, Double> faders, boolean reset) {
        chordPulse.setMixer(faders, reset);
    }

    // -------------------------------------------------- Real Loops Live Controls

    public void setRealLoopsStemMix(StemMixMode mode) {
        realLooper.setStemMixMode(mode);
    }

    public void setRealLoopsGainDb(double gainDb) {
        realLooper.setGainDb(gainDb);
    }

    public void setRealLoopsAudioDevice(String deviceName) throws IOException {
        realLooper.setAudioDevice(deviceName);
    }

    public void setRealLoopsMonitorDevice(String deviceName) {
        realLooper.setMonitorDevice(deviceName);
    }

    public void setRealLoopsMonitorGainDb(double gainDb) {
        realLooper.setMonitorGainDb(gainDb);
    }

    public void setRealLoopsMonitorMuted(boolean muted) {
        realLooper.setMonitorMuted(muted);
    }

    public void toggleRealLoopsMonitorMuted() {
        realLooper.toggleMonitorMuted();
    }

    public double setRealLoopsTargetBpm(double targetBpm) {
        return realLooper.requestTargetBpm(targetBpm);
    }

    public double resetRealLoopsBpm() {
        return realLooper.resetToNativeBpm();
    }

    public double realLoopsNativeBpm() {
        return realLooper.nativeBpm();
    }

    public double realLoopsActiveBpm() {
        return realLooper.activeBpm();
    }

    public double realLoopsTargetBpm() {
        return realLooper.targetBpm();
    }

    public String realLoopsStretcherBackend() {
        return realLooper.stretcherBackendName();
    }

    public List<String> listAudioOutputDevices() {
        return realLooper.listOutputDevices();
    }

    // ----------------------------------------------- ConductorTriggerTarget SPI

    @Override
    public void queueSection(int sectionIndex) {
        if (isRealLoopsActive()) {
            realLooper.queueSection(sectionIndex);
        } else {
            chordPulse.queueSection(sectionIndex);
        }
    }

    @Override
    public void queueNextSection() {
        if (isRealLoopsActive()) {
            realLooper.queueNextSection();
        } else {
            chordPulse.queueNextSection();
        }
    }

    @Override
    public void queuePrevSection() {
        if (isRealLoopsActive()) {
            realLooper.queuePrevSection();
        } else {
            chordPulse.queuePrevSection();
        }
    }

    @Override
    public void cancelQueuedSection() {
        if (isRealLoopsActive()) {
            realLooper.cancelQueuedSection();
        } else {
            chordPulse.cancelQueuedSection();
        }
    }

    @Override
    public void switchSectionNow(int sectionIndex) {
        if (isRealLoopsActive()) {
            realLooper.switchSectionNow(sectionIndex);
        } else {
            chordPulse.switchSectionNow(sectionIndex);
        }
    }

    @Override
    public void toggleGhostAnchor() {
        if (isRealLoopsActive()) {
            realLooper.toggleMonitorMuted();
        } else {
            chordPulse.toggleGhostAnchor();
        }
    }

    @Override
    public void setPreSwellOnQueue(boolean enabled) {
        // Keep Pre-Swell synchronized across BOTH engines so switching modes preserves user preference!
        chordPulse.setPreSwellOnQueue(enabled);
        realLooper.setPreSwellOnQueue(enabled);
    }

    @Override
    public void close() {
        realLooper.close();
        chordPulse.close();
    }
}
