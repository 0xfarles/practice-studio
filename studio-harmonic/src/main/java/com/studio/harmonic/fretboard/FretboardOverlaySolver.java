package com.studio.harmonic.fretboard;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.FretboardViewProfileSnapshot;
import com.studio.harmonic.HarmonicKeyContext;
import com.studio.harmonic.HarmonicNoteClassifier;
import com.studio.harmonic.HarmonicNoteClassifier.NoteClass;
import com.studio.harmonic.fretboard.FretboardOverlayModel.ChordToneRole;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FloorKind;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FocusWindow;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretCell;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretSpan;
import com.studio.harmonic.fretboard.FretboardOverlayModel.FretboardPaintKey;
import com.studio.harmonic.fretboard.FretboardOverlayModel.NextChordRole;
import com.studio.harmonic.fretboard.FretboardOverlayModel.VoiceLeadingNudge;

/**
 * Pure-Java deterministic solver producing {@link FretboardOverlayModel} frames
 * backed exclusively by {@link HarmonicNoteClassifier} and {@link HarmonicKeyContext}.
 *
 * <p>Tuning is parameterized internally ({@link #STANDARD_OPEN_MIDI}, guitarist strings
 * {@code 1 = High e .. 6 = Low E}) so alternate tunings can attach cleanly later.
 */
public final class FretboardOverlaySolver {

    /** Standard guitar tuning (E2-A2-D3-G3-B3-E4) indexed by guitarist string {@code 1..6}. */
    public static final int[] STANDARD_OPEN_MIDI = { 0, 64, 59, 55, 50, 45, 40 };

    private static final int[] MAJOR_PENTATONIC = { 0, 2, 4, 7, 9 };
    private static final int[] MINOR_PENTATONIC = { 0, 3, 5, 7, 10 };

    private static final String[] SHARP_NAMES = {
            "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };
    private static final String[] FLAT_NAMES = {
            "C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"
    };
    private static final String[] KEY_DEGREE_DEFAULT = {
            "1", "b2", "2", "b3", "3", "4", "b5", "5", "b6", "6", "b7", "7"
    };

    private static final double MIN_LOOKAHEAD_NEXT_CHORD_SEC = 1.0;

    private FretboardOverlaySolver() {
    }

    /** Pitch class {@code 0..11} on guitarist string {@code 1..6} at {@code fret}. */
    public static int pitchClassAt(int string, int fret) {
        return pitchClassAt(STANDARD_OPEN_MIDI, string, fret);
    }

    static int pitchClassAt(int[] openMidiByString, int string, int fret) {
        return Math.floorMod(openMidiByString[string] + fret, 12);
    }

    /**
     * Resolves manual key/mode override (when configured) over the live section context,
     * preserving an active chord's fallback money note if no key/mode is known.
     */
    public static HarmonicKeyContext resolveEffectiveKeyContext(
            HarmonicKeyContext sectionContext,
            ActiveChord activeChord,
            FretboardViewProfileSnapshot prefs
    ) {
        FretboardViewProfileSnapshot safePrefs = prefs == null ? FretboardViewProfileSnapshot.defaults() : prefs;
        HarmonicKeyContext base = sectionContext == null ? HarmonicKeyContext.NONE : sectionContext;
        if (safePrefs.hasKeyOverride()) {
            HarmonicKeyContext overridden = HarmonicKeyContext.parse(
                    safePrefs.keyOverrideTonic(), safePrefs.keyOverrideMode(), null);
            if (overridden.hasKeyAndMode()) {
                return overridden;
            }
        }
        if (!base.hasKeyAndMode() && base.moneyNoteSemitone() == null
                && activeChord != null && activeChord.moneyNoteSemitone() != null) {
            return new HarmonicKeyContext(null, null, activeChord.moneyNoteSemitone());
        }
        return base;
    }

    /** Returns {@code true} when a valid manual key/mode override is active in {@code prefs}. */
    public static boolean isKeyOverridden(FretboardViewProfileSnapshot prefs) {
        if (prefs == null || !prefs.hasKeyOverride()) {
            return false;
        }
        return HarmonicKeyContext.parse(prefs.keyOverrideTonic(), prefs.keyOverrideMode(), null).hasKeyAndMode();
    }

    /**
     * Returns {@code true} when any chord tone of {@code activeChord} falls outside
     * the section's raw {@code keyMode.scaleIntervals()}.
     */
    public static boolean isBorrowedChord(ActiveChord activeChord, HarmonicKeyContext effectiveKey) {
        if (activeChord == null || effectiveKey == null || !effectiveKey.hasKeyAndMode()) {
            return false;
        }
        Set<Integer> rawScale = rawKeyScaleSet(effectiveKey);
        for (int pc : activeChord.chordTonePitchClasses()) {
            if (!rawScale.contains(Math.floorMod(pc, 12))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Anti-strobe lookahead activation check — O(1), zero-allocation, safe to call directly on
     * every 60 Hz {@code BeatTickEvent} before deciding whether to re-solve the fretboard model.
     */
    public static boolean isLookaheadActive(
            ActiveChord activeChord,
            ActiveChord nextChord,
            boolean playing,
            double beatsUntilChordChange,
            int bpm,
            FretboardViewProfileSnapshot prefs
    ) {
        if (!playing || prefs == null || FretboardViewProfileSnapshot.NEXT_OFF.equals(prefs.nextChordMode())) {
            return false;
        }
        if (activeChord == null || nextChord == null) {
            return false;
        }
        if (!Double.isFinite(beatsUntilChordChange) || beatsUntilChordChange < 0.0) {
            return false;
        }
        if (activeChord.rootSemitone() == nextChord.rootSemitone()
                && activeChord.quality() == nextChord.quality()) {
            return false;
        }
        if (bpm > 0 && (nextChord.durationBeats() * 60.0 / bpm) < MIN_LOOKAHEAD_NEXT_CHORD_SEC) {
            return false;
        }
        double effectiveLead = Math.min(prefs.nextChordLeadBeats(), 0.5 * activeChord.durationBeats());
        return beatsUntilChordChange <= effectiveLead + 1e-6;
    }

    /** Resolves the optional 5-fret position spotlight clamped strictly inside {@code [startFret, endFret]}. */
    public static FocusWindow resolveFocusWindow(
            FretboardViewProfileSnapshot prefs,
            HarmonicKeyContext effectiveKey,
            ActiveChord activeChord,
            FretboardVoicingShape activeVoicing
    ) {
        FretboardViewProfileSnapshot safe = prefs == null ? FretboardViewProfileSnapshot.defaults() : prefs;
        int startFret = safe.startFret();
        int endFret = safe.endFret();
        String mode = safe.focusMode();

        if (FretboardViewProfileSnapshot.FOCUS_FULL.equals(mode)) {
            return null;
        }
        if (FretboardViewProfileSnapshot.FOCUS_FOLLOW_VOICING.equals(mode)) {
            if (activeVoicing == null) {
                return null;
            }
            int lo;
            int hi;
            if (activeVoicing.lowFret() == 0 && activeVoicing.highFret() <= 4) {
                lo = 0;
                hi = 4;
            } else {
                lo = activeVoicing.openCount() > 0 && activeVoicing.highFret() <= 4 ? 0 : activeVoicing.lowFret();
                hi = Math.max(lo, activeVoicing.highFret());
            }
            int span = Math.max(4, hi - lo);
            int center = (int) Math.round(activeVoicing.centerFret());
            int winMin = Math.min(lo, center - 2);
            int winMax = Math.max(hi, winMin + span);
            if (winMax - winMin < span) {
                winMax = winMin + span;
            }
            int[] clamped = clampWindow(winMin, winMax, span, startFret, endFret);
            return new FocusWindow(clamped[0], clamped[1], "Voicing " + clamped[0] + "–" + clamped[1]);
        }
        if (FretboardViewProfileSnapshot.FOCUS_CUSTOM_ZONE.equals(mode)) {
            int rawStart = safe.customZoneStartFret();
            int[] clamped = clampWindow(rawStart, rawStart + 4, 4, startFret, endFret);
            return new FocusWindow(clamped[0], clamped[1], "Zone " + clamped[0] + "–" + clamped[1]);
        }

        // Classic 5 pentatonic / CAGED boxes anchored to active key tonic (or chord root fallback)
        int boxIndex = switch (mode) {
            case FretboardViewProfileSnapshot.FOCUS_BOX_1 -> 1;
            case FretboardViewProfileSnapshot.FOCUS_BOX_2 -> 2;
            case FretboardViewProfileSnapshot.FOCUS_BOX_3 -> 3;
            case FretboardViewProfileSnapshot.FOCUS_BOX_4 -> 4;
            case FretboardViewProfileSnapshot.FOCUS_BOX_5 -> 5;
            default -> 0;
        };
        if (boxIndex == 0) {
            return null;
        }
        return resolvePentatonicBox(boxIndex, effectiveKey, activeChord, startFret, endFret);
    }

    /** Builds the visual paint key used to gate {@code DynamicFretboardCanvas} repaints. */
    public static FretboardPaintKey buildPaintKey(
            ActiveChord activeChord,
            ActiveChord nextChord,
            boolean lookaheadActive,
            FretboardVoicingShape activeVoicing,
            FocusWindow focusWindow,
            HarmonicKeyContext effectiveKey,
            boolean borrowedChord,
            FretboardViewProfileSnapshot prefs,
            boolean audiationBlanked,
            long liveNotesEpoch
    ) {
        FretboardViewProfileSnapshot safePrefs = prefs == null ? FretboardViewProfileSnapshot.defaults() : prefs;
        HarmonicKeyContext safeKey = effectiveKey == null ? HarmonicKeyContext.NONE : effectiveKey;
        String voicingSig = (safePrefs.showActiveVoicing() && activeVoicing != null)
                ? activeVoicing.fretSignature()
                : "";
        String focusKey = focusWindow == null ? "" : focusWindow.cacheKey();
        return new FretboardPaintKey(
                FretboardOverlayModel.chordKey(activeChord),
                lookaheadActive ? FretboardOverlayModel.chordKey(nextChord) : "",
                lookaheadActive,
                voicingSig,
                focusKey,
                safeKey.cacheKey(),
                borrowedChord,
                safePrefs,
                audiationBlanked,
                liveNotesEpoch
        );
    }

    /** Solves the full headless {@link FretboardOverlayModel} for standard tuning. */
    public static FretboardOverlayModel solve(
            ActiveChord activeChord,
            ActiveChord nextChord,
            HarmonicKeyContext sectionKeyContext,
            FretboardVoicingShape activeVoicing,
            boolean playing,
            double beatsUntilChordChange,
            int bpm,
            boolean audiationBlanked,
            FretboardViewProfileSnapshot prefs,
            List<LivePlayedNote> livePlayedNotes
    ) {
        return solve(
                STANDARD_OPEN_MIDI, activeChord, nextChord, sectionKeyContext, activeVoicing,
                playing, beatsUntilChordChange, bpm, audiationBlanked, prefs, livePlayedNotes);
    }

    static FretboardOverlayModel solve(
            int[] openMidiByString,
            ActiveChord activeChord,
            ActiveChord nextChord,
            HarmonicKeyContext sectionKeyContext,
            FretboardVoicingShape activeVoicing,
            boolean playing,
            double beatsUntilChordChange,
            int bpm,
            boolean audiationBlanked,
            FretboardViewProfileSnapshot prefs,
            List<LivePlayedNote> livePlayedNotes
    ) {
        FretboardViewProfileSnapshot safePrefs = prefs == null ? FretboardViewProfileSnapshot.defaults() : prefs;
        HarmonicKeyContext effectiveKey = resolveEffectiveKeyContext(sectionKeyContext, activeChord, safePrefs);
        boolean keyOverridden = isKeyOverridden(safePrefs);
        int startFret = safePrefs.startFret();
        int endFret = safePrefs.endFret();
        List<LivePlayedNote> liveNotes = livePlayedNotes == null ? List.of() : List.copyOf(livePlayedNotes);

        if (activeChord == null && !keyOverridden) {
            return new FretboardOverlayModel(
                    null, null, effectiveKey, false, false, safePrefs.floorMode(),
                    startFret, endFret, null, false, null, List.of(), List.of(), liveNotes, audiationBlanked);
        }

        boolean borrowed = isBorrowedChord(activeChord, effectiveKey);
        boolean lookaheadActive = isLookaheadActive(
                activeChord, nextChord, playing, beatsUntilChordChange, bpm, safePrefs);
        FocusWindow focusWindow = resolveFocusWindow(safePrefs, effectiveKey, activeChord, activeVoicing);
        String effectiveFloor = resolveEffectiveFloorMode(safePrefs.floorMode(), effectiveKey, activeChord);

        // Precompute pitch-class metadata once across the 12 pitch classes (zero redundant work per fret)
        PitchClassPlan[] pcPlans = new PitchClassPlan[12];
        Set<Integer> keyPentatonic = effectiveKey.hasKeyAndMode()
                ? pentatonicSet(effectiveKey.tonic().semitone(), effectiveKey.isMajorFamily())
                : Set.of();
        Set<Integer> patchedScale = (activeChord != null && effectiveKey.hasKeyAndMode())
                ? HarmonicNoteClassifier.scaleFor(
                        activeChord.rootSemitone(), activeChord.quality(), effectiveKey.tonic(), effectiveKey.mode())
                : (effectiveKey.hasKeyAndMode() ? rawKeyScaleSet(effectiveKey) : Set.of());
        Set<Integer> chordPentatonic = (activeChord != null && !isSymmetricOrAltered(activeChord.quality()))
                ? pentatonicSet(activeChord.rootSemitone(), !activeChord.quality().isMinor())
                : Set.of();

        boolean useFlats = useFlatsFor(effectiveKey, activeChord);

        for (int pc = 0; pc < 12; pc++) {
            pcPlans[pc] = classifyPitchClass(
                    pc, activeChord, nextChord, lookaheadActive, effectiveKey, effectiveFloor,
                    keyPentatonic, patchedScale, chordPentatonic, safePrefs, useFlats);
        }

        boolean showVoicing = safePrefs.showActiveVoicing() && activeVoicing != null;
        List<FretCell> cells = new ArrayList<>();
        for (int s = 1; s <= 6; s++) {
            for (int f = startFret; f <= endFret; f++) {
                int pc = pitchClassAt(openMidiByString, s, f);
                PitchClassPlan plan = pcPlans[pc];
                boolean isVoicingDot = showVoicing && activeVoicing.contains(s, f);
                if (plan.chordRole == ChordToneRole.NONE
                        && plan.floorKind == FloorKind.NONE
                        && plan.nextRole == NextChordRole.NONE
                        && !isVoicingDot) {
                    continue;
                }
                boolean inFocus = focusWindow == null || focusWindow.contains(f);
                String cellLabel = plan.label;
                if (isVoicingDot && plan.chordRole == ChordToneRole.NONE) {
                    cellLabel = computeVoicingNonChordLabel(
                            pc, activeChord, effectiveKey, safePrefs.labelMode(), useFlats);
                }
                cells.add(new FretCell(
                        s,
                        f,
                        pc,
                        plan.effectiveClass,
                        plan.chordRole,
                        plan.floorKind,
                        plan.nextRole,
                        plan.isMoneyNote,
                        isVoicingDot,
                        inFocus,
                        cellLabel
                ));
            }
        }

        List<VoiceLeadingNudge> nudges = (lookaheadActive && safePrefs.showVoiceLeadArrows()
                && activeChord != null && nextChord != null)
                ? solveVoiceLeadingNudges(openMidiByString, activeChord, nextChord, startFret, endFret)
                : List.of();

        return new FretboardOverlayModel(
                activeChord,
                nextChord,
                effectiveKey,
                keyOverridden,
                borrowed,
                effectiveFloor,
                startFret,
                endFret,
                focusWindow,
                lookaheadActive,
                showVoicing ? activeVoicing : null,
                cells,
                nudges,
                liveNotes,
                audiationBlanked
        );
    }

    // --------------------------------------------------- Per-Pitch-Class Theory

    private record PitchClassPlan(
            NoteClass effectiveClass,
            ChordToneRole chordRole,
            FloorKind floorKind,
            NextChordRole nextRole,
            boolean isMoneyNote,
            String label
    ) {
    }

    private static PitchClassPlan classifyPitchClass(
            int pc,
            ActiveChord activeChord,
            ActiveChord nextChord,
            boolean lookaheadActive,
            HarmonicKeyContext effectiveKey,
            String effectiveFloor,
            Set<Integer> keyPentatonic,
            Set<Integer> patchedScale,
            Set<Integer> chordPentatonic,
            FretboardViewProfileSnapshot prefs,
            boolean useFlats
    ) {
        NextChordRole nextRole = lookaheadActive ? nextChordRoleFor(pc, nextChord, prefs.nextChordMode()) : NextChordRole.NONE;

        if (activeChord == null) {
            // Manual key override preview before a progression is loaded
            FloorKind floor = solveKeyOnlyFloor(pc, effectiveKey, effectiveFloor, keyPentatonic, patchedScale, prefs);
            boolean isMoney = prefs.showMoneyNote() && effectiveKey.isMoneyNote(pc) && floor != FloorKind.NONE
                    && floor != FloorKind.BLUES_GRACE;
            NoteClass nc = floor == FloorKind.NONE ? NoteClass.REJECT : NoteClass.TENSION;
            String label = computeLabel(pc, null, ChordToneRole.NONE, floor, effectiveKey, prefs.labelMode(), useFlats);
            return new PitchClassPlan(nc, ChordToneRole.NONE, floor, nextRole, isMoney, label);
        }

        int chordRoot = activeChord.rootSemitone();
        ChordQualityKind quality = activeChord.quality();
        PitchClass keyTonic = effectiveKey.tonic();
        MusicalMode keyMode = effectiveKey.mode();

        boolean bluesGrace = effectiveKey.hasKeyAndMode()
                && effectiveKey.isPureBlues()
                && HarmonicNoteClassifier.thirdInterval(quality) == 4
                && Math.floorMod(pc - chordRoot, 12) == 3;
        NoteClass rawClass = HarmonicNoteClassifier.classify(pc, chordRoot, quality, keyTonic, keyMode, bluesGrace);
        boolean isChordTone = activeChord.containsPitchClass(pc);
        NoteClass effectiveClass = isChordTone ? NoteClass.CHORD_TONE : rawClass;
        ChordToneRole chordRole = isChordTone ? chordToneRoleFor(pc, activeChord) : ChordToneRole.NONE;

        boolean moneyEligible = prefs.showMoneyNote()
                && effectiveKey.isMoneyNote(pc)
                && HarmonicNoteClassifier.allowsMoneyStar(effectiveClass);

        FloorKind floorKind = FloorKind.NONE;
        if (chordRole == ChordToneRole.NONE) {
            floorKind = solveFloorKind(
                    pc, activeChord, effectiveKey, effectiveFloor, rawClass, moneyEligible,
                    keyPentatonic, patchedScale, chordPentatonic, bluesGrace);
        }

        boolean isMoneyNote = moneyEligible
                && floorKind != FloorKind.BLUES_GRACE
                && (chordRole != ChordToneRole.NONE || floorKind == FloorKind.MONEY_ONLY);

        String label = computeLabel(pc, activeChord, chordRole, floorKind, effectiveKey, prefs.labelMode(), useFlats);
        return new PitchClassPlan(effectiveClass, chordRole, floorKind, nextRole, isMoneyNote, label);
    }

    private static FloorKind solveKeyOnlyFloor(
            int pc,
            HarmonicKeyContext effectiveKey,
            String effectiveFloor,
            Set<Integer> keyPentatonic,
            Set<Integer> patchedScale,
            FretboardViewProfileSnapshot prefs
    ) {
        if (!effectiveKey.hasKeyAndMode() || FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY.equals(effectiveFloor)) {
            return FloorKind.NONE;
        }
        int tonic = effectiveKey.tonic().semitone();
        boolean money = prefs.showMoneyNote() && effectiveKey.isMoneyNote(pc);
        return switch (effectiveFloor) {
            case FretboardViewProfileSnapshot.FLOOR_KEY_MODE -> {
                if (!patchedScale.contains(pc)) {
                    yield FloorKind.NONE;
                }
                if (money) {
                    yield FloorKind.MONEY_ONLY;
                }
                yield keyPentatonic.contains(pc) ? FloorKind.PENTATONIC : FloorKind.MODAL;
            }
            case FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES -> {
                if (effectiveKey.isMajorFamily()) {
                    if (pc == Math.floorMod(tonic + 3, 12)) {
                        yield FloorKind.BLUES_GRACE;
                    }
                    if (pc == Math.floorMod(tonic + 10, 12)) {
                        yield money ? FloorKind.MONEY_ONLY : FloorKind.MODAL;
                    }
                } else {
                    if (pc == Math.floorMod(tonic + 6, 12)) {
                        yield FloorKind.BLUES_GRACE;
                    }
                    if (pc == Math.floorMod(tonic + 9, 12)) {
                        yield (effectiveKey.mode() == MusicalMode.DORIAN && money)
                                ? FloorKind.MONEY_ONLY : FloorKind.MODAL;
                    }
                }
                if (money) {
                    yield FloorKind.MONEY_ONLY;
                }
                yield keyPentatonic.contains(pc) ? FloorKind.PENTATONIC : FloorKind.NONE;
            }
            default -> {
                if (money) {
                    yield FloorKind.MONEY_ONLY;
                }
                yield keyPentatonic.contains(pc) ? FloorKind.PENTATONIC : FloorKind.NONE;
            }
        };
    }

    private static FloorKind solveFloorKind(
            int pc,
            ActiveChord activeChord,
            HarmonicKeyContext effectiveKey,
            String effectiveFloor,
            NoteClass rawClass,
            boolean moneyEligible,
            Set<Integer> keyPentatonic,
            Set<Integer> patchedScale,
            Set<Integer> chordPentatonic,
            boolean bluesGrace
    ) {
        boolean isBluesKey = effectiveKey.hasKeyAndMode() && effectiveKey.mode() == MusicalMode.BLUES;
        return switch (effectiveFloor) {
            case FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY -> FloorKind.NONE;

            case FretboardViewProfileSnapshot.FLOOR_KEY_PENTATONIC -> {
                if (bluesGrace && keyPentatonic.contains(pc)) {
                    yield FloorKind.BLUES_GRACE;
                }
                if (moneyEligible) {
                    yield FloorKind.MONEY_ONLY;
                }
                if (!keyPentatonic.contains(pc)) {
                    yield FloorKind.NONE;
                }
                if (isBluesKey) {
                    yield FloorKind.PENTATONIC;
                }
                yield (rawClass == NoteClass.AVOID_FLICK || rawClass == NoteClass.REJECT)
                        ? FloorKind.AVOID_PASSING
                        : FloorKind.PENTATONIC;
            }

            case FretboardViewProfileSnapshot.FLOOR_KEY_MODE -> {
                if (bluesGrace && (keyPentatonic.contains(pc) || patchedScale.contains(pc))) {
                    yield FloorKind.BLUES_GRACE;
                }
                if (!patchedScale.contains(pc)) {
                    yield isBluesKey && keyPentatonic.contains(pc) ? FloorKind.PENTATONIC : FloorKind.NONE;
                }
                if (isBluesKey && keyPentatonic.contains(pc)) {
                    yield moneyEligible ? FloorKind.MONEY_ONLY : FloorKind.PENTATONIC;
                }
                if (rawClass == NoteClass.AVOID_FLICK) {
                    yield FloorKind.AVOID_PASSING;
                }
                if (rawClass != NoteClass.TENSION) {
                    yield FloorKind.NONE;
                }
                if (moneyEligible) {
                    yield FloorKind.MONEY_ONLY;
                }
                yield keyPentatonic.contains(pc) ? FloorKind.PENTATONIC : FloorKind.MODAL;
            }

            case FretboardViewProfileSnapshot.FLOOR_HYBRID_BLUES -> solveHybridBluesFloor(
                    pc, activeChord, effectiveKey, rawClass, moneyEligible, keyPentatonic, bluesGrace);

            case FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC -> solveChordPentatonicFloor(
                    pc, activeChord, rawClass, moneyEligible, patchedScale, chordPentatonic);

            default -> FloorKind.NONE;
        };
    }

    private static FloorKind solveHybridBluesFloor(
            int pc,
            ActiveChord activeChord,
            HarmonicKeyContext effectiveKey,
            NoteClass rawClass,
            boolean moneyEligible,
            Set<Integer> keyPentatonic,
            boolean bluesGrace
    ) {
        int tonic = effectiveKey.tonic().semitone();
        int relToChord = Math.floorMod(pc - activeChord.rootSemitone(), 12);
        ChordQualityKind quality = activeChord.quality();
        boolean isBluesKey = effectiveKey.mode() == MusicalMode.BLUES;

        if (effectiveKey.isMajorFamily()) {
            int b3Pc = Math.floorMod(tonic + 3, 12);
            int b7Pc = Math.floorMod(tonic + 10, 12);
            if (pc == b3Pc) {
                return FloorKind.BLUES_GRACE;
            }
            if (pc == b7Pc) {
                if (HarmonicNoteClassifier.seventhInterval(quality) == 11 && relToChord == 10) {
                    return FloorKind.NONE;
                }
                NoteClass vsChord = HarmonicNoteClassifier.classify(
                        pc, activeChord.rootSemitone(), quality, null, null);
                if (vsChord != NoteClass.TENSION) {
                    return FloorKind.AVOID_PASSING;
                }
                return moneyEligible ? FloorKind.MONEY_ONLY : FloorKind.MODAL;
            }
        } else {
            int b5Pc = Math.floorMod(tonic + 6, 12);
            int nat6Pc = Math.floorMod(tonic + 9, 12);
            if (pc == b5Pc || (bluesGrace && keyPentatonic.contains(pc))) {
                return FloorKind.BLUES_GRACE;
            }
            if (pc == nat6Pc) {
                NoteClass vsChord = HarmonicNoteClassifier.classify(
                        pc, activeChord.rootSemitone(), quality, null, null);
                if (vsChord != NoteClass.TENSION) {
                    return FloorKind.AVOID_PASSING;
                }
                if (effectiveKey.mode() == MusicalMode.DORIAN && moneyEligible) {
                    return FloorKind.MONEY_ONLY;
                }
                return FloorKind.MODAL;
            }
        }

        if (moneyEligible) {
            return FloorKind.MONEY_ONLY;
        }
        if (!keyPentatonic.contains(pc)) {
            return FloorKind.NONE;
        }
        if (isBluesKey) {
            return FloorKind.PENTATONIC;
        }
        return (rawClass == NoteClass.AVOID_FLICK || rawClass == NoteClass.REJECT)
                ? FloorKind.AVOID_PASSING
                : FloorKind.PENTATONIC;
    }

    private static FloorKind solveChordPentatonicFloor(
            int pc,
            ActiveChord activeChord,
            NoteClass rawClass,
            boolean moneyEligible,
            Set<Integer> patchedScale,
            Set<Integer> chordPentatonic
    ) {
        ChordQualityKind quality = activeChord.quality();
        if (isSymmetricOrAltered(quality)) {
            if (!patchedScale.contains(pc)) {
                return FloorKind.NONE;
            }
            if (rawClass == NoteClass.AVOID_FLICK) {
                return FloorKind.AVOID_PASSING;
            }
            if (rawClass != NoteClass.TENSION) {
                return FloorKind.NONE;
            }
            return moneyEligible ? FloorKind.MONEY_ONLY : FloorKind.MODAL;
        }

        // Guard against contradicting the chord's own defined 3rd/7th (e.g. b7 over mMaj7)
        NoteClass chordIntrinsic = HarmonicNoteClassifier.classify(
                pc, activeChord.rootSemitone(), quality, null, null);
        if (chordIntrinsic == NoteClass.REJECT) {
            return FloorKind.NONE;
        }
        if (moneyEligible && (chordPentatonic.contains(pc) || rawClass == NoteClass.TENSION)) {
            return FloorKind.MONEY_ONLY;
        }
        if (!chordPentatonic.contains(pc)) {
            return FloorKind.NONE;
        }
        if (chordIntrinsic == NoteClass.AVOID_FLICK || rawClass == NoteClass.AVOID_FLICK) {
            return FloorKind.AVOID_PASSING;
        }
        return FloorKind.PENTATONIC;
    }

    private static String resolveEffectiveFloorMode(
            String requestedFloor,
            HarmonicKeyContext effectiveKey,
            ActiveChord activeChord
    ) {
        if (FretboardViewProfileSnapshot.FLOOR_CHORD_TONES_ONLY.equals(requestedFloor)
                || FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC.equals(requestedFloor)) {
            return requestedFloor;
        }
        if (!effectiveKey.hasKeyAndMode() && activeChord != null) {
            return FretboardViewProfileSnapshot.FLOOR_CHORD_PENTATONIC;
        }
        return requestedFloor;
    }

    private static ChordToneRole chordToneRoleFor(int pc, ActiveChord chord) {
        int rel = Math.floorMod(pc - chord.rootSemitone(), 12);
        ChordQualityKind q = chord.quality();
        if (rel == 0) {
            return ChordToneRole.ROOT;
        }
        if (rel == 3 || rel == 4 || rel == 10 || rel == 11) {
            return ChordToneRole.GUIDE;
        }
        if (rel == 6 && (q == ChordQualityKind.DIMINISHED
                || q == ChordQualityKind.HALF_DIM7
                || q == ChordQualityKind.DIM7)) {
            return ChordToneRole.GUIDE;
        }
        if (rel == 9 && q == ChordQualityKind.DIM7) {
            return ChordToneRole.GUIDE;
        }
        if (rel == 7) {
            return ChordToneRole.FIFTH;
        }
        return ChordToneRole.EXTENSION;
    }

    private static NextChordRole nextChordRoleFor(int pc, ActiveChord nextChord, String nextChordMode) {
        if (nextChord == null || FretboardViewProfileSnapshot.NEXT_OFF.equals(nextChordMode)) {
            return NextChordRole.NONE;
        }
        if (!nextChord.containsPitchClass(pc)) {
            return NextChordRole.NONE;
        }
        ChordToneRole role = chordToneRoleFor(pc, nextChord);
        if (FretboardViewProfileSnapshot.NEXT_GUIDES.equals(nextChordMode)) {
            return switch (role) {
                case ROOT -> NextChordRole.ROOT;
                case GUIDE -> NextChordRole.GUIDE;
                default -> NextChordRole.NONE;
            };
        }
        return switch (role) {
            case ROOT -> NextChordRole.ROOT;
            case GUIDE -> NextChordRole.GUIDE;
            case FIFTH -> NextChordRole.FIFTH;
            case EXTENSION -> NextChordRole.EXTENSION;
            case NONE -> NextChordRole.NONE;
        };
    }

    // --------------------------------------------------- Voice-Leading Nudges

    private static List<VoiceLeadingNudge> solveVoiceLeadingNudges(
            int[] openMidiByString,
            ActiveChord activeChord,
            ActiveChord nextChord,
            int startFret,
            int endFret
    ) {
        if (!hasVisualGuideTone(activeChord) || !hasVisualGuideTone(nextChord)) {
            return List.of();
        }
        // Prefer 1-fret downward resolution (e.g. b7 -> 3: G -> F#), then +1, -2, +2
        int[] offsets = { -1, 1, -2, 2 };
        List<VoiceLeadingNudge> nudges = new ArrayList<>();

        for (int s = 1; s <= 6; s++) {
            for (int f = startFret; f <= endFret; f++) {
                int fromPc = pitchClassAt(openMidiByString, s, f);
                if (!isVisualGuideTone(fromPc, activeChord)) {
                    continue;
                }
                // Common tones stay solid without directional arrows
                if (nextChord.containsPitchClass(fromPc)) {
                    continue;
                }
                for (int df : offsets) {
                    int toFret = f + df;
                    if (toFret < startFret || toFret > endFret) {
                        continue;
                    }
                    int toPc = pitchClassAt(openMidiByString, s, toFret);
                    // End strictly on a drawn next-chord GUIDE ghost ring (never a current chord tone or empty fret)
                    if (isVisualGuideTone(toPc, nextChord) && !activeChord.containsPitchClass(toPc)) {
                        nudges.add(new VoiceLeadingNudge(s, f, toFret, fromPc, toPc, df));
                        break;
                    }
                }
            }
        }
        return List.copyOf(nudges);
    }

    private static boolean isVisualGuideTone(int pc, ActiveChord chord) {
        return chord != null
                && chord.containsPitchClass(pc)
                && chordToneRoleFor(pc, chord) == ChordToneRole.GUIDE;
    }

    private static boolean hasVisualGuideTone(ActiveChord chord) {
        if (chord == null) {
            return false;
        }
        for (int pc : chord.chordTonePitchClasses()) {
            if (chordToneRoleFor(pc, chord) == ChordToneRole.GUIDE) {
                return true;
            }
        }
        return false;
    }

    // --------------------------------------------------- Pentatonic / CAGED Boxes

    private static FocusWindow resolvePentatonicBox(
            int boxIndex,
            HarmonicKeyContext effectiveKey,
            ActiveChord activeChord,
            int startFret,
            int endFret
    ) {
        int anchorPc;
        boolean majorFamily;
        if (effectiveKey != null && effectiveKey.hasKeyAndMode()) {
            anchorPc = effectiveKey.tonic().semitone();
            majorFamily = effectiveKey.isMajorFamily();
        } else if (activeChord != null) {
            anchorPc = activeChord.rootSemitone();
            majorFamily = !activeChord.quality().isMinor();
        } else {
            anchorPc = 4; // E default
            majorFamily = false;
        }

        // Convert major tonic to its relative minor root so all 5 shapes share verified guitar geometry:
        // Major Box 1 (E-shape on 6th string) == Relative Minor Box 2, ..., Major Box 5 == Minor Box 1.
        int minorRootPc = majorFamily ? Math.floorMod(anchorPc - 3, 12) : anchorPc;
        int minorBox = majorFamily ? ((boxIndex % 5) + 1) : boxIndex;

        int lowEOpenPc = Math.floorMod(STANDARD_OPEN_MIDI[6], 12); // E = 4
        int rawStart = switch (minorBox) {
            case 1 -> Math.floorMod(minorRootPc - lowEOpenPc, 12);          // Root on index (e.g. Am: 5..9)
            case 2 -> Math.floorMod(minorRootPc + 3 - lowEOpenPc - 1, 12);  // b3 shape (e.g. Am: 7..11)
            case 3 -> Math.floorMod(minorRootPc + 5 - lowEOpenPc - 1, 12);  // 4 shape  (e.g. Am: 9..13)
            case 4 -> Math.floorMod(minorRootPc + 7 - lowEOpenPc, 12);      // 5 shape  (e.g. Am: 0..4 / 12..16)
            case 5 -> Math.floorMod(minorRootPc + 10 - lowEOpenPc - 1, 12); // b7 shape (e.g. Am: 2..6)
            default -> 0;
        };

        // Collect all complete octave copies of the real 5-fret box that fit inside [startFret, endFret].
        // Never shift a box to fake a 5-fret window: if no complete copy fits, clip strictly to the real
        // box's visible frets (or report unavailable if zero frets overlap).
        int[] octaveStarts = { rawStart, rawStart + 12 };
        List<FretSpan> completeSpans = new ArrayList<>(2);
        for (int octStart : octaveStarts) {
            int octEnd = octStart + 4;
            if (octStart >= startFret && octEnd <= endFret) {
                completeSpans.add(new FretSpan(octStart, octEnd));
            }
        }
        if (!completeSpans.isEmpty()) {
            StringBuilder lbl = new StringBuilder("Box ").append(boxIndex).append(" (");
            for (int i = 0; i < completeSpans.size(); i++) {
                if (i > 0) {
                    lbl.append(", ");
                }
                lbl.append(completeSpans.get(i).minFret()).append('–').append(completeSpans.get(i).maxFret());
            }
            lbl.append(')');
            return new FocusWindow(completeSpans, lbl.toString(), false);
        }

        // No complete octave fits -> choose the octave with the largest non-empty real-box intersection
        FretSpan bestClipped = null;
        int bestLen = 0;
        for (int octStart : octaveStarts) {
            int lo = Math.max(startFret, octStart);
            int hi = Math.min(endFret, octStart + 4);
            int len = hi - lo + 1;
            if (len > bestLen) {
                bestLen = len;
                bestClipped = new FretSpan(lo, hi);
            }
        }
        if (bestClipped != null) {
            return new FocusWindow(
                    List.of(bestClipped),
                    "Box " + boxIndex + " (" + bestClipped.minFret() + "–" + bestClipped.maxFret() + ")",
                    false);
        }
        return new FocusWindow(List.of(), "Box " + boxIndex + " (unavailable)", true);
    }

    private static int[] clampWindow(int rawMin, int rawMax, int minSpan, int startFret, int endFret) {
        int available = Math.max(0, endFret - startFret);
        int span = Math.min(Math.max(0, minSpan), available);
        int min = Math.max(startFret, rawMin);
        int max = Math.max(min + span, rawMax);
        if (max > endFret) {
            max = endFret;
            min = Math.max(startFret, max - span);
        }
        if (min < startFret) {
            min = startFret;
            max = Math.min(endFret, min + span);
        }
        return new int[] { min, max };
    }

    // --------------------------------------------------- Labels & Enharmonic Spelling

    private static String computeLabel(
            int pc,
            ActiveChord activeChord,
            ChordToneRole chordRole,
            FloorKind floorKind,
            HarmonicKeyContext effectiveKey,
            String labelMode,
            boolean useFlats
    ) {
        if (FretboardViewProfileSnapshot.LABELS_OFF.equals(labelMode)) {
            return "";
        }
        if (FretboardViewProfileSnapshot.LABELS_CHORD_DEGREES.equals(labelMode)) {
            // Speed-reading default: label current chord tones only; scale floor dots stay clean
            if (chordRole == ChordToneRole.NONE || activeChord == null) {
                return "";
            }
            return chordDegreeLabel(pc, activeChord);
        }
        if (FretboardViewProfileSnapshot.LABELS_NOTES.equals(labelMode)) {
            if (chordRole == ChordToneRole.NONE && floorKind == FloorKind.NONE) {
                return "";
            }
            return pitchNameForCell(pc, activeChord, chordRole, effectiveKey, useFlats);
        }
        if (FretboardViewProfileSnapshot.LABELS_KEY_DEGREES.equals(labelMode)) {
            if (chordRole == ChordToneRole.NONE && floorKind == FloorKind.NONE) {
                return "";
            }
            if (effectiveKey != null && effectiveKey.hasKeyAndMode()) {
                int relKey = Math.floorMod(pc - effectiveKey.tonic().semitone(), 12);
                if (relKey == 6 && effectiveKey.mode() == MusicalMode.LYDIAN) {
                    return "#4";
                }
                return KEY_DEGREE_DEFAULT[relKey];
            }
            return activeChord != null && chordRole != ChordToneRole.NONE
                    ? chordDegreeLabel(pc, activeChord)
                    : "";
        }
        return "";
    }

    private static String computeVoicingNonChordLabel(
            int pc,
            ActiveChord activeChord,
            HarmonicKeyContext effectiveKey,
            String labelMode,
            boolean baseUseFlats
    ) {
        if (FretboardViewProfileSnapshot.LABELS_OFF.equals(labelMode)) {
            return "";
        }
        if (FretboardViewProfileSnapshot.LABELS_NOTES.equals(labelMode)) {
            return pitchNameForCell(pc, activeChord, ChordToneRole.EXTENSION, effectiveKey, baseUseFlats);
        }
        if (FretboardViewProfileSnapshot.LABELS_KEY_DEGREES.equals(labelMode)
                && effectiveKey != null && effectiveKey.hasKeyAndMode()) {
            int relKey = Math.floorMod(pc - effectiveKey.tonic().semitone(), 12);
            if (relKey == 6 && effectiveKey.mode() == MusicalMode.LYDIAN) {
                return "#4";
            }
            return KEY_DEGREE_DEFAULT[relKey];
        }
        return activeChord != null ? chordDegreeLabel(pc, activeChord) : "";
    }

    private static String pitchNameForCell(
            int pc,
            ActiveChord activeChord,
            ChordToneRole chordRole,
            HarmonicKeyContext effectiveKey,
            boolean baseUseFlats
    ) {
        if (chordRole != ChordToneRole.NONE && activeChord != null) {
            Boolean rootFlats = rootAccidentalFlats(activeChord);
            if (rootFlats != null) {
                return pitchName(pc, rootFlats);
            }
            int relChord = Math.floorMod(pc - activeChord.rootSemitone(), 12);
            ChordQualityKind q = activeChord.quality();
            boolean flatChordDegree = relChord == 1
                    || relChord == 3
                    || relChord == 10
                    || (relChord == 6 && (q == ChordQualityKind.DIMINISHED
                            || q == ChordQualityKind.HALF_DIM7
                            || q == ChordQualityKind.DIM7))
                    || (relChord == 8 && q != ChordQualityKind.AUGMENTED && q != ChordQualityKind.AUG7);
            return pitchName(pc, flatChordDegree || baseUseFlats);
        }
        if (effectiveKey != null && effectiveKey.hasKeyAndMode()) {
            int relKey = Math.floorMod(pc - effectiveKey.tonic().semitone(), 12);
            if (relKey == 3 || relKey == 10 || (relKey == 6 && effectiveKey.mode() != MusicalMode.LYDIAN)) {
                return pitchName(pc, true);
            }
        }
        return pitchName(pc, baseUseFlats);
    }

    private static Boolean rootAccidentalFlats(ActiveChord chord) {
        if (chord == null || chord.symbol() == null) {
            return null;
        }
        String sym = chord.symbol().strip();
        if (sym.length() < 2) {
            return null;
        }
        char acc = sym.charAt(1);
        if (acc == 'b' || acc == '♭') {
            return Boolean.TRUE;
        }
        if (acc == '#' || acc == '♯') {
            return Boolean.FALSE;
        }
        return null;
    }

    static String chordDegreeLabel(int pc, ActiveChord chord) {
        int rel = Math.floorMod(pc - chord.rootSemitone(), 12);
        ChordQualityKind q = chord.quality();
        return switch (rel) {
            case 0 -> "R";
            case 1 -> "b9";
            case 2 -> (q == ChordQualityKind.SUS2) ? "2" : "9";
            case 3 -> "b3";
            case 4 -> "3";
            case 5 -> (q == ChordQualityKind.SUS4 || q == ChordQualityKind.SUS7) ? "4" : "11";
            case 6 -> (q == ChordQualityKind.DIMINISHED
                    || q == ChordQualityKind.HALF_DIM7
                    || q == ChordQualityKind.DIM7) ? "b5" : "#11";
            case 7 -> "5";
            case 8 -> (q == ChordQualityKind.AUGMENTED || q == ChordQualityKind.AUG7) ? "#5" : "b6";
            case 9 -> (q == ChordQualityKind.DIM7) ? "bb7"
                    : (q == ChordQualityKind.THIRTEENTH ? "13" : "6");
            case 10 -> "b7";
            case 11 -> "7";
            default -> "";
        };
    }

    public static String pitchName(int pc, boolean useFlats) {
        int norm = Math.floorMod(pc, 12);
        return useFlats ? FLAT_NAMES[norm] : SHARP_NAMES[norm];
    }

    public static boolean useFlatsFor(HarmonicKeyContext effectiveKey, ActiveChord activeChord) {
        if (effectiveKey != null && effectiveKey.hasKeyAndMode()) {
            int tonic = effectiveKey.tonic().semitone();
            int majorEquivOffset = switch (effectiveKey.mode()) {
                case MAJOR -> 0;
                case MIXOLYDIAN, BLUES_ROCK -> 5;
                case LYDIAN -> -5;
                case DORIAN -> -2;
                case MINOR, BLUES -> 3;
                case PHRYGIAN -> -4;
            };
            int majorTonic = Math.floorMod(tonic + majorEquivOffset, 12);
            return majorTonic == 5 || majorTonic == 10 || majorTonic == 3
                    || majorTonic == 8 || majorTonic == 1;
        }
        if (activeChord != null) {
            Boolean rootFlats = rootAccidentalFlats(activeChord);
            if (rootFlats != null) {
                return rootFlats;
            }
            int r = activeChord.rootSemitone();
            return r == 5 || r == 10 || r == 3 || r == 8 || r == 1;
        }
        return false;
    }

    // --------------------------------------------------- Helpers

    private static boolean isSymmetricOrAltered(ChordQualityKind q) {
        return q == ChordQualityKind.DIMINISHED
                || q == ChordQualityKind.DIM7
                || q == ChordQualityKind.HALF_DIM7
                || q == ChordQualityKind.AUGMENTED
                || q == ChordQualityKind.AUG7;
    }

    private static Set<Integer> pentatonicSet(int rootSemitone, boolean major) {
        int[] intervals = major ? MAJOR_PENTATONIC : MINOR_PENTATONIC;
        Set<Integer> out = new HashSet<>(8);
        for (int iv : intervals) {
            out.add(Math.floorMod(rootSemitone + iv, 12));
        }
        return Set.copyOf(out);
    }

    private static Set<Integer> rawKeyScaleSet(HarmonicKeyContext key) {
        Set<Integer> out = new HashSet<>(12);
        int tonic = key.tonic().semitone();
        for (int iv : key.mode().scaleIntervals()) {
            out.add(Math.floorMod(tonic + iv, 12));
        }
        return Set.copyOf(out);
    }
}
