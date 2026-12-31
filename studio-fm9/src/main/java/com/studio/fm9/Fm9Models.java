package com.studio.fm9;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9TopologyDiffEngine.Fm9GridDiff;

/**
 * Immutable domain models for Fractal FM9 state, natural-language planning,
 * verified USB-MIDI apply reports, and lossless volatile edit-buffer snapshots.
 */
public final class Fm9Models {

    private Fm9Models() {
    }

    public record Fm9SceneInfo(int number, String name) {
        public Fm9SceneInfo {
            name = name == null ? "" : name.strip();
        }
    }

    public record Fm9BlockInfo(
            int effectId,
            String family,
            int instance,
            String label,
            boolean bypassed,
            String channel,
            int gridRow,
            int gridCol
    ) {
        public Fm9BlockInfo {
            family = family == null ? "" : family;
            label = label == null ? family : label;
            channel = (channel == null || channel.isBlank()) ? "A" : channel;
        }

        public Fm9BlockInfo(int effectId, String family, int instance, String label, boolean bypassed, String channel) {
            this(effectId, family, instance, label, bypassed, channel, -1, -1);
        }
    }

    public record Fm9RigState(
            boolean sidecarReachable,
            boolean connected,
            Integer wirePresetNumber,
            String presetLabel,
            String presetName,
            int activeScene,
            String activeSceneName,
            List<Fm9SceneInfo> scenes,
            List<Fm9BlockInfo> blocks,
            Map<String, String> values,
            boolean gigMode,
            String errorMessage
    ) {
        public Fm9RigState {
            presetLabel = presetLabel == null ? "" : presetLabel;
            presetName = presetName == null ? "" : presetName;
            activeSceneName = activeSceneName == null ? "" : activeSceneName;
            scenes = scenes == null ? List.of() : List.copyOf(scenes);
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
            values = values == null ? Map.of() : Map.copyOf(values);
            errorMessage = errorMessage == null ? "" : errorMessage;
        }

        public static Fm9RigState offline(String reason) {
            return new Fm9RigState(false, false, null, "", "", 1, "",
                    List.of(), List.of(), Map.of(), false, reason);
        }

        public static Fm9RigState unplugged(String reason) {
            return new Fm9RigState(true, false, null, "", "", 1, "",
                    List.of(), List.of(), Map.of(), false, reason);
        }

        public String displayPresetTitle() {
            if (!connected) {
                return "FM9 Unplugged";
            }
            if (!presetLabel.isBlank() && !presetName.isBlank()) {
                return presetLabel + " " + presetName;
            }
            if (!presetName.isBlank()) {
                return presetName;
            }
            return wirePresetNumber != null ? "Preset " + wirePresetNumber : "FM9 Connected";
        }
    }

    public record ChatMessage(String role, String content) {
        public ChatMessage {
            role = Objects.requireNonNull(role, "role").strip();
            content = content == null ? "" : content;
        }
    }

    public record Fm9ChatReply(
            boolean ok,
            String reply,
            String suggestedBuildPrompt,
            String error
    ) {
        public Fm9ChatReply {
            reply = reply == null ? "" : reply;
            suggestedBuildPrompt = suggestedBuildPrompt == null ? "" : suggestedBuildPrompt;
            error = error == null ? "" : error;
        }
    }

    public record Fm9Action(
            String kind,
            String block,
            int instance,
            String param,
            Double value,
            Boolean bypassed,
            String typeName,
            String position,
            String ref,
            Integer bank,
            Integer pedal,
            String reason,
            List<String> validationErrors,
            List<String> validationWarnings,
            String rawJson
    ) {
        public Fm9Action {
            kind = kind == null ? "" : kind;
            block = block == null ? "" : block;
            param = param == null ? "" : param;
            typeName = typeName == null ? "" : typeName;
            position = position == null ? "" : position;
            ref = ref == null ? "" : ref;
            reason = reason == null ? "" : reason;
            validationErrors = validationErrors == null ? List.of() : List.copyOf(validationErrors);
            validationWarnings = validationWarnings == null ? List.of() : List.copyOf(validationWarnings);
            rawJson = rawJson == null ? "{}" : rawJson;
        }

        public String option() {
            return typeName;
        }

        public int slot() {
            return (pedal == null || pedal < 1) ? 1 : pedal;
        }

        public String humanLine() {
            String blk = block.isBlank() ? "" : (block + (instance >= 1 ? " " + instance : ""));
            String paramDisplay = !ref.isBlank() ? ref : param;
            String desc = switch (kind) {
                case "set_param" -> blk + " · " + paramDisplay + " → "
                        + (value != null ? formatNum(value) : typeName);
                case "set_enum" -> blk + " · " + paramDisplay + " → " + typeName;
                case "set_type" -> blk + " [Subtype] → " + typeName;
                case "set_cab" -> (blk.isBlank() ? "CAB 1" : blk) + " (Slot " + slot() + ") → "
                        + (!typeName.isBlank() ? typeName
                        : ("bank " + bank + " #" + (value == null ? "?" : value.intValue())));
                case "set_bypass" -> blk + (Boolean.TRUE.equals(bypassed) ? " → BYPASS" : " → ENGAGE");
                case "set_channel" -> blk + " channel → "
                        + (!typeName.isBlank() ? typeName
                        : (value != null && value >= 0 && value <= 3
                                ? String.valueOf((char) ('A' + value.intValue())) : value));
                case "set_scene" -> "Scene → " + (value == null ? "?" : value.intValue());
                case "set_tempo" -> "Tempo → " + (value == null ? "?" : value.intValue()) + " BPM";
                case "add_block", "insert_block" -> "Insert " + blk
                        + (!ref.isBlank() ? " (" + ref + ")" : (position.isBlank() ? "" : " (" + position + ")"));
                case "remove_block" -> "Remove " + blk
                        + (!ref.isBlank() ? " (" + ref + ")" : "");
                case "move_block" -> "Move " + blk
                        + (!ref.isBlank() ? " → " + ref : "");
                case "add_parallel_branch" -> "Add parallel branch: " + (!ref.isBlank() ? ref : typeName);
                case "set_topology" -> "Build 6×14 grid topology"
                        + (!ref.isBlank() ? ": " + ref : "");
                case "rename_preset" -> "Rename preset → \"" + typeName + "\"";
                case "rename_scene" -> "Rename Scene " + (value == null ? "?" : value.intValue())
                        + " → \"" + typeName + "\"";
                default -> kind + (blk.isBlank() ? "" : " " + blk);
            };
            if (!reason.isBlank()) {
                return desc + "  — " + reason;
            }
            return desc;
        }

        private static String formatNum(double v) {
            if (v == Math.rint(v)) {
                return Long.toString(Math.round(v));
            }
            return String.format(java.util.Locale.ROOT, "%.2f", v);
        }
    }

    public record Fm9PlanProposal(
            boolean ok,
            String summary,
            String planDigest,
            boolean wholeRig,
            Integer expectedPreset,
            List<Fm9Action> actions,
            List<String> inherits,
            String rawActionsJson,
            String error,
            Fm9GridModel targetGrid,
            Fm9GridDiff gridDiff,
            double estimatedCpuPct
    ) {
        public Fm9PlanProposal {
            summary = summary == null ? "" : summary;
            planDigest = planDigest == null ? "" : planDigest;
            actions = actions == null ? List.of() : List.copyOf(actions);
            inherits = inherits == null ? List.of() : List.copyOf(inherits);
            rawActionsJson = rawActionsJson == null ? "[]" : rawActionsJson;
            error = error == null ? "" : error;
        }

        /** Backwards-compatible 9-arg constructor without topology diff metadata. */
        public Fm9PlanProposal(
                boolean ok,
                String summary,
                String planDigest,
                boolean wholeRig,
                Integer expectedPreset,
                List<Fm9Action> actions,
                List<String> inherits,
                String rawActionsJson,
                String error
        ) {
            this(ok, summary, planDigest, wholeRig, expectedPreset, actions, inherits, rawActionsJson, error,
                    null, null, 0.0);
        }

        public boolean hasBlockingErrors() {
            return actions.stream().anyMatch(a -> !a.validationErrors().isEmpty());
        }

        public boolean hasTopologyChanges() {
            return gridDiff != null && gridDiff.hasStructuralChanges();
        }
    }

    public record Fm9ApplyReport(
            boolean ok,
            int appliedCount,
            int failedCount,
            String summary,
            List<String> details
    ) {
        public Fm9ApplyReport {
            summary = summary == null ? "" : summary;
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    public record Fm9SnapshotStatus(
            boolean undoAvailable,
            String undoSummary,
            boolean slotAAvailable,
            boolean slotBAvailable
    ) {
        public Fm9SnapshotStatus {
            undoSummary = undoSummary == null ? "" : undoSummary;
        }
    }
}
