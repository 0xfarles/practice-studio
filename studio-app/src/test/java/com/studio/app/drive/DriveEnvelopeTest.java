package com.studio.app.drive;

import static com.studio.app.drive.DriveTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.studio.drive.DriveEngine;
import com.studio.drive.audio.AudioProbe;
import com.studio.drive.scenario.RunReport;
import com.studio.mixer.ui.StudioMixerTabPanel;

/** Faults affect the actual mixer configuration or returned samples. UI and assertion code are untouched. */
class DriveEnvelopeTest {
    @TempDir Path dir;

    enum Fault { ATTACK_DROP, RELEASE_DROP, POLARITY, SILENT_MONITOR, FAST_ATTACK, FAST_RELEASE, TAIL, PAUSE }

    @Test void dropoutDuringAttack() throws Exception { rejects(Fault.ATTACK_DROP, "attack-intact"); }
    @Test void dropoutDuringRelease() throws Exception { rejects(Fault.RELEASE_DROP, "release-intact"); }
    @Test void polarityDespiteCorrectLevel() throws Exception { rejects(Fault.POLARITY, "held-gain"); }
    @Test void silentMonitor() throws Exception { rejects(Fault.SILENT_MONITOR, "audible"); }
    @Test void wrongAttackDuration() throws Exception { rejects(Fault.FAST_ATTACK, "attack-gain"); }
    @Test void wrongReleaseDuration() throws Exception { rejects(Fault.FAST_RELEASE, "release-gain"); }
    @Test void tailIsChecked() throws Exception { rejects(Fault.TAIL, "tail-intact"); }
    @Test void singleSampleDiscontinuity() throws Exception { rejects(Fault.PAUSE, "attack-gain"); }

    private void rejects(Fault fault, String expected) throws Exception {
        try (var sim = DriveSimFixture.assemble(dir.resolve("sim"), false, true)) {
            var mixer = sim.runtime().studioMixerTab();
            var adapter = new MixerDriveAdapter(mixer) {
                @Override public AudioProbe audioProbe() {
                    return new FaultProbe(super.audioProbe(), mixer, fault);
                }
            };
            try (var engine = new DriveEngine(new DriveEngine.Config().roots(List.of(sim.offscreenTabs()))
                    .adapters(List.of(adapter)).fixturesDir(FIXTURES))) {
                for (String file : List.of(GIVE_ME_SPACE_DEPTH, GIVE_ME_SPACE)) {
                    RunReport result = engine.run(scenario(file), Map.of());
                    assertEquals(expected, result.failedStep(), () -> file + " " + result.failure());
                    assertEquals("assertion_failed", result.failureCode());
                    assertEquals(List.of(), engine.status().get("holds"));
                }
            }
        }
    }

    private record FaultProbe(AudioProbe delegate, StudioMixerTabPanel panel, Fault fault) implements AudioProbe {
        public int sampleRate() { return delegate.sampleRate(); }
        public List<String> taps() { return delegate.taps(); }
        public long framePosition() { return delegate.framePosition(); }

        public Map<String, float[]> advance(int frames) {
            long start = framePosition();
            if (fault == Fault.FAST_ATTACK && start == 96000) panel.engine().configureGiveMeSpace(null, 0.05, null);
            if (fault == Fault.FAST_RELEASE && start == 192000) panel.engine().configureGiveMeSpace(null, null, 0.1);
            var taps = delegate.advance(frames);
            if (fault == Fault.SILENT_MONITOR) Arrays.fill(taps.get("monitor.left"), 0);
            for (int i = 0; i < frames; i++) {
                long frame = start + i;
                if ((fault == Fault.ATTACK_DROP && frame >= 96000 && frame < 100800)
                        || (fault == Fault.RELEASE_DROP && frame >= 192000 && frame < 196800)) {
                    taps.get("monitor.left")[i] = 0;
                }
                if (fault == Fault.POLARITY && frame >= 144000 && frame < 192000) taps.get("model.left")[i] *= -1;
                if (fault == Fault.PAUSE && frame == 107999) taps.get("model.left")[i] = 0;
                if (fault == Fault.TAIL && frame == 252001) taps.get("model.right")[i] = 0;
            }
            return taps;
        }
    }
}
