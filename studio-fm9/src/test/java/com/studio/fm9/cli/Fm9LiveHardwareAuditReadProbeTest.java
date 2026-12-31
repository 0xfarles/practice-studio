package com.studio.fm9.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.cli.Fm9LiveHardwareAudit.ReadProbeResult;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.Fm9SysexProtocol;
import com.studio.fm9.sysex.SimFm9MidiTransport;

/** The sign-off read probe only reads, and it reports a lost reply even when a retry recovered it. */
class Fm9LiveHardwareAuditReadProbeTest {

    private final Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

    private static long writes(SimFm9MidiTransport sim) {
        return sim.transmittedFrames().stream()
                .filter(f -> {
                    int fn = Fm9SysexProtocol.functionByte(f);
                    int sub = Fm9SysexProtocol.subFunctionByte(f);
                    return fn == Fm9SysexProtocol.FN_BYPASS || fn == Fm9SysexProtocol.FN_CHANNEL
                            || (fn == Fm9SysexProtocol.FN_MULTI && (sub == Fm9SysexProtocol.SUB_GRID_PLACE
                                    || sub == Fm9SysexProtocol.SUB_GRID_CABLE
                                    || sub == Fm9SysexProtocol.SUB_SET_CONT
                                    || sub == Fm9SysexProtocol.SUB_SET_DISCRETE));
                })
                .count();
    }

    @Test
    void aHealthyLinkProbesCleanAndNothingIsWritten() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            ReadProbeResult result = Fm9LiveHardwareAudit.probeReads(
                    client, catalog, 5, new PrintStream(text, true, StandardCharsets.UTF_8));

            assertTrue(result.clean(), text.toString(StandardCharsets.UTF_8));
            assertEquals(5, result.rounds());
            assertEquals(0, result.failedReads());
            assertEquals(0L, result.repeatedRequests());
            assertEquals(0L, writes(sim), "the probe must only read");
            assertTrue(text.toString(StandardCharsets.UTF_8).contains("RESULT: clean"));
        }
    }

    @Test
    void aReplyThatWasLostAndRecoveredIsStillReported() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 1);

            ReadProbeResult result = Fm9LiveHardwareAudit.probeReads(
                    client, catalog, 4, new PrintStream(text, true, StandardCharsets.UTF_8));

            assertEquals(0, result.failedReads(), "the retry recovered it");
            assertEquals(1L, result.repeatedRequests());
            assertFalse(result.clean());
            assertTrue(text.toString(StandardCharsets.UTF_8).contains("NOT clean"), text.toString(StandardCharsets.UTF_8));
        }
    }

    @Test
    void aReadThatCannotBeCompletedIsCountedAsFailedNotAsAnEmptyGrid() {
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (Fm9DeviceClient client = new Fm9DeviceClient(sim, catalog, null)) {
            sim.dropNextReplies(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 3);

            ReadProbeResult result = Fm9LiveHardwareAudit.probeReads(
                    client, catalog, 3, new PrintStream(text, true, StandardCharsets.UTF_8));

            assertEquals(1, result.failedReads());
            assertEquals(0, result.gridChanges(), "a failed read is not compared as if it were an empty grid");
            assertFalse(result.clean());
            assertTrue(text.toString(StandardCharsets.UTF_8).contains("FAILED"), text.toString(StandardCharsets.UTF_8));
        }
    }
}
