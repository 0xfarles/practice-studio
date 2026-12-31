package com.studio.fm9.sysex;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Collects the frames that answer one FM9 request.
 *
 * <p>The wait has two limits: how long to wait for the answer to start
 * ({@code firstReplyTimeoutMs}) and how long a gap inside a multi-frame burst may last
 * ({@code quietTimeoutMs}). The short gap limit must only be started by frames that belong to
 * this request. The FM9 also sends frames nobody asked for (realtime tempo and tuner SysEx, or the
 * late answer to an earlier request that already timed out); if one of those started the gap
 * limit, the real answer would be given 90 ms instead of 1200 ms and a slow reply such as the
 * 755-byte routing grid would be reported as missing.
 */
final class Fm9ReplyCollector {

    /** Where received frames come from; {@code null} means nothing arrived within {@code waitMs}. */
    @FunctionalInterface
    interface FrameSource {
        byte[] poll(long waitMs) throws InterruptedException;
    }

    private static final long MIN_FIRST_REPLY_MS = 50L;
    private static final long MIN_QUIET_MS = 15L;

    private Fm9ReplyCollector() {
    }

    /**
     * @param isTerminalReply ends the wait as soon as it matches; {@code null} keeps the plain
     *                        behaviour for probes: every frame is collected until a quiet gap
     * @return every frame received while waiting, in arrival order (unrelated frames included, so
     *         callers must still pick out the ones they asked for)
     */
    static List<byte[]> collect(
            FrameSource source,
            byte[] fullRequest,
            Predicate<byte[]> isTerminalReply,
            long firstReplyTimeoutMs,
            long quietTimeoutMs,
            LongSupplier clockMillis
    ) {
        List<byte[]> replies = new ArrayList<>();
        long deadline = clockMillis.getAsLong() + Math.max(MIN_FIRST_REPLY_MS, firstReplyTimeoutMs);
        while (true) {
            long waitMs = deadline - clockMillis.getAsLong();
            if (waitMs <= 0L) {
                break;
            }
            byte[] rx;
            try {
                rx = source.poll(waitMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
            if (rx == null) {
                break;
            }
            replies.add(rx);
            if (isTerminalReply == null) {
                deadline = clockMillis.getAsLong() + Math.max(MIN_QUIET_MS, quietTimeoutMs);
                continue;
            }
            if (isTerminalReply.test(rx) || isResponseCodeFor(fullRequest, rx)) {
                break;
            }
            if (belongsToRequest(fullRequest, rx)) {
                // Part of this request's own burst: from here on only a quiet gap is tolerated.
                deadline = clockMillis.getAsLong() + Math.max(MIN_QUIET_MS, quietTimeoutMs);
            }
            // An unrelated frame leaves the deadline alone.
        }
        return List.copyOf(replies);
    }

    /** True for a {@code 0x64} response frame that names the request's own function: a definitive answer. */
    static boolean isResponseCodeFor(byte[] request, byte[] frame) {
        byte[] full = Fm9SysexProtocol.fromTransport(frame);
        return Fm9SysexProtocol.functionByte(full) == Fm9SysexProtocol.FN_NAK
                && full.length > 6
                && (full[6] & 0xFF) == Fm9SysexProtocol.functionByte(request);
    }

    /** True when {@code frame} is the kind of frame the FM9 sends in answer to {@code request}. */
    static boolean belongsToRequest(byte[] request, byte[] frame) {
        int requestFn = Fm9SysexProtocol.functionByte(request);
        int fn = Fm9SysexProtocol.functionByte(frame);
        if (fn < 0 || requestFn < 0) {
            return false;
        }
        if (requestFn == Fm9SysexProtocol.FN_BULK_READ) {
            return fn == Fm9SysexProtocol.FN_DUMP_READY
                    || fn == Fm9SysexProtocol.FN_DUMP_DATA
                    || fn == Fm9SysexProtocol.FN_DUMP_END;
        }
        if (requestFn == Fm9SysexProtocol.FN_MULTI) {
            return fn == Fm9SysexProtocol.FN_MULTI
                    && Fm9SysexProtocol.subFunctionByte(frame) == Fm9SysexProtocol.subFunctionByte(request);
        }
        return fn == requestFn;
    }
}
