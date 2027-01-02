package com.studio.drive.mcp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Private discovery registry under {@code <driveHome>/instances/<name>.json}.
 *
 * <p>Enforces {@code rwx------} on {@code instances/}, {@code rw-------} ({@code 0600}) on instance
 * files, {@code NOFOLLOW_LINKS} traversal across every path component via
 * {@link SecureDirectoryStream}, same-directory atomic temp-file write + rename, and
 * {@code instanceId}-verified unlinking on shutdown so a stale instance never unlinks a newer one.
 */
public final class InstanceRegistry {

    public static final String NAME_REGEX = "[A-Za-z0-9][A-Za-z0-9_-]{0,63}";
    private static final LinkOption NO_LINKS = LinkOption.NOFOLLOW_LINKS;
    private static final Set<PosixFilePermission> DIR_PERMS = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE_PERMS = PosixFilePermissions.fromString("rw-------");
    private static final long MAX_INSTANCE_FILE_BYTES = 65_536L;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public record InstanceInfo(
            String name,
            long pid,
            int port,
            String token,
            String instanceId,
            String surface,
            String startedAt) {

        public InstanceInfo {
            validateName(name);
            if (pid <= 0) {
                throw new IllegalArgumentException("Invalid pid");
            }
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("Invalid port");
            }
            if (token == null || token.isBlank()) {
                throw new IllegalArgumentException("Missing token");
            }
            if (instanceId == null || instanceId.isBlank()) {
                throw new IllegalArgumentException("Missing instanceId");
            }
            if (surface == null || surface.isBlank()) {
                throw new IllegalArgumentException("Missing surface");
            }
            if (startedAt == null || startedAt.isBlank()) {
                throw new IllegalArgumentException("Missing startedAt");
            }
        }
    }

    private InstanceRegistry() {
    }

    public static void validateName(String name) {
        if (name == null || !name.matches(NAME_REGEX)) {
            throw new IllegalArgumentException("Invalid instance name: " + name);
        }
    }

    public static Path instancePath(Path driveHome, String name) {
        validateName(name);
        return driveHome.toAbsolutePath().normalize().resolve("instances").resolve(name + ".json");
    }

    /** Atomically writes {@code <driveHome>/instances/<name>.json} with {@code 0600} permissions. */
    public static Path write(Path driveHome, InstanceInfo info) throws IOException {
        Path instancesDir = driveHome.toAbsolutePath().normalize().resolve("instances");
        Path target = Path.of(info.name() + ".json");
        Path tmp = Path.of("." + info.name() + "." + UUID.randomUUID() + ".tmp");

        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("name", info.name());
        doc.put("pid", info.pid());
        doc.put("port", info.port());
        doc.put("token", info.token());
        doc.put("instanceId", info.instanceId());
        doc.put("surface", info.surface());
        doc.put("startedAt", info.startedAt());
        byte[] bytes = MAPPER.writeValueAsBytes(doc);

        try (SecureDirectoryStream<Path> dir = openDir(instancesDir, true)) {
            PosixFileAttributeView dirPosix = dir.getFileAttributeView(PosixFileAttributeView.class);
            if (dirPosix != null) {
                dirPosix.setPermissions(DIR_PERMS);
            }
            boolean tmpCreated = false;
            try {
                try (SeekableByteChannel ch = dir.newByteChannel(
                        tmp,
                        Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, NO_LINKS),
                        PosixFilePermissions.asFileAttribute(FILE_PERMS))) {
                    tmpCreated = true;
                    ByteBuffer buf = ByteBuffer.wrap(bytes);
                    while (buf.hasRemaining()) {
                        ch.write(buf);
                    }
                }
                // Guard against pre-existing symlink at target before atomic directory-entry swap.
                if (existsNoFollow(dir, target)) {
                    BasicFileAttributes existing = readAttrs(dir, target);
                    if (!existing.isRegularFile()) {
                        throw new IOException("Refusing non-regular instance target: " + target);
                    }
                }
                dir.move(tmp, dir, target);
                tmpCreated = false;
                PosixFileAttributeView filePosix =
                        dir.getFileAttributeView(target, PosixFileAttributeView.class, NO_LINKS);
                if (filePosix != null) {
                    filePosix.setPermissions(FILE_PERMS);
                }
            } finally {
                if (tmpCreated) {
                    try {
                        dir.deleteFile(tmp);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of temp file.
                    }
                }
            }
        }
        return instancesDir.resolve(target);
    }

    /** Safely reads {@code <driveHome>/instances/<name>.json} without following symlinks. */
    public static Optional<InstanceInfo> read(Path driveHome, String name) throws IOException {
        validateName(name);
        Path instancesDir = driveHome.toAbsolutePath().normalize().resolve("instances");
        Path target = Path.of(name + ".json");
        SecureDirectoryStream<Path> dir;
        try {
            dir = openDir(instancesDir, false);
        } catch (NoSuchFileException missing) {
            return Optional.empty();
        }
        try (dir) {
            BasicFileAttributes attr;
            try {
                attr = readAttrs(dir, target);
            } catch (NoSuchFileException missing) {
                return Optional.empty();
            }
            if (!attr.isRegularFile() || attr.size() <= 0 || attr.size() > MAX_INSTANCE_FILE_BYTES) {
                throw new IOException("Invalid instance file: " + target);
            }
            byte[] data = readFileBytes(dir, target, (int) attr.size());
            JsonNode root = MAPPER.readTree(data);
            if (root == null || !root.isObject()) {
                throw new IOException("Malformed instance JSON");
            }
            String fileName = text(root, "name");
            if (!name.equals(fileName)) {
                throw new IOException("Instance name mismatch");
            }
            long pid = longVal(root, "pid");
            int port = intVal(root, "port");
            String token = text(root, "token");
            String instanceId = text(root, "instanceId");
            String surface = text(root, "surface");
            String startedAt = text(root, "startedAt");
            return Optional.of(new InstanceInfo(fileName, pid, port, token, instanceId, surface, startedAt));
        }
    }

    /**
     * Unlinks {@code <driveHome>/instances/<name>.json} only when its {@code instanceId} matches
     * {@code expectedInstanceId}, preventing a stale shutdown from deleting a newer instance's file.
     */
    public static boolean unregister(Path driveHome, String name, String expectedInstanceId) throws IOException {
        validateName(name);
        if (expectedInstanceId == null || expectedInstanceId.isBlank()) {
            return false;
        }
        Path instancesDir = driveHome.toAbsolutePath().normalize().resolve("instances");
        Path target = Path.of(name + ".json");
        SecureDirectoryStream<Path> dir;
        try {
            dir = openDir(instancesDir, false);
        } catch (NoSuchFileException missing) {
            return false;
        }
        try (dir) {
            BasicFileAttributes attr;
            try {
                attr = readAttrs(dir, target);
            } catch (NoSuchFileException missing) {
                return false;
            }
            if (!attr.isRegularFile() || attr.size() <= 0 || attr.size() > MAX_INSTANCE_FILE_BYTES) {
                return false;
            }
            byte[] data = readFileBytes(dir, target, (int) attr.size());
            JsonNode root;
            try {
                root = MAPPER.readTree(data);
            } catch (IOException malformed) {
                return false;
            }
            if (root == null || !root.isObject()) {
                return false;
            }
            String onDiskId = root.has("instanceId") && root.get("instanceId").isTextual()
                    ? root.get("instanceId").asText() : null;
            if (!expectedInstanceId.equals(onDiskId)) {
                return false;
            }
            dir.deleteFile(target);
            return true;
        }
    }

    // ------------------------------------------------------------------ internals

    private static SecureDirectoryStream<Path> openDir(Path absolute, boolean create) throws IOException {
        var stream = Files.newDirectoryStream(absolute.getRoot());
        if (!(stream instanceof SecureDirectoryStream<Path> current)) {
            stream.close();
            throw new IOException("SecureDirectoryStream is required for instance registry");
        }
        Path path = absolute.getRoot();
        try {
            for (Path component : absolute) {
                path = path.resolve(component);
                SecureDirectoryStream<Path> next;
                try {
                    next = current.newDirectoryStream(component, NO_LINKS);
                } catch (NoSuchFileException missing) {
                    if (!create) {
                        throw missing;
                    }
                    try {
                        Files.createDirectory(path, PosixFilePermissions.asFileAttribute(DIR_PERMS));
                    } catch (FileAlreadyExistsException concurrent) {
                        // Another instance created the directory concurrently; reopen via handle.
                    }
                    next = current.newDirectoryStream(component, NO_LINKS);
                }
                current.close();
                current = next;
            }
            return current;
        } catch (Throwable failure) {
            current.close();
            throw failure;
        }
    }

    private static boolean existsNoFollow(SecureDirectoryStream<Path> dir, Path entry) throws IOException {
        try {
            readAttrs(dir, entry);
            return true;
        } catch (NoSuchFileException missing) {
            return false;
        }
    }

    private static BasicFileAttributes readAttrs(SecureDirectoryStream<Path> dir, Path entry) throws IOException {
        return dir.getFileAttributeView(entry, BasicFileAttributeView.class, NO_LINKS).readAttributes();
    }

    private static byte[] readFileBytes(SecureDirectoryStream<Path> dir, Path entry, int size) throws IOException {
        try (SeekableByteChannel ch = dir.newByteChannel(entry, Set.of(StandardOpenOption.READ, NO_LINKS))) {
            ByteBuffer buf = ByteBuffer.allocate(size);
            while (buf.hasRemaining() && ch.read(buf) >= 0) {
                // read until EOF or expected size
            }
            byte[] out = new byte[buf.position()];
            buf.flip();
            buf.get(out);
            return out;
        }
    }

    private static String text(JsonNode root, String key) throws IOException {
        JsonNode n = root.get(key);
        if (n == null || !n.isTextual() || n.asText().isBlank()) {
            throw new IOException("Missing string field '" + key + "' in instance file");
        }
        return n.asText();
    }

    private static long longVal(JsonNode root, String key) throws IOException {
        JsonNode n = root.get(key);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToLong()) {
            throw new IOException("Missing integer field '" + key + "' in instance file");
        }
        return n.asLong();
    }

    private static int intVal(JsonNode root, String key) throws IOException {
        JsonNode n = root.get(key);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToInt()) {
            throw new IOException("Missing integer field '" + key + "' in instance file");
        }
        return n.asInt();
    }
}
