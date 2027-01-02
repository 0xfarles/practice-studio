package com.studio.app.drive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.DriveIds;
import com.studio.drive.ui.UiDriver;
import com.studio.drive.ui.UiNode;
import com.studio.mixer.LivePcmStreamRing;
import com.studio.mixer.ui.StudioMixerTabPanel;

/**
 * The mixer's automation surface is exactly this set of IDs. Adding, removing or renaming one is
 * a contract change and must be made here on purpose. Controls that arm outputs, choose devices
 * or open dialogs carry no ID, which is what keeps them out of reach of automation.
 */
class DriveIdCatalogTest {

    @TempDir
    Path tempDir;

    @Test
    void theMixerExposesExactlyTheCatalogedIdsWithTypedMetadata() throws Exception {
        StudioMixerTabPanel[] holder = new StudioMixerTabPanel[1];
        List<UiNode> nodes = new ArrayList<>();
        List<String> sensitiveWithId = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new StudioMixerTabPanel(tempDir, new LivePcmStreamRing(), on -> { }, true);
            nodes.addAll(new UiDriver(List.of(holder[0]), target -> null).tree("mixer"));
            collectSensitiveWithId(holder[0], sensitiveWithId);
        });
        try {
            Set<String> expected = new TreeSet<>(List.of(
                    "mixer.space.hold", "mixer.space.status", "mixer.space.target", "mixer.space.readout",
                    "mixer.space.note", "mixer.space.depth", "mixer.space.attack", "mixer.space.release",
                    "mixer.master.model.mute"));
            for (String bus : List.of("guitar", "pad", "drums", "real_loops")) {
                for (String control : List.of("transport.play", "transport.stop", "model.mute", "model.solo",
                        "monitor.mute")) {
                    expected.add("mixer.bus." + bus + "." + control);
                }
            }
            Set<String> found = new TreeSet<>();
            for (UiNode node : nodes) {
                assertTrue(DriveIds.isValidId(node.id()), node.id());
                assertEquals(1, node.matches(), node.id() + " must be unique");
                found.add(node.id());
            }
            assertEquals(expected, found);
            assertTrue(sensitiveWithId.isEmpty(), "Controls that must stay out of reach carry an ID: "
                    + sensitiveWithId);

            UiNode hold = node(nodes, "mixer.space.hold");
            assertEquals("hold", hold.role());
            assertEquals("HOLD · GIVE ME SPACE", node(nodes, "mixer.space.status").text());

            UiNode target = node(nodes, "mixer.space.target");
            assertEquals("DRUMS_ONLY", target.value());
            assertEquals(List.of("DRUMS_ONLY", "ALL_BACKING", "PAD_ONLY"), target.choices());

            UiNode depth = node(nodes, "mixer.space.depth");
            assertEquals("dB", depth.unit());
            assertEquals(-12.0, depth.value());
            assertEquals(-24.0, depth.min());
            assertEquals(0.0, depth.max());
            assertEquals(0.1, depth.step());

            UiNode attack = node(nodes, "mixer.space.attack");
            assertEquals("ms", attack.unit());
            assertEquals(500.0, attack.value());
            assertEquals(1000.0, node(nodes, "mixer.space.release").value());
        } finally {
            SwingUtilities.invokeAndWait(holder[0]::close);
        }
    }

    @Test
    void grooveLabExposesExactlyTheCatalogedIdsWithoutUpstreamInternals() throws Exception {
        Path simRoot = tempDir.resolve("groove-catalog");
        try (DriveSimFixture sim = DriveSimFixture.assemble(simRoot, false, true, false)) {
            List<UiNode> nodes = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> nodes.addAll(
                    new UiDriver(List.of(sim.runtime().grooveLabTab()), target -> null).tree("groove")));
            Set<String> expected = new TreeSet<>(List.of(
                    "groove.transport.play", "groove.transport.restart", "groove.transport.stop",
                    "groove.monitor.mute", "groove.status", "groove.route"));
            Set<String> found = new TreeSet<>();
            for (UiNode node : nodes) {
                assertTrue(DriveIds.isValidId(node.id()), node.id());
                assertEquals(1, node.matches(), node.id() + " must be unique");
                found.add(node.id());
            }
            assertEquals(expected, found);
        }
    }

    /** Arm buttons, device choosers and dialog openers must never be tagged. */
    private static void collectSensitiveWithId(Component c, List<String> out) {
        String id = DriveIds.idOf(c);
        if (id != null) {
            if (c instanceof AbstractButton button && button.getText() != null) {
                String text = button.getText();
                if (text.contains("ARMED") || text.contains("Mon: ") || text.contains("WAV")
                        || text.contains("Presets") || text.contains("Tap Live")) {
                    out.add(id + " (" + text + ")");
                }
            }
            if (c instanceof JComboBox<?> && !id.equals("mixer.space.target")) {
                out.add(id + " (device chooser)");
            }
        }
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                collectSensitiveWithId(child, out);
            }
        }
    }

    private static UiNode node(List<UiNode> nodes, String id) {
        UiNode found = nodes.stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
        assertTrue(found != null, id + " is missing");
        return found;
    }
}
