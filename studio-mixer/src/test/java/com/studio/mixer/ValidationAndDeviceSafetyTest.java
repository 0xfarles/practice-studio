package com.studio.mixer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.studio.mixer.WavLoadException.Reason;
import com.studio.mixer.ffm.AudioOutputBackend;
import com.studio.mixer.ffm.AudioOutputDevice;
import com.studio.mixer.ffm.CoreAudioFfmProbe;
import com.studio.mixer.ffm.OutputSessionController;
import com.studio.mixer.ffm.PortAudioFfmBackend;

class ValidationAndDeviceSafetyTest {

    private static final class MockBackend implements AudioOutputBackend {
        final List<AudioOutputDevice> devices;
        final List<String> startHistory = new ArrayList<>();
        boolean running = false;
        String activeId = null;
        Consumer<String> disconnectCallback = null;

        MockBackend(List<AudioOutputDevice> initialDevices) {
            this.devices = new ArrayList<>(initialDevices);
        }

        @Override
        public List<AudioOutputDevice> availableOutputDevices() {
            return List.copyOf(devices);
        }

        @Override
        public void startOutput(String deviceId, MixEngine engine, Consumer<String> onUnexpectedDisconnect) throws IOException {
            startHistory.add(deviceId);
            AudioOutputDevice dev = null;
            for (AudioOutputDevice d : devices) {
                if (d.id().equals(deviceId)) {
                    dev = d;
                    break;
                }
            }
            if (dev == null) {
                throw new IOException("Selected output device (" + deviceId
                        + ") is missing or disconnected. Output disarmed; no fallback speaker substituted.");
            }
            if (!dev.alive()) {
                throw new IOException("Output device '" + dev.name() + "' is offline. Output disarmed.");
            }
            if (dev.outputChannelCount() < 2) {
                throw new IOException("Output device '" + dev.name() + "' requires stereo.");
            }
            if (Math.abs(dev.nominalSampleRateHz() - 48_000.0) > 0.5) {
                throw new IOException("'" + dev.name() + "' is at " + Math.round(dev.nominalSampleRateHz())
                        + " Hz (requires 48000 Hz in Audio MIDI Setup).");
            }
            running = true;
            activeId = deviceId;
            disconnectCallback = onUnexpectedDisconnect;
        }

        @Override
        public void stopOutput() {
            running = false;
            activeId = null;
            disconnectCallback = null;
        }

        @Override
        public boolean isRunningHardwareOutput() {
            return running;
        }

        @Override
        public String activeDeviceId() {
            return activeId;
        }

        void simulateUnplug() {
            if (activeId != null) {
                devices.removeIf(d -> d.id().equals(activeId));
            }
            Consumer<String> cb = disconnectCallback;
            if (cb != null) {
                cb.accept("Output device 'BlackHole 2ch' disconnected. Output disarmed; no fallback speaker substituted.");
            }
        }
    }

    @Test
    void valid48kStereoWavRoundTripAndStrictRejectionOfInvalidFiles() throws Exception {
        float[] validL = {0.0f, 0.25f, -0.5f, 0.75f};
        float[] validR = {-0.25f, 0.5f, -0.75f, 0.125f};
        byte[] validBytes = WavFileLoader.encode16BitWavBytes(new float[][]{validL, validR}, 48_000);
        StereoPcmBuffer decoded = WavFileLoader.load(validBytes, "valid.wav");
        assertEquals(4, decoded.frameCount());
        assertEquals(48_000, decoded.sampleRate());
        assertEquals(0.25f, decoded.leftSample(1), 1.0f / 32768.0f);
        assertEquals(-0.75f, decoded.rightSample(2), 1.0f / 32768.0f);

        Path missing = Path.of("/tmp/studio_mixer_nonexistent_" + UUID.randomUUID() + ".wav");
        WavLoadException eMissing = assertThrows(WavLoadException.class, () -> WavFileLoader.load(missing));
        assertEquals(Reason.FILE_NOT_FOUND, eMissing.reason());

        byte[] badRate = WavFileLoader.encode16BitWavBytes(new float[][]{validL, validR}, 44_100);
        WavLoadException eRate = assertThrows(WavLoadException.class, () -> WavFileLoader.load(badRate, "44k.wav"));
        assertEquals(Reason.UNSUPPORTED_SAMPLE_RATE, eRate.reason());

        byte[] mono = WavFileLoader.encode16BitWavBytes(new float[][]{validL}, 48_000);
        WavLoadException eMono = assertThrows(WavLoadException.class, () -> WavFileLoader.load(mono, "mono.wav"));
        assertEquals(Reason.UNSUPPORTED_CHANNEL_COUNT, eMono.reason());

        byte[] junk = "NOT_A_RIFF_WAV".getBytes(StandardCharsets.US_ASCII);
        WavLoadException eJunk = assertThrows(WavLoadException.class, () -> WavFileLoader.load(junk, "junk.wav"));
        assertEquals(Reason.NOT_RIFF_WAVE, eJunk.reason());

        byte[] truncated = Arrays.copyOf(validBytes, validBytes.length - 4);
        WavLoadException eTrunc = assertThrows(WavLoadException.class, () -> WavFileLoader.load(truncated, "trunc.wav"));
        assertEquals(Reason.CORRUPT_DATA_CHUNK, eTrunc.reason());
    }

    @Test
    void clearingOrFailingStripSourceSilencesOnlyAffectedPathWhileOtherContinues() {
        float[] gtr = new float[1024];
        float[] gde = new float[1024];
        Arrays.fill(gtr, 0.3f);
        Arrays.fill(gde, 0.4f);

        MixEngine engine = new MixEngine();
        engine.setSource(new StereoPcmBuffer(gtr, gtr, "OldGuitar"), StripId.GUITAR);
        engine.setSource(new StereoPcmBuffer(gde, gde, "GoodGuide"), StripId.GUIDE);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        engine.renderOffline(128);
        engine.clearSource(StripId.GUITAR);
        MixEngine.OfflineRenderResult after = engine.renderOffline(256);

        assertFalse(engine.latestTelemetry().guitar().playing());
        assertEquals(384, engine.latestTelemetry().guide().playheadFrame());
        for (float v : after.left()) {
            assertEquals(0.4f, v, 1e-6f);
        }
        for (float v : after.right()) {
            assertEquals(0.4f, v, 1e-6f);
        }
    }

    @Test
    void outputStartsDisarmedNeverAutoSubstitutesSpeakersAndDisarmsOnUnplug() {
        AudioOutputDevice speakers = new AudioOutputDevice(
                "BuiltInSpeakerDevice", "BuiltInSpeakerDevice", "MacBook Pro Speakers", 0, 2, 48_000.0, true);
        AudioOutputDevice blackHole44k = new AudioOutputDevice(
                "BlackHole2ch_UID", "BlackHole2ch_UID", "BlackHole 2ch", 1, 2, 44_100.0, true);

        // Case A: Only MacBook Pro Speakers exist -> must NOT auto-select speakers and must start disarmed
        MockBackend speakersOnly = new MockBackend(List.of(speakers));
        try (OutputSessionController sessionA = new OutputSessionController(new MixEngine(), speakersOnly, false)) {
            assertFalse(sessionA.isArmed());
            assertNull(sessionA.selectedDeviceId());
            assertFalse(sessionA.armOutput());
            assertTrue(sessionA.isErrorStatus());
            assertFalse(speakersOnly.isRunningHardwareOutput());
            assertTrue(speakersOnly.startHistory.isEmpty());
        }

        // Case B: BlackHole 2ch at 44.1 kHz -> refuses to arm without mutating device settings or falling back to speakers
        MockBackend wrongRate = new MockBackend(List.of(speakers, blackHole44k));
        try (OutputSessionController sessionB = new OutputSessionController(new MixEngine(), wrongRate, false)) {
            assertFalse(sessionB.isArmed());
            assertEquals("BlackHole2ch_UID", sessionB.selectedDeviceId());
            assertFalse(sessionB.armOutput());
            assertFalse(sessionB.isArmed());
            assertTrue(sessionB.isErrorStatus());
            assertTrue(sessionB.statusMessage().contains("48000 Hz"));
            assertFalse(wrongRate.isRunningHardwareOutput());
            assertEquals(List.of("BlackHole2ch_UID"), wrongRate.startHistory);
        }

        // Case C: Valid 48 kHz BlackHole 2ch arms explicitly, then unplugs -> disarms cleanly without speaker fallback
        AudioOutputDevice blackHole48k = new AudioOutputDevice(
                "BlackHole2ch_UID", "BlackHole2ch_UID", "BlackHole 2ch", 1, 2, 48_000.0, true);
        MockBackend live = new MockBackend(List.of(speakers, blackHole48k));
        try (OutputSessionController sessionC = new OutputSessionController(new MixEngine(), live, false)) {
            assertFalse(sessionC.isArmed());
            assertTrue(sessionC.armOutput());
            assertTrue(sessionC.isArmed());
            assertEquals("BlackHole2ch_UID", live.activeDeviceId());

            live.simulateUnplug();

            assertFalse(sessionC.isArmed());
            assertTrue(sessionC.isErrorStatus());
            assertFalse(live.isRunningHardwareOutput());
            assertNull(live.activeDeviceId());
            assertEquals(List.of("BlackHole2ch_UID"), live.startHistory);
        }
    }

    @Test
    void readOnlyCoreAudioAndPortAudioFfmEnumerationWorksSafelyWithoutOpeningStreams() {
        // Exercises Java 25 FFM symbol binding and read-only enumeration without starting any audio stream
        if (CoreAudioFfmProbe.isAvailable()) {
            List<CoreAudioFfmProbe.CoreAudioDeviceSnapshot> ca = CoreAudioFfmProbe.listOutputDevices();
            assertFalse(ca.isEmpty(), "Expected at least one CoreAudio output device on macOS");
        }
        try (PortAudioFfmBackend pa = new PortAudioFfmBackend()) {
            List<AudioOutputDevice> devs = pa.availableOutputDevices();
            assertFalse(pa.isRunningHardwareOutput(), "Enumeration must never start an output stream");
            if (PortAudioFfmBackend.isNativeAvailable()) {
                assertFalse(devs.isEmpty());
            }
        }
    }

    @Test
    void localWalkFixturesPadAndHalfDecodeAt48kStereoAndMixCleanly() throws Exception {
        Path dir = Path.of("/Users/farles/git/mrt3-goose/data/eval/elevated_poc/jfugue_walk_v1");
        Path half = dir.resolve("half.wav");
        Path pad = dir.resolve("pad.wav");
        assumeTrue(Files.isRegularFile(half) && Files.isRegularFile(pad), "Local jfugue_walk_v1 fixtures absent");

        StereoPcmBuffer halfBuf = WavFileLoader.load(half);
        StereoPcmBuffer padBuf = WavFileLoader.load(pad);

        assertEquals(48_000, halfBuf.sampleRate());
        assertEquals(48_000, padBuf.sampleRate());
        assertEquals(1_536_000, halfBuf.frameCount());
        assertEquals(1_536_000, padBuf.frameCount());

        MixEngine engine = new MixEngine();
        engine.setSource(halfBuf, StripId.GUITAR);
        engine.setSource(padBuf, StripId.GUIDE);
        engine.setStripTrimDb(-3.0, StripId.GUITAR, true);
        engine.setStripTrimDb(-3.0, StripId.GUIDE, true);
        engine.play(StripId.GUITAR);
        engine.play(StripId.GUIDE);

        MixEngine.OfflineRenderResult firstSecond = engine.renderOffline(48_000);
        assertTrue(firstSecond.snapshot().guitar().windowMeter().maxPeak() > 0.01f);
        assertTrue(firstSecond.snapshot().guide().windowMeter().maxPeak() > 0.01f);
        assertTrue(firstSecond.snapshot().masterWindowMeter().combinedRms() > 0.005f);
    }
}
