package com.studio.drive.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Level and identity measurements over mono float PCM. */
public final class PcmStats {

    /** Level reported for digital silence, so results stay valid JSON numbers. */
    public static final double SILENCE_FLOOR_DB = -200.0;

    private PcmStats() {
    }

    public static double rms(float[] samples) {
        if (samples.length == 0) {
            return 0.0;
        }
        double sum = 0.0;
        for (float s : samples) {
            sum += (double) s * (double) s;
        }
        return Math.sqrt(sum / samples.length);
    }

    public static double peak(float[] samples) {
        double peak = 0.0;
        for (float s : samples) {
            peak = Math.max(peak, Math.abs((double) s));
        }
        return peak;
    }

    public static double toDb(double linear) {
        if (!Double.isFinite(linear)) throw new IllegalArgumentException("Non-finite PCM level");
        if (!(linear > 0.0)) {
            return SILENCE_FLOOR_DB;
        }
        return Math.max(SILENCE_FLOOR_DB, 20.0 * Math.log10(linear));
    }

    /** Level change from {@code from} to {@code to} in dB, or NaN when {@code from} is silent. */
    public static double changeDb(float[] from, float[] to) {
        double a = rms(from);
        double b = rms(to);
        if (!(a > 0.0)) {
            return Double.NaN;
        }
        return toDb(b / a);
    }

    /** True when both arrays have the same length and identical sample bits. */
    public static boolean bitExact(float[] a, float[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (Float.floatToRawIntBits(a[i]) != Float.floatToRawIntBits(b[i])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Level of the difference between two arrays relative to {@code reference}, in dB.
     * Returns {@link #SILENCE_FLOOR_DB} when they are identical and NaN when the lengths
     * differ or the reference is silent.
     */
    public static double residualDb(float[] reference, float[] other) {
        if (reference.length != other.length) {
            return Double.NaN;
        }
        double ref = rms(reference);
        if (!(ref > 0.0)) {
            return Double.NaN;
        }
        double sum = 0.0;
        for (int i = 0; i < reference.length; i++) {
            double d = (double) reference[i] - (double) other[i];
            sum += d * d;
        }
        return toDb(Math.sqrt(sum / reference.length) / ref);
    }

    /** SHA-256 over the samples as little-endian IEEE 754 float32, in order. */
    public static String sha256(float[] samples) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            ByteBuffer buffer = ByteBuffer.allocate(4 * 4096).order(ByteOrder.LITTLE_ENDIAN);
            for (float s : samples) {
                if (buffer.remaining() < 4) {
                    buffer.flip();
                    digest.update(buffer);
                    buffer.clear();
                }
                buffer.putFloat(s);
            }
            buffer.flip();
            digest.update(buffer);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Rounds to a fixed number of decimals for stable, readable reports. */
    public static double round(double value, int decimals) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return value;
        }
        double factor = Math.pow(10, decimals);
        return Math.rint(value * factor) / factor;
    }
}
