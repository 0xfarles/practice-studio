package com.studio.harmonic.realloops;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.concurrent.TimeUnit;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Production 48 kHz stereo {@link PcmAudioSink} backed by {@link SourceDataLine},
 * supporting explicit macOS audio device routing (e.g., {@code BlackHole 2ch},
 * {@code MacBook Pro Speakers}, USB interfaces).
 *
 * <p>Fails loudly with {@link IOException} if a configured named output device is absent
 * (never silently falls back to System Default or partial substring matches), and checks the
 * hardware device sample rate against 48,000 Hz on open.
 */
public final class JavaSoundPcmSink implements PcmAudioSink {

    private static final Logger LOG = LoggerFactory.getLogger(JavaSoundPcmSink.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final double SAMPLE_RATE_TOLERANCE_HZ = 1.0;

    @FunctionalInterface
    interface DeviceSampleRateProbe {
        OptionalDouble querySampleRateHz(String resolvedDeviceName, boolean isSystemDefault);
    }

    public static final AudioFormat FORMAT_48K_16_STEREO = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            RealLoopAudioDecoder.SAMPLE_RATE,
            16,
            RealLoopAudioDecoder.CHANNELS,
            RealLoopAudioDecoder.CHANNELS * 2,
            RealLoopAudioDecoder.SAMPLE_RATE,
            false
    );

    private final DeviceSampleRateProbe sampleRateProbe;
    private SourceDataLine line;
    private String activeDevice = SYSTEM_DEFAULT_DEVICE;
    private String lastSampleRateWarning = "";
    private OptionalDouble detectedDeviceSampleRateHz = OptionalDouble.empty();

    public JavaSoundPcmSink() {
        this(JavaSoundPcmSink::queryMacOsDeviceSampleRate);
    }

    JavaSoundPcmSink(DeviceSampleRateProbe sampleRateProbe) {
        this.sampleRateProbe = Objects.requireNonNull(sampleRateProbe, "sampleRateProbe");
    }

    @Override
    public synchronized void open(String deviceName, int sampleRate, int channels, int bufferFrames) throws IOException {
        close();
        this.lastSampleRateWarning = "";
        this.detectedDeviceSampleRateHz = OptionalDouble.empty();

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
        boolean isSystemDefault = SYSTEM_DEFAULT_DEVICE.equalsIgnoreCase(requested);

        try {
            SourceDataLine opened;
            String resolvedName;
            if (isSystemDefault) {
                opened = (SourceDataLine) AudioSystem.getLine(info);
                resolvedName = SYSTEM_DEFAULT_DEVICE;
            } else {
                Mixer.Info match = findMixer(requested, info);
                if (match == null) {
                    String msg = "Audio output device '" + requested + "' not found";
                    LOG.error("{}; refusing silent fallback to {}", msg, SYSTEM_DEFAULT_DEVICE);
                    throw new IOException(msg);
                }
                Mixer mixer = AudioSystem.getMixer(match);
                opened = (SourceDataLine) mixer.getLine(info);
                resolvedName = match.getName();
            }
            int bufferBytes = Math.max(4096, bufferFrames * fmt.getFrameSize());
            opened.open(fmt, bufferBytes);
            this.line = opened;
            this.activeDevice = resolvedName;

            checkDeviceSampleRateLocked(opened, resolvedName,
                    isSystemDefault || "Default Audio Device".equalsIgnoreCase(resolvedName));

            LOG.info("Opened 48 kHz Real Loops audio output on '{}' (buffer={} frames)", resolvedName, bufferFrames);
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            throw new IOException("Cannot open audio output '" + requested + "': " + e.getMessage(), e);
        }
    }

    public synchronized String lastSampleRateWarning() {
        return lastSampleRateWarning;
    }

    public synchronized OptionalDouble detectedDeviceSampleRateHz() {
        return detectedDeviceSampleRateHz;
    }

    private void checkDeviceSampleRateLocked(SourceDataLine opened, String resolvedName, boolean isDefaultOutput) {
        OptionalDouble hwRate = OptionalDouble.empty();
        try {
            hwRate = sampleRateProbe.querySampleRateHz(resolvedName, isDefaultOutput);
        } catch (Exception e) {
            LOG.debug("Hardware sample-rate probe failed for '{}': {}", resolvedName, e.getMessage());
        }

        double rateToCheck = Double.NaN;
        if (hwRate.isPresent() && Double.isFinite(hwRate.getAsDouble()) && hwRate.getAsDouble() > 0.0) {
            rateToCheck = hwRate.getAsDouble();
            this.detectedDeviceSampleRateHz = hwRate;
        } else {
            float lineRate = opened.getFormat().getSampleRate();
            if (lineRate != AudioSystem.NOT_SPECIFIED && Float.isFinite(lineRate) && lineRate > 0.0f) {
                rateToCheck = lineRate;
                this.detectedDeviceSampleRateHz = OptionalDouble.of(lineRate);
            }
        }

        if (Double.isFinite(rateToCheck)
                && Math.abs(rateToCheck - RealLoopAudioDecoder.SAMPLE_RATE) > SAMPLE_RATE_TOLERANCE_HZ) {
            String warning = String.format(
                    Locale.ROOT,
                    "Audio output device '%s' sample rate is %.0f Hz (expected %d Hz); "
                            + "JavaSound/CoreAudio will silently resample",
                    resolvedName, rateToCheck, RealLoopAudioDecoder.SAMPLE_RATE);
            this.lastSampleRateWarning = warning;
            LOG.warn(warning);
        } else {
            this.lastSampleRateWarning = "";
        }
    }

    static OptionalDouble queryMacOsDeviceSampleRate(String resolvedDeviceName, boolean isSystemDefault) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("mac")) {
            return OptionalDouble.empty();
        }
        Process proc = null;
        try {
            proc = new ProcessBuilder("system_profiler", "SPAudioDataType", "-json")
                    .redirectErrorStream(true)
                    .start();
            byte[] out = proc.getInputStream().readAllBytes();
            if (!proc.waitFor(2, TimeUnit.SECONDS) || proc.exitValue() != 0) {
                return OptionalDouble.empty();
            }
            return parseMacOsAudioSampleRateJson(
                    new String(out, StandardCharsets.UTF_8), resolvedDeviceName, isSystemDefault);
        } catch (Exception e) {
            return OptionalDouble.empty();
        } finally {
            if (proc != null && proc.isAlive()) {
                proc.destroyForcibly();
            }
        }
    }

    static OptionalDouble parseMacOsAudioSampleRateJson(
            String json,
            String resolvedDeviceName,
            boolean isSystemDefault
    ) {
        if (json == null || json.isBlank()) {
            return OptionalDouble.empty();
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode sections = root.path("SPAudioDataType");
            if (!sections.isArray()) {
                return OptionalDouble.empty();
            }
            OptionalDouble fallbackNameMatch = OptionalDouble.empty();
            for (JsonNode section : sections) {
                JsonNode items = section.path("_items");
                if (!items.isArray()) {
                    continue;
                }
                for (JsonNode item : items) {
                    JsonNode rateNode = item.path("coreaudio_device_srate");
                    if (!rateNode.isNumber()) {
                        continue;
                    }
                    double rate = rateNode.asDouble(-1.0);
                    if (!(rate > 0.0)) {
                        continue;
                    }
                    if (isSystemDefault) {
                        if ("spaudio_yes".equalsIgnoreCase(
                                item.path("coreaudio_default_audio_output_device").asText(""))) {
                            return OptionalDouble.of(rate);
                        }
                    } else if (resolvedDeviceName != null
                            && resolvedDeviceName.equalsIgnoreCase(item.path("_name").asText(""))) {
                        if (item.path("coreaudio_device_output").asInt(0) > 0) {
                            return OptionalDouble.of(rate);
                        }
                        if (fallbackNameMatch.isEmpty()) {
                            fallbackNameMatch = OptionalDouble.of(rate);
                        }
                    }
                }
            }
            return fallbackNameMatch;
        } catch (Exception e) {
            return OptionalDouble.empty();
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
    public int availableBufferFrames() {
        SourceDataLine current;
        synchronized (this) {
            current = this.line;
        }
        if (current == null || !current.isOpen()) {
            return -1;
        }
        int frameSize = Math.max(1, current.getFormat().getFrameSize());
        return current.available() / frameSize;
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
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                if (!m.isLineSupported(info)) {
                    continue;
                }
                if (mi.getName().equalsIgnoreCase(requested)) {
                    return mi;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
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
