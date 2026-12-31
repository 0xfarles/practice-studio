# FM9 Block Dossier — Deep Research Brief: Amp — Power Amp, NFB (FW 13.00 NFB Comp), Supply, Transformer & Speaker Impedance

Generated for **Amp — Power Amp, NFB (FW 13.00 NFB Comp), Supply, Transformer & Speaker Impedance** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Amp — Power Amp, NFB (FW 13.00 NFB Comp), Supply, Transformer & Speaker Impedance** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (58 controls)** is addressed per §3.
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
- **Parameters in this brief:** `58`

### Parameters (58 controls)

- **`DISTORT_MASTER`** (Label: "Master", pid=15) — cont `[0 .. 10]`, linear taper
- **`DISTORT_XFHPF`** (Label: "Xfhpf", pid=22) — cont `[5 .. 500 Hz]`, log taper
- **`DISTORT_XFLPF`** (Label: "Xflpf", pid=23) — cont `[4000 .. 40000 Hz]`, log taper
- **`DISTORT_DEPTH`** (Label: "Depth", pid=26) — cont `[0 .. 10]`, linear taper
- **`DISTORT_SUPPLYSAG`** (Label: "Supply Sag", pid=29) — cont `[0 .. 10]`, linear taper
- **`DISTORT_PRESENCE`** (Label: "Presence", pid=30) — cont `[0 .. 10]`, linear taper
- **`DISTORT_BETA`** (Label: "Beta", pid=31) — cont `[0 .. 10]`, linear taper
- **`DISTORT_PRESFREQ`** (Label: "Presfreq", pid=32) — cont `[0.1 .. 10]`, log taper
- **`DISTORT_SPKRLFREQ`** (Label: "Spkrlfreq", pid=33) — cont `[40 .. 400 Hz]`, log taper
- **`DISTORT_SPKRLFGAIN`** (Label: "Spkrlfgain", pid=34) — cont `[0 .. 10]`, linear taper
- **`DISTORT_DEPTHFREQ`** (Label: "Depthfreq", pid=35) — cont `[50 .. 500 Hz]`, log taper
- **`DISTORT_MVCAP`** (Label: "Mvcap", pid=37) — cont `[1 .. 1000 pF]`, log taper
- **`DISTORT_TIMECONST`** (Label: "Timeconst", pid=41) — cont `[1 .. 100 ms]`, log taper
- **`DISTORT_BIAS`** (Label: "Bias", pid=42) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_FBTYPE`** (Label: "Fbtype", pid=43) — enum (69 options, parameter-level doc only): `BASSGUY`, `PLEXI`, `BRIT 800`, `BRIT 1987x`, `SOLO 100`, `RUMBLE`, `XTC`, `JR BLUES`, `RECTO ORG`, `FRYETTE` ... (69 total)
- **`DISTORT_PI_RATIO`** (Label: "PI Ratio", pid=44) — cont `[0 .. 1]`, linear taper
- **`DISTORT_SPKRLFQ`** (Label: "Spkrlfq", pid=47) — cont `[0.1 .. 10]`, log taper
- **`DISTORT_SPKRHFREQ`** (Label: "Spkrhfreq", pid=49) — cont `[400 .. 4000 Hz]`, log taper
- **`DISTORT_SPKRHFGAIN`** (Label: "Spkrhfgain", pid=50) — cont `[0 .. 10]`, linear taper
- **`DISTORT_XDRIVE`** (Label: "Xdrive", pid=52) — cont `[0.01 .. 10]`, log taper
- **`DISTORT_MVPOSITION`** (Label: "Mvposition", pid=55) — enum (3 options) **[Document each option]**: `PRE-PI`, `POST-PI`, `PRE-TRIODE`
- **`DISTORT_SPKRDRIVE`** (Label: "Speaker Drive", pid=56) — cont `[0 .. 10]`, linear taper
- **`DISTORT_XFMATCH`** (Label: "Xfmatch", pid=57) — cont `[0.5 .. 2]`, log taper
- **`DISTORT_SCREENFREQ`** (Label: "Screenfreq", pid=58) — cont `[1 .. 100]`, log taper
- **`DISTORT_SCREENQ`** (Label: "Screenq", pid=59) — cont `[0.1 .. 10]`, log taper
- **`DISTORT_BIASEXCURSION`** (Label: "Biasexcursion", pid=69) — cont `[0 .. 200 %]`, linear taper
- **`DISTORT_EXCURSIONTIME`** (Label: "Excursiontime", pid=70) — cont `[0.25 .. 25 ms]`, log taper
- **`DISTORT_RECOVERYTIME`** (Label: "Recoverytime", pid=71) — cont `[0.5 .. 50 ms]`, log taper
- **`DISTORT_FEEDFWDFREQ2`** (Label: "Feedfwdfreq 2", pid=72) — cont `[400 .. 40000 Hz]`, log taper
- **`DISTORT_FEEDFWDFREQ1`** (Label: "Feedfwdfreq 1", pid=73) — cont `[400 .. 40000 Hz]`, log taper
- **`DISTORT_TUBETYPE`** (Label: "Tubetype", pid=74) — enum (26 options, parameter-level doc only): `5881`, `6L6GB`, `EL34 MULL`, `EL84/6BQ5`, `6L6GC GE`, `6V6GT GE`, `KT66 GEN`, `KT88 GEN`, `6550 SVET`, `6973` ... (26 total)
- **`DISTORT_MVTRIM`** (Label: "Mvtrim", pid=83) — cont `[0.1 .. 10]`, log taper
- **`DISTORT_SUPPLYTYPE`** (Label: "Supplytype", pid=92) — enum (2 options) **[Document each option]**: `AC`, `DC`
- **`DISTORT_LINEFREQ`** (Label: "Linefreq", pid=93) — cont `[30 .. 100 Hz]`, linear taper
- **`DISTORT_PAHARDNESS`** (Label: "Pahardness", pid=94) — cont `[2.5 .. 40]`, linear taper
- **`DISTORT_BIASTYPE`** (Label: "Biastype", pid=97) — enum (3 options) **[Document each option]**: `FIXED`, `SHARED CATHODE`, `SPLIT CATHODE`
- **`DISTORT_DYNIMP`** (Label: "Dynimp", pid=101) — cont `[0 .. 10]`, linear taper
- **`DISTORT_PRESAG`** (Label: "Presag", pid=102) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_PAOFFSET`** (Label: "Paoffset", pid=104) — cont `[-1 .. 1]`, linear taper
- **`DISTORT_SPKRHFQ`** (Label: "Spkrhfq", pid=106) — cont `[1 .. 10]`, log taper
- **`DISTORT_VARIAC`** (Label: "Variac", pid=107) — cont `[50 .. 150 %]`, linear taper
- **`DISTORT_GRIDHARDNESS`** (Label: "Gridhardness", pid=109) — cont `[10 .. 100 %]`, linear taper
- **`DISTORT_PRESSHIFT`** (Label: "Presshift", pid=110) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_PIEXCURSION`** (Label: "Piexcursion", pid=120) — cont `[0 .. 200 %]`, linear taper
- **`DISTORT_MOTORDRIVE`** (Label: "Motordrive", pid=121) — cont `[0 .. 10]`, linear taper
- **`DISTORT_MDTIME`** (Label: "Mdtime", pid=122) — cont `[100 .. 10000 ms]`, log taper
- **`DISTORT_SPKRDYNAMICS`** (Label: "Spkrdynamics", pid=131) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_SPKRDCR`** (Label: "Spkrdcr", pid=133) — cont `[0.5 .. 2]`, log taper
- **`DISTORT_SPKRMODEL`** (Label: "Speaker Impedance Curve", pid=134) — enum (112 options, parameter-level doc only): `Resistive Load`, `1x8 5F1 Tweed`, `1x10 Princetone NR`, `1x10 BF Princetone`, `1x10 SF Princetone`, `1x12 Tweed Emmi`, `1x12 Vibrato Lux`, `1x12 Deluxe Verb`, `1x12 Deluxe Verb RI`, `1x12 JR Blues` ... (112 total)
- **`DISTORT_CABRESONANCE`** (Label: "Cabresonance", pid=135) — cont `[0 .. 200 %]`, linear taper
- **`DISTORT_BIASX`** (Label: "Biasx", pid=138) — cont `[0 .. 100 %]`, linear taper
- **`DISTORT_PAHICUT`** (Label: "Hi Cut", pid=139) — cont `[0 .. 10]`, linear taper
- **`DISTORT_PAONOFF`** (Label: "Paonoff", pid=140) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_SPKRBREAKUP`** (Label: "Spkrbreakup", pid=141) — enum (3 options) **[Document each option]**: `SOFT`, `MEDIUM`, `HARD`
- **`DISTORT_SPKRTHUMP`** (Label: "Speaker Thump", pid=142) — cont `[0 .. 10]`, linear taper
- **`DISTORT_GLOBALMASTER`** (Label: "Globalmaster", pid=144) — cont `[0 .. 10]`, linear taper
- **`DISTORT_AUTO_SPKR_Z`** (Label: "Auto Spkr Z", pid=145) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`DISTORT_NFBCOMP`** (Label: "NFB Compensation", pid=146) — enum (2 options) **[Document each option]**: `OFF`, `ON`
