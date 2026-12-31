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

        // 5. A grid cell's effect ID is decoded exactly as it is held. Graphic EQ 1 (50) and Plex Delay 1
        //    (178 = 50 + 128) differ only in bit 7, and the decoder must never turn one into the other
        //    because of what a status dump taken at another moment happens to list.
        List<RawGridCell> encoded = List.of(
                new RawGridCell(2, 7, 50, false),
                new RawGridCell(2, 8, 178, false));
        byte[] gridReply = Fm9SysexProtocol.encodeSyntheticGridReply(encoded);
        List<StatusRow> statusListingOnlyPlex = List.of(new StatusRow(178, false, 0, 4));
        List<RawGridCell> decoded = Fm9SysexProtocol.parseGridRead(gridReply, statusListingOnlyPlex);
        assertEquals(50, cellAt(decoded, 2, 7).effectId(), "Graphic EQ 1 stays Graphic EQ 1");
        assertEquals(178, cellAt(decoded, 2, 8).effectId());
        assertEquals(decoded, Fm9SysexProtocol.parseGridRead(gridReply, null), "the status dump changes nothing");

        // 6. A cell, effect ID or cable outside the grid is refused, not masked onto some other cell.
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridSelectCell(84));
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridSelectCell(-1));
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridPlaceBlock(58, 128));
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridPlaceBlock(0x4000, 10));
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridCable(3, 2, 5, 2, true),
                "a cable runs from one column to the next");
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridCable(13, 2, 14, 2, true));
        assertThrows(IllegalArgumentException.class, () -> Fm9SysexProtocol.buildGridCable(3, 6, 4, 2, true));
        Fm9WireGuard.assertSafe(Fm9SysexProtocol.buildGridPlaceBlock(58, 83));
        Fm9WireGuard.assertSafe(Fm9SysexProtocol.buildGridCable(12, 5, 13, 0, false));
    }

    @Test
    void wireGuardRefusesGridFramesAssembledByHandThatPointOutsideTheGrid() {
        int multi = Fm9SysexProtocol.FN_MULTI;

        // Every frame the builders can produce passes and uses the full 23-byte FM9 FW 13.00 format.
        for (int cell = 0; cell < 84; cell++) {
            byte[] sel = Fm9SysexProtocol.buildGridSelectCell(cell);
            byte[] clr = Fm9SysexProtocol.buildGridPlaceBlock(0, cell);
            byte[] sh = Fm9SysexProtocol.buildGridPlaceBlock(1024, cell);
            assertEquals(Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH, sel.length);
            assertEquals(Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH, clr.length);
            assertEquals(Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH, sh.length);
            Fm9WireGuard.assertSafe(sel);
            Fm9WireGuard.assertSafe(clr);
            Fm9WireGuard.assertSafe(sh);
        }
        for (int col = 0; col < 13; col++) {
            for (int from = 0; from < 6; from++) {
                for (int to = 0; to < 6; to++) {
                    Fm9WireGuard.assertSafe(Fm9SysexProtocol.buildGridCable(col, from, col + 1, to, true));
                    Fm9WireGuard.assertSafe(Fm9SysexProtocol.buildGridCable(col, from, col + 1, to, false));
                }
            }
        }

        // Truncated 15-byte select/place frames (rejected with status 0x05 by FM9 FW 13.00) are refused.
        byte[] truncatedPlace = Fm9SysexProtocol.frame(multi, Fm9SysexProtocol.SUB_GRID_PLACE, 0x00, 58, 0, 0x00, 0x00, 10);
        assertTrue(Fm9WireGuard.checkRefusal(truncatedPlace).orElse("").contains("truncated grid-place"),
                Fm9WireGuard.checkRefusal(truncatedPlace).toString());
        byte[] truncatedSelect = Fm9SysexProtocol.frame(multi, Fm9SysexProtocol.SUB_GRID_SELECT, 0, 0, 0, 0, 0, 10);
        assertTrue(Fm9WireGuard.checkRefusal(truncatedSelect).orElse("").contains("truncated grid-select"),
                Fm9WireGuard.checkRefusal(truncatedSelect).toString());

        // Effect IDs > 1024 (e.g. 1061..1087 place unintended blocks on FM9 FW 13.00) are refused.
        byte[] phantomBlockId = Fm9SysexProtocol.buildGridPlaceBlock(1061, 16);
        assertTrue(Fm9WireGuard.checkRefusal(phantomBlockId).orElse("").contains("exceeds FM9 ID_SHUNT"),
                Fm9WireGuard.checkRefusal(phantomBlockId).toString());

        // Full 23-byte frames written out by hand with a cell past the last one (83) are refused.
        byte[] placePastEnd = Fm9SysexProtocol.frame(multi, Fm9SysexProtocol.SUB_GRID_PLACE, 0x00,
                58, 0, 0x00, 0x00, 100, 0x00, 0, 0, 0, 0, 0, 0, 0);
        assertTrue(Fm9WireGuard.checkRefusal(placePastEnd).orElse("").contains("outside the 6x14"),
                Fm9WireGuard.checkRefusal(placePastEnd).toString());
        byte[] selectPastEnd = Fm9SysexProtocol.frame(multi, Fm9SysexProtocol.SUB_GRID_SELECT, 0,
                0, 0, 0, 0, 84, 0, 0, 0, 0, 0, 0, 0, 0);
        assertThrows(Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(selectPastEnd));

        // A cable from column 4 to column 6 (cells 20 and 32), and one with an unknown flag.
        byte[] cableSkippingAColumn = Fm9SysexProtocol.frame(multi, Fm9SysexProtocol.SUB_GRID_CABLE,
                0, 0, 0, 0, 0, 0x01, 0, 0, 0, 0, 0, 0, 0x02, 0, 10, 8, 0);
        assertTrue(Fm9WireGuard.checkRefusal(cableSkippingAColumn).orElse("").contains("one column to the next"),
                Fm9WireGuard.checkRefusal(cableSkippingAColumn).toString());
        byte[] cableWithUnknownFlag = Fm9SysexProtocol.buildGridCable(3, 2, 4, 2, true);
        cableWithUnknownFlag[12] = 0x03;
        cableWithUnknownFlag[cableWithUnknownFlag.length - 2] =
                (byte) Fm9SysexProtocol.checksum(cableWithUnknownFlag, cableWithUnknownFlag.length - 2);
        assertTrue(Fm9WireGuard.checkRefusal(cableWithUnknownFlag).orElse("").contains("malformed grid cable"),
                Fm9WireGuard.checkRefusal(cableWithUnknownFlag).toString());
    }

    private static RawGridCell cellAt(List<RawGridCell> cells, int wireRow, int col) {
        return cells.stream()
                .filter(c -> c.wireRow() == wireRow && c.col() == col)
                .findFirst().orElseThrow();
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
    void simTransportModelsCellDeletesSingleShuntFw13RulesAndCableBitmasks() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport();
        sim.loadPackedZeroShuntPreset018();
        sim.setStrictFm9SingleShunt(true);

        // Place PITCH 1 (110) on empty cell (wireRow=1, col=9) with full 23-byte select + place
        int cellIdx19 = 9 * Fm9SysexProtocol.WIRE_GRID_ROWS + 1;
        List<byte[]> selRes = sim.transact(Fm9SysexProtocol.buildGridSelectCell(cellIdx19), null, 100, 10);
        assertEquals(0x00, Fm9SysexProtocol.parseGridAckStatus(selRes.get(0), Fm9SysexProtocol.SUB_GRID_SELECT));
        List<byte[]> placeRes = sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(110, cellIdx19), null, 100, 10);
        assertEquals(0x00, Fm9SysexProtocol.parseGridAckStatus(placeRes.get(0), Fm9SysexProtocol.SUB_GRID_PLACE),
                "Expected full[17] status=0x00 newly placed");

        // Connect split cable (wireRow=2, col=8) -> (wireRow=1, col=9) and merge -> (wireRow=2, col=10)
        List<byte[]> c1 = sim.transact(Fm9SysexProtocol.buildGridCable(8, 2, 9, 1, true), null, 100, 10);
        List<byte[]> c2 = sim.transact(Fm9SysexProtocol.buildGridCable(9, 1, 10, 2, true), null, 100, 10);
        assertEquals(0x00, Fm9SysexProtocol.parseGridAckStatus(c1.get(0), Fm9SysexProtocol.SUB_GRID_CABLE));
        assertEquals(0x00, Fm9SysexProtocol.parseGridAckStatus(c2.get(0), Fm9SysexProtocol.SUB_GRID_CABLE));

        // Connecting a cable to an empty cell returns status 0x06 (matching live FM9 FW 13.00!)
        List<byte[]> badCable = sim.transact(Fm9SysexProtocol.buildGridCable(9, 1, 10, 1, true), null, 100, 10);
        assertEquals(0x06, Fm9SysexProtocol.parseGridAckStatus(badCable.get(0), Fm9SysexProtocol.SUB_GRID_CABLE));

        // Strict FM9 FW 13.00 single-shunt rule: first 1024 shunt succeeds (0x00), second returns 0x02!
        int cellIdx45 = 5 * Fm9SysexProtocol.WIRE_GRID_ROWS + 4;
        int cellIdx46 = 6 * Fm9SysexProtocol.WIRE_GRID_ROWS + 4;
        sim.transact(Fm9SysexProtocol.buildGridSelectCell(cellIdx45), null, 100, 10);
        List<byte[]> firstShunt = sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(1024, cellIdx45), null, 100, 10);
        assertEquals(0x00, Fm9SysexProtocol.parseGridAckStatus(firstShunt.get(0), Fm9SysexProtocol.SUB_GRID_PLACE),
                "First shunt (1024) on zero-shunt grid must succeed");
        sim.transact(Fm9SysexProtocol.buildGridSelectCell(cellIdx46), null, 100, 10);
        List<byte[]> secondShunt = sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(1024, cellIdx46), null, 100, 10);
        assertEquals(0x02, Fm9SysexProtocol.parseGridAckStatus(secondShunt.get(0), Fm9SysexProtocol.SUB_GRID_PLACE),
                "Second shunt (1024) must be refused (0x02) under strict FM9 FW 13.00 single-shunt rules");

        // Read back 0x01 0x2E and confirm Pitch 1, new cables, and shunt bit
        byte[] gridReply = sim.transact(Fm9SysexProtocol.buildGridRead(), null, 100, 10).get(0);
        List<RawGridCell> cells = Fm9SysexProtocol.parseGridRead(gridReply, List.of());
        RawGridCell pitchCell = cells.stream().filter(c -> c.wireRow() == 1 && c.col() == 9).findFirst().orElseThrow();
        assertEquals(110, pitchCell.effectId());
        assertEquals(1 << 2, pitchCell.inRowMask());
        RawGridCell multCell = cells.stream().filter(c -> c.wireRow() == 2 && c.col() == 10).findFirst().orElseThrow();
        assertEquals((1 << 2) | (1 << 1), multCell.inRowMask(), "R3:C11 must have fan-in from both R2 and R3");
        RawGridCell newShunt = cells.stream().filter(c -> c.wireRow() == 4 && c.col() == 5).findFirst().orElseThrow();
        assertTrue(newShunt.shunt());

        // Clearing Pitch 1 (eid = 0) wipes BOTH its incoming AND outgoing cables (matching FM9 FW 13.00!)
        sim.transact(Fm9SysexProtocol.buildGridSelectCell(cellIdx19), null, 100, 10);
        sim.transact(Fm9SysexProtocol.buildGridPlaceBlock(0, cellIdx19), null, 100, 10);
        List<RawGridCell> afterClear = Fm9SysexProtocol.parseGridRead(
                sim.transact(Fm9SysexProtocol.buildGridRead(), null, 100, 10).get(0), List.of());
        assertEquals(0, cellAt(afterClear, 1, 9).inRowMask(), "Incoming cable wiped on cell clear");
        assertEquals(1 << 2, cellAt(afterClear, 2, 10).inRowMask(), "Outgoing cable from R2:C10 wiped on cell clear");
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
