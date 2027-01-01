package com.studio.app.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DriveSimLauncherIsolationTest {
    @TempDir Path dir;

    @Test
    void onlyExplicitSimulationIsAcceptedAndConflictingOptionsCannotReachAssembly() throws Exception {
        var request = DriveScenarioMain.parse(new String[]{"--drive=sim"}, true);
        assertEquals(Path.of(".drive"), request.home());
        assertEquals("sim", request.name());
        assertNull(request.scenario());
        for (String options : List.of("--drive", "--drive=live", "--drive-name alone",
                "--drive=sim --drive=sim", "--drive=sim --drive=live", "--drive=sim --fake-all",
                "--drive=sim --no-bridge", "--drive=sim --db other", "--drive=sim --screenshot file",
                "--drive=sim --drive-name ../escape", "--drive=sim --param depthDb=-6",
                "--drive=sim --evidence out", "--drive=sim --keep-audio", "--drive=sim --drive-home --fixtures")) {
            assertThrows(IllegalArgumentException.class, () -> DriveScenarioMain.parse(options.split(" "), true), options);
        }
        assertThrows(IllegalArgumentException.class,
                () -> DriveScenarioMain.parse(new String[]{"--drive=sim"}, false));
    }

    @Test
    void refusesLinkedAndAlreadyPopulatedDataRootsWithoutDeletingTheirContents() throws Exception {
        var home = Files.createDirectory(dir.resolve("drive"));
        var other = Files.createDirectory(dir.resolve("other"));
        var sentinel = Files.writeString(other.resolve("foreign"), "preserve");
        var link = Files.createSymbolicLink(home.resolve("sim-data"), other);
        var request = DriveScenarioMain.parse(new String[]{"--drive=sim", "--drive-home", home.toString()}, true);
        assertThrows(IOException.class, request::newRoot);
        for (Path root : List.of(link, other)) {
            assertThrows(IOException.class, () -> DriveSimFixture.assemble(root, false, true));
        }
        assertEquals("preserve", Files.readString(sentinel));
        try (var files = Files.list(other)) {
            assertEquals(List.of(sentinel), files.toList());
        }
    }
}
