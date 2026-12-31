package com.studio.fm9.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.BlockSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ParamSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.ProtipSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.planner.Fm9ContextBuilder;
import com.studio.fm9.planner.Fm9PlanCodec.InspectRequest;
import com.studio.fm9.sysex.Fm9DeviceClient;
import com.studio.fm9.sysex.SimFm9MidiTransport;

class Fm9UnifiedCatalogTest {

    @Test
    void loadsCompiledFw13CatalogUnder200msWithFullBlockAndPidCoverage() {
        // Warm Jackson classloading once so we measure true catalog parse latency
        Fm9UnifiedCatalog.loadDefault();

        long t0 = System.nanoTime();
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadFresh();
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertTrue(elapsedMs < 200L, "Expected cold load < 200 ms, got " + elapsedMs + " ms");
        assertEquals("13.00", catalog.firmwareVersion());
        assertTrue(catalog.playableBlockCount() >= 36,
                "Expected >= 36 playable blocks, got " + catalog.playableBlockCount());
        assertTrue(catalog.namedActivePidCount() >= 1485,
                "Expected >= 1485 named active pids, got " + catalog.namedActivePidCount());
        assertEquals(32, catalog.modifierEffectIds().size());
        assertEquals(1024, catalog.shuntEffectId());
        assertFalse(catalog.rigCohesionRules().isBlank());

        // MULTITAP: 119/119 named pids including LFO 1/2 Rate, Depth, Type, Tempo, Phase with non-empty options
        BlockSpec multitap = catalog.block("MULTITAP").orElseThrow();
        assertEquals(119, multitap.params().size());
        for (String lfoParam : List.of(
                "MULTITAP_RATE1", "MULTITAP_RATE2",
                "MULTITAP_DEPTH1", "MULTITAP_DEPTH2",
                "MULTITAP_LFOPHASE1", "MULTITAP_LFOPHASE2")) {
            ParamSpec p = catalog.paramSpec("MULTITAP", lfoParam).orElseThrow();
            assertTrue(p.isContinuous(), lfoParam + " must be continuous");
        }
        for (String lfoEnum : List.of(
                "MULTITAP_LFOTYPE1", "MULTITAP_LFOTYPE2",
                "MULTITAP_LFOTEMPO1", "MULTITAP_LFOTEMPO2",
                "MULTITAP_TEMPO1")) {
            ParamSpec p = catalog.paramSpec("MULTITAP", lfoEnum).orElseThrow();
            assertTrue(p.isEnum(), lfoEnum + " must be enum");
            assertFalse(p.options().isEmpty(), lfoEnum + " must carry wire-order options");
        }
        assertEquals(1, catalog.paramSpec("MULTITAP", "MULTITAP_LFOTYPE1").orElseThrow()
                .resolveOptionOrdinal("Triangle"));
        assertTrue(catalog.paramSpec("MULTITAP", "MULTITAP_TEMPO1").orElseThrow()
                .resolveOptionOrdinal("1/8 Dot") > 0);

        // PLEX: 94/94 named pids; COMP: 33/33 named pids; NAMPLAYER: FW 13.00 block present
        assertEquals(94, catalog.block("PLEX").orElseThrow().params().size());
        assertEquals(33, catalog.block("COMP").orElseThrow().params().size());
        assertTrue(catalog.block("NAMPLAYER").isPresent());
        assertTrue(catalog.paramSpec("AMP1", "DISTORT_NFBCOMP").isPresent());
    }

    @Test
    void enforcesSubtypeVisibilityAndCarriesBlockdocsProseAndAmpTopologies() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();

        // 1. Compressor: Studio FF (Classic VCA Compressor) vs Pedal (JFET Pedal Compressor)
        List<ParamSpec> studioFfParams = catalog.activeParams("COMP", "Studio FF");
        Set<String> studioFfNames = studioFfParams.stream().map(ParamSpec::name).collect(Collectors.toSet());
        assertTrue(studioFfNames.contains("COMP_THRESH"));
        assertTrue(studioFfNames.contains("COMP_RATIO"));
        assertFalse(studioFfNames.contains("COMP_SUSTAIN"),
                "Studio FF uses Threshold + Ratio, not Pedal Compression/Sustain");

        List<ParamSpec> pedalParams = catalog.activeParams("COMP", "Pedal");
        Set<String> pedalNames = pedalParams.stream().map(ParamSpec::name).collect(Collectors.toSet());
        assertTrue(pedalNames.contains("COMP_SUSTAIN"), "Pedal compressor must expose Compression (COMP_SUSTAIN)");
        assertFalse(pedalNames.contains("COMP_RATIO"), "Pedal compressor does not expose studio Ratio");

        ParamSpec compAttack = catalog.paramSpec("COMP", "COMP_ATTACK").orElseThrow();
        assertFalse(compAttack.doc().functional().isBlank(), "Expected <functional> prose from blockdocs");
        assertFalse(compAttack.doc().interdependencies().isBlank(), "Expected <interdependencies> prose from blockdocs");

        // 2. Amp: AC-20 12AX7 Treble [CLASS_A_NO_NFB] -> Hi Cut active, Presence & Depth inactive
        List<ParamSpec> ac20Params = catalog.activeParams("AMP1", "AC-20 12AX7 Treble");
        Set<String> ac20Names = ac20Params.stream().map(ParamSpec::name).collect(Collectors.toSet());
        assertTrue(ac20Names.contains("DISTORT_HICUT"));
        assertTrue(ac20Names.contains("DISTORT_PAHICUT"));
        assertFalse(ac20Names.contains("DISTORT_PRESENCE"),
                "AC-20 lacks a negative-feedback Presence loop — must be marked inactive");
        assertFalse(ac20Names.contains("DISTORT_DEPTH"),
                "AC-20 lacks a negative-feedback Depth loop — must be marked inactive");

        SubtypeSpec ac20Sub = catalog.block("AMP1").orElseThrow().findSubtype("AC-20 12AX7 Treble").orElseThrow();
        assertEquals("CLASS_A_NO_NFB", ac20Sub.topology());
        assertTrue(ac20Sub.repairHintFor("DISTORT_PRESENCE").contains("DISTORT_PAHICUT"));

        // 3. Amp: USA IIC+ [MESA_MARK_PRE_TMB_GEQ] -> 5-band Mark Output GEQ pids active
        List<ParamSpec> markParams = catalog.activeParams("AMP1", "USA IIC+");
        Set<String> markNames = markParams.stream().map(ParamSpec::name).collect(Collectors.toSet());
        assertTrue(markNames.containsAll(List.of(
                "DISTORT_EQONOFF", "DISTORT_EQTYPE",
                "DISTORT_EQ1", "DISTORT_EQ2", "DISTORT_EQ3", "DISTORT_EQ4", "DISTORT_EQ5",
                "DISTORT_DRIVE2"
        )));

        // 4. MultiTap set_type resolution across both base algorithm ("Diffusor") and 39 voiced types ("1210")
        TypeResolution diffRes = catalog.resolveType("MULTITAP", "Diffusor").orElseThrow();
        assertEquals(0, diffRes.typePid());
        assertEquals(3, diffRes.ordinal());
        assertNotNull(diffRes.subtypeSpec());

        TypeResolution tc1210 = catalog.resolveType("MULTITAP", "1210").orElseThrow();
        assertEquals(114, tc1210.typePid());
        assertEquals("1210", tc1210.wireOptionName());

        // 5. Factory cab bank roster search
        assertFalse(catalog.cabName(0, 0).isBlank());
        assertFalse(catalog.searchCabs("Double Verb", 5).isEmpty());

        // 6. Delay: Dual Delay exposes independent L/R & cross feedback (DELAY_FEEDL/R/LR/RL) + Time R;
        //    Digital Mono keeps those inactive and exposes mono DELAY_FEED.
        Set<String> dualDelayNames = catalog.activeParams("DELAY", "Dual Delay").stream()
                .map(ParamSpec::name).collect(Collectors.toSet());
        assertTrue(dualDelayNames.containsAll(List.of(
                "DELAY_FEEDL", "DELAY_FEEDR", "DELAY_FEEDLR", "DELAY_FEEDRL", "DELAY_TIMER", "DELAY_TEMPOR")),
                "Dual Delay must expose L/R feedback and Time R controls");
        assertFalse(dualDelayNames.contains("DELAY_FEED"),
                "Dual Delay uses per-side feedback (DELAY_FEEDL/R), not mono DELAY_FEED");

        Set<String> monoDelayNames = catalog.activeParams("DELAY", "Digital Mono").stream()
                .map(ParamSpec::name).collect(Collectors.toSet());
        assertTrue(monoDelayNames.contains("DELAY_FEED"));
        assertFalse(monoDelayNames.contains("DELAY_FEEDL"));
        assertFalse(monoDelayNames.contains("DELAY_FEEDR"));

        // 7. Hyphenated prompt ("dual-delay + parallel quad-diffusor") triggers Tier-2 Dual Delay schema expansion
        FullRigSnapshot simSnap = new Fm9DeviceClient(new SimFm9MidiTransport(catalog), catalog, null).readFullRigSnapshot();
        String sysPrompt = new Fm9ContextBuilder(catalog).buildPlanSystemPrompt(
                simSnap,
                "Build a dual-delay + parallel quad-diffusor ambient rig around AC-20 12AX7 Treble",
                true,
                List.of());
        assertTrue(sysPrompt.contains("DELAY_FEEDL"),
                "Hyphenated 'dual-delay' prompt must expand Dual Delay active params including DELAY_FEEDL");
        assertTrue(sysPrompt.contains("DELAY_FEEDR"),
                "Hyphenated 'dual-delay' prompt must expand Dual Delay active params including DELAY_FEEDR");
    }

    @Test
    void catalogHasZeroFillSentinelsAndFullFw13DocumentationCoverage() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        assertEquals(38, catalog.blocks().size(), "Expected all 38 FM9 FW 13.00 blocks");

        int totalControllable = 0;
        int totalSubtypes = 0;
        int totalProtips = 0;
        for (BlockSpec b : catalog.blocks()) {
            assertFalse(b.overview().isBlank(), b.family() + " must have block-level overview");
            assertFalse(b.overview().contains("__FILL__"), b.family() + " overview must not contain __FILL__");
            assertFalse(b.summary().contains("__FILL__"), b.family() + " summary must not contain __FILL__");
            assertFalse(b.protips().isEmpty(), b.family() + " must carry structured protips");

            for (ProtipSpec pt : b.protips()) {
                totalProtips++;
                assertFalse(pt.title().isBlank(), b.family() + " protip title must be non-blank");
                assertFalse(pt.settings().isBlank(), b.family() + " protip settings must be non-blank");
                assertFalse(pt.why().isBlank(), b.family() + " protip why must be non-blank");
                assertFalse(pt.title().contains("__FILL__") || pt.settings().contains("__FILL__")
                        || pt.why().contains("__FILL__"), b.family() + " protip must not contain __FILL__");
            }

            for (SubtypeSpec s : b.subtypes()) {
                totalSubtypes++;
                assertFalse(s.summary().isBlank(), b.family() + " subtype " + s.name() + " missing summary");
                assertFalse(s.summary().contains("__FILL__"),
                        b.family() + " subtype " + s.name() + " summary contains __FILL__");
                assertFalse(s.circuitNotes().contains("__FILL__"),
                        b.family() + " subtype " + s.name() + " circuitNotes contains __FILL__");
            }

            for (ParamSpec p : b.params()) {
                assertFalse(p.doc().summary().contains("__FILL__"), p.name() + " summary contains __FILL__");
                assertFalse(p.doc().functional().contains("__FILL__"), p.name() + " functional contains __FILL__");
                assertFalse(p.doc().interdependencies().contains("__FILL__"),
                        p.name() + " interdependencies contains __FILL__");
                assertFalse(p.doc().overview().contains("__FILL__"), p.name() + " overview contains __FILL__");
                for (var e : p.doc().enumValues().entrySet()) {
                    assertFalse(e.getKey().contains("__FILL__") || e.getValue().contains("__FILL__"),
                            p.name() + " enumValues contains __FILL__");
                }
                if (!p.hidden() && !p.name().endsWith("_BYPASS") && !p.name().endsWith("_SCENEIGNORE")) {
                    totalControllable++;
                    assertTrue(p.doc().hasProse(),
                            b.family() + "." + p.name() + " (pid=" + p.pid() + ") must have documentation prose");
                }
            }
        }
        assertTrue(totalControllable >= 1458, "Expected >= 1458 controllable params, got " + totalControllable);
        assertTrue(totalSubtypes >= 823, "Expected >= 823 documented subtypes, got " + totalSubtypes);
        assertTrue(totalProtips >= 200, "Expected >= 200 structured protips, got " + totalProtips);

        // Verify wire-metadata collision fixes
        assertEquals("Time", catalog.paramSpec("MEGATAP", "MEGATAP_TIME").orElseThrow().displayLabel());
        assertEquals("Feedback", catalog.paramSpec("MEGATAP", "MEGATAP_FEEDBACK").orElseThrow().displayLabel());
        assertEquals("Level", catalog.paramSpec("MEGATAP", "MEGATAP_LEVEL").orElseThrow().displayLabel());
        assertEquals("", catalog.paramSpec("INPUT", "INPUT_RATIO").orElseThrow().unit());

        // Verify recovered XML-to-PID joins & new FW 13.00 native docs are block-specific (not universal fallback)
        for (String[] pair : List.of(
                new String[]{"MULTICOMP", "MULTICOMP_THRESH1"},
                new String[]{"MULTICOMP", "MULTICOMP_THRESH2"},
                new String[]{"MULTICOMP", "MULTICOMP_THRESH3"},
                new String[]{"SYNTH", "SYNTH_TYPE1"},
                new String[]{"SYNTH", "SYNTH_TYPE2"},
                new String[]{"SYNTH", "SYNTH_TYPE3"},
                new String[]{"GEQ", "GEQ_GAIN1"},
                new String[]{"GEQ", "GEQ_GAIN10"},
                new String[]{"DRIVE", "FUZZ_MIDFREQ"},
                new String[]{"ROTARY", "ROTARY_HFDEPTH"},
                new String[]{"FORMANT", "FORMANT_F2"},
                new String[]{"ENHANCER", "ENHANCER_PANL"},
                new String[]{"RINGMOD", "RINGMOD_COARSE"},
                new String[]{"AMP", "DISTORT_NFBCOMP"},
                new String[]{"AMP", "DISTORT_PAHICUT"},
                new String[]{"NAMPLAYER", "NAMPLAYER_TONETYPE"}
        )) {
            ParamSpec p = catalog.paramSpec(pair[0], pair[1]).orElseThrow();
            assertTrue(p.doc().isBlockSpecific(),
                    pair[0] + "." + pair[1] + " must carry block-specific (non-universal-fallback) docs");
        }
    }

    @Test
    void contextBuilderAppliesThreeTierRelevanceDrivenUploading() {
        Fm9UnifiedCatalog catalog = Fm9UnifiedCatalog.loadDefault();
        FullRigSnapshot simSnap = new Fm9DeviceClient(new SimFm9MidiTransport(catalog), catalog, null)
                .readFullRigSnapshot();
        Fm9ContextBuilder builder = new Fm9ContextBuilder(catalog);

        String prompt = builder.buildPlanSystemPrompt(
                simSnap,
                "Tame bright fizz on my AC-20 with spongy sag, dial a parallel Quad Diffusor wash, and add a Leslie rotary",
                false,
                List.of());

        int tierAIdx = prompt.indexOf("=== TIER A: FOCUSED ON-GRID BLOCKS");
        int tierBIdx = prompt.indexOf("=== TIER B: BACKGROUND ON-GRID BLOCKS");
        int expIdx = prompt.indexOf("=== TIER A (EXPANSIONS):");
        assertTrue(tierAIdx > 0 && tierBIdx > tierAIdx && expIdx > tierBIdx,
                "Prompt must contain ordered Tier A, Tier B, and Tier A Expansion sections");

        String tierASection = prompt.substring(tierAIdx, tierBIdx);
        String tierBSection = prompt.substring(tierBIdx, expIdx);
        String expSection = prompt.substring(expIdx);

        // Tier A focused on-grid AMP & MULTITAP get full overview, relevance-ranked high-PID controls, enum guides & recipes
        assertTrue(tierASection.contains("[AMP 1]"), "AMP 1 must be in Tier A");
        assertTrue(tierASection.contains("[MULTITAP 1]"), "On-grid MULTITAP 1 must be promoted into Tier A");
        assertTrue(tierASection.contains("Overview:"), "Tier A blocks must include block overview");
        assertTrue(tierASection.contains("DISTORT_PAHICUT"),
                "High-PID DISTORT_PAHICUT (pid=139) must be promoted into Tier A on AC-20");
        assertTrue(tierASection.contains("DISTORT_HICUT"),
                "High-PID DISTORT_HICUT (pid=89) must be promoted into Tier A for fizz prompt");
        assertTrue(tierASection.contains("DISTORT_SUPPLYSAG"),
                "DISTORT_SUPPLYSAG must be promoted into Tier A for spongy sag prompt");
        assertTrue(tierASection.contains("Options guide:"), "Tier A must emit compact enum option guides");
        assertTrue(tierASection.contains("Proven Recipes:"), "Tier A must emit prompt-matched proven recipes");

        // Tier B untouched on-grid blocks stay compact (no overview, no recipes, no enum guides)
        assertTrue(tierBSection.contains("[COMP 1]") && tierBSection.contains("[DELAY 1]")
                && tierBSection.contains("[REVERB 1]"), "Untouched on-grid blocks belong in Tier B");
        assertFalse(tierBSection.contains("Overview:"), "Tier B must not emit block overviews");
        assertFalse(tierBSection.contains("Proven Recipes:"), "Tier B must not emit proven recipes");
        assertFalse(tierBSection.contains("Options guide:"), "Tier B must not emit enum option guides");

        // Tier A expansions cover target-subtype expansion for on-grid MULTITAP and full off-grid expansion for ROTARY
        assertTrue(expSection.contains("[SCHEMA REFERENCE: MULTITAP (ON GRID)]"),
                "On-grid MULTITAP must expand target Quad Diffusor subtype schema");
        assertTrue(expSection.contains("Quad Diffusor"), "MULTITAP expansion must target Quad Diffusor subtype");
        assertTrue(expSection.contains("[SCHEMA REFERENCE: ROTARY (OFF GRID"),
                "Off-grid ROTARY must be expanded in Tier A Expansions");
        assertTrue(expSection.contains("Overview:"), "Off-grid Tier A expansion must include block overview");
        assertTrue(expSection.contains("Options guide:"), "Off-grid Tier A expansion must include enum option guides");
        assertTrue(expSection.contains("Proven Recipes:"), "Off-grid Tier A expansion must include proven recipes");

        // Tier C unmentioned off-grid blocks spend zero upfront tokens
        assertFalse(prompt.contains("[SCHEMA REFERENCE: WAH"), "Unmentioned WAH must stay in Tier C (0 tokens)");
        assertFalse(prompt.contains("[SCHEMA REFERENCE: SYNTH"), "Unmentioned SYNTH must stay in Tier C (0 tokens)");
        assertFalse(prompt.contains("[SCHEMA REFERENCE: NAMPLAYER"),
                "Unmentioned NAMPLAYER must stay in Tier C (0 tokens)");
        assertTrue(prompt.length() < 60_000,
                "Expected compact 3-block Tier-A prompt (< 60 KB), got " + prompt.length() + " chars");

        // Single-block surgical prompt stays even tighter (~33 KB)
        String surgicalPrompt = builder.buildPlanSystemPrompt(
                simSnap,
                "Make my AC-20 warmer and less fizzy",
                false,
                List.of());
        assertTrue(surgicalPrompt.length() < 40_000,
                "Expected tight 1-block surgical prompt (< 40 KB), got " + surgicalPrompt.length() + " chars");

        // Pass-2 inspect_requests promotes an off-grid Tier C block cleanly into Tier A
        String inspectPrompt = builder.buildPlanSystemPrompt(
                simSnap,
                "Add a classic funk wah before the amp",
                false,
                List.of(new InspectRequest("WAH", "Clyde")));
        assertTrue(inspectPrompt.contains("[SCHEMA REFERENCE: WAH (OFF GRID"),
                "inspect_requests must promote WAH into Tier A expansion");
        assertTrue(inspectPrompt.contains("Subtype \"Clyde\" Profile:"),
                "inspect_requests must expand requested Clyde subtype profile");
        assertTrue(inspectPrompt.contains("Proven Recipes:"),
                "inspect_requests WAH expansion must include Proven Recipes");
    }
}
