# FM9 Block Dossier — Deep Research Brief: MultiTap (MULTITAP)

Generated for **MultiTap (MULTITAP)** (FW 13.00) by `scripts/fm9_docs_tooling.py` on 2026-12-31 directly from the binary-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`). If your research tool accepts attachments, attach the Fractal Audio Blocks Guide chapter pages for this block.

## 1. Purpose

Produce a deep, cited research DOSSIER on the **MultiTap (MULTITAP)** component of the Fractal Audio FM9 (Firmware 13.00) — covering what every listed parameter does, how controls interact, what each sub-type models and sounds like, and practical settings recipes. This dossier will be distilled into structured XML blockdocs that guide Practice Studio's AI Tone Planner and live parameter inspector. Write for a technically literate guitarist/engineer: exact where DSP/circuit facts are exact, vivid where the subject is sound.

## 2. Scope Contract — Completion Checklist

Section §8 below is **AUTHORITATIVE FW 13.00 HARDWARE TRUTH** (mined from FM9-Edit + effectDefinitions cache):
- You are done when **EVERY parameter listed in §8 (117 controls)** is addressed per §3 and **EVERY sub-type listed (39)** has a sonic-character entry per §4.
- Use the exact `SYMBOL` names from §8 in headings/bullets so downstream XML ingestion binds 1:1 with zero ambiguity.
- Do NOT invent parameters, enum options, or ranges absent from §8. Note any 2023 Blocks Guide differences in one line under §6 Source Discrepancies.
- Where repeating per-line/per-band/per-tap controls share behavior (e.g., `TIME1..8`, `STEP1..16`, `EQ1..8`), explain the shared mechanics thoroughly and call out any slot-specific differences (e.g., default pan, frequency centers, voice roles).

## 3. Required Registers Per Parameter

- **TECHNICAL:** Concise DSP/circuit definition (signal path, units, physical meaning).
- **FUNCTIONAL:** Musical behavior — extremes (min vs max), sweet spots, and concrete usage values.
- **INTERDEPENDENCIES:** Gating relationships (e.g., Tempo overriding Rate/Time), scaling interactions, parallel wet-only rules, or topology dependencies.
- **ENUM VALUES:** For every enum parameter marked `[Document each option]`, cover EACH listed option (what it does technically + when to pick it).

## 4. Sub-types

Cover all **39** sub-types listed in §8 (39 currently have no summary in `studio-fm9`): real hardware lineage (if modeled), sonic character, when to reach for it, and unique parameter behavior.

## 5. Settings Recipes (Pro Tips)

Provide **4–8 concrete, sourced settings recipes** (title, exact `Label = value` lines using §8 labels/units, and 1–2 sentences on WHY those settings work).

## 6. Tiered Sources

- **Tier 1:** Fractal Audio Wiki (`wiki.fractalaudio.com`), Fractal Audio Blocks Guide, FM9 Owner's Manual, Yek's Fractal Guides.
- **Tier 2:** `forum.fractalaudio.com` (especially Cliff Chase, Matt Picone, Cooper Carter, Leon Todd, Yek, expert threads).
- **Tier 3:** General DSP/circuit engineering references (technical register only; FM9-specific behavior always outranks generic effect behavior).

## 7. Output Format

Markdown dossier with sections: `1. Overview`, `2. Sub-types` (if applicable), `3. Parameters` (tagged with exact `SYMBOL`), `4. Interactions Summary`, `5. Recipes`, `6. Source Discrepancies`, `7. Sources`.

## 8. Authoritative FW 13.00 Parameter & Sub-type Inventory

- **Block Family:** `MULTITAP` (`MultiTap`, Grid label `MultDly`, Max instances: `2`, Firmware `13.00`)
- **Existing Summary:** Multi-Delay — specialty delay algorithms: diffusers, quad taps, rhythm patterns, and more.
- **Parameters in this brief:** `117`

### Sub-types (39 total)

1. **Quad-Tap Delay** *(needs summary)*
2. **Quad Parallel Delay** *(needs summary)*
3. **Quad Series Delay** *(needs summary)*
4. **Quad Diffusor** *(needs summary)*
5. **Quad Tape Delay** *(needs summary)*
6. **Quad Tap Band Delay** *(needs summary)*
7. **Ambient Quad Tape** *(needs summary)*
8. **Ambient Tape Delay** *(needs summary)*
9. **Circular Delays** *(needs summary)*
10. **Comb Filter Delay** *(needs summary)*
11. **Filtered Mod Band Delay** *(needs summary)*
12. **Quad Chorus** *(needs summary)*
13. **Pealing Bells** *(needs summary)*
14. **Rhythmic Bands** *(needs summary)*
15. **MD Chorus** *(needs summary)*
16. **Mono Diffuser** *(needs summary)*
17. **1210** *(needs summary)*
18. **Aerosol** *(needs summary)*
19. **PCM Circular** *(needs summary)*
20. **PCM Pan** *(needs summary)*
21. **A.H. Clean Short** *(needs summary)*
22. **A.H. Clean Long** *(needs summary)*
23. **A.H. Lead Short** *(needs summary)*
24. **A.H. Lead Long** *(needs summary)*
25. **A.H. Swell Short** *(needs summary)*
26. **A.H. Swell Long** *(needs summary)*
27. **Ya-Ya Delay** *(needs summary)*
28. **L-C-R-C** *(needs summary)*
29. **Space Tape** *(needs summary)*
30. **Shadows Taps** *(needs summary)*
31. **Stereo Shadows** *(needs summary)*
32. **Swing Ping** *(needs summary)*
33. **Dub Echo** *(needs summary)*
34. **Aurora Delay** *(needs summary)*
35. **Kilimanjaro** *(needs summary)*
36. **Camera Obscura** *(needs summary)*
37. **Strange Things** *(needs summary)*
38. **Matterhorn** *(needs summary)*
39. **Centaurus X-3** *(needs summary)*

### Parameters (117 controls)

- **`MULTITAP_BASETYPE`** (Label: "Algorithm Type", pid=0) — enum (6 options) **[Document each option]**: `Quad-Tap Delay`, `Quad Parallel Delay`, `Quad Series Delay`, `Diffusor`, `Quad Tape Delay`, `Quad-Tap Band Delay`
- **`MULTITAP_TIME1`** (Label: "Time 1", pid=1) — cont `[1 .. 2000 ms]`, linear taper
- **`MULTITAP_TIME2`** (Label: "Time 2", pid=2) — cont `[1 .. 2000 ms]`, linear taper
- **`MULTITAP_TIME3`** (Label: "Time 3", pid=3) — cont `[1 .. 2000 ms]`, linear taper
- **`MULTITAP_TIME4`** (Label: "Time 4", pid=4) — cont `[1 .. 2000 ms]`, linear taper
- **`MULTITAP_TEMPO1`** (Label: "Tempo 1", pid=5) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_TEMPO2`** (Label: "Tempo 2", pid=6) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_TEMPO3`** (Label: "Tempo 3", pid=7) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_TEMPO4`** (Label: "Tempo 4", pid=8) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_LEVEL1`** (Label: "Level 1", pid=9) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_LEVEL2`** (Label: "Level 2", pid=10) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_LEVEL3`** (Label: "Level 3", pid=11) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_LEVEL4`** (Label: "Level 4", pid=12) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK1`** (Label: "Feedback 1", pid=13) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK2`** (Label: "Feedback 2", pid=14) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK3`** (Label: "Feedback 3", pid=15) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK4`** (Label: "Feedback 4", pid=16) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_PAN1`** (Label: "Pan 1", pid=17) — cont `[-100 .. 100]`, linear taper
- **`MULTITAP_PAN2`** (Label: "Pan 2", pid=18) — cont `[-100 .. 100]`, linear taper
- **`MULTITAP_PAN3`** (Label: "Pan 3", pid=19) — cont `[-100 .. 100]`, linear taper
- **`MULTITAP_PAN4`** (Label: "Pan 4", pid=20) — cont `[-100 .. 100]`, linear taper
- **`MULTITAP_RATE1`** (Label: "Rate 1", pid=21) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_RATE2`** (Label: "Rate 2", pid=22) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_DEPTH1`** (Label: "Depth 1", pid=23) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DEPTH2`** (Label: "Depth 2", pid=24) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_LFOTYPE1`** (Label: "LFO 1 Type", pid=25) — enum (10 options) **[Document each option]**: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`MULTITAP_LFOTYPE2`** (Label: "LFO 2 Type", pid=26) — enum (10 options) **[Document each option]**: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`MULTITAP_LFOTEMPO1`** (Label: "LFO 1 Tempo", pid=27) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_LFOTEMPO2`** (Label: "LFO 2 Tempo", pid=28) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_LFOPHASE1`** (Label: "LFO 1 Phase", pid=29) — cont `[0 .. 180 deg]`, linear taper
- **`MULTITAP_LFOPHASE2`** (Label: "LFO 2 Phase", pid=30) — cont `[0 .. 180 deg]`, linear taper
- **`MULTITAP_MIX`** (Label: "Mix", pid=31) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_LEVEL`** (Label: "Level", pid=32) — cont `[-80 .. 20 dB]`, linear taper
- **`MULTITAP_PAN`** (Label: "Pan", pid=33) — cont `[-100 .. 100]`, linear taper
- **`MULTITAP_BYPASSMODE`** (Label: "Bypass Mode", pid=34) — enum (5 options) **[Document each option]**: `THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`
- **`MULTITAP_INGAIN`** (Label: "Input Gain", pid=36) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DIFFMIX`** (Label: "Diffusion", pid=38) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DIFFTIME`** (Label: "Diffusion Time", pid=39) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_THRESH`** (Label: "Threshold", pid=40) — cont `[-80 .. 20 dB]`, linear taper
- **`MULTITAP_MSTRTIME`** (Label: "Mstrtime", pid=41) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_MSTRLVL`** (Label: "Mstrlvl", pid=42) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_MSTRPAN`** (Label: "Mstrpan", pid=43) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_MSTRFREQ`** (Label: "Mstrfreq", pid=44) — cont `[0.3162 .. 3.162]`, log taper
- **`MULTITAP_MSTRQ`** (Label: "Mstrq", pid=45) — cont `[0.1 .. 10]`, log taper
- **`MULTITAP_MSTRFDBK`** (Label: "Mstrfdbk", pid=46) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_MSTRRATE`** (Label: "Mstrrate", pid=47) — cont `[1 .. 100 %]`, linear taper
- **`MULTITAP_MSTRDEPTH`** (Label: "Mstrdepth", pid=48) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_FREQ1`** (Label: "Frequency 1", pid=49) — cont `[100 .. 10000 Hz]`, log taper
- **`MULTITAP_FREQ2`** (Label: "Frequency 2", pid=50) — cont `[100 .. 10000 Hz]`, log taper
- **`MULTITAP_FREQ3`** (Label: "Frequency 3", pid=51) — cont `[100 .. 10000 Hz]`, log taper
- **`MULTITAP_FREQ4`** (Label: "Frequency 4", pid=52) — cont `[100 .. 10000 Hz]`, log taper
- **`MULTITAP_Q1`** (Label: "Q 1", pid=53) — cont `[0.01 .. 10]`, log taper
- **`MULTITAP_Q2`** (Label: "Q 2", pid=54) — cont `[0.01 .. 10]`, log taper
- **`MULTITAP_Q3`** (Label: "Q 3", pid=55) — cont `[0.01 .. 10]`, log taper
- **`MULTITAP_Q4`** (Label: "Q 4", pid=56) — cont `[0.01 .. 10]`, log taper
- **`MULTITAP_ATTEN`** (Label: "Atten", pid=57) — cont `[0 .. 80 dB]`, linear taper
- **`MULTITAP_SPEED`** (Label: "Speed", pid=58) — cont `[0.5 .. 2]`, log taper
- **`MULTITAP_FBKSEND`** (Label: "Fbksend", pid=59) — cont `[0 .. 3]`, linear taper
- **`MULTITAP_LOWCUT`** (Label: "Low Cut", pid=61) — cont `[20 .. 2000 Hz]`, log taper
- **`MULTITAP_HIGHCUT`** (Label: "High Cut", pid=62) — cont `[200 .. 20000 Hz]`, log taper
- **`MULTITAP_FEEDBACK`** (Label: "Feedback", pid=63) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_RELEASE`** (Label: "Release", pid=64) — cont `[1 .. 1000 ms]`, linear taper
- **`MULTITAP_DRIVE`** (Label: "Drive", pid=65) — cont `[5 .. 5000]`, linear taper
- **`MULTITAP_FLTRATE`** (Label: "Filter LFO Rate", pid=66) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_FLTDEPTH`** (Label: "Filter LFO Depth", pid=67) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_FLTTYPE`** (Label: "Filter LFO Type", pid=68) — enum (10 options) **[Document each option]**: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`
- **`MULTITAP_FLTTEMPO`** (Label: "Filter LFO Tempo", pid=69) — enum (79 options, parameter-level doc only): `NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT` ... (79 total)
- **`MULTITAP_FLTPHASE`** (Label: "Filter LFO Phase", pid=70) — cont `[0 .. 180 deg]`, linear taper
- **`MULTITAP_ENVTHRESH`** (Label: "Envthresh", pid=71) — cont `[-100 .. 0 dB]`, linear taper
- **`MULTITAP_ENVATTACK`** (Label: "Envattack", pid=72) — cont `[10 .. 10000 ms]`, log taper
- **`MULTITAP_ENVRELEASE`** (Label: "Envrelease", pid=73) — cont `[1 .. 1000 ms]`, log taper
- **`MULTITAP_MSTRCOMBTIME`** (Label: "Mstrcombtime", pid=74) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_MSTRCOMBGAIN`** (Label: "Mstrcombgain", pid=75) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_COMBTYPE`** (Label: "Combtype", pid=76) — enum (2 options) **[Document each option]**: `FEEDBACK`, `FEEDFORWARD`
- **`MULTITAP_COMBTIME1`** (Label: "Combtime 1", pid=77) — cont `[0 .. 40 ms]`, linear taper
- **`MULTITAP_COMBTIME2`** (Label: "Combtime 2", pid=78) — cont `[0 .. 40 ms]`, linear taper
- **`MULTITAP_COMBTIME3`** (Label: "Combtime 3", pid=79) — cont `[0 .. 40 ms]`, linear taper
- **`MULTITAP_COMBTIME4`** (Label: "Combtime 4", pid=80) — cont `[0 .. 40 ms]`, linear taper
- **`MULTITAP_COMBGAIN1`** (Label: "Combgain 1", pid=81) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_COMBGAIN2`** (Label: "Combgain 2", pid=82) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_COMBGAIN3`** (Label: "Combgain 3", pid=83) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_COMBGAIN4`** (Label: "Combgain 4", pid=84) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_MSTRRINGFREQ`** (Label: "Mstrringfreq", pid=85) — cont `[0 .. 200 %]`, linear taper
- **`MULTITAP_MSTRRINGMIX`** (Label: "Mstrringmix", pid=86) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_RINGFREQ1`** (Label: "Ringfreq 1", pid=87) — cont `[0 .. 2000]`, linear taper
- **`MULTITAP_RINGFREQ2`** (Label: "Ringfreq 2", pid=88) — cont `[0 .. 2000]`, linear taper
- **`MULTITAP_RINGFREQ3`** (Label: "Ringfreq 3", pid=89) — cont `[0 .. 2000]`, linear taper
- **`MULTITAP_RINGFREQ4`** (Label: "Ringfreq 4", pid=90) — cont `[0 .. 2000]`, linear taper
- **`MULTITAP_RINGMIX1`** (Label: "Ringmix 1", pid=91) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_RINGMIX2`** (Label: "Ringmix 2", pid=92) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_RINGMIX3`** (Label: "Ringmix 3", pid=93) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_RINGMIX4`** (Label: "Ringmix 4", pid=94) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DRATE1`** (Label: "Drate 1", pid=95) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_DRATE2`** (Label: "Drate 2", pid=96) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_DRATE3`** (Label: "Drate 3", pid=97) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_DRATE4`** (Label: "Drate 4", pid=98) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_DDEPTH1`** (Label: "Ddepth 1", pid=99) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DDEPTH2`** (Label: "Ddepth 2", pid=100) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DDEPTH3`** (Label: "Ddepth 3", pid=101) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_DDEPTH4`** (Label: "Ddepth 4", pid=102) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_INPUTSELECT`** (Label: "Input Select", pid=103) — enum (3 options) **[Document each option]**: `L+R`, `LEFT`, `RIGHT`
- **`MULTITAP_MSTRDRATE`** (Label: "Mstrdrate", pid=104) — cont `[1 .. 100 %]`, linear taper
- **`MULTITAP_MSTRDDEPTH`** (Label: "Mstrddepth", pid=105) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_FILTER_TYPE`** (Label: "Filter Type", pid=106) — enum (9 options) **[Document each option]**: `NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, `LOWSHELF`, `HIGHSHELF`, `PEAKING`, `NOTCH`, `TILT EQ`
- **`MULTITAP_FREQ`** (Label: "Frequency", pid=107) — cont `[100 .. 10000 Hz]`, log taper
- **`MULTITAP_Q`** (Label: "Q", pid=108) — cont `[0.01 .. 10]`, log taper
- **`MULTITAP_GAIN`** (Label: "Gain", pid=109) — cont `[-12 .. 12 dB]`, linear taper
- **`MULTITAP_LOWSLOPE`** (Label: "Low Cut Slope", pid=110) — enum (6 options) **[Document each option]**: `6 dB/OCT`, `12 dB/OCT`, `18 dB/OCT`, `24 dB/OCT`, `30 dB/OCT`, `36 dB/OCT`
- **`MULTITAP_HIGHSLOPE`** (Label: "High Cut Slope", pid=111) — enum (6 options) **[Document each option]**: `6 dB/OCT`, `12 dB/OCT`, `18 dB/OCT`, `24 dB/OCT`, `30 dB/OCT`, `36 dB/OCT`
- **`MULTITAP_DIFFRATE`** (Label: "Diffusion Mod Rate", pid=112) — cont `[0.1 .. 10 Hz]`, log taper
- **`MULTITAP_DIFFDEPTH`** (Label: "Diffusion Mod Depth", pid=113) — cont `[0 .. 100 %]`, linear taper
- **`MULTITAP_PRESETS`** (Label: "Type", pid=114) — enum (39 options, parameter-level doc only): `Quad-Tap Delay`, `Quad Parallel Delay`, `Quad Series Delay`, `Quad Diffusor`, `Quad Tape Delay`, `Quad Tap Band Delay`, `Ambient Quad Tape`, `Ambient Tape Delay`, `Circular Delays`, `Comb Filter Delay` ... (39 total)
- **`MULTITAP_FEEDBACK12`** (Label: "Feedback 12", pid=116) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK23`** (Label: "Feedback 23", pid=117) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK34`** (Label: "Feedback 34", pid=118) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_FEEDBACK41`** (Label: "Feedback 41", pid=119) — cont `[-100 .. 100 %]`, linear taper
- **`MULTITAP_KILLDRY`** (Label: "Kill Dry", pid=120) — enum (2 options) **[Document each option]**: `OFF`, `ON`
