package com.studio.drive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.studio.drive.scenario.Step;

/**
 * Tracks which tagged controls and UI actions have been exercised during an engine session.
 *
 * <p>Reported compactly in {@link DriveEngine#status()} so interactive agents and offline
 * explorers can measure coverage without re-scanning the entire journal.
 */
final class CoverageTracker {

    private static final Set<String> INTERACTIVE_ROLES =
            Set.of("tabs", "combo", "slider", "toggle", "button", "hold");

    private final Map<String, Set<String>> actionsByControl = new TreeMap<>();
    private final Map<String, Set<String>> optionsByControl = new TreeMap<>();
    private int totalUiDispatches;

    synchronized void recordDispatch(Step step) {
        if (step == null || step.op() == null || !step.op().startsWith("ui.")) {
            return;
        }
        if ("ui.releaseOwnedHolds".equals(step.op())) {
            return;
        }
        if (!(step.get("target") instanceof String target) || target.isBlank()) {
            return;
        }
        totalUiDispatches++;
        actionsByControl.computeIfAbsent(target, k -> new TreeSet<>()).add(step.op());
        if ("ui.select".equals(step.op()) && step.get("option") instanceof String option && !option.isBlank()) {
            optionsByControl.computeIfAbsent(target, k -> new TreeSet<>()).add(option);
        }
    }

    /**
     * Builds a coverage summary against {@code liveTree}. When {@code liveTree} is {@code null}
     * (for example because the EDT is degraded), reports recorded touches without blocking.
     */
    synchronized Map<String, Object> snapshot(List<Map<String, Object>> liveTree) {
        Map<String, Object> byControl = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : actionsByControl.entrySet()) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("actions", List.copyOf(entry.getValue()));
            Set<String> options = optionsByControl.get(entry.getKey());
            if (options != null && !options.isEmpty()) {
                detail.put("options", List.copyOf(options));
            }
            byControl.put(entry.getKey(), detail);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        if (liveTree == null) {
            out.put("treeUnavailable", true);
            out.put("touchedControls", actionsByControl.size());
            out.put("totalUiDispatches", totalUiDispatches);
            out.put("byControl", byControl);
            return Snapshots.copy(out);
        }

        Set<String> interactiveIds = new TreeSet<>();
        for (Map<String, Object> node : liveTree) {
            Object idObj = node.get("id");
            Object roleObj = node.get("role");
            if (idObj instanceof String id && roleObj instanceof String role && INTERACTIVE_ROLES.contains(role)) {
                interactiveIds.add(id);
            }
        }
        int touchedInteractive = 0;
        List<String> untouched = new ArrayList<>();
        for (String id : interactiveIds) {
            if (actionsByControl.containsKey(id)) {
                touchedInteractive++;
            } else {
                untouched.add(id);
            }
        }
        double ratio = interactiveIds.isEmpty()
                ? 0.0
                : Math.rint(((double) touchedInteractive / interactiveIds.size()) * 10_000.0) / 10_000.0;

        out.put("interactiveControls", interactiveIds.size());
        out.put("touchedControls", touchedInteractive);
        out.put("touchedRatio", ratio);
        out.put("totalUiDispatches", totalUiDispatches);
        out.put("byControl", byControl);
        out.put("untouchedControls", untouched);
        return Snapshots.copy(out);
    }

    static boolean isInteractiveRole(String role) {
        return role != null && INTERACTIVE_ROLES.contains(role);
    }
}
