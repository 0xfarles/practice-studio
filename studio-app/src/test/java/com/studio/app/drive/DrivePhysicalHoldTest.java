package com.studio.app.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.studio.drive.DriveEngine;
import com.studio.drive.scenario.Step;
import com.studio.mixer.LivePcmStreamRing;
import com.studio.mixer.ui.StudioMixerTabPanel;

class DrivePhysicalHoldTest {
    @Test
    void releasingAutomationPreservesButtonAndKeyInput(@TempDir Path dir) throws Exception {
        StudioMixerTabPanel[] panel = new StudioMixerTabPanel[1];
        SwingUtilities.invokeAndWait(() ->
                panel[0] = new StudioMixerTabPanel(dir, new LivePcmStreamRing(), on -> {}, true));
        var mixer = panel[0];
        try (var engine = new DriveEngine(new DriveEngine.Config().roots(List.of(mixer))
                .adapters(List.of(new MixerDriveAdapter(mixer, mixer.engine(), true))))) {
            var client = engine.connect("agent");
            SwingUtilities.invokeAndWait(() -> mixer.setGiveMeSpaceButtonHeld(true));
            var target = Map.<String, Object>of("target", "mixer.space.hold");
            engine.step(Step.of("ui.press", target), client);
            engine.step(Step.of("ui.release", target), client);
            assertTrue(mixer.isGiveMeSpaceHeld());
            SwingUtilities.invokeAndWait(() -> mixer.setGiveMeSpaceButtonHeld(false));
            assertEquals(true, engine.step(Step.of("ui.press", target), client).get("ok"));
            SwingUtilities.invokeAndWait(() -> mixer.setGiveMeSpaceKeyHeld(true));
            assertEquals(true, engine.step(Step.of("ui.release", target), client).get("ok"));
            assertTrue(mixer.isGiveMeSpaceHeld());
        } finally {
            SwingUtilities.invokeAndWait(mixer::close);
        }
    }
}
