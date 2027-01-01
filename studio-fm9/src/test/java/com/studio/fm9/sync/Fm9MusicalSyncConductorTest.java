package com.studio.fm9.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.HarmonicSource;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9MusicalSyncConductorTest {

    @Test
    void syncsPitchResonatorSynthObeysOrdinalZeroPreservesUndoAndHonorsPauseGuard() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            // Place PITCH 1 (Dual Diatonic), RESONATOR 1 (CHORDAL -78%), SYNTH 1 (ENV ONLY) on grid
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setBypass("PITCH", 1, false));

            assertTrue(client.addBlock("RESONATOR", 1, "post").ok());
            assertTrue(client.setType("RESONATOR", 1, "CHORDAL").ok());
            assertTrue(client.setParam("RESONATOR", 1, "RESONATOR_FDBK1", -78.0).ok());
            assertTrue(client.setParam("RESONATOR", 1, "RESONATOR_MASTERFDBK", 100.0).ok());
            assertTrue(client.setBypass("RESONATOR", 1, false));

            assertTrue(client.addBlock("SYNTH", 1, "post").ok());
            assertTrue(client.setParam("SYNTH", 1, "SYNTH_SHIFT1", 0.0).ok());
            assertTrue(client.setParam("SYNTH", 1, "SYNTH_SHIFT2", 0.0).ok());
            assertTrue(client.setParam("SYNTH", 1, "SYNTH_SHIFT3", 0.0).ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK1", "ENV ONLY").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK2", "ENV ONLY").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK3", "ENV ONLY").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TYPE1", "TRIANGLE").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TYPE2", "SAWTOOTH").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TYPE3", "TRIANGLE").ok());
            assertTrue(client.setBypass("SYNTH", 1, false));

            // Arm Undo BEFORE live musical sync starts; must stay 100% preserved!
            assertTrue(client.armPreApplyUndoSnapshot("Pre-Sync Snapshot").isPresent());
            assertTrue(client.snapshotStatus().undoAvailable());

            // Feed live snapshot into conductor
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            // 1. Load A Major arrangement -> tests ORDINAL-0 quirk on PITCH_KEY ("A "), PITCH_SCALE ("IONIAN MAJ"), RESONATOR_CHORD ("MAJOR")!
            JamSectionSummary aMajSec = new JamSectionSummary(
                    "A", "Verse", "", "A", "Major", 8, 110, "", null, "A · D · E");
            bus.publish(new StudioEvent.ArrangementLoadedEvent("A Major Test", List.of(aMajSec), 0, System.nanoTime()));
            sync.awaitIdleForTest();

            FullRigSnapshot afterAMaj = client.readFullRigSnapshot();
            RigBlockSnapshot pit = block(afterAMaj, "PITCH");
            RigBlockSnapshot reso = block(afterAMaj, "RESONATOR");
            RigBlockSnapshot syn = block(afterAMaj, "SYNTH");

            assertEquals("A", pit.params().get("PITCH_KEY").optionLabel());
            assertEquals("IONIAN MAJ", pit.params().get("PITCH_SCALE").optionLabel());
            assertEquals("MAJOR", reso.params().get("RESONATOR_CHORD").optionLabel());
            assertEquals(220.0, reso.params().get("RESONATOR_FREQ").numericValue(), 1.5); // 2x A2 = 220 Hz
            assertEquals(110.0, syn.params().get("SYNTH_FREQ1").numericValue(), 0.8);     // A2
            assertEquals(164.81, syn.params().get("SYNTH_FREQ2").numericValue(), 1.2);   // E3 (5th)
            assertEquals(220.0, syn.params().get("SYNTH_FREQ3").numericValue(), 1.8);    // A3 (Oct)

            // 2. Switch to A Minor section + send borrowed V7 chord (E7, 4 beats) -> PITCH Smart Chords jumps to A HARM. MINOR, RESO -> E DOMINANT 7!
            JamSectionSummary aMinSec = new JamSectionSummary(
                    "B", "Solo", "", "A", "Minor", 8, 110, "", null, "Am · Dm · E7");
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, aMinSec, false, false, System.nanoTime()));
            sync.awaitIdleForTest();

            ActiveChord e7 = ActiveChord.of(4, "E7", ChordQualityKind.DOM7, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "Solo", e7, null, 0, 1, 110, 4, HarmonicSource.REAL_STEM_LOOPER, false, System.nanoTime()));
            sync.awaitIdleForTest();

            FullRigSnapshot afterE7 = client.readFullRigSnapshot();
            assertEquals("A", block(afterE7, "PITCH").params().get("PITCH_KEY").optionLabel());
            assertEquals("HARM. MINOR", block(afterE7, "PITCH").params().get("PITCH_SCALE").optionLabel());
            assertEquals("DOMINANT 7", block(afterE7, "RESONATOR").params().get("RESONATOR_CHORD").optionLabel());
            assertEquals(164.81, block(afterE7, "RESONATOR").params().get("RESONATOR_FREQ").numericValue(), 1.5);

            // 3. Rapid 1-beat chord (< 2.0 beats) does NOT retune Resonator when guard is enabled
            ActiveChord fastCmaj7 = ActiveChord.of(0, "Cmaj7", ChordQualityKind.MAJ7, "", null, null, 0, 1, 1.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "Solo", fastCmaj7, null, 0, 1, 110, 4, HarmonicSource.REAL_STEM_LOOPER, false, System.nanoTime()));
            sync.awaitIdleForTest();
            FullRigSnapshot afterFast = client.readFullRigSnapshot();
            assertEquals("MINOR", block(afterFast, "RESONATOR").params().get("RESONATOR_CHORD").optionLabel(),
                    "1-beat chord should fall back to song tonic chord (A Minor)");

            // 4. Positive-feedback Resonator switches dynamically to 1x Hz (no 2x doubling)!
            assertTrue(client.setParam("RESONATOR", 1, "RESONATOR_FDBK1", 70.0).ok());
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sync.awaitIdleForTest();
            FullRigSnapshot afterPosFdbk = client.readFullRigSnapshot();
            assertEquals(110.0, block(afterPosFdbk, "RESONATOR").params().get("RESONATOR_FREQ").numericValue(), 1.0);

            // 4b. Non-zero SYNTH_SHIFT1 (-12 st) pre-compensates SYNTH_FREQ1 by 2x without modifying SYNTH_SHIFT1!
            assertTrue(client.setParam("SYNTH", 1, "SYNTH_SHIFT1", -12.0).ok());
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sync.awaitIdleForTest();
            FullRigSnapshot afterShift = client.readFullRigSnapshot();
            assertEquals(-12.0, block(afterShift, "SYNTH").params().get("SYNTH_SHIFT1").numericValue(), 0.01);
            assertEquals(220.0, block(afterShift, "SYNTH").params().get("SYNTH_FREQ1").numericValue(), 1.5);

            // 5. Pause guard (simulating staged plan or busy worker) suppresses MIDI writes until released
            AtomicBoolean paused = new AtomicBoolean(true);
            sync.setPausedSupplier(paused::get);
            sim.clearTransmittedFrames();
            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    "E", "Dorian", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();
            assertTrue(sim.transmittedFrames().isEmpty(), "Zero SysEx frames allowed while paused/staged!");

            paused.set(false);
            sync.onPauseReleased();
            sync.awaitIdleForTest();
            FullRigSnapshot afterResume = client.readFullRigSnapshot();
            assertEquals("E", block(afterResume, "PITCH").params().get("PITCH_KEY").optionLabel());
            assertEquals("DORIAN", block(afterResume, "PITCH").params().get("PITCH_SCALE").optionLabel());

            // 6. Undo snapshot armed before ALL musical sync writes is 100% preserved!
            assertTrue(client.snapshotStatus().undoAvailable());
            assertEquals("Pre-Sync Snapshot", client.snapshotStatus().undoSummary());
        } finally {
            bus.close();
        }
    }

    @Test
    void skipsNonDiatonicPitchStandardFilterTrackedRingModStandardPeqTrackedSynthAndModifierDrivenPids() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            // Free 2 bypassed blocks on Preset 017 so all 5 test blocks fit cleanly on Row 3
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.deleteCell(2, 7, true).ok());

            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Virtual Capo").ok());

            // Standard Peaking FILTER (Solo Boost) must NOT be synced!
            assertTrue(client.addBlock("FILTER", 1, "post").ok());
            assertTrue(client.setType("FILTER", 1, "Peaking").ok());

            // RINGMOD with TRACK=ON (internal pitch detector) must NOT be synced!
            assertTrue(client.addBlock("RINGMOD", 1, "post").ok());
            assertTrue(client.setEnum("RINGMOD", 1, "RINGMOD_TRACK", "ON").ok());

            // Standard tone-shaping PEQ (low Q = 0.7) must NOT be synced!
            assertTrue(client.addBlock("PEQ", 1, "post").ok());
            assertTrue(client.setParam("PEQ", 1, "PEQ_Q2", 0.8).ok());

            assertTrue(client.addBlock("SYNTH", 1, "post").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK1", "PITCH+ENV").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK2", "PITCH+ENV").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK3", "PITCH+ENV").ok());

            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sim.clearTransmittedFrames();

            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    "G", "Mixolydian", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();
            assertTrue(sim.transmittedFrames().isEmpty(),
                    "Virtual Capo, Peaking Filter, Tracked RingMod, Standard PEQ, and PITCH+ENV Synth must receive zero sync frames");

            // Now switch PITCH to Dual Diatonic, attach modifier to PITCH_KEY (pid 8), verify only PITCH_SCALE sends
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_KEY", "C").ok());
            sim.attachModifier(0, 10, 110, Fm9MusicalMath.PID_PITCH_KEY);
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sync.awaitIdleForTest();

            FullRigSnapshot after = client.readFullRigSnapshot();
            assertEquals("C", block(after, "PITCH").params().get("PITCH_KEY").optionLabel(),
                    "Modifier-driven PITCH_KEY must not be overwritten");
            assertEquals("MIXOLYDIAN", block(after, "PITCH").params().get("PITCH_SCALE").optionLabel(),
                    "Non-modifier PITCH_SCALE must still sync");
            assertFalse(sync.statusSnapshot().blockStatuses().isEmpty());
        } finally {
            bus.close();
        }
    }

    @Test
    void liveChordsTrackMultitapCombFilterAndSkipNormalMultitapDelays() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            // Preset 017 starts with MULTITAP 1 on grid!
            // 1. A.H. Lead Long (non-key-tuned) must receive ZERO sync writes!
            assertTrue(client.setType("MULTITAP", 1, "A.H. Lead Long").ok());
            assertTrue(client.setBypass("MULTITAP", 1, false));
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sim.clearTransmittedFrames();

            ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", em7, null, 1, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();
            assertTrue(sim.transmittedFrames().isEmpty(),
                    "A.H. Lead Long Multitap must not be touched by live key/chord sync");

            // 2. Switch MULTITAP 1 to Comb Filter Delay -> live Em7 and A7 chords retune COMBTIME1..4 automatically!
            assertTrue(client.setType("MULTITAP", 1, "Comb Filter Delay").ok());
            assertTrue(client.setParam("MULTITAP", 1, "MULTITAP_COMBGAIN1", 72.0).ok());
            assertTrue(client.setParam("MULTITAP", 1, "MULTITAP_MSTRCOMBGAIN", 100.0).ok());
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sync.awaitIdleForTest();

            RigBlockSnapshot afterEm7 = block(client.readFullRigSnapshot(), "MULTITAP");
            assertEquals(12.13, afterEm7.params().get("MULTITAP_COMBTIME1").numericValue(), 0.2, "Em7 root E2");
            assertEquals(10.20, afterEm7.params().get("MULTITAP_COMBTIME2").numericValue(), 0.2, "Em7 m3 G2");

            ActiveChord a7 = ActiveChord.of(9, "A7", ChordQualityKind.DOM7, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", a7, null, 2, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();

            RigBlockSnapshot afterA7 = block(client.readFullRigSnapshot(), "MULTITAP");
            assertEquals(9.09, afterA7.params().get("MULTITAP_COMBTIME1").numericValue(), 0.2, "A7 root A2 (110 Hz -> 9.09 ms)");
            assertEquals(7.22, afterA7.params().get("MULTITAP_COMBTIME2").numericValue(), 0.2, "A7 M3 C#3 (138.6 Hz -> 7.22 ms)");
        } finally {
            bus.close();
        }
    }

    @Test
    void wave1EnginesTrackRichManualResonatorFilterCombRingModAndHarmonicPeqLive() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            // Remove heavy unused blocks on Preset 017 so all 4 Wave 1 blocks sit comfortably on the grid
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.deleteCell(2, 7, true).ok());

            // 1. RESONATOR in MANUAL mode (negative feedback -> 2x octave law)
            assertTrue(client.addBlock("RESONATOR", 1, "post").ok());
            assertTrue(client.setType("RESONATOR", 1, "MANUAL").ok());
            assertTrue(client.setParam("RESONATOR", 1, "RESONATOR_FDBK1", -76.0).ok());
            assertTrue(client.setParam("RESONATOR", 1, "RESONATOR_MASTERFDBK", 100.0).ok());
            assertTrue(client.setBypass("RESONATOR", 1, false));

            // 2. FILTER in Feedback Comb mode
            assertTrue(client.addBlock("FILTER", 1, "post").ok());
            assertTrue(client.setType("FILTER", 1, "Feedback Comb").ok());
            assertTrue(client.setBypass("FILTER", 1, false));

            // 3. RINGMOD CLASSIC (TRACK=OFF, FINE=2.0 -> proves fine pre-compensation!)
            assertTrue(client.addBlock("RINGMOD", 1, "post").ok());
            assertTrue(client.setType("RINGMOD", 1, "CLASSIC").ok());
            assertTrue(client.setEnum("RINGMOD", 1, "RINGMOD_TRACK", "OFF").ok());
            assertTrue(client.setParam("RINGMOD", 1, "RINGMOD_FINE", 2.0).ok());
            assertTrue(client.setBypass("RINGMOD", 1, false));

            // 4. PEQ Harmonic Bank (all 5 bands Peaking, Q=5.0)
            assertTrue(client.addBlock("PEQ", 1, "post").ok());
            for (int b = 1; b <= 5; b++) {
                assertTrue(client.setEnum("PEQ", 1, "PEQ_TYPE" + b, "Peaking").ok());
                assertTrue(client.setParam("PEQ", 1, "PEQ_Q" + b, 5.0).ok());
            }
            assertTrue(client.setBypass("PEQ", 1, false));

            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            // Fire Esus2 (true sus2 voicing impossible in FM9 CHORDAL mode!)
            ActiveChord esus2 = ActiveChord.of(4, "Esus2", ChordQualityKind.SUS2, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", esus2, null, 1, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();

            FullRigSnapshot afterEsus2 = client.readFullRigSnapshot();
            // RESONATOR MANUAL Esus2 (E2, F#2, B2, E3) * 2x neg-fdbk = 164.8, 185.0, 246.9, 329.6 Hz!
            RigBlockSnapshot reso1 = block(afterEsus2, "RESONATOR");
            assertEquals(164.8, reso1.params().get("RESONATOR_FREQ1").numericValue(), 2.5, "Esus2 Root (2x)");
            assertEquals(185.0, reso1.params().get("RESONATOR_FREQ2").numericValue(), 2.5, "Esus2 Maj2 F# (2x)");
            assertEquals(246.9, reso1.params().get("RESONATOR_FREQ3").numericValue(), 3.0, "Esus2 5th B (2x)");
            assertEquals(329.6, reso1.params().get("RESONATOR_FREQ4").numericValue(), 4.0, "Esus2 Octave E (2x)");

            // FILTER Feedback Comb: E2 (82.4 Hz) -> 12.13 ms
            assertEquals(12.13, block(afterEsus2, "FILTER").params().get("FILTER_COMBTIME").numericValue(), 0.2);

            // RINGMOD: E3 (164.8 Hz) / FINE(2.0) = 82.4 Hz coarse
            assertEquals(82.4, block(afterEsus2, "RINGMOD").params().get("RINGMOD_COARSE").numericValue(), 1.5);

            // PEQ Clarity & De-Mud Bank: Band 1 mud carve E3 (164.8 Hz) + Bands 2..5 upper chime E4, F#4, B4, E5
            RigBlockSnapshot peq1 = block(afterEsus2, "PEQ");
            assertEquals(164.8, peq1.params().get("PEQ_FREQ1").numericValue(), 2.5, "Band 1 mud carve = E3");
            assertEquals(329.6, peq1.params().get("PEQ_FREQ2").numericValue(), 4.5, "Band 2 chime = E4");
            assertEquals(370.0, peq1.params().get("PEQ_FREQ3").numericValue(), 5.0, "Band 3 chime = F#4");
            assertEquals(493.9, peq1.params().get("PEQ_FREQ4").numericValue(), 6.5, "Band 4 chime = B4");
            assertEquals(659.3, peq1.params().get("PEQ_FREQ5").numericValue(), 8.0, "Band 5 chime = E5");

            // Fire Amaj9 (R, 3, 7, 9 = A2, C#3, G#3, B3)!
            ActiveChord amaj9 = ActiveChord.of(9, "Amaj9", ChordQualityKind.MAJ9, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", amaj9, null, 2, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();

            FullRigSnapshot afterAmaj9 = client.readFullRigSnapshot();
            RigBlockSnapshot reso2 = block(afterAmaj9, "RESONATOR");
            assertEquals(220.0, reso2.params().get("RESONATOR_FREQ1").numericValue(), 3.0, "Amaj9 Root A (2x)");
            assertEquals(277.2, reso2.params().get("RESONATOR_FREQ2").numericValue(), 3.5, "Amaj9 Maj3 C# (2x)");
            assertEquals(415.3, reso2.params().get("RESONATOR_FREQ3").numericValue(), 5.0, "Amaj9 Maj7 G# (2x)");
            assertEquals(493.9, reso2.params().get("RESONATOR_FREQ4").numericValue(), 6.0, "Amaj9 9th B (2x)");

            // FILTER Comb: A2 (110 Hz) -> 9.09 ms; RINGMOD: A3 (220 Hz) / 2.0 = 110 Hz
            assertEquals(9.09, block(afterAmaj9, "FILTER").params().get("FILTER_COMBTIME").numericValue(), 0.2);
            assertEquals(110.0, block(afterAmaj9, "RINGMOD").params().get("RINGMOD_COARSE").numericValue(), 1.5);
        } finally {
            bus.close();
        }
    }

    @Test
    void h1_sectionThenChordInsideDebounceStillRunsFullSyncForSongKeySynthAndBypassedPitch() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        // Non-zero debounce (60 ms) matching production 35 ms window where SectionChanged + ChordChanged fire back to back
        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 60L)) {

            Fm9DeviceClient client = engine.deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.deleteCell(2, 7, true).ok());
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_KEY", "E").ok());
            assertTrue(client.setBypass("PITCH", 1, true)); // Bypassed PITCH must still receive song/section key sync!

            assertTrue(client.addBlock("SYNTH", 1, "post").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK1", "ENV ONLY").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TYPE1", "TRIANGLE").ok());
            assertTrue(client.setParam("SYNTH", 1, "SYNTH_FREQ1", 82.41).ok());
            assertTrue(client.setBypass("SYNTH", 1, false));

            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());
            sync.awaitIdleForTest();

            // Section changes to G Dorian, immediately followed by Gm7 chord inside the 60 ms debounce!
            JamSectionSummary secG = new JamSectionSummary(
                    "s2", "G Groove", "groove", "G", "Dorian", 8, 110, "", null, "Gm7");
            ActiveChord gm7 = ActiveChord.of(7, "Gm7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, secG, false, false, System.nanoTime()));
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", gm7, null, 1, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();

            FullRigSnapshot after = client.readFullRigSnapshot();
            assertEquals("G", block(after, "PITCH").params().get("PITCH_KEY").optionLabel(),
                    "H1: Bypassed PITCH must receive section key sync even when ChordChanged follows within debounce");
            assertEquals(98.0, block(after, "SYNTH").params().get("SYNTH_FREQ1").numericValue(), 0.6,
                    "H1: song_key_drone SYNTH must retune to G2 (98 Hz) even when ChordChanged follows within debounce");
        } finally {
            bus.close();
        }
    }

    @Test
    void m1_topologyChangeWhilePausedFlushesFullSyncOnPauseRelease() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        java.util.concurrent.atomic.AtomicBoolean paused = new java.util.concurrent.atomic.AtomicBoolean(false);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            sync.setPausedSupplier(paused::get);
            Fm9DeviceClient client = engine.deviceClient();
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            // Set song key while no PITCH block exists yet
            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    "G", "Dorian", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();

            // Pause, install PITCH 1 (starts on default key A), notify rig update while paused, then release pause
            paused.set(true);
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setEnum("PITCH", 1, "PITCH_KEY", "C").ok());
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            paused.set(false);
            sync.onPauseReleased();
            sync.awaitIdleForTest();

            assertEquals("G", block(client.readFullRigSnapshot(), "PITCH").params().get("PITCH_KEY").optionLabel(),
                    "M1: Rig topology change observed while paused must flush full sync once pause releases");
        } finally {
            bus.close();
        }
    }

    @Test
    void m2_chordTaskHittingPauseDoesNotOverwritePendingFullSync() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        java.util.concurrent.atomic.AtomicBoolean paused = new java.util.concurrent.atomic.AtomicBoolean(false);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 40L)) {

            sync.setPausedSupplier(paused::get);
            Fm9DeviceClient client = engine.deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("SYNTH", 1, "post").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TRACK1", "ENV ONLY").ok());
            assertTrue(client.setEnum("SYNTH", 1, "SYNTH_TYPE1", "TRIANGLE").ok());
            assertTrue(client.setParam("SYNTH", 1, "SYNTH_FREQ1", 82.41).ok());
            assertTrue(client.setBypass("SYNTH", 1, false));
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            // Queue a chord-only task (40 ms debounce), then BEFORE it runs: pause AND publish a section key change!
            ActiveChord em7 = ActiveChord.of(4, "Em7", ChordQualityKind.MIN7, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", em7, null, 1, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            paused.set(true);
            JamSectionSummary secD = new JamSectionSummary(
                    "sD", "D Groove", "groove", "D", "Dorian", 8, 110, "", null, "Dm7");
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, secD, false, false, System.nanoTime()));
            // Let the previously scheduled chord-only task wake up and hit pausedSupplier == true!
            Thread.sleep(90L);

            paused.set(false);
            sync.onPauseReleased();
            sync.awaitIdleForTest();

            assertEquals(146.83, block(client.readFullRigSnapshot(), "SYNTH").params().get("SYNTH_FREQ1").numericValue(), 1.0,
                    "M2: Queued chord-only task hitting pause must not downgrade a pending full sync");
        } finally {
            bus.close();
        }
    }

    @Test
    void s12_wireSignatureDistinguishesAdjacentSemitoneCombTimesAbove1300Hz() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        Fm9MusicalSyncConfig highRegCfg = Fm9MusicalSyncConfig.defaults()
                .withResonatorRegister(Fm9MusicalSyncConfig.Register.HIGH);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, highRegCfg, 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            // Negative-feedback Comb Filter Delay in HIGH register:
            // F5*2 = 1396.9 Hz -> 0.716 ms; F#5*2 = 1480.0 Hz -> 0.676 ms (both round to 14 at *20 quantization!)
            assertTrue(client.setType("MULTITAP", 1, "Comb Filter Delay").ok());
            assertTrue(client.setParam("MULTITAP", 1, "MULTITAP_COMBGAIN1", -72.0).ok());
            assertTrue(client.setParam("MULTITAP", 1, "MULTITAP_MSTRCOMBGAIN", 100.0).ok());
            assertTrue(client.setBypass("MULTITAP", 1, false));
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            ActiveChord fMaj = ActiveChord.of(5, "F", ChordQualityKind.MAJOR, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", fMaj, null, 1, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();
            double tap4OnF = block(client.readFullRigSnapshot(), "MULTITAP")
                    .params().get("MULTITAP_COMBTIME4").numericValue();

            ActiveChord fSharpMaj = ActiveChord.of(6, "F#", ChordQualityKind.MAJOR, "", null, null, 0, 0, 4.0);
            bus.publish(new StudioEvent.ChordChangedEvent(
                    "", fSharpMaj, null, 2, 1, 4, 4, HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();
            double tap4OnFs = block(client.readFullRigSnapshot(), "MULTITAP")
                    .params().get("MULTITAP_COMBTIME4").numericValue();

            assertEquals(0.716, tap4OnF, 0.015, "F major tap 4 comb time");
            assertEquals(0.676, tap4OnFs, 0.015, "S12: F# major tap 4 comb time must not collide with F in dedup");
        } finally {
            bus.close();
        }
    }

    @Test
    void s14_setManualOverridePreservesOptionalTestChordWhenPublishingEvent() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            ActiveChord a7 = ActiveChord.of(9, "A7", ChordQualityKind.DOM7, "", null, null, 0, 0, 4.0);
            sync.setManualOverride("E", "Dorian", a7, true);
            sync.awaitIdleForTest();
            assertEquals(a7, sync.activeChord(),
                    "S14: setManualOverride must not wipe its own optionalTestChord via published KeyContextChangedEvent");
        } finally {
            bus.close();
        }
    }

    @Test
    void m3_resyncAllResendsValuesAfterHardwareWasRevertedOutOfBand() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            assertTrue(client.deleteCell(2, 8, true).ok());
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Dual Diatonic").ok());
            assertTrue(client.setBypass("PITCH", 1, false));
            sync.onRigSnapshotUpdated(client.readFullRigSnapshot());

            bus.publish(new StudioEvent.KeyContextChangedEvent(
                    "G", "Dorian", HarmonicSource.CHORDPULSE_LLM, true, System.nanoTime()));
            sync.awaitIdleForTest();
            assertEquals("G", block(client.readFullRigSnapshot(), "PITCH").params().get("PITCH_KEY").optionLabel());

            // Simulate Undo reverting hardware PITCH_KEY back to E while dedup cache still says G
            assertTrue(client.setEnum("PITCH", 1, "PITCH_KEY", "E").ok());
            assertEquals("E", block(client.readFullRigSnapshot(), "PITCH").params().get("PITCH_KEY").optionLabel());

            sync.resyncAll();
            sync.awaitIdleForTest();
            assertEquals("G", block(client.readFullRigSnapshot(), "PITCH").params().get("PITCH_KEY").optionLabel(),
                    "M3: resyncAll must clear dedup and push current key G back to hardware");
        } finally {
            bus.close();
        }
    }

    private static RigBlockSnapshot block(FullRigSnapshot snap, String family) {
        return snap.blocks().stream()
                .filter(b -> family.equals(b.family()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing block " + family));
    }
}
