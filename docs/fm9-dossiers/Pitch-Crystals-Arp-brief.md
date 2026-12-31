# FM9 Block Dossier — Deep Research Brief: Pitch — Crystal Echoes (Splice/Diffusion) & 16-Step Arpeggiator

Generated for **Pitch — Crystal Echoes (Splice/Diffusion) & 16-Step Arpeggiator** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Pitch — Crystal Echoes (Splice/Diffusion) & 16-Step Arpeggiator** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (36 controls)** is addressed per §3.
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

- **Block Family:** `PITCH` (`Pitch`, Grid label `Pit`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Pitch — capo, detune, harmonizers, and whammy-style shifting, intelligent or fixed.
- **Parameters in this brief:** `36`

### Parameters (36 controls)

- **`PITCH_XFADE`** (Label: "Xfade", pid=45) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_XFADETYPE`** (Label: "Xfadetype", pid=46) — enum (2 options) **[Document each option]**: `LINEAR`, `HANN`
- **`PITCH_SPLICE1`** (Label: "Splice 1", pid=47) — cont `[1 .. 2000 ms]`, linear taper
- **`PITCH_SPLICE2`** (Label: "Splice 2", pid=48) — cont `[1 .. 2000 ms]`, linear taper
- **`PITCH_STEMPO1`** (Label: "Stempo 1", pid=53) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_STEMPO2`** (Label: "Stempo 2", pid=54) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_FBTYPE`** (Label: "Fbtype", pid=55) — enum (3 options) **[Document each option]**: `DUAL`, `BOTH`, `PING-PONG`
- **`PITCH_DIRECTION`** (Label: "Direction", pid=56) — enum (2 options) **[Document each option]**: `FORWARD`, `REVERSE`
- **`PITCH_NUMSTEPS`** (Label: "Numsteps", pid=73) — numeric_enum `[2 .. 16]`
- **`PITCH_NUMREPEATS`** (Label: "Numrepeats", pid=74) — numeric_enum `[1 .. 31]`
- **`PITCH_ARPRUN`** (Label: "Arprun", pid=75) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PITCH_TEMPO`** (Label: "Tempo", pid=76) — enum (78 options, parameter-level doc only): `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT`, `1/8 TRIP` ... (78 total)
- **`PITCH_STEP1`** (Label: "Step 1", pid=77) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP2`** (Label: "Step 2", pid=78) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP3`** (Label: "Step 3", pid=79) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP4`** (Label: "Step 4", pid=80) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP5`** (Label: "Step 5", pid=81) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP6`** (Label: "Step 6", pid=82) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP7`** (Label: "Step 7", pid=83) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP8`** (Label: "Step 8", pid=84) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP9`** (Label: "Step 9", pid=85) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP10`** (Label: "Step 10", pid=86) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP11`** (Label: "Step 11", pid=87) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP12`** (Label: "Step 12", pid=88) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP13`** (Label: "Step 13", pid=89) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP14`** (Label: "Step 14", pid=90) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP15`** (Label: "Step 15", pid=91) — numeric_enum `[-24 .. 24]`
- **`PITCH_STEP16`** (Label: "Step 16", pid=92) — numeric_enum `[-24 .. 24]`
- **`PITCH_AMPSHAPE`** (Label: "Ampshape", pid=93) — enum (6 options) **[Document each option]**: `CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `SINE`
- **`PITCH_AMPALPHA`** (Label: "Ampalpha", pid=94) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_PANSHAPE`** (Label: "Panshape", pid=95) — enum (6 options) **[Document each option]**: `CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `SINE`
- **`PITCH_PANALPHA`** (Label: "Panalpha", pid=96) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_TIME1`** (Label: "Time 1", pid=97) — cont `[0 .. 250 ms]`, linear taper
- **`PITCH_TIME2`** (Label: "Time 2", pid=98) — cont `[0 .. 250 ms]`, linear taper
- **`PITCH_DIFFMIX`** (Label: "Diffusion", pid=109) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_DIFFTIME`** (Label: "Diffusion Time", pid=110) — cont `[0 .. 100 %]`, linear taper
