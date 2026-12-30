package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import com.jamdeck.core.corpus.ChordParser;
import com.jamdeck.core.corpus.ProgressionCorpus;
import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.Progression;
import com.javabot.cp.api.CpFader;
import com.javabot.cp.api.FakeChordPulseApi;
import com.javabot.cp.api.HttpChordPulseApi;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.sun.net.httpserver.HttpServer;

class HarmonicBridgeServiceTest {

    @Test
    void emitsChordChangedStrictlyOnTransitionsAndRespectsAudiationLock() {
        AtomicLong nanos = new AtomicLong(1_000_000_000L);
        FakeChordPulseApi fakeApi = new FakeChordPulseApi();
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             HarmonicBridgeService service = new HarmonicBridgeService(
                     fakeApi, bus, Runnable::run, nanos::get, 0L, false, false)) {

            List<StudioEvent.ChordChangedEvent> chordEvents = new ArrayList<>();
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.SYNC, chordEvents::add);

            Progression prog = ChordParser.parse("Am D", MusicalMode.DORIAN, ProgressionCorpus.loadBuiltInFallback());
            service.loadJamDeckProgression(prog, 0, 120, 4, true); // 120 BPM = 0.5s/beat, 2.0s/bar
            service.awaitIdle();

            assertEquals(1, chordEvents.size());
            assertEquals("Am", chordEvents.get(0).current().symbol());
            assertEquals("D", chordEvents.get(0).next().symbol());

            // Poll mid-bar 0 multiple times: zero duplicate ChordChangedEvents
            nanos.addAndGet(500_000_000L); // beat 1
            service.pollPlayheadTick();
            nanos.addAndGet(500_000_000L); // beat 2
            service.pollPlayheadTick();
            assertEquals(1, chordEvents.size());

            // Cross into bar 1 (2.0s total elapsed) -> transitions to D!
            nanos.addAndGet(1_100_000_000L); // 2.1s
            service.pollPlayheadTick();
            assertEquals(2, chordEvents.size());
            assertEquals("D", chordEvents.get(1).current().symbol());

            // Enable Audiation Lock (1 visible bar, 1 hidden bar) -> bar 1 becomes blanked
            service.audiation().configure(true, 1, 1);
            service.pollPlayheadTick();
            assertTrue(service.audiation().isBlanked());
            assertEquals(3, chordEvents.size());
            assertTrue(chordEvents.get(2).audiationBlanked());

            // Peeking temporarily reveals
            service.audiation().setPeeking(true, nanos.get());
            assertFalse(service.audiation().isBlanked());
        }
    }

    @Test
    void nonChordPulseHttpServerOnPortIsReportedOfflineNotReady() throws Exception {
        HttpServer squatter = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        squatter.createContext("/", ex -> {
            byte[] body = "<html>404 Not Found</html>".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
            ex.close();
        });
        squatter.start();
        try {
            int port = squatter.getAddress().getPort();
            HttpChordPulseApi api = new HttpChordPulseApi("http://127.0.0.1:" + port);
            List<StudioEvent.TransportStateEvent> transport = new ArrayList<>();
            try (StudioEventBus bus = new StudioEventBus(Runnable::run);
                 HarmonicBridgeService service = new HarmonicBridgeService(
                         api, bus, Runnable::run, System::nanoTime, 0L, false, false)) {
                bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, transport::add);
                service.startPolling(10_000L);
                // Wait for initial poll tick
                long deadline = System.currentTimeMillis() + 3_000L;
                while (transport.isEmpty() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(20L);
                }
                service.awaitIdle();
                assertFalse(transport.isEmpty());
                StudioEvent.TransportStateEvent last = transport.get(transport.size() - 1);
                assertFalse(last.reachable(), "Non-ChordPulse 404 server must NEVER report reachable/Ready");
                assertTrue(last.statusMessage().contains("not ChordPulse"),
                        "Expected statusMessage explaining squatter: " + last.statusMessage());
            }
        } finally {
            squatter.stop(0);
        }
    }

    @Test
    void mixerReplyWithoutPlayingFieldDoesNotFlickerPlayingToReady() {
        FakeChordPulseApi fakeApi = new FakeChordPulseApi();
        List<StudioEvent.TransportStateEvent> transport = new ArrayList<>();
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             HarmonicBridgeService service = new HarmonicBridgeService(
                     fakeApi, bus, Runnable::run, System::nanoTime, 0L, false, false)) {
            bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, transport::add);

            service.play();
            service.awaitIdle();
            assertTrue(transport.get(transport.size() - 1).playing());

            // /mixer reply omits 'playing' (null) — must preserve playing=true instead of flickering to Ready
            service.setMixer(Map.of(CpFader.CHORDS, 0.70), false);
            service.awaitIdle();
            StudioEvent.TransportStateEvent afterMixer = transport.get(transport.size() - 1);
            assertTrue(afterMixer.reachable());
            assertTrue(afterMixer.playing(), "/mixer reply must not clear playing=true");
        }
    }
}
