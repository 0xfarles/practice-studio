package com.studio.drive.audio;

import java.util.List;
import java.util.Map;

/**
 * An audio clock that Drive owns, plus the PCM it produces.
 *
 * <p>Advancing the probe is the only thing that moves audio time. A probe exists only where
 * nothing else advances the same engine, which today means simulator mode. All methods are
 * called on the Swing event dispatch thread.
 */
public interface AudioProbe {

    int sampleRate();

    /** Names of the mono taps returned by {@link #advance(int)}, in a stable order. */
    List<String> taps();

    /** Frames rendered so far. */
    long framePosition();

    /**
     * Renders exactly {@code frames} frames and returns one array of that length per tap.
     * Controls changed since the previous call take effect at the start of this one.
     */
    Map<String, float[]> advance(int frames);
}
