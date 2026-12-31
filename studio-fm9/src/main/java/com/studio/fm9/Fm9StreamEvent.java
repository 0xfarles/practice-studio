package com.studio.fm9;

import java.util.List;

/**
 * Live progress and token-stream events emitted during {@link Fm9ToneService#plan}
 * and {@link Fm9ToneService#chat} execution.
 */
public sealed interface Fm9StreamEvent {

    /** Pipeline milestone (reading FM9, building context, validating, Tier-2 inspect bounce). */
    record Stage(String label) implements Fm9StreamEvent {
        public Stage {
            label = label == null ? "" : label.strip();
        }
    }

    /** Start of a model turn (1-based pass and attempt). */
    record AttemptStarted(int pass, int attempt, int maxAttempts, String modelLabel) implements Fm9StreamEvent {
        public AttemptStarted {
            pass = Math.max(1, pass);
            attempt = Math.max(1, attempt);
            maxAttempts = Math.max(attempt, maxAttempts);
            modelLabel = modelLabel == null ? "" : modelLabel.strip();
        }
    }

    /** Raw SSE text delta delivered by {@code LlmClient.stream(...)}. */
    record RawToken(String text) implements Fm9StreamEvent {
        public RawToken {
            text = text == null ? "" : text;
        }
    }

    /** Parse, truncation, or semantic validation problems reported before a repair retry. */
    record AttemptRejected(int pass, int attempt, List<String> problems) implements Fm9StreamEvent {
        public AttemptRejected {
            pass = Math.max(1, pass);
            attempt = Math.max(1, attempt);
            problems = problems == null ? List.of() : List.copyOf(problems);
        }
    }
}
