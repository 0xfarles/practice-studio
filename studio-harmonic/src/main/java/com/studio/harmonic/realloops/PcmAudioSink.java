package com.studio.harmonic.realloops;

import java.io.IOException;
import java.util.List;

/**
 * Output audio hardware abstraction for {@link WavSectionLooperEngine}.
 *
 * <p>Implemented by {@link JavaSoundPcmSink} (real 48 kHz CoreAudio/JavaSound output with
 * selectable device routing like {@code BlackHole 2ch} or {@code MacBook Pro Speakers}) and
 * {@link FakePcmAudioSink} (deterministic offline sink for tests, {@code --fake-all}, and screenshots).
 */
public interface PcmAudioSink extends AutoCloseable {

    String SYSTEM_DEFAULT_DEVICE = "System Default";

    /** Opens the audio output line at 48 kHz stereo 16-bit signed LE PCM. */
    void open(String deviceName, int sampleRate, int channels, int bufferFrames) throws IOException;

    /** Starts audio consumption on the opened line. */
    void start();

    /** Pauses audio consumption on the opened line. */
    void stop();

    /** Drops any buffered audio waiting in the output line. */
    void flush();

    /** Writes interleaved 16-bit signed LE stereo PCM bytes (blocks to pace real-time playback). */
    int writePcm16(byte[] pcmBytes, int offset, int length);

    /**
     * Hardware-consumed (audible) frame counter since {@link #open}, used to synchronize
     * visual beat/chord indicators cleanly with audio hitting the speakers/BlackHole.
     */
    long audibleFramePosition();

    /**
     * Free capacity currently available in the output line buffer in stereo frames, or {@code -1}
     * if unknown / unsupported by this sink. Used for monitor-bus telemetry and zero-prefill.
     */
    default int availableBufferFrames() {
        return -1;
    }

    /** Returns the resolved active output device name. */
    String activeDeviceName();

    /** Enumerates available output device names (always starting with {@value #SYSTEM_DEFAULT_DEVICE}). */
    List<String> listOutputDevices();

    @Override
    void close();
}
