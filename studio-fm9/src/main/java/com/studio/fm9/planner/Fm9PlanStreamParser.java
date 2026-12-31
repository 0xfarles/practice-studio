package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Incremental JSON stream extractor for FM9 planner responses.
 *
 * <p>Consumes arbitrarily chunked SSE deltas (including 1-char splits, escaped quotes/newlines,
 * {@code \\uXXXX} sequences across chunk boundaries, leading markdown code fences, and arbitrary
 * top-level key ordering) and yields:
 * <ul>
 *   <li>Live unescaped plain-English deltas for top-level {@code "thinking"} (or {@code "rationale"}
 *       / {@code "notes"}).</li>
 *   <li>Live unescaped deltas for top-level {@code "summary"}.</li>
 *   <li>Concise human-readable preview lines as each element object inside top-level
 *       {@code "actions": [ ... ]} finishes streaming.</li>
 * </ul>
 */
public final class Fm9PlanStreamParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record Delta(String thinkingDelta, String summaryDelta, List<String> completedActions) {
        public Delta {
            thinkingDelta = thinkingDelta == null ? "" : thinkingDelta;
            summaryDelta = summaryDelta == null ? "" : summaryDelta;
            completedActions = completedActions == null ? List.of() : List.copyOf(completedActions);
        }

        public boolean isEmpty() {
            return thinkingDelta.isEmpty() && summaryDelta.isEmpty() && completedActions.isEmpty();
        }
    }

    private enum StringTarget {
        NONE,
        TOP_KEY,
        THINKING,
        SUMMARY
    }

    private boolean started;
    private int braceDepth;
    private int bracketDepth;
    private boolean inString;
    private boolean escapeNext;
    private int unicodeRemaining;
    private int unicodeAccum;

    private boolean expectingTopKey;
    private boolean expectingTopColon;
    private boolean expectingTopValue;
    private StringTarget stringTarget = StringTarget.NONE;
    private final StringBuilder keyBuf = new StringBuilder(32);
    private String currentTopKey = "";

    private boolean inActionsArray;
    private boolean capturingActionObject;
    private final StringBuilder actionBuf = new StringBuilder(256);

    /** Resets all lexer state cleanly for a new {@code RepairLoop} attempt. */
    public void reset() {
        started = false;
        braceDepth = 0;
        bracketDepth = 0;
        inString = false;
        escapeNext = false;
        unicodeRemaining = 0;
        unicodeAccum = 0;
        expectingTopKey = false;
        expectingTopColon = false;
        expectingTopValue = false;
        stringTarget = StringTarget.NONE;
        keyBuf.setLength(0);
        currentTopKey = "";
        inActionsArray = false;
        capturingActionObject = false;
        actionBuf.setLength(0);
    }

    /** Feeds the next streamed text chunk and returns any newly decoded deltas. */
    public Delta feed(String chunk) {
        if (chunk == null || chunk.isEmpty()) {
            return new Delta("", "", List.of());
        }
        StringBuilder thinkingOut = new StringBuilder();
        StringBuilder summaryOut = new StringBuilder();
        List<String> actionsOut = new ArrayList<>();

        for (int i = 0; i < chunk.length(); i++) {
            char ch = chunk.charAt(i);
            if (!started) {
                if (ch == '{') {
                    started = true;
                    braceDepth = 1;
                    bracketDepth = 0;
                    expectingTopKey = true;
                    expectingTopColon = false;
                    expectingTopValue = false;
                }
                continue;
            }

            if (capturingActionObject) {
                actionBuf.append(ch);
            }

            if (inString) {
                if (unicodeRemaining > 0) {
                    int digit = Character.digit(ch, 16);
                    if (digit >= 0) {
                        unicodeAccum = (unicodeAccum << 4) | digit;
                        unicodeRemaining--;
                        if (unicodeRemaining == 0) {
                            emitStringChar((char) unicodeAccum, thinkingOut, summaryOut);
                        }
                    } else {
                        // Malformed unicode escape: abort escape cleanly and keep going
                        unicodeRemaining = 0;
                        emitStringChar(ch, thinkingOut, summaryOut);
                    }
                    continue;
                }
                if (escapeNext) {
                    escapeNext = false;
                    switch (ch) {
                        case '"' -> emitStringChar('"', thinkingOut, summaryOut);
                        case '\\' -> emitStringChar('\\', thinkingOut, summaryOut);
                        case '/' -> emitStringChar('/', thinkingOut, summaryOut);
                        case 'b' -> emitStringChar('\b', thinkingOut, summaryOut);
                        case 'f' -> emitStringChar('\f', thinkingOut, summaryOut);
                        case 'n' -> emitStringChar('\n', thinkingOut, summaryOut);
                        case 'r' -> emitStringChar('\r', thinkingOut, summaryOut);
                        case 't' -> emitStringChar('\t', thinkingOut, summaryOut);
                        case 'u' -> {
                            unicodeRemaining = 4;
                            unicodeAccum = 0;
                        }
                        default -> emitStringChar(ch, thinkingOut, summaryOut);
                    }
                    continue;
                }
                if (ch == '\\') {
                    escapeNext = true;
                    continue;
                }
                if (ch == '"') {
                    inString = false;
                    if (stringTarget == StringTarget.TOP_KEY) {
                        currentTopKey = keyBuf.toString().strip().toLowerCase(Locale.ROOT);
                        keyBuf.setLength(0);
                        expectingTopKey = false;
                        expectingTopColon = true;
                    } else if (stringTarget == StringTarget.THINKING || stringTarget == StringTarget.SUMMARY) {
                        expectingTopValue = false;
                    }
                    stringTarget = StringTarget.NONE;
                    continue;
                }
                emitStringChar(ch, thinkingOut, summaryOut);
                continue;
            }

            // Outside JSON string
            switch (ch) {
                case '"' -> {
                    inString = true;
                    escapeNext = false;
                    unicodeRemaining = 0;
                    if (braceDepth == 1 && bracketDepth == 0) {
                        if (expectingTopKey) {
                            stringTarget = StringTarget.TOP_KEY;
                            keyBuf.setLength(0);
                        } else if (expectingTopValue) {
                            stringTarget = switch (currentTopKey) {
                                case "thinking", "rationale", "notes" -> StringTarget.THINKING;
                                case "summary" -> StringTarget.SUMMARY;
                                default -> StringTarget.NONE;
                            };
                        } else {
                            stringTarget = StringTarget.NONE;
                        }
                    } else {
                        stringTarget = StringTarget.NONE;
                    }
                }
                case '{' -> {
                    if (inActionsArray && braceDepth == 1 && bracketDepth == 1) {
                        capturingActionObject = true;
                        actionBuf.setLength(0);
                        actionBuf.append('{');
                    }
                    braceDepth++;
                    if (braceDepth == 2 && bracketDepth == 0) {
                        expectingTopValue = false;
                    }
                }
                case '}' -> {
                    braceDepth = Math.max(0, braceDepth - 1);
                    if (capturingActionObject && braceDepth == 1 && bracketDepth == 1) {
                        capturingActionObject = false;
                        String preview = formatActionPreview(actionBuf.toString());
                        actionBuf.setLength(0);
                        if (!preview.isBlank()) {
                            actionsOut.add(preview);
                        }
                    }
                }
                case '[' -> {
                    if (braceDepth == 1 && bracketDepth == 0
                            && expectingTopValue && "actions".equals(currentTopKey)) {
                        inActionsArray = true;
                        expectingTopValue = false;
                    }
                    bracketDepth++;
                }
                case ']' -> {
                    bracketDepth = Math.max(0, bracketDepth - 1);
                    if (inActionsArray && braceDepth == 1 && bracketDepth == 0) {
                        inActionsArray = false;
                    }
                }
                case ':' -> {
                    if (braceDepth == 1 && bracketDepth == 0 && expectingTopColon) {
                        expectingTopColon = false;
                        expectingTopValue = true;
                    }
                }
                case ',' -> {
                    if (braceDepth == 1 && bracketDepth == 0) {
                        expectingTopKey = true;
                        expectingTopColon = false;
                        expectingTopValue = false;
                        currentTopKey = "";
                    }
                }
                default -> {
                    // whitespace or primitive tokens
                }
            }
        }

        return new Delta(thinkingOut.toString(), summaryOut.toString(), actionsOut);
    }

    private void emitStringChar(char c, StringBuilder thinkingOut, StringBuilder summaryOut) {
        switch (stringTarget) {
            case TOP_KEY -> keyBuf.append(c);
            case THINKING -> thinkingOut.append(c);
            case SUMMARY -> summaryOut.append(c);
            case NONE -> {
            }
        }
    }

    /** Formats a single completed JSON action object into a concise live preview line. */
    public static String formatActionPreview(String actionJson) {
        if (actionJson == null || actionJson.isBlank()) {
            return "";
        }
        try {
            JsonNode n = MAPPER.readTree(actionJson);
            if (n == null || !n.isObject()) {
                return "";
            }
            String kind = n.path("kind").asText("").strip().toLowerCase(Locale.ROOT);
            if (kind.isEmpty()) {
                return "";
            }
            String block = formatBlockRef(n.path("block").asText("").strip(), n.get("instance"));
            return switch (kind) {
                case "set_topology" -> formatTopologyPreview(n);
                case "set_type" -> {
                    String typeName = firstText(n, "type_name", "typeName", "subtype", "model", "value");
                    yield block + " type → " + (typeName.isEmpty() ? "?" : typeName);
                }
                case "set_param" -> {
                    String param = firstText(n, "param", "parameter", "pid");
                    JsonNode val = n.get("value");
                    String valStr = val != null && val.isNumber() ? formatNumber(val.asDouble()) : firstText(n, "value");
                    yield block + " " + param + " = " + valStr;
                }
                case "set_enum" -> {
                    String param = firstText(n, "param", "parameter", "pid");
                    String opt = firstText(n, "option", "enum_option", "optionLabel", "value");
                    yield block + " " + param + " = " + opt;
                }
                case "set_cab" -> {
                    int slot = n.path("slot").asInt(1);
                    int bank = n.path("bank").asInt(0);
                    int idx = n.path("value").asInt(0);
                    yield (block.isEmpty() ? "CAB 1" : block) + " slot " + slot + " → Bank " + bank + " #" + idx;
                }
                case "set_bypass" -> {
                    boolean bypassed = n.path("bypassed").asBoolean(false);
                    yield block + (bypassed ? " bypassed" : " engaged");
                }
                case "set_channel" -> {
                    String ch = firstText(n, "channel", "value");
                    yield block + " → Channel " + ch;
                }
                case "set_scene" -> "Scene → " + n.path("value").asInt(n.path("scene").asInt(1));
                case "set_tempo" -> "Tempo → " + n.path("value").asInt(n.path("bpm").asInt(120)) + " BPM";
                case "insert_block", "add_block" -> {
                    String after = firstText(n, "after", "after_block", "afterBlock");
                    String before = firstText(n, "before", "before_block", "beforeBlock");
                    String anchor = !after.isEmpty() ? (" after " + after)
                            : (!before.isEmpty() ? (" before " + before) : "");
                    yield "+ Insert " + block + anchor;
                }
                case "remove_block" -> "- Remove " + block;
                case "move_block" -> {
                    String after = firstText(n, "after", "after_block", "afterBlock");
                    String before = firstText(n, "before", "before_block", "beforeBlock");
                    String anchor = !after.isEmpty() ? (" after " + after)
                            : (!before.isEmpty() ? (" before " + before) : "");
                    yield "⇄ Move " + block + anchor;
                }
                case "add_parallel_branch" -> {
                    List<String> blks = new ArrayList<>();
                    JsonNode arr = n.get("blocks");
                    if (arr != null && arr.isArray()) {
                        for (JsonNode b : arr) {
                            String txt = b.asText("").strip();
                            if (!txt.isEmpty()) {
                                blks.add(txt);
                            }
                        }
                    }
                    yield "⑂ Parallel branch: " + (blks.isEmpty() ? "wet row" : String.join(" → ", blks));
                }
                default -> kind + (block.isEmpty() ? "" : (" " + block));
            };
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String formatTopologyPreview(JsonNode n) {
        JsonNode root = n.has("topology") && n.get("topology").isObject() ? n.get("topology") : n;
        JsonNode stages = root.get("stages");
        if (stages != null && stages.isArray()) {
            int stageCount = stages.size();
            int parallelStages = 0;
            int totalBlocks = 0;
            for (JsonNode st : stages) {
                JsonNode lanes = st.get("lanes");
                if (lanes != null && lanes.isArray()) {
                    if (lanes.size() > 1) {
                        parallelStages++;
                    }
                    for (JsonNode lane : lanes) {
                        JsonNode blks = lane.isArray() ? lane : lane.get("blocks");
                        if (blks != null && blks.isArray()) {
                            totalBlocks += blks.size();
                        }
                    }
                }
            }
            StringBuilder sb = new StringBuilder("Topology: ");
            sb.append(stageCount).append(stageCount == 1 ? " stage" : " stages");
            if (parallelStages > 0) {
                sb.append(" (").append(parallelStages).append(" parallel)");
            }
            if (totalBlocks > 0) {
                sb.append(", ").append(totalBlocks).append(" blocks");
            }
            return sb.toString();
        }
        JsonNode chain = root.has("main_chain") ? root.get("main_chain") : root.get("mainChain");
        if (chain != null && chain.isArray()) {
            return "Topology: " + chain.size() + "-block main chain";
        }
        return "Topology layout";
    }

    private static String formatBlockRef(String block, JsonNode instNode) {
        if (block.isEmpty()) {
            return "";
        }
        if (block.matches(".*\\s\\d+$") || block.matches(".*[A-Za-z]\\d+$")) {
            return block.toUpperCase(Locale.ROOT);
        }
        int inst = instNode != null && instNode.isNumber() ? instNode.asInt(0) : 0;
        return inst > 0 ? (block.toUpperCase(Locale.ROOT) + " " + inst) : block.toUpperCase(Locale.ROOT);
    }

    private static String firstText(JsonNode node, String... keys) {
        for (String k : keys) {
            JsonNode v = node.get(k);
            if (v != null && !v.isNull()) {
                String s = v.asText("").strip();
                if (!s.isEmpty()) {
                    return s;
                }
            }
        }
        return "";
    }

    private static String formatNumber(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
