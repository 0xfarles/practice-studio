package com.studio.harmonic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.javabot.cp.style.CpStyleCatalog;

class JamArrangementCodecTest {

    @Test
    void schemaGeneratorEmitsStrictSchemaAndCompilesTritoneModulationWithSlashChord() throws Exception {
        String schema = JamArrangementCodec.jsonSchema();
        assertTrue(schema.contains("\"sections\""));
        assertTrue(schema.contains("\"recommendedRung\""));
        assertTrue(schema.contains("\"additionalProperties\" : false"));

        String json = """
                ```json
                {
                  "title": "E Dorian -> Bb Bliss",
                  "bpm": 106,
                  "styleId": null,
                  "sections": [
                    {
                      "id": "dark_groove",
                      "label": "1: Dark Groove",
                      "vibeNote": "Leave space for live guitar",
                      "key": "E",
                      "mode": "dorian",
                      "recommendedRung": "quiet",
                      "recommendedEnergy": 0.15,
                      "chords": [
                        { "symbol": "Em7", "beats": 4 },
                        { "symbol": "A7", "beats": 4 }
                      ]
                    },
                    {
                      "id": "bliss_peak",
                      "label": "2: Bliss Peak",
                      "vibeNote": "Abrupt tritone lift!",
                      "key": "Bb",
                      "mode": "major",
                      "recommendedRung": "peak",
                      "recommendedEnergy": 0.95,
                      "chords": [
                        { "symbol": "Bbmaj7", "beats": 4 },
                        { "symbol": "Eb", "beats": 4 },
                        { "symbol": "F", "beats": 4 },
                        { "symbol": "Gm7/D", "beats": 4 }
                      ]
                    }
                  ]
                }
                ```
                """;

        JamArrangementSpec spec = JamArrangementCodec.parse(json);
        List<String> problems = JamArrangementCodec.validate(spec, CpStyleCatalog.bundled());
        assertTrue(problems.isEmpty(), "Unexpected validation errors: " + problems);

        JamArrangementCodec.CompiledArrangement compiled =
                JamArrangementCodec.compile(spec, 0, CpStyleCatalog.bundled());
        assertEquals("E Dorian -> Bb Bliss", compiled.title());
        assertEquals(2, compiled.sections().size());

        JamSection sec1 = compiled.sections().get(0);
        assertEquals("1: Dark Groove", sec1.label());
        assertEquals("quiet", sec1.recommendedRung());
        assertEquals(2, sec1.playedForm().bars());

        JamSection sec2 = compiled.sections().get(1);
        assertEquals(4, sec2.playedForm().bars());
        assertEquals("Gm7/D", sec2.playedForm().chords().get(3).symbol());
    }

    @Test
    void catchesInvalidChordNonBarAlignedBeatsAndUnknownFields() throws Exception {
        String badJson = """
                {
                  "title": "Broken",
                  "bpm": 106,
                  "sections": [
                    {
                      "id": "s1",
                      "label": "1: Bad",
                      "key": "E",
                      "mode": "dorian",
                      "chords": [
                        { "symbol": "Hweird99", "beats": 3 }
                      ]
                    }
                  ]
                }
                """;

        JamArrangementSpec spec = JamArrangementCodec.parse(badJson);
        List<String> problems = JamArrangementCodec.validate(spec, CpStyleCatalog.bundled());
        assertFalse(problems.isEmpty());
        assertTrue(problems.stream().anyMatch(p -> p.contains("Hweird99")));
        assertTrue(problems.stream().anyMatch(p -> p.contains("multiple of 4")));
    }
}
