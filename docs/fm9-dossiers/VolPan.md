# FM9 Block Dossier: VolPan (`VOLPAN`) — Firmware 13.00

- **Block Family:** `VOLPAN` (`VolPan` / Volume-Pan, Grid label `Vol`, Max instances: `4`, 4 channels A–D per instance)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `2` subtypes, `13` controllable parameters excluding hidden/bypass/scene-ignore utilities)
- **Block Type:** Inline stereo-in/stereo-out utility, expression-assignable volume/pan pedal, stereo imaging tool, and envelope-triggered auto-swell processor (no wet/dry `Mix` control; `Bypass Mode` supports `THRU` and `MUTE`)

---

## 1. Overview

The Fractal Audio FM9 **VolPan** block (Volume/Pan, grid label `Vol`) is the Swiss Army knife of level, dynamic-swell, mute, and stereo-field routing across the preset grid. With **four independent instances** (`Vol 1`–`Vol 4`) and four channels per instance, it handles far more than simple volume-pedal duty: it provides a studio-transparent expression-controlled volume pedal with seven selectable potentiometer taper laws (`LINEAR`, five logarithmic audio tapers from `LOG 30A` to `LOG 5A`, and Fractal's custom swell-optimized `S-TAPER`), a modifier-ready stereo balance/pan pedal, an uncolored `+20 dB` clean boost or `-80 dB` cut, a silent parallel-branch mute/kill switch, a dual-channel stereo width/mono-sum/channel-swap matrix (`Panl` and `Panr`), a stereo channel isolator (`Input Select`), and a dedicated hands-free **`AUTO-SWELL`** processor modeled after the vintage Boss SG-1 Slow Gear.

Because the FM9's grid lets you position `Vol` anywhere in the signal path, placement fundamentally transforms what the block does musically:
- **Pre-Amp (before Drive/Amp):** Behaves like a guitar's onboard volume potentiometer (without passive treble-bleed capacitance loss), cleaning up overdrive saturation as you pull back or pushing preamp tubes harder when used as a clean boost.
- **Post-Amp/Cab, Pre-Delay & Reverb:** The gold-standard placement for ambient and pedal-steel volume swells — amp gain, compression, and tone stay completely constant across the sweep while `Delay` and `Reverb` tails bloom and decay naturally even after you pull the pedal back to silence.
- **Post-Everything (before Output):** Acts as a global rig fadeout or master stage mute that silences both dry tone and wet reverb/delay trails together.

In FM9 Firmware 8.01+ (originally introduced in Axe-Fx III FW 27.01 and standard in FW 13.00), Fractal Audio significantly overhauled the **`AUTO-SWELL`** engine with a **dynamic threshold detector** that tracks the running average input level alongside dedicated `Release` and `Hysteresis` controls—eliminating the false re-triggering and mid-note chatter that plagued classic analog slow-gear pedals.

---

## 2. Sub-types

Both FW 13.00 subtypes are selectable via `VOLUME_TYPE` (`Type`, pid=9):

### 1. `VOLUME` (ordinal 0)
- **Hardware Lineage:** Classic passive/active guitar volume and stereo pan pedals (e.g., Ernie Ball VP Jr / 6165 Stereo Volume-Pan, Hilton/Goodrich volume pedals), studio console channel-strip level/pan/balance utilities, and transparent clean boost/mute switches.
- **DSP / Circuit Behavior:** Clean, zero-coloration stereo amplitude multiplier governed by `Gain` (`VOLUME_GAIN`, `0 .. 10`, shaped by `Taper`), independent stereo input-channel panners (`Panl`, `Panr`), post-processing output `Level` (`-80 .. +20 dB`), and output `Bal` (`-100 .. +100`). Introduces zero added harmonic distortion, noise, or passive potentiometer high-frequency loading.
- **Sonic Character:** Completely transparent and surgical. Preserves the exact tonal balance of upstream blocks unless placed ahead of nonlinear blocks (Drive/Amp/Compressor), where varying output level naturally alters their gain staging and breakup.
- **When to Reach for It:** Assigning an external expression pedal for smooth volume sweeps or ambient swells; building a footswitchable transparent clean solo boost; muting or crossfading parallel grid paths; narrowing stereo width, checking mono compatibility, swapping L/R channels, or isolating one side of a stereo/dual-pickup signal.

### 2. `AUTO-SWELL` (ordinal 1)
- **Hardware Lineage:** Modeled after the rare, iconic 1979–1982 **Boss SG-1 Slow Gear** automatic volume-swell stompbox and rack studio envelope-swell processors, upgraded in FM9 FW 8.01+ / Axe-Fx III FW 27.01 (present in FW 13.00) with a modern dynamic average-tracking envelope detector (shared with the Envelope Follower in the Megatap, Multitap, and Plex blocks).
- **DSP / Circuit Behavior:** Monitors the incoming audio envelope using a dynamic threshold that tracks the average input level against an absolute noise-floor `Threshold` (`-80 .. 0 dB`). When a fresh note crosses above the detector threshold, the block suppresses the initial pick transient and smoothly ramps output amplitude upward over `Attack` (`10 .. 1000 ms`) following the selected `Taper` curve. Once the note decays below `Threshold` or drops by the `Hysteresis` (`0 .. 12 dB`) margin relative to the tracked average level, the gate closes over `Release` (`1 .. 100 ms`) and re-arms for the next pick attack.
- **Sonic Character:** Lush, bowed, violin-like, cello-like, or pedal-steel blooms with pick clicks seamlessly erased—transforming single notes and sparse chords into dreamy, synth-pad-like ambient washes when fed into stereo Delay and Reverb.
- **When to Reach for It:** Hands-free automatic swells when your foot is unavailable (singing, playing standing gigs without an expression pedal, or using your pedal for Wah/Whammy/Delay Mix), rapid rhythmic bowed passages faster than comfortable foot-pumping, or Channel B ambient textures inside the same VolPan instance that runs a standard Volume Pedal on Channel A.

---

## 3. Parameters

All **13** controllable FW 13.00 parameters from the authoritative hardware catalog:

### `VOLUME_GAIN` — Label: `"Gain"` (pid=0, cont `[0 .. 10]`, raw linear taper)
*(Note: Labeled **"Volume"** on the FM9 front panel, FM9-Edit, and Fractal Audio Blocks Guide; exposed as `VOLUME_GAIN` / label `"Gain"` in the FW 13.00 parameter catalog.)*
- **TECHNICAL:** Primary variable amplitude-scaling control spanning `0` (full silence / $-\infty\text{ dB}$) to `10` (unity pass-through / `0.0 dB` relative to `Level`) with `0.01` step resolution. Internally, the raw `0 .. 10` control value is remapped through the curve chosen in `Taper` (`VOLUME_TAPER`) before multiplying the stereo audio path. Accepts real-time FM9 Modifiers (External Expression Pedals, Envelope Follower, LFO, ADSR, Scene Controllers, Control Switches).
- **FUNCTIONAL:** Leave at `10.00` for normal unity pass-through when using the block as a static boost, panner, or Auto-Swell. For volume-pedal operation, assign an External Expression Pedal modifier to `Gain` (heel-down `0.00` = silent, toe-down `10.00` = unity) — or narrow the modifier's Min/Max range (e.g., `6.5` to `10.0`) to create a dedicated rhythm-to-lead foot swell that never drops into total silence. Can also be set statically per channel/scene (e.g., `5.5` pre-Amp) to emulate rolling down a guitar's volume knob cleanly.
- **INTERDEPENDENCIES:** Directly shaped by `Taper` (`VOLUME_TAPER`), unlike `Level` (`VOLUME_LEVEL`) which is always linear in dB. Because `Gain` tops out at unity (`10` = `0 dB`), use `Level` whenever you need gain *above* unity (clean boosts). In `AUTO-SWELL` mode, `Gain` sets the upper amplitude ceiling that the swell ramps toward — keep at `10.00` for full-level swells, or assign an expression pedal to act as a live maximum-swell trim. Placement radically changes its behavior: pre-Amp varies overdrive cleanup; post-Amp/pre-Delay swells tone while preserving Delay/Reverb spillover; post-everything mutes the entire rig including tails.

### `VOLUME_BAL` — Label: `"Bal"` (pid=1, cont `[-100 .. 100]`, linear taper)
*(Note: Labeled **"Balance"** in FM9-Edit and the Fractal Audio Blocks Guide.)*
- **TECHNICAL:** Stereo output balance attenuator spanning `-100` (full left; right channel attenuated to silence) through `0` (centered unity on both L and R) to `+100` (full right; left channel attenuated to silence) in `0.2` increments. Operates as a true **balance** control (attenuating the opposite channel rather than summing/panning both inputs onto one side) and is Modifier-assignable.
- **FUNCTIONAL:** Keep centered at `0` for standard stereo or mono presets. Offset subtly (`-15` to `+15`) to correct stereo L/R loudness imbalances introduced by dual-amp, dual-cab, or asymmetric stereo modulation chains. Attach an expression pedal to `Bal` (`-100` to `+100`) to recreate a foot-controlled stereo pan/crossfade pedal (Ernie Ball 6165 style) that sweeps between two discrete L/R paths or dual amps, or attach an internal LFO for slow custom balance modulation.
- **INTERDEPENDENCIES:** Fundamentally different from `Panl` (`VOLUME_PANL`) and `Panr` (`VOLUME_PANR`): turning `Bal` to `-100` silences the right output channel entirely rather than folding it into the left output, whereas `Panl`/`Panr` pan each input side across the stereo field without losing audio content. Use `Bal` when you *want* to fade between two independent L/R signals (e.g., Amp 1 on Left, Amp 2 on Right, or piezo vs. magnetic on a stereo bus); use `Panl`/`Panr` when narrowing or re-centering a stereo mix without discarding either side.

### `VOLUME_TAPER` — Label: `"Taper"` (pid=2, enum, 7 options)
- **TECHNICAL:** Selects the mathematical potentiometer transfer curve applied to `Gain` (`VOLUME_GAIN`, `0 .. 10`). Emulates a straight linear pot (`LINEAR`), five industry-standard logarithmic "A-taper" audio potentiometers named by their percentage of full linear output at 50% physical travel (`LOG 30A`, `LOG 20A`, `LOG 15A`, `LOG 10A`, `LOG 5A`), and Fractal Audio's custom S-shaped curve (`S-TAPER`).
- **FUNCTIONAL:** Essential for matching a linear hardware expression pedal (such as the Fractal EV-1, EV-2, or Mission Engineering EP-1) to human hearing, which perceives loudness logarithmically. With a linear expression pedal, `LINEAR` feels abrupt right off heel-down and sluggish near toe-down; `LOG 20A` delivers the quintessential Ernie Ball–style audio volume-pedal feel, `LOG 30A` brings swells in slightly faster, `LOG 15A`/`LOG 10A`/`LOG 5A` allocate progressively finer resolution to the upper half of pedal travel, and `S-TAPER` provides velvety fade-ins and soft landings tailored for ambient violin swells.
- **INTERDEPENDENCIES:** Shapes `Gain` (`VOLUME_GAIN`) and influences the perceptual feel of `AUTO-SWELL` ramps; has **no effect** on `Level` (`VOLUME_LEVEL`), which is always calibrated linearly in dB. Match `Taper` to your physical expression pedal's hardware potentiometer: standard linear-pot expression pedals work best with `LOG 20A`, `LOG 30A`, or `S-TAPER`, whereas passive audio-pot pedals modified for expression use should run on `LINEAR` to avoid double-logging the sweep. In dual-VolPan crossfade rigs using inverted modifiers, `LINEAR` prevents a deep mid-sweep volume dip.
- **ENUM VALUES:**
  - `LINEAR` (ordinal 0):
    - *Technical:* Straight 1:1 linear amplitude curve (`50%` control travel = `50%` linear amplitude, `-6.0 dB` below unity).
    - *Functional:* Best choice for mathematical dual-path crossfades (two VolPan blocks with inverted modifiers summing smoothly with no center dip), for hardware expression pedals that already contain an internal logarithmic pot, or when shaping a custom transfer curve manually inside the Modifier edit screen.
  - `LOG 30A` (ordinal 1):
    - *Technical:* Gentle logarithmic audio-taper potentiometer emulation yielding `30%` of full linear amplitude (`~ -10.5 dB`) at `50%` travel.
    - *Functional:* Brings volume up briskly in the first half of pedal travel while remaining smoother than `LINEAR`; great for energetic swells or players who want immediate audible response just off heel-down.
  - `LOG 20A` (ordinal 2):
    - *Technical:* Classic audio-taper potentiometer law yielding `20%` of full linear amplitude (`~ -14.0 dB`) at `50%` travel — matching traditional audio-pot hardware volume pedals (e.g., Ernie Ball VP-series feel).
    - *Functional:* The go-to all-purpose default for linear expression pedals (EV-1, EV-2, EP-1) acting as a traditional guitar volume pedal, giving an even, predictable loudness ramp across the full physical throw.
  - `LOG 15A` (ordinal 3):
    - *Technical:* Medium-steep logarithmic audio-taper law yielding `15%` of full linear amplitude (`~ -16.5 dB`) at `50%` travel.
    - *Functional:* Sits smoothly between classic volume-pedal feel (`LOG 20A`) and vintage guitar-pot steepness (`LOG 10A`), combining gradual bottom-end swells with generous top-end travel for riding rhythm vs. lead volume subtly.
  - `LOG 10A` (ordinal 4):
    - *Technical:* Classic vintage `10%` audio-taper potentiometer law (traditional CTS-style electric guitar volume pot) yielding `10%` of full linear amplitude (`-20.0 dB`) at `50%` travel.
    - *Functional:* Ideal when placing a VolPan block **before the Amp block** to emulate rolling back a guitar's volume knob for edge-of-breakup cleanup, or whenever you want ultra-delicate whisper-quiet fade-ins and expanded resolution in the top third of travel.
  - `LOG 5A` (ordinal 5):
    - *Technical:* Steepest logarithmic audio-taper curve yielding just `5%` of full linear amplitude (`~ -26.0 dB`) at `50%` travel.
    - *Functional:* Packs most of the upper loudness range into the top `40%` of pedal throw for surgical micro-adjustments near full volume (e.g., fine +/- 2–4 dB live stage balancing) alongside extremely slow, whisper-soft rises out of silence.
  - `S-TAPER` (ordinal 6):
    - *Technical:* Custom Fractal Audio S-shaped transfer curve featuring gentle, compressed slopes at both minimum (`0`) and maximum (`10`) endpoints and a faster sweep through the middle of travel.
    - *Functional:* Purpose-engineered for ambient and violin-style volume swells — prevents abrupt sound "pop-in" right off heel-down while cushioning the top-out at toe-down for effortless, musical blooms into Delay and Reverb.

### `VOLUME_PANL` — Label: `"Panl"` (pid=4, cont `[-100 .. 100]`, linear taper)
*(Note: Labeled **"Pan Left"** in FM9-Edit and the Fractal Audio Blocks Guide.)*
- **TECHNICAL:** Independent stereo panner for the block's **Left input channel**, spanning `-100` (routed 100% to Left output; factory default) through `0` (centered equally to Left and Right outputs) to `+100` (routed 100% to Right output) in `0.2` steps. Distributes the left input cleanly across both outputs without discarding signal.
- **FUNCTIONAL:** Leave at `-100` (paired with `Panr = +100`) for full-width uncolored stereo pass-through. Pull inward symmetrically with `Panr` (e.g., `-50` / `+50` or `-65` / `+65`) to tighten overly wide stereo delays, dual cabs, or enhancers for cohesive live PA mixes; set both `Panl = 0` and `Panr = 0` to collapse stereo to dual-mono without losing either channel; or set `Panl = +100` with `Panr = -100` to cleanly swap Left and Right stereo channels anywhere on the grid.
- **INTERDEPENDENCIES:** Always operates as a matched pair with `Panr` (`VOLUME_PANR`), downstream of `Input Select` (`VOLUME_INPUTSELECT`) and upstream of final `Bal` (`VOLUME_BAL`). When `Input Select` is `LEFT ONLY` or `RIGHT ONLY`, both internal L and R channels carry that isolated mono side — setting both `Panl` and `Panr` to `0` (or `-100`/`+100`) centers that mono source, while setting both to `-100` (or both to `+100`) hard-pans it to one side of a stereo bus. Beware collapsing wide stereo effects that use phase inversion (such as 2290 delays or Stereo Enhancer) to `0`/`0`, as summing L+R can cause phase cancellation (use `Input Select = LEFT ONLY` instead for phase-safe mono).

### `VOLUME_PANR` — Label: `"Panr"` (pid=5, cont `[-100 .. 100]`, linear taper)
*(Note: Labeled **"Pan Right"** in FM9-Edit and the Fractal Audio Blocks Guide.)*
- **TECHNICAL:** Independent stereo panner for the block's **Right input channel**, spanning `-100` (routed 100% to Left output) through `0` (centered equally to Left and Right outputs) to `+100` (routed 100% to Right output; factory default) in `0.2` steps.
- **FUNCTIONAL:** Stereo counterpart to `Panl`. Leave at `+100` for normal full-width stereo; narrow inward (`+40` to `+70` alongside `Panl = -40` to `-70`) to focus wide stereo reverb/delay spreads into a tighter stage pocket; set to `0` with `Panl = 0` for instant in-preset mono summing or mono-compatibility checking; or invert (`Panr = -100`, `Panl = +100`) to flip left/right imaging without re-cabling outputs.
- **INTERDEPENDENCIES:** Directly paired with `Panl` (`VOLUME_PANL`). Downstream `Bal` (`VOLUME_BAL`) applies subsequent L/R output attenuation after `Panl`/`Panr` placement.

### `VOLUME_LEVEL` — Label: `"Level"` (pid=6, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Transparent post-processing stereo output gain stage calibrated linearly in decibels from `-80.0 dB` (near-complete attenuation) to `+20.0 dB` (clean digital boost), in `0.1 dB` increments, with `0.0 dB` unity default. Adds zero harmonic coloration, EQ tilt, or dynamic compression inside the VolPan block itself.
- **FUNCTIONAL:** Use post-Amp/Cab as a surgical **clean solo boost** (`+2.5` to `+5.0 dB` toggled via footswitch or scene) that lifts lead volume transparently without altering amp gain or tone; use pre-Amp (`+4.0` to `+12.0 dB`) as an uncolored clean preamp push to drive tube models harder without the mid-hump of an overdrive pedal; or use for per-channel unity level trims and parallel wet-branch send leveling (`-12` to `-6 dB`).
- **INTERDEPENDENCIES:** Completely independent of `Taper` (`VOLUME_TAPER`), which only scales `Gain` (`VOLUME_GAIN`). Because `Gain` maxes out at `10` (unity / `0 dB`), `Level` is the dedicated control whenever you need gain *above* unity. Pairs with `Bypass Mode = THRU` for footswitchable clean boosts (bypassed = `0 dB` unity, engaged = boosted `Level`), and with `Bypass Mode = MUTE` on parallel branches. Watch the FM9 Output Clip meters when running high positive `Level` boosts post-Amp.

### `VOLUME_BYPASSMODE` — Label: `"Bypass Mode"` (pid=7, enum, 2 options)
- **TECHNICAL:** Controls block output routing when the VolPan block is bypassed (`THRU` or `MUTE`). Because VolPan is a pure inline utility/dynamics block without a wet/dry `Mix` control or delay/reverb spillover buffers, only `THRU` and `MUTE` are exposed in FW 13.00.
- **FUNCTIONAL:** Use `THRU` on serial chains so bypassing a volume pedal, Auto-Swell, clean boost, or stereo width check returns cleanly to unaffected unity audio. Use `MUTE` on parallel routing branches, dual-path A/B switches, or dedicated stage mute/kill-switch blocks so bypassing silences that path completely.
- **INTERDEPENDENCIES:** Essential to set correctly in parallel grid topologies: if a VolPan block sits in parallel with another row (e.g., dual-amp or wet/dry routing) and is left on `THRU`, bypassing it leaks a full-level dry copy into the mix (+6 dB level jump). Always set `Bypass Mode = MUTE` for parallel lanes and dual-VolPan crossfade/switching setups.
- **ENUM VALUES:**
  - `THRU` (ordinal 0):
    - *Technical:* Passes incoming stereo audio directly from input to output at unity gain when bypassed, bypassing `Gain`, `Level`, `Panl`/`Panr`, `Bal`, `Input Select`, and `Auto-Swell`.
    - *Functional:* Standard default for serial signal chains — ideal for footswitchable clean boosts, toggleable Auto-Swell, mono-check toggles, and bypassable volume pedals.
  - `MUTE` (ordinal 1):
    - *Technical:* Cuts both left and right outputs to complete silence (`-∞ dB`) whenever the block is bypassed.
    - *Functional:* Mandatory for parallel routing branches (preventing unwanted dry bleed when bypassed), seamless dual-path A/B channel switching across scenes, or dedicated footswitch kill-switch/tuning-mute duty.

### `VOLUME_INPUTSELECT` — Label: `"Input Select"` (pid=8, enum, 3 options)
- **TECHNICAL:** Selects which channel(s) of the incoming stereo grid bus enter the block's DSP stage: `STEREO` (preserves discrete Left and Right), `LEFT ONLY` (takes only the Left input and feeds it to both internal L/R channels as dual-mono, discarding Right), or `RIGHT ONLY` (takes only the Right input and feeds it to both internal L/R channels as dual-mono, discarding Left).
- **FUNCTIONAL:** Leave on `STEREO` for all standard mono and stereo signal chains. Select `LEFT ONLY` or `RIGHT ONLY` to split and isolate dual-source stereo inputs (such as a guitar with magnetic pickups on Left and acoustic piezo on Right sharing one stereo input block), to peel a single side off a hard-panned dual-amp stereo bus, or to extract a phase-safe mono feed (`LEFT ONLY`) downstream of stereo effects (2290 delay, Stereo Enhancer, phase-inverted chorus) that would comb-filter if summed via `Panl = 0` / `Panr = 0`.
- **INTERDEPENDENCIES:** Positioned at the very front of the VolPan signal path — upstream of `Gain`, `Auto-Swell`, `Panl`/`Panr`, `Level`, and `Bal`. Audibly identical to `STEREO` if upstream blocks output identical mono signals on L and R; only produces distinct results when Left and Right differ upstream. Works seamlessly with `Panl`/`Panr` to re-pan the isolated channel anywhere in the stereo stage.
- **ENUM VALUES:**
  - `STEREO` (ordinal 0):
    - *Technical:* Retains discrete Left and Right input channels cleanly through `Gain`, `Auto-Swell`, `Panl`/`Panr`, `Level`, and `Bal`.
    - *Functional:* Default setting for all normal mono and stereo presets, preserving full stereo width from upstream cabs, modulations, delays, and reverbs.
  - `LEFT ONLY` (ordinal 1):
    - *Technical:* Discards the incoming Right input channel and duplicates the Left input channel to both internal stereo paths (dual-mono).
    - *Functional:* Pick to isolate the Left side of a dual-instrument/dual-pickup stereo input or hard-panned split chain, or to convert wide phase-sensitive stereo effects to mono without L+R phase cancellation.
  - `RIGHT ONLY` (ordinal 2):
    - *Technical:* Discards the incoming Left input channel and duplicates the Right input channel to both internal stereo paths (dual-mono).
    - *Functional:* Pick to isolate the Right side of a dual-instrument/dual-pickup stereo input (e.g., piezo pickup path on Ring/Right) or the Right side of a hard-panned dual-amp/wet-dry bus for independent processing.

### `VOLUME_TYPE` — Label: `"Type"` (pid=9, enum, 2 options)
- **TECHNICAL:** Selects the VolPan block's operating mode between direct/modifier-controlled amplitude scaling (`VOLUME`) and envelope-triggered automatic volume swells (`AUTO-SWELL`).
- **FUNCTIONAL:** Select `VOLUME` for expression-pedal volume control, clean boosts, stereo panning/width utilities, mutes, and crossfades; select `AUTO-SWELL` for hands-free Boss SG-1 Slow Gear–style bowed swells. Leveraging the FM9's 4 channels per block, one `Vol` instance can serve as a standard foot volume pedal on Channel A and a hands-free `AUTO-SWELL` on Channel B across scenes.
- **INTERDEPENDENCIES:** Switching `Type` to `AUTO-SWELL` activates the dynamic envelope detector governed by `Threshold`, `Attack`, `Release`, and `Hysteresis` (which are inactive when `Type = VOLUME`). All utility/output controls (`Gain`, `Taper`, `Panl`, `Panr`, `Level`, `Bal`, `Input Select`, `Bypass Mode`) remain active in both subtypes.
- **ENUM VALUES:**
  - `VOLUME` (ordinal 0):
    - *Technical:* Direct stereo gain/pan utility driven statically or by real-time Modifiers on `Gain` and/or `Bal`, with no envelope-detector gating.
    - *Functional:* Default mode for expression-pedal volume swells, footswitchable clean solo boosts, kill switches, parallel crossfades, and stereo width/mono-check/channel-swap utilities.
  - `AUTO-SWELL` (ordinal 1):
    - *Technical:* Envelope-triggered gain-ramping algorithm inspired by the Boss SG-1 Slow Gear and modernized in FM9 FW 8.01+ / FW 13.00 with a dynamic average-level-tracking threshold detector (`Threshold`, `Attack`, `Release`, `Hysteresis`).
    - *Functional:* Choose for hands-free bowed violin leads, pedal-steel blooms, and lush attack-free ambient chord swells without occupying an expression pedal.

### `VOLUME_THRESHOLD` — Label: `"Threshold"` (pid=10, cont `[-80 .. 0 dB]`, linear taper)
- **TECHNICAL:** Sets the absolute floor threshold in decibels (`-80.0` to `0.0 dB`, `0.1 dB` steps) for the `AUTO-SWELL` envelope detector. In FM9 FW 8.01+ / FW 13.00's dynamic-threshold Auto-Swell engine, the trigger tracks the running average input signal level while `Threshold` defines the absolute level at which the gate closes and below which background hum/noise cannot trigger a swell.
- **FUNCTIONAL:** Dial just above your guitar's resting noise floor — typically `-65` to `-48 dB` when placed early (pre-Amp) on clean single-coil/humbucker pickups, or `-55` to `-35 dB` when placed post-Amp/Cab where signal energy is hotter. Setting `Threshold` too low (near `-80 dB`) allows pickup hum or residual string buzz to hold the gate open so subsequent notes never re-swell; setting it too high (above `-25 dB`) causes soft playing to miss triggers or cuts off sustained decays prematurely.
- **INTERDEPENDENCIES:** Active **only** when `Type = AUTO-SWELL`. Works in concert with `Hysteresis` (dynamic drop margin for re-arming during connected playing), `Release` (gate-closing speed once below threshold), and **grid position**: placing Auto-Swell *before* high-gain Drive/Amp or heavy Compressor blocks gives the widest raw pick-attack dynamic range for crisp triggering, whereas placing it *post-Amp / pre-Delay+Reverb* preserves constant amp breakup and lets wet tails ring out cleanly (requiring a slightly higher `Threshold` to sit above amp hiss, or an upstream Noise Gate in the Input block!).

### `VOLUME_ATTACK` — Label: `"Attack"` (pid=11, cont `[10 .. 1000 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper rise-time control spanning `10 ms` to `1000 ms` (`1.0 s`) that determines how long the `AUTO-SWELL` envelope takes to ramp amplitude from full silence up to full output level once a note triggers the detector.
- **FUNCTIONAL:** Set `30–90 ms` to gently round off sharp pick transients (soft fingerstyle/jazzy smoothness without sounding overtly effected); `150–350 ms` for classic Boss SG-1 Slow Gear bowed violin melodies and pedal-steel bends; `400–800 ms` for sweeping ambient chord pads into Stereo Delay and Reverb; and `800–1000 ms` for slow cinematic drones.
- **INTERDEPENDENCIES:** Active **only** when `Type = AUTO-SWELL`. Must be matched to phrasing tempo: playing staccato notes faster than `Attack` prevents swells from reaching full volume before re-triggering. The perceived loudness ramp during `Attack` is shaped by `Taper` — `S-TAPER` or `LOG 20A` yields a dramatically smoother, more organic violin bloom than `LINEAR`. Always place Stereo Delay and Reverb *after* an Auto-Swell block so slow attacks dissolve seamlessly into lush trails.

### `VOLUME_RELEASE` — Label: `"Release"` (pid=12, cont `[1 .. 100 ms]`, log taper)
- **TECHNICAL:** Logarithmic-taper gate-closing/reset time control spanning `1 ms` to `100 ms` (added in Axe-Fx III FW 27.01 / FM9 FW 8.01, standard in FW 13.00). Governs how rapidly the `AUTO-SWELL` gain stage rolls back down to silence and resets once the input signal falls below `Threshold` or drops below the tracked average by the `Hysteresis` margin.
- **FUNCTIONAL:** Fast settings (`5–20 ms`) slam the gate shut crisply between palm-muted notes so even briskly spaced attacks trigger cleanly without a sharp pick click leaking through. Moderate settings (`20–45 ms`) are the primary musical sweet spot, balancing reliable re-triggering with natural fade-downs. Slower settings (`50–100 ms`) cushion the fade-out on delicate clean decays, requiring slightly wider silent gaps between notes to fully reset.
- **INTERDEPENDENCIES:** Active **only** when `Type = AUTO-SWELL`. Triggered directly by the `Threshold` floor and `Hysteresis` drop condition, and hands off immediately to `Attack` as soon as the next note crosses the detector.

### `VOLUME_HYSTERESIS` — Label: `"Hysteresis"` (pid=13, cont `[0 .. 12 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB dynamic reset margin spanning `0.00 dB` to `12.00 dB` in `0.01 dB` increments (introduced in Axe-Fx III FW 27.01 / FM9 FW 8.01, standard in FW 13.00). Within Fractal's dynamic average-tracking Auto-Swell detector, `Hysteresis` sets how many decibels the short-term signal level must drop *below* the running average level before the gate releases and re-arms itself for the next auto-swell.
- **FUNCTIONAL:** Directly prevents unwanted double-triggering, stuttering, and mid-note dropouts during sustained chords, string decay, or expressive vibrato. Low values (`0.50–2.50 dB`) make the detector very eager to reset on brief dips — helpful for nimble, separated single-note violin lines, though susceptible to chatter on uneven vibrato. Mid values (`3.50–6.00 dB`) are the all-around sweet spot: sustained notes hold rock-solid while deliberate string muting cleanly re-arms the next swell. High values (`7.00–12.00 dB`) keep the swell gate latched open across connected legato phrasing and long decays, requiring a decisive pause or palm mute before re-triggering.
- **INTERDEPENDENCIES:** Active **only** when `Type = AUTO-SWELL`. Pairs directly with `Threshold` (which sets the absolute noise-floor closing level) and `Release` (which sets how quickly the gate shuts once the `Hysteresis` drop occurs). If Auto-Swell stutters mid-note, raise `Hysteresis` by `1.5–3.0 dB`; if it refuses to re-swell on consecutive notes, lower `Hysteresis` or add a clean palm-mute gap between phrases.

---

## 4. Interactions Summary

1. **Grid Placement Is Everything (Pre-Amp vs. Post-Amp/Pre-FX vs. Post-Everything):**
   - **Pre-Amp (`In -> Vol -> Drive/Amp -> Cab -> Delay -> Reverb -> Out`):** Pulling back `Gain` lowers drive hitting the amp, cleaning up distortion organically like rolling down your guitar's volume pot (use `Taper = LOG 10A` or `LOG 20A`). Boosting `Level` (`+4` to `+12 dB`) slams the preamp harder for more saturation. For `AUTO-SWELL`, pre-Amp placement sees maximum raw pick dynamics and cleans up amp gain during the swell-in (a cool violin-into-overdrive effect), though amp noise isn't gated by the swell.
   - **Post-Amp/Cab, Pre-Delay & Reverb (`In -> Amp -> Cab -> Vol -> Delay -> Reverb -> Out`):** The gold-standard placement for **master volume swells, `AUTO-SWELL`, and transparent solo boosts**. Amp tone and gain remain 100% consistent regardless of pedal position, and pulling the pedal back to heel-down cuts only the dry feed into Delay/Reverb so ambient trails ring out completely unchopped.
   - **Post-Everything (`... -> Delay -> Reverb -> Vol -> Out`):** Master rig volume/fadeout or stage kill switch — pulling back `Gain` or bypassing with `Bypass Mode = MUTE` silences both dry guitar and Delay/Reverb tails simultaneously.

2. **`VOLUME_GAIN` + `VOLUME_TAPER` vs. `VOLUME_LEVEL`:**
   - `Gain` (`0 .. 10`) ONLY attenuates from unity (`10` = `0 dB`) down to silence (`0` = $-\infty\text{ dB}$) and IS shaped by `Taper`. Always attach expression pedals for volume-pedal duty to **`Gain`**, NOT `Level`.
   - `Level` (`-80 .. +20 dB`) is always linear in dB, ignores `Taper`, and is the control to use for **clean boosts above unity** (`+2` to `+20 dB`) or precise dB trim matching.
   - Match `Taper` to your hardware expression pedal: linear-pot pedals (Fractal EV-1/EV-2, Mission EP-1) shine on `LOG 20A` (classic Ernie Ball feel), `LOG 10A` (vintage guitar pot), or `S-TAPER` (ambient swells); hardware pedals with physical audio pots should use `LINEAR` in the block; dual-path crossfades should use `LINEAR` on both VolPan blocks.

3. **Stereo Matrix Triad (`Input Select` -> `Panl`/`Panr` -> `Bal`):**
   - **`Input Select`** operates at the **input**: `STEREO` passes discrete L/R; `LEFT ONLY` and `RIGHT ONLY` isolate one side and duplicate it to dual-mono (ideal for splitting piezo/magnetic stereo inputs or extracting phase-safe mono from phase-inverted stereo delays).
   - **`Panl` & `Panr`** operate as **true independent channel panners**: `-100`/`+100` = full stereo; `-50`/`+50` = narrowed stereo width with zero lost audio; `0`/`0` = true L+R mono sum; `+100`/`-100` = clean L/R stereo swap.
   - **`Bal`** operates as a **stereo output balance attenuator**: moving toward `-100` turns down Right (discarding it) rather than summing it into Left — ideal for fading between two hard-panned paths or correcting stereo level tilt.

4. **`AUTO-SWELL` Dynamic Detector Loop (`Threshold` + `Hysteresis` + `Attack` + `Release`):**
   - `Threshold` defines the absolute bottom floor (sit just above pickup/amp noise floor).
   - `Hysteresis` sets the dynamic drop (in dB below the tracked average signal) needed to reset and re-arm — preventing false double-triggers on decaying notes and vibrato.
   - `Release` controls how rapidly the gate shuts once triggered to close, ensuring silent reset before the next pick attack.
   - `Attack` (shaped perceptually by `Taper`) controls how quickly the swell blooms from silence to `Gain` ceiling.
   - **Pro Tip on Upstream Compression / Gate:** Heavy compression immediately before `AUTO-SWELL` flattens dynamic contrast and makes `Hysteresis` harder to trip; place `AUTO-SWELL` before heavy compressors (or post-Amp with a modest Input Noise Gate keeping idle amp hiss below `Threshold`).

5. **Parallel Branches & `Bypass Mode = MUTE`:**
   - Whenever a VolPan block lives on a parallel row (dual-amp switching, parallel wet-send control, or dual-VolPan expression crossfading), ALWAYS set `Bypass Mode = MUTE` so bypassing that row never leaks a duplicate dry path into the summer.

---

## 5. Recipes

*(All settings use exact FW 13.00 catalog labels and units from §8.)*

### Recipe 1: Post-Amp / Pre-Delay Ambient Pedal Swells
- **Placement:** Post-Amp & Cab, **before** Stereo Delay and Reverb (`Amp -> Cab -> Vol 1 -> Delay -> Reverb -> Out`)
- **Settings:**
  - `Type = VOLUME`
  - `Gain = 0.00 to 10.00` *(Attach External Expression Pedal Modifier: Min `0.00`, Max `10.00`, Damping `10–25 ms`)*
  - `Taper = S-TAPER` *(or `LOG 20A` for classic Ernie Ball volume-pedal feel)*
  - `Panl = -100`
  - `Panr = +100`
  - `Bal = 0`
  - `Level = 0.0 dB`
  - `Input Select = STEREO`
  - `Bypass Mode = THRU`
- **Why:** Sitting after the Amp/Cab keeps overdrive tone and sustain identical across the entire pedal throw, while sitting ahead of Delay and Reverb lets lush ambient tails ring freely after pulling back to heel-down. `S-TAPER` softens both the initial fade-in from silence and the final approach to full volume for effortless violin-like swells.

### Recipe 2: Hands-Free Slow Gear Violin Auto-Swell
- **Placement:** Post-Amp & Cab, **before** Stereo Delay and Reverb (use Input block Noise Gate gently so amp idle hiss sits below `Threshold`)
- **Settings:**
  - `Type = AUTO-SWELL`
  - `Gain = 10.00`
  - `Taper = S-TAPER` *(or `LOG 20A`)*
  - `Threshold = -52.0 dB` *(adjust `-60` to `-40 dB` to sit ~6 dB above rig noise floor)*
  - `Attack = 260 ms` *(push to `450–700 ms` for slow ambient chord pads)*
  - `Release = 25 ms`
  - `Hysteresis = 4.50 dB`
  - `Panl = -100`
  - `Panr = +100`
  - `Bal = 0`
  - `Level = 0.0 dB`
  - `Input Select = STEREO`
  - `Bypass Mode = THRU`
- **Why:** `Attack = 260 ms` paired with `S-TAPER` completely erases the pick click and blooms into a smooth Boss SG-1–style bowed violin envelope, while `Hysteresis = 4.50 dB` and `Release = 25 ms` prevent mid-note stuttering during sustained vibrato yet snap cleanly shut as soon as you mute strings for the next note.

### Recipe 3: Seamless Dual-Path Crossfade via Two VolPan Blocks
- **Placement:** Parallel rows after two distinct tones/amps or clean vs. ambient-wet chains (`Row A -> Vol 1 -> Merge`; `Row B -> Vol 2 -> Merge`)
- **Settings:**
  - **Vol 1 (Path A):**
    - `Type = VOLUME`
    - `Gain = 0.00 to 10.00` *(Attach External Pedal 1 Modifier: Start `0%`, End `100%` — heel = off, toe = full)*
    - `Taper = LINEAR`
    - `Level = 0.0 dB`
    - `Bypass Mode = MUTE`
  - **Vol 2 (Path B):**
    - `Type = VOLUME`
    - `Gain = 10.00 to 0.00` *(Attach SAME External Pedal 1 Modifier inverted: Start `100%`, End `0%` — heel = full, toe = off)*
    - `Taper = LINEAR`
    - `Level = 0.0 dB`
    - `Bypass Mode = MUTE`
- **Why:** Mapping one expression pedal normally to `Vol 1 Gain` and inverted to `Vol 2 Gain` using `Taper = LINEAR` keeps the summed amplitude constant through the 50% midpoint (avoiding the noticeable mid-sweep volume drop caused by logarithmic tapers), while `Bypass Mode = MUTE` guarantees zero bleed if either branch is bypassed via scenes.

### Recipe 4: Stereo Width Narrower, Mono-Check & Channel-Swap Utility (4-Channel Tool)
- **Placement:** Post-Stereo Delay/Reverb, right before the `Out 1` block
- **Settings:**
  - **Channel A (Tight Live Stereo Pocket):**
    - `Type = VOLUME`, `Gain = 10.00`, `Panl = -50`, `Panr = +50`, `Bal = 0`, `Level = 0.0 dB`, `Input Select = STEREO`, `Bypass Mode = THRU`
  - **Channel B (True L+R Mono-Compatibility Check):**
    - `Type = VOLUME`, `Gain = 10.00`, `Panl = 0`, `Panr = 0`, `Bal = 0`, `Level = 0.0 dB`, `Input Select = STEREO`, `Bypass Mode = THRU`
  - **Channel C (Instant L/R Stereo Channel Swap):**
    - `Type = VOLUME`, `Gain = 10.00`, `Panl = +100`, `Panr = -100`, `Bal = 0`, `Level = 0.0 dB`, `Input Select = STEREO`, `Bypass Mode = THRU`
  - **Channel D (Phase-Safe Single-Side Mono Extraction):**
    - `Type = VOLUME`, `Gain = 10.00`, `Panl = -100`, `Panr = +100`, `Bal = 0`, `Level = 0.0 dB`, `Input Select = LEFT ONLY`, `Bypass Mode = THRU`
- **Why:** One VolPan block's four channels give you an instant studio/FOH utility belt: Channel A narrows excessive ping-pong stereo spreads to `50%` width without dropping either side; Channel B sums stereo to mono to audition phase cancellation; Channel C flips reversed L/R imaging cleanly; and Channel D grabs `LEFT ONLY` to avoid comb filtering when running phase-inverted stereo effects into a mono PA.

### Recipe 5: Transparent Post-Cab Clean Solo Boost Switch
- **Placement:** Post-Amp & Cab (and post-Delay/Reverb if you want trails boosted too, or pre-Delay/Reverb for un-boosted existing tails)
- **Settings:**
  - `Type = VOLUME`
  - `Gain = 10.00`
  - `Taper = LINEAR`
  - `Panl = -100`
  - `Panr = +100`
  - `Bal = 0`
  - `Level = +3.5 dB` *(adjust `+2.5` to `+4.5 dB` for your band mix)*
  - `Input Select = STEREO`
  - `Bypass Mode = THRU`
- **Why:** Engaging the block applies a surgical, zero-coloration `+3.5 dB` loudness lift via `Level` without changing amp distortion or EQ, while `Bypass Mode = THRU` drops cleanly back to `0.0 dB` unity when bypassed via a footswitch or scene—using virtually zero FM9 CPU.

### Recipe 6: Pre-Amp Guitar-Volume-Knob Cleanup Pedal
- **Placement:** Right after `In 1` and **before** the `Drive` and `Amp` blocks (`In 1 -> Vol 1 -> Drive -> Amp -> Cab -> Out 1`)
- **Settings:**
  - `Type = VOLUME`
  - `Gain = 0.00 to 10.00` *(Attach External Expression Pedal Modifier: Min `2.50` for clean rhythm floor, or `0.00` for full mute; Max `10.00`)*
  - `Taper = LOG 10A` *(authentic vintage CTS 10% audio guitar pot curve)*
  - `Panl = -100`
  - `Panr = +100`
  - `Bal = 0`
  - `Level = 0.0 dB` *(or `+3.0 dB` to push the amp slightly hotter at toe-down)*
  - `Input Select = STEREO`
  - `Bypass Mode = THRU`
- **Why:** Placing `Vol 1` before an edge-of-breakup or high-gain amp with `Taper = LOG 10A` lets your foot roll overdrive back into sparkling cleans just like a vintage guitar volume pot—without losing high end to cable capacitance or taking your picking hand off the strings.

---

## 6. Source Discrepancies

The following concrete differences exist between the **June 2023 Fractal Audio Blocks Guide** (and older wiki pages) and the **authoritative FM9 FW 13.00 hardware catalog**:

1. **Overhauled `AUTO-SWELL` Dynamic Threshold, `Release`, and `Hysteresis` Controls:** Early Blocks Guide revisions described only basic `Threshold` and `Attack` (or legacy Auto-Swell). Starting in Axe-Fx III FW 27.01 / FM9 FW 8.01 (standard in FW 13.00), Fractal Audio introduced the dynamic average-level-tracking Auto-Swell engine along with dedicated **`Release`** (`VOLUME_RELEASE`, `1 .. 100 ms`, log taper) and **`Hysteresis`** (`VOLUME_HYSTERESIS`, `0 .. 12 dB`, linear taper) controls.
2. **Parameter Display Label Naming (`Gain`, `Bal`, `Panl`, `Panr`):** The binary-mined FW 13.00 hardware catalog exposes `VOLUME_GAIN` (`"Gain"`), `VOLUME_BAL` (`"Bal"`), `VOLUME_PANL` (`"Panl"`), and `VOLUME_PANR` (`"Panr"`), which correspond directly to the FM9-Edit and Blocks Guide UI names **Volume**, **Balance**, **Pan Left**, and **Pan Right**. This dossier binds 1:1 to the authoritative catalog symbols and labels while cross-referencing the UI names.
3. **Bypass Mode Scope:** Unlike time-based effects blocks, FW 13.00 `VOLUME_BYPASSMODE` exposes exactly two options — **`THRU`** and **`MUTE`** (no `MUTE FX IN`, `MUTE FX OUT`, or `Mix` parameter).
4. **Input Select Options:** FW 13.00 `VOLUME_INPUTSELECT` exposes **`STEREO`**, **`LEFT ONLY`**, and **`RIGHT ONLY`** (no `SUM L+R` enum option inside `Input Select`; use `Panl = 0` and `Panr = 0` with `Input Select = STEREO` to sum L+R cleanly to mono).

---

## 7. Sources

- **Tier 1 — Fractal Audio Blocks Guide (Official Manual):** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Official Volume/Pan block specification (`VOLUME` vs. `AUTO-SWELL`, all 7 `Taper` curves including `LINEAR`, `LOG 30A/20A/15A/10A/5A`, and custom `S-TAPER`, `Pan Left`/`Pan Right`, `Balance`, `Input Select`, `Bypass Mode`).
- **Tier 1 — Fractal Audio Wiki (Volume and Pan Block):** [https://wiki.fractalaudio.com/wiki/index.php?title=Volume_and_Pan_block](https://wiki.fractalaudio.com/wiki/index.php?title=Volume_and_Pan_block) — Block overview, expression-pedal volume assignment, pre- vs. post-Amp vs. pre-Delay placement strategies, dual-VolPan crossfading, panning/mono routing, and clean boost applications.
- **Tier 1 — Fractal Audio FM9 Owner's Manual:** [https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — FM9 grid architecture (4 `Vol` instances, 4 channels each), Modifiers/External Expression Pedals, stereo/mono routing, and Bypass Modes.
- **Tier 1 — Fractal Audio Wiki (FM9 & Axe-Fx III Firmware Release Notes):** [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9) and [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_Axe-Fx_III](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_Axe-Fx_III) — Firmware documentation for FM9 FW 8.01 / Axe-Fx III FW 27.01 overhauled `AUTO-SWELL` dynamic average-tracking threshold algorithm and addition of `Release` and `Hysteresis` parameters.
- **Tier 2 — Fractal Audio Forum (Expert & Community Technical Discussions):** [https://forum.fractalaudio.com/](https://forum.fractalaudio.com/) — Cliff Chase explanations of audio-taper pot percentages (`30A`/`20A`/`15A`/`10A`/`5A`) and custom `S-TAPER` curve design, dynamic Auto-Swell `Hysteresis` tuning, Leon Todd / Cooper Carter / Yek tutorials on post-Amp/pre-Delay swells, `Pan Left`/`Pan Right` stereo narrowing and L/R channel swapping, and parallel `Bypass Mode = MUTE` routing rules.
- **Tier 3 — Hardware & Audio Engineering References:** Roland/Boss SG-1 Slow Gear historical documentation ([https://www.boss.info/](https://www.boss.info/)) and standard potentiometer taper law specifications (IEC/JIS audio "A-taper" percentage-at-midpoint conventions).
