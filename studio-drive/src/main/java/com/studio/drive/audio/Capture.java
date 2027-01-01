package com.studio.drive.audio;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A named window of rendered audio: one mono array per tap, all {@code frames} long,
 * beginning at {@code startFrame} on the probe's clock.
 */
public record Capture(String name, long startFrame, int frames, int sampleRate, Map<String, float[]> taps) {

    public Capture {
        taps = new LinkedHashMap<>(taps);
    }

    public float[] tap(String tap) {
        return taps.get(tap);
    }

    /** Level and identity per tap, without the samples. */
    public Map<String, Object> summary() {
        Map<String, Object> perTap = new LinkedHashMap<>();
        for (Map.Entry<String, float[]> e : taps.entrySet()) {
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("rmsDb", PcmStats.round(PcmStats.toDb(PcmStats.rms(e.getValue())), 3));
            stats.put("peakDb", PcmStats.round(PcmStats.toDb(PcmStats.peak(e.getValue())), 3));
            stats.put("pcmSha256", PcmStats.sha256(e.getValue()));
            perTap.put(e.getKey(), stats);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("startFrame", startFrame);
        out.put("frames", frames);
        out.put("sampleRate", sampleRate);
        out.put("taps", perTap);
        return out;
    }
}
