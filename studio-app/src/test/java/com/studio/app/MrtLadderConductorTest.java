package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.javabot.cp.api.FakeChordPulseApi;
import com.mrt3.control.api.FakeMrtApi;
import com.mrt3.control.api.MrtDriver;
import com.mrt3.control.glide.GlideConfig;
import com.mrt3.control.glide.GlideEngine;
import com.mrt3.control.model.MrtRole;
import com.mrt3.control.preset.LadderRung;
import com.mrt3.control.preset.PresetLadder;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.HarmonicBridgeService;

class MrtLadderConductorTest {

    private static PresetLadder spafford4RungLadder() {
        return new PresetLadder(
                1,
                "spafford26_ghostbusters_funk",
                "Spafford: Ghostbusters (Funk Ladder)",
                "4-rung Accomp-Only funk dynamic arc",
                List.of(
                        new LadderRung("quiet", "Clav", "Slinky", "sp_clav_01", 0.16, 0),
                        new LadderRung("groove", "Funk", "Pocket", "sp_funk_02", 0.45, 5),
                        new LadderRung("build", "Disco", "Drive", "sp_disco_03", 0.72, 10),
                        new LadderRung("peak", "Peak", "Hose", "sp_peak_04", 0.96, 15)
                ),
                List.of()
        );
    }

    private static PresetLadder cotter3RungLadder() {
        return new PresetLadder(
                1,
                "cotter26_gain_3rung",
                "Goose Cotter: 3-Rung Gain Ladder",
                "-12/-6/0 dB gain ladder",
                List.of(
                        new LadderRung("quiet", "Low", "-12 dB", "gt_low", 0.20, 0),
                        new LadderRung("groove", "Mid", "-6 dB", "gt_mid", 0.55, 7),
                        new LadderRung("peak", "Hot", "0 dB", "gt_hot", 0.92, 14)
                ),
                List.of()
        );
    }

    @Test
    void fiveTierRungResolverHandlesIdsLabelsNumericAndCrossLadderEnergy() {
        PresetLadder sp4 = spafford4RungLadder();
        PresetLadder c3 = cotter3RungLadder();

        // Tier 1: exact presetId
        assertEquals(2, MrtLadderConductor.resolveRungIndex(sp4, "sp_disco_03", null));
        // Tier 2: exact semantic id
        assertEquals(0, MrtLadderConductor.resolveRungIndex(sp4, "quiet", null));
        assertEquals(3, MrtLadderConductor.resolveRungIndex(sp4, "PEAK", null));
        // Tier 3: exact artistic label
        assertEquals(0, MrtLadderConductor.resolveRungIndex(sp4, "Clav", null));
        assertEquals(2, MrtLadderConductor.resolveRungIndex(sp4, "Disco", null));
        // Tier 4: 1-based numeric index
        assertEquals(1, MrtLadderConductor.resolveRungIndex(sp4, "2", null));
        // Tier 5: cross-ladder energy fallback ("build" doesn't exist on 3-rung Cotter ladder, energy=0.68 -> Mid)
        assertEquals(1, MrtLadderConductor.resolveRungIndex(c3, "build", 0.68));
        assertEquals(2, MrtLadderConductor.resolveRungIndex(c3, "Disco", 0.85));
        // Unbound section -> -1 (no-op)
        assertEquals(-1, MrtLadderConductor.resolveRungIndex(sp4, "", null));
        assertEquals(-1, MrtLadderConductor.resolveRungIndex(null, "peak", 0.95));
    }

    @Test
    void preSwellOnFiresOnQueueAndSkipsDuplicateOnBeat1WhilePreSwellOffWaitsForBeat1() {
        FakeMrtApi fakeApi = new FakeMrtApi();
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        MrtDriver driver = new MrtDriver(fakeApi, Runnable::run);
        GlideEngine glide = new GlideEngine(
                driver, () -> Set.of(MrtRole.BASS, MrtRole.DRUMS, MrtRole.OTHER), Runnable::run);
        glide.setConfig(GlideConfig.DEFAULT.withSmoothTransitions(false));
        glide.setLadder(spafford4RungLadder());

        try (MrtLadderConductor conductor = new MrtLadderConductor(glide, driver, bus)) {
            JamSectionSummary peakSection = new JamSectionSummary(
                    "bliss_peak", "Bliss Peak", "Hose!", "Bb", "Major", 4, 106, "peak", 0.95, "Bbmaj7 · Eb · F");
            JamSectionSummary quietSection = new JamSectionSummary(
                    "space_reset", "Space Reset", "Open space", "E", "Dorian", 4, 106, "Clav", 0.16, "Em7 · D");

            // 1. Pre-Swell ON: fires on SectionQueuedEvent, does NOT double-fire on SectionChangedEvent
            bus.publish(new StudioEvent.SectionQueuedEvent(0, 2, peakSection, 6.0, true, 1L));
            driver.awaitIdle();
            assertEquals(1, fakeApi.recordedCalls().size());
            assertTrue(fakeApi.recordedCalls().get(0).startsWith("preset:sp_peak_04"),
                    "Expected sp_peak_04 dispatch, got " + fakeApi.recordedCalls());

            bus.publish(new StudioEvent.SectionChangedEvent(0, 2, peakSection, false, true, 2L));
            driver.awaitIdle();
            assertEquals(1, fakeApi.recordedCalls().size(),
                    "Must not double-fire preset when preSwellAlreadyFired=true");

            // 2. Pre-Swell OFF: ignores SectionQueuedEvent, fires on Beat-1 SectionChangedEvent
            bus.publish(new StudioEvent.SectionQueuedEvent(2, 3, quietSection, 4.0, false, 3L));
            driver.awaitIdle();
            assertEquals(1, fakeApi.recordedCalls().size(), "Pre-Swell OFF must wait until Beat 1");

            bus.publish(new StudioEvent.SectionChangedEvent(2, 3, quietSection, false, false, 4L));
            driver.awaitIdle();
            assertEquals(2, fakeApi.recordedCalls().size());
            assertTrue(fakeApi.recordedCalls().get(1).startsWith("preset:sp_clav_01"));

            // 3. Context summary includes live ladder, rung labels, tempo, and Ghost Anchor state
            HarmonicBridgeService harmonic = new HarmonicBridgeService(
                    new FakeChordPulseApi(), bus, Runnable::run, System::nanoTime,
                    0L, false, false, 120L, true, 0.70, true);
            try {
                String ctx = conductor.buildStudioContext(harmonic);
                assertTrue(ctx.contains("Spafford: Ghostbusters (Funk Ladder)"));
                assertTrue(ctx.contains("label=\"Clav\""));
                assertTrue(ctx.contains("label=\"Disco\""));
                assertTrue(ctx.contains("Ghost Anchor: ON"));
                assertTrue(ctx.contains("Pre-Swell on Queue: ON"));
            } finally {
                harmonic.close();
            }
        } finally {
            glide.close();
            driver.close();
            bus.close();
        }
    }

    /** B7 (Review 2): Manual roulette / console-preset takeovers younger than 20s outrank automatic section pushes. */
    @Test
    void manualRouletteAndConsolePresetTakeoversOutrankAutomaticSectionPushes() {
        FakeMrtApi fakeApi = new FakeMrtApi();
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        MrtDriver driver = new MrtDriver(fakeApi, Runnable::run);
        GlideEngine glide = new GlideEngine(
                driver, () -> Set.of(MrtRole.BASS, MrtRole.DRUMS, MrtRole.OTHER), Runnable::run);
        glide.setConfig(GlideConfig.DEFAULT.withSmoothTransitions(false));
        glide.setLadder(spafford4RungLadder());

        double[] clockSec = { 100.0 };
        try (MrtLadderConductor conductor = new MrtLadderConductor(glide, driver, bus, null, () -> clockSec[0])) {
            JamSectionSummary peakSection = new JamSectionSummary(
                    "bliss_peak", "Bliss Peak", "Hose!", "Bb", "Major", 4, 106, "peak", 0.95, "Bbmaj7 · Eb · F");

            // 1. Simulate a live roulette takeover on the bridge at t=100.0s, then poll status
            fakeApi.selectPreset("roulette_live", null, true, "roulette", null);
            driver.submit(com.mrt3.control.api.MrtApi::status);
            driver.awaitIdle();
            int callsBefore = fakeApi.recordedCalls().size();

            // At t=119.5s (19.5s < 20s): automatic Beat-1 section change MUST skip
            clockSec[0] = 119.5;
            bus.publish(new StudioEvent.SectionChangedEvent(0, 2, peakSection, false, false, 10L));
            driver.awaitIdle();
            assertEquals(callsBefore, fakeApi.recordedCalls().size(),
                    "Automatic section push must be skipped while bridge prompt_owner is 'roulette' (< 20s)");

            // At t=120.1s (20.1s >= 20s): manual hold expired -> automatic Beat-1 section push resumes!
            clockSec[0] = 120.1;
            bus.publish(new StudioEvent.SectionChangedEvent(0, 2, peakSection, false, false, 11L));
            driver.awaitIdle();
            assertEquals(callsBefore + 1, fakeApi.recordedCalls().size(),
                    "Automatic section push must resume once 20s manual priority window expires");
            assertTrue(fakeApi.recordedCalls().get(callsBefore).startsWith("preset:sp_peak_04"));

            // 2. console-preset takeover at t=130.0s -> automatic pre-swell skips while < 20s
            clockSec[0] = 130.0;
            fakeApi.selectPreset("sp_clav_01", null, true, "console-preset", null);
            driver.submit(com.mrt3.control.api.MrtApi::status);
            driver.awaitIdle();
            int callsBefore2 = fakeApi.recordedCalls().size();

            clockSec[0] = 135.0;
            bus.publish(new StudioEvent.SectionQueuedEvent(0, 2, peakSection, 4.0, true, 12L));
            driver.awaitIdle();
            assertEquals(callsBefore2, fakeApi.recordedCalls().size(),
                    "Automatic pre-swell must be skipped while bridge prompt_owner is 'console-preset' (< 20s)");

            // 3. Non-manual takeover (e.g. 'restore') does NOT block automatic section pushes
            clockSec[0] = 136.0;
            fakeApi.selectPreset("sp_funk_02", null, true, "restore", null);
            driver.submit(com.mrt3.control.api.MrtApi::status);
            driver.awaitIdle();
            int callsBefore3 = fakeApi.recordedCalls().size();

            clockSec[0] = 137.0;
            bus.publish(new StudioEvent.SectionChangedEvent(0, 2, peakSection, false, false, 13L));
            driver.awaitIdle();
            assertEquals(callsBefore3 + 1, fakeApi.recordedCalls().size(),
                    "Non-manual prompt_owner ('restore') must not block automatic section pushes");
        } finally {
            glide.close();
            driver.close();
            bus.close();
        }
    }

    /** Phase A: fm9-footswitch arms an immediate local 20s takeover hold surviving stale bridge replies. */
    @Test
    void fm9FootswitchRungJumpArmsImmediate20sTakeoverHoldBlockingPreSwellAndBeat1() {
        FakeMrtApi fakeApi = new FakeMrtApi();
        StudioEventBus bus = new StudioEventBus(Runnable::run);
        MrtDriver driver = new MrtDriver(fakeApi, Runnable::run);
        GlideEngine glide = new GlideEngine(
                driver, () -> Set.of(MrtRole.BASS, MrtRole.DRUMS, MrtRole.OTHER), Runnable::run);
        glide.setConfig(GlideConfig.DEFAULT.withSmoothTransitions(false));
        glide.setLadder(spafford4RungLadder());

        double[] clockSec = { 200.0 };
        try (MrtLadderConductor conductor = new MrtLadderConductor(glide, driver, bus, null, () -> clockSec[0])) {
            // Seed an initial bridge status with an older owner
            fakeApi.selectPreset("sp_clav_01", null, true, "conductor", null);
            driver.submit(com.mrt3.control.api.MrtApi::status);
            driver.awaitIdle();

            // Physical FM9 footswitch jumps to "peak" (index 3)
            int idx = conductor.applyFootswitchRung("peak");
            assertEquals(3, idx);
            driver.awaitIdle();
            int callsAfterStomp = fakeApi.recordedCalls().size();
            assertTrue(fakeApi.recordedCalls().get(callsAfterStomp - 1).startsWith("preset:sp_peak_04"));

            JamSectionSummary quietSection = new JamSectionSummary(
                    "space_reset", "Space Reset", "Open space", "E", "Dorian", 4, 106, "quiet", 0.16, "Em7 · D");

            // At t=205s (5s < 20s): BOTH Pre-Swell on Queue AND Beat-1 SectionChanged MUST yield!
            clockSec[0] = 205.0;
            bus.publish(new StudioEvent.SectionQueuedEvent(0, 1, quietSection, 4.0, true, 1L));
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, quietSection, false, false, 2L));
            driver.awaitIdle();
            assertEquals(callsAfterStomp, fakeApi.recordedCalls().size(),
                    "fm9-footswitch 20s hold must block automatic section pushes");

            // At t=220.5s (> 20s): hold expired -> automatic section pushes resume!
            clockSec[0] = 220.5;
            bus.publish(new StudioEvent.SectionChangedEvent(0, 1, quietSection, false, false, 3L));
            driver.awaitIdle();
            assertEquals(callsAfterStomp + 1, fakeApi.recordedCalls().size(),
                    "Automatic section pushes must resume after 20s fm9-footswitch hold expires");
        } finally {
            glide.close();
            driver.close();
            bus.close();
        }
    }
}
