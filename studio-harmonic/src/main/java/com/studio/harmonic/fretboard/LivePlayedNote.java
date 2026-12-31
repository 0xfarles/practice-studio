package com.studio.harmonic.fretboard;

import com.studio.harmonic.HarmonicNoteClassifier;
import com.studio.harmonic.HarmonicNoteClassifier.NoteClass;

/**
 * Reserved Phase 2b seam for live hexaphonic Fishman TriplePlay MIDI note overlays.
 *
 * <p>Unused (always empty list) in Tab B v1; carried on {@link FretboardOverlayModel}
 * so live played-fret highlights and guide-tone / sour-note grading plug directly
 * into {@code DynamicFretboardCanvas} without changing the model contract.
 */
public record LivePlayedNote(
        int string,
        int fret,
        int pitchClass,
        int velocity,
        NoteClass classification
) {
    public LivePlayedNote {
        if (string < 1 || string > 6) {
            throw new IllegalArgumentException("string must be 1..6: " + string);
        }
        if (fret < 0 || fret > 22) {
            throw new IllegalArgumentException("fret must be 0..22: " + fret);
        }
        pitchClass = Math.floorMod(pitchClass, 12);
        velocity = Math.clamp(velocity, 0, 127);
        classification = classification == null ? HarmonicNoteClassifier.NoteClass.REJECT : classification;
    }
}
