package com.studio.drive;

import java.awt.Component;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import javax.swing.JComponent;

import com.studio.drive.OperationExecutor.Context;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.Fixture;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioOps;
import com.studio.drive.scenario.ScenarioRunner;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;
import com.studio.drive.HoldCoordinator.Hold;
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
    private static final long LOCK_WAIT_MS = 5_000;

    /**
     * Java-only observer invoked after each successful step of a scenario run. Used by offline
     * guide generation to read live control labels/state and perform opt-in scoped captures on
     * synthetic simulator roots without exposing pixel capture to MCP or run evidence.
     */
    @FunctionalInterface
    public interface StepObserver {
        void afterStep(Step step, Map<String, Object> entry, StepContext context);
    }

    /** Read-only view exposed to a {@link StepObserver} while holding the engine lock. */
    public interface StepContext {
        List<Map<String, Object>> tree(String scope);

        Map<String, Object> state();

        BufferedImage paintScope(String scope, int paddingPx);
    }

    /** Settings for one engine. Only {@link #roots} is required. */
    public static final class Config {
        private List<Component> roots = List.of();
        List<DriveAdapter> adapters = List.of();
        private Path fixturesDir;
        private String surface = "offscreen";
        private String appDisplayName = "";
        private long timeoutMs = 30_000;
        private long edtTimeoutMs = 2_000;
        long defaultLeaseMs = 5_000;
        long maxLeaseMs = 60_000;
        private UiDriver.ModalProbe modalProbe = UiDriver.REAL_WINDOWS;
        private Integer freeplayMaxSteps;
        private Long freeplayMaxDurationMs;
        private Consumer<FreeplayBudget.Termination> freeplayTerminationListener;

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

        public Config timeoutMs(long timeoutMs) {
            if (timeoutMs < 1 || timeoutMs > 30000) throw new IllegalArgumentException("Invalid execution timeout");
            this.timeoutMs = timeoutMs;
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

        /** Enables a server-enforced step and wall-clock budget for bounded freeplay in simulation. */
        public Config freeplayBudget(int maxSteps, long maxDurationMs) {
            return freeplayBudget(maxSteps, maxDurationMs, null);
        }

        public Config freeplayBudget(int maxSteps, long maxDurationMs,
                                     Consumer<FreeplayBudget.Termination> onTerminate) {
            if (maxSteps < 1 || maxSteps > FreeplayBudget.MAX_STEPS_CEILING) {
                throw new IllegalArgumentException(
                        "Freeplay maxSteps must be between 1 and " + FreeplayBudget.MAX_STEPS_CEILING);
            }
            if (maxDurationMs < FreeplayBudget.MIN_DURATION_MS || maxDurationMs > FreeplayBudget.MAX_DURATION_MS) {
                throw new IllegalArgumentException(
                        "Freeplay maxDurationMs must be between " + FreeplayBudget.MIN_DURATION_MS + " and "
                                + FreeplayBudget.MAX_DURATION_MS);
            }
            this.freeplayMaxSteps = maxSteps;
            this.freeplayMaxDurationMs = maxDurationMs;
            this.freeplayTerminationListener = onTerminate;
            return this;
        }
    }

    private final Config cfg;
    private final UiDriver driver;
    private final EdtExecutor edt;
    private final HoldCoordinator holds;
    private final Redactor redactor = new Redactor();
    private final ReentrantLock opLock = new ReentrantLock();
    private final ExecutionJournal journal = new ExecutionJournal(redactor);
    private final Set<ClientContext> clients = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final CoverageTracker coverage = new CoverageTracker();
    private final FreeplayBudget freeplay;
    private final FixtureLoader fixtures;
    private final OperationExecutor operations;
    private final CaptureStore audio;
    private volatile ClientContext scenarioClient;
    private volatile List<Map<String, Object>> lastKnownTree;

    public DriveEngine(Config config) {
        Objects.requireNonNull(config, "config");
        this.cfg = new Config().roots(config.roots).adapters(config.adapters).fixturesDir(config.fixturesDir)
                .surface(config.surface).appDisplayName(config.appDisplayName).timeoutMs(config.timeoutMs)
                .edtTimeoutMs(config.edtTimeoutMs).leases(config.defaultLeaseMs, config.maxLeaseMs)
                .modalProbe(config.modalProbe);
        if (config.freeplayMaxSteps != null) {
            this.cfg.freeplayBudget(config.freeplayMaxSteps, config.freeplayMaxDurationMs,
                    config.freeplayTerminationListener);
        }
        if (cfg.roots.isEmpty()) throw new IllegalArgumentException("A root component is required");
        driver = new UiDriver(cfg.roots, cfg.modalProbe);
        edt = new EdtExecutor(cfg.edtTimeoutMs, journal);
        fixtures = new FixtureLoader(cfg.fixturesDir, cfg.adapters, edt);
        holds = new HoldCoordinator(driver, edt, cfg.adapters, journal);
        audio = new CaptureStore(edt, cfg.adapters);
        freeplay = cfg.freeplayMaxSteps == null ? null
                : new FreeplayBudget(cfg.freeplayMaxSteps, cfg.freeplayMaxDurationMs, cfg.freeplayTerminationListener);
        operations = new OperationExecutor(cfg, driver, edt, holds, audio, fixtures, journal, redactor, clients,
                coverage, freeplay);
    }

    // ------------------------------------------------------------------ public API

    public synchronized ClientContext connect(String actor) {
        if (operations.closed || clients.size() >= 32 || actor == null || actor.isBlank()) {
            throw new DriveException(DriveError.NOT_PERMITTED, "A running engine and an actor are required");
        }
        ClientContext client = new ClientContext(this, actor);
        clients.add(client);
        return client;
    }

    void disconnect(ClientContext client) {
        if (clients.remove(client)) {
            client.disconnected = true;
            holds.owned(client).forEach(h -> holds.release(h, "system", "disconnect"));
        }
    }

    private void requireClient(ClientContext client) {
        if (client == null || !clients.contains(client)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Unknown or disconnected client");
        }
    }

    private Context interactive(ClientContext client) {
        requireClient(client);
        return new Context(client, null, cfg.timeoutMs, true);
    }

    /** Executes one interactive step. A press made this way takes a wall-clock lease. */
    public Map<String, Object> step(Step step, ClientContext client) {
        return locked(() -> operations.execute(step, ScenarioOps.Block.INTERACTIVE, interactive(client)));
    }

    public Map<String, Object> loadFixture(String name, ClientContext client) {
        Step step = Step.of(ScenarioOps.SETUP_FIXTURE, Map.of("name", name));
        return locked(() -> operations.execute(step, ScenarioOps.Block.SETUP, interactive(client)));
    }

    /** Runs a scenario from start to cleanup and returns the full report. */
    public RunReport run(Scenario scenario, Map<String, ?> params) {
        return run(scenario, params, null);
    }

    /** Runs a scenario with an optional Java-only post-step observer (used for offline guide generation). */
    public RunReport run(Scenario scenario, Map<String, ?> params, StepObserver observer) {
        return locked(() -> {
            String runId = scenario.name() + "-" + java.util.UUID.randomUUID();
            journal.startRun(runId);
            try {
                RunReport report = new RunReport(runId, scenario.name(), scenario.sha256(), "scenario");
                report.environment(MODE_SIM, cfg.surface, clockMode(), audio.sampleRate);
                Context ctx = new Context(new ClientContext(this, "scenario"), report, cfg.timeoutMs, false);
                scenarioClient = ctx.client;
                report.origin(journal.instanceId, ctx.client.id, fixtures.generation(), audio.frame);
                try {
                    if (freeplay != null) {
                        freeplay.checkAndConsume(Math.max(1, scenario.steps().size()));
                    }
                    operations.requireNoForeignHolds();
                    checkRequirements(scenario);
                } catch (DriveException e) {
                    report.fail(RunReport.ERROR, "(requirements)", e.toMap());
                    journal.finish(report, audio.frame);
                    return report;
                }
                ScenarioRunner.run(scenario, params, executorFor(ctx, observer), report);
                journal.finish(report, audio.frame);
                return report;
            } finally {
                journal.endRun(runId);
            }
        });
    }

    /**
     * Runs an ad-hoc list of steps in one call, on the audio clock, releasing its holds at the
     * end. Because nothing waits on the caller between steps, the result does not depend on how
     * long the caller takes to think.
     */
    public RunReport sequence(List<Step> steps, ClientContext client) {
        return locked(() -> {
            requireClient(client);
            String runId = "sequence-" + java.util.UUID.randomUUID();
            journal.startRun(runId);
            try {
                RunReport report = new RunReport(runId, "sequence", null, client.actor);
                report.environment(MODE_SIM, cfg.surface, clockMode(), audio.sampleRate);
                report.origin(journal.instanceId, client.id, fixtures.generation(), audio.frame);
                if (fixtures.loaded() != null) report.addFixture(fixtures.loaded().name(), fixtures.loaded().sha256());
                if (steps.size() > MAX_SEQUENCE_STEPS) {
                    report.fail(RunReport.ERROR, "(sequence)", new DriveException(DriveError.NOT_PERMITTED,
                            "A sequence may contain at most " + MAX_SEQUENCE_STEPS + " steps").toMap());
                    journal.finish(report, audio.frame);
                    return report;
                }
                try {
                    boolean allReleases = !steps.isEmpty()
                            && steps.stream().allMatch(s -> OperationExecutor.isReleaseOp(s.op()));
                    if (freeplay != null && !allReleases) {
                        freeplay.checkAndConsume(Math.max(1, steps.size()));
                    }
                    operations.requireNoForeignHolds();
                } catch (DriveException e) {
                    report.fail(RunReport.ERROR, "(requirements)", e.toMap());
                    journal.finish(report, audio.frame);
                    return report;
                }
                Context ctx = new Context(client, report, cfg.timeoutMs, true);
                ScenarioRunner.runSequence(List.copyOf(steps), executorFor(ctx, null), report);
                if (!client.disconnected) client.captures.putAll(report.captures());
                journal.finish(report, audio.frame);
                return report;
            } finally {
                journal.endRun(runId);
            }
        });
    }

    /** Describes tagged controls whose ID equals {@code scope} or lies under it. */
    public List<Map<String, Object>> tree(String scope) {
        return locked(() -> treeUnlocked(scope));
    }

    /** Current adapter state, limited to paths starting with one of {@code prefixes} if any are given. */
    public Map<String, Object> observe(String... prefixes) {
        return locked(() -> {
            Map<String, Object> all = operations.observeUnlocked();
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
        // Only an exclusive offscreen surface can claim an untouched start. The
        // operator can mutate a visible cockpit independently at frame zero.
        status.put("cleanStart", "offscreen".equals(cfg.surface) && operations.cleanStart);
        status.put("baselinePolicy", "load_and_validate_fixture");
        status.put("instanceId", journal.instanceId);
        status.put("degraded", edt.degraded() || holds.recovering());
        if (edt.degraded()) {
            status.put("inFlight", edt.inFlightLabel());
        }
        List<Map<String, Object>> held = new ArrayList<>();
        for (Hold h : holds.owned(null)) {
            held.add(h.toMap());
        }
        status.put("holds", held);
        status.put("fixturesAvailable", fixtures.availableFixtures());
        status.put("fixtureGeneration", fixtures.generation());
        Fixture loaded = fixtures.loaded();
        status.put("fixturesLoaded", loaded == null ? List.of() : List.of(loaded.name()));
        Long frame = audio.frame;
        if (frame != null) {
            status.put("frame", frame);
        }
        status.put("coverage", coverageSnapshotForStatus());
        if (freeplay != null) {
            status.put("freeplay", freeplay.toMap());
        }
        status.put("notPermitted", List.of(
                "controls without a Drive ID, including arming, device selection, file dialogs, profiles and settings",
                "setup operations outside a fixture or a scenario setup block",
                "advancing an audio engine that has its own clock"));
        return status;
    }

    /** Current UI control and action coverage snapshot. */
    public Map<String, Object> coverage() {
        return coverageSnapshotForStatus();
    }

    /** Returns the configured freeplay budget, or {@code null} if freeplay limits are disabled. */
    public FreeplayBudget freeplayBudget() {
        return freeplay;
    }

    private Map<String, Object> coverageSnapshotForStatus() {
        if (edt.degraded() || operations.closed || holds.recovering()
                || (freeplay != null && freeplay.isTerminated())) {
            return coverage.snapshot(lastKnownTree);
        }
        List<Map<String, Object>> liveTree = lastKnownTree;
        if (opLock.tryLock()) {
            try {
                if (!edt.degraded() && !operations.closed) {
                    List<Map<String, Object>> fresh = snapshotTreeWithoutJournaling();
                    if (fresh != null) {
                        liveTree = fresh;
                        lastKnownTree = fresh;
                    }
                }
            } finally {
                opLock.unlock();
            }
        }
        return coverage.snapshot(liveTree);
    }

    private List<Map<String, Object>> snapshotTreeWithoutJournaling() {
        java.util.concurrent.Callable<List<Map<String, Object>>> read = () -> {
            List<Map<String, Object>> out = new ArrayList<>();
            for (UiNode node : driver.tree(null)) {
                Map<String, Object> map = node.toMap();
                if (map.get("text") instanceof String text) {
                    map.put("text", redactor.redact(text));
                }
                out.add(map);
            }
            return out;
        };
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            try {
                return read.call();
            } catch (Exception ignored) {
                return null;
            }
        }
        var done = new java.util.concurrent.CompletableFuture<List<Map<String, Object>>>();
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (done.isDone() || operations.closed) {
                return;
            }
            try {
                done.complete(read.call());
            } catch (Throwable t) {
                done.complete(null);
            }
        });
        try {
            return done.get(Math.min(250L, cfg.edtTimeoutMs), TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            done.cancel(false);
            return null;
        }
    }

    /** A copy of the journal: every step and system event, oldest first. */
    public List<Map<String, Object>> journal() {
        return journal.events();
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

    /** Stable unique identifier for this running engine instance. */
    public String instanceId() {
        return journal.instanceId;
    }

    /** True when {@code client} currently owns a capture named {@code name}. */
    public boolean hasCapture(ClientContext client, String name) {
        return locked(() -> {
            requireClient(client);
            return name != null && client.captures.containsKey(name);
        });
    }

    /**
     * Compares two named captures owned by {@code client}, returning per-tap {@code changeDb},
     * {@code residualDb} and {@code bitExact} metrics.
     */
    public Map<String, Object> compareCaptures(ClientContext client, String fromName, String toName) {
        return locked(() -> {
            requireClient(client);
            com.studio.drive.audio.Capture from = client.captures.get(fromName);
            if (from == null) {
                throw new DriveException(DriveError.INVALID_VALUE, "Unknown capture '" + fromName + "'");
            }
            com.studio.drive.audio.Capture to = client.captures.get(toName);
            if (to == null) {
                throw new DriveException(DriveError.INVALID_VALUE, "Unknown capture '" + toName + "'");
            }
            Map<String, Object> taps = new LinkedHashMap<>();
            for (String tap : to.taps().keySet()) {
                float[] a = from.tap(tap);
                float[] b = to.tap(tap);
                if (a == null || b == null) {
                    continue;
                }
                Map<String, Object> stats = new LinkedHashMap<>();
                double change = com.studio.drive.audio.PcmStats.changeDb(a, b);
                double residual = com.studio.drive.audio.PcmStats.residualDb(a, b);
                stats.put("changeDb", Double.isNaN(change) ? null : com.studio.drive.audio.PcmStats.round(change, 4));
                stats.put("residualDb",
                        Double.isNaN(residual) ? null : com.studio.drive.audio.PcmStats.round(residual, 2));
                stats.put("bitExact", com.studio.drive.audio.PcmStats.bitExact(a, b));
                taps.put(tap, stats);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("from", fromName);
            out.put("to", toName);
            out.put("taps", taps);
            return Snapshots.copy(out);
        });
    }

    /** A close request can return pending. Window owners must keep Swing and storage
     * available until this signal, including through nested listener dispatch. */
    public java.util.concurrent.CompletionStage<Void> holdsDrained() {
        return java.util.concurrent.CompletableFuture.allOf(
                holds.drained().toCompletableFuture(),
                edt.drained()
        ).minimalCompletionStage();
    }

    @Override
    public void close() {
        synchronized (this) {
            operations.closed = true;
            edt.stop();
            var current = scenarioClient;
            if (current != null) current.disconnected = true;
            clients.forEach(c -> c.disconnected = true);
            clients.clear();
        }
        // A window may be closing on the EDT while another caller awaits a release.
        holds.close();
    }

    private ScenarioRunner.Executor executorFor(Context ctx, StepObserver observer) {
        StepContext stepContext = observer == null ? null : new StepContext() {
            @Override
            public List<Map<String, Object>> tree(String scope) {
                return treeUnlocked(scope);
            }

            @Override
            public Map<String, Object> state() {
                return operations.observeUnlocked();
            }

            @Override
            public BufferedImage paintScope(String scope, int paddingPx) {
                return paintScopeUnlocked(scope, paddingPx);
            }
        };
        return new ScenarioRunner.Executor() {
            @Override
            public Map<String, Object> execute(Step step, ScenarioOps.Block block) {
                return operations.execute(step, block, ctx);
            }

            @Override
            public Map<String, Object> snapshot() {
                Map<String, Object> snap = new LinkedHashMap<>();
                snap.put("tree", treeUnlocked(null));
                snap.put("state", operations.observeUnlocked());
                return snap;
            }

            @Override
            public void validate(Step step, ScenarioOps.Block block) {
                operations.validate(step, block, ctx);
            }

            @Override
            public List<Map<String, Object>> releaseOwnedHolds() {
                List<Map<String, Object>> entries = new ArrayList<>();
                for (Hold hold : holds.owned(ctx.client)) {
                    Map<String, Object> entry = holds.release(hold, ctx.client.actor, "run_end");
                    entries.add(entry);
                }
                return entries;
            }

            @Override
            public void afterStep(Step step, Map<String, Object> entry) {
                if (observer != null) {
                    observer.afterStep(step, entry, stepContext);
                }
            }
        };
    }

    private BufferedImage paintScopeUnlocked(String scope, int paddingPx) {
        return edt.call("paintScope " + scope, () -> {
            List<JComponent> targets = driver.componentsInScope(scope);
            if (targets.isEmpty()) {
                throw new DriveException(DriveError.UNKNOWN_TARGET,
                        "No tagged controls matched capture scope '" + scope + "'",
                        Map.of("scope", String.valueOf(scope)));
            }
            Component enclosingRoot = null;
            for (Component root : cfg.roots) {
                boolean contains = targets.stream().allMatch(
                        t -> t == root || javax.swing.SwingUtilities.isDescendingFrom(t, root));
                if (contains) {
                    enclosingRoot = root;
                    break;
                }
            }
            if (enclosingRoot == null) {
                enclosingRoot = cfg.roots.getFirst();
            }
            return UiCapture.paintScope(enclosingRoot, targets, paddingPx, redactor);
        });
    }

    private List<Map<String, Object>> treeUnlocked(String scope) {
        List<Map<String, Object>> result = edt.call("tree", () -> {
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
        if (scope == null || scope.isBlank()) {
            lastKnownTree = result;
        }
        return result;
    }

    private void checkRequirements(Scenario scenario) {
        if (scenario.requiredMode() != null && !MODE_SIM.equals(scenario.requiredMode())) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Scenario requires mode '" + scenario.requiredMode() + "' but this instance runs in '"
                            + MODE_SIM + "'");
        }
        if ("wall".equals(scenario.requiredClock()) && audio.sampleRate != null) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Scenario requires a wall clock");
        }
        if ("drive".equals(scenario.requiredClock()) && audio.sampleRate == null) {
            throw new DriveException(DriveError.NO_AUDIO_PROBE,
                    "Scenario requires a Drive-owned audio clock, and none is available");
        }
    }

    private String clockMode() {
        return audio.sampleRate == null ? "wall" : "drive";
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
            if (operations.closed) throw new DriveException(DriveError.NOT_PERMITTED, "Drive has been shut down");
            edt.deadline(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(cfg.timeoutMs));
            return body.get();
        } finally {
            scenarioClient = null;
            edt.deadline(null);
            journal.clear();
            opLock.unlock();
            if (freeplay != null) {
                freeplay.flushTerminationCallback();
            }
        }
    }
}
