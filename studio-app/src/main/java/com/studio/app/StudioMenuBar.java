package com.studio.app;

import java.awt.Cursor;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.javabot.ai.LlmClientHandle;
import com.javabot.workbench.settings.AppSettingsStore;
import com.javabot.workbench.settings.SettingsDialog;
import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.profile.StudioProfileDialog;
import com.studio.app.profile.StudioProfileManager;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSettings;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.RealLoopLibraryRepository;

/**
 * Top-level menu bar for {@link StudioFrame}.
 *
 * <p>Organizes Studio-wide configuration and navigation cleanly:
 * <ul>
 *   <li><b>Studio:</b> AI Provider / API Key / Model ({@code ⌘,}), Conductor &amp; Real Loops Settings, Quit ({@code ⌘Q})</li>
 *   <li><b>View:</b> Performance ({@code ⌘1}), Prompt Roulette ({@code ⌘2}), Real Loops ({@code ⌘3}), Jam Deck ({@code ⌘4}), AI Architect Drawer ({@code ⌘\})</li>
 *   <li><b>Conductor:</b> Ghost Anchor (Chords Only), Pre-Swell on Queue, Next/Prev/Cancel queued section</li>
 *   <li><b>Right-aligned AI status button:</b> Always shows active provider/model (or amber prompt when unset)
 *       and opens the API Key &amp; Model settings dialog in one click from any tab.</li>
 * </ul>
 */
public final class StudioMenuBar extends JMenuBar implements AutoCloseable {

    private final LlmClientHandle llmHandle;
    private final AppSettingsStore settingsStore;
    private final StudioHarmonicCoordinator coordinator;
    private final RealLoopsTempoConductor tempoConductor;
    private final StudioProfileManager profileManager;
    private final RealLoopLibraryRepository realLoopsRepo;
    private final Runnable onRealLoopsRescan;
    private final JCheckBoxMenuItem ghostAnchorItem;
    private final JCheckBoxMenuItem preSwellItem;
    private final JCheckBoxMenuItem fm9DrawerItem;
    private final JCheckBoxMenuItem aiDrawerItem;
    private final JButton profileBtn;
    private final JButton aiStatusBtn;
    private final Runnable handleListener;
    private final Runnable profileListener;
    private final List<AutoCloseable> subscriptions;

    public StudioMenuBar(
            JTabbedPane tabs,
            PerformanceCockpitPanel performancePanel,
            StudioHarmonicCoordinator coordinator,
            RealLoopLibraryRepository realLoopsRepo,
            Runnable onRealLoopsRescan,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            StudioEventBus bus,
            Runnable onQuit
    ) {
        this(tabs, performancePanel, coordinator, null, null, realLoopsRepo, onRealLoopsRescan,
                llmHandle, settingsStore, bus, onQuit);
    }

    public StudioMenuBar(
            JTabbedPane tabs,
            PerformanceCockpitPanel performancePanel,
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor,
            StudioProfileManager profileManager,
            RealLoopLibraryRepository realLoopsRepo,
            Runnable onRealLoopsRescan,
            LlmClientHandle llmHandle,
            AppSettingsStore settingsStore,
            StudioEventBus bus,
            Runnable onQuit
    ) {
        this.llmHandle = Objects.requireNonNull(llmHandle, "llmHandle");
        this.settingsStore = settingsStore;
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.tempoConductor = tempoConductor;
        this.profileManager = profileManager;
        this.realLoopsRepo = realLoopsRepo;
        this.onRealLoopsRescan = onRealLoopsRescan;

        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

        // ----------------------------------------------------------- Studio
        JMenu studioMenu = new JMenu("Studio");
        studioMenu.setMnemonic(KeyEvent.VK_S);

        JMenuItem saveProfileItem = new JMenuItem("Save Studio Profile...");
        saveProfileItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_S, menuMask));
        saveProfileItem.setEnabled(profileManager != null);
        saveProfileItem.addActionListener(e -> openSaveProfile());
        studioMenu.add(saveProfileItem);

        JMenuItem loadProfileItem = new JMenuItem("Load Studio Profile...");
        loadProfileItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_O, menuMask));
        loadProfileItem.setEnabled(profileManager != null);
        loadProfileItem.addActionListener(e -> openLoadProfile());
        studioMenu.add(loadProfileItem);

        studioMenu.addSeparator();

        JMenuItem aiSettingsItem = new JMenuItem("AI Provider, API Key & Model...");
        aiSettingsItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, menuMask));
        aiSettingsItem.setEnabled(settingsStore != null);
        aiSettingsItem.addActionListener(e -> openAiSettings());
        studioMenu.add(aiSettingsItem);

        JMenuItem conductorSettingsItem = new JMenuItem("Conductor, Timing & Real Loops Settings...");
        conductorSettingsItem.setEnabled(settingsStore != null);
        conductorSettingsItem.addActionListener(e -> openConductorSettings());
        studioMenu.add(conductorSettingsItem);

        studioMenu.addSeparator();

        JMenuItem quitItem = new JMenuItem("Quit Practice Studio");
        quitItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Q, menuMask));
        quitItem.addActionListener(e -> {
            if (onQuit != null) {
                onQuit.run();
            }
        });
        studioMenu.add(quitItem);

        // ------------------------------------------------------------- View
        JMenu viewMenu = new JMenu("View");
        viewMenu.setMnemonic(KeyEvent.VK_V);

        JMenuItem perfTabItem = new JMenuItem("Performance");
        perfTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_1, menuMask));
        perfTabItem.addActionListener(e -> selectTab(tabs, 0));
        viewMenu.add(perfTabItem);

        JMenuItem rouletteTabItem = new JMenuItem("Prompt Roulette");
        rouletteTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_2, menuMask));
        rouletteTabItem.addActionListener(e -> selectTab(tabs, 1));
        viewMenu.add(rouletteTabItem);

        JMenuItem realLoopsTabItem = new JMenuItem("Real Loops");
        realLoopsTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_3, menuMask));
        realLoopsTabItem.addActionListener(e -> selectTab(tabs, 2));
        viewMenu.add(realLoopsTabItem);

        JMenuItem jamDeckTabItem = new JMenuItem("Jam Deck");
        jamDeckTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_4, menuMask));
        jamDeckTabItem.addActionListener(e -> selectTab(tabs, 3));
        viewMenu.add(jamDeckTabItem);

        JMenuItem fm9RigTabItem = new JMenuItem("FM9 Rig");
        fm9RigTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_5, menuMask));
        fm9RigTabItem.addActionListener(e -> selectTab(tabs, 4));
        viewMenu.add(fm9RigTabItem);
        JMenuItem grooveTabItem = new JMenuItem("Groove Lab");
        grooveTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_6, menuMask));
        grooveTabItem.addActionListener(e -> selectTab(tabs, 5));
        viewMenu.add(grooveTabItem);

        JMenuItem mixerTabItem = new JMenuItem("Studio Mixer");
        mixerTabItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_7, menuMask));
        mixerTabItem.addActionListener(e -> selectTab(tabs, 6));
        viewMenu.add(mixerTabItem);

        viewMenu.addSeparator();

        this.fm9DrawerItem = new JCheckBoxMenuItem("FM9 Tone Control Drawer",
                performancePanel != null
                        && performancePanel.fm9Drawer() != null
                        && performancePanel.fm9Drawer().isVisible());
        fm9DrawerItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_QUOTE, menuMask));
        fm9DrawerItem.setEnabled(performancePanel != null && performancePanel.fm9Drawer() != null);
        fm9DrawerItem.addActionListener(e -> {
            if (performancePanel != null && performancePanel.fm9Drawer() != null) {
                selectTab(tabs, 0);
                performancePanel.setFm9DrawerVisible(fm9DrawerItem.isSelected());
            }
        });
        if (performancePanel != null && performancePanel.fm9Drawer() != null) {
            performancePanel.fm9Drawer().addComponentListener(new ComponentAdapter() {
                @Override
                public void componentShown(ComponentEvent e) {
                    fm9DrawerItem.setSelected(true);
                }

                @Override
                public void componentHidden(ComponentEvent e) {
                    fm9DrawerItem.setSelected(false);
                }
            });
        }
        viewMenu.add(fm9DrawerItem);

        this.aiDrawerItem = new JCheckBoxMenuItem("AI Jam Architect Drawer",
                performancePanel != null && performancePanel.aiDrawer().isVisible());
        aiDrawerItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SLASH, menuMask));
        aiDrawerItem.addActionListener(e -> {
            if (performancePanel != null) {
                selectTab(tabs, 0);
                performancePanel.setAiDrawerVisible(aiDrawerItem.isSelected());
            }
        });
        if (performancePanel != null) {
            performancePanel.aiDrawer().addComponentListener(new ComponentAdapter() {
                @Override
                public void componentShown(ComponentEvent e) {
                    aiDrawerItem.setSelected(true);
                }

                @Override
                public void componentHidden(ComponentEvent e) {
                    aiDrawerItem.setSelected(false);
                }
            });
        }
        viewMenu.add(aiDrawerItem);

        // -------------------------------------------------------- Conductor
        JMenu conductorMenu = new JMenu("Conductor");
        conductorMenu.setMnemonic(KeyEvent.VK_C);

        this.ghostAnchorItem = new JCheckBoxMenuItem(
                coordinator.isRealLoopsActive() ? "Ghost Mute Room Monitor (Alt+G)" : "Ghost Anchor (Chords Only)",
                coordinator.isRealLoopsActive()
                        ? coordinator.realLooper().isMonitorMuted()
                        : coordinator.isGhostAnchorEnabled());
        ghostAnchorItem.addActionListener(e -> {
            if (coordinator.isRealLoopsActive()) {
                coordinator.setRealLoopsMonitorMuted(ghostAnchorItem.isSelected());
            } else {
                coordinator.setGhostAnchorEnabled(ghostAnchorItem.isSelected());
            }
        });
        conductorMenu.add(ghostAnchorItem);

        this.preSwellItem = new JCheckBoxMenuItem(
                "Pre-Swell MRT3 Ladder on Queue", coordinator.isPreSwellOnQueue());
        preSwellItem.addActionListener(e ->
                coordinator.setPreSwellOnQueue(preSwellItem.isSelected()));
        conductorMenu.add(preSwellItem);

        conductorMenu.addSeparator();

        JMenuItem nextSecItem = new JMenuItem("Queue Next Section");
        nextSecItem.addActionListener(e -> coordinator.queueNextSection());
        conductorMenu.add(nextSecItem);

        JMenuItem prevSecItem = new JMenuItem("Queue Previous Section");
        prevSecItem.addActionListener(e -> coordinator.queuePrevSection());
        conductorMenu.add(prevSecItem);

        JMenuItem cancelQueueItem = new JMenuItem("Cancel Queued Section");
        cancelQueueItem.addActionListener(e -> coordinator.cancelQueuedSection());
        conductorMenu.add(cancelQueueItem);

        // ------------------------------------- Right-aligned Profile + AI chips
        this.profileBtn = new JButton();
        profileBtn.setFocusable(false);
        profileBtn.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        profileBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        profileBtn.setToolTipText(
                "Load or manage Studio Profiles (pinned chord voicings + Real Loops/ChordPulse + MRT3 + Roulette)");
        profileBtn.setVisible(profileManager != null);
        profileBtn.addActionListener(e -> openLoadProfile());

        this.aiStatusBtn = new JButton();
        aiStatusBtn.setFocusable(false);
        aiStatusBtn.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
        aiStatusBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        aiStatusBtn.setToolTipText(
                "Click to configure AI provider, API key, and model (saved in ~/.javabot/app-settings.json, live swap)");
        aiStatusBtn.setEnabled(settingsStore != null);
        aiStatusBtn.addActionListener(e -> openAiSettings());

        add(studioMenu);
        add(viewMenu);
        add(conductorMenu);
        add(Box.createHorizontalGlue());
        add(profileBtn);
        add(Box.createHorizontalStrut(6));
        add(aiStatusBtn);
        add(Box.createHorizontalStrut(8));

        this.handleListener = () -> SwingUtilities.invokeLater(this::refreshAiStatus);
        this.llmHandle.addChangeListener(handleListener);
        refreshAiStatus();

        this.profileListener = () -> SwingUtilities.invokeLater(this::refreshProfileStatus);
        if (this.profileManager != null) {
            this.profileManager.addProfileChangeListener(profileListener);
        }
        refreshProfileStatus();

        this.subscriptions = bus == null ? List.of() : List.of(
                bus.subscribe(StudioEvent.GhostAnchorChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            if (!coordinator.isRealLoopsActive()) {
                                ghostAnchorItem.setSelected(ev.enabled());
                            }
                        }),
                bus.subscribe(StudioEvent.MonitorBusChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            if (coordinator.isRealLoopsActive()) {
                                ghostAnchorItem.setSelected(ev.muted());
                            }
                        }),
                bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> {
                            if (ev.isRealLoopsActive()) {
                                ghostAnchorItem.setText("Ghost Mute Room Monitor (Alt+G)");
                                ghostAnchorItem.setSelected(coordinator.realLooper().isMonitorMuted());
                            } else {
                                ghostAnchorItem.setText("Ghost Anchor (Chords Only)");
                                ghostAnchorItem.setSelected(coordinator.isGhostAnchorEnabled());
                            }
                        }),
                bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.EDT_ORDERED,
                        ev -> preSwellItem.setSelected(ev.preSwellEnabled()))
        );
    }

    /** Opens the shared {@code javabot-core} AI Provider, API Key, Model &amp; Theme dialog. */
    public void openAiSettings() {
        if (settingsStore == null) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        SettingsDialog.open(owner, settingsStore, llmHandle);
        refreshAiStatus();
    }

    /** Opens the Conductor, Timing &amp; Real Loops calibration dialog. */
    public void openConductorSettings() {
        if (settingsStore == null) return;
        Window owner = SwingUtilities.getWindowAncestor(this);
        StudioConductorSettingsDialog.open(
                owner, StudioSettings.defaultSettingsFile(), coordinator, tempoConductor,
                realLoopsRepo, onRealLoopsRescan);
        preSwellItem.setSelected(coordinator.isPreSwellOnQueue());
    }

    public void openSaveProfile() {
        if (profileManager == null) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        StudioProfileDialog.openSaveDialog(owner, profileManager, coordinator.arrangementTitle());
        refreshProfileStatus();
    }

    public void openLoadProfile() {
        if (profileManager == null) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        StudioProfileDialog.openLoadDialog(owner, profileManager);
        refreshProfileStatus();
    }

    public String profileButtonText() {
        return profileBtn.getText();
    }

    private void refreshProfileStatus() {
        if (profileManager == null) {
            profileBtn.setVisible(false);
            return;
        }
        profileBtn.setVisible(true);
        String name = profileManager.activeProfileName();
        int pins = profileManager.pinnedChordCount();
        String pinTag = pins > 0 ? " · ★" + pins : "";
        String warning = profileManager.lastPersistenceWarning();
        if (warning != null && !warning.isBlank()) {
            profileBtn.setText("⚠ Profile: " + name + pinTag + " (save error) ▾");
            profileBtn.setToolTipText("Persistence warning: " + warning);
            profileBtn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 42));
            profileBtn.setForeground(ThemeSupport.ACCENT_AMBER);
            profileBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 175), 1, true),
                    BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        } else {
            profileBtn.setText("Profile: " + name + pinTag + " ▾");
            profileBtn.setToolTipText(
                    "Load or manage Studio Profiles (pinned chord voicings + Real Loops/ChordPulse + MRT3 + Roulette)");
            profileBtn.setBackground(ThemeSupport.BG_ELEVATED);
            profileBtn.setForeground(ThemeSupport.TEXT_PRIMARY);
            profileBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        }
    }

    public String aiStatusText() {
        return aiStatusBtn.getText();
    }

    public boolean isGhostAnchorChecked() {
        return ghostAnchorItem.isSelected();
    }

    private void refreshAiStatus() {
        if (llmHandle.available()) {
            aiStatusBtn.setText("AI: " + llmHandle.provider() + " · " + llmHandle.defaultModel() + "  ⚙");
            aiStatusBtn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 36));
            aiStatusBtn.setForeground(ThemeSupport.ACCENT_TEAL);
            aiStatusBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_TEAL, 145), 1, true),
                    BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        } else {
            aiStatusBtn.setText("AI: Set API Key & Model  ⚙");
            aiStatusBtn.setBackground(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 42));
            aiStatusBtn.setForeground(ThemeSupport.ACCENT_AMBER);
            aiStatusBtn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ThemeSupport.withAlpha(ThemeSupport.ACCENT_AMBER, 175), 1, true),
                    BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        }
    }

    private static void selectTab(JTabbedPane tabs, int index) {
        if (tabs != null && index >= 0 && index < tabs.getTabCount()) {
            tabs.setSelectedIndex(index);
        }
    }

    @Override
    public void close() {
        llmHandle.removeChangeListener(handleListener);
        if (profileManager != null) {
            profileManager.removeProfileChangeListener(profileListener);
        }
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
    }
}
