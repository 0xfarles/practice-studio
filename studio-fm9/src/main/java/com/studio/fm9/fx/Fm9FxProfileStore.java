package com.studio.fm9.fx;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.studio.events.StudioSettings;
import com.studio.fm9.fx.Fm9FxProfile.Fm9FxPerformanceBank;

/**
 * Atomic JSON persistence for user-created FM9 FX profiles ({@code <dir>/<slug>.fx.json})
 * and custom Performance Banks ({@code <dir>/banks/<slug>.bank.json}), merged cleanly with
 * the 11 read-only built-in factory profiles ({@link Fm9BuiltinFxProfiles}).
 */
public final class Fm9FxProfileStore {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9FxProfileStore.class);
    public static final String PROFILE_SUFFIX = ".fx.json";
    public static final String BANK_SUFFIX = ".bank.json";
    private static final String ACTIVE_BANK_SLUG = "active-bank";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .enable(SerializationFeature.INDENT_OUTPUT);

    private final Path profilesDir;
    private final Path banksDir;

    public Fm9FxProfileStore(Path profilesDir) {
        this.profilesDir = Objects.requireNonNull(profilesDir, "profilesDir").toAbsolutePath().normalize();
        this.banksDir = this.profilesDir.resolve("banks");
    }

    public static Fm9FxProfileStore defaultStore() {
        return new Fm9FxProfileStore(StudioSettings.defaultDataDir().resolve("fm9-fx-profiles"));
    }

    public Path profilesDir() {
        return profilesDir;
    }

    public Path banksDir() {
        return banksDir;
    }

    /** Returns all 11 built-in factory profiles first, followed by saved user profiles (sorted by name). */
    public List<Fm9FxProfile> listAll() {
        List<Fm9FxProfile> all = new ArrayList<>(Fm9BuiltinFxProfiles.all());
        all.addAll(listUserProfiles());
        return List.copyOf(all);
    }

    public List<Fm9FxProfile> listUserProfiles() {
        if (!Files.isDirectory(profilesDir)) {
            return List.of();
        }
        Map<String, Fm9FxProfile> byId = new LinkedHashMap<>();
        try (var stream = Files.list(profilesDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(PROFILE_SUFFIX))
                    .forEach(p -> readProfileQuietly(p).ifPresent(prof -> {
                        // Force user-loaded profiles to builtIn=false so they remain editable/deletable
                        Fm9FxProfile editable = prof.builtIn()
                                ? prof.asEditableClone(prof.id(), prof.name())
                                : prof;
                        byId.put(editable.id(), editable);
                    }));
        } catch (IOException e) {
            LOG.warn("Could not list FM9 FX profiles in {}: {}", profilesDir, e.getMessage());
        }
        List<Fm9FxProfile> out = new ArrayList<>(byId.values());
        out.sort(Comparator.comparing(Fm9FxProfile::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(out);
    }

    public Optional<Fm9FxProfile> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        Optional<Fm9FxProfile> builtIn = Fm9BuiltinFxProfiles.findById(id);
        if (builtIn.isPresent()) {
            return builtIn;
        }
        String slug = slugify(id);
        Path direct = profilesDir.resolve(slug + PROFILE_SUFFIX);
        Optional<Fm9FxProfile> loaded = readProfileQuietly(direct);
        if (loaded.isPresent()) {
            Fm9FxProfile p = loaded.get();
            return Optional.of(p.builtIn() ? p.asEditableClone(p.id(), p.name()) : p);
        }
        for (Fm9FxProfile p : listUserProfiles()) {
            if (p.id().equalsIgnoreCase(id.strip())) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    /** Atomically saves a user FX profile (refuses overwriting a built-in factory ID). */
    public Fm9FxProfile saveUser(Fm9FxProfile profile) throws IOException {
        Objects.requireNonNull(profile, "profile");
        String slug = ensureUserSlug(profile.id().isBlank() ? profile.name() : profile.id());
        Fm9FxProfile normalized = new Fm9FxProfile(
                Fm9FxProfile.CURRENT_SCHEMA_VERSION,
                slug,
                profile.name(),
                profile.category(),
                profile.notes(),
                false,
                profile.targetFamily(),
                profile.preferredInstance(),
                profile.subtype(),
                profile.placement(),
                profile.companionBlocks(),
                profile.staticParams(),
                profile.staticEnums(),
                profile.syncBinding(),
                profile.macros(),
                profile.preferredBankSlot(),
                System.currentTimeMillis()
        );
        writeAtomic(profilesDir.resolve(slug + PROFILE_SUFFIX), normalized);
        return normalized;
    }

    /** Atomically saves a new user profile under a unique slug so existing profiles are never overwritten. */
    public Fm9FxProfile saveUserUnique(Fm9FxProfile profile) throws IOException {
        Objects.requireNonNull(profile, "profile");
        String baseSlug = ensureUserSlug(profile.id().isBlank() ? profile.name() : profile.id());
        String uniqueSlug = baseSlug;
        int n = 2;
        while (Files.exists(profilesDir.resolve(uniqueSlug + PROFILE_SUFFIX))) {
            uniqueSlug = baseSlug + "-" + n++;
        }
        return saveUser(profile.asEditableClone(uniqueSlug, profile.name()));
    }

    /** Clones any built-in or user profile into a fresh editable user profile on disk. */
    public Fm9FxProfile cloneToUser(Fm9FxProfile source, String newName) throws IOException {
        Objects.requireNonNull(source, "source");
        String effectiveName = (newName == null || newName.isBlank())
                ? (source.name() + " (Custom)")
                : newName.strip();
        String baseSlug = ensureUserSlug(effectiveName);
        String uniqueSlug = baseSlug;
        int n = 2;
        while (Files.exists(profilesDir.resolve(uniqueSlug + PROFILE_SUFFIX))) {
            uniqueSlug = baseSlug + "-" + n++;
        }
        return saveUser(source.asEditableClone(uniqueSlug, effectiveName));
    }

    public boolean deleteUser(String profileId) throws IOException {
        if (profileId == null || profileId.isBlank() || Fm9BuiltinFxProfiles.findById(profileId).isPresent()) {
            return false;
        }
        return Files.deleteIfExists(profilesDir.resolve(slugify(profileId) + PROFILE_SUFFIX));
    }

    public Fm9FxPerformanceBank loadActiveBank() {
        Path file = banksDir.resolve(ACTIVE_BANK_SLUG + BANK_SUFFIX);
        if (!Files.isRegularFile(file)) {
            return Fm9BuiltinFxProfiles.defaultBank();
        }
        try {
            Fm9FxPerformanceBank loaded = MAPPER.readValue(file.toFile(), Fm9FxPerformanceBank.class);
            if (loaded != null && !loaded.slots().isEmpty()) {
                return loaded;
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read active FM9 FX bank {}: {}", file, e.getMessage());
        }
        return Fm9BuiltinFxProfiles.defaultBank();
    }

    public void saveActiveBank(Fm9FxPerformanceBank bank) throws IOException {
        Objects.requireNonNull(bank, "bank");
        writeAtomic(banksDir.resolve(ACTIVE_BANK_SLUG + BANK_SUFFIX), bank);
        if (!bank.id().isBlank()) {
            writeAtomic(banksDir.resolve(slugify(bank.id()) + BANK_SUFFIX), bank);
        }
    }

    /** Loads a previously customized copy of {@code fallback} by bank id, or returns {@code fallback}. */
    public Fm9FxPerformanceBank loadBankOrDefault(Fm9FxPerformanceBank fallback) {
        if (fallback == null || fallback.id().isBlank()) {
            return fallback != null ? fallback : Fm9BuiltinFxProfiles.defaultBank();
        }
        Path file = banksDir.resolve(slugify(fallback.id()) + BANK_SUFFIX);
        if (!Files.isRegularFile(file)) {
            return fallback;
        }
        try {
            Fm9FxPerformanceBank loaded = MAPPER.readValue(file.toFile(), Fm9FxPerformanceBank.class);
            if (loaded != null && !loaded.slots().isEmpty()) {
                return loaded;
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read saved FM9 FX bank {}: {}", file, e.getMessage());
        }
        return fallback;
    }

    private Optional<Fm9FxProfile> readProfileQuietly(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            Fm9FxProfile p = MAPPER.readValue(file.toFile(), Fm9FxProfile.class);
            return Optional.ofNullable(p);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Ignoring unreadable FM9 FX profile {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    private static void writeAtomic(Path target, Object payload) throws IOException {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling("." + target.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            MAPPER.writeValue(tmp.toFile(), payload);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }

    private static String ensureUserSlug(String raw) {
        String s = slugify(raw);
        if (s.startsWith("factory-") || Fm9BuiltinFxProfiles.findById(s).isPresent()) {
            return "user-" + s;
        }
        return s;
    }

    public static String slugify(String raw) {
        if (raw == null || raw.isBlank()) {
            return "user-profile";
        }
        String norm = raw.strip().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (norm.isEmpty()) {
            return "user-profile";
        }
        return norm.length() > 64 ? norm.substring(0, 64) : norm;
    }
}
