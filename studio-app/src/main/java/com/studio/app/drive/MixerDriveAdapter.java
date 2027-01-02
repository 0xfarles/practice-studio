package com.studio.app.drive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.studio.drive.DriveAdapter;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.audio.AudioProbe;
import com.studio.mixer.BusDescriptor;
import com.studio.mixer.BusId;
import com.studio.mixer.MixEngine;
import com.studio.mixer.MixerTelemetrySnapshot;
import com.studio.mixer.SimulatedAudioSources;
import com.studio.mixer.StripTelemetry;
import com.studio.mixer.ui.StudioMixerTabPanel;

/**
 * Connects the mixer to Drive: engine state for assertions, the audio clock and output PCM in
 * simulator mode, and the mixer's fixture setup operation.
 *
 * <p>Only a panel assembled with offline stub outputs and no preview clock is eligible.
 */
public class MixerDriveAdapter implements DriveAdapter {

    /** Loads one of the built-in deterministic sources onto a bus and starts it. */
    public static final String SETUP_SOURCE = "setup.mixer.source";

    public static final String TAP_MODEL_LEFT = "model.left";
    public static final String TAP_MODEL_RIGHT = "model.right";
    public static final String TAP_MONITOR_LEFT = "monitor.left";
    public static final String TAP_MONITOR_RIGHT = "monitor.right";

    private final StudioMixerTabPanel panel;
    private final MixEngine observedEngine;
    private final AudioProbe probe;
    private final boolean observeOnly;

    private long origin;
    private final Set<BusId> loaded = java.util.EnumSet.noneOf(BusId.class);

    MixerDriveAdapter(StudioMixerTabPanel panel) {
        this(panel, false);
    }

    static MixerDriveAdapter observeOnly(StudioMixerTabPanel panel) {
        return new MixerDriveAdapter(panel, true);
    }

    private MixerDriveAdapter(StudioMixerTabPanel panel, boolean observeOnly) {
        this.panel = panel;
        this.observedEngine = panel.engine();
        this.observeOnly = observeOnly;
        requireOffline();
        panel.enableManualHoldDelivery();
        this.probe = observeOnly ? null : new OfflineProbe();
    }

    private void requireOffline() {
        if (!panel.isOfflineSimulation() || panel.outputSession().isArmed() || panel.monitorSession().isArmed()) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Mixer has no exclusive simulation clock");
        }
    }

    @Override
    public void resetFixture() {
        if (observeOnly) {
            loaded.clear();
            for (BusId bus : BusId.values()) {
                panel.clearBusSource(bus);
                observedEngine.stop(bus, true);
            }
            panel.refreshTelemetryUi();
            return;
        }
        requireOffline();
        if (panel.isGiveMeSpaceHeld()) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Release physical input before loading a fixture");
        }
        loaded.clear();
        var engine = observedEngine;
        panel.refreshTelemetryUi();
        panel.resetSimulationControls();
        for (BusId bus : BusId.values()) {
            panel.clearBusSource(bus);
            engine.stop(bus, true);
            engine.setLooping(true, bus);
            engine.setBusTrimDb(0, bus, true);
            engine.setBusMuted(false, bus, true);
            engine.setBusSoloed(false, bus, true);
            engine.setBusMonitorTrimDb(0, bus, true);
            engine.setBusMonitorMuted(bus.descriptor().defaultMonitorMuted(), bus, true);
            engine.setModelBusProcessor(bus, null);
            engine.setMonitorBusProcessor(bus, null);
        }
        engine.setMasterMuted(false, true);
        engine.setMasterTrimDb(0, true);
        engine.setMonitorMasterMuted(false, true);
        engine.setMonitorMasterTrimDb(-6, true);
        engine.setGiveMeSpaceHeld(false);
        engine.setGiveMeSpaceCustomBusMask(0);
        engine.setGiveMeSpaceTarget(com.studio.mixer.GiveMeSpaceTarget.DRUMS_ONLY);
        engine.configureGiveMeSpace(-12.0, 0.5, 1.0);
        engine.updateMusicalClock(0, 120, false);
        panel.refreshTelemetryUi();
        // Release from any previous depth in silence, before starting the new source clock.
        if (engine.latestTelemetry().giveMeSpaceCurrentOffsetDb() != 0) {
            engine.renderOffline(engine.sampleRate());
        }
        engine.clearOverloadLatch();
        engine.clearMonitorOverloadLatch();
        engine.resetMeasurementWindows();
        panel.refreshTelemetryUi();
        origin = engine.latestTelemetry().totalRenderedFrames();
    }

    @Override
    public void validateFixture() {
        if (observeOnly) {
            return;
        }
        requireOffline();
        var t = observedEngine.latestTelemetry();
        if (t.masterMuted() || t.monitorMasterMuted() || t.masterTrimDb() != 0 || t.monitorMasterTrimDb() != -6
                || t.giveMeSpaceHeld() || t.giveMeSpaceCurrentOffsetDb() != 0 || t.giveMeSpaceTargetOffsetDb() != -12
                || t.giveMeSpaceAttackSeconds() != 0.5 || t.giveMeSpaceReleaseSeconds() != 1
                || t.giveMeSpaceTarget() != com.studio.mixer.GiveMeSpaceTarget.DRUMS_ONLY) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "Unexpected mixer baseline");
        }
        for (BusId bus : BusId.values()) {
            var strip = t.bus(bus);
            if (strip.playing() != loaded.contains(bus) || (strip.frameCount() > 0) != loaded.contains(bus)
                    || strip.playheadFrame() != 0 || !strip.looping() || strip.liveStreamMode()
                    || strip.trimDb() != 0 || strip.monitorTrimDb() != 0 || strip.muted() || strip.soloed()
                    || strip.monitorMuted() != bus.descriptor().defaultMonitorMuted()) {
                throw new DriveException(DriveError.FIXTURE_MISMATCH, "Unexpected baseline on " + bus.id());
            }
        }
    }

    @Override
    public String namespace() {
        return "mixer";
    }

    @Override
    public Map<String, Object> observe() {
        MixerTelemetrySnapshot t = observedEngine.latestTelemetry();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("mixer.space.held", t.giveMeSpaceHeld());
        state.put("mixer.space.target", t.giveMeSpaceTarget().name());
        state.put("mixer.space.targetBuses", busIds(t.giveMeSpaceTargetBusMask()));
        state.put("mixer.space.depthDb", round(t.giveMeSpaceTargetOffsetDb()));
        state.put("mixer.space.currentOffsetDb", round(t.giveMeSpaceCurrentOffsetDb()));
        state.put("mixer.space.attackMs", round(t.giveMeSpaceAttackSeconds() * 1000.0));
        state.put("mixer.space.releaseMs", round(t.giveMeSpaceReleaseSeconds() * 1000.0));
        state.put("mixer.clock.frames", t.totalRenderedFrames() - origin);
        state.put("mixer.master.muted", t.masterMuted());
        List<BusDescriptor> topology = observedEngine.topology();
        for (int i = 0; i < topology.size(); i++) {
            StripTelemetry bus = t.bus(i);
            String prefix = "mixer.bus." + topology.get(i).id() + ".";
            state.put(prefix + "playing", bus.playing());
            state.put(prefix + "muted", bus.muted());
            state.put(prefix + "soloed", bus.soloed());
            state.put(prefix + "trimDb", round(bus.trimDb()));
            state.put(prefix + "targetedBySpace", bus.targetedByGiveMeSpace());
            state.put(prefix + "monitorMuted", bus.monitorMuted());
        }
        state.put("mixer.output.armed", panel.outputSession().isArmed());
        state.put("mixer.monitor.armed", panel.monitorSession().isArmed());
        return state;
    }

    @Override
    public AudioProbe audioProbe() {
        return probe;
    }

    @Override
    public Map<String, Set<String>> setupOps() {
        return Map.of(SETUP_SOURCE, Set.of("bus", "kind"));
    }

    @Override
    public void applySetup(String op, Map<String, Object> args) {
        if (!SETUP_SOURCE.equals(op)) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "Unsupported setup operation: " + op);
        }
        BusId bus = busNamed(String.valueOf(args.get("bus")));
        if (!loaded.add(bus)) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "Duplicate source for " + bus.id());
        }
        loadSource(kindNamed(String.valueOf(args.get("kind"))), bus);
    }

    /**
     * Loads a built-in source onto a bus and starts it. The default goes through the panel, as
     * its own "Sources" menu does. Overridable so a test can also feed a separately observed engine.
     */
    protected void loadSource(SimulatedAudioSources.Kind kind, BusId bus) {
        panel.loadSimulatedSource(kind, bus, true);
    }

    @Override
    public void afterAdvance() {
        panel.refreshTelemetryUi();
    }

    @Override
    public boolean releaseConfirmed(String targetId) {
        if (!"mixer.space.hold".equals(targetId)) return true;
        requireOffline();
        return !panel.isAutomatedHoldActive() && panel.confirmOfflineHold();
    }

    @Override
    public boolean releaseOrphanedHold(String targetId) {
        if (!"mixer.space.hold".equals(targetId)) {
            return false;
        }
        requireOffline();
        panel.releaseAutomatedHold();
        return !panel.isAutomatedHoldActive() && panel.confirmOfflineHold();
    }

    private List<String> busIds(long mask) {
        List<String> ids = new ArrayList<>();
        List<BusDescriptor> topology = observedEngine.topology();
        for (int i = 0; i < topology.size(); i++) {
            if (((mask >>> i) & 1L) != 0L) {
                ids.add(topology.get(i).id());
            }
        }
        return ids;
    }

    private static BusId busNamed(String id) {
        for (BusId bus : BusId.values()) {
            if (bus.id().equals(id)) {
                return bus;
            }
        }
        List<String> known = new ArrayList<>();
        for (BusId bus : BusId.values()) {
            known.add(bus.id());
        }
        throw new DriveException(DriveError.INVALID_VALUE, "Unknown bus '" + id + "'", Map.of("buses", known));
    }

    private static SimulatedAudioSources.Kind kindNamed(String name) {
        try {
            return SimulatedAudioSources.Kind.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            List<String> known = new ArrayList<>();
            for (SimulatedAudioSources.Kind kind : SimulatedAudioSources.Kind.values()) {
                known.add(kind.name());
            }
            throw new DriveException(DriveError.INVALID_VALUE, "Unknown source kind '" + name + "'",
                    Map.of("kinds", known));
        }
    }

    private static double round(double value) {
        return Math.rint(value * 10_000.0) / 10_000.0;
    }

    /** The engine's deterministic offline render, used as a manual clock. */
    private final class OfflineProbe implements AudioProbe {

        @Override
        public int sampleRate() {
            return observedEngine.sampleRate();
        }

        @Override
        public List<String> taps() {
            return List.of(TAP_MODEL_LEFT, TAP_MODEL_RIGHT, TAP_MONITOR_LEFT, TAP_MONITOR_RIGHT);
        }

        @Override
        public long framePosition() {
            return observedEngine.latestTelemetry().totalRenderedFrames() - origin;
        }

        @Override
        public Map<String, float[]> advance(int frames) {
            requireOffline();
            MixEngine.OfflineRenderResult rendered = observedEngine.renderOffline(frames);
            Map<String, float[]> taps = new LinkedHashMap<>();
            taps.put(TAP_MODEL_LEFT, rendered.left());
            taps.put(TAP_MODEL_RIGHT, rendered.right());
            taps.put(TAP_MONITOR_LEFT, rendered.monitorLeft());
            taps.put(TAP_MONITOR_RIGHT, rendered.monitorRight());
            return taps;
        }
    }
}
