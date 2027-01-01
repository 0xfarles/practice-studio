package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.studio.app.StudioApp;

/** Opt in with -Dtest=DriveWindowIT in a graphical session. A missing display must fail. */
@Timeout(60)
class DriveWindowIT {
    @TempDir Path dir;

    private DriveSimFixture open(String name) throws Exception {
        assertFalse(GraphicsEnvironment.isHeadless(), "The window tier needs a graphical session");
        return DriveSimFixture.window(dir.resolve(name), false, FIXTURES, name);
    }

    private static <T> T edt(Callable<T> task) throws Exception {
        var future = new FutureTask<>(task);
        SwingUtilities.invokeLater(future);
        return future.get(5, TimeUnit.SECONDS);
    }

    @Test
    void actualFrameAndRenamedTabsReplayTheSameReviewedScenarios() throws Exception {
        try (var sim = open("rename")) {
            var frame = sim.frame();
            var engine = sim.engine();
            assertEquals("window", engine.status().get("surface"));
            assertThrows(IllegalStateException.class, () -> sim.newEngine(FIXTURES, null));
            edt(() -> {
                assertEquals(StudioApp.DISPLAY_NAME + " [DRIVE SIM] rename", frame.getTitle());
                assertTrue(frame.isShowing());
                assertSame(frame.tabs(), frame.getContentPane());
                assertEquals(7, frame.tabs().getTabCount());
                assertTrue(SwingUtilities.isDescendingFrom(sim.runtime().studioMixerTab(), frame));
                frame.setTitle("Retitled");
                for (int i = 0; i < 7; i++) frame.tabs().setTitleAt(i, "Page " + i);
                return null;
            });
            var first = engine.run(scenario(GIVE_ME_SPACE), Map.of());
            assertTrue(first.passed(), () -> first.failedStep() + " " + first.failure());
            assertEquals("window", first.toManifest().get("surface"));
            assertTrue(edt(() -> sim.runtime().studioMixerTab().isShowing()));
            var depth = engine.run(scenario(GIVE_ME_SPACE_DEPTH), Map.of("depthDb", -12));
            assertTrue(depth.passed(), () -> depth.failedStep() + " " + depth.failure());
            assertEquals(24, captureHashes(first).size());
            assertEquals(captureHashes(first), captureHashes(depth));
        }
        assertFalse(Files.exists(dir.resolve("rename")));
    }
}
