package com.studio.fm9.sysex;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure byte-level Fractal Audio FM9 (model {@code 0x12}, FW 13.00) SysEx
 * frame builders and parsers.
 *
 * <p>Zero MIDI I/O, zero threads, zero mutable state — 100% offline-testable.
 */
public final class Fm9SysexProtocol {

    public static final int MFR_0 = 0x00;
    public static final int MFR_1 = 0x01;
    public static final int MFR_2 = 0x74;
    public static final int MODEL_FM9 = 0x12;

    // Top-level Fractal function codes
    public static final int FN_MULTI = 0x01;
    public static final int FN_FIRMWARE = 0x08;
    public static final int FN_BYPASS = 0x0A;
    public static final int FN_CHANNEL = 0x0B;
    public static final int FN_SCENE = 0x0C;
    public static final int FN_PRESET_NAME = 0x0D;
    public static final int FN_SCENE_NAME = 0x0E;
    public static final int FN_STATUS_DUMP = 0x13;
    public static final int FN_TEMPO = 0x14;
    public static final int FN_BULK_READ = 0x1F;
    public static final int FN_NAK = 0x64;
    public static final int FN_DUMP_READY = 0x74;
    public static final int FN_DUMP_DATA = 0x75;
    public static final int FN_DUMP_END = 0x76;

    // Multiplexed fn=0x01 subcommands
    public static final int SUB_SET_DISCRETE = 0x09;
    public static final int SUB_DISPLAY_READ = 0x10;
    public static final int SUB_GRID_READ = 0x2E;
    public static final int SUB_GRID_SELECT = 0x30;
    public static final int SUB_GRID_PLACE = 0x32;
    public static final int SUB_GRID_CABLE = 0x35;
    public static final int SUB_CPU_READ = 0x37;
    public static final int SUB_SET_CONT = 0x52;

    // Empirically verified FM9 FW 13.00 passive live telemetry PIDs (readable via 0x01 0x10)
    public static final int OUT_VU_LEFT_PID = 16;
    public static final int OUT_VU_RIGHT_PID = 17;
    public static final int IN_LEVEL_PID = 8;
    public static final int AMP_VCCMON_PID = 124;
    public static final int AMP_GAINMON_PID = 125;
    public static final int AMP_MDMON_PID = 126;
    public static final int AMP_INDYNMON_PID = 127;
    public static final int AMP_VPLATEMON_PID = 136;

    public static final int WIRE_GRID_ROWS = 6;
    public static final int WIRE_GRID_COLS = 14;
    public static final int GRID_REPLY_LENGTH = 755;

    public record PresetInfo(int presetNumber, String name) {
    }

    public record SceneNameInfo(int scene0Based, String name) {
    }

    public record StatusRow(int effectId, boolean bypassed, int channel, int channelsSupported) {
    }

    public record BulkDumpResult(int effectId, int declaredWords, int[] words, boolean complete) {
    }

    public record RawGridCell(int wireRow, int col, int effectId, boolean shunt, int inRowMask) {
        public RawGridCell(int wireRow, int col, int effectId, boolean shunt) {
            this(wireRow, col, effectId, shunt, 0);
        }

        public boolean hasIncomingFrom(int srcWireRow) {
            return srcWireRow >= 0 && srcWireRow < WIRE_GRID_ROWS
                    && (inRowMask & (1 << srcWireRow)) != 0;
        }
    }

    public record CableCommand(int srcCol, int srcWireRow, int dstCol, int dstWireRow, boolean connect) {
    }

    public static final int SHUNT_EFFECT_ID_BASE = 1024;
    /**
     * Legacy upper bound kept for backwards compatibility; on FM9 FW 13.00 only
     * {@link #SHUNT_EFFECT_ID_BASE} ({@code 1024 = 0x0400}) is a shunt ID, and
     * {@code 1061..1087} ({@code 1024 + 37..63}) actually place real blocks.
     */
    public static final int SHUNT_EFFECT_ID_MAX = 1151;

    public static final int GRID_CMD_FRAME_LENGTH = 23;
    public static final int GRID_ACK_STATUS_OFFSET = 17;

    public static boolean isShuntEffectId(int effectId) {
        return effectId == SHUNT_EFFECT_ID_BASE;
    }

    public static boolean isLegacyShuntPoolId(int effectId) {
        return effectId >= SHUNT_EFFECT_ID_BASE && effectId <= SHUNT_EFFECT_ID_MAX;
    }

    public record DisplayReadReply(float wireFloat, String text) {
    }

    public record NakReply(int rejectedFn, int errorCode) {
    }

    private Fm9SysexProtocol() {
    }

    // ------------------------------------------------------------------
    // Envelope, checksum & javax.sound.midi transport normalization
    // ------------------------------------------------------------------

    /** XOR of every byte from {@code 0xF0} through {@code length - 1}, masked to 7 bits. */
    public static int checksum(byte[] buf, int length) {
        int x = 0;
        for (int i = 0; i < length; i++) {
            x ^= (buf[i] & 0xFF);
        }
        return x & 0x7F;
    }

    /** Wraps a payload as {@code F0 00 01 74 12 <payload...> <checksum> F7}. */
    public static byte[] frame(int... payload) {
        byte[] out = new byte[5 + payload.length + 2];
        int i = 0;
        out[i++] = (byte) 0xF0;
        out[i++] = (byte) MFR_0;
        out[i++] = (byte) MFR_1;
        out[i++] = (byte) MFR_2;
        out[i++] = (byte) MODEL_FM9;
        for (int b : payload) {
            out[i++] = (byte) (b & 0x7F);
        }
        out[i] = (byte) checksum(out, i);
        out[i + 1] = (byte) 0xF7;
        return out;
    }

    /**
     * Normalizes incoming {@code javax.sound.midi.SysexMessage#getData()} payloads
     * which omit the leading {@code 0xF0} byte on macOS CoreMIDI (and also handles
     * frames missing {@code 0xF7} from raw test fixtures).
     */
    public static byte[] fromTransport(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return new byte[0];
        }
        boolean hasF0 = (raw[0] & 0xFF) == 0xF0;
        boolean hasF7 = (raw[raw.length - 1] & 0xFF) == 0xF7;
        if (hasF0 && hasF7) {
            return raw;
        }
        int len = raw.length + (hasF0 ? 0 : 1) + (hasF7 ? 0 : 1);
        byte[] full = new byte[len];
        int dst = 0;
        if (!hasF0) {
            full[dst++] = (byte) 0xF0;
        }
        System.arraycopy(raw, 0, full, dst, raw.length);
        dst += raw.length;
        if (!hasF7) {
            full[dst] = (byte) 0xF7;
        }
        return full;
    }

    public static boolean isFractalFm9(byte[] raw) {
        byte[] full = fromTransport(raw);
        return full.length >= 8
                && (full[0] & 0xFF) == 0xF0
                && (full[1] & 0xFF) == MFR_0
                && (full[2] & 0xFF) == MFR_1
                && (full[3] & 0xFF) == MFR_2
                && (full[4] & 0xFF) == MODEL_FM9
                && (full[full.length - 1] & 0xFF) == 0xF7;
    }

    public static boolean verifyChecksum(byte[] raw) {
        byte[] full = fromTransport(raw);
        return full.length >= 8
                && (full[full.length - 2] & 0xFF) == checksum(full, full.length - 2);
    }

    // ------------------------------------------------------------------
    // 14-bit integers, IEEE-754 float32 5-septet, & 7-bit text packing
    // ------------------------------------------------------------------

    public static int[] pack14(int value) {
        if (value < 0 || value >= (1 << 14)) {
            throw new IllegalArgumentException("14-bit value out of range: " + value);
        }
        return new int[] {value & 0x7F, (value >>> 7) & 0x7F};
    }

    public static int unpack14(byte lo, byte hi) {
        return (lo & 0x7F) | ((hi & 0x7F) << 7);
    }

    public static int[] encodeUint32Septets(int value) {
        return new int[] {
                value & 0x7F,
                (value >>> 7) & 0x7F,
                (value >>> 14) & 0x7F,
                (value >>> 21) & 0x7F,
                (value >>> 28) & 0x0F
        };
    }

    public static int decodeUint32Septets(byte s0, byte s1, byte s2, byte s3, byte s4) {
        return (s0 & 0x7F)
                | ((s1 & 0x7F) << 7)
                | ((s2 & 0x7F) << 14)
                | ((s3 & 0x7F) << 21)
                | ((s4 & 0x0F) << 28);
    }

    public static int[] encodeFloat32Septets(float value) {
        int bits = Float.floatToIntBits(value);
        return new int[] {
                bits & 0x7F,
                (bits >>> 7) & 0x7F,
                (bits >>> 14) & 0x7F,
                (bits >>> 21) & 0x7F,
                (bits >>> 28) & 0x7F
        };
    }

    public static float decodeFloat32Septets(byte s0, byte s1, byte s2, byte s3, byte s4) {
        int bits = (s0 & 0x7F)
                | ((s1 & 0x7F) << 7)
                | ((s2 & 0x7F) << 14)
                | ((s3 & 0x7F) << 21)
                | ((s4 & 0x0F) << 28);
        return Float.intBitsToFloat(bits);
    }

    /** Unpacks 7-bit MSB-first packed display text (used by {@code 0x01 0x10}). */
    public static String decodeText7(byte[] full, int fromInclusive, int toExclusive) {
        StringBuilder sb = new StringBuilder();
        int bitbuf = 0;
        int nbits = 0;
        for (int i = fromInclusive; i < toExclusive; i++) {
            bitbuf = (bitbuf << 7) | (full[i] & 0x7F);
            nbits += 7;
            while (nbits >= 8) {
                int ch = (bitbuf >>> (nbits - 8)) & 0xFF;
                nbits -= 8;
                if (ch < 0x20 || ch > 0x7E) {
                    return sb.toString();
                }
                sb.append((char) ch);
            }
        }
        return sb.toString();
    }

    /** Packs ASCII text into 7-bit MSB-first septets (inverse of {@link #decodeText7}). */
    public static int[] encodeText7(String text) {
        byte[] ascii = (text == null ? "" : text).getBytes(StandardCharsets.US_ASCII);
        List<Integer> out = new ArrayList<>();
        int bitbuf = 0;
        int nbits = 0;
        for (byte b : ascii) {
            bitbuf = (bitbuf << 8) | (b & 0xFF);
            nbits += 8;
            while (nbits >= 7) {
                out.add((bitbuf >>> (nbits - 7)) & 0x7F);
                nbits -= 7;
            }
        }
        if (nbits > 0) {
            out.add((bitbuf << (7 - nbits)) & 0x7F);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Decodes null/space-padded plain 7-bit ASCII strings (used by {@code 0x0D} and {@code 0x0E}). */
    public static String decodePlainAscii(byte[] full, int fromInclusive, int toExclusive) {
        StringBuilder sb = new StringBuilder();
        for (int i = fromInclusive; i < toExclusive; i++) {
            int c = full[i] & 0x7F;
            if (c == 0) {
                break;
            }
            if (c >= 0x20 && c <= 0x7E) {
                sb.append((char) c);
            }
        }
        return sb.toString().strip();
    }

    // ------------------------------------------------------------------
    // Outgoing Request Builders
    // ------------------------------------------------------------------

    /** {@code fn = 0x08} — Firmware version query. */
    public static byte[] buildFirmwareQuery() {
        return frame(FN_FIRMWARE);
    }

    /** {@code fn = 0x0A} — Set block bypass ({@code true = bypassed (1)}, {@code false = engaged (0)}). */
    public static byte[] buildSetBypass(int effectId, boolean bypassed) {
        int[] blk = pack14(effectId);
        return frame(FN_BYPASS, blk[0], blk[1], bypassed ? 0x01 : 0x00);
    }

    /** {@code fn = 0x0B} — Set block channel ({@code 0 = A .. 3 = D}). */
    public static byte[] buildSetChannel(int effectId, int channel0To3) {
        if (channel0To3 < 0 || channel0To3 > 3) {
            throw new IllegalArgumentException("Channel must be 0..3 (A..D): " + channel0To3);
        }
        int[] blk = pack14(effectId);
        return frame(FN_CHANNEL, blk[0], blk[1], channel0To3);
    }

    /** {@code fn = 0x0C, 0x7F} — Query active scene (0..7). */
    public static byte[] buildQueryScene() {
        return frame(FN_SCENE, 0x7F);
    }

    /** {@code fn = 0x0C, <0..7>} — Select scene 1..8 (0-based on wire). */
    public static byte[] buildSetScene(int scene0To7) {
        if (scene0To7 < 0 || scene0To7 > 7) {
            throw new IllegalArgumentException("Scene index must be 0..7: " + scene0To7);
        }
        return frame(FN_SCENE, scene0To7);
    }

    /** {@code fn = 0x0D, 0x7F, 0x7F} — Query currently loaded preset number &amp; name. */
    public static byte[] buildQueryCurrentPreset() {
        return frame(FN_PRESET_NAME, 0x7F, 0x7F);
    }

    /** {@code fn = 0x0D, encode14(slot)} — Non-selecting preset name query for slot {@code 0..511}. */
    public static byte[] buildQueryPresetSlotName(int slot0To511) {
        int[] s = pack14(slot0To511);
        return frame(FN_PRESET_NAME, s[0], s[1]);
    }

    /** {@code fn = 0x0E, <0..7>} — Query scene name for scene {@code 0..7} (or {@code 0x7F} for current). */
    public static byte[] buildQuerySceneName(int scene0To7) {
        if (scene0To7 != 0x7F && (scene0To7 < 0 || scene0To7 > 7)) {
            throw new IllegalArgumentException("Scene index must be 0..7 or 0x7F: " + scene0To7);
        }
        return frame(FN_SCENE_NAME, scene0To7);
    }

    /** {@code fn = 0x13} — Grid block status dump (effectId, bypass, active channel, channel count). */
    public static byte[] buildStatusDump() {
        return frame(FN_STATUS_DUMP);
    }

    /** {@code fn = 0x14, 0x7F, 0x7F} — Query current hardware tempo BPM. */
    public static byte[] buildQueryTempo() {
        return frame(FN_TEMPO, 0x7F, 0x7F);
    }

    /** {@code fn = 0x14, encode14(bpm)} — Fire-and-forget tempo write ({@code [30..250]} BPM, no reply). */
    public static byte[] buildSetTempo(int bpm) {
        int clamped = Math.clamp(bpm, 30, 250);
        int[] t = pack14(clamped);
        return frame(FN_TEMPO, t[0], t[1]);
    }

    /** {@code fn = 0x1F, encode14(effectId)} — Whole-block {@code 0x74/0x75/0x76} bulk dump. */
    public static byte[] buildBulkRead(int effectId) {
        int[] blk = pack14(effectId);
        return frame(FN_BULK_READ, blk[0], blk[1]);
    }

    /** {@code fn = 0x01, sub = 0x2E, 0x00} — Routing grid positional layout read. */
    public static byte[] buildGridRead() {
        return frame(FN_MULTI, SUB_GRID_READ, 0x00);
    }

    /**
     * {@code fn = 0x01, sub = 0x30} — Select routing grid cell ({@code cellIndex = col * 6 + wireRow}).
     * Full 23-byte editor frame with raw 5-septet unsigned {@code cellIndex} (truncated 15-byte frames
     * are rejected by FM9 FW 13.00 with status {@code 0x05}, leaving the cursor at {@code R1:C1}).
     */
    public static byte[] buildGridSelectCell(int cellIndex) {
        requireGridCellIndex(cellIndex);
        int[] pos5 = encodeUint32Septets(cellIndex);
        return frame(FN_MULTI, SUB_GRID_SELECT, 0x00, 0x00, 0x00, 0x00, 0x00,
                pos5[0], pos5[1], pos5[2], pos5[3], pos5[4], 0x00, 0x00, 0x00, 0x00);
    }

    /**
     * {@code fn = 0x01, sub = 0x32} — Place block (or {@code 0} to delete) at
     * {@code cellIndex = col * 6 + wireRow}. Full 23-byte editor frame; must follow
     * {@link #buildGridSelectCell(int)}.
     */
    public static byte[] buildGridPlaceBlock(int effectId, int cellIndex) {
        requireGridCellIndex(cellIndex);
        if (effectId < 0 || effectId > 0x3FFF) {
            throw new IllegalArgumentException("FM9 effect ID out of range (0..16383): " + effectId);
        }
        int[] blk = pack14(effectId);
        int[] pos = pack14(cellIndex);
        return frame(FN_MULTI, SUB_GRID_PLACE, 0x00, blk[0], blk[1], 0x00, 0x00,
                pos[0], pos[1], 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00);
    }

    /**
     * {@code fn = 0x01, sub = 0x35} — Connect or disconnect a routing cable between two grid cells.
     * A cable only ever runs from one column to the next.
     */
    public static byte[] buildGridCable(int srcCol, int srcWireRow, int dstCol, int dstWireRow, boolean connect) {
        if (srcCol < 0 || dstCol >= WIRE_GRID_COLS || dstCol != srcCol + 1
                || srcWireRow < 0 || srcWireRow >= WIRE_GRID_ROWS
                || dstWireRow < 0 || dstWireRow >= WIRE_GRID_ROWS) {
            throw new IllegalArgumentException("No FM9 grid cable from row " + srcWireRow + " col " + srcCol
                    + " to row " + dstWireRow + " col " + dstCol
                    + " (rows 0.." + (WIRE_GRID_ROWS - 1) + ", from one column to the next)");
        }
        int srcIdx = srcCol * WIRE_GRID_ROWS + srcWireRow;
        int dstIdx = dstCol * WIRE_GRID_ROWS + dstWireRow;
        int c0 = (srcIdx >>> 1) & 0x7F;
        int c1 = ((dstIdx >>> 2) | ((srcIdx & 1) << 6)) & 0x7F;
        int c2 = ((dstIdx & 3) << 5) & 0x7F;
        int flag = connect ? 0x01 : 0x02;
        return frame(FN_MULTI, SUB_GRID_CABLE, 0x00, 0x00, 0x00, 0x00, 0x00, flag,
                0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, c0, c1, c2);
    }

    /** A value that is out of range must be refused here: masking it would address a different cell. */
    private static void requireGridCellIndex(int cellIndex) {
        if (cellIndex < 0 || cellIndex >= WIRE_GRID_ROWS * WIRE_GRID_COLS) {
            throw new IllegalArgumentException("FM9 grid cell index out of range (0.."
                    + (WIRE_GRID_ROWS * WIRE_GRID_COLS - 1) + "): " + cellIndex);
        }
    }

    /** {@code fn = 0x01, sub = 0x10, 0x00} — Passive parameter value + display-text read. */
    public static byte[] buildDisplayRead(int effectId, int pid) {
        int[] blk = pack14(effectId);
        int[] prm = pack14(pid);
        return frame(FN_MULTI, SUB_DISPLAY_READ, 0x00, blk[0], blk[1], prm[0], prm[1]);
    }

    /**
     * {@code fn = 0x01, sub = 0x37, 0x00} — Read-only live hardware DSP CPU % query.
     * Empirically verified on FM9 FW 13.00: returns a 23-byte frame carrying IEEE-754 {@code float32}
     * CPU percentage at bytes {@code 12..16}.
     */
    public static byte[] buildCpuRead() {
        return frame(FN_MULTI, SUB_CPU_READ, 0x00,
                0x00, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00);
    }

    /** Parses the 23-byte {@code 0x01 0x37} live hardware DSP CPU % reply (IEEE-754 float32). */
    public static double parseCpuRead(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || functionByte(full) != FN_MULTI
                || subFunctionByte(full) != SUB_CPU_READ || full.length < 19) {
            throw new IllegalArgumentException("Invalid 0x01 0x37 CPU reply (len=" + full.length + ")");
        }
        float cpu = decodeFloat32Septets(full[12], full[13], full[14], full[15], full[16]);
        if (!Float.isFinite(cpu) || cpu < 0.0f || cpu > 100.0f) {
            throw new IllegalArgumentException("Out-of-range FM9 CPU readout: " + cpu);
        }
        return cpu;
    }

    /** {@code fn = 0x01, sub = 0x52, 0x00} — Continuous normalized {@code [0.0..1.0]} parameter SET. */
    public static byte[] buildContinuousSet(int effectId, int pid, float normalized0To1) {
        float clamped = Math.clamp(normalized0To1, 0.0f, 1.0f);
        return buildRawSet(SUB_SET_CONT, effectId, pid, clamped);
    }

    /**
     * Hardware-verified discrete ordinal SET ({@code ADR-3.3}):
     * <ul>
     *   <li>When {@code ordinal > 0}: sends {@code sub = 0x09} with {@code float32(ordinal)}.</li>
     *   <li><b>CRITICAL HARDWARE QUIRK — When {@code ordinal == 0}:</b> {@code sub = 0x09} with
     *       {@code 0.0f} is the FM9's zeroed GET query no-op! Must send {@code sub = 0x52} with
     *       {@code 0.0f} ({@code wire16 = 0})!</li>
     * </ul>
     */
    public static byte[] buildDiscreteOrdinalSet(int effectId, int pid, int ordinal) {
        if (ordinal < 0) {
            throw new IllegalArgumentException("Discrete ordinal cannot be negative: " + ordinal);
        }
        if (ordinal == 0) {
            return buildRawSet(SUB_SET_CONT, effectId, pid, 0.0f);
        }
        return buildRawSet(SUB_SET_DISCRETE, effectId, pid, (float) ordinal);
    }

    /** Low-level parameter SET frame builder for {@code sub = 0x09} or {@code sub = 0x52}. */
    public static byte[] buildRawSet(int sub, int effectId, int pid, float wireValue) {
        if (sub != SUB_SET_DISCRETE && sub != SUB_SET_CONT) {
            throw new IllegalArgumentException("SET sub must be 0x09 or 0x52, got 0x" + Integer.toHexString(sub));
        }
        int[] blk = pack14(effectId);
        int[] prm = pack14(pid);
        int[] flt = encodeFloat32Septets(wireValue);
        return frame(FN_MULTI, sub, 0x00, blk[0], blk[1], prm[0], prm[1],
                flt[0], flt[1], flt[2], flt[3], flt[4], 0x00, 0x00, 0x00, 0x00);
    }

    // ------------------------------------------------------------------
    // Incoming Reply Parsers
    // ------------------------------------------------------------------

    public static int functionByte(byte[] raw) {
        byte[] full = fromTransport(raw);
        return full.length >= 6 ? (full[5] & 0xFF) : -1;
    }

    public static int subFunctionByte(byte[] raw) {
        byte[] full = fromTransport(raw);
        return (full.length >= 7 && (full[5] & 0xFF) == FN_MULTI) ? (full[6] & 0xFF) : -1;
    }

    public static String parseFirmwareVersion(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_FIRMWARE || full.length < 10) {
            throw new IllegalArgumentException("Invalid 0x08 firmware reply");
        }
        int major = full[6] & 0x7F;
        int minor = full[7] & 0x7F;
        return String.format(Locale.ROOT, "%d.%02d", major, minor);
    }

    public static int parseScene(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_SCENE || full.length < 9) {
            throw new IllegalArgumentException("Invalid 0x0C scene reply");
        }
        return full[6] & 0x7F;
    }

    public static PresetInfo parsePresetInfo(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_PRESET_NAME || full.length < 10) {
            throw new IllegalArgumentException("Invalid 0x0D preset reply");
        }
        int num = unpack14(full[6], full[7]);
        String name = decodePlainAscii(full, 8, full.length - 2);
        return new PresetInfo(num, name);
    }

    public static SceneNameInfo parseSceneName(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_SCENE_NAME || full.length < 9) {
            throw new IllegalArgumentException("Invalid 0x0E scene-name reply");
        }
        int scene = full[6] & 0x7F;
        String name = decodePlainAscii(full, 7, full.length - 2);
        return new SceneNameInfo(scene, name);
    }

    public static int parseTempo(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_TEMPO || full.length < 10) {
            throw new IllegalArgumentException("Invalid 0x14 tempo reply");
        }
        return unpack14(full[6], full[7]);
    }

    public static List<StatusRow> parseStatusDump(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_STATUS_DUMP) {
            throw new IllegalArgumentException("Invalid 0x13 status dump reply");
        }
        List<StatusRow> out = new ArrayList<>();
        int end = full.length - 2;
        for (int i = 6; i + 3 <= end; i += 3) {
            int eid = unpack14(full[i], full[i + 1]);
            int state = full[i + 2] & 0x7F;
            boolean bypassed = (state & 0x01) != 0;
            int channel = (state >>> 1) & 0x07;
            int chCount = (state >>> 4) & 0x07;
            out.add(new StatusRow(eid, bypassed, channel, Math.max(1, chCount)));
        }
        return List.copyOf(out);
    }

    /**
     * Parses a {@code 0x1F} whole-block dump burst ({@code 0x74} ready + N × {@code 0x75}
     * 3-septet uint16 data frames + {@code 0x76} end).
     */
    public static BulkDumpResult parseBulkDump(List<byte[]> frames) {
        int effectId = -1;
        int declaredWords = -1;
        boolean sawReady = false;
        boolean sawEnd = false;
        List<Integer> words = new ArrayList<>(256);

        for (byte[] f : frames) {
            byte[] full = fromTransport(f);
            if (!isFractalFm9(full)) {
                continue;
            }
            int fn = full[5] & 0xFF;
            if (fn == FN_DUMP_READY && full.length >= 12) {
                sawReady = true;
                effectId = unpack14(full[6], full[7]);
                declaredWords = unpack14(full[8], full[9]);
            } else if (fn == FN_DUMP_DATA && full.length >= 10) {
                int wordCount = unpack14(full[6], full[7]);
                int pos = 8;
                int limit = Math.min(full.length - 2, pos + wordCount * 3);
                while (pos + 3 <= limit) {
                    int w = (full[pos] & 0x7F)
                            | ((full[pos + 1] & 0x7F) << 7)
                            | ((full[pos + 2] & 0x7F) << 14);
                    words.add(w);
                    pos += 3;
                }
            } else if (fn == FN_DUMP_END) {
                sawEnd = true;
            }
        }
        int[] arr = words.stream().mapToInt(Integer::intValue).toArray();
        boolean complete = sawReady && sawEnd && (declaredWords < 0 || arr.length == declaredWords);
        return new BulkDumpResult(effectId, declaredWords, arr, complete);
    }

    /**
     * Parses the hardware status flag from a 23-byte {@code 0x01 0x30} (select), {@code 0x01 0x32}
     * (place/clear), or {@code 0x01 0x35} (cable) ACK reply.
     *
     * <p>Empirically verified on FM9 FW 13.00: the status code sits at byte index {@code 17}
     * ({@code 0x00} = success, {@code 0x02} = refused/already on grid/occupied,
     * {@code 0x05} = malformed select, {@code 0x06} = cable endpoint empty). Returns {@code -1}
     * if {@code raw} is not a valid reply for {@code expectedSub}.
     */
    public static int parseGridAckStatus(byte[] raw, int expectedSub) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || subFunctionByte(full) != expectedSub) {
            return -1;
        }
        if (full.length >= GRID_CMD_FRAME_LENGTH) {
            return full[GRID_ACK_STATUS_OFFSET] & 0x7F;
        }
        // Legacy compact synthetic ACK fallback for older test fixtures
        if (expectedSub == SUB_GRID_PLACE && full.length >= 12) {
            return full[10] & 0x7F;
        }
        return -1;
    }

    /** Decodes an outgoing {@code 0x01 0x35} routing cable frame back into coordinates and connect/disconnect flag. */
    public static CableCommand parseGridCableCommand(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || subFunctionByte(full) != SUB_GRID_CABLE || full.length < 26) {
            throw new IllegalArgumentException("Invalid 0x01 0x35 cable frame (len=" + full.length + ")");
        }
        int flag = full[12] & 0x7F;
        boolean connect = flag == 0x01;
        if (flag != 0x01 && flag != 0x02) {
            throw new IllegalArgumentException("Invalid 0x01 0x35 cable flag: 0x" + Integer.toHexString(flag));
        }
        int c0 = full[21] & 0x7F;
        int c1 = full[22] & 0x7F;
        int c2 = full[23] & 0x7F;
        int srcIdx = (c0 << 1) | ((c1 >>> 6) & 1);
        int dstIdx = ((c1 & 0x3F) << 2) | ((c2 >>> 5) & 3);
        int srcCol = srcIdx / WIRE_GRID_ROWS;
        int srcWireRow = srcIdx % WIRE_GRID_ROWS;
        int dstCol = dstIdx / WIRE_GRID_ROWS;
        int dstWireRow = dstIdx % WIRE_GRID_ROWS;
        return new CableCommand(srcCol, srcWireRow, dstCol, dstWireRow, connect);
    }

    /**
     * Parses the 755-byte {@code 0x01 0x2E} routing grid blob into exact 32-bit cell words
     * across all 84 ({@code 6 × 14}) cells:
     * <ul>
     *   <li>{@code bits 16..31}: 16-bit {@code effectId} ({@code 0} when empty or shunt)</li>
     *   <li>{@code bit 10 (0x0400)}: {@code SHUNT} flag when {@code hi16 == 0}</li>
     *   <li>{@code bits 0..5 (0x003F)}: 6-bit incoming-cable bitmask from {@code col - 1}</li>
     * </ul>
     * The effect ID is taken exactly as the cell holds it. (An earlier decoder read only 7 bits and
     * guessed the rest from the status dump; with the full 16 bits that guess could only ever turn one
     * real block into another, e.g. Graphic EQ 1 (50) into Plex Delay 1 (178).)
     *
     * @param statusDump not used for decoding; kept so callers that have one need not change
     */
    public static List<RawGridCell> parseGridRead(byte[] raw, List<StatusRow> statusDump) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || subFunctionByte(full) != SUB_GRID_READ || full.length < GRID_REPLY_LENGTH) {
            throw new IllegalArgumentException("Invalid 0x01 0x2E grid reply (len=" + full.length + ")");
        }

        List<RawGridCell> cells = new ArrayList<>(WIRE_GRID_ROWS * WIRE_GRID_COLS);
        for (int row = 0; row < WIRE_GRID_ROWS; row++) {
            for (int col = 0; col < WIRE_GRID_COLS; col++) {
                int baseBit = -2580 - 192 * col - 32 * row;
                int w32 = 0;
                for (int k = 0; k < 32; k++) {
                    int streamBit = baseBit - 16 + k;
                    int byteIdx = Math.floorDiv(-streamBit + 6, 7);
                    int bitInByte = streamBit + 7 * byteIdx;
                    int bitVal = (full[byteIdx] >>> bitInByte) & 1;
                    w32 |= (bitVal << k);
                }

                int hi16 = (w32 >>> 16) & 0xFFFF;
                int inRowMask = w32 & 0x3F;
                boolean shunt = (hi16 == 0) && ((w32 & 0x0400) != 0);
                int resolvedId = 0;

                if (hi16 == 256 || isShuntEffectId(hi16)) {
                    shunt = true;
                } else if (hi16 >= 37) {
                    resolvedId = hi16;
                }
                cells.add(new RawGridCell(row, col, resolvedId, shunt, inRowMask));
            }
        }
        return List.copyOf(cells);
    }

    /**
     * Encodes a synthetic 755-byte {@code 0x01 0x2E} grid reply (exact inverse of
     * {@link #parseGridRead(byte[], List)}) writing full 32-bit cell words including
     * 16-bit {@code effectId}, shunt bit {@code 0x0400}, and 6-bit {@code inRowMask}.
     */
    public static byte[] encodeSyntheticGridReply(List<RawGridCell> cells) {
        int[] payload = new int[GRID_REPLY_LENGTH - 7]; // 5 header + payload + 2 trailer = 755
        payload[0] = FN_MULTI;
        payload[1] = SUB_GRID_READ;
        payload[2] = 0x00;

        for (RawGridCell c : cells) {
            if (c.wireRow() < 0 || c.wireRow() >= WIRE_GRID_ROWS
                    || c.col() < 0 || c.col() >= WIRE_GRID_COLS) {
                continue;
            }
            int hi16 = c.shunt() ? 0 : (c.effectId() & 0xFFFF);
            int w32 = (hi16 << 16) | (c.shunt() ? 0x0400 : 0) | (c.inRowMask() & 0x3F);
            if (w32 == 0) {
                continue;
            }
            int baseBit = -2580 - 192 * c.col() - 32 * c.wireRow();
            for (int k = 0; k < 32; k++) {
                if (((w32 >>> k) & 1) == 0) {
                    continue;
                }
                int streamBit = baseBit - 16 + k;
                int byteIdx = Math.floorDiv(-streamBit + 6, 7);
                int bitInByte = streamBit + 7 * byteIdx;
                int pIdx = byteIdx - 5;
                if (pIdx >= 3 && pIdx < payload.length) {
                    payload[pIdx] |= (1 << bitInByte);
                }
            }
        }
        return frame(payload);
    }

    /** Encodes a {@code 0x74/0x75/0x76} bulk dump reply burst (used by {@link SimFm9MidiTransport}). */
    public static List<byte[]> encodeBulkDumpBurst(int effectId, int[] words) {
        List<byte[]> burst = new ArrayList<>();
        int[] blk = pack14(effectId);
        int[] total = pack14(words.length);
        burst.add(frame(FN_DUMP_READY, blk[0], blk[1], total[0], total[1]));

        int chunkSize = 256;
        for (int offset = 0; offset < words.length; offset += chunkSize) {
            int count = Math.min(chunkSize, words.length - offset);
            int[] c14 = pack14(count);
            int[] dataPayload = new int[3 + count * 3];
            dataPayload[0] = FN_DUMP_DATA;
            dataPayload[1] = c14[0];
            dataPayload[2] = c14[1];
            int p = 3;
            for (int i = 0; i < count; i++) {
                int w = words[offset + i] & 0xFFFF;
                dataPayload[p++] = w & 0x7F;
                dataPayload[p++] = (w >>> 7) & 0x7F;
                dataPayload[p++] = (w >>> 14) & 0x7F;
            }
            burst.add(frame(dataPayload));
        }
        burst.add(frame(FN_DUMP_END));
        return List.copyOf(burst);
    }

    public static DisplayReadReply parseDisplayRead(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || subFunctionByte(full) != SUB_DISPLAY_READ || full.length < 19) {
            throw new IllegalArgumentException("Invalid 0x01 0x10 display read reply");
        }
        float val = decodeFloat32Septets(full[12], full[13], full[14], full[15], full[16]);
        String txt = "";
        if (full.length > 23) {
            txt = decodeText7(full, 21, full.length - 2);
            int declared = unpack14(full[19], full[20]);
            if (declared > 0 && declared <= txt.length()) {
                txt = txt.substring(0, declared);
            }
        }
        return new DisplayReadReply(val, txt);
    }

    public static NakReply parseNak(byte[] raw) {
        byte[] full = fromTransport(raw);
        if (!isFractalFm9(full) || (full[5] & 0xFF) != FN_NAK || full.length < 10) {
            throw new IllegalArgumentException("Invalid 0x64 NAK frame");
        }
        return new NakReply(full[6] & 0x7F, full[7] & 0x7F);
    }

    public static String hex(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length * 3);
        for (int i = 0; i < raw.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format(Locale.ROOT, "%02X", raw[i] & 0xFF));
        }
        return sb.toString();
    }
}
