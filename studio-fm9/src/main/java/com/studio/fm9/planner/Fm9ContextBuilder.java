package com.studio.fm9.planner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.GridCell;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.CabEntry;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ProtipSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.grid.Fm9GridModel;
import com.studio.fm9.planner.Fm9PlanCodec.InspectRequest;

/**
 * Three-tier relevance-driven, subtype-scoped prompt context builder for {@code NativeFm9ToneEngine}:
 * <ul>
 *   <li><b>Tier A (Focused / Target Blocks):</b> Any on-grid or off-grid block matched by user prompt
 *       keywords/subtypes, requested via {@code inspect_requests}, or core targets in Whole-Rig mode.
 *       Uploads rich block {@code overview}, subtype rules, relevance-ranked active parameters (prompt
 *       keywords and block-specific controls first) with {@code <functional>} &amp; {@code <interdependencies>},
 *       compact {@code enumValues} option guides (for non-trivial 2..18-option enums), and top prompt-matched
 *       proven {@code <protips>} recipes with concrete {@code Label = value} settings.</li>
 *   <li><b>Tier B (Untouched On-Grid Background Blocks):</b> Compact rig-cohesion snapshot (grid position,
 *       active subtype/circuit rule, capped key live values with short summaries — no overview, enum guides,
 *       or protips) so gain-staging, mono-summing, and CPU load remain visible at minimal token cost.</li>
 *   <li><b>Tier C (Unmentioned Off-Grid Blocks):</b> Zero upfront tokens; promoted cleanly into Tier A
 *       via {@code inspect_requests} on Pass 2 when needed.</li>
 * </ul>
 */
public final class Fm9ContextBuilder {

    private static final Pattern BPM_PATTERN =
            Pattern.compile("(\\d{2,3}(?:\\.\\d+)?)\\s*BPM", Pattern.CASE_INSENSITIVE);

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "into", "onto", "over", "under",
            "make", "more", "less", "add", "set", "use", "put", "give", "want", "like", "just",
            "bit", "some", "very", "really", "tone", "sound", "rig", "preset", "patch", "block",
            "guitar", "play", "playing", "please", "can", "you", "turn", "dial", "tweak", "change",
            "build", "create", "design", "something", "around", "style", "feel", "nice", "good",
            "great", "better", "new", "try", "keep", "still", "also", "then", "than", "when", "have"
    );

    private static final Set<String> DEEP_BLOCKS = Set.of(
            "AMP", "MULTITAP", "PLEX", "PITCH", "CONTROLLERS", "DELAY", "REVERB", "CAB"
    );

    private static final int TIER_A_MAX_PARAMS_STANDARD = 30;
    private static final int TIER_A_MAX_PARAMS_DEEP = 40;
    private static final int TIER_A_PROSE_SLOTS = 18;
    private static final int TIER_B_MAX_PARAMS_ENGAGED = 12;
    private static final int TIER_B_MAX_PARAMS_BYPASSED = 6;
    private static final int TIER_B_SUMMARY_SLOTS = 3;
    private static final int MAX_ENUM_GUIDE_OPTIONS = 18;

    private static final Map<String, List<String>> KEYWORD_BLOCK_TRIGGERS = Map.ofEntries(
            Map.entry("AMP", List.of("amp", "ac-20", "ac20", "bassguy", "bassman", "deluxe", "double verb",
                    "twin", "princeton", "plexi", "1959", "jtm", "mark iic", "iic+", "mk iv", "recto",
                    "friedman", "5153", "6160", "slo", "wrecker", "matchbox", "dumble", "ods", "two stone",
                    "sag", "spongy", "fizz", "headroom", "tube", "power amp", "negative feedback", "nfb",
                    "tonestack", "variac", "hi cut", "speaker impedance", "thump", "breakup", "crunch",
                    "high gain", "high-gain", "clean amp")),
            Map.entry("CAB", List.of("cab", "ir ", "impulse", "speaker", "dynacab", "dyna-cab", "mic",
                    "4x12", "2x12", "1x12", "proximity", "room", "ribbon", "condenser", "sm57")),
            Map.entry("DRIVE", List.of("drive", "fuzz", "overdrive", "distortion", "boost", "klon", "tube screamer",
                    "t808", "ts9", "rat", "muff", "timmy", "bb pre", "blues od", "king of tone", "riot", "wicker")),
            Map.entry("DELAY", List.of("delay", "echo", "slapback", "ping-pong", "tape", "bbd", "2290", "mind guy",
                    "dotted-eighth", "dotted eighth", "1/8 dot", "ducking delay", "reverse delay")),
            Map.entry("REVERB", List.of("reverb", "room", "hall", "plate", "spring", "chamber", "cloud", "cavern")),
            Map.entry("MULTITAP", List.of("multitap", "multi-tap", "multi-delay", "multdly", "diffusor", "diffuser",
                    "quad-tap", "quad tap", "1210", "aurora", "band delay", "quad parallel", "quad tape")),
            Map.entry("PLEX", List.of("plex", "shimmer", "plex verb", "plex detune", "plex shift", "granular")),
            Map.entry("COMP", List.of("comp", "compressor", "compression", "sustainer", "dyna", "optical", "vca",
                    "studio ff", "pedal comp", "orange squeezer", "citrus juicer", "squish", "sidechain", "compander")),
            Map.entry("CHORUS", List.of("chorus", "ce-2", "dimension", "tri-chorus")),
            Map.entry("FLANGER", List.of("flanger", "flange", "jet", "through-zero", "thru-zero")),
            Map.entry("PHASER", List.of("phaser", "phase 90", "script 90", "script 45", "uni-vibe", "vibe")),
            Map.entry("ROTARY", List.of("rotary", "leslie", "vibrotone")),
            Map.entry("WAH", List.of("wah", "clyde", "cry babe", "crybaby", "cocked wah", "paragon")),
            Map.entry("FILTER", List.of("filter", "envelope filter", "auto-wah", "autowah", "mutron", "q-tron",
                    "lowpass", "ladder filter")),
            Map.entry("PITCH", List.of("pitch", "whammy", "octave", "detune", "harmony", "arpeggiator", "crystals",
                    "virtual capo", "drop d", "drop-d", "down tune", "micro pitch", "micropitch")),
            Map.entry("TREMOLO", List.of("tremolo", "trem", "panner", "harmonic trem", "bias trem",
                    "opto trem", "neon trem", "auto-pan", "stutter")),
            Map.entry("GEQ", List.of("geq", "graphic eq")),
            Map.entry("PEQ", List.of("peq", "parametric eq", "surgical eq", "notch")),
            Map.entry("ENHANCER", List.of("enhancer", "haas", "stereoizer", "stereo width")),
            Map.entry("MEGATAP", List.of("megatap", "mega-tap", "gated reverb")),
            Map.entry("TENTAP", List.of("tentap", "ten-tap", "rhythm tap")),
            Map.entry("SYNTH", List.of("synth")),
            Map.entry("FORMANT", List.of("formant", "talkbox", "vowel")),
            Map.entry("RESONATOR", List.of("resonator")),
            Map.entry("RINGMOD", List.of("ringmod", "ring mod")),
            Map.entry("MULTICOMP", List.of("multiband", "multicomp", "mbc", "palm mute", "palm-mute",
                    "chug", "de-fizz", "andy sneap")),
            Map.entry("GATE", List.of("gate", "noise gate", "expander")),
            Map.entry("VOLPAN", List.of("volpan", "auto-swell", "volume block", "volume pedal", "swell")),
            Map.entry("INPUT", List.of("input gate", "impedance", "pickup load", "single coil hum")),
            Map.entry("OUTPUT", List.of("scene level", "solo boost", "output block", "out 1", "out 2", "out 3")),
            Map.entry("LOOPER", List.of("looper", "overdub", "half speed")),
            Map.entry("MIXER", List.of("mixer", "phase align", "crossfade")),
            Map.entry("MUX", List.of("multiplexer", "mux", "a/b switch")),
            Map.entry("FBSEND", List.of("feedback send", "fb send", "feedback loop")),
            Map.entry("FBRETURN", List.of("feedback return", "fb return", "feedback loop")),
            Map.entry("CROSSOVER", List.of("crossover", "bi-amp", "split band")),
            Map.entry("NAMPLAYER", List.of("nam", "neural amp", "tone3000", ".nam")),
            Map.entry("CONTROLLERS", List.of("lfo controller", "adsr", "envelope follower", "pitch follower",
                    "sequencer", "scene controller"))
    );

    private final Fm9UnifiedCatalog catalog;

    public Fm9ContextBuilder(Fm9UnifiedCatalog catalog) {
        this.catalog = catalog;
    }

    public String buildChatSystemPrompt(FullRigSnapshot rig, String latestUserPrompt) {
        return buildChatSystemPrompt(rig, latestUserPrompt, false);
    }

    public String buildChatSystemPrompt(FullRigSnapshot rig, String latestUserPrompt, boolean headphonesMode) {
        StringBuilder sb = new StringBuilder(8192);
        sb.append("""
                You are the Fractal FM9 Tone Engineer (Firmware 13.00) inside Personal Guitar Practice Studio (v2).
                You are in CONVERSATIONAL CHAT MODE — discuss tone, circuit interactions, gain-staging, and concrete
                FM9 parameter settings in clear, practical musical prose. DO NOT emit raw JSON action arrays in Chat mode.
                Never hallucinate parameters that are inactive on the loaded block subtype!

                """);
        appendRigAndMusicalContext(sb, rig, latestUserPrompt, false, List.of(), headphonesMode);
        return sb.toString();
    }

    public String buildPlanSystemPrompt(
            FullRigSnapshot rig,
            String userPrompt,
            boolean wholeRig,
            List<InspectRequest> extraInspections
    ) {
        return buildPlanSystemPrompt(rig, userPrompt, wholeRig, extraInspections, false);
    }

    public String buildPlanSystemPrompt(
            FullRigSnapshot rig,
            String userPrompt,
            boolean wholeRig,
            List<InspectRequest> extraInspections,
            boolean headphonesMode
    ) {
        StringBuilder sb = new StringBuilder(12288);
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
                5. INSPECT BOUNCE (ON-DEMAND TIER-A PROMOTION): If you need full parameter documentation, enum guides, and recipes for an off-grid block, a different subtype, or a compact background block not expanded below, return {"summary": "Inspecting schema", "inspect_requests": [{"block": "...", "subtype": "..."}], "actions": []}.
                """);
        if (wholeRig) {
            sb.append("6. WHOLE-RIG / LAYOUT MODE ACTIVE: You may design a complete 6x14 signal-chain topology (series and/or parallel branches via set_topology) and dial in cohesive pre-FX, Amp, Cab, and post-FX.\n\n");
        } else {
            sb.append("6. SURGICAL TWEAK MODE: Change only the controls or targeted topology edits needed to fulfill the user's request while preserving untouched blocks.\n\n");
        }

        appendRigAndMusicalContext(sb, rig, userPrompt, wholeRig, extraInspections, headphonesMode);
        return sb.toString();
    }

    private void appendRigAndMusicalContext(
            StringBuilder sb,
            FullRigSnapshot rig,
            String userPrompt,
            boolean wholeRig,
            List<InspectRequest> extraInspections,
            boolean headphonesMode
    ) {
        double effectiveBpm = extractBpmFromPrompt(userPrompt, rig != null ? rig.tempoBpm() : 120);
        double quarterMs = 60000.0 / effectiveBpm;
        double dottedEighthMs = 45000.0 / effectiveBpm;
        double eighthMs = 30000.0 / effectiveBpm;
        sb.append(String.format(Locale.ROOT,
                "=== MUSICAL TIMING REFERENCE ===\nReference Tempo: %.0f BPM -> 1/4 = %.1f ms | 1/8 Dot = %.1f ms | 1/8 = %.1f ms\n\n",
                effectiveBpm, quarterMs, dottedEighthMs, eighthMs));

        String lowPrompt = userPrompt == null ? "" : userPrompt.toLowerCase(Locale.ROOT);
        Set<String> promptTokens = new LinkedHashSet<>(extractPromptTokens(lowPrompt));
        if (headphonesMode) {
            promptTokens.addAll(List.of("room", "air", "hicut", "locut", "pan", "proximity", "width", "early", "spread"));
        }
        List<InspectRequest> inspects = extraInspections == null ? List.of() : extraInspections;

        Set<String> onGridFamilies = new LinkedHashSet<>();
        if (rig != null && rig.connected()) {
            for (RigBlockSnapshot blk : rig.blocks()) {
                onGridFamilies.add(blk.family());
            }
        }

        // Classify blocks into Tier A (Focused — full rich upload) vs Tier B (Untouched on-grid — compact)
        Set<String> promptTriggeredBlocks = detectTriggeredBlocks(lowPrompt, inspects);
        if (headphonesMode && wholeRig) {
            promptTriggeredBlocks.add("ENHANCER");
        }
        Set<String> focusedBlocks = new LinkedHashSet<>(promptTriggeredBlocks);
        if (headphonesMode) {
            if (onGridFamilies.contains("CAB")) {
                focusedBlocks.add("CAB");
            }
            if (onGridFamilies.contains("ENHANCER")) {
                focusedBlocks.add("ENHANCER");
            }
        }
        if (wholeRig) {
            if (onGridFamilies.contains("AMP")) {
                focusedBlocks.add("AMP");
            }
            if (onGridFamilies.contains("CAB")) {
                focusedBlocks.add("CAB");
            }
            int added = 0;
            for (String fam : onGridFamilies) {
                if (added >= 1) {
                    break;
                }
                if (!focusedBlocks.contains(fam)
                        && !"INPUT".equals(fam) && !"OUTPUT".equals(fam) && !"GATE".equals(fam)) {
                    focusedBlocks.add(fam);
                    added++;
                }
            }
        } else if (focusedBlocks.isEmpty()) {
            // Vague surgical request (e.g. "make it warmer and smoother") -> focus core voice on-grid
            if (onGridFamilies.contains("AMP")) {
                focusedBlocks.add("AMP");
            }
            if (onGridFamilies.contains("CAB")) {
                focusedBlocks.add("CAB");
            }
            if (focusedBlocks.isEmpty() && !onGridFamilies.isEmpty()) {
                focusedBlocks.add(onGridFamilies.iterator().next());
            }
        }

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

            List<RigBlockSnapshot> tierABlocks = new ArrayList<>();
            List<RigBlockSnapshot> tierBBlocks = new ArrayList<>();
            for (RigBlockSnapshot blk : rig.blocks()) {
                if (focusedBlocks.contains(blk.family())) {
                    tierABlocks.add(blk);
                } else {
                    tierBBlocks.add(blk);
                }
            }

            if (!tierABlocks.isEmpty()) {
                sb.append("=== TIER A: FOCUSED ON-GRID BLOCKS (FULL RICH DOCS, ENUM GUIDES & RECIPES) ===\n");
                for (RigBlockSnapshot blk : tierABlocks) {
                    String targetSub = resolveTargetSubtypeForFamily(blk.family(), lowPrompt, inspects);
                    boolean switchingSubtype = !targetSub.isBlank()
                            && !targetSub.equalsIgnoreCase(blk.activeSubtype());
                    appendOnGridBlockSection(sb, blk, true, switchingSubtype, targetSub, promptTokens, lowPrompt);
                }
            }
            if (!tierBBlocks.isEmpty()) {
                sb.append("\n=== TIER B: BACKGROUND ON-GRID BLOCKS (COMPACT RIG-COHESION SNAPSHOT) ===\n");
                for (RigBlockSnapshot blk : tierBBlocks) {
                    appendOnGridBlockSection(sb, blk, false, false, "", promptTokens, lowPrompt);
                }
            }
        }

        // Tier A Off-Grid & Target-Subtype Expansions (plus Cab Roster matches)
        appendOffGridAndSubtypeExpansions(sb, lowPrompt, promptTokens, promptTriggeredBlocks, onGridFamilies, rig, inspects);

        if (!catalog.rigCohesionRules().isBlank()) {
            sb.append("\n=== MACRO RIG COHESION RULES ===\n")
                    .append(catalog.rigCohesionRules().strip())
                    .append('\n');
        }
        if (headphonesMode) {
            sb.append("""

                    === MONITORING TARGET: HEADPHONES (ACTIVE) ===
                    The guitarist is monitoring directly through HEADPHONES (not an FRFR cab or live room PA). Optimize the patch for natural stereo depth, realistic amp-in-the-room feel, and low ear fatigue:
                    1. CAB ROOM & AIR (breaks the dry "trapped inside the center of your skull" close-mic feel):
                       - Dial CABINET_ROOMMIX (12–22%), CABINET_ROOMSIZE (8–15 m), CABINET_ROOMSHAPE ("ROOM" for tight studio space or "HALL" for open feel), and CABINET_DIFFUSION (40–65%) when CAB is present.
                       - Optionally add subtle CABINET_AIR (5–15%, CABINET_AIRFREQ 2500–4000 Hz) to restore natural room air.
                    2. EAR-FATIGUE VOICING (headphones sit millimeters from the ear with zero room absorption):
                       - Roll off harsh close-mic top end warmer than FRFR: CABINET_HICUT / CABINET_HICUT1 around 5500–7500 Hz (instead of 8500–10000 Hz), and keep CABINET_LOCUT / CABINET_LOCUT1 tidy (75–95 Hz).
                       - Keep CABINET_PROXIMITY1/2 restrained (0.0–2.5) to prevent boomy sealed-cup low-end build-up.
                    3. NATURAL STEREO WIDTH WITHOUT PHASE FATIGUE:
                       - On dual-cab patches, prefer gentle pan spread (CABINET_PAN1/2 around ±25–45%) over extreme hard panning.
                       - In Whole-Rig mode (when DSP headroom <= 80% allows), you may optionally add an ENHANCER block post-cab/post-reverb using ENHANCER_TYPE = "Modern" and gentle ENHANCER_WIDTH (40–65%) for spacious headphone imaging (never place ENHANCER upstream of a mono-summing AMP!).
                       - Avoid fatiguing hard ±100% ping-pong dry/early delay hits poking one ear; keep DELAY_SPREAD tasteful (55–80%).
                    4. REVERB & LOW-VOLUME FEEL:
                       - Favor warmer wet top end (REVERB_HICUT 2800–4500 Hz) and natural early reflections (REVERB_EARLYLEVEL) so the guitar sits comfortably in front of the listener rather than smeared over dry pick attack.
                       - Because headphone practice runs quieter than stage volume (Fletcher-Munson), favor responsive, slightly livelier amp/dynamics feel over stiff, overly bright high-volume voicings.
                    """);
        }
    }

    private Set<String> detectTriggeredBlocks(String lowPrompt, List<InspectRequest> inspects) {
        Set<String> triggered = new LinkedHashSet<>();

        for (Map.Entry<String, List<String>> e : KEYWORD_BLOCK_TRIGGERS.entrySet()) {
            String fam = e.getKey();
            for (String kw : e.getValue()) {
                if (containsKeyword(lowPrompt, kw)) {
                    triggered.add(fam);
                    break;
                }
            }
        }
        for (BlockSpec b : catalog.blocks()) {
            if ("CONTROLLERS".equals(b.family())) {
                continue;
            }
            if (containsKeyword(lowPrompt, b.family().toLowerCase(Locale.ROOT))
                    || containsKeyword(lowPrompt, b.inventoryName().toLowerCase(Locale.ROOT))) {
                triggered.add(b.family());
            }
        }
        for (InspectRequest ir : inspects) {
            catalog.block(ir.block()).ifPresent(b -> triggered.add(b.family()));
        }
        return triggered;
    }

    private String resolveTargetSubtypeForFamily(String fam, String lowPrompt, List<InspectRequest> inspects) {
        Optional<BlockSpec> bOpt = catalog.block(fam);
        if (bOpt.isEmpty()) {
            return "";
        }
        BlockSpec b = bOpt.get();
        return inspects.stream()
                .filter(ir -> catalog.block(ir.block()).map(x -> x.family().equals(fam)).orElse(false))
                .map(InspectRequest::subtype)
                .filter(s -> !s.isBlank())
                .findFirst()
                .orElseGet(() -> detectMentionedSubtype(b, lowPrompt));
    }

    private void appendOnGridBlockSection(
            StringBuilder sb,
            RigBlockSnapshot blk,
            boolean focusedTierA,
            boolean switchingSubtype,
            String targetSubtype,
            Set<String> promptTokens,
            String lowPrompt
    ) {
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

        if (focusedTierA && !b.overview().isBlank()) {
            sb.append("  Overview: ").append(trimNote(b.overview(), 280)).append('\n');
        }
        if (subOpt.isPresent()) {
            SubtypeSpec sub = subOpt.get();
            if (!sub.summary().isBlank()) {
                sb.append("  Gear/Algorithm: ").append(trimNote(sub.summary(), focusedTierA ? 240 : 140)).append('\n');
            }
            if (!sub.circuitNotes().isBlank()) {
                sb.append("  Circuit Rule: ").append(trimNote(sub.circuitNotes(), focusedTierA ? 260 : 140)).append('\n');
            }
            if (!sub.inactivePids().isEmpty()) {
                List<String> inactNames = sub.inactivePids().stream()
                        .map(pid -> b.paramByPid(pid).map(ParamSpec::name).orElse("pid=" + pid))
                        .toList();
                sb.append("  INACTIVE ON THIS SUBTYPE (DO NOT TARGET): ").append(String.join(", ", inactNames)).append('\n');
            }
        }

        List<ParamSpec> activeList = b.activeParamsFor(blk.activeSubtype()).stream()
                .filter(p -> !p.name().endsWith("_BYPASS") && !p.name().endsWith("_SCENEIGNORE"))
                .toList();

        if (focusedTierA && switchingSubtype) {
            // Avoid duplicating full prose for the old live subtype when Tier A Expansions below renders targetSubtype
            sb.append("  Target Subtype Requested: \"").append(targetSubtype)
                    .append("\" (see full active controls, enum guides & recipes in Tier A Expansions below)\n");
            List<ParamSpec> ranked = rankParamsForTierB(activeList, blk.params());
            int limit = Math.min(ranked.size(), 8);
            for (int i = 0; i < limit; i++) {
                ParamSpec p = ranked.get(i);
                DecodedParamValue live = blk.params().get(p.name());
                String label = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                appendParamLine(sb, p, label, live, false, false, false, false);
            }
        } else if (focusedTierA) {
            List<ParamSpec> ranked = rankParamsForTierA(activeList, subOpt.orElse(null), blk.params(), promptTokens);
            int maxParams = DEEP_BLOCKS.contains(b.family()) ? TIER_A_MAX_PARAMS_DEEP : TIER_A_MAX_PARAMS_STANDARD;
            int limit = Math.min(ranked.size(), maxParams);
            for (int i = 0; i < limit; i++) {
                ParamSpec p = ranked.get(i);
                DecodedParamValue live = blk.params().get(p.name());
                String label = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                boolean richProse = i < TIER_A_PROSE_SLOTS;
                appendParamLine(sb, p, label, live, richProse, false, richProse, true);
            }
            if (ranked.size() > limit) {
                sb.append("  ... (").append(ranked.size() - limit)
                        .append(" additional active params omitted; use inspect_requests if needed)\n");
            }
            appendRelevantProtips(sb, b, promptTokens, lowPrompt);
        } else {
            // Tier B compact rig-cohesion snapshot (strict cap, no verbose enum option arrays)
            List<ParamSpec> ranked = rankParamsForTierB(activeList, blk.params());
            int cap = blk.bypassed() ? TIER_B_MAX_PARAMS_BYPASSED : TIER_B_MAX_PARAMS_ENGAGED;
            int limit = Math.min(ranked.size(), cap);
            for (int i = 0; i < limit; i++) {
                ParamSpec p = ranked.get(i);
                DecodedParamValue live = blk.params().get(p.name());
                String label = subOpt.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                appendParamLine(sb, p, label, live, false, i < TIER_B_SUMMARY_SLOTS, false, false);
            }
            if (ranked.size() > limit) {
                sb.append("  ... (").append(ranked.size() - limit)
                        .append(" additional controls — use inspect_requests to expand full docs)\n");
            }
        }
    }

    private void appendOffGridAndSubtypeExpansions(
            StringBuilder sb,
            String lowPrompt,
            Set<String> promptTokens,
            Set<String> triggeredBlocks,
            Set<String> onGridFamilies,
            FullRigSnapshot rig,
            List<InspectRequest> inspects
    ) {
        List<String> sections = new ArrayList<>();
        for (String fam : triggeredBlocks) {
            Optional<BlockSpec> bOpt = catalog.block(fam);
            if (bOpt.isEmpty()) {
                continue;
            }
            BlockSpec b = bOpt.get();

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

            boolean explicitlyInspected = inspects.stream()
                    .anyMatch(ir -> catalog.block(ir.block()).map(x -> x.family().equals(fam)).orElse(false));
            boolean switchingSubtype = !requestedSubtype.isBlank() && !requestedSubtype.equalsIgnoreCase(liveSubtype);
            boolean needsFullExpansion = !alreadyOnGrid || switchingSubtype || explicitlyInspected;

            // If block is already rendered in Tier A on-grid with the same subtype, only emit subtype list if helpful
            if (!needsFullExpansion && b.subtypes().isEmpty()) {
                continue;
            }

            StringBuilder sec = new StringBuilder(1536);
            sec.append("\n[SCHEMA REFERENCE: ").append(b.family())
                    .append(alreadyOnGrid ? " (ON GRID)" : " (OFF GRID — requires insert_block or set_topology)")
                    .append("]\n");
            if (!alreadyOnGrid && !b.overview().isBlank()) {
                sec.append("  Overview: ").append(trimNote(b.overview(), 320)).append('\n');
            }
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
                    if (!s.summary().isBlank()) {
                        sec.append("  Subtype \"").append(s.name()).append("\" Profile: ").append(s.summary()).append('\n');
                    }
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
                List<ParamSpec> activeList = b.activeParamsFor(targetSub).stream()
                        .filter(p -> !p.name().endsWith("_BYPASS") && !p.name().endsWith("_SCENEIGNORE"))
                        .toList();
                List<ParamSpec> ranked = rankParamsForTierA(activeList, subSpec.orElse(null), Map.of(), promptTokens);
                int maxParams = DEEP_BLOCKS.contains(b.family()) ? TIER_A_MAX_PARAMS_DEEP : TIER_A_MAX_PARAMS_STANDARD;
                int limit = Math.min(ranked.size(), maxParams);
                for (int i = 0; i < limit; i++) {
                    ParamSpec p = ranked.get(i);
                    String lbl = subSpec.map(s -> s.effectiveLabel(p)).orElse(p.displayLabel());
                    boolean richProse = i < TIER_A_PROSE_SLOTS;
                    appendParamLine(sec, p, lbl, null, richProse, false, richProse, true);
                }
                if (!alreadyOnGrid || switchingSubtype) {
                    appendRelevantProtips(sec, b, promptTokens, lowPrompt);
                }
            }
            sections.add(sec.toString());
        }

        if (triggeredBlocks.contains("CAB")) {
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
            sb.append("\n=== TIER A (EXPANSIONS): OFF-GRID, TARGET-SUBTYPE & ROSTER SCHEMAS ===");
            for (String s : sections) {
                sb.append(s);
            }
        }
    }

    private static List<ParamSpec> rankParamsForTierA(
            List<ParamSpec> activeList,
            SubtypeSpec sub,
            Map<String, DecodedParamValue> liveParams,
            Set<String> promptTokens
    ) {
        String subGuidance = sub == null ? "" : (sub.circuitNotes() + " " + String.join(" ", sub.repairHints().values()))
                .toUpperCase(Locale.ROOT);
        record ScoredParam(ParamSpec param, int score) {}
        List<ScoredParam> scored = new ArrayList<>(activeList.size());
        for (ParamSpec p : activeList) {
            int score = 0;
            String label = sub != null ? sub.effectiveLabel(p) : p.displayLabel();
            DecodedParamValue live = liveParams != null ? liveParams.get(p.name()) : null;

            if (!promptTokens.isEmpty()) {
                int kwHits = countPromptMatches(promptTokens, p, label);
                score += Math.min(kwHits, 3) * 100;
            }
            if (live != null && live.modifierDriven()) {
                score += 60;
            }
            // Topology-essential controls cited by subtype circuit rules / repair hints always surface
            if (!subGuidance.isEmpty() && subGuidance.contains(p.name().toUpperCase(Locale.ROOT))) {
                score += 45;
            }
            // Prioritize block-specific tone/character controls ahead of universal Level/Pan/BypassMode
            if (p.doc().isBlockSpecific() && !p.universal()) {
                score += 35;
            } else if (!p.universal()) {
                score += 25;
            } else {
                score += 12;
            }
            // Core low-PID parameters break ties naturally ahead of deep expert sliders
            if (p.pid() <= 30) {
                score += 6;
            }
            scored.add(new ScoredParam(p, score));
        }
        scored.sort(Comparator.comparingInt(ScoredParam::score).reversed()
                .thenComparingInt(sp -> sp.param().pid()));
        return scored.stream().map(ScoredParam::param).toList();
    }

    private static List<ParamSpec> rankParamsForTierB(
            List<ParamSpec> activeList,
            Map<String, DecodedParamValue> liveParams
    ) {
        record ScoredParam(ParamSpec param, int score) {}
        List<ScoredParam> scored = new ArrayList<>(activeList.size());
        for (ParamSpec p : activeList) {
            int score = 0;
            DecodedParamValue live = liveParams != null ? liveParams.get(p.name()) : null;
            if (live != null && live.modifierDriven()) {
                score += 80;
            }
            if (p.universal()) {
                score += 50;
            }
            if (p.pid() <= 20) {
                score += 25;
            } else if (p.pid() <= 40) {
                score += 10;
            }
            scored.add(new ScoredParam(p, score));
        }
        scored.sort(Comparator.comparingInt(ScoredParam::score).reversed()
                .thenComparingInt(sp -> sp.param().pid()));
        return scored.stream().map(ScoredParam::param).toList();
    }

    private static int countPromptMatches(Set<String> promptTokens, ParamSpec p, String label) {
        String symTail = p.name().contains("_")
                ? p.name().substring(p.name().indexOf('_') + 1).toLowerCase(Locale.ROOT)
                : p.name().toLowerCase(Locale.ROOT);
        String lowLabel = label.toLowerCase(Locale.ROOT);
        String lowSummary = p.doc().summary().toLowerCase(Locale.ROOT);
        String lowFunc = p.doc().functional().toLowerCase(Locale.ROOT);

        int hits = 0;
        for (String tok : promptTokens) {
            if (symTail.contains(tok) || lowLabel.contains(tok)) {
                hits += 2;
            } else if (lowSummary.contains(tok) || lowFunc.contains(tok)) {
                hits += 1;
            }
        }
        return hits;
    }

    private static void appendRelevantProtips(
            StringBuilder sb,
            BlockSpec b,
            Set<String> promptTokens,
            String lowPrompt
    ) {
        List<ProtipSpec> protips = b.protips();
        if (protips.isEmpty()) {
            return;
        }
        record ScoredTip(ProtipSpec tip, int score, int index) {}
        List<ScoredTip> scored = new ArrayList<>(protips.size());
        boolean anyPositive = false;
        for (int i = 0; i < protips.size(); i++) {
            ProtipSpec pt = protips.get(i);
            int score = 0;
            if (!promptTokens.isEmpty()) {
                String hay = (pt.title() + " " + pt.why() + " " + pt.settings()).toLowerCase(Locale.ROOT);
                for (String tok : promptTokens) {
                    if (hay.contains(tok)) {
                        score += pt.title().toLowerCase(Locale.ROOT).contains(tok) ? 3 : 1;
                    }
                }
            }
            if (!lowPrompt.isBlank() && lowPrompt.contains(pt.title().toLowerCase(Locale.ROOT))) {
                score += 10;
            }
            if (score > 0) {
                anyPositive = true;
            }
            scored.add(new ScoredTip(pt, score, i));
        }
        scored.sort(Comparator.comparingInt(ScoredTip::score).reversed()
                .thenComparingInt(ScoredTip::index));

        int maxTips = anyPositive ? 3 : 2;
        int count = Math.min(scored.size(), maxTips);
        sb.append("  Proven Recipes:\n");
        for (int i = 0; i < count; i++) {
            ProtipSpec pt = scored.get(i).tip();
            sb.append("    * ").append(pt.title());
            if (!pt.settings().isBlank()) {
                sb.append(" [").append(trimNote(pt.settings(), 180)).append(']');
            }
            if (!pt.why().isBlank()) {
                sb.append(" — ").append(trimNote(pt.why(), 150));
            }
            sb.append('\n');
        }
    }

    private static void appendParamLine(
            StringBuilder sb,
            ParamSpec p,
            String label,
            DecodedParamValue live,
            boolean includeRichProse,
            boolean includeCompactSummary,
            boolean includeEnumGuide,
            boolean includeEnumOptionList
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
            if (includeEnumOptionList) {
                sb.append("enum options=[");
                int limit = Math.min(p.options().size(), 14);
                for (int i = 0; i < limit; i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append('"').append(p.options().get(i).strip()).append('"');
                }
                if (p.options().size() > limit) {
                    if (p.name().contains("TEMPO")) {
                        sb.append(", ... \"1/8 TRIP\", \"1/8\", \"1/8 DOT\", \"1/4 TRIP\", \"1/4\", \"1/4 DOT\", \"1/2\"");
                    } else {
                        sb.append(", ... ").append(p.options().size()).append(" total");
                    }
                }
                sb.append(']');
            } else {
                sb.append("enum (").append(p.options().size()).append(" options)");
            }
        } else {
            sb.append(p.type()).append(" [").append(fmtBound(p.min())).append("..").append(fmtBound(p.max()));
            if (!p.unit().isBlank()) {
                sb.append(' ').append(p.unit());
            }
            sb.append(']');
        }
        if (includeRichProse && p.doc().hasProse()) {
            String note = !p.doc().functional().isBlank() ? p.doc().functional() : p.doc().summary();
            if (!note.isBlank()) {
                sb.append(" — ").append(trimNote(note, 160));
            }
            if (!p.doc().interdependencies().isBlank()) {
                sb.append(" [Interact: ").append(trimNote(p.doc().interdependencies(), 110)).append(']');
            }
        } else if (includeCompactSummary && p.doc().hasProse()) {
            String note = !p.doc().summary().isBlank() ? p.doc().summary() : p.doc().functional();
            if (!note.isBlank()) {
                sb.append(" — ").append(trimNote(note, 75));
            }
        }
        sb.append('\n');

        if (includeEnumGuide
                && p.isEnum()
                && !p.name().contains("TEMPO")
                && p.options().size() >= 2
                && p.options().size() <= MAX_ENUM_GUIDE_OPTIONS
                && !p.doc().enumValues().isEmpty()) {
            String guide = formatCompactEnumGuide(p);
            if (!guide.isEmpty()) {
                sb.append("      Options guide: ").append(guide).append('\n');
            }
        }
    }

    private static String formatCompactEnumGuide(ParamSpec p) {
        StringBuilder g = new StringBuilder(224);
        int added = 0;
        for (String rawOpt : p.options()) {
            String opt = rawOpt.strip();
            if (opt.isEmpty()) {
                continue;
            }
            String desc = p.doc().enumDocFor(opt);
            if (desc.isBlank()) {
                continue;
            }
            String item = opt + "=" + trimNote(desc, 56);
            if (added > 0 && g.length() + item.length() + 2 > 210) {
                break;
            }
            if (added > 0) {
                g.append("; ");
            }
            g.append(item);
            added++;
            if (added >= 5) {
                break;
            }
        }
        return g.toString();
    }

    private static Set<String> extractPromptTokens(String lowPrompt) {
        if (lowPrompt == null || lowPrompt.isBlank()) {
            return Set.of();
        }
        Set<String> tokens = new LinkedHashSet<>();
        for (String chunk : lowPrompt.split("[^a-z0-9+-]+")) {
            if (chunk.length() >= 3 && !STOP_WORDS.contains(chunk)) {
                tokens.add(chunk);
            }
            if (chunk.indexOf('-') >= 0) {
                for (String sub : chunk.split("-+")) {
                    if (sub.length() >= 3 && !STOP_WORDS.contains(sub)) {
                        tokens.add(sub);
                    }
                }
            }
        }
        return tokens;
    }

    private static boolean containsKeyword(String lowPrompt, String keyword) {
        if (lowPrompt.isBlank() || keyword.isBlank()) {
            return false;
        }
        if (keyword.length() <= 3 && !keyword.contains(" ")) {
            // Short tokens like "nam", "mux", "ir ", "rat" must match on word boundaries to avoid false hits
            String padded = " " + lowPrompt.replaceAll("[^a-z0-9.+]+", " ") + " ";
            return padded.contains(" " + keyword.strip() + " ");
        }
        return lowPrompt.contains(keyword);
    }

    private static String detectMentionedSubtype(BlockSpec b, String lowPrompt) {
        if (lowPrompt.isBlank()) {
            return "";
        }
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
