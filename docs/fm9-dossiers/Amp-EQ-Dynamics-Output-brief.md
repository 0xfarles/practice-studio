# FM9 Block Dossier — Deep Research Brief: Amp — Input EQ, Output Graphic EQ, Dynamics/Compression & I/O

Generated for **Amp — Input EQ, Output Graphic EQ, Dynamics/Compression & I/O** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Amp — Input EQ, Output Graphic EQ, Dynamics/Compression & I/O** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (23 controls)** is addressed per §3.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `AMP` (`Amp`, Grid label `Amp`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Amp — component-modeled amplifier simulation, 300+ models from pristine clean to extreme gain; the heart of the tone.
- **Parameters in this brief:** `23`

### Parameters (23 controls)

- **`DISTORT_LEVEL`** (Label: "Level", pid=1) — cont `[-80 .. 20 dB]`, linear taper
- **`DISTORT_PAN`** (Label: "Pan", pid=2) — cont `[-100 .. 100]`, linear taper
- **`DISTORT_BYPASSMODE`** (Label: "Bypass Mode", pid=3) — enum (2 options) **[Document each option]**: `THRU`, `MUTE`
- **`DISTORT_INPUTSELECT`** (Label: "Input Select", pid=25) — enum (3 options) **[Document each option]**: `LEFT`, `RIGHT`, `SUM L+R`
- **`DISTORT_EQ1`** (Label: "EQ Band 1", pid=61) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ2`** (Label: "EQ Band 2", pid=62) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ3`** (Label: "EQ Band 3", pid=63) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ4`** (Label: "EQ Band 4", pid=64) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ5`** (Label: "EQ Band 5", pid=65) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ6`** (Label: "EQ Band 6", pid=66) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ7`** (Label: "EQ Band 7", pid=67) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_EQ8`** (Label: "EQ Band 8", pid=68) — cont `[-12 .. 12]`, linear taper
- **`DISTORT_INEQQ`** (Label: "Ineqq", pid=77) — cont `[0.1 .. 10]`, log taper
- **`DISTORT_INEQFREQ`** (Label: "Ineqfreq", pid=78) — cont `[100 .. 10000 Hz]`, log taper
- **`DISTORT_INEQGAIN`** (Label: "Ineqgain", pid=79) — cont `[-20 .. 20 dB]`, linear taper
- **`DISTORT_COMPRESSION`** (Label: "Compression", pid=81) — cont `[0 .. 10]`, linear taper
- **`DISTORT_THRESHOLD`** (Label: "Threshold", pid=82) — cont `[-60 .. 0 dB]`, linear taper
- **`DISTORT_EQTYPE`** (Label: "EQ Type", pid=98) — enum (11 options) **[Document each option]**: `8 BAND VAR Q`, `7 BAND VAR Q`, `5 BAND (MARK)`, `8 BAND CONST Q`, `7 BAND CONST Q`, `5 BAND CONST Q`, `5 BAND PASSIVE`, `4 BAND PASSIVE`, `3 BAND PASSIVE`, `3 BAND CONSOLE`, `JMPRE-1`
- **`DISTORT_INEQTYPE`** (Label: "Ineqtype", pid=108) — enum (4 options) **[Document each option]**: `LOWSHELF`, `PEAKING`, `HIGHSHELF`, `TILT EQ`
- **`DISTORT_COMPTYPE`** (Label: "Comptype", pid=115) — enum (3 options) **[Document each option]**: `OUTPUT`, `FEEDBACK`, `GAIN ENHANCER`
- **`DISTORT_EQPOSITION`** (Label: "EQ Location", pid=116) — enum (3 options) **[Document each option]**: `OUTPUT`, `PRE P.A.`, `INPUT`
- **`DISTORT_OUTPUTTYPE`** (Label: "Outputtype", pid=130) — enum (2 options) **[Document each option]**: `FRFR`, `SS PWR AMP + CAB`
- **`DISTORT_EQONOFF`** (Label: "Output EQ Active", pid=132) — enum (2 options) **[Document each option]**: `OFF`, `ON`
