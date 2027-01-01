package com.studio.mixer.ffm;

import java.util.Locale;
import java.util.Objects;

import com.studio.mixer.AudioConstants;

/**
 * Immutable snapshot of an enumerated macOS / PortAudio output device.
 */
public record AudioOutputDevice(
        String id,
        String uid,
        String name,
        int paDeviceIndex,
        int outputChannelCount,
        double nominalSampleRateHz,
        boolean alive
) {
    public AudioOutputDevice {
        Objects.requireNonNull(id, "id");
        uid = uid == null ? id : uid;
        name = name == null ? id : name;
    }

    public boolean isBlackHole2ch() {
        String lowerName = name.toLowerCase(Locale.ROOT);
        String lowerUid = uid.toLowerCase(Locale.ROOT);
        return lowerName.contains("blackhole 2ch") || lowerUid.contains("blackhole2ch");
    }

    public boolean isBlackHoleFamily() {
        String lowerName = name.toLowerCase(Locale.ROOT);
        String lowerUid = uid.toLowerCase(Locale.ROOT);
        return lowerName.contains("blackhole") || lowerUid.contains("blackhole");
    }

    public boolean isCompatible48kStereo() {
        return alive
                && outputChannelCount >= AudioConstants.CHANNELS
                && Math.abs(nominalSampleRateHz - AudioConstants.SAMPLE_RATE_DOUBLE) <= 0.5;
    }

    public String summaryLabel() {
        String rateStr = String.format(Locale.ROOT, "%.1f kHz", nominalSampleRateHz / 1000.0);
        String suffix = isBlackHole2ch() ? " · Recommended (A2A)" : "";
        return name + " (" + outputChannelCount + " ch · " + rateStr + ")" + suffix;
    }

    @Override
    public String toString() {
        return summaryLabel();
    }
}
