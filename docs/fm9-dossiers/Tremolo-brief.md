# FM9 Block Dossier — Deep Research Brief: Tremolo (TREMOLO)

Generated for **Tremolo (TREMOLO)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Tremolo (TREMOLO)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (18 controls)** is addressed per §3 and **EVERY sub-type listed (7)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **7** sub-types listed in §8 (7 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `TREMOLO` (`Tremolo`, Grid label `Trem`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Tremolo/Panner — rhythmic volume pulsing or auto-panning, classic to extreme.
- **Parameters in this brief:** `18`

### Sub-types (7 total)

1. **VCA Trem** *(needs summary)*
2. **Panner** *(needs summary)*
3. **Bias Trem** *(needs summary)*
4. **Harmonic Trem** *(needs summary)*
5. **Optical Trem 1** *(needs summary)*
6. **Optical Trem 2** *(needs summary)*
7. **Neon Trem** *(needs summary)*

### Parameters (18 controls)

- **`TREMOLO_TYPE`** (Label: "Type", pid=0) — enum (7 options) **[Document each option]**: `VCA Trem`, `Panner`, `Bias Trem`, `Harmonic Trem`, `Optical Trem 1`, `Optical Trem 2`, `Neon Trem`
- **`TREMOLO_LFOTYPE`** (Label: "LFO Type", pid=1) — enum (10 options) **[Document each option]**: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`TREMOLO_RATE`** (Label: "Rate", pid=2) — cont `[0.2 .. 20 Hz]`, log taper
- **`TREMOLO_DEPTH`** (Label: "Depth", pid=3) — cont `[0 .. 100 %]`, linear taper
- **`TREMOLO_DUTY`** (Label: "Duty", pid=4) — cont `[1 .. 99 %]`, linear taper
- **`TREMOLO_TEMPO`** (Label: "Tempo", pid=5) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`TREMOLO_LEVEL`** (Label: "Level", pid=7) — cont `[-80 .. 20 dB]`, linear taper
- **`TREMOLO_PAN`** (Label: "Pan", pid=8) — cont `[-100 .. 100]`, linear taper
- **`TREMOLO_BYPASSMODE`** (Label: "Bypass Mode", pid=9) — enum (2 options) **[Document each option]**: `THRU`, `MUTE`
- **`TREMOLO_PHASE`** (Label: "Phase", pid=11) — cont `[0 .. 180 deg]`, linear taper
- **`TREMOLO_WIDTH`** (Label: "Width", pid=12) — cont `[0 .. 400 %]`, linear taper
- **`TREMOLO_CENTER`** (Label: "Center", pid=13) — cont `[-100 .. 100]`, linear taper
- **`TREMOLO_STARTPHASE`** (Label: "Startphase", pid=15) — cont `[0 .. 180 deg]`, linear taper
- **`TREMOLO_ORDER`** (Label: "Order", pid=16) — enum (3 options) **[Document each option]**: `6 dB/oct`, `12 dB/oct`, `24 dB/oct`
- **`TREMOLO_XOVER`** (Label: "Xover", pid=17) — cont `[200 .. 2000 Hz]`, log taper
- **`TREMOLO_THRESH`** (Label: "Threshold", pid=18) — cont `[-60 .. 20 dB]`, linear taper
- **`TREMOLO_BETA`** (Label: "Beta", pid=20) — cont `[0.1 .. 99.9 %]`, linear taper
- **`TREMOLO_DUCKING`** (Label: "Ducking", pid=21) — cont `[0 .. 10]`, linear taper
