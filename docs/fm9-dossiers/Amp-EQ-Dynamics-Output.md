# Research Dossier: Amp — Input EQ, Output Graphic EQ, Dynamics/Compression & I/O — Fractal Audio FM9 (Firmware 13.00)

## 1. Overview

This dossier documents the **Input EQ, Output Graphic EQ, Dynamics/Compression, Speaker Output Mode, and Master I/O** subsystem of the **Amp** (`AMP`) block on the Fractal Audio FM9 (Firmware 13.00; grid label `Amp`, up to **2 independent simultaneous instances** `Amp 1` and `Amp 2`, 4 channels A–D per instance, **mono internal processing** with stereo-bus input selection and mono-to-stereo output panning). While the sibling `Amp-Preamp-ToneStack` and `Amp-PowerAmp-Speaker-Supply` splits govern the virtual amplifier's tube stages, tone stack, power section, negative feedback, and speaker impedance curve, these **23 controls** form the complete pre-clipping sculpting, relocatable multi-band equalization, output dynamics/acoustic-coupling, playback-rig adaptation, and level/stereo-routing framework wrapped around every one of the FM9's 336 amp models.

**Signal-path architecture & DSP advantages.** Integrating these tools directly inside the `AMP` block saves grid real estate and DSP/CPU overhead compared to instantiating separate `Filter`, `GEQ`, and `Compressor` blocks, while unlocking internal insertion points impossible to reach from outside the block:
1. **Input Selection (`DISTORT_INPUTSELECT`):** Selects `LEFT`, `RIGHT`, or summed `SUM L+R` from the stereo grid bus into the Amp block's mono processing core.
2. **Pre-Clipping Input EQ (`DISTORT_INEQTYPE`, `DISTORT_INEQFREQ`, `DISTORT_INEQGAIN`, `DISTORT_INEQQ`):** A single-band parametric, shelving, or sweepable tilt filter positioned *before* the preamp's clipping triode stages—reshaping string attack, low-end tightness, and midrange drive focus *before* harmonic distortion is generated.
3. **Relocatable Output Graphic EQ (`DISTORT_EQONOFF`, `DISTORT_EQTYPE`, `DISTORT_EQPOSITION`, `DISTORT_EQ1..8`):** An 11-topology, up-to-8-band graphic/passive/console/amp equalizer switchable via `Output EQ Active` and routable to **three internal positions**: `INPUT` (pre-preamp, like a pedal GEQ), `PRE P.A.` (between preamp and power amp—the authentic hardware slot of Mesa/Boogie Mark-series graphic EQs), or `OUTPUT` (post-power amp/post-transformer, ideal for clean mix and FOH shaping).
4. **Output Dynamics & Acoustic Coupling (`DISTORT_COMPTYPE`, `DISTORT_COMPRESSION`, `DISTORT_THRESHOLD`):** A three-mode built-in dynamics processor offering transparent post-amp studio limiting (`OUTPUT`), touch-sensitive closed-loop input/output feedback compression (`FEEDBACK`), and Cliff Chase's acoustic speaker-to-guitar reinforcement algorithm (`GAIN ENHANCER`) for lifelike "amp-in-the-room" sustain at headphone, studio monitor, or low stage volumes.
5. **Output Mode & Master I/O (`DISTORT_OUTPUTTYPE`, `DISTORT_LEVEL`, `DISTORT_PAN`, `DISTORT_BYPASSMODE`):** Adapts virtual speaker-compression behavior between `FRFR` and `SS PWR AMP + CAB` monitoring rigs, provides the block's **sole clean unity-gain leveling trim (`DISTORT_LEVEL`)**, pans the mono amp output across the stereo grid for dual-amp walls (`DISTORT_PAN`), and configures serial vs. dual-amp parallel bypass behavior (`DISTORT_BYPASSMODE`).

---

## 2. Sub-types & Internal Topologies

The `AMP` block's 336 amplifier model subtypes live in `DISTORT_TYPE` (covered in the sibling `Amp-Preamp-ToneStack` split). Within this `eq_output` split, four multi-mode topology selectors govern the DSP character of the shaping and dynamics engines:

1. **Input EQ Filter Topologies (`DISTORT_INEQTYPE` — 4 modes):**
   - `LOWSHELF`, `PEAKING`, `HIGHSHELF`, and `TILT EQ` — operating pre-distortion across `100–10000 Hz`, `±20 dB`, and `Q = 0.1–10`.
2. **Output EQ Topologies (`DISTORT_EQTYPE` — 11 modes across 3 to 8 active bands):**
   - **Standard Variable-Q Graphic EQs (`8 BAND VAR Q`, `7 BAND VAR Q`):** Proportional-Q bands whose bandwidth is broad and musical at subtle moves and tightens at extreme cuts/boosts.
   - **Standard Constant-Q Graphic EQs (`8 BAND CONST Q`, `7 BAND CONST Q`, `5 BAND CONST Q`):** Fixed-width surgical bands that minimize bleed into neighboring bands regardless of boost/cut depth.
   - **Modeled Amp Hardware EQs (`5 BAND (MARK)`, `JMPRE-1`):** Authentic circuit emulations of the Mesa/Boogie Mark-series inductive 5-band graphic EQ (`80/240/750/2200/6600 Hz`) and the Marshall JMP-1 MIDI preamp's 4-band active EQ (`Bass/Mid/Treble/Presence`).
   - **Vintage Passive & Console EQs (`5 BAND PASSIVE`, `4 BAND PASSIVE`, `3 BAND PASSIVE`, `3 BAND CONSOLE`):** Broad, interactive analog filter curves with classic passive/mixing-desk knee "overshoot" for fast, record-ready polish.
3. **Output EQ Insertion Topologies (`DISTORT_EQPOSITION` — 3 slots):**
   - `OUTPUT` (post-power amp), `PRE P.A.` (between preamp and power amp), and `INPUT` (front of preamp).
4. **Output Dynamics Topologies (`DISTORT_COMPTYPE` — 3 modes):**
   - `OUTPUT` (post-amp output compressor/limiter), `FEEDBACK` (closed-loop dynamics feeding back into amp input), and `GAIN ENHANCER` (simulated acoustic cab-to-guitar feedback coupling).

---

## 3. Parameters (Authoritative FW 13.00 — 23 Controls)

All 23 controllable parameters from §8 are documented below using exact FW 13.00 `SYMBOL` identifiers, hardware-mined ranges, units, and complete enum option breakdowns.

---

### Master I/O & Routing Controls (`DISTORT_LEVEL`, `DISTORT_PAN`, `DISTORT_BYPASSMODE`, `DISTORT_INPUTSELECT`, `DISTORT_OUTPUTTYPE`)

#### `DISTORT_LEVEL` (Label: "Level", pid=1)
- **TECHNICAL:** Linear-tapered post-amp digital output gain control spanning `-80` to `+20 dB` (`0.1 dB` step). Placed at the very end of the `AMP` block's internal signal chain—after preamp clipping, tone stack, power amp, output transformer, `Output EQ`, and `Output Comp`—so it scales absolute block output level purely and transparently with zero effect on harmonic distortion, tube bias, compression thresholds, or frequency response.
- **FUNCTIONAL:** The **sole clean unity-gain and preset/scene leveling control** inside the Amp block. Unlike `Master` (`DISTORT_MASTER`, which drives power-tube saturation, sag, negative feedback, and frequency response), `Level` lets you match clean, crunch, rhythm, and lead scenes to identical perceived loudness without altering the dialed tone. Per Fractal Audio's official Preset Leveling workflow, dial all tone and gain controls first, then adjust `Level` while strumming firmly so peaks hover around **`0 dB`** on the FM9's Output/Preset Leveling VU meter (leaving ~20 dB of internal headroom before DAC clipping). Typical working settings sit between **`-20.0 dB` and `0.0 dB`** depending on the amp model's native gain structure and `Master` setting; bumping `Level` by `+2.0` to `+4.0 dB` on a lead channel/scene yields a clean solo lift, while lowering each amp by `-3.0` to `-6.0 dB` prevents clipping when summing parallel dual-amp rigs. At `-80.0 dB`, output is effectively silenced; pushing toward `+20.0 dB` can clip downstream converters or saturate nonlinear post-amp blocks.
- **INTERDEPENDENCIES:** Strictly downstream of `Master` (`DISTORT_MASTER`), `Drive` (`DISTORT_DRIVE`), `Input EQ`, `Output EQ` (`DISTORT_EQ1..8`), and `Output Comp` (`DISTORT_COMPRESSION`)—whenever you raise `Master`, boost `Output EQ` bands, or add heavy compression, re-verify unity volume here (neither `Input EQ` nor `Output EQ` applies automatic make-up gain). Ignored when the block is bypassed in `THRU` mode; completely silenced when bypassed in `MUTE` mode.

#### `DISTORT_PAN` (Label: "Pan", pid=2)
- **TECHNICAL:** Linear-tapered mono-to-stereo output pan control spanning `-100` (hard Left) through `0` (center) to `+100` (hard Right), with `0.2` step resolution (default `0`). Because the `AMP` block's internal modeling engine is strictly **mono**, `Pan` distributes the mono amp output across the FM9 grid's stereo Left/Right bus (at `0`, both channels receive identical signal; moving toward `-100` attenuates Right to silence while feeding Left; moving toward `+100` attenuates Left to silence while feeding Right).
- **FUNCTIONAL:** Leave at **`0`** for standard single-amp presets so downstream stereo effects and Cab IRs receive balanced dual-mono feed. For **dual-amp stereo rigs** (leveraging FM9's `Amp 1` + `Amp 2`), pan `Amp 1` to `-100` and `Amp 2` to `+100` (wide wall-of-guitars stereo separation, e.g., bright chime amp left + thick midrange crunch amp right) or use narrower studio spreads (`-35` / `+35` to `-60` / `+60`) for a cohesive blended core that still translates well to mono PA systems. Can also be assigned to an expression pedal or scene controller to cross-pan an amp across the stereo image.
- **INTERDEPENDENCIES:** Directly depends on downstream stereo preservation: when hard-panning `Amp 1 = -100` and `Amp 2 = +100` into a shared **Cab block**, you **must** set the Cab block's `Input Mode` to `Stereo` and pan Cab IR/Dyna-Cab 1 Left and Cab IR/Dyna-Cab 2 Right—if the downstream Cab block (or any intervening mono effect) defaults to `Input Mode = Left`, a hard-right amp (`Pan = +100`) will be completely silent, and if it sums `L+R`, the stereo spread collapses back to mono! Stacks with downstream block `Balance` and `Output` block balance controls. Ignored when bypassed in `THRU` mode.

#### `DISTORT_BYPASSMODE` (Label: "Bypass Mode", pid=3)
- **TECHNICAL:** Two-state enum (`THRU`, `MUTE`) defining how the `AMP` block routes audio when bypassed via footswitch, Scene change, or MIDI. Because the Amp block has no wet/dry `Mix` control or time-based spillover tails, FW 13.00 exposes only hard pass-through (`THRU`) and hard silence (`MUTE`).
- **FUNCTIONAL:** Governs seamless preset switching and prevents accidental unprocessed guitar bleed. Use `THRU` in single-amp serial chains when bypassing the amp should pass your dry or external-preamp signal straight through; **always** switch to `MUTE` on both Amp blocks in parallel dual-amp A/B switching or dual-amp blending presets so bypassing an amp cleanly removes it from the grid without leaking thin, raw DI signal into the Cab block.
- **INTERDEPENDENCIES:** Critical in **parallel dual-amp (`Amp 1` + `Amp 2`)** topologies: leaving an inactive parallel amp on `THRU` injects raw, unamplified guitar into the shared Cab/rejoin node alongside the active amp, causing brittle phase artifacts and level jumps. In `THRU` mode, `DISTORT_LEVEL` and `DISTORT_PAN` are bypassed completely. Works hand-in-hand with Scenes for instantaneous, gapless Amp 1 ↔ Amp 2 switching.
- **ENUM VALUES:**
  - **`THRU` (ordinal 0):**
    - *TECHNICAL:* Routes the block's input directly to its output unprocessed at unity gain when bypassed, ignoring `Level`, `Pan`, EQ, and dynamics stages.
    - *FUNCTIONAL:* Standard choice for single-amp serial presets (e.g., bypassing the Amp block for acoustic/piezo direct tones, 4-Cable Method external tube preamps, or troubleshooting pre-amp pedals). Never use on a parallel dual-amp branch.
  - **`MUTE` (ordinal 1):**
    - *TECHNICAL:* Silences the Amp block's output completely (`-∞ dB`) when bypassed, blocking all signal transmission through that lane.
    - *FUNCTIONAL:* Mandatory choice for parallel dual-amp A/B switching (`Amp 1` active in Scene 1 with `Amp 2` bypassed/muted, and vice versa in Scene 2) and toggleable dual-amp layering—guarantees zero dry DI bleed and can also serve as an instant mute/kill switch in serial chains.

#### `DISTORT_INPUTSELECT` (Label: "Input Select", pid=25)
- **TECHNICAL:** Three-state enum (`LEFT`, `RIGHT`, `SUM L+R`) positioned at the very entry of the mono `AMP` block, determining which channel(s) of the stereo FM9 grid bus feed the amplifier model's input stage.
- **FUNCTIONAL:** Leave at **`SUM L+R`** (default) for conventional mono guitar chains so standard upstream mono/stereo blocks feed the amp reliably. Select **`LEFT`** on `Amp 1` and **`RIGHT`** on `Amp 2` when feeding discrete stereo signals into two parallel amps (for example, after a stereo pitch shifter, stereo panner, stereo ping-pong delay, or separate magnetic/piezo dual-instrument inputs routed left and right on the grid). Using `LEFT` or `RIGHT` also prevents phase cancellation when a stereo chorus/rotary/delay sits *upstream* of a single Amp block (taking one clean side rather than collapsing opposing stereo phases to mono).
- **INTERDEPENDENCIES:** Audibly noticeable only when upstream blocks produce differing Left and Right content. When `SUM L+R` sums two correlated parallel or dual-mono paths, combined signal level can rise by up to `+6 dB` (driving the preamp harder unless compensated upstream or via `Input Trim`); conversely, feeding an out-of-phase stereo effect into `SUM L+R` causes hollow comb-filtering or cancellation. Pairs naturally with `DISTORT_PAN` (`Amp 1: Input Select = LEFT, Pan = -100`; `Amp 2: Input Select = RIGHT, Pan = +100`) for true end-to-end discrete stereo dual-amp processing.
- **ENUM VALUES:**
  - **`LEFT` (ordinal 0):**
    - *TECHNICAL:* Feeds only the Left channel of the incoming stereo grid bus into the Amp block's mono engine, discarding the Right channel.
    - *FUNCTIONAL:* Choose for `Amp 1` in a true-stereo dual-amp rig (paired with `Amp 2 = RIGHT`), for isolating an instrument routed to the Left lane, or to avoid phase cancellation when a stereo modulation/delay block precedes a single mono amp.
  - **`RIGHT` (ordinal 1):**
    - *TECHNICAL:* Feeds only the Right channel of the incoming stereo grid bus into the Amp block's mono engine, discarding the Left channel.
    - *FUNCTIONAL:* Choose for `Amp 2` in a discrete stereo dual-amp rig (paired with `Amp 1 = LEFT`), or to tap exclusively the Right side of a hard-panned stereo split/dual-instrument chain.
  - **`SUM L+R` (ordinal 2):**
    - *TECHNICAL:* Combines incoming Left and Right channels into a single mono stream entering the Amp block's input stage (factory default).
    - *FUNCTIONAL:* Default setting for standard mono guitar presets and mono pre-amp pedal chains; watch for phase cancellation or `+6 dB` level buildup if summing stereo wet effects or dual parallel lanes ahead of the amp.

#### `DISTORT_OUTPUTTYPE` (Label: "Outputtype", pid=130)
- **TECHNICAL:** Two-state enum (`FRFR`, `SS PWR AMP + CAB`, labeled **Output Mode** on the FM9 hardware/FM9-Edit Advanced/Speaker page) that configures how the virtual power amplifier's speaker-compression and output-load modeling interface with the external physical amplification and speaker system.
- **FUNCTIONAL:** Selects the correct dynamic response for your playback rig so the amp neither lacks speaker elasticity on neutral monitors nor suffers muddy "double compression" through a real guitar cab. Leave at **`FRFR`** (default) for studio monitors, FOH PA, headphones, IEMs, direct DAW recording, and powered FRFR wedges. Switch to **`SS PWR AMP + CAB`** when running the FM9 into a neutral, uncolored solid-state power amp (e.g., Matrix GT1000FX, Seymour Duncan PowerStage, clean Class-AB SS amp) driving a conventional physical guitar speaker cabinet (e.g., 4x12 or 2x12 cab with the FM9 `Cab` block bypassed/omitted). Per the Fractal Audio Blocks Guide, `SS PWR AMP + CAB` can also be used with FRFR monitors pushed to very high stage volumes where the monitor's own physical drivers begin compressing naturally, yielding a livelier, more open transient response.
- **INTERDEPENDENCIES:** Tightly coupled with the sibling `Amp-PowerAmp-Speaker-Supply` controls (`Speaker Comp` / `Motor Drive`, `Speaker Impedance Curve` `DISTORT_SPKRMODEL`, `Power Amp Modeling` `DISTORT_PAONOFF`) and the `Cab` block:
  - In `FRFR` mode: keep `Power Amp Modeling = ON`, use a `Cab` block (Dyna-Cab/IR), and use virtual `Speaker Comp`/`Speaker Impedance Curve` freely.
  - In `SS PWR AMP + CAB` mode: **bypass/remove the `Cab` block** on the real-cab output path (avoid double cab filtering), **keep `Power Amp Modeling = ON`**, and match `Speaker Impedance Curve` (`DISTORT_SPKRMODEL`) to your physical cabinet (e.g., 4x12 V30 or 2x12 open-back) so the virtual tube power amp still models the authentic reactive electrical load interaction that a flat solid-state voltage-source amp lacks.
  - **Tube / Current-Feedback Power Amp Caveat:** Per Cliff Chase and the Fractal Audio Blocks Guide, `SS PWR AMP + CAB` is **NOT** intended for "current-drive" power amps (traditional tube power amps or Class-D current-feedback amps)—when feeding a real tube power amp into a guitar cab, disable `Power Amp Modeling` (or zero virtual `Speaker Comp`/`Speaker Drive`/`Thump`) rather than relying on `SS PWR AMP + CAB`.
- **ENUM VALUES:**
  - **`FRFR` (ordinal 0):**
    - *TECHNICAL:* Full-Range, Flat-Response output modeling mode (default). Retains full internal virtual speaker compression and linear voltage-to-IR power-amp output assumptions tailored for neutral playback systems.
    - *FUNCTIONAL:* Use whenever monitoring through FRFR wedges, PA/FOH, studio monitors, headphones, IEMs, or recording direct with a `Cab` block/IR.
  - **`SS PWR AMP + CAB` (ordinal 1):**
    - *TECHNICAL:* Solid-State Power Amp + Guitar Cabinet output mode. Modifies internal virtual speaker-compression and output-stage assumptions to account for a neutral voltage-source solid-state power amp driving a real physical guitar speaker (which supplies its own natural mechanical/thermal compression), while preserving virtual tube-amp-to-speaker electrical impedance modeling.
    - *FUNCTIONAL:* Use when driving a conventional physical guitar cabinet from a transparent solid-state power amp (Cab block bypassed), or optionally on high-SPL FRFR wedges that are already compressing naturally; do **not** use with tube or current-feedback power amps.

---

### Pre-Distortion Input EQ (`DISTORT_INEQTYPE`, `DISTORT_INEQFREQ`, `DISTORT_INEQGAIN`, `DISTORT_INEQQ`)

Shared signal-path architecture: These four parameters form a dedicated single-band pre-distortion filter on the Amp block's **Input EQ** page, placed squarely **before** the preamp's clipping stages (alongside `Input Trim`, `Input Boost`, `Low Cut`, `High Cut`, and `Definition` in the sibling `Amp-Preamp-ToneStack` split). Because EQ placed *before* nonlinear tube clipping alters which frequencies reach clipping threshold first, boosts and cuts here change **distortion texture, string tightness, pick articulation, and saturation feel**—not just static tonal balance. At `DISTORT_INEQGAIN = 0.00 dB`, the filter is completely flat and transparent across all four filter types.

#### `DISTORT_INEQTYPE` (Label: "Ineqtype", pid=108)
- **TECHNICAL:** Four-state enum (`LOWSHELF`, `PEAKING`, `HIGHSHELF`, `TILT EQ`, labeled **Type** on the hardware/FM9-Edit *Input EQ* page) selecting the biquad filter transfer function of the single-band pre-clipping Input EQ.
- **FUNCTIONAL:** Lets you transform any amp's front-end response without spending a separate `Drive`, `Filter`, or `PEQ` block. Pick `PEAKING` to recreate an overdrive pedal's focused midrange hump (e.g., TS808 push at `720–900 Hz`) or notch a nasal pickup spike before distortion; pick `LOWSHELF` to tighten booming bass on baritone/7-string/Recto/Plexi rigs (or thicken thin single-coils into warm fuzz); pick `HIGHSHELF` to brighten dark neck humbuckers for crisp pick snap or smooth brittle bridge-pickup highs before they turn into preamp fizz; pick `TILT EQ` for instant one-knob vintage-to-modern voicing rebalancing around a customizable pivot frequency.
- **INTERDEPENDENCIES:** Directly determines the meaning of `DISTORT_INEQFREQ` (center vs. shelf corner vs. tilt pivot) and the effect of `DISTORT_INEQQ` (bell bandwidth on `PEAKING`, knee slope/damping on `LOWSHELF`/`HIGHSHELF`, transition contour on `TILT EQ`). Entirely inaudible when `DISTORT_INEQGAIN = 0.00 dB`. Stacks in series with preamp `Low Cut Freq` (`DISTORT_HPFREQ`), `High Cut` (`DISTORT_HICUT`), `Definition` (`DISTORT_DEFINITION`), `Input Boost` (`DISTORT_BOOST`), and the multi-band Output EQ when `DISTORT_EQPOSITION = INPUT`.
- **ENUM VALUES:**
  - **`LOWSHELF` (ordinal 0):**
    - *TECHNICAL:* Shelving filter that uniformly boosts or cuts all frequencies below corner frequency `Ineqfreq` by `Ineqgain` (±20 dB), with knee damping/slope shaped by `Ineqq` (`0.707` = maximally flat Butterworth transition).
    - *FUNCTIONAL:* Premier pre-amp tightener for high-gain rhythm: cutting `-3` to `-6 dB` below `150–250 Hz` clears flubby low-string mud *before* tube saturation while preserving warm low-end body better than an aggressive high-pass brickwall; boosting `+2` to `+5 dB` below `200 Hz` fattens thin Strat/Tele single-coils into thick, chewy overdrive.
  - **`PEAKING` (ordinal 1):**
    - *TECHNICAL:* Symmetrical 2nd-order parametric bell filter centered at `Ineqfreq` (`100–10000 Hz`) with amplitude set by `Ineqgain` (±20 dB) and bandwidth strictly controlled by `Ineqq` (`0.1` wide to `10` narrow).
    - *FUNCTIONAL:* Go-to mode for emulating classic boost/overdrive pedals without diode clipping—dial `720–1000 Hz`, `Q = 0.8–1.4`, `+4` to `+8 dB` for singing Tube Screamer / 80s-studio mid-hump focus and tight palm-mutes, or cut `-3` to `-6 dB` at high `Q` (`3–6`) to notch out woody/nasal pickup honk before it saturates.
  - **`HIGHSHELF` (ordinal 2):**
    - *TECHNICAL:* Shelving filter that uniformly boosts or cuts all frequencies above corner frequency `Ineqfreq` by `Ineqgain` (±20 dB), with knee damping shaped by `Ineqq`.
    - *FUNCTIONAL:* Ideal for matching guitars to an amp preset: boost `+2` to `+5 dB` above `2000–3500 Hz` to wake up dark humbuckers and emphasize pick-attack crunch (treble-booster style), or cut `-2` to `-5 dB` above `3000–5000 Hz` to tame ice-pick single-coils and prevent scratchy, fizzy high-gain distortion.
  - **`TILT EQ` (ordinal 3):**
    - *TECHNICAL:* Complementary dual-shelf "seesaw" slope filter pivoting around `Ineqfreq` (`100–10000 Hz`, classic center ~`1000 Hz`). Positive `Ineqgain` simultaneously raises frequencies above `Ineqfreq` and attenuates frequencies below it; negative `Ineqgain` boosts lows while attenuating highs symmetrically.
    - *FUNCTIONAL:* Fastest macro voicing tool for shifting an amp's gain character—positive tilt (`+2` to `+6 dB` around `800–1200 Hz`) turns loose, wooly vintage amps (Tweed, Plexi, Recto) tight, modern, and razor-articulate; negative tilt (`-2` to `-5 dB`) warms bright, snappy amps into fat, creamy vintage blues/fusion lead tones with a single move.

#### `DISTORT_INEQFREQ` (Label: "Ineqfreq", pid=78)
- **TECHNICAL:** Log-tapered frequency control spanning `100` to `10000 Hz` (labeled **Frequency** on the hardware/FM9-Edit *Input EQ* page). Sets the bell center (`PEAKING`), low-shelf/high-shelf knee corner (`LOWSHELF`, `HIGHSHELF`), or seesaw pivot frequency (`TILT EQ`) ahead of the preamp clipping stages.
- **FUNCTIONAL:** Targets the exact spectral zone driving tube clipping:
  - `100–250 Hz` (`LOWSHELF` or `PEAKING`): tightens low-E/B/F# palm-mute flub or adds low-end girth to thin pickups.
  - `300–550 Hz` (`PEAKING`): removes boxy neck-pickup mud or creates thick, cocked-wah/Clapton lower-mid push.
  - `700–1200 Hz` (`PEAKING` or `TILT EQ` pivot): the sweet spot for Tube Screamer (`~720–800 Hz`) and Cliff Chase's 80s studio tracking (`1000 Hz`) pre-clipping mid-hump—instantly tightens attack and vocalizes lead sustain.
  - `1500–3500 Hz` (`PEAKING` or `HIGHSHELF`): pushes aggressive pick attack, string grind, and Rangemaster-style upper-mid treble boost into vintage British amps.
  - `4000–10000 Hz` (`HIGHSHELF`): tames shrill pick scrape/fizz before distortion or adds airy clean sparkle.
- **INTERDEPENDENCIES:** Meaning shifts with `DISTORT_INEQTYPE`. Audibly inactive whenever `DISTORT_INEQGAIN = 0.00 dB`. Because the lower limit is `100 Hz`, use the sibling preamp `Low Cut Freq` (`DISTORT_HPFREQ`, down to `10 Hz`) when you need sub-100 Hz high-pass filtering.

#### `DISTORT_INEQGAIN` (Label: "Ineqgain", pid=79)
- **TECHNICAL:** Linear-tapered gain control spanning `-20` to `+20 dB` (`0.05 dB` step, default `0.00 dB`, labeled **Gain** on the hardware/FM9-Edit *Input EQ* page). Sets the boost or cut amplitude of the pre-clipping Input EQ filter with **no automatic make-up gain**.
- **FUNCTIONAL:** At **`0.00 dB`**, the Input EQ is flat and completely transparent. Because this gain hits the preamp *before* distortion, positive boosts act as frequency-selective overdrive boosters—`+3` to `+6 dB` (`PEAKING` at `800 Hz`) delivers tight, focused overdrive push without mud, while `+8` to `+15 dB` slams the first triode into screaming lead saturation (even on edge-of-breakup clean amps!). Negative cuts of `-2` to `-6 dB` (`LOWSHELF` at `150–200 Hz`) dramatically clean up flubby high-gain bass without losing perceived loudness, while extreme `-12` to `-20 dB` cuts carve out stubborn pickup resonances or drastically thin the input feed.
- **INTERDEPENDENCIES:** Master activity gate for `DISTORT_INEQTYPE`, `DISTORT_INEQFREQ`, and `DISTORT_INEQQ` (all three have zero audible effect at `0.00 dB`). Large positive boosts drive `Drive` (`DISTORT_DRIVE`) and preamp clipping stages much harder, compounding with `Input Trim` (`DISTORT_TRIM`) and `Input Boost` (`DISTORT_BOOST`); if you want the EQ curve *without* raising total gain, compensate by nudging `Input Trim` or `Drive` down slightly (and re-level final volume via `DISTORT_LEVEL`).

#### `DISTORT_INEQQ` (Label: "Ineqq", pid=77)
- **TECHNICAL:** Log-tapered dimensionless quality factor spanning `0.1` to `10` (`0.001` step, default `0.707`, labeled **Q** on the hardware/FM9-Edit *Input EQ* page). Directly governs bandwidth (`f_center / Δf`) in `PEAKING` mode and filter knee damping/transition contour in shelving/tilt modes (`0.707` = maximally flat Butterworth alignment).
- **FUNCTIONAL:** In **`PEAKING`** mode, low values (`0.3–0.8`) produce wide, organic overdrive-pedal mid pushes; medium values (`1.0–1.8`) yield focused Tube Screamer/cocked-wah vocal bite; high values (`3.5–10.0`) create razor-narrow surgical notches against ringing pickup resonances or shrill single-frequency "cocked-wah" synthesizer-like lead peaks. In **`LOWSHELF`/`HIGHSHELF`** modes, keep near `0.5–0.707` for smooth, transparent shelves; raising `Q` above `1.0` adds a subtle resonant peak right at the shelf corner before the shelf levels out. In **`TILT EQ`** mode, keep near `0.5–0.707` for a smooth, natural linear tilt across the guitar spectrum.
- **INTERDEPENDENCIES:** Audible behavior depends directly on `DISTORT_INEQTYPE` (most dramatic on `PEAKING`, gentler knee-shaping on `LOWSHELF`/`HIGHSHELF`/`TILT EQ`) and is completely inaudible when `DISTORT_INEQGAIN = 0.00 dB`.

---

### Relocatable Multi-Band Output Graphic EQ (`DISTORT_EQONOFF`, `DISTORT_EQTYPE`, `DISTORT_EQPOSITION`, `DISTORT_EQ1..8`)

Shared signal-path & band-mapping architecture: Every FM9 Amp block includes an integrated, low-CPU, up-to-8-band graphic/passive/console/amp EQ that can be toggled per channel or modifier via `DISTORT_EQONOFF` and placed at `OUTPUT`, `PRE P.A.`, or `INPUT` via `DISTORT_EQPOSITION`. All eight slider parameters (`DISTORT_EQ1..8`) span `-12` to `+12` (displayed as `-12.0` to `+12.0 dB`, linear taper, default `0.00`) with **no automatic make-up gain**. Depending on `DISTORT_EQTYPE`, between **3 and 8 bands are active** while unused higher-numbered sliders (`EQ4..8`, `EQ5..8`, `EQ6..8`, or `EQ8`) become inactive:

| `DISTORT_EQTYPE` | Active Sliders | `EQ1` | `EQ2` | `EQ3` | `EQ4` | `EQ5` | `EQ6` | `EQ7` | `EQ8` |
|---|---|---|---|---|---|---|---|---|---|
| `8 BAND VAR Q` | 1–8 (8) | 63 Hz | 125 Hz | 250 Hz | 500 Hz | 1 kHz | 2 kHz | 4 kHz | 8 kHz |
| `7 BAND VAR Q` | 1–7 (7) | 100 Hz | 200 Hz | 400 Hz | 800 Hz | 1.6 kHz | 3.2 kHz | 6.4 kHz | *(inactive)* |
| `5 BAND (MARK)` | 1–5 (5) | 80 Hz | 240 Hz | 750 Hz | 2.2 kHz | 6.6 kHz | *(inactive)* | *(inactive)* | *(inactive)* |
| `8 BAND CONST Q` | 1–8 (8) | 63 Hz | 125 Hz | 250 Hz | 500 Hz | 1 kHz | 2 kHz | 4 kHz | 8 kHz |
| `7 BAND CONST Q` | 1–7 (7) | 100 Hz | 200 Hz | 400 Hz | 800 Hz | 1.6 kHz | 3.2 kHz | 6.4 kHz | *(inactive)* |
| `5 BAND CONST Q` | 1–5 (5) | 80 Hz | 240 Hz | 750 Hz | 2.2 kHz | 6.6 kHz | *(inactive)* | *(inactive)* | *(inactive)* |
| `5 BAND PASSIVE` | 1–5 (5) | Low | Low Mid | Mid | High Mid | High | *(inactive)* | *(inactive)* | *(inactive)* |
| `4 BAND PASSIVE` | 1–4 (4) | Low | Low Mid | High Mid | High | *(inactive)* | *(inactive)* | *(inactive)* | *(inactive)* |
| `3 BAND PASSIVE` | 1–3 (3) | Low | Mid | High | *(inactive)* | *(inactive)* | *(inactive)* | *(inactive)* | *(inactive)* |
| `3 BAND CONSOLE` | 1–3 (3) | Low | Mid | High | *(inactive)* | *(inactive)* | *(inactive)* | *(inactive)* | *(inactive)* |
| `JMPRE-1` | 1–4 (4) | Bass | Middle | Treble | Presence | *(inactive)* | *(inactive)* | *(inactive)* | *(inactive)* |

#### `DISTORT_EQONOFF` (Label: "Output EQ Active", pid=132)
- **TECHNICAL:** Two-state enum (`OFF`, `ON`) serving as the master bypass/enable switch for the entire internal multi-band Output EQ section (`DISTORT_EQTYPE`, `DISTORT_EQPOSITION`, and `DISTORT_EQ1..8`). When `OFF`, the EQ network is cleanly bypassed without zeroing your stored slider curves.
- **FUNCTIONAL:** Lets you audition your raw amp tone against your sculpted EQ curve instantly, or toggle iconic amp-EQ voicings on and off live (just like the physical EQ footswitch on a Mesa/Boogie Mark IIC+/IV/V—engaging a scooped V-curve for heavy rhythm or bypassing it for thick midrange leads!). Leaving `Output EQ Active = OFF` when unused guarantees zero tonal coloration and avoids accidental slider edits from an unused channel.
- **INTERDEPENDENCIES:** Master gate for `DISTORT_EQTYPE`, `DISTORT_EQPOSITION`, and all eight sliders `DISTORT_EQ1..8`. Independent of the pre-clipping `Input EQ` (`DISTORT_INEQ*`), which stays active whenever `DISTORT_INEQGAIN != 0 dB`. Attachable to a Control Switch or Scene Controller for instant rhythm-to-lead EQ toggling within a single Amp channel.
- **ENUM VALUES:**
  - **`OFF` (ordinal 0):**
    - *TECHNICAL:* Cleanly bypasses the internal multi-band Output EQ network at its configured `EQ Location`, leaving stored `EQ Band 1..8` settings intact in memory.
    - *FUNCTIONAL:* Use when you want raw, uncolored amp voicing, to A/B check your Output EQ moves, or as the bypassed state of a footswitchable Mesa Mark EQ / solo mid-boost curve.
  - **`ON` (ordinal 1):**
    - *TECHNICAL:* Engages the selected `EQ Type` filter bank with current `EQ Band 1..8` slider offsets at the insertion point specified by `EQ Location` (`OUTPUT`, `PRE P.A.`, or `INPUT`).
    - *FUNCTIONAL:* Engage whenever applying Mesa Mark V-curves, JMP-1 active EQ shaping, vintage console polish, post-amp FOH sculpting, or pre-amp graphic EQ boosts.

#### `DISTORT_EQPOSITION` (Label: "EQ Location", pid=116)
- **TECHNICAL:** Three-state enum (`OUTPUT`, `PRE P.A.`, `INPUT`) selecting the exact DSP insertion point of the multi-band Output EQ inside the `AMP` block's internal signal chain.
- **FUNCTIONAL:** Fundamentally transforms *what* the sliders do to your tone and feel:
  - Choose **`OUTPUT`** (default) for transparent final tone shaping and FOH mix correction without disturbing how the preamp or power tubes distort.
  - Choose **`PRE P.A.`** for authentic **Mesa/Boogie Mark-series** architecture (and post-preamp FX-loop EQ behavior)—boosting bass or upper mids drives the virtual power tubes and output transformer harder for muscular, compressed punch, while scooping `750 Hz` lets the power section breathe cleanly around lows and highs.
  - Choose **`INPUT`** to turn the multi-band graphic EQ into a pre-amp pedal EQ (like putting a Boss GE-7 or MXR 6/10-band ahead of a JCM800 or Dual Rectifier), reshaping pick attack, string tightness, and harmonic saturation directly at the preamp's front door!
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON`. In `PRE P.A.` mode, slider boosts interact strongly with `Master` (`DISTORT_MASTER`), `Supply Sag` (`DISTORT_SUPPLYSAG`), and power-tube saturation (and have a subtler saturation difference if `Power Amp Modeling` is `OFF` or `Master` is very low). In `INPUT` mode, the multi-band EQ stacks in series with `Input EQ` (`DISTORT_INEQ*`), `Low Cut`, and `Input Boost`—affecting how hard `Drive` clips. In `OUTPUT` mode, slider boosts directly affect signal level entering `Output Comp` (`DISTORT_THRESHOLD`) and block output level (`DISTORT_LEVEL`).
- **ENUM VALUES:**
  - **`OUTPUT` (ordinal 0):**
    - *TECHNICAL:* Places the multi-band EQ at the post-power-amp, post-transformer output stage of the Amp block (immediately ahead of `Level`/`Pan`, default).
    - *FUNCTIONAL:* Best choice for clean post-amp tone correction, FOH low/high taming, subtle console sheen, and surgical mix cuts/boosts that leave amp gain structure and feel completely untouched.
  - **`PRE P.A.` (ordinal 1):**
    - *TECHNICAL:* Inserts the multi-band EQ after the preamp clipping stages and tone stack, immediately *before* the virtual phase inverter and power amplifier section.
    - *FUNCTIONAL:* Authentic hardware slot for Mesa/Boogie Mark IIC+/IV/V `5 BAND (MARK)` V-curves and FX-loop EQ tricks—shapes distortion voice while feeding boosted lows/highs into warm power-tube compression and transformer punch.
  - **`INPUT` (ordinal 2):**
    - *TECHNICAL:* Moves the multi-band EQ to the very front of the Amp block, prior to preamp triode clipping and the amp tone stack.
    - *FUNCTIONAL:* Choose to emulate a multi-band graphic EQ pedal in front of the amp—cutting `100–250 Hz` tightens chugging metal riffs while pushing `800 Hz` or `1.6 kHz` transforms the distortion grind and sustain before clipping occurs.

#### `DISTORT_EQTYPE` (Label: "EQ Type", pid=98)
- **TECHNICAL:** Eleven-state enum selecting the filter architecture, Q-vs-gain law (Variable Q, Constant Q, inductive Mark proportional Q, passive RLC overshoot, mixing-console curve, or Marshall JMP-1 active topology), fixed center frequencies, and active band count (`3` to `8` sliders) of the internal Output EQ.
- **FUNCTIONAL:** Lets you pick the exact tool for the job: `8 BAND CONST Q` / `7 BAND CONST Q` for surgical mix and problem-solving; `8 BAND VAR Q` / `7 BAND VAR Q` for smoother, broad-at-low-gain musical shaping; `5 BAND (MARK)` for authentic Mesa/Boogie Mark-series thrash, prog, and liquid lead voicing; `5 BAND CONST Q` for cleaner, non-interactive 5-band control at the Mark frequency centers; `3/4/5 BAND PASSIVE` and `3 BAND CONSOLE` for quick, "instant record" studio warmth and sheen with minimal sliders; and `JMPRE-1` for Marshall JMP-1 4-band active `Bass/Mid/Treble/Presence` sculpting on any amp model.
- **INTERDEPENDENCIES:** Directly determines which of `DISTORT_EQ1..8` are active vs. inactive and sets the center frequency/band role of every active slider (see Band Mapping table above). Gated by `DISTORT_EQONOFF = ON`; switching `EQ Type` reinterprets existing slider offsets on the new frequency centers, so verify or reset sliders after changing types.
- **ENUM VALUES:**
  - **`8 BAND VAR Q` (ordinal 0):**
    - *TECHNICAL:* 8-band Variable-Q (proportional-Q) graphic EQ using all 8 sliders (`EQ1..8`) at octave centers **63, 125, 250, 500, 1k, 2k, 4k, and 8k Hz**. Bandwidth widens smoothly at gentle boost/cut levels and progressively narrows toward ±12 dB.
    - *FUNCTIONAL:* Full-spectrum musical graphic EQ—gentle ±1–3 dB moves blend seamlessly across octaves without harsh phasey edges, while deeper cuts tighten in to carve boxiness (`250–500 Hz`) or fizz (`4k–8k Hz`).
  - **`7 BAND VAR Q` (ordinal 1):**
    - *TECHNICAL:* 7-band Variable-Q graphic EQ activating `EQ1..7` (`EQ8` inactive) at guitar-centric centers **100, 200, 400, 800, 1.6k, 3.2k, and 6.4k Hz** (classic Boss GE-7 pedal layout) with proportional bandwidth scaling.
    - *FUNCTIONAL:* Ideal when you prefer classic guitar-pedal frequency alignment (`800 Hz` vocal mids, `1.6/3.2 kHz` bite, `6.4 kHz` top end) with broad, forgiving analog-pedal-style curves on small moves; outstanding at `EQ Location = INPUT` or `OUTPUT`.
  - **`5 BAND (MARK)` (ordinal 2):**
    - *TECHNICAL:* Circuit-modeled Mesa/Boogie Mark-series 5-band graphic EQ activating `EQ1..5` (`EQ6..8` inactive) at **80, 240, 750, 2200, and 6600 Hz**, reproducing the classic hardware inductive/gyrator proportional-Q curves and musical band interaction.
    - *FUNCTIONAL:* The gold standard for USA IIC+, Mark IV, Mark V, and any high-gain amp needing legendary scooped-"V" rhythm authority (`80 Hz` up, `750 Hz` deep cut, `2.2k/6.6k` lifted) or singing Petrucci/Santana lead sustain—especially authentic at `EQ Location = PRE P.A.`.
  - **`8 BAND CONST Q` (ordinal 3):**
    - *TECHNICAL:* 8-band Constant-Q graphic EQ using all 8 sliders (`EQ1..8`) at **63, 125, 250, 500, 1k, 2k, 4k, and 8k Hz**, maintaining fixed filter bandwidth regardless of gain setting to minimize bleed into adjacent bands.
    - *FUNCTIONAL:* Best all-purpose surgical equalizer inside the Amp block—ideal for FOH polish (`OUTPUT`), tightly trimming `63 Hz` sub-rumble, `250 Hz` mud, and `4k/8k Hz` fizz while lifting `1k–2k Hz` cleanly without smearing neighboring octaves.
  - **`7 BAND CONST Q` (ordinal 4):**
    - *TECHNICAL:* 7-band Constant-Q graphic EQ activating `EQ1..7` (`EQ8` inactive) at **100, 200, 400, 800, 1.6k, 3.2k, and 6.4k Hz**, holding constant narrow-to-moderate Q across the full ±12 dB range.
    - *FUNCTIONAL:* Combines guitar-tailored 7-band center frequencies with crisp, predictable surgical isolation—great for cleanly trimming `400 Hz` mud or pushing `800 Hz` lead projection without pulling `200 Hz` or `1.6 kHz` along with it.
  - **`5 BAND CONST Q` (ordinal 5):**
    - *TECHNICAL:* 5-band Constant-Q graphic EQ activating `EQ1..5` (`EQ6..8` inactive) at **80, 240, 750, 2200, and 6600 Hz** using clean, fixed-bandwidth non-interactive filters.
    - *FUNCTIONAL:* Choose over `5 BAND (MARK)` when you want the famous five Mark frequency centers with cleaner, tighter digital isolation and zero proportional-Q widening/interaction—useful for surgical post-amp mix tweaks on non-Mesa amps.
  - **`5 BAND PASSIVE` (ordinal 6):**
    - *TECHNICAL:* 5-band analog-modeled passive EQ activating `EQ1..5` (`EQ6..8` inactive) across **Low, Low Mid, Mid, High Mid, and High**, emulating passive RLC/RC band interaction and vintage opposite-direction knee "overshoot".
    - *FUNCTIONAL:* Delivers lush, forgiving, studio-sweetener curves across five intuitive zones—boosting Low adds punch while subtly tightening low-mids via passive overshoot, giving fast "finished record" sheen without clinical harshness.
  - **`4 BAND PASSIVE` (ordinal 7):**
    - *TECHNICAL:* 4-band analog-modeled passive EQ activating `EQ1..4` (`EQ5..8` inactive) across **Low, Low Mid, High Mid, and High**, with broad interactive passive shelving/bell curves and characteristic knee overshoot.
    - *FUNCTIONAL:* Streamlined four-slider passive studio EQ—reach for it when you want separate Low-Mid warmth/de-mud and High-Mid bite/smoothness controls with classic analog musicality and effortless dialing.
  - **`3 BAND PASSIVE` (ordinal 8):**
    - *TECHNICAL:* 3-band analog-modeled passive EQ activating `EQ1..3` (`EQ4..8` inactive) across **Low, Mid, and High**, combining broad interactive passive outer shelves with a smooth midrange contour and vintage overshoot.
    - *FUNCTIONAL:* Fastest macro tone shaper for broad brightness, warmth, or gentle midrange scooping/lifting—virtually impossible to make sound harsh, ideal for live venue adjustments or warming up vintage cleans/crunches.
  - **`3 BAND CONSOLE` (ordinal 9):**
    - *TECHNICAL:* 3-band vintage analog mixing-console channel-strip EQ activating `EQ1..3` (`EQ4..8` inactive) across **Low, Mid, and High**, modeling the broad shelves, asymmetric curves, and quirky knee overshoot of classic recording consoles.
    - *FUNCTIONAL:* Instant "studio board" polish on the Amp block's `OUTPUT`—adds authoritative low-end punch, vocal midrange weight, and silky top-end air that makes direct FRFR guitar tones sit effortlessly like tracked records.
  - **`JMPRE-1` (ordinal 10):**
    - *TECHNICAL:* Authentic 4-band active equalizer modeled directly after the Marshall JMP-1 MIDI rack preamp, activating `EQ1..4` (`EQ5..8` inactive) mapped to **Bass (`EQ1`), Middle (`EQ2`), Treble (`EQ3`), and Presence (`EQ4`)**, with Fractal extending the slider span to ±12 dB (broader than the hardware's ±6 panel scale / ~±8 dB range).
    - *FUNCTIONAL:* Essential for authentic Marshall JMP-1 90s rock/metal tones (where the hardware pairs a fixed passive stack with this exact active 4-band EQ), and a killer post-amp `Bass/Mid/Treble/Presence` sculpting tool on *any* Plexi, JCM800, or modern high-gain model.

---

### Individual Output EQ Band Sliders (`DISTORT_EQ1` .. `DISTORT_EQ8`)

#### `DISTORT_EQ1` (Label: "EQ Band 1", pid=61)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (displayed in dB, `0.024` step, default `0.00`) for **Band 1** of the Output EQ. Active in **all 11** `EQ Type`s: `63 Hz` (`8 Band Var/Const Q`), `100 Hz` (`7 Band Var/Const Q`), `80 Hz` (`5 Band Mark` / `5 Band Const Q`), `Low` (`3/4/5 Band Passive` & `3 Band Console`), and `Bass` (`JMPRE-1`).
- **FUNCTIONAL:** Governs sub-bass rumble, cabinet chest-thump, and low-string weight. On `5 BAND (MARK)` at `PRE P.A.`, pushing `+3` to `+6` at `80 Hz` delivers massive, tight Mesa low-end punch; on `8 BAND CONST Q` at `OUTPUT`, cutting `-3` to `-6` at `63 Hz` clears live FOH kick-drum clutter; on `7 BAND` at `INPUT`, cutting `-3` to `-5` at `100 Hz` tightens drop-tuned palm-mutes before preamp clipping.
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON`; center frequency and Q/shelf curve follow `DISTORT_EQTYPE`; tonal vs. saturation impact depends on `DISTORT_EQPOSITION` (`INPUT` / `PRE P.A.` / `OUTPUT`). No automatic make-up gain—compensate large boosts at `DISTORT_LEVEL`.

#### `DISTORT_EQ2` (Label: "EQ Band 2", pid=62)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 2** of the Output EQ. Active in **all 11** `EQ Type`s: `125 Hz` (`8 Band Var/Const Q`), `200 Hz` (`7 Band Var/Const Q`), `240 Hz` (`5 Band Mark` / `5 Band Const Q`), `Low Mid` (`4/5 Band Passive`), `Mid` (`3 Band Passive` & `3 Band Console`), and `Middle` (`JMPRE-1`).
- **FUNCTIONAL:** Primary control for lower-mid body, palm-mute fullness, and boom/mud cleanup (or core midrange on 3-band and `JMPRE-1` types). On `5 BAND (MARK)`, keep `240 Hz` modest (`0` to `+2.5`)—too high causes woofy mud, too low thins rhythm weight; on `8 BAND`/`7 BAND` at `OUTPUT`, gentle cuts (`-1.5` to `-3.5` at `125/200 Hz`) clear closed-back 4x12 cabinet boom; on `3 BAND CONSOLE`/`JMPRE-1`, shapes central vocal midrange projection.
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON`; center frequency and filter law depend on `DISTORT_EQTYPE`; saturation vs. linear EQ role tracks `DISTORT_EQPOSITION`. Compensate cumulative boosts with `DISTORT_LEVEL`.

#### `DISTORT_EQ3` (Label: "EQ Band 3", pid=63)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 3** of the Output EQ. Active in **all 11** `EQ Type`s: `250 Hz` (`8 Band Var/Const Q`), `400 Hz` (`7 Band Var/Const Q`), `750 Hz` (`5 Band Mark` / `5 Band Const Q`), `Mid` (`5 Band Passive`), `High Mid` (`4 Band Passive`), `High` (`3 Band Passive` & `3 Band Console`), and `Treble` (`JMPRE-1`).
- **FUNCTIONAL:** Role pivots dramatically by `EQ Type`! On **`5 BAND (MARK)`**, Band 3 is the legendary **`750 Hz`** slider—pulling it down `-5` to `-10` creates the iconic Mesa Mark scooped-"V" metal roar, while lifting it `+1` to `+3` creates singing mid-focused fusion/Santana leads. On `8 BAND`/`7 BAND`, Band 3 (`250 Hz` / `400 Hz`) is the prime "cardboard-box mud" cleanup slider (`-1.5` to `-4`). On `3 BAND PASSIVE`/`3 BAND CONSOLE`/`JMPRE-1`, Band 3 controls overall treble brightness and top-end bite.
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON`; frequency and curve follow `DISTORT_EQTYPE`; placement follows `DISTORT_EQPOSITION`. Extreme `750 Hz` scoops on `5 BAND (MARK)` lower perceived loudness slightly—verify level via `DISTORT_LEVEL` and watch live band-mix audibility.

#### `DISTORT_EQ4` (Label: "EQ Band 4", pid=64)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 4** of the Output EQ. Active in **9 of 11** `EQ Type`s (`500 Hz` on `8 Band Var/Const Q`; `800 Hz` on `7 Band Var/Const Q`; `2200 Hz` on `5 Band Mark` / `5 Band Const Q`; `High Mid` on `5 Band Passive`; `High` on `4 Band Passive`; `Presence` on `JMPRE-1`) and **completely inactive** on `3 BAND PASSIVE` and `3 BAND CONSOLE`.
- **FUNCTIONAL:** On `5 BAND (MARK)`, Band 4 (`2.2 kHz`) provides critical upper-midrange aggression, pick bite, and clarity (`+2` to `+5` completes the right wing of the Mark V-curve so scooped `750 Hz` tones still slice through a mix). On `7 BAND`, Band 4 (`800 Hz`) is the centerpiece vocal mid-boost (`+2` to `+4` for lead cut or pre-amp drive focus). On `8 BAND`, Band 4 (`500 Hz`) controls warm body vs. honky boxiness. On `JMPRE-1`, Band 4 acts as the active `Presence` edge control.
- **INTERDEPENDENCIES:** Gated by both `DISTORT_EQONOFF = ON` **and** `DISTORT_EQTYPE` (inert when `EQ Type` is `3 BAND PASSIVE` or `3 BAND CONSOLE`). Interaction with power-tube saturation vs. clean output depends on `DISTORT_EQPOSITION`.

#### `DISTORT_EQ5` (Label: "EQ Band 5", pid=65)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 5** of the Output EQ. Active in **7 of 11** `EQ Type`s (`1 kHz` on `8 Band Var/Const Q`; `1.6 kHz` on `7 Band Var/Const Q`; `6600 Hz` on `5 Band Mark` / `5 Band Const Q`; `High` on `5 Band Passive`) and **inactive** on `4 BAND PASSIVE`, `3 BAND PASSIVE`, `3 BAND CONSOLE`, and `JMPRE-1`.
- **FUNCTIONAL:** On `5 BAND (MARK)`, Band 5 (`6.6 kHz`) shapes upper treble sizzle, air, and string shimmer (`+1` to `+3.5` adds metallic crunch edge, while pulling negative tames bright IRs). On `8 BAND`, Band 5 (`1 kHz`) is the prime mix-cut and solo-presence slider (`+1.5` to `+3` helps guitars project effortlessly over drums and vocals). On `7 BAND`, Band 5 (`1.6 kHz`) dials punchy rock upper-mid bite and pick articulation.
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON` and `DISTORT_EQTYPE` (inactive on all 3-band, 4-band, and `JMPRE-1` types). Post-amp vs. pre-power-amp/input behavior tracks `DISTORT_EQPOSITION`.

#### `DISTORT_EQ6` (Label: "EQ Band 6", pid=66)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 6** of the Output EQ. Active **only** in the four 7-band and 8-band types (`2 kHz` on `8 Band Var/Const Q`; `3.2 kHz` on `7 Band Var/Const Q`) and **inactive** in all 5-band, 4-band, 3-band, and `JMPRE-1` types.
- **FUNCTIONAL:** Targets presence bite and ear-sensitivity edges. On `8 BAND`, `2 kHz` adds crisp pick attack and rhythm crunch definition (`+1` to `+3`) or smooths abrasive upper-mid honk (`-1.5` to `-3`). On `7 BAND`, `3.2 kHz` sits directly in the human ear's peak Fletcher-Munson sensitivity region—subtle cuts (`-1.5` to `-3.5`) instantly cure stage-volume ear fatigue while small boosts wake up dark cabs.
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON` and active only when `DISTORT_EQTYPE` is `8 BAND VAR Q`, `8 BAND CONST Q`, `7 BAND VAR Q`, or `7 BAND CONST Q`. Position follows `DISTORT_EQPOSITION`.

#### `DISTORT_EQ7` (Label: "EQ Band 7", pid=67)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 7** of the Output EQ. Active **only** in the four 7-band and 8-band types (`4 kHz` on `8 Band Var/Const Q`; `6.4 kHz` on `7 Band Var/Const Q`) and **inactive** in all 5-band, 4-band, 3-band, and `JMPRE-1` types.
- **FUNCTIONAL:** Premier high-frequency harshness and cabinet-fizz control. On `8 BAND`, `4 kHz` is the exact zone of close-miked Vintage 30/SM57 "ice-pick" harshness—pulling down `-2` to `-4` smooths high-gain tones at gig volume without making the guitar sound dull. On `7 BAND`, `6.4 kHz` trims top-end distortion sizzle (`-2` to `-5`) or adds clean acoustic-like shimmer (`+1` to `+3`).
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON` and active only when `DISTORT_EQTYPE` is `8 BAND VAR Q`, `8 BAND CONST Q`, `7 BAND VAR Q`, or `7 BAND CONST Q`. Position follows `DISTORT_EQPOSITION`.

#### `DISTORT_EQ8` (Label: "EQ Band 8", pid=68)
- **TECHNICAL:** Linear-tapered band gain slider spanning `-12` to `+12` (dB, `0.024` step, default `0.00`) for **Band 8** of the Output EQ. Active **exclusively** in the two 8-band types (`8 BAND VAR Q` and `8 BAND CONST Q`, fixed at **`8000 Hz`**) and **inactive** in all 9 other `EQ Type`s (`7 Band`, `5 Band`, `4 Band`, `3 Band`, and `JMPRE-1`).
- **FUNCTIONAL:** Controls ultra-top-end air, fret/pick sparkle, and high-gain hiss/fizz. On clean Fender/Vox tones, a touch of `+1` to `+2.5` adds hi-fi shimmer; on high-gain FRFR presets, pulling `8 kHz` down `-2` to `-6` tames harsh top-end fizz cleanly without needing a separate post-cab filter block (though note that guitar cab IRs already roll off heavily above `5–6 kHz`, so `8 kHz` changes are subtler post-cab than on open-top clean models).
- **INTERDEPENDENCIES:** Gated by `DISTORT_EQONOFF = ON` and strictly active only when `DISTORT_EQTYPE` is `8 BAND VAR Q` or `8 BAND CONST Q`. Behavior tracks `DISTORT_EQPOSITION`.

---

### Output Dynamics & Compression (`DISTORT_COMPTYPE`, `DISTORT_COMPRESSION`, `DISTORT_THRESHOLD`)

Shared architecture: Found on the Amp block's **Dynamics** page (alongside `Comp Clarity` `DISTORT_CLARITY` and `Input Dynamics` `DISTORT_INDYNAMICS` in the sibling `Amp-Preamp-ToneStack` split), the built-in Output Compressor provides specialized amp-coupled dynamics processing without needing an external `Compressor` block. Setting `DISTORT_COMPRESSION = 0.00` completely bypasses this engine and saves DSP overhead.

#### `DISTORT_COMPTYPE` (Label: "Comptype", pid=115)
- **TECHNICAL:** Three-state enum (`OUTPUT`, `FEEDBACK`, `GAIN ENHANCER`, labeled **Comp Type** on the hardware/FM9-Edit *Dynamics* page) choosing the topological routing and dynamic feedback law of the Amp block's built-in Output Compressor.
- **FUNCTIONAL:** Lets you pick between three musically distinct feels: **`OUTPUT`** for clean, studio-style peak taming and even sustain that leaves your amp's distortion untouched; **`FEEDBACK`** for hyper-responsive, touch-sensitive dynamics where hard picking drives deeper saturation while light touch or guitar-volume roll-off cleans up dramatically; and **`GAIN ENHANCER`** (Cliff Chase's acoustic-coupling model) for the blooming, liquid sustain and under-the-fingers elasticity of standing in front of a cranked 4x12 cab—especially transformative on **headphones, studio monitors, and low-volume IEM rigs**.
- **INTERDEPENDENCIES:** Entirely bypassed when `DISTORT_COMPRESSION = 0.00`. Works in tandem with `DISTORT_COMPRESSION` (depth/ratio), `DISTORT_THRESHOLD` (onset level), and sibling `Comp Clarity` (`DISTORT_CLARITY` on the Dynamics page, which keeps bass frequencies from triggering muddy low-end pumping). In `GAIN ENHANCER` mode, avoid heavy settings when playing loudly through real physical guitar cabinets or stage monitors to prevent runaway acoustic feedback.
- **ENUM VALUES:**
  - **`OUTPUT` (ordinal 0):**
    - *TECHNICAL:* Standard post-amp output compressor/limiter operating solely on the Amp block's output signal after preamp and power-amp modeling, reducing output dynamic range according to `Compression` and `Threshold`.
    - *FUNCTIONAL:* Choose for transparent studio-rack leveling—evens out spiky clean/funk chords, adds polished sustain to leads, and glues dynamic swings without altering preamp clipping character or volume-knob cleanup.
  - **`FEEDBACK` (ordinal 1):**
    - *TECHNICAL:* Closed-loop feedback compressor that compresses the Amp block's output while simultaneously feeding dynamic gain-control modulation back into the Amp block's input stage.
    - *FUNCTIONAL:* Choose for hyper-expressive blues, fusion, and edge-of-breakup rock—digging in hard yields richer saturation and singing sustain while holding output volume steady, whereas picking softly or rolling down your guitar volume knob cleans up far more dramatically and organically than static compression.
  - **`GAIN ENHANCER` (ordinal 2):**
    - *TECHNICAL:* Specialized acoustic-coupling dynamics algorithm developed by Cliff Chase (introduced in the Ares firmware generation and carried through Cygnus/FW 13.00) that simulates the positive acoustic reinforcement of loud speaker-cabinet air waves vibrating the guitar body and strings.
    - *FUNCTIONAL:* The premier "secret weapon" for headphones, studio monitors, and low-volume/IEM playing—injects fluid, reactive sustain, mid-bloom, and physical "amp-in-the-room" feel under your fingers (`Compression = 1.5–4.0`) without raising static preamp gain or noise; dial back or zero out (`Compression = 0`) when playing loud in front of a real stage cabinet to avoid unintended runaway feedback.

#### `DISTORT_COMPRESSION` (Label: "Compression", pid=81)
- **TECHNICAL:** Linear-tapered dimensionless control spanning `0` to `10` (`0.01` step, default `0.00`, labeled **Output Comp** on the hardware/FM9-Edit *Dynamics* page). Controls the compression ratio/intensity (in `OUTPUT` mode), dynamic input-feedback depth (in `FEEDBACK` mode), or acoustic-coupling reinforcement intensity (in `GAIN ENHANCER` mode). **At `0.00`, the Output Compressor is completely disabled** (saving CPU).
- **FUNCTIONAL:** Small amounts go a long way:
  - `0.00`: Bypassed, raw dynamic response.
  - `0.50–2.00`: Subtle studio glue (`OUTPUT`), gentle touch sensitivity (`FEEDBACK`), or natural room-coupling liveliness (`GAIN ENHANCER`)—virtually invisible to listeners yet noticeably smoother under the fingers.
  - `2.00–4.50`: Sweet spot for pronounced singing sustain, bedroom/headphone `GAIN ENHANCER` bloom, or punchy funk/country clean leveling (`OUTPUT`).
  - `5.00–10.00`: Heavy squashed limiting (`OUTPUT`), extreme dynamic swell (`FEEDBACK`), or intense near-infinite acoustic-sustain coupling (`GAIN ENHANCER`, which can muddy lows or induce feedback on live stages if pushed too far).
- **INTERDEPENDENCIES:** Master activation gate for `DISTORT_COMPTYPE` and `DISTORT_THRESHOLD` (both are inactive at `0.00`). Pairs directly with `DISTORT_THRESHOLD` (which determines how early compression grabs quieter notes), sibling `Comp Clarity` (`DISTORT_CLARITY`, preventing bass flub under heavy compression), and `DISTORT_LEVEL` (re-check unity VU meter level when engaging moderate/heavy compression). When `EQ Location = OUTPUT`, heavy Output EQ boosts raise signal level entering the compressor detector.

#### `DISTORT_THRESHOLD` (Label: "Threshold", pid=82)
- **TECHNICAL:** Linear-tapered threshold control spanning `-60` to `0 dB` (`0.1 dB` step, default typically `-40.0 dB`, labeled **Comp Threshold** on the hardware/FM9-Edit *Dynamics* page). Sets the internal signal amplitude level above which the Output Compressor begins applying gain reduction or acoustic-coupling feedback.
- **FUNCTIONAL:** Governs *where* across your dynamic range the compressor grabs hold. Higher (less negative) values (`-25` to `-10 dB`) compress only hard pick attacks and loud chord peaks, preserving crisp picking dynamics on quiet passages; moderate values (`-40` to `-28 dB`) provide balanced, natural sustain and `GAIN ENHANCER` touch response across normal playing; very low (more negative) values (`-50` to `-60 dB`) keep the compressor engaged deep into quiet note decays for maximum sustain—though pushing too low on high-gain amps elevates background hum and string noise between phrases. At `0.0 dB`, almost no normal signal crosses threshold, minimizing compression action.
- **INTERDEPENDENCIES:** Completely inactive when `DISTORT_COMPRESSION = 0.00`. Directly scaled by `DISTORT_COMPRESSION` (low threshold + low compression = gentle wide-range cushion; high threshold + high compression = peak limiter) and responds to signal level arriving from the power amp and `Output EQ` (when `EQ Location = OUTPUT`). Works alongside sibling `Comp Clarity` (`DISTORT_CLARITY`) to prevent low-frequency fundamentals from prematurely tripping the threshold and pumping the midrange.

---

## 4. Interactions Summary

1. **Pre-Clipping vs. Pre-P.A. vs. Post-P.A. EQ Cascade (3 Distinct Musical Zones):**
   - **Pre-Preamp (`Input EQ` `DISTORT_INEQ*` and/or Output EQ at `EQ Location = INPUT`):** Changes *how* the amp distorts. Cutting lows here tightens palm-mute clarity without thinning post-amp weight; boosting `750–1000 Hz` focuses attack and drives preamp saturation like an integrated overdrive pedal. Note that `Input EQ` and `Output EQ` (when `EQ Location = INPUT`) stack in series alongside Preamp `Low Cut`/`High Cut`/`Input Boost`!
   - **Between Preamp & Power Amp (`EQ Location = PRE P.A.`):** Authentic Mesa/Boogie Mark-series slot. Shapes the already-distorted preamp voice *before* hitting the phase inverter, power tubes, and output transformer—boosting `80 Hz` or `2.2 kHz` drives warm power-tube compression and transformer sag when `Master` (`DISTORT_MASTER`) is turned up.
   - **Post-Power Amp (`EQ Location = OUTPUT`):** Clean, linear final sculpting right before `Level`/`Pan` and the `Cab` block. Alters frequency balance and FOH mix fit without changing preamp or power-amp clipping character.
2. **Master Gating Rules:**
   - `DISTORT_INEQGAIN = 0.00 dB` renders `DISTORT_INEQTYPE`, `DISTORT_INEQFREQ`, and `DISTORT_INEQQ` audibly flat.
   - `DISTORT_EQONOFF = OFF` bypasses `DISTORT_EQTYPE`, `DISTORT_EQPOSITION`, and all eight sliders `DISTORT_EQ1..8`.
   - `DISTORT_EQTYPE` strictly gates active sliders (`EQ1..8` on 8-band; `EQ1..7` on 7-band; `EQ1..5` on 5-band; `EQ1..4` on 4-band & `JMPRE-1`; `EQ1..3` on 3-band).
   - `DISTORT_COMPRESSION = 0.00` bypasses `DISTORT_COMPTYPE` and `DISTORT_THRESHOLD` (saving CPU).
3. **Gain Staging & Unity Leveling Rule (`Level` vs. `Master`):**
   - Neither `Input EQ` nor `Output EQ` provides automatic make-up gain. Large pre-amp boosts drive `Drive`/triodes harder; large `PRE P.A.` boosts drive power tubes harder; large `OUTPUT` boosts raise output level into `Output Comp` and the grid bus.
   - Always treat `Master` (`DISTORT_MASTER`) as a *tone/power-amp-saturation* knob and use **`DISTORT_LEVEL`** exclusively to calibrate final loudness to **`0 dB` on the FM9 Output/Preset Leveling VU meter**.
4. **Dual-Amp Stereo & Parallel Routing Rules (`Input Select` + `Pan` + `Bypass Mode` + `Cab`):**
   - For gapless parallel A/B dual-amp switching (`Amp 1` vs. `Amp 2`), set **`Bypass Mode = MUTE`** on **both** Amp blocks (never `THRU`, which leaks raw DI signal).
   - For simultaneous hard-panned stereo dual-amp walls (`Amp 1 Pan = -100`, `Amp 2 Pan = +100`), confirm downstream `Cab` `Input Mode = Stereo` (Cab 1 Left, Cab 2 Right) and lower each Amp's `Level` by ~`-3 dB` to maintain unity loudness; use `Input Select = LEFT` / `RIGHT` if feeding discrete stereo pre-amp FX into the two amps.
5. **Playback Rig Matching (`Output Mode` + `Cab` + `Power Amp` + `Gain Enhancer`):**
   - **FRFR / FOH / Studio / Headphones:** `Outputtype = FRFR`, `Cab` block active, `Power Amp Modeling = ON`, and `Comptype = GAIN ENHANCER` (`Compression = 1.5–3.5`) for lifelike low-volume feel.
   - **Solid-State Power Amp + Real Guitar Cab:** `Outputtype = SS PWR AMP + CAB`, `Cab` block bypassed on the cab feed, `Power Amp Modeling = ON`, `Speaker Impedance Curve` matched to physical cab, and `GAIN ENHANCER` set to `0` at loud stage volume to prevent runaway acoustic feedback.
   - **Real Tube Power Amp + Real Guitar Cab:** Do **not** use `SS PWR AMP + CAB` (current-drive mismatch); instead disable `Power Amp Modeling` (or zero virtual `Speaker Comp`/`Speaker Drive`/`Thump`).

---

## 5. Settings Recipes (Pro Tips)

### 1. Authentic Mesa/Boogie Mark-Series "V-Curve" Rhythm (Tier 1/2 — Mesa Mark IIC+/IV/V Pre-P.A. Topology)
- **Target Amp Context:** USA IIC+, USA Mark IV, USA Mark V (or any high-gain amp seeking scooped Mark authority)
- **Settings:**
  - `Output EQ Active = ON`
  - `EQ Type = 5 BAND (MARK)`
  - `EQ Location = PRE P.A.`
  - `EQ Band 1 = +5.5` *(80 Hz)*
  - `EQ Band 2 = +1.5` *(240 Hz)*
  - `EQ Band 3 = -8.0` *(750 Hz)*
  - `EQ Band 4 = +3.5` *(2200 Hz)*
  - `EQ Band 5 = +2.5` *(6600 Hz)*
  - `Level` = trimmed so firm palm-mutes hit `0 dB` on FM9 Preset Leveling VU meter
- **Why it works:** Placing `5 BAND (MARK)` at `PRE P.A.` replicates the exact hardware post-preamp/pre-power-amp circuit of a Mesa Mark amplifier—the deep `-8.0` scoop at `750 Hz` clears congested midrange honk while the boosted `80 Hz` and `2.2 kHz` bands push the virtual power tubes into authoritative, razor-tight thrash and prog-metal punch (assign `Output EQ Active` to a footswitch or scene to jump straight to thick, un-scooped leads).

### 2. Integrated Pre-Clipping TS808 / 80s-Tracking Mid-Boost (Tier 1/2 — Cliff Chase / Fractal Input EQ Workflow)
- **Target Amp Context:** Marshall Plexi/JCM800, Friedman, 5150, or Dual Rectifier (zero extra `Drive` or `PEQ` block required)
- **Settings:**
  - `Ineqtype = PEAKING`
  - `Ineqfreq = 800 Hz`
  - `Ineqgain = +5.5 dB`
  - `Ineqq = 1.1`
  - *(Companion Preamp-tab control: `Low Cut Freq = 140 Hz`)*
  - `Level` = trimmed to `0 dB` on Preset Leveling VU meter
- **Why it works:** Pushing a focused `+5.5 dB` bell at `800 Hz` *before* preamp clipping mimics the classic Tube Screamer / studio parametric pre-boost frequency focus—tightening string attack, concentrating distortion in the vocal midrange, and increasing sustain without adding diode-clipping fizz or burning extra grid CPU.

### 3. Drop-Tuned / 7-String Pre-Clipping Tightener + Console Post-Punch (Tier 2 — Modern High-Gain Dual-Stage Technique)
- **Target Amp Context:** High-gain modern amps (Recto, 5153, Diezel, FAS Modern) with extended-range or drop-tuned guitars
- **Settings:**
  - `Ineqtype = LOWSHELF`
  - `Ineqfreq = 180 Hz`
  - `Ineqgain = -4.5 dB`
  - `Ineqq = 0.707`
  - `Output EQ Active = ON`
  - `EQ Type = 3 BAND CONSOLE`
  - `EQ Location = OUTPUT`
  - `EQ Band 1 = +2.5` *(Low)*
  - `EQ Band 2 = +0.5` *(Mid)*
  - `EQ Band 3 = +1.0` *(High)*
  - `Level` = trimmed to `0 dB` VU
- **Why it works:** Cutting `-4.5 dB` below `180 Hz` *before* the preamp eliminates flubby low-B/F# intermodulation mud before distortion happens, while the post-power-amp `3 BAND CONSOLE` Low boost (`+2.5`) restores massive, clean, tight chest-thump with vintage studio-console overshoot *after* clipping is complete.

### 4. Headphone & Low-Volume "Amp-in-the-Room" Feel (`Gain Enhancer`) (Tier 1/2 — Cliff Chase Ares/Cygnus Technique)
- **Target Amp Context:** Any clean, edge-of-breakup, or high-gain amp played via headphones, studio monitors, or quiet IEMs
- **Settings:**
  - `Comptype = GAIN ENHANCER`
  - `Compression = 2.50`
  - `Threshold = -35.0 dB`
  - `Outputtype = FRFR`
  - *(Companion Dynamics-page control: `Clarity = 5.0` to keep low end tight)*
  - `Level` = trimmed to `0 dB` VU
- **Why it works:** Simulates the acoustic energy of a loud guitar cabinet vibrating the guitar's body and strings—adding blooming harmonic sustain and fluid under-the-fingers elasticity at whisper volume without muddying the tone or raising static preamp gain (remember to set `Compression = 0.00` if taking the same preset onto a loud live-cab stage).

### 5. Touch-Sensitive Vintage Blues/Fusion Dynamics (`Feedback` Comp + `Tilt EQ`) (Tier 1/2 — Fractal Dynamics Workflow)
- **Target Amp Context:** Edge-of-breakup Fender Tweed/Blackface, Dumble ODS, Vox AC30, or Plexi
- **Settings:**
  - `Ineqtype = TILT EQ`
  - `Ineqfreq = 1000 Hz`
  - `Ineqgain = +2.0 dB`
  - `Ineqq = 0.707`
  - `Comptype = FEEDBACK`
  - `Compression = 2.20`
  - `Threshold = -32.0 dB`
  - `Output EQ Active = ON`
  - `EQ Type = 3 BAND PASSIVE`
  - `EQ Location = OUTPUT`
  - `EQ Band 1 = +1.5` *(Low)*
  - `EQ Band 2 = +1.0` *(Mid)*
  - `EQ Band 3 = -1.0` *(High)*
  - `Level` = trimmed to `0 dB` VU
- **Why it works:** `FEEDBACK` compression routes output dynamics back into the amp input so heavy pick strokes blossom into juicy, sustained breakup while soft picking or rolling back the guitar volume cleans up effortlessly; the gentle `+2.0 dB` pre-amp `TILT EQ` keeps low strings crisp while `3 BAND PASSIVE` adds warm, smooth vintage fullness post-amp.

### 6. Dual-Amp Hard-Panned Stereo Wall (`Amp 1` + `Amp 2` + Stereo Cab) (Tier 1/2 — FM9 Dual-Amp Architecture)
- **Target Rig Context:** Simultaneous `Amp 1` (e.g., Plexi/AC30 chime) + `Amp 2` (e.g., Recto/5150 crunch) feeding one Stereo `Cab` block (`Input Mode = Stereo`, IR 1 Left, IR 2 Right)
- **Settings:**
  - **Amp 1:** `Input Select = SUM L+R` *(or `LEFT` if discrete stereo FX precede amps)*, `Pan = -100`, `Bypass Mode = MUTE`, `Outputtype = FRFR`, `Level` = `-3.0 dB` below single-amp unity
  - **Amp 2:** `Input Select = SUM L+R` *(or `RIGHT` if discrete stereo FX precede amps)*, `Pan = +100`, `Bypass Mode = MUTE`, `Outputtype = FRFR`, `Output EQ Active = ON`, `EQ Type = 7 BAND CONST Q`, `EQ Location = OUTPUT`, `EQ Band 3 (400 Hz) = -2.0`, `EQ Band 4 (800 Hz) = +1.5`, `Level` = `-3.0 dB` below single-amp unity
- **Why it works:** Hard-panning `Amp 1` (`-100`) and `Amp 2` (`+100`) into a stereo Cab block builds a huge, phase-clean stereo guitar image with complementary midrange voicing; setting `Bypass Mode = MUTE` on both amps guarantees zero raw DI bleed if you toggle either amp off via Scenes, and trimming both `Level` controls keeps total stereo output anchored cleanly at `0 dB` VU.

### 7. Post-P.A. Live FOH Mix Polish (`8 Band Const Q` + Subtle `Output` Comp) (Tier 1/2 — Leon Todd / Cooper Carter Live Mix Workflow)
- **Target Amp Context:** Direct-to-FOH FRFR gigging presets needing band-ready mix translation without spending an external `GEQ`/`PEQ` block
- **Settings:**
  - `Output EQ Active = ON`
  - `EQ Type = 8 BAND CONST Q`
  - `EQ Location = OUTPUT`
  - `EQ Band 1 = -4.0` *(63 Hz)*
  - `EQ Band 2 = -1.5` *(125 Hz)*
  - `EQ Band 3 = -2.0` *(250 Hz)*
  - `EQ Band 4 = 0.0` *(500 Hz)*
  - `EQ Band 5 = +2.0` *(1 kHz)*
  - `EQ Band 6 = +1.5` *(2 kHz)*
  - `EQ Band 7 = -2.5` *(4 kHz)*
  - `EQ Band 8 = -3.0` *(8 kHz)*
  - `Comptype = OUTPUT`
  - `Compression = 1.25`
  - `Threshold = -24.0 dB`
  - `Outputtype = FRFR`
  - `Level` = calibrated to `0 dB` VU (bump `+2.5 dB` on Lead channel)
- **Why it works:** Constant-Q 8-band filtering at `OUTPUT` carves live FOH sub-rumble (`63 Hz`), cabinet mud (`125–250 Hz`), and Fletcher-Munson ear-fatigue fizz (`4–8 kHz`) while lifting `1–2 kHz` mix projection cleanly without disturbing amp saturation, and light `OUTPUT` compression (`1.25` at `-24 dB`) polishes transient spikes like a studio bus limiter.

### 8. Solid-State Power Amp + Real Guitar Cabinet Stage Rig (`SS PWR AMP + CAB` + `JMPRE-1` EQ) (Tier 1 — Fractal Blocks Guide Real-Cab Workflow)
- **Target Rig Context:** FM9 feeding a neutral solid-state power amp (e.g., Matrix / PowerStage) into a real 4x12 or 2x12 guitar cabinet (with `Cab` block bypassed on the stage output, `Power Amp Modeling = ON`, and matching `Speaker Impedance Curve` selected)
- **Settings:**
  - `Outputtype = SS PWR AMP + CAB`
  - `Output EQ Active = ON`
  - `EQ Type = JMPRE-1`
  - `EQ Location = OUTPUT`
  - `EQ Band 1 = +1.5` *(Bass)*
  - `EQ Band 2 = +2.5` *(Middle)*
  - `EQ Band 3 = +1.0` *(Treble)*
  - `EQ Band 4 = -1.5` *(Presence)*
  - `Compression = 0.00` *(disabled to avoid acoustic feedback with real loud stage cab)*
  - `Pan = 0`
  - `Bypass Mode = THRU` *(or `MUTE` if running parallel dual amps)*
  - `Level` = adjusted for clean headroom into the physical solid-state power amp input
- **Why it works:** Switching `Outputtype` to `SS PWR AMP + CAB` eliminates muddy double-compression by deferring physical speaker compression to your real guitar cabinet while keeping the virtual tube-power-amp impedance reaction intact; the active 4-band `JMPRE-1` EQ provides fast stage-room `Bass/Mid/Treble/Presence` fine-tuning, and keeping `Compression = 0.00` avoids acoustic feedback loops on loud stages.

---

## 6. Source Discrepancies

- **FW 13.00 catalog labels vs. FM9-Edit / Hardware UI labels:** The binary-mined FW 13.00 catalog uses terse display labels `Ineqtype` (`DISTORT_INEQTYPE`), `Ineqfreq` (`DISTORT_INEQFREQ`), `Ineqgain` (`DISTORT_INEQGAIN`), `Ineqq` (`DISTORT_INEQQ`), `Comptype` (`DISTORT_COMPTYPE`), and `Outputtype` (`DISTORT_OUTPUTTYPE`), whereas FM9-Edit and the hardware screen label these **Type / Frequency / Gain / Q** (on the *Input EQ* tab), **Comp Type** (on the *Dynamics* tab alongside **Output Comp** and **Comp Threshold**), and **Output Mode** (on the *Advanced / Speaker* tab). The underlying PIDs, ranges, and enum sets match 1:1.
- **Input EQ filter types (`LOWSHELF`, `PEAKING`, `HIGHSHELF`, `TILT EQ`) vs. standalone `Filter` / Preamp `Low Cut`:** Unlike the standalone `Filter` block (or older casual summaries mentioning a dedicated `Low Cut` inside `Ineqtype`), FW 13.00 `DISTORT_INEQTYPE` contains strictly four filter shapes: `LOWSHELF`, `PEAKING`, `HIGHSHELF`, and `TILT EQ`. Dedicated preamp `Low Cut Freq` (`DISTORT_HPFREQ`), `High Cut` (`DISTORT_HICUT`), `Definition` (`DISTORT_DEFINITION`), and `Input Boost` (`DISTORT_BOOST*`) appear on the same *Input EQ* UI page but live in the sibling `Amp-Preamp-ToneStack` split.
- **`EQ Location` (`OUTPUT`, `PRE P.A.`, `INPUT`) vs. community "Post P.A." / "Pre/Post" phrasing:** Community posts and older guides occasionally refer to `OUTPUT` as `Post P.A.` or discuss external pre/post EQ schemes; in FW 13.00, `DISTORT_EQPOSITION` exposes strictly three options: `OUTPUT`, `PRE P.A.`, and `INPUT`.
- **Amp `Output EQ` (11 types, max 8 bands) vs. standalone `GEQ` block (18 types, max 10 bands):** The standalone `GEQ` block includes 10-band Constant/Variable Q, 10-band 2/3-octave, `7 Band Pedal`, `7 Band Bass Pedal`, and a `Master Q` control; the internal Amp `Output EQ` provides the 11 authoritative FW 13.00 types across `DISTORT_EQ1..8` without a separate `Master Q` control.
- **`DISTORT_EQ1..8` blank unit string vs. dB display:** The FW 13.00 catalog emits `DISTORT_EQ1..8` with `min="-12" max="12"` and no `units` attribute (scaling `-1..+1` by `12.0`), whereas the hardware and FM9-Edit display the slider values in decibels (`-12.0` to `+12.0 dB`).
- **`Comp Clarity` (`DISTORT_CLARITY`, pid=76) & `Input Dynamics` (`DISTORT_INDYNAMICS`, pid=105) split boundary:** Although `Comp Clarity` sits next to `Output Comp`, `Comp Type`, and `Comp Threshold` on the FM9 *Dynamics* page, the repository's disjoint AMP partition assigns `DISTORT_CLARITY` and `DISTORT_INDYNAMICS` to `Amp-Preamp-ToneStack`; both are cross-referenced here under interdependencies.
- **2023 Blocks Guide evolution vs. FW 13.00:** The June 2023 Fractal Audio Blocks Guide does not enumerate every later firmware detail (such as explicit documentation of `DISTORT_EQONOFF` gating or full per-band tables for the `JMPRE-1` Output EQ introduced in Axe-Fx III FW 19.02+ and carried into FM9 FW 13.00); §8 of the FW 13.00 brief is authoritative.
- **Excluded system automation parameters:** `DISTORT_BYPASS` and `DISTORT_SCENEIGNORE` exist in the raw FW 13.00 catalog for bypass/scene-ignore automation and are intentionally excluded from the 23 controls in §8 and the XML skeleton.

---

## 7. Sources

- **Tier 1 (Authoritative Fractal Audio Documentation):**
  - Fractal Audio Blocks Guide (June 2023) — *The Amp Block* (Input EQ, Output EQ types and locations, Dynamics / Output Comp `Output` / `Feedback` / `Gain Enhancer`, `Output Mode` `FRFR` vs. `SS Pwr Amp + Cab` caveats, `Input Select`, `Level`, `Pan`, and `Bypass Mode`): https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf
  - Fractal Audio FM9 Owner's Manual — *Amp block architecture, Preset Leveling VU 0 dB workflow, dual-amp stereo/parallel routing, and Output Mode configuration*: https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf
  - Fractal Audio Wiki — *Amp block* (comprehensive parameter notes on Input EQ, Output EQ `OUTPUT`/`PRE P.A.`/`INPUT`, `Output Comp` modes including Cliff Chase's `Gain Enhancer` notes, `FRFR` vs. `SS Pwr Amp + Cab`, and `Master` vs. `Level` gain staging): https://wiki.fractalaudio.com/wiki/index.php?title=Amp_block
  - Fractal Audio Wiki — *Graphic EQ block* (band center frequencies for 8-band `63–8k Hz`, 7-band `100–6.4k Hz`, 5-band Mark `80–6.6k Hz`, Passive 3/4/5-band overshoot behavior, 3-band Console, and 4-band Marshall `JMPRE-1` active EQ): https://wiki.fractalaudio.com/wiki/index.php?title=Graphic_EQ_block
  - Fractal Audio Wiki — *Preset leveling & Amp Level vs. Master Volume*: https://wiki.fractalaudio.com/wiki/index.php?title=Preset_leveling
  - Fractal Audio FM9 & Axe-Fx III Firmware Release Notes — *Ares FW 9.00/9.01 `Gain Enhancer` introduction, Axe-Fx III FW 19.02 `JMPRE-1` Output EQ addition, and Cygnus/FW 13.00 Amp dynamics refinements*: https://www.fractalaudio.com/fm9-downloads/
- **Tier 2 (Community & Expert Engineering Threads):**
  - Fractal Audio Forum — *Cliff Chase technical notes on `Output Comp` (`Output` vs. `Feedback` vs. `Gain Enhancer`), `SS Pwr Amp + Cab` voltage-source vs. tube current-drive power amps, `EQ Location` (`Pre P.A.` Mesa Mark architecture), and dual-amp `Bypass Mode = Mute` best practices*: https://forum.fractalaudio.com/
  - Yek's Guide to the Fractal Audio Amp Models — *Model-specific tone-stack / Mesa Mark graphic EQ / Marshall JMP-1 active EQ lineage*: https://wiki.fractalaudio.com/wiki/index.php?title=Amplifier_models_list
- **Tier 3 (DSP & Circuit Engineering Reference):**
  - Robert Bristow-Johnson — *Audio EQ Cookbook* (2nd-order peaking, shelving, tilt-slope filter transfer functions, Constant-Q vs. Proportional/Variable-Q filter laws, and `Q = 0.707` Butterworth damping): https://www.w3.org/TR/audio-eq-cookbook/
