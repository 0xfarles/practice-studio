package com.studio.drive.scenario;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * Strict reader for scenario, fixture and sequence JSON.
 *
 * <p>Unknown versions, operations, fields and parameters are errors. Nothing is guessed or
 * silently ignored, because a scenario that means something other than what it says is worse
 * than one that does not load.
 */
public final class ScenarioParser {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final Set<String> SCENARIO_KEYS =
            Set.of("drive", "name", "description", "requires", "params", "setup", "steps", "finally");
    private static final Set<String> REQUIRES_KEYS = Set.of("mode", "clock");
    private static final Set<String> PARAM_KEYS =
            Set.of("type", "unit", "min", "max", "step", "choices", "default", "description");
    private static final Set<String> FIXTURE_KEYS = Set.of("drive", "fixture", "description", "ops");
    private static final Set<String> STEP_META_KEYS = Set.of("id", "op", "expect");
    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9._-]{0,79}$");

    private ScenarioParser() {
    }

    public static Scenario parse(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    public static Scenario parse(String json, String sourceName) {
        JsonNode root = readObject(json, sourceName);
        requireKeys(root, SCENARIO_KEYS, sourceName);
        requireVersion(root, sourceName);
        String name = requireName(root, "name", sourceName);

        String mode = null;
        String clock = null;
        JsonNode requires = root.get("requires");
        if (requires != null) {
            if (!requires.isObject()) {
                throw invalid(sourceName, "'requires' must be an object");
            }
            requireKeys(requires, REQUIRES_KEYS, sourceName + " requires");
            mode = textOrNull(requires.get("mode"));
            clock = textOrNull(requires.get("clock"));
            if (clock != null && !clock.equals("drive") && !clock.equals("wall")) {
                throw invalid(sourceName, "'requires.clock' must be \"drive\" or \"wall\"");
            }
        }

        Map<String, ParamDecl> params = parseParams(root.get("params"), sourceName);
        Set<String> ids = new HashSet<>();
        List<Step> setup = parseSteps(root.get("setup"), ScenarioOps.Block.SETUP, params.keySet(), ids, sourceName, false);
        List<Step> steps = parseSteps(root.get("steps"), ScenarioOps.Block.STEPS, params.keySet(), ids, sourceName, true);
        List<Step> cleanup =
                parseSteps(root.get("finally"), ScenarioOps.Block.CLEANUP, params.keySet(), ids, sourceName, false);
        if (steps.isEmpty()) {
            throw invalid(sourceName, "'steps' must contain at least one step");
        }
        return new Scenario(name, textOrNull(root.get("description")), mode, clock, params, setup, steps, cleanup,
                sha256(json));
    }

    public static Fixture parseFixture(Path file) throws IOException {
        return parseFixture(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    public static Fixture parseFixture(String json, String sourceName) {
        JsonNode root = readObject(json, sourceName);
        requireKeys(root, FIXTURE_KEYS, sourceName);
        requireVersion(root, sourceName);
        String name = requireName(root, "fixture", sourceName);
        List<Step> ops = parseSteps(root.get("ops"), ScenarioOps.Block.FIXTURE, Set.of(), new HashSet<>(),
                sourceName, false);
        if (ops.isEmpty()) {
            throw invalid(sourceName, "'ops' must contain at least one setup operation");
        }
        return new Fixture(name, textOrNull(root.get("description")), ops, sha256(json));
    }

    /** Parses an ad-hoc ordered list of steps, as sent by an interactive client. */
    public static List<Step> parseSequence(String jsonArray, String sourceName) {
        JsonNode root;
        try {
            root = MAPPER.readTree(jsonArray);
        } catch (JsonProcessingException e) {
            throw invalid(sourceName, "not valid JSON: " + e.getOriginalMessage());
        }
        return parseSteps(root, ScenarioOps.Block.SEQUENCE, Set.of(), new HashSet<>(), sourceName, false);
    }

    /** True when {@code name} is safe to use as a scenario or fixture file name. */
    public static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches() && !name.contains("..");
    }

    // ------------------------------------------------------------------ internals

    private static Map<String, ParamDecl> parseParams(JsonNode node, String sourceName) {
        Map<String, ParamDecl> params = new LinkedHashMap<>();
        if (node == null) {
            return params;
        }
        if (!node.isObject()) {
            throw invalid(sourceName, "'params' must be an object");
        }
        node.fields().forEachRemaining(e -> {
            String name = e.getKey();
            JsonNode decl = e.getValue();
            if (!decl.isObject()) {
                throw invalid(sourceName, "parameter '" + name + "' must be an object");
            }
            requireKeys(decl, PARAM_KEYS, sourceName + " parameter '" + name + "'");
            String type = textOrNull(decl.get("type"));
            if (type == null || !ParamDecl.TYPES.contains(type)) {
                throw invalid(sourceName, "parameter '" + name + "' needs a type from " + ParamDecl.TYPES);
            }
            List<String> choices = null;
            if (decl.has("choices")) {
                choices = new ArrayList<>();
                for (JsonNode c : decl.get("choices")) {
                    choices.add(c.asText());
                }
            }
            if (type.equals("choice") && (choices == null || choices.isEmpty())) {
                throw invalid(sourceName, "choice parameter '" + name + "' needs 'choices'");
            }
            ParamDecl parsed = new ParamDecl(name, type, numberOrNull(decl.get("min")), numberOrNull(decl.get("max")),
                    numberOrNull(decl.get("step")), textOrNull(decl.get("unit")), choices,
                    decl.has("default") ? MAPPER.convertValue(decl.get("default"), Object.class) : null);
            if (parsed.defaultValue() != null) {
                parsed.resolve(null); // a default must satisfy its own declaration
            }
            params.put(name, parsed);
        });
        return params;
    }

    private static List<Step> parseSteps(JsonNode node, ScenarioOps.Block block, Set<String> declaredParams,
                                         Set<String> seenIds, String sourceName, boolean requireIds) {
        List<Step> steps = new ArrayList<>();
        if (node == null) {
            return steps;
        }
        if (!node.isArray()) {
            throw invalid(sourceName, "a step list must be an array");
        }
        int index = 0;
        for (JsonNode n : node) {
            index++;
            if (!n.isObject()) {
                throw invalid(sourceName, "step " + index + " must be an object");
            }
            String id = textOrNull(n.get("id"));
            if (id == null) {
                if (requireIds) {
                    throw invalid(sourceName, "step " + index + " needs an 'id'");
                }
                id = block.name().toLowerCase() + "-" + index;
            }
            if (!seenIds.add(id)) {
                throw invalid(sourceName, "duplicate step id '" + id + "'");
            }
            String op = textOrNull(n.get("op"));
            Map<String, Object> args = new LinkedHashMap<>();
            n.fields().forEachRemaining(e -> {
                if (!STEP_META_KEYS.contains(e.getKey())) {
                    args.put(e.getKey(), convert(e.getValue(), declaredParams, sourceName));
                }
            });
            Map<String, Object> expect = null;
            if (n.has("expect")) {
                if (!n.get("expect").isObject()) {
                    throw invalid(sourceName, "'expect' of step '" + id + "' must be an object");
                }
                expect = new LinkedHashMap<>();
                for (Map.Entry<String, JsonNode> e : iterable(n.get("expect"))) {
                    expect.put(e.getKey(), convert(e.getValue(), declaredParams, sourceName));
                }
            }
            Step step = new Step(id, op, args, expect);
            ScenarioOps.validate(step, block);
            steps.add(step);
        }
        return steps;
    }

    private static Iterable<Map.Entry<String, JsonNode>> iterable(JsonNode object) {
        return object::fields;
    }

    /** Converts a JSON value to plain Java, turning {@code {"$param": name}} into a reference. */
    private static Object convert(JsonNode value, Set<String> declaredParams, String sourceName) {
        if (value.isObject() && value.has("$param")) {
            if (value.size() != 1 || !value.get("$param").isTextual()) {
                throw invalid(sourceName, "a parameter reference must be exactly {\"$param\": \"name\"}");
            }
            String name = value.get("$param").asText();
            if (!declaredParams.contains(name)) {
                throw new DriveException(DriveError.INVALID_SCENARIO,
                        sourceName + ": reference to undeclared parameter '" + name + "'",
                        Map.of("parameter", name));
            }
            return new ParamRef(name);
        }
        return MAPPER.convertValue(value, Object.class);
    }

    private static JsonNode readObject(String json, String sourceName) {
        try {
            JsonNode root = MAPPER.readTree(json);
            if (root == null || !root.isObject()) {
                throw invalid(sourceName, "the top level must be a JSON object");
            }
            return root;
        } catch (JsonProcessingException e) {
            throw invalid(sourceName, "not valid JSON: " + e.getOriginalMessage());
        }
    }

    private static void requireKeys(JsonNode object, Set<String> allowed, String where) {
        object.fieldNames().forEachRemaining(key -> {
            if (!allowed.contains(key)) {
                throw invalid(where, "unknown field '" + key + "'");
            }
        });
    }

    private static void requireVersion(JsonNode root, String sourceName) {
        JsonNode version = root.get("drive");
        if (version == null || !version.isInt() || version.asInt() != Scenario.VERSION) {
            throw invalid(sourceName, "'drive' must be " + Scenario.VERSION
                    + " (this build reads format version " + Scenario.VERSION + " only)");
        }
    }

    private static String requireName(JsonNode root, String key, String sourceName) {
        String name = textOrNull(root.get(key));
        if (!isValidName(name)) {
            throw invalid(sourceName, "'" + key + "' must be lower-case letters, digits, '.', '_' or '-'");
        }
        return name;
    }

    private static String textOrNull(JsonNode node) {
        return node != null && node.isTextual() && !node.asText().isBlank() ? node.asText() : null;
    }

    private static Double numberOrNull(JsonNode node) {
        return node != null && node.isNumber() ? node.asDouble() : null;
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static DriveException invalid(String where, String message) {
        return new DriveException(DriveError.INVALID_SCENARIO, where + ": " + message);
    }
}
