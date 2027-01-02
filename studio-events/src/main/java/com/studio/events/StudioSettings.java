package com.studio.events;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Persistent studio configuration stored at {@code ~/.practice-studio/studio.json}.
 *
 * <p>Port layout prevents collisions across local bridges:
 * <ul>
 *   <li>{@code 8765} — ChordPulse {@code cpapi.dll} HTTP API</li>
 *   <li>{@code 62422} — Single-owner {@code MrtBridgeServer} for Hello A2A</li>
 *   <li>{@code 8766} — Managed Python MusicCoCa encoder sidecar</li>
 * </ul>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StudioSettings(
        String chordPulseUrl,
        int mrtBridgePort,
        int musicCoCaSidecarPort,
        String mrt3RepoDir,
        String promptIndexDbPath,
        String a2aPresetsDir,
        String helloA2aAppPath,
        String jamDeckCorpusPath,
        long playheadOffsetMillis,
        boolean playheadLoopsWholePage,
        boolean minimizeChordPulseOnConnect,
        long sectionSwitchLeadMillis,
        boolean ghostAnchorDefaultOn,
        double ghostAnchorChordsLevel,
        boolean preSwellLadderOnQueue,
        String realLoopsDir,
        String realLoopsAudioDevice,
        String realLoopsDefaultStemMix,
        double realLoopsGainDb,
        String realLoopsMonitorDevice,
        double realLoopsMonitorGainDb,
        boolean realLoopsMonitorMuted,
        double realLoopsWanderCorridorPct,
        boolean rouletteNearBpmEnabled,
        int rouletteNearBpmTolerance,
        boolean fm9SyncBpmEnabled,
        boolean fm9HeadphonesMode,
        boolean fm9SyncKeyEnabled,
        String fm9PitchSyncMode,
        String fm9ResonatorSyncMode,
        String fm9SynthSyncMode,
        String fm9ResonatorRegister,
        String fm9SynthRegister,
        boolean fm9ResonatorSkipShortChords,
        String fm9MultitapSyncMode,
        String fm9AuxSyncMode,
        boolean fm9FootswitchRemoteEnabled,
        boolean fm9SyncEnergyEnabled,
        String fm9EnergyMorphPreset,
        int fm9EnergyIntensityPct,
        boolean fm9EnergyBeat1SceneEnabled,
        boolean fm9PhraseFxEnabled,
        boolean fm9TurnaroundBloomEnabled,
        String fm9TurnaroundSendMode,
        int fm9AuxSendIdleFloorPct,
        String fm9PhraseLengthMode,
        boolean fm9HarmonicTensionEnabled,
        String fm9HarmonicTensionPreset,
        boolean fm9LongArcEnabled,
        int fm9LongArcBars,
        int fm9PhraseIntensityPct
) {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public static final long DEFAULT_SECTION_SWITCH_LEAD_MS = 120L;
    public static final double DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL = 0.70;
    public static final String DEFAULT_REAL_LOOPS_STEM_MIX = "guitar_plus_keys";
    public static final double DEFAULT_REAL_LOOPS_GAIN_DB = 0.0;
    public static final double DEFAULT_REAL_LOOPS_MONITOR_GAIN_DB = -12.0;
    public static final double DEFAULT_REAL_LOOPS_WANDER_CORRIDOR_PCT = 5.0;
    public static final boolean DEFAULT_ROULETTE_NEAR_BPM_ENABLED = false;
    public static final int DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE = 10;
    public static final int MIN_ROULETTE_NEAR_BPM_TOLERANCE = 2;
    public static final int MAX_ROULETTE_NEAR_BPM_TOLERANCE = 40;
    public static final boolean DEFAULT_FM9_SYNC_BPM_ENABLED = true;
    public static final boolean DEFAULT_FM9_HEADPHONES_MODE = false;
    public static final boolean DEFAULT_FM9_SYNC_KEY_ENABLED = true;
    public static final String DEFAULT_FM9_PITCH_SYNC_MODE = "smart_chords";
    public static final String DEFAULT_FM9_RESONATOR_SYNC_MODE = "live_chords";
    public static final String DEFAULT_FM9_SYNTH_SYNC_MODE = "song_key_drone";
    public static final String DEFAULT_FM9_RESONATOR_REGISTER = "low";
    public static final String DEFAULT_FM9_SYNTH_REGISTER = "low";
    public static final boolean DEFAULT_FM9_RESONATOR_SKIP_SHORT_CHORDS = true;
    public static final String DEFAULT_FM9_MULTITAP_SYNC_MODE = "live_chords";
    public static final String DEFAULT_FM9_AUX_SYNC_MODE = "live_chords";
    public static final boolean DEFAULT_FM9_FOOTSWITCH_REMOTE_ENABLED = true;
    public static final boolean DEFAULT_FM9_SYNC_ENERGY_ENABLED = false;
    public static final String DEFAULT_FM9_ENERGY_MORPH_PRESET = "ambient_bloom";
    public static final int DEFAULT_FM9_ENERGY_INTENSITY_PCT = 65;
    public static final boolean DEFAULT_FM9_ENERGY_BEAT1_SCENE_ENABLED = false;
    public static final boolean DEFAULT_FM9_PHRASE_FX_ENABLED = false;
    public static final boolean DEFAULT_FM9_TURNAROUND_BLOOM_ENABLED = true;
    public static final String DEFAULT_FM9_TURNAROUND_SEND_MODE = "baseline_relative";
    public static final int DEFAULT_FM9_AUX_SEND_IDLE_FLOOR_PCT = 25;
    public static final String DEFAULT_FM9_PHRASE_LENGTH_MODE = "8_bars";
    public static final boolean DEFAULT_FM9_HARMONIC_TENSION_ENABLED = true;
    public static final String DEFAULT_FM9_HARMONIC_TENSION_PRESET = "ambient_jam";
    public static final boolean DEFAULT_FM9_LONG_ARC_ENABLED = false;
    public static final int DEFAULT_FM9_LONG_ARC_BARS = 16;
    public static final int DEFAULT_FM9_PHRASE_INTENSITY_PCT = 65;

    public StudioSettings {
        sectionSwitchLeadMillis = Math.clamp(sectionSwitchLeadMillis, 0L, 1500L);
        ghostAnchorChordsLevel = Math.clamp(
                Double.isFinite(ghostAnchorChordsLevel) && ghostAnchorChordsLevel > 0.0
                        ? ghostAnchorChordsLevel
                        : DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL,
                0.10, 1.00);
        realLoopsDir = realLoopsDir == null ? "" : realLoopsDir.strip();
        realLoopsAudioDevice = realLoopsAudioDevice == null ? "" : realLoopsAudioDevice.strip();
        realLoopsDefaultStemMix = (realLoopsDefaultStemMix == null || realLoopsDefaultStemMix.isBlank())
                ? DEFAULT_REAL_LOOPS_STEM_MIX
                : realLoopsDefaultStemMix.strip();
        realLoopsGainDb = Math.clamp(
                Double.isFinite(realLoopsGainDb) ? realLoopsGainDb : DEFAULT_REAL_LOOPS_GAIN_DB,
                -18.0, 6.0);
        realLoopsMonitorDevice = realLoopsMonitorDevice == null ? "" : realLoopsMonitorDevice.strip();
        realLoopsMonitorGainDb = Math.clamp(
                Double.isFinite(realLoopsMonitorGainDb) ? realLoopsMonitorGainDb : DEFAULT_REAL_LOOPS_MONITOR_GAIN_DB,
                -48.0, 0.0);
        realLoopsWanderCorridorPct = Math.clamp(
                Double.isFinite(realLoopsWanderCorridorPct) && realLoopsWanderCorridorPct > 0.0
                        ? realLoopsWanderCorridorPct
                        : DEFAULT_REAL_LOOPS_WANDER_CORRIDOR_PCT,
                1.0, 12.0);
        rouletteNearBpmTolerance = Math.clamp(
                rouletteNearBpmTolerance > 0 ? rouletteNearBpmTolerance : DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE,
                MIN_ROULETTE_NEAR_BPM_TOLERANCE,
                MAX_ROULETTE_NEAR_BPM_TOLERANCE);
        fm9PitchSyncMode = (fm9PitchSyncMode == null || fm9PitchSyncMode.isBlank())
                ? DEFAULT_FM9_PITCH_SYNC_MODE : fm9PitchSyncMode.strip();
        fm9ResonatorSyncMode = (fm9ResonatorSyncMode == null || fm9ResonatorSyncMode.isBlank())
                ? DEFAULT_FM9_RESONATOR_SYNC_MODE : fm9ResonatorSyncMode.strip();
        fm9SynthSyncMode = (fm9SynthSyncMode == null || fm9SynthSyncMode.isBlank())
                ? DEFAULT_FM9_SYNTH_SYNC_MODE : fm9SynthSyncMode.strip();
        fm9ResonatorRegister = (fm9ResonatorRegister == null || fm9ResonatorRegister.isBlank())
                ? DEFAULT_FM9_RESONATOR_REGISTER : fm9ResonatorRegister.strip();
        fm9SynthRegister = (fm9SynthRegister == null || fm9SynthRegister.isBlank())
                ? DEFAULT_FM9_SYNTH_REGISTER : fm9SynthRegister.strip();
        fm9MultitapSyncMode = (fm9MultitapSyncMode == null || fm9MultitapSyncMode.isBlank())
                ? DEFAULT_FM9_MULTITAP_SYNC_MODE : fm9MultitapSyncMode.strip();
        fm9AuxSyncMode = (fm9AuxSyncMode == null || fm9AuxSyncMode.isBlank())
                ? DEFAULT_FM9_AUX_SYNC_MODE : fm9AuxSyncMode.strip();
        fm9EnergyMorphPreset = (fm9EnergyMorphPreset == null || fm9EnergyMorphPreset.isBlank())
                ? DEFAULT_FM9_ENERGY_MORPH_PRESET : fm9EnergyMorphPreset.strip();
        fm9EnergyIntensityPct = Math.clamp(fm9EnergyIntensityPct, 0, 100);
        fm9TurnaroundSendMode = (fm9TurnaroundSendMode == null || fm9TurnaroundSendMode.isBlank())
                ? DEFAULT_FM9_TURNAROUND_SEND_MODE : fm9TurnaroundSendMode.strip();
        fm9AuxSendIdleFloorPct = Math.clamp(fm9AuxSendIdleFloorPct, 10, 60);
        fm9PhraseLengthMode = (fm9PhraseLengthMode == null || fm9PhraseLengthMode.isBlank())
                ? DEFAULT_FM9_PHRASE_LENGTH_MODE : fm9PhraseLengthMode.strip();
        fm9HarmonicTensionPreset = (fm9HarmonicTensionPreset == null || fm9HarmonicTensionPreset.isBlank())
                ? DEFAULT_FM9_HARMONIC_TENSION_PRESET : fm9HarmonicTensionPreset.strip();
        fm9LongArcBars = normalizeLongArcBars(fm9LongArcBars);
        fm9PhraseIntensityPct = Math.clamp(fm9PhraseIntensityPct, 0, 100);
    }

    private static int normalizeLongArcBars(int bars) {
        return switch (bars) {
            case 4, 8, 16, 32 -> bars;
            default -> DEFAULT_FM9_LONG_ARC_BARS;
        };
    }

    /** Returns a copy with updated Conductor settings dialog fields while preserving all other fields. */
    public StudioSettings withConductorDialogSettings(
            long offsetMs,
            long leadMs,
            boolean ghostDefault,
            double chordsLvl,
            boolean preSwellDefault,
            String loopsDir,
            String saveDev,
            double realGain,
            String saveMon,
            double monGain,
            boolean monitorMuted,
            double wanderPct
    ) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, offsetMs,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, leadMs,
                ghostDefault, chordsLvl, preSwellDefault,
                loopsDir, saveDev, realLoopsDefaultStemMix, realGain,
                saveMon, monGain, monitorMuted, wanderPct,
                rouletteNearBpmEnabled, rouletteNearBpmTolerance,
                fm9SyncBpmEnabled, fm9HeadphonesMode,
                fm9SyncKeyEnabled, fm9PitchSyncMode, fm9ResonatorSyncMode, fm9SynthSyncMode,
                fm9ResonatorRegister, fm9SynthRegister, fm9ResonatorSkipShortChords,
                fm9MultitapSyncMode, fm9AuxSyncMode,
                fm9FootswitchRemoteEnabled, fm9SyncEnergyEnabled, fm9EnergyMorphPreset,
                fm9EnergyIntensityPct, fm9EnergyBeat1SceneEnabled,
                fm9PhraseFxEnabled, fm9TurnaroundBloomEnabled, fm9TurnaroundSendMode,
                fm9AuxSendIdleFloorPct, fm9PhraseLengthMode,
                fm9HarmonicTensionEnabled, fm9HarmonicTensionPreset,
                fm9LongArcEnabled, fm9LongArcBars, fm9PhraseIntensityPct
        );
    }

    /** Returns a copy with updated Real Loops audio routing and gain fields. */
    public StudioSettings withRealLoopsAudio(
            String audioDevice,
            String defaultStemMix,
            double gainDb,
            String monitorDevice,
            double monitorGainDb,
            boolean monitorMuted
    ) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, playheadOffsetMillis,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, sectionSwitchLeadMillis,
                ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellLadderOnQueue,
                realLoopsDir, audioDevice, defaultStemMix, gainDb,
                monitorDevice, monitorGainDb, monitorMuted, realLoopsWanderCorridorPct,
                rouletteNearBpmEnabled, rouletteNearBpmTolerance,
                fm9SyncBpmEnabled, fm9HeadphonesMode,
                fm9SyncKeyEnabled, fm9PitchSyncMode, fm9ResonatorSyncMode, fm9SynthSyncMode,
                fm9ResonatorRegister, fm9SynthRegister, fm9ResonatorSkipShortChords,
                fm9MultitapSyncMode, fm9AuxSyncMode,
                fm9FootswitchRemoteEnabled, fm9SyncEnergyEnabled, fm9EnergyMorphPreset,
                fm9EnergyIntensityPct, fm9EnergyBeat1SceneEnabled,
                fm9PhraseFxEnabled, fm9TurnaroundBloomEnabled, fm9TurnaroundSendMode,
                fm9AuxSendIdleFloorPct, fm9PhraseLengthMode,
                fm9HarmonicTensionEnabled, fm9HarmonicTensionPreset,
                fm9LongArcEnabled, fm9LongArcBars, fm9PhraseIntensityPct
        );
    }

    /** Returns a copy with updated Prompt Roulette Near BPM preferences. */
    public StudioSettings withRouletteNearBpm(boolean enabled, int tolerance) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, playheadOffsetMillis,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, sectionSwitchLeadMillis,
                ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellLadderOnQueue,
                realLoopsDir, realLoopsAudioDevice, realLoopsDefaultStemMix, realLoopsGainDb,
                realLoopsMonitorDevice, realLoopsMonitorGainDb, realLoopsMonitorMuted, realLoopsWanderCorridorPct,
                enabled, tolerance,
                fm9SyncBpmEnabled, fm9HeadphonesMode,
                fm9SyncKeyEnabled, fm9PitchSyncMode, fm9ResonatorSyncMode, fm9SynthSyncMode,
                fm9ResonatorRegister, fm9SynthRegister, fm9ResonatorSkipShortChords,
                fm9MultitapSyncMode, fm9AuxSyncMode,
                fm9FootswitchRemoteEnabled, fm9SyncEnergyEnabled, fm9EnergyMorphPreset,
                fm9EnergyIntensityPct, fm9EnergyBeat1SceneEnabled,
                fm9PhraseFxEnabled, fm9TurnaroundBloomEnabled, fm9TurnaroundSendMode,
                fm9AuxSendIdleFloorPct, fm9PhraseLengthMode,
                fm9HarmonicTensionEnabled, fm9HarmonicTensionPreset,
                fm9LongArcEnabled, fm9LongArcBars, fm9PhraseIntensityPct
        );
    }

    /** Returns a copy with updated FM9 automatic BPM sync preference. */
    public StudioSettings withFm9SyncBpm(boolean enabled) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, playheadOffsetMillis,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, sectionSwitchLeadMillis,
                ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellLadderOnQueue,
                realLoopsDir, realLoopsAudioDevice, realLoopsDefaultStemMix, realLoopsGainDb,
                realLoopsMonitorDevice, realLoopsMonitorGainDb, realLoopsMonitorMuted, realLoopsWanderCorridorPct,
                rouletteNearBpmEnabled, rouletteNearBpmTolerance,
                enabled, fm9HeadphonesMode,
                fm9SyncKeyEnabled, fm9PitchSyncMode, fm9ResonatorSyncMode, fm9SynthSyncMode,
                fm9ResonatorRegister, fm9SynthRegister, fm9ResonatorSkipShortChords,
                fm9MultitapSyncMode, fm9AuxSyncMode,
                fm9FootswitchRemoteEnabled, fm9SyncEnergyEnabled, fm9EnergyMorphPreset,
                fm9EnergyIntensityPct, fm9EnergyBeat1SceneEnabled,
                fm9PhraseFxEnabled, fm9TurnaroundBloomEnabled, fm9TurnaroundSendMode,
                fm9AuxSendIdleFloorPct, fm9PhraseLengthMode,
                fm9HarmonicTensionEnabled, fm9HarmonicTensionPreset,
                fm9LongArcEnabled, fm9LongArcBars, fm9PhraseIntensityPct
        );
    }

    /** Returns a copy with updated FM9 headphone-monitoring voicing preference. */
    public StudioSettings withFm9HeadphonesMode(boolean enabled) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, playheadOffsetMillis,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, sectionSwitchLeadMillis,
                ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellLadderOnQueue,
                realLoopsDir, realLoopsAudioDevice, realLoopsDefaultStemMix, realLoopsGainDb,
                realLoopsMonitorDevice, realLoopsMonitorGainDb, realLoopsMonitorMuted, realLoopsWanderCorridorPct,
                rouletteNearBpmEnabled, rouletteNearBpmTolerance,
                fm9SyncBpmEnabled, enabled,
                fm9SyncKeyEnabled, fm9PitchSyncMode, fm9ResonatorSyncMode, fm9SynthSyncMode,
                fm9ResonatorRegister, fm9SynthRegister, fm9ResonatorSkipShortChords,
                fm9MultitapSyncMode, fm9AuxSyncMode,
                fm9FootswitchRemoteEnabled, fm9SyncEnergyEnabled, fm9EnergyMorphPreset,
                fm9EnergyIntensityPct, fm9EnergyBeat1SceneEnabled,
                fm9PhraseFxEnabled, fm9TurnaroundBloomEnabled, fm9TurnaroundSendMode,
                fm9AuxSendIdleFloorPct, fm9PhraseLengthMode,
                fm9HarmonicTensionEnabled, fm9HarmonicTensionPreset,
                fm9LongArcEnabled, fm9LongArcBars, fm9PhraseIntensityPct
        );
    }

    /** Returns a copy with updated FM9 Live Musical Sync preferences. */
    public StudioSettings withFm9MusicalSync(
            boolean syncKeyEnabled,
            String pitchMode,
            String resonatorMode,
            String synthMode,
            String resonatorRegister,
            String synthRegister,
            boolean resonatorSkipShortChords,
            String multitapMode,
            String auxMode
    ) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, playheadOffsetMillis,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, sectionSwitchLeadMillis,
                ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellLadderOnQueue,
                realLoopsDir, realLoopsAudioDevice, realLoopsDefaultStemMix, realLoopsGainDb,
                realLoopsMonitorDevice, realLoopsMonitorGainDb, realLoopsMonitorMuted, realLoopsWanderCorridorPct,
                rouletteNearBpmEnabled, rouletteNearBpmTolerance,
                fm9SyncBpmEnabled, fm9HeadphonesMode,
                syncKeyEnabled, pitchMode, resonatorMode, synthMode,
                resonatorRegister, synthRegister, resonatorSkipShortChords,
                multitapMode, auxMode,
                fm9FootswitchRemoteEnabled, fm9SyncEnergyEnabled, fm9EnergyMorphPreset,
                fm9EnergyIntensityPct, fm9EnergyBeat1SceneEnabled,
                fm9PhraseFxEnabled, fm9TurnaroundBloomEnabled, fm9TurnaroundSendMode,
                fm9AuxSendIdleFloorPct, fm9PhraseLengthMode,
                fm9HarmonicTensionEnabled, fm9HarmonicTensionPreset,
                fm9LongArcEnabled, fm9LongArcBars, fm9PhraseIntensityPct
        );
    }

    /** Returns a copy with updated FM9 Post-Wave-1 Performance Automation preferences. */
    public StudioSettings withFm9PerformanceAutomation(
            boolean footswitchRemoteEnabled,
            boolean syncEnergyEnabled,
            String energyMorphPreset,
            int energyIntensityPct,
            boolean energyBeat1SceneEnabled,
            boolean phraseFxEnabled,
            boolean turnaroundBloomEnabled,
            String turnaroundSendMode,
            int auxSendIdleFloorPct,
            String phraseLengthMode,
            boolean harmonicTensionEnabled,
            String harmonicTensionPreset,
            boolean longArcEnabled,
            int longArcBars,
            int phraseIntensityPct
    ) {
        return new StudioSettings(
                chordPulseUrl, mrtBridgePort, musicCoCaSidecarPort, mrt3RepoDir, promptIndexDbPath,
                a2aPresetsDir, helloA2aAppPath, jamDeckCorpusPath, playheadOffsetMillis,
                playheadLoopsWholePage, minimizeChordPulseOnConnect, sectionSwitchLeadMillis,
                ghostAnchorDefaultOn, ghostAnchorChordsLevel, preSwellLadderOnQueue,
                realLoopsDir, realLoopsAudioDevice, realLoopsDefaultStemMix, realLoopsGainDb,
                realLoopsMonitorDevice, realLoopsMonitorGainDb, realLoopsMonitorMuted, realLoopsWanderCorridorPct,
                rouletteNearBpmEnabled, rouletteNearBpmTolerance,
                fm9SyncBpmEnabled, fm9HeadphonesMode,
                fm9SyncKeyEnabled, fm9PitchSyncMode, fm9ResonatorSyncMode, fm9SynthSyncMode,
                fm9ResonatorRegister, fm9SynthRegister, fm9ResonatorSkipShortChords,
                fm9MultitapSyncMode, fm9AuxSyncMode,
                footswitchRemoteEnabled, syncEnergyEnabled, energyMorphPreset,
                energyIntensityPct, energyBeat1SceneEnabled,
                phraseFxEnabled, turnaroundBloomEnabled, turnaroundSendMode,
                auxSendIdleFloorPct, phraseLengthMode,
                harmonicTensionEnabled, harmonicTensionPreset,
                longArcEnabled, longArcBars, phraseIntensityPct
        );
    }

    public static StudioSettings defaults() {
        String home = System.getProperty("user.home");
        Path mrt3Repo = Path.of(home, "git", "mrt3-goose");
        return new StudioSettings(
                "http://127.0.0.1:8765",
                62422,
                8766,
                mrt3Repo.toString(),
                mrt3Repo.resolve("data/prompt_index.sqlite").toString(),
                Path.of(home, "Documents", "Magenta", "magenta-rt-v3", "a2a_presets").toString(),
                "",
                Path.of(home, "git", "guitarprodl", "progressions.json").toString(),
                0L,
                false,
                false,
                DEFAULT_SECTION_SWITCH_LEAD_MS,
                false,
                DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL,
                true,
                mrt3Repo.resolve("data/real_loops").toString(),
                "",
                DEFAULT_REAL_LOOPS_STEM_MIX,
                DEFAULT_REAL_LOOPS_GAIN_DB,
                "",
                DEFAULT_REAL_LOOPS_MONITOR_GAIN_DB,
                false,
                DEFAULT_REAL_LOOPS_WANDER_CORRIDOR_PCT,
                DEFAULT_ROULETTE_NEAR_BPM_ENABLED,
                DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE,
                DEFAULT_FM9_SYNC_BPM_ENABLED,
                DEFAULT_FM9_HEADPHONES_MODE,
                DEFAULT_FM9_SYNC_KEY_ENABLED,
                DEFAULT_FM9_PITCH_SYNC_MODE,
                DEFAULT_FM9_RESONATOR_SYNC_MODE,
                DEFAULT_FM9_SYNTH_SYNC_MODE,
                DEFAULT_FM9_RESONATOR_REGISTER,
                DEFAULT_FM9_SYNTH_REGISTER,
                DEFAULT_FM9_RESONATOR_SKIP_SHORT_CHORDS,
                DEFAULT_FM9_MULTITAP_SYNC_MODE,
                DEFAULT_FM9_AUX_SYNC_MODE,
                DEFAULT_FM9_FOOTSWITCH_REMOTE_ENABLED,
                DEFAULT_FM9_SYNC_ENERGY_ENABLED,
                DEFAULT_FM9_ENERGY_MORPH_PRESET,
                DEFAULT_FM9_ENERGY_INTENSITY_PCT,
                DEFAULT_FM9_ENERGY_BEAT1_SCENE_ENABLED,
                DEFAULT_FM9_PHRASE_FX_ENABLED,
                DEFAULT_FM9_TURNAROUND_BLOOM_ENABLED,
                DEFAULT_FM9_TURNAROUND_SEND_MODE,
                DEFAULT_FM9_AUX_SEND_IDLE_FLOOR_PCT,
                DEFAULT_FM9_PHRASE_LENGTH_MODE,
                DEFAULT_FM9_HARMONIC_TENSION_ENABLED,
                DEFAULT_FM9_HARMONIC_TENSION_PRESET,
                DEFAULT_FM9_LONG_ARC_ENABLED,
                DEFAULT_FM9_LONG_ARC_BARS,
                DEFAULT_FM9_PHRASE_INTENSITY_PCT
        );
    }

    public static Path defaultDataDir() {
        String directory = System.getProperty("studio.data.dir");
        if (directory != null && !directory.isBlank()) return Path.of(directory);
        return Path.of(System.getProperty("user.home"), ".practice-studio");
    }

    public static Path defaultSettingsFile() {
        return defaultDataDir().resolve("studio.json");
    }

    /** Loads settings cleanly even from earlier files containing legacy or missing fields. */
    public static StudioSettings loadOrDefault(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return defaults();
        }
        try {
            JsonNode n = MAPPER.readTree(file.toFile());
            if (n == null || !n.isObject()) {
                return defaults();
            }
            StudioSettings def = defaults();
            String repoDir = textOr(n, "mrt3RepoDir", def.mrt3RepoDir);
            String defaultLoops = defaultRealLoopsDir(repoDir);
            return new StudioSettings(
                    textOr(n, "chordPulseUrl", def.chordPulseUrl),
                    intOr(n, "mrtBridgePort", def.mrtBridgePort),
                    intOr(n, "musicCoCaSidecarPort", def.musicCoCaSidecarPort),
                    repoDir,
                    textOr(n, "promptIndexDbPath", def.promptIndexDbPath),
                    textOr(n, "a2aPresetsDir", def.a2aPresetsDir),
                    n.has("helloA2aAppPath") ? n.path("helloA2aAppPath").asText("") : def.helloA2aAppPath,
                    textOr(n, "jamDeckCorpusPath", def.jamDeckCorpusPath),
                    longOr(n, "playheadOffsetMillis", def.playheadOffsetMillis),
                    boolOr(n, "playheadLoopsWholePage", def.playheadLoopsWholePage),
                    boolOr(n, "minimizeChordPulseOnConnect", def.minimizeChordPulseOnConnect),
                    longOr(n, "sectionSwitchLeadMillis", def.sectionSwitchLeadMillis),
                    boolOr(n, "ghostAnchorDefaultOn", def.ghostAnchorDefaultOn),
                    doubleOr(n, "ghostAnchorChordsLevel", def.ghostAnchorChordsLevel),
                    boolOr(n, "preSwellLadderOnQueue", def.preSwellLadderOnQueue),
                    textOr(n, "realLoopsDir", defaultLoops),
                    n.has("realLoopsAudioDevice") ? n.path("realLoopsAudioDevice").asText("") : def.realLoopsAudioDevice,
                    textOr(n, "realLoopsDefaultStemMix", def.realLoopsDefaultStemMix),
                    doubleOr(n, "realLoopsGainDb", def.realLoopsGainDb),
                    n.has("realLoopsMonitorDevice") ? n.path("realLoopsMonitorDevice").asText("") : def.realLoopsMonitorDevice,
                    doubleOr(n, "realLoopsMonitorGainDb", def.realLoopsMonitorGainDb),
                    boolOr(n, "realLoopsMonitorMuted", def.realLoopsMonitorMuted),
                    doubleOr(n, "realLoopsWanderCorridorPct", def.realLoopsWanderCorridorPct),
                    boolOr(n, "rouletteNearBpmEnabled", def.rouletteNearBpmEnabled),
                    intOr(n, "rouletteNearBpmTolerance", def.rouletteNearBpmTolerance),
                    boolOr(n, "fm9SyncBpmEnabled", def.fm9SyncBpmEnabled),
                    boolOr(n, "fm9HeadphonesMode", def.fm9HeadphonesMode),
                    boolOr(n, "fm9SyncKeyEnabled", def.fm9SyncKeyEnabled),
                    textOr(n, "fm9PitchSyncMode", def.fm9PitchSyncMode),
                    textOr(n, "fm9ResonatorSyncMode", def.fm9ResonatorSyncMode),
                    textOr(n, "fm9SynthSyncMode", def.fm9SynthSyncMode),
                    textOr(n, "fm9ResonatorRegister", def.fm9ResonatorRegister),
                    textOr(n, "fm9SynthRegister", def.fm9SynthRegister),
                    boolOr(n, "fm9ResonatorSkipShortChords", def.fm9ResonatorSkipShortChords),
                    textOr(n, "fm9MultitapSyncMode", def.fm9MultitapSyncMode),
                    textOr(n, "fm9AuxSyncMode", def.fm9AuxSyncMode),
                    boolOr(n, "fm9FootswitchRemoteEnabled", def.fm9FootswitchRemoteEnabled),
                    boolOr(n, "fm9SyncEnergyEnabled", def.fm9SyncEnergyEnabled),
                    textOr(n, "fm9EnergyMorphPreset", def.fm9EnergyMorphPreset),
                    anyIntOr(n, "fm9EnergyIntensityPct", def.fm9EnergyIntensityPct),
                    boolOr(n, "fm9EnergyBeat1SceneEnabled", def.fm9EnergyBeat1SceneEnabled),
                    boolOr(n, "fm9PhraseFxEnabled", def.fm9PhraseFxEnabled),
                    boolOr(n, "fm9TurnaroundBloomEnabled", def.fm9TurnaroundBloomEnabled),
                    textOr(n, "fm9TurnaroundSendMode", def.fm9TurnaroundSendMode),
                    anyIntOr(n, "fm9AuxSendIdleFloorPct", def.fm9AuxSendIdleFloorPct),
                    textOr(n, "fm9PhraseLengthMode", def.fm9PhraseLengthMode),
                    boolOr(n, "fm9HarmonicTensionEnabled", def.fm9HarmonicTensionEnabled),
                    textOr(n, "fm9HarmonicTensionPreset", def.fm9HarmonicTensionPreset),
                    boolOr(n, "fm9LongArcEnabled", def.fm9LongArcEnabled),
                    anyIntOr(n, "fm9LongArcBars", def.fm9LongArcBars),
                    anyIntOr(n, "fm9PhraseIntensityPct", def.fm9PhraseIntensityPct)
            );
        } catch (IOException e) {
            return defaults();
        }
    }

    public void save(Path file) throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        MAPPER.writeValue(file.toFile(), this);
    }

    private static String defaultRealLoopsDir(String mrt3RepoDir) {
        if (mrt3RepoDir != null && !mrt3RepoDir.isBlank()) {
            return Path.of(mrt3RepoDir).resolve("data/real_loops").toString();
        }
        return Path.of(System.getProperty("user.home"), "git", "mrt3-goose", "data", "real_loops").toString();
    }

    private static String textOr(JsonNode n, String key, String def) {
        if (!n.has(key) || n.get(key).isNull()) {
            return def;
        }
        String v = n.get(key).asText("");
        return v.isBlank() ? def : v;
    }

    private static int intOr(JsonNode n, String key, int def) {
        return n.has(key) && n.get(key).isNumber() && n.get(key).asInt() > 0 ? n.get(key).asInt() : def;
    }

    private static int anyIntOr(JsonNode n, String key, int def) {
        return n.has(key) && n.get(key).isNumber() ? n.get(key).asInt() : def;
    }

    private static long longOr(JsonNode n, String key, long def) {
        return n.has(key) && n.get(key).isNumber() ? n.get(key).asLong() : def;
    }

    private static double doubleOr(JsonNode n, String key, double def) {
        return n.has(key) && n.get(key).isNumber() ? n.get(key).asDouble() : def;
    }

    private static boolean boolOr(JsonNode n, String key, boolean def) {
        return n.has(key) && n.get(key).isBoolean() ? n.get(key).asBoolean() : def;
    }
}
