package com.studio.drive;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.studio.drive.audio.AudioProbe;
import com.studio.drive.audio.Capture;
import com.studio.drive.scenario.Step;
import com.studio.drive.ui.EdtExecutor;

/** One renderer. Copies each block before giving the probe another chance to reuse its arrays. */
final class CaptureStore {
    private static final int BLOCK = 4800;
    private final EdtExecutor edt;
    private final AudioProbe probe;
    private final List<DriveAdapter> adapters;
    private final List<String> taps;
    final Integer sampleRate;
    volatile Long frame;

    CaptureStore(EdtExecutor edt, List<DriveAdapter> adapters) {
        this.edt = edt;
        this.adapters = adapters;
        probe = edt.call("resolve audio probe", () -> {
            AudioProbe result = null;
            for (DriveAdapter adapter : adapters) {
                var p = adapter.audioProbe();
                if (p == null) continue;
                if (result != null) throw new IllegalArgumentException("Multiple Drive clocks");
                result = p;
            }
            return result;
        });
        sampleRate = probe == null ? null : edt.call("sample rate", probe::sampleRate);
        taps = probe == null ? List.of() : edt.call("tap names", () -> List.copyOf(probe.taps()));
        if (probe != null && (sampleRate != 48000 || taps.isEmpty() || taps.size() > 32
                || Set.copyOf(taps).size() != taps.size())) {
            throw new IllegalArgumentException("Invalid simulation probe");
        }
        confirmFrame();
    }

    void confirmFrame() {
        frame = probe == null ? null : edt.call("frame position", probe::framePosition);
    }

    int channels() { return taps.size(); }

    void render(Step step, OperationExecutor.Context ctx, Map<String, Object> entry, long generation) {
        int frames = step.integer("frames");
        boolean keep = step.op().equals("measure.capture");
        long start = frame;
        var pcm = new LinkedHashMap<String, float[]>();
        if (keep) taps.forEach(t -> pcm.put(t, new float[frames]));
        for (int offset = 0; offset < frames; offset += BLOCK) {
            ctx.budget.check(ctx.client);
            int count = Math.min(frames - offset, BLOCK);
            int index = offset;
            edt.call(step.op(), () -> {
                ctx.budget.check(ctx.client);
                if (probe.framePosition() != start + index) throw malformed();
                var block = probe.advance(count);
                frame = probe.framePosition();
                if (frame != start + index + count || block == null || !block.keySet().equals(Set.copyOf(taps))) {
                    throw malformed();
                }
                for (String tap : taps) {
                    float[] samples = block.get(tap);
                    if (samples == null || samples.length != count) throw malformed();
                    for (float sample : samples) if (!Float.isFinite(sample)) throw malformed();
                    if (keep) System.arraycopy(samples, 0, pcm.get(tap), index, count);
                }
                if (index + count == frames) adapters.forEach(DriveAdapter::afterAdvance);
                return null;
            });
        }
        var detail = new LinkedHashMap<String, Object>();
        detail.put("startFrame", start);
        detail.put("frames", frames);
        if (keep) {
            String name = step.string("as");
            String producer = (String) entry.get("operationId");
            var capture = new Capture(name, start, frames, sampleRate, pcm, UUID.randomUUID().toString(),
                    producer, step.id() == null ? producer : step.id(), generation);
            ctx.captures.put(name, capture);
            if (ctx.report != null) ctx.report.addCapture(capture);
            detail.put("capture", name);
            detail.put("captureId", capture.id());
            detail.put("taps", capture.summary().get("taps"));
        }
        entry.put("detail", detail);
    }

    private DriveException malformed() {
        return new DriveException(DriveError.INVALID_VALUE, "Invalid PCM block or clock discontinuity");
    }
}
