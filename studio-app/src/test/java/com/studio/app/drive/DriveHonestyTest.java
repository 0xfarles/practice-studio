package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.ALL_BACKING_NEGATIVE;
import static com.studio.app.drive.DriveTestSupport.FIXTURES;
import static com.studio.app.drive.DriveTestSupport.GIVE_ME_SPACE;
import static com.studio.app.drive.DriveTestSupport.NEGATIVE_SCENARIOS;
import static com.studio.app.drive.DriveTestSupport.detail;
import static com.studio.app.drive.DriveTestSupport.scenario;
import static com.studio.app.drive.DriveTestSupport.scenarioWithout;
import static com.studio.app.drive.DriveTestSupport.scenarioWithoutSetup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.drive.DriveEngine;
import com.studio.drive.DriveIds;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.mixer.BusId;
import com.studio.mixer.LivePcmStreamRing;
import com.studio.mixer.MixEngine;
import com.studio.mixer.SimulatedAudioSources;
import com.studio.mixer.ffm.AudioOutputBackend;
import com.studio.mixer.ffm.AudioOutputDevice;
import com.studio.mixer.ui.StudioMixerTabPanel;

/**
 * The scenarios must fail when the application is wrong, and fail at the step that detects it.
 * Each test here breaks something on purpose and checks the exact step and reason.
 */
class DriveHonestyTest {

    @TempDir
    Path tempDir;

    // ------------------------------------------------------------------ broken UI-to-engine link

    /**
     * The production mixer panel is wired to one engine while Drive measures another that holds
     * the same audio. Every press, target change and label update happens exactly as in the real
     * application, but nothing reaches the measured engine: the UI-to-engine link is broken.
     */
    @Test
    void aBrokenLinkFromTheUiToTheEngineIsCaughtByEachLayerOfEvidenceOnItsOwn() throws Exception {
        // 1. The full scenario stops at the first engine check: the target change never arrived.
        RunReport full = runOnDecoy(scenario(GIVE_ME_SPACE));
        assertEquals(RunReport.FAILED, full.result());
        assertEquals("engine-all", full.failedStep());
        assertEquals("assertion_failed", full.failureCode());
        assertEquals(true, full.step("target-all").get("ok"), "the selection itself was dispatched");
        assertEquals(List.of("drums"), full.failure().get("actual"), "the measured engine is still on its default");

        // 2. Without the target checks, the UI claims a hold and the engine state check refutes it.
        String[] targetChecks = {"target-all", "engine-all", "ui-all", "target-drums", "engine-drums", "ui-drums"};
        RunReport state = runOnDecoy(scenarioWithout(GIVE_ME_SPACE, targetChecks));
        assertEquals("engine-held", state.failedStep());
        assertEquals("assertion_failed", state.failureCode());
        assertEquals(true, state.step("press").get("ok"));
        assertEquals(true, state.step("ui-held").get("ok"),
                "the label says GIVING SPACE: on its own it would have been a false positive");

        // 3. Without the engine state check either, the measured audio still refutes it.
        String[] alsoEngineHeld = {"target-all", "engine-all", "ui-all", "target-drums", "engine-drums", "ui-drums",
                "engine-held"};
        RunReport audio = runOnDecoy(scenarioWithout(GIVE_ME_SPACE, alsoEngineHeld));
        assertEquals("drums-ducked", audio.failedStep());
        assertEquals("assertion_failed", audio.failureCode());
        assertEquals(0.0, ((Number) detail(audio, "drums-ducked").get("measuredDb")).doubleValue(), 0.01,
                "expected -12 dB, measured no change");
    }

    // ------------------------------------------------------------------ wrong bus

    @Test
    void duckingTheWrongBusIsCaughtByAudioWhenUiAndEngineStateAgree() throws Exception {
        Scenario negative = ScenarioParser.parse(NEGATIVE_SCENARIOS.resolve(ALL_BACKING_NEGATIVE));
        RunReport report = runOnApplication(negative, null);

        assertEquals(RunReport.FAILED, report.result());
        assertEquals("rest-intact", report.failedStep());
        assertEquals("assertion_failed", report.failureCode());
        assertEquals(List.of("model.right"), report.failure().get("failingTaps"),
                "only the pad on the Model Send moved");

        // Everything before the audio check agreed with itself and passed.
        for (String earlier : List.of("engine-all", "ui-all", "ui-held", "engine-held", "drums-ducked")) {
            assertEquals(true, report.step(earlier).get("ok"), earlier);
        }
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> taps =
                (Map<String, Map<String, Object>>) report.failure().get("taps");
        assertEquals(-12.0, ((Number) taps.get("model.right").get("changeDb")).doubleValue(), 0.01);
        assertEquals(true, taps.get("monitor.left").get("bitExact"), "the Room Monitor is untouched");
        assertEquals(true, taps.get("monitor.right").get("bitExact"));
        assertNull(report.step("release"), "the run stopped at the failure");
    }

    @Test
    void theHoldIsStillReleasedThroughTheUiAfterThatFailure() throws Exception {
        Scenario negative = ScenarioParser.parse(NEGATIVE_SCENARIOS.resolve(ALL_BACKING_NEGATIVE));
        boolean[] heldAfter = {true};
        RunReport report = runOnApplication(negative, fixture -> {
            try {
                SwingUtilities.invokeAndWait(
                        () -> heldAfter[0] = fixture.runtime().studioMixerTab().isGiveMeSpaceHeld());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertEquals("rest-intact", report.failedStep(), "cleanup did not replace the original failure");
        assertFalse(report.cleanup().isEmpty());
        assertFalse(heldAfter[0], "the panel's own hold flag is clear, so the release went through its listener");
        assertEquals(true, ((Map<?, ?>) report.atFailure().get("state")).get("mixer.space.held"));
        assertTrue(report.failureImage() != null, "the application was painted at the moment of failure");
    }

    // ------------------------------------------------------------------ no audio

    @Test
    void withoutTheFixtureTheRunFailsAtTheSilenceCheckNotLater() throws Exception {
        RunReport report = runOnApplication(scenarioWithoutSetup(GIVE_ME_SPACE), null);
        assertEquals("audible", report.failedStep());
        assertEquals("assertion_failed", report.failureCode());
        assertEquals(List.of("model.left", "model.right", "monitor.left", "monitor.right"),
                report.failure().get("failingTaps"));
        assertNull(report.step("press"), "nothing was pressed on a silent mixer");
    }

    // ------------------------------------------------------------------ harnesses

    private RunReport runOnApplication(Scenario scenario, Consumer<DriveSimFixture> afterRun) throws Exception {
        Path simRoot = tempDir.resolve("sim-" + System.nanoTime());
        try (DriveSimFixture fixture = DriveSimFixture.assemble(simRoot, false, false);
             DriveEngine engine = fixture.newEngine(FIXTURES, null)) {
            RunReport report = engine.run(scenario, Map.of());
            if (afterRun != null) {
                afterRun.accept(fixture);
            }
            return report;
        }
    }

    private RunReport runOnDecoy(Scenario scenario) throws Exception {
        MixEngine decoy = new MixEngine();
        MixEngine observed = new MixEngine();
        StudioMixerTabPanel[] panelHolder = new StudioMixerTabPanel[1];
        JTabbedPane[] tabsHolder = new JTabbedPane[1];
        SwingUtilities.invokeAndWait(() -> {
            AudioOutputBackend noDevices = new NoDevicesBackend();
            StudioMixerTabPanel panel = new StudioMixerTabPanel(decoy, noDevices, noDevices, tempDir,
                    new LivePcmStreamRing(), new LivePcmStreamRing(), new LivePcmStreamRing(),
                    on -> { }, on -> { }, () -> { }, false);
            JTabbedPane tabs = new JTabbedPane();
            DriveIds.tag(tabs, "studio.tabs");
            tabs.addTab("Elsewhere", DriveIds.tagOption(new JPanel(), "performance"));
            tabs.addTab("Mixer", DriveIds.tagOption(panel, "mixer"));
            panelHolder[0] = panel;
            tabsHolder[0] = tabs;
        });
        StudioMixerTabPanel panel = panelHolder[0];

        // The fixture reaches both engines, so the measured one has real audio to be wrong about.
        MixerDriveAdapter adapter = new MixerDriveAdapter(panel, observed, true) {
            @Override
            protected void loadSource(SimulatedAudioSources.Kind kind, BusId bus) {
                super.loadSource(kind, bus);
                observed.setSource(SimulatedAudioSources.makeBuffer(kind), bus, true);
                observed.play(bus);
            }
        };
        try (DriveEngine engine = new DriveEngine(new DriveEngine.Config()
                .roots(List.of(tabsHolder[0]))
                .adapters(List.of(adapter))
                .fixturesDir(FIXTURES)
                .modalProbe(target -> null))) {
            return engine.run(scenario, Map.of());
        } finally {
            SwingUtilities.invokeAndWait(panel::close);
        }
    }

    /** An output backend with no devices, so the panel can be built without touching audio hardware. */
    private static final class NoDevicesBackend implements AudioOutputBackend {
        @Override
        public List<AudioOutputDevice> availableOutputDevices() {
            return List.of();
        }

        @Override
        public void startOutput(String deviceId, MixEngine engine, Consumer<String> onUnexpectedDisconnect)
                throws IOException {
            throw new IOException("No audio devices exist in this test");
        }

        @Override
        public void stopOutput() {
        }

        @Override
        public boolean isRunningHardwareOutput() {
            return false;
        }

        @Override
        public String activeDeviceId() {
            return null;
        }
    }
}
