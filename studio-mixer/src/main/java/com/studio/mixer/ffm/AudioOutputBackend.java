package com.studio.mixer.ffm;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import com.studio.mixer.MixEngine;

/**
 * Hardware output driver abstraction for {@link OutputSessionController} and
 * {@link MonitorOutputSessionController}.
 */
public interface AudioOutputBackend extends AutoCloseable {

    @FunctionalInterface
    interface InterleavedAudioPuller {
        void fillInterleaved(float[] interleavedOut, int frameCount);
    }

    List<AudioOutputDevice> availableOutputDevices();

    void startOutput(String deviceId, MixEngine engine, Consumer<String> onUnexpectedDisconnect) throws IOException;

    default void startPullOutput(
            String deviceId,
            InterleavedAudioPuller puller,
            Consumer<String> onUnexpectedDisconnect
    ) throws IOException {
        throw new UnsupportedOperationException("Custom pull output not implemented by this backend");
    }

    void stopOutput();

    boolean isRunningHardwareOutput();

    String activeDeviceId();

    @Override
    default void close() {
        stopOutput();
    }
}
