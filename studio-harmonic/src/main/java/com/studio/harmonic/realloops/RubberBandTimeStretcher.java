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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Production {@link LoopTimeStretcher} invoking Rubber Band Library v3 (R3 finer engine):
 * prefers {@code rubberband-r3} (or {@code rubberband -3}) on CPU with zero GPU usage.
 */
public final class RubberBandTimeStretcher implements LoopTimeStretcher {

    private final String executable;
    private final boolean needsR3Flag;

    public RubberBandTimeStretcher() {
        ResolvedBin resolved = resolveExecutable();
        this.executable = resolved != null ? resolved.path() : null;
        this.needsR3Flag = resolved != null && resolved.needsR3Flag();
    }

    RubberBandTimeStretcher(String executable, boolean needsR3Flag) {
        this.executable = executable;
        this.needsR3Flag = needsR3Flag;
    }

    private record ResolvedBin(String path, boolean needsR3Flag) {
    }

    @Override
    public String backendName() {
        return "R3";
    }

    @Override
    public boolean isAvailable() {
        return executable != null && !executable.isBlank();
    }

    @Override
    public float[] stretchStereo48k(float[] paddedStereoPcm, int paddedFrames, double timeRatio) throws IOException {
        if (!isAvailable()) {
            throw new IOException("rubberband CLI not installed (run: brew install rubberband)");
        }
        Path inWav = Files.createTempFile("studio-rb-in-", ".wav");
        Path outWav = Files.createTempFile("studio-rb-out-", ".wav");
        try {
            writeFloat32StereoWav(inWav, paddedStereoPcm, paddedFrames);
            List<String> cmd = new ArrayList<>();
            cmd.add(executable);
            if (needsR3Flag) {
                cmd.add("-3");
            }
            cmd.add("--time");
            cmd.add(String.format(Locale.ROOT, "%.8f", timeRatio));
            cmd.add("--quiet");
            cmd.add(inWav.toAbsolutePath().toString());
            cmd.add(outWav.toAbsolutePath().toString());

            Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            try (InputStream is = proc.getInputStream()) {
                is.transferTo(outBuf);
            }
            int exit;
            try {
                exit = proc.waitFor();
            } catch (InterruptedException e) {
                proc.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted waiting for rubberband", e);
            }
            if (exit != 0) {
                String msg = outBuf.toString(StandardCharsets.UTF_8).strip();
                throw new IOException("rubberband failed (exit " + exit + ")"
                        + (msg.isEmpty() ? "" : ": " + msg));
            }
            return RealLoopAudioDecoder.decodeWavNative(outWav);
        } finally {
            Files.deleteIfExists(inWav);
            Files.deleteIfExists(outWav);
        }
    }

    /** Writes a standard 48 kHz stereo 32-bit IEEE float WAV readable by libsndfile / Rubber Band. */
    static void writeFloat32StereoWav(Path path, float[] interleavedPcm, int frames) throws IOException {
        int channels = RealLoopAudioDecoder.CHANNELS;
        int sampleRate = RealLoopAudioDecoder.SAMPLE_RATE;
        int blockAlign = channels * 4;
        int dataBytes = frames * blockAlign;
        int riffSize = 36 + dataBytes;

        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        hdr.putInt(riffSize);
        hdr.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        hdr.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        hdr.putInt(16); // PCM/IEEE fmt chunk size
        hdr.putShort((short) 3); // WAVE_FORMAT_IEEE_FLOAT
        hdr.putShort((short) channels);
        hdr.putInt(sampleRate);
        hdr.putInt(sampleRate * blockAlign);
        hdr.putShort((short) blockAlign);
        hdr.putShort((short) 32);
        hdr.put("data".getBytes(StandardCharsets.US_ASCII));
        hdr.putInt(dataBytes);

        byte[] sampleBytes = new byte[dataBytes];
        ByteBuffer sb = ByteBuffer.wrap(sampleBytes).order(ByteOrder.LITTLE_ENDIAN);
        int totalSamples = frames * channels;
        for (int i = 0; i < totalSamples; i++) {
            sb.putFloat(interleavedPcm[i]);
        }

        try (OutputStream os = Files.newOutputStream(path)) {
            os.write(hdr.array());
            os.write(sampleBytes);
        }
    }

    private static ResolvedBin resolveExecutable() {
        for (String p : List.of("/opt/homebrew/bin/rubberband-r3", "/usr/local/bin/rubberband-r3")) {
            if (Files.isExecutable(Path.of(p))) {
                return new ResolvedBin(p, false);
            }
        }
        String onPathR3 = findOnPath("rubberband-r3");
        if (onPathR3 != null) {
            return new ResolvedBin(onPathR3, false);
        }
        for (String p : List.of("/opt/homebrew/bin/rubberband", "/usr/local/bin/rubberband")) {
            if (Files.isExecutable(Path.of(p))) {
                return new ResolvedBin(p, true);
            }
        }
        String onPath = findOnPath("rubberband");
        if (onPath != null) {
            return new ResolvedBin(onPath, true);
        }
        return null;
    }

    private static String findOnPath(String binary) {
        String envPath = System.getenv("PATH");
        if (envPath == null || envPath.isBlank()) {
            return null;
        }
        for (String dir : envPath.split(java.io.File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            Path candidate = Path.of(dir, binary);
            if (Files.isExecutable(candidate) && Files.isRegularFile(candidate)) {
                return candidate.toAbsolutePath().toString();
            }
        }
        return null;
    }
}
