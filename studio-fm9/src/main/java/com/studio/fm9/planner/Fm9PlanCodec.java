package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Jackson parser &amp; canonical serializer for structured FM9 tone plans
 * ({@code set_param}, {@code set_enum}, {@code set_type}, {@code set_cab},
 * {@code set_bypass}, {@code set_channel}, {@code set_scene}, {@code set_tempo},
 * {@code add_block}) plus optional Tier-2 {@code inspect_requests}.
 */
public final class Fm9PlanCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InspectRequest(String block, String subtype) {
        public InspectRequest {
            block = block == null ? "" : block.strip();
            subtype = subtype == null ? "" : subtype.strip();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RawActionItem(
            String kind,
            String block,
            int instance,
            String param,
            Double value,
            String option,
            String typeName,
            Boolean bypassed,
            String channel,
            Integer bank,
            Integer slot,
            String position,
            String reason,
            String rawJson
    ) {
        public RawActionItem {
            kind = kind == null ? "" : kind.strip().toLowerCase(Locale.ROOT);
            block = block == null ? "" : block.strip();
            instance = instance <= 0 ? 1 : instance;
            param = param == null ? "" : param.strip();
            option = option == null ? "" : option.strip();
            typeName = typeName == null ? "" : typeName.strip();
            channel = channel == null ? "" : channel.strip();
            position = position == null ? "" : position.strip();
            reason = reason == null ? "" : reason.strip();
            rawJson = rawJson == null ? "{}" : rawJson;
        }
    }

    public record ParsedPlanSpec(
            String summary,
            List<InspectRequest> inspectRequests,
            List<RawActionItem> actions,
            String rawActionsJson
    ) {
        public ParsedPlanSpec {
            summary = summary == null ? "" : summary.strip();
            inspectRequests = inspectRequests == null ? List.of() : List.copyOf(inspectRequests);
            actions = actions == null ? List.of() : List.copyOf(actions);
            rawActionsJson = rawActionsJson == null ? "[]" : rawActionsJson;
        }
    }

    private Fm9PlanCodec() {
    }

    /** Parses a JSON plan response from the LLM (tolerating common field aliases). */
    public static ParsedPlanSpec parse(String rawText) throws Exception {
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("Empty JSON response");
        }
        JsonNode root = MAPPER.readTree(rawText.strip());
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Expected a top-level JSON object with 'summary' and 'actions'");
        }

        String summary = root.path("summary").asText("");
        List<InspectRequest> inspects = new ArrayList<>();
        JsonNode inspNode = root.get("inspect_requests");
        if (inspNode != null && inspNode.isArray()) {
            for (JsonNode in : inspNode) {
                if (in.isObject()) {
                    inspects.add(new InspectRequest(
                            in.path("block").asText(""),
                            firstNonBlank(in, "subtype", "type_name", "typeName")
                    ));
                }
            }
        }

        JsonNode actionsNode = root.get("actions");
        if (actionsNode == null || !actionsNode.isArray()) {
            throw new IllegalArgumentException("Missing required 'actions' JSON array");
        }

        List<RawActionItem> items = new ArrayList<>(actionsNode.size());
        for (JsonNode an : actionsNode) {
            if (!an.isObject()) {
                throw new IllegalArgumentException("Every item in 'actions' must be a JSON object");
            }
            String kind = an.path("kind").asText("").strip().toLowerCase(Locale.ROOT);
            String block = an.path("block").asText("");
            int inst = an.has("instance") && an.get("instance").isNumber()
                    ? an.get("instance").asInt(1)
                    : 1;
            String param = firstNonBlank(an, "param", "parameter", "pid");

            Double numVal = null;
            for (String vk : List.of("value", "bpm", "scene", "ordinal")) {
                JsonNode vn = an.get(vk);
                if (vn != null && vn.isNumber()) {
                    numVal = vn.asDouble();
                    break;
                }
            }

            String option = firstNonBlank(an, "option", "enum_option", "optionLabel");
            if (option.isBlank() && "set_enum".equals(kind) && an.has("value") && an.get("value").isTextual()) {
                option = an.get("value").asText("");
            }

            String typeName = firstNonBlank(an, "type_name", "typeName", "subtype", "model");
            if (typeName.isBlank() && "set_type".equals(kind) && an.has("value") && an.get("value").isTextual()) {
                typeName = an.get("value").asText("");
            }

            Boolean bypassed = an.has("bypassed") && an.get("bypassed").isBoolean()
                    ? an.get("bypassed").asBoolean()
                    : null;

            String channel = firstNonBlank(an, "channel");
            if (channel.isBlank() && "set_channel".equals(kind) && an.has("value")) {
                JsonNode vn = an.get("value");
                if (vn.isTextual()) {
                    channel = vn.asText("");
                } else if (vn.isNumber()) {
                    int ci = vn.asInt(-1);
                    if (ci >= 0 && ci <= 3) {
                        channel = String.valueOf((char) ('A' + ci));
                    }
                }
            }

            Integer bank = an.has("bank") && an.get("bank").isNumber() ? an.get("bank").asInt() : null;
            Integer slot = an.has("slot") && an.get("slot").isNumber() ? an.get("slot").asInt() : null;
            String position = firstNonBlank(an, "position", "placement");
            String reason = firstNonBlank(an, "reason", "rationale", "why");

            items.add(new RawActionItem(
                    kind, block, inst, param, numVal, option, typeName, bypassed,
                    channel, bank, slot, position, reason, MAPPER.writeValueAsString(an)
            ));
        }

        return new ParsedPlanSpec(summary, inspects, items, MAPPER.writeValueAsString(actionsNode));
    }

    private static String firstNonBlank(JsonNode obj, String... keys) {
        for (String k : keys) {
            JsonNode n = obj.get(k);
            if (n != null && n.isTextual()) {
                String v = n.asText("").strip();
                if (!v.isEmpty()) {
                    return v;
                }
            }
        }
        return "";
    }
}
