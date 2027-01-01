package com.studio.drive.audio;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes 32-bit float WAV files (format tag 3), preserving every sample exactly.
 *
 * <p>Used for failure evidence and for handing rendered audio to tools that read WAV.
 */
public final class WavFloatWriter {

    private WavFloatWriter() {
    }

    /** Writes one channel per array. All arrays must have the same length. */
    public static void write(Path file, int sampleRate, float[]... channels) throws IOException {
        if (channels.length == 0) {
            throw new IllegalArgumentException("At least one channel is required");
        }
        int frames = channels[0].length;
        for (float[] ch : channels) {
            if (ch.length != frames) {
                throw new IllegalArgumentException("Channel lengths differ");
            }
        }
        int channelCount = channels.length;
        int blockAlign = channelCount * 4;
        long dataBytes = (long) frames * blockAlign;
        if (dataBytes > Integer.MAX_VALUE - 64L) {
            throw new IllegalArgumentException("Capture too large for a WAV file");
        }

        ByteBuffer header = ByteBuffer.allocate(58).order(ByteOrder.LITTLE_ENDIAN);
        header.put(ascii("RIFF")).putInt((int) (50 + dataBytes)).put(ascii("WAVE"));
        header.put(ascii("fmt ")).putInt(18)
                .putShort((short) 3)                 // IEEE float
                .putShort((short) channelCount)
                .putInt(sampleRate)
                .putInt(sampleRate * blockAlign)
                .putShort((short) blockAlign)
                .putShort((short) 32)
                .putShort((short) 0);                // no extension
        header.put(ascii("fact")).putInt(4).putInt(frames);
        header.put(ascii("data")).putInt((int) dataBytes);

        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        try (OutputStream out = Files.newOutputStream(file)) {
            out.write(header.array());
            ByteBuffer block = ByteBuffer.allocate(blockAlign * 4096).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < frames; i++) {
                if (block.remaining() < blockAlign) {
                    out.write(block.array(), 0, block.position());
                    block.clear();
                }
                for (float[] ch : channels) {
                    block.putFloat(ch[i]);
                }
            }
            out.write(block.array(), 0, block.position());
        }
    }

    private static byte[] ascii(String s) {
        return s.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }
}
