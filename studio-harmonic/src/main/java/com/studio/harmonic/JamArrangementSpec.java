package com.studio.harmonic;

import java.util.List;

import com.javabot.schema.Description;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Annotated DTO root for multi-section jam-band arrangements.
 *
 * <p>Follows {@code javabot-core}'s single-source-of-truth contract:
 * {@link com.javabot.schema.SchemaGenerator#generate(Class)} reflects directly
 * over these public fields to emit the strict JSON Schema embedded in the LLM
 * compilation prompt, and Jakarta + semantic validators check every constraint
 * inside {@link com.javabot.ai.RepairLoop}.
 */
@Description("Multi-section jam-band chord arrangement compiled into Ghost-Anchor ChordPulse sections "
        + "paired with MRT3 Accomp-Only dynamic ladder rungs.")
public class JamArrangementSpec {

    @NotNull
    @Description("Short, evocative title for the jam arc (e.g., 'E Dorian -> Bb Bliss Type-II Arc').")
    public String title;

    @Min(30)
    @Max(220)
    @Description("Shared playback tempo in BPM (30..220). Keep one steady BPM across sections unless "
            + "explicitly requested so MRT3's drummer stays tightly locked.")
    public int bpm;

    @Description("Optional 4/4 ChordPulse style id. Leave null to keep the studio's active 4/4 style.")
    public Integer styleId;

    @NotEmpty
    @Size(min = 1, max = 8)
    @Valid
    @Description("1 to 8 named jam sections in performance order.")
    public List<JamSectionSpec> sections;

    /** One looping musical section inside a multi-section jam arc. */
    public static class JamSectionSpec {

        @NotNull
        @Description("Short slug identifier (e.g., 'dark_groove', 'tension_build', 'bliss_peak').")
        public String id;

        @NotNull
        @Description("Concise pill label <= 36 characters (e.g., '1: Dark Groove', '3: Bliss Peak').")
        public String label;

        @Description("One-line musical feel or modulation cue for the guitarist.")
        public String vibeNote;

        @NotNull
        @Description("Tonal center pitch class (C, C#, Db, D, Eb, E, F, F#, G, Ab, A, Bb, B).")
        public String key;

        @NotNull
        @Description("Parent mode: major, minor, dorian, mixolydian, lydian, phrygian, blues, or blues-rock.")
        public String mode;

        @Min(30)
        @Max(220)
        @Description("Optional per-section BPM override; leave null to inherit the shared arrangement bpm.")
        public Integer bpm;

        @Description("Optional target rung id or label from the active MRT3 Accomp-Only ladder "
                + "(e.g., 'quiet', 'groove', 'build', 'peak', or exact ladder label like 'Clav'/'Trance').")
        public String recommendedRung;

        @DecimalMin("0.0")
        @DecimalMax("1.0")
        @Description("Optional normalized intensity 0.0..1.0 for cross-ladder fallback between 3-rung and 4-rung ladders.")
        public Double recommendedEnergy;

        @NotEmpty
        @Size(min = 1, max = 16)
        @Valid
        @Description("Ordered chords for this looping section. Total beats must be a multiple of 4 and <= 64 (16 bars in 4/4).")
        public List<ChordBeatSpec> chords;
    }

    /** One chord and its beat duration inside a 4/4 section. */
    public static class ChordBeatSpec {

        @NotNull
        @Description("Chord symbol including optional slash bass (e.g., 'Em7', 'A7', 'Bbmaj7', 'Gm7/D', 'Dsus4', 'F#m7b5').")
        public String symbol;

        @Min(1)
        @Max(16)
        @Description("Duration in beats (1..16). Durations > 8 beats are split automatically into <= 8-beat .cps blocks.")
        public int beats;
    }
}
