package com.studio.harmonic.realloops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.studio.harmonic.realloops.RealLoopAudioDecoder.LoadedSectionAudio;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

public class RealLoopAudioDecoderTest {

    @TempDir
    Path tempDir;

    @Test
    void decodes16BitAnd24BitStereo48kWavAndRejectsBadSampleRateOrParityMismatch() throws Exception {
        Path wav16 = tempDir.resolve("g16.wav");
        Path wav24 = tempDir.resolve("o24.wav");
        Path wav24Short = tempDir.resolve("o24_short.wav");
        Path wav441 = tempDir.resolve("bad441.wav");

        writePcm16Wav(wav16, 48_000, 2, 1024, 0.5f);
        writePcm24Wav(wav24, 48_000, 2, 1024, -0.25f);
        writePcm24Wav(wav24Short, 48_000, 2, 900, 0.25f);
        writePcm16Wav(wav441, 44_100, 2, 1024, 0.5f);

        float[] g = RealLoopAudioDecoder.decodeWavNative(wav16);
        assertEquals(1024 * 2, g.length);
        assertEquals(0.5f, g[0], 0.001f);

        float[] o = RealLoopAudioDecoder.decodeWavNative(wav24);
        assertEquals(1024 * 2, o.length);
        assertEquals(-0.25f, o[0], 0.001f);

        // Rejects 44.1 kHz loudly
        assertThrows(IOException.class, () -> RealLoopAudioDecoder.decodeWavNative(wav441));

        // Exact sample-count parity across stems succeeds
        RealLoopSection okSec = new RealLoopSection("A", "A Section", 4, "groove", 0.5, wav16, wav24, false, List.of());
        LoadedSectionAudio loaded = RealLoopAudioDecoder.loadSectionBuffers(okSec);
        assertEquals(1024, loaded.frameCount());

        // Mismatched stem frame counts fail loudly
        RealLoopSection badSec = new RealLoopSection("A", "A Section", 4, "groove", 0.5, wav16, wav24Short, false, List.of());
        assertThrows(IOException.class, () -> RealLoopAudioDecoder.loadSectionBuffers(badSec));
    }

    @Test
    void loadsRealElevatedPocManifestAndVerifies24BitWavStemParityWhenPresentOnDisk() throws Exception {
        Path pocManifest = Path.of("/Users/farles/git/mrt3-goose/data/eval/elevated_poc/yFio_dOM1d4/loops/track.json");
        if (!Files.isRegularFile(pocManifest)) {
            return; // Graceful skip on CI machines without local POC audio
        }
        RealLoopTrack track = RealLoopManifestCodec.load(pocManifest);
        assertEquals("yFio_dOM1d4", track.id());
        assertEquals("Deep Gliding Groove in B", track.title());
        assertEquals(115.0, track.bpm(), 1e-6);
        assertEquals(2, track.sections().size());
        assertEquals(6, track.sections().get(0).chords().size());
        assertEquals(8, track.sections().get(1).chords().size());

        LoadedSectionAudio secA = RealLoopAudioDecoder.loadSectionBuffers(track.sections().get(0));
        assertEquals(801_391, secA.frameCount());
        assertTrue(secA.guitarPcm() != null && secA.otherPcm() != null);
    }

    public static void writePcm16Wav(Path file, int sr, int ch, int frames, float value) throws IOException {
        int dataBytes = frames * ch * 2;
        ByteBuffer hdr = wavHeader(sr, ch, 16, dataBytes);
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataBytes);
        out.writeBytes(hdr.array());
        ByteBuffer pcm = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        short s = (short) Math.round(value * 32767.0f);
        for (int i = 0; i < frames * ch; i++) {
            pcm.putShort(s);
        }
        out.writeBytes(pcm.array());
        Files.write(file, out.toByteArray());
    }

    static void writePcm24Wav(Path file, int sr, int ch, int frames, float value) throws IOException {
        int dataBytes = frames * ch * 3;
        ByteBuffer hdr = wavHeader(sr, ch, 24, dataBytes);
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataBytes);
        out.writeBytes(hdr.array());
        int sample = (int) Math.round(value * 8388607.0f);
        byte b0 = (byte) (sample & 0xFF);
        byte b1 = (byte) ((sample >> 8) & 0xFF);
        byte b2 = (byte) ((sample >> 16) & 0xFF);
        for (int i = 0; i < frames * ch; i++) {
            out.write(b0);
            out.write(b1);
            out.write(b2);
        }
        Files.write(file, out.toByteArray());
    }

    private static ByteBuffer wavHeader(int sr, int ch, int bits, int dataBytes) {
        int blockAlign = ch * (bits / 8);
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes());
        hdr.putInt(36 + dataBytes);
        hdr.put("WAVE".getBytes());
        hdr.put("fmt ".getBytes());
        hdr.putInt(16);
        hdr.putShort((short) 1);
        hdr.putShort((short) ch);
        hdr.putInt(sr);
        hdr.putInt(sr * blockAlign);
        hdr.putShort((short) blockAlign);
        hdr.putShort((short) bits);
        hdr.put("data".getBytes());
        hdr.putInt(dataBytes);
        return hdr;
    }
}
