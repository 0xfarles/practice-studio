package com.studio.harmonic.realloops;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

/**
 * Decodes 48 kHz stereo PCM buffers from {@code .wav} (16/24/32-bit PCM &amp; 32-bit float
 * natively via JavaSound) or {@code .flac} (transparent {@code ffmpeg} pipe fallback),
 * strictly asserting {@code 48,000 Hz}, 2-channel stereo, and exact stem sample-count parity.
 */
public final class RealLoopAudioDecoder {

    public static final int SAMPLE_RATE = 48_000;
    public static final int CHANNELS = 2;

    /** One continuous 48 kHz stereo bed. The looper serializes calls under its audio lock. */
    public interface LiveBed {
        void renderStereo(float[] stereo, int frames);

        /**
         * Optional single-pass unclipped float32 split render into separate Pad and Drum stereo buffers
         * sharing one musical clock. Returns {@code true} when split stems were populated.
         */
        default boolean renderSplitStems(float[] padStereo, float[] drumStereo, int frames) {
            renderStereo(padStereo, frames);
            java.util.Arrays.fill(drumStereo, 0, frames * CHANNELS, 0.0f);
            return false;
        }

        void rewind();
        double beat();
        double bpm();
        double targetBpm();
    }

    /** Pre-loaded interleaved stereo float buffers for one section (length = {@code frameCount * 2}). */
    public record LoadedSectionAudio(
            RealLoopSection section,
            int frameCount,
            float[] guitarPcm,
            float[] otherPcm,
            LiveBed liveBed
    ) {
        public LoadedSectionAudio(RealLoopSection section, int frameCount, float[] guitarPcm, float[] otherPcm) {
            this(section, frameCount, guitarPcm, otherPcm, null);
        }

        /** Live beds reuse one scratch block, with musical time supplied by the renderer. */
        public static LoadedSectionAudio live(RealLoopSection section, LiveBed source) {
            int frames = WavSectionLooperEngine.CHUNK_FRAMES;
            return new LoadedSectionAudio(section, frames, null, new float[frames * CHANNELS],
                    Objects.requireNonNull(source));
        }

        public LoadedSectionAudio {
            if (liveBed != null && (!section.singleBed() || guitarPcm != null
                    || frameCount != WavSectionLooperEngine.CHUNK_FRAMES)) {
                throw new IllegalArgumentException("A live bed requires a single stereo output block");
            }
            if (frameCount <= 0) {
                throw new IllegalArgumentException("frameCount must be > 0: " + frameCount);
            }
            if (guitarPcm != null && guitarPcm.length != frameCount * CHANNELS) {
                throw new IllegalArgumentException("guitarPcm length mismatch");
            }
            if (otherPcm != null && otherPcm.length != frameCount * CHANNELS) {
                throw new IllegalArgumentException("otherPcm length mismatch");
            }
            if (guitarPcm == null && otherPcm == null) {
                throw new IllegalArgumentException("At least one stem buffer is required");
            }
        }
    }

    private RealLoopAudioDecoder() {
    }

    /** Decodes all section stems for a track (safe to call off-EDT before installing on UI thread). */
    public static List<LoadedSectionAudio> decodeTrack(RealLoopTrack track) throws IOException {
        Objects.requireNonNull(track, "track");
        List<LoadedSectionAudio> decoded = new ArrayList<>(track.sections().size());
        for (RealLoopSection sec : track.sections()) {
            decoded.add(loadSectionBuffers(sec));
        }
        return List.copyOf(decoded);
    }

    /** Loads all stems for a section and enforces exact sample-count parity across stems. */
    public static LoadedSectionAudio loadSectionBuffers(RealLoopSection section) throws IOException {
        float[] guitar = section.guitarStemPath() != null ? decodeStereo48k(section.guitarStemPath()) : null;
        float[] other = section.otherStemPath() != null ? decodeStereo48k(section.otherStemPath()) : null;

        if (guitar != null && other != null && guitar.length != other.length) {
            throw new IOException(String.format(
                    "Stem sample-count parity violation in section '%s': guitar=%d frames vs other=%d frames",
                    section.name(), guitar.length / CHANNELS, other.length / CHANNELS));
        }
        int samples = guitar != null ? guitar.length : other.length;
        int frames = samples / CHANNELS;
        if (frames <= 0) {
            throw new IOException("Section '" + section.name() + "' decoded to 0 audio frames");
        }
        return new LoadedSectionAudio(section, frames, guitar, other);
    }

    /** Decodes a 48 kHz stereo {@code .wav} or {@code .flac} file into interleaved stereo float PCM. */
    public static float[] decodeStereo48k(Path path) throws IOException {
        if (path == null || !Files.isRegularFile(path)) {
            throw new IOException("Audio file not found: " + path);
        }
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".flac")) {
            return decodeViaFfmpeg(path);
        }
        return decodeWavNative(path);
    }

    /** Native JavaSound 48 kHz stereo WAV reader (16/24/32-bit PCM signed &amp; 32-bit IEEE float). */
    public static float[] decodeWavNative(Path wavPath) throws IOException {
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(wavPath.toFile())) {
            AudioFormat fmt = ais.getFormat();
            int sr = Math.round(fmt.getSampleRate());
            int ch = fmt.getChannels();
            if (sr != SAMPLE_RATE) {
                throw new IOException("Expected 48000 Hz WAV, got " + sr + " Hz: " + wavPath);
            }
            if (ch != CHANNELS) {
                throw new IOException("Expected 2-channel stereo WAV, got " + ch + " ch: " + wavPath);
            }
            int bits = fmt.getSampleSizeInBits();
            int frameSize = fmt.getFrameSize();
            if (frameSize <= 0 || (bits != 16 && bits != 24 && bits != 32)) {
                throw new IOException("Unsupported WAV bit depth " + bits + " in " + wavPath);
            }
            AudioFormat.Encoding enc = fmt.getEncoding();
            boolean isFloat = enc == AudioFormat.Encoding.PCM_FLOAT;
            boolean isSigned = enc == AudioFormat.Encoding.PCM_SIGNED;
            if (!isFloat && !isSigned) {
                throw new IOException("Unsupported WAV encoding " + enc + " in " + wavPath);
            }

            byte[] raw = ais.readAllBytes();
            int actualFrames = raw.length / frameSize;
            if (actualFrames <= 0) {
                throw new IOException("WAV contains 0 frames: " + wavPath);
            }
            float[] out = new float[actualFrames * CHANNELS];
            boolean bigEndian = fmt.isBigEndian();
            int bytesPerSample = bits / 8;

            for (int s = 0; s < out.length; s++) {
                int off = s * bytesPerSample;
                if (isFloat && bits == 32) {
                    int word = bigEndian
                            ? ((raw[off] & 0xFF) << 24) | ((raw[off + 1] & 0xFF) << 16)
                                    | ((raw[off + 2] & 0xFF) << 8) | (raw[off + 3] & 0xFF)
                            : (raw[off] & 0xFF) | ((raw[off + 1] & 0xFF) << 8)
                                    | ((raw[off + 2] & 0xFF) << 16) | ((raw[off + 3] & 0xFF) << 24);
                    out[s] = Float.intBitsToFloat(word);
                } else if (bits == 16) {
                    int val = bigEndian
                            ? (raw[off] << 8) | (raw[off + 1] & 0xFF)
                            : (raw[off + 1] << 8) | (raw[off] & 0xFF);
                    out[s] = val / 32768.0f;
                } else if (bits == 24) {
                    int val = bigEndian
                            ? (raw[off] << 16) | ((raw[off + 1] & 0xFF) << 8) | (raw[off + 2] & 0xFF)
                            : (raw[off + 2] << 16) | ((raw[off + 1] & 0xFF) << 8) | (raw[off] & 0xFF);
                    out[s] = val / 8388608.0f;
                } else {
                    int val = bigEndian
                            ? (raw[off] << 24) | ((raw[off + 1] & 0xFF) << 16)
                                    | ((raw[off + 2] & 0xFF) << 8) | (raw[off + 3] & 0xFF)
                            : (raw[off + 3] << 24) | ((raw[off + 2] & 0xFF) << 16)
                                    | ((raw[off + 1] & 0xFF) << 8) | (raw[off] & 0xFF);
                    out[s] = val / 2147483648.0f;
                }
            }
            return out;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to decode WAV " + wavPath + ": " + e.getMessage(), e);
        }
    }

    /** Transparent {@code ffmpeg} pipe decoder for lossless 48 kHz stereo {@code .flac} stems. */
    public static float[] decodeViaFfmpeg(Path audioPath) throws IOException {
        String ffmpeg = resolveFfmpegExecutable();
        List<String> cmd = List.of(
                ffmpeg,
                "-v", "error",
                "-i", audioPath.toAbsolutePath().toString(),
                "-f", "f32le",
                "-acodec", "pcm_f32le",
                "-ar", String.valueOf(SAMPLE_RATE),
                "-ac", String.valueOf(CHANNELS),
                "pipe:1"
        );
        Process proc = new ProcessBuilder(cmd).start();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Thread errDrain = new Thread(() -> {
            try (InputStream es = proc.getErrorStream()) {
                es.transferTo(errBuf);
            } catch (IOException ignored) {
            }
        }, "ffmpeg-stderr-drain");
        errDrain.setDaemon(true);
        errDrain.start();

        byte[] raw;
        try (InputStream is = proc.getInputStream()) {
            raw = is.readAllBytes();
        }
        int exit;
        try {
            exit = proc.waitFor();
            errDrain.join(2000L);
        } catch (InterruptedException e) {
            proc.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted decoding FLAC via ffmpeg: " + audioPath, e);
        }
        if (exit != 0) {
            String stderr = errBuf.toString(StandardCharsets.UTF_8).strip();
            throw new IOException("ffmpeg failed (exit " + exit + ") decoding " + audioPath
                    + (stderr.isEmpty() ? "" : ": " + stderr));
        }
        int sampleCount = raw.length / 4;
        int frames = sampleCount / CHANNELS;
        if (frames <= 0) {
            throw new IOException("ffmpeg decoded 0 frames from " + audioPath);
        }
        float[] out = new float[frames * CHANNELS];
        ByteBuffer bb = ByteBuffer.wrap(raw, 0, out.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        bb.asFloatBuffer().get(out);
        return out;
    }

    static String resolveFfmpegExecutable() {
        for (String candidate : List.of("/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg")) {
            if (Files.isExecutable(Path.of(candidate))) {
                return candidate;
            }
        }
        return "ffmpeg";
    }
}
