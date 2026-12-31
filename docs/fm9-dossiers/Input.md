# FM9 Block Dossier: Input (`INPUT`) — Firmware 13.00

- **Block Family:** `INPUT` (`Input`, Grid Label: `In`)
- **Hardware / Firmware:** Fractal Audio FM9, Firmware `13.00`
- **Max Instances:** `4` (`Input 1`, `Input 2`, `Input 3`, and `In USB` / 4th instance; catalog effectIds `37`–`40`), 4 Channels each (`A`–`D`)
- **Gate Sub-types:** `3` (`CLASSIC`, `INTELLIGENT`, `NOISE REDUCER`)
- **Documented Controls:** `8` authoritative FW 13.00 parameters (excluding universal `INPUT_BYPASS` pid 6)

---

## 1. Overview

The FM9 **Input** block (`INPUT`, color-coded blue on the layout grid) is the mandatory entry point that brings external analog, digital, or computer USB audio onto the preset grid. Every FM9 preset requires at least one Input block to pass audio into downstream processing. Far more than a passive jack assignment, the Input block integrates three essential front-of-chain engineering stages: **(1)** physical **hardware variable analog Input Impedance** on `Input 1` (`INPUT_Z`) to authentically load passive guitar pickups just like vintage unbuffered pedals; **(2)** a dedicated, always-available **Input Noise Gate / Downward Expander** (`INPUT_TYPE`, `INPUT_MODE`, `INPUT_THRESH`, `INPUT_RATIO`, `INPUT_ATTACK`, `INPUT_RELEASE`) tailored to strip instrument pickup hum, buzz, and EMI right at the source before high-gain amplification; and **(3)** a wide-range post-gate **Output Level** trim/boost (`INPUT_LEVEL`, `-40` to `+40 dB`) for scene-by-scene gain staging and guitar level-matching.

### Internal Signal Path & Hardware Architecture

```text
[Input 1 Analog Only] Hardware Variable Analog Impedance Circuit (INPUT_Z)
  [AUTO: tracking 1st active block | Fixed 1M / 230K / 90K / 70K / 32K / 22K +/- Shunt CAP]
                                     │
                                     ▼
  Analog Front-End & A/D Conversion (or Digital S/PDIF / USB Audio Source)
  - Input 1: Rear 1/4" TS Mono "Secret Sauce" Instrument Input (+16 dBu max) [or S/PDIF / USB]
  - Input 2: Rear Stereo Balanced 1/4" TRS Pair (+20 dBu max, fixed 1 MΩ)
  - Input 3: Rear Stereo Balanced 1/4" TRS Pair (+20 dBu max, fixed 1 MΩ)
  - 4th Instance (In USB): Stereo Computer Audio from FM9 8x8 USB Interface
                                     │
                                     ▼
               Built-In Input Noise Gate (Downward Expander / Filter)
  ┌─────────────────────────────────────────────────────────────────────────┐
  │ Algorithm (INPUT_TYPE): CLASSIC | INTELLIGENT | NOISE REDUCER           │
  │ UI Scope  (INPUT_MODE): EASY (Threshold-led) | ADVANCED (Full Controls) │
  │ Dynamics: Threshold (-100..0 dB, + Global Noisegate Offset unless OFF)  │
  │           Ratio (1..20 [1:1..20:1]), Attack (0.1..100 ms),              │
  │           Release (10..1000 ms)                                         │
  │ EMI Filter (INTELLIGENT & NOISE REDUCER): tracks Global AC Line Freq    │
  └─────────────────────────────────────────────────────────────────────────┘
                                     │
                                     ▼
              Post-Gate Output Level (INPUT_LEVEL: -40 .. +40 dB)
                                     │
                                     ▼
                         FM9 Layout Grid (Columns 1..14)
```

### FM9 Hardware Mapping Across the 4 `INPUT` Instances

Because the FM9 shares its core block catalog with the flagship Axe-Fx III while using a streamlined floorboard I/O layout, understanding how the four `INPUT` instances (`effectIds 37–40`) map to FM9 hardware is critical:

1. **`Input 1` (`In 1`):** Primary instrument input. Physically connects to the rear **1/4" unbalanced mono TS** jack featuring Fractal's ultra-low-noise **"Secret Sauce"** front-end circuit (`+16 dBu` max input level) and the **physical hardware variable input-impedance network** (`INPUT_Z`). Uniquely, `Input 1` is not hardwired solely to the analog jack: in `SETUP > I/O > Audio`, `Input 1 Source` can be globally switched to `Analog`, `S/PDIF` (48 kHz coaxial digital), or `USB` (computer audio channels for lossless DAW re-amping).
2. **`Input 2` (`In 2`):** Connects to the rear **stereo balanced 1/4" TRS** (TS-compatible) input pair (`+20 dBu` max level, fixed `1 MΩ` impedance). Designed for line-level auxiliary feeds, a second instrument or piezo pickup (dual mag/piezo rigs), or an external stereo pedalboard / FX loop return. It has **no** variable analog impedance hardware, though its built-in Noise Gate and Level stage work identically to Input 1.
3. **`Input 3` (`In 3`):** Connects to the second rear **stereo balanced 1/4" TRS** (TS-compatible) input pair (`+20 dBu` max level, fixed `1 MΩ` impedance). Commonly used as the preamp return in **Four-Cable Method (4CM)** setups with a real tube amp, a second stereo FX loop return, or a vocal/synth auxiliary input. Like Input 2, it lacks variable analog impedance relays while providing full built-in noise gating and level calibration.
4. **4th Instance (`In USB` on FM9 / `Input 4` slot in shared catalog):** While the rackmount Axe-Fx III has a fourth physical analog jack pair (`Input 4`), the FM9 maps its fourth grid input block to **USB Audio (`In USB`)**, pulling stereo audio straight from a connected Mac/PC over the FM9's 8×8 USB Audio Class 2.0 interface onto the grid per-preset (for backing tracks, DAW hardware-insert processing, or re-amping) without sacrificing physical Inputs 1–3. Analog impedance (`INPUT_Z`) does not apply to digital USB audio, while the gate and `INPUT_LEVEL` trim remain available.

### Four Independent Channels (`A`–`D`) Per Input Block

Every Input block provides **4 independent Channels (`A`, `B`, `C`, `D`)** selectable per Scene. This unlocks powerful scene-aware front-end workflows without duplicating presets:
- Disable the gate completely (`Threshold = -100 dB`) on Scene 1 (Clean / Ambient), engage `NOISE REDUCER` on Scene 2 (Single-Coil Edge-of-Breakup), and switch to tight `INTELLIGENT` gating on Scene 3 (High-Gain Rhythm).
- Switch `INPUT_Z` per Scene (e.g., `1M` on Clean Channel A, `22K` on Fuzz Channel B) or use `INPUT_LEVEL` to boost into an amp on Lead scenes or match output across guitars.

### Input Block Gate vs. Standalone Gate/Expander Block (`GATE`)

Fractal Audio explicitly separates front-end and mid-chain noise control:
- **Input Block Gate (source cleanup):** Sits first in the chain to silence **guitar/pickup noise** (60/50 Hz single-coil hum, EMI, string noise) *before* high-gain Drive and Amp blocks multiply that noise by 40–60+ dB. Per Cliff Chase, the Input block gate is always a **downward expander / noise-reduction stage** — it does not expose `Hold Time`, `Range`/`Attenuation`, fixed-hysteresis hard gating, or external `Sidechain Source`.
- **Standalone Gate/Expander Block (`GATE`):** Placed anywhere on the grid (most famously *after* a high-gain Amp block) to silence **preamp/drive self-noise** ("shhhh" hiss). Offers true open/close `Classic Gate` (fixed 3 dB hysteresis) and `Modern Gate` algorithms with `Hold Time` and `Range`, `Modern Expander` with adjustable `Knee Type`, detector `Low Cut` / `High Cut`, and external **Sidechain** keying from `Input 1` (ISP Decimator-style post-amp clamping). High-gain players frequently combine both in a two-stage rig: light `INTELLIGENT` gating in `Input 1` to stop pickup hum entering the amp, plus a post-amp `Gate` block sidechained to `Input 1` to silence amp hiss.

---

## 2. Sub-types

The Input block's three FW 13.00 sub-types (`INPUT_TYPE`, ordinals `0`–`2`) select the DSP noise-suppression algorithm running inside the Input block's built-in gate. All three sub-types share the same 8 catalog parameters (`INPUT_THRESH`, `INPUT_RATIO`, `INPUT_RELEASE`, `INPUT_ATTACK`, `INPUT_Z`, `INPUT_LEVEL`, `INPUT_TYPE`, `INPUT_MODE`), but differ significantly in detector intelligence, EMI filtering, and musical feel.

### 1. `CLASSIC` (ordinal 0)
- **Hardware Lineage / DSP Architecture:** Traditional wideband analog-style downward expander modeled on classic guitar noise-gate / downward-expander stompboxes. Attenuates the entire audio spectrum uniformly whenever broadband signal amplitude falls below `INPUT_THRESH`, governed strictly by `INPUT_RATIO`, `INPUT_ATTACK`, and `INPUT_RELEASE` with no frequency-selective EMI filtering.
- **Sonic Character:** Direct, predictable, completely uncolored broadband attenuation. Opens and closes cleanly on raw amplitude with a familiar, classic pedalboard feel and zero spectral filtering artifacts. Because it cannot distinguish 50/60 Hz hum from quiet guitar notes, noisy single-coil rigs require pushing `Threshold` higher (less negative) than on `INTELLIGENT`, increasing the risk of choking soft decay.
- **When to Reach for It:** Well-shielded humbucker or active-pickup guitars in low-EMI studio rooms; players who prefer textbook, zero-magic wideband downward expansion; or simple utility gating on line-level FX returns (`Input 2` / `Input 3`) where broadband hiss rather than pickup EMI is the target.
- **Unique Parameter Behavior:** Does **not** depend on the global `AC Line Frequency` (`50 Hz`/`60 Hz`) setting. Responds strictly to raw signal level vs. `INPUT_THRESH` and proportional slope via `INPUT_RATIO`.

### 2. `INTELLIGENT` (ordinal 1)
- **Hardware Lineage / DSP Architecture:** Fractal Audio's flagship proprietary smart noise-gate / downward-expander algorithm (overhauled and refined across FM9 FW 4.00+ / Axe-Fx III FW 21.02–24.xx to eliminate subtle release-phase "squeaking" artifacts under aggressive settings). Pairs proportional downward expansion with precision frequency-conscious tracking and smart EMI rejection tuned to your regional AC mains frequency (`50 Hz` or `60 Hz` in `SETUP > Global Settings > AC Line Frequency`), distinguishing musical pitch fundamentals and harmonics from steady AC hum, buzz, and electromagnetic interference.
- **Sonic Character:** Tight, surgical, and remarkably chatter-free. Clamps down decisively on buzzing single-coils and screaming high-gain rigs while opening smoothly on light pick strokes and tracking long note decays far more cleanly than `CLASSIC`. Allows a noticeably lower (more sensitive) `Threshold` in electrically noisy rooms without cutting off sustain prematurely.
- **When to Reach for It:** The go-to workhorse for modern high-gain rock, metal, djent, live clubs with stage dimmers/neon/fluorescent lights, and high-gain single-coil setups where tight, reliable silence between phrases is paramount.
- **Unique Parameter Behavior:** Requires `SETUP > Global Settings > AC Line Frequency` to match local mains power (`60 Hz` North America, `50 Hz` Europe/UK/Australia) for maximum EMI/hum suppression. Supports both quick `EASY` mode tuning and full `ADVANCED` control over `Ratio`, `Attack`, and `Release`.

### 3. `NOISE REDUCER` (ordinal 2)
- **Hardware Lineage / DSP Architecture:** Fractal Audio's transparent, single-ended-style dynamic noise-filtering algorithm (introduced and refined alongside `INTELLIGENT` in modern FM9 / Axe-Fx III firmware). Combines AC-line-aware EMI filtering (`50 Hz`/`60 Hz`) with smooth, frequency-selective downward hiss and hum reduction designed to attenuate noise continuously and organically rather than slamming a broadband door shut.
- **Sonic Character:** Fractal's most transparent and least intrusive input-gate mode. Aggressively prioritizes preserving initial pick transients, delicate ghost notes, guitar volume-knob roll-offs, and natural acoustic-like sustain tails so the player barely feels a gate at all. Under extreme high-gain metal settings it can allow slightly more faint ambient noise floor through than the firmer clamp of `INTELLIGENT`, making that small trade-off worthwhile whenever organic touch-sensitivity matters most.
- **When to Reach for It:** Clean tones, edge-of-breakup crunch, blues, classic rock, jazz-rock fusion, dynamic Strat/Tele single-coil rigs, and players who dislike the stiffness of traditional gates yet still need steady control over 50/60 Hz hum and pickup hiss.
- **Unique Parameter Behavior:** Like `INTELLIGENT`, benefits directly from matching global `AC Line Frequency` (`50 Hz` / `60 Hz`). Excels at moderate `INPUT_RATIO` values (`1.5–3.5`) and smooth `INPUT_RELEASE` times (`150–300 ms`) in `ADVANCED` mode, or effortless single-knob Threshold dialing in `EASY` mode.

---

## 3. Parameters

All **8** authoritative FW 13.00 parameters from `fm9_fw13_unified_catalog.json` are documented below using exact firmware symbols, labels, ranges, and tapers.

---

### `INPUT_THRESH` — Label: `"Threshold"` (pid=0, cont `[-100 .. 0 dB]`, linear taper)
- **TECHNICAL:** Sets the input-detector threshold in decibels (`-100.0` to `0.0 dB`, linear taper, `0.1 dB` step) below which the Input Noise Gate engages downward expansion / noise filtering. Signals exceeding `Threshold` pass at unity gain; signals dropping below `Threshold` are attenuated proportionally according to `INPUT_RATIO` and filtered according to `INPUT_TYPE`. Turning `Threshold` fully counter-clockwise to **`-100 dB`** displays as **Off** and **completely disables the Input Gate**. Note that current-generation FM9 / Axe-Fx III threshold calibration sits roughly `20 dB` higher (less negative) than legacy Axe-Fx II / AX8 units (e.g., `-45 dB` on FM9 behaves similarly to `-65 dB` on Axe-Fx II).
- **FUNCTIONAL:** The single most important control in the Input block. Set `Threshold` just above your guitar's idle noise floor (with volume knob up and strings muted) so pauses drop into silence while normal playing opens the gate immediately. Typical guitar sweet spots:
  - **`-100 dB` (Off):** Gate completely disabled — use for acoustic/piezo instruments, jazz, ambient volume swells, or delicate Fuzz Face volume-knob cleanup where zero gating interference is wanted.
  - **`-70` to `-55 dB`:** Gentle noise control for quiet humbuckers, clean tones, and low-to-medium crunch.
  - **`-55` to `-42 dB`:** Active gating for single-coils, high-gain rock/metal amps, and noisy live stages.
  - **Above `-35 dB` (toward `0 dB`):** Extremely aggressive; requires heavy picking to open and will choke sustain, dull fading harmonics, and stifle volume-knob dynamics.
- **INTERDEPENDENCIES:**
  - **Global `Noisegate Offset`:** Shifted uniformly across all presets by `SETUP > Global Settings > Config > Noisegate Offset` (`±40 dB`) to adapt instantly to noisier venues or hotter guitars — **except when `INPUT_THRESH` is at `-100 dB` (Off)**, which remains immune so intentionally un-gated presets stay off.
  - **Trades off directly with `INPUT_RATIO`:** Raising `Ratio` allows you to lower (make more negative) `Threshold` for greater playing sensitivity without chatter; lowering `Ratio` requires setting `Threshold` closer to the noise floor.
  - **Interacts with `INPUT_TYPE`:** `INTELLIGENT` and `NOISE REDUCER` reject EMI/hum selectively, often letting you run a `3–8 dB` lower (more forgiving) `Threshold` than `CLASSIC` on hum-heavy single-coils.
  - **Independent of `INPUT_LEVEL`:** Because `INPUT_LEVEL` sits *after* the gate, boosting or cutting `Level` does not shift the signal hitting the `Threshold` detector. Remains visible in both `EASY` and `ADVANCED` `INPUT_MODE`.

---

### `INPUT_RATIO` — Label: `"Ratio"` (pid=1, cont `[1 .. 20 ms]`, log taper)
- **TECHNICAL:** Controls the proportional downward-expansion ratio applied whenever the detector signal falls below `INPUT_THRESH`, spanning `1.0` to `20.0` on a logarithmic taper (representing dimensionless ratios `1.0:1` through `20.0:1`). For every `1 dB` the input falls below `Threshold`, the output is reduced by `Ratio` dB — for example, with `Threshold = -40 dB` and `Ratio = 2.0`, a `-50 dB` input (10 dB below threshold) is attenuated by `20 dB` to `-60 dB`. Setting `Ratio` to minimum (**`1.0`**) applies a `1:1` unity slope — **completely disabling gate attenuation** regardless of `Threshold`. *(Catalog metadata note: FW 13.00 firmware metadata emits `units="ms"` for `INPUT_RATIO`, whereas physically and musically the control is a dimensionless gain-reduction ratio `1.0:1`–`20.0:1`; see §6 Source Discrepancies.)*
- **FUNCTIONAL:** Dictates how hard or gently below-threshold noise is pushed down:
  - **`1.0`:** Gate effectively **OFF** (zero attenuation).
  - **`1.5`–`2.5`:** Smooth, transparent downward expansion — ideal for clean, blues, classic rock, and expressive lead playing where fading notes taper naturally instead of slamming shut.
  - **`3.0`–`5.0`:** Firm, musical all-around noise suppression for hard rock and mid-to-high gain rhythms.
  - **`8.0`–`20.0`:** Aggressive near-hard-gate clamping for modern metal and djent, dropping pauses into dead silence and allowing a lower `Threshold` without chatter.
- **INTERDEPENDENCIES:**
  - **Visibility gated by `INPUT_MODE`:** Hidden and internally managed when `INPUT_MODE = EASY`; exposed for manual adjustment when `INPUT_MODE = ADVANCED`.
  - **Trades off directly with `INPUT_THRESH`:** Higher `Ratio` compensates for a lower, more touch-sensitive `Threshold`; low `Ratio` demands placing `Threshold` closer to the idle noise floor.
  - **Dual gate-bypass mechanism:** Either `INPUT_RATIO = 1.0` or `INPUT_THRESH = -100 dB` completely disables gating (though setting `INPUT_THRESH = -100 dB` is cleaner because it also locks out Global `Noisegate Offset`).

---

### `INPUT_RELEASE` — Label: `"Release"` (pid=2, cont `[10 .. 1000 ms]`, log taper)
- **TECHNICAL:** Logarithmic closing envelope time constant (`10.0 ms` to `1000.0 ms`) governing how fast gain reduction ramps up once the input signal drops below `INPUT_THRESH`. Notice that the Input block enforces a `10 ms` minimum floor (compared to `1 ms` in the standalone `Gate` block), helping guard against extreme audio-rate waveform modulation on low guitar fundamentals.
- **FUNCTIONAL:** Shapes the musical tail of notes as they decay into silence:
  - **`10`–`45 ms`:** Ultra-tight, abrupt shutoff tailored for staccato djent, thrash, and syncopated high-gain palm muting; watch for premature chop or light chatter if `Threshold` is also aggressive.
  - **`80`–`200 ms`:** Near-universal guitar sweet spot — silences pauses cleanly while letting chords and single-note decays breathe naturally. (For context, hardware ISP Decimator pedals operate around a nominal `~330 ms` release.)
  - **`250`–`1000 ms`:** Long, silky fade-outs suited to singing leads, blues sustain, and clean ambient chords where any sudden drop into silence would feel unnatural.
- **INTERDEPENDENCIES:**
  - **Visibility gated by `INPUT_MODE`:** Hidden/auto-managed when `INPUT_MODE = EASY`; manually tunable when `INPUT_MODE = ADVANCED`.
  - **Inverse pairing with `INPUT_ATTACK` (Cliff Chase anti-chatter rule):** Never turn both `Attack` and `Release` all the way down simultaneously, or the envelope detector will track individual low-frequency string cycles, causing audible "chatter" and amplitude modulation. As a rule of thumb, keep `Release` roughly **`10×` to `100×`** longer than `Attack` (e.g., `Attack = 1 ms` with `Release = 80–150 ms`).
  - **Interacts with `INPUT_TYPE`:** Modern firmware refinements in `INTELLIGENT` and `NOISE REDUCER` significantly reduce release-tail artifacts even at fast release settings (`20–50 ms`).

---

### `INPUT_ATTACK` — Label: `"Attack"` (pid=3, cont `[0.1 .. 100 ms]`, log taper)
- **TECHNICAL:** Logarithmic opening envelope time constant (`0.1 ms` to `100.0 ms`) determining how rapidly the gate opens once the detector signal crosses above `INPUT_THRESH`. Per Cliff Chase, Fractal defines `Attack` as the RC time constant required for the detector output to reach **63%** of its target value — meaning the gate reaches essentially full open gain at roughly **`3×` to `4×`** the dialed `Attack` value (e.g., `1.0 ms` opens nearly completely in `3–4 ms`).
- **FUNCTIONAL:** Protects pick-transient snap versus softening note onset:
  - **`0.1`–`2.0 ms` (sweet spot `0.5`–`1.5 ms`):** Standard setting for virtually all electric guitar playing — ensures the gate is fully open on the initial pick strike so crisp palm mutes, funk chucks, and fast picking retain full transient punch.
  - **`3.0`–`15.0 ms`:** Gently rounds off sharp metallic pick click on bright single-coils or aggressive plectrums; too slow for tight rhythm playing, where it starts to feel sluggish or "rubbery."
  - **`20`–`100 ms`:** Noticeably softens note attacks for smooth legato or subtle fade-in effects (note that full violin-style swells require a standalone `Gate` block in `Modern Gate` mode up to `1000 ms`, or a `Volume/Pan` block).
- **INTERDEPENDENCIES:**
  - **Visibility gated by `INPUT_MODE`:** Hidden/auto-managed when `INPUT_MODE = EASY`; manually tunable when `INPUT_MODE = ADVANCED`.
  - **Paired inversely with `INPUT_RELEASE`:** Do not set both `Attack` and `Release` to their minimums (`0.1 ms` + `10 ms`) or low-string waveforms can trigger detector chatter; pair fast `Attack` (`0.5–2 ms`) with adequately longer `Release` (`10×–100×` `Attack`).

---

### `INPUT_Z` — Label: `"Z"` (pid=4, enum, 13 options)
- **TECHNICAL:** Controls the **physical hardware variable analog input-impedance relay/switching network on FM9 Input 1** (located right at the analog 1/4" instrument jack ahead of the A/D converter). Selects either automatic grid-tracking (`AUTO:`) or one of 12 manual discrete shunt resistance / resistance-plus-capacitance combinations (`1M`, `230K`, `90K`, `70K`, `32K`, `22K`, each with or without a parallel hardware shunt capacitor `+CAP`). Because passive magnetic guitar pickups are inductive RLC networks (several henries of coil inductance in series with winding resistance and cable capacitance), lowering the resistive input load damps the pickup's high-frequency resonant peak and attenuates treble/gain, while switching in shunt capacitance (`+CAP`) shifts the resonant peak downward in frequency — recreating the true physical pickup-to-circuit interaction of unbuffered vintage pedals and tube amp inputs that digital post-EQ cannot replicate identically (especially as you roll down the guitar's volume pot!).
- **FUNCTIONAL:** Leave on **`AUTO:`** as your default so vintage fuzzes, wahs, and vibes automatically load your passive pickups authentically whenever placed first in the chain. Override manually per Channel (`A`–`D`) whenever: (a) you want authentic Fuzz Face loading (`22K` or `70K`) even when another block (such as a Wah, Compressor, or Volume block) sits before the Fuzz on the grid; (b) you want to tame ice-pick treble on a bright Strat/Tele bridge pickup (`230K` or `90K`) naturally at the hardware jack before any DSP; or (c) you want consistent `1M` clarity across every scene regardless of which pre-amp effect is engaged first.
- **INTERDEPENDENCIES:**
  - **Hardware & Source Scope:** Physically functions **ONLY on FM9 `Input 1`** when `Input 1 Source = Analog` and fed directly by a **passive** guitar/bass (no active pickups like EMGs, no external buffered pedal, and no wireless receiver between guitar and FM9, as low-impedance active output stages decouple the pickup coils from the FM9's input load). Inputs `2`, `3` (fixed `1 MΩ` balanced line inputs) and `In USB` (digital) have no variable analog impedance circuitry.
  - **Grid Order & Bypass Rule for `AUTO:`:** In `AUTO:` mode, the FM9 inspects the **very first active (non-bypassed) effect block** following `Input 1` on the grid. If a Drive (`Face Fuzz`) is first and engaged, `AUTO:` drops impedance to match it; if that Drive is bypassed, `AUTO:` jumps to the next active block (typically `1M` for an Amp block). Placing an active Compressor, Filter, or Wah *before* a Fuzz intercepts `AUTO:` so the Fuzz will not receive its intended low-Z pickup load unless you reorder the grid or override `INPUT_Z` manually on that Scene's Input Channel.
  - **Per-Channel Flexibility:** Stored independently across Input Channels `A`–`D`, making scene-by-scene analog loading switches effortless.
- **ENUM VALUES:**
  - **`AUTO:`** (ordinal 0):
    - *Technical:* Dynamically switches the Input 1 analog impedance relays to match the real-world input impedance of the first active (non-bypassed) grid block downstream of Input 1, defaulting to `1 MΩ` when feeding an Amp block or high-Z effect. On the FM9 front panel and FM9-Edit, the trailing colon is followed live by the engaged hardware load (e.g., `AUTO: 1M`, `AUTO: 22K`).
    - *Functional:* Default and recommended setting for authentic plug-and-play hardware feel — automatically loads passive pickups correctly whenever a vintage Fuzz, Wah, or Vibe sits first in the signal chain and returns to `1M` when bypassed.
  - **`1M`** (ordinal 1):
    - *Technical:* Locks Input 1 to a standard `1 MΩ` high-impedance resistive load with no added shunt capacitance, matching the classic input impedance of vintage Fender/Marshall/Vox tube amplifiers and modern high-Z buffers.
    - *Functional:* Delivers full passive-pickup brightness, maximum resonant peak, tightest low-end clarity, and zero loading loss — ideal for clean tones, modern high-gain metal, active pickups, or preventing automatic darkening when switching front-of-chain effects.
  - **`1M+CAP`** (ordinal 2):
    - *Technical:* Pairs the `1 MΩ` resistive load with an engaged parallel hardware shunt capacitor across Input 1, preserving high-impedance signal level while lowering the passive pickup's resonant peak frequency.
    - *Functional:* Mimics plugging into a `1 MΩ` tube amplifier through a longer or higher-capacitance vintage guitar cable (such as a coiled cord), subtly warming upper treble sparkle and sweetening single-coil highs without losing punch or gain.
  - **`230K`** (ordinal 3):
    - *Technical:* Engages a `230 kΩ` parallel resistive load on Input 1 without extra shunt capacitance, moderately damping passive pickup resonance and softening upper-mid/treble energy (roughly `1.8–6.3 kHz`).
    - *Functional:* Recreates the moderate pickup loading of classic mid-impedance vintage pedals (such as vintage wahs, vintage phasers, or unbuffered front-ends) and serves as an organic, natural treble tamer for overly bright Tele/Strat bridge pickups without touching an EQ block.
  - **`230K+CAP`** (ordinal 4):
    - *Technical:* Combines the `230 kΩ` resistive load with the parallel hardware shunt capacitor, simultaneously damping resonant peak amplitude and shifting peak frequency downward.
    - *Functional:* Yields a smoother, slightly darker vintage pedalboard-and-cable response than pure `230K` — great for rounding off brittle single-coil transients into bright Plexi or AC30 amp models.
  - **`90K`** (ordinal 5):
    - *Technical:* Switches Input 1 to a medium-low `90 kΩ` resistive load (no extra shunt cap), substantially damping passive pickup resonance and attenuating high-frequency bite.
    - *Functional:* Emulates classic vintage low-to-medium-Z stompboxes (such as vintage Uni-Vibe, Octavia, or classic silicon fuzz/wah topologies); thickens bright single-coils into warm, creamy, mid-focused vintage rock and psychedelic tones.
  - **`90K+CAP`** (ordinal 6):
    - *Technical:* Adds the parallel hardware shunt capacitor onto the `90 kΩ` resistive load, compounding resistive damping with capacitive resonant-peak shifting.
    - *Functional:* Produces a noticeably warmer, smokier vintage front-end with rounded pick attacks — useful when chasing dark, velvety classic-rock lead feel or heavily smoothing edgy bridge pickups.
  - **`70K`** (ordinal 7):
    - *Technical:* Sets Input 1 to a low `70 kΩ` resistive load (no extra shunt cap), visibly rolling off passive-pickup upper harmonics and slightly reducing raw input gain into the A/D stage.
    - *Functional:* Sits squarely in classic vintage fuzz/wah/vibe loading territory (frequently used to match silicon Fuzz Face / vintage pedal loading profiles), delivering chewy, compressed pickup touch-sensitivity and smooth guitar volume-knob roll-off.
  - **`70K+CAP`** (ordinal 8):
    - *Technical:* Pairs the `70 kΩ` resistive load with the hardware shunt capacitor for deeper high-frequency roll-off and lower pickup resonance.
    - *Functional:* Softens harsh treble glare even further than `70K`, creating a dark, vintage-voiced foundation for fuzz leads, woman-tone phrasing, or taming ice-pick guitars into bright amps.
  - **`32K`** (ordinal 9):
    - *Technical:* Engages a very low `32 kΩ` resistive load across Input 1 (no extra shunt cap), heavily loading passive magnetic pickup coils, strongly attenuating upper-mid/treble content (`~2–6 kHz+`), and lowering signal amplitude.
    - *Functional:* Replicates heavily loading unbuffered vintage circuits (early Tone Bender / Fuzz Face / germanium front-ends); produces a thick, dark, organic sag where rolling back the guitar volume knob noticeably reshapes both gain and treble clarity.
  - **`32K+CAP`** (ordinal 10):
    - *Technical:* Combines the very low `32 kΩ` resistive load with the parallel hardware shunt capacitor for severe passive-pickup damping and downward resonant shift.
    - *Functional:* Delivers woolly, dark, heavily softened vintage fuzz and doom/stoner front-end feel with minimal pick click or treble fizz.
  - **`22K`** (ordinal 11):
    - *Technical:* Selects the lowest resistive load in the FM9 hardware impedance ladder (`22 kΩ`, no extra shunt cap), applying maximum resistive pickup loading and treble roll-off directly at Input 1.
    - *Functional:* The signature manual setting for authentic **Germanium Fuzz Face / Pi Fuzz** pickup interaction when another block sits ahead of the Fuzz block on the grid — tames harsh, buzzy fuzz highs and unlocks genuine guitar volume-knob cleanup from saturated wool to crystalline chime.
  - **`22K+CAP`** (ordinal 12):
    - *Technical:* Combines the minimum `22 kΩ` resistive load with the parallel hardware shunt capacitor, representing the heaviest total resistive-plus-capacitive loading state available on FM9 Input 1.
    - *Functional:* Produces the darkest, thickest, most heavily damped vintage fuzz and long-coiled-cable interaction possible on the FM9 — reach for it only when `22K` still sounds too bright or aggressive with passive single-coils into vintage fuzzes.

---

### `INPUT_LEVEL` — Label: `"Level"` (pid=5, cont `[-40 .. 40 dB]`, linear taper)
- **TECHNICAL:** Linear digital output gain trim/boost (`-40.0` to `+40.0 dB`, `0.05 dB` step, default `0.0 dB`) positioned at the output of the Input block — **downstream** of the Input Noise Gate and **upstream** of the first effect/amp block on the grid. *(Note: Earlier Blocks Guide editions documented `-20` to `+20 dB`; FW 13.00 hardware catalog spans `-40` to `+40 dB`.)*
- **FUNCTIONAL:** Pure, colorless front-of-grid gain staging:
  - **`0.0 dB` (default):** Standard unity gain for normal calibrated presets (physical A/D converter headroom is set globally via `SETUP > I/O > Input 1 A/D Sensitivity / Pad`, not here).
  - **`-12` to `+12 dB`:** Practical per-scene / per-channel window for level-matching a vintage low-output Strat against a hot active-humbucker guitar so both hit the Amp block at identical drive, dialing a transparent clean pre-amp boost (`+3` to `+6 dB`) on Lead scenes, trimming a hot external preamp return on `Input 2`/`Input 3`, or balancing computer backing-track volume entering via `In USB`.
  - **Extremes (`-40 dB` / `+40 dB`):** Deep attenuation for near-muting an unused input lane, or heavy rescue gain for unusually weak external audio signals on Inputs 2/3.
- **INTERDEPENDENCIES:**
  - **Post-Gate Placement:** Because `INPUT_LEVEL` occurs *after* the Input Noise Gate, changing `Level` does **not** alter how the Input Gate's `Threshold` triggers — however, boosting `Level` DOES amplify any residual noise passing through an open gate and directly increases the drive hitting downstream Compressor, Drive, and Amp blocks.
  - **Independent of Gate Bypass:** Remains fully active even when the Input Gate is turned off (`INPUT_THRESH = -100 dB` or `INPUT_RATIO = 1.0`).
  - **Per-Channel Utility:** Independent across Channels `A`–`D` for seamless scene-level gain shifts.

---

### `INPUT_TYPE` — Label: `"Gate Type"` (pid=7, enum, 3 options)
- **TECHNICAL:** Selects which of the three FW 13.00 noise-suppression DSP algorithms runs in the Input block's built-in noise gate (`CLASSIC`, `INTELLIGENT`, or `NOISE REDUCER`).
- **FUNCTIONAL:** Choose `INTELLIGENT` as the modern all-around standard for high-gain and live stages with EMI/hum; choose `NOISE REDUCER` for maximum transient and decay transparency on clean, blues, and edge-of-breakup single-coil rigs; choose `CLASSIC` for textbook wideband analog-style downward expansion on clean/low-noise humbuckers or line returns.
- **INTERDEPENDENCIES:** Both `INTELLIGENT` and `NOISE REDUCER` depend on `SETUP > Global Settings > AC Line Frequency` (`50 Hz` or `60 Hz`) for precision AC mains hum/EMI filtering, whereas `CLASSIC` ignores line frequency. All three share `INPUT_THRESH`, `INPUT_RATIO`, `INPUT_ATTACK`, `INPUT_RELEASE`, and `INPUT_MODE`, though optimal `Threshold` often sits a few dB lower (more forgiving) on `INTELLIGENT`/`NOISE REDUCER` than on `CLASSIC` under heavy EMI.
- **ENUM VALUES:**
  - **`CLASSIC`** (ordinal 0):
    - *Technical:* Traditional wideband downward expander responding purely to broadband signal amplitude relative to `Threshold`, `Ratio`, `Attack`, and `Release`, with no frequency-selective EMI filtering.
    - *Functional:* Predictable, classic stompbox-style noise gating with zero spectral filtering; best for low-noise humbuckers, line-level FX returns (`Input 2`/`3`), or players wanting plain wideband expansion.
  - **`INTELLIGENT`** (ordinal 1):
    - *Technical:* Fractal's frequency-conscious downward expander combining smart pitch/harmonic tracking with precision AC-line-frequency EMI filtering (`50 Hz`/`60 Hz` from Global Settings) to separate instrument energy from hum and buzz.
    - *Functional:* Tightest, most chatter-free all-around gate — clamps noisy single-coils and screaming high-gain metal presets decisively while allowing a lower, more musical `Threshold` than `CLASSIC`.
  - **`NOISE REDUCER`** (ordinal 2):
    - *Technical:* Transparent single-ended-style dynamic noise-filtering algorithm using AC-line-aware EMI rejection (`50 Hz`/`60 Hz`) and gentle frequency-selective downward hiss/hum suppression rather than abrupt broadband clamping.
    - *Functional:* Least intrusive, most natural-feeling option — preserves subtle pick attacks, ghost notes, volume-knob cleanups, and fading sustain for clean, blues, classic rock, and single-coil players (trading a hair of dead-silent high-gain clamping compared to `INTELLIGENT`).

---

### `INPUT_MODE` — Label: `"Mode"` (pid=9, enum, 2 options)
- **TECHNICAL:** Two-state control-surface complexity selector (introduced in FM9 FW 4.00 / Axe-Fx III FW 21.02) switching the Input Noise Gate between `EASY` (streamlined UI hiding granular envelope/slope controls and managing them internally) and `ADVANCED` (exposing full direct control over `INPUT_RATIO`, `INPUT_ATTACK`, and `INPUT_RELEASE`).
- **FUNCTIONAL:** Stay in `EASY` mode for rapid, foolproof setup when you just want to select `Gate Type` and sweep `Threshold` just above idle noise without risking detector chatter from mismatched Attack/Release times. Switch to `ADVANCED` mode whenever you need custom ballistics — such as djent-tight high `Ratio` + fast `Release`, gentle blues `1.8:1` expansion, or disabling gating via `Ratio = 1.0`.
- **INTERDEPENDENCIES:** Directly gates UI visibility and manual editing of `INPUT_RATIO`, `INPUT_ATTACK`, and `INPUT_RELEASE` on the FM9 front panel and FM9-Edit. `INPUT_THRESH`, `INPUT_TYPE`, `INPUT_LEVEL`, and `INPUT_Z` (on Input 1) remain accessible in both modes.
- **ENUM VALUES:**
  - **`EASY`** (ordinal 0):
    - *Technical:* Streamlined operating mode that hides `Ratio`, `Attack`, and `Release` from the standard view and applies Fractal's pre-balanced internal envelope/ratio behavior while keeping `Threshold` and `Gate Type` primary.
    - *Functional:* Fastest, safest everyday workflow — dial `Threshold` just above idle hum and play with zero risk of mis-setting `Attack`/`Release` into chatter.
  - **`ADVANCED`** (ordinal 1):
    - *Technical:* Full-access operating mode exposing direct manual control over `INPUT_RATIO` (`1`–`20`), `INPUT_ATTACK` (`0.1`–`100 ms`), and `INPUT_RELEASE` (`10`–`1000 ms`) alongside `Threshold` and `Gate Type`.
    - *Functional:* Essential for high-gain metal precision (high Ratio, ultra-fast Attack, tight Release), whisper-gentle studio downward expansion (low Ratio, long Release), and advanced troubleshooting.

---

## 4. Interactions Summary

1. **Disabling the Input Gate Completely (`INPUT_THRESH = -100 dB` vs. `INPUT_RATIO = 1.0`):** Both settings completely eliminate gating attenuation. However, **`INPUT_THRESH = -100 dB` (Off)** is preferred because Fractal's global **`Noisegate Offset`** (`SETUP > Global Settings`) explicitly ignores presets whose `Threshold` is set to `-100 dB` (Off), keeping intentionally un-gated clean/jazz/ambient presets undisturbed when you adjust global offset at a noisy gig.
2. **`INPUT_THRESH` ↔ `INPUT_RATIO` Trade-off:** Higher `Ratio` (`8`–`20`) lets you run a lower (more negative), more touch-sensitive `Threshold` without chatter; lower `Ratio` (`1.5`–`2.5`) preserves softer fade-outs but requires setting `Threshold` closer to the actual idle noise floor.
3. **`INPUT_ATTACK` ↔ `INPUT_RELEASE` Anti-Chatter Law:** Never minimize both `Attack` (`0.1 ms`) and `Release` (`10 ms`) simultaneously — doing so lets the detector track individual low-string cycles and chatter/modulate the signal. Follow Cliff Chase's guideline: keep `Release` roughly **`10×–100×`** `Attack`.
4. **`INPUT_MODE` Gating Envelope Controls:** `EASY` simplifies the gate to `Threshold` + `Gate Type`; switch to `ADVANCED` to unlock manual `Ratio`, `Attack`, and `Release` sculpting.
5. **`INPUT_TYPE` ↔ Global `AC Line Frequency`:** `INTELLIGENT` and `NOISE REDUCER` depend directly on `SETUP > Global Settings > AC Line Frequency` (`60 Hz` North America, `50 Hz` Europe/UK/Australia) to lock onto mains hum and EMI harmonics; `CLASSIC` is pure wideband amplitude expansion and ignores line frequency.
6. **`INPUT_Z = AUTO:` ↔ First Active Grid Block & Hardware Boundaries:** Physically operates **only on FM9 `Input 1`** (Analog source, passive guitar/bass with no external buffer/wireless upstream). `AUTO:` tracks the **very first non-bypassed effect block** after `Input 1` — placing an active Compressor, Wah, or Volume block before a Fuzz Face intercepts `AUTO:` loading unless you move the Fuzz first or set a fixed impedance (`22K` / `70K`) manually on that Scene's Input Channel.
7. **`INPUT_LEVEL` Post-Gate Gain Staging:** Sits *after* the Input Gate, so adjusting `INPUT_LEVEL` never changes `Threshold` detection, continues working even when the gate is off, and scales the exact signal strength hitting downstream Drive/Compressor/Amp blocks (ideal for per-channel guitar level-matching or clean amp boosting).
8. **Two-Stage High-Gain Gating (`INPUT` + Standalone `GATE`):** Use `Input 1` (`INTELLIGENT`) lightly to stop pickup hum/buzz from entering high-gain amps, and add a standalone `Gate` block *after* the Amp block (optionally sidechained to `Input 1` for ISP Decimator behavior) to silence amp preamp hiss without choking input gain.

---

## 5. Recipes

### Recipe 1: Transparent Clean / Edge-of-Breakup Gate
```text
Gate Type = NOISE REDUCER
Mode = ADVANCED
Threshold = -62 dB
Ratio = 1.8
Attack = 1.5 ms
Release = 220 ms
Z = 1M
Level = 0.0 dB
```
- **Why it works:** `NOISE REDUCER` with a very gentle `1.8` (`1.8:1`) downward-expansion slope and smooth `220 ms` release quietly pushes idle pickup noise down during rests without clipping soft fingerpicking, volume-knob roll-offs, or fading chord tails. Keeping `Z = 1M` preserves full passive-pickup chime and sparkle.

### Recipe 2: Tight High-Gain Djent / Modern Metal Intelligent Gate
```text
Gate Type = INTELLIGENT
Mode = ADVANCED
Threshold = -48 dB
Ratio = 12.0
Attack = 0.8 ms
Release = 35 ms
Z = 1M
Level = 0.0 dB
(Optional 2nd stage: Post-Amp Gate block, Modern Expander, Sidechain Source = INPUT 1)
```
- **Why it works:** `INTELLIGENT` locks onto EMI while a fast `0.8 ms` attack (fully open in `~3 ms`) keeps palm-muted pick clicks razor-sharp and `Ratio = 12.0` + `Release = 35 ms` clamps staccato pauses dead silent without hitting detector chatter (maintaining a >40× Release-to-Attack ratio). Tune `Threshold` slightly up or down (`-52` to `-44 dB`) to match your bridge humbucker's exact noise floor.

### Recipe 3: Single-Coil Hum Tamer with Noise Reducer (Live Stage Rig)
```text
Gate Type = NOISE REDUCER
Mode = ADVANCED
Threshold = -52 dB
Ratio = 2.5
Attack = 1.0 ms
Release = 180 ms
Z = 230K (or 1M for maximum Strat chime)
Level = 0.0 dB
Global Setup: AC Line Frequency = 60 Hz (North America) or 50 Hz (EU/UK/AU)
```
- **Why it works:** Matching global `AC Line Frequency` lets `NOISE REDUCER` selectively target 50/60 Hz mains hum and fluorescent-light buzz so a moderate `-52 dB` threshold silences noisy Strat/Tele single-coils while preserving expressive blues touch-sensitivity. Optionally stepping `Z` to `230K` takes the harsh ice-pick edge off a bright bridge single-coil naturally at the analog jack.

### Recipe 4: Vintage Fuzz Face Pickup Loading via Input Impedance
```text
Z = AUTO: (with Drive block [Face Fuzz] as 1st active block after Input 1)
  — OR manual Z = 22K (or 22K+CAP) on Channel B if a Wah/Comp precedes the Fuzz
Gate Type = NOISE REDUCER
Mode = EASY
Threshold = -68 dB (or -100 dB Off for pure volume-knob cleanup)
Level = 0.0 dB
```
- **Why it works:** Dropping Input 1's physical analog hardware load to `22K` (either automatically via `AUTO:` or locked manually per scene) recreates the unbuffered electrical loading of a real germanium Fuzz Face on passive guitar pickups, rolling off fizzy treble and unlocking authentic guitar volume-knob cleanup from thick fuzz to glassy chime. Setting `Threshold` very low or `-100 dB` (Off) prevents the gate from choking quiet rolled-back clean chords.

### Recipe 5: Acoustic / Jazz / Ambient Sustain Gate-Off Setup
```text
Gate Type = NOISE REDUCER
Mode = EASY
Threshold = -100 dB
Z = 1M
Level = 0.0 dB
```
- **Why it works:** Setting `Threshold = -100 dB` (Off) completely disengages the Input Gate and immunizes the preset against the global `Noisegate Offset`, guaranteeing that whisper-quiet acoustic fingerstyle, jazz comping, guitar volume swells, and long ambient sustain tails decay naturally into zero without ever being clipped.

### Recipe 6: Dual-Guitar Scene Level-Matching & Clean Pre-Amp Boost (Channels A vs. B)
```text
Channel A (Hot Humbucker Rhythm):
  Gate Type = INTELLIGENT, Mode = EASY, Threshold = -50 dB, Z = 1M, Level = 0.0 dB
Channel B (Vintage Single-Coil / Lead Boost):
  Gate Type = NOISE REDUCER, Mode = ADVANCED, Threshold = -54 dB, Ratio = 2.2,
  Attack = 1.0 ms, Release = 180 ms, Z = 230K, Level = +4.5 dB
```
- **Why it works:** Because `INPUT_LEVEL` sits after the Input Noise Gate and every Input block supports four independent Channels (`A`–`D`), switching from Channel A to Channel B boosts a lower-output single-coil guitar by `+4.5 dB` into downstream Drive and Amp blocks without perturbing the Input Gate's detector threshold, while simultaneously switching from tight `INTELLIGENT` gating to transparent `NOISE REDUCER` and warming treble via `230K` analog loading.

---

## 6. Source Discrepancies

1. **`INPUT_RATIO` Catalog Units (`units="ms"`):** The authoritative FW 13.00 catalog (`fm9_fw13_unified_catalog.json` and `_skeletons/Input.xml`) emits `unit="ms"` for `INPUT_RATIO` (`min="1"`, `max="20"`). Physically and musically — and in the Fractal Audio Blocks Guide / FM9 UI — `Ratio` is a **dimensionless downward-expansion ratio** (`1.0:1` to `20.0:1`). The XML attribute is preserved byte-identical per schema lock while prose clarifies its true unitless meaning.
2. **`INPUT_LEVEL` Range Expansion (`-40 .. +40 dB` vs. `-20 .. +20 dB`):** Earlier Fractal Audio Blocks Guide revisions describe Input `Output Level` as spanning `-20` to `+20 dB`; the authoritative FW 13.00 FM9 binary catalog spans `-40.0` to `+40.0 dB` (`0.05 dB` step).
3. **`INPUT_Z` (`AUTO:`) Trailing Colon & Hardware Scope:** The catalog enum painted string `"AUTO:"` reflects the live FM9 UI prefix that appends the currently engaged impedance (e.g., `AUTO: 1M`, `AUTO: 22K`). Furthermore, physical variable analog input impedance hardware exists **only on `Input 1`** of the FM9 and Axe-Fx III (not on FM9 Inputs 2, 3, or `In USB`, and not on the FM3, whose instrument input is fixed at `1 MΩ`).
4. **Four `INPUT` Instances on FM9 vs. Axe-Fx III:** The FM9 FW 13.00 catalog defines `maxInstances = 4` (`effectIds 37–40`). Unlike the Axe-Fx III (which has four physical analog inputs plus a separate In USB block), the FM9 hardware provides **three physical analog inputs** (`Input 1` mono TS instrument, `Input 2` stereo balanced TRS, `Input 3` stereo balanced TRS) and maps the fourth `INPUT` block instance to **USB audio (`In USB`)**.
5. **Post-2023 Firmware Additions (`INPUT_MODE`, `NOISE REDUCER` Refinements):** Earlier Blocks Guide editions predate the `Mode` (`EASY` / `ADVANCED`) toggle and subsequent firmware optimizations to `INTELLIGENT` and `NOISE REDUCER` release-phase tracking introduced in FM9 FW 4.00+ / Axe-Fx III FW 21.02–24.xx.
6. **Exact `+CAP` Capacitance Value:** Fractal Audio documentation describes `+CAP` as engaging a parallel hardware shunt capacitor in the Input 1 analog impedance circuit to model vintage pedal/cable capacitive loading, without publishing an official nominal picofarad/nanofarad specification; accordingly, no speculative capacitance value is fabricated here.
7. **Legacy Axe-Fx II Threshold Calibration Offset:** Legacy Axe-Fx II / AX8 noise-gate threshold recipes sit roughly `20 dB` lower (more negative) than FM9 / Axe-Fx III calibration (`-65 dB` legacy ≈ `-45 dB` on FM9).

---

## 7. Sources

### Tier 1 — Official Fractal Audio Documentation & Wiki
- [Fractal Audio Wiki — Input block](https://wiki.fractalaudio.com/wiki/index.php?title=Input_block)
- [Fractal Audio Wiki — Noise gate](https://wiki.fractalaudio.com/wiki/index.php?title=Noise_gate)
- [Fractal Audio Wiki — Input impedance](https://wiki.fractalaudio.com/wiki/index.php?title=Input_impedance)
- [Fractal Audio Wiki — Firmware release notes FM9](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9)
- [Fractal Audio Blocks Guide (Official PDF)](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf)
- [Fractal Audio FM9 Owner's Manual (Official PDF)](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf)

### Tier 2 — Fractal Audio Forum & Community Technical Threads
- [Fractal Audio Forum — Input gate or gate block?](https://forum.fractalaudio.com/threads/input-gate-or-gate-block.168659/)
- [Fractal Audio Forum — Input Gate and Gate/Expander Block (Yek)](https://forum.fractalaudio.com/threads/input-gate-and-gate-expander-block.77736/)
- [Fractal Audio Forum — Noise gate at input vs sidechain to input](https://forum.fractalaudio.com/threads/noise-gate-at-input-vs-sidechain-to-input.157924/)
- [Fractal Audio Forum — How do you use the Gate/Expander Block?](https://forum.fractalaudio.com/threads/how-do-you-use-the-gate-expander-block.199887/)
- [Fractal Audio Forum — High-gain and djent noise gate settings](https://forum.fractalaudio.com/threads/need-inputs-on-my-noise-gate-settings-for-high-gain-presets.66057/)

### Tier 3 — General Audio / Circuit Engineering References
- [Sound On Sound — Production Techniques Using Gates & Expanders](https://www.soundonsound.com/techniques/production-techniques-using-gates-expanders)
