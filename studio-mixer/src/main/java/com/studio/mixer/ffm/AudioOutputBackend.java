package com.studio.mixer.ffm;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import com.studio.mixer.MixEngine;

/**
 * Hardware output driver abstraction for {@link OutputSessionController}.
 *
 * <p>Production uses {@link PortAudioFfmBackend} (Java 25 FFM blocking stream over PortAudio +
 * read-only CoreAudio device probe). Tests and {@code --fake-all} inject deterministic mock backends.
 */
public interface AudioOutputBackend extends AutoCloseable {

    List<AudioOutputDevice> availableOutputDevices();

    void startOutput(String deviceId, MixEngine engine, Consumer<String> onUnexpectedDisconnect) throws IOException;

    void stopOutput();

    boolean isRunningHardwareOutput();

    String activeDeviceId();

    @Override
    default void close() {
        stopOutput();
    }
}
