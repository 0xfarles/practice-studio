package com.studio.fm9.sysex;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lightweight rolling file + SLF4J diagnostic log for Fractal FM9 planning, topology execution,
 * readback verification, and optional raw SysEx tracing.
 *
 * <p>Writes timestamped lines to {@code ~/.practice-studio/fm9-session.log} (best-effort, rotates
 * at 2 MiB, never throws on sandboxed/read-only filesystems). Enable full raw TX/RX SysEx hex
 * tracing with {@code -Dfm9.sysex.trace=true} (or env {@code FM9_SYSEX_TRACE=1}).
 */
public final class Fm9DiagnosticLog {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9DiagnosticLog.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT);
    private static final long MAX_BYTES = 2L * 1024L * 1024L;
    private static final Object FILE_LOCK = new Object();
    private static final Path LOG_FILE = resolveLogPath();
    private static final boolean TRACE_ENABLED = Boolean.getBoolean("fm9.sysex.trace")
            || "1".equals(System.getenv("FM9_SYSEX_TRACE"))
            || "true".equalsIgnoreCase(System.getenv("FM9_SYSEX_TRACE"));
    private static final boolean FILE_LOGGING_ENABLED = !Boolean.getBoolean("fm9.log.disableFile")
            && System.getProperty("surefire.test.class.path") == null;

    private Fm9DiagnosticLog() {
    }

    public static boolean isSysexTraceEnabled() {
        return TRACE_ENABLED || LOG.isTraceEnabled();
    }

    public static Path logFilePath() {
        return LOG_FILE;
    }

    public static void info(String component, String message) {
        LOG.info("[{}] {}", component, message);
        appendFile("INFO", component, message);
    }

    public static void warn(String component, String message) {
        LOG.warn("[{}] {}", component, message);
        appendFile("WARN", component, message);
    }

    public static void traceFrame(String direction, byte[] raw) {
        if (!isSysexTraceEnabled() || raw == null) {
            return;
        }
        int fn = Fm9SysexProtocol.functionByte(raw);
        int sub = Fm9SysexProtocol.subFunctionByte(raw);
        String summary;
        if (raw.length > 64) {
            byte[] head = java.util.Arrays.copyOf(raw, 24);
            summary = String.format(Locale.ROOT, "%s fn=0x%02X sub=0x%02X len=%d head=%s ...",
                    direction, fn & 0xFF, sub & 0xFF, raw.length, Fm9SysexProtocol.hex(head));
        } else {
            summary = String.format(Locale.ROOT, "%s fn=0x%02X sub=0x%02X len=%d hex=%s",
                    direction, fn & 0xFF, sub & 0xFF, raw.length, Fm9SysexProtocol.hex(raw));
        }
        LOG.info("[SYSEX] {}", summary);
        appendFile("TRACE", "SYSEX", summary);
    }

    private static void appendFile(String level, String component, String message) {
        if (!FILE_LOGGING_ENABLED || LOG_FILE == null) {
            return;
        }
        String line = TS.format(LocalDateTime.now()) + " " + level + " [" + component + "] " + message + "\n";
        synchronized (FILE_LOCK) {
            try {
                Path parent = LOG_FILE.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                if (Files.exists(LOG_FILE) && Files.size(LOG_FILE) >= MAX_BYTES) {
                    Path rotated = LOG_FILE.resolveSibling("fm9-session.log.1");
                    Files.deleteIfExists(rotated);
                    Files.move(LOG_FILE, rotated);
                }
                Files.writeString(LOG_FILE, line, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException | SecurityException ignored) {
                // Best-effort diagnostics must never disrupt MIDI or UI threads.
            }
        }
    }

    private static Path resolveLogPath() {
        String custom = System.getProperty("fm9.log.file", "").strip();
        if (!custom.isEmpty()) {
            return Path.of(custom);
        }
        String home = System.getProperty("user.home", "").strip();
        return home.isEmpty() ? null : Path.of(home, ".practice-studio", "fm9-session.log");
    }
}
