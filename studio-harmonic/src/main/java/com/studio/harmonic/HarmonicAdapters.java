package com.studio.harmonic;

import com.jamdeck.core.model.Chord;
import com.jamdeck.core.model.ChordQuality;
import com.jamdeck.core.model.MusicalMode;
import com.jamdeck.core.model.PitchClass;
import com.javabot.cp.shapes.PlayedChord;
import com.javabot.cp.shapes.PlayedForm;
import com.javabot.jamhunter.model.ChordType;
import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;

/**
 * Pure deterministic adapters mapping both ChordPulse ({@link PlayedChord}) and
 * Jam Deck ({@link Chord}) models onto the studio's canonical {@link ActiveChord}.
 */
public final class HarmonicAdapters {

    private HarmonicAdapters() {
    }

    public static ActiveChord fromPlayedChord(
            PlayedChord pc,
            Integer moneyNoteSemitone,
            int beatsPerBar
    ) {
        int bpb = beatsPerBar > 0 ? beatsPerBar : 4;
        int totalStartBeats = pc.startTick() / PlayedForm.TICKS_PER_BEAT;
        int barIndex = totalStartBeats / bpb;
        int beatInBar = totalStartBeats % bpb;
        double durationBeats = pc.lenTicks() / (double) PlayedForm.TICKS_PER_BEAT;

        ChordQualityKind kind = toQualityKind(pc.type());
        Integer slash = pc.slash() == null ? null : pc.slash().ordinal();
        return ActiveChord.of(
                pc.root().ordinal(),
                pc.symbol(),
                kind,
                pc.type() == ChordType.MAJ ? "" : pc.type().getDisplayName(),
                slash,
                moneyNoteSemitone,
                barIndex,
                beatInBar,
                durationBeats
        );
    }

    public static ActiveChord fromJamDeckChord(
            Chord chord,
            PitchClass tonalCenter,
            MusicalMode mode,
            int barIndex,
            int beatInBar,
            double durationBeats
    ) {
        Integer money = (tonalCenter != null && mode != null)
                ? mode.moneyNotePitch(tonalCenter).semitone()
                : null;
        return ActiveChord.of(
                chord.root().semitone(),
                tonalCenter != null ? chord.displayName(tonalCenter) : chord.displayName(),
                toQualityKind(chord.quality()),
                chord.suffix(),
                null,
                money,
                barIndex,
                beatInBar,
                durationBeats
        );
    }

    public static ChordQualityKind toQualityKind(ChordQuality q) {
        return switch (q) {
            case MAJOR -> ChordQualityKind.MAJOR;
            case MINOR -> ChordQualityKind.MINOR;
            case DIMINISHED -> ChordQualityKind.DIMINISHED;
            case AUGMENTED -> ChordQualityKind.AUGMENTED;
            case SUS2 -> ChordQualityKind.SUS2;
            case SUS4 -> ChordQualityKind.SUS4;
            case POWER -> ChordQualityKind.POWER;
            case SIXTH -> ChordQualityKind.SIXTH;
            case MINOR_SIXTH -> ChordQualityKind.MINOR_SIXTH;
            case DOM7 -> ChordQualityKind.DOM7;
            case MAJ7 -> ChordQualityKind.MAJ7;
            case MIN7 -> ChordQualityKind.MIN7;
            case MIN_MAJ7 -> ChordQualityKind.MIN_MAJ7;
            case HALF_DIM7 -> ChordQualityKind.HALF_DIM7;
            case DIM7 -> ChordQualityKind.DIM7;
            case AUG7 -> ChordQualityKind.AUG7;
            case SUS7 -> ChordQualityKind.SUS7;
            case DOM9 -> ChordQualityKind.DOM9;
            case MIN9 -> ChordQualityKind.MIN9;
            case MAJ9 -> ChordQualityKind.MAJ9;
            case ADD9 -> ChordQualityKind.ADD9;
            case MINOR_ADD9 -> ChordQualityKind.MINOR_ADD9;
            case ELEVENTH -> ChordQualityKind.ELEVENTH;
            case MIN11 -> ChordQualityKind.MIN11;
            case THIRTEENTH -> ChordQualityKind.THIRTEENTH;
        };
    }

    public static ChordQualityKind toQualityKind(ChordType type) {
        if (type == null) {
            return ChordQualityKind.MAJOR;
        }
        return switch (type) {
            case MAJ -> ChordQualityKind.MAJOR;
            case M -> ChordQualityKind.MINOR;
            case O -> ChordQualityKind.DIMINISHED;
            case PLUS -> ChordQualityKind.AUGMENTED;
            case SUS2 -> ChordQualityKind.SUS2;
            case SUS, SIX_SUS -> ChordQualityKind.SUS4;
            case FIVE -> ChordQualityKind.POWER;
            case SIX, SIX_NINE -> ChordQualityKind.SIXTH;
            case M6, M69, M_FLAT_SIX -> ChordQualityKind.MINOR_SIXTH;
            case SEVEN, SEVEN_FLAT_FIVE, SEVEN_FLAT_NINE, SEVEN_SHARP_NINE, SEVEN_ALT -> ChordQualityKind.DOM7;
            case MAJ7, MAJ13 -> ChordQualityKind.MAJ7;
            case M7, M13 -> ChordQualityKind.MIN7;
            case MM7 -> ChordQualityKind.MIN_MAJ7;
            case MD7 -> ChordQualityKind.HALF_DIM7;
            case O7 -> ChordQualityKind.DIM7;
            case PLUS_SEVEN, PLUS_NINE -> ChordQualityKind.AUG7;
            case SEVEN_SUS, NINE_SUS, SUS13 -> ChordQualityKind.SUS7;
            case NINE, NINE_FLAT_FIVE -> ChordQualityKind.DOM9;
            case M9 -> ChordQualityKind.MIN9;
            case MAJ9 -> ChordQualityKind.MAJ9;
            case TWO, ADD11 -> ChordQualityKind.ADD9;
            case M2 -> ChordQualityKind.MINOR_ADD9;
            case ELEVEN -> ChordQualityKind.MIN11;
            case THIRTEEN -> ChordQualityKind.THIRTEENTH;
        };
    }

    /**
     * Maps every Jam Deck {@link ChordQuality} onto a hardware-verified,
     * {@code isCpsMappable() == true} ChordPulse {@link ChordType}.
     */
    public static ChordType toCpsChordType(ChordQuality q) {
        return switch (q) {
            case MAJOR -> ChordType.MAJ;
            case MINOR -> ChordType.M;
            case DIMINISHED -> ChordType.O;
            case AUGMENTED -> ChordType.PLUS;
            case SUS2 -> ChordType.SUS2;
            case SUS4 -> ChordType.SUS;
            case POWER -> ChordType.FIVE;
            case SIXTH -> ChordType.SIX;
            case MINOR_SIXTH -> ChordType.M6;
            case DOM7 -> ChordType.SEVEN;
            case MAJ7 -> ChordType.MAJ7;
            case MIN7 -> ChordType.M7;
            case MIN_MAJ7 -> ChordType.MM7;
            case HALF_DIM7 -> ChordType.MD7;
            case DIM7 -> ChordType.O7;
            case AUG7 -> ChordType.PLUS_SEVEN;
            case SUS7 -> ChordType.SEVEN_SUS;
            case DOM9 -> ChordType.NINE;
            case MIN9 -> ChordType.M9;
            case MAJ9 -> ChordType.MAJ9;
            case ADD9 -> ChordType.TWO;
            case MINOR_ADD9 -> ChordType.M2;
            case ELEVENTH -> ChordType.SEVEN_SUS;
            case MIN11 -> ChordType.ELEVEN;
            case THIRTEENTH -> ChordType.THIRTEEN;
        };
    }
}
