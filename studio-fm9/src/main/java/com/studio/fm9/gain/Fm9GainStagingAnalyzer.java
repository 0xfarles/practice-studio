package com.studio.fm9.gain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9PlanBaseline;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;
import com.studio.fm9.planner.Fm9TopologyValidator;
import com.studio.fm9.planner.Fm9TopologyValidator.TopologyAudit;

/**
 * Zero-latency static gain-staging &amp; headroom linter operating on a live FM9
 * {@link FullRigSnapshot} + {@code 6 × 14} {@link Fm9GridModel}.
 *
 * <p>Catches genuine Fractal tone &amp; level traps — parallel dry-signal doubling,
 * hot or buried Amp levels compensated downstream, excessive Drive/Comp makeup gain
 * jumps, high Input gate choke thresholds, and extreme Output scene trims — and can
 * compile deterministic fix actions into a standard Human-in-Command {@link Fm9PlanProposal}.
 */
public final class Fm9GainStagingAnalyzer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Set<String> PARALLEL_WET_FAMILIES = Set.of(
            "DELAY", "REVERB", "MULTITAP", "PLEX", "MEGATAP", "TENTAP",
            "CHORUS", "FLANGER", "PHASER", "ROTARY", "PITCH", "RESONATOR", "RINGMOD"
    );

    public enum Severity {
        CRITICAL,
        WARNING,
        INFO
    }

    public record Fm9GainFinding(
            Severity severity,
            String code,
            int effectId,
            String blockLabel,
            String title,
            String detail,
            List<RawActionItem> fixActions
    ) {
        public Fm9GainFinding {
            severity = severity == null ? Severity.INFO : severity;
            code = code == null ? "" : code;
            blockLabel = blockLabel == null ? "" : blockLabel;
            title = title == null ? "" : title;
            detail = detail == null ? "" : detail;
            fixActions = fixActions == null ? List.of() : List.copyOf(fixActions);
        }

        public boolean hasAutoFix() {
            return !fixActions.isEmpty();
        }
    }

    public record Fm9GainAuditReport(
            List<Fm9GainFinding> findings,
            Map<Integer, String> tileBadgeByEffectId,
            Map<Integer, Severity> worstSeverityByEffectId,
            int criticalCount,
            int warningCount
    ) {
        public Fm9GainAuditReport {
            findings = findings == null ? List.of() : List.copyOf(findings);
            tileBadgeByEffectId = tileBadgeByEffectId == null ? Map.of() : Map.copyOf(tileBadgeByEffectId);
            worstSeverityByEffectId = worstSeverityByEffectId == null ? Map.of() : Map.copyOf(worstSeverityByEffectId);
        }

        public static Fm9GainAuditReport empty() {
            return new Fm9GainAuditReport(List.of(), Map.of(), Map.of(), 0, 0);
        }

        public int alertCount() {
            return criticalCount + warningCount;
        }

        public boolean hasAutoFixes() {
            return findings.stream().anyMatch(Fm9GainFinding::hasAutoFix);
        }
    }

    private Fm9GainStagingAnalyzer() {
    }

    /** Runs the full static gain-staging &amp; headroom audit over a live connected snapshot. */
    public static Fm9GainAuditReport analyze(
            FullRigSnapshot rig,
            Fm9GridModel grid,
            Fm9UnifiedCatalog catalog
    ) {
        if (rig == null || !rig.connected() || rig.blocks().isEmpty() || catalog == null) {
            return Fm9GainAuditReport.empty();
        }
        Fm9GridModel effectiveGrid = grid != null ? grid : Fm9GridModel.fromSnapshot(rig, catalog);
        TopologyAudit topoAudit = Fm9TopologyValidator.audit(effectiveGrid, catalog, Map.of());
        Set<Integer> parallelWetEids = topoAudit.parallelWetEffectIds();

        List<Fm9GainFinding> findings = new ArrayList<>();
        Map<Integer, String> tileBadges = new LinkedHashMap<>();
        Map<Integer, Severity> worstSeverity = new LinkedHashMap<>();

        RigBlockSnapshot amp1 = null;
        RigBlockSnapshot cab1 = null;
        RigBlockSnapshot out1 = null;

        for (RigBlockSnapshot blk : rig.blocks()) {
            if ("AMP".equals(blk.family()) && blk.instance() == 1 && !blk.bypassed()) {
                amp1 = blk;
            } else if ("CAB".equals(blk.family()) && blk.instance() == 1 && !blk.bypassed()) {
                cab1 = blk;
            } else if ("OUTPUT".equals(blk.family()) && blk.instance() == 1) {
                out1 = blk;
            }

            // Tile gain badge for optional Gain Overlay on Fm9GridCanvas
            String badge = buildTileGainBadge(blk, parallelWetEids.contains(blk.effectId()));
            if (!badge.isEmpty()) {
                tileBadges.put(blk.effectId(), badge);
            }

            String loc = formatBlockLocation(blk);

            // 1. Parallel wet-only dry-doubling / THRU bypass trap
            if (parallelWetEids.contains(blk.effectId())
                    && PARALLEL_WET_FAMILIES.contains(blk.family())
                    && !blk.bypassed()) {
                checkParallelWetBlock(blk, loc, catalog, findings);
            }

            // 2. Amp block hot / buried output level
            if ("AMP".equals(blk.family()) && !blk.bypassed()) {
                DecodedParamValue lvl = blk.params().get("DISTORT_LEVEL");
                if (lvl != null && lvl.activeOnSubtype()) {
                    double db = lvl.numericValue();
                    if (db > 2.0) {
                        findings.add(new Fm9GainFinding(
                                Severity.WARNING,
                                "AMP_LEVEL_HOT",
                                blk.effectId(),
                                loc,
                                String.format(Locale.ROOT, "Amp Level is hot (%+.1f dB)", db),
                                "Amp block Level above +2 dB frequently pushes Output 1 into digital clipping. "
                                        + "Run Strum-to-Target Leveling or trim DISTORT_LEVEL toward -6..0 dB.",
                                List.of(rawSetParam(blk.family(), blk.instance(), "DISTORT_LEVEL", -4.0,
                                        "Bring hot Amp Level into clean Output 1 headroom"))
                        ));
                    }
                }
            }

            // 3. Pre-Amp Drive / Comp excessive makeup-gain jump risk
            if ("DRIVE".equals(blk.family()) && !blk.bypassed()) {
                DecodedParamValue lvl = blk.params().get("FUZZ_LEVEL");
                if (lvl != null && lvl.activeOnSubtype() && lvl.numericValue() > 7.5) {
                    double v = lvl.numericValue();
                    findings.add(new Fm9GainFinding(
                            Severity.WARNING,
                            "DRIVE_LEVEL_HIGH",
                            blk.effectId(),
                            loc,
                            String.format(Locale.ROOT, "Drive Level is high (%.1f/10)", v),
                            "High Drive Level can cause a large volume jump when toggled unless intentionally "
                                    + "slamming a clean amp into breakup.",
                            List.of()
                    ));
                }
            }
            if ("COMP".equals(blk.family()) && !blk.bypassed()) {
                DecodedParamValue lvl = blk.params().get("COMP_LEVEL");
                if (lvl != null && lvl.activeOnSubtype() && lvl.numericValue() > 8.0) {
                    double db = lvl.numericValue();
                    findings.add(new Fm9GainFinding(
                            Severity.WARNING,
                            "COMP_MAKEUP_HIGH",
                            blk.effectId(),
                            loc,
                            String.format(Locale.ROOT, "Compressor makeup Level is high (%+.1f dB)", db),
                            "Excessive compressor makeup gain can over-drive downstream Amp/Drive stages or "
                                    + "cause level drops when bypassed.",
                            List.of()
                    ));
                }
            }

            // 4. Input gate threshold choke warning
            if ("INPUT".equals(blk.family()) && blk.instance() == 1 && !blk.bypassed()) {
                DecodedParamValue thresh = blk.params().get("INPUT_THRESH");
                if (thresh != null && thresh.activeOnSubtype() && thresh.numericValue() > -50.0) {
                    double db = thresh.numericValue();
                    findings.add(new Fm9GainFinding(
                            Severity.WARNING,
                            "INPUT_GATE_HIGH",
                            blk.effectId(),
                            loc,
                            String.format(Locale.ROOT, "Input 1 Gate threshold is high (%.1f dB)", db),
                            "Thresholds above -50 dB often chop clean sustain and touch sensitivity. "
                                    + "Use the 2-second Noise-Floor Gate Calibrator to set it right above pickup hum.",
                            List.of(rawSetParam("INPUT", 1, "INPUT_THRESH", -60.0,
                                    "Relax high Input 1 gate threshold to preserve sustain"))
                    ));
                }
            }

            // 5. Extreme Output 1 scene trim compensation
            if ("OUTPUT".equals(blk.family()) && blk.instance() == 1) {
                for (int sc = 1; sc <= 8; sc++) {
                    DecodedParamValue sv = blk.params().get("OUTPUT_SCENE" + sc);
                    if (sv != null && sv.activeOnSubtype() && Math.abs(sv.numericValue()) > 6.0) {
                        double db = sv.numericValue();
                        findings.add(new Fm9GainFinding(
                                Severity.INFO,
                                "SCENE_TRIM_EXTREME",
                                blk.effectId(),
                                loc + " S" + sc,
                                String.format(Locale.ROOT, "Output 1 Scene %d trim is large (%+.1f dB)", sc, db),
                                "Large Output Scene trims (> ±6 dB) usually indicate the underlying Amp channel "
                                        + "Level is far off nominal. Consider leveling via Amp Level instead.",
                                List.of()
                        ));
                    }
                }
            }
        }

        // 6. Buried Amp Level compensated by hot Cab/Output boost downstream
        if (amp1 != null) {
            DecodedParamValue ampLvl = amp1.params().get("DISTORT_LEVEL");
            DecodedParamValue cabLvl = cab1 != null ? cab1.params().get("CABINET_LEVEL") : null;
            DecodedParamValue outLvl = out1 != null ? out1.params().get("OUTPUT_LEVEL") : null;
            if (ampLvl != null && ampLvl.numericValue() < -24.0) {
                double postBoost = (cabLvl != null ? Math.max(0.0, cabLvl.numericValue()) : 0.0)
                        + (outLvl != null ? Math.max(0.0, outLvl.numericValue()) : 0.0);
                if (postBoost >= 6.0) {
                    findings.add(new Fm9GainFinding(
                            Severity.WARNING,
                            "AMP_BURIED_POST_BOOSTED",
                            amp1.effectId(),
                            formatBlockLocation(amp1),
                            String.format(Locale.ROOT, "Amp 1 Level buried (%.1f dB) with +%+.1f dB post boost",
                                    ampLvl.numericValue(), postBoost).replace("++", "+"),
                            "Running Amp Level very low while boosting Cab/Output downstream makes scene leveling "
                                    + "harder to balance cleanly across channels.",
                            List.of()
                    ));
                }
            }
        }

        int critical = 0;
        int warning = 0;
        for (Fm9GainFinding f : findings) {
            if (f.severity() == Severity.CRITICAL) {
                critical++;
            } else if (f.severity() == Severity.WARNING) {
                warning++;
            }
            worstSeverity.merge(f.effectId(), f.severity(),
                    (a, b) -> a.ordinal() <= b.ordinal() ? a : b);
            if (f.severity() == Severity.CRITICAL && "PARALLEL_DRY_DOUBLING".equals(f.code())) {
                tileBadges.put(f.effectId(), "DRY+6!");
            }
        }

        return new Fm9GainAuditReport(findings, tileBadges, worstSeverity, critical, warning);
    }

    private static void checkParallelWetBlock(
            RigBlockSnapshot blk,
            String loc,
            Fm9UnifiedCatalog catalog,
            List<Fm9GainFinding> findings
    ) {
        String mixKey = findSuffixedParamKey(blk, "_MIX");
        String bypassKey = findSuffixedParamKey(blk, "_BYPASSMODE");
        String levelKey = findSuffixedParamKey(blk, "_LEVEL");

        DecodedParamValue mixVal = mixKey != null ? blk.params().get(mixKey) : null;
        DecodedParamValue bypVal = bypassKey != null ? blk.params().get(bypassKey) : null;
        DecodedParamValue lvlVal = levelKey != null ? blk.params().get(levelKey) : null;

        boolean badMix = mixVal != null && mixVal.activeOnSubtype() && mixVal.numericValue() < 99.5;
        boolean badBypass = bypVal != null && bypVal.activeOnSubtype()
                && "THRU".equalsIgnoreCase(bypVal.optionLabel().strip());

        if (!badMix && !badBypass) {
            return;
        }

        List<RawActionItem> fixes = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        if (badMix) {
            reasons.add(String.format(Locale.ROOT, "Mix is %.0f%% (should be 100%%)", mixVal.numericValue()));
            fixes.add(rawSetParam(blk.family(), blk.instance(), mixKey, 100.0,
                    "100% wet on parallel lane prevents +6 dB dry doubling & comb filtering"));
            if (lvlVal != null && lvlVal.activeOnSubtype() && lvlVal.numericValue() >= -1.0) {
                fixes.add(rawSetParam(blk.family(), blk.instance(), levelKey, -8.0,
                        "Trim parallel wet return level to sit cleanly in the mix"));
            }
        }
        if (badBypass) {
            String safeOpt = pickSafeWetBypassOption(catalog, blk.family(), bypassKey);
            reasons.add("Bypass Mode is THRU (should be " + safeOpt + ")");
            fixes.add(rawSetEnum(blk.family(), blk.instance(), bypassKey, safeOpt,
                    "Prevent dry signal leak when parallel block is bypassed"));
        }

        findings.add(new Fm9GainFinding(
                Severity.CRITICAL,
                "PARALLEL_DRY_DOUBLING",
                blk.effectId(),
                loc,
                "Parallel dry-signal doubling on " + blk.gridLabel() + " " + blk.instance(),
                String.join("; ", reasons) + ". Mixing dry signal in a parallel lane adds up to +6 dB "
                        + "and phase comb-filtering.",
                fixes
        ));
    }

    /**
     * Compiles one or more {@link Fm9GainFinding} auto-fix actions through {@link Fm9PlanValidator}
     * into a standard baseline-guarded {@link Fm9PlanProposal} for Human-in-Command review.
     */
    public static Fm9PlanProposal buildFixProposal(
            List<Fm9GainFinding> findings,
            FullRigSnapshot rig,
            Fm9UnifiedCatalog catalog
    ) {
        if (rig == null || !rig.connected()) {
            return new Fm9PlanProposal(false, "", "", false, null, List.of(), List.of(), "[]",
                    "FM9 is unplugged — connect your FM9 to stage gain-staging fixes.");
        }
        List<RawActionItem> items = new ArrayList<>();
        if (findings != null) {
            for (Fm9GainFinding f : findings) {
                if (f != null && f.hasAutoFix()) {
                    items.addAll(f.fixActions());
                }
            }
        }
        if (items.isEmpty()) {
            return new Fm9PlanProposal(false, "", "", false, rig.presetNumber(), List.of(), List.of(), "[]",
                    "No automatic gain-staging fixes available for the current rig.");
        }
        String summary = "Apply " + items.size() + " gain-staging fix(es) on "
                + rig.presetLabel() + " " + rig.presetName();
        String rawJson = serializeRawItems(items);
        ParsedPlanSpec spec = new ParsedPlanSpec(summary, List.of(), items, rawJson);
        ValidatedPlan validated = Fm9PlanValidator.validate(spec, rig, catalog);
        if (!validated.ok()) {
            return new Fm9PlanProposal(
                    false, summary, "", false, rig.presetNumber(),
                    validated.actions(), validated.inheritedBlocks(), rawJson,
                    String.join(" | ", validated.blockingErrors()));
        }
        Set<Integer> touched = new LinkedHashSet<>();
        for (Fm9Action a : validated.actions()) {
            catalog.block(a.block())
                    .ifPresent(b -> b.effectIdForInstance(Math.max(1, a.instance())).ifPresent(touched::add));
        }
        return new Fm9PlanProposal(
                true,
                summary,
                sha256Short(rawJson),
                false,
                rig.presetNumber(),
                validated.actions(),
                validated.inheritedBlocks(),
                rawJson,
                "",
                validated.targetGrid(),
                validated.gridDiff(),
                validated.estimatedCpuPct(),
                Fm9PlanBaseline.capture(rig, catalog, touched)
        );
    }

    private static String buildTileGainBadge(RigBlockSnapshot blk, boolean parallelWet) {
        if ("OUTPUT".equals(blk.family())) {
            DecodedParamValue lvl = blk.params().get("OUTPUT_LEVEL");
            return lvl != null ? formatShortDb(lvl.numericValue()) : "";
        }
        if ("INPUT".equals(blk.family())) {
            DecodedParamValue thr = blk.params().get("INPUT_THRESH");
            return thr != null ? String.format(Locale.ROOT, "G%.0f", thr.numericValue()) : "";
        }
        if ("AMP".equals(blk.family())) {
            DecodedParamValue lvl = blk.params().get("DISTORT_LEVEL");
            return lvl != null ? formatShortDb(lvl.numericValue()) : "";
        }
        if ("CAB".equals(blk.family())) {
            DecodedParamValue lvl = blk.params().get("CABINET_LEVEL");
            return lvl != null ? formatShortDb(lvl.numericValue()) : "";
        }
        if ("DRIVE".equals(blk.family())) {
            DecodedParamValue lvl = blk.params().get("FUZZ_LEVEL");
            return lvl != null ? String.format(Locale.ROOT, "L%.1f", lvl.numericValue()) : "";
        }
        if (parallelWet) {
            String mixKey = findSuffixedParamKey(blk, "_MIX");
            DecodedParamValue mix = mixKey != null ? blk.params().get(mixKey) : null;
            if (mix != null && mix.activeOnSubtype()) {
                return String.format(Locale.ROOT, "M%.0f%%", mix.numericValue());
            }
        }
        String lvlKey = findSuffixedParamKey(blk, "_LEVEL");
        DecodedParamValue lvl = lvlKey != null ? blk.params().get(lvlKey) : null;
        if (lvl != null && lvl.activeOnSubtype() && Math.abs(lvl.numericValue()) >= 0.5) {
            return formatShortDb(lvl.numericValue());
        }
        return "";
    }

    private static String formatShortDb(double db) {
        if (Math.abs(db) < 0.05) {
            return "0dB";
        }
        return String.format(Locale.ROOT, "%+.0fdB", db);
    }

    private static String formatBlockLocation(RigBlockSnapshot blk) {
        String name = blk.gridLabel() + " " + blk.instance();
        if (blk.gridRow() >= 0 && blk.gridCol() >= 0) {
            return name + " (R" + (blk.gridRow() + 1) + ":C" + (blk.gridCol() + 1) + ")";
        }
        return name;
    }

    private static String findSuffixedParamKey(RigBlockSnapshot blk, String suffix) {
        for (String key : blk.params().keySet()) {
            if (key.endsWith(suffix)) {
                return key;
            }
        }
        return null;
    }

    private static String pickSafeWetBypassOption(Fm9UnifiedCatalog catalog, String family, String paramName) {
        Optional<ParamSpec> ps = catalog.block(family).flatMap(b -> b.findParam(paramName));
        if (ps.isPresent()) {
            List<String> opts = ps.get().options();
            for (String preferred : List.of("MUTE FX IN", "MUTE OUT", "MUTE FX OUT", "MUTE")) {
                for (String opt : opts) {
                    if (preferred.equalsIgnoreCase(opt.strip())) {
                        return opt;
                    }
                }
            }
        }
        return "MUTE OUT";
    }

    private static RawActionItem rawSetParam(String block, int instance, String param, double value, String reason) {
        String raw = String.format(Locale.ROOT,
                "{\"kind\":\"set_param\",\"block\":\"%s\",\"instance\":%d,\"param\":\"%s\",\"value\":%.2f,\"reason\":\"%s\"}",
                block, instance, param, value, reason.replace("\"", "'"));
        return new RawActionItem(
                "set_param", block, instance, param, value, "", "", null, "", null, null, "", reason, raw);
    }

    private static RawActionItem rawSetEnum(String block, int instance, String param, String option, String reason) {
        String raw = String.format(Locale.ROOT,
                "{\"kind\":\"set_enum\",\"block\":\"%s\",\"instance\":%d,\"param\":\"%s\",\"option\":\"%s\",\"reason\":\"%s\"}",
                block, instance, param, option, reason.replace("\"", "'"));
        return new RawActionItem(
                "set_enum", block, instance, param, null, option, "", null, "", null, null, "", reason, raw);
    }

    private static String serializeRawItems(List<RawActionItem> items) {
        try {
            List<Object> parsed = new ArrayList<>(items.size());
            for (RawActionItem item : items) {
                parsed.add(MAPPER.readTree(item.rawJson()));
            }
            return MAPPER.writeValueAsString(parsed);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static String sha256Short(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(text == null ? 0 : text.hashCode());
        }
    }
}
