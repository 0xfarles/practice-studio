package com.studio.harmonic;

import com.studio.events.StudioEvent;

/**
 * Deterministic ear-training Audiation Lock state machine.
 *
 * <p>When enabled, shows harmonic visual cues for {@code visibleBars} bars and
 * then blanks the chord chart &amp; fretboard targets for {@code hiddenBars} bars
 * before revealing again, with momentary {@code peeking} override.
 */
public final class AudiationController {

    private boolean enabled;
    private int visibleBars = 4;
    private int hiddenBars = 4;
    private boolean peeking;
    private int currentBarIndex;
    private boolean lastBlanked;

    public synchronized void configure(boolean enabled, int visibleBars, int hiddenBars) {
        this.enabled = enabled;
        this.visibleBars = Math.max(1, visibleBars);
        this.hiddenBars = Math.max(1, hiddenBars);
    }

    public synchronized StudioEvent.AudiationVisibilityEvent setEnabled(boolean enabled, long nowNanos) {
        this.enabled = enabled;
        return snapshot(nowNanos);
    }

    public synchronized StudioEvent.AudiationVisibilityEvent setPeeking(boolean peeking, long nowNanos) {
        this.peeking = peeking;
        return snapshot(nowNanos);
    }

    /**
     * Advances to {@code barIndex}; returns an event whenever visibility or bar-in-cycle changed.
     */
    public synchronized StudioEvent.AudiationVisibilityEvent onBar(int barIndex, long nowNanos) {
        int bar = Math.max(0, barIndex);
        boolean changed = (bar != currentBarIndex) || (isBlanked() != lastBlanked);
        this.currentBarIndex = bar;
        boolean nowBlanked = isBlanked();
        this.lastBlanked = nowBlanked;
        return changed ? snapshot(nowNanos) : null;
    }

    public synchronized boolean isEnabled() {
        return enabled;
    }

    public synchronized boolean isBlanked() {
        if (!enabled || peeking) {
            return false;
        }
        int cycle = visibleBars + hiddenBars;
        int pos = Math.floorMod(currentBarIndex, cycle);
        return pos >= visibleBars;
    }

    public synchronized StudioEvent.AudiationVisibilityEvent snapshot(long nowNanos) {
        int cycle = visibleBars + hiddenBars;
        int pos = Math.floorMod(currentBarIndex, cycle);
        return new StudioEvent.AudiationVisibilityEvent(
                enabled,
                isBlanked(),
                peeking,
                pos,
                cycle,
                nowNanos
        );
    }
}
