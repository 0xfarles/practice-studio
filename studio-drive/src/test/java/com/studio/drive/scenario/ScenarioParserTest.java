package com.studio.drive.scenario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;
import com.studio.drive.ToyScenarios;

/** The scenario format is read strictly: anything unknown is an error, not a guess. */
class ScenarioParserTest {

    private static final String MINIMAL = """
            { "drive": 1, "name": "t.minimal", "steps": [ { "id": "s", "op": "ui.click", "target": "toy.button" } ] }
            """;

    @Test
    void aValidScenarioParsesWithItsParametersBlocksAndHash() {
        Scenario positive = ToyScenarios.positive();
        assertEquals("toy.hold-ducks-a", positive.name());
        assertEquals("sim", positive.requiredMode());
        assertEquals("drive", positive.requiredClock());
        assertEquals(1, positive.setup().size());
        assertEquals(17, positive.steps().size());
        assertEquals(1, positive.cleanup().size());
        assertEquals(64, positive.sha256().length());
        assertNotEquals(positive.sha256(), ScenarioParser.parse(MINIMAL, "minimal").sha256());

        Scenario depth = ScenarioParser.parse(ToyScenarios.DEPTH, "depth");
        ParamDecl decl = depth.params().get("depthDb");
        assertEquals("number", decl.type());
        assertEquals("dB", decl.unit());
        assertEquals(-24.0, decl.min());
        assertInstanceOf(ParamRef.class, depth.steps().get(0).get("value"));
    }

    @Test
    void unknownVersionsOperationsAndFieldsAreRejected() {
        rejects(MINIMAL.replace("\"drive\": 1", "\"drive\": 2"), "format version");
        rejects(MINIMAL.replace("\"drive\": 1,", ""), "format version");
        rejects(MINIMAL.replace("ui.click", "ui.teleport"), "Unknown operation");
        rejects(MINIMAL.replace("\"target\": \"toy.button\"", "\"target\": \"toy.button\", \"force\": true"),
                "unknown field 'force'");
        rejects(MINIMAL.replace("\"name\": \"t.minimal\",", "\"name\": \"t.minimal\", \"notes\": \"x\","),
                "unknown field 'notes'");
        rejects(MINIMAL.replace("\"name\": \"t.minimal\"", "\"name\": \"Has Spaces\""), "lower-case");
        rejects("[1, 2, 3]", "JSON object");
        rejects("{ not json", "not valid JSON");
    }

    @Test
    void stepsNeedUniqueIdsAndTheirRequiredFields() {
        rejects(MINIMAL.replace("\"id\": \"s\", ", ""), "needs an 'id'");
        rejects("""
                { "drive": 1, "name": "t.dup", "steps": [
                  { "id": "s", "op": "ui.click", "target": "a.b" },
                  { "id": "s", "op": "ui.click", "target": "a.b" } ] }
                """, "duplicate step id");
        rejects(MINIMAL.replace(", \"target\": \"toy.button\"", ""), "missing 'target'");
        rejects("{ \"drive\": 1, \"name\": \"t.empty\", \"steps\": [] }", "at least one step");
        rejects("""
                { "drive": 1, "name": "t.dupkey", "name": "t.other",
                  "steps": [ { "id": "s", "op": "ui.click", "target": "a.b" } ] }
                """, "not valid JSON");
    }

    @Test
    void setupIsConfinedToSetupBlocksAndStepsMustGoThroughTheUi() {
        rejects(MINIMAL.replace("\"op\": \"ui.click\", \"target\": \"toy.button\"", "\"op\": \"setup.toy.play\""),
                "only allowed in a setup block");
        rejects("""
                { "drive": 1, "name": "t.setup", "setup": [ { "op": "ui.click", "target": "a.b" } ],
                  "steps": [ { "id": "s", "op": "ui.click", "target": "a.b" } ] }
                """, "only setup operations");
        rejects("""
                { "drive": 1, "name": "t.finally", "steps": [ { "id": "s", "op": "ui.click", "target": "a.b" } ],
                  "finally": [ { "op": "setup.fixture", "name": "x" } ] }
                """, "only allowed in a setup block");
    }

    @Test
    void parameterReferencesMustBeDeclaredAndDefaultsMustSatisfyTheirDeclaration() {
        rejects(ToyScenarios.DEPTH.replace("{ \"$param\": \"depthDb\" }, \"toleranceDb\"",
                "{ \"$param\": \"other\" }, \"toleranceDb\""), "undeclared parameter 'other'");
        DriveException badDefault = assertThrows(DriveException.class,
                () -> ScenarioParser.parse(ToyScenarios.DEPTH.replace("\"default\": -12", "\"default\": -40"), "d"));
        assertEquals(DriveError.INVALID_PARAMETER, badDefault.error());
        rejects(ToyScenarios.DEPTH.replace("\"type\": \"number\"", "\"type\": \"formula\""), "needs a type");
        rejects(ToyScenarios.DEPTH.replace("\"unit\": \"dB\"", "\"unit\": \"dB\", \"expr\": \"x*2\""),
                "unknown field 'expr'");
    }

    @Test
    void assertionsAndPredicatesAreCheckedForShape() {
        String unchanged = """
                { "drive": 1, "name": "t.unchanged", "steps": [
                  { "id": "s", "op": "assert.unchanged", "from": "a", "to": "b", "taps": ["x"] %s } ] }
                """;
        rejects(unchanged.formatted(""), "exactly one of 'match' or 'maxResidualDb'");
        rejects(unchanged.formatted(", \"match\": \"bitExact\", \"maxResidualDb\": -120"), "exactly one");
        rejects(unchanged.formatted(", \"match\": \"roughly\""), "bitExact");
        ScenarioParser.parse(unchanged.formatted(", \"maxResidualDb\": -120"), "ok");

        rejects(MINIMAL.replace("\"target\": \"toy.button\"",
                "\"target\": \"toy.button\", \"expect\": { \"target\": \"a.b\" }"), "needs one of");
        rejects(MINIMAL.replace("\"target\": \"toy.button\"",
                        "\"target\": \"toy.button\", \"expect\": { \"target\": \"a.b\", \"path\": \"x\", \"equals\": 1 }"),
                "exactly one of 'target' or 'path'");
        rejects("""
                { "drive": 1, "name": "t.ui", "steps": [ { "id": "s", "op": "assert.ui", "target": "a.b" } ] }
                """, "needs one of 'text', 'value' or 'enabled'");
    }

    @Test
    void fixturesHoldSetupOperationsOnly() {
        Fixture fixture = ScenarioParser.parseFixture("""
                { "drive": 1, "fixture": "toy.tones", "description": "d", "ops": [ { "op": "setup.toy.play" } ] }
                """, "fixture");
        assertEquals("toy.tones", fixture.name());
        assertEquals(List.of("setup.toy.play"), fixture.ops().stream().map(Step::op).toList());

        rejectsFixture("""
                { "drive": 1, "fixture": "f.steps", "ops": [ { "op": "ui.click", "target": "a.b" } ] }
                """, "only setup operations");
        rejectsFixture("""
                { "drive": 1, "fixture": "f.nested", "ops": [ { "op": "setup.fixture", "name": "other" } ] }
                """, "cannot load another fixture");
        rejectsFixture("{ \"drive\": 1, \"fixture\": \"f.empty\", \"ops\": [] }", "at least one setup operation");
        rejectsFixture("""
                { "drive": 1, "fixture": "f.extra", "steps": [], "ops": [ { "op": "setup.toy.play" } ] }
                """, "unknown field 'steps'");
    }

    @Test
    void namesCannotEscapeTheirDirectory() {
        assertTrue(ScenarioParser.isValidName("mixer.separated-stems"));
        for (String bad : new String[]{"../x", "a/b", "A.b", "", "a..b", ".hidden"}) {
            assertTrue(!ScenarioParser.isValidName(bad), bad);
        }
    }

    private static void rejects(String json, String messagePart) {
        DriveException e = assertThrows(DriveException.class, () -> ScenarioParser.parse(json, "test"));
        assertEquals(DriveError.INVALID_SCENARIO, e.error(), e.getMessage());
        assertTrue(e.getMessage().contains(messagePart), e.getMessage());
    }

    private static void rejectsFixture(String json, String messagePart) {
        DriveException e = assertThrows(DriveException.class, () -> ScenarioParser.parseFixture(json, "test"));
        assertEquals(DriveError.INVALID_SCENARIO, e.error(), e.getMessage());
        assertTrue(e.getMessage().contains(messagePart), e.getMessage());
    }
}
