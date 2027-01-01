package com.studio.fm9.automation;

import com.studio.events.StudioSettings;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyMorphPreset;
import com.studio.fm9.automation.Fm9HarmonicTensionAnalyzer.TensionPreset;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.PhraseLengthMode;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.TurnaroundSendMode;

/**
 * Immutable persisted configuration bundle for the FM9 Post-Wave-1 Performance Automation Suite
 * (Footswitch Scene Remote, Sync Energy, Phrase-Aware &amp; Harmonic Tension FX).
 */
public record Fm9PerformanceAutomationConfig(
        boolean footswitchRemoteEnabled,
        boolean syncEnergyEnabled,
        EnergyMorphPreset energyMorphPreset,
        int energyIntensityPct,
        boolean energyBeat1SceneEnabled,
        boolean phraseFxEnabled,
        boolean turnaroundBloomEnabled,
        TurnaroundSendMode turnaroundSendMode,
        int auxSendIdleFloorPct,
        PhraseLengthMode phraseLengthMode,
        boolean harmonicTensionEnabled,
        TensionPreset harmonicTensionPreset,
        boolean longArcEnabled,
        int longArcBars,
        int phraseIntensityPct
) {
    public Fm9PerformanceAutomationConfig {
        energyMorphPreset = energyMorphPreset == null ? EnergyMorphPreset.AMBIENT_BLOOM : energyMorphPreset;
        energyIntensityPct = Math.clamp(energyIntensityPct, 0, 100);
        turnaroundSendMode = turnaroundSendMode == null ? TurnaroundSendMode.BASELINE_RELATIVE : turnaroundSendMode;
        auxSendIdleFloorPct = Math.clamp(auxSendIdleFloorPct, 10, 60);
        phraseLengthMode = phraseLengthMode == null ? PhraseLengthMode.EIGHT_BARS : phraseLengthMode;
        harmonicTensionPreset = harmonicTensionPreset == null ? TensionPreset.AMBIENT_JAM : harmonicTensionPreset;
        longArcBars = switch (longArcBars) {
            case 4, 8, 16, 32 -> longArcBars;
            default -> 16;
        };
        phraseIntensityPct = Math.clamp(phraseIntensityPct, 0, 100);
    }

    public static Fm9PerformanceAutomationConfig defaults() {
        return fromSettings(StudioSettings.defaults());
    }

    public static Fm9PerformanceAutomationConfig fromSettings(StudioSettings s) {
        StudioSettings src = s != null ? s : StudioSettings.defaults();
        return new Fm9PerformanceAutomationConfig(
                src.fm9FootswitchRemoteEnabled(),
                src.fm9SyncEnergyEnabled(),
                EnergyMorphPreset.fromWireKey(src.fm9EnergyMorphPreset()),
                src.fm9EnergyIntensityPct(),
                src.fm9EnergyBeat1SceneEnabled(),
                src.fm9PhraseFxEnabled(),
                src.fm9TurnaroundBloomEnabled(),
                TurnaroundSendMode.fromWireKey(src.fm9TurnaroundSendMode()),
                src.fm9AuxSendIdleFloorPct(),
                PhraseLengthMode.fromWireKey(src.fm9PhraseLengthMode()),
                src.fm9HarmonicTensionEnabled(),
                TensionPreset.fromWireKey(src.fm9HarmonicTensionPreset()),
                src.fm9LongArcEnabled(),
                src.fm9LongArcBars(),
                src.fm9PhraseIntensityPct()
        );
    }

    public StudioSettings applyToSettings(StudioSettings base) {
        StudioSettings s = base != null ? base : StudioSettings.defaults();
        return s.withFm9PerformanceAutomation(
                footswitchRemoteEnabled,
                syncEnergyEnabled,
                energyMorphPreset.wireKey(),
                energyIntensityPct,
                energyBeat1SceneEnabled,
                phraseFxEnabled,
                turnaroundBloomEnabled,
                turnaroundSendMode.wireKey(),
                auxSendIdleFloorPct,
                phraseLengthMode.wireKey(),
                harmonicTensionEnabled,
                harmonicTensionPreset.wireKey(),
                longArcEnabled,
                longArcBars,
                phraseIntensityPct
        );
    }

    public boolean needsSceneProbe() {
        return footswitchRemoteEnabled || (syncEnergyEnabled && energyBeat1SceneEnabled);
    }

    public int activeEngineCount() {
        int n = 0;
        if (footswitchRemoteEnabled) {
            n++;
        }
        if (syncEnergyEnabled) {
            n++;
        }
        if (phraseFxEnabled) {
            n++;
        }
        return n;
    }

    public boolean hasActiveModulator() {
        return (syncEnergyEnabled && energyMorphPreset != EnergyMorphPreset.OFF)
                || phraseFxEnabled;
    }

    public Fm9PerformanceAutomationConfig withFootswitchRemoteEnabled(boolean v) {
        return new Fm9PerformanceAutomationConfig(
                v, syncEnergyEnabled, energyMorphPreset, energyIntensityPct, energyBeat1SceneEnabled,
                phraseFxEnabled, turnaroundBloomEnabled, turnaroundSendMode, auxSendIdleFloorPct,
                phraseLengthMode, harmonicTensionEnabled, harmonicTensionPreset, longArcEnabled,
                longArcBars, phraseIntensityPct);
    }

    public Fm9PerformanceAutomationConfig withSyncEnergy(
            boolean enabled, EnergyMorphPreset preset, int intensityPct, boolean beat1Scene
    ) {
        return new Fm9PerformanceAutomationConfig(
                footswitchRemoteEnabled, enabled, preset, intensityPct, beat1Scene,
                phraseFxEnabled, turnaroundBloomEnabled, turnaroundSendMode, auxSendIdleFloorPct,
                phraseLengthMode, harmonicTensionEnabled, harmonicTensionPreset, longArcEnabled,
                longArcBars, phraseIntensityPct);
    }

    public Fm9PerformanceAutomationConfig withPhraseFx(
            boolean enabled, boolean turnaround, TurnaroundSendMode sendMode, int auxFloorPct,
            PhraseLengthMode lengthMode, boolean tension, TensionPreset tensionPreset,
            boolean longArc, int longArcBars, int intensityPct
    ) {
        return new Fm9PerformanceAutomationConfig(
                footswitchRemoteEnabled, syncEnergyEnabled, energyMorphPreset, energyIntensityPct,
                energyBeat1SceneEnabled, enabled, turnaround, sendMode, auxFloorPct, lengthMode,
                tension, tensionPreset, longArc, longArcBars, intensityPct);
    }

    public Fm9PerformanceAutomationConfig withAllModulatorsDisabled() {
        return new Fm9PerformanceAutomationConfig(
                footswitchRemoteEnabled,
                false, energyMorphPreset, energyIntensityPct, false,
                false, turnaroundBloomEnabled, turnaroundSendMode, auxSendIdleFloorPct,
                phraseLengthMode, harmonicTensionEnabled, harmonicTensionPreset,
                longArcEnabled, longArcBars, phraseIntensityPct);
    }
}
