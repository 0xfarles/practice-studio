package com.studio.drive.audio;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A named window of rendered audio: one mono array per tap, all {@code frames} long,
 * beginning at {@code startFrame} on the probe's clock.
 */
public record Capture(String name, long startFrame, int frames, int sampleRate, Map<String, float[]> taps,
                      String id, String operationId, String step, long generation) {
    public Capture(String name, long startFrame, int frames, int sampleRate, Map<String, float[]> taps) {
        this(name, startFrame, frames, sampleRate, taps, java.util.UUID.randomUUID().toString(), null, null, 0);
    }

    public Capture {
        if (startFrame < 0 || frames <= 0 || sampleRate <= 0 || taps == null || taps.isEmpty()) {
            throw new IllegalArgumentException("Invalid PCM window");
        }
        taps = copy(taps);
        for (var tap : taps.entrySet()) {
            if (!tap.getKey().matches("[a-zA-Z0-9_-]+(\\.[a-zA-Z0-9_-]+)*") || tap.getValue().length != frames) {
                throw new IllegalArgumentException("Invalid tap or frame count");
            }
            for (float sample : tap.getValue()) {
                if (!Float.isFinite(sample)) throw new IllegalArgumentException("Non-finite PCM");
            }
        }
    }

    private static Map<String, float[]> copy(Map<String, float[]> source) {
        var result = new LinkedHashMap<String, float[]>();
        source.forEach((key, samples) -> {
            if (key == null || samples == null) throw new IllegalArgumentException("Missing tap");
            result.put(key, samples.clone());
        });
        return java.util.Collections.unmodifiableMap(result);
    }

    @Override
    public Map<String, float[]> taps() {
        return copy(taps);
    }

    public long bytes() {
        return (long) frames * taps.size() * Float.BYTES;
    }

    public float[] tap(String tap) {
        return taps.containsKey(tap) ? taps.get(tap).clone() : null;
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
        out.put("id", id);
        out.put("operationId", operationId);
        out.put("step", step);
        out.put("fixtureGeneration", generation);
        out.put("startFrame", startFrame);
        out.put("frames", frames);
        out.put("sampleRate", sampleRate);
        out.put("taps", perTap);
        return out;
    }
}
