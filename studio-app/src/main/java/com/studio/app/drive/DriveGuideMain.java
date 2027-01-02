package com.studio.app.drive;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;

import com.studio.drive.DriveEngine;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.guide.GuideGenerator;
import com.studio.drive.guide.GuideSpec;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/**
 * Zero-socket offscreen CLI entry point for generating verified user guides from passing Drive
 * scenario runs.
 *
 * <pre>
 * DriveGuideMain &lt;guide.json&gt; --out &lt;output.md&gt; [--with-images] [--keep-audio]
 *                [--drive-home &lt;dir&gt;] [--fixtures &lt;dir&gt;]
 * </pre>
 *
 * <p>Run evidence written under {@code <driveHome>/runs/<runId>/} always remains
 * {@code screenshotPolicy: omitted} with zero PNGs. Opt-in cropped component captures
 * ({@code --with-images}) are written strictly beside the generated Markdown under
 * {@code <outDir>/assets/<guideId>/}.
 */
public final class DriveGuideMain {

    public static final int EXIT_OK = 0;
    public static final int EXIT_FAILED = 1;
    public static final int EXIT_ERROR = 2;

    private DriveGuideMain() {
    }

    public static void main(String[] args) {
        System.exit(execute(args));
    }

    static int execute(String[] args) {
        try {
            Options opts = parse(args);
            GuideSpec spec = GuideSpec.parse(opts.guideFile());
            Path scenarioPath = resolveScenarioPath(spec.scenario(), opts.guideFile());
            Scenario scenario = ScenarioParser.parse(scenarioPath);
            boolean wallClock = "wall".equals(scenario.requiredClock());
            String gitCommit = System.getProperty("studio.drive.git");
            String regenerate = "./scripts/drive-guide.sh " + formatRelative(opts.guideFile())
                    + " --out " + formatRelative(opts.outFile())
                    + (opts.withImages() ? " --with-images" : "");

            try (DriveSimFixture sim = DriveSimFixture.assemble(
                    SimulatorDirectory.newRoot(opts.driveHome()), opts.withImages(), true)) {
                DriveEngine engine = sim.newEngine(opts.fixturesDir(), null, wallClock);
                GuideGenerator.GeneratedGuide guide = GuideGenerator.generate(
                        engine, spec, scenario, opts.outFile(), opts.withImages(), gitCommit, regenerate);

                Path evidenceDir = opts.driveHome().toAbsolutePath().normalize()
                        .resolve("runs").resolve(guide.runId());
                EvidenceWriter.write(evidenceDir, guide.report(), engine.redactor(),
                        new EvidenceWriter.Options(opts.keepAudio(), gitCommit, engine.appDisplayName()));

                System.out.println("GUIDE GENERATED  " + guide.guideId() + " (" + guide.title() + ")");
                System.out.println("  runId: " + guide.runId());
                System.out.println("  markdown: " + guide.markdownPath());
                System.out.println("  images: " + guide.images().size()
                        + (guide.images().isEmpty() ? " (text-only)" : " opt-in component-scoped sim PNG(s)"));
                System.out.println("  run evidence (screenshotPolicy=omitted): " + evidenceDir);
                return EXIT_OK;
            }
        } catch (DriveException e) {
            System.err.println("ERROR " + e.error().code() + ": " + e.getMessage());
            return e.error() == DriveError.ASSERTION_FAILED ? EXIT_FAILED : EXIT_ERROR;
        } catch (Exception e) {
            System.err.println("ERROR: " + e.getMessage());
            if (Boolean.getBoolean("studio.drive.debug")) {
                e.printStackTrace();
            }
            return EXIT_ERROR;
        }
    }

    record Options(Path guideFile, Path outFile, boolean withImages, boolean keepAudio,
                   Path driveHome, Path fixturesDir) {
    }

    static Options parse(String[] args) {
        var seen = new HashSet<String>();
        Path guideFile = null;
        Path outFile = null;
        boolean withImages = false;
        boolean keepAudio = false;
        Path driveHome = Path.of(".drive");
        Path fixturesDir = Path.of("drive", "fixtures");

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--") && !seen.add(arg)) {
                throw new IllegalArgumentException("Duplicate option: " + arg);
            }
            switch (arg) {
                case "--out" -> outFile = Path.of(value(args, ++i, arg));
                case "--with-images" -> withImages = true;
                case "--keep-audio" -> keepAudio = true;
                case "--drive-home" -> driveHome = Path.of(value(args, ++i, arg));
                case "--fixtures" -> fixturesDir = Path.of(value(args, ++i, arg));
                default -> {
                    if (arg.startsWith("-")) {
                        throw new IllegalArgumentException("Unknown option: " + arg);
                    }
                    if (guideFile != null) {
                        throw new IllegalArgumentException("Only one guide spec file is allowed");
                    }
                    guideFile = Path.of(arg);
                }
            }
        }
        if (guideFile == null || !Files.isRegularFile(guideFile)) {
            throw new IllegalArgumentException("A valid guide specification file is required");
        }
        if (outFile == null) {
            throw new IllegalArgumentException("--out <output.md> is required");
        }
        return new Options(guideFile, outFile, withImages, keepAudio, driveHome, fixturesDir);
    }

    private static Path resolveScenarioPath(String scenarioSpec, Path guideFile) {
        Path direct = Path.of(scenarioSpec);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        Path parent = guideFile.toAbsolutePath().normalize().getParent();
        if (parent != null && parent.getParent() != null && parent.getParent().getParent() != null) {
            Path repoRelative = parent.getParent().getParent().resolve(scenarioSpec);
            if (Files.isRegularFile(repoRelative)) {
                return repoRelative;
            }
        }
        throw new IllegalArgumentException("No such scenario file: " + scenarioSpec);
    }

    private static String formatRelative(Path path) {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path abs = path.toAbsolutePath().normalize();
        return abs.startsWith(cwd) ? cwd.relativize(abs).toString() : path.toString();
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length || args[index].isBlank() || args[index].startsWith("--")) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }
}
