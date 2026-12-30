package com.studio.roulette;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Direct JDBC WAL reader/writer for {@code mrt3-goose}'s {@code prompt_index.sqlite}.
 *
 * <p>Preserves the exact SQLite schema and 3-level hierarchical diversity sampler
 * from {@code src/mrt3_goose/prompts/index_store.py} (target vibe mix -> song
 * inverse-recency -> window quality &amp; show diversity), plus persistent
 * {@code dismissals} survive Python re-indexing.
 */
public final class PromptIndexRepository {

    private static final Logger LOG = LoggerFactory.getLogger(PromptIndexRepository.class);
    private static final double DISMISS_PAD_SEC = 2.0;
    private static final int SQLITE_BUSY_TIMEOUT_MS = 30_000;
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    private static final Map<String, Double> TARGET_VIBE_WEIGHTS = Map.of(
            "groove", 0.40,
            "build", 0.30,
            "quiet", 0.15,
            "peak", 0.15
    );

    private volatile Path dbPath;
    private final Object sessionLock = new Object();
    private final Map<String, Integer> sessionSongRolls = new HashMap<>();
    private final Map<String, Integer> sessionShowRolls = new HashMap<>();
    private final Deque<Long> recentWindowIds = new ArrayDeque<>();

    public PromptIndexRepository(Path dbPath) {
        this.dbPath = Objects.requireNonNull(dbPath, "dbPath");
    }

    public Path dbPath() {
        return dbPath;
    }

    public void setDbPath(Path newPath) {
        this.dbPath = Objects.requireNonNull(newPath, "newPath");
        synchronized (sessionLock) {
            sessionSongRolls.clear();
            sessionShowRolls.clear();
            recentWindowIds.clear();
        }
    }

    public boolean exists() {
        Path p = dbPath;
        return p != null && Files.isRegularFile(p);
    }

    public PromptIndexSummary summary() throws SQLException {
        if (!exists()) {
            return PromptIndexSummary.empty();
        }
        try (Connection conn = connect()) {
            int totalTracks = querySingleInt(conn, "SELECT COUNT(*) FROM tracks");
            int activeWindows = querySingleInt(conn, "SELECT COUNT(*) FROM windows WHERE dismissed = 0");
            int dismissedWindows = querySingleInt(conn, "SELECT COUNT(*) FROM windows WHERE dismissed = 1");

            List<Integer> years = new ArrayList<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT DISTINCT year FROM tracks WHERE year IS NOT NULL ORDER BY year")) {
                while (rs.next()) {
                    years.add(rs.getInt(1));
                }
            }

            Map<String, Integer> modes = new LinkedHashMap<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT t.source_mode, COUNT(w.window_id)
                         FROM windows w JOIN tracks t ON w.track_id = t.track_id
                         WHERE w.dismissed = 0
                         GROUP BY t.source_mode
                         ORDER BY t.source_mode
                         """)) {
                while (rs.next()) {
                    modes.put(rs.getString(1), rs.getInt(2));
                }
            }

            Map<String, Integer> vibes = new LinkedHashMap<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT vibe, COUNT(*) FROM windows WHERE dismissed = 0 GROUP BY vibe ORDER BY vibe")) {
                while (rs.next()) {
                    vibes.put(rs.getString(1), rs.getInt(2));
                }
            }

            Set<String> normalizedSongs = new HashSet<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT DISTINCT song FROM tracks")) {
                while (rs.next()) {
                    normalizedSongs.add(normalizeSongKey(rs.getString(1)));
                }
            }

            return new PromptIndexSummary(
                    totalTracks,
                    normalizedSongs.size(),
                    activeWindows,
                    dismissedWindows,
                    years,
                    modes,
                    vibes
            );
        }
    }

    /** Samples one window via hierarchical diversity weighting (vibe -> song -> window). */
    public PromptWindow roll(RollFilter filter, Random rng) throws SQLException {
        if (!exists()) {
            return null;
        }
        RollFilter f = filter == null ? RollFilter.defaults() : filter;
        Random picker = rng == null ? new Random() : rng;

        List<PromptWindow> rows = queryWindows(f, 0);
        if (rows.isEmpty()) {
            return null;
        }

        PromptWindow chosen;
        synchronized (sessionLock) {
            Set<Long> recentSet = new HashSet<>();
            int skip = Math.max(0, recentWindowIds.size() - 20);
            int idx = 0;
            for (Long id : recentWindowIds) {
                if (idx++ >= skip) {
                    recentSet.add(id);
                }
            }
            List<PromptWindow> pool = rows.stream()
                    .filter(w -> !recentSet.contains(w.windowId()))
                    .toList();
            if (pool.isEmpty()) {
                pool = rows;
            }

            // Level 1: Hierarchical target vibe selection when vibe == "all"
            if (f.vibe() == null || f.vibe().isBlank() || "all".equalsIgnoreCase(f.vibe())) {
                Map<String, List<PromptWindow>> byVibe = new LinkedHashMap<>();
                for (PromptWindow w : pool) {
                    byVibe.computeIfAbsent(w.vibe(), k -> new ArrayList<>()).add(w);
                }
                List<String> vibeKeys = new ArrayList<>(byVibe.keySet());
                Collections.sort(vibeKeys);
                double[] vibeWeights = new double[vibeKeys.size()];
                for (int i = 0; i < vibeKeys.size(); i++) {
                    vibeWeights[i] = TARGET_VIBE_WEIGHTS.getOrDefault(vibeKeys.get(i), 0.15);
                }
                String chosenVibe = weightedPick(vibeKeys, vibeWeights, picker);
                pool = byVibe.get(chosenVibe);
            }

            // Level 2: Song-level weighting so large songs don't drown out rarer songs
            Map<String, List<PromptWindow>> bySong = new LinkedHashMap<>();
            for (PromptWindow w : pool) {
                bySong.computeIfAbsent(normalizeSongKey(w.song()), k -> new ArrayList<>()).add(w);
            }
            List<String> songKeys = new ArrayList<>(bySong.keySet());
            Collections.sort(songKeys);
            double[] songWeights = new double[songKeys.size()];
            for (int i = 0; i < songKeys.size(); i++) {
                int rolls = sessionSongRolls.getOrDefault(songKeys.get(i), 0);
                songWeights[i] = 1.0 / (1.0 + 3.0 * rolls);
            }
            String chosenSongKey = weightedPick(songKeys, songWeights, picker);
            List<PromptWindow> songPool = bySong.get(chosenSongKey);

            // Level 3: Window selection within song by quality & inverse recency
            double[] winWeights = new double[songPool.size()];
            for (int i = 0; i < songPool.size(); i++) {
                PromptWindow w = songPool.get(i);
                double q = Math.max(w.qualityScore(), 0.05);
                double showPen = 1.0 + 1.5 * sessionShowRolls.getOrDefault(w.showDate(), 0);
                double histPen = 1.0 + 0.5 * w.rollCount();
                winWeights[i] = Math.pow(q, 1.5) / (showPen * histPen);
            }
            chosen = weightedPick(songPool, winWeights, picker);

            sessionSongRolls.merge(chosenSongKey, 1, Integer::sum);
            sessionShowRolls.merge(chosen.showDate(), 1, Integer::sum);
            recentWindowIds.addLast(chosen.windowId());
            while (recentWindowIds.size() > 100) {
                recentWindowIds.removeFirst();
            }
        }

        // Best-effort roll_count increment (matches index_store.py B4 rule)
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE windows SET roll_count = roll_count + 1 WHERE window_id = ?")) {
            ps.setLong(1, chosen.windowId());
            ps.executeUpdate();
        } catch (SQLException e) {
            LOG.debug("Skipping roll_count increment due to transient lock: {}", e.getMessage());
        }

        return new PromptWindow(
                chosen.windowId(), chosen.trackId(), chosen.sourceMode(), chosen.sourcePath(),
                chosen.durationTotalSec(), chosen.year(), chosen.showDate(), chosen.venue(),
                chosen.song(), chosen.startSec(), chosen.durationSec(), chosen.vibe(),
                chosen.qualityScore(), chosen.pulseScore(), chosen.bpm(), chosen.rmsDbfs(),
                chosen.bassPct(), chosen.midPct(), chosen.highPct(), chosen.keysActive(),
                chosen.keysRelDb(), chosen.dismissed(), chosen.rollCount() + 1
        );
    }

    /** Returns top matching windows ordered by quality score for quick browsing. */
    public List<PromptWindow> browse(RollFilter filter, int limit) throws SQLException {
        if (!exists()) {
            return List.of();
        }
        return queryWindows(filter == null ? RollFilter.defaults() : filter, Math.max(1, limit));
    }

    /** Returns all active candidate windows belonging to one track ordered by start time. */
    public List<PromptWindow> trackWindows(String trackId) throws SQLException {
        if (!exists() || trackId == null || trackId.isBlank()) {
            return List.of();
        }
        String sql = """
                SELECT w.*, t.source_mode, t.source_path, t.duration_sec AS duration_total_sec,
                       t.year, t.show_date, t.venue, t.song
                FROM windows w
                JOIN tracks t ON w.track_id = t.track_id
                WHERE w.track_id = ? AND w.dismissed = 0
                ORDER BY w.start_sec
                """;
        List<PromptWindow> out = new ArrayList<>();
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(readWindow(rs));
                }
            }
        }
        return out;
    }

    /** Dismisses a window and persists its padded time range in {@code dismissals}. */
    public boolean dismissWindow(long windowId) throws SQLException {
        if (!exists()) {
            return false;
        }
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try {
                String sourcePath;
                double startSec;
                double durationSec;
                try (PreparedStatement ps = conn.prepareStatement("""
                        SELECT t.source_path, w.start_sec, w.duration_sec
                        FROM windows w JOIN tracks t ON w.track_id = t.track_id
                        WHERE w.window_id = ?
                        """)) {
                    ps.setLong(1, windowId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return false;
                        }
                        sourcePath = rs.getString("source_path");
                        startSec = rs.getDouble("start_sec");
                        durationSec = rs.getDouble("duration_sec");
                    }
                }
                int updated;
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE windows SET dismissed = 1 WHERE window_id = ?")) {
                    ps.setLong(1, windowId);
                    updated = ps.executeUpdate();
                }
                double lo = Math.max(0.0, startSec - DISMISS_PAD_SEC);
                double hi = startSec + durationSec + DISMISS_PAD_SEC;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO dismissals (source_path, start_sec, end_sec, created_at) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, sourcePath);
                    ps.setDouble(2, lo);
                    ps.setDouble(3, hi);
                    ps.setDouble(4, System.currentTimeMillis() / 1000.0);
                    ps.executeUpdate();
                }
                conn.commit();
                return updated > 0;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Restores a dismissed window and deletes matching persistent dismissal rows. */
    public boolean undoDismissWindow(long windowId) throws SQLException {
        if (!exists()) {
            return false;
        }
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try {
                String sourcePath;
                double startSec;
                double durationSec;
                try (PreparedStatement ps = conn.prepareStatement("""
                        SELECT t.source_path, w.start_sec, w.duration_sec
                        FROM windows w JOIN tracks t ON w.track_id = t.track_id
                        WHERE w.window_id = ?
                        """)) {
                    ps.setLong(1, windowId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return false;
                        }
                        sourcePath = rs.getString("source_path");
                        startSec = rs.getDouble("start_sec");
                        durationSec = rs.getDouble("duration_sec");
                    }
                }
                int updated;
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE windows SET dismissed = 0 WHERE window_id = ?")) {
                    ps.setLong(1, windowId);
                    updated = ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("""
                        DELETE FROM dismissals
                        WHERE source_path = ? AND start_sec <= ? AND end_sec >= ?
                        """)) {
                    ps.setString(1, sourcePath);
                    ps.setDouble(2, startSec + durationSec);
                    ps.setDouble(3, startSec);
                    ps.executeUpdate();
                }
                conn.commit();
                return updated > 0;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    public static String normalizeSongKey(String song) {
        if (song == null) {
            return "unknown";
        }
        String s = song.strip().toLowerCase(Locale.ROOT).replace("&", " and ");
        s = NON_ALNUM.matcher(s).replaceAll(" ").strip();
        return s.isEmpty() ? "unknown" : s;
    }

    private List<PromptWindow> queryWindows(RollFilter f, int limit) throws SQLException {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        clauses.add("w.dismissed = 0");
        clauses.add("w.quality_score >= ?");
        params.add(f.minQuality());

        if (f.sourceMode() != null && !f.sourceMode().isBlank() && !"all".equalsIgnoreCase(f.sourceMode())) {
            clauses.add("t.source_mode = ?");
            params.add(f.sourceMode());
        }
        if (f.year() != null) {
            clauses.add("t.year = ?");
            params.add(f.year());
        }
        if (f.vibe() != null && !f.vibe().isBlank() && !"all".equalsIgnoreCase(f.vibe())) {
            clauses.add("w.vibe = ?");
            params.add(f.vibe());
        }
        if (f.keysOnly()) {
            clauses.add("w.keys_active = 1");
        }
        if (f.hasNearBpmFilter()) {
            clauses.add("w.bpm > 0 AND ABS(w.bpm - ?) <= ?");
            params.add(f.nearBpmReference());
            params.add(f.nearBpmTolerance());
        }
        if (f.query() != null && !f.query().isBlank()) {
            String like = "%" + f.query().strip() + "%";
            clauses.add("(t.song LIKE ? OR t.venue LIKE ? OR t.show_date LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        StringBuilder sql = new StringBuilder("""
                SELECT w.*, t.source_mode, t.source_path, t.duration_sec AS duration_total_sec,
                       t.year, t.show_date, t.venue, t.song
                FROM windows w
                JOIN tracks t ON w.track_id = t.track_id
                WHERE\s""");
        sql.append(String.join(" AND ", clauses));
        if (limit > 0) {
            sql.append(" ORDER BY w.quality_score DESC LIMIT ?");
            params.add(limit);
        }

        List<PromptWindow> out = new ArrayList<>();
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(readWindow(rs));
                }
            }
        }
        return out;
    }

    private Connection connect() throws SQLException {
        Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys=ON;");
            st.execute("PRAGMA busy_timeout=" + SQLITE_BUSY_TIMEOUT_MS + ";");
        }
        return conn;
    }

    private static int querySingleInt(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static PromptWindow readWindow(ResultSet rs) throws SQLException {
        Object yearObj = rs.getObject("year");
        Integer year = yearObj == null ? null : ((Number) yearObj).intValue();
        Object keysRelObj = rs.getObject("keys_rel_db");
        Double keysRelDb = keysRelObj == null ? null : ((Number) keysRelObj).doubleValue();
        return new PromptWindow(
                rs.getLong("window_id"),
                rs.getString("track_id"),
                rs.getString("source_mode"),
                rs.getString("source_path"),
                rs.getDouble("duration_total_sec"),
                year,
                rs.getString("show_date"),
                rs.getString("venue"),
                rs.getString("song"),
                rs.getDouble("start_sec"),
                rs.getDouble("duration_sec"),
                rs.getString("vibe"),
                rs.getDouble("quality_score"),
                rs.getDouble("pulse_score"),
                rs.getDouble("bpm"),
                rs.getDouble("rms_dbfs"),
                rs.getDouble("bass_pct"),
                rs.getDouble("mid_pct"),
                rs.getDouble("high_pct"),
                rs.getInt("keys_active") != 0,
                keysRelDb,
                rs.getInt("dismissed") != 0,
                rs.getInt("roll_count")
        );
    }

    private static <T> T weightedPick(List<T> items, double[] weights, Random rng) {
        double total = 0.0;
        for (double w : weights) {
            total += Math.max(0.0, w);
        }
        if (!(total > 0.0)) {
            return items.get(rng.nextInt(items.size()));
        }
        double target = rng.nextDouble() * total;
        double acc = 0.0;
        for (int i = 0; i < items.size(); i++) {
            acc += Math.max(0.0, weights[i]);
            if (target <= acc) {
                return items.get(i);
            }
        }
        return items.get(items.size() - 1);
    }
}
