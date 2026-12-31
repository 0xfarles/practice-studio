# FM9 Block Dossier — Deep Research Brief: Multiplexer (MUX)

Generated for **Multiplexer (MUX)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Multiplexer (MUX)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (5 controls)** is addressed per §3.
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

- **Block Family:** `MUX` (`Multiplexer`, Grid label `Mux`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Multiplexer — routes one of several inputs to the output; an input selector switch.
- **Parameters in this brief:** `5`

### Parameters (5 controls)

- **`MULTIPLEXER_INPUTSEL`** (Label: "Input Select", pid=0) — enum (11 options) **[Document each option]**: `ROW 1`, `ROW 2`, `ROW 3`, `ROW 4`, `ROW 5`, `ROW 6`, `INPUT 1`, `INPUT 2`, `INPUT 3`, `USB 5/6`, `USB 7/8`
- **`MULTIPLEXER_INPUTMODE`** (Label: "Inputmode", pid=1) — enum (4 options) **[Document each option]**: `STEREO`, `LEFT`, `RIGHT`, `SUM L+R`
- **`MULTIPLEXER_LEVEL`** (Label: "Level", pid=2) — cont `[-80 .. 20 dB]`, linear taper
- **`MULTIPLEXER_PAN`** (Label: "Pan", pid=3) — cont `[-100 .. 100]`, linear taper
- **`MULTIPLEXER_BYPASSMODE`** (Label: "Bypass Mode", pid=4) — enum (2 options) **[Document each option]**: `THRU`, `MUTE`
