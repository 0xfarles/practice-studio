package com.studio.harmonic;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.javabot.cp.api.CpFader;

/**
 * Pure ASCII CRLF header patcher for ChordPulse {@code .cps} files.
 *
 * <p>Baking {@code volDrums=0}, {@code volBass=0}, and {@code volChords=<level>}
 * directly into the {@code .cps} header before {@code POST /load?play=1} ensures
 * zero beat-1 drum or bass bleed when switching sections in Ghost Anchor mode.
 */
public final class CpsMixerPatcher {

    private static final String CRLF = "\r\n";
    private static final String PAGE0_MARKER = "<chord page 0>";

    private CpsMixerPatcher() {
    }

    /** Returns the live {@code /mixer} fader map for Ghost Anchor (Chords Only) mode. */
    public static Map<CpFader, Double> ghostAnchorMix(double chordsLevel) {
        double clamped = clampLevel(chordsLevel);
        EnumMap<CpFader, Double> map = new EnumMap<>(CpFader.class);
        map.put(CpFader.DRUMS, 0.0);
        map.put(CpFader.BASS, 0.0);
        map.put(CpFader.CHORDS, clamped);
        return Collections.unmodifiableMap(map);
    }

    /** Patches {@code volDrums=0}, {@code volBass=0}, and {@code volChords} in the {@code .cps} header. */
    public static byte[] applyGhostAnchor(byte[] cpsBytes, double chordsLevel) {
        return patchHeaderVolumes(cpsBytes, 0.0, 0.0, clampLevel(chordsLevel));
    }

    /** Rewrites {@code volDrums=}, {@code volBass=}, and {@code volChords=} strictly before {@code <chord page 0>}. */
    public static byte[] patchHeaderVolumes(
            byte[] cpsBytes,
            double drumsLevel,
            double bassLevel,
            double chordsLevel
    ) {
        Objects.requireNonNull(cpsBytes, "cpsBytes");
        String text = new String(cpsBytes, StandardCharsets.US_ASCII);
        int page0Idx = text.indexOf(PAGE0_MARKER);
        if (page0Idx < 0) {
            throw new IllegalArgumentException("Invalid .cps payload: missing " + PAGE0_MARKER);
        }

        String header = text.substring(0, page0Idx);
        String bodyAndTail = text.substring(page0Idx);
        String[] lines = header.split(CRLF, -1);

        StringBuilder out = new StringBuilder(text.length() + 32);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith(CpFader.DRUMS.cpsLine() + "=")) {
                out.append(CpFader.DRUMS.cpsLine()).append('=').append(formatLevel(drumsLevel));
            } else if (line.startsWith(CpFader.BASS.cpsLine() + "=")) {
                out.append(CpFader.BASS.cpsLine()).append('=').append(formatLevel(bassLevel));
            } else if (line.startsWith(CpFader.CHORDS.cpsLine() + "=")) {
                out.append(CpFader.CHORDS.cpsLine()).append('=').append(formatLevel(chordsLevel));
            } else {
                out.append(line);
            }
            if (i < lines.length - 1) {
                out.append(CRLF);
            }
        }
        out.append(bodyAndTail);

        byte[] result = out.toString().getBytes(StandardCharsets.US_ASCII);
        assertPureAscii(result);
        return result;
    }

    private static double clampLevel(double level) {
        if (!Double.isFinite(level)) {
            return 0.70;
        }
        return Math.clamp(level, 0.0, 1.0);
    }

    private static String formatLevel(double level) {
        double c = clampLevel(level);
        if (c == 0.0) {
            return "0";
        }
        return String.format(Locale.ROOT, "%.3f", c);
    }

    private static void assertPureAscii(byte[] bytes) {
        for (byte b : bytes) {
            if (b < 0) {
                throw new IllegalStateException("Patched .cps contains non-ASCII byte");
            }
        }
    }
}
