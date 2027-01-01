package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.studio.mixer.ui.StudioMixerTabPanel;

class StudioMixerPanelUiTest {

    @Test
    void panelRendersStartsDisarmedHandlesInvalidWavAndClearsHoldOnFocusLoss() throws Exception {
        AtomicBoolean tapFlag = new AtomicBoolean(false);
        LivePcmStreamRing ring = new LivePcmStreamRing(4096);
        StudioMixerTabPanel[] holder = new StudioMixerTabPanel[1];

        SwingUtilities.invokeAndWait(() -> {
            StudioMixerTabPanel panel = new StudioMixerTabPanel(
                    Path.of("/Users/farles/git/mrt3-goose/data/eval/elevated_poc/jfugue_walk_v1"),
                    ring,
                    tapFlag::set,
                    true
            );
            holder[0] = panel;

            // 1. Starts disarmed on launch
            assertFalse(panel.outputSession().isArmed());

            // 2. Simulated pair loads cleanly
            panel.loadSimulatedPair(true);
            assertNull(panel.stripErrorMessage(StripId.GUITAR));
            assertNull(panel.stripErrorMessage(StripId.GUIDE));

            // 3. Invalid / missing WAV sets clear error status and silences affected strip only
            panel.loadWav(Path.of("/tmp/missing_" + UUID.randomUUID() + ".wav"), StripId.GUITAR, true);
            assertNotNull(panel.stripErrorMessage(StripId.GUITAR));
            assertTrue(panel.stripSourceLabel(StripId.GUITAR).contains("Invalid"));

            // 4. Live Studio Guide tap activates and deactivates cleanly
            panel.activateLiveStudioGuideTap();
            assertTrue(panel.isLiveStudioGuideActive());
            assertTrue(tapFlag.get());

            // 5. Give Me Space hold + focus loss clears hold
            panel.setGiveMeSpaceButtonHeld(true);
            panel.setGiveMeSpaceKeyHeld(true);
            assertTrue(panel.isGiveMeSpaceHeld());
            panel.handleFocusLost();
            assertFalse(panel.isGiveMeSpaceHeld());

            // 6. Offscreen paint completes with zero exceptions
            panel.setSize(1100, 720);
            panel.doLayout();
            BufferedImage img = new BufferedImage(1100, 720, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            panel.paint(g2);
            g2.dispose();

            panel.close();
            assertFalse(tapFlag.get(), "Closing panel must release Live Studio Guide tap");
        });
    }
}
