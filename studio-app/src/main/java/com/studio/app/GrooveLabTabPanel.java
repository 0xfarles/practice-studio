package com.studio.app;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import javax.swing.Timer;

import com.mrt3.guide.GrooveEngine;
import com.mrt3.guide.GroovePanel;
import com.studio.events.StudioSessionGate;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LiveBed;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopChordParser;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.StemMixMode;

/** The tab owns the editor. Studio owns transport, routing and both output devices. */
public final class GrooveLabTabPanel extends JPanel implements AutoCloseable {
    public enum KitState { LOADING, READY, MISSING }

    public static final String MISSING_KIT_MESSAGE =
            "Build the Groove Lab kit in mrt3-goose, then reopen Studio.";

    private final StudioHarmonicCoordinator coordinator;
    private final Path kit;
    private final boolean simulator;
    private final GroovePanel.PromptGlide glide;
    private final JButton play = new JButton("Play in Studio");
    private final JButton restart = new JButton("Restart");
    private final JButton stop = new JButton("Stop");
    private final JButton mute = new JButton("Mute room");
    private final JLabel route = new JLabel();
    private final JLabel status = new JLabel("Loading Groove Lab…", JLabel.CENTER);
    private final Timer refresh = new Timer(40, event -> {
        if (isShowing()) updateTransport();
    });
    private SwingWorker<GrooveEngine, Void> loader;
    private long loadGeneration;
    private volatile KitState kitState = KitState.LOADING;
    private GrooveEngine engine;
    private GroovePanel editor;
    private JScrollPane editorScroll;
    private boolean wasPlaying;
    private boolean closed;
    private String failure;

    GrooveLabTabPanel(Path kit, StudioHarmonicCoordinator coordinator, Runnable performance,
                      StudioSessionGate gate, boolean simulator, GroovePanel.PromptGlide glide) {
        super(new BorderLayout());
        this.kit = kit;
        this.coordinator = coordinator;
        this.simulator = simulator;
        this.glide = glide;
        // Plain client properties so ordinary launches load zero com.studio.drive.* classes.
        play.putClientProperty("studio.drive.id", "groove.transport.play");
        restart.putClientProperty("studio.drive.id", "groove.transport.restart");
        stop.putClientProperty("studio.drive.id", "groove.transport.stop");
        mute.putClientProperty("studio.drive.id", "groove.monitor.mute");
        status.putClientProperty("studio.drive.id", "groove.status");
        route.putClientProperty("studio.drive.id", "groove.route");

        var strip = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 6));
        strip.setBorder(BorderFactory.createEmptyBorder(4, 12, 0, 0));
        var mix = new JButton("Performance");
        for (var button : List.of(play, restart, stop, mute, mix)) strip.add(button);
        strip.add(route);
        add(strip, BorderLayout.NORTH);
        add(status, BorderLayout.CENTER);
        play.setToolTipText("Switch from ChordPulse or the current loop to Am7 → D9 on the Studio send");
        play.addActionListener(e -> gate.execute(() -> start(false)));
        restart.addActionListener(e -> gate.execute(() -> start(true)));
        stop.addActionListener(e -> gate.execute(() -> {
            if (active()) coordinator.stop();
            updateTransport();
        }));
        mute.addActionListener(e -> gate.execute(() -> {
            if (active()) coordinator.realLooper().toggleMonitorMuted();
            updateTransport();
        }));
        mix.addActionListener(e -> performance.run());
        updateTransport();
        startLoader();
    }

    private void startLoader() {
        long gen = ++loadGeneration;
        kitState = KitState.LOADING;
        SwingWorker<GrooveEngine, Void> worker = new SwingWorker<>() {
            @Override protected GrooveEngine doInBackground() throws Exception {
                return GrooveEngine.load(kit, 120);
            }
            @Override protected void done() {
                if (closed || gen != loadGeneration || isCancelled()) return;
                try {
                    engine = get();
                    editor = new GroovePanel(engine, glide);
                    remove(status);
                    editorScroll = new JScrollPane(editor);
                    editorScroll.setBorder(null);
                    editorScroll.getVerticalScrollBar().setUnitIncrement(20);
                    add(editorScroll, BorderLayout.CENTER);
                    kitState = KitState.READY;
                    updateTransport();
                    revalidate();
                    repaint();
                } catch (Exception ex) {
                    kitState = KitState.MISSING;
                    status.setText(MISSING_KIT_MESSAGE);
                    status.setToolTipText(kit + "\n" + ex);
                    updateTransport();
                    revalidate();
                    repaint();
                }
            }
        };
        loader = worker;
        worker.execute();
    }

    public KitState kitState() {
        return kitState;
    }

    public String routeText() {
        return route.getText();
    }

    public Path kitDir() {
        return kit;
    }

    public void refreshTransportUi() {
        updateTransport();
    }

    /** Stops Groove playback and restarts background kit loading from {@link #kitDir()}. */
    public void reloadKit() {
        if (closed) return;
        if (loader != null) {
            loader.cancel(true);
        }
        if (active()) {
            coordinator.stop();
        }
        if (editorScroll != null) {
            remove(editorScroll);
            editorScroll = null;
        }
        wasPlaying = false;
        editor = null;
        engine = null;
        failure = null;
        status.setText("Loading Groove Lab…");
        status.setToolTipText(null);
        if (status.getParent() != this) {
            add(status, BorderLayout.CENTER);
        }
        updateTransport();
        revalidate();
        repaint();
        startLoader();
    }

    private boolean active() {
        return coordinator.isRealLoopsActive() && coordinator.realLooper().isLiveBed();
    }

    private void start(boolean fromTop) {
        if (closed || editor == null) return;
        failure = null;
        try {
            if (!active()) {
                var section = new RealLoopSection("A", "Groove Lab", 4, "", null, null,
                        kit.resolve("common.wav"), true, List.of(chord("Am7", 0), chord("D9", 2)));
                var track = new RealLoopTrack("groove_lab_live", "Groove Lab · Am7 → D9",
                        "Groove Lab", "", "A", "Dorian", engine.bpm(), 4, List.of("live"),
                        StemMixMode.KEYS_ONLY, "", kit, null, List.of(section));
                var audio = LoadedSectionAudio.live(section, new Guide(engine));
                coordinator.loadPreDecodedRealLoopTrack(track, List.of(audio), true);
            } else if (fromTop) {
                coordinator.playFromStart();
            } else {
                coordinator.play();
            }
            if (!coordinator.realLooper().isPlaying()) failure = "Check audio output in Performance";
        } catch (IOException ex) {
            failure = ex.getMessage();
        }
        updateTransport();
    }

    private static RealLoopChord chord(String symbol, int bar) {
        Integer money = RealLoopChordParser.resolveMoneyNoteSemitone("A", "Dorian");
        return new RealLoopChord(bar, 0, 8, symbol, RealLoopChordParser.parseChord(symbol, money, bar, 0, 8));
    }

    private record Guide(GrooveEngine engine) implements LiveBed {
        @Override public void renderStereo(float[] stereo, int frames) { engine.renderStereo(stereo, frames); }
        @Override public boolean renderSplitStems(float[] padStereo, float[] drumStereo, int frames) {
            engine.renderStems(padStereo, drumStereo, frames);
            return true;
        }
        @Override public void rewind() { engine.rewind(); }
        @Override public double beat() { return engine.beat(); }
        @Override public double bpm() { return engine.bpm(); }
        @Override public double targetBpm() { return engine.targetBpm(); }
    }

    private void updateTransport() {
        if (closed) return;
        var looper = coordinator.realLooper();
        boolean selected = active();
        boolean playing = selected && looper.isPlaying();
        play.setEnabled(editor != null && !playing);
        restart.setEnabled(selected);
        stop.setEnabled(playing);
        mute.setEnabled(selected);
        mute.setText(looper.isMonitorMuted() ? "Unmute room" : "Mute room");
        if (playing) failure = null;
        route.setText(failure != null ? failure : String.format(Locale.ROOT, "%s   ·   %s   ·   %+.1f dB",
                playing ? "Playing" : selected ? "Stopped" : "Ready",
                simulator ? "Simulated send" : "A2A send → " + looper.audioDevice(), looper.gainDb()));
        if (playing && editor != null) editor.refresh(0);
        else if (wasPlaying && editor != null) editor.stopped();
        wasPlaying = playing;
    }

    @Override public void addNotify() {
        super.addNotify();
        if (!closed) refresh.start();
    }

    @Override public void removeNotify() {
        refresh.stop();
        super.removeNotify();
    }

    @Override public void close() {
        closed = true;
        loadGeneration++;
        if (loader != null) {
            loader.cancel(true);
        }
        refresh.stop();
    }
}
