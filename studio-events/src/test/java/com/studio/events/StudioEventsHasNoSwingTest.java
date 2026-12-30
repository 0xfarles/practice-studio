package com.studio.events;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** Architectural guard: {@code studio-events} must never import Swing or AWT. */
class StudioEventsHasNoSwingTest {

    @Test
    void noSwingOrAwtImportsInMainSources() throws IOException {
        Path srcDir = Path.of("src/main/java");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(srcDir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                for (String line : Files.readAllLines(file)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import javax.swing.") || trimmed.startsWith("import java.awt.")) {
                        violations.add(file + ": " + trimmed);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "Forbidden UI imports in studio-events: " + violations);
    }
}
