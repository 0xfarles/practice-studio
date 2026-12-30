package com.studio.roulette;

import java.nio.file.Path;
import java.util.List;

/**
 * Seam for MusicCoCa preset encoding, gain-ladder building, and FLAC snippet rendering.
 *
 * <p>Implemented by {@link HttpMusicCoCaSidecar} (talking to a managed Python
 * {@code prompt_roulette.py serve} process on port {@code 8766}) and
 * {@link FakeMusicCoCaBridge} (offline simulator).
 */
public interface MusicCoCaBridge extends AutoCloseable {

    record SendRequest(
            String trackId,
            double startSec,
            double durationSec,
            double otherGainDb,
            String vibe,
            String customLabel,
            boolean keepPreset,
            boolean pinRoles
    ) {
    }

    record SendResult(
            boolean ok,
            String presetId,
            String title,
            boolean delivered,
            boolean verifiedApplied,
            boolean sentLive,
            List<Integer> tokens,
            String message
    ) {
        public static SendResult error(String message) {
            return new SendResult(false, "", "", false, false, false, List.of(), message);
        }
    }

    record LadderResult(
            boolean ok,
            String ladderId,
            String ladderTitle,
            String message
    ) {
        public static LadderResult error(String message) {
            return new LadderResult(false, "", "", message);
        }
    }

    /** True if the encoder backend is warm and reachable. */
    boolean isReachable();

    /** Retargets the sidecar to a different prompt-index SQLite DB (e.g. Goose vs Spafford). */
    void setIndexDbPath(Path dbPath);

    /** Returns the currently configured prompt-index SQLite DB path (may be null for unmanaged clients). */
    Path indexDbPath();

    /** Encodes a 10-second pocket into 12 MusicCoCa tokens, writes JSON preset, and triggers Hello A2A. */
    SendResult sendToA2a(SendRequest request);

    /** Exports a calibrated 3-rung (-12/-6/0 dB) gain ladder + SLERP stepping stones. */
    LadderResult buildGainLadder(String trackId, double startSec, String customLabel, int glideSteps);

    /** Fetches a 48 kHz stereo WAV snippet via the Python backend (used when source stems are FLAC). */
    byte[] fetchSnippetWav(String trackId, double startSec, double durationSec, double otherGainDb) throws Exception;

    @Override
    void close();
}
