package com.studio.app.profile;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.mrt3.control.model.MrtConsoleSnapshot;
import com.studio.events.ChordViewProfileSnapshot;
import com.studio.events.Fm9RigProfileSnapshot;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.harmonic.JamArrangementSpec;
import com.studio.roulette.PromptRoulettePanel.RouletteFilterState;

/**
 * Complete, JSON-serializable Practice Studio v2 Profile Snapshot stored in
 * {@code ~/.practice-studio/profiles/<slug>.profile.json} (and auto-saved to
 * {@code ~/.practice-studio/last-profile.json}).
 *
 * <p>Bundles every practice dimension together so loading a profile restores:
 * <ol>
 *   <li><b>Chord View &amp; Pinned Voicings</b> ({@link ChordViewProfileSnapshot})</li>
 *   <li><b>Harmonic Engine</b> (Real Loops track/BPM/mix/monitor or ChordPulse arrangement/Ghost Anchor)</li>
 *   <li><b>MRT3 Live Console</b> ({@link MrtConsoleSnapshot} — strictly excluding hardware {@code I/O Offset})</li>
 *   <li><b>Prompt Roulette</b> (active SQLite DB + all filters including {@code Near BPM})</li>
 * </ol>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StudioProfileSnapshot(
        int schemaVersion,
        String profileId,
        String name,
        long savedAtEpochMs,
        ChordViewProfileSnapshot chordView,
        HarmonicProfileState harmonic,
        MrtConsoleSnapshot mrtConsole,
        RouletteFilterState roulette,
        FretboardViewProfileSnapshot fretboardView,
        Fm9RigProfileSnapshot fm9Rig
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HarmonicProfileState(
            String activeEngine,
            String realLoopTrackId,
            String realLoopTrackTitle,
            int activeSectionIndex,
            String realLoopStemMix,
            double realLoopTargetBpm,
            String realLoopBpmMode,
            double realLoopGainDb,
            double realLoopMonitorGainDb,
            boolean realLoopMonitorMuted,
            JamArrangementSpec chordPulseArrangement,
            int chordPulseStyleId,
            int chordPulseBpm,
            boolean ghostAnchorEnabled,
            double ghostAnchorChordsLevel,
            boolean preSwellOnQueue,
            boolean audiationEnabled
    ) {
        public HarmonicProfileState {
            activeEngine = (activeEngine == null || activeEngine.isBlank()) ? "CHORDPULSE" : activeEngine.strip();
            realLoopTrackId = realLoopTrackId == null ? "" : realLoopTrackId.strip();
            realLoopTrackTitle = realLoopTrackTitle == null ? "" : realLoopTrackTitle.strip();
            realLoopStemMix = realLoopStemMix == null ? "guitar_plus_keys" : realLoopStemMix.strip();
            realLoopBpmMode = realLoopBpmMode == null ? "locked" : realLoopBpmMode.strip();
        }
    }

    public StudioProfileSnapshot {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
        profileId = profileId == null ? "" : profileId.strip();
        name = (name == null || name.isBlank()) ? "Session" : name.strip();
        chordView = chordView == null ? ChordViewProfileSnapshot.defaults() : chordView;
        fretboardView = fretboardView == null ? FretboardViewProfileSnapshot.defaults() : fretboardView;
    }

    /** Backwards-compatible 8-arg constructor defaulting {@code fretboardView} and {@code fm9Rig}. */
    public StudioProfileSnapshot(
            int schemaVersion,
            String profileId,
            String name,
            long savedAtEpochMs,
            ChordViewProfileSnapshot chordView,
            HarmonicProfileState harmonic,
            MrtConsoleSnapshot mrtConsole,
            RouletteFilterState roulette
    ) {
        this(schemaVersion, profileId, name, savedAtEpochMs, chordView, harmonic, mrtConsole, roulette,
                FretboardViewProfileSnapshot.defaults(), null);
    }

    /** Backwards-compatible 9-arg constructor defaulting {@code fm9Rig} to {@code null}. */
    public StudioProfileSnapshot(
            int schemaVersion,
            String profileId,
            String name,
            long savedAtEpochMs,
            ChordViewProfileSnapshot chordView,
            HarmonicProfileState harmonic,
            MrtConsoleSnapshot mrtConsole,
            RouletteFilterState roulette,
            FretboardViewProfileSnapshot fretboardView
    ) {
        this(schemaVersion, profileId, name, savedAtEpochMs, chordView, harmonic, mrtConsole, roulette,
                fretboardView, null);
    }

    public String shortSummary() {
        String eng = "Empty";
        if (harmonic != null) {
            if ("REAL_LOOPER".equalsIgnoreCase(harmonic.activeEngine()) && !harmonic.realLoopTrackId().isBlank()) {
                String title = harmonic.realLoopTrackTitle().isBlank()
                        ? harmonic.realLoopTrackId() : harmonic.realLoopTrackTitle();
                eng = String.format("Real Loops: %s (%.0f BPM)", title, harmonic.realLoopTargetBpm());
            } else if (harmonic.chordPulseArrangement() != null && harmonic.chordPulseArrangement().title != null) {
                eng = String.format("ChordPulse: %s (%d BPM)",
                        harmonic.chordPulseArrangement().title, harmonic.chordPulseBpm());
            }
        }
        int pins = chordView.pinnedChordCount();
        String pinText = pins == 1 ? "1 pinned chord" : pins + " pinned chords";
        String model = (mrtConsole != null && !mrtConsole.modelName().isBlank())
                ? " · " + mrtConsole.modelName() : "";
        String fm9 = (fm9Rig != null && !fm9Rig.isEmpty()) ? " · " + fm9Rig.shortTag() : "";
        return eng + " · " + pinText + model + fm9;
    }
}
