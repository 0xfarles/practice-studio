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

    @Test
    void noLinkedAncestorAtCreationEvenIfSimDataDoesNotExist() throws Exception {
        Path foreign = Files.createDirectory(dir.resolve("foreign"));
        Path link = Files.createSymbolicLink(dir.resolve("home"), foreign);
        var request = DriveScenarioMain.parse(new String[]{"--drive=sim", "--drive-home", link.toString()}, true);
        assertThrows(IOException.class, request::newRoot);
        assertThrows(IOException.class, () -> DriveSimFixture.assemble(link.resolve("app"), false, true));
        try (var contents = Files.list(foreign)) { assertEquals(0, contents.count()); }
    }

    @Test
    void refuseReplacementOfDirectoryOrAncestorAndPreserveForeignData() throws Exception {
        for (String kind : List.of("leaf", "link", "ancestor", "redirect")) {
            Path parent = Files.createDirectory(dir.resolve(kind));
            Path root = parent.resolve("sim");
            var fixture = DriveSimFixture.assemble(root, false, true);
            Path moved = dir.resolve("original-" + kind);
            boolean ancestor = kind.equals("ancestor") || kind.equals("redirect");
            Path swapped = ancestor ? parent : root;
            Files.move(swapped, moved);
            if (kind.equals("link") || kind.equals("redirect")) {
                Files.createSymbolicLink(swapped, Files.createDirectory(dir.resolve("outside-" + kind)));
            } else {
                Files.createDirectory(swapped);
            }
            if (ancestor) Files.createDirectory(root);
            Path original = ancestor ? moved.resolve("sim") : moved;
            Files.copy(original.resolve(".sim-owner"), root.resolve(".sim-owner"));
            var sentinel = Files.writeString(root.resolve("foreign"), "preserve");
            assertThrows(IllegalStateException.class, fixture::close);
            assertThrows(IllegalStateException.class, fixture::close);
            assertEquals("preserve", Files.readString(sentinel));
            assertTrue(Files.isRegularFile(original.resolve(".sim-owner")));
        }
    }

    @Test
    void ownershipRequiresOriginalRegularFileAndContents() throws Exception {
        for (String kind : List.of("missing", "altered", "copy", "link", "directory")) {
            Path root = dir.resolve(kind);
            var fixture = DriveSimFixture.assemble(root, false, true);
            Path marker = root.resolve(".sim-owner");
            var original = Files.readString(marker);
            var external = Files.writeString(dir.resolve(kind + "-control"), original);
            if (!kind.equals("altered")) Files.delete(marker);
            switch (kind) {
                case "altered" -> Files.writeString(marker, "x".repeat(original.length()));
                case "copy" -> Files.writeString(marker, original);
                case "link" -> Files.createSymbolicLink(marker, external);
                case "directory" -> Files.createDirectory(marker);
            }
            assertThrows(IllegalStateException.class, fixture::close);
            assertTrue(Files.exists(root.resolve("settings.json")));
            assertEquals(original, Files.readString(external));
        }
    }

    @Test
    void innerLinksAreUnlinkedWithoutWalkingTheirTargets() throws Exception {
        var sentinel = Files.writeString(dir.resolve("sentinel"), "preserve");
        Path root = dir.resolve("private");
        try (var fixture = DriveSimFixture.assemble(root, false, true)) {
            Files.createSymbolicLink(root.resolve("companion").resolve("inner"), dir);
        }
        assertFalse(Files.exists(root));
        assertEquals("preserve", Files.readString(sentinel));
    }

    @Test
    void interruptedClaimCleansPartialOwnerAndAllowsImmediateReuse() throws Exception {
        Path partial = dir.resolve("partial-claim");
        Thread.currentThread().interrupt();
        try {
            assertThrows(IOException.class, () -> SimulatorDirectory.claim(partial));
        } finally {
            Thread.interrupted();
        }
        assertFalse(Files.exists(partial));
        try (var claimed = SimulatorDirectory.claim(partial)) {
            claimed.verify();
            claimed.remove();
        }
        assertFalse(Files.exists(partial));

        Path preExisting = Files.createDirectory(dir.resolve("existing-wide"));
        Files.setPosixFilePermissions(preExisting,
                java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
        try (var claimed = SimulatorDirectory.claim(preExisting)) {
            assertEquals(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"),
                    Files.getPosixFilePermissions(preExisting));
            claimed.remove();
        }
    }
}
