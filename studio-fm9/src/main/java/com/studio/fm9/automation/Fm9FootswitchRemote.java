package com.studio.fm9.automation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.DeckAction;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.GhostAnchorAction;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.SceneBinding;
import com.studio.fm9.automation.Fm9SceneRemoteConfig.StemMixAction;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;
import com.studio.fm9.ui.Fm9WorkbenchController.HardwareSceneChangeEvent;
import com.studio.fm9.ui.Fm9WorkbenchController.HardwareSceneListener;

/**
 * Hands-free FM9 Footswitch Scene Remote (Phase B): turns physical FM9 Scene {@code 1..8}
 * stomps into {@code < 180 ms} Tab 1 Comp (Chords) ↔ Solo (Fretboard), MRT3 Prompt Ladder
 * ({@code "fm9-footswitch"} 20 s hold), Ghost Anchor, Real Loops Stem Mix, and Sync FX Role
 * Bank switches via decoupled callbacks.
 */
public final class Fm9FootswitchRemote implements HardwareSceneListener {

    private static final Logger LOG = LoggerFactory.getLogger(Fm9FootswitchRemote.class);

    /** Decoupled host-studio action callbacks so {@code studio-fm9} stays independent of {@code studio-app}. */
    public record Actions(
            Consumer<DeckAction> onDeckAction,
            Consumer<String> onJumpLadderRung,
            Consumer<Boolean> onSetGhostAnchor,
            Consumer<String> onSetStemMixWireKey,
            Consumer<String> onSelectRoleBankId
    ) {
        public static final Actions NOOP = new Actions(null, null, null, null, null);
    }

    private final Path configFile;
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

    private final Object lock = new Object();
    private boolean enabled;
    private Fm9SceneRemoteConfig config;
    private Actions actions = Actions.NOOP;
    private String lastTriggeredSummary = "Ready — stomp FM9 Scenes 1–8";
    private long lastTriggeredAtNanos = 0L;

    public Fm9FootswitchRemote(Path configFile, boolean initialEnabled) {
        this.configFile = configFile;
        this.enabled = initialEnabled;
        this.config = Fm9SceneRemoteConfig.loadOrDefault(configFile);
    }

    public void setActions(Actions actions) {
        synchronized (lock) {
            this.actions = actions != null ? actions : Actions.NOOP;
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

    public boolean isEnabled() {
        synchronized (lock) {
            return enabled;
        }
    }

    public void setEnabled(boolean enabled) {
        boolean changed;
        synchronized (lock) {
            changed = this.enabled != enabled;
            this.enabled = enabled;
        }
        if (changed) {
            notifyChangeListeners();
        }
    }

    public Fm9SceneRemoteConfig config() {
        synchronized (lock) {
            return config;
        }
    }

    public void setConfig(Fm9SceneRemoteConfig nextConfig) {
        if (nextConfig == null) {
            return;
        }
        synchronized (lock) {
            this.config = nextConfig;
        }
        persistQuietly(nextConfig);
        notifyChangeListeners();
    }

    public void updateSceneBinding(SceneBinding binding) {
        if (binding == null) {
            return;
        }
        Fm9SceneRemoteConfig updated;
        synchronized (lock) {
            updated = this.config.withBinding(binding);
            this.config = updated;
        }
        persistQuietly(updated);
        notifyChangeListeners();
    }

    /** Auto-populates Scene 1–8 bindings from live FM9 scene names and persists atomically. */
    public Fm9SceneRemoteConfig autoDetectFromScenes(List<Fm9SceneInfo> scenes, boolean fullRigCoupling) {
        Fm9SceneRemoteConfig detected = Fm9SceneRemoteConfig.autoDetectFromSceneNames(scenes, fullRigCoupling);
        setConfig(detected);
        return detected;
    }

    public String lastTriggeredSummary() {
        synchronized (lock) {
            return lastTriggeredSummary;
        }
    }

    public long lastTriggeredAtNanos() {
        synchronized (lock) {
            return lastTriggeredAtNanos;
        }
    }

    @Override
    public void onHardwareSceneChanged(HardwareSceneChangeEvent event) {
        if (event == null) {
            return;
        }
        SceneBinding binding;
        Actions act;
        synchronized (lock) {
            if (!enabled) {
                return;
            }
            binding = config.bindingForScene(event.newScene());
            act = actions;
        }
        if (binding == null || binding.isUnbound()) {
            String note = formatScenePrefix(event) + " (Keep)";
            synchronized (lock) {
                this.lastTriggeredSummary = note;
                this.lastTriggeredAtNanos = event.timestampNanos();
            }
            notifyChangeListeners();
            return;
        }

        List<String> executed = new ArrayList<>();

        if (binding.deckAction() != DeckAction.KEEP) {
            safeInvoke(act.onDeckAction(), binding.deckAction(), "deck");
            executed.add(binding.deckAction() == DeckAction.COMP_CHORDS ? "Comp Chords" : "Solo Fretboard");
        }
        if (!binding.ladderRungSpec().isEmpty()) {
            safeInvoke(act.onJumpLadderRung(), binding.ladderRungSpec(), "ladder");
            executed.add(capitalize(binding.ladderRungSpec()) + " (20s hold)");
        }
        if (binding.ghostAnchorAction() != GhostAnchorAction.KEEP) {
            boolean on = binding.ghostAnchorAction() == GhostAnchorAction.ON;
            safeInvoke(act.onSetGhostAnchor(), on, "ghostAnchor");
            executed.add("Ghost " + (on ? "ON" : "OFF"));
        }
        if (binding.stemMixAction() != StemMixAction.KEEP && !binding.stemMixAction().wireKey().isEmpty()) {
            safeInvoke(act.onSetStemMixWireKey(), binding.stemMixAction().wireKey(), "stemMix");
            executed.add(binding.stemMixAction().displayLabel());
        }
        if (!binding.fxRoleBankId().isEmpty()) {
            safeInvoke(act.onSelectRoleBankId(), binding.fxRoleBankId(), "roleBank");
            String bankName = Fm9BuiltinFxProfiles.builtinBanks().stream()
                    .filter(b -> b.id().equalsIgnoreCase(binding.fxRoleBankId()))
                    .map(b -> b.name())
                    .findFirst()
                    .orElse(binding.fxRoleBankId());
            executed.add(bankName);
        }

        String summary = formatScenePrefix(event) + " → " + String.join(" · ", executed);
        synchronized (lock) {
            this.lastTriggeredSummary = summary;
            this.lastTriggeredAtNanos = event.timestampNanos();
        }
        LOG.info("FM9 Footswitch Remote: {}", summary);
        notifyChangeListeners();
    }

    private static String formatScenePrefix(HardwareSceneChangeEvent event) {
        String name = event.sceneName() == null ? "" : event.sceneName().strip();
        if (name.isEmpty() || name.equalsIgnoreCase("Scene " + event.newScene())) {
            return "Sc " + event.newScene();
        }
        return "Sc " + event.newScene() + " (" + name + ")";
    }

    private static String capitalize(String s) {
        if (s == null || s.isBlank()) {
            return "";
        }
        String t = s.strip();
        return t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
    }

    private static <T> void safeInvoke(Consumer<T> fn, T value, String label) {
        if (fn == null) {
            return;
        }
        try {
            fn.accept(value);
        } catch (RuntimeException e) {
            LOG.warn("FM9 Footswitch Remote callback '{}' failed: {}", label, e.getMessage());
        }
    }

    private void persistQuietly(Fm9SceneRemoteConfig cfg) {
        if (configFile == null) {
            return;
        }
        try {
            cfg.saveAtomic(configFile);
        } catch (IOException e) {
            LOG.warn("Could not save FM9 scene remote config to {}: {}", configFile, e.getMessage());
        }
    }

    private void notifyChangeListeners() {
        for (Runnable r : changeListeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }
}
