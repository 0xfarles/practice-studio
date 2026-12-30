package com.studio.events;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Pure-Java per-chord voicing configuration stored inside a
 * {@link ChordViewProfileSnapshot} (zero Swing/AWT references).
 *
 * <p>Pinned frets use standard guitarist low-to-high chord-chart notation
 * (e.g. {@code "x-x-x-4-5-4"} or {@code "0-2-1-1-0-0"}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChordVoicingConfig(
        String pinnedFrets,
        String pinnedLabel,
        String viewModeOverride,
        String stringSetOverride,
        String fretZoneOverride,
        Boolean includeSusOverride,
        List<String> hiddenFrets,
        boolean trustedPhysicalOverride
) {
    public ChordVoicingConfig {
        pinnedFrets = pinnedFrets == null ? "" : pinnedFrets.strip();
        pinnedLabel = pinnedLabel == null ? "" : pinnedLabel.strip();
        viewModeOverride = viewModeOverride == null ? "" : viewModeOverride.strip();
        stringSetOverride = stringSetOverride == null ? "" : stringSetOverride.strip();
        fretZoneOverride = fretZoneOverride == null ? "" : fretZoneOverride.strip();
        if (hiddenFrets == null || hiddenFrets.isEmpty()) {
            hiddenFrets = List.of();
        } else {
            List<String> clean = new ArrayList<>();
            for (String f : hiddenFrets) {
                if (f != null && !f.isBlank()) {
                    String norm = f.strip();
                    if (!clean.contains(norm)) {
                        clean.add(norm);
                    }
                }
            }
            hiddenFrets = List.copyOf(clean);
        }
    }

    public static ChordVoicingConfig empty() {
        return new ChordVoicingConfig("", "", "", "", "", null, List.of(), false);
    }

    public boolean hasPin() {
        return !pinnedFrets.isBlank();
    }

    public boolean isEmpty() {
        return pinnedFrets.isBlank()
                && viewModeOverride.isBlank()
                && stringSetOverride.isBlank()
                && fretZoneOverride.isBlank()
                && includeSusOverride == null
                && hiddenFrets.isEmpty()
                && !trustedPhysicalOverride;
    }

    public ChordVoicingConfig withPin(String frets, String label, boolean trusted) {
        return new ChordVoicingConfig(
                frets == null ? "" : frets,
                label == null ? "" : label,
                viewModeOverride,
                stringSetOverride,
                fretZoneOverride,
                includeSusOverride,
                hiddenFrets,
                trusted
        );
    }

    public ChordVoicingConfig withoutPin() {
        return new ChordVoicingConfig(
                "", "", viewModeOverride, stringSetOverride, fretZoneOverride,
                includeSusOverride, hiddenFrets, false
        );
    }

    public ChordVoicingConfig withOverrides(
            String viewMode,
            String stringSet,
            String fretZone,
            Boolean includeSus
    ) {
        return new ChordVoicingConfig(
                pinnedFrets,
                pinnedLabel,
                viewMode,
                stringSet,
                fretZone,
                includeSus,
                hiddenFrets,
                trustedPhysicalOverride
        );
    }

    public ChordVoicingConfig withHiddenToggled(String frets) {
        if (frets == null || frets.isBlank()) {
            return this;
        }
        String norm = frets.strip();
        List<String> next = new ArrayList<>(hiddenFrets);
        if (!next.remove(norm)) {
            next.add(norm);
        }
        return new ChordVoicingConfig(
                pinnedFrets, pinnedLabel, viewModeOverride, stringSetOverride,
                fretZoneOverride, includeSusOverride, next, trustedPhysicalOverride
        );
    }
}
