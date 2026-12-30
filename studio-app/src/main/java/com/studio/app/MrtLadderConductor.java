package com.studio.app;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mrt3.control.api.MrtDriver;
import com.mrt3.control.glide.GlideEngine;
import com.mrt3.control.model.MrtReply;
import com.mrt3.control.model.MrtRole;
import com.mrt3.control.model.MrtState;
import com.mrt3.control.preset.LadderRung;
import com.mrt3.control.preset.PresetLadder;
import com.studio.events.DeliveryMode;
import com.studio.events.JamSectionSummary;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.events.StudioSessionGate;
import com.studio.harmonic.HarmonicBridgeService;
import com.studio.harmonic.StudioHarmonicCoordinator;

/**
 * Event-bus bridge synchronizing ChordPulse section choreography with MRT3
 * {@code Accomp Only} Prompt Ladders via {@link GlideEngine#jumpToRung(int)}.
 *
 * <p>Implements the empirically validated dual-timescale choreography:
 * <ul>
 *   <li>When {@code Pre-Swell on Queue} is ON, queueing the next section immediately
 *       triggers {@link GlideEngine#jumpToRung(int)} so MRT3's drummer and keys swell
 *       organically over the remaining 1–2 bars before ChordPulse flips chords on Beat 1.</li>
 *   <li>When {@code Pre-Swell on Queue} is OFF (or on immediate section cut), the rung
 *       fires on {@link StudioEvent.SectionChangedEvent} at Beat 1.</li>
 * </ul>
 *
 * <p>Also generates the live studio context injected into the conversational
 * Jam Architect so the LLM knows the exact active MRT3 model and ladder rungs.
 */
public final class MrtLadderConductor implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(MrtLadderConductor.class);

    private final GlideEngine glideEngine;
    private final MrtDriver mrtDriver;
    private final StudioSessionGate sessionGate;
    private final List<AutoCloseable> subscriptions;

    public MrtLadderConductor(
            GlideEngine glideEngine,
            MrtDriver mrtDriver,
            StudioEventBus bus
    ) {
        this(glideEngine, mrtDriver, bus, null);
    }

    public MrtLadderConductor(
            GlideEngine glideEngine,
            MrtDriver mrtDriver,
            StudioEventBus bus,
            StudioSessionGate sessionGate
    ) {
        this.glideEngine = Objects.requireNonNull(glideEngine, "glideEngine");
        this.mrtDriver = mrtDriver;
        this.sessionGate = sessionGate;
        Objects.requireNonNull(bus, "bus");

        this.subscriptions = List.of(
                bus.subscribe(StudioEvent.SectionQueuedEvent.class, DeliveryMode.EDT_ORDERED, this::onSectionQueued),
                bus.subscribe(StudioEvent.SectionChangedEvent.class, DeliveryMode.EDT_ORDERED, this::onSectionChanged)
        );
    }

    private void onSectionQueued(StudioEvent.SectionQueuedEvent ev) {
        if (sessionGate != null && sessionGate.restoring()) {
            return;
        }
        if (!ev.preSwellEnabled() || ev.queuedSection() == null) {
            return;
        }
        int idx = applySectionRung(ev.queuedSection());
        if (idx >= 0) {
            LOG.info("Pre-swell fired rung #{} for queued section '{}'", idx + 1, ev.queuedSection().label());
        }
    }

    private void onSectionChanged(StudioEvent.SectionChangedEvent ev) {
        if (sessionGate != null && sessionGate.restoring()) {
            return;
        }
        if (ev.preSwellAlreadyFired() || ev.activeSection() == null) {
            return;
        }
        int idx = applySectionRung(ev.activeSection());
        if (idx >= 0) {
            LOG.info("Beat-1 ladder switch fired rung #{} for section '{}'", idx + 1, ev.activeSection().label());
        }
    }

    public GlideEngine glideEngine() {
        return glideEngine;
    }

    /** Aligns {@link GlideEngine}'s active preset/step without dispatching a prompt to Hello A2A. */
    public void markActivePresetWithoutDispatch(String presetId) {
        glideEngine.markActivePreset(presetId);
    }

    /**
     * Resolves and triggers the section's paired rung on the active {@link PresetLadder}.
     * Returns the 0-based rung index dispatched, or {@code -1} when unbound or no ladder loaded.
     */
    public int applySectionRung(JamSectionSummary section) {
        if (section == null) {
            return -1;
        }
        PresetLadder ladder = glideEngine.ladder();
        int idx = resolveRungIndex(ladder, section.recommendedRung(), section.recommendedEnergy());
        if (idx >= 0) {
            glideEngine.jumpToRung(idx, "conductor");
        }
        return idx;
    }

    /**
     * Explicit single-decision rung push at the end of a profile restore when the profile
     * has no saved preset or text prompt (Q2.2 invariant 2). Clears any stale active preset
     * first so restoring a saved section never initiates a multi-second stepping-stone walk.
     */
    public int applySectionRungForRestore(JamSectionSummary section) {
        if (section == null) {
            return -1;
        }
        PresetLadder ladder = glideEngine.ladder();
        int idx = resolveRungIndex(ladder, section.recommendedRung(), section.recommendedEnergy());
        if (idx >= 0) {
            glideEngine.markActivePreset("");
            glideEngine.jumpToRung(idx, "restore");
        }
        return idx;
    }

    /**
     * Deterministic 5-tier cross-ladder rung resolver:
     * <ol>
     *   <li>Exact {@code presetId} match (case-insensitive)</li>
     *   <li>Exact semantic {@code id} match ({@code quiet}, {@code groove}, {@code build}, {@code peak})</li>
     *   <li>Exact artistic {@code label} match (e.g. {@code Clav}, {@code Funk}, {@code Disco}, {@code Trance})</li>
     *   <li>1-based numeric index ({@code "1".."8"})</li>
     *   <li>Cross-ladder {@code recommendedEnergy} nearest-rung fallback</li>
     * </ol>
     */
    public static int resolveRungIndex(PresetLadder ladder, String recommendedRung, Double recommendedEnergy) {
        if (ladder == null || ladder.rungs().isEmpty()) {
            return -1;
        }
        List<LadderRung> rungs = ladder.rungs();
        String rec = recommendedRung == null ? "" : recommendedRung.strip();

        if (!rec.isEmpty()) {
            // Tier 1: exact presetId
            for (int i = 0; i < rungs.size(); i++) {
                if (rungs.get(i).presetId().equalsIgnoreCase(rec)) {
                    return i;
                }
            }
            // Tier 2: exact semantic id
            for (int i = 0; i < rungs.size(); i++) {
                if (rungs.get(i).id().equalsIgnoreCase(rec)) {
                    return i;
                }
            }
            // Tier 3: exact artistic label
            for (int i = 0; i < rungs.size(); i++) {
                if (rungs.get(i).label().equalsIgnoreCase(rec)) {
                    return i;
                }
            }
            // Tier 4: 1-based numeric index
            if (rec.matches("\\d+")) {
                try {
                    int oneBased = Integer.parseInt(rec);
                    if (oneBased >= 1) {
                        return Math.clamp(oneBased - 1, 0, rungs.size() - 1);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        // Tier 5: cross-ladder energy fallback
        if (recommendedEnergy != null && Double.isFinite(recommendedEnergy)) {
            return ladder.nearestRungIndex(recommendedEnergy);
        }
        return -1;
    }

    /** Formats a human-readable rung tag for UI section pills (e.g. {@code Clav} or {@code groove}). */
    public String rungDisplayTag(JamSectionSummary section) {
        if (section == null) {
            return "";
        }
        PresetLadder ladder = glideEngine.ladder();
        int idx = resolveRungIndex(ladder, section.recommendedRung(), section.recommendedEnergy());
        if (idx >= 0 && ladder != null && idx < ladder.rungs().size()) {
            return ladder.rungs().get(idx).label();
        }
        if (section.recommendedRung() != null && !section.recommendedRung().isBlank()) {
            return section.recommendedRung().strip();
        }
        return "";
    }

    /** Builds fresh live studio context reflecting either Real Loops (with live BPM mode) or ChordPulse. */
    public String buildStudioContext(StudioHarmonicCoordinator coordinator) {
        return buildStudioContext(coordinator, null);
    }

    public String buildStudioContext(
            StudioHarmonicCoordinator coordinator,
            RealLoopsTempoConductor tempoConductor
    ) {
        if (coordinator == null) {
            return buildStudioContext((HarmonicBridgeService) null);
        }
        if (!coordinator.isRealLoopsActive()) {
            return buildStudioContext(coordinator.chordPulse());
        }
        StringBuilder sb = new StringBuilder();
        sb.append("LIVE STUDIO CONTEXT:\n");
        sb.append("- Active Harmonic Engine: Real Loops (48 kHz demixed studio guitar/keys stems feeding Hello A2A ")
                .append("while MRT3 improvises live bass, drums, and complementary keys). ")
                .append("Note: pressing Build Sections switches cleanly back to ChordPulse Ghost Anchor mode.\n");
        appendMrtAndLadderContext(sb);
        String bpmModeStr = tempoConductor != null ? tempoConductor.mode().displayLabel() : "Locked";
        sb.append(String.format(
                "- Current Real Loop Tempo: %.1f BPM (native %.1f BPM, Mode: %s) | Stem Mix: %s | Pre-Swell on Queue: %s\n",
                coordinator.realLoopsActiveBpm(),
                coordinator.realLoopsNativeBpm(),
                bpmModeStr,
                coordinator.realLooper().stemMixMode().displayLabel(),
                coordinator.isPreSwellOnQueue() ? "ON" : "OFF"));
        List<JamSectionSummary> sections = coordinator.arrangementSummaries();
        if (!sections.isEmpty()) {
            sb.append("- Currently Loaded Real Loop Track: \"").append(coordinator.arrangementTitle()).append("\"\n");
            for (int i = 0; i < sections.size(); i++) {
                JamSectionSummary s = sections.get(i);
                sb.append(String.format("    %d. %s (%s %s, %d bars, chords: %s",
                        i + 1, s.label(), s.keyLabel(), s.modeLabel(), s.bars(), s.chordSummary()));
                if (!s.recommendedRung().isBlank()) {
                    sb.append(", rung=").append(s.recommendedRung());
                }
                sb.append(")\n");
            }
        }
        return sb.toString();
    }

    /**
     * Builds fresh live studio context for the Jam Architect system prompts on each turn
     * (active MRT3 model, active Accomp-Only ladder rungs, tempo, Ghost Anchor, Pre-Swell,
     * and currently loaded sections).
     */
    public String buildStudioContext(HarmonicBridgeService harmonicService) {
        StringBuilder sb = new StringBuilder();
        sb.append("LIVE STUDIO CONTEXT:\n");
        sb.append("- Performance Mode: ChordPulse runs in Ghost Anchor (Chords-Only: drums muted, bass muted) ")
                .append("feeding Hello A2A's live audio input alongside electric guitar. MRT3 improvises live ")
                .append("drums, bass, and keys!\n");
        sb.append("- Harmony switches from ChordPulse lock on Beat 1 (< 0.5 s).\n");
        sb.append("- Intensity changes from MRT3 Accomp-Only Prompt Ladders swell organically over 4-10 s (1-2 bars), ")
                .append("so Pre-Swell on Queue fires the next section's ladder rung ahead of the chord flip.\n");
        sb.append("- Avoid recommending MRT3 text prompts for fine-tuned Goose/Spafford models; pair sections ")
                .append("with rungs from the active Accomp-Only ladder below instead.\n");

        appendMrtAndLadderContext(sb);

        if (harmonicService != null) {
            sb.append(String.format("- Current Studio Tempo: %d BPM | Ghost Anchor: %s | Pre-Swell on Queue: %s\n",
                    harmonicService.currentBpm(),
                    harmonicService.isGhostAnchorEnabled() ? "ON" : "OFF",
                    harmonicService.isPreSwellOnQueue() ? "ON" : "OFF"));
            List<JamSectionSummary> sections = harmonicService.arrangementSummaries();
            if (!sections.isEmpty()) {
                sb.append("- Currently Loaded Arrangement: \"").append(harmonicService.arrangementTitle()).append("\"\n");
                for (int i = 0; i < sections.size(); i++) {
                    JamSectionSummary s = sections.get(i);
                    sb.append(String.format("    %d. %s (%s %s, %d bars, chords: %s",
                            i + 1, s.label(), s.keyLabel(), s.modeLabel(), s.bars(), s.chordSummary()));
                    if (!s.recommendedRung().isBlank()) {
                        sb.append(", rung=").append(s.recommendedRung());
                    }
                    sb.append(")\n");
                }
            }
        }
        return sb.toString();
    }

    private void appendMrtAndLadderContext(StringBuilder sb) {
        MrtReply latest = mrtDriver != null ? mrtDriver.latestReply() : null;
        MrtState state = latest != null ? latest.state() : null;
        if (state != null) {
            String model = state.model().isBlank() ? "(unknown)" : state.model();
            String roles = state.roles().isEmpty()
                    ? "(default)"
                    : state.roles().stream().map(MrtRole::wireName).sorted().collect(Collectors.joining(", "));
            sb.append("- Active MRT3 Model: ").append(model)
                    .append(" (connected=").append(latest.ok())
                    .append(", playing=").append(state.playing())
                    .append(", roles=[").append(roles).append("])\n");
        } else {
            sb.append("- Active MRT3 Model: (not yet polled)\n");
        }

        PresetLadder ladder = glideEngine.ladder();
        if (ladder != null && !ladder.rungs().isEmpty()) {
            sb.append("- Active Prompt Ladder: \"").append(ladder.title()).append("\"");
            if (!ladder.description().isBlank()) {
                sb.append(" — ").append(ladder.description());
            }
            sb.append("\n  Rungs:\n");
            List<LadderRung> rungs = ladder.rungs();
            for (int i = 0; i < rungs.size(); i++) {
                LadderRung r = rungs.get(i);
                sb.append(String.format("    %d. id=\"%s\" | label=\"%s\"", i + 1, r.id(), r.label()));
                if (!r.subtitle().isBlank()) {
                    sb.append(" | subtitle=\"").append(r.subtitle()).append("\"");
                }
                sb.append(String.format(" | energy=%.2f\n", r.energy()));
            }
        } else {
            sb.append("- Active Prompt Ladder: (none loaded; use canonical rung ids quiet/groove/build/peak with recommendedEnergy 0.15..0.95)\n");
        }
    }

    @Override
    public void close() {
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
    }
}
