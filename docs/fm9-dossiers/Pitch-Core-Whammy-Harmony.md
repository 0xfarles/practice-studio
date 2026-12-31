# FM9 Block Dossier — Pitch: Core Pitch, Virtual Capo, Whammy, Detune, Harmony & Formant (`PITCH` split `core`, FW 13.00)

- **Block Family:** `PITCH` (`Pitch`, Grid label `Pit`, Max instances: `2`, 4 channels per instance)
- **Firmware Truth Source:** Fractal Audio FM9 Firmware `13.00` binary-mined catalog (`fm9_fw13_unified_catalog.json`)
- **Scope:** Core Pitch architecture, all **16** FW 13.00 Pitch sub-types, and all **76** core Pitch parameters (Virtual Capo, Whammy, Detune, Chromatic/Diatonic Harmony, Custom Shifter, Octave Divider, Master scalers, LFO modulation, Pitch Detector/Source, Formant Correction/Shift, EQ, and Mix/Bypass routing). The remaining 36 Crystal Echoes splice/diffusion and 16-step Arpeggiator sequencing controls live in sibling split `Pitch-Crystals-Arp`.

---

## 1. Overview

The FM9 **Pitch** block (`Pit`, 2 instances, 4 channels each) is Fractal Audio's flagship multi-algorithm pitch-shifting, harmonizing, micro-detuning, drop-tuning, and sub-octave processor — sharing the same DSP engine as the Axe-Fx III, upgraded in **FM9 FW 13.00** (incorporating Axe-Fx III FW 31.03–33.00 advancements) with a **new lower-latency statistical pitch detector**, **Formant Correct (`PITCH_FORMANT`) and Formant Shift (`PITCH_FORMANTSHIFT`)**, and **Arpeggiator envelope triggering (`PITCH_THRESH`)**.

Across its **16 sub-types**, the Pitch block covers six distinct musical roles:
1. **Whole-Guitar Transposition (`Virtual Capo`):** Polyphonic drop-tuning and virtual capo shifting up to `±24` semitones (`Mix = 100%`), always placed **first in the grid immediately after Input 1** so the detector sees clean raw strings and the downstream Drive/Amp/Cab react authentically to the transposed pitch.
2. **Studio Micro-Pitch Stereo Widening (`Dual Detune`, `Quad Detune`, `Dual Detune Delay`):** Classic Eventide H910/H949/H3000 MicroPitch and 1980s Wet/Dry/Wet rack widening (`±7` to `±12` cents, e.g., EVH `−9 / +9` cents), typically placed **post-Cab** (series or parallel wet-only) for massive phase-coherent width without traditional chorus LFO wobble — or animated via built-in quadrature-phased LFO modulation and cross-feedback delays.
3. **Intelligent & Custom Harmony (`Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, `Custom Shifter`):** 2- or 4-voice scale-aware harmonies (`-25` to `+25` diatonic degrees) with 17 built-in scales, inline 4–8 note custom scales (`SCALE = CUSTOM`), 32 Global Custom Scales (`Custom Shifter`), `EQUAL` vs `JUST` intonation, real-time `Learn`, portamento `Glide`, and **clean sidechain pitch detection via `Source = INPUT 1`** when placed **after** distorted Drive/Amp blocks.
4. **Fixed Chromatic Shifting & Cascading/Static Pitch Delays (`Dual Chromatic`, `Quad Chromatic`, `Quad Chromatic Delay`):** Parallel semitone intervals (`±24` st) with either **pre-shift feedback** (`Dual`/`Quad Chromatic`, where echoes climb or fall recursively per repeat) or **post-shift feedback** (`Quad Chromatic Delay`, where echoes hold their exact shifted pitch).
5. **Expression Pitch Bending & Vintage Sub-Octave (`Classic Whammy`, `Advanced Whammy`, `Octave Divider`):** DigiTech Whammy WH-1 fixed-octave or arbitrary heel-to-toe semitone sweeps (`SMOOTH` or `STEPPED`) with Auto-Engage expression control, plus an analog flip-flop monophonic `−1`/`−2` octave sub-bass generator.
6. **Granular Spliced Echoes & Rhythmic Sequencing (`Crystal Echoes`, `Arpeggiator`):** Eventide H3000 "Crystals" reverse/forward pitch-shifted spliced echoes with diffusion, and a 16-step tempo-synced diatonic/chromatic pitch sequencer (their dedicated splice/step controls are detailed in `Pitch-Crystals-Arp`).

Because `Pitch` is CPU-intensive (especially 4-voice polyphonic modes and `Formant = ON`), choosing the leanest sub-type for the job (e.g., `Virtual Capo` instead of `Dual Chromatic` for drop-tuning, or `Dual Detune Delay` instead of separate Pitch + Delay blocks) preserves FM9 DSP headroom while unlocking cleaner routing.

---

## 2. Sub-types (16 FW 13.00 Types)

### 0. `Dual Detune`
- **Lineage & Architecture:** Models classic 2-voice studio rack micro-pitch doublers such as the **Eventide H910 / H949 / H3000 MicroPitch** and **Yamaha SPX90 / Roland SDE-style** stereo thickeners. Runs two independent micro-pitch voices (`Detune 1..2`, `±50` cents), each with its own `Delay` (`0..2000 ms` or `Dtempo 1..2`), `Feedback` (`0..100%`, pre-shift so non-zero feedback gently drifts per repeat), `Level`, `Pan`, shared `Low Cut` / `High Cut`, `Inmode` (`MONO` / `STEREO`), and built-in LFO modulation (`Lforate`/`LFO Tempo`, `Lfodepth`).
- **Sonic Character & Usage:** Produces effortless, non-oscillating (at `Lfodepth = 0%`) stereo doubling that makes a single guitar sound like a wide double-tracked studio wall or Eddie Van Halen / Steve Lukather Wet/Dry/Wet rig. Reach for it post-Cab at `−9 / +9` cents and `8–20 ms` offset delays when you want chorus-like dimension without seasick LFO pitch sweep.

### 1. `Quad Detune`
- **Lineage & Architecture:** Four-voice studio rack micro-pitch engine inspired by stacked **Eventide H3000 / Lexicon PCM** multi-voice choruses and 1980s L.A. studio vocal/guitar widening racks. Provides four independent detune voices (`Detune 1..4`), four delays (`Delay 1..4` / `Dtempo 1..4`), four feedbacks (`Feedback 1..4`) with `Fdbkmode` (`INDIVIDUAL` or `SUMMED`), Master scalers (`Mdelay`, `Mfdbk`, `Mpan`, `Mlevel`), and a built-in LFO whose modulation phase is automatically offset in quadrature (`0°`, `90°`, `180°`, `270°`) across Voices 1–4.
- **Sonic Character & Usage:** Denser, silkier, and far more enveloping than `Dual Detune`, especially for pristine clean arpeggios, shimmering ambient pads, and lush 1980s rack-chorus textures without comb-filter hollowing. Watch CPU and lower per-voice feedback before ever switching `Fdbkmode` to `SUMMED`.

### 2. `Dual Chromatic`
- **Lineage & Architecture:** Classic 2-voice fixed-interval studio pitch shifter (Eventide H3000 / DigiTech IPS-33B / Boss PS-series lineage). Shifts Voices 1 and 2 by fixed semitone offsets (`Shift 1..2`, `±24` st) plus fine `Detune 1..2` (`±50` cents), with independent `Delay 1..2` (`Dtempo 1..2`), `Level 1..2`, `Pan 1..2`, `Inmode` (`MONO`/`STEREO`), `Formant` / `Formantshift`, and **pre-shift feedback** (`Feedback 1..2`).
- **Sonic Character & Usage:** Because feedback loops *before* the pitch shifters, setting `Feedback > 0%` with octave (`+12`) or fifth (`+7`) shifts causes each successive repeat to climb (or fall) another interval, generating crystalline ascending shimmer cascades. At `Feedback = 0%`, it serves as a rock-solid fixed-interval doubler (e.g., `+12` + `−12` POG-style organ octaves, parallel 5ths, or subtle dual-octave thickening).

### 3. `Quad Chromatic`
- **Lineage & Architecture:** Four-voice fixed chromatic pitch shifter (`Shift 1..4`, `Detune 1..4`, `Delay 1..4` / `Dtempo 1..4`, `Level 1..4`, `Pan 1..4`) with **pre-shift feedback** (`Feedback 1..4`, `INDIVIDUAL` or `SUMMED`), Master scalers (`Mdelay`, `Mfdbk`, `Mpan`, `Mlevel`), and `Formant` / `Formantshift`.
- **Sonic Character & Usage:** Builds towering synthetic organs (`−12`, `+12`, `+19`, `+24` st), thick 4-note parallel chord stacks, or cascading multi-directional pitch-echo clouds where voices spiral up and down simultaneously across the stereo field. Use `Quad Chromatic Delay` instead if you want echoes that *stay* at their initial pitch rather than cascading.

### 4. `Dual Diatonic`
- **Lineage & Architecture:** Two-voice intelligent scale-aware harmonizer (Eventide H3000 Diatonic Shift / DigiTech IPS-33B / Boss PS-6 Harmonist lineage). Tracks incoming notes via the FW 13.00 statistical pitch detector (`Source`, `Trackmode`, `Tracking`) and shifts Voices 1 and 2 by diatonic scale degrees (`Harm 1..2`, `-25` to `+25` where `1` = unison) locked to `Key`, `Scale` (17 built-in scales + inline `CUSTOM`), `Learn`, `Temperament` (`EQUAL`/`JUST`), `Glide`, `Formant`/`Formantshift`, and pre-shift voice delays/feedback.
- **Sonic Character & Usage:** The go-to engine for classic twin- and triple-guitar lead harmonies (Thin Lizzy, Iron Maiden, Allman Brothers, Boston, Queen) — e.g., Voice 1 = `+3` (diatonic 3rd above) and Voice 2 = `−6` or `+5`. Place **after** Amp/Drive with **`Source = INPUT 1`** so the detector reads clean dry strings while shifting the singing distorted tone cleanly without intermodulation hash.

### 5. `Quad Diatonic`
- **Lineage & Architecture:** Four-voice intelligent scale-aware harmonizer (`Harm 1..4`, `Detune 1..4`, `Delay 1..4` / `Dtempo 1..4`, `Feedback 1..4` pre-shift, `Level 1..4`, `Pan 1..4`, `Fdbkmode` `INDIVIDUAL`/`SUMMED`, Master scalers `Mdelay`/`Mfdbk`/`Mpan`/`Mlevel`, `Key`, `Scale`, `Learn`, `Temperament`, `Glide`, and `Formant`/`Formantshift`).
- **Sonic Character & Usage:** Turns a single melodic lead line into a full 5-part Brian May guitar orchestra, lush four-part chordal brass/choir swells, or cascading in-key shimmer arpeggios when staggered delays and feedback are dialed in. Switching `Temperament` to `JUST` makes dense 4- and 5-voice distorted harmonies lock together with remarkably sweet, beat-free consonance.

### 6. `Classic Whammy`
- **Lineage & Architecture:** Single-voice real-time expression-controlled pitch-bend emulation modeled directly after the iconic **DigiTech Whammy WH-1**. Replaces free semitone endpoints with six classic fixed octave sweep modes via `Pitchmode` (`UP 1 OCT`, `DOWN 1 OCT`, `UP 2 OCT`, `DOWN 2 OCT`, `UP|DN 1 OCT`, `UP|DN 2 OCT`), swept by `Uctrl` (`0..100%` for unidirectional modes) or `Ctrl` (`-100..100%` for bipolar `UP|DN` modes), with `Quantize` (`SMOOTH` or `STEPPED`), `Trackmode` (`NOTES`/`CHORDS`), and `Tracking`.
- **Sonic Character & Usage:** Delivers instant Tom Morello (*Killing in the Name* `+2 OCT` screams), Jack White (*Seven Nation Army* / *Blue Orchid* `−1 OCT` bass riffs), Dimebag Darrell dive-bombs, and Matt Bellamy / Jonny Greenwood pitch warps. Attach an expression pedal to `Uctrl` (or `Ctrl` for bipolar) with Auto-Engage (`Off Val = 5%`, `Mix = 100%` pre-Amp) for seamless stompbox ergonomics.

### 7. `Octave Divider`
- **Lineage & Architecture:** Vintage analog monophonic sub-octave divider emulation (lineage: **Boss OC-2**, **Mu-Tron Octave Divider**, **MXR Blue Box**-style CMOS flip-flop frequency dividers). Squares the incoming waveform and divides its frequency digitally in classic analog fashion to produce two fixed sub-octave voices — **Voice 1 = `−1` octave (`−12` st)** and **Voice 2 = `−2` octaves (`−24` st)** — with `Level 1..2`, `Pan 1..2`, `Low Cut`, `High Cut`, and `Mix`.
- **Sonic Character & Usage:** Purposely raw, punchy, woody, and synth-like rather than clinically polyphonic — tracks best on clean, single-note lines played above the 5th fret (neck pickup, tone rolled slightly back) and placed **pre-Drive / pre-Amp**. Blending `Level 1` (`80–100%`) with `Level 2` (`20–50%`) and `Mix` (`40–60%`) produces cavernous Royal Blood / Jack White / stoner-rock bass-plus-guitar unison riffs.

### 8. `Crystal Echoes`
- **Lineage & Architecture:** Modeled after the legendary **Eventide H3000 "Crystals"** preset (and Eventide H910/H949 reverse pitch-shifted echoes). Pairs two independent chromatic pitch voices (`Shift 1..2`, `Detune 1..2`, `Level 1..2`, `Pan 1..2`, `Delay 1..2` / `Dtempo 1..2`, `Feedback 1..2`) with dual granular splice buffers (`Splice 1..2` / `Stempo 1..2`), `Direction` (`FORWARD`/`REVERSE`), `Xfade`/`Xfadetype`, `Fbtype` (`DUAL`/`BOTH`/`PING-PONG`), and `Diffusion`/`Diffusion Time` (detailed in `Pitch-Crystals-Arp`).
- **Sonic Character & Usage:** Ethereal, angelic, reverse-swelling shimmer clouds (`Shift 1 = +12`, `Shift 2 = +12` or `+7` with `Direction = REVERSE` and moderate `Diffusion`) famous from Brian Eno, Daniel Lanois, The Edge, and Steve Vai ambient soundscapes. Place post-Cab (series or parallel wet-only) before Reverb.

### 9. `Advanced Whammy`
- **Lineage & Architecture:** Programmable single-voice expression pitch bender expanding far beyond the DigiTech WH-1's fixed octave options. Uses `Shift 1` as **Start Shift** (heel-down `0%`, `-24..+24` st) and `Shift 2` as **Stop Shift** (toe-down `100%`, `-24..+24` st), swept continuously (`SMOOTH`) or semitone-quantized (`STEPPED`) by `Uctrl` (`0..100%`), plus `Detune 1`, `Glide`, `Trackmode`, `Tracking`, and `Formant` / `Formantshift`.
- **Sonic Character & Usage:** Unlocks custom interval throws impossible on `Classic Whammy`: whole-step pedal-steel bends (`Shift 1 = 0`, `Shift 2 = +2`), dramatic minor-3rd/5th/4th-to-5th harmony sweeps, drop-tune pedal toggles (`0` to `−2` or `−5` st), or reverse heel-up dives (`+12` to `−12`). Also excels when modulated by an LFO or Sequencer controller attached to `Uctrl`.

### 10. `Arpeggiator`
- **Lineage & Architecture:** 16-step tempo-synced diatonic/chromatic pitch sequencer (`Numsteps` 2–16, `Step 1..16`, `Numrepeats`, `Arprun`, `Tempo`, `Ampshape`/`Ampalpha`, `Panshape`/`Panalpha` in `Pitch-Crystals-Arp`) paired with core Pitch parameters: `Key`, `Scale` (including `CUSTOM`), `Learn`, `Glide`, `Formant`/`Formantshift`, and FM9 FW 13.00 / Axe-Fx III FW 31.03 **envelope triggering via `Threshold` (`PITCH_THRESH`)**.
- **Sonic Character & Usage:** Converts sustained single notes or chords into pulsing synthesizer-style rhythmic arpeggios locked to preset BPM (classic Muse *Map of the Problematique*, Radiohead, and prog-metal electronic intro textures). Setting `Threshold` above `−100 dB` (`OFF`) makes each picked note cleanly re-trigger the pattern from Step 1.

### 11. `Custom Shifter`
- **Lineage & Architecture:** Dual-voice intelligent harmonizer structurally identical to `Dual Diatonic`, except Voices 1 and 2 pull their pitch-shift maps from **two independent Global Custom Scales** (`Customscale 1` and `Customscale 2`, slots `0..31` corresponding to Global Custom Scales `1..32` programmed under `SETUP > Global Settings > Custom Scales`). Each global custom scale defines an arbitrary `±24` semitone offset for each of the 12 chromatic pitch classes (`A` through `Ab`), anchored to `Key` (and `Learn`), with `Detune 1..2`, `Delay 1..2`, `Feedback 1..2`, `Glide`, `Temperament`, and `Formant`/`Formantshift`.
- **Sonic Character & Usage:** Indispensable whenever a song mixes modes, borrows out-of-key chords, or uses non-diatonic chromatic passing-tone harmonies (*Hotel California* outro, *The Trooper*, *Battery*, Steve Vai / Brian May composed harmony lines). Because Voice 1 and Voice 2 can reference *different* global custom scales simultaneously, a single Pitch block can generate custom 3-part harmonized arrangements tailored note-for-note to a specific solo.

### 12. `Quad Chromatic Delay`
- **Lineage & Architecture:** Four-voice fixed chromatic pitch shifter (`Shift 1..4`, `Detune 1..4`, `Level 1..4`, `Pan 1..4`) integrated with four 2000 ms tempo-syncable delay lines (`Delay 1..4` / `Dtempo 1..4`), `Inmode` (`MONO`/`STEREO`), `Fdbkmode` (`INDIVIDUAL`/`SUMMED`), and Master scalers (`Mdelay`, `Mfdbk`, `Mpan`, `Mlevel`), with one decisive architectural difference from `Quad Chromatic`: **feedback is tapped AFTER the pitch shifters**.
- **Sonic Character & Usage:** Because feedback occurs post-shift, echoes remain locked at their exact shifted pitch on every repeat instead of spiraling endlessly upward or downward. Reach for it whenever you want stable octave-up/octave-down/fifth rhythmic stereo echoes, lush non-cascading ambient chord delays, or wide rhythmic pitch-shifted delay beds that never turn dissonant as trails decay.

### 13. `Quad Diatonic Delay`
- **Lineage & Architecture:** Four-voice intelligent scale-aware harmonizer (`Harm 1..4`, `Key`, `Scale`, `Learn`, `Temperament`, `Glide`, `Formant`/`Formantshift`, `Detune 1..4`, `Level 1..4`, `Pan 1..4`) paired with four 2000 ms delay lines (`Delay 1..4` / `Dtempo 1..4`), `Fdbkmode` (`INDIVIDUAL`/`SUMMED`), and Master scalers — likewise routing **feedback AFTER the pitch shifters**.
- **Sonic Character & Usage:** Every harmonized echo stays strictly locked to the in-key harmony note throughout its decay rather than re-shifting through the harmonizer on each feedback pass. Ideal for soaring harmonized rhythmic delay solos (The Edge, Steve Vai, Brian May, modern worship/ambient swells) where four staggered tempo-synced harmonies trail behind the dry guitar cleanly in key.

### 14. `Virtual Capo`
- **Lineage & Architecture:** Dedicated single-voice low-latency polyphonic whole-instrument transposition engine (lineage: **DigiTech Drop** / **Whammy DT**), powered in FM9 FW 13.00 by Fractal's upgraded statistical pitch detector and newly integrated **`Formant` (`Formant Correct`) + `Formantshift`** controls. Defaults to `Mix = 100%` (full transposition), shifts via `Shift 1` (`-24..+24` semitones) plus fine `Detune 1` (`±50` cents), and exposes `Trackmode` (`NOTES`/`CHORDS`), `Tracking` (`0..10`), `Low Cut`, and `High Cut`.
- **Sonic Character & Usage:** The gold-standard utility for instant Eb standard (`−1`), D standard (`−2`), C# / Drop-B (`−3` to `−5`), or physical-capo simulation (`+1` to `+7`) without switching guitars mid-set. **Always place FIRST in the chain (right after Input 1, before Wah/Drive/Amp)** with `Mix = 100%`; enable `Formant = ON` on shifts larger than `±2` semitones to prevent muddy/ogre low-tuning bloat or thin chipmunk highs, and roll `Low Cut` to `60–100 Hz` when down-tuning heavily to keep high-gain amps tight.

### 15. `Dual Detune Delay`
- **Lineage & Architecture:** Dedicated studio rack micro-pitch + stereo/cross-feedback delay hybrid (added in Axe-Fx III FW 19.04 / FM9 FW 3.00+), modeling an **Eventide H3000 MicroPitch** or **H910/H949** paired with a dual-engine studio delay (Lexicon PCM-70 / TC 2290 W/D/W rack) inside one block. Combines two independent detune voices (`Detune 1..2`, `±50` cents) with two 2000 ms delay lines (`Delay 1..2` / `Dtempo 1..2`), **post-shift feedback** (so repeating echoes never drift further out of tune!), a full **2×2 feedback + cross-feedback matrix** (`Feedback 1` = `1->1`, `Feedback 2` = `2->2`, `Feedback 3` = `1->2`, `Feedback 4` = `2->1`), `Lforate`/`LFO Tempo`/`Lfodepth`, `Low Cut`, `High Cut`, and `Inmode` (`MONO`/`STEREO`).
- **Sonic Character & Usage:** The premier all-in-one EVH / Michael Landau / Steve Lukather Wet/Dry/Wet stereo widener and lush detuned stereo/ping-pong delay. Because feedback sits after detune, you can run long musical delays (`1/4` + dotted `1/8` with cross-feedback) kissed with `−9 / +9` cents of Eventide magic without repeats turning sour.

---

## 3. Parameters (76 Controls — Exact FW 13.00 Symbols)

### A. Core Type & Whammy Controls (`PITCH_TYPE`, `PITCH_PITCHMODE`, `PITCH_CTRL`, `PITCH_UCTRL`, `PITCH_QUANTIZE`)

#### `PITCH_TYPE` (Label: `Type`, pid=0, enum: 16 options)
- **TECHNICAL:** 16-state master algorithm selector (ordinals `0..15`) that reconfigures the Pitch block's DSP topology, voice count (1, 2, or 4), feedback tap point (pre-shift vs post-shift), LFO/splice/arpeggiator sub-engines, and visible parameter set.
- **FUNCTIONAL:** Always pick `Type` first before dialing any other parameter. Use `Virtual Capo` for drop-tuning/capo, `Dual Detune` / `Dual Detune Delay` / `Quad Detune` for Eventide-style stereo widening, `Dual/Quad Diatonic` or `Custom Shifter` for in-key harmonies, `Dual/Quad Chromatic` for fixed shifts/shimmer cascades, `Quad Chromatic/Diatonic Delay` for non-cascading pitch echoes, `Classic`/`Advanced Whammy` for expression pitch bends, `Octave Divider` for vintage analog sub-octaves, and `Crystal Echoes` / `Arpeggiator` for ambient/sequenced effects.
- **INTERDEPENDENCIES:** Selecting `Type` resets type-dependent defaults (for example, `Virtual Capo` and `Whammy` default `Mix` to `100%`) and gates which parameters are active (`Harm 1..4`, `Shift 1..4`, `Pitchmode`, `Ctrl`/`Uctrl`, `Customscale 1..2`, `Fdbkmode`, `Mdelay..Mlevel`, `Lforate..Lfodepth`, `Thresh`, `Formant`, and sibling `crystals_arp` controls). Channels A–D let one Pitch block hold four completely different types (e.g., Ch A = `Virtual Capo`, Ch B = `Classic Whammy`, Ch C = `Octave Divider`, Ch D = `Dual Detune`) if placed appropriately in the chain.
- **ENUM VALUES:**
  - `0: Dual Detune` — **T:** 2-voice micro-pitch detuner (`±50` cents) with independent voice delays, pre-shift feedback, LFO modulation, and Mono/Stereo input. **F:** Classic EVH/Eventide H910/H3000 subtle stereo widener and zero-wobble double-tracking post-Cab.
  - `1: Quad Detune` — **T:** 4-voice micro-pitch detuner with 4 delays, `INDIVIDUAL`/`SUMMED` feedback, Master scalers, and quadrature-phased (`0°/90°/180°/270°`) LFO modulation. **F:** Dense, silky 1980s rack multi-voice chorus and wide clean/ambient stereo thickening.
  - `2: Dual Chromatic` — **T:** 2-voice fixed semitone shifter (`±24` st) with fine detune, Formant controls, and pre-shift feedback loops. **F:** Fixed-interval octave/5th doubling or ascending/descending cascading shimmer echoes when feedback > 0%.
  - `3: Quad Chromatic` — **T:** 4-voice fixed semitone shifter (`±24` st) with pre-shift `INDIVIDUAL`/`SUMMED` feedback, Master scalers, and Formant controls. **F:** Organ-like 4-voice octave/fifth stacks and complex multi-directional cascading pitch trails.
  - `4: Dual Diatonic` — **T:** 2-voice intelligent scale-aware harmonizer (`Harm 1..2`, Key/Scale/Custom/Learn, `EQUAL`/`JUST` temperament, Glide, Formant) with pre-shift delay/feedback. **F:** Classic twin- and triple-guitar rock/metal harmonies (Thin Lizzy, Iron Maiden, Boston, Queen).
  - `5: Quad Diatonic` — **T:** 4-voice intelligent scale-aware harmonizer (`Harm 1..4`) with `INDIVIDUAL`/`SUMMED` pre-shift feedback, Master scalers, Glide, Temperament, and Formant. **F:** Full 4- and 5-part Brian May guitar orchestras, lush chordal swells, and in-key pitch cascades.
  - `6: Classic Whammy` — **T:** Single-voice DigiTech Whammy WH-1 emulator using fixed octave `Pitchmode` presets swept by `Uctrl`/`Ctrl` with `SMOOTH`/`STEPPED` quantization. **F:** Iconic +1/+2 octave screams, dive-bombs, and octave-down riffs controlled via an Auto-Engage expression pedal.
  - `7: Octave Divider` — **T:** Analog flip-flop monophonic frequency divider generating fixed `−1` octave (Voice 1) and `−2` octave (Voice 2) sub-harmonics. **F:** Raw, woody, synth-like vintage Boss OC-2/Mu-Tron sub-bass doubling for single-note riffs pre-Amp.
  - `8: Crystal Echoes` — **T:** Dual spliced reverse/forward chromatic pitch-shifted echo engine with crossfade windowing, dual/ping-pong feedback, and diffusion (Eventide H3000 Crystals lineage). **F:** Ethereal reverse-swelling shimmer clouds and ambient Eno/Edge/Vai soundscapes.
  - `9: Advanced Whammy` — **T:** Single-voice programmable expression pitch bender sweeping between arbitrary `Shift 1` (Start) and `Shift 2` (Stop) semitone bounds (`±24` st) via `Uctrl`. **F:** Custom pedal-steel +2 st bends, arbitrary harmony sweeps, reverse dives, or LFO/Sequencer-automated pitch warps.
  - `10: Arpeggiator` — **T:** 16-step tempo-synced diatonic/chromatic pitch sequencer with amplitude/pan shaping and FW 13.00 envelope `Threshold` re-triggering. **F:** Rhythmic synth-like arpeggio patterns locked to preset BPM from held chords or picked notes.
  - `11: Custom Shifter` — **T:** Dual-voice intelligent harmonizer mapping each of the 12 chromatic notes to arbitrary `±24` st shifts via two Global Custom Scales (`Customscale 1..2`). **F:** Non-diatonic, modal-mixture, and song-specific composed harmonies (*Hotel California*, *The Trooper*, Vai/May lines).
  - `12: Quad Chromatic Delay` — **T:** 4-voice fixed chromatic shifter with 2000 ms delays and **post-shift feedback** (`INDIVIDUAL`/`SUMMED`), Master scalers, and Mono/Stereo input. **F:** Stable, non-cascading octave/fifth rhythmic stereo echoes that stay locked at their shifted pitch as trails decay.
  - `13: Quad Diatonic Delay` — **T:** 4-voice intelligent scale-aware harmonizer with 2000 ms delays and **post-shift feedback** (`INDIVIDUAL`/`SUMMED`), Master scalers, Temperament, Glide, and Formant. **F:** Soaring harmonized rhythmic stereo delays that stay cleanly in key on every repeat without pitch drift.
  - `14: Virtual Capo` — **T:** Single-voice low-latency polyphonic whole-instrument transposition engine (`Shift 1`, `Detune 1`, `Trackmode`, `Tracking`, `Formant`, `Formantshift`), defaulting to `Mix = 100%`. **F:** Drop-tuning (Eb, D, C#, B) or virtual capo (+1..+7 st) placed first after Input 1 with zero physical re-tuning.
  - `15: Dual Detune Delay` — **T:** 2-voice micro-pitch detuner paired with two 2000 ms delays, **post-shift feedback**, 2×2 cross-feedback matrix (`Feedback 1..4`), and LFO modulation. **F:** All-in-one EVH/Eventide H3000 MicroPitch W/D/W stereo widener and lush detuned stereo/ping-pong delay.

#### `PITCH_PITCHMODE` (Label: `Pitchmode`, pid=1, enum: 6 options; UI: `Whammy Mode`)
- **TECHNICAL:** Six-state preset pitch-range selector active exclusively in `Classic Whammy` (ordinals `0..5`), defining the exact interval throw mapped to `Uctrl` (unipolar modes `0..3`) or `Ctrl` (bipolar modes `4..5`).
- **FUNCTIONAL:** Emulates the iconic rotary selector on a DigiTech Whammy pedal. Choose `UP 2 OCT` for piercing Tom Morello/Matt Bellamy screams, `DOWN 1 OCT` for faux bass lines, `DOWN 2 OCT` for Floyd Rose dive-bomb floor drops, and `UP|DN 1 OCT` or `UP|DN 2 OCT` for center-resting pitch-wheel bends in either direction.
- **INTERDEPENDENCIES:** Active only when `PITCH_TYPE = Classic Whammy`. Unidirectional modes (`UP 1 OCT`, `DOWN 1 OCT`, `UP 2 OCT`, `DOWN 2 OCT`) are swept by `PITCH_UCTRL` (`0..100%`); bipolar modes (`UP|DN 1 OCT`, `UP|DN 2 OCT`) are swept by `PITCH_CTRL` (`-100..100%`). Interacts with `PITCH_QUANTIZE` (`SMOOTH` vs `STEPPED`).
- **ENUM VALUES:**
  - `0: UP 1 OCT` — **T:** Sweeps pitch smoothly or stepped from `0` semitones (`Uctrl = 0%`) up to `+12` semitones (`Uctrl = 100%`). **F:** Musical single-octave bends, Jack White/Satriani high-octave jumps, and bright upper-register screams.
  - `1: DOWN 1 OCT` — **T:** Sweeps pitch from `0` semitones (`Uctrl = 0%`) down to `−12` semitones (`Uctrl = 100%`). **F:** Instant faux-bass octave riffs (*Seven Nation Army*), baritone drops, and controlled bass dives.
  - `2: UP 2 OCT` — **T:** Sweeps pitch from `0` semitones (`Uctrl = 0%`) up to `+24` semitones (`Uctrl = 100%`). **F:** The signature Rage Against the Machine / Radiohead / Muse two-octave harmonic shriek.
  - `3: DOWN 2 OCT` — **T:** Sweeps pitch from `0` semitones (`Uctrl = 0%`) down to `−24` semitones (`Uctrl = 100%`). **F:** Classic Whammy "Dive Bomb" mode simulating slack-string Floyd Rose whammy-bar drops to subsonic rumble.
  - `4: UP|DN 1 OCT` — **T:** Bipolar sweep from `−12` semitones (`Ctrl = -100%`) through unison (`Ctrl = 0%`) to `+12` semitones (`Ctrl = +100%`). **F:** Synth pitch-wheel-style bidirectional octave bending with a spring-centered expression pedal or bipolar LFO.
  - `5: UP|DN 2 OCT` — **T:** Bipolar sweep from `−24` semitones (`Ctrl = -100%`) through unison (`Ctrl = 0%`) to `+24` semitones (`Ctrl = +100%`). **F:** Extreme four-octave total bend range for wild sound-design dives and soaring two-octave climbs from one pedal.

#### `PITCH_CTRL` (Label: `Ctrl`, pid=2, cont `[-100 .. 100 %]`, linear; UI: `Control`)
- **TECHNICAL:** Bipolar pitch-sweep control spanning `-100%` to `+100%` (with `0%` = unshifted unison center), driving `Classic Whammy` whenever `PITCH_PITCHMODE` is set to a bidirectional mode (`UP|DN 1 OCT` or `UP|DN 2 OCT`).
- **FUNCTIONAL:** Attach an external expression pedal (ideally center-detented or spring-returned), MIDI pitch wheel, or bipolar LFO modifier to `Ctrl`. Pulling toward `-100%` dives down 1 or 2 octaves; pushing toward `+100%` rises up 1 or 2 octaves; resting at `0%` returns cleanly to concert pitch.
- **INTERDEPENDENCIES:** Active in `Classic Whammy` bipolar modes (`UP|DN 1 OCT`, `UP|DN 2 OCT`). Unidirectional `Classic Whammy` modes and `Advanced Whammy` use `PITCH_UCTRL` (`0..100%`) instead. Subject to `PITCH_QUANTIZE` (`SMOOTH` vs `STEPPED`) and Modifier Auto-Engage / Damping (`10–30 ms` for snappy whammy response without zipper noise).

#### `PITCH_UCTRL` (Label: `Uctrl`, pid=3, cont `[0 .. 100 %]`, linear; UI: `Control`)
- **TECHNICAL:** Unipolar pitch-sweep control spanning `0%` (heel-down / start pitch) to `100%` (toe-down / target pitch), driving unidirectional `Classic Whammy` modes (`UP 1 OCT`, `DOWN 1 OCT`, `UP 2 OCT`, `DOWN 2 OCT`) and `Advanced Whammy` (interpolating between `Shift 1` at `0%` and `Shift 2` at `100%`).
- **FUNCTIONAL:** Primary modifier target for a standard expression pedal. Leave at `0%` heel-down and rock to `100%` for expressive bends, or assign an LFO/Sequencer modifier for automated rhythmic pitch leaps (e.g., Muse *Map of the Problematique*).
- **INTERDEPENDENCIES:** Active in unidirectional `Classic Whammy` modes and `Advanced Whammy`. In `Advanced Whammy`, `0%` equals `PITCH_SHIFT1` and `100%` equals `PITCH_SHIFT2`. Enable Modifier **Auto-Engage** (e.g., `Fast Pos`, `Off Val = 5%`, `Damping = 10–25 ms`) to bypass automatically at heel-down; governed by `PITCH_QUANTIZE`.

#### `PITCH_QUANTIZE` (Label: `Quantize`, pid=10, enum: 2 options)
- **TECHNICAL:** Two-state pitch-trajectory quantizer (`SMOOTH`, `STEPPED`) that determines whether continuous movement of `Ctrl`/`Uctrl` (or pitch modulation) slides smoothly through microtones or snaps discretely to semitone/scale steps.
- **FUNCTIONAL:** Keep on `SMOOTH` for authentic guitar/DigiTech Whammy continuous glissando bends and pedal-steel slides; switch to `STEPPED` for robotic video-game arpeggios, chiptune staircase sweeps, or glitchy chromatic-run pedal sweeps.
- **INTERDEPENDENCIES:** Directly shapes the sweep behavior of `PITCH_CTRL` and `PITCH_UCTRL` in `Classic Whammy` and `Advanced Whammy`. When `STEPPED`, rapid sweeps can be softened slightly via `PITCH_GLIDE` (where supported) or Modifier Damping.
- **ENUM VALUES:**
  - `0: SMOOTH` — **T:** Interpolates pitch continuously with full microtonal resolution across the entire controller sweep. **F:** Authentic DigiTech Whammy pedal bends, dive-bombs, and vocal glissandos.
  - `1: STEPPED` — **T:** Quantizes the continuous sweep output to discrete semitone increments, eliminating in-between microtones. **F:** Synthetic staircase sweeps, glitchy electronic riffs, and crisp semitone-stepping pedal effects.

---

### B. Diatonic Harmony, Key, Scale, Custom Scales & Intonation (`PITCH_HARM1..4`, `PITCH_KEY`, `PITCH_SCALE`, `PITCH_LEARN`, `PITCH_TONIC`, `PITCH_CUSTOMNOTES`, `PITCH_NOTE2..8`, `PITCH_CUSTOMSCALE1..2`, `PITCH_TEMPERAMENT`, `PITCH_GLIDE`)

#### `PITCH_HARM1` .. `PITCH_HARM4` (Labels: `Harm 1`..`Harm 4`, pids=4..7, enum: 49 options: `-25..-2, 1..25`)
- **TECHNICAL:** Diatonic scale-degree harmony interval selectors for Voices 1 through 4 (49 discrete values: `-25` through `-2` descending, `1` for unison, and `2` through `25` ascending; note there is no `0` or `-1` because standard music-theory intervals count unison as `1`). Active Voices: `Harm 1..2` in `Dual Diatonic`; `Harm 1..4` in `Quad Diatonic` and `Quad Diatonic Delay`. Each voice dynamically calculates the exact semitone shift required to stay inside the chosen `Key` and `Scale` (including `CUSTOM`).
- **FUNCTIONAL:** Classic musical intervals: `3` (diatonic 3rd up — Iron Maiden/Thin Lizzy twin lead), `-3` (3rd below — warm lower harmony), `5` (diatonic 5th up — triumphant Queen/Boston power harmony), `-4` (4th below — classic inverted 5th harmony), `6` (6th up — open soaring lead), `-6` (6th below — inverted 3rd), `8` (octave up), `-8` (octave down), and `15` / `-15` (two octaves up/down). Pair `Harm 1 = 3` and `Harm 2 = 5` (or `-6`) for instant 3-part triad leads, or spread `Harm 1..4` across `-8`, `-3`, `3`, `5` in Quad Diatonic for a 5-part Brian May guitar choir.
  - **Voice 1 (`PITCH_HARM1`, pid=4):** Primary harmony voice in `Dual Diatonic`, `Quad Diatonic`, and `Quad Diatonic Delay` (typically carries the main 3rd or 5th harmony, panned left or slightly off-center).
  - **Voice 2 (`PITCH_HARM2`, pid=5):** Second harmony voice in `Dual Diatonic`, `Quad Diatonic`, and `Quad Diatonic Delay` (often set to an opposing/complementary interval such as `-6`, `5`, or `-3`, panned opposite Voice 1; set `Level 2 = 0%` when only a single harmony voice is desired).
  - **Voice 3 (`PITCH_HARM3`, pid=6):** Third harmony voice in `Quad Diatonic` and `Quad Diatonic Delay` (used to add upper/lower octave or triad-completing voices in 4-voice stacks and rhythmic harmonized delays).
  - **Voice 4 (`PITCH_HARM4`, pid=7):** Fourth harmony voice in `Quad Diatonic` and `Quad Diatonic Delay` (completes 4-part chordal voicings or outer stereo delay taps).
- **INTERDEPENDENCIES:** Governed completely by `PITCH_KEY`, `PITCH_SCALE` (and `PITCH_CUSTOMNOTES`/`PITCH_NOTE2..8` when `SCALE = CUSTOM`), `PITCH_TEMPERAMENT`, `PITCH_GLIDE`, `PITCH_SOURCE`, `PITCH_TRACKMODE`, and `PITCH_TRACKING`. Fine-tunable in cents via `PITCH_DETUNE1..4` and scaled in level/pan/delay/feedback by `PITCH_LEVEL1..4`, `PITCH_PAN1..4`, `PITCH_DELAY1..4`, `PITCH_FEEDBACK1..4`, and `PITCH_MLEVEL`/`PITCH_MPAN`/`PITCH_MDELAY`/`PITCH_MFDBK`.

#### `PITCH_KEY` (Label: `Key`, pid=8, enum: 12 options: `A`..`Ab`)
- **TECHNICAL:** Twelve-state chromatic root/tonic selector (ordinals `0..11`: `A`, `Bb`, `B`, `C`, `Db`, `D`, `Eb`, `E`, `F`, `Gb`, `G`, `Ab`) establishing the tonal center (`1`) for all intelligent scale calculations in `Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, `Custom Shifter`, and `Arpeggiator`.
- **FUNCTIONAL:** Set `Key` to match the song's tonal center (e.g., `E` + `AEOLIAN MIN` for E minor metal leads, `G` + `IONIAN MAJ` for G major rock). Remember relative major/minor equivalence (e.g., `C` `IONIAN MAJ` shares identical notes with `A` `AEOLIAN MIN`, though the tonic anchor for `JUST` intonation and pentatonic/custom scales follows `Key` directly). Can be switched mid-song via Channels A–D, Scene Controllers, or real-time `PITCH_LEARN`.
- **INTERDEPENDENCIES:** Works directly with `PITCH_SCALE`, `PITCH_CUSTOMSCALE1..2` (transposes Global Custom Scales to the active key), `PITCH_TEMPERAMENT` (`JUST` computes pure ratios relative to `Key`), and `PITCH_LEARN` (which overwrites `Key` dynamically from the played note).
- **ENUM VALUES:**
  - `0: A` — **T:** Sets tonic root to A (A = 0 semitone reference). **F:** Classic rock/metal keys of A Minor and A Major (e.g., *All Along the Watchtower* relative, *Stairway*, countless blues/hard-rock solos).
  - `1: Bb` — **T:** Sets tonic root to B-flat / A-sharp. **F:** Horn-section jazz/R&B keys, Bb blues/rock, and Eb-tuned guitars playing B shapes.
  - `2: B` — **T:** Sets tonic root to B. **F:** Classic hard-rock/metal keys of B Minor (*Hotel California*, *Comfortably Numb*) and B Major.
  - `3: C` — **T:** Sets tonic root to C. **F:** Natural all-white-key reference (C Major / C Minor) and clean pop/prog harmonies.
  - `4: Db` — **T:** Sets tonic root to D-flat / C-sharp. **F:** C# Minor modern rock/metal harmonies and Eb-tuned guitars playing D shapes.
  - `5: D` — **T:** Sets tonic root to D. **F:** Drop-D metal/rock riffs (D Minor / D Dorian / D Major) and bright country/classic-rock leads.
  - `6: Eb` — **T:** Sets tonic root to E-flat / D-sharp. **F:** Half-step-down guitar standards (Hendrix, SRV, Van Halen, Alice in Chains, Guns N' Roses in Eb).
  - `7: E` — **T:** Sets tonic root to E. **F:** The quintessential standard-tuned guitar key for E Minor (*The Trooper*, *Boys Are Back in Town* modulations) and E Major rock/blues.
  - `8: F` — **T:** Sets tonic root to F. **F:** F Major / F Minor jazz, pop, soul, and neoclassical shred passages.
  - `9: Gb` — **T:** Sets tonic root to G-flat / F-sharp. **F:** F# Minor classic rock/metal leads and Eb-tuned guitars playing G shapes.
  - `10: G` — **T:** Sets tonic root to G. **F:** Bright classic-rock, country, and folk keys (G Major / G Mixolydian / G Minor).
  - `11: Ab` — **T:** Sets tonic root to A-flat / G-sharp. **F:** Eb-tuned guitars playing A shapes (G# Minor / Ab Major rock and R&B).

#### `PITCH_SCALE` (Label: `Scale`, pid=9, enum: 18 options)
- **TECHNICAL:** Eighteen-state musical scale-formula selector (ordinals `0..17`) defining the exact pitch-class interval table used by `Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, and `Arpeggiator` to translate `Harm 1..4` (or `Step 1..16`) scale degrees into real-time semitone shifts around `PITCH_KEY`.
- **FUNCTIONAL:** Covers all seven diatonic church modes, jazz/neoclassical minor scales, symmetrical jazz/tension scales (`DIMINISHED`, `WHOLE TONE`, `DOM. SEVEN`, `DIM. WHOLE`), rock/blues pentatonics, `CHROMATIC`, and an inline programmable `CUSTOM` scale builder (`4..8` notes). When a single key/scale cannot cover chromatic passing tones or chord-change modulations, switch `PITCH_TYPE` to `Custom Shifter` or change Pitch Channels A–D per chord section.
- **INTERDEPENDENCIES:** Anchored by `PITCH_KEY`. Selecting `17: CUSTOM` activates the inline scale-definition parameters `PITCH_CUSTOMNOTES` (`4..8`), `PITCH_TONIC` (`0`), and `PITCH_NOTE2..8`. Unused in `Custom Shifter` (which uses `PITCH_CUSTOMSCALE1..2`), `Chromatic`, `Detune`, `Whammy`, `Virtual Capo`, `Octave Divider`, and `Crystal Echoes`.
- **ENUM VALUES:**
  - `0: IONIAN MAJ` — **T:** Major scale (`1 - 2 - 3 - 4 - 5 - 6 - 7`; semitones `0, 2, 4, 5, 7, 9, 11`). **F:** Bright, triumphant pop, country, Boston/Allman Brothers/Queen major-key twin leads.
  - `1: DORIAN` — **T:** 2nd mode of Major (`1 - 2 - b3 - 4 - 5 - 6 - b7`; `0, 2, 3, 5, 7, 9, 10`). **F:** Smooth minor-with-natural-6th harmonies for Santana, Pink Floyd, fusion, and modal rock jams.
  - `2: PHRYGIAN` — **T:** 3rd mode of Major (`1 - b2 - b3 - 4 - 5 - b6 - b7`; `0, 1, 3, 5, 7, 8, 10`). **F:** Dark, Spanish/Middle-Eastern and thrash-metal harmonies featuring the tense minor-2nd color.
  - `3: LYDIAN` — **T:** 4th mode of Major (`1 - 2 - 3 - #4 - 5 - 6 - 7`; `0, 2, 4, 6, 7, 9, 11`). **F:** Dreamy, floating Steve Vai / Joe Satriani raised-4th major harmonies.
  - `4: MIXOLYDIAN` — **T:** 5th mode of Major (`1 - 2 - 3 - 4 - 5 - 6 - b7`; `0, 2, 4, 5, 7, 9, 10`). **F:** Bluesy dominant-7th major rock, Grateful Dead/Allman Brothers, and classic southern-rock twin leads.
  - `5: AEOLIAN MIN` — **T:** Natural Minor / 6th mode of Major (`1 - 2 - b3 - 4 - 5 - b6 - b7`; `0, 2, 3, 5, 7, 8, 10`). **F:** The workhorse hard-rock and metal twin-guitar scale (Iron Maiden, Thin Lizzy, Metallica, Megadeth).
  - `6: LOCRIAN` — **T:** 7th mode of Major (`1 - b2 - b3 - 4 - b5 - b6 - b7`; `0, 1, 3, 5, 6, 8, 10`). **F:** Unstable half-diminished tension harmonies for dissonant metal riffs and dark film-score textures.
  - `7: MEL. MINOR` — **T:** Jazz / ascending Melodic Minor (`1 - 2 - b3 - 4 - 5 - 6 - 7`; `0, 2, 3, 5, 7, 9, 11`). **F:** Sophisticated modern jazz, fusion, and minor-major-7th chordal harmonies.
  - `8: HARM. MINOR` — **T:** Harmonic Minor (`1 - 2 - b3 - 4 - 5 - b6 - 7`; `0, 2, 3, 5, 7, 8, 11`). **F:** Neoclassical shred (Yngwie Malmsteen, Randy Rhoads, Avenged Sevenfold) with dramatic raised-7th leading-tone pull.
  - `9: DIMINISHED` — **T:** Symmetric 8-note Whole-Half Diminished octatonic (`1 - 2 - b3 - 4 - b5 - b6 - 6 - 7`; `0, 2, 3, 5, 6, 8, 9, 11`). **F:** Symmetrical minor-3rd tension runs, neoclassical diminished sweeps, and jazz passing harmonies.
  - `10: WHOLE TONE` — **T:** Symmetric 6-note Whole-Tone scale (`1 - 2 - 3 - #4 - #5 - b7`; `0, 2, 4, 6, 8, 10`). **F:** Dreamy, impressionistic, rootless sci-fi and augmented-chord harmonies.
  - `11: DOM. SEVEN` — **T:** Symmetric 8-note Half-Whole Diminished / Dominant 7th scale (`1 - b2 - #2 - 3 - #4 - 5 - 6 - b7`; `0, 1, 3, 4, 6, 7, 9, 10`). **F:** Jazz/fusion altered-dominant V7 tension lines (b9/#9/#11/13 colors) resolving cleanly into I.
  - `12: DIM. WHOLE` — **T:** Diminished Whole-Tone / Altered / Super Locrian (`1 - b2 - #2 - 3 - #4 - #5 - b7`; `0, 1, 3, 4, 6, 8, 10`). **F:** Maximum outside jazz-fusion V7alt dominant harmonies (b9, #9, #11, b13).
  - `13: PENTA. MAJ` — **T:** 5-note Major Pentatonic (`1 - 2 - 3 - 5 - 6`; `0, 2, 4, 7, 9`). **F:** Open, consonant country, classic-rock, and gospel pentatonic harmonies free of dissonant 4th/7th rubs.
  - `14: PENTA. MIN` — **T:** 5-note Minor Pentatonic (`1 - b3 - 4 - 5 - b7`; `0, 3, 5, 7, 10`). **F:** Punchy blues-rock and hard-rock pentatonic lead doubling that stays strictly within box-pattern notes.
  - `15: BLUES` — **T:** 6-note Minor Blues scale (`1 - b3 - 4 - b5 - 5 - b7`; `0, 3, 5, 6, 7, 10`). **F:** Gritty blues-rock phrasing that preserves the signature flat-5th "blue note" inside harmonized passages.
  - `16: CHROMATIC` — **T:** Full 12-semitone chromatic scale (`0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11`). **F:** Converts diatonic interval degrees into uniform semitone steps (useful for fixed-interval arpeggiator runs or chromatic parallel shifts).
  - `17: CUSTOM` — **T:** Engages the Pitch block's inline Custom Scale table defined by `Customnotes` (`4..8`), fixed `Tonic` (`0`), and `Note 2..8`. **F:** Harmonize exotic scales (Phrygian Dominant, Hungarian Minor, Hirajoshi) or 4-note chord arpeggios without touching Global Custom Scales.

#### `PITCH_LEARN` (Label: `Learn`, pid=101, enum: 2 options: `OFF`, `ON`)
- **TECHNICAL:** Real-time pitch-detector key-capture switch (`OFF`, `ON`). When switched `ON`, the pitch detector listens to the next incoming single note (from `PITCH_SOURCE`) and immediately overwrites `PITCH_KEY` to match that note's pitch class.
- **FUNCTIONAL:** Attach a momentary footswitch or Control Switch modifier to `Learn` so you can step on it, strike a single root note right before a key-change solo, and release (`OFF`) to lock the harmonizer cleanly into the new key mid-song without bending over or consuming extra channels.
- **INTERDEPENDENCIES:** Directly overwrites `PITCH_KEY` using the signal tapped by `PITCH_SOURCE`. Always return `Learn` to `OFF` after capturing the root note, otherwise every note you play continuously shifts `Key` and destroys harmony tracking.
- **ENUM VALUES:**
  - `0: OFF` — **T:** Normal locked-key operation; `PITCH_KEY` remains fixed at its stored/selected pitch class. **F:** Standard playing state for all harmonized performance.
  - `1: ON` — **T:** Enables live key-capture mode; incoming notes detected by the pitch detector overwrite `PITCH_KEY` in real time. **F:** Temporarily engage (ideally via momentary footswitch) while striking one clean root note to teach the Pitch block a new key on the fly.

#### `PITCH_TONIC` (Label: `Tonic`, pid=107, cont `[0 .. 0]`, linear)
- **TECHNICAL:** Fixed zero-semitone anchor (`0 .. 0` catalog range) representing **Note 1 (the Tonic / root degree = 0 semitones)** of the Pitch block's inline Custom Scale builder (`PITCH_SCALE = CUSTOM`). Functions as a non-editable structural reference anchor rather than a sweepable sound parameter; actual musical key transposition is handled exclusively by `PITCH_KEY`.
- **FUNCTIONAL:** Confirms that Note 1 of every inline custom scale always sits at `0` semitones above `Key`, with `Note 2..8` defining ascending semitone intervals above this tonic root. Leave untouched — change `Key` to transpose the custom scale into any song key.
- **INTERDEPENDENCIES:** Displayed alongside `PITCH_CUSTOMNOTES` and `PITCH_NOTE2..8` when `PITCH_SCALE = CUSTOM`. Actual pitch center is always set by `PITCH_KEY`.

#### `PITCH_CUSTOMNOTES` (Label: `Customnotes`, pid=63, numeric_enum `[4 .. 8]`)
- **TECHNICAL:** Integer selector (`4` to `8`) defining how many pitch-class degrees compose the inline Custom Scale when `PITCH_SCALE = CUSTOM` (Note 1 = fixed `Tonic` at `0`, followed by `Note 2` through `Note N`).
- **FUNCTIONAL:** Choose `4` for four-note chord-tone arpeggio harmonies (e.g., Maj7, Min7, Dim7), `5` for exotic pentatonics (Japanese Hirajoshi, In-Sen, Egyptian), `6` for hexatonic scales (Augmented, Major Blues), `7` for custom seven-note scales (Phrygian Dominant `0,1,4,5,7,8,10`, Hungarian Minor `0,2,3,6,7,8,11`, Double Harmonic), or `8` for octatonic/bebop scales.
- **INTERDEPENDENCIES:** Active only when `PITCH_SCALE = CUSTOM` (in `Dual/Quad Diatonic`, `Quad Diatonic Delay`, and `Arpeggiator`). Gates how many of `PITCH_NOTE2..8` participate in the scale table (e.g., setting `Customnotes = 5` uses `Tonic` + `Note 2..5` and ignores `Note 6..8`).

#### `PITCH_NOTE2` .. `PITCH_NOTE8` (Labels: `Note 2`..`Note 8`, pids=64..70, cont with ascending slot ranges)
- **TECHNICAL:** Seven semitone-interval controls defining scale degrees 2 through 8 (above `Tonic = 0`) for the inline Custom Scale when `PITCH_SCALE = CUSTOM`. Each consecutive slot's numeric bounds shift up by 1 semitone to preserve strictly ascending scale order within an octave:
  - **`PITCH_NOTE2`** (pid=64, `[1 .. 6]`): 2nd scale note above Tonic (1 = `b2`, 2 = `2`, 3 = `b3`, 4 = `3`, 5 = `4`, 6 = `b5`).
  - **`PITCH_NOTE3`** (pid=65, `[2 .. 7]`): 3rd scale note above Tonic (2 = `2`, 3 = `b3`, 4 = `3`, 5 = `4`, 6 = `b5`, 7 = `5`).
  - **`PITCH_NOTE4`** (pid=66, `[3 .. 8]`): 4th scale note above Tonic (3 = `b3` .. 8 = `b6`).
  - **`PITCH_NOTE5`** (pid=67, `[4 .. 9]`): 5th scale note above Tonic (4 = `3` .. 9 = `6`).
  - **`PITCH_NOTE6`** (pid=68, `[5 .. 10]`): 6th scale note above Tonic (5 = `4` .. 10 = `b7`).
  - **`PITCH_NOTE7`** (pid=69, `[6 .. 11]`): 7th scale note above Tonic (6 = `b5` .. 11 = `7`).
  - **`PITCH_NOTE8`** (pid=70, `[7 .. 12]`): 8th scale note above Tonic (7 = `5` .. 12 = octave `8`, active only when `Customnotes = 8`).
- **FUNCTIONAL:** Dial ascending semitone values matching your target exotic scale or chord arpeggio — for example, **Phrygian Dominant** (`Customnotes = 7`: `Note 2 = 1`, `Note 3 = 4`, `Note 4 = 5`, `Note 5 = 7`, `Note 6 = 8`, `Note 7 = 10`) for neoclassical/flamenco metal, or **Minor 7th Arpeggio** (`Customnotes = 4`: `Note 2 = 3`, `Note 3 = 7`, `Note 4 = 10`) so every harmony note locks strictly to chord tones.
- **INTERDEPENDENCIES:** Active only when `PITCH_SCALE = CUSTOM`, and each slot `Note k` is active only when `PITCH_CUSTOMNOTES >= k`. Values must increase monotonically (`Note 2 < Note 3 < ... < Note N`) for predictable diatonic interval indexing.

#### `PITCH_CUSTOMSCALE1` & `PITCH_CUSTOMSCALE2` (Labels: `Customscale 1`, `Customscale 2`, pids=71..72, numeric_enum `[0 .. 31]`; UI: `Scale 1` / `Scale 2`, `1..32`)
- **TECHNICAL:** Zero-indexed global custom scale slot selectors (`0..31` in catalog, displayed as `1..32` on the FM9 UI) used exclusively by **`Custom Shifter`**. `Customscale 1` assigns one of the FM9's 32 Global Custom Scales (programmed in `SETUP > Global Settings > Custom Scales`, mapping exact `±24` semitone offsets for every one of the 12 chromatic pitch classes) to Voice 1, and `Customscale 2` independently assigns a Global Custom Scale to Voice 2.
- **FUNCTIONAL:** Program song-specific custom harmony maps globally once (e.g., Scale 1 = *Hotel California* upper harmony, Scale 2 = lower harmony), then recall them via `Customscale 1` and `Customscale 2`. Assigning *two different* scales to Voices 1 and 2 creates rich, non-parallel three-part arrangements from a single guitar line.
- **INTERDEPENDENCIES:** Active only when `PITCH_TYPE = Custom Shifter`. Transposed dynamically by `PITCH_KEY` (and `PITCH_LEARN`). Distinct from the inline `PITCH_SCALE = CUSTOM` (`Customnotes`/`Note 2..8`) mechanism used by `Diatonic` types.

#### `PITCH_TEMPERAMENT` (Label: `Temperament`, pid=108, enum: 2 options: `EQUAL`, `JUST`)
- **TECHNICAL:** Two-state tuning-system selector (`EQUAL`, `JUST`) controlling how fractional-cent frequency ratios are computed for harmonized intervals relative to `PITCH_KEY`. `EQUAL` uses standard 12-tone equal temperament (`2^(n/12)`); `JUST` applies pure harmonic overtone-series integer ratios (e.g., pure major 3rd `5:4` ≈ `−13.7` cents sweeter than equal temperament, pure minor 3rd `6:5` ≈ `+15.6` cents, pure 5th `3:2` ≈ `+2.0` cents).
- **FUNCTIONAL:** Choose `EQUAL` when harmonizing alongside keyboards, pianos, or fixed-fret rhythm guitars that demand strict equal-tempered unison alignment. Switch to `JUST` for distorted twin/quad guitar leads (especially 3rds and 6ths under high gain): pure harmonic ratios dramatically reduce intermodulation beating and make harmonized solos sound remarkably sweet, locked-in, and vocal.
- **INTERDEPENDENCIES:** Active on intelligent harmony types (`Dual/Quad Diatonic`, `Quad Diatonic Delay`, `Custom Shifter`, `Arpeggiator`). Just ratios are referenced to `PITCH_KEY`, so ensure `Key` matches the harmonic tonic. Stacks with per-voice `PITCH_DETUNE1..4`.
- **ENUM VALUES:**
  - `0: EQUAL` — **T:** Computes shifted intervals using 12-tone equal temperament (`100` cents per semitone). **F:** Best for matching standard fretted instruments, synth pads, and keys across modulations.
  - `1: JUST` — **T:** Tunes harmonic intervals to pure whole-number acoustic ratios derived from the overtone series relative to `Key`. **F:** Sweeter, beating-free 3rds, 5ths, and 6ths — especially magic on multi-voice high-gain guitar harmonies.

#### `PITCH_GLIDE` (Label: `Glide`, pid=58, cont `[1 .. 1000 ms]`, log)
- **TECHNICAL:** Log-tapered portamento slew time (`1 ms` to `1000 ms`) governing how fast a pitch-shifted voice slides when its target pitch interval changes (e.g., when a diatonic harmony switches between a major 3rd and minor 3rd, or when an Arpeggiator / Custom Shifter jumps between steps).
- **FUNCTIONAL:** Keep low (`1–15 ms`) for crisp, instantaneous rock/metal twin-guitar harmony tracking and tight arpeggios; dial `40–150 ms` for vocal/slide-guitar-like legato transitions between harmony notes; push `250–1000 ms` for dramatic liquid synth portamento swoops and ambient pitch bends.
- **INTERDEPENDENCIES:** Most audible in `Dual/Quad Diatonic`, `Quad Diatonic Delay`, `Custom Shifter`, `Arpeggiator`, and `Advanced Whammy` whenever the computed shift interval changes. High `Glide` combined with slow `Tracking` can make harmonies lag noticeably behind fast alternate picking.

---

### C. Per-Voice Shift, Detune, Level, Pan, Delay, Tempo & Feedback (`PITCH_SHIFT1..4`, `PITCH_DETUNE1..4`, `PITCH_LEVEL1..4`, `PITCH_PAN1..4`, `PITCH_DELAY1..4`, `PITCH_DTEMPO1..4`, `PITCH_FEEDBACK1..4`)

#### `PITCH_SHIFT1` .. `PITCH_SHIFT4` (Labels: `Shift 1`..`Shift 4`, pids=15..18, numeric_enum `[-24 .. 24]`)
- **TECHNICAL:** Integer chromatic pitch-shift controls spanning `-24` semitones (two octaves down) to `+24` semitones (two octaves up), with `0` = unshifted unison. Role depends directly on `PITCH_TYPE`:
  - **`PITCH_SHIFT1`** (pid=15): Primary chromatic pitch shift for Voice 1 in `Dual/Quad Chromatic`, `Quad Chromatic Delay`, and `Crystal Echoes`; global whole-guitar transposition in **`Virtual Capo`** (`-1` = Eb, `-2` = D standard, `-5` = B standard, `+2` = Capo 2); and **Start Shift (heel-down `0%`)** in **`Advanced Whammy`**.
  - **`PITCH_SHIFT2`** (pid=16): Fixed chromatic pitch shift for Voice 2 in `Dual/Quad Chromatic`, `Quad Chromatic Delay`, and `Crystal Echoes`; and **Stop Shift (toe-down `100%`)** in **`Advanced Whammy`**.
  - **`PITCH_SHIFT3`** (pid=17): Fixed chromatic pitch shift for Voice 3 in `Quad Chromatic` and `Quad Chromatic Delay`.
  - **`PITCH_SHIFT4`** (pid=18): Fixed chromatic pitch shift for Voice 4 in `Quad Chromatic` and `Quad Chromatic Delay`.
- **FUNCTIONAL:** Use `-1` to `-5` in `Virtual Capo` for drop-tuning, `+12` / `-12` / `+7` for POG-style octave/fifth layers or shimmer delays, and `Shift 1 = 0` / `Shift 2 = +2` in `Advanced Whammy` for pedal-steel bends. Remember `Octave Divider` fixes shifts internally to `-12` and `-24`, while `Diatonic` types use `Harm 1..4` instead of `Shift 1..4`.
- **INTERDEPENDENCIES:** Sums with fine `PITCH_DETUNE1..4` (in cents). In `Advanced Whammy`, `PITCH_UCTRL` interpolates between `Shift 1` and `Shift 2`. Large shifts (`|Shift| >= 3`) benefit strongly from `PITCH_FORMANT = ON` and careful `PITCH_HPFREQ`/`PITCH_LPFREQ` filtering.

#### `PITCH_DETUNE1` .. `PITCH_DETUNE4` (Labels: `Detune 1`..`Detune 4`, pids=11..14, cont `[-50 .. 50]`, linear)
- **TECHNICAL:** Fine micro-pitch offset in cents (`-50` to `+50` cents, i.e., `±0.5` semitone) applied independently to Voices 1–4. Primary pitch-offset control in `Dual Detune` (`1..2`), `Dual Detune Delay` (`1..2`), and `Quad Detune` (`1..4`), and secondary fine-tuning/chorusing offset on top of `Shift`/`Harm` in `Chromatic`, `Diatonic`, `Custom Shifter`, `Crystal Echoes`, `Advanced Whammy` (`1`), and `Virtual Capo` (`1`).
  - **`PITCH_DETUNE1`** (pid=11): Voice 1 fine detune (typically negative in stereo pairs, e.g., `-9` cents; in `Virtual Capo`, also enables alternate concert references such as A=432 Hz at approx `-32` cents).
  - **`PITCH_DETUNE2`** (pid=12): Voice 2 fine detune (typically symmetrical positive opposite Voice 1, e.g., `+9` cents, for classic EVH/Eventide stereo balance).
  - **`PITCH_DETUNE3`** (pid=13): Voice 3 fine detune in 4-voice types (`Quad Detune`, `Quad Chromatic`, `Quad Diatonic`, `Quad Chromatic/Diatonic Delay`), e.g., `-15` cents for wider outer stereo pairs.
  - **`PITCH_DETUNE4`** (pid=14): Voice 4 fine detune in 4-voice types, e.g., `+15` cents symmetrical to Voice 3.
- **FUNCTIONAL:** Subtle `±4` to `±7` cents creates ultra-tight studio double-tracking; `±8` to `±12` cents (iconic EVH `-9 / +9`) produces rich Eventide H910/H3000 MicroPitch width; `±15` to `±25` cents delivers bold 1980s rack chorus; `±30` to `±50` cents approaches dissonant honky-tonk or psychedelic detuned wash. Adding `±3` to `±6` cents to Diatonic harmonies makes twin-guitar leads sound like two human players rather than one synth-locked track.
- **INTERDEPENDENCIES:** Modulated dynamically around its center setting by `PITCH_LFORATE` / `PITCH_LFOTEMPO` and `PITCH_LFODEPTH` in Detune types. Pairs closely with short asymmetric delays (`Delay 1 = 8–12 ms`, `Delay 2 = 16–24 ms`) and opposite `Pan 1..4` settings to maximize stereo spread and mono-summing phase coherence.

#### `PITCH_LEVEL1` .. `PITCH_LEVEL4` (Labels: `Level 1`..`Level 4`, pids=19..22, cont `[0 .. 100 %]`, linear)
- **TECHNICAL:** Individual linear output-amplitude mix levels (`0%` silent to `100%` full voice level) for Voices 1 through 4 prior to the block's wet-path summing bus.
  - **`PITCH_LEVEL1`** (pid=19): Voice 1 loudness (all 2- and 4-voice types; controls the `-1` octave sub-bass voice in `Octave Divider`).
  - **`PITCH_LEVEL2`** (pid=20): Voice 2 loudness (all 2- and 4-voice types; controls the `-2` octave sub-bass voice in `Octave Divider`; set to `0%` in Dual Diatonic/Chromatic/Custom Shifter when you want a clean single-voice harmony).
  - **`PITCH_LEVEL3`** (pid=21): Voice 3 loudness (4-voice types only: `Quad Detune`, `Quad Chromatic`, `Quad Diatonic`, `Quad Chromatic Delay`, `Quad Diatonic Delay`).
  - **`PITCH_LEVEL4`** (pid=22): Voice 4 loudness (4-voice types only).
- **FUNCTIONAL:** Balance multi-voice blends cleanly — for instance, set `Level 1 = 100%` (`-1` oct) and `Level 2 = 30–50%` (`-2` oct) in `Octave Divider` to keep sub-bass taut; set `Level 1 = 100%`, `Level 2 = 0%` in `Dual Diatonic` for pure twin-guitar 3rds; or taper outer voices (`70–80%`) beneath inner voices (`100%`) in Quad harmonies.
- **INTERDEPENDENCIES:** Globally scaled by `PITCH_MLEVEL` (`Master Level`, `0..100%`) in Quad types, then blended against dry by `PITCH_MIX` (or `PITCH_KILLDRY`) and trimmed by `PITCH_LEVEL`.

#### `PITCH_PAN1` .. `PITCH_PAN4` (Labels: `Pan 1`..`Pan 4`, pids=23..26, cont `[-100 .. 100]`, linear)
- **TECHNICAL:** Per-voice stereo pan positions (`-100` hard Left, `0` Center, `+100` hard Right) placing Voices 1–4 across the wet stereo image.
  - **`PITCH_PAN1`** (pid=23): Voice 1 stereo pan (commonly `-100` hard left in Dual Detune / Dual Detune Delay / stereo harmony, or `-50` inner left in Quad spreads; `-1` octave voice pan in `Octave Divider`).
  - **`PITCH_PAN2`** (pid=24): Voice 2 stereo pan (commonly `+100` hard right opposite Voice 1; `-2` octave voice pan in `Octave Divider`).
  - **`PITCH_PAN3`** (pid=25): Voice 3 stereo pan in Quad types (commonly `-100` outer left or `-35` inner left).
  - **`PITCH_PAN4`** (pid=26): Voice 4 stereo pan in Quad types (commonly `+100` outer right or `+35` inner right).
- **FUNCTIONAL:** Hard-panning opposing detune voices (`Pan 1 = -100`, `Pan 2 = +100`) creates huge Wet/Dry/Wet stereo width while keeping dry centered; moderate panning (`-40 / +40`) keeps harmonies cohesive in live PA rigs where audiences sit off-axis; centering (`0`) focuses `Octave Divider` sub-bass punch down the middle.
- **INTERDEPENDENCIES:** Globally scaled (and inverted at negative values!) by `PITCH_MPAN` (`Master Pan`, `-100..100%`) in Quad types, and further weighted by Mix-page `PITCH_PAN` (Balance).

#### `PITCH_DELAY1` .. `PITCH_DELAY4` (Labels: `Delay 1`..`Delay 4`, pids=27..30, cont `[0 .. 2000 ms]`, linear)
- **TECHNICAL:** Independent voice delay buffer lengths (`0 ms` to `2000 ms`) for Voices 1 through 4 across Detune, Chromatic, Diatonic, Custom Shifter, Crystal Echoes (`1..2`), and Pitch Delay types.
  - **`PITCH_DELAY1`** (pid=27): Voice 1 delay time (`0..2000 ms`).
  - **`PITCH_DELAY2`** (pid=28): Voice 2 delay time (`0..2000 ms`).
  - **`PITCH_DELAY3`** (pid=29): Voice 3 delay time (`0..2000 ms`, Quad types only).
  - **`PITCH_DELAY4`** (pid=30): Voice 4 delay time (`0..2000 ms`, Quad types only).
- **FUNCTIONAL:** Use `0 ms` for tight immediate harmonies; `8–25 ms` (offset asymmetrically, e.g., `10 ms` L / `20 ms` R) for classic EVH/Eventide H3000 Haas micro-pitch widening that avoids hollow comb-filtering; `80–150 ms` for harmonized slapback; and `250–1000+ ms` (or tempo-synced via `Dtempo 1..4`) for cascading shimmer echoes (`Dual/Quad Chromatic`) or locked harmonized stereo delays (`Dual Detune Delay`, `Quad Chromatic/Diatonic Delay`).
- **INTERDEPENDENCIES:** **Overridden and locked whenever the corresponding `PITCH_DTEMPO1..4` is set to anything other than `NONE`** — set `Dtempo` to `NONE` for manual millisecond control. Scaled globally by `PITCH_MDELAY` (`Master Delay`, `0..100%`) in Quad types.

#### `PITCH_DTEMPO1` .. `PITCH_DTEMPO4` (Labels: `Dtempo 1`..`Dtempo 4`, pids=49..52, enum: 79 options: `NONE`, `1/64 TRIP` .. `63/64`)
- **TECHNICAL:** Tempo-subdivision delay-time selectors (79 musical note divisions from `NONE` through `1/64 TRIP` up to `63/64` whole-note multiples, clamped at the 2000 ms max buffer) locking Voices 1–4 delay times to the FM9's global/preset BPM.
  - **`PITCH_DTEMPO1`** (pid=49): Tempo sync for Voice 1 (`Delay 1`).
  - **`PITCH_DTEMPO2`** (pid=50): Tempo sync for Voice 2 (`Delay 2`).
  - **`PITCH_DTEMPO3`** (pid=51): Tempo sync for Voice 3 (`Delay 3`, Quad types).
  - **`PITCH_DTEMPO4`** (pid=52): Tempo sync for Voice 4 (`Delay 4`, Quad types).
- **FUNCTIONAL:** Leave at `NONE` for fixed-millisecond Haas/EVH micro-pitch offsets (`10–25 ms`) that shouldn't stretch with song tempo. Set rhythmic subdivisions (e.g., `1/4` on Voice 1 and `1/8 DOT` on Voice 2 in `Dual Detune Delay`, or staggered `1/8`, `1/4`, `1/4 DOT`, `1/2` in `Quad Diatonic Delay`) for locked ambient and polyrhythmic pitch echoes.
- **INTERDEPENDENCIES:** Any setting other than `NONE` overrides manual `PITCH_DELAY1..4` automatically; calculated times are still scaled by `PITCH_MDELAY` (`Master Delay`) in Quad types.

#### `PITCH_FEEDBACK1` .. `PITCH_FEEDBACK4` (Labels: `Feedback 1`..`Feedback 4`, pids=31..34, cont `[0 .. 100 %]`, linear)
- **TECHNICAL:** Regeneration percentage (`0%` single echo to `100%` near-infinite sustain) controlling voice delay feedback loops. Crucially, both **feedback position** and **routing topology** depend on `PITCH_TYPE`:
  - **Pre-Shift Feedback (`Dual/Quad Detune`, `Dual/Quad Chromatic`, `Dual/Quad Diatonic`, `Custom Shifter`, `Crystal Echoes`):** Feeds back *before* the pitch shifter, so non-zero feedback progressively re-shifts each repeat (producing climbing/falling shimmer cascades in Chromatic/Diatonic or drifting chorused trails in Detune).
  - **Post-Shift Feedback (`Quad Chromatic Delay`, `Quad Diatonic Delay`, `Dual Detune Delay`):** Feeds back *after* the pitch shifter, so repeating echoes hold their exact initial pitch/detune cleanly without drifting or spiraling.
  - **Voice-Slot Mapping:**
    - **`PITCH_FEEDBACK1`** (pid=31): Voice 1 feedback (`1->1` self-feedback in `Dual Detune Delay`).
    - **`PITCH_FEEDBACK2`** (pid=32): Voice 2 feedback (`2->2` self-feedback in `Dual Detune Delay`).
    - **`PITCH_FEEDBACK3`** (pid=33): Voice 3 feedback in Quad types; **`1->2` cross-feedback** (Voice 1 feeding Voice 2) in `Dual Detune Delay`!
    - **`PITCH_FEEDBACK4`** (pid=34): Voice 4 feedback in Quad types; **`2->1` cross-feedback** (Voice 2 feeding Voice 1) in `Dual Detune Delay`!
- **FUNCTIONAL:** Keep at `0%` for clean EVH micro-pitch widening and tight harmonies; use `15–45%` for musical harmonized stereo echoes (`Quad Diatonic Delay` / `Dual Detune Delay`); dial `30–60%` on `Feedback 3` & `Feedback 4` in `Dual Detune Delay` for swirling ping-pong cross-fed ambient beds; use `25–55%` in `Dual/Quad Chromatic` (`+12` st) for ascending shimmer waterfalls.
- **INTERDEPENDENCIES:** In Quad types, scaled globally by `PITCH_MFDBK` (`Master Feedback`) and routed per `PITCH_FDBKMODE` (**warning:** lower `Feedback 1..4` drastically before switching `Fdbkmode` to `SUMMED` to avoid runaway self-oscillation!). In `Dual Detune Delay`, combining high self-feedback (`Feedback 1/2`) AND high cross-feedback (`Feedback 3/4`) sums feedback energy and can runaway above ~50% combined. Filtered per-repeat by `PITCH_HPFREQ` / `PITCH_LPFREQ` where in-loop, and tailed out gracefully via `Bypass Mode = MUTE FX IN` or `MUTE IN`.

---

### D. Master Scalers, Feedback Topology & Detune LFO (`PITCH_MDELAY`, `PITCH_MFDBK`, `PITCH_MPAN`, `PITCH_MLEVEL`, `PITCH_FDBKMODE`, `PITCH_LFORATE`, `PITCH_LFOTEMPO`, `PITCH_LFODEPTH`)

#### `PITCH_MDELAY` (Label: `Mdelay`, pid=59, cont `[0 .. 100 %]`, linear; UI: `Master Delay`)
- **TECHNICAL:** Global percentage multiplier (`0%` to `100%`) scaling all active voice delay times (`Delay 1..4` or `Dtempo 1..4`) simultaneously in multi-voice Quad types.
- **FUNCTIONAL:** Leave at `100%` for normal unmodified voice times; pull down (`25–75%`) or attach an expression pedal/modifier to contract an entire 4-voice rhythmic delay pattern proportionally without editing four separate delay knobs.
- **INTERDEPENDENCIES:** Multiplies `PITCH_DELAY1..4` (and tempo-derived `PITCH_DTEMPO1..4`) across `Quad Detune`, `Quad Chromatic`, `Quad Diatonic`, `Quad Chromatic Delay`, and `Quad Diatonic Delay`. Setting `Mdelay = 0%` collapses all voice delays to zero.

#### `PITCH_MFDBK` (Label: `Mfdbk`, pid=60, cont `[0 .. 100 %]`, linear; UI: `Master Feedback`)
- **TECHNICAL:** Global percentage multiplier (`0%` to `100%`) scaling all individual voice feedback controls (`Feedback 1..4`) simultaneously in Quad types.
- **FUNCTIONAL:** Ideal single-knob macro (and expression-pedal/Scene Controller modifier target) for swelling a 4-voice pitch-delay wash up toward ambient infinity (`80–100%`) during breakdowns and taming it back (`20–50%`) for tight rhythm verses without altering the relative balance between voices.
- **INTERDEPENDENCIES:** Multiplies `PITCH_FEEDBACK1..4` in Quad types. Acts as an essential safety throttle when experimenting with `PITCH_FDBKMODE = SUMMED`.

#### `PITCH_MPAN` (Label: `Mpan`, pid=61, cont `[-100 .. 100 %]`, linear; UI: `Master Pan`)
- **TECHNICAL:** Bipolar global stereo-width scaler (`-100%` to `+100%`) multiplying all individual voice pan positions (`Pan 1..4`) simultaneously in Quad types. At `+100%`, voices retain their exact `Pan 1..4` spread; at `0%`, all four voices collapse cleanly to mono center; at negative values (`-1%` to `-100%`), left and right panning progressively **inverts** (`-100%` swaps L and R completely).
- **FUNCTIONAL:** Use as a stereo-width macro (`+100%` full wide studio spread, `+40..60%` focused live-venue spread, `0%` mono check), or attach a slow LFO modifier (`-100%` to `+100%`) to make a 4-voice detune or harmony cloud rotate smoothly across the stereo panorama.
- **INTERDEPENDENCIES:** Multiplies `PITCH_PAN1..4` in Quad types prior to Mix-page `PITCH_PAN` (Balance).

#### `PITCH_MLEVEL` (Label: `Mlevel`, pid=62, cont `[0 .. 100 %]`, linear; UI: `Master Level`)
- **TECHNICAL:** Global percentage multiplier (`0%` to `100%`) scaling the combined output level of all individual voice levels (`Level 1..4`) simultaneously in Quad types prior to the Mix stage.
- **FUNCTIONAL:** Leave at `100%` normally, or attach an expression pedal/modifier to smoothly swell all four harmonized or detuned voices in and out while preserving their carefully dialed internal volume ratios.
- **INTERDEPENDENCIES:** Multiplies `PITCH_LEVEL1..4` in Quad types; sits upstream of `PITCH_MIX` and `PITCH_LEVEL`.

#### `PITCH_FDBKMODE` (Label: `Fdbkmode`, pid=103, enum: 2 options: `INDIVIDUAL`, `SUMMED`; UI: `Feedback Mode`)
- **TECHNICAL:** Two-state feedback-routing matrix selector active in Quad multi-voice types (`Quad Detune`, `Quad Chromatic`, `Quad Diatonic`, `Quad Chromatic Delay`, `Quad Diatonic Delay`), choosing whether each voice regenerates only into itself (`INDIVIDUAL`) or whether all four voices sum together and feed back into *every* voice simultaneously (`SUMMED`).
- **FUNCTIONAL:** Use `INDIVIDUAL` (default) for clean, predictable, independent voice echoes; engage `SUMMED` with **low feedback values (`5–20%`)** for dense, cross-pollinating, reverberant pitch webs and evolving harmonic clouds. **Safety note (per Fractal Blocks Guide):** always turn down `Feedback 1..4` or `Mfdbk` *before* switching to `SUMMED`, as four compounded loops can jump instantaneously into runaway self-oscillation.
- **INTERDEPENDENCIES:** Directly governs the topology of `PITCH_FEEDBACK1..4` and `PITCH_MFDBK` in Quad types.
- **ENUM VALUES:**
  - `0: INDIVIDUAL` — **T:** Routes each voice's feedback strictly back into its own delay/shift path (`1->1`, `2->2`, `3->3`, `4->4`). **F:** Clean, discrete, controllable 4-voice echoes without cross-channel buildup.
  - `1: SUMMED` — **T:** Sums outputs of all four voices into a single bus and feeds that composite back into all four voice inputs simultaneously. **F:** Lush, dense, interweaving reverb-like pitch clouds; keep individual feedback levels low (`5–20%`) to prevent runaway feedback.

#### `PITCH_LFORATE` (Label: `Lforate`, pid=104, cont `[0.1 .. 10 Hz]`, log; UI: `LFO Rate`)
- **TECHNICAL:** Log-tapered frequency (`0.10 Hz` to `10.00 Hz`) of the internal Low-Frequency Oscillator that cyclically modulates detune pitch across voices in `Dual Detune`, `Quad Detune`, and `Dual Detune Delay`. In 4-voice `Quad Detune`, LFO phases are automatically offset in quadrature (`0°`, `90°`, `180°`, `270°`) to maintain lush stereo motion without phase hollowing.
- **FUNCTIONAL:** Slow rates (`0.15–0.60 Hz`) add gentle liquid movement to wide Eventide-style micro-pitch spreads; medium rates (`0.8–2.5 Hz`) produce classic lush 1980s stereo chorus; fast rates (`4.0–10.0 Hz`) yield Rotary/vibrato shimmer and warbling pitch-delay effects.
- **INTERDEPENDENCIES:** **Overridden whenever `PITCH_LFOTEMPO` is set to anything other than `NONE`**. Audible only when `PITCH_LFODEPTH > 0%`.

#### `PITCH_LFOTEMPO` (Label: `LFO Tempo`, pid=105, enum: 79 options: `NONE`, `1/64 TRIP` .. `63/64`)
- **TECHNICAL:** Tempo-sync subdivision selector (79 options from `NONE` through `1/64 TRIP` to `63/64`) locking the Detune LFO cycle rate to preset/global BPM.
- **FUNCTIONAL:** Keep at `NONE` for organic free-running chorus motion (`Lforate`), or choose slow bar-synced divisions (`1/1`, `2/1`, `4/1`, `1/2 DOT`) to breathe modulation cleanly in time with ambient tracks.
- **INTERDEPENDENCIES:** Any option other than `NONE` overrides manual `PITCH_LFORATE`. Requires `PITCH_LFODEPTH > 0%` to produce audible modulation.

#### `PITCH_LFODEPTH` (Label: `Lfodepth`, pid=106, cont `[0 .. 100 %]`, linear; UI: `LFO Depth`)
- **TECHNICAL:** Linear modulation depth (`0%` to `100%`) scaling how far the internal LFO sweeps voice detune around the static `Detune 1..4` settings in `Dual Detune`, `Quad Detune`, and `Dual Detune Delay`.
- **FUNCTIONAL:** Set `0%` for pure, static Eventide H910/H3000 MicroPitch EVH widening with zero periodic pitch wobble (the #1 reason players pick Detune over Chorus!). Raise to `10–30%` for subtle, alive studio chorus shimmer; push `50–100%` for deep warbling vibrato and lush ambient pitch-delay movement.
- **INTERDEPENDENCIES:** Driven by `PITCH_LFORATE` (or `PITCH_LFOTEMPO`) and modulates around `PITCH_DETUNE1..4`. At `0%`, `Lforate` and `LFO Tempo` have zero audible effect.

---

### E. Pitch Detection, Tracking, Sidechain Source, Arpeggiator Trigger & Formant Engine (`PITCH_SOURCE`, `PITCH_INMODE`, `PITCH_TRACKMODE`, `PITCH_TRACKING`, `PITCH_THRESH`, `PITCH_FORMANT`, `PITCH_FORMANTSHIFT`)

#### `PITCH_SOURCE` (Label: `Source`, pid=99, enum: 4 options: `BLOCK IN`, `INPUT 1`, `INPUT 2`, `INPUT 3`; UI: `Pitch Source` / `Detector Source`)
- **TECHNICAL:** Four-state sidechain routing selector feeding the FM9 FW 13.00 statistical pitch detector independently of the audio processed by the pitch shifter itself (replacing legacy Axe-Fx `LOCAL` / `GLOBAL` terminology with explicit physical hardware input taps).
- **FUNCTIONAL:** This is one of the highest-leverage controls in the entire FM9:
  - Whenever you place `Dual/Quad Diatonic`, `Quad Diatonic Delay`, `Custom Shifter`, or `Arpeggiator` **AFTER** Drive or Amp blocks (so harmonies don't create ugly intermodulation distortion inside a single distorted amp), set **`Source = INPUT 1`**! The detector tracks your pristine dry guitar strings with razor-sharp accuracy while the pitch engine cleanly shifts your post-Amp/post-Cab lead tone.
  - Keep `BLOCK IN` when the Pitch block is first in the chain (`Virtual Capo`, `Whammy`) OR when you explicitly want the detector to track upstream loopers, synths, or delay tails arriving at the block input.
  - Pick `INPUT 2` or `INPUT 3` when feeding a vocal microphone, second guitar, piezo pickup, or 4-Cable Method clean DI into those rear jacks.
- **INTERDEPENDENCIES:** Feeds pitch-tracking analysis (`PITCH_TRACKMODE`, `PITCH_TRACKING`, `PITCH_LEARN`, `PITCH_KEY`/`SCALE`) and `PITCH_THRESH` envelope triggering. Does **not** change what audio passes through the shifter — only what the pitch detector *listens* to.
- **ENUM VALUES:**
  - `0: BLOCK IN` — **T:** Taps the audio signal arriving directly at the Pitch block's grid input (legacy `Local` behavior). **F:** Use when Pitch sits first in the chain or must track upstream loopers, delays, or another Pitch block.
  - `1: INPUT 1` — **T:** Sidechain-taps physical hardware Input 1 (raw dry guitar DI, pre-grid) directly into the pitch detector (legacy `Global` behavior). **F:** Essential whenever placing Diatonic/Custom harmonies or Arpeggiator *after* high-gain Drive/Amp blocks for clean, glitch-free tracking.
  - `2: INPUT 2` — **T:** Sidechain-taps physical hardware Input 2 directly into the pitch detector. **F:** Use in dual-instrument rigs, 4CM setups, or vocal/acoustic presets where the tracked source enters Input 2.
  - `3: INPUT 3` — **T:** Sidechain-taps physical hardware Input 3 directly into the pitch detector. **F:** Use for secondary instruments, dedicated vocal mics, or clean piezo/DI sidechain tracking routed into Input 3.

#### `PITCH_INMODE` (Label: `Inmode`, pid=100, enum: 2 options: `MONO`, `STEREO`; UI: `Input Mode`)
- **TECHNICAL:** Two-state audio-input topology switch (`MONO`, `STEREO`) determining whether left and right inputs arriving at the Pitch block are summed to mono before pitch shifting (`MONO`, default) or processed as discrete stereo channels (`STEREO`, available on stereo-capable types such as `Dual Detune`, `Dual Detune Delay`, `Dual Chromatic`, `Quad Chromatic Delay`).
- **FUNCTIONAL:** Keep `MONO` (default) for cleanest tracking, Virtual Capo, Whammy, Diatonic harmonies, and pre-Cab placement where the incoming guitar signal is mono. Switch to `STEREO` when placing `Dual Detune`, `Dual Detune Delay`, `Dual Chromatic`, or `Quad Chromatic Delay` *after* stereo Cabs, stereo Chorus, or stereo Delays so existing left/right imaging is preserved instead of collapsing to mono.
- **INTERDEPENDENCIES:** Independent of `PITCH_SOURCE` (detector sidechain). In `STEREO`, Voice 1 processes Left and Voice 2 processes Right (or paired voices split L/R in Quad delay modes), interacting directly with `PITCH_PAN1..4` and `PITCH_MPAN`.
- **ENUM VALUES:**
  - `0: MONO` — **T:** Sums Left and Right block inputs to mono prior to the pitch-shifting engines, then creates stereo output via per-voice `Pan 1..4`. **F:** Default safest mode for optimal pitch tracking, Virtual Capo, Whammy, and monophonic/harmonized guitar inputs.
  - `1: STEREO` — **T:** Keeps Left and Right block inputs separate through paired pitch-shifting voices to preserve upstream stereo imaging. **F:** Choose post-Cab or post-stereo-FX in `Dual Detune`, `Dual Detune Delay`, `Dual Chromatic`, or `Quad Chromatic Delay` when stereo separation must remain intact.

#### `PITCH_TRACKMODE` (Label: `Trackmode`, pid=35, enum: 2 options: `NOTES`, `CHORDS`; UI: `Pitch Tracking`)
- **TECHNICAL:** Two-state pitch-detector and shifting-algorithm optimization mode (`NOTES`, `CHORDS`) governing how the FW 13.00 statistical pitch detector and granular splice engine prioritize single-note speed versus polyphonic harmonic stability. (Note: older firmware/Blocks Guide versions labeled these `MONO`/`POLY` and included `OFF`; FM9 FW 13.00 exposes `NOTES` and `CHORDS`.)
- **FUNCTIONAL:**
  - Select **`NOTES`** for fast single-note metal riffing, shred leads, Classic/Advanced Whammy solos, and Diatonic harmonies — delivers the lowest possible latency and snappiest pick attack, though complex multi-string strummed chords may exhibit slight warble.
  - Select **`CHORDS`** for `Virtual Capo` rhythm strumming, polyphonic Drop-D/Eb power-chord + open-chord work, and chordal Whammy/Chromatic shifts — trades a few milliseconds of buffer latency for dramatically cleaner multi-note stability.
  - *Community pro tip:* For ultra-tight low-latency heavy palm-muted metal riffing on `Virtual Capo`, many players switch `Trackmode` to `NOTES` with `Tracking` around `1.0–3.0` and switch channels to `CHORDS` for clean strummed sections!
- **INTERDEPENDENCIES:** Works hand-in-hand with `PITCH_TRACKING` (`0..10`), `PITCH_SOURCE`, and `PITCH_FORMANT`. `NOTES` + low `Tracking` achieves minimum latency; `CHORDS` + moderate `Tracking` achieves maximum polyphonic clarity.
- **ENUM VALUES:**
  - `0: NOTES` — **T:** Optimizes the statistical pitch detector and splice timing for monophonic single-note fundamentals with minimum buffer latency (legacy `Mono`). **F:** Choose for fast lead harmonies, Whammy single-note lines, and ultra-tight palm-muted riffing where crisp pick feel trumps complex chord strumming.
  - `1: CHORDS` — **T:** Engages polyphonic tracking and stability-weighted splicing engineered to preserve simultaneous multi-string intervals without intermodulation flutter (legacy `Poly`). **F:** Default choice for `Virtual Capo` rhythm playing, strummed open/barre chords, and polyphonic Chromatic/Whammy chord work.

#### `PITCH_TRACKING` (Label: `Tracking`, pid=36, cont `[0 .. 10]`, linear; UI: `Tracking` / legacy `Tracking Adjust`)
- **TECHNICAL:** Continuous fine-tuning control (`0` to `10`) adjusting the pitch-shifter's internal splice/analysis window length — directly trading processing latency against waveform-splicing smoothness and pitch stability.
- **FUNCTIONAL:**
  - **Low (`0.0–2.5`):** Shortest splice window — **lowest latency** and snappiest right-hand feel (favored for tight metal `Virtual Capo` riffing and fast `Whammy` sweeps), at the risk of subtle flutter/artifacts on sustained low chords or extreme shifts.
  - **Mid sweet spot (`3.0–5.5`):** Balanced latency-to-cleanliness sweet spot for general `Virtual Capo` (`−1` to `−3` st), `Chromatic`, and `Diatonic` guitar use (enhanced further by FW 13.00's new statistical pitch detector).
  - **High (`6.0–10.0`):** Longest splice window — smoothest, most glitch-free tracking on dense jazz chords, bass guitar, or large `±7` to `±12` st shifts, with noticeably higher pick-to-ear latency.
- **INTERDEPENDENCIES:** Directly refines `PITCH_TRACKMODE` (`NOTES` vs `CHORDS`). Note that in FM9 FW 13.00, `PITCH_TRACKING` remains exposed (`0..10`) across pitch types even though some intermediate firmware builds temporarily auto-managed or hid `Tracking Adjust` on Virtual Capo.

#### `PITCH_THRESH` (Label: `Threshold`, pid=113, cont `[-100 .. 0 dB]`, linear)
- **TECHNICAL:** Envelope trigger level threshold (`-100 dB` to `0 dB`, introduced in Axe-Fx III FW 31.03 and included in FM9 FW 13.00) controlling dynamic note-onset triggering for the **`Arpeggiator`** type. At minimum (`-100 dB`, displayed as `OFF` on hardware UI), threshold triggering is disabled; at any value above `-100 dB`, incoming audio crossing the threshold triggers the arpeggiator sequence cleanly from Step 1 (and resets back to Step 1 automatically after completing its steps/repeats).
- **FUNCTIONAL:** Leave at `-100 dB` (`OFF`) for continuous free-running arpeggiator operation (controlled via `Arprun`), or dial between `-55 dB` and `-25 dB` (depending on pickup output) so each new picked chord or note restarts the 16-step pattern strictly on your attack rather than entering mid-cycle.
- **INTERDEPENDENCIES:** Active in **`Arpeggiator`** (`PITCH_TYPE = 10`), working directly alongside `PITCH_ARPRUN`, `PITCH_NUMSTEPS`, `PITCH_NUMREPEATS`, `PITCH_TEMPO` (in `Pitch-Crystals-Arp`), and `PITCH_SOURCE` (using `INPUT 1` ensures crisp, uncompressed dry pick transients hit `Threshold` reliably even when the Pitch block sits after a distorted Amp).

#### `PITCH_FORMANT` (Label: `Formant`, pid=114, enum: 2 options: `OFF`, `ON`; UI: `Formant Correct`)
- **TECHNICAL:** Real-time spectral-envelope preservation switch (`OFF`, `ON`) introduced in Axe-Fx III FW 33.00 / FM9 FW 13.00 alongside the upgraded statistical pitch detector. When `ON`, the DSP separates pitch harmonics from the instrument/vocal spectral formant envelope so shifting fundamental pitch does *not* proportionally scale body/pickup/vocal-tract resonances. Available across `Virtual Capo`, `Dual/Quad Chromatic`, `Dual/Quad Diatonic`, `Custom Shifter`, `Arpeggiator`, and `Advanced Whammy`.
- **FUNCTIONAL:** Traditional pitch shifting shrinks resonances on upward shifts ("chipmunk/gremlin" thinness) and bloats them downward ("ogre/muddy" woolliness). Turning `Formant = ON` makes `Virtual Capo` drops (`−2` to `−7` st), upward capo shifts (`+2` to `+7` st), and wide `Diatonic`/`Chromatic` harmonies sound uncannily organic, like real differently tuned guitars or natural twin guitarists rather than pitch-shifted recordings. Keep `OFF` when you specifically *want* classic synthetic pitch-shifter character or minimum CPU load on subtle `±1` st shifts.
- **INTERDEPENDENCIES:** Pairs directly with `PITCH_FORMANTSHIFT` (`-12 .. +12` semitones) and increases DSP complexity slightly. Most dramatic on larger `Shift` / `Harm` intervals (`>= ±3` semitones); also works on vocals routed into the FM9.
- **ENUM VALUES:**
  - `0: OFF` — **T:** Disables formant preservation; spectral resonances shift linearly alongside fundamental pitch (classic pitch-shifter physics). **F:** Use for lowest CPU overhead, subtle `±1` st shifts, or intentionally synthetic Whammy/chipmunk/monster effects.
  - `1: ON` — **T:** Activates real-time formant correction to anchor the input's natural spectral envelope while transposing fundamental pitch. **F:** Essential for realistic `Virtual Capo` drop-tuning/up-tuning, natural-sounding wide Diatonic/Custom harmonies, and lifelike vocal pitch shifting.

#### `PITCH_FORMANTSHIFT` (Label: `Formantshift`, pid=115, cont `[-12 .. 12]`, linear; UI: `Formant Shift`)
- **TECHNICAL:** Independent spectral-envelope transposition control (`-12` to `+12` semitones, `0` = neutral) introduced in Axe-Fx III FW 33.00 / FM9 FW 13.00. Shifts the instrument or vocal formant resonances upward or downward independently of actual musical note pitch, usable **both with active pitch shifting and at `Shift = 0`** (zero pitch change).
- **FUNCTIONAL:**
  - *Fine-tuning realism with pitch shifting:* When using `Virtual Capo` down `-5` st with `Formant = ON`, dialing `Formantshift` slightly negative (`-1.0` to `-2.5`) adds authentic long-scale baritone warmth without muddy bloat; on high `+5` capo shifts, `+0.5` to `+1.5` restores crisp acoustic shimmer.
  - *Zero-shift instrument morphing (`Shift = 0`, `Mix = 100%`):* Dial `-3` to `-6` to morph a standard electric guitar into a deep, resonant baritone-bodied timbre at concert pitch, or dial `+4` to `+8` for bright mandolin-like resonance and talk-box/vowel textures (even attach an expression pedal for synthetic formant-filter sweeps!).
- **INTERDEPENDENCIES:** Directly coupled to `PITCH_FORMANT` (requires formant processing active on supported pitch types: `Virtual Capo`, `Chromatic`, `Diatonic`, `Custom Shifter`, `Arpeggiator`, `Advanced Whammy`). Works cleanly alongside `PITCH_HPFREQ` and `PITCH_LPFREQ`.

---

### F. Wet-Path Filtering, Mix, Gain, Output & Bypass (`PITCH_HPFREQ`, `PITCH_LPFREQ`, `PITCH_GAIN`, `PITCH_MIX`, `PITCH_KILLDRY`, `PITCH_LEVEL`, `PITCH_PAN`, `PITCH_BYPASSMODE`)

#### `PITCH_HPFREQ` (Label: `Low Cut Freq`, pid=102, cont `[20 .. 2000 Hz]`, log)
- **TECHNICAL:** Log-tapered high-pass filter (`20 Hz` to `2000 Hz`) applied to the **wet (pitch-shifted) signal path** inside the Pitch block (and inside voice feedback loops on pitch-delay types), leaving the dry signal untouched.
- **FUNCTIONAL:**
  - **Virtual Capo heavy down-tuning (`-3` to `-7` st):** Raise to `60–110 Hz` to strip subsonic flub and shifted pick thump before hitting a high-gain Amp block, keeping palm mutes tight and focused.
  - **Octave Divider / sub-octave layers:** Set `40–70 Hz` to remove useless sub-40 Hz mud that chokes PA subwoofers while preserving visceral bass weight.
  - **Dual Detune / Diatonic harmonies / Crystal Echoes:** Dial `120–250 Hz` so shifted stereo voices add shimmering width and midrange harmony without clouding the dry guitar's low-end punch.
- **INTERDEPENDENCIES:** Pairs with `PITCH_LPFREQ` (`High Cut Freq`) to frame the wet band. Never set `Low Cut Freq` above `High Cut Freq`. Only affects the wet signal (at `Mix = 100%` or `Kill Dry = ON`, filters the entire block output).

#### `PITCH_LPFREQ` (Label: `High Cut Freq`, pid=57, cont `[200 .. 20000 Hz]`, log)
- **TECHNICAL:** Log-tapered low-pass filter (`200 Hz` to `20000 Hz`) rolling off high frequencies on the **wet (pitch-shifted) signal path** inside the Pitch block (and progressively darkening feedback repeats on pitch-delay types).
- **FUNCTIONAL:** Crucial for making shifted voices sit naturally like vintage studio hardware:
  - **EVH / Eventide H910 & H3000 MicroPitch (`Dual Detune` / `Dual Detune Delay`):** Pull down to `5000–8500 Hz` to emulate the warm, slightly band-limited vintage AD/DA converters of 1980s studio harmonizers and keep wet stereo voices silky behind the dry guitar.
  - **Virtual Capo / Whammy / High harmonies (`+7`, `+12`, `+24` st):** Trim to `4500–7500 Hz` to tame brittle digital aliasing, harsh pick-scrape fizz, and ice-pick upper harmonics.
  - **Octave Divider:** Roll down to `800–2500 Hz` for warm, woody, analog Boss OC-2 sub-bass tone instead of buzzy square-wave fuzz.
- **INTERDEPENDENCIES:** Pairs with `PITCH_HPFREQ` (`Low Cut Freq`). Affects wet signal only; works synergistically with `PITCH_FORMANT` to eliminate synthetic top-end sheen.

#### `PITCH_GAIN` (Label: `Gain`, pid=43, cont `[0 .. 100 %]`, linear; UI: `Input Gain`)
- **TECHNICAL:** Linear wet-engine input feed level (`0%` muted to `100%` unity) positioned *before* the pitch shifters and delay lines (analogous to `Input Gain` in the FM9 Delay and Reverb blocks), leaving dry pass-through and already-recirculating delay tails unaffected.
- **FUNCTIONAL:** Leave at `100%` for normal operation. Attach an expression pedal or momentary footswitch modifier to `Gain` (`0%` ↔ `100%`) to dynamically "throw" selective solo notes into `Dual Detune Delay`, `Quad Diatonic Delay`, or `Crystal Echoes` while allowing existing echoes to decay seamlessly when pulled back to `0%`.
- **INTERDEPENDENCIES:** Independent of dry pass-through and wet `Feedback` loops — turning `Gain` to `0%` stops feeding *new* audio into the pitch/delay engine without cutting active trails (like manual spillover). On parallel wet-only lanes (`Mix = 100%`, `Kill Dry = ON`), can serve as an input-side wet-send fader alongside output-side `PITCH_LEVEL`.

#### `PITCH_MIX` (Label: `Mix`, pid=38, cont `[0 .. 100 %]`, linear)
- **TECHNICAL:** Wet/dry crossfade control following Fractal Audio's standard Mix Law (`0%` to `100%`): from `0%` to `50%`, dry stays at unity (`0 dB`) while wet rises from silence to unity; at `50%`, dry and wet are equal; above `50%`, wet stays at unity while dry attenuates smoothly to complete silence at `100%` (wet only).
- **FUNCTIONAL:**
  - **`100%` (Full Wet — mandatory for transposition/whammy & parallel lanes):** Required for `Virtual Capo`, `Classic Whammy`, and `Advanced Whammy` (when acting as full-guitar bends, so dry pitch doesn't clash dissonantly!), and mandatory whenever running Pitch on a **parallel grid row** alongside a dry shunt.
  - **`20–40%` (Series stereo widening):** Classic sweet spot for post-Cab `Dual Detune` / `Quad Detune` / `Dual Detune Delay` (`25–35%` for EVH MicroPitch).
  - **`35–50%` (Series harmonies & Octave Divider):** `40–50%` puts twin-guitar Diatonic 3rds on equal footing with the dry lead (`50%` = true 50/50 twin-guitar balance); `30–45%` blends `Octave Divider` sub-bass solidly under the guitar without swallowing pick articulation.
- **INTERDEPENDENCIES:** Interacts critically with `PITCH_KILLDRY`, `PITCH_LEVEL`, and `PITCH_BYPASSMODE`. On parallel wet-only lanes, **always set `Mix = 100%` AND `Kill Dry = ON`** (paired with `Bypass Mode = MUTE IN` or `MUTE OUT`) to prevent duplicate dry audio (+6 dB volume jump and comb filtering) whether engaged or bypassed! Note that `Virtual Capo` and `Whammy` automatically default `Mix` to `100%` when selected.

#### `PITCH_KILLDRY` (Label: `Kill Dry`, pid=112, enum: 2 options: `OFF`, `ON`)
- **TECHNICAL:** Binary dry-path mute switch (`OFF`, `ON`) that unconditionally removes the direct dry signal inside the Pitch block regardless of `PITCH_MIX` position, converting `Mix` into a pure wet-output level control.
- **FUNCTIONAL:** Keep `OFF` for normal serial placement (`Virtual Capo`, `Whammy`, serial Detune/Harmony). Set **`ON`** whenever placing the Pitch block on a **parallel wet-only grid branch** (e.g., parallel post-Cab `Dual Detune Delay`, `Quad Diatonic Delay`, or `Crystal Echoes` running beside a straight dry shunt) so no dry signal can ever bleed through and cause phasing/comb filtering.
- **INTERDEPENDENCIES:** Overrides the dry side of `PITCH_MIX`. Pair `Kill Dry = ON` with `Mix = 100%` (or use `Mix`/`Level` to set wet return loudness) and `Bypass Mode = MUTE IN` (for spillover) or `MUTE OUT` (for instant cutoff) — or `MUTE FX IN` (since `Kill Dry = ON` suppresses dry pass-through).
- **ENUM VALUES:**
  - `0: OFF` — **T:** Normal wet/dry operation governed by Fractal's Mix Law (`PITCH_MIX`). **F:** Standard choice for all series-routed Pitch applications (`Virtual Capo`, `Whammy`, serial harmonies/detune).
  - `1: ON` — **T:** Permanently severs internal dry pass-through so the block outputs strictly wet shifted audio regardless of `Mix`. **F:** Mandatory safeguard for comb-filter-free parallel wet-only grid branches (e.g., parallel Eventide detune, harmonized delays, or Crystal Echoes).

#### `PITCH_LEVEL` (Label: `Level`, pid=39, cont `[-80 .. 20 dB]`, linear)
- **TECHNICAL:** Post-mix master output gain trim calibrated in decibels (`-80.0 dB` to `+20.0 dB`, default `0.0 dB`), scaling the combined output of the Pitch block without altering pitch-detector sensitivity or internal feedback headroom.
- **FUNCTIONAL:** In series, leave near `0.0 dB` (or trim `-1.0` to `-3.0 dB` when 2- or 4-voice harmonies add acoustic energy, or boost `+1.0` to `+2.0 dB` when `Virtual Capo` drop-tuning slightly softens perceived midrange cut). On a `100%`-wet parallel lane (`Kill Dry = ON`), use `Level` as the primary wet-return mix fader (typically `-12 dB` to `-4 dB` for subtle EVH detune or harmonized stereo echoes).
- **INTERDEPENDENCIES:** In `Bypass Mode = MUTE FX IN` and `MUTE FX OUT` (with `Kill Dry = OFF`), `Level` continues to scale the dry pass-through signal when bypassed — keep `Level` near `0 dB` in series spillover rigs so bypassing doesn't cause an unintended volume jump.

#### `PITCH_PAN` (Label: `Pan`, pid=40, cont `[-100 .. 100]`, linear; UI: `Balance`)
- **TECHNICAL:** Block-level stereo output balance control on the Mix page spanning `-100` (hard left, attenuating right) through `0` (centered unity stereo) to `+100` (hard right, attenuating left).
- **FUNCTIONAL:** Leave at `0` for normal stereo operation so wet voices panned via `Pan 1..4` and dry audio stay symmetrically centered. Offset left or right only for specialty dual-row asymmetric panning or correcting stereo balance in dual-amp rigs.
- **INTERDEPENDENCIES:** Sits downstream of `PITCH_PAN1..4` and `PITCH_MPAN`. In `Bypass Mode = MUTE FX IN` / `MUTE FX OUT` (with `Kill Dry = OFF`), continues to balance the dry pass-through signal while bypassed.

#### `PITCH_BYPASSMODE` (Label: `Bypass Mode`, pid=41, enum: 5 options: `THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`)
- **TECHNICAL:** Five-state internal bypass routing switch controlling how dry pass-through, wet-engine input feed, and wet-engine output tails behave when the Pitch block is bypassed.
- **FUNCTIONAL:**
  - **Serial non-delay pitch (`Virtual Capo`, `Whammy`, `Octave Divider`, zero-feedback `Detune`/`Harmony`):** Use `THRU` (default) for instant clean dry pass-through at true unity.
  - **Serial pitch with delay tails (`Dual Detune Delay`, `Quad Diatonic Delay`, `Crystal Echoes`, delayed harmonies):** Use **`MUTE FX IN`** so harmonized/detuned echo tails decay smoothly (spillover) when bypassed while dry continues cleanly.
  - **Parallel wet-only branch (`Mix = 100%`, `Kill Dry = ON`):** Use **`MUTE IN`** (or `MUTE FX IN` with `Kill Dry = ON`) for smooth spillover with zero dry doubling, or **`MUTE OUT`** for an instant hard silence on bypass. **NEVER use `THRU` on a parallel branch** — bypassing immediately feeds a duplicate dry signal into the rejoin node (`+6 dB` boost + comb filtering)!
- **INTERDEPENDENCIES:** Directly coupled to `PITCH_MIX`, `PITCH_KILLDRY`, `PITCH_LEVEL`, and `PITCH_PAN`. Note that `MUTE FX IN` and `MUTE FX OUT` leave `Level` and `Pan` active on the dry path when `Kill Dry = OFF`.
- **ENUM VALUES:**
  - `0: THRU` — **T:** Routes block input straight to output unaltered on bypass, immediately disconnecting the pitch engine, Level, and Pan. **F:** Standard choice for serial `Virtual Capo`, `Whammy`, and zero-feedback harmonies; never use on a parallel wet-only branch.
  - `1: MUTE FX OUT` — **T:** Instantly mutes the wet pitch/delay output on bypass while passing dry audio through at the block's `Level` and `Pan` settings. **F:** Serial hard-cut mode when you want pitch echoes to stop dead on the beat while maintaining block `Level` consistency.
  - `2: MUTE OUT` — **T:** Immediately silences both dry and wet outputs at the block exit when bypassed. **F:** Parallel wet-only hard-cut mode guaranteeing zero dry bleed and instant echo cutoff (in series, bypassing silences the entire rig).
  - `3: MUTE FX IN` — **T:** Cuts incoming audio into the pitch/delay engine on bypass so existing delay tails decay naturally, while dry audio passes through at block `Level`/`Pan` (unless `Kill Dry = ON`). **F:** Standard spillover bypass for serial pitch-delays, harmonized echoes, and Crystal Echoes — and works cleanly on parallel wet-only lanes when paired with `Kill Dry = ON`.
  - `4: MUTE IN` — **T:** Mutes both dry and wet inputs entering the block on bypass while keeping the wet output open so active delay tails ring out naturally. **F:** The bulletproof spillover mode for `100%`-wet parallel branches (`Mix = 100%`, `Kill Dry = ON`), allowing smooth tail decay with zero possibility of dry doubling.

---

## 4. Key Signal-Chain & Parameter Interactions Summary

1. **Grid Placement Rule #1 — Pre-Amp (`Virtual Capo`, `Whammy`, `Octave Divider`):** Place **first in the chain right after Input 1** (before Wah, Drive, Amp, and Cab) with `Mix = 100%` (`Virtual Capo`/`Whammy`) or `35–50%` (`Octave Divider`). The pitch detector receives pristine uncolored strings, and your Drive/Amp/Cab respond organically to the transposed or sub-octave pitch.
2. **Grid Placement Rule #2 — Post-Amp/Post-Cab + `Source = INPUT 1` (`Dual/Quad Diatonic`, `Custom Shifter`, `Quad Diatonic Delay`):** Running two or four harmony notes *into* a high-gain amp causes harsh intermodulation distortion (like playing dissonant intervals into fuzz). Instead, place the Pitch block **after the Amp/Cab** AND set **`Source = INPUT 1`**! The detector still reads clean dry DI strings for rock-solid tracking while the pitch shifter cleanly harmonizes your saturated amp tone — sounding just like two separate guitarists playing through two separate amps.
3. **Grid Placement Rule #3 — Post-Cab Stereo Widening (`Dual Detune`, `Quad Detune`, `Dual Detune Delay`):** Place **after the Cab block** (series at `Mix = 25–35%` or parallel wet-only at `Mix = 100%`, `Kill Dry = ON`, `Bypass Mode = MUTE IN` / `MUTE FX IN`) with `Inmode = STEREO` if preceded by stereo Cabs/FX, asymmetric `8–20 ms` delays, `−9 / +9` cents detune, `Pan = -100 / +100`, and `High Cut = 6000–8000 Hz`.
4. **Latency vs Stability Triangle (`Trackmode` × `Tracking` × FW 13.00 Detector):** `Trackmode = NOTES` + low `Tracking` (`1.0–3.0`) delivers fastest pick attack for tight metal riffs and single-note leads; `Trackmode = CHORDS` + mid `Tracking` (`3.5–5.5`) delivers glitch-free polyphonic strumming. FW 13.00's statistical pitch detector substantially lowers the latency floor across both modes.
5. **Natural Timbre vs Synthetic Color (`Formant` × `Formantshift` × `Low Cut`/`High Cut`):** On large shifts (`>= ±3` semitones), enable `Formant = ON` to preserve guitar body/pickup resonances, fine-tune perceived scale length with `Formantshift` (`-2` to `+2`), and use `Low Cut` (`60–110 Hz`) + `High Cut` (`5000–7500 Hz`) to eliminate down-tuned flub and high-frequency aliasing.
6. **Pre-Shift vs Post-Shift Feedback:** `Dual/Quad Chromatic` and `Dual/Quad Diatonic` feed back *before* the shifters (creating spiraling shimmer cascades), whereas `Quad Chromatic Delay`, `Quad Diatonic Delay`, and `Dual Detune Delay` feed back *after* the shifters (locking repeats cleanly at their initial pitch/detune).
7. **Inline Custom Scale vs Global Custom Shifter:** `PITCH_SCALE = CUSTOM` uses the block-local `Tonic (0)` + `Customnotes (4..8)` + `Note 2..8` table for exotic diatonic/arpeggio scales; `PITCH_TYPE = Custom Shifter` uses `Customscale 1..2` (`0..31` → Global Custom Scales `1..32`) for full 12-note arbitrary chromatic-to-semitone mapping.
8. **Parallel Wet-Only Safety Triple:** On any parallel grid lane beside a dry shunt, ALWAYS set **`Mix = 100%` + `Kill Dry = ON` + `Bypass Mode = MUTE IN` (spillover) or `MUTE OUT` (hard cut)** (or `MUTE FX IN` with `Kill Dry = ON`), and adjust wet blend via `Level` (`-14` to `-4 dB`).

---

## 5. Concrete Settings Recipes (Pro Tips)

### Recipe 1: Virtual Capo — Tight Eb / Drop-D Whole-Guitar Transposition (Pre-Amp)
- **Placement:** Serial, **FIRST block immediately after Input 1** (before Wah, Drive, Amp, Cab).
- **Settings:**
  ```
  Type = Virtual Capo
  Shift 1 = -1 (Eb Standard; use -2 for D Standard, -5 for B Standard)
  Detune 1 = 0
  Trackmode = CHORDS (switch to NOTES on a separate channel for ultra-tight palm-muted metal riffing)
  Tracking = 3.0 (try 1.5–2.0 in NOTES mode for minimum latency)
  Formant = ON (essential for -2 st and deeper; optional for -1 st)
  Formantshift = -0.5 (subtle baritone warmth on deeper drops; 0 for -1 st)
  Source = BLOCK IN
  Low Cut Freq = 75 Hz
  High Cut Freq = 7000 Hz
  Mix = 100 %
  Kill Dry = OFF
  Level = 0.0 dB
  Bypass Mode = THRU
  ```
- **Why it works:** Placing `Virtual Capo` at the very front feeds untouched dry strings directly into FW 13.00's low-latency statistical pitch detector while letting your Amp and Drive respond authentically to the lower fundamental. Enabling `Formant = ON` prevents muddy downward resonance bloat, and `Low Cut Freq = 75 Hz` + `High Cut Freq = 7000 Hz` keeps heavy palm mutes razor-tight and free of digital fizz.

### Recipe 2: EVH / Eventide H910 & H3000 ±9-Cent Micro-Pitch Stereo Widener (Post-Cab)
- **Placement:** Serial (or Parallel Wet-Only) **immediately after the Cab block**, before Delay/Reverb.
- **Settings:**
  ```
  Type = Dual Detune
  Detune 1 = -9
  Detune 2 = 9
  Delay 1 = 10 ms
  Delay 2 = 20 ms
  Dtempo 1 = NONE
  Dtempo 2 = NONE
  Feedback 1 = 0 %
  Feedback 2 = 0 %
  Level 1 = 100 %
  Level 2 = 100 %
  Pan 1 = -100
  Pan 2 = 100
  Lforate = 0.5 Hz
  Lfodepth = 0 %
  Inmode = STEREO
  Low Cut Freq = 150 Hz
  High Cut Freq = 6500 Hz
  Mix = 30 % (or Mix = 100 %, Kill Dry = ON, Level = -7.0 dB, Bypass Mode = MUTE OUT on a parallel lane)
  Bypass Mode = THRU
  ```
- **Why it works:** Recreates Eddie Van Halen's *1984*/*5150*/*F.U.C.K.* Eventide H910/H3000 Wet/Dry/Wet stereo magic: `±9` cents of opposing micro-pitch with `Lfodepth = 0%` delivers massive studio width without chorus wobble, while asymmetric `10 ms` / `20 ms` delays prevent hollow phase cancellation and `High Cut Freq = 6500 Hz` imparts warm 1980s rack converter silkiness.

### Recipe 3: Classic DigiTech Whammy WH-1 +2 Octave Screamer with Auto-Engage
- **Placement:** Serial, **first after Input 1** (pre-Drive / pre-Amp) for authentic stompbox tracking and grit.
- **Settings:**
  ```
  Type = Classic Whammy
  Pitchmode = UP 2 OCT (or UP 1 OCT for musical lead jumps; DOWN 2 OCT for dive-bombs)
  Uctrl = 0 % (attach External 1 / Expression Pedal modifier; Auto-Engage = Fast Pos, Off Val = 5 %, Damping = 15 ms)
  Quantize = SMOOTH
  Trackmode = NOTES
  Tracking = 2.0
  Source = BLOCK IN
  Low Cut Freq = 80 Hz
  High Cut Freq = 6000 Hz
  Mix = 100 %
  Kill Dry = OFF
  Level = 0.0 dB
  Bypass Mode = THRU
  ```
- **Why it works:** `Trackmode = NOTES` with low `Tracking = 2.0` gives hair-trigger Tom Morello / Matt Bellamy response with minimal lag, while `High Cut Freq = 6000 Hz` tames harsh two-octave treble spikes before they hit your overdrive/amp. Auto-Engage on `Uctrl` turns the Pitch block on automatically the instant you press forward and bypasses cleanly at heel-down.

### Recipe 4: Thin Lizzy / Iron Maiden Twin-Guitar Diatonic 3rds Lead (Post-Amp Sidechain)
- **Placement:** Serial **after Amp and Cab** (before Delay/Reverb) so the dry lead and harmonized voice never intermodulate inside amp distortion.
- **Settings:**
  ```
  Type = Dual Diatonic
  Key = E (match song tonic; e.g., E for The Trooper / E Minor)
  Scale = AEOLIAN MIN
  Harm 1 = 3
  Harm 2 = 1
  Level 1 = 100 %
  Level 2 = 0 % (single twin-guitar voice; raise Level 2 = 85 % with Harm 2 = -6 or 5 for 3-part Queen/Maiden leads)
  Detune 1 = 4 (slight humanizing offset)
  Pan 1 = 35 (slight stereo spread against dry center)
  Delay 1 = 12 ms (natural second-guitarist micro-timing feel)
  Feedback 1 = 0 %
  Source = INPUT 1 (CRITICAL: clean dry DI sidechain tracking!)
  Trackmode = NOTES
  Tracking = 2.5
  Temperament = JUST
  Glide = 5 ms
  Formant = ON
  Formantshift = 0
  Low Cut Freq = 120 Hz
  High Cut Freq = 7500 Hz
  Mix = 45 %
  Bypass Mode = THRU
  ```
- **Why it works:** Setting **`Source = INPUT 1`** lets the pitch detector read pristine un-distorted guitar strings while the harmonizer processes the saturated post-Amp lead tone — delivering clean studio twin-guitar separation with zero distortion hash. `Temperament = JUST` tunes major/minor 3rds to beat-free pure acoustic ratios, `Formant = ON` keeps the harmony natural, and `Detune 1 = 4` + `Delay 1 = 12 ms` makes it breathe like a real second guitarist.

### Recipe 5: Vintage Analog Sub-Bass Riff Monster (Octave Divider)
- **Placement:** Serial, **pre-Drive / pre-Amp** (immediately after Input 1; play single notes above the 5th fret on neck pickup).
- **Settings:**
  ```
  Type = Octave Divider
  Level 1 = 100 % (-1 Octave)
  Level 2 = 35 % (-2 Octaves; set 0 % for tighter Boss OC-2 style)
  Pan 1 = 0
  Pan 2 = 0
  Low Cut Freq = 45 Hz
  High Cut Freq = 1800 Hz
  Mix = 45 %
  Kill Dry = OFF
  Level = 1.0 dB
  Bypass Mode = THRU
  ```
- **Why it works:** Feeding `Octave Divider` into a gritty Drive or crunchy Marshall/Fender amp creates massive Royal Blood / Jack White / stoner-rock unison bass-and-guitar riffs. Rolling `High Cut Freq` down to `1800 Hz` rounds off buzzy square-wave edges into warm, woody Boss OC-2 analog girth while `Low Cut Freq = 45 Hz` keeps sub-octave rumble tight and punchy.

### Recipe 6: Pedal-Steel Whole-Step Bender (Advanced Whammy)
- **Placement:** Serial, **first after Input 1** (pre-Amp) on clean/edge-of-breakup country or blues-rock tones.
- **Settings:**
  ```
  Type = Advanced Whammy
  Shift 1 = 0 (heel-down concert pitch)
  Shift 2 = 2 (toe-down +2 semitones / whole step up)
  Detune 1 = 0
  Uctrl = 0 % (attach Expression Pedal modifier; Auto-Engage = Fast Pos, Off Val = 5 %, Damping = 20 ms)
  Quantize = SMOOTH
  Trackmode = CHORDS
  Tracking = 3.5
  Formant = ON
  Formantshift = 0
  Glide = 10 ms
  Mix = 100 %
  Bypass Mode = THRU
  ```
- **Why it works:** `Advanced Whammy` breaks free of Classic Whammy's fixed octave limits, letting you sweep entire chords (`Trackmode = CHORDS`) smoothly up exactly one whole step (`0` to `+2` st) like a B-bender or pedal-steel bar slide, with `Formant = ON` preserving crisp Telecaster twang throughout the bend.

### Recipe 7: Lush Non-Cascading Harmonized Stereo Lead Echoes (Quad Diatonic Delay, Parallel Wet-Only)
- **Placement:** **Parallel row** post-Cab alongside a straight dry shunt.
- **Settings:**
  ```
  Type = Quad Diatonic Delay
  Key = A
  Scale = AEOLIAN MIN
  Harm 1 = 3
  Harm 2 = 5
  Harm 3 = 8
  Harm 4 = -8
  Dtempo 1 = 1/8 DOT
  Dtempo 2 = 1/4
  Dtempo 3 = 1/4 DOT
  Dtempo 4 = 1/2
  Feedback 1 = 35 %
  Feedback 2 = 35 %
  Feedback 3 = 25 %
  Feedback 4 = 20 %
  Fdbkmode = INDIVIDUAL
  Level 1 = 100 %
  Level 2 = 95 %
  Level 3 = 75 %
  Level 4 = 65 %
  Pan 1 = -70
  Pan 2 = 70
  Pan 3 = -100
  Pan 4 = 100
  Source = INPUT 1
  Temperament = JUST
  Formant = ON
  Low Cut Freq = 160 Hz
  High Cut Freq = 5500 Hz
  Mix = 100 %
  Kill Dry = ON
  Level = -8.0 dB
  Bypass Mode = MUTE IN
  ```
- **Why it works:** Because `Quad Diatonic Delay` places feedback *after* the pitch shifters, every rhythmic repeat stays cleanly locked to its in-key 3rd, 5th, and octave harmonies without spiraling out of pitch. Running parallel with `Mix = 100%`, `Kill Dry = ON`, and `Bypass Mode = MUTE IN` guarantees pristine dry tone with zero comb filtering and natural spillover trails on bypass.

---

## 6. Source Discrepancies (FW 13.00 Catalog vs Older Blocks Guides / Firmware)

1. **`PITCH_TRACKMODE` (`NOTES` / `CHORDS`) vs Older Guides (`OFF` / `MONO` / `POLY`):** Older Fractal Blocks Guides and Axe-Fx II/early III manuals describe `Pitch Tracking` as `OFF`, `MONO`, `POLY` (or `OFF`, `NOTES`, `CHORDS`). In FM9 FW 13.00's binary catalog, `PITCH_TRACKMODE` (pid=35) exposes exactly two controllable options: `NOTES` and `CHORDS` (raw indices `1..2`).
2. **`PITCH_SOURCE` (`BLOCK IN`, `INPUT 1`, `INPUT 2`, `INPUT 3`) vs Legacy `LOCAL` / `GLOBAL`:** Older Fractal documentation refers to `Pitch Source = Local / Global`. Modern FM9 FW 13.00 replaces those labels with explicit routing taps (`BLOCK IN` ≈ Local; `INPUT 1` ≈ Global; plus direct `INPUT 2` and `INPUT 3` taps).
3. **Post-2023 Firmware Additions Present in FW 13.00:** The 2023 Fractal Audio Blocks Guide predates `PITCH_THRESH` (pid=113, Arpeggiator envelope trigger threshold added in Axe-Fx III FW 31.03), `PITCH_FORMANT` (pid=114, `Formant Correct`), `PITCH_FORMANTSHIFT` (pid=115, `Formant Shift`, added in Axe-Fx III FW 33.00 / FM9 FW 13.00 alongside the upgraded statistical pitch detector), and `PITCH_KILLDRY` (pid=112).
4. **`PITCH_TRACKING` (`0..10`) Exposure:** Some intermediate firmware release notes mentioned removing/auto-managing legacy `Tracking Adjust` in Virtual Capo; however, in the authoritative FM9 FW 13.00 binary catalog, `PITCH_TRACKING` (pid=36, `[0 .. 10]`) remains an active, controllable parameter.
5. **Catalog vs Hardware UI Labels & Indexing:** Several catalog display labels are abbreviated compared to FM9-Edit / front-panel UI text: `PITCH_PITCHMODE` ("Pitchmode" → UI: `Whammy Mode`), `PITCH_CTRL`/`PITCH_UCTRL` ("Ctrl"/"Uctrl" → UI: `Control`), `PITCH_PAN` ("Pan" → UI: `Balance`), `PITCH_GAIN` ("Gain" → UI: `Input Gain`), `PITCH_HPFREQ`/`PITCH_LPFREQ` ("Low Cut Freq"/"High Cut Freq" → UI: `Low Cut`/`High Cut`), `PITCH_MDELAY`/`MFDBK`/`MPAN`/`MLEVEL` (UI: `Master Delay`/`Feedback`/`Pan`/`Level`), `PITCH_FDBKMODE` (UI: `Feedback Mode`), `PITCH_INMODE` (UI: `Input Mode`), `PITCH_FORMANT`/`FORMANTSHIFT` (UI: `Formant Correct`/`Formant Shift`), and `PITCH_CUSTOMSCALE1..2` (catalog `0..31` → UI Global Custom Scales `1..32`).
6. **`PITCH_HARM1..4` Interval Sequence & `PITCH_TONIC` Anchor:** `PITCH_HARM1..4` contain 49 options (`-25..-2, 1..25`) with no `0` or `-1` because unison is `1` in music-theory interval notation. `PITCH_TONIC` (pid=107) has fixed range `[0 .. 0]` as the read-only `0`-semitone root reference of the inline `SCALE = CUSTOM` builder.

---

## 7. Sources

- **Tier 1 — Fractal Audio Wiki: Pitch Block:** `https://wiki.fractalaudio.com/wiki/index.php?title=Pitch_block`
- **Tier 1 — Fractal Audio Wiki: Virtual Capo:** `https://wiki.fractalaudio.com/wiki/index.php?title=Virtual_Capo`
- **Tier 1 — Fractal Audio Blocks Guide (Official Reference):** `https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf`
- **Tier 1 — Fractal Audio FM9 Owner's Manual:** `https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf`
- **Tier 1 — Fractal Audio FM9 Firmware Downloads & Release Notes (FW 13.00 / Axe-Fx III FW 19.04, 31.03, 33.00 parity):** `https://www.fractalaudio.com/fm9-downloads/`
- **Tier 2 — Fractal Audio Forum (FM9 Discussion — Cliff Chase, Leon Todd, Cooper Carter & Yek threads on Virtual Capo, Dual Detune Delay, Formant Correct/Shift & Custom Scales):** `https://forum.fractalaudio.com/forums/fm9-discussion.132/`
