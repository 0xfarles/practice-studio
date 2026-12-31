# Research Dossier: NamPlayer (NAMPLAYER) — Fractal Audio FM9 (Firmware 13.00)

## 1. Overview

The **NamPlayer** (`NAMPLAYER`; grid label `NAM`, effect IDs `206`–`207`, up to **2 simultaneous instances** `NAM 1` and `NAM 2`, 4 channels A–D per instance) is a brand-new block introduced in **Fractal Audio FM9 Firmware 13.00** (extending the Neural Amp Modeler architecture launched in Axe-Fx III Firmware 33). It natively executes open-source **Neural Amp Modeler (NAM) A2** neural network captures directly on the FM9 grid—letting guitarists load snapshots of real-world tube amplifiers, full mic'd amp-plus-cabinet rigs, or boutique overdrive/fuzz/boost pedals and weave them seamlessly into Fractal's Cygnus X-4 amp models, Dyna-Cab speaker simulations, and studio-grade effects routing.

**Capture workflows — three core roles on the FM9 grid:**
1. **DI / Amp-Only Capture + Cab Block:** Load an amp-only (DI/load-box) NAM A2 capture into `NAM 1` and feed its output into a standard FM9 `Cab` block (Dyna-Cab or legacy User/Factory IR). This pairs neural amp capture feel with full Fractal microphone positioning, room/preamp modeling, and instant cabinet swapping.
2. **Full-Rig (Amp + Cab) Capture (No Cab Block):** Load a complete mic'd amp-plus-speaker capture (typically tagged `CAB` in capture libraries such as Amalgam Audio or TONE3000) and **bypass or omit the downstream `Cab` block** to avoid muddy, dark double speaker filtering.
3. **Pedal / Preamp Capture in Front of a Fractal Amp Block:** Load an overdrive, distortion, fuzz, or solid-state/tube preamp capture into `NAM 1` (or `NAM 2`) and place it upstream in series ahead of a Cygnus X-4 `Amp` block (remembering FM9 core pairing below) or a second `NAM` block—capturing rare analog stompboxes with authentic nonlinear interaction into Fractal's real-time tube modeling.

**FM9 FW 13.00 DSP Core Allocation, CPU Footprint & Hardware Variants:**
- **Dedicated Amp-Core Architecture:** On the FM9, **`NAM 1` shares the dedicated DSP core with `Amp 1`**, and **`NAM 2` shares the dedicated DSP core with `Amp 2`**. Consequently, a single preset can run up to two amp-class engines in any combination across those two cores: two `Amp` blocks, two `NAM` blocks, **`Amp 1` + `NAM 2`**, or **`NAM 1` + `Amp 2`**. (Do not plan a single preset expecting `Amp 1` + `Amp 2` + `NAM 1` simultaneously on the FM9—pair `NAM 1` with `Amp 2` or `Amp 1` with `NAM 2` when building hybrid rigs.)
- **CPU Budget:** Each `NamPlayer` instance carries a modest grid CPU load of roughly **`~14%`** on the FM9 (leaving ample DSP on the main effects cores for Dyna-Cabs, Pitch, MultiTap/Plex Delay, and Reverb, though dense ambient presets still warrant watching total CPU headroom).
- **FM9 Turbo vs. Standard (Non-Turbo):** NAM A2 capture files bundle dual-tier neural architectures. **FM9 Turbo** executes both `NAM 1` and `NAM 2` at full **NAM A2-Full** precision; **FM9 Non-Turbo** executes both instances using the lower-CPU **NAM A2-Lite** model tier to maintain glitch-free real-time headroom. Legacy NAM A1 files are not natively supported—captures are browsed, auditioned, converted from `.nam` JSON into hardware binary, and stored directly via **FM9-Edit (v1.04+)** with integrated **TONE3000** cloud search and a dedicated temporary audition (`TEMP`/scratchpad) slot alongside **50 onboard user capture slots**.

**Mono Core & Internal Signal Path Architecture:**
Like the `Amp` block, the `NamPlayer` inference engine is strictly **mono** internally, converting the stereo grid bus at entry and panning its mono output back onto the stereo grid. Unlike bare-bones neural players that restrict you to a static snapshot plus generic post-EQ, Fractal wraps the neural core in authentic circuit-modeled amp tone-shaping tools:

```
Stereo Grid Bus
  │
  ▼
[1. Input Select]           (NAMPLAYER_INPUTSELECT: LEFT / RIGHT / SUM L+R)
  │
  ▼
[2. Input Gain + Bright]    (NAMPLAYER_INGAIN: -20..+20 dB atop A2 dBu calibration;
  │                          NAMPLAYER_BRIGHT: -10..+10; NAMPLAYER_BRIGHTCAP: 10..10000 pF)
  ▼
[3. Tone Stack — if PRE]    (NAMPLAYER_TONELOC = PRE; 12 circuit models via TONETYPE;
  │                          BASS / MID / TREBLE 0..10, normalized flat at 5.0/5.0/5.0)
  ▼
[4. NAM A2 Neural Core]     (NAMPLAYER_TYPE: 50 user slots + 1 empty/TEMP slot)
  │
  ▼
[5. Tone Stack — if POST]   (NAMPLAYER_TONELOC = POST; bypassed cleanly if OFF)
  │
  ▼
[6. Post Graphic EQ]        (NAMPLAYER_EQTYPE: 8 Band [63..8k Hz] or 5 Band [Mark 80..6.6k Hz];
  │                          NAMPLAYER_EQ1..8: -12..+12 dB)
  ▼
[7. Polarity / Level / Pan] (NAMPLAYER_POLARITY: NORMAL/INVERT; NAMPLAYER_LEVEL: -80..+20 dB;
  │                          NAMPLAYER_PAN: -100..+100; NAMPLAYER_BYPASSMODE: THRU/MUTE)
  ▼
Stereo Grid Output
```

---

## 2. Sub-types & Internal Topologies

Unlike the `Amp` block (which ships with 336 hard-coded component models), `NamPlayer` has no static factory algorithm subtypes—its sound engine is dynamically populated by the **50 user-loadable NAM A2 capture slots** (plus 1 empty/TEMP audition slot = 51 total options in `NAMPLAYER_TYPE`). Instead, four internal topology selectors define how the block shapes and routes any loaded capture:

1. **Capture Bank (`NAMPLAYER_TYPE` — 51 slots):**
   - Ordinals `0`–`49` address the FM9's **50 onboard user NAM capture slots** (pre-loaded on starter/bundled setups with curated Amalgam Audio DI and Full-Rig captures—e.g., `Archean LD Gain BAL2`, `Bad Kitty ER30 Edge BAL`, `Brit JM45-DR I Beano Crunch BAL`, `Class-A 30W TB Crunch BAL`, `Deluxe Verb Clean BAL2`, `Dizzy V4 III Gain FAT`, `Euro Uber II Gain BAL`, `SLDN SL100 NR Drive WRM5 CAB`, `MRSH JT100 I Crunch BAL3 CAB2`, `VX TB30 BR Edge0 BAL2 CAB FREE`—plus `<EMPTY>` slots ready for TONE3000 or local `.nam` imports).
   - Ordinal `50` (`""`) represents the unassigned/blank trailing slot (paired with FM9-Edit's TEMP/scratchpad workflow for auditioning captures before committing them to one of the 50 persistent slots).
2. **Modeled Analog Tone Stack Topologies (`NAMPLAYER_TONETYPE` — 12 circuits) & Placement (`NAMPLAYER_TONELOC` — 3 modes):**
   - One non-interactive **Active** 3-band EQ (`ACTIVE`) plus **11 authentic modeled passive tube-amplifier tone stacks** (`BROWNFACE`, `BLACKFACE`, `BASSGUY`, `TOP BOOST`, `PLEXI`, `USA MARK IV`, `USA PRE LD2`, `RECTO ORANGE`, `RECTO RED`, `SKYLINE`, `PVH 6160`), normalized so that noon (`5.0 / 5.0 / 5.0`) leaves the capture uncolored while turns away from noon impart real passive band interaction and authentic circuit frequency curves. Routable `PRE` (before neural clipping), `POST` (after neural capture), or `OFF` (bypassed).
3. **Post-Capture Graphic EQ Topologies (`NAMPLAYER_EQTYPE` — 2 layouts):**
   - **`8 Band`:** Full-spectrum 8-band octave graphic EQ (`63, 125, 250, 500, 1000, 2000, 4000, 8000 Hz`, activating `EQ Band 1..8`).
   - **`5 Band`:** Classic Mesa/Boogie Mark-series 5-band graphic EQ (`80, 240, 750, 2200, 6600 Hz`, activating `EQ Band 1..5` and disabling `EQ Band 6..8`).
4. **Phase & Routing Utilities (`NAMPLAYER_POLARITY`, `NAMPLAYER_INPUTSELECT`, `NAMPLAYER_BYPASSMODE`):**
   - Output phase inversion (`NORMAL`/`INVERT`) for multi-amp/parallel coherence, mono input selection (`LEFT`/`RIGHT`/`SUM L+R`), and serial vs. parallel bypass isolation (`THRU`/`MUTE`).

---

## 3. Parameters (Authoritative FW 13.00 — 23 Controls)

All **23** controllable FW 13.00 parameters from §8 are documented below using exact `SYMBOL` identifiers, hardware-mined ranges, units, and complete enum option breakdowns.

---

### Capture Selection & Input Gain Calibration (`NAMPLAYER_TYPE`, `NAMPLAYER_INGAIN`, `NAMPLAYER_BRIGHT`, `NAMPLAYER_BRIGHTCAP`)

#### `NAMPLAYER_TYPE` (Label: "Type", pid=10)
- **TECHNICAL:** 51-entry enum (ordinals `0`–`50`, parameter-level documentation) selecting which onboard **NAM A2** neural capture slot runs inside this `NamPlayer` instance's active Channel (A–D). Ordinals `0`–`49` map to the FM9's **50 persistent user capture slots** (populated via FM9-Edit's TONE3000 browser or local `.nam` A2 import, with unused slots displaying `<EMPTY>`), and ordinal `50` (`""`) represents the trailing blank/unassigned entry (used alongside FM9-Edit's temporary audition workflow). On FM9 Turbo each capture executes in NAM A2-Full precision; on FM9 Non-Turbo it executes in NAM A2-Lite precision.
- **FUNCTIONAL:** Think of `Type` as your capture library selector—analogous to choosing an amp model in the `Amp` block or an IR slot in the `Cab` block, except each slot holds a complete black-box neural snapshot of a specific physical device at one fixed gain/knob setting (for example, Amalgam Audio DI captures like `Deluxe Verb Clean BAL2`, `Brit JM45-RS I Crunch BAL2`, `Euro Uber II Gain BAL`, or full-rig amp+cab captures tagged `CAB` such as `MRSH JT100 I Crunch BAL3 CAB2` and `SLDN SL100 NR Drive WRM5 CAB`). Because each `NamPlayer` block supports 4 Channels (`A`–`D`), you can load four distinct captures—such as Clean, Edge-of-Breakup, Rhythm Crunch, and Boosted Lead captures of the same amp—into Channels A–D of a single `NAM` block for seamless Scene switching. Always note whether the chosen capture is **DI (amp-only)**, **Full-Rig (`CAB` embedded)**, or a **Pedal capture**, as that dictates whether a downstream `Cab` or `Amp` block should be engaged.
- **INTERDEPENDENCIES:** Directly governs the downstream grid topology: pair DI/amp-only captures with an active `Cab` block (Dyna-Cab or IR), bypass/remove the `Cab` block for Full-Rig (`CAB`) captures to prevent double cab filtering, and place Pedal/Drive captures upstream of an `Amp` block (on the opposite DSP core: `NAM 1` + `Amp 2`, or `Amp 1` + `NAM 2`). Captures carrying NAM A2 `input_level_dbu` calibration metadata automatically align their nominal unity gain to the FM9's analog instrument input; uncalibrated captures or extreme pickup swaps may require compensating at `NAMPLAYER_INGAIN` and re-leveling output volume at `NAMPLAYER_LEVEL` (as capture output volumes vary widely across capture makers).

#### `NAMPLAYER_INGAIN` (Label: "Input Gain", pid=11)
- **TECHNICAL:** Linear-tapered pre-capture digital input gain trim spanning `-20` to `+20 dB` (`0.1 dB` step, default `0.0 dB`). Positioned immediately before the neural capture engine (and pre-capture bright/tone processing), scaling the input voltage fed into the trained NAM A2 network relative to the capture's nominal calibration reference (`input_level_dbu`, automatically reconciled against the FM9's fixed analog Hi-Z Instrument input headroom when calibration metadata is embedded in the `.nam` file).
- **FUNCTIONAL:** **Crucial distinction from Fractal's `Amp` block:** unlike a component-modeled amp's `Input Drive` knob (which changes an internal gain potentiometer taper and circuit loading inside the amp schematic), `NAMPLAYER_INGAIN` purely scales input amplitude hitting the front jack of the frozen neural model—behaving physically like rolling your guitar volume knob down, swapping between vintage low-output single-coils and hot active humbuckers, or placing a transparent flat clean boost pedal ahead of the captured amp/pedal.
  - At **`0.0 dB`**: runs the capture at its exact calibrated unity gain (true to the original hardware capture when `input_level_dbu` metadata is present).
  - **Negative values (`-3.0` to `-10.0 dB`):** tames hot active pickups or uncalibrated captures that feel overly compressed/saturated, cleans up edge-of-breakup captures into glassy cleans, and restores pick headroom. Down to `-20.0 dB`, heavily saturated rigs drop toward clean or quiet whisper levels.
  - **Positive values (`+2.0` to `+8.0 dB`):** wakes up vintage single-coils into crunchy humbucker feel, pushes clean/edge captures into rich overdrive, or drives crunchy amp captures into singing lead sustain. Extreme values (`+12.0` to `+20.0 dB`) slam the neural model well past its training envelope—useful for thick boost/fuzz saturation on forgiving captures, though pushing far beyond the original capture's training ceiling can occasionally produce uncharacteristic digital/neural artifacts on some third-party models.
- **INTERDEPENDENCIES:** Strongly coupled with **`NAMPLAYER_BRIGHT` / `NAMPLAYER_BRIGHTCAP`** (boosting input gain increases saturation while bright emphasis shapes *which* frequencies clip first) and **`NAMPLAYER_TONELOC = PRE`** (pre-capture Bass/Mid/Treble boosts stack in level with `Input Gain` to drive the neural model harder). Because neural distortion compresses output peaks asymmetrically while clean captures scale linearly, changing `Input Gain` alters overall block loudness—always re-trim unity output volume at **`NAMPLAYER_LEVEL`** afterward. Also interacts with global FM9 Instrument Input Pad/Sensitivity (set Input 1 Pad cleanly so your hardest picking never clips the A/D converter before reaching `NAMPLAYER_INGAIN`).

#### `NAMPLAYER_BRIGHT` (Label: "Bright", pid=19)
- **TECHNICAL:** Bipolar linear-tapered input high-frequency emphasis/de-emphasis control spanning `-10` to `+10` (`0.02` step, neutral = `0.00`). Operates on the **input frequency spectrum** entering the neural capture, modeling the high-frequency shelf/bypass behavior of an amplifier input bright capacitor network whose corner frequency is defined by `NAMPLAYER_BRIGHTCAP` (`10` to `10000 pF`). Positive values (`> 0`) inject progressive high-frequency boost around the capacitor breakpoint; `0.00` is completely flat/neutral; negative values (`< 0`) apply complementary high-frequency roll-off/darkening.
- **FUNCTIONAL:** One of the most powerful "feel" controls in the `NamPlayer` block because it reshapes treble and upper-midrange content **before** nonlinear neural saturation—changing pick attack, string snap, and upper-harmonic grind rather than merely applying sterile post-EQ brightness.
  - **`0.00` (neutral):** pure unaltered input spectrum matching the original capture.
  - **Positive values (`+1.5` to `+5.0`):** restores sparkling Fender glassiness, Vox chime, or classic Marshall bright-cap bite when backing off `Input Gain` or using dark neck humbuckers; pushing `+6.0` to `+10.0` produces aggressive, razor-sharp treble-booster attack and pronounced upper-mid crunch.
  - **Negative values (`-1.5` to `-5.0`):** instantly tames ice-pick Telecaster/Strat bridge pickups or brittle, overly bright amp captures before high frequencies turn into harsh preamp fizz; extreme cuts (`-6.0` to `-10.0`) yield dark, velvety jazz or "woman tone" rolled-off guitar-tone-knob warmth.
- **INTERDEPENDENCIES:** Directly paired with **`NAMPLAYER_BRIGHTCAP`**—when `Bright = 0.00`, `Bright Cap` has zero audible effect; as `Bright` moves away from `0`, `Bright Cap` determines whether that boost/cut targets shimmering high air (`10–150 pF`), snappy treble presence (`250–1000 pF`), or aggressive upper-midrange bark (`2000–10000 pF`). Works independently of `NAMPLAYER_TONELOC` (so you can use `Bright` + `Bright Cap` pre-capture even when the Tone Stack is placed `POST` or turned `OFF`!). Pushing positive `Bright` alongside positive `NAMPLAYER_INGAIN` intensifies upper-harmonic clipping and pick grit.

#### `NAMPLAYER_BRIGHTCAP` (Label: "Bright Cap", pid=20)
- **TECHNICAL:** Log-tapered virtual capacitor value spanning `10` to `10000 pF` (picofarads), setting the exact corner/breakpoint frequency of the input high-frequency emphasis/de-emphasis circuit controlled by `NAMPLAYER_BRIGHT`. Following analog RC high-pass physics (`f_c = 1 / (2πRC)`), **smaller capacitance values yield higher corner frequencies** (affecting only extreme top-end sparkle/air), while **larger capacitance values shift the corner frequency progressively lower** down into the presence and upper-midrange bands.
- **FUNCTIONAL:** Lets you voice the `Bright` knob after iconic real-world amplifier circuits:
  - **`10–120 pF` (Fender Blackface / Deluxe / Twin range, classic `47–120 pF`):** Affects only crystalline upper treble and string sheen—ideal for adding airy chime to clean captures or gently rolling off brittle top-end fizz with negative `Bright`.
  - **`250–1000 pF` (Classic Marshall JCM800 / Plexi `500–1000 pF` range):** Extends into the upper-midrange presence zone, delivering tight pick snap, classic British bark, and enhanced perceived gain without sounding thin.
  - **`2000–5000 pF` (Super Lead / 1959 Plexi `4700–5000 pF` "giant bright cap" range):** Reaches deep into the upper-mids and midrange—with positive `Bright`, injects huge rock aggression, crunch bite, and forward punch; with negative `Bright`, thickens and darkens the whole upper-mid voice dramatically.
  - **`5000–10000 pF`:** Broad upper-midrange and treble tilt extending across most of the guitar's vocal presence register.
- **INTERDEPENDENCIES:** Strictly gated by **`NAMPLAYER_BRIGHT`**—completely inaudible when `Bright = 0.00`. Sweeping `Bright Cap` upward while `Bright` is positive increases total midrange energy hitting the neural capture, which audibly increases perceived drive/compression (similar to pushing `NAMPLAYER_INGAIN` selectively in the upper mids).

---

### Modeled Analog Tone Stack (`NAMPLAYER_TONELOC`, `NAMPLAYER_TONETYPE`, `NAMPLAYER_BASS`, `NAMPLAYER_MID`, `NAMPLAYER_TREBLE`)

Shared tone-stack architecture: Rather than forcing users to tweak a static neural snapshot with generic clinical EQs, Fractal embeds a curated library of **12 circuit-modeled tone stacks** (`ACTIVE` plus 11 iconic passive tube-amp tone circuits) directly inside `NamPlayer`. Crucially, Fractal's NAM Player implementation **normalizes the passive tone stacks so they start flat at noon (`Bass = 5.0`, `Mid = 5.0`, `Treble = 5.0`)**—preventing the tone stack from double-applying the baked-in midrange scoop already present in the captured amplifier—while faithfully reproducing each real circuit's band interaction, notch frequency, and nonlinear passive taper as you turn `Bass`, `Mid`, or `Treble` away from noon.

#### `NAMPLAYER_TONELOC` (Label: "Toneloc", pid=13)
- **TECHNICAL:** Three-state enum (`PRE`, `POST`, `OFF`) determining whether the modeled 3-band tone stack (`Tonetype`, `Bass`, `Mid`, `Treble`) is inserted **before** the neural capture network (`PRE`), **after** the neural capture network (`POST`), or cleanly **bypassed** (`OFF`).
- **FUNCTIONAL:** Gives you total architectural control over *how* the tone stack alters the capture:
  - Choose **`PRE`** when you want to change the **feel, tightness, and distortion structure** of the capture—just like Fender Blackface, Mesa Mark IV, or Dumble amps whose tone stacks sit early before heavy clipping! Cutting `Bass` pre-capture tightens flubby low-end chugs without thinning the final speaker weight; boosting `Mid` pre-capture creates vocal, singing lead saturation.
  - Choose **`POST`** when you love the capture's exact gain feel and dynamic response and simply want authentic amp-like tonal sculpting at the output (like Marshall Plexi, Vox Top Boost, Soldano, or Rectifier tone stacks that sit post-preamp clipping).
  - Choose **`OFF`** for pure, uncolored capture playback (or to A/B compare your tone-stack moves against the raw NAM capture).
- **INTERDEPENDENCIES:** Master gate and routing switch for **`NAMPLAYER_TONETYPE`**, **`NAMPLAYER_BASS`**, **`NAMPLAYER_MID`**, and **`NAMPLAYER_TREBLE`** (all four are bypassed when `Toneloc = OFF`). In `PRE` mode, boosting Bass/Mid/Treble pushes hotter signal into the neural capture (interacting directly with `NAMPLAYER_INGAIN` and `NAMPLAYER_BRIGHT`); in `POST` mode, tone-stack moves operate linearly after distortion and stack cleanly ahead of the post-capture Graphic EQ (`NAMPLAYER_EQ1..8`) and `NAMPLAYER_LEVEL`.
- **ENUM VALUES:**
  - **`PRE` (ordinal 0):**
    - *TECHNICAL:* Inserts the selected `Tonetype` 3-band circuit directly upstream of the NAM A2 neural capture engine.
    - *FUNCTIONAL:* Reshapes distortion texture, string tightness, and harmonic breakup—ideal for cutting flubby bass on high-gain captures (`Bass = 2.0–4.0`), boosting vocal mids into lead sustain (`Mid = 6.5–8.0`), or emulating pre-distortion Fender/Mesa Mark/Dumble front-end feel.
  - **`POST` (ordinal 1):**
    - *TECHNICAL:* Inserts the selected `Tonetype` 3-band circuit directly downstream of the NAM A2 neural capture engine (ahead of the post-capture Graphic EQ and output stage).
    - *FUNCTIONAL:* Sculpts overall frequency balance with authentic passive-amp curves without altering how hard or loosely the capture distorts—ideal for live room adjustments, bright/dark rig balancing, and post-gain Marshall/Vox/Recto tone shaping.
  - **`OFF` (ordinal 2):**
    - *TECHNICAL:* Cleanly bypasses the 3-band tone stack circuit completely while preserving stored `Tonetype`, `Bass`, `Mid`, and `Treble` settings.
    - *FUNCTIONAL:* Choose for 100% unaltered raw NAM capture playback (especially when using Pedal captures or already-perfected studio rigs) or to A/B check whether your tone-stack tweaks actually improve the capture.

#### `NAMPLAYER_TONETYPE` (Label: "Tonetype", pid=14)
- **TECHNICAL:** Twelve-state enum selecting the exact circuit model for `Bass`, `Mid`, and `Treble`: one transparent non-interactive 3-band active equalizer (`ACTIVE`) and 11 authentic Fractal-modeled passive tube-amp tone stacks (`BROWNFACE`, `BLACKFACE`, `BASSGUY`, `TOP BOOST`, `PLEXI`, `USA MARK IV`, `USA PRE LD2`, `RECTO ORANGE`, `RECTO RED`, `SKYLINE`, `PVH 6160`). Normalized around noon (`5.0 / 5.0 / 5.0`) so engaging a stack does not duplicate a capture's inherent mid-scoop, while delivering true circuit-authentic knob interactivity and filter curves away from noon.
- **FUNCTIONAL:** Lets you either match the captured amp's own native hardware lineage (e.g., `PLEXI` on a Marshall capture, `BLACKFACE` on a Fender capture, `TOP BOOST` on an AC30 capture, `PVH 6160` on a 5150 capture) so the `Bass`/`Mid`/`Treble` knobs react like the real front panel—or creatively "mod" a capture by grafting another amp's tone stack onto it (e.g., dropping `SKYLINE` onto a clean Fender capture for Dumble richness, or `ACTIVE` for clinical, independent 3-band EQ moves).
- **INTERDEPENDENCIES:** Directly gated by **`NAMPLAYER_TONELOC != OFF`**. Governs the exact frequency centers, notch depth, and knob-to-knob interaction of **`NAMPLAYER_BASS`**, **`NAMPLAYER_MID`**, and **`NAMPLAYER_TREBLE`**. Notice that in passive stacks like `TOP BOOST`, `BLACKFACE`, and `RECTO`, turning `Treble` high reduces the apparent range of `Bass` and `Mid`, whereas `ACTIVE` keeps all three bands strictly independent.
- **ENUM VALUES:**
  - **`ACTIVE` (ordinal 0):**
    - *TECHNICAL:* Non-interactive 3-band active equalizer (flat at `5.0 / 5.0 / 5.0`) providing independent Bass, Mid, and Treble cut/boost without passive impedance loading or cross-band notch shifting.
    - *FUNCTIONAL:* Best choice when you want predictable, surgical, studio-console-style 3-band adjustments—especially effective at `Toneloc = PRE` for cleanly cutting flub or boosting mids without unpredictable passive Treble-to-Mid crosstalk.
  - **`BROWNFACE` (ordinal 1):**
    - *TECHNICAL:* Models the vintage early-1960s Fender Brownface (e.g., 6G3/6G6 era) passive tone stack featuring a warmer, thicker midrange contour and higher bass-to-mid transition than later Blackface circuits.
    - *FUNCTIONAL:* Ideal for warm vintage American crunch, Tweed/Brownface Deluxe captures, and roots/blues rigs needing chewy lower-mid weight and smooth, rounded highs rather than glassy Blackface scoop.
  - **`BLACKFACE` (ordinal 2):**
    - *TECHNICAL:* Models the iconic Fender AB763 Blackface (Twin/Deluxe/Super Reverb) passive tone stack with its classic ~`400–500 Hz` midrange dip signature and sparkling high-frequency treble shelf.
    - *FUNCTIONAL:* The gold standard for American clean and edge-of-breakup captures—delivering bell-like chime, sculpted vocal low-mids, and crisp funk/country/blues clarity (and authentic pre-gain feel when placed at `Toneloc = PRE`).
  - **`BASSGUY` (ordinal 3):**
    - *TECHNICAL:* Models the legendary Fender 5F6-A Tweed Bassman (cathode-follower-driven) passive tone stack—the historical direct ancestor of early Marshall JTM45 circuits, with thicker upper-bass and punchier midrange than Blackface.
    - *FUNCTIONAL:* Perfect companion for Tweed, JTM45, and vintage British-American crossover captures—adding woody, authoritative midrange bark and muscular blues-rock punch.
  - **`TOP BOOST` (ordinal 4):**
    - *TECHNICAL:* Models the highly interactive Vox AC30 Top Boost passive Treble/Bass network (with Fractal's `Mid` control acting as an added midrange adjustment alongside the classic Top Boost Treble/Bass push-pull contour).
    - *FUNCTIONAL:* Indispensable for Vox/Matchless/Bad Cat chime captures—turning Treble up simultaneously trims lows for jangly cut, while backing Treble down and pushing Bass thickens the voice into rich British indie/rock crunch.
  - **`PLEXI` (ordinal 5):**
    - *TECHNICAL:* Models the classic Marshall 1959/1987 Plexi / JCM800 cathode-follower-driven passive tone stack with its signature forward upper-midrange roar (`~500–800 Hz` focus) and tight low-end taper.
    - *FUNCTIONAL:* The go-to stack for Marshall, Friedman, Soldano-adjacent, and British rock/hard-rock captures—delivering unmistakable arena-rock midrange crunch, cutting chord definition, and lively `Post` tone shaping.
  - **`USA MARK IV` (ordinal 6):**
    - *TECHNICAL:* Models the Mesa/Boogie Mark IV pre-distortion Fender-derived passive tone stack, voiced to work ahead of heavy cascaded lead gain with tight bass control and prominent treble-led gain emphasis.
    - *FUNCTIONAL:* Outstanding at **`Toneloc = PRE`** on high-gain captures—running `Bass` low (`1.5–3.5`) and `Treble` high (`6.5–8.0`) recreates the famous Mark-series tight, liquid, singing lead articulation before you add post-capture `5 Band` V-curve EQ!
  - **`USA PRE LD2` (ordinal 7):**
    - *TECHNICAL:* Models the Mesa/Boogie Triaxis Lead 2 preamp tone-stack voicing (derived from the classic Mark IIC+/Mark IV lead architecture tuned for focused rack-preamp midrange projection).
    - *FUNCTIONAL:* Ideal for tight 90s progressive metal and fluid Petrucci-style lead captures—especially effective `PRE` to focus upper-mid harmonic singing sustain while keeping fast picking articulate.
  - **`RECTO ORANGE` (ordinal 8):**
    - *TECHNICAL:* Models the Mesa/Boogie Dual Rectifier Channel 2 "Orange" (Vintage/Raw) passive tone stack, featuring warmer midrange authority, smoother upper-treble roll-off, and looser vintage-rock low-end bloom than Red mode.
    - *FUNCTIONAL:* Great for thick alternative rock, modern grunge, and singing Rectifier/high-gain lead captures when you want muscular low-mids and warm top-end bite without aggressive scooped sizzle.
  - **`RECTO RED` (ordinal 9):**
    - *TECHNICAL:* Models the Mesa/Boogie Dual Rectifier Channel 3 "Red" (Modern) passive tone stack, characterized by deep midrange scooping capability, massive sub-low shelf weight, and biting upper-treble presence.
    - *FUNCTIONAL:* Built for aggressive modern metal rhythm walls and heavy drop-tuned captures—carves instant modern-metal aggression at `Toneloc = POST` with minimal knob movement.
  - **`SKYLINE` (ordinal 10):**
    - *TECHNICAL:* Models the celebrated Dumble Overdrive Special "Skyline" passive tone stack (later-era ODS EQ featuring lower-mid richness, vocal upper-mid push, and smooth, refined treble response).
    - *FUNCTIONAL:* Transforms clean, edge-of-breakup, and fusion/blues overdrive captures into lush, three-dimensional Robben Ford / Larry Carlton boutique tones with effortless vocal midrange bloom.
  - **`PVH 6160` (ordinal 11):**
    - *TECHNICAL:* Models the Peavey 5150 / 6505 post-preamp passive tone stack tuned for ferocious high-gain grind, cutting upper-midrange snarl, and tight, aggressive low-end punch.
    - *FUNCTIONAL:* Natural match for 5150/6505/EVH and modern high-gain metal captures—adding authoritative low-end chug and snarling rock/metal midrange presence at `Toneloc = POST` (or tightening front-end grind at `PRE`).

#### `NAMPLAYER_BASS` (Label: "Bass", pid=15)
- **TECHNICAL:** Linear-tapered low-frequency tone-stack control spanning `0.00` to `10.00` (`0.01` step, normalized flat at `5.00`). Drives the low-frequency potentiometer of the active `NAMPLAYER_TONETYPE` circuit placed at `NAMPLAYER_TONELOC`.
- **FUNCTIONAL:** At **`5.00`**, leaves the capture's original low-end response unaltered.
  - In **`PRE`** mode: turning `Bass` **down (`1.5–4.0`)** is the single best cure for loose, flubby low-E/B/F# palm-mutes on vintage Plexi, Recto, or dark high-gain captures—cleaning up bass mud *before* neural clipping so notes stay razor-tight without killing speaker punch! Turning `Bass` **up (`6.0–8.0`)** thickens thin single-coil pickups into spongy, fat vintage fuzz/blues sustain.
  - In **`POST`** mode: cleanly adds chest-thump warmth (`5.5–7.5`) or trims cabinet boom (`2.5–4.5`) without changing the capture's clipping feel.
- **INTERDEPENDENCIES:** Strictly gated by `NAMPLAYER_TONELOC != OFF`; frequency center and interaction with `Mid`/`Treble` depend on `NAMPLAYER_TONETYPE` (on passive stacks like `BLACKFACE`, `TOP BOOST`, and `USA MARK IV`, high `Treble` settings reduce the effective swing of `Bass`). Complements `NAMPLAYER_EQ1`/`EQ2` (`63/125 Hz` or `80/240 Hz`) for fine low-end cleanup.

#### `NAMPLAYER_MID` (Label: "Mid", pid=16)
- **TECHNICAL:** Linear-tapered midrange tone-stack control spanning `0.00` to `10.00` (`0.01` step, normalized flat at `5.00`). Drives the midrange potentiometer (typically controlling the mid-notch depth and ground-reference resistance in passive FMV/Fender/Marshall/Mesa circuits, or independent mid-band gain in `ACTIVE` mode) of the chosen `NAMPLAYER_TONETYPE`.
- **FUNCTIONAL:** Primary control for band-mix projection, vocal warmth, and modern scoop vs. classic rock bark. At **`5.00`**, leaves the capture's stock midrange intact.
  - Pushing **`6.0–8.0`** at `PRE` focuses pick attack and harmonic sustain like a subtle Tube Screamer mid-hump; pushing **`6.0–7.5`** at `POST` helps solo captures leap effortlessly above drums and cymbals live.
  - Pulling **`2.0–4.0`** at `POST` scoops boxy lower-mids for glassy Fender cleans (`BLACKFACE`) or fierce thrash/modern-metal rhythms (`RECTO RED`, `PVH 6160`).
- **INTERDEPENDENCIES:** Strictly gated by `NAMPLAYER_TONELOC != OFF`; notch center and passive interactivity depend heavily on `NAMPLAYER_TONETYPE` (notably `PLEXI`, `SKYLINE`, and `BASSGUY` deliver broad vocal mid-push, while `BLACKFACE` and `RECTO RED` sculpt a deeper mid scoop). Pairs seamlessly with post-capture Graphic EQ `EQ Band 3`/`4`/`5` (especially `750 Hz` in `5 Band` mode).

#### `NAMPLAYER_TREBLE` (Label: "Treble", pid=17)
- **TECHNICAL:** Linear-tapered high-frequency tone-stack control spanning `0.00` to `10.00` (`0.01` step, normalized flat at `5.00`). Drives the treble potentiometer of the active `NAMPLAYER_TONETYPE` circuit placed at `NAMPLAYER_TONELOC`. In passive Fender/Marshall/Mesa/Vox tone stacks, `Treble` acts as the primary wiper dividing high-frequency content against the bass/mid branch—so extreme `Treble` moves also subtly shift perceived gain and midrange balance.
- **FUNCTIONAL:** At **`5.00`**, preserves the capture's exact top-end voicing.
  - Pushing **`6.0–8.0`** at `POST` adds glassy string snap, pick clarity, and cut through dense mixes (or wakes up dark ribbon-mic full-rig captures); pushing **`6.5–8.5`** at `PRE` (especially on `USA MARK IV` / `USA PRE LD2`) increases upper-harmonic grit, edge, and biting pick articulation before neural distortion.
  - Pulling **`2.5–4.5`** smoothly rounds harsh close-miked IR sizzle or tames bright single-coils into warm jazz/blues lead territory.
- **INTERDEPENDENCIES:** Strictly gated by `NAMPLAYER_TONELOC != OFF`; circuit behavior and cross-band weighting follow `NAMPLAYER_TONETYPE` (in `TOP BOOST`, `Treble` strongly interacts with `Bass`; in `USA MARK IV`, high `Treble` dominates the passive stack). Works alongside pre-capture **`NAMPLAYER_BRIGHT` / `NAMPLAYER_BRIGHTCAP`** (use `Bright` for pre-distortion high-frequency emphasis when `Toneloc = POST` or `OFF`) and post-capture Graphic EQ upper bands (`EQ Band 5..8`).

---

### Post-Capture Graphic Equalizer (`NAMPLAYER_EQTYPE`, `NAMPLAYER_EQ1` .. `NAMPLAYER_EQ8`)

Shared Graphic EQ architecture: Every `NamPlayer` instance embeds a dedicated **post-capture Graphic EQ** (positioned downstream of the NAM A2 neural core and `POST` tone stack, immediately ahead of `Polarity`/`Level`/`Pan`) so you can perform studio-grade FOH cleanup, Mesa Mark V-curve sculpting, or solo mid-lifts without spending a separate `GEQ` block on the grid. Unlike the `Amp` block's Output EQ, FW 13.00 `NamPlayer` has **no separate EQ On/Off switch or EQ Location switch**—the Graphic EQ is always post-capture and cleanly transparent whenever all active sliders sit at `0.00`. All eight sliders (`NAMPLAYER_EQ1..8`) span `-12` to `+12` (displayed in dB, `0.025` step, linear taper, default `0.00`) with **no automatic make-up gain**:

| `NAMPLAYER_EQTYPE` | Active Sliders | `EQ1` | `EQ2` | `EQ3` | `EQ4` | `EQ5` | `EQ6` | `EQ7` | `EQ8` |
|---|---|---|---|---|---|---|---|---|---|
| **`8 Band`** (ordinal 0) | `EQ1`–`EQ8` (all 8) | 63 Hz | 125 Hz | 250 Hz | 500 Hz | 1 kHz | 2 kHz | 4 kHz | 8 kHz |
| **`5 Band`** (ordinal 1) | `EQ1`–`EQ5` (5 active; `EQ6`–`EQ8` inactive) | 80 Hz | 240 Hz | 750 Hz | 2.2 kHz | 6.6 kHz | *(inactive)* | *(inactive)* | *(inactive)* |

#### `NAMPLAYER_EQTYPE` (Label: "EQ Type", pid=31)
- **TECHNICAL:** Two-state enum (`8 Band`, `5 Band`) selecting the filter-bank layout, fixed frequency centers, and active band count (`8` vs. `5` sliders) of the post-capture Graphic EQ.
- **FUNCTIONAL:** Choose **`8 Band`** for full-spectrum surgical studio/FOH tone shaping across standard octave centers (`63 Hz` sub-cut through `8 kHz` fizz/air trim)—ideal for polishing raw or full-rig (`CAB`) captures to sit cleanly in a live PA or recording mix. Choose **`5 Band`** for classic **Mesa/Boogie Mark-series** graphic EQ sculpting (`80 / 240 / 750 / 2200 / 6600 Hz`)—unbeatable for carving iconic thrash/prog-metal V-curves or pushing thick `750 Hz` lead mids on any neural amp capture.
- **INTERDEPENDENCIES:** Directly determines the center frequency of `NAMPLAYER_EQ1..5` and **gates `NAMPLAYER_EQ6`, `NAMPLAYER_EQ7`, and `NAMPLAYER_EQ8`** (all three are completely inactive in `5 Band` mode). Switching `EQ Type` reinterprets any existing non-zero slider offsets on the new frequency centers, so audit or zero sliders when changing layouts. Large net boosts require re-trimming unity loudness at **`NAMPLAYER_LEVEL`**.
- **ENUM VALUES:**
  - **`8 Band` (ordinal 0):**
    - *TECHNICAL:* Engages all 8 post-capture graphic EQ bands (`EQ Band 1..8`) spaced on standard octave centers: **63 Hz, 125 Hz, 250 Hz, 500 Hz, 1 kHz, 2 kHz, 4 kHz, and 8 kHz** (`±12 dB` each).
    - *FUNCTIONAL:* Best all-purpose post-capture problem solver—surgically trims `63 Hz` FOH sub-rumble, `250 Hz` cab boxiness, and `4k/8k Hz` close-mic harshness while lifting `1k–2k Hz` band cut without disturbing the capture's core feel.
  - **`5 Band` (ordinal 1):**
    - *TECHNICAL:* Engages a 5-band post-capture graphic EQ (`EQ Band 1..5`; `EQ Band 6..8` inactive) voiced to the iconic Mesa/Boogie Mark-series center frequencies: **80 Hz, 240 Hz, 750 Hz, 2200 Hz, and 6600 Hz** (`±12 dB` each).
    - *FUNCTIONAL:* Fastest musical amp-EQ shaper—drop `750 Hz` (`-5` to `-9`) while raising `80 Hz` (`+3` to `+5`) and `2.2k/6.6k Hz` (`+2` to `+4`) for thunderous scooped metal rhythm authority, or lift `750 Hz` (`+2` to `+3.5`) for singing fusion/prog lead projection.

#### `NAMPLAYER_EQ1` (Label: "EQ Band 1", pid=23)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 1**: fixed at **`63 Hz`** when `EQ Type = 8 Band` and **`80 Hz`** when `EQ Type = 5 Band`. Active in both `EQ Type` modes.
- **FUNCTIONAL:** Governs sub-bass rumble and chest-thumping cabinet weight. In `8 Band` mode, cutting `-3.0` to `-6.0` at `63 Hz` cleans up live FOH kick-drum clutter and booming full-rig (`CAB`) captures without thinning audible guitar bass; in `5 Band` mode, lifting `+2.5` to `+5.5` at `80 Hz` delivers tight, authoritative Mesa-style palm-mute punch.
- **INTERDEPENDENCIES:** Center frequency follows `NAMPLAYER_EQTYPE`. Operates strictly post-capture (never alters neural distortion tightness—use `Toneloc = PRE` + `Bass` for pre-distortion bass control). Applies no automatic make-up gain; re-balance overall loudness at `NAMPLAYER_LEVEL`.

#### `NAMPLAYER_EQ2` (Label: "EQ Band 2", pid=24)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 2**: fixed at **`125 Hz`** (`8 Band`) or **`240 Hz`** (`5 Band`). Active in both `EQ Type` modes.
- **FUNCTIONAL:** Controls lower-midrange fullness, closed-back cabinet resonance, and palm-mute body. In `8 Band` mode, gentle cuts (`-1.5` to `-3.5` at `125 Hz`) tame booming 4x12/room resonances on full-rig captures while `+1.5` to `+3.0` warms thin cleans; in `5 Band` mode, keep `240 Hz` restrained (`-1.0` to `+2.0`) to retain muscular weight without introducing woofy mud.
- **INTERDEPENDENCIES:** Center frequency tracks `NAMPLAYER_EQTYPE`. Stacks downstream of `POST` Tone Stack `Bass`/`Mid` adjustments; verify unity gain at `NAMPLAYER_LEVEL` after heavy boosts.

#### `NAMPLAYER_EQ3` (Label: "EQ Band 3", pid=25)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 3**: fixed at **`250 Hz`** (`8 Band`) or **`750 Hz`** (`5 Band`). Active in both `EQ Type` modes.
- **FUNCTIONAL:** Dramatic role shift between the two `EQ Type` layouts:
  - In **`8 Band` (`250 Hz`)**: premier "cardboard mud / blanket-over-the-cab" cleanup slider—trimming `-1.5` to `-4.0` instantly clarifies dense rhythm mixes and overly dark full-rig captures.
  - In **`5 Band` (`750 Hz`)**: the iconic Mesa Mark midrange lever—scooping `-4.5` to `-9.5` unleashes aggressive modern/thrash metal roar, whereas nudging `+1.5` to `+3.5` creates thick, singing solo cut through loud live bands.
- **INTERDEPENDENCIES:** Frequency and musical role change sharply with `NAMPLAYER_EQTYPE` (always check Band 3 when toggling between `8 Band` and `5 Band`!). Deep `750 Hz` cuts reduce perceived loudness—compensate at `NAMPLAYER_LEVEL`.

#### `NAMPLAYER_EQ4` (Label: "EQ Band 4", pid=26)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 4**: fixed at **`500 Hz`** (`8 Band`) or **`2200 Hz` / `2.2 kHz`** (`5 Band`). Active in both `EQ Type` modes.
- **FUNCTIONAL:** In **`8 Band` (`500 Hz`)**, shapes woody warmth vs. nasal honk (`-1.5` to `-3.0` cleans boxy captures; `+1.0` to `+2.5` thickens hollow cleans). In **`5 Band` (`2.2 kHz`)**, supplies essential upper-midrange aggression, pick attack, and lyricism—lifting `+2.0` to `+4.5` completes the classic Mark V-curve so deeply scooped `750 Hz` tones still knife cleanly through cymbals and vocals.
- **INTERDEPENDENCIES:** Frequency shifts over two full octaves (`500 Hz` ↔ `2.2 kHz`) when toggling `NAMPLAYER_EQTYPE`. Re-verify loudness at `NAMPLAYER_LEVEL` after large boosts.

#### `NAMPLAYER_EQ5` (Label: "EQ Band 5", pid=27)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 5**: fixed at **`1 kHz`** (`8 Band`) or **`6600 Hz` / `6.6 kHz`** (`5 Band`). Active in both `EQ Type` modes.
- **FUNCTIONAL:** In **`8 Band` (`1 kHz`)**, serves as the core FOH band-cut and solo projection slider (`+1.5` to `+3.0` pushes leads front-and-center; `-1.5` to `-3.0` relaxes aggressive upper-mid bark on crunchy Marshalls). In **`5 Band` (`6.6 kHz`)**, governs top-end presence, metallic shimmer, and high-gain sizzle (`+1.0` to `+3.5` adds studio sheen on dark captures; `-2.0` to `-5.0` tames harsh top-end fizz on bright full-rig captures).
- **INTERDEPENDENCIES:** Frequency shifts dramatically (`1 kHz` ↔ `6.6 kHz`) with `NAMPLAYER_EQTYPE`. In `5 Band` mode, Band 5 is the **highest active slider** (Bands 6–8 are disabled); compensate boosts with `NAMPLAYER_LEVEL`.

#### `NAMPLAYER_EQ6` (Label: "EQ Band 6", pid=28)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 6**, fixed at **`2 kHz`** when `EQ Type = 8 Band` and **completely inactive** when `EQ Type = 5 Band`.
- **FUNCTIONAL:** Sculpts upper-midrange pick bite, chord articulation, and vocal presence (`+1.0` to `+2.5` brings dark captures forward into a busy mix; `-1.5` to `-3.5` relieves harsh, fatiguing upper-mid glare at stage SPL).
- **INTERDEPENDENCIES:** Strictly gated by **`NAMPLAYER_EQTYPE = 8 Band`** (has zero audible effect in `5 Band` mode). Stacks downstream of `POST` Tone Stack `Treble` and complements `EQ Band 7` (`4 kHz`).

#### `NAMPLAYER_EQ7` (Label: "EQ Band 7", pid=29)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 7**, fixed at **`4 kHz`** when `EQ Type = 8 Band` and **completely inactive** when `EQ Type = 5 Band`.
- **FUNCTIONAL:** Primary close-mic harshness and Fletcher-Munson ear-fatigue control. Cutting `-2.0` to `-4.5` at `4 kHz` immediately eliminates ice-pick SM57/Vintage 30 bite on loud FRFR monitors and PA systems without making the guitar sound muffled; lifting `+1.0` to `+2.5` restores lively string snap on dark ribbon-mic or heavily muffled captures.
- **INTERDEPENDENCIES:** Strictly gated by **`NAMPLAYER_EQTYPE = 8 Band`** (inert in `5 Band` mode). Works alongside downstream `Cab` block High Cut when running DI captures, or serves as your primary cab-sizzle tamer on Full-Rig (`CAB`) captures where no Cab block is used.

#### `NAMPLAYER_EQ8` (Label: "EQ Band 8", pid=30)
- **TECHNICAL:** Linear-tapered post-capture band gain slider spanning `-12` to `+12` (dB, `0.025` step, default `0.00`) for **Band 8**, fixed at **`8 kHz`** when `EQ Type = 8 Band` and **completely inactive** when `EQ Type = 5 Band`.
- **FUNCTIONAL:** Controls extreme top-end air, fret sparkle, and upper-treble hiss/fizz. Cut `-2.5` to `-6.0` on high-gain Full-Rig (`CAB`) captures to smooth brittle digital/mic fizz above natural guitar speaker roll-off; boost `+1.0` to `+2.5` on sparkly clean captures for hi-fi acoustic-like shimmer. (When feeding a DI capture into a heavily low-passed `Cab` block at `6–7 kHz`, `8 kHz` changes will sound subtler because the downstream Cab rolls off that region.)
- **INTERDEPENDENCIES:** Strictly gated by **`NAMPLAYER_EQTYPE = 8 Band`** (inert in `5 Band` mode). On DI captures, interacts strongly with the downstream `Cab` block's `High Cut` filter.

---

### Routing, Phase Alignment & Master I/O (`NAMPLAYER_INPUTSELECT`, `NAMPLAYER_POLARITY`, `NAMPLAYER_LEVEL`, `NAMPLAYER_PAN`, `NAMPLAYER_BYPASSMODE`)

#### `NAMPLAYER_INPUTSELECT` (Label: "Input Select", pid=18)
- **TECHNICAL:** Three-state enum (`LEFT`, `RIGHT`, `SUM L+R`) positioned at the very entry of the mono `NamPlayer` core, choosing which channel(s) of the FM9's stereo grid bus feed the neural input stage.
- **FUNCTIONAL:** Leave at **`SUM L+R`** (default) for conventional mono guitar chains so standard upstream mono/stereo blocks feed the capture reliably. Select **`LEFT`** on `NAM 1` and **`RIGHT`** on `NAM 2` (or `Amp 1 = LEFT` and `NAM 2 = RIGHT`) when running discrete dual-stereo paths after a stereo pitch shifter, stereo panner, stereo chorus/delay, or dual-pickup (magnetic/piezo) split. Choosing a single side (`LEFT` or `RIGHT`) also prevents hollow phase cancellation whenever a stereo modulation/delay block precedes a single mono `NamPlayer` block.
- **INTERDEPENDENCIES:** Only audibly differs when upstream blocks output distinct Left and Right signals. Beware when summing two correlated parallel lanes via `SUM L+R`: summed signal amplitude can rise by up to `+6 dB`, driving `NAMPLAYER_INGAIN` and the neural capture significantly hotter unless compensated; conversely, summing opposing-phase stereo modulation causes comb filtering. Pairs cleanly with **`NAMPLAYER_PAN`** (`LEFT` + `Pan = -100` on lane 1; `RIGHT` + `Pan = +100` on lane 2) for true discrete stereo dual-rig processing.
- **ENUM VALUES:**
  - **`LEFT` (ordinal 0):**
    - *TECHNICAL:* Feeds exclusively the Left channel of the incoming stereo grid bus into the mono NAM core, discarding the Right channel.
    - *FUNCTIONAL:* Choose for lane 1 (`NAM 1`) in a discrete stereo dual-rig chain (paired with `NAM 2` or `Amp 2 = RIGHT`), to isolate a Left-panned instrument, or to eliminate stereo-collapse phase cancellation after pre-amp stereo modulation.
  - **`RIGHT` (ordinal 1):**
    - *TECHNICAL:* Feeds exclusively the Right channel of the incoming stereo grid bus into the mono NAM core, discarding the Left channel.
    - *FUNCTIONAL:* Choose for lane 2 (`NAM 2`) in a discrete stereo dual-rig chain (paired with `Amp 1` or `NAM 1 = LEFT`) or to tap solely the Right side of a hard-panned stereo split.
  - **`SUM L+R` (ordinal 2):**
    - *TECHNICAL:* Sums incoming Left and Right grid channels into a single mono stream entering the NAM Player input stage (factory default).
    - *FUNCTIONAL:* Standard choice for mono guitar chains and mono pre-capture pedal routing; watch for `+6 dB` summing gain increase or stereo phase cancellation if stereo effects or parallel lanes precede the block.

#### `NAMPLAYER_POLARITY` (Label: "Polarity", pid=12)
- **TECHNICAL:** Two-state phase-inversion switch (`NORMAL`, `INVERT`) multiplying the post-capture output waveform by `+1` (`NORMAL`, `0°` phase) or `-1` (`INVERT`, `180°` phase flip). Operates cleanly with zero tonal coloration on a solo mono signal.
- **FUNCTIONAL:** **Essential utility for parallel dual-amp, hybrid Amp + NAM, and dual-NAM blending rigs!** Real-world tube amplifiers vary in whether they have an even or odd number of inverting triode gain stages, and third-party NAM captures can be recorded through inverting DI boxes, reamp transformers, or inverted microphone preamps/cables. When you blend a `NamPlayer` capture in parallel with a Fractal `Amp` block, a second `NamPlayer` block, or a dry/parallel bass path, a `180°` polarity mismatch causes dramatic **low-end cancellation, thin/hollow midrange, and weak mono fold-down**. Simply toggle `Polarity` between `NORMAL` and `INVERT` while monitoring in mono—the correct polarity immediately sounds fuller, punchier, and more authoritative in the bass and lower mids!
- **INTERDEPENDENCIES:** Audibly transparent on a standalone single-lane serial `NamPlayer` rig (audible only when summed or acoustically combined with a second coherent signal path such as a parallel `Amp` block, second `NAM` block, blended Pedal capture with dry shunt, or wet/dry dual-output monitoring). Even when hard-panned Left/Right (`Pan = -100` / `+100`), always check `Polarity` by temporarily summing to mono so your stereo dual rig doesn't hollow out over a mono live PA!
- **ENUM VALUES:**
  - **`NORMAL` (ordinal 0):**
    - *TECHNICAL:* Preserves the neural capture's native output waveform polarity (`0°` phase, non-inverting, default).
    - *FUNCTIONAL:* Standard default for standalone single-rig presets and dual/parallel blends whose paths already sum in-phase with full low end.
  - **`INVERT` (ordinal 1):**
    - *TECHNICAL:* Inverts the block's output waveform polarity by `180°` (multiplying sample values by `-1`).
    - *FUNCTIONAL:* Engage whenever blending a `NamPlayer` block in parallel with an `Amp` block, second `NAM` block, or dry lane sounds thin, phasey, or loses low-end punch—instantly restoring coherent phase summation and mono-PA compatibility.

#### `NAMPLAYER_LEVEL` (Label: "Level", pid=1)
- **TECHNICAL:** Linear-tapered post-capture digital output gain trim spanning `-80` to `+20 dB` (`0.1 dB` step) located at the final output stage of the `NamPlayer` block—strictly downstream of `Input Gain`, `Bright`, the neural capture model, Tone Stack, and Graphic EQ. Scales final block volume transparently with zero impact on capture saturation, dynamics, or frequency response.
- **FUNCTIONAL:** Your **sole clean unity-gain and scene/preset leveling control** inside the `NamPlayer` block. Because third-party NAM captures vary dramatically in native output loudness (depending on whether the creator normalized capture output peaks or left raw amp/cab output gain intact), you will routinely rely on `Level` to calibrate every capture channel to **`0 dB`** on the FM9's Preset Leveling VU meter while strumming firmly. Typical working ranges fall between `-18.0 dB` and `+6.0 dB`; add `+2.5` to `+4.0 dB` on a lead channel/scene for a clean solo lift, or reduce each lane by `-3.0` to `-6.0 dB` when summing parallel dual-rig presets (`Amp 1 + NAM 2` or `NAM 1 + NAM 2`). At `-80.0 dB`, output is effectively silent; pushing toward `+20.0 dB` can clip downstream DACs or saturate post-capture blocks.
- **INTERDEPENDENCIES:** Strictly downstream of **`NAMPLAYER_INGAIN`**, **`NAMPLAYER_BASS`/`MID`/`TREBLE`**, and **`NAMPLAYER_EQ1..8`** (neither the Tone Stack nor Graphic EQ applies automatic make-up gain—always re-level here after major EQ or Input Gain moves). Bypassed completely when `NAMPLAYER_BYPASSMODE = THRU`, and silenced completely when bypassed in `MUTE` mode.

#### `NAMPLAYER_PAN` (Label: "Pan", pid=2)
- **TECHNICAL:** Linear-tapered mono-to-stereo output pan control spanning `-100` (hard Left) through `0` (center, equal L/R) to `+100` (hard Right) in `0.2` steps (default `0`). Distributes the `NamPlayer` block's mono neural output across the FM9 grid's stereo Left/Right bus.
- **FUNCTIONAL:** Leave at **`0`** for single-amp/single-NAM presets so downstream stereo effects and Cab blocks receive balanced dual-mono signal. In **dual-rig stereo presets** (`Amp 1` + `NAM 2`, or `NAM 1` + `NAM 2`), pan Lane 1 to `-100` and Lane 2 to `+100` for wide wall-of-guitars stereo separation, or use cohesive studio spreads (`-40`/`+40` to `-65`/`+65`) that stay focused on live stereo stages. Can also be modulated via Expression Pedal or Scene Controller to shift a capture across the stereo field.
- **INTERDEPENDENCIES:** **Downstream stereo preservation is mandatory:** when hard-panning `Amp 1` (`Pan = -100`) and `NAM 2` (`Pan = +100`) into a shared **Cab block** (DI capture workflow), set the Cab block's `Input Mode = Stereo` and pan Cab 1 Left and Cab 2 Right—if a downstream Cab or mono effect reads Left-only, a `+100` hard-right NAM block disappears completely, and summing `L+R` collapses the spread back to mono! When blending a Full-Rig (`CAB`) NAM capture (`NAM 2`, bypassing Cab) alongside a Fractal `Amp 1` -> `Cab 1` lane, keep the two parallel lanes separate until they merge downstream of `Cab 1` (e.g., into stereo Delay/Reverb or `Out 1`). Stacks with downstream block `Balance` and `Output` block balance; ignored when bypassed in `THRU` mode.

#### `NAMPLAYER_BYPASSMODE` (Label: "Bypass Mode", pid=3)
- **TECHNICAL:** Two-state enum (`THRU`, `MUTE`) configuring how audio routes through the `NamPlayer` block when bypassed via footswitch, Scene change, or MIDI. Like the `Amp` block, `NamPlayer` carries no wet/dry `Mix` control or spillover tails, so FW 13.00 provides strictly hard pass-through (`THRU`) and hard silence (`MUTE`).
- **FUNCTIONAL:**
  - Use **`THRU`** whenever `NamPlayer` operates in **series**—most importantly when running a **Pedal/Overdrive NAM capture** in front of a Fractal `Amp` block (so bypassing the NAM stompbox passes your clean guitar straight into the amp!), or in a single-NAM serial rig where bypassing reveals an acoustic/DI/external preamp path.
  - **ALWAYS use `MUTE`** on both lanes of any **parallel dual-rig preset** (`NAM 1` + `NAM 2` or `Amp 1` + `NAM 2`) so bypassing one rig silences its lane cleanly with zero unprocessed raw DI guitar leaking into the mix!
- **INTERDEPENDENCIES:** Critical in parallel dual-amp/dual-NAM topologies: leaving an inactive parallel `NamPlayer` on `THRU` injects raw, unamplified dry guitar directly into the shared downstream Cab or Output mixer alongside the active amp—causing harsh treble fizz, thin phase artifacts, and volume jumps. In `THRU` mode, `NAMPLAYER_LEVEL`, `NAMPLAYER_PAN`, `NAMPLAYER_POLARITY`, and all EQ stages are bypassed completely. Pair `MUTE` with FM9 Scenes for instantaneous, gapless Clean/Lead switching between `Amp 1` and `NAM 2` (or `NAM 1` and `NAM 2`).
- **ENUM VALUES:**
  - **`THRU` (ordinal 0):**
    - *TECHNICAL:* Routes incoming grid audio directly from input to output unprocessed at unity gain when bypassed, bypassing `Input Gain`, neural inference, Tone Stack, Graphic EQ, `Polarity`, `Level`, and `Pan`.
    - *FUNCTIONAL:* Essential for **Pedal/Overdrive NAM captures** placed in series ahead of an `Amp` block (behaving like a true-bypass stompbox) and standard single-NAM serial chains. Never use on a parallel dual-amp/dual-NAM branch.
  - **`MUTE` (ordinal 1):**
    - *TECHNICAL:* Silences the block's output completely (`-∞ dB`) whenever bypassed, blocking all dry and processed signal on that grid lane.
    - *FUNCTIONAL:* Mandatory for parallel dual-rig A/B switching (`Amp 1` ↔ `NAM 2` or `NAM 1` ↔ `NAM 2`) and toggleable parallel layering—prevents dry DI bleed completely and can also function as a clean kill switch in serial presets.

---

## 4. Interactions Summary

1. **FM9 DSP Core Pairing (`Amp 1` ↔ `NAM 1`, `Amp 2` ↔ `NAM 2`):** `NAM 1` shares Amp 1's DSP core and `NAM 2` shares Amp 2's DSP core. For hybrid Fractal Amp + NAM rigs (including Pedal NAM -> Fractal Amp or Stereo Amp + NAM), always place them on **opposite indices** (`NAM 1` + `Amp 2`, or `Amp 1` + `NAM 2`). On FM9 Turbo both NAM blocks run NAM A2-Full; on FM9 Non-Turbo both run NAM A2-Lite.
2. **DI vs. Full-Rig (`CAB`) Capture Routing:**
   - **DI / Amp-Only Capture** → feed into an active FM9 `Cab` block (Dyna-Cab or User/Factory IR).
   - **Full-Rig (`CAB`) Capture** → **bypass or omit the `Cab` block** on that lane (never cascade a baked-in cab capture through a second Cab IR!).
   - **Pedal / Overdrive Capture** → place in series ahead of an `Amp` block (opposite core!) with `Bypass Mode = THRU`.
3. **Pre-Capture Drive & Brightness Triangle (`NAMPLAYER_INGAIN` × `NAMPLAYER_BRIGHT` × `NAMPLAYER_BRIGHTCAP` × `NAMPLAYER_TONELOC = PRE`):** Everything ahead of the neural model reshapes *nonlinear distortion feel*—not just static EQ. Use `Input Gain` to calibrate pickup output and breakup depth, `Bright` + `Bright Cap` to shape pick attack and upper-mid grind (`Bright = 0.00` disables `Bright Cap`), and `Toneloc = PRE` + `Bass` cuts (`2.0–4.0`) to tighten low-end chugs before neural clipping.
4. **Normalized Tone Stack Gate (`NAMPLAYER_TONELOC` × `NAMPLAYER_TONETYPE` × `BASS`/`MID`/`TREBLE`):** `Toneloc = OFF` bypasses the entire 3-band tone stack. In `PRE` or `POST`, all 12 `Tonetype` circuits are normalized flat at `5.0 / 5.0 / 5.0`; moving knobs away from noon produces authentic passive circuit curves and cross-band interactivity (or independent 3-band EQ in `ACTIVE` mode).
5. **Post-Capture Graphic EQ Band Gating (`NAMPLAYER_EQTYPE` × `NAMPLAYER_EQ1..8`):** Always post-capture and flat when sliders are at `0.00`. In `8 Band` mode (`63/125/250/500/1k/2k/4k/8k Hz`), all 8 bands are active; in `5 Band` mode (`80/240/750/2.2k/6.6k Hz`), **Bands 6–8 are completely inactive** and Bands 1–5 remap to classic Mesa Mark centers!
6. **Parallel Rig Coherence (`NAMPLAYER_POLARITY` × `NAMPLAYER_BYPASSMODE` × `NAMPLAYER_PAN` × `NAMPLAYER_LEVEL`):** Whenever running `NamPlayer` in parallel with an `Amp` block or second `NamPlayer`, (a) set `Bypass Mode = MUTE` on both lanes to prevent dry DI bleed, (b) audition `Polarity = NORMAL` vs. `INVERT` summed in mono to eliminate `180°` phase cancellation, (c) verify stereo preservation through any shared downstream `Cab` block (`Input Mode = Stereo`), and (d) trim each lane's `Level` (`-3` to `-6 dB`) to anchor combined peaks at `0 dB VU`.

---

## 5. Settings Recipes (Pro Tips)

### Recipe 1: DI High-Gain Amp Capture into Fractal Dyna-Cab (Tight Modern Metal)
```text
Type = [DI High-Gain Capture, e.g., Archean LD Gain BAL2 / Dizzy V4 III Gain FAT / Euro Uber II Gain BAL]
Input Select = SUM L+R
Input Gain = +1.5 dB
Bright = +2.0
Bright Cap = 1000 pF
Toneloc = PRE
Tonetype = USA MARK IV
Bass = 3.00
Mid = 5.80
Treble = 6.20
EQ Type = 5 Band
EQ Band 1 = +3.5 (80 Hz)
EQ Band 2 = +0.5 (240 Hz)
EQ Band 3 = -6.0 (750 Hz)
EQ Band 4 = +3.0 (2.2 kHz)
EQ Band 5 = +2.0 (6.6 kHz)
Polarity = NORMAL
Pan = 0
Bypass Mode = THRU
Level = calibrated to 0 dB VU
Companion Rig: Downstream Cab block active (Dyna-Cab 4x12 Recto Straight / V30, Dynamic + Ribbon blend, Cab Low Cut 80 Hz, High Cut 7500 Hz)
```
**Why it works:** Placing the `USA MARK IV` tone stack `PRE` with reduced `Bass = 3.00` and lifted `Mid`/`Treble` tightens low-string palm-mutes *before* the neural capture clips, `+2.0` `Bright` at `1000 pF` sharpens pick attack like a Marshall bright cap, and the post-capture `5 Band` Mark V-curve restores colossal `80 Hz` thump and `2.2 kHz` bite right into a Fractal Dyna-Cab.

### Recipe 2: Full-Rig (Amp+Cab) Capture with Pre-EQ Tightening & Post 8-Band FOH Polish
```text
Type = [Full-Rig Capture with embedded Cab, e.g., SLDN SL100 NR Drive WRM5 CAB / MRSH JT100 I Crunch BAL3 CAB2]
Input Select = SUM L+R
Input Gain = 0.0 dB
Bright = -1.5
Bright Cap = 250 pF
Toneloc = PRE
Tonetype = ACTIVE
Bass = 3.50
Mid = 5.50
Treble = 5.00
EQ Type = 8 Band
EQ Band 1 = -4.5 (63 Hz)
EQ Band 2 = -1.5 (125 Hz)
EQ Band 3 = -2.0 (250 Hz)
EQ Band 4 = 0.0 (500 Hz)
EQ Band 5 = +2.0 (1 kHz)
EQ Band 6 = +1.0 (2 kHz)
EQ Band 7 = -2.5 (4 kHz)
EQ Band 8 = -3.5 (8 kHz)
Polarity = NORMAL
Pan = 0
Bypass Mode = THRU
Level = calibrated to 0 dB VU
Companion Rig: NO Cab block (bypassed/omitted on this lane to avoid double speaker filtering)
```
**Why it works:** Bypassing the `Cab` block preserves the baked-in speaker/mic capture authentically while an `ACTIVE` `PRE` low cut (`Bass = 3.50`) tightens input feel without altering the mid-voice; the post-capture `8 Band` graphic EQ clears FOH sub-rumble (`63 Hz`), room boxiness (`250 Hz`), and close-mic fizz (`4k–8k Hz`) while pushing `1k–2k Hz` band projection cleanly.

### Recipe 3: Pedal / Overdrive NAM Capture Driving a Fractal Cygnus X-4 Amp Block
```text
NAM 1 (upstream in series on Amp 1 core) -> Amp 2 (downstream on Amp 2 core) -> Cab 1:
Type = [Overdrive / Boost / Fuzz Pedal NAM A2 Capture, e.g., boutique Klon / Tubescreamer / Fuzz capture]
Input Select = SUM L+R
Input Gain = 0.0 dB (adjust -3.0 to +4.0 dB to match guitar pickup output)
Bright = +1.0
Bright Cap = 500 pF
Toneloc = POST
Tonetype = ACTIVE
Bass = 4.20
Mid = 6.00
Treble = 5.20
EQ Type = 8 Band (all bands 0.00, or trim EQ Band 1 = -3.0 to tighten lows into Amp 2)
Polarity = NORMAL
Pan = 0
Bypass Mode = THRU
Level = +3.0 dB (or unity + desired boost push into Amp 2's preamp)
```
**Why it works:** Placing `NAM 1` on the Amp 1 core feeding `Amp 2` on the Amp 2 core respects FM9's core-sharing architecture while letting you run rare captured analog drive pedals straight into Cygnus X-4 tube modeling; `Bypass Mode = THRU` ensures bypassing `NAM 1` behaves exactly like a true-bypass stompbox passing clean guitar into `Amp 2`, and `POST` Active EQ lets you fine-tune the pedal's output voice before hitting the amp's V1 triode.

### Recipe 4: Dual Hybrid Stereo Rig — Fractal Amp 1 + NAM Player 2 (with Polarity Check)
```text
Parallel Lane 1 — Amp 1 (Amp 1 core):
  Pan = -100, Bypass Mode = MUTE, Level = -3.0 dB below single-amp 0 dB VU unity
Parallel Lane 2 — NAM 2 (Amp 2 core, DI Amp Capture):
  Type = [Complementary DI Amp Capture, e.g., Class-A 30W TB Crunch BAL or Brit JM45-RS I Crunch BAL2]
  Input Select = SUM L+R (or RIGHT if following pre-amp stereo FX)
  Input Gain = 0.0 dB
  Bright = +1.5
  Bright Cap = 470 pF
  Toneloc = POST
  Tonetype = PLEXI (or TOP BOOST)
  Bass = 4.80
  Mid = 5.80
  Treble = 5.40
  EQ Type = 8 Band (EQ Band 1 = -3.0, EQ Band 7 = -2.0; others 0.00)
  Polarity = INVERT (toggle NORMAL vs. INVERT while auditioning summed to mono; keep whichever has fuller low end!)
  Pan = +100
  Bypass Mode = MUTE
  Level = -3.0 dB below single-amp 0 dB VU unity
Downstream Shared Cab: Input Mode = Stereo (Cab IR/Dyna-Cab 1 panned Left, Cab IR/Dyna-Cab 2 panned Right)
```
**Why it works:** Pairing a component-modeled `Amp 1` hard-left with a neural-captured `NAM 2` hard-right builds a massive, multi-dimensional stereo guitar wall across the FM9's two amp cores; testing `Polarity` in mono guarantees zero `180°` low-end cancellation on mono PA fold-downs, while `Bypass Mode = MUTE` prevents raw dry DI bleed if either side is bypassed per Scene.

### Recipe 5: Boutique Clean / Edge-of-Breakup DI Capture Sculpted with Vintage Tone Stack & Bright Cap
```text
Type = [Clean / Edge DI Capture, e.g., Deluxe Verb Clean BAL2 / Super Verb VB Edge WRM2 / Sure Bell Clean2 SCP]
Input Select = SUM L+R
Input Gain = -2.5 dB (for hot humbuckers) or +2.5 dB (for vintage single-coils)
Bright = +3.5
Bright Cap = 120 pF
Toneloc = POST
Tonetype = SKYLINE (or BLACKFACE for scooped sparkle)
Bass = 4.70
Mid = 6.20
Treble = 5.60
EQ Type = 8 Band
EQ Band 1 = -2.5 (63 Hz)
EQ Band 3 = -1.5 (250 Hz)
EQ Band 8 = +1.5 (8 kHz)
Polarity = NORMAL
Pan = 0
Bypass Mode = THRU
Level = calibrated to 0 dB VU
Companion Rig: Open-back 1x12 or 2x12 Dyna-Cab + stereo Tape/Spring Reverb downstream
```
**Why it works:** Calibrating `Input Gain` sets the exact touch-sensitive edge-of-breakup threshold for your guitar's pickups, a small `120 pF` Fender-style `Bright Cap` with `+3.5` `Bright` adds sparkling harmonic chime to the input attack without harsh midrange glare, and the normalized `SKYLINE` post-stack adds lush Dumble-like vocal midrange bloom without double-scooping the capture.

### Recipe 6: Gapless Dual-NAM Parallel Clean/Lead A/B Switching (`NAM 1` + `NAM 2`)
```text
Scene 1 (Clean): NAM 1 Active, NAM 2 Bypassed  |  Scene 2 (Lead): NAM 1 Bypassed, NAM 2 Active
NAM 1 (Clean DI Capture):
  Input Select = SUM L+R, Input Gain = 0.0 dB, Toneloc = OFF, EQ Type = 8 Band (all 0.00)
  Polarity = NORMAL, Pan = 0, Bypass Mode = MUTE, Level = calibrated to 0 dB VU
NAM 2 (Boosted Lead DI Capture):
  Input Select = SUM L+R, Input Gain = +2.0 dB, Bright = +1.5, Bright Cap = 1000 pF
  Toneloc = PRE, Tonetype = PLEXI, Bass = 3.50, Mid = 6.50, Treble = 5.50
  EQ Type = 5 Band, EQ Band 1 = +1.0 (80 Hz), EQ Band 3 = +2.5 (750 Hz), EQ Band 4 = +2.0 (2.2 kHz), EQ Band 5 = -1.5 (6.6 kHz)
  Polarity = NORMAL, Pan = 0, Bypass Mode = MUTE, Level = +2.5 dB above Clean 0 dB VU unity
```
**Why it works:** Running two parallel `NamPlayer` blocks across both FM9 amp cores with `Bypass Mode = MUTE` enables instantaneous, gapless Clean-to-Lead switching across Scenes with zero dry guitar bleed and smooth downstream delay/reverb spillover; pre-capture `PLEXI` bass tightening + post-capture `5 Band` `750 Hz`/`2.2 kHz` midrange push and `+2.5 dB` `Level` lift guarantee the solo cuts effortlessly over a full band.

---

## 6. Source Discrepancies

- **2023 Fractal Audio Blocks Guide & FM9 Owner's Manual:** Both legacy PDFs predate **FM9 Firmware 13.00** (and Axe-Fx III Firmware 33) and therefore do not contain a `NamPlayer` chapter; authoritative FW 13.00 control inventory (`23` parameters, exact labels, ranges, and enum sets) comes directly from the hardware-mined FW 13.00 catalog (`fm9_fw13_unified_catalog.json`) cross-checked against Fractal FW 13.00 / Axe-Fx III FW 33.x release documentation and TONE3000/Fractal integration specs.
- **`NAMPLAYER_TONETYPE` Count (12 vs. Amp Block's 138):** While Fractal's `Amp` block (`DISTORT_TONETYPE`) exposes 138 amp tone stacks, the FW 13.00 `NamPlayer` block (`NAMPLAYER_TONETYPE`, pid=14) exposes a curated **12-circuit** palette (`ACTIVE`, `BROWNFACE`, `BLACKFACE`, `BASSGUY`, `TOP BOOST`, `PLEXI`, `USA MARK IV`, `USA PRE LD2`, `RECTO ORANGE`, `RECTO RED`, `SKYLINE`, `PVH 6160`).
- **Generic Universal Doc Fallback in Raw Catalog (`NAMPLAYER_INGAIN`, `NAMPLAYER_BYPASSMODE`):** The raw auto-merged catalog attaches generic time-effect universal docs to `NAMPLAYER_INGAIN` (describing wet delay/reverb swells) and `NAMPLAYER_BYPASSMODE` (mentioning `MUTE FX IN`/`MUTE FX OUT`). On actual FW 13.00 hardware, `NAMPLAYER_INGAIN` is a `-20..+20 dB` pre-capture input drive/calibration trim, and `NAMPLAYER_BYPASSMODE` strictly offers only two options (`THRU`, `MUTE`).
- **Post-Capture Graphic EQ Controls vs. `Amp` Block:** Unlike the `Amp` block's Output EQ (which includes `Output EQ Active` and `EQ Location` plus 11 EQ types), FW 13.00 `NamPlayer` offers `NAMPLAYER_EQTYPE` with two post-capture layouts (`8 Band` and `5 Band`) and `NAMPLAYER_EQ1..8` (`-12..+12 dB`) with no separate EQ bypass or pre/post switch (all sliders at `0.00` = cleanly flat).

---

## 7. Sources

1. **Fractal Audio Systems — FM9 Firmware & Software Downloads (FW 13.00 Release Notes & FM9-Edit v1.04+):** `https://www.fractalaudio.com/fm9-downloads/` (NAM Player block introduction on FM9, Amp 1/NAM 1 & Amp 2/NAM 2 DSP core allocation, FM9 Turbo A2-Full vs. Non-Turbo A2-Lite tiers, TONE3000 integration, 50 user slots + TEMP audition workflow).
2. **Fractal Audio Systems — Axe-Fx III Firmware 33.x Release Notes & NAM Player Documentation:** `https://www.fractalaudio.com/axe-fx-iii-downloads/` (Origin of the Fractal NAM Player block, NAM A2 support, modeled normalized analog tone stacks, Bright/Bright Cap, Polarity, and 8-Band / 5-Band Graphic EQ tab additions in FW 33.02+).
3. **Fractal Audio Systems Forum — Cliff Chase & Staff Technical Threads (FW 13.00 / FW 33 NAM Player Discussions):** `https://forum.fractalaudio.com/` (DSP core sharing on FM9, Turbo vs. Non-Turbo A2-Full/Lite execution, normalized passive tone stack architecture, input calibration handling, and parallel dual-rig polarity alignment).
4. **TONE3000 × Fractal Audio Official NAM Integration & A2 Architecture Guide:** `https://www.tone3000.com/` (NAM A2 dual Full/Lite model specification, direct TONE3000 API browsing/loading inside Fractal editors, Amalgam Audio starter captures, and modeled analog tone stacks vs. generic EQ).
5. **Fractal Audio Wiki — Amp Block, Tone Stack & Graphic EQ Reference:** `https://wiki.fractalaudio.com/wiki/index.php?title=Amp_block` and `https://wiki.fractalaudio.com/wiki/index.php?title=Graphic_EQ_block` (Circuit lineage of Fractal's 12 curated tone stacks including `SKYLINE`, `USA MARK IV`, `USA PRE LD2`, `RECTO ORANGE/RED`, `PVH 6160`, `TOP BOOST`, `BASSGUY`, `BLACKFACE`, `BROWNFACE`, `PLEXI`; octave 8-band `63..8k Hz` and Mesa Mark 5-band `80/240/750/2200/6600 Hz` graphic EQ centers; Preset Leveling 0 dB VU workflow).
6. **Neural Amp Modeler (Steve Atkinson) — Technical Specification & Input Calibration (`input_level_dbu`) Documentation:** `https://www.neuralampmodeler.com/` and `https://neural-amp-modeler.readthedocs.io/` (Analog-to-digital dBu calibration metadata mechanics, `input_level_dbu` gain-staging principles, and WaveNet/A2 neural inference behavior).
7. **Fractal Audio Systems — FM9 Owner's Manual & Blocks Guide (Routing, Stereo Cab & Preset Leveling Conventions):** `https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf` and `https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf` (Grid stereo bus conventions, `Input Select`, `Pan` into Stereo `Cab`, `Bypass Mode = MUTE` on parallel dual-rig lanes, and `0 dB` VU preset leveling).
