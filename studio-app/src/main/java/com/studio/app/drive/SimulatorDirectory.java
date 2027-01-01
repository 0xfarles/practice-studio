package com.studio.app.drive;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;

/** Retain open handles from exclusive claim through disposal. Never walk a re-resolved pathname. */
final class SimulatorDirectory implements AutoCloseable {
    private static final Path OWNER = Path.of(".sim-owner");
    private static final LinkOption NO_LINKS = LinkOption.NOFOLLOW_LINKS;
    final Path path;
    private final SecureDirectoryStream<Path> parent;
    private final SecureDirectoryStream<Path> directory;
    private final SeekableByteChannel marker;
    private final Object markerKey;
    private final byte[] nonce;

    static Path newRoot(Path home) throws IOException {
        Path data = home.toAbsolutePath().normalize().resolve("sim-data");
        try (var ignored = open(data, true)) {
            return data.resolve("sim-" + UUID.randomUUID());
        }
    }

    /** Resolve every component without following links, including on initial creation. */
    private static SecureDirectoryStream<Path> open(Path absolute, boolean create) throws IOException {
        var stream = Files.newDirectoryStream(absolute.getRoot());
        if (!(stream instanceof SecureDirectoryStream<Path> current)) {
            stream.close();
            throw new IOException("Simulator needs secure directory operations");
        }
        Path path = absolute.getRoot();
        try {
            for (var name : absolute) {
                path = path.resolve(name);
                SecureDirectoryStream<Path> next;
                try {
                    next = current.newDirectoryStream(name, NO_LINKS);
                } catch (NoSuchFileException missing) {
                    if (!create) throw missing;
                    try {
                        Files.createDirectory(path, PosixFilePermissions.asFileAttribute(
                                PosixFilePermissions.fromString("rwx------")));
                    } catch (java.nio.file.FileAlreadyExistsException concurrent) {
                        // Another instance can create the common parent. Reopen relative to our handle.
                    }
                    next = current.newDirectoryStream(name, NO_LINKS);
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

    static SimulatorDirectory claim(Path root) throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new java.nio.channels.ClosedByInterruptException();
        }
        Path path = root.toAbsolutePath().normalize();
        if (path.getParent() == null) throw new IOException("Expected a private simulator directory");
        var parent = open(path.getParent(), true);
        try {
            boolean createdDir = false;
            try {
                Files.createDirectory(path, PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rwx------")));
                createdDir = true;
            } catch (java.nio.file.FileAlreadyExistsException existing) {
                // The offscreen API also accepts an existing empty test directory.
            }
            var directory = parent.newDirectoryStream(path.getFileName(), NO_LINKS);
            try {
                var posix = directory.getFileAttributeView(java.nio.file.attribute.PosixFileAttributeView.class);
                if (posix != null) {
                    posix.setPermissions(PosixFilePermissions.fromString("rwx------"));
                }
                try (var contents = directory.newDirectoryStream(Path.of("."), NO_LINKS)) {
                    if (contents.iterator().hasNext()) throw new IOException("Simulator directory is not empty");
                }
                var marker = directory.newByteChannel(OWNER, Set.of(StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE, NO_LINKS), PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rw-------")));
                try {
                    return new SimulatorDirectory(path, parent, directory, marker);
                } catch (Throwable failure) {
                    try {
                        marker.close();
                    } catch (Throwable closeFailure) {
                        failure.addSuppressed(closeFailure);
                    }
                    try {
                        directory.deleteFile(OWNER);
                        if (createdDir) {
                            removeEmptyDirectory(parent, path.getFileName(), directory);
                        }
                    } catch (Throwable cleanupFailure) {
                        failure.addSuppressed(cleanupFailure);
                    }
                    throw failure;
                }
            } catch (Throwable failure) {
                directory.close();
                throw failure;
            }
        } catch (Throwable failure) {
            parent.close();
            throw failure;
        }
    }

    private SimulatorDirectory(Path path, SecureDirectoryStream<Path> parent,
                               SecureDirectoryStream<Path> directory, SeekableByteChannel marker) throws IOException {
        this.path = path;
        this.parent = parent;
        this.directory = directory;
        this.marker = marker;
        nonce = UUID.randomUUID().toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        ByteBuffer data = ByteBuffer.wrap(nonce);
        while (data.hasRemaining()) marker.write(data);
        markerKey = attributes(directory, OWNER).fileKey();
        verify();
    }

    private static BasicFileAttributes attributes(SecureDirectoryStream<Path> dir, Path name) throws IOException {
        return dir.getFileAttributeView(name, BasicFileAttributeView.class, NO_LINKS).readAttributes();
    }

    private static Object key(SecureDirectoryStream<Path> dir) throws IOException {
        var key = dir.getFileAttributeView(BasicFileAttributeView.class).readAttributes().fileKey();
        if (key == null) throw new IOException("Missing directory identity");
        return key;
    }

    void verify() throws IOException {
        try (var actual = open(path.getParent(), false)) {
            if (!key(parent).equals(key(actual))
                    || !key(directory).equals(attributes(actual, path.getFileName()).fileKey())) {
                throw new IOException("Simulator directory was replaced");
            }
        }
        var attr = attributes(directory, OWNER);
        if (!attr.isRegularFile() || markerKey == null || !markerKey.equals(attr.fileKey())
                || attr.size() != nonce.length) throw new IOException("Simulator owner was replaced");
        try (var channel = directory.newByteChannel(OWNER, Set.of(StandardOpenOption.READ, NO_LINKS))) {
            var data = ByteBuffer.allocate(nonce.length);
            while (data.hasRemaining() && channel.read(data) >= 0) { }
            if (!Arrays.equals(nonce, data.array())) throw new IOException("Invalid simulator owner");
        }
    }

    void remove() throws IOException {
        verify();
        // A provider may snapshot directory entries at open. Enumerate a fresh view
        // of the pinned directory, never the original external path.
        try (var contents = directory.newDirectoryStream(Path.of("."), NO_LINKS)) {
            clear(contents, true);
        }
        verify();
        directory.deleteFile(OWNER);
        removeEmptyDirectory(parent, path.getFileName(), directory);
    }

    private static void clear(SecureDirectoryStream<Path> dir, boolean root) throws IOException {
        for (Path entry : dir) {
            Path name = entry.getFileName();
            if (root && OWNER.equals(name)) continue;
            var attr = attributes(dir, name);
            if (attr.isDirectory()) {
                try (var child = dir.newDirectoryStream(name, NO_LINKS)) {
                    if (!key(child).equals(attr.fileKey())) throw new IOException("Directory changed during cleanup");
                    clear(child, false);
                    removeEmptyDirectory(dir, name, child);
                }
            } else {
                dir.deleteFile(name); // unlink the link itself, never follow it
            }
        }
    }

    private static void removeEmptyDirectory(SecureDirectoryStream<Path> parent, Path name,
                                             SecureDirectoryStream<Path> dir) throws IOException {
        if (!key(dir).equals(attributes(parent, name).fileKey())) throw new IOException("Directory changed");
        parent.deleteDirectory(name); // rmdir only, never recursively follow a replacement
    }

    @Override public void close() throws IOException {
        try (parent; directory; marker) { /* release all three even on refusal */ }
    }
}
