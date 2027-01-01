package com.studio.app;

import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.mrt3.control.glide.GlideEngine;
import com.mrt3.control.glide.GlideSnapshot;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.StudioHarmonicCoordinator;
import com.studio.harmonic.realloops.PaddedWrapStretcher;
import com.studio.harmonic.realloops.RealLoopsBpmMode;

/**
 * Headless tempo conductor for Real Loops Phase 2 BPM Modes:
 * <ul>
 *   <li><b>{@link RealLoopsBpmMode#LOCKED}:</b> fixed native or manual BPM</li>
 *   <li><b>{@link RealLoopsBpmMode#TYPE_II_WANDER}:</b> phrase-quantized {@code ±1–2 BPM} nudges
 *       every {@code 4–8} bars within {@code ±corridorPct} (default {@code ±5%}), pre-rendered
 *       2 bars ahead, automatically frozen whenever {@code MrtConsolePanel.isGrooveLockActive()} is true</li>
 *   <li><b>{@link RealLoopsBpmMode#FOLLOW_PEAK}:</b> couples BPM smoothly to {@link GlideEngine}
 *       energy ({@code Quiet -5%}, {@code Groove 0%}, {@code Peak +6%}), phrase-quantized every 4 bars
 *       and auto-frozen under Groove Lock</li>
 *   <li><b>{@link RealLoopsBpmMode#MATCH_PROMPT}:</b> 1-click / reactive octave-aware BPM match
 *       to the active Prompt Roulette window (clamped safely to {@code ±15%})</li>
 * </ul>
 */
public final class RealLoopsTempoConductor implements AutoCloseable {

    private static final double FOLLOW_PEAK_QUIET_OFFSET_PCT = -5.0;
    private static final double FOLLOW_PEAK_NEUTRAL_ENERGY = 0.45;
    private static final double FOLLOW_PEAK_PEAK_OFFSET_PCT = 6.0;
    private static final int PRE_RENDER_LOOKAHEAD_BARS = 2;

    private final StudioHarmonicCoordinator coordinator;
    private final GlideEngine glideEngine;
    private final BooleanSupplier grooveLockSupplier;
    private final Random rng;
    private final Consumer<GlideSnapshot> glideListener;
    private final List<AutoCloseable> subscriptions;

    private final Object lock = new Object();
    private RealLoopsBpmMode mode = RealLoopsBpmMode.LOCKED;
    private double wanderCorridorPct;
    private double latestGlideEnergy = FOLLOW_PEAK_NEUTRAL_ENERGY;
    private double latestPromptBpm;
    private String latestPromptSong = "";

    private int lastBarIndex = -1;
    private long cumulativeBars;
    private long nextWanderBar = 4L;
    private boolean wanderPreRendered;
    private long nextFollowPeakBar = 4L;
    private boolean followPeakPreRendered;
    private String lastTrackTitle = "";
    private volatile boolean closed;

    public RealLoopsTempoConductor(
            StudioHarmonicCoordinator coordinator,
            GlideEngine glideEngine,
            BooleanSupplier grooveLockSupplier,
            StudioEventBus bus,
            double initialWanderCorridorPct
    ) {
        this(coordinator, glideEngine, grooveLockSupplier, bus, initialWanderCorridorPct, new Random());
    }

    /** Constructor accepting a seeded {@link Random} for deterministic unit testing. */
    public RealLoopsTempoConductor(
            StudioHarmonicCoordinator coordinator,
            GlideEngine glideEngine,
            BooleanSupplier grooveLockSupplier,
            StudioEventBus bus,
            double initialWanderCorridorPct,
            Random rng
    ) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.glideEngine = glideEngine;
        this.grooveLockSupplier = grooveLockSupplier != null ? grooveLockSupplier : () -> false;
        this.wanderCorridorPct = Math.clamp(
                Double.isFinite(initialWanderCorridorPct) ? initialWanderCorridorPct : 5.0,
                1.0, 12.0);
        this.rng = rng != null ? rng : new Random();

        this.glideListener = snap -> {
            if (snap != null && Double.isFinite(snap.normalizedPos())) {
                synchronized (lock) {
                    latestGlideEnergy = Math.clamp(snap.normalizedPos(), 0.0, 1.0);
                }
            }
        };
        if (this.glideEngine != null) {
            this.glideEngine.addListener(glideListener);
        }

        this.subscriptions = List.of(
                bus.subscribe(StudioEvent.BeatTickEvent.class, DeliveryMode.SYNC, this::onBeatTick),
                bus.subscribe(StudioEvent.PromptSelectedEvent.class, DeliveryMode.SYNC, this::onPromptSelected),
                bus.subscribe(StudioEvent.HarmonicEngineChangedEvent.class, DeliveryMode.SYNC, this::onEngineChanged)
        );
    }

    public RealLoopsBpmMode mode() {
        synchronized (lock) {
            return mode;
        }
    }

    public double wanderCorridorPct() {
        synchronized (lock) {
            return wanderCorridorPct;
        }
    }

    public double latestPromptBpm() {
        synchronized (lock) {
            return latestPromptBpm;
        }
    }

    public void setWanderCorridorPct(double pct) {
        double clamped = Math.clamp(Double.isFinite(pct) ? pct : 5.0, 1.0, 12.0);
        RealLoopsBpmMode curMode;
        synchronized (lock) {
            this.wanderCorridorPct = clamped;
            curMode = this.mode;
        }
        if (curMode == RealLoopsBpmMode.TYPE_II_WANDER && coordinator.isRealLoopsActive()) {
            coordinator.realLooper().setBpmModeStatus(curMode.wireKey(),
                    String.format("Wander ±%.0f%%", clamped));
        }
    }

    /** Switches active BPM Mode and immediately applies initial mode behavior / status badge. */
    public void setMode(RealLoopsBpmMode nextMode) {
        if (nextMode == null) {
            return;
        }
        double promptBpmSnap;
        String promptSongSnap;
        double energySnap;
        double corridorSnap;
        synchronized (lock) {
            this.mode = nextMode;
            this.wanderPreRendered = false;
            this.followPeakPreRendered = false;
            this.nextWanderBar = this.cumulativeBars + nextWanderIntervalLocked();
            this.nextFollowPeakBar = this.cumulativeBars + 4L;
            promptBpmSnap = this.latestPromptBpm;
            promptSongSnap = this.latestPromptSong;
            energySnap = this.latestGlideEnergy;
            corridorSnap = this.wanderCorridorPct;
        }

        if (!coordinator.isRealLoopsActive()) {
            coordinator.realLooper().setBpmModeStatus(nextMode.wireKey(), "");
            return;
        }

        switch (nextMode) {
            case LOCKED -> coordinator.realLooper().setBpmModeStatus(nextMode.wireKey(), "");
            case TYPE_II_WANDER -> {
                if (grooveLockSupplier.getAsBoolean()) {
                    coordinator.realLooper().setBpmModeStatus(nextMode.wireKey(), "Wander frozen (Groove Lock)");
                } else {
                    coordinator.realLooper().setBpmModeStatus(nextMode.wireKey(),
                            String.format("Wander ±%.0f%%", corridorSnap));
                }
            }
            case FOLLOW_PEAK -> {
                if (grooveLockSupplier.getAsBoolean()) {
                    coordinator.realLooper().setBpmModeStatus(nextMode.wireKey(), "Follow Peak frozen (Groove Lock)");
                } else {
                    double target = followPeakBpmForEnergy(coordinator.realLoopsNativeBpm(), energySnap);
                    coordinator.setRealLoopsTargetBpm(target);
                    coordinator.realLooper().setBpmModeStatus(nextMode.wireKey(),
                            String.format("Follow Peak (%.0f%%)", energySnap * 100.0));
                }
            }
            case MATCH_PROMPT -> applyMatchPrompt(promptBpmSnap, promptSongSnap);
        }
    }

    /** Handles direct manual BPM changes from the transport spinner or footswitch. */
    public double setManualTargetBpm(double requestedBpm) {
        synchronized (lock) {
            if (mode == RealLoopsBpmMode.MATCH_PROMPT) {
                mode = RealLoopsBpmMode.LOCKED;
            } else if (mode == RealLoopsBpmMode.TYPE_II_WANDER) {
                nextWanderBar = cumulativeBars + 4L;
                wanderPreRendered = false;
            } else if (mode == RealLoopsBpmMode.FOLLOW_PEAK) {
                nextFollowPeakBar = cumulativeBars + 4L;
                followPeakPreRendered = false;
            }
        }
        double clamped = coordinator.setRealLoopsTargetBpm(requestedBpm);
        if (mode() == RealLoopsBpmMode.LOCKED) {
            coordinator.realLooper().setBpmModeStatus(RealLoopsBpmMode.LOCKED.wireKey(), "");
        }
        return clamped;
    }

    /** Resets BPM cleanly back to the loaded track's native tempo. */
    public double resetToNativeBpm() {
        synchronized (lock) {
            if (mode == RealLoopsBpmMode.MATCH_PROMPT) {
                mode = RealLoopsBpmMode.LOCKED;
            }
            wanderPreRendered = false;
            followPeakPreRendered = false;
            nextWanderBar = cumulativeBars + 4L;
            nextFollowPeakBar = cumulativeBars + 4L;
        }
        double nativeBpm = coordinator.resetRealLoopsBpm();
        coordinator.realLooper().setBpmModeStatus(mode().wireKey(), "");
        return nativeBpm;
    }

    /** Explicit 1-click Match Prompt helper (returns target BPM applied, or native if no prompt yet). */
    public double matchLatestPromptNow() {
        setMode(RealLoopsBpmMode.MATCH_PROMPT);
        return coordinator.realLoopsTargetBpm();
    }

    /** Updates Glide energy directly (helpful for unit tests without a running GlideEngine). */
    void setObservedGlideEnergyForTest(double normalizedEnergy) {
        synchronized (lock) {
            this.latestGlideEnergy = Math.clamp(normalizedEnergy, 0.0, 1.0);
        }
    }

    // --------------------------------------------------- Pure Tempo Math Helpers

    /**
     * Maps normalized Glide energy ({@code 0.0..1.0}) to target BPM:
     * {@code Quiet (0.0) = -5%}, {@code Groove (0.45) = 0%}, {@code Peak (1.0) = +6%}.
     */
    public static double followPeakBpmForEnergy(double nativeBpm, double normalizedEnergy) {
        double e = Math.clamp(Double.isFinite(normalizedEnergy) ? normalizedEnergy : FOLLOW_PEAK_NEUTRAL_ENERGY,
                0.0, 1.0);
        double pct;
        if (e <= FOLLOW_PEAK_NEUTRAL_ENERGY) {
            double t = e / FOLLOW_PEAK_NEUTRAL_ENERGY;
            pct = FOLLOW_PEAK_QUIET_OFFSET_PCT * (1.0 - t);
        } else {
            double t = (e - FOLLOW_PEAK_NEUTRAL_ENERGY) / (1.0 - FOLLOW_PEAK_NEUTRAL_ENERGY);
            pct = FOLLOW_PEAK_PEAK_OFFSET_PCT * t;
        }
        return PaddedWrapStretcher.clampAndQuantizeBpm(nativeBpm, nativeBpm * (1.0 + pct / 100.0));
    }

    /**
     * Octave-aware Prompt Roulette BPM matcher: chooses whichever of
     * {@code {promptBpm, promptBpm * 2, promptBpm / 2}} sits closest to {@code nativeBpm},
     * then clamps and quantizes safely within {@code ±15%}.
     */
    public static double matchPromptBpm(double nativeBpm, double promptBpm) {
        if (!Double.isFinite(nativeBpm) || nativeBpm <= 0.0) {
            return 120.0;
        }
        if (!Double.isFinite(promptBpm) || promptBpm <= 0.0) {
            return nativeBpm;
        }
        double[] candidates = {promptBpm, promptBpm * 2.0, promptBpm * 0.5};
        double best = promptBpm;
        double bestLogDist = Double.POSITIVE_INFINITY;
        for (double c : candidates) {
            if (c <= 0.0) {
                continue;
            }
            double logDist = Math.abs(Math.log(c / nativeBpm));
            if (logDist < bestLogDist) {
                bestLogDist = logDist;
                best = c;
            }
        }
        return PaddedWrapStretcher.clampAndQuantizeBpm(nativeBpm, best);
    }

    // --------------------------------------------------- Event Bus Subscriptions

    private void onEngineChanged(StudioEvent.HarmonicEngineChangedEvent ev) {
        if (closed) {
            return;
        }
        if (!ev.isRealLoopsActive()) {
            return;
        }
        RealLoopsBpmMode curMode;
        double promptBpmSnap;
        String promptSongSnap;
        boolean trackChanged;
        synchronized (lock) {
            trackChanged = !ev.trackTitle().equals(lastTrackTitle);
            if (trackChanged) {
                lastTrackTitle = ev.trackTitle();
                lastBarIndex = -1;
                cumulativeBars = 0L;
                wanderPreRendered = false;
                followPeakPreRendered = false;
                nextWanderBar = nextWanderIntervalLocked();
                nextFollowPeakBar = 4L;
            }
            curMode = mode;
            promptBpmSnap = latestPromptBpm;
            promptSongSnap = latestPromptSong;
        }
        if (trackChanged && !coordinator.realLooper().isLiveBed()
                && curMode == RealLoopsBpmMode.MATCH_PROMPT && promptBpmSnap > 0.0) {
            applyMatchPrompt(promptBpmSnap, promptSongSnap);
        }
    }

    private void onPromptSelected(StudioEvent.PromptSelectedEvent ev) {
        if (closed || ev == null || ev.bpm() <= 0.0) {
            return;
        }
        boolean autoMatch;
        synchronized (lock) {
            this.latestPromptBpm = ev.bpm();
            this.latestPromptSong = ev.song() == null ? "" : ev.song();
            autoMatch = (this.mode == RealLoopsBpmMode.MATCH_PROMPT) && coordinator.isRealLoopsActive();
        }
        if (autoMatch && !coordinator.realLooper().isLiveBed()) {
            applyMatchPrompt(ev.bpm(), ev.song());
        }
    }

    private void onBeatTick(StudioEvent.BeatTickEvent tick) {
        if (closed || tick == null || !tick.playing() || !coordinator.isRealLoopsActive()
                || coordinator.realLooper().isLiveBed()) {
            return;
        }
        RealLoopsBpmMode curMode;
        boolean advancedBar = false;
        long curBars;
        synchronized (lock) {
            if (tick.barIndex() != lastBarIndex) {
                if (lastBarIndex >= 0) {
                    cumulativeBars++;
                    advancedBar = true;
                }
                lastBarIndex = tick.barIndex();
            }
            curMode = mode;
            curBars = cumulativeBars;
        }
        if (!advancedBar) {
            return;
        }
        if (curMode == RealLoopsBpmMode.TYPE_II_WANDER) {
            evaluateTypeIIWander(curBars);
        } else if (curMode == RealLoopsBpmMode.FOLLOW_PEAK) {
            evaluateFollowPeak(curBars);
        }
    }

    private void evaluateTypeIIWander(long curBars) {
        boolean frozen = grooveLockSupplier.getAsBoolean();
        if (frozen) {
            synchronized (lock) {
                nextWanderBar = Math.max(nextWanderBar, curBars + PRE_RENDER_LOOKAHEAD_BARS);
                wanderPreRendered = false;
            }
            coordinator.realLooper().setBpmModeStatus(
                    RealLoopsBpmMode.TYPE_II_WANDER.wireKey(),
                    "Wander frozen (Groove Lock)");
            return;
        }

        boolean shouldPreRender = false;
        double corridorPct;
        synchronized (lock) {
            corridorPct = wanderCorridorPct;
            if (!wanderPreRendered && curBars >= nextWanderBar - PRE_RENDER_LOOKAHEAD_BARS) {
                wanderPreRendered = true;
                shouldPreRender = true;
            }
            if (curBars >= nextWanderBar) {
                nextWanderBar = curBars + nextWanderIntervalLocked();
                wanderPreRendered = false;
            }
        }

        if (shouldPreRender) {
            double nativeBpm = coordinator.realLoopsNativeBpm();
            double curTarget = coordinator.realLoopsTargetBpm();
            double nextBpm = pickNextWanderBpm(nativeBpm, curTarget, corridorPct);
            coordinator.setRealLoopsTargetBpm(nextBpm);
            coordinator.realLooper().setBpmModeStatus(
                    RealLoopsBpmMode.TYPE_II_WANDER.wireKey(),
                    String.format("Wander -> %.1f BPM", nextBpm));
        } else {
            coordinator.realLooper().setBpmModeStatus(
                    RealLoopsBpmMode.TYPE_II_WANDER.wireKey(),
                    String.format("Wander ±%.0f%%", corridorPct));
        }
    }

    private void evaluateFollowPeak(long curBars) {
        boolean frozen = grooveLockSupplier.getAsBoolean();
        if (frozen) {
            synchronized (lock) {
                nextFollowPeakBar = Math.max(nextFollowPeakBar, curBars + PRE_RENDER_LOOKAHEAD_BARS);
                followPeakPreRendered = false;
            }
            coordinator.realLooper().setBpmModeStatus(
                    RealLoopsBpmMode.FOLLOW_PEAK.wireKey(),
                    "Follow Peak frozen (Groove Lock)");
            return;
        }

        boolean shouldPreRender = false;
        double energySnap;
        synchronized (lock) {
            energySnap = latestGlideEnergy;
            if (!followPeakPreRendered && curBars >= nextFollowPeakBar - PRE_RENDER_LOOKAHEAD_BARS) {
                followPeakPreRendered = true;
                shouldPreRender = true;
            }
            if (curBars >= nextFollowPeakBar) {
                nextFollowPeakBar = curBars + 4L;
                followPeakPreRendered = false;
            }
        }

        if (shouldPreRender) {
            double target = followPeakBpmForEnergy(coordinator.realLoopsNativeBpm(), energySnap);
            if (Math.abs(target - coordinator.realLoopsTargetBpm()) >= 0.45) {
                coordinator.setRealLoopsTargetBpm(target);
            }
            coordinator.realLooper().setBpmModeStatus(
                    RealLoopsBpmMode.FOLLOW_PEAK.wireKey(),
                    String.format("Follow Peak (%.0f%%)", energySnap * 100.0));
        }
    }

    private void applyMatchPrompt(double promptBpm, String song) {
        if (promptBpm <= 0.0) {
            coordinator.realLooper().setBpmModeStatus(
                    RealLoopsBpmMode.MATCH_PROMPT.wireKey(),
                    "Waiting for Prompt Roulette BPM…");
            return;
        }
        double nativeBpm = coordinator.realLoopsNativeBpm();
        double matched = matchPromptBpm(nativeBpm, promptBpm);
        coordinator.setRealLoopsTargetBpm(matched);
        String label = (song == null || song.isBlank())
                ? String.format("Matched %.0f -> %.1f BPM", promptBpm, matched)
                : String.format("Matched %.0f BPM (%s)", promptBpm, shorten(song, 14));
        coordinator.realLooper().setBpmModeStatus(RealLoopsBpmMode.MATCH_PROMPT.wireKey(), label);
    }

    private double pickNextWanderBpm(double nativeBpm, double curBpm, double corridorPct) {
        double minBpm = Math.max(nativeBpm * PaddedWrapStretcher.MIN_BPM_RATIO,
                nativeBpm * (1.0 - corridorPct / 100.0));
        double maxBpm = Math.min(nativeBpm * PaddedWrapStretcher.MAX_BPM_RATIO,
                nativeBpm * (1.0 + corridorPct / 100.0));

        // Gentle organic 1.0, 1.5, or 2.0 BPM step with soft mean reversion inside the corridor
        double step = 1.0 + 0.5 * rng.nextInt(3);
        int dir;
        if (curBpm >= maxBpm - 0.5) {
            dir = -1;
        } else if (curBpm <= minBpm + 0.5) {
            dir = 1;
        } else {
            double halfSpan = Math.max(0.5, (maxBpm - minBpm) * 0.5);
            double normOffset = Math.clamp((curBpm - nativeBpm) / halfSpan, -1.0, 1.0);
            double probUp = 0.5 - 0.30 * normOffset;
            dir = rng.nextDouble() < probUp ? 1 : -1;
        }
        double candidate = Math.clamp(curBpm + dir * step, minBpm, maxBpm);
        double quantized = PaddedWrapStretcher.clampAndQuantizeBpm(nativeBpm, candidate);
        if (Math.abs(quantized - curBpm) < 0.25) {
            candidate = Math.clamp(curBpm - dir * step, minBpm, maxBpm);
            quantized = PaddedWrapStretcher.clampAndQuantizeBpm(nativeBpm, candidate);
        }
        return Math.clamp(quantized, minBpm, maxBpm);
    }

    private long nextWanderIntervalLocked() {
        return 4L + rng.nextInt(5); // 4..8 bars
    }

    private static String shorten(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        String trimmed = s.strip();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen - 1) + "…";
    }

    @Override
    public void close() {
        closed = true;
        if (glideEngine != null) {
            glideEngine.removeListener(glideListener);
        }
        for (AutoCloseable sub : subscriptions) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
    }
}
