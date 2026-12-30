package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import com.javabot.cp.api.CpFader;
import com.javabot.cp.api.FakeChordPulseApi;
import com.javabot.cp.style.CpStyleCatalog;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;

class QuantizedConductorTest {

    private static JamArrangementCodec.CompiledArrangement twoBarSectionsAt120Bpm() throws Exception {
        String json = """
                {
                  "title": "Two Section Test",
                  "bpm": 120,
                  "sections": [
                    {
                      "id": "s1",
                      "label": "1: Dark Groove",
                      "key": "E",
                      "mode": "dorian",
                      "recommendedRung": "quiet",
                      "recommendedEnergy": 0.15,
                      "chords": [
                        { "symbol": "Em7", "beats": 4 },
                        { "symbol": "A7", "beats": 4 }
                      ]
                    },
                    {
                      "id": "s2",
                      "label": "2: Bliss Peak",
                      "key": "Bb",
                      "mode": "major",
                      "recommendedRung": "peak",
                      "recommendedEnergy": 0.95,
                      "chords": [
                        { "symbol": "Bbmaj7", "beats": 4 },
                        { "symbol": "Eb", "beats": 4 }
                      ]
                    }
                  ]
                }
                """;
        JamArrangementSpec spec = JamArrangementCodec.parse(json);
        return JamArrangementCodec.compile(spec, 0, CpStyleCatalog.bundled());
    }

    @Test
    void loopsIndefinitelyUntilQueuedSwitchesOnLoopLeadAndPreservesGhostAnchor() throws Exception {
        AtomicLong nanos = new AtomicLong(1_000_000_000L);
        FakeChordPulseApi fakeApi = new FakeChordPulseApi();
        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             HarmonicBridgeService service = new HarmonicBridgeService(
                     fakeApi, bus, Runnable::run, nanos::get, 0L, false, false,
                     120L, true, 0.70, true)) {

            List<StudioEvent.SectionQueuedEvent> queuedEvents = new ArrayList<>();
            List<StudioEvent.SectionChangedEvent> changedEvents = new ArrayList<>();
            bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.SYNC, queuedEvents::add);
            bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC, changedEvents::add);

            var compiled = twoBarSectionsAt120Bpm();
            service.loadArrangement(compiled.title(), compiled.sections(), true);
            service.awaitIdle();

            // Initial section 0 loaded with Ghost Anchor baked into .cps header (zero drums/bass!)
            assertEquals(0, service.activeSectionIndex());
            assertEquals(0.0, fakeApi.mixerNow().get(CpFader.DRUMS), 1e-6);
            assertEquals(0.0, fakeApi.mixerNow().get(CpFader.BASS), 1e-6);
            assertEquals(0.70, fakeApi.mixerNow().get(CpFader.CHORDS), 1e-3);
            assertEquals(1, changedEvents.size());

            // Advance 2 full loops (8.0s at 120 BPM; 2 bars = 4.0s) with no queue -> stays on section 0
            nanos.addAndGet(4_200_000_000L);
            service.pollPlayheadTick();
            nanos.addAndGet(4_000_000_000L);
            service.pollPlayheadTick();
            assertEquals(0, service.activeSectionIndex());
            assertEquals(1, changedEvents.size());

            // Now at 0.2s into loop 3; queue section 1 -> SectionQueuedEvent fires immediately (for Pre-Swell)
            service.queueSection(1);
            assertEquals(1, queuedEvents.size());
            assertEquals(1, queuedEvents.get(0).queuedSectionIndex());
            assertTrue(queuedEvents.get(0).preSwellEnabled());
            assertEquals(0, service.activeSectionIndex()); // still on section 0 mid-loop!

            // Mid-loop at 2.5s into loop -> still on section 0
            nanos.addAndGet(2_300_000_000L);
            service.pollPlayheadTick();
            assertEquals(0, service.activeSectionIndex());

            // Reach 3.92s (80 ms left < 120 ms lead) -> quantized switch fires loadText for section 1!
            nanos.addAndGet(1_420_000_000L);
            service.pollPlayheadTick();
            service.awaitIdle();

            assertEquals(1, service.activeSectionIndex());
            assertNull(service.queuedSectionIndex());
            assertEquals(2, changedEvents.size());
            assertEquals("2: Bliss Peak", changedEvents.get(1).activeSection().label());
            assertTrue(changedEvents.get(1).preSwellAlreadyFired());

            // Ghost Anchor persisted across the section switch with zero drum/bass unmuting!
            assertEquals(0.0, fakeApi.mixerNow().get(CpFader.DRUMS), 1e-6);
            assertEquals(0.0, fakeApi.mixerNow().get(CpFader.BASS), 1e-6);
            assertEquals(0.70, fakeApi.mixerNow().get(CpFader.CHORDS), 1e-3);

            // Toggle Ghost Anchor OFF -> sends mixer:reset and restores full mix on next switch
            service.setGhostAnchorEnabled(false);
            service.awaitIdle();
            assertEquals(0.80, fakeApi.mixerNow().get(CpFader.DRUMS), 1e-3);
            assertEquals(0.80, fakeApi.mixerNow().get(CpFader.BASS), 1e-3);

            service.switchSectionNow(0);
            service.awaitIdle();
            assertEquals(0, service.activeSectionIndex());
            assertEquals(0.80, fakeApi.mixerNow().get(CpFader.DRUMS), 1e-3);
        }
    }
}
