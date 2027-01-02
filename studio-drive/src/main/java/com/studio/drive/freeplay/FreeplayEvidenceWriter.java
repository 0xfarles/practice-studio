package com.studio.drive.freeplay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.studio.drive.DriveEngine;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.Step;

/**
 * Publishes redacted, {@code screenshotPolicy: omitted} evidence directories for bounded freeplay
 * sessions (both model-free CLI runs and MCP {@code --freeplay} terminations).
 */
public final class FreeplayEvidenceWriter {

    private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final ObjectMapper COMPACT = new ObjectMapper();

    private FreeplayEvidenceWriter() {
    }

    public static Path write(
            Path dir,
            String runId,
            DriveEngine engine,
            String verdict,
            Long seed,
            String failureCode,
            String failureMessage,
            List<Step> recordedSteps,
            Path candidatePath,
            String gitCommit) throws IOException {
        Path destination = dir.toAbsolutePath().normalize();
        Path parent = Files.createDirectories(destination.getParent());
        Path lock = parent.resolve("." + destination.getFileName() + ".publishing");
        Files.createFile(lock);
        try {
            rejectExisting(destination);
            Path staging = Files.createTempDirectory(parent, ".drive-freeplay-stage-");
            try {
                stage(staging, runId, engine, verdict, seed, failureCode, failureMessage,
                        recordedSteps, candidatePath, gitCommit);
                rejectExisting(destination);
                Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                if (Files.exists(staging)) {
                    try (var paths = Files.walk(staging)) {
                        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                            Files.deleteIfExists(path);
                        }
                    }
                }
            }
        } finally {
            Files.deleteIfExists(lock);
        }
        return destination.resolve("manifest.json");
    }

    private static void stage(
            Path dir,
            String runId,
            DriveEngine engine,
            String verdict,
            Long seed,
            String failureCode,
            String failureMessage,
            List<Step> recordedSteps,
            Path candidatePath,
            String gitCommit) throws IOException {
        Redactor redactor = engine.redactor();
        List<Map<String, Object>> artifacts = new ArrayList<>();

        StringBuilder lines = new StringBuilder();
        for (Map<String, Object> event : engine.journal()) {
            lines.append(COMPACT.writeValueAsString(redactor.redact(event))).append('\n');
        }
        writeText(dir, "steps.jsonl", lines.toString(), "application/jsonl; drive-steps", artifacts);

        Map<String, Object> status = engine.status();
        Object coverageObj = status.get("coverage");
        if (coverageObj instanceof Map<?, ?>) {
            writeText(dir, "coverage.json", PRETTY.writeValueAsString(redactor.redact((Map<String, ?>) coverageObj)),
                    "application/json; drive-coverage", artifacts);
        }

        if (!Boolean.TRUE.equals(status.get("degraded"))) {
            try {
                writeText(dir, "state-after.json",
                        PRETTY.writeValueAsString(redactor.redact(engine.observe())),
                        "application/json; drive-state", artifacts);
            } catch (RuntimeException ignored) {
                // Skip state snapshot if engine is shutting down or degraded.
            }
        }

        if (recordedSteps != null && !recordedSteps.isEmpty()) {
            List<Map<String, Object>> commands = recordedSteps.stream().map(Step::command).toList();
            boolean allReplayable = commands.stream().allMatch(c -> redactor.redact(c).equals(c));
            if (allReplayable) {
                writeText(dir, "commands.json", PRETTY.writeValueAsString(commands),
                        "application/json; drive-sequence", artifacts);
            }
        }

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("drive", Scenario.VERSION);
        manifest.put("kind", "freeplay");
        manifest.put("runId", runId);
        manifest.put("instanceId", engine.instanceId());
        manifest.put("mode", status.get("mode"));
        manifest.put("surface", status.get("surface"));
        manifest.put("clock", status.get("clock"));
        manifest.put("audio", "simulated");
        manifest.put("hardware", "none");
        manifest.put("screenshotPolicy", "omitted");
        manifest.put("verdict", verdict);
        if (seed != null) {
            manifest.put("seed", seed);
        }
        if (status.containsKey("freeplay")) {
            manifest.put("freeplay", status.get("freeplay"));
        }
        if (coverageObj instanceof Map<?, ?> cov) {
            Map<String, Object> summary = new LinkedHashMap<>();
            for (String key : List.of("interactiveControls", "touchedControls", "touchedRatio",
                    "totalUiDispatches", "treeUnavailable")) {
                if (cov.containsKey(key)) {
                    summary.put(key, cov.get(key));
                }
            }
            manifest.put("coverage", summary);
        }
        if (failureCode != null) {
            Map<String, Object> failure = new LinkedHashMap<>();
            failure.put("code", failureCode);
            if (failureMessage != null) {
                failure.put("message", failureMessage);
            }
            manifest.put("failure", failure);
        }
        if (candidatePath != null) {
            manifest.put("candidate", redactor.redact(candidatePath.toString()));
        }
        Map<String, Object> build = new LinkedHashMap<>();
        build.put("gitCommit", gitCommit == null || gitCommit.isBlank() ? "unknown" : gitCommit);
        build.put("java", System.getProperty("java.version", "unknown"));
        manifest.put("build", build);
        if (!engine.appDisplayName().isBlank()) {
            manifest.put("app", Map.of("displayName", engine.appDisplayName()));
        }
        manifest.put("artifacts", artifacts);
        Files.writeString(dir.resolve("manifest.json"),
                PRETTY.writeValueAsString(redactor.redact(manifest)), StandardCharsets.UTF_8);
    }

    private static void writeText(Path dir, String name, String content, String kind,
                                  List<Map<String, Object>> artifacts) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("id", name.replaceAll("\\.[a-z]+$", ""));
        a.put("kind", kind);
        a.put("path", dir.relativize(file).toString());
        a.put("bytes", Files.size(file));
        a.put("sha256", EvidenceWriter.sha256(file));
        artifacts.add(a);
    }

    private static void rejectExisting(Path destination) throws IOException {
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.FileAlreadyExistsException(destination.toString());
        }
    }
}
