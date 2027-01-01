package com.studio.drive.scenario;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * The version 1 operation table: which operations exist, which fields each takes, and where
 * each may appear. Anything not listed here is rejected.
 */
public final class ScenarioOps {

    /** How a step reaches the application. Reports count these separately. */
    public enum Kind {
        UI("ui"), DOMAIN("domain"), AUDIO("audio"), ASSERT("assert"), WAIT("wait");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    /** Where a step appears. Domain setup is confined to setup blocks and fixture files. */
    public enum Block {
        SETUP, STEPS, CLEANUP, FIXTURE, SEQUENCE, INTERACTIVE;

        boolean allowsDomain() {
            return this == SETUP || this == FIXTURE;
        }
    }

    public record Spec(Kind kind, Set<String> required, Set<String> optional) {
    }

    public static final String SETUP_PREFIX = "setup.";
    public static final String SETUP_FIXTURE = "setup.fixture";

    private static final Set<String> PREDICATE_FIELDS = Set.of("target", "text", "value", "enabled", "path", "equals");

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    static {
        SPECS.put("ui.select", new Spec(Kind.UI, Set.of("target", "option"), Set.of()));
        SPECS.put("ui.click", new Spec(Kind.UI, Set.of("target"), Set.of()));
        SPECS.put("ui.set", new Spec(Kind.UI, Set.of("target", "value"), Set.of()));
        SPECS.put("ui.press", new Spec(Kind.UI, Set.of("target"), Set.of("holdMs")));
        SPECS.put("ui.release", new Spec(Kind.UI, Set.of("target"), Set.of()));
        SPECS.put("ui.releaseOwnedHolds", new Spec(Kind.UI, Set.of(), Set.of()));
        SPECS.put("await", new Spec(Kind.WAIT, Set.of("timeoutMs"), PREDICATE_FIELDS));
        SPECS.put("audio.advance", new Spec(Kind.AUDIO, Set.of("frames"), Set.of()));
        SPECS.put("measure.capture", new Spec(Kind.AUDIO, Set.of("as", "frames"), Set.of()));
        SPECS.put("assert.ui", new Spec(Kind.ASSERT, Set.of("target"), Set.of("text", "value", "enabled")));
        SPECS.put("assert.state", new Spec(Kind.ASSERT, Set.of("path", "equals"), Set.of()));
        SPECS.put("assert.nonSilent", new Spec(Kind.ASSERT, Set.of("capture", "taps", "minRmsDb"), Set.of()));
        SPECS.put("assert.gainRamp", new Spec(Kind.ASSERT,
                Set.of("from", "to", "tap", "startDb", "endDb", "rampFrames", "maxError"), Set.of()));
        SPECS.put("assert.changeDb",
                new Spec(Kind.ASSERT, Set.of("from", "to", "tap", "expectDb", "toleranceDb"), Set.of()));
        SPECS.put("assert.unchanged",
                new Spec(Kind.ASSERT, Set.of("from", "to", "taps"), Set.of("match", "maxResidualDb")));
        SPECS.put(SETUP_FIXTURE, new Spec(Kind.DOMAIN, Set.of("name"), Set.of()));
    }

    private ScenarioOps() {
    }

    public static boolean isSetup(String op) {
        return op != null && op.startsWith(SETUP_PREFIX);
    }

    public static Kind kindOf(String op) {
        if (isSetup(op)) {
            return Kind.DOMAIN;
        }
        Spec spec = SPECS.get(op);
        return spec == null ? null : spec.kind();
    }

    public static boolean isAssert(String op) {
        return kindOf(op) == Kind.ASSERT;
    }

    /**
     * Checks that {@code step} is a known operation with exactly the fields it allows, in a
     * block where it may appear. Adapter-defined setup operations are checked for placement
     * here and for fields by the engine, which knows the adapters.
     */
    public static void validate(Step step, Block block) {
        String op = step.op();
        if (op == null || op.isBlank()) {
            throw step.invalid("missing 'op'");
        }
        if (isSetup(op)) {
            if (!block.allowsDomain()) {
                throw new DriveException(DriveError.INVALID_SCENARIO,
                        "Setup operation '" + op + "' is only allowed in a setup block or a fixture file. "
                                + "Steps must go through the UI.",
                        Map.of("op", op));
            }
            if (block == Block.FIXTURE && SETUP_FIXTURE.equals(op)) {
                throw step.invalid("a fixture cannot load another fixture");
            }
            if (step.expect() != null) {
                throw step.invalid("'expect' is not allowed on setup operations");
            }
            if (!SETUP_FIXTURE.equals(op)) {
                if (block != Block.FIXTURE) {
                    throw step.invalid("adapter operations belong in fixture files");
                }
                return;
            }
        } else if (block.allowsDomain()) {
            throw step.invalid("only setup operations are allowed here");
        }

        Spec spec = SPECS.get(op);
        if (spec == null) {
            throw new DriveException(DriveError.INVALID_SCENARIO, "Unknown operation '" + op + "'",
                    Map.of("op", op));
        }
        for (String required : spec.required()) {
            if (!step.has(required)) {
                throw step.invalid("missing '" + required + "'");
            }
        }
        for (String key : step.args().keySet()) {
            if (!spec.required().contains(key) && !spec.optional().contains(key)) {
                throw step.invalid("unknown field '" + key + "'");
            }
        }
        if (step.expect() != null) {
            if (spec.kind() != Kind.UI) {
                throw step.invalid("'expect' is only allowed on UI actions");
            }
            validatePredicate(step, step.expect());
        }
        switch (op) {
            case "await" -> validatePredicate(step, step.args());
            case "assert.ui" -> {
                if (!step.has("text") && !step.has("value") && !step.has("enabled")) {
                    throw step.invalid("needs one of 'text', 'value' or 'enabled'");
                }
            }
            case "assert.unchanged" -> {
                if (step.has("match") == step.has("maxResidualDb")) {
                    throw step.invalid("needs exactly one of 'match' or 'maxResidualDb'");
                }
                if (step.has("match") && !"bitExact".equals(step.get("match"))) {
                    throw step.invalid("'match' must be \"bitExact\"");
                }
            }
            default -> {
            }
        }
    }

    /** A predicate is either a control check (target plus text, value or enabled) or a state check. */
    private static void validatePredicate(Step step, Map<String, Object> predicate) {
        for (String key : predicate.keySet()) {
            if (!PREDICATE_FIELDS.contains(key) && !"timeoutMs".equals(key)) {
                throw step.invalid("unknown predicate field '" + key + "'");
            }
        }
        boolean onControl = predicate.containsKey("target");
        boolean onState = predicate.containsKey("path");
        if (onControl == onState) {
            throw step.invalid("a predicate needs exactly one of 'target' or 'path'");
        }
        if ((onControl && predicate.containsKey("equals")) || (onState &&
                (predicate.containsKey("text") || predicate.containsKey("enabled") || predicate.containsKey("value")))) {
            throw step.invalid("cannot mix UI and state predicate fields");
        }
        if (onControl && !predicate.containsKey("text") && !predicate.containsKey("value")
                && !predicate.containsKey("enabled")) {
            throw step.invalid("a control predicate needs one of 'text', 'value' or 'enabled'");
        }
        if (onState && !predicate.containsKey("equals")) {
            throw step.invalid("a state predicate needs 'equals'");
        }
    }
}
