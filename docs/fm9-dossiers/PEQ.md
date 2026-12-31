# Research Dossier: PEQ (Parametric EQ) — Fractal Audio FM9 (Firmware 13.00)

## 1. Overview

The **PEQ (Parametric EQ)** block on the Fractal Audio FM9 (grid label `PEQ`, up to **4 independent instances**, 4 channels A–D per instance, stereo-in / stereo-out) is a 5-band, fully sweepable parametric equalizer designed for surgical problem-solving, console-style musical tone shaping, and steep outer-band filtering. Unlike the Graphic EQ (`GEQ`) block's fixed frequency centers or the single-band `Filter` block's broad multi-effect toolkit, `PEQ` gives you five concurrent, independently typed bands displayed on a live frequency-response graph, combining steep **6 to 36 dB/octave Blocking** high-pass and low-pass filters on the outer bands (`Band 1` and `Band 5`), selectable **Shelving** and vintage-console **Shelving 2** curves on Bands `1`, `2`, `4`, and `5`, and **Peaking** / **Peaking 2** bell filters across all five bands—plus per-band **Solo** auditioning (`PEQ_SOLO1..5`) for pinpoint frequency hunting.

**DSP architecture & studio lineage.** Fractal's Parametric EQ shares its core biquad and analog-modeled shelving/peaking filter mathematics with the Axe-Fx III and FM3 family, running very cheaply on FM9 DSP while supporting stereo-linked processing across left and right channels. Its two secondary filter families carry deliberate studio-console lineage: **`Shelving 2`** recreates the passive/analog mixing-console shelving response whose slight opposite-direction "overshoot" at the corner knee delivers Pultec- and Neve-like low-end punch and top-end sheen; **`Peaking 2`** models an alternate bandwidth-vs-gain relationship matching standard `Peaking` at ±12 dB while broadening smoothly at modest gain and low Q settings for a less surgical, classic console/graphic-EQ musicality. Reach for `PEQ` pre-amp to sculpt pick attack and tighten sub-bass before tube saturation, or post-cab to clean up FOH rumble/fizz, notch harsh cabinet resonances, and apply footswitchable solo boosts.

---

## 2. Sub-types

The FM9 `PEQ` block has **no block-level sub-type selector** (single Parametric EQ engine across all 4 instances and 4 channels A–D). Instead, its tonal architecture is assembled per band from **five filter archetypes** exposed through `PEQ_TYPE1` through `PEQ_TYPE5`:

1. **`Shelving` (Bands 1, 2, 4, 5):** Clean digital shelving filter (derived in Fractal's filter architecture by summing a low-pass or high-pass stage with the direct signal) that boosts or cuts uniformly below the cutoff on low bands (`Band 1`, `Band 2`) or above the cutoff on high bands (`Band 4`, `Band 5`). Neutral, flat-passband contour without vintage overshoot.
2. **`Shelving 2` (Bands 1, 2, 4, 5):** Vintage passive/analog mixing-console shelving model exhibiting a characteristic opposite-direction "overshoot" (a subtle complementary dip when boosting, or bump when cutting) just inside the shelf knee. Setting `Q` around `0.5–0.707` produces classic analog punch, thickness, and musical weight rather than clinical shelving.
3. **`Peaking` (Bands 1–5):** Standard symmetrical parametric bell filter boosting or cutting up to ±20 dB around center frequency `Frequency N`, with bandwidth controlled by `Q N`. Ideal for accurate, predictable surgical cuts, notches, and focused midrange humps.
4. **`Peaking 2` (Bands 1–5):** Alternate parametric bell filter modeled after classic analog/graphic EQ scaling. As documented by Fractal Audio across its shared PEQ/Filter engine, `Peaking` and `Peaking 2` match at ±12 dB gain, but at other gains and low-Q settings `Peaking 2` yields a wider, smoother bandwidth response—making it the go-to choice for broad, natural, mix-ready musical curves where standard `Peaking` feels overly narrow.
5. **`Blocking` (Bands 1 and 5 only):** Hard-cutoff high-pass (`Band 1`, passing only frequencies *above* `Frequency 1`) and low-pass (`Band 5`, passing only frequencies *below* `Frequency 5`) filter with selectable attenuation steepness from `6 dB/OCT` to `36 dB/OCT` via `PEQ_LOWSLOPE` and `PEQ_HIGHSLOPE`. Completely ignores `Gain 1` / `Gain 5`.

**Key 5-band topological advantage:** Because `Band 2` (low shelf) and `Band 4` (high shelf) also support `Shelving` and `Shelving 2`, you can dedicate `Band 1` to `Blocking` (high-pass low cut) and `Band 5` to `Blocking` (low-pass high cut) while *simultaneously* keeping a vintage low shelf on Band 2, a central bell on Band 3, and a high shelf on Band 4—all inside one low-CPU block.

---

## 3. Parameters (Authoritative FW 13.00 — 30 Controls)

All 30 controllable parameters live on the single `PEQ` panel (EQ controls + Mix/Output controls). Where per-band controls share core DSP mechanics, shared behavior is detailed thoroughly alongside every band-specific range, default, and role distinction.

### Band Frequencies (`PEQ_FREQ1` .. `PEQ_FREQ5`)

#### `PEQ_FREQ1` (Label: "Frequency 1", pid=0)
- **TECHNICAL:** Log-tapered frequency control spanning `20` to `2000 Hz` (default ~`200 Hz`) for Band 1, the lowest-reaching outer band of the PEQ. Functions as the low-shelf corner frequency (`Shelving` / `Shelving 2`), bell center frequency (`Peaking` / `Peaking 2`), or high-pass cutoff frequency (`Blocking`).
- **FUNCTIONAL:** Governs the sub-bass, fundamental low-end, and lower-midrange foundation of the guitar signal. At `20–50 Hz` it barely affects standard-tuned electric guitar (useful only for cleaning subsonic stage rumble); `70–120 Hz` is the universal sweet spot for post-cab `Blocking` high-pass cuts that clear kick/bass clutter while preserving the low E fundamental (`82.4 Hz`); `120–250 Hz` shapes cabinet thump, palm-mute weight, and low-end tightness; `250–600 Hz` reaches into lower-mid body and boxiness; pushing toward `1000–2000 Hz` turns Band 1 into a dramatic telephone/AM-radio high-pass or extra midrange bell.
- **INTERDEPENDENCIES:** Role changes directly with `PEQ_TYPE1` (cutoff for `Blocking`, knee for `Shelving`/`Shelving 2`, bell center for `Peaking`/`Peaking 2`). When `PEQ_SOLO1` is `ON`, sweeping `PEQ_FREQ1` sweeps the isolated audition window across `20–2000 Hz`. When `PEQ_TYPE1 = Blocking`, `PEQ_LOWSLOPE` governs attenuation steepness below `PEQ_FREQ1` and `PEQ_GAIN1` is ignored.

#### `PEQ_FREQ2` (Label: "Frequency 2", pid=1)
- **TECHNICAL:** Log-tapered frequency control spanning `100` to `10000 Hz` (default ~`400 Hz`) for Band 2, the lower-middle band. Acts as bell center frequency (`Peaking` / `Peaking 2`) or low-shelf corner frequency (`Shelving` / `Shelving 2`).
- **FUNCTIONAL:** Primarily targets cabinet boom, woody lower-mid warmth, and mud (`150–500 Hz`), though its wide `10 kHz` ceiling allows it to double as an upper-mid or presence band if desired. Typical uses: `100–160 Hz` as a `Shelving 2` low-end punch boost above a Band 1 `Blocking` cut (Pultec trick); `200–450 Hz` to notch out cardboard-box room/cab mud; `500–800 Hz` for warm, vocal mid body.
- **INTERDEPENDENCIES:** Meaning depends on `PEQ_TYPE2` (bell center vs. low-shelf knee; `Blocking` is unavailable on Band 2). Pairs with `PEQ_Q2` and `PEQ_GAIN2` (at `0.0 dB` gain, sweeping `PEQ_FREQ2` is inaudible unless `PEQ_SOLO2 = ON`). Sweeping `PEQ_FREQ2` with `PEQ_SOLO2 = ON` auditions the targeted low-mid slice in isolation.

#### `PEQ_FREQ3` (Label: "Frequency 3", pid=2)
- **TECHNICAL:** Log-tapered frequency control spanning `100` to `10000 Hz` (default ~`800 Hz`) for Band 3, the dedicated center midrange band. Always operates as a bell center frequency because `PEQ_TYPE3` supports peaking types only.
- **FUNCTIONAL:** The centerpiece for guitar vocal character, pick attack, and mix projection. Sweeping `400–600 Hz` targets nasal honk or Clapton-style fat mid pushes; `720–1200 Hz` is the iconic Tube Screamer / Rockman / 80s-tracking / live lead-boost zone where human hearing is maximally sensitive; `1500–3000 Hz` dials aggressive bite, string grind, and upper-mid presence; `3000–6000 Hz` reaches into harsh cabinet fizz/whistle notching if Band 4 is busy elsewhere.
- **INTERDEPENDENCIES:** Governed solely by `PEQ_TYPE3` (`Peaking` vs. `Peaking 2`), `PEQ_Q3`, and `PEQ_GAIN3`. Inaudible at `PEQ_GAIN3 = 0 dB` unless `PEQ_SOLO3 = ON`, in which case sweeping `PEQ_FREQ3` audits the isolated bandpass region.

#### `PEQ_FREQ4` (Label: "Frequency 4", pid=3)
- **TECHNICAL:** Log-tapered frequency control spanning `100` to `10000 Hz` (default ~`1600 Hz`) for Band 4, the upper-middle band. Functions as bell center frequency (`Peaking` / `Peaking 2`) or high-shelf corner frequency (`Shelving` / `Shelving 2`).
- **FUNCTIONAL:** Workhorse band for bite, presence, harshness surgery, and secondary high-shelving. At `1.5–3 kHz`, shapes pick articulation and crunch aggression; `3.2–5.5 kHz` is the prime cabinet-whistle and "ice-pick/fizz" notch zone (especially around `3.8–4.5 kHz` on Vintage 30 IRs at stage volume); `4–8 kHz` in `Shelving` or `Shelving 2` mode adds silky studio sheen or softens brittle treble *underneath* a Band 5 `Blocking` low-pass filter.
- **INTERDEPENDENCIES:** Role depends on `PEQ_TYPE4` (bell center vs. high-shelf corner; `Blocking` is unavailable on Band 4). Coupled with `PEQ_Q4` and `PEQ_GAIN4`, and actively swept during isolated auditioning when `PEQ_SOLO4 = ON`.

#### `PEQ_FREQ5` (Label: "Frequency 5", pid=4)
- **TECHNICAL:** Log-tapered frequency control spanning `200` to `20000 Hz` (default ~`3200 Hz`) for Band 5, the highest-reaching outer band of the PEQ. Functions as high-shelf corner frequency (`Shelving` / `Shelving 2`), bell center frequency (`Peaking` / `Peaking 2`), or low-pass cutoff frequency (`Blocking`).
- **FUNCTIONAL:** Controls top-end air, chime, sizzle, and FOH fizz containment. At `2000–4000 Hz` (especially in `Blocking` mode) it produces dark jazz or telephone/AM-radio voicings; `5500–8500 Hz` in `Blocking` mode is the standard post-cab high-cut sweet spot to remove unnatural mic hiss and high-gain fizz while letting speaker bite breathe; `8000–14000 Hz` in `Shelving` or `Shelving 2` mode adds acoustic/clean "air" sparkle; at `20000 Hz` a high-blocking filter is effectively wide open and transparent.
- **INTERDEPENDENCIES:** Role shifts directly with `PEQ_TYPE5` (cutoff for `Blocking`, knee for `Shelving`/`Shelving 2`, center for `Peaking`/`Peaking 2`). When `PEQ_TYPE5 = Blocking`, `PEQ_HIGHSLOPE` sets roll-off steepness above `PEQ_FREQ5` and `PEQ_GAIN5` is ignored. Sweeps the isolated audition region when `PEQ_SOLO5 = ON`.

---

### Band Q / Bandwidth (`PEQ_Q1` .. `PEQ_Q5`)

Shared DSP behavior: All five `Q` controls are log-tapered dimensionless quality factors spanning `0.1` to `10` (default `0.707`, the $1/\sqrt{2}$ maximally flat Butterworth damping value). On bell filters (`Peaking`/`Peaking 2`), lower `Q` widens the affected bandwidth (broad, gentle musical contour) while higher `Q` narrows it into a sharp spike or surgical notch. On `Shelving`, `0.707` yields a flat, overshoot-free transition while higher values add corner resonance; on `Shelving 2`, `Q` specifically scales the vintage passive-console knee overshoot (Fractal recommends `0.5–0.707` for authentic classic mixing-console character). On `Blocking` (Bands 1 and 5 only), attenuation steepness is set by `PEQ_LOWSLOPE`/`PEQ_HIGHSLOPE`, while `Q` governs corner damping/resonance on multi-pole slopes (`12 dB/OCT` and steeper; `0.707` = maximally flat Butterworth corner, higher values add a subtle resonant bump right at the cutoff edge before rolling off; a 1st-order `6 dB/OCT` slope has no resonant corner peak).

#### `PEQ_Q1` (Label: "Q 1", pid=5)
- **TECHNICAL:** Log-tapered dimensionless quality factor (`0.1` to `10`, default `0.707`) controlling Band 1 bandwidth, shelf transition/overshoot, or corner resonance.
- **FUNCTIONAL:** Keep near `0.5–0.707` when Band 1 is `Shelving`/`Shelving 2` for big, organic low-end weight, or at `0.707` when `Blocking` for a clean, bump-free high-pass cut. Slightly raising `Q 1` (`1.0–1.5`) on a `Blocking` low cut (`12 dB/OCT`+) adds a subtle resonant thump right at the cutoff corner (useful to preserve cabinet punch around `85–100 Hz` while still removing sub-low rumble). High values (`4.0–10.0`) on `Peaking` turn Band 1 into a surgical low-end room-boom or bass-feedback notch.
- **INTERDEPENDENCIES:** Behavior depends on `PEQ_TYPE1` (`Peaking 2` stays wider than `Peaking` at modest gains for the same `Q 1`; `Shelving 2` uses `Q 1` to scale console overshoot; `Blocking` defers steepness to `PEQ_LOWSLOPE` and `Q 1` has no resonant peak at `6 dB/OCT`). Also defines the isolation width when `PEQ_SOLO1 = ON`.

#### `PEQ_Q2` (Label: "Q 2", pid=6)
- **TECHNICAL:** Log-tapered dimensionless quality factor (`0.1` to `10`, default `0.707`) governing Band 2 bell bandwidth or low-shelf transition/overshoot.
- **FUNCTIONAL:** Use low values (`0.4–0.9`) for broad low-mid warmth or vintage `Shelving 2` Pultec-style bass lifts (`0.5–0.707`). Use moderate values (`1.5–3.0`) to clean up muddy `250–450 Hz` buildup without hollowing out the tone, or high values (`5.0–10.0`) to surgically carve out a single resonant cabinet/room boom node.
- **INTERDEPENDENCIES:** Scales differently between `Peaking` and `Peaking 2` (wider curve on `Peaking 2` away from ±12 dB), controls knee overshoot on `Shelving 2`, and sets the audition bandwidth when `PEQ_SOLO2 = ON`. Inert on full-mix audio when `PEQ_GAIN2 = 0 dB` (unless `PEQ_SOLO2 = ON`).

#### `PEQ_Q3` (Label: "Q 3", pid=7)
- **TECHNICAL:** Log-tapered dimensionless quality factor (`0.1` to `10`, default `0.707`) governing the bell bandwidth of Band 3 (peaking-only center band).
- **FUNCTIONAL:** Low values (`0.3–0.8`) create wide, natural midrange pushes or scoops (ideal for broad FRFR mix-cut lifts around `770–1000 Hz`); moderate values (`1.0–2.0`) produce focused, vocal Tube Screamer or solo-boost mid humps; high values (`5.0–10.0`) deliver surgical nasal-honk or acoustic-feedback elimination.
- **INTERDEPENDENCIES:** Directly coupled with `PEQ_TYPE3` (`Peaking 2` broadens bandwidth relative to `Peaking` at modest gain settings) and `PEQ_GAIN3` (no audible effect at `0 dB` gain except when `PEQ_SOLO3 = ON`, where `Q 3` narrows or widens the soloed bandpass sweep).

#### `PEQ_Q4` (Label: "Q 4", pid=8)
- **TECHNICAL:** Log-tapered dimensionless quality factor (`0.1` to `10`, default `0.707`) controlling Band 4 bell bandwidth or high-shelf knee/overshoot.
- **FUNCTIONAL:** Use low values (`0.5–0.8`) in `Shelving`/`Shelving 2` mode for silky studio-console presence and treble tilt, moderate values (`1.2–2.5`) for upper-mid bite shaping (`2–3 kHz`), and high values (`5.0–10.0`) in `Peaking` mode for pinpoint surgical notching of piercing `3.5–5 kHz` speaker/IR fizz whistles without darkening surrounding guitar harmonics.
- **INTERDEPENDENCIES:** Interacts with `PEQ_TYPE4` (bell width vs. `Peaking 2` broader scaling vs. `Shelving 2` knee overshoot) and defines the auditioning window when `PEQ_SOLO4 = ON`.

#### `PEQ_Q5` (Label: "Q 5", pid=9)
- **TECHNICAL:** Log-tapered dimensionless quality factor (`0.1` to `10`, default `0.707`) governing Band 5 high-shelf slope/overshoot, bell bandwidth, or high-blocking cutoff corner damping.
- **FUNCTIONAL:** Leave near `0.5–0.707` on `Shelving`/`Shelving 2` for smooth console sheen and air, or at `0.707` on `Blocking` for a transparent, flat-corner high cut. Raising `Q 5` slightly (`1.0–1.5`) on a `Blocking` low-pass (`12 dB/OCT`+) creates a subtle presence bump right before top-end roll-off (reminiscent of guitar-speaker cone resonance); high values (`4.0–10.0`) on `Peaking` isolate and notch upper-treble sizzle or harmonic whine.
- **INTERDEPENDENCIES:** Meaning tracks `PEQ_TYPE5` (`Blocking` defers slope steepness to `PEQ_HIGHSLOPE`, and `6 dB/OCT` has no resonant corner peak; `Shelving 2` uses `Q 5` for overshoot; `Peaking 2` broadens relative to `Peaking` away from ±12 dB). Sets the auditioning filter width when `PEQ_SOLO5 = ON`.

---

### Band Gains (`PEQ_GAIN1` .. `PEQ_GAIN5`)

Shared DSP behavior: All five gain controls are linear-tapered decibel trims spanning `-20` to `+20 dB` (0.05 dB step, default `0.00 dB`). At `0.00 dB` a peaking or shelving band is bypassed-flat with zero tonal coloration. The PEQ block applies **no automatic make-up gain**, so cumulative boosts increase block output level and should be balanced with `PEQ_LEVEL`.

#### `PEQ_GAIN1` (Label: "Gain 1", pid=10)
- **TECHNICAL:** Linear gain control (`-20` to `+20 dB`, default `0.00 dB`) setting the boost or cut amplitude of Band 1 for shelving and peaking types.
- **FUNCTIONAL:** For post-cab low-end management, modest moves (`-2` to `-4 dB` to de-boom, or `+2` to `+3.5 dB` on `Shelving 2` for thick chest thump) preserve natural headroom; large cuts (`-8` to `-20 dB`) on high-Q `Peaking` deeply notch resonant room/cab frequencies. Extreme boosts (`+10` to `+20 dB`) pre-amp can intentionally saturate low frequencies for sludgy fuzz textures.
- **INTERDEPENDENCIES:** **Completely ignored when `PEQ_TYPE1 = Blocking`** (in `Blocking` mode, `PEQ_LOWSLOPE` replaces Gain in the hardware/editor UI). At `0.00 dB`, `PEQ_FREQ1` and `PEQ_Q1` have no audible effect unless `PEQ_TYPE1 = Blocking` or `PEQ_SOLO1 = ON`. Significant boosts raise overall signal level and require trim at `PEQ_LEVEL`.

#### `PEQ_GAIN2` (Label: "Gain 2", pid=11)
- **TECHNICAL:** Linear gain control (`-20` to `+20 dB`, default `0.00 dB`) setting the boost or cut of Band 2 at `PEQ_FREQ2` (peaking) or across the low shelf below `PEQ_FREQ2` (shelving).
- **FUNCTIONAL:** Sweet spot for post-cab mud cleanup is `-1.5` to `-4 dB` around `200–450 Hz`; for Pultec-style low-shelf punch (`Shelving 2` at `80–120 Hz`), `+2` to `+4 dB`. Deep cuts (`-6` to `-12 dB`) with high `Q 2` surgically remove stubborn cabinet-resonance peaks.
- **INTERDEPENDENCIES:** Always active across all four `PEQ_TYPE2` modes (since Band 2 has no `Blocking`). On `Peaking 2`, effective bandwidth relative to `Peaking` differs away from ±12 dB. At `0.00 dB`, `PEQ_FREQ2` and `PEQ_Q2` are audibly inactive unless `PEQ_SOLO2 = ON`.

#### `PEQ_GAIN3` (Label: "Gain 3", pid=12)
- **TECHNICAL:** Linear gain control (`-20` to `+20 dB`, default `0.00 dB`) setting the bell boost or cut of Band 3 centered at `PEQ_FREQ3`.
- **FUNCTIONAL:** Post-cab, `+1.5` to `+4 dB` around `800–1200 Hz` cuts a guitar cleanly through a dense band mix without sounding harsh, whereas `-2` to `-5 dB` around `500–800 Hz` scoops mids for modern metal rhythm. Pre-amp, larger boosts (`+4` to `+12 dB` around `750–1000 Hz`) drive the amp block's input stage harder into singing, compressed mid-focused overdrive (80s tracking / Rockman / Tube Screamer style).
- **INTERDEPENDENCIES:** Always active on both `PEQ_TYPE3` options (`Peaking` and `Peaking 2`). Interacts with `PEQ_TYPE3` (width scaling on `Peaking 2` away from ±12 dB) and `PEQ_LEVEL` (no auto make-up gain). At `0.00 dB`, Band 3 is flat unless `PEQ_SOLO3 = ON`.

#### `PEQ_GAIN4` (Label: "Gain 4", pid=13)
- **TECHNICAL:** Linear gain control (`-20` to `+20 dB`, default `0.00 dB`) setting the bell boost/cut at `PEQ_FREQ4` or high-shelf boost/cut above `PEQ_FREQ4`.
- **FUNCTIONAL:** Typical surgical harshness/whistle cuts sit around `-2` to `-6 dB` (`3.5–5 kHz` with narrow `Q 4`); broad presence/console-sheen lifts (`Shelving 2`) work best at `+1` to `+3 dB`. Avoid heavy wide boosts above `3 kHz` at stage volume due to Fletcher-Munson ear sensitivity.
- **INTERDEPENDENCIES:** Always active across all four `PEQ_TYPE4` options (no `Blocking` on Band 4). Interacts with `PEQ_TYPE4` (`Peaking 2` width scaling; `Shelving 2` overshoot scales with gain) and `PEQ_LEVEL`. At `0.00 dB`, Band 4 is flat unless `PEQ_SOLO4 = ON`.

#### `PEQ_GAIN5` (Label: "Gain 5", pid=14)
- **TECHNICAL:** Linear gain control (`-20` to `+20 dB`, default `0.00 dB`) setting the boost or cut amplitude of Band 5 for high-shelving and peaking types.
- **FUNCTIONAL:** On clean/acoustic presets, `+1` to `+3 dB` (`Shelving` or `Shelving 2` around `6–12 kHz`) opens up sparkle and studio air; on bright high-gain presets, `-2` to `-6 dB` smoothly tames treble sizzle without the hard wall of a `Blocking` filter. Deep negative values (`-8` to `-20 dB`) with high `Q 5` on `Peaking` kill narrow high-frequency whistles.
- **INTERDEPENDENCIES:** **Completely ignored when `PEQ_TYPE5 = Blocking`** (where `PEQ_HIGHSLOPE` replaces Gain in the UI). At `0.00 dB`, `PEQ_FREQ5` and `PEQ_Q5` are inaudible unless `PEQ_TYPE5 = Blocking` or `PEQ_SOLO5 = ON`. Large boosts require compensation via `PEQ_LEVEL`.

---

### Band Filter Types (`PEQ_TYPE1` .. `PEQ_TYPE5`)

#### `PEQ_TYPE1` (Label: "Type 1", pid=15) — enum (5 options)
- **TECHNICAL:** Selects the DSP filter topology for outer low Band 1 (`20–2000 Hz`, default `Shelving`). Determines whether Band 1 acts as a low shelf, passive low shelf, parametric bell, alternate bell, or high-pass low-blocking filter.
- **FUNCTIONAL:** Sets Band 1's structural job—choose `Blocking` for FOH/pre-amp sub-bass cleanup, `Shelving 2` for fat studio-console bass warmth, `Shelving` for clean bass tilt, or `Peaking`/`Peaking 2` to use Band 1 as an extra low/low-mid bell.
- **INTERDEPENDENCIES:** Master gating control for Band 1: selecting `Blocking` activates `PEQ_LOWSLOPE` (`6–36 dB/OCT`) and causes `PEQ_GAIN1` to be ignored; selecting `Shelving 2` repurposes `PEQ_Q1` to dial passive-EQ knee overshoot; selecting `Peaking 2` alters bandwidth scaling relative to `PEQ_Q1` and `PEQ_GAIN1`.
- **ENUM VALUES:**
  - **`Shelving`** (ordinal 0):
    - *Technical:* Standard clean digital low-shelf filter (low-pass plus direct derivation) boosting or cutting all frequencies uniformly below `Frequency 1` with no inherent overshoot at Butterworth `Q 1 = 0.707`.
    - *Functional:* Default setting; choose for transparent bass boosts or cuts—like a studio-clean amp Bass control—when you want predictable, uncolored low-end shelving.
  - **`Peaking`** (ordinal 1):
    - *Technical:* Standard symmetrical 2nd-order parametric bell filter centered at `Frequency 1` with bandwidth controlled directly by `Q 1` and amplitude by `Gain 1` (±20 dB).
    - *Functional:* Choose when you need Band 1 to surgically notch a resonant room/cab boom (e.g., `120–220 Hz` at high `Q 1`) or carve a focused low-end punch without altering sub-bass below it.
  - **`Blocking`** (ordinal 2):
    - *Technical:* High-pass (low-blocking) filter passing only frequencies above `Frequency 1` and attenuating everything below it at the slope set by `Low Cut Slope` (`6` to `36 dB/OCT`); `Gain 1` is ignored.
    - *Functional:* Go-to choice for cleaning sub-bass rumble (`70–120 Hz` post-cab) or tightening flubby lows ahead of high-gain amps (`100–200 Hz` pre-amp) without muddying the mix.
  - **`Shelving 2`** (ordinal 3):
    - *Technical:* Analog-modeled passive/console low-shelf filter exhibiting a complementary opposite-direction knee overshoot near `Frequency 1`, with overshoot contour governed by `Q 1` (classic sweet spot `0.5–0.707`).
    - *Functional:* Reach for `Shelving 2` when you want Pultec- or vintage-console-style low-end weight and punch—boosting lows subtly tightens the mud zone just above the corner, and cutting lows preserves a tiny organic thump at the boundary instead of sounding thin.
  - **`Peaking 2`** (ordinal 4):
    - *Technical:* Alternate bell filter matching `Peaking` at ±12 dB gain while exhibiting a different, broader bandwidth response at lower `Q 1` and modest gain settings (classic analog/graphic-EQ curve behavior).
    - *Functional:* Choose over standard `Peaking` for broad, musical low-end and low-mid shaping where standard `Peaking` feels overly narrow or clinical.

#### `PEQ_TYPE2` (Label: "Type 2", pid=16) — enum (4 options)
- **TECHNICAL:** Selects the DSP filter topology for lower-mid Band 2 (`100–10000 Hz`, default `Peaking`). Supports peaking and **low-shelving** curves (no `Blocking` option).
- **FUNCTIONAL:** Ordinarily used as a `Peaking` or `Peaking 2` low-mid bell (`200–600 Hz` mud/body control), but its `Shelving` / `Shelving 2` options are a secret weapon whenever Band 1 is occupied as a `Blocking` high-pass filter and you still want a low-shelf boost or cut.
- **INTERDEPENDENCIES:** Controls the meaning of `PEQ_FREQ2` and `PEQ_Q2` (bell vs. low-shelf knee/overshoot). `PEQ_GAIN2` remains active in all four modes, and `PEQ_LOWSLOPE` never affects Band 2.
- **ENUM VALUES:**
  - **`Peaking`** (ordinal 0):
    - *Technical:* Standard symmetrical parametric bell centered at `Frequency 2` with bandwidth governed by `Q 2` and boost/cut by `Gain 2`.
    - *Functional:* Default workhorse for accurately cutting boxy lower-mids (`250–450 Hz`) or surgically notching cabinet resonances.
  - **`Shelving`** (ordinal 1):
    - *Technical:* Clean digital low-shelf filter boosting or cutting uniformly below `Frequency 2` (`100–10000 Hz`) with flat passband response at `Q 2 = 0.707`.
    - *Functional:* Choose when Band 1 is busy handling `Blocking` (HPF) and you want a clean low-end body lift or gentle bass trim below `150–400 Hz`.
  - **`Shelving 2`** (ordinal 2):
    - *Technical:* Vintage passive/console low-shelf filter below `Frequency 2` with opposite-direction knee overshoot shaped by `Q 2` (`0.5–0.707` recommended).
    - *Functional:* Ideal paired right after a Band 1 `Blocking` high-pass filter—gives Pultec/Neve-style warm low-end punch around `100–180 Hz` while Band 1 keeps sub-70 Hz rumble safely walled off.
  - **`Peaking 2`** (ordinal 3):
    - *Technical:* Alternate parametric bell matching `Peaking` at ±12 dB while broadening smoothly at modest gains and low `Q 2` values.
    - *Functional:* Pick for wide, forgiving warmth lifts or smooth lower-mid scoops that sound organic and console-like rather than surgical.

#### `PEQ_TYPE3` (Label: "Type 3", pid=17) — enum (2 options)
- **TECHNICAL:** Selects between standard `Peaking` and alternate `Peaking 2` bell curves for central midrange Band 3 (`100–10000 Hz`, default `Peaking`). Neither shelving nor blocking is available on Band 3.
- **FUNCTIONAL:** Dedicated midrange centerpiece—choose `Peaking` for precision notching and focused mid-humps, or `Peaking 2` for wide, smooth vocal lifts and musical mix-cut curves.
- **INTERDEPENDENCIES:** Directly shapes how `PEQ_Q3` and `PEQ_GAIN3` interact (bandwidth vs. gain behavior away from ±12 dB). Completely unaffected by `PEQ_LOWSLOPE` or `PEQ_HIGHSLOPE`.
- **ENUM VALUES:**
  - **`Peaking`** (ordinal 0):
    - *Technical:* Standard symmetrical parametric bell centered at `Frequency 3` with tightly predictable bandwidth governed by `Q 3`.
    - *Functional:* Default choice for surgical midrange notches, focused Tube Screamer (`~750 Hz`) or 80s-tracking (`1 kHz`) pre-amp humps, and exact curve reproducibility.
  - **`Peaking 2`** (ordinal 1):
    - *Technical:* Alternate parametric bell matching `Peaking` at ±12 dB while spreading wider at lower `Q 3` and modest boost/cut settings.
    - *Functional:* Reach for `Peaking 2` on post-cab lead boosts (`800–1200 Hz`, `+2` to `+4 dB`) or broad midrange scoops when you want a smoother, classic-console bell that blends naturally without honk.

#### `PEQ_TYPE4` (Label: "Type 4", pid=18) — enum (4 options)
- **TECHNICAL:** Selects the DSP filter topology for upper-mid Band 4 (`100–10000 Hz`, default `Peaking`). Supports peaking and **high-shelving** curves (no `Blocking` option).
- **FUNCTIONAL:** Dual-purpose upper-midrange specialist: use `Peaking` for surgical `3.5–5 kHz` fizz/whistle notches or upper-mid bite, or switch to `Shelving`/`Shelving 2` to sculpt treble sheen while `Band 5` handles `Blocking` low-pass fizz removal.
- **INTERDEPENDENCIES:** Governs how `PEQ_FREQ4` and `PEQ_Q4` behave (bell center/width vs. high-shelf knee/overshoot). `PEQ_GAIN4` is always active across all four options; `PEQ_HIGHSLOPE` never affects Band 4.
- **ENUM VALUES:**
  - **`Peaking`** (ordinal 0):
    - *Technical:* Standard symmetrical parametric bell centered at `Frequency 4` with bandwidth set by `Q 4` and amplitude by `Gain 4`.
    - *Functional:* Default choice for surgical harshness/whistle notches (`3.5–5 kHz` at high `Q 4`) and targeted upper-mid string-attack shaping (`1.8–3 kHz`).
  - **`Shelving`** (ordinal 1):
    - *Technical:* Clean digital high-shelf filter boosting or cutting uniformly above `Frequency 4` (`100–10000 Hz`) with flat passband at `Q 4 = 0.707`.
    - *Functional:* Choose when Band 5 is dedicated to `Blocking` (LPF) and you still need a clean, broad brightness lift or treble cut above `2.5–6 kHz`.
  - **`Shelving 2`** (ordinal 2):
    - *Technical:* Vintage passive/console high-shelf filter above `Frequency 4` featuring opposite-direction knee overshoot shaped by `Q 4` (`0.5–0.707` classic range).
    - *Functional:* Use underneath a Band 5 `Blocking` high cut to impart expensive mixing-console sparkle and bite (`4–6 kHz`) or smooth analog top-end rounding without dulling upper mids.
  - **`Peaking 2`** (ordinal 3):
    - *Technical:* Alternate parametric bell matching `Peaking` at ±12 dB while yielding a wider, gentler bandwidth curve at modest gains and low `Q 4`.
    - *Functional:* Choose for broad, musical presence lifts or gentle ear-fatigue dips across `2–4 kHz` without the narrow pinch of a surgical bell.

#### `PEQ_TYPE5` (Label: "Type 5", pid=19) — enum (5 options)
- **TECHNICAL:** Selects the DSP filter topology for outer high Band 5 (`200–20000 Hz`, default `Shelving`). Supports high-shelving, passive high-shelving, peaking bells, and low-pass high-blocking filtering.
- **FUNCTIONAL:** Defines the top-end ceiling of your preset—choose `Blocking` for FOH/post-cab fizz roll-off, `Shelving 2` for airy vintage console sheen, `Shelving` for clean treble adjustment, or `Peaking`/`Peaking 2` for an extra upper-frequency surgical bell.
- **INTERDEPENDENCIES:** Master gating control for Band 5: selecting `Blocking` activates `PEQ_HIGHSLOPE` (`6–36 dB/OCT`) and causes `PEQ_GAIN5` to be ignored; selecting `Shelving 2` uses `PEQ_Q5` to dial passive-console overshoot; selecting `Peaking 2` alters low-Q/modest-gain bandwidth behavior.
- **ENUM VALUES:**
  - **`Shelving`** (ordinal 0):
    - *Technical:* Standard clean digital high-shelf filter (high-pass plus direct derivation) boosting or cutting uniformly above `Frequency 5` with maximally flat knee at `Q 5 = 0.707`.
    - *Functional:* Default setting; choose for transparent treble or acoustic air adjustments when you want an uncolored, predictable top-end shelf.
  - **`Peaking`** (ordinal 1):
    - *Technical:* Standard symmetrical 2nd-order parametric bell filter centered at `Frequency 5` (`200–20000 Hz`) with bandwidth governed by `Q 5`.
    - *Functional:* Choose when you want an extra high-frequency surgical bell (e.g., notching a narrow `5–8 kHz` sizzle peak while keeping open air above it).
  - **`Blocking`** (ordinal 2):
    - *Technical:* Low-pass (high-blocking) filter passing only frequencies below `Frequency 5` and attenuating everything above it at the slope set by `High Cut Slope` (`6` to `36 dB/OCT`); `Gain 5` is ignored.
    - *Functional:* Essential post-cab tool (`6–8.5 kHz`) for stripping harsh mic fizz, high-gain aliasing, and brittle FOH top end, or dialing dark jazz and AM-radio effects (`2.5–4 kHz`).
  - **`Shelving 2`** (ordinal 3):
    - *Technical:* Analog-modeled passive/console high-shelf filter above `Frequency 5` introducing opposite-direction knee overshoot governed by `Q 5` (`0.5–0.707` sweet spot).
    - *Functional:* Choose for glossy studio-console top-end sheen (`5–10 kHz`) or musical high-end taming that keeps upper-midrange punch intact right below the cut knee.
  - **`Peaking 2`** (ordinal 4):
    - *Technical:* Alternate bell filter matching `Peaking` at ±12 dB while offering wider bandwidth scaling at lower `Q 5` and modest gains.
    - *Functional:* Choose for broad, smooth upper-presence enhancements where a standard bell sounds overly pointed.

---

### Mix & Output Stage (`PEQ_LEVEL`, `PEQ_PAN`, `PEQ_BYPASSMODE`)

#### `PEQ_LEVEL` (Label: "Level", pid=20)
- **TECHNICAL:** Linear post-EQ output gain stage spanning `-80` to `+20 dB` (default `0.0 dB` unity), applied equally to both stereo channels after all five filter bands.
- **FUNCTIONAL:** Serves two critical roles: (1) **unity-gain compensation**—because PEQ has no auto make-up gain, pull `Level` down after big boosts (or nudge up after deep cuts) so toggling the block doesn't fool your ears with loudness bias or clip downstream blocks; (2) **footswitchable solo/clean volume boost**—raise `+2` to `+4 dB` post-cab alongside a midrange bump (or pre-amp to push tube saturation harder).
- **INTERDEPENDENCIES:** Completely bypassed when `PEQ_BYPASSMODE = THRU` (making it ideal for footswitchable solo boosts) and muted when `PEQ_BYPASSMODE = MUTE`. Operates downstream of all five EQ bands and in parallel with `PEQ_PAN` (Balance).

#### `PEQ_PAN` (Label: "Pan", pid=21)
- **TECHNICAL:** Linear stereo output balance control spanning `-100` (full left) through `0` (center, default) to `+100` (full right). Displayed as **Balance** on the FM9 hardware Mix page (`PEQ_PAN` in the FW 13.00 catalog). Uses a stereo balance attenuation law—moving left attenuates the right channel and vice versa—rather than mono-summing pan.
- **FUNCTIONAL:** Leave at `0` for normal centered stereo rigs. Offset left or right to rebalance an asymmetric dual-amp/cab stereo spread, or pan hard left/right when placing a `PEQ` block on a parallel branch dedicated to one side of a stereo signal chain.
- **INTERDEPENDENCIES:** Applies after all five stereo-linked EQ bands alongside `PEQ_LEVEL`. Completely bypassed when `PEQ_BYPASSMODE = THRU`. Unlike the `Filter` block's independent `Panl`/`Panr`, centering `PEQ_PAN` preserves stereo separation and cannot collapse stereo to mono.

#### `PEQ_BYPASSMODE` (Label: "Bypass Mode", pid=22) — enum (2 options)
- **TECHNICAL:** Two-state bypass routing selector (`THRU` or `MUTE`) on the Mix page. Because `PEQ` has no wet/dry Mix parameter and no time-based spillover tails, only shunt pass-through and full output muting are provided.
- **FUNCTIONAL:** Leave on `THRU` for standard serial pre-amp or post-cab EQ and solo boosts. Switch to `MUTE` whenever `PEQ` lives on a parallel row alongside a dry shunt so bypassing silences that branch cleanly instead of leaking duplicate dry audio.
- **INTERDEPENDENCIES:** Governs whether `PEQ_LEVEL`, `PEQ_PAN`, all five EQ bands, and any active `PEQ_SOLO1..5` switches revert to a transparent shunt (`THRU`) or complete silence (`MUTE`) on bypass. Using `THRU` on a parallel branch alongside a dry shunt causes an unwanted ~`+6 dB` dry-signal jump when bypassed.
- **ENUM VALUES:**
  - **`THRU`** (ordinal 0):
    - *Technical:* Completely disengages all five EQ bands, Solo auditioning, `Level`, and `Pan` (Balance) on bypass, routing input straight to output identically to a grid shunt.
    - *Functional:* Default and correct setting for virtually all serial pre-amp and post-cab EQ applications, including footswitchable solo boosts (bypass returns cleanly to unity gain). Never use on a parallel wet branch alongside a dry path.
  - **`MUTE`** (ordinal 1):
    - *Technical:* Silences both left and right outputs completely whenever the PEQ block is bypassed.
    - *Functional:* Choose when the PEQ sits on a parallel grid lane (e.g., parallel mid-boost or parallel band-filtered effect leg) or when you want bypassing the block to act as a hard signal kill-switch.

---

### Per-Band Solo Auditioning (`PEQ_SOLO1` .. `PEQ_SOLO5`)

Shared DSP behavior: Added via Fractal firmware update (*"Added Solo feature to Parametric EQ block. When a band is soloed the frequency range for that band is isolated allowing the user to fine-tune the band"*). When switched `ON`, the PEQ temporarily isolates the frequency slice/region governed by that band's `Frequency`, `Q`, and `Type`, muting the surrounding spectrum so you can audition exactly what that band encompasses without guessing or blasting +10 dB resonant spikes into your monitors. **Live-rig safety rule:** Always return all `Solo 1..5` switches to `OFF` after dialing in your EQ and before saving a performance preset—leaving any `Solo` switch `ON` restricts the block's output strictly to that band's isolated window.

#### `PEQ_SOLO1` (Label: "Solo 1", pid=25) — enum (2 options)
- **TECHNICAL:** Two-state audition toggle (`OFF` / `ON`, default `OFF`) that isolates Band 1's active frequency region (`20–2000 Hz`, shaped by `PEQ_FREQ1`, `PEQ_Q1`, and `PEQ_TYPE1`).
- **FUNCTIONAL:** Engage temporarily while sweeping `Frequency 1` to pinpoint sub-bass stage rumble, palm-mute boom, or the exact low-cut boundary (`70–120 Hz`) before switching back `OFF` to judge the cut in full-spectrum context.
- **INTERDEPENDENCIES:** Tracks `PEQ_FREQ1`, `PEQ_Q1`, and `PEQ_TYPE1` live. Overrides normal full-spectrum EQ monitoring while `ON`; disengaged whenever the PEQ block is bypassed in `THRU` mode.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Disables Band 1 solo isolation so the PEQ runs normal full-spectrum 5-band processing.
    - *Functional:* Required normal operating state for playing, recording, and saving live presets.
  - **`ON`** (ordinal 1):
    - *Technical:* Isolates Band 1's frequency region at the block output, muting out-of-band spectrum so you hear only what Band 1 targets.
    - *Functional:* Turn ON temporarily to hunt sub-bass rumble, locate exact cabinet low-end resonances (`80–220 Hz`), or verify where a low shelf/blocking cut sits; switch back OFF before finalizing Gain.

#### `PEQ_SOLO2` (Label: "Solo 2", pid=26) — enum (2 options)
- **TECHNICAL:** Two-state audition toggle (`OFF` / `ON`, default `OFF`) that isolates Band 2's active frequency range (`100–10000 Hz`, shaped by `PEQ_FREQ2`, `PEQ_Q2`, and `PEQ_TYPE2`).
- **FUNCTIONAL:** Ideal for zeroing in on muddy, boxy lower-mids (`200–500 Hz`) or woody cabinet resonances—turn `Solo 2 = ON`, set `Q 2` narrow (`3–6`), sweep `Frequency 2` until the "cardboard box" honk jumps out, then turn `Solo 2 = OFF` and dial a surgical `-2` to `-4 dB` cut.
- **INTERDEPENDENCIES:** Tracks `PEQ_FREQ2`, `PEQ_Q2`, and `PEQ_TYPE2` live. Overrides normal full-spectrum EQ output while `ON`; bypassed when the block is bypassed in `THRU` mode.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Disables Band 2 solo isolation, restoring normal full-spectrum 5-band EQ processing.
    - *Functional:* Standard performance state; always ensure it is OFF before saving your preset.
  - **`ON`** (ordinal 1):
    - *Technical:* Isolates Band 2's targeted frequency band at the block output, muting surrounding frequencies.
    - *Functional:* Engage during tone-sculpting to hear lower-mid mud, boxiness, or warmth boundaries cleanly without ear-fatiguing +12 dB sweep boosts.

#### `PEQ_SOLO3` (Label: "Solo 3", pid=27) — enum (2 options)
- **TECHNICAL:** Two-state audition toggle (`OFF` / `ON`, default `OFF`) that isolates Band 3's bell region (`100–10000 Hz`, shaped by `PEQ_FREQ3`, `PEQ_Q3`, and `PEQ_TYPE3`).
- **FUNCTIONAL:** Pinpoints nasal midrange honk (`500–900 Hz`) or confirms the exact vocal sweet spot (`800–1500 Hz`) for a lead solo push before toggling back `OFF` to dial `Gain 3` in context with a backing track or band.
- **INTERDEPENDENCIES:** Tracks `PEQ_FREQ3`, `PEQ_Q3`, and `PEQ_TYPE3` live. Overrides full-spectrum monitoring while `ON`; bypassed in `THRU` bypass mode.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Disables Band 3 solo isolation for standard full-spectrum 5-band processing.
    - *Functional:* Normal operating state for playing and saving presets.
  - **`ON`** (ordinal 1):
    - *Technical:* Isolates Band 3's bandpass window at the block output, muting frequencies outside the bell.
    - *Functional:* Engage temporarily to locate vocal midrange sweet spots, offending honk, or acoustic-guitar feedback nodes; can even be scene-automated creatively as a raw band-pass intro effect if desired.

#### `PEQ_SOLO4` (Label: "Solo 4", pid=28) — enum (2 options)
- **TECHNICAL:** Two-state audition toggle (`OFF` / `ON`, default `OFF`) that isolates Band 4's active frequency region (`100–10000 Hz`, shaped by `PEQ_FREQ4`, `PEQ_Q4`, and `PEQ_TYPE4`).
- **FUNCTIONAL:** The fastest surgical fizz- and whistle-hunter on the FM9: switch `Solo 4 = ON`, set `Q 4` to `6–8`, sweep `Frequency 4` through `3000–5500 Hz` until the piercing cab/IR whistle sings right in the center, then toggle `Solo 4 = OFF` and notch `Gain 4` down `-3` to `-6 dB`.
- **INTERDEPENDENCIES:** Tracks `PEQ_FREQ4`, `PEQ_Q4`, and `PEQ_TYPE4` live. Overrides full-spectrum monitoring while `ON`; bypassed in `THRU` bypass mode.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Disables Band 4 solo isolation so all five bands process the full spectrum normally.
    - *Functional:* Required default state for performance and preset saving.
  - **`ON`** (ordinal 1):
    - *Technical:* Isolates Band 4's targeted upper-mid/presence frequency window at the block output.
    - *Functional:* Engage temporarily to hunt piercing `3–5 kHz` speaker resonances, pick harshness, or cymbal-clashing frequencies cleanly and safely.

#### `PEQ_SOLO5` (Label: "Solo 5", pid=29) — enum (2 options)
- **TECHNICAL:** Two-state audition toggle (`OFF` / `ON`, default `OFF`) that isolates Band 5's active high-frequency region (`200–20000 Hz`, shaped by `PEQ_FREQ5`, `PEQ_Q5`, and `PEQ_TYPE5`).
- **FUNCTIONAL:** Lets you listen strictly to top-end air, pick sheen, or high-gain hiss/fizz (`5–12 kHz`) so you can place a `Blocking` high cut or `Shelving 2` air boost at the exact boundary where useful harmonic shimmer ends and unpleasant static begins.
- **INTERDEPENDENCIES:** Tracks `PEQ_FREQ5`, `PEQ_Q5`, and `PEQ_TYPE5` live. Overrides full-spectrum output while `ON`; bypassed in `THRU` bypass mode.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Disables Band 5 solo isolation and restores full-spectrum 5-band EQ processing.
    - *Functional:* Default live/recording state; verify OFF before saving.
  - **`ON`** (ordinal 1):
    - *Technical:* Isolates Band 5's high-frequency window at the block output, muting lower spectrum content.
    - *Functional:* Engage temporarily to audition top-end fizz, mic hiss, or acoustic air sparkle and dial exact `Frequency 5` placement.

---

### Outer-Band Blocking Slopes (`PEQ_LOWSLOPE`, `PEQ_HIGHSLOPE`)

Shared DSP behavior: Added via Fractal firmware enhancement (*"Parametric EQ block's 'BLOCKING' type now features an adjustable slope"*). Each control selects the filter order (1st through 6th order, 6 dB per pole per octave) for the corresponding outer band when configured as `Blocking`. Shallower slopes (`6–12 dB/OCT`) impart minimal phase shift and sound organic and amp-like; steeper slopes (`24–36 dB/OCT`) create tight, surgical brickwall boundaries that let you set cutoffs closer to the instrument's core range without bleeding sub-lows or top-end fizz into the mix, at the trade-off of greater phase rotation near the corner.

#### `PEQ_LOWSLOPE` (Label: "Low Cut Slope", pid=30) — enum (6 options)
- **TECHNICAL:** Six-position high-pass filter order selector (`6` to `36 dB/OCT` in 6 dB/octave steps, corresponding to 1st- through 6th-order IIR filtering) governing Band 1's attenuation steepness below `PEQ_FREQ1` when `PEQ_TYPE1 = Blocking`.
- **FUNCTIONAL:** Controls how gently or abruptly sub-bass frequencies drop away. Gentle slopes (`6–12 dB/OCT`) keep classic rock and clean tones warm and organic; medium-steep slopes (`18–24 dB/OCT`) are the live FOH and tight-metal workhorses, carving out kick/bass rumble below `80–100 Hz` without eating the low E string's `82.4 Hz` fundamental; extreme slopes (`30–36 dB/OCT`) deliver brickwall sub-elimination for downtuned rigs or lo-fi telephone filters.
- **INTERDEPENDENCIES:** **Strictly gated by `PEQ_TYPE1 = Blocking`.** Completely ignored when `PEQ_TYPE1` is `Shelving`, `Shelving 2`, `Peaking`, or `Peaking 2`. In `Blocking` mode, `PEQ_LOWSLOPE` takes the place of `PEQ_GAIN1` (which is ignored); at `6 dB/OCT` (1st order), `PEQ_Q1` introduces no resonant peak, whereas at `12 dB/OCT` and steeper, `PEQ_Q1` adjusts corner damping/resonance (`0.707` = flat Butterworth).
- **ENUM VALUES:**
  - **`6 dB/OCT`** (ordinal 0):
    - *Technical:* 1st-order single-pole high-pass filter attenuating 6 dB per octave below `Frequency 1` with minimal phase shift and no resonant Q peak.
    - *Functional:* Ultra-gentle, natural low-end taper; ideal for subtle pre-amp tightening or acoustic/clean warmth control without an audible "cut" edge.
  - **`12 dB/OCT`** (ordinal 1):
    - *Technical:* 2nd-order two-pole high-pass filter rolling off at 12 dB per octave below `Frequency 1` (Butterworth flat at `Q 1 = 0.707`).
    - *Functional:* Classic musical guitar baseline—tightens sub-bass cleanly around `80–120 Hz` (or pre-amp `120–180 Hz`) while preserving organic cabinet weight and bloom.
  - **`18 dB/OCT`** (ordinal 2):
    - *Technical:* 3rd-order three-pole high-pass filter attenuating 18 dB per octave below `Frequency 1`.
    - *Functional:* Tighter live-mix alternative to `12 dB/OCT`; removes booming stage sub-lows more assertively around `80–100 Hz` while staying smoother than a hard brickwall.
  - **`24 dB/OCT`** (ordinal 3):
    - *Technical:* 4th-order four-pole high-pass filter attenuating 24 dB per octave below `Frequency 1`.
    - *Functional:* Live FOH and modern high-gain standard—lets you park `Frequency 1` right at `75–90 Hz` to keep full low-string punch while sharply stripping sub-60 Hz mud that clashes with bass and kick.
  - **`30 dB/OCT`** (ordinal 4):
    - *Technical:* 5th-order five-pole high-pass filter attenuating 30 dB per octave below `Frequency 1`.
    - *Functional:* Very aggressive sub-bass wall for dense metal mixes, extended-range 7/8-string guitars, or boomy PA rooms where `24 dB/OCT` still lets low rumble sneak through.
  - **`36 dB/OCT`** (ordinal 5):
    - *Technical:* 6th-order six-pole high-pass filter providing the steepest near-brickwall roll-off (36 dB per octave) below `Frequency 1`, with highest corner phase rotation.
    - *Functional:* Choose for surgical sub-elimination right against the instrument's lowest note, extreme stage-rumble rejection, or stark AM-radio/telephone sound-design effects (`450–600 Hz`).

#### `PEQ_HIGHSLOPE` (Label: "High Cut Slope", pid=31) — enum (6 options)
- **TECHNICAL:** Six-position low-pass filter order selector (`6` to `36 dB/OCT` in 6 dB/octave steps, 1st- through 6th-order IIR filtering) governing Band 5's attenuation steepness above `PEQ_FREQ5` when `PEQ_TYPE5 = Blocking`.
- **FUNCTIONAL:** Shapes how organically or abruptly upper treble and speaker/mic fizz roll off. Shallow slopes (`6–12 dB/OCT`) emulate natural guitar-speaker cone roll-off and keep pick attack airy (`6.5–8.5 kHz`); steeper slopes (`18–24 dB/OCT`) slice away high-gain fizz cleanly at `6–7.5 kHz` without pulling the cutoff down into the presence range; extreme slopes (`30–36 dB/OCT`) create hard top-end brickwalls for lo-fi effects or aggressive studio/PA fizz containment.
- **INTERDEPENDENCIES:** **Strictly gated by `PEQ_TYPE5 = Blocking`.** Completely ignored when `PEQ_TYPE5` is `Shelving`, `Shelving 2`, `Peaking`, or `Peaking 2`. In `Blocking` mode, `PEQ_HIGHSLOPE` takes the functional slot of `PEQ_GAIN5` (which is ignored); `6 dB/OCT` is 1st-order with no resonant Q peak, whereas `12 dB/OCT` and steeper respond to `PEQ_Q5` corner damping (`0.707` = flat Butterworth).
- **ENUM VALUES:**
  - **`6 dB/OCT`** (ordinal 0):
    - *Technical:* 1st-order single-pole low-pass filter rolling off 6 dB per octave above `Frequency 5` with minimal phase shift and no resonant Q peak.
    - *Functional:* Most natural, open-sounding top-end softening; mimics a guitar tone knob or gentle ribbon-mic taper (`5–8 kHz`) and softens brittle pick transients pre-amp without sounding muffled.
  - **`12 dB/OCT`** (ordinal 1):
    - *Technical:* 2nd-order two-pole low-pass filter attenuating 12 dB per octave above `Frequency 5` (Butterworth flat at `Q 5 = 0.707`).
    - *Functional:* Community favorite for post-cab high cuts (`6.5–8.5 kHz`)—clears unpleasant high-gain sizzle and digital harshness while retaining authentic speaker-cone breath and upper harmonics.
  - **`18 dB/OCT`** (ordinal 2):
    - *Technical:* 3rd-order three-pole low-pass filter attenuating 18 dB per octave above `Frequency 5`.
    - *Functional:* Firmer high-frequency taming for bright FRFR wedges or aggressive high-gain IRs (`6–7.5 kHz`) when `12 dB/OCT` still allows harsh top-end grit through.
  - **`24 dB/OCT`** (ordinal 3):
    - *Technical:* 4th-order four-pole low-pass filter attenuating 24 dB per octave above `Frequency 5`.
    - *Functional:* Tight studio/FOH cutoff allowing you to set `Frequency 5` higher (`7–8.5 kHz`) so upper presence stays completely untouched before dropping sharply out of cymbal/air territory.
  - **`30 dB/OCT`** (ordinal 4):
    - *Technical:* 5th-order five-pole low-pass filter attenuating 30 dB per octave above `Frequency 5`.
    - *Functional:* Aggressive high-end wall for heavily distorted tones, synth-like dark filtering, or severe top-end noise suppression.
  - **`36 dB/OCT`** (ordinal 5):
    - *Technical:* 6th-order six-pole low-pass filter yielding the steepest near-brickwall roll-off (36 dB per octave) above `Frequency 5`.
    - *Functional:* Choose for stark band-limited effects (AM-radio / telephone voice at `2.5–3 kHz`) or razor-sharp ultrasonic/fizz containment where zero bleed above the cutoff is desired.

---

## 4. Interactions Summary

- **`Blocking` gates `Gain` off and `Slope` on:** Setting `PEQ_TYPE1 = Blocking` activates `PEQ_LOWSLOPE` and ignores `PEQ_GAIN1`; setting `PEQ_TYPE5 = Blocking` activates `PEQ_HIGHSLOPE` and ignores `PEQ_GAIN5`. Conversely, `PEQ_LOWSLOPE` and `PEQ_HIGHSLOPE` do nothing unless their respective outer band is set to `Blocking`.
- **`Q` behavior shifts with `Type` (and `Slope`):**
  - `Peaking`: `Q` sets symmetrical bell width (`0.1` wide → `10` surgical notch).
  - `Peaking 2`: matches `Peaking` at ±12 dB gain, but spreads wider at modest gains and low `Q` values for smoother, console/graphic-style curves.
  - `Shelving`: `Q = 0.707` yields a flat Butterworth shelf knee; higher values add resonance.
  - `Shelving 2`: `Q` governs vintage passive-console opposite-direction knee overshoot (`0.5–0.707` sweet spot).
  - `Blocking`: `Slope` sets steepness (`6–36 dB/OCT`); `Q` adjusts corner resonance/damping on 2nd-order (`12 dB/OCT`) and steeper slopes (`0.707` = flat Butterworth; no resonant peak at 1st-order `6 dB/OCT`).
- **Outer `Blocking` + Inner `Shelving` synergy:** Because `Band 2` provides Low `Shelving`/`Shelving 2` and `Band 4` provides High `Shelving`/`Shelving 2`, you can run `Band 1 = Blocking` (HPF) + `Band 2 = Shelving 2` (vintage low shelf) + `Band 3 = Peaking/Peaking 2` (mid bell) + `Band 4 = Shelving 2` (vintage high shelf) + `Band 5 = Blocking` (LPF) simultaneously in a single block.
- **Per-band `Solo 1..5` auditioning overrides full-spectrum output:** Turning any `PEQ_SOLO1..5` `ON` isolates that band's window (tracking its `Frequency`, `Q`, and `Type` live) so you can hunt mud or cab whistle cleanly. Always switch all `Solo` toggles back `OFF` before finalizing `Gain` or saving a live preset.
- **Zero-dB Gain inactivity:** On any peaking or shelving band, `Gain = 0.00 dB` makes `Frequency` and `Q` audibly neutral (except while that band's `Solo` is `ON`).
- **No auto make-up gain:** Multi-band boosts increase block output level; compensate manually with `PEQ_LEVEL` to prevent downstream clipping and avoid loudness-bias illusions when A/B-ing bypass.
- **Bypass Mode & parallel safety:** `THRU` bypasses all EQ, `Solo`, `Level`, and `Pan` (Balance) cleanly—correct for serial chains and footswitchable solo boosts, but causes a ~`+6 dB` dry jump on parallel lanes. Use `MUTE` on any parallel branch.
- **Grid placement (Pre-Amp vs. Post-Cab) transforms meaning:** Placed **before** the Amp block, PEQ shapes *feel, pick attack, and saturation voice* (cutting sub-lows tightens palm-mute chug; boosting `750–1000 Hz` drives preamp clipping into singing mids). Placed **after** the Cab block, PEQ acts as a studio mastering/FOH console EQ shaping *final spectral balance* without changing amp distortion structure. Both can coexist cleanly thanks to 4 low-CPU instances.

---

## 5. Recipes (Settings Lore)

### 1. Post-Cab Live FOH Hygiene & Fletcher-Munson Polish (Tier 1/2 — Fractal Community / Leon Todd / Cooper Carter workflow)
- **Placement:** Post-Cab (end of grid, serial)
- **Settings:**
  - `Type 1 = Blocking`, `Frequency 1 = 90 Hz`, `Low Cut Slope = 24 dB/OCT`, `Q 1 = 0.707`
  - `Type 2 = Peaking`, `Frequency 2 = 320 Hz`, `Q 2 = 2.5`, `Gain 2 = -2.5 dB`
  - `Type 3 = Peaking 2`, `Frequency 3 = 1000 Hz`, `Q 3 = 0.7`, `Gain 3 = +1.5 dB`
  - `Type 4 = Peaking`, `Frequency 4 = 4200 Hz`, `Q 4 = 4.0`, `Gain 4 = -2.5 dB`
  - `Type 5 = Blocking`, `Frequency 5 = 7000 Hz`, `High Cut Slope = 12 dB/OCT`, `Q 5 = 0.707`
  - `Level = 0.0 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Compensates for Fletcher-Munson loudness contours at gig volume—steep `24 dB/OCT` low blocking clears sub-90 Hz kick/bass rumble without thinning the low E string, gentle `12 dB/OCT` high blocking tames top-end fizz naturally, the `320 Hz` and `4.2 kHz` dips clear mud and ear-piercing icepick, and a broad `Peaking 2` lift at `1 kHz` lets the guitar sit effortlessly in a band mix.

### 2. Surgical Cabinet Whistle & Boom Notch Using Band Solo (Tier 1/2 — Fractal Firmware Solo workflow & Forum V30/IR tuning)
- **Placement:** Post-Cab (serial)
- **Settings:**
  - *Audition step:* Set `Type 4 = Peaking`, `Q 4 = 8.0`, `Solo 4 = ON`, sweep `Frequency 4` across `3000–5500 Hz` until the harsh metallic IR whistle rings clearly; then set `Solo 4 = OFF`.
  - *Finalized curve:*
  - `Type 2 = Peaking`, `Frequency 2 = 185 Hz`, `Q 2 = 6.0`, `Gain 2 = -3.5 dB`, `Solo 2 = OFF`
  - `Type 4 = Peaking`, `Frequency 4 = 4100 Hz`, `Q 4 = 7.5`, `Gain 4 = -5.0 dB`, `Solo 4 = OFF`
  - `Level = 0.0 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Using `Solo 4` isolates the exact resonant whistle frequency (commonly `3.8–4.5 kHz` on close-miked guitar IRs) without blasting painful +12 dB sweeps through studio monitors, and a high-Q (`6.0–7.5`) narrow notch removes the harsh spike and low-end cabinet boom while leaving surrounding tone untouched.

### 3. Pre-Amp Tube Screamer-Style Tightener (Zero-Clipping Drive Alternative) (Tier 2 — Fractal Forum pre-amp EQ technique)
- **Placement:** Pre-Amp (immediately before Amp block)
- **Settings:**
  - `Type 1 = Blocking`, `Frequency 1 = 160 Hz`, `Low Cut Slope = 12 dB/OCT`, `Q 1 = 0.707`
  - `Type 2 = Shelving`, `Frequency 2 = 450 Hz`, `Q 2 = 0.707`, `Gain 2 = -3.0 dB`
  - `Type 3 = Peaking`, `Frequency 3 = 750 Hz`, `Q 3 = 1.0`, `Gain 3 = +5.0 dB`
  - `Type 5 = Blocking`, `Frequency 5 = 4500 Hz`, `High Cut Slope = 6 dB/OCT`, `Q 5 = 0.707`
  - `Level = 2.0 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Recreates the famous Tube Screamer frequency contour—rolling off sub-bass flub, focusing pick attack around `750 Hz`, and gently softening brittle pick transients above `4.5 kHz`—to tighten high-gain amps at ultra-low CPU cost without introducing diode clipping fizz.

### 4. Footswitchable Cut-Through Lead / Solo Boost (Tier 1/2 — Fractal Wiki / Forum live scene setup)
- **Placement:** Post-Cab (toggled via Scene or FC switch; Channel B or engage on lead scene)
- **Settings:**
  - `Type 1 = Blocking`, `Frequency 1 = 100 Hz`, `Low Cut Slope = 12 dB/OCT`, `Q 1 = 0.707`
  - `Type 3 = Peaking 2`, `Frequency 3 = 1100 Hz`, `Q 3 = 1.2`, `Gain 3 = +3.0 dB`
  - `Type 4 = Shelving 2`, `Frequency 4 = 3500 Hz`, `Q 4 = 0.6`, `Gain 4 = -1.0 dB`
  - `Level = 2.5 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Pairs a modest `+2.5 dB` volume lift with a smooth, broad `Peaking 2` midrange push at `1.1 kHz` so lead lines leap above cymbals and rhythm guitars without needing an excessive volume jump, while `Shelving 2` gently rounds high-fret harshness and `THRU` bypass drops cleanly back to unity for rhythm.

### 5. Pultec-Style Vintage Console Low-End Trick & Studio Air (Tier 1/2 — Blocks Guide `Shelving 2` guidance & Fractal Forum)
- **Placement:** Post-Cab (serial)
- **Settings:**
  - `Type 1 = Blocking`, `Frequency 1 = 70 Hz`, `Low Cut Slope = 18 dB/OCT`, `Q 1 = 0.707`
  - `Type 2 = Shelving 2`, `Frequency 2 = 100 Hz`, `Q 2 = 0.6`, `Gain 2 = +3.5 dB`
  - `Type 3 = Peaking`, `Frequency 3 = 220 Hz`, `Q 3 = 1.4`, `Gain 3 = -2.5 dB`
  - `Type 4 = Shelving 2`, `Frequency 4 = 5500 Hz`, `Q 4 = 0.65`, `Gain 4 = +2.0 dB`
  - `Type 5 = Blocking`, `Frequency 5 = 9500 Hz`, `High Cut Slope = 12 dB/OCT`, `Q 5 = 0.707`
  - `Level = -1.0 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Exploits PEQ's outer-`Blocking` + inner-`Shelving 2` architecture: Band 1 protects sub-70 Hz headroom while Band 2's passive-console `Shelving 2` boost (`Q = 0.6`) plus Band 3's `220 Hz` dip recreates the famous Pultec simultaneous boost/cut punch without mud, and Band 4's `Shelving 2` adds silky top-end sheen safely below Band 5's `9.5 kHz` fizz ceiling.

### 6. Pre-Amp "80s Studio Tracking" Rock Mid-Hump (Tier 1 — Cliff Chase technique adapted to PEQ)
- **Placement:** Pre-Amp (immediately before Marshall/Plexi/Brit-style Amp block)
- **Settings:**
  - `Type 1 = Shelving 2`, `Frequency 1 = 120 Hz`, `Q 1 = 0.707`, `Gain 1 = -2.0 dB`
  - `Type 3 = Peaking`, `Frequency 3 = 1000 Hz`, `Q 3 = 1.0`, `Gain 3 = +6.0 dB`
  - `Level = 0.0 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Adapts Cliff Chase's documented 1980s studio tracking recipe (`1 kHz`, `Q ≈ 1`, `+6 dB` before the amp) with a subtle `Shelving 2` low trim—fattening pick attack and driving the amp's midrange gain stages into thick, singing hard-rock sustain.

### 7. Lo-Fi AM Radio / Telephone Intro Filter (Tier 2 — Fractal Community Scene-switched FX)
- **Placement:** Post-Cab (Scene-switched intro/breakdown)
- **Settings:**
  - `Type 1 = Blocking`, `Frequency 1 = 550 Hz`, `Low Cut Slope = 36 dB/OCT`, `Q 1 = 0.707`
  - `Type 3 = Peaking`, `Frequency 3 = 1400 Hz`, `Q 3 = 2.0`, `Gain 3 = +6.0 dB`
  - `Type 5 = Blocking`, `Frequency 5 = 2800 Hz`, `High Cut Slope = 36 dB/OCT`, `Q 5 = 0.707`
  - `Level = 1.5 dB`, `Pan = 0`, `Bypass Mode = THRU`
- **Why it works:** Maxing both `Low Cut Slope` and `High Cut Slope` to `36 dB/OCT` walls off everything outside the narrow `550 Hz – 2.8 kHz` telephone voice band while the `+6 dB` `1.4 kHz` midrange spike creates authentic papery handset resonance.

---

## 6. Source Discrepancies

- **2023 Blocks Guide vs. FW 13.00 `Solo 1..5` and explicit `Low/High Cut Slope`:** The June 2023 Fractal Audio Blocks Guide documents the core 5-band PEQ (`Type`, `Frequency`, `Q`, `Gain/Slope`) prior to or without enumerating the dedicated FW 13.00 per-band audition toggles (`PEQ_SOLO1..5`, pids 25–29) and explicit `PEQ_LOWSLOPE` / `PEQ_HIGHSLOPE` enum parameters (`6`–`36 dB/OCT`, pids 30–31) introduced in Axe-Fx III / FM9 firmware updates; the FW 13.00 catalog is authoritative.
- **Catalog label `"Pan"` (`PEQ_PAN`) vs. Hardware/Manual label `"Balance"`:** The FM9 hardware Mix page and Owner's Manual label pid=21 **Balance** (stereo left/right attenuation law), whereas the binary FW 13.00 catalog exposes the label `"Pan"` (`PEQ_PAN`, `-100 .. 100`). Its DSP behavior is stereo balance, not mono-summing pan.
- **Bypass Mode count (`THRU`, `MUTE` only):** General Fractal documentation covers up to six Bypass Modes across all effects, whereas FW 13.00 PEQ exposes strictly `THRU` and `MUTE` (no wet/dry Mix knob or spillover tails).
- **No `Tilt EQ`, `Notch`, `Mode` (M/S or L/R), or `Phase` on PEQ:** Unlike the FM9 `Filter` block or studio DAW plugins, FW 13.00 PEQ operates strictly as a stereo-linked 5-band equalizer using `Shelving`, `Shelving 2`, `Peaking`, `Peaking 2`, and outer-band `Blocking`. Narrow notches are achieved via `Peaking` with high `Q` and deep negative `Gain`.
- **Automated non-brief system controls (`PEQ_BYPASS` pid=24, `PEQ_SCENEIGNORE` pid=32):** Present in the raw FW 13.00 catalog for bypass/scene-ignore automation and intentionally excluded from the 30 tone-shaping parameters in §8 and the XML skeleton.
- **Legacy FW 12 UI-probe artifacts (`Q1..Q5` previously flagged rejected):** Earlier UI-scrape inventories marked `Q1..Q5` as unreadable readbacks; the binary-mined FW 13.00 catalog confirms all five `PEQ_Q1..5` (`[0.1 .. 10]`, log taper, pids 5–9) are active first-class parameters.

---

## 7. Sources

- **Tier 1 (Authoritative Fractal Audio Documentation):**
  - Fractal Audio Blocks Guide (June 2023) — *The Parametric EQ Block* (5-band frequency ranges, `Shelving`/`Shelving 2`/`Peaking`/`Peaking 2`/`Blocking` definitions, band-type availability, graphical display, and Common Mix/Level/Balance/Bypass parameters): https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf
  - Fractal Audio FM9 Owner's Manual — *Parametric EQ block operation, Mix/Balance/Bypass Mode behavior*: https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf
  - Fractal Audio Wiki — *EQ & Filter block shared filter-type notes (`Shelving 2` passive console overshoot with Q `0.5–0.707`, `Peaking 2` ±12 dB / bandwidth behavior, Cliff Chase 80s tracking 1 kHz pre-amp boost, FRFR mix-cut mid-boost)*: https://wiki.fractalaudio.com/wiki/index.php?title=EQ and https://wiki.fractalaudio.com/wiki/index.php?title=Filter_block
  - Fractal Audio Axe-Fx III / FM9 Firmware Release Notes — *PEQ Band Solo feature ("Added Solo feature to Parametric EQ block. When a band is soloed the frequency range for that band is isolated allowing the user to fine-tune the band.") and PEQ Blocking adjustable slope ("Parametric EQ block's 'BLOCKING' type now features an adjustable slope" 6–36 dB/octave)*: https://www.fractalaudio.com/fm9-downloads/
- **Tier 2 (Community & Expert Threads):**
  - Fractal Audio Forum — *Filter & EQ block filter types, `Shelving 2` / `Peaking 2` technical notes, and pre-amp / post-cab EQ usage (Cliff Chase, Cooper Carter, Leon Todd, Yek)*: https://forum.fractalaudio.com/threads/filter-block.72962/
  - Fractal Audio Forum — *Bypass Mode behavior & parallel routing `+6 dB` dry-doubling rule*: https://forum.fractalaudio.com/
- **Tier 3 (DSP Engineering Reference):**
  - Robert Bristow-Johnson, *Audio EQ Cookbook* (biquad peaking, shelving, high-pass/low-pass transfer functions, Butterworth `Q = 0.707` alignment, and filter order/slope relationships): https://www.w3.org/TR/audio-eq-cookbook/
