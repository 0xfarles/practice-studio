package com.studio.fm9.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Self-contained FW 13.00 Fractal FM9 block, parameter, taper, subtype-visibility,
 * cab-roster, and {@code blockdocs} prose catalog.
 *
 * <p>Loaded directly from the compiled first-party classpath resource
 * {@code /com/studio/fm9/catalog/fm9_fw13_unified_catalog.json} with zero runtime
 * dependency on Python, {@code FM9-Edit.app}, or external repositories.
 */
public final class Fm9UnifiedCatalog {

    public static final String CATALOG_RESOURCE =
            "/com/studio/fm9/catalog/fm9_fw13_unified_catalog.json";
    public static final String ROUTING_METADATA_RESOURCE =
            "/com/studio/fm9/catalog/fm9_block_routing_metadata.json";
    public static final String COHESION_RULES_RESOURCE =
            "/com/studio/fm9/catalog/fm9_rig_cohesion_rules.md";

    public enum BlockCategory {
        IO,
        DYNAMICS,
        FILTER_EQ,
        DRIVE_AMP,
        CAB,
        MODULATION,
        TIME_AMBIENT,
        UTILITY
    }

    public enum IoBehavior {
        MONO_SUM,
        STEREO_PRESERVING
    }

    public record BlockRoutingProfile(
            String family,
            BlockCategory category,
            IoBehavior ioBehavior,
            boolean parallelWetCapable,
            String mixParam,
            String levelParam,
            String bypassModeParam,
            String preferredParallelBypassMode,
            String killDryParam,
            double fm9CpuWeightPct
    ) {
        public BlockRoutingProfile {
            family = family == null ? "" : family;
            category = category == null ? BlockCategory.UTILITY : category;
            ioBehavior = ioBehavior == null ? IoBehavior.STEREO_PRESERVING : ioBehavior;
            mixParam = mixParam == null ? "" : mixParam;
            levelParam = levelParam == null ? "" : levelParam;
            bypassModeParam = bypassModeParam == null ? "" : bypassModeParam;
            preferredParallelBypassMode = preferredParallelBypassMode == null ? "" : preferredParallelBypassMode;
            killDryParam = killDryParam == null ? "" : killDryParam;
        }
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static volatile Fm9UnifiedCatalog defaultInstance;

    public record ProtipSpec(
            String title,
            String settings,
            String why
    ) {
        public ProtipSpec {
            title = title == null ? "" : title.strip();
            settings = settings == null ? "" : settings.strip();
            why = why == null ? "" : why.strip();
        }
    }

    public record ParamDoc(
            String summary,
            String functional,
            String interdependencies,
            String overview,
            Map<String, String> enumValues,
            boolean universalFallback
    ) {
        public ParamDoc {
            summary = summary == null ? "" : summary;
            functional = functional == null ? "" : functional;
            interdependencies = interdependencies == null ? "" : interdependencies;
            overview = overview == null ? "" : overview;
            enumValues = enumValues == null ? Map.of() : Map.copyOf(enumValues);
        }

        public ParamDoc(
                String summary,
                String functional,
                String interdependencies,
                String overview,
                Map<String, String> enumValues
        ) {
            this(summary, functional, interdependencies, overview, enumValues, false);
        }

        public boolean hasProse() {
            return !summary.isBlank() || !functional.isBlank() || !interdependencies.isBlank();
        }

        public boolean isBlockSpecific() {
            return hasProse() && !universalFallback;
        }

        /** Case- and whitespace-insensitive lookup for an enum option's functional/technical note. */
        public String enumDocFor(String optionName) {
            if (optionName == null || optionName.isBlank() || enumValues.isEmpty()) {
                return "";
            }
            String trimmed = optionName.strip();
            String direct = enumValues.get(trimmed);
            if (direct != null) {
                return direct;
            }
            String wantNorm = normalizeOptionToken(trimmed);
            for (Map.Entry<String, String> e : enumValues.entrySet()) {
                if (e.getKey().strip().equalsIgnoreCase(trimmed)
                        || normalizeOptionToken(e.getKey()).equals(wantNorm)) {
                    return e.getValue();
                }
            }
            return "";
        }
    }

    public record ParamSpec(
            int pid,
            String name,
            String displayLabel,
            String type,
            String taper,
            double rawMin,
            double rawMax,
            double scale,
            double rawStep,
            double min,
            double max,
            double step,
            String unit,
            int kind,
            boolean hidden,
            boolean universal,
            List<String> options,
            ParamDoc doc,
            List<String> protips
    ) {
        public ParamSpec {
            name = Objects.requireNonNull(name, "name");
            displayLabel = displayLabel == null || displayLabel.isBlank() ? name : displayLabel;
            type = type == null ? "cont" : type;
            taper = taper == null ? "linear" : taper;
            unit = unit == null ? "" : unit;
            options = options == null ? List.of() : List.copyOf(options);
            doc = doc == null ? new ParamDoc("", "", "", "", Map.of()) : doc;
            protips = protips == null ? List.of() : List.copyOf(protips);
        }

        public boolean isContinuous() {
            return "cont".equals(type);
        }

        public boolean isEnum() {
            return "enum".equals(type);
        }

        public boolean isNumericEnum() {
            return "numeric_enum".equals(type);
        }

        public boolean isLogTaper() {
            return "log".equalsIgnoreCase(taper) && rawMin > 0.0 && rawMax > 0.0;
        }

        /** Resolves a wire-order enum option ordinal (0-based) case- and whitespace-insensitively. */
        public int resolveOptionOrdinal(String requestedOption) {
            if (requestedOption == null || options.isEmpty()) {
                return -1;
            }
            String trimmed = requestedOption.strip();
            // 1. Exact case-insensitive match (ignoring trailing spaces like "NONE ")
            for (int i = 0; i < options.size(); i++) {
                if (options.get(i).strip().equalsIgnoreCase(trimmed)) {
                    return i;
                }
            }
            // 2. Normalized alphanumeric/fraction token match (e.g. "1/8 Dot" -> "1/8 DOT", "Off" -> "OFF")
            String wantNorm = normalizeOptionToken(trimmed);
            if (!wantNorm.isEmpty()) {
                for (int i = 0; i < options.size(); i++) {
                    if (normalizeOptionToken(options.get(i)).equals(wantNorm)) {
                        return i;
                    }
                }
            }
            return -1;
        }

        public String optionAt(int ordinal) {
            if (ordinal < 0 || ordinal >= options.size()) {
                return "";
            }
            return options.get(ordinal).strip();
        }
    }

    public record SubtypeSpec(
            int ordinal,
            String name,
            String topology,
            String visibility,
            String summary,
            String circuitNotes,
            List<Integer> activePids,
            List<Integer> inactivePids,
            Map<Integer, String> labelOverrides,
            Map<String, String> repairHints
    ) {
        public SubtypeSpec {
            name = Objects.requireNonNull(name, "name");
            topology = topology == null ? "" : topology;
            visibility = visibility == null ? "full_block" : visibility;
            summary = summary == null ? "" : summary;
            circuitNotes = circuitNotes == null ? "" : circuitNotes;
            activePids = activePids == null ? List.of() : List.copyOf(activePids);
            inactivePids = inactivePids == null ? List.of() : List.copyOf(inactivePids);
            labelOverrides = labelOverrides == null ? Map.of() : Map.copyOf(labelOverrides);
            repairHints = repairHints == null ? Map.of() : Map.copyOf(repairHints);
        }

        public boolean isPidActive(int pid) {
            if (inactivePids.contains(pid)) {
                return false;
            }
            return activePids.isEmpty() || activePids.contains(pid);
        }

        public String effectiveLabel(ParamSpec param) {
            if (param == null) {
                return "";
            }
            return labelOverrides.getOrDefault(param.pid(), param.displayLabel());
        }

        public String repairHintFor(String paramSymbol) {
            if (paramSymbol == null) {
                return "";
            }
            return repairHints.getOrDefault(paramSymbol.toUpperCase(Locale.ROOT), "");
        }
    }

    public record TypeResolution(
            int typePid,
            int ordinal,
            String wireOptionName,
            SubtypeSpec subtypeSpec
    ) {
    }

    public record CabEntry(
            int bank,
            String bankLabel,
            int ordinal,
            String name
    ) {
    }

    public static final class BlockSpec {
        private final String family;
        private final String machoPrefix;
        private final String inventoryName;
        private final String gridLabel;
        private final int sectionId;
        private final int maxInstances;
        private final List<Integer> effectIds;
        private final List<String> aliases;
        private final String summary;
        private final String overview;
        private final List<ProtipSpec> protips;
        private final Integer primaryTypePid;
        private final Integer secondaryTypePid;
        private final Map<String, String> subtypeAliases;
        private final List<SubtypeSpec> subtypes;
        private final List<ParamSpec> params;

        private final Map<Integer, ParamSpec> paramsByPid;
        private final Map<String, ParamSpec> paramsByKey;
        private final Map<Integer, SubtypeSpec> subtypesByOrdinal;
        private final Map<String, SubtypeSpec> subtypesByNormName;

        BlockSpec(
                String family,
                String machoPrefix,
                String inventoryName,
                String gridLabel,
                int sectionId,
                int maxInstances,
                List<Integer> effectIds,
                List<String> aliases,
                String summary,
                String overview,
                List<ProtipSpec> protips,
                Integer primaryTypePid,
                Integer secondaryTypePid,
                Map<String, String> subtypeAliases,
                List<SubtypeSpec> subtypes,
                List<ParamSpec> params
        ) {
            this.family = Objects.requireNonNull(family, "family");
            this.machoPrefix = Objects.requireNonNull(machoPrefix, "machoPrefix");
            this.inventoryName = inventoryName == null ? family : inventoryName;
            this.gridLabel = gridLabel == null ? family : gridLabel;
            this.sectionId = sectionId;
            this.maxInstances = maxInstances;
            this.effectIds = List.copyOf(effectIds);
            this.aliases = List.copyOf(aliases);
            this.summary = summary == null ? "" : summary;
            this.overview = overview == null ? "" : overview;
            this.protips = protips == null ? List.of() : List.copyOf(protips);
            this.primaryTypePid = primaryTypePid;
            this.secondaryTypePid = secondaryTypePid;
            this.subtypeAliases = Map.copyOf(subtypeAliases);
            this.subtypes = List.copyOf(subtypes);
            this.params = List.copyOf(params);

            Map<Integer, ParamSpec> byPid = new LinkedHashMap<>();
            Map<String, ParamSpec> byKey = new LinkedHashMap<>();
            for (ParamSpec p : this.params) {
                byPid.put(p.pid(), p);
                byKey.put(p.name().toUpperCase(Locale.ROOT), p);
                String stripped = p.name().contains("_")
                        ? p.name().substring(p.name().indexOf('_') + 1)
                        : p.name();
                byKey.putIfAbsent(stripped.toUpperCase(Locale.ROOT), p);
                byKey.putIfAbsent(normalizeKey(p.displayLabel()), p);
                byKey.putIfAbsent(normalizeKey(stripped), p);
            }
            this.paramsByPid = Collections.unmodifiableMap(byPid);
            this.paramsByKey = Collections.unmodifiableMap(byKey);

            Map<Integer, SubtypeSpec> subOrd = new LinkedHashMap<>();
            Map<String, SubtypeSpec> subName = new LinkedHashMap<>();
            for (SubtypeSpec s : this.subtypes) {
                subOrd.put(s.ordinal(), s);
                subName.put(normalizeKey(s.name()), s);
            }
            for (Map.Entry<String, String> e : this.subtypeAliases.entrySet()) {
                SubtypeSpec target = subName.get(normalizeKey(e.getValue()));
                if (target != null) {
                    subName.putIfAbsent(normalizeKey(e.getKey()), target);
                }
            }
            this.subtypesByOrdinal = Collections.unmodifiableMap(subOrd);
            this.subtypesByNormName = Collections.unmodifiableMap(subName);
        }

        public String family() {
            return family;
        }

        public String machoPrefix() {
            return machoPrefix;
        }

        public String inventoryName() {
            return inventoryName;
        }

        public String gridLabel() {
            return gridLabel;
        }

        public int sectionId() {
            return sectionId;
        }

        public int maxInstances() {
            return maxInstances;
        }

        public List<Integer> effectIds() {
            return effectIds;
        }

        public List<String> aliases() {
            return aliases;
        }

        public String summary() {
            return summary;
        }

        public String overview() {
            return overview;
        }

        public List<ProtipSpec> protips() {
            return protips;
        }

        public Integer primaryTypePid() {
            return primaryTypePid;
        }

        public Integer secondaryTypePid() {
            return secondaryTypePid;
        }

        public List<SubtypeSpec> subtypes() {
            return subtypes;
        }

        public List<ParamSpec> params() {
            return params;
        }

        public OptionalInt effectIdForInstance(int instance1Based) {
            if (instance1Based < 1 || instance1Based > effectIds.size()) {
                return OptionalInt.empty();
            }
            return OptionalInt.of(effectIds.get(instance1Based - 1));
        }

        public int instanceForEffectId(int effectId) {
            int idx = effectIds.indexOf(effectId);
            return idx >= 0 ? idx + 1 : 1;
        }

        public Optional<ParamSpec> paramByPid(int pid) {
            return Optional.ofNullable(paramsByPid.get(pid));
        }

        public Optional<ParamSpec> findParam(String nameOrLabelOrPid) {
            if (nameOrLabelOrPid == null || nameOrLabelOrPid.isBlank()) {
                return Optional.empty();
            }
            String s = nameOrLabelOrPid.strip();
            if (s.chars().allMatch(Character::isDigit)) {
                try {
                    return paramByPid(Integer.parseInt(s));
                } catch (NumberFormatException ignored) {
                }
            }
            ParamSpec direct = paramsByKey.get(s.toUpperCase(Locale.ROOT));
            if (direct != null) {
                return Optional.of(direct);
            }
            return Optional.ofNullable(paramsByKey.get(normalizeKey(s)));
        }

        public Optional<SubtypeSpec> subtypeByOrdinal(int ordinal) {
            return Optional.ofNullable(subtypesByOrdinal.get(ordinal));
        }

        public Optional<SubtypeSpec> findSubtype(String subtypeName) {
            if (subtypeName == null || subtypeName.isBlank()) {
                return Optional.empty();
            }
            String key = normalizeKey(subtypeName);
            SubtypeSpec exact = subtypesByNormName.get(key);
            if (exact != null) {
                return Optional.of(exact);
            }
            // Unique prefix/contains match for natural-language convenience (e.g. "Studio FF", "Pedal", "USA IIC+")
            List<SubtypeSpec> matches = new ArrayList<>();
            for (SubtypeSpec s : subtypes) {
                String sk = normalizeKey(s.name());
                if (sk.contains(key) || key.contains(sk)) {
                    matches.add(s);
                }
            }
            if (matches.size() == 1) {
                return Optional.of(matches.get(0));
            }
            return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
        }

        public List<ParamSpec> activeParamsFor(String subtypeName) {
            if (subtypeName == null || subtypeName.isBlank() || subtypes.isEmpty()) {
                return params.stream().filter(p -> !p.hidden()).toList();
            }
            Optional<SubtypeSpec> subOpt = findSubtype(subtypeName);
            if (subOpt.isEmpty()) {
                return params.stream().filter(p -> !p.hidden()).toList();
            }
            SubtypeSpec sub = subOpt.get();
            Set<Integer> activeSet = new LinkedHashSet<>(sub.activePids());
            Set<Integer> inactiveSet = Set.copyOf(sub.inactivePids());
            List<ParamSpec> out = new ArrayList<>();
            for (ParamSpec p : params) {
                if (inactiveSet.contains(p.pid())) {
                    continue;
                }
                if (activeSet.isEmpty() ? !p.hidden() : activeSet.contains(p.pid())) {
                    out.add(p);
                }
            }
            return List.copyOf(out);
        }
    }

    private final String firmwareVersion;
    private final int playableBlockCount;
    private final int namedActivePidCount;
    private final int shuntEffectId;
    private final int globalEffectId;
    private final List<Integer> modifierEffectIds;
    private final List<BlockSpec> blocks;
    private final Map<String, BlockSpec> blocksByAlias;
    private final Map<Integer, BlockSpec> blocksByEffectId;
    private final Map<Integer, List<String>> factoryCabsByBank;
    private final String rigCohesionRules;
    private final Map<String, BlockRoutingProfile> routingProfilesByFamily;
    private final double cpuBaseOverheadPct;
    private final double cpuWarningPct;
    private final double cpuCeilingPct;

    private Fm9UnifiedCatalog(
            String firmwareVersion,
            int playableBlockCount,
            int namedActivePidCount,
            int shuntEffectId,
            int globalEffectId,
            List<Integer> modifierEffectIds,
            List<BlockSpec> blocks,
            Map<Integer, List<String>> factoryCabsByBank,
            String rigCohesionRules,
            Map<String, BlockRoutingProfile> routingProfilesByFamily,
            double cpuBaseOverheadPct,
            double cpuWarningPct,
            double cpuCeilingPct
    ) {
        this.firmwareVersion = firmwareVersion;
        this.playableBlockCount = playableBlockCount;
        this.namedActivePidCount = namedActivePidCount;
        this.shuntEffectId = shuntEffectId;
        this.globalEffectId = globalEffectId;
        this.modifierEffectIds = List.copyOf(modifierEffectIds);
        this.blocks = List.copyOf(blocks);
        this.factoryCabsByBank = Map.copyOf(factoryCabsByBank);
        this.rigCohesionRules = rigCohesionRules == null ? "" : rigCohesionRules;
        this.routingProfilesByFamily = Map.copyOf(routingProfilesByFamily);
        this.cpuBaseOverheadPct = cpuBaseOverheadPct;
        this.cpuWarningPct = cpuWarningPct;
        this.cpuCeilingPct = cpuCeilingPct;

        Map<String, BlockSpec> aliasMap = new HashMap<>();
        Map<Integer, BlockSpec> eidMap = new HashMap<>();
        for (BlockSpec b : this.blocks) {
            aliasMap.put(normalizeKey(b.family()), b);
            aliasMap.put(normalizeKey(b.machoPrefix()), b);
            aliasMap.put(normalizeKey(b.inventoryName()), b);
            aliasMap.put(normalizeKey(b.gridLabel()), b);
            for (String al : b.aliases()) {
                aliasMap.put(normalizeKey(al), b);
            }
            for (int eid : b.effectIds()) {
                eidMap.put(eid, b);
            }
        }
        this.blocksByAlias = Collections.unmodifiableMap(aliasMap);
        this.blocksByEffectId = Collections.unmodifiableMap(eidMap);
    }

    /** Returns the shared singleton catalog instance. */
    public static Fm9UnifiedCatalog loadDefault() {
        Fm9UnifiedCatalog inst = defaultInstance;
        if (inst == null) {
            synchronized (Fm9UnifiedCatalog.class) {
                inst = defaultInstance;
                if (inst == null) {
                    inst = loadFresh();
                    defaultInstance = inst;
                }
            }
        }
        return inst;
    }

    /** Parses a fresh instance from classpath resources (used by cold-load timing tests). */
    public static Fm9UnifiedCatalog loadFresh() {
        JsonNode root;
        try (InputStream in = Fm9UnifiedCatalog.class.getResourceAsStream(CATALOG_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource: " + CATALOG_RESOURCE);
            }
            root = MAPPER.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading " + CATALOG_RESOURCE, e);
        }

        String rulesText = "";
        try (InputStream rin = Fm9UnifiedCatalog.class.getResourceAsStream(COHESION_RULES_RESOURCE)) {
            if (rin != null) {
                rulesText = new String(rin.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException ignored) {
        }

        String fw = root.path("firmwareVersion").asText("13.00");
        int blkCount = root.path("playableBlockCount").asInt();
        int pidCount = root.path("namedActivePidCount").asInt();
        int shuntId = root.path("shuntEffectId").asInt(1024);
        int globalId = root.path("globalEffectId").asInt(1);

        List<Integer> modIds = new ArrayList<>();
        for (JsonNode mn : root.path("modifierEffectIds")) {
            modIds.add(mn.asInt());
        }

        List<BlockSpec> parsedBlocks = new ArrayList<>();
        for (JsonNode bn : root.path("blocks")) {
            List<Integer> eids = intList(bn.path("effectIds"));
            List<String> aliases = strList(bn.path("aliases"));
            Integer primPid = bn.hasNonNull("primaryTypePid") ? bn.get("primaryTypePid").asInt() : null;
            Integer secPid = bn.hasNonNull("secondaryTypePid") ? bn.get("secondaryTypePid").asInt() : null;

            Map<String, String> subAliases = new LinkedHashMap<>();
            JsonNode saNode = bn.path("subtypeAliases");
            if (saNode.isObject()) {
                saNode.fields().forEachRemaining(e -> subAliases.put(e.getKey(), e.getValue().asText()));
            }

            List<SubtypeSpec> subs = new ArrayList<>();
            for (JsonNode sn : bn.path("subtypes")) {
                Map<Integer, String> lblOverrides = new LinkedHashMap<>();
                JsonNode loNode = sn.path("labelOverrides");
                if (loNode.isObject()) {
                    loNode.fields().forEachRemaining(
                            e -> lblOverrides.put(Integer.parseInt(e.getKey()), e.getValue().asText()));
                }
                Map<String, String> repHints = new LinkedHashMap<>();
                JsonNode rhNode = sn.path("repairHints");
                if (rhNode.isObject()) {
                    rhNode.fields().forEachRemaining(
                            e -> repHints.put(e.getKey().toUpperCase(Locale.ROOT), e.getValue().asText()));
                }
                subs.add(new SubtypeSpec(
                        sn.path("ordinal").asInt(),
                        sn.path("name").asText(),
                        sn.path("topology").asText(""),
                        sn.path("visibility").asText("full_block"),
                        sn.path("summary").asText(""),
                        sn.path("circuitNotes").asText(""),
                        intList(sn.path("activePids")),
                        intList(sn.path("inactivePids")),
                        lblOverrides,
                        repHints
                ));
            }

            List<ParamSpec> params = new ArrayList<>();
            for (JsonNode pn : bn.path("params")) {
                ParamDoc doc = null;
                JsonNode dn = pn.get("doc");
                if (dn != null && dn.isObject()) {
                    Map<String, String> ev = new LinkedHashMap<>();
                    JsonNode evn = dn.get("enumValues");
                    if (evn != null && evn.isObject()) {
                        evn.fields().forEachRemaining(e -> ev.put(e.getKey(), e.getValue().asText()));
                    }
                    doc = new ParamDoc(
                            dn.path("summary").asText(""),
                            dn.path("functional").asText(""),
                            dn.path("interdependencies").asText(""),
                            dn.path("overview").asText(""),
                            ev,
                            dn.path("universalFallback").asBoolean(false)
                    );
                }
                params.add(new ParamSpec(
                        pn.path("pid").asInt(),
                        pn.path("name").asText(),
                        pn.path("displayLabel").asText(""),
                        pn.path("type").asText("cont"),
                        pn.path("taper").asText("linear"),
                        pn.path("rawMin").asDouble(0.0),
                        pn.path("rawMax").asDouble(1.0),
                        pn.path("scale").asDouble(1.0),
                        pn.path("rawStep").asDouble(0.0),
                        pn.path("min").asDouble(0.0),
                        pn.path("max").asDouble(1.0),
                        pn.path("step").asDouble(0.0),
                        pn.path("unit").asText(""),
                        pn.path("kind").asInt(0),
                        pn.path("hidden").asBoolean(false),
                        pn.path("universal").asBoolean(false),
                        strList(pn.path("options")),
                        doc,
                        strList(pn.path("protips"))
                ));
            }

            List<ProtipSpec> blockProtips = new ArrayList<>();
            for (JsonNode ptn : bn.path("protips")) {
                if (ptn.isObject()) {
                    String ptTitle = ptn.path("title").asText("");
                    String ptSettings = ptn.path("settings").asText("");
                    String ptWhy = ptn.path("why").asText("");
                    if (!ptTitle.isBlank()) {
                        blockProtips.add(new ProtipSpec(ptTitle, ptSettings, ptWhy));
                    }
                }
            }

            parsedBlocks.add(new BlockSpec(
                    bn.path("family").asText(),
                    bn.path("machoPrefix").asText(),
                    bn.path("inventoryName").asText(""),
                    bn.path("gridLabel").asText(""),
                    bn.path("sectionId").asInt(),
                    bn.path("maxInstances").asInt(1),
                    eids,
                    aliases,
                    bn.path("summary").asText(""),
                    bn.path("overview").asText(""),
                    blockProtips,
                    primPid,
                    secPid,
                    subAliases,
                    subs,
                    params
            ));
        }

        Map<Integer, List<String>> cabBanks = new LinkedHashMap<>();
        JsonNode fcNode = root.path("factoryCabs");
        if (fcNode.isObject()) {
            fcNode.fields().forEachRemaining(
                    e -> cabBanks.put(Integer.parseInt(e.getKey()), List.copyOf(strList(e.getValue()))));
        }

        Map<String, BlockRoutingProfile> routingMap = new LinkedHashMap<>();
        double cpuBase = 14.0;
        double cpuWarn = 72.0;
        double cpuCeil = 80.0;
        try (InputStream rmin = Fm9UnifiedCatalog.class.getResourceAsStream(ROUTING_METADATA_RESOURCE)) {
            if (rmin != null) {
                JsonNode rm = MAPPER.readTree(rmin);
                cpuBase = rm.path("baseOverheadPct").asDouble(14.0);
                cpuWarn = rm.path("warningCpuPct").asDouble(72.0);
                cpuCeil = rm.path("ceilingCpuPct").asDouble(80.0);
                JsonNode blksNode = rm.path("blocks");
                if (blksNode.isObject()) {
                    blksNode.fields().forEachRemaining(e -> {
                        String fam = e.getKey().toUpperCase(Locale.ROOT);
                        JsonNode v = e.getValue();
                        BlockCategory cat = parseCategory(v.path("category").asText("UTILITY"));
                        IoBehavior io = "MONO_SUM".equalsIgnoreCase(v.path("io").asText(""))
                                ? IoBehavior.MONO_SUM
                                : IoBehavior.STEREO_PRESERVING;
                        routingMap.put(fam, new BlockRoutingProfile(
                                fam,
                                cat,
                                io,
                                v.path("parallelWet").asBoolean(false),
                                v.path("mix").asText(""),
                                v.path("level").asText(""),
                                v.path("bypassMode").asText(""),
                                v.path("parallelBypass").asText(""),
                                v.path("killDry").asText(""),
                                v.path("cpu").asDouble(2.0)
                        ));
                    });
                }
            }
        } catch (IOException ignored) {
        }

        return new Fm9UnifiedCatalog(
                fw, blkCount, pidCount, shuntId, globalId, modIds, parsedBlocks, cabBanks, rulesText,
                routingMap, cpuBase, cpuWarn, cpuCeil);
    }

    private static BlockCategory parseCategory(String s) {
        try {
            return BlockCategory.valueOf(s.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BlockCategory.UTILITY;
        }
    }

    public String firmwareVersion() {
        return firmwareVersion;
    }

    public int playableBlockCount() {
        return playableBlockCount;
    }

    public int namedActivePidCount() {
        return namedActivePidCount;
    }

    public int shuntEffectId() {
        return shuntEffectId;
    }

    public int globalEffectId() {
        return globalEffectId;
    }

    public List<Integer> modifierEffectIds() {
        return modifierEffectIds;
    }

    public String rigCohesionRules() {
        return rigCohesionRules;
    }

    public List<BlockSpec> blocks() {
        return blocks;
    }

    public Optional<BlockSpec> block(String nameOrAlias) {
        if (nameOrAlias == null || nameOrAlias.isBlank()) {
            return Optional.empty();
        }
        String key = normalizeKey(nameOrAlias);
        BlockSpec direct = blocksByAlias.get(key);
        if (direct != null) {
            return Optional.of(direct);
        }
        // Strip trailing instance digit (e.g. "Delay 2" -> "delay", "AMP1" -> "amp")
        String stripped = key.replaceFirst("[1-4]$", "");
        if (!stripped.isEmpty()) {
            return Optional.ofNullable(blocksByAlias.get(stripped));
        }
        return Optional.empty();
    }

    public Optional<BlockSpec> blockByEffectId(int effectId) {
        return Optional.ofNullable(blocksByEffectId.get(effectId));
    }

    public Optional<BlockRoutingProfile> routingProfile(String blockOrAlias) {
        return block(blockOrAlias).map(b -> routingProfilesByFamily.get(b.family()));
    }

    public Optional<BlockRoutingProfile> routingProfileByEffectId(int effectId) {
        return blockByEffectId(effectId).map(b -> routingProfilesByFamily.get(b.family()));
    }

    /** Safe pre-install ceiling leaving dynamic headroom below FM9's ~82% CPU LIMIT trip point (with USB Audio). */
    public static final double SAFE_ADD_CPU_CEILING_PCT = 78.0;
    /** Uncertainty surcharge added to static catalog estimates when live 0x01 0x37 CPU readout is unavailable. */
    public static final double UNKNOWN_HW_CPU_MARGIN_PCT = 6.0;

    public double cpuWarningPct() {
        return cpuWarningPct;
    }

    public double cpuCeilingPct() {
        return cpuCeilingPct;
    }

    /**
     * Subtype-aware real FM9 FW 13.00 hardware DSP cost estimate for adding a new block.
     * Calibrated empirically against live FM9 Core 2 measurements ({@code Quad Diatonic Delay} +
     * {@code Formant ON} consumes ~18–20% real CPU on FM9; {@code Dual Diatonic} ~15–16%).
     */
    public double estimateAddedBlockCpuPct(String family, String subtype) {
        String fam = family == null ? "" : family.strip().toUpperCase(Locale.ROOT);
        String sub = subtype == null ? "" : subtype.strip().toLowerCase(Locale.ROOT);
        double base = routingProfile(fam)
                .map(BlockRoutingProfile::fm9CpuWeightPct)
                .orElse(3.0);
        if ("PITCH".equals(fam)) {
            if (sub.contains("quad") || sub.contains("arpeggiator") || sub.contains("crystals")) {
                return Math.max(base, 18.5);
            }
            if (sub.contains("dual") || sub.contains("diatonic") || sub.contains("custom")) {
                return Math.max(base, 15.5);
            }
            return Math.max(base, 14.0);
        }
        return base;
    }

    /** Subtype-specific CPU surcharge above the family's base catalog weight (0.0 if unweighted). */
    public double estimateSubtypeCpuSurchargePct(String family, String subtype) {
        String fam = family == null ? "" : family.strip().toUpperCase(Locale.ROOT);
        double base = routingProfile(fam)
                .map(BlockRoutingProfile::fm9CpuWeightPct)
                .orElse(3.0);
        return Math.max(0.0, estimateAddedBlockCpuPct(fam, subtype) - base);
    }

    /** Estimates approximate FM9 3-core DSP CPU load (%) for the given on-grid {@code effectId}s. */
    public double estimateDspLoadPct(Collection<Integer> effectIds, Map<Integer, String> reverbQualities) {
        if (effectIds == null || effectIds.isEmpty()) {
            return cpuBaseOverheadPct;
        }
        double total = cpuBaseOverheadPct;
        for (int eid : effectIds) {
            Optional<BlockSpec> bOpt = blockByEffectId(eid);
            if (bOpt.isEmpty()) {
                continue;
            }
            BlockSpec b = bOpt.get();
            BlockRoutingProfile rp = routingProfilesByFamily.get(b.family());
            double weight = rp != null ? rp.fm9CpuWeightPct() : 2.0;
            if ("REVERB".equals(b.family()) && reverbQualities != null) {
                String q = reverbQualities.getOrDefault(eid, "").toUpperCase(Locale.ROOT);
                if (q.contains("ULTRA")) {
                    weight += 3.0;
                } else if (q.contains("ECON")) {
                    weight = Math.max(2.0, weight - 1.5);
                }
            }
            total += weight;
        }
        return Math.round(total * 10.0) / 10.0;
    }

    public OptionalInt resolveEffectId(String blockOrAlias, int instance1Based) {
        Optional<BlockSpec> b = block(blockOrAlias);
        if (b.isEmpty()) {
            return OptionalInt.empty();
        }
        int inst = instance1Based > 0 ? instance1Based : extractTrailingInstance(blockOrAlias);
        return b.get().effectIdForInstance(inst);
    }

    public List<SubtypeSpec> subtypesFor(String blockOrAlias) {
        return block(blockOrAlias).map(BlockSpec::subtypes).orElse(List.of());
    }

    public List<ParamSpec> activeParams(String blockOrAlias, String subtypeName) {
        return block(blockOrAlias)
                .map(b -> b.activeParamsFor(subtypeName))
                .orElse(List.of());
    }

    public Optional<ParamSpec> paramSpec(String blockOrAlias, String paramNameOrLabelOrPid) {
        return block(blockOrAlias).flatMap(b -> b.findParam(paramNameOrLabelOrPid));
    }

    public Optional<ParamSpec> paramByPid(String blockOrAlias, int pid) {
        return block(blockOrAlias).flatMap(b -> b.paramByPid(pid));
    }

    /**
     * Resolves a {@code set_type} request across both primary (e.g. {@code MULTITAP_PRESETS},
     * {@code DISTORT_TYPE}, {@code DELAY_MODEL}) and secondary (e.g. {@code MULTITAP_BASETYPE}
     * {@code "Diffusor"}, {@code DELAY_TYPE}) type-selector {@code pid}s.
     */
    public Optional<TypeResolution> resolveType(String blockOrAlias, String requestedTypeName) {
        if (requestedTypeName == null || requestedTypeName.isBlank()) {
            return Optional.empty();
        }
        Optional<BlockSpec> bOpt = block(blockOrAlias);
        if (bOpt.isEmpty()) {
            return Optional.empty();
        }
        BlockSpec b = bOpt.get();
        String aliasResolved = b.subtypeAliases.entrySet().stream()
                .filter(e -> normalizeKey(e.getKey()).equals(normalizeKey(requestedTypeName)))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(requestedTypeName);

        // 1. Secondary base-algorithm exact match FIRST when requested string is a specific base type
        //    not present verbatim in primary presets (e.g., MULTITAP "Diffusor" -> pid 0 ordinal 3).
        if (b.primaryTypePid() != null) {
            Optional<ParamSpec> pOpt = b.paramByPid(b.primaryTypePid());
            if (pOpt.isPresent()) {
                int ord = pOpt.get().resolveOptionOrdinal(requestedTypeName);
                if (ord < 0 && !aliasResolved.equals(requestedTypeName)) {
                    // Check if secondaryTypePid has an exact verbatim hit before using alias fallback
                    if (b.secondaryTypePid() != null) {
                        Optional<ParamSpec> sOpt = b.paramByPid(b.secondaryTypePid());
                        if (sOpt.isPresent()) {
                            int sOrd = sOpt.get().resolveOptionOrdinal(requestedTypeName);
                            if (sOrd >= 0) {
                                SubtypeSpec sub = b.findSubtype(aliasResolved).orElse(null);
                                return Optional.of(new TypeResolution(
                                        sOpt.get().pid(), sOrd, sOpt.get().optionAt(sOrd), sub));
                            }
                        }
                    }
                    ord = pOpt.get().resolveOptionOrdinal(aliasResolved);
                }
                if (ord >= 0) {
                    String wireName = pOpt.get().optionAt(ord);
                    SubtypeSpec sub = b.subtypeByOrdinal(ord).orElseGet(() -> b.findSubtype(wireName).orElse(null));
                    return Optional.of(new TypeResolution(pOpt.get().pid(), ord, wireName, sub));
                }
            }
        }
        if (b.secondaryTypePid() != null) {
            Optional<ParamSpec> sOpt = b.paramByPid(b.secondaryTypePid());
            if (sOpt.isPresent()) {
                int sOrd = sOpt.get().resolveOptionOrdinal(requestedTypeName);
                if (sOrd >= 0) {
                    String wireName = sOpt.get().optionAt(sOrd);
                    SubtypeSpec sub = b.findSubtype(aliasResolved).orElse(null);
                    return Optional.of(new TypeResolution(sOpt.get().pid(), sOrd, wireName, sub));
                }
            }
        }
        // 3. Fuzzy subtype lookup -> primaryTypePid ordinal
        if (b.primaryTypePid() != null) {
            Optional<SubtypeSpec> fuzzy = b.findSubtype(aliasResolved);
            Optional<ParamSpec> pOpt = b.paramByPid(b.primaryTypePid());
            if (fuzzy.isPresent() && pOpt.isPresent()) {
                SubtypeSpec sub = fuzzy.get();
                return Optional.of(new TypeResolution(
                        pOpt.get().pid(), sub.ordinal(), pOpt.get().optionAt(sub.ordinal()), sub));
            }
        }
        return Optional.empty();
    }

    public String cabName(int bank, int ordinal) {
        List<String> list = factoryCabsByBank.get(bank);
        if (list == null || ordinal < 0 || ordinal >= list.size()) {
            return "";
        }
        return list.get(ordinal);
    }

    public List<CabEntry> searchCabs(String query, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");
        List<CabEntry> hits = new ArrayList<>();
        for (Map.Entry<Integer, List<String>> e : factoryCabsByBank.entrySet()) {
            int bank = e.getKey();
            String bankLabel = switch (bank) {
                case 0 -> "Factory 1";
                case 1 -> "Factory 2";
                case 3 -> "Legacy";
                default -> "Bank " + bank;
            };
            List<String> names = e.getValue();
            for (int i = 0; i < names.size(); i++) {
                String nm = names.get(i);
                if (nm.isBlank() || "<EMPTY>".equalsIgnoreCase(nm)) {
                    continue;
                }
                String low = nm.toLowerCase(Locale.ROOT);
                boolean ok = true;
                for (String t : tokens) {
                    if (!low.contains(t)) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    hits.add(new CabEntry(bank, bankLabel, i, nm));
                    if (hits.size() >= limit) {
                        return List.copyOf(hits);
                    }
                }
            }
        }
        return List.copyOf(hits);
    }

    public static int extractTrailingInstance(String blockToken) {
        if (blockToken == null || blockToken.isBlank()) {
            return 1;
        }
        String s = blockToken.strip();
        char last = s.charAt(s.length() - 1);
        if (last >= '1' && last <= '4') {
            return last - '0';
        }
        return 1;
    }

    private static String normalizeKey(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '+') {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    private static String normalizeOptionToken(String s) {
        if (s == null) {
            return "";
        }
        return s.strip()
                .toUpperCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .replace("( ", "(")
                .replace(" )", ")");
    }

    private static List<Integer> intList(JsonNode arr) {
        if (arr == null || !arr.isArray()) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>(arr.size());
        for (JsonNode n : arr) {
            out.add(n.asInt());
        }
        return out;
    }

    private static List<String> strList(JsonNode arr) {
        if (arr == null || !arr.isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(arr.size());
        for (JsonNode n : arr) {
            out.add(n.asText());
        }
        return out;
    }
}
