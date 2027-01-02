package com.studio.drive;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Server-enforced step and wall-clock budget for bounded freeplay sessions in simulation.
 *
 * <p>Disabled by default unless explicitly configured on {@link DriveEngine.Config}. Read-only
 * queries and safety hold releases ({@code ui.release}, {@code ui.releaseOwnedHolds}) are exempt
 * from budget refusal so cleanup and diagnostics always succeed.
 */
public final class FreeplayBudget {

    public static final int MAX_STEPS_CEILING = 10_000;
    public static final long MIN_DURATION_MS = 100L;
    public static final long MAX_DURATION_MS = 3_600_000L;

    public static final String REASON_STEP_BUDGET = "step_budget_exhausted";
    public static final String REASON_TIME_BUDGET = "time_budget_exhausted";
    public static final String REASON_STUCK_EDT = "stuck_edt_timeout";
    public static final String REASON_STUCK_HOLD = "stuck_hold_recovery";
    public static final String REASON_STUCK_MODAL = "stuck_modal";

    /** Immutable summary emitted once when a bounded freeplay session ends. */
    public record Termination(
            String reason,
            int usedSteps,
            int maxSteps,
            long elapsedMs,
            long maxDurationMs,
            String triggerErrorCode,
            String triggerMessage
    ) {
    }

    private final int maxSteps;
    private final long maxDurationMs;
    private final long maxDurationNanos;
    private final long startedNanos;
    private final Consumer<Termination> onTerminate;

    private int usedSteps;
    private boolean terminated;
    private Termination termination;
    private Termination pendingNotification;
    private String evidencePath;
    private String candidatePath;

    FreeplayBudget(int maxSteps, long maxDurationMs, Consumer<Termination> onTerminate) {
        if (maxSteps < 1 || maxSteps > MAX_STEPS_CEILING) {
            throw new IllegalArgumentException("Freeplay maxSteps must be between 1 and " + MAX_STEPS_CEILING);
        }
        if (maxDurationMs < MIN_DURATION_MS || maxDurationMs > MAX_DURATION_MS) {
            throw new IllegalArgumentException(
                    "Freeplay maxDurationMs must be between " + MIN_DURATION_MS + " and " + MAX_DURATION_MS);
        }
        this.maxSteps = maxSteps;
        this.maxDurationMs = maxDurationMs;
        this.maxDurationNanos = TimeUnit.MILLISECONDS.toNanos(maxDurationMs);
        this.startedNanos = System.nanoTime();
        this.onTerminate = onTerminate;
    }

    synchronized void checkAndConsume(int stepCount) {
        if (stepCount < 0) {
            throw new IllegalArgumentException("stepCount must be non-negative");
        }
        if (terminated) {
            throw exhaustedException("Freeplay session terminated (" + termination.reason() + ")");
        }
        long elapsedNanos = Math.max(0L, System.nanoTime() - startedNanos);
        if (elapsedNanos >= maxDurationNanos) {
            terminateLocked(REASON_TIME_BUDGET, DriveError.BUDGET_EXHAUSTED.code(),
                    "Freeplay time budget of " + maxDurationMs + " ms exhausted");
            throw exhaustedException("Freeplay time budget of " + maxDurationMs + " ms exhausted");
        }
        if (usedSteps + stepCount > maxSteps) {
            terminateLocked(REASON_STEP_BUDGET, DriveError.BUDGET_EXHAUSTED.code(),
                    "Freeplay step budget of " + maxSteps + " steps exhausted");
            throw exhaustedException("Freeplay step budget of " + maxSteps + " steps exhausted");
        }
        usedSteps += stepCount;
    }

    synchronized void markStuck(String reason, String errorCode, String message) {
        if (!terminated) {
            terminateLocked(reason, errorCode, message);
        }
    }

    /** Delivers any queued termination event outside the engine operation lock. */
    void flushTerminationCallback() {
        Termination event;
        synchronized (this) {
            event = pendingNotification;
            pendingNotification = null;
        }
        if (event != null && onTerminate != null) {
            onTerminate.accept(event);
        }
    }

    public synchronized void recordArtifacts(String evidencePath, String candidatePath) {
        if (evidencePath != null && !evidencePath.isBlank()) {
            this.evidencePath = evidencePath;
        }
        if (candidatePath != null && !candidatePath.isBlank()) {
            this.candidatePath = candidatePath;
        }
    }

    public synchronized boolean isTerminated() {
        return terminated;
    }

    public synchronized Termination termination() {
        return termination;
    }

    synchronized Map<String, Object> toMap() {
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(Math.max(0L, System.nanoTime() - startedNanos));
        long remainingMs = Math.max(0L, maxDurationMs - elapsedMs);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("active", !terminated);
        out.put("maxSteps", maxSteps);
        out.put("usedSteps", usedSteps);
        out.put("remainingSteps", Math.max(0, maxSteps - usedSteps));
        out.put("maxDurationMs", maxDurationMs);
        out.put("elapsedMs", elapsedMs);
        out.put("remainingMs", remainingMs);
        out.put("terminated", terminated);
        if (termination != null) {
            out.put("terminationReason", termination.reason());
        }
        if (evidencePath != null) {
            out.put("evidence", evidencePath);
        }
        if (candidatePath != null) {
            out.put("candidate", candidatePath);
        }
        return Snapshots.copy(out);
    }

    private void terminateLocked(String reason, String errorCode, String message) {
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(Math.max(0L, System.nanoTime() - startedNanos));
        terminated = true;
        termination = new Termination(reason, usedSteps, maxSteps, elapsedMs, maxDurationMs, errorCode, message);
        pendingNotification = termination;
    }

    private DriveException exhaustedException(String message) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("reason", termination.reason());
        details.put("usedSteps", usedSteps);
        details.put("maxSteps", maxSteps);
        details.put("maxDurationMs", maxDurationMs);
        return new DriveException(DriveError.BUDGET_EXHAUSTED, message, details);
    }
}
