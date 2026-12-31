# FM9 Block Dossier: Wah (`WAH`) — Firmware 13.00

- **Block Family:** `WAH` (`Wah`, Grid Label: `Wah`)
- **Hardware / Firmware:** Fractal Audio FM9, Firmware `13.00`
- **Max Instances:** `2` (`Wah 1`, `Wah 2`), 4 Channels each (`A`–`D`)
- **Modeled Sub-types:** `9` (`FAS Wah`, `Clyde`, `Cry Babe`, `VX846`, `Color-Tone`, `Funk Wah`, `Mortal`, `VX845`, `Paragon`)
- **Documented Controls:** `23` authoritative FW 13.00 tone/routing parameters (excluding universal `WAH_BYPASS` pid 12 and `WAH_SCENEIGNORE` pid 24)

---

## 1. Overview

The FM9 **Wah** block (`WAH`) is a component-modeled resonant sweep filter emulating classic inductor-based, inductorless Twin-T, electro-optical, dual-potentiometer, and custom bandpass wah-wah pedals. Rather than acting as a sterile digital bandpass sweep, Fractal's Wah architecture models the physical quirks that define iconic pedals: input-stage coupling-capacitor roll-off (`WAH_HPF`), potentiometer resistance curves (`WAH_TAPER`), frequency-dependent resonance sag (`WAH_TRACK`), virtual inductor magnetic saturation and DC coil offset (`WAH_DRIVE` + `WAH_BIAS`), dry-signal low-end blending (`WAH_MIX`, labeled *Fat* on the FM9 UI), and an integrated post-wah 8-band Graphic EQ (`WAH_EQON` + `WAH_EQ1`..`WAH_EQ8`) inspired by studio rack-wah workflows like the Dunlop DCR-2SR and JP95.

### Internal Signal Path & Hardware Interactions

```text
Stereo Input (L+R) ──► Mono Sum (L+R) ──► Low Cut HPF (WAH_HPF)
        │                                          │
        │                                          ▼
        │                       Modeled Wah Resonant Filter (WAH_TYPE)
        │                       [Fstart..Fstop, Q, Track, Control + Taper,
        │                        Virtual Inductor Drive + Coil Bias]
        │                                          │
        └──(Dry Tap via WAH_MIX / "Fat", 0..50%)──►+──► 8-Band Post-Wah GEQ (WAH_EQON, WAH_EQ1..8)
                                                             │
                                                             ▼
                                                   Output Level (WAH_LEVEL)
                                                   Stereo Pan / Balance (WAH_PAN)
                                                   Bypass Routing (WAH_BYPASSMODE: THRU / MUTE)
```

Key architectural behaviors every FM9 engineer must account for:
1. **Mono Summing:** The Wah block sums stereo inputs (`L+R`) to mono at its input before filtering, then distributes the processed mono signal across the stereo grid bus via `WAH_PAN`. Placing it downstream of stereo modulation, delay, or reverb collapses the stereo image to mono unless intentional.
2. **Analog Input Impedance Loading:** When `Wah` is the **first active block** after `Input 1` and `Input 1 -> Input Impedance` is set to `AUTO` (default), the FM9 physically switches its analog instrument input circuitry to replicate the lower input impedance and capacitive loading of vintage wah circuits — subtly rounding passive pickup highs and interacting organically with the sweep.
3. **Pre-Drive / Pre-Amp vs. Post-Drive Placement:** Placed **before** Drive and Amp blocks (the classic stompbox order), the resonant peak selectively overdrives the amp/pedal input stage as it sweeps, producing vocal, chewy compression and harmonic bloom. Placed **after** Drive (or post-Amp), the filter sculpts an already-saturated harmonic spectrum, creating a sharper, more dramatic synth-like sweep. Because FM9 digital blocks do not suffer from destructive analog impedance clashes, `Wah -> Fuzz` works predictably inside the grid without killing the sweep, though players chasing unbuffered vintage quirks can still experiment with `Fuzz -> Wah`.
4. **Hands-Free Control:** `WAH_CONTROL` is designed to be modulated by an external expression pedal (`External 1` / `Pedal 1`) with **Auto-Engage** (eliminating a physical toe-switch), by the **Envelope** controller for dynamic touch-wah/auto-wah, by an **LFO** or **Sequencer** for rhythmic sweeps, or left unlinked and parked manually for a "cocked wah" fixed resonant lead boost.

---

## 2. Sub-types

Selecting `WAH_TYPE` loads the underlying circuit blueprint — including default sweep limits (`Fstart`/`Fstop`), baseline resonance (`Q`), Q-tracking law (`Track`), pot taper (`Taper`), input high-pass coupling (`Hpf`), and inductor/nonlinear characteristics — for each of the 9 FW 13.00 models. **Always select `WAH_TYPE` before dialing individual parameters**, as switching sub-types resets model-dependent defaults.

### 1. `FAS Wah` (ordinal 0)
- **Hardware Lineage:** Custom bandpass wah algorithm engineered natively by Fractal Audio Systems (not bound to a specific vintage pedal flaw).
- **Sonic Character:** Clean, articulate, highly symmetrical resonant bandpass sweep with crisp note definition from heel to toe and minimal low-end congestion or stray harmonic coloration.
- **When to Reach for It:** Modern rock, progressive metal, clean studio filtering, or building a custom rack-wah / Petrucci / studio synth-filter voice from a neutral baseline where you want total control over `Fstart`, `Fstop`, `Q`, `Track`, and the 8-band GEQ.
- **Unique Behavior:** Neutral, predictable Q response across the full sweep; responds cleanly to `Drive`/`Bias` if you want to dial in vintage grit deliberately rather than inheriting it automatically.

### 2. `Clyde` (ordinal 1)
- **Hardware Lineage:** Original 1967 Vox Clyde McCoy wah — the first commercially manufactured wah-wah pedal (originally built with a Halo inductor and marketed for trumpet players before guitarists adopted it).
- **Sonic Character:** Warm, woody, intensely vocal "ooh-to-aah" midrange formant sweep with round heel-down throatiness and a musical, non-piercing treble peak. Widely treated as the benchmark all-around classic wah on Fractal units.
- **When to Reach for It:** Classic rock, blues-rock, vintage funk, Hendrix/Clapton/Cream leads, and any preset where you want an unmistakable organic wah voice that sits naturally in a band mix without ice-pick harshness.
- **Unique Behavior:** Exhibits strong classic vintage Q tracking (smoothly softening resonance toward toe-down) and responds richly to subtle `Drive` and `Bias` increases.

### 3. `Cry Babe` (ordinal 2)
- **Hardware Lineage:** Classic Dunlop Cry Baby (GCB95 / Thomas Organ Cry Baby lineage, the de facto American rock wah standard).
- **Sonic Character:** Punchier, tighter, and more aggressive in the upper midrange than `Clyde`, with a more assertive nasal "cry" and sharper toe-down bite that slices effortlessly through dense high-gain guitars and cymbals.
- **When to Reach for It:** Hard rock, 1980s/1990s metal, Kirk Hammett / Slash / Zakk Wylde / Jerry Cantrell / John Petrucci-style distorted solos, and rhythmic rock riffs where cutting presence matters more than vintage warmth.
- **Unique Behavior:** Pairs exceptionally well with the internal 8-band Graphic EQ (`WAH_EQON = ON`) to emulate modified Dunlop wahs like the JP95 and DCR-2SR Rack Wah, or with `WAH_FSTOP` trimmed to ~1500–1700 Hz to tame shrillness under heavy distortion.

### 4. `VX846` (ordinal 3)
- **Hardware Lineage:** Vox V846-HW hand-wired wah (late-1960s Vox V846 lineage famously associated with Jimi Hendrix and Stevie Ray Vaughan).
- **Sonic Character:** Glassier, brighter, and slightly more open on top than `Clyde`, pairing crisp single-coil chime and articulate low-end clarity with a sweet, singing upper-mid vocal peak.
- **When to Reach for It:** Blues, Texas blues-rock (SRV), psychedelic classic rock (Hendrix), and Strat/Tele neck-pickup tones where `Clyde` feels slightly dark or congested and `Cry Babe` feels too aggressive.
- **Unique Behavior:** Shines directly after `Input 1` (`Input Impedance = AUTO`) into a vintage fuzz or edge-of-breakup Marshall/Fender amp model; stays articulate when sweeping rapidly over chords.

### 5. `Color-Tone` (ordinal 4)
- **Hardware Lineage:** Sola Sound Colorsound Wah (iconic 1970s British inductorless wah built around a single-transistor Twin-T active filter circuit; notably used by Jerry Garcia and 1970s funk/psych players).
- **Sonic Character:** Exceptionally wide, open, dramatic sweep with a distinct non-inductor contour — less compressed and less nasal in the midrange than Vox/Cry Baby topologies, delivering a vivid, sweeping hi-fi vocal filter from deep lows to airy highs.
- **When to Reach for It:** 1970s funk, jam-band/psychedelic leads, clean rhythm sweeps, envelope-driven auto-wah rigs, or any tone where classic inductor wahs feel too narrow or honky.
- **Unique Behavior:** Because the real Colorsound omits an inductor in favor of an active Twin-T network, its sweep feels broader and more expansive across the treadle travel; dialing `WAH_BIAS` / `WAH_DRIVE` gently adds analog warmth if desired, while keeping them low preserves its crisp inductorless snap.

### 6. `Funk Wah` (ordinal 5)
- **Hardware Lineage:** Voiced after the iconic funk wah sound of Isaac Hayes' *Theme from Shaft* (Charles "Skip" Pitts / classic Maestro Boomerang-era deep funk wah character).
- **Sonic Character:** Deep, wide, throaty, and unmistakably percussive — engineered for crisp, snappy 16th-note muted "wacka-chicka" rhythm chopping with dramatic contrast between dark heel-down muted strokes and bright, quacky toe-down accents.
- **When to Reach for It:** Classic 1970s funk, R&B, soul, disco rhythm guitar, and percussive Envelope-follower auto-wah patches on clean Fender/Twin or JC-120 amps.
- **Unique Behavior:** Aggressive sweep range and vocal midrange emphasis make rhythmic syncopation jump out even on clean, compressed single-coil guitars; pair with a pre-wah or post-wah optical/studio Compressor for razor-even funk strums.

### 7. `Mortal` (ordinal 6)
- **Hardware Lineage:** Morley electro-optical wah/volume pedal (Morley Power Wah / classic optical LDR/LED wah lineage rather than mechanical-pot inductor pedals).
- **Sonic Character:** Wide, smooth, clean, and modern — featuring a broader resonance peak and far less traditional Cry Baby midrange "honk," delivering a silky, expansive frequency shift that remains clear and controlled under extreme gain or extended-range low tunings.
- **When to Reach for It:** Modern high-gain shred, Steve Vai / Cliff Burton-adjacent optical wah aesthetics, 7-/8-string guitars, bass guitar, and smooth pedal-controlled tone swells where traditional inductor wahs get too nasal or harsh.
- **Unique Behavior:** Naturally lower peak congestion and wide sweep make it very forgiving with high-gain amps and post-drive placement; increasing `WAH_Q` tightens it into a more vocal lead weapon when needed.

### 8. `VX845` (ordinal 7)
- **Hardware Lineage:** Vox V845 wah pedal (modern Vox V845 reissue architecture).
- **Sonic Character:** Classic British Vox vocal character with a slightly smoother, more controlled treble sweep and restrained top-end bite compared to `VX846` and `Cry Babe`. Balanced, musical, and easy to tame in live mixes.
- **When to Reach for It:** Classic hard rock, vintage pop/rock rhythm, and **cocked-wah** fixed lead tones (e.g., Michael Schenker / UFO / Scorpions) where a focused, woody midrange hump without brittle upper harmonics is ideal.
- **Unique Behavior:** Well-mannered toe-down response reduces the need to clamp `WAH_FSTOP` aggressively; parking `WAH_CONTROL` around `5.5–7.0` yields an immediate, singing fixed-wah boost.

### 9. `Paragon` (ordinal 8)
- **Hardware Lineage:** Rare 1970s Tycobrahe Parapedal (added in Axe-Fx III FW 21.01 and ported to FM9; originally an op-amp circuit using an unconventional dual-gang potentiometer, famously wielded by Tony Iommi and Geezer Butler of Black Sabbath, including the *N.I.B.* bass intro).
- **Sonic Character:** Massive, thick, dark, and aggressively vocal — featuring unusually deep low-end extension (sweeping comfortably down toward `100 Hz`) and a wide, cavernous, throat-punchy grunt that stays colossal under heavy fuzz, doom distortion, or bass guitar.
- **When to Reach for It:** Doom/stoner metal, classic Black Sabbath lead/riff tones, downtuned/baritone guitars, fuzz-drenched psychedelic solos, and bass wah where standard Cry Baby/Vox pedals sound thin and gutless.
- **Unique Behavior:** Retains far more low-end weight in heel-down positions than Vox/Dunlop circuits; watch `WAH_FSTART` (which can reach all the way to `100 Hz`) and `WAH_HPF` so sub-bass doesn't overwhelm tight modern cabinets — or lean into it on fuzz/bass rigs.

---

## 3. Parameters

All **23** FW 13.00 parameters from the authoritative catalog inventory are documented below using their exact firmware symbols, catalog labels, units, and ranges. Where the FM9 hardware UI / Blocks Guide uses a different display label or scaled readout, both are explicitly cross-referenced.

---

### `WAH_TYPE` — Label: `"Type"` (pid=0, enum, 9 options)
- **TECHNICAL:** Selects the active wah circuit model (ordinals `0`–`8`), loading model-specific DSP filter topology, sweep boundaries, resonance/Q-tracking law, potentiometer taper, input high-pass corner, and virtual inductor parameters.
- **FUNCTIONAL:** Always your first decision in the Wah block. Pick `Clyde` or `VX846` for classic vocal blues/rock, `Cry Babe` for biting hard-rock/metal leads, `Funk Wah` or `Color-Tone` for wide clean funk/psych sweeps, `Mortal` for smooth modern optical feel, `VX845` for smooth British rock/cocked wah, `Paragon` for massive deep Sabbath/bass sweeps, or `FAS Wah` for a neutral custom bandpass platform.
- **INTERDEPENDENCIES:** Changing `WAH_TYPE` resets model-dependent parameters (`WAH_FSTART`, `WAH_FSTOP`, `WAH_Q`, `WAH_TRACK`, `WAH_TAPER`, `WAH_HPF`, `WAH_DRIVE`, `WAH_BIAS`) to the newly chosen model's factory blueprint. Always choose `Type` before customizing those controls; use Channels A–D to compare or switch up to four distinct wah models per block instance.
- **ENUM VALUES:**
  - **`FAS Wah`** (ordinal 0):
    - *Technical:* Fractal Audio's custom neutral bandpass wah DSP topology without vintage inductor quirks.
    - *Functional:* Cleanest, most flexible modern sweep; reach for it as a blank canvas for custom studio/rack wah curves or pristine filtering.
  - **`Clyde`** (ordinal 1):
    - *Technical:* Component model of a vintage 1967 Vox Clyde McCoy Halo-inductor wah circuit with strong frequency-dependent Q roll-off.
    - *Functional:* Warm, woody, vocal benchmark classic-rock and blues wah that stays musical and never ice-picky.
  - **`Cry Babe`** (ordinal 2):
    - *Technical:* Component model of a classic Dunlop Cry Baby (GCB95 lineage) inductor wah with sharper upper-mid peak emphasis.
    - *Functional:* Aggressive, cutting hard-rock and metal lead standard; slices cleanly through high-gain amps and dense mixes.
  - **`VX846`** (ordinal 3):
    - *Technical:* Component model of a hand-wired Vox V846-HW circuit tuned for brighter upper-register response and crisp pickup interaction.
    - *Functional:* Glassy, singing vintage blues-rock wah ideal for Hendrix/SRV single-coil rigs and classic fuzz pairings.
  - **`Color-Tone`** (ordinal 4):
    - *Technical:* Model of the Sola Sound Colorsound inductorless single-transistor Twin-T active filter wah topology.
    - *Functional:* Exceptionally wide, open, non-nasal sweep suited to 1970s funk, Jerry Garcia-style jam leads, and dramatic full-range sweeps.
  - **`Funk Wah`** (ordinal 5):
    - *Technical:* Deep, wide-ranging resonant wah model voiced after the classic *Theme from Shaft* (Maestro Boomerang-era) circuit response.
    - *Functional:* Snappy, throaty, percussive rhythm-wah specialist built for clean 16th-note funk chucking and Envelope auto-wahs.
  - **`Mortal`** (ordinal 6):
    - *Technical:* Model of a Morley electro-optical wah/volume filter featuring a smoother sweep contour and broader peak Q.
    - *Functional:* Smooth, low-honk modern sweep ideal for high-gain shred, extended-range guitars, bass, and subtle filter swells.
  - **`VX845`** (ordinal 7):
    - *Technical:* Model of the modern Vox V845 wah circuit with restrained top-end resonance and balanced midrange focus.
    - *Functional:* Smooth, manageable British rock wah that excels both for classic sweeps and Michael Schenker-style parked midrange lead tones.
  - **`Paragon`** (ordinal 8):
    - *Technical:* Model of the vintage 1970s Tycobrahe Parapedal op-amp dual-gang-pot filter circuit with deep low-frequency extension.
    - *Functional:* Huge, dark, cavernous sweep tailored for Tony Iommi/Black Sabbath doom riffs, heavy fuzz solos, downtuned guitars, and bass.

---

### `WAH_FSTART` — Label: `"Fstart"` (pid=1, cont `[100 .. 1000 Hz]`, log taper)
- **TECHNICAL:** Logarithmic lower sweep-frequency endpoint (UI/Blocks Guide: **Minimum Freq** / `Min Freq`), setting the wah filter's center frequency in Hz when `WAH_CONTROL` is at `0` (full heel-down). Spans `100 Hz` to `1000 Hz`.
- **FUNCTIONAL:** Controls how dark, throaty, or subterranean the heel-down position sounds. Low settings (`100–250 Hz`) produce deep bass-friendly and Tycobrahe/Petrucci sub-vocal growl; classic guitar wah sweet spots sit around `300–420 Hz` (warm without turning muddy under high gain); raising toward `450–650 Hz` tightens heel-down articulation for fast muted funk or high-gain metal riffs so chords stay intelligible even with the pedal rocked all the way back. Above `700 Hz` narrows the sweep into a focused treble/upper-mid voice.
- **INTERDEPENDENCIES:** Works in tandem with `WAH_FSTOP` to define total sweep bandwidth (`Fstop - Fstart`) and interacts with `WAH_TAPER` (which shapes how rapidly the pedal leaves `Fstart` near the heel) and `WAH_HPF` (if `Hpf` is set above `Fstart`, low-end energy at heel-down is stripped before the filter even peaks). Reset when changing `WAH_TYPE`.

---

### `WAH_FSTOP` — Label: `"Fstop"` (pid=2, cont `[500 .. 5000 Hz]`, log taper)
- **TECHNICAL:** Logarithmic upper sweep-frequency endpoint (UI/Blocks Guide: **Maximum Freq** / `Max Freq`), setting the wah filter's center frequency in Hz when `WAH_CONTROL` is at `10` (full toe-down). Spans `500 Hz` to `5000 Hz`.
- **FUNCTIONAL:** Controls how bright, vocal, or biting the toe-down extreme sounds — and is the #1 cure for "ice-pick" high-gain wah harshness. Pulling `Fstop` down to `1300–1700 Hz` yields warm, thick Slash/Petrucci/Hendrix lead sweeps that never pierce ears through distorted Marshalls or Mesas; `1800–2400 Hz` delivers classic Cry Baby / Funk Wah snap and crisp clean chucking; pushing to `2800–5000 Hz` enters extreme synth/filter-sweep territory that cuts aggressively on clean tracks or experimental effects.
- **INTERDEPENDENCIES:** Pairs with `WAH_FSTART` to establish sweep width; works closely with `WAH_Q` and `WAH_TRACK` — high `Fstop` combined with high `Q` and low `Track` produces piercing treble spikes, whereas raising `Track` or lowering `Fstop` tames toe-down brightness cleanly. Reset when changing `WAH_TYPE`.

---

### `WAH_Q` — Label: `"Q"` (pid=3, cont `[20 .. 200]`, linear taper)
- **TECHNICAL:** Linear filter resonance / quality-factor control (UI/Blocks Guide: **Resonance** / **Resonance Q**). In the FW 13.00 catalog, `WAH_Q` spans `20` to `200` (derived from raw filter Q `2.0` to `20.0` scaled by `10.0`), governing the bandwidth narrowness and resonant gain peak at the moving center frequency.
- **FUNCTIONAL:** Sets the intensity of the wah's vocal "cry." Low settings (`20–50`, raw Q `2.0–5.0`) produce a broad, smooth, Morley-like tonal tilt ideal for subtle swells or heavy rhythm chords; medium sweet spots (`55–95`, raw Q `5.5–9.5`) nail classic Clyde, VX846, and Cry Baby vocal vowel character; high settings (`100–150`, raw Q `10.0–15.0`) create an intense, narrow, singing horn-like peak favored by Petrucci-style leads and dramatic funk quack; extreme settings (`160–200`, raw Q `16.0–20.0`) whistle aggressively near self-oscillation and require careful gain staging.
- **INTERDEPENDENCIES:** Directly modulated by `WAH_TRACK` (higher `Track` pulls effective Q down as frequency sweeps upward toward `Fstop`). High `WAH_Q` elevates peak signal level into downstream Drive/Amp stages and accentuates `WAH_DRIVE`/`WAH_BIAS` inductor saturation — trim `WAH_LEVEL` or raise `WAH_MIX` ("Fat") if high Q feels too thin or spiky. Reset when changing `WAH_TYPE`.

---

### `WAH_TRACK` — Label: `"Track"` (pid=4, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Linear Q-tracking coefficient (UI/Blocks Guide: **Tracking** / **Q Tracking**, spanning `0` to `10`) that inversely scales effective filter resonance (`Q`) as the wah sweeps upward in frequency, modeling vintage inductor-circuit loading and damping behavior.
- **FUNCTIONAL:** At `0`, filter Q remains strictly constant from heel (`Fstart`) to toe (`Fstop`), yielding a modern, razor-sharp top end that can sound harsh on distorted rigs. Raising `Track` into the `3.0–6.5` sweet spot causes resonance to gently relax as you push toward toe-down, keeping lower-mid vowels thick and vocal while rounding off brittle treble spikes just like a great vintage Vox or Italian Cry Baby. Pushing toward `8.0–10.0` makes toe-down noticeably broad and open while reserving maximum resonant punch for heel and mid-sweep positions.
- **INTERDEPENDENCIES:** Directly scales `WAH_Q` as a function of the instantaneous sweep frequency between `WAH_FSTART` and `WAH_FSTOP`. Has no audible effect if `WAH_CONTROL` is parked statically at `0` (heel-down), and is most pronounced over wide `Fstart`–`Fstop` spans with medium-to-high `WAH_Q`. Reset when changing `WAH_TYPE`.

---

### `WAH_CONTROL` — Label: `"Control"` (pid=5, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Linear virtual treadle-position parameter (UI: **Control**, `0.00` = full heel-down at `WAH_FSTART` to `10.00` = full toe-down at `WAH_FSTOP`). Primary modifier-assignable control input of the Wah block.
- **FUNCTIONAL:** Operates in four main workflows:
  1. **Expression Pedal Wah:** Attach an External Controller (`External 1` / `Pedal 1`) via the Modifier menu so foot travel sweeps `0..10` in real time.
  2. **Cocked / Parked Wah:** Leave unlinked to any modifier and park manually — typically `4.5–7.0` (`45%–70%`) — for a fixed Michael Schenker / Frank Zappa / Josh Homme / Mark Knopfler nasal midrange lead boost.
  3. **Dynamic Auto-Wah (Touch Wah):** Attach the `Envelope` internal controller so pick attack snaps the sweep open and decay pulls it back.
  4. **Rhythmic Auto-Filter:** Attach `LFO 1/2` (tempo-synced sine/triangle) or `Sequencer` for automated cyclical or stepped wah grooves.
- **INTERDEPENDENCIES:** Mapped through `WAH_TAPER` to compute the instantaneous filter frequency between `WAH_FSTART` and `WAH_FSTOP`. When assigned an expression-pedal Modifier, configure **Auto-Engage** (`Fast/Med/Slow Pos` or `Fast/Med/Slow Spd`) and `Off Val` (`5%–10%` for heel-down bypass or `90%–95%` for toe-down bypass) plus `Damping` (`~40–100 ms`) for click-free switchless wah engagement.

---

### `WAH_LEVEL` — Label: `"Level"` (pid=6, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Post-filter, post-GEQ output gain stage calibrated in decibels (`-80 dB` to `+20 dB`, default `0.0 dB`), located on the Mix page ahead of block output.
- **FUNCTIONAL:** Matches engaged wah loudness to bypassed loudness or purposefully boosts into a Drive/Amp block (just like the Dunlop JP95's internal boost or a Cry Baby 535Q boost). Because resonant bandpass filtering removes energy outside the passband, setting `Level` around `+1.0 to +3.5 dB` commonly restores perceived unity punch in a live band mix; in cocked-wah or solo scenes, `+2.0 to +4.5 dB` doubles as a focused lead boost. On a parallel wet-only lane, use `Level` (`-12 to -3 dB`) to blend the wah under a dry row.
- **INTERDEPENDENCIES:** Sits after `WAH_MIX` ("Fat") and the 8-band GEQ (`WAH_EQ1..8`), so compensate here if big GEQ boosts/cuts or high `WAH_Q` alter overall loudness. Completely bypassed when `WAH_BYPASSMODE = THRU` and muted when `WAH_BYPASSMODE = MUTE`.

---

### `WAH_PAN` — Label: `"Pan"` (pid=7, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Output stereo pan/balance control (UI: **Balance**, spanning `-100` hard left through `0` center to `+100` hard right). Because the Wah block sums stereo inputs to mono before processing, `WAH_PAN` positions the processed mono wah output across the stereo left/right output bus.
- **FUNCTIONAL:** Leave centered at `0` for standard pre-amp/pre-drive mono guitar chains. Pan off-center (`-40` to `+40`, or hard `-100`/`+100`) only in specialized stereo post-amp setups — such as running two parallel Wah blocks (`Wah 1` panned left, `Wah 2` panned right with opposite-phase LFOs or different sweep ranges) for wide stereo rhythmic filtering.
- **INTERDEPENDENCIES:** Operates downstream of the block's mono-summing input and after `WAH_LEVEL`; completely bypassed when `WAH_BYPASSMODE = THRU` (restoring the original un-summed stereo pass-through on bypass). Beware placing Wah after stereo blocks unless mono collapse is desired.

---

### `WAH_BYPASSMODE` — Label: `"Bypass Mode"` (pid=8, enum, 2 options)
- **TECHNICAL:** Two-state Mix-page bypass routing switch (`THRU` or `MUTE`). Because the Wah block is a zero-tail resonant filter rather than a time-based delay/reverb, spillover modes (`MUTE FX IN`/`MUTE FX OUT`) do not apply.
- **FUNCTIONAL:** Keep on `THRU` for all standard series signal chains (including Auto-Engage setups) so bypassing cleanly connects your unprocessed guitar straight through. Switch to `MUTE` whenever the Wah sits on a parallel row alongside a dry shunt so bypassing silences the parallel branch instead of leaking a duplicate +6 dB dry signal.
- **INTERDEPENDENCIES:** Works directly with Auto-Engage on `WAH_CONTROL` (when Auto-Engage disengages the block, `Bypass Mode` determines whether dry signal passes through or the lane mutes) and with `WAH_LEVEL`/`WAH_PAN` (both are bypassed in `THRU` and silenced in `MUTE`).
- **ENUM VALUES:**
  - **`THRU`** (ordinal 0):
    - *Technical:* Disengages all Wah filtering, Drive/Bias, Fat dry-blend, 8-band GEQ, Level, and Pan on bypass, passing stereo input straight to output like a shunt.
    - *Functional:* Mandatory default for series presets and Auto-Engage pedal rigs; never use on a parallel wet-only lane alongside a dry shunt.
  - **`MUTE`** (ordinal 1):
    - *Technical:* Silences both left and right block outputs completely whenever the Wah block is bypassed.
    - *Functional:* Required when running Wah on a parallel grid row (e.g., dual-wah stereo splits or parallel cocked-wah layering) so bypassing removes that lane cleanly without dry doubling.

---

### `WAH_MIX` — Label: `"Mix"` (pid=9, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Dry-signal parallel blend control inside the Wah block — displayed as **Fat** (`0.00` to `10.00`) on the FM9 front panel, FM9-Edit, and Fractal Audio Blocks Guide (catalog symbol `WAH_MIX`, label `"Mix"`). At `0`, the output is **100% wet wah** (traditional stompbox behavior); increasing toward `10` progressively blends unprocessed dry signal back alongside the filtered wah signal, reaching up to a **50/50 dry/wet blend** at `10`. *(Important: Unlike standard Mix controls on Delay/Reverb blocks, `0` is full wet — NOT dry!)*
- **FUNCTIONAL:** Keeps guitar body, low-end weight, and pick attack intact when a pure wah sweep feels thin, overly nasal, or buried in a band mix. Leave at `0` for authentic vintage Cry Baby / Clyde / Shaft funk sweeps where full notch-and-peak contrast is desired; dial `1.0–3.0` on high-gain leads, cocked-wah boosts, or bass guitar to reinforce fundamental punch while keeping the vocal wah unmistakable; push `5.0–10.0` for subtle wah-colored thickening or bass-retaining optical/modern sweeps.
- **INTERDEPENDENCIES:** Counteracts the low-end thinning caused by high `WAH_Q`, high `WAH_HPF`, or narrow `Fstart`/`Fstop` sweeps. Because `WAH_MIX` feeds dry signal into the post-wah mix ahead of the 8-band GEQ (`WAH_EQ1..8`) and `WAH_LEVEL`, raising it may slightly boost perceived output level — re-check `WAH_LEVEL` for unity gain. Note that even at `0` (100% wet), the Wah block still sums to mono on input.

---

### `WAH_DRIVE` — Label: `"Drive"` (pid=10, cont `[0.1 .. 10]`, linear taper)
- **TECHNICAL:** Linear input/circuit overdrive gain control spanning `0.1` to `10.0`, simulating overdriving the active transistor gain stage and virtual inductor coil inside an analog wah circuit.
- **FUNCTIONAL:** Controls harmonic saturation, compression, and grit generated *inside* the wah circuit itself. Low values (`0.1–1.5`) keep the sweep pristine and studio-clean for sparkling funk rhythm and crystalline clean arpeggios; moderate settings (`1.5–3.5`) replicate the subtle organic warmth, chewiness, and vocal harmonic sheen of a vintage hot-biased Vox or Cry Baby driven by humbuckers; high settings (`4.5–10.0`) push the virtual inductor and transistor stage into gritty, saturated, fuzzy vocal snarl that makes notes bloom even into a relatively clean amp.
- **INTERDEPENDENCIES:** Interacts **directly** with `WAH_BIAS` (Coil Bias) — `Bias` offsets the virtual inductor's magnetic operating point, so higher `Drive` makes `Bias`'s asymmetric second-order harmonic saturation dramatically more audible. Also interacts with `WAH_Q` (high resonance drives the inductor harder at the peak frequency) and upstream guitar pickup output/Compressor level. Reset when changing `WAH_TYPE`.

---

### `WAH_TAPER` — Label: `"Taper"` (pid=11, enum, 6 options)
- **TECHNICAL:** Six-position potentiometer resistance-curve selector (UI/Blocks Guide: **Control Taper**) mapping `WAH_CONTROL` (`0..10`) onto the nonlinear sweep between `WAH_FSTART` and `WAH_FSTOP`. Emulates physical vintage and boutique wah potentiometers (e.g., Hot Potz, ICAR, linear carbon pots), where the numeric suffix in `LOG XXA` denotes the approximate percentage of full sweep reached at **50% pedal travel**.
- **FUNCTIONAL:** Shapes the physical *feel* under your foot — where the vocal "sweet spot" lives along the treadle throw. Linear sweeps feel smooth for synth/auto-wah LFOs but often make real-foot wah sweeps race through the lower midrange too quickly; logarithmic curves (`LOG 30A` through `LOG 5A`) stretch out heel-to-mid vocal travel and bunch upper treble toward toe-down just like classic analog wah pots.
- **INTERDEPENDENCIES:** Directly transforms `WAH_CONTROL` between `WAH_FSTART` and `WAH_FSTOP`. **Crucial Modifier interaction:** If you also curve the Modifier graph on `WAH_CONTROL` (using `Mid` or `Slope`), both curves stack multiplicatively — keep the Modifier graph linear (`Mid = 50%`) while auditing `WAH_TAPER` presets so you don't accidentally double-log your pedal into an unplayable toe-only jump. Reset when changing `WAH_TYPE`.
- **ENUM VALUES:**
  - **`LINEAR`** (ordinal 0):
    - *Technical:* Straight 1:1 linear mapping (50% pedal travel = 50% of the logarithmic frequency span between `Fstart` and `Fstop`).
    - *Functional:* Best for Envelope auto-wahs, LFO sweeps, and players using a custom Modifier curve or preferring completely uniform sweep speed across the full throw.
  - **`LOG 30A`** (ordinal 1):
    - *Technical:* Gentle audio/logarithmic pot curve reaching ~30% of full sweep at 50% treadle travel.
    - *Functional:* Smooth, balanced vintage-modern feel with slightly expanded low-mid control and a relaxed transition into the upper register — great starting point for expressive blues/rock (`VX846`, `Clyde`).
  - **`LOG 20A`** (ordinal 2):
    - *Technical:* Classic medium-audio wah potentiometer curve reaching ~20% of full sweep at 50% treadle travel (close to traditional ICAR / classic Cry Baby / Vox pot feel).
    - *Functional:* The quintessential "real wah pedal" feel for most rock, blues, and funk players — ample vocal midrange dwell before snapping bright near toe-down.
  - **`LOG 15A`** (ordinal 3):
    - *Technical:* Moderately steep logarithmic taper reaching ~15% of full sweep at 50% treadle travel.
    - *Functional:* Concentrates fine control in the lower-mid and mid vocal throat while making quick toe-down accents punchier — excellent for high-gain rock/metal solos (`Cry Babe`, `Paragon`).
  - **`LOG 10A`** (ordinal 4):
    - *Technical:* Steep standard audio-taper pot curve (classic "10% A-taper") reaching ~10% of full sweep at 50% treadle travel.
    - *Functional:* Very wide, slow heel/low-mid region with a dramatic, fast treble flare in the final third of toe travel; great for expressive slow vocal phrasing and snappy funk toe-pops.
  - **`LOG 5A`** (ordinal 5):
    - *Technical:* Ultra-steep logarithmic curve reaching only ~5% of full sweep at 50% treadle travel, compressing almost the entire upper sweep into the top quarter of pedal motion.
    - *Functional:* Specialized extreme feel for players who want huge heel-to-mid tonal dwell and an explosive, almost switch-like high-frequency snap right at toe-down.

---

### `WAH_BIAS` — Label: `"Bias"` (pid=13, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Linear virtual-inductor DC offset control (UI/Blocks Guide: **Coil Bias** / **Inductor Bias**, spanning `0` to `10`). Shifts the quiescent DC bias point of the modeled magnetic inductor core, introducing controlled asymmetric hysteresis and even-order harmonic nonlinearity.
- **FUNCTIONAL:** Adds the elusive "3D vocal chewiness" and warm harmonic complexity heard in prized vintage Halo/Fasel-inductor wahs. At `0`, the virtual inductor operates symmetrically and cleanly; dialing `2.0–5.0` introduces subtle warmth, soft-knee compression, and organic bloom on sustained bends; pushing `6.0–10.0` exaggerates asymmetric harmonic saturation and vintage grit, making single-note leads feel thicker and more reactive to pick dynamics.
- **INTERDEPENDENCIES:** Tightly coupled to `WAH_DRIVE` — with very low `Drive` (`< 1.0`), `Bias` changes are very subtle because the inductor stays in its linear region; raise `Drive` (`1.5–4.0+`) to hear `Bias` bloom clearly. Also amplified by high `WAH_Q` peaks and hot pickup signals. Reset when changing `WAH_TYPE`.

---

### `WAH_HPF` — Label: `"Hpf"` (pid=14, cont `[20 .. 2000 Hz]`, log taper)
- **TECHNICAL:** Logarithmic input high-pass filter corner frequency (UI/Blocks Guide: **Low Cut** / **Low Cut Frequency**, spanning `20 Hz` to `2000 Hz`), modeling the input coupling capacitor in analog wah circuits.
- **FUNCTIONAL:** Trims sub-bass rumble and low-end mud before the signal hits the resonant wah filter and downstream high-gain amps. Leave near `20–50 Hz` for full-range bass guitar or massive `Paragon` doom sweeps; set `70–130 Hz` on standard electric guitars into high-gain amps to keep palm-mutes tight and prevent heel-down "woof"; push to `200–400 Hz` for crisp, featherweight disco/funk rhythm chopping that stays completely out of the bass guitar's lane; extreme settings (`500–2000 Hz`) create thin, lo-fi telephone/AM-radio filter effects.
- **INTERDEPENDENCIES:** Directly shapes what low-frequency energy enters the wah filter and `WAH_DRIVE`/`WAH_BIAS` saturation stage. If `WAH_HPF` is set higher than `WAH_FSTART`, the heel-down position will drop noticeably in volume and weight because fundamentals below `Hpf` are already rolled off. Reset when changing `WAH_TYPE`.

---

### `WAH_EQON` — Label: `"Eqon"` (pid=15, enum, 2 options)
- **TECHNICAL:** Two-state master enable/bypass switch (UI/Blocks Guide: **EQ ON/OFF**) for the Wah block's integrated post-wah 8-band Graphic EQ (`WAH_EQ1`..`WAH_EQ8`).
- **FUNCTIONAL:** Keep `OFF` when the native wah model and `Fstart`/`Fstop`/`Q`/`Track` already deliver the exact curve you want (zero extra coloration). Flip `ON` whenever you want rack-wah / signature-pedal post-sculpting (like a Dunlop DCR-2SR or John Petrucci JP95) — letting you notch out harsh presence, tighten sub-lows, or carve a custom vocal mid-boost that automatically engages and disengages *only* when the Wah block itself is active!
- **INTERDEPENDENCIES:** **Hard-gates all 8 graphic EQ sliders (`WAH_EQ1`..`WAH_EQ8`).** When `WAH_EQON = OFF`, moving any `EQ Band 1..8` slider has zero audible effect. When `ON`, large boosts/cuts shift overall engaged loudness and should be balanced via `WAH_LEVEL`.
- **ENUM VALUES:**
  - **`OFF`** (ordinal 0):
    - *Technical:* Completely bypasses the internal 8-band Graphic EQ stage, routing the wah + Fat blend directly to Output Level/Pan.
    - *Functional:* Default setting for classic purist wah models when no extra post-wah EQ sculpting is required.
  - **`ON`** (ordinal 1):
    - *Technical:* Inserts the internal 8-band Graphic EQ (`WAH_EQ1`..`WAH_EQ8`, ±12 dB per band) in series after the wah filter and before `WAH_LEVEL`.
    - *Functional:* Enable to build custom rack-wah voicings (Petrucci JP95 / DCR-2SR), tame persistent toe-down fizz, or add a targeted wah-only midrange push without consuming an extra GEQ grid block.

---

### `WAH_EQ1` .. `WAH_EQ8` — Labels: `"EQ Band 1"` .. `"EQ Band 8"` (pids 16–23, cont `[-12 .. 12]` dB, linear taper)

#### Shared Mechanics Across All 8 Graphic EQ Bands
- **TECHNICAL:** Eight linear-taper gain sliders (`-12.0 dB` cut to `+12.0 dB` boost, default `0.0 dB`) forming the Wah block's integrated post-wah 8-band Graphic EQ. Following Fractal Audio's standard 8-band Graphic EQ frequency distribution, the eight fixed bands span the guitar spectrum at **80 Hz, 160 Hz, 320 Hz, 640 Hz, 1.25 kHz, 2.5 kHz, 5 kHz, and 10 kHz**, with the lowest (`WAH_EQ1`) and highest (`WAH_EQ8`) bands functioning as shelving filters and the inner six (`WAH_EQ2`..`WAH_EQ7`) as peaking bell bands. *(See §6 Source Discrepancies regarding the Blocks Guide's "2/3 octave" phrasing.)*
- **FUNCTIONAL:** Because this EQ lives *inside* the Wah block, it engages and bypasses automatically with the wah (including via Auto-Engage), making it vastly cleaner than placing a separate GEQ block on the grid. Use modest cuts/boosts (`±1.5 to ±4.0 dB`) to polish resonance imbalances, match JP95/DCR-2SR curves, or turn a cocked wah into a surgical mix-cutting lead voice.
- **INTERDEPENDENCIES:** **Strictly gated by `WAH_EQON` — completely inaudible unless `WAH_EQON = ON`.** Operates post-wah filter and pre-`WAH_LEVEL`; big positive or negative cumulative curves should be unity-gain trimmed using `WAH_LEVEL`.

#### Band-by-Band Roles (`WAH_EQ1` through `WAH_EQ8`)

- **`WAH_EQ1`** (Label: `"EQ Band 1"`, pid=16, `[-12 .. 12]` dB) — **80 Hz (Low Shelf):**
  - *Technical:* Lowest band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `80 Hz`, shelving response).
  - *Functional:* Controls sub-bass weight and cabinet thump when the wah is engaged. Cut `-2 to -6 dB` on high-gain rigs to eliminate heel-down palm-mute flub (complementary to `WAH_HPF`), or boost `+2 to +4 dB` on bass guitar or thin single-coil funk patches to retain bottom end.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; stacks post-filter with pre-filter `WAH_HPF` and `WAH_MIX` ("Fat").

- **`WAH_EQ2`** (Label: `"EQ Band 2"`, pid=17, `[-12 .. 12]` dB) — **160 Hz (Low Bass / Warmth):**
  - *Technical:* Second band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `160 Hz`, peaking response).
  - *Functional:* Governs fundamental guitar body and low-string warmth. Cut `-1.5 to -4 dB` if heel-down chords sound boomy or wooly through a 4x12 cab; boost `+1.5 to +3 dB` to fatten thin single-coil or high-`Fstart` sweeps without muddying sub-80 Hz lows.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; directly shapes perceived thickness around low `WAH_FSTART` (`100–250 Hz`) heel positions.

- **`WAH_EQ3`** (Label: `"EQ Band 3"`, pid=18, `[-12 .. 12]` dB) — **320 Hz (Low-Mid Body / Mud):**
  - *Technical:* Third band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `320 Hz`, peaking response).
  - *Functional:* Sits right on the heel-down center of classic wahs (`Clyde`, `Cry Babe`, `VX846`). Cut `-1.5 to -3.5 dB` to clear "cardboard" boxiness and tighten heel-down articulation under heavy distortion (classic Petrucci/modern-metal trick); boost `+1.5 to +3 dB` for thick, woody vintage throatiness.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; heavily interacts with classic guitar `WAH_FSTART` settings (`300–400 Hz`).

- **`WAH_EQ4`** (Label: `"EQ Band 4"`, pid=19, `[-12 .. 12]` dB) — **640 Hz (Core Vocal Midrange):**
  - *Technical:* Fourth band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `640 Hz`, peaking response).
  - *Functional:* Anchors the heart of the wah's vocal vowel formant and parked-wah honk. Boost `+1.5 to +4 dB` to make mid-sweep lead lines and cocked-wah solos sing aggressively through dense drums and rhythm guitars; cut `-1 to -3 dB` if a high-Q wah feels overly nasal or honky on rhythm chords.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; interacts strongly with `WAH_Q` and mid-treadle `WAH_CONTROL` (`4.0–6.5`) sweet spots.

- **`WAH_EQ5`** (Label: `"EQ Band 5"`, pid=20, `[-12 .. 12]` dB) — **1.25 kHz (Upper-Mid Vocal Cry & Cut):**
  - *Technical:* Fifth band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `1.25 kHz`, peaking response).
  - *Functional:* Sits square in the primary upper-vocal cry zone of almost every rock and funk wah. Boost `+1.5 to +3.5 dB` for liquid, singing Petrucci/Slash solo cut and crisp funk quack; trim `-1.5 to -3 dB` if the wah sounds overly forward or squawky through bright Celestion V30 IRs.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; strongly shapes the upper half of typical `1.2–1.8 kHz` `WAH_FSTOP` lead sweeps.

- **`WAH_EQ6`** (Label: `"EQ Band 6"`, pid=21, `[-12 .. 12]` dB) — **2.5 kHz (Bite & Toe-Down Presence):**
  - *Technical:* Sixth band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `2.5 kHz`, peaking response).
  - *Functional:* Controls pick-attack bite and upper toe-down edge. Boost `+1 to +2.5 dB` for sparkling clean funk snap or extra shred articulation; cut `-1.5 to -4 dB` to smooth harsh ear-fatiguing toe-down spikes without needing to lower `WAH_FSTOP`.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; works alongside `WAH_FSTOP` and `WAH_TRACK` to govern toe-down aggressiveness.

- **`WAH_EQ7`** (Label: `"EQ Band 7"`, pid=22, `[-12 .. 12]` dB) — **5 kHz (Treble Sparkle / Fizz Control):**
  - *Technical:* Seventh band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `5 kHz`, peaking response).
  - *Functional:* Shapes upper treble harmonics and high-gain sizzle. Cut `-2 to -5 dB` when running high `WAH_DRIVE` or bright `Cry Babe`/`VX846` sweeps into high-gain amps to eliminate brittle fizz; boost `+1 to +2.5 dB` on dark clean patches for extra string chime during wide `Color-Tone`/`Funk Wah` sweeps.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; complements `WAH_DRIVE`/`WAH_BIAS` by taming upper distortion harmonics generated inside the wah.

- **`WAH_EQ8`** (Label: `"EQ Band 8"`, pid=23, `[-12 .. 12]` dB) — **10 kHz (High Shelf / Air & Hiss):**
  - *Technical:* Highest band of the integrated 8-band post-wah Graphic EQ (`-12` to `+12 dB`, centered at `10 kHz`, shelving response).
  - *Functional:* Governs top-octave air and hiss above guitar cab roll-off. Usually left flat (`0 dB`) or gently cut (`-2 to -6 dB`) to keep pre-amp noise floor and top-end harshness ultra-clean when wah + high gain are stacked; slight boosts (`+1 to +3 dB`) are mainly useful on full-range clean acoustic/piezo or post-cab experimental filter sweeps.
  - *Interdependencies:* Gated by `WAH_EQON = ON`; has minimal audible impact when feeding heavily dark vintage amps/cabs that naturally roll off above 5–6 kHz, but helps reduce pre-amp hiss into high-gain preamps.

---

## 4. Interactions Summary

1. **`WAH_TYPE` Master Reset:** Switching `WAH_TYPE` loads the selected hardware model's complete parameter baseline (`Fstart`, `Fstop`, `Q`, `Track`, `Taper`, `Hpf`, `Drive`, `Bias`). Always pick `Type` first — or assign different models to Channels A–D.
2. **Expression Pedal + Auto-Engage on `WAH_CONTROL`:** Assign `External 1` (or `Pedal 1`) as Modifier on `WAH_CONTROL`. Set **Auto-Engage** to `Med Pos` (~333 ms) or `Fast Pos` (~100 ms) with `Off Val = 5%` (heel-down bypass — standard) or `Off Val = 95%` (toe-down bypass — popular with Petrucci-style players who rest their foot forward), plus `Damping = 50–100 ms` to smooth engagement. Alternatively, use `Fast/Med/Slow Spd` for a switchless velocity-triggered wah that stays off while your foot rests still anywhere on the treadle and wakes up on a deliberate flick.
3. **`WAH_TAPER` vs. Modifier Curve:** `WAH_TAPER` applies the physical pot curve (`LINEAR` through `LOG 5A`) to `WAH_CONTROL`. Leave the Modifier's `Mid` at `50%` (linear) while choosing `WAH_TAPER` so the two curves don't double-compress the sweep into a twitchy toe-down sliver.
4. **The Toe-Down Harshness Triangle (`WAH_FSTOP` + `WAH_Q` + `WAH_TRACK`):** High `Q` with `Track = 0` and high `Fstop` (`>2 kHz`) causes shrill, ear-piercing peaks at toe-down. To keep solos singing and warm, either pull `Fstop` down (`1400–1700 Hz`), raise `Track` (`4.0–6.5`) so Q softens at high frequencies, or enable `WAH_EQON = ON` and dip `WAH_EQ6`/`WAH_EQ7` (`2.5 kHz`/`5 kHz`).
5. **Virtual Inductor Nonlinearity (`WAH_DRIVE` + `WAH_BIAS` + `WAH_Q`):** `WAH_BIAS` sets the DC magnetic offset of the virtual inductor, while `WAH_DRIVE` pushes signal level into it. They work as a pair: keep `Drive` low (`<1.0`) for transparent clean funk, or pair `Drive = 1.8–3.5` with `Bias = 3.0–5.0` for vintage vocal bloom and subtle asymmetric compression.
6. **Low-End Weight vs. Tightness (`WAH_HPF` + `WAH_FSTART` + `WAH_MIX` ["Fat"]):** `WAH_HPF` strips mud *before* the wah filter; `WAH_FSTART` defines the heel-down peak; `WAH_MIX` ("Fat") blends up to 50% dry signal back *around* the filter to restore guitar weight and attack. Avoid setting `Hpf` higher than `Fstart` unless you intentionally want a thin heel-down drop.
7. **Post-Wah Graphic EQ Gating (`WAH_EQON` -> `WAH_EQ1..8` -> `WAH_LEVEL`):** All 8 bands are dead unless `WAH_EQON = ON`. Because the EQ sits post-filter and pre-`Level`, re-check `WAH_LEVEL` after sculpting so engaged and bypassed volumes match seamlessly.
8. **Placement, Pickup Loading & Mono Collapse:** Place `Wah` first after `Input 1` (with `Input Impedance = AUTO`) ahead of `Drive` and `Amp` for authentic passive-pickup loading and vocal pre-distortion compression. Never place `Wah` downstream of stereo Chorus/Delay/Reverb unless intentional mono collapse (`L+R -> mono -> WAH_PAN`) is desired. On parallel grid rows, always set `WAH_BYPASSMODE = MUTE` (never `THRU`).

---

## 5. Recipes

All recipes use the authoritative FW 13.00 §8 parameter labels, units, and ranges (note: `Q` is in catalog `20..200` units [= raw Q `2.0..20.0` × 10], and `Mix` is the `0..10` *Fat* dry-blend control where `0` = 100% wet wah).

### Recipe 1: Classic Clyde / Shaft Funk Rhythm (Auto-Engage)
- **Settings:**
  - `Type = Funk Wah` *(or `Clyde` for warmer vintage woodiness)*
  - `Fstart = 360 Hz`
  - `Fstop = 1950 Hz`
  - `Q = 70`
  - `Track = 5.0`
  - `Taper = LOG 20A`
  - `Mix = 0`
  - `Drive = 0.8`
  - `Bias = 1.5`
  - `Hpf = 110 Hz`
  - `Eqon = OFF`
  - `Level = 1.0 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
  - `Control Modifier = External 1 (Auto-Engage = Med Pos, Off Val = 5%, Damping = 50 ms)`
- **Why It Works:** Keeping `Mix = 0` (100% wet) and `Hpf = 110 Hz` clears low-end rumble so muted 16th-note single-coil chucks snap crisply against a clean Fender amp, while `LOG 20A` taper and `Track = 5.0` give rapid foot syncopation classic vintage sweep feel without harsh toe-down spikes.

### Recipe 2: Cocked-Wah Midrange Lead Honk (Schenker / Zappa / Homme)
- **Settings:**
  - `Type = VX845` *(or `Cry Babe` for edgier modern bite)*
  - `Fstart = 300 Hz`
  - `Fstop = 1500 Hz`
  - `Q = 95`
  - `Track = 3.0`
  - `Control = 6.2` *(unlinked — parked manually; engage/bypass block via scene or footswitch)*
  - `Taper = LINEAR`
  - `Mix = 1.5`
  - `Drive = 2.0`
  - `Bias = 3.0`
  - `Hpf = 100 Hz`
  - `Eqon = OFF`
  - `Level = 2.5 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
- **Why It Works:** Parking `Control` at `6.2` inside a tight `300–1500 Hz` window locks a singing upper-mid nasal peak right in the vocal sweet spot of a Marshall Plexi/JCM800, while `Mix = 1.5` (subtle dry Fat blend) and `+2.5 dB` output boost keep single-note sustain fat and commanding instead of hollow.

### Recipe 3: Petrucci High-Gain Rack / JP95 Lead Wah (with 8-Band GEQ)
- **Settings:**
  - `Type = Cry Babe`
  - `Fstart = 240 Hz`
  - `Fstop = 1500 Hz`
  - `Q = 110`
  - `Track = 4.5`
  - `Taper = LOG 15A`
  - `Mix = 1.0`
  - `Drive = 1.5`
  - `Bias = 2.0`
  - `Hpf = 90 Hz`
  - `Eqon = ON`
  - `EQ Band 1 = -2.0` *(80 Hz)*
  - `EQ Band 2 = 0.0` *(160 Hz)*
  - `EQ Band 3 = -1.5` *(320 Hz)*
  - `EQ Band 4 = 2.5` *(640 Hz)*
  - `EQ Band 5 = 3.0` *(1.25 kHz)*
  - `EQ Band 6 = 1.5` *(2.5 kHz)*
  - `EQ Band 7 = -1.5` *(5 kHz)*
  - `EQ Band 8 = -3.0` *(10 kHz)*
  - `Level = 3.5 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
  - `Control Modifier = External 1 (Auto-Engage = Med Pos, Off Val = 95% toe-down or 5% heel-down)`
- **Why It Works:** Mirrors the Dunlop JP95 / DCR-2SR rack-wah architecture: a low `240 Hz` start and clamped `1500 Hz` ceiling prevent high-gain Mesa Mark-series leads from turning shrill, high `Q = 110` delivers an aggressive vocal cry, `+3.5 dB` drives the preamp harder, and the integrated 8-band GEQ cleans up mud (`80/320 Hz`), pushes singing vocal mids (`640 Hz / 1.25 kHz`), and trims fizz (`5/10 kHz`) automatically only when the wah is engaged.

### Recipe 4: Slash Warm Blues-Rock Lead Wah (SC95 Style)
- **Settings:**
  - `Type = Cry Babe` *(or `Clyde` for softer upper mids)*
  - `Fstart = 340 Hz`
  - `Fstop = 1650 Hz`
  - `Q = 75`
  - `Track = 5.5`
  - `Taper = LOG 20A`
  - `Mix = 1.5`
  - `Drive = 2.2`
  - `Bias = 4.0`
  - `Hpf = 70 Hz`
  - `Eqon = OFF`
  - `Level = 1.5 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
  - `Control Modifier = External 1 (Auto-Engage = Med Pos, Off Val = 5%, Damping = 70 ms)`
- **Why It Works:** Matching the Dunlop SC95's ~`340 Hz` to `1.65–1.7 kHz` sweep with generous `Track = 5.5`, `Drive = 2.2`, and `Bias = 4.0` produces rich red-Fasel-style inductor warmth and smooth vocal sustain over Les Paul neck pickups into a Marshall Silver Jubilee/AFD-style crunch amp.

### Recipe 5: Hendrix / SRV Vocal Blues-Rock Sweep (Hand-Wired V846)
- **Settings:**
  - `Type = VX846`
  - `Fstart = 320 Hz`
  - `Fstop = 1450 Hz`
  - `Q = 60`
  - `Track = 6.0`
  - `Taper = LOG 30A`
  - `Mix = 0.5`
  - `Drive = 2.5`
  - `Bias = 4.5`
  - `Hpf = 60 Hz`
  - `Eqon = OFF`
  - `Level = 0.5 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
  - `Routing = Input 1 (Input Impedance = AUTO) -> Wah -> Fuzz/Drive -> Amp`
  - `Control Modifier = External 1 (Auto-Engage = Slow Pos, Off Val = 5%, Damping = 80 ms)`
- **Why It Works:** Placing `VX846` directly after `Input 1` engages FM9's hardware auto-impedance loading on Strat single-coils, while moderate `Q = 60`, high `Track = 6.0`, and warm `Drive`/`Bias` create that wet, vocal, singing 1960s/Texas-blues sweep without piercing top-end spikes.

### Recipe 6: Sabbath / Doom Deep Parapedal Sweep (Tony Iommi / Geezer Butler)
- **Settings:**
  - `Type = Paragon`
  - `Fstart = 140 Hz`
  - `Fstop = 1600 Hz`
  - `Q = 85`
  - `Track = 4.0`
  - `Taper = LOG 15A`
  - `Mix = 2.0`
  - `Drive = 3.0`
  - `Bias = 3.5`
  - `Hpf = 40 Hz`
  - `Eqon = OFF`
  - `Level = 1.0 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
  - `Control Modifier = External 1 (Auto-Engage = Med Pos, Off Val = 5%)`
- **Why It Works:** Exploits the Tycobrahe Parapedal's massive low-frequency sweep down to `140 Hz` with `Hpf = 40 Hz` and `Mix = 2.0` (dry Fat blend) so downtuned riffs, heavy fuzz solos, or bass intros keep colossal low-end weight while sweeping through cavernous, throaty midrange growl.

### Recipe 7: Hands-Free Dynamic Auto-Wah / Touch Funk (Envelope Modifier)
- **Settings:**
  - `Type = Color-Tone` *(or `Funk Wah` for tighter percussive quack)*
  - `Fstart = 280 Hz`
  - `Fstop = 2200 Hz`
  - `Q = 90`
  - `Track = 3.5`
  - `Taper = LINEAR`
  - `Mix = 1.0`
  - `Drive = 1.2`
  - `Bias = 1.5`
  - `Hpf = 80 Hz`
  - `Eqon = OFF`
  - `Level = 1.5 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
  - `Control Modifier = Envelope (Attack = 10 ms, Release = 140 ms, Threshold = -35 dB, Gain = 2.5)`
- **Why It Works:** Pairing `Color-Tone`'s wide inductorless sweep and `LINEAR` taper with a snappy `Envelope` follower translates picking dynamics straight into vowel sweeps — soft ghost notes stay dark near `280 Hz` while accented funk stabs snap briskly toward `2.2 kHz`, with zero expression pedal required.

---

## 6. Source Discrepancies

- **`WAH_MIX` ("Mix", `0..10`) vs. UI/Blocks Guide "Fat":** The binary FW 13.00 catalog names pid 9 `WAH_MIX` (label `"Mix"`, range `0..10`) and attaches generic universal Mix fallback prose (`0% = dry, 100% = wet`). In actual FM9 / Axe-Fx III firmware and the Fractal Audio Blocks Guide, pid 9 is the **Fat** parameter (`0` = 100% wet traditional wah, `10` = maximum 50/50 dry/wet blend). There is no separate `WAH_FAT` parameter.
- **`WAH_Q` ("Q", `20..200`) vs. UI/Blocks Guide "Resonance":** The catalog stores `WAH_Q` as `rawMin 2.0 .. rawMax 20.0` × `scale 10.0` = `20..200` (unitless, matching `FILTER_EVFQ`'s `kind=82` scaling convention), whereas the FM9 UI and Blocks Guide refer to it as **Resonance** / **Resonance Q**.
- **Catalog Labels vs. FM9-Edit / Blocks Guide Labels:** Several FW 13.00 catalog labels use compact internal names that map to friendlier front-panel/Blocks Guide labels: `Fstart` = **Minimum Freq**, `Fstop` = **Maximum Freq**, `Track` = **Tracking / Q Tracking**, `Bias` = **Coil Bias / Inductor Bias**, `Hpf` = **Low Cut / Low Cut Frequency**, `Pan` = **Balance**, and `Eqon` = **EQ ON/OFF**.
- **8-Band Graphic EQ Spacing Phrasing:** The Fractal Audio Blocks Guide prose describes the Wah block's integrated EQ as an *"8-band, 2/3 octave Graphic EQ"*, while Fractal's standard 8-band Graphic EQ center frequencies across the platform are **80, 160, 320, 640, 1.25k, 2.5k, 5k, 10k Hz** (1-octave spacing; the true 2/3-octave layout in the standalone Graphic EQ block is 10-band `100, 160, 250, 400, 640, 1000, 1600, 2500, 4000, 8000 Hz`). The FW 13.00 catalog exposes the 8 sliders generically as `WAH_EQ1`..`WAH_EQ8` (`EQ Band 1`..`EQ Band 8`, `-12..12` dB).
- **`Paragon` Addition Post-Dating Older Guides:** Earlier pre-2023 Wah block documentation lists only 8 models (`FAS Wah` through `VX845`). `Paragon` (Tycobrahe Parapedal, ordinal 8) was introduced in Axe-Fx III Firmware 21.01 and is present as the 9th Wah sub-type in FM9 FW 13.00.
- **Excluded Universal Control PIDs:** `WAH_BYPASS` (pid 12) and `WAH_SCENEIGNORE` (pid 24) exist in the firmware parameter table as standard block-bypass/scene controls and are intentionally omitted from the 23 tone controls in §8.

---

## 7. Sources

- **Tier 1:** [Fractal Audio Wiki — Wah block](https://wiki.fractalaudio.com/wiki/index.php?title=Wah_block) — Model lineage, parameters, Auto-Engage, Envelope/LFO modulation, and expression pedal workflow.
- **Tier 1:** [Fractal Audio Blocks Guide (PDF)](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Official Wahwah block parameter definitions (Control, Control Taper, Resonance Q, Q Tracking, Min/Max Freq, Low Cut, Drive, Coil Bias, Fat, 8-band Graphic EQ, Mix/Level/Balance/Bypass Mode) and Graphic EQ band tables.
- **Tier 1:** [Fractal Audio FM9 Owner's Manual (PDF)](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — Wah block modifier assignment, Auto-Engage (`Fast/Med/Slow Pos` and `Spd`, `Off Val`), and Input 1 `AUTO` Input Impedance pickup-loading behavior.
- **Tier 2:** [Fractal Audio Forum — Wah Block Discussions & Firmware 21.01 Release Notes](https://forum.fractalaudio.com/) — Cliff Chase / community explanations of `Paragon` (Tycobrahe Parapedal), virtual inductor `Coil Bias` + `Drive`, `Q Tracking`, pot tapers (`LOG 30A`..`LOG 5A`), mono-summing placement rules, and artist wah setups (Leon Todd / Cooper Carter / Yek).
- **Tier 3:** [Dunlop JP95 John Petrucci Signature Cry Baby & DCR-2SR Rack Wah Specs](https://www.jimdunlop.com/) — Real-world sweep boundaries, internal boost, and post-wah 6-band EQ voicing references (`100 Hz – 3.2 kHz`) plus Dunlop SC95 Slash Cry Baby (`340 Hz – 1.7 kHz`) reference specs.
- **Tier 3:** [Beavis Audio / DIY Circuit Analyses — Colorsound Twin-T, Morley Optical, and Tycobrahe Parapedal Topologies](https://www.beavisaudio.com/) — Hardware circuit lineage distinguishing inductor-based Vox/Dunlop wahs from inductorless Twin-T (`Color-Tone`), electro-optical (`Mortal`), and dual-gang-pot op-amp (`Paragon`) designs.
