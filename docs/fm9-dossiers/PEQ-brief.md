# FM9 Block Dossier — Deep Research Brief: PEQ (PEQ)

Generated for **PEQ (PEQ)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **PEQ (PEQ)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (30 controls)** is addressed per §3.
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

- **Block Family:** `PEQ` (`PEQ`, Grid label `PEQ`, Max instances: `4`, Firmware `13.00`)
- **Existing Summary:** Parametric EQ — 5 fully sweepable bands for precise, surgical tone control.
- **Parameters in this brief:** `30`

### Parameters (30 controls)

- **`PEQ_FREQ1`** (Label: "Frequency 1", pid=0) — cont `[20 .. 2000 Hz]`, log taper
- **`PEQ_FREQ2`** (Label: "Frequency 2", pid=1) — cont `[100 .. 10000 Hz]`, log taper
- **`PEQ_FREQ3`** (Label: "Frequency 3", pid=2) — cont `[100 .. 10000 Hz]`, log taper
- **`PEQ_FREQ4`** (Label: "Frequency 4", pid=3) — cont `[100 .. 10000 Hz]`, log taper
- **`PEQ_FREQ5`** (Label: "Frequency 5", pid=4) — cont `[200 .. 20000 Hz]`, log taper
- **`PEQ_Q1`** (Label: "Q 1", pid=5) — cont `[0.1 .. 10]`, log taper
- **`PEQ_Q2`** (Label: "Q 2", pid=6) — cont `[0.1 .. 10]`, log taper
- **`PEQ_Q3`** (Label: "Q 3", pid=7) — cont `[0.1 .. 10]`, log taper
- **`PEQ_Q4`** (Label: "Q 4", pid=8) — cont `[0.1 .. 10]`, log taper
- **`PEQ_Q5`** (Label: "Q 5", pid=9) — cont `[0.1 .. 10]`, log taper
- **`PEQ_GAIN1`** (Label: "Gain 1", pid=10) — cont `[-20 .. 20 dB]`, linear taper
- **`PEQ_GAIN2`** (Label: "Gain 2", pid=11) — cont `[-20 .. 20 dB]`, linear taper
- **`PEQ_GAIN3`** (Label: "Gain 3", pid=12) — cont `[-20 .. 20 dB]`, linear taper
- **`PEQ_GAIN4`** (Label: "Gain 4", pid=13) — cont `[-20 .. 20 dB]`, linear taper
- **`PEQ_GAIN5`** (Label: "Gain 5", pid=14) — cont `[-20 .. 20 dB]`, linear taper
- **`PEQ_TYPE1`** (Label: "Type 1", pid=15) — enum (5 options) **[Document each option]**: `Shelving`, `Peaking`, `Blocking`, `Shelving 2`, `Peaking 2`
- **`PEQ_TYPE2`** (Label: "Type 2", pid=16) — enum (4 options) **[Document each option]**: `Peaking`, `Shelving`, `Shelving 2`, `Peaking 2`
- **`PEQ_TYPE3`** (Label: "Type 3", pid=17) — enum (2 options) **[Document each option]**: `Peaking`, `Peaking 2`
- **`PEQ_TYPE4`** (Label: "Type 4", pid=18) — enum (4 options) **[Document each option]**: `Peaking`, `Shelving`, `Shelving 2`, `Peaking 2`
- **`PEQ_TYPE5`** (Label: "Type 5", pid=19) — enum (5 options) **[Document each option]**: `Shelving`, `Peaking`, `Blocking`, `Shelving 2`, `Peaking 2`
- **`PEQ_LEVEL`** (Label: "Level", pid=20) — cont `[-80 .. 20 dB]`, linear taper
- **`PEQ_PAN`** (Label: "Pan", pid=21) — cont `[-100 .. 100]`, linear taper
- **`PEQ_BYPASSMODE`** (Label: "Bypass Mode", pid=22) — enum (2 options) **[Document each option]**: `THRU`, `MUTE`
- **`PEQ_SOLO1`** (Label: "Solo 1", pid=25) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PEQ_SOLO2`** (Label: "Solo 2", pid=26) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PEQ_SOLO3`** (Label: "Solo 3", pid=27) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PEQ_SOLO4`** (Label: "Solo 4", pid=28) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PEQ_SOLO5`** (Label: "Solo 5", pid=29) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PEQ_LOWSLOPE`** (Label: "Low Cut Slope", pid=30) — enum (6 options) **[Document each option]**: `6 dB/OCT`, `12 dB/OCT`, `18 dB/OCT`, `24 dB/OCT`, `30 dB/OCT`, `36 dB/OCT`
- **`PEQ_HIGHSLOPE`** (Label: "High Cut Slope", pid=31) — enum (6 options) **[Document each option]**: `6 dB/OCT`, `12 dB/OCT`, `18 dB/OCT`, `24 dB/OCT`, `30 dB/OCT`, `36 dB/OCT`
