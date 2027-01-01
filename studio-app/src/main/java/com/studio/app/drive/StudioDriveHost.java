package com.studio.app.drive;

import java.awt.Component;
import java.nio.file.Path;
import java.util.List;

import com.studio.app.StudioApp.StudioRuntime;
import com.studio.drive.DriveEngine;
import com.studio.mixer.ui.StudioMixerTabPanel;

/**
 * Builds a Drive engine for an assembled application. This is the one place that decides which
 * parts of the application Drive can see and in which mode.
 */
public final class StudioDriveHost {

    private StudioDriveHost() {
    }

    /**
     * Creates an engine for a simulated application, where the mixer has no clock of its own and
     * Drive advances it.
     *
     * @param root           the only component tree Drive may look inside
     * @param surface        {@code offscreen} or {@code window}; reported in evidence
     * @param appDisplayName the application's display name, informational only, may be null
     */
    public static DriveEngine simEngine(StudioRuntime runtime, Component root, String surface, Path fixturesDir,
                                        String appDisplayName) {
        StudioMixerTabPanel mixer = runtime.studioMixerTab();
        return new DriveEngine(new DriveEngine.Config()
                .roots(List.of(root))
                .adapters(List.of(new MixerDriveAdapter(mixer, mixer.engine(), true)))
                .fixturesDir(fixturesDir)
                .surface(surface)
                .appDisplayName(appDisplayName));
    }
}
