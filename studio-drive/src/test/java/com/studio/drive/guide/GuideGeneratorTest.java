package com.studio.drive.guide;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.DriveEngine;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.ToyApp;
import com.studio.drive.ToyScenarios;
import com.studio.drive.evidence.EvidenceWriter;

class GuideGeneratorTest {

    private static final String TOY_GUIDE_JSON = """
            {
              "drive": 1,
              "id": "toy-duck-a",
              "title": "How to duck channel A without touching channel B",
              "scenario": "toy-positive.json",
              "summary": "Hold the toy surface on A_ONLY to lower tap A by 12 dB while tap B stays bit-exact.",
              "prerequisites": [
                "Load the toy.tones fixture so both channels are audible."
              ],
              "routingDiagram": [
                "flowchart LR",
                "  A[Tap A] -->|ducked -12 dB| Out[Output]",
                "  B[Tap B] -->|untouched| Out"
              ],
              "shortcuts": [
                "Hold toy.hold and release to restore."
              ],
              "recovery": [
                "Release toy.hold to restore both taps."
              ],
              "sections": [
                {
                  "heading": "Select A_ONLY",
                  "instruction": "Set toy.target to A_ONLY.",
                  "stepIds": ["target-both", "target-a", "engine-a"],
                  "controls": ["toy.target", "toy.depth", "toy.status"],
                  "observePaths": ["toy.target", "toy.targets"],
                  "capture": {
                    "afterStep": "engine-a",
                    "scope": "toy",
                    "file": "before.png",
                    "caption": "Toy controls before hold",
                    "paddingPx": 12
                  }
                },
                {
                  "heading": "Hold and verify audio",
                  "instruction": "Press toy.hold and verify tap A drops by 12 dB while tap B is unchanged.",
                  "stepIds": ["press", "ui-held", "engine-held", "held", "a-ducked", "b-intact"],
                  "controls": ["toy.status", "toy.hold"],
                  "observePaths": ["toy.held"],
                  "audioChecks": ["a-ducked", "b-intact"],
                  "capture": {
                    "afterStep": "held",
                    "scope": "toy",
                    "file": "during.png",
                    "caption": "Toy controls during hold",
                    "paddingPx": 12
                  }
                },
                {
                  "heading": "Release to recover",
                  "instruction": "Release toy.hold and confirm recovery.",
                  "stepIds": ["release", "recovered", "back"],
                  "audioChecks": ["back"]
                }
              ]
            }
            """;

    @TempDir
    Path dir;

    @Test
    void generatesVerifiedMarkdownAndOptInCroppedPngsWhileKeepingRunEvidenceOmitted() throws Exception {
        ToyApp app = ToyApp.create();
        GuideSpec spec = GuideSpec.parse(TOY_GUIDE_JSON, "toy-guide");
        Path outMd = dir.resolve("guides").resolve("toy-duck-a.md");
        Path runsDir = dir.resolve("runs");

        try (DriveEngine engine = app.engine(dir)) {
            var generated = GuideGenerator.generate(
                    engine, spec, ToyScenarios.positive(), outMd, true, "deadbeef",
                    "./scripts/drive-guide.sh toy.guide.json --out docs/toy.md --with-images");

            assertTrue(generated.report().passed());
            assertTrue(Files.isRegularFile(outMd));
            assertEquals(2, generated.images().size());

            // Verify cropped PNGs exist under guides/assets/toy-duck-a/ and are non-empty.
            for (var imgMeta : generated.images()) {
                assertTrue(Files.isRegularFile(imgMeta.path()));
                assertTrue(imgMeta.path().startsWith(dir.resolve("guides").resolve("assets").resolve("toy-duck-a")));
                BufferedImage loaded = ImageIO.read(imgMeta.path().toFile());
                assertNotNull(loaded);
                assertTrue(loaded.getWidth() > 20 && loaded.getHeight() > 20);
            }

            String md = Files.readString(outMd);
            assertTrue(md.contains("# How to duck channel A without touching channel B"));
            assertTrue(md.contains("does **not** prove musical model response"));
            assertTrue(md.contains("`toy.target`"));
            assertTrue(md.contains("\"HELD\""));
            assertTrue(md.contains("-12.0000 dB"));
            assertTrue(md.contains("all taps bitExact"));
            assertTrue(md.contains("assets/toy-duck-a/before.png"));
            assertTrue(md.contains("assets/toy-duck-a/during.png"));
            assertTrue(md.contains(generated.runId()));
            assertTrue(md.contains("screenshotPolicy: omitted"));

            // Writing standard run evidence produces zero PNGs in runsDir.
            Path evidenceDir = runsDir.resolve(generated.runId());
            EvidenceWriter.write(evidenceDir, generated.report(), engine.redactor(),
                    new EvidenceWriter.Options(false, "deadbeef", null));
            try (var files = Files.walk(evidenceDir)) {
                assertTrue(files.noneMatch(p -> p.toString().endsWith(".png")),
                        "Run evidence directory must never contain PNGs");
            }
        }
    }

    @Test
    void refusesNonPassingRunAndDetectsControlDrift() throws Exception {
        ToyApp app = ToyApp.create();
        app.forwardHold = false; // breaks hold -> engine link so scenario fails!
        GuideSpec spec = GuideSpec.parse(TOY_GUIDE_JSON, "toy-guide");
        Path outMd = dir.resolve("guides").resolve("should-not-exist.md");

        try (DriveEngine engine = app.engine(dir)) {
            DriveException failed = assertThrows(DriveException.class, () -> GuideGenerator.generate(
                    engine, spec, ToyScenarios.positive(), outMd, true, "deadbeef", null));
            assertEquals(DriveError.ASSERTION_FAILED, failed.error());
            assertFalse(Files.exists(outMd), "Failed run must not publish a guide");
            assertFalse(Files.exists(dir.resolve("guides").resolve("assets")),
                    "Failed run must not publish guide PNGs");
        }

        // Control drift detection: referencing a renamed/nonexistent control ID fails loudly.
        String driftedJson = TOY_GUIDE_JSON.replace("\"toy.depth\"", "\"toy.renamed_depth\"");
        GuideSpec drifted = GuideSpec.parse(driftedJson, "drifted-guide");
        ToyApp healthy = ToyApp.create();
        try (DriveEngine engine = healthy.engine(dir)) {
            DriveException driftEx = assertThrows(DriveException.class, () -> GuideGenerator.generate(
                    engine, drifted, ToyScenarios.positive(), outMd, false, "deadbeef", null));
            assertEquals(DriveError.UNKNOWN_TARGET, driftEx.error());
            assertFalse(Files.exists(outMd));
        }
    }

    @Test
    void refusesComponentCaptureWhenPaintedRegionContainsUserHomePath() throws Exception {
        ToyApp app = ToyApp.create();
        ToyApp.onEdt(() -> app.button.setText("Load " + System.getProperty("user.home") + "/private.wav"));
        GuideSpec spec = GuideSpec.parse(TOY_GUIDE_JSON, "sensitive-guide");
        Path outMd = dir.resolve("guides").resolve("leaked.md");

        try (DriveEngine engine = app.engine(dir)) {
            // Engine observer throws NOT_PERMITTED inside scenario step -> run fails with error, no PNG written.
            DriveException ex = assertThrows(DriveException.class, () -> GuideGenerator.generate(
                    engine, spec, ToyScenarios.positive(), outMd, true, "deadbeef", null));
            assertEquals(DriveError.ASSERTION_FAILED, ex.error());
            assertFalse(Files.exists(outMd));
            assertFalse(Files.exists(dir.resolve("guides").resolve("assets")));
        }

        // Text-only generation (withImages=false) still succeeds with redacted text!
        try (DriveEngine engine = app.engine(dir)) {
            var textOnly = GuideGenerator.generate(
                    engine, spec, ToyScenarios.positive(), outMd, false, "deadbeef", null);
            assertTrue(textOnly.images().isEmpty());
            assertFalse(Files.readString(outMd).contains(System.getProperty("user.home")));
        }
    }
}
