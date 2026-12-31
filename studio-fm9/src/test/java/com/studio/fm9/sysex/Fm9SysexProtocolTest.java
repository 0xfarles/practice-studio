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
}
