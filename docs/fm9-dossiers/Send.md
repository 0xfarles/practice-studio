# FM9 Block Dossier: Send (`FBSEND`) — Firmware 13.00

- **Block Family:** `FBSEND` (`Send`, Grid label `Send`, Max instances: `2` — `Send 1` `effectId=182` & `Send 2` `effectId=183`; paired 1:1 with `Return 1` & `Return 2`)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `0` subtypes, `2` controllable parameters; **no bypass parameter** — Send cannot be bypassed)
- **Block Type:** Internal stereo virtual-bus transmitter ("Feedback Send") for wireless grid teleportation, serial chain wrapping (28–42 block chains across the 14×6 grid), and custom internal feedback loops (~0.5% CPU or less)

---

## 1. Overview

The Fractal Audio FM9 **Send** block (`Send 1`, `Send 2`; grid label `Send`; family `FBSEND`, historically called **Feedback Send**) is the transmitting half of the FM9's paired internal stereo grid-teleportation system (`Send 1 ↔ Return 1` and `Send 2 ↔ Return 2`). Normally, audio on the FM9's **14-column × 6-row** stereo DSP grid must flow strictly left-to-right from Column 1 toward Column 14. Placing a `Send` block anywhere on the grid invisibly transmits a full-bandwidth stereo copy of its input audio to its matching `Return` (`FBRETURN`) block anywhere else on the grid — earlier column, later column, or a completely different row — without drawing a visible grid wire, consuming negligible CPU (~0.5% or less), and using **zero physical rear-panel jacks**.

> **Important Distinction (Internal vs. Physical Loops):** Do not confuse `Send` (`FBSEND`) / `Return` (`FBRETURN`) with physical outboard effects loops or 4-Cable Method (4CM) routing. On the FM9, external hardware loops use physical **`Out 2`/`Out 3`** and **`In 2`/`In 3`** blocks; `Send 1/2` and `Return 1/2` operate **100% internally inside the digital DSP grid**.

### Paired Grid-Teleportation Architecture (`Send 1 ↔ Return 1`, `Send 2 ↔ Return 2`)

- **Strict 1:1 Instance Pairing:** `Send 1` (`effectId=182`) transmits exclusively to `Return 1` (`effectId=186`), and `Send 2` (`effectId=183`) transmits exclusively to `Return 2` (`effectId=187`). Both blocks of a pair must be present on the grid for the virtual link to carry audio.
- **No Bypass Capability:** Unlike `Return`, `Send` has **no bypass parameter** in FW 13.00 and cannot be bypassed via footswitch or scene. On the grid it always passes audio both virtually (governed by `Sendlevel`) and rightward (governed by `Outlevel`, if wired to the next column). To disable a loop dynamically, either modulate `Sendlevel` down to `0.0 %` or bypass the paired `Return` block.
- **Dual-Output Signal Topology Inside `Send`:**
  1. **Virtual Send Bus Output (`FDBKSEND_SENDLEVEL`, `0..100 %`):** Taps the stereo input arriving at `Send`, scales it linearly (`0.0` to `1.0`), and transmits it invisibly to the matching `Return` block.
  2. **Rightward Grid Pass-Through Output (`FDBKSEND_OUTLEVEL`, `-80..20 dB`):** Independently scales the stereo signal exiting the **right side** of the `Send` block onto the continuing grid cable (acting as a transparent unity shunt at `0.0 dB`, or muting the rightward through-path at `-80.0 dB`).

### Primary Use Cases & DSP Latency Mechanics

1. **Use Case 1 — Long Serial Chains (28 to 42 Blocks Across Rows):**
   When a complex preset exceeds the 14 horizontal columns of a single grid row, place `Send 1` at **Column 14** (e.g., Row 2 Col 14) with its right output **left unconnected** (and/or `Outlevel = -80.0 dB` if wired inline) and `Sendlevel = 100.0 %`. Place `Return 1` at **Column 1** of a lower row (e.g., Row 4 Col 1, **left input unwired**, `Retlevel = 100.0 %`, `Level = 0.0 dB`) to seamlessly extend the chain up to **28 blocks**. Repeating the wrap with `Send 2` (Row 4 Col 14) → `Return 2` (Row 6 Col 1) unlocks up to **42 serial blocks** cleanly across the 14×6 grid.
2. **Use Case 2 — Custom Creative Feedback Loops (External Effect Recursion):**
   Built-in Delay blocks only feed back through their own internal EQ/diffusion/modulation. By placing `Return 1` **upstream** of an arbitrary chain of blocks (e.g., `Delay [Mix 100%, Feedback 0%] → Pitch / Filter / Phaser / Chorus / Reverb / Drive`) and `Send 1` **downstream** of that chain (`Sendlevel = 100.0 %`, `Outlevel = 0.0 dB`), every repeating echo cycles back through every effect inside the loop — producing climbing-octave shimmers, progressively mutating phaser/filter dub echoes, or blooming ambient clouds.
   - **CRITICAL RUNAWAY OSCILLATION WARNING:** Always place a **time-based Delay block** (or MultiTap/Reverb) inside any closed `Return → ... → Send` loop, and **ALWAYS start `Return`'s `Retlevel` at `0.0 %`** (raising cautiously into `15–35 %`)! Without a Delay in the loop, audio recirculates at **1 internal DSP buffer (~0.67–1.33 ms)**, causing an instant ear-piercing metallic shriek or speaker-threatening digital clipping if round-trip gain approaches unity (`1.0`).
3. **Use Case 3 — Clean Forward Grid Teleports & Untangled Parallel Splits:**
   Need to send a post-Cab or pre-Amp tap across four crowded rows without drawing messy diagonal shunts? Drop `Send 2` at the tap point (`Sendlevel = 100.0 %`, `Outlevel = 0.0 dB`) and `Return 2` on an empty bottom row.
4. **Backward vs. Forward 1-Buffer Latency Rule:**
   Because the FM9 evaluates the grid left-to-right in fixed audio buffers (frames of 32 samples ≈ `0.67 ms` or 64 samples ≈ `1.33 ms` at `48 kHz`):
   - **Forward teleport** (`Return` placed in a later column than `Send`) executes within the current processing pass with **no backward-hop buffer delay**.
   - **Backward teleport** (`Return` placed in an earlier column than `Send` — such as wrapping Column 14 → Column 1, or closing any feedback loop) introduces **exactly 1 internal DSP audio buffer** of latency (~0.67–1.33 ms). This delay is musically imperceptible on a pure serial wrap (zero phase issue when no unwrapped parallel copy sums with it) and is mathematically necessary to make digital feedback loops computable without zero-delay lockup. However, **never sum a backward-wrapped dry path in parallel with an unwrapped dry path**, or the 1-buffer offset will create audible comb filtering.

---

## 2. Sub-types

The `FBSEND` block family has **no sub-types** (`subtypes = 0` in the FW 13.00 catalog). Both instances (`Send 1`, `effectId=182`, and `Send 2`, `effectId=183`) are functionally identical DSP routers differing only in which `Return` instance (`Return 1` vs. `Return 2`) receives their virtual stereo bus.

---

## 3. Parameters

All **2** controllable FW 13.00 parameters from the authoritative hardware catalog:

### `FDBKSEND_SENDLEVEL` — Label: `"Sendlevel"` (pid=0, cont `[0 .. 100 %]`, linear taper)

- **TECHNICAL:** Linear-taper digital gain multiplier spanning `0.0` to `100.0 %` (`rawMin = 0.0`, `rawMax = 1.0`, `scale = 100.0`, `0.1 %` step) applied exclusively to the stereo signal tapped off the `Send` block's input and transmitted over the internal virtual bus to its paired `Return` block (`Send 1 → Return 1`, `Send 2 → Return 2`). Operates entirely in parallel with — and upstream of — the block's rightward pass-through gain stage (`FDBKSEND_OUTLEVEL`).
- **FUNCTIONAL:**
  - **`100.0 %` (Unity Tap — Standard Default):** Transmits the unattenuated (`1.0×`) stereo signal to the paired `Return` block. Use `100.0 %` for lossless serial grid wrapping (Column 14 → Column 1), clean parallel grid teleports, and as the standard fixed baseline in creative feedback loops (leaving `Return`'s `Retlevel` as the single master feedback control).
  - **`0.0 %` (Virtual Bus Mute):** Completely cuts audio transmitted to the paired `Return` block without affecting audio continuing rightward out of `Send`. Because `Send` cannot be bypassed in FW 13.00, pulling `Sendlevel` to `0.0 %` via a Scene Controller or Expression Pedal is the cleanest way to shut off a feedback-loop send dynamically while keeping the dry/main rightward signal flowing untouched.
  - **`15.0–75.0 %` (Dynamic Send Sculpting):** Attach an Expression Pedal or Envelope/ADSR modifier to `Sendlevel` (`0 %` to `100 %`) when `Send` sits downstream of a Delay/Reverb loop (or feeds a parallel ambient lane via `Return`) so you can momentarily inject phrases into an ambient feedback wash and then pull back to `0 %` without altering your direct rightward signal.
- **INTERDEPENDENCIES:**
  - **Multiplicative Pairing with `Return`:** Total virtual-bus gain between `Send` and `Return` equals `Sendlevel × Return.Retlevel × 10^(Return.Level / 20)`. If either `Sendlevel = 0.0 %` or `Return.Retlevel = 0.0 %`, zero signal arrives at `Return`'s output.
  - **Closed-Loop Stability:** In a feedback loop (`Return → [FX] → Send`), round-trip loop gain equals `Sendlevel × Return.Retlevel × 10^(Return.Level / 20) × Π(in-loop block gains)`. Keep `Sendlevel = 100.0 %` and dial `Return.Retlevel` up cautiously from `0.0 %` (starting at `15–35 %`) — or fix `Return.Retlevel` at a safe maximum (e.g., `60–85 %`) and ride `Sendlevel` (`0–100 %`) with an Expression Pedal so you can never push loop gain past your calibrated ceiling.
  - **Independent of `Outlevel`:** Changing `Sendlevel` has zero effect on the rightward grid output controlled by `FDBKSEND_OUTLEVEL`, and muting `Outlevel` to `-80.0 dB` does not attenuate `Sendlevel`.

### `FDBKSEND_OUTLEVEL` — Label: `"Outlevel"` (pid=1, cont `[-80 .. 20 dB]`, linear taper)

- **TECHNICAL:** Linear-taper digital output gain stage spanning `-80.0` to `+20.0 dB` (`0.1 dB` step; `0.0 dB` = unity `1.0×` pass-through; `-80.0 dB` = effective full mute) governing ONLY the stereo audio exiting the **right-hand grid output** of the `Send` block onward to the next column. Does not affect the virtual signal transmitted to the paired `Return` block (governed solely by `FDBKSEND_SENDLEVEL`).
- **FUNCTIONAL:**
  - **`0.0 dB` (Unity Shunt Pass-Through — Standard Default):** Allows the incoming stereo signal to continue rightward along the grid at exact unity gain while simultaneously tapping a copy to the paired `Return` block. Required whenever `Send` sits mid-chain in an inline feedback loop (`Return → Delay → FX → Send → Out 1`) or serves as a mid-chain parallel split feeding an auxiliary row.
  - **`-80.0 dB` (Effective Rightward Mute — Inline Duplicate-Bleed Prevention!):** Completely silences the rightward grid output of `Send` while `Sendlevel = 100.0 %` continues feeding the paired `Return` block at full strength. **Critical gotcha:** If `Send` sits inline on a connected grid lane (wired to a block or shunt to its right) during a chain wrap or breakaway teleport and `Outlevel` is left at `0.0 dB`, a duplicate copy of your audio continues rightward alongside the wrapped path — causing `+6 dB` dry doubling or 1-buffer comb filtering! Either pull **`Outlevel = -80.0 dB`** OR simply **leave the right-hand output of `Send` unconnected on the grid** (best practice at Column 14).
  - **`-6.0 to +20.0 dB` (Independent Through-Path Trim/Boost):** Lets you attenuate or cleanly boost the continuing rightward lane (for instance, padding a dry through-path `-3.0 dB` downstream of a tap, or adding makeup gain) without changing the level hitting the paired `Return` block.
- **INTERDEPENDENCIES:**
  - **Completely Independent of `Sendlevel`:** Dropping `Outlevel` to `-80.0 dB` leaves the virtual send bus (`Sendlevel`) 100% intact.
  - **Irrelevant When Right Output Is Unconnected:** When `Send` terminates a row (e.g., at Column 14 with no cable drawn to the right), `Outlevel` has no audible effect because no rightward path exists — leaving the right output unconnected is the most foolproof guarantee against duplicate dry bleed.
  - **No Bypass Parameter Workaround:** Because `Send` cannot be bypassed, attaching a Scene Controller or Expression Pedal to `Outlevel` (`-80.0` to `0.0 dB`) can selectively mute or fade the continuing rightward lane per scene while keeping the virtual send bus active.

---

## 4. Interactions Summary

1. **The Master Virtual-Link Gain Equation:**
   - Virtual send-to-return transfer: `Gain_virtual = (Send.Sendlevel / 100) × (Return.Retlevel / 100) × 10^(Return.Level / 20)`.
   - For **lossless serial wrapping (Use Case 1)**: `Send.Sendlevel = 100.0 %`, `Send.Outlevel = -80.0 dB` (and right output unwired), `Return.Retlevel = 100.0 %`, `Return.Level = 0.0 dB`, `Return.Pan = 0`, with `Return`'s left input unwired. Exact `0.0 dB` unity transfer, zero duplicate bleed!
2. **Feedback Loop Gain & Runaway Oscillation Prevention (Use Case 2):**
   - Round-trip loop gain: `Gain_loop = (Send.Sendlevel / 100) × (Return.Retlevel / 100) × 10^(Return.Level / 20) × Π(Gain_in_loop_blocks)`.
   - If `Gain_loop < 1.0`, echoes decay naturally; at `Gain_loop ≈ 1.0`, sound sustains infinitely; if `Gain_loop > 1.0`, amplitude grows exponentially on every pass into harsh digital clipping or loud squealing!
   - **Three Non-Negotiable Safety Rules:**
     1. Always include a **Delay** (or time-based buffer block, `Mix = 100 %`, `Feedback = 0 %`) inside the loop so recirculation happens at musical echo intervals (200–600 ms) rather than the 1-buffer (~0.67–1.33 ms) period.
     2. Always start `Return.Retlevel` at **`0.0 %`** (its factory default) and walk up slowly into **`15–35 %`**.
     3. Insert a **Filter / PEQ** inside the loop (e.g., Low Cut `150–250 Hz`, High Cut `3.5–5.0 kHz`) whenever using Pitch, Drive, or high feedback (`> 50 %`) so cumulative sub-bass mud and piercing high-frequency buildup self-limit organically.
3. **Preventing Duplicate Dry Bleed & Comb Filtering:**
   - Never leave a connected rightward cable out of `Send` at `Outlevel = 0.0 dB` if that signal later merges back with a backward-wrapped `Return` copy of the same dry audio: the 1-buffer (~0.67–1.33 ms) backward hop creates severe high-frequency comb filtering. Disconnect the right side of `Send` (or set `Outlevel = -80.0 dB`) for serial wraps, and keep feedback-loop effects set to `Mix = 100 %` on parallel wet rows.
4. **Dynamic Control Without a Bypass Toggle on `Send`:**
   - Since `Send` cannot be bypassed, control loops dynamically either by (a) toggling bypass on the paired **`Return`** block (`Bypass Mode = THRU` or `MUTE FX OUT` inline; `MUTE OUT` in parallel), or (b) modulating **`Sendlevel`** (`0–100 %`) with an Expression Pedal or Scene Controller to gate new audio entering the virtual bus.

---

## 5. Recipes

### Recipe 1: 28-Block Serial Grid Wrap (Column 14 → Row 4 Column 1, Zero Bleed)
- **Topology:** Row 2 runs `In 1 → Comp → Wah → Drive 1 → Drive 2 → Amp → Cab → PEQ → Chorus → Phaser → Flanger → Tremolo → Delay 1 → Send 1` (Column 14; **right output of `Send 1` left unconnected**). Row 4 begins at Column 1 with `Return 1` (**left input unconnected**) `→ Delay 2 → MultiTap → Plex → Reverb 1 → Reverb 2 → GEQ → Enhancer → Out 1`.
- **Settings (`Send 1`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = -80.0 dB` *(belt-and-suspenders mute; right side is also physically unconnected)*
- **Paired Settings (`Return 1`):**
  - `Retlevel = 100.0 %`
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Setting `Sendlevel = 100.0 %` with an unwired right output (and `Outlevel = -80.0 dB`) hands the full stereo signal cleanly to `Return 1` at Column 1 of Row 4 with exact unity gain and zero possibility of duplicate rightward audio bleed, doubling available serial grid length to 28 columns with only one imperceptible ~0.67–1.33 ms internal buffer hop.

### Recipe 2: 42-Block Triple-Row "Kitchen Sink" Chain (`Send 1/Return 1` + `Send 2/Return 2`)
- **Topology:** Row 2 (`In 1 → ... → Send 1` at Col 14, right unwired) wraps to Row 4 (`Return 1` at Col 1, left unwired `→ ... → Send 2` at Col 14, right unwired) which wraps to Row 6 (`Return 2` at Col 1, left unwired `→ ... → Out 1`), utilizing both FM9 Send/Return pairs for a massive studio/worship/cover-band mega-preset.
- **Settings (`Send 1` and `Send 2`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = -80.0 dB` *(right output unwired on both instances)*
- **Paired Settings (`Return 1` and `Return 2`):**
  - `Retlevel = 100.0 %`
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Cascading both independent pairs (`Send 1 → Return 1` and `Send 2 → Return 2`) unlocks up to 42 serial block slots on the FM9's 14×6 grid at <1% combined CPU while keeping rows neatly spaced (Rows 2, 4, 6) so you still have Rows 1, 3, and 5 free for local parallel branches.

### Recipe 3: Inline Mid-Chain Breakaway Teleport (Zero Duplicate Rightward Bleed)
- **Topology:** A preset where `Send 1` sits inline mid-row (e.g., Row 2 Col 7, wired into a bypassed/alternate block on Col 8) and you want 100% of audio rerouted via `Send 1 → Return 1` down to Row 5 without ANY audio leaking rightward into Col 8.
- **Settings (`Send 1`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = -80.0 dB` *(effective mute kills rightward pass-through completely)*
- **Paired Settings (`Return 1`):**
  - `Retlevel = 100.0 %`
  - `Level = 0.0 dB`
- **Why:** Dropping `Outlevel` to `-80.0 dB` completely silences the rightward grid wire exiting `Send 1` while `Sendlevel = 100.0 %` keeps the virtual teleport feed at full unity — eliminating the classic inline `Send` gotcha of duplicate dry doubling or 1-buffer comb filtering.

### Recipe 4: Custom Pitch-Shimmer Delay Feedback Loop (Mid-Chain Unity Tap)
- **Topology:** Parallel wet Row 3 (fed from `Cab` on Row 2, feeding `Out 1` with `Out 1 Level 3 = -8.0 dB`): `Return 1 → Delay (Digital Stereo, Time = 440 ms, Mix = 100 %, Feedback = 0 %) → Pitch (Dual Chromatic, Voice 1 = +12 st, Voice 2 = +12 st detuned +5 ct, Mix = 100 %, Level = -1.0 dB) → Filter (Low Cut 180 Hz, High Cut 4500 Hz) → Send 1 → Out 1`.
- **Settings (`Send 1`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = 0.0 dB` *(critical: keeps the processed shimmer stream flowing rightward into `Out 1` at unity!)*
- **Paired Settings (`Return 1`):**
  - `Retlevel = 28.0 %` *(ALWAYS start at `0.0 %` and raise slowly into `15–35 %`!)*
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Leaving `Outlevel = 0.0 dB` sends the processed audio onward to `Out 1` while `Sendlevel = 100.0 %` feeds the exact same output backward into `Return 1`, so each 440 ms echo climbs another octave (`+12`, `+24`, `+36 st`) and passes through the Filter to stay silky rather than shrill.

### Recipe 5: Expression-Pedal "Phrase Catcher" Ambient Loop Injector
- **Topology:** Inline or parallel loop (`Return 1 → Delay [Tape, Time = 500 ms, Mix = 100 %, Feedback = 0 %] → Chorus [Mix = 50 %] → Filter [Low Cut 160 Hz, High Cut 3800 Hz] → Send 1 → Out 1`), where an Expression Pedal (`External 1`) controls `Sendlevel` dynamically.
- **Settings (`Send 1`):**
  - `Sendlevel = 0.0 % to 100.0 %` *(Modifier: `External 1`, Min = `0.0 %`, Max = `100.0 %`, Damping = `25 ms`)*
  - `Outlevel = 0.0 dB` *(dry/initial delay always passes rightward uninterrupted)*
- **Paired Settings (`Return 1`):**
  - `Retlevel = 72.0 %` *(calibrated safe maximum feedback ceiling; verify zero clipping before gigging)*
  - `Level = 0.0 dB`
  - `Bypass Mode = MUTE OUT` *(parallel)* or `THRU` *(inline)*
- **Why:** Modulating `Sendlevel` instead of `Retlevel` lets `Return 1` enforce a hard maximum feedback ceiling (`72 %`) while your foot smoothly fades loop regeneration in and out from `0 %` to `100 %` — catching a single chord into a swirling wash and cleanly releasing it without touching your rightward `Outlevel = 0.0 dB` guitar signal.

### Recipe 6: Clean Forward Grid Teleport / Parallel Aux Split (Zero Backward-Buffer Latency)
- **Topology:** On a densely packed 6-row preset, tap post-Cab audio on Row 2 Column 6 using `Send 2`, and receive it on Row 6 Column 7 (or later) via `Return 2 → Plex Delay (Mix = 100 %) → Out 2` (dedicated ambient stem or separate stage wedge) without crossing diagonal wires over Rows 3–5.
- **Settings (`Send 2`):**
  - `Sendlevel = 100.0 %`
  - `Outlevel = 0.0 dB` *(main Row 2 signal continues rightward at unity)*
- **Paired Settings (`Return 2`):**
  - `Retlevel = 100.0 %`
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = MUTE OUT`
- **Why:** Placing `Return 2` in a **later column** than `Send 2` performs a forward teleport within the same DSP processing frame (zero backward-buffer latency and zero phase risk if later re-summed), keeping complex FM9 grids visually tidy while consuming <0.5% CPU.

---

## 6. Source Discrepancies

The following concrete differences exist between older/generic Fractal documentation (June 2023 Fractal Audio Blocks Guide, legacy Axe-Fx II docs/forum threads) and the **authoritative FM9 FW 13.00 hardware catalog**:

1. **2023 Blocks Guide ("Send has no parameters") vs. FM9 FW 13.00 Catalog (`2` parameters):** The June 2023 Fractal Audio Blocks Guide (and older Axe-Fx III wiki summaries) states that the Send block *"behaves exactly like a Shunt. It does not process audio and cannot be bypassed. It has no parameters."* While the binary-mined **FM9 FW 13.00** catalog confirms that `FBSEND` still has **no bypass parameter** (cannot be bypassed), it exposes **two active continuous controls**: `FDBKSEND_SENDLEVEL` (`"Sendlevel"`, `0..100 %`) and `FDBKSEND_OUTLEVEL` (`"Outlevel"`, `-80..20 dB`).
2. **`Outlevel` Units (`dB` in FW 13.00 vs. `%` in Axe-Fx II / Forum Guides):** Older Axe-Fx II documentation and many forum walkthroughs describe Send's Output Level as a percentage (`0..100 %`, instructing users to turn `Output Level = 0 %` to eliminate rightward pass-through bleed). In FM9 FW 13.00, `FDBKSEND_OUTLEVEL` is calibrated in **decibels (`-80 .. 20 dB`)**, where **`0.0 dB`** is unity pass-through and **`-80.0 dB`** is effective silence (and leaving the right output of `Send` physically unconnected guarantees absolute zero bleed).
3. **Display Label Formatting:** The binary-mined FM9 FW 13.00 catalog labels the two controls **`"Sendlevel"`** (`FDBKSEND_SENDLEVEL`, pid=0) and **`"Outlevel"`** (`FDBKSEND_OUTLEVEL`, pid=1), whereas manuals and forum posts commonly space them as *"Send Level"* and *"Output Level"*.
4. **Instance Count & Grid Dimensions:** FM9 FW 13.00 provides **`2` instances** (`Send 1`, `Send 2`; effect IDs `182, 183`) across its **14×6 grid** (matching Axe-Fx III's `Send 1/2` pair count, vs. Axe-Fx II's single `Feedback Send` instance).
5. **Internal Virtual Loops vs. Physical Hardware Loops:** Forum posts sometimes casually refer to physical `Out 3` / `In 3` pedal loops as "Send and Return blocks." In FM9 terminology, `Send` (`FBSEND`) and `Return` (`FBRETURN`) are exclusively **internal digital grid routing blocks**; physical rear-panel loops are handled by `Out 2`/`Out 3` and `In 2`/`In 3`.

---

## 7. Sources

- **Tier 1 — Fractal Audio Blocks Guide (Official Manual — Send & Return Blocks Chapter):** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Authoritative paired `Send 1/2 ↔ Return 1/2` architecture, serial chain extension, internal feedback loop topology, non-bypassable Send behavior, and mandatory runaway-oscillation safety warnings.
- **Tier 1 — Fractal Audio FM9 Owner's Manual (Official Manual — The Grid, Routing & Internal Loops):** [https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — FM9 14×6 stereo grid architecture, left-to-right flow rules, CPU budgeting, and distinction between internal `Send`/`Return` blocks and physical `Out 2/3` / `In 2/3` hardware loops.
- **Tier 1 — Fractal Audio Wiki (Send and Return Blocks & Grid Routing Reference):** [https://wiki.fractalaudio.com/wiki/index.php?title=Send_and_Return_blocks](https://wiki.fractalaudio.com/wiki/index.php?title=Send_and_Return_blocks) and [https://wiki.fractalaudio.com/wiki/index.php?title=Fractal_Audio_wiki_home](https://wiki.fractalaudio.com/wiki/index.php?title=Fractal_Audio_wiki_home) — Community-maintained Yek/Fractal documentation covering chain wrapping, creative delay/pitch feedback loops, Send Level / Output Level behavior, and 1-buffer backward routing latency.
- **Tier 1 — Fractal Audio Wiki (FM9 Firmware Release Notes):** [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9) — FM9 firmware history and block capability updates through FW 13.00.
- **Tier 2 — Fractal Audio Forum (Expert Routing & Feedback Loop Threads — Cliff Chase, Yek, Leon Todd, Bakerman, Cooper Carter):** [https://forum.fractalaudio.com/](https://forum.fractalaudio.com/) — Deep technical analyses of 1-buffer DSP backward-hop latency (~32/64 samples at 48 kHz), comb filtering from accidental parallel dry bleed, 28–42 block serial wrapping best practices, and Expression Pedal modulation of feedback loops.
