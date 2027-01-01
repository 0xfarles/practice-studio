package com.studio.mixer;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free, zero-allocation Single-Producer Single-Consumer (SPSC) 48 kHz stereo float ring buffer.
 *
 * <p>Allows Practice Studio's live Groove Lab or Real Loops pump (or Milestone 2's FM9 capture thread)
 * to feed 48 kHz stereo PCM directly in memory to {@link MixEngine} without locks or heap allocations.
 * When the upstream producer stops pushing samples, the ring cleanly drains to silence while the other
 * mixer strip continues flowing uninterrupted.
 */
public final class LivePcmStreamRing {

    private static final VarHandle VH_WRITE_POS;
    private static final VarHandle VH_READ_POS;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            VH_WRITE_POS = lookup.findVarHandle(LivePcmStreamRing.class, "writePos", long.class);
            VH_READ_POS = lookup.findVarHandle(LivePcmStreamRing.class, "readPos", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final int capacityFrames;
    private final int mask;
    private final float[] left;
    private final float[] right;

    @SuppressWarnings("unused")
    private volatile long writePos = 0L;
    @SuppressWarnings("unused")
    private volatile long readPos = 0L;

    private final AtomicLong droppedFrames = new AtomicLong(0L);
    private final AtomicLong underrunFrames = new AtomicLong(0L);

    public LivePcmStreamRing(int powerOfTwoCapacityFrames) {
        if (powerOfTwoCapacityFrames <= 0
                || (powerOfTwoCapacityFrames & (powerOfTwoCapacityFrames - 1)) != 0) {
            throw new IllegalArgumentException("Capacity must be a power of two: " + powerOfTwoCapacityFrames);
        }
        this.capacityFrames = powerOfTwoCapacityFrames;
        this.mask = powerOfTwoCapacityFrames - 1;
        this.left = new float[powerOfTwoCapacityFrames];
        this.right = new float[powerOfTwoCapacityFrames];
    }

    public LivePcmStreamRing() {
        this(16_384); // ~341 ms @ 48 kHz
    }

    public int capacityFrames() {
        return capacityFrames;
    }

    public int availableToRead() {
        long w = (long) VH_WRITE_POS.getAcquire(this);
        long r = (long) VH_READ_POS.getAcquire(this);
        return (int) Math.max(0L, w - r);
    }

    public int availableToWrite() {
        return capacityFrames - availableToRead();
    }

    public long droppedFrames() {
        return droppedFrames.get();
    }

    public long underrunFrames() {
        return underrunFrames.get();
    }

    /** Producer side: writes interleaved stereo float samples without blocking or allocating. */
    public int writeInterleaved(float[] interleavedStereo, int frameOffset, int frameCount) {
        long w = (long) VH_WRITE_POS.getOpaque(this);
        long r = (long) VH_READ_POS.getAcquire(this);
        int free = (int) (capacityFrames - (w - r));
        int toWrite = Math.min(Math.max(0, frameCount), Math.max(0, free));

        for (int i = 0; i < toWrite; i++) {
            int slot = (int) ((w + i) & mask);
            int srcIdx = (frameOffset + i) * 2;
            left[slot] = interleavedStereo[srcIdx];
            right[slot] = interleavedStereo[srcIdx + 1];
        }
        VH_WRITE_POS.setRelease(this, w + toWrite);
        if (toWrite < frameCount) {
            droppedFrames.addAndGet(frameCount - toWrite);
        }
        return toWrite;
    }

    /** Producer side: writes 16-bit signed LE stereo PCM bytes directly into float ring slots. */
    public int writePcm16LE(byte[] pcmBytes, int byteOffset, int byteLength) {
        int requestedFrames = byteLength / 4;
        if (requestedFrames <= 0) {
            return 0;
        }
        long w = (long) VH_WRITE_POS.getOpaque(this);
        long r = (long) VH_READ_POS.getAcquire(this);
        int free = (int) (capacityFrames - (w - r));
        int toWrite = Math.min(requestedFrames, Math.max(0, free));

        final float inv = 1.0f / 32768.0f;
        for (int i = 0; i < toWrite; i++) {
            int slot = (int) ((w + i) & mask);
            int off = byteOffset + i * 4;
            short sL = (short) ((pcmBytes[off] & 0xFF) | (pcmBytes[off + 1] << 8));
            short sR = (short) ((pcmBytes[off + 2] & 0xFF) | (pcmBytes[off + 3] << 8));
            left[slot] = sL * inv;
            right[slot] = sR * inv;
        }
        VH_WRITE_POS.setRelease(this, w + toWrite);
        if (toWrite < requestedFrames) {
            droppedFrames.addAndGet(requestedFrames - toWrite);
        }
        return toWrite;
    }

    /**
     * Consumer side (RT audio thread): reads one stereo frame into {@code outLR[0]} and {@code outLR[1]},
     * returning {@code true} if a sample was available or {@code false} (with 0.0f silence) if empty.
     */
    public boolean pollFrame(float[] outLR) {
        long r = (long) VH_READ_POS.getOpaque(this);
        long w = (long) VH_WRITE_POS.getAcquire(this);
        if (r >= w) {
            outLR[0] = 0.0f;
            outLR[1] = 0.0f;
            underrunFrames.incrementAndGet();
            return false;
        }
        int slot = (int) (r & mask);
        outLR[0] = left[slot];
        outLR[1] = right[slot];
        VH_READ_POS.setRelease(this, r + 1L);
        return true;
    }

    /** Clears buffered frames (safe to call from consumer or when stream is stopped). */
    public void clear() {
        long w = (long) VH_WRITE_POS.getAcquire(this);
        VH_READ_POS.setRelease(this, w);
    }
}
