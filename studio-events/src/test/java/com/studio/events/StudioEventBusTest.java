package com.studio.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class StudioEventBusTest {

    @Test
    void coalescedEdtCollapsesBurstAndDeliversFinalState() throws Exception {
        Queue<Runnable> fakeEdt = new ArrayDeque<>();
        try (StudioEventBus bus = new StudioEventBus(fakeEdt::add)) {
            List<Integer> receivedBars = new ArrayList<>();
            bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.EDT_COALESCED,
                    ev -> receivedBars.add(ev.barIndex()));

            for (int i = 0; i < 10_000; i++) {
                bus.publish(new StudioEvent.BeatTickEvent(
                        i, 384, i, 0, 0.0, 4.0, 120, true, false, i));
            }

            // At most one runnable queued on the fake EDT despite 10,000 bursts
            assertEquals(1, fakeEdt.size());
            while (!fakeEdt.isEmpty()) {
                fakeEdt.poll().run();
            }
            assertEquals(List.of(9999), receivedBars);
        }
    }

    @Test
    void orderedEdtPreservesEveryEdgeEventAndIsolatesExceptions() throws Exception {
        Queue<Runnable> fakeEdt = new ArrayDeque<>();
        try (StudioEventBus bus = new StudioEventBus(fakeEdt::add)) {
            List<String> symbols = new ArrayList<>();
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.EDT_ORDERED, ev -> {
                throw new IllegalStateException("boom");
            });
            bus.subscribe(StudioEvent.ChordChangedEvent.class, DeliveryMode.EDT_ORDERED,
                    ev -> symbols.add(ev.current().symbol()));

            ActiveChord am7 = ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "", null, 6, 0, 0, 4.0);
            ActiveChord d7 = ActiveChord.of(2, "D7", ChordQualityKind.DOM7, "", null, 6, 1, 0, 4.0);

            bus.publish(new StudioEvent.ChordChangedEvent("Jam", am7, d7, 0, 2, 108, 4, HarmonicSource.CHORDPULSE_JAMDECK, false, 1L));
            bus.publish(new StudioEvent.ChordChangedEvent("Jam", d7, am7, 1, 2, 108, 4, HarmonicSource.CHORDPULSE_JAMDECK, false, 2L));

            while (!fakeEdt.isEmpty()) {
                fakeEdt.poll().run();
            }
            assertEquals(List.of("Am7", "D7"), symbols);
            assertEquals("D7", bus.latest(StudioEvent.ChordChangedEvent.class).current().symbol());
        }
    }

    @Test
    void asyncWorkerDeliversOffCallerThreadAndUnsubscribeStopsDelivery() throws Exception {
        try (StudioEventBus bus = new StudioEventBus(Runnable::run)) {
            CountDownLatch latch = new CountDownLatch(1);
            AtomicInteger count = new AtomicInteger();
            AutoCloseable handle = bus.subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.ASYNC_WORKER, ev -> {
                count.incrementAndGet();
                latch.countDown();
            });

            bus.publish(new StudioEvent.PromptSelectedEvent(
                    1L, "t1", "Arcadia", "2024-06-21", "groove", "roulette_live", false, true, "ok", 10L));
            assertTrue(latch.await(2, TimeUnit.SECONDS));
            assertEquals(1, count.get());

            handle.close();
            bus.publish(new StudioEvent.PromptSelectedEvent(
                    2L, "t2", "Hungersite", "2024-06-22", "peak", "roulette_live", false, true, "ok", 20L));
            Thread.sleep(60);
            assertEquals(1, count.get());
        }
    }

    @Test
    void dispatchesConductorEventsAndMigratesLegacySettingsDefaults() throws Exception {
        try (StudioEventBus bus = new StudioEventBus(Runnable::run)) {
            List<String> log = new ArrayList<>();
            bus.subscribe(StudioEvent.ArrangementLoadedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("loaded:" + ev.sections().size()));
            bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("queued:" + ev.queuedSectionIndex()));
            bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("changed:" + ev.activeSection().label()));
            bus.subscribe(StudioEvent.GhostAnchorChangedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("ghost:" + ev.enabled()));
            bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("engine:" + ev.activeSource()));
            bus.subscribe(StudioEvent.StemMixChangedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("mix:" + ev.stemMix()));
            bus.subscribe(StudioEvent.MonitorBusChangedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("mon:" + ev.monitorDevice() + ":" + ev.muted()));
            bus.subscribe(StudioEvent.LoopTempoStateEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("tempo:" + ev.activeBpm() + ":" + ev.bpmMode()));
            bus.subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.SYNC,
                    ev -> log.add("promptBpm:" + (int) Math.round(ev.bpm())));

            JamSectionSummary s1 = new JamSectionSummary(
                    "dark", "1: Dark Groove", "Space", "E", "Dorian", 4, 106, "quiet", 0.15, "Em7 A7");
            JamSectionSummary s2 = new JamSectionSummary(
                    "peak", "2: Bliss Peak", "Lift", "Bb", "Major", 4, 106, "peak", 0.95, "Bbmaj7 Eb F Gm7");

            bus.publish(new StudioEvent.ArrangementLoadedEvent("Arc", List.of(s1, s2), 0, 1L));
            bus.publish(new StudioEvent.SectionQueuedEvent(0, 1, s2, 6.0, true, 2L));
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, s2, false, true, 3L));
            bus.publish(new StudioEvent.GhostAnchorChangedEvent(true, 0.70, 4L));
            bus.publish(new StudioEvent.HarmonicEngineChangedEvent(
                    HarmonicSource.REAL_STEM_LOOPER, "Deep Gliding Groove in B", 115.0,
                    true, true, false, "guitar_plus_keys", 0.0, "BlackHole 2ch", 5L));
            bus.publish(new StudioEvent.StemMixChangedEvent("guitar_only", -3.0, "BlackHole 2ch", 6L));
            bus.publish(new StudioEvent.MonitorBusChangedEvent("Speakers", -12.0, true, true, "", 7L));
            bus.publish(new StudioEvent.LoopTempoStateEvent(115.0, 121.0, 121.0, "type_ii_wander", false, "R3", "", 8L));
            bus.publish(new StudioEvent.PromptSelectedEvent(
                    9L, "trk", "Arcadia", "2025-11-14", "peak", "p1", false, true, "ok", 118.0, 9L));

            assertEquals(List.of(
                    "loaded:2", "queued:1", "changed:2: Bliss Peak", "ghost:true",
                    "engine:REAL_STEM_LOOPER", "mix:guitar_only",
                    "mon:Speakers:true", "tempo:121.0:type_ii_wander", "promptBpm:118"), log);

            // Verify legacy studio.json without conductor or Real Loops Phase 2 fields loads clean defaults
            java.nio.file.Path tmp = java.nio.file.Files.createTempFile("studio-legacy", ".json");
            try {
                java.nio.file.Files.writeString(tmp, "{\"chordPulseUrl\":\"http://127.0.0.1:8765\"}");
                StudioSettings migrated = StudioSettings.loadOrDefault(tmp);
                assertEquals(StudioSettings.DEFAULT_SECTION_SWITCH_LEAD_MS, migrated.sectionSwitchLeadMillis());
                assertEquals(StudioSettings.DEFAULT_GHOST_ANCHOR_CHORDS_LEVEL, migrated.ghostAnchorChordsLevel(), 1e-6);
                assertTrue(migrated.preSwellLadderOnQueue());
                assertEquals(StudioSettings.DEFAULT_REAL_LOOPS_STEM_MIX, migrated.realLoopsDefaultStemMix());
                assertEquals(0.0, migrated.realLoopsGainDb(), 1e-6);
                assertTrue(migrated.realLoopsDir().endsWith("real_loops"));
                assertEquals("", migrated.realLoopsMonitorDevice());
                assertEquals(StudioSettings.DEFAULT_REAL_LOOPS_MONITOR_GAIN_DB, migrated.realLoopsMonitorGainDb(), 1e-6);
                assertEquals(false, migrated.realLoopsMonitorMuted());
                assertEquals(StudioSettings.DEFAULT_REAL_LOOPS_WANDER_CORRIDOR_PCT, migrated.realLoopsWanderCorridorPct(), 1e-6);
                assertEquals(false, migrated.rouletteNearBpmEnabled());
                assertEquals(StudioSettings.DEFAULT_ROULETTE_NEAR_BPM_TOLERANCE, migrated.rouletteNearBpmTolerance());

                // Verify Near BPM persistence & clamping round-trip
                StudioSettings savedNear = migrated.withRouletteNearBpm(true, 99);
                assertEquals(StudioSettings.MAX_ROULETTE_NEAR_BPM_TOLERANCE, savedNear.rouletteNearBpmTolerance());
                savedNear.withRouletteNearBpm(true, 8).save(tmp);
                StudioSettings reloaded = StudioSettings.loadOrDefault(tmp);
                assertTrue(reloaded.rouletteNearBpmEnabled());
                assertEquals(8, reloaded.rouletteNearBpmTolerance());

                // Verify ChordViewProfileSnapshot & ChordVoicingConfig pure-Java round-trip
                ChordVoicingConfig emaj7Cfg = ChordVoicingConfig.empty()
                        .withPin("x-x-x-4-4-4", "Upper G#m · G-B-e", false)
                        .withOverrides("smart_small", "top_3", "0-4", Boolean.TRUE)
                        .withHiddenToggled("0-2-1-1-0-0");
                ChordViewProfileSnapshot chordSnap = ChordViewProfileSnapshot.defaults()
                        .withChordConfig("EM7", emaj7Cfg);
                assertEquals(1, chordSnap.pinnedChordCount());
                assertTrue(chordSnap.embellishmentsEnabled());
                assertEquals("x-x-x-4-4-4", chordSnap.configFor("EM7").pinnedFrets());
                assertEquals(List.of("0-2-1-1-0-0"), chordSnap.configFor("EM7").hiddenFrets());

                // Verify legacy JSON missing showEmbellishments defaults cleanly to true
                com.fasterxml.jackson.databind.ObjectMapper om = new com.fasterxml.jackson.databind.ObjectMapper();
                ChordViewProfileSnapshot legacyChordSnap = om.readValue(
                        "{\"defaultViewMode\":\"smart_small\",\"defaultStringSet\":\"all\",\"includeSusOptions\":true,"
                                + "\"dotLabels\":\"intervals\",\"autoVoiceLead\":true,\"optionsStripExpanded\":true,"
                                + "\"conveyorCount\":4,\"perChord\":{}}",
                        ChordViewProfileSnapshot.class);
                assertTrue(legacyChordSnap.embellishmentsEnabled(),
                        "Legacy profile JSON without showEmbellishments must default cleanly to true");
            } finally {
                java.nio.file.Files.deleteIfExists(tmp);
            }
        }
    }
}
