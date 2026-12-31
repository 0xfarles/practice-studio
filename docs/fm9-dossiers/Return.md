# FM9 Block Dossier: Return (`FBRETURN`) — Firmware 13.00

- **Block Family:** `FBRETURN` (`Return`, Grid label `Rtn`, Max instances: `2` — `Return 1` `effectId=186` & `Return 2` `effectId=187`; paired 1:1 with `Send 1` & `Send 2`)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `0` subtypes, `4` controllable parameters excluding utility `FDBKRET_BYPASS` pid=5)
- **Block Type:** Internal stereo virtual-bus receiver ("Feedback Return") for closing long serial grid wraps (28–42 block chains) and controlling custom internal feedback loops, with output trim, stereo balance, and 3-mode bypass switching (~0.5% CPU or less)

---

## 1. Overview

The Fractal Audio FM9 **Return** block (`Return 1`, `Return 2`; grid label `Rtn`; family `FBRETURN`, historically called **Feedback Return**) is the receiving half of the FM9's paired internal stereo grid-teleportation system (`Send 1 ↔ Return 1` and `Send 2 ↔ Return 2`). While audio on the FM9's **14-column × 6-row** stereo DSP grid normally flows strictly from left to right, `Return` captures the full-bandwidth stereo audio beamed invisibly across the grid from its matching `Send` (`FBSEND`) block and injects it into any grid coordinate at minimal CPU cost (~0.5% or less) without consuming any physical rear-panel inputs or outputs.

> **Important Distinction (Internal vs. Physical Loops):** Do not confuse `Return` (`FBRETURN`) / `Send` (`FBSEND`) with external hardware effects loops or 4-Cable Method (4CM) setups. External outboard gear connects via physical **`In 2`/`In 3`** and **`Out 2`/`Out 3`** blocks; `Return 1/2` and `Send 1/2` are **100% digital internal grid utilities**.

### Internal Summing Architecture & Pairing Rules

- **Strict 1:1 Pairing:** `Return 1` (`effectId=186`) receives exclusively from `Send 1` (`effectId=182`), and `Return 2` (`effectId=187`) receives exclusively from `Send 2` (`effectId=183`). Both blocks of a pair must sit on the grid for signal to pass across the virtual link.
- **Dual-Source Stereo Summing Node:** Inside `Return`, two stereo paths converge before the block's master output stage:
  1. **Direct Left-Side Grid Input:** Any grid wire connected into the left side of the `Return` block (e.g., dry guitar entering an inline feedback loop). When `Return` sits at Column 1 (or any cell with its **left side unwired**), this direct input contributes pure silence — guaranteeing **zero direct bleed** during serial chain wrapping even without a separate `Mix` knob!
  2. **Virtual `Send` Return Bus (`FDBKRET_RETLEVEL`, `0..100 %`, default `0.0 %`):** The invisible stereo signal from the paired `Send` block, scaled linearly (`0.0` to `1.0`) before summing with any direct left-side input.
  3. **Post-Sum Output Stage:** The summed stereo signal then passes through **`Level`** (`FDBKRET_LEVEL`, `-80..20 dB`) and **`Pan`** (`FDBKRET_PAN`, `-100..100`), with bypass routing governed by **`Bypass Mode`** (`FDBKRET_BYPASSMODE`: `THRU`, `MUTE FX OUT`, or `MUTE OUT`).
- **Factory-Safe Default (`Retlevel = 0.0 %`):** `Retlevel` defaults strictly to **`0.0 %`** so dropping a `Send` + `Return` pair onto a live preset can **never** trigger an accidental runaway digital feedback loop.

### Primary Use Cases, Latency & Runaway Oscillation Safety

1. **Use Case 1 — Long Serial Chains (28–42 Blocks Across Rows):**
   Place `Send 1` at Row 2 Column 14 (`Sendlevel = 100.0 %`, right side unwired / `Outlevel = -80.0 dB`) and place `Return 1` at **Row 4 Column 1** (**left side completely unwired**) with **`Retlevel = 100.0 %`**, **`Level = 0.0 dB`**, **`Pan = 0`**, and **`Bypass Mode = MUTE OUT`**. Because nothing feeds `Return 1`'s left input, 100% pure teleported audio continues seamlessly down Row 4 (28 columns total — or add `Send 2 → Return 2` to Row 6 Column 1 for **42 serial columns**!).
2. **Use Case 2 — Custom Creative Feedback Loops (Arbitrary Effects Inside Delay Recursion):**
   Place `Return 1` **upstream** of any custom effect chain — such as a `Delay` (`Mix = 100 %`, `Feedback = 0 %`) followed by `Pitch`, `Filter`, `Chorus`, `Phaser`, `Flanger`, `Drive`, or `Reverb` — and place `Send 1` **downstream** (`Sendlevel = 100.0 %`, `Outlevel = 0.0 dB`). Every repeating echo loops back through `Return 1` and gets re-processed cumulatively on every pass, unlocking climbing-octave shimmers, dub tape/phaser washes, and evolving pitch/filter atmospheres impossible with a single block's internal feedback.
   - **CRITICAL RUNAWAY OSCILLATION WARNING:**
     1. **Always place a Delay (or time-based block) inside a closed feedback loop** before raising `Retlevel`! Without a Delay in the loop, backward `Send → Return` hops recirculate at **1 internal DSP audio buffer (~0.67 ms for 32 samples or ~1.33 ms for 64 samples at `48 kHz`)**, causing an instant piercing high-frequency metallic shriek / runaway digital clipping if round-trip gain approaches `1.0`.
     2. **Always start `Retlevel` at `0.0 %` and raise slowly into `15–35 %`** while playing at moderate monitor volume!
     3. **Watch cumulative in-loop gain:** Keep blocks inside the loop at or below unity (`Level ≤ 0.0 dB`), and insert a `Filter` / `PEQ` (Low Cut `150–250 Hz`, High Cut `3.5–5.0 kHz`) inside the loop so bass buildup or shrill overtones never run away.
3. **1-Buffer Backward vs. Zero-Extra-Buffer Forward Latency:**
   Wrapping backward (`Return` in an earlier column than `Send`) incurs **1 internal DSP buffer** (~0.67–1.33 ms at `48 kHz`) — imperceptible on serial chain wraps and mathematically essential for closed digital feedback loops, but a guaranteed comb-filter hazard if a backward-wrapped dry signal is summed in parallel with an unwrapped dry signal. Teleporting forward (`Return` in a later column than `Send`) runs within the same DSP evaluation pass without backward-buffer delay.

---

## 2. Sub-types

The `FBRETURN` block family has **no sub-types** (`subtypes = 0` in the FW 13.00 catalog). Both instances (`Return 1`, `effectId=186`, and `Return 2`, `effectId=187`) expose identical DSP processing and parameters, differing solely in their hardwired 1:1 pairing with `Send 1` and `Send 2`.

---

## 3. Parameters

All **4** controllable FW 13.00 parameters from the authoritative hardware catalog (utility `FDBKRET_BYPASS`, pid=5, is excluded from controllable sound-shaping controls):

### `FDBKRET_RETLEVEL` — Label: `"Retlevel"` (pid=0, cont `[0 .. 100 %]`, linear taper)

- **TECHNICAL:** Linear-taper digital gain multiplier spanning `0.0` to `100.0 %` (`rawMin = 0.0`, `rawMax = 1.0`, `scale = 100.0`, `0.1 %` step; **default `0.0 %`**) scaling ONLY the stereo audio arriving over the internal virtual bus from the paired `Send` block (`Send 1 → Return 1`, `Send 2 → Return 2`). Applied prior to summation with any left-hand direct grid input and prior to `Level` (`FDBKRET_LEVEL`) and `Pan` (`FDBKRET_PAN`).
- **FUNCTIONAL:**
  - **`0.0 %` (Safe Factory Default):** Silences the incoming virtual `Send` signal completely so adding a `Send`/`Return` pair to a preset never triggers accidental runaway feedback.
  - **`15.0–35.0 %` (Safe Creative Loop Sweet Spot):** Ideal starting zone for custom external feedback loops containing a Delay + Pitch/Filter/Modulation chain, producing 2–6 clean, musical decaying repeats that evolve progressively on each pass.
  - **`40.0–65.0 %` (Lush Ambient Trails & Climbing Shimmers):** Produces long, atmospheric regenerating tails where pitch-shifted, filtered, or phaser-swept echoes bloom organically beneath your playing.
  - **`70.0–95.0 %` (Near-Infinite Sustain / Controlled Self-Oscillation):** Pushes a filtered/delay feedback loop to the edge of infinite regeneration or dub-style oscillation. Only safe when in-loop blocks have net unity or sub-unity gain and frequency limiting (Low/High-Cut Filter); attach an Expression Pedal modifier so you can pull back immediately.
  - **`100.0 %` (Lossless Unity Transfer):** Mandatory setting for **Long Serial Chain Wrapping** (Column 14 → Column 1) and clean parallel grid teleports so audio arrives at exact `1.0×` unity amplitude with zero level loss.
- **INTERDEPENDENCIES:**
  - **Paired Gain Math:** Multiplies directly with `Send`'s `Sendlevel` (`FDBKSEND_SENDLEVEL`) and `Return`'s `Level` (`FDBKRET_LEVEL`): `Gain_virtual = (Sendlevel / 100) × (Retlevel / 100) × 10^(Level / 20)`. If `Sendlevel = 0 %`, raising `Retlevel` yields silence.
  - **Runaway Loop Threshold:** Inside a closed feedback loop, round-trip gain equals `Gain_virtual × Π(in-loop block gains)`. If round-trip gain reaches or exceeds `1.0`, oscillation runs away exponentially; always place a Delay inside the loop and verify unity/sub-unity block levels before exceeding `35 %`.
  - **No Separate `Mix` Control in FW 13.00:** Unlike legacy Axe-Fx II / 2023 Blocks Guide notes, FW 13.00 `FBRETURN` has no `Mix` parameter. When `Return` has an unwired left input (e.g., Column 1 serial wrap), `Retlevel = 100 %` delivers 100% pure returned signal with zero direct bleed; when wired inline (`Dry → Return`), `Retlevel` additively blends the returned loop signal into the direct incoming audio.
  - **Bypass Interaction:** Bypassing `Return` immediately cuts the `Retlevel` feed in all three `Bypass Mode` options (`THRU`, `MUTE FX OUT`, `MUTE OUT`). Accepts Fractal Modifiers (Expression Pedal, Scene Controllers, Envelope/ADSR) for real-time feedback swells.

### `FDBKRET_LEVEL` — Label: `"Level"` (pid=1, cont `[-80 .. 20 dB]`, linear taper)

- **TECHNICAL:** Linear-taper post-summation master output gain stage spanning `-80.0` to `+20.0 dB` (`0.1 dB` step; default `0.0 dB` = unity `1.0×`; `-80.0 dB` = effective full mute) scaling the combined stereo signal (both the `Retlevel`-scaled virtual return and any wired left-side direct grid input) before it exits the `Return` block onto the grid.
- **FUNCTIONAL:**
  - **`0.0 dB` (Unity — Standard Baseline):** Leave at `0.0 dB` for transparent serial chain wrapping (`Sendlevel = 100 %`, `Retlevel = 100 %`, `Level = 0.0 dB`) and for inline feedback loops (`Dry → Return → Loop → Send`) so bypassing `Return` in `THRU` mode creates zero volume jump and loop feedback math stays intuitive.
  - **`-18.0 to -3.0 dB` (Parallel Wet-Lane Trim / Sub-Unity Loop Damping):** Useful when `Return` receives a clean forward teleport on a parallel wet-only row (acting as a dedicated lane trim), or for subtly damping a hot feedback loop if downstream effects add slight gain. Note that on a parallel feedback loop, trimming overall wet volume *downstream* (e.g., at `Out 1`'s Row Level `Level 3–6`) is usually superior because it scales audible wet mix without altering loop decay rate!
  - **`+0.5 to +20.0 dB` (Clean Makeup Gain):** Provides digital boost when wrapping an intentionally attenuated sub-chain — **use extreme caution inside closed feedback loops**, where positive `Level` compounds multiplicatively on every single pass (`+3.0 dB` = `1.41×` per cycle!) and rapidly triggers runaway oscillation.
  - **`-80.0 dB` (Effective Mute):** Completely silences the `Return` block output.
- **INTERDEPENDENCIES:**
  - **Inside Closed Loops:** Because `Level` sits inside the feedback path whenever `Return` is upstream of `Send`, changing `Level` changes **both** output loudness AND round-trip feedback decay rate (`10^(Level / 20)` per pass). Keep `Level = 0.0 dB` in closed loops and control feedback exclusively with `Retlevel` (`0..100 %`).
  - **Coupled with `Bypass Mode` (`FDBKRET_BYPASSMODE`):**
    - In **`MUTE FX OUT`** mode, `Level` **remains active on the direct left-side pass-through path even when `Return` is bypassed** — keep `Level` near `0.0 dB` in series unless you intentionally want that gain trim persistent during bypass.
    - In **`THRU`** mode, bypassing `Return` skips `Level` completely (unity shunt), so non-zero `Level` settings cause an audible level step on bypass.
    - In **`MUTE OUT`** mode, bypassing `Return` hard-mutes output regardless of `Level`.

### `FDBKRET_PAN` — Label: `"Pan"` (pid=2, cont `[-100 .. 100]`, linear taper)

- **TECHNICAL:** Linear-taper post-summation stereo balance/pan stage spanning `-100` (full Left; Right channel attenuated to silence) through `0` (centered unity Left & Right, default) to `+100` (full Right; Left channel attenuated to silence), `0.2` step (`rawMin = -1.0`, `rawMax = 1.0`, `scale = 100.0`). Operates as a stereo balance control on the combined stereo output leaving the `Return` block.
- **FUNCTIONAL:**
  - **`0` (Center Unity — Standard Default):** Preserves full, balanced stereo imaging for serial chain wraps and stereo feedback loops (ping-pong delays, stereo choruses, wide reverbs).
  - **`-100 to -35` or `+35 to +100` (Asymmetric Stereo Placement):** On a parallel `Return` lane carrying a mono delay, pitch shimmer, or filtered ambient loop, panning off-center (`±45` to `±80`) tucks the recirculating texture neatly to one side of the stereo field — creating wide Wet-Dry-Wet style separation that leaves center-panned dry guitar punchy and uncluttered.
  - **Dynamic LFO Modulation:** Attaching an LFO modifier (`±40` to `±75`) to `Pan` on a parallel feedback return gently sweeps the ambient cloud across the stereo panorama.
- **INTERDEPENDENCIES:**
  - **Recursive Pan Collapse Inside Stereo Loops:** Because `Pan` sits inside the loop when `Return` feeds `Send`, offsetting `Pan` away from `0` attenuates the opposite channel on *every* recirculation pass — turning a stereo ping-pong delay into a one-sided drifting echo! Keep `Pan = 0` inside true stereo loops unless you specifically want progressive lateral drift; instead pan downstream at `Out 1` `Pan 1–6` if you want static stereo placement without recursive imbalance.
  - **Global Mono Output Caution:** Stacks upstream of downstream `Balance` and `Out 1` `Pan 1–6` / `Balance`. If Global `Setup > I/O > Audio > Output Mode` is **`Copy L->R`**, a hard-right (`+100`) `Return` disappears completely from physical outputs.
  - **Bypass Interaction:** In `MUTE FX OUT` bypass mode, `Pan` continues to affect the direct left-side pass-through audio even when `Return` is bypassed; `THRU` bypasses `Pan`, and `MUTE OUT` silences both channels.

### `FDBKRET_BYPASSMODE` — Label: `"Bypass Mode"` (pid=3, enum, 3 options)

- **TECHNICAL:** Three-option bypass routing selector (`0 = THRU`, `1 = MUTE FX OUT`, `2 = MUTE OUT`) controlling how both the direct left-side grid input and the virtual returned `Send` bus behave when the `Return` block's bypass state (`FDBKRET_BYPASS`, pid=5) is engaged. Notice that `Return` exposes only these 3 modes (no `MUTE FX IN` or `MUTE IN`), because cutting the virtual return injection inside `Return` already stops new feedback from re-entering downstream loop effects — allowing downstream Delays and Reverbs inside the loop to trail out naturally!
- **FUNCTIONAL:** Because `Send` (`FBSEND`) cannot be bypassed in FW 13.00, bypassing `Return` is your primary footswitch/scene control for breaking a feedback loop or muting a wrapped lane. Pick **`THRU`** for standard inline serial feedback loops at unity (`Level = 0.0 dB`, `Pan = 0`), **`MUTE FX OUT`** for inline loops where you want `Level`/`Pan` preserved on the dry pass-through during bypass, and **`MUTE OUT`** for ALL parallel wet-only `Return` rows (and for serial chain wraps when you want bypassing `Return` to hard-mute that lane).
- **INTERDEPENDENCIES:** Directly coupled with `Level` (`FDBKRET_LEVEL`), `Pan` (`FDBKRET_PAN`), and grid topology (inline vs. parallel). **CRITICAL PARALLEL RULE:** Never leave `Bypass Mode = THRU` (or `MUTE FX OUT` when a dry cable feeds `Return`'s left input) on a parallel wet-only branch alongside a dry shunt — bypassing `Return` would leak a second dry guitar path (`+6 dB` volume jump or phase cancellation). Always set **`Bypass Mode = MUTE OUT`** on parallel `Return` lanes.

#### Enum Values for `FDBKRET_BYPASSMODE`

- **`THRU`** (`ordinal="0"`):
  - **TECHNICAL:** Hard-bypasses the entire `Return` block like a transparent unity shunt: disconnects the virtual `Send` return signal and bypasses `Retlevel`, `Level`, and `Pan`, routing any left-side direct grid input straight through unmodified to the right-side output.
  - **FUNCTIONAL:** Standard choice for inline serial feedback loops (`Dry → Return → [Delay + FX] → Send → Out`) when `Level = 0.0 dB` and `Pan = 0`: bypassing `Return` instantaneously breaks the feedback loop cleanly (acting as a loop-off/panic switch while downstream Delay/Reverb tails continue decaying naturally out to `Out 1`) and passes dry audio untouched. Never use on a parallel wet-only row that has a dry signal wired into `Return`'s left input, as bypassing leaks a duplicate dry copy (`+6 dB` dry doubling).
- **`MUTE FX OUT`** (`ordinal="1"`):
  - **TECHNICAL:** Mutes ONLY the virtual returned signal arriving from the paired `Send` block (the "FX" return path) while keeping any direct left-side grid input routed actively through `Return`'s `Level` (`FDBKRET_LEVEL`) and `Pan` (`FDBKRET_PAN`) output stage during bypass.
  - **FUNCTIONAL:** Choose for inline serial feedback loops when `Return` carries a deliberate non-zero `Level` trim or `Pan` offset that must stay active on your direct pass-through tone when you turn the feedback loop off — preventing any sudden volume or stereo-image jump upon bypass while still opening the feedback loop cleanly so downstream delays decay naturally. Avoid on parallel wet-only branches fed by a dry cable (use `MUTE OUT` instead to guarantee zero dry bleed).
- **`MUTE OUT`** (`ordinal="2"`):
  - **TECHNICAL:** Completely silences the entire stereo output of the `Return` block when bypassed — muting both the virtual returned signal from the paired `Send` block and any direct left-side grid input regardless of `Retlevel`, `Level`, or `Pan`.
  - **FUNCTIONAL:** Mandatory safe choice for parallel wet-only `Return` rows (eliminating any possibility of `+6 dB` dry doubling or comb filtering when bypassed) and for standalone wrapped serial chains (`Return` at Column 1 with no left input) whenever you want bypassing `Return` to act as a clean kill-switch/mute for the entire downstream wrapped branch or runaway feedback panic button.

---

## 4. Interactions Summary

1. **Serial Wrap Unity Chain (`Use Case 1`):**
   - `Send`: `Sendlevel = 100.0 %`, right output unwired (and `Outlevel = -80.0 dB`).
   - `Return`: Left input unwired (e.g., Column 1 of a lower row), `Retlevel = 100.0 %`, `Level = 0.0 dB`, `Pan = 0`, `Bypass Mode = MUTE OUT`.
   - Result: Bit-clean `0.0 dB` stereo continuation with zero direct bleed, 1-buffer (~0.67–1.33 ms) backward wrap delay, and instant mute capability via `Return` bypass.
2. **Closed Feedback Loop Gain Staging (`Use Case 2`):**
   - `Loop Gain = (Send.Sendlevel / 100) × (Return.Retlevel / 100) × 10^(Return.Level / 20) × Π(in-loop block gains)`.
   - Anchor `Send.Sendlevel = 100.0 %`, `Send.Outlevel = 0.0 dB`, `Return.Level = 0.0 dB`, and `Return.Pan = 0`, so **`Retlevel` (`0..100 %`) becomes your single, predictable feedback-amount knob**.
   - Place a **Delay (`Mix = 100 %`, `Feedback = 0 %`)** and an optional **Filter (`Low Cut 150–250 Hz`, `High Cut 3.5–5.0 kHz`)** inside the loop before raising `Retlevel` from `0.0 %` into `15–35 %`!
3. **Why Bypassing `Return` Preserves Downstream Tails Automatically:**
   - Even though `FBRETURN` has no `MUTE FX IN` mode, placing `Return` *upstream* of your loop's Delay/Reverb means bypassing `Return` in `THRU` or `MUTE FX OUT` (inline) or `MUTE OUT` (parallel) immediately cuts the recirculating `Send → Return` feedback loop while any echoes already traveling inside the downstream Delay/Reverb still exit cleanly to `Out 1`!
4. **Parallel Wet-Only Safety:**
   - When running a feedback loop on a parallel row below a dry shunt (`Row 2 = Dry`, `Row 3 = Return 1 → Delay → Pitch/Filter → Send 1 → Out 1`): set the loop's Delay/Pitch/Reverb to `Mix = 100 %`, set `Return 1` `Bypass Mode = MUTE OUT`, and control overall wet blend cleanly at **`Out 1` `Level 3`** (`-12` to `-6 dB`) rather than `Return 1` `Level` — keeping loop decay time independent of audible wet mix!

---

## 5. Recipes

### Recipe 1: Lossless 28-Block Serial Chain Wrap (Column 14 → Row 4 Column 1)
- **Topology:** Row 2 runs `In 1 → ... → Send 1` (Column 14, right output unconnected, `Sendlevel = 100.0 %`, `Outlevel = -80.0 dB`). Row 4 begins at Column 1 with `Return 1` (**left input completely unwired**) `→ ... → Out 1`.
- **Settings (`Return 1`):**
  - `Retlevel = 100.0 %`
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Leaving `Return 1`'s left input unwired at Column 1 eliminates any chance of direct grid bleed without needing a `Mix` knob, while `Retlevel = 100.0 %`, `Level = 0.0 dB`, and `Pan = 0` pass the stereo signal from `Send 1` at exact unity gain to double your serial chain to 28 blocks.

### Recipe 2: 42-Block Dual-Pair Serial Chain (`Return 1` + `Return 2`)
- **Topology:** Row 2 (`In 1 → ... → Send 1` Col 14) → Row 4 (`Return 1` Col 1 `→ ... → Send 2` Col 14) → Row 6 (`Return 2` Col 1 `→ ... → Out 1`), with both `Send` right outputs and both `Return` left inputs unwired.
- **Settings (`Return 1` and `Return 2`):**
  - `Retlevel = 100.0 %`
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Paired Settings (`Send 1` and `Send 2`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = -80.0 dB`
- **Why:** Using both paired FM9 `Send`/`Return` instances cleanly links three full 14-column rows (42 serial slots) at unity gain and ~1% total CPU while leaving alternate rows open for localized parallel wet branches.

### Recipe 3: Safe Climbing-Octave Shimmer Feedback Loop (Delay + Pitch + Filter)
- **Topology:** Parallel Row 3 branched post-Cab into `Out 1` (`Out 1 Level 3 = -8.0 dB`): `Return 1 → Delay (Digital Stereo, Time = 450 ms, Mix = 100 %, Feedback = 0 %) → Pitch (Dual Chromatic, +12 st / +12 st +6 ct detune, Mix = 100 %, Level = -1.0 dB) → Filter (Low Cut 180 Hz, High Cut 4500 Hz) → Send 1 → Out 1` (`Send 1`: `Sendlevel = 100.0 %`, `Outlevel = 0.0 dB`).
- **Settings (`Return 1`):**
  - `Retlevel = 28.0 %` *(SAFETY: ALWAYS start at `0.0 %` and raise slowly into `15–35 %`!)*
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Each 450 ms repeat cycles back through the `+12 st` Pitch shifter to ascend octave by octave (`+12`, `+24`, `+36 st`) while the loop Filter tames harsh upper harmonics, `Retlevel = 28 %` guarantees controlled musical decay, and `Bypass Mode = MUTE OUT` prevents dry doubling when disengaged.

### Recipe 4: Psychedelic Dub Echo Loop (Delay + Phaser + Tilt Filter Inside Loop)
- **Topology:** Parallel Row 3 (or inline serial chain): `Return 1 → Delay (Analog/Tape, Time = 375 ms, Mix = 100 %, Feedback = 0 %, Drive = 1.5) → Phaser (Script 90, Rate = 0.45 Hz, Mix = 65 %) → Filter (Low Cut 200 Hz, High Cut 3200 Hz) → Send 1 → Out 1` (`Send 1`: `Sendlevel = 100.0 %`, `Outlevel = 0.0 dB`).
- **Settings (`Return 1`):**
  - `Retlevel = 42.0 %` *(start at `15–25 %` and walk up to `42 %`)*
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT` *(parallel)* or `THRU` *(inline)*
- **Why:** Putting a Phaser and band-limiting Filter inside an external `Send`/`Return` delay loop causes every successive echo to get increasingly phase-swirled and lo-fi darkened — creating evolving vintage dub and ambient textures impossible with standard internal delay feedback.

### Recipe 5: Expression-Pedal Infinite Freeze / Controlled Self-Oscillation Cloud
- **Topology:** Parallel Row 4 (`Out 1 Level 4 = -7.0 dB`): `Return 1 → Delay (Tape, Time = 500 ms, Mix = 100 %, Feedback = 0 %, Drive = 2.0) → Reverb (Medium Room, Mix = 25 %, Time = 1.2 s) → PEQ (Low Cut 150 Hz, High Cut 3800 Hz) → Send 1 → Out 1` (`Send 1`: `Sendlevel = 100.0 %`, `Outlevel = 0.0 dB`).
- **Settings (`Return 1`):**
  - `Retlevel = 20.0 % to 88.0 %` *(Modifier: `External 1` Expression Pedal, Min = `20.0 %`, Max = `88.0 %`, Damping = `30 ms` — verify max stays cleanly below runaway clipping!)*
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Sweeping `Retlevel` from `20 %` (tidy repeats) up to `88 %` with a smoothed Tape Delay, light Reverb diffusion, and loop EQ swells chords into a warm, endlessly breathing ambient pad while preserving an instant `MUTE OUT` bypass safety cut.

### Recipe 6: Asymmetric Offset-Panned Ambient Counterpoint Return
- **Topology:** Parallel Row 4 carrying a mono Delay (`Time = 340 ms`, `Mix = 100 %`, `Feedback = 0 %`) + Chorus feedback loop via `Send 2 → Return 2` alongside centered Row 2 dry guitar and a left-panned (`-60`) Row 3 short slapback into `Out 1`.
- **Settings (`Return 2`):**
  - `Retlevel = 32.0 %`
  - `Level = -4.0 dB`
  - `Pan = +65` *(offsets ambient feedback wash to the right side of the stereo image)*
  - `Bypass Mode = MUTE OUT`
- **Paired Settings (`Send 2`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = 0.0 dB`
- **Why:** Because this loop runs mono-source material rather than wide stereo ping-pong, setting `Pan = +65` and `Level = -4.0 dB` carves out a dedicated right-side pocket for the decaying modulated repeats so center-panned dry rhythm articulation stays crystal clear — and `MUTE OUT` keeps the parallel lane dead quiet when bypassed.

---

## 6. Source Discrepancies

The following concrete differences exist between older/generic Fractal documentation (June 2023 Fractal Audio Blocks Guide, legacy Axe-Fx II manuals/wiki pages) and the **authoritative FM9 FW 13.00 hardware catalog**:

1. **Absence of a `Mix` Parameter in FM9 FW 13.00:** The June 2023 Fractal Audio Blocks Guide (and older Axe-Fx II guides) mentions a **`Mix`** parameter on the Return block (instructing users to set `Mix = 100 %` during serial chain wrapping so direct audio does not bleed through). In the **authoritative binary-mined FM9 FW 13.00 catalog**, `FBRETURN` exposes **no `Mix` parameter** (`pid=4` is unpopulated; only `FDBKRET_RETLEVEL`, `FDBKRET_LEVEL`, `FDBKRET_PAN`, `FDBKRET_BYPASSMODE`, and utility `FDBKRET_BYPASS` exist). In FW 13.00, leaving `Return`'s **left-hand grid input unwired** (e.g., at Column 1) achieves 100% pure returned signal with zero direct bleed, while wiring a direct input into `Return`'s left side additively sums the direct signal with `Retlevel`-scaled virtual audio.
2. **Parameter Display Label Nomenclature:** Manuals and the Blocks Guide commonly refer to `FDBKRET_RETLEVEL` as **"Return Level"**, `FDBKRET_LEVEL` as **"Output Level"** (or "Level"), and `FDBKRET_PAN` as **"Balance"**, whereas the authoritative FM9 FW 13.00 hardware catalog labels them **`"Retlevel"`** (pid=0), **`"Level"`** (pid=1), and **`"Pan"`** (pid=2). Functionally, `Pan` still acts as a `-100..+100` stereo balance control.
3. **Bypass Mode Inventory (`3` Options Only):** Unlike Delay/Reverb blocks that offer 5–6 bypass modes including `MUTE FX IN` and `MUTE IN`, `FBRETURN` in FW 13.00 exposes exactly **3 options**: `THRU` (`0`), `MUTE FX OUT` (`1`), and `MUTE OUT` (`2`).
4. **Instance Count & Pairing:** FM9 FW 13.00 provides **`2` instances** (`Return 1`, `Return 2`; effect IDs `186, 187`) paired 1:1 with `Send 1` and `Send 2` on the 14×6 grid (vs. single-instance `Feedback Return` on legacy Axe-Fx II).
5. **Internal Virtual Return vs. Physical Hardware Return:** On the FM9, physical outboard pedal/amp returns use **`In 2`/`In 3`** blocks rather than `Return 1`/`Return 2`.

---

## 7. Sources

- **Tier 1 — Fractal Audio Blocks Guide (Official Manual — Send & Return Blocks & Common Mix/Bypass Modes):** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Authoritative paired `Send 1/2 ↔ Return 1/2` architecture, Return Level startup safety warning (`0 %` default), Output Level/Balance/Bypass Mode behavior (`THRU`, `MUTE FX OUT`, `MUTE OUT`), serial chain wrapping, and custom feedback loop routing.
- **Tier 1 — Fractal Audio FM9 Owner's Manual (Official Manual — The Grid, Parallel Routing & Internal Loops):** [https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — FM9 14×6 stereo grid specifications, parallel wet-only bypass rules, CPU budgeting, and distinction between internal `Return` blocks and physical `In 2`/`In 3` blocks.
- **Tier 1 — Fractal Audio Wiki (Send and Return Blocks & Bypass Modes Reference):** [https://wiki.fractalaudio.com/wiki/index.php?title=Send_and_Return_blocks](https://wiki.fractalaudio.com/wiki/index.php?title=Send_and_Return_blocks) and [https://wiki.fractalaudio.com/wiki/index.php?title=Bypass_mode](https://wiki.fractalaudio.com/wiki/index.php?title=Bypass_mode) — Community-verified Cliff Chase / Yek documentation on Feedback Return summing, safe feedback-loop setup, `THRU` vs. `MUTE FX OUT` vs. `MUTE OUT` behavior, and 1-buffer backward latency.
- **Tier 1 — Fractal Audio Wiki (FM9 Firmware Release Notes):** [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9) — FM9 firmware history through FW 13.00.
- **Tier 2 — Fractal Audio Forum (Expert Feedback Loop & Grid Extension Threads — Cliff Chase, Yek, Leon Todd, Bakerman, Cooper Carter):** [https://forum.fractalaudio.com/](https://forum.fractalaudio.com/) — Deep dives on shimmer/pitch/phaser feedback loop gain staging, 1-buffer (~32/64 sample at 48 kHz) DSP latency mechanics, parallel wet-only `MUTE OUT` requirements, and Expression Pedal runaway-safe oscillation curves.
