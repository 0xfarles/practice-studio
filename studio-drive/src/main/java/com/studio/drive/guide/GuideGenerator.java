package com.studio.drive.guide;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.imageio.ImageIO;

import com.studio.drive.DriveEngine;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.Step;

/**
 * Generates a verified Markdown user guide directly from a passing Drive scenario run.
 *
 * <p>Every UI control label, state value, and measured audio proof figure is read from the live
 * passing run. Fails loudly if the run fails or if any control or step referenced by the
 * {@link GuideSpec} is missing or renamed.
 *
 * <p>When {@code withImages} is {@code true}, captures cropped component-scoped PNGs strictly to
 * {@code <outputDir>/assets/<guideId>/} — never into {@code .drive/runs/} evidence directories
 * (which remain {@code screenshotPolicy: omitted}).
 */
public final class GuideGenerator {

    /** Metadata for one opt-in sim-only component capture written beside the guide. */
    public record GeneratedImage(
            String fileName,
            Path path,
            String afterStep,
            String scope,
            String caption,
            int width,
            int height,
            String sha256
    ) {
    }

    /** Output of a successful guide generation run. */
    public record GeneratedGuide(
            String guideId,
            String title,
            String runId,
            Path markdownPath,
            List<GeneratedImage> images,
            RunReport report
    ) {
        public GeneratedGuide {
            images = images == null ? List.of() : List.copyOf(images);
        }
    }

    private GuideGenerator() {
    }

    public static GeneratedGuide generate(
            DriveEngine engine,
            GuideSpec spec,
            Scenario scenario,
            Path outputMarkdownPath,
            boolean withImages,
            String gitCommit,
            String regenerateCommand) throws IOException {
        Objects.requireNonNull(engine, "engine");
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(outputMarkdownPath, "outputMarkdownPath");

        validateSpecAgainstScenario(spec, scenario);

        Set<String> observeSteps = new LinkedHashSet<>();
        Map<String, List<GuideSpec.CaptureSpec>> capturesByStep = new LinkedHashMap<>();
        for (GuideSpec.Section section : spec.sections()) {
            observeSteps.addAll(section.stepIds());
            if (section.capture() != null) {
                observeSteps.add(section.capture().afterStep());
                capturesByStep.computeIfAbsent(section.capture().afterStep(), k -> new ArrayList<>())
                        .add(section.capture());
            }
        }

        Map<String, List<Map<String, Object>>> treesByStep = new LinkedHashMap<>();
        Map<String, Map<String, Object>> statesByStep = new LinkedHashMap<>();
        Map<String, BufferedImage> rawImages = new LinkedHashMap<>();

        DriveEngine.StepObserver observer = (Step step, Map<String, Object> entry, DriveEngine.StepContext ctx) -> {
            String stepId = step.id();
            if (stepId == null) {
                return;
            }
            if (observeSteps.contains(stepId)) {
                treesByStep.put(stepId, ctx.tree(null));
                statesByStep.put(stepId, ctx.state());
            }
            if (withImages && capturesByStep.containsKey(stepId)) {
                for (GuideSpec.CaptureSpec cap : capturesByStep.get(stepId)) {
                    BufferedImage image = ctx.paintScope(cap.scope(), cap.paddingPx());
                    rawImages.put(cap.file(), image);
                }
            }
        };

        RunReport report = engine.run(scenario, spec.params(), observer);
        if (!report.passed()) {
            throw new DriveException(DriveError.ASSERTION_FAILED,
                    "Refusing to generate guide '" + spec.id() + "': scenario '" + scenario.name()
                            + "' ended with '" + report.result() + "'"
                            + (report.failedStep() != null ? " at step '" + report.failedStep() + "'" : ""),
                    Map.of("result", String.valueOf(report.result()),
                            "failedStep", String.valueOf(report.failedStep())));
        }

        // Verify no referenced step or control ID drifted.
        for (GuideSpec.Section section : spec.sections()) {
            for (String stepId : section.stepIds()) {
                if (report.step(stepId) == null) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "Guide '" + spec.id() + "' step '" + stepId + "' did not execute during run");
                }
            }
            String anchorStep = section.stepIds().getLast();
            List<Map<String, Object>> tree = treesByStep.getOrDefault(anchorStep, List.of());
            Map<String, Map<String, Object>> byId = indexTree(tree);
            for (String controlId : section.controls()) {
                if (!byId.containsKey(controlId)) {
                    throw new DriveException(DriveError.UNKNOWN_TARGET,
                            "Guide '" + spec.id() + "' references missing or renamed control '" + controlId
                                    + "' at step '" + anchorStep + "'",
                            Map.of("target", controlId, "step", anchorStep));
                }
            }
            Map<String, Object> state = statesByStep.getOrDefault(anchorStep, Map.of());
            for (String statePath : section.observePaths()) {
                if (!state.containsKey(statePath)) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "Guide '" + spec.id() + "' references unobserved state path '" + statePath
                                    + "' at step '" + anchorStep + "'");
                }
            }
        }

        Path mdTarget = outputMarkdownPath.toAbsolutePath().normalize();
        Path mdParent = mdTarget.getParent();
        if (mdParent == null) {
            throw new IllegalArgumentException("Output markdown path must have a parent directory");
        }
        rejectDriveRunsDirectory(mdTarget);
        Files.createDirectories(mdParent);

        List<GeneratedImage> writtenImages = new ArrayList<>();
        Map<String, GeneratedImage> imagesByFile = new LinkedHashMap<>();
        if (withImages && !rawImages.isEmpty()) {
            Path assetsDir = mdParent.resolve("assets").resolve(spec.id());
            rejectDriveRunsDirectory(assetsDir);
            Files.createDirectories(assetsDir);
            for (GuideSpec.Section section : spec.sections()) {
                GuideSpec.CaptureSpec cap = section.capture();
                if (cap == null) {
                    continue;
                }
                BufferedImage img = rawImages.get(cap.file());
                if (img == null) {
                    throw new DriveException(DriveError.INTERNAL_ERROR,
                            "Expected component capture '" + cap.file() + "' after step '" + cap.afterStep()
                                    + "' was not produced");
                }
                Path pngPath = assetsDir.resolve(cap.file());
                writePngAtomically(pngPath, img);
                String sha = EvidenceWriter.sha256(pngPath);
                GeneratedImage meta = new GeneratedImage(
                        cap.file(), pngPath, cap.afterStep(), cap.scope(), cap.caption(),
                        img.getWidth(), img.getHeight(), sha);
                writtenImages.add(meta);
                imagesByFile.put(cap.file(), meta);
            }
        }

        String markdown = renderMarkdown(spec, scenario, report, treesByStep, statesByStep,
                imagesByFile, engine.redactor(), gitCommit, regenerateCommand);
        writeTextAtomically(mdTarget, markdown);
        return new GeneratedGuide(spec.id(), spec.title(), report.runId(), mdTarget, writtenImages, report);
    }

    private static void validateSpecAgainstScenario(GuideSpec spec, Scenario scenario) {
        Set<String> declaredSteps = new LinkedHashSet<>();
        for (Step step : scenario.steps()) {
            if (step.id() != null) {
                declaredSteps.add(step.id());
            }
        }
        Set<String> captureFiles = new LinkedHashSet<>();
        for (GuideSpec.Section section : spec.sections()) {
            for (String stepId : section.stepIds()) {
                if (!declaredSteps.contains(stepId)) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "Guide '" + spec.id() + "' references unknown scenario step '" + stepId + "'");
                }
            }
            for (String checkId : section.audioChecks()) {
                if (!declaredSteps.contains(checkId)) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "Guide '" + spec.id() + "' references unknown audio assertion step '" + checkId + "'");
                }
            }
            if (section.capture() != null) {
                if (!declaredSteps.contains(section.capture().afterStep())) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "Guide '" + spec.id() + "' capture references unknown step '"
                                    + section.capture().afterStep() + "'");
                }
                if (!captureFiles.add(section.capture().file())) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "Guide '" + spec.id() + "' declares duplicate capture filename '"
                                    + section.capture().file() + "'");
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static String renderMarkdown(
            GuideSpec spec,
            Scenario scenario,
            RunReport report,
            Map<String, List<Map<String, Object>>> treesByStep,
            Map<String, Map<String, Object>> statesByStep,
            Map<String, GeneratedImage> imagesByFile,
            Redactor redactor,
            String gitCommit,
            String regenerateCommand) {
        Map<String, Object> manifest = report.toManifest();
        Map<String, Object> clock = (Map<String, Object>) manifest.get("clock");
        Map<String, String> fixtures = (Map<String, String>) manifest.get("fixtures");

        StringBuilder md = new StringBuilder();
        md.append("# ").append(spec.title()).append("\n\n");
        md.append(spec.summary()).append("\n\n");

        md.append("> **Verification scope:** Generated automatically from a passing **simulated** run (`")
                .append(report.runId()).append("`, mode=`").append(manifest.get("mode"))
                .append("`, surface=`").append(manifest.get("surface"))
                .append("`, clock=`").append(clock.get("mode"))
                .append("`, audio=`simulated`, hardware=`none`). ")
                .append("This run verifies UI controls, routing state, and mixer DSP behavior; ")
                .append("it does **not** prove musical model response, live audio/MIDI hardware, or human listening outcomes.\n\n");

        if (!spec.prerequisites().isEmpty() || !spec.routingDiagram().isEmpty()) {
            md.append("## Prerequisites & Routing Assumptions\n\n");
            for (String prereq : spec.prerequisites()) {
                md.append("- ").append(prereq).append("\n");
            }
            if (!spec.routingDiagram().isEmpty()) {
                md.append("\n```mermaid\n");
                for (String line : spec.routingDiagram()) {
                    md.append(line).append("\n");
                }
                md.append("```\n");
            }
            md.append("\n");
        }

        md.append("## Step-by-Step Checklist\n\n");
        List<String> audioCheckOrder = new ArrayList<>();
        int num = 1;
        for (GuideSpec.Section section : spec.sections()) {
            md.append("### ").append(num++).append(". ").append(section.heading()).append("\n\n");
            md.append(section.instruction()).append("\n\n");

            String anchorStep = section.stepIds().getLast();
            Map<String, Map<String, Object>> controlsMap = indexTree(treesByStep.getOrDefault(anchorStep, List.of()));
            if (!section.controls().isEmpty()) {
                md.append("| Control ID | Role | Observed Label / Value | Range / Options |\n");
                md.append("| --- | --- | --- | --- |\n");
                for (String controlId : section.controls()) {
                    Map<String, Object> node = controlsMap.get(controlId);
                    md.append("| `").append(controlId).append("` | `").append(node.get("role"))
                            .append("` | ").append(escapeMd(formatLabelAndValue(node, redactor)))
                            .append(" | ").append(escapeMd(formatRangeOrChoices(node)))
                            .append(" |\n");
                }
                md.append("\n");
            }

            if (!section.observePaths().isEmpty()) {
                Map<String, Object> state = statesByStep.getOrDefault(anchorStep, Map.of());
                md.append("**Observed state after `").append(anchorStep).append("`:**\n\n");
                for (String path : section.observePaths()) {
                    md.append("- `").append(path).append("` = `")
                            .append(redactor.redact(String.valueOf(state.get(path)))).append("`\n");
                }
                md.append("\n");
            }

            if (section.capture() != null) {
                GeneratedImage img = imagesByFile.get(section.capture().file());
                if (img != null) {
                    String relPath = "assets/" + spec.id() + "/" + img.fileName();
                    md.append("![").append(escapeMd(img.caption())).append("](").append(relPath).append(")\n\n");
                    md.append("*Simulated component capture (`").append(img.scope())
                            .append("`, after step `").append(img.afterStep())
                            .append("`, ").append(img.width()).append("x").append(img.height())
                            .append(", run `").append(report.runId())
                            .append("`, sha256 `").append(img.sha256().substring(0, 12)).append("`).*\n\n");
                }
            }

            for (String checkId : section.audioChecks()) {
                if (!audioCheckOrder.contains(checkId)) {
                    audioCheckOrder.add(checkId);
                }
            }
        }

        if (!audioCheckOrder.isEmpty()) {
            md.append("## Measured Audio Proof\n\n");
            md.append("| Step | Assertion | Target / Taps | Measured Result | Verdict |\n");
            md.append("| --- | --- | --- | --- | --- |\n");
            for (String checkId : audioCheckOrder) {
                Map<String, Object> entry = report.step(checkId);
                if (entry == null) {
                    continue;
                }
                String op = String.valueOf(entry.get("op"));
                Map<String, Object> detail = entry.get("detail") instanceof Map<?, ?> m
                        ? (Map<String, Object>) m : Map.of();
                md.append("| `").append(checkId).append("` | `").append(op).append("` | ")
                        .append(escapeMd(formatCheckTarget(op, detail)))
                        .append(" | ").append(escapeMd(formatCheckMeasurement(op, detail)))
                        .append(" | ").append(Boolean.TRUE.equals(entry.get("ok")) ? "PASS" : "FAIL")
                        .append(" |\n");
            }
            md.append("\n");
        }

        if (!spec.shortcuts().isEmpty() || !spec.recovery().isEmpty()) {
            md.append("## Shortcuts & Recovery\n\n");
            if (!spec.shortcuts().isEmpty()) {
                md.append("**Shortcuts:**\n\n");
                for (String item : spec.shortcuts()) {
                    md.append("- ").append(item).append("\n");
                }
                md.append("\n");
            }
            if (!spec.recovery().isEmpty()) {
                md.append("**Recovery:**\n\n");
                for (String item : spec.recovery()) {
                    md.append("- ").append(item).append("\n");
                }
                md.append("\n");
            }
        }

        md.append("## Provenance & Regeneration\n\n");
        md.append("| Field | Value |\n");
        md.append("| --- | --- |\n");
        md.append("| Run ID | `").append(report.runId()).append("` |\n");
        md.append("| Scenario | `").append(scenario.name()).append("` (`")
                .append(spec.scenario()).append("`) |\n");
        if (scenario.sha256() != null) {
            md.append("| Scenario SHA-256 | `").append(scenario.sha256()).append("` |\n");
        }
        if (fixtures != null && !fixtures.isEmpty()) {
            StringBuilder fx = new StringBuilder();
            fixtures.forEach((k, v) -> {
                if (!fx.isEmpty()) fx.append(", ");
                fx.append("`").append(k).append("` (`").append(v.substring(0, Math.min(12, v.length()))).append("`)");
            });
            md.append("| Fixtures | ").append(fx).append(" |\n");
        }
        md.append("| Surface / Clock | `").append(manifest.get("surface")).append("` / `")
                .append(clock.get("mode")).append("`");
        if (clock.get("sampleRate") != null) {
            md.append(" (").append(clock.get("sampleRate")).append(" Hz, endFrame=")
                    .append(clock.get("endFrame")).append(")");
        }
        md.append(" |\n");
        md.append("| Run Evidence Policy | `screenshotPolicy: omitted` (zero PNGs in `.drive/runs/`) |\n");
        md.append("| Guide Images | ")
                .append(imagesByFile.isEmpty()
                        ? "none (text-only)"
                        : imagesByFile.size() + " opt-in component-scoped sim PNG(s) under `assets/" + spec.id() + "/`")
                .append(" |\n");
        md.append("| Build Commit | `").append(gitCommit == null || gitCommit.isBlank() ? "unknown" : gitCommit)
                .append("` |\n");
        if (regenerateCommand != null && !regenerateCommand.isBlank()) {
            md.append("\nRegenerate this guide from a fresh isolated simulation run:\n\n```sh\n")
                    .append(regenerateCommand).append("\n```\n");
        }
        return md.toString();
    }

    private static Map<String, Map<String, Object>> indexTree(List<Map<String, Object>> tree) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> node : tree) {
            if (node.get("id") instanceof String id) {
                out.put(id, node);
            }
        }
        return out;
    }

    private static String formatLabelAndValue(Map<String, Object> node, Redactor redactor) {
        List<String> parts = new ArrayList<>();
        if (node.get("text") instanceof String text && !text.isBlank()) {
            parts.add("\"" + redactor.redact(text) + "\"");
        }
        if (node.get("value") != null) {
            String unit = node.get("unit") instanceof String u && !u.isBlank() ? " " + u : "";
            parts.add("`" + node.get("value") + unit + "`");
        }
        if (parts.isEmpty()) {
            return Boolean.TRUE.equals(node.get("enabled")) ? "enabled" : "disabled";
        }
        return String.join(" · ", parts);
    }

    private static String formatRangeOrChoices(Map<String, Object> node) {
        if (node.get("choices") instanceof List<?> choices && !choices.isEmpty()) {
            return String.join(", ", choices.stream().map(c -> "`" + c + "`").toList());
        }
        if (node.get("min") != null && node.get("max") != null) {
            String unit = node.get("unit") instanceof String u && !u.isBlank() ? " " + u : "";
            String step = node.get("step") != null ? " (step " + node.get("step") + unit + ")" : "";
            return node.get("min") + " to " + node.get("max") + unit + step;
        }
        return "—";
    }

    @SuppressWarnings("unchecked")
    private static String formatCheckTarget(String op, Map<String, Object> detail) {
        return switch (op) {
            case "assert.changeDb", "assert.gainRamp" -> "`" + detail.get("tap") + "`";
            case "assert.unchanged" -> detail.get("taps") instanceof Map<?, ?> m
                    ? String.join(", ", m.keySet().stream().map(k -> "`" + k + "`").toList())
                    : "—";
            case "assert.nonSilent" -> detail.get("rmsDb") instanceof Map<?, ?> m
                    ? String.join(", ", m.keySet().stream().map(k -> "`" + k + "`").toList())
                    : "—";
            default -> "—";
        };
    }

    @SuppressWarnings("unchecked")
    private static String formatCheckMeasurement(String op, Map<String, Object> detail) {
        return switch (op) {
            case "assert.changeDb" -> String.format(Locale.ROOT, "measured %.4f dB (expected %s ± %s dB)",
                    asDouble(detail.get("measuredDb")), detail.get("expectDb"), detail.get("toleranceDb"));
            case "assert.gainRamp" -> String.format(Locale.ROOT, "%s → %s dB over %s frames (maxAbsErr %.2e)",
                    detail.get("startDb"), detail.get("endDb"), detail.get("rampFrames"),
                    asDouble(detail.get("maxAbsoluteError")));
            case "assert.unchanged" -> {
                if (detail.get("taps") instanceof Map<?, ?> taps) {
                    boolean allBitExact = taps.values().stream()
                            .allMatch(v -> v instanceof Map<?, ?> tm && Boolean.TRUE.equals(tm.get("bitExact")));
                    yield allBitExact ? "all taps bitExact (0.0 dB delta)" : "residual within bound";
                }
                yield "unchanged";
            }
            case "assert.nonSilent" -> {
                if (detail.get("rmsDb") instanceof Map<?, ?> rms) {
                    List<String> items = new ArrayList<>();
                    rms.forEach((k, v) -> items.add(k + "=" + v + " dB"));
                    yield String.join(", ", items);
                }
                yield "audible";
            }
            default -> String.valueOf(detail);
        };
    }

    private static double asDouble(Object value) {
        return value instanceof Number n ? n.doubleValue() : Double.NaN;
    }

    private static String escapeMd(String text) {
        return text == null ? "" : text.replace("|", "\\|").replace("\n", " ");
    }

    private static void writePngAtomically(Path target, BufferedImage image) throws IOException {
        Path parent = target.getParent();
        Path tmp = Files.createTempFile(parent, ".guide-img-", ".png.tmp");
        try {
            if (!ImageIO.write(image, "png", tmp.toFile())) {
                throw new IOException("No PNG ImageIO writer available");
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void writeTextAtomically(Path target, String content) throws IOException {
        Path parent = target.getParent();
        Path tmp = Files.createTempFile(parent, ".guide-md-", ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void rejectDriveRunsDirectory(Path path) {
        String normalized = path.toAbsolutePath().normalize().toString().replace('\\', '/');
        if (normalized.contains("/.drive/runs/") || normalized.endsWith("/.drive/runs")) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Guide files and images must never be written into .drive/runs/");
        }
    }
}
