package com.studio.fm9.ui;

import java.util.List;

/**
 * Immutable EDT-safe snapshot of an in-flight or completed FM9 LLM stream turn,
 * rendered by {@link Fm9ProcessingStreamPanel} in either live streaming mode
 * ({@code active == true}) or read-only post-plan Trace peek mode
 * ({@code completed == true && !active}).
 */
public record Fm9StreamViewState(
        boolean active,
        boolean completed,
        Mode mode,
        String promptPreview,
        String modelLabel,
        long startedEpochMs,
        long elapsedMillis,
        String stageLabel,
        int pass,
        int attempt,
        int maxAttempts,
        boolean firstTokenReceived,
        int charsReceived,
        String thinkingText,
        String summaryText,
        List<String> draftedActions,
        List<String> repairLog,
        String rawStreamText
) {
    public enum Mode {
        PLAN,
        ASK
    }

    public Fm9StreamViewState {
        mode = mode == null ? Mode.PLAN : mode;
        promptPreview = promptPreview == null ? "" : promptPreview;
        modelLabel = modelLabel == null ? "" : modelLabel;
        stageLabel = stageLabel == null ? "" : stageLabel;
        pass = Math.max(1, pass);
        attempt = Math.max(0, attempt);
        maxAttempts = Math.max(1, maxAttempts);
        charsReceived = Math.max(0, charsReceived);
        thinkingText = thinkingText == null ? "" : thinkingText;
        summaryText = summaryText == null ? "" : summaryText;
        draftedActions = draftedActions == null ? List.of() : List.copyOf(draftedActions);
        repairLog = repairLog == null ? List.of() : List.copyOf(repairLog);
        rawStreamText = rawStreamText == null ? "" : rawStreamText;
    }

    public static Fm9StreamViewState idle() {
        return new Fm9StreamViewState(
                false, false, Mode.PLAN, "", "", 0L, 0L, "",
                1, 0, 1, false, 0, "", "", List.of(), List.of(), "");
    }

    public boolean hasTraceContent() {
        return !thinkingText.isBlank()
                || !summaryText.isBlank()
                || !draftedActions.isEmpty()
                || !repairLog.isEmpty()
                || !rawStreamText.isBlank();
    }
}
