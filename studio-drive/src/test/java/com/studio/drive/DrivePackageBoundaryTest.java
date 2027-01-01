package com.studio.drive;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Architectural guards. Drive must not depend on the application it drives, and the control,
 * audio, scenario and evidence code must not depend on any network protocol layer.
 */
class DrivePackageBoundaryTest {

    private static final List<String> APPLICATION_PACKAGES = List.of(
            "com.studio.app", "com.studio.mixer", "com.studio.events", "com.studio.harmonic",
            "com.studio.fm9", "com.studio.roulette", "com.mrt3", "com.jamdeck", "com.javabot");

    @Test
    void driveDoesNotImportTheApplication() throws IOException {
        List<String> violations = new ArrayList<>();
        forEachImport(Path.of("src/main/java"), (file, line) -> {
            for (String pkg : APPLICATION_PACKAGES) {
                if (line.startsWith("import " + pkg + ".") || line.startsWith("import static " + pkg + ".")) {
                    violations.add(file + ": " + line);
                }
            }
        });
        assertTrue(violations.isEmpty(), "Application imports in studio-drive: " + violations);
    }

    @Test
    void coreDoesNotImportTheProtocolLayer() throws IOException {
        List<String> violations = new ArrayList<>();
        forEachImport(Path.of("src/main/java"), (file, line) -> {
            boolean inProtocolLayer = file.toString().contains("/drive/mcp/");
            if (!inProtocolLayer && line.contains("com.studio.drive.mcp")) {
                violations.add(file + ": " + line);
            }
        });
        assertTrue(violations.isEmpty(), "Core code importing the protocol layer: " + violations);
    }

    private interface ImportVisitor {
        void visit(Path file, String importLine);
    }

    private static void forEachImport(Path root, ImportVisitor visitor) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                for (String line : Files.readAllLines(file)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import ")) {
                        visitor.visit(file, trimmed);
                    }
                }
            }
        }
    }
}
