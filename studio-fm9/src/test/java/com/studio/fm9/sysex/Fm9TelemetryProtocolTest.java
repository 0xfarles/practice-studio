package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.studio.fm9.gain.Fm9GainMeterMath;
import com.studio.fm9.sysex.Fm9WireGuard.Fm9WireGuardException;

class Fm9TelemetryProtocolTest {

    @Test
    void parsesGoldenRealFm9Fw13CpuFrameAndPassesWireGuard() {
        byte[] req = Fm9SysexProtocol.buildCpuRead();
        assertEquals(Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH, req.length);
        assertTrue(Fm9SysexProtocol.verifyChecksum(req));
        Fm9WireGuard.assertSafe(req);

        // Real captured FM9 FW 13.00 0x01 0x37 reply on Preset 018 Shiver (66.10% CPU)
        byte[] goldenReply = new byte[] {
                (byte) 0xF0, 0x00, 0x01, 0x74, 0x12, 0x01, 0x37, 0x00,
                0x00, 0x00, 0x00, 0x00, 0x0D, 0x65, 0x10, 0x14, 0x04,
                0x00, 0x00, 0x00, 0x00, 0x49, (byte) 0xF7
        };
        assertTrue(Fm9SysexProtocol.verifyChecksum(goldenReply));
        double cpu = Fm9SysexProtocol.parseCpuRead(goldenReply);
        assertEquals(66.10, cpu, 0.05);
    }

    @Test
    void wireGuardRejectsNonZeroPayloadOnCpuReadAndStillBlocksSub19() {
        byte[] badCpuPayload = Fm9SysexProtocol.frame(
                Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_CPU_READ, 0x00,
                0x01, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00);
        assertThrows(Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(badCpuPayload));

        byte[] truncatedCpu = Fm9SysexProtocol.frame(
                Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_CPU_READ, 0x00);
        assertThrows(Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(truncatedCpu));

        byte[] sub19 = Fm9SysexProtocol.frame(
                Fm9SysexProtocol.FN_MULTI, 0x19, 0x00, 0x2A, 0x00, 0x10, 0x00);
        assertThrows(Fm9WireGuardException.class, () -> Fm9WireGuard.assertSafe(sub19));
    }

    @Test
    void meterMathConversionsMatchFractalVuAndAmpDynamicsConventions() {
        double refLin = Fm9GainMeterMath.dbfsToLinear(-12.0);
        assertEquals(-12.0, Fm9GainMeterMath.linearToDbfs(refLin), 0.05);
        assertEquals(0.0, Fm9GainMeterMath.dbfsToFractalVuDb(-12.0), 0.01);
        assertEquals(-4.5, Fm9GainMeterMath.dbfsToFractalVuDb(-16.5), 0.01);
        assertEquals(0.0, Fm9GainMeterMath.ampSagPercent(1.0), 0.01);
        assertEquals(4.0, Fm9GainMeterMath.ampSagPercent(0.96), 0.05);
        assertEquals(0.0, Fm9GainMeterMath.ampGainReductionDb(1.0), 0.01);
        assertEquals(-6.02, Fm9GainMeterMath.ampGainReductionDb(0.5), 0.05);
        assertFalse(Fm9GainMeterMath.isOutputClipping(refLin, refLin));
        assertTrue(Fm9GainMeterMath.isOutputClipping(0.98, 0.20));
    }
}
