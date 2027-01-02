package com.studio.app.drive;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.javabot.cp.api.FakeChordPulseApi;
import com.studio.app.GrooveLabTabPanel;
import com.studio.app.StudioApp.StudioRuntime;
import com.studio.drive.DriveAdapter;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * Connects Groove Lab and harmonic transport ownership to Drive on the wall clock.
 *
 * <p>Supplies no {@code AudioProbe}: Groove Lab's live bed and fake PCM sink run on wall-clock
 * threads, so Groove scenarios declare {@code clock: wall} and wait on observable state/UI
 * predicates with bounded timeouts.
 */
final class GrooveDriveAdapter implements DriveAdapter {

    static final String SETUP_KIT = "setup.groove.kit";
    static final String SETUP_CHORDPULSE = "setup.groove.chordPulse";

    private final StudioRuntime runtime;
    private final FakeChordPulseApi fakeChordPulse;
    private final Path simRoot;

    GrooveDriveAdapter(DriveSimFixture sim) {
        this.runtime = sim.runtime();
        this.fakeChordPulse = sim.fakeChordPulse();
        this.simRoot = sim.root();
    }

    @Override
    public String namespace() {
        return "groove";
    }

    @Override
    public Map<String, Object> observe() {
        GrooveLabTabPanel groove = runtime.grooveLabTab();
        var coordinator = runtime.coordinator();
        var looper = runtime.realLooper();
        boolean realLoopsActive = coordinator.isRealLoopsActive();
        boolean grooveActive = realLoopsActive && looper.isLiveBed();
        boolean groovePlaying = grooveActive && looper.isPlaying();
        boolean cpPlaying = fakeChordPulse != null && fakeChordPulse.status().isPlaying();

        String owner = grooveActive ? "groove" : (realLoopsActive ? "real_loops" : "chordpulse");
        String kitState = groove.kitState().name().toLowerCase(Locale.ROOT);

        Map<String, Object> state = new LinkedHashMap<>();
        state.put("groove.kit.state", kitState);
        state.put("groove.kit.ready", groove.kitState() == GrooveLabTabPanel.KitState.READY);
        state.put("groove.active", grooveActive);
        state.put("groove.playing", groovePlaying);
        state.put("groove.monitor.muted", looper.isMonitorMuted());
        state.put("groove.route", groove.routeText());
        state.put("transport.owner", owner);
        state.put("transport.chordpulse.playing", cpPlaying);
        state.put("transport.realLoops.playing", looper.isPlaying());
        String displayedChord = runtime.performancePanel().heroPanel().displayedSymbol();
        state.put("performance.chord", displayedChord == null ? "" : displayedChord);
        return state;
    }

    @Override
    public Map<String, Set<String>> setupOps() {
        return Map.of(
                SETUP_KIT, Set.of("present"),
                SETUP_CHORDPULSE, Set.of("playing"));
    }

    @Override
    public void resetFixture() {
        var coordinator = runtime.coordinator();
        var looper = runtime.realLooper();
        if (looper.isPlaying()) {
            looper.stop();
        }
        if (looper.isMonitorMuted()) {
            looper.toggleMonitorMuted();
        }
        if (coordinator.isRealLoopsActive()) {
            coordinator.activateChordPulse();
        }
        if (fakeChordPulse != null && fakeChordPulse.status().isPlaying()) {
            coordinator.chordPulse().stop();
            coordinator.awaitChordPulseIdle();
        }
        runtime.grooveLabTab().refreshTransportUi();
    }

    @Override
    public void applySetup(String op, Map<String, Object> args) {
        switch (op) {
            case SETUP_KIT -> {
                boolean present = requireBoolean(args, "present");
                try {
                    if (present) {
                        DriveSimFixture.writeSyntheticGrooveKit(simRoot);
                    } else {
                        DriveSimFixture.clearSyntheticGrooveKit(simRoot);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to stage synthetic Groove Lab kit", e);
                }
                runtime.grooveLabTab().reloadKit();
            }
            case SETUP_CHORDPULSE -> {
                boolean playing = requireBoolean(args, "playing");
                if (playing) {
                    runtime.jamDeckTab().pushCurrentVampToChordPulse(true);
                } else {
                    runtime.coordinator().activateChordPulse();
                    runtime.coordinator().chordPulse().stop();
                }
                runtime.coordinator().awaitChordPulseIdle();
                runtime.grooveLabTab().refreshTransportUi();
            }
            default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unsupported setup operation: " + op);
        }
    }

    private static boolean requireBoolean(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val instanceof Boolean b) {
            return b;
        }
        throw new DriveException(DriveError.INVALID_VALUE, "'" + key + "' must be a boolean");
    }
}
