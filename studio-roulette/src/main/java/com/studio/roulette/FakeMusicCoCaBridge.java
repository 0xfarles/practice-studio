package com.studio.roulette;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;

/** Offline simulator for {@link MusicCoCaBridge} used in {@code --fake-all} and tests. */
public final class FakeMusicCoCaBridge implements MusicCoCaBridge {

    private volatile Path indexDbPath;

    @Override
    public boolean isReachable() {
        return true;
    }

    @Override
    public void setIndexDbPath(Path dbPath) {
        this.indexDbPath = dbPath == null ? null : dbPath.toAbsolutePath().normalize();
    }

    @Override
    public Path indexDbPath() {
        return indexDbPath;
    }

    @Override
    public SendResult sendToA2a(SendRequest request) {
        String id = request.keepPreset() || (request.customLabel() != null && !request.customLabel().isBlank())
                ? "roulette_sim_" + Math.abs(request.trackId().hashCode() % 10_000)
                : "roulette_live";
        String title = (request.customLabel() != null && !request.customLabel().isBlank())
                ? request.customLabel().strip()
                : "Sim Roulette (" + request.vibe() + " @ " + Math.round(request.startSec()) + "s)";
        return new SendResult(
                true,
                id,
                title,
                true,
                true,
                true,
                List.of(101, 202, 303, 404, 505, 606, 707, 808, 909, 111, 222, 333),
                "[SIM] Sent live preset '" + id + "' to simulated Hello A2A"
        );
    }

    @Override
    public LadderResult buildGainLadder(String trackId, double startSec, String customLabel, int glideSteps) {
        String title = (customLabel != null && !customLabel.isBlank())
                ? customLabel.strip()
                : "Sim Gain Ladder @ " + Math.round(startSec) + "s";
        return new LadderResult(
                true,
                "sim_ladder_" + Math.abs(trackId.hashCode() % 1000),
                title,
                "[SIM] Built 3-rung gain ladder (" + glideSteps + " glide stones)"
        );
    }

    @Override
    public byte[] fetchSnippetWav(String trackId, double startSec, double durationSec, double otherGainDb) {
        return generateToneWav(440.0, 1.5);
    }

    @Override
    public void close() {
    }

    private static byte[] generateToneWav(double freqHz, double seconds) {
        int sr = 48_000;
        int frames = (int) (sr * seconds);
        int dataBytes = frames * 4;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataBytes);
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes());
        hdr.putInt(36 + dataBytes);
        hdr.put("WAVE".getBytes());
        hdr.put("fmt ".getBytes());
        hdr.putInt(16);
        hdr.putShort((short) 1);
        hdr.putShort((short) 2);
        hdr.putInt(sr);
        hdr.putInt(sr * 4);
        hdr.putShort((short) 4);
        hdr.putShort((short) 16);
        hdr.put("data".getBytes());
        hdr.putInt(dataBytes);
        out.writeBytes(hdr.array());

        ByteBuffer pcm = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < frames; i++) {
            double env = Math.min(1.0, Math.min(i / 480.0, (frames - 1 - i) / 480.0));
            short s = (short) Math.round(Math.sin(2.0 * Math.PI * freqHz * i / sr) * env * 6000.0);
            pcm.putShort(s);
            pcm.putShort(s);
        }
        out.writeBytes(pcm.array());
        return out.toByteArray();
    }
}
