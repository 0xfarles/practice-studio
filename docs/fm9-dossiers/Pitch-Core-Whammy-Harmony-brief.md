# FM9 Block Dossier — Deep Research Brief: Pitch — Core Pitch, Virtual Capo, Whammy, Detune, Harmony & Formant

Generated for **Pitch — Core Pitch, Virtual Capo, Whammy, Detune, Harmony & Formant** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Pitch — Core Pitch, Virtual Capo, Whammy, Detune, Harmony & Formant** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (76 controls)** is addressed per §3 and **EVERY sub-type listed (16)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **16** sub-types listed in §8 (16 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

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
- **Parameters in this brief:** `76`

### Sub-types (16 total)

1. **Dual Detune** *(needs summary)*
2. **Quad Detune** *(needs summary)*
3. **Dual Chromatic** *(needs summary)*
4. **Quad Chromatic** *(needs summary)*
5. **Dual Diatonic** *(needs summary)*
6. **Quad Diatonic** *(needs summary)*
7. **Classic Whammy** *(needs summary)*
8. **Octave Divider** *(needs summary)*
9. **Crystal Echoes** *(needs summary)*
10. **Advanced Whammy** *(needs summary)*
11. **Arpeggiator** *(needs summary)*
12. **Custom Shifter** *(needs summary)*
13. **Quad Chromatic Delay** *(needs summary)*
14. **Quad Diatonic Delay** *(needs summary)*
15. **Virtual Capo** *(needs summary)*
16. **Dual Detune Delay** *(needs summary)*

### Parameters (76 controls)

- **`PITCH_TYPE`** (Label: "Type", pid=0) — enum (16 options) **[Document each option]**: `Dual Detune`, `Quad Detune`, `Dual Chromatic`, `Quad Chromatic`, `Dual Diatonic`, `Quad Diatonic`, `Classic Whammy`, `Octave Divider`, `Crystal Echoes`, `Advanced Whammy`, `Arpeggiator`, `Custom Shifter`, `Quad Chromatic Delay`, `Quad Diatonic Delay`, `Virtual Capo`, `Dual Detune Delay`
- **`PITCH_PITCHMODE`** (Label: "Pitchmode", pid=1) — enum (6 options) **[Document each option]**: `UP 1 OCT`, `DOWN 1 OCT`, `UP 2 OCT`, `DOWN 2 OCT`, `UP|DN 1 OCT`, `UP|DN 2 OCT`
- **`PITCH_CTRL`** (Label: "Ctrl", pid=2) — cont `[-100 .. 100 %]`, linear taper
- **`PITCH_UCTRL`** (Label: "Uctrl", pid=3) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_HARM1`** (Label: "Harm 1", pid=4) — enum (49 options, parameter-level doc only): `-25`, `-24`, `-23`, `-22`, `-21`, `-20`, `-19`, `-18`, `-17`, `-16` ... (49 total)
- **`PITCH_HARM2`** (Label: "Harm 2", pid=5) — enum (49 options, parameter-level doc only): `-25`, `-24`, `-23`, `-22`, `-21`, `-20`, `-19`, `-18`, `-17`, `-16` ... (49 total)
- **`PITCH_HARM3`** (Label: "Harm 3", pid=6) — enum (49 options, parameter-level doc only): `-25`, `-24`, `-23`, `-22`, `-21`, `-20`, `-19`, `-18`, `-17`, `-16` ... (49 total)
- **`PITCH_HARM4`** (Label: "Harm 4", pid=7) — enum (49 options, parameter-level doc only): `-25`, `-24`, `-23`, `-22`, `-21`, `-20`, `-19`, `-18`, `-17`, `-16` ... (49 total)
- **`PITCH_KEY`** (Label: "Key", pid=8) — enum (12 options) **[Document each option]**: `A`, `Bb`, `B`, `C`, `Db`, `D`, `Eb`, `E`, `F`, `Gb`, `G`, `Ab`
- **`PITCH_SCALE`** (Label: "Scale", pid=9) — enum (18 options) **[Document each option]**: `IONIAN MAJ`, `DORIAN`, `PHRYGIAN`, `LYDIAN`, `MIXOLYDIAN`, `AEOLIAN MIN`, `LOCRIAN`, `MEL. MINOR`, `HARM. MINOR`, `DIMINISHED`, `WHOLE TONE`, `DOM. SEVEN`, `DIM. WHOLE`, `PENTA. MAJ`, `PENTA. MIN`, `BLUES`, `CHROMATIC`, `CUSTOM`
- **`PITCH_QUANTIZE`** (Label: "Quantize", pid=10) — enum (2 options) **[Document each option]**: `SMOOTH`, `STEPPED`
- **`PITCH_DETUNE1`** (Label: "Detune 1", pid=11) — cont `[-50 .. 50]`, linear taper
- **`PITCH_DETUNE2`** (Label: "Detune 2", pid=12) — cont `[-50 .. 50]`, linear taper
- **`PITCH_DETUNE3`** (Label: "Detune 3", pid=13) — cont `[-50 .. 50]`, linear taper
- **`PITCH_DETUNE4`** (Label: "Detune 4", pid=14) — cont `[-50 .. 50]`, linear taper
- **`PITCH_SHIFT1`** (Label: "Shift 1", pid=15) — numeric_enum `[-24 .. 24]`
- **`PITCH_SHIFT2`** (Label: "Shift 2", pid=16) — numeric_enum `[-24 .. 24]`
- **`PITCH_SHIFT3`** (Label: "Shift 3", pid=17) — numeric_enum `[-24 .. 24]`
- **`PITCH_SHIFT4`** (Label: "Shift 4", pid=18) — numeric_enum `[-24 .. 24]`
- **`PITCH_LEVEL1`** (Label: "Level 1", pid=19) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_LEVEL2`** (Label: "Level 2", pid=20) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_LEVEL3`** (Label: "Level 3", pid=21) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_LEVEL4`** (Label: "Level 4", pid=22) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_PAN1`** (Label: "Pan 1", pid=23) — cont `[-100 .. 100]`, linear taper
- **`PITCH_PAN2`** (Label: "Pan 2", pid=24) — cont `[-100 .. 100]`, linear taper
- **`PITCH_PAN3`** (Label: "Pan 3", pid=25) — cont `[-100 .. 100]`, linear taper
- **`PITCH_PAN4`** (Label: "Pan 4", pid=26) — cont `[-100 .. 100]`, linear taper
- **`PITCH_DELAY1`** (Label: "Delay 1", pid=27) — cont `[0 .. 2000 ms]`, linear taper
- **`PITCH_DELAY2`** (Label: "Delay 2", pid=28) — cont `[0 .. 2000 ms]`, linear taper
- **`PITCH_DELAY3`** (Label: "Delay 3", pid=29) — cont `[0 .. 2000 ms]`, linear taper
- **`PITCH_DELAY4`** (Label: "Delay 4", pid=30) — cont `[0 .. 2000 ms]`, linear taper
- **`PITCH_FEEDBACK1`** (Label: "Feedback 1", pid=31) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_FEEDBACK2`** (Label: "Feedback 2", pid=32) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_FEEDBACK3`** (Label: "Feedback 3", pid=33) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_FEEDBACK4`** (Label: "Feedback 4", pid=34) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_TRACKMODE`** (Label: "Trackmode", pid=35) — enum (2 options) **[Document each option]**: `NOTES`, `CHORDS`
- **`PITCH_TRACKING`** (Label: "Tracking", pid=36) — cont `[0 .. 10]`, linear taper
- **`PITCH_MIX`** (Label: "Mix", pid=38) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_LEVEL`** (Label: "Level", pid=39) — cont `[-80 .. 20 dB]`, linear taper
- **`PITCH_PAN`** (Label: "Pan", pid=40) — cont `[-100 .. 100]`, linear taper
- **`PITCH_BYPASSMODE`** (Label: "Bypass Mode", pid=41) — enum (5 options) **[Document each option]**: `THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`
- **`PITCH_GAIN`** (Label: "Gain", pid=43) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_DTEMPO1`** (Label: "Dtempo 1", pid=49) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_DTEMPO2`** (Label: "Dtempo 2", pid=50) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_DTEMPO3`** (Label: "Dtempo 3", pid=51) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_DTEMPO4`** (Label: "Dtempo 4", pid=52) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_LPFREQ`** (Label: "High Cut Freq", pid=57) — cont `[200 .. 20000 Hz]`, log taper
- **`PITCH_GLIDE`** (Label: "Glide", pid=58) — cont `[1 .. 1000 ms]`, log taper
- **`PITCH_MDELAY`** (Label: "Mdelay", pid=59) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_MFDBK`** (Label: "Mfdbk", pid=60) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_MPAN`** (Label: "Mpan", pid=61) — cont `[-100 .. 100 %]`, linear taper
- **`PITCH_MLEVEL`** (Label: "Mlevel", pid=62) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_CUSTOMNOTES`** (Label: "Customnotes", pid=63) — numeric_enum `[4 .. 8]`
- **`PITCH_NOTE2`** (Label: "Note 2", pid=64) — cont `[1 .. 6]`, linear taper
- **`PITCH_NOTE3`** (Label: "Note 3", pid=65) — cont `[2 .. 7]`, linear taper
- **`PITCH_NOTE4`** (Label: "Note 4", pid=66) — cont `[3 .. 8]`, linear taper
- **`PITCH_NOTE5`** (Label: "Note 5", pid=67) — cont `[4 .. 9]`, linear taper
- **`PITCH_NOTE6`** (Label: "Note 6", pid=68) — cont `[5 .. 10]`, linear taper
- **`PITCH_NOTE7`** (Label: "Note 7", pid=69) — cont `[6 .. 11]`, linear taper
- **`PITCH_NOTE8`** (Label: "Note 8", pid=70) — cont `[7 .. 12]`, linear taper
- **`PITCH_CUSTOMSCALE1`** (Label: "Customscale 1", pid=71) — numeric_enum `[0 .. 31]`
- **`PITCH_CUSTOMSCALE2`** (Label: "Customscale 2", pid=72) — numeric_enum `[0 .. 31]`
- **`PITCH_SOURCE`** (Label: "Source", pid=99) — enum (4 options) **[Document each option]**: `BLOCK IN`, `INPUT 1`, `INPUT 2`, `INPUT 3`
- **`PITCH_INMODE`** (Label: "Inmode", pid=100) — enum (2 options) **[Document each option]**: `MONO`, `STEREO`
- **`PITCH_LEARN`** (Label: "Learn", pid=101) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PITCH_HPFREQ`** (Label: "Low Cut Freq", pid=102) — cont `[20 .. 2000 Hz]`, log taper
- **`PITCH_FDBKMODE`** (Label: "Fdbkmode", pid=103) — enum (2 options) **[Document each option]**: `INDIVIDUAL`, `SUMMED`
- **`PITCH_LFORATE`** (Label: "Lforate", pid=104) — cont `[0.1 .. 10 Hz]`, log taper
- **`PITCH_LFOTEMPO`** (Label: "LFO Tempo", pid=105) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`PITCH_LFODEPTH`** (Label: "Lfodepth", pid=106) — cont `[0 .. 100 %]`, linear taper
- **`PITCH_TONIC`** (Label: "Tonic", pid=107) — cont `[0 .. 0]`, linear taper
- **`PITCH_TEMPERAMENT`** (Label: "Temperament", pid=108) — enum (2 options) **[Document each option]**: `EQUAL`, `JUST`
- **`PITCH_KILLDRY`** (Label: "Kill Dry", pid=112) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PITCH_THRESH`** (Label: "Threshold", pid=113) — cont `[-100 .. 0 dB]`, linear taper
- **`PITCH_FORMANT`** (Label: "Formant", pid=114) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`PITCH_FORMANTSHIFT`** (Label: "Formantshift", pid=115) — cont `[-12 .. 12]`, linear taper
