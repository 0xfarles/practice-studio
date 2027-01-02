package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.FIXTURES;
import static com.studio.app.drive.DriveTestSupport.GIVE_ME_SPACE;
import static com.studio.app.drive.DriveTestSupport.SCENARIOS;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.DriveEngine;
import com.studio.drive.evidence.EvidenceWriter;
import com.studio.drive.guide.GuideGenerator;
import com.studio.drive.guide.GuideSpec;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

class DriveGuideIntegrationTest {

    private static final Path GIVE_ME_SPACE_GUIDE =
            Path.of("..", "drive", "guides", "give-me-space.guide.json");

    @TempDir
    Path dir;

    @Test
    void generatesGiveMeSpaceGuideWithOptInComponentPngsWhileRunEvidenceRemainsOmitted() throws Exception {
        GuideSpec spec = GuideSpec.parse(GIVE_ME_SPACE_GUIDE);
        Scenario scenario = ScenarioParser.parse(SCENARIOS.resolve(GIVE_ME_SPACE));
        Path driveHome = dir.resolve("drive-home");
        Path outMd = dir.resolve("docs").resolve("give-me-space.md");

        try (DriveSimFixture sim = DriveSimFixture.assemble(SimulatorDirectory.newRoot(driveHome), false, true)) {
            DriveEngine engine = sim.newEngine(FIXTURES, null, false);
            var generated = GuideGenerator.generate(
                    engine, spec, scenario, outMd, true, "test-rev",
                    "./scripts/drive-guide.sh drive/guides/give-me-space.guide.json --out docs/guides/give-me-space.md --with-images");

            assertTrue(generated.report().passed());
            assertTrue(Files.isRegularFile(outMd));
            assertEquals(3, generated.images().size());

            for (var img : generated.images()) {
                assertTrue(Files.isRegularFile(img.path()));
                BufferedImage bi = ImageIO.read(img.path().toFile());
                assertNotNull(bi);
                assertTrue(bi.getWidth() > 100 && bi.getHeight() > 40,
                        () -> "Unexpected tiny component crop: " + bi.getWidth() + "x" + bi.getHeight());
            }

            String md = Files.readString(outMd);
            assertTrue(md.contains("# How to give the band more room without changing your headphones"));
            assertTrue(md.contains("HOLD · GIVE ME SPACE"));
            assertTrue(md.contains("GIVING SPACE (HOLDING)"));
            assertTrue(md.contains("DRUMS_ONLY"));
            assertTrue(md.contains("-12.0000 dB"));
            assertTrue(md.contains("all taps bitExact"));
            assertTrue(md.contains("does **not** prove musical model response"));
            assertTrue(md.contains("assets/give-me-space/before-hold.png"));
            assertTrue(md.contains("assets/give-me-space/during-hold.png"));
            assertTrue(md.contains("assets/give-me-space/after-release.png"));

            // Standard EvidenceWriter output remains screenshotPolicy=omitted with zero PNGs.
            Path evidenceDir = driveHome.resolve("runs").resolve(generated.runId());
            EvidenceWriter.write(evidenceDir, generated.report(), engine.redactor(),
                    new EvidenceWriter.Options(false, "test-rev", engine.appDisplayName()));
            assertTrue(Files.readString(evidenceDir.resolve("manifest.json"))
                    .contains("\"screenshotPolicy\" : \"omitted\""));
            try (var files = Files.walk(evidenceDir)) {
                assertTrue(files.noneMatch(p -> p.toString().endsWith(".png")));
            }
        }
    }

    @Test
    void textOnlyGuideWritesZeroPngsAndIncludesAllObservedProof() throws Exception {
        GuideSpec spec = GuideSpec.parse(GIVE_ME_SPACE_GUIDE);
        Scenario scenario = ScenarioParser.parse(SCENARIOS.resolve(GIVE_ME_SPACE));
        Path driveHome = dir.resolve("drive-home-text");
        Path outMd = dir.resolve("docs-text").resolve("give-me-space.md");

        try (DriveSimFixture sim = DriveSimFixture.assemble(SimulatorDirectory.newRoot(driveHome), false, true)) {
            DriveEngine engine = sim.newEngine(FIXTURES, null, false);
            var generated = GuideGenerator.generate(
                    engine, spec, scenario, outMd, false, "test-rev", null);

            assertTrue(generated.report().passed());
            assertTrue(generated.images().isEmpty());
            assertFalse(Files.exists(dir.resolve("docs-text").resolve("assets")));
            String md = Files.readString(outMd);
            assertTrue(md.contains("none (text-only)"));
            assertTrue(md.contains("-12.0000 dB"));
        }
    }
}
