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

    private static String extractLadderName(String systemPrompt) {
        if (systemPrompt == null) {
            return "your active MRT3 ladder";
        }
        Matcher m = LADDER_TITLE_RE.matcher(systemPrompt);
        return m.find() ? "\"" + m.group(1) + "\"" : "your active MRT3 ladder";
    }
}
