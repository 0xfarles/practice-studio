# FM9 Block Dossier — Deep Research Brief: Looper (LOOPER)

Generated for **Looper (LOOPER)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Looper (LOOPER)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (22 controls)** is addressed per §3.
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

- **Block Family:** `LOOPER` (`Looper`, Grid label `Lpr`, Max instances: `1`, Firmware `13.00`)
- **Existing Summary:** Looper — record, overdub, and replay phrases with remote control options.
- **Parameters in this brief:** `22`

### Parameters (22 controls)

- **`LOOPER_PLAYLEVEL`** (Label: "Playlevel", pid=0) — cont `[-60 .. 0 dB]`, linear taper
- **`LOOPER_DUBLEVEL`** (Label: "Dublevel", pid=1) — cont `[-60 .. 0 dB]`, linear taper
- **`LOOPER_PAN`** (Label: "Pan", pid=2) — cont `[-100 .. 100]`, linear taper
- **`LOOPER_BYPASSMODE`** (Label: "Bypass Mode", pid=3) — enum (3 options) **[Document each option]**: `THRU`, `MUTE FX OUT`, `MUTE OUT`
- **`LOOPER_LOWCUT`** (Label: "Low Cut", pid=5) — cont `[20 .. 2000 Hz]`, log taper
- **`LOOPER_HICUT`** (Label: "High Cut", pid=6) — cont `[200 .. 20000 Hz]`, log taper
- **`LOOPER_REVERSE`** (Label: "Reverse", pid=7) — numeric_enum `[0 .. 1]`
- **`LOOPER_RECORD`** (Label: "Record", pid=8) — cont `[0 .. 0]`, linear taper
- **`LOOPER_PLAY`** (Label: "Play", pid=9) — cont `[0 .. 0]`, linear taper
- **`LOOPER_UNDO`** (Label: "Undo", pid=10) — cont `[0 .. 0]`, linear taper
- **`LOOPER_ONCE`** (Label: "Once", pid=11) — cont `[0 .. 0]`, linear taper
- **`LOOPER_DUB`** (Label: "Dub", pid=12) — cont `[0 .. 0]`, linear taper
- **`LOOPER_DRYLEVEL`** (Label: "Drylevel", pid=13) — cont `[-60 .. 0 dB]`, linear taper
- **`LOOPER_STOP`** (Label: "Stop", pid=14) — cont `[0 .. 0]`, linear taper
- **`LOOPER_THRESH`** (Label: "Threshold", pid=15) — cont `[-80 .. 20 dB]`, linear taper
- **`LOOPER_START_TRIM`** (Label: "Start Trim", pid=16) — cont `[0 .. 99 %]`, linear taper
- **`LOOPER_END_TRIM`** (Label: "End Trim", pid=17) — cont `[0 .. 100 %]`, linear taper
- **`LOOPER_QUANTIZE`** (Label: "Quantize", pid=18) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`LOOPER_RECORDMODE`** (Label: "Recordmode", pid=19) — enum (3 options) **[Document each option]**: `OVERDUB`, `PLAY`, `STOP`
- **`LOOPER_HALF`** (Label: "Half", pid=20) — enum (2 options) **[Document each option]**: `FULL`, `HALF`
- **`LOOPER_XFADE`** (Label: "Xfade", pid=21) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`LOOPER_MAXTIME`** (Label: "Maxtime", pid=23) — cont `[0.1 .. 120]`, linear taper
