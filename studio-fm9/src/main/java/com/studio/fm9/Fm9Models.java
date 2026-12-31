package com.studio.fm9;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.grid.Fm9TopologyDiffEngine;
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

    /**
     * What the rig looked like when a plan was validated and shown for review.
     *
     * <p>A staged plan is a diff against this state: its target grid, its guard injections and the
     * channel its parameter writes land in were all worked out from it. Confirm is only honest
     * while the live rig still matches, so the baseline travels with the proposal and is compared
     * again immediately before anything is sent.
     *
     * @param touchedBlockStates for each block the plan writes to: {@code effectId -> "channel|type"}
     * @param capturedAtNanos    {@link System#nanoTime()} of the rig read the plan was validated against
     */
    public record Fm9PlanBaseline(
            int presetNumber,
            int activeScene,
            Fm9GridModel grid,
            Map<Integer, String> touchedBlockStates,
            long capturedAtNanos
    ) {
        public Fm9PlanBaseline {
            grid = grid == null ? Fm9GridModel.empty() : grid;
            touchedBlockStates = touchedBlockStates == null ? Map.of() : Map.copyOf(touchedBlockStates);
        }

        /** Captures the baseline from the rig snapshot the plan was validated against. */
        public static Fm9PlanBaseline capture(
                FullRigSnapshot rig,
                Fm9UnifiedCatalog catalog,
                Collection<Integer> effectIdsThePlanWritesTo
        ) {
            Map<Integer, String> touched = new LinkedHashMap<>();
            if (effectIdsThePlanWritesTo != null) {
                for (RigBlockSnapshot blk : rig.blocks()) {
                    if (effectIdsThePlanWritesTo.contains(blk.effectId())) {
                        touched.put(blk.effectId(), stateOf(blk));
                    }
                }
            }
            return new Fm9PlanBaseline(
                    rig.presetNumber(), rig.activeScene(), Fm9GridModel.fromSnapshot(rig, catalog), touched,
                    rig.capturedAtNanos());
        }

        /** True when {@code live} was read before this baseline, so it says nothing about later changes. */
        public boolean isNewerThan(FullRigSnapshot live) {
            return live != null && live.capturedAtNanos() - capturedAtNanos < 0;
        }

        private static String stateOf(RigBlockSnapshot blk) {
            return blk.channelLetter() + "|" + blk.activeSubtype();
        }

        /**
         * Compares the live rig with this baseline.
         *
         * @return empty while the plan still applies to what was reviewed; otherwise a short,
         *         user-facing description of the first thing that changed
         */
        public Optional<String> driftAgainst(FullRigSnapshot live, Fm9UnifiedCatalog catalog) {
            if (live == null || !live.connected()) {
                return Optional.of("the FM9 could not be read");
            }
            if (live.presetNumber() != presetNumber) {
                return Optional.of(String.format(Locale.ROOT,
                        "the preset changed from %03d to %03d", presetNumber, live.presetNumber()));
            }
            if (live.activeScene() != activeScene) {
                return Optional.of("the scene changed from " + activeScene + " to " + live.activeScene());
            }
            Fm9GridModel liveGrid = Fm9GridModel.fromSnapshot(live, catalog);
            if (!grid.equals(liveGrid)) {
                Fm9GridDiff moved = Fm9TopologyDiffEngine.diff(grid, liveGrid, catalog);
                return Optional.of("the routing grid changed (" + moved.humanSummary() + ")");
            }
            for (RigBlockSnapshot blk : live.blocks()) {
                String before = touchedBlockStates.get(blk.effectId());
                if (before == null || before.equals(stateOf(blk))) {
                    continue;
                }
                String name = blk.gridLabel() + " " + blk.instance();
                String beforeChannel = before.substring(0, Math.max(0, before.indexOf('|')));
                if (!beforeChannel.equals(blk.channelLetter())) {
                    return Optional.of(name + " switched from channel " + beforeChannel
                            + " to " + blk.channelLetter());
                }
                return Optional.of(name + " changed type to " + blk.activeSubtype());
            }
            return Optional.empty();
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
            double estimatedCpuPct,
            Fm9PlanBaseline baseline
    ) {
        public Fm9PlanProposal {
            summary = summary == null ? "" : summary;
            planDigest = planDigest == null ? "" : planDigest;
            actions = actions == null ? List.of() : List.copyOf(actions);
            inherits = inherits == null ? List.of() : List.copyOf(inherits);
            rawActionsJson = rawActionsJson == null ? "[]" : rawActionsJson;
            error = error == null ? "" : error;
        }

        /** Backwards-compatible 12-arg constructor without a staged-plan baseline (no staleness check). */
        public Fm9PlanProposal(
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
            this(ok, summary, planDigest, wholeRig, expectedPreset, actions, inherits, rawActionsJson, error,
                    targetGrid, gridDiff, estimatedCpuPct, null);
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
                    null, null, 0.0, null);
        }

        /**
         * Why this plan can no longer be applied as reviewed, or empty when it still matches the
         * live rig (or carries no baseline to compare against).
         */
        public Optional<String> driftAgainst(FullRigSnapshot live, Fm9UnifiedCatalog catalog) {
            return baseline == null ? Optional.empty() : baseline.driftAgainst(live, catalog);
        }

        public boolean hasBlockingErrors() {
            return actions.stream().anyMatch(a -> !a.validationErrors().isEmpty());
        }

        public boolean hasTopologyChanges() {
            return gridDiff != null && gridDiff.hasStructuralChanges();
        }
    }

    /**
     * @param transmitted {@code false} only when the apply was refused before any frame was sent, so
     *                    the rig is untouched and the same plan may be confirmed again later
     */
    public record Fm9ApplyReport(
            boolean ok,
            int appliedCount,
            int failedCount,
            String summary,
            List<String> details,
            boolean transmitted
    ) {
        public Fm9ApplyReport {
            summary = summary == null ? "" : summary;
            details = details == null ? List.of() : List.copyOf(details);
        }

        /** A report for an apply that reached the device (the default assumption). */
        public Fm9ApplyReport(boolean ok, int appliedCount, int failedCount, String summary, List<String> details) {
            this(ok, appliedCount, failedCount, summary, details, true);
        }

        /** The apply was refused up front: nothing was sent and nothing changed on the FM9. */
        public static Fm9ApplyReport refused(int actionCount, String summary) {
            return new Fm9ApplyReport(false, 0, actionCount, summary, List.of(), false);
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
