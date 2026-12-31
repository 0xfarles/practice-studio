# FM9 Block Dossier — Deep Research Brief: Controllers (CONTROLLERS)

Generated for **Controllers (CONTROLLERS)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **Controllers (CONTROLLERS)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (126 controls)** is addressed per §3.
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

- **Block Family:** `CONTROLLERS` (`Controllers`, Grid label `Ctrl`, Max instances: `1`, Firmware `13.00`)
- **Parameters in this brief:** `126`

### Parameters (126 controls)

- **`CONTROLLERS_LFO1TYPE`** (Label: "Lfo1type", pid=0) — enum (10 options) **[Document each option]**: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`CONTROLLERS_LFO1FREQ`** (Label: "Lfo1freq", pid=1) — cont `[0.05 .. 30 Hz]`, log taper
- **`CONTROLLERS_LFO1DEPTH`** (Label: "Lfo1depth", pid=2) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_LFO1DUTY`** (Label: "Lfo1duty", pid=3) — cont `[1 .. 99 %]`, linear taper
- **`CONTROLLERS_LFO1PHASE`** (Label: "Lfo1phase", pid=4) — cont `[0 .. 180 deg]`, linear taper
- **`CONTROLLERS_LFO1TEMPO`** (Label: "Lfo1tempo", pid=5) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`CONTROLLERS_LFO2TYPE`** (Label: "Lfo2type", pid=6) — enum (10 options) **[Document each option]**: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`CONTROLLERS_LFO2FREQ`** (Label: "Lfo2freq", pid=7) — cont `[0.05 .. 30 Hz]`, log taper
- **`CONTROLLERS_LFO2DEPTH`** (Label: "Lfo2depth", pid=8) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_LFO2DUTY`** (Label: "Lfo2duty", pid=9) — cont `[1 .. 99 %]`, linear taper
- **`CONTROLLERS_LFO2PHASE`** (Label: "Lfo2phase", pid=10) — cont `[0 .. 180 deg]`, linear taper
- **`CONTROLLERS_LFO2TEMPO`** (Label: "Lfo2tempo", pid=11) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`CONTROLLERS_ADSR1MODE`** (Label: "Adsr1mode", pid=12) — enum (3 options) **[Document each option]**: `ONCE`, `LOOP`, `SUST`
- **`CONTROLLERS_ADSR1RETRIG`** (Label: "Adsr1retrig", pid=13) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`CONTROLLERS_ADSR1ATTACK`** (Label: "Adsr1attack", pid=14) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR1DECAY`** (Label: "Adsr1decay", pid=15) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR1SUSTAIN`** (Label: "Adsr1sustain", pid=16) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR1LEVEL`** (Label: "Adsr1level", pid=17) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_ADSR1RELEASE`** (Label: "Adsr1release", pid=18) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR1THRESH`** (Label: "Adsr1thresh", pid=19) — cont `[-80 .. 20 dB]`, linear taper
- **`CONTROLLERS_ADSR2MODE`** (Label: "Adsr2mode", pid=20) — enum (3 options) **[Document each option]**: `ONCE`, `LOOP`, `SUST`
- **`CONTROLLERS_ADSR2RETRIG`** (Label: "Adsr2retrig", pid=21) — enum (2 options) **[Document each option]**: `OFF`, `ON`
- **`CONTROLLERS_ADSR2ATTACK`** (Label: "Adsr2attack", pid=22) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR2DECAY`** (Label: "Adsr2decay", pid=23) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR2SUSTAIN`** (Label: "Adsr2sustain", pid=24) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR2LEVEL`** (Label: "Adsr2level", pid=25) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_ADSR2RELEASE`** (Label: "Adsr2release", pid=26) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ADSR2THRESH`** (Label: "Adsr2thresh", pid=27) — cont `[-80 .. 20 dB]`, linear taper
- **`CONTROLLERS_ENVATTACK`** (Label: "Envattack", pid=28) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ENVRELEASE`** (Label: "Envrelease", pid=29) — cont `[1 .. 10000 ms]`, log taper
- **`CONTROLLERS_ENVSENS`** (Label: "Envsens", pid=30) — cont `[-80 .. 20 dB]`, linear taper
- **`CONTROLLERS_ENVGAIN`** (Label: "Envgain", pid=31) — cont `[1 .. 4]`, linear taper
- **`CONTROLLERS_TEMPO`** (Label: "Tempo", pid=32) — cont `[24 .. 250]`, linear taper
- **`CONTROLLERS_TEMPOTOUSE`** (Label: "Tempotouse", pid=33) — enum (2 options, parameter-level doc only): `PRESET`, `GLOBAL`
- **`CONTROLLERS_SEQFREQ`** (Label: "Seqfreq", pid=34) — cont `[1 .. 30 Hz]`, log taper
- **`CONTROLLERS_SEQTEMPO`** (Label: "Seqtempo", pid=35) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`CONTROLLERS_SEQSTAGES`** (Label: "Seqstages", pid=36) — numeric_enum `[2 .. 32]`
- **`CONTROLLERS_SEQRUN`** (Label: "Seqrun", pid=37) — enum (3 options) **[Document each option]**: `STOP`, `PAUSE`, `RUN`
- **`CONTROLLERS_SEQ1`** (Label: "Seq 1", pid=38) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ2`** (Label: "Seq 2", pid=39) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ3`** (Label: "Seq 3", pid=40) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ4`** (Label: "Seq 4", pid=41) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ5`** (Label: "Seq 5", pid=42) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ6`** (Label: "Seq 6", pid=43) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ7`** (Label: "Seq 7", pid=44) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ8`** (Label: "Seq 8", pid=45) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ9`** (Label: "Seq 9", pid=46) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ10`** (Label: "Seq 10", pid=47) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ11`** (Label: "Seq 11", pid=48) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ12`** (Label: "Seq 12", pid=49) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ13`** (Label: "Seq 13", pid=50) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ14`** (Label: "Seq 14", pid=51) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ15`** (Label: "Seq 15", pid=52) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ16`** (Label: "Seq 16", pid=53) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ17`** (Label: "Seq 17", pid=54) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ18`** (Label: "Seq 18", pid=55) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ19`** (Label: "Seq 19", pid=56) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ20`** (Label: "Seq 20", pid=57) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ21`** (Label: "Seq 21", pid=58) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ22`** (Label: "Seq 22", pid=59) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ23`** (Label: "Seq 23", pid=60) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ24`** (Label: "Seq 24", pid=61) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ25`** (Label: "Seq 25", pid=62) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ26`** (Label: "Seq 26", pid=63) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ27`** (Label: "Seq 27", pid=64) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ28`** (Label: "Seq 28", pid=65) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ29`** (Label: "Seq 29", pid=66) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ30`** (Label: "Seq 30", pid=67) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ31`** (Label: "Seq 31", pid=68) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SEQ32`** (Label: "Seq 32", pid=69) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_LFO1RUN`** (Label: "Lfo1run", pid=70) — enum (2 options) **[Document each option]**: `RUN`, `STOP`
- **`CONTROLLERS_LFO2RUN`** (Label: "Lfo2run", pid=71) — enum (2 options) **[Document each option]**: `RUN`, `STOP`
- **`CONTROLLERS_SCENE1_VAL1`** (Label: "Scene 1 Val 1", pid=72) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL2`** (Label: "Scene 1 Val 2", pid=73) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL3`** (Label: "Scene 1 Val 3", pid=74) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL4`** (Label: "Scene 1 Val 4", pid=75) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL5`** (Label: "Scene 1 Val 5", pid=76) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL6`** (Label: "Scene 1 Val 6", pid=77) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL7`** (Label: "Scene 1 Val 7", pid=78) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE1_VAL8`** (Label: "Scene 1 Val 8", pid=79) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL1`** (Label: "Scene 2 Val 1", pid=80) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL2`** (Label: "Scene 2 Val 2", pid=81) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL3`** (Label: "Scene 2 Val 3", pid=82) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL4`** (Label: "Scene 2 Val 4", pid=83) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL5`** (Label: "Scene 2 Val 5", pid=84) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL6`** (Label: "Scene 2 Val 6", pid=85) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL7`** (Label: "Scene 2 Val 7", pid=86) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE2_VAL8`** (Label: "Scene 2 Val 8", pid=87) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL1`** (Label: "Scene 3 Val 1", pid=88) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL2`** (Label: "Scene 3 Val 2", pid=89) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL3`** (Label: "Scene 3 Val 3", pid=90) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL4`** (Label: "Scene 3 Val 4", pid=91) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL5`** (Label: "Scene 3 Val 5", pid=92) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL6`** (Label: "Scene 3 Val 6", pid=93) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL7`** (Label: "Scene 3 Val 7", pid=94) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE3_VAL8`** (Label: "Scene 3 Val 8", pid=95) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL1`** (Label: "Scene 4 Val 1", pid=96) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL2`** (Label: "Scene 4 Val 2", pid=97) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL3`** (Label: "Scene 4 Val 3", pid=98) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL4`** (Label: "Scene 4 Val 4", pid=99) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL5`** (Label: "Scene 4 Val 5", pid=100) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL6`** (Label: "Scene 4 Val 6", pid=101) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL7`** (Label: "Scene 4 Val 7", pid=102) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_SCENE4_VAL8`** (Label: "Scene 4 Val 8", pid=103) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_LFO1QUANTIZE`** (Label: "Lfo1quantize", pid=104) — enum (32 options, parameter-level doc only): `OFF`, `2`, `3`, `4`, `5`, `6`, `7`, `8`, `9`, `10` ... (32 total)
- **`CONTROLLERS_LFO2QUANTIZE`** (Label: "Lfo2quantize", pid=105) — enum (32 options, parameter-level doc only): `OFF`, `2`, `3`, `4`, `5`, `6`, `7`, `8`, `9`, `10` ... (32 total)
- **`CONTROLLERS_ADSR1SOURCE`** (Label: "Adsr1source", pid=106) — enum (2 options) **[Document each option]**: `INPUT 1`, `INPUT 2`
- **`CONTROLLERS_ADSR2SOURCE`** (Label: "Adsr2source", pid=107) — enum (2 options) **[Document each option]**: `INPUT 1`, `INPUT 2`
- **`CONTROLLERS_ENVSOURCE`** (Label: "Envsource", pid=108) — enum (2 options) **[Document each option]**: `INPUT 1`, `INPUT 2`
- **`CONTROLLERS_ENV_GAINMONITOR`** (Label: "Env Gainmonitor", pid=109) — cont `[0 .. 1]`, linear taper
- **`CONTROLLERS_PITCH_SOURCE`** (Label: "Pitch Source", pid=110) — enum (3 options) **[Document each option]**: `INPUT 1`, `INPUT 2`, `INPUT 3`
- **`CONTROLLERS_SEQ_DAMPING`** (Label: "Seq Damping", pid=111) — cont `[1 .. 1000 ms]`, log taper
- **`CONTROLLERS_MANUAL1`** (Label: "Manual 1", pid=112) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_MANUAL2`** (Label: "Manual 2", pid=113) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_MANUAL3`** (Label: "Manual 3", pid=114) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_MANUAL4`** (Label: "Manual 4", pid=115) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_MANUAL5`** (Label: "Manual 5", pid=116) — cont `[0 .. 100 %]`, linear taper
- **`CONTROLLERS_ENVLOWCUT`** (Label: "Envlowcut", pid=117) — cont `[20 .. 2000 Hz]`, log taper
- **`CONTROLLERS_ENVHIGHCUT`** (Label: "Envhighcut", pid=118) — cont `[200 .. 20000 Hz]`, log taper
- **`CONTROLLERS_LFO1BETA`** (Label: "Lfo1beta", pid=119) — cont `[0.1 .. 99.9 %]`, linear taper
- **`CONTROLLERS_LFO2BETA`** (Label: "Lfo2beta", pid=120) — cont `[0.1 .. 99.9 %]`, linear taper
- **`CONTROLLERS_LFO1HICUT`** (Label: "Lfo1hicut", pid=121) — cont `[0.5 .. 50 Hz]`, log taper
- **`CONTROLLERS_LFO2HICUT`** (Label: "Lfo2hicut", pid=122) — cont `[0.5 .. 50 Hz]`, log taper
- **`CONTROLLERS_SEQ_STEP`** (Label: "Seq Step", pid=127) — numeric_enum `[0 .. 1]`
- **`CONTROLLERS_ADSR1_TYPE`** (Label: "Adsr 1 Type", pid=128) — enum (2 options) **[Document each option]**: `EXPONENTIAL`, `LINEAR`
- **`CONTROLLERS_ADSR2_TYPE`** (Label: "Adsr 2 Type", pid=129) — enum (2 options) **[Document each option]**: `EXPONENTIAL`, `LINEAR`
