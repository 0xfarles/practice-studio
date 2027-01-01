package com.studio.fm9.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.javabot.ai.LlmClientHandle;
import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9TempoSyncConductor;
import com.studio.fm9.Fm9ToneDrawer;
import com.studio.fm9.NativeFm9ToneEngine;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergyMorphPreset;
import com.studio.fm9.automation.Fm9PerformanceAutomationConfig;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.fx.Fm9FxProfileStore;
import com.studio.fm9.sync.Fm9MusicalSyncConductor;
import com.studio.fm9.sync.Fm9MusicalSyncConfig;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9PerformanceAutomationUiTest {

    @TempDir
    Path tempDir;

    @Test
    void tab5AutomationPanelHeaderPillDrawerOverflowAccentAndGuardrail3ProbeGatingWorkEndToEnd() throws Exception {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        SimFm9MidiTransport sim = new SimFm9MidiTransport(catalog);
        NativeFm9ToneEngine engine = new NativeFm9ToneEngine(sim, catalog, new LlmClientHandle(null), null);
        StudioEventBus bus = new StudioEventBus(SwingUtilities::invokeLater);

        Fm9TempoSyncConductor tempoSync = new Fm9TempoSyncConductor(engine, bus, () -> false, false, 0L);
        Fm9MusicalSyncConductor musicalSync = new Fm9MusicalSyncConductor(
                engine, bus, () -> null, Fm9MusicalSyncConfig.defaults().withEnabled(true), 0L);
        Fm9FxProfileStore store = new Fm9FxProfileStore(tempDir.resolve("auto-ui-profiles"));
        Fm9WorkbenchController controller = new Fm9WorkbenchController(
                engine, tempoSync, musicalSync, store, () -> "", null, null, bus);

        AtomicReference<Fm9PerformanceAutomationConfig> persisted = new AtomicReference<>();
        AtomicInteger openAutoCount = new AtomicInteger();

        Fm9RigTabPanel[] tabHolder = new Fm9RigTabPanel[1];
        Fm9ToneDrawer[] drawerHolder = new Fm9ToneDrawer[1];

        try {
            // Start with all automation features OFF -> Guardrail 3: scene probe must be OFF!
            Fm9PerformanceAutomationConfig allOff = Fm9PerformanceAutomationConfig.defaults()
                    .withFootswitchRemoteEnabled(false);
            controller.configurePerformanceAutomation(allOff, persisted::set);
            assertFalse(controller.isSceneProbeEnabled(),
                    "Guardrail 3: 0x0C scene probe must stay OFF when both Footswitch Remote and Beat-1 Scene are OFF");

            SwingUtilities.invokeAndWait(() -> {
                tabHolder[0] = new Fm9RigTabPanel(controller);
                drawerHolder[0] = new Fm9ToneDrawer(
                        controller,
                        () -> { },
                        () -> tabHolder[0].selectSyncFxProfilesTab(),
                        () -> {
                            openAutoCount.incrementAndGet();
                            tabHolder[0].selectAutomationTab();
                        });
            });

            Fm9RigTabPanel rigTab = tabHolder[0];
            Fm9ToneDrawer drawer = drawerHolder[0];

            controller.refreshNowAsync();
            controller.awaitWorkerIdleForTest();
            SwingUtilities.invokeAndWait(() -> { });

            SwingUtilities.invokeAndWait(() -> {
                rigTab.selectAutomationTab();
                assertEquals("Auto Off", rigTab.autoPillText());
                assertEquals("▾", drawer.bankOverflowButtonText());
                assertEquals(8, rigTab.automationPanel().sceneRowCount());
            });

            // 1. Toggle Sync Energy ON in Tab 5 Automation panel -> pill shows "⚡ Auto (1)", drawer shows "⚡▾"!
            SwingUtilities.invokeAndWait(() -> rigTab.automationPanel().syncEnergyCheck().doClick());
            SwingUtilities.invokeAndWait(() -> { });

            assertNotNull(persisted.get());
            assertTrue(persisted.get().syncEnergyEnabled());
            assertEquals(EnergyMorphPreset.AMBIENT_BLOOM, persisted.get().energyMorphPreset());
            assertFalse(controller.isSceneProbeEnabled(),
                    "Guardrail 3: Sync Energy without Beat-1 Scene & Footswitch OFF must keep 0x0C probe OFF");

            SwingUtilities.invokeAndWait(() -> {
                assertEquals("⚡ Auto (1)", rigTab.autoPillText());
                assertEquals("⚡▾", drawer.bankOverflowButtonText());
            });

            // 2. Toggle Footswitch Remote ON -> Guardrail 3 enables 0x0C scene probe & pill shows "⚡ Auto (2)"!
            SwingUtilities.invokeAndWait(() -> rigTab.automationPanel().footswitchRemoteCheck().doClick());
            SwingUtilities.invokeAndWait(() -> { });

            assertTrue(controller.isSceneProbeEnabled(),
                    "Guardrail 3: enabling Footswitch Remote must enable 180 ms 0x0C scene probe");
            SwingUtilities.invokeAndWait(() -> assertEquals("⚡ Auto (2)", rigTab.autoPillText()));

            // 3. Panic Off disables modulators while preserving Footswitch Remote & restores drawer icon to "▾"!
            SwingUtilities.invokeAndWait(() -> controller.performanceAutomation().panicDisableAll());
            SwingUtilities.invokeAndWait(() -> { });

            assertFalse(controller.performanceAutomation().config().syncEnergyEnabled());
            assertFalse(controller.performanceAutomation().config().phraseFxEnabled());
            assertTrue(controller.performanceAutomation().config().footswitchRemoteEnabled());
            SwingUtilities.invokeAndWait(() -> {
                assertEquals("⚡ Auto (1)", rigTab.autoPillText());
                assertEquals("▾", drawer.bankOverflowButtonText());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (drawerHolder[0] != null) {
                    drawerHolder[0].close();
                }
                if (tabHolder[0] != null) {
                    tabHolder[0].close();
                }
            });
            controller.close();
            musicalSync.close();
            tempoSync.close();
            engine.close();
            bus.close();
        }
    }
}
