package com.studio.app;

import javax.swing.JComponent;
import javax.swing.JTabbedPane;

import com.studio.drive.DriveIds;

/**
 * Stable keys for the main tabs, shared by the window, the offscreen root and automation.
 *
 * <p>These are the same keys the {@code --tab} launch flag accepts. They identify a tab for
 * automation regardless of its visible title, so retitling a tab or renaming the application
 * does not change them.
 */
final class StudioTabKeys {

    static final String TABS_ID = "studio.tabs";

    static final String PERFORMANCE = "performance";
    static final String ROULETTE = "roulette";
    static final String REAL_LOOPS = "realloops";
    static final String JAM_DECK = "jamdeck";
    static final String FM9_RIG = "fm9rig";
    static final String GROOVE = "groove";
    static final String MIXER = "mixer";

    private StudioTabKeys() {
    }

    /** Tags the tab container itself. */
    static void tagTabs(JTabbedPane tabs) {
        DriveIds.tag(tabs, TABS_ID);
    }

    /** Gives a tab page its stable key. A missing page is ignored. */
    static void key(JComponent page, String key) {
        if (page != null) {
            DriveIds.tagOption(page, key);
        }
    }
}
