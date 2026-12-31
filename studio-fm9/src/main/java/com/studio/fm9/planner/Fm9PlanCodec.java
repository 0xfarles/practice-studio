package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.fm9.grid.Fm9GridLayoutSolver.BlockRef;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ExtraInputSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ExtraOutputSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.LaneSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.ParallelBranchSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.StageSpec;
import com.studio.fm9.grid.Fm9GridLayoutSolver.TopologySpec;

/**
 * Jackson parser &amp; canonical serializer for structured FM9 tone &amp; topology plans:
 * <ul>
 *   <li>Parameter/state ops: {@code set_param}, {@code set_enum}, {@code set_type}, {@code set_cab},
 *       {@code set_bypass}, {@code set_channel}, {@code set_scene}, {@code set_tempo}</li>
 *   <li>Surgical topology ops: {@code insert_block} (alias {@code add_block}), {@code remove_block},
 *       {@code move_block}, {@code add_parallel_branch}</li>
 *   <li>Declarative full-grid layout: {@code set_topology} (supports both coordinate-free
 *       {@code stages/lanes} and {@code main_chain/parallel_branches}, plus {@code extra_outputs}
 *       and {@code extra_inputs})</li>
 *   <li>Optional Tier-2 {@code inspect_requests}</li>
 * </ul>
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
            String rawJson,
            String afterBlock,
            String beforeBlock,
            Boolean bridgeWithShunt,
            ParallelBranchSpec parallelBranch,
            TopologySpec topologySpec
    ) {
        public RawActionItem {
            kind = kind == null ? "" : kind.strip().toLowerCase(Locale.ROOT);
            block = block == null ? "" : block.strip();
            // 0 = the plan gave no "instance". The validator then takes it from the block token
            // ("DELAY 2"), and only falls back to 1 when that has no number either.
            instance = Math.max(0, instance);
            param = param == null ? "" : param.strip();
            option = option == null ? "" : option.strip();
            typeName = typeName == null ? "" : typeName.strip();
            channel = channel == null ? "" : channel.strip();
            position = position == null ? "" : position.strip();
            reason = reason == null ? "" : reason.strip();
            rawJson = rawJson == null ? "{}" : rawJson;
            afterBlock = afterBlock == null ? "" : afterBlock.strip();
            beforeBlock = beforeBlock == null ? "" : beforeBlock.strip();
        }

        /** Backwards-compatible 14-arg constructor for non-topology action items. */
        public RawActionItem(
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
            this(kind, block, instance, param, value, option, typeName, bypassed,
                    channel, bank, slot, position, reason, rawJson, "", "", null, null, null);
        }
    }

    public record ParsedPlanSpec(
            String summary,
            List<InspectRequest> inspectRequests,
            List<RawActionItem> actions,
            String rawActionsJson,
            String thinking
    ) {
        public ParsedPlanSpec {
            summary = summary == null ? "" : summary.strip();
            inspectRequests = inspectRequests == null ? List.of() : List.copyOf(inspectRequests);
            actions = actions == null ? List.of() : List.copyOf(actions);
            rawActionsJson = rawActionsJson == null ? "[]" : rawActionsJson;
            thinking = thinking == null ? "" : thinking.strip();
        }

        public ParsedPlanSpec(
                String summary,
                List<InspectRequest> inspectRequests,
                List<RawActionItem> actions,
                String rawActionsJson
        ) {
            this(summary, inspectRequests, actions, rawActionsJson, "");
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
        String thinking = firstNonBlank(root, "thinking", "rationale", "notes");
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
        JsonNode topTopologyNode = root.get("topology");
        if ((actionsNode == null || !actionsNode.isArray()) && (topTopologyNode == null || !topTopologyNode.isObject())) {
            throw new IllegalArgumentException("Missing required 'actions' JSON array");
        }

        List<RawActionItem> items = new ArrayList<>();
        boolean hasSetTopologyAction = false;
        if (actionsNode != null && actionsNode.isArray()) {
            for (JsonNode an : actionsNode) {
                if (!an.isObject()) {
                    throw new IllegalArgumentException("Every item in 'actions' must be a JSON object");
                }
                RawActionItem parsed = parseActionObject(an);
                if ("set_topology".equals(parsed.kind())) {
                    hasSetTopologyAction = true;
                }
                items.add(parsed);
            }
        }

        // Support optional top-level "topology" object normalized as a leading set_topology action
        if (topTopologyNode != null && topTopologyNode.isObject() && !hasSetTopologyAction) {
            TopologySpec topSpec = parseTopologySpec(topTopologyNode);
            RawActionItem synthetic = new RawActionItem(
                    "set_topology", "", 0, "", null, "", "", null, "", null, null, "",
                    firstNonBlank(topTopologyNode, "reason", "description"),
                    MAPPER.writeValueAsString(topTopologyNode),
                    "", "", null, null, topSpec
            );
            items.add(0, synthetic);
        }

        String rawActionsJson = actionsNode != null ? MAPPER.writeValueAsString(actionsNode) : MAPPER.writeValueAsString(root);
        return new ParsedPlanSpec(summary, inspects, items, rawActionsJson, thinking);
    }

    private static RawActionItem parseActionObject(JsonNode an) throws Exception {
        String kind = an.path("kind").asText("").strip().toLowerCase(Locale.ROOT);
        String block = an.path("block").asText("");
        int inst = 0; // not given
        JsonNode instNode = an.get("instance");
        if (instNode != null && instNode.isNumber()) {
            inst = instNode.asInt(0);
        } else if (instNode != null && instNode.isTextual() && instNode.asText("").strip().matches("\\d{1,2}")) {
            inst = Integer.parseInt(instNode.asText("").strip());
        }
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
        String afterBlock = firstNonBlank(an, "after", "after_block", "afterBlock");
        String beforeBlock = firstNonBlank(an, "before", "before_block", "beforeBlock");
        Boolean bridgeWithShunt = null;
        if (an.has("bridge_with_shunt") && an.get("bridge_with_shunt").isBoolean()) {
            bridgeWithShunt = an.get("bridge_with_shunt").asBoolean();
        } else if (an.has("bridgeWithShunt") && an.get("bridgeWithShunt").isBoolean()) {
            bridgeWithShunt = an.get("bridgeWithShunt").asBoolean();
        }

        ParallelBranchSpec parallelBranch = null;
        if ("add_parallel_branch".equals(kind)) {
            parallelBranch = parseParallelBranch(an);
        }
        TopologySpec topologySpec = null;
        if ("set_topology".equals(kind)) {
            JsonNode nested = an.has("topology") && an.get("topology").isObject() ? an.get("topology") : an;
            topologySpec = parseTopologySpec(nested);
        }

        return new RawActionItem(
                kind, block, inst, param, numVal, option, typeName, bypassed,
                channel, bank, slot, position, reason, MAPPER.writeValueAsString(an),
                afterBlock, beforeBlock, bridgeWithShunt, parallelBranch, topologySpec
        );
    }

    private static ParallelBranchSpec parseParallelBranch(JsonNode node) {
        String split = firstNonBlank(node, "split_from", "splitFrom", "split_after", "splitAfter", "after");
        String merge = firstNonBlank(node, "merge_into", "mergeInto", "before");
        List<BlockRef> blocks = parseBlockRefList(node.get("blocks"));
        boolean wetOnly = !node.has("wet_only") || !node.get("wet_only").isBoolean()
                ? (!node.has("wetOnly") || !node.get("wetOnly").isBoolean() || node.get("wetOnly").asBoolean(true))
                : node.get("wet_only").asBoolean(true);
        return new ParallelBranchSpec(BlockRef.parse(split), BlockRef.parse(merge), blocks, wetOnly);
    }

    private static TopologySpec parseTopologySpec(JsonNode node) {
        List<StageSpec> stages = new ArrayList<>();

        // Format A: coordinate-free stages/lanes layout topology
        // A stage or lane that cannot be read is an error, not something to skip: dropping it would
        // quietly build a different rig from the one the plan describes.
        JsonNode stagesNode = node.get("stages");
        if (stagesNode != null && stagesNode.isArray()) {
            int stageNumber = 0;
            for (JsonNode stNode : stagesNode) {
                stageNumber++;
                JsonNode lanesNode = stNode.isObject() ? stNode.get("lanes") : null;
                if (lanesNode == null || !lanesNode.isArray() || lanesNode.isEmpty()) {
                    throw new IllegalArgumentException("set_topology stage #" + stageNumber
                            + " must be an object with a non-empty 'lanes' array, e.g. {\"lanes\": [[\"AMP\", \"CAB\"]]}");
                }
                List<List<BlockRef>> laneBlocks = new ArrayList<>();
                List<Boolean> statedWetOnly = new ArrayList<>(); // null = the plan did not say
                for (int i = 0; i < lanesNode.size(); i++) {
                    JsonNode ln = lanesNode.get(i);
                    if (ln.isArray()) {
                        laneBlocks.add(parseBlockRefList(ln));
                        statedWetOnly.add(null);
                    } else if (ln.isObject() && ln.get("blocks") != null && ln.get("blocks").isArray()) {
                        laneBlocks.add(parseBlockRefList(ln.get("blocks")));
                        statedWetOnly.add(ln.has("wet_only") && ln.get("wet_only").isBoolean()
                                ? Boolean.valueOf(ln.get("wet_only").asBoolean())
                                : (ln.has("wetOnly") && ln.get("wetOnly").isBoolean()
                                        ? Boolean.valueOf(ln.get("wetOnly").asBoolean())
                                        : null));
                    } else {
                        throw new IllegalArgumentException("set_topology stage #" + stageNumber + " lane #" + (i + 1)
                                + " must be an array of block names or an object {\"blocks\": [...], \"wet_only\": true|false}");
                    }
                }
                boolean[] wetOnly = resolveLaneRoles(statedWetOnly);
                List<LaneSpec> lanes = new ArrayList<>();
                for (int i = 0; i < laneBlocks.size(); i++) {
                    lanes.add(new LaneSpec(laneBlocks.get(i), wetOnly[i]));
                }
                stages.add(new StageSpec(lanes));
            }
        }

        // Format B: main_chain array normalized into a single serial StageSpec
        JsonNode mainChainNode = node.has("main_chain") ? node.get("main_chain") : node.get("mainChain");
        if (stages.isEmpty() && mainChainNode != null && mainChainNode.isArray()) {
            List<BlockRef> chainRefs = parseBlockRefList(mainChainNode);
            if (!chainRefs.isEmpty()) {
                stages.add(new StageSpec(List.of(new LaneSpec(chainRefs, false))));
            }
        }

        List<ParallelBranchSpec> branches = new ArrayList<>();
        JsonNode pbNode = node.has("parallel_branches") ? node.get("parallel_branches") : node.get("parallelBranches");
        if (pbNode != null && pbNode.isArray()) {
            for (JsonNode bn : pbNode) {
                if (bn.isObject()) {
                    branches.add(parseParallelBranch(bn));
                }
            }
        }

        List<ExtraOutputSpec> extraOutputs = new ArrayList<>();
        JsonNode eoNode = node.has("extra_outputs") ? node.get("extra_outputs") : node.get("extraOutputs");
        if (eoNode != null && eoNode.isArray()) {
            for (JsonNode en : eoNode) {
                if (en.isObject()) {
                    String split = firstNonBlank(en, "split_from", "splitFrom", "split_after", "splitAfter", "after");
                    String out = firstNonBlank(en, "output", "sink");
                    extraOutputs.add(new ExtraOutputSpec(
                            BlockRef.parse(split), BlockRef.parse(out), parseBlockRefList(en.get("blocks"))));
                }
            }
        }

        List<ExtraInputSpec> extraInputs = new ArrayList<>();
        JsonNode eiNode = node.has("extra_inputs") ? node.get("extra_inputs") : node.get("extraInputs");
        if (eiNode != null && eiNode.isArray()) {
            for (JsonNode en : eiNode) {
                if (en.isObject()) {
                    String in = firstNonBlank(en, "input", "source");
                    String merge = firstNonBlank(en, "merge_into", "mergeInto");
                    String out = firstNonBlank(en, "output", "sink");
                    extraInputs.add(new ExtraInputSpec(
                            BlockRef.parse(in),
                            parseBlockRefList(en.get("blocks")),
                            merge.isBlank() ? null : BlockRef.parse(merge),
                            out.isBlank() ? null : BlockRef.parse(out)
                    ));
                }
            }
        }

        return new TopologySpec(stages, branches, extraOutputs, extraInputs);
    }

    /**
     * Fills in the lanes the plan did not flag. The first lane is the main, dry one and every other
     * unflagged lane is wet-only. When that leaves no dry lane (the first lane was flagged wet-only),
     * the first unflagged lane is the dry one: a stage needs a lane that carries the dry signal.
     */
    static boolean[] resolveLaneRoles(List<Boolean> statedWetOnly) {
        int n = statedWetOnly.size();
        boolean[] wetOnly = new boolean[n];
        if (n < 2) {
            return wetOnly; // a single lane is not parallel to anything
        }
        boolean anyDry = false;
        for (int i = 0; i < n; i++) {
            Boolean stated = statedWetOnly.get(i);
            wetOnly[i] = stated != null ? stated : i > 0;
            anyDry |= !wetOnly[i];
        }
        if (!anyDry) {
            for (int i = 0; i < n; i++) {
                if (statedWetOnly.get(i) == null) {
                    wetOnly[i] = false;
                    break;
                }
            }
        }
        return wetOnly;
    }

    private static List<BlockRef> parseBlockRefList(JsonNode arr) {
        if (arr == null || !arr.isArray()) {
            return List.of();
        }
        List<BlockRef> out = new ArrayList<>(arr.size());
        for (JsonNode item : arr) {
            if (item.isTextual()) {
                String txt = item.asText("").strip();
                if (!txt.isEmpty()) {
                    out.add(BlockRef.parse(txt));
                }
            } else if (item.isObject()) {
                String blk = firstNonBlank(item, "block", "family", "type");
                int inst = item.has("instance") && item.get("instance").isNumber()
                        ? item.get("instance").asInt(0) : 0;
                if (!blk.isEmpty()) {
                    out.add(new BlockRef(blk, inst));
                }
            }
        }
        return List.copyOf(out);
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
