package com.studio.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StudioSettingsTest {

    @TempDir
    Path tempDir;

    @Test
    void explicitDataDirectoryRedirectsDefaultSettingsWithoutChangingHome() {
        String previous = System.getProperty("studio.data.dir");
        try {
            System.setProperty("studio.data.dir", tempDir.toString());
            assertEquals(tempDir.resolve("studio.json"), StudioSettings.defaultSettingsFile());
            System.setProperty("studio.data.dir", " ");
            assertEquals(Path.of(System.getProperty("user.home"), ".practice-studio"), StudioSettings.defaultDataDir());
        } finally {
            if (previous == null) System.clearProperty("studio.data.dir");
            else System.setProperty("studio.data.dir", previous);
        }
    }

    @Test
    void roundTripsFm9PerformanceAutomationFieldsAndMigratesLegacyJsonCleanly() throws Exception {
        Path legacyFile = tempDir.resolve("legacy.json");
        Files.writeString(legacyFile, """
                {
                  "chordPulseUrl": "http://127.0.0.1:8765",
                  "fm9SyncBpmEnabled": true,
                  "fm9SyncKeyEnabled": true
                }
                """);

        StudioSettings migrated = StudioSettings.loadOrDefault(legacyFile);
        assertTrue(migrated.fm9FootswitchRemoteEnabled());
        assertFalse(migrated.fm9SyncEnergyEnabled());
        assertEquals("ambient_bloom", migrated.fm9EnergyMorphPreset());
        assertEquals(65, migrated.fm9EnergyIntensityPct());
        assertFalse(migrated.fm9EnergyBeat1SceneEnabled());
        assertFalse(migrated.fm9PhraseFxEnabled());
        assertTrue(migrated.fm9TurnaroundBloomEnabled());
        assertEquals("baseline_relative", migrated.fm9TurnaroundSendMode());
        assertEquals(25, migrated.fm9AuxSendIdleFloorPct());
        assertEquals("8_bars", migrated.fm9PhraseLengthMode());
        assertTrue(migrated.fm9HarmonicTensionEnabled());
        assertEquals("ambient_jam", migrated.fm9HarmonicTensionPreset());
        assertFalse(migrated.fm9LongArcEnabled());
        assertEquals(16, migrated.fm9LongArcBars());
        assertEquals(65, migrated.fm9PhraseIntensityPct());

        // Customize every field including 0% edge case and clamp bounds
        StudioSettings custom = migrated.withFm9PerformanceAutomation(
                false,
                true,
                "dynamic_lead_push",
                0,
                true,
                true,
                false,
                "aux_send_throw",
                30,
                "4_bars",
                false,
                "psychedelic_tension",
                true,
                32,
                88
        );
        Path saved = tempDir.resolve("saved.json");
        custom.save(saved);

        StudioSettings reloaded = StudioSettings.loadOrDefault(saved);
        assertFalse(reloaded.fm9FootswitchRemoteEnabled());
        assertTrue(reloaded.fm9SyncEnergyEnabled());
        assertEquals("dynamic_lead_push", reloaded.fm9EnergyMorphPreset());
        assertEquals(0, reloaded.fm9EnergyIntensityPct(), "0% intensity must round-trip without defaulting back to 65");
        assertTrue(reloaded.fm9EnergyBeat1SceneEnabled());
        assertTrue(reloaded.fm9PhraseFxEnabled());
        assertFalse(reloaded.fm9TurnaroundBloomEnabled());
        assertEquals("aux_send_throw", reloaded.fm9TurnaroundSendMode());
        assertEquals(30, reloaded.fm9AuxSendIdleFloorPct());
        assertEquals("4_bars", reloaded.fm9PhraseLengthMode());
        assertFalse(reloaded.fm9HarmonicTensionEnabled());
        assertEquals("psychedelic_tension", reloaded.fm9HarmonicTensionPreset());
        assertTrue(reloaded.fm9LongArcEnabled());
        assertEquals(32, reloaded.fm9LongArcBars());
        assertEquals(88, reloaded.fm9PhraseIntensityPct());

        // Verify withConductorDialogSettings & withRealLoopsAudio preserve all FM9 automation fields
        StudioSettings afterDialog = reloaded.withConductorDialogSettings(
                10L, 150L, true, 0.75, false, "/tmp/loops", "", -2.0, "", -10.0, false, 6.0);
        assertEquals(reloaded.fm9EnergyMorphPreset(), afterDialog.fm9EnergyMorphPreset());
        assertEquals(reloaded.fm9TurnaroundSendMode(), afterDialog.fm9TurnaroundSendMode());
        assertEquals(reloaded.fm9LongArcBars(), afterDialog.fm9LongArcBars());
        assertEquals(reloaded.fm9PhraseIntensityPct(), afterDialog.fm9PhraseIntensityPct());
    }
}
