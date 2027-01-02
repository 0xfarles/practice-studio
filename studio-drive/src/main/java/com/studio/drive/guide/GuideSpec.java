package com.studio.drive.guide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import com.studio.drive.scenario.Scenario;
import com.studio.drive.scenario.ScenarioParser;

/**
 * Strict reader for brand-free v1 user-guide specifications ({@code drive/guides/*.guide.json}).
 */
public record GuideSpec(
        String id,
        String title,
        String scenario,
        Map<String, Object> params,
        String summary,
        List<String> prerequisites,
        List<String> routingDiagram,
        List<String> shortcuts,
        List<String> recovery,
        List<Section> sections
) {

    public record CaptureSpec(
            String afterStep,
            String scope,
            String file,
            String caption,
            int paddingPx
    ) {
    }

    public record Section(
            String heading,
            String instruction,
            List<String> stepIds,
            List<String> controls,
            List<String> observePaths,
            List<String> audioChecks,
            CaptureSpec capture
    ) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final Set<String> ROOT_KEYS = Set.of(
            "drive", "id", "title", "scenario", "params", "summary",
            "prerequisites", "routingDiagram", "shortcuts", "recovery", "sections");
    private static final Set<String> SECTION_KEYS = Set.of(
            "heading", "instruction", "stepIds", "controls", "observePaths", "audioChecks", "capture");
    private static final Set<String> CAPTURE_KEYS = Set.of(
            "afterStep", "scope", "file", "caption", "paddingPx");
    private static final Pattern PNG_NAME = Pattern.compile("^[a-z0-9][a-z0-9._-]{0,63}\\.png$");

    public GuideSpec {
        params = params == null ? Map.of() : Map.copyOf(params);
        prerequisites = prerequisites == null ? List.of() : List.copyOf(prerequisites);
        routingDiagram = routingDiagram == null ? List.of() : List.copyOf(routingDiagram);
        shortcuts = shortcuts == null ? List.of() : List.copyOf(shortcuts);
        recovery = recovery == null ? List.of() : List.copyOf(recovery);
        sections = List.copyOf(sections);
    }

    public static GuideSpec parse(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    public static GuideSpec parse(String json, String sourceName) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw invalid(sourceName, "not valid JSON: " + e.getOriginalMessage());
        }
        if (root == null || !root.isObject()) {
            throw invalid(sourceName, "top level must be a JSON object");
        }
        requireKeys(root, ROOT_KEYS, sourceName);
        JsonNode version = root.get("drive");
        if (version == null || !version.isInt() || version.asInt() != Scenario.VERSION) {
            throw invalid(sourceName, "'drive' must be " + Scenario.VERSION);
        }

        String id = requireText(root, "id", sourceName);
        if (!ScenarioParser.isValidName(id)) {
            throw invalid(sourceName, "'id' must be lower-case letters, digits, '.', '_' or '-'");
        }
        String title = requireText(root, "title", sourceName);
        String scenario = requireText(root, "scenario", sourceName);
        String summary = requireText(root, "summary", sourceName);

        Map<String, Object> params = new LinkedHashMap<>();
        if (root.has("params") && !root.get("params").isNull()) {
            JsonNode pNode = root.get("params");
            if (!pNode.isObject()) {
                throw invalid(sourceName, "'params' must be an object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> converted = MAPPER.convertValue(pNode, LinkedHashMap.class);
            params.putAll(converted);
        }

        List<String> prerequisites = optionalStringList(root, "prerequisites", sourceName);
        List<String> routingDiagram = optionalStringList(root, "routingDiagram", sourceName);
        List<String> shortcuts = optionalStringList(root, "shortcuts", sourceName);
        List<String> recovery = optionalStringList(root, "recovery", sourceName);

        JsonNode sectionsNode = root.get("sections");
        if (sectionsNode == null || !sectionsNode.isArray() || sectionsNode.isEmpty()) {
            throw invalid(sourceName, "'sections' must be a non-empty array");
        }
        List<Section> sections = new ArrayList<>();
        int index = 0;
        for (JsonNode sNode : sectionsNode) {
            index++;
            String where = sourceName + " section " + index;
            if (!sNode.isObject()) {
                throw invalid(where, "section must be an object");
            }
            requireKeys(sNode, SECTION_KEYS, where);
            String heading = requireText(sNode, "heading", where);
            String instruction = requireText(sNode, "instruction", where);
            List<String> stepIds = requiredStringList(sNode, "stepIds", where);
            List<String> controls = optionalStringList(sNode, "controls", where);
            List<String> observePaths = optionalStringList(sNode, "observePaths", where);
            List<String> audioChecks = optionalStringList(sNode, "audioChecks", where);
            CaptureSpec capture = parseCapture(sNode.get("capture"), where + " capture");
            sections.add(new Section(heading, instruction, stepIds, controls, observePaths, audioChecks, capture));
        }

        return new GuideSpec(id, title, scenario, params, summary, prerequisites, routingDiagram,
                shortcuts, recovery, sections);
    }

    private static CaptureSpec parseCapture(JsonNode node, String where) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isObject()) {
            throw invalid(where, "capture must be an object");
        }
        requireKeys(node, CAPTURE_KEYS, where);
        String afterStep = requireText(node, "afterStep", where);
        String scope = requireText(node, "scope", where);
        String file = requireText(node, "file", where);
        if (!PNG_NAME.matcher(file).matches() || file.contains("..")) {
            throw invalid(where, "'file' must be a safe lower-case .png filename");
        }
        String caption = requireText(node, "caption", where);
        int paddingPx = 16;
        if (node.has("paddingPx") && !node.get("paddingPx").isNull()) {
            JsonNode pad = node.get("paddingPx");
            if (!pad.isInt() || pad.asInt() < 0 || pad.asInt() > 256) {
                throw invalid(where, "'paddingPx' must be an integer between 0 and 256");
            }
            paddingPx = pad.asInt();
        }
        return new CaptureSpec(afterStep, scope, file, caption, paddingPx);
    }

    private static void requireKeys(JsonNode obj, Set<String> allowed, String where) {
        obj.fieldNames().forEachRemaining(k -> {
            if (!allowed.contains(k)) {
                throw invalid(where, "unknown field '" + k + "'");
            }
        });
    }

    private static String requireText(JsonNode obj, String key, String where) {
        JsonNode n = obj.get(key);
        if (n == null || !n.isTextual() || n.asText().isBlank()) {
            throw invalid(where, "'" + key + "' must be a non-empty string");
        }
        return n.asText();
    }

    private static List<String> requiredStringList(JsonNode obj, String key, String where) {
        List<String> list = optionalStringList(obj, key, where);
        if (list.isEmpty()) {
            throw invalid(where, "'" + key + "' must be a non-empty string array");
        }
        return list;
    }

    private static List<String> optionalStringList(JsonNode obj, String key, String where) {
        if (!obj.has(key) || obj.get(key).isNull()) {
            return List.of();
        }
        JsonNode arr = obj.get(key);
        if (!arr.isArray()) {
            throw invalid(where, "'" + key + "' must be an array of strings");
        }
        List<String> out = new ArrayList<>(arr.size());
        for (JsonNode item : arr) {
            if (!item.isTextual() || item.asText().isBlank()) {
                throw invalid(where, "each entry of '" + key + "' must be a non-empty string");
            }
            out.add(item.asText());
        }
        return out;
    }

    private static DriveException invalid(String where, String msg) {
        return new DriveException(DriveError.INVALID_SCENARIO, where + ": " + msg);
    }
}
