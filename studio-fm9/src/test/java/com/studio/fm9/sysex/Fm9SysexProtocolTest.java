package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.sysex.Fm9SysexProtocol.BulkDumpResult;
import com.studio.fm9.sysex.Fm9SysexProtocol.CableCommand;
import com.studio.fm9.sysex.Fm9SysexProtocol.RawGridCell;
import com.studio.fm9.sysex.Fm9SysexProtocol.StatusRow;
import com.studio.fm9.sysex.Fm9WireGuard.Fm9WireGuardException;

class Fm9SysexProtocolTest {

    @Test
    void verifiesEnvelopeChecksumFromTransportText7Float5AndBulkDumpBurst() {
        // 1. Hardware-verified 0x01 0x2E grid read request: F0 00 01 74 12 01 2E 00 38 F7
        byte[] gridReq = Fm9SysexProtocol.buildGridRead();
        assertEquals("F0 00 01 74 12 01 2E 00 38 F7", Fm9SysexProtocol.hex(gridReq));
        assertTrue(Fm9SysexProtocol.verifyChecksum(gridReq));

        // 2. javax.sound.midi stripped-F0 transport normalization
        byte[] stripped = Arrays.copyOfRange(gridReq, 1, gridReq.length);
        assertArrayEquals(gridReq, Fm9SysexProtocol.fromTransport(stripped));

        // 3. float32 5-septet round-trip
        for (float f : new float[] {0.0f, 0.33f, 0.5f, 1.0f, 105.0f, -12.5f}) {
            int[] sep = Fm9SysexProtocol.encodeFloat32Septets(f);
            float got = Fm9SysexProtocol.decodeFloat32Septets(
                    (byte) sep[0], (byte) sep[1], (byte) sep[2], (byte) sep[3], (byte) sep[4]);
            assertEquals(f, got, 1e-6f);
        }

        // 4. 7-bit MSB-first display text packing round-trip
        String sample = "AC-20 12AX7 Treble";
        int[] packed7 = Fm9SysexProtocol.encodeText7(sample);
        byte[] bytes7 = new byte[packed7.length];
        for (int i = 0; i < packed7.length; i++) {
            bytes7[i] = (byte) packed7[i];
        }
        assertEquals(sample, Fm9SysexProtocol.decodeText7(bytes7, 0, bytes7.length));

        // 5. 0x74/0x75/0x76 3-septet wire16 burst across 4 channels (588 words = 147 * 4)
        int[] words = new int[588];
        for (int i = 0; i < words.length; i++) {
            words[i] = (i * 111) % 65535;
        }
        List<byte[]> burst = Fm9SysexProtocol.encodeBulkDumpBurst(58, words);
        assertTrue(burst.size() >= 4);
        BulkDumpResult parsed = Fm9SysexProtocol.parseBulkDump(burst);
        assertTrue(parsed.complete());
        assertEquals(58, parsed.effectId());
        assertEquals(588, parsed.declaredWords());
        assertArrayEquals(words, parsed.words());
    }

    @Test
    void enforcesOrdinalZero0x52VersusPositiveOrdinal0x09AndTaperMath() {
        // CRITICAL HARDWARE LAW: ordinal == 0 MUST emit sub = 0x52 with 0.0f (NOT sub = 0x09!)
        byte[] ord0 = Fm9SysexProtocol.buildDiscreteOrdinalSet(74, 25, 0);
        assertEquals(Fm9SysexProtocol.SUB_SET_CONT, Fm9SysexProtocol.subFunctionByte(ord0));
        assertEquals(0.0f, Fm9SysexProtocol.decodeFloat32Septets(ord0[12], ord0[13], ord0[14], ord0[15], ord0[16]));

        // ordinal > 0 MUST emit sub = 0x09 with float32(ordinal)
        byte[] ord3 = Fm9SysexProtocol.buildDiscreteOrdinalSet(74, 0, 3);
        assertEquals(Fm9SysexProtocol.SUB_SET_DISCRETE, Fm9SysexProtocol.subFunctionByte(ord3));
        assertEquals(3.0f, Fm9SysexProtocol.decodeFloat32Septets(ord3[12], ord3[13], ord3[14], ord3[15], ord3[16]));

        // Taper round-trip: LINEAR (DISTORT_DRIVE 0..10) & LOG (DISTORT_HICUT 200..20000 Hz)
        Fm9UnifiedCatalog cat = Fm9UnifiedCatalog.loadDefault();
        ParamSpec drive = cat.paramSpec("AMP1", "DISTORT_DRIVE").orElseThrow();
        int wDrive = Fm9TaperLaws.displayToWire16(drive, 6.4);
        assertEquals(6.4, Fm9TaperLaws.wire16ToDisplay(drive, wDrive), 0.01);

        ParamSpec hiCutHz = cat.paramSpec("AMP1", "DISTORT_HICUT").orElseThrow();
        assertTrue(hiCutHz.isLogTaper());
        int wMidLog = Fm9TaperLaws.displayToWire16(hiCutHz, 2000.0); // geometric midpoint of 200..20000
        assertEquals(32767, wMidLog, 2);
        assertEquals(2000.0, Fm9TaperLaws.wire16ToDisplay(hiCutHz, wMidLog), 2.0);
    }

    @Test
    void wireGuardRefusesPresetStoreUserCabReadGlobalWritesAndCorruptSubcommands() {
        // 1. 0x01 0x26 PRESET STORE TO FLASH -> refused
        byte[] storeFlash = Fm9SysexProtocol.frame(0x01, 0x26, 0x00, 0x00, 0x00, 0x00, 0x00, 0x11, 0x00);
        Fm9WireGuardException exStore = assertThrows(
                Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(storeFlash));
        assertTrue(exStore.getMessage().contains("0x26"));

        // 2. 0x19 USER CAB READ (USB-MIDI disconnect hazard) -> refused
        byte[] userCabRead = Fm9SysexProtocol.frame(0x19, 0x00, 0x00);
        Fm9WireGuardException ex19 = assertThrows(
                Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(userCabRead));
        assertTrue(ex19.getMessage().contains("0x19"));

        // 3. Writes to GLOBAL (effectId = 1) -> refused
        byte[] globalWrite = Fm9SysexProtocol.buildContinuousSet(1, 5, 0.5f);
        Fm9WireGuardException exGlob = assertThrows(
                Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(globalWrite));
        assertTrue(exGlob.getMessage().contains("GLOBAL"));

        // 4. Corrupt checksum -> refused
        byte[] tampered = Fm9SysexProtocol.buildStatusDump();
        tampered[tampered.length - 2] ^= 0x01;
        assertFalse(Fm9WireGuard.checkRefusal(tampered).isEmpty());

        // 5. Grid mod-128 alias resolution for PLEX1 (effectId = 178 = 50 + 128)
        List<RawGridCell> encoded = List.of(new RawGridCell(2, 8, 50, false)); // 7-bit truncated 178 & 0x7F = 50
        byte[] gridReply = Fm9SysexProtocol.encodeSyntheticGridReply(encoded);
        List<StatusRow> status = List.of(new StatusRow(178, false, 0, 4));
        List<RawGridCell> decoded = Fm9SysexProtocol.parseGridRead(gridReply, status);
        RawGridCell cell28 = decoded.stream()
                .filter(c -> c.wireRow() == 2 && c.col() == 8)
                .findFirst().orElseThrow();
        assertEquals(178, cell28.effectId(), "Expected mod-128 alias 50 to resolve to PLEX1 (178)");
    }

    @Test
    void decodesRealFm9Capture755ByteGridReplyWithShuntsAndSixBitCableMasks() {
        // Real FM9 FW 13.00 0x01 0x2E 755-byte hardware capture (status-20260808-191328.log)
        String realCaptureHex =
                "F0 00 01 74 12 01 2E 00 38 77 7F 7F 65 64 64 78 03 00 00 00 05 10 40 00 00 00 04 00 00 00 00 00 "
                + "00 00 02 62 02 30 50 48 34 09 4C 56 20 10 08 04 02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 04 "
                + "02 01 00 40 20 10 08 04 02 01 00 00 43 36 19 2C 16 71 01 0C 58 10 08 04 02 01 00 40 20 10 08 04 "
                + "02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 00 05 13 21 72 74 34 1B 24 04 13 49 52 67 34 1D 04 "
                + "02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 04 02 01 00 40 00 26 0B 48 12 71 01 18 65 30 59 04 "
                + "04 32 60 40 20 10 08 04 02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 04 00 02 0D 58 65 30 5B 44 "
                + "04 1B 3D 5A 70 10 08 04 02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 04 02 01 00 40 20 00 14 4D "
                + "07 4B 51 50 6D 10 11 0E 27 49 00 40 20 10 08 04 02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 04 "
                + "02 00 01 24 68 3C 5D 0D 06 69 01 0C 61 3A 08 08 47 13 64 40 20 10 08 04 02 01 00 40 20 10 08 04 "
                + "02 01 00 40 20 10 00 09 46 2B 05 48 20 22 1C 4F 12 01 00 40 20 10 08 04 02 01 00 40 20 10 08 04 "
                + "02 01 00 40 20 10 08 04 02 01 00 00 43 39 1D 2D 66 1B 20 5A 3E 21 5B 0C 56 0B 38 40 20 10 08 04 "
                + "02 01 00 40 20 10 08 04 02 01 00 40 20 10 08 00 00 00 00 00 00 00 00 00 00 01 14 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 17 00 00 40 00 00 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 05 70 00 08 00 00 00 00 00 00 00 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 00 00 00 00 00 5A 00 01 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 0E 60 00 10 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 "
                + "00 00 00 74 00 02 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 0F 40 "
                + "00 20 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 01 48 00 04 00 00 00 "
                + "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 37 00 00 40 00 00 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 04 70 00 08 00 00 00 00 00 00 00 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 00 00 00 00 00 00 02 01 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 "
                + "00 00 00 00 00 00 00 08 60 00 10 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 "
                + "00 00 01 04 00 02 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 0A 40 "
                + "00 20 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 09 F7";
        byte[] raw = parseHex(realCaptureHex);
        assertEquals(Fm9SysexProtocol.GRID_REPLY_LENGTH, raw.length);
        assertTrue(Fm9SysexProtocol.verifyChecksum(raw));

        List<RawGridCell> cells = Fm9SysexProtocol.parseGridRead(raw, List.of());
        assertEquals(84, cells.size());

        int[] expectedRow2Eids = {37, 46, 94, 90, 118, 58, 62, 50, 110, 78, 0, 70, 66, 42};
        for (RawGridCell cell : cells) {
            if (cell.wireRow() == 2) {
                int c = cell.col();
                assertEquals(expectedRow2Eids[c], cell.effectId(), "Unexpected effectId at wireRow=2 col=" + c);
                assertEquals(c == 10, cell.shunt(), "Expected shunt strictly at col=10 (w32=0x0000_0404)");
                assertEquals(c == 0 ? 0x00 : 0x04, cell.inRowMask(), "Unexpected cable mask at wireRow=2 col=" + c);
            } else {
                assertEquals(0, cell.effectId(), "Expected empty cell on non-spine wireRow=" + cell.wireRow());
                assertFalse(cell.shunt());
                assertEquals(0, cell.inRowMask());
            }
        }
    }

    @Test
    void roundTripsSixByFourteenMultiRowGridCablesShuntsHighEffectIdsAndCableFrames() {
        List<RawGridCell> multiRow = List.of(
                new RawGridCell(2, 0, 37, false, 0x00),          // IN 1 on R3:C1
                new RawGridCell(2, 1, 58, false, 1 << 2),        // AMP 1 on R3:C2
                new RawGridCell(1, 2, 178, false, 1 << 2),       // PLEX 1 (178) split up to R2:C3
                new RawGridCell(2, 2, 62, false, 1 << 2),        // CAB 1 straight on R3:C3
                new RawGridCell(3, 2, 206, false, 1 << 2),       // NAMPLAYER 1 (206) split down to R4:C3
                new RawGridCell(0, 2, 0, true, 1 << 2),          // Shunt on R1:C3
                new RawGridCell(5, 13, 43, false, 1 << 4),       // OUT 2 on R6:C14 fed from R5:C13
                new RawGridCell(2, 3, 42, false, 0b001111)       // OUT 1 fan-in from R1+R2+R3+R4!
        );
        byte[] encoded = Fm9SysexProtocol.encodeSyntheticGridReply(multiRow);
        assertEquals(Fm9SysexProtocol.GRID_REPLY_LENGTH, encoded.length);
        assertTrue(Fm9SysexProtocol.verifyChecksum(encoded));

        List<RawGridCell> decoded = Fm9SysexProtocol.parseGridRead(encoded, List.of());
        for (RawGridCell want : multiRow) {
            RawGridCell got = decoded.stream()
                    .filter(c -> c.wireRow() == want.wireRow() && c.col() == want.col())
                    .findFirst().orElseThrow();
            assertEquals(want.effectId(), got.effectId(), "effectId mismatch at " + want);
            assertEquals(want.shunt(), got.shunt(), "shunt mismatch at " + want);
            assertEquals(want.inRowMask(), got.inRowMask(), "inRowMask mismatch at " + want);
        }

        // Verify 0x01 0x35 cable frame build <-> parse round-trip & WireGuard allowlist across all 6 rows
        for (int srcRow = 0; srcRow < Fm9SysexProtocol.WIRE_GRID_ROWS; srcRow++) {
            for (int dstRow = 0; dstRow < Fm9SysexProtocol.WIRE_GRID_ROWS; dstRow++) {
                for (boolean connect : new boolean[] {true, false}) {
                    int col = (srcRow + dstRow) % 13;
                    byte[] frame = Fm9SysexProtocol.buildGridCable(col, srcRow, col + 1, dstRow, connect);
                    Fm9WireGuard.assertSafe(frame);
                    CableCommand parsed = Fm9SysexProtocol.parseGridCableCommand(frame);
                    assertEquals(new CableCommand(col, srcRow, col + 1, dstRow, connect), parsed);
                }
            }
        }
    }

    @Test
    void simTransportModelsCellDeletesDistinctShuntsAndCableBitmasks() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport();
        sim.setRequireDistinctShuntIds(true);

        // Delete shunt at (wireRow=2, col=9) and place PITCH 1 (110) on (wireRow=1, col=9)
        int cellIdx19 = 9 * Fm9SysexProtocol.WIRE_GRID_ROWS + 1;
        sim.transact(Fm9SysexProtocol.buildGridSelectCell(cellIdx19), null, 100, 10);
        List<byte[]> placeRes = sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(110, cellIdx19), null, 100, 10);
        assertEquals(0x00, placeRes.get(0)[10] & 0x7F, "Expected flag=0x00 newly placed");

        // Connect split cable (wireRow=2, col=8) -> (wireRow=1, col=9) and merge -> (wireRow=2, col=10)
        sim.transact(Fm9SysexProtocol.buildGridCable(8, 2, 9, 1, true), null, 100, 10);
        sim.transact(Fm9SysexProtocol.buildGridCable(9, 1, 10, 2, true), null, 100, 10);

        // Verify distinct shunt pool enforcement: shunt 1024 already exists at col=2 -> no-op flag 0x02; 1027 -> 0x00
        int cellIdx45 = 5 * Fm9SysexProtocol.WIRE_GRID_ROWS + 4;
        List<byte[]> dupShunt = sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(1024, cellIdx45), null, 100, 10);
        assertEquals(0x02, dupShunt.get(0)[10] & 0x7F, "Duplicate shunt ID must no-op when requireDistinctShuntIds=true");
        List<byte[]> freshShunt = sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(1027, cellIdx45), null, 100, 10);
        assertEquals(0x00, freshShunt.get(0)[10] & 0x7F, "Fresh shunt pool ID must succeed");

        // Read back 0x01 0x2E and confirm Pitch 1, new cables, and shunt bit
        byte[] gridReply = sim.transact(Fm9SysexProtocol.buildGridRead(), null, 100, 10).get(0);
        List<RawGridCell> cells = Fm9SysexProtocol.parseGridRead(gridReply, List.of());
        RawGridCell pitchCell = cells.stream().filter(c -> c.wireRow() == 1 && c.col() == 9).findFirst().orElseThrow();
        assertEquals(110, pitchCell.effectId());
        assertEquals(1 << 2, pitchCell.inRowMask());
        RawGridCell delayCell = cells.stream().filter(c -> c.wireRow() == 2 && c.col() == 10).findFirst().orElseThrow();
        assertEquals((1 << 2) | (1 << 1), delayCell.inRowMask(), "Delay 1 must have fan-in from both R2 and R3");
        RawGridCell newShunt = cells.stream().filter(c -> c.wireRow() == 4 && c.col() == 5).findFirst().orElseThrow();
        assertTrue(newShunt.shunt());
    }

    private static byte[] parseHex(String hex) {
        String[] toks = hex.strip().split("\\s+");
        byte[] out = new byte[toks.length];
        for (int i = 0; i < toks.length; i++) {
            out[i] = (byte) Integer.parseInt(toks[i], 16);
        }
        return out;
    }
}
