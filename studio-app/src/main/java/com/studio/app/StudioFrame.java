package com.studio.app;

import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import com.javabot.ai.LlmClientHandle;
import com.javabot.ui.WindowBoundsStore;
import com.javabot.ui.WindowPlacement;
import com.javabot.workbench.settings.AppSettingsStore;
import com.studio.app.profile.StudioProfileManager;
import com.studio.events.StudioEventBus;
import com.studio.fm9.ui.Fm9RigTabPanel;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;
import com.studio.roulette.PromptRoulettePanel;

/**
 * Top-level Studio v2 FlatLaf desktop cockpit window.
 *
 * <p>Tabs:
 * <ol>
 *   <li><b>Performance</b> — Live Conductor (ChordPulse Ghost Anchor or Real Loops 48 kHz) + MRT3 console</li>
 *   <li><b>Prompt Roulette</b> — isolated multi-band SQLite browser &amp; MusicCoCa dispatcher</li>
 *   <li><b>Real Loops</b> — 48 kHz demixed studio jam-track browser &amp; audition desk</li>
 *   <li><b>Jam Deck</b> — 11,790-progression triad vamp explorer bridged to ChordPulse &amp; MRT3</li>
 * </ol>
 */
public final class StudioFrame extends JFrame implements AutoCloseable {

    private final JTabbedPane tabs = new JTabbedPane();
    private final PerformanceCockpitPanel performancePanel;
    private final PromptRoulettePanel roulettePanel;
    private final RealLoopsTabPanel realLoopsTab;
    private final JamDeckBridgeTab jamDeckTab;
    private final Fm9RigTabPanel fm9RigTab;
    private final StudioHarmonicCoordinator coordinator;
    private final StudioMenuBar menuBar;
    private final Timer renderClock;
    private final Runnable onShutdown;
    private final CockpitShutdown shutdown;
    private volatile Runnable disposalOwner;

    public StudioFrame(
            String title,
            PerformanceCockpitPanel performancePanel,
            PromptRoulettePanel roulettePanel,
            RealLoopsTabPanel realLoopsTab,
            JamDeckBridgeTab jamDeckTab,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            StudioProfileManager profileManager,
            RealLoopLibraryRepository realLoopsRepo,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            StudioEventBus bus,
            Runnable onShutdown
    ) {
        this(title, performancePanel, roulettePanel, realLoopsTab, jamDeckTab, null,
                coordinator, tempoConductor, profileManager, realLoopsRepo,
                llmHandle, settingsStore, bus, onShutdown);
    }

    public StudioFrame(
            String title,
            PerformanceCockpitPanel performancePanel,
            PromptRoulettePanel roulettePanel,
            RealLoopsTabPanel realLoopsTab,
            JamDeckBridgeTab jamDeckTab,
            Fm9RigTabPanel fm9RigTab,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            StudioProfileManager profileManager,
            RealLoopLibraryRepository realLoopsRepo,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            StudioEventBus bus,
            Runnable onShutdown
    ) {
        super(title);
        this.performancePanel = performancePanel;
        this.roulettePanel = roulettePanel;
        this.realLoopsTab = realLoopsTab;
        this.jamDeckTab = jamDeckTab;
        this.fm9RigTab = fm9RigTab;
        this.coordinator = coordinator;
        this.onShutdown = onShutdown;

        tabs.addTab("Performance", performancePanel);
        tabs.addTab("Prompt Roulette", roulettePanel);
        tabs.addTab("Real Loops", realLoopsTab);
        tabs.addTab("Jam Deck", jamDeckTab);
        if (fm9RigTab != null) {
            tabs.addTab("FM9 Rig", fm9RigTab);
        }
        StudioTabKeys.tagTabs(tabs);
        StudioTabKeys.key(performancePanel, StudioTabKeys.PERFORMANCE);
        StudioTabKeys.key(roulettePanel, StudioTabKeys.ROULETTE);
        StudioTabKeys.key(realLoopsTab, StudioTabKeys.REAL_LOOPS);
        StudioTabKeys.key(jamDeckTab, StudioTabKeys.JAM_DECK);
        StudioTabKeys.key(fm9RigTab, StudioTabKeys.FM9_RIG);

        // Stop in-tab Real Loops audition cleanly whenever user switches away from the Real Loops tab
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedComponent() != realLoopsTab) {
                realLoopsTab.stopAudition();
            }
        });

        this.menuBar = new StudioMenuBar(
                tabs, performancePanel, coordinator, tempoConductor, profileManager,
                realLoopsRepo, realLoopsTab::rescanAsync,
                llmHandle, settingsStore, bus, this::dispose);
        setJMenuBar(menuBar);
        if (settingsStore != null) installDesktopPreferencesHandler();

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(tabs);

        if (!GraphicsEnvironment.isHeadless()) {
            Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            int w = Math.min(1440, usable.width - 28);
            int h = Math.min(880, usable.height - 28);
            setMinimumSize(new Dimension(1020, Math.min(680, usable.height - 28)));
            if (settingsStore == null) {
                // Ephemeral windows must have no deferred bounds writer after root deletion.
                setSize(w, h);
                setLocationByPlatform(true);
            } else {
                WindowPlacement.bind(this, WindowBoundsStore.at(profileManager.store().profilesDir().getParent()),
                        "studio-main", w, h);
            }
        }

        // 60 Hz deterministic playhead & render clock (routes to active ChordPulse or Real Loops engine)
        this.renderClock = new Timer(16, e -> coordinator.pollPlayheadTick());
        this.shutdown = new CockpitShutdown(() -> CockpitShutdown.all(renderClock::stop, menuBar::close,
                onShutdown == null ? null : onShutdown::run));

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (disposalOwner == null) close();
            }
        });
        this.renderClock.start();
    }

    private void installDesktopPreferencesHandler() {
        try {
            if (!GraphicsEnvironment.isHeadless()
                    && Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.APP_PREFERENCES)) {
                Desktop.getDesktop().setPreferencesHandler(e ->
                        SwingUtilities.invokeLater(menuBar::openAiSettings));
            }
        } catch (UnsupportedOperationException | SecurityException ignored) {
        }
    }

    public JTabbedPane tabs() {
        return tabs;
    }

    public StudioMenuBar studioMenuBar() {
        return menuBar;
    }

    public PerformanceCockpitPanel performancePanel() {
        return performancePanel;
    }

    public PromptRoulettePanel roulettePanel() {
        return roulettePanel;
    }

    public RealLoopsTabPanel realLoopsTab() {
        return realLoopsTab;
    }

    public JamDeckBridgeTab jamDeckTab() {
        return jamDeckTab;
    }

    public Fm9RigTabPanel fm9RigTab() {
        return fm9RigTab;
    }

    public void selectPerformanceTab() {
        tabs.setSelectedIndex(0);
    }

    public void selectFm9RigTab() {
        if (fm9RigTab != null) {
            tabs.setSelectedComponent(fm9RigTab);
        }
    }

    /** Give an external owner the first opportunity to complete input cleanup before
     * even a direct dispose or WINDOW_CLOSING can destroy the peer. */
    public Runnable ownDisposal(Runnable owner) {
        if (isDisplayable() || disposalOwner != null || onShutdown != null) {
            throw new IllegalStateException("Window already owned");
        }
        disposalOwner = java.util.Objects.requireNonNull(owner);
        return this::discard;
    }

    void discard() {
        CockpitShutdown.all(renderClock::stop, () -> setVisible(false), shutdown::run, super::dispose);
    }

    @Override
    public void dispose() {
        if (disposalOwner != null) disposalOwner.run();
        else super.dispose();
    }

    @Override
    public void close() {
        if (disposalOwner != null) disposalOwner.run();
        else shutdown.run();
    }
}
