package com.studio.app.fretboard;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

import com.studio.events.FretboardViewProfileSnapshot;

/**
 * Thread-safe owner of the live {@link FretboardViewProfileSnapshot}, mutated
 * exclusively via {@link AtomicReference#updateAndGet} + immutable {@code with...}
 * copy methods (matching {@code ChordVoicingService}).
 */
public final class FretboardViewService {

    private final AtomicReference<FretboardViewProfileSnapshot> snapshot =
            new AtomicReference<>(FretboardViewProfileSnapshot.defaults());
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

    public FretboardViewService() {
    }

    public FretboardViewService(FretboardViewProfileSnapshot initial) {
        if (initial != null) {
            this.snapshot.set(initial);
        }
    }

    public void addChangeListener(Runnable listener) {
        if (listener != null) {
            changeListeners.add(listener);
        }
    }

    public void removeChangeListener(Runnable listener) {
        changeListeners.remove(listener);
    }

    public FretboardViewProfileSnapshot captureSnapshot() {
        return snapshot.get();
    }

    public void loadSnapshot(FretboardViewProfileSnapshot next) {
        FretboardViewProfileSnapshot resolved = next == null
                ? FretboardViewProfileSnapshot.defaults()
                : next;
        mutate(cur -> resolved);
    }

    public void setFloorMode(String floorMode) {
        mutate(cur -> cur.withFloorMode(floorMode));
    }

    public void setFocusMode(String focusMode) {
        mutate(cur -> cur.withFocusMode(focusMode));
    }

    /**
     * Snaps a 5-fret {@code custom_zone} spotlight centered around {@code clickedFret},
     * or clears back to {@code full} if that exact custom zone is already active.
     */
    public void toggleCustomZoneCenteredAt(int clickedFret) {
        mutate(cur -> {
            int maxStart = Math.max(cur.startFret(), cur.endFret() - 4);
            int targetStart = Math.clamp(clickedFret - 2, cur.startFret(), maxStart);
            if (FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE.equals(cur.focusMode())
                    && cur.customZoneStartFret() == targetStart) {
                return cur.withFocusMode(FretboardViewProfileSnapshot.FOCUS_FULL);
            }
            return cur.withCustomZone(targetStart);
        });
    }

    public void setFretRange(int startFret, int endFret) {
        mutate(cur -> cur.withFretRange(startFret, endFret));
    }

    public void setNextChordMode(String nextChordMode) {
        mutate(cur -> cur.withNextChordMode(nextChordMode));
    }

    /** Cycles next-chord lookahead: {@code off -> guides -> all -> off}. */
    public void cycleNextChordMode() {
        mutate(cur -> switch (cur.nextChordMode()) {
            case FretboardViewProfileSnapshot.NEXT_OFF ->
                    cur.withNextChordMode(FretboardViewProfileSnapshot.NEXT_GUIDES);
            case FretboardViewProfileSnapshot.NEXT_GUIDES ->
                    cur.withNextChordMode(FretboardViewProfileSnapshot.NEXT_ALL);
            default ->
                    cur.withNextChordMode(FretboardViewProfileSnapshot.NEXT_OFF);
        });
    }

    public void setNextChordLeadBeats(int leadBeats) {
        mutate(cur -> cur.withNextChordLeadBeats(leadBeats));
    }

    public void setShowVoiceLeadArrows(boolean show) {
        mutate(cur -> cur.withShowVoiceLeadArrows(show));
    }

    public void setShowActiveVoicing(boolean show) {
        mutate(cur -> cur.withShowActiveVoicing(show));
    }

    public void setShowMoneyNote(boolean show) {
        mutate(cur -> cur.withShowMoneyNote(show));
    }

    public void setLabelMode(String labelMode) {
        mutate(cur -> cur.withLabelMode(labelMode));
    }

    public void setKeyOverride(String tonic, String mode) {
        mutate(cur -> cur.withKeyOverride(tonic, mode));
    }

    public void clearKeyOverride() {
        mutate(cur -> cur.withKeyOverride("", ""));
    }

    private void mutate(UnaryOperator<FretboardViewProfileSnapshot> updater) {
        boolean[] changed = { false };
        snapshot.updateAndGet(cur -> {
            FretboardViewProfileSnapshot next = updater.apply(cur);
            if (next == null || Objects.equals(cur, next)) {
                changed[0] = false;
                return cur;
            }
            changed[0] = true;
            return next;
        });
        if (changed[0]) {
            fireChanged();
        }
    }

    private void fireChanged() {
        for (Runnable r : changeListeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }
}
