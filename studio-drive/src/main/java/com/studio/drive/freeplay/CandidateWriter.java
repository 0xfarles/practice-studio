package com.studio.drive.freeplay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;

/**
 * Serializes a reproduced {@link SequenceShrinker.ShrinkResult} as a valid v1 Drive scenario
 * strictly under {@code <driveHome>/candidates/}.
 *
 * <p>Nothing in Drive writes to {@code drive/scenarios/}; shrunk candidates are quarantined under
 * {@code .drive/candidates/} for human review and explicit assertion authoring.
 */
public final class CandidateWriter {

    private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private CandidateWriter() {
    }

    /**
     * Writes {@code result} to {@code <driveHome>/candidates/<candidateName>.json}, validating
     * the emitted JSON through {@link ScenarioParser#parse(String, String)} before atomic publish.
     */
    public static Path write(Path driveHome, String candidateName, SequenceShrinker.ShrinkResult result,
                             Redactor redactor) throws IOException {
        Objects.requireNonNull(driveHome, "driveHome");
        Objects.requireNonNull(result, "result");
        Redactor effectiveRedactor = redactor == null ? new Redactor() : redactor;

        if (!result.reproduced() || result.minimalSteps().isEmpty()) {
            throw new DriveException(DriveError.INVALID_VALUE,
                    "Refusing to write candidate for an unreproduced or empty shrink result");
        }
        if (!ScenarioParser.isValidName(candidateName)) {
            throw new DriveException(DriveError.INVALID_VALUE,
                    "Invalid candidate name '" + candidateName + "'");
        }

        Path homeAbs = driveHome.toAbsolutePath().normalize();
        rejectScenariosDirectory(homeAbs);
        if (Files.exists(homeAbs, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(homeAbs)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Drive home may not be a symlink");
        }
        Path candidatesDir = homeAbs.resolve("candidates");
        rejectScenariosDirectory(candidatesDir);
        if (Files.exists(candidatesDir, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(candidatesDir)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Candidates directory may not be a symlink");
        }
        Files.createDirectories(candidatesDir);
        Path realCandidatesDir = candidatesDir.toRealPath();
        rejectScenariosDirectory(realCandidatesDir);

        Path target = realCandidatesDir.resolve(candidateName + ".json");
        if (!target.normalize().startsWith(realCandidatesDir) || target.normalize().equals(realCandidatesDir)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Candidate path escapes candidates directory");
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.FileAlreadyExistsException(target.toString());
        }

        Map<String, Object> doc = buildScenarioDocument(candidateName, result, effectiveRedactor);
        String json = PRETTY.writeValueAsString(doc) + "\n";

        // Guarantee every written candidate is a valid v1 scenario before touching disk.
        ScenarioParser.parse(json, candidateName + ".json");

        Path tmp = Files.createTempFile(realCandidatesDir, ".candidate-", ".tmp");
        try {
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
        return target;
    }

    static Map<String, Object> buildScenarioDocument(String candidateName, SequenceShrinker.ShrinkResult result,
                                                     Redactor redactor) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("drive", Scenario.VERSION);
        doc.put("name", candidateName);
        String failureDesc = result.failureCode() == null ? "invariant_violation" : result.failureCode();
        String msg = result.failureMessage() == null ? "" : " (" + redactor.redact(result.failureMessage()) + ")";
        doc.put("description", "Unreviewed freeplay candidate shrunk from " + result.originalLength()
                + " to " + result.shrunkLength() + " steps reproducing " + failureDesc + msg
                + ". Review before promoting to drive/scenarios/.");

        Map<String, Object> requires = new LinkedHashMap<>();
        requires.put("mode", "sim");
        requires.put("clock", "wall".equals(result.clockMode()) ? "wall" : "drive");
        doc.put("requires", requires);

        if (result.fixtureName() != null && !result.fixtureName().isBlank()) {
            Map<String, Object> setupStep = new LinkedHashMap<>();
            setupStep.put("op", "setup.fixture");
            setupStep.put("name", result.fixtureName());
            doc.put("setup", List.of(setupStep));
        }

        List<Map<String, Object>> steps = new ArrayList<>(result.minimalSteps().size());
        int idx = 1;
        for (Step raw : result.minimalSteps()) {
            Map<String, Object> cmd = new LinkedHashMap<>(raw.command());
            if (!redactor.redact(cmd).equals(cmd)) {
                throw new DriveException(DriveError.NOT_PERMITTED,
                        "Refusing to publish candidate containing redacted/sensitive command text");
            }
            Map<String, Object> ordered = new LinkedHashMap<>();
            ordered.put("id", "step-" + idx++);
            ordered.put("op", raw.op());
            for (Map.Entry<String, Object> entry : raw.args().entrySet()) {
                ordered.put(entry.getKey(), entry.getValue());
            }
            if (raw.expect() != null) {
                ordered.put("expect", raw.expect());
            }
            steps.add(ordered);
        }
        doc.put("steps", steps);
        doc.put("finally", List.of(Map.of("op", "ui.releaseOwnedHolds")));
        return doc;
    }

    private static void rejectScenariosDirectory(Path path) {
        String normalized = path.toAbsolutePath().normalize().toString().replace('\\', '/');
        if (normalized.endsWith("/drive/scenarios") || normalized.contains("/drive/scenarios/")) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Candidates may never be written inside drive/scenarios/");
        }
    }
}
