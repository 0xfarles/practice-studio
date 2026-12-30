package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Production 48 kHz stereo {@link PcmAudioSink} backed by {@link SourceDataLine},
 * supporting explicit macOS audio device routing (e.g., {@code BlackHole 2ch},
 * {@code MacBook Pro Speakers}, USB interfaces).
 */
public final class JavaSoundPcmSink implements PcmAudioSink {

    private static final Logger LOG = LoggerFactory.getLogger(JavaSoundPcmSink.class);

    public static final AudioFormat FORMAT_48K_16_STEREO = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            RealLoopAudioDecoder.SAMPLE_RATE,
            16,
            RealLoopAudioDecoder.CHANNELS,
            RealLoopAudioDecoder.CHANNELS * 2,
            RealLoopAudioDecoder.SAMPLE_RATE,
            false
    );

    private SourceDataLine line;
    private String activeDevice = SYSTEM_DEFAULT_DEVICE;

    @Override
    public synchronized void open(String deviceName, int sampleRate, int channels, int bufferFrames) throws IOException {
        close();
        AudioFormat fmt = new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                sampleRate,
                16,
                channels,
                channels * 2,
                sampleRate,
                false
        );
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
        String requested = (deviceName == null || deviceName.isBlank()) ? SYSTEM_DEFAULT_DEVICE : deviceName.strip();

        try {
            SourceDataLine opened = null;
            String resolvedName = SYSTEM_DEFAULT_DEVICE;
            if (!SYSTEM_DEFAULT_DEVICE.equalsIgnoreCase(requested)) {
                Mixer.Info match = findMixer(requested, info);
                if (match != null) {
                    Mixer mixer = AudioSystem.getMixer(match);
                    opened = (SourceDataLine) mixer.getLine(info);
                    resolvedName = match.getName();
                } else {
                    LOG.warn("Requested audio output device '{}' not found; falling back to {}",
                            requested, SYSTEM_DEFAULT_DEVICE);
                }
            }
            if (opened == null) {
                opened = (SourceDataLine) AudioSystem.getLine(info);
                resolvedName = SYSTEM_DEFAULT_DEVICE;
            }
            int bufferBytes = Math.max(4096, bufferFrames * fmt.getFrameSize());
            opened.open(fmt, bufferBytes);
            this.line = opened;
            this.activeDevice = resolvedName;
            LOG.info("Opened 48 kHz Real Loops audio output on '{}' (buffer={} frames)", resolvedName, bufferFrames);
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            throw new IOException("Cannot open audio output '" + requested + "': " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void start() {
        if (line != null && !line.isRunning()) {
            line.start();
        }
    }

    @Override
    public synchronized void stop() {
        if (line != null && line.isRunning()) {
            line.stop();
        }
    }

    @Override
    public synchronized void flush() {
        if (line != null) {
            line.flush();
        }
    }

    @Override
    public int writePcm16(byte[] pcmBytes, int offset, int length) {
        SourceDataLine current;
        synchronized (this) {
            current = this.line;
        }
        if (current == null || !current.isOpen()) {
            return 0;
        }
        return current.write(pcmBytes, offset, length);
    }

    @Override
    public long audibleFramePosition() {
        SourceDataLine current;
        synchronized (this) {
            current = this.line;
        }
        return current == null ? 0L : current.getLongFramePosition();
    }

    @Override
    public synchronized String activeDeviceName() {
        return activeDevice;
    }

    @Override
    public List<String> listOutputDevices() {
        return enumerateOutputDevices();
    }

    public static List<String> enumerateOutputDevices() {
        List<String> out = new ArrayList<>();
        out.add(SYSTEM_DEFAULT_DEVICE);
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, FORMAT_48K_16_STEREO);
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                if (m.isLineSupported(info)) {
                    String name = mi.getName();
                    if (name != null && !name.isBlank() && !out.contains(name)) {
                        out.add(name);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return List.copyOf(out);
    }

    private static Mixer.Info findMixer(String requested, DataLine.Info info) {
        Mixer.Info partial = null;
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                if (!m.isLineSupported(info)) {
                    continue;
                }
                if (mi.getName().equalsIgnoreCase(requested)) {
                    return mi;
                }
                if (partial == null && mi.getName().toLowerCase().contains(requested.toLowerCase())) {
                    partial = mi;
                }
            } catch (Exception ignored) {
            }
        }
        return partial;
    }

    @Override
    public synchronized void close() {
        if (line != null) {
            try {
                line.stop();
                line.flush();
                line.close();
            } catch (Exception ignored) {
            }
            line = null;
        }
    }
}
