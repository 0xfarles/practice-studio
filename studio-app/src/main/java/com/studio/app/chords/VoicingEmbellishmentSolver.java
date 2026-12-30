package com.studio.app.chords;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jamdeck.core.model.PitchClass;
import com.javabot.jamhunter.theory.Fretboard;
import com.javabot.jamhunter.theory.Voicing;
import com.studio.app.chords.ChordVoicingService.ChordIdentity;
import com.studio.app.chords.EmbellishmentHint.Kind;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;

/**
 * Deterministic 4-layer solver producing playable 1–2 fret hammer-on, pull-off,
 * and contextual blues grace-note embellishment targets anchored directly to the
 * sounding strings of any {@link VoicingOption}:
 * <ol>
 *   <li><b>Guitar-Native Anchors:</b> {@code 3↔4}, {@code b3↔4}, {@code 5↔6}, {@code R↔9},
 *       {@code R→b7/7}, shell/upper-triad inner-voice {@code b7→6}/{@code 7→6},
 *       sus resolutions, and contextual {@code b3→3} blues grace-note hammers.</li>
 *   <li><b>Biomechanics &amp; Box Window:</b> {@code span <= 4}, pull-off anchor guard,
 *       no unison collisions, and strict containment inside the box's 5-fret window.</li>
 *   <li><b>Live Key/Mode Diatonic Filter:</b> Prevents out-of-mode clashes (e.g., rejects
 *       {@code D} natural over {@code A} in {@code B Mixolydian}) and tags {@code ★ Money Note} hits.</li>
 *   <li><b>Anti-Clutter Ranking:</b> Max 1 fill per string and max {@code N} per box
 *       (2 on conveyor/strip, 3 in popup), preferring Money Notes &amp; melodic top strings.</li>
 * </ol>
 */
public final class VoicingEmbellishmentSolver {

    private static final int MAX_EMBELLISH_FRET = 17;
    // Standard tuning open MIDI pitches indexed by guitarist string 1..6 (6 = Low E2 .. 1 = High E4)
    private static final int[] OPEN_MIDI = { 0, 64, 59, 55, 50, 45, 40 };

    private VoicingEmbellishmentSolver() {
    }

    public static List<EmbellishmentHint> solve(
            VoicingOption option,
            ChordIdentity chord,
            HarmonicKeyContext keyContext,
            int maxHints
    ) {
        if (option == null || chord == null || maxHints <= 0) {
            return List.of();
        }
        HarmonicKeyContext ctx = keyContext == null ? HarmonicKeyContext.NONE : keyContext;

        int startFret = option.highFret() <= StudioChordBoxPainter.FRET_ROWS
                ? 1
                : Math.max(1, option.lowFret());
        int windowEnd = startFret + StudioChordBoxPainter.FRET_ROWS - 1;

        int soundingCount = 0;
        Set<Integer> existingMidis = new HashSet<>();
        for (int s = 1; s <= 6; s++) {
            int f = option.fretOn(s);
            if (f != Voicing.MUTED) {
                soundingCount++;
                existingMidis.add(OPEN_MIDI[s] + f);
            }
        }
        if (soundingCount < 2) {
            return List.of();
        }

        // Dense 5–6 string barre grips restrict embellishments to treble strings (G, B, e)
        int maxAllowedString = soundingCount >= 5 ? 3 : 6;
        int effectiveCap = soundingCount >= 5 ? Math.min(maxHints, 2) : maxHints;

        boolean allowBluesGrace = chord.qualityKind() == ChordQualityKind.DOM7
                || (ctx.isBluesOrMixolydian()
                        && ctx.tonic() != null
                        && ctx.tonic().semitone() == chord.rootSemitone());
        int bluesGraceBase = ctx.isPureBlues() ? 94 : 68;

        Map<Integer, EmbellishmentHint> bestByString = new HashMap<>();

        for (int s = 1; s <= maxAllowedString; s++) {
            int baseFret = option.fretOn(s);
            if (baseFret == Voicing.MUTED) {
                continue;
            }
            int basePc = Fretboard.pitchClassAt(s, baseFret);
            int semi = Math.floorMod(basePc - chord.rootSemitone(), 12);

            switch (semi) {
                case 4 -> { // Major 3rd
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 1,
                            Kind.HAMMER_ON, "4", 90, startFret, windowEnd, soundingCount, existingMidis, true);
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 2,
                            Kind.PULL_OFF, "2", 68, startFret, windowEnd, soundingCount, existingMidis, true);
                    if (allowBluesGrace) {
                        tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 1,
                                Kind.BLUES_GRACE, "b3→3", bluesGraceBase, startFret, windowEnd,
                                soundingCount, existingMidis, false);
                    }
                }
                case 3 -> { // Minor 3rd
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 2,
                            Kind.HAMMER_ON, "4", 88, startFret, windowEnd, soundingCount, existingMidis, true);
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 1,
                            Kind.PULL_OFF, "2", 70, startFret, windowEnd, soundingCount, existingMidis, true);
                }
                case 7 -> { // Perfect 5th -> iconic Hendrix / Dorian 6th
                    boolean safeFallback = chord.qualityKind() != ChordQualityKind.MINOR
                            && chord.qualityKind() != ChordQualityKind.MIN7
                            && chord.qualityKind() != ChordQualityKind.MIN9
                            && chord.qualityKind() != ChordQualityKind.MIN11;
                    // In unknown key, avoid assuming Dorian natural 6 on plain minor; when key+mode IS known, diatonic filter decides!
                    if (ctx.hasKeyAndMode() || safeFallback) {
                        tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 2,
                                Kind.HAMMER_ON, "6", 92, startFret, windowEnd, soundingCount, existingMidis, true);
                    }
                }
                case 0 -> { // Root
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 2,
                            Kind.HAMMER_ON, "9", 84, startFret, windowEnd, soundingCount, existingMidis, true);
                    boolean b7Intrinsic = chord.qualityKind() == ChordQualityKind.MINOR
                            || chord.qualityKind() == ChordQualityKind.MIN7
                            || chord.qualityKind() == ChordQualityKind.MIN9
                            || chord.qualityKind() == ChordQualityKind.DOM7
                            || chord.qualityKind() == ChordQualityKind.DOM9
                            || chord.qualityKind() == ChordQualityKind.SUS7;
                    if (ctx.hasKeyAndMode() || b7Intrinsic) {
                        tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 2,
                                Kind.PULL_OFF, "b7", 78, startFret, windowEnd, soundingCount, existingMidis, true);
                    }
                    boolean maj7Intrinsic = chord.qualityKind() == ChordQualityKind.MAJ7
                            || chord.qualityKind() == ChordQualityKind.MAJ9;
                    if (ctx.hasKeyAndMode() || maj7Intrinsic) {
                        tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 1,
                                Kind.PULL_OFF, "7", 72, startFret, windowEnd, soundingCount, existingMidis, true);
                    }
                }
                case 10 -> { // Minor 7th (Shells / Upper Triads) -> iconic Em7↔Em6 / A7↔A13
                    if (ctx.hasKeyAndMode() || chord.qualityKind() == ChordQualityKind.DOM7) {
                        tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 1,
                                Kind.PULL_OFF, "6", 86, startFret, windowEnd, soundingCount, existingMidis, true);
                    }
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 2,
                            Kind.HAMMER_ON, "R", 76, startFret, windowEnd, soundingCount, existingMidis, true);
                }
                case 11 -> { // Major 7th (Shells / Upper Triads) -> Emaj7↔E6 / maj7→R
                    if (ctx.hasKeyAndMode() || chord.qualityKind() == ChordQualityKind.MAJ7) {
                        tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 2,
                                Kind.PULL_OFF, "6", 80, startFret, windowEnd, soundingCount, existingMidis, true);
                    }
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 1,
                            Kind.HAMMER_ON, "R", 74, startFret, windowEnd, soundingCount, existingMidis, true);
                }
                case 5 -> { // Sus4 -> resolution pull-off into 3rd
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 1,
                            Kind.PULL_OFF, "3", 85, startFret, windowEnd, soundingCount, existingMidis, true);
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret - 2,
                            Kind.PULL_OFF, "b3", 82, startFret, windowEnd, soundingCount, existingMidis, true);
                }
                case 2 -> { // Sus2 -> resolution hammer-on into 3rd
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 2,
                            Kind.HAMMER_ON, "3", 85, startFret, windowEnd, soundingCount, existingMidis, true);
                    tryOffer(bestByString, option, chord, ctx, s, baseFret, baseFret + 1,
                            Kind.HAMMER_ON, "b3", 82, startFret, windowEnd, soundingCount, existingMidis, true);
                }
                default -> {
                    // Diminished / augmented / altered extensions skip auto-fills to stay clean
                }
            }
        }

        if (bestByString.isEmpty()) {
            return List.of();
        }
        List<EmbellishmentHint> ranked = new ArrayList<>(bestByString.values());
        ranked.sort(Comparator
                .comparingInt(EmbellishmentHint::priority).reversed()
                .thenComparingInt(EmbellishmentHint::string)
                .thenComparingInt(EmbellishmentHint::fret));
        if (ranked.size() > effectiveCap) {
            return List.copyOf(ranked.subList(0, effectiveCap));
        }
        return List.copyOf(ranked);
    }

    private static void tryOffer(
            Map<Integer, EmbellishmentHint> bestByString,
            VoicingOption option,
            ChordIdentity chord,
            HarmonicKeyContext ctx,
            int string,
            int baseFret,
            int candFret,
            Kind kind,
            String intervalLabel,
            int basePriority,
            int startFret,
            int windowEnd,
            int soundingCount,
            Set<Integer> existingMidis,
            boolean enforceDiatonic
    ) {
        if (candFret < 0 || candFret > MAX_EMBELLISH_FRET || candFret == baseFret) {
            return;
        }
        // Strict in-box visibility (never clip or shift the 5-fret box window)
        if (candFret == 0) {
            if (startFret != 1) {
                return;
            }
        } else if (candFret < startFret || candFret > windowEnd) {
            return;
        }

        // Reject unison collisions with another sounding string
        int candMidi = OPEN_MIDI[string] + candFret;
        if (existingMidis.contains(candMidi)) {
            return;
        }

        // Layer 2: Biomechanical hand-span & pull-off anchor checks
        boolean hasOpen = (candFret == 0);
        int minPos = candFret > 0 ? candFret : Integer.MAX_VALUE;
        int maxFret = candFret;
        for (int s = 1; s <= 6; s++) {
            if (s == string) {
                continue;
            }
            int f = option.fretOn(s);
            if (f == Voicing.MUTED) {
                continue;
            }
            if (f == 0) {
                hasOpen = true;
            } else {
                minPos = Math.min(minPos, f);
            }
            maxFret = Math.max(maxFret, f);
        }
        if (hasOpen) {
            if (maxFret > 4) {
                return;
            }
        } else if (minPos != Integer.MAX_VALUE && (maxFret - minPos) > 4) {
            return;
        }

        // Downward pull-offs / grace notes need open string, anchored lowFret, or compact 3-note grip
        if (candFret < baseFret && candFret > 0) {
            boolean anchoredBehind = option.lowFret() > 0 && candFret >= option.lowFret();
            boolean compactTriad = soundingCount <= 3 && minPos != Integer.MAX_VALUE && (maxFret - minPos) <= 3;
            if (!anchoredBehind && !compactTriad) {
                return;
            }
        }

        // Layer 3: Diatonic Key/Mode filtering & ★ Money Note tagging
        int candPc = Fretboard.pitchClassAt(string, candFret);
        if (enforceDiatonic && ctx.hasKeyAndMode()) {
            if (!ctx.mode().containsPitch(ctx.tonic(), PitchClass.fromSemitone(candPc))) {
                return;
            }
        }
        boolean money = (kind != Kind.BLUES_GRACE) && ctx.isMoneyNote(candPc);

        // Layer 4: Priority score (Money Note > higher melodic strings > hammer-on > base idiom)
        int melodicBonus = (6 - string) * 4;
        int moneyBonus = money ? 45 : 0;
        int hammerBonus = kind == Kind.HAMMER_ON ? 6 : 0;
        int priority = basePriority + moneyBonus + melodicBonus + hammerBonus;

        EmbellishmentHint cand = new EmbellishmentHint(
                string,
                candFret,
                baseFret,
                kind,
                intervalLabel,
                ActiveChord.pitchName(candPc),
                money,
                priority
        );
        EmbellishmentHint prev = bestByString.get(string);
        if (prev == null || cand.priority() > prev.priority()) {
            bestByString.put(string, cand);
        }
    }
}
