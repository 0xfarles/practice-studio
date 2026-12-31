package com.studio.app;

import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.javabot.ai.ChatRequest;
import com.javabot.ai.ChatResponse;
import com.javabot.ai.LlmCapabilities;
import com.javabot.ai.LlmClient;

/**
 * Deterministic offline {@link LlmClient} used in {@code --fake-all} simulator mode
 * so both conversational {@code Chat} ({@code jsonOnly=false}) and structured
 * {@code Build Sections} ({@code jsonOnly=true}) work end-to-end without API keys.
 */
public final class DemoJamArchitectLlm implements LlmClient {

    private static final Pattern LADDER_TITLE_RE =
            Pattern.compile("Active Prompt Ladder: \"([^\"]+)\"");

    @Override
    public String provider() {
        return "demo-simulator";
    }

    @Override
    public String defaultModel() {
        return "jam-architect-sim";
    }

    @Override
    public LlmCapabilities capabilities() {
        return LlmCapabilities.PERMISSIVE;
    }

    @Override
    public ChatResponse complete(ChatRequest request) {
        boolean isFm9Prompt = request != null
                && request.system != null
                && request.system.contains("Fractal FM9 Tone");
        if (isFm9Prompt) {
            if (request.jsonOnly) {
                return new ChatResponse(demoFm9PlanJson(), "end_turn", defaultModel(), 310, 210, null);
            }
            String fm9Reply = "On 017 AC-20 Deluxe (Morgan AC20 12AX7 Treble, CLASS_A_NO_NFB), Presence is inactive "
                    + "by circuit design — let's tighten Bass to 3.6, dial Class-A Hi Cut (DISTORT_PAHICUT) to 4.8 for "
                    + "sweet EL84 chime, and engage MultiTap 1 Diffusor with a Triangle LFO and 1/8 Dot rhythmic bounce.";
            return new ChatResponse(fm9Reply, "end_turn", defaultModel(), 210, 110, null);
        }
        if (request != null && request.jsonOnly) {
            return new ChatResponse(demoArrangementJson(), "end_turn", defaultModel(), 220, 310, null);
        }
        String ladderName = extractLadderName(request == null ? null : request.system);
        String reply = "Love that direction for Ghost Anchor mode (Chords-Only feeding Hello A2A). "
                + "With " + ladderName + " active, here's a 4-section Type-II arc at 106 BPM that takes full advantage "
                + "of Pre-Swell on Queue:\n\n"
                + "1. Dark Groove (E Dorian: Em7 -> A7) — pair with the 'groove' rung so bass/drums lock the pocket.\n"
                + "2. Tension Build (E Dorian w/ Gm7/D slash lift) — pair with 'build' so intensity swells ahead of Beat 1.\n"
                + "3. Bliss Peak (Tritone pivot to Bb Major: Bbmaj7 -> Eb -> F) — pair with 'peak'; ChordPulse anchors "
                + "the key shift on Beat 1 while MRT3 explodes into full hose.\n"
                + "4. Space Reset (back to E Dorian: Em7 -> D) — pair with 'quiet' for a spacious cool-down.\n\n"
                + "Hit Build Sections (Cmd+Enter) whenever you want to compile and load these 4 sections!";
        return new ChatResponse(reply, "end_turn", defaultModel(), 180, 140, null);
    }

    @Override
    public ChatResponse stream(ChatRequest request, Consumer<String> onText) {
        ChatResponse resp = complete(request);
        if (onText != null && resp.text != null) {
            onText.accept(resp.text);
        }
        return resp;
    }

    /** Valid 4-section Type-II Ghost-Anchor arrangement JSON (E Dorian -> Bb Major tritone modulation). */
    public static String demoArrangementJson() {
        return """
                {
                  "title": "E Dorian -> Bb Bliss Type-II Arc",
                  "bpm": 106,
                  "styleId": null,
                  "sections": [
                    {
                      "id": "dark_groove",
                      "label": "Dark Groove",
                      "vibeNote": "Pocket E Dorian vamp; leave room for bass and clavinet.",
                      "key": "E",
                      "mode": "dorian",
                      "bpm": null,
                      "recommendedRung": "groove",
                      "recommendedEnergy": 0.45,
                      "chords": [
                        {"symbol": "Em7", "beats": 8},
                        {"symbol": "A7", "beats": 8}
                      ]
                    },
                    {
                      "id": "tension_build",
                      "label": "Tension Build",
                      "vibeNote": "Chromatic Gm7/D lift builds harmonic tension into the peak.",
                      "key": "E",
                      "mode": "dorian",
                      "bpm": null,
                      "recommendedRung": "build",
                      "recommendedEnergy": 0.72,
                      "chords": [
                        {"symbol": "Em7", "beats": 4},
                        {"symbol": "Gm7/D", "beats": 4},
                        {"symbol": "A7", "beats": 4},
                        {"symbol": "Bm7", "beats": 4}
                      ]
                    },
                    {
                      "id": "bliss_peak",
                      "label": "Bliss Peak",
                      "vibeNote": "Abrupt tritone pivot into bright Bb Major hose peak.",
                      "key": "Bb",
                      "mode": "major",
                      "bpm": null,
                      "recommendedRung": "peak",
                      "recommendedEnergy": 0.95,
                      "chords": [
                        {"symbol": "Bbmaj7", "beats": 8},
                        {"symbol": "Eb", "beats": 4},
                        {"symbol": "F", "beats": 4}
                      ]
                    },
                    {
                      "id": "space_reset",
                      "label": "Space Reset",
                      "vibeNote": "Drop dynamics back to minimal E Dorian space.",
                      "key": "E",
                      "mode": "dorian",
                      "bpm": null,
                      "recommendedRung": "quiet",
                      "recommendedEnergy": 0.16,
                      "chords": [
                        {"symbol": "Em7", "beats": 8},
                        {"symbol": "D", "beats": 8}
                      ]
                    }
                  ]
                }
                """;
    }

    /** Valid subtype-aware FW 13.00 FM9 tone plan JSON for simulator &amp; HiDPI screenshots. */
    public static String demoFm9PlanJson() {
        return """
                {
                  "summary": "Tightened AC-20 low end, smoothed Class-A EL84 Hi Cut, and engaged MultiTap Diffusor (Triangle LFO + 1/8 Dot).",
                  "inspect_requests": [],
                  "actions": [
                    {
                      "kind": "set_param",
                      "block": "AMP",
                      "instance": 1,
                      "param": "DISTORT_BASS",
                      "value": 3.6,
                      "reason": "Tighten low-end bloom alongside MRT3 bass/kick"
                    },
                    {
                      "kind": "set_param",
                      "block": "AMP",
                      "instance": 1,
                      "param": "DISTORT_PAHICUT",
                      "value": 4.8,
                      "reason": "Smooth Class-A top-end glassiness (no NFB Presence loop)"
                    },
                    {
                      "kind": "set_type",
                      "block": "MULTITAP",
                      "instance": 1,
                      "type_name": "Diffusor",
                      "reason": "Lush 4-tap diffused ambient wash"
                    },
                    {
                      "kind": "set_enum",
                      "block": "MULTITAP",
                      "instance": 1,
                      "param": "MULTITAP_LFOTYPE1",
                      "option": "Triangle",
                      "reason": "Smooth linear chorusing drift"
                    },
                    {
                      "kind": "set_enum",
                      "block": "MULTITAP",
                      "instance": 1,
                      "param": "MULTITAP_TEMPO1",
                      "option": "1/8 Dot",
                      "reason": "Lock Tap 1 pocket to active track BPM"
                    },
                    {
                      "kind": "set_bypass",
                      "block": "MULTITAP",
                      "instance": 1,
                      "bypassed": false,
                      "reason": "Engage MultiTap 1 post-cab"
                    }
                  ]
                }
                """;
    }

    private static String extractLadderName(String systemPrompt) {
        if (systemPrompt == null) {
            return "your active MRT3 ladder";
        }
        Matcher m = LADDER_TITLE_RE.matcher(systemPrompt);
        return m.find() ? "\"" + m.group(1) + "\"" : "your active MRT3 ladder";
    }
}
