package com.studio.roulette;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.events.DeliveryMode;
import com.studio.events.HarmonicSource;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;

class PromptRoulettePanelTest {

    @TempDir
    Path tempDir;

    @Test
    void switchingDatabaseRebuildsYearFilterAndRetargetsMusicCoCaSidecar() throws Exception {
        Path gooseDb = createDb(tempDir.resolve("prompt_index.sqlite"), List.of(
                new TrackRow("g1", 2023, "2023-09-16", "Detroit", "Hungersite"),
                new TrackRow("g2", 2024, "2024-06-21", "Red Rocks", "Arcadia")
        ));
        Path spaffordDb = createDb(tempDir.resolve("prompt_index_spafford.sqlite"), List.of(
                new TrackRow("s1", 2025, "2025-11-14", "Denver", "Leave the Light On"),
                new TrackRow("s2", 2026, "2026-02-07", "Phoenix", "The Reprise")
        ));

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        musicCoCa.setIndexDbPath(gooseDb);
        PromptIndexRepository repo = new PromptIndexRepository(gooseDb);

        PromptRoulettePanel[] holder = new PromptRoulettePanel[1];
        SwingUtilities.invokeAndWait(() ->
                holder[0] = new PromptRoulettePanel(repo, musicCoCa, bus, List.of(gooseDb, spaffordDb)));
        PromptRoulettePanel panel = holder[0];
        try {
            // Wait for initial Goose DB years to populate
            waitUntil(() -> readOnEdt(panel::yearFilterItems).equals(List.of("All Years", "2023", "2024")));

            // Select a Goose-specific year ("2023") before switching to Spafford DB
            SwingUtilities.invokeAndWait(() -> panel.selectYearFilter("2023"));
            assertEquals("2023", readOnEdt(panel::selectedYearFilter));

            // Switch to Spafford DB (years 2025, 2026)
            SwingUtilities.invokeAndWait(() -> panel.selectDatabase(spaffordDb));

            // Sidecar must immediately be retargeted to Spafford DB
            assertEquals(spaffordDb.toAbsolutePath().normalize(), musicCoCa.indexDbPath());

            // Year dropdown must fully rebuild to Spafford's years and reset stale 2023 selection
            waitUntil(() -> readOnEdt(panel::yearFilterItems).equals(List.of("All Years", "2025", "2026")));
            assertEquals("All Years", readOnEdt(panel::selectedYearFilter));

            // Switching back to Goose DB rebuilds back to 2023, 2024
            SwingUtilities.invokeAndWait(() -> panel.selectDatabase(gooseDb));
            assertEquals(gooseDb.toAbsolutePath().normalize(), musicCoCa.indexDbPath());
            waitUntil(() -> readOnEdt(panel::yearFilterItems).equals(List.of("All Years", "2023", "2024")));
        } finally {
            SwingUtilities.invokeAndWait(panel::close);
            bus.close();
        }
    }

    /** Test 13 (R9): year filter is restored when applyFilterState switches to a different database. */
    @Test
    void applyFilterStateRestoresYearFilterWhenSwitchingDatabase() throws Exception {
        Path gooseDb = createDb(tempDir.resolve("prompt_index_r9.sqlite"), List.of(
                new TrackRow("g1", 2023, "2023-09-16", "Detroit", "Hungersite"),
                new TrackRow("g2", 2024, "2024-06-21", "Red Rocks", "Arcadia")
        ));
        Path spaffordDb = createDb(tempDir.resolve("prompt_index_spafford_r9.sqlite"), List.of(
                new TrackRow("s1", 2025, "2025-11-14", "Denver", "Leave the Light On"),
                new TrackRow("s2", 2026, "2026-02-07", "Phoenix", "The Reprise")
        ));

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        musicCoCa.setIndexDbPath(gooseDb);
        PromptIndexRepository repo = new PromptIndexRepository(gooseDb);

        PromptRoulettePanel[] holder = new PromptRoulettePanel[1];
        SwingUtilities.invokeAndWait(() ->
                holder[0] = new PromptRoulettePanel(repo, musicCoCa, bus, List.of(gooseDb, spaffordDb)));
        PromptRoulettePanel panel = holder[0];
        try {
            waitUntil(() -> readOnEdt(panel::yearFilterItems).equals(List.of("All Years", "2023", "2024")));

            // Apply a profile filter state targeting Spafford DB + year "2026"
            PromptRoulettePanel.RouletteFilterState savedState = new PromptRoulettePanel.RouletteFilterState(
                    "prompt_index_spafford_r9.sqlite",
                    "Accomp Only",
                    "All Vibes",
                    "2026",
                    false,
                    false,
                    10,
                    ""
            );
            SwingUtilities.invokeAndWait(() -> panel.applyFilterState(savedState));

            waitUntil(() -> readOnEdt(panel::yearFilterItems).equals(List.of("All Years", "2025", "2026")));
            assertEquals("2026", readOnEdt(panel::selectedYearFilter),
                    "Year filter '2026' must be restored after switching DB and repopulating yearBox");
            waitUntil(() -> readOnEdt(panel::tableRowCount) == 1);
            assertEquals("s2", readOnEdt(panel::visibleTableWindows).get(0).trackId(),
                    "Browse table must be filtered to the restored year '2026'");
        } finally {
            SwingUtilities.invokeAndWait(panel::close);
            bus.close();
        }
    }

    @Test
    void sendRandomFromTableDispatchesFilteredPocketAndAvoidsRepeatingCurrentRow() throws Exception {
        Path db = createDb(tempDir.resolve("prompt_index_spafford.sqlite"), List.of(
                new TrackRow("s1", 2025, "2025-11-14", "Denver", "Armageddon"),
                new TrackRow("s2", 2026, "2026-02-07", "Phoenix", "Ginger Stardust")
        ));

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        List<StudioEvent.PromptSelectedEvent> sentEvents = new CopyOnWriteArrayList<>();
        bus.subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.EDT_ORDERED, sentEvents::add);

        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        musicCoCa.setIndexDbPath(db);
        PromptIndexRepository repo = new PromptIndexRepository(db);

        PromptRoulettePanel[] holder = new PromptRoulettePanel[1];
        SwingUtilities.invokeAndWait(() ->
                holder[0] = new PromptRoulettePanel(repo, musicCoCa, bus, List.of(db)));
        PromptRoulettePanel panel = holder[0];
        try {
            waitUntil(() -> readOnEdt(panel::tableRowCount) == 2);

            boolean started1 = readOnEdt(panel::sendRandomFromTableToA2a);
            assertTrue(started1);
            waitUntil(() -> sentEvents.size() == 1);
            StudioEvent.PromptSelectedEvent first = sentEvents.get(0);
            assertTrue(first.sentLive());

            // Second click must select the OTHER row from the 2-row filtered table
            waitUntil(() -> readOnEdt(panel::sendRandomFromTableToA2a));
            waitUntil(() -> sentEvents.size() == 2);
            StudioEvent.PromptSelectedEvent second = sentEvents.get(1);
            assertTrue(second.sentLive());
            assertNotEquals(first.windowId(), second.windowId(),
                    "Consecutive Random-from-Table clicks should not repeat the same row");
        } finally {
            SwingUtilities.invokeAndWait(panel::close);
            bus.close();
        }
    }

    @Test
    void nearBpmFilterConstrainsTableAndRandomSendRespectsDeadbandAndZeroMatches() throws Exception {
        Path db = createDb(tempDir.resolve("prompt_index_bpm.sqlite"), List.of(
                new TrackRow("t_zero", 2025, "2025-01-01", "Club", "Unknown Tempo", 0.0),
                new TrackRow("t_slow", 2025, "2025-02-01", "Denver", "Slow Ballad", 82.0),
                new TrackRow("t_mid1", 2025, "2025-03-01", "Denver", "Armageddon", 112.0),
                new TrackRow("t_mid2", 2026, "2026-01-10", "Phoenix", "Leave the Light On", 121.0),
                new TrackRow("t_fast", 2026, "2026-02-07", "Phoenix", "Fast Burner", 148.0)
        ));

        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);
        List<StudioEvent.PromptSelectedEvent> sentEvents = new CopyOnWriteArrayList<>();
        bus.subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.EDT_ORDERED, sentEvents::add);

        FakeMusicCoCaBridge musicCoCa = new FakeMusicCoCaBridge();
        musicCoCa.setIndexDbPath(db);
        PromptIndexRepository repo = new PromptIndexRepository(db);

        AtomicReference<Boolean> persistedEnabled = new AtomicReference<>();
        AtomicInteger persistedTol = new AtomicInteger();

        PromptRoulettePanel[] holder = new PromptRoulettePanel[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new PromptRoulettePanel(
                repo, musicCoCa, bus, List.of(db),
                false, 10, 0.0,
                (en, tol) -> {
                    persistedEnabled.set(en);
                    persistedTol.set(tol);
                }));
        PromptRoulettePanel panel = holder[0];
        try {
            // 1. Near BPM OFF -> all 5 rows visible
            waitUntil(() -> readOnEdt(panel::tableRowCount) == 5);
            assertEquals("Near BPM", readOnEdt(panel::nearBpmLabelText));

            // 2. Feed reference BPM 115 from active harmonic engine -> label becomes "Near 115"
            bus.publish(new StudioEvent.HarmonicEngineChangedEvent(
                    HarmonicSource.REAL_STEM_LOOPER, "Deep Gliding Groove in B", 115.0,
                    true, true, false, "guitar_plus_keys", 0.0, "BlackHole 2ch", 1L));
            waitUntil(() -> "Near 115".equals(readOnEdt(panel::nearBpmLabelText)));

            // 3. Enable Near BPM ±10 (105..125) -> filters strictly to t_mid1 (112) & t_mid2 (121)
            SwingUtilities.invokeAndWait(() -> panel.setNearBpmFilter(true, 10));
            assertEquals(Boolean.TRUE, persistedEnabled.get());
            assertEquals(10, persistedTol.get());
            waitUntil(() -> readOnEdt(panel::tableRowCount) == 2);

            List<PromptWindow> visible = readOnEdt(panel::visibleTableWindows);
            Set<String> visibleIds = visible.stream().map(PromptWindow::trackId).collect(java.util.stream.Collectors.toSet());
            assertEquals(Set.of("t_mid1", "t_mid2"), visibleIds,
                    "Near 115 ±10 must exclude bpm=0, bpm=82, and bpm=148");

            // 4. sendRandomFromTableToA2a() strictly picks from the 2 visible filtered rows
            for (int i = 0; i < 4; i++) {
                int expectedCount = i + 1;
                waitUntil(() -> readOnEdt(panel::sendRandomFromTableToA2a));
                waitUntil(() -> sentEvents.size() == expectedCount);
                StudioEvent.PromptSelectedEvent ev = sentEvents.get(i);
                assertTrue(Set.of("t_mid1", "t_mid2").contains(ev.trackId()),
                        "Random send picked out-of-range track: " + ev.trackId() + " (" + ev.bpm() + " BPM)");
                assertTrue(ev.bpm() > 0.0 && Math.abs(ev.bpm() - 115.0) <= 10.0);
            }

            // 5. Type-II Wander micro-drift stays anchored to native 115 BPM (no table flicker!)
            bus.publish(new StudioEvent.LoopTempoStateEvent(
                    115.0, 119.0, 119.0, "type_ii_wander", false, "R3", "Wander", 2L));
            Thread.sleep(60L);
            assertEquals("Near 115", readOnEdt(panel::nearBpmLabelText));

            // 6. Small ChordPulse / Locked deadband drift (< 2 BPM) does not churn reference BPM
            bus.publish(new StudioEvent.LoopTempoStateEvent(
                    115.0, 116.5, 116.5, "locked", false, "R3", "", 3L));
            Thread.sleep(60L);
            assertEquals("Near 115", readOnEdt(panel::nearBpmLabelText));

            // 7. Tighten tolerance to ±2 (113..117 -> 0 matches): random send returns false & shows friendly status
            int beforeCount = sentEvents.size();
            SwingUtilities.invokeAndWait(() -> panel.setNearBpmFilter(true, 2));
            waitUntil(() -> readOnEdt(panel::tableRowCount) == 0);
            assertFalse(readOnEdt(panel::sendRandomFromTableToA2a),
                    "Random send must not dispatch anything when 0 rows match");
            assertEquals(beforeCount, sentEvents.size());
            assertTrue(readOnEdt(panel::statusText).contains("No pockets match Near 115 ±2 BPM"),
                    "Expected friendly 0-match status, got: " + readOnEdt(panel::statusText));
        } finally {
            SwingUtilities.invokeAndWait(panel::close);
            bus.close();
        }
    }

    private record TrackRow(String id, int year, String date, String venue, String song, double bpm) {
        TrackRow(String id, int year, String date, String venue, String song) {
            this(id, year, date, venue, song, 110.0);
        }
    }

    private static Path createDb(Path db, List<TrackRow> rows) throws Exception {
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE tracks (
                        track_id TEXT PRIMARY KEY,
                        source_mode TEXT NOT NULL,
                        source_path TEXT NOT NULL UNIQUE,
                        mtime_ns INTEGER NOT NULL,
                        duration_sec REAL NOT NULL,
                        sample_rate INTEGER NOT NULL,
                        year INTEGER,
                        show_date TEXT NOT NULL,
                        venue TEXT NOT NULL,
                        song TEXT NOT NULL
                    )""");
            st.execute("""
                    CREATE TABLE windows (
                        window_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        track_id TEXT NOT NULL REFERENCES tracks(track_id) ON DELETE CASCADE,
                        start_sec REAL NOT NULL,
                        duration_sec REAL NOT NULL,
                        vibe TEXT NOT NULL,
                        quality_score REAL NOT NULL,
                        pulse_score REAL NOT NULL,
                        bpm REAL NOT NULL,
                        rms_dbfs REAL NOT NULL,
                        rms_std_db REAL NOT NULL,
                        rms_slope_db REAL NOT NULL,
                        bass_pct REAL NOT NULL,
                        mid_pct REAL NOT NULL,
                        high_pct REAL NOT NULL,
                        spectral_flatness REAL NOT NULL,
                        keys_active INTEGER NOT NULL,
                        keys_rel_db REAL,
                        dismissed INTEGER NOT NULL DEFAULT 0,
                        roll_count INTEGER NOT NULL DEFAULT 0
                    )""");
            st.execute("""
                    CREATE TABLE dismissals (
                        dismissal_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        source_path TEXT NOT NULL,
                        start_sec REAL NOT NULL,
                        end_sec REAL NOT NULL,
                        created_at REAL NOT NULL
                    )""");
            for (TrackRow r : rows) {
                st.execute(String.format(
                        "INSERT INTO tracks VALUES ('%s','demixed_accomp','/tmp/%s',1,180.0,48000,%d,'%s','%s','%s')",
                        r.id(), r.id(), r.year(), r.date(), r.venue(), r.song()));
                st.execute(String.format(
                        java.util.Locale.ROOT,
                        "INSERT INTO windows (track_id,start_sec,duration_sec,vibe,quality_score,pulse_score,bpm,"
                                + "rms_dbfs,rms_std_db,rms_slope_db,bass_pct,mid_pct,high_pct,spectral_flatness,"
                                + "keys_active,keys_rel_db) VALUES "
                                + "('%s',30.0,10.0,'groove',0.91,0.85,%.1f,-14.0,1.2,0.1,0.35,0.40,0.25,0.12,1,-3.0)",
                        r.id(), r.bpm()));
            }
        }
        return db;
    }

    private static <T> T readOnEdt(java.util.function.Supplier<T> supplier) {
        Object[] out = new Object[1];
        try {
            SwingUtilities.invokeAndWait(() -> out[0] = supplier.get());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        @SuppressWarnings("unchecked")
        T val = (T) out[0];
        return val;
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(30L);
        }
        assertTrue(condition.getAsBoolean(), "Timed out waiting for expected UI state");
    }
}
