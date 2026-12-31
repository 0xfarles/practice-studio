# FM9 Block Dossier — Deep Research Brief: Wah (WAH)

Generated for **Wah (WAH)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Wah (WAH)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (23 controls)** is addressed per §3 and **EVERY sub-type listed (9)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **9** sub-types listed in §8 (9 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `WAH` (`Wah`, Grid label `Wah`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Wah — the essential rocking filter, multiple classic voicings.
- **Parameters in this brief:** `23`

### Sub-types (9 total)

1. **FAS Wah** *(needs summary)*
2. **Clyde** *(needs summary)*
3. **Cry Babe** *(needs summary)*
4. **VX846** *(needs summary)*
5. **Color-Tone** *(needs summary)*
6. **Funk Wah** *(needs summary)*
7. **Mortal** *(needs summary)*
8. **VX845** *(needs summary)*
9. **Paragon** *(needs summary)*

### Parameters (23 controls)

- **`WAH_TYPE`** (Label: "Type", pid=0) — enum (9 options) **[Document each option]**: `FAS Wah`, `Clyde`, `Cry Babe`, `VX846`, `Color-Tone`, `Funk Wah`, `Mortal`, `VX845`, `Paragon`
- **`WAH_FSTART`** (Label: "Fstart", pid=1) — cont `[100 .. 1000 Hz]`, log taper
- **`WAH_FSTOP`** (Label: "Fstop", pid=2) — cont `[500 .. 5000 Hz]`, log taper
- **`WAH_Q`** (Label: "Q", pid=3) — cont `[20 .. 200]`, linear taper
- **`WAH_TRACK`** (Label: "Track", pid=4) — cont `[0 .. 10]`, linear taper
- **`WAH_CONTROL`** (Label: "Control", pid=5) — cont `[0 .. 10]`, linear taper
- **`WAH_LEVEL`** (Label: "Level", pid=6) — cont `[-80 .. 20 dB]`, linear taper
- **`WAH_PAN`** (Label: "Pan", pid=7) — cont `[-100 .. 100]`, linear taper
- **`WAH_BYPASSMODE`** (Label: "Bypass Mode", pid=8) — enum (2 options) **[Document each option]**: `THRU`, `MUTE`
- **`WAH_MIX`** (Label: "Mix", pid=9) — cont `[0 .. 10]`, linear taper
- **`WAH_DRIVE`** (Label: "Drive", pid=10) — cont `[0.1 .. 10]`, linear taper
- **`WAH_TAPER`** (Label: "Taper", pid=11) — enum (6 options) **[Document each option]**: `LINEAR`, `LOG 30A`, `LOG 20A`, `LOG 15A`, `LOG 10A`, `LOG 5A`
- **`WAH_BIAS`** (Label: "Bias", pid=13) — cont `[0 .. 10]`, linear taper
- **`WAH_HPF`** (Label: "Hpf", pid=14) — cont `[20 .. 2000 Hz]`, log taper
- **`WAH_EQON`** (Label: "Eqon", pid=15) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`WAH_EQ1`** (Label: "EQ Band 1", pid=16) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ2`** (Label: "EQ Band 2", pid=17) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ3`** (Label: "EQ Band 3", pid=18) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ4`** (Label: "EQ Band 4", pid=19) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ5`** (Label: "EQ Band 5", pid=20) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ6`** (Label: "EQ Band 6", pid=21) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ7`** (Label: "EQ Band 7", pid=22) — cont `[-12 .. 12]`, linear taper
- **`WAH_EQ8`** (Label: "EQ Band 8", pid=23) — cont `[-12 .. 12]`, linear taper
