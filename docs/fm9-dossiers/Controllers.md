# FM9 Block Dossier: Controllers (`CONTROLLERS`) — Firmware 13.00

- **Block Family:** `CONTROLLERS` (`Controllers`, Grid label `Ctrl`, Max instances: `1`, No Channels, No Sub-types)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `126` parameters)
- **Block Type:** Preset-wide internal modulation, timing, envelope-analysis, step-sequencing, scene-automation, and macro-control engine housing **LFO 1 & 2** (dual-phase `A/B` outputs), **ADSR 1 & 2**, **Envelope Follower**, **Pitch Follower** (source routing), **32-Step Sequencer**, **Scene Controllers 1–4** (across Scenes 1–8), **Tempo**, and **Manual Controllers 1–5**

---

## 1. Overview

The Fractal Audio FM9 **Controllers** system block (`CONTROLLERS`, grid label `Ctrl`, `1` always-present system instance per preset, no channels and no sub-types) is the nerve center of real-time parameter automation inside every FM9 preset. Unlike audio effect blocks placed on the 14×6 grid, `Controllers` operates invisibly in parallel with the entire preset — continuously generating normalized control streams (`0–100 %`) from internal oscillators, input-level detectors, pitch analysis, step sequences, scene recall tables, master tempo clocks, and virtual macro knobs.

The FM9 automation architecture operates as a clean two-layer **Controllers → Modifiers** pipeline:

1. **Controllers (Sources):** The engines that produce real-time control data. Internal controllers live here in the `CONTROLLERS` block (`LFO 1A/1B`, `LFO 2A/2B`, `ADSR 1`, `ADSR 2`, `Envelope Follower`, `Pitch Follower`, `Sequencer`, `Scene Controllers 1–4`, `Manual 1–5`, and `Tempo`), supplemented by system-level **Control Switches (`CS 1–6`)** and external hardware sources (**External Controllers 1–16**, expression pedals, FC footswitches, and MIDI CCs/Note/Velocity/Pitchbend).
2. **Modifiers (Assignments & Shaping):** Any parameter across the FM9 grid displaying a hollow yellow modifier circle (Amp Input Drive, Wah Control, Filter Frequency, Delay Mix, Reverb Decay, Pan, Volume, and even *other Controllers' own parameters* such as `LFO Rate`, `LFO Depth`, `LFO Run`, `Seq Run`, or `Seq Step`) can bind to any Controller via a **Modifier** (up to 32 modifiers per preset on FM9). The Modifier menu independently maps the Controller's `0–100 %` stream onto the target parameter with custom `Min`/`Max` bounds, `Start`/`Mid`/`End` curve shaping (`Slope`, `Scale`, `Offset`), independent `Attack`/`Release` **Damping** smoothing, `Auto-Engage` (position or speed triggered), `Channel` scope (`All` or specific channel `A–D`), and `PC Reset`. Because scaling lives on each Modifier rather than the Controller, a single Controller (for example, `Scene Controller 1` or `Envelope Follower`) can drive multiple parameters simultaneously with completely different ranges, curves, or even inverted polarity!

### The Eight Internal Engines Inside FW 13.00 `CONTROLLERS` (`126` Parameters)

1. **LFO 1 & LFO 2 (`20` parameters):** Two independent low-frequency oscillators spanning `0.05–30 Hz` or `79` Tempo subdivisions, each featuring **10 waveforms** (including FW 13.00's vintage analog op-amp multivibrator **`ASTABLE`**), asymmetric `Duty` cycle, **`Beta` (Shape)** contour sculpting, `2–32` step **`Quantize`** terracing, **`High Cut`** (`0.5–50 Hz`) output smoothing to eliminate clicks on sharp edges, `RUN`/`STOP` transport gating, and **dual outputs (`LFO 1A` / `LFO 1B` and `LFO 2A` / `LFO 2B`)** offset by `0–180°` via `Phase` for effortless wide-stereo counter-modulation.
2. **ADSR 1 & ADSR 2 (`20` parameters):** Two independent input-triggered envelope generators (`INPUT 1` or `INPUT 2` sidechain) with `Attack`, `Decay`, timed `Sustain` (`ms`), `Level` (`%`), and `Release`, three trigger modes (`ONCE`, `LOOP`, `SUST`), `Retrig` (`OFF`/`ON`), `Threshold` (`-80` to `+20 dB`), and selectable **`EXPONENTIAL`** vs **`LINEAR`** envelope trajectories — ideal for hands-free Slow Gear swells, triggered synth-filter sweeps, and rhythmic pick-synced modulation bursts.
3. **Envelope Follower (`8` parameters):** A continuous amplitude-to-control tracker (`INPUT 1` or `INPUT 2`) with dedicated sidechain **`Low Cut`** (`20–2000 Hz`) and **`High Cut`** (`200–20000 Hz`) conditioning filters, `Threshold` (`Envsens`, `-80` to `+20 dB`), `Gain` (`1–4`), `Attack`/`Release` (`1–10000 ms`), and a real-time normalized output monitor readout (`Env Gainmonitor`, `0–1`) — the engine behind Mu-Tron touch-wahs, dynamic delay ducking, and pick-velocity gain scaling.
4. **Pitch Follower (`1` parameter in `CONTROLLERS`):** Real-time monophonic note-height detector configured here via `Pitch Source` (`INPUT 1`, `INPUT 2`, or `INPUT 3`). Playing low strings outputs low control values and moving up the fretboard outputs high control values; exact fretboard range and response curves are dialed per-destination on the attached Modifier, enabling automatic high-fret treble taming, low-string tightness, or pitch-tracked synth filters.
5. **32-Step Sequencer (`38` parameters):** A programmable `2–32` stage step sequencer running free (`1–30 Hz`) or locked to `79` Tempo subdivisions, with `STOP`/`PAUSE`/`RUN` transport, integrated **`Seq Damping`** (`1–1000 ms`) step-transition glide, manual/footswitch **`Seq Step`** single-stage advance, and 32 individual stage values (`0–100 %`) for trance-gate slicers, rhythmic wah patterns, and arpeggiated filter sequences.
6. **Scene Controllers 1–4 (`32` parameters):** Four independent virtual controllers, each storing a dedicated `0–100 %` value for every one of the preset's **8 Scenes** (`4 × 8 = 32` controls). Widely regarded by Fractal power users (Cooper Carter, Leon Todd, Yek) as the #1 technique on FM9 for smoothly morphing amp gain, master level, reverb decay, or delay mix across Scenes using a single block channel — eliminating channel-switching gaps and multiplying effective preset versatility well beyond four channels.
7. **Tempo (`2` parameters):** The preset/global master BPM clock (`24–250` BPM) and `Tempotouse` (`PRESET` vs `GLOBAL`) selector that synchronizes LFO 1/2, Sequencer, Delay/Multitap/Plex/Tremolo/Phaser/Flanger/Chorus/Pitch blocks, Looper Quantize, and the built-in Metronome.
8. **Manual Controllers 1–5 (`5` parameters):** Five static `0–100 %` internal virtual knobs addressable from the FM9 front panel, FM9-Edit, or **Perform Pages** — functioning as multi-parameter **macro controls** (e.g., turning one Perform knob simultaneously scales Reverb Mix, Delay Mix, and Plex Mix across three blocks) or handy static calibration offsets when building modifier curves without an expression pedal plugged in.

### Sibling Controllers-Menu & System Features (Outside the 126-Parameter `CONTROLLERS` Block)

On the FM9 hardware UI and FM9-Edit, the broader Controllers/Footswitch ecosystem includes four companion subsystems whose parameters reside in separate system/per-preset tables rather than the 126-parameter `CONTROLLERS` DSP block:
- **Control Switches (`CS 1–6`) & `CS Per Scene`:** Six virtual latching/momentary footswitches assignable as Modifier sources (and capable of sending custom MIDI payloads via `CS MIDI`). Under `FC Per-Preset > CS Per Scene`, each switch can be set per Scene (`1–8`) to `ON`, `OFF`, or `LAST` (retaining its prior toggle state across Scene changes).
- **Metronome:** Audible/visual click reference locked to `CONTROLLERS_TEMPO` (with output routing to Out 1/2/3 and level controls in the Tempo/Metronome menu).
- **Scene MIDI Block (`MIDI`):** Separate grid block transmitting up to 8 MIDI PC/CC commands automatically per Scene.
- **External Controllers (`External 1–16`):** Global MIDI CC / Pedal 1–3 / FC pedal input bindings configured under `Setup > MIDI/Remote > External`.

---

## 2. Sub-types

Not applicable — the FM9 `CONTROLLERS` block has **no sub-types** (`0` models) and **no channels** (`A–D`). All controller configurations are stored preset-wide (with Scene-specific variations achieved through **Scene Controllers 1–4** and companion **CS Per Scene** assignments).

---

## 3. Parameters

All **126** authoritative FW 13.00 parameters from §8, organized by controller engine and tagged with exact `SYMBOL` names.

---

### 3.1 LFO 1 (`10` parameters: pids `0–5`, `70`, `104`, `119`, `121`)

LFO 1 generates two synchronized modulation streams — **`LFO 1A`** (primary `0°` output) and **`LFO 1B`** (secondary output phase-shifted by `Lfo1phase`) — both sharing the same waveform, rate/tempo, depth, symmetry, shaping, quantization, smoothing, and run state.

#### `CONTROLLERS_LFO1TYPE` — Label: `"Lfo1type"` (pid=0, enum, 10 options)
- **TECHNICAL:** Selects the mathematical transfer waveform generated by LFO 1's phase accumulator (`SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`) prior to `Duty`/`Beta` shaping, `Quantize` stepping, `High Cut` smoothing, and `Depth` scaling.
- **FUNCTIONAL:** Governs the fundamental motion character of every Modifier driven by `LFO 1A` or `LFO 1B` — from liquid optical-style sine swells to rhythmic hard-chopped square tremolos, ascending/descending synth filter ramps, sample-and-hold random steps, and organic analog pedal multivibrator curves (`ASTABLE`).
- **INTERDEPENDENCIES:** Directly determines how `Lfo1duty` (`CONTROLLERS_LFO1DUTY`) and `Lfo1beta` (`CONTROLLERS_LFO1BETA`) reshape the wave geometry, and whether `Lfo1phase` (`CONTROLLERS_LFO1PHASE`) produces meaningful offset (`RANDOM` is unaffected by `Phase`). Sharp-edged waveforms (`SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`) benefit strongly from lowering `Lfo1hicut` (`CONTROLLERS_LFO1HICUT`) to suppress zipper noise or clicks.
- **ENUM VALUES:**
  - `SINE` (ordinal 0):
    - *Technical:* Pure sinusoidal oscillation with continuous first and second derivatives (smooth acceleration through the center and gradual deceleration at both extremes).
    - *Functional:* Most natural, musical choice for subtle auto-panning, smooth filter/wah sweeps, optical tremolo, and gentle chorus/vibrato pitch motion with zero mechanical corners.
  - `TRIANGLE` (ordinal 1):
    - *Technical:* Piecewise-linear bidirectional ramp climbing and falling at constant slew rates, reversing sharply at `0 %` and `100 %` peaks.
    - *Functional:* Classic steady-rate sweep prized for vintage flangers, phasers, and sweeping bandpass filters because perceived pitch or frequency changes move evenly across the full range without dwelling at the turnaround points.
  - `SQUARE` (ordinal 2):
    - *Technical:* Two-state binary pulse alternating instantaneously between minimum (`0 %`) and maximum (`100 %`), with pulse width controlled by `Lfo1duty`.
    - *Functional:* Delivers hard rhythmic stutter/slicer tremolos, synth-trill pitch toggles (e.g., jumping between unison and +1 octave), and abrupt alternating stereo panning; dial `Lfo1hicut` down slightly (`10–25 Hz`) if hard edges click on volume targets.
  - `SAW UP` (ordinal 3):
    - *Technical:* Unidirectional linear rising ramp climbing smoothly from `0 %` to `100 %` over one period, then resetting instantaneously back to `0 %`.
    - *Functional:* Ideal for dramatic upward filter risers, accelerating reverse-style swells, and rhythmic ascending tension patterns locked to `Lfo1tempo` (e.g., `1/4` or `1/2` bar builds).
  - `SAW DOWN` (ordinal 4):
    - *Technical:* Instantaneous rise to `100 %` followed by a linear downward ramp back to `0 %` over one period.
    - *Functional:* Mimics percussive synth-pluck decay envelopes and classic "helicopter" / reverse-gated tremolo patterns when synced to 8th or 16th notes.
  - `RANDOM` (ordinal 5):
    - *Technical:* Sample-and-hold pseudo-random step generator latching a fresh uncorrelated amplitude (`0–100 %`) once per oscillator cycle; `Phase` (`Lfo1phase`) has no effect on `RANDOM`.
    - *Functional:* Creates classic Zappa/synth "sample-and-hold" stepped filter/wah burbles (*Robot Monster* / *Black Napkins* / Oberheim VCF textures), unpredictable stereo pan jumps, or subtle analog drift when heavily smoothed with `Lfo1hicut` (`1–4 Hz`) and low `Lfo1depth`.
  - `LOG` (ordinal 6):
    - *Technical:* Asymmetric logarithmically curved waveform that rises rapidly out of the trough and rounds gently toward the peak, spending more of each cycle near high values.
    - *Functional:* Excellent when driving linear-scaled frequency or gain targets where you want a bright, open feel that lingers in the upper sweep before dipping quickly — feels brighter and punchier than `SINE` on wah/filter sweeps.
  - `EXP` (ordinal 7):
    - *Technical:* Exponentially curved waveform that dwells gently near the low trough before accelerating steeply into sharp upward peaks.
    - *Functional:* Produces taut, percussive peaks with spacious resting valleys — superb for rhythmic filter spikes, aggressive bias-style pulsing, and sweeping logarithmic targets (like Hz-based filter cutoffs) with perceptually even motion.
  - `TRAPEZOID` (ordinal 8):
    - *Technical:* Flat-topped and flat-bottomed waveform with angled linear rise/fall transitions whose plateau widths and slopes respond to `Lfo1duty` and `Lfo1beta`.
    - *Functional:* Bridges the gap between `TRIANGLE` and `SQUARE` — delivers punchy rhythmic slicer/tremolo holds with soft, click-free sloped edges that sit more naturally in a live mix than a harsh raw square wave.
  - `ASTABLE` (ordinal 9):
    - *Technical:* Circuit-modeled analog op-amp astable multivibrator waveform (introduced in Fractal's third-gen LFO engine) recreating the non-linear RC capacitor charge/discharge curve of vintage hardware pedals; contour is governed directly by `Lfo1beta` (`CONTROLLERS_LFO1BETA`).
    - *Functional:* Captures the authentic, slightly lopsided "chewy" pulse of classic analog phasers, Uni-Vibes, and vintage op-amp tremolos — morphing smoothly via `Lfo1beta` from warm rounded triangles at low values to lazy, saggy analog square waves at high values.

#### `CONTROLLERS_LFO1FREQ` — Label: `"Lfo1freq"` (pid=1, cont `[0.05 .. 30 Hz]`, log taper)
- **TECHNICAL:** Free-running oscillator cycle rate for LFO 1 spanning `0.05 Hz` (one complete cycle every 20 seconds) to `30 Hz` (fast audio-adjacent flutter/ring-mod territory) on a logarithmic taper for fine low-frequency resolution.
- **FUNCTIONAL:** Dial `0.08–0.35 Hz` for glacial ambient pad/filter evolution, `0.5–2.5 Hz` for classic chorus/phaser/auto-pan motion, `3.5–8.0 Hz` for expressive tremolo and rotary-style wobble, and `10–30 Hz` for sci-fi flutter, Leslie-overload vibrato, or stepped sample-and-hold synth textures. Can itself be modulated via a Modifier (e.g., Expression Pedal or Envelope Follower speeding up LFO 1 as you dig in!).
- **INTERDEPENDENCIES:** **Completely overridden** whenever `Lfo1tempo` (`CONTROLLERS_LFO1TEMPO`) is set to anything other than `NONE` (the FM9 locks rate to `CONTROLLERS_TEMPO` and displays the tempo-computed Hz). Active only when `Lfo1run = RUN`. Interacts with `Lfo1hicut` (if `Lfo1hicut` is set below `Lfo1freq`, the smoothing filter heavily attenuates the LFO's effective amplitude!).

#### `CONTROLLERS_LFO1DEPTH` — Label: `"Lfo1depth"` (pid=2, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Master output amplitude attenuator (`0–100 %`, linear taper) scaling the peak-to-peak excursion of both `LFO 1A` and `LFO 1B` around their `50 %` center point (at `0 %`, output freezes stationary at `50 %` mid-scale; at `100 %`, full `0–100 %` rail-to-rail swing).
- **FUNCTIONAL:** Keep at `100 %` as a clean baseline and control per-parameter sweep ranges individually on each Modifier's `Min`/`Max` — OR attach an Expression Pedal, Envelope Follower, or ADSR modifier directly to `Lfo1depth` to fade LFO modulation in and out dynamically across *all* destinations simultaneously (e.g., subtle vibrato or tremolo blooming only on sustained notes!).
- **INTERDEPENDENCIES:** Scales both `LFO 1A` and `LFO 1B` identically before every attached Modifier's `Start`/`Mid`/`End`/`Scale`/`Offset` math. Setting `Lfo1depth = 0 %` effectively mutes LFO 1 motion without stopping its phase clock (`Lfo1run`).

#### `CONTROLLERS_LFO1DUTY` — Label: `"Lfo1duty"` (pid=3, cont `[1 .. 99 %]`, linear taper)
- **TECHNICAL:** Waveform symmetry / pulse-width duty cycle spanning `1 %` to `99 %` (`50 %` = exact symmetry), shifting the time ratio between the rising/high half-cycle and the falling/low half-cycle.
- **FUNCTIONAL:** At `50 %`, cycles are balanced and even. Pushing away from `50 %` creates expressive asymmetric grooves: on `SQUARE` and `TRAPEZOID`, `15–30 %` yields narrow staccato rhythmic blips while `70–85 %` yields long sustained plateaus with quick drop-out notches; on `TRIANGLE`, `SINE`, and `LOG`/`EXP`, extreme duty skews create lopsided vintage Uni-Vibe-style "heartbeat" throb or pseudo-sawtooth sweeps.
- **INTERDEPENDENCIES:** Strongly dependent on `Lfo1type` (`CONTROLLERS_LFO1TYPE`): shapes pulse width on `SQUARE`/`TRAPEZOID` and rise/fall skew on periodic waves, while `ASTABLE` relies primarily on `Lfo1beta` and `RANDOM` is unaffected. Extreme settings (`< 5 %` or `> 95 %`) create steep edges that may require lowering `Lfo1hicut` slightly to avoid audible clicks.

#### `CONTROLLERS_LFO1PHASE` — Label: `"Lfo1phase"` (pid=4, cont `[0 .. 180 deg]`, linear taper)
- **TECHNICAL:** Linear phase offset spanning `0°` to `180°` (internally `0` to `π` radians) delaying the secondary **`LFO 1B`** output relative to the primary **`LFO 1A`** output. At `0°`, `1A` and `1B` are identical; at `90°`, outputs are in quadrature (quarter-cycle stereo swirl); at `180°`, outputs are exact phase-inverses (when `1A` peaks at `100 %`, `1B` bottoms at `0 %`).
- **FUNCTIONAL:** The secret weapon for lush, animated stereo imaging! Set to **`180°`** to drive opposing left/right Filters, dual Volume/Pan blocks, or dual Delay times in pure counter-phase ping-pong; dial to **`90°`** for hypnotic circular quadrature panning/phasing that continuously rotates across the stereo field without feeling mechanically left-right; leave at `0°` only when `LFO 1B` is unused.
- **INTERDEPENDENCIES:** Affects **`LFO 1B` exclusively** (`LFO 1A` always remains the `0°` reference). Has **no effect** when `Lfo1type = RANDOM`. Must assign at least one Modifier to `LFO 1A` and another to `LFO 1B` to hear the phase relationship.

#### `CONTROLLERS_LFO1TEMPO` — Label: `"Lfo1tempo"` (pid=5, enum, 79 options, parameter-level doc only)
- **TECHNICAL:** 79-entry rhythmic subdivision selector spanning `NONE` (free-running Hz) through triplet, straight, and dotted subdivisions (`1/64 TRIP` through `63/64`, whole notes, multi-bar ratios, and compound fractions such as `62/64 (31/32)`), locking LFO 1's cycle period mathematically to `CONTROLLERS_TEMPO` (`BPM`).
- **FUNCTIONAL:** Keep at `NONE` for organic free-floating modulation (chorus, vibrato, analog phaser drift). Select **`1/4`**, **`1/8`**, **`1/8 DOT`**, or **`1/16`** for tight beat-locked rhythmic tremolos, auto-pans, and trance filter pulses; select slow multi-beat subdivisions (`1/2`, `1/1`, or long compound bars) for synced chorus/verse atmospheric filter sweeps that stay dead-locked to a live drummer or DAW MIDI clock.
- **INTERDEPENDENCIES:** Whenever set to any value other than `NONE`, **overrides `Lfo1freq`** (`CONTROLLERS_LFO1FREQ`) and tracks `CONTROLLERS_TEMPO` (whether governed by `PRESET` or `GLOBAL` via `Tempotouse`, Tap Tempo, or incoming MIDI Clock).

#### `CONTROLLERS_LFO1RUN` — Label: `"Lfo1run"` (pid=70, enum, 2 options)
- **TECHNICAL:** Two-state oscillator transport switch (`RUN`, `STOP`) controlling whether LFO 1's phase accumulator advances or halts/resets. Crucially, `Lfo1run` is itself a **modifier-assignable parameter** on the FM9.
- **FUNCTIONAL:** Normally left at `RUN` for continuous modulation. Attaching a **Control Switch**, **Footswitch**, **ADSR**, or **Envelope Follower** modifier to `Lfo1run` lets you restart LFO 1 cleanly on Beat 1 on cue (eliminating drift during tempo-synced rhythmic slicer intros) or trigger a single LFO burst only when playing above a threshold!
- **INTERDEPENDENCIES:** When `STOP` is selected, both `LFO 1A` and `LFO 1B` stop oscillating regardless of `Lfo1freq`, `Lfo1tempo`, or `Lfo1depth`. Toggling `STOP → RUN` re-synchronizes phase start, making it essential for downbeat-aligned `SAW UP`, `SAW DOWN`, and `SQUARE` rhythmic grooves.
- **ENUM VALUES:**
  - `RUN` (ordinal 0):
    - *Technical:* Engages LFO 1's phase clock so `LFO 1A` and `LFO 1B` oscillate continuously at `Lfo1freq` or `Lfo1tempo`.
    - *Functional:* Standard active operating state for all continuous and tempo-synced LFO modulation.
  - `STOP` (ordinal 1):
    - *Technical:* Halts LFO 1's phase accumulator and holds/resets the oscillator output until returned to `RUN`.
    - *Functional:* Use via a Control Switch or Scene Controller to freeze LFO motion cleanly on demand or re-sync a beat-locked LFO sweep precisely onto Beat 1 upon toggling back to `RUN`.

#### `CONTROLLERS_LFO1QUANTIZE` — Label: `"Lfo1quantize"` (pid=104, enum, 32 options, parameter-level doc only)
- **TECHNICAL:** 32-option amplitude quantizer (`OFF`, `2`, `3`, `4` ... `32`) that rounds LFO 1's continuous output into `N` evenly spaced discrete vertical amplitude levels (staircase/bit-crushed control steps).
- **FUNCTIONAL:** Leave at `OFF` for smooth analog modulation. Dial to **`3–8`** on a `TRIANGLE`, `SAW UP`, or `SINE` wave to transform a smooth sweep into an instant arpeggio-like staircase filter or stepped pitch modulator without programming the 32-step Sequencer! Higher settings (`12–32`) yield subtle retro 8-bit stepped textures; `2` converts any waveform into a binary two-level gate.
- **INTERDEPENDENCIES:** Operates **upstream of `Lfo1hicut`** (`CONTROLLERS_LFO1HICUT`), so pairing low `Quantize` counts (`4–8`) with moderate `Lfo1hicut` (`8–20 Hz`) produces creamy, de-clicked stepped filter grooves with zero pop artifacts.

#### `CONTROLLERS_LFO1BETA` — Label: `"Lfo1beta"` (pid=119, cont `[0.1 .. 99.9 %]`, linear taper)
- **TECHNICAL:** Linear waveform contour/curvature parameter spanning `0.1 %` to `99.9 %` (historically introduced as *Astable Beta* for the `ASTABLE` multivibrator waveform and expanded/renamed *Shape* in newer Fractal firmware UIs across continuous LFO shapes excluding `SQUARE` and `RANDOM`). Controls the RC feedback ratio / wave-shaping curvature of the active LFO contour.
- **FUNCTIONAL:** On **`ASTABLE`**, `Lfo1beta` is the primary tone-shaping knob: low values (`10–30 %`) produce soft, vintage triangle-like sweeps, mid values (`45–65 %`) deliver classic op-amp phaser/tremolo throb, and high values (`75–95 %`) bend the wave into a warm, rounded "lazy square" chop. On `SINE`, `TRIANGLE`, `TRAPEZOID`, `LOG`, and `EXP`, adjusting away from `50 %` smoothly morphs slope curvature and dwell ratio without introducing hard digital edges.
- **INTERDEPENDENCIES:** Directly coupled to `Lfo1type` (`CONTROLLERS_LFO1TYPE`) — mandatory contour control for `ASTABLE` and generalized shape control for periodic waves; inactive on `SQUARE` and `RANDOM`. Complements `Lfo1duty` (time symmetry) by reshaping vertical/slope geometry.

#### `CONTROLLERS_LFO1HICUT` — Label: `"Lfo1hicut"` (pid=121, cont `[0.5 .. 50 Hz]`, log taper)
- **TECHNICAL:** Low-pass smoothing filter spanning `0.5 Hz` to `50 Hz` (logarithmic taper) applied directly to LFO 1's output control signal downstream of waveform generation and quantization. Attenuates high-frequency harmonic corners (edges/steps) in the control waveform itself.
- **FUNCTIONAL:** Keep wide open (`35–50 Hz`) for crisp, snappy square-wave choppers and razor-sharp rhythmic sawtooth slices. Roll down to **`8–20 Hz`** on `SQUARE`, `SAW UP`/`DOWN`, `RANDOM`, or quantized waves to round off harsh instantaneous transitions, eliminating audible clicks, thumps, and zipper noise on Volume, Amp Gain, or resonant Filter targets. Drop to **`0.5–3.0 Hz`** on `RANDOM` to synthesize ultra-organic, slow-drifting "analog tape/weather" modulation that never repeats predictably!
- **INTERDEPENDENCIES:** Acts as a frequency-domain smoother relative to `Lfo1freq` / `Lfo1tempo`: if `Lfo1hicut` is set lower than the LFO's fundamental cycle rate (e.g., `1.0 Hz` cut on a `6.0 Hz` LFO), the filter will heavily reduce effective sweep depth and morph any waveform toward a low-amplitude sine wave. Complements per-Modifier `Damping` by smoothing *all* destinations attached to `LFO 1A`/`1B` globally.

---

### 3.2 LFO 2 (`10` parameters: pids `6–11`, `71`, `105`, `120`, `122`)

LFO 2 is an architecturally identical second dual-phase oscillator generating **`LFO 2A`** and **`LFO 2B`**. Having a second independent LFO unlocks two flagship Fractal sound-design techniques: (1) **polyrhythmic/asynchronous dual modulation** (e.g., LFO 1 sweeping stereo pan at `1/4` while LFO 2 sweeps filter cutoff at `0.17 Hz` free-running so the combined pattern evolves continuously without sounding repetitive), and (2) **LFO cross-modulation** (assigning `LFO 2A` to modulate `Lfo1freq` or `Lfo1depth` for swirling, complex modular-synth motion!).

#### `CONTROLLERS_LFO2TYPE` — Label: `"Lfo2type"` (pid=6, enum, 10 options)
- **TECHNICAL:** Selects the waveform generated by LFO 2 (`SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`) identically to `LFO1TYPE`, feeding `LFO 2A` and phase-shifted `LFO 2B`.
- **FUNCTIONAL:** Pick a contrasting waveform against LFO 1 for multi-dimensional motion — for example, run `SINE` or `ASTABLE` on LFO 1 for primary stereo pan/filter movement while running heavily smoothed `RANDOM` or slow `TRIANGLE` on LFO 2 to modulate LFO 1's rate, reverb modulation, or delay feedback subtly over time.
- **INTERDEPENDENCIES:** Governs `Lfo2duty`, `Lfo2beta`, and `Lfo2phase` behavior (`RANDOM` ignores `Lfo2phase`). Steep waveforms benefit from `Lfo2hicut` smoothing.
- **ENUM VALUES:**
  - `SINE` (ordinal 0):
    - *Technical:* Smooth sinusoidal oscillation with zero sharp corners feeding `LFO 2A`/`2B`.
    - *Functional:* Ideal for secondary liquid motion, gentle rotary/chorus pitch modulation, or smoothly varying LFO 1's rate/depth via cross-modulation.
  - `TRIANGLE` (ordinal 1):
    - *Technical:* Linear constant-slew bidirectional ramp reversing sharply at `0 %` and `100 %`.
    - *Functional:* Best for steady, predictable filter/phaser sweeps or evenly breathing ambient reverb/delay depth modulation alongside LFO 1.
  - `SQUARE` (ordinal 2):
    - *Technical:* Instantaneous two-state binary pulse whose high/low duty ratio is set by `Lfo2duty`.
    - *Functional:* Drives secondary rhythmic mute/slicer chops, octave-jump pitch trills, or alternating stereo channel gating while LFO 1 handles continuous sweeping.
  - `SAW UP` (ordinal 3):
    - *Technical:* Linear `0 % → 100 %` rising ramp with instantaneous reset to `0 %` each cycle.
    - *Functional:* Builds rhythmic ascending tension sweeps, rising synth-pad filters, or gradually accelerating cross-modulation of LFO 1's frequency.
  - `SAW DOWN` (ordinal 4):
    - *Technical:* Instant jump to `100 %` followed by a linear decay ramp back to `0 %`.
    - *Functional:* Emulates rhythmic percussive filter plucks and tempo-synced decaying tremolo chops complementary to LFO 1's primary curve.
  - `RANDOM` (ordinal 5):
    - *Technical:* Sample-and-hold stepped pseudo-random generator updating once per cycle; unaffected by `Lfo2phase`.
    - *Functional:* Classic secondary chaos source — use unsmoothed for stepped sample-and-hold synth effects, or smooth heavily via `Lfo2hicut` (`0.5–2.0 Hz`) to inject subtle human-like analog drift into delay times or LFO 1 rate.
  - `LOG` (ordinal 6):
    - *Technical:* Logarithmically bowed wave rising fast and lingering near upper amplitudes before dipping back down.
    - *Functional:* Keeps secondary filter or saturation modulation weighted toward open, brighter values across each cycle.
  - `EXP` (ordinal 7):
    - *Technical:* Exponentially bowed wave dwelling low and peaking sharply near `100 %`.
    - *Functional:* Delivers punchy rhythmic accents with quiet valleys, ideal for periodic shimmer swells or perceptually linear sweeps of Hz-scaled filters.
  - `TRAPEZOID` (ordinal 8):
    - *Technical:* Flat-topped/flat-bottomed waveform with angled transitions governed by `Lfo2duty` and `Lfo2beta`.
    - *Functional:* Click-free rhythmic gating and smooth-edged stereo switching that sits warmer than raw `SQUARE`.
  - `ASTABLE` (ordinal 9):
    - *Technical:* Circuit-modeled analog op-amp astable multivibrator waveform shaped by `Lfo2beta` (`CONTROLLERS_LFO2BETA`).
    - *Functional:* Adds authentic vintage pedal-circuit chewiness to a second modulation lane (e.g., vintage tremolo running independently from a phaser or rotary sweep on LFO 1).

#### `CONTROLLERS_LFO2FREQ` — Label: `"Lfo2freq"` (pid=7, cont `[0.05 .. 30 Hz]`, log taper)
- **TECHNICAL:** Free-running cycle frequency for LFO 2 spanning `0.05 Hz` (20-second period) to `30 Hz` on a logarithmic taper.
- **FUNCTIONAL:** Set deliberately asynchronous to LFO 1 (e.g., `0.13 Hz` or `0.29 Hz` prime/non-integer ratio against LFO 1's `1.0 Hz`) so dual-LFO ambient pads, shimmer delays, or stereo choruses evolve organically without obvious looping repetition; also great at `4–12 Hz` for dedicated rotary/tremolo modulation.
- **INTERDEPENDENCIES:** Overridden whenever `Lfo2tempo` (`CONTROLLERS_LFO2TEMPO`) is not `NONE`. Active only when `Lfo2run = RUN`. Watch `Lfo2hicut` so smoothing does not attenuate high-frequency oscillation.

#### `CONTROLLERS_LFO2DEPTH` — Label: `"Lfo2depth"` (pid=8, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Master peak-to-peak amplitude scaler (`0–100 %`, linear taper) for both `LFO 2A` and `LFO 2B` centered around `50 %`.
- **FUNCTIONAL:** Keep at `100 %` for full-range Modifier scaling, or attach an Expression Pedal / Envelope Follower / Scene Controller to `Lfo2depth` as a master intensity control (for example, introducing LFO 2 vibrato or filter motion only in specific Scenes or on hard pick attacks).
- **INTERDEPENDENCIES:** Uniformly scales `LFO 2A` and `LFO 2B` ahead of all attached Modifiers; `0 %` parks output flat at `50 %` without halting the phase clock.

#### `CONTROLLERS_LFO2DUTY` — Label: `"Lfo2duty"` (pid=9, cont `[1 .. 99 %]`, linear taper)
- **TECHNICAL:** Pulse-width and cycle-symmetry control (`1–99 %`, linear taper; `50 %` symmetric) for LFO 2.
- **FUNCTIONAL:** Skew away from `50 %` (`20–35 %` or `65–80 %`) to create off-kilter rhythmic chops on `SQUARE`/`TRAPEZOID` or lopsided organic swells on `TRIANGLE`/`SINE` that contrast against a symmetric LFO 1.
- **INTERDEPENDENCIES:** Active across symmetric/pulse waveforms per `Lfo2type`; superseded by `Lfo2beta` on `ASTABLE` and unused on `RANDOM`. Steep edges at extreme duty values benefit from `Lfo2hicut`.

#### `CONTROLLERS_LFO2PHASE` — Label: `"Lfo2phase"` (pid=10, cont `[0 .. 180 deg]`, linear taper)
- **TECHNICAL:** Linear phase delay (`0–180°`) offsetting **`LFO 2B`** relative to **`LFO 2A`**.
- **FUNCTIONAL:** Dial `180°` for counter-phase stereo modulation (e.g., dual-line chorus/delay modulation or opposing left/right tremolo/filter movement) or `90°` for circular quadrature stereo motion.
- **INTERDEPENDENCIES:** Applies solely to `LFO 2B`; inactive when `Lfo2type = RANDOM`. Requires Modifiers assigned to both `LFO 2A` and `LFO 2B` to realize stereo phase separation.

#### `CONTROLLERS_LFO2TEMPO` — Label: `"Lfo2tempo"` (pid=11, enum, 79 options, parameter-level doc only)
- **TECHNICAL:** 79-entry rhythmic subdivision selector (`NONE`, `1/64 TRIP` through `63/64`, dotted/triplet/straight/compound subdivisions) syncing LFO 2 to `CONTROLLERS_TEMPO`.
- **FUNCTIONAL:** Set to `NONE` for free-running analog drift alongside a tempo-locked LFO 1, or lock to a complementary polyrhythmic ratio against LFO 1 (e.g., LFO 1 at `1/4` + LFO 2 at `1/8 DOT` or `1/16 TRIP`) for rich interlocking rhythmic grooves.
- **INTERDEPENDENCIES:** Overrides `Lfo2freq` whenever set to any value other than `NONE`; tracks `CONTROLLERS_TEMPO` (`PRESET` or `GLOBAL`, Tap Tempo, and MIDI Clock).

#### `CONTROLLERS_LFO2RUN` — Label: `"Lfo2run"` (pid=71, enum, 2 options)
- **TECHNICAL:** Two-state transport control (`RUN`, `STOP`) starting or halting/resetting LFO 2's phase accumulator; assignable to a Modifier for foot-triggered or dynamic phase restarts.
- **FUNCTIONAL:** Leave at `RUN` for continuous operation, or bind to a Control Switch / ADSR / Envelope Follower to trigger LFO 2 modulation bursts on demand or re-lock downbeat phase cleanly.
- **INTERDEPENDENCIES:** Stopping halts both `LFO 2A` and `LFO 2B` regardless of `Lfo2freq`, `Lfo2tempo`, or `Lfo2depth`.
- **ENUM VALUES:**
  - `RUN` (ordinal 0):
    - *Technical:* Runs LFO 2's internal phase clock continuously at `Lfo2freq` or `Lfo2tempo`.
    - *Functional:* Default active mode for continuous or beat-synced LFO 2 modulation.
  - `STOP` (ordinal 1):
    - *Technical:* Stops and resets LFO 2's phase accumulator until toggled back to `RUN`.
    - *Functional:* Freezes LFO 2 motion or resets cycle start cleanly onto Beat 1 when triggered via a Modifier.

#### `CONTROLLERS_LFO2QUANTIZE` — Label: `"Lfo2quantize"` (pid=105, enum, 32 options, parameter-level doc only)
- **TECHNICAL:** 32-option vertical amplitude step quantizer (`OFF`, `2`..`32`) converting LFO 2's smooth waveform into `N` discrete staircase steps.
- **FUNCTIONAL:** Keep at `OFF` for continuous motion, or dial to `4–12` for instant stepped filter/pitch arpeggios and retro lo-fi stepped sweeps running in parallel with a smooth LFO 1.
- **INTERDEPENDENCIES:** Feeds directly into `Lfo2hicut`; moderate `Lfo2hicut` (`8–20 Hz`) rounds step edges to eliminate clicks without losing the rhythmic stair-step feel.

#### `CONTROLLERS_LFO2BETA` — Label: `"Lfo2beta"` (pid=120, cont `[0.1 .. 99.9 %]`, linear taper)
- **TECHNICAL:** Linear waveform contour/curvature parameter (`0.1–99.9 %`) controlling the RC multivibrator curvature on `ASTABLE` and generalized wave shape across continuous LFO 2 types (labeled *Shape* in newer UI revisions).
- **FUNCTIONAL:** Morphs `ASTABLE` from warm rounded triangles (`15–30 %`) to vintage analog op-amp square pulses (`75–95 %`), and sculpts rise/dwell curvature on periodic shapes for non-generic modulation feel.
- **INTERDEPENDENCIES:** Governed by `Lfo2type` (primary shape knob on `ASTABLE`; inactive on `SQUARE` and `RANDOM`); works alongside `Lfo2duty`.

#### `CONTROLLERS_LFO2HICUT` — Label: `"Lfo2hicut"` (pid=122, cont `[0.5 .. 50 Hz]`, log taper)
- **TECHNICAL:** Logarithmic low-pass smoothing filter (`0.5–50 Hz`) conditioning LFO 2's control output post-quantization to remove abrupt corners and zipper artifacts.
- **FUNCTIONAL:** Leave at `35–50 Hz` for sharp rhythmic slices; dial to `8–20 Hz` to de-click `SQUARE`, `SAW`, or quantized waves; drop to `0.5–2.5 Hz` on `RANDOM` for smooth, evolving organic drift when cross-modulating LFO 1 or ambient reverb/delay blocks.
- **INTERDEPENDENCIES:** Interacts directly with `Lfo2freq`/`Lfo2tempo` (setting cutoff below the LFO rate reduces amplitude) and `Lfo2quantize` (softening stepped transitions).

---

### 3.3 ADSR 1 (`10` parameters: pids `12–19`, `106`, `128`)

ADSR 1 is an input-triggered four-stage envelope generator (`Attack → Decay → Sustain → Release`) that converts pick attacks into repeatable, synthesizer-style modulation contours (`0–100 %`). Unlike a keyboard synthesizer that receives explicit Note-On/Note-Off MIDI gates, a guitar signal decays organically — which is why Fractal's ADSR includes **both** a timed **`Sustain` (`ms`)** stage (for `ONCE` and `LOOP` modes) **and** a threshold-tracked **`SUST`** mode, plus a separate **`Level` (`%`)** sustain plateau!

#### `CONTROLLERS_ADSR1MODE` — Label: `"Adsr1mode"` (pid=12, enum, 3 options)
- **TECHNICAL:** Three-state trigger state machine (`ONCE`, `LOOP`, `SUST`) defining how ADSR 1 sequences through Attack, Decay, Sustain, and Release once incoming audio on `Adsr1source` exceeds `Adsr1thresh`.
- **FUNCTIONAL:** Pick `ONCE` for identical one-shot synth filter plucks or fixed-length sweeps on every note; pick `LOOP` for pick-triggered rhythmic modulation bursts that cycle while a chord rings; pick `SUST` for natural guitar-tracked Boss Slow Gear volume swells and filter blooms that hold as long as you let a note ring out.
- **INTERDEPENDENCIES:** Directly determines whether `Adsr1sustain` (`ms`) is active (`ONCE` and `LOOP` use timed `Sustain` duration, whereas `SUST` holds at `Adsr1level` until signal drops below `Adsr1thresh`). Strongly interacts with `Adsr1retrig` and `Adsr1thresh`.
- **ENUM VALUES:**
  - `ONCE` (ordinal 0):
    - *Technical:* Executes one complete timed `Attack → Decay → Sustain (ms) → Release` cycle upon crossing `Adsr1thresh` and returns to `0 %`, regardless of how long the guitar note continues ringing.
    - *Functional:* Best for consistent one-shot percussive synth-filter stabs, auto-wah attacks, pitch dive-bombs, or timed delay-send throws where every pick attack triggers the exact same contour.
  - `LOOP` (ordinal 1):
    - *Technical:* Continuously repeats the timed `Attack → Decay → Sustain (ms) → Release` envelope cycle automatically while triggered (acting like a pick-initiated custom-shaped LFO).
    - *Functional:* Produces hypnotic, pick-synced pulsing filter sweeps, rhythmic tremolo bursts, or asymmetric synth arpeggio swells that automatically start fresh in phase with your right hand.
  - `SUST` (ordinal 2):
    - *Technical:* Fires `Attack → Decay` when input exceeds `Adsr1thresh`, then **holds indefinitely** at `Adsr1level` (`%`) for as long as input remains above `Adsr1thresh`, entering `Release` only once the note decays below threshold (or is muted).
    - *Functional:* Essential for violin-like **auto-volume swells** (Slow Gear emulation) and held synth-pad filter blooms — the volume or filter rises smoothly on attack, stays open while your chord rings, and fades gracefully once you mute the strings.

#### `CONTROLLERS_ADSR1RETRIG` — Label: `"Adsr1retrig"` (pid=13, enum, 2 options)
- **TECHNICAL:** Two-state retrigger logic switch (`OFF`, `ON`) governing whether a fresh transient crossing `Adsr1thresh` restarts the Attack stage while a previous envelope cycle is still active.
- **FUNCTIONAL:** Set to **`ON`** for distinct per-note articulation (individual Slow Gear swells or synth-filter plucks on every picked note); set to **`OFF`** for legato phrases or strumming chords where you want one long continuous swell to unfold smoothly across multiple notes without resetting mid-phrase.
- **INTERDEPENDENCIES:** Works closely with `Adsr1thresh` (input must dip below threshold briefly or trigger a distinct attack crossing to re-arm cleanly) and `Adsr1mode`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Ignores new threshold crossings until the current ADSR cycle finishes (or drops out of Sustain/Release), preventing mid-cycle restarts.
    - *Functional:* Ideal for sweeping a long evolving filter or ambience swell across an entire picked arpeggio or legato run without choppy re-triggering on every string.
  - `ON` (ordinal 1):
    - *Technical:* Immediately re-initiates the Attack phase whenever input crosses `Adsr1thresh`, resetting the envelope trajectory for each freshly articulated note.
    - *Functional:* Essential for crisp, percussive note-by-note synth plucks, triggered wah stabs, and articulated auto-swells where every picked note deserves a fresh attack ramp.

#### `CONTROLLERS_ADSR1ATTACK` — Label: `"Adsr1attack"` (pid=14, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper rise time (`1 ms` to `10000 ms` / 10 seconds) defining how long ADSR 1 takes to climb from `0 %` to peak (`100 %`) after crossing `Adsr1thresh`, following the curve set by `Adsr 1 Type`.
- **FUNCTIONAL:** Dial `1–15 ms` for instant percussive synth-brass/filter snaps; `80–250 ms` for soft pick-transient removal; `300–800 ms` for expressive violin/bowed auto-volume swells; and `1500–6000 ms` for cinematic ambient filter/shimmer risers on held power chords.
- **INTERDEPENDENCIES:** Shaped by `Adsr 1 Type` (`EXPONENTIAL` vs `LINEAR`). Must be shorter than note spacing when `Adsr1retrig = ON` so the envelope reaches peak before the next note restarts it.

#### `CONTROLLERS_ADSR1DECAY` — Label: `"Adsr1decay"` (pid=15, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper fall time (`1 ms` to `10000 ms`) defining how rapidly ADSR 1 drops from its `100 %` attack peak down to the sustain plateau set by `Adsr1level`.
- **FUNCTIONAL:** For snappy synth-bass/clavinet filter plucks, pair `Adsr1attack = 2–10 ms`, `Adsr1level = 15–30 %`, and `Adsr1decay = 120–350 ms` so the filter barks open brightly on the pick transient and immediately settles into a warm woody body. Has no visible slope when `Adsr1level = 100 %` (since peak and sustain level are identical).
- **INTERDEPENDENCIES:** Directly coupled to `Adsr1level` (`CONTROLLERS_ADSR1LEVEL`): if `Adsr1level = 100 %`, the Decay stage produces zero downward movement; lower `Adsr1level` (`0–70 %`) to hear the Decay curve clearly. Trajectory follows `Adsr 1 Type`.

#### `CONTROLLERS_ADSR1SUSTAIN` — Label: `"Adsr1sustain"` (pid=16, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper **timed sustain hold duration** (`1 ms` to `10000 ms`) unique to Fractal's guitar-adapted ADSR engine: sets how long the envelope remains parked at `Adsr1level` (`%`) after `Decay` completes and before `Release` begins during timed cycles (`ONCE` and `LOOP` modes).
- **FUNCTIONAL:** In `ONCE` mode, set to `1–20 ms` for sharp transient-only spikes (pure Attack-Decay-Release triangles), or dial `200–1500 ms` to hold a filter, pitch-shift, or delay-feedback surge open for an exact musical duration (e.g., half a bar) before smoothly releasing back to normal even if your guitar is still ringing!
- **INTERDEPENDENCIES:** Active in **`ONCE`** and **`LOOP`** modes (`CONTROLLERS_ADSR1MODE`); bypassed/overridden by live input duration in **`SUST`** mode (where hold duration lasts as long as input stays above `Adsr1thresh`). Holds at the amplitude defined by `Adsr1level`.

#### `CONTROLLERS_ADSR1LEVEL` — Label: `"Adsr1level"` (pid=17, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear sustain-plateau amplitude (`0–100 %`) establishing the control value that ADSR 1 falls to during `Decay` and holds throughout the Sustain stage until `Release` begins.
- **FUNCTIONAL:** Set to **`100 %`** for smooth volume swells (Slow Gear) so volume climbs cleanly to full loudness and stays there without dipping back down. Set to **`0–35 %`** for punchy synth-filter "pluck" envelopes where the initial attack bursts to `100 %` brightness and rapidly decays down to a dark, tight resting tone.
- **INTERDEPENDENCIES:** Defines the destination of `Adsr1decay` and the starting point of `Adsr1release`; at `100 %`, `Adsr1decay` has no amplitude drop to traverse, while at `0 %`, `Adsr1release` starts already at zero.

#### `CONTROLLERS_ADSR1RELEASE` — Label: `"Adsr1release"` (pid=18, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper fade-out time (`1 ms` to `10000 ms`) governing how long ADSR 1 takes to fall from `Adsr1level` back to `0 %` once the timed `Sustain` expires (`ONCE`/`LOOP`) or once incoming audio drops below `Adsr1thresh` (`SUST`).
- **FUNCTIONAL:** Dial `30–120 ms` for tight, clean resets between staccato chords (avoiding `1–5 ms` on Volume targets if you hear abrupt gate chops); dial `400–2000 ms` for lush, trailing filter closes or lingering ambient delay/reverb sends that exhale gracefully after you stop playing.
- **INTERDEPENDENCIES:** Triggered by `Adsr1sustain` timeout in `ONCE`/`LOOP` or by dropping below `Adsr1thresh` in `SUST`. Curve shape follows `Adsr 1 Type`.

#### `CONTROLLERS_ADSR1THRESH` — Label: `"Adsr1thresh"` (pid=19, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB input-detection trigger threshold (`-80 dB` to `+20 dB`) monitoring the sidechain selected by `Adsr1source`. Crossing upward past this threshold initiates the ADSR cycle; in `SUST` mode, falling below it initiates `Release`.
- **FUNCTIONAL:** Set carefully for your guitar's pickup output and playing touch! For raw `INPUT 1` guitar, **`-50` to `-38 dB`** reliably ignores idle single-coil hum while catching medium-to-soft picking cleanly; raise to **`-32` to `-22 dB`** so soft rhythm playing stays completely unaffected while hard accented picks fire dramatic filter sweeps or pitch drops!
- **INTERDEPENDENCIES:** Directly monitors `Adsr1source` (`INPUT 1` or `INPUT 2`) and works upstream of any grid blocks (raw physical input level, unaffected by Amp/Drive gain!). Changing guitars (single-coils vs active humbuckers) typically requires shifting `Adsr1thresh` by `6–12 dB`.

#### `CONTROLLERS_ADSR1SOURCE` — Label: `"Adsr1source"` (pid=106, enum, 2 options)
- **TECHNICAL:** Sidechain input selector (`INPUT 1`, `INPUT 2`) routing raw pre-grid physical input audio into ADSR 1's threshold trigger detector.
- **FUNCTIONAL:** Keep on `INPUT 1` for standard single-guitar presets so ADSR 1 responds directly to your clean, uncompressed instrument transients before any Drive or Amp compression flattens dynamics. Switch to `INPUT 2` in dual-instrument rigs, acoustic/piezo split rigs, or external sidechain setups (such as triggering a synth filter sweep on your guitar from a drum machine or second instrument plugged into Input 2!).
- **INTERDEPENDENCIES:** Determines which physical input drives `Adsr1thresh` (and thus `Adsr1mode` and `Adsr1retrig`); independent of the audio routing on the grid itself.
- **ENUM VALUES:**
  - `INPUT 1` (ordinal 0):
    - *Technical:* Feeds ADSR 1's level detector directly from raw physical Input 1 (main front instrument jack) prior to grid processing.
    - *Functional:* Default choice for virtually all guitar presets, ensuring crisp, uncompressed pick-transient triggering regardless of downstream Amp/Drive compression.
  - `INPUT 2` (ordinal 1):
    - *Technical:* Feeds ADSR 1's level detector from physical Input 2 (rear stereo/mono auxiliary input).
    - *Functional:* Choose for secondary instruments, dedicated piezo pickups, or creative sidechain ducking/gating triggered by an external kick drum, click, or synth track on Input 2.

#### `CONTROLLERS_ADSR1_TYPE` — Label: `"Adsr 1 Type"` (pid=128, enum, 2 options)
- **TECHNICAL:** Envelope trajectory curve selector (`EXPONENTIAL`, `LINEAR`) determining whether ADSR 1's Attack, Decay, and Release ramps follow curved analog RC exponential charging/discharging math or constant-slope straight lines.
- **FUNCTIONAL:** Choose **`EXPONENTIAL`** for 90 % of musical tasks — volume swells, filter decays, and reverb blooms feel far more organic and ear-natural because human loudness and pitch perception are logarithmic. Choose **`LINEAR`** when driving targets that already have internal logarithmic scaling (such as certain Filter Hz parameters) or when you want a deliberate, crisp, mechanical synthesizer ramp.
- **INTERDEPENDENCIES:** Shapes the trajectories of `Adsr1attack`, `Adsr1decay`, and `Adsr1release` simultaneously; further customizable per destination via the attached Modifier's `Mid`/`Slope` curve controls.
- **ENUM VALUES:**
  - `EXPONENTIAL` (ordinal 0):
    - *Technical:* Applies curved RC-style exponential time constants to Attack, Decay, and Release transitions (faster initial movement tapering smoothly toward target).
    - *Functional:* Most natural, analog-synth and musical feel for Slow Gear volume swells, plucked filter decays, and organic ambient fades.
  - `LINEAR` (ordinal 1):
    - *Technical:* Moves ADSR 1's output at a strictly constant rate (`%/ms`) across Attack, Decay, and Release stages.
    - *Functional:* Ideal for precise geometric sweeps, rhythmic sci-fi pitch ramps, or compensating when modulating an already logarithmically tapered parameter.

---

### 3.4 ADSR 2 (`10` parameters: pids `20–27`, `107`, `129`)

ADSR 2 is a second fully independent envelope generator mirroring ADSR 1. Running two ADSRs in one preset enables pro sound-design layering: for instance, driving a **fast volume swell** (`400 ms` Attack, `Level = 100 %`) on ADSR 1 while ADSR 2 drives a **slow filter cutoff & shimmer bloom** (`1800 ms` Attack) — or setting ADSR 2 to a **higher `Threshold`** than ADSR 1 so soft notes trigger a subtle tone shift while heavy accented notes unleash an additional pitch/filter burst!

#### `CONTROLLERS_ADSR2MODE` — Label: `"Adsr2mode"` (pid=20, enum, 3 options)
- **TECHNICAL:** Three-state trigger mode (`ONCE`, `LOOP`, `SUST`) governing ADSR 2's state machine identically to `ADSR1MODE`.
- **FUNCTIONAL:** Pair a `SUST` volume envelope on ADSR 1 with a `ONCE` filter pluck or `LOOP` rhythmic pulse on ADSR 2 for sophisticated multi-stage synthesizer voicings from a single pick stroke.
- **INTERDEPENDENCIES:** Controls whether timed `Adsr2sustain` (`ms`) is active (`ONCE`/`LOOP`) or bypassed in favor of threshold-held sustain (`SUST`); pairs with `Adsr2retrig` and `Adsr2thresh`.
- **ENUM VALUES:**
  - `ONCE` (ordinal 0):
    - *Technical:* Runs one timed `Attack → Decay → Sustain (ms) → Release` cycle per trigger event and stops at `0 %`.
    - *Functional:* Great for secondary one-shot filter transients, delay throws, or pitch accents layered over a sustained ADSR 1 envelope.
  - `LOOP` (ordinal 1):
    - *Technical:* Cycles continuously through `Attack → Decay → Sustain (ms) → Release` upon triggering.
    - *Functional:* Creates pick-initiated rhythmic pulsation layered independently alongside a continuous or sustained ADSR 1 sweep.
  - `SUST` (ordinal 2):
    - *Technical:* Completes `Attack → Decay`, then holds indefinitely at `Adsr2level` while input stays above `Adsr2thresh`, releasing when input drops below threshold.
    - *Functional:* Ideal for secondary note-duration tracking (e.g., swelling reverb/shimmer or opening a brighter filter for the exact duration a note rings).

#### `CONTROLLERS_ADSR2RETRIG` — Label: `"Adsr2retrig"` (pid=21, enum, 2 options)
- **TECHNICAL:** Two-state retrigger switch (`OFF`, `ON`) determining whether new threshold crossings restart ADSR 2 mid-cycle.
- **FUNCTIONAL:** Set `ON` for articulated per-note modulation or `OFF` for long overarching phrase envelopes that glide across multiple picked notes while ADSR 1 retriggers on every individual attack.
- **INTERDEPENDENCIES:** Works with `Adsr2thresh` and `Adsr2mode`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Prevents mid-cycle restarts; ignores new triggers until the active envelope completes.
    - *Functional:* Ideal for slow overarching ambient/filter blooms across multi-note phrases while ADSR 1 handles crisp per-note articulation.
  - `ON` (ordinal 1):
    - *Technical:* Restarts Attack immediately whenever input re-crosses `Adsr2thresh`.
    - *Functional:* Ensures every freshly picked note receives a complete, articulated ADSR 2 sweep.

#### `CONTROLLERS_ADSR2ATTACK` — Label: `"Adsr2attack"` (pid=22, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic rise time (`1–10000 ms`) from `0 %` to `100 %` for ADSR 2.
- **FUNCTIONAL:** Offset against ADSR 1 (e.g., `1000–3000 ms` delayed secondary shimmer/filter bloom after a `350 ms` ADSR 1 volume swell) for lush, multi-stage synth-pad evolution.
- **INTERDEPENDENCIES:** Trajectory shaped by `Adsr 2 Type`; interacts with `Adsr2retrig`.

#### `CONTROLLERS_ADSR2DECAY` — Label: `"Adsr2decay"` (pid=23, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic fall time (`1–10000 ms`) from `100 %` peak down to `Adsr2level`.
- **FUNCTIONAL:** Dial `100–400 ms` with low `Adsr2level` for snappy percussive synth transients or `1000–4000 ms` for gradual post-swell filter relaxation.
- **INTERDEPENDENCIES:** Only audible when `Adsr2level < 100 %`; shaped by `Adsr 2 Type`.

#### `CONTROLLERS_ADSR2SUSTAIN` — Label: `"Adsr2sustain"` (pid=24, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic timed sustain hold duration (`1–10000 ms`) held at `Adsr2level` during `ONCE` and `LOOP` modes.
- **FUNCTIONAL:** Sets exact rhythmic hold length for one-shot filter bursts or looping modulation plateaus (`50–1000 ms`).
- **INTERDEPENDENCIES:** Used exclusively in `ONCE` and `LOOP` modes; overridden by live signal duration in `SUST` mode.

#### `CONTROLLERS_ADSR2LEVEL` — Label: `"Adsr2level"` (pid=25, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear sustain plateau amplitude (`0–100 %`) for ADSR 2.
- **FUNCTIONAL:** `100 %` keeps volume or ambience fully open during sustain; `10–40 %` creates punchy transient-heavy synth filter decay contours.
- **INTERDEPENDENCIES:** Sets the floor of `Adsr2decay` and starting amplitude of `Adsr2release`.

#### `CONTROLLERS_ADSR2RELEASE` — Label: `"Adsr2release"` (pid=26, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic release fall time (`1–10000 ms`) returning ADSR 2 from `Adsr2level` to `0 %`.
- **FUNCTIONAL:** Short (`40–150 ms`) for crisp rhythmic resets; long (`600–3000 ms`) for lingering post-note filter closes and ambient reverb tails.
- **INTERDEPENDENCIES:** Initiated by `Adsr2sustain` completion (`ONCE`/`LOOP`) or falling below `Adsr2thresh` (`SUST`); curve set by `Adsr 2 Type`.

#### `CONTROLLERS_ADSR2THRESH` — Label: `"Adsr2thresh"` (pid=27, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB input trigger threshold (`-80` to `+20 dB`) monitoring `Adsr2source`.
- **FUNCTIONAL:** Set `6–12 dB` higher than `Adsr1thresh` (e.g., `-30 dB` vs `-44 dB`) to create **two-tier velocity-sensitive envelopes** where normal playing triggers ADSR 1 while hard accented picks also fire ADSR 2!
- **INTERDEPENDENCIES:** Reads raw input level from `Adsr2source` (`INPUT 1` or `INPUT 2`); calibrate per guitar pickup output.

#### `CONTROLLERS_ADSR2SOURCE` — Label: `"Adsr2source"` (pid=107, enum, 2 options)
- **TECHNICAL:** Sidechain input selector (`INPUT 1`, `INPUT 2`) feeding ADSR 2's trigger detector.
- **FUNCTIONAL:** Keep on `INPUT 1` for dual-envelope guitar layering, or assign to `INPUT 2` while ADSR 1 tracks `INPUT 1` so two separate instruments or an external sidechain trigger drive independent envelopes simultaneously.
- **INTERDEPENDENCIES:** Feeds `Adsr2thresh` independently of grid routing.
- **ENUM VALUES:**
  - `INPUT 1` (ordinal 0):
    - *Technical:* Routes raw pre-grid physical Input 1 audio to ADSR 2's threshold detector.
    - *Functional:* Standard choice for dual-ADSR guitar patches where both envelopes react to the main instrument.
  - `INPUT 2` (ordinal 1):
    - *Technical:* Routes raw physical Input 2 audio to ADSR 2's threshold detector.
    - *Functional:* Enables independent sidechain triggering from a second guitar/piezo input or external audio pulse on Input 2.

#### `CONTROLLERS_ADSR2_TYPE` — Label: `"Adsr 2 Type"` (pid=129, enum, 2 options)
- **TECHNICAL:** Curve shape selector (`EXPONENTIAL`, `LINEAR`) governing ADSR 2's Attack, Decay, and Release slopes.
- **FUNCTIONAL:** Pair `EXPONENTIAL` on ADSR 1 (natural volume swell) with `LINEAR` on ADSR 2 (steady geometric filter or pitch glide) — or use `EXPONENTIAL` on both for organic analog-synth warmth.
- **INTERDEPENDENCIES:** Applies across `Adsr2attack`, `Adsr2decay`, and `Adsr2release`.
- **ENUM VALUES:**
  - `EXPONENTIAL` (ordinal 0):
    - *Technical:* Analog RC-style exponential curves for Attack, Decay, and Release stages.
    - *Functional:* Musical, ear-natural choice for swells, filter decays, and smooth ambience blooms.
  - `LINEAR` (ordinal 1):
    - *Technical:* Constant-slope straight-line ramps across Attack, Decay, and Release stages.
    - *Functional:* Crisp, predictable choice for geometric pitch glides, robotic synth sweeps, or already log-scaled targets.

---

### 3.5 Envelope Follower (`8` parameters: pids `28–31`, `108`, `109`, `117`, `118`)

Whereas ADSR fires a *pre-programmed* envelope once threshold is crossed, the **Envelope Follower** continuously mirrors your live **playing dynamics (loudness)** in real time — soft fingerpicking outputs low control percentages, medium strumming outputs mid percentages, and hard pick digs slam toward `100 %`. Its internal sidechain signal chain runs:
`Envsource (Input 1/2)` → `Envlowcut (HPF)` → `Envhighcut (LPF)` → `Envsens (Threshold)` → `Envgain (1–4×)` → `Envattack / Envrelease` → `Env Gainmonitor (0..1 readout)` → *Modifiers*.

#### `CONTROLLERS_ENVATTACK` — Label: `"Envattack"` (pid=28, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper rise time constant (`1–10000 ms`) controlling how rapidly the Envelope Follower climbs in response to increasing input amplitude.
- **FUNCTIONAL:** Dial **`5–20 ms`** for snappy, percussive Mu-Tron III funk auto-wahs and touch-sensitive quack where pick attack snaps the filter open immediately; dial **`30–80 ms`** for smooth dynamic delay ducking without abrupt transient pumping; push to **`200–1000 ms`** for liquid, delayed harmonic swells or slow pick-driven rotary speed ramps.
- **INTERDEPENDENCIES:** Pairs directly with `Envrelease` (`CONTROLLERS_ENVRELEASE`) to define dynamic feel, and interacts with per-Modifier `Attack`/`Release` Damping (avoid double-damping by keeping Modifier Damping near `0–10 ms` when shaping response here).

#### `CONTROLLERS_ENVRELEASE` — Label: `"Envrelease"` (pid=29, cont `[1 .. 10000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper fall time constant (`1–10000 ms`) controlling how quickly the Envelope Follower decays back toward `0 %` as guitar signal fades or falls below `Envsens`.
- **FUNCTIONAL:** Dial **`100–220 ms`** for crisp, articulate funk auto-wahs that close cleanly between 16th-note stabs without chattering (`< 40 ms` can cause rippled "gargling" on low notes as the detector tracks individual bass string waveforms!). Dial **`350–900 ms`** for transparent **dynamic delay/reverb ducking** so repeats stay tucked during rapid lead phrases and bloom smoothly during breath pauses.
- **INTERDEPENDENCIES:** Balance against `Envlowcut` (raising `Envlowcut` reduces low-frequency waveform ripple, allowing faster clean `Envrelease` times) and `Envattack`.

#### `CONTROLLERS_ENVSENS` — Label: `"Envsens"` (pid=30, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB sidechain detection threshold (`-80 dB` to `+20 dB`; displayed as **Threshold** in FM9 UI / FM9-Edit). Input signal below this floor produces `0 %` envelope output; amplitude above it drives the follower proportional to level scaled by `Envgain`.
- **FUNCTIONAL:** Acts as the noise floor / sensitivity gate for dynamic modulation! Watch `Env Gainmonitor` (the live Envelope meter) while resting your guitar: raise `Envsens` just above pickup hum and light string-brush noise — typically **`-50` to `-38 dB`** for passive single-coils/humbuckers on `INPUT 1`. Raising higher (`-32` to `-22 dB`) creates a "hard-pick-only" threshold so gentle playing stays untouched while accented digs open an auto-wah, boost amp gain, or duck delay tails.
- **INTERDEPENDENCIES:** Calibrate **in tandem** with `Envgain` (`CONTROLLERS_ENVGAIN`): `Envsens` sets *where tracking begins* (floor), while `Envgain` sets *how hard dynamics hit 100 %* (ceiling). Strongly affected by `Envsource`, guitar pickup output, and aggressive `Envlowcut`/`Envhighcut` filtering.

#### `CONTROLLERS_ENVGAIN` — Label: `"Envgain"` (pid=31, cont `[1 .. 4]`, linear taper)
- **TECHNICAL:** Linear sidechain sensitivity multiplier spanning `1.00` to `4.00` applied to the rectified envelope signal above `Envsens`, scaling how easily input amplitude saturates the Envelope Follower's `100 %` maximum output.
- **FUNCTIONAL:** Compensates cleanly for low-output vintage pickups, light fingerstyle touch, or narrowed sidechain filters! Start around `1.50–2.20` for hot humbuckers and **`2.50–3.80`** for vintage Strat single-coils so your hardest accented pick strikes reliably kiss `100 %` on the live Envelope meter while soft ghost notes still sit gently around `15–35 %`. Too much gain (`4.00` with hot pickups) flattens touch nuance into an on/off switch.
- **INTERDEPENDENCIES:** Works directly with `Envsens` (Threshold) and is monitored visually via `Env Gainmonitor` (`CONTROLLERS_ENV_GAINMONITOR`). Because `Envlowcut`/`Envhighcut` remove band energy from the sidechain, tightening those filters often calls for nudging `Envgain` upward by `0.3–1.0`.

#### `CONTROLLERS_ENVSOURCE` — Label: `"Envsource"` (pid=108, enum, 2 options)
- **TECHNICAL:** Sidechain audio source selector (`INPUT 1`, `INPUT 2`) selecting which raw physical input drives the Envelope Follower detector prior to grid effects.
- **FUNCTIONAL:** Keep on `INPUT 1` for responsive touch-wah, dynamic delay ducking, and pick-controlled overdrive so heavy downstream compression/distortion never destroys pick dynamics. Switch to `INPUT 2` for external sidechain pumping (e.g., ducking a lush ambient guitar pad whenever a kick drum or vocal signal hits Input 2!) or tracking a secondary instrument/piezo pickup.
- **INTERDEPENDENCIES:** Feeds `Envlowcut`, `Envhighcut`, `Envsens`, and `Envgain`. Completely independent of grid audio routing.
- **ENUM VALUES:**
  - `INPUT 1` (ordinal 0):
    - *Technical:* Monitors raw pre-grid physical Input 1 (instrument input) for maximum dynamic range.
    - *Functional:* Default choice for all touch-wah, dynamic ducking, and pick-velocity guitar modulation.
  - `INPUT 2` (ordinal 1):
    - *Technical:* Monitors raw physical Input 2 (auxiliary rear input).
    - *Functional:* Unlocks external sidechain ducking (e.g., EDM/ambient kick-drum pumping on guitar pads) or dedicated second-instrument/piezo tracking.

#### `CONTROLLERS_ENV_GAINMONITOR` — Label: `"Env Gainmonitor"` (pid=109, cont `[0 .. 1]`, linear taper)
- **TECHNICAL:** Real-time DSP **readout / telemetry monitor** (`kind=240`, normalized linear range `0.0` to `1.0`, representing `0 %` to `100 %` live Envelope Follower output) exposed in the FW 13.00 hardware catalog to drive the live Envelope Follower output meter on the FM9 front panel and FM9-Edit. This is an **informational meter readout rather than a user-adjusted control knob**.
- **FUNCTIONAL:** Watch this real-time meter while calibrating `Envsens` (Threshold) and `Envgain` with your actual guitar: idle silence/hum should hold cleanly at `0.0`, light playing should move gracefully into `0.2–0.5`, and hard accented picks should peak cleanly near `0.95–1.0` without pegging prematurely.
- **INTERDEPENDENCIES:** Directly reflects the post-`Envsource`, post-`Envlowcut`/`Envhighcut`, post-`Envsens`, post-`Envgain`, post-`Envattack`/`Envrelease` control signal sent out to every Modifier using `Envelope` as its source.

#### `CONTROLLERS_ENVLOWCUT` — Label: `"Envlowcut"` (pid=117, cont `[20 .. 2000 Hz]`, log taper)
- **TECHNICAL:** Logarithmic-taper sidechain high-pass filter (`20–2000 Hz`) placed **exclusively in the Envelope Follower's detection sidechain** (does not alter your audible guitar tone!). Removes sub-bass and low-string fundamental energy before level detection.
- **FUNCTIONAL:** One of the highest-impact pro tricks on FM9! Leave at `20 Hz` for full-range response, or raise to **`100–250 Hz`** on touch-wahs and envelope filters so palm-muted low-E thumps and bass-string over-energy don't slam the filter wide open unevenly compared to treble strings! Push to **`400–800 Hz`** for creative frequency-selective triggering where only bright upper-fret notes or pick snaps trigger an envelope effect while bass pedal tones stay dark and untouched.
- **INTERDEPENDENCIES:** Pairs with `Envhighcut` (`CONTROLLERS_ENVHIGHCUT`) to form a custom sidechain bandpass window. Raising `Envlowcut` also dramatically reduces waveform ripple on low notes, enabling faster, cleaner `Envrelease` settings without flutter; may require slightly higher `Envgain` to restore full-scale deflection.

#### `CONTROLLERS_ENVHIGHCUT` — Label: `"Envhighcut"` (pid=118, cont `[200 .. 20000 Hz]`, log taper)
- **TECHNICAL:** Logarithmic-taper sidechain low-pass filter (`200–20000 Hz`) placed **exclusively in the Envelope Follower's detection sidechain** (zero coloration of your audible audio path). Attenuates treble hiss, string squeak, and high-frequency pick click before detection.
- **FUNCTIONAL:** Roll down to **`2500–5000 Hz`** on bright single-coil guitars so fret buzz, finger slides, and scratchy pick clicks never falsely spike an auto-wah or duck a delay. Roll even lower (**`500–1200 Hz`**) combined with low `Envlowcut` so the Envelope Follower responds predominantly to warm body/low-mid fundamentals — keeping dynamic ducking silky-smooth and immune to bright high-string transient jitter.
- **INTERDEPENDENCIES:** Pairs with `Envlowcut` (`CONTROLLERS_ENVLOWCUT`) as a sidechain bandpass filter. Ensure `Envhighcut` remains well above `Envlowcut` so sufficient musical signal energy reaches `Envsens` and `Envgain`.

---

### 3.6 Tempo (`2` parameters: pids `32`, `33`)

#### `CONTROLLERS_TEMPO` — Label: `"Tempo"` (pid=32, cont `[24 .. 250]`, linear taper)
- **TECHNICAL:** Preset/system master clock rate spanning `24` to `250` BPM (linear taper, beats per minute), computing exact millisecond periods for every tempo-synced block and controller across the FM9 (`LFO 1/2`, `Sequencer`, `Delay`, `MultiTap`, `MegaTap`, `TenTap`, `Plex`, `Tremolo`, `Phaser`, `Flanger`, `Chorus`, `Pitch`, `Looper Quantize`, and the onboard `Metronome`).
- **FUNCTIONAL:** Store each song's exact BPM (e.g., `92`, `120`, `138` BPM) directly inside song-specific presets when `Tempotouse = PRESET`, or tap in live tempos on stage via the FM9's dedicated Tap Tempo footswitch (or sync automatically via external MIDI Clock from a DAW/drummer). Every synced subdivision recalculates instantaneously without audio dropouts on most blocks.
- **INTERDEPENDENCIES:** Governed on preset recall by `Tempotouse` (`CONTROLLERS_TEMPOTOUSE`: `PRESET` loads this saved BPM; `GLOBAL` inherits the system-wide Global Tempo). Tapping a live tempo or receiving external MIDI Clock updates the active Tempo (and background Global Tempo) immediately. Controls all synced rates for `Lfo1tempo`, `Lfo2tempo`, and `Seqtempo` whenever those selectors are not `NONE`.

#### `CONTROLLERS_TEMPOTOUSE` — Label: `"Tempotouse"` (pid=33, enum, 2 options, parameter-level doc only)
- **TECHNICAL:** Two-state preset tempo policy (`PRESET`, `GLOBAL`) determining whether loading this preset enforces its internally saved `CONTROLLERS_TEMPO` BPM (`PRESET`) or adopts the FM9's continuous system-wide Global Tempo (`GLOBAL`).
- **FUNCTIONAL:** Choose **`PRESET`** for song-specific setlist presets where fixed studio BPMs (dotted-eighth delays, synced sequencer slices, tempo-locked tremolos) must snap instantly to exact song tempo upon preset recall. Choose **`GLOBAL`** for general-purpose "kitchen-sink" live gig presets where you tap a tempo once for a song and want to switch across multiple presets (e.g., Clean preset → Crunch preset → Lead preset) without resetting your tapped live tempo!
- **INTERDEPENDENCIES:** Directly arbitrates whether `CONTROLLERS_TEMPO` overwrites or yields to Global Tempo upon preset load. Even when `PRESET` is active, Global Tempo keeps tracking live Tap Tempo / MIDI Clock in the background so switching later to a `GLOBAL` preset snaps seamlessly to your live groove.

---

### 3.7 32-Step Sequencer (`38` parameters: pids `34–69`, `111`, `127`)

The FM9 **Sequencer** is a programmable `2–32` stage step-automation engine generating a rhythmic staircase control stream (`0–100 %`) assignable via Modifiers to Filters, Wahs, Volumes (trance gates/slicers), Pitch Whammy/Arpeggiator parameters, Pans, or Amp/Drive Gain. Its FW 13.00 implementation includes built-in global **`Seq Damping`** (`1–1000 ms`) for effortless de-clicking and glide, **`STOP`/`PAUSE`/`RUN`** transport, and **`Seq Step`** single-step manual/footswitch triggering.

#### `CONTROLLERS_SEQFREQ` — Label: `"Seqfreq"` (pid=34, cont `[1 .. 30 Hz]`, log taper)
- **TECHNICAL:** Free-running step-advance rate spanning `1 Hz` (one stage per second) to `30 Hz` (30 stages per second — rapid audio-adjacent stutter/arpeggio rate) on a logarithmic taper.
- **FUNCTIONAL:** Use for experimental free-floating rhythmic synth textures, sci-fi burbles (`6–14 Hz`), or rapid audio-rate timbre chopping (`16–30 Hz`) when you do not want the sequence bound to song BPM.
- **INTERDEPENDENCIES:** **Completely overridden** whenever `Seqtempo` (`CONTROLLERS_SEQTEMPO`) is set to anything other than `NONE`. Active only while `Seqrun = RUN`.

#### `CONTROLLERS_SEQTEMPO` — Label: `"Seqtempo"` (pid=35, enum, 79 options, parameter-level doc only)
- **TECHNICAL:** 79-entry rhythmic subdivision selector (`NONE`, `1/64 TRIP` through `63/64`, straight, dotted, triplet, and compound subdivisions) setting the exact musical duration of **each individual sequencer stage** locked to `CONTROLLERS_TEMPO`.
- **FUNCTIONAL:** The canonical mode for live and recorded music! Pick **`1/16`** with `Seqstages = 8` or `16` for classic trance-gate filter slicers and *Map of the Problematique*-style synth rhythms; pick **`1/8`** or **`1/8 TRIP`** with `Seqstages = 6` or `8` for pulsing rhythmic wahs and octave bass grooves; pick **`1/4`** with `Seqstages = 4` or `8` for bar-long chord-progression filter automation.
- **INTERDEPENDENCIES:** Overrides `Seqfreq` whenever not `NONE`; tracks `CONTROLLERS_TEMPO` (`PRESET`/`GLOBAL`, Tap Tempo, MIDI Clock). Note that total pattern cycle length equals `Seqstages × Seqtempo` (e.g., `16 stages × 1/16 = 1 full 4/4 measure`; `32 stages × 1/16 = 2 full 4/4 measures`).

#### `CONTROLLERS_SEQSTAGES` — Label: `"Seqstages"` (pid=36, numeric_enum `[2 .. 32]`)
- **TECHNICAL:** Integer active-stage count (`numeric_enum`, `2` to `32`) defining how many sequential step values (`Seq 1` through `Seq N`) loop before wrapping back to `Seq 1`. Stages above `Seqstages` retain their stored percentages cleanly in memory but are skipped during playback.
- **FUNCTIONAL:** Match to your musical meter and phrase length: `2` or `4` for simple alternating chops; **`8`** for snappy half-bar 16th-note or full-bar 8th-note grooves; **`16`** for complete 1-bar 16th-note patterns; **`32`** for sprawling 2-bar evolving sequences; or odd counts (**`3`, `5`, `6`, `7`, `12`**) for hypnotic polymetric cycles that weave across 4/4 drums!
- **INTERDEPENDENCIES:** Directly gates which of `CONTROLLERS_SEQ1..SEQ32` play and determines total pattern duration alongside `Seqfreq`/`Seqtempo`. Wrapping resets to `Seq 1` after Stage `N`.

#### `CONTROLLERS_SEQRUN` — Label: `"Seqrun"` (pid=37, enum, 3 options)
- **TECHNICAL:** Three-state transport selector (`STOP`, `PAUSE`, `RUN`) governing step clock progression and stage-pointer reset behavior; itself **modifier-assignable** so footswitches, Control Switches, or Envelope Followers can control sequence playback dynamically.
- **FUNCTIONAL:** Set to `RUN` for continuous rhythmic patterns; bind a footswitch/Control Switch between `STOP` and `RUN` so stepping on the switch fires Stage 1 dead on Beat 1; or toggle into `PAUSE` to freeze a sequenced filter/pitch chord right on the current step (and optionally advance step-by-step via `Seq Step`!).
- **INTERDEPENDENCIES:** Directly controls whether `Seqfreq`/`Seqtempo` advances the stage pointer, and interacts closely with `Seq Step` (`CONTROLLERS_SEQ_STEP`), which lets you manually increment stages while `PAUSE`d or running.
- **ENUM VALUES:**
  - `STOP` (ordinal 0):
    - *Technical:* Halts the sequencer clock and **resets** the stage pointer back to Stage 1 (`Seq 1`), outputting Stage 1's resting value until started again.
    - *Functional:* Best for re-synchronizing a rhythmic sequence cleanly onto Beat 1 via a Control Switch or Scene change — every time you switch back to `RUN`, your pattern launches reliably from Step 1!
  - `PAUSE` (ordinal 1):
    - *Technical:* Freezes the sequencer clock **in place on the current stage** without resetting back to Stage 1, holding that stage's exact control value continuously.
    - *Functional:* Ideal for dramatic mid-pattern freezes, sampling a single filter/pitch step mid-groove, or running the sequencer purely as a **manual foot-stepped preset/chords stepper** driven by `Seq Step`!
  - `RUN` (ordinal 2):
    - *Technical:* Advances continuously through stages `1 .. Seqstages` at the rate set by `Seqfreq` or `Seqtempo` and wraps seamlessly back to Stage 1.
    - *Functional:* Standard active playback state for rhythmic slicers, sequenced wahs, and tempo-locked arpeggio patterns.

#### `CONTROLLERS_SEQ_DAMPING` — Label: `"Seq Damping"` (pid=111, cont `[1 .. 1000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper built-in slew/smoothing filter (`1–1000 ms`) applied directly to the Sequencer's stage-to-stage transitions inside the `CONTROLLERS` engine before output to Modifiers. Controls the glide ("portamento"/viscosity) time as the output moves from Stage `k` to Stage `k+1`.
- **FUNCTIONAL:** At `1–5 ms`, step changes are razor-sharp and instant (ideal for pitch-quantized arpeggios, though sharp volume jumps may click slightly). Dial **`8–25 ms`** to cleanly de-click Volume trance gates and resonant Filter slicers while preserving tight percussive snap! Push to **`60–250 ms`** for creamy, slurred analog-synth filter glides and swelling wave-like grooves where steps melt seamlessly into each other; `300–1000 ms` turns a slow sequence into a continuous drifting LFO-like curve.
- **INTERDEPENDENCIES:** Scales relative to step period (`Seqfreq`/`Seqtempo`): if `Seq Damping` exceeds the duration of a single step (e.g., `250 ms` damping on a `125 ms` 16th-note step), the output never finishes reaching each stage's full target percentage, smoothing extremes toward the average. Stacks additively with any individual Modifier's `Damping` setting.

#### `CONTROLLERS_SEQ_STEP` — Label: `"Seq Step"` (pid=127, numeric_enum `[0 .. 1]`)
- **TECHNICAL:** Binary rising-edge manual step-advance trigger (`numeric_enum [0 .. 1]`; `0` = idle/ready, `0 → 1` transition = advance sequencer pointer forward by exactly one stage, wrapping from `Seqstages` back to `Seq 1`). Designed specifically to be driven via a **Modifier** (such as a momentary Control Switch, external footswitch, or Envelope Follower/ADSR!).
- **FUNCTIONAL:** Unlocks one of the coolest hidden workflows on the FM9: set `Seqrun = PAUSE` and attach a momentary footswitch (or **Envelope Follower**!) to `Seq Step` — now **every stomp of your foot or every pick attack** advances the Sequencer by exactly one step! Use it to step through 4–8 filter frequencies, pitch intervals, delay times, or chord voicings in exact sync with rubato live playing without any click track!
- **INTERDEPENDENCIES:** Works most cleanly when `Seqrun = PAUSE` (preventing the free clock from also advancing steps) and respects `Seqstages` wrap-around and `Seq Damping` glide smoothness on every manual step transition.

#### `CONTROLLERS_SEQ1` .. `CONTROLLERS_SEQ32` — Labels: `"Seq 1"` .. `"Seq 32"` (pids `38..69`, cont `[0 .. 100 %]`, linear taper)

**Shared Architecture & Musical Mechanics (`CONTROLLERS_SEQ1` through `CONTROLLERS_SEQ32`):**
- **TECHNICAL:** Each parameter `CONTROLLERS_SEQn` (`n = 1..32`, pids `38..69`) sets the linear output percentage (`0–100 %`) emitted by the Sequencer during **Stage `n`** of the cycle. When the step pointer enters Stage `n`, the Sequencer targets this exact percentage smoothed by `Seq Damping`, then feeds that value into every attached Modifier (where `Min`/`Max` and curve shaping translate `0–100 %` into Hz, dB, semitones, pan, or mix).
- **FUNCTIONAL:** Program alternating extremes (`100 %` / `0 %`) for tight trance-gate volume slicers, terraced midrange stair-steps (`20 %`, `45 %`, `70 %`, `95 %`) for vocal sequenced wah/filter arpeggios, or exact fractional targets for stepped Pitch/Whammy melodies (e.g., `0 %`, `50 %`, `100 %` mapped to `0`, `+7`, `+12` semitones). Note that `50 %` sits dead center (neutral for Pan or bidirectional pitch).
- **INTERDEPENDENCIES:** Stage `n` is actively traversed **only when `Seqstages >= n`** (`CONTROLLERS_SEQSTAGES`). Playback rate is governed by `Seqfreq` or `Seqtempo` while `Seqrun = RUN` (or manually stepped via `Seq Step` while `PAUSE`d), and transitions into/out of Stage `n` are smoothed by `Seq Damping`.

**Explicit Per-Stage Inventory & Rhythmic Slot Roles (`32` controls):**
- **`CONTROLLERS_SEQ1`** (Label: `"Seq 1"`, pid=38, `[0 .. 100 %]`): **Stage 1** — Always active (minimum `Seqstages = 2`). Anchors Beat 1 / downbeat of every cycle and serves as the resting reset value when `Seqrun = STOP`; typically programmed high (`80–100 %`) for accented downbeat slicers or at the root interval for melodic/filter motifs.
- **`CONTROLLERS_SEQ2`** (Label: `"Seq 2"`, pid=39, `[0 .. 100 %]`): **Stage 2** — Always active (`Seqstages >= 2`). Second beat/subdivision; pair as a contrasting trough (`0–25 %`) against `Seq 1` for alternating 2-step tremolo/pan chops or the second step of an ascending filter sequence.
- **`CONTROLLERS_SEQ3`** (Label: `"Seq 3"`, pid=40, `[0 .. 100 %]`): **Stage 3** — Active when `Seqstages >= 3`. Forms the final step of triplet/3-stage polymeters (`Seqstages = 3`) or the off-beat "and" of Beat 1 in 16th-note patterns (`Seqtempo = 1/16`).
- **`CONTROLLERS_SEQ4`** (Label: `"Seq 4"`, pid=41, `[0 .. 100 %]`): **Stage 4** — Active when `Seqstages >= 4`. Completes a 4-stage quarter-bar 16th-note motif or 1-bar quarter-note cycle (`Seqstages = 4`), serving as the turnaround/pick-up leading back into Beat 1 or into Beat 2.
- **`CONTROLLERS_SEQ5`** (Label: `"Seq 5"`, pid=42, `[0 .. 100 %]`): **Stage 5** — Active when `Seqstages >= 5`. Anchors Beat 2 in 16th-note grids (a prime slot for a snare-aligned accent or secondary bright filter peak) or completes an odd 5/16 polymetric cycle (`Seqstages = 5`).
- **`CONTROLLERS_SEQ6`** (Label: `"Seq 6"`, pid=43, `[0 .. 100 %]`): **Stage 6** — Active when `Seqstages >= 6`. Second 16th of Beat 2 (great for muted ghost troughs in trance gates) or final step of a 6-stage compound triplet/6/8 groove (`Seqstages = 6`).
- **`CONTROLLERS_SEQ7`** (Label: `"Seq 7"`, pid=44, `[0 .. 100 %]`): **Stage 7** — Active when `Seqstages >= 7`. Syncopated "and" of Beat 2 in 16th-note patterns, or closing step of a 7-stage progressive odd-meter sequence (`Seqstages = 7`).
- **`CONTROLLERS_SEQ8`** (Label: `"Seq 8"`, pid=45, `[0 .. 100 %]`): **Stage 8** — Active when `Seqstages >= 8`. Closes the canonical **8-stage** half-bar 16th-note / full-bar 8th-note groove (`Seqstages = 8`); ideal for a turnaround pickup dip or dramatic peak launching back into Stage 1 (or bridging into Beat 3 in 16-stage patterns).
- **`CONTROLLERS_SEQ9`** (Label: `"Seq 9"`, pid=46, `[0 .. 100 %]`): **Stage 9** — Active when `Seqstages >= 9`. Anchors **Beat 3** (the midpoint downbeat) in a 16-stage 1-bar 16th-note pattern — set high or shift harmonic center here to give bars a distinct A/B two-half phrasing.
- **`CONTROLLERS_SEQ10`** (Label: `"Seq 10"`, pid=47, `[0 .. 100 %]`): **Stage 10** — Active when `Seqstages >= 10`. Second 16th of Beat 3; commonly dialed low (`0–30 %`) for tight rhythmic breathing after Beat 3's accent or mid-range in rising stepped sweeps.
- **`CONTROLLERS_SEQ11`** (Label: `"Seq 11"`, pid=48, `[0 .. 100 %]`): **Stage 11** — Active when `Seqstages >= 11`. Syncopated "and" of Beat 3 in 16-stage grids — effective for off-beat funk filter stabs or syncopated stereo pan flips.
- **`CONTROLLERS_SEQ12`** (Label: `"Seq 12"`, pid=49, `[0 .. 100 %]`): **Stage 12** — Active when `Seqstages >= 12`. Final 16th of Beat 3, or closing stage of a **12-stage** 12/8 triplet / 3-bar waltz cycle (`Seqstages = 12`).
- **`CONTROLLERS_SEQ13`** (Label: `"Seq 13"`, pid=50, `[0 .. 100 %]`): **Stage 13** — Active when `Seqstages >= 13`. Anchors **Beat 4** in 16-stage 1-bar patterns — prime spot for a backbeat accent or ascending cadence ramp into the bar turnaround.
- **`CONTROLLERS_SEQ14`** (Label: `"Seq 14"`, pid=51, `[0 .. 100 %]`): **Stage 14** — Active when `Seqstages >= 14`. Second 16th of Beat 4; sculpts turnaround momentum (`15–40 %` for tight chops or ascending staircase ramp).
- **`CONTROLLERS_SEQ15`** (Label: `"Seq 15"`, pid=52, `[0 .. 100 %]`): **Stage 15** — Active when `Seqstages >= 15`. Penultimate 16th ("and" of Beat 4) in 16-stage bars — great for a bright anticipatory pop right before the bar line.
- **`CONTROLLERS_SEQ16`** (Label: `"Seq 16"`, pid=53, `[0 .. 100 %]`): **Stage 16** — Active when `Seqstages >= 16`. Closes the standard **16-stage** full-measure 16th-note grid (`Seqstages = 16`); dial low (`0–15 %`) for crisp bar-line separation or peak high for an energizing upbeat fill into Stage 1 (or Bar 2).
- **`CONTROLLERS_SEQ17`** (Label: `"Seq 17"`, pid=54, `[0 .. 100 %]`): **Stage 17** — Active when `Seqstages >= 17`. Launches **Bar 2, Beat 1** in 32-stage 2-bar 16th-note sequences — vary this value relative to `Seq 1` to create genuine 2-measure musical call-and-response phrasing.
- **`CONTROLLERS_SEQ18`** (Label: `"Seq 18"`, pid=55, `[0 .. 100 %]`): **Stage 18** — Active when `Seqstages >= 18`. Bar 2, second 16th of Beat 1; pairs with `Seq 17` for Bar 2 rhythmic contrast or smooth descending contours.
- **`CONTROLLERS_SEQ19`** (Label: `"Seq 19"`, pid=56, `[0 .. 100 %]`): **Stage 19** — Active when `Seqstages >= 19`. Bar 2, off-beat "and" of Beat 1; useful for syncopated filter accents or harmonic variations in the second bar.
- **`CONTROLLERS_SEQ20`** (Label: `"Seq 20"`, pid=57, `[0 .. 100 %]`): **Stage 20** — Active when `Seqstages >= 20`. Bar 2, final 16th of Beat 1, or closing step of a 20-stage 5/4 rhythmic grid (`Seqstages = 20`).
- **`CONTROLLERS_SEQ21`** (Label: `"Seq 21"`, pid=58, `[0 .. 100 %]`): **Stage 21** — Active when `Seqstages >= 21`. Bar 2, **Beat 2** accent slot in 32-stage 2-bar patterns.
- **`CONTROLLERS_SEQ22`** (Label: `"Seq 22"`, pid=59, `[0 .. 100 %]`): **Stage 22** — Active when `Seqstages >= 22`. Bar 2, second 16th of Beat 2; controls rhythmic space or intermediate filter-sweep trajectory.
- **`CONTROLLERS_SEQ23`** (Label: `"Seq 23"`, pid=60, `[0 .. 100 %]`): **Stage 23** — Active when `Seqstages >= 23`. Bar 2, "and" of Beat 2 syncopation slot in extended 2-bar grooves.
- **`CONTROLLERS_SEQ24`** (Label: `"Seq 24"`, pid=61, `[0 .. 100 %]`): **Stage 24** — Active when `Seqstages >= 24`. Bar 2, final 16th of Beat 2, or closing stage of a **24-stage** 2-bar 12/8 triplet / 3-bar 8th-note phrase (`Seqstages = 24`).
- **`CONTROLLERS_SEQ25`** (Label: `"Seq 25"`, pid=62, `[0 .. 100 %]`): **Stage 25** — Active when `Seqstages >= 25`. Bar 2, **Beat 3** midpoint anchor in 32-stage patterns — prime position to launch a dramatic half-bar climax or turnaround variation.
- **`CONTROLLERS_SEQ26`** (Label: `"Seq 26"`, pid=63, `[0 .. 100 %]`): **Stage 26** — Active when `Seqstages >= 26`. Bar 2, second 16th of Beat 3; shapes late-pattern groove tension.
- **`CONTROLLERS_SEQ27`** (Label: `"Seq 27"`, pid=64, `[0 .. 100 %]`): **Stage 27** — Active when `Seqstages >= 27`. Bar 2, "and" of Beat 3; useful for syncopated late-bar filter openings or stereo sweeps.
- **`CONTROLLERS_SEQ28`** (Label: `"Seq 28"`, pid=65, `[0 .. 100 %]`): **Stage 28** — Active when `Seqstages >= 28`. Bar 2, final 16th of Beat 3, or closing step of a 28-stage 7/4 groove (`Seqstages = 28`).
- **`CONTROLLERS_SEQ29`** (Label: `"Seq 29"`, pid=66, `[0 .. 100 %]`): **Stage 29** — Active when `Seqstages >= 29`. Bar 2, **Beat 4** anchor initiating the final turnaround of a 32-stage 2-bar sequence.
- **`CONTROLLERS_SEQ30`** (Label: `"Seq 30"`, pid=67, `[0 .. 100 %]`): **Stage 30** — Active when `Seqstages >= 30`. Bar 2, second 16th of Beat 4; commonly steps upward or drops low to build turnaround anticipation.
- **`CONTROLLERS_SEQ31`** (Label: `"Seq 31"`, pid=68, `[0 .. 100 %]`): **Stage 31** — Active when `Seqstages >= 31`. Penultimate step ("and" of Beat 4, Bar 2) of a full 32-stage sequence — ideal for a penultimate climax accent.
- **`CONTROLLERS_SEQ32`** (Label: `"Seq 32"`, pid=69, `[0 .. 100 %]`): **Stage 32** — Active only at maximum **`Seqstages = 32`**. Final turnaround step wrapping directly back to `Seq 1` at the top of a 2-bar 16th-note (or 4-bar 8th-note) cycle; set low for clean downbeat separation or high for a sweeping upbeat launch into Bar 1.

---

### 3.8 Scene Controllers 1–4 (`32` parameters: pids `72–103`)

**Shared Architecture & Musical Mechanics (`CONTROLLERS_SCENE1_VAL1..8` through `CONTROLLERS_SCENE4_VAL1..8`):**
- **TECHNICAL:** The FM9 provides **4 independent Scene Controllers (`Scene 1` through `Scene 4`)**, each storing 8 individual linear percentage values (`0–100 %`) corresponding 1:1 to **Scenes 1 through 8** (`CONTROLLERS_SCENEc_VALs` = Scene Controller `c`'s output percentage whenever Scene `s` is active; `4 × 8 = 32` parameters, pids `72–103`). When you switch Scenes, each Scene Controller immediately outputs its stored value for the newly selected Scene to every Modifier assigned to `Scene Ctrl 1..4`.
- **FUNCTIONAL:** Scene Controllers are the **single most versatile Scene-automation tool on the FM9**. Rather than burning separate Amp/Delay/Reverb channels (limited to 4 channels `A–D` and subject to channel-switch DSP reconfiguration), attach a single Scene Controller to **multiple parameters simultaneously** across the grid — for example, mapping `Scene Ctrl 1` simultaneously to Amp `Input Drive` (rising across Scenes 1–4) and Amp `Level` (gently compensating downward or boosting for solos), or mapping `Scene Ctrl 2` to Reverb `Mix` + Delay `Feedback` for Dry / Ambient / Swell Scenes on a single Reverb/Delay channel with **100 % gapless audio and zero spillover interruption**!
- **INTERDEPENDENCIES:** Every Modifier bound to `Scene Ctrl 1..4` maintains its own `Min`/`Max`, `Start`/`Mid`/`End` curve, and **`Damping`** (`Attack`/`Release` ms). Adding `30–150 ms` of **Modifier Damping** transforms abrupt Scene jumps into buttery-smooth studio-console parameter glides (zero zipper noise, smooth volume/reverb morphs, or dramatic 500–2000 ms ambient swells triggered simply by changing Scenes!). Remember: a parameter controlled by a Scene Controller Modifier overrides that block's manual knob across all channels where the Modifier's `Channel` scope is active (`All` or specific channel `A–D`).

**Explicit Per-Controller & Per-Scene Inventory (`32` controls):**

#### Scene Controller 1 (`CONTROLLERS_SCENE1_VAL1` .. `CONTROLLERS_SCENE1_VAL8`, pids `72–79`)
*Typical role: Primary Amp Gain / Drive Staging + Compensating Output Level across Scenes 1–8.*
- **`CONTROLLERS_SCENE1_VAL1`** (Label: `"Scene 1 Val 1"`, pid=72, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 1** (commonly set low, e.g., `10–25 %`, for a clean/baseline rhythm foundation).
- **`CONTROLLERS_SCENE1_VAL2`** (Label: `"Scene 1 Val 2"`, pid=73, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 2** (commonly `35–50 %` for edge-of-breakup / blues grit).
- **`CONTROLLERS_SCENE1_VAL3`** (Label: `"Scene 1 Val 3"`, pid=74, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 3** (commonly `65–75 %` for punchy classic rock / chorus crunch).
- **`CONTROLLERS_SCENE1_VAL4`** (Label: `"Scene 1 Val 4"`, pid=75, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 4** (commonly `90–100 %` for saturated singing lead gain).
- **`CONTROLLERS_SCENE1_VAL5`** (Label: `"Scene 1 Val 5"`, pid=76, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 5** (e.g., alternate clean/ambient gain level or dedicated bridge voicing).
- **`CONTROLLERS_SCENE1_VAL6`** (Label: `"Scene 1 Val 6"`, pid=77, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 6** (e.g., boosted solo/harmony drive state or secondary crunch tier).
- **`CONTROLLERS_SCENE1_VAL7`** (Label: `"Scene 1 Val 7"`, pid=78, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 7** (e.g., stripped-back breakdown dynamics or high-headroom swell state).
- **`CONTROLLERS_SCENE1_VAL8`** (Label: `"Scene 1 Val 8"`, pid=79, `[0 .. 100 %]`): Output value of **Scene Controller 1** in **Scene 8** (e.g., finale climax / full-tilt gain or quiet outro state).

#### Scene Controller 2 (`CONTROLLERS_SCENE2_VAL1` .. `CONTROLLERS_SCENE2_VAL8`, pids `80–87`)
*Typical role: Ambience Depth (Delay Mix/Feedback + Reverb Mix/Time) staged cleanly per Scene.*
- **`CONTROLLERS_SCENE2_VAL1`** (Label: `"Scene 2 Val 1"`, pid=80, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 1** (e.g., tight dry rhythm room ambience, `10–20 %`).
- **`CONTROLLERS_SCENE2_VAL2`** (Label: `"Scene 2 Val 2"`, pid=81, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 2** (e.g., subtle slap/plate cushion, `25–35 %`).
- **`CONTROLLERS_SCENE2_VAL3`** (Label: `"Scene 2 Val 3"`, pid=82, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 3** (e.g., wide stereo chorus/arpeggio depth, `45–60 %`).
- **`CONTROLLERS_SCENE2_VAL4`** (Label: `"Scene 2 Val 4"`, pid=83, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 4** (e.g., lush singing lead delay/reverb halo, `65–75 %`).
- **`CONTROLLERS_SCENE2_VAL5`** (Label: `"Scene 2 Val 5"`, pid=84, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 5** (e.g., huge ambient/swell wash, `85–100 %`).
- **`CONTROLLERS_SCENE2_VAL6`** (Label: `"Scene 2 Val 6"`, pid=85, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 6** (e.g., controlled mid-depth bridge ambience).
- **`CONTROLLERS_SCENE2_VAL7`** (Label: `"Scene 2 Val 7"`, pid=86, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 7** (e.g., intimate dry vocal-backing pocket).
- **`CONTROLLERS_SCENE2_VAL8`** (Label: `"Scene 2 Val 8"`, pid=87, `[0 .. 100 %]`): Output value of **Scene Controller 2** in **Scene 8** (e.g., cavernous cinematic outro decay).

#### Scene Controller 3 (`CONTROLLERS_SCENE3_VAL1` .. `CONTROLLERS_SCENE3_VAL8`, pids `88–95`)
*Typical role: Solo Level Boost / Post-EQ Mid Push / Modulation Rate & Depth staging across Scenes.*
- **`CONTROLLERS_SCENE3_VAL1`** (Label: `"Scene 3 Val 1"`, pid=88, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 1** (e.g., unity rhythm level/EQ baseline, `0 %`).
- **`CONTROLLERS_SCENE3_VAL2`** (Label: `"Scene 3 Val 2"`, pid=89, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 2** (e.g., gentle `+1.5 dB` riff push or slow rotary rate, `25 %`).
- **`CONTROLLERS_SCENE3_VAL3`** (Label: `"Scene 3 Val 3"`, pid=90, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 3** (e.g., mid-boosted riff cut or medium modulation depth, `50 %`).
- **`CONTROLLERS_SCENE3_VAL4`** (Label: `"Scene 3 Val 4"`, pid=91, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 4** (e.g., `+3.5 dB` lead cut + 1 kHz mid-bump or fast rotary spin, `100 %`).
- **`CONTROLLERS_SCENE3_VAL5`** (Label: `"Scene 3 Val 5"`, pid=92, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 5** (dedicated per-scene trim for Scene 5).
- **`CONTROLLERS_SCENE3_VAL6`** (Label: `"Scene 3 Val 6"`, pid=93, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 6** (dedicated per-scene trim for Scene 6).
- **`CONTROLLERS_SCENE3_VAL7`** (Label: `"Scene 3 Val 7"`, pid=94, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 7** (dedicated per-scene trim for Scene 7).
- **`CONTROLLERS_SCENE3_VAL8`** (Label: `"Scene 3 Val 8"`, pid=95, `[0 .. 100 %]`): Output value of **Scene Controller 3** in **Scene 8** (dedicated per-scene trim for Scene 8).

#### Scene Controller 4 (`CONTROLLERS_SCENE4_VAL1` .. `CONTROLLERS_SCENE4_VAL8`, pids `96–103`)
*Typical role: Specialty Tone Morphing (Cocked Wah Frequency, Pitch Harmony Key/Mix, LFO Depth, or Parallel Blend) across Scenes.*
- **`CONTROLLERS_SCENE4_VAL1`** (Label: `"Scene 4 Val 1"`, pid=96, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 1** (e.g., neutral/inactive specialty blend, `0 %`).
- **`CONTROLLERS_SCENE4_VAL2`** (Label: `"Scene 4 Val 2"`, pid=97, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 2** (e.g., parked cocked-wah lower vowel frequency or subtle synth layer).
- **`CONTROLLERS_SCENE4_VAL3`** (Label: `"Scene 4 Val 3"`, pid=98, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 3** (e.g., brighter parked wah sweet spot or thicker parallel blend).
- **`CONTROLLERS_SCENE4_VAL4`** (Label: `"Scene 4 Val 4"`, pid=99, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 4** (e.g., lead harmony blend or maximum LFO modulation depth).
- **`CONTROLLERS_SCENE4_VAL5`** (Label: `"Scene 4 Val 5"`, pid=100, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 5** (dedicated specialty morph value for Scene 5).
- **`CONTROLLERS_SCENE4_VAL6`** (Label: `"Scene 4 Val 6"`, pid=101, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 6** (dedicated specialty morph value for Scene 6).
- **`CONTROLLERS_SCENE4_VAL7`** (Label: `"Scene 4 Val 7"`, pid=102, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 7** (dedicated specialty morph value for Scene 7).
- **`CONTROLLERS_SCENE4_VAL8`** (Label: `"Scene 4 Val 8"`, pid=103, `[0 .. 100 %]`): Output value of **Scene Controller 4** in **Scene 8** (dedicated specialty morph value for Scene 8).

---

### 3.9 Pitch Follower (`1` parameter: pid `110`)

The FM9 **Pitch Follower** performs real-time monophonic pitch detection on the selected physical input and maps detected fundamental frequency into a continuous `0–100 %` control signal (low guitar notes near low E2 outputting low percentages; high fretboard notes outputting high percentages). Because all range, slope, inversion, and damping controls live per-destination on the **Modifier** menu (allowing one Pitch Follower to simultaneously *reduce* harsh treble on a Filter while *increasing* Amp Input Drive or Reverb Mix as you climb the neck!), the `CONTROLLERS` block exposes only its clean sidechain source selector:

#### `CONTROLLERS_PITCH_SOURCE` — Label: `"Pitch Source"` (pid=110, enum, 3 options)
- **TECHNICAL:** Sidechain input selector (`INPUT 1`, `INPUT 2`, `INPUT 3`) routing raw, pre-grid physical audio into the monophonic Pitch Follower detector. Tracking pre-grid dry guitar guarantees clean fundamental pitch detection uncorrupted by downstream distortion harmonics, chorus detuning, or reverb trails.
- **FUNCTIONAL:** Leave on **`INPUT 1`** for standard guitar rigs so moving up and down the fretboard cleanly modulates tone — e.g., Leon Todd's acclaimed **low-riff tight / high-solo saturated** trick (attaching `Pitch` to Amp `Input Drive` or `Boost`), **high-fret treble taming** (inverted `Pitch` pulling down a 3.5 kHz high-shelf or filter cutoff above the 12th fret to banish Strat bridge ice-pick!), or **keyboard-tracked stereo panning / filter resonance**! Switch to `INPUT 2` or `INPUT 3` when tracking a separate piezo pickup, secondary guitar, or external monophonic vocal/synth input.
- **INTERDEPENDENCIES:** Feeds every Modifier assigned to `Pitch` across the preset. Always add moderate **Modifier Damping (`30–120 ms`)** on targets driven by `Pitch` so brief chord strums or pick-attack transients (where monophonic pitch tracking momentarily hunts) glide smoothly rather than jittering! Works best on single-note melodies, solos, and clean double-stops rather than dense distorted barre chords.
- **ENUM VALUES:**
  - `INPUT 1` (ordinal 0):
    - *Technical:* Routes raw pre-grid physical Input 1 (main front instrument input) directly to the monophonic Pitch Follower detector.
    - *Functional:* Default and most accurate choice for standard electric guitar rigs, tracking pure clean string fundamentals before any Drive, Fuzz, or Amp harmonics.
  - `INPUT 2` (ordinal 1):
    - *Technical:* Routes raw physical Input 2 (rear auxiliary stereo/mono input) to the Pitch Follower detector.
    - *Functional:* Ideal when feeding a dedicated piezo/acoustic pickup, second instrument, or clean parallel DI tap into Input 2 for glitch-free pitch tracking.
  - `INPUT 3` (ordinal 2):
    - *Technical:* Routes raw physical Input 3 (rear stereo/mono auxiliary/return input) to the Pitch Follower detector.
    - *Functional:* Useful in 4-Cable Method (4CM), outboard loop, or multi-instrument FM9 setups where a dedicated third dry audio source or external synth/vocal drives pitch-tracked parameter modulation.

---

### 3.10 Manual Controllers 1–5 (`5` parameters: pids `112–116`)

**Shared Architecture & Musical Mechanics (`CONTROLLERS_MANUAL1` through `CONTROLLERS_MANUAL5`):**
- **TECHNICAL:** Five independent, static virtual control knobs (`0–100 %`, linear taper, pids `112–116`) stored inside the preset's `CONTROLLERS` block and selectable as **Modifier Sources (`Manual 1` .. `Manual 5`)** on any modifier-capable parameter across the FM9 grid. Unlike LFOs, Envelopes, or ADSRs, Manual Controllers emit a steady user-defined percentage until manually turned on the front panel, in FM9-Edit, or via an FM9 **Perform Page** (Global or Per-Preset Perform knobs!).
- **FUNCTIONAL:** Manual Controllers shine in three power-user workflows:
  1. **Multi-Block "Super-Knob" Macros:** Bind `Manual 1` simultaneously to Reverb `Mix`, Delay `Mix`, and Plex `Mix` (each with its own custom `Min`/`Max` on its Modifier), then drag `Manual 1` onto your FM9 **Perform Page** — now turning one physical quick-control knob on stage smoothly scales your entire ambient wet rig proportionally!
  2. **Rig Calibration / Room Adaptation:** Map `Manual 2` to simultaneously trim Amp `Bass`, Cab `Low Cut`, and PEQ low-shelf for instant "Room Boominess" adaptation on unfamiliar stages without editing three separate blocks.
  3. **Expression-Pedal-Free Modifier Testing:** Temporarily assign a Modifier to `Manual 1` while building a Wah, Whammy, or morph curve at your desk in FM9-Edit without connecting a physical expression pedal.
- **INTERDEPENDENCIES:** Scales each target parameter independently through that destination's Modifier curve (`Min`/`Max`/`Start`/`Mid`/`End`/`Damping`). Saved per-preset (does not automatically vary per Scene like `Scene Controllers 1–4`, which makes Manual Controllers ideal for *preset-wide* live stage tweaks that persist identically across all 8 Scenes!).

- **`CONTROLLERS_MANUAL1`** (Label: `"Manual 1"`, pid=112, cont `[0 .. 100 %]`, linear taper): **Manual Controller 1** — Primary preset macro knob (e.g., global "Wet Ambience" macro ganging Delay, Reverb, and Plex mixes onto Perform Knob 1).
- **`CONTROLLERS_MANUAL2`** (Label: `"Manual 2"`, pid=113, cont `[0 .. 100 %]`, linear taper): **Manual Controller 2** — Secondary preset macro knob (e.g., "Stage Brightness / Warmth" macro ganging Amp Presence, High Cut, and PEQ shelf across all Scenes).
- **`CONTROLLERS_MANUAL3`** (Label: `"Manual 3"`, pid=114, cont `[0 .. 100 %]`, linear taper): **Manual Controller 3** — Third preset macro knob (e.g., "Modulation Intensity" macro scaling Chorus, Phaser, and Tremolo depths simultaneously).
- **`CONTROLLERS_MANUAL4`** (Label: `"Manual 4"`, pid=115, cont `[0 .. 100 %]`, linear taper): **Manual Controller 4** — Fourth preset macro knob (e.g., "Gain / Compression Feel" macro pairing Drive level and Compressor mix for adapting a preset quickly between single-coil and humbucker guitars).
- **`CONTROLLERS_MANUAL5`** (Label: `"Manual 5"`, pid=116, cont `[0 .. 100 %]`, linear taper): **Manual Controller 5** — Fifth preset macro knob (e.g., auxiliary "Dry/Wet Output Balance", parked filter frequency, or desk-editing calibration knob).

---

## 4. Interactions Summary

| Interaction Axis | Involved Symbols | Engineering Behavior & Practical Rule |
|---|---|---|
| **Tempo Sync Override** | `LFO1TEMPO` → `LFO1FREQ`; `LFO2TEMPO` → `LFO2FREQ`; `SEQTEMPO` → `SEQFREQ`; `TEMPO` × `TEMPOTOUSE` | Setting any `*TEMPO` parameter to anything other than `NONE` completely overrides its free-running `*FREQ` (`Hz`) knob and locks period to `CONTROLLERS_TEMPO`. `TEMPOTOUSE = PRESET` enforces the saved BPM on preset load; `GLOBAL` inherits continuous tapped/MIDI-Clock BPM across presets. |
| **Dual-Phase Stereo LFOs (`A` vs `B`)** | `LFO1PHASE` (`LFO 1A`/`1B`), `LFO2PHASE` (`LFO 2A`/`2B`), `LFO1/2TYPE` | `Phase` (`0–180°`) offsets the `B` output relative to `A` (`90°` quadrature circular swirl; `180°` counter-phase stereo ping-pong). Has zero effect when `TYPE = RANDOM`. |
| **LFO Shaping & De-Clicking Chain** | `LFO1/2TYPE` → `LFO1/2DUTY` & `LFO1/2BETA` → `LFO1/2QUANTIZE` → `LFO1/2HICUT` → `LFO1/2DEPTH` | `BETA` shapes `ASTABLE` (and continuous waves); `DUTY` skews pulse width/symmetry; `QUANTIZE` terraces output into `2–32` steps; `HICUT` (`0.5–50 Hz`) rounds sharp step/square corners *after* quantization to eliminate clicks — keep `HICUT` above the LFO's cycle rate unless intentional amplitude smoothing is desired. |
| **Controller Cross-Modulation** | Any Controller → `LFO1/2FREQ`, `LFO1/2DEPTH`, `LFO1/2RUN`, `SEQRUN`, `SEQ_STEP` | Controllers can modulate *other* Controllers! Drive `Lfo1depth` with `Envelope` for dynamic vibrato, `Lfo1freq` with `LFO 2A` for modular wobble, `Lfo1run`/`Seqrun` with a Control Switch to sync Beat 1 starts, or `Seq Step` with `Envelope`/`CS` for play-triggered manual stepping. |
| **ADSR Timed vs Held Sustain** | `ADSR1/2MODE` × `ADSR1/2SUSTAIN` (`ms`) × `ADSR1/2LEVEL` (`%`) × `ADSR1/2THRESH` × `ADSR1/2RETRIG` | In `ONCE` and `LOOP`, `Sustain` (`ms`) sets the exact timed hold duration at `Level` (`%`). In `SUST`, the timed `Sustain` (`ms`) is ignored and the envelope holds at `Level` indefinitely while `Source` stays above `Thresh`. When `Level = 100 %`, `Decay` produces no drop. |
| **Envelope Sidechain Calibration** | `ENVSOURCE` → `ENVLOWCUT`/`ENVHIGHCUT` → `ENVSENS` → `ENVGAIN` → `ENVATTACK`/`ENVRELEASE` → `ENV_GAINMONITOR` | Sidechain filters sculpt *only* what the detector hears (never the audio signal). Raising `ENVLOWCUT` (`100–250 Hz`) removes bass ripple and prevents low-E over-triggering; watch `ENV_GAINMONITOR` (`0..1`) to set `ENVSENS` just above idle noise and `ENVGAIN` so hard picks peak cleanly at `1.0`. |
| **Sequencer Transport & Smoothing** | `SEQRUN` (`STOP`/`PAUSE`/`RUN`) × `SEQ_STEP` × `SEQSTAGES` × `SEQ_DAMPING` | `STOP` resets pointer to Stage 1; `PAUSE` freezes mid-pattern and enables clean step-by-step manual advance via `SEQ_STEP` (`0 → 1`). Keep `SEQ_DAMPING` at `8–25 ms` to de-click rhythmic gates without losing punch; longer values (`80–250 ms`) blur steps into smooth glides. |
| **Scene Controllers vs Channels vs CS vs Manual** | `SCENE1..4_VAL1..8` vs Channels `A–D` vs `CS 1–6` (`CS Per Scene`) vs `MANUAL1..5` | Use **Scene Controllers** for smooth, gapless multi-value continuous morphing across all 8 Scenes (add `30–150 ms` Modifier Damping); use **Channels** to swap amp models/topologies; use **Control Switches** for binary on/off boosts/toggles (or `LAST` sticky states across Scenes); use **Manual 1–5** for preset-wide Perform-page macro knobs that stay consistent across every Scene. |
| **Pitch Follower Damping & Clean Tracking** | `PITCH_SOURCE` (`INPUT 1/2/3`) → Target Modifier (`Min`/`Max`/`Damping`) | Always feed a clean, pre-distortion physical input (`INPUT 1` default) and set **`30–120 ms` Modifier Damping** on targets so transient pick noise and accidental chord strums never cause jittery jumps. |

---

## 5. Recipes

### Recipe 1: Touch-Sensitive Mu-Tron III Funk Auto-Wah (Envelope Follower → Wah/Filter)
- **Settings:**
  - `Envsource = INPUT 1`
  - `Envlowcut = 140 Hz`
  - `Envhighcut = 4200 Hz`
  - `Envsens = -42.0 dB`
  - `Envgain = 2.40`
  - `Envattack = 12 ms`
  - `Envrelease = 175 ms`
  - *Target Modifier (`Filter 1` Bandpass `Frequency`, `Q = 4.5` — or `Wah 1` `Control`):* `Source = Envelope`, `Min = 280 Hz`, `Max = 2100 Hz`, `Mid = 55 %`, `Damping = 5 ms`
- **Why it works:** Filtering the sidechain between `140 Hz` and `4200 Hz` stops palm-muted low-E thumps and pick scrape from misfiring the detector, while a crisp `12 ms` Attack and `175 ms` Release translate funk ghost notes into dark low-mid vowels and accented pops into vocal upper-mid quack completely hands-free.

### Recipe 2: Dynamic Delay Ducking & Automatic Tail Bloom (Inverted Envelope Follower → Delay Mix)
- **Settings:**
  - `Envsource = INPUT 1`
  - `Envlowcut = 120 Hz`
  - `Envhighcut = 3000 Hz`
  - `Envsens = -48.0 dB`
  - `Envgain = 1.90`
  - `Envattack = 18 ms`
  - `Envrelease = 480 ms`
  - *Target Modifier (`Delay 1` `Input Gain` or `Mix` on parallel wet-only row):* `Source = Envelope`, `Start = 100 %`, `End = 0 %` (inverted slope), `Min = 10 %`, `Max = 38 %`, `Damping = 15 ms`
- **Why it works:** Inverting the Modifier (`Start = 100 % → End = 0 %`) tucks delay repeats cleanly down to `10 %` while you pick fast lead runs so every note stays razor-articulate, and the generous `480 ms` `Envrelease` lets lush `38 %` echoes bloom organically into the space the moment you pause or sustain a final bend.

### Recipe 3: Dual-Phase Stereo Counter-Sweeping Filter & Auto-Pan (LFO 1A / 1B at `180 deg`)
- **Settings:**
  - `Tempo = 112`
  - `Tempotouse = PRESET`
  - `Lfo1type = SINE`
  - `Lfo1tempo = 1/2`
  - `Lfo1depth = 100 %`
  - `Lfo1duty = 50 %`
  - `Lfo1phase = 180 deg`
  - `Lfo1beta = 50.0 %`
  - `Lfo1quantize = OFF`
  - `Lfo1hicut = 20.0 Hz`
  - `Lfo1run = RUN`
  - *Target Modifiers (Dual Parallel Filters panned Hard L / Hard R):* `Filter 1 Frequency` (`Source = LFO 1A`, `Min = 350 Hz`, `Max = 2800 Hz`) + `Filter 2 Frequency` (`Source = LFO 1B`, `Min = 350 Hz`, `Max = 2800 Hz`)
- **Why it works:** Setting `Lfo1phase = 180 deg` puts `LFO 1B` in exact opposition to `LFO 1A`, so as the Left speaker opens brightly to `2.8 kHz`, the Right speaker closes warmly to `350 Hz` in lockstep with song tempo — creating an enveloping, hypnotic stereo ping-pong sweep that stays dead-centered in overall perceived brightness.

### Recipe 4: Single-Channel 4-Stage Amp Gain & Level Morphing Across Scenes (Scene Controller 1)
- **Settings:**
  - `Scene 1 Val 1 = 15 %` (Scene 1: Sparkling Clean)
  - `Scene 1 Val 2 = 40 %` (Scene 2: Edge of Breakup)
  - `Scene 1 Val 3 = 70 %` (Scene 3: Classic Rock Crunch)
  - `Scene 1 Val 4 = 100 %` (Scene 4: Singing Lead)
  - *Target Modifier 1 (`Amp 1` `Input Drive`):* `Source = Scene Ctrl 1`, `Min = 1.80`, `Max = 7.50`, `Damping = 40 ms`
  - *Target Modifier 2 (`Amp 1` `Level`):* `Source = Scene Ctrl 1`, `Min = -9.5 dB`, `Max = -12.0 dB` (or subtle `+2.5 dB` mid-hump at `End` for solo cut), `Damping = 40 ms`
- **Why it works:** One Amp channel smoothly covers Clean through Saturated Lead across Scenes 1–4 with zero channel-switching audio gap, zero spillover interruption, and `40 ms` Modifier Damping gliding Drive and compensating Output Level seamlessly like an invisible studio engineer turning both knobs together.

### Recipe 5: Tempo-Synced 8-Step Trance Filter Slicer (32-Step Sequencer)
- **Settings:**
  - `Tempo = 124`
  - `Tempotouse = PRESET`
  - `Seqtempo = 1/16`
  - `Seqstages = 8`
  - `Seqrun = RUN`
  - `Seq Damping = 14 ms`
  - `Seq 1 = 100 %`
  - `Seq 2 = 15 %`
  - `Seq 3 = 70 %`
  - `Seq 4 = 10 %`
  - `Seq 5 = 90 %`
  - `Seq 6 = 25 %`
  - `Seq 7 = 80 %`
  - `Seq 8 = 10 %`
  - *Target Modifier (`Filter 1` Lowpass `Frequency`, `Q = 3.2`):* `Source = Sequencer`, `Min = 320 Hz`, `Max = 4500 Hz`
- **Why it works:** Alternating high accents (`100/70/90/80 %`) against tight troughs (`15/10/25/10 %`) synced to `1/16` notes carves sustained power chords into a pumping modern synth-rock pulse, while `Seq Damping = 14 ms` strips away digital edge clicks without dulling the tight 16th-note attack. (Bonus: attach a latching Control Switch to `Seqrun` toggling `STOP ↔ RUN` so every launch snaps dead onto `Seq 1` on Beat 1!)

### Recipe 6: Fretboard Pitch-Follower High-Fret Treble Tamer & Singing Lead Boost (Leon Todd Style)
- **Settings:**
  - `Pitch Source = INPUT 1`
  - *Target Modifier 1 (`Amp 1` `Input Drive` or `Input Boost` level):* `Source = Pitch`, `Min = 4.20`, `Max = 6.80`, `Mid = 40 %`, `Damping = 65 ms`
  - *Target Modifier 2 (`PEQ 1` Band 5 High-Shelf `Gain` at `3500 Hz`):* `Source = Pitch`, `Start = 100 %`, `End = 0 %` (inverted), `Min = -3.5 dB`, `Max = 0.0 dB`, `Damping = 75 ms`
- **Why it works:** Tracking raw `INPUT 1` fundamentals keeps low-string palm-muted riffs tight, clear, and sparkling (`Drive = 4.2`, flat `3.5 kHz` shelf), then automatically ramps up juicy singing sustain (`Drive = 6.8`) while gently rolling back `-3.5 dB` of upper-register ice-pick brightness whenever your solo climbs past the 12th fret — with `65–75 ms` Damping preventing any pitch-hunt twitching.

### Recipe 7: Hands-Free Violin Auto-Swell & Layered Filter Bloom (Dual ADSR 1 + ADSR 2)
- **Settings:**
  - `Adsr1source = INPUT 1`, `Adsr1mode = SUST`, `Adsr1retrig = ON`, `Adsr 1 Type = EXPONENTIAL`, `Adsr1thresh = -46.0 dB`, `Adsr1attack = 450 ms`, `Adsr1decay = 200 ms`, `Adsr1level = 100 %`, `Adsr1release = 650 ms`
  - `Adsr2source = INPUT 1`, `Adsr2mode = SUST`, `Adsr2retrig = OFF`, `Adsr 2 Type = EXPONENTIAL`, `Adsr2thresh = -44.0 dB`, `Adsr2attack = 1600 ms`, `Adsr2decay = 500 ms`, `Adsr2level = 100 %`, `Adsr2release = 1200 ms`
  - *Target Modifiers:* `Vol/Pan 1` `Volume` (`Source = ADSR 1`, `Min = 0.0`, `Max = 10.0`) + `Filter 1` Lowpass `Frequency` (`Source = ADSR 2`, `Min = 650 Hz`, `Max = 5500 Hz`)
- **Why it works:** `ADSR 1` (`EXPONENTIAL`, `SUST`, `Retrig = ON`) erases pick attack on every struck note like an ultra-clean Boss Slow Gear volume swell, while `ADSR 2` (`Retrig = OFF`, `1600 ms` Attack) simultaneously opens a slow orchestral filter bloom over the entire sustained chord progression without resetting between individual arpeggio notes!

### Recipe 8: Vintage Analog Astable Quantized Stepper + Perform-Page Ambience Macro (LFO 2 + Manual 1)
- **Settings:**
  - `Lfo2type = ASTABLE`, `Lfo2tempo = 1/8`, `Lfo2depth = 100 %`, `Lfo2beta = 72.0 %`, `Lfo2quantize = 6`, `Lfo2hicut = 14.0 Hz`, `Lfo2phase = 90 deg`, `Lfo2run = RUN`
  - `Manual 1 = 35.0 %` (assigned to FM9 Perform Page Knob 1)
  - *Target Modifiers:* `Filter 1 Frequency` (`Source = LFO 2A`) + `Vol/Pan 1 Pan` (`Source = LFO 2B`) for a chewy, click-free 6-step analog quadrature pulse; AND `Reverb 1 Mix` (`Min = 8 %`, `Max = 45 %`), `Delay 1 Mix` (`Min = 5 %`, `Max = 35 %`), and `Plex 1 Mix` (`Min = 0 %`, `Max = 30 %`) all bound to `Source = Manual 1`
- **Why it works:** Combining FW 13.00's `ASTABLE` + `Lfo2beta = 72 %` + `Lfo2quantize = 6` + `Lfo2hicut = 14 Hz` yields a musical, de-clicked analog stepped filter-and-pan groove without occupying the 32-step Sequencer, while `Manual 1` turns a single front-panel Perform knob into a global "Wetness Super-Knob" scaling three ambient blocks proportionally across all 8 Scenes!

---

## 6. Source Discrepancies

- **`CONTROLLERS_LFO1BETA` / `CONTROLLERS_LFO2BETA` UI Naming:** The authoritative FW 13.00 catalog retains the legacy symbol names `LFO1BETA` / `LFO2BETA` (labels `Lfo1beta` / `Lfo2beta`, `[0.1 .. 99.9 %]`), originally introduced as *Astable Beta* for the `ASTABLE` waveform. Later Axe-Fx III / FM9 firmware UI revisions generalized and labeled this knob **Shape** across continuous LFO waveforms (excluding `SQUARE` and `RANDOM`).
- **`CONTROLLERS_ENVSENS` UI Naming:** Exposed in the FW 13.00 catalog as `CONTROLLERS_ENVSENS` (`Envsens`, `[-80 .. 20 dB]`), while FM9 hardware and FM9-Edit display it as **Threshold** on the Envelope Follower page.
- **`CONTROLLERS_ENV_GAINMONITOR` Is a Readout (`kind=240`):** Exposed in the FW 13.00 catalog as `cont [0 .. 1]` with `kind=240` (matching other live readouts such as `TENTAP_TIME1M..10M`), driving the live Envelope Follower output meter on hardware/FM9-Edit rather than acting as a writable user knob.
- **`CONTROLLERS_ADSR1SUSTAIN` (`ms`) vs `CONTROLLERS_ADSR1LEVEL` (`%`):** Generic synthesizer guides describe Sustain solely as a percentage level; on the FM9 FW 13.00 `CONTROLLERS` engine, `ADSR1/2SUSTAIN` is explicitly a **timed duration (`[1 .. 10000 ms]`)** used in `ONCE` and `LOOP` modes, while `ADSR1/2LEVEL` (`[0 .. 100 %]`) sets the Sustain plateau amplitude.
- **`CONTROLLERS_TEMPO` Minimum (`24` vs `20` BPM):** Some older owner's manual excerpts quote a `20–250` BPM range; the authoritative FW 13.00 FM9 catalog specifies `24 .. 250` BPM.
- **32-Step Sequencer & 5 Manual Controllers:** Legacy Axe-Fx II / early-manual references sometimes cite 16 sequencer stages or 4 Manual controllers; FW 13.00 FM9 provides **`2 .. 32` stages** (`SEQ1..SEQ32`, plus `SEQ_DAMPING`, `SEQ_STEP`, and `STOP/PAUSE/RUN`) and **5 Manual Controllers** (`MANUAL1..MANUAL5`).
- **Companion Subsystems Outside the 126-Parameter `CONTROLLERS` Block:** `Control Switches (CS 1–6)` / `CS Per Scene`, `Metronome` output/level controls, `External Controllers 1–16`, `Scene MIDI`, and per-destination `Modifier` curves (`Min`/`Max`/`Start`/`Mid`/`End`/`Damping`/`Auto-Engage`, including Pitch Follower range mapping) live in separate FM9 system/per-preset/modifier menus and are intentionally not duplicated inside the 126-parameter `CONTROLLERS` block inventory.

---

## 7. Sources

- **Tier 1:**
  - Fractal Audio FM9 Owner's Manual (Controllers Menu, Modifiers, LFO 1/2, ADSR 1/2, Envelope Follower, Pitch Follower, 32-Step Sequencer, Scene Controllers 1–4, Manual Controllers, Tempo, Metronome, Control Switches & CS Per Scene) — `https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf`
  - Fractal Audio Axe-Fx III Owner's Manual (Shared Third-Gen Controllers Architecture, Firmware Updates: Astable/Beta/Shape LFO, LFO High Cut, ADSR Exponential/Linear, Sequencer Pause/Step/Damping) — `https://www.fractalaudio.com/downloads/manuals/axe-fx-3/Axe-Fx-III-Owners-Manual.pdf`
  - Fractal Audio Blocks Guide (Shared LFO Waveform Reference, Tempo Subdivisions, and Modifier Interactions across Effects Blocks) — `https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf`
  - Fractal Audio Wiki — *Controllers and Modifiers* (`LFO`, `ADSR`, `Envelope`, `Pitch`, `Sequencer`, `Scene Controllers`, `Manual`, `Control Switches`, `Tempo`, and `Modifier` parameter math) — `https://wiki.fractalaudio.com/wiki/index.php?title=Controllers_and_modifiers`
  - Fractal Audio Footswitch Functions Guide (`Control Switches`, `CS Per Scene`, `Tap Tempo`, and `Perform` pages) — `https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Footswitch-Functions-Guide.pdf`
- **Tier 2:**
  - Fractal Audio Forum — Cliff Chase release notes & technical deep dives on `ASTABLE` op-amp multivibrator LFO / `Beta`→`Shape`, `LFO High Cut`, `ADSR` Exponential/Linear curves, and `Sequencer` `PAUSE`/`Step`/`Damping`; Leon Todd, Cooper Carter, Simeon, and Yek tutorials on Scene Controller amp staging, Pitch Follower lead/EQ tricks, Envelope Follower auto-wah/ducking, and Manual Controller Perform-page macros — `https://forum.fractalaudio.com/`
- **Tier 3:**
  - General Analog/DSP Synthesis References — RC Exponential vs. Linear ADSR envelopes, op-amp astable multivibrator oscillators, sidechain-filtered envelope followers, and step-sequencer slew limiting (damping).
