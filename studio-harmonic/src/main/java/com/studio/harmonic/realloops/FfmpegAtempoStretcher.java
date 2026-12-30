package com.studio.harmonic.realloops;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Automatic zero-temp-file {@link LoopTimeStretcher} fallback streaming 48 kHz multi-channel
 * {@code f32le} PCM (2 ch single stem or 4 ch joint {@code guitar + other}) through
 * {@code ffmpeg}'s {@code atempo} filter via stdin/stdout pipes.
 */
public final class FfmpegAtempoStretcher implements LoopTimeStretcher {

    private final String ffmpegPath;

    public FfmpegAtempoStretcher() {
        this.ffmpegPath = resolveExecutable();
    }

    FfmpegAtempoStretcher(String ffmpegPath) {
        this.ffmpegPath = ffmpegPath;
    }

    @Override
    public String backendName() {
        return "atempo";
    }

    @Override
    public boolean isAvailable() {
        return ffmpegPath != null && !ffmpegPath.isBlank();
    }

    @Override
    public float[] stretchStereo48k(float[] paddedStereoPcm, int paddedFrames, double timeRatio) throws IOException {
        return stretchInterleaved48k(paddedStereoPcm, paddedFrames, RealLoopAudioDecoder.CHANNELS, timeRatio);
    }

    @Override
    public float[] stretchInterleaved48k(
            float[] paddedInterleavedPcm,
            int paddedFrames,
            int channels,
            double timeRatio
    ) throws IOException {
        if (!isAvailable()) {
            throw new IOException("ffmpeg executable not found");
        }
        if (channels <= 0) {
            throw new IllegalArgumentException("channels must be > 0: " + channels);
        }
        // ffmpeg atempo is tempo multiplier: >1.0 speeds up (shorter), <1.0 slows down (longer)
        double atempo = Math.clamp(1.0 / timeRatio, 0.5, 2.0);

        List<String> cmd = List.of(
                ffmpegPath,
                "-v", "error",
                "-f", "f32le",
                "-ar", String.valueOf(RealLoopAudioDecoder.SAMPLE_RATE),
                "-ac", String.valueOf(channels),
                "-i", "pipe:0",
                "-filter:a", String.format(Locale.ROOT, "atempo=%.8f", atempo),
                "-f", "f32le",
                "-acodec", "pcm_f32le",
                "-ar", String.valueOf(RealLoopAudioDecoder.SAMPLE_RATE),
                "-ac", String.valueOf(channels),
                "pipe:1"
        );

        Process proc = new ProcessBuilder(cmd).start();

        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Thread errDrain = new Thread(() -> {
            try (InputStream es = proc.getErrorStream()) {
                es.transferTo(errBuf);
            } catch (IOException ignored) {
            }
        }, "ffmpeg-atempo-stderr");
        errDrain.setDaemon(true);
        errDrain.start();

        // Feed raw f32le stdin concurrently so large buffers never deadlock OS pipe buffers
        int sampleCount = paddedFrames * channels;
        IOException[] writeErr = new IOException[1];
        Thread stdinFeeder = new Thread(() -> {
            try (OutputStream os = proc.getOutputStream()) {
                byte[] chunk = new byte[16384];
                ByteBuffer bb = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN);
                int idx = 0;
                while (idx < sampleCount) {
                    bb.clear();
                    int n = Math.min(chunk.length / 4, sampleCount - idx);
                    for (int i = 0; i < n; i++) {
                        bb.putFloat(paddedInterleavedPcm[idx + i]);
                    }
                    os.write(chunk, 0, n * 4);
                    idx += n;
                }
                os.flush();
            } catch (IOException e) {
                writeErr[0] = e;
            }
        }, "ffmpeg-atempo-stdin");
        stdinFeeder.setDaemon(true);
        stdinFeeder.start();

        byte[] rawOut;
        try (InputStream is = proc.getInputStream()) {
            rawOut = is.readAllBytes();
        }

        int exit;
        try {
            exit = proc.waitFor();
            stdinFeeder.join(3000L);
            errDrain.join(2000L);
        } catch (InterruptedException e) {
            proc.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for ffmpeg atempo", e);
        }
        if (exit != 0) {
            String stderr = errBuf.toString(StandardCharsets.UTF_8).strip();
            throw new IOException("ffmpeg atempo failed (exit " + exit + ")"
                    + (stderr.isEmpty() ? "" : ": " + stderr));
        }
        if (writeErr[0] != null && rawOut.length == 0) {
            throw writeErr[0];
        }
        int outFloats = rawOut.length / 4;
        int outFrames = outFloats / channels;
        if (outFrames <= 0) {
            throw new IOException("ffmpeg atempo returned 0 frames");
        }
        float[] out = new float[outFrames * channels];
        ByteBuffer.wrap(rawOut, 0, out.length * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asFloatBuffer()
                .get(out);
        return out;
    }

    private static String resolveExecutable() {
        for (String candidate : List.of("/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg")) {
            if (Files.isExecutable(Path.of(candidate))) {
                return candidate;
            }
        }
        String envPath = System.getenv("PATH");
        if (envPath != null) {
            for (String dir : envPath.split(java.io.File.pathSeparator)) {
                if (dir.isBlank()) {
                    continue;
                }
                Path p = Path.of(dir, "ffmpeg");
                if (Files.isExecutable(p) && Files.isRegularFile(p)) {
                    return p.toAbsolutePath().toString();
                }
            }
        }
        return null;
    }
}
