package com.studio.fm9;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;

class Fm9TempoSyncConductorTest {

    @Test
    void syncsRealLoopsTrackLoadStretchedBeatOneSwapClampingAndReconnect() throws Exception {
        FakeFm9ToneService fake = new FakeFm9ToneService();
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        try (Fm9TempoSyncConductor sync = new Fm9TempoSyncConductor(fake, bus, () -> true, true, 0L)) {
            // 1. Loading a 115 BPM Real Loop syncs 115 immediately
            bus.publish(new StudioEvent.HarmonicEngineChangedEvent(
                    HarmonicSource.REAL_STEM_LOOPER, "Goose Jam in E", 115.0,
                    true, true, false, "guitar_plus_keys", 0.0, "", System.nanoTime()));
            sync.awaitIdleForTest();
            assertEquals(115, fake.currentTempoBpm());
            assertEquals(List.of(115), fake.tempoHistory());

            // 2. Duplicate 115.2 (rounds to 115) is deduplicated
            bus.publish(new StudioEvent.LoopTempoStateEvent(
                    115.0, 115.2, 115.2, "locked", false, "r3", "", System.nanoTime()));
            sync.awaitIdleForTest();
            assertEquals(List.of(115), fake.tempoHistory());

            // 3. In-flight background stretch (stretching=true) does NOT prematurely jump FM9 tempo
            bus.publish(new StudioEvent.LoopTempoStateEvent(
                    115.0, 115.0, 122.0, "wander", true, "r3", "Stretching", System.nanoTime()));
            sync.awaitIdleForTest();
            assertEquals(List.of(115), fake.tempoHistory());

            // 4. Once Beat-1 swap lands (stretching=false, activeBpm=121.8 -> 122), FM9 tempo jumps to 122
            bus.publish(new StudioEvent.LoopTempoStateEvent(
                    115.0, 121.8, 121.8, "wander", false, "r3", "", System.nanoTime()));
            sync.awaitIdleForTest();
            assertEquals(122, fake.currentTempoBpm());
            assertEquals(List.of(115, 122), fake.tempoHistory());

            // 5. Clamping to Fractal [30..250] BPM limits
            sync.onTrackBpmObserved(18.0);
            sync.awaitIdleForTest();
            assertEquals(30, fake.currentTempoBpm());

            sync.onTrackBpmObserved(295.0);
            sync.awaitIdleForTest();
            assertEquals(250, fake.currentTempoBpm());

            // 6. Disabling Sync BPM suppresses sends; re-enabling immediately pushes latest desired BPM
            sync.setEnabled(false);
            sync.onTrackBpmObserved(108.0);
            sync.awaitIdleForTest();
            assertEquals(250, fake.currentTempoBpm());

            sync.setEnabled(true);
            sync.awaitIdleForTest();
            assertEquals(108, fake.currentTempoBpm());

            // 7. Reconnecting FM9 re-pushes current desired BPM
            int beforeReconnectCount = fake.tempoHistory().size();
            sync.onFm9Reconnected();
            sync.awaitIdleForTest();
            assertEquals(beforeReconnectCount + 1, fake.tempoHistory().size());
            assertEquals(108, fake.currentTempoBpm());
        } finally {
            bus.close();
        }
    }
}
