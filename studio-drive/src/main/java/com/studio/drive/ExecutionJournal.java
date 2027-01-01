package com.studio.drive;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.studio.drive.evidence.Redactor;
import com.studio.drive.scenario.RunReport;
import com.studio.drive.scenario.ScenarioOps;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;

/** One immutable, bounded trace. EDT callbacks retain the originating identity across timeouts. */
final class ExecutionJournal implements EdtExecutor.Listener {
    final String instanceId = UUID.randomUUID().toString();
    private final ArrayDeque<Map<String, Object>> events = new ArrayDeque<>();
    private final Map<String, List<Map<String, Object>>> runCleanups = new LinkedHashMap<>();
    private final Redactor redactor;
    private final ThreadLocal<Origin> current = new ThreadLocal<>();

    private record Origin(ClientContext client, String runId, String operationId) {}

    ExecutionJournal(Redactor redactor) {
        this.redactor = redactor;
    }

    Map<String, Object> begin(ClientContext client, String runId, Step step, ScenarioOps.Block block, Long frame) {
        var origin = new Origin(client, runId, UUID.randomUUID().toString());
        current.set(origin);
        var event = identity(origin);
        event.put("startNanos", System.nanoTime());
        event.put("startFrame", frame);
        event.put("block", block.name());
        var command = step.command();
        if (redactor.redact(command).equals(command)) {
            event.put("command", command);
        } else {
            event.put("replayable", false);
        }
        return event;
    }

    void clear() {
        current.remove();
    }

    private Map<String, Object> identity(Origin origin) {
        var entry = new LinkedHashMap<String, Object>();
        if (origin != null) {
            entry.put("clientId", origin.client.id);
            entry.put("runId", origin.runId);
            entry.put("operationId", origin.operationId);
        }
        return entry;
    }

    synchronized void startRun(String runId) {
        runCleanups.put(runId, new java.util.ArrayList<>());
    }

    synchronized void endRun(String runId) {
        runCleanups.remove(runId);
    }

    synchronized Map<String, Object> record(Map<String, Object> event) {
        var data = new LinkedHashMap<>(event);
        data.put("version", 1);
        data.put("instanceId", instanceId);
        data.put("endNanos", System.nanoTime());
        var snapshot = Snapshots.copy(redactor.redact(data));
        if (events.size() == 2000) events.removeFirst();
        events.add(snapshot);
        if ("cleanup_complete".equals(snapshot.get("event")) && snapshot.get("runId") instanceof String runId) {
            var retained = runCleanups.get(runId);
            if (retained != null) {
                retained.add(snapshot);
            }
        }
        return snapshot;
    }

    // Freeze under the same lock as completion so a genuinely late event stays journal-only,
    // while active-run safety completions remain available even if the diagnostic ring rolled over.
    synchronized void finish(RunReport report, Long frame) {
        var retained = runCleanups.remove(report.runId());
        if (retained != null) {
            retained.forEach(report::includeRelease);
        } else {
            for (var event : events) {
                if (report.runId().equals(event.get("runId")) && "cleanup_complete".equals(event.get("event"))) {
                    report.includeRelease(event);
                }
            }
        }
        report.finish(frame);
    }

    synchronized List<Map<String, Object>> events() {
        return List.copyOf(events);
    }

    @Override
    public EdtExecutor.Listener forTask() {
        var origin = current.get();
        return new EdtExecutor.Listener() {
            private void log(String event, String label, Throwable failure) {
                var entry = identity(origin);
                entry.put("actor", "system");
                entry.put("event", event);
                entry.put("label", label);
                entry.put("ok", failure == null && event.equals("late_completion"));
                if (failure != null) entry.put("error", String.valueOf(failure.getMessage()));
                record(entry);
            }

            @Override public void droppedAfterTimeout(String label) {
                log("dropped_after_timeout", label, null);
            }

            @Override public void lateCompletion(String label, Throwable failure) {
                log("late_completion", label, failure);
                if (origin != null) {
                    origin.client.notice("'" + label + "' finished after timeout" + (failure == null ? "." : " with an error."));
                }
            }
        };
    }

    @Override public void droppedAfterTimeout(String label) {
        forTask().droppedAfterTimeout(label);
    }

    @Override public void lateCompletion(String label, Throwable failure) {
        forTask().lateCompletion(label, failure);
    }
}
