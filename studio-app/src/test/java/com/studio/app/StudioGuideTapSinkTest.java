package com.studio.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.studio.events.ActiveChord;
import com.studio.events.ChordQualityKind;
import com.studio.events.StudioEventBus;
import com.studio.harmonic.AudiationController;
import com.studio.harmonic.realloops.PcmAudioSink;
import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;
import com.studio.harmonic.realloops.StemMixMode;
import com.studio.harmonic.realloops.WavSectionLooperEngine;

class StudioGuideTapSinkTest {

    private static final class StrictHardwareSimSink implements PcmAudioSink {
        boolean open = false;
        boolean started = false;
        int openCalls = 0;
        int closeCalls = 0;
        long framesSinceOpen = 0L;
        String activeDevice = "";

        @Override
        public void open(String deviceName, int sampleRate, int channels, int bufferFrames) {
            open = true;
            started = false;
            framesSinceOpen = 0L; // Real JavaSound SourceDataLine resets frame counter to 0 on reopen!
            activeDevice = deviceName;
            openCalls++;
        }

        @Override
        public void start() {
            if (!open) {
                throw new IllegalStateException("start() called on closed sink");
            }
            started = true;
        }

        @Override
        public void stop() {
            started = false;
        }

        @Override
        public void flush() {
        }

        @Override
        public int writePcm16(byte[] pcmBytes, int offset, int length) {
            // Real JavaSoundPcmSink returns 0 when closed, which previously caused "Audio output lost"!
            if (!open || !started) {
                return 0;
            }
            framesSinceOpen += (length / 4);
            return length;
        }

        @Override
        public long audibleFramePosition() {
            return open ? framesSinceOpen : 0L;
        }

        @Override
        public String activeDeviceName() {
            return activeDevice;
        }

        @Override
        public List<String> listOutputDevices() {
            return List.of(SYSTEM_DEFAULT_DEVICE, "BlackHole 2ch");
        }

        @Override
        public void close() {
            if (open) {
                closeCalls++;
            }
            open = false;
            started = false;
            framesSinceOpen = 0L;
        }
    }

    @Test
    void tapActivationAndDeactivationReopensDelegateWithoutStallAndPreservesMonotonicPlayhead() throws Exception {
        StrictHardwareSimSink hwSink = new StrictHardwareSimSink();
        AtomicReference<String> armedMixerDev = new AtomicReference<>(null);
        StudioGuideTapSink tapSink = new StudioGuideTapSink(hwSink, null, true);
        tapSink.setArmedMixerDeviceNameSupplier(armedMixerDev::get);

        // 1. Open and start in normal direct mode on BlackHole 2ch
        tapSink.open("BlackHole 2ch", 48_000, 2, 2048);
        tapSink.start();
        assertTrue(hwSink.open && hwSink.started);
        assertEquals(1, hwSink.openCalls);

        byte[] chunk = new byte[512 * 4];
        long prevPos = 0L;
        for (int i = 0; i < 4; i++) {
            assertEquals(chunk.length, tapSink.writePcm16(chunk, 0, chunk.length));
            long pos = tapSink.audibleFramePosition();
            assertTrue(pos > prevPos);
            prevPos = pos;
        }
        assertEquals(2048L, prevPos);

        // 2. Activate mixer tap mid-stream -> closes physical delegate, keeps writing & advancing monotonically
        tapSink.setInterceptToMixer(true);
        assertFalse(hwSink.open, "Physical delegate must close while tapped");
        assertEquals(1, hwSink.closeCalls);
        assertEquals(2048L, tapSink.audibleFramePosition(), "Playhead must not jump backward on tap entry");

        for (int i = 0; i < 4; i++) {
            assertEquals(chunk.length, tapSink.writePcm16(chunk, 0, chunk.length));
            long pos = tapSink.audibleFramePosition();
            assertTrue(pos > prevPos);
            prevPos = pos;
        }
        assertEquals(4096L, prevPos);

        // 3. Deactivate mixer tap while Studio Mixer is disarmed -> must reopen & restart delegate seamlessly!
        tapSink.setInterceptToMixer(false);
        assertTrue(hwSink.open && hwSink.started, "Physical delegate must reopen and restart on tap exit");
        assertEquals(2, hwSink.openCalls);
        assertEquals(4096L, tapSink.audibleFramePosition(), "Playhead must not reset to 0 when delegate reopens");

        for (int i = 0; i < 4; i++) {
            assertEquals(chunk.length, tapSink.writePcm16(chunk, 0, chunk.length));
            long pos = tapSink.audibleFramePosition();
            assertTrue(pos > prevPos);
            prevPos = pos;
        }
        assertEquals(6144L, prevPos);

        // 4. Arm Studio Mixer on BlackHole 2ch -> parks physical delegate to prevent dual-writer bleed!
        armedMixerDev.set("BlackHole 2ch");
        tapSink.notifyMixerOutputStateChanged();
        assertFalse(hwSink.open, "Delegate must park while Studio Mixer owns BlackHole 2ch");
        assertEquals(chunk.length, tapSink.writePcm16(chunk, 0, chunk.length));
        assertEquals(6656L, tapSink.audibleFramePosition());

        // 5. Disarm Studio Mixer -> delegate reopens automatically and continues monotonically from 6656!
        armedMixerDev.set(null);
        tapSink.notifyMixerOutputStateChanged();
        assertTrue(hwSink.open && hwSink.started);
        assertEquals(3, hwSink.openCalls);
        assertEquals(chunk.length, tapSink.writePcm16(chunk, 0, chunk.length));
        assertEquals(7168L, tapSink.audibleFramePosition());

        tapSink.close();
        assertFalse(hwSink.open);
    }

    @Test
    void wavSectionLooperContinuesPlayingAcrossRepeatedLiveTapSwitchesWithoutAudioOutputLost() throws Exception {
        StrictHardwareSimSink hwSink = new StrictHardwareSimSink();
        StudioGuideTapSink tapSink = new StudioGuideTapSink(hwSink, null, true);
        StudioEventBus bus = new StudioEventBus(Runnable::run);

        try (WavSectionLooperEngine looper = new WavSectionLooperEngine(
                tapSink, bus, System::nanoTime, new AudiationController(),
                "BlackHole 2ch", StemMixMode.KEYS_ONLY, 0.0, false)) {

            float[] stereo = new float[4096 * 2];
            for (int i = 0; i < stereo.length; i++) {
                stereo[i] = 0.25f;
            }
            RealLoopSection sec = new RealLoopSection(
                    "A", "Groove", 2, "groove", null, null, Path.of("keys.wav"), false,
                    List.of(new RealLoopChord(
                            0, 0, 8, "Am7",
                            ActiveChord.of(9, "Am7", ChordQualityKind.MIN7, "", null, null, 0, 0, 8.0))));
            RealLoopTrack track = new RealLoopTrack(
                    "t1", "Switchback Test", "Test", "", "A", "Dorian", 120.0, 4,
                    List.of(), StemMixMode.KEYS_ONLY, "", Path.of("."), null, List.of(sec));

            looper.loadPreDecodedTrack(track, List.of(new LoadedSectionAudio(sec, 4096, null, stereo)), true);
            assertTrue(looper.isPlaying());

            // Toggle direct -> tap -> direct -> tap -> direct under live pump thread
            for (int cycle = 0; cycle < 3; cycle++) {
                Thread.sleep(25L);
                tapSink.setInterceptToMixer(true);
                Thread.sleep(25L);
                tapSink.setInterceptToMixer(false);
            }
            // Wait longer than WavSectionLooperEngine's 200 ms stall timeout to prove zero write stall!
            Thread.sleep(260L);
            assertTrue(looper.isPlaying(), "Looper must remain playing without 'Audio output lost' after tap switchback");
            assertTrue(hwSink.open && hwSink.started);
        }
    }
}
