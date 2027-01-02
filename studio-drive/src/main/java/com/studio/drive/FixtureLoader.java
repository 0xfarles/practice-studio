package com.studio.drive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import com.studio.drive.scenario.Fixture;
import com.studio.drive.scenario.ScenarioParser;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;

/** A generation changes before any setup mutation, even if the new baseline fails verification. */
final class FixtureLoader {
    private final Path directory;
    private final List<DriveAdapter> adapters;
    private final EdtExecutor edt;
    private volatile Fixture loaded;
    private volatile long generation;

    FixtureLoader(Path directory, List<DriveAdapter> adapters, EdtExecutor edt) {
        this.directory = directory;
        this.adapters = adapters;
        this.edt = edt;
    }

    long generation() { return generation; }
    Fixture loaded() { return loaded; }

    Fixture load(String name, Runnable authorize, Runnable invalidate, Runnable confirmFrame) {
        Fixture fixture = readFixture(name);
        edt.call("setup.fixture " + name, () -> {
            // One setup dispatch. A revoked queued request cannot invalidate other clients.
            authorize.run();
            loaded = null;
            generation++;
            invalidate.run();
            adapters.forEach(DriveAdapter::resetFixture);
            fixture.ops().forEach(this::applyAdapterSetup);
            adapters.forEach(DriveAdapter::validateFixture);
            confirmFrame.run();
            loaded = fixture;
            return null;
        });
        return fixture;
    }

    /** Must run on the event dispatch thread. */
    private void applyAdapterSetup(Step op) {
        for (DriveAdapter adapter : adapters) {
            Set<String> allowed = adapter.setupOps().get(op.op());
            if (allowed != null) {
                for (String key : op.args().keySet()) {
                    if (!allowed.contains(key)) {
                        throw new DriveException(DriveError.INVALID_SCENARIO,
                                "Setup operation '" + op.op() + "' has unknown field '" + key + "'");
                    }
                }
                adapter.applySetup(op.op(), op.args());
                return;
            }
        }
        throw new DriveException(DriveError.INVALID_SCENARIO, "No adapter provides setup operation '" + op.op() + "'",
                Map.of("op", op.op()));
    }

    private Fixture readFixture(String name) {
        if (!ScenarioParser.isValidName(name)) {
            throw new DriveException(DriveError.INVALID_VALUE, "Not a valid fixture name: " + name);
        }
        if (directory == null) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "No fixture directory is configured");
        }
        Path file = directory.resolve(name + ".json");
        if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "No fixture named '" + name + "'",
                    Map.of("available", availableFixtures()));
        }
        try {
            if (Files.size(file) > 1_048_576) throw new DriveException(DriveError.NOT_PERMITTED, "Fixture too large");
            Fixture fixture = ScenarioParser.parseFixture(file);
            if (fixture.ops().size() > 32) throw new DriveException(DriveError.NOT_PERMITTED, "Too many setup operations");
            if (!fixture.name().equals(name)) {
                throw new DriveException(DriveError.INVALID_SCENARIO,
                        "Fixture file " + name + ".json declares the name '" + fixture.name() + "'");
            }
            return fixture;
        } catch (IOException e) {
            throw new DriveException(DriveError.FIXTURE_MISMATCH, "Fixture '" + name + "' could not be read");
        }
    }

    List<String> availableFixtures() {
        if (directory == null || !Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - ".json".length()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

}
