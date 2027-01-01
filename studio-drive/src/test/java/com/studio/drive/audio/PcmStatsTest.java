package com.studio.drive.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Level, identity and file output for captured audio. */
class PcmStatsTest {

    @TempDir
    Path dir;

    private static float[] sine(int frames, double amplitude) {
        float[] x = new float[frames];
        for (int i = 0; i < frames; i++) {
            x[i] = (float) (amplitude * Math.sin(2.0 * Math.PI * i / 100.0));
        }
        return x;
    }

    @Test
    void levelsAreMeasuredInDecibels() {
        float[] full = sine(1000, 1.0);
        assertEquals(-3.0103, PcmStats.toDb(PcmStats.rms(full)), 1e-3);
        assertEquals(0.0, PcmStats.toDb(PcmStats.peak(full)), 1e-6);
        assertEquals(PcmStats.SILENCE_FLOOR_DB, PcmStats.toDb(PcmStats.rms(new float[1000])));
    }

    @Test
    void aTwelveDecibelDuckMeasuresAsMinusTwelve() {
        float[] base = sine(1000, 0.5);
        float gain = (float) Math.pow(10.0, -12.0 / 20.0);
        float[] ducked = new float[base.length];
        for (int i = 0; i < base.length; i++) {
            ducked[i] = base[i] * gain;
        }
        assertEquals(-12.0, PcmStats.changeDb(base, ducked), 1e-4);
        assertTrue(Double.isNaN(PcmStats.changeDb(new float[10], base)), "no ratio against silence");
    }

    @Test
    void bitExactnessAndResidualDistinguishIdenticalNearlyIdenticalAndDifferent() {
        float[] a = sine(1000, 0.5);
        float[] same = a.clone();
        float[] nudged = a.clone();
        nudged[500] = Math.nextUp(nudged[500]);

        assertTrue(PcmStats.bitExact(a, same));
        assertEquals(PcmStats.SILENCE_FLOOR_DB, PcmStats.residualDb(a, same));
        assertEquals(PcmStats.sha256(a), PcmStats.sha256(same));

        assertFalse(PcmStats.bitExact(a, nudged));
        assertTrue(PcmStats.residualDb(a, nudged) < -120.0);
        assertNotEquals(PcmStats.sha256(a), PcmStats.sha256(nudged));

        assertFalse(PcmStats.bitExact(a, sine(999, 0.5)), "different lengths are never equal");
        assertEquals(64, PcmStats.sha256(a).length());
    }

    @Test
    void floatWavFilesKeepEverySampleAndAreReadableAsAudio() throws Exception {
        float[] left = sine(480, 0.5);
        float[] right = sine(480, 0.25);
        Path file = dir.resolve("audio").resolve("capture.wav");
        WavFloatWriter.write(file, 48_000, left, right);

        AudioFileFormat format = AudioSystem.getAudioFileFormat(file.toFile());
        assertEquals(AudioFormat.Encoding.PCM_FLOAT, format.getFormat().getEncoding());
        assertEquals(2, format.getFormat().getChannels());
        assertEquals(32, format.getFormat().getSampleSizeInBits());
        assertEquals(48_000f, format.getFormat().getSampleRate());
        assertEquals(480, format.getFrameLength());

        byte[] bytes = Files.readAllBytes(file);
        assertEquals(58 + 480 * 8, bytes.length);
        ByteBuffer data = ByteBuffer.wrap(bytes, 58, bytes.length - 58).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 480; i++) {
            assertEquals(Float.floatToRawIntBits(left[i]), Float.floatToRawIntBits(data.getFloat()));
            assertEquals(Float.floatToRawIntBits(right[i]), Float.floatToRawIntBits(data.getFloat()));
        }
    }
}
