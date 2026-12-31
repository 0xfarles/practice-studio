package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.Fm9RigApi.WriteVerificationResult;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;

class Fm9DeviceClientSimTest {

    @Test
    void verifiesContinuousAndOrdinalZeroWritesLosslessCabUndoAbAndNonClobberingTempoScene() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        sim.attachModifier(0, 10, 58, 11); // PEDAL 1 attached to AMP1 DISTORT_DRIVE (pid 11)

        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            assertEquals("13.00", client.queryFirmwareVersion());

            FullRigSnapshot initial = client.readFullRigSnapshot();
            assertTrue(initial.connected());
            assertEquals(17, initial.presetNumber());
            assertEquals("AC-20 Deluxe", initial.presetName());
            assertEquals(8, initial.scenes().size());

            // Verify modifier detection on AMP1 DISTORT_DRIVE
            RigBlockSnapshot ampBefore = initial.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow();
            assertEquals("AC-20 12AX7 Treble", ampBefore.activeSubtype());
            assertTrue(ampBefore.params().get("DISTORT_DRIVE").modifierDriven());
            assertEquals("PEDAL 1", ampBefore.params().get("DISTORT_DRIVE").modifierSource());

            // Verify CAB1 starts on Factory 1 cab #105
            RigBlockSnapshot cabBefore = initial.blocks().stream()
                    .filter(b -> "CAB".equals(b.family())).findFirst().orElseThrow();
            assertEquals(105, cabBefore.params().get("CABINET_TYPE1").wire16());

            // Arm pre-apply Undo snapshot (captures exact wire16 across all blocks including cab #105)
            client.armPreApplyUndoSnapshot("Tweak AC-20 Hi Cut, MultiTap LFO, and Cab #42");
            assertTrue(client.snapshotStatus().undoAvailable());

            // 1. Continuous knob write + bulk_read verify (Hi Cut 0..10 on AC-20)
            WriteVerificationResult rCont = client.setParam("AMP1", 1, "DISTORT_PAHICUT", 6.25);
            assertTrue(rCont.ok(), rCont.message());

            // 2. Enum ordinal > 0 ("Triangle" = 1) AND ordinal == 0 ("SINE" = 0) on MULTITAP_LFOTYPE1!
            //    If ordinal 0 mistakenly sent sub=0x09 0.0f, SimFm9MidiTransport ignores it and verification FAILS!
            WriteVerificationResult rEnumPos = client.setEnum("MULTITAP", 1, "MULTITAP_LFOTYPE1", "Triangle");
            assertTrue(rEnumPos.ok(), rEnumPos.message());
            assertEquals(1, rEnumPos.actualWire16());

            WriteVerificationResult rEnumZero = client.setEnum("MULTITAP", 1, "MULTITAP_LFOTYPE1", "Sine");
            assertTrue(rEnumZero.ok(), "Ordinal-0 enum write must succeed via 0x52 0.0f: " + rEnumZero.message());
            assertEquals(0, rEnumZero.actualWire16());

            // 3. Cab change to Factory 1 #42
            WriteVerificationResult rCab = client.setCab(1, 1, 0, 42);
            assertTrue(rCab.ok(), rCab.message());
            assertEquals(42, rCab.actualWire16());

            // 4. setTempo and setScene MUST NEVER clobber Undo!
            assertTrue(client.setTempo(115));
            assertEquals(115, sim.tempoBpm());
            assertTrue(client.setScene(3));
            assertEquals(3, sim.activeScene1Based());
            assertTrue(client.snapshotStatus().undoAvailable(), "setTempo and setScene must preserve Undo");

            // 5. A/B toggle swaps back to pre-apply cab #105 (Slot A), then back to cab #42 (Slot B)
            assertTrue(client.toggleAb());
            FullRigSnapshot slotAState = client.readFullRigSnapshot();
            int cabInA = slotAState.blocks().stream()
                    .filter(b -> "CAB".equals(b.family())).findFirst().orElseThrow()
                    .params().get("CABINET_TYPE1").wire16();
            assertEquals(105, cabInA, "Lossless wire16 restore must recover exact cab ordinal 105");

            assertTrue(client.toggleAb());
            FullRigSnapshot slotBState = client.readFullRigSnapshot();
            int cabInB = slotBState.blocks().stream()
                    .filter(b -> "CAB".equals(b.family())).findFirst().orElseThrow()
                    .params().get("CABINET_TYPE1").wire16();
            assertEquals(42, cabInB, "Swapping back to Slot B must restore cab ordinal 42");

            // 6. Undo restores exact pre-apply buffer (cab #105, Hi Cut 3.50) and clears Undo availability
            assertTrue(client.undo());
            assertFalse(client.snapshotStatus().undoAvailable());
            FullRigSnapshot undone = client.readFullRigSnapshot();
            RigBlockSnapshot cabAfterUndo = undone.blocks().stream()
                    .filter(b -> "CAB".equals(b.family())).findFirst().orElseThrow();
            assertEquals(105, cabAfterUndo.params().get("CABINET_TYPE1").wire16());
            RigBlockSnapshot ampAfterUndo = undone.blocks().stream()
                    .filter(b -> "AMP".equals(b.family())).findFirst().orElseThrow();
            assertEquals(3.5, ampAfterUndo.params().get("DISTORT_PAHICUT").numericValue(), 0.02);
        }
    }
}
