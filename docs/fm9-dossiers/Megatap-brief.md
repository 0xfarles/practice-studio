# FM9 Block Dossier — Deep Research Brief: Megatap (MEGATAP)

Generated for **Megatap (MEGATAP)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Megatap (MEGATAP)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (32 controls)** is addressed per §3 and **EVERY sub-type listed (22)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **22** sub-types listed in §8 (22 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `MEGATAP` (`Megatap`, Grid label `Mega`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Megatap — a 40-tap delay for rhythmic patterns and dense spatial textures.
- **Parameters in this brief:** `32`

### Sub-types (22 total)

1. **Reverb Pre-Swell** *(needs summary)*
2. **Ping-Pong Echo Verb** *(needs summary)*
3. **Diffusion Swirl** *(needs summary)*
4. **Decepticons** *(needs summary)*
5. **Reverse Reverb Echo** *(needs summary)*
6. **Lazer Zaps** *(needs summary)*
7. **Creaky** *(needs summary)*
8. **Tap Verb Plush** *(needs summary)*
9. **Tap Verb Grit** *(needs summary)*
10. **Bounce** *(needs summary)*
11. **Bounce Reverse** *(needs summary)*
12. **Motion Echoes** *(needs summary)*
13. **Staccato Spread** *(needs summary)*
14. **Tank Taps** *(needs summary)*
15. **Serpentine Swells** *(needs summary)*
16. **Late Bloomer** *(needs summary)*
17. **Brute Force Reverb** *(needs summary)*
18. **Megaverb** *(needs summary)*
19. **Gated Reverb** *(needs summary)*
20. **Take Five** *(needs summary)*
21. **Diffused Ping-Pong Echo** *(needs summary)*
22. **Echo Room** *(needs summary)*

### Parameters (32 controls)

- **`MEGATAP_INGAIN`** (Label: "Input Gain", pid=0) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_MASTERLVL`** (Label: "Masterlvl", pid=1) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_TIME`** (Label: "Release Time", pid=2) — cont `[1 .. 4000 ms]`, linear taper
- **`MEGATAP_NUMTAPS`** (Label: "Numtaps", pid=3) — numeric_enum `[1 .. 64]`
- **`MEGATAP_PREDELAY`** (Label: "Predelay", pid=4) — cont `[0 .. 1000 ms]`, linear taper
- **`MEGATAP_TIMESHAPE`** (Label: "Shape", pid=5) — enum (4 options) **[Document each option]**: `EXP/LOG`, `SIGMOID`, `COSINE`, `SINE`
- **`MEGATAP_TIMEALPHA`** (Label: "Timealpha", pid=6) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_AMPSHAPE`** (Label: "Ampshape", pid=7) — enum (7 options) **[Document each option]**: `CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `COSINE`, `SINE`
- **`MEGATAP_AMPALPHA`** (Label: "Ampalpha", pid=8) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_PANSHAPE`** (Label: "Panshape", pid=9) — enum (7 options) **[Document each option]**: `CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `COSINE`, `SINE`
- **`MEGATAP_PANALPHA`** (Label: "Panalpha", pid=10) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_RANDOM`** (Label: "Random", pid=11) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_DIFFMIX`** (Label: "Diffusion", pid=12) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_DIFFTIME`** (Label: "Time", pid=13) — cont `[1 .. 100 %]`, linear taper
- **`MEGATAP_ENVTHRESH`** (Label: "Threshold", pid=14) — cont `[-100 .. 0 dB]`, linear taper
- **`MEGATAP_ENVATTACK`** (Label: "Attack Time", pid=15) — cont `[10 .. 10000 ms]`, log taper
- **`MEGATAP_ENVRELEASE`** (Label: "Envrelease", pid=16) — cont `[1 .. 1000 ms]`, log taper
- **`MEGATAP_MIX`** (Label: "Mix", pid=17) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_LEVEL`** (Label: "Master Level", pid=18) — cont `[-80 .. 20 dB]`, linear taper
- **`MEGATAP_PAN`** (Label: "Pan", pid=19) — cont `[-100 .. 100]`, linear taper
- **`MEGATAP_BYPASSMODE`** (Label: "Bypass Mode", pid=20) — enum (5 options) **[Document each option]**: `THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`
- **`MEGATAP_INPUTSELECT`** (Label: "Input Select", pid=23) — enum (3 options) **[Document each option]**: `L+R`, `LEFT`, `RIGHT`
- **`MEGATAP_FEEDBACK`** (Label: "Feedback Tap", pid=24) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_FDBKTAP`** (Label: "Fdbktap", pid=25) — numeric_enum `[1 .. 32]`
- **`MEGATAP_LOWCUT`** (Label: "Low Cut Frequency", pid=26) — cont `[20 .. 2000 Hz]`, log taper
- **`MEGATAP_HICUT`** (Label: "High Cut Frequency", pid=27) — cont `[200 .. 20000 Hz]`, log taper
- **`MEGATAP_TYPE`** (Label: "Type", pid=28) — enum (22 options, parameter-level doc only): `Reverb Pre-Swell`, `Ping-Pong Echo Verb`, `Diffusion Swirl`, `Decepticons`, `Reverse Reverb Echo`, `Lazer Zaps`, `Creaky`, `Tap Verb Plush`, `Tap Verb Grit`, `Bounce` ... (22 total)
- **`MEGATAP_SPREAD`** (Label: "Spread", pid=29) — cont `[-200 .. 200 %]`, linear taper
- **`MEGATAP_AMPRAND`** (Label: "Amprand", pid=30) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_DIFFRATE`** (Label: "LFO Rate", pid=31) — cont `[0.1 .. 10 Hz]`, log taper
- **`MEGATAP_DIFFDEPTH`** (Label: "LFO Depth", pid=32) — cont `[0 .. 100 %]`, linear taper
- **`MEGATAP_KILLDRY`** (Label: "Kill Dry", pid=34) — enum (2 options) **[Document each option]**: `OFF`, `ON`
