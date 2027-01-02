package com.studio.drive;

/** Stable error codes reported by Drive. The {@link #code()} strings are part of the contract. */
public enum DriveError {
    UNKNOWN_TARGET("unknown_target"),
    AMBIGUOUS_TARGET("ambiguous_target"),
    STALE_TARGET("stale_target"),
    NOT_VISIBLE("not_visible"),
    DISABLED("disabled"),
    BLOCKED_BY_MODAL("blocked_by_modal"),
    UNSUPPORTED_ACTION("unsupported_action"),
    UNKNOWN_OPTION("unknown_option"),
    INVALID_VALUE("invalid_value"),
    INVALID_PARAMETER("invalid_parameter"),
    NO_LISTENER("no_listener"),
    EDT_TIMEOUT("edt_timeout"),
    AWAIT_TIMEOUT("await_timeout"),
    NOT_OBSERVED("not_observed"),
    NOT_PERMITTED("not_permitted"),
    NO_AUDIO_PROBE("no_audio_probe"),
    HOLD_NOT_OWNED("hold_not_owned"),
    ASSERTION_FAILED("assertion_failed"),
    INVALID_SCENARIO("invalid_scenario"),
    FIXTURE_MISMATCH("fixture_mismatch"),
    BUSY("busy"),
    BUDGET_EXHAUSTED("budget_exhausted"),
    DEADLINE("deadline_exceeded"),
    CANCELLED("cancelled"),
    INTERNAL_ERROR("internal_error");

    private final String code;

    DriveError(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /**
     * Returns true when the error means an expectation about the application was not met,
     * as opposed to a problem with the request, the scenario or Drive itself.
     */
    public boolean isExpectationFailure() {
        return this == ASSERTION_FAILED || this == NOT_OBSERVED || this == AWAIT_TIMEOUT;
    }
}
