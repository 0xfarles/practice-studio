package com.studio.drive.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.studio.drive.audio.Capture;
import com.studio.drive.audio.WavFloatWriter;
import com.studio.drive.scenario.RunReport;

/**
 * Writes one run's evidence directory.
 *
 * <pre>
 * manifest.json        verdict, parameters, clock, per-capture levels and hashes, artifact list
 * steps.jsonl          one line per step and cleanup action
 * tree-before.json     tagged controls before the run, and -after
 * state-before.json    adapter state before the run, and -after
 * *-at-failure.json    the same, captured at the moment of failure
 * Pixels are excluded. Custom Swing painters can draw secrets outside any tagged control.
 * audio/*.wav          48 kHz float32 captures, only on failure or when asked to keep audio
 * </pre>
 *
 * <p>Every artifact is listed in the manifest with the SHA-256 of its file. All text passes
 * through the {@link Redactor}.
 */
public final class EvidenceWriter {

    /** @param gitCommit build identity supplied by the launcher, or null if unknown */
    public record Options(boolean keepAudio, String gitCommit, String appDisplayName) {
    }

    private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final ObjectMapper COMPACT = new ObjectMapper();

    private EvidenceWriter() {
    }

    /** Writes the evidence for {@code report} into {@code dir}, creating it, and returns the manifest path. */
    public static Path write(Path dir, RunReport report, Redactor redactor, Options options) throws IOException {
        Path destination = dir.toAbsolutePath().normalize();
        Path parent = Files.createDirectories(destination.getParent());
        Path lock = parent.resolve("." + destination.getFileName() + ".publishing");
        Files.createFile(lock);
        try {
            rejectExisting(destination);
            Path staging = Files.createTempDirectory(parent, ".drive-stage-");
            try {
                stage(staging, report, redactor, options);
                rejectExisting(destination);
                Files.move(staging, destination, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } finally {
                if (Files.exists(staging)) {
                    try (var paths = Files.walk(staging)) {
                        for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                            Files.deleteIfExists(path);
                        }
                    }
                }
            }
        } finally {
            Files.deleteIfExists(lock);
        }
        return dir.resolve("manifest.json");
    }

    private static void rejectExisting(Path destination) throws IOException {
        if (Files.exists(destination, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.FileAlreadyExistsException(destination.toString());
        }
    }

    private static void stage(Path dir, RunReport report, Redactor redactor, Options options) throws IOException {
        List<Map<String, Object>> artifacts = new ArrayList<>();

        StringBuilder lines = new StringBuilder();
        var events = new ArrayList<>(report.steps());
        for (Map<String, Object> step : report.cleanup()) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("phase", "cleanup");
            line.putAll(step);
            events.add(line);
        }
        events.sort(java.util.Comparator.comparingLong(e -> (long) e.getOrDefault("startNanos", Long.MAX_VALUE)));
        for (var event : events) {
            lines.append(COMPACT.writeValueAsString(redactor.redact(event))).append('\n');
        }
        writeText(dir, "steps.jsonl", lines.toString(), "application/jsonl; drive-steps", artifacts);

        writeSnapshot(dir, "before", report.before(), redactor, artifacts);
        writeSnapshot(dir, "after", report.after(), redactor, artifacts);
        writeSnapshot(dir, "at-failure", report.atFailure(), redactor, artifacts);

        if ("sequence".equals(report.name()) && !report.steps().isEmpty()
                && report.steps().stream().allMatch(s -> s.containsKey("command") && redactor.redact(s).equals(s))) {
            var commands = report.steps().stream().map(s -> s.get("command")).toList();
            writeText(dir, "commands.json", PRETTY.writeValueAsString(commands), "application/json; drive-sequence", artifacts);
        }

        if (options.keepAudio() || !report.passed()) {
            for (Capture capture : report.captures().values()) {
                writeAudio(dir, capture, artifacts);
            }
        }

        Map<String, Object> manifest = new LinkedHashMap<>(report.toManifest());
        Map<String, Object> build = new LinkedHashMap<>();
        build.put("gitCommit", options.gitCommit() == null || options.gitCommit().isBlank()
                ? "unknown" : options.gitCommit());
        build.put("java", System.getProperty("java.version", "unknown"));
        manifest.put("build", build);
        if (options.appDisplayName() != null && !options.appDisplayName().isBlank()) {
            // Informational only. Nothing matches on the application's display name.
            manifest.put("app", Map.of("displayName", options.appDisplayName()));
        }
        manifest.put("artifacts", artifacts);
        Path manifestFile = dir.resolve("manifest.json");
        Files.writeString(manifestFile, PRETTY.writeValueAsString(redactor.redact(manifest)), StandardCharsets.UTF_8);

    }

    private static void writeSnapshot(Path dir, String when, Map<String, Object> snapshot, Redactor redactor,
                                      List<Map<String, Object>> artifacts) throws IOException {
        if (snapshot == null) {
            return;
        }
        Map<String, Object> redacted = redactor.redact(snapshot);
        if (redacted.containsKey("tree")) {
            writeText(dir, "tree-" + when + ".json", PRETTY.writeValueAsString(redacted.get("tree")),
                    "application/json; drive-tree", artifacts);
        }
        if (redacted.containsKey("state")) {
            writeText(dir, "state-" + when + ".json", PRETTY.writeValueAsString(redacted.get("state")),
                    "application/json; drive-state", artifacts);
        }
        if (redacted.containsKey("unavailable")) {
            writeText(dir, "snapshot-" + when + "-unavailable.txt", String.valueOf(redacted.get("unavailable")),
                    "text/plain", artifacts);
        }
    }

    /** Writes left/right tap pairs as stereo files and any other tap as mono. */
    private static void writeAudio(Path dir, Capture capture, List<Map<String, Object>> artifacts)
            throws IOException {
        Map<String, Map<String, float[]>> groups = new TreeMap<>();
        for (Map.Entry<String, float[]> e : capture.taps().entrySet()) {
            String tap = e.getKey();
            int dot = tap.lastIndexOf('.');
            String group = dot > 0 ? tap.substring(0, dot) : tap;
            String channel = dot > 0 ? tap.substring(dot + 1) : "mono";
            groups.computeIfAbsent(group, k -> new LinkedHashMap<>()).put(channel, e.getValue());
        }
        for (Map.Entry<String, Map<String, float[]>> g : groups.entrySet()) {
            Map<String, float[]> channels = g.getValue();
            if (!com.studio.drive.scenario.ScenarioParser.isValidName(capture.name())) {
                throw new IOException("Invalid capture name");
            }
            String fileName = capture.name() + "." + g.getKey() + ".wav";
            Path file = dir.resolve("audio").resolve(fileName);
            rejectExisting(file);
            String layout;
            if (channels.size() == 2 && channels.containsKey("left") && channels.containsKey("right")) {
                WavFloatWriter.write(file, capture.sampleRate(), channels.get("left"), channels.get("right"));
                layout = "stereo";
            } else {
                WavFloatWriter.write(file, capture.sampleRate(), channels.values().toArray(new float[0][]));
                layout = channels.size() + " channel";
            }
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("capture", capture.name());
            extra.put("captureId", capture.id());
            extra.put("operationId", capture.operationId());
            extra.put("step", capture.step());
            extra.put("fixtureGeneration", capture.generation());
            extra.put("tap", g.getKey());
            extra.put("frames", capture.frames());
            extra.put("startFrame", capture.startFrame());
            artifacts.add(artifact("capture." + capture.name() + "." + g.getKey(),
                    "audio/wav; float32; " + capture.sampleRate() + " Hz; " + layout, dir, file, extra));
        }
    }

    private static void writeText(Path dir, String name, String content, String kind,
                                  List<Map<String, Object>> artifacts) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        artifacts.add(artifact(name.replaceAll("\\.[a-z]+$", ""), kind, dir, file, null));
    }

    private static Map<String, Object> artifact(String id, String kind, Path dir, Path file,
                                                Map<String, Object> extra) throws IOException {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("id", id);
        a.put("kind", kind);
        a.put("path", dir.relativize(file).toString());
        a.put("bytes", Files.size(file));
        a.put("sha256", sha256(file));
        if (extra != null) {
            a.putAll(extra);
        }
        return a;
    }

    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
