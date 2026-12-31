# FM9 Block Dossier: Amp — Preamp, Tone Stack, Boost, Bright & Triode Clipping (`AMP`, split `preamp`) — Firmware 13.00

- **Block Family:** `AMP` (`Amp`, Grid Label: `Amp`, internal DSP prefix `DISTORT_*`)
- **Hardware / Firmware:** Fractal Audio FM9, Firmware `13.00` (Cygnus X-3 amp modeling engine)
- **Max Instances:** `2` (`Amp 1`, `Amp 2`), 4 Channels each (`A`–`D`)
- **Component Scope:** Preamp input conditioning, gain staging, tone stacks, bright circuits, integrated input boosts, Jose-style diode saturation, triode waveshaping/bias excursion, cathode follower dynamics, plate suppressor diodes, input dynamics, output-comp clarity detector, and integrated amp bias tremolo (`48` authoritative FW 13.00 controls). *(Power amp, NFB/NFB Comp, power supply, transformer, and speaker impedance controls are documented in `Amp-PowerAmp-Speaker-Supply.md`; Input EQ, Output Graphic EQ, Output Compression, and I/O are documented in `Amp-EQ-Dynamics-Output.md`.)*

---

## 1. Overview

The **Preamp, Tone Stack, Boost, Bright & Triode Clipping** subsystem of the FM9 **Amp** block (`AMP`, split `preamp`) models the entire front-end and voltage-amplification architecture of 336 classic, boutique, modern high-gain, and Fractal-original guitar amplifiers. Rather than approximating tube distortion with static curves, Fractal's Cygnus-generation modeling simulates component-level vacuum tube physics: input coupling filters, switchable pedal-curve clean boosts (`DISTORT_BOOST` / `DISTORT_BOOSTTYPE` / `DISTORT_BOOSTLVL`), pre-distortion tilt EQ (`DISTORT_DEFINITION`) and input dynamics (`DISTORT_INDYNAMICS`), frequency-dependent bright capacitors wired physically across the gain potentiometer (`DISTORT_BRIGHT` / `DISTORT_BRIGHTCAP`), interactive dual-channel or jumped-input mixing topologies (`DISTORT_DRIVETYPE` / `DISTORT_DRIVE` / `DISTORT_DRIVE2`), multi-stage triode nonlinearities with dynamic grid-conduction bias excursion (`DISTORT_PRETUBETYPE`, `DISTORT_OFFSET1`/`2`, `DISTORT_HARDNESS2`, `DISTORT_TRIODE1RATIO`, `DISTORT_TRIODE2*`, `DISTORT_CLIPTYPE2`), Jose Arredondo-style zener diode clipping (`DISTORT_SATSWITCH` / `DISTORT_SATDRIVE`), relocatable passive or active tone stacks (`DISTORT_TONETYPE`, `DISTORT_TONELOC`, `DISTORT_TONEFREQ`, `DISTORT_BASS`/`MID`/`TREBLE`, `DISTORT_FAT`), cathode-follower compression and grid clipping (`DISTORT_CF*`, `DISTORT_CB*`, `DISTORT_PRECOMPTYPE`), and post-preamp high-frequency shaping (`DISTORT_HICUT`, `DISTORT_HITREBLE`, `DISTORT_PREPRESENCE`).

### Internal Preamp Signal Flow

```text
Input ──► Input Dynamics (DISTORT_INDYNAMICS)
      ──► Input Trim (DISTORT_TRIM: 0.1..10x / ±20 dB)
      ──► Input Boost (DISTORT_BOOST, BOOSTTYPE [15 EQ curves], BOOSTLVL [0..24 dB])
      ──► Definition Tilt EQ (DISTORT_DEFINITION, ~1 kHz pivot)
      ──► Preamp Low Cut HPF (DISTORT_HPFREQ) + Cut Switch (DISTORT_CUT)
      ──► [Tone Stack if TONELOC = PRE]
      ──► Input Drive / Dual / Jumped Pot + Bright Cap (DRIVE, DRIVE2, DRIVETYPE, BRIGHT, BRIGHTCAP)
      ──► Cascaded Preamp Triode Stages [PRETUBETYPE]
             ├─ Stage 1 / Penultimate Triode (OFFSET1, TRIODE1RATIO)
             ├─ [Tone Stack if TONELOC = PRE-MID or MID]
             ├─ Interstage Bandwidth Filters (WSHPF, WSLPF)
             └─ Final Triode Stage (OFFSET2, HARDNESS2, CLIPTYPE2, TRIODE2RATIO,
                                    TRIODE2EXTIME, TRIODE2RECTIME)
      ──► Saturation Mod Stage (SATSWITCH: OFF / ON / ON (IDEAL), SATDRIVE)
      ──► Cathode Follower Stage (CFCLIP, CFTHRESH, CFGRID, CFHARDNESS,
                                  CBRATIO, CBTIME, PRECOMPTYPE)
      ──► [Tone Stack if TONELOC = POST]  ◄── TONETYPE (138), TONEFREQ, FAT, BASS/MID/TREBLE
      ──► Preamp Output Shaping: High Cut (HICUT), Bright/Hi-Treble Shelf (HITREBLE),
                                 Preamp Presence (PREPRESENCE)
      ──► [Power Amp Section] (incl. Plate Suppressor Diodes PLATEDIODE,
                               Bias Tremolo TREMFREQ/TREMDEPTH,
                               and Tone Stack if TONELOC = END)
      ──► [Output Comp Detector Sidechain Weighting: CLARITY]
```

### Core Circuit Interactions Every FM9 Engineer Must Know

1. **Pre-Distortion vs. Post-Distortion Tone Stacks (`TONELOC` & `TONETYPE`):**
   - **Pre-distortion passive stacks** (*Fender Blackface/Silverface*, *Mesa/Boogie Mark IIC+/IV/V*, *Dumble*): The Bass, Mid, and Treble network sits *ahead* of the primary overdrive stages (`PRE` or `PRE-MID`). Turning `Bass` up feeds massive low-frequency energy into the clipping triodes, creating flubby compression and blocking distortion; keeping `Bass` very low (`0.5–2.5`) and `Treble` high (`7.0–8.5`) on Mesa Mark Lead models yields tight, cutting distortion, while the post-preamp Graphic EQ restores low-end weight.
   - **Post-distortion passive stacks** (*Marshall Plexi/JCM800*, *Soldano SLO-100*, *Friedman BE/HBE*, *Dual Rectifier*): The tone stack sits *after* the preamp gain stages (`POST`), usually buffered by a cathode follower. Here, `Bass`, `Mid`, and `Treble` shape already-formed harmonic distortion without radically changing clipping tightness — though cranking `Bass` on vintage Plexis still overloads downstream phase-inverter/power-tube headroom.
2. **Bright Switch & Bright Cap Tapering (`BRIGHT`, `BRIGHTCAP`, `DRIVE`):**
   - A physical bright capacitor bridges the input-to-wiper lugs of the `Drive` potentiometer. At low `Drive` (`1.5–4.0`), resistance between input and wiper is high, so treble bypasses freely around the pot for dramatic sparkle and upper-mid bite. As `Drive` rises toward `10.0`, the wiper approaches zero resistance to the input and effectively shorts the bright cap out — so `Bright Cap` influence tapers smoothly to zero at `Drive = 10`.
3. **Input Trim vs. Input Boost vs. Saturation Switch (`TRIM`, `BOOST*`, `SAT*`):**
   - `Trim` (`0.1..10`) cleanly scales input level (±20 dB) with zero EQ shift and *without* altering how `Drive` interacts with the `Bright Cap` — ideal for matching single-coils vs. active humbuckers or mimicking a V1 tube gain swap (12AY7 vs. high-gain 12AX7).
   - `Boost` (`BOOSTTYPE` + `BOOSTLVL`) places a zero-CPU pedal-EQ clean boost (like a TS808, SD-1, Fortin Grind, or JP-2C Shred with Drive=0, Level=up) before V1 to tighten bass and sculpt midrange attack *before* clipping.
   - `Saturation Switch` inserts a Jose Arredondo-style zener-diode clipping stage *between* the preamp and tone stack — `ON` models authentic diode insertion-loss volume drop, while `ON (IDEAL)` delivers the same dense harmonic compression without the volume drop.
4. **Low-End Tightening Toolkit (`CUT`, `HPFREQ`, `WSHPF`, `FAT`, `DEFINITION`):**
   - `Cut` (quick binary pre-distortion low-cut), `Low Cut Freq` (`10..1000 Hz` continuous input HPF), `Wshpf` (`2..2000 Hz` interstage HPF), and positive `Definition` (pre-amp tilt EQ) strip muddy sub-bass *before* clipping; `Fat` shifts the tone stack's center frequency downward to thicken mids for thin guitars or solos.
5. **Cathode Follower & Triode Dynamics (`CF*`, `CB*`, `PRECOMPTYPE`, `TRIODE*`):**
   - In cathode-follower amps (Marshall, Soldano, Friedman, Rectifier), driving the buffer hard causes grid conduction and dynamic compression (`Cfclip`, `Cfthresh`, `Cbratio`, `Cbtime`, `Cfhardness`, `Cfgrid`, `Precomptype`), imparting chewy sustain and rounded attack. Meanwhile, `Triode1ratio` and `Triode2ratio` + `Triode2extime` / `Triode2rectime` govern dynamic grid-conduction bias shift inside the final preamp triodes.

---

## 2. Sub-types & Architectural Families (`DISTORT_TYPE` & `DISTORT_TONETYPE`)

Because `DISTORT_TYPE` spans **336** modeled amplifiers and `DISTORT_TONETYPE` spans **138** modeled tone stacks in FM9 FW 13.00, both are documented at the parameter level (no bloated per-value XML slots). Engineers dialing the preamp should group models into six major circuit families:

1. **American Tweed & Blackface/Silverface Fender (`59 Bassguy`, `Deluxe Tweed`, `Deluxe Verb`, `Double Verb`, `Vibrato Verb`, `JR Blues`):** Pre-distortion passive tone stacks (except Tweed `59 Bassguy` which is post-stage cathode-follower-driven and `5E3 Deluxe Tweed` which uses a single Tone control mapped to `Treble` plus interactive dual volumes). Low-to-moderate preamp gain, glassy `Bright Cap` chime (`47–120 pF`), and rich power-tube breakup + `Bias Tremolo`.
2. **British Class-A Vox / Matchless (`Class-A 15W/30W`, `Top Boost`, `Brilliant`, `Matchbox D-30`):** High-chime EL84 architectures with either minimal tone shaping (relying on power-amp `Hi Cut`) or interactive Top Boost cathode-follower stacks (`TOP BOOST` tonetype) and optional pentode `EF86` preamp character.
3. **Classic British Plexi, Hiwatt & Hot-Rodded Marshall (`Brit JM45`, `Plexi 50W/100W`, `1987X`, `Brit 800`, `Brit JVM`, `Hipower`):** Post-distortion cathode-follower-driven passive tone stacks (`PLEXI`, `HI POWER`), large bright caps (`470–5000 pF`), massive `Jumped` dual-channel interaction (`JUMPED PLEXI`, `JUMPED HIWATT`), and strong cathode-follower compression (`CF*`) + optional Jose `Saturation Switch`.
4. **Cascading Pre-Distortion American High-Gain (`USA MK IIC+`, `USA MK IV`, `USA MK V`, `USA Pre`, `ODS-100`):** Pre-distortion Fender-derived TMB tone stacks (`USA NORMAL`, `USA FAT`, `SKYLINE`) feeding cascaded dual-gain stages (`Drive` + `Overdrive`). `Treble` dominates gain and feel; `Bass` must be kept low (`0.5–2.5`) to stay tight, paired with the Amp block's post-preamp Graphic EQ or `JP IIC+ SHRED` boost.
5. **Modern Cascaded Post-Stack High-Gain (`Recto2`, `Solo 100`, `PVH 6160`, `5153`, `Euro`, `Friedman BE/HBE`, `Revv`, `Herbie`):** 3–5 cascaded 12AX7 stages (often including a cold-clipper asymmetric stage modeled via `Offset 2` and `Triode2*` parameters) driving a post-distortion tone stack. Thrives on pre-distortion low-end tightening (`T808`, `SUPER OD`, `GRINDER`, `Low Cut Freq = 80–160 Hz`, `Precomptype = IDEAL`).
6. **Boutique & Fractal Originals (`Wrecker`, `CarolAnn`, `FAS Stealth Blue`, `Supro Black Magick`):** Purpose-built circuits showcasing specialized features such as Trainwreck `Plate Suppressor Diodes` (`DISTORT_PLATEDIODE = ON`) and custom idealized Fractal gain staging.

---

## 3. Parameters

All **48** authoritative FW 13.00 parameters from `Amp-Preamp-ToneStack-brief.md` are documented below in exact catalog order, tagged with their exact `SYMBOL`, `pid`, catalog `Label`, range/units, and taper. Where the FM9 hardware UI / Blocks Guide uses an alternate display name, both are explicitly cross-referenced.

---

### `DISTORT_TYPE` — Label: `"Type"` (pid=10, enum, 336 options, parameter-level doc only)
- **TECHNICAL:** Master circuit-model selector spanning 336 component-modeled amplifiers in FM9 FW 13.00 (ordinals `0`–`335`, from `59 Bassguy Bright` through `Brit JVM Crunch Red`). Selecting a model loads its complete virtual schematic: preamp stage count, `Drivetype`, `Tonetype`, `Toneloc`, `Tonefreq`, `Bright`/`Bright Cap`, `Pretubetype`, `Offset 1`/`2`, `Hardness 2`, `Triode1/2` dynamics, `CF*` cathode follower parameters, `Platediode`, power amp model, and default speaker impedance curve.
- **FUNCTIONAL:** Always select `Type` first before dialing tone or advanced parameters. Choose across classic American cleans (`Deluxe Verb Vibrato`, `Double Verb Vibrato`), British chime (`Class-A 30W TB`, `Hipower Brilliant`), classic crunch (`Plexi 50W High 1`, `Brit 800 2204 High`, `59 Bassguy Bright`), pre-stack tight leads (`USA MK IIC+ Bright`, `USA MK IV Lead`), or modern post-stack high-gain (`Recto2 Red Modern`, `PVH 6160`, `5153`, `Brit JVM Crunch Red`, `FAS Stealth Blue`). Use Channels A–D to host up to four distinct amp models per Amp block instance (and up to two Amp blocks simultaneously on the FM9).
- **INTERDEPENDENCIES:** Switching `Type` resets all model-specific preamp, tone stack, cathode follower, power amp, and default cabinet-resonance parameters to the newly selected amp's factory blueprint. Also governs which controls are exposed on the FM9 `Authentic` view vs. always-visible `Ideal` view, and whether `Overdrive` (`DISTORT_DRIVE2`) is active via `Drivetype`.

### `DISTORT_DRIVE` — Label: `"Drive"` (pid=11, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Primary preamp input gain potentiometer (`0.00` to `10.00`, UI: `Input Drive` on the Ideal page; maps to authentic front-panel gain/volume labels such as `Volume`, `Gain`, `Treble Drive`, or `Normal Drive` depending on `Type`). Sets the signal amplitude driving the initial preamp triode stages.
- **FUNCTIONAL:** Determines core preamp headroom and saturation. Low values (`1.0–3.5`) yield glassy cleans and touch-sensitive breakup on vintage amps; mid values (`4.0–6.5`) hit classic crunch and articulate rhythm bark; high values (`7.0–9.5`) drive cascading stages into thick, compressed sustain. Avoid maxing `Drive` unnecessarily on high-gain models — pairing moderate `Drive` (`4.5–6.5`) with `Boost = ON` (`T808`/`SUPER OD`/`GRINDER`) delivers far tighter attack and better chord definition.
- **INTERDEPENDENCIES:** Directly linked to `Bright` (`DISTORT_BRIGHT`) and `Bright Cap` (`DISTORT_BRIGHTCAP`): the bright capacitor sits across the `Drive` pot wiper, producing maximum treble bypass at low `Drive` and tapering to zero effect at `Drive = 10.0`. Interacts with `Overdrive` (`DISTORT_DRIVE2`) according to `Drivetype` (`DUAL`, `JUMPED *`, `TWEED`). To adjust overall input gain *without* altering Bright Cap frequency taper, use `Trim` (`DISTORT_TRIM`) instead.

### `DISTORT_BASS` — Label: `"Bass"` (pid=12, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Low-frequency control (`0.00` to `10.00`) of the active tone stack defined by `Tonetype` (`DISTORT_TONETYPE`) at the circuit point defined by `Toneloc` (`DISTORT_TONELOC`). In passive FMV stacks, it governs low-frequency attenuation relative to the treble branch; when `Tonetype = ACTIVE`, it provides independent ±12 dB active bass boost/cut centered flat at `5.00`.
- **FUNCTIONAL:** On **pre-distortion** high-gain amps (Mesa Mark IIC+/IV/V, Dumble ODS), keep `Bass` very low (`0.5–2.5`) so bass energy does not choke and mud out the clipping triodes, then restore weight downstream with the Amp block's Output Graphic EQ. On vintage Plexis, low settings (`1.5–3.5`) prevent phase-inverter flub. On clean Blackface/Twin or post-distortion modern amps (`Brit 800`, `Recto`, `PVH 6160`), `3.5–6.5` delivers punchy full-bodied lows.
- **INTERDEPENDENCIES:** Strongly interactive with `Treble` and `Mid` in passive stacks — cranking `Treble` above `7.5` markedly reduces `Bass` authority. Scaling `Tonefreq` or engaging `Fat` shifts the crossover region affected by `Bass`. For tightening flubby distortion *before* the tone stack on post-stack amps, use `Low Cut Freq` (`DISTORT_HPFREQ`) or `Cut` (`DISTORT_CUT`) rather than zeroing `Bass`.

### `DISTORT_MID` — Label: `"Mid"` (pid=13, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Midrange control (`0.00` to `10.00`) of the selected tone stack (`Tonetype`). In passive Fender/Marshall/Vox (FMV) circuits, `Mid` is a variable resistance between the bass/mid junction and ground that controls the depth of the inherent passive midrange notch (centered near `Tonefreq`). On amps physically lacking a Mid knob (e.g., Fender Deluxe Reverb, Vox AC30), the FM9 defaults `Mid` to the authentic fixed-resistor value while leaving it editable on the Ideal page.
- **FUNCTIONAL:** Controls guitar projection, body, and mix authority. Lower values (`2.0–4.0`) scoop the mids for classic Blackface sparkle or thrash-metal chug; moderate-to-high values (`5.0–8.0`) flatten the notch, increase perceived preamp gain, and let rock crunch and singing leads cut effortlessly through drums and cymbals.
- **INTERDEPENDENCIES:** Interacts closely with `Tonefreq` (sets the notch center frequency), `Fat` (shifts the notch downward to add warm lower-mid body), and `Treble`/`Bass` (in passive stacks, turning all three to `0` produces near-silence on Fender/Marshall topologies). When `Tonetype = ACTIVE`, `Mid` acts independently with flat response at `5.00`.

### `DISTORT_TREBLE` — Label: `"Treble"` (pid=14, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** High-frequency control (`0.00` to `10.00`) of the selected tone stack (`Tonetype`). In classic passive FMV tone stacks, the `Treble` potentiometer functions as a pan/blend wiper between the high-pass treble capacitor leg and the low-pass bass/mid network, making it the primary gain-and-balance pivot of the entire stack. On single-tone Tweed circuits (e.g., `Deluxe Tweed`), `Treble` maps to the amp's sole `Tone` knob.
- **FUNCTIONAL:** Sets pick articulation, top-end sheen, and overall tonal balance. On pre-distortion Mesa Mark and Fender models, running `Treble` high (`6.5–8.5`) simultaneously adds harmonic bite, boosts drive intensity, and tightens low-end feel by diminishing the bass branch. On bright Marshalls or Vox Top Boost amps, pulling `Treble` back (`4.0–6.0`) curbs harsh upper-mids without losing presence.
- **INTERDEPENDENCIES:** Physically reduces the relative weight of `Bass` and `Mid` as it rises in passive FMV stacks. Distinct from `Bright` / `Bright Cap` (which operates at the `Drive` pot and fades out at high `Drive`), `Hitreble` (`-12..+12 dB` post-preamp shelving filter), `High Cut` (`DISTORT_HICUT`), and power-amp negative-feedback `Presence`.

### `DISTORT_HPFREQ` — Label: `"Low Cut Freq"` (pid=16, cont `[10 .. 1000 Hz]`, log taper)
- **TECHNICAL:** First-order high-pass filter (`10.0 Hz` to `1000.0 Hz`, log taper; UI: `Low Cut` / `Preamp Low Cut` on the Preamp / Input EQ page) positioned at the preamp input ahead of the distortion stages, modeling the amp's input coupling-capacitor network.
- **FUNCTIONAL:** The premier surgical tightening control for high-gain and vintage amps. At its model default (typically `10–80 Hz`), full guitar fundamental passes into V1. Raising `Low Cut Freq` to `70–130 Hz` cleans up muddy low-E palm-mutes on humbuckers without making the tone thin; pushing to `140–250 Hz` creates razor-tight tracking for drop-tuned 7- and 8-string riffs; extreme settings (`400–1000 Hz`) yield lo-fi radio or cocked-treble-boost voicings.
- **INTERDEPENDENCIES:** Works upstream of clipping, unlike post-amp `Bass` or Cab block Low Cut (which filter *after* distortion has already intermodulated with sub-bass). Stacks cumulatively with `Cut` (`DISTORT_CUT`), `Boost Type` low-end roll-off (`T808`, `SUPER OD`, `GRINDER`, `TREBLE BOOST`), `Definition`, and interstage `Wshpf` (`DISTORT_WSHPF`). Reset when changing `Type`.

### `DISTORT_TONEFREQ` — Label: `"Tonefreq"` (pid=18, cont `[200 .. 2000 Hz]`, log taper)
- **TECHNICAL:** Log-tapered frequency scaling parameter (`200.0 Hz` to `2000.0 Hz`; UI: `Tone Stack Freq`) that scales the reactive capacitor/resistor frequency center of the passive tone stack, shifting its mid-scoop notch and Bass/Treble crossover point proportionally without altering the stack's topology.
- **FUNCTIONAL:** Shifts the entire vocal "vowel" of an amp's EQ. Lowering `Tonefreq` below the model default (e.g., `300–480 Hz`) moves the scoop lower, adding thick lower-mid grunt and warmer, darker upper-mids; raising it (`700–1200 Hz`) shifts the notch upward for a snappier, leaner low-mid response and sharper upper-mid bark. Subtle ±100–200 Hz adjustments quickly adapt an amp model between single-coil and humbucker guitars.
- **INTERDEPENDENCIES:** Defaults automatically to the authentic center frequency of the chosen `Tonetype` (and resets when changing `Type` or `Tonetype`). Interacts directly with `Bass`, `Mid`, `Treble`, and `Fat` (`Fat = ON` similarly shifts effective tone-stack resonance downward).

### `DISTORT_BRIGHTCAP` — Label: `"Bright Cap"` (pid=20, cont `[10 .. 9999.9998 pF]`, log taper)
- **TECHNICAL:** Capacitance value (`10.0 pF` to `9999.9998 pF`, log taper; UI: `Bright Cap`) of the virtual treble-peaker capacitor wired in parallel across the input-to-wiper terminals of the `Input Drive` potentiometer whenever `Bright` (`DISTORT_BRIGHT`) is `ON`.
- **FUNCTIONAL:** Fine-tunes upper-frequency bleed and perceived bite at low-to-moderate gain settings. Vintage Fender values (`47–120 pF`) impart airy, glassy top-end sparkle; classic JCM800 values (`470–1000 pF`) add crisp pick-attack crunch; classic 1959SLP Plexi values (`2200–5000 pF`) pass broad upper-midrange energy around the pot, dramatically increasing perceived aggressiveness and bite. If an amp feels ice-picky at low `Drive`, reduce `Bright Cap` from e.g. `4700 pF` to `500–1000 pF` (or `100 pF`) instead of switching `Bright` completely off.
- **INTERDEPENDENCIES:** Completely bypassed when `Bright` (`DISTORT_BRIGHT`) is `OFF`. Physically tapers inversely with `Drive` (`DISTORT_DRIVE`): strongest at `Drive = 1.0–4.0`, progressively weaker above `6.0`, and completely shorted out (zero effect) at `Drive = 10.0`. Does *not* depend on `Trim` (`DISTORT_TRIM`), allowing you to lock in your preferred `Drive`/Bright Cap balance and adjust final saturation with `Trim`.

### `DISTORT_WSLPF` — Label: `"Wslpf"` (pid=21, cont `[400 .. 40000 Hz]`, log taper)
- **TECHNICAL:** Preamp waveshaper / interstage low-pass filter (`400.0 Hz` to `40,000.0 Hz`, log taper) controlling upper-frequency bandwidth inside the preamp clipping network (analogous to interstage/plate snubber capacitance rolling off high-frequency energy within the triode distortion stages, distinct from post-preamp `High Cut` `DISTORT_HICUT` and power-section/feedforward filters).
- **FUNCTIONAL:** Governs the raw high-frequency grain and "fizz" generated *inside* preamp distortion. High values (`15,000–40,000 Hz`) preserve unrestrained upper harmonics, glassy edge, and aggressive modern pick sizzle; moderate reductions (`4,000–10,000 Hz`) smooth harsh interstage buzz into a creamier, more liquid Santana/Dumble/Soldano lead texture; low settings (`400–2,000 Hz`) produce dark, wooly, cello-like jazz or vintage fuzz tones.
- **INTERDEPENDENCIES:** Operates inside the preamp distortion loop, so reducing `Wslpf` changes harmonic intermodulation itself rather than merely dulling the final output like `High Cut` (`DISTORT_HICUT`) or negative `Hitreble`. Pairs with `Wshpf` (`DISTORT_WSHPF`) to frame the internal preamp waveshaper passband. Reset when switching `Type`.

### `DISTORT_TONELOC` — Label: `"Toneloc"` (pid=24, enum, 5 options)
- **TECHNICAL:** Five-position routing selector (`PRE`, `POST`, `MID`, `END`, `PRE-MID`; UI: `Tone Stack Location`) determining where the virtual tone stack (`Tonetype` + `Bass`/`Mid`/`Treble`) is inserted in the amplifier's signal path.
- **FUNCTIONAL:** Defaults to each amp model's authentic circuit topology (`PRE` for Fender Blackface/Mesa Mark, `POST` for Marshall/Soldano/Rectifier/Friedman), but moving `Toneloc` is one of the FM9's most powerful amp-modding tools — instantly giving a Marshall pre-distortion Mark-style tightness (`PRE`), giving a Mesa Mark familiar post-distortion EQ authority (`POST`), or turning the tone stack into a transparent post-power-amp EQ (`END`).
- **INTERDEPENDENCIES:** Fundamentally redefines how `Bass`, `Mid`, `Treble`, `Tonefreq`, and `Fat` affect gain staging, clipping symmetry, and low-end tightness. Reset to the amp's authentic location whenever `Type` is changed.
- **ENUM VALUES:**
  - **`PRE`** (ordinal 0):
    - *Technical:* Inserts the tone stack at the preamp input ahead of all primary triode clipping stages (authentic Fender Blackface / Mesa Mark I–V topology).
    - *Functional:* EQ knobs directly reshape how the amp distorts — cut `Bass` (`0.5–2.5`) and boost `Treble` (`7–8.5`) for razor-tight saturation, or raise `Bass` for thick, blooming vintage breakup.
  - **`POST`** (ordinal 1):
    - *Technical:* Places the tone stack after the preamp clipping stages and before the power amp, typically buffered by the cathode follower (authentic Marshall / Soldano / Friedman / Rectifier topology).
    - *Functional:* Carves the final frequency contour of already-distorted preamp harmonics without drastically altering clipping tightness; intuitive traditional rock/metal EQ behavior.
  - **`MID`** (ordinal 2):
    - *Technical:* Inserts the tone stack between the penultimate (`Triode 1`) and final (`Triode 2`) preamp clipping stages.
    - *Functional:* Hybrid voicing where initial grit forms before EQ and final harmonic saturation reacts to EQ settings — yields chewy, dynamic boutique lead feel.
  - **`END`** (ordinal 3):
    - *Technical:* Places the tone stack after the virtual power amp section (a physically impossible placement in a real tube amplifier).
    - *Functional:* Turns Bass/Mid/Treble into a pristine, non-saturating final tone shaper that never shifts preamp clipping or power-tube sag — ideal for clean live room adjustments.
  - **`PRE-MID`** (ordinal 4):
    - *Technical:* Inserts the tone stack after the first preamp gain stage and ahead of the final two cascading triode stages.
    - *Functional:* Retains authentic V1 input response and bright-cap bite before sculpting the signal that slams the main overdrive stages; closely mirrors select Dumble/Mesa/custom cascading circuits.

### `DISTORT_OFFSET1` — Label: `"Offset 1"` (pid=27, cont `[-1 .. 1]`, linear taper)
- **TECHNICAL:** Quiescent DC bias offset (`-1.000` to `+1.000`, linear taper) applied to the penultimate preamp triode stage (`Triode 1`), shifting its operating point along the transfer curve prior to the final preamp stage.
- **FUNCTIONAL:** Fine-tunes early-stage clipping symmetry and harmonic structure. At `0.000`, the stage clips symmetrically with clean, aggressive odd-order harmonics. Shifting gently off-center (`±0.10` to `±0.35`) injects warmer 2nd-order even harmonics and subtle vintage bloom; extreme values (`±0.60` to `±1.00`) push the stage deeply into asymmetric cold-clipper territory, introducing gating or raw fuzz textures.
- **INTERDEPENDENCIES:** Works in cascade with `Offset 2` (`DISTORT_OFFSET2`, UI: `Preamp Bias`) and `Triode1ratio` (`DISTORT_TRIODE1RATIO`). Most audible at crunch-to-high-gain `Drive` settings where `Triode 1` enters significant nonlinear excursion. Reset when changing `Type`.

### `DISTORT_CLIPTYPE2` — Label: `"Cliptype 2"` (pid=28, enum, 13 options)
- **TECHNICAL:** Thirteen-mode nonlinear transfer-function selector (ordinals `0`–`12`) governing the mathematical or physical clipping law of the final preamp triode / waveshaper stage (`Triode 2`). Combines modern Cygnus dynamic triode physics (`TRIODE`, `TRIODE+SAT`, `TRIODE+SAT1`), Child–Langmuir 3/2-power space-charge models (`3/2 HARD`, `3/2 SOFT`), and classic/legacy polynomial and waveshaper transfer functions (`SOFT`, `HARD`, `SQUARE`, `CUBIC`, `ABS`, `TUBE`, `QUARTIC`, `PUSH-PULL`).
- **FUNCTIONAL:** Factory Cygnus FW 13.00 amp models automatically select authentic dynamic triode modes (`TRIODE`, `TRIODE+SAT`, `TRIODE+SAT1`) matched to each circuit. Deep-edit engineers can override `Cliptype 2` to transform distortion grain — from smooth studio overdrive (`SOFT`, `CUBIC`, `ABS`, `3/2 SOFT`) to sharp modern aggression (`HARD`, `3/2 HARD`, `PUSH-PULL`) or experimental synth-fuzz (`SQUARE`, `QUARTIC`).
- **INTERDEPENDENCIES:** Directly shapes how `Offset 2` (`Preamp Bias`), `Hardness 2` (`Preamp Tube Hardness`), `Wshpf`/`Wslpf`, and `Triode2*` bias excursion behave. Reset to the amp model's authentic transfer law whenever `Type` is changed.
- **ENUM VALUES:**
  - **`SOFT`** (ordinal 0):
    - *Technical:* Smooth hyperbolic-tangent-style soft-knee clipping transfer function with gradual saturation onset and steeply decaying upper harmonics.
    - *Functional:* Warm, polite, overdrive-pedal-like clipping with minimal fizz; useful for silky jazz-fusion leads or taming harshness.
  - **`HARD`** (ordinal 1):
    - *Technical:* Abrupt hard-knee peak limiter clamping positive and negative excursions sharply, generating rich upper odd-order harmonics.
    - *Functional:* Aggressive, biting, raw transistor/diode-style crunch with fierce pick attack and edgy sustain.
  - **`SQUARE`** (ordinal 2):
    - *Technical:* Extreme high-slope comparator-like transfer curve rapidly converting signal peaks into near-square-wave plateaus.
    - *Functional:* Intense, gated synth-fuzz saturation for industrial, noise-rock, or experimental lead textures rather than natural tube amps.
  - **`CUBIC`** (ordinal 3):
    - *Technical:* Classic third-order polynomial soft waveshaper (`x - x³/3` family) generating warm, musical 3rd-order harmonics smoothly before peak limiting.
    - *Functional:* Thick, open vintage rock/blues breakup with smooth dynamic transition from clean to crunch.
  - **`ABS`** (ordinal 4):
    - *Technical:* Rational asymptotic soft-clipping curve (`x / (1 + |x|)`) featuring a very wide, gradual compression knee that never hits a hard corner.
    - *Functional:* Fluid, forgiving, compressed sustain with very soft upper-harmonic edge; great for smooth legato soloing.
  - **`TUBE`** (ordinal 5):
    - *Technical:* Legacy generalized asymmetric vacuum-tube waveshaper blending warm 2nd- and 3rd-order harmonics without full dynamic grid-conduction memory.
    - *Functional:* Familiar vintage digital-tube crunch with warm even-order sweetness and tighter, simpler transient behavior than full dynamic triodes.
  - **`QUARTIC`** (ordinal 6):
    - *Technical:* Fourth-order polynomial shaping adding pronounced even-order (2nd/4th) harmonic richness and quicker asymmetric onset than `CUBIC`.
    - *Functional:* Dense, harmonically thick, chewy overdrive coloration suited to experimental vintage or fuzz-leaning voices.
  - **`PUSH-PULL`** (ordinal 7):
    - *Technical:* Symmetrical opposing-half transfer curve emulating push-pull even-harmonic cancellation with focused odd-harmonic reinforcement.
    - *Functional:* Tight, punchy, aggressive rock/metal crunch with strong note clarity and minimal low-mid mud.
  - **`3/2 HARD`** (ordinal 8):
    - *Technical:* Child–Langmuir 3/2-power space-charge tube current law (`I ∝ V^(3/2)`) combined with a steeper, harder clipping knee.
    - *Functional:* Dynamic, sparkling, articulate tube breakup with crisp chord separation and immediate modern attack.
  - **`3/2 SOFT`** (ordinal 9):
    - *Technical:* Child–Langmuir 3/2-power space-charge tube law paired with a gentler, rounded saturation knee.
    - *Functional:* Singing, warm vintage tube bloom with expressive pick sensitivity and smooth upper-register decay.
  - **`TRIODE`** (ordinal 10):
    - *Technical:* Full Fractal dynamic vacuum-tube triode physical simulation modeling plate load, asymmetric grid conduction, and time-variant bias interaction.
    - *Functional:* The authentic FW 13.00 benchmark for natural tube amp realism, touch dynamics, and complex harmonic bloom.
  - **`TRIODE+SAT`** (ordinal 11):
    - *Technical:* Dynamic triode physics integrated with an embedded zener/saturation clamping network for tighter peak control and denser harmonic generation.
    - *Functional:* Choose for hot-rodded high-gain crunch and compressed, singing rock/metal sustain reminiscent of modded Marshalls.
  - **`TRIODE+SAT1`** (ordinal 12):
    - *Technical:* Alternate dynamic triode-plus-saturation topology variant featuring distinct saturation threshold/staging geometry tuned to select amp models.
    - *Functional:* Offers an alternative high-gain compression feel and upper-mid harmonic grain compared to `TRIODE+SAT`; audition on hot-rodded lead patches.

### `DISTORT_DRIVETYPE` — Label: `"Drivetype"` (pid=36, enum, 8 options)
- **TECHNICAL:** Eight-state preamp input-stage potentiometer and channel-mixing topology selector (`NORMAL`, `DUAL`, `JUMPED HIWATT`, `JUMPED BASSMAN`, `JUMPED TWEED`, `TWEED`, `GANGED`, `JUMPED PLEXI`) defining how `Drive` (`DISTORT_DRIVE`) and `Overdrive` (`DISTORT_DRIVE2`) wire into the front-end triodes and passive mixing networks.
- **FUNCTIONAL:** Automatically configured by `Type` to match the real amplifier's front-panel gain architecture. Understanding `Drivetype` explains immediately why `Overdrive` works on Mesa Mark, Dumble ODS, Jumped Plexi/Bassman/Hiwatt, and 5E3 Tweed Deluxe models while remaining inactive on single-gain `NORMAL` amps.
- **INTERDEPENDENCIES:** Directly gates whether `Overdrive` (`DISTORT_DRIVE2`) is active and how it interacts with `Drive` (`DISTORT_DRIVE`) and `Bright Cap` (`DISTORT_BRIGHTCAP`). Reset whenever `Type` changes.
- **ENUM VALUES:**
  - **`NORMAL`** (ordinal 0):
    - *Technical:* Single input gain potentiometer (`Drive` active; `Overdrive` inactive) feeding a single preamp input path.
    - *Functional:* Standard single-knob gain feel found on classic Fender Blackface, Vox AC30, JCM800 2204, and single-channel Plexi models.
  - **`DUAL`** (ordinal 1):
    - *Technical:* Cascaded two-potentiometer gain architecture where `Drive` controls the first preamp stage and `Overdrive` controls a subsequent cascaded overdrive stage.
    - *Functional:* Used on Mesa Mark IIC+/IV/V, Dumble ODS, and dual-gain boutique models — balance `Drive` (clean foundation/attack) against `Overdrive` (lead saturation/sustain).
  - **`JUMPED HIWATT`** (ordinal 2):
    - *Technical:* Models patch-cable jumping of the Brilliant (`Drive`) and Normal (`Overdrive`) channels of a 4-input Hiwatt DR103 through its passive mixing network.
    - *Functional:* Blends Hiwatt's glassy Brilliant chime with Normal channel girth for massive, high-headroom British crunch (Pete Townshend / David Gilmour vibe).
  - **`JUMPED BASSMAN`** (ordinal 3):
    - *Technical:* Models a jumpered 4-input Fender 5F6-A Tweed Bassman (`59 Bassguy`) mixing Bright (`Drive`) and Normal (`Overdrive`) inputs with authentic interactive loading.
    - *Functional:* Delivers woody, singing blues-rock overdrive by dialing Bright for bite and bringing Normal up underneath for warm low-mid body.
  - **`JUMPED TWEED`** (ordinal 4):
    - *Technical:* Models a jumpered 5E3 Tweed Deluxe with both Instrument (`Drive`) and Mic (`Overdrive`) channels driven simultaneously into the shared unbuffered passive mixer.
    - *Functional:* Maximum explosive, saggy, fuzz-edged Neil Young / vintage tweed saturation with extreme dual-knob tonal interactivity.
  - **`TWEED`** (ordinal 5):
    - *Technical:* Models single-channel input into a 5E3 Tweed Deluxe circuit where the *unused* channel's volume pot (`Overdrive`) still interactively loads the active channel (`Drive`) to ground.
    - *Functional:* Authentic 5E3 quirk: adjust the unused `Overdrive` knob (`0–10`) to reshape midrange bite, top-end openness, and low-end tightness without plugging into the second channel.
  - **`GANGED`** (ordinal 6):
    - *Technical:* Dual-gang potentiometer law where `Drive` simultaneously scales two coupled gain stages in tandem.
    - *Functional:* Sweeps smoothly and rapidly from clean headroom into heavy cascaded overdrive with a single gain control.
  - **`JUMPED PLEXI`** (ordinal 7):
    - *Technical:* Models patch-cable jumping of Channel 1 High Treble (`Drive`, with its bright cap) and Channel 2 Normal (`Overdrive`) on a 4-input Marshall 1959/1987/JTM45 Plexi.
    - *Functional:* Classic arena-rock secret: set `Drive` (`5–8`) for cutting Marshall bark and blend `Overdrive` (`2–5`) to dial in thick low-end weight without turning muddy.

### `DISTORT_WSHPF` — Label: `"Wshpf"` (pid=38, cont `[2 .. 2000 Hz]`, log taper)
- **TECHNICAL:** Preamp waveshaper / interstage high-pass filter (`2.0 Hz` to `2000.0 Hz`, log taper) modeling interstage coupling-capacitor bass roll-off between preamp gain stages (downstream of input-stage `Low Cut Freq` `DISTORT_HPFREQ`).
- **FUNCTIONAL:** Controls how much low-frequency weight survives into the final preamp clipping stage (`Triode 2`). Low values (`2–50 Hz`) preserve colossal vintage sub-low bloom and spongy compression; moderate values (`70–180 Hz`) tighten high-gain chugs and prevent interstage blocking distortion while keeping guitar warmth intact; high settings (`250–2000 Hz`) thin the distortion aggressively for cutting treble-boosted leads or lo-fi grit.
- **INTERDEPENDENCIES:** Stacks with input `Low Cut Freq` (`DISTORT_HPFREQ`) and `Cut` (`DISTORT_CUT`) but operates *between* clipping stages rather than before V1 — thus influencing how `Triode 2` and `Triode2ratio` react to bass transients. Reset when changing `Type`.

### `DISTORT_CFCLIP` — Label: `"Cfclip"` (pid=39, cont `[0 .. 1]`, linear taper)
- **TECHNICAL:** Cathode Follower Clipping / Compression amount (`0.000` to `1.000`, linear taper; UI: `CF Compression` / `Preamp Comp` depth on Preamp / Advanced pages). Sets the intensity of dynamic compression and asymmetrical clipping produced when preceding triodes drive the virtual cathode follower stage into grid conduction.
- **FUNCTIONAL:** Defaults to `0.000` on amplifiers lacking a cathode follower (e.g., Fender Blackface/Tweed) and to calibrated non-zero values on cathode-follower circuits (Marshall Plexi/JCM800, Soldano SLO, Friedman, Rectifier). Turning `Cfclip` up (`0.30–0.75`) adds liquid sustain, rounded pick attack, and chewy Marshall-style feel — and can even inject cathode-follower compression into non-CF amp models creatively. Turning it down (`0.00–0.20`) yields snappier transients and tighter modern rhythm tracking.
- **INTERDEPENDENCIES:** Works directly with the full cathode follower suite: `Cfthresh` (threshold), `Cbratio` (compression ratio), `Cbtime` (time constant), `Cfhardness` (clipping knee), `Cfgrid` (vintage vs. modern grid clipping), and `Precomptype` (`AUTHENTIC` vs. `IDEAL`). Increasing `Drive` or engaging `Boost` drives more signal into the CF stage, intensifying `Cfclip` compression.

### `DISTORT_TONETYPE` — Label: `"Tonetype"` (pid=40, enum, 138 options, parameter-level doc only)
- **TECHNICAL:** Selects the mathematical tone-stack circuit blueprint from 138 FW 13.00 options (ordinals `0`–`137`), including `DEFAULT` (matches active `Type`), `ACTIVE` (non-interactive 3-band ±12 dB active EQ, flat at `5.0`), `NEUTRAL` (flat reference), and 135 authentic amplifier tone-stack models (`BROWNFACE`, `BLACKFACE`, `BASSGUY`, `TOP BOOST`, `PLEXI`, `HI POWER`, `USA NORMAL`, `USA FAT`, `RECTO1 ORG/RED`, `SKYLINE`, `PVH 6160`, `SOLO 100`, `REVV PURPLE/RED/GREEN`, `5153 RED STEALTH`, `CLASS-A BRILLIANT`, `PLEXI BROWN`, `SUPRO 1695T`, etc.).
- **FUNCTIONAL:** Leave at `DEFAULT` for strict historical authenticity, or swap tone stacks to perform instant hardware-impossible amp mods — e.g., dropping a `PLEXI` stack into a Fender Twin for British midrange bark, putting `BLACKFACE` into a Marshall for scooped glassy cleans, or selecting `ACTIVE` when you want surgical, independent `Bass`/`Mid`/`Treble` boosts and cuts without passive mid-notch quirks.
- **INTERDEPENDENCIES:** Governs how `Bass`, `Mid`, `Treble`, `Tonefreq`, and `Fat` interact, and resets `Tonefreq` to the chosen stack's native frequency center. Placed in the signal chain at the position set by `Toneloc` (`DISTORT_TONELOC`). Resets to `DEFAULT` when switching `Type`.

### `DISTORT_BRIGHT` — Label: `"Bright"` (pid=45, enum, 2 options)
- **TECHNICAL:** Binary toggle (`OFF`, `ON`; UI: `Bright Switch`) that switches the virtual treble-peaker capacitor (`DISTORT_BRIGHTCAP`) in or out across the `Input Drive` potentiometer. *(Distinct from the `-12..+12 dB` post-preamp shelving knob `DISTORT_HITREBLE`.)*
- **FUNCTIONAL:** Engaging `Bright = ON` restores sparkle, pick attack, and upper-mid aggression at low-to-moderate `Drive` settings (essential on classic Fenders, Plexis, and JCM800s). Switching `Bright = OFF` is the fastest fix when a Plexi, Twin, or high-gain lead model sounds shrill or ice-picky at lower gain — note that turning `Bright` off on Marshall models also noticeably reduces perceived gain/bite.
- **INTERDEPENDENCIES:** Directly gates `Bright Cap` (`DISTORT_BRIGHTCAP`, which has zero effect when `Bright = OFF`). Effect diminishes smoothly as `Drive` (`DISTORT_DRIVE`) rises toward `10.0`. Reset when changing `Type`.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Disconnects the virtual bright capacitor from the `Input Drive` potentiometer, yielding flat frequency attenuation across the pot's travel.
    - *Functional:* Choose to instantly smooth ice-picky highs on Plexis, Twins, or bright single-coil guitars at low-to-mid `Drive`, or to match a clipped-bright-cap Marshall mod.
  - **`ON`** (ordinal 1):
    - *Technical:* Connects `Bright Cap` (`DISTORT_BRIGHTCAP`) across the `Input Drive` wiper, bypassing high frequencies around the resistance at lower `Drive` settings.
    - *Functional:* Choose for authentic Fender glassiness, Vox chime, or classic Marshall upper-mid snap and perceived gain push at low-to-mid `Drive`.

### `DISTORT_BOOST` — Label: `"Boost"` (pid=46, enum, 2 options)
- **TECHNICAL:** Binary switch (`OFF`, `ON`; UI: `Input Boost`) that engages or bypasses the Amp block's built-in front-end boost stage (`DISTORT_BOOSTTYPE` EQ curve + `DISTORT_BOOSTLVL` clean gain) immediately before the first preamp tube, consuming zero additional Drive-block CPU.
- **FUNCTIONAL:** Replicates running an overdrive or clean-boost stompbox in front of the amp with pedal Drive at `0` and Level cranked. Attach `Boost` to a Control Switch or toggle it per Scene for effortless rhythm-to-lead saturation boosts, or leave it permanently `ON` with `T808`, `SUPER OD`, or `GRINDER` to tighten modern high-gain rhythm amps.
- **INTERDEPENDENCIES:** Directly gates `Boost Type` (`DISTORT_BOOSTTYPE`) and `Boost Level` (`DISTORT_BOOSTLVL`) — neither has any effect when `Boost = OFF`. Sits downstream of `Trim` (`DISTORT_TRIM`) and upstream of `Drive`, `Bright Cap`, and `Low Cut Freq`. Unlike a standalone Drive block, adds pure EQ shaping + level gain without pedal diode clipping.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Bypasses the internal input-boost EQ filter and gain stage completely.
    - *Functional:* Pure unmodified amp front end; use for clean rhythms or when driving the amp with a dedicated external Drive block (for pedal-side diode clipping).
  - **`ON`** (ordinal 1):
    - *Technical:* Inserts the selected `Boost Type` frequency-shaping network and `+0..+24 dB` `Boost Level` gain ahead of V1.
    - *Functional:* Pushes preamp triodes harder while tightening bass and focusing mids — ideal for tight modern metal rhythm or instant switchable solo gain boosts.

### `DISTORT_OFFSET2` — Label: `"Offset 2"` (pid=48, cont `[-1 .. 1]`, linear taper)
- **TECHNICAL:** Quiescent DC bias operating point (`-1.000` to `+1.000`, linear taper; UI: `Preamp Bias` on the Preamp page) of the **final preamp triode stage** (`Triode 2`, excluding the cathode follower). Controls waveform clipping asymmetry and the balance between odd-order and even-order harmonics.
- **FUNCTIONAL:** One of the most musically responsive advanced preamp controls. Near `0.000`, the final triode clips symmetrically, emphasizing clear, cutting odd harmonics. Moving away from `0.000` (`±0.15` to `±0.45`) introduces asymmetric clipping rich in warm 2nd-order harmonics, rounding pick attack and adding singing chime or cold-clipper grind (classic Soldano/5150/JCM800 high-gain stages often use intentional asymmetric bias). Extreme values (`±0.70` to `±1.00`) produce harsh, gated, or splatty fuzz.
- **INTERDEPENDENCIES:** Pairs closely with `Hardness 2` (`DISTORT_HARDNESS2`, Preamp Tube Hardness) to dial in chime vs. roundness, and serves as the resting bias point around which `Triode2ratio` / `Triode2extime` / `Triode2rectime` dynamically shift during heavy picking. Reset when switching `Type`.

### `DISTORT_CUT` — Label: `"Cut"` (pid=51, enum, 2 options)
- **TECHNICAL:** Binary pre-distortion low-cut toggle (`OFF`, `ON`; UI: `Cut Switch`, typically located beneath `Bass` on the Ideal/Tone page) that inserts a fixed input high-pass filter ahead of the preamp gain stages. *(Completely distinct from Vox power-amp high-frequency `Hi Cut`, `DISTORT_PAHICUT` pid 139.)*
- **FUNCTIONAL:** Instant one-click antidote to boomy, loose, or flubby low-end distortion on vintage Tweeds, Plexis, Rectifiers, or dark neck-pickup humbuckers — immediately tightening pick attack and cleaning up chord mud without having to dial `Low Cut Freq` manually.
- **INTERDEPENDENCIES:** Stacks cumulatively with continuous `Low Cut Freq` (`DISTORT_HPFREQ`), `Boost Type` bass cuts (`T808`, `GRINDER`), and `Definition`; works upstream of clipping regardless of `Toneloc`. Reset when changing `Type`.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Bypasses the fixed pre-distortion low-cut filter, leaving input bass roll-off governed solely by `Low Cut Freq` (`DISTORT_HPFREQ`) and any active `Boost Type`.
    - *Functional:* Preserves full, weighty low-end girth for clean tones, single-coils, and fat vintage blues.
  - **`ON`** (ordinal 1):
    - *Technical:* Engages a fixed pre-distortion high-pass filter at the preamp input to attenuate sub-bass frequencies before V1 clipping.
    - *Functional:* Instantly tightens flubby vintage Plexis/Tweeds or thick humbucker high-gain chugs for crisp, focused low-end articulation.

### `DISTORT_TRIM` — Label: `"Trim"` (pid=53, cont `[0.1 .. 10]`, log taper)
- **TECHNICAL:** Clean, flat-response linear input gain multiplier (`0.100` to `10.000`, log taper, unity = `1.000`; UI: `Input Trim`) spanning `-20.0 dB` (`0.1`) to `+20.0 dB` (`10.0`) at the very front of the preamp ahead of `Input Drive` and `Bright Cap`.
- **FUNCTIONAL:** Behaves identically to changing guitar pickup output strength or swapping the physical V1 preamp tube for a lower- or higher-gain valve. Dial `0.50–0.75` to emulate a 12AY7/5751 in V1 for extra clean headroom or to tame hot active pickups; leave at `1.000` for stock response; push `1.40–2.50` to give vintage single-coils humbucker-like saturation; push `3.0–10.0` for extreme clean-boosted overdrive.
- **INTERDEPENDENCIES:** Crucial advantage over `Drive` (`DISTORT_DRIVE`): `Trim` scales preamp saturation cleanly *without* altering `Drive`'s physical bright-cap treble-bypass curve! Stacks linearly ahead of `Boost` (`DISTORT_BOOSTLVL`) and `Input Dynamics` (`DISTORT_INDYNAMICS`).

### `DISTORT_HARDNESS2` — Label: `"Hardness 2"` (pid=54, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Preamp triode saturation knee-sharpness control (`0.00` to `10.00`, linear taper; UI: `Preamp Tube Hardness`, historically *Triode Hardness* on the Preamp page). Controls how abruptly or gradually the virtual preamp triodes transition from linear amplification into clipping.
- **FUNCTIONAL:** Lower values (`1.5–4.5`) create a softer, rounder clipping knee with steeper upper-harmonic roll-off — smooth, creamy, and forgiving for blues and legato leads. Higher values (`6.0–9.0`) sharpen the knee so overtones decay less steeply, adding crisp "sparkle," chime, pick bite, and tighter string-to-string chord separation right at the edge of breakup and under high gain.
- **INTERDEPENDENCIES:** Designed to be tuned alongside `Offset 2` (`DISTORT_OFFSET2`, Preamp Bias) and `Pretubetype` (`DISTORT_PRETUBETYPE`). Directly modulates the knee shape of the active `Cliptype 2` curve. Reset when changing `Type`.

### `DISTORT_SATSWITCH` — Label: `"Saturation Switch"` (pid=60, enum, 3 options)
- **TECHNICAL:** Three-position switch (`OFF`, `ON`, `ON (IDEAL)`; UI: `Saturation Switch` on the Preamp page) simulating a classic Jose Arredondo / Cameron zener-diode clipping modification inserted between the preamp gain stages and the tone stack.
- **FUNCTIONAL:** One of the fastest ways to transform a classic vintage Marshall (`Plexi`, `Brit 800`, `Brit JM45`) or crunch amp into a scorching, compressed 1980s hot-rodded rock/metal machine — adding harmonic richness, tight pick compression, and effortless pinch harmonics. Use `ON (IDEAL)` for live switching or maximum punch without level loss, or `ON` for strict real-world diode-mod physics.
- **INTERDEPENDENCIES:** Directly gates `Saturation Drive` (`DISTORT_SATDRIVE`, which is inactive when `Saturation Switch = OFF`). In `ON` (Authentic) mode, realistic diode insertion loss drops preamp output level noticeably into the power amp (compensate with `Level` or `Master Volume`); `ON (IDEAL)` eliminates that drop.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Bypasses the zener-diode saturation clipping network completely; preamp distortion derives strictly from the modeled vacuum-tube triodes.
    - *Functional:* Pure, open, uncompressed all-tube response for cleans, classic crunch, and unmodified amp authenticity.
  - **`ON`** (ordinal 1):
    - *Technical:* Engages the authentic Jose-mod zener-diode clipping circuit between preamp and tone stack, faithfully modeling the physical insertion-loss voltage drop.
    - *Functional:* Authentic modded-Marshall harmonic grit, tighter compression, and reduced clean output volume (ideal if replicating the real hardware switch behavior or matching a hotter channel via `Level`).
  - **`ON (IDEAL)`** (ordinal 2):
    - *Technical:* Engages the same zener-diode saturation and harmonic compression while mathematically compensating out the authentic insertion-loss volume drop.
    - *Functional:* Delivers a hotter, punchier, more aggressive hot-rodded output straight into the power amp — the go-to choice for seamless rhythm-to-lead saturation boosts and modern 80s shred.

### `DISTORT_PRETUBETYPE` — Label: `"Pretubetype"` (pid=75, enum, 9 options)
- **TECHNICAL:** Nine-mode vacuum-tube physics selector (`12AX7A SYL`, `ECC83`, `7025`, `12AX7A JJ`, `ECC803S`, `EF86`, `12AX7A RCA`, `12AX7A`, `12AX7B`; UI: `Preamp Tube Type` on the Preamp page) replacing the transfer functions, linearity, grid-conduction knees, and harmonic footprints of the virtual preamp tubes based on real-world tube measurements (with `EF86` gain-normalized to drop cleanly into triode amp topologies).
- **FUNCTIONAL:** Subtle yet decisive for feel, pick attack, and upper-harmonic texture under overdrive (not a blunt static EQ). Swap tubes to fine-tune how an amp responds under your fingers — e.g., `12AX7A JJ` or `12AX7A SYL` for punchy, tight rock/metal; `12AX7A RCA`, `7025`, or `ECC803S` for warm, touch-sensitive vintage blues; `EF86` for unmistakable woody, compressed Vox/Matchless pentode chime.
- **INTERDEPENDENCIES:** Interacts with `Hardness 2`, `Offset 2`, `Drive`, and `CF*` parameters; subtle on pristine cleans and increasingly pronounced as preamp saturation increases. Reset to the modeled amp's authentic stock tube whenever `Type` changes.
- **ENUM VALUES:**
  - **`12AX7A SYL`** (ordinal 0):
    - *Technical:* Physical transfer model of a vintage NOS American Sylvania 12AX7A dual-triode featuring higher linearity and crisp upper-harmonic edge.
    - *Functional:* Bright, aggressive, punchy rock/metal character with snarling upper-mids and strong pick clarity; a long-time Fractal favorite default for cutting rock tones.
  - **`ECC83`** (ordinal 1):
    - *Technical:* Physical model of the classic European ECC83 dual-triode (Mullard/European lineage) with smooth saturation knee and rich midrange harmonic density.
    - *Functional:* Warm, creamy British crunch with musical top-end compression; ideal for Plexi, JCM800, Vox, and classic rock leads.
  - **`7025`** (ordinal 2):
    - *Technical:* Model of the ruggedized, low-noise/low-microphonic industrial 7025 variant of the 12AX7 historically favored in vintage Fender V1 sockets.
    - *Functional:* Warm, articulate cleans with a round, polite, low-harshness transition into breakup; excels on Fender Blackface/Tweed and blues rigs.
  - **`12AX7A JJ`** (ordinal 3):
    - *Technical:* Model of modern short-plate JJ Electronic 12AX7A tubes featuring slightly darker upper-harmonic decay and firm low-end tracking.
    - *Functional:* Thick, fat midrange grunt with tight bass and tamed high-end fizz; a top choice for modern high-gain metal and smoothing overly bright amps.
  - **`ECC803S`** (ordinal 4):
    - *Technical:* Model of long-plate ECC803S dual-triode construction yielding softer clipping transitions and richer, complex 3D harmonic overtones.
    - *Functional:* Liquid, expressive, touch-sensitive sustain with blooming vintage warmth; great for singing blues-rock and expressive studio leads.
  - **`EF86`** (ordinal 5):
    - *Technical:* Model of the high-gain EF86 small-signal *pentode* tube (gain-normalized in Fractal's engine to match 12AX7 circuit levels while preserving authentic pentode clipping curvature).
    - *Functional:* Unique woody, glassy, compressed midrange bite famous from early Vox AC15 and Matchless circuits — transforms any clean or edge-of-breakup amp into a chimey boutique weapon.
  - **`12AX7A RCA`** (ordinal 6):
    - *Technical:* Model of vintage American RCA black-/gray-plate 12AX7A tubes with warm asymmetric harmonic sweetness and slightly spongier dynamic feel.
    - *Functional:* Legendary classic-rock and blues warmth with musical mid-presence and less treble abrasiveness than `12AX7A SYL`.
  - **`12AX7A`** (ordinal 7):
    - *Technical:* Neutral baseline modern-production 12AX7A triode model with balanced gain, linear headroom, and symmetrical breakup.
    - *Functional:* Balanced, predictable all-around reference tube when you want minimal coloration and tight modern tracking.
  - **`12AX7B`** (ordinal 8):
    - *Technical:* Model of classic Asian/Shuguang 12AX7B plate-current and clipping characteristics featuring a slightly hotter, punchier upper-mid push.
    - *Functional:* Adds lively grit, upper-mid aggression, and higher perceived bite to high-gain amps and hard-rock crunch patches.

### `DISTORT_CLARITY` — Label: `"Clarity"` (pid=76, cont `[0.1 .. 10]`, linear taper)
- **TECHNICAL:** Detector low-frequency weighting control (`0.10` to `10.00`, linear taper; UI: `Output Comp Clarity` on the Dynamics page, housed in this catalog split by symbol). Functions as a sidechain frequency-weighting / bass-sensitivity adjustment for the Amp block's built-in Output Compressor (`DISTORT_COMPRESSION` / `DISTORT_THRESHOLD` / `DISTORT_COMPTYPE` in the `eq_output` split).
- **FUNCTIONAL:** Prevents heavy low-end energy (palm-mutes, low-E power chords, extended-range tunings) from falsely triggering compressor pumping and choking treble clarity. Higher values (`5.0–9.0`) keep compressed rhythms and leads open, articulate, and mud-free; lower values (`0.5–3.0`) let bass trigger full broadband gain reduction for a thicker, squishier vintage pump.
- **INTERDEPENDENCIES:** Directly gated by the Amp block's Output Compressor (`DISTORT_COMPRESSION` in `Amp-EQ-Dynamics-Output.md`) — completely inaudible when `Compression = 0.0`. Most impactful when running `Output Comp = 2.0–6.0` in `Feedback` or `Output` modes.

### `DISTORT_DRIVE2` — Label: `"Overdrive"` (pid=80, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Secondary preamp gain potentiometer (`0.00` to `10.00`, linear taper; UI: `Overdrive`, or Channel 2 / Normal Drive on Jumped models) feeding either a second cascaded overdrive stage (`DUAL`) or the second channel input (`JUMPED *`, `TWEED`).
- **FUNCTIONAL:** On cascaded dual-gain amps (Mesa Mark IIC+/IV/V, Dumble ODS), `Drive` sets input fatness/feel while `Overdrive` dials in liquid lead saturation (`5.0–8.5`). On `JUMPED` Marshalls, Bassmans, and Hiwatts, `Drive` controls the Bright/Treble channel and `Overdrive` blends in the warm Normal channel (`2.0–5.5` for thick rhythm girth without losing bite). On single-input `TWEED` (5E3), turning `Overdrive` alters passive channel-loading EQ even though you are plugged into the other channel.
- **INTERDEPENDENCIES:** Strictly gated by `Drivetype` (`DISTORT_DRIVETYPE`) — completely inactive on single-gain `NORMAL` amp models. Interacts strongly with `Drive` (`DISTORT_DRIVE`) and `Bright Cap` on jumped/tweed models.

### `DISTORT_FAT` — Label: `"Fat"` (pid=84, enum, 2 options)
- **TECHNICAL:** Binary tone-stack frequency-shift switch (`OFF`, `ON`; UI: `Fat Switch` on the Tone / Ideal page) that shifts the passive tone stack's resonant midrange center frequency downward (analogous to increasing treble/mid tone-stack capacitance or engaging Mesa/boutique Fat / Pull-Fat / Mid-Shift switches).
- **FUNCTIONAL:** Instantly thickens midrange body and warmth without adding preamp gain or muddying sub-bass. Indispensable for giving Strat/Tele single-coils humbucker-like girth, making solo scenes sing and sit proud in a band mix, or filling out scooped Fender Blackface amps. Leave `OFF` for tight, percussive modern metal rhythm.
- **INTERDEPENDENCIES:** Operates directly on the passive tone stack defined by `Tonetype` and `Tonefreq`, placed at `Toneloc`. Works best when paired with `Cut = ON` or moderate `Low Cut Freq` (`80–110 Hz`) if you want thick midrange punch *without* loose sub-bass.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Operates the passive tone stack at its stock capacitor/frequency alignment (`Tonefreq`).
    - *Functional:* Standard amp voicing with tight low-mids and classic notch placement; best for crisp rhythm articulation and scooped cleans.
  - **`ON`** (ordinal 1):
    - *Technical:* Shifts the tone stack's effective center frequency downward to broaden lower-midrange passband emphasis.
    - *Functional:* Adds immediate vocal warmth, thickness, and sustain — ideal for single-coil guitars, expressive leads, and fat blues-rock crunch.

### `DISTORT_DEFINITION` — Label: `"Definition"` (pid=85, cont `[-10.0001 .. 10.0001]`, linear taper)
- **TECHNICAL:** Bipolar pre-distortion tilt EQ (`-10.0` to `+10.0`, linear taper; UI: `Definition` on the Preamp page) pivoted near `~1 kHz` and positioned at the very front of the Amp block ahead of all preamp clipping and tone-stack stages.
- **FUNCTIONAL:** Re-voices an amplifier's fundamental vintage-vs-modern DNA with a single knob. Turning `Definition` **up** (`+1.5` to `+5.0`) simultaneously boosts upper-mids/highs and cuts lows — converting dark, wooly vintage amps (e.g., Tweed Bassman, JTM45, dark Plexi) into tight, crisp, modern-tracking rhythm machines. Turning it **down** (`-1.5` to `-5.0`) boosts lows and rolls off highs — warming bright modern amps or thin single-coils into thick, dark vintage territory.
- **INTERDEPENDENCIES:** Operates pre-distortion, so it fundamentally changes harmonic saturation texture (unlike post-amp EQ). Stacks cleanly with `Low Cut Freq` (`DISTORT_HPFREQ`) and `Boost Type`; defaults to a model-calibrated baseline when switching `Type`.

### `DISTORT_CFTHRESH` — Label: `"Cfthresh"` (pid=86, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Cathode Follower compression threshold (`0.0%` to `100.0%`, linear taper) setting the internal signal-amplitude level at which the virtual cathode follower begins drawing grid current and clamping transients.
- **FUNCTIONAL:** Determines *when* cathode-follower squish kicks in as you dig into the strings. Lower settings (`15–40%`) bring liquid compression and smooth harmonic rounding in early, even on moderate picking or mid-gain crunch; higher settings (`60–90%`) leave light playing wide open and compress only heavy pick attacks and loud power chords.
- **INTERDEPENDENCIES:** Directly coupled with `Cfclip` (depth), `Cbratio` (ratio), `Cbtime` (time constant), `Cfhardness`, `Cfgrid`, and `Precomptype`. Has minimal or no audible effect on models where `Cfclip = 0` or `Cbratio = 0%`. Reset when switching `Type`.

### `DISTORT_CFGRID` — Label: `"Cfgrid"` (pid=87, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Cathode Follower Grid Clipping character (`0.0%` to `100.0%`, linear taper; UI: `CF Grid Clipping` on the Advanced / Preamp page) modeling grid-conduction clipping hardness when the cathode-follower grid swings positive relative to its cathode.
- **FUNCTIONAL:** Recreates real-world tube-brand behavior inside cathode-follower amps (Marshall, Soldano, Friedman, Rectifier). Lower values (`0–40%`) emulate the softer, warmer, rounder grid clipping of classic vintage Western NOS tubes (Mullard, Sylvania, RCA); higher values (`60–100%`) simulate modern Russian and Chinese preamp tubes that clip more abruptly with tighter, edgier upper-harmonic bite.
- **INTERDEPENDENCIES:** Works alongside `Cfclip`, `Cfhardness`, `Cfthresh`, `Cbratio`, and `Cbtime`. Primarily audible on cathode-follower amp models driven hard enough for grid conduction; reset when switching `Type`.

### `DISTORT_HICUT` — Label: `"High Cut"` (pid=89, cont `[200 .. 20000 Hz]`, log taper)
- **TECHNICAL:** First-order low-pass filter (`200.0 Hz` to `20,000.0 Hz`, log taper; UI: `High Cut` / `Preamp High Cut` on the Preamp / Input EQ page) placed at the **output of the preamp** just prior to the power amp. *(Distinct from Vox-style power-amp `Hi Cut`, `DISTORT_PAHICUT` pid 139, and interstage `Wslpf` pid 21.)*
- **FUNCTIONAL:** The cleanest tool for taming preamp high-gain fizz and brittle upper harmonics without dulling midrange snap. Leave at `20,000 Hz` for uncolored stock response; pull down into `5,500–9,500 Hz` on high-gain amps to smooth harsh close-miked IR sizzle into a polished studio finish; lower to `2,000–4,500 Hz` for dark jazz, smooth woman-tone leads, or synthetic warmth.
- **INTERDEPENDENCIES:** Filters preamp harmonics *before* they reach the power amp, power-tube distortion, and negative-feedback `Presence`. Complements `Hitreble` (`-12..+12 dB` shelving filter at the same stage) and downstream Cab block High Cut. Reset when switching `Type`.

### `DISTORT_TREMFREQ` — Label: `"Tremfreq"` (pid=95, cont `[0.2 .. 20 Hz]`, log taper)
- **TECHNICAL:** Log-tapered LFO rate (`0.20 Hz` to `20.00 Hz`; UI: `Bias Trem Frequency`, located on the Power Amp / Tremolo tab and grouped in this catalog split) controlling the oscillation speed of the Amp block's integrated **true power-tube Bias Tremolo**.
- **FUNCTIONAL:** Dial `1.5–3.5 Hz` for slow, hypnotic ambient/swamp throb; `4.0–6.0 Hz` for classic vintage Fender Brownface / Vibroverb pulse; `6.5–9.0 Hz` for vintage surf and Creedence/spaghetti-western shimmer; `10.0–20.0 Hz` for fast rotary/vibrato-like flutter.
- **INTERDEPENDENCIES:** Completely inaudible unless `Tremdepth` (`DISTORT_TREMDEPTH`) > `0%` **and** Power Amp Modeling is enabled (`DISTORT_PAONOFF = ON`, `Supply Sag > 0`). Unlike the standalone Tremolo block, `Tremfreq` is free-running in Hz (no tempo-sync division parameter in the Amp block).

### `DISTORT_TREMDEPTH` — Label: `"Tremdepth"` (pid=96, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Modulation depth (`0.0%` to `100.0%`, linear taper; UI: `Bias Trem Depth`) varying the quiescent bias current of the virtual power tubes at the rate set by `Tremfreq`.
- **FUNCTIONAL:** Authentic tube bias tremolo behaves radically differently from clean VCA/optical amplitude tremolo: it is naturally **self-ducking** — receding gently when you strike hard chords and blooming rhythmically as notes sustain and decay — while imparting subtle harmonic/phase shift (mild Univibe-like richness). Sweet spots sit at `35–65%` for lush vintage pulse; extreme values (`80–100%`) on pushed vintage power amps introduce authentic gritty crossover modulation.
- **INTERDEPENDENCIES:** Strictly requires Power Amp Modeling active (`DISTORT_PAONOFF = ON`, `Supply Sag > 0`) to operate; interacts dynamically with power-amp `Master Volume`, `Bias`, and `Negative Feedback` (`Amp-PowerAmp-Speaker-Supply.md`). At `0.0%`, Bias Tremolo is completely bypassed.

### `DISTORT_CBRATIO` — Label: `"Cbratio"` (pid=99, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Cathode Follower / Cathode-Bias dynamic compression ratio (`0.0%` to `100.0%`, linear taper; UI: `CF Ratio` on Advanced / Preamp Dynamics pages) determining the maximum gain-reduction ratio applied once signal exceeds `Cfthresh`.
- **FUNCTIONAL:** Shapes how aggressively the preamp cathode follower clamps dynamic peaks. At `0%`, compression is disabled; moderate values (`25–55%`) deliver organic Marshall/Soldano peak control with intact pick punch; high values (`65–100%`) heavily squeeze dynamics for effortless, singing high-gain sustain and ultra-even legato phrasing.
- **INTERDEPENDENCIES:** Operates directly with `Cbtime` (attack/recovery time), `Cfthresh` (threshold), `Cfclip` (CF compression amount), and `Precomptype` (`AUTHENTIC` vs. `IDEAL`). Reset when switching `Type`.

### `DISTORT_CBTIME` — Label: `"Cbtime"` (pid=100, cont `[1 .. 100 ms]`, log taper)
- **TECHNICAL:** Log-tapered time constant (`1.0 ms` to `100.0 ms`; UI: `CF Time` on Advanced / Preamp Dynamics pages) governing the attack and recovery speed of the cathode-follower / cathode-bias dynamic compression envelope.
- **FUNCTIONAL:** Tunes the tactile "bounce" of preamp compression. Short values (`1–10 ms`) clamp and recover instantly for tight, fast alternate picking and percussive metal chugs (very fast values near `1–2 ms` can introduce slight modulation buzz under heavy bass); medium-to-long values (`15–60 ms`) let the initial pick transient snap through before blooming into spongy vintage sag.
- **INTERDEPENDENCIES:** Directly shapes the envelope of `Cbratio` and `Cfclip` compression above `Cfthresh`, and responds differently under `Precomptype = AUTHENTIC` vs. `IDEAL`. Reset when switching `Type`.

### `DISTORT_HITREBLE` — Label: `"Hitreble"` (pid=103, cont `[-12 .. 12 dB]`, linear taper)
- **TECHNICAL:** Post-preamp high-frequency shelving filter (`-12.0 dB` to `+12.0 dB`, linear taper; UI: `Bright` shelving knob — historically also labeled `High Treble` / `Hi Treble`) inserted between the preamp output and the power amp. Originally designed to replicate the physical `Presence` control on the Mesa/Boogie Triaxis preamp (which acts as a high-frequency cut shelf: Triaxis `10` = `0 dB`, lower settings cut toward `-12 dB`).
- **FUNCTIONAL:** Adds top-end "zing," air, and pick sparkle (`+1.0` to `+4.5 dB`) or gently tames upper-end harshness (`-1.5` to `-6.0 dB`) uniformly at *any* `Drive` setting — without altering passive tone-stack midrange interaction or suffering the `Drive`-dependent taper of the `Bright Cap`.
- **INTERDEPENDENCIES:** Completely independent of `Bright` (`DISTORT_BRIGHT`) and `Bright Cap` (`DISTORT_BRIGHTCAP`). Works alongside `High Cut` (`DISTORT_HICUT`, low-pass roll-off) and `Prepresence` (`DISTORT_PREPRESENCE`) before hitting the power amp. Defaults to `0.0 dB` on most amps (or model-authentic negative cut on Triaxis presets).

### `DISTORT_INDYNAMICS` — Label: `"Indynamics"` (pid=105, cont `[-10 .. 10]`, linear taper)
- **TECHNICAL:** Bipolar real-time dynamics processor (`-10.0` to `+10.0`, linear taper, neutral = `0.0`; UI: `Input Dynamics` on the Dynamics page) inserted immediately at the Amp block input ahead of the preamp gain stages. Negative values apply upward/downward input compression; positive values apply dynamic expansion.
- **FUNCTIONAL:** One of the most musical "feel" tools on the FM9. Dial **negative** (`-1.5` to `-4.5`) to compress incoming guitar dynamics for silky legato leads, country chicken-pickin' snap, or effortless sustain without adding a Compressor block; dial **positive** (`+1.5` to `+4.5`) to expand pick transients, making vintage crunch and clean amps feel dramatically punchier, crunchier, and more touch-responsive under your right hand. Avoid extremes (`<-7` or `>+7`) unless intentional pumping or transient clipping is desired.
- **INTERDEPENDENCIES:** Directly scales instantaneous signal level feeding `Trim`, `Boost`, `Drive`, and the entire triode/cathode-follower chain — positive expansion pushes peak pick attacks deeper into preamp breakup while letting quiet notes clean up dramatically faster.

### `DISTORT_SATDRIVE` — Label: `"Saturation Drive"` (pid=111, cont `[1 .. 10]`, linear taper)
- **TECHNICAL:** Drive intensity (`1.00` to `10.00`, linear taper; default typically `4.00`; UI: `Saturation Drive` on the Preamp page) feeding the simulated Jose Arredondo / zener-diode clipping circuit between the preamp and tone stack.
- **FUNCTIONAL:** Fine-tunes how aggressively the Saturation Mod clamps and saturates the signal. Low values (`1.5–3.0`) add subtle harmonic hair and gentle pick-attack tightening; sweet-spot values (`3.5–5.5`) deliver classic 80s hot-rodded Marshall grind, singing sustain, and effortless harmonics; high values (`6.5–10.0`) push the zener diodes into dense, heavily compressed fuzz-edged high gain.
- **INTERDEPENDENCIES:** Strictly gated by `Saturation Switch` (`DISTORT_SATSWITCH`) — completely inaudible when `Saturation Switch = OFF`, active in both `ON` (Authentic) and `ON (IDEAL)` modes. Higher `Drive` or `Boost` upstream pushes `Saturation Drive` harder into clipping.

### `DISTORT_TRIODE2RATIO` — Label: `"Triode2ratio"` (pid=112, cont `[0 .. 200 %]`, linear taper)
- **TECHNICAL:** Final preamp triode (`Triode 2`) dynamic bias-excursion scaling ratio (`0.0%` to `200.0%`, linear taper; `100%` = stock schematic magnitude) controlling how far `Triode 2`'s operating bias shifts when heavy peaks drive its grid positive into grid conduction.
- **FUNCTIONAL:** Adjusts the organic breathing, bounce, and dynamic harmonic shift of the final preamp clipping stage. Lowering toward `0–40%` locks `Triode 2` to a rigid static bias for ultra-tight, surgical modern metal palm-mutes with zero blocking-distortion smudge; `80–120%` preserves authentic lively tube bloom; pushing `140–200%` exaggerates spongy sag and asymmetrical dynamic swell (at extreme levels, introducing vintage blocking-distortion choke on heavy low strings).
- **INTERDEPENDENCIES:** Directly gates `Triode2extime` (`DISTORT_TRIODE2EXTIME`) and `Triode2rectime` (`DISTORT_TRIODE2RECTIME`) — both time constants are inaudible at `Triode2ratio = 0%`. Shifts dynamically around the resting bias set by `Offset 2` (`DISTORT_OFFSET2`) and is heavily excited by low-frequency energy passing `Low Cut Freq` and `Wshpf`.

### `DISTORT_TRIODE2EXTIME` — Label: `"Triode2extime"` (pid=113, cont `[0.1 .. 100 ms]`, log taper)
- **TECHNICAL:** Log-tapered bias-excursion charging/attack time constant (`0.10 ms` to `100.00 ms`) for the final preamp triode (`Triode 2`), modeling how rapidly the virtual interstage coupling capacitor charges and pulls the grid bias away from rest during grid conduction.
- **FUNCTIONAL:** Controls transient grip when `Triode 2` clips hard. Very fast times (`0.1–2.5 ms`) shift bias almost instantaneously on pick impact, compressing the attack tightly; slower times (`8–40 ms`) let the crisp pick transient punch through cleanly before the tube blooms into dynamic bias shift and sustain.
- **INTERDEPENDENCIES:** Directly gated by `Triode2ratio` (`DISTORT_TRIODE2RATIO`) — has no audible effect when `Triode2ratio = 0%`. Pairs with `Triode2rectime` (`DISTORT_TRIODE2RECTIME`) to define the complete attack-and-release envelope of preamp grid-conduction dynamics.

### `DISTORT_TRIODE2RECTIME` — Label: `"Triode2rectime"` (pid=114, cont `[0.2 .. 200 ms]`, log taper)
- **TECHNICAL:** Log-tapered bias-excursion recovery/discharge time constant (`0.20 ms` to `200.00 ms`) for the final preamp triode (`Triode 2`), modeling how quickly accumulated grid-conduction charge bleeds off through the grid-leak resistor back to the quiescent bias (`Offset 2`).
- **FUNCTIONAL:** Governs note-to-note recovery and vintage "blocking" feel. Fast recovery (`1–15 ms`) snaps the tube instantly back to full headroom between fast alternate-picked notes and staccato palm-mutes; moderate-to-slow recovery (`25–120 ms`) creates lush, chewy, breathing bloom on sustained chords and leads (very slow recovery under heavy bass can audibly "choke" or dip briefly right after a massive power chord).
- **INTERDEPENDENCIES:** Directly gated by `Triode2ratio` (`DISTORT_TRIODE2RATIO` > `0%`) and paired with `Triode2extime` (`DISTORT_TRIODE2EXTIME`). Lowering input bass via `Low Cut Freq` (`DISTORT_HPFREQ`) or `Wshpf` reduces how deeply `Triode 2` enters excursion in the first place.

### `DISTORT_PRECOMPTYPE` — Label: `"Precomptype"` (pid=117, enum, 2 options)
- **TECHNICAL:** Two-mode selector (`AUTHENTIC`, `IDEAL`; UI: `Preamp Comp Type` on the Preamp / Dynamics page) choosing the mathematical algorithm used to compute preamp / cathode-follower dynamic compression.
- **FUNCTIONAL:** Switch between classic tube squish (`AUTHENTIC`) for bold, loose vintage rock/blues bounce and focused precision (`IDEAL`) for tight, articulate modern high-gain tracking where bloated bass compression gets in the way.
- **INTERDEPENDENCIES:** Directly governs the tonal and low-end behavior of `Cfclip`, `Cfthresh`, `Cbratio`, and `Cbtime`. Noticeable primarily when cathode-follower / preamp compression is active (`Cfclip > 0`).
- **ENUM VALUES:**
  - **`AUTHENTIC`** (ordinal 0):
    - *Technical:* Models the full nonlinear, impedance-loaded compression physics of a physical vacuum-tube cathode follower, including natural low-end bloom and harmonic intermodulation.
    - *Functional:* Bolder, warmer, slightly looser vintage feel — best for classic Plexi, JCM800, blues-rock, and organic singing leads.
  - **`IDEAL`** (ordinal 1):
    - *Technical:* Mathematically linearized, idealized dynamic compression model that delivers smooth gain leveling without low-frequency intermodulation bloat.
    - *Functional:* Tighter bass, sharper pick focus, and cleaner chord definition — ideal for modern metal rhythm, tight djent chugs, and articulate fusion leads.

### `DISTORT_TRIODE1RATIO` — Label: `"Triode1ratio"` (pid=118, cont `[-200 .. 200 %]`, linear taper)
- **TECHNICAL:** Bipolar dynamic bias-excursion and stage-interaction scaling ratio (`-200.0%` to `+200.0%`, linear taper) for the penultimate preamp triode (`Triode 1`), governing both the magnitude and polarity of dynamic operating-point shift before the signal hits `Triode 2`.
- **FUNCTIONAL:** Fine-tunes early-stage dynamic compression and harmonic symmetry. Near `0%`, `Triode 1` tracks cleanly without dynamic bias drift; positive values (`+40%` to `+130%`) impart authentic warm interstage tube compression and dynamic harmonic swell; negative values (`-40%` to `-150%`) invert the excursion polarity relative to `Offset 1`, subtly reshaping even/odd transient bite and attack tightness for custom sound design.
- **INTERDEPENDENCIES:** Operates around `Offset 1` (`DISTORT_OFFSET1`) and feeds directly into `Wshpf`/`Wslpf` and `Triode 2` (`Offset 2`, `Triode2ratio`). Reset to the modeled amp's factory calibration when switching `Type`.

### `DISTORT_CFHARDNESS` — Label: `"Cfhardness"` (pid=119, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Cathode Follower clipping knee-hardness parameter (`0.00` to `10.00`, linear taper; UI: `CF Hardness` on the Preamp / Advanced page) controlling the sharpness, warmth, and overtone-decay contour of distortion generated inside the virtual cathode follower stage.
- **FUNCTIONAL:** Fine-tunes the grain of cathode-follower breakup on Marshalls, Soldanos, Friedmans, and Rectifiers. Lower values (`1.5–4.5`) produce softer, rounder, warmer distortion with silky note decay; higher values (`6.0–9.0`) create a sharper, edgier clipping knee with more bite and cutting upper-mid presence.
- **INTERDEPENDENCIES:** Works in concert with `Cfclip` (compression/clipping depth), `Cfgrid` (grid-conduction character), `Cfthresh`, `Cbratio`, and `Cbtime`. Primarily audible on models featuring an active cathode follower (`Cfclip > 0`). Reset when switching `Type`.

### `DISTORT_BOOSTLVL` — Label: `"Boost Level"` (pid=128, cont `[0 .. 24 dB]`, linear taper)
- **TECHNICAL:** Gain boost magnitude (`0.00 dB` to `24.00 dB`, linear taper; typical default `12.00 dB`; UI: `Boost Level` on the Preamp page) applied at the preamp input whenever `Boost` (`DISTORT_BOOST`) is `ON`, shaped by `Boost Type` (`DISTORT_BOOSTTYPE`).
- **FUNCTIONAL:** Dial `4.0–8.0 dB` for subtle edge-of-breakup lift or tightening a high-gain amp without drowning note clarity; `10.0–14.0 dB` reproduces the classic "overdrive pedal Drive=0, Level=max" high-gain tightening standard; `16.0–24.0 dB` slams low-gain Plexi, Bassman, or AC30 inputs deep into roaring saturation.
- **INTERDEPENDENCIES:** Strictly gated by `Boost` (`DISTORT_BOOST = ON`) and tonally shaped by `Boost Type` (`DISTORT_BOOSTTYPE`). Even at `Boost Level = 0.00 dB`, engaging `Boost = ON` still applies the selected `Boost Type`'s EQ curve (useful for pure pre-distortion tonal tightening with zero added gain!).

### `DISTORT_BOOSTTYPE` — Label: `"Boost Type"` (pid=129, enum, 15 options)
- **TECHNICAL:** Fifteen-option pre-distortion EQ/voicing selector (`NEUTRAL`, `T808`, `T808 MOD`, `SUPER OD`, `FULL OD`, `AC BOOST`, `SHIMMER`, `FAS BOOST`, `GRINDER`, `TREBLE BOOST`, `MID BOOST`, `CC BOOST`, `SHRED BOOST`, `RCB BOOST`, `JP IIC+ SHRED`; UI: `Boost Type` on the Preamp page) replicating the linear frequency-shaping curves of classic stompbox overdrives/boosters (set with pedal Drive=0, Level=up) and custom amp-boost circuits ahead of V1, with zero pedal diode clipping and zero Drive-block CPU overhead.
- **FUNCTIONAL:** Match the boost curve to your amp and guitar: `T808` / `SUPER OD` for classic tight metal/hard rock, `GRINDER` / `JP IIC+ SHRED` for surgical modern high-gain, `TREBLE BOOST` / `SHIMMER` for dark vintage non-master amps, `CC BOOST` / `MID BOOST` for cutting solos, and `NEUTRAL` / `RCB BOOST` / `FAS BOOST` for transparent level pushing.
- **INTERDEPENDENCIES:** Strictly gated by `Boost` (`DISTORT_BOOST = ON`) and scaled in gain by `Boost Level` (`DISTORT_BOOSTLVL`). Because it sits before V1 clipping, bass-cutting boosts (`T808`, `SUPER OD`, `GRINDER`, `TREBLE BOOST`) stack with `Low Cut Freq` (`DISTORT_HPFREQ`) and `Cut` (`DISTORT_CUT`) — avoid over-cutting low end with all three simultaneously.
- **ENUM VALUES:**
  - **`NEUTRAL`** (ordinal 0):
    - *Technical:* Completely flat, uncolored frequency response providing pure clean level gain ahead of V1 (the sole boost type on legacy Axe-Fx II/AX8 units).
    - *Functional:* Choose when you love the amp's exact native EQ and simply want a footswitchable gain/saturation push for leads or hotter crunch.
  - **`T808`** (ordinal 1):
    - *Technical:* Pre-amp EQ transfer curve of a classic Ibanez TS808/TS9 Tube Screamer — tight low-frequency roll-off, pronounced ~720 Hz midrange hump, and gentle top-end smoothing.
    - *Functional:* The industry-standard tightener for Rectifiers, Marshalls, 5150s, and Soldanos — instantly kills bass flub and focuses palm-mutes and lead mids.
  - **`T808 MOD`** (ordinal 2):
    - *Technical:* Modified Tube Screamer frequency curve featuring slightly extended low-end passband and a smoother, less nasal midrange peak than stock `T808`.
    - *Functional:* Choose when `T808` feels slightly too thin or honky on single-coils or bright amps, preserving warmer body while still tightening lows.
  - **`SUPER OD`** (ordinal 3):
    - *Technical:* Input EQ contour modeled after the Boss SD-1 Super OverDrive — steeper bass trim and a slightly higher, edgier upper-midrange peak than `T808`.
    - *Functional:* Classic 1980s hard-rock and Zakk Wylde / hot-rodded JCM800 weapon; delivers sharper pick attack and nastier upper-mid cut than `T808`.
  - **`FULL OD`** (ordinal 4):
    - *Technical:* Frequency-shaping contour modeled after the Fulltone Fulldrive 2 overdrive circuit — broader, warmer midrange emphasis with fuller bass retention.
    - *Functional:* Smooth, open, musical boost for blues-rock rhythms, edge-of-breakup Fender/Vox pushes, and fat singing leads.
  - **`AC BOOST`** (ordinal 5):
    - *Technical:* EQ profile based on the Xotic AC Booster — warm, wide-bandwidth boost with rich lower-mid body and smooth upper-treble sheen.
    - *Functional:* Thickens thin pickups and adds open, amp-like warmth to classic rock and fusion tones without aggressive mid-honk.
  - **`SHIMMER`** (ordinal 6):
    - *Technical:* Fractal Audio custom upper-harmonic boost curve voiced specifically for non-master-volume vintage amplifiers.
    - *Functional:* Adds airy sparkle, crisp presence, and un-scooped push to dark Plexis, JTM45s, Tweed Bassmans, and Vox AC15/AC30 models.
  - **`FAS BOOST`** (ordinal 7):
    - *Technical:* Fractal Audio proprietary clean-boost filter contour combining tight sub-bass control with a smooth, slightly dark upper register.
    - *Functional:* Ultra-versatile, transparent, full-bodied boost that tightens high-gain amps and fattens clean/crunch models without harsh fizz.
  - **`GRINDER`** (ordinal 8):
    - *Technical:* Modeled after the Fortin Grind boost pedal — aggressive low-end high-pass tightening paired with fierce upper-mid/presence articulation ("6RIND" contour).
    - *Functional:* Premier modern metal and extended-range (7-/8-string) djent boost; makes even massive, loose amps track with razor-sharp percussive attack.
  - **`TREBLE BOOST`** (ordinal 9):
    - *Technical:* Classic Dallas Rangemaster treble-booster curve heavily attenuating low frequencies while strongly emphasizing upper-mids and treble.
    - *Functional:* Transforms dark vintage British amps (AC30, Plexi, Laney) into snarling Brian May, Tony Iommi, or Rory Gallagher upper-mid crunch machines.
  - **`MID BOOST`** (ordinal 10):
    - *Technical:* Fractal custom midrange-peaking boost curve focused squarely in the guitar's vocal mix band.
    - *Functional:* Ideal lead-scene toggle — pushes solos forward through dense rhythm guitars and cymbals with minimal raw dB volume jump.
  - **`CC BOOST`** (ordinal 11):
    - *Technical:* Custom Parametric-EQ-derived boost curve created by Fractal educator Cooper Carter and codified by Cliff Chase — clean bass trim with an articulate upper-mid/presence lift.
    - *Functional:* Elevates single-coil pickups to humbucker authority and gives rock/blues leads open, effortless harmonic bloom and clarity.
  - **`SHRED BOOST`** (ordinal 12):
    - *Technical:* High-gain tightening curve emphasizing upper-midrange pick articulation and controlled bass without hollowing out core mids.
    - *Functional:* Built for fast shred picking, tight neoclassical runs, and articulated high-gain legato where every note must pop distinctly.
  - **`RCB BOOST`** (ordinal 13):
    - *Technical:* Modeled after the Xotic RC Booster — near-transparent, wide-bandwidth clean boost imparting subtle harmonic gloss and low-end solidity.
    - *Functional:* Best "always-on" or transparent lead enhancer when you want thicker harmonic richness and sparkle without altering your amp's core EQ signature.
  - **`JP IIC+ SHRED`** (ordinal 14):
    - *Technical:* Models the physical "Shred" voicing switch from John Petrucci's Mesa/Boogie JP-2C amplifier — tightens pre-distortion bass and adds focused upper-mid harmonic sizzle.
    - *Functional:* Authentic Petrucci Mark IIC+ rhythm aggression and razor-sharp lead cut, and an extraordinary modern tightener on any Mesa Mark or high-gain amp model.

### `DISTORT_PREPRESENCE` — Label: `"Prepresence"` (pid=137, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Preamp-section high-frequency presence control (`0.00` to `10.00`, linear taper; UI: `Preamp Presence`) operating inside the preamp circuit upstream of the power amp and master volume. *(Distinct from power-amp negative-feedback `Presence`, pid 30, which lives in `Amp-PowerAmp-Speaker-Supply.md`.)*
- **FUNCTIONAL:** Modeled for rack preamps and specialized amplifier circuits that incorporate dedicated preamp-side presence contouring. Raising `Prepresence` injects sharp upper-mid bite, pick articulation, and harmonic edge *before* the power tubes — allowing those enhanced highs to saturate warmly through the power stage; lowering it darkens and smooths the feed entering the power amp.
- **INTERDEPENDENCIES:** Works upstream of power-amp `Presence`, `Master Volume`, and `NFB`. Interacts with `High Cut` (`DISTORT_HICUT`) and `Hitreble` (`DISTORT_HITREBLE`) at the preamp-to-power-amp handoff; active/prominent primarily on models utilizing preamp presence architecture, and freely usable as a pre-power-amp high-end shaper.

### `DISTORT_PLATEDIODE` — Label: `"Platediode"` (pid=143, enum, 2 options)
- **TECHNICAL:** Binary toggle (`OFF`, `ON`; UI: `Plate Suppressor Diodes`) modeling high-voltage flyback/snubber suppressor diodes wired across tube plates (a signature circuit detail of boutique amplifiers like the Trainwreck Express) to clamp inductive kickback undershoot and high-frequency voltage spikes.
- **FUNCTIONAL:** Automatically enabled on amp models whose physical schematics include plate suppressor diodes (such as Trainwreck Express models) and disabled by default on standard Fender/Marshall/Mesa designs. Manually toggling `Platediode = ON` on any high-gain or edge-of-breakup model subtly rounds sharp pick transients, noticeably cuts high-frequency "fizz" under close-miked cabinet IRs, and yields a smoother, more controlled upper-harmonic feel.
- **INTERDEPENDENCIES:** Most noticeable when driving the virtual amp moderately to heavily into saturation and monitoring through bright, close-miked IRs. Reset to the amp model's authentic factory state whenever `Type` is changed.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Open-plate tube operation with no plate-suppressor diode clamping; full inductive transients and raw upper harmonics pass freely.
    - *Functional:* Authentic default for most vintage and modern amplifiers — preserves unrestrained bite, raw harmonic edge, and open transient snap.
  - **`ON`** (ordinal 1):
    - *Technical:* Engages virtual plate-suppressor (snubber/flyback) diodes to clamp severe negative voltage undershoot and suppress high-frequency kickback harmonics.
    - *Functional:* Authentic Trainwreck Express behavior, and a clean deep-edit trick on any amp to curb close-mic IR fizz and smooth harsh upper-harmonic transients without dulling core treble.

---

## 4. Interactions Summary

| Interaction Axis | Involved Parameters | Engineering / Musical Takeaway |
| :--- | :--- | :--- |
| **Tone Stack Topology vs. Saturation** | `DISTORT_TONELOC`, `DISTORT_TONETYPE`, `DISTORT_BASS`, `DISTORT_MID`, `DISTORT_TREBLE` | In `PRE`/`PRE-MID` passive stacks (Fender, Mesa Mark), `Bass` drives low-end mud into distortion and `Treble` dominates gain/tightness (`Bass 0.5–2.5`, `Treble 7–8.5` for tight Mark leads). In `POST` stacks (Marshall, Soldano, Friedman, Rectifier), TMB shapes already-distorted harmonics. Switch `Tonetype = ACTIVE` for independent ±12 dB bands flat at `5.0`, or `Toneloc = END` for post-power-amp EQ. |
| **Gain Staging & Bright Cap Taper** | `DISTORT_DRIVE`, `DISTORT_TRIM`, `DISTORT_BRIGHT`, `DISTORT_BRIGHTCAP` | `Bright Cap` bridges the `Drive` pot wiper — maximum sparkle/bite at `Drive = 1.5–4.0`, tapering to zero at `Drive = 10.0`. Use `Trim` (`0.1..10`) to scale gain cleanly (±20 dB) without altering the `Drive`/Bright Cap frequency contour. |
| **Front-End Tightening Stack** | `DISTORT_BOOST`, `DISTORT_BOOSTTYPE`, `DISTORT_BOOSTLVL`, `DISTORT_HPFREQ`, `DISTORT_CUT`, `DISTORT_DEFINITION`, `DISTORT_WSHPF` | All shape frequencies *before* heavy clipping. Avoid blindly stacking `Cut = ON` + `GRINDER` + `Low Cut Freq = 200 Hz` + high `Definition` (which thins out tone); pick one primary bass tightener (`T808`/`GRINDER` or `Low Cut Freq = 90–140 Hz`) and fine-tune weight with `Definition` or `Wshpf`. |
| **Saturation Mod vs. Output Level** | `DISTORT_SATSWITCH`, `DISTORT_SATDRIVE`, `DISTORT_DRIVE` | `ON` (Authentic) models Jose-mod zener insertion-loss volume drop; `ON (IDEAL)` keeps full output punch into the power amp. `Saturation Drive` (`1..10`) is completely inactive when `Saturation Switch = OFF`. |
| **Dual-Gain & Jumped Channels** | `DISTORT_DRIVETYPE`, `DISTORT_DRIVE`, `DISTORT_DRIVE2` | `Overdrive` (`DISTORT_DRIVE2`) is active only for `DUAL` (Mark/ODS), `JUMPED *` (Plexi/Bassman/Hiwatt/Tweed), and `TWEED` (interactive unused-pot loading), and inactive for `NORMAL`. |
| **Preamp Triode & CF Feel** | `DISTORT_PRETUBETYPE`, `DISTORT_OFFSET1`/`2`, `DISTORT_HARDNESS2`, `DISTORT_TRIODE1RATIO`, `DISTORT_TRIODE2*`, `DISTORT_CF*`, `DISTORT_CB*`, `DISTORT_PRECOMPTYPE`, `DISTORT_INDYNAMICS` | Lower `Cfclip` + `Precomptype = IDEAL` + lower `Triode2ratio` + positive `Indynamics` = surgical, punchy modern attack. Higher `Cfclip` + `Precomptype = AUTHENTIC` + moderate `Triode2ratio`/`Triode2rectime` + negative `Indynamics` + `12AX7A RCA`/`ECC803S` = liquid, chewy vintage sustain. |
| **High-Frequency Fizz Control** | `DISTORT_WSLPF`, `DISTORT_HICUT`, `DISTORT_HITREBLE`, `DISTORT_PREPRESENCE`, `DISTORT_PLATEDIODE` | `Wslpf` smooths harmonics *inside* the preamp clipping stages; `High Cut` (LPF) and `Hitreble` (±12 dB shelf) tame brightness *between* preamp and power amp; `Platediode = ON` snubs upper-harmonic transient spikes without losing treble presence. |
| **Amp Bias Tremolo & Cross-Split Dependencies** | `DISTORT_TREMFREQ`, `DISTORT_TREMDEPTH`, `DISTORT_CLARITY` | `Tremfreq`/`Tremdepth` modulate power-tube bias directly (naturally self-ducking), requiring Power Amp Modeling ON (`Supply Sag > 0`). `Clarity` weights the Output Compressor sidechain (`DISTORT_COMPRESSION` in `Amp-EQ-Dynamics-Output.md`) and is inaudible when Output Comp = `0`. |

---

## 5. Recipes (Concrete FM9 FW 13.00 Settings)

### Recipe 1: Tight Mesa Mark IIC+ Modern Metal Rhythm (Pre-Distortion Stack Mastery)
- **Source Lineage:** Yek's Guide to the Fractal Audio Amp Models; Fractal Audio Wiki (Mesa Mark topology); John Petrucci JP-2C Shred workflow.
- **Settings:**
  - `Type = USA MK IIC+ Bright`
  - `Drive = 7.50`
  - `Overdrive = 7.20`
  - `Bass = 1.20`
  - `Mid = 3.50`
  - `Treble = 7.80`
  - `Toneloc = PRE` *(model default)*
  - `Boost = ON`
  - `Boost Type = JP IIC+ SHRED`
  - `Boost Level = 6.00 dB`
  - `Low Cut Freq = 95 Hz`
  - `High Cut = 8200 Hz`
  - *(Pair with Amp Output Graphic EQ "5-Band Mark" V-curve to restore post-preamp low-end weight and scoop 750 Hz.)*
- **Why it works:** Because the Mark tone stack sits *before* distortion (`PRE`), keeping `Bass` near `1.20` prevents low-end mud from choking the cascaded triodes while high `Treble` (`7.80`) maximizes tight harmonic gain; `JP IIC+ SHRED` at `+6 dB` adds crisp pick-attack sizzle without thinness, and the post-preamp Graphic EQ puts massive punch back cleanly.

### Recipe 2: Hot-Rodded Jose / "Brown Sound" Plexi Crunch
- **Source Lineage:** Cliff Chase Saturation Switch Tech Notes; Leon Todd Plexi/Brown Sound tips; Yek's Guide.
- **Settings:**
  - `Type = Plexi 50W High 1`
  - `Drive = 6.20`
  - `Trim = 1.15`
  - `Bass = 2.00`
  - `Mid = 7.50`
  - `Treble = 6.80`
  - `Bright = ON`
  - `Bright Cap = 1000 pF`
  - `Cut = ON`
  - `Saturation Switch = ON (IDEAL)`
  - `Saturation Drive = 4.20`
  - `Cfclip = 0.45`
  - `Cfhardness = 5.50`
  - `Precomptype = AUTHENTIC`
- **Why it works:** Trimming `Bright Cap` from stock 4700/5000 pF down to `1000 pF` keeps Marshall bite crisp without ice-pick harshness, `Cut = ON` plus low `Bass` (`2.00`) eliminates classic Plexi low-end flub, and `Saturation Switch = ON (IDEAL)` adds Jose Arredondo zener-diode harmonic compression and singing pinch harmonics without the authentic volume drop.

### Recipe 3: Boosted JCM800 Tight 80s Hard-Rock & Metal Rhythm
- **Source Lineage:** Fractal Audio Blocks Guide; Leon Todd & Cooper Carter Input Boost guides.
- **Settings:**
  - `Type = Brit 800 2204 High`
  - `Drive = 6.80`
  - `Trim = 1.10`
  - `Bass = 4.50`
  - `Mid = 6.50`
  - `Treble = 5.80`
  - `Bright = ON`
  - `Bright Cap = 470 pF`
  - `Boost = ON`
  - `Boost Type = SUPER OD`
  - `Boost Level = 12.00 dB`
  - `Low Cut Freq = 105 Hz`
  - `High Cut = 7600 Hz`
  - `Precomptype = IDEAL`
  - `Definition = 1.20`
- **Why it works:** The post-distortion Marshall tone stack thrives on a pre-distortion Boss SD-1 (`SUPER OD`) mid-bite curve and `Low Cut Freq = 105 Hz` to tighten palm-mutes before V1, while `Precomptype = IDEAL` locks down cathode-follower bass bloom so fast rhythms stay ferocious and articulate.

### Recipe 4: Glassy Blackface Edge-of-Breakup with Self-Ducking Bias Tremolo
- **Source Lineage:** Fractal Audio Wiki (Amp Block Bias Tremolo & Input Dynamics); FM9 Owner's Manual.
- **Settings:**
  - `Type = Deluxe Verb Vibrato`
  - `Drive = 4.60`
  - `Trim = 0.85`
  - `Bass = 4.20`
  - `Mid = 5.60`
  - `Treble = 6.20`
  - `Bright = ON`
  - `Bright Cap = 47 pF`
  - `Fat = OFF`
  - `Pretubetype = 7025`
  - `Indynamics = 2.50`
  - `Tremfreq = 4.20 Hz`
  - `Tremdepth = 55.0 %`
  - *(Requires Power Amp Modeling ON / `Supply Sag > 0`.)*
- **Why it works:** Lowering `Trim` to `0.85` with a `7025` preamp tube preserves crisp Fender chime while positive `Indynamics = 2.50` makes hard pick attacks bloom dynamically into edge-of-breakup crunch; modulating power-tube bias (`Tremdepth = 55%`) produces organic self-ducking pulse that stays out of the way of transients and swells smoothly on ringing chords.

### Recipe 5: Thick Single-Coil Singing Lead (Fat Switch + CC Boost + Input Compression)
- **Source Lineage:** Cooper Carter CC Boost & Amp Preamp masterclass tips; Fractal Audio Wiki.
- **Settings:**
  - `Type = Brit JM45` *(or `Class-A 30W TB`)*
  - `Drive = 5.50`
  - `Bass = 3.80`
  - `Mid = 6.80`
  - `Treble = 5.40`
  - `Fat = ON`
  - `Tonefreq = 450 Hz`
  - `Boost = ON`
  - `Boost Type = CC BOOST`
  - `Boost Level = 10.00 dB`
  - `Indynamics = -2.50`
  - `Hardness 2 = 4.50`
  - `Offset 2 = 0.20`
  - `Platediode = ON`
- **Why it works:** `Fat = ON` and lowered `Tonefreq` (`450 Hz`) add vocal lower-mid girth to thin Strat/Tele pickups, `CC BOOST` lifts singing upper-mid clarity, negative `Indynamics` (`-2.50`) smooths legato phrasing without a separate Compressor block, and `Offset 2 = 0.20` + `Platediode = ON` yield warm even-harmonic sustain free of close-mic fizz.

### Recipe 6: Jumped Vintage 59 Bassguy / Plexi Dual-Channel Blend
- **Source Lineage:** Yek's Guide to the Fractal Audio Amp Models; Fractal Audio Forum Jumped Plexi/Bassman threads.
- **Settings:**
  - `Type = 59 Bassguy Bright` *(or `Plexi 50W Jumped` with `Drivetype = JUMPED BASSMAN` / `JUMPED PLEXI`)*
  - `Drive = 6.50` *(Bright / High Treble channel)*
  - `Overdrive = 3.80` *(Normal channel)*
  - `Bass = 2.50`
  - `Mid = 7.00`
  - `Treble = 6.40`
  - `Bright = ON`
  - `Bright Cap = 2200 pF`
  - `Cut = ON`
  - `Low Cut Freq = 85 Hz`
  - `Pretubetype = 12AX7A RCA`
- **Why it works:** Blending a driven Bright channel (`6.50`) with a conservative Normal channel (`3.80`) fills out the thin upper-mid bark of a vintage 4-input amp with woody chest punch, while `Cut = ON`, `Low Cut Freq = 85 Hz`, and `12AX7A RCA` keep the classic tweed/Plexi roar tight and organically warm.

### Recipe 7: Surgical 7-/8-String Modern Metal / Djent Rhythm
- **Source Lineage:** Fractal Audio Forum (Fortin Grind / Grinder Boost & high-gain tightening threads); Cliff Chase preamp dynamics notes.
- **Settings:**
  - `Type = PVH 6160` *(or `Recto2 Red Modern`)*
  - `Drive = 5.00`
  - `Trim = 0.90`
  - `Bass = 3.60`
  - `Mid = 6.20`
  - `Treble = 6.50`
  - `Boost = ON`
  - `Boost Type = GRINDER`
  - `Boost Level = 14.00 dB`
  - `Low Cut Freq = 155 Hz`
  - `Wshpf = 140 Hz`
  - `Definition = 2.50`
  - `Precomptype = IDEAL`
  - `Triode2ratio = 35.0 %`
  - `Triode2rectime = 4.0 ms`
  - `High Cut = 7200 Hz`
- **Why it works:** `GRINDER` paired with `Low Cut Freq = 155 Hz`, interstage `Wshpf = 140 Hz`, and `Definition = 2.50` removes low-B/F# sub-mud before every clipping stage, while dialing back `Triode2ratio` (`35%`) with fast `Triode2rectime` (`4 ms`) and `Precomptype = IDEAL` eliminates blocking-distortion smear on staccato syncopated palm-mutes.

### Recipe 8: Chimey Boutique EF86 Pentode + Rangemaster Treble-Boost Crunch
- **Source Lineage:** Fractal Audio Wiki (`Preamp Tube Type` EF86 & `Treble Boost`); Brian May / vintage Vox AC15/AC30 lineage.
- **Settings:**
  - `Type = Class-A 15W TB` *(or `Class-A 30W`)*
  - `Drive = 5.20`
  - `Bass = 3.80`
  - `Mid = 6.00`
  - `Treble = 5.80`
  - `Pretubetype = EF86`
  - `Boost = ON`
  - `Boost Type = TREBLE BOOST`
  - `Boost Level = 9.00 dB`
  - `Hitreble = -1.50 dB`
  - `Hardness 2 = 6.50`
  - `Platediode = ON`
- **Why it works:** Swapping to the gain-normalized `EF86` pentode model imparts unmistakable woody, compressed British midrange grit, `TREBLE BOOST` slashes wooly lows and pushes singing upper-mid harmonics into the Vox preamp, and `Hitreble = -1.50 dB` + `Platediode = ON` keep top-end chime vocal rather than piercing.

---

## 6. Source Discrepancies (FW 13.00 Hardware Catalog vs. 2023 Blocks Guide & UI Labels)

1. **Internal DSP Prefix (`DISTORT_*`):** The FM9 FW 13.00 binary catalog preserves Fractal's legacy `DISTORT_*` symbol prefix for the Amp block (`AMP`). Several catalog labels reflect internal DSP names rather than FM9-Edit / Blocks Guide UI titles:
   - `DISTORT_HITREBLE` (`Hitreble`, `-12..12 dB`) appears in FM9-Edit / Blocks Guide as the post-preamp **`Bright`** shelving knob (historically *High Treble* — distinct from the `Bright` switch `DISTORT_BRIGHT`).
   - `DISTORT_OFFSET2` (`Offset 2`, `-1..1`) maps to **`Preamp Bias`**; `DISTORT_HARDNESS2` (`Hardness 2`, `0..10`) maps to **`Preamp Tube Hardness`** (formerly *Triode Hardness*); `DISTORT_TONEFREQ` maps to **`Tone Stack Freq`**; `DISTORT_TONELOC` maps to **`Tone Stack Location`**; `DISTORT_TONETYPE` maps to **`Tone Stack Type`**; `DISTORT_TRIM` maps to **`Input Trim`**; `DISTORT_PLATEDIODE` maps to **`Plate Suppressor Diodes`**.
   - `DISTORT_CFCLIP` / `DISTORT_CBRATIO` / `DISTORT_CBTIME` / `DISTORT_CFGRID` / `DISTORT_CFHARDNESS` / `DISTORT_PRECOMPTYPE` correspond to the **Cathode Follower** / **Preamp Comp** suite (`CF Compression`, `CF Ratio`, `CF Time`, `CF Grid Clipping`, `CF Hardness`, `Preamp Comp Type`); older 2023 Blocks Guide revisions group or hide individual CF/Triode time-constant and waveshaper parameters (`DISTORT_WSLPF`, `DISTORT_WSHPF`, `DISTORT_OFFSET1`, `DISTORT_CLIPTYPE2`, `DISTORT_DRIVETYPE`, `DISTORT_CFTHRESH`, `DISTORT_TRIODE1RATIO`, `DISTORT_TRIODE2*`) that remain live in the FW 13.00 binary parameter catalog.
2. **Cross-Split Catalog Placement:** `DISTORT_CLARITY` (`Clarity`, `0.1..10`) controls the **Output Comp Clarity** sidechain detector paired with `DISTORT_COMPRESSION`/`DISTORT_THRESHOLD` (documented in `Amp-EQ-Dynamics-Output.md`), and `DISTORT_TREMFREQ`/`DISTORT_TREMDEPTH` control power-tube **Bias Tremolo** (requiring Power Amp Modeling ON from `Amp-PowerAmp-Speaker-Supply.md`); both are documented here because they belong to the authoritative `AMP` `preamp` split.
3. **FW 13.00 Inventory Growth:** The 2023 Blocks Guide predates FW 13.00 additions — FM9 FW 13.00 exposes **336** `DISTORT_TYPE` amp models (including newer USA MK V, Brit JVM, Supro Black Magick, Deluxe 6G3, and FAS Stealth Blue additions), **138** `DISTORT_TONETYPE` tone stacks, and **15** `DISTORT_BOOSTTYPE` curves (including `CC BOOST`, `SHRED BOOST`, `RCB BOOST`, and `JP IIC+ SHRED`).

---

## 7. Sources

- **Tier 1 (Official & Authoritative Guides):**
  - Fractal Audio Wiki — Amp Block: `https://wiki.fractalaudio.com/wiki/index.php?title=Amp_block`
  - Fractal Audio Wiki — Amplifier Models List & Yek's Guide to the Fractal Audio Amp Models: `https://wiki.fractalaudio.com/wiki/index.php?title=Amplifier_models_list`
  - Fractal Audio Systems — Fractal Audio Blocks Guide (Axe-Fx III / FM9 / FM3): `https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf`
  - Fractal Audio Systems — FM9 Owner's Manual: `https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf`
  - Fractal Audio Wiki — Cliff Chase's Tech Notes Index: `https://wiki.fractalaudio.com/wiki/index.php?title=Tech_Notes`
- **Tier 2 (Expert Community & Engineer Deep Dives):**
  - Fractal Audio Forum — Amp Block Preamp, Cathode Follower, Bias Excursion & Boost Discussions (Cliff Chase, Cooper Carter, Leon Todd, Yek): `https://forum.fractalaudio.com/forums/fm9-discussion.133/`
  - Fractal Audio Forum — Axe-Fx III / Cygnus Amp Modeling Tech Notes (Cliff Chase): `https://forum.fractalaudio.com/forums/axe-fx-iii-discussion.100/`
- **Tier 3 (Analog Tube Circuit Engineering References):**
  - Rob Robinette — How Tube Amps Work (FMV Passive Tone Stacks, Pre- vs. Post-Distortion, Bright Caps & 5E3 Interactive Volumes): `https://robrobinette.com/How_Amps_Work.htm`
  - Merlin Blencowe (The Valve Wizard) — The DC-Coupled Cathode Follower & Grid Conduction Physics: `https://www.valvewizard.co.uk/dccf.html`
