# FM9 Block Dossier — Deep Research Brief: NamPlayer (NAMPLAYER)

Generated for **NamPlayer (NAMPLAYER)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **NamPlayer (NAMPLAYER)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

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

- **Block Family:** `NAMPLAYER` (`NamPlayer`, Grid label `NAM`, Max instances: `2`, Firmware `13.00`)
- **Parameters in this brief:** `23`

### Parameters (23 controls)

- **`NAMPLAYER_LEVEL`** (Label: "Level", pid=1) — cont `[-80 .. 20 dB]`, linear taper
- **`NAMPLAYER_PAN`** (Label: "Pan", pid=2) — cont `[-100 .. 100]`, linear taper
- **`NAMPLAYER_BYPASSMODE`** (Label: "Bypass Mode", pid=3) — enum (2 options) **[Document each option]**: `THRU`, `MUTE`
- **`NAMPLAYER_TYPE`** (Label: "Type", pid=10) — enum (51 options, parameter-level doc only): `Archean LD Gain BAL2`, `Bad Kitty ER30 Edge BAL`, `Brit JM45-DR I Beano Crunch BAL`, `Brit JM45-RS I Crunch BAL2`, `Brit SA100 I Edge BAL`, `Brit SB67 I Crunch2 BAL`, `Carstone Race BC Sig Lead FAT2`, `Class-A 30W TB Crunch BAL`, `Deluxe 6G3 BR Crunch BRI`, `Deluxe Verb Clean BAL2` ... (51 total)
- **`NAMPLAYER_INGAIN`** (Label: "Input Gain", pid=11) — cont `[-20 .. 20 dB]`, linear taper
- **`NAMPLAYER_POLARITY`** (Label: "Polarity", pid=12) — enum (2 options) **[Document each option]**: `NORMAL`, `INVERT`
- **`NAMPLAYER_TONELOC`** (Label: "Toneloc", pid=13) — enum (3 options) **[Document each option]**: `PRE`, `POST`, `OFF`
- **`NAMPLAYER_TONETYPE`** (Label: "Tonetype", pid=14) — enum (12 options) **[Document each option]**: `ACTIVE`, `BROWNFACE`, `BLACKFACE`, `BASSGUY`, `TOP BOOST`, `PLEXI`, `USA MARK IV`, `USA PRE LD2`, `RECTO ORANGE`, `RECTO RED`, `SKYLINE`, `PVH 6160`
- **`NAMPLAYER_BASS`** (Label: "Bass", pid=15) — cont `[0 .. 10]`, linear taper
- **`NAMPLAYER_MID`** (Label: "Mid", pid=16) — cont `[0 .. 10]`, linear taper
- **`NAMPLAYER_TREBLE`** (Label: "Treble", pid=17) — cont `[0 .. 10]`, linear taper
- **`NAMPLAYER_INPUTSELECT`** (Label: "Input Select", pid=18) — enum (3 options) **[Document each option]**: `LEFT`, `RIGHT`, `SUM L+R`
- **`NAMPLAYER_BRIGHT`** (Label: "Bright", pid=19) — cont `[-10 .. 10]`, linear taper
- **`NAMPLAYER_BRIGHTCAP`** (Label: "Bright Cap", pid=20) — cont `[10 .. 10000 pF]`, log taper
- **`NAMPLAYER_EQ1`** (Label: "EQ Band 1", pid=23) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ2`** (Label: "EQ Band 2", pid=24) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ3`** (Label: "EQ Band 3", pid=25) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ4`** (Label: "EQ Band 4", pid=26) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ5`** (Label: "EQ Band 5", pid=27) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ6`** (Label: "EQ Band 6", pid=28) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ7`** (Label: "EQ Band 7", pid=29) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQ8`** (Label: "EQ Band 8", pid=30) — cont `[-12 .. 12]`, linear taper
- **`NAMPLAYER_EQTYPE`** (Label: "EQ Type", pid=31) — enum (2 options) **[Document each option]**: `8 Band`, `5 Band`
