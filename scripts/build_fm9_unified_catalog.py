#!/usr/bin/env python3
"""First-party offline FW 13.00 unified catalog compiler for studio-fm9.

Fuses four local first-party sources on macOS with zero external sidecar dependencies:
  A. ~/Library/Application Support/Fractal Audio/FM9-Edit/effectDefinitions_12_13p0.cache
     (50 sections, 2,648 records, 0 anomalies, wire-order enum options, taper kinds, cab banks)
  B. /Applications/FM9-Edit.app/Contents/MacOS/FM9-Edit
     (ARM64 Mach-O <IIQ parameter descriptor blocks [2,103 descriptors] + ID_NULL..ID_SHUNT effectId table)
  C. /Users/farles/git/javabot/javabot-fractal/inventory/fm9/
     (tabs/vectors/*.json, tabs/records/*.json, census/*.json, wire/*.json, menu/*.json, <Block>.json)
  D. /Users/farles/git/javabot/javabot-fractal/blockdocs/fm9/*.xml
     (118 XML files, 894 <parameter> nodes, 782 enum <value> nodes, <overview>, <protip>)
Plus first-party curated Amp circuit topologies (fm9_amp_topologies.json).
"""

from __future__ import annotations

import argparse
import glob
import json
import os
import re
import struct
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any

DEFAULT_CACHE = os.path.expanduser(
    "~/Library/Application Support/Fractal Audio/FM9-Edit/effectDefinitions_12_13p0.cache"
)
DEFAULT_FM9_EDIT = "/Applications/FM9-Edit.app/Contents/MacOS/FM9-Edit"
DEFAULT_JAVABOT = "/Users/farles/git/javabot"

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_TOPOLOGIES = (
    REPO_ROOT
    / "studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_amp_topologies.json"
)
DEFAULT_STUDIO_BLOCKDOCS = REPO_ROOT / "studio-fm9/blockdocs"
DEFAULT_OUTPUT = (
    REPO_ROOT
    / "studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_fw13_unified_catalog.json"
)

ENUM_KIND_LOW = 0x10
CONT_TRAILER = 10
ENUM_TRAILER = 6
TERMINATORS = tuple(range(0xFFF0, 0x10000))
PID_MAX = 0x3FFF

# Empirically census-pinned log-taper kind codes (KINDS.json)
LOG_KINDS = {
    65, 66, 67, 68,
    576, 577, 578, 579,
    835,
    1089, 1090, 1091,
    1345,
    2113,
    3138,
}

# Unit hints derived from cache kind high-bytes / census laws
KIND_UNIT_HINTS = {
    305: "dB", 306: "dB", 353: "dB", 354: "dB", 385: "dB",
    560: "Hz", 576: "Hz", 577: "Hz", 578: "Hz", 579: "Hz", 835: "Hz",
    1072: "ms", 1073: "ms", 1074: "ms", 1075: "ms",
    1089: "ms", 1090: "ms", 1091: "ms",
    1329: "%", 1330: "%", 1345: "%", 1392: "%", 1393: "%",
    1585: "deg",
    2113: "pF",
}

# Canonical 38 playable/controllable FM9 blocks:
# (section_id, macho_prefix, canonical_family, inv_name, grid_label, id_prefix, fm9_max_instances, extra_aliases, type_pids)
BLOCK_DEFS = [
    (10, "DISTORT",     "AMP",         "Amp",           "Amp",     "ID_DISTORT",     2, ["AMP1", "AMP2", "DISTORT", "AMPLIFIER"], [10]),
    (11, "CABINET",     "CAB",         "Cab",           "Cab",     "ID_CAB",         2, ["CAB1", "CAB2", "CABINET"], [31]),
    (25, "FUZZ",        "DRIVE",       "Drive",         "Drv",     "ID_FUZZ",        3, ["FUZZ", "DRV", "DRIVE1", "DRIVE2", "DRIVE3"], [0]),
    (13, "DELAY",       "DELAY",       "Delay",         "Dly",     "ID_DELAY",       2, ["DLY", "DELAY1", "DELAY2"], [10, 11]),
    (12, "REVERB",      "REVERB",      "Reverb",        "Rev",     "ID_REVERB",      2, ["REV", "REVERB1", "REVERB2"], [10]),
    (14, "MULTITAP",    "MULTITAP",    "MultiTap",      "MultDly", "ID_MULTITAP",    2, ["MULTDLY", "MULTIDELAY", "MULTI-DELAY", "MULTITAP1", "MULTITAP2"], [114, 0]),
    (15, "PLEX",        "PLEX",        "PlexDelay",     "PlexDly", "ID_PLEX",        2, ["PLEXDELAY", "PLEXDLY", "PLEX1", "PLEX2"], [90, 0]),
    (7,  "COMP",        "COMP",        "Compressor",    "Comp",    "ID_COMP",        2, ["COMPRESSOR", "COMP1", "COMP2"], [12]),
    (16, "CHORUS",      "CHORUS",      "Chorus",        "Cho",     "ID_CHORUS",      2, ["CHO", "CHORUS1", "CHORUS2"], [0]),
    (17, "FLANGER",     "FLANGER",     "Flanger",       "Flg",     "ID_FLANGER",     2, ["FLG", "FLANGER1", "FLANGER2"], [0]),
    (19, "PHASER",      "PHASER",      "Phaser",        "Pha",     "ID_PHASER",      2, ["PHA", "PHASER1", "PHASER2"], [0]),
    (18, "ROTARY",      "ROTARY",      "Rotary",        "Rot",     "ID_ROTARY",      2, ["ROT", "ROTARY1", "ROTARY2"], []),
    (20, "WAH",         "WAH",         "Wah",           "Wah",     "ID_WAH",         2, ["WAHWAH", "WAH1", "WAH2"], [0]),
    (21, "FORMANT",     "FORMANT",     "Formant",       "Frm",     "ID_FORMANT",     2, ["FRM", "FORMANT1"], []),
    (22, "TREMOLO",     "TREMOLO",     "Tremolo",       "Trem",    "ID_TREMOLO",     2, ["TREM", "TREMPAN", "TREMOLO1", "TREMOLO2"], [0]),
    (23, "PITCH",       "PITCH",       "Pitch",         "Pit",     "ID_PITCH",       2, ["PIT", "PITCH1", "PITCH2"], [0]),
    (24, "FILTER",      "FILTER",      "Filter",        "Fil",     "ID_FILTER",      4, ["FIL", "FILTER1", "FILTER2", "FILTER3", "FILTER4"], [0]),
    (8,  "GEQ",         "GEQ",         "GEQ",           "GEQ",     "ID_GRAPHEQ",     4, ["GRAPHEQ", "GRAPHICEQ", "GEQ1", "GEQ2"], [15]),
    (9,  "PEQ",         "PEQ",         "PEQ",           "PEQ",     "ID_PARAEQ",      4, ["PARAEQ", "PARAMETRICEQ", "PEQ1", "PEQ2"], []),
    (26, "ENHANCER",    "ENHANCER",    "Enhancer",      "Enh",     "ID_ENHANCER",    2, ["ENH", "ENHANCER1"], [6]),
    (28, "MIXER",       "MIXER",       "Mixer",         "Mix",     "ID_MIXER",       4, ["MIX", "MIXER1", "MIXER2"], []),
    (29, "FDBKSEND",    "FBSEND",      "Send",          "Send",    "ID_FBSEND",      2, ["FDBKSEND", "SEND", "FBSEND1", "SEND1"], []),
    (30, "FDBKRET",     "FBRETURN",    "Return",        "Rtn",     "ID_FBRETURN",    2, ["FDBKRET", "RETURN", "RTN", "FBRETURN1", "RETURN1"], []),
    (31, "SYNTH",       "SYNTH",       "Synth",         "Syn",     "ID_SYNTH",       2, ["SYN", "SYNTH1"], []),
    (33, "MEGATAP",     "MEGATAP",     "Megatap",       "Mega",    "ID_MEGATAP",     2, ["MEGA", "MEGATAP1"], [28]),
    (34, "CROSSOVER",   "CROSSOVER",   "Crossover",     "Xvr",     "ID_CROSSOVER",   2, ["XVR", "XOVER", "CROSSOVER1"], []),
    (35, "GATE",        "GATE",        "Gate",          "Gate",    "ID_GATE",        4, ["GATEEXP", "GATE1", "GATE2"], [14]),
    (36, "RINGMOD",     "RINGMOD",     "RingMod",       "Ring",    "ID_RINGMOD",     1, ["RING", "RINGMOD1"], [10]),
    (37, "MULTICOMP",   "MULTICOMP",   "MultibandComp", "MBC",     "ID_MULTICOMP",   2, ["MULTIBAND", "MULTIBANDCOMP", "MBC", "MULTICOMP1"], []),
    (38, "TENTAP",      "TENTAP",      "TenTap",        "TenTap",  "ID_TENTAP",      2, ["TENTAP1"], [0]),
    (39, "RESONATOR",   "RESONATOR",   "Resonator",     "Reso",    "ID_RESONATOR",   2, ["RESO", "RESONATOR1"], [0]),
    (40, "VOLUME",      "VOLPAN",      "VolPan",        "Vol",     "ID_VOLUME",      4, ["VOLUME", "VOL", "VOLPAN1", "VOLUME1"], [9]),
    (41, "INPUT",       "INPUT",       "Input",         "In",      "ID_INPUT",       4, ["IN", "INPUT1", "INPUT2", "INPUT3", "INPUT4", "IN1", "IN2", "IN3", "IN4"], [7]),
    (46, "OUTPUT",      "OUTPUT",      "Output",        "Out",     "ID_OUTPUT",      3, ["OUT", "OUTPUT1", "OUTPUT2", "OUTPUT3", "OUT1", "OUT2", "OUT3"], []),
    (50, "LOOPER",      "LOOPER",      "Looper",        "Lpr",     "ID_LOOPER",      1, ["LPR", "LOOPER1"], []),
    (54, "MULTIPLEXER", "MUX",         "Multiplexer",   "Mux",     "ID_MULTIPLEXER", 2, ["MULTIPLEXER", "MUX1", "MUX2"], []),
    (60, "NAMPLAYER",   "NAMPLAYER",   "NamPlayer",     "NAM",     "ID_NAMPLAYER",   2, ["NAM", "NAMPLAYER1", "NAMPLAYER2"], []),
    (2,  "CONTROLLERS", "CONTROLLERS", "Controllers",   "Ctrl",    "ID_CONTROL",     1, ["CONTROL", "CTRL"], []),
]

# Universal right-column Master Settings / always-visible parameters per block
UNIVERSAL_SUFFIXES = {
    "MIX", "LEVEL", "PAN", "BALANCE", "BYPASS", "BYPASSMODE", "SCENEIGNORE",
    "INGAIN", "INPUTGAIN", "INPUTSELECT", "INPUTSEL", "KILLDRY",
    "GLOBALMIX", "TYPE", "MODEL", "BASETYPE", "PRESETS", "MODE",
}

SUBTYPE_SHORTHAND_ALIASES = {
    "COMP": {
        "Studio FF": "Classic VCA Compressor",
        "Studio FF Compressor": "Classic VCA Compressor",
        "Studio FB": "VCA Bus Compressor",
        "Studio FB Compressor": "VCA Bus Compressor",
        "Pedal": "JFET Pedal Compressor",
        "Pedal 1": "Dynami-Comp Classic",
        "Pedal 2": "JFET Pedal Compressor",
        "Pedal Compressor": "JFET Pedal Compressor",
        "Tube": "Vari-Mu Tube Compressor",
        "Optical": "Optical Compressor",
    },
    "AMP": {
        "USA IIC+": "USA MK IIC+",
        "USA IIC+ Deep": "USA MK IIC+ Deep",
        "USA IIC++": "USA MK IIC++",
        "AC-20": "AC-20 12AX7 Treble",
        "AC-20 Deluxe": "AC-20 12AX7 Treble",
        "Deluxe Verb": "Deluxe Verb Vibrato",
        "Double Verb": "Double Verb Vibrato",
        "59 Bassguy": "59 Bassguy Bright",
        "1959SLP": "1959SLP Treble",
    },
    "MULTITAP": {
        "Diffusor": "Quad Diffusor",
    },
}


# ---------------------------------------------------------------------------
# Asset A: Pure-Python FW 13.00 effectDefinitions cache decoder
# ---------------------------------------------------------------------------

class _Cursor:
    def __init__(self, buf: bytes, off: int = 0) -> None:
        self.buf = buf
        self.off = off

    def u16(self) -> int:
        v = self.buf[self.off] | (self.buf[self.off + 1] << 8)
        self.off += 2
        return v

    def u32(self) -> int:
        v = struct.unpack_from("<I", self.buf, self.off)[0]
        self.off += 4
        return v

    def f32(self) -> float:
        v = struct.unpack_from("<f", self.buf, self.off)[0]
        self.off += 4
        return v

    def raw(self, n: int) -> bytes:
        b = self.buf[self.off : self.off + n]
        self.off += n
        return b

    def remaining(self) -> int:
        return len(self.buf) - self.off


def _finite(x: float) -> bool:
    return x == 0.0 or (x == x and 1e-9 <= abs(x) < 1e7)


def _parse_record(cur: _Cursor, expect_pid: int | tuple[int], allow_null: bool = False) -> dict[str, Any] | None:
    start = cur.off
    if cur.remaining() < 24:
        return None
    pid = cur.u16()
    kind = cur.u16()
    if pid > PID_MAX:
        cur.off = start
        return None
    ok = (pid == expect_pid) if isinstance(expect_pid, int) else (pid >= expect_pid[0])
    if not ok:
        cur.off = start
        return None
    cur.raw(2)
    body = cur.off

    def as_cont() -> dict[str, Any] | None:
        cur.off = body
        if cur.remaining() < 26:
            return None
        vals = [cur.f32() for _ in range(4)]
        trailer = cur.raw(CONT_TRAILER)
        degenerate = vals[1] <= vals[0] and vals[2] == 0 and vals[3] == 0
        framed = trailer[0:2] == b"\x00\x00" and trailer[8:10] == b"\x00\x00"
        if degenerate or not all(_finite(v) for v in vals) or vals[0] > vals[1] or not framed:
            return None
        aux = struct.unpack_from("<I", trailer, 4)[0]
        rec: dict[str, Any] = {
            "pid": pid, "kind": kind, "type": "cont",
            "min": vals[0], "max": vals[1], "scale": vals[2], "step": vals[3], "aux": aux,
        }
        if kind == 0:
            rec["hidden"] = True
        return rec

    def as_enum(allow_empty: bool) -> dict[str, Any] | None:
        cur.off = body
        floats = [cur.f32() for _ in range(4)]
        if not all(_finite(v) for v in floats) or cur.remaining() < 4:
            return None
        count = cur.u32()
        if not (0 if allow_empty else 1) <= count <= 2048:
            return None
        if count == 0 and all(v == 0.0 for v in floats):
            return None
        options: list[str] = []
        for _ in range(count):
            if cur.remaining() < 4:
                return None
            n = cur.u32()
            if not 0 <= n <= 64 or cur.remaining() < n:
                return None
            raw = cur.raw(n)
            if not all(0x20 <= c <= 0x7E for c in raw):
                return None
            options.append(raw.decode("ascii"))
        cur.raw(ENUM_TRAILER)
        if count and count != int(round(floats[1] - floats[0] + 1)):
            return None
        return {
            "pid": pid, "kind": kind, "type": "enum",
            "min": floats[0], "max": floats[1], "options": options,
        }

    def as_null() -> dict[str, Any] | None:
        cur.off = body
        if cur.remaining() < 26:
            return None
        vals = [cur.f32() for _ in range(4)]
        trailer = cur.raw(CONT_TRAILER)
        if all(v == 0.0 for v in vals) and trailer[0:2] == b"\x00\x00" and trailer[8:10] == b"\x00\x00":
            aux = struct.unpack_from("<I", trailer, 4)[0]
            return {"pid": pid, "kind": kind, "type": "null", "aux": aux}
        return None

    if (kind & 0xFF) == ENUM_KIND_LOW:
        rec = as_enum(True) or (as_null() if allow_null else None)
    else:
        rec = as_cont() or as_enum(False) or (as_null() if allow_null else None)
    if rec is None:
        cur.off = start
    return rec


def _walk_section(buf: bytes, off: int) -> dict[str, Any] | None:
    if off + 8 + 24 > len(buf):
        return None
    sec_id, declared = struct.unpack_from("<II", buf, off)
    if not (1 <= sec_id <= 0x3FF and 1 <= declared <= 4096):
        return None
    cur = _Cursor(buf, off + 8)
    first = _parse_record(cur, 0, allow_null=True) or _parse_record(cur, 1, allow_null=True)
    if first is None:
        return None
    records = [first]
    while len(records) < declared:
        rec = _parse_record(cur, (records[-1]["pid"] + 1,), allow_null=True)
        if rec is None:
            break
        records.append(rec)
    term = None
    if cur.off + 2 <= len(buf):
        t = struct.unpack_from("<H", buf, cur.off)[0]
        if t in TERMINATORS:
            term = t
    complete = (len(records) == declared) or (term is not None)
    if not complete and len(records) < 3:
        return None
    return {
        "start": off, "id": sec_id, "declared": declared,
        "records": records, "end": cur.off, "complete": complete, "terminator": term,
    }


def _try_bank(buf: bytes, pos: int, end: int) -> dict[str, Any] | None:
    if pos + 4 > end:
        return None
    count = struct.unpack_from("<I", buf, pos)[0]
    if not 2 <= count <= 4096:
        return None
    names: list[str] = []
    p = pos + 4
    for _ in range(count):
        if p + 4 > end:
            return None
        n = struct.unpack_from("<I", buf, p)[0]
        if not 1 <= n <= 64 or p + 4 + n > end:
            return None
        s = buf[p + 4 : p + 4 + n]
        if not all(0x20 <= c <= 0x7E for c in s):
            return None
        names.append(s.decode("ascii").rstrip())
        p += 4 + n
    return {"count": count, "names": names, "start": pos, "end": p}


def parse_effect_definitions_cache(path: str) -> tuple[dict[int, dict[str, Any]], list[dict[str, Any]]]:
    buf = Path(path).read_bytes()
    sections: list[dict[str, Any]] = []
    banks: list[dict[str, Any]] = []
    n = len(buf)
    pos = region_start = 0
    while pos < n - 32:
        sec = _walk_section(buf, pos)
        if sec is None:
            pos += 1
            continue
        if sections and pos > region_start:
            # Scan inter-section gap for count-prefixed string banks (amps, cabs)
            rp = region_start
            while rp < pos - 8:
                b = _try_bank(buf, rp, pos)
                if b:
                    b["after_section"] = sections[-1]["id"]
                    banks.append(b)
                    rp = b["end"]
                else:
                    rp += 1
        assert sec["complete"], f"Incomplete cache section {sec['id']} @0x{sec['start']:X}"
        sections.append(sec)
        pos = region_start = sec["end"]
    return {s["id"]: s for s in sections}, banks


# ---------------------------------------------------------------------------
# Asset B: Installed FM9-Edit.app ARM64 Mach-O <IIQ symbol & effectId tables
# ---------------------------------------------------------------------------

def _cstr_at(buf: bytes, off: int) -> str | None:
    if off <= 0 or off >= len(buf):
        return None
    end = buf.find(b"\x00", off)
    if end < 0 or end - off > 120:
        return None
    raw = buf[off:end]
    if raw and all(0x20 <= c <= 0x7E for c in raw):
        return raw.decode("ascii")
    return None


def parse_fm9_edit_macho(path: str) -> tuple[dict[str, dict[int, str]], dict[str, int]]:
    raw = Path(path).read_bytes()
    magic, nfat = struct.unpack_from(">II", raw, 0)
    if magic == 0xCAFEBABE:
        arm_slice = None
        for i in range(nfat):
            cpu, _sub, off, sz, _al = struct.unpack_from(">IIIII", raw, 8 + i * 20)
            if cpu == 0x0100000C:  # CPU_TYPE_ARM64
                arm_slice = raw[off : off + sz]
                break
        if arm_slice is None:
            raise RuntimeError("No ARM64 slice found in FM9-Edit universal binary")
    else:
        arm_slice = raw

    # Dynamically locate the <IIQ parameter descriptor table by finding 'DISTORT_TYPE' string pointer
    distort_str_off = arm_slice.find(b"\x00DISTORT_TYPE\x00")
    if distort_str_off < 0:
        raise RuntimeError("DISTORT_TYPE string not found in FM9-Edit binary")
    distort_str_off += 1

    distort_entry_off = -1
    # Scan DATA_CONST region (upper half of slice) for <IIQ (10, 0, ptr -> DISTORT_TYPE)
    scan_start = max(0, (len(arm_slice) // 2) & ~7)
    for off in range(scan_start, len(arm_slice) - 16, 8):
        pid, z, q = struct.unpack_from("<IIQ", arm_slice, off)
        if pid == 10 and z == 0 and (q & 0x07FFFFFF) == distort_str_off:
            distort_entry_off = off
            break
    if distort_entry_off < 0:
        raise RuntimeError("Could not locate <IIQ descriptor table in FM9-Edit ARM64 slice")

    # Walk backward to beginning of GLOBAL_ descriptor run
    table_start = distort_entry_off
    while table_start >= 16:
        pid, z, q = struct.unpack_from("<IIQ", arm_slice, table_start - 16)
        if pid == 0xFFFFFFFF and z == 0:
            table_start -= 16
            continue
        s = _cstr_at(arm_slice, q & 0x07FFFFFF) if z == 0 and pid <= 0xFFFF else None
        if s and re.match(r"^[A-Z0-9]+_[A-Z0-9_]+$", s):
            table_start -= 16
        else:
            break

    sym_by_prefix: dict[str, dict[int, str]] = {}
    pos = table_start
    while pos + 16 <= len(arm_slice):
        pid, z, q = struct.unpack_from("<IIQ", arm_slice, pos)
        if pid == 0xFFFFFFFF and z == 0:
            pos += 16
            continue
        s = _cstr_at(arm_slice, q & 0x07FFFFFF) if z == 0 and pid <= 0xFFFF else None
        if s and re.match(r"^[A-Z0-9]+_[A-Z0-9_]+$", s):
            pref = s.split("_", 1)[0]
            if pid <= PID_MAX:
                sym_by_prefix.setdefault(pref, {})[pid] = s
            pos += 16
        else:
            break

    # Dynamically locate ID_NULL..ID_SHUNT <IIQ effectId table right after descriptor blocks
    id_null_off = arm_slice.find(b"\x00ID_NULL\x00") + 1
    effect_ids: dict[str, int] = {}
    for off in range(pos, min(len(arm_slice) - 16, pos + 32768), 8):
        val, z, q = struct.unpack_from("<IIQ", arm_slice, off)
        if val == 0 and z == 0 and (q & 0x07FFFFFF) == id_null_off:
            p2 = off
            while p2 + 16 <= len(arm_slice):
                v2, z2, q2 = struct.unpack_from("<IIQ", arm_slice, p2)
                s2 = _cstr_at(arm_slice, q2 & 0x07FFFFFF) if z2 == 0 else None
                if s2 and s2.startswith("ID_"):
                    effect_ids[s2] = v2
                    p2 += 16
                else:
                    break
            break
    if not effect_ids:
        raise RuntimeError("Could not locate ID_NULL..ID_SHUNT effectId table in FM9-Edit")
    return sym_by_prefix, effect_ids


# ---------------------------------------------------------------------------
# Humanization & Asset C/D (javabot tabs/ + wire/ + blockdocs/*.xml) joiners
# ---------------------------------------------------------------------------

TOKEN_HUMAN_MAP = {
    "THRESH": "Threshold", "THRESH2": "Threshold 2", "FREQ": "Frequency",
    "HPFREQ": "Low Cut Freq", "LPFREQ": "High Cut Freq",
    "LOCUT": "Low Cut", "LOWCUT": "Low Cut", "HICUT": "High Cut", "HIGHCUT": "High Cut",
    "PAHICUT": "Hi Cut", "LOSLOPE": "Low Cut Slope", "LOWSLOPE": "Low Cut Slope",
    "HISLOPE": "High Cut Slope", "HIGHSLOPE": "High Cut Slope",
    "INGAIN": "Input Gain", "INPUTSEL": "Input Select", "INPUTSELECT": "Input Select",
    "BYPASSMODE": "Bypass Mode", "SCENEIGNORE": "Scene Ignore",
    "KILLDRY": "Kill Dry", "PREDELAY": "Pre-Delay",
    "LFOTYPE": "LFO Type", "LFOTYPE1": "LFO 1 Type", "LFOTYPE2": "LFO 2 Type",
    "LFOTEMPO": "LFO Tempo", "LFOTEMPO1": "LFO 1 Tempo", "LFOTEMPO2": "LFO 2 Tempo",
    "LFOPHASE": "LFO Phase", "LFOPHASE1": "LFO 1 Phase", "LFOPHASE2": "LFO 2 Phase",
    "FLTTYPE": "Filter LFO Type", "FLTTEMPO": "Filter LFO Tempo",
    "FLTRATE": "Filter LFO Rate", "FLTDEPTH": "Filter LFO Depth", "FLTPHASE": "Filter LFO Phase",
    "DIFFMIX": "Diffusion", "DIFFTIME": "Diffusion Time",
    "DIFFRATE": "Diffusion Mod Rate", "DIFFDEPTH": "Diffusion Mod Depth",
    "SUPPLYSAG": "Supply Sag", "BRIGHTCAP": "Bright Cap",
    "SATSWITCH": "Saturation Switch", "SATDRIVE": "Saturation Drive",
    "EQONOFF": "Output EQ Active", "EQTYPE": "EQ Type", "EQPOSITION": "EQ Location",
    "NFBCOMP": "NFB Compensation", "PEAKRMS": "Detector Type",
    "SUSTAIN": "Compression", "DELAYTIME": "Look-Ahead Time",
    "BASETYPE": "Algorithm Type", "PRESETS": "Type",
    "SPKRDRIVE": "Speaker Drive", "SPKRTHUMP": "Speaker Thump",
    "SPKRMODEL": "Speaker Impedance Curve", "BOOSTLVL": "Boost Level",
    "BOOSTTYPE": "Boost Type", "DRIVE2": "Overdrive",
}


def humanize_symbol(sym: str) -> str:
    body = sym.split("_", 1)[1] if "_" in sym else sym
    if body in TOKEN_HUMAN_MAP:
        return TOKEN_HUMAN_MAP[body]
    # Split trailing digit (e.g. RATE1 -> Rate 1, TEMPO2 -> Tempo 2, EQ3 -> EQ Band 3)
    m_eq = re.match(r"^EQ(\d+)$", body)
    if m_eq:
        return f"EQ Band {m_eq.group(1)}"
    m_num = re.match(r"^([A-Z]+?)(\d+)$", body)
    if m_num and m_num.group(1) in TOKEN_HUMAN_MAP:
        return f"{TOKEN_HUMAN_MAP[m_num.group(1)]} {m_num.group(2)}"
    parts = body.split("_")
    out: list[str] = []
    for p in parts:
        if p in TOKEN_HUMAN_MAP:
            out.append(TOKEN_HUMAN_MAP[p])
            continue
        m = re.match(r"^([A-Z]+?)(\d+)$", p)
        if m:
            stem, num = m.group(1), m.group(2)
            word = TOKEN_HUMAN_MAP.get(stem, stem.capitalize() if len(stem) > 2 else stem)
            out.append(f"{word} {num}")
        else:
            out.append(p.capitalize() if len(p) > 2 else p)
    return " ".join(out)


def _norm_key(s: str) -> str:
    return re.sub(r"[^a-z0-9]+", "", s.lower())


def _is_real_doc_text(s: str | None) -> bool:
    if not s:
        return False
    stripped = s.strip()
    return bool(stripped) and "__FILL__" not in stripped


def _compact_text(s: str | None, max_chars: int = 340) -> str:
    if not _is_real_doc_text(s):
        return ""
    clean = re.sub(r"\s+", " ", (s or "").strip())
    if len(clean) <= max_chars:
        return clean
    # Trim cleanly on sentence boundary if possible
    cut = clean[:max_chars]
    dot = cut.rfind(". ")
    if dot >= max_chars // 2:
        return cut[: dot + 1]
    return cut.rstrip() + "..."


def _find_pid_by_sym_tail(tail: str, params_by_pid: dict[int, dict[str, Any]]) -> int | None:
    target = _norm_key(tail)
    for pid, p in params_by_pid.items():
        if _norm_key(p["name"].split("_", 1)[-1]) == target:
            return pid
    return None


def _resolve_xml_param_to_pid(
    family: str,
    tab_name: str,
    full_path: str,
    label: str,
    params_by_pid: dict[int, dict[str, Any]],
    tab_field_to_pid: dict[tuple[str, str], int],
    *,
    symbol_attr: str = "",
    geq_band_counter: list[int] | None = None,
) -> tuple[int | None, str | None]:
    """Resolves an XML <parameter> element to (pid, optional_clean_label_override).

    Handles:
      1. Exact FW 13.00 symbol="..." binding (studio-fm9 native blockdocs).
      2. Path-aware / indexed bindings (MULTICOMP bands 1..3, SYNTH voices 1..3, GEQ bands 1..10,
         DRIVE 10-band EQ & diode params, ROTARY, FORMANT, ENHANCER, RINGMOD, PHASER, FLANGER, CHORUS).
      3. wire/<Block>.json exact (tab_name, fname) binding.
      4. Generic _match_field_to_pid fallback.
    """
    if symbol_attr:
        up = symbol_attr.strip().upper()
        for pid, p in params_by_pid.items():
            if p["name"].upper() == up:
                return pid, None

    fname = full_path.split(".")[-1] if "." in full_path else full_path
    nf = _norm_key(fname)

    # MULTICOMP: preserve bands.low / bands.mid / bands.high -> suffix 1 / 2 / 3
    if family == "MULTICOMP":
        parts = [pt.lower() for pt in full_path.split(".")]
        band_idx = {"low": "1", "mid": "2", "high": "3"}
        if len(parts) >= 3 and parts[-3] == "bands" and parts[-2] in band_idx:
            bname = parts[-2]
            idx = band_idx[bname]
            leaf = parts[-1]
            if leaf == "crossover":
                sym_tail = "freq1" if bname == "mid" else ("freq2" if bname == "high" else "")
                if sym_tail:
                    lbl = "Low/Mid Crossover" if bname == "mid" else "Mid/High Crossover"
                    return _find_pid_by_sym_tail(sym_tail, params_by_pid), lbl
            band_leaf_map = {
                "threshold": ("thresh", "Threshold"),
                "ratio": ("ratio", "Ratio"),
                "attack": ("attack", "Attack"),
                "release": ("release", "Release"),
                "level": ("level", "Level"),
                "detector": ("detect", "Detector"),
                "mute": ("mute", "Mute"),
            }
            if leaf in band_leaf_map:
                stem, nice = band_leaf_map[leaf]
                pid = _find_pid_by_sym_tail(f"{stem}{idx}", params_by_pid)
                return pid, f"{bname.capitalize()} {nice}"
        if nf == "crossoverslope":
            return _find_pid_by_sym_tail("order", params_by_pid), "Crossover Slope"

    # SYNTH: preserve SynthVoiceConfig{1,2,3} -> suffix 1 / 2 / 3
    if family == "SYNTH":
        m_voice = re.match(r"^SynthVoiceConfig([123])$", tab_name)
        if m_voice:
            v = m_voice.group(1)
            if nf == "trackingmode":
                return _find_pid_by_sym_tail("pd_range", params_by_pid), "Tracking Mode"
            voice_map = {
                "type": ("type", "Type"),
                "frequency": ("freq", "Frequency"),
                "track": ("track", "Track"),
                "shift": ("shift", "Shift"),
                "tune": ("detune", "Tune"),
                "dutycycle": ("duty", "Duty Cycle"),
                "voicelevel": ("level", "Level"),
                "voicepan": ("pan", "Pan"),
                "attack": ("attack", "Attack"),
                "filterfrequency": ("hicut", "Filter Frequency"),
                "filterq": ("q", "Filter Q"),
            }
            if nf in voice_map:
                stem, nice = voice_map[nf]
                return _find_pid_by_sym_tail(f"{stem}{v}", params_by_pid), f"Voice {v} {nice}"

    # GEQ: ordered band sliders in XML map to GEQ_GAIN1..10 (avoids 'Mid'->'Mix' OCR trap!)
    if family == "GEQ":
        non_bands = {"level", "balance", "bypassmode", "masterq", "type"}
        if nf not in non_bands and geq_band_counter is not None:
            geq_band_counter[0] += 1
            idx = geq_band_counter[0]
            if 1 <= idx <= 10:
                return _find_pid_by_sym_tail(f"gain{idx}", params_by_pid), f"Band {idx} Gain"

    # DRIVE: 10-band DriveEQ + explicit diode/advanced/tone symbols
    if family == "DRIVE":
        drive_eq_map = {
            "100": ("eq1", "EQ 100 Hz"),
            "160": ("eq2", "EQ 160 Hz"),
            "250": ("eq3", "EQ 250 Hz"),
            "400": ("eq4", "EQ 400 Hz"),
            "640": ("eq5", "EQ 640 Hz"),
            "1000": ("eq6", "EQ 1000 Hz"),
            "1600": ("eq7", "EQ 1600 Hz"),
            "2500": ("eq8", "EQ 2500 Hz"),
            "4000": ("eq9", "EQ 4000 Hz"),
            "6400": ("eq10", "EQ 6400 Hz"),
        }
        if tab_name == "DriveEQ" and nf in drive_eq_map:
            stem, nice = drive_eq_map[nf]
            return _find_pid_by_sym_tail(stem, params_by_pid), nice
        drive_explicit = {
            "diodeplustype": ("pdtype", "Diode+ Type"),
            "diodeplusquantity": ("pdqty", "Diode+ Quantity"),
            "diodeminustype": ("ndtype", "Diode- Type"),
            "diodeminusquantity": ("ndqty", "Diode- Quantity"),
            "midfrequency": ("midfreq", "Mid Frequency"),
            "drylevel": ("drygain", "Dry Level"),
            "samplerate": ("resample", "Sample Rate"),
            "slewrate": ("slew", "Slew Rate"),
            "bassresponse": ("bass", "Bass Response"),
        }
        if nf in drive_explicit:
            stem, nice = drive_explicit[nf]
            return _find_pid_by_sym_tail(stem, params_by_pid), nice

    # ROTARY: explicit unambiguous mapping (fixes highLevel colliding with ROTARY_LEVEL!)
    if family == "ROTARY":
        rotary_map = {
            "lowdepth": ("lfdepth", "Low Depth"),
            "hidepth": ("hfdepth", "Hi Depth"),
            "highlevel": ("hflevel", "High Level"),
            "level": ("level", "Level"),
            "rotorlength": ("hflength", "Rotor Length"),
            "micspacing": ("width", "Mic Spacing"),
            "lowratemult": ("lowrate", "Low Rate Mult"),
            "hitimeconstant": ("hightime", "Hi Time Constant"),
            "lowtimeconstant": ("lowtime", "Low Time Constant"),
            "stereospread": ("spread", "Stereo Spread"),
            "micdistance": ("micdist", "Mic Distance"),
        }
        if nf in rotary_map:
            stem, nice = rotary_map[nf]
            return _find_pid_by_sym_tail(stem, params_by_pid), nice

    # FORMANT: fixes OCR label='Mix' on Formant.mid (really F2!) + resonance/control
    if family == "FORMANT":
        formant_map = {
            "start": ("f1", "Start"),
            "mid": ("f2", "Mid"),
            "end": ("f3", "End"),
            "resonance": ("q", "Resonance"),
            "control": ("ctrl", "Control"),
            "mix1": ("mix", "Mix"),
        }
        if nf in formant_map:
            stem, nice = formant_map[nf]
            return _find_pid_by_sym_tail(stem, params_by_pid), nice

    # ENHANCER, RINGMOD, PHASER, FLANGER, CHORUS verified synonyms
    per_family_map: dict[str, dict[str, tuple[str, str]]] = {
        "ENHANCER": {
            "panleft": ("panl", "Pan Left"),
            "panright": ("panr", "Pan Right"),
        },
        "RINGMOD": {
            "frequency": ("coarse", "Frequency"),
            "frequencymultiplier": ("fine", "Frequency Multiplier"),
        },
        "PHASER": {
            "lowcut": ("hpf", "Low Cut"),
            "quantize": ("lfoquantize", "Quantize"),
        },
        "FLANGER": {
            "autodepth": ("auto", "Auto Depth"),
            "exponent": ("vcok", "Exponent"),
        },
        "CHORUS": {
            "autodepth": ("auto", "Auto Depth"),
        },
    }
    if family in per_family_map and nf in per_family_map[family]:
        stem, nice = per_family_map[family][nf]
        return _find_pid_by_sym_tail(stem, params_by_pid), nice

    # Wire-proven (tab_name, fname) binding next
    pid_hit = tab_field_to_pid.get((tab_name, fname))
    if pid_hit is not None and pid_hit in params_by_pid:
        return pid_hit, None

    # Generic fallback
    return _match_field_to_pid(fname, label, params_by_pid), None


def _match_field_to_pid(
    field_name: str,
    label: str,
    params_by_pid: dict[int, dict[str, Any]],
) -> int | None:
    nf = _norm_key(field_name)
    nl = _norm_key(label)
    if not nf and not nl:
        return None

    # 1. Exact match on specific field_name first (avoids generic UI labels like "Phase"/"Rate"/"Threshold"
    #    colliding LFO2/LFO3 or Compander onto LFO1/Ducker!)
    if nf:
        for pid, p in params_by_pid.items():
            sym_tail = _norm_key(p["name"].split("_", 1)[-1])
            if nf == sym_tail:
                return pid

    # 2. Common Fractal UI field_name / label <-> FW 13.00 symbol stem synonyms
    synonyms = {
        "feedbackll": "feedl",
        "feedbackrr": "feedr",
        "feedbacklr": "feedlr",
        "feedbackrl": "feedrl",
        "lfo1rate": "rate1",
        "lfo2rate": "rate2",
        "lfo3rate": "rate3",
        "lfo4rate": "rate4",
        "lfo1depth": "depth1",
        "lfo2depth": "depth2",
        "lfo3depth": "depth3",
        "lfo4depth": "depth4",
        "diffuserlforate": "diffrate",
        "diffuserlfodepth": "diffdepth",
        "diffusionlforate": "diffrate",
        "diffusionlfodepth": "diffdepth",
        "drydiffusion": "drydiffuse",
        "bitreduction": "bitreduce",
        "highcutslope": "lpforder",
        "lowcutslope": "hpforder",
        "lowcutfrequency": "locut",
        "highcutfrequency": "hicut",
        "holdfeedback": "holdfdbk",
        "stackfeedback": "stackfdbk",
        "companderthreshold": "compthresh",
        "duckerthreshold": "thresh",
        "compression": "sustain",
        "tune": "tone",
        "lookaheadtime": "delaytime",
        "detectortype": "peakrms",
        "kneetype": "knee",
        "attacktime": "attack",
        "releasetime": "release",
        "sidechainsource": "sidechain",
        "filtertype": "eqtype",
        "balance": "pan",
        "masterfeedback": "mstrfdbk",
        "mastertime": "mstrtime",
        "masterlevel": "mstrlvl",
        "masterpan": "mstrpan",
        "masterrate": "mstrrate",
        "masterdepth": "mstrdepth",
        "diffusion": "diffuse",
        "diffusiontime": "difftime",
    }
    for cand_key in (nf, nl):
        alt = synonyms.get(cand_key)
        if alt:
            for pid, p in params_by_pid.items():
                sym_tail = _norm_key(p["name"].split("_", 1)[-1])
                if sym_tail == alt or (alt == "diffuse" and sym_tail == "diffmix"):
                    return pid

    # 3. Exact match on humanized displayLabel / symbol suffix
    for pid, p in params_by_pid.items():
        sym_tail = _norm_key(p["name"].split("_", 1)[-1])
        disp_norm = _norm_key(p["displayLabel"])
        if nf and nf == disp_norm:
            return pid
        if nl and (nl == disp_norm or nl == sym_tail):
            return pid

    # 4. Prefix / substring fallback only if unique AND not colliding with another field stem
    cands: list[int] = []
    for pid, p in params_by_pid.items():
        sym_tail = _norm_key(p["name"].split("_", 1)[-1])
        if len(nl) >= 4 and (nl in sym_tail or sym_tail in nl):
            cands.append(pid)
    if len(cands) == 1:
        return cands[0]
    return None


def _extract_xml_param_doc(
    pel: ET.Element,
) -> dict[str, Any] | None:
    """Extracts non-__FILL__ prose from an XML <parameter> element, or None if empty/unfilled."""
    summary = _compact_text(pel.findtext("summary"), 180)
    functional = _compact_text(pel.findtext("functional"), 280)
    interdep = _compact_text(pel.findtext("interdependencies"), 240)
    enum_docs: dict[str, str] = {}
    for vel in pel.findall("./types/value"):
        vp = (vel.attrib.get("painted") or vel.attrib.get("constant") or "").strip()
        vf = _compact_text(vel.findtext("functional") or vel.findtext("technical"), 160)
        if vp and vf:
            enum_docs[vp] = vf
    if not (summary or functional or interdep or enum_docs):
        return None
    doc_obj: dict[str, Any] = {
        "summary": summary,
        "functional": functional,
        "interdependencies": interdep,
    }
    if enum_docs:
        doc_obj["enumValues"] = enum_docs
    return doc_obj


def _extract_structured_protips(xroot: ET.Element, limit: int = 8) -> list[dict[str, str]]:
    """Extracts structured {title, settings, why} recipes from an XML <protips> section."""
    protips_list: list[dict[str, str]] = []
    for pt in xroot.findall("./protips/protip")[:limit]:
        pt_title = _compact_text(pt.findtext("title"), 100)
        raw_settings = pt.findtext("settings") or ""
        if _is_real_doc_text(raw_settings):
            s_lines = [ln.strip() for ln in raw_settings.splitlines() if ln.strip()]
            pt_settings = _compact_text("; ".join(s_lines), 260)
        else:
            pt_settings = ""
        pt_why = _compact_text(pt.findtext("why"), 220)
        if pt_title and pt_why:
            protips_list.append({
                "title": pt_title,
                "settings": pt_settings,
                "why": pt_why,
            })
    return protips_list


# Verified wire/inventory metadata bug fixes surfaced during FW 13.00 dossier research
WIRE_METADATA_OVERRIDES: dict[str, dict[str, str]] = {
    "MEGATAP_TIME": {"displayLabel": "Time"},
    "MEGATAP_FEEDBACK": {"displayLabel": "Feedback"},
    "MEGATAP_LEVEL": {"displayLabel": "Level"},
    "INPUT_RATIO": {"unit": ""},
}


def _load_universal_docs(studio_xml_root: Path) -> dict[str, dict[str, Any]]:
    """Loads suffix -> ParamDoc fallback map from studio-fm9/blockdocs/universal_controls.xml."""
    uni_path = studio_xml_root / "universal_controls.xml"
    if not uni_path.is_file():
        return {}
    root = ET.parse(uni_path).getroot()
    out: dict[str, dict[str, Any]] = {}
    for pel in root.findall(".//parameter"):
        suf = (pel.attrib.get("suffix") or "").strip().upper()
        if not suf:
            continue
        doc_obj = _extract_xml_param_doc(pel)
        if doc_obj:
            doc_obj["universalFallback"] = True
            out[suf] = doc_obj
    return out


def compile_unified_catalog(
    cache_path: str,
    fm9_edit_path: str,
    javabot_dir: str,
    topologies_path: str,
    studio_blockdocs_dir: str = str(DEFAULT_STUDIO_BLOCKDOCS),
    report_doc_gaps: bool = False,
) -> dict[str, Any]:
    t0 = time.perf_counter()
    sections, cache_banks = parse_effect_definitions_cache(cache_path)
    sym_by_prefix, effect_ids = parse_fm9_edit_macho(fm9_edit_path)
    amp_topo_cfg = json.loads(Path(topologies_path).read_text(encoding="utf-8"))

    inv_root = Path(javabot_dir) / "javabot-fractal/inventory/fm9"
    xml_root = Path(javabot_dir) / "javabot-fractal/blockdocs/fm9"
    studio_xml_root = Path(studio_blockdocs_dir)

    # Pre-index javabot-fractal XML files by TabDef name AND across ALL referenced blocks
    xml_by_tab: dict[str, ET.Element] = {}
    xml_by_block: dict[str, list[tuple[str, ET.Element]]] = {}
    if xml_root.is_dir():
        for xp in sorted(xml_root.glob("*.xml")):
            root = ET.parse(xp).getroot()
            tname = xp.stem
            xml_by_tab[tname] = root
            b_el = root.find("./meta/block")
            btype = b_el.attrib.get("type", "") if b_el is not None else ""
            subs = root.findall("./meta/subtypes/subtype")
            blk_set = sorted({s.attrib.get("block", "").strip() for s in subs if s.attrib.get("block", "").strip()})
            if not blk_set and btype:
                blk_set = [btype]
            for blk in blk_set:
                xml_by_block.setdefault(blk, []).append((tname, root))

    # Pre-index first-party FW 13.00-native studio-fm9/blockdocs/*.xml overlay by canonical family & inv_name
    studio_xml_by_key: dict[str, list[tuple[str, ET.Element]]] = {}
    if studio_xml_root.is_dir():
        for xp in sorted(studio_xml_root.glob("*.xml")):
            if xp.name == "universal_controls.xml":
                continue
            root = ET.parse(xp).getroot()
            b_el = root.find("./meta/block")
            keys: set[str] = set()
            if b_el is not None:
                if b_el.attrib.get("family"):
                    keys.add(b_el.attrib["family"].strip().upper())
                if b_el.attrib.get("type"):
                    keys.add(b_el.attrib["type"].strip().upper())
            for k in sorted(keys):
                studio_xml_by_key.setdefault(k, []).append((xp.stem, root))

    universal_docs_by_suffix = _load_universal_docs(studio_xml_root)

    # Extract factory cab banks from cache_banks (after CAB section 11: Factory 1 [1024], Factory 2 [1024], Legacy [189])
    cab_banks_raw = [b for b in cache_banks if b.get("after_section") == 11]
    factory_cabs: dict[str, list[str]] = {}
    if len(cab_banks_raw) >= 1:
        factory_cabs["0"] = cab_banks_raw[0]["names"]  # Factory 1 (1024)
    if len(cab_banks_raw) >= 2:
        factory_cabs["1"] = cab_banks_raw[1]["names"]  # Factory 2 (1024)
    if len(cab_banks_raw) >= 3:
        factory_cabs["3"] = cab_banks_raw[2]["names"]  # Legacy (189)

    blocks_out: list[dict[str, Any]] = []
    doc_gap_rows: list[dict[str, Any]] = []
    total_named_active = 0

    for (
        sec_id,
        macho_pref,
        family,
        inv_name,
        grid_label,
        id_pref,
        max_inst,
        extra_aliases,
        type_pids,
    ) in BLOCK_DEFS:
        sec = sections[sec_id]
        syms = sym_by_prefix.get(macho_pref, {})

        # Resolve effectIds for instances 1..max_inst
        inst_effect_ids: list[int] = []
        if id_pref in effect_ids:
            inst_effect_ids.append(effect_ids[id_pref])
        else:
            for idx in range(1, max_inst + 1):
                key = f"{id_pref}{idx}"
                if key in effect_ids:
                    inst_effect_ids.append(effect_ids[key])

        # Load optional wire/<Block>.json, menu/<Block>.json, <Block>.json, census/<Block>.json
        wire_map: dict[str, Any] = {}
        wire_file = inv_root / "wire" / f"{inv_name}.json"
        if wire_file.is_file():
            wire_map = {k: v for k, v in json.loads(wire_file.read_text("utf-8")).items() if k != "_meta"}

        menu_summary = ""
        menu_entries: dict[str, str] = {}
        menu_file = inv_root / "menu" / f"{inv_name}.json"
        if menu_file.is_file():
            md = json.loads(menu_file.read_text("utf-8"))
            menu_summary = md.get("blockSummary", "")
            for entry in (md.get("entries") or {}).values():
                if entry.get("painted") and entry.get("summary"):
                    menu_entries[_norm_key(entry["painted"])] = entry["summary"]

        inv_records: dict[str, Any] = {}
        inv_file = inv_root / f"{inv_name}.json"
        if inv_file.is_file():
            inv_records = json.loads(inv_file.read_text("utf-8")).get("records") or {}

        # Build pid -> UI label & unit enrichments from wire/<Block>.json + tabs/records
        wire_pid_labels: dict[int, str] = {}
        wire_pid_units: dict[int, str] = {}
        tab_field_to_pid: dict[tuple[str, str], int] = {}
        for rec_key, winfo in wire_map.items():
            pid_val = winfo.get("pid")
            if not isinstance(pid_val, int):
                continue
            parts = rec_key.split("/")
            if len(parts) == 3:
                _sub_p, tab_def, fname = parts
                tab_field_to_pid[(tab_def, fname)] = pid_val
                trec_file = inv_root / "tabs/records" / f"{tab_def}.json"
                if trec_file.is_file():
                    fobj = (json.loads(trec_file.read_text("utf-8")).get("records") or {}).get(fname)
                    if fobj:
                        if fobj.get("label"):
                            wire_pid_labels.setdefault(pid_val, fobj["label"])
                        if fobj.get("units"):
                            wire_pid_units.setdefault(pid_val, fobj["units"])

        # Build parameter list for this block
        params_by_pid: dict[int, dict[str, Any]] = {}
        for r in sec["records"]:
            if r["type"] == "null":
                continue
            pid = r["pid"]
            sym = syms.get(pid)
            if sym is None:
                # Skip unnamed 0-option internal header padding slots (pids 7..9, 21..22)
                continue
            total_named_active += 1
            rtype = r["type"]
            kind = r["kind"]
            disp_label = wire_pid_labels.get(pid) or humanize_symbol(sym)
            unit = wire_pid_units.get(pid) or KIND_UNIT_HINTS.get(kind, "")

            if rtype == "cont":
                scale = r["scale"] if r["scale"] != 0.0 else 1.0
                disp_min = round(float(r["min"]) * scale, 6)
                disp_max = round(float(r["max"]) * scale, 6)
                disp_step = round(float(r["step"]) * scale, 6)
                taper = "log" if (kind in LOG_KINDS and r["min"] > 0 and r["max"] > 0) else "linear"
                p_entry: dict[str, Any] = {
                    "pid": pid,
                    "name": sym,
                    "displayLabel": disp_label,
                    "type": "cont",
                    "taper": taper,
                    "rawMin": r["min"],
                    "rawMax": r["max"],
                    "scale": scale,
                    "rawStep": r["step"],
                    "min": disp_min,
                    "max": disp_max,
                    "step": disp_step,
                    "unit": unit,
                    "kind": kind,
                    "hidden": bool(r.get("hidden", False)),
                }
            else:
                opts = list(r["options"])
                # Numeric enums (count == 0, e.g. PLEX_SHIFT1 -24..+24) behave as integer continuous/discrete
                is_numeric_enum = len(opts) == 0 and r["max"] > r["min"]
                p_entry = {
                    "pid": pid,
                    "name": sym,
                    "displayLabel": disp_label,
                    "type": "numeric_enum" if is_numeric_enum else "enum",
                    "min": round(float(r["min"]), 4),
                    "max": round(float(r["max"]), 4),
                    "options": opts,
                    "unit": unit,
                    "kind": kind,
                    "hidden": len(opts) == 0 and not is_numeric_enum,
                }

            sym_tail = sym.split("_", 1)[-1]
            p_entry["universal"] = (
                sym_tail in UNIVERSAL_SUFFIXES
                or pid in type_pids
                or disp_label in ("Mix", "Level", "Balance", "Pan", "Bypass Mode", "Input Gain", "Kill Dry")
            )
            params_by_pid[pid] = p_entry

        # Determine canonical subtype list from primary type_pid
        primary_type_pid = type_pids[0] if type_pids else None
        secondary_type_pid = type_pids[1] if len(type_pids) > 1 else None
        wire_subtypes: list[str] = []
        if primary_type_pid is not None and primary_type_pid in params_by_pid:
            wire_subtypes = [o.strip() for o in params_by_pid[primary_type_pid].get("options", [])]

        # Build subtype -> active pid set & blockdocs XML enrichment
        subtype_specs: list[dict[str, Any]] = []
        documented_tabs = 0
        undocumented_tabs: list[str] = []
        tab_to_pids: dict[str, set[int]] = {}
        block_specific_doc_pids: set[int] = set()
        studio_subtype_summaries: dict[str, str] = {}
        jb_overview = ""
        jb_protips: list[dict[str, str]] = []
        studio_overview = ""
        studio_protips: list[dict[str, str]] = []

        # Step 1: Parse javabot-fractal XMLs for EVERY block (including AMP & PLEX if present)
        # Skip unfilled __FILL__ slots cleanly so sentinels never leak into the catalog.
        # For GEQ, visit 10-band Constant Q first so canonical 10-band prose wins for GEQ_GAIN1..10.
        jb_xmls = list(xml_by_block.get(inv_name, []))
        if family == "GEQ":
            jb_xmls.sort(key=lambda pair: (0 if pair[0] == "GEQ._10BandConstantQ" else 1, pair[0]))

        for tname, xroot in jb_xmls:
            overview_txt = _compact_text(xroot.findtext("./overview"), 420)
            if len(overview_txt) > len(jb_overview):
                jb_overview = overview_txt
            jb_protips.extend(_extract_structured_protips(xroot, limit=4))
            geq_counter = [0]
            tab_had_real_doc = False

            for pel in xroot.findall(".//parameter"):
                ppath = pel.attrib.get("path", "")
                plabel = pel.attrib.get("label", "")
                pid_hit, clean_lbl = _resolve_xml_param_to_pid(
                    family, tname, ppath, plabel, params_by_pid, tab_field_to_pid,
                    symbol_attr=pel.attrib.get("symbol", ""),
                    geq_band_counter=geq_counter,
                )
                if pid_hit is None or pid_hit not in params_by_pid:
                    continue
                tab_to_pids.setdefault(tname, set()).add(pid_hit)
                p_obj = params_by_pid[pid_hit]
                if clean_lbl:
                    p_obj["displayLabel"] = clean_lbl
                elif plabel and p_obj["displayLabel"] == humanize_symbol(p_obj["name"]):
                    p_obj["displayLabel"] = plabel
                if pel.attrib.get("units") and not p_obj.get("unit"):
                    p_obj["unit"] = pel.attrib["units"]

                doc_obj = _extract_xml_param_doc(pel)
                if doc_obj is not None:
                    tab_had_real_doc = True
                    block_specific_doc_pids.add(pid_hit)
                    # Keep richest doc if shared across tabs (for GEQ keep 10-Band Constant Q canonical doc)
                    if "doc" not in p_obj or (
                        family != "GEQ"
                        and len(doc_obj["functional"]) > len(p_obj["doc"].get("functional", ""))
                    ):
                        p_obj["doc"] = doc_obj
            if tab_had_real_doc:
                documented_tabs += 1

        # Step 2: Overlay first-party FW 13.00-native studio-fm9/blockdocs/*.xml (always supersedes javabot!)
        studio_xmls_seen: set[str] = set()
        studio_xml_count = 0
        for lookup_key in (family.upper(), inv_name.upper()):
            for tname, xroot in studio_xml_by_key.get(lookup_key, []):
                if tname in studio_xmls_seen:
                    continue
                studio_xmls_seen.add(tname)
                overview_txt = _compact_text(xroot.findtext("./overview"), 420)
                if overview_txt and (not studio_overview or len(overview_txt) > len(studio_overview)):
                    studio_overview = overview_txt
                studio_protips.extend(_extract_structured_protips(xroot, limit=6))
                file_had_real = False

                for sel in xroot.findall("./subtypes/subtype") + xroot.findall("./meta/subtypes/subtype"):
                    sname = (sel.attrib.get("name") or sel.attrib.get("painted") or "").strip()
                    ssum = _compact_text(sel.findtext("summary") or sel.attrib.get("summary"), 240)
                    if sname and ssum:
                        studio_subtype_summaries[_norm_key(sname)] = ssum

                for pel in xroot.findall(".//parameter"):
                    ppath = pel.attrib.get("path", "")
                    plabel = pel.attrib.get("label", "")
                    pid_hit, clean_lbl = _resolve_xml_param_to_pid(
                        family, tname, ppath, plabel, params_by_pid, tab_field_to_pid,
                        symbol_attr=pel.attrib.get("symbol", ""),
                    )
                    if pid_hit is None or pid_hit not in params_by_pid:
                        continue
                    p_obj = params_by_pid[pid_hit]
                    if clean_lbl:
                        p_obj["displayLabel"] = clean_lbl
                    elif plabel and p_obj["displayLabel"] == humanize_symbol(p_obj["name"]):
                        p_obj["displayLabel"] = plabel
                    doc_obj = _extract_xml_param_doc(pel)
                    if doc_obj is not None:
                        file_had_real = True
                        block_specific_doc_pids.add(pid_hit)
                        p_obj["doc"] = doc_obj
                if file_had_real:
                    studio_xml_count += 1

        # Deduplicate structured block-level protips (studio-fm9 recipes first, then javabot)
        block_overview = studio_overview or jb_overview
        seen_pt_titles: set[str] = set()
        block_protips: list[dict[str, str]] = []
        for pt in studio_protips + jb_protips:
            tkey = _norm_key(pt["title"])
            if tkey and tkey not in seen_pt_titles:
                seen_pt_titles.add(tkey)
                block_protips.append(pt)
                if len(block_protips) >= 8:
                    break

        # Step 3: Universal right-column control doc fallback (only where no block-specific doc exists)
        universal_fallback_pids: set[int] = set()
        for pid, p_obj in params_by_pid.items():
            if p_obj.get("hidden") or "doc" in p_obj:
                continue
            sym_tail = p_obj["name"].split("_", 1)[-1].upper()
            udoc = universal_docs_by_suffix.get(sym_tail)
            if udoc is not None:
                p_obj["doc"] = dict(udoc)
                universal_fallback_pids.add(pid)

        if family == "AMP":
            # Tier B: Curated Amp Circuit Topologies across all 336 FW 13.00 amp models
            univ_names = set(amp_topo_cfg["universalAmpPids"])
            topo_defs = amp_topo_cfg["topologies"]
            default_topo = amp_topo_cfg["defaultTopology"]
            lineage_notes = amp_topo_cfg.get("lineageNotes", {})
            name_to_pid = {p["name"]: pid for pid, p in params_by_pid.items()}

            for ord_idx, amp_name in enumerate(wire_subtypes):
                up = amp_name.upper()
                chosen_topo_id = default_topo
                for tid, tdef in topo_defs.items():
                    if any(pat in up for pat in tdef["matchPatterns"]):
                        chosen_topo_id = tid
                        break
                tdef = topo_defs[chosen_topo_id]
                inactive_names = set(tdef.get("inactivePids", []))
                active_names = (univ_names | set(tdef.get("extraActivePids", []))) - inactive_names
                # Also expose remaining non-hidden expert params unless explicitly marked inactive
                active_pids = sorted(
                    pid for pid, p in params_by_pid.items()
                    if p["name"] not in inactive_names
                    and (p["name"] in active_names or not p.get("hidden", False))
                )
                inactive_pids = sorted(
                    name_to_pid[nm] for nm in inactive_names if nm in name_to_pid
                )
                lineage = studio_subtype_summaries.get(_norm_key(amp_name)) or lineage_notes.get(amp_name, "")
                summary = f"{lineage} [{chosen_topo_id}]" if lineage else f"{amp_name} [{chosen_topo_id}: {tdef['label']}]"
                subtype_specs.append({
                    "ordinal": ord_idx,
                    "name": amp_name,
                    "topology": chosen_topo_id,
                    "visibility": "curated_topology",
                    "summary": summary,
                    "circuitNotes": tdef["circuitNotes"],
                    "activePids": active_pids,
                    "inactivePids": inactive_pids,
                    "labelOverrides": {
                        str(name_to_pid[k]): v
                        for k, v in (tdef.get("paramLabelOverrides") or {}).items()
                        if k in name_to_pid
                    },
                    "repairHints": tdef.get("repairHints", {}),
                })
        elif family == "PLEX":
            # Tier B Plex algorithm profiles
            plex_profiles = amp_topo_cfg.get("plexProfiles", {})
            for ord_idx, sub_name in enumerate(wire_subtypes):
                matched_prof = None
                for pk, pv in plex_profiles.items():
                    if pk.lower() in sub_name.lower():
                        matched_prof = pv
                        break
                inact_prefs = (matched_prof or {}).get("inactivePrefixes", [])
                active_pids = sorted(
                    pid for pid, p in params_by_pid.items()
                    if not p.get("hidden", False)
                    and not any(p["name"].startswith(pref) for pref in inact_prefs)
                )
                inactive_pids = sorted(
                    pid for pid, p in params_by_pid.items()
                    if any(p["name"].startswith(pref) for pref in inact_prefs)
                )
                sub_sum = studio_subtype_summaries.get(_norm_key(sub_name)) or (matched_prof or {}).get("summary", menu_summary)
                subtype_specs.append({
                    "ordinal": ord_idx,
                    "name": sub_name,
                    "topology": "PLEX_MATRIX",
                    "visibility": "curated_topology" if matched_prof else "full_block",
                    "summary": sub_sum,
                    "circuitNotes": "",
                    "activePids": active_pids,
                    "inactivePids": inactive_pids,
                })
        else:
            # Tier A (tabs/vectors + census + tabs/records + blockdocs XML) & Tier C fallback
            vec_file = inv_root / "tabs/vectors" / f"{inv_name}.json"
            census_file = inv_root / "census" / f"{inv_name}.json"
            menu_idx_to_name: dict[str, str] = {}
            if census_file.is_file():
                crecs = json.loads(census_file.read_text("utf-8")).get("records") or {}
                for k, v in crecs.items():
                    if v.get("name"):
                        menu_idx_to_name[k] = v["name"]

            # Supplement menu_idx_to_name from XML <subtype index=... painted=.../>
            for _tname, xroot in xml_by_block.get(inv_name, []):
                for sel in xroot.findall("./meta/subtypes/subtype"):
                    idx_s = sel.attrib.get("index", "")
                    pnt = sel.attrib.get("painted", "")
                    if idx_s and pnt:
                        menu_idx_to_name.setdefault(f"{int(idx_s):02d}", pnt)
                        menu_idx_to_name.setdefault(idx_s, pnt)

            # Harvest tab -> pid sets from tabs/records/<TabDef>.json and <Block>.json
            if vec_file.is_file():
                vdata = json.loads(vec_file.read_text("utf-8")).get("subtypes") or {}
                all_tabs = sorted({t for s in vdata.values() for t in s.values()})
                for tname in all_tabs:
                    if tname not in xml_by_tab:
                        undocumented_tabs.append(tname)
                    trec_file = inv_root / "tabs/records" / f"{tname}.json"
                    if trec_file.is_file():
                        trecs = json.loads(trec_file.read_text("utf-8")).get("records") or {}
                        for fname, fobj in trecs.items():
                            pid_hit, clean_lbl = _resolve_xml_param_to_pid(
                                family, tname, f"{tname}.{fname}", fobj.get("label", ""),
                                params_by_pid, tab_field_to_pid,
                            )
                            if pid_hit is not None and pid_hit in params_by_pid:
                                tab_to_pids.setdefault(tname, set()).add(pid_hit)
                                if clean_lbl:
                                    params_by_pid[pid_hit]["displayLabel"] = clean_lbl
                                elif fobj.get("label"):
                                    params_by_pid[pid_hit]["displayLabel"] = fobj["label"]
                                if fobj.get("units") and not params_by_pid[pid_hit].get("unit"):
                                    params_by_pid[pid_hit]["unit"] = fobj["units"]

                # Supplement from <Block>.json records ("Subtype/TabDef/fieldName")
                for rkey, fobj in inv_records.items():
                    parts = rkey.split("/")
                    if len(parts) == 3:
                        _sname, tname, fname = parts
                        pid_hit, _ = _resolve_xml_param_to_pid(
                            family, tname, f"{tname}.{fname}", fobj.get("label", ""),
                            params_by_pid, tab_field_to_pid,
                        )
                        if pid_hit is not None and pid_hit in params_by_pid:
                            tab_to_pids.setdefault(tname, set()).add(pid_hit)

                # Build name -> tabs map from vdata
                norm_sub_to_tabs: dict[str, list[str]] = {}
                sorted_wire_subs = sorted(wire_subtypes, key=lambda s: s.upper())
                for k_idx, seat_map in vdata.items():
                    tabs_here = list(seat_map.values())
                    sub_painted = menu_idx_to_name.get(k_idx)
                    if not sub_painted and len(vdata) == len(sorted_wire_subs):
                        idx0 = int(k_idx) - 1
                        if 0 <= idx0 < len(sorted_wire_subs):
                            sub_painted = sorted_wire_subs[idx0]
                    if sub_painted:
                        norm_sub_to_tabs[_norm_key(sub_painted)] = tabs_here

                univ_pids = {pid for pid, p in params_by_pid.items() if p.get("universal")}
                all_non_hidden = sorted(pid for pid, p in params_by_pid.items() if not p.get("hidden", False))
                # Only PIDs actually mapped to at least one subtype's tab can be proven subtype-exclusive!
                # Never blacklist globally-unmapped FW 13.00 PIDs into every subtype's inactivePids.
                mapped_union_pids: set[int] = set()
                for t_pids in tab_to_pids.values():
                    mapped_union_pids |= t_pids
                unmapped_safe_pids = set(all_non_hidden) - mapped_union_pids

                for ord_idx, sub_name in enumerate(wire_subtypes):
                    nk = _norm_key(sub_name)
                    tabs_for_sub = norm_sub_to_tabs.get(nk)
                    sub_summary = studio_subtype_summaries.get(nk) or menu_entries.get(nk, "")
                    if tabs_for_sub:
                        tab_pids: set[int] = set()
                        all_tabs_mapped = True
                        for tn in tabs_for_sub:
                            if tn in tab_to_pids:
                                tab_pids |= tab_to_pids[tn]
                            else:
                                all_tabs_mapped = False
                        if tab_pids and all_tabs_mapped:
                            act = sorted(tab_pids | univ_pids | unmapped_safe_pids)
                            inact = sorted((mapped_union_pids - set(act)) & set(all_non_hidden))
                            vis = "tab_vector_exact"
                        elif tab_pids:
                            # Partial tab coverage (e.g. MultiTap/Pitch tabs without records.json yet) -> Tier C safe union
                            act = all_non_hidden
                            inact = []
                            vis = "unverified"
                        else:
                            act = all_non_hidden
                            inact = []
                            vis = "unverified"
                    else:
                        act = all_non_hidden
                        inact = []
                        vis = "unverified"
                    subtype_specs.append({
                        "ordinal": ord_idx,
                        "name": sub_name,
                        "visibility": vis,
                        "summary": sub_summary,
                        "activePids": act,
                        "inactivePids": inact,
                    })
            elif wire_subtypes:
                # Subtype-bearing block without tabs/vectors (e.g. Enhancer, GEQ, Wah, Tremolo, RingMod)
                # Check if XML per-subtype files exist (e.g. Enhancer.Classic.xml, GEQ.*.xml, RingMod.*.xml)
                sub_xml_pids: dict[str, set[int]] = {}
                for tname, xroot in xml_by_block.get(inv_name, []):
                    sels = xroot.findall("./meta/subtypes/subtype")
                    p_ids: set[int] = set()
                    geq_counter = [0]
                    for pel in xroot.findall(".//parameter"):
                        ppath = pel.attrib.get("path", "")
                        pid_hit, _ = _resolve_xml_param_to_pid(
                            family, tname, ppath, pel.attrib.get("label", ""),
                            params_by_pid, tab_field_to_pid,
                            symbol_attr=pel.attrib.get("symbol", ""),
                            geq_band_counter=geq_counter,
                        )
                        if pid_hit is not None:
                            p_ids.add(pid_hit)
                    for sel in sels:
                        pnt = sel.attrib.get("painted", "")
                        if pnt and p_ids:
                            sub_xml_pids[_norm_key(pnt)] = p_ids

                univ_pids = {pid for pid, p in params_by_pid.items() if p.get("universal")}
                all_non_hidden = sorted(pid for pid, p in params_by_pid.items() if not p.get("hidden", False))
                for ord_idx, sub_name in enumerate(wire_subtypes):
                    nk = _norm_key(sub_name)
                    xpids = sub_xml_pids.get(nk)
                    if xpids:
                        act = sorted(xpids | univ_pids)
                        inact = sorted(set(all_non_hidden) - set(act))
                        vis = "xml_subtype_exact"
                    else:
                        act = all_non_hidden
                        inact = []
                        vis = "full_block"
                    subtype_specs.append({
                        "ordinal": ord_idx,
                        "name": sub_name,
                        "visibility": vis,
                        "summary": studio_subtype_summaries.get(nk) or menu_entries.get(nk, ""),
                        "activePids": act,
                        "inactivePids": inact,
                    })

        ctrl_params = [
            p for p in params_by_pid.values()
            if not p.get("hidden", False) and not p["name"].endswith(("_BYPASS", "_SCENEIGNORE"))
        ]
        spec_cnt = sum(1 for p in ctrl_params if p["pid"] in block_specific_doc_pids)
        univ_cnt = sum(1 for p in ctrl_params if p["pid"] in universal_fallback_pids)
        miss_cnt = len(ctrl_params) - spec_cnt - univ_cnt
        sub_sum_cnt = sum(1 for s in subtype_specs if (s.get("summary") or "").strip())
        doc_gap_rows.append({
            "family": family,
            "ctrl": len(ctrl_params),
            "specific": spec_cnt,
            "universal": univ_cnt,
            "missing": miss_cnt,
            "sub_total": len(subtype_specs),
            "sub_sum": sub_sum_cnt,
            "jb_tabs": documented_tabs,
            "studio_xmls": studio_xml_count,
            "undoc_tabs": undocumented_tabs,
        })

        # Apply verified wire-metadata overrides (preventing wire/*.json label/unit collisions)
        for p_obj in params_by_pid.values():
            ov = WIRE_METADATA_OVERRIDES.get(p_obj["name"])
            if ov:
                p_obj.update(ov)

        aliases = sorted({family, macho_pref, inv_name.upper(), grid_label.upper(), *extra_aliases})
        blocks_out.append({
            "family": family,
            "machoPrefix": macho_pref,
            "inventoryName": inv_name,
            "gridLabel": grid_label,
            "sectionId": sec_id,
            "maxInstances": max_inst,
            "effectIds": inst_effect_ids,
            "aliases": aliases,
            "summary": menu_summary,
            "overview": block_overview,
            "protips": block_protips,
            "primaryTypePid": primary_type_pid,
            "secondaryTypePid": secondary_type_pid,
            "subtypeAliases": SUBTYPE_SHORTHAND_ALIASES.get(family, {}),
            "subtypes": subtype_specs,
            "params": [params_by_pid[k] for k in sorted(params_by_pid)],
        })

    elapsed_ms = (time.perf_counter() - t0) * 1000.0
    if report_doc_gaps:
        tot_ctrl = sum(r["ctrl"] for r in doc_gap_rows)
        tot_spec = sum(r["specific"] for r in doc_gap_rows)
        tot_univ = sum(r["universal"] for r in doc_gap_rows)
        tot_miss = sum(r["missing"] for r in doc_gap_rows)
        tot_sub = sum(r["sub_total"] for r in doc_gap_rows)
        tot_sub_sum = sum(r["sub_sum"] for r in doc_gap_rows)
        print(f"=== FM9 FW 13.00 Documentation Coverage Report ({len(doc_gap_rows)} blocks, {elapsed_ms:.0f} ms) ===")
        print(f"{'Block':12s} {'Ctrl':>4s} {'BlockDoc':>8s} {'UnivDoc':>7s} {'Missing':>7s} {'Cov%':>5s} {'SubSum':>9s} {'Sources'}")
        print("-" * 82)
        for r in sorted(doc_gap_rows, key=lambda x: (-x["missing"], x["family"])):
            cov = 100.0 * (r["specific"] + r["universal"]) / r["ctrl"] if r["ctrl"] else 100.0
            sub_s = f"{r['sub_sum']}/{r['sub_total']}" if r["sub_total"] else "-"
            src_parts = []
            if r["studio_xmls"]:
                src_parts.append(f"studio:{r['studio_xmls']}")
            if r["jb_tabs"]:
                src_parts.append(f"jb:{r['jb_tabs']}")
            if r["undoc_tabs"]:
                src_parts.append(f"undocTabs:{len(r['undoc_tabs'])}")
            src_str = ", ".join(src_parts) if src_parts else "none"
            print(
                f"{r['family']:12s} {r['ctrl']:4d} {r['specific']:8d} {r['universal']:7d} "
                f"{r['missing']:7d} {cov:4.0f}% {sub_s:>9s} {src_str}"
            )
        print("-" * 82)
        tot_cov = 100.0 * (tot_spec + tot_univ) / tot_ctrl if tot_ctrl else 100.0
        print(
            f"{'TOTAL':12s} {tot_ctrl:4d} {tot_spec:8d} {tot_univ:7d} "
            f"{tot_miss:7d} {tot_cov:4.1f}% {tot_sub_sum:>4d}/{tot_sub:<4d} "
            f"(block-specific: {100.0 * tot_spec / tot_ctrl:.1f}%)"
        )

    return {
        "schemaVersion": 1,
        "firmwareVersion": "13.00",
        "sourceCache": os.path.basename(cache_path),
        "playableBlockCount": len(blocks_out),
        "namedActivePidCount": total_named_active,
        "modifierEffectIds": [effect_ids[f"ID_MODIFIER{i}"] for i in range(1, 33) if f"ID_MODIFIER{i}" in effect_ids],
        "shuntEffectId": effect_ids.get("ID_SHUNT", 1024),
        "globalEffectId": effect_ids.get("ID_GLOBAL", 1),
        "blocks": blocks_out,
        "factoryCabs": factory_cabs,
    }


def main() -> None:
    ap = argparse.ArgumentParser(description="Compile FM9 FW 13.00 unified catalog JSON for studio-fm9.")
    ap.add_argument("--cache", default=DEFAULT_CACHE, help="Path to effectDefinitions_12_13p0.cache")
    ap.add_argument("--fm9-edit", default=DEFAULT_FM9_EDIT, help="Path to FM9-Edit Mach-O binary")
    ap.add_argument("--javabot-dir", default=DEFAULT_JAVABOT, help="Path to local javabot repo")
    ap.add_argument("--topologies", default=str(DEFAULT_TOPOLOGIES), help="Path to fm9_amp_topologies.json")
    ap.add_argument("--studio-blockdocs", default=str(DEFAULT_STUDIO_BLOCKDOCS), help="Path to first-party studio-fm9/blockdocs directory")
    ap.add_argument("--output", default=str(DEFAULT_OUTPUT), help="Output classpath JSON path")
    ap.add_argument("--report-doc-gaps", action="store_true", help="Print blockdocs XML coverage & gap report")
    ap.add_argument("--dry-run", action="store_true", help="Compile and validate in memory without writing disk")
    args = ap.parse_args()

    t0 = time.perf_counter()
    catalog = compile_unified_catalog(
        cache_path=args.cache,
        fm9_edit_path=args.fm9_edit,
        javabot_dir=args.javabot_dir,
        topologies_path=args.topologies,
        studio_blockdocs_dir=args.studio_blockdocs,
        report_doc_gaps=args.report_doc_gaps,
    )
    dt_ms = (time.perf_counter() - t0) * 1000.0
    payload = json.dumps(catalog, indent=None, separators=(",", ":"), ensure_ascii=False)
    print(
        f"Compiled FM9 FW {catalog['firmwareVersion']} catalog in {dt_ms:.0f} ms: "
        f"{catalog['playableBlockCount']} blocks, {catalog['namedActivePidCount']} named active pids, "
        f"{len(payload) / 1024:.1f} KB JSON"
    )
    if not args.dry_run:
        out_path = Path(args.output)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(payload, encoding="utf-8")
        print(f"Wrote {out_path}")


if __name__ == "__main__":
    main()
