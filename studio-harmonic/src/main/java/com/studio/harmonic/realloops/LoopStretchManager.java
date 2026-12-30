package com.studio.harmonic.realloops;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

/**
 * Background CPU time-stretch coordinator with multi-section LRU caching and
 * active-section-first priority pre-stretching.
 *
 * <p>Key design invariants:
 * <ul>
 *   <li>Runs strictly on a single low-priority background daemon thread ({@code studio-loop-stretch},
 *       {@code 0%} GPU) so Hello A2A / Metal inference and the 48 kHz audio pump never stall.</li>
 *   <li>LRU cache keyed by {@code (trackId, sectionId, quantizedBpmTenths)} (cap {@value #MAX_CACHE_ENTRIES})
 *       eliminates redundant stretches when toggling BPM or oscillating in Type-II Wander.</li>
 *   <li>Always stretches the currently active section first so Beat-1 tempo updates land quickly,
 *       then pre-stretches all remaining sections of the loaded track in the background so
 *       queued section switches never snap back to native BPM!</li>
 *   <li>Atomic generation counter discards obsolete in-flight requests cleanly when the user
 *       scrubs the BPM spinner rapidly.</li>
 * </ul>
 */
public final class LoopStretchManager implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(LoopStretchManager.class);
    public static final int MAX_CACHE_ENTRIES = 12;

    public record StretchKey(String trackId, String sectionId, int quantizedBpmTenths) {
    }

    public interface StretchCallback {
        void onSectionReady(int sectionIndex, double targetBpm, LoadedSectionAudio audio, boolean activeSection);

        void onStretchingChanged(boolean stretching, double targetBpm, String errorMessage);
    }

    private final LoopTimeStretcher stretcher;
    private final ExecutorService worker;
    private final AtomicLong generation = new AtomicLong();
    private final Object cacheLock = new Object();
    private final Map<StretchKey, LoadedSectionAudio> lruCache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<StretchKey, LoadedSectionAudio> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };

    private String cachedTrackId = "";
    private volatile boolean closed;

    public LoopStretchManager(LoopTimeStretcher stretcher) {
        this.stretcher = Objects.requireNonNull(stretcher, "stretcher");
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "studio-loop-stretch");
            t.setDaemon(true);
            t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
            return t;
        });
    }

    public String backendName() {
        return stretcher.backendName();
    }

    public boolean isAvailable() {
        return stretcher.isAvailable();
    }

    /** Clears LRU cache when switching to a different track (bounds RAM cleanly). */
    public void onTrackLoaded(String trackId) {
        String id = trackId == null ? "" : trackId;
        generation.incrementAndGet();
        synchronized (cacheLock) {
            if (!id.equals(cachedTrackId)) {
                lruCache.clear();
                cachedTrackId = id;
            }
        }
    }

    /** Returns a cached stretched buffer immediately if already prepared, or {@code null}. */
    public LoadedSectionAudio getCached(String trackId, String sectionId, double targetBpm) {
        StretchKey key = new StretchKey(trackId, sectionId, PaddedWrapStretcher.quantizedBpmTenths(targetBpm));
        synchronized (cacheLock) {
            return lruCache.get(key);
        }
    }

    public int cacheSize() {
        synchronized (cacheLock) {
            return lruCache.size();
        }
    }

    /** Cancels any pending background stretch generation (e.g., on native reset or track unload). */
    public void cancelPending() {
        generation.incrementAndGet();
    }

    /**
     * Schedules background padded-wrap stretching of all sections in {@code track} to {@code requestedBpm},
     * prioritizing {@code activeSectionIndex} first, then pre-stretching remaining sections.
     *
     * @return the clamped, quantized target BPM that will be produced
     */
    public double requestTrackStretch(
            RealLoopTrack track,
            List<LoadedSectionAudio> nativeSections,
            int activeSectionIndex,
            double requestedBpm,
            StretchCallback callback
    ) {
        Objects.requireNonNull(track, "track");
        Objects.requireNonNull(nativeSections, "nativeSections");
        Objects.requireNonNull(callback, "callback");

        double targetBpm = PaddedWrapStretcher.clampAndQuantizeBpm(track.bpm(), requestedBpm);
        long myGen = generation.incrementAndGet();

        if (nativeSections.isEmpty()) {
            callback.onStretchingChanged(false, targetBpm, "");
            return targetBpm;
        }

        // Build priority order: active section first, then remaining sections circularly
        int count = nativeSections.size();
        int safeActive = Math.clamp(activeSectionIndex, 0, count - 1);
        List<Integer> order = new ArrayList<>(count);
        for (int offset = 0; offset < count; offset++) {
            order.add((safeActive + offset) % count);
        }

        // Fast path: native BPM requires zero DSP
        if (Math.abs(targetBpm - track.bpm()) < 0.05) {
            for (int idx : order) {
                callback.onSectionReady(idx, track.bpm(), nativeSections.get(idx), idx == safeActive);
            }
            callback.onStretchingChanged(false, track.bpm(), "");
            return track.bpm();
        }

        // Check LRU hits immediately; collect cache misses
        List<Integer> misses = new ArrayList<>();
        for (int idx : order) {
            LoadedSectionAudio nativeSec = nativeSections.get(idx);
            LoadedSectionAudio cached = getCached(track.id(), nativeSec.section().id(), targetBpm);
            if (cached != null) {
                callback.onSectionReady(idx, targetBpm, cached, idx == safeActive);
            } else {
                misses.add(idx);
            }
        }

        if (misses.isEmpty()) {
            callback.onStretchingChanged(false, targetBpm, "");
            return targetBpm;
        }

        if (closed || worker.isShutdown()) {
            return targetBpm;
        }

        callback.onStretchingChanged(true, targetBpm, "");
        worker.submit(() -> {
            String errMsg = "";
            for (int idx : misses) {
                if (closed || generation.get() != myGen) {
                    return;
                }
                LoadedSectionAudio nativeSec = nativeSections.get(idx);
                try {
                    LoadedSectionAudio stretched = PaddedWrapStretcher.stretchSection(
                            nativeSec, track.bpm(), targetBpm, track.beatsPerBar(), stretcher);
                    if (closed || generation.get() != myGen) {
                        return;
                    }
                    StretchKey key = new StretchKey(
                            track.id(),
                            nativeSec.section().id(),
                            PaddedWrapStretcher.quantizedBpmTenths(targetBpm));
                    synchronized (cacheLock) {
                        if (track.id().equals(cachedTrackId) || cachedTrackId.isEmpty()) {
                            cachedTrackId = track.id();
                            lruCache.put(key, stretched);
                        }
                    }
                    callback.onSectionReady(idx, targetBpm, stretched, idx == safeActive);
                } catch (Exception ex) {
                    LOG.warn("Time-stretch failed for {} / {} @ {} BPM ({}): {}",
                            track.id(), nativeSec.section().id(), targetBpm, stretcher.backendName(), ex.getMessage());
                    errMsg = "Stretch error: " + ex.getMessage();
                    break;
                }
            }
            if (!closed && generation.get() == myGen) {
                callback.onStretchingChanged(false, targetBpm, errMsg);
            }
        });
        return targetBpm;
    }

    /** Blocks until currently queued background stretch tasks drain (for deterministic tests). */
    public void awaitIdle() {
        if (closed || worker.isShutdown()) {
            return;
        }
        try {
            Future<?> fence = worker.submit(() -> { });
            fence.get();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void close() {
        closed = true;
        generation.incrementAndGet();
        worker.shutdownNow();
    }
}
