#!/usr/bin/env python3
"""FW 13.00-native block documentation tooling for practice-studio (studio-fm9).

Operates strictly offline against the compiled FW 13.00 catalog JSON (never touches
FM9 hardware, CoreMIDI, Java sources, or /Users/farles/git/javabot).

Subcommands:
  brief <FAMILY> [--split <name>] [--missing-only] [--out <path>]
  skeleton <FAMILY> [--split <name>] [--missing-only] [--include-subtypes] [--out <path>]
  validate <skeleton.xml> <filled.xml>
  generate-all-briefs [--out-dir <dir>]
  --self-test
"""

from __future__ import annotations

import argparse
import datetime
import json
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any
from xml.sax.saxutils import escape, quoteattr

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_CATALOG = (
    REPO_ROOT
    / "studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_fw13_unified_catalog.json"
)
DEFAULT_DOSSIERS_DIR = REPO_ROOT / "docs/fm9-dossiers"
DEFAULT_BLOCKDOCS_DIR = REPO_ROOT / "studio-fm9/blockdocs"

# Maximum enum option count for which per-value <types><value> slots are emitted.
# Larger self-evident vocabularies (e.g., 79-entry Tempo, 336-entry Amp Type, 112-entry Speaker Curves)
# are documented at the parameter level (and subtype level) instead of bloated per-value XML.
MAX_DETAILED_ENUM_OPTIONS = 18

# Deterministic, disjoint parameter splits for mega-blocks (verified by --self-test).
AMP_PREAMP_SYMBOLS = {
    "DISTORT_TYPE", "DISTORT_DRIVE", "DISTORT_DRIVE2", "DISTORT_TRIM",
    "DISTORT_BASS", "DISTORT_MID", "DISTORT_TREBLE", "DISTORT_HITREBLE",
    "DISTORT_TONELOC", "DISTORT_TONETYPE", "DISTORT_TONEFREQ",
    "DISTORT_BRIGHT", "DISTORT_BRIGHTCAP",
    "DISTORT_BOOST", "DISTORT_BOOSTTYPE", "DISTORT_BOOSTLVL",
    "DISTORT_CUT", "DISTORT_FAT", "DISTORT_SATSWITCH", "DISTORT_SATDRIVE",
    "DISTORT_HPFREQ", "DISTORT_HICUT", "DISTORT_PREPRESENCE",
    "DISTORT_DRIVETYPE", "DISTORT_CLIPTYPE2", "DISTORT_PRETUBETYPE",
    "DISTORT_OFFSET1", "DISTORT_OFFSET2", "DISTORT_HARDNESS2",
    "DISTORT_WSHPF", "DISTORT_WSLPF",
    "DISTORT_CFCLIP", "DISTORT_CFTHRESH", "DISTORT_CFGRID", "DISTORT_CFHARDNESS",
    "DISTORT_CBRATIO", "DISTORT_CBTIME",
    "DISTORT_TRIODE1RATIO", "DISTORT_TRIODE2RATIO",
    "DISTORT_TRIODE2EXTIME", "DISTORT_TRIODE2RECTIME",
    "DISTORT_PLATEDIODE", "DISTORT_DEFINITION", "DISTORT_PRECOMPTYPE",
    "DISTORT_INDYNAMICS", "DISTORT_CLARITY",
    "DISTORT_TREMFREQ", "DISTORT_TREMDEPTH",
}

AMP_EQ_OUTPUT_SYMBOLS = {
    "DISTORT_INEQTYPE", "DISTORT_INEQFREQ", "DISTORT_INEQGAIN", "DISTORT_INEQQ",
    "DISTORT_EQONOFF", "DISTORT_EQTYPE", "DISTORT_EQPOSITION",
    "DISTORT_EQ1", "DISTORT_EQ2", "DISTORT_EQ3", "DISTORT_EQ4",
    "DISTORT_EQ5", "DISTORT_EQ6", "DISTORT_EQ7", "DISTORT_EQ8",
    "DISTORT_COMPRESSION", "DISTORT_COMPTYPE", "DISTORT_THRESHOLD",
    "DISTORT_OUTPUTTYPE", "DISTORT_LEVEL", "DISTORT_PAN",
    "DISTORT_BYPASSMODE", "DISTORT_INPUTSELECT",
}

PITCH_CRYSTALS_ARP_SYMBOLS = {
    "PITCH_XFADE", "PITCH_XFADETYPE", "PITCH_SPLICE1", "PITCH_SPLICE2",
    "PITCH_STEMPO1", "PITCH_STEMPO2", "PITCH_FBTYPE", "PITCH_DIRECTION",
    "PITCH_DIFFMIX", "PITCH_DIFFTIME",
    "PITCH_NUMSTEPS", "PITCH_NUMREPEATS", "PITCH_ARPRUN", "PITCH_TEMPO",
    "PITCH_STEP1", "PITCH_STEP2", "PITCH_STEP3", "PITCH_STEP4",
    "PITCH_STEP5", "PITCH_STEP6", "PITCH_STEP7", "PITCH_STEP8",
    "PITCH_STEP9", "PITCH_STEP10", "PITCH_STEP11", "PITCH_STEP12",
    "PITCH_STEP13", "PITCH_STEP14", "PITCH_STEP15", "PITCH_STEP16",
    "PITCH_AMPSHAPE", "PITCH_AMPALPHA", "PITCH_PANSHAPE", "PITCH_PANALPHA",
    "PITCH_TIME1", "PITCH_TIME2",
}

BLOCK_SPLITS: dict[str, dict[str, dict[str, Any]]] = {
    "AMP": {
        "preamp": {
            "suffix": "Preamp-ToneStack",
            "title": "Amp — Preamp, Tone Stack, Boost, Bright & Triode Clipping",
            "predicate": lambda p: p["name"] in AMP_PREAMP_SYMBOLS,
            "include_subtypes": False,
        },
        "poweramp": {
            "suffix": "PowerAmp-Speaker-Supply",
            "title": "Amp — Power Amp, NFB (FW 13.00 NFB Comp), Supply, Transformer & Speaker Impedance",
            "predicate": lambda p: p["name"] not in AMP_PREAMP_SYMBOLS and p["name"] not in AMP_EQ_OUTPUT_SYMBOLS,
            "include_subtypes": False,
        },
        "eq_output": {
            "suffix": "EQ-Dynamics-Output",
            "title": "Amp — Input EQ, Output Graphic EQ, Dynamics/Compression & I/O",
            "predicate": lambda p: p["name"] in AMP_EQ_OUTPUT_SYMBOLS,
            "include_subtypes": False,
        },
    },
    "PITCH": {
        "core": {
            "suffix": "Core-Whammy-Harmony",
            "title": "Pitch — Core Pitch, Virtual Capo, Whammy, Detune, Harmony & Formant",
            "predicate": lambda p: p["name"] not in PITCH_CRYSTALS_ARP_SYMBOLS,
            "include_subtypes": True,
        },
        "crystals_arp": {
            "suffix": "Crystals-Arp",
            "title": "Pitch — Crystal Echoes (Splice/Diffusion) & 16-Step Arpeggiator",
            "predicate": lambda p: p["name"] in PITCH_CRYSTALS_ARP_SYMBOLS,
            "include_subtypes": False,
        },
    },
}

# Ordered list of all briefs to emit for Buckets B & C (Tier 1 -> Tier 2 -> Tier 3)
ALL_RESEARCH_BRIEF_TARGETS: list[tuple[str, str | None]] = [
    # Bucket B (upgraded to authoritative FW 13.00 with full enum lists)
    ("PEQ", None),
    ("MEGATAP", None),
    # Bucket C Tier 1 (Core Musical)
    ("AMP", "preamp"),
    ("AMP", "poweramp"),
    ("AMP", "eq_output"),
    ("MULTITAP", None),
    ("PLEX", None),
    ("PITCH", "core"),
    ("PITCH", "crystals_arp"),
    ("WAH", None),
    ("TREMOLO", None),
    # Bucket C Tier 2 (FW 13.00 New & I/O)
    ("NAMPLAYER", None),
    ("INPUT", None),
    ("OUTPUT", None),
    ("VOLPAN", None),
    ("LOOPER", None),
    # Bucket C Tier 3 (Routing Utilities & System)
    ("MIXER", None),
    ("MUX", None),
    ("FBSEND", None),
    ("FBRETURN", None),
    ("CONTROLLERS", None),
]


def load_catalog(path: Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def find_block(cat: dict[str, Any], name: str) -> dict[str, Any]:
    want = name.strip().upper()
    for b in cat["blocks"]:
        if want in {
            b["family"].upper(),
            b["inventoryName"].upper(),
            b["machoPrefix"].upper(),
            *(a.upper() for a in b.get("aliases", [])),
        }:
            return b
    raise SystemExit(f"Unknown FM9 block family: {name!r}")


def controllable_params(block: dict[str, Any]) -> list[dict[str, Any]]:
    return [
        p for p in block["params"]
        if not p.get("hidden", False)
        and not p["name"].endswith(("_BYPASS", "_SCENEIGNORE"))
    ]


def _param_has_block_specific_doc(p: dict[str, Any], universal_suffixes: set[str]) -> bool:
    doc = p.get("doc")
    if not doc:
        return False
    # If doc has an overview, it came from a block-specific XML rather than universal_controls.xml
    if (doc.get("overview") or "").strip():
        return True
    # Otherwise, check whether this suffix is a universal fallback candidate
    suf = p["name"].split("_", 1)[-1].upper()
    if suf in universal_suffixes:
        return False
    return bool((doc.get("summary") or "").strip() or (doc.get("functional") or "").strip())


def select_params(
    block: dict[str, Any],
    split: str | None = None,
    missing_only: bool = False,
) -> tuple[list[dict[str, Any]], str, str, bool]:
    """Returns (params, file_stem, human_title, include_subtypes_default)."""
    fam = block["family"]
    inv = block["inventoryName"]
    params = controllable_params(block)
    include_subtypes = bool(block.get("subtypes"))

    if split:
        fam_splits = BLOCK_SPLITS.get(fam)
        if not fam_splits or split not in fam_splits:
            avail = list((fam_splits or {}).keys())
            raise SystemExit(f"Unknown split {split!r} for {fam}. Available: {avail}")
        cfg = fam_splits[split]
        params = [p for p in params if cfg["predicate"](p)]
        stem = f"{inv}-{cfg['suffix']}"
        title = cfg["title"]
        include_subtypes = bool(cfg.get("include_subtypes", False))
    else:
        stem = inv
        title = f"{inv} ({fam})"

    if missing_only:
        uni_sufs = {
            "MIX", "LEVEL", "PAN", "BALANCE", "BYPASSMODE", "KILLDRY",
            "INPUTSELECT", "INPUTSEL", "INGAIN", "INPUTGAIN", "TYPE", "MODEL", "BASETYPE",
        }
        params = [p for p in params if not _param_has_block_specific_doc(p, uni_sufs)]

    return params, stem, title, include_subtypes


def _fmt_num(v: Any) -> str:
    if isinstance(v, (int, float)):
        if float(v) == int(round(float(v))):
            return str(int(round(float(v))))
        return f"{float(v):.4f}".rstrip("0").rstrip(".")
    return str(v)


def _should_emit_enum_values(p: dict[str, Any]) -> bool:
    opts = p.get("options") or []
    if p.get("type") != "enum" or not (2 <= len(opts) <= MAX_DETAILED_ENUM_OPTIONS):
        return False
    # Skip tempo tables even if shortened
    if "TEMPO" in p["name"].upper():
        return False
    # Skip blank/empty-only options
    return any(o.strip() for o in opts)


def render_brief_markdown(
    cat: dict[str, Any],
    block: dict[str, Any],
    split: str | None = None,
    missing_only: bool = False,
) -> tuple[str, str]:
    """Returns (stem, markdown_text)."""
    params, stem, title, include_subtypes = select_params(block, split=split, missing_only=missing_only)
    fw = cat.get("firmwareVersion", "13.00")
    today = datetime.date.today().isoformat()
    subtypes = block.get("subtypes") or []
    missing_subtypes = [s for s in subtypes if not (s.get("summary") or "").strip()]

    lines: list[str] = []
    lines.append(f"# FM9 Block Dossier — Deep Research Brief: {title}")
    lines.append("")
    lines.append(
        f"Generated for **{title}** (FW {fw}) by `scripts/fm9_docs_tooling.py` on {today} directly from "
        f"the binary-mined FW {fw} catalog (`fm9_fw13_unified_catalog.json`). "
        f"If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block."
    )
    lines.append("")
    lines.append("## 1. Purpose")
    lines.append("")
    lines.append(
        f"Produce a deep, cited research DOSSIER on the **{title}** component of the Fractal Audio FM9 (Firmware {fw}) "
        f"— covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, "
        f"and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide "
        f"Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: "
        f"exact where DSP/circuit facts are exact, vivid where the subject is sound."
    )
    lines.append("")
    lines.append("## 2. Scope Contract — Completion Checklist")
    lines.append("")
    lines.append("Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):")
    lines.append(f"- You are done when **EVERY parameter listed in §8 ({len(params)} controls)** is addressed per §3"
                 + (f" and **EVERY sub-type listed ({len(subtypes)})** has a sonic-character entry per §4." if include_subtypes and subtypes else "."))
    lines.append("- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.")
    lines.append("- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.")
    lines.append("- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).")
    lines.append("")
    lines.append("## 3. Required Registers Per Parameter")
    lines.append("")
    lines.append("- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).")
    lines.append("- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.")
    lines.append("- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.")
    lines.append("- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).")
    lines.append("")
    if include_subtypes and subtypes:
        lines.append("## 4. Sub-types")
        lines.append("")
        lines.append(
            f"Cover all **{len(subtypes)}** sub-types listed in §8 ({len(missing_subtypes)} currently have no summary in `studio-fm9`): "
            f"real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior."
        )
        lines.append("")
    lines.append("## 5. Settings Recipes (Pro Tips)")
    lines.append("")
    lines.append("Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).")
    lines.append("")
    lines.append("## 6. Tiered Sources")
    lines.append("")
    lines.append("- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.")
    lines.append("- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).")
    lines.append("- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).")
    lines.append("")
    lines.append("## 7. Output Format")
    lines.append("")
    lines.append("Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.")
    lines.append("")
    lines.append(f"## 8. Authoritative FW {fw} Parameter & Sub-type Inventory")
    lines.append("")
    lines.append(
        f"- **Block Family:** `{block['family']}` (`{block['inventoryName']}`, Grid label `{block['gridLabel']}`, "
        f"Max instances: `{block['maxInstances']}`, Firmware `{fw}`)"
    )
    if block.get("summary"):
        lines.append(f"- **Existing Summary:** {block['summary']}")
    lines.append(f"- **Parameters in this brief:** `{len(params)}`")
    lines.append("")

    if include_subtypes and subtypes:
        lines.append(f"### Sub-types ({len(subtypes)} total)")
        lines.append("")
        for s in subtypes:
            ex_sum = (s.get("summary") or "").strip()
            tag = "" if ex_sum else " *(needs summary)*"
            lines.append(f"{s['ordinal'] + 1}. **{s['name']}**{tag}")
        lines.append("")

    lines.append(f"### Parameters ({len(params)} controls)")
    lines.append("")
    for p in params:
        unit_s = f" {p['unit']}" if p.get("unit") else ""
        if p["type"] == "enum":
            opts = [o.strip() for o in (p.get("options") or [])]
            if _should_emit_enum_values(p):
                opt_str = ", ".join(f"`{o}`" for o in opts)
                lines.append(
                    f"- **`{p['name']}`** (Label: \"{p['displayLabel']}\", pid={p['pid']}) — "
                    f"enum ({len(opts)} options) **[Document each option]**: {opt_str}"
                )
            else:
                sample = ", ".join(f"`{o}`" for o in opts[:10])
                more = f" ... ({len(opts)} total)" if len(opts) > 10 else ""
                lines.append(
                    f"- **`{p['name']}`** (Label: \"{p['displayLabel']}\", pid={p['pid']}) — "
                    f"enum ({len(opts)} options, parameter-level doc only): {sample}{more}"
                )
        else:
            taper_s = f", {p.get('taper', 'linear')} taper" if p["type"] == "cont" else ""
            lines.append(
                f"- **`{p['name']}`** (Label: \"{p['displayLabel']}\", pid={p['pid']}) — "
                f"{p['type']} `[{_fmt_num(p['min'])} .. {_fmt_num(p['max'])}{unit_s}]`{taper_s}"
            )

    lines.append("")
    return stem, "\n".join(lines)


def render_skeleton_xml(
    cat: dict[str, Any],
    block: dict[str, Any],
    split: str | None = None,
    missing_only: bool = False,
    include_subtypes: bool | None = None,
    subtypes_only: bool = False,
) -> tuple[str, str]:
    """Emits a canonical, byte-deterministic schemaVersion=2 XML skeleton."""
    params, stem, title, default_inc_sub = select_params(block, split=split, missing_only=missing_only)
    if subtypes_only:
        params = []
        stem = f"{block['inventoryName']}-subtypes"
        title = f"{block['inventoryName']} ({block['family']}) — Subtype Summaries"
        inc_sub = True
    else:
        inc_sub = default_inc_sub if include_subtypes is None else include_subtypes

    fw = cat.get("firmwareVersion", "13.00")
    today = datetime.date.today().isoformat()
    subtypes = [s for s in (block.get("subtypes") or []) if not (s.get("summary") or "").strip()] if missing_only or subtypes_only else (block.get("subtypes") or [])

    out: list[str] = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<blockdocs schemaVersion="2">',
        "  <meta>",
        f'    <block type={quoteattr(block["inventoryName"])} family={quoteattr(block["family"])}'
        + (f' split={quoteattr(split)}' if split else "")
        + "/>",
        f'    <emitted tool="fm9_docs_tooling 2" date={quoteattr(today)} firmware={quoteattr(fw)}/>',
        '    <filled model="__FILL__" date="__FILL__" dossier="__FILL__"/>',
        "  </meta>",
        "  <overview>__FILL__</overview>",
    ]

    if inc_sub and subtypes:
        out.append("  <subtypes>")
        for s in subtypes:
            out.append(f'    <subtype ordinal={quoteattr(str(s["ordinal"]))} name={quoteattr(s["name"])}>')
            out.append("      <summary>__FILL__</summary>")
            out.append("    </subtype>")
        out.append("  </subtypes>")

    if params:
        out.append(f'  <tab name={quoteattr(title)}>')
        for p in params:
            attrs = [
                f'pid={quoteattr(str(p["pid"]))}',
                f'symbol={quoteattr(p["name"])}',
                f'label={quoteattr(p["displayLabel"])}',
                f'type={quoteattr(p["type"])}',
            ]
            if p.get("unit"):
                attrs.append(f'units={quoteattr(p["unit"])}')
            if p["type"] != "enum":
                attrs.append(f'min={quoteattr(_fmt_num(p["min"]))}')
                attrs.append(f'max={quoteattr(_fmt_num(p["max"]))}')
            out.append(f'    <parameter {" ".join(attrs)}>')
            out.append("      <summary>__FILL__</summary>")
            out.append("      <technical>__FILL__</technical>")
            out.append("      <functional>__FILL__</functional>")
            out.append("      <interdependencies>__FILL__</interdependencies>")
            if _should_emit_enum_values(p):
                out.append("      <types>")
                for idx, opt in enumerate(p.get("options") or []):
                    out.append(f'        <value ordinal={quoteattr(str(idx))} painted={quoteattr(opt.strip())}>')
                    out.append("          <technical>__FILL__</technical>")
                    out.append("          <functional>__FILL__</functional>")
                    out.append("        </value>")
                out.append("      </types>")
            out.append("    </parameter>")
        out.append("  </tab>")

    min_protips = 0 if subtypes_only else 3
    out.append(f'  <protips min="{min_protips}">')
    if min_protips > 0:
        out.append("    <protip>")
        out.append("      <title>__FILL__</title>")
        out.append("      <settings>__FILL__</settings>")
        out.append("      <why>__FILL__</why>")
        out.append("    </protip>")
    out.append("  </protips>")
    out.append("  <sources>")
    out.append('    <source url="__FILL__" title="__FILL__"/>')
    out.append("  </sources>")
    out.append("</blockdocs>")
    out.append("")
    return stem, "\n".join(out)


def validate_filled_xml(skeleton_xml: str, filled_xml: str) -> tuple[list[str], list[str]]:
    """Validates a filled schemaVersion=2 XML against its emitted skeleton.

    Returns (problems, warnings). Any non-empty problems list is a hard refusal.
    """
    problems: list[str] = []
    warnings: list[str] = []

    try:
        skel = ET.fromstring(skeleton_xml)
    except ET.ParseError as e:
        return [f"Malformed skeleton XML: {e}"], []
    try:
        fill = ET.fromstring(filled_xml)
    except ET.ParseError as e:
        return [f"Malformed filled XML: {e}"], []

    if fill.tag != "blockdocs":
        problems.append(f"Root tag must be <blockdocs>, got <{fill.tag}>")
        return problems, warnings
    if fill.attrib.get("schemaVersion") != skel.attrib.get("schemaVersion"):
        problems.append(
            f"schemaVersion mismatch: expected {skel.attrib.get('schemaVersion')!r}, "
            f"got {fill.attrib.get('schemaVersion')!r}"
        )

    # Check frozen <meta><block> and <meta><emitted>
    for tag in ("block", "emitted"):
        se = skel.find(f"./meta/{tag}")
        fe = fill.find(f"./meta/{tag}")
        if fe is None:
            problems.append(f"Missing <meta><{tag}> element")
        elif se is not None and fe.attrib != se.attrib:
            problems.append(f"<meta><{tag}> attributes tampered: expected {se.attrib}, got {fe.attrib}")

    # Check complete <meta><filled> stamp
    ff = fill.find("./meta/filled")
    if ff is None:
        problems.append("Missing <meta><filled> stamp")
    else:
        for req_attr in ("model", "date", "dossier"):
            v = (ff.attrib.get(req_attr) or "").strip()
            if not v or "__FILL__" in v:
                problems.append(f"<meta><filled> missing/unfilled attribute '{req_attr}'")

    # Overview check
    ov = fill.findtext("./overview")
    if not ov or not ov.strip() or "__FILL__" in ov:
        problems.append("Missing or unfilled <overview>")

    # Subtypes structural & text check
    skel_subs = skel.findall("./subtypes/subtype")
    fill_subs = fill.findall("./subtypes/subtype")
    if len(skel_subs) != len(fill_subs):
        problems.append(f"<subtypes> count mismatch: expected {len(skel_subs)}, got {len(fill_subs)}")
    else:
        for ss, fs in zip(skel_subs, fill_subs):
            if fs.attrib != ss.attrib:
                problems.append(f"<subtype> attributes tampered: expected {ss.attrib}, got {fs.attrib}")
            stxt = fs.findtext("summary")
            if not stxt or not stxt.strip() or "__FILL__" in stxt:
                problems.append(f"Subtype {ss.attrib.get('name')!r} has blank or unfilled <summary>")

    # Tabs & parameters structural + byte-identical attribute + knowledge text check
    skel_tabs = skel.findall("./tab")
    fill_tabs = fill.findall("./tab")
    if len(skel_tabs) != len(fill_tabs):
        problems.append(f"<tab> count mismatch: expected {len(skel_tabs)}, got {len(fill_tabs)}")
    else:
        for st, ft in zip(skel_tabs, fill_tabs):
            if ft.attrib != st.attrib:
                problems.append(f"<tab> attributes tampered: expected {st.attrib}, got {ft.attrib}")
            sp_list = st.findall("./parameter")
            fp_list = ft.findall("./parameter")
            if len(sp_list) != len(fp_list):
                problems.append(
                    f"<parameter> count mismatch in tab {st.attrib.get('name')!r}: "
                    f"expected {len(sp_list)}, got {len(fp_list)}"
                )
                continue
            for sp, fp in zip(sp_list, fp_list):
                sym = sp.attrib.get("symbol", "?")
                if fp.attrib != sp.attrib:
                    problems.append(
                        f"Parameter {sym} attributes tampered: expected {sp.attrib}, got {fp.attrib}"
                    )
                for ktag in ("summary", "technical", "functional", "interdependencies"):
                    kt = fp.findtext(ktag)
                    if not kt or not kt.strip() or "__FILL__" in kt:
                        problems.append(f"Parameter {sym} has blank or unfilled <{ktag}>")

                # Check <types>/<value> exact match
                sv_list = sp.findall("./types/value")
                fv_list = fp.findall("./types/value")
                if len(sv_list) != len(fv_list):
                    problems.append(
                        f"Parameter {sym} <types><value> count mismatch: expected {len(sv_list)}, got {len(fv_list)}"
                    )
                else:
                    for sv, fv in zip(sv_list, fv_list):
                        if fv.attrib != sv.attrib:
                            problems.append(
                                f"Parameter {sym} enum <value> attributes tampered: expected {sv.attrib}, got {fv.attrib}"
                            )
                        for vtag in ("technical", "functional"):
                            vt = fv.findtext(vtag)
                            if not vt or not vt.strip() or "__FILL__" in vt:
                                problems.append(
                                    f"Parameter {sym} enum value {sv.attrib.get('painted')!r} "
                                    f"has blank or unfilled <{vtag}>"
                                )

    # Protips check
    skel_pt = skel.find("./protips")
    min_pt = int(skel_pt.attrib.get("min", "3")) if skel_pt is not None else 3
    protips = fill.findall("./protips/protip")
    if len(protips) < min_pt:
        problems.append(f"Expected at least {min_pt} <protip> entries, got {len(protips)}")
    for idx, pt in enumerate(protips, 1):
        for ptag in ("title", "settings", "why"):
            txt = pt.findtext(ptag)
            if not txt or not txt.strip() or "__FILL__" in txt:
                problems.append(f"<protip> #{idx} has blank or unfilled <{ptag}>")

    # Sources check
    sources = fill.findall("./sources/source")
    if not sources:
        problems.append("Expected at least 1 <source> entry")
    for idx, src in enumerate(sources, 1):
        for sattr in ("url", "title"):
            sv = (src.attrib.get(sattr) or "").strip()
            if not sv or "__FILL__" in sv:
                problems.append(f"<source> #{idx} has blank or unfilled '{sattr}'")

    # Final sentinel sweep anywhere in text/attributes
    if "__FILL__" in filled_xml:
        problems.append("Document still contains raw '__FILL__' sentinel text")

    return problems, warnings


def run_self_test(cat_path: Path) -> None:
    cat = load_catalog(cat_path)
    print("Running fm9_docs_tooling.py self-test...")

    # 1. Verify mega-block splits partition 100% of controllable params with zero overlap
    for fam, splits in BLOCK_SPLITS.items():
        blk = find_block(cat, fam)
        all_syms = [p["name"] for p in controllable_params(blk)]
        seen: set[str] = set()
        for sname in splits:
            sp, _, _, _ = select_params(blk, split=sname)
            sp_syms = [p["name"] for p in sp]
            overlap = seen & set(sp_syms)
            assert not overlap, f"{fam} split {sname} overlaps: {overlap}"
            assert sp_syms, f"{fam} split {sname} is empty"
            seen.update(sp_syms)
        missing = set(all_syms) - seen
        extra = seen - set(all_syms)
        assert not missing and not extra, f"{fam} split mismatch: missing={missing}, extra={extra}"
        print(f"  [OK] {fam} splits partition {len(all_syms)}/{len(all_syms)} controls cleanly")

    # 2. Determinism & double-emission identity
    wah = find_block(cat, "WAH")
    stem1, xml1 = render_skeleton_xml(cat, wah)
    stem2, xml2 = render_skeleton_xml(cat, wah)
    assert stem1 == stem2 == "Wah" and xml1 == xml2
    print("  [OK] Skeleton emission is byte-deterministic")

    # 3. Construct a valid filled variant and verify validator passes
    valid_xml = xml1.replace(
        '<filled model="__FILL__" date="__FILL__" dossier="__FILL__"/>',
        '<filled model="test-model" date="2026-12-31" dossier="docs/fm9-dossiers/Wah.md"/>',
    ).replace(
        '<source url="__FILL__" title="__FILL__"/>',
        '<source url="https://wiki.fractalaudio.com/wiki/index.php?title=Wah_block" title="Fractal Wiki: Wah Block"/>',
    ).replace(
        """    <protip>
      <title>__FILL__</title>
      <settings>__FILL__</settings>
      <why>__FILL__</why>
    </protip>""",
        """    <protip>
      <title>Classic Funk Wah</title>
      <settings>Type = Clyde\nQ = 3.5</settings>
      <why>Vocal midrange resonance cuts through funk rhythm mixes.</why>
    </protip>
    <protip>
      <title>Cocked Wah Lead</title>
      <settings>Control = 52%\nMix = 85%</settings>
      <why>Locks a nasal midrange honk for singing lead sustain.</why>
    </protip>
    <protip>
      <title>Smooth Auto-Engage</title>
      <settings>Fat = OFF\nDrive = 1.5</settings>
      <why>Adds gentle inductor grit without harsh clipping.</why>
    </protip>""",
    ).replace("__FILL__", "Grounded technical and musical documentation prose.")

    probs, _warns = validate_filled_xml(xml1, valid_xml)
    assert not probs, f"Expected valid XML to pass, got: {probs}"
    print("  [OK] Validator accepts valid filled XML")

    # 4. Tamper checks — every clause must refuse loudly
    tamper_cases = [
        ("attribute tamper", valid_xml.replace('symbol="WAH_Q"', 'symbol="WAH_FAKE"')),
        ("missing sentinel", valid_xml.replace("Grounded technical", "__FILL__", 1)),
        ("blank slot", valid_xml.replace("<summary>Grounded technical and musical documentation prose.</summary>", "<summary>   </summary>", 1)),
        ("protip shortfall", valid_xml.replace("<protip>", "<!--", 1).replace("</protip>", "-->", 1)),
        ("missing source", valid_xml.replace('<source url="https://wiki.fractalaudio.com/wiki/index.php?title=Wah_block" title="Fractal Wiki: Wah Block"/>', "")),
        ("incomplete stamp", valid_xml.replace('dossier="docs/fm9-dossiers/Wah.md"', 'dossier="__FILL__"')),
        ("malformed xml", valid_xml[:-20]),
        ("dropped param", valid_xml.replace('<parameter pid="0"', "<!--", 1).replace("</parameter>", "-->", 1)),
    ]
    for label, bad_xml in tamper_cases:
        p, _ = validate_filled_xml(xml1, bad_xml)
        assert p, f"Validator failed to reject tamper case: {label}"
    print(f"  [OK] Validator rejected all {len(tamper_cases)} tamper/defect classes")

    # 5. Brief generation check
    bstem, bmd = render_brief_markdown(cat, find_block(cat, "NAMPLAYER"))
    assert bstem == "NamPlayer" and "NAMPLAYER_TONELOC" in bmd and "## 8." in bmd
    print("  [OK] Brief generation verified (FW 13.00 NAMPLAYER)")
    print("ALL SELF-TESTS PASSED.")


def main() -> None:
    ap = argparse.ArgumentParser(description="FW 13.00-native FM9 documentation tooling.")
    ap.add_argument("--catalog", default=str(DEFAULT_CATALOG), help="Path to fm9_fw13_unified_catalog.json")
    ap.add_argument("--self-test", action="store_true", help="Run offline self-test suite")
    sub = ap.add_subparsers(dest="cmd")

    p_brief = sub.add_parser("brief", help="Generate a FW 13.00 deep-research brief for one block")
    p_brief.add_argument("family", help="Block family (e.g. AMP, MULTITAP, WAH)")
    p_brief.add_argument("--split", default=None, help="Optional split key (e.g. preamp, poweramp, eq_output)")
    p_brief.add_argument("--missing-only", action="store_true", help="Include only parameters lacking block-specific docs")
    p_brief.add_argument("--out", default=None, help="Explicit output path")

    p_skel = sub.add_parser("skeleton", help="Emit a schemaVersion=2 XML skeleton for one block")
    p_skel.add_argument("family", help="Block family")
    p_skel.add_argument("--split", default=None, help="Optional split key")
    p_skel.add_argument("--missing-only", action="store_true", help="Include only parameters lacking block-specific docs")
    p_skel.add_argument("--include-subtypes", action="store_true", help="Force-include <subtypes> entries")
    p_skel.add_argument("--subtypes-only", action="store_true", help="Emit subtype-summaries-only XML")
    p_skel.add_argument("--force", action="store_true", help="Overwrite existing XML even if filled")
    p_skel.add_argument("--out", default=None, help="Explicit output path")

    p_val = sub.add_parser("validate", help="Validate a filled XML against its emitted skeleton")
    p_val.add_argument("skeleton", help="Path to emitted skeleton XML")
    p_val.add_argument("filled", help="Path to filled XML")

    p_all = sub.add_parser("generate-all-briefs", help="Generate all Buckets B & C FW 13.00 research briefs")
    p_all.add_argument("--out-dir", default=str(DEFAULT_DOSSIERS_DIR), help="Output directory for *-brief.md")

    args = ap.parse_args()
    cat_path = Path(args.catalog)

    if args.self_test:
        run_self_test(cat_path)
        return

    if not args.cmd:
        ap.print_help()
        sys.exit(2)

    if args.cmd == "validate":
        probs, warns = validate_filled_xml(
            Path(args.skeleton).read_text(encoding="utf-8"),
            Path(args.filled).read_text(encoding="utf-8"),
        )
        for w in warns:
            print(f"WARN: {w}")
        if probs:
            print(f"VALIDATION FAILED ({len(probs)} problem(s)):")
            for p in probs:
                print(f"  - {p}")
            sys.exit(1)
        print(f"VALID: {args.filled}")
        return

    cat = load_catalog(cat_path)

    if args.cmd == "brief":
        blk = find_block(cat, args.family)
        stem, md = render_brief_markdown(cat, blk, split=args.split, missing_only=args.missing_only)
        out_path = Path(args.out) if args.out else (DEFAULT_DOSSIERS_DIR / f"{stem}-brief.md")
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(md, encoding="utf-8")
        print(f"Wrote {out_path} ({len(md)} chars)")
        return

    if args.cmd == "skeleton":
        blk = find_block(cat, args.family)
        inc_sub = True if args.include_subtypes else None
        stem, xml_txt = render_skeleton_xml(
            cat, blk, split=args.split, missing_only=args.missing_only,
            include_subtypes=inc_sub, subtypes_only=args.subtypes_only,
        )
        out_path = Path(args.out) if args.out else (DEFAULT_BLOCKDOCS_DIR / f"{stem}.xml")
        if out_path.is_file() and not args.force:
            existing = out_path.read_text(encoding="utf-8")
            if "__FILL__" not in existing:
                raise SystemExit(
                    f"Refusing to overwrite filled file {out_path} (pass --force to overwrite)"
                )
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(xml_txt, encoding="utf-8")
        print(f"Wrote {out_path} ({len(xml_txt)} chars)")
        return

    if args.cmd == "generate-all-briefs":
        out_dir = Path(args.out_dir)
        out_dir.mkdir(parents=True, exist_ok=True)
        for fam, split in ALL_RESEARCH_BRIEF_TARGETS:
            blk = find_block(cat, fam)
            stem, md = render_brief_markdown(cat, blk, split=split)
            out_path = out_dir / f"{stem}-brief.md"
            out_path.write_text(md, encoding="utf-8")
            print(f"  wrote {out_path.name:40s} ({len(md):6d} chars)")
        print(f"Generated {len(ALL_RESEARCH_BRIEF_TARGETS)} FW 13.00 briefs in {out_dir}")
        return


if __name__ == "__main__":
    main()
