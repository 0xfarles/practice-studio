package com.studio.events;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Typed sealed hierarchy of all internal studio events flowing across
 * {@link StudioEventBus}. Pure Java records (zero Swing/AWT references).
 */
public sealed interface StudioEvent permits
        StudioEvent.ChordChangedEvent,
        StudioEvent.BeatTickEvent,
        StudioEvent.TransportStateEvent,
        StudioEvent.ArrangementLoadedEvent,
        StudioEvent.SectionQueuedEvent,
        StudioEvent.SectionChangedEvent,
        StudioEvent.KeyContextChangedEvent,
        StudioEvent.GhostAnchorChangedEvent,
        StudioEvent.HarmonicEngineChangedEvent,
        StudioEvent.StemMixChangedEvent,
        StudioEvent.MonitorBusChangedEvent,
        StudioEvent.LoopTempoStateEvent,
        StudioEvent.GuitarNoteCapturedEvent,
        StudioEvent.HandPositionChangedEvent,
        StudioEvent.PromptSelectedEvent,
        StudioEvent.MrtStateUpdatedEvent,
        StudioEvent.EnergyGlideEvent,
        StudioEvent.AudiationVisibilityEvent,
        StudioEvent.RecordingStartedEvent,
        StudioEvent.RecordingStoppedEvent,
        StudioEvent.CoachAnalysisCompletedEvent,
        StudioEvent.RigStateUpdatedEvent {

    long timestampNanos();

    /** Published strictly on harmonic chord-boundary or progression-load transitions. */
    record ChordChangedEvent(
            String sessionTitle,
            ActiveChord current,
            ActiveChord next,
            int chordIndex,
            int totalChords,
            int bpm,
            int beatsPerBar,
            HarmonicSource source,
            boolean audiationBlanked,
            long timestampNanos
    ) implements StudioEvent {
        public ChordChangedEvent {
            sessionTitle = sessionTitle == null ? "" : sessionTitle;
            Objects.requireNonNull(source, "source");
        }
    }

    /** High-frequency 60 Hz playhead progress snapshot (subscribe via EDT_COALESCED). */
    record BeatTickEvent(
            double positionTicks,
            int loopTicks,
            int barIndex,
            int beatInBar,
            double beatFraction,
            double beatsUntilChordChange,
            int bpm,
            boolean playing,
            boolean approximate,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** ChordPulse connectivity, transport, style, tempo, and status summary. */
    record TransportStateEvent(
            boolean reachable,
            boolean playing,
            boolean dialogOpen,
            Integer styleId,
            String styleName,
            Integer bpm,
            Integer beatsPerBar,
            String sessionTitle,
            String statusMessage,
            long timestampNanos
    ) implements StudioEvent {
        public TransportStateEvent {
            styleName = styleName == null ? "" : styleName;
            sessionTitle = sessionTitle == null ? "" : sessionTitle;
            statusMessage = statusMessage == null ? "" : statusMessage;
        }
    }

    /** Published when a 1..N section arrangement loads into the harmonic conductor. */
    record ArrangementLoadedEvent(
            String arrangementTitle,
            List<JamSectionSummary> sections,
            int activeSectionIndex,
            long timestampNanos
    ) implements StudioEvent {
        public ArrangementLoadedEvent {
            arrangementTitle = arrangementTitle == null ? "" : arrangementTitle;
            sections = sections == null ? List.of() : List.copyOf(sections);
        }
    }

    /**
     * Published when a section is queued for the next loop boundary, or cancelled
     * ({@code queuedSectionIndex == null}). Carries the target section's ladder
     * metadata so {@code MrtLadderConductor} can fire Pre-Swell immediately.
     */
    record SectionQueuedEvent(
            int currentSectionIndex,
            Integer queuedSectionIndex,
            JamSectionSummary queuedSection,
            double beatsRemaining,
            boolean preSwellEnabled,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** Published once a queued or immediate section switch lands on ChordPulse. */
    record SectionChangedEvent(
            int previousSectionIndex,
            int activeSectionIndex,
            JamSectionSummary activeSection,
            boolean immediateCut,
            boolean preSwellAlreadyFired,
            long timestampNanos
    ) implements StudioEvent {
    }

    /**
     * Published on manual key/mode overrides (Fretboard tab or FM9 Sync bar) or tracks
     * without section key metadata so Tab 5 Sync Key and Fretboard stay synchronized.
     * Blank {@code keyLabel} clears any manual override and returns to track/section auto mode.
     */
    record KeyContextChangedEvent(
            String keyLabel,
            String modeLabel,
            HarmonicSource source,
            boolean manualOverride,
            long timestampNanos
    ) implements StudioEvent {
        public KeyContextChangedEvent {
            keyLabel = keyLabel == null ? "" : keyLabel.strip();
            modeLabel = modeLabel == null ? "" : modeLabel.strip();
            source = source == null ? HarmonicSource.CHORDPULSE_LLM : source;
        }
    }

    /** Published whenever Ghost Anchor (Chords Only) mode toggles or its chords level changes. */
    record GhostAnchorChangedEvent(
            boolean enabled,
            double chordsLevel,
            long timestampNanos
    ) implements StudioEvent {
    }

    /**
     * Published whenever the Performance cockpit switches between ChordPulse and Real Loops,
     * or loads a new Real Loop track with updated stem availability.
     */
    record HarmonicEngineChangedEvent(
            HarmonicSource activeSource,
            String trackTitle,
            double bpm,
            boolean hasGuitarStem,
            boolean hasOtherStem,
            boolean singleBed,
            String activeStemMix,
            double gainDb,
            String audioDevice,
            long timestampNanos
    ) implements StudioEvent {
        public HarmonicEngineChangedEvent {
            Objects.requireNonNull(activeSource, "activeSource");
            trackTitle = trackTitle == null ? "" : trackTitle;
            activeStemMix = activeStemMix == null ? "" : activeStemMix;
            audioDevice = audioDevice == null ? "" : audioDevice;
        }

        public boolean isRealLoopsActive() {
            return activeSource == HarmonicSource.REAL_STEM_LOOPER;
        }
    }

    /** Published when Real Loops stem mix, trim gain, or output audio device changes live. */
    record StemMixChangedEvent(
            String stemMix,
            double gainDb,
            String audioDevice,
            long timestampNanos
    ) implements StudioEvent {
        public StemMixChangedEvent {
            stemMix = stemMix == null ? "" : stemMix;
            audioDevice = audioDevice == null ? "" : audioDevice;
        }
    }

    /** Published when Real Loops secondary Room Monitor routing, gain, or Ghost Mute changes. */
    record MonitorBusChangedEvent(
            String monitorDevice,
            double monitorGainDb,
            boolean muted,
            boolean active,
            String statusNote,
            long timestampNanos
    ) implements StudioEvent {
        public MonitorBusChangedEvent {
            monitorDevice = monitorDevice == null ? "" : monitorDevice;
            statusNote = statusNote == null ? "" : statusNote;
        }
    }

    /** Published when Real Loops live BPM, stretch target, BPM mode, or stretch worker state changes. */
    record LoopTempoStateEvent(
            double nativeBpm,
            double activeBpm,
            double targetBpm,
            String bpmMode,
            boolean stretching,
            String stretcherBackend,
            String statusNote,
            long timestampNanos
    ) implements StudioEvent {
        public LoopTempoStateEvent {
            bpmMode = bpmMode == null ? "" : bpmMode;
            stretcherBackend = stretcherBackend == null ? "" : stretcherBackend;
            statusNote = statusNote == null ? "" : statusNote;
        }
    }

    /** Completed hexaphonic Fishman note event (Phase 2 producer, Phase 3 coach consumer). */
    record GuitarNoteCapturedEvent(
            int stringNumber,
            int fret,
            int midiNote,
            int velocity,
            long startTimeMs,
            long durationMs,
            double bendSemitones,
            boolean slide,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** Smoothed fretting-hand floating viewport window (Phase 2). */
    record HandPositionChangedEvent(
            double smoothedCenterFret,
            int viewportMinFret,
            int viewportMaxFret,
            boolean locked,
            String source,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** Fired when Prompt Roulette pushes a MusicCoCa preset or gain ladder into Hello A2A. */
    record PromptSelectedEvent(
            long windowId,
            String trackId,
            String song,
            String showDate,
            String vibe,
            String presetId,
            boolean ladderCreated,
            boolean sentLive,
            String message,
            double bpm,
            long timestampNanos
    ) implements StudioEvent {
        public PromptSelectedEvent(
                long windowId,
                String trackId,
                String song,
                String showDate,
                String vibe,
                String presetId,
                boolean ladderCreated,
                boolean sentLive,
                String message,
                long timestampNanos
        ) {
            this(windowId, trackId, song, showDate, vibe, presetId, ladderCreated, sentLive, message, 0.0, timestampNanos);
        }
    }

    /** Snapshot of MRT3 Hello A2A bridge connectivity & active preset/prompt state. */
    record MrtStateUpdatedEvent(
            boolean reachable,
            boolean connected,
            boolean playing,
            String modelName,
            String activePromptId,
            String activePromptText,
            List<String> roles,
            long timestampNanos
    ) implements StudioEvent {
        public MrtStateUpdatedEvent {
            modelName = modelName == null ? "" : modelName;
            activePromptId = activePromptId == null ? "" : activePromptId;
            activePromptText = activePromptText == null ? "" : activePromptText;
            roles = roles == null ? List.of() : List.copyOf(roles);
        }
    }

    /** Live MRT3 {@code GlideEngine} energy & ladder-rung snapshot bridged cleanly to {@code studio-fm9}. */
    record EnergyGlideEvent(
            double normalizedEnergy,
            int activeRungIndex,
            int rungCount,
            String activePresetId,
            String activeRungLabel,
            String supersededByOwner,
            boolean lfoRunning,
            boolean holding,
            boolean transitioning,
            long timestampNanos
    ) implements StudioEvent {
        public EnergyGlideEvent {
            normalizedEnergy = Math.clamp(Double.isFinite(normalizedEnergy) ? normalizedEnergy : 0.45, 0.0, 1.0);
            activePresetId = activePresetId == null ? "" : activePresetId;
            activeRungLabel = activeRungLabel == null ? "" : activeRungLabel;
            supersededByOwner = supersededByOwner == null ? "" : supersededByOwner;
        }
    }

    /** Audiation Lock visibility state flip (Phase 3 ear-training mode). */
    record AudiationVisibilityEvent(
            boolean enabled,
            boolean blanked,
            boolean peeking,
            int barInCycle,
            int cycleLengthBars,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** Capture session started (Phase 3). */
    record RecordingStartedEvent(
            String takeId,
            boolean rollingBufferMode,
            long startEpochMs,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** Synchronized capture bundle finalized on disk (Phase 3). */
    record RecordingStoppedEvent(
            String takeId,
            Path bundleDir,
            Path videoPath,
            Path audioPath,
            Path manifestPath,
            double durationSec,
            boolean autoAnalyzeRequested,
            long timestampNanos
    ) implements StudioEvent {
    }

    /** Multimodal AI Coach analysis finished (Phase 3). */
    record CoachAnalysisCompletedEvent(
            String takeId,
            Path reportPath,
            String summary,
            int findingCount,
            long timestampNanos
    ) implements StudioEvent {
    }

    /**
     * Reserved Phase 4 hook for Fractal FM9 signal-chain state and control schema.
     * Unused during Phases 1-3; kept here so coach manifests and snapshots never
     * need breaking schema changes when Phase 4 attaches.
     */
    record RigStateUpdatedEvent(
            boolean connected,
            String presetName,
            int sceneIndex,
            Map<String, Map<String, String>> blockParams,
            String controlSchemaJson,
            long timestampNanos
    ) implements StudioEvent {
        public RigStateUpdatedEvent {
            presetName = presetName == null ? "" : presetName;
            blockParams = blockParams == null ? Map.of() : Map.copyOf(blockParams);
            controlSchemaJson = controlSchemaJson == null ? "" : controlSchemaJson;
        }
    }
}
