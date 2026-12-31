# FM9 Block Dossier: Mixer (`MIXER`) — Firmware 13.00

- **Block Family:** `MIXER` (`Mixer`, Grid label `Mix`, Max instances: `4` — `Mixer 1`–`Mixer 4`; `sectionId=28`, effect IDs `126, 127, 128, 129`; `4` channels `A–D` per instance)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative binary-mined catalog inventory: `0` sub-types, `22` controllable parameters excluding `MIXER_BYPASS` and scene-ignore utilities)
- **CPU Footprint:** Lightweight general-purpose routing utility (`~0.8%–1.2%` / `~1%` CPU on the FM9 main effects DSP; fractional-sample micro-delays add negligible overhead)
- **Block Type:** 6-row stereo summing bus, mid-grid parallel wet/dry and dual-amp blender, modifier-driven crossfader, stereo-to-mono downmixer, and sub-sample (`0.0–64.0` samples at `48 kHz`) parallel phase/latency alignment utility

---

## 1. Overview

The Fractal Audio FM9 **Mixer** block (`Mixer 1`–`Mixer 4`, grid label `Mix`) is a dedicated **6-row stereo summing console** that can be placed anywhere inside columns 2–14 of the FM9's 14×6 stereo grid. Each of its six stereo input strips is **hard-wired 1:1 to horizontal Grid Rows 1 through 6** of the column immediately to the left of the Mixer block—providing independent linear **Gain (`0 .. 100 %`, true infinite mute at `0%`)**, stereo **Balance/Pan (`-100 .. +100`)**, and high-resolution **micro-Delay (`0.0 .. 64.0` samples at `48 kHz`, `0.1`-sample step)** per row, followed by a master **Stereo/Mono Mode** downmixer, **Master (`-80 .. +20 dB`)** output trim, master **Pan (`-100 .. +100`)**, and **Bypass Mode (`THRU` / `MUTE`)**.

While the FM9's `Output` blocks already contain a zero-extra-CPU 6-row mixer at the very end of the grid, the dedicated `Mixer` block solves five critical signal-engineering problems that `Output` and `Multiplexer` cannot:
1. **Mid-Grid Parallel Recombination:** Merge multiple parallel paths (e.g., dual amps, Amp + NAM Player, parallel Drive + Clean, or parallel pre-delay modulation lanes) *upstream* of shared stereo Cab, Delay, Reverb, Enhancer, or Looper blocks—saving DSP by feeding one shared stereo post-FX chain.
2. **True `0%` Row Silencing & Smooth Expression Crossfades:** Unlike `Output` row faders (which floor at `-20 dB` attenuation rather than silence), `MIXER_GAIN1..6` scales all the way to **`0.0 %` (`-∞ dB` full mute)** and accepts Fractal Modifiers (Expression Pedals, LFOs, Envelope Followers, Scene Controllers), enabling glitch-free crossfades between parallel amps, acoustic/electric rigs, or dry and ambient wash lanes.
3. **Sub-Sample Parallel Phase & Latency Alignment (`MIXER_DELAY1..6`):** Introduced in FM9 Firmware 12.00 (parity with Axe-Fx III FW 32.00) and carried forward into FW 13.00, each row offers `0.0` to `64.0` samples (`0.000` to `1.333 ms` at `48 kHz` in `0.1`-sample / `2.08 µs` increments) of micro-delay to align parallel processing latencies (e.g., `Amp` vs. `NAM Player`, oversampled `Drive` vs. clean dry shunt, mismatched Cab IRs, or magnetic + piezo pickups) and eliminate midrange comb-filtering notches.
4. **4-Channel Scene Sub-Mixing (`A–D`):** Store four distinct mix ratios, pan spreads, mono/stereo folds, and active-row mutes inside a single `Mixer` instance and recall them instantaneously across FM9 Scenes without altering amp gain structure or bypassing parallel time-based FX.
5. **Preset-Level Stereo-to-Mono Downmixing (`MIXER_MODE = MONO`):** Collapse a stereo sub-mix or dedicated monitor send (`Out 2`/`Out 3`) to mono right on the grid—without touching global I/O Output Mode—or flip momentarily to `MONO` as a surgical phase-coherence audit while dialing `Delay 1..6`.

### Hard-Wired 6-Row Grid Mapping Architecture

Every input channel of the FM9 Mixer block corresponds strictly to the **source row in the immediately preceding grid column**—regardless of which horizontal row the Mixer block itself occupies:

| Mixer Strip | Grid Source Row (Preceding Column) | Level Control (`0..100 %`) | Stereo Position (`-100..+100`) | Micro-Delay (`0..64` samples) |
| :--- | :--- | :--- | :--- | :--- |
| **Channel 1** | Grid **Row 1** (top row) | `Gain 1` (`MIXER_GAIN1`, pid=0) | `Pan 1` (`MIXER_PAN1`, pid=6) | `Delay 1` (`MIXER_DELAY1`, pid=17) |
| **Channel 2** | Grid **Row 2** | `Gain 2` (`MIXER_GAIN2`, pid=1) | `Pan 2` (`MIXER_PAN2`, pid=7) | `Delay 2` (`MIXER_DELAY2`, pid=18) |
| **Channel 3** | Grid **Row 3** | `Gain 3` (`MIXER_GAIN3`, pid=2) | `Pan 3` (`MIXER_PAN3`, pid=8) | `Delay 3` (`MIXER_DELAY3`, pid=19) |
| **Channel 4** | Grid **Row 4** | `Gain 4` (`MIXER_GAIN4`, pid=3) | `Pan 4` (`MIXER_PAN4`, pid=9) | `Delay 4` (`MIXER_DELAY4`, pid=20) |
| **Channel 5** | Grid **Row 5** | `Gain 5` (`MIXER_GAIN5`, pid=4) | `Pan 5` (`MIXER_PAN5`, pid=10) | `Delay 5` (`MIXER_DELAY5`, pid=21) |
| **Channel 6** | Grid **Row 6** (bottom row) | `Gain 6` (`MIXER_GAIN6`, pid=5) | `Pan 6` (`MIXER_PAN6`, pid=11) | `Delay 6` (`MIXER_DELAY6`, pid=22) |

**Routing Rules to Remember:**
- **Diagonal cables keep their source row number:** If a `Delay` block on Row 1 connects diagonally down into a `Mixer` sitting on Row 3, that signal STILL enters **Channel 1** (`Gain 1`, `Pan 1`, `Delay 1`), NOT Channel 3.
- **Empty rows still count:** If Row 1 and Row 3 feed the Mixer while Row 2 is blank, Row 1 hits Channel 1 and Row 3 hits Channel 3; Channel 2 simply receives silence.
- **Upstream merges collapse channels:** If Row 1 and Row 2 merge onto a single shunt on Row 2 *before* reaching the Mixer, both signals arrive together on **Channel 2** (`Gain 2`), and `Gain 1` has no effect. Always connect parallel lanes directly into the Mixer's left input column!
- **All six inputs are stereo:** Even mono-processing upstream blocks (like `Drive` or `Amp`) transmit dual-channel stereo buses on the FM9 grid into the Mixer's stereo input strips.

### Architectural Trade-Offs: `Mixer` vs. `Output` Row Mixer vs. `Multiplexer` (`MUX`)

| Capability | **`Mixer` (`MIXER`)** | **`Output` Row Mixer (`OUTPUT`)** | **`Multiplexer` (`MUX`)** |
| :--- | :--- | :--- | :--- |
| **Instances & CPU (FM9)** | `4` instances (`~1%` CPU each) | `3` hardware-bound (`Out 1–3`, `0` extra CPU) | `2` instances (`~1%` CPU each) |
| **Grid Placement** | Anywhere (cols `2–14`), mid-grid before shared FX/Cab/Out | Terminal output exit (feeds physical jacks / USB / S/PDIF) | Anywhere on grid (can also tap raw `In 1–3` & `USB 5–8` directly) |
| **Simultaneous Row Blending** | **Yes** (up to 6 stereo rows summed simultaneously) | **Yes** (up to 6 stereo rows summed simultaneously) | **No** (strict 1-of-N selector switch; one source at a time) |
| **True Per-Row Silence (`-∞ dB`)** | **Yes** (`Gain 1..6 = 0.0 %` = complete mute) | **No** (`Level 1..6` bottoms out at `-20.0 dB` residual audio) | **Yes** (unselected rows/inputs completely disconnected) |
| **Per-Row Micro-Delay Alignment** | **Yes** (`Delay 1..6`: `0.0–64.0` samples / `0–1.333 ms`) | **No** | **No** |
| **Block-Level Mono Downmix** | **Yes** (`Mode = MONO` vs. `STEREO`) | **No** (uses Global `Setup > I/O > Audio` Output Mode) | **Yes** (`Inputmode = SUM L+R`, `LEFT`, `RIGHT`, `STEREO`) |
| **Per-Scene Level Trims** | Via Channels `A–D` (`Master` / `Gain 1..6`) | Dedicated `Scene 1–8` (`-20 .. +20 dB`) | Via Channels `A–D` (`Level`) |
| **Best Use Case** | Mid-grid wet/dry buses, dual-amp/NAM blending & phase alignment, expression-pedal crossfades, selective mono collapse | Zero-CPU final-stage parallel mixing & per-scene solo boosts when full row mute and micro-delay aren't needed | Glitch-free 1-of-N instrument/row switching (Magnetic vs. Piezo, selecting 1 of 4 amps/drives with zero blend) |

---

## 2. Sub-types

The `MIXER` block family has **no sub-types** (`subtypes = 0` in the FW 13.00 catalog). All four instances (`Mixer 1`–`Mixer 4`) are DSP-identical, each offering 4 independent channels (`A–D`) and exposing the exact same 22 FW 13.00 parameters.

---

## 3. Parameters

All **22** controllable FW 13.00 parameters from the authoritative binary-mined hardware catalog:

---

### Shared Mechanics: Per-Row Input Gains (`MIXER_GAIN1` .. `MIXER_GAIN6`)

All six per-row gain controls (`pid=0..5`, `0.0 .. 100.0 %`, linear taper, `0.1 %` step, raw `0.0 .. 1.0`, default `100.0 %` on connected rows or `0.0 %` depending on template—typically initialized to `100.0 %`) share identical linear-amplitude DSP scaling while mapping **1:1 to Grid Rows 1–6** immediately to the left of the Mixer block:
- **Linear Voltage Scaling (`0–100 %` to dB Mapping):** Because `Gain 1..6` uses a linear amplitude multiplier (`raw 0.0 .. 1.0`) rather than a logarithmic dB fader:
  - `100.0 %` = **`0.0 dB`** (unity pass-through; maximum per-row gain—no boost above unity at the input strip; use `MIXER_MASTER` for up to `+20 dB` boost).
  - `70.7 %` ≈ **`-3.0 dB`** (exact equal-power midpoint when crossfading two *uncorrelated* signals such as two different amps, dual cabs, or dry + wet ambience).
  - `50.0 %` = **`-6.02 dB`** (exact equal-amplitude midpoint when summing two *phase-locked, correlated* signals so their sum stays at `0 dB` unity).
  - `25.0 %` = **`-12.04 dB`** (useful wet-return region for subtle ambient delays/reverbs).
  - `10.0 %` = **`-20.0 dB`** (subtle parallel shimmer/bed; notice the bottom `0–25%` of travel covers a wide perceptual dynamic range!).
  - **`0.0 %` = `-∞ dB` (true infinite mute):** Completely silences that row with zero bleed—the decisive advantage over the `Output` block's `-20 dB` row-level floor.
- **Gain Staging & Summing Headroom:** Summing two rows at `100%` adds up to `+3 dB` (uncorrelated signals like dual cabs/reverb) or `+6 dB` (identical correlated signals). Either pull each row down (`50%–75%`) or trim `MIXER_MASTER` (`-2.5` to `-6.0 dB`) to keep the FM9 Preset Leveling VU meter centered at `0 dB`.
- **Channels & Modifiers:** Every `Gain 1..6` parameter is stored independently per Mixer **Channel (`A–D`)** and supports **Fractal Modifiers** (Expression Pedals, LFOs, Envelope Followers, Scene Controllers) for smooth real-time crossfading. When crossfading uncorrelated rows with one expression pedal (`Row 1: 100% -> 0%`, `Row 2: 0% -> 100%`), bump the Modifier **Mid** parameter up to ~`65–70 %` on both curves so the pedal midpoint sits near `70.7%` (`-3 dB` each), preventing an audible volume dip halfway through the sweep.

#### `MIXER_GAIN1` — Label: `"Gain 1"` (pid=0, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear-taper digital input amplitude multiplier (`0.0 %` = `-∞ dB` full mute to `100.0 %` = `0.0 dB` unity, `0.1 %` step, raw `0.0 .. 1.0`) scaling the stereo signal arriving directly into the Mixer from **Grid Row 1** of the preceding column prior to stereo summing.
- **FUNCTIONAL:** Leave at `100.0 %` when Row 1 carries a primary amp, dry guitar lane, or top-row instrument input; pull down to `50%–75%` when blending Row 1 simultaneously against a parallel Row 2 amp/drive, or set to `0.0 %` to completely mute Row 1 in specific Mixer Channels (`A–D`) for seamless scene switching without bypassing upstream amps or losing reverb/delay spillover.
- **INTERDEPENDENCIES:** Paired directly with `Pan 1` (`MIXER_PAN1`) and `Delay 1` (`MIXER_DELAY1`) on Grid Row 1; sums with `Gain 2`–`Gain 6` upstream of `Mode` (`MIXER_MODE`), `Master` (`MIXER_MASTER`), and master `Pan` (`MIXER_PAN`). Inactive if no cable enters the Mixer directly from Row 1. Bypassed completely (passing Row 1 at unity) if the Mixer is bypassed in `THRU` mode. Accepts Modifiers for crossfading against `Gain 2`–`Gain 6`.

#### `MIXER_GAIN2` — Label: `"Gain 2"` (pid=1, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear-taper digital input amplitude multiplier (`0.0 %` = `-∞ dB` full mute to `100.0 %` = `0.0 dB` unity, `0.1 %` step, raw `0.0 .. 1.0`) scaling the stereo signal arriving directly into the Mixer from **Grid Row 2** of the preceding column prior to stereo summing.
- **FUNCTIONAL:** Because Row 2 is the canonical home of the primary dry `In 1 -> Amp -> Cab` path in most FM9 presets (or the second amp in a Row 1 / Row 2 dual-amp layout), `Gain 2` commonly stays anchored at `100.0 %` as the dry reference—or sweeps inversely (`0% -> 100%`) against `Gain 1` (`100% -> 0%`) under an expression pedal to morph seamlessly between two amps or clean and driven lanes.
- **INTERDEPENDENCIES:** Paired with `Pan 2` (`MIXER_PAN2`) and `Delay 2` (`MIXER_DELAY2`) on Grid Row 2; sums into `MIXER_MODE`, `MIXER_MASTER`, and `MIXER_PAN`. Only active when a cable connects directly from Row 2 into the Mixer's input; ignored if Row 2 merges into another row upstream. Accepts Modifiers and stores per Channel (`A–D`).

#### `MIXER_GAIN3` — Label: `"Gain 3"` (pid=2, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear-taper digital input amplitude multiplier (`0.0 %` = `-∞ dB` full mute to `100.0 %` = `0.0 dB` unity, `0.1 %` step, raw `0.0 .. 1.0`) scaling the stereo signal arriving directly into the Mixer from **Grid Row 3** of the preceding column prior to stereo summing.
- **FUNCTIONAL:** Frequently serves as either the main center-grid dry path (`100.0 %`) or the first parallel 100%-wet effect return lane (e.g., stereo Delay or Pitch Detune below a Row 2 dry chain), where `20.0%–50.0%` (`-14` to `-6 dB`) blends crisp wet repeats cleanly beneath dry pick attack. Setting `Gain 3 = 0.0 %` in dry rhythm Channels (`A–D`) kills that wet lane cleanly.
- **INTERDEPENDENCIES:** Paired with `Pan 3` (`MIXER_PAN3`) and `Delay 3` (`MIXER_DELAY3`) on Grid Row 3. When Row 3 hosts parallel time-based FX, set those upstream blocks to `Mix = 100 %` (or `Kill Dry = ON`) so `Gain 3` adjusts purely wet signal without duplicating dry guitar (`+6 dB` jump / comb filtering). Note that cutting `Gain 3` to `0%` post-delay cuts off tails immediately—to preserve spillover trails when turning off a parallel delay, mute its *input* (`Bypass Mode = MUTE FX IN`/`MUTE IN` or upstream `Input Gain`) rather than dropping `Gain 3` to `0%`.

#### `MIXER_GAIN4` — Label: `"Gain 4"` (pid=3, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear-taper digital input amplitude multiplier (`0.0 %` = `-∞ dB` full mute to `100.0 %` = `0.0 dB` unity, `0.1 %` step, raw `0.0 .. 1.0`) scaling the stereo signal arriving directly into the Mixer from **Grid Row 4** of the preceding column prior to stereo summing.
- **FUNCTIONAL:** Ideal for a secondary parallel wet return (such as stereo Reverb, Plex Delay, or Shimmer running parallel to a Row 3 Delay, typically dialed `15.0%–45.0%` / `-16.5` to `-7 dB`), a second Amp/NAM lane in wider vertical grid layouts, or an acoustic piezo/body-IR channel (`60%–100%`) crossfaded with magnetic pickups.
- **INTERDEPENDENCIES:** Paired with `Pan 4` (`MIXER_PAN4`) and `Delay 4` (`MIXER_DELAY4`) on Grid Row 4; sums with all other rows into `MIXER_MODE`, `MIXER_MASTER`, and `MIXER_PAN`. Because `0.0 %` is true silence (unlike `Output`'s `-20 dB` floor), assigning an Expression Pedal modifier (`0%` heel to `60%` toe) to `Gain 4` creates completely silent-at-heel ambient pad or shimmer swells (keeping in mind post-effect placement scales decaying tails too).

#### `MIXER_GAIN5` — Label: `"Gain 5"` (pid=4, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear-taper digital input amplitude multiplier (`0.0 %` = `-∞ dB` full mute to `100.0 %` = `0.0 dB` unity, `0.1 %` step, raw `0.0 .. 1.0`) scaling the stereo signal arriving directly into the Mixer from **Grid Row 5** of the preceding column prior to stereo summing.
- **FUNCTIONAL:** Well suited to lower-grid specialty lanes in dense FM9 presets—such as Synth drones, MultiTap/Crystal ambient beds (`10%–40%`), or an auxiliary `Input 2`/`Input 3` feed—kept visually separated from core guitar rows above and cleanly muted (`0.0 %`) in scenes where the texture is inactive.
- **INTERDEPENDENCIES:** Paired with `Pan 5` (`MIXER_PAN5`) and `Delay 5` (`MIXER_DELAY5`) on Grid Row 5; sums into `MIXER_MODE`, `MIXER_MASTER`, and `MIXER_PAN`. Inactive unless Row 5 connects directly into the Mixer's input; stored per Channel (`A–D`) and accepts Modifiers.

#### `MIXER_GAIN6` — Label: `"Gain 6"` (pid=5, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Linear-taper digital input amplitude multiplier (`0.0 %` = `-∞ dB` full mute to `100.0 %` = `0.0 dB` unity, `0.1 %` step, raw `0.0 .. 1.0`) scaling the stereo signal arriving directly into the Mixer from **Grid Row 6** (the bottom row of the FM9's 14×6 grid) prior to stereo summing.
- **FUNCTIONAL:** Commonly reserved for bottom-row Feedback Return (`Return`) loops, dedicated Looper playback chains, parallel sub-octave bass layers, or ambient drone pads (`15%–100%`), keeping utility routing neatly tucked along the bottom of the grid while retaining full `0.0 %` mute isolation per channel.
- **INTERDEPENDENCIES:** Paired with `Pan 6` (`MIXER_PAN6`) and `Delay 6` (`MIXER_DELAY6`) on Grid Row 6; sums into `MIXER_MODE`, `MIXER_MASTER`, and `MIXER_PAN`. Inactive unless Row 6 terminates directly into the Mixer block; stored per Channel (`A–D`) and accepts Modifiers.

---

### Shared Mechanics: Per-Row Stereo Balance / Pan (`MIXER_PAN1` .. `MIXER_PAN6`)

All six per-row stereo positioning controls (`pid=6..11`, `-100.0 .. +100.0`, linear taper, `0.2` step, default `0.0`; labeled `"Pan 1"`–`"Pan 6"` in the FW 13.00 catalog and often called `Balance 1`–`Balance 6` in the Fractal Blocks Guide) share identical stereo balance mechanics:
- **Stereo Balance Law (`-100` Left to `+100` Right):**
  - At **`0.0` (Center)**, both Left and Right channels of Row `N` pass at equal unity gain (`L = 1.0`, `R = 1.0`).
  - Turning left toward **`-100.0`** progressively attenuates the **Right** channel down to complete silence while preserving the **Left** channel at unity (`L = 1.0`, `R = 0.0`).
  - Turning right toward **`+100.0`** progressively attenuates the **Left** channel down to complete silence while preserving the **Right** channel at unity (`L = 0.0`, `R = 1.0`).
- **Mono vs. Stereo Row Behavior (Crucial Distinction):**
  - On a **mono-centered row** (identical L and R content, e.g., a single `Amp`, `Drive`, or `NAM Player` block), `Pan N` behaves identically to a conventional mono panpot—smoothly steering the signal anywhere from hard Left (`-100`) to hard Right (`+100`).
  - On a **true stereo row** (distinct L and R content, e.g., stereo `Cab`, Ping-Pong `Delay`, stereo `Chorus`, or `Enhancer`), `Pan N` acts strictly as a **stereo balance / side-isolation control**: turning to `-100` passes *only* that row's Left side and discards its Right side (rather than folding both sides onto the Left bus). Engineers exploit this deliberately to peel off just the Left channel (`Pan N = -100`) of a wide stereo Chorus or Delay before summing to `MONO`, eliminating stereo-collapse phase cancellation!
- **Downstream Stacking & Mono Warning:** All six `Pan 1..6` controls sit upstream of `MIXER_MODE`, master `Pan` (`MIXER_PAN`), and downstream mono-input blocks (e.g., an `Amp` block set to `Input Select = LEFT` will completely drop any upstream row hard-panned `+100` Right!). Likewise, if Global `Setup > I/O > Audio > Output Mode` is set to `Copy L->R`, hard-right (`+100`) rows disappear completely at the physical jacks.

#### `MIXER_PAN1` — Label: `"Pan 1"` (pid=6, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Linear-taper stereo balance/pan control (`-100.0` full Left / Right silenced, `0.0` center unity default, `+100.0` full Right / Left silenced; `0.2` step) operating on the stereo signal entering the Mixer directly from **Grid Row 1**.
- **FUNCTIONAL:** Leave at `0` for centered mono or full-width stereo chains. In dual-amp or dual-NAM stereo presets, pan Row 1 left (`-50` to `-100`) opposite Row 2 (`+50` to `+100`) for massive double-tracked separation, or hard-pan `-100` to isolate Row 1 exclusively to the Left bus (e.g., routing Electric Left and Acoustic Piezo Right into a shared stereo `Cab` or `Out 1`).
- **INTERDEPENDENCIES:** Paired with `Gain 1` (`MIXER_GAIN1`) and `Delay 1` (`MIXER_DELAY1`) on Row 1; stacks upstream of `Mode` (`MIXER_MODE`), master `Pan` (`MIXER_PAN`), and any downstream block's `Input Select` (a downstream `LEFT`-only block or `Copy L->R` output drops Row 1 if panned `+100`). Setting `Pan 1 = -100` with master `Pan = +100` cancels Row 1 to silence. Stored per Channel (`A–D`) and accepts Modifiers.

#### `MIXER_PAN2` — Label: `"Pan 2"` (pid=7, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Linear-taper stereo balance/pan control (`-100.0` full Left, `0.0` center unity default, `+100.0` full Right; `0.2` step) operating on the stereo signal entering the Mixer directly from **Grid Row 2**.
- **FUNCTIONAL:** Leave centered at `0` when Row 2 holds your primary dry amp chain. In dual-amp stereo spreads, pan Row 2 opposite Row 1 (`+50` to `+100` against Row 1's `-50` to `-100`), or pair `+85` with a subtle `Delay 2` micro-ITD offset (`25–45` samples) for an expansive dual-mono stereo stage.
- **INTERDEPENDENCIES:** Paired with `Gain 2` (`MIXER_GAIN2`) and `Delay 2` (`MIXER_DELAY2`) on Row 2; stacks upstream of `MIXER_MODE` and master `Pan` (`MIXER_PAN`). Ensure any shared downstream `Cab`, `Delay`, or `Reverb` block preserves stereo separation (`Cab Input Mode = Stereo`) when panning Row 1 and Row 2 apart; a mono downstream block collapses the spread. Stored per Channel (`A–D`) and accepts Modifiers.

#### `MIXER_PAN3` — Label: `"Pan 3"` (pid=8, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Linear-taper stereo balance/pan control (`-100.0` full Left, `0.0` center unity default, `+100.0` full Right; `0.2` step) operating on the stereo signal entering the Mixer directly from **Grid Row 3**.
- **FUNCTIONAL:** Keep centered at `0` when Row 3 hosts a stereo Delay or Reverb return so ping-pong echoes and stereo diffusion remain balanced. Offset asymmetrically (`-40` to `-80` or `+40` to `+80`) to place a mono parallel delay or slapback opposite a Row 4 reverb/detune lane, or hard-pan `-100` on a stereo modulation row feeding a `Mode = MONO` monitor sub-mix to grab one clean side without stereo-sum phase cancellation.
- **INTERDEPENDENCIES:** Paired with `Gain 3` (`MIXER_GAIN3`) and `Delay 3` (`MIXER_DELAY3`) on Row 3; stacks upstream of `MIXER_MODE` and `MIXER_PAN`. Inactive unless Row 3 connects directly to the Mixer; supports LFO or Expression Pedal modifiers for dynamic auto-panning of a single parallel layer.

#### `MIXER_PAN4` — Label: `"Pan 4"` (pid=9, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Linear-taper stereo balance/pan control (`-100.0` full Left, `0.0` center unity default, `+100.0` full Right; `0.2` step) operating on the stereo signal entering the Mixer directly from **Grid Row 4**.
- **FUNCTIONAL:** Leave at `0` for full stereo Reverb, Plex, or Shimmer returns on Row 4; offset opposite Row 3 (e.g., `+60` vs. Row 3's `-60`) to carve distinct left/right space for two mono parallel effects (such as micro-pitch on one side and slapback delay on the other) around a center-panned dry guitar on Row 2.
- **INTERDEPENDENCIES:** Paired with `Gain 4` (`MIXER_GAIN4`) and `Delay 4` (`MIXER_DELAY4`) on Row 4; stacks upstream of `MIXER_MODE` and `MIXER_PAN`. Inactive unless Row 4 feeds the Mixer directly; stored per Channel (`A–D`) and supports Modifiers.

#### `MIXER_PAN5` — Label: `"Pan 5"` (pid=10, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Linear-taper stereo balance/pan control (`-100.0` full Left, `0.0` center unity default, `+100.0` full Right; `0.2` step) operating on the stereo signal entering the Mixer directly from **Grid Row 5**.
- **FUNCTIONAL:** Leave centered at `0` for stereo Synth pads, auxiliary returns, or ambient layers on Row 5, or steer off-center (`±35` to `±100`) to tuck a drone or secondary instrument out of the center guitar pocket—or isolate a mono utility/cue stream exclusively to one side of a stereo bus.
- **INTERDEPENDENCIES:** Paired with `Gain 5` (`MIXER_GAIN5`) and `Delay 5` (`MIXER_DELAY5`) on Row 5; stacks upstream of `MIXER_MODE` and `MIXER_PAN`. Active only when Row 5 connects directly into the Mixer; stored per Channel (`A–D`) and supports Modifiers.

#### `MIXER_PAN6` — Label: `"Pan 6"` (pid=11, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Linear-taper stereo balance/pan control (`-100.0` full Left, `0.0` center unity default, `+100.0` full Right; `0.2` step) operating on the stereo signal entering the Mixer directly from **Grid Row 6**.
- **FUNCTIONAL:** Keep centered at `0` for stereo Looper, Feedback Return (`Return`), or bottom-row ambient washes, or hard-pan `-100` / `+100` to assign a bottom-row mono cue, click, or sub-octave voice strictly to one leg of a split-mono downstream bus.
- **INTERDEPENDENCIES:** Paired with `Gain 6` (`MIXER_GAIN6`) and `Delay 6` (`MIXER_DELAY6`) on Row 6; stacks upstream of `MIXER_MODE` and `MIXER_PAN`. Active only when Row 6 terminates directly into the Mixer; stored per Channel (`A–D`) and supports Modifiers.

---

### Master Output Stage, Output Mode & Bypass (`MIXER_MASTER`, `MIXER_PAN`, `MIXER_MODE`, `MIXER_BYPASSMODE`)

#### `MIXER_MASTER` — Label: `"Master"` (pid=12, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Post-summing master digital gain fader calibrated from `-80.0 dB` (effective full mute) through `0.0 dB` (unity, default) up to `+20.0 dB` (clean digital boost) in `0.1 dB` linear steps, applied uniformly to the combined 6-row stereo or mono output of the Mixer block.
- **FUNCTIONAL:** Leave at **`0.0 dB`** when passing a single unity row (`Gain N = 100%`). When blending two or more parallel rows simultaneously (e.g., dual amps or wet/dry buses), trim `Master` down by **`-2.0` to `-6.0 dB`** to offset acoustic/electrical summing gain (`+3 dB` uncorrelated to `+6 dB` correlated) so downstream blocks and the FM9 Preset Leveling VU meter stay anchored at `0 dB` with zero unintended gain jumps. Also works cleanly as a per-channel (`A–D`) solo lift (`+3.0 dB`) or an expression-pedal master wet-bus fader when the Mixer sums parallel FX rows exclusively.
- **INTERDEPENDENCIES:** Multiplies the summed output of all six `Gain 1..6` strips (`Output Level = 20·log10(sum of scaled rows) + Master dB`). Because `Gain 1..6` top out at `100%` (`0 dB` unity), `MIXER_MASTER` is the Mixer's *only* gain-boost control (up to `+20 dB`). Ignored completely if the Mixer block is bypassed (`THRU` passes incoming rows at unity; `MUTE` silences output). Stored independently per Channel (`A–D`) and accepts Modifiers.

#### `MIXER_PAN` — Label: `"Pan"` (pid=13, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Post-summing master stereo balance control spanning `-100.0` (full Left; Right attenuated to silence) through `0.0` (equal Left & Right unity, default) to `+100.0` (full Right; Left attenuated to silence) in `0.2` steps, acting on the entire composite output of the Mixer block.
- **FUNCTIONAL:** Keep centered at **`0`** for virtually all stereo and mono presets. Nudge subtly (`±5` to `±15`) to trim an asymmetric dual-amp stereo image without re-dialing every row, or push hard to `-100` / `+100` when using the Mixer to pack a multi-row sub-mix exclusively onto the Left or Right leg of a downstream stereo bus (e.g., sending a sub-mix into Left-only of a stereo `Cab` or `Out 2` jack).
- **INTERDEPENDENCIES:** Stacks downstream of all six per-row `Pan 1..6` controls: setting opposing extremes (for instance `Pan 1 = -100` on Row 1 combined with master `Pan = +100`) attenuates both legs of Row 1 to complete silence! Also interacts with `MIXER_MODE` (when `Mode = MONO` collapses L+R to dual-mono, master `Pan` re-positions or balances the summed mono output relative to the stereo grid) and downstream `Input Select` / Global Output Mode (`Copy L->R` silences `+100` Right audio). Stored per Channel (`A–D`) and accepts Modifiers.

#### `MIXER_MODE` — Label: `"Mode"` (pid=14, enum: `STEREO`, `MONO`)
- **TECHNICAL:** Two-state stereo/mono output summing architecture selector determining whether the Mixer preserves discrete Left and Right stereo channels or sums the combined 6-row mix down to mono (dual-mono identical L/R output).
- **FUNCTIONAL:** Leave on **`STEREO`** for stereo rigs, dual-amp wide panning, and stereo FX sub-mixes; select **`MONO`** to intentionally collapse a multi-row sub-mix to mono (for mono FOH/wedge feeds, mono downstream amp inputs, or as a temporary phase-alignment check while sweeping `Delay 1..6`).
- **INTERDEPENDENCIES:** Directly determines how `Pan 1..6` and stereo upstream effects translate into the output bus: in `MONO`, summing wide stereo effects (Chorus, Ping-Pong Delay, Enhancer, or mismatched parallel delays) can trigger comb filtering—which you can either resolve by aligning `Delay 1..6` or bypass entirely by hard-panning a wide stereo row to `Pan N = -100` (passing only its Left leg into the mono sum). Independent of Global `Setup > I/O > Audio > Output Mode`, allowing per-preset and per-channel (`A–D`) stereo/mono routing.
- **ENUM VALUES:**
  - **`STEREO`** *(ordinal 0, default)*:
    - *TECHNICAL:* Keeps the summed Left and Right buses completely discrete from input through master output (`Out_L = sum(L_1..6)`, `Out_R = sum(R_1..6)`), preserving all stereo imaging, ping-pong modulation, and per-row `Pan 1..6` spatial placement.
    - *FUNCTIONAL:* Standard setting for stereo FOH, studio recording, headphones/IEMs, dual-amp L/R spreads, and any mid-grid Mixer feeding stereo Delay/Reverb/Cab blocks.
  - **`MONO`** *(ordinal 1)*:
    - *TECHNICAL:* Collapses the combined Left and Right summed signals into a unified mono downmix (`L + R` summed equally to both Left and Right output legs of the block).
    - *FUNCTIONAL:* Reach for `MONO` when feeding a mono stage wedge/guitar cab via a dedicated `Mixer -> Out 2/3` branch without switching Global Output Mode, when summing two parallel amps/drives cleanly before a single mono block, or **temporarily as a surgical phase-audit switch** while sweeping `Delay 1..6` to hear comb-filtering nulls and phase-lock peaks immediately. (When collapsing a wide stereo FX row to mono, hard-pan that row's `Pan N = -100` to take Left-only and prevent stereo phase cancellation.)

#### `MIXER_BYPASSMODE` — Label: `"Bypass Mode"` (pid=15, enum: `THRU`, `MUTE`)
- **TECHNICAL:** Two-state bypass routing selector governing how the Mixer handles incoming grid signals if the block is bypassed via Scene state, footswitch, MIDI CC, or Bypass modifier (`MIXER_BYPASS`, pid=16). Strictly limited to `THRU` and `MUTE` on FW 13.00 hardware (no `MUTE FX IN`/`MUTE OUT` variants).
- **FUNCTIONAL:** Keep the Mixer block engaged across scenes for normal routing (using Channels `A–D` and `Gain 1..6 = 0%` to mute/blend rows cleanly). If you intentionally toggle the Mixer's bypass state—such as using a Mixer strictly as a switchable parallel wet-return sub-bus or preset mute—choose **`MUTE`** so bypassing kills the bus silently rather than dumping every connected row straight through at unity.
- **INTERDEPENDENCIES:** Directly impacts gain staging whenever any row has `Gain N < 100%` (especially `Gain N = 0%` muted lanes) or `Master != 0.0 dB`: bypassing a Mixer configured as `THRU` instantly disables all `Gain 1..6`, `Pan 1..6`, `Delay 1..6`, `Mode`, and `Master` settings, causing muted rows to flood through at full unity! *(Note: While the Fractal Audio Blocks Guide states that the Mixer cannot be bypassed in standard UI operation, FW 13.00 firmware exposes both `MIXER_BYPASSMODE` and `MIXER_BYPASS`.)*
- **ENUM VALUES:**
  - **`THRU`** *(ordinal 0, default)*:
    - *TECHNICAL:* Disengages all Mixer DSP processing (row Gains, Pans, micro-Delays, Mono/Stereo Mode, and Master trim) and passes all connected incoming grid rows straight through summed at unity gain like a passive grid junction.
    - *FUNCTIONAL:* Safe only if the Mixer sits in series on a single active unity path where bypassing should behave like a straight shunt. **Avoid `THRU` whenever the Mixer mutes alternate rows (`Gain N = 0%`) or sums a parallel wet-only sub-bus**—bypassing in `THRU` immediately unleashes muted rows and causes sudden volume spikes or dry doubling.
  - **`MUTE`** *(ordinal 1)*:
    - *TECHNICAL:* Completely silences both Left and Right outputs of the Mixer block (`-∞ dB`) whenever bypassed, blocking all six incoming rows from passing downstream.
    - *FUNCTIONAL:* Essential whenever a Mixer sums a parallel wet-only FX sub-bus (bypassing the Mixer cleanly mutes the entire wet bus without leaking extra dry signal) or when deploying the Mixer as a silent scene kill-switch or tuner/break mute.

---

### Shared Mechanics: Per-Row Sub-Sample Micro-Delay (`MIXER_DELAY1` .. `MIXER_DELAY6`)

Introduced to the FM9 in **Firmware 12.00** (matching Axe-Fx III FW 32.00) and retained in **FW 13.00**, all six per-row micro-delay parameters (`pid=17..22`, `0.0 .. 64.0`, linear taper, `0.1` step, unitless in the raw catalog—physically calibrated in **samples at the FM9's fixed `48 kHz` DSP sample rate**) provide precision sub-millisecond timing alignment on **Grid Rows 1–6**:
- **Exact DSP Timing & Acoustic Equivalence (at `48,000 Hz`):**
  - `0.1 samples` (minimum step) = **`2.083 µs`** (`0.00208 ms`) — fractional-sample interpolation!
  - `1.0 sample` = **`20.833 µs`** (`0.02083 ms`) ≈ `7.1 mm` (`0.28 in`) of sound travel in air (`343 m/s`).
  - `12.0 samples` = **`0.250 ms`** — if mismatched between two parallel paths, puts the first destructive comb-filter cancellation notch right at **`2.0 kHz`** (`f_notch = 1 / (2 · Δt)`), hollowing out guitar midrange presence!
  - `31.0 samples` ≈ **`0.646 ms`** — matches the maximum natural human Interaural Time Difference (ITD) across head width.
  - `64.0 samples` (maximum) = **`1.333 ms`** ≈ `45.7 cm` (`18.0 in`) of virtual microphone distance offset.
- **Primary Purpose — Parallel Latency Compensation & Phase Alignment:**
  - Different FM9 blocks carry slightly different inherent processing/group latencies (for example, an `Amp` block vs. a `NAM Player` capture, a `Drive` or oversampled block vs. a clean parallel dry shunt, a Cab IR captured with slight pre-delay vs. a minimum-phase IR, or an acoustic piezo pickup vs. a magnetic pickup / acoustic IR).
  - Summing two paths carrying overlapping frequency content with even a `5–35` sample (`0.1–0.7 ms`) latency mismatch causes audible **comb filtering**—hollow, nasal mids and thinned-out low end.
  - **How to align in 15 seconds ("Mono Peak/Null Audit"):**
    1. Keep the *slower* (higher-latency) row at `Delay = 0.0`.
    2. Temporarily flip **`MIXER_MODE = MONO`** (so phase cancellations become blatantly obvious) and match row levels (`Gain A ≈ Gain B`).
    3. Play steady open chords and low-string palm mutes while sweeping `Delay` upward on the *faster* (lower-latency) row (`0` → `64` in coarse steps of `2–4` samples, then fine `0.1–0.5` sample steps).
    4. Listen for the exact point where low-end weight, midrange punch, and pick transient snap suddenly lock into focus (if the tone gets *thinner* instead of fuller, reverse polarity on one upstream Amp/NAM/Cab block and re-sweep!).
    5. Return **`MIXER_MODE = STEREO`**.
- **Secondary Purpose — Micro-ITD Stereo Offset vs. True Haas Widening (Honest DSP Physics):**
  - When two mono parallel rows are hard-panned opposite (`Pan 1 = -100`, `Pan 2 = +100`), setting `Delay 2 = 20.0–64.0` (`0.42–1.33 ms`) adds a subtle **Interaural Time Difference (ITD) precedence cue** (similar to shifting one mic a foot farther back on a stereo guitar cab), creating gentle spatial width without audible slapback.
  - **Important limit:** Classic **Haas-effect stereo widening** requires `8–25 ms` (`384–1,200 samples`)—far beyond `MIXER_DELAY`'s `1.333 ms` (`64`-sample) ceiling! For dramatic wide-screen Haas doubling, use the **Enhancer** block (`Classic` / `Modern`) or a **Delay** block (`100% wet`, `0% feedback`, `12–20 ms`), reserving `MIXER_DELAY1..6` for precision sub-millisecond phase/latency alignment, virtual mic-distance tonal sculpting, and subtle ITD stereo offset.

#### `MIXER_DELAY1` — Label: `"Delay 1"` (pid=17, cont `[0 .. 64]`, linear taper)
- **TECHNICAL:** Fractional-sample micro-delay line spanning `0.0` to `64.0` samples (`0.1`-sample step; `0.000` to `1.333 ms` at `48 kHz`, `2.08 µs` per `0.1` step; default `0.0`) inserted strictly on **Grid Row 1** prior to Mixer summing.
- **FUNCTIONAL:** Leave at `0.0` when Row 1 is the solo active lane or the *higher-latency* reference row. Raise (`1.0–64.0` samples) whenever Row 1 arrives slightly *earlier* than a parallel Row 2–6 path—such as delaying a clean dry shunt on Row 1 to match a parallel `Drive`/`Compressor` on Row 2, or delaying a faster `Amp 1` row to phase-align with a `NAM Player` capture or acoustic IR on Row 2—until comb filtering disappears and low end snaps tight.
- **INTERDEPENDENCIES:** Paired with `Gain 1` (`MIXER_GAIN1`) and `Pan 1` (`MIXER_PAN1`) on Grid Row 1. Phase alignment only matters when Row 1 sums alongside at least one other active row carrying overlapping frequencies (`Gain N > 0%`). Temporarily set `MIXER_MODE = MONO` to hear alignment clearly, and pair with upstream block `Polarity` (`NORMAL`/`INVERT`) if paths are `180°` out of phase. Stored per Channel (`A–D`).

#### `MIXER_DELAY2` — Label: `"Delay 2"` (pid=18, cont `[0 .. 64]`, linear taper)
- **TECHNICAL:** Fractional-sample micro-delay line spanning `0.0` to `64.0` samples (`0.1`-sample step; `0.000` to `1.333 ms` at `48 kHz`; default `0.0`) inserted strictly on **Grid Row 2** prior to Mixer summing.
- **FUNCTIONAL:** Leave at `0.0` for standard single-row Row 2 presets. Use `1.0–64.0` samples on Row 2 to latency-align a dry Row 2 guitar path against a parallel Row 1/3 processed branch (e.g., parallel Drive/Synth/NAM/Piezo), to sculpt virtual microphone-distance phase interaction between dual cabs (`5–25` samples = `3.5–18 cm` virtual mic shift), or to dial `25–64` samples (`0.52–1.33 ms`) on a hard-panned Row 2 amp opposite Row 1 for subtle ITD stereo width.
- **INTERDEPENDENCIES:** Paired with `Gain 2` (`MIXER_GAIN2`) and `Pan 2` (`MIXER_PAN2`) on Grid Row 2. Audibly interacts with any other active row (`Gain N > 0%`), especially when summed in `MIXER_MODE = MONO` (or downstream mono blocks). Always check `Mode = MONO` after applying an intentional stereo ITD offset (`25–64` samples) to verify acceptable mono compatibility for single-speaker PAs. Stored per Channel (`A–D`).

#### `MIXER_DELAY3` — Label: `"Delay 3"` (pid=19, cont `[0 .. 64]`, linear taper)
- **TECHNICAL:** Fractional-sample micro-delay line spanning `0.0` to `64.0` samples (`0.1`-sample step; `0.000` to `1.333 ms` at `48 kHz`; default `0.0`) inserted strictly on **Grid Row 3** prior to Mixer summing.
- **FUNCTIONAL:** Leave at `0.0` for normal parallel Delay/Reverb wet lanes (where echoes already lag by tens or hundreds of milliseconds). Raise (`1.0–64.0` samples) when Row 3 carries a zero-delay or near-zero-delay parallel layer—such as parallel compression, parallel grit/fuzz, acoustic piezo, or a third cab/IR lane—that exhibits thin midrange comb filtering against Row 1 or Row 2.
- **INTERDEPENDENCIES:** Paired with `Gain 3` (`MIXER_GAIN3`) and `Pan 3` (`MIXER_PAN3`) on Grid Row 3. Inactive unless Row 3 connects directly to the Mixer; audit phase coherence against active dry rows using `MIXER_MODE = MONO`. Stored per Channel (`A–D`).

#### `MIXER_DELAY4` — Label: `"Delay 4"` (pid=20, cont `[0 .. 64]`, linear taper)
- **TECHNICAL:** Fractional-sample micro-delay line spanning `0.0` to `64.0` samples (`0.1`-sample step; `0.000` to `1.333 ms` at `48 kHz`; default `0.0`) inserted strictly on **Grid Row 4** prior to Mixer summing.
- **FUNCTIONAL:** Leave at `0.0` for standard Reverb, Shimmer, or Plex wet lanes on Row 4. Dial `1.0–64.0` samples when Row 4 holds a parallel dry/amp/NAM/IR or piezo stem that requires sub-millisecond timing alignment against Row 1–3, or to fine-tune micro-phase coloration when layering two close-miked IR rows.
- **INTERDEPENDENCIES:** Paired with `Gain 4` (`MIXER_GAIN4`) and `Pan 4` (`MIXER_PAN4`) on Grid Row 4. Only has audible phase effect when blended with another correlated active row; audit in `MIXER_MODE = MONO`. Stored per Channel (`A–D`).

#### `MIXER_DELAY5` — Label: `"Delay 5"` (pid=21, cont `[0 .. 64]`, linear taper)
- **TECHNICAL:** Fractional-sample micro-delay line spanning `0.0` to `64.0` samples (`0.1`-sample step; `0.000` to `1.333 ms` at `48 kHz`; default `0.0`) inserted strictly on **Grid Row 5** prior to Mixer summing.
- **FUNCTIONAL:** Leave at `0.0` for ambient synth pads or wet FX on Row 5; adjust (`1.0–64.0` samples) when Row 5 carries a latency-sensitive parallel signal (such as an external hardware loop via `In 2`/`Out 2`, a parallel EQ/compressor, or direct DI bass blend) that needs micro-delay alignment against upper guitar rows. *(Note: external A/D+D/A loops exceeding `1.333 ms` / `64` samples require delaying the internal FM9 path with a short 100%-wet `Delay` block rather than `MIXER_DELAY5`.)*
- **INTERDEPENDENCIES:** Paired with `Gain 5` (`MIXER_GAIN5`) and `Pan 5` (`MIXER_PAN5`) on Grid Row 5. Audit phase against upper rows using `MIXER_MODE = MONO`. Stored per Channel (`A–D`).

#### `MIXER_DELAY6` — Label: `"Delay 6"` (pid=22, cont `[0 .. 64]`, linear taper)
- **TECHNICAL:** Fractional-sample micro-delay line spanning `0.0` to `64.0` samples (`0.1`-sample step; `0.000` to `1.333 ms` at `48 kHz`; default `0.0`) inserted strictly on **Grid Row 6** prior to Mixer summing.
- **FUNCTIONAL:** Leave at `0.0` for bottom-row Looper playback or long Feedback Return chains; apply `1.0–64.0` samples when Row 6 feeds a correlated parallel tone layer (e.g., direct clean sub-bass, parallel distortion, or piezo blend) requiring precise sample-level phase lock with upper grid rows.
- **INTERDEPENDENCIES:** Paired with `Gain 6` (`MIXER_GAIN6`) and `Pan 6` (`MIXER_PAN6`) on Grid Row 6. Audit phase coherence against upper rows via `MIXER_MODE = MONO`. Stored per Channel (`A–D`).

---

## 4. Interactions Summary

1. **Row-Number Hard-Wiring (`Gain N` × `Pan N` × `Delay N`):** Every Mixer strip binds strictly to the horizontal **Row `N` (1–6)** of the column immediately to the Mixer's left—never to the row the Mixer block sits on, and never across upstream merged shunts. Keep parallel branches separated all the way into the Mixer's input face.
2. **Gain Staging Math (`Gain 1..6` × `Master`):** Per-row `Gain 1..6` scales linearly from `0%` (`-∞ dB` true mute) to `100%` (`0 dB` unity, no boost). Summing `K` equal correlated rows rises by `+20·log10(K)` dB (`+6 dB` for 2 rows); uncorrelated rows rise by `+10·log10(K)` dB (`+3 dB` for 2 rows). Compensate either by pulling individual `Gain N` values down (`50%–75%`) or trimming `MIXER_MASTER` (`-2.5` to `-6.0 dB`) against the FM9 `0 dB` VU Preset Leveling meter.
3. **True `0%` Mute & Spillover Rules (`Gain N` vs. Upstream `Mute FX In`):** Dropping `Gain N` to `0.0 %` silences a row cleanly for dry/amp switching across Mixer Channels `A–D`, but because the Mixer sits *after* upstream Delay/Reverb blocks, dropping a wet row's `Gain N` to `0%` cuts decaying tails abruptly! To preserve smooth wet spillover trails across scenes, leave the wet row's `Gain N` steady and silence the upstream effect's *input* (`Bypass Mode = MUTE FX IN` or `MUTE IN`, or upstream `Input Gain = 0%`).
4. **Stereo Balance Stacking (`Pan 1..6` × `Mode` × `Pan` × Downstream Blocks):** `Pan 1..6` and master `Pan` act as stereo balance stages (`-100` kills Right, `+100` kills Left). Opposing extremes (`Pan 1 = -100` + `Pan = +100`) silence Row 1 completely. In `Mode = MONO`, hard-panning a wide stereo FX row (`Pan N = -100`) cleanly isolates its Left leg *before* summing, preventing stereo-collapse phase cancellation! Always verify downstream blocks preserve stereo (`Cab Input Mode = Stereo`, Global `Output Mode = Stereo`) whenever using `Pan 1..6` for wide imaging.
5. **Sub-Sample Phase Alignment Loop (`Delay 1..6` × `Mode = MONO` × Upstream `Polarity`):** Never guess micro-delay offsets by eye—flip `Mode = MONO`, balance row gains equally, and sweep `Delay N` (`0.0–64.0` samples = `0.000–1.333 ms` at `48 kHz`) on the *faster* row until low-end solidity and upper-mid clarity lock in (checking upstream Amp/NAM/Cab `Polarity = INVERT` if paths fight by `180°`), then flip back to `Mode = STEREO`.
6. **Bypass Safety (`MIXER_BYPASSMODE = THRU` vs. `MUTE`):** If a Mixer silences inactive rows (`Gain N = 0%`) or sums a parallel wet-only bus, **never** bypass it in `THRU` mode—doing so overrides all row mutes and dumps every connected row straight through at unity. Keep the Mixer permanently engaged (switching Channels `A–D`) or set `Bypass Mode = MUTE` for switchable wet-only sub-buses.

---

## 5. Recipes

### Recipe 1: Parallel Wet-Only Sub-Mix Bus (Master Ambience Fader & Clean Bypass)
*Grid Topology:* Dry `In 1 -> Amp 1 -> Cab 1` runs straight across Row 2 into `Out 1`. Branch off after `Cab 1` into three parallel 100%-wet lanes—Row 3 (`Delay 1`, `Mix = 100%`, `Bypass Mode = MUTE FX IN`), Row 4 (`Reverb 1`, `Mix = 100%`, `Bypass Mode = MUTE FX IN`), and Row 5 (`Plex Delay 1`, `Mix = 100%`, `Bypass Mode = MUTE FX IN`)—all merging into `Mixer 1` (sitting on Row 4) before `Out 1`.
```text
Gain 1 = 0.0 %
Gain 2 = 0.0 %
Gain 3 = 65.0 %
Gain 4 = 55.0 %
Gain 5 = 35.0 %
Gain 6 = 0.0 %
Pan 3 = 0
Pan 4 = 0
Pan 5 = 0
Delay 3 = 0.0
Delay 4 = 0.0
Delay 5 = 0.0
Mode = STEREO
Master = -4.0 dB
Pan = 0
Bypass Mode = MUTE
```
**Why it works:** Putting all 100%-wet parallel time-FX returns into a dedicated `Mixer 1` sub-bus gives you one single **`Master`** trim (or Expression Pedal modifier) to scale total ambience up or down across venues and scenes without touching individual Delay/Reverb mixes—and setting `Bypass Mode = MUTE` lets a single footswitch kill the entire ambient sub-bus cleanly without leaking an extra dry copy into `Out 1`.

---

### Recipe 2: Scene-Controlled Dual-Amp Morph & Isolation (Channels A–D)
*Grid Topology:* `In 1` splits into Row 1 (`Amp 1 [Fender Clean] -> Cab 1`) and Row 2 (`Amp 2 [Brit Crunch/Lead] -> Cab 2`), both feeding `Mixer 1` upstream of a single shared stereo `Delay -> Reverb -> Out 1` chain.
```text
# Channel A (Scene 1 — Pure Clean Amp 1):
Gain 1 = 100.0 %
Gain 2 = 0.0 %
Pan 1 = 0
Pan 2 = 0
Mode = STEREO
Master = 0.0 dB

# Channel B (Scene 2 — Wide Stereo Dual-Amp Blend):
Gain 1 = 75.0 %
Gain 2 = 75.0 %
Pan 1 = -65
Pan 2 = 65
Mode = STEREO
Master = -2.5 dB

# Channel C (Scene 3 — Pure Crunch/Lead Amp 2):
Gain 1 = 0.0 %
Gain 2 = 100.0 %
Pan 1 = 0
Pan 2 = 0
Mode = STEREO
Master = 0.0 dB

# Channel D (Scene 4 — Tight Centered Dual-Amp Wall):
Gain 1 = 60.0 %
Gain 2 = 85.0 %
Pan 1 = 0
Pan 2 = 0
Mode = MONO
Master = -3.0 dB
Pan = 0
Bypass Mode = MUTE
```
**Why it works:** Because `Gain 1` and `Gain 2` reach true `0.0 %` infinite mute, switching `Mixer 1` across Channels `A–D` via Scenes delivers completely gapless amp switching and dual-amp blending while both amps stay permanently active upstream—feeding one shared stereo post-FX chain so Delay and Reverb trails spill smoothly across every scene change.

---

### Recipe 3: Expression Pedal Smooth Crossfade (Dry Guitar ↔ Ambient Pad / Clean ↔ Dirty)
*Grid Topology:* Row 1 carries the core dry guitar chain (`Amp 1 -> Cab 1`); Row 2 carries either a second high-gain `Amp 2 -> Cab 2` chain or a lush 100%-wet ambient `Plex/Shimmer -> Reverb` wash. Both rows enter `Mixer 1` directly.
```text
Gain 1 = 100.0 % (Modifier: External 1 — Min 100.0 %, Max 0.0 %, Mid 70 %)
Gain 2 = 0.0 % (Modifier: External 1 — Min 0.0 %, Max 100.0 %, Mid 70 %)
Pan 1 = 0
Pan 2 = 0
Delay 1 = 0.0
Delay 2 = 0.0
Mode = STEREO
Master = 0.0 dB
Pan = 0
Bypass Mode = THRU
```
**Why it works:** Assigning the same Expression Pedal (`External 1`) inversely across `Gain 1` (`100% -> 0%`) and `Gain 2` (`0% -> 100%`) morphs seamlessly from Row 1 at heel-down to Row 2 at toe-down with true `0%` isolation at both ends; lifting each modifier curve's **Mid** point to `~70%` approximates a constant-power (`-3 dB` / `70.7%`) crossfade law so perceived loudness never sags at half-pedal!

---

### Recipe 4: Dual-Amp / NAM + Amp / Piezo + Mag Sub-Sample Phase Alignment
*Grid Topology:* Row 1 carries a Fractal `Amp 1 -> Cab 1` (or clean Magnetic Pickup path) and Row 2 carries a `NAM Player` capture (or Acoustic Piezo + Body IR path) feeding `Mixer 1` directly so both lanes blend into one unified tone.
```text
# Step 1 (Diagnostic Audit): Set Mode = MONO temporarily to expose comb filtering.
# Step 2 (Sweep Delay on the faster/earlier row — e.g., Row 1):
Gain 1 = 80.0 %
Gain 2 = 80.0 %
Pan 1 = 0
Pan 2 = 0
Delay 1 = 14.5 (sweep 0.0..64.0 samples ≈ 0.00..1.33 ms until lows & mids lock)
Delay 2 = 0.0
# Step 3 (Restore Stereo once phase-locked):
Mode = STEREO
Master = -3.0 dB
Pan = 0
Bypass Mode = THRU
```
**Why it works:** Even a `12–20` sample (`0.25–0.42 ms`) processing latency mismatch between an Amp block and a parallel NAM capture, oversampled Drive, or piezo IR carves a severe destructive notch right through the `1.2–2.0 kHz` guitar presence band. Auditing in `Mode = MONO` exposes the hollow notch immediately, letting `Delay 1`'s `0.1`-sample (`2.08 µs`) fractional interpolation snap both waveforms into rock-solid phase coherence before returning to `Mode = STEREO`.

---

### Recipe 5: Dual-Mono Stereo Spread & Micro-ITD Precedence Sub-Mixer
*Grid Topology:* Two complementary mono guitar chains—Row 1 (`Amp 1 [Tight Brit 800]` + V30 Cab) and Row 2 (`Amp 2 [Warm Tweed/Recto]` + Greenback Cab)—enter `Mixer 1` upstream of stereo Reverb/Out 1.
```text
Gain 1 = 90.0 %
Gain 2 = 90.0 %
Pan 1 = -85
Pan 2 = 85
Delay 1 = 0.0
Delay 2 = 32.0 (≈ 0.67 ms micro-ITD offset; adjust 20.0..64.0 to taste)
Mode = STEREO
Master = -2.0 dB
Pan = 0
Bypass Mode = THRU
```
**Why it works:** Opposite panning (`-85` / `+85`) separates the two amp voicings cleanly across the stereo soundstage, while `Delay 2 = 32.0` samples (`0.67 ms`—right at the human head's natural maximum interaural time difference) adds a realistic close-miked room-offset spaciousness without hollow metallic doubling. *(For dramatic wide-screen 12–20 ms Haas doubling, follow with an `Enhancer` block instead, since `MIXER_DELAY` caps at `64` samples / `1.333 ms`.)*

---

### Recipe 6: Phase-Safe Mono Stage-Wedge Sub-Mix (`Mixer 2 -> Out 2`)
*Grid Topology:* Main stereo FOH preset runs Row 2 (Dry Amp+Cab), Row 3 (wide stereo `Chorus 1` + `Delay 1`, 100% wet), and Row 4 (stereo `Reverb 1`, 100% wet) into `Out 1` (`Stereo`). Tap Rows 2, 3, and 4 into a parallel `Mixer 2 -> Out 2` for a single mono stage FRFR wedge or backline monitor.
```text
Gain 1 = 0.0 %
Gain 2 = 100.0 %
Gain 3 = 60.0 %
Gain 4 = 50.0 %
Pan 2 = 0
Pan 3 = -100 (isolates Left leg of wide stereo Chorus/Delay BEFORE mono sum!)
Pan 4 = 0
Delay 2 = 0.0
Delay 3 = 0.0
Delay 4 = 0.0
Mode = MONO
Master = -1.5 dB
Pan = 0
Bypass Mode = MUTE
```
**Why it works:** Setting `Mode = MONO` collapses the monitor branch to mono cleanly on the grid without altering `Out 1`'s stereo FOH feed, while hard-panning Row 3's wide stereo Chorus/Delay to **`Pan 3 = -100`** discards its phase-inverted Right channel *prior* to summing—completely preventing the hollow, metallic phase cancellation that plagues `Sum L+R` mono stage monitors.

---

## 6. Source Discrepancies

1. **`MIXER_DELAY1..6` Absent from Older Blocks Guides (Added FM9 FW 12.00 / FW 13.00):** Pre-2026 editions of the Fractal Audio Blocks Guide (including the 2023 edition) list only Gain, Balance, Master, and Mode for the Mixer block. The six per-row micro-delay controls (`MIXER_DELAY1..6`, `pid=17..22`, `0.0 .. 64.0` samples at `48 kHz`, `0.1`-sample step) were introduced in FM9 Firmware 12.00 (parity with Axe-Fx III FW 32.00) and are fully active in FW 13.00. Note also that the raw binary catalog emits `unit=""` for `MIXER_DELAY1..6`; hardware/release-notes confirmation establishes the physical unit as **samples** (`0–64 samples` = `0.000–1.333 ms` at `48 kHz`).
2. **Blocks Guide *"Cannot Be Bypassed"* vs. FW 13.00 `MIXER_BYPASSMODE` & `MIXER_BYPASS`:** The Fractal Audio Blocks Guide explicitly notes that *"the Mixer block cannot be bypassed"* in standard front-panel operation, whereas the binary-mined FW 13.00 catalog actively exposes `MIXER_BYPASSMODE` (`pid=15`, `THRU` / `MUTE`) and `MIXER_BYPASS` (`pid=16`, `0..1`, `hidden=false`). Both bypass states are documented accurately per FW 13.00 hardware truth, with the operational recommendation to keep the Mixer engaged and switch Channels `A–D` (`Gain N = 0%`) for normal scene routing.
3. **Parameter Label Differences (`Balance` / `Output Level` vs. FW 13.00 `Pan` / `Master`):** The Fractal Audio Blocks Guide refers to per-row and master stereo controls as `Balance 1`–`Balance 6` and `Output Balance` (and master gain as `Master Level` / `Output Level`), whereas the authoritative FW 13.00 hardware catalog labels them `Pan 1`–`Pan 6` (`MIXER_PAN1..6`), `Pan` (`MIXER_PAN`), and `Master` (`MIXER_MASTER`). Functionally, all seven stereo position controls follow stereo balance attenuation law (`-100` kills Right, `+100` kills Left).
4. **Generic Universal Fallback Text in Raw Catalog (`MIXER_BYPASSMODE`, `MIXER_PAN`):** In `fm9_fw13_unified_catalog.json`, `MIXER_BYPASSMODE` inherits generic time-effect universal docs referencing `MUTE FX IN` / `MUTE FX OUT` / `MUTE IN` / `MUTE OUT` (none of which exist on Mixer; FW 13.00 exposes strictly `THRU` and `MUTE`), and `MIXER_PAN` inherits text referencing `Mute FX In`/`Mute FX Out`. Those inapplicable fallback references are omitted in favor of exact FW 13.00 Mixer behavior.
5. **Grid Row Count (FM9 vs. FM3):** Older or FM3-specific forum discussions reference 4 Mixer rows (`Gain 1–4`, `Balance 1–4`); the FM9 (and Axe-Fx III) uses a 6-row grid with all six strips (`Gain 1–6`, `Pan 1–6`, `Delay 1–6`) fully active.

---

## 7. Sources

- **Tier 1 — Fractal Audio Systems Official Documentation:**
  - *Fractal Audio Blocks Guide* (Mixer Block chapter — hard-wired 6-row grid mapping, stereo inputs, Gain/Balance/Master/Mono-Stereo architecture, Delay micro-alignment): `https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf`
  - *Fractal Audio FM9 Owner's Manual* (Grid routing, parallel paths, 14×6 layout, CPU management, Output Modes, Modifiers): `https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf`
  - *Fractal Audio Wiki — Mixer Block* (Row-to-channel mapping, balance law, parallel crossfading, Mixer vs. Output vs. Multiplexer): `https://wiki.fractalaudio.com/wiki/index.php?title=Mixer_block`
  - *Fractal Audio Wiki — CPU Usage & Grid Routing* (FM9 utility block CPU overhead ~0.8%–1.2%, parallel routing best practices): `https://wiki.fractalaudio.com/wiki/index.php?title=CPU_usage`
  - *Fractal Audio FM9 Firmware 12.00 / 13.00 & Axe-Fx III Firmware 32.00 Release Notes* (Addition of 0–64 sample micro-delay controls to the Mixer block for parallel latency compensation and phase alignment): `https://www.fractalaudio.com/fm9-downloads/`
- **Tier 2 — Fractal Audio Forum & Expert Resources:**
  - *Fractal Audio Forum* (`forum.fractalaudio.com`) — Cliff Chase, Yek (Alexander van Engelen), Cooper Carter, and Leon Todd discussions on Mixer expression-pedal crossfading curves, mono-sum phase-cancellation avoidance via hard-panned stereo balance isolation, and parallel amp/NAM phase alignment via Mixer `Delay 1..6`: `https://forum.fractalaudio.com/`
- **Tier 1 Hardware Truth (Authoritative Binary Catalog):**
  - FM9 Firmware `13.00` binary-mined parameter schema (`fm9_fw13_unified_catalog.json`, family `MIXER`, `sectionId=28`, `effectIds=[126,127,128,129]`, 22 controllable parameters, `pid=0..15, 17..22`).
