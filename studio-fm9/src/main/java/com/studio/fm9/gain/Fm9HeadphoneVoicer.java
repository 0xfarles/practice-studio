package com.studio.fm9.gain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.studio.fm9.Fm9Models.Fm9Action;
import com.studio.fm9.Fm9Models.Fm9PlanBaseline;
import com.studio.fm9.Fm9Models.Fm9PlanProposal;
import com.studio.fm9.Fm9RigApi.DecodedParamValue;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.Fm9RigApi.RigBlockSnapshot;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;
import com.studio.fm9.planner.Fm9PlanCodec.ParsedPlanSpec;
import com.studio.fm9.planner.Fm9PlanCodec.RawActionItem;
import com.studio.fm9.planner.Fm9PlanValidator;
import com.studio.fm9.planner.Fm9PlanValidator.ValidatedPlan;

/**
 * Zero-LLM deterministic headphone cab voicer for Fractal FM9 (FW 13.00).
 *
 * <p>Applies gentle, repeatable headphone-friendly voicing to active {@code CAB} blocks
 * (works identically on both {@code LEGACY} and {@code DYNA-CAB} subtypes):
 * <ul>
 *   <li>Room ambience ({@code CABINET_ROOMMIX = 16%}, {@code CABINET_ROOMSIZE = 10 m},
 *       {@code CABINET_ROOMSHAPE = "ROOM"}, {@code CABINET_DIFFUSION = 50%}) when currently dry (&lt; 12%)</li>
 *   <li>Subtle open-room air ({@code CABINET_AIR = 8%}, {@code CABINET_AIRFREQ = 3000 Hz}) when &lt; 5%</li>
 *   <li>Ear-friendly top/bottom cuts: pulls {@code CABINET_HICUT} to {@code 6500 Hz} only if brighter than
 *       {@code 6800 Hz}, and lifts {@code CABINET_LOCUT} to {@code 80 Hz} only if below {@code 75 Hz}</li>
 * </ul>
 * Never overwrites modifier-driven parameters and validates every change through
 * {@link Fm9PlanValidator} so hardware writes auto-arm {@code Undo} and verify {@code 0x1F} readback.
 */
public final class Fm9HeadphoneVoicer {

    public static final double TARGET_ROOM_MIX_PCT = 16.0;
    public static final double MIN_EXISTING_ROOM_MIX_PCT = 12.0;
    public static final double TARGET_ROOM_SIZE_M = 10.0;
    public static final String TARGET_ROOM_SHAPE = "ROOM";
    public static final double TARGET_DIFFUSION_PCT = 50.0;
    public static final double TARGET_AIR_PCT = 8.0;
    public static final double MIN_EXISTING_AIR_PCT = 5.0;
    public static final double TARGET_AIR_FREQ_HZ = 3000.0;
    public static final double TARGET_HICUT_HZ = 6500.0;
    public static final double MAX_EXISTING_HICUT_HZ = 6800.0;
    public static final double TARGET_LOCUT_HZ = 80.0;
    public static final double MIN_EXISTING_LOCUT_HZ = 75.0;

    private Fm9HeadphoneVoicer() {
    }

    public static Fm9PlanProposal buildProposal(FullRigSnapshot rig, Fm9UnifiedCatalog catalog) {
        if (rig == null || !rig.connected()) {
            return new Fm9PlanProposal(false, "", "", false, null, List.of(), List.of(), "[]",
                    "FM9 is unplugged — connect your FM9 to apply headphone voicing.");
        }
        List<RigBlockSnapshot> activeCabs = rig.blocks().stream()
                .filter(b -> "CAB".equals(b.family()) && !b.bypassed())
                .toList();
        if (activeCabs.isEmpty()) {
            return new Fm9PlanProposal(false, "", "", false, rig.presetNumber(), List.of(), List.of(), "[]",
                    "No engaged CAB block found on the current grid — nothing to voice for headphones.");
        }

        List<RawActionItem> items = new ArrayList<>();
        List<String> changeNotes = new ArrayList<>();

        for (RigBlockSnapshot cab : activeCabs) {
            int inst = Math.max(1, cab.instance());
            String cabLabel = "CAB " + inst;

            DecodedParamValue roomMix = cab.params().get("CABINET_ROOMMIX");
            if (isEditable(roomMix) && roomMix.numericValue() < MIN_EXISTING_ROOM_MIX_PCT) {
                items.add(paramItem(inst, "CABINET_ROOMMIX", TARGET_ROOM_MIX_PCT,
                        "Add subtle headphone room ambience"));
                DecodedParamValue roomSize = cab.params().get("CABINET_ROOMSIZE");
                if (isEditable(roomSize)) {
                    items.add(paramItem(inst, "CABINET_ROOMSIZE", TARGET_ROOM_SIZE_M,
                            "Natural studio room size for headphones"));
                }
                DecodedParamValue roomShape = cab.params().get("CABINET_ROOMSHAPE");
                if (isEditable(roomShape)) {
                    items.add(enumItem(inst, "CABINET_ROOMSHAPE", TARGET_ROOM_SHAPE,
                            "Tight natural room reflection shape"));
                }
                DecodedParamValue diff = cab.params().get("CABINET_DIFFUSION");
                if (isEditable(diff)) {
                    items.add(paramItem(inst, "CABINET_DIFFUSION", TARGET_DIFFUSION_PCT,
                            "Smooth room reflection diffusion"));
                }
                changeNotes.add(cabLabel + " Room 16% (10m ROOM)");
            }

            DecodedParamValue air = cab.params().get("CABINET_AIR");
            if (isEditable(air) && air.numericValue() < MIN_EXISTING_AIR_PCT) {
                items.add(paramItem(inst, "CABINET_AIR", TARGET_AIR_PCT,
                        "Subtle open-room air for close-mic headphone clarity"));
                DecodedParamValue airFreq = cab.params().get("CABINET_AIRFREQ");
                if (isEditable(airFreq)) {
                    items.add(paramItem(inst, "CABINET_AIRFREQ", TARGET_AIR_FREQ_HZ,
                            "Warm headphone air crossover"));
                }
                changeNotes.add(cabLabel + " Air 8%");
            }

            DecodedParamValue hiCut = cab.params().get("CABINET_HICUT");
            if (isEditable(hiCut) && hiCut.numericValue() > MAX_EXISTING_HICUT_HZ) {
                items.add(paramItem(inst, "CABINET_HICUT", TARGET_HICUT_HZ,
                        "Tame close-ear headphone top-end fizz"));
                changeNotes.add(String.format(Locale.ROOT, "%s HiCut %.0f→%.0f Hz",
                        cabLabel, hiCut.numericValue(), TARGET_HICUT_HZ));
            }

            DecodedParamValue loCut = cab.params().get("CABINET_LOCUT");
            if (isEditable(loCut) && loCut.numericValue() < MIN_EXISTING_LOCUT_HZ) {
                items.add(paramItem(inst, "CABINET_LOCUT", TARGET_LOCUT_HZ,
                        "Clean sub-bass boom on headphones"));
                changeNotes.add(String.format(Locale.ROOT, "%s LoCut %.0f→%.0f Hz",
                        cabLabel, loCut.numericValue(), TARGET_LOCUT_HZ));
            }
        }

        if (items.isEmpty()) {
            return new Fm9PlanProposal(false, "", "", false, rig.presetNumber(), List.of(), List.of(), "[]",
                    "CAB is already headphone-voiced (Room ≥ 12%, Air ≥ 5%, Cuts in range) — nothing to change.");
        }

        String summary = "Headphone Cab Voicing (" + String.join(", ", changeNotes) + ")";
        String rawJson = "[]";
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
                sha256Short(summary + ":" + validated.actions().size()),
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

    private static boolean isEditable(DecodedParamValue v) {
        return v != null && v.activeOnSubtype() && !v.modifierDriven();
    }

    private static RawActionItem paramItem(int instance, String param, double value, String reason) {
        return new RawActionItem(
                "set_param", "CAB", instance, param, value,
                "", "", null, "", null, null, "", reason, "",
                "", "", null, null, null);
    }

    private static RawActionItem enumItem(int instance, String param, String option, String reason) {
        return new RawActionItem(
                "set_enum", "CAB", instance, param, null,
                option, "", null, "", null, null, "", reason, "",
                "", "", null, null, null);
    }

    private static String sha256Short(String text) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(dig).substring(0, 12);
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
