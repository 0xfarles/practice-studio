package com.studio.drive;

import java.awt.Component;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

import com.studio.drive.audio.AudioProbe;
import com.studio.drive.audio.Capture;
import com.studio.drive.audio.PcmStats;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.Fixture;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioOps;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.ScenarioRunner;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;
import com.studio.drive.ui.HoldRegistry;
import com.studio.drive.ui.HoldRegistry.Hold;
import com.studio.drive.ui.UiCapture;
import com.studio.drive.ui.UiDriver;
import com.studio.drive.ui.UiNode;

/**
 * The single engine behind every way of driving the application: a scenario file, an ad-hoc
 * sequence, or one interactive step at a time.
 *
 * <p>Operations never overlap. UI work runs on the event dispatch thread through the real Swing
 * entry points. The audio clock moves only when a step advances it, and only where an adapter
 * supplies a probe. The engine reports what it checked and nothing more: a step is "dispatched"
 * when the event was delivered, "observed" only if the step stated an expectation that held,
 * and "verified" only for assertions.
 */
public final class DriveEngine implements AutoCloseable {

    /** Longest single audio advance: 30 seconds at 48 kHz. */
    public static final int MAX_ADVANCE_FRAMES = 1_440_000;
    /** Longest ad-hoc sequence. */
    public static final int MAX_SEQUENCE_STEPS = 32;

    private static final String MODE_SIM = "sim";
    private static final int MAX_INTERACTIVE_CAPTURES = 16;
    private static final int MAX_JOURNAL_ENTRIES = 2000;
    private static final long LOCK_WAIT_MS = 5_000;
    private static final long AWAIT_POLL_MS = 25;

    /** Settings for one engine. Only {@link #roots} is required. */
    public static final class Config {
        private List<Component> roots = List.of();
        private List<DriveAdapter> adapters = List.of();
        private Path fixturesDir;
        private String surface = "offscreen";
        private String appDisplayName = "";
        private long edtTimeoutMs = 2_000;
        private long defaultLeaseMs = 5_000;
        private long maxLeaseMs = 60_000;
        private UiDriver.ModalProbe modalProbe = UiDriver.REAL_WINDOWS;

        /** Top-level components Drive may look inside. Nothing outside them is reachable. */
        public Config roots(List<? extends Component> roots) {
            this.roots = List.copyOf(roots);
            return this;
        }

        public Config adapters(List<? extends DriveAdapter> adapters) {
            this.adapters = List.copyOf(adapters);
            return this;
        }

        /** Directory holding {@code <name>.json} fixture files. */
        public Config fixturesDir(Path fixturesDir) {
            this.fixturesDir = fixturesDir;
            return this;
        }

        /** {@code offscreen} when no window is shown, {@code window} when one is. Reported, never matched. */
        public Config surface(String surface) {
            this.surface = surface;
            return this;
        }

        /** The application's display name. Informational only; no contract depends on it. */
        public Config appDisplayName(String appDisplayName) {
            this.appDisplayName = appDisplayName == null ? "" : appDisplayName;
            return this;
        }

        public Config edtTimeoutMs(long edtTimeoutMs) {
            this.edtTimeoutMs = edtTimeoutMs;
            return this;
        }

        public Config leases(long defaultLeaseMs, long maxLeaseMs) {
            this.defaultLeaseMs = defaultLeaseMs;
            this.maxLeaseMs = maxLeaseMs;
            return this;
        }

        public Config modalProbe(UiDriver.ModalProbe modalProbe) {
            this.modalProbe = modalProbe;
            return this;
        }
    }

    /** Who owns holds and captures for a group of steps. */
    private static final class Context {
        final String owner;
        final String actor;
        final boolean leasedHolds;
        final RunReport report;
        final Map<String, Capture> captures = new LinkedHashMap<>();

        Context(String owner, String actor, boolean leasedHolds, RunReport report) {
            this.owner = owner;
            this.actor = actor;
            this.leasedHolds = leasedHolds;
            this.report = report;
        }
    }

    private final Config cfg;
    private final UiDriver driver;
    private final EdtExecutor edt;
    private final HoldRegistry holds;
    private final AudioProbe probe;
    private final Redactor redactor = new Redactor();
    private final ReentrantLock opLock = new ReentrantLock();
    private final List<Map<String, Object>> journal = Collections.synchronizedList(new ArrayList<>());
    private final Deque<String> notices = new ArrayDeque<>();
    private final Map<String, String> loadedFixtures = new LinkedHashMap<>();
    private final Context interactive = new Context("interactive", "local", true, null);
    private volatile boolean cleanStart = true;
    private volatile boolean closed;
    private int runCounter;

    public DriveEngine(Config config) {
        this.cfg = Objects.requireNonNull(config, "config");
        if (cfg.roots.isEmpty()) {
            throw new IllegalArgumentException("At least one root component is required");
        }
        this.driver = new UiDriver(cfg.roots, cfg.modalProbe);
        this.edt = new EdtExecutor(cfg.edtTimeoutMs, new EdtExecutor.Listener() {
            @Override
            public void droppedAfterTimeout(String label) {
                record(systemEntry("dropped_after_timeout", label, null));
            }

            @Override
            public void lateCompletion(String label, Throwable failure) {
                record(systemEntry("late_completion", label,
                        failure == null ? null : String.valueOf(failure.getMessage())));
                synchronized (notices) {
                    notices.add("'" + label + "' finished after its caller had been given a timeout"
                            + (failure == null ? "." : " and failed: " + failure.getMessage()));
                }
            }
        });
        this.holds = new HoldRegistry(this::onLeaseExpired);
        this.probe = edt.call("resolve audio probe", () -> {
            for (DriveAdapter adapter : cfg.adapters) {
                AudioProbe p = adapter.audioProbe();
                if (p != null) {
                    return p;
                }
            }
            return null;
        });
    }

    // ------------------------------------------------------------------ public API

    /** Executes one interactive step. A press made this way takes a wall-clock lease. */
    public Map<String, Object> step(Step step, String actor) {
        return locked(() -> execute(step, ScenarioOps.Block.INTERACTIVE,
                new ContextView(interactive, actor)));
    }

    /** Loads a named fixture: domain setup only, reported as such. */
    public Map<String, Object> loadFixture(String name, String actor) {
        Step step = new Step(null, ScenarioOps.SETUP_FIXTURE, Map.of("name", name), null);
        return locked(() -> execute(step, ScenarioOps.Block.SETUP, new ContextView(interactive, actor)));
    }

    /** Runs a scenario from start to cleanup and returns the full report. */
    public RunReport run(Scenario scenario, Map<String, ?> params) {
        return locked(() -> {
            String runId = nextRunId(scenario.name());
            RunReport report = new RunReport(runId, scenario.name(), scenario.sha256(), "scenario");
            report.environment(MODE_SIM, cfg.surface, clockMode(), probe == null ? null : probe.sampleRate());
            try {
                requireNoForeignHolds();
                checkRequirements(scenario);
            } catch (DriveException e) {
                report.fail(RunReport.ERROR, "(requirements)", e.toMap());
                report.finish(framePosition());
                return report;
            }
            Context ctx = new Context(runId, "scenario", false, report);
            ScenarioRunner.run(scenario, params, executorFor(ctx), report);
            report.finish(framePosition());
            return report;
        });
    }

    /**
     * Runs an ad-hoc list of steps in one call, on the audio clock, releasing its holds at the
     * end. Because nothing waits on the caller between steps, the result does not depend on how
     * long the caller takes to think.
     */
    public RunReport sequence(List<Step> steps, String actor) {
        return locked(() -> {
            String runId = nextRunId("sequence");
            RunReport report = new RunReport(runId, "sequence", null, actor);
            report.environment(MODE_SIM, cfg.surface, clockMode(), probe == null ? null : probe.sampleRate());
            if (steps.size() > MAX_SEQUENCE_STEPS) {
                report.fail(RunReport.ERROR, "(sequence)", new DriveException(DriveError.NOT_PERMITTED,
                        "A sequence may contain at most " + MAX_SEQUENCE_STEPS + " steps").toMap());
                report.finish(framePosition());
                return report;
            }
            try {
                requireNoForeignHolds();
            } catch (DriveException e) {
                report.fail(RunReport.ERROR, "(requirements)", e.toMap());
                report.finish(framePosition());
                return report;
            }
            Context ctx = new Context(runId, actor, false, report);
            // Earlier interactive captures stay comparable, and this run's captures remain available after.
            ctx.captures.putAll(interactive.captures);
            ScenarioRunner.runSequence(steps, executorFor(ctx), report);
            for (Capture c : report.captures().values()) {
                rememberInteractive(c);
            }
            report.finish(framePosition());
            return report;
        });
    }

    /** Describes tagged controls whose ID equals {@code scope} or lies under it. */
    public List<Map<String, Object>> tree(String scope) {
        return locked(() -> treeUnlocked(scope));
    }

    /** Current adapter state, limited to paths starting with one of {@code prefixes} if any are given. */
    public Map<String, Object> observe(String... prefixes) {
        return locked(() -> {
            Map<String, Object> all = observeUnlocked();
            if (prefixes == null || prefixes.length == 0) {
                return all;
            }
            Map<String, Object> filtered = new TreeMap<>();
            for (Map.Entry<String, Object> e : all.entrySet()) {
                for (String p : prefixes) {
                    if (e.getKey().startsWith(p)) {
                        filtered.put(e.getKey(), e.getValue());
                        break;
                    }
                }
            }
            return filtered;
        });
    }

    public Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("mode", MODE_SIM);
        status.put("surface", cfg.surface);
        status.put("clock", clockMode());
        if (!cfg.appDisplayName.isBlank()) {
            status.put("app", Map.of("displayName", cfg.appDisplayName));
        }
        status.put("cleanStart", cleanStart);
        status.put("degraded", edt.degraded());
        if (edt.degraded()) {
            status.put("inFlight", edt.inFlightLabel());
        }
        List<Map<String, Object>> held = new ArrayList<>();
        for (Hold h : holds.owned(null)) {
            held.add(h.toMap());
        }
        status.put("holds", held);
        status.put("fixturesAvailable", availableFixtures());
        synchronized (loadedFixtures) {
            status.put("fixturesLoaded", new ArrayList<>(loadedFixtures.keySet()));
        }
        Long frame = framePositionQuietly();
        if (frame != null) {
            status.put("frame", frame);
        }
        status.put("notPermitted", List.of(
                "controls without a Drive ID, including arming, device selection, file dialogs, profiles and settings",
                "setup operations outside a fixture or a scenario setup block",
                "advancing an audio engine that has its own clock"));
        return status;
    }

    /** Returns and clears messages about things that happened since the last call, such as a lease expiring. */
    public List<String> drainNotices() {
        synchronized (notices) {
            List<String> out = new ArrayList<>(notices);
            notices.clear();
            return out;
        }
    }

    /** A copy of the journal: every step and system event, oldest first. */
    public List<Map<String, Object>> journal() {
        synchronized (journal) {
            return new ArrayList<>(journal);
        }
    }

    /** Paints the first root to an image without reading the screen. */
    public BufferedImage captureImage() {
        return locked(() -> edt.call("capture image", () -> UiCapture.paint(cfg.roots.get(0)),
                Math.max(cfg.edtTimeoutMs, 10_000)));
    }

    public Redactor redactor() {
        return redactor;
    }

    public String surface() {
        return cfg.surface;
    }

    public String appDisplayName() {
        return cfg.appDisplayName;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        opLock.lock();
        try {
            for (Hold hold : holds.owned(null)) {
                record(releaseHold(hold, "shutdown", "shutdown", true));
            }
        } finally {
            opLock.unlock();
            holds.close();
        }
    }

    // ------------------------------------------------------------------ step execution

    /** Context plus the actor for one call, so the shared interactive context can serve several actors. */
    private record ContextView(Context ctx, String actor) {
    }

    private ScenarioRunner.Executor executorFor(Context ctx) {
        ContextView view = new ContextView(ctx, ctx.actor);
        return new ScenarioRunner.Executor() {
            @Override
            public Map<String, Object> execute(Step step, ScenarioOps.Block block) {
                return DriveEngine.this.execute(step, block, view);
            }

            @Override
            public Map<String, Object> snapshot() {
                Map<String, Object> snap = new LinkedHashMap<>();
                snap.put("tree", treeUnlocked(null));
                snap.put("state", observeUnlocked());
                return snap;
            }

            @Override
            public BufferedImage image() {
                return edt.call("capture image", () -> UiCapture.paint(cfg.roots.get(0)),
                        Math.max(cfg.edtTimeoutMs, 10_000));
            }

            @Override
            public List<Map<String, Object>> releaseOwnedHolds() {
                List<Map<String, Object>> entries = new ArrayList<>();
                for (Hold hold : holds.owned(ctx.owner)) {
                    Map<String, Object> entry = releaseHold(hold, ctx.actor, "run_end", true);
                    record(entry);
                    entries.add(entry);
                }
                return entries;
            }
        };
    }

    private Map<String, Object> execute(Step step, ScenarioOps.Block block, ContextView view) {
        long started = System.nanoTime();
        Context ctx = view.ctx();
        Map<String, Object> entry = new LinkedHashMap<>();
        if (step.id() != null) {
            entry.put("step", step.id());
        }
        entry.put("op", String.valueOf(step.op()));
        ScenarioOps.Kind kind = ScenarioOps.kindOf(step.op());
        entry.put("path", kind == null ? "unknown" : kind.key());
        entry.put("actor", view.actor());
        if (step.get("target") instanceof String target) {
            entry.put("target", target);
        }
        Map<String, Object> stages = new LinkedHashMap<>();
        try {
            if (closed) {
                throw new DriveException(DriveError.NOT_PERMITTED, "Drive has been shut down");
            }
            ScenarioOps.validate(step, block);
            switch (kind) {
                case UI -> executeUi(step, ctx, view.actor(), entry, stages);
                case DOMAIN -> executeSetup(step, ctx, entry);
                case AUDIO -> executeAudio(step, ctx, entry);
                case WAIT -> executeAwait(step, entry, stages);
                case ASSERT -> executeAssert(step, ctx, entry, stages);
                default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown operation " + step.op());
            }
            entry.put("ok", true);
        } catch (DriveException e) {
            entry.put("ok", false);
            entry.put("error", redactor.redact(e.toMap()));
            if (kind == ScenarioOps.Kind.UI && !stages.containsKey("accepted")) {
                stages.put("accepted", false);
            }
            if (kind == ScenarioOps.Kind.ASSERT) {
                stages.put("verified", false);
            }
        } catch (RuntimeException e) {
            entry.put("ok", false);
            entry.put("error", redactor.redact(new DriveException(DriveError.INTERNAL_ERROR,
                    e.getClass().getSimpleName() + ": " + e.getMessage()).toMap()));
        }
        if (!stages.isEmpty()) {
            entry.put("stages", stages);
        }
        // The instance stops being a clean start once something reached the application, or might have.
        boolean applied = stages.containsKey("dispatched")
                || (kind == ScenarioOps.Kind.DOMAIN && Boolean.TRUE.equals(entry.get("ok")))
                || (entry.get("error") instanceof Map<?, ?> err
                        && EdtExecutor.OUTCOME_IN_FLIGHT.equals(err.get("outcome")));
        if (applied) {
            cleanStart = false;
        }
        Long frame = framePositionQuietly();
        if (frame != null) {
            entry.put("frame", frame);
        }
        entry.put("wallMs", (System.nanoTime() - started) / 1_000_000L);
        record(entry);
        return entry;
    }

    private void executeUi(Step step, Context ctx, String actor, Map<String, Object> entry,
                           Map<String, Object> stages) {
        String op = step.op();
        if (op.equals("ui.releaseOwnedHolds")) {
            List<Map<String, Object>> released = new ArrayList<>();
            boolean allOk = true;
            for (Hold hold : holds.owned(ctx.owner)) {
                Map<String, Object> r = releaseHold(hold, actor, "release_owned", false);
                released.add(r);
                allOk &= Boolean.TRUE.equals(r.get("ok"));
            }
            stages.put("accepted", true);
            entry.put("detail", Map.of("released", released));
            if (!allOk) {
                throw new DriveException(DriveError.INTERNAL_ERROR, "Not every owned hold could be released");
            }
            return;
        }

        String target = step.string("target");
        Map<String, Object> dispatched;
        switch (op) {
            case "ui.select" -> dispatched = edt.call(op + " " + target,
                    () -> driver.select(target, step.string("option")));
            case "ui.click" -> dispatched = edt.call(op + " " + target, () -> driver.click(target));
            case "ui.set" -> dispatched = edt.call(op + " " + target,
                    () -> driver.set(target, step.number("value")));
            case "ui.press" -> {
                long leaseMs = 0;
                if (ctx.leasedHolds) {
                    leaseMs = step.has("holdMs") ? step.integer("holdMs") : cfg.defaultLeaseMs;
                    if (leaseMs <= 0 || leaseMs > cfg.maxLeaseMs) {
                        throw new DriveException(DriveError.INVALID_VALUE,
                                "'holdMs' must be between 1 and " + cfg.maxLeaseMs,
                                Map.of("maxHoldMs", cfg.maxLeaseMs));
                    }
                } else if (step.has("holdMs")) {
                    throw new DriveException(DriveError.INVALID_SCENARIO,
                            "'holdMs' applies only to interactive presses. Inside a scenario or sequence "
                                    + "a hold lasts for the frames the steps advance.");
                }
                Hold existing = holds.get(target);
                if (existing != null) {
                    throw new DriveException(DriveError.NOT_PERMITTED,
                            "Control is already held by " + existing.owner(),
                            Map.of("target", target, "owner", existing.owner()));
                }
                try {
                    dispatched = edt.call(op + " " + target, () -> driver.press(target));
                } catch (DriveException e) {
                    if (e.error() == DriveError.EDT_TIMEOUT
                            && EdtExecutor.OUTCOME_IN_FLIGHT.equals(e.details().get("outcome"))) {
                        // The press may still land. Track it so cleanup releases it.
                        holds.register(target, ctx.owner, ctx.leasedHolds ? leaseMs : 0, true);
                    }
                    throw e;
                }
                Hold hold = holds.register(target, ctx.owner, leaseMs, false);
                entry.put("hold", hold.toMap());
            }
            case "ui.release" -> {
                Hold hold = holds.get(target);
                if (hold == null || !hold.owner().equals(ctx.owner)) {
                    throw new DriveException(DriveError.HOLD_NOT_OWNED,
                            hold == null ? "Nothing is holding this control"
                                    : "This control is held by " + hold.owner(),
                            Map.of("target", target));
                }
                Map<String, Object> released = releaseHold(hold, actor, null, false);
                if (!Boolean.TRUE.equals(released.get("ok"))) {
                    if (released.containsKey("cleanup")) {
                        entry.put("cleanup", released.get("cleanup"));
                    }
                    @SuppressWarnings("unchecked")
                    Map<String, Object> error = (Map<String, Object>) released.get("error");
                    throw rethrow(error);
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> d = (Map<String, Object>) released.get("dispatched");
                dispatched = d;
            }
            default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown UI operation " + op);
        }
        stages.put("accepted", true);
        stages.put("dispatched", dispatched);
        if (step.expect() != null) {
            Map<String, Object> observed = evaluate(step.expect());
            boolean ok = Boolean.TRUE.equals(observed.get("ok"));
            stages.put("observed", ok);
            if (!ok) {
                throw new DriveException(DriveError.NOT_OBSERVED,
                        "The action was dispatched but its expected effect was not observed", observed);
            }
        } else {
            stages.put("observed", null);
        }
    }

    private void executeSetup(Step step, Context ctx, Map<String, Object> entry) {
        if (ScenarioOps.SETUP_FIXTURE.equals(step.op())) {
            Fixture fixture = readFixture(step.string("name"));
            edt.call("setup.fixture " + fixture.name(), () -> {
                for (Step op : fixture.ops()) {
                    applyAdapterSetup(op);
                }
                return null;
            });
            synchronized (loadedFixtures) {
                loadedFixtures.put(fixture.name(), fixture.sha256());
            }
            if (ctx.report != null) {
                ctx.report.addFixture(fixture.name(), fixture.sha256());
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("fixture", fixture.name());
            detail.put("sha256", fixture.sha256());
            detail.put("ops", fixture.ops().size());
            if (fixture.description() != null) {
                detail.put("description", fixture.description());
            }
            entry.put("detail", detail);
            return;
        }
        edt.call(step.op(), () -> {
            applyAdapterSetup(step);
            return null;
        });
    }

    /** Must run on the event dispatch thread. */
    private void applyAdapterSetup(Step op) {
        for (DriveAdapter adapter : cfg.adapters) {
            Set<String> allowed = adapter.setupOps().get(op.op());
            if (allowed != null) {
                for (String key : op.args().keySet()) {
                    if (!allowed.contains(key)) {
                        throw new DriveException(DriveError.INVALID_SCENARIO,
                                "Setup operation '" + op.op() + "' has unknown field '" + key + "'");
                    }
                }
                adapter.applySetup(op.op(), op.args());
                return;
            }
        }
        throw new DriveException(DriveError.INVALID_SCENARIO, "No adapter provides setup operation '" + op.op() + "'",
                Map.of("op", op.op()));
    }

    private void executeAudio(Step step, Context ctx, Map<String, Object> entry) {
        if (probe == null) {
            throw new DriveException(DriveError.NO_AUDIO_PROBE,
                    "No audio clock is available for Drive to advance in this mode");
        }
        int frames = step.integer("frames");
        if (frames <= 0 || frames > MAX_ADVANCE_FRAMES) {
            throw new DriveException(DriveError.INVALID_VALUE,
                    "'frames' must be between 1 and " + MAX_ADVANCE_FRAMES, Map.of("frames", frames));
        }
        boolean capture = step.op().equals("measure.capture");
        String name = capture ? step.string("as") : null;
        if (capture && !ScenarioParser.isValidName(name)) {
            throw new DriveException(DriveError.INVALID_VALUE, "'as' must be a simple lower-case name");
        }
        long timeout = cfg.edtTimeoutMs + (frames / 4_800L) * 10L;
        Capture rendered = edt.call(step.op(), () -> {
            long start = probe.framePosition();
            Map<String, float[]> taps = probe.advance(frames);
            for (DriveAdapter adapter : cfg.adapters) {
                adapter.afterAdvance();
            }
            return new Capture(name == null ? "" : name, start, frames, probe.sampleRate(), taps);
        }, timeout);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("startFrame", rendered.startFrame());
        detail.put("frames", frames);
        if (capture) {
            ctx.captures.put(name, rendered);
            if (ctx.report != null) {
                ctx.report.addCapture(rendered);
            } else {
                rememberInteractive(rendered);
            }
            detail.put("capture", name);
            detail.put("taps", rendered.summary().get("taps"));
        }
        entry.put("detail", detail);
    }

    private void executeAwait(Step step, Map<String, Object> entry, Map<String, Object> stages) {
        int timeoutMs = step.integer("timeoutMs");
        if (timeoutMs < 0 || timeoutMs > 60_000) {
            throw new DriveException(DriveError.INVALID_VALUE, "'timeoutMs' must be between 0 and 60000");
        }
        Map<String, Object> predicate = new LinkedHashMap<>(step.args());
        predicate.remove("timeoutMs");
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        long started = System.nanoTime();
        Map<String, Object> last;
        while (true) {
            last = evaluate(predicate);
            if (Boolean.TRUE.equals(last.get("ok"))) {
                stages.put("observed", true);
                entry.put("detail", Map.of("waitedMs", (System.nanoTime() - started) / 1_000_000L));
                return;
            }
            if (System.nanoTime() >= deadline) {
                stages.put("observed", false);
                throw new DriveException(DriveError.AWAIT_TIMEOUT,
                        "The condition did not become true within " + timeoutMs + " ms", last);
            }
            try {
                Thread.sleep(AWAIT_POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DriveException(DriveError.INTERNAL_ERROR, "Interrupted while waiting");
            }
        }
    }

    private void executeAssert(Step step, Context ctx, Map<String, Object> entry, Map<String, Object> stages) {
        Map<String, Object> detail;
        boolean ok;
        String message;
        switch (step.op()) {
            case "assert.ui", "assert.state" -> {
                detail = evaluate(step.args());
                ok = Boolean.TRUE.equals(detail.get("ok"));
                message = "Expected " + detail.get("expected") + " but found " + detail.get("actual");
            }
            case "assert.nonSilent" -> {
                Capture capture = requireCapture(ctx, step.string("capture"));
                double floor = step.number("minRmsDb");
                Map<String, Object> perTap = new LinkedHashMap<>();
                List<String> failing = new ArrayList<>();
                for (String tap : step.strings("taps")) {
                    double rmsDb = PcmStats.toDb(PcmStats.rms(requireTap(capture, tap)));
                    perTap.put(tap, PcmStats.round(rmsDb, 3));
                    if (rmsDb < floor) {
                        failing.add(tap);
                    }
                }
                detail = new LinkedHashMap<>();
                detail.put("rmsDb", perTap);
                detail.put("minRmsDb", floor);
                detail.put("failingTaps", failing);
                ok = failing.isEmpty();
                message = "Taps below " + floor + " dB RMS: " + failing;
            }
            case "assert.changeDb" -> {
                Capture from = requireCapture(ctx, step.string("from"));
                Capture to = requireCapture(ctx, step.string("to"));
                String tap = step.string("tap");
                double expect = step.number("expectDb");
                double tolerance = step.number("toleranceDb");
                double measured = PcmStats.changeDb(requireTap(from, tap), requireTap(to, tap));
                detail = new LinkedHashMap<>();
                detail.put("tap", tap);
                detail.put("expectDb", expect);
                detail.put("toleranceDb", tolerance);
                detail.put("measuredDb", Double.isNaN(measured) ? null : PcmStats.round(measured, 4));
                ok = !Double.isNaN(measured) && Math.abs(measured - expect) <= tolerance;
                message = Double.isNaN(measured)
                        ? "The reference capture is silent on " + tap
                        : "Expected a change of " + expect + " dB on " + tap + " but measured "
                                + PcmStats.round(measured, 2) + " dB";
            }
            case "assert.unchanged" -> {
                Capture from = requireCapture(ctx, step.string("from"));
                Capture to = requireCapture(ctx, step.string("to"));
                boolean bitExact = step.has("match");
                Double maxResidual = bitExact ? null : step.number("maxResidualDb");
                Map<String, Object> perTap = new LinkedHashMap<>();
                List<String> failing = new ArrayList<>();
                for (String tap : step.strings("taps")) {
                    float[] a = requireTap(from, tap);
                    float[] b = requireTap(to, tap);
                    Map<String, Object> t = new LinkedHashMap<>();
                    boolean same = PcmStats.bitExact(a, b);
                    double residual = PcmStats.residualDb(a, b);
                    double change = PcmStats.changeDb(a, b);
                    t.put("bitExact", same);
                    t.put("residualDb", Double.isNaN(residual) ? null : PcmStats.round(residual, 2));
                    t.put("changeDb", Double.isNaN(change) ? null : PcmStats.round(change, 4));
                    boolean tapOk = bitExact ? same : same || (!Double.isNaN(residual) && residual <= maxResidual);
                    t.put("ok", tapOk);
                    perTap.put(tap, t);
                    if (!tapOk) {
                        failing.add(tap);
                    }
                }
                detail = new LinkedHashMap<>();
                detail.put("match", bitExact ? "bitExact" : "maxResidualDb " + maxResidual);
                detail.put("taps", perTap);
                detail.put("failingTaps", failing);
                ok = failing.isEmpty();
                message = "Taps that changed: " + failing;
            }
            default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown assertion " + step.op());
        }
        entry.put("detail", detail);
        if (!ok) {
            throw new DriveException(DriveError.ASSERTION_FAILED, message, detail);
        }
        stages.put("verified", true);
    }

    // ------------------------------------------------------------------ predicates and state

    /** Evaluates a control or state predicate. Returns ok, expected and actual. */
    private Map<String, Object> evaluate(Map<String, Object> predicate) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (predicate.get("target") instanceof String target) {
            UiNode node = edt.call("inspect " + target, () -> driver.describe(target));
            Map<String, Object> expected = new LinkedHashMap<>();
            Map<String, Object> actual = new LinkedHashMap<>();
            boolean ok = true;
            if (predicate.containsKey("text")) {
                expected.put("text", predicate.get("text"));
                actual.put("text", redactor.redact(node.text()));
                ok &= valuesEqual(predicate.get("text"), node.text());
            }
            if (predicate.containsKey("value")) {
                expected.put("value", predicate.get("value"));
                actual.put("value", node.value());
                ok &= valuesEqual(predicate.get("value"), node.value());
            }
            if (predicate.containsKey("enabled")) {
                expected.put("enabled", predicate.get("enabled"));
                actual.put("enabled", node.enabled());
                ok &= valuesEqual(predicate.get("enabled"), node.enabled());
            }
            out.put("ok", ok);
            out.put("target", target);
            out.put("expected", expected);
            out.put("actual", actual);
            return out;
        }
        String path = String.valueOf(predicate.get("path"));
        Map<String, Object> state = observeUnlocked();
        Object actual = state.get(path);
        out.put("ok", state.containsKey(path) && valuesEqual(predicate.get("equals"), actual));
        out.put("path", path);
        out.put("expected", predicate.get("equals"));
        out.put("actual", state.containsKey(path) ? actual : "(no such state path)");
        return out;
    }

    static boolean valuesEqual(Object expected, Object actual) {
        if (expected instanceof Number a && actual instanceof Number b) {
            return Math.abs(a.doubleValue() - b.doubleValue()) <= 1e-9;
        }
        if (expected instanceof List<?> a && actual instanceof List<?> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!valuesEqual(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return Objects.equals(expected, actual);
    }

    private Map<String, Object> observeUnlocked() {
        return edt.call("observe", () -> {
            Map<String, Object> all = new TreeMap<>();
            for (DriveAdapter adapter : cfg.adapters) {
                all.putAll(adapter.observe());
            }
            return all;
        });
    }

    private List<Map<String, Object>> treeUnlocked(String scope) {
        return edt.call("tree", () -> {
            List<Map<String, Object>> out = new ArrayList<>();
            for (UiNode node : driver.tree(scope)) {
                Map<String, Object> map = node.toMap();
                if (map.get("text") instanceof String text) {
                    map.put("text", redactor.redact(text));
                }
                out.add(map);
            }
            return out;
        });
    }

    // ------------------------------------------------------------------ holds

    /**
     * Releases a hold through the UI. With {@code allowLate} the release is queued as cleanup
     * and may complete after this returns; otherwise it is bounded like any other action.
     */
    private Map<String, Object> releaseHold(Hold hold, String actor, String reason, boolean allowLate) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("op", "ui.release");
        entry.put("path", ScenarioOps.Kind.UI.key());
        entry.put("actor", actor);
        entry.put("target", hold.target());
        entry.put("hold", hold.holdId());
        if (reason != null) {
            entry.put("reason", reason);
        }
        String target = hold.target();
        try {
            if (allowLate) {
                Object[] result = new Object[1];
                DriveException[] failure = new DriveException[1];
                boolean done = edt.cleanup("release " + target, () -> {
                    try {
                        result[0] = driver.release(target);
                    } catch (DriveException e) {
                        failure[0] = e;
                    }
                }, cfg.edtTimeoutMs);
                if (!done) {
                    entry.put("ok", false);
                    entry.put("cleanup", "pending");
                    entry.put("error", new DriveException(DriveError.EDT_TIMEOUT,
                            "The release is queued and will run when the UI thread is free",
                            Map.of("outcome", "cleanup_pending")).toMap());
                    holds.remove(target);
                    return entry;
                }
                if (failure[0] != null) {
                    throw failure[0];
                }
                entry.put("dispatched", result[0]);
            } else {
                entry.put("dispatched", edt.call("ui.release " + target, () -> driver.release(target)));
            }
            entry.put("ok", true);
        } catch (DriveException e) {
            DriveException reported = e;
            if (e.error() == DriveError.UNKNOWN_TARGET || e.error() == DriveError.STALE_TARGET) {
                // Drive pressed this control and it is no longer in the tree, so the UI path is gone.
                // Say so, and fall back to the adapter so nothing stays held.
                reported = new DriveException(DriveError.STALE_TARGET,
                        "The held control has left the component tree", Map.of("target", target));
                edt.cleanup("orphaned hold " + target, () -> {
                    for (DriveAdapter adapter : cfg.adapters) {
                        adapter.releaseOrphanedHold(target);
                    }
                }, cfg.edtTimeoutMs);
                entry.put("cleanup", "domain_fallback");
            }
            entry.put("ok", false);
            entry.put("error", redactor.redact(reported.toMap()));
        }
        // The hold record is finished once the release was delivered, queued, or handed to the adapter.
        // It is kept only when Drive was too busy to attempt it, so a later cleanup can try again.
        if (!isBusy(entry)) {
            holds.remove(target);
        }
        return entry;
    }

    private static boolean isBusy(Map<String, Object> entry) {
        return entry.get("error") instanceof Map<?, ?> m && DriveError.BUSY.code().equals(m.get("code"));
    }

    private void onLeaseExpired(Hold hold) {
        opLock.lock();
        try {
            if (closed || holds.get(hold.target()) != hold) {
                return;
            }
            record(releaseHold(hold, "lease", "lease_expired", true));
            synchronized (notices) {
                notices.add("Hold " + hold.holdId() + " on " + hold.target()
                        + " was released automatically: its " + hold.leaseMs() + " ms lease expired.");
            }
        } finally {
            opLock.unlock();
        }
    }

    private void requireNoForeignHolds() {
        List<Hold> existing = holds.owned(null);
        if (!existing.isEmpty()) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Release interactive holds before starting a run: " + existing.get(0).target(),
                    Map.of("target", existing.get(0).target()));
        }
    }

    // ------------------------------------------------------------------ helpers

    private void checkRequirements(Scenario scenario) {
        if (scenario.requiredMode() != null && !MODE_SIM.equals(scenario.requiredMode())) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Scenario requires mode '" + scenario.requiredMode() + "' but this instance runs in '"
                            + MODE_SIM + "'");
        }
        if ("drive".equals(scenario.requiredClock()) && probe == null) {
            throw new DriveException(DriveError.NO_AUDIO_PROBE,
                    "Scenario requires a Drive-owned audio clock, and none is available");
        }
    }

    private Fixture readFixture(String name) {
        if (!ScenarioParser.isValidName(name)) {
            throw new DriveException(DriveError.INVALID_VALUE, "Not a valid fixture name: " + name);
        }
        if (cfg.fixturesDir == null) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "No fixture directory is configured");
        }
        Path file = cfg.fixturesDir.resolve(name + ".json");
        if (!Files.isRegularFile(file)) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "No fixture named '" + name + "'",
                    Map.of("available", availableFixtures()));
        }
        try {
            Fixture fixture = ScenarioParser.parseFixture(file);
            if (!fixture.name().equals(name)) {
                throw new DriveException(DriveError.INVALID_SCENARIO,
                        "Fixture file " + name + ".json declares the name '" + fixture.name() + "'");
            }
            return fixture;
        } catch (IOException e) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "Fixture '" + name + "' could not be read");
        }
    }

    private List<String> availableFixtures() {
        if (cfg.fixturesDir == null || !Files.isDirectory(cfg.fixturesDir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(cfg.fixturesDir)) {
            return files.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - ".json".length()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private Capture requireCapture(Context ctx, String name) {
        Capture capture = ctx.captures.get(name);
        if (capture == null) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "No capture named '" + name + "' has been taken",
                    Map.of("captures", List.copyOf(ctx.captures.keySet())));
        }
        return capture;
    }

    private float[] requireTap(Capture capture, String tap) {
        float[] samples = capture.tap(tap);
        if (samples == null) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "Capture has no tap '" + tap + "'",
                    Map.of("taps", List.copyOf(capture.taps().keySet())));
        }
        return samples;
    }

    private void rememberInteractive(Capture capture) {
        interactive.captures.remove(capture.name());
        interactive.captures.put(capture.name(), capture);
        while (interactive.captures.size() > MAX_INTERACTIVE_CAPTURES) {
            String oldest = interactive.captures.keySet().iterator().next();
            interactive.captures.remove(oldest);
        }
    }

    private String clockMode() {
        return probe == null ? "wall" : "drive";
    }

    private Long framePosition() {
        return probe == null ? null : edt.call("frame position", probe::framePosition);
    }

    private Long framePositionQuietly() {
        try {
            return framePosition();
        } catch (DriveException e) {
            return null;
        }
    }

    private String nextRunId(String name) {
        runCounter++;
        return name + "-" + runCounter;
    }

    private static DriveException rethrow(Map<String, Object> error) {
        Object code = error == null ? null : error.get("code");
        for (DriveError e : DriveError.values()) {
            if (e.code().equals(code)) {
                Map<String, Object> details = new LinkedHashMap<>(error);
                details.remove("code");
                details.remove("message");
                return new DriveException(e, String.valueOf(error.get("message")), details);
            }
        }
        return new DriveException(DriveError.INTERNAL_ERROR, "Release failed");
    }

    private Map<String, Object> systemEntry(String event, String label, String message) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("event", event);
        entry.put("label", label);
        entry.put("actor", "system");
        if (message != null) {
            entry.put("message", redactor.redact(message));
        }
        return entry;
    }

    private void record(Map<String, Object> entry) {
        synchronized (journal) {
            journal.add(entry);
            while (journal.size() > MAX_JOURNAL_ENTRIES) {
                journal.remove(0);
            }
        }
    }

    private <T> T locked(java.util.function.Supplier<T> body) {
        boolean acquired;
        try {
            acquired = opLock.tryLock(LOCK_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DriveException(DriveError.BUSY, "Interrupted while waiting for another Drive operation");
        }
        if (!acquired) {
            throw new DriveException(DriveError.BUSY, "Another Drive operation is still running");
        }
        try {
            return body.get();
        } finally {
            opLock.unlock();
        }
    }
}
