package com.studio.app;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.studio.harmonic.realloops.PcmAudioSink;
import com.studio.mixer.AudioConstants;
import com.studio.mixer.LivePcmStreamRing;

/**
 * {@link PcmAudioSink} decorator coordinating Practice Studio's primary A2A Send output with
 * {@code Studio Mixer}:
 *
 * <ul>
 *   <li><b>Transparent Direct Mode:</b> When no live Studio tap is active and Studio Mixer is not
 *       armed on the same target device, delegates directly to {@code JavaSoundPcmSink} / {@code FakePcmAudioSink}.</li>
 *   <li><b>Seamless Tap / Conflict-Parked Mode:</b> When a live Studio stem tap is active (or Studio Mixer
 *       is armed on the conflicting output device, preventing dual-writer bleed onto {@code BlackHole 2ch}),
 *       closes the physical delegate and paces {@link #writePcm16} at exact 48,000 Hz.</li>
 *   <li><b>Switchback &amp; Monotonic Playhead Continuity:</b> When leaving tap/parked mode while
 *       logically open, automatically reopens and restarts {@code delegate} using the saved stream
 *       parameters and rebases {@link #audibleFramePosition()} so {@code WavSectionLooperEngine}'s
 *       60 Hz chord/beat conveyor never stalls or jumps backward.</li>
 * </ul>
 */
final class StudioGuideTapSink implements PcmAudioSink {

    private static final Logger LOG = LoggerFactory.getLogger(StudioGuideTapSink.class);

    private final PcmAudioSink delegate;
    private final LivePcmStreamRing optionalPcm16Ring;
    private final boolean fakeAudioMode;

    private final Object lock = new Object();
    private Supplier<String> armedMixerDeviceNameSupplier = () -> null;
    private boolean interceptToMixer = false;

    private boolean logicalOpen = false;
    private boolean logicalStarted = false;
    private boolean delegatePhysicallyOpen = false;

    private String lastDeviceName = PcmAudioSink.SYSTEM_DEFAULT_DEVICE;
    private int lastSampleRate = AudioConstants.SAMPLE_RATE;
    private int lastChannels = AudioConstants.CHANNELS;
    private int lastBufferFrames = 2048;

    private long audibleBaseOffsetFrames = 0L;
    private long pacedFramesSinceSwitch = 0L;
    private long paceAnchorNanos = 0L;
    private long paceAnchorFrames = 0L;

    StudioGuideTapSink(PcmAudioSink delegate, LivePcmStreamRing optionalPcm16Ring, boolean fakeAudioMode) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.optionalPcm16Ring = optionalPcm16Ring;
        this.fakeAudioMode = fakeAudioMode;
    }

    void setArmedMixerDeviceNameSupplier(Supplier<String> supplier) {
        synchronized (lock) {
            this.armedMixerDeviceNameSupplier = supplier != null ? supplier : () -> null;
            reconcilePhysicalModeLocked();
        }
    }

    void notifyMixerOutputStateChanged() {
        synchronized (lock) {
            reconcilePhysicalModeLocked();
        }
    }

    void setInterceptToMixer(boolean intercept) {
        synchronized (lock) {
            if (this.interceptToMixer == intercept) {
                return;
            }
            this.interceptToMixer = intercept;
            if (optionalPcm16Ring != null) {
                optionalPcm16Ring.clear();
            }
            reconcilePhysicalModeLocked();
        }
    }

    boolean isInterceptingToMixer() {
        synchronized (lock) {
            return interceptToMixer;
        }
    }

    boolean isDelegatePhysicallyOpen() {
        synchronized (lock) {
            return delegatePhysicallyOpen;
        }
    }

    private boolean shouldBypassPhysicalDelegateLocked() {
        if (interceptToMixer) {
            return true;
        }
        String armedMixerDev = armedMixerDeviceNameSupplier.get();
        if (armedMixerDev == null || armedMixerDev.isBlank()) {
            return false;
        }
        return lastDeviceName != null && armedMixerDev.strip().equalsIgnoreCase(lastDeviceName.strip());
    }

    private long currentAudibleFramesLocked() {
        if (!logicalOpen) {
            return 0L;
        }
        if (delegatePhysicallyOpen) {
            return audibleBaseOffsetFrames + Math.max(0L, delegate.audibleFramePosition());
        }
        return audibleBaseOffsetFrames + pacedFramesSinceSwitch;
    }

    private void reconcilePhysicalModeLocked() {
        if (!logicalOpen) {
            return;
        }
        boolean wantBypass = shouldBypassPhysicalDelegateLocked();
        if (wantBypass && delegatePhysicallyOpen) {
            audibleBaseOffsetFrames = currentAudibleFramesLocked();
            try {
                delegate.close();
            } catch (Exception ignored) {
            }
            delegatePhysicallyOpen = false;
            pacedFramesSinceSwitch = 0L;
            paceAnchorFrames = 0L;
            paceAnchorNanos = System.nanoTime();
        } else if (!wantBypass && !delegatePhysicallyOpen) {
            long carryFrames = currentAudibleFramesLocked();
            try {
                delegate.open(lastDeviceName, lastSampleRate, lastChannels, lastBufferFrames);
                delegatePhysicallyOpen = true;
                audibleBaseOffsetFrames = carryFrames;
                pacedFramesSinceSwitch = 0L;
                if (logicalStarted) {
                    delegate.start();
                }
            } catch (IOException e) {
                LOG.warn("Could not reopen direct audio output '{}' after leaving mixer tap ({}); keeping paced fallback",
                        lastDeviceName, e.getMessage());
                delegatePhysicallyOpen = false;
                audibleBaseOffsetFrames = carryFrames;
                pacedFramesSinceSwitch = 0L;
                paceAnchorFrames = 0L;
                paceAnchorNanos = System.nanoTime();
            }
        }
    }

    @Override
    public void open(String deviceName, int sampleRate, int channels, int bufferFrames) throws IOException {
        synchronized (lock) {
            this.lastDeviceName = (deviceName == null || deviceName.isBlank())
                    ? PcmAudioSink.SYSTEM_DEFAULT_DEVICE
                    : deviceName.strip();
            this.lastSampleRate = sampleRate;
            this.lastChannels = channels;
            this.lastBufferFrames = bufferFrames;
            this.audibleBaseOffsetFrames = 0L;
            this.pacedFramesSinceSwitch = 0L;
            this.paceAnchorFrames = 0L;
            this.paceAnchorNanos = System.nanoTime();
            this.logicalStarted = false;

            if (optionalPcm16Ring != null) {
                optionalPcm16Ring.clear();
            }

            if (shouldBypassPhysicalDelegateLocked()) {
                if (delegatePhysicallyOpen) {
                    delegate.close();
                    delegatePhysicallyOpen = false;
                }
                this.logicalOpen = true;
                return;
            }

            delegate.open(this.lastDeviceName, sampleRate, channels, bufferFrames);
            this.delegatePhysicallyOpen = true;
            this.logicalOpen = true;
        }
    }

    @Override
    public void start() {
        synchronized (lock) {
            logicalStarted = true;
            if (delegatePhysicallyOpen) {
                delegate.start();
            } else {
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = pacedFramesSinceSwitch;
            }
        }
    }

    @Override
    public void stop() {
        synchronized (lock) {
            logicalStarted = false;
            if (optionalPcm16Ring != null) {
                optionalPcm16Ring.clear();
            }
            if (delegatePhysicallyOpen) {
                delegate.stop();
            }
        }
    }

    @Override
    public void flush() {
        synchronized (lock) {
            if (optionalPcm16Ring != null) {
                optionalPcm16Ring.clear();
            }
            if (delegatePhysicallyOpen) {
                delegate.flush();
            } else {
                paceAnchorNanos = System.nanoTime();
                paceAnchorFrames = pacedFramesSinceSwitch;
            }
        }
    }

    @Override
    public int writePcm16(byte[] pcmBytes, int offset, int length) {
        int frames = length / 4;
        if (frames <= 0) {
            return 0;
        }

        long sleepMs = 0L;
        synchronized (lock) {
            if (delegatePhysicallyOpen && !shouldBypassPhysicalDelegateLocked()) {
                // Release lock before blocking JavaSound write? Note: reconcilePhysicalModeLocked only runs on
                // occasional UI toggles; keeping physical delegate reference outside lock avoids blocking UI toggles.
            } else {
                if (!logicalOpen) {
                    logicalOpen = true;
                    paceAnchorNanos = System.nanoTime();
                    paceAnchorFrames = 0L;
                }
                if (optionalPcm16Ring != null && interceptToMixer) {
                    optionalPcm16Ring.writePcm16LE(pcmBytes, offset, frames * 4);
                }
                pacedFramesSinceSwitch += frames;

                if (!fakeAudioMode) {
                    long producedSinceAnchor = pacedFramesSinceSwitch - paceAnchorFrames;
                    long targetElapsedNanos = (producedSinceAnchor * 1_000_000_000L) / AudioConstants.SAMPLE_RATE;
                    long actualElapsedNanos = System.nanoTime() - paceAnchorNanos;
                    long aheadNanos = targetElapsedNanos - actualElapsedNanos - 15_000_000L;
                    if (aheadNanos > 2_000_000L) {
                        sleepMs = Math.min(25L, aheadNanos / 1_000_000L);
                    } else if (actualElapsedNanos - targetElapsedNanos > 250_000_000L) {
                        paceAnchorNanos = System.nanoTime();
                        paceAnchorFrames = pacedFramesSinceSwitch;
                    }
                }
                // Handle sleep outside lock below
                sleepMs = sleepMs >= 0L ? sleepMs : 0L;
                return sleepAndReturnBytes(sleepMs, frames * 4);
            }
        }

        // Physical delegate path (outside lock so UI tap switches don't stall behind a 20 ms line write)
        int written = delegate.writePcm16(pcmBytes, offset, length);
        if (written > 0) {
            return written;
        }
        // If a concurrent switch closed delegate mid-call, fall back cleanly to paced completion for this chunk
        synchronized (lock) {
            if (!delegatePhysicallyOpen && shouldBypassPhysicalDelegateLocked()) {
                pacedFramesSinceSwitch += frames;
                return frames * 4;
            }
        }
        return written;
    }

    private static int sleepAndReturnBytes(long sleepMs, int byteCount) {
        if (sleepMs > 0L) {
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        return byteCount;
    }

    @Override
    public long audibleFramePosition() {
        synchronized (lock) {
            return currentAudibleFramesLocked();
        }
    }

    @Override
    public int availableBufferFrames() {
        synchronized (lock) {
            if (!delegatePhysicallyOpen) {
                return optionalPcm16Ring != null ? optionalPcm16Ring.availableToWrite() : 4096;
            }
        }
        return delegate.availableBufferFrames();
    }

    @Override
    public String activeDeviceName() {
        synchronized (lock) {
            if (interceptToMixer) {
                return "Studio Mixer (Live Stem Tap)";
            }
            if (!delegatePhysicallyOpen && shouldBypassPhysicalDelegateLocked()) {
                return "Parked (Studio Mixer Armed on " + lastDeviceName + ")";
            }
            if (delegatePhysicallyOpen) {
                return delegate.activeDeviceName();
            }
            return lastDeviceName;
        }
    }

    @Override
    public List<String> listOutputDevices() {
        return delegate.listOutputDevices();
    }

    @Override
    public void close() {
        synchronized (lock) {
            logicalOpen = false;
            logicalStarted = false;
            delegatePhysicallyOpen = false;
            audibleBaseOffsetFrames = 0L;
            pacedFramesSinceSwitch = 0L;
            if (optionalPcm16Ring != null) {
                optionalPcm16Ring.clear();
            }
        }
        delegate.close();
    }
}
