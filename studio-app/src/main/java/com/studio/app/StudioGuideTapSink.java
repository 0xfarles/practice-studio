package com.studio.app;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

import com.studio.harmonic.realloops.PcmAudioSink;
import com.studio.mixer.AudioConstants;
import com.studio.mixer.LivePcmStreamRing;

/**
 * {@link PcmAudioSink} decorator that either delegates transparently to Practice Studio's existing
 * primary output sink ({@code JavaSoundPcmSink} / {@code FakePcmAudioSink}) or, when live mixer tap
 * mode is enabled in {@code Studio Mixer}, intercepts Studio's 48 kHz stereo guide stream directly
 * in memory into {@link LivePcmStreamRing}.
 *
 * <p>Intercepting here prevents duplicate writes to {@code BlackHole 2ch} while leaving Studio's
 * secondary {@code MonitorBusPumper} (Room Monitor + {@code Mute room}) completely independent.
 */
final class StudioGuideTapSink implements PcmAudioSink {

    private final PcmAudioSink delegate;
    private final LivePcmStreamRing mixerGuideRing;
    private final boolean fakeAudioMode;

    private final Object lock = new Object();
    private volatile boolean interceptToMixer = false;
    private boolean tapOpen = false;
    private long tapFramesWritten = 0L;
    private long paceAnchorNanos = 0L;
    private long paceAnchorFrames = 0L;

    StudioGuideTapSink(PcmAudioSink delegate, LivePcmStreamRing mixerGuideRing, boolean fakeAudioMode) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.mixerGuideRing = Objects.requireNonNull(mixerGuideRing, "mixerGuideRing");
        this.fakeAudioMode = fakeAudioMode;
    }

    void setInterceptToMixer(boolean intercept) {
        synchronized (lock) {
            if (this.interceptToMixer == intercept) {
                return;
            }
            this.interceptToMixer = intercept;
            if (intercept) {
                delegate.close();
                mixerGuideRing.clear();
                tapOpen = true;
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = tapFramesWritten;
            } else {
                tapOpen = false;
                mixerGuideRing.clear();
            }
        }
    }

    boolean isInterceptingToMixer() {
        return interceptToMixer;
    }

    @Override
    public void open(String deviceName, int sampleRate, int channels, int bufferFrames) throws IOException {
        synchronized (lock) {
            if (interceptToMixer) {
                tapOpen = true;
                tapFramesWritten = 0L;
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = 0L;
                mixerGuideRing.clear();
                return;
            }
        }
        delegate.open(deviceName, sampleRate, channels, bufferFrames);
    }

    @Override
    public void start() {
        synchronized (lock) {
            if (interceptToMixer) {
                tapOpen = true;
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = tapFramesWritten;
                return;
            }
        }
        delegate.start();
    }

    @Override
    public void stop() {
        synchronized (lock) {
            if (interceptToMixer) {
                mixerGuideRing.clear();
                return;
            }
        }
        delegate.stop();
    }

    @Override
    public void flush() {
        synchronized (lock) {
            if (interceptToMixer) {
                mixerGuideRing.clear();
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = tapFramesWritten;
                return;
            }
        }
        delegate.flush();
    }

    @Override
    public int writePcm16(byte[] pcmBytes, int offset, int length) {
        if (!interceptToMixer) {
            return delegate.writePcm16(pcmBytes, offset, length);
        }

        int frames = length / 4;
        if (frames <= 0) {
            return 0;
        }

        long sleepMs = 0L;
        synchronized (lock) {
            if (!tapOpen) {
                tapOpen = true;
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = tapFramesWritten;
            }
            mixerGuideRing.writePcm16LE(pcmBytes, offset, frames * 4);
            tapFramesWritten += frames;

            if (!fakeAudioMode) {
                long producedSinceAnchor = tapFramesWritten - paceAnchorFrames;
                long targetElapsedNanos = (producedSinceAnchor * 1_000_000_000L) / AudioConstants.SAMPLE_RATE;
                long actualElapsedNanos = System.nanoTime() - paceAnchorNanos;
                // Keep ~15 ms cushion ahead of wall clock without overrunning the 341 ms ring
                long aheadNanos = targetElapsedNanos - actualElapsedNanos - 15_000_000L;
                if (aheadNanos > 2_000_000L) {
                    sleepMs = Math.min(25L, aheadNanos / 1_000_000L);
                } else if (actualElapsedNanos - targetElapsedNanos > 250_000_000L) {
                    // Resync pacing anchor after pause/stall
                    paceAnchorNanos = System.nanoTime();
                    paceAnchorFrames = tapFramesWritten;
                }
            }
        }

        if (sleepMs > 0L) {
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        return frames * 4;
    }

    @Override
    public long audibleFramePosition() {
        if (interceptToMixer) {
            synchronized (lock) {
                return tapFramesWritten;
            }
        }
        return delegate.audibleFramePosition();
    }

    @Override
    public int availableBufferFrames() {
        if (interceptToMixer) {
            return mixerGuideRing.availableToWrite();
        }
        return delegate.availableBufferFrames();
    }

    @Override
    public String activeDeviceName() {
        if (interceptToMixer) {
            return "Studio Mixer (Guide Strip)";
        }
        return delegate.activeDeviceName();
    }

    @Override
    public List<String> listOutputDevices() {
        return delegate.listOutputDevices();
    }

    @Override
    public void close() {
        synchronized (lock) {
            tapOpen = false;
            mixerGuideRing.clear();
        }
        delegate.close();
    }
}
