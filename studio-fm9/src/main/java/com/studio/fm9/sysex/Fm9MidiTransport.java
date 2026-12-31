package com.studio.fm9.sysex;

import java.util.List;
import java.util.function.Predicate;

/**
 * Low-level Fractal FM9 SysEx MIDI transport seam.
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link CoreMidiFm9Transport} — live macOS USB CoreMIDI ({@code javax.sound.midi}).</li>
 *   <li>{@link SimFm9MidiTransport} — deterministic offline stateful FM9 hardware simulator.</li>
 * </ul>
 */
public interface Fm9MidiTransport extends AutoCloseable {

    /** Returns true if an FM9 USB-MIDI IN + OUT pair is open and healthy. */
    boolean isConnected();

    /** Human-readable transport/port summary for diagnostics. */
    String portDescription();

    /** Post-write settle wait in milliseconds before {@code 0x1F} readback verification. */
    long postWriteSettleMillis();

    /** Per-cell pacing delay in milliseconds during multi-cell {@code 0x01 0x32} delete/place bursts. */
    default long topologyCellPaceMillis() {
        return 0L;
    }

    /** Settle delay in milliseconds after completing {@code 0x01 0x32}/{@code 0x35} topology mutations. */
    default long postTopologySettleMillis() {
        return postWriteSettleMillis();
    }

    /**
     * Guards via {@link Fm9WireGuard#assertSafe(byte[])} and transmits one SysEx frame
     * without waiting for a reply (used for fire-and-forget {@code 0x14} tempo or batched SET bursts).
     */
    void send(byte[] frame);

    /**
     * Guards via {@link Fm9WireGuard#assertSafe(byte[])}, transmits {@code request},
     * and collects incoming Fractal FM9 SysEx frames until {@code isTerminalReply} matches
     * or the line goes quiet.
     */
    List<byte[]> transact(
            byte[] request,
            Predicate<byte[]> isTerminalReply,
            long firstReplyTimeoutMs,
            long quietTimeoutMs
    );

    @Override
    void close();
}
