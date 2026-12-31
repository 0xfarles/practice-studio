package com.studio.fm9.sysex;

import java.util.Optional;
import java.util.Set;

/**
 * Mandatory outgoing SysEx safety gate ({@code ADR-3.4}).
 *
 * <p>Every frame sent to {@link Fm9MidiTransport} passes through {@link #assertSafe(byte[])}.
 * Structurally blocks flash writes, USB-wedging commands, and autosaved global mutations:
 * <ul>
 *   <li>{@code fn = 0x01, sub = 0x26} — {@code STORE} to flash (volatile edit buffer only!).</li>
 *   <li>{@code fn = 0x19} — User-cab read (disconnects FM9 USB-MIDI on FW 12/13 requiring power cycle!).</li>
 *   <li>Any write ({@code 0x01 0x09}, {@code 0x01 0x52}, {@code 0x0A}, {@code 0x0B}) targeting
 *       {@code GLOBAL} ({@code effectId = 1}).</li>
 *   <li>Dangerous internal {@code fn = 0x01} subcommands ({@code 0x02}, {@code 0x03}, {@code 0x0A},
 *       {@code 0x0B}, {@code 0x0C}, {@code 0x0D}, {@code 0x0E}).</li>
 * </ul>
 */
public final class Fm9WireGuard {

    public static final int GLOBAL_EFFECT_ID = 1;

    private static final Set<Integer> ALLOWED_TOP_FUNCTIONS = Set.of(
            Fm9SysexProtocol.FN_MULTI,         // 0x01 (subcommand checked below)
            Fm9SysexProtocol.FN_FIRMWARE,      // 0x08
            Fm9SysexProtocol.FN_BYPASS,        // 0x0A (top-level 3rd-party MIDI bypass)
            Fm9SysexProtocol.FN_CHANNEL,       // 0x0B (top-level 3rd-party MIDI channel)
            Fm9SysexProtocol.FN_SCENE,         // 0x0C
            Fm9SysexProtocol.FN_PRESET_NAME,   // 0x0D
            Fm9SysexProtocol.FN_SCENE_NAME,    // 0x0E
            Fm9SysexProtocol.FN_STATUS_DUMP,   // 0x13
            Fm9SysexProtocol.FN_TEMPO,         // 0x14
            Fm9SysexProtocol.FN_BULK_READ      // 0x1F
    );

    private static final Set<Integer> ALLOWED_FN01_SUBS = Set.of(
            Fm9SysexProtocol.SUB_SET_DISCRETE, // 0x09
            Fm9SysexProtocol.SUB_DISPLAY_READ, // 0x10
            Fm9SysexProtocol.SUB_GRID_READ,    // 0x2E
            Fm9SysexProtocol.SUB_GRID_SELECT,  // 0x30
            Fm9SysexProtocol.SUB_GRID_PLACE,   // 0x32
            Fm9SysexProtocol.SUB_GRID_CABLE,   // 0x35
            Fm9SysexProtocol.SUB_CPU_READ,     // 0x37 (strictly zero-payload read-only CPU query)
            Fm9SysexProtocol.SUB_SET_CONT      // 0x52
    );

    public static final class Fm9WireGuardException extends SecurityException {
        public Fm9WireGuardException(String reason) {
            super(reason);
        }
    }

    private Fm9WireGuard() {
    }

    /** Asserts that an outgoing SysEx frame is safe to transmit, throwing if refused. */
    public static void assertSafe(byte[] rawFrame) {
        checkRefusal(rawFrame).ifPresent(reason -> {
            throw new Fm9WireGuardException("Fm9WireGuard refused outgoing SysEx: " + reason);
        });
    }

    /** Returns {@link Optional#empty()} if safe, or a human-readable refusal reason. */
    public static Optional<String> checkRefusal(byte[] rawFrame) {
        if (rawFrame == null || rawFrame.length < 8) {
            return Optional.of("malformed frame (length < 8)");
        }
        byte[] full = Fm9SysexProtocol.fromTransport(rawFrame);
        if ((full[0] & 0xFF) != 0xF0 || (full[full.length - 1] & 0xFF) != 0xF7) {
            return Optional.of("missing F0/F7 SysEx framing");
        }
        if (!Fm9SysexProtocol.isFractalFm9(full)) {
            return Optional.of("not a Fractal FM9 (00 01 74 12) SysEx frame");
        }
        if (!Fm9SysexProtocol.verifyChecksum(full)) {
            return Optional.of("invalid Fractal XOR checksum");
        }
        for (int i = 1; i < full.length - 1; i++) {
            if ((full[i] & 0x80) != 0) {
                return Optional.of("non-7-bit data byte inside SysEx body at index " + i);
            }
        }

        int fn = full[5] & 0xFF;
        if (fn == 0x19) {
            return Optional.of("fn 0x19 (user-cab read) is HARD-BLOCKED: disconnects FM9 USB-MIDI on FW 12/13");
        }
        if (!ALLOWED_TOP_FUNCTIONS.contains(fn)) {
            return Optional.of(String.format("top-level function 0x%02X is not on the allowlist", fn));
        }

        if (fn == Fm9SysexProtocol.FN_BYPASS || fn == Fm9SysexProtocol.FN_CHANNEL) {
            if (full.length < 11) {
                return Optional.of("malformed bypass/channel frame");
            }
            int effectId = Fm9SysexProtocol.unpack14(full[6], full[7]);
            if (effectId == GLOBAL_EFFECT_ID) {
                return Optional.of("writes to GLOBAL (effectId=1) are HARD-BLOCKED");
            }
            return Optional.empty();
        }

        if (fn == Fm9SysexProtocol.FN_MULTI) {
            if (full.length < 9) {
                return Optional.of("truncated fn 0x01 multiplexed frame");
            }
            int sub = full[6] & 0xFF;
            if (sub == 0x26) {
                return Optional.of("fn 0x01 sub 0x26 (PRESET STORE TO FLASH) is HARD-BLOCKED: edit buffer only");
            }
            if (sub == 0x19) {
                return Optional.of("fn 0x01 sub 0x19 is blocked (use 0x1F bulk_read or 0x01 0x10 passive read)");
            }
            if (sub == 0x0A || sub == 0x0B) {
                return Optional.of(String.format("fn 0x01 sub 0x%02X mutates parameter step on read; blocked", sub));
            }
            if (sub == 0x0E) {
                return Optional.of("fn 0x01 sub 0x0E flips preset EDITED flag on read; blocked");
            }
            if (sub == 0x02 || sub == 0x03 || sub == 0x0C || sub == 0x0D) {
                return Optional.of(String.format("fn 0x01 sub 0x%02X corrupts live block state; blocked", sub));
            }
            if (!ALLOWED_FN01_SUBS.contains(sub)) {
                return Optional.of(String.format("fn 0x01 sub 0x%02X is not on the allowlist", sub));
            }

            if (sub == Fm9SysexProtocol.SUB_SET_CONT || sub == Fm9SysexProtocol.SUB_SET_DISCRETE) {
                if (full.length < 23) {
                    return Optional.of("truncated parameter SET frame");
                }
                int effectId = Fm9SysexProtocol.unpack14(full[8], full[9]);
                if (effectId == GLOBAL_EFFECT_ID) {
                    return Optional.of("parameter SET to GLOBAL (effectId=1) is HARD-BLOCKED (autosaved, no undo)");
                }
            }
            if (sub == Fm9SysexProtocol.SUB_GRID_PLACE) {
                if (full.length < Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH) {
                    return Optional.of("truncated grid-place frame (expected 23 bytes, got " + full.length + ")");
                }
                int effectId = Fm9SysexProtocol.unpack14(full[8], full[9]);
                if (effectId == GLOBAL_EFFECT_ID) {
                    return Optional.of("cannot place GLOBAL (effectId=1) on routing grid");
                }
                if (effectId > Fm9SysexProtocol.SHUNT_EFFECT_ID_BASE) {
                    return Optional.of("effectId " + effectId
                            + " exceeds FM9 ID_SHUNT (1024); values 1061..1087 place unintended blocks on FW 13.00");
                }
                int cell = Fm9SysexProtocol.unpack14(full[12], full[13]);
                if (cell >= Fm9SysexProtocol.WIRE_GRID_ROWS * Fm9SysexProtocol.WIRE_GRID_COLS) {
                    return Optional.of("grid cell index " + cell + " is outside the 6x14 routing grid");
                }
            }
            if (sub == Fm9SysexProtocol.SUB_GRID_SELECT) {
                if (full.length < Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH) {
                    return Optional.of("truncated grid-select frame (expected 23 bytes, got " + full.length + ")");
                }
                int cell = Fm9SysexProtocol.decodeUint32Septets(
                        full[12], full[13], full[14], full[15], full[16]);
                if (cell < 0 || cell >= Fm9SysexProtocol.WIRE_GRID_ROWS * Fm9SysexProtocol.WIRE_GRID_COLS) {
                    return Optional.of("grid cell index " + cell + " is outside the 6x14 routing grid");
                }
            }
            if (sub == Fm9SysexProtocol.SUB_GRID_CABLE) {
                try {
                    Fm9SysexProtocol.CableCommand cable = Fm9SysexProtocol.parseGridCableCommand(full);
                    if (cable.dstCol() >= Fm9SysexProtocol.WIRE_GRID_COLS || cable.dstCol() != cable.srcCol() + 1) {
                        return Optional.of("grid cable does not run from one column to the next inside the 6x14 grid");
                    }
                } catch (IllegalArgumentException e) {
                    return Optional.of("malformed grid cable frame");
                }
            }
            if (sub == Fm9SysexProtocol.SUB_CPU_READ) {
                if (full.length != Fm9SysexProtocol.GRID_CMD_FRAME_LENGTH) {
                    return Optional.of("0x01 0x37 CPU read must be 23 bytes (got " + full.length + ")");
                }
                for (int i = 7; i <= 20; i++) {
                    if ((full[i] & 0x7F) != 0) {
                        return Optional.of("0x01 0x37 CPU read must carry zero-filled payload");
                    }
                }
            }
        }
        return Optional.empty();
    }
}
