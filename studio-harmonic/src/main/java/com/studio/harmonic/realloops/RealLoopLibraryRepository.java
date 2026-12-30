package com.studio.harmonic.realloops;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

/**
 * Discovers prepared Real Loops track bundles ({@code track.json}) recursively across
 * configured local library roots and manages user favorites in a separate JSON file
 * ({@code ~/.practice-studio/real-loops-favorites.json}) so media directories stay read-only.
 */
public final class RealLoopLibraryRepository {

    private static final Logger LOG = LoggerFactory.getLogger(RealLoopLibraryRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final int MAX_SCAN_DEPTH = 6;

    private final List<Path> scanRoots = new ArrayList<>();
    private final Path favoritesFile;
    private final Set<String> favoriteIds = new LinkedHashSet<>();
    private volatile List<RealLoopTrack> lastScannedTracks = List.of();
    private volatile boolean scannedOnce;
    private final AtomicInteger scanCount = new AtomicInteger();

    public RealLoopLibraryRepository(Path primaryDir, List<Path> extraScanDirs, Path favoritesFile) {
        this.favoritesFile = favoritesFile;
        setScanRoots(primaryDir, extraScanDirs);
        loadFavorites();
    }

    public synchronized void setScanRoots(Path primaryDir, List<Path> extraScanDirs) {
        scanRoots.clear();
        addRoot(primaryDir);
        if (extraScanDirs != null) {
            for (Path p : extraScanDirs) {
                addRoot(p);
            }
        }
        this.lastScannedTracks = List.of();
        this.scannedOnce = false;
    }

    public List<RealLoopTrack> lastScannedTracks() {
        return lastScannedTracks;
    }

    public boolean hasScannedOnce() {
        return scannedOnce;
    }

    public int scanCount() {
        return scanCount.get();
    }

    public synchronized List<Path> scanRoots() {
        return List.copyOf(scanRoots);
    }

    /** Scans all configured roots for {@code track.json} manifests, deduplicating by track ID. */
    public synchronized List<RealLoopTrack> scanTracks() {
        scanCount.incrementAndGet();
        Map<String, RealLoopTrack> byId = new LinkedHashMap<>();
        for (Path root : scanRoots) {
            if (root == null || !Files.isDirectory(root)) {
                continue;
            }
            List<Path> manifests = new ArrayList<>();
            try (Stream<Path> walk = Files.walk(root, MAX_SCAN_DEPTH)) {
                walk.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().equals("track.json"))
                        .sorted()
                        .forEach(manifests::add);
            } catch (IOException e) {
                LOG.warn("Failed scanning Real Loops root {}: {}", root, e.getMessage());
                continue;
            }
            for (Path manifest : manifests) {
                try {
                    RealLoopTrack track = RealLoopManifestCodec.load(manifest);
                    byId.putIfAbsent(track.id(), track);
                } catch (Exception e) {
                    LOG.warn("Skipping invalid Real Loops manifest {}: {}", manifest, e.getMessage());
                }
            }
        }
        List<RealLoopTrack> sorted = new ArrayList<>(byId.values());
        sorted.sort(Comparator.comparing(RealLoopTrack::title, String.CASE_INSENSITIVE_ORDER));
        List<RealLoopTrack> immutable = List.copyOf(sorted);
        this.lastScannedTracks = immutable;
        this.scannedOnce = true;
        return immutable;
    }

    public synchronized boolean isFavorite(String trackId) {
        return trackId != null && favoriteIds.contains(trackId);
    }

    public synchronized boolean toggleFavorite(String trackId) {
        if (trackId == null || trackId.isBlank()) {
            return false;
        }
        boolean nowFav;
        if (favoriteIds.contains(trackId)) {
            favoriteIds.remove(trackId);
            nowFav = false;
        } else {
            favoriteIds.add(trackId);
            nowFav = true;
        }
        saveFavorites();
        return nowFav;
    }

    public synchronized Set<String> favoriteIds() {
        return Set.copyOf(favoriteIds);
    }

    private void addRoot(Path p) {
        if (p == null) {
            return;
        }
        Path norm = p.toAbsolutePath().normalize();
        if (!scanRoots.contains(norm)) {
            scanRoots.add(norm);
        }
    }

    private synchronized void loadFavorites() {
        favoriteIds.clear();
        if (favoritesFile == null || !Files.isRegularFile(favoritesFile)) {
            return;
        }
        try {
            List<String> loaded = MAPPER.readValue(favoritesFile.toFile(), new TypeReference<>() { });
            if (loaded != null) {
                for (String id : loaded) {
                    if (id != null && !id.isBlank()) {
                        favoriteIds.add(id.strip());
                    }
                }
            }
        } catch (IOException e) {
            LOG.warn("Could not read Real Loops favorites from {}: {}", favoritesFile, e.getMessage());
        }
    }

    private void saveFavorites() {
        if (favoritesFile == null) {
            return;
        }
        try {
            Path parent = favoritesFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            MAPPER.writeValue(favoritesFile.toFile(), new ArrayList<>(favoriteIds));
        } catch (IOException e) {
            LOG.warn("Could not save Real Loops favorites to {}: {}", favoritesFile, e.getMessage());
        }
    }
}
