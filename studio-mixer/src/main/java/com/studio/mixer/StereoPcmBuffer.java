package com.studio.mixer;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Immutable 48,000 Hz 2-channel planar float32 PCM buffer decoded strictly outside the audio callback.
 */
public final class StereoPcmBuffer {

    private static final AtomicLong SOURCE_ID_SEQ = new AtomicLong(1L);

    private final long sourceId;
    private final String label;
    private final int sampleRate;
    private final int frameCount;
    private final float[] left;
    private final float[] right;

    public StereoPcmBuffer(float[] left, float[] right, int sampleRate, String label) {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        if (left.length != right.length) {
            throw new IllegalArgumentException("Left/Right frame count mismatch: " + left.length + " vs " + right.length);
        }
        if (left.length == 0) {
            throw new IllegalArgumentException("StereoPcmBuffer cannot be empty");
        }
        if (sampleRate != AudioConstants.SAMPLE_RATE) {
            throw new IllegalArgumentException("Expected 48000 Hz sample rate, got " + sampleRate);
        }
        this.sourceId = SOURCE_ID_SEQ.getAndIncrement();
        this.label = Objects.requireNonNull(label, "label");
        this.sampleRate = sampleRate;
        this.frameCount = left.length;
        this.left = left.clone();
        this.right = right.clone();
    }

    public StereoPcmBuffer(float[] left, float[] right, String label) {
        this(left, right, AudioConstants.SAMPLE_RATE, label);
    }

    /** Package-private zero-copy constructor for freshly decoded buffers owned solely by WavFileLoader/SimulatedAudioSources. */
    static StereoPcmBuffer wrapOwned(float[] ownedLeft, float[] ownedRight, int sampleRate, String label) {
        return new StereoPcmBuffer(ownedLeft, ownedRight, sampleRate, label, true);
    }

    private StereoPcmBuffer(float[] ownedLeft, float[] ownedRight, int sampleRate, String label, boolean owned) {
        if (ownedLeft.length != ownedRight.length || ownedLeft.length == 0) {
            throw new IllegalArgumentException("Invalid stereo buffer dimensions");
        }
        if (sampleRate != AudioConstants.SAMPLE_RATE) {
            throw new IllegalArgumentException("Expected 48000 Hz sample rate, got " + sampleRate);
        }
        this.sourceId = SOURCE_ID_SEQ.getAndIncrement();
        this.label = Objects.requireNonNull(label, "label");
        this.sampleRate = sampleRate;
        this.frameCount = ownedLeft.length;
        this.left = owned ? ownedLeft : ownedLeft.clone();
        this.right = owned ? ownedRight : ownedRight.clone();
    }

    public long sourceId() {
        return sourceId;
    }

    public String label() {
        return label;
    }

    public int sampleRate() {
        return sampleRate;
    }

    public int frameCount() {
        return frameCount;
    }

    public double durationSeconds() {
        return frameCount / (double) sampleRate;
    }

    public float leftSample(int frame) {
        return left[frame];
    }

    public float rightSample(int frame) {
        return right[frame];
    }

    float[] rawLeft() {
        return left;
    }

    float[] rawRight() {
        return right;
    }
}
