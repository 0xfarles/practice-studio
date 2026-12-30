package com.studio.roulette;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PromptIndexRepositoryTest {

    @TempDir
    Path tempDir;

    private Path createFixtureDb() throws Exception {
        Path db = tempDir.resolve("prompt_index.sqlite");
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

            st.execute("""
                    INSERT INTO tracks VALUES
                    ('t1','demixed_accomp','/tmp/s1',1,180.0,48000,2024,'2024-06-21','Red Rocks','Arcadia'),
                    ('t2','demixed_accomp','/tmp/s2',1,200.0,48000,2023,'2023-09-16','Detroit','Hungersite')
                    """);
            st.execute("""
                    INSERT INTO windows (track_id,start_sec,duration_sec,vibe,quality_score,pulse_score,bpm,
                        rms_dbfs,rms_std_db,rms_slope_db,bass_pct,mid_pct,high_pct,spectral_flatness,keys_active,keys_rel_db)
                    VALUES
                    ('t1',30.0,10.0,'groove',0.91,0.85,112.0,-14.0,1.2,0.1,0.35,0.40,0.25,0.12,1,-3.0),
                    ('t1',90.0,10.0,'peak',0.88,0.80,114.0,-11.0,1.5,0.3,0.30,0.42,0.28,0.15,0,NULL),
                    ('t2',45.0,10.0,'build',0.94,0.82,106.0,-13.0,1.4,0.5,0.32,0.41,0.27,0.11,1,-2.2)
                    """);
        }
        return db;
    }

    @Test
    void summarizesRollsAndPersistsDismissalsWithUndo() throws Exception {
        Path db = createFixtureDb();
        PromptIndexRepository repo = new PromptIndexRepository(db);

        PromptIndexSummary sum = repo.summary();
        assertEquals(2, sum.totalTracks());
        assertEquals(2, sum.uniqueSongs());
        assertEquals(3, sum.activeWindows());
        assertEquals(List.of(2023, 2024), sum.years());

        PromptWindow rolled = repo.roll(new RollFilter("demixed_accomp", 2024, "groove", true, "Arcadia", 0.0), new Random(7L));
        assertNotNull(rolled);
        assertEquals("Arcadia", rolled.song());
        assertEquals(1, rolled.rollCount());

        assertTrue(repo.dismissWindow(rolled.windowId()));
        assertEquals(2, repo.summary().activeWindows());
        assertEquals(1, repo.summary().dismissedWindows());

        assertTrue(repo.undoDismissWindow(rolled.windowId()));
        assertEquals(3, repo.summary().activeWindows());
        assertEquals(0, repo.summary().dismissedWindows());
    }

    @Test
    void rejectsPort8765ToPreventChordPulseCollision() {
        boolean threw = false;
        try {
            new HttpMusicCoCaSidecar(tempDir, tempDir.resolve("db"), tempDir, 8765, "http://127.0.0.1:62422");
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        assertTrue(threw);
        assertFalse(new PromptIndexRepository(tempDir.resolve("nonexistent.sqlite")).exists());
    }
}
