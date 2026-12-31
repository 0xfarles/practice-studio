package com.studio.harmonic.fretboard;

import java.util.List;
import java.util.Objects;

import com.studio.events.ActiveChord;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.HarmonicNoteClassifier.NoteClass;

/**
 * Immutable headless render model produced by {@link FretboardOverlaySolver} and consumed
 * directly by {@code DynamicFretboardCanvas}.
 *
 * <p>All string indices follow guitarist numbering {@code 1..6} ({@code 1 = High e .. 6 = Low E}).
 */
public record FretboardOverlayModel(
        ActiveChord activeChord,
        ActiveChord nextChord,
        HarmonicKeyContext effectiveKeyContext,
        boolean keyOverridden,
        boolean borrowedChord,
        String effectiveFloorMode,
        int startFret,
        int endFret,
        FocusWindow focusWindow,
        boolean lookaheadActive,
        FretboardVoicingShape activeVoicing,
        List<FretCell> cells,
        List<VoiceLeadingNudge> voiceLeadingNudges,
        List<LivePlayedNote> livePlayedNotes,
        boolean audiationBlanked
) {
    public enum ChordToneRole {
        NONE,
        ROOT,
        GUIDE,
        FIFTH,
        EXTENSION
    }

    public enum FloorKind {
        NONE,
        PENTATONIC,
        MODAL,
        AVOID_PASSING,
        BLUES_GRACE,
        MONEY_ONLY
    }

    public enum NextChordRole {
        NONE,
        ROOT,
        GUIDE,
        FIFTH,
        EXTENSION
    }

    public record FretSpan(int minFret, int maxFret) {
        public boolean contains(int fret) {
            return fret >= minFret && fret <= maxFret;
        }
    }

    public record FocusWindow(List<FretSpan> spans, String label, boolean unavailable) {
        public FocusWindow(int minFret, int maxFret, String label) {
            this(List.of(new FretSpan(minFret, maxFret)), label, false);
        }

        public FocusWindow {
            spans = spans == null ? List.of() : List.copyOf(spans);
            label = label == null ? "" : label.strip();
        }

        public int minFret() {
            return spans.isEmpty() ? -1 : spans.get(0).minFret();
        }

        public int maxFret() {
            return spans.isEmpty() ? -1 : spans.get(spans.size() - 1).maxFret();
        }

        public boolean contains(int fret) {
            for (FretSpan span : spans) {
                if (span.contains(fret)) {
                    return true;
                }
            }
            return false;
        }

        public String cacheKey() {
            if (unavailable) {
                return "unavailable";
            }
            if (spans.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < spans.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(spans.get(i).minFret()).append('-').append(spans.get(i).maxFret());
            }
            return sb.toString();
        }
    }

    public record VoiceLeadingNudge(
            int string,
            int fromFret,
            int toFret,
            int fromPitchClass,
            int toPitchClass,
            int semitoneDelta
    ) {
    }

    public record FretCell(
            int string,
            int fret,
            int pitchClass,
            NoteClass noteClass,
            ChordToneRole chordRole,
            FloorKind floorKind,
            NextChordRole nextRole,
            boolean isMoneyNote,
            boolean isActiveVoicingNote,
            boolean inFocusZone,
            String label
    ) {
        public FretCell {
            noteClass = noteClass == null ? NoteClass.REJECT : noteClass;
            chordRole = chordRole == null ? ChordToneRole.NONE : chordRole;
            floorKind = floorKind == null ? FloorKind.NONE : floorKind;
            nextRole = nextRole == null ? NextChordRole.NONE : nextRole;
            label = label == null ? "" : label;
        }

        public boolean isVisible() {
            return chordRole != ChordToneRole.NONE
                    || floorKind != FloorKind.NONE
                    || nextRole != NextChordRole.NONE
                    || isActiveVoicingNote;
        }
    }

    /**
     * Exact visual-equivalence key gating {@code DynamicFretboardCanvas} repaints.
     * Deliberately excludes raw beat fraction / countdown decimals so steady beats
     * outside a lookahead transition incur zero repaints.
     */
    public record FretboardPaintKey(
            String activeChordKey,
            String nextChordKey,
            boolean lookaheadActive,
            String activeVoicingSignature,
            String focusKey,
            String effectiveKeyCacheKey,
            boolean borrowedChord,
            FretboardViewProfileSnapshot prefs,
            boolean audiationBlanked,
            long liveNotesEpoch
    ) {
        public FretboardPaintKey {
            activeChordKey = activeChordKey == null ? "" : activeChordKey;
            nextChordKey = nextChordKey == null ? "" : nextChordKey;
            activeVoicingSignature = activeVoicingSignature == null ? "" : activeVoicingSignature;
            focusKey = focusKey == null ? "" : focusKey;
            effectiveKeyCacheKey = effectiveKeyCacheKey == null ? "" : effectiveKeyCacheKey;
            prefs = prefs == null ? FretboardViewProfileSnapshot.defaults() : prefs;
        }
    }

    public FretboardOverlayModel {
        effectiveKeyContext = effectiveKeyContext == null ? HarmonicKeyContext.NONE : effectiveKeyContext;
        effectiveFloorMode = (effectiveFloorMode == null || effectiveFloorMode.isBlank())
                ? FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC
                : effectiveFloorMode;
        cells = cells == null ? List.of() : List.copyOf(cells);
        voiceLeadingNudges = voiceLeadingNudges == null ? List.of() : List.copyOf(voiceLeadingNudges);
        livePlayedNotes = livePlayedNotes == null ? List.of() : List.copyOf(livePlayedNotes);
    }

    public boolean isEmpty() {
        return activeChord == null && cells.isEmpty();
    }

    public FretCell cellAt(int string, int fret) {
        for (FretCell cell : cells) {
            if (cell.string() == string && cell.fret() == fret) {
                return cell;
            }
        }
        return null;
    }

    public static FretboardOverlayModel empty(FretboardViewProfileSnapshot prefs, boolean audiationBlanked) {
        FretboardViewProfileSnapshot safe = prefs == null ? FretboardViewProfileSnapshot.defaults() : prefs;
        return new FretboardOverlayModel(
                null,
                null,
                HarmonicKeyContext.NONE,
                false,
                false,
                safe.floorMode(),
                safe.startFret(),
                safe.endFret(),
                null,
                false,
                null,
                List.of(),
                List.of(),
                List.of(),
                audiationBlanked
        );
    }

    public static String chordKey(ActiveChord chord) {
        if (chord == null) {
            return "";
        }
        return chord.rootSemitone()
                + ":" + chord.quality().name()
                + ":" + Objects.toString(chord.slashBassSemitone(), "-")
                + ":" + chord.symbol();
    }
}
