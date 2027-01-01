package com.studio.mixer;

/**
 * Built-in loop-seamless 48,000 Hz stereo simulated sources for testing strips, channel isolation,
 * and Hello A2A input calibration when the FM9 is disconnected.
 */
public final class SimulatedAudioSources {

    public enum Kind {
        GUITAR_ARPEGGIO("Sim Guitar · Plucked Riff (-6 dBFS)"),
        GUIDE_HARMONIC_PAD("Sim Pad · Warm Chord Pad (-8 dBFS)"),
        DRUM_BACKBEAT("Sim Drums · Tight Backbeat (-7 dBFS)"),
        STEREO_SINE_MINUS_18DB("Sim Calibration · 440 Hz Stereo (-18 dBFS)"),
        LEFT_ONLY_330HZ_MINUS_12DB("Sim Check · Left Only 330 Hz (-12 dBFS)"),
        RIGHT_ONLY_550HZ_MINUS_12DB("Sim Check · Right Only 550 Hz (-12 dBFS)");

        private final String displayName;

        Kind(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    private SimulatedAudioSources() {
    }

    public static StereoPcmBuffer makeBuffer(Kind kind) {
        final double sr = AudioConstants.SAMPLE_RATE_DOUBLE;
        return switch (kind) {
            case STEREO_SINE_MINUS_18DB -> {
                int frames = AudioConstants.SAMPLE_RATE;
                float amp = (float) AudioConstants.dbToLinear(-18.0);
                float[] left = new float[frames];
                float[] right = new float[frames];
                for (int i = 0; i < frames; i++) {
                    float s = (float) Math.sin(2.0 * Math.PI * 440.0 * i / sr) * amp;
                    left[i] = s;
                    right[i] = s;
                }
                yield StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, kind.displayName());
            }
            case LEFT_ONLY_330HZ_MINUS_12DB -> {
                int frames = AudioConstants.SAMPLE_RATE;
                float amp = (float) AudioConstants.dbToLinear(-12.0);
                float[] left = new float[frames];
                float[] right = new float[frames];
                for (int i = 0; i < frames; i++) {
                    left[i] = (float) Math.sin(2.0 * Math.PI * 330.0 * i / sr) * amp;
                }
                yield StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, kind.displayName());
            }
            case RIGHT_ONLY_550HZ_MINUS_12DB -> {
                int frames = AudioConstants.SAMPLE_RATE;
                float amp = (float) AudioConstants.dbToLinear(-12.0);
                float[] left = new float[frames];
                float[] right = new float[frames];
                for (int i = 0; i < frames; i++) {
                    right[i] = (float) Math.sin(2.0 * Math.PI * 550.0 * i / sr) * amp;
                }
                yield StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, kind.displayName());
            }
            case GUITAR_ARPEGGIO -> {
                int frames = (int) (8.0 * sr);
                double[] notesHz = {
                        293.66, 349.23, 440.00, 523.25, 659.25, 523.25, 440.00, 349.23,
                        196.00, 293.66, 349.23, 493.88, 659.25, 493.88, 392.00, 329.63
                };
                int stepFrames = frames / notesHz.length;
                double peakTarget = AudioConstants.dbToLinear(-6.0);
                float[] left = new float[frames];
                float[] right = new float[frames];
                double maxAbs = 1e-6;

                for (int i = 0; i < frames; i++) {
                    int stepIdx = Math.min(i / stepFrames, notesHz.length - 1);
                    int localFrame = i - stepIdx * stepFrames;
                    double t = localFrame / sr;
                    double freq = notesHz[stepIdx];

                    double attack = Math.min(1.0, t / 0.003);
                    double bodyEnv = Math.exp(-t * 4.2);
                    double brightEnv = Math.exp(-t * 11.0);
                    double rem = (stepFrames - localFrame) / sr;
                    double seamFade = rem < 0.008 ? (rem / 0.008) : 1.0;

                    double h1 = Math.sin(2.0 * Math.PI * freq * t);
                    double h2 = 0.42 * Math.sin(2.0 * Math.PI * (freq * 2.0) * t + 0.3);
                    double h3 = 0.22 * brightEnv * Math.sin(2.0 * Math.PI * (freq * 3.0) * t + 0.7);
                    double h4 = 0.10 * brightEnv * Math.sin(2.0 * Math.PI * (freq * 4.0) * t + 1.1);

                    double mono = attack * bodyEnv * seamFade * (h1 + h2 + h3 + h4);
                    double panOffset = 0.06 * Math.sin(2.0 * Math.PI * 0.5 * (i / sr));
                    double lSample = mono * (0.95 + panOffset);
                    double rSample = mono * (0.95 - panOffset);
                    maxAbs = Math.max(maxAbs, Math.max(Math.abs(lSample), Math.abs(rSample)));
                    left[i] = (float) lSample;
                    right[i] = (float) rSample;
                }

                float norm = (float) (peakTarget / maxAbs);
                for (int i = 0; i < frames; i++) {
                    left[i] *= norm;
                    right[i] *= norm;
                }
                yield StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, kind.displayName());
            }
            case GUIDE_HARMONIC_PAD -> {
                int frames = (int) (8.0 * sr);
                double[][] chords = {
                        {146.83, 261.63, 329.63, 349.23, 440.00}, // Dm9
                        {196.00, 246.94, 329.63, 349.23, 440.00}, // G13
                        {130.81, 246.94, 293.66, 329.63, 392.00}, // Cmaj9
                        {110.00, 220.00, 277.18, 329.63, 392.00}  // A7
                };
                int chordFrames = frames / chords.length;
                double peakTarget = AudioConstants.dbToLinear(-8.0);
                float[] left = new float[frames];
                float[] right = new float[frames];
                double maxAbs = 1e-6;

                for (int i = 0; i < frames; i++) {
                    int chordIdx = Math.min(i / chordFrames, chords.length - 1);
                    int localFrame = i - chordIdx * chordFrames;
                    double localT = localFrame / sr;
                    double chordDur = chordFrames / sr;

                    double fadeIn = localT < 0.04 ? 0.5 * (1.0 - Math.cos(Math.PI * localT / 0.04)) : 1.0;
                    double rem = chordDur - localT;
                    double fadeOut = rem < 0.06 ? 0.5 * (1.0 - Math.cos(Math.PI * Math.max(0.0, rem) / 0.06)) : 1.0;
                    double sustainDecay = 0.72 + 0.28 * Math.exp(-localT * 1.1);
                    double env = fadeIn * fadeOut * sustainDecay;

                    double sumL = 0.0;
                    double sumR = 0.0;
                    double globalT = i / sr;
                    double[] notes = chords[chordIdx];
                    for (int vIdx = 0; vIdx < notes.length; vIdx++) {
                        double freq = notes[vIdx];
                        double weight = vIdx == 0 ? 0.40 : 0.22;
                        double sL = Math.sin(2.0 * Math.PI * (freq - 0.18) * globalT)
                                + 0.15 * Math.sin(2.0 * Math.PI * (freq * 2.0) * globalT);
                        double sR = Math.sin(2.0 * Math.PI * (freq + 0.18) * globalT + 0.4)
                                + 0.15 * Math.sin(2.0 * Math.PI * (freq * 2.0) * globalT + 0.4);
                        sumL += weight * sL;
                        sumR += weight * sR;
                    }

                    double lSample = env * sumL;
                    double rSample = env * sumR;
                    maxAbs = Math.max(maxAbs, Math.max(Math.abs(lSample), Math.abs(rSample)));
                    left[i] = (float) lSample;
                    right[i] = (float) rSample;
                }

                float norm = (float) (peakTarget / maxAbs);
                for (int i = 0; i < frames; i++) {
                    left[i] *= norm;
                    right[i] *= norm;
                }
                yield StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, kind.displayName());
            }
            case DRUM_BACKBEAT -> {
                // 4.0 s loop at 120 BPM (8 beats: kick on 1 & 3, crisp snare on 2 & 4, eighth-note hats)
                int frames = (int) (4.0 * sr);
                int eighthFrames = frames / 16;
                double peakTarget = AudioConstants.dbToLinear(-7.0);
                float[] left = new float[frames];
                float[] right = new float[frames];
                double maxAbs = 1e-6;
                long rng = 0x9E3779B97F4A7C15L;

                for (int i = 0; i < frames; i++) {
                    int step = Math.min(i / eighthFrames, 15);
                    int local = i - step * eighthFrames;
                    double t = local / sr;

                    // Deterministic xorshift noise for snare wires & hi-hat
                    rng ^= (rng << 13);
                    rng ^= (rng >>> 7);
                    rng ^= (rng << 17);
                    double noise = ((rng & 0xFFFFFFL) / (double) 0x800000L) - 1.0;

                    double kick = 0.0;
                    if (step % 4 == 0) {
                        double kFreq = 54.0 + 95.0 * Math.exp(-t * 38.0);
                        kick = 0.90 * Math.exp(-t * 9.5) * Math.sin(2.0 * Math.PI * kFreq * t);
                    }
                    double snare = 0.0;
                    if (step % 4 == 2) {
                        double body = 0.45 * Math.exp(-t * 18.0) * Math.sin(2.0 * Math.PI * 185.0 * t);
                        double snap = 0.55 * Math.exp(-t * 24.0) * noise;
                        snare = body + snap;
                    }
                    double hatAmp = (step % 2 == 0) ? 0.22 : 0.14;
                    double hat = hatAmp * Math.exp(-t * 55.0) * noise * Math.sin(2.0 * Math.PI * 6200.0 * t);

                    double lSample = kick + snare * 0.96 + hat * 1.08;
                    double rSample = kick + snare * 1.04 + hat * 0.92;
                    maxAbs = Math.max(maxAbs, Math.max(Math.abs(lSample), Math.abs(rSample)));
                    left[i] = (float) lSample;
                    right[i] = (float) rSample;
                }

                float norm = (float) (peakTarget / maxAbs);
                for (int i = 0; i < frames; i++) {
                    left[i] *= norm;
                    right[i] *= norm;
                }
                yield StereoPcmBuffer.wrapOwned(left, right, AudioConstants.SAMPLE_RATE, kind.displayName());
            }
        };
    }
}
