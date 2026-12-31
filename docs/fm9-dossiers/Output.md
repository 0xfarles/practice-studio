# FM9 Block Dossier: Output (`OUTPUT`) — Firmware 13.00

- **Block Family:** `OUTPUT` (`Output`, Grid label `Out`, Max instances: `3` — `Out 1`, `Out 2`, `Out 3`; effect IDs `42, 43, 44`; 4 channels `A–D` per instance)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `0` subtypes, `22` controllable parameters excluding hidden/bypass/scene-ignore utilities)
- **Block Type:** Terminal hardware output interface, zero-extra-CPU 6-row stereo grid mixer, master output trim/balance stage, and 8-slot per-scene level trim (Bypass Mode permanently locked to `MUTE`)

---

## 1. Overview

The Fractal Audio FM9 **Output** block (`Out 1`, `Out 2`, `Out 3`) is the mandatory bridge between the FM9's 14×6 stereo DSP grid and the physical analog jacks, headphones, S/PDIF digital bus, and USB audio streams. Every audible preset requires at least one Output block (typically `Out 1`), yet the block is far more than a passive exit jack: each instance embeds a **6-row stereo mixer** (`Level 1`–`Level 6` and `Pan 1`–`Pan 6`) wired 1:1 to grid Rows 1–6, a **master output trim and stereo balance stage** (`Level` and `Balance`), and **8 independent per-scene level trims** (`Scene 1`–`Scene 8`, `-20` to `+20 dB`).

Because Output blocks can be placed in **any column (1–14)** on the grid — not just column 14 — and each instance features **four channels (A–D)** alongside permanently locked **`MUTE`** bypass behavior, the Output family unlocks major live and studio architectures without burning CPU on auxiliary Mixer or Volume blocks:
- **Zero-CPU Parallel Row Mixing:** Route dry core guitar, parallel 100%-wet Delays/Reverbs, dual amps, or an acoustic piezo lane onto separate grid rows directly into `Out 1` and balance/pan them with `Level 1`–`Level 6` and `Pan 1`–`Pan 6`.
- **Instant Tone-Transparent Scene Balancing:** Dial `+3.0` to `+4.0 dB` solo boosts or clean/rhythm level trims via `Scene 1`–`Scene 8` without altering Amp gain structure, power-amp saturation, or post-Amp effect thresholds.
- **Multi-Destination Rig Splitting (`Out 1` / `Out 2` / `Out 3`):** Send a full Cab-IR stereo mix to FOH via `Out 1` while tapping a pre-Cab feed to `Out 2` or `Out 3` for a real stage power amp and guitar cabinet — each with its own independent per-scene boosts, physical front-panel level knob, and Global Output EQ.

### FM9 Three-Output Hardware & Global Post-Block Architecture

| Instance | Physical Rear-Panel Jacks | Digital / USB Routing | Hardware Level & Typical Role |
| :--- | :--- | :--- | :--- |
| **`Out 1`** (`effectId=42`) | **(2) Balanced XLR-Male** (with Ground Lift) + **(2) 1/4" Humbuster™** jacks (identical simultaneous signal) + **1/4" Stereo Headphones** jack | Primary feed to **USB Channels 1/2** (stereo wet DAW track); selectable source for **48 kHz S/PDIF Out** | Front-panel **`OUT 1`** rotary knob. Main mix-ready stereo/mono feed (Amp + Cab IR + post-FX) to FOH PA, studio monitors, FRFR speakers, or headphones. |
| **`Out 2`** (`effectId=43`) | **(2) Balanced XLR-Male** jacks (with Ground Lift; selectable `-10 dBV` / `+4 dBu` nominal level in `Setup > I/O > Audio`) | Feeds **USB Channels 3/4**; selectable source for **S/PDIF Out** | Front-panel **`OUT 2`** rotary knob. Secondary stereo FOH/monitor/IEM feed or pre-Cab stage split. Supports global **`Out 2 Copy Out 1`** mirroring (automatically overridden whenever an `Out 2` block exists on the grid). |
| **`Out 3`** (`effectId=44`) | **(2) 1/4" Humbuster™** jacks (actively cancels ground-loop hum with TRS-to-TS Humbuster cables into unbalanced gear) | Analog loop / auxiliary send (independent of USB 1/2 main mix) | Front-panel **`OUT 3`** rotary knob — achieves **true unity gain when turned fully clockwise (`100 %`)**. Optimized for 4-Cable Method (4CM), tube amp FX loop sends, outboard pedals, or feeding a real power amp + guitar cab. Pair with `Setup > I/O > Audio > Output 3 Boost/Pad` raised just below clip LED for lowest noise floor. |

**Post-Block Global Signal Path:** Audio leaving an Output block subsequently passes through:
1. **Global Output EQ** (`Setup > Global Settings > Out 1 / Out 2 / Out 3 EQ` — Graphic, Parametric, or Off, plus master level) for venue/speaker compensation across all presets (applies to analog outputs and headphones; raw USB/digital recording paths remain isolated from room EQ).
2. **Global I/O Audio Configuration** (`Setup > I/O > Audio` — `Output Mode`: `Stereo`, `Sum L+R`, or `Copy L->R`; `Phase` invert; nominal `-10 dBV`/`+4 dBu` or `Boost/Pad`).
3. **Physical Top-Panel Knobs (`OUT 1`, `OUT 2`, `OUT 3`)** controlling analog output attenuation directly at the hardware stage.

---

## 2. Sub-types

The `OUTPUT` block family has **no sub-types** (`subtypes = 0` in the FW 13.00 catalog). Functional differences between `Out 1`, `Out 2`, and `Out 3` are hardware-instance and global I/O routing distinctions (detailed in §1 above) rather than DSP model sub-types; all three instances expose the exact same 22 FW 13.00 DSP parameters.

---

## 3. Parameters

All **22** controllable FW 13.00 parameters from the authoritative hardware catalog:

### Shared Mechanics: 6-Row Input Mixer (`OUTPUT_LEVEL1` .. `OUTPUT_LEVEL6`)

All six row-level parameters (`pid=0..5`, `-20 .. +20 dB`, linear taper, `0.04 dB` step, default `0.0 dB`) share identical DSP behavior while mapping **1:1 to horizontal grid Rows 1 through 6**:
- **Connection Mapping Rule:** `Level N` scales only the audio arriving **directly into the Output block's input from grid Row `N`** — regardless of which row the Output block itself occupies. For example, if `Out 1` sits on Row 2 and cables enter it from Row 1, Row 2, and Row 3, then `Level 1`, `Level 2`, and `Level 3` independently trim those three streams. If Row 2 merges into Row 1 *upstream* of `Out 1`, only Row 1 enters `Out 1` and `Level 2` has no effect. Unconnected rows pass silence regardless of fader position.
- **No Full Mute at Minimum (`-20 dB` Floor):** Unlike main `Level` (`-80 dB`), row levels bottom out at **`-20 dB`** (heavy attenuation, NOT infinite silence). To completely mute a single row while keeping other rows audible, bypass a block on that row with `Bypass Mode = MUTE`/`MUTE OUT`, or place a `Mixer`, `Multiplexer`, or `VolPan` block upstream.
- **Gain Staging & Summation:** All six row gains sum cleanly in 32-bit/64-bit floating point before entering `OUTPUT_LEVEL` and `OUTPUT_SCENE1..8`. Summing multiple hot parallel rows (such as two full-volume Amp/Cab rows) raises composite output by up to `+3 dB` (uncorrelated) to `+6 dB` (correlated), so trim row levels or main `Level` to hold the Preset Leveling VU meter near `0 dB`.
- **Channels & Modifiers:** Row levels are stored independently across Output block **Channels A–D** and accept Fractal **Modifiers** (Expression Pedals, Scene Controllers, LFOs) for real-time parallel wet/dry blending or acoustic/electric crossfading.

#### `OUTPUT_LEVEL1` — Label: `"Level 1"` (pid=0, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-taper input gain fader (`-20.0` to `+20.0 dB`, default `0.0 dB`) governing the stereo signal arriving directly into the Output block from **Grid Row 1** prior to the main summation bus.
- **FUNCTIONAL:** In standard top-row or parallel layouts where Row 1 carries a primary dry path, secondary amp, or top wet branch, leave at `0.0 dB` for unity pass-through or cut to `-6` to `-14 dB` when Row 1 hosts a 100%-wet parallel effect return. Note that `-20 dB` attenuates deeply rather than muting completely.
- **INTERDEPENDENCIES:** Paired with `Pan 1` (`OUTPUT_PAN1`) on Grid Row 1. Sums with `Level 2`–`Level 6` into main `Level` (`OUTPUT_LEVEL`) and active `Scene 1`–`Scene 8` (`OUTPUT_SCENE1..8`). Only active when a grid connection enters the Output block directly from Row 1.

#### `OUTPUT_LEVEL2` — Label: `"Level 2"` (pid=1, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-taper input gain fader (`-20.0` to `+20.0 dB`, default `0.0 dB`) governing the stereo signal arriving directly into the Output block from **Grid Row 2** prior to the main summation bus.
- **FUNCTIONAL:** Because most Fractal factory and user presets place the primary `In 1 -> Amp -> Cab -> Out 1` signal chain on **Row 2** (or Row 3), `Level 2` is typically kept at `0.0 dB` as the dry core reference, or trimmed `-2` to `-3 dB` when summing with a second parallel amp row to maintain unity output on the VU meter.
- **INTERDEPENDENCIES:** Paired with `Pan 2` (`OUTPUT_PAN2`) on Grid Row 2. Sums with all other connected rows into main `Level` (`OUTPUT_LEVEL`) and `Scene 1`–`Scene 8`. Inactive if Row 2 does not connect directly into the Output block (or merges into another row upstream).

#### `OUTPUT_LEVEL3` — Label: `"Level 3"` (pid=2, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-taper input gain fader (`-20.0` to `+20.0 dB`, default `0.0 dB`) governing the stereo signal arriving directly into the Output block from **Grid Row 3** prior to the main summation bus.
- **FUNCTIONAL:** Commonly serves either as the main center-row signal path (`0.0 dB`) or as the first dedicated parallel wet-effect lane (e.g., 100%-wet stereo Delay or Reverb below a Row 2 dry path), where `-12.0` to `-6.0 dB` blends lush ambiance cleanly without muddying dry articulation.
- **INTERDEPENDENCIES:** Paired with `Pan 3` (`OUTPUT_PAN3`) on Grid Row 3. Upstream parallel time-FX blocks on Row 3 should use `Mix = 100 %` (or `Kill Dry = ON`) and `Bypass Mode = MUTE FX IN`/`MUTE IN` so `Level 3` acts as a pure wet-return fader without dry doubling. Sums into `OUTPUT_LEVEL` and `OUTPUT_SCENE1..8`.

#### `OUTPUT_LEVEL4` — Label: `"Level 4"` (pid=3, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-taper input gain fader (`-20.0` to `+20.0 dB`, default `0.0 dB`) governing the stereo signal arriving directly into the Output block from **Grid Row 4** prior to the main summation bus.
- **FUNCTIONAL:** Frequently used for a secondary parallel wet return (such as stereo Reverb, Plex Delay, or Pitch Shimmer running parallel to a Row 3 Delay), a second Amp/Cab chain in dual-amp rigs, or an auxiliary acoustic/piezo input path. Typical wet-return values sit between `-14.0` and `-8.0 dB`; dual-amp or piezo lanes typically sit around `-3.0` to `+2.0 dB`.
- **INTERDEPENDENCIES:** Paired with `Pan 4` (`OUTPUT_PAN4`) on Grid Row 4. Attach an Expression Pedal modifier to `Level 4` for smooth live ambient-pad or piezo swells (note `-20 dB` floor leaves a quiet residual tail unless gated or controlled upstream via `Input Gain`). Sums into `OUTPUT_LEVEL` and `OUTPUT_SCENE1..8`.

#### `OUTPUT_LEVEL5` — Label: `"Level 5"` (pid=4, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-taper input gain fader (`-20.0` to `+20.0 dB`, default `0.0 dB`) governing the stereo signal arriving directly into the Output block from **Grid Row 5** prior to the main summation bus.
- **FUNCTIONAL:** Ideal for lower-grid specialty lanes in complex FM9 presets — such as Synth drones, auxiliary Input 2/3 feeds (backing tracks, vocal/acoustic piezo), or a third independent wet-effect lane (e.g., Shimmer or MultiTap) dialed around `-16.0` to `-8.0 dB` beneath the core guitar mix.
- **INTERDEPENDENCIES:** Paired with `Pan 5` (`OUTPUT_PAN5`) on Grid Row 5. Active only when Row 5 connects directly into the Output block's input; sums with all active rows into `OUTPUT_LEVEL` and `OUTPUT_SCENE1..8`.

#### `OUTPUT_LEVEL6` — Label: `"Level 6"` (pid=5, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Linear-taper input gain fader (`-20.0` to `+20.0 dB`, default `0.0 dB`) governing the stereo signal arriving directly into the Output block from **Grid Row 6** (the bottom row of the FM9 grid) prior to the main summation bus.
- **FUNCTIONAL:** Typically reserved for bottom-row auxiliary returns, Looper-only playback lanes, Feedback Return (`Return`) chains, or dedicated mono/stereo synth and ambient beds (`-14.0` to `0.0 dB`) kept visually separated from the main guitar rows above.
- **INTERDEPENDENCIES:** Paired with `Pan 6` (`OUTPUT_PAN6`) on Grid Row 6. Active only when Row 6 connects directly into the Output block's input; sums with all active rows into `OUTPUT_LEVEL` and `OUTPUT_SCENE1..8`.

---

### Shared Mechanics: 6-Row Stereo Pan / Balance (`OUTPUT_PAN1` .. `OUTPUT_PAN6`)

All six row-pan controls (`pid=6..11`, `-100` to `+100`, linear taper, `0.2` step, default `0`) control the left/right stereo placement of the signal arriving directly from **Grid Row 1 through Row 6**:
- **Stereo Balance Law:** Operates as a stereo balance stage on each stereo grid lane: `0` passes Left and Right at equal unity gain; turning toward `-100` (hard Left) progressively attenuates the Right channel down to silence while preserving Left; turning toward `+100` (hard Right) progressively attenuates the Left channel down to silence while preserving Right.
- **Mono vs. Stereo Row Implication:** On a mono-centered row (identical L/R content, e.g., a single mono Amp/Cab row), `Pan N` smoothly pans the source from hard Left (`-100`) to hard Right (`+100`), making dual-row hard panning (`-75`/`+75` or `-100`/`+100`) effortless for dual-amp rigs or split-mono L/R FOH feeds. On a true stereo row (e.g., Ping-Pong Delay or stereo Chorus), extreme `Pan N` values isolate one channel and discard the opposite side rather than folding both sides to one speaker.
- **Mono Output Warning:** If Global `Setup > I/O > Audio > Output Mode` is set to **`Copy L->R`**, any row panned hard Right (`+100`) disappears completely from the physical output! In mono FOH rigs using `Copy L->R`, keep rows centered (`0`) or switch Output Mode to `Sum L+R` (watching for phase cancellation on wide stereo FX).

#### `OUTPUT_PAN1` — Label: `"Pan 1"` (pid=6, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Stereo balance/pan control (`-100` full Left, `0` center default, `+100` full Right) for the signal entering the Output block directly from **Grid Row 1**.
- **FUNCTIONAL:** Leave at `0` for centered mono or full-width stereo rows. Pan to `-50` to `-100` when pairing Row 1 against an opposing Row 2 amp/cab or wet branch for wide dual-rig stereo imaging, or hard-pan to `-100` to isolate Row 1 exclusively to the Left physical output jack (e.g., Electric Guitar Left / Piezo Right).
- **INTERDEPENDENCIES:** Paired with `Level 1` (`OUTPUT_LEVEL1`) on Row 1; stacks upstream of master `Balance` (`OUTPUT_PAN`) and Global Output Mode (`Stereo`, `Sum L+R`, `Copy L->R`). Inactive unless Row 1 connects directly into the Output block.

#### `OUTPUT_PAN2` — Label: `"Pan 2"` (pid=7, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Stereo balance/pan control (`-100` full Left, `0` center default, `+100` full Right) for the signal entering the Output block directly from **Grid Row 2**.
- **FUNCTIONAL:** Leave centered at `0` when Row 2 carries your primary core amp chain. In dual-amp stereo rigs, pan Row 2 opposite Row 1 (e.g., `+60` to `+100` against Row 1's `-60` to `-100`) for massive stereo separation, or hard-pan `+100` to dedicate the Right output jack to a second instrument/path.
- **INTERDEPENDENCIES:** Paired with `Level 2` (`OUTPUT_LEVEL2`) on Row 2; stacks upstream of master `Balance` (`OUTPUT_PAN`) and Global Output Mode. Remember that hard-right panning (`+100`) vanishes if Global Output Mode is set to `Copy L->R`.

#### `OUTPUT_PAN3` — Label: `"Pan 3"` (pid=8, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Stereo balance/pan control (`-100` full Left, `0` center default, `+100` full Right) for the signal entering the Output block directly from **Grid Row 3**.
- **FUNCTIONAL:** Keep centered at `0` when Row 3 carries a stereo Delay/Reverb return so ping-pong repeats and stereo diffusion spread evenly across both speakers. Offset left or right (`-35` to `-80` or `+35` to `+80`) to create asymmetric Wet-Dry-Wet style placement where a mono delay sits opposite a reverb or modulation row.
- **INTERDEPENDENCIES:** Paired with `Level 3` (`OUTPUT_LEVEL3`) on Row 3; stacks upstream of master `Balance` (`OUTPUT_PAN`) and Global Output Mode. Accepts Modifiers (e.g., LFO or Expression Pedal) for dynamic row panning.

#### `OUTPUT_PAN4` — Label: `"Pan 4"` (pid=9, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Stereo balance/pan control (`-100` full Left, `0` center default, `+100` full Right) for the signal entering the Output block directly from **Grid Row 4**.
- **FUNCTIONAL:** Leave at `0` for stereo Reverb, Shimmer, or Plex wet lanes on Row 4; offset opposite Row 3 (e.g., `+60` vs. `-60`) when separating two complementary mono parallel effects (such as a short slapback on Row 3 and a pitch-detuned voice on Row 4) for clear left/right stereo articulation.
- **INTERDEPENDENCIES:** Paired with `Level 4` (`OUTPUT_LEVEL4`) on Row 4; stacks upstream of master `Balance` (`OUTPUT_PAN`) and Global Output Mode. Inactive unless Row 4 feeds the Output block directly.

#### `OUTPUT_PAN5` — Label: `"Pan 5"` (pid=10, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Stereo balance/pan control (`-100` full Left, `0` center default, `+100` full Right) for the signal entering the Output block directly from **Grid Row 5**.
- **FUNCTIONAL:** Leave at `0` for centered auxiliary returns, synth textures, or stereo pads on Row 5, or pan off-center (`±40` to `±100`) to carve dedicated stereo space away from center-panned guitar or isolate an auxiliary click/cue feed to one side of an output pair.
- **INTERDEPENDENCIES:** Paired with `Level 5` (`OUTPUT_LEVEL5`) on Row 5; stacks upstream of master `Balance` (`OUTPUT_PAN`) and Global Output Mode.

#### `OUTPUT_PAN6` — Label: `"Pan 6"` (pid=11, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Stereo balance/pan control (`-100` full Left, `0` center default, `+100` full Right) for the signal entering the Output block directly from **Grid Row 6**.
- **FUNCTIONAL:** Keep centered at `0` for stereo Looper, Feedback Return, or ambient bed lanes on Row 6, or hard-pan (`-100` or `+100`) when routing a mono utility/cue/click signal out one side of a stereo output pair without contaminating the opposite side.
- **INTERDEPENDENCIES:** Paired with `Level 6` (`OUTPUT_LEVEL6`) on Row 6; stacks upstream of master `Balance` (`OUTPUT_PAN`) and Global Output Mode.

---

### Master Output Trim & Stereo Balance (`OUTPUT_LEVEL`, `OUTPUT_PAN`)

#### `OUTPUT_LEVEL` — Label: `"Level"` (pid=12, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Master post-mixer digital gain stage calibrated from `-80.0 dB` (effective full mute) to `+20.0 dB` (default `0.0 dB`), applied to the summed 6-row signal of this Output block before the active `Scene 1`–`Scene 8` offset, Global Output EQ, and hardware D/A stage.
- **FUNCTIONAL:** Keep at **`0.0 dB`** as your normal preset baseline and level core guitar volume at the **Amp block's `Level`** parameter against the FM9 Preset Leveling `0 dB` VU line. Reach for `OUTPUT_LEVEL` when trimming a multi-row preset whose summed rows run slightly hot (`-2.0` to `-4.0 dB`), calibrating an independent `Out 2` or `Out 3` send level relative to `Out 1` (e.g., matching a power amp/4CM loop without altering FOH), or assigning an **Expression Pedal modifier** (`-80 dB` heel to `0 dB` toe) as a zero-CPU master output volume pedal.
- **INTERDEPENDENCIES:** Adds linearly in decibels with `Level 1`–`Level 6` and the active `Scene 1`–`Scene 8` offset (`Total Gain = Row Level + Main Level + Scene Level`). **Spillover caveat:** Because `OUTPUT_LEVEL` sits downstream of all Delay and Reverb blocks, lowering it dynamically (or across Output channels A–D) attenuates decaying spillover tails alongside dry guitar; for ambient swells that preserve ringing tails, place a `VolPan` block *before* Delay/Reverb instead. Stored per Output block Channel (A–D) and completely silenced if the Output block is bypassed (Bypass Mode permanently `MUTE`).

#### `OUTPUT_PAN` — Label: `"Balance"` (pid=13, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Master post-mixer stereo balance control spanning `-100` (full Left; Right attenuated to silence) through `0` (unity Left & Right, default) to `+100` (full Right; Left attenuated to silence), acting on the entire summed stereo output of the block.
- **FUNCTIONAL:** Leave at **`0`** for virtually all stereo and mono rigs. Adjust subtly (`±5` to `±15`) to correct an asymmetric stereo stage or studio monitor pair, or push hard to `-100` / `+100` when intentionally dedicating an entire Output block to just one physical jack of a stereo pair (e.g., sending `Out 3` strictly out Jack Left while keeping Jack Right silent).
- **INTERDEPENDENCIES:** Stacks downstream of all six row pan controls (`Pan 1`–`Pan 6`) — if Row 1 is panned `-100` and master `Balance` is set to `+100`, the opposing attenuations cancel Row 1 to silence! Also interacts with Global `Setup > I/O > Audio > Output Mode` (`Copy L->R` silences any signal biased to `+100`). Stored per Output block Channel (A–D) and accepts Modifiers.

---

### Shared Mechanics: Per-Scene Output Levels (`OUTPUT_SCENE1` .. `OUTPUT_SCENE8`)

All eight Scene Level controls (`pid=18..25`, `-20 .. +20 dB`, linear taper, `0.04 dB` step, default `0.0 dB`) are independent per-scene master level trims embedded in every Output block (`Out 1`, `Out 2`, `Out 3`):
- **Instant Tone-Transparent Leveling:** When Scene `k` is selected, `OUTPUT_SCENEk` applies its dB offset strictly at the final output stage — delivering instant clean/rhythm/crunch/lead volume staging (`+3.0` to `+4.0 dB` solo jump, `-1.5 dB` bright clean trim) with **zero CPU cost**, **zero change to Amp gain/compression/tone**, and **no need for an extra Filter or VolPan block**.
- **Per-Output Independence:** `Out 1`, `Out 2`, and `Out 3` each maintain their own 8 Scene Level faders, allowing asymmetric live staging (e.g., boosting your personal FRFR monitor on `Out 2` by `+4.5 dB` for a solo while boosting FOH `Out 1` by only `+2.5 dB` so the sound engineer stays happy).
- **CRITICAL SPILLOVER CAVEAT (Post-Time-FX Position):** Because `Scene 1`–`Scene 8` operate at the **Output block (after Delay and Reverb)**, switching from a `+3.5 dB` Lead scene back to a `0.0 dB` Rhythm scene immediately drops any decaying Delay/Reverb spillover tails by `3.5 dB` at the exact moment of the switch (and switching *up* to Lead jumps rhythm tails up by `+3.5 dB`).
  - *Rule of thumb:* Use `Scene 1`–`Scene 8` freely for subtle scene leveling (`±0.5` to `±2.5 dB`) and for clean/dry/tight solo boosts where tail step-changes aren't exposed. When you need a large solo boost (`+3.5` to `+6.0 dB`) with long, dramatic ambient Delay/Reverb spillover trails that must decay at full solo loudness after returning to Rhythm, boost **`Amp Level`** (or a `Filter`/`VolPan` block placed **upstream** of Delay/Reverb) instead!
- **Preset Leveling (`0 dB` VU) & Fletcher-Munson Calibration:** First level your primary Rhythm scene to `0 dB` on the FM9 Preset Leveling VU meter using **Amp `Level`** with `OUTPUT_LEVEL = 0.0 dB` and `Scene 1 = 0.0 dB`. Then dial `Scene 2`–`Scene 8` by ear at real band/gig SPL, remembering that midrange-forward lead tones cut louder at high volume than at bedroom level.

#### `OUTPUT_SCENE1` — Label: `"Scene 1"` (pid=18, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 1** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** In standard FM9 preset architecture, Scene 1 holds the primary reference tone (Clean or Main Rhythm) and is left at **`0.0 dB`** as the anchor calibrated to `0 dB` on the FM9 Preset Leveling VU meter via Amp `Level`. Trim slightly (`-2.0` to `+2.0 dB`) only if Scene 1 uses a quiet clean amp or ambient effect requiring a quick relative tweak without re-voicing the amp.
- **INTERDEPENDENCIES:** Additive with `OUTPUT_LEVEL` and `OUTPUT_LEVEL1..6` on the active Output instance (`Out 1`, `Out 2`, or `Out 3` independently). Because it sits post-Delay/Reverb, large level jumps into or out of Scene 1 scale trailing spillover tails by the exact dB difference between scenes; keep Scene 1 anchored at `0.0 dB` to minimize spillover steps across the preset.

#### `OUTPUT_SCENE2` — Label: `"Scene 2"` (pid=19, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 2** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Commonly assigned to Edge-of-Breakup or Core Crunch Rhythm. Typical values range from `-1.5` to `+1.5 dB` to equalize perceived loudness against Scene 1 (for instance, pulling back `-1.0 dB` if an added Drive block pushes perceived mids hotter, or nudging `+1.0 dB` for a thicker rhythm lift).
- **INTERDEPENDENCIES:** Independent per Output block instance (`Out 1`, `Out 2`, `Out 3`). Operates downstream of all grid effects, so switching between Scene 1 and Scene 2 changes trailing Delay/Reverb tail volume by `Scene 2 - Scene 1` dB; keep differences modest (`≤ 2 dB`) when long ambient spillover crosses the boundary.

#### `OUTPUT_SCENE3` — Label: `"Scene 3"` (pid=20, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 3** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Frequently holds Heavy Rhythm, Dirty Boost, or Alternate Clean/Ambient textures. Use `-2.0` to `+2.0 dB` to lock heavy rhythm punch to the `0 dB` VU target (compensating for high-gain compression that sounds louder per peak dB than dynamic cleans), or `+2.5` to `+3.5 dB` if Scene 3 serves as a secondary solo scene.
- **INTERDEPENDENCIES:** Sums in dB with `OUTPUT_LEVEL` and `OUTPUT_LEVEL1..6` independently on each Output instance. Post-time-FX placement means any large boost here will drop trailing Delay/Reverb tails when returning to a `0.0 dB` scene; for drenched lead trails, prefer boosting Amp `Level` pre-Delay/Reverb.

#### `OUTPUT_SCENE4` — Label: `"Scene 4"` (pid=21, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 4** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Classic primary **Lead / Solo** slot in 4-scene and 8-scene FM9 layouts. Dial **`+2.5` to `+4.0 dB`** (typically `+3.0` to `+3.5 dB` for FOH `Out 1`, up to `+4.5 dB` on a stage wedge `Out 2`) for an immediate, crystal-clean solo jump that cuts over drums and keys without adding preamp fuzz or consuming a Filter block. Watch the Output clip LED so peaks stay cleanly below digital `0 dBFS`.
- **INTERDEPENDENCIES:** Additive with `OUTPUT_LEVEL` and `OUTPUT_LEVEL1..6` per Output instance. **Spillover tradeoff:** Stepping from Scene 4 (`+3.5 dB`) back to Scene 2 (`0.0 dB`) immediately lowers decaying solo Delay/Reverb trails by `3.5 dB`; if seamless full-volume solo trail spillover is paramount, keep `Scene 4 = 0.0 dB` and apply the `+3.5 dB` boost in the Amp block `Level` or a pre-Delay `Filter` block instead.

#### `OUTPUT_SCENE5` — Label: `"Scene 5"` (pid=22, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 5** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Often allocated to Ambient Clean, Swells, Modulation Specialty (Rotary/Tremolo/Chorus), or Wet Lead scenes. Dial `+1.0` to `+2.5 dB` to recover perceived presence lost when deep Tremolo/Chorus troughs or high Reverb mix push the dry attack back, or `-1.0` to `-3.0 dB` to sit lush ambient pads gracefully beneath vocals.
- **INTERDEPENDENCIES:** Sums in dB with `OUTPUT_LEVEL` and `OUTPUT_LEVEL1..6` independently per Output instance (`Out 1`–`Out 3`). Operates after Reverb/Delay/Plex blocks, so large negative trims (`-3 dB` or lower) on Scene 5 will abruptly quiet incoming spillover tails from preceding scenes.

#### `OUTPUT_SCENE6` — Label: `"Scene 6"` (pid=23, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 6** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Commonly used for Alternate Rhythm, Octave/Pitch Harmony, Fuzz/Drive Lead, or Dropped-Volume Breakdown parts. Dial `-3.0` to `-6.0 dB` for dynamic verse/breakdown pullbacks without touching guitar volume knob or losing amp saturation, or `+2.5` to `+4.0 dB` for a dedicated secondary Lead/Harmony boost.
- **INTERDEPENDENCIES:** Independent across `Out 1`, `Out 2`, and `Out 3`. Additive with `OUTPUT_LEVEL` and row levels `OUTPUT_LEVEL1..6`; scales downstream spillover tails when transitioning to or from scenes with different Scene Level offsets.

#### `OUTPUT_SCENE7` — Label: `"Scene 7"` (pid=24, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 7** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Frequently assigned to Heavy Lead, Wet/Arena Solo, or Specialty FX scenes. Use `+3.0` to `+4.5 dB` for an assertive finale solo lift (verifying on the FM9 output meters that hot wet delays plus the boost do not trigger the Output clip LED), or fine-tune within `±2.0 dB` to level alternate-tuning/Virtual Capo scenes.
- **INTERDEPENDENCIES:** Independent across `Out 1`, `Out 2`, and `Out 3`. Sums with `OUTPUT_LEVEL` and `OUTPUT_LEVEL1..6`; as a post-effect gain stage, transitioning out of a boosted Scene 7 immediately lowers ringing Delay/Reverb tails by the dB delta to the destination scene.

#### `OUTPUT_SCENE8` — Label: `"Scene 8"` (pid=25, cont `[-20 .. 20 dB]`, linear taper)
- **TECHNICAL:** Per-scene digital output trim (`-20.0` to `+20.0 dB`, default `0.0 dB`) automatically applied to this Output block whenever **Scene 8** is active, summing linearly in dB with `Level 1`–`Level 6` and main `Level`.
- **FUNCTIONAL:** Often serves as an Acoustic/Piezo scene, Synth/Drone intro, Big-Ending Wash, or Backup/Kill-level utility scene. Use `-20.0 dB` for a rapid heavily-attenuated standby bed (or bypass the Output block itself for full dead-silent mute, since `Scene 8` floors at `-20 dB`), `+1.0` to `+3.0 dB` to equalize acoustic/piezo headroom, or `+3.0` to `+4.5 dB` for a climactic solo boost.
- **INTERDEPENDENCIES:** Independent across `Out 1`, `Out 2`, and `Out 3`. Sums with `OUTPUT_LEVEL` and `OUTPUT_LEVEL1..6`; shares the same `-20 dB` minimum floor (not infinite mute) and post-time-FX spillover scaling behavior as `Scene 1`–`Scene 7`.

---

## 4. Interactions Summary

1. **Additive Gain Architecture (`Row + Main + Scene`):** Total digital gain inside an Output block for any connected Row `N` during Scene `k` is simply **`OUTPUT_LEVELN + OUTPUT_LEVEL + OUTPUT_SCENEk`** (in dB), feeding the Global Output EQ, Global I/O output mode/level, and the physical front-panel `OUT 1`/`OUT 2`/`OUT 3` hardware knob.
2. **Row Routing Topology (`Level 1..6` & `Pan 1..6`):** Only grid rows that terminate *directly* into the Output block's input respond to their corresponding `Level N` / `Pan N` controls. Merging parallel branches *before* the Output block collapses them onto the destination row's single fader.
3. **`-20 dB` Row/Scene Floor vs. `-80 dB` Main Level & `MUTE` Bypass:** `OUTPUT_LEVEL1..6` and `OUTPUT_SCENE1..8` bottom out at `-20 dB` (deep cut, not silence). True silent muting requires either **`OUTPUT_LEVEL = -80 dB`**, **bypassing the Output block** (permanently locked to `MUTE`), or muting a block upstream on the target row.
4. **Spillover vs. Boost Placement (`OUTPUT_SCENE*` vs. `Amp Level`):**
   - **Pre-Time-FX boost (`Amp Level` or pre-Delay `Filter`):** Leaves Delay/Reverb trails untouched at full solo volume when switching back to Rhythm (cleanest spillover).
   - **Post-Time-FX boost (`OUTPUT_SCENE1..8` or `OUTPUT_LEVEL`):** Fastest, zero-CPU, zero-gain-change boost across all blocks, but scales existing spillover tails up or down immediately upon scene change.
5. **Preset Leveling (`0 dB` VU) & Headroom:** Calibrate baseline Rhythm scenes to `0 dB` on the FM9 Preset Leveling VU meter using **Amp `Level`** (with `OUTPUT_LEVEL = 0.0 dB` and `Scene 1 = 0.0 dB`). This maximizes headroom for `+3` to `+4 dB` lead scene boosts without triggering digital output clipping and keeps preset-to-preset spillover seamless.
6. **Multi-Output Independence & `Copy Out 1` Override:** Enabling `Setup > I/O > Audio > Copy Out 1` mirrors `Out 1` to `Out 2` (or `Out 3`) globally while preserving independent front-panel knobs and Global Output EQs; placing an explicit `Out 2` or `Out 3` block on the grid overrides `Copy Out 1` for that preset so you can branch pre-Cab, feed a 4CM unity loop, or dial separate stage vs. FOH `Scene 1`–`Scene 8` boosts.
7. **Stereo Panning vs. Global `Output Mode`:** Stacking `Pan 1..6` with master `Balance` can attenuate a channel twice (even to silence if opposite extremes `-100` and `+100` collide). When running mono live via `Copy L->R`, avoid panning active rows toward `+100` (Right) or those signals will disappear from the mono output.

---

## 5. Recipes

### Recipe 1: Clean Scene-Level Solo Boost (`+3.5 dB`) & 4-Scene Gig Balance
- **Topology:** Standard single-row chain on Row 2 (`In 1 -> Drive -> Amp -> Cab -> Delay -> Reverb -> Out 1`), leveled to `0 dB` on the FM9 Preset Leveling VU meter via Amp `Level`.
- **Settings (`Out 1`):**
  - `Level 2 = 0.0 dB`
  - `Pan 2 = 0`
  - `Level = 0.0 dB`
  - `Balance = 0`
  - `Scene 1 = +0.5 dB` *(Clean — slight lift for dynamic headroom)*
  - `Scene 2 = 0.0 dB` *(Core Rhythm — `0 dB` VU anchor)*
  - `Scene 3 = +1.0 dB` *(Heavy Crunch / Riff lift)*
  - `Scene 4 = +3.5 dB` *(Solo Lead boost)*
- **Why:** Delivers an immediate, zero-CPU `+3.5 dB` solo jump and matched gig scenes without altering Amp preamp gain, power-amp saturation, or spending a Filter/VolPan block; if Scene 4 uses heavy ambient Delay/Reverb tails that must ring unattenuated back into Scene 2, move the `+3.5 dB` boost to Amp `Level` (or a pre-Delay `Filter` block) and return `Scene 4 = 0.0 dB`.

### Recipe 2: Built-In Zero-CPU Parallel Wet/Dry Row Mixer
- **Topology:** Dry Amp + Cab on Row 2 feeding directly into `Out 1`; parallel 100%-wet stereo Delay (`Mix = 100 %`, `Bypass Mode = MUTE FX IN`) on Row 3 feeding `Out 1`; parallel 100%-wet stereo Reverb (`Mix = 100 %`, `Bypass Mode = MUTE FX IN`) on Row 4 feeding `Out 1`; parallel 100%-wet Shimmer/Plex (`Mix = 100 %`, `Bypass Mode = MUTE FX IN`) on Row 5 feeding `Out 1`.
- **Settings (`Out 1`):**
  - `Level 2 = 0.0 dB` *(Dry core)*
  - `Pan 2 = 0`
  - `Level 3 = -8.0 dB` *(Parallel stereo Delay return)*
  - `Pan 3 = 0`
  - `Level 4 = -10.5 dB` *(Parallel stereo Reverb return)*
  - `Pan 4 = 0`
  - `Level 5 = -14.0 dB` *(Parallel Shimmer/Plex texture)*
  - `Pan 5 = 0`
  - `Level = 0.0 dB`
  - `Balance = 0`
- **Why:** Turns `Out 1`'s built-in 6-row mixer into a studio console wet/dry blender with zero extra CPU or Mixer block, keeping every time-based effect completely isolated from the dry path so dry punch stays pristine and wet balances can even morph per scene via Output Channels A–D or Expression Pedal modifiers.

### Recipe 3: Dual-Rig FOH (`Out 1`) + Real Power-Amp/Guitar Cab Split (`Out 2` / `Out 3`)
- **Topology:** `In 1 -> Drive -> Amp` on Row 2 splits after the Amp (or post-FX): Row 2 continues through `Cab` IR into `Out 1` (XLR to FOH), while Row 3 branches **pre-Cab** into `Out 3` (1/4" Humbuster cable to solid-state power amp + real guitar cab, front-panel `OUT 3` knob turned **fully clockwise** for unity gain; or `Out 2` XLR for a dedicated FRFR wedge).
- **Settings (`Out 1` — FOH with Cab IR):**
  - `Level 2 = 0.0 dB`
  - `Pan 2 = 0`
  - `Level = 0.0 dB`
  - `Balance = 0`
  - `Scene 1 = 0.0 dB`
  - `Scene 4 = +2.5 dB` *(Polite FOH solo boost)*
- **Settings (`Out 3` — Real Power Amp & Cab, pre-Cab branch on Row 3):**
  - `Level 3 = 0.0 dB`
  - `Pan 3 = 0`
  - `Level = 0.0 dB`
  - `Balance = 0`
  - `Scene 1 = 0.0 dB`
  - `Scene 4 = +4.5 dB` *(Extra stage-monitor solo presence without blowing out FOH)*
- **Why:** Placing `Out 3` mid-grid before the `Cab` block overrides global `Copy Out 1` and feeds a raw, un-IR'd amp tone at true unity gain (with `OUT 3` hardware knob maxed and Humbuster cabling killing ground hum) to a real cabinet while independent `Scene 4` trims give you louder stage solo hearing than FOH receives.

### Recipe 4: Unity-Gain Preset Leveling to `0 dB` VU (Clean Gain-Staging Baseline)
- **Topology:** Any FM9 preset monitored in `Tools > Preset Leveling` (FM9-Edit) or the hardware `OUT 1` VU meter page.
- **Settings (`Out 1`):**
  - `Level 1 = 0.0 dB` *(and `0.0 dB` on active signal row)*
  - `Pan 1 = 0`
  - `Level = 0.0 dB`
  - `Balance = 0`
  - `Scene 1 = 0.0 dB` *(through `Scene 8 = 0.0 dB` initial baseline)*
  - *(Upstream)* `Amp Block Level` = adjusted until normal Rhythm strumming averages squarely at **`0 dB`** on the Preset Leveling VU meter
- **Why:** Anchoring the Output block at unity (`0.0 dB` across Row, Main, and Scene 1) and leveling strictly via Amp `Level` guarantees optimal internal signal-to-noise ratio into downstream Delays/Reverbs, prevents clipping during `+3` to `+4 dB` solo boosts, and ensures consistent preset-to-preset loudness and spillover across an entire live setlist.

### Recipe 5: Wide Stereo Dual-Row Panning (Dual-Amp + Centered Ambient Fill)
- **Topology:** Row 1 carries Amp 1 + Cab 1 (e.g., British Crunch) directly into `Out 1`; Row 2 carries Amp 2 + Cab 2 (e.g., American Clean/Chime) directly into `Out 1`; Row 3 carries a 100%-wet stereo Reverb (`Mix = 100 %`, `Bypass Mode = MUTE FX IN`) fed by both amps and terminating at `Out 1`.
- **Settings (`Out 1`):**
  - `Level 1 = 0.0 dB`
  - `Pan 1 = -75` *(Left-biased Amp 1 — pull to `-100` for studio max width)*
  - `Level 2 = 0.0 dB`
  - `Pan 2 = +75` *(Right-biased Amp 2)*
  - `Level 3 = -9.0 dB` *(Glue Reverb across center)*
  - `Pan 3 = 0`
  - `Level = -2.5 dB` *(Compensates dual-amp summation to stay near `0 dB` VU)*
  - `Balance = 0`
- **Why:** Hard-splitting complementary amps via `Pan 1` and `Pan 2` creates a massive, studio-double-tracked stereo soundstage with zero extra Mixer block while `Level = -2.5 dB` absorbs the ~3 dB dual-row summation rise and centered `Pan 3 = 0` glues the two sides together with cohesive stereo reverb.

### Recipe 6: Split-Mono Dual-Instrument Output (Electric Left + Acoustic/Piezo Right)
- **Topology:** Row 1 routes magnetic pickups (`In 1 -> Amp -> Cab -> FX`) directly to `Out 1`; Row 2 routes acoustic/piezo pickups (`In 2 -> Acoustic IR / Preamp / Comp -> Reverb`) directly to `Out 1`, feeding `Out 1 XLR Left` to FOH Channel 1 (Electric) and `Out 1 XLR Right` to FOH Channel 2 (Acoustic).
- **Settings (`Out 1`):**
  - `Level 1 = 0.0 dB`
  - `Pan 1 = -100` *(Hard Left — Electric strictly to Out 1 L)*
  - `Level 2 = +1.5 dB` *(Trims acoustic piezo headroom)*
  - `Pan 2 = +100` *(Hard Right — Acoustic strictly to Out 1 R)*
  - `Level = 0.0 dB`
  - `Balance = 0` *(Must remain centered so neither L nor R is attenuated)*
  - *(Global)* `Setup > I/O > Audio > Output 1 Mode = STEREO`
- **Why:** Hard-panning Row 1 to `-100` and Row 2 to `+100` with master `Balance = 0` and Global `STEREO` mode turns one stereo XLR pair into two completely discrete mono FOH stems — giving the house engineer separate EQ and faders for electric and acoustic tones without even consuming `Out 2`.

---

## 6. Source Discrepancies

The following concrete differences exist between older/generic Fractal documentation (June 2023 Fractal Audio Blocks Guide, Axe-Fx III / FM3 wiki articles) and the **authoritative FM9 FW 13.00 hardware catalog**:

1. **Instance Count (`3` on FM9 vs. `4` on Axe-Fx III / `2` on FM3):** The shared Blocks Guide covers `Out 1`–`Out 4` (Axe-Fx III architecture). On the FM9 (FW 13.00), `maxInstances = 3` (`Out 1`, `Out 2`, `Out 3`, effect IDs `42, 43, 44`); there is no `Out 4` block.
2. **Row Count (`6` on FM9 vs. `4` on FM3):** FM3 documentation shows a 4-row Output mixer (`Level 1`–`4`), whereas the FM9 shares the Axe-Fx III's **14×6 grid** and exposes all **6** row strips (`OUTPUT_LEVEL1..6`, `OUTPUT_PAN1..6`).
3. **Parameter Label Nomenclature (`Pan 1`–`Pan 6` vs. `Balance 1`–`Balance 6`; `Level` vs. `Main`):** The Blocks Guide and older front-panel screenshots frequently refer to the master output slider as **"Main"** and the per-row pan controls as **"Balance 1–6"**, whereas the binary-mined FM9 FW 13.00 catalog uses exact labels **`"Level"`** (`OUTPUT_LEVEL`, pid=12), **`"Balance"`** (`OUTPUT_PAN`, pid=13), and **`"Pan 1"`..`"Pan 6"`** (`OUTPUT_PAN1..6`, pid=6..11). Functionally, `Pan 1`–`Pan 6` still operate as `-100..+100` stereo balance controls on stereo grid rows.
4. **Hardware Rear-Panel Connector Confusion Across Models:** Unlike the Axe-Fx III (where Out 2 has 1/4" Humbuster + XLR) or FM3 (2 outputs), the FM9 provides **(2) Balanced XLR + (2) 1/4" Humbuster + Headphones** on **Output 1**, **(2) Balanced XLR** on **Output 2**, and **(2) 1/4" Humbuster** (unity-gain optimized) on **Output 3**.
5. **Bypass Mode & Utility PIDs:** Output block bypass is permanently locked to **`MUTE`** (no user-selectable `Bypass Mode` parameter in FW 13.00); `OUTPUT_BYPASS` (pid=15) is a utility toggle excluded from the 22 controllable sound-shaping parameters in §8.

---

## 7. Sources

- **Tier 1 — Fractal Audio Blocks Guide (Official Manual — Output Block & Common Mix/Level Parameters):** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Authoritative Output block architecture (6-row grid mixer, Main Level & Balance, 8 Scene Level parameters, 4 Channels A–D, permanent `MUTE` bypass behavior).
- **Tier 1 — Fractal Audio FM9 Owner's Manual (Official Manual — Hardware I/O, Grid, Preset Leveling, Global EQ, 4CM):** [https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — Exact FM9 Output 1 (XLR + 1/4" Humbuster + Headphones), Output 2 (XLR, Copy Out 1), Output 3 (1/4" Humbuster unity gain at full clockwise knob, Boost/Pad), USB audio channels, S/PDIF, and Global Output EQ architecture.
- **Tier 1 — Fractal Audio FM9 Official Product & Downloads Page:** [https://www.fractalaudio.com/fm9/](https://www.fractalaudio.com/fm9/) and [https://www.fractalaudio.com/fm9-downloads/](https://www.fractalaudio.com/fm9-downloads/) — Verified FM9 hardware output specifications, rear-panel connectivity, and firmware/manual archive.
- **Tier 1 — Fractal Audio Wiki (Output Block, Scene Levels, Preset Levels & FM9 I/O):** [https://wiki.fractalaudio.com/wiki/index.php?title=Fractal_Audio_wiki_home](https://wiki.fractalaudio.com/wiki/index.php?title=Fractal_Audio_wiki_home) and [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9) — Community-curated Cliff Chase / Yek documentation on Output row mixer behavior, Preset Leveling VU target (`0 dB`), Fletcher-Munson calibration, and spillover routing.
- **Tier 2 — Fractal Audio Forum (Expert Technical Discussions — Cliff Chase, Leon Todd, Cooper Carter, Yek):** [https://forum.fractalaudio.com/](https://forum.fractalaudio.com/) — Deep dives on `OUTPUT_SCENE1..8` vs. `Amp Level` solo boosts and Delay/Reverb spillover tail scaling, `-20 dB` row-level floor vs. `-80 dB` main mute, Output block modifiers, and Output 3 unity-gain 4CM Boost/Pad optimization.
