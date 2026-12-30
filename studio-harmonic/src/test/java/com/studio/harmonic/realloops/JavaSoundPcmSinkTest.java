package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.events.ActiveChord;
import com.studio.events.DeliveryMode;
import com.studio.events.StudioEvent;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

class JavaSoundPcmSinkTest {

    @TempDir
    Path tempDir;

    @Test
    void missingConfiguredDeviceThrowsInsteadOfFallingBackToSystemDefault() {
        String missing = "Nonexistent_Audio_Device_WP2_Test";
        try (JavaSoundPcmSink sink = new JavaSoundPcmSink()) {
            IOException ex = assertThrows(IOException.class,
                    () -> sink.open(missing, RealLoopAudioDecoder.SAMPLE_RATE, RealLoopAudioDecoder.CHANNELS, 2048),
                    "Missing configured output device must fail loudly instead of falling back to System Default");
            assertTrue(ex.getMessage().contains(missing),
                    "Exception should identify the missing device: " + ex.getMessage());
        }
    }

    @Test
    void partialDeviceNameDoesNotSilentlyMatchAnotherOutputDevice() {
        List<String> devices = JavaSoundPcmSink.enumerateOutputDevices();
        String realDevice = devices.stream()
                .filter(d -> !PcmAudioSink.SYSTEM_DEFAULT_DEVICE.equalsIgnoreCase(d) && d.length() >= 6)
                .findFirst()
                .orElse(null);
        if (realDevice == null) {
            return; // no named hardware output devices enumerated in this environment
        }
        String partial = realDevice.substring(1, realDevice.length() - 1);
        try (JavaSoundPcmSink sink = new JavaSoundPcmSink()) {
            assertThrows(IOException.class,
                    () -> sink.open(partial, RealLoopAudioDecoder.SAMPLE_RATE, RealLoopAudioDecoder.CHANNELS, 2048),
                    "Partial name '" + partial + "' must not silently match '" + realDevice + "'");
        }
    }

    @Test
    void engineEntersErrorStateAndDoesNotPlayWhenConfiguredDeviceIsMissing() throws Exception {
        String missing = "Unplugged_Interface_WP2_Test";
        int secFrames = 4096;
        Path dummy = tempDir.resolve("dummy.wav");
        ActiveChord chord = RealLoopChordParser.parseChord("Emaj7", 3, 0, 0, 4);
        RealLoopSection sec = new RealLoopSection("A", "A Section", 1, "groove", 0.5, dummy, dummy, false,
                List.of(new RealLoopChord(0, 0, 4, "Emaj7", chord)));
        RealLoopTrack track = new RealLoopTrack("wp2_track", "WP2 Track", "Test", "", "E", "Ionian", 120.0, 4,
                List.of("groove"), StemMixMode.GUITAR_PLUS_KEYS, "", tempDir, dummy, List.of(sec));
        float[] pcm = new float[secFrames * 2];
        Arrays.fill(pcm, 0.2f);
        LoadedSectionAudio audio = new LoadedSectionAudio(sec, secFrames, pcm, pcm);

        List<StudioEvent.TransportStateEvent> transportEvents = new ArrayList<>();
        AtomicLong clock = new AtomicLong(1_000_000L);

        try (StudioEventBus bus = new StudioEventBus(Runnable::run);
             JavaSoundPcmSink sink = new JavaSoundPcmSink();
             WavSectionLooperEngine engine = new WavSectionLooperEngine(
                     sink, bus, clock::get, new AudiationController(),
                     missing, StemMixMode.GUITAR_PLUS_KEYS, 0.0, true, false)) {
            engine.setEventsSuppressed(false);
            bus.subscribe(StudioEvent.TransportStateEvent.class, DeliveryMode.SYNC, transportEvents::add);
            engine.loadPreDecodedTrack(track, List.of(audio), false);
            transportEvents.clear();

            engine.play();

            assertFalse(engine.isPlaying(), "Engine must NOT play when configured output device is missing");
            assertFalse(transportEvents.isEmpty(), "Engine must publish error transport state");
            StudioEvent.TransportStateEvent ev = transportEvents.get(transportEvents.size() - 1);
            assertFalse(ev.playing());
            assertTrue(ev.statusMessage().toLowerCase().contains("audio output error"),
                    "Transport status should surface audio output error: " + ev.statusMessage());
        }
    }

    @Test
    void sampleRateMismatchAgainst48kEmitsWarningWhile48kDoesNot() throws Exception {
        // Test opening System Default with injected hardware sample-rate probes (44.1 kHz vs 48 kHz)
        try (JavaSoundPcmSink mismatchSink = new JavaSoundPcmSink((dev, isDef) -> OptionalDouble.of(44100.0))) {
            try {
                mismatchSink.open(PcmAudioSink.SYSTEM_DEFAULT_DEVICE,
                        RealLoopAudioDecoder.SAMPLE_RATE, RealLoopAudioDecoder.CHANNELS, 2048);
            } catch (IOException noHardware) {
                return; // skip hardware-open assertion only on headless machines without any audio output
            }
            assertEquals(44100.0, mismatchSink.detectedDeviceSampleRateHz().orElse(-1.0), 1e-6);
            assertTrue(mismatchSink.lastSampleRateWarning().contains("44100"),
                    "Expected sample-rate mismatch warning for 44100 Hz: " + mismatchSink.lastSampleRateWarning());
            assertTrue(mismatchSink.lastSampleRateWarning().contains("48000"),
                    "Warning should reference expected 48000 Hz: " + mismatchSink.lastSampleRateWarning());
        }

        try (JavaSoundPcmSink okSink = new JavaSoundPcmSink((dev, isDef) -> OptionalDouble.of(48000.0))) {
            okSink.open(PcmAudioSink.SYSTEM_DEFAULT_DEVICE,
                    RealLoopAudioDecoder.SAMPLE_RATE, RealLoopAudioDecoder.CHANNELS, 2048);
            assertEquals(48000.0, okSink.detectedDeviceSampleRateHz().orElse(-1.0), 1e-6);
            assertEquals("", okSink.lastSampleRateWarning(),
                    "No sample-rate warning should be recorded when hardware rate matches 48000 Hz");
        }
    }

    @Test
    void parsesMacOsSystemProfilerAudioSampleRates() {
        String sampleJson = """
                {
                  "SPAudioDataType": [
                    {
                      "_items": [
                        {
                          "_name": "BlackHole 2ch",
                          "coreaudio_device_output": 2,
                          "coreaudio_device_srate": 48000
                        },
                        {
                          "_name": "USB Interface",
                          "coreaudio_device_output": 2,
                          "coreaudio_device_srate": 44100
                        },
                        {
                          "_name": "Multi-Output Device",
                          "coreaudio_default_audio_output_device": "spaudio_yes",
                          "coreaudio_device_output": 2,
                          "coreaudio_device_srate": 96000
                        }
                      ]
                    }
                  ]
                }
                """;
        assertEquals(48000.0, JavaSoundPcmSink.parseMacOsAudioSampleRateJson(sampleJson, "BlackHole 2ch", false).orElse(-1), 1e-6);
        assertEquals(44100.0, JavaSoundPcmSink.parseMacOsAudioSampleRateJson(sampleJson, "USB Interface", false).orElse(-1), 1e-6);
        assertEquals(96000.0, JavaSoundPcmSink.parseMacOsAudioSampleRateJson(sampleJson, "System Default", true).orElse(-1), 1e-6);
        assertTrue(JavaSoundPcmSink.parseMacOsAudioSampleRateJson(sampleJson, "Unknown Device", false).isEmpty());
    }
}
