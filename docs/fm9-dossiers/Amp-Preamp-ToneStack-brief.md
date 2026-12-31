# FM9 Block Dossier — Deep Research Brief: Amp — Preamp, Tone Stack, Boost, Bright & Triode Clipping

Generated for **Amp — Preamp, Tone Stack, Boost, Bright & Triode Clipping** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Amp — Preamp, Tone Stack, Boost, Bright & Triode Clipping** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (48 controls)** is addressed per §3.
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
- **Parameters in this brief:** `48`

### Parameters (48 controls)

- **`DISTORT_TYPE`** (Label: "Type", pid=10) — enum (336 options, parameter-level doc only): `59 Bassguy Bright`, `65 Bassguy Normal`, `Vibrato Verb`, `Deluxe Verb Vibrato`, `Double Verb Vibrato`, `JR Blues`, `Class-A 15W TB`, `Class-A 30W`, `Class-A 30W TB`, `Brit JM45` ... (336 total)
- **`DISTORT_DRIVE`** (Label: "Drive", pid=11) — cont `[0 .. 10]`, linear taper
- **`DISTORT_BASS`** (Label: "Bass", pid=12) — cont `[0 .. 10]`, linear taper
- **`DISTORT_MID`** (Label: "Mid", pid=13) — cont `[0 .. 10]`, linear taper
- **`DISTORT_TREBLE`** (Label: "Treble", pid=14) — cont `[0 .. 10]`, linear taper
- **`DISTORT_HPFREQ`** (Label: "Low Cut Freq", pid=16) — cont `[10 .. 1000 Hz]`, log taper
- **`DISTORT_TONEFREQ`** (Label: "Tonefreq", pid=18) — cont `[200 .. 2000 Hz]`, log taper
- **`DISTORT_BRIGHTCAP`** (Label: "Bright Cap", pid=20) — cont `[10 .. 9999.9998 pF]`, log taper
- **`DISTORT_WSLPF`** (Label: "Wslpf", pid=21) — cont `[400 .. 40000 Hz]`, log taper
- **`DISTORT_TONELOC`** (Label: "Toneloc", pid=24) — enum (5 options) **[Document each option]**: `PRE`, `POST`, `MID`, `END`, `PRE-MID`
- **`DISTORT_OFFSET1`** (Label: "Offset 1", pid=27) — cont `[-1 .. 1]`, linear taper
- **`DISTORT_CLIPTYPE2`** (Label: "Cliptype 2", pid=28) — enum (13 options) **[Document each option]**: `SOFT`, `HARD`, `SQUARE`, `CUBIC`, `ABS`, `TUBE`, `QUARTIC`, `PUSH-PULL`, `3/2 HARD`, `3/2 SOFT`, `TRIODE`, `TRIODE+SAT`, `TRIODE+SAT1`
- **`DISTORT_DRIVETYPE`** (Label: "Drivetype", pid=36) — enum (8 options) **[Document each option]**: `NORMAL`, `DUAL`, `JUMPED HIWATT`, `JUMPED BASSMAN`, `JUMPED TWEED`, `TWEED`, `GANGED`, `JUMPED PLEXI`
- **`DISTORT_WSHPF`** (Label: "Wshpf", pid=38) — cont `[2 .. 2000 Hz]`, log taper
- **`DISTORT_CFCLIP`** (Label: "Cfclip", pid=39) — cont `[0 .. 1]`, linear taper
- **`DISTORT_TONETYPE`** (Label: "Tonetype", pid=40) — enum (138 options, parameter-level doc only): `ACTIVE`, `DEFAULT`, `BROWNFACE`, `BLACKFACE`, `BASSGUY`, `TOP BOOST`, `PLEXI`, `BOUTIQUE`, `HI POWER`, `USA NORMAL` ... (138 total)
- **`DISTORT_BRIGHT`** (Label: "Bright", pid=45) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_BOOST`** (Label: "Boost", pid=46) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_OFFSET2`** (Label: "Offset 2", pid=48) — cont `[-1 .. 1]`, linear taper
- **`DISTORT_CUT`** (Label: "Cut", pid=51) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_TRIM`** (Label: "Trim", pid=53) — cont `[0.1 .. 10]`, log taper
- **`DISTORT_HARDNESS2`** (Label: "Hardness 2", pid=54) — cont `[0 .. 10]`, linear taper
- **`DISTORT_SATSWITCH`** (Label: "Saturation Switch", pid=60) — enum (3 options) **[Document each option]**: `OFF`, `ON`, `ON (IDEAL)`
- **`DISTORT_PRETUBETYPE`** (Label: "Pretubetype", pid=75) — enum (9 options) **[Document each option]**: `12AX7A SYL`, `ECC83`, `7025`, `12AX7A JJ`, `ECC803S`, `EF86`, `12AX7A RCA`, `12AX7A`, `12AX7B`
- **`DISTORT_CLARITY`** (Label: "Clarity", pid=76) — cont `[0.1 .. 10]`, linear taper
- **`DISTORT_DRIVE2`** (Label: "Overdrive", pid=80) — cont `[0 .. 10]`, linear taper
- **`DISTORT_FAT`** (Label: "Fat", pid=84) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_DEFINITION`** (Label: "Definition", pid=85) — cont `[-10.0001 .. 10.0001]`, linear taper
- **`DISTORT_CFTHRESH`** (Label: "Cfthresh", pid=86) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_CFGRID`** (Label: "Cfgrid", pid=87) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_HICUT`** (Label: "High Cut", pid=89) — cont `[200 .. 20000 Hz]`, log taper
- **`DISTORT_TREMFREQ`** (Label: "Tremfreq", pid=95) — cont `[0.2 .. 20 Hz]`, log taper
- **`DISTORT_TREMDEPTH`** (Label: "Tremdepth", pid=96) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_CBRATIO`** (Label: "Cbratio", pid=99) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_CBTIME`** (Label: "Cbtime", pid=100) — cont `[1 .. 100 ms]`, log taper
- **`DISTORT_HITREBLE`** (Label: "Hitreble", pid=103) — cont `[-12 .. 12 dB]`, linear taper
- **`DISTORT_INDYNAMICS`** (Label: "Indynamics", pid=105) — cont `[-10 .. 10]`, linear taper
- **`DISTORT_SATDRIVE`** (Label: "Saturation Drive", pid=111) — cont `[1 .. 10]`, linear taper
- **`DISTORT_TRIODE2RATIO`** (Label: "Triode2ratio", pid=112) — cont `[0 .. 200 %]`, linear taper
- **`DISTORT_TRIODE2EXTIME`** (Label: "Triode2extime", pid=113) — cont `[0.1 .. 100 ms]`, log taper
- **`DISTORT_TRIODE2RECTIME`** (Label: "Triode2rectime", pid=114) — cont `[0.2 .. 200 ms]`, log taper
- **`DISTORT_PRECOMPTYPE`** (Label: "Precomptype", pid=117) — enum (2 options) **[Document each option]**: `AUTHENTIC`, `IDEAL`
- **`DISTORT_TRIODE1RATIO`** (Label: "Triode1ratio", pid=118) — cont `[-200 .. 200 %]`, linear taper
- **`DISTORT_CFHARDNESS`** (Label: "Cfhardness", pid=119) — cont `[0 .. 10]`, linear taper
- **`DISTORT_BOOSTLVL`** (Label: "Boost Level", pid=128) — cont `[0 .. 24 dB]`, linear taper
- **`DISTORT_BOOSTTYPE`** (Label: "Boost Type", pid=129) — enum (15 options) **[Document each option]**: `NEUTRAL`, `T808`, `T808 MOD`, `SUPER OD`, `FULL OD`, `AC BOOST`, `SHIMMER`, `FAS BOOST`, `GRINDER`, `TREBLE BOOST`, `MID BOOST`, `CC BOOST`, `SHRED BOOST`, `RCB BOOST`, `JP IIC+ SHRED`
- **`DISTORT_PREPRESENCE`** (Label: "Prepresence", pid=137) — cont `[0 .. 10]`, linear taper
- **`DISTORT_PLATEDIODE`** (Label: "Platediode", pid=143) — enum (2 options) **[Document each option]**: `OFF`, `ON`
