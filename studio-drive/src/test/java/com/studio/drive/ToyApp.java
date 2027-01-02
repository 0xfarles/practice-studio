package com.studio.drive;

import java.awt.BorderLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;

import com.studio.drive.audio.AudioProbe;

/**
 * A tiny Swing application with a deterministic two-tap "audio engine", used to test Drive
 * without the real application. Its controls are wired through ordinary listeners, and each
 * link can be broken on purpose.
 */
public final class ToyApp {

    public enum Target { A_ONLY, BOTH }

    private static final float[] TABLE = new float[100];

    static {
        for (int i = 0; i < TABLE.length; i++) {
            TABLE[i] = (float) (0.5 * Math.sin(2.0 * Math.PI * i / TABLE.length));
        }
    }

    /** Tap {@code a} is always ducked by a hold; tap {@code b} only when the target is BOTH. */
    public static final class ToyEngine implements AudioProbe {
        public boolean held;
        public Target target = Target.A_ONLY;
        public double depthDb = -12.0;
        public boolean playing;
        public long frames;
        public int setHeldCalls;

        @Override
        public int sampleRate() {
            return 48_000;
        }

        @Override
        public List<String> taps() {
            return List.of("a", "b");
        }

        @Override
        public long framePosition() {
            return frames;
        }

        @Override
        public Map<String, float[]> advance(int count) {
            float[] a = new float[count];
            float[] b = new float[count];
            float gain = held ? (float) Math.pow(10.0, depthDb / 20.0) : 1.0f;
            float gainB = held && target == Target.BOTH ? gain : 1.0f;
            for (int i = 0; i < count; i++) {
                float base = playing ? TABLE[(int) ((frames + i) % TABLE.length)] : 0.0f;
                a[i] = base * gain;
                b[i] = base * 0.5f * gainB;
            }
            frames += count;
            Map<String, float[]> out = new LinkedHashMap<>();
            out.put("a", a);
            out.put("b", b);
            return out;
        }
    }

    public final ToyEngine engine = new ToyEngine();
    public final JPanel root = new JPanel(new BorderLayout());
    public final JTabbedPane tabs = new JTabbedPane();
    public final JPanel mainPage = new JPanel();
    public final JPanel otherPage = new JPanel();
    public final JPanel hold = new JPanel();
    public final JPanel deafHold = new JPanel();
    public final JLabel status = new JLabel("IDLE");
    public final JComboBox<Target> combo = new JComboBox<>(Target.values());
    public final JSlider depth = new JSlider(-240, 0, -120);
    public final JButton button = new JButton("Count");
    public final JToggleButton toggle = new JToggleButton("Toggle");
    public final JButton hiddenButton = new JButton("On the other tab");

    /** When false the hold listener updates the label but never tells the engine. */
    public volatile boolean forwardHold = true;
    /** When false the combo listener does nothing. */
    public volatile boolean forwardTarget = true;
    /** When set, the press listener blocks on it, simulating a stuck UI callback. */
    public volatile CountDownLatch blockPress;

    public int clicks;
    public int orphanReleases;
    public boolean provideProbe = true;

    private ToyApp() {
    }

    /** Builds the toy application on the event dispatch thread. */
    public static ToyApp create() {
        ToyApp[] holder = new ToyApp[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                ToyApp app = new ToyApp();
                app.build();
                holder[0] = app;
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return holder[0];
    }

    private void build() {
        DriveIds.tag(tabs, "toy.tabs");
        DriveIds.tagOption(mainPage, "main");
        DriveIds.tagOption(otherPage, "other");
        tabs.addTab("Main Page", mainPage);
        tabs.addTab("Other Page", otherPage);
        root.add(tabs, BorderLayout.CENTER);

        DriveIds.tagHold(hold, "toy.hold");
        hold.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                CountDownLatch latch = blockPress;
                if (latch != null) {
                    try {
                        latch.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
                setHeld(true);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                setHeld(false);
            }
        });
        DriveIds.tagHold(deafHold, "toy.deaf_hold");
        DriveIds.tag(status, "toy.status");

        DriveIds.tag(combo, "toy.target");
        combo.addActionListener(e -> {
            if (forwardTarget) {
                engine.target = (Target) combo.getSelectedItem();
            }
        });

        DriveIds.tagNumeric(depth, "toy.depth", "dB", 0.1);
        depth.addChangeListener(e -> engine.depthDb = depth.getValue() / 10.0);

        DriveIds.tag(button, "toy.button");
        button.addActionListener(e -> clicks++);
        DriveIds.tag(toggle, "toy.toggle");
        DriveIds.tag(hiddenButton, "toy.hidden_button");
        hiddenButton.addActionListener(e -> clicks += 100);

        mainPage.add(hold);
        mainPage.add(deafHold);
        mainPage.add(status);
        mainPage.add(combo);
        mainPage.add(depth);
        mainPage.add(button);
        mainPage.add(toggle);
        otherPage.add(hiddenButton);
    }

    private void setHeld(boolean held) {
        status.setText(held ? "HELD" : "IDLE");
        if (forwardHold) {
            engine.held = held;
            engine.setHeldCalls++;
        }
    }

    public DriveAdapter adapter() {
        return new DriveAdapter() {
            @Override
            public String namespace() {
                return "toy";
            }

            @Override
            public Map<String, Object> observe() {
                Map<String, Object> state = new LinkedHashMap<>();
                state.put("toy.held", engine.held);
                state.put("toy.target", engine.target.name());
                state.put("toy.targets", engine.target == Target.BOTH ? List.of("a", "b") : List.of("a"));
                state.put("toy.depthDb", engine.depthDb);
                state.put("toy.frames", engine.frames);
                state.put("toy.playing", engine.playing);
                return state;
            }

            @Override
            public AudioProbe audioProbe() {
                return provideProbe ? engine : null;
            }

            @Override
            public Map<String, Set<String>> setupOps() {
                return Map.of("setup.toy.play", Set.of("note"));
            }

            @Override
            public void applySetup(String op, Map<String, Object> args) {
                engine.playing = true;
            }

            @Override
            public boolean releaseOrphanedHold(String targetId) {
                orphanReleases++;
                engine.held = false;
                return true;
            }
        };
    }

    /** Writes the toy fixture into {@code dir} and returns a default engine configuration. */
    public DriveEngine.Config config(Path dir) throws IOException {
        Files.writeString(dir.resolve("toy.tones.json"), """
                {
                  "drive": 1,
                  "fixture": "toy.tones",
                  "description": "Both toy taps play a steady 100-frame loop.",
                  "ops": [ { "op": "setup.toy.play" } ]
                }
                """);
        return new DriveEngine.Config()
                .roots(List.of(root))
                .adapters(List.of(adapter()))
                .fixturesDir(dir)
                .modalProbe(target -> null);
    }

    public DriveEngine engine(Path dir) throws IOException {
        return new DriveEngine(config(dir));
    }

    /** Runs {@code body} on the event dispatch thread and waits for it. */
    public static void onEdt(Runnable body) {
        try {
            SwingUtilities.invokeAndWait(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Waits until everything already queued on the event dispatch thread has run. */
    public static void flushEdt() {
        onEdt(() -> {
        });
    }
}
