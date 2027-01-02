package com.studio.drive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.studio.drive.DriveEngine.Config;
import com.studio.drive.HoldCoordinator.Hold;
import com.studio.drive.audio.Capture;
import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.Fixture;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.ScenarioOps;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;
import com.studio.drive.ui.UiDriver;

/** All entry points share this dispatch path and these preconditions. */
final class OperationExecutor {
    /** Who owns holds and captures for a group of steps. */
    static final class Context {
        final ClientContext client;
        final boolean leasedHolds;
        final RunReport report;
        final Map<String, Capture> captures;

        final ExecutionBudget budget;
        final String runId;

        Context(ClientContext client, RunReport report, long timeoutMs, boolean continuing) {
            runId = report == null ? java.util.UUID.randomUUID().toString() : report.runId();
            this.client = client;
            this.leasedHolds = report == null;
            this.report = report;
            this.captures = leasedHolds ? client.captures : new LinkedHashMap<>();
            if (continuing && !leasedHolds) captures.putAll(client.captures);
            this.budget = new ExecutionBudget(timeoutMs, captures);
        }
    }

    private final Config cfg;
    private final UiDriver driver;
    private final EdtExecutor edt;
    private final HoldCoordinator holds;
    private final CaptureStore audio;
    private final FixtureLoader fixtures;
    private final ExecutionJournal journal;
    private final Redactor redactor;
    private final Set<ClientContext> clients;
    private final CoverageTracker coverage;
    private final FreeplayBudget freeplay;
    private final AssertionEvaluator assertions;
    volatile boolean cleanStart = true;
    volatile boolean closed;

    OperationExecutor(Config cfg, UiDriver driver, EdtExecutor edt, HoldCoordinator holds, CaptureStore audio,
                      FixtureLoader fixtures, ExecutionJournal journal, Redactor redactor, Set<ClientContext> clients,
                      CoverageTracker coverage, FreeplayBudget freeplay) {
        this.cfg = cfg;
        this.driver = driver;
        this.edt = edt;
        this.holds = holds;
        this.audio = audio;
        this.fixtures = fixtures;
        this.journal = journal;
        this.redactor = redactor;
        this.clients = clients;
        this.coverage = coverage;
        this.freeplay = freeplay;
        assertions = new AssertionEvaluator(edt, driver, redactor, this::observeUnlocked);
    }

    void validate(Step step, ScenarioOps.Block block, Context ctx) {
        ctx.budget.check(ctx.client);
        ctx.budget.validate(step, block, edt, driver, audio.channels());
        if (step.op().equals("measure.capture") && clients.contains(ctx.client)) {
            long otherBytes = clients.stream().filter(c -> c != ctx.client)
                    .flatMap(c -> c.captures.values().stream()).mapToLong(Capture::bytes).sum();
            if (otherBytes + ctx.budget.captureBytes() > 64L << 20) {
                throw new DriveException(DriveError.NOT_PERMITTED, "Engine capture storage exhausted");
            }
        }
    }

    Map<String, Object> execute(Step step, ScenarioOps.Block block, Context ctx) {
        long started = System.nanoTime();
        Map<String, Object> entry = journal.begin(ctx.client, ctx.runId, step, block, audio.frame);
        if (step.id() != null) {
            entry.put("step", step.id());
        }
        entry.put("op", String.valueOf(step.op()));
        ScenarioOps.Kind kind = ScenarioOps.kindOf(step.op());
        entry.put("path", kind == null ? "unknown" : kind.key());
        entry.put("actor", ctx.client.actor);
        if (step.get("target") instanceof String target) {
            entry.put("target", target);
        }
        Map<String, Object> stages = new LinkedHashMap<>();
        try {
            if (closed || ctx.client.disconnected) {
                throw new DriveException(DriveError.NOT_PERMITTED, "Drive has been shut down");
            }
            if (freeplay != null && ctx.report == null && !isReleaseOp(step.op())) {
                freeplay.checkAndConsume(1);
            }
            if (ctx.report == null) validate(step, block, ctx);
            if (!step.op().equals("ui.release") && !step.op().equals("ui.releaseOwnedHolds")) {
                ctx.budget.check(ctx.client);
            }
            if (holds.recovering() && !step.op().equals("ui.release") && !step.op().equals("ui.releaseOwnedHolds")) {
                throw new DriveException(DriveError.BUSY, "A hold still requires recovery");
            }
            if ((kind == ScenarioOps.Kind.UI && !step.op().equals("ui.release")
                    && !step.op().equals("ui.releaseOwnedHolds")) || kind == ScenarioOps.Kind.AUDIO) {
                requireWriter(ctx.client);
            }
            switch (kind) {
                case UI -> {
                    executeUi(step, ctx, ctx.client.actor, entry, stages);
                    assertions.observeEffect(step, ctx, entry, stages);
                }
                case DOMAIN -> executeSetup(step, ctx, entry);
                case AUDIO -> {
                    cleanStart = false;
                    audio.render(step, ctx, entry, fixtures.generation());
                }
                case WAIT -> assertions.observeEffect(step, ctx, entry, stages);
                case ASSERT -> assertions.executeAssert(step, ctx, entry, stages);
                default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown operation " + step.op());
            }
            entry.put("ok", true);
        } catch (DriveException e) {
            entry.put("ok", false);
            var error = e.toMap();
            if (e.error() == DriveError.CANCELLED && !error.containsKey("outcome")) {
                if (stages.containsKey("dispatched")) error.put("outcome", "dispatched");
                else if (kind == ScenarioOps.Kind.AUDIO) {
                    error.put("outcome", java.util.Objects.equals(entry.get("startFrame"), audio.frame)
                            ? EdtExecutor.OUTCOME_NOT_STARTED : "partial");
                } else if (kind == ScenarioOps.Kind.UI && !entry.containsKey("hold")) {
                    error.put("outcome", Boolean.TRUE.equals(stages.get("accepted"))
                            ? "dispatched_listener_failed" : EdtExecutor.OUTCOME_NOT_STARTED);
                }
            } else if (Boolean.TRUE.equals(stages.get("accepted")) && !stages.containsKey("dispatched")
                    && !error.containsKey("outcome")) {
                error.put("outcome", "dispatched_listener_failed");
            }
            entry.put("error", redactor.redact(error));
            if (kind == ScenarioOps.Kind.UI && !stages.containsKey("accepted")) {
                stages.put("accepted", false);
            }
            if (kind == ScenarioOps.Kind.ASSERT) {
                stages.put("verified", false);
            }
        } catch (RuntimeException e) {
            entry.put("ok", false);
            var error = new DriveException(DriveError.INTERNAL_ERROR,
                    e.getClass().getSimpleName() + ": " + e.getMessage()).toMap();
            if (Boolean.TRUE.equals(stages.get("accepted")) && !stages.containsKey("dispatched")) {
                error.put("outcome", "dispatched_listener_failed");
            }
            entry.put("error", redactor.redact(error));
        }
        if (!stages.isEmpty()) {
            entry.put("stages", stages);
        }
        // The instance stops being a clean start once something reached the application, or might have.
        boolean applied = Boolean.TRUE.equals(stages.get("accepted"))
                || stages.containsKey("dispatched")
                || (kind == ScenarioOps.Kind.AUDIO && Boolean.TRUE.equals(entry.get("ok")))
                || (kind == ScenarioOps.Kind.DOMAIN && Boolean.TRUE.equals(entry.get("ok")))
                || (entry.get("error") instanceof Map<?, ?> err
                        && EdtExecutor.OUTCOME_IN_FLIGHT.equals(err.get("outcome")));
        if (applied) {
            cleanStart = false;
        }
        if (kind == ScenarioOps.Kind.UI && stages.containsKey("dispatched")) {
            coverage.recordDispatch(step);
        }
        Long frame = audio.frame;
        entry.put("endFrame", frame);
        if (frame != null) {
            entry.put("frame", frame);
        }
        entry.put("fixtureGeneration", fixtures.generation());
        entry.put("wallMs", (System.nanoTime() - started) / 1_000_000L);
        journal.clear();
        Map<String, Object> recorded = journal.record(entry);
        checkFreeplayStuckState(ctx, recorded);
        return recorded;
    }

    static boolean isReleaseOp(String op) {
        return "ui.release".equals(op) || "ui.releaseOwnedHolds".equals(op);
    }

    private void checkFreeplayStuckState(Context ctx, Map<String, Object> recorded) {
        if (freeplay == null || freeplay.isTerminated()) {
            return;
        }
        Object errObj = recorded.get("error");
        String code = errObj instanceof Map<?, ?> m && m.get("code") instanceof String s ? s : null;
        String msg = errObj instanceof Map<?, ?> m && m.get("message") instanceof String s ? s : null;
        if (DriveError.EDT_TIMEOUT.code().equals(code) || edt.degraded()) {
            releaseClientHoldsOnStuck(ctx.client);
            freeplay.markStuck(FreeplayBudget.REASON_STUCK_EDT,
                    code == null ? DriveError.EDT_TIMEOUT.code() : code,
                    msg == null ? "EDT degraded during freeplay" : msg);
        } else if (holds.recovering()) {
            freeplay.markStuck(FreeplayBudget.REASON_STUCK_HOLD,
                    code == null ? DriveError.BUSY.code() : code,
                    msg == null ? "Hold entered recovery during freeplay" : msg);
        } else if (DriveError.BLOCKED_BY_MODAL.code().equals(code)) {
            releaseClientHoldsOnStuck(ctx.client);
            freeplay.markStuck(FreeplayBudget.REASON_STUCK_MODAL, code,
                    msg == null ? "Unexpected modal dialog blocked freeplay" : msg);
        }
    }

    private void releaseClientHoldsOnStuck(ClientContext client) {
        if (client == null) {
            return;
        }
        for (Hold hold : holds.owned(client)) {
            holds.release(hold, "system", "freeplay_stuck");
        }
    }

    private void executeUi(Step step, Context ctx, String actor, Map<String, Object> entry,
                           Map<String, Object> stages) {
        String op = step.op();
        if (op.equals("ui.releaseOwnedHolds")) {
            List<Map<String, Object>> released = new ArrayList<>();
            boolean allOk = true;
            for (Hold hold : holds.owned(ctx.client)) {
                Map<String, Object> r = holds.release(hold, actor, "release_owned", ctx.runId, (String) entry.get("operationId"));
                released.add(r);
                allOk &= Boolean.TRUE.equals(r.get("ok"));
            }
            stages.put("accepted", true);
            entry.put("detail", Map.of("released", released));
            stages.put("dispatched", Map.of("releases", released.size()));
            if (!allOk) {
                throw new DriveException(DriveError.INTERNAL_ERROR, "Not every owned hold could be released");
            }
            return;
        }

        String target = step.string("target");
        Map<String, Object> dispatched;
        Runnable authorize = () -> {
            checkDispatch(ctx);
            stages.put("accepted", true);
        };
        switch (op) {
            case "ui.select" -> dispatched = edt.call(op + " " + target,
                    () -> driver.select(target, step.string("option"), authorize));
            case "ui.click" -> dispatched = edt.call(op + " " + target, () -> driver.click(target, authorize));
            case "ui.set" -> dispatched = edt.call(op + " " + target,
                    () -> driver.set(target, step.number("value"), authorize));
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
                dispatched = holds.press(target, ctx.client, leaseMs, ctx.runId, entry, stages);
            }
            case "ui.release" -> {
                Hold hold = holds.require(target, ctx.client);
                stages.put("accepted", true);
                Map<String, Object> released = holds.release(hold, actor, "explicit", ctx.runId, (String) entry.get("operationId"));
                entry.put("hold", hold.id);
                entry.put("pressOperationId", hold.pressId);
                entry.put("cleanup", released.get("cleanup"));
                @SuppressWarnings("unchecked")
                Map<String, Object> d = (Map<String, Object>) released.get("dispatched");
                if (d != null) {
                    stages.put("dispatched", d);
                }
                if (!Boolean.TRUE.equals(released.get("ok"))) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> error = new LinkedHashMap<>((Map<String, Object>) released.get("error"));
                    if (d != null && !error.containsKey("outcome")) {
                        error.put("outcome", "domain_fallback".equals(released.get("cleanup"))
                                ? "recovered_by_fallback" : "dispatched_unconfirmed");
                    }
                    throw rethrow(error);
                }
                dispatched = d;
            }
            default -> throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown UI operation " + op);
        }
        stages.put("accepted", true);
        stages.put("dispatched", dispatched);
        if (ctx.report != null && !holds.owned(ctx.client).isEmpty()) {
            // Hierarchy watchers defer safety release until the tree mutation returns.
            // Let those callbacks run before testing recovery on the next command.
            edt.call("settle UI safety callbacks", () -> null);
        }
    }

    private void executeSetup(Step step, Context ctx, Map<String, Object> entry) {
        requireNoForeignHolds();
        Fixture fixture = fixtures.load(step.string("name"), () -> checkDispatch(ctx), () -> {
            clients.forEach(c -> c.captures.clear());
            ctx.captures.clear();
            cleanStart = false;
        }, audio::confirmFrame);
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
        detail.put("generation", fixtures.generation());
        entry.put("detail", detail);
    }

    Map<String, Object> observeUnlocked() {
        return edt.call("observe", () -> {
            Map<String, Object> all = new TreeMap<>();
            for (DriveAdapter adapter : cfg.adapters) {
                all.putAll(adapter.observe());
            }
            return all;
        });
    }

    // The operation lock excludes new writers, but disconnect and safety cleanup
    // do not take it. Check authority again on Swing immediately before mutation.
    private void checkDispatch(Context ctx) {
        if (closed || ctx.client.disconnected) {
            throw new DriveException(DriveError.CANCELLED, "Dispatch cancelled",
                    Map.of("outcome", EdtExecutor.OUTCOME_NOT_STARTED));
        }
        ctx.budget.check(ctx.client);
        requireWriter(ctx.client);
        cleanStart = false;
    }

    private void requireWriter(ClientContext client) {
        if (holds.owned(null).stream().anyMatch(hold -> hold.client != client)) {
            throw new DriveException(DriveError.NOT_PERMITTED, "Another client owns the active gesture");
        }
        if (holds.recovering()) {
            throw new DriveException(DriveError.BUSY, "A hold still requires recovery");
        }
    }

    void requireNoForeignHolds() {
        List<Hold> existing = holds.owned(null);
        if (!existing.isEmpty()) {
            throw new DriveException(DriveError.NOT_PERMITTED,
                    "Release interactive holds before starting a run: " + existing.get(0).target,
                    Map.of("target", existing.get(0).target));
        }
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
}
