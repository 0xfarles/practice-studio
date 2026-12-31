# FM9 Block Dossier: Looper (`LOOPER`) — Firmware 13.00

- **Block Family:** `LOOPER` (`Looper`, Grid label `Lpr`, Max instances: `1`, No Channels / No X-Y switching, No Sub-types)
- **Firmware Reference:** FM9 Firmware `13.00` (authoritative catalog inventory: `22` controllable parameters excluding hidden/bypass/scene-ignore utilities)
- **Block Type:** Native stereo phrase looper (`120` seconds maximum full-speed stereo recording time; up to `240` seconds of half-speed playback) with single-level Undo/Redo, Overdub decay (`Dublevel`), playback-only Low/High Cut EQ, Threshold auto-start, Tempo Quantize, non-destructive Start/End Trim, seamless Crossfade, Reverse, Half Speed, One-Shot triggering, and three Bypass Modes (`THRU`, `MUTE FX OUT`, `MUTE OUT`)

---

## 1. Overview

The Fractal Audio FM9 **Looper** block (grid label `Lpr`, 1 instance per preset) is a full-fidelity **native stereo** real-time phrase recorder, overdub workstation, sound-design varispeed manipulator, and hands-free tone-dialing engine built directly into the FM9 grid. Unlike legacy Axe-Fx II / AX8 / FX8 generations that required choosing between mono, stereo, or undo-sacrificing memory modes, the FM9 Looper operates natively in stereo with built-in single-level Undo/Redo across up to **120 seconds (2 minutes)** of full-speed recording time (`LOOPER_MAXTIME` `[0.1 .. 120]` seconds; stretching up to **240 seconds** when played back at `Half = HALF`).

Because the Looper has **no channels** (no A/B/C/D switching), switching **Scenes** within a preset leaves your recorded loop playing uninterrupted — enabling seamless live performance where you record a clean rhythm bed in Scene 1, switch to a driven crunch harmony in Scene 2, and solo with a soaring lead tone and delay in Scene 3 without stopping the loop. (Changing **presets** clears the loop buffer unless both presets contain a matching Looper block configured for persistence; for live gigging, **Scenes** are always the canonical, gapless workflow.)

Where you place `Lpr` on the FM9 grid transforms its fundamental role:

1. **Pre-Amp Placement (directly after `Input 1`, before `Drive` / `Amp` / `Cab`):** Records your raw, unprocessed dry guitar signal. As the loop cycles continuously into the rest of the signal chain, you can put the guitar down and audition Amp models, Dyna-Cab mic positions, Drive pedals, Compressor thresholds, and EQ curves completely hands-free while hearing the exact transient and dynamic response of your playing through the rig — the single most productive tone-dialing workflow in the Fractal ecosystem (widely championed by Leon Todd and Cooper Carter).
2. **Post-Everything Placement (after `Amp`, `Cab`, `Delay`, and `Reverb`, just before `Output 1`):** Captures your fully processed stereo tone — locking in amp voicings, stereo delays, and reverb tails so you can switch Scenes to a completely different amp channel or effect chain and jam over the recorded backing track without altering what is already in the loop.
3. **Mid-Chain Placement (post-`Cab`, before `Reverb` / `Plex Delay`):** Ideal for ambient textures, Half-Speed/Reverse pads, and Frippertronics washes where you want the manipulated loop output to bloom smoothly inside a downstream stereo reverb or shimmer cloud.
4. **Parallel Wet-Only Placement:** Routing `Lpr` on a parallel row with `Drylevel = -60.0 dB` (Kill Dry) and `Bypass Mode = MUTE OUT` isolates the loop output so you can send it through dedicated parallel EQ, panning, compression, or secondary outputs without coloring your live dry guitar.

On FM9 hardware, dedicated footswitch access is built directly into **Layout 5 (Looper)** (with color-coded LED rings for Record, Play, Once, Dub, Undo/Erase, Reverse, and Half Speed). For maximum live rhythmic precision, assign Looper transport functions to a footswitch's **Tap** action with **no Hold function**, so commands trigger instantaneously on switch downstroke rather than release. Every transport command can also be mapped to custom MIDI CCs under `Setup > MIDI/Remote > Looper` (including MIDI Learn) or operated with waveform trim handles directly inside **FM9-Edit**.

---

## 2. Sub-types

Not applicable — the FM9 `LOOPER` block has **no sub-types** (`0` models) and **no channels**. All operating behaviors (stereo capture, playback speed, direction, quantization, threshold arming, crossfading, overdub decay, and post-record transitions) are configured through the 22 parameters below.

---

## 3. Parameters

All **22** controllable FW 13.00 parameters from the authoritative hardware catalog:

### `LOOPER_PLAYLEVEL` — Label: `"Playlevel"` (pid=0, cont `[-60 .. 0 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB playback output gain trim spanning `-60 dB` (effectively muted / silent) to `0 dB` (unity gain relative to recorded input amplitude), applied exclusively to the recorded stereo loop audio downstream of the buffer and upstream of the final block sum. Does not alter recording input level or live dry pass-through.
- **FUNCTIONAL:** Set to `0.0 dB` for **pre-Amp re-amping and tone dialing** so the looped raw guitar hits downstream Drive and Amp blocks at the exact same gain/headroom as your live guitar. For **post-everything backing jam loops**, pull down to `-3.0` to `-6.0 dB` so your live lead guitar sits naturally on top of the progression without boosting your lead scene's master level. Attaching an Expression Pedal or Scene Controller modifier to `Playlevel` unlocks smooth live loop fade-ins, fade-outs, and dynamic backing swells during vocals or solos.
- **INTERDEPENDENCIES:** Independent of `Drylevel` (`LOOPER_DRYLEVEL`), which controls live pass-through, and distinct from `Dublevel` (`LOOPER_DUBLEVEL`), which controls per-pass decay of existing layers during overdubbing. Works alongside `Low Cut` (`LOOPER_LOWCUT`), `High Cut` (`LOOPER_HICUT`), and `Pan` (`LOOPER_PAN`) to separate loop playback from live playing. Silenced on bypass in all three bypass modes (`THRU`, `MUTE FX OUT`, `MUTE OUT`).

### `LOOPER_DUBLEVEL` — Label: `"Dublevel"` (pid=1, cont `[-60 .. 0 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB overdub feedback / loop-decay attenuator spanning `-60 dB` to `0 dB` (default `0.0 dB`), applied to **existing** audio already stored in the stereo loop buffer on each cycle while overdubbing (`LOOPER_DUB`) is active. Mathematically analogous to a tape-delay feedback control: at `0.0 dB`, prior passes are retained at 100 % amplitude (`0 dB` loss per cycle); at `-3.0 dB`, prior layers lose `3 dB` every time the loop wraps around while overdub is engaged; at `-60.0 dB`, prior contents are effectively wiped after a single overdub pass.
- **FUNCTIONAL:** Keep at `0.0 dB` for traditional multi-layer arrangement looping (rhythm chords + bassline + harmony + percussion) where every stacked part must remain at full, permanent volume. Lower to `-2.0` to `-6.0 dB` for **Frippertronics** (Robert Fripp-style decaying sound-on-sound ambient washes) and evolving drone pads — older swells and arpeggios naturally recede into a misty backdrop each pass while fresh lines emerge clearly in front, preventing harmonic clutter and digital headroom buildup during long improvisations. Values from `-9.0` to `-18.0 dB` create short, fast-fading tape-loop echo memories that refresh within 2–3 cycles.
- **INTERDEPENDENCIES:** Active **only** while overdubbing (`LOOPER_DUB` engaged, or immediately following initial recording when `Recordmode = OVERDUB`). During normal `Play` (`LOOPER_PLAY`), existing loop layers cycle indefinitely with zero decay regardless of `Dublevel`. Combine with `Recordmode = OVERDUB` and a fixed `Maxtime` (e.g., `8.0–16.0` s) for effortless, continuous Frippertronics rigs. `Undo` (`LOOPER_UNDO`) restores the pre-overdub buffer state if an overdub pass decays too far or introduces an error.

### `LOOPER_PAN` — Label: `"Pan"` (pid=2, cont `[-100 .. 100]`, linear taper)
- **TECHNICAL:** Unitless stereo output balance control spanning `-100` (hard left) through `0` (center, default) to `+100` (hard right), adjusting the left/right stereo balance of the recorded loop playback output stage.
- **FUNCTIONAL:** Leave centered at `0` for mono rigs, standard balanced stereo jams, and especially **pre-Amp placement** (where panning off-center before a mono-input Amp block can reduce level or lose one channel depending on the Amp's `Input Select`). On **stereo post-Cab rigs**, offsetting `Pan` modestly (`-20` to `-40` left, or `+20` to `+40` right) seats a rhythm backing loop slightly off-center in the stereo image so your center-panned live lead tone (or stereo delay/reverb) enjoys studio-grade separation without cutting loop volume.
- **INTERDEPENDENCIES:** Requires stereo downstream routing and stereo monitoring (dual FRFR, studio monitors, headphones, or stereo FOH) to preserve left/right placement; collapses if summed to mono downstream. Applies to the loop playback path alongside `Playlevel`, `Low Cut`, and `High Cut`. Bypassed in `THRU` mode and muted in `MUTE FX OUT` / `MUTE OUT` modes.

### `LOOPER_BYPASSMODE` — Label: `"Bypass Mode"` (pid=3, enum, 3 options)
- **TECHNICAL:** Three-state bypass routing selector (`THRU`, `MUTE FX OUT`, `MUTE OUT`) defining how the block routes the dry input signal and loop playback output whenever the Looper block itself is bypassed (via Scene bypass state, FC switch, MIDI, or front-panel Bypass).
- **FUNCTIONAL:** Choose according to grid topology: use `THRU` (or `MUTE FX OUT` if you want dry continuity with instant wet-output muting) for **serial** placements, and **always** use `MUTE OUT` for **parallel** wet-only rows so bypassing the Looper never leaks a duplicate dry path into your mix.
- **INTERDEPENDENCIES:** Directly paired with `Drylevel` (`LOOPER_DRYLEVEL`) in parallel topologies (`Drylevel = -60.0 dB` + `Bypass Mode = MUTE OUT`). Note that bypassing the block silences loop playback at the block output, distinct from pressing `Stop` (`LOOPER_STOP`), which halts transport while keeping the block engaged.
- **ENUM VALUES:**
  - `THRU` (ordinal 0):
    - *Technical:* Connects block inputs directly to block outputs like a transparent grid shunt when bypassed, disengaging loop playback output, `Drylevel`, `Playlevel`, `Pan`, `Low Cut`, and `High Cut`.
    - *Functional:* Default and safest choice for standard **serial** placement (both pre-Amp tone-dialing and post-Cab serial chains), guaranteeing completely transparent unity-gain dry pass-through when bypassed. Never use on a parallel row alongside a dry shunt (causes dry doubling / `+6 dB` jump).
  - `MUTE FX OUT` (ordinal 1):
    - *Technical:* Immediately mutes the loop playback (wet) output upon bypass while allowing the direct dry signal to continue passing straight through the block unobstructed.
    - *Functional:* Useful in **serial** chains when you want Scene-based or switch-based block bypass to instantly silence a running loop while maintaining uninterrupted dry signal flow. Avoid on parallel wet-only branches because dry audio continues passing through the bypassed row.
  - `MUTE OUT` (ordinal 2):
    - *Technical:* Immediately silences both Left and Right block outputs completely — killing both loop playback and dry pass-through — whenever the block is bypassed.
    - *Functional:* Mandatory for **parallel** routing (paired with `Drylevel = -60.0 dB`) where the Looper occupies a dedicated parallel lane (for instance, feeding separate loop EQ/reverb or an auxiliary output). Bypassing removes the parallel lane cleanly with zero dry leakage or level jump.

### `LOOPER_LOWCUT` — Label: `"Low Cut"` (pid=5, cont `[20 .. 2000 Hz]`, log taper)
- **TECHNICAL:** Gentle playback-only high-pass filter spanning `20 Hz` (effectively flat across the full audio spectrum, default) to `2000 Hz` on a logarithmic frequency taper, positioned at the looper **playback output** stage. Critically, per the Fractal Audio Blocks Guide, `Low Cut` filters **playback audio only** — it does not color audio being recorded into the stereo buffer and does not filter the live dry pass-through signal.
- **FUNCTIONAL:** Keep at `20 Hz` when using the Looper **pre-Amp** for re-amping or tone dialing so the Amp block receives the exact uncolored pickup low end. On **post-everything backing loops**, dial up to `100–200 Hz` to carve away palm-mute thump, bass build-up from stacked chords, and low-mid mud so your live lead guitar retains full chest and weight in front of the loop. Push to `350–750 Hz` (paired with aggressive `High Cut`) for unmistakable lo-fi "AM radio" / megaphone intro loops that explode into full-bandwidth tone when the band or live guitar kicks in.
- **INTERDEPENDENCIES:** Pairs directly with `High Cut` (`LOOPER_HICUT`) and `Playlevel` (`LOOPER_PLAYLEVEL`) to carve a recessed frequency pocket for backing loops without touching live dry tone. Because it sits post-buffer (outside the overdub write path), adjusting `Low Cut` is completely non-destructive and never causes cumulative bass loss across repeated overdubs. Especially useful around `120–220 Hz` when `Half = HALF` drops guitar chords an octave down into bass territory.

### `LOOPER_HICUT` — Label: `"High Cut"` (pid=6, cont `[200 .. 20000 Hz]`, log taper)
- **TECHNICAL:** Gentle playback-only low-pass filter spanning `200 Hz` to `20000 Hz` (wide open / flat default) on a logarithmic frequency taper, situated at the looper **playback output** stage. Like `Low Cut`, `High Cut` affects **loop playback only**, leaving both the recorded buffer audio and live dry pass-through completely unfiltered.
- **FUNCTIONAL:** Leave wide open at `20000 Hz` for **pre-Amp** tone-dialing loops so downstream Drive and Amp models react authentically to raw pick attack and string brilliance. For **post-everything backing jam tracks**, roll down to `3500–5500 Hz` — rolling off upper-presence fizz pushes the looped rhythm guitar gently behind the speakers psychoacoustically, allowing your live lead pick transient and air to soar effortlessly on top even at similar volume. Dial down to `1500–2800 Hz` for warm, smoky vintage tape-loop beds, dark ambient pads, or muted lo-fi textures.
- **INTERDEPENDENCIES:** Works in tandem with `Low Cut` (`LOOPER_LOWCUT`) for bandpass EQ pocketing and with `Playlevel` for foreground/background depth. Particularly helpful when playing a loop recorded at `Half = HALF` back at `Half = FULL` (the double-speed octave-up trick), where `High Cut` at `4000–6000 Hz` smoothly tames icy high-frequency string brightness.

### `LOOPER_REVERSE` — Label: `"Reverse"` (pid=7, numeric_enum `[0 .. 1]`)
- **TECHNICAL:** Binary playback-direction toggle exposed in the FW 13.00 catalog as a `numeric_enum` (`0` = Off / standard forward playback from `Start Trim` toward `End Trim`; `1` = On / reversed playback reading the stereo buffer backward from `End Trim` toward `Start Trim`). Toggleable from the Looper Control page, FM9-Edit, FM9 Looper Layout 5, or an assignable MIDI CC (`Setup > MIDI/Remote > Looper`).
- **FUNCTIONAL:** Flipping to `1` instantly inverts the loop envelope — sharp guitar pick attacks become hypnotic crescendoing reverse-tape swells (*Are You Experienced?*, *Tomorrow Never Knows*, modern shoegaze/ambient pads). For deep creative layering, record a normal forward progression (`Reverse = 0`), toggle `Reverse = 1`, overdub melodic lines or chords while reversed, and switch back to `Reverse = 0` — your original bed plays forward while the overdubbed layer blooms backward seamlessly beneath it!
- **INTERDEPENDENCIES:** Combines powerfully with `Half = HALF` (`LOOPER_HALF`) for haunting, slow-motion octave-down backward textures, and with `Xfade = ON` (`LOOPER_XFADE`) to smooth seam discontinuities that reverse playback can expose. Reverses direction between the active `Start Trim` and `End Trim` markers without altering or erasing stored audio.

### `LOOPER_RECORD` — Label: `"Record"` (pid=8, cont `[0 .. 0]`, linear taper)
- **TECHNICAL:** Momentary/state transport command trigger (emitted as `cont [0 .. 0]` in the FW 13.00 hardware catalog because it triggers an operational transport state rather than storing a continuous value). Accessible via the FM9 front panel, FM9-Edit, FM9 onboard Looper Layout 5, FC-6/FC-12 switches, and assignable MIDI CC (`Setup > MIDI/Remote > Looper`). When stopped, pressing `Record` clears any previous loop buffer and starts recording a new stereo loop (or arms blinking Threshold wait if `Threshold > -80 dB`). Pressing `Record` a second time closes the loop length and transitions immediately to the state selected by `Recordmode` (`OVERDUB`, `PLAY`, or `STOP`).
- **FUNCTIONAL:** Primary entry trigger for all looping workflows. On FM9 footswitches, **always** assign `Record` to a switch's **Tap** function with **no Hold function** assigned on that same switch — having a Hold function forces the switch to wait for release before firing, introducing fatal 100–200 ms rhythmic lag on Beat 1.
- **INTERDEPENDENCIES:** Governed directly by `Threshold` (`LOOPER_THRESH`: `> -80 dB` defers record start until signal crosses threshold), `Quantize` (`LOOPER_QUANTIZE`: `ON` snaps loop length to whole beats of global Tempo), `Maxtime` (`LOOPER_MAXTIME`: automatically terminates recording at the set duration), and `Recordmode` (`LOOPER_RECORDMODE`: determines whether the 2nd press or hitting `Maxtime` enters `OVERDUB`, `PLAY`, or `STOP`). Pressing `Play` while recording overrides `Recordmode` and goes straight into clean playback.

### `LOOPER_PLAY` — Label: `"Play"` (pid=9, cont `[0 .. 0]`, linear taper)
- **TECHNICAL:** Transport command trigger (`cont [0 .. 0]` action control) that starts continuous cyclical stereo playback of the loop buffer between `Start Trim` and `End Trim`, or cleanly closes active `Record` or `Dub` directly into playback without recording additional audio. Accessible via front panel, FM9-Edit, Looper Layout 5, FC controllers, and MIDI CC.
- **FUNCTIONAL:** Use `Play` to re-enter a stopped backing loop squarely on a downbeat, or stomp `Play` directly to close a fresh recording or overdub layer straight into clean playback (handy when `Recordmode = OVERDUB` for ambient work but you want a clean immediate stop-overdub exit on a particular song). On default FM9/FC Looper layouts, `Play` toggles between playing and stopped states seamlessly.
- **INTERDEPENDENCIES:** Output level, stereo balance, filtering, speed, direction, seam smoothing, and slice window during playback are governed dynamically by `Playlevel`, `Pan`, `Low Cut`, `High Cut`, `Half`, `Reverse`, `Xfade`, `Start Trim`, and `End Trim`. Pressing `Play` cancels a queued one-shot stop from `Once` and keeps the loop cycling continuously.

### `LOOPER_UNDO` — Label: `"Undo"` (pid=10, cont `[0 .. 0]`, linear taper)
- **TECHNICAL:** Transport command trigger (`cont [0 .. 0]` action control) providing **single-level Undo/Redo** while playing and **full memory Erase** when stopped (on the FM9 hardware Control screen, the `Undo` button dynamically changes label to `Erase` whenever playback is stopped). Accessible via front panel, FM9-Edit, Looper Layout 5, FC switches, and MIDI CC.
- **FUNCTIONAL:** During active playback, a single press of `Undo` immediately removes the most recently overdubbed layer — rescuing live mistakes cleanly without breaking the groove. Pressing `Undo` a second time during playback **redoes** (restores) that exact layer, allowing you to use an overdubbed harmony, percussion track, or lead motif as a toggleable chorus/verse arrangement switch! When the loop is **stopped**, triggering `Undo` (or `Erase` on the FC/front panel) clears the stereo buffer completely.
- **INTERDEPENDENCIES:** Single-level undo buffer means engaging a subsequent `Dub` pass commits the previously undoable pass permanently into the base layer so `Undo` now tracks the newest pass. Natively supported in stereo on the FM9 without reducing the `120` s `Maxtime` cap.

### `LOOPER_ONCE` — Label: `"Once"` (pid=11, cont `[0 .. 0]`, linear taper)
- **TECHNICAL:** One-shot playback transport command trigger (`cont [0 .. 0]` action control) with three context-sensitive behaviors: (1) while **stopped**, triggers playback from `Start Trim` through `End Trim` exactly once and stops automatically; (2) while **playing continuously**, arms auto-stop at the end of the current loop cycle; (3) if triggered again **mid-playback** during a one-shot pass, instantaneously re-triggers from `Start Trim` like a hardware phrase sampler.
- **FUNCTIONAL:** Essential live performance weapon! Tap `Once` anywhere during the final bar of a chorus so your backing loop lands squarely on the next downbeat and drops out cleanly without requiring millisecond foot-timing on `Stop`. While stopped, hit `Once` to drop a pre-recorded intro riff, ambient swell, or bridge motif cleanly on cue — or tap `Once` rhythmically mid-phrase to stutter-trigger a guitar chop like an MPC/DJ sampler!
- **INTERDEPENDENCIES:** Obeys `Start Trim`, `End Trim`, `Reverse`, `Half`, `Xfade`, and `Playlevel`. Pressing `Play` during a queued one-shot pass resumes continuous looping; pressing `Stop` halts playback immediately without waiting for `End Trim`.

### `LOOPER_DUB` — Label: `"Dub"` (pid=12, cont `[0 .. 0]`, linear taper)
- **TECHNICAL:** Transport command trigger (`cont [0 .. 0]` action control) that toggles sound-on-sound overdub recording onto the existing stereo loop buffer without changing the established loop length. Incoming stereo audio is summed onto the existing buffer (whose prior contents scale per cycle by `Dublevel`).
- **FUNCTIONAL:** Layer rhythmic guitar parts, octave-down basslines, harmonies, percussive muted scratches, and cascading ambient swells directly on top of your foundational take. Press `Dub` again (or `Play`) to punch out cleanly into playback; press `Undo` anytime during playback to drop or recall the latest overdubbed layer.
- **INTERDEPENDENCIES:** Directly shaped by `Dublevel` (`LOOPER_DUBLEVEL`: `0.0 dB` for permanent additive stacking; `< 0.0 dB` for decaying Frippertronics washes). Automatically entered upon loop close when `Recordmode = OVERDUB`. Can be combined dynamically with `Reverse = 1` or `Half = HALF` to print backward or half/double-speed layers directly into the same loop alongside standard-speed takes.

### `LOOPER_DRYLEVEL` — Label: `"Drylevel"` (pid=13, cont `[-60 .. 0 dB]`, linear taper)
- **TECHNICAL:** Linear-in-dB gain control spanning `-60 dB` (effectively muted / "Kill Dry" / Off) to `0 dB` (unity gain, default), setting the volume of the live, direct unprocessed input signal passing straight through the Looper block in parallel with the loop playback path.
- **FUNCTIONAL:** Keep at `0.0 dB` for all standard **serial** placements so your live playing passes through at full unity loudness while recording, overdubbing, and soloing over loops. Set to **`-60.0 dB` (Off / Kill Dry)** whenever routing the Looper on a **parallel** grid branch (such as feeding a parallel loop EQ/reverb or dedicated secondary output) so the main dry row is not doubled (`+6 dB` boost and comb filtering). Also handy at `-60.0 dB` during pre-Amp hands-free tone dialing if your resting guitar's single-coil hum is audible over the recorded test riff.
- **INTERDEPENDENCIES:** Must be paired with `Bypass Mode = MUTE OUT` (`LOOPER_BYPASSMODE`) whenever used at `-60.0 dB` on a parallel branch so bypassing the block never re-introduces a duplicate dry signal. Completely unaffected by `Playlevel`, `Dublevel`, `Low Cut`, `High Cut`, `Pan`, `Reverse`, or `Half` (which affect only the loop playback stream).

### `LOOPER_STOP` — Label: `"Stop"` (pid=14, cont `[0 .. 0]`, linear taper)
- **TECHNICAL:** Transport command trigger (`cont [0 .. 0]` action control) that immediately halts active recording, overdubbing, or playback while preserving the recorded stereo loop audio intact in memory.
- **FUNCTIONAL:** Use for abrupt rhythmic stops, dead-silent song breaks, or pausing a tone-dialing test riff without erasing it so you can resume immediately with `Play` or trigger a single pass with `Once`.
- **INTERDEPENDENCIES:** Entered automatically when initial recording closes (2nd press of `Record` or hitting `Maxtime`) if `Recordmode = STOP`. Placing the looper in Stopped state switches `Undo` (`LOOPER_UNDO`) into full-buffer `Erase` behavior on hardware controls.

### `LOOPER_THRESH` — Label: `"Threshold"` (pid=15, cont `[-80 .. 20 dB]`, linear taper)
- **TECHNICAL:** Input-triggered auto-record threshold spanning `-80 dB` to `+20 dB` (covering deep system noise floor through internal DSP positive-dB headroom), paired with a live input-level meter on the Looper Config page. At minimum (`-80 dB`, default), threshold arming is **off/disabled** and pressing `Record` captures immediately. At any setting above `-80 dB`, pressing `Record` places the looper in an armed wait state (blinking Record icon) and begins recording with sample-accurate precision the instant incoming audio amplitude exceeds the threshold.
- **FUNCTIONAL:** Eliminates dead-air gaps and awkward foot-vs-pick downbeat coordination. Leave at `-80.0 dB` when you want immediate footswitch capture (e.g., recording silence before a pickup note or slow volume-pedal swells). For **pre-Amp raw guitar** loops, set around **`-45.0` to `-35.0 dB`** (comfortably above pickup hum, well below pick transient); for **post-Amp/Cab** placement where signal levels sit much higher, set around **`-30.0` to `-18.0 dB`**, verifying visually against the Config-page input meter so resting noise never false-triggers recording while a firm downbeat chord always fires cleanly.
- **INTERDEPENDENCIES:** Highly sensitive to **grid placement** (pre-Amp dry guitar sits ~15–25 dB lower than post-Amp/Cab line level, requiring re-calibration whenever moving the block) and to upstream **Input Gate** settings. Pairs seamlessly with `Quantize = ON` (sample-accurate Beat 1 start + beat-locked end) and with a short `Maxtime` + `Recordmode = PLAY` or `OVERDUB` for 100 % hands-free start-and-stop looping!

### `LOOPER_START_TRIM` — Label: `"Start Trim"` (pid=16, cont `[0 .. 99 %]`, linear taper)
- **TECHNICAL:** Non-destructive loop playback start-boundary locator spanning `0 %` (original beginning of the recorded stereo buffer, default) to `99 %` of total recorded loop length, controlled visually on the Looper Control waveform display via FM9 front-panel Knob A or FM9-Edit.
- **FUNCTIONAL:** Tightens loose manual recordings after the fact by shaving off initial dead air, stray pick scrapes, or early footswitch stomps without re-recording the take. Beyond cleanup, `Start Trim` doubles as a creative micro-looping / remix engine: pull `Start Trim` forward into the middle of an 8-bar progression (e.g., `50 %`) to loop only the second half for focused solo practice, or pinch `Start Trim` and `End Trim` within `1–5 %` of each other to extract rhythmic glitch stutters or hypnotic sustained harmonic drones — and because trimming is non-destructive, returning to `0 %` recovers the full original take intact.
- **INTERDEPENDENCIES:** Bounded strictly below `End Trim` (`LOOPER_END_TRIM`, `0 .. 100 %`) to preserve a valid playback window. Trimming directly into sustaining audio almost always creates waveform-level step discontinuities at the wrap seam; keep `Xfade = ON` (`LOOPER_XFADE`) whenever `Start Trim > 0 %` to eliminate clicking. Governs the active playback slice for `Play`, `Once`, `Reverse`, `Half`, and subsequent `Dub` layers.

### `LOOPER_END_TRIM` — Label: `"End Trim"` (pid=17, cont `[0 .. 100 %]`, linear taper)
- **TECHNICAL:** Non-destructive loop playback end-boundary locator spanning `0 %` to `100 %` (original end of the recorded stereo buffer, default), adjusted visually alongside `Start Trim` on the Looper Control waveform screen (FM9 front-panel Knob E and FM9-Edit).
- **FUNCTIONAL:** Cuts away late foot-stomp tails or sloppy bar-end decay so the loop wraps cleanly onto Beat 1 with airtight groove. Creatively, pull `End Trim` back to `50 %` or `25 %` to loop just the first 2 bars of a longer recorded progression, or collapse it tightly toward `Start Trim` for granular stutter textures without destroying the underlying recording.
- **INTERDEPENDENCIES:** Paired with `Start Trim` (`LOOPER_START_TRIM`, `0 .. 99 %`); effective loop duration equals `(End Trim - Start Trim) %` of the recorded buffer (doubled when `Half = HALF`). Always keep `Xfade = ON` (`LOOPER_XFADE`) when trimming inside sustaining chords or reverb tails to suppress loop-seam pops.

### `LOOPER_QUANTIZE` — Label: `"Quantize"` (pid=18, enum, 2 options)
- **TECHNICAL:** Two-state beat-quantization switch (`OFF` or `ON`) that locks recorded loop duration to an exact whole number of quarter-note beats derived from the FM9's active preset/global **Tempo** (internal BPM, Tap Tempo, or incoming external MIDI Clock).
- **FUNCTIONAL:** Keep `OFF` for freeform ambient washes, rubato acoustic loops, spontaneous solo practice, and pre-Amp tone-dialing phrases not played to a click. Engage `ON` whenever performing to the FM9 Metronome, tempo-synced Delay/Tremolo/MultiTap blocks, DAW backing tracks, or an external MIDI-clocked drum machine so tiny human footswitch inaccuracies never accumulate into rhythmic drift over long songs.
- **INTERDEPENDENCIES:** Directly tied to the FM9 system **Tempo** (and MIDI Clock sync when active). Combines powerfully with `Threshold > -80 dB` (`LOOPER_THRESH`) so Beat 1 starts on your exact string transient and the loop end rounds cleanly onto the exact beat grid, keeping synced Delay repeats and Tremolo pulses permanently aligned across dozens of loop cycles.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Captures the exact raw sample count between recording start and close with zero beat-grid rounding.
    - *Functional:* Pick for un-metered jamming, freeform ambient drones, rubato phrasing, and quick pre-Amp tone-dialing loops where snapping to preset BPM would cut or pad the riff awkwardly.
  - `ON` (ordinal 1):
    - *Technical:* Snaps the recorded loop length to an integer multiple of beats dictated by the active FM9 Tempo (internal, tapped, or MIDI Clock).
    - *Functional:* Pick for tight click/metronome practice, live band or MIDI-synced sets, and presets relying on tempo-locked Delay/Tremolo rhythms so loops remain mathematically locked to the tempo grid.

### `LOOPER_RECORDMODE` — Label: `"Recordmode"` (pid=19, enum, 3 options)
- **TECHNICAL:** Three-state post-record transition selector (titled *Record 2nd Press* in the Fractal Audio Blocks Guide) governing which transport state the Looper enters automatically when initial recording terminates — either via a **second press of `Record`** or automatically upon reaching **`Maxtime`**. *(Important: despite the catalog symbol `LOOPER_RECORDMODE`, this is NOT a Mono/Stereo mode switch; the FM9 Looper is natively stereo with built-in Undo.)*
- **FUNCTIONAL:** Customizes single-switch live looping ergonomics to match your playing style: `PLAY` prevents accidental overdubbing when soloing immediately over a fresh rhythm loop; `OVERDUB` allows seamless chord rings and delay tails to carry naturally over Beat 1 into continuous ambient layering (mirroring classic Boss RC-series "Rec -> Dub -> Play" operation); `STOP` captures a phrase quietly into memory for later triggered playback via `Play` or `Once`.
- **INTERDEPENDENCIES:** Fires both on a manual 2nd press of `Record` (`LOOPER_RECORD`) and automatically when recording hits `Maxtime` (`LOOPER_MAXTIME`). Pressing `Play` directly while recording always overrides `Recordmode` and enters clean playback. When set to `OVERDUB`, `Dublevel` (`LOOPER_DUBLEVEL`) governs per-pass decay immediately on subsequent cycles.
- **ENUM VALUES:**
  - `OVERDUB` (ordinal 0):
    - *Technical:* Closes loop-length definition upon 2nd `Record` press (or at `Maxtime`) and immediately begins cyclical playback with `Dub` recording active.
    - *Functional:* Best choice for seamless ambient pads, Frippertronics washes, and lush reverb/delay chords where note tails ringing past the loop end should bleed smoothly back over Beat 1 without an abrupt cutoff.
  - `PLAY` (ordinal 1):
    - *Technical:* Closes recording upon 2nd `Record` press (or at `Maxtime`) and transitions immediately to clean cyclical playback without arming overdub.
    - *Functional:* Best default for rhythm-then-lead live looping, band practice, and pre-Amp tone dialing — guarantees stray hand noise or immediate solo phrasing won't get accidentally baked into the loop.
  - `STOP` (ordinal 2):
    - *Technical:* Closes recording upon 2nd `Record` press (or at `Maxtime`) and immediately halts playback while keeping the recorded loop buffered in memory.
    - *Functional:* Ideal when pre-recording a verse riff, backing bed, or one-shot sample (`Once`) during a breakdown or soundcheck so it remains completely silent until cued later in the song.

### `LOOPER_HALF` — Label: `"Half"` (pid=20, enum, 2 options)
- **TECHNICAL:** Two-state varispeed transport rate selector (`FULL` = 1.0x native rate; `HALF` = 0.5x rate) that halves loop speed via resampling, lowering pitch by exactly **one octave (-12 semitones)** and doubling effective playback duration (stretching up to `120` seconds of full-speed FM9 capture to `240` seconds of playback).
- **FUNCTIONAL:** Toggling from `FULL` to `HALF` after recording transforms ordinary guitar parts into deep, heavy octave-down basslines, thick baritone riffs, or lush slow-motion ambient pads. Conversely, the famous **"Double-Speed / Octave-Up Trick"**: engage `Half = HALF` *before* recording, lay down a clean melody or arpeggio, then switch back to `FULL` — playback races at 2x speed and jumps **+1 octave (+12 semitones)** for sparkling tape-accelerated textures! Overdubbing across both states stacks octave-down bass, normal chords, and octave-up shimmer within a single stereo loop.
- **INTERDEPENDENCIES:** Doubles playback duration of both full loops and `Start Trim`/`End Trim` slices when switched from `FULL` to `HALF`. Combines memorably with `Reverse = 1` (`LOOPER_REVERSE`) for massive backward octave-down swells. Pair `HALF` playback with `Low Cut` (`100–180 Hz`) to keep sub-octave low end articulate, and pair double-speed (`HALF` -> `FULL`) playback with `High Cut` (`4000–6500 Hz`) to tame bright upper harmonics.
- **ENUM VALUES:**
  - `FULL` (ordinal 0):
    - *Technical:* Native 1.0x stereo sample-playback speed and pitch (`0` semitones shift; up to `120` seconds FM9 loop capacity).
    - *Functional:* Default setting for accurate backing loops, hands-free pre-Amp tone dialing, and normal-pitch overdubbing — or switch to `FULL` *after* recording in `HALF` to trigger double-speed octave-up shimmer.
  - `HALF` (ordinal 1):
    - *Technical:* Half-rate 0.5x varispeed transport dropping pitch exactly one octave (`-12` semitones) and doubling playback duration (up to `240` seconds from a `120`-second full-speed recording).
    - *Functional:* Choose for instant octave-down basslines, brooding slow-motion ambient pads, half-speed practice analysis, or to capture tracks intended for double-speed octave-up playback once switched back to `FULL`.

### `LOOPER_XFADE` — Label: `"Xfade"` (pid=21, enum, 2 options)
- **TECHNICAL:** Two-state loop-boundary crossfade switch (`OFF` or `ON`) that applies a short internal amplitude crossfade window across the loop wrap-around seam (blending the loop end smoothly into the loop start) to suppress phase and amplitude step discontinuities.
- **FUNCTIONAL:** Keep `ON` as your default for almost every looping task — especially sustained chords, ambient swells, Frippertronics pads, reversed loops, and manually trimmed loops — so the wrap point cycles silently without audible clicks or pops. Switch `OFF` only for razor-sharp percussive riffs or staccato rhythmic samples starting on clean silence where you want zero smoothing on the very first sample of Beat 1.
- **INTERDEPENDENCIES:** Critical partner to `Start Trim` (`LOOPER_START_TRIM`), `End Trim` (`LOOPER_END_TRIM`), and `Reverse` (`LOOPER_REVERSE`), all of which frequently expose non-zero-crossing splices that click noticeably if `Xfade = OFF`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Disables boundary crossfading, performing an abrupt sample-exact wrap from `End Trim` back to `Start Trim`.
    - *Functional:* Choose only for sharp percussive/staccato riffs or clean-silence-bounded loops where absolute sample-0 transient snap matters more than splice smoothing.
  - `ON` (ordinal 1):
    - *Technical:* Applies a brief automatic amplitude crossfade across the loop wrap-around seam to bridge non-zero-crossing discontinuities smoothly.
    - *Functional:* Recommended default for sustained chords, ambient textures, Frippertronics washes, reversed loops, and trimmed boundaries to guarantee seamless, click-free cycling.

### `LOOPER_MAXTIME` — Label: `"Maxtime"` (pid=23, cont `[0.1 .. 120]`, linear taper)
- **TECHNICAL:** Linear maximum recording duration cap calibrated in seconds from `0.1` to `120` (matching the FM9's hardware ceiling of **120 seconds / 2 full minutes** of stereo loop recording at `FULL` speed; note that the FW 13.00 catalog omits a unit label on this control, though values represent seconds). Whenever an active initial recording reaches `Maxtime`, recording ends automatically and transitions directly to the state specified by `Recordmode` (`OVERDUB`, `PLAY`, or `STOP`).
- **FUNCTIONAL:** Keep at `120` for unrestricted open-ended looping and long multi-part progressions. For **100 % hands-free fixed-length looping**, calculate exact bar duration (`seconds = (60 / BPM) * beats`, e.g., `8.0` for 4 bars of 4/4 at 120 BPM, or `12.0` for long evolving Frippertronics pads) so the loop closes itself automatically without needing a second foot stomp! At extreme short settings (`0.1` to `0.5` seconds), `Maxtime` turns the Looper into an automatic micro-loop glitch / freeze-stutter generator.
- **INTERDEPENDENCIES:** Directly triggers `Recordmode` (`LOOPER_RECORDMODE`) upon reaching the limit. Combine `Threshold > -80 dB` + exact `Maxtime` + `Recordmode = PLAY` (or `OVERDUB`) for fully hands-free start *and* stop looping — tap `Record` once, play your riff on Beat 1, and let `Maxtime` close the loop automatically on cue. Note that `Half = HALF` stretches a `120`-second recording to `240` seconds of half-speed playback.

---

## 4. Interactions Summary

1. **Grid Placement Determines Everything (`Pre-Amp` vs. `Post-Everything` vs. `Mid-Chain` vs. `Parallel`):**
   - **Pre-Amp (`Input 1 -> Looper -> Drive -> Amp -> Cab -> FX -> Output 1`):** Captures raw dry pickups for hands-free amp/cab/drive tone dialing. Keep `Playlevel = 0.0 dB`, `Drylevel = 0.0 dB`, `Pan = 0`, `Low Cut = 20 Hz`, `High Cut = 20000 Hz`, and `Threshold = -45 to -35 dB`.
   - **Post-Everything (`... -> Delay -> Reverb -> Looper -> Output 1`):** Locks processed stereo tones into the loop so you can switch **Scenes** (changing Amp channels/FX) and jam cleanly over the backing track. Use `Playlevel = -3 to -6 dB`, `Low Cut = 120–200 Hz`, `High Cut = 3500–5500 Hz`, and `Threshold = -30 to -18 dB`.
   - **Parallel Wet-Only Row:** Always pair `Drylevel = -60.0 dB` (Kill Dry) with `Bypass Mode = MUTE OUT` to avoid `+6 dB` dry signal doubling and phase comb filtering when engaged or bypassed.
2. **Hands-Free Automation Triad (`Threshold` + `Maxtime` + `Recordmode`):** Setting `Threshold > -80 dB` starts recording automatically on your first pick transient, `Maxtime` closes recording automatically at an exact duration, and `Recordmode` immediately launches `PLAY`, `OVERDUB`, or `STOP` — enabling zero-stomp looping for studio tone dialing or continuous Frippertronics pads.
3. **Tempo Locking (`Quantize = ON` + `Threshold` + System Tempo / MIDI Clock):** Locking `Quantize = ON` snaps loop lengths to exact quarter-note beat counts derived from internal BPM, Tap Tempo, or MIDI Clock, keeping loops aligned with the FM9 Metronome and tempo-synced Delay/Tremolo blocks.
4. **Live Lead Separation Without Volume Wars (`Playlevel` + `Low Cut` + `High Cut` + `Pan`):** Because `Low Cut` and `High Cut` filter **playback only** (leaving dry guitar and recorded buffer untouched), rolling off lows (`120–200 Hz`) and highs (`3500–5500 Hz`), pulling `Playlevel` down `3–5 dB`, and subtly offsetting stereo `Pan` pushes backing loops effortlessly behind your live lead tone.
5. **Frippertronics Decaying Sound-on-Sound (`Recordmode = OVERDUB` + `Dublevel < 0 dB` + `Xfade = ON`):** While `Dub` is engaged, `Dublevel` attenuates prior layers on every loop revolution (`-3` to `-6 dB`), turning the Looper into an evolving dual-tape ambient delay whose older swells dissolve gracefully as new phrases bloom.
6. **Varispeed & Direction Alchemy (`Half` + `Reverse` + `Dub` + `Start/End Trim` + `Xfade`):** Combining `Half = HALF` (`-1` octave, 2x duration) and `Reverse = 1` — and overdubbing across combinations of `FULL`/`HALF` and forward/reverse — turns a single guitar into multi-octave, backward-and-forward ambient orchestrations; always keep `Xfade = ON` when reversing or trimming boundaries to guarantee click-free seams.
7. **Scene Persistence vs. Preset Boundaries:** Because `LOOPER` has **no channels**, switching Scenes inside a preset never interrupts loop playback. Switching presets clears loop memory by default (unless both presets share a matching Looper block configured for persistence), making **Scenes** the gold-standard multi-tone looping architecture on FM9.

---

## 5. Recipes

### Recipe 1: Pre-Amp Hands-Free Tone-Dialing / Re-Amping Loop
- **Placement:** Serial — directly after `Input 1`, **before** `Drive`, `Amp`, `Cab`, `Delay`, and `Reverb`
- **Settings:**
  - `Playlevel = 0.0 dB`
  - `Drylevel = 0.0 dB` *(lower to `-60.0 dB` if your resting guitar hums while tweaking)*
  - `Dublevel = 0.0 dB`
  - `Pan = 0`
  - `Low Cut = 20 Hz`
  - `High Cut = 20000 Hz`
  - `Threshold = -40.0 dB` *(verify above pickup noise floor on Config meter)*
  - `Recordmode = PLAY`
  - `Quantize = OFF`
  - `Xfade = ON`
  - `Half = FULL`
  - `Reverse = 0`
  - `Start Trim = 0 %`
  - `End Trim = 100 %`
  - `Maxtime = 120`
  - `Bypass Mode = THRU`
- **Why:** Full-bandwidth unity playback (`0.0 dB`, `20 Hz`–`20000 Hz`, centered `Pan`) feeds your exact raw guitar dynamics into downstream Amp, Drive, and Dyna-Cab blocks so you can set the guitar down and audition models/EQ hands-free, while `Threshold = -40.0 dB` and `Recordmode = PLAY` capture tight riffs immediately on pick attack without accidentally overdubbing stray noise.

### Recipe 2: Post-Everything Backing Jam Loop with Live-Lead EQ Pocket
- **Placement:** Serial — very end of the grid (after `Amp`, `Cab`, `Delay`, and `Reverb`, just before `Output 1`)
- **Settings:**
  - `Playlevel = -4.5 dB`
  - `Drylevel = 0.0 dB`
  - `Dublevel = 0.0 dB`
  - `Pan = 0` *(or `-25` on stereo rigs to seat the rhythm loop gently left of a centered lead)*
  - `Low Cut = 160 Hz`
  - `High Cut = 4500 Hz`
  - `Threshold = -24.0 dB`
  - `Recordmode = PLAY`
  - `Quantize = OFF`
  - `Xfade = ON`
  - `Half = FULL`
  - `Reverse = 0`
  - `Start Trim = 0 %`
  - `End Trim = 100 %`
  - `Maxtime = 120`
  - `Bypass Mode = THRU`
- **Why:** Capturing post-everything locks your rhythm Scene's tone and stereo ambience into the loop while allowing seamless Scene switching to a lead channel; because `Low Cut` (`160 Hz`) and `High Cut` (`4500 Hz`) filter playback only, the backing chords step gently backward in frequency and depth (`-4.5 dB`) so your full-range live lead tone cuts effortlessly in front.

### Recipe 3: Frippertronics Decaying Ambient Sound-on-Sound
- **Placement:** Serial — post-`Cab`, either after `Delay`/`Reverb` or feeding into a final subtle stereo `Reverb`
- **Settings:**
  - `Playlevel = -2.0 dB`
  - `Drylevel = 0.0 dB`
  - `Dublevel = -4.5 dB`
  - `Pan = 0`
  - `Low Cut = 140 Hz`
  - `High Cut = 5000 Hz`
  - `Threshold = -30.0 dB`
  - `Recordmode = OVERDUB`
  - `Quantize = OFF`
  - `Xfade = ON`
  - `Half = FULL`
  - `Reverse = 0`
  - `Start Trim = 0 %`
  - `End Trim = 100 %`
  - `Maxtime = 12.0`
  - `Bypass Mode = THRU`
- **Why:** `Threshold = -30.0 dB`, fixed `Maxtime = 12.0` (12 seconds), and `Recordmode = OVERDUB` trigger hands-free on your first volume swell and roll automatically into endless sound-on-sound overdubbing; `Dublevel = -4.5 dB` softly fades prior passes each 12-second cycle like Robert Fripp's dual-Revox tape loop while `Xfade = ON` and gentle playback filtering keep the evolving wash silky and mud-free.

### Recipe 4: Half-Speed Reverse Ambient Texture Bed (Octave-Down Backward Pad)
- **Placement:** Serial — post-`Cab`, **before** a lush stereo `Reverb` or `Plex Delay`
- **Settings:**
  - `Playlevel = -3.0 dB`
  - `Drylevel = 0.0 dB`
  - `Dublevel = -2.5 dB`
  - `Pan = 0`
  - `Low Cut = 180 Hz`
  - `High Cut = 3800 Hz`
  - `Threshold = -28.0 dB`
  - `Recordmode = PLAY`
  - `Quantize = OFF`
  - `Xfade = ON`
  - `Half = HALF` *(record arpeggios/chords at `FULL`, then toggle `Half = HALF` and `Reverse = 1`)*
  - `Reverse = 1`
  - `Start Trim = 0 %`
  - `End Trim = 100 %`
  - `Maxtime = 120`
  - `Bypass Mode = THRU`
- **Why:** Flipping a clean arpeggio loop to `Half = HALF` and `Reverse = 1` transforms it into a cavernous, slow-motion octave-down backward symphony that doubles in length; `Low Cut = 180 Hz` keeps the dropped sub-octave tidy, `High Cut = 3800 Hz` rounds off reverse-pick transients, `Xfade = ON` erases seam pops, and downstream Reverb melts the bed into a cinematic pad.

### Recipe 5: Tempo-Quantized Tight Live Rhythm Loop (Metronome / MIDI Clock Sync)
- **Placement:** Serial — post-`Cab` / pre-`Output 1` (with FM9 Tempo set to song BPM or locked to external MIDI Clock)
- **Settings:**
  - `Playlevel = -3.0 dB`
  - `Drylevel = 0.0 dB`
  - `Dublevel = 0.0 dB`
  - `Pan = 0`
  - `Low Cut = 120 Hz`
  - `High Cut = 6500 Hz`
  - `Threshold = -26.0 dB`
  - `Recordmode = PLAY`
  - `Quantize = ON`
  - `Xfade = ON`
  - `Half = FULL`
  - `Reverse = 0`
  - `Start Trim = 0 %`
  - `End Trim = 100 %`
  - `Maxtime = 120`
  - `Bypass Mode = THRU`
- **Why:** Pairing `Quantize = ON` with `Threshold = -26.0 dB` ensures your loop starts sample-accurately on Beat 1's pick stroke and snaps to an exact integer beat count matching the FM9 Tempo or MIDI Clock, keeping loops mathematically locked against click tracks, drum machines, and tempo-synced Delays across long live performances.

### Recipe 6: Parallel Wet-Only Looper Lane (Kill-Dry Parallel Processing)
- **Placement:** Dedicated **parallel grid row** post-`Cab` feeding an independent `PEQ` / `Filter` or `Reverb` block before recombining into `Output 1` alongside the main dry row
- **Settings:**
  - `Playlevel = -2.0 dB`
  - `Drylevel = -60.0 dB`
  - `Dublevel = 0.0 dB`
  - `Pan = 0`
  - `Low Cut = 180 Hz`
  - `High Cut = 5500 Hz`
  - `Threshold = -24.0 dB`
  - `Recordmode = PLAY`
  - `Quantize = OFF`
  - `Xfade = ON`
  - `Half = FULL`
  - `Reverse = 0`
  - `Start Trim = 0 %`
  - `End Trim = 100 %`
  - `Maxtime = 120`
  - `Bypass Mode = MUTE OUT`
- **Why:** Dropping `Drylevel = -60.0 dB` (Kill Dry) prevents doubling the parallel dry guitar row when active, while `Bypass Mode = MUTE OUT` guarantees bypassing the block silences the parallel branch completely with zero `+6 dB` dry bleed — freeing you to route only the recorded loop through extreme parallel EQ, modulation, or stereo shimmer reverb while your live guitar remains crisp and untouched.

---

## 6. Source Discrepancies

The following concrete differences exist between older Fractal platform documentation, community threads, the 2023 Fractal Audio Blocks Guide, and the **authoritative FM9 FW 13.00 hardware catalog**:

1. **FM9 Maximum Recording Time (`120` s Stereo) vs. Axe-Fx III (`229` s) & Legacy Mono/Stereo Modes:** Forum posts and legacy summaries frequently quote Axe-Fx III capacities (`229` seconds in the Blocks Guide, or older ~5-minute / 2.5-minute figures) or Axe-Fx II / AX8 / FX8 Mono vs. Stereo/Undo mode toggles. On the **FM9 (FW 13.00 authoritative hardware truth)**, the Looper is **natively stereo with single-level Undo always active**, exposes **no Mono/Stereo selector**, and caps `LOOPER_MAXTIME` strictly at **`120` seconds** (2 minutes at `FULL` speed; up to `240` seconds of playback when switched to `Half = HALF`).
2. **`LOOPER_RECORDMODE` Semantic Meaning (`OVERDUB` / `PLAY` / `STOP`):** Despite its internal catalog symbol `LOOPER_RECORDMODE`, this parameter is **not** a Mono/Stereo recording-format selector — it corresponds strictly to the Blocks Guide's **Record 2nd Press** parameter (`OVERDUB`, `PLAY`, `STOP`), defining the post-record transition state upon a 2nd press of `Record` or upon hitting `Maxtime`.
3. **Hardware Catalog Labels vs. Blocks Guide UI Names:** Binary-mined catalog labels (`Playlevel`, `Dublevel`, `Drylevel`, `Pan`, `Recordmode`, `Half`, `Xfade`, `Maxtime`, `Start Trim`, `End Trim`, `Threshold`) map to Blocks Guide / FM9-Edit prose names (*Playback Level*, *Overdub Level*, *Dry Level*, *Balance*, *Record 2nd Press*, *Half Speed*, *Crossfade*, *Max Loop Time*, *Trim Start*, *Trim End*, *Record Threshold*). Additionally, `LOOPER_MAXTIME` emits without a unit string in the catalog (`[0.1 .. 120]`), though its physical unit is seconds.
4. **Transport Triggers (`cont [0 .. 0]`) & Absence of Separate `Erase` Control:** The six transport commands (`LOOPER_RECORD`, `LOOPER_PLAY`, `LOOPER_UNDO`, `LOOPER_ONCE`, `LOOPER_DUB`, `LOOPER_STOP`) emit as `cont [0 .. 0]` action triggers in FW 13.00 (operated via front panel, FM9-Edit, FC/FM9 Looper Layout 5, or assignable MIDI CC in `Setup > MIDI/Remote > Looper`), whereas `LOOPER_REVERSE` emits as `numeric_enum [0 .. 1]`. There is no separate `LOOPER_ERASE` parameter; erasing loop memory is triggered via `LOOPER_UNDO` while stopped (relabeled `Erase` on the hardware UI) or the FC Looper `Erase` switch function.
5. **Preset-Change Memory Behavior:** Changing presets normally clears loop memory (unlike Delay/Reverb global Spillover); persistence across presets requires a matching Looper block in both presets and consistent configuration, whereas **Scenes** within a single preset are always gapless and uninterrupted because the Looper block has no channels.

---

## 7. Sources

- **Tier 1 — Fractal Audio Blocks Guide (Official Manual):** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf) — Authoritative Looper chapter: FM9/FM3 `120`-second stereo capacity vs. Axe-Fx III `229`-second capacity, Control & Config page parameters (`Playback Level`, `Overdub Level` decay/feedback behavior, `Dry Level`, playback-only `Low Cut`/`High Cut`, `Threshold > -80 dB` arming + meter, `Loop Quantize`, `Record 2nd Press`, `Max Loop Time`, `Trim Start`/`Trim End`, `Crossfade`, `Once` re-triggering, `Undo`/`Erase`, `Reverse`, and `Half Speed`).
- **Tier 1 — Fractal Audio FM9 Owner's Manual:** [https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf](https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf) — FM9 grid routing (series vs. parallel, Bypass Modes `THRU`/`MUTE FX OUT`/`MUTE OUT`), onboard Layout 5 (Looper) footswitch operation, Tap-without-Hold timing best practices, Scene switching continuity, Tempo/Metronome/MIDI Clock sync, and `Setup > MIDI/Remote > Looper` CC mapping.
- **Tier 1 — Fractal Audio Wiki (Looper Block):** [https://wiki.fractalaudio.com/wiki/index.php?title=Looper_block](https://wiki.fractalaudio.com/wiki/index.php?title=Looper_block) — Block architecture (1 instance, no channels/X-Y, stereo operation), pre-Amp vs. post-everything placement strategies, preset/scene persistence rules, Half-Speed/Double-Speed trick, and remote/FC integration notes.
- **Tier 1 — Fractal Audio Footswitch Functions Guide:** [https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Footswitch-Functions-Guide.pdf](https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Footswitch-Functions-Guide.pdf) — Dedicated FM9/FC Looper layout switch definitions (`Record`, `Play`, `Once`, `Overdub`, `Reverse`, `Half Speed`, `Undo`, `Erase`), LED ring color conventions, and downstroke trigger recommendations.
- **Tier 2 — Fractal Audio Forum (Expert & Community Technical Discussions):** [https://forum.fractalaudio.com/](https://forum.fractalaudio.com/) — Cliff Chase, Matt Picone, Leon Todd, Cooper Carter, and Yek discussions covering pre-Amp hands-free tone dialing / re-amping with the Looper, Frippertronics decaying sound-on-sound overdubbing via `Dub Level`, non-destructive `Trim Start`/`Trim End` editing in FM9-Edit, parallel Kill-Dry (`Dry Level = -60 dB` + `MUTE OUT`) routing, and Scene-based multi-tone looping workflows.
