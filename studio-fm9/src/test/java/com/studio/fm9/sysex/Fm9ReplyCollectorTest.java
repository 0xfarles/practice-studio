package com.studio.fm9.sysex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

/**
 * Timing rules for collecting the frames that answer one request, driven by a scripted frame
 * source and a virtual clock (no sleeping, no hardware).
 */
class Fm9ReplyCollectorTest {

    private static final long FIRST_REPLY_MS = 1200L;
    private static final long QUIET_MS = 90L;

    /** Frames that "arrive" at fixed times on a clock that only advances when the collector waits. */
    private static final class ScriptedSource implements Fm9ReplyCollector.FrameSource {
        private record Arrival(long atMs, byte[] frame) {
        }

        private final Deque<Arrival> arrivals = new ArrayDeque<>();
        private long nowMs = 0L;

        ScriptedSource arrive(long atMs, byte[] frame) {
            arrivals.add(new Arrival(atMs, frame));
            return this;
        }

        long now() {
            return nowMs;
        }

        @Override
        public byte[] poll(long waitMs) {
            Arrival next = arrivals.peek();
            if (next != null && next.atMs() <= nowMs + waitMs) {
                nowMs = Math.max(nowMs, next.atMs());
                return arrivals.poll().frame();
            }
            nowMs += waitMs;
            return null;
        }
    }

    private static final byte[] GRID_READ = Fm9SysexProtocol.buildGridRead();
    private static final Predicate<byte[]> IS_GRID_REPLY =
            f -> Fm9SysexProtocol.subFunctionByte(f) == Fm9SysexProtocol.SUB_GRID_READ;

    private static byte[] gridReply() {
        return Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_MULTI, Fm9SysexProtocol.SUB_GRID_READ, 0x00);
    }

    private static byte[] tempoBeat() {
        return Fm9SysexProtocol.frame(0x10); // realtime tempo SysEx: nobody asked for it
    }

    private static List<byte[]> collect(ScriptedSource source, byte[] request, Predicate<byte[]> terminal) {
        return Fm9ReplyCollector.collect(source, request, terminal, FIRST_REPLY_MS, QUIET_MS, source::now);
    }

    @Test
    void anUnrelatedFrameDoesNotCutTheWaitForTheRealReplyDownToTheQuietGap() {
        // The reply to a 755-byte grid read takes a while. A tempo beat that lands first used to restart
        // the wait at 90 ms, so the grid reply at 250 ms was reported as missing.
        ScriptedSource source = new ScriptedSource()
                .arrive(10L, tempoBeat())
                .arrive(250L, gridReply());

        List<byte[]> got = collect(source, GRID_READ, IS_GRID_REPLY);

        assertEquals(2, got.size(), "both the stray frame and the reply are handed back");
        assertTrue(IS_GRID_REPLY.test(got.get(1)), "the grid reply must be collected");
        assertEquals(250L, source.now(), "the wait ends the moment the reply arrives");
    }

    @Test
    void repeatedStrayFramesNeverExtendTheWaitPastTheFirstReplyTimeout() {
        ScriptedSource source = new ScriptedSource();
        for (long t = 50L; t <= 3000L; t += 50L) {
            source.arrive(t, tempoBeat());
        }

        List<byte[]> got = collect(source, GRID_READ, IS_GRID_REPLY);

        assertTrue(got.stream().noneMatch(IS_GRID_REPLY), "no reply ever came");
        assertEquals(FIRST_REPLY_MS, source.now(), "stray traffic must not keep the request waiting forever");
    }

    @Test
    void aBurstEndsAtItsTerminalFrameAndAStalledBurstEndsAfterTheQuietGap() {
        byte[] bulkRead = Fm9SysexProtocol.buildBulkRead(58);
        Predicate<byte[]> isEnd = f -> Fm9SysexProtocol.functionByte(f) == Fm9SysexProtocol.FN_DUMP_END;
        List<byte[]> burst = Fm9SysexProtocol.encodeBulkDumpBurst(58, new int[] {1, 2, 3, 4, 5, 6, 7, 8});

        ScriptedSource complete = new ScriptedSource();
        long t = 20L;
        for (byte[] f : burst) {
            complete.arrive(t, f);
            t += 5L;
        }
        List<byte[]> all = collect(complete, bulkRead, isEnd);
        assertEquals(burst.size(), all.size());
        assertEquals(t - 5L, complete.now(), "collection stops at the end frame, without waiting further");

        // Same burst with its end frame lost: frames of this request's own burst start the quiet gap.
        ScriptedSource stalled = new ScriptedSource();
        t = 20L;
        for (byte[] f : burst.subList(0, burst.size() - 1)) {
            stalled.arrive(t, f);
            t += 5L;
        }
        List<byte[]> partial = collect(stalled, bulkRead, isEnd);
        assertEquals(burst.size() - 1, partial.size());
        assertEquals((t - 5L) + QUIET_MS, stalled.now(), "a stalled burst is abandoned after the quiet gap");
    }

    @Test
    void aResponseCodeFrameForTheRequestIsADefinitiveAnswer() {
        byte[] refused = Fm9SysexProtocol.frame(Fm9SysexProtocol.FN_NAK, Fm9SysexProtocol.FN_MULTI, 0x01);
        ScriptedSource source = new ScriptedSource().arrive(30L, refused);

        List<byte[]> got = collect(source, GRID_READ, IS_GRID_REPLY);

        assertEquals(1, got.size());
        assertEquals(30L, source.now(), "a refusal ends the wait at once instead of running out the timeout");
    }

    @Test
    void withoutATerminalPredicateEveryFrameIsCollectedUntilAQuietGap() {
        ScriptedSource source = new ScriptedSource()
                .arrive(10L, tempoBeat())
                .arrive(60L, gridReply())
                .arrive(400L, tempoBeat()); // after the quiet gap: belongs to nobody

        List<byte[]> got = collect(source, GRID_READ, null);

        assertEquals(2, got.size());
        assertEquals(60L + QUIET_MS, source.now());
    }

    @Test
    void nothingAtAllTimesOutAfterTheFirstReplyTimeout() {
        ScriptedSource source = new ScriptedSource();
        assertTrue(collect(source, GRID_READ, IS_GRID_REPLY).isEmpty());
        assertEquals(FIRST_REPLY_MS, source.now());
    }
}
