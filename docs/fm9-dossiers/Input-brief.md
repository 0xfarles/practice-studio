# FM9 Block Dossier — Deep Research Brief: Input (INPUT)

Generated for **Input (INPUT)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Input (INPUT)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (8 controls)** is addressed per §3 and **EVERY sub-type listed (3)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **3** sub-types listed in §8 (3 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `INPUT` (`Input`, Grid label `In`, Max instances: `4`, Firmware `13.00`)
- **Existing Summary:** Input — brings the physical input signal onto the grid; includes the input noise gate.
- **Parameters in this brief:** `8`

### Sub-types (3 total)

1. **CLASSIC** *(needs summary)*
2. **INTELLIGENT** *(needs summary)*
3. **NOISE REDUCER** *(needs summary)*

### Parameters (8 controls)

- **`INPUT_THRESH`** (Label: "Threshold", pid=0) — cont `[-100 .. 0 dB]`, linear taper
- **`INPUT_RATIO`** (Label: "Ratio", pid=1) — cont `[1 .. 20 ms]`, log taper
- **`INPUT_RELEASE`** (Label: "Release", pid=2) — cont `[10 .. 1000 ms]`, log taper
- **`INPUT_ATTACK`** (Label: "Attack", pid=3) — cont `[0.1 .. 100 ms]`, log taper
- **`INPUT_Z`** (Label: "Z", pid=4) — enum (13 options) **[Document each option]**: `AUTO:`, `1M`, `1M+CAP`, `230K`, `230K+CAP`, `90K`, `90K+CAP`, `70K`, `70K+CAP`, `32K`, `32K+CAP`, `22K`, `22K+CAP`
- **`INPUT_LEVEL`** (Label: "Level", pid=5) — cont `[-40 .. 40 dB]`, linear taper
- **`INPUT_TYPE`** (Label: "Gate Type", pid=7) — enum (3 options) **[Document each option]**: `CLASSIC`, `INTELLIGENT`, `NOISE REDUCER`
- **`INPUT_MODE`** (Label: "Mode", pid=9) — enum (2 options) **[Document each option]**: `EASY`, `ADVANCED`
