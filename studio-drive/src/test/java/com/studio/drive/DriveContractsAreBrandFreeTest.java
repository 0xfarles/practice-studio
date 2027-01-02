package com.studio.drive;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * The product name is display text, never part of a contract. Identifiers, operation names,
 * error codes, scenario files and fixture files must survive a rename of the application
 * untouched, so none of them may contain its current or planned name.
 */
class DriveContractsAreBrandFreeTest {

    private static final List<String> PRODUCT_NAMES = List.of(
            "practice studio", "practice-studio", "practicestudio", "practice_studio",
            "jam studio", "jam-studio", "jamstudio", "jam_studio");

    @Test
    void driveSourcesDoNotContainTheProductName() throws IOException {
        assertBrandFree(Path.of("src/main/java"), ".java");
    }

    @Test
    void scenarioAndFixtureFilesDoNotContainTheProductName() throws IOException {
        Path shared = Path.of("..", "drive");
        if (Files.isDirectory(shared)) {
            assertBrandFree(shared, ".json");
        }
    }

    @Test
    void identifiersAndCodesAreLowerCaseAndBrandFree() {
        for (DriveError error : DriveError.values()) {
            assertTrue(error.code().matches("[a-z_]+"), error.code());
        }
        for (String key : List.of(DriveIds.ID, DriveIds.ROLE, DriveIds.UNIT, DriveIds.SCALE, DriveIds.OPTION)) {
            assertTrue(key.startsWith("studio.drive."), key);
            for (String name : PRODUCT_NAMES) {
                assertFalse(key.contains(name), key);
            }
        }
        assertTrue(DriveIds.isValidId("mixer.space.hold"));
        assertTrue(DriveIds.isValidId("mixer.bus.real_loops.model.mute"));
        assertFalse(DriveIds.isValidId("Mixer.Space.Hold"), "IDs are lower case");
        assertFalse(DriveIds.isValidId("mixer"), "IDs are namespaced");
        assertFalse(DriveIds.isValidId("mixer.space hold"));
        assertTrue(DriveIds.isValidOptionKey("mixer"));
        assertFalse(DriveIds.isValidOptionKey("Studio Mixer"), "option keys are not display titles");
    }

    private static void assertBrandFree(Path root, String extension) throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(extension)).toList()) {
                int lineNumber = 0;
                for (String line : Files.readAllLines(file)) {
                    lineNumber++;
                    String lower = line.toLowerCase(Locale.ROOT);
                    for (String name : PRODUCT_NAMES) {
                        if (lower.contains(name)) {
                            violations.add(file + ":" + lineNumber + " contains '" + name + "'");
                        }
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "Product name found in a contract: " + violations);
    }
}
