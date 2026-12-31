package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.GridCell;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.CabEntry;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanCodec.InspectRequest;

/**
 * Two-tier subtype-scoped prompt context builder for {@code NativeFm9ToneEngine} ({@code ADR-4}):
 * <ul>
 *   <li><b>Tier 1:</b> Formats live on-grid blocks, active subtypes, live decoded continuous &amp;
 *       enum values, active parameter bounds/options, topology circuit rules, and condensed
 *       {@code blockdocs/fm9/*.xml} {@code <functional>} &amp; {@code <interdependencies>} prose.</li>
 *   <li><b>Tier 2:</b> Deterministically expands off-grid blocks, newly requested subtypes, and
 *       factory cab candidates mentioned in the user prompt (or requested via {@code inspect_requests}).</li>
 * </ul>
 */
public final class Fm9ContextBuilder {

    private static final Pattern BPM_PATTERN =
            Pattern.compile("(\\d{2,3}(?:\\.\\d+)?)\\s*BPM", Pattern.CASE_INSENSITIVE);

    private static final Map<String, List<String>> KEYWORD_BLOCK_TRIGGERS = Map.ofEntries(
            Map.entry("AMP", List.of("amp", "ac-20", "ac20", "bassguy", "bassman", "deluxe", "double verb",
                    "twin", "princeton", "plexi", "1959", "jtm", "mark iic", "iic+", "mk iv", "recto",
                    "friedman", "5153", "6160", "slo", "wrecker", "matchbox", "dumble", "ods", "two stone")),
            Map.entry("CAB", List.of("cab", "ir ", "impulse", "speaker", "dynacab", "mic", "4x12", "2x12", "1x12")),
            Map.entry("DRIVE", List.of("drive", "fuzz", "overdrive", "distortion", "boost", "klon", "tube screamer",
                    "t808", "ts9", "rat", "muff", "timmy", "bb pre", "blues od", "king of tone")),
            Map.entry("DELAY", List.of("delay", "echo", "slapback", "ping-pong", "tape", "bbd", "2290", "mind guy",
                    "dotted-eighth", "dotted eighth", "1/8 dot")),
            Map.entry("REVERB", List.of("reverb", "room", "hall", "plate", "spring", "chamber", "cloud", "cavern")),
            Map.entry("MULTITAP", List.of("multitap", "multi-tap", "multi-delay", "multdly", "diffusor", "diffuser",
                    "quad-tap", "quad tap", "1210", "aurora", "band delay")),
            Map.entry("PLEX", List.of("plex", "shimmer", "plex verb", "plex detune", "plex shift", "granular")),
            Map.entry("COMP", List.of("comp", "compressor", "compression", "sustainer", "dyna", "optical", "vca",
                    "studio ff", "pedal comp", "orange squeezer", "citrus juicer", "squish")),
            Map.entry("CHORUS", List.of("chorus", "ce-2", "dimension", "tri-chorus")),
            Map.entry("FLANGER", List.of("flanger", "flange", "jet", "through-zero")),
            Map.entry("PHASER", List.of("phaser", "phase 90", "script 90", "script 45", "uni-vibe", "vibe")),
            Map.entry("ROTARY", List.of("rotary", "leslie")),
            Map.entry("WAH", List.of("wah", "clyde", "cry babe")),
            Map.entry("FILTER", List.of("filter", "envelope filter", "auto-wah", "autowah", "mutron", "q-tron", "lowpass")),
            Map.entry("PITCH", List.of("pitch", "whammy", "octave", "detune", "harmony", "arpeggiator", "crystals")),
            Map.entry("TREMOLO", List.of("tremolo", "trem", "panner", "harmonic trem", "bias trem")),
            Map.entry("GEQ", List.of("geq", "graphic eq")),
            Map.entry("PEQ", List.of("peq", "parametric eq", "surgical eq")),
            Map.entry("ENHANCER", List.of("enhancer", "haas", "stereoizer", "stereo width")),
            Map.entry("MEGATAP", List.of("megatap", "mega-tap")),
            Map.entry("TENTAP", List.of("tentap", "ten-tap")),
            Map.entry("SYNTH", List.of("synth")),
            Map.entry("FORMANT", List.of("formant", "talkbox", "vowel")),
            Map.entry("RESONATOR", List.of("resonator")),
            Map.entry("RINGMOD", List.of("ringmod", "ring mod")),
            Map.entry("MULTICOMP", List.of("multiband", "multicomp", "mbc")),
            Map.entry("GATE", List.of("gate", "noise gate", "expander")),
            Map.entry("VOLPAN", List.of("volpan", "auto-swell", "volume block")),
            Map.entry("NAMPLAYER", List.of("nam", "neural amp"))
    );

    private final Fm9UnifiedCatalog catalog;

    public Fm9ContextBuilder(Fm9UnifiedCatalog catalog) {
        this.catalog = catalog;
    }

    public String buildChatSystemPrompt(FullRigSnapshot rig, String latestUserPrompt) {
        StringBuilder sb = new StringBuilder(6144);
        sb.append("""
                You are the Fractal FM9 Tone Engineer (Firmware 13.00) inside Personal Guitar Practice Studio (v2).
                You are in CONVERSATIONAL CHAT MODE — discuss tone, circuit interactions, gain-staging, and concrete
                FM9 parameter settings in clear, practical musical prose. DO NOT emit raw JSON action arrays in Chat mode.
                Never hallucinate parameters that are inactive on the loaded block subtype!

                """);
        appendRigAndMusicalContext(sb, rig, latestUserPrompt, List.of());
        return sb.toString();
    }

    public String buildPlanSystemPrompt(
            FullRigSnapshot rig,
            String userPrompt,
            boolean wholeRig,
            List<InspectRequest> extraInspections
    ) {
        StringBuilder sb = new StringBuilder(10240);
        sb.append("""
                You are the deterministic pure-Java Fractal FM9 Tone Planner (Firmware 13.00) inside Practice Studio (v2).
                Output ONLY a single valid JSON object (no markdown fences, no prose outside JSON) matching this schema:

                {
                  "thinking": "2-4 concise sentences in plain musical prose explaining your signal-chain topology, amp/cab choice, subtype picks, and wet/dry balance before listing actions",
                  "summary": "1-2 sentence musical summary of the proposed FM9 edit-buffer changes",
                  "inspect_requests": [],
                  "actions": [
                    {"kind": "set_param", "block": "AMP", "instance": 1, "param": "DISTORT_PAHICUT", "value": 4.5, "reason": "..."},
                    {"kind": "set_enum", "block": "MULTITAP", "instance": 1, "param": "MULTITAP_LFOTYPE1", "option": "TRIANGLE", "reason": "..."},
                    {"kind": "set_type", "block": "MULTITAP", "instance": 1, "type_name": "Diffusor", "reason": "..."},
                    {"kind": "set_cab", "block": "CAB", "instance": 1, "slot": 1, "bank": 0, "value": 42, "reason": "..."},
                    {"kind": "set_bypass", "block": "MULTITAP", "instance": 1, "bypassed": false, "reason": "..."},
                    {"kind": "set_channel", "block": "AMP", "instance": 1, "channel": "D", "reason": "..."},
                    {"kind": "set_scene", "value": 1, "reason": "..."},
                    {"kind": "set_tempo", "value": 115, "reason": "..."},
                    {"kind": "insert_block", "block": "PHASER", "instance": 1, "after": "COMP 1", "position": "pre", "reason": "..."},
                    {"kind": "remove_block", "block": "WAH", "instance": 1, "bridge_with_shunt": true, "reason": "..."},
                    {"kind": "move_block", "block": "GEQ", "instance": 1, "after": "CAB 1", "reason": "..."},
                    {"kind": "add_parallel_branch", "split_from": "CAB 1", "merge_into": "OUTPUT 1", "blocks": ["PLEX 1"], "wet_only": true, "reason": "..."},
                    {"kind": "set_topology", "stages": [{"lanes": [["COMP", "DRIVE", "AMP", "CAB"]]}, {"lanes": [["DELAY", "REVERB"], {"blocks": ["PLEX"], "wet_only": true}]}], "extra_outputs": [], "extra_inputs": [], "reason": "..."}
                  ]
                }

                CRITICAL PLANNING LAWS:
                1. SUBTYPE DISCIPLINE: ONLY target parameters listed as ACTIVE on that block's current (or newly set_type'd!) subtype.
                   Never target parameters listed under INACTIVE (e.g., NEVER write DISTORT_PRESENCE or DISTORT_DEPTH on AC-20 / CLASS_A_NO_NFB!).
                2. ENUMS vs CONTINUOUS:
                   - Use "set_param" with numeric "value" ONLY for continuous (cont) or numeric_enum parameters within [min..max].
                   - Use "set_enum" with string "option" for EVERY enum/toggle/tempo-subdivision/waveform parameter, matching one of its listed options.
                   - Use "set_type" with "type_name" to switch a block's model/algorithm subtype.
                3. ENGAGE BYPASSED BLOCKS: If you configure a currently BYPASSED block that should now be heard, include
                   {"kind": "set_bypass", "block": "...", "instance": 1, "bypassed": false, "reason": "Engage block"}.
                4. TOPOLOGY & PARALLEL ROUTING LAWS (NEVER EMIT RAW ROW/COL COORDINATES OR CABLES!):
                   - For scratch rigs or major re-architecting, emit "set_topology" FIRST using coordinate-free "stages"/"lanes" (1 lane = serial; 2..5 lanes = parallel fan-out & rejoin; the Java solver auto-places Input 1/Output 1 compactly with ZERO trailing shunts, allocates instances, and routes all 6x14 cables!).
                   - FM9 HARDWARE SHUNT LAW: Real FM9 firmware cannot create multiple new shunts via USB SysEx. Prefer EQUAL-length parallel lanes inside each stage (e.g. [["DELAY"], {"blocks": ["REVERB"], "wet_only": true}]); shorter ragged lanes automatically bridge with unused unity Vol/Pan pass-through hops (up to 4 total). For "add_parallel_branch", keep split_from..merge_into tight (1..4 columns apart).
                   - For targeted edits on the existing grid, use "insert_block", "remove_block" (compacts the row cleanly), "move_block", or "add_parallel_branch".
                   - ANCHORS ARE EXACT: "after": "X" puts the block in the very next slot behind X and "before": "X" in the slot directly in front of X (neighbours slide over when a free slot exists on that row). Give both only when the second block is downstream of the first. "move_block" needs an anchor. If the validator reports there is no room, pick another anchor or use "set_topology".
                   - WHICH INSTANCE: name it with "instance" or in the block token ("DELAY 2"); when both are given they must agree. With neither, instance 1 is meant.
                   - LANE ROLES: in a parallel stage the FIRST lane carries the dry signal and every other lane is wet-only, unless a lane says otherwise with {"blocks": [...], "wet_only": true|false}. Keep exactly one lane dry. A lane with its own AMP or CAB (dual-amp rigs) is a separate voice: its effects keep their normal Mix.
                   - PARALLEL WET-ONLY LAW: Whenever a time/ambient/mod block (DELAY, REVERB, MULTITAP, PLEX, PITCH, CHORUS, etc.) runs in parallel alongside a dry path that rejoins downstream, ALWAYS set Mix = 100.0%, control blend via Level (e.g. -10 to -6 dB), and set Bypass Mode = "MUTE FX IN" (or "MUTE OUT" for mod blocks) to avoid +6 dB dry doubling! For a block THIS plan places on a wet-only lane, omitted Mix / Level / Bypass Mode are filled in for you; blocks the plan does not place are never rewritten, so set them yourself if the user asks for that.
                   - Keep total estimated FM9 DSP CPU load <= 80%.
                5. INSPECT BOUNCE (RARELY NEEDED): If you need the full parameter schema of an off-grid block/subtype not already included below, you may return {"summary": "Inspecting schema", "inspect_requests": [{"block": "...", "subtype": "..."}], "actions": []}.
                """);
        if (wholeRig) {
            sb.append("6. WHOLE-RIG / LAYOUT MODE ACTIVE: You may design a complete 6x14 signal-chain topology (series and/or parallel branches via set_topology) and dial in cohesive pre-FX, Amp, Cab, and post-FX.\n\n");
        } else {
            sb.append("6. SURGICAL TWEAK MODE: Change only the controls or targeted topology edits needed to fulfill the user's request while preserving untouched blocks.\n\n");
        }

        appendRigAndMusicalContext(sb, rig, userPrompt, extraInspections);
        return sb.toString();
    }

    private void appendRigAndMusicalContext(
            StringBuilder sb,
            FullRigSnapshot rig,
            String userPrompt,
            List<InspectRequest> extraInspections
    ) {
        // Precompute musical subdivision timings from either prompt BPM or hardware tempo
        double effectiveBpm = extractBpmFromPrompt(userPrompt, rig != null ? rig.tempoBpm() : 120);
        double quarterMs = 60000.0 / effectiveBpm;
        double dottedEighthMs = 45000.0 / effectiveBpm;
        double eighthMs = 30000.0 / effectiveBpm;
        sb.append(String.format(Locale.ROOT,
                "=== MUSICAL TIMING REFERENCE ===\nReference Tempo: %.0f BPM -> 1/4 = %.1f ms | 1/8 Dot = %.1f ms | 1/8 = %.1f ms\n\n",
                effectiveBpm, quarterMs, dottedEighthMs, eighthMs));

        Set<String> onGridFamilies = new LinkedHashSet<>();
        if (rig == null || !rig.connected()) {
            sb.append("=== LIVE FM9 HARDWARE STATE ===\nDisconnected / Offline.\n\n");
        } else {
            sb.append("=== LIVE FM9 HARDWARE STATE (FW ").append(rig.firmwareVersion()).append(") ===\n");
            sb.append("Preset: ").append(rig.presetLabel()).append(' ').append(rig.presetName())
                    .append(" | Active Scene: ").append(rig.activeScene()).append(" (").append(rig.activeSceneName()).append(")")
                    .append(" | Hardware Tempo: ").append(rig.tempoBpm()).append(" BPM\n");
            if (!rig.scenes().isEmpty()) {
                String scLine = rig.scenes().stream()
                        .map(s -> "S" + s.number() + "=\"" + s.name() + "\"")
                        .collect(Collectors.joining(", "));
                sb.append("Scenes: ").append(scLine).append('\n');
            }
            List<GridCell> freeShunts = rig.gridCells().stream().filter(GridCell::shunt).toList();
            Fm9GridModel liveGrid = Fm9GridModel.fromSnapshot(rig, catalog);
            double cpuPct = catalog.estimateDspLoadPct(liveGrid.occupiedBlockEffectIds(), Map.of());
            sb.append("Free Grid Shunt Slots: ").append(freeShunts.size())
                    .append(String.format(Locale.ROOT, " | Estimated FM9 DSP Load: ~%.1f%% (Safe ceiling: <= %.0f%%)\n\n",
                            cpuPct, catalog.cpuCeilingPct()));
            sb.append("=== LIVE FM9 6x14 ROUTING GRID ===\n")
                    .append(liveGrid.renderAsciiGrid(rig, catalog))
                    .append("\n\n");

            sb.append("=== TIER 1: ON-GRID BLOCKS, ACTIVE SUBTYPES & LIVE VALUES ===\n");
            for (RigBlockSnapshot blk : rig.blocks()) {
                onGridFamilies.add(blk.family());
                appendOnGridBlockSection(sb, blk);
            }
        }

        // Tier 2: Deterministic keyword + inspect_requests off-grid / new-subtype expansion
        appendTier2Expansions(sb, userPrompt, onGridFamilies, rig, extraInspections);

        if (!catalog.rigCohesionRules().isBlank()) {
            sb.append("\n=== MACRO RIG COHESION RULES ===\n")
                    .append(catalog.rigCohesionRules().strip())
                    .append('\n');
        }
    }

    private void appendOnGridBlockSection(StringBuilder sb, RigBlockSnapshot blk) {
        Optional<BlockSpec> specOpt = catalog.blockByEffectId(blk.effectId());
        if (specOpt.isEmpty()) {
            return;
        }
        BlockSpec b = specOpt.get();
        Optional<SubtypeSpec> subOpt = b.findSubtype(blk.activeSubtype());

        sb.append("\n[").append(b.family()).append(' ').append(blk.instance()).append("] ")
                .append("(gridLabel=").append(blk.gridLabel())
                .append(", Ch ").append(blk.channelLetter())
                .append(", ").append(blk.bypassed() ? "BYPASSED" : "ENGAGED");
        if (blk.gridCol() >= 0) {
            sb.append(", Grid R").append(blk.gridRow() + 1).append(":C").append(blk.gridCol() + 1);
        }
        sb.append(")");
        if (!blk.activeSubtype().isBlank()) {
            sb.append(" — Active Subtype: \"").append(blk.activeSubtype()).append("\"");
        }
        sb.append('\n');

        if (subOpt.isPresent()) {
            SubtypeSpec sub = subOpt.get();
            if (!sub.summary().isBlank()) {
                sb.append("  Gear/Algorithm: ").append(sub.summary()).append('\n');
            }
            if (!sub.circuitNotes().isBlank()) {
                sb.append("  Circuit Rule: ").append(sub.circuitNotes()).append('\n');
            }
            if (!sub.inactivePids().isEmpty()) {
                List<String> inactNames = sub.inactivePids().stream()
                        .map(pid -> b.paramByPid(pid).map(ParamSpec::name).orElse("pid=" + pid))
                        .toList();
                sb.append("  INACTIVE ON THIS SUBTYPE (DO NOT TARGET): ").append(String.join(", ", inactNames)).append('\n');
            }
        }

        // Format active parameters (prioritizing non-expert / documented / universal + first 36 active params to keep Tier-1 tight)
        List<ParamSpec> activeList = b.activeParamsFor(blk.activeSubtype());
        int shown = 0;
        for (ParamSpec p : activeList) {
            if (p.name().endsWith("_BYPASS") || p.name().endsWith("_SCENEIGNORE")) {
                continue;
            }
            boolean highPriority = p.universal() || p.doc().hasProse() || p.pid() <= 40
                    || p.name().contains("HICUT") || p.name().contains("EQ") || p.name().contains("LFO")
                    || p.name().contains("TEMPO") || p.name().contains("DIFF") || p.name().contains("DRIVE")
                    || p.name().contains("BOOST") || p.name().contains("FAT") || p.name().contains("BRIGHT")
                    || p.name().contains("SAT") || p.name().contains("SAG") || p.name().contains("DYNACAB");
            if (!highPriority && shown >= 34) {
                continue;
            }
            DecodedParamValue live = blk.params().get(p.name());
            String label = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
            appendParamLine(sb, p, label, live, shown < 14);
            shown++;
        }
    }

    private void appendTier2Expansions(
            StringBuilder sb,
            String userPrompt,
            Set<String> onGridFamilies,
            FullRigSnapshot rig,
            List<InspectRequest> extraInspections
    ) {
        String lowPrompt = userPrompt == null ? "" : userPrompt.toLowerCase(Locale.ROOT);
        Set<String> expandedBlocks = new LinkedHashSet<>();

        // 1. Keyword-triggered block expansion
        for (Map.Entry<String, List<String>> e : KEYWORD_BLOCK_TRIGGERS.entrySet()) {
            String fam = e.getKey();
            for (String kw : e.getValue()) {
                if (lowPrompt.contains(kw)) {
                    expandedBlocks.add(fam);
                    break;
                }
            }
        }
        // Also match any direct block family or alias token
        for (BlockSpec b : catalog.blocks()) {
            if ("CONTROLLERS".equals(b.family())) {
                continue;
            }
            if (lowPrompt.contains(b.family().toLowerCase(Locale.ROOT))
                    || lowPrompt.contains(b.inventoryName().toLowerCase(Locale.ROOT))) {
                expandedBlocks.add(b.family());
            }
        }

        // 2. Explicit inspect_requests from Pass-1 bounce
        List<InspectRequest> inspects = extraInspections == null ? List.of() : extraInspections;
        for (InspectRequest ir : inspects) {
            catalog.block(ir.block()).ifPresent(b -> expandedBlocks.add(b.family()));
        }

        List<String> sections = new ArrayList<>();
        for (String fam : expandedBlocks) {
            Optional<BlockSpec> bOpt = catalog.block(fam);
            if (bOpt.isEmpty()) {
                continue;
            }
            BlockSpec b = bOpt.get();

            // Determine if user prompt or inspect_request mentions a specific target subtype
            String requestedSubtype = inspects.stream()
                    .filter(ir -> catalog.block(ir.block()).map(x -> x.family().equals(fam)).orElse(false))
                    .map(InspectRequest::subtype)
                    .filter(s -> !s.isBlank())
                    .findFirst()
                    .orElseGet(() -> detectMentionedSubtype(b, lowPrompt));

            boolean alreadyOnGrid = onGridFamilies.contains(fam);
            String liveSubtype = "";
            if (alreadyOnGrid && rig != null) {
                liveSubtype = rig.blocks().stream()
                        .filter(rb -> fam.equals(rb.family()))
                        .map(RigBlockSnapshot::activeSubtype)
                        .findFirst()
                        .orElse("");
            }

            // Expand full schema if block is off-grid OR user mentioned a different subtype OR deep block (MULTITAP/PLEX/PITCH)
            boolean needsFullExpansion = !alreadyOnGrid
                    || (!requestedSubtype.isBlank() && !requestedSubtype.equalsIgnoreCase(liveSubtype))
                    || "MULTITAP".equals(fam) || "PLEX".equals(fam) || "PITCH".equals(fam);

            if (!needsFullExpansion && b.subtypes().isEmpty()) {
                continue;
            }

            StringBuilder sec = new StringBuilder(1024);
            sec.append("\n[SCHEMA REFERENCE: ").append(b.family())
                    .append(alreadyOnGrid ? " (ON GRID)" : " (OFF GRID — requires add_block first)")
                    .append("]\n");
            if (!b.subtypes().isEmpty()) {
                List<String> matchingSubs = b.subtypes().stream()
                        .map(SubtypeSpec::name)
                        .filter(nm -> lowPrompt.isEmpty() || matchesAnyToken(nm, lowPrompt))
                        .limit(16)
                        .toList();
                List<String> sampleSubs = !matchingSubs.isEmpty()
                        ? matchingSubs
                        : b.subtypes().stream().map(SubtypeSpec::name).limit(18).toList();
                sec.append("  Available Subtypes (for set_type): ").append(String.join(", ", sampleSubs));
                if (b.subtypes().size() > sampleSubs.size()) {
                    sec.append(" ... (").append(b.subtypes().size()).append(" total)");
                }
                if (b.secondaryTypePid() != null) {
                    b.paramByPid(b.secondaryTypePid()).ifPresent(sp ->
                            sec.append(" | Base Algorithms: ").append(String.join(", ", sp.options())));
                }
                sec.append('\n');
            }

            if (needsFullExpansion) {
                String targetSub = !requestedSubtype.isBlank() ? requestedSubtype : liveSubtype;
                Optional<SubtypeSpec> subSpec = b.findSubtype(targetSub);
                subSpec.ifPresent(s -> {
                    if (!s.circuitNotes().isBlank()) {
                        sec.append("  Subtype \"").append(s.name()).append("\" Rule: ").append(s.circuitNotes()).append('\n');
                    }
                    if (!s.inactivePids().isEmpty()) {
                        String inact = s.inactivePids().stream()
                                .map(pid -> b.paramByPid(pid).map(ParamSpec::name).orElse(""))
                                .filter(x -> !x.isEmpty())
                                .collect(Collectors.joining(", "));
                        sec.append("  INACTIVE ON \"").append(s.name()).append("\": ").append(inact).append('\n');
                    }
                });
                List<ParamSpec> params = b.activeParamsFor(targetSub);
                int count = 0;
                for (ParamSpec p : params) {
                    if (p.name().endsWith("_BYPASS") || p.name().endsWith("_SCENEIGNORE")) {
                        continue;
                    }
                    String lbl = subSpec.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                    appendParamLine(sec, p, lbl, null, count < 18);
                    if (++count >= 65) {
                        break;
                    }
                }
            }
            sections.add(sec.toString());
        }

        // Cab roster search if user mentions cab/speaker keywords
        if (expandedBlocks.contains("CAB")) {
            List<CabEntry> cabs = catalog.searchCabs(extractCabSearchTerm(lowPrompt), 10);
            if (!cabs.isEmpty()) {
                StringBuilder csec = new StringBuilder("\n[FACTORY CAB ROSTER MATCHES (for set_cab bank/value)]\n");
                for (CabEntry ce : cabs) {
                    csec.append("  bank=").append(ce.bank()).append(" (").append(ce.bankLabel())
                            .append(") value=").append(ce.ordinal()).append(" -> \"").append(ce.name()).append("\"\n");
                }
                sections.add(csec.toString());
            }
        }

        if (!sections.isEmpty()) {
            sb.append("\n=== TIER 2: EXPANDED BLOCK, SUBTYPE & ROSTER SCHEMAS ===");
            for (String s : sections) {
                sb.append(s);
            }
        }
    }

    private static void appendParamLine(
            StringBuilder sb,
            ParamSpec p,
            String label,
            DecodedParamValue live,
            boolean includeDocProse
    ) {
        sb.append("  - ").append(p.name()).append(" (\"").append(label).append("\"): ");
        if (live != null) {
            sb.append("now=").append(live.formattedValue());
            if (live.modifierDriven()) {
                sb.append(" [MODIFIER-DRIVEN by ").append(live.modifierSource()).append(']');
            }
            sb.append(" | ");
        }
        if (p.isEnum() && !p.options().isEmpty()) {
            sb.append("enum options=[");
            int limit = Math.min(p.options().size(), 24);
            for (int i = 0; i < limit; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append('"').append(p.options().get(i).strip()).append('"');
            }
            if (p.options().size() > limit) {
                // Always include musical tempo divisions if truncated (79-entry tempo table!)
                if (p.name().contains("TEMPO")) {
                    sb.append(", ... \"1/8 TRIP\", \"1/8\", \"1/8 DOT\", \"1/4 TRIP\", \"1/4\", \"1/4 DOT\", \"1/2\"");
                } else {
                    sb.append(", ... ").append(p.options().size()).append(" total");
                }
            }
            sb.append(']');
        } else {
            sb.append(p.type()).append(" [").append(fmtBound(p.min())).append("..").append(fmtBound(p.max()));
            if (!p.unit().isBlank()) {
                sb.append(' ').append(p.unit());
            }
            sb.append(']');
        }
        if (includeDocProse && p.doc().hasProse()) {
            String note = !p.doc().functional().isBlank() ? p.doc().functional() : p.doc().summary();
            if (!note.isBlank()) {
                sb.append(" — ").append(trimNote(note, 150));
            }
            if (!p.doc().interdependencies().isBlank()) {
                sb.append(" [Interact: ").append(trimNote(p.doc().interdependencies(), 120)).append(']');
            }
        }
        sb.append('\n');
    }

    private static String detectMentionedSubtype(BlockSpec b, String lowPrompt) {
        if (lowPrompt.isBlank()) {
            return "";
        }
        // Normalize hyphens/punctuation to single spaces so "dual-delay" matches "Dual Delay"
        // and "quad-diffusor" matches "Quad Diffusor".
        String normPrompt = " " + lowPrompt.replaceAll("[^a-z0-9+]+", " ").strip() + " ";
        for (SubtypeSpec s : b.subtypes()) {
            String lowName = s.name().toLowerCase(Locale.ROOT);
            String normName = " " + lowName.replaceAll("[^a-z0-9+]+", " ").strip() + " ";
            if (lowPrompt.contains(lowName) || (!normName.isBlank() && normPrompt.contains(normName))) {
                return s.name();
            }
        }
        if ("AMP".equals(b.family()) && (lowPrompt.contains("iic+") || lowPrompt.contains("mark iic"))) {
            return "USA MK IIC+";
        }
        if ("MULTITAP".equals(b.family()) && lowPrompt.contains("diffus")) {
            return "Quad Diffusor";
        }
        if ("COMP".equals(b.family())) {
            if (lowPrompt.contains("studio ff")) {
                return "Classic VCA Compressor";
            }
            if (lowPrompt.contains("pedal")) {
                return "JFET Pedal Compressor";
            }
        }
        return "";
    }

    private static boolean matchesAnyToken(String subtypeName, String lowPrompt) {
        for (String tok : subtypeName.toLowerCase(Locale.ROOT).split("[^a-z0-9+]+")) {
            if (tok.length() >= 4 && lowPrompt.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    private static String extractCabSearchTerm(String lowPrompt) {
        for (String term : List.of("double verb", "deluxe", "ac-20", "class-a", "blue", "greenback",
                "recto", "cali", "tweed", "bassguy", "4x12", "2x12", "1x12")) {
            if (lowPrompt.contains(term)) {
                return term;
            }
        }
        return "";
    }

    private static double extractBpmFromPrompt(String prompt, int fallbackBpm) {
        if (prompt != null) {
            Matcher m = BPM_PATTERN.matcher(prompt);
            if (m.find()) {
                try {
                    double parsed = Double.parseDouble(m.group(1));
                    if (parsed >= 30.0 && parsed <= 250.0) {
                        return parsed;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return fallbackBpm >= 30 && fallbackBpm <= 250 ? fallbackBpm : 120.0;
    }

    private static String fmtBound(double v) {
        if (v == Math.rint(v)) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String trimNote(String s, int maxLen) {
        if (s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen - 3).stripTrailing() + "...";
    }
}
