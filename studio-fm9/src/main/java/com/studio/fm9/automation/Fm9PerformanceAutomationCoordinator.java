package com.studio.fm9.automation;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;

import com.studio.events.StudioEventBus;
import com.studio.fm9.Fm9RigApi.FullRigSnapshot;
import com.studio.fm9.automation.Fm9EnergySyncEngine.EnergySyncStatus;
import com.studio.fm9.automation.Fm9PhraseClockAndArcs.PhraseFxStatus;
import com.studio.fm9.catalog.Fm9UnifiedCatalog;

/**
 * Unified Performance Automation facade owned by {@code Fm9WorkbenchController}, uniting
 * {@link Fm9ParameterArbitrator}, {@link Fm9FootswitchRemote}, {@link Fm9EnergySyncEngine},
 * {@link Fm9PhraseClockAndArcs}, and {@link Fm9HarmonicTensionAnalyzer} behind a single
 * immutable {@link AutomationStatusSnapshot} and 1-click {@link #panicDisableAll()} safety valve.
 */
public final class Fm9PerformanceAutomationCoordinator implements AutoCloseable {

    public record AutomationStatusSnapshot(
            int activeFeatureCount,
            boolean activeModulatorsRunning,
            String headerBadgeText,
            String stripTooltipText,
            Fm9PerformanceAutomationConfig config,
            EnergySyncStatus energyStatus,
            PhraseFxStatus phraseStatus,
            String footswitchLastSummary
    ) {
        public AutomationStatusSnapshot {
            headerBadgeText = headerBadgeText == null ? "Auto Off" : headerBadgeText;
            stripTooltipText = stripTooltipText == null ? "" : stripTooltipText;
            footswitchLastSummary = footswitchLastSummary == null ? "" : footswitchLastSummary;
        }
    }

    private final Fm9ParameterArbitrator arbitrator;
    private final Fm9FootswitchRemote footswitchRemote;
    private final Fm9EnergySyncEngine energySync;
    private final Fm9PhraseClockAndArcs phraseFx;
    private final Consumer<Boolean> onSceneProbeNeededChanged;
    private final List<Consumer<AutomationStatusSnapshot>> statusListeners = new CopyOnWriteArrayList<>();

    private final Object lock = new Object();
    private Fm9PerformanceAutomationConfig config = Fm9PerformanceAutomationConfig.defaults()
            .withFootswitchRemoteEnabled(false);
    private Consumer<Fm9PerformanceAutomationConfig> onPersistConfig;
    private volatile boolean closed = false;

    public Fm9PerformanceAutomationCoordinator(
            Fm9ParameterArbitrator arbitrator,
            Fm9FootswitchRemote footswitchRemote,
            Fm9UnifiedCatalog catalog,
            StudioEventBus bus,
            IntConsumer onCommandBeat1Scene,
            DoubleSupplier footswitchHoldRemainingSecSupplier,
            Consumer<Boolean> onSceneProbeNeededChanged
    ) {
        this.arbitrator = Objects.requireNonNull(arbitrator, "arbitrator");
        this.footswitchRemote = Objects.requireNonNull(footswitchRemote, "footswitchRemote");
        this.onSceneProbeNeededChanged = onSceneProbeNeededChanged != null
                ? onSceneProbeNeededChanged : ignored -> { };
        this.energySync = new Fm9EnergySyncEngine(
                arbitrator, catalog, bus, onCommandBeat1Scene, footswitchHoldRemainingSecSupplier);
        this.phraseFx = new Fm9PhraseClockAndArcs(arbitrator, catalog, bus);

        this.footswitchRemote.addChangeListener(this::notifyStatusListeners);
        this.energySync.addStatusListener(this::notifyStatusListeners);
        this.phraseFx.addStatusListener(this::notifyStatusListeners);
    }

    public Fm9ParameterArbitrator arbitrator() {
        return arbitrator;
    }

    public Fm9FootswitchRemote footswitchRemote() {
        return footswitchRemote;
    }

    public Fm9EnergySyncEngine energySync() {
        return energySync;
    }

    public Fm9PhraseClockAndArcs phraseFx() {
        return phraseFx;
    }

    public void addStatusListener(Consumer<AutomationStatusSnapshot> listener) {
        if (listener != null) {
            statusListeners.add(listener);
        }
    }

    public void removeStatusListener(Consumer<AutomationStatusSnapshot> listener) {
        statusListeners.remove(listener);
    }

    /** Applies initial persisted configuration and attaches the persistence callback. */
    public void configureInitial(
            Fm9PerformanceAutomationConfig initialConfig,
            Consumer<Fm9PerformanceAutomationConfig> onPersist
    ) {
        synchronized (lock) {
            this.onPersistConfig = onPersist;
        }
        applyConfigInternal(initialConfig != null ? initialConfig : Fm9PerformanceAutomationConfig.defaults(), false);
    }

    public Fm9PerformanceAutomationConfig config() {
        synchronized (lock) {
            return config;
        }
    }

    /** Updates configuration live across all engines, updates 0x0C probe gating, and persists. */
    public void setConfig(Fm9PerformanceAutomationConfig nextConfig) {
        if (nextConfig == null || closed) {
            return;
        }
        applyConfigInternal(nextConfig, true);
    }

    /**
     * 1-Click Panic Off: immediately disables Sync Energy &amp; Phrase/Tension FX modulators,
     * clears all Arbitrator modulation slots, and restores exact hardware baselines.
     */
    public void panicDisableAll() {
        Fm9PerformanceAutomationConfig next;
        synchronized (lock) {
            next = this.config.withAllModulatorsDisabled();
        }
        applyConfigInternal(next, true);
        arbitrator.clearAllAndRestoreAsync();
    }

    public void onRigSnapshotUpdated(FullRigSnapshot snapshot) {
        if (closed) {
            return;
        }
        arbitrator.onRigSnapshotUpdated(snapshot);
        energySync.onRigSnapshotUpdated(snapshot);
        phraseFx.onRigSnapshotUpdated(snapshot);
        notifyStatusListeners();
    }

    public void onPauseReleased() {
        if (!closed) {
            arbitrator.onPauseReleased();
        }
    }

    public void invalidateBaselines() {
        if (!closed) {
            arbitrator.invalidateBaselines();
        }
    }

    public AutomationStatusSnapshot statusSnapshot() {
        Fm9PerformanceAutomationConfig cfg;
        synchronized (lock) {
            cfg = this.config;
        }
        EnergySyncStatus eStatus = energySync.status();
        PhraseFxStatus pStatus = phraseFx.status();
        String fsSummary = footswitchRemote.lastTriggeredSummary();
        int activeCount = cfg.activeEngineCount();
        boolean modRunning = cfg.hasActiveModulator();

        String badge = activeCount > 0 ? ("⚡ Auto (" + activeCount + ")") : "Auto Off";
        StringBuilder tip = new StringBuilder();
        if (cfg.syncEnergyEnabled()) {
            tip.append("Sync Energy: ").append(cfg.energyMorphPreset().displayLabel())
                    .append(String.format(java.util.Locale.ROOT, " (%.0f%%)", eStatus.smoothedEnergy() * 100.0));
        }
        if (cfg.phraseFxEnabled()) {
            if (!tip.isEmpty()) {
                tip.append(" | ");
            }
            tip.append("Phrase FX: ").append(pStatus.telemetrySummary());
        }
        if (cfg.footswitchRemoteEnabled()) {
            if (!tip.isEmpty()) {
                tip.append(" | ");
            }
            tip.append("Footswitch: ").append(fsSummary);
        }
        if (tip.isEmpty()) {
            tip.append("FM9 Performance Automation Off (click to configure)");
        }
        return new AutomationStatusSnapshot(
                activeCount,
                modRunning,
                badge,
                tip.toString(),
                cfg,
                eStatus,
                pStatus,
                fsSummary
        );
    }

    private void applyConfigInternal(Fm9PerformanceAutomationConfig next, boolean persist) {
        Consumer<Fm9PerformanceAutomationConfig> persistCb;
        synchronized (lock) {
            this.config = next;
            persistCb = this.onPersistConfig;
        }
        footswitchRemote.setEnabled(next.footswitchRemoteEnabled());
        energySync.configure(
                next.syncEnergyEnabled(),
                next.energyMorphPreset(),
                next.energyIntensityPct(),
                next.energyBeat1SceneEnabled()
        );
        phraseFx.configure(
                next.phraseFxEnabled(),
                next.turnaroundBloomEnabled(),
                next.turnaroundSendMode(),
                next.auxSendIdleFloorPct(),
                next.phraseLengthMode(),
                next.harmonicTensionEnabled(),
                next.harmonicTensionPreset(),
                next.longArcEnabled(),
                next.longArcBars(),
                next.phraseIntensityPct()
        );
        // Guardrail 3: only schedule 180 ms 0x0C probe when Footswitch Remote or Beat-1 Scene Switch is ON!
        onSceneProbeNeededChanged.accept(next.needsSceneProbe());

        if (persist && persistCb != null) {
            try {
                persistCb.accept(next);
            } catch (RuntimeException ignored) {
            }
        }
        notifyStatusListeners();
    }

    private void notifyStatusListeners() {
        if (closed) {
            return;
        }
        AutomationStatusSnapshot snap = statusSnapshot();
        for (Consumer<AutomationStatusSnapshot> l : statusListeners) {
            try {
                l.accept(snap);
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        phraseFx.close();
        energySync.close();
    }
}
