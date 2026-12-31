# FM9 Block Dossier: Tremolo (`TREMOLO`) — Firmware 13.00

- **Block Family:** `TREMOLO` (`Tremolo` / Tremolo-Panner, Grid label `Trem`, Max instances: `2`, 4 channels per instance)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `7` subtypes, `18` controllable parameters excluding hidden/bypass/scene-ignore utilities)
- **Block Type:** Inline stereo amplitude modulator and stereo auto-panner (no wet/dry `Mix` control; `Bypass Mode` supports `THRU` and `MUTE`)

---

## 1. Overview

The Fractal Audio FM9 **Tremolo** block (historically documented as **Tremolo/Panner**, grid label `Trem`) is a stereo amplitude-modulation and auto-panning processor driven by a flexible internal Low-Frequency Oscillator (LFO). Rather than providing only a generic volume LFO, FW 13.00 spans **seven distinct circuit and DSP topologies**: clean studio/pedal VCA amplitude modulation (`VCA Trem`), a stereo auto-panner with psychoacoustic hyper-width (`Panner`), tube-amp power-stage bias modulation (`Bias Trem`), dual-band out-of-phase Brownface frequency-splitting tremolo (`Harmonic Trem`), two distinct LED/LDR optical pedal topologies (`Optical Trem 1` and `Optical Trem 2`), and a Blackface Fender neon-bulb/LDR amp tremolo (`Neon Trem`).

Because the FM9 provides two independent `Trem` instances with four channels each, you can place Tremolo anywhere on the grid — **before Reverb/Delay** for smooth ambient washes where tails ring cleanly over chopped gaps, **after Reverb** for authentic vintage amplifier behavior where spring/room reflections pulse alongside the guitar, or even **before the Amp block** so the amp's breakup cleans up and saturates rhythmically with every LFO trough and peak. Modern firmware additions — including the analog-modeled `ASTABLE` LFO (`Beta` waveshaper), input-triggered `Startphase`/`Threshold` cycle syncing, `Harmonic Trem` crossover slope/frequency controls (`Order`/`Xover`), and the FW 28.00 / FM9 FW 8.02+ dynamic `Ducking` parameter — allow the block to cover everything from vintage 1960s Fullerton amp throb to razor-sharp tempo-locked slicers and touch-responsive dynamic tremolo.

---

## 2. Sub-types

All **7** FW 13.00 subtypes are selectable via `TREMOLO_TYPE` (`Type`, pid=0):

### 1. `VCA Trem` (ordinal 0)
- **Hardware Lineage:** Clean studio and modern pedal Voltage-Controlled Amplifier (VCA) amplitude tremolo (formerly named simply `Tremolo` prior to the Axe-Fx III FW 23.00 / FM9 FW 6.00 optical tremolo overhaul).
- **DSP / Circuit Behavior:** Linearly multiplies left and right audio amplitude by the selected LFO waveform without modeled tube saturation, crossover filtering, or optical LDR rise/fall lag. Exposes full access to all 10 `LFO Type` waveforms, `Duty` (or `Beta` on `ASTABLE`), `Phase` (0–180° stereo offset), `Startphase`, `Threshold`, and `Ducking`.
- **Sonic Character:** Surgical, clean, neutral, and exact. Delivers anything from glassy, symmetrical sine swells to hard-edged square-wave helicopter/slicer chops (*Boulevard of Broken Dreams*, *How Soon Is Now?*) with zero added harmonic grit.
- **When to Reach for It:** Whenever you need crisp tempo-synced stutters, custom geometric/asymmetric LFO contours (`SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `TRAPEZOID`, `ASTABLE`), or transparent amplitude pulsing that preserves your exact amp tone.

### 2. `Panner` (ordinal 1)
- **Hardware Lineage:** Classic stereo auto-panner (studio auto-panning units and Fender Rhodes Suitcase stereo vibrato / spatial sweepers).
- **DSP / Circuit Behavior:** Dynamically modulates stereo left/right placement around the `Center` (`TREMOLO_CENTER`) fulcrum using the selected LFO waveform. Excursion is controlled by `Width` (`TREMOLO_WIDTH`, `0 .. 400 %`) rather than `Depth`; pushing `Width` above `100 %` engages psychoacoustic spatial widening (phase/cross-channel cues) that creates the illusion of panning outside the physical left and right speakers.
- **Sonic Character:** Hypnotic, fluid horizontal motion across the stereo stage — subtle stereo shimmer at `40–75 %`, full speaker-to-speaker ping-pong at `100 %`, and enveloping hyper-wide 3D movement above `100 %`.
- **When to Reach for It:** Stereo FRFR rigs, studio recordings, headphone monitoring, clean ambient arpeggios, and psychedelic textures where spatial sweep is preferable to loudness dipping. Requires stereo downstream blocks and monitoring (collapsing to mono eliminates panning and can introduce phase thinning if `Width > 100 %`).

### 3. `Bias Trem` (ordinal 2)
- **Hardware Lineage:** Vintage tube-amplifier power-tube bias-vary tremolo — epitomized by late-1950s/early-1960s Fender Tweed/Brown Princeton (`6G2`), Blackface Princeton Reverb (`AA1164`), Brown Vibrolux/Deluxe, and Vox AC15/AC30 bias-modulated power stages.
- **DSP / Circuit Behavior:** Models the nonlinear gain modulation produced when an LFO varies the control-grid bias voltage of push-pull power tubes, driving the virtual stage toward Class-B cutoff during troughs. At deeper settings, this produces subtle warm compression, faint crossover-style harmonic hair, and natural touch-sensitive self-ducking (loud pick attacks partially override the bias swing, while decaying notes bloom into deeper modulation). Unlike the Amp block's built-in `Bias Trem` (which modulates the Amp model's actual power stage and saves a grid block), the Tremolo block's `Bias Trem` lets you place this voicing anywhere on the grid (including post-Cab or post-Reverb) with full LFO waveform, `Tempo`, stereo `Phase`, and adjustable `Ducking` control.
- **Sonic Character:** Warm, swampy, chewy, slightly compressed, and deeply musical — softer and more organic at the troughs than optical or VCA tremolos, sitting *inside* the guitar tone rather than cutting on top of it.
- **When to Reach for It:** Blues, Americana, roots rock, indie clean/edge-of-breakup parts, and vintage Princeton-style warmth where picking dynamics should breathe organically with the throb.

### 4. `Harmonic Trem` (ordinal 3)
- **Hardware Lineage:** Iconic 1960–1963 Fender Brownface amplifier "vibrato" circuits (`6G4` Super, `6G5` Pro, `6G7` Bandmaster, `6G8` Twin, `6G9` Tremolux, `6G12` Concert, `6G14` Showman) and modern pedal recreations such as the Strymon Flint (`'61 Harm` mode).
- **DSP / Circuit Behavior:** Splits the audio signal into complementary low-pass and high-pass frequency bands at `Xover` (`TREMOLO_XOVER`, `200 .. 2000 Hz`) with selectable filter slope `Order` (`TREMOLO_ORDER`: `6 dB/oct`, `12 dB/oct`, `24 dB/oct`), modulating the two bands 180° out of phase through subtle nonlinear tube-inspired processing. As bass amplitude rises, treble amplitude falls (and vice versa), producing an alternating tonal/phase tilt while maintaining far steadier perceived overall volume than full-range tremolo.
- **Sonic Character:** Lush, watery, three-dimensional swirl sitting squarely between tremolo, phase shifter, and Uni-Vibe. Sounds rich and hypnotic without dropping out of a busy live band mix.
- **When to Reach for It:** Expressive clean chords, edge-of-breakup psychedelic leads, worship/ambient pads, and live gigs where traditional deep amplitude tremolo feels too choppy or sacrifices perceived loudness.

### 5. `Optical Trem 1` (ordinal 4)
- **Hardware Lineage:** Optical stompbox tremolo designs in which the hardware Depth knob controls LED brightness/current illuminating a cadmium-sulfide (CdS) light-dependent resistor (LDR) photocell (e.g., smooth optical pedals in the Demeter Tremulator / Voodoo Lab Tremolo family). Introduced in the Axe-Fx III FW 23.00 / FM9 FW 6.00 Tremolo rewrite.
- **DSP / Circuit Behavior:** Models the asymmetric rise/fall inertia and nonlinear electro-optical transfer curve of an LED/LDR optocoupler where `Depth` directly scales LED intensity. Lowering `Depth` dims the virtual LED, keeping the LDR operating in a gentler resistance transition zone for naturally smoothed contours at moderate settings.
- **Sonic Character:** Smooth, rounded, liquid optical pulse — noticeably warmer and less sterile than `VCA Trem` thanks to photocell lag, yet gentler and more even-tempered than `Optical Trem 2`.
- **When to Reach for It:** Classic pedalboard optical tremolo on clean or mildly driven amps when you want smooth, musical, effortless pulsing that stays tasteful across the entire `Depth` dial.

### 6. `Optical Trem 2` (ordinal 5)
- **Hardware Lineage:** Optical stompbox tremolo topologies in which the hardware Depth knob functions as a "mixer" potentiometer rather than dimming the LED (introduced alongside `Optical Trem 1` and `Neon Trem` in Axe-Fx III FW 23.00 / FM9 FW 6.00).
- **DSP / Circuit Behavior:** Drives the modeled LED/LDR photocell across its full nonlinear modulation swing while `Depth` adjusts the mixer ratio blending the modulated path. Because the LDR always crosses its steepest resistance knee regardless of `Depth`, the modulation envelope retains a sharper, heavier throb even at moderate `Depth` settings.
- **Sonic Character:** Bold, punchy, throbby, and distinctly choppier than `Optical Trem 1`, delivering unmistakable analog photocell snap and rhythmic weight.
- **When to Reach for It:** Spaghetti-western twang, surf rock, gritty rhythm pulsing, or any mix where `Optical Trem 1` feels too polite and you want a stronger, more percussive analog optical throb without switching to a harsh digital square wave.

### 7. `Neon Trem` (ordinal 6)
- **Hardware Lineage:** Classic mid-1960s Fender Blackface and Silverface "Fullerton" amplifier optical tremolo (`AB763` Deluxe Reverb, Twin Reverb, Super Reverb, Vibrolux Reverb), built around a high-voltage gas-discharge **neon bulb** illuminating an enclosed CdS LDR ("roach" optocoupler). Introduced in the Axe-Fx III FW 23.00 / FM9 FW 6.00 rewrite.
- **DSP / Circuit Behavior:** Models the distinct electro-optical physics of a neon lamp coupled to an LDR — specifically the neon bulb's ignition strike voltage and extinction hysteresis combined with the photocell's asymmetric attack/decay tail. Its internal LFO behavior is hard-coded/fixed to authentically match the vintage Blackface hardware oscillator rather than arbitrary geometric waveforms.
- **Sonic Character:** The quintessential Blackface Fender amp "vibrato" — unmistakable snappy asymmetrical rise, bouncy percussive peak, and slightly lingering soft trough that neither a geometric sine wave nor a standard LED photocell fully reproduces.
- **When to Reach for It:** Authentic 1960s Blackface Deluxe/Twin Reverb tremolo (ideally placed **after** Spring Reverb on the FM9 grid), surf, country noir, classic rock (*Gimme Shelter*), and iconic vintage studio clean tones.

---

## 3. Parameters

All **18** controllable FW 13.00 parameters from the authoritative hardware catalog:

### `TREMOLO_TYPE` — Label: `"Type"` (pid=0, enum, 7 options)
- **TECHNICAL:** Selects the active circuit/DSP modulation topology from seven models (`VCA Trem`, `Panner`, `Bias Trem`, `Harmonic Trem`, `Optical Trem 1`, `Optical Trem 2`, `Neon Trem`). Switching `Type` re-scopes which algorithm-specific parameters operate in the signal path (e.g., `Width`/`Center` for `Panner`, `Order`/`Xover` for `Harmonic Trem`, fixed vintage LFO contour for `Neon Trem`).
- **FUNCTIONAL:** Always select `Type` first before dialing depth, LFO shape, or crossover settings, as each topology defines the core envelope feel, harmonic character, and active controls.
- **INTERDEPENDENCIES:** Gates `Width` and `Center` (`Panner` only), gates `Order` and `Xover` (`Harmonic Trem` only), changes how `Depth` acts (`Optical Trem 1` LED drive vs. `Optical Trem 2` mixer pot vs. `Bias Trem` tube bias excursion), and fixes internal LFO response on `Neon Trem`.
- **ENUM VALUES:**
  - `VCA Trem` (ordinal 0):
    - *Technical:* Clean linear VCA amplitude multiplier driven directly by the chosen LFO waveform with zero modeled tube or photocell nonlinearity.
    - *Functional:* Pick for transparent volume pulsing, surgical square/saw/random slicers, and custom `ASTABLE` or `TRAPEZOID` rhythmic contours.
  - `Panner` (ordinal 1):
    - *Technical:* LFO-driven stereo balance/panning modulator centered at `Center` with `Width` (0–400 %) controlling excursion and psychoacoustic widening above 100 %.
    - *Functional:* Pick for stereo auto-panning, Rhodes-style spatial sway, and wrap-around ambient stereo movement on stereo rigs.
  - `Bias Trem` (ordinal 2):
    - *Technical:* Nonlinear power-tube grid-bias modulation model introducing soft compression, subtle crossover-style harmonic warmth at high depth, and touch-sensitive dynamics.
    - *Functional:* Pick for warm, swampy, organic Princeton-style amp pulsing that sits inside the tone rather than chopping sharply over it.
  - `Harmonic Trem` (ordinal 3):
    - *Technical:* Dual-band crossover network (`Xover`, `Order`) modulating complementary low-pass and high-pass bands 180° out of phase with subtle nonlinear tube warmth.
    - *Functional:* Pick for lush, chewy Brownface Fender / Flint-style swirl that blends tremolo and phaser/Uni-Vibe character while preserving perceived volume in a mix.
  - `Optical Trem 1` (ordinal 4):
    - *Technical:* Modeled LED-plus-LDR optical pedal tremolo where `Depth` scales LED brightness/current, softening the photocell curve at moderate depths.
    - *Functional:* Pick for smooth, rounded, even-paced optical pedalboard tremolo with gentle analog photocell inertia.
  - `Optical Trem 2` (ordinal 5):
    - *Technical:* Modeled LED-plus-LDR optical pedal tremolo where `Depth` acts as a mixer potentiometer over full-swing photocell attenuation, preserving steep LDR transitions.
    - *Functional:* Pick for punchier, choppier, heavier optical "throb" that cuts through a mix with more percussive bite than `Optical Trem 1`.
  - `Neon Trem` (ordinal 6):
    - *Technical:* Modeled Blackface/Fullerton Fender amp neon-bulb-plus-LDR ("roach") optical tremolo incorporating neon strike/extinction thresholds and a fixed hardware-authentic LFO contour.
    - *Functional:* Pick for authentic '60s Fender Deluxe/Twin Reverb tremolo with unmistakable asymmetrical snap and vintage liquid bounce.

### `TREMOLO_LFOTYPE` — Label: `"LFO Type"` (pid=1, enum, 10 options)
- **TECHNICAL:** Selects the modulation waveform generated by the block's internal Low-Frequency Oscillator from ten shapes: `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, and `ASTABLE`.
- **FUNCTIONAL:** Shapes the rhythmic envelope and attack/release feel of every pulse — from invisible sinusoidal breathing to hard staccato gating, reverse swells, stepped randomness, or analog multivibrator curves.
- **INTERDEPENDENCIES:** Directly determines whether `Duty` (standard shapeable waveforms) or `Beta` (`ASTABLE` only) shapes the waveform contour. On `Neon Trem`, the internal LFO contour is fixed to authentic neon-bulb hardware behavior so arbitrary waveform selection does not override its vintage optical profile. Pairs with `Startphase` and `Threshold` to control where in the chosen waveform triggered cycles begin.
- **ENUM VALUES:**
  - `SINE` (ordinal 0):
    - *Technical:* Pure smooth sinusoidal oscillation with continuous, inflection-free rounded peaks and troughs.
    - *Functional:* Default organic wave for classic amp tremolo, `Harmonic Trem` swirl, and velvety stereo `Panner` sweeps without abrupt edges.
  - `TRIANGLE` (ordinal 1):
    - *Technical:* Linear rising and falling ramps meeting at crisp peaks and troughs (skewable via `Duty`).
    - *Functional:* Smooth yet slightly more rhythmically defined than `SINE`; great for vintage pedal tremolo and even back-and-forth panning.
  - `SQUARE` (ordinal 2):
    - *Technical:* Binary two-state waveform switching rapidly between full peak and minimum trough, with pulse width controlled by `Duty`.
    - *Functional:* Essential for hard choppy stutters, helicopter effects, and tempo-locked rhythmic slicers (*Boulevard of Broken Dreams*, *How Soon Is Now?*).
  - `SAW UP` (ordinal 3):
    - *Technical:* Linear upward ramp from trough to peak followed by an abrupt vertical drop back to trough.
    - *Functional:* Creates hypnotic reverse-tape-like rhythmic volume swells that cut off sharply on the beat.
  - `SAW DOWN` (ordinal 4):
    - *Technical:* Instantaneous rise to peak amplitude followed by a linear downward decay ramp to the trough.
    - *Functional:* Produces percussive, plucked, synth-sequencer-like staccato pulses with crisp downbeat attacks and decaying tails.
  - `RANDOM` (ordinal 5):
    - *Technical:* Sample-and-hold stepped random generator outputting a new random modulation level at each LFO period.
    - *Functional:* Creates unpredictable, glitchy, experimental rhythmic modulation — especially musical when tempo-synced to `1/8` or `1/16` subdivisions on ambient chords or stereo panning.
  - `LOG` (ordinal 6):
    - *Technical:* Logarithmic-curvature wave that ascends quickly toward peak and dwells longer near maximum amplitude before dipping.
    - *Functional:* Feels buoyant, loud, and naturally weighted to human loudness perception — keeps guitar notes fuller across the cycle with brief, organic troughs.
  - `EXP` (ordinal 7):
    - *Technical:* Exponential-curvature wave that lingers near the trough and accelerates sharply up to peak before falling back.
    - *Functional:* Produces tight, punchy, staccato pulsing with wider quiet spaces between bright amplitude spikes — dramatic without the harsh clicks of `SQUARE`.
  - `TRAPEZOID` (ordinal 8):
    - *Technical:* Flat-topped and flat-bottomed waveform joined by sloped linear transitions, with plateau balance shaped by `Duty`.
    - *Functional:* Sits between `TRIANGLE` and `SQUARE`: delivers assertive, rhythmic square-like sustain and silence while softening the edge transitions to avoid harsh clicking.
  - `ASTABLE` (ordinal 9):
    - *Technical:* Modeled analog op-amp astable multivibrator relaxation oscillator (added in Axe-Fx III FW 12.00) whose exponential RC charge/discharge curvature is governed by `Beta` instead of `Duty`.
    - *Functional:* Delivers authentic vintage analog pedal oscillator character, morphing smoothly via `Beta` from triangle-like gentleness at low values to warped, punchy rectangular chop at high values.

### `TREMOLO_RATE` — Label: `"Rate"` (pid=2, cont `[0.2 .. 20 Hz]`, log taper)
- **TECHNICAL:** Sets the free-running LFO frequency in Hertz from `0.2 Hz` (one cycle every 5 seconds) to `20 Hz` (20 cycles per second), using a logarithmic taper for fine musical resolution across slow and medium speeds.
- **FUNCTIONAL:** Use `0.2–1.5 Hz` for slow, hypnotic ambient swells and wide stereo auto-panning; `2.5–6.5 Hz` for classic vintage Fender/Vox amp tremolo (blues, surf, Americana, noir); `7–12 Hz` for intense shimmer and choppy rhythm pulses; `13–20 Hz` for fast Leslie-adjacent flutter or pseudo-ring-modulator textures.
- **INTERDEPENDENCIES:** Overridden and locked whenever `Tempo` (`TREMOLO_TEMPO`) is set to any subdivision other than `NONE`. Frequently assigned to an Expression Pedal or Scene/Envelope modifier for dynamic speed swells.

### `TREMOLO_DEPTH` — Label: `"Depth"` (pid=3, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Controls modulation intensity from `0 %` (unmodulated pass-through) to `100 %` (maximum peak-to-trough attenuation or band-swing excursion) across all Tremolo subtypes. Topology-specific mapping: scales VCA gain range (`VCA Trem`), power-tube bias swing (`Bias Trem`), opposing band attenuation (`Harmonic Trem`), LED brightness (`Optical Trem 1`), photocell mixer blend (`Optical Trem 2`), and neon-bulb optocoupler intensity (`Neon Trem`).
- **FUNCTIONAL:** Dial `20–40 %` for subtle breathing shimmer; `50–75 %` for classic vintage amp throb; `85–100 %` for deep, dramatic surf/noir pulses, hard square-wave slicers, or full Brownface harmonic swirl.
- **INTERDEPENDENCIES:** Dynamically attenuated in real time when `Ducking` (`TREMOLO_DUCKING`) > 0 and input signal rises. High `Depth` lowers average RMS output loudness, typically requiring `+1.5 to +3.5 dB` makeup on `Level` (`TREMOLO_LEVEL`). Superseded by `Width` (`TREMOLO_WIDTH`) when `Type = Panner`.

### `TREMOLO_DUTY` — Label: `"Duty"` (pid=4, cont `[1 .. 99 %]`, linear taper)
- **TECHNICAL:** Adjusts the symmetry / pulse-width duty cycle of the LFO waveform from `1 %` to `99 %` (`50 %` = perfectly symmetrical half-cycles). On `SQUARE`, sets the ratio of on-time to off-time; on `TRIANGLE`, `TRAPEZOID`, `SINE`, and curved waves, skews rising versus falling half-cycle duration.
- **FUNCTIONAL:** Leave at `50 %` for classic balanced pulsing. On `SQUARE`, lowering `Duty` (`20–35 %`) creates tight, staccato rhythmic blips separated by long silences, whereas raising `Duty` (`65–85 %`) keeps the guitar mostly sustaining with brief rhythmic notches. On `TRIANGLE` or `TRAPEZOID`, asymmetric `Duty` produces lopsided, galloping pulses or pseudo-sawtooth swells.
- **INTERDEPENDENCIES:** Replaced by `Beta` (`TREMOLO_BETA`) whenever `LFO Type = ASTABLE`. Has no meaningful effect on `RANDOM` or on `Neon Trem`'s fixed vintage oscillator contour.

### `TREMOLO_TEMPO` — Label: `"Tempo"` (pid=5, enum, 79 options — parameter-level doc only)
- **TECHNICAL:** Locks the LFO cycle rate to the FM9's global/preset Tempo (internal BPM, Tap Tempo, or MIDI Clock) across 79 options: `NONE` (manual `Rate` in Hz), standard/triplet/dotted note values from `1/64 TRIP` through `4` bars (`1/64 TRIP`, `1/64`, `1/64 DOT`, `1/32 TRIP`, `1/32`, `1/32 DOT`, `1/16 TRIP`, `1/16`, `1/16 DOT`, `1/8 TRIP`, `1/8`, `1/8 DOT`, `1/4 TRIP`, `1/4`, `1/4 DOT`, `1/2 TRIP`, `1/2`, `1/2 DOT`, `1 TRIP`, `1`, `1 DOT`, `2`, `3`, `4`), tuplets (`4/3`, `5/4`), and fine 64th-note fractional ratios (`5/64` through `63/64`, including reduced labels like `10/64 (5/32)`, `20/64 (5/16)`, `40/64 (5/8)`).
- **FUNCTIONAL:** Leave at `NONE` for organic vintage amp tremolo that breathes independently of a click track. Choose `1/8`, `1/8 DOT`, `1/16`, or `1/4 TRIP` for tight tempo-locked choppers and indie grooves, or `1`, `2`, `4` for slow multi-bar stereo auto-panning sweeps.
- **INTERDEPENDENCIES:** Any value other than `NONE` overrides and locks `Rate` (`TREMOLO_RATE`). Combine with `Threshold` (`TREMOLO_THRESH`) and `Startphase` (`TREMOLO_STARTPHASE`) so tempo-synced subdivisions lock cleanly to your pick attack instead of drifting off-beat.

### `TREMOLO_LEVEL` — Label: `"Level"` (pid=7, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Master post-processing output level trim calibrated in decibels from `-80` to `+20 dB` (default `0.0 dB`), applied downstream of the modulation and stereo panning stage.
- **FUNCTIONAL:** Because full-range amplitude tremolo attenuates troughs without boosting peaks, engaging deep tremolo reduces perceived average loudness by roughly `1.5–4.0 dB`. Add `+1.5 to +3.5 dB` of `Level` makeup (more for deep `SQUARE` or `Optical Trem 2` chop, less for shallow `SINE` or `Harmonic Trem`) so engaged and bypassed scenes match seamlessly.
- **INTERDEPENDENCIES:** Operates after `Depth`, `Width`, and `Ducking`. Completely bypassed when `Bypass Mode = THRU`; completely muted when `Bypass Mode = MUTE`.

### `TREMOLO_PAN` — Label: `"Pan"` (pid=8, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Mix-page stereo output balance control (labeled `Pan` in the hardware catalog, corresponding to standard Fractal Balance) spanning `-100` (full left) through `0` (center, default) to `+100` (full right). Attenuates the opposite stereo channel as you turn away from center rather than acting as the Panner's LFO fulcrum.
- **FUNCTIONAL:** Leave centered at `0` for normal stereo and mono presets. Offset left or right only when trimming an asymmetric stereo chain or placing two parallel `Trem` blocks on opposite sides of the stereo panorama.
- **INTERDEPENDENCIES:** Distinct from `Center` (`TREMOLO_CENTER`), which shifts the modulation fulcrum inside `Panner` mode; `Pan` tilts the final stereo output stage after modulation. Disengaged on bypass in `THRU` mode; silenced in `MUTE` mode.

### `TREMOLO_BYPASSMODE` — Label: `"Bypass Mode"` (pid=9, enum, 2 options)
- **TECHNICAL:** Two-state bypass routing switch (`THRU` or `MUTE`). Because the Tremolo block is an inline modulation processor with no wet/dry `Mix` control and no time-based reverb/delay tails, spillover modes (`MUTE FX IN` / `MUTE FX OUT`) do not apply.
- **FUNCTIONAL:** Leave on `THRU` for standard series placement so bypassing restores unmodulated signal transparently. Switch to `MUTE` whenever the Tremolo occupies a parallel row alongside a dry shunt so bypassing silences that branch instead of leaking a duplicate dry path (+6 dB level jump).
- **INTERDEPENDENCIES:** Determines whether `Level` and `Pan` are bypassed transparently (`THRU`) or silenced (`MUTE`) when the block is bypassed.
- **ENUM VALUES:**
  - `THRU` (ordinal 0):
    - *Technical:* Connects input directly to output like a transparent grid shunt when bypassed, disengaging modulation, `Level`, and `Pan`.
    - *Functional:* Standard setting for serial grid routing (before or after Amp/Cab/Reverb); never use on a parallel wet branch alongside a dry row.
  - `MUTE` (ordinal 1):
    - *Technical:* Silences both Left and Right block outputs completely whenever the block is bypassed.
    - *Functional:* Mandatory for parallel routing (such as parallel dual-tremolo splits or wet/dry parallel chains) so bypassing kills that lane cleanly without dry doubling.

### `TREMOLO_PHASE` — Label: `"Phase"` (pid=11, cont `[0 .. 180 deg]`, linear taper)
- **TECHNICAL:** Sets the LFO phase difference between the Left and Right stereo channels from `0 deg` to `180 deg` (internally `0` to $\pi$ radians) on Tremolo subtypes.
- **FUNCTIONAL:** At `0 deg`, Left and Right channels pulse identically in lockstep — classic mono-compatible tremolo. Turning `Phase` toward `180 deg` puts Left and Right completely out of phase (Left peaks while Right dips), transforming *any* Tremolo type (`VCA Trem`, `Bias Trem`, `Harmonic Trem`, `Optical Trem 1/2`, `Neon Trem`) into a rich stereo ping-pong auto-panner while preserving that subtype's unique optical, bias, or harmonic tonal character! Intermediate angles (`45–120 deg`) yield lush, rolling stereo motion without stark hard-side ping-ponging.
- **INTERDEPENDENCIES:** Audible only in stereo monitoring chains; summing a `180 deg` stereo tremolo to mono cancels opposing Left/Right amplitude dips and leaves nearly flat volume. On `Harmonic Trem`, `Phase = 180 deg` produces extraordinary wide swirling as lows and highs trade sides across the stereo field. Superseded by `Width`/`Center` panning architecture when `Type = Panner`.

### `TREMOLO_WIDTH` — Label: `"Width"` (pid=12, cont `[0 .. 400 %]`, linear taper)
- **TECHNICAL:** Active on `Panner`; controls the stereo pan excursion from `0 %` (no motion, locked at `Center`) through `100 %` (full hard-left to hard-right standard stereo pan) up to `400 %`. Above `100 %`, Fractal's DSP engages psychoacoustic spatial processing (phase/cross-channel cues) to create the illusion of sound panning beyond the physical boundaries of the left and right speakers.
- **FUNCTIONAL:** Use `40–80 %` for subtle, musical stereo breathing that stays comfortable on headphones; `100 %` for classic Rhodes/studio full-stage auto-panning; `125–250 %` for cavernous ambient stereo width; and `300–400 %` for dramatic psychedelic wrap-around illusions.
- **INTERDEPENDENCIES:** Only active when `Type = Panner` (replaces `Depth` as the intensity control). Sweeps symmetrically around `Center` (`TREMOLO_CENTER`). Caution in mono: values above `100 %` rely on out-of-phase psychoacoustic cues that can sound thin or hollow if summed to mono at FOH.

### `TREMOLO_CENTER` — Label: `"Center"` (pid=13, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Active on `Panner` ("Pan Center"); offsets the apparent stereo center fulcrum around which the Panner LFO modulates, from `-100` (hard left) through `0` (dead center, default) to `+100` (hard right).
- **FUNCTIONAL:** Keep at `0` for symmetrical left-to-right panning across the full stereo field. Shift to `-40` or `+40` (paired with modest `Width`, e.g., `50–80 %`) to keep stereo movement localized on one side of a dual-guitar mix without crossing into the other player's space.
- **INTERDEPENDENCIES:** Only active when `Type = Panner`. Interacts directly with `Width` (`TREMOLO_WIDTH`) to determine left/right sweep boundaries. Distinct from final Mix-page `Pan` (`TREMOLO_PAN`), which scales overall block L/R output balance.

### `TREMOLO_STARTPHASE` — Label: `"Startphase"` (pid=15, cont `[0 .. 180 deg]`, linear taper)
- **TECHNICAL:** Sets the fixed LFO phase angle (`0 .. 180 deg` in the FW 13.00 hardware catalog, internally `0 .. π` radians) to which the tremolo oscillator resets upon block engagement or whenever input level triggers `Threshold` (`TREMOLO_THRESH`). *(Note: Legacy 2023 Blocks Guide text cites `0–360°`; see §6 Source Discrepancies.)*
- **FUNCTIONAL:** Solves the unpredictable entry of a free-running LFO when stepping on a heavy chopper or striking a downbeat chord. Adjust `Startphase` while strumming chords to choose whether each engaged/triggered cycle hits immediately at full peak volume (for crisp rhythmic impact) or enters inside a trough for a dramatic swell-in.
- **INTERDEPENDENCIES:** Active on Tremolo types; invoked on block bypass-to-engaged transitions and dynamically whenever input crosses upward past `Threshold` (`TREMOLO_THRESH`). Especially impactful with `SQUARE`, `SAW UP`, `SAW DOWN`, and `Tempo`-synced rhythmic slicers.

### `TREMOLO_ORDER` — Label: `"Order"` (pid=16, enum, 3 options)
- **TECHNICAL:** Active on `Harmonic Trem`; sets the crossover filter slope/order (`6 dB/oct` 1st-order, `12 dB/oct` 2nd-order, or `24 dB/oct` 4th-order) for the complementary low-pass and high-pass bands split at `Xover` (`TREMOLO_XOVER`).
- **FUNCTIONAL:** Controls the intensity and focus of the bass-versus-treble spectral alternation — ranging from subtle, vintage-authentic gentle band overlap to stark, dramatic modern multiband swirling.
- **INTERDEPENDENCIES:** Active exclusively when `Type = Harmonic Trem`. Directly coupled with `Xover` (`TREMOLO_XOVER`): steeper filter slopes make the exact `Xover` cutoff point far more prominent and phaser-like.
- **ENUM VALUES:**
  - `6 dB/oct` (ordinal 0):
    - *Technical:* Gentle 1st-order crossover slope replicating the passive RC high-pass/low-pass network of original 1960–1963 Fender Brownface amps, leaving broad spectral overlap across the crossover point.
    - *Functional:* Default vintage choice for warm, natural, deeply musical Brownface harmonic tremolo that blends smoothly into clean or driven tones.
  - `12 dB/oct` (ordinal 1):
    - *Technical:* 2nd-order crossover slope tightening band separation around `Xover` with less midrange overlap than `6 dB/oct`.
    - *Functional:* Choose when you want a slightly more pronounced, focused, Uni-Vibe-adjacent chewy swirl that stands out clearly in a band mix.
  - `24 dB/oct` (ordinal 2):
    - *Technical:* Steep 4th-order crossover slope sharply isolating the low and high bands on either side of `Xover`.
    - *Functional:* Choose for bold, modern, hyper-articulate multiband harmonic modulation with unmistakable alternating lows and highs.

### `TREMOLO_XOVER` — Label: `"Xover"` (pid=17, cont `[200 .. 2000 Hz]`, log taper)
- **TECHNICAL:** Active on `Harmonic Trem`; logarithmic crossover frequency control from `200 Hz` to `2000 Hz` defining the split point between the out-of-phase modulated low-pass and high-pass bands.
- **FUNCTIONAL:** Tuning `Xover` shifts the vocal pivot of the harmonic swirl: `250–450 Hz` separates deep bass fundamentals from midrange/treble (subtle bottom-end throb); `600–900 Hz` (around `700–800 Hz`) is the classic Brownface / Strymon Flint sweet spot balancing chewy warmth and glassy treble sparkle; `1100–2000 Hz` locks lows and midrange steady while shimmering only upper harmonics and pick attack.
- **INTERDEPENDENCIES:** Active exclusively when `Type = Harmonic Trem`. Works closely with `Order` (`TREMOLO_ORDER`) — raising `Order` to `12` or `24 dB/oct` makes `Xover` tuning dramatically more audible.

### `TREMOLO_THRESH` — Label: `"Threshold"` (pid=18, cont `[-60 .. 20 dB]`, linear taper)
- **TECHNICAL:** Sidechain input level trigger threshold ("Trigger Threshold") spanning `-60 dB` to `+20 dB`. At its minimum (`-60 dB` / free-running OFF behavior), the LFO ignores playing dynamics and runs continuously; set higher into the playing range, whenever the incoming audio signal rises above `Threshold`, the LFO resets to `Startphase` to sync with your attack.
- **FUNCTIONAL:** Keeps rhythmic tremolos and hard slicers tightly aligned to your strumming instead of landing awkwardly between beats. Set just above background hum/sustain decay (often `-40` to `-25 dB` pre-amp, or `-30` to `-10 dB` post-amp/cab) so distinct chord strikes re-trigger the cycle cleanly while ringing notes pulse smoothly without double-triggering.
- **INTERDEPENDENCIES:** Directly gates dynamic re-triggering of `Startphase` (`TREMOLO_STARTPHASE`). Optimal setting shifts significantly depending on grid placement (pre-Amp raw instrument level vs. post-Amp/Cab boosted level) and upstream compression. Pairs with `Tempo` sync so rhythmic chops stay locked to both BPM and downbeat attack.

### `TREMOLO_BETA` — Label: `"Beta"` (pid=20, cont `[0.1 .. 99.9 %]`, linear taper)
- **TECHNICAL:** "Astable Beta" waveform-shaping parameter (`0.1 .. 99.9 %`) active exclusively when `LFO Type = ASTABLE` (introduced in Axe-Fx III FW 12.00). Represents the hysteresis feedback fraction ($\beta = R_1 / (R_1 + R_2)$) of a modeled op-amp astable multivibrator relaxation oscillator, controlling how much of the RC exponential charging/discharging curve is traversed between comparator switching thresholds.
- **FUNCTIONAL:** Continuously morphs the `ASTABLE` LFO's analog feel: low values (`5–25 %`) traverse only the nearly linear start of the RC ramp, yielding a soft triangle-like wave; mid values (`40–65 %`) create organic, subtly curved analog pedal throb; high values (`75–99 %`) traverse deep exponential curvature toward a snappy, heavily squared-off rectangular pulse.
- **INTERDEPENDENCIES:** Exclusively active when `LFO Type = ASTABLE`, replacing `Duty` (`TREMOLO_DUTY`) as the waveform-contour control.

### `TREMOLO_DUCKING` — Label: `"Ducking"` (pid=21, cont `[0 .. 10]`, linear taper)
- **TECHNICAL:** Dynamic envelope-controlled modulation ducker (`0 .. 10`, unitless; introduced in Axe-Fx III FW 28.00 / FM9 FW 8.02+ and standard in FW 13.00). Tracks incoming audio amplitude and proportionally reduces active tremolo depth when playing level is high, releasing smoothly back to full `Depth` as notes sustain and decay. At `0`, ducking is off and modulation depth stays constant.
- **FUNCTIONAL:** Lets you play articulate, punchy rhythm passages or fast lead lines straight through a lush tremolo without the LFO chopping up your pick attack, then rewards held chords and soft dynamics with blooming modulation. Use `2.0–4.0` for subtle vintage power-tube touch sensitivity; `5.0–7.5` for clear lead phrasing that blooms on sustained tails; `8.5–10.0` for dramatic auto-blooming ambient pads.
- **INTERDEPENDENCIES:** Dynamically scales effective `Depth` (`TREMOLO_DEPTH`) inversely with input signal level. Enhances the natural self-ducking feel of `Bias Trem` and brings touch-responsive control to `VCA Trem`, `Optical Trem 1/2`, `Neon Trem`, and `Harmonic Trem`. Strongly influenced by upstream dynamics — placing a heavily squashed Compressor immediately before the Tremolo narrows pick-attack dynamic range and reduces `Ducking` responsiveness.

---

## 4. Interactions Summary

1. **`Tempo` overrides `Rate`:** Any `TREMOLO_TEMPO` choice other than `NONE` locks `TREMOLO_RATE` to the FM9's BPM and chosen rhythmic subdivision. Return `Tempo` to `NONE` to regain manual `0.2–20 Hz` control (or Expression Pedal speed sweeping).
2. **`Phase = 180 deg` turns any Tremolo into a Stereo Auto-Panner:** Raising `TREMOLO_PHASE` from `0 deg` to `180 deg` puts Left and Right LFO modulation out of phase, turning `VCA Trem`, `Bias Trem`, `Harmonic Trem`, `Optical Trem 1/2`, or `Neon Trem` into a stereo ping-pong panner with that subtype's signature optical/bias/harmonic voicing. Always verify mono compatibility (`180 deg` L/R tremolo cancels depth when summed to mono!).
3. **`Panner` swaps `Depth`/`Phase` for `Width`/`Center`:** Choosing `Type = Panner` engages `TREMOLO_WIDTH` (`0–400 %`, with psychoacoustic hyper-stereo widening above `100 %`) and `TREMOLO_CENTER` (`-100 .. +100` stereo fulcrum), distinct from the final output-stage balance control `TREMOLO_PAN`.
4. **`Harmonic Trem` gates `Xover` and `Order`:** `TREMOLO_XOVER` (`200–2000 Hz`) and `TREMOLO_ORDER` (`6 / 12 / 24 dB/oct`) operate exclusively on `Harmonic Trem`. Steeper slopes (`12` or `24 dB/oct`) make the exact `Xover` pivot frequency dramatically more pronounced.
5. **`ASTABLE` LFO swaps `Duty` for `Beta`:** Selecting `TREMOLO_LFOTYPE = ASTABLE` replaces `TREMOLO_DUTY` with `TREMOLO_BETA` (`0.1–99.9 %`), morphing the modeled op-amp relaxation oscillator from triangle-like smoothness (low `Beta`) to punchy square-like chop (high `Beta`). Conversely, `Neon Trem` fixes its internal LFO contour to authentic vintage neon-bulb hardware behavior.
6. **`Threshold` + `Startphase` locks modulation to your pick attack:** Raising `TREMOLO_THRESH` above its minimum free-running state resets the LFO to `TREMOLO_STARTPHASE` whenever your input crosses the threshold — essential for tempo-locked `SQUARE`/`SAW` slicers so chops hit squarely on the downbeat.
7. **`Ducking` scales `Depth` dynamically (and reacts to upstream gain/compression):** Raising `TREMOLO_DUCKING` (`0–10`) attenuates `Depth` during loud pick attacks and swells modulation back in on note decay. Heavy upstream compression flattens the dynamic range that `Ducking` tracks; light or post-tremolo compression preserves touch sensitivity.
8. **Signal-Chain Placement & Amp Block Bias Trem:**
   - **Post-Reverb (End of Chain):** Authentic vintage Fender Blackface/Brownface amp order — reverb tails pulse and chop alongside the dry guitar for dramatic surf, noir, and classic studio tones.
   - **Pre-Reverb (Between Cab and Reverb):** Modern ambient/pedalboard order — reverb trails wash smoothly over the tremolo troughs, softening sharp edges.
   - **Pre-Amp (Before Drive/Amp):** Causes amp overdrive to breathe dynamically from clean (trough) to saturated (peak), yielding chewy vintage pedal-into-cranked-amp feel.
   - **Amp Block `Bias Trem` vs. Tremolo Block `Bias Trem`:** The Amp block's built-in power-tube Bias Trem modulates the virtual power tubes directly inside the amp model (maximum organic power-amp sag interaction and zero extra block CPU), whereas the standalone Tremolo block's `Bias Trem` can be placed anywhere on the grid (including post-Cab/post-Reverb) and adds `Tempo` sync, 10 LFO shapes, stereo `Phase`, and adjustable `Ducking`.

---

## 5. Recipes

### Recipe 1: Authentic '65 Blackface Fender Amp Opto Tremolo (Post-Reverb)
- **Placement:** After Cab and **after** Spring Reverb block (matching classic AB763 Twin/Deluxe Reverb signal flow)
- **Settings:**
  - `Type = Neon Trem`
  - `Rate = 4.60 Hz`
  - `Tempo = NONE`
  - `Depth = 68 %`
  - `Phase = 0 deg`
  - `Ducking = 0`
  - `Level = +2.0 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
- **Why:** `Neon Trem` recreates the asymmetrical strike-voltage snap and LDR decay of a real Fullerton neon-bulb "roach" optocoupler, while placing the block *after* Spring Reverb makes the reverb drip pulse organically with the guitar and `+2.0 dB` `Level` recovers the RMS loudness lost in the troughs.

### Recipe 2: '61 Brownface / Flint-Style Lush Harmonic Tremolo
- **Placement:** After Cab, before Stereo Delay/Reverb (or post-Reverb for vintage amp authenticity)
- **Settings:**
  - `Type = Harmonic Trem`
  - `LFO Type = SINE`
  - `Rate = 3.80 Hz`
  - `Tempo = NONE`
  - `Depth = 78 %`
  - `Duty = 50 %`
  - `Xover = 750 Hz`
  - `Order = 6 dB/oct` *(raise to `12 dB/oct` for stronger Uni-Vibe chewiness)*
  - `Phase = 0 deg` *(or `180 deg` on stereo rigs for expansive L/R spectral swirl)*
  - `Ducking = 1.5`
  - `Level = +1.0 dB`
  - `Bypass Mode = THRU`
- **Why:** Splitting the spectrum at `750 Hz` with a vintage `6 dB/oct` slope lets lows and highs trade places smoothly around the guitar's vocal midrange like an early-1960s Brownface Fender amp, staying loud and chewy in a full band mix with minimal perceived volume drop.

### Recipe 3: Swampy Princeton Reverb Bias Tremolo
- **Placement:** Post-Cab, pre-Reverb (or post-Reverb for vintage amp vibe)
- **Settings:**
  - `Type = Bias Trem`
  - `LFO Type = TRIANGLE`
  - `Rate = 4.20 Hz`
  - `Tempo = NONE`
  - `Depth = 65 %`
  - `Duty = 50 %`
  - `Phase = 0 deg`
  - `Ducking = 3.5`
  - `Level = +1.8 dB`
  - `Bypass Mode = THRU`
- **Why:** `Bias Trem` delivers soft, slightly compressed power-tube warmth rather than sharp optical cutting, while `Ducking = 3.5` accentuates authentic self-ducking so hard blues strums punch forward clearly and sustained chords melt into deep, swampy throb.

### Recipe 4: Tempo-Synced Square-Wave Rhythmic Stutter / Slicer
- **Placement:** Post-Cab, **before** Reverb/Delay (for ambient wash over chops) or **after** Reverb (for stark *Boulevard of Broken Dreams* silence)
- **Settings:**
  - `Type = VCA Trem`
  - `LFO Type = SQUARE`
  - `Tempo = 1/16` *(or `1/8` at fast BPMs)*
  - `Depth = 100 %`
  - `Duty = 42 %`
  - `Phase = 0 deg`
  - `Threshold = -28.0 dB`
  - `Startphase = 0 deg`
  - `Ducking = 0`
  - `Level = +3.0 dB`
  - `Bypass Mode = THRU`
- **Why:** Clean `VCA Trem` with `100 %` `Depth` and a slightly narrowed `42 %` `SQUARE` duty cycle carves crisp, percussive 16th-note stutters, while `Threshold` + `Startphase` re-locks the LFO to your pick attack on every fresh downbeat so chords never get swallowed mid-chop.

### Recipe 5: Hyper-Wide Psychoacoustic Stereo Auto-Panner
- **Placement:** Post-Cab, feeding stereo Delay/Reverb or at the end of a stereo chain (stereo monitoring only)
- **Settings:**
  - `Type = Panner`
  - `LFO Type = SINE`
  - `Tempo = 1/2` *(or `Rate = 0.85 Hz` with `Tempo = NONE`)*
  - `Width = 160 %` *(pull back to `90–100 %` for mono-safer live FOH)*
  - `Center = 0`
  - `Duty = 50 %`
  - `Level = 0.0 dB`
  - `Pan = 0`
  - `Bypass Mode = THRU`
- **Why:** Pushing `Width` above `100 %` engages Fractal's psychoacoustic spatial widening so slow half-note sinusoidal sweeps float outside the physical left and right speakers, enveloping clean arpeggios and ambient chords without cutting overall volume.

### Recipe 6: Touch-Sensitive Dynamic Ducked Ambient Tremolo
- **Placement:** Post-Cab, **before** Stereo Reverb/Delay (avoid heavy compression directly upstream)
- **Settings:**
  - `Type = Optical Trem 1`
  - `LFO Type = SINE`
  - `Rate = 5.40 Hz`
  - `Tempo = NONE`
  - `Depth = 82 %`
  - `Duty = 50 %`
  - `Phase = 90 deg` *(for rolling stereo motion; use `0 deg` for mono)*
  - `Ducking = 6.5`
  - `Level = +1.5 dB`
  - `Bypass Mode = THRU`
- **Why:** High `Ducking` (`6.5`) pulls the deep `82 %` optical pulse back whenever you pick brisk melodies or accents, keeping phrasing crystal clear, then blooms smoothly into liquid, rolling `Optical Trem 1` modulation as chords sustain into the Reverb block.

### Recipe 7: Punchy Spaghetti-Western / Analog Pedal Astable Throb
- **Placement:** Post-Cab, after a bright Spring Reverb
- **Settings:**
  - `Type = Optical Trem 2` *(or `VCA Trem` for pure op-amp pedal clarity)*
  - `LFO Type = ASTABLE`
  - `Rate = 5.80 Hz`
  - `Tempo = NONE`
  - `Depth = 76 %`
  - `Beta = 72.0 %`
  - `Phase = 0 deg`
  - `Ducking = 0`
  - `Level = +2.5 dB`
  - `Bypass Mode = THRU`
- **Why:** Combining `Optical Trem 2`'s mixer-pot photocell throb with the `ASTABLE` op-amp multivibrator LFO pushed to `Beta = 72.0 %` yields an aggressive, curved-edge vintage stompbox pulse — far more percussive and swaggering than a sine wave without sounding clinically digital.

---

## 6. Source Discrepancies

The following concrete differences exist between the **June 2023 Fractal Audio Blocks Guide** (and older wiki pages) and the **authoritative FM9 FW 13.00 hardware catalog**:

1. **Subtype Overhaul & Renaming:** The 2023 Blocks Guide lists legacy `Tremolo` and a single `Optical Trem`. Following the Axe-Fx III FW 23.00 / FM9 FW 6.00 Tremolo rewrite (present in FW 13.00), standard `Tremolo` was renamed **`VCA Trem`**, and optical modeling expanded into three distinct models: **`Optical Trem 1`**, **`Optical Trem 2`**, and **`Neon Trem`** (total of 7 subtypes).
2. **`Ducking` (`TREMOLO_DUCKING`, `0 .. 10`) Addition:** Introduced in Axe-Fx III FW 28.00 / FM9 FW 8.02+ and standard in FW 13.00; absent from the June 2023 Blocks Guide.
3. **`Startphase` (`TREMOLO_STARTPHASE`) Range:** The June 2023 Blocks Guide describes Start Phase spanning `0–360°` (including the tip to start at `360` and work backward), whereas the binary-mined FM9 FW 13.00 hardware catalog emits **`0 .. 180 deg`** (`rawMin = 0.0`, `rawMax = π` rad, `scale = 180/π`). All recipes and ranges in this dossier adhere strictly to FW 13.00's `[0 .. 180 deg]` catalog bounds.
4. **Parameter Label Nomenclature:** Hardware catalog labels (`Xover`, `Order`, `Phase`, `Center`, `Startphase`, `Threshold`, `Beta`, `Pan`) correspond to Blocks Guide prose names (*Crossover Frequency*, *Crossover Slope*, *LFO Phase*, *Pan Center*, *Start Phase*, *Trigger Threshold*, *Astable Beta*, and *Balance*).
5. **Bypass Mode Options:** FW 13.00 exposes only **`THRU`** and **`MUTE`** on `TREMOLO_BYPASSMODE` (no `MUTE FX IN` / `MUTE FX OUT` and no wet/dry `Mix` control).

---

## 7. Sources

- **Tier 1 — Fractal Audio Wiki (Tremolo/Panner Block):** [https://wiki.fractalaudio.com/wiki/index.php?title=Tremolo/Panner_block](https://wiki.fractalaudio.com/wiki/index.php?title=Tremolo/Panner_block) — Block overview, Tremolo vs. Panner operation, LFO shapes, stereo phase, and placement notes.
- **Tier 1 — Fractal Audio Blocks Guide (Official Manual):** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Authoritative Tremolo/Panner parameter definitions (`Width > 100%` psychoacoustic widening, `Pan Center`, `LFO Phase`, `Start Phase`, `Trigger Threshold`, `Duty`, `Astable Beta`, `Harmonic Trem` crossover slope, `Bias Trem` crossover/self-ducking notes).
- **Tier 1 — Fractal Audio FM9 Owner's Manual:** [https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — FM9 grid routing, stereo/mono considerations, Tempo sync, and Mix/Bypass architecture.
- **Tier 1 — Fractal Audio Wiki (FM9 & Axe-Fx III Firmware Release Notes):** [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_FM9) and [https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_Axe-Fx_III](https://wiki.fractalaudio.com/wiki/index.php?title=Firmware_release_notes_Axe-Fx_III) — Firmware documentation for `ASTABLE` LFO / `Beta` (FW 12.00), `VCA Trem` rename and `Optical Trem 1` / `Optical Trem 2` / `Neon Trem` rewrite (Axe-Fx III FW 23.00 / FM9 FW 6.00), and Tremolo `Ducking` addition (Axe-Fx III FW 28.00 / FM9 FW 8.02+).
- **Tier 2 — Fractal Audio Forum (Expert & Community Technical Discussions):** [https://forum.fractalaudio.com/](https://forum.fractalaudio.com/) — Cliff Chase technical explanations of `Optical Trem 1` (LED-intensity Depth), `Optical Trem 2` (mixer-pot Depth), `Neon Trem` (Blackface neon-bulb/LDR fixed LFO), `Astable` multivibrator `Beta`, `Bias Trem` self-ducking and crossover distortion, and Leon Todd / Yek comparisons of Amp block `Bias Trem` vs. Tremolo block and pre- vs. post-Reverb placement.
- **Tier 3 — Analog Circuit Engineering References:** R.G. Keen / Valve Wizard / Rob Robinette Fender amp circuit analyses ([https://robrobinette.com/How_Fender_Tremolo_Works.htm](https://robrobinette.com/How_Fender_Tremolo_Works.htm)) — Circuit topology of Fender Brownface 6G-series 1st-order dual-band Harmonic Tremolo, Blackface AB763 neon-bulb/LDR optical tremolo, and Princeton AA1164/6G2 power-tube bias-vary tremolo.
