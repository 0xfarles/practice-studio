package com.studio.harmonic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jamdeck.core.model.ChordQuality;
import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.javabot.ai.RepairLoop;
import com.javabot.cp.api.CpTitles;
import com.javabot.cp.shapes.PlayedForm;
import com.javabot.cp.style.CpStyle;
import com.javabot.cp.style.CpStyleCatalog;
import com.javabot.jamhunter.cps.CpsDocument;
import com.javabot.jamhunter.cps.CpsGenerator;
import com.javabot.jamhunter.cps.CpsPage;
import com.javabot.jamhunter.cps.CpsWriter;
import com.javabot.jamhunter.model.ChordType;
import com.javabot.schema.SchemaGenerator;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

/**
 * Typed boundary between raw LLM JSON and verified multi-section {@link JamSection}s.
 *
 * <p>Uses {@link SchemaGenerator#generate(Class)} over {@link JamArrangementSpec},
 * Jakarta Bean Validation, deterministic chord/slash parsing via {@code jam-core},
 * and {@link CpsWriter} compilation — ready to plug straight into {@link RepairLoop}.
 */
public final class JamArrangementCodec {

    private static final ObjectMapper STRICT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);

    private static final Validator VALIDATOR = Validation
            .buildDefaultValidatorFactory().getValidator();

    private static final String GENERATED_SCHEMA = SchemaGenerator.generate(JamArrangementSpec.class);

    private static final Set<String> VALID_MODES = Set.of(
            "major", "minor", "dorian", "mixolydian", "lydian", "phrygian", "blues", "blues-rock", "blues_rock"
    );

    private static final Pattern VALID_SUFFIX = Pattern.compile(
            "^(?:|5|6|7|9|11|13|2|4|m|min|m6|m7|m9|m11|m13|maj|maj7|maj9|maj13|M7|M9|M13|Δ|Δ7|"
                    + "mmaj7|mM7|m7b5|m9b5|m7-5|ø|ø7|dim|dim7|o|o7|aug|aug7|\\+|\\+7|7#5|9#5|"
                    + "sus|sus2|sus4|7sus|7sus4|9sus4|13sus4|add9|add2|madd9|madd2)$",
            Pattern.CASE_INSENSITIVE
    );

    public record ParsedChord(PitchClass root, ChordQuality quality, PitchClass slashBass, String canonicalSymbol) {
    }

    public record CompiledArrangement(String title, List<JamSection> sections) {
        public CompiledArrangement {
            title = title == null ? "Untitled Jam" : title.strip();
            sections = List.copyOf(Objects.requireNonNull(sections, "sections"));
        }
    }

    private JamArrangementCodec() {
    }

    /** Returns the live reflection-derived JSON Schema for {@link JamArrangementSpec}. */
    public static String jsonSchema() {
        return GENERATED_SCHEMA;
    }

    /** Builds the compilation-mode system prompt embedding studio context + generated JSON Schema. */
    public static String compilationSystemPrompt(String liveStudioContext) {
        String ctx = (liveStudioContext == null || liveStudioContext.isBlank())
                ? ""
                : "\n" + liveStudioContext.strip() + "\n";
        return """
                You are the Jam Architect inside Personal Guitar Practice Studio (v2).
                Convert the musical conversation into a validated multi-section jam arrangement JSON.

                RULES:
                1. Return ONLY a single valid JSON object matching the JSON Schema below (no markdown fences, no prose).
                2. Every section loops indefinitely in ChordPulse until the guitarist queues the next section.
                3. Keep one shared tempo (bpm) across sections unless the user explicitly asked for a tempo shift.
                4. Every section's chord durations must sum to a multiple of 4 beats and at most 64 beats (16 bars in 4/4).
                5. Pair each section with a matching rung id or label from the active MRT3 Accomp-Only ladder AND provide recommendedEnergy (0.0..1.0) so it works across 3-rung and 4-rung ladders.
                6. Use clean standard chord symbols (e.g. Em7, A7, Bbmaj7, F#m7b5, Dsus4, Gm7/D).
                """ + ctx + "\nJSON SCHEMA:\n" + GENERATED_SCHEMA;
    }

    /** Strict JSON parse (strips fences, rejects unknown properties). */
    public static JamArrangementSpec parse(String rawText) throws Exception {
        String cleaned = RepairLoop.stripFences(rawText == null ? "" : rawText);
        return STRICT_MAPPER.readValue(cleaned, JamArrangementSpec.class);
    }

    /** Serializes a validated spec cleanly for append-only {@code EventStore} logging. */
    public static String toJson(JamArrangementSpec spec) {
        try {
            return STRICT_MAPPER.writeValueAsString(spec);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize JamArrangementSpec", e);
        }
    }

    /**
     * Runs Jakarta Bean Validation plus deterministic harmonic &amp; ChordPulse checks.
     * Returns an empty list when valid, or concrete path-scoped problem lines for {@link RepairLoop}.
     */
    public static List<String> validate(JamArrangementSpec spec, CpStyleCatalog catalog) {
        List<String> problems = new ArrayList<>();
        if (spec == null) {
            problems.add("root: JSON object is null");
            return problems;
        }
        for (ConstraintViolation<JamArrangementSpec> v : VALIDATOR.validate(spec)) {
            problems.add(v.getPropertyPath() + ": " + v.getMessage());
        }
        if (spec.title != null && (spec.title.isBlank() || spec.title.length() > 80)) {
            problems.add("title: must be non-blank and <= 80 characters");
        }
        if (spec.styleId != null && catalog != null) {
            Optional<CpStyle> found = catalog.byId(spec.styleId);
            if (found.isEmpty() || found.get().beatsPerBar() != 4) {
                problems.add("styleId: unknown or non-4/4 ChordPulse style id " + spec.styleId
                        + "; omit styleId or choose a 4/4 style");
            }
        }
        if (spec.sections == null || spec.sections.isEmpty()) {
            return problems;
        }

        for (int i = 0; i < spec.sections.size(); i++) {
            JamArrangementSpec.JamSectionSpec sec = spec.sections.get(i);
            String prefix = "sections[" + i + "]";
            if (sec == null) {
                problems.add(prefix + ": section must not be null");
                continue;
            }
            if (sec.id != null && sec.id.isBlank()) {
                problems.add(prefix + ".id: must be non-blank");
            }
            if (sec.label != null && (sec.label.isBlank() || sec.label.length() > 36)) {
                problems.add(prefix + ".label: must be non-blank and <= 36 characters");
            }
            if (sec.key != null) {
                try {
                    PitchClass.parse(sec.key);
                } catch (IllegalArgumentException e) {
                    problems.add(prefix + ".key: invalid pitch class '" + sec.key + "'");
                }
            }
            if (sec.mode != null) {
                String normMode = sec.mode.strip().toLowerCase(Locale.ROOT);
                if (!VALID_MODES.contains(normMode)) {
                    problems.add(prefix + ".mode: invalid mode '" + sec.mode
                            + "' (expected major, minor, dorian, mixolydian, lydian, phrygian, blues, or blues-rock)");
                }
            }
            if (sec.chords != null && !sec.chords.isEmpty()) {
                int totalBeats = 0;
                for (int j = 0; j < sec.chords.size(); j++) {
                    JamArrangementSpec.ChordBeatSpec cb = sec.chords.get(j);
                    String cPrefix = prefix + ".chords[" + j + "]";
                    if (cb == null) {
                        problems.add(cPrefix + ": chord entry must not be null");
                        continue;
                    }
                    totalBeats += cb.beats;
                    if (cb.symbol != null) {
                        try {
                            ParsedChord parsed = parseChordSymbol(cb.symbol);
                            ChordType cpsType = HarmonicAdapters.toCpsChordType(parsed.quality());
                            if (!cpsType.isCpsMappable()) {
                                problems.add(cPrefix + ".symbol: chord '" + cb.symbol
                                        + "' is not supported by ChordPulse");
                            }
                        } catch (IllegalArgumentException e) {
                            problems.add(cPrefix + ".symbol: " + e.getMessage());
                        }
                    }
                }
                if (totalBeats <= 0 || totalBeats > CpsPage.BARS_16.capacityBeats() || (totalBeats % 4) != 0) {
                    problems.add(prefix + ".chords: total beats (" + totalBeats
                            + ") must be a multiple of 4 and <= " + CpsPage.BARS_16.capacityBeats()
                            + " (16 bars in 4/4)");
                }
            }
        }
        return problems;
    }

    /** Compiles a validated {@link JamArrangementSpec} into hardware-verified {@link JamSection}s. */
    public static CompiledArrangement compile(
            JamArrangementSpec spec,
            int fallbackStyleId,
            CpStyleCatalog catalog
    ) {
        List<String> errors = validate(spec, catalog);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Invalid JamArrangementSpec: " + String.join("; ", errors));
        }

        int styleId = spec.styleId != null ? spec.styleId : fallbackStyleId;
        List<JamSection> compiledSections = new ArrayList<>(spec.sections.size());

        for (int i = 0; i < spec.sections.size(); i++) {
            JamArrangementSpec.JamSectionSpec sec = spec.sections.get(i);
            PitchClass tonic = PitchClass.parse(sec.key);
            MusicalMode mode = MusicalMode.fromCorpusKey(sec.mode);
            int secBpm = sec.bpm != null ? sec.bpm : spec.bpm;

            List<CpsDocument.ChordBlock> blocks = new ArrayList<>();
            List<String> symbols = new ArrayList<>();
            int totalBeats = 0;

            for (JamArrangementSpec.ChordBeatSpec cb : sec.chords) {
                ParsedChord parsed = parseChordSymbol(cb.symbol);
                symbols.add(parsed.canonicalSymbol());
                ChordType cpsType = HarmonicAdapters.toCpsChordType(parsed.quality());
                int keySemi = parsed.root().semitone();
                boolean autoBass = parsed.slashBass() == null
                        || parsed.slashBass().semitone() == keySemi;
                int bassSemi = autoBass ? keySemi : parsed.slashBass().semitone();

                int remaining = cb.beats;
                while (remaining > 0) {
                    int width = Math.min(remaining, CpsGenerator.MAX_BLOCK_BEATS);
                    blocks.add(new CpsDocument.ChordBlock(
                            keySemi,
                            cpsType.cpsVariant(),
                            0,
                            bassSemi,
                            autoBass,
                            width * CpsGenerator.TICKS_PER_BEAT
                    ));
                    remaining -= width;
                }
                totalBeats += cb.beats;
            }

            int totalTicks = totalBeats * CpsGenerator.TICKS_PER_BEAT;
            int pageZoom = CpsPage.zoomFor(totalTicks);
            CpsDocument doc = new CpsDocument(styleId, secBpm, List.copyOf(blocks), List.of(), pageZoom);
            byte[] cpsBytes = CpsWriter.write(doc);
            assertPureAscii(cpsBytes);

            PlayedForm form = PlayedForm.from(doc);
            String title = CpTitles.sanitize(spec.title + " - " + sec.label);
            Integer moneyNote = mode.moneyNotePitch(tonic).semitone();
            String chordSummary = symbols.stream().collect(Collectors.joining(" · "));

            compiledSections.add(new JamSection(
                    sec.id,
                    sec.label,
                    sec.vibeNote,
                    tonic.keyDisplayName(),
                    mode.displayName(),
                    title,
                    cpsBytes,
                    form,
                    styleId,
                    secBpm,
                    pageZoom,
                    moneyNote,
                    sec.recommendedRung,
                    sec.recommendedEnergy,
                    chordSummary
            ));
        }

        return new CompiledArrangement(spec.title, compiledSections);
    }

    /** Parses a chord symbol with optional slash bass (e.g. {@code Em7}, {@code Bbmaj7}, {@code Gm7/D}). */
    public static ParsedChord parseChordSymbol(String rawSymbol) {
        if (rawSymbol == null || rawSymbol.isBlank()) {
            throw new IllegalArgumentException("chord symbol is blank");
        }
        String trimmed = rawSymbol.strip().replace('♯', '#').replace('♭', 'b');
        String[] parts = trimmed.split("/", -1);
        if (parts.length > 2) {
            throw new IllegalArgumentException("unparseable slash chord '" + rawSymbol + "'");
        }
        String main = parts[0].strip();
        PitchClass root = PitchClass.tryParsePrefix(main);
        if (root == null) {
            throw new IllegalArgumentException("unparseable chord root in '" + rawSymbol + "'");
        }
        int rootLen = (main.length() >= 2 && (main.charAt(1) == '#' || main.charAt(1) == 'b')) ? 2 : 1;
        String suffix = main.substring(rootLen).strip();
        if (!VALID_SUFFIX.matcher(suffix).matches()) {
            throw new IllegalArgumentException("unsupported chord suffix '" + suffix + "' in '" + rawSymbol + "'");
        }
        ChordQuality quality = ChordQuality.fromSuffix(suffix);

        PitchClass slash = null;
        if (parts.length == 2) {
            String bassStr = parts[1].strip();
            if (bassStr.isEmpty()) {
                throw new IllegalArgumentException("missing bass note after '/' in '" + rawSymbol + "'");
            }
            slash = PitchClass.parse(bassStr);
        }

        String display = main + (slash != null ? "/" + slash.keyDisplayName() : "");
        return new ParsedChord(root, quality, slash, display);
    }

    private static void assertPureAscii(byte[] cps) {
        for (byte b : cps) {
            if (b < 0) {
                throw new IllegalStateException("Compiled .cps contains non-ASCII byte");
            }
        }
    }
}
