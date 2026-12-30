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
 * Supports 2-channel stereo and 4-channel joint {@code guitar + other} stretching in a single call.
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
            throw new IOException("rubberband CLI not installed (run: brew install rubberband)");
        }
        if (channels <= 0) {
            throw new IllegalArgumentException("channels must be > 0: " + channels);
        }
        Path inWav = Files.createTempFile("studio-rb-in-", ".wav");
        Path outWav = Files.createTempFile("studio-rb-out-", ".wav");
        try {
            writeFloat32Wav(inWav, paddedInterleavedPcm, paddedFrames, channels);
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
            return readWav48k(outWav, channels);
        } finally {
            Files.deleteIfExists(inWav);
            Files.deleteIfExists(outWav);
        }
    }

    /** Writes a standard 48 kHz multi-channel 32-bit IEEE float WAV readable by libsndfile / Rubber Band. */
    static void writeFloat32Wav(Path path, float[] interleavedPcm, int frames, int channels) throws IOException {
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

    /**
     * Reads a 48 kHz WAV written by {@code rubberband} with arbitrary channel count (2 or 4),
     * handling IEEE float, signed PCM (16/24/32-bit), and {@code WAVE_FORMAT_EXTENSIBLE} headers.
     */
    static float[] readWav48k(Path wavPath, int expectedChannels) throws IOException {
        byte[] raw = Files.readAllBytes(wavPath);
        if (raw.length < 44) {
            throw new IOException("Truncated WAV output from rubberband: " + wavPath);
        }
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        if (bb.getInt(0) != 0x46464952 || bb.getInt(8) != 0x45564157) { // "RIFF" / "WAVE"
            throw new IOException("Invalid RIFF/WAVE header in rubberband output: " + wavPath);
        }

        int fmtTag = -1;
        int channels = -1;
        int sampleRate = -1;
        int bitsPerSample = -1;
        int dataOffset = -1;
        int dataSize = -1;

        int pos = 12;
        while (pos + 8 <= raw.length) {
            int chunkId = bb.getInt(pos);
            int chunkSize = bb.getInt(pos + 4);
            int chunkDataPos = pos + 8;
            if (chunkSize < 0 || chunkDataPos + chunkSize > raw.length) {
                // Clamp gracefully if a trailing chunk header overstates EOF
                chunkSize = Math.max(0, raw.length - chunkDataPos);
            }
            if (chunkId == 0x20746D66 && chunkSize >= 16) { // "fmt "
                fmtTag = bb.getShort(chunkDataPos) & 0xFFFF;
                channels = bb.getShort(chunkDataPos + 2) & 0xFFFF;
                sampleRate = bb.getInt(chunkDataPos + 4);
                bitsPerSample = bb.getShort(chunkDataPos + 14) & 0xFFFF;
                if (fmtTag == 0xFFFE && chunkSize >= 40) { // WAVE_FORMAT_EXTENSIBLE -> subformat tag
                    fmtTag = bb.getShort(chunkDataPos + 24) & 0xFFFF;
                }
            } else if (chunkId == 0x61746164) { // "data"
                dataOffset = chunkDataPos;
                dataSize = chunkSize;
                break;
            }
            pos = chunkDataPos + chunkSize + (chunkSize & 1);
        }

        if (fmtTag < 0 || dataOffset < 0 || dataSize <= 0) {
            throw new IOException("Missing fmt/data chunk in rubberband output: " + wavPath);
        }
        if (sampleRate != RealLoopAudioDecoder.SAMPLE_RATE) {
            throw new IOException("Expected 48000 Hz rubberband WAV, got " + sampleRate + " Hz");
        }
        if (channels != expectedChannels) {
            throw new IOException("Expected " + expectedChannels + "-channel rubberband WAV, got " + channels);
        }
        int bytesPerSample = bitsPerSample / 8;
        int frameSize = channels * bytesPerSample;
        if (frameSize <= 0) {
            throw new IOException("Invalid bitsPerSample=" + bitsPerSample + " in rubberband output");
        }
        int frames = dataSize / frameSize;
        if (frames <= 0) {
            throw new IOException("rubberband output contains 0 frames");
        }
        float[] out = new float[frames * channels];
        if (fmtTag == 3 && bitsPerSample == 32) {
            for (int s = 0; s < out.length; s++) {
                out[s] = bb.getFloat(dataOffset + s * 4);
            }
        } else if (fmtTag == 1 && bitsPerSample == 16) {
            for (int s = 0; s < out.length; s++) {
                out[s] = bb.getShort(dataOffset + s * 2) / 32768.0f;
            }
        } else if (fmtTag == 1 && bitsPerSample == 24) {
            for (int s = 0; s < out.length; s++) {
                int off = dataOffset + s * 3;
                int val = (raw[off + 2] << 16) | ((raw[off + 1] & 0xFF) << 8) | (raw[off] & 0xFF);
                out[s] = val / 8388608.0f;
            }
        } else if (fmtTag == 1 && bitsPerSample == 32) {
            for (int s = 0; s < out.length; s++) {
                out[s] = bb.getInt(dataOffset + s * 4) / 2147483648.0f;
            }
        } else {
            throw new IOException("Unsupported rubberband WAV format tag=0x"
                    + Integer.toHexString(fmtTag) + " bits=" + bitsPerSample);
        }
        return out;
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
