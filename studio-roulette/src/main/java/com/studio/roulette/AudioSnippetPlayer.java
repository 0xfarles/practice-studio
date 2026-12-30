package com.studio.roulette;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;

/**
 * Native Java 48 kHz stereo audition player for 10-second prompt snippets.
 *
 * <p>Reads demixed {@code bass.wav}, {@code drums.wav}, and {@code other.wav}
 * slices directly from disk with zero Python dependency (applying peak ceiling
 * and 10 ms cosine fade-in/out for clean listening), and falls back to
 * {@link MusicCoCaBridge#fetchSnippetWav} when sources are FLAC.
 */
public final class AudioSnippetPlayer implements AutoCloseable {

    private static final int TARGET_SR = 48_000;
    private static final int TARGET_CHANNELS = 2;

    private Clip activeClip;
    private Runnable onPlaybackStopped;

    public synchronized void setOnPlaybackStopped(Runnable callback) {
        this.onPlaybackStopped = callback;
    }

    /** Loads &amp; plays a snippet off-EDT; safe to call repeatedly (stops any previous clip). */
    public void playWindow(PromptWindow window, double otherGainDb, MusicCoCaBridge flacFallback) throws Exception {
        byte[] wavBytes = tryMixDemixedWavSlice(window, otherGainDb);
        if (wavBytes == null) {
            if (flacFallback == null) {
                throw new IOException("Source audio is not 48 kHz WAV stems and no snippet fallback is configured");
            }
            wavBytes = flacFallback.fetchSnippetWav(
                    window.trackId(), window.startSec(), window.durationSec(), otherGainDb);
        }
        playWavBytes(wavBytes);
    }

    public synchronized void playWavBytes(byte[] wavBytes) throws Exception {
        stop();
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wavBytes))) {
            AudioFormat base = ais.getFormat();
            AudioFormat pcm16 = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    base.getSampleRate(),
                    16,
                    base.getChannels(),
                    base.getChannels() * 2,
                    base.getSampleRate(),
                    false
            );
            try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm16, ais)) {
                Clip clip = AudioSystem.getClip();
                clip.open(decoded);
                clip.addLineListener(ev -> {
                    if (ev.getType() == LineEvent.Type.STOP) {
                        Runnable cb;
                        synchronized (AudioSnippetPlayer.this) {
                            cb = onPlaybackStopped;
                        }
                        if (cb != null) {
                            cb.run();
                        }
                    }
                });
                activeClip = clip;
                clip.start();
            }
        }
    }

    public synchronized boolean isPlaying() {
        return activeClip != null && activeClip.isRunning();
    }

    public synchronized double positionFraction() {
        if (activeClip == null || activeClip.getMicrosecondLength() <= 0) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0,
                activeClip.getMicrosecondPosition() / (double) activeClip.getMicrosecondLength()));
    }

    public synchronized void stop() {
        if (activeClip != null) {
            try {
                activeClip.stop();
                activeClip.close();
            } catch (Exception ignored) {
            }
            activeClip = null;
        }
    }

    @Override
    public void close() {
        stop();
    }

    /**
     * Direct 48 kHz stereo PCM mixer for demixed WAV directories ({@code bass.wav},
     * {@code drums.wav}, {@code other.wav}). Returns {@code null} if stems are FLAC or missing.
     */
    static byte[] tryMixDemixedWavSlice(PromptWindow window, double otherGainDb) throws IOException {
        if (!window.isDemixedAccomp()) {
            return null;
        }
        Path dir = Path.of(window.sourcePath());
        Path bass = dir.resolve("bass.wav");
        Path drums = dir.resolve("drums.wav");
        Path other = dir.resolve("other.wav");
        if (!Files.isRegularFile(bass) || !Files.isRegularFile(drums) || !Files.isRegularFile(other)) {
            return null;
        }

        int startFrame = Math.max(0, (int) Math.round(window.startSec() * TARGET_SR));
        int wantFrames = Math.max(TARGET_SR, (int) Math.round(window.durationSec() * TARGET_SR));

        float[] b = readWavSliceStereo48k(bass, startFrame, wantFrames);
        float[] d = readWavSliceStereo48k(drums, startFrame, wantFrames);
        float[] o = readWavSliceStereo48k(other, startFrame, wantFrames);
        if (b == null || d == null || o == null) {
            return null;
        }
        int samples = Math.min(b.length, Math.min(d.length, o.length));
        if (samples < TARGET_CHANNELS) {
            return null;
        }

        float otherScale = (float) Math.pow(10.0, Math.clamp(otherGainDb, -12.0, 12.0) / 20.0);
        float[] mix = new float[samples];
        float peak = 0.0f;
        for (int i = 0; i < samples; i++) {
            float v = b[i] + d[i] + o[i] * otherScale;
            mix[i] = v;
            peak = Math.max(peak, Math.abs(v));
        }
        if (peak > 0.95f) {
            float norm = 0.95f / peak;
            for (int i = 0; i < samples; i++) {
                mix[i] *= norm;
            }
        }
        int frames = samples / TARGET_CHANNELS;
        int fadeFrames = Math.min(frames / 4, (int) Math.round(TARGET_SR * 0.010));
        for (int f = 0; f < fadeFrames; f++) {
            float gain = (float) (0.5 * (1.0 - Math.cos(Math.PI * f / fadeFrames)));
            int head = f * 2;
            int tail = (frames - 1 - f) * 2;
            mix[head] *= gain;
            mix[head + 1] *= gain;
            mix[tail] *= gain;
            mix[tail + 1] *= gain;
        }
        return encodePcm16Wav(mix, TARGET_SR, TARGET_CHANNELS);
    }

    private static float[] readWavSliceStereo48k(Path wavPath, int startFrame, int wantFrames) throws IOException {
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(wavPath.toFile())) {
            AudioFormat fmt = ais.getFormat();
            if (Math.round(fmt.getSampleRate()) != TARGET_SR || fmt.getChannels() != TARGET_CHANNELS) {
                return null;
            }
            int sampleSizeBits = fmt.getSampleSizeInBits();
            int frameSize = fmt.getFrameSize();
            if (frameSize <= 0 || (sampleSizeBits != 16 && sampleSizeBits != 24 && sampleSizeBits != 32)) {
                return null;
            }
            long skipBytes = (long) startFrame * frameSize;
            long skipped = 0;
            while (skipped < skipBytes) {
                long n = ais.skip(skipBytes - skipped);
                if (n <= 0) {
                    break;
                }
                skipped += n;
            }
            byte[] raw = ais.readNBytes(wantFrames * frameSize);
            int actualFrames = raw.length / frameSize;
            float[] out = new float[actualFrames * TARGET_CHANNELS];
            boolean bigEndian = fmt.isBigEndian();
            boolean isFloat = fmt.getEncoding() == AudioFormat.Encoding.PCM_FLOAT;

            int bytesPerSample = sampleSizeBits / 8;
            for (int s = 0; s < out.length; s++) {
                int off = s * bytesPerSample;
                if (isFloat && sampleSizeBits == 32) {
                    int bits = bigEndian
                            ? ((raw[off] & 0xFF) << 24) | ((raw[off + 1] & 0xFF) << 16)
                                    | ((raw[off + 2] & 0xFF) << 8) | (raw[off + 3] & 0xFF)
                            : (raw[off] & 0xFF) | ((raw[off + 1] & 0xFF) << 8)
                                    | ((raw[off + 2] & 0xFF) << 16) | ((raw[off + 3] & 0xFF) << 24);
                    out[s] = Float.intBitsToFloat(bits);
                } else if (sampleSizeBits == 16) {
                    int val = bigEndian
                            ? (raw[off] << 8) | (raw[off + 1] & 0xFF)
                            : (raw[off + 1] << 8) | (raw[off] & 0xFF);
                    out[s] = val / 32768.0f;
                } else if (sampleSizeBits == 24) {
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
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] encodePcm16Wav(float[] samples, int sampleRate, int channels) {
        int dataBytes = samples.length * 2;
        ByteBuffer buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes());
        buf.putInt(36 + dataBytes);
        buf.put("WAVE".getBytes());
        buf.put("fmt ".getBytes());
        buf.putInt(16);
        buf.putShort((short) 1);
        buf.putShort((short) channels);
        buf.putInt(sampleRate);
        buf.putInt(sampleRate * channels * 2);
        buf.putShort((short) (channels * 2));
        buf.putShort((short) 16);
        buf.put("data".getBytes());
        buf.putInt(dataBytes);
        for (float f : samples) {
            float clamped = Math.max(-1.0f, Math.min(1.0f, f));
            buf.putShort((short) Math.round(clamped * 32767.0f));
        }
        return buf.array();
    }
}
