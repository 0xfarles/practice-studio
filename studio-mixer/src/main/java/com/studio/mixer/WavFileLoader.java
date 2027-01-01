package com.studio.mixer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.studio.mixer.WavLoadException.Reason;

/**
 * Strict 48,000 Hz 2-channel uncompressed PCM WAV decoder operating outside the audio loop.
 *
 * <p>Supports 16-bit, 24-bit, and 32-bit signed integer PCM as well as 32-bit IEEE float PCM
 * (including {@code WAVE_FORMAT_EXTENSIBLE} {@code 0xFFFE}). Rejects non-48 kHz, non-stereo,
 * compressed, missing, or truncated files loudly without resampling or upmixing.
 */
public final class WavFileLoader {

    private static final byte[] EXTENSIBLE_GUID_TAIL = new byte[]{
            0x00, 0x00, 0x10, 0x00, (byte) 0x80, 0x00, 0x00, (byte) 0xAA, 0x00, 0x38, (byte) 0x9B, 0x71
    };

    private WavFileLoader() {
    }

    public static StereoPcmBuffer load(Path path) throws WavLoadException {
        if (path == null || !Files.isRegularFile(path)) {
            String name = path == null ? "<null>" : path.getFileName().toString();
            throw new WavLoadException(Reason.FILE_NOT_FOUND, "File not found: " + name);
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (IOException e) {
            throw new WavLoadException(
                    Reason.UNREADABLE_FILE,
                    "Cannot read " + path.getFileName() + ": " + e.getMessage(),
                    e);
        }
        return load(bytes, path.getFileName().toString());
    }

    public static StereoPcmBuffer load(byte[] data, String label) throws WavLoadException {
        if (data == null || data.length < 12) {
            throw new WavLoadException(Reason.NOT_RIFF_WAVE, "Invalid WAV header in " + label + " (expected RIFF/WAVE)");
        }
        if (!matchesFourCC(data, 0, "RIFF") || !matchesFourCC(data, 8, "WAVE")) {
            throw new WavLoadException(Reason.NOT_RIFF_WAVE, "Invalid WAV header in " + label + " (expected RIFF/WAVE)");
        }

        int resolvedFormatTag = -1;
        int channels = 0;
        int sampleRate = 0;
        int bitsPerSample = 0;

        int dataStart = -1;
        int dataSize = 0;

        int cursor = 12;
        while (cursor + 8 <= data.length) {
            String chunkId = readFourCC(data, cursor);
            long chunkSizeLong = Integer.toUnsignedLong(readIntLE(data, cursor + 4));
            int payloadStart = cursor + 8;
            long payloadEndLong = payloadStart + chunkSizeLong;

            if ("fmt ".equals(chunkId)) {
                if (chunkSizeLong < 16L || payloadEndLong > data.length) {
                    throw new WavLoadException(Reason.CORRUPT_DATA_CHUNK, "Truncated fmt chunk in " + label);
                }
                int rawTag = readU16LE(data, payloadStart);
                channels = readU16LE(data, payloadStart + 2);
                sampleRate = readIntLE(data, payloadStart + 4);
                bitsPerSample = readU16LE(data, payloadStart + 14);

                if (rawTag == 0xFFFE) {
                    if (chunkSizeLong < 40L) {
                        throw new WavLoadException(
                                Reason.UNSUPPORTED_ENCODING,
                                "Unsupported WAV extensible fmt chunk in " + label);
                    }
                    int subTag = readU16LE(data, payloadStart + 24);
                    boolean guidOk = true;
                    for (int i = 0; i < EXTENSIBLE_GUID_TAIL.length; i++) {
                        if (data[payloadStart + 26 + i] != EXTENSIBLE_GUID_TAIL[i]) {
                            guidOk = false;
                            break;
                        }
                    }
                    resolvedFormatTag = guidOk ? subTag : rawTag;
                } else {
                    resolvedFormatTag = rawTag;
                }
            } else if ("data".equals(chunkId)) {
                if (resolvedFormatTag < 0) {
                    throw new WavLoadException(Reason.MISSING_FORMAT_CHUNK, "Missing WAV fmt chunk before data in " + label);
                }
                if (payloadEndLong > data.length || chunkSizeLong > Integer.MAX_VALUE) {
                    throw new WavLoadException(
                            Reason.CORRUPT_DATA_CHUNK,
                            "Truncated data chunk (" + (data.length - payloadStart) + " of " + chunkSizeLong + " bytes)");
                }
                dataStart = payloadStart;
                dataSize = (int) chunkSizeLong;
                break;
            } else {
                if (payloadEndLong > data.length) {
                    throw new WavLoadException(
                            Reason.CORRUPT_DATA_CHUNK,
                            "Chunk '" + chunkId + "' extends past end of file in " + label);
                }
            }

            long padded = chunkSizeLong + (chunkSizeLong & 1L);
            long nextCursor = payloadStart + padded;
            if (nextCursor > data.length) {
                break;
            }
            cursor = (int) nextCursor;
        }

        if (resolvedFormatTag < 0) {
            throw new WavLoadException(Reason.MISSING_FORMAT_CHUNK, "Missing WAV fmt chunk in " + label);
        }
        if (sampleRate != AudioConstants.SAMPLE_RATE) {
            throw new WavLoadException(
                    Reason.UNSUPPORTED_SAMPLE_RATE,
                    "Unsupported sample rate " + sampleRate + " Hz (requires 48000 Hz stereo PCM)");
        }
        if (channels != AudioConstants.CHANNELS) {
            throw new WavLoadException(
                    Reason.UNSUPPORTED_CHANNEL_COUNT,
                    "Unsupported channel count (" + channels + " ch; requires 2-channel stereo)");
        }

        boolean intPcm = (resolvedFormatTag == 1)
                && (bitsPerSample == 16 || bitsPerSample == 24 || bitsPerSample == 32);
        boolean floatPcm = (resolvedFormatTag == 3) && (bitsPerSample == 32);
        if (!intPcm && !floatPcm) {
            throw new WavLoadException(
                    Reason.UNSUPPORTED_ENCODING,
                    "Unsupported WAV encoding (tag " + resolvedFormatTag + ", " + bitsPerSample + "-bit; requires uncompressed PCM)");
        }
        if (dataStart < 0) {
            throw new WavLoadException(Reason.MISSING_DATA_CHUNK, "Missing WAV audio data chunk in " + label);
        }

        int bytesPerSample = bitsPerSample / 8;
        int bytesPerFrame = bytesPerSample * AudioConstants.CHANNELS;
        if (dataSize % bytesPerFrame != 0) {
            throw new WavLoadException(
                    Reason.CORRUPT_DATA_CHUNK,
                    "Data byte count (" + dataSize + ") is not frame-aligned");
        }

        int frameCount = dataSize / bytesPerFrame;
        if (frameCount <= 0) {
            throw new WavLoadException(Reason.EMPTY_AUDIO, "WAV file " + label + " contains zero audio frames");
        }

        float[] left = new float[frameCount];
        float[] right = new float[frameCount];

        if (resolvedFormatTag == 1 && bitsPerSample == 16) {
            final float inv = 1.0f / 32768.0f;
            for (int f = 0; f < frameCount; f++) {
                int off = dataStart + f * 4;
                short sL = (short) ((data[off] & 0xFF) | (data[off + 1] << 8));
                short sR = (short) ((data[off + 2] & 0xFF) | (data[off + 3] << 8));
                left[f] = sL * inv;
                right[f] = sR * inv;
            }
        } else if (resolvedFormatTag == 1 && bitsPerSample == 24) {
            final float inv = 1.0f / 8388608.0f;
            for (int f = 0; f < frameCount; f++) {
                int off = dataStart + f * 6;
                int sL = (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8) | (data[off + 2] << 16);
                int sR = (data[off + 3] & 0xFF) | ((data[off + 4] & 0xFF) << 8) | (data[off + 5] << 16);
                left[f] = sL * inv;
                right[f] = sR * inv;
            }
        } else if (resolvedFormatTag == 1 && bitsPerSample == 32) {
            final double inv = 1.0 / 2147483648.0;
            for (int f = 0; f < frameCount; f++) {
                int off = dataStart + f * 8;
                int sL = readIntLE(data, off);
                int sR = readIntLE(data, off + 4);
                left[f] = (float) (sL * inv);
                right[f] = (float) (sR * inv);
            }
        } else {
            for (int f = 0; f < frameCount; f++) {
                int off = dataStart + f * 8;
                float fL = Float.intBitsToFloat(readIntLE(data, off));
                float fR = Float.intBitsToFloat(readIntLE(data, off + 4));
                left[f] = Float.isFinite(fL) ? fL : 0.0f;
                right[f] = Float.isFinite(fR) ? fR : 0.0f;
            }
        }

        return StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, label);
    }

    /** Encodes planar float channels into a standard 16-bit PCM WAV byte array (for tests &amp; synthetic fixtures). */
    public static byte[] encode16BitWavBytes(float[][] channels, int sampleRate) {
        int numChannels = channels.length;
        int frameCount = numChannels > 0 ? channels[0].length : 0;
        int blockAlign = numChannels * 2;
        int byteRate = sampleRate * blockAlign;
        int dataSize = frameCount * blockAlign;

        ByteBuffer buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(36 + dataSize);
        buf.put("WAVE".getBytes(StandardCharsets.US_ASCII));

        buf.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(16);
        buf.putShort((short) 1);
        buf.putShort((short) numChannels);
        buf.putInt(sampleRate);
        buf.putInt(byteRate);
        buf.putShort((short) blockAlign);
        buf.putShort((short) 16);

        buf.put("data".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(dataSize);

        for (int f = 0; f < frameCount; f++) {
            for (int ch = 0; ch < numChannels; ch++) {
                float clamped = Math.clamp(channels[ch][f], -1.0f, 0.9999695f);
                short s = (short) Math.round(clamped * 32768.0f);
                buf.putShort(s);
            }
        }
        return buf.array();
    }

    private static boolean matchesFourCC(byte[] data, int offset, String expected) {
        return data[offset] == expected.charAt(0)
                && data[offset + 1] == expected.charAt(1)
                && data[offset + 2] == expected.charAt(2)
                && data[offset + 3] == expected.charAt(3);
    }

    private static String readFourCC(byte[] data, int offset) {
        return new String(data, offset, 4, StandardCharsets.US_ASCII);
    }

    private static int readU16LE(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int readIntLE(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }
}
