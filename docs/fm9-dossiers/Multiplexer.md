# FM9 Block Dossier: Multiplexer (`MUX`) — Firmware 13.00

- **Block Family:** `MUX` (`Multiplexer`, Grid Label: `Mux`, sectionId `54`, effectIds `191`–`192`)
- **Hardware / Firmware:** Fractal Audio FM9, Firmware `13.00`
- **Max Instances:** `2` (`Mux 1`, `Mux 2`), **4 Channels (`A`–`D`)** per instance
- **CPU Footprint:** Ultra-low utility block (~`1%` CPU on FM9)
- **Sub-types:** `0` (single universal routing engine)
- **Documented Controls:** `5` authoritative FW 13.00 parameters (excluding universal `MULTIPLEXER_BYPASS` pid 5 and `MULTIPLEXER_SCENEIGNORE` pid 6)

---

## 1. Overview

The Fractal Audio FM9 **Multiplexer** (`MUX`, grid label `Mux`) is an ultra-low-CPU (~`1%`), click-free **1-of-11 stereo A/B/C/D/E/F source selector switch**. Unlike a Mixer block (which sums multiple rows together simultaneously), a Multiplexer enforces strict **mutually exclusive selection**: at any given moment, exactly **one** selected stereo source passes cleanly through to the block's output. Its 11 selectable sources span two distinct domains:

1. **On-Grid Row Switching (`ROW 1`–`ROW 6`):** Cleanly chooses any one of the FM9 layout grid's six horizontal rows entering the Multiplexer's left input column — enabling instant, gapless switching between parallel `Amp` blocks, `Amp` + FW 13.00 `NAM Player` rigs, parallel overdrive/fuzz pedals, or a six-row "Master Modulation Hub" without juggling multiple block bypass states.
2. **Direct Hardware & USB Source Tapping (`INPUT 1`, `INPUT 2`, `INPUT 3`, `USB 5/6`, `USB 7/8`):** Pulls physical analog inputs or computer USB return streams directly onto the grid *without* requiring separate `In 1`, `In 2`, `In 3`, or `In USB` blocks wired upstream of the Multiplexer — ideal for switching between a main electric guitar, a wireless/backup guitar, an acoustic piezo feed, a DAW dry re-amping stream, or a stereo backing track from one compact block.

Because each of the FM9's two instances (`Mux 1` and `Mux 2`) stores **four independent Channels (`A`–`D`)** (each holding its own `Input Select`, `Inputmode`, `Level`, and `Pan`), AND because `MULTIPLEXER_INPUTSEL`, `MULTIPLEXER_LEVEL`, and `MULTIPLEXER_PAN` all accept real-time **Fractal Modifiers** (Control Switches, Scene Controllers, Expression Pedals, External MIDI CCs, LFOs, or Sequencers), the Multiplexer is one of the highest-leverage routing utilities on the FM9 grid.

### Internal Signal Path Architecture

```text
  ┌── Grid Inputs (wired directly into MUX left side): ROW 1 .. ROW 6 ──┐
  │                                                                      │
  │   Direct Hardware Taps (no In block required): INPUT 1, INPUT 2,     │
  │                                                INPUT 3               │
  │   Direct 8x8 USB Audio Taps:                   USB 5/6, USB 7/8      │
  └──────────────────────────────┬───────────────────────────────────────┘
                                 │
                                 ▼
              [1. Source Selector: MULTIPLEXER_INPUTSEL]
              Click-free 1-of-11 switch (Channels A-D or Modifier)
                                 │
                                 ▼
              [2. Channel Format: MULTIPLEXER_INPUTMODE]
              STEREO | LEFT (L->L&R) | RIGHT (R->L&R) | SUM L+R
                                 │
                                 ▼
              [3. Output Gain: MULTIPLEXER_LEVEL]
              -80.0 dB .. +20.0 dB (linear in dB, 0.1 dB step)
                                 │
                                 ▼
              [4. Stereo Balance: MULTIPLEXER_PAN]
              -100 (Left) .. 0 (Center) .. +100 (Right) (0.2 step)
                                 │
                                 ▼
              [5. Bypass Switching: MULTIPLEXER_BYPASSMODE]
              Active: Selected Source | Bypassed: THRU (sums ALL
              connected grid rows!) or MUTE (silences output)
                                 │
                                 ▼
                     Stereo Grid Output Column
```

### Multiplexer vs. Mixer vs. Amp Bypass Switching

Choosing the right routing tool prevents level jumps, dry-DI leaks, and messy per-scene bookkeeping:

| Architecture | Core Behavior | Instances / CPU | Best Use Cases | Key Limitations / Traps |
| :--- | :--- | :--- | :--- | :--- |
| **Multiplexer (`MUX`)** | **Exclusive 1-of-11 switch** (`ROW 1`–`6`, `INPUT 1`–`3`, `USB 5/6`, `USB 7/8`) with per-channel Level/Balance/Inputmode | `2` instances (`Mux 1–2`), ~`1%` CPU | Gapless dual-amp or `Amp` + `NAM` switching; Main/Backup/Piezo guitar selection; mutually exclusive Drive/Modulation hub; Pre-Cab vs. Post-Cab routing swaps | Cannot blend two rows simultaneously; **accidentally bypassing in `THRU` mode sums ALL connected incoming rows together!** |
| **Mixer (`MIXER`)** | **Simultaneous 6-row stereo summer** (`Gain 1–6`, `Pan 1–6`, `Delay 1–6`, `Master`, `Mode`) | `4` instances (`Mix 1–4`), ~`1%` CPU | Parallel wet/dry blending; expression-pedal continuous crossfading/morphing between two amps or magnetic + piezo pickups; micro-delay phase alignment (`0–64` samples) | Cannot directly tap hardware `INPUT 1–3` or `USB 5/6–7/8` without placing dedicated Input blocks on the grid; more parameters to manage for simple A/B switches |
| **Amp / Effect Bypass Switching** | Bypass `Amp 1` while engaging `Amp 2` per Scene (each Amp set to `Bypass Mode = MUTE`) | `0` extra blocks (`0%` extra CPU) | Simple two-amp Scene toggling where CPU/grid space is tight | **Classic DI-bleed trap:** forgetting `Bypass Mode = MUTE` on either Amp blasts raw dry guitar straight into the Cab/Mix on `THRU`! Harder to toggle with a single Control Switch or combine entire multi-block rows cleanly |

### Direct Hardware Tap (`INPUT 1`–`3`) vs. Wired `Input` Blocks (`In 1`–`3`)

A crucial FM9 architectural distinction governs how you wire multi-guitar presets:
- **Direct Multiplexer Hardware Tap (`Input Select = INPUT 1 / INPUT 2 / INPUT 3`):** Saves grid blocks and columns by tapping the physical jacks directly inside `Mux 1`. However, because Fractal's built-in **Input Noise Gate** (`Classic` / `Intelligent` / `Noise Reducer`), per-input `INPUT_LEVEL` trim, and `Input 1` hardware variable analog impedance (`INPUT_Z`) belong to the dedicated `Input` blocks (`In 1`, `In 2`, `In 3`), tapping raw `INPUT 1`/`2`/`3` directly inside a Multiplexer bypasses those Input blocks' built-in noise gates. Pair direct taps with a standalone **`Gate/Expander`** block downstream of the Multiplexer if gating is needed.
- **Row-Wired `Input` Blocks (`In 1` -> Row 1, `In 2` -> Row 2, `In 3` -> Row 3 -> `Mux 1` selecting `ROW 1`/`ROW 2`/`ROW 3`):** Uses dedicated Input blocks upstream of the Multiplexer so each guitar keeps its own independent Input Noise Gate (`Threshold`/`Type`) and `In 1` retains hardware variable analog `INPUT_Z` loading, while `Mux 1` cleanly switches among their processed rows without bleeding idle guitar hum from unselected instruments.

---

## 2. Sub-types

The FM9 FW 13.00 `Multiplexer` block has **no algorithm sub-types** (`subtypes = 0` in `fm9_fw13_unified_catalog.json`). Both instances (`Mux 1` and `Mux 2`) run the exact same transparent 32/64-bit floating-point stereo selector engine across two functional source classes configured by `MULTIPLEXER_INPUTSEL`:

1. **Grid-Row Selector Mode (`ROW 1`–`ROW 6`):** Reads one of up to six stereo signal rows arriving directly at the Multiplexer's left-side input connectors. Unconnected rows evaluate to clean digital silence (useful as a deliberate mute slot).
2. **Direct I/O & USB Selector Mode (`INPUT 1`, `INPUT 2`, `INPUT 3`, `USB 5/6`, `USB 7/8`):** Ignores incoming grid wires and injects the chosen hardware analog input or FM9 8×8 USB stereo playback pair directly into the Multiplexer's `Inputmode` → `Level` → `Pan` chain.

---

## 3. Parameters

All **5** authoritative FW 13.00 parameters from `fm9_fw13_unified_catalog.json` are documented below using exact firmware `SYMBOL` identifiers, hardware labels, ranges, tapers, and full enum breakdowns.

---

### `MULTIPLEXER_INPUTSEL` — Label: `"Input Select"` (pid=0, enum, 11 options)

- **TECHNICAL:** Eleven-option discrete source selector (`ordinals 0–10`) routing exactly one audio source into the Multiplexer's `Inputmode`, `Level`, and `Pan` stages. Ordinals `0`–`5` select horizontal grid rows **`ROW 1`** (top row) through **`ROW 6`** (bottom row) wired *directly* into the Multiplexer's input column — independent of which grid row the Multiplexer block itself occupies. Ordinals `6`–`8` tap the FM9's three physical analog hardware inputs (**`INPUT 1`**, **`INPUT 2`**, **`INPUT 3`**) directly without requiring upstream `In` blocks on the grid. Ordinals `9`–`10` tap computer-to-FM9 stereo playback streams (**`USB 5/6`**, **`USB 7/8`**) directly from the FM9's 8×8 USB Audio Class 2.0 interface. Switching occurs cleanly and gaplessly on the DSP grid. Fully assignable to **Channels (`A`–`D`)** and real-time **Fractal Modifiers** (Control Switches `CS 1–6`, Scene Controllers `1–4`, Expression Pedals, External MIDI CCs, LFO, Sequencer).
- **FUNCTIONAL:** The core control of the Multiplexer block.
  - **Row-switching workflows (`ROW 1`–`ROW 6`):** Assign Channel A to `ROW 2` (`Amp 1`) and Channel B to `ROW 3` (`Amp 2` or FW 13.00 `NAM 2`) for instant gapless dual-amp switching; or feed 4–6 parallel Drive or Modulation blocks into one Multiplexer to guarantee only one effect runs at a time. Pointing `Input Select` to an unconnected row provides a zero-click mute state without ever bypassing the block.
  - **Hardware/USB input workflows (`INPUT 1`–`3`, `USB 5/6`, `USB 7/8`):** Place `Mux 1` at the start of the preset to toggle hands-free between your primary guitar (`INPUT 1`), wireless/backup guitar (`INPUT 2`), acoustic piezo (`INPUT 3`), DAW dry DI re-amping feed (`USB 5/6`), or stereo backing tracks (`USB 7/8`) without diving into `SETUP > I/O` menus or re-patching cables.
  - **Modifier vs. Channel strategy:** Use **Channels A–D** when switching 2–4 sources that also require distinct `Level`, `Pan`, or `Inputmode` settings (e.g., taming a hot piezo or changing `LEFT` vs. `STEREO`). Attach a **Control Switch (`CS 1`)** or **Scene Controller** modifier to `Input Select` when you want a global "Backup Guitar" footswitch independent of Scenes, or when switching across all **6 grid rows** (exceeding 4 Channels).
- **INTERDEPENDENCIES:**
  - **Upstream Grid Wiring Rule (`ROW 1`–`ROW 6`):** Row numbers correspond strictly to the horizontal row of the cable **entering the Multiplexer block's left edge**. If Row 3 merges into Row 2 one column earlier, Row 3 carries no direct wire into `Mux` and selecting `ROW 3` produces silence.
  - **Coupled with `MULTIPLEXER_INPUTMODE`:** Mono instruments plugged into the Left (or Right) jack of stereo `INPUT 2` or `INPUT 3` MUST switch `Inputmode` to `LEFT` (or `RIGHT`) rather than `STEREO`, or the guitar will appear on only one side of the stereo bus!
  - **Independent of `Input` Block Gate/Impedance:** Selecting `INPUT 1`, `INPUT 2`, or `INPUT 3` directly taps the hardware input without running an upstream `In 1`/`2`/`3` block's built-in Noise Gate; use wired `In 1`–`3` -> `ROW 1`–`3` or add a downstream `Gate/Expander` block when source gating is needed.
  - **Protected by `MULTIPLEXER_BYPASSMODE` & `Scene Ignore`:** Bypassing the block disables `Input Select` completely (if `Bypass Mode = THRU`, all connected rows sum together and direct hardware/USB taps drop out!). On multi-guitar input-selector presets, set universal `Scene Ignore = ON` so scene switches do not kick you back to the wrong guitar mid-song.
- **ENUM VALUES:**
  - **`ROW 1` (ordinal 0):**
    - *Technical:* Routes the stereo audio bus arriving directly into the Multiplexer's input from **Grid Row 1** (topmost horizontal row of the FM9 6×14 layout grid); outputs digital silence if Row 1 is unconnected.
    - *Functional:* Select when your primary chain, dry shunt bypass lane, clean amp, or first parallel effect occupies the top grid row (Row 1).
  - **`ROW 2` (ordinal 1):**
    - *Technical:* Routes the stereo audio bus arriving directly into the Multiplexer's input from **Grid Row 2**; outputs digital silence if Row 2 is unconnected.
    - *Functional:* Most common primary-path selection in Fractal presets (which conventionally build `In 1 -> Amp 1 -> Cab 1` on Row 2); ideal as Channel A in dual-amp or `Amp 1` + `NAM 2` switchers.
  - **`ROW 3` (ordinal 2):**
    - *Technical:* Routes the stereo audio bus arriving directly into the Multiplexer's input from **Grid Row 3**; outputs digital silence if Row 3 is unconnected.
    - *Functional:* Standard Channel B partner beneath Row 2 for parallel `Amp 2`, FW 13.00 `NAM 2` captures, secondary Drive/Modulation lanes, or Pre/Post-Cab routing swaps.
  - **`ROW 4` (ordinal 3):**
    - *Technical:* Routes the stereo audio bus arriving directly into the Multiplexer's input from **Grid Row 4**; outputs digital silence if Row 4 is unconnected.
    - *Functional:* Commonly used for a third or fourth parallel pedal/modulation chain (e.g., Flanger/Rotary row in a Master Modulation Hub) or an auxiliary piezo/acoustic chain below dual amp rows.
  - **`ROW 5` (ordinal 4):**
    - *Technical:* Routes the stereo audio bus arriving directly into the Multiplexer's input from **Grid Row 5**; outputs digital silence if Row 5 is unconnected.
    - *Functional:* Extends parallel switching to five-lane routing matrices (such as a dedicated 5th modulation/drive/synth row controlled via Scene Controller or Modifier) without consuming extra blocks.
  - **`ROW 6` (ordinal 5):**
    - *Technical:* Routes the stereo audio bus arriving directly into the Multiplexer's input from **Grid Row 6** (bottommost horizontal row of the FM9 grid); outputs digital silence if Row 6 is unconnected.
    - *Functional:* Completes full 6-row switching for Master Modulation/Drive hubs, bottom-row Feedback Return / Looper lanes, or a guaranteed silent/unconnected mute row when left unwired.
  - **`INPUT 1` (ordinal 6):**
    - *Technical:* Directly taps the FM9's primary **Input 1** audio feed (rear 1/4" TS mono "Secret Sauce" instrument input, or S/PDIF/USB if globally reassigned under `SETUP > I/O > Audio > Input 1 Source`) without requiring an `In 1` block wired ahead of the Multiplexer.
    - *Functional:* Choose as Channel A in a compact front-of-grid Multi-Guitar Input Selector for your primary electric guitar; note that direct tapping skips `In 1`'s built-in noise gate (add a downstream `Gate` block or wire `In 1` -> `ROW 1` if you require Input 1's gate and `INPUT_Z`).
  - **`INPUT 2` (ordinal 7):**
    - *Technical:* Directly taps the FM9's rear stereo balanced 1/4" TRS **Input 2** hardware pair (`+20 dBu` max, fixed `1 MΩ`, Left and Right channels) without requiring an `In 2` block on the grid.
    - *Functional:* Ideal for an instant backup/wireless electric guitar (use `Inputmode = LEFT` if plugged mono into In 2 L), an external stereo pedalboard/loop return (`Inputmode = STEREO`), or dual-output magnetic/piezo guitars feeding Left and Right of a single TRS stereo jack (selecting `INPUT 2` + `LEFT` on Ch A and `INPUT 2` + `RIGHT` on Ch B!).
  - **`INPUT 3` (ordinal 8):**
    - *Technical:* Directly taps the FM9's rear stereo balanced 1/4" TRS **Input 3** hardware pair (`+20 dBu` max, fixed `1 MΩ`, Left and Right channels) without requiring an `In 3` block on the grid.
    - *Functional:* Go-to direct tap for a dedicated third instrument (such as an acoustic/piezo guitar or bass), 4-Cable Method tube-amp preamp return switching, or an auxiliary stereo synth/line source (`Inputmode = LEFT` for mono TS jacks, `STEREO` for stereo pairs).
  - **`USB 5/6` (ordinal 9):**
    - *Technical:* Directly taps stereo computer playback channels **USB 5 and 6** arriving over the FM9's 8×8 USB Audio Class 2.0 interface (the standard DAW re-amping/digital playback bus) without requiring a grid Input block or toggling global `Input 1 Source = Digital`.
    - *Functional:* Effortless one-click studio **re-amping**: route your DAW's dry guitar DI track to FM9 USB Out 5/6, flip `Mux 1` to `USB 5/6` (`Inputmode = LEFT` for mono DI or `STEREO` for stereo stems), audition tones live through the entire preset, then flip right back to `INPUT 1` (or `ROW 1`) to play live guitar with zero `SETUP > I/O` menu diving.
  - **`USB 7/8` (ordinal 10):**
    - *Technical:* Directly taps stereo computer playback channels **USB 7 and 8** arriving over the FM9's 8×8 USB Audio interface (the secondary computer-to-grid stereo bus shared with the dedicated `In USB` block) without placing an `In USB` block on the grid.
    - *Functional:* Ideal for toggling a preset between live guitar and computer backing tracks, DAW reference mixes, or stereo synth/drum stems sent on USB 7/8 (`Inputmode = STEREO`) — letting you process or audition DAW audio through FM9 EQ, compression, or room ambience on demand.

---

### `MULTIPLEXER_INPUTMODE` — Label: `"Inputmode"` (pid=1, enum, 4 options)

- **TECHNICAL:** Four-option stereo-to-stereo/dual-mono channel formatter (`STEREO`, `LEFT`, `RIGHT`, `SUM L+R`) positioned immediately downstream of `MULTIPLEXER_INPUTSEL` and upstream of `MULTIPLEXER_LEVEL` and `MULTIPLEXER_PAN`. Determines how the Left and Right legs of the currently selected grid row, hardware input, or USB stereo pair are mapped onto the Multiplexer's stereo output bus. Stored independently per Channel (`A`–`D`).
- **FUNCTIONAL:** Keeps stereo paths wide while preventing single-side audio disasters when switching mono jacks or split TRS cables:
  - Leave on **`STEREO`** whenever switching stereo grid rows (dual Dyna-Cabs, stereo Chorus/Delay/Reverb) or stereo USB/line feeds (`USB 5/6`, `USB 7/8`, stereo `INPUT 2`/`3`).
  - Switch to **`LEFT`** whenever a mono instrument (backup guitar, wireless receiver, piezo, mono DAW DI track on USB Ch 5) plugs into the Left jack of `INPUT 2`, `INPUT 3`, or `USB 5/6` so the signal feeds **both** Left and Right channels symmetrically instead of hard-left only.
  - Switch to **`RIGHT`** to isolate a second mono instrument plugged into the Right jack of `INPUT 2` or `INPUT 3` (letting one stereo jack pair host **two completely separate mono guitars or magnetic + piezo pickups**!).
  - Use **`SUM L+R`** when collapsing a true stereo source (e.g., stereo USB backing track or stereo keyboard/effect row) cleanly to dual-mono before mono downstream processing.
- **INTERDEPENDENCIES:**
  - **Paired directly with `MULTIPLEXER_INPUTSEL`:** Because `Inputmode` is stored per Channel (`A`–`D`), Channel A can tap `INPUT 2` with `Inputmode = LEFT` (Magnetic pickups) while Channel B taps `INPUT 2` with `Inputmode = RIGHT` (Piezo pickup) and Channel C taps `USB 7/8` with `Inputmode = STEREO`!
  - **Governs how `MULTIPLEXER_PAN` behaves:** With `Inputmode = LEFT`, `RIGHT`, or `SUM L+R`, both internal legs carry identical dual-mono audio, so `Pan` acts as a true smooth stereo panner from `-100` to `+100`. With `Inputmode = STEREO`, `Pan` acts as a stereo **balance attenuator** that turns down the opposite channel rather than panning both channels together.
  - **Phase-cancellation caution on `SUM L+R`:** Summing phase-inverted stereo effects (e.g., 2290 Delay or Stereo Enhancer) via `SUM L+R` causes hollow comb filtering or cancellation; select `LEFT` instead for a phase-safe mono collapse.
- **ENUM VALUES:**
  - **`STEREO` (ordinal 0):**
    - *Technical:* Passes both Left and Right channels of the selected source independently (L→L, R→R) with full stereo separation preserved into `Level` and `Pan`.
    - *Functional:* Default setting for all stereo grid rows (post-Cab stereo effects, dual-cab rows, stereo USB tracks, stereo external preamps); never use when tapping a mono 1/4" TS guitar plugged solely into `INPUT 2 L` or `INPUT 3 L` unless you intentionally want left-only audio.
  - **`LEFT` (ordinal 1):**
    - *Technical:* Isolates the Left channel of the selected source, discards the Right channel completely, and duplicates Left identically onto both Left and Right outputs (dual-mono: L→L & R).
    - *Functional:* Mandatory for mono guitars/wireless/piezos plugged into the Left (Mono) jack of `INPUT 2` or `INPUT 3`, isolating the Left side of a split TRS mag/piezo cable, tapping mono DAW DI Channel 5 on `USB 5/6`, or taking a phase-safe mono tap from wide/phase-inverted stereo effects.
  - **`RIGHT` (ordinal 2):**
    - *Technical:* Isolates the Right channel of the selected source, discards the Left channel completely, and duplicates Right identically onto both Left and Right outputs (dual-mono: R→L & R).
    - *Functional:* Mirrors `LEFT` — lets you plug a second independent mono guitar or acoustic piezo into the Right jack of `INPUT 2` or `INPUT 3` (or read mono DAW DI Channel 6 on `USB 5/6`) and center it seamlessly across both stereo outputs.
  - **`SUM L+R` (ordinal 3):**
    - *Technical:* Sums Left and Right channels of the selected source into a centered dual-mono signal (`(L+R)` scaled to prevent a `+6 dB` correlated mono jump) routed equally to both Left and Right outputs.
    - *Functional:* Use to fold a true stereo backing track (`USB 7/8`), stereo external synth (`INPUT 2`/`3`), or stereo grid row cleanly to mono before feeding a mono Amp/Drive/Cab chain or mono PA check; avoid on phase-inverted stereo effects where `LEFT` is phase-safer.

---

### `MULTIPLEXER_LEVEL` — Label: `"Level"` (pid=2, cont `[-80 .. 20 dB]`, linear taper)

- **TECHNICAL:** Transparent, linear-in-dB stereo digital output gain stage spanning `-80.0 dB` to `+20.0 dB` (`0.1 dB` step, default `0.0 dB`), positioned immediately downstream of `MULTIPLEXER_INPUTMODE` and ahead of `MULTIPLEXER_PAN`. Introduces zero nonlinear coloration, compression, or frequency shaping. Stored independently per Channel (`A`–`D`) and assignable to real-time **Modifiers** (e.g., Expression Pedal, Scene Controller, Control Switch).
- **FUNCTIONAL:** One of the Multiplexer's most valuable practical features — **per-channel unity calibration and clean gain staging**:
  - **`0.0 dB` (default):** Pure unity pass-through for already-calibrated grid rows or instruments.
  - **Source Level-Matching (`-12.0` to `+6.0 dB`):** Compensate volume disparities right at the switch point — for example, trim a hot active piezo pickup (`-4.5 dB`), match a louder crunch `Amp 2` or `NAM 2` capture to a clean `Amp 1` (`-1.5` to `-3.0 dB`), lift a vintage low-output backup Strat (`+3.0 dB`) to hit the Amp block identically to a hot humbucker main guitar, or pull down hot DAW backing tracks on `USB 7/8` (`-12.0` to `-6.0 dB`).
  - **Built-in Clean Solo / Effect Compensation (`+1.0` to `+6.0 dB`):** Give a Phaser or Rotary row `+1.0` to `+1.5 dB` to offset perceived mid-scoop when selected, or assign a dedicated `+3.5 dB` Lead channel without adding a separate `VolPan` or `Filter` block.
  - **Extremes (`-80.0 dB` / `+20.0 dB`):** `-80.0 dB` provides virtually silent deep attenuation (though selecting an unwired row or bypassing in `MUTE` mode achieves true `-∞ dB` mute); `+10` to `+20 dB` rescues weak external line feeds or acts as a huge uncolored pre-amp clean boost.
- **INTERDEPENDENCIES:**
  - **Stored per Channel (`A`–`D`):** Lets four different sources share one Multiplexer with four tailored output trims — an advantage over attaching a Modifier solely to `Input Select` (which keeps a single shared `Level` across all switched sources unless you also modify `Level`).
  - **Downstream Gain Staging:** When `Mux` sits **pre-Amp** (e.g., Multi-Guitar Input Selector), boosting `Level` drives the downstream Amp/Drive/NAM block harder (changing saturation, not just loudness); when `Mux` sits **post-Amp/Cab** (e.g., Dual-Amp or `Amp 1` + `NAM 2` switcher), `Level` adjusts pure clean volume without altering amp feel or tone.
  - **Bypassed Behavior:** Completely ignored when the Multiplexer is bypassed (either unity pass-through/row-sum in `THRU` mode or complete silence in `MUTE` mode).

---

### `MULTIPLEXER_PAN` — Label: `"Pan"` (pid=3, cont `[-100 .. 100]`, linear taper)

- **TECHNICAL:** Linear-tapered stereo output **balance attenuator** spanning `-100.0` (hard Left) through `0.0` (centered unity default) to `+100.0` (hard Right) in `0.2` increments (raw firmware range `-1.0 .. +1.0`, labeled **`Balance`** in the Fractal Audio Blocks Guide and FM9-Edit while emitted as `"Pan"` in the FW 13.00 catalog). Moving negative toward `-100` preserves the Left output at unity while progressively attenuating the Right output down to complete silence (`-∞ dB` at `-100`); moving positive toward `+100` preserves Right at unity while progressively attenuating Left to silence. Stored per Channel (`A`–`D`) and assignable to real-time **Modifiers**.
- **FUNCTIONAL:**
  - **`0.0` (default):** Unity center — leave here for standard mono and full-width stereo switching.
  - **Subtle Stereo Trim (`-15` to `+15`):** Corrects slight left/right level asymmetry from stereo dual-cab IR mixes or unbalanced external line feeds on `INPUT 2`/`3`.
  - **Hard Panning (`-100` or `+100`) on Dual-Mono Sources:** When `Inputmode` is `LEFT`, `RIGHT`, or `SUM L+R` (or the selected row is mono-centered), `Pan` smoothly steers the signal hard Left (`-100`) or hard Right (`+100`) — handy for routing an electric guitar row solely to Left Output 1 and an acoustic piezo row solely to Right Output 1 for split-mono FOH mixing!
  - **Dynamic Modulation:** Attach an LFO or Expression Pedal modifier to `Pan` for clean stereo autopanning or foot-swept L/R stereo positioning.
- **INTERDEPENDENCIES:**
  - **Depends critically on `MULTIPLEXER_INPUTMODE`:** Because `MULTIPLEXER_PAN` is a balance attenuator rather than a dual-channel panner, hard-panning a true **`STEREO`** source (`-100` or `+100`) **discards the opposite stereo channel completely** rather than folding L+R onto one side! To move a stereo row intact to one speaker without losing the opposite channel, set `Inputmode = SUM L+R` first (or use a `VolPan` block's `Panl`/`Panr`).
  - **Interacts with Global Output Mode:** Any channel panned hard Right (`+100`) disappears entirely if Global `Setup > I/O > Audio > Output Mode` is set to `Copy L->R`.
  - **Bypassed Behavior:** Ignored whenever the Multiplexer block is bypassed (`THRU` or `MUTE`).

---

### `MULTIPLEXER_BYPASSMODE` — Label: `"Bypass Mode"` (pid=4, enum, 2 options)

- **TECHNICAL:** Two-state enum (`THRU`, `MUTE`) governing audio flow whenever the Multiplexer block is placed in its bypassed state (`MULTIPLEXER_BYPASS`). *(Note: Early 2023 Blocks Guide editions stated that the Multiplexer lacked a bypass mode; FW 13.00 FM9 hardware exposes full `Bypass` and `Bypass Mode` with `THRU` and `MUTE`.)*
- **FUNCTIONAL:** **Critical safety parameter on any multi-row Multiplexer!**
  - In most Multiplexer presets, the block is meant to remain **continuously engaged** across all scenes while you switch its Channels (`A`–`D`) or modify `Input Select`.
  - Setting **`Bypass Mode = MUTE`** is the **strongly recommended defensive default** for every multi-row switcher (dual amps, parallel drives/modulations, `Amp` + `NAM`, Pre/Post-Cab swaps) and every multi-guitar input selector: if you accidentally hit a bypass footswitch or misconfigure a Scene bypass state, the path silences cleanly (or serves intentionally as a dead-silent kill switch / guitar-change mute) instead of blasting all parallel rows together!
  - Choose **`Bypass Mode = THRU`** *only* if (a) you intentionally want bypassing the Multiplexer to act as a **"Combine All Connected Rows" footswitch** (e.g., turning a dual-amp A/B switcher into a simultaneous dual-amp stack on bypass!), or (b) `Mux` sits strictly on a single serial row where bypassing should pass that single row untouched.
- **INTERDEPENDENCIES:**
  - **THE CLASSIC `THRU` ROW-SUMMING TRAP:** On the FM9 layout grid, any bypassed block set to `THRU` acts like a passive wire/shunt connecting its input node directly to its output node — which **sums ALL incoming grid rows connected to its left side at full unity gain**! If `Amp 1` (Row 2) and `Amp 2` (Row 3) — or four parallel modulation rows — feed `Mux 1`, bypassing `Mux 1` with `Bypass Mode = THRU` abruptly sums every connected row together simultaneously, triggering a jarring `+3` to `+6 dB+` volume spike, potential phase cancellation, or instant multi-amp overload!
  - **Direct Hardware / USB Taps Drop Out in `THRU`:** When `Mux` uses direct taps (`INPUT 1`–`3`, `USB 5/6`, `USB 7/8`) with no incoming grid wires, bypassing in `THRU` disconnects the direct tap and passes only whatever (if anything) is wired to the block's left edge (typically silence).
  - **Bypasses `Level`, `Pan`, and `Inputmode`:** Neither `THRU` nor `MUTE` retains `Level` or `Pan` scaling when bypassed.
- **ENUM VALUES:**
  - **`THRU` (ordinal 0):**
    - *Technical:* Turns the bypassed Multiplexer into a passive grid shunt passing — and **summing at unity gain** — every incoming grid row wired directly into the block's left input column, while skipping `Input Select`, `Inputmode`, `Level`, `Pan`, and all direct hardware/USB taps (`INPUT 1`–`3`, `USB 5/6`, `USB 7/8`).
    - *Functional:* **Beware on multi-row switchers!** Use only on single-row serial paths or deliberately as a creative "combine all parallel rows simultaneously" bypass toggle (such as blending both parallel amps together when bypassed); never leave accidentally on a dual-amp or parallel pedalboard selector unless row-summing is intended.
  - **`MUTE` (ordinal 1):**
    - *Technical:* Completely silences both Left and Right outputs (`-∞ dB`) whenever the Multiplexer block is bypassed, blocking all incoming grid rows and all direct hardware/USB sources.
    - *Functional:* **Recommended safe default** for virtually all Multiplexer topologies — prevents catastrophic multi-row summing if accidentally bypassed, protects parallel wet branches from dry bleed, and doubles as an instant dead-silent instrument mute / tuning kill switch.

---

## 4. Interactions Summary

1. **The `Bypass Mode = THRU` Multi-Row Summing Trap:** Never overlook `MULTIPLEXER_BYPASSMODE` when multiple rows wire into a Multiplexer. Leaving it on `THRU` means an accidental bypass sums *every* incoming row simultaneously (`+3` to `+6 dB+` jump, dual-amp clashing, or phase cancellation). Lock `Bypass Mode = MUTE` on all multi-row switchers unless you purposefully want bypass to sum all rows together.
2. **Channels (`A`–`D`) vs. Modifiers on `MULTIPLEXER_INPUTSEL`:**
   - **Use Channels `A`–`D`** when switching 2–4 sources across Scenes that also benefit from independent `Level`, `Pan`, or `Inputmode` calibration (e.g., matching Clean `Amp 1` vs. Crunch `Amp 2` / `NAM 2`, or switching `INPUT 2 LEFT` vs. `INPUT 2 RIGHT` vs. `USB 5/6 STEREO`).
   - **Use a Control Switch (`CS 1–6`) Modifier** on `Input Select` when you want a Scene-independent footswitch (e.g., instant Main Guitar ↔ Backup Guitar or Live Guitar ↔ DAW Re-Amp toggle across *every* scene) — and enable universal **`Scene Ignore = ON`** if using Channels for guitar selection so scene changes never reset your chosen instrument.
   - **Use a Scene Controller (`1`–`4`) Modifier** on `Input Select` when switching **5 or 6 parallel grid rows** (`ROW 1`–`ROW 6`) across Scenes 1–8 (surpassing the 4-Channel ceiling!).
3. **Direct Hardware Tap vs. Dedicated `Input` Block (`In 1`–`3`):** Selecting `INPUT 1`, `INPUT 2`, or `INPUT 3` inside the Multiplexer saves grid blocks and columns, but bypasses the built-in Input Noise Gate and `Input 1` hardware variable impedance (`INPUT_Z`). When you want per-guitar noise gating and `INPUT_Z` analog pickup loading, place `In 1`, `In 2`, and `In 3` on Rows 1–3 feeding `Mux 1` and switch `ROW 1` / `ROW 2` / `ROW 3` instead (or insert a standalone `Gate/Expander` block after `Mux 1`).
4. **`MULTIPLEXER_INPUTMODE` + `MULTIPLEXER_PAN` Stereo Rules:** Always match `Inputmode` to physical jack wiring (`LEFT` for mono guitars on In 2/3 L, `RIGHT` for a second mono guitar or piezo on In 2/3 R, `STEREO` for stereo cabs/effects/USB). Remember that `Pan` is a **stereo balance attenuator**: it pans cleanly on dual-mono (`LEFT`/`RIGHT`/`SUM L+R`) signals, whereas hard-panning a `STEREO` signal discards the opposite channel.
5. **FM9 FW 13.00 Dual-Amp Core Rule (`Amp 1` + `NAM 2` / `NAM 1` + `Amp 2`):** On FM9 FW 13.00, `NAM 1` shares the dedicated DSP core with `Amp 1` and `NAM 2` shares the dedicated DSP core with `Amp 2`. When building a Multiplexer hybrid amp/capture selector, place `Amp 1` + `NAM 2` (or `NAM 1` + `Amp 2`, or `Amp 1` + `Amp 2`, or `NAM 1` + `NAM 2`) on parallel Rows 2 and 3 — never expect three simultaneous amp/NAM engines on one FM9 preset.
6. **Clean Dual-Amp Switching Without DI Bleed:** Feeding parallel active `Amp 1` (Row 2) and `Amp 2` (Row 3) into `Mux 1` eliminates the classic Amp-bypass `THRU` DI-bleed mistake, keeps both amp models warmed up with zero channel-switching transients, and feeds shared downstream stereo `Cab` / `Delay` / `Reverb` blocks with uninterrupted spillover tails!

---

## 5. Recipes

All settings below use exact FW 13.00 `Multiplexer` catalog labels (`Input Select`, `Inputmode`, `Level`, `Pan`, `Bypass Mode`) and units (`dB`).

### Recipe 1: Gapless Dual-Amp A/B Switcher
**Grid Topology:** `In 1` splits to **Row 2** (`Amp 1` — e.g., Clean Fender Twin) and **Row 3** (`Amp 2` — e.g., High-Gain Friedman / Plexi), both kept continuously engaged and wired into `Mux 1` → `Cab 1` → Stereo `Delay 1` → `Reverb 1` → `Out 1`.
```text
Mux 1 — Channel A (Scene 1: Clean Amp 1 on Row 2):
  Input Select = ROW 2
  Inputmode = STEREO
  Level = 0.0 dB
  Pan = 0.0
  Bypass Mode = MUTE

Mux 1 — Channel B (Scene 2: High-Gain Amp 2 on Row 3):
  Input Select = ROW 3
  Inputmode = STEREO
  Level = -1.5 dB
  Pan = 0.0
  Bypass Mode = MUTE
```
- **Why it works:** Both Amp blocks stay continuously engaged so switching Scenes (or toggling `Input Select` via `Control Switch 1` with `Min = ROW 2`, `Max = ROW 3`) switches instantaneously with zero dropout and zero risk of an unmuted `THRU`-bypassed amp blasting raw DI guitar into the Cab. Per-channel `Level` (`-1.5 dB` on Channel B) matches loud crunch output to clean unity cleanly while shared post-Mux Delay and Reverb preserve uninterrupted trails.

---

### Recipe 2: Multi-Guitar Input Selector (Main / Backup Wireless / Acoustic Piezo)
**Grid Topology:** `Mux 1` placed at Column 1 (front of preset) feeding downstream standalone `Gate/Expander` → Effects → `Amp` / `Cab` → `Out 1`. Enable universal `Scene Ignore = ON` on `Mux 1` and assign a dedicated footswitch to cycle `Mux 1` Channels A/B/C (or map `CS 1` to `Input Select` for Main ↔ Backup). *(Tip: If you require independent per-guitar Input Noise Gates and `Input 1` hardware `INPUT_Z`, place `In 1`/`In 2`/`In 3` on Rows 1–3 ahead of `Mux 1` and set Channels A/B/C to `ROW 1`/`ROW 2`/`ROW 3` instead!)*
```text
Mux 1 — Channel A (Main Electric Guitar on Rear In 1):
  Input Select = INPUT 1
  Inputmode = LEFT
  Level = 0.0 dB
  Pan = 0.0
  Bypass Mode = MUTE

Mux 1 — Channel B (Wireless / Backup Electric on Rear In 2 Left):
  Input Select = INPUT 2
  Inputmode = LEFT
  Level = +2.0 dB
  Pan = 0.0
  Bypass Mode = MUTE

Mux 1 — Channel C (Acoustic / Piezo on Rear In 3 Left — or In 2 Right on TRS split):
  Input Select = INPUT 3
  Inputmode = LEFT
  Level = -4.5 dB
  Pan = 0.0
  Bypass Mode = MUTE
```
- **Why it works:** Direct hardware tapping lets one `Mux 1` block switch cleanly between three plugged-in instruments without extra Input blocks or cable swaps, while `Inputmode = LEFT` ensures mono 1/4" TS instruments on stereo `INPUT 2`/`INPUT 3` feed both Left and Right sides symmetrically. Per-channel `Level` (`+2.0 dB` backup trim, `-4.5 dB` hot piezo attenuation) keeps amp gain staging consistent, `Scene Ignore = ON` prevents scene switches from reverting your active guitar mid-song, and `Bypass Mode = MUTE` turns `Mux 1` Bypass into a dead-silent guitar-swap kill switch.

---

### Recipe 3: Parallel Pedalboard Path Selector ("Master Modulation / Drive Hub")
**Grid Topology:** Inspired by Leon Todd's classic Multiplexer routing technique. Split your post-Cab (or pre-Amp for parallel Drives!) path across up to 4–6 parallel rows — e.g., **Row 1** = Dry Shunt, **Row 2** = `Chorus 1`, **Row 3** = `Phaser 1`, **Row 4** = `Rotary 1` (plus optional **Row 5** = `Flanger 1`, **Row 6** = `Tremolo 1`) — all left engaged (`Mix = 100%` or serial blend as desired) and routed directly into `Mux 1` → `Delay` → `Reverb` → `Out 1`.
```text
Mux 1 — Channel A (Dry Bypass Shunt):
  Input Select = ROW 1, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE
Mux 1 — Channel B (Stereo Chorus):
  Input Select = ROW 2, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE
Mux 1 — Channel C (Vintage Phaser with +1 dB mid-dip compensation):
  Input Select = ROW 3, Inputmode = STEREO, Level = +1.0 dB, Pan = 0.0, Bypass Mode = MUTE
Mux 1 — Channel D (Stereo Rotary Speaker with +1.5 dB solo presence):
  Input Select = ROW 4, Inputmode = STEREO, Level = +1.5 dB, Pan = 0.0, Bypass Mode = MUTE
(Optional 5-6 Row Extension: attach Scene Controller 1 Modifier to Input Select across ROW 1..ROW 6)
```
- **Why it works:** Enforces strict "radio-button" mutual exclusivity so switching from Chorus to Phaser or Rotary requires one Multiplexer channel change (never accidentally leaving two clashing modulations or drives stacked together). `Inputmode = STEREO` preserves wide stereo modulation sweeps, per-channel `Level` restores perceived volume dips on phasers/rotaries, and `Bypass Mode = MUTE` prevents an accidental bypass from summing all parallel modulation rows into a phase-cancelled wash.

---

### Recipe 4: Instant Pre-Cab vs. Post-Cab Effect Routing Swap (`Mux 1` + `Mux 2`)
**Grid Topology (single `FX` block + single `Cab 1` block, zero feedback loops):**
- `Amp 1` (Row 2) splits into `VolPan 1` (`Gain = 10.00`, `Level = 0.0 dB`, `Bypass Mode = MUTE`) on Row 2 **and** a dry shunt along Row 3 into `Mux 1` (Row 3 input).
- `Return 1` (Row 1, `Retlevel = 100 %`, `Level = 0.0 dB`, `Bypass Mode = MUTE OUT`) and `VolPan 1` (Row 2) both feed `FX` (e.g., `Phaser 1`, `Rotary 1`, or `Delay 1`) on Row 2.
- `FX` (Row 2) splits into **both** `Mux 1` (Row 2 input) and `Mux 2` (Row 2 input).
- `Mux 1` feeds `Cab 1` (Row 3); `Cab 1` splits into `Mux 2` (Row 3 input) **and** `Send 1` (Row 4, `Sendlevel = 100 %`, `Outlevel = -80.0 dB`, unwired downstream). `Mux 2` feeds `Out 1`.
```text
Scene 1 — Pre-Cab Vintage Routing (Amp 1 -> FX -> Cab 1 -> Out 1):
  Mux 1 (Ch A): Input Select = ROW 2, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE
  Mux 2 (Ch A): Input Select = ROW 3, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE
  Companion Blocks: VolPan 1 = Engaged, Return 1 = Bypassed (MUTE OUT)

Scene 2 — Post-Cab Studio Stereo Routing (Amp 1 -> Cab 1 -> Send 1 -> Return 1 -> FX -> Out 1):
  Mux 1 (Ch B): Input Select = ROW 3, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE
  Mux 2 (Ch B): Input Select = ROW 2, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE
  Companion Blocks: VolPan 1 = Bypassed (MUTE), Return 1 = Engaged (Retlevel = 100 %)
```
- **Why it works:** Uses both FM9 Multiplexer instances (`Mux 1` before `Cab 1`, `Mux 2` after `Cab 1`) plus `Send 1`/`Return 1` and a `VolPan 1` mute gate to flip a single `Phaser`, `Rotary`, `EQ`, or `Delay` block seamlessly between gritty, speaker-filtered **Pre-Cab** coloration and pristine, full-bandwidth **Post-Cab** studio stereo — with zero duplicate effect blocks and guaranteed feedback-loop immunity (`Mux 1` and `Return 1` never form a closed path in either scene; the `~1`-block Send→Return latency occurs strictly in series with no parallel dry bleed).

---

### Recipe 5: Dual-Amp + NAM Hybrid Selector (`Amp 1` + `NAM 2`, FW 13.00)
**Grid Topology:** Exploits FM9 FW 13.00's dual dedicated amp DSP cores (`Amp 1` on Core 1 paired with `NAM 2` on Core 2 — never pair `Amp 1` + `NAM 1`!). Split `In 1` to **Row 2** (`Amp 1` Cygnus X-4 model → `Cab 1` Dyna-Cab) and **Row 3** (`NAM 2` loaded with a Full-Rig `CAB` NAM A2 capture, bypassing `Cab 1` to avoid double speaker filtering!), wiring both rows into `Mux 1` → Stereo `Delay 1` → `Reverb 1` → `Out 1`. *(For DI amp-only NAM captures, simply place `Mux 1` **before** shared `Cab 1` instead!)*
```text
Mux 1 — Channel A (Cygnus X-4 Amp 1 + Dyna-Cab on Row 2):
  Input Select = ROW 2
  Inputmode = STEREO
  Level = 0.0 dB
  Pan = 0.0
  Bypass Mode = MUTE

Mux 1 — Channel B (FW 13.00 NAM 2 Full-Rig Capture on Row 3):
  Input Select = ROW 3
  Inputmode = STEREO
  Level = -2.0 dB
  Pan = 0.0
  Bypass Mode = MUTE

Mux 1 — Channel C (Optional Studio A/B Reference Track on USB 7/8):
  Input Select = USB 7/8
  Inputmode = STEREO
  Level = -8.0 dB
  Pan = 0.0
  Bypass Mode = MUTE
```
- **Why it works:** Pairs a dynamic Cygnus X-4 modeled tube amp (`Amp 1` + `Cab 1`) with an authentic FW 13.00 `NAM 2` Full-Rig capture across the FM9's two amp DSP cores while avoiding muddy double-cab processing. `Mux 1` switches instantaneously between the two completely different amp/cab architectures on one channel change, trims the hotter NAM capture (`-2.0 dB`) to match `Amp 1` loudness seamlessly, and even lets Channel C audition a DAW reference mix via `USB 7/8` on the exact same studio monitors!

---

### Recipe 6: Zero-Menu-Diving Studio Guitar / Re-Amp (`USB 5/6`) / Backing Track Switcher
**Grid Topology:** `In 1` (Row 1, carrying your calibrated `INPUT_Z` and Input Noise Gate) feeds `Mux 1` at Column 2 ahead of `Drive` → `Amp 1` → `Cab 1` → Post-FX → `Out 1`.
```text
Mux 1 — Channel A (Live Guitar via In 1 Gate & Variable Impedance):
  Input Select = ROW 1, Inputmode = STEREO, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE

Mux 1 — Channel B (DAW Dry DI Re-Amping via USB 5/6, Mono Ch 5):
  Input Select = USB 5/6, Inputmode = LEFT, Level = 0.0 dB, Pan = 0.0, Bypass Mode = MUTE

Mux 1 — Channel C (DAW Stereo Stem Processing via USB 7/8):
  Input Select = USB 7/8, Inputmode = STEREO, Level = -6.0 dB, Pan = 0.0, Bypass Mode = MUTE
```
- **Why it works:** Routing live guitar through `In 1` onto `ROW 1` preserves `Input 1`'s hardware variable impedance and built-in noise gate during normal tracking, while flipping `Mux 1` to Channel B (`USB 5/6`, `Inputmode = LEFT`) immediately feeds your DAW's dry DI track straight into the exact same preset for lossless re-amping without ever entering `SETUP > I/O > Audio` to flip `Input 1 Source` between Analog and Digital!

---

## 6. Source Discrepancies

1. **Bypass & `MULTIPLEXER_BYPASSMODE` (`THRU` / `MUTE`) vs. 2023 Blocks Guide:** Earlier editions of the *Fractal Audio Blocks Guide* state that the Multiplexer block has no bypass mode. Authoritative FM9 FW 13.00 hardware metadata (`fm9_fw13_unified_catalog.json`) explicitly exposes both `MULTIPLEXER_BYPASS` (`pid=5`) and **`MULTIPLEXER_BYPASSMODE`** (`pid=4`, options `THRU` and `MUTE`).
2. **`MULTIPLEXER_PAN` Catalog Label (`"Pan"`) vs. Blocks Guide / FM9-Edit (`"Balance"`):** The FW 13.00 binary catalog emits display label `"Pan"` (`min=-100`, `max=100`, `step=0.2`), whereas the *Fractal Audio Blocks Guide* and FM9-Edit refer to this control as `"Balance"`. Functionally it operates as a standard Fractal **stereo balance attenuator** (attenuating the opposite channel when moved off center) rather than a dual-channel panner.
3. **`MULTIPLEXER_INPUTMODE` Label Spelling (`"Inputmode"` vs. `"Input Mode"`):** The FW 13.00 catalog emits the single-word label `"Inputmode"` (preserved byte-identical in XML attributes and recipes) while Fractal manuals format it as `"Input Mode"`.
4. **FM9 Hardware Inputs (`INPUT 1`–`3`) vs. Axe-Fx III (`INPUT 1`–`4`):** The *Fractal Audio Blocks Guide* lists `Input 4` among Multiplexer sources for the rackmount Axe-Fx III. Because the FM9 has three physical analog input sections (`Input 1` mono TS, `Input 2` stereo TRS, `Input 3` stereo TRS), the FM9 FW 13.00 `MULTIPLEXER_INPUTSEL` enum contains exactly **11 options**: `ROW 1`–`ROW 6`, `INPUT 1`–`INPUT 3`, `USB 5/6`, and `USB 7/8` (no `INPUT 4`).
5. **"4 Channels" vs. "6 Input Rows" Community Confusion:** Several third-party YouTube tutorials refer loosely to "6 channels" on the Multiplexer when describing its **6 grid row inputs (`ROW 1`–`ROW 6`)**. On FM9 FW 13.00, every Multiplexer block has **`4` Channels (`A`, `B`, `C`, `D`)** selectable per Scene, and **`6` grid row inputs** (plus 5 direct hardware/USB taps = 11 total selectable sources; access all 6 rows across Scenes via a Scene Controller or Modifier on `Input Select`).
6. **Prior Universal-Fallback Doc Mismatch in Catalog:** Before block-specific XML documentation, `fm9_fw13_unified_catalog.json` mistakenly attached generic stereo `LEFT/RIGHT/SUM L+R` fallback text to `MULTIPLEXER_INPUTSEL` (due to suffix matching on `INPUTSEL`), whereas `MULTIPLEXER_INPUTSEL` actually selects among the 11 row/hardware/USB sources and `MULTIPLEXER_INPUTMODE` handles `STEREO`/`LEFT`/`RIGHT`/`SUM L+R`. This dossier and `Multiplexer.xml` supersede that generic fallback with exact hardware-grounded documentation.

---

## 7. Sources

### Tier 1 — Official Fractal Audio Documentation & Wiki
- [Fractal Audio Blocks Guide — Multiplexer Block (Official PDF)](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf)
- [Fractal Audio FM9 Owner's Manual — Grid Routing, Scenes, Channels, Modifiers & 8x8 USB Audio (Official PDF)](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf)
- [Fractal Audio Wiki — Multiplexer Block](https://wiki.fractalaudio.com/wiki/index.php?title=Multiplexer_block)
- [Fractal Audio Wiki — Mixer Block (Multiplexer vs. Mixer Comparison)](https://wiki.fractalaudio.com/wiki/index.php?title=Mixer_block)
- [Fractal Audio Wiki — Firmware Release Notes FM9 (FW 13.00 NAM Player & Core Allocation)](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9)

### Tier 2 — Fractal Audio Forum & Expert Demonstrations
- [Fractal Audio Forum — Multiplexer Routing, Dual-Amp Switching & Modifier Control Discussions](https://forum.fractalaudio.com/)
- Leon Todd ("Tuesday Tone Tip" — Multiplexer 6-Row Master Modulation Hub & Seamless Parallel Switching)
- Cooper Carter (Fractal Audio Masterclass — Gapless Dual-Amp Switching, Multi-Guitar Input Routing & Bypass Mode Hygiene)

### Tier 3 — General Audio / DSP Routing Engineering References
- Standard stereo balance attenuation vs. dual-channel panning transfer functions (`L/R` attenuation law vs. pan-pot summing) and zero-loop signal-graph switching principles.
