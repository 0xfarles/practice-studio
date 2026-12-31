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
    void skipsNonDiatonicPitchManualResonatorTrackedSynthAndModifierDrivenPids() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, null, null);
             Fm9MusicalSyncConductor sync = new Fm9MusicalSyncConductor(
                     engine, bus, () -> null, Fm9MusicalSyncConfig.defaults(), 0L)) {

            Fm9DeviceClient client = engine.deviceClient();
            assertTrue(client.addBlock("PITCH", 1, "post").ok());
            assertTrue(client.setType("PITCH", 1, "Virtual Capo").ok());

            assertTrue(client.addBlock("RESONATOR", 1, "post").ok());
            assertTrue(client.setType("RESONATOR", 1, "MANUAL").ok());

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
                    "Virtual Capo, MANUAL Resonator, and PITCH+ENV Synth must receive zero sync frames");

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

    private static RigBlockSnapshot block(FullRigSnapshot snap, String family) {
        return snap.blocks().stream()
                .filter(b -> family.equals(b.family()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing block " + family));
    }
}
