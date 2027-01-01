package com.studio.drive.scenario;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.studio.drive.audio.Capture;

/**
 * Everything one run did and found: every step with its stages, the captures it took, and the
 * verdict. This is the object evidence is written from.
 */
public final class RunReport {

    /** Every assertion verified. */
    public static final String PASSED = "passed";
    /** An expectation about the application was not met. */
    public static final String FAILED = "failed";
    /** The run could not be carried out as written (bad request, scenario or environment). */
    public static final String ERROR = "error";
    /** The run finished but contained no assertions, so nothing was verified. */
    public static final String COMPLETED_UNVERIFIED = "completed_unverified";

    private final String runId;
    private final String name;
    private final String sourceSha256;
    private final String actor;
    private final long startedAtEpochMs = System.currentTimeMillis();
    private final long startedNanos = System.nanoTime();

    private final List<Map<String, Object>> steps = new ArrayList<>();
    private final List<Map<String, Object>> cleanup = new ArrayList<>();
    private final Map<String, Capture> captures = new LinkedHashMap<>();
    private final Map<String, String> fixtures = new LinkedHashMap<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private Map<String, Object> params = Map.of();

    private String mode;
    private String surface;
    private String clock;
    private Long endFrame;
    private Integer sampleRate;

    private String result;
    private String failedStep;
    private Map<String, Object> failure;
    private Map<String, Object> before;
    private Map<String, Object> after;
    private Map<String, Object> atFailure;
    private BufferedImage failureImage;
    private long durationMs;

    public RunReport(String runId, String name, String sourceSha256, String actor) {
        this.runId = runId;
        this.name = name;
        this.sourceSha256 = sourceSha256;
        this.actor = actor;
        for (ScenarioOps.Kind kind : ScenarioOps.Kind.values()) {
            counts.put(kind.key(), 0);
        }
    }

    // ------------------------------------------------------------------ recording

    public void environment(String mode, String surface, String clock, Integer sampleRate) {
        this.mode = mode;
        this.surface = surface;
        this.clock = clock;
        this.sampleRate = sampleRate;
    }

    public void params(Map<String, Object> resolved) {
        this.params = new LinkedHashMap<>(resolved);
    }

    public void addStep(Map<String, Object> entry) {
        steps.add(entry);
        count(entry);
    }

    public void addCleanup(Map<String, Object> entry) {
        cleanup.add(entry);
    }

    public void addCapture(Capture capture) {
        captures.put(capture.name(), capture);
    }

    public void addFixture(String fixtureName, String sha256) {
        fixtures.put(fixtureName, sha256);
    }

    public void snapshots(Map<String, Object> before, Map<String, Object> after) {
        if (before != null) {
            this.before = before;
        }
        if (after != null) {
            this.after = after;
        }
    }

    public void failureSnapshot(Map<String, Object> state, BufferedImage image) {
        this.atFailure = state;
        this.failureImage = image;
    }

    public void fail(String verdict, String stepId, Map<String, Object> error) {
        if (this.result == null) {
            this.result = verdict;
            this.failedStep = stepId;
            this.failure = error;
        }
    }

    public void finish(Long endFrame) {
        this.endFrame = endFrame;
        this.durationMs = (System.nanoTime() - startedNanos) / 1_000_000L;
        if (result == null) {
            result = counts.get(ScenarioOps.Kind.ASSERT.key()) > 0 ? PASSED : COMPLETED_UNVERIFIED;
        }
    }

    private void count(Map<String, Object> entry) {
        Object path = entry.get("path");
        if (!(path instanceof String key) || !counts.containsKey(key)) {
            return;
        }
        int n = 1;
        // A fixture counts as the domain operations it contains.
        if (entry.get("detail") instanceof Map<?, ?> detail && detail.get("ops") instanceof Number ops) {
            n = ops.intValue();
        }
        counts.merge(key, n, Integer::sum);
    }

    // ------------------------------------------------------------------ reading

    public String runId() {
        return runId;
    }

    public String name() {
        return name;
    }

    public String result() {
        return result;
    }

    public boolean passed() {
        return PASSED.equals(result);
    }

    public String failedStep() {
        return failedStep;
    }

    public Map<String, Object> failure() {
        return failure;
    }

    /** The stable error code of the failure, or null if the run did not fail. */
    public String failureCode() {
        return failure == null ? null : String.valueOf(failure.get("code"));
    }

    public List<Map<String, Object>> steps() {
        return steps;
    }

    public List<Map<String, Object>> cleanup() {
        return cleanup;
    }

    /** The recorded entry for step {@code id}, or null if it did not run. */
    public Map<String, Object> step(String id) {
        for (Map<String, Object> entry : steps) {
            if (id.equals(entry.get("step"))) {
                return entry;
            }
        }
        return null;
    }

    public Map<String, Capture> captures() {
        return captures;
    }

    public Map<String, Integer> counts() {
        return counts;
    }

    public Map<String, Object> params() {
        return params;
    }

    public Map<String, Object> before() {
        return before;
    }

    public Map<String, Object> after() {
        return after;
    }

    public Map<String, Object> atFailure() {
        return atFailure;
    }

    public BufferedImage failureImage() {
        return failureImage;
    }

    public long durationMs() {
        return durationMs;
    }

    /** The summary written as the run manifest, without bulky data. */
    public Map<String, Object> toManifest() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("drive", Scenario.VERSION);
        m.put("runId", runId);
        Map<String, Object> scenario = new LinkedHashMap<>();
        scenario.put("name", name);
        if (sourceSha256 != null) {
            scenario.put("sha256", sourceSha256);
        }
        m.put("scenario", scenario);
        m.put("actor", actor);
        m.put("params", params);
        m.put("fixtures", fixtures);
        m.put("mode", mode);
        m.put("surface", surface);
        Map<String, Object> clockInfo = new LinkedHashMap<>();
        clockInfo.put("mode", clock);
        if (sampleRate != null) {
            clockInfo.put("sampleRate", sampleRate);
        }
        if (endFrame != null) {
            clockInfo.put("endFrame", endFrame);
        }
        m.put("clock", clockInfo);
        m.put("audio", "simulated");
        m.put("hardware", "none");
        m.put("startedAtEpochMs", startedAtEpochMs);
        m.put("durationMs", durationMs);
        m.put("result", result);
        m.put("counts", counts);
        if (failedStep != null) {
            m.put("failedStep", failedStep);
        }
        if (failure != null) {
            m.put("failure", failure);
        }
        Map<String, Object> caps = new LinkedHashMap<>();
        for (Capture c : captures.values()) {
            caps.put(c.name(), c.summary());
        }
        m.put("captures", caps);
        return m;
    }
}
