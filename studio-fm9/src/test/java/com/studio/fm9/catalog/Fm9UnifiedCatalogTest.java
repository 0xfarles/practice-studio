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
import com.studio.fm9.catalog.Fm9UnifiedCatalog.SubtypeSpec;
import com.studio.fm9.catalog.Fm9UnifiedCatalog.TypeResolution;
import com.studio.fm9.planner.Fm9ContextBuilder;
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
}
