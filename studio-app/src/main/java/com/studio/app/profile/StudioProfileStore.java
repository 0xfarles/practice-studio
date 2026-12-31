package com.studio.app.profile;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Atomic JSON file persistence for {@link StudioProfileSnapshot}s under
 * {@code <dataDir>/profiles/<slug>.profile.json} and {@code <dataDir>/last-profile.json}.
 */
public final class StudioProfileStore {

    private static final Logger LOG = LoggerFactory.getLogger(StudioProfileStore.class);
    private static final String PROFILE_SUFFIX = ".profile.json";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .enable(SerializationFeature.INDENT_OUTPUT);

    private final Path dataDir;
    private final Path profilesDir;
    private final Path trackChordsDir;
    private final Path lastProfileFile;

    public StudioProfileStore(Path dataDir) {
        this.dataDir = Objects.requireNonNull(dataDir, "dataDir").toAbsolutePath().normalize();
        this.profilesDir = this.dataDir.resolve("profiles");
        this.trackChordsDir = this.dataDir.resolve("track-chords");
        this.lastProfileFile = this.dataDir.resolve("last-profile.json");
    }

    public Path profilesDir() {
        return profilesDir;
    }

    public Path lastProfileFile() {
        return lastProfileFile;
    }

    public StudioProfileSnapshot saveNamed(StudioProfileSnapshot snapshot) throws IOException {
        Objects.requireNonNull(snapshot, "snapshot");
        String slug = snapshot.profileId().isBlank() ? slugify(snapshot.name()) : slugify(snapshot.profileId());
        StudioProfileSnapshot normalized = new StudioProfileSnapshot(
                StudioProfileSnapshot.CURRENT_SCHEMA_VERSION,
                slug,
                snapshot.name(),
                snapshot.savedAtEpochMs() > 0L ? snapshot.savedAtEpochMs() : System.currentTimeMillis(),
                snapshot.chordView(),
                snapshot.harmonic(),
                snapshot.mrtConsole(),
                snapshot.roulette(),
                snapshot.fretboardView(),
                snapshot.fm9Rig()
        );
        writeAtomic(profilesDir.resolve(slug + PROFILE_SUFFIX), normalized);
        return normalized;
    }

    public void saveLastSession(StudioProfileSnapshot snapshot) throws IOException {
        Objects.requireNonNull(snapshot, "snapshot");
        writeAtomic(lastProfileFile, snapshot);
    }

    public Optional<StudioProfileSnapshot> loadLastSession() {
        return readQuietly(lastProfileFile);
    }

    public Optional<StudioProfileSnapshot> loadById(String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return Optional.empty();
        }
        return readQuietly(profilesDir.resolve(slugify(profileId) + PROFILE_SUFFIX));
    }

    public List<StudioProfileSnapshot> listProfiles() {
        if (!Files.isDirectory(profilesDir)) {
            return List.of();
        }
        List<StudioProfileSnapshot> out = new ArrayList<>();
        try (var stream = Files.list(profilesDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(PROFILE_SUFFIX))
                    .forEach(p -> readQuietly(p).ifPresent(out::add));
        } catch (IOException e) {
            LOG.warn("Could not list Studio profiles in {}: {}", profilesDir, e.getMessage());
        }
        out.sort(Comparator.comparingLong(StudioProfileSnapshot::savedAtEpochMs).reversed()
                .thenComparing(StudioProfileSnapshot::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(out);
    }

    public boolean deleteProfile(String profileId) throws IOException {
        if (profileId == null || profileId.isBlank()) {
            return false;
        }
        return Files.deleteIfExists(profilesDir.resolve(slugify(profileId) + PROFILE_SUFFIX));
    }

    /** Saves per-track auto-scoped chord pins so switching Real Loops tracks never leaks pins across tracks. */
    public void saveTrackChordView(String trackScopeKey, com.studio.events.ChordViewProfileSnapshot chordView)
            throws IOException {
        if (trackScopeKey == null || trackScopeKey.isBlank() || chordView == null) {
            return;
        }
        Path file = trackChordsDir.resolve(slugify(trackScopeKey) + ".chords.json");
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = file.resolveSibling("." + file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            MAPPER.writeValue(tmp.toFile(), chordView);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }

    /** Loads previously saved chord pins scoped to a specific Real Loop track or arrangement key. */
    public Optional<com.studio.events.ChordViewProfileSnapshot> loadTrackChordView(String trackScopeKey) {
        if (trackScopeKey == null || trackScopeKey.isBlank()) {
            return Optional.empty();
        }
        Path file = trackChordsDir.resolve(slugify(trackScopeKey) + ".chords.json");
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(MAPPER.readValue(file.toFile(), com.studio.events.ChordViewProfileSnapshot.class));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read per-track chord pins {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    public static String slugify(String raw) {
        if (raw == null || raw.isBlank()) {
            return "profile";
        }
        String slug = raw.strip().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? "profile" : slug;
    }

    private static Optional<StudioProfileSnapshot> readQuietly(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(MAPPER.readValue(file.toFile(), StudioProfileSnapshot.class));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Skipping unreadable Studio profile {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    private static void writeAtomic(Path file, StudioProfileSnapshot snapshot) throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = file.resolveSibling("." + file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            MAPPER.writeValue(tmp.toFile(), snapshot);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }
}
