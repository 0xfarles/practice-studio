package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9RigApi;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.GridCell;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;

/**
 * Deterministic subtype-aware semantic validator for proposed FM9 action plans ({@code ADR-4.4}).
 *
 * <p>Tracks simulated grid placement ({@code add_block}) and subtype transitions ({@code set_type})
 * sequentially across the plan so subsequent {@code set_param} and {@code set_enum} actions are
 * validated against the exact subtype that will be active when that action executes.
 */
public final class Fm9PlanValidator {

    private static final Set<String> VALID_KINDS = Set.of(
            "set_param", "set_enum", "set_type", "set_cab",
            "set_bypass", "set_channel", "set_scene", "set_tempo", "add_block"
    );

    public record ValidatedPlan(
            List<Fm9Action> actions,
            List<String> blockingErrors,
            List<String> inheritedBlocks
    ) {
        public boolean ok() {
            return blockingErrors.isEmpty();
        }
    }

    private Fm9PlanValidator() {
    }

    /** Adapter returning flat error strings for {@link com.javabot.ai.RepairLoop}. */
    public static List<String> validateForRepair(
            ParsedPlanSpec spec,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog,
            boolean allowInspectBounce
    ) {
        if (allowInspectBounce && !spec.inspectRequests().isEmpty() && spec.actions().isEmpty()) {
            List<String> errs = new ArrayList<>();
            for (var ir : spec.inspectRequests()) {
                if (catalog.block(ir.block()).isEmpty()) {
                    errs.add("Unknown block '" + ir.block() + "' in inspect_requests.");
                }
            }
            return errs;
        }
        return validate(spec, rig, catalog).blockingErrors();
    }

    public static ValidatedPlan validate(
            ParsedPlanSpec spec,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog
    ) {
        List<String> allBlockingErrors = new ArrayList<>();
        if (spec == null || spec.actions().isEmpty()) {
            allBlockingErrors.add("Plan contains 0 actions — provide at least 1 valid FM9 action in 'actions'.");
            return new ValidatedPlan(List.of(), allBlockingErrors, List.of());
        }

        // Seed simulated state from live rig snapshot
        Set<Integer> onGridEffectIds = new HashSet<>();
        Map<Integer, String> activeSubtypeByEffectId = new HashMap<>();
        Map<Integer, RigBlockSnapshot> liveBlockByEffectId = new HashMap<>();
        int freeShuntsRemaining = 4;

        if (rig != null && rig.connected()) {
            for (RigBlockSnapshot blk : rig.blocks()) {
                onGridEffectIds.add(blk.effectId());
                activeSubtypeByEffectId.put(blk.effectId(), blk.activeSubtype());
                liveBlockByEffectId.put(blk.effectId(), blk);
            }
            freeShuntsRemaining = (int) rig.gridCells().stream().filter(GridCell::shunt).count();
        } else {
            // Offline validation fallback: assume every targetable block is present
            for (BlockSpec b : catalog.blocks()) {
                onGridEffectIds.addAll(b.effectIds());
            }
        }

        Set<Integer> touchedEffectIds = new LinkedHashSet<>();
        List<Fm9Action> validatedActions = new ArrayList<>(spec.actions().size());

        int actionNum = 0;
        for (RawActionItem item : spec.actions()) {
            actionNum++;
            String prefix = "Action #" + actionNum + " (" + item.kind() + "): ";
            List<String> itemErrors = new ArrayList<>();
            List<String> itemWarnings = new ArrayList<>();

            String kind = item.kind();
            if (!VALID_KINDS.contains(kind)) {
                itemErrors.add(prefix + "Unknown action kind '" + kind + "'. Valid kinds: " + VALID_KINDS);
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", item.param(), item.typeName(), item.value(),
                        itemErrors, itemWarnings));
                continue;
            }

            if ("set_tempo".equals(kind)) {
                if (item.value() == null) {
                    itemErrors.add(prefix + "set_tempo requires numeric 'value' in [30..250] BPM.");
                } else {
                    int bpm = (int) Math.round(item.value());
                    if (bpm < Fm9RigApi.MIN_TEMPO_BPM || bpm > Fm9RigApi.MAX_TEMPO_BPM) {
                        itemErrors.add(prefix + "Tempo " + bpm + " BPM is outside FM9 hardware bounds [30..250] BPM.");
                    }
                }
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", "", "", item.value(), itemErrors, itemWarnings));
                continue;
            }

            if ("set_scene".equals(kind)) {
                if (item.value() == null) {
                    itemErrors.add(prefix + "set_scene requires numeric 'value' in [1..8].");
                } else {
                    int sc = (int) Math.round(item.value());
                    if (sc < 1 || sc > 8) {
                        itemErrors.add(prefix + "Scene " + sc + " is outside valid FM9 scene numbers [1..8].");
                    }
                }
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, "", "", "", item.value(), itemErrors, itemWarnings));
                continue;
            }

            // Remaining action kinds target a specific (block, instance)
            String rawBlock = "set_cab".equals(kind) && item.block().isBlank() ? "CAB" : item.block();
            Optional<BlockSpec> bOpt = catalog.block(rawBlock);
            if (bOpt.isEmpty()) {
                itemErrors.add(prefix + "Unknown FM9 block '" + rawBlock + "'. Valid blocks include: "
                        + catalog.blocks().stream().map(BlockSpec::family).limit(24).collect(Collectors.joining(", ")));
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, rawBlock, item.param(), item.typeName(), item.value(),
                        itemErrors, itemWarnings));
                continue;
            }
            BlockSpec b = bOpt.get();
            if ("CONTROLLERS".equals(b.family()) && "add_block".equals(kind)) {
                itemErrors.add(prefix + "CONTROLLERS is an internal system table and cannot be placed on the grid.");
            }
            int inst = item.instance() > 0 ? item.instance() : Fm9UnifiedCatalog.extractTrailingInstance(rawBlock);
            int eid = b.effectIdForInstance(inst).orElse(-1);
            if (eid < 0) {
                itemErrors.add(prefix + "Block " + b.family() + " supports instances 1.." + b.maxInstances()
                        + " on FM9 (got instance " + inst + ").");
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), item.param(), item.typeName(), item.value(),
                        itemErrors, itemWarnings));
                continue;
            }

            if ("add_block".equals(kind)) {
                String pos = item.position().isBlank() ? "any" : item.position().toLowerCase(Locale.ROOT);
                if (!Set.of("pre", "post", "any").contains(pos)) {
                    itemErrors.add(prefix + "add_block 'position' must be 'pre', 'post', or 'any' (got '" + item.position() + "').");
                }
                if (onGridEffectIds.contains(eid)) {
                    itemWarnings.add(b.gridLabel() + " " + inst + " is already on the grid (add_block will be a safe no-op).");
                } else if (freeShuntsRemaining <= 0) {
                    itemErrors.add(prefix + "No free shunt cells remain on the active FM9 routing grid to place "
                            + b.family() + " " + inst + ".");
                } else {
                    onGridEffectIds.add(eid);
                    freeShuntsRemaining--;
                    if (!b.subtypes().isEmpty()) {
                        activeSubtypeByEffectId.putIfAbsent(eid, b.subtypes().get(0).name());
                    }
                }
                touchedEffectIds.add(eid);
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), "", "", null, itemErrors, itemWarnings));
                continue;
            }

            // Verify block is present on grid (either already loaded or added earlier in this plan!)
            if (!"CONTROLLERS".equals(b.family()) && !onGridEffectIds.contains(eid)) {
                itemErrors.add(prefix + b.family() + " " + inst + " is NOT currently on the FM9 routing grid. "
                        + "Emit {\"kind\":\"add_block\",\"block\":\"" + b.family() + "\",\"instance\":" + inst
                        + ",\"position\":\"pre\"|\"post\"} BEFORE configuring " + b.family() + ".");
                allBlockingErrors.addAll(itemErrors);
                validatedActions.add(toDomainAction(item, b.family(), item.param(), item.typeName(), item.value(),
                        itemErrors, itemWarnings));
                continue;
            }
            touchedEffectIds.add(eid);

            switch (kind) {
                case "set_bypass" -> {
                    if (item.bypassed() == null) {
                        itemErrors.add(prefix + "set_bypass requires boolean 'bypassed' (true = bypass, false = engage).");
                    }
                    validatedActions.add(toDomainAction(item, b.family(), "", "", null, itemErrors, itemWarnings));
                }

                case "set_channel" -> {
                    String ch = item.channel().toUpperCase(Locale.ROOT);
                    if (ch.length() != 1 || ch.charAt(0) < 'A' || ch.charAt(0) > 'D') {
                        itemErrors.add(prefix + "set_channel requires 'channel' in [\"A\", \"B\", \"C\", \"D\"] (got '"
                                + item.channel() + "').");
                        validatedActions.add(toDomainAction(item, b.family(), "", item.channel(), null,
                                itemErrors, itemWarnings));
                    } else {
                        double chNum = ch.charAt(0) - 'A';
                        validatedActions.add(toDomainAction(item, b.family(), "", ch, chNum, itemErrors, itemWarnings));
                    }
                }

                case "set_cab" -> {
                    if (!"CAB".equals(b.family())) {
                        itemErrors.add(prefix + "set_cab can only target block 'CAB' (got '" + b.family() + "').");
                    }
                    int slot = item.slot() == null ? 1 : item.slot();
                    int bank = item.bank() == null ? 0 : item.bank();
                    if (slot < 1 || slot > 2) {
                        itemErrors.add(prefix + "FM9 CAB block supports slot 1 or 2 (got slot " + slot + ").");
                    }
                    if (!Set.of(0, 1, 3).contains(bank)) {
                        itemErrors.add(prefix + "set_cab 'bank' must be 0 (Factory 1), 1 (Factory 2), or 3 (Legacy); "
                                + "user cab bank 2 is restricted.");
                    }
                    String resolvedCabTitle = "";
                    if (item.value() == null) {
                        itemErrors.add(prefix + "set_cab requires integer cab ordinal 'value' (0..1023).");
                    } else {
                        int ord = (int) Math.round(item.value());
                        int maxOrd = bank == 3 ? 188 : 1023;
                        if (ord < 0 || ord > maxOrd) {
                            itemErrors.add(prefix + "Cab ordinal " + ord + " out of bounds [0.." + maxOrd
                                    + "] for bank " + bank + ".");
                        } else {
                            resolvedCabTitle = catalog.cabName(bank, ord);
                        }
                    }
                    Fm9Action cabAction = new Fm9Action(
                            "set_cab", "CAB", inst, "", item.value(), null,
                            resolvedCabTitle, "", "", bank, slot, item.reason(),
                            itemErrors, itemWarnings, item.rawJson());
                    validatedActions.add(cabAction);
                }

                case "set_type" -> {
                    if (b.primaryTypePid() == null && b.secondaryTypePid() == null) {
                        itemErrors.add(prefix + "Block " + b.family() + " does not have selectable subtypes.");
                        validatedActions.add(toDomainAction(item, b.family(), "", item.typeName(), null,
                                itemErrors, itemWarnings));
                    } else if (item.typeName().isBlank()) {
                        itemErrors.add(prefix + "set_type requires non-empty 'type_name'.");
                        validatedActions.add(toDomainAction(item, b.family(), "", "", null, itemErrors, itemWarnings));
                    } else {
                        Optional<TypeResolution> resOpt = catalog.resolveType(b.family(), item.typeName());
                        if (resOpt.isEmpty()) {
                            String examples = b.subtypes().stream().map(SubtypeSpec::name).limit(20)
                                    .collect(Collectors.joining(", "));
                            itemErrors.add(prefix + "Unknown subtype '" + item.typeName() + "' for block "
                                    + b.family() + ". Valid subtypes include: [" + examples + "]");
                            validatedActions.add(toDomainAction(item, b.family(), "", item.typeName(), null,
                                    itemErrors, itemWarnings));
                        } else {
                            TypeResolution res = resOpt.get();
                            String newActive = res.subtypeSpec() != null ? res.subtypeSpec().name() : res.wireOptionName();
                            activeSubtypeByEffectId.put(eid, newActive);
                            validatedActions.add(toDomainAction(
                                    item, b.family(), "", res.wireOptionName(), (double) res.ordinal(),
                                    itemErrors, itemWarnings));
                        }
                    }
                }

                case "set_param" -> {
                    Optional<ParamSpec> pOpt = b.findParam(item.param());
                    String activeSubName = activeSubtypeByEffectId.getOrDefault(eid, "");
                    Optional<SubtypeSpec> subOpt = b.findSubtype(activeSubName);

                    if (pOpt.isEmpty()) {
                        itemErrors.add(prefix + "Unknown parameter '" + item.param() + "' on block " + b.family()
                                + ". Active parameters include: " + sampleActiveNames(b, subOpt.orElse(null)));
                        validatedActions.add(toDomainAction(item, b.family(), item.param(), "", item.value(),
                                itemErrors, itemWarnings));
                    } else {
                        ParamSpec p = pOpt.get();
                        String humanLabel = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                        if (p.isEnum() && !p.options().isEmpty()) {
                            itemErrors.add(prefix + p.name() + " ('" + humanLabel
                                    + "') is an enum selector, not a continuous parameter. "
                                    + "Change 'kind' to \"set_enum\" and set \"option\" to one of: "
                                    + formatOptionSample(p.options()));
                        } else if (subOpt.isPresent() && !subOpt.get().isPidActive(p.pid())) {
                            itemErrors.add(prefix + buildInactiveSubtypeMessage(b, subOpt.get(), p));
                        } else if (item.value() == null || !Double.isFinite(item.value())) {
                            itemErrors.add(prefix + "set_param on " + p.name() + " requires a finite numeric 'value' in ["
                                    + p.min() + " .. " + p.max() + (p.unit().isBlank() ? "" : " " + p.unit()) + "].");
                        } else {
                            double val = item.value();
                            double eps = Math.max(1e-4, Math.abs(p.max() - p.min()) * 0.001);
                            if (val < p.min() - eps || val > p.max() + eps) {
                                itemErrors.add(prefix + "Value " + val + " for " + p.name() + " ('" + humanLabel
                                        + "') is out of range [" + p.min() + " .. " + p.max()
                                        + (p.unit().isBlank() ? "" : " " + p.unit()) + "].");
                            }
                        }
                        checkModifierWarning(liveBlockByEffectId.get(eid), p, itemWarnings);
                        String displayRef = formatParamDisplayRef(p, humanLabel, activeSubName);
                        validatedActions.add(new Fm9Action(
                                "set_param", b.family(), inst, p.name(), item.value(), null,
                                p.unit(), "", displayRef, null, null, item.reason(),
                                itemErrors, itemWarnings, item.rawJson()));
                    }
                }

                case "set_enum" -> {
                    Optional<ParamSpec> pOpt = b.findParam(item.param());
                    String activeSubName = activeSubtypeByEffectId.getOrDefault(eid, "");
                    Optional<SubtypeSpec> subOpt = b.findSubtype(activeSubName);

                    if (pOpt.isEmpty()) {
                        itemErrors.add(prefix + "Unknown parameter '" + item.param() + "' on block " + b.family()
                                + ". Active parameters include: " + sampleActiveNames(b, subOpt.orElse(null)));
                        validatedActions.add(toDomainAction(item, b.family(), item.param(), item.option(), null,
                                itemErrors, itemWarnings));
                    } else {
                        ParamSpec p = pOpt.get();
                        String humanLabel = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                        if (!p.isEnum() || p.options().isEmpty()) {
                            itemErrors.add(prefix + p.name() + " ('" + humanLabel
                                    + "') is a continuous parameter [" + p.min() + ".." + p.max()
                                    + "], not an enum. Use \"kind\": \"set_param\" with numeric \"value\".");
                            validatedActions.add(toDomainAction(item, b.family(), p.name(), item.option(), null,
                                    itemErrors, itemWarnings));
                        } else if (subOpt.isPresent() && !subOpt.get().isPidActive(p.pid())) {
                            itemErrors.add(prefix + buildInactiveSubtypeMessage(b, subOpt.get(), p));
                            validatedActions.add(toDomainAction(item, b.family(), p.name(), item.option(), null,
                                    itemErrors, itemWarnings));
                        } else {
                            int ord = p.resolveOptionOrdinal(item.option());
                            if (ord < 0) {
                                itemErrors.add(prefix + "Invalid option '" + item.option() + "' for " + p.name()
                                        + " ('" + humanLabel + "'). Valid options: " + formatOptionSample(p.options()));
                                validatedActions.add(toDomainAction(item, b.family(), p.name(), item.option(), null,
                                        itemErrors, itemWarnings));
                            } else {
                                checkModifierWarning(liveBlockByEffectId.get(eid), p, itemWarnings);
                                String canonicalOpt = p.optionAt(ord);
                                String displayRef = formatParamDisplayRef(p, humanLabel, activeSubName);
                                validatedActions.add(new Fm9Action(
                                        "set_enum", b.family(), inst, p.name(), (double) ord, null,
                                        canonicalOpt, "", displayRef, null, null, item.reason(),
                                        itemErrors, itemWarnings, item.rawJson()));
                            }
                        }
                    }
                }
                default -> {
                }
            }

            allBlockingErrors.addAll(itemErrors);
        }

        // Compute untouched on-grid blocks ("inherits")
        List<String> inherits = new ArrayList<>();
        if (rig != null && rig.connected()) {
            for (RigBlockSnapshot blk : rig.blocks()) {
                if (!touchedEffectIds.contains(blk.effectId())
                        && !"INPUT".equals(blk.family())
                        && !"OUTPUT".equals(blk.family())) {
                    inherits.add(blk.gridLabel() + " " + blk.instance());
                }
            }
        }

        return new ValidatedPlan(List.copyOf(validatedActions), List.copyOf(allBlockingErrors), List.copyOf(inherits));
    }

    private static String buildInactiveSubtypeMessage(BlockSpec b, SubtypeSpec sub, ParamSpec p) {
        String custom = sub.repairHintFor(p.name());
        if (!custom.isBlank()) {
            return p.name() + " is inactive on subtype '" + sub.name() + "' — '" + sub.name() + "' " + custom;
        }
        return p.name() + " ('" + p.displayLabel() + "') is inactive on " + b.family() + " subtype '"
                + sub.name() + "'. Active controls on '" + sub.name() + "' are: " + sampleActiveNames(b, sub);
    }

    private static String sampleActiveNames(BlockSpec b, SubtypeSpec sub) {
        List<ParamSpec> active = sub != null ? b.activeParamsFor(sub.name()) : b.params();
        return active.stream()
                .filter(p -> !p.hidden() && !p.name().endsWith("_BYPASS") && !p.name().endsWith("_SCENEIGNORE"))
                .limit(22)
                .map(p -> p.name() + " ('" + (sub != null ? sub.effectiveLabel(p) : p.displayLabel()) + "')")
                .collect(Collectors.joining(", "));
    }

    private static String formatOptionSample(List<String> options) {
        List<String> clean = options.stream().map(String::strip).toList();
        if (clean.size() <= 30) {
            return clean.toString();
        }
        List<String> sample = new ArrayList<>(clean.subList(0, 12));
        for (String musical : List.of("1/16", "1/8 TRIP", "1/8", "1/8 DOT", "1/4 TRIP", "1/4", "1/4 DOT", "1/2")) {
            if (clean.contains(musical) && !sample.contains(musical)) {
                sample.add(musical);
            }
        }
        return sample + " ... (" + clean.size() + " options total)";
    }

    private static void checkModifierWarning(RigBlockSnapshot liveBlock, ParamSpec p, List<String> warnings) {
        if (liveBlock == null) {
            return;
        }
        DecodedParamValue pv = liveBlock.params().get(p.name());
        if (pv != null && pv.modifierDriven()) {
            warnings.add(p.name() + " is currently controlled by modifier " + pv.modifierSource());
        }
    }

    private static String formatParamDisplayRef(ParamSpec p, String humanLabel, String activeSubtype) {
        String base = humanLabel + " (" + p.name() + ")";
        if (activeSubtype != null && !activeSubtype.isBlank()) {
            return "[" + activeSubtype + "] " + humanLabel;
        }
        return base;
    }

    private static Fm9Action toDomainAction(
            RawActionItem item,
            String resolvedBlock,
            String resolvedParam,
            String typeOrOption,
            Double value,
            List<String> errors,
            List<String> warnings
    ) {
        return new Fm9Action(
                item.kind(),
                resolvedBlock,
                item.instance(),
                resolvedParam,
                value,
                item.bypassed(),
                typeOrOption,
                item.position(),
                "",
                item.bank(),
                item.slot(),
                item.reason(),
                errors,
                warnings,
                item.rawJson()
        );
    }
}
