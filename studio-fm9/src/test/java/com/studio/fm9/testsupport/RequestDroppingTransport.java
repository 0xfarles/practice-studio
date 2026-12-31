package com.studio.fm9.testsupport;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

import com.studio.fm9.sysex.Fm9MidiTransport;

/**
 * Passes everything through to another transport, except requests a test chooses to lose: those
 * never reach the device and get no reply, as when the unit ignores or refuses a command.
 */
public final class RequestDroppingTransport implements Fm9MidiTransport {

    private final Fm9MidiTransport delegate;
    private volatile Predicate<byte[]> lose = frame -> false;

    public RequestDroppingTransport(Fm9MidiTransport delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    /** From now on, requests matching {@code lose} are swallowed. */
    public void lose(Predicate<byte[]> lose) {
        this.lose = lose == null ? frame -> false : lose;
    }

    public void loseNothing() {
        this.lose = frame -> false;
    }

    @Override
    public boolean isConnected() {
        return delegate.isConnected();
    }

    @Override
    public String portDescription() {
        return delegate.portDescription();
    }

    @Override
    public long postWriteSettleMillis() {
        return delegate.postWriteSettleMillis();
    }

    @Override
    public long topologyCellPaceMillis() {
        return delegate.topologyCellPaceMillis();
    }

    @Override
    public long postTopologySettleMillis() {
        return delegate.postTopologySettleMillis();
    }

    @Override
    public void send(byte[] frame) {
        if (!lose.test(frame)) {
            delegate.send(frame);
        }
    }

    @Override
    public List<byte[]> transact(
            byte[] request,
            Predicate<byte[]> isTerminalReply,
            long firstReplyTimeoutMs,
            long quietTimeoutMs
    ) {
        if (lose.test(request)) {
            return List.of();
        }
        return delegate.transact(request, isTerminalReply, firstReplyTimeoutMs, quietTimeoutMs);
    }

    @Override
    public void close() {
        delegate.close();
    }
}
