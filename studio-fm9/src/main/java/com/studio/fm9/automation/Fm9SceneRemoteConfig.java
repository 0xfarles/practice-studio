package com.studio.fm9.automation;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.studio.events.StudioSettings;
import com.studio.fm9.Fm9Models.Fm9SceneInfo;
import com.studio.fm9.fx.Fm9BuiltinFxProfiles;

/**
 * Pure JSON-serializable Scene 1–8 → Practice Studio action map for the FM9 Footswitch
 * Scene Remote, persisted atomically to {@code ~/.practice-studio/fm9-scene-remote.json}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9SceneRemoteConfig(
        int schemaVersion,
        List<SceneBinding> bindings
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String DEFAULT_FILE_NAME = "fm9-scene-remote.json";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public enum DeckAction {
        KEEP("Keep"),
        COMP_CHORDS("Comp · Chords"),
        SOLO_FRETBOARD("Solo · Fretboard");

        private final String displayLabel;

        DeckAction(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        public String displayLabel() {
            return displayLabel;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public enum GhostAnchorAction {
        KEEP("Keep"),
        ON("On"),
        OFF("Off");

        private final String displayLabel;

        GhostAnchorAction(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        public String displayLabel() {
            return displayLabel;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public enum StemMixAction {
        KEEP("Keep", ""),
        GUITAR_PLUS_KEYS("Gtr+Keys", "guitar_plus_keys"),
        KEYS_ONLY("Keys Only", "keys_only"),
        GUITAR_ONLY("Guitar Only", "guitar_only");

        private final String displayLabel;
        private final String wireKey;

        StemMixAction(String displayLabel, String wireKey) {
            this.displayLabel = displayLabel;
            this.wireKey = wireKey;
        }

        public String displayLabel() {
            return displayLabel;
        }

        public String wireKey() {
            return wireKey;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SceneBinding(
            int scene1To8,
            DeckAction deckAction,
            String ladderRungSpec,
            GhostAnchorAction ghostAnchorAction,
            StemMixAction stemMixAction,
            String fxRoleBankId
    ) {
        public SceneBinding {
            scene1To8 = Math.clamp(scene1To8, 1, 8);
            deckAction = deckAction == null ? DeckAction.KEEP : deckAction;
            ladderRungSpec = ladderRungSpec == null ? "" : ladderRungSpec.strip();
            ghostAnchorAction = ghostAnchorAction == null ? GhostAnchorAction.KEEP : ghostAnchorAction;
            stemMixAction = stemMixAction == null ? StemMixAction.KEEP : stemMixAction;
            fxRoleBankId = fxRoleBankId == null ? "" : fxRoleBankId.strip();
        }

        public static SceneBinding keepAll(int scene1To8) {
            return new SceneBinding(
                    scene1To8, DeckAction.KEEP, "", GhostAnchorAction.KEEP, StemMixAction.KEEP, "");
        }

        public boolean isUnbound() {
            return deckAction == DeckAction.KEEP
                    && ladderRungSpec.isEmpty()
                    && ghostAnchorAction == GhostAnchorAction.KEEP
                    && stemMixAction == StemMixAction.KEEP
                    && fxRoleBankId.isEmpty();
        }
    }

    public Fm9SceneRemoteConfig {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
        bindings = normalizeEightBindings(bindings);
    }

    /** Returns an 8-scene config where every scene defaults safely to {@code Keep}. */
    public static Fm9SceneRemoteConfig empty() {
        List<SceneBinding> list = new ArrayList<>(8);
        for (int sc = 1; sc <= 8; sc++) {
            list.add(SceneBinding.keepAll(sc));
        }
        return new Fm9SceneRemoteConfig(CURRENT_SCHEMA_VERSION, list);
    }

    public static Path defaultFile() {
        return StudioSettings.defaultDataDir().resolve(DEFAULT_FILE_NAME);
    }

    public SceneBinding bindingForScene(int scene1To8) {
        int idx = Math.clamp(scene1To8, 1, 8) - 1;
        return bindings.get(idx);
    }

    public Fm9SceneRemoteConfig withBinding(SceneBinding updated) {
        if (updated == null) {
            return this;
        }
        List<SceneBinding> next = new ArrayList<>(bindings);
        next.set(updated.scene1To8() - 1, updated);
        return new Fm9SceneRemoteConfig(CURRENT_SCHEMA_VERSION, next);
    }

    /**
     * Infers Comp/Solo deck &amp; MRT3 ladder bindings directly from the live FM9 preset's 8 scene names.
     *
     * <p>When {@code fullRigCoupling == false} (default "Auto-Detect from Scenes"), Stem Mix, Ghost
     * Anchor, and FX Role Bank stay {@code Keep}. When {@code fullRigCoupling == true} (1-click
     * "Smart Comp/Solo Full Rig"), Comp scenes additionally map to {@code Keys Only + Triad Comping Bank}
     * and Solo scenes map to {@code Guitar+Keys + Melodic Lead Bank}.
     */
    public static Fm9SceneRemoteConfig autoDetectFromSceneNames(
            List<Fm9SceneInfo> scenes,
            boolean fullRigCoupling
    ) {
        Map<Integer, String> nameByScene = new LinkedHashMap<>();
        if (scenes != null) {
            for (Fm9SceneInfo sc : scenes) {
                if (sc != null && sc.number() >= 1 && sc.number() <= 8) {
                    nameByScene.put(sc.number(), sc.name() == null ? "" : sc.name());
                }
            }
        }
        List<SceneBinding> out = new ArrayList<>(8);
        for (int sc = 1; sc <= 8; sc++) {
            out.add(classifySceneName(sc, nameByScene.getOrDefault(sc, ""), fullRigCoupling));
        }
        return new Fm9SceneRemoteConfig(CURRENT_SCHEMA_VERSION, out);
    }

    private static SceneBinding classifySceneName(int sceneNum, String rawName, boolean fullRigCoupling) {
        if (rawName == null || rawName.isBlank()) {
            return SceneBinding.keepAll(sceneNum);
        }
        Set<String> tokens = tokenize(rawName);
        if (tokens.isEmpty()) {
            return SceneBinding.keepAll(sceneNum);
        }

        boolean hasSoloLeadPeak = containsAny(tokens,
                "lead", "solo", "peak", "boost", "heavy", "shred", "climax");
        boolean hasCrunchDrive = containsAny(tokens, "crunch", "drive", "gain");
        boolean hasCleanAcoustic = containsAny(tokens, "clean", "acoustic");
        boolean hasCompRhythm = containsAny(tokens, "comp", "rhythm", "jazz", "chord", "chords", "verse");
        boolean hasAmbient = containsAny(tokens,
                "ambient", "swell", "pad", "space", "wash", "intro", "outro", "shimmer");

        DeckAction deck = DeckAction.KEEP;
        String ladder = "";

        if (hasSoloLeadPeak) {
            deck = DeckAction.SOLO_FRETBOARD;
            ladder = "peak";
        } else if (hasCompRhythm || hasCleanAcoustic) {
            deck = DeckAction.COMP_CHORDS;
            ladder = hasCleanAcoustic && !hasCompRhythm ? "quiet" : "groove";
        } else if (hasCrunchDrive) {
            deck = DeckAction.SOLO_FRETBOARD;
            ladder = "build";
        } else if (hasAmbient) {
            deck = DeckAction.KEEP;
            ladder = "quiet";
        }

        StemMixAction stem = StemMixAction.KEEP;
        String bankId = "";
        if (fullRigCoupling) {
            if (deck == DeckAction.COMP_CHORDS) {
                stem = StemMixAction.KEYS_ONLY;
                bankId = Fm9BuiltinFxProfiles.triadCompingBank().id();
            } else if (deck == DeckAction.SOLO_FRETBOARD) {
                stem = StemMixAction.GUITAR_PLUS_KEYS;
                bankId = Fm9BuiltinFxProfiles.melodicLeadBank().id();
            }
        }

        return new SceneBinding(sceneNum, deck, ladder, GhostAnchorAction.KEEP, stem, bankId);
    }

    private static Set<String> tokenize(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        String[] parts = lower.split("[^a-z0-9]+");
        Set<String> set = new HashSet<>(Arrays.asList(parts));
        set.remove("");
        return set;
    }

    private static boolean containsAny(Set<String> tokens, String... needles) {
        for (String n : needles) {
            if (tokens.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static List<SceneBinding> normalizeEightBindings(List<SceneBinding> raw) {
        SceneBinding[] arr = new SceneBinding[8];
        for (int i = 0; i < 8; i++) {
            arr[i] = SceneBinding.keepAll(i + 1);
        }
        if (raw != null) {
            for (SceneBinding b : raw) {
                if (b != null && b.scene1To8() >= 1 && b.scene1To8() <= 8) {
                    arr[b.scene1To8() - 1] = b;
                }
            }
        }
        return List.of(arr);
    }

    /** Loads from {@code file}, falling back cleanly to {@link #empty()} if missing or unreadable. */
    public static Fm9SceneRemoteConfig loadOrDefault(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return empty();
        }
        try {
            Fm9SceneRemoteConfig loaded = MAPPER.readValue(file.toFile(), Fm9SceneRemoteConfig.class);
            return loaded == null ? empty() : loaded;
        } catch (IOException e) {
            return empty();
        }
    }

    /** Writes atomically via temp file + rename so crashes never corrupt {@code fm9-scene-remote.json}. */
    public void saveAtomic(Path file) throws IOException {
        if (file == null) {
            return;
        }
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        MAPPER.writeValue(tmp.toFile(), this);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
