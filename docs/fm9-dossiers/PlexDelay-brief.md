# FM9 Block Dossier — Deep Research Brief: PlexDelay (PLEX)

Generated for **PlexDelay (PLEX)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **PlexDelay (PLEX)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (92 controls)** is addressed per §3 and **EVERY sub-type listed (45)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **45** sub-types listed in §8 (0 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `PLEX` (`PlexDelay`, Grid label `PlexDly`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Plex Delay — a matrix of interacting delay lines and pitch shifters; lush, ambient wash.
- **Parameters in this brief:** `92`

### Sub-types (45 total)

1. **Plex Delay**
2. **Plex Detune**
3. **Plex Shift**
4. **Plex Verb**
5. **Shimmer Verb**
6. **Discrete Echoes**
7. **Econo Shimmer**
8. **Econo Shimmer 2**
9. **Ganymede**
10. **Golden Delay**
11. **Golden Detune**
12. **Golden Shimmer**
13. **Celestial Shimmer**
14. **Critters**
15. **Subtone Shimmer**
16. **Granular Echoes**
17. **Gritty Shimmer**
18. **Helium Shimmer**
19. **Lunar Detuner**
20. **Mod Wash**
21. **Scintillation**
22. **Cacophonizer**
23. **The Cytherians**
24. **Ambient Depths**
25. **Dancing Detune**
26. **Detuned Space**
27. **Detuned Space 2**
28. **Dissolving 16ths**
29. **Delay Swell**
30. **Demi-Semi Delay**
31. **Echo Hall**
32. **Gnome Shifter**
33. **Bronze Harps**
34. **Gold Harps**
35. **Intrigue**
36. **Melting Delays**
37. **Occult Verb 1**
38. **Occult Verb 2**
39. **Ping-Pong Reverse**
40. **Plex Tape Echoes**
41. **Reverse Oct 4**
42. **Reverse Oct 8**
43. **Reverse Plex**
44. **Sirocco**
45. **Sample/Hold Delay**

### Parameters (92 controls)

- **`PLEX_BASETYPE`** (Label: "Algorithm Type", pid=0) — enum (5 options) **[Document each option]**: `Plex Delay`, `Plex Detune`, `Plex Shift`, `Plex Verb`, `Shimmer Verb`
- **`PLEX_NUMDLINES`** (Label: "Numdlines", pid=1) — numeric_enum `[2 .. 4]`
- **`PLEX_SHIFT1`** (Label: "Shift 1", pid=2) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT2`** (Label: "Shift 2", pid=3) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT3`** (Label: "Shift 3", pid=4) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT4`** (Label: "Shift 4", pid=5) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT5`** (Label: "Shift 5", pid=6) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT6`** (Label: "Shift 6", pid=7) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT7`** (Label: "Shift 7", pid=8) — numeric_enum `[-24 .. 24]`
- **`PLEX_SHIFT8`** (Label: "Shift 8", pid=9) — numeric_enum `[-24 .. 24]`
- **`PLEX_DETUNE1`** (Label: "Detune 1", pid=10) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE2`** (Label: "Detune 2", pid=11) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE3`** (Label: "Detune 3", pid=12) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE4`** (Label: "Detune 4", pid=13) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE5`** (Label: "Detune 5", pid=14) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE6`** (Label: "Detune 6", pid=15) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE7`** (Label: "Detune 7", pid=16) — cont `[-50 .. 50]`, linear taper
- **`PLEX_DETUNE8`** (Label: "Detune 8", pid=17) — cont `[-50 .. 50]`, linear taper
- **`PLEX_TIME1`** (Label: "Time 1", pid=18) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME2`** (Label: "Time 2", pid=19) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME3`** (Label: "Time 3", pid=20) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME4`** (Label: "Time 4", pid=21) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME5`** (Label: "Time 5", pid=22) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME6`** (Label: "Time 6", pid=23) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME7`** (Label: "Time 7", pid=24) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TIME8`** (Label: "Time 8", pid=25) — cont `[1 .. 2000 ms]`, linear taper
- **`PLEX_TEMPO1`** (Label: "Tempo 1", pid=26) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO2`** (Label: "Tempo 2", pid=27) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO3`** (Label: "Tempo 3", pid=28) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO4`** (Label: "Tempo 4", pid=29) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO5`** (Label: "Tempo 5", pid=30) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO6`** (Label: "Tempo 6", pid=31) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO7`** (Label: "Tempo 7", pid=32) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_TEMPO8`** (Label: "Tempo 8", pid=33) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_LEVEL1`** (Label: "Level 1", pid=34) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL2`** (Label: "Level 2", pid=35) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL3`** (Label: "Level 3", pid=36) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL4`** (Label: "Level 4", pid=37) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL5`** (Label: "Level 5", pid=38) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL6`** (Label: "Level 6", pid=39) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL7`** (Label: "Level 7", pid=40) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL8`** (Label: "Level 8", pid=41) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_PAN1`** (Label: "Pan 1", pid=42) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN2`** (Label: "Pan 2", pid=43) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN3`** (Label: "Pan 3", pid=44) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN4`** (Label: "Pan 4", pid=45) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN5`** (Label: "Pan 5", pid=46) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN6`** (Label: "Pan 6", pid=47) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN7`** (Label: "Pan 7", pid=48) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_PAN8`** (Label: "Pan 8", pid=49) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_INGAIN`** (Label: "Input Gain", pid=50) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_MSTRTIME`** (Label: "Mstrtime", pid=51) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_MSTRLVL`** (Label: "Mstrlvl", pid=52) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_MSTRPAN`** (Label: "Mstrpan", pid=53) — cont `[-100 .. 100 %]`, linear taper
- **`PLEX_MSTRPITCH`** (Label: "Mstrpitch", pid=54) — cont `[-200 .. 200 %]`, linear taper
- **`PLEX_MSTRDTN`** (Label: "Mstrdtn", pid=55) — cont `[-200 .. 200 %]`, linear taper
- **`PLEX_DECAY`** (Label: "Decay", pid=56) — cont `[0.01 .. 60]`, linear taper
- **`PLEX_DIFFUSION`** (Label: "Diffusion", pid=57) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_DIRECTION`** (Label: "Direction", pid=58) — enum (2 options) **[Document each option]**: `FORWARD`, `REVERSE`
- **`PLEX_SPLICE`** (Label: "Splice", pid=59) — cont `[5 .. 50 ms]`, linear taper
- **`PLEX_LOWCUT`** (Label: "Low Cut", pid=60) — cont `[20 .. 2000 Hz]`, log taper
- **`PLEX_HIGHCUT`** (Label: "High Cut", pid=61) — cont `[200 .. 20000 Hz]`, log taper
- **`PLEX_ATTEN`** (Label: "Atten", pid=62) — cont `[0 .. 80 dB]`, linear taper
- **`PLEX_THRESH`** (Label: "Threshold", pid=63) — cont `[-80 .. 20 dB]`, linear taper
- **`PLEX_RELEASE`** (Label: "Release", pid=64) — cont `[1 .. 1000 ms]`, linear taper
- **`PLEX_DIFFMIX`** (Label: "Diffusion", pid=65) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_DIFFTIME`** (Label: "Diffusion Time", pid=66) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LFORATE`** (Label: "Lforate", pid=67) — cont `[0.05 .. 10 Hz]`, log taper
- **`PLEX_LFODEPTH`** (Label: "Lfodepth", pid=68) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LFOTEMPO`** (Label: "LFO Tempo", pid=69) — enum (78 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (78 total)
- **`PLEX_ENVTHRESH`** (Label: "Envthresh", pid=70) — cont `[-100 .. 0 dB]`, linear taper
- **`PLEX_ENVATTACK`** (Label: "Envattack", pid=71) — cont `[10 .. 10000 ms]`, log taper
- **`PLEX_ENVRELEASE`** (Label: "Envrelease", pid=72) — cont `[1 .. 1000 ms]`, log taper
- **`PLEX_MIX`** (Label: "Mix", pid=73) — cont `[0 .. 100 %]`, linear taper
- **`PLEX_LEVEL`** (Label: "Level", pid=74) — cont `[-80 .. 20 dB]`, linear taper
- **`PLEX_PAN`** (Label: "Pan", pid=75) — cont `[-100 .. 100]`, linear taper
- **`PLEX_BYPASSMODE`** (Label: "Bypass Mode", pid=76) — enum (5 options) **[Document each option]**: `THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`
- **`PLEX_SIZE`** (Label: "Size", pid=79) — cont `[1 .. 100 %]`, linear taper
- **`PLEX_SPREAD`** (Label: "Spread", pid=80) — cont `[-200 .. 200 %]`, linear taper
- **`PLEX_PREDELAY`** (Label: "Pre-Delay", pid=81) — cont `[0 .. 250 ms]`, linear taper
- **`PLEX_FILTERTYPE`** (Label: "Filtertype", pid=82) — enum (12 options) **[Document each option]**: `NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, `LOWSHELF`, `HIGHSHELF`, `PEAKING`, `NOTCH`, `TILT EQ`, `LOWSHELF 2`, `HIGHSHELF 2`, `PEAKING 2`
- **`PLEX_FILTERFREQ`** (Label: "Filterfreq", pid=83) — cont `[20 .. 20000 Hz]`, log taper
- **`PLEX_FILTERQ`** (Label: "Filterq", pid=84) — cont `[0.1 .. 10]`, log taper
- **`PLEX_FILTERGAIN`** (Label: "Filtergain", pid=85) — cont `[-12 .. 12 dB]`, linear taper
- **`PLEX_SHIMMERINTENS`** (Label: "Shimmerintens", pid=86) — numeric_enum `[0 .. 10]`
- **`PLEX_INPUTSELECT`** (Label: "Input Select", pid=87) — enum (3 options) **[Document each option]**: `L+R`, `LEFT`, `RIGHT`
- **`PLEX_HOLD`** (Label: "Hold", pid=88) — enum (3 options) **[Document each option]**: `OFF`, `STACK`, `HOLD`
- **`PLEX_PRESETS`** (Label: "Type", pid=90) — enum (45 options, parameter-level doc only): `Plex Delay`, `Plex Detune`, `Plex Shift`, `Plex Verb`, `Shimmer Verb`, `Discrete Echoes`, `Econo Shimmer`, `Econo Shimmer 2`, `Ganymede`, `Golden Delay` ... (45 total)
- **`PLEX_FLTLFOTYPE`** (Label: "Fltlfotype", pid=91) — enum (11 options) **[Document each option]**: `OFF`, `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`PLEX_FLTLFOFREQ`** (Label: "Fltlfofreq", pid=92) — cont `[0.1 .. 10 Hz]`, log taper
- **`PLEX_FLTLFOMODFREQ`** (Label: "Fltlfomodfreq", pid=93) — cont `[20 .. 20000 Hz]`, log taper
- **`PLEX_KILLDRY`** (Label: "Kill Dry", pid=95) — enum (2 options) **[Document each option]**: `OFF`, `ON`
