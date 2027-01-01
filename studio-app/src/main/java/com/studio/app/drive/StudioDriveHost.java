package com.studio.app.drive;

import java.nio.file.Path;
import java.util.List;

import com.studio.drive.DriveEngine;

/** Only a simulated assembly with an exclusively claimed manual clock can bind Drive. */
final class StudioDriveHost {
    private StudioDriveHost() {
    }

    static DriveEngine simEngine(DriveSimFixture sim, Path fixturesDir, String appDisplayName) {
        var window = sim.frame();
        var mixer = sim.runtime().studioMixerTab();
        return new DriveEngine(new DriveEngine.Config()
                .roots(List.of(window == null ? sim.offscreenTabs() : window))
                .adapters(List.of(new MixerDriveAdapter(mixer)))
                .fixturesDir(fixturesDir)
                .surface(window == null ? "offscreen" : "window")
                .appDisplayName(appDisplayName));
    }
}
