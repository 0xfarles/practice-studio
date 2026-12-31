# FM9 Block Dossier: Pitch — Crystal Echoes (Splice/Diffusion) & 16-Step Arpeggiator

**Block Family:** `PITCH` (`Pitch`, Grid label `Pit`, Max instances: `2`, Firmware `13.00`)  
**Split Scope:** `crystals_arp` — **36 authoritative FW 13.00 parameters** covering the **Crystal Echoes** granular pitch-delay & diffusion engine, the **16-Step Arpeggiator** pitch sequencer (with dynamic Amplitude and Stereo Pan curve shapers), and the dedicated fine-resolution **`Dual Detune`** voice micro-delay controls (`PITCH_TIME1`, `PITCH_TIME2`).  
*(Core Pitch types, Virtual Capo, Whammy, Harmony, Formant, and universal Mix/EQ/Tracking controls are documented in the companion `Pitch-Core-Whammy-Harmony` split.)*

---

## 1. Overview

Inside the Fractal Audio FM9's **Pitch** block (`2` instances, `4` channels each), two of the most expressive creative sound-design engines live alongside traditional harmonizers and Virtual Capo: **Crystal Echoes** and the **16-Step Arpeggiator**.

- **Crystal Echoes** descends directly from the iconic **Eventide H3000 Ultra-Harmonizer** "Crystals" / "Reverse Shift" algorithms (1988) popularized across ambient guitar and studio production by Brian Eno, Daniel Lanois, The Edge, and Steve Vai. Rather than merely delaying a continuously pitch-shifted stream, Crystal Echoes slices incoming audio into discrete temporal grains (`PITCH_SPLICE1`/`PITCH_SPLICE2`, or tempo-synced `PITCH_STEMPO1`/`PITCH_STEMPO2`), smoothly blends their boundaries via selectable windowing (`PITCH_XFADE` + `PITCH_XFADETYPE`: `LINEAR` or `HANN`), plays each slice either `FORWARD` or `REVERSE` (`PITCH_DIRECTION`), shifts and detunes two independent voices, and wraps dual delay lines with selectable feedback topology (`PITCH_FBTYPE`: `DUAL`, `BOTH`, `PING-PONG`) *around* the crystal shifters. Because pitch shifting sits *inside* the feedback loop, non-zero intervals regenerate cumulatively — climbing or descending into ethereal cascading octave/fifth spirals — while a dedicated all-pass **Diffusion** stage (`PITCH_DIFFMIX`, `PITCH_DIFFTIME`) can smear discrete reversed grains into lush, Reverb-block-free shimmering ambient clouds.
- **Arpeggiator** turns single sustained guitar notes (or power chords in `CHROMATIC` scale mode) into tightly tempo-synced rhythmic melodies, cascading harp runs, and synth-style step sequences. A `2..16`-step sequencer (`PITCH_NUMSTEPS`) locked strictly to preset/global Tempo (`PITCH_TEMPO`, 78 subdivisions with no un-synced `NONE` mode) steps through `PITCH_STEP1`–`PITCH_STEP16` (`-24..+24` diatonic scale degrees when `Scale` is musical, or exact fixed chromatic semitones when `Scale = CHROMATIC`). Playback repeats `1..31` cycles (`PITCH_NUMREPEATS`, with maximum position functioning as continuous `INFINITE` looping in Fractal's UI) under `PITCH_ARPRUN` transport/modifier control or automatic note-threshold triggering (`PITCH_THRESH`), while procedural **Amp Shape/Alpha** (`PITCH_AMPSHAPE`, `PITCH_AMPALPHA`) and **Pan Shape/Alpha** (`PITCH_PANSHAPE`, `PITCH_PANALPHA`) sculpt expressive per-step dynamics and sweeping stereo ping-pong trajectories.
- **Fine Micro-Delay Companion (`PITCH_TIME1`, `PITCH_TIME2`):** Grouped into this FW 13.00 parameter split are Voice 1 and Voice 2's dedicated `0..250 ms` (`0.1 ms` resolution) short delay controls exposed by the **`Dual Detune`** pitch type — the key to glossy Eventide H3000 MicroPitch / '80s stereo studio doubling and tight Haas-effect widening without mono comb cancellation.

**When to reach for these engines:** Choose **Crystal Echoes** for reverse shimmer trails, ascending ambient octave/fifth pads, rhythmic tempo-synced granular echoes, or self-contained Reverb-free atmospheric beds. Choose **Arpeggiator** for rhythmic electronic/synth arpeggio grooves, scale-locked neo-classical runs, one-shot picking-triggered melodic flourishes, or sweeping stereo stepped chord textures. Use **`Dual Detune` (`Time 1/2`)** whenever you want wide, phase-safe '80s rack micro-pitch thickening (`7–25 ms`) or tight detuned slapback (`90–250 ms`).

---

## 2. Sub-types & Architecture Context

*(Full 16-subtype catalog summaries reside in `Pitch-Core-Whammy-Harmony`; below is the DSP architecture context for the three Pitch types governed by this split's 36 controls.)*

1. **Crystal Echoes (Ordinal 8)** — Dual-voice granular splice-delay pitch shifter inspired by the Eventide H3000 "Crystals" algorithm. Signal flow: *Input → Splice Grain Capture (`Splice 1/2` or `Stempo 1/2`, `Direction` Forward/Reverse, `Xfade` + `Xfadetype`) → Dual Pitch Shift & Detune (`Shift 1/2`, `Detune 1/2`) → Dual Delay (`Delay 1/2` / `Dtempo 1/2`) → Feedback Matrix (`Fbtype`: `DUAL`/`BOTH`/`PING-PONG`, `Feedback 1/2`, `Mfdbk`) wrapped back before the shifters → Wet Diffusion (`Diffusion`, `Diffusion Time`) & High/Low Cut EQ → Stereo Pan/Level & Mix*.
2. **Arpeggiator (Ordinal 10)** — Tempo-locked `2..16`-step intelligent diatonic/chromatic pitch sequencer. Signal flow: *Pitch Detector (`Source`, `Trackmode`, `Tracking`) + Trigger Detector (`Arprun`, `Threshold`) → Step Sequencer (`Numsteps`, `Numrepeats`, `Tempo`, `Step 1..16` mapped via `Key`/`Scale` or `CHROMATIC`, smoothed by `Glide`) → Procedural Dynamic & Spatial Shapers (`Ampshape`/`Ampalpha`, `Panshape`/`Panalpha`) → Wet EQ & Mix*.
3. **Dual Detune (Ordinal 0)** — Dual-voice Eventide-style micro-pitch widener and doubler exposing dedicated `0..250 ms` fine-resolution delay times (`PITCH_TIME1`, `PITCH_TIME2`) alongside `Detune 1/2` (`±50 cents`), `Pan 1/2`, and `Level 1/2` (distinct from `Dual Detune Delay` and `Quad Detune`, which use the `0..2000 ms` `PITCH_DELAY1..4` controls).

---

## 3. Parameters (36 Authoritative FW 13.00 Controls)

### A. Crystal Echoes — Granular Splicing, Crossfading & Direction

#### `PITCH_XFADE` (Label: `"Xfade"`, pid=45)
- **TECHNICAL:** Continuous linear crossfade-length control spanning `0` to `100 %` (`step = 0.1 %`). Sets the percentage of each Crystal Echoes splice/grain window (`PITCH_SPLICE1`/`PITCH_SPLICE2`) devoted to overlapping and crossfading adjacent audio slices as they stitch back together after pitch shifting and optional reversal.
- **FUNCTIONAL:** Primary de-clicking and grain-texture shaper in Crystal Echoes. At `0 %`, slices abut instantaneously with zero overlap taper — producing sharp, clicking, stuttery, glitch-art percussive textures. Low settings (`5–18 %`) retain crisp rhythmic grain edges while knocking off harsh digital pops (ideal for choppy forward crystal pulses). The classic Eventide H3000 shimmer sweet spot sits between **`25 %` and `55 %`**, eliminating boundary clicks cleanly while keeping glistening crystalline articulation. High settings (`65–100 %`) overlap neighboring grains maximally, dissolving discrete reverse chunks into silky, harp-like, liquid ambient ribbons even before Diffusion is engaged.
- **INTERDEPENDENCIES:** Directly paired with `PITCH_XFADETYPE` (`LINEAR` vs. `HANN` curve shape). Because `Xfade` is expressed as a *percentage* of the splice length, its physical crossfade duration in milliseconds scales directly with `PITCH_SPLICE1`/`PITCH_SPLICE2` (or `PITCH_STEMPO1`/`PITCH_STEMPO2`) — very short splices (`< 40 ms`) need higher `Xfade %` to stay click-free. Always dial `Xfade` before pushing `PITCH_DIFFMIX`, since Diffusion smears clicks rather than removing them cleanly.

#### `PITCH_XFADETYPE` (Label: `"Xfadetype"`, pid=46)
- **TECHNICAL:** Two-option windowing/crossfade-curve selector (`LINEAR`, `HANN`) defining the mathematical gain envelope applied across the overlap zone configured by `PITCH_XFADE` at every Crystal Echoes splice boundary.
- **FUNCTIONAL:** Controls the micro-attack feel and spectral purity of granular splice transitions — choosing between slightly firmer, straight-line digital crossfades (`LINEAR`) and ultra-smooth, click-resistant raised-cosine tapers (`HANN`).
- **INTERDEPENDENCIES:** Operates directly on the overlap region sized by `PITCH_XFADE` (negligible audible difference if `PITCH_XFADE = 0 %`). Most audible on short splices (`< 120 ms`), high `Xfade %`, `PITCH_DIRECTION = REVERSE`, and upward octave shifts (`+12`/`+24` semitones) where boundary slope discontinuities create high-frequency sideband grit.
- **ENUM VALUES:**
  - **`LINEAR`** (`ordinal="0"`):
    - *Technical:* Straight-line ramp fading the outgoing slice down and the incoming slice up at a constant linear slope (`w_out + w_in = 1`). Maintains constant peak amplitude for coherent signals but exhibits sharp slope corners at ramp start/end and a slight `-3 dB` RMS level dip for uncorrelated/reversed grains.
    - *Functional:* Preserves slightly crisper, more articulated grain edges and subtle vintage '80s digital texture; choose for rhythmic `FORWARD` crystal echoes, percussive glitch-delays, or articulated harmonic arpeggios where distinct grain attacks are desirable.
  - **`HANN`** (`ordinal="1"`):
    - *Technical:* Raised-cosine (Hanning) window function (`0.5 × (1 - cos(2πn/N))`) tapering smoothly with zero slope at both boundary edges, dramatically suppressing spectral leakage, click transients, and grain-rate amplitude modulation.
    - *Functional:* The default studio choice for silky, click-free Eventide H3000 `REVERSE` shimmer washes, cascading octave clouds, and smooth ambient pads where seamless, violin-like grain transitions are paramount.

#### `PITCH_SPLICE1` (Label: `"Splice 1"`, pid=47)
- **TECHNICAL:** Linear granular window-length control spanning `1` to `2000 ms` (`step = 1 ms`) setting the slice duration ("granule size") captured, optionally reversed, and pitch-shifted by **Voice 1** in Crystal Echoes.
- **FUNCTIONAL:** Governs Voice 1's granular character, reverse-swell length, and rhythmic cadence. Ultra-short values (`1–40 ms`) create tight, robotic, metallic, or buzzing ring-mod-like micro-granules; short values (`50–160 ms`) yield nimble, sparkling harmonic crystals that follow fast chord changes closely; medium values (`200–550 ms`, textbook Eventide H3000 Crystals territory) capture lyrical fragments that bloom backward gracefully in `REVERSE` mode; long values (`700–2000 ms`) slice whole chords or short melodic figures into surreal reverse-tape phrases. Setting `Splice 1` asymmetrically relative to `Splice 2` (e.g., `280 ms` vs. `360 ms`) staggers their splice boundaries so the stereo cloud never pulses or dips simultaneously.
- **INTERDEPENDENCIES:** **Overridden whenever `PITCH_STEMPO1` is set to any subdivision other than `NONE`** (manual ms takes effect only when `Stempo 1 = NONE`). Separate from Voice 1's echo spacing (`PITCH_DELAY1`, `0..2000 ms`), though in `REVERSE` mode a longer `Splice 1` adds inherent latency equal to one slice window before reversed playback begins. Directly scales the millisecond width of `PITCH_XFADE` for Voice 1.

#### `PITCH_SPLICE2` (Label: `"Splice 2"`, pid=48)
- **TECHNICAL:** Linear granular window-length control spanning `1` to `2000 ms` (`step = 1 ms`) setting the independent slice duration ("granule size") captured, optionally reversed, and pitch-shifted by **Voice 2** in Crystal Echoes.
- **FUNCTIONAL:** Identical granular mechanics to `PITCH_SPLICE1`, applied to Voice 2. Keeping `Splice 2` intentionally offset from `Splice 1` — by a gentle prime/musical ratio like `1.25×`–`1.5×` (e.g., `280 ms` on Voice 1, `370 ms` on Voice 2) — produces dense, seamless stereo shimmer with continuous sustain because one voice is always mid-grain while the other crossfades. Matching `Splice 2 = Splice 1` locks both channels into tight, synchronized rhythmic crystal pulses.
- **INTERDEPENDENCIES:** **Overridden whenever `PITCH_STEMPO2` is set to anything other than `NONE`.** Independent from `PITCH_SPLICE1`, `PITCH_DELAY2`, and `PITCH_DTEMPO2`. When `PITCH_FBTYPE = PING-PONG` or `BOTH`, asymmetric `Splice 1` vs. `Splice 2` lengths create evolving, polyrhythmic reverse-echo textures as recycled audio passes alternately through differently sized grain windows.

#### `PITCH_STEMPO1` (Label: `"Stempo 1"`, pid=53)
- **TECHNICAL:** 79-option tempo-synchronization enum (`NONE` plus 78 musical subdivisions spanning `1/64 TRIP` through `63/64`, covering straight, dotted, triplet, and fractional 64th divisions) locking Crystal Echoes **Voice 1**'s splice length to the FM9 global/preset Tempo (bounded internally by the `1..2000 ms` splice buffer ceiling).
- **FUNCTIONAL:** Keep at `NONE` for organic, un-synced ambient shimmer washes where non-metric millisecond lengths (`260–450 ms`) hide splice periodicity. Select a rhythmic subdivision (`1/16`, `1/8`, `1/8 DOT`, `1/4`, `1/4 TRIP`) to lock reverse crystal swells or choppy forward granular repeats tightly to your drummer, looper, or DAW MIDI clock — turning Crystal Echoes into a musical, BPM-locked rhythmic texture generator.
- **INTERDEPENDENCIES:** **Directly overrides `PITCH_SPLICE1`** whenever set to any value other than `NONE`. Independent from `PITCH_DTEMPO1` (which syncs `Delay 1` repeat spacing rather than grain size), enabling creative combinations such as `1/4` tempo-synced echo repeats filled with `1/8 DOT` reverse crystal grains.

#### `PITCH_STEMPO2` (Label: `"Stempo 2"`, pid=54)
- **TECHNICAL:** 79-option tempo-synchronization enum (`NONE` plus 78 musical subdivisions from `1/64 TRIP` through `63/64`) locking Crystal Echoes **Voice 2**'s splice length to FM9 global/preset Tempo (bounded by the `1..2000 ms` splice buffer ceiling).
- **FUNCTIONAL:** Mirrors `PITCH_STEMPO1` independently for Voice 2. Pairing contrasting rhythmic subdivisions across the two voices — such as `Stempo 1 = 1/8` (panned left) and `Stempo 2 = 1/8 DOT` or `1/4 TRIP` (panned right) — generates lush, hypnotic, tempo-locked stereo polyrhythms that stay perfectly glued to song BPM across tempo changes. Leave at `NONE` to dial free-running millisecond offsets manually via `PITCH_SPLICE2`.
- **INTERDEPENDENCIES:** **Directly overrides `PITCH_SPLICE2`** whenever set to anything other than `NONE`. Independent from `PITCH_STEMPO1` and `PITCH_DTEMPO2`.

#### `PITCH_FBTYPE` (Label: `"Fbtype"`, pid=55)
- **TECHNICAL:** Three-option wet feedback-matrix routing selector (`DUAL`, `BOTH`, `PING-PONG`) configuring how Voice 1 and Voice 2's processed outputs regenerate back into the dual Crystal Echoes shifter-and-delay loops (scaled in amount by `PITCH_FEEDBACK1`, `PITCH_FEEDBACK2`, and `PITCH_MFDBK`). Because Crystal Echoes places pitch shifting *inside* the feedback path ("shift-inside-feedback"), every regeneration cycle re-applies the target voice's `Shift` and `Detune` interval.
- **FUNCTIONAL:** Shapes both the **stereo echo trajectory** and the **harmonic cascade evolution** of Crystal Echoes tails. When shifting by `+12` (octave up) or `+7` (fifth up), each feedback trip climbs another interval higher into sparkling harmonic staircases; `DUAL` keeps left and right staircases clean and independent, `BOTH` merges both voices into a dense multi-interval orchestral shimmer cloud, and `PING-PONG` ricochets voices across left and right (alternating intervals on every bounce!).
- **INTERDEPENDENCIES:** Inert whenever `PITCH_FEEDBACK1`, `PITCH_FEEDBACK2`, and `PITCH_MFDBK` are `0 %`. Couples tightly with `PITCH_SHIFT1`/`PITCH_SHIFT2` (cascading positive shifts accumulate brightness quickly — tame with `PITCH_LPFREQ` High Cut at `3500–5500 Hz`), `PITCH_PAN1`/`PITCH_PAN2` (pan hard L/R `-100`/`+100` for clear `DUAL` and `PING-PONG` stereo separation), and `PITCH_DIFFMIX`. Distinct from `PITCH_FDBKMODE` (pid=103, `INDIVIDUAL`/`SUMMED`), which serves other pitch-delay types.
- **ENUM VALUES:**
  - **`DUAL`** (`ordinal="0"`):
    - *Technical:* Parallel dual-mono feedback routing: Voice 1 feeds back exclusively into Voice 1's shifter/delay loop (`Feedback 1`), and Voice 2 feeds back exclusively into Voice 2's shifter/delay loop (`Feedback 2`) with zero cross-bleed.
    - *Functional:* Cleanest harmonic clarity and independent stereo control — pick `DUAL` when Voice 1 and Voice 2 serve distinct harmonic roles (e.g., Voice 1 cascading `+12` octave shimmer on the left while Voice 2 supplies a grounded `-12` sub-octave or subtle `+7` fifth on the right without cross-contaminating each other's pitch intervals).
  - **`BOTH`** (`ordinal="1"`):
    - *Technical:* Summed cross-coupled feedback matrix: outputs of Voice 1 and Voice 2 are summed together and injected simultaneously into *both* Voice 1 and Voice 2's shifter/delay loops, doubling loop density and generating compound harmonic combinations on every repeat.
    - *Functional:* Creates the richest, densest, most symphonic Eventide-style ambient shimmer cloud — extraordinary when Voice 1 is `+7` (fifth) and Voice 2 is `+12` (octave), causing tails to blossom into sparkling chords of fifths, octaves, ninths, and upper harmonics. Because summed feedback gains energy faster than `DUAL`, keep `Feedback 1/2` moderately lower (`20–40 %`) to avoid runaway buildup.
  - **`PING-PONG`** (`ordinal="2"`):
    - *Technical:* Cross-fed alternating feedback matrix: Voice 1's output routes back exclusively into Voice 2's shifter/delay input, and Voice 2's output routes back exclusively into Voice 1's input, bouncing consecutive repeats back and forth between the two voices.
    - *Functional:* Delivers animated left-right stereo bounce when `Pan 1 = -100` and `Pan 2 = +100`. Also unlocks an ingenious harmonic trick: setting `Shift 1 = +12` and `Shift 2 = -12` makes echoes ping-pong between octave-up and unison/octave-down without ever spiraling infinitely upward into shrill frequencies, while setting both to `+12` climbs alternately left-right-left-right into the clouds.

#### `PITCH_DIRECTION` (Label: `"Direction"`, pid=56)
- **TECHNICAL:** Two-option granular playback-direction switch (`FORWARD`, `REVERSE`) determining whether each captured audio slice (`PITCH_SPLICE1`/`PITCH_SPLICE2`) is read chronologically start-to-end or reversed end-to-start prior to pitch shifting and feedback delay.
- **FUNCTIONAL:** Instantly flips the sonic personality of Crystal Echoes between crisp, rhythmic forward-shifted granular echoes (`FORWARD`) and the legendary Eventide H3000 backward-blooming crystalline shimmer (`REVERSE`).
- **INTERDEPENDENCIES:** Couples tightly with `PITCH_SPLICE1`/`PITCH_SPLICE2` (in `REVERSE`, each slice must fill before playing backward, so longer splices yield longer reverse swells and proportionally longer onset latency), `PITCH_XFADE`/`PITCH_XFADETYPE` (critical in `REVERSE` to tame abrupt reversed pick attacks at grain boundaries), and `PITCH_DIFFMIX`.
- **ENUM VALUES:**
  - **`FORWARD`** (`ordinal="0"`):
    - *Technical:* Plays each captured audio granule chronologically forward while applying pitch shifting, crossfading, delay, and feedback regeneration.
    - *Functional:* Preserves crisp, natural pick attacks and immediate rhythmic feel with zero backward-tape lag — ideal for harp-like ascending octave echoes, rhythmic tempo-synced crystal delays, and sparkling ambient arpeggios that stay tightly articulated behind clean or crunch picking.
  - **`REVERSE`** (`ordinal="1"`):
    - *Technical:* Reverses sample playback order within each individual splice window while retaining the overall forward timeline of successive windows, inverting sharp note attacks into backward-crescendoing swells.
    - *Functional:* The iconic Eventide H3000 "Crystals" shimmer sound (Brian Eno / Daniel Lanois / U2). Dissolves harsh guitar pick clicks into haunting, floating, backward-blooming crystalline halos — pair with `Splice 1/2 = 250–500 ms`, `Xfade = 35–55 %`, `Xfadetype = HANN`, and `Shift = +12` for effortless ambient cinema.

---

### B. Crystal Echoes — All-Pass Diffusion Stage

#### `PITCH_DIFFMIX` (Label: `"Diffusion"`, pid=109)
- **TECHNICAL:** Continuous linear wet-mix control spanning `0` to `100 %` (`step = 0.1 %`) blending an all-pass diffusion network into the Crystal Echoes wet signal path to disperse sharp splice and pick transients into dense, reverberant energy.
- **FUNCTIONAL:** Acts as the master **"crystal delay-to-shimmer reverb" morph control**. At `0 %`, the diffuser is bypassed so individual reversed or forward grains articulate cleanly and rhythmically — best for distinct rhythmic crystal bounces and percussive glitch echoes. Moderate values (`25–50 %`) take the sharp glassy edge off splice boundaries while preserving unmistakable cascading crystal sparkle. High values (`60–100 %`) blur discrete repeats completely into a lush, continuous, cathedral-like shimmer pad that can stand in for an entire dedicated Reverb block.
- **INTERDEPENDENCIES:** **Master gate for `PITCH_DIFFTIME`**: when `Diffusion = 0 %`, `Diffusion Time` has **zero audible effect**. Amplifies strongly with `PITCH_FEEDBACK1`/`PITCH_FEEDBACK2` and `PITCH_FBTYPE` (especially `BOTH`), because re-circulating echoes grow progressively silkier and denser on every pass. Pair high `Diffusion` (`> 50 %`) with `PITCH_LPFREQ` High Cut (`3500–5500 Hz`) and `PITCH_HPFREQ` Low Cut (`150–300 Hz`) so cascading octave washes never turn brittle or muddy.

#### `PITCH_DIFFTIME` (Label: `"Diffusion Time"`, pid=110)
- **TECHNICAL:** Continuous linear scaling control spanning `0` to `100 %` (`step = 0.1 %`) setting the internal delay-length scale of the Crystal Echoes all-pass diffusion network, determining the temporal spread over which transients are smeared.
- **FUNCTIONAL:** Tunes the **size, density, and bloom time** of the diffused crystal halo. Short settings (`5–25 %`) impart tight, compact transient softening that keeps rhythmic crystal timing intact while eliminating brittle clicks. Medium settings (`35–65 %`) yield lush, balanced studio shimmer pads with smooth sustain. High settings (`70–100 %`) stretch reflections across a vast, slow-blooming cavernous cloud — breathtaking on slow ambient chord swells, though prone to smearing rapid chord changes if pushed too high alongside long feedback.
- **INTERDEPENDENCIES:** **Strictly gated by `PITCH_DIFFMIX`** (completely inaudible when `Diffusion = 0 %`). Bridges rhythmic gaps created by long `PITCH_SPLICE1/2` or `PITCH_DELAY1/2` values so widely spaced grains fuse into unbroken pad sustain.

---

### C. 16-Step Arpeggiator — Sequencer Transport, Timing & Pattern Pitch Steps

#### `PITCH_NUMSTEPS` (Label: `"Numsteps"`, pid=73)
- **TECHNICAL:** Discrete integer pattern-length selector (`numeric_enum`, `2` to `16`) specifying how many sequential pitch stages (`PITCH_STEP1` through `PITCH_STEP[Numsteps]`) comprise one complete cycle of the Arpeggiator sequencer before looping back to `Step 1` or stopping.
- **FUNCTIONAL:** Determines the **rhythmic meter and melodic phrasing length** of your arpeggio. Set `2` for classic synth octave-pumping basslines (`0, +12`); `3` for rolling triplet/waltz triads; `4` for textbook 16th-note 1-beat chord arpeggios; `5` or `7` for mesmerizing polymetric prog cycles against 4/4 grooves; `6` for compound 6/8 or sextuplet sweeps; `8` for classic one-bar ascending/descending synth-pop and neo-classical runs; and `12–16` for extended two-bar melodic themes, call-and-response figures, and intricate modular-style sequences.
- **INTERDEPENDENCIES:** **Master gate for `PITCH_STEP1`–`PITCH_STEP16`**: only steps `1` through `Numsteps` play (steps beyond `Numsteps` are ignored until `Numsteps` is raised). Defines the exact domain over which `PITCH_AMPSHAPE`/`PITCH_AMPALPHA` and `PITCH_PANSHAPE`/`PITCH_PANALPHA` compute one envelope cycle, and determines overall cycle duration together with `PITCH_TEMPO` (`cycle_duration = Numsteps × step_subdivision`) and `PITCH_NUMREPEATS`.

#### `PITCH_NUMREPEATS` (Label: `"Numrepeats"`, pid=74)
- **TECHNICAL:** Discrete integer repeat-count selector (`numeric_enum`, `1` to `31` in the authoritative FW 13.00 catalog) determining how many complete passes through `Step 1 .. Step Numsteps` play after each Arpeggiator trigger. In FM9-Edit and the Fractal Audio Blocks Guide, the top setting (`31` in the `1..31` encoding; see §6) acts as **`INFINITE`** continuous looping until stopped or re-triggered.
- **FUNCTIONAL:** Separates **controlled one-shot melodic bursts** from **continuous hypnotic sequencer beds**. Set `Numrepeats = 1` (paired with `PITCH_THRESH` auto-triggering) so every picked note fires a crisp, single-pass arpeggio flourish or harp run and then stops cleanly without cluttering your next chord! Use `2–4` for structured multi-bar rhythmic echoes and fills. Set to maximum (`31` / `INFINITE`) for endless trance/synthwave arpeggios, sustained drone patterns, and continuous ambient chord animations that cycle nonstop as long as your note rings out.
- **INTERDEPENDENCIES:** Directly multiplies `PITCH_NUMSTEPS` (`total_steps = Numsteps × Numrepeats`). Resets to zero whenever `PITCH_ARPRUN` toggles `OFF` or whenever an incoming note crosses `PITCH_THRESH` (when `Threshold > -100 dB`).

#### `PITCH_ARPRUN` (Label: `"Arprun"`, pid=75)
- **TECHNICAL:** Two-option transport and reset switch (`OFF`, `ON`) enabling, halting, and resetting the Arpeggiator's step counter and repeat counter back to `Step 1`. Fully modifier-assignable (Footswitch, Control Switch, Envelope Follower, LFO, or Expression Pedal).
- **FUNCTIONAL:** Master start/stop/reset trigger for the 16-step pitch sequencer. Leave `ON` for always-ready continuous or note-triggered arpeggios; map a momentary Control Switch or Expression Pedal switch to `Arprun` to fire dead-tight rhythmic arpeggio bursts on exact downbeats and snap deterministically back to `Step 1` on release.
- **INTERDEPENDENCIES:** Works jointly with `PITCH_THRESH` (`Threshold`, `-100..0 dB`): when `Arprun = ON` and `Threshold = -100 dB` (`OFF`), the sequencer runs freely in continuous sync; raising `Threshold` (e.g., `-50` to `-35 dB`) hands start/reset triggering to your picking dynamics so each new picked phrase automatically restarts from `Step 1` and resets when you stop playing. Turning `Arprun = OFF` overrides `Threshold` and halts/resets the sequencer immediately.
- **ENUM VALUES:**
  - **`OFF`** (`ordinal="0"`):
    - *Technical:* Stops the sequencer clock immediately and resets both step pointer (`Step 1`) and repeat count (`0`).
    - *Functional:* Use to halt/reset arpeggiation cleanly between song sections, or as the off-state of a momentary footswitch/modifier so every press launches cleanly right on `Step 1`.
  - **`ON`** (`ordinal="1"`):
    - *Technical:* Arms and runs the Arpeggiator clock at the rhythmic subdivision set by `PITCH_TEMPO` (running continuously when `Threshold` is off, or firing for `Numrepeats` cycles each time input exceeds `Threshold`).
    - *Functional:* Standard active operating state for both nonstop synth arpeggiators (`Numrepeats = 31`/Infinite) and touch-triggered one-shot melodic runs (`Threshold` active).

#### `PITCH_TEMPO` (Label: `"Tempo"`, pid=76)
- **TECHNICAL:** 78-option rhythmic subdivision enum (`1/64 TRIP` through `63/64`, covering straight, dotted, triplet, and fractional 64th divisions; `min=1, max=78` — **contains no `NONE` option**) locking each Arpeggiator step duration strictly to the FM9's global/preset Tempo (BPM) or incoming MIDI Clock.
- **FUNCTIONAL:** Sets the **rhythmic speed and musical groove** of the sequencer. Fast values (`1/32`, `1/16 TRIP`, `1/16`) create classic bubbling '80s synth-pop arpeggios, shimmering harp runs, and chiptune trills; medium values (`1/8 TRIP`, `1/8`, `1/8 DOT`) drive grooving melodic patterns, U2-style dotted-eighth pitch bounces, and tight funk/prog riffs; slow values (`1/4`, `1/2`, `1/1`) morph sustained guitar chords into slow, evolving harmonic shifts or ambient chordal beds.
- **INTERDEPENDENCIES:** **Sole speed control for the Arpeggiator** (no manual ms/Hz override exists). Scales total pattern duration alongside `PITCH_NUMSTEPS` (`bar_length = Numsteps × Tempo`). Interacts closely with `PITCH_GLIDE`: keep `Glide` fast (`1–20 ms`) at rapid `1/16`–`1/32` tempos so pitch reaches each target note crisply before the next step triggers, or push `Glide` to `40–150 ms` at `1/8`–`1/4` tempos for lush portamento analog-synth pitch slides.

#### `PITCH_STEP1` through `PITCH_STEP16` (Labels: `"Step 1"` .. `"Step 16"`, pids=77..92)
- **SHARED TECHNICAL MECHANICS:** Sixteen discrete integer pitch-offset controls (`numeric_enum`, `-24` to `+24`, 49 integer positions each) programming the exact interval shift executed on steps `1` through `16` of the Arpeggiator sequencer. **Critical Dual-Mode Mapping (per Fractal Audio Blocks Guide):** The harmonic meaning of each integer offset is governed directly by `PITCH_SCALE`!
  - **Diatonic / Intelligent Mode** (`PITCH_SCALE` set to any musical scale such as `IONIAN MAJ`, `AEOLIAN MIN`, `DORIAN`, `PENTA. MIN`, `HARM. MINOR`, `CUSTOM`, etc.): Each step value shifts intelligently by **diatonic scale degrees** relative to `PITCH_KEY`, `PITCH_SCALE`, and the detected input pitch (e.g., in a 7-note Major/Minor scale, `0` = unison/root, `+2` = diatonic 3rd, `+4` = diatonic 5th, `+7` = +1 octave, `+14` = +2 octaves, automatically adapting major/minor 3rds and 7ths as you move across fretboard notes in key!).
  - **Chromatic / Fixed Semitone Mode** (`PITCH_SCALE = CHROMATIC`): Each step value shifts by **exact fixed chromatic semitones** (`-24` to `+24` semitones = ±2 full octaves, e.g., `0, +4, +7, +12` for a fixed Major triad, `0, +3, +7, +10` for a fixed minor 7th, or `-12, 0, +12, +24` for pure octave leaps) independent of key — which also allows clean arpeggiation of power chords and polyphonic intervals without single-note diatonic tracking glitches.
- **SHARED INTERDEPENDENCIES:** Each step `k` (`1..16`) is strictly **gated by `PITCH_NUMSTEPS >= k`** (steps `1` and `2` are always active since `Numsteps` minimum is `2`; steps `3..16` activate only when `Numsteps` reaches or exceeds their index). Governed by `PITCH_KEY`, `PITCH_SCALE` (diatonic degrees vs. `CHROMATIC` semitones), `PITCH_CUSTOMSCALE1/2` (if `Scale = CUSTOM`), `PITCH_TEMPERAMENT`, `PITCH_QUANTIZE`, `PITCH_GLIDE` (portamento transition speed between consecutive steps), `PITCH_SOURCE`, and `PITCH_TRACKMODE`/`PITCH_TRACKING`. Volume and stereo placement of step `k` are weighted dynamically by `PITCH_AMPSHAPE`/`PITCH_AMPALPHA` and `PITCH_PANSHAPE`/`PITCH_PANALPHA`.
- **PER-STEP SLOT ROLES (`PITCH_STEP1` .. `PITCH_STEP16`):**
  - **`PITCH_STEP1`** (`"Step 1"`, pid=77): Always-active downbeat anchor (`Numsteps >= 2`). Executes instantaneously upon `Arprun = ON` or `Threshold` note trigger. Usually set to `0` (unison) to ground the played root note on beat 1, or offset (`-12`, `+7`, `+12`) for instant octave-jump intros and inverted chord launches.
  - **`PITCH_STEP2`** (`"Step 2"`, pid=78): Always-active second rhythmic slot (`Numsteps >= 2`). Completes minimal 2-step synth octave-toggle or trill patterns (`0, +12` or `0, -12`) and defines the initial melodic direction (ascending vs. descending) of longer arpeggios.
  - **`PITCH_STEP3`** (`"Step 3"`, pid=79): Active when `Numsteps >= 3`. Completes 3-step waltz/triplet triads (e.g., diatonic `0, +2, +4` or chromatic `0, +4, +7`) and forms the harmonic 5th/pivot tone of classic 4-step and 8-step arpeggio figures.
  - **`PITCH_STEP4`** (`"Step 4"`, pid=80): Active when `Numsteps >= 4`. Completes textbook 4-step 16th-note 1-beat chord arpeggios (`0, +2, +4, +7` diatonic; `0, +3, +7, +12` chromatic) or creates a classic 4-step root-3rd-5th-3rd bounce (`0, +2, +4, +2`).
  - **`PITCH_STEP5`** (`"Step 5"`, pid=81): Active when `Numsteps >= 5`. Unlocks asymmetric 5-step prog/polyrhythmic loops against 4/4 beats, or launches the upper-octave extension (`+7`/`+9` diatonic or `+12`/`+14` chromatic) and turnaround peak of 6-to-8-step patterns.
  - **`PITCH_STEP6`** (`"Step 6"`, pid=82): Active when `Numsteps >= 6`. Completes 6-step compound 6/8 or sextuplet up-and-down triad arches (`0, +2, +4, +7, +4, +2`) and bridges the upper crest into the descent of 8-step melodies.
  - **`PITCH_STEP7`** (`"Step 7"`, pid=83): Active when `Numsteps >= 7`. Completes odd-meter 7-step hypnotic polymetric patterns or supplies the penultimate melodic step leading back down toward the turnaround in 8-step one-bar runs.
  - **`PITCH_STEP8`** (`"Step 8"`, pid=84): Active when `Numsteps >= 8`. Completes classic 8-step half-bar/full-bar synth-pop and neo-classical arpeggio cycles (typically returning to the 3rd, 5th, or leading tone so the loop resolves smoothly back into `Step 1`).
  - **`PITCH_STEP9`** (`"Step 9"`, pid=85): Active when `Numsteps >= 9`. Opens the second half (bar 2 / answer phrase) of extended 12–16-step melodies — ideal for transposing the motif up an octave (`+7`/`+12`), shifting to a pedal note, or introducing rhythmic call-and-response variation.
  - **`PITCH_STEP10`** (`"Step 10"`, pid=86): Active when `Numsteps >= 10`. Continues the second-half answer phrase of 10–16-step sequences, commonly outlining the upper harmonic color tone (9th, 11th, or inverted 3rd) in extended synth and harp patterns.
  - **`PITCH_STEP11`** (`"Step 11"`, pid=87): Active when `Numsteps >= 11`. Advances extended 11–16-step sequences through mid-phrase harmonic motion, syncopated accents, or two-octave ascending climbs.
  - **`PITCH_STEP12`** (`"Step 12"`, pid=88): Active when `Numsteps >= 12`. Completes 12-step compound-time (12/8 or triplet-sixteenth) full-bar sweeps and marks the three-quarter structural pivot inside 16-step two-bar sequences.
  - **`PITCH_STEP13`** (`"Step 13"`, pid=89): Active when `Numsteps >= 13`. Initiates the final quarter-bar turnaround of a 16-step sequence — commonly used for peak climax notes (`+14`/`+24`) or descending cascade launches back toward the root.
  - **`PITCH_STEP14`** (`"Step 14"`, pid=90): Active when `Numsteps >= 14`. Shapes the late-bar cadence in 14–16-step patterns, stepping gracefully through chord tones or syncopated octave drops.
  - **`PITCH_STEP15`** (`"Step 15"`, pid=91): Active when `Numsteps >= 15`. Sets up the final pre-turnaround tension tone (such as the 7th, 5th, or 2nd) right before the 16-step loop closes.
  - **`PITCH_STEP16`** (`"Step 16"`, pid=92): Active only at full pattern length (`Numsteps = 16`). Serves as the closing pickup/turnaround note of a complete 16-step sequence, resolving cleanly back into `Step 1` on infinite loops or delivering the final lingering tail note on one-shot runs.

---

### D. 16-Step Arpeggiator — Procedural Amplitude & Stereo Pan Shapers

#### `PITCH_AMPSHAPE` (Label: `"Ampshape"`, pid=93)
- **TECHNICAL:** Six-option procedural amplitude-envelope generator (`CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `SINE`) applying per-step volume weights across active steps `1 .. Numsteps` during each Arpeggiator cycle. *(Note: Unlike Megatap's 7-option `Ampshape`, the FM9 Pitch Arpeggiator omits `COSINE`.)*
- **FUNCTIONAL:** Injects human dynamics, swelling swells, plucked decay, and rhythmic phrasing into sequenced arpeggios so patterns breathe musically instead of firing at stiff machine-gun uniformity.
- **INTERDEPENDENCIES:** Directly paired with `PITCH_AMPALPHA` (`0..100 %`; at `Ampalpha = 0 %`, volume remains flat regardless of `Ampshape`), spans the active step count set by `PITCH_NUMSTEPS`, and multiplies with overall wet loudness (`PITCH_MIX`, `PITCH_LEVEL`).
- **ENUM VALUES:**
  - **`CONSTANT`** (`ordinal="0"`):
    - *Technical:* Applies flat, equal gain to every active step `1 .. Numsteps`.
    - *Functional:* Default setting for classic analog-synth step sequencers, electronic bass pulses, and punchy melodic hooks where every note needs uniform presence.
  - **`INCREASING`** (`ordinal="1"`):
    - *Technical:* Monotonically ramps step volume upward from softest at `Step 1` to loudest at `Step Numsteps`, with steepness controlled by `Ampalpha`.
    - *Functional:* Builds rising crescendo arpeggios and dramatic reverse-feel swells that peak sharply on the final step — especially compelling on one-shot (`Numrepeats = 1–2`) triggered runs.
  - **`DECREASING`** (`ordinal="2"`):
    - *Technical:* Monotonically attenuates step volume downward from loudest at `Step 1` to quietest at `Step Numsteps`, with slope shaped by `Ampalpha`.
    - *Functional:* Emulates natural plucked-harp or echoing-delay decay so the downbeat rings assertively while trailing arpeggio notes recede gently behind your dry guitar.
  - **`UP / DOWN`** (`ordinal="3"`):
    - *Technical:* Unimodal arch envelope starting soft at `Step 1`, peaking in loudness at the midpoint of `Numsteps`, and tapering back down symmetrically toward the final step.
    - *Functional:* Tailored for ascending-and-descending arpeggio arches (`8–16` steps) and ambient breathing pads so volume blossoms naturally with the high apex note and relaxes on the descent.
  - **`DOWN / UP`** (`ordinal="4"`):
    - *Technical:* Inverted trough envelope starting loud at `Step 1`, dipping to minimum loudness mid-cycle, and swelling back up loudly toward `Step Numsteps`.
    - *Functional:* Punches both the downbeat and the turnaround pickup while ghosting mid-cycle notes — great for syncopated rhythmic pockets and dramatic call-and-response grooves.
  - **`SINE`** (`ordinal="5"`):
    - *Technical:* Smooth sinusoidal amplitude modulation cycling across steps `1 .. Numsteps` with intensity and rate governed by `Ampalpha`.
    - *Functional:* Adds hypnotic, rolling tremolo-like phrasing across longer `8–16`-step patterns so repetitive sequences shimmer and breathe organically.

#### `PITCH_AMPALPHA` (Label: `"Ampalpha"`, pid=94)
- **TECHNICAL:** Linear curve-depth and acceleration control spanning `0` to `100 %` (`step = 0.1 %`) scaling the intensity, steepness, or oscillation contrast of the volume contour selected by `PITCH_AMPSHAPE` (`0 %` = flat/no modulation; `100 %` = maximum steepness/contrast).
- **FUNCTIONAL:** Balances subtle musical phrasing against bold dynamic gating. At `0 %`, dynamic shaping is neutralized completely. Moderate values (`30–60 %`) yield natural, touch-sensitive decay on `DECREASING` or graceful breathing swells on `UP / DOWN`. Pushing `75–100 %` creates extreme dynamic accents where low-weight steps drop nearly to whispers and peak steps leap boldly forward.
- **INTERDEPENDENCIES:** Directly gated by `PITCH_AMPSHAPE` (no audible effect when `Ampshape = CONSTANT`; conversely, `Ampalpha = 0 %` flattens every non-constant shape). Higher `PITCH_NUMSTEPS` (`8–16`) resolves smooth `SINE` and arch contours far more cleanly than `2–4` steps.

#### `PITCH_PANSHAPE` (Label: `"Panshape"`, pid=95)
- **TECHNICAL:** Six-option procedural stereo panning-trajectory generator (`CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `SINE`) computing per-step left-to-right stereo coordinates across active steps `1 .. Numsteps`.
- **FUNCTIONAL:** Animates sequenced arpeggios across the stereo panorama — from rock-solid centered bass pulses to wide left-to-right keyboard sweeps, returning panoramic arcs, or lively alternating left-right ping-pong bounces.
- **INTERDEPENDENCIES:** Directly paired with `PITCH_PANALPHA` (static pan knob under `CONSTANT`; sweep depth/rate under moving shapes), evaluated over `PITCH_NUMSTEPS`, and positioned upstream of master block `PITCH_PAN` (`Balance`). Audible only in stereo routing/monitoring (sums to mono if collapsed downstream).
- **ENUM VALUES:**
  - **`CONSTANT`** (`ordinal="0"`):
    - *Technical:* Anchors all active steps `1 .. Numsteps` at one fixed stereo pan coordinate set directly by `PITCH_PANALPHA` (`0 %` = hard left, `50 %` = center, `100 %` = hard right).
    - *Functional:* Ideal for tight, mono-compatible synth bass arpeggios (`Panalpha = 50 %`), or for parking a sequenced harmony layer cleanly to one side of a stereo mix (`Panalpha = 20 %` or `80 %`).
  - **`INCREASING`** (`ordinal="1"`):
    - *Technical:* Sweeps per-step stereo placement smoothly from left toward right across steps `1 .. Numsteps` at a depth/curve governed by `Panalpha`.
    - *Functional:* Classic "piano-keyboard" left-to-right sweep that pairs naturally with ascending arpeggio lines so low roots enter left and high shimmer notes sparkle right.
  - **`DECREASING`** (`ordinal="2"`):
    - *Technical:* Mirror sweep of `INCREASING`, panning consecutive steps progressively from right toward left across `1 .. Numsteps`.
    - *Functional:* Suits descending arpeggio runs or creates counter-sweeping stereo motion opposite a left-to-right delay or second Pitch block.
  - **`UP / DOWN`** (`ordinal="3"`):
    - *Technical:* Triangular panoramic arc sweeping steps from left toward right over the first half of `Numsteps` and gliding back toward left over the second half.
    - *Functional:* Pairs seamlessly with ascending-then-descending pitch arches so stereo motion travels out and returns cleanly to home base at the end of every cycle.
  - **`DOWN / UP`** (`ordinal="4"`):
    - *Technical:* Inverted triangular panoramic arc sweeping from right toward left through the midpoint of `Numsteps` and swinging back toward right by the final step.
    - *Functional:* Mirror out-and-back spatial motion to `UP / DOWN`; useful for contrasting scenes or opposing dual-Pitch stereo layering.
  - **`SINE`** (`ordinal="5"`):
    - *Technical:* Cyclical sinusoidal panning oscillation across steps `1 .. Numsteps` whose sweep width and alternation speed scale with `Panalpha`; near `Panalpha = 100 %`, consecutive steps bounce sharply back and forth between left and right extremes.
    - *Functional:* The premier choice for wide, kinetic stereo arpeggios — dial `Panalpha = 30–55 %` for gentle psychedelic weaving on 8–16-step ambient sequences, or push `Panalpha = 90–100 %` for vibrant left-right bouncing ping-pong triads!

#### `PITCH_PANALPHA` (Label: `"Panalpha"`, pid=96)
- **TECHNICAL:** Linear spatial control spanning `0` to `100 %` (`step = 0.1 %`) with dual behavior gated by `PITCH_PANSHAPE`: under `CONSTANT`, it operates as a direct static left-to-right pan knob (`0 %` left, `50 %` center, `100 %` right); under all moving shapes (`INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `SINE`), it scales stereo sweep depth, curvature, and alternation rate across `1 .. Numsteps`.
- **FUNCTIONAL:** On `CONSTANT`, keep at `50 %` for dead-center focus or offset left/right for asymmetric staging. On moving shapes, `0 %` collapses motion to center, `35–65 %` creates tasteful stereo width that stays cohesive in a band mix, and `85–100 %` unleashes wide-screen sweeps or hard left-right alternating ping-pong bounces (especially with `Panshape = SINE`).
- **INTERDEPENDENCIES:** Role flips completely depending on `PITCH_PANSHAPE` (`CONSTANT` static pan vs. moving trajectory intensity/rate). Interacts with `PITCH_NUMSTEPS` and sits upstream of output `PITCH_PAN` (`Balance`).

---

### E. Dual Detune — Fine Micro-Delay Controls (`0..250 ms`)

#### `PITCH_TIME1` (Label: `"Time 1"`, pid=97)
- **TECHNICAL:** High-resolution linear delay-time control spanning `0` to `250 ms` (`step = 0.1 ms` — ten times finer than `PITCH_DELAY1..4`'s `1 ms` step) setting the dedicated pre-delay / micro-delay time for **Voice 1** in the **`Dual Detune`** pitch type (per the Fractal Audio Blocks Guide, `Dual Detune` uses a `0–250 ms` range, whereas `Quad Detune`, `Crystal Echoes`, and `Dual Detune Delay` use the `0–2000 ms` `PITCH_DELAY1..4` controls).
- **FUNCTIONAL:** Core control for glossy **Eventide H3000 MicroPitch / '80s rack stereo widening**, Haas-effect doubling, and tight detuned slapback. At `0 ms`, detuned Voice 1 sits right on top of the dry pick attack (tightest chorus thickening, though susceptible to subtle comb-filtering if summed to mono). Dialing **`7–15 ms`** on `Time 1` (paired with an asymmetric `15–28 ms` on `Time 2`, `Detune 1 = +6..+9 cents`, `Detune 2 = -6..-9 cents`, panned hard L/R) instantly unlocks cavernous, phase-safe Eddie Van Halen / Michael Landau '80s studio doubling with crisp dry punch up the middle. Pushing `35–80 ms` yields lush, animated vintage studio doubling/chorus; pushing `90–250 ms` creates tight, spacious detuned slapback echoes.
- **INTERDEPENDENCIES:** Active specifically in **`Dual Detune`** (not used by Crystal Echoes or Arpeggiator; runs strictly in manual milliseconds with no Tempo sync). Works tightly alongside `PITCH_TIME2` (asymmetric L/R offsets avoid static mono cancellation), `PITCH_DETUNE1` (`±50 cents`), `PITCH_PAN1`, and `PITCH_LEVEL1`.

#### `PITCH_TIME2` (Label: `"Time 2"`, pid=98)
- **TECHNICAL:** High-resolution linear delay-time control spanning `0` to `250 ms` (`step = 0.1 ms`) setting the independent pre-delay / micro-delay time for **Voice 2** in the **`Dual Detune`** pitch type.
- **FUNCTIONAL:** Mirrors `PITCH_TIME1` for Voice 2 so you can sculpt asymmetric stereo micro-pitch delays. Setting `Time 2` roughly `8–15 ms` longer than `Time 1` (e.g., `Time 1 = 11.0 ms`, `Time 2 = 22.0 ms`, with opposing detune `+8` / `-8 cents` and hard L/R panning) produces huge, effortless three-dimensional stereo separation that still collapses cleanly to mono without hollow flanging. For tight stereo slapback doubling, try `Time 1 = 115 ms` and `Time 2 = 145 ms`.
- **INTERDEPENDENCIES:** Active specifically in **`Dual Detune`** (manual ms only, no Tempo sync). Pairs symmetrically or asymmetrically with `PITCH_TIME1`, `PITCH_DETUNE2`, `PITCH_PAN2`, and `PITCH_LEVEL2`.

---

## 4. Interactions Summary

1. **Crystal Echoes Granular Triangle (`DIRECTION` × `SPLICE1/2` × `XFADE`/`XFADETYPE`):**
   - `PITCH_STEMPO1`/`PITCH_STEMPO2` (`!= NONE`) **strictly override** manual `PITCH_SPLICE1`/`PITCH_SPLICE2`.
   - `PITCH_XFADE` (`0..100 %`) scales proportionally with the active splice length (`Splice 1/2` or `Stempo 1/2`) and uses the window curve chosen by `PITCH_XFADETYPE` (`HANN` for click-free silky ambient shimmer; `LINEAR` for crisper rhythmic crystal edges).
   - Switching `PITCH_DIRECTION` from `FORWARD` to `REVERSE` flips every slice backward, making `Splice 1/2` directly dictate both reverse-swell length and inherent grain fill latency.
2. **Shift-Inside-Feedback Cascading (`FBTYPE` × `SHIFT1/2` × `FEEDBACK1/2` × `LPFREQ`):**
   - Because Crystal Echoes wraps feedback *around* the crystal pitch shifters, non-zero `Shift 1/2` values compound on every repeat (`+12` climbs `+12 → +24 → +36...`).
   - `PITCH_FBTYPE` selects whether staircases stay isolated per side (`DUAL`), blend into dense multi-interval overtones (`BOTH`, requiring ~10–15% lower `Feedback 1/2` to prevent runaway buildup), or bounce alternating across channels (`PING-PONG` — where pairing `+12` on Voice 1 with `-12` on Voice 2 creates a non-runaway alternating octave/unison ping-pong!).
   - Always tame cascading upward shimmer with `High Cut Freq` (`PITCH_LPFREQ`, `3500–5500 Hz`) and `Low Cut Freq` (`PITCH_HPFREQ`, `150–300 Hz`).
3. **Diffusion Gating & Compound Smear (`DIFFMIX` → `DIFFTIME`):**
   - When `PITCH_DIFFMIX = 0 %`, `PITCH_DIFFTIME` is completely inaudible.
   - Always de-click grains via `PITCH_XFADE` + `HANN` *first*, then blend `PITCH_DIFFMIX` (`40–85 %`) and `PITCH_DIFFTIME` (`40–75 %`) to dissolve discrete crystal repeats into seamless reverb-like shimmer clouds.
4. **Arpeggiator Scale-Mode Dual Interpretation (`SCALE` × `STEP1..16`):**
   - `PITCH_NUMSTEPS` (`2..16`) **gates** `PITCH_STEP1..16` (steps above `Numsteps` are ignored).
   - With any musical `PITCH_SCALE` (`IONIAN MAJ`, `AEOLIAN MIN`, `DORIAN`, `PENTA. MIN`, `CUSTOM`), `STEP1..16` shift intelligently in **diatonic scale degrees** locked to `PITCH_KEY` (pick single notes cleanly). With **`PITCH_SCALE = CHROMATIC`**, `STEP1..16` shift in **exact fixed chromatic semitones** (`-24..+24`), enabling rigid triad/synth intervals and clean power-chord arpeggiation.
5. **Arpeggiator Transport, Tempo & Auto-Trigger Chain (`ARPRUN` × `THRESH` × `NUMREPEATS` × `TEMPO` × `GLIDE`):**
   - `PITCH_TEMPO` has **no `NONE` option** — Arpeggiator speed is always locked to FM9 global/preset Tempo or MIDI Clock.
   - With `PITCH_ARPRUN = ON` and `PITCH_THRESH` raised above `-100 dB` (`OFF`), every note exceeding threshold automatically restarts the pattern at `Step 1` and runs for `PITCH_NUMREPEATS` cycles (`1` = crisp one-shot flourish; `31` / `INFINITE` = continuous loop). Setting `PITCH_ARPRUN = OFF` stops and resets immediately.
   - Keep `PITCH_GLIDE` short (`1–20 ms`) at `1/16`–`1/32` tempos so steps speak cleanly on pitch.
6. **Procedural Amp & Pan Coupling (`AMPSHAPE`/`AMPALPHA` & `PANSHAPE`/`PANALPHA`):**
   - Both curves span `1 .. Numsteps`. `Ampalpha = 0 %` flattens every `Ampshape`; `Ampshape = CONSTANT` ignores `Ampalpha`.
   - On `Panshape = CONSTANT`, `Panalpha` acts as a static L–R pan knob (`50 %` = center); on `Panshape = SINE` with **`Panalpha = 100 %`**, consecutive steps alternate hard left and hard right for textbook stereo ping-pong.
7. **Parallel Wet-Only Safety Rules (Shared Pitch Block Mix Architecture):**
   - When placing Crystal Echoes on a parallel ambient lane alongside a dry shunt, set `Mix = 100 %` (and/or `Kill Dry = ON`), set `Bypass Mode = MUTE IN` (for spillover tails without `+6 dB` dry doubling) or `MUTE OUT` (hard cut) — **never `THRU`** — and balance wet cloud level via `Level` (`PITCH_LEVEL`).

---

## 5. Recipes

### Recipe 1: Eventide H3000 Reverse Crystals Shimmer (Classic Stereo Cloud)
*Source: Inspired by the Eventide H3000 "Crystals" algorithm and Fractal Audio / Leon Todd Crystal Echoes workflows.*
- `Type` = `Crystal Echoes`
- `Direction` = `REVERSE`
- `Shift 1` = `+12`
- `Shift 2` = `+12`
- `Detune 1` = `+7`
- `Detune 2` = `-7`
- `Splice 1` = `280 ms`
- `Splice 2` = `350 ms`
- `Stempo 1` = `NONE`
- `Stempo 2` = `NONE`
- `Xfade` = `45%`
- `Xfadetype` = `HANN`
- `Delay 1` = `380 ms`
- `Delay 2` = `520 ms`
- `Fbtype` = `DUAL`
- `Feedback 1` = `35%`
- `Feedback 2` = `35%`
- `Diffusion` = `55%`
- `Diffusion Time` = `50%`
- `Pan 1` = `-100`
- `Pan 2` = `+100`
- `Low Cut Freq` = `180 Hz`
- `High Cut Freq` = `4800 Hz`
- `Mix` = `32%`
- `Bypass Mode` = `MUTE FX IN`

**Why it works:** Asymmetric un-synced reverse splices (`280 ms` vs. `350 ms`) smoothed with `45%` `HANN` crossfades eliminate boundary clicks and hide rhythmic pulsing, while `±7 cents` detuning, `DUAL` feedback (`35%`), `55%` Diffusion, and a `4800 Hz` High Cut deliver the lush, non-piercing H3000 upward-octave shimmer halo behind clean or edge-of-breakup chords.

---

### Recipe 2: Cascading Fifths & Octaves Ambient Cloud (Parallel Wet-Only Pad)
*Source: Classic Eno/Lanois cascading-fifth shimmer architecture adapted for FM9 parallel routing.*
- `Type` = `Crystal Echoes`
- `Direction` = `REVERSE`
- `Shift 1` = `+7`
- `Shift 2` = `+12`
- `Detune 1` = `+5`
- `Detune 2` = `-5`
- `Splice 1` = `420 ms`
- `Splice 2` = `580 ms`
- `Stempo 1` = `NONE`
- `Stempo 2` = `NONE`
- `Xfade` = `65%`
- `Xfadetype` = `HANN`
- `Delay 1` = `500 ms`
- `Delay 2` = `680 ms`
- `Fbtype` = `BOTH`
- `Feedback 1` = `28%`
- `Feedback 2` = `28%`
- `Diffusion` = `80%`
- `Diffusion Time` = `75%`
- `Pan 1` = `-100`
- `Pan 2` = `+100`
- `Low Cut Freq` = `240 Hz`
- `High Cut Freq` = `4000 Hz`
- `Mix` = `100%`
- `Kill Dry` = `ON`
- `Level` = `-8.0 dB`
- `Bypass Mode` = `MUTE IN`

**Why it works:** Routing `+7` (fifth) and `+12` (octave) through `Fbtype = BOTH` sums both voices back into both loops so repeats blossom into symphonic multi-octave chord overtones, while `80%` Diffusion (`75%` Time) melts `420/580 ms` reverse slices into a seamless Reverb-free parallel pad with zero dry doubling (`Kill Dry = ON`, `MUTE IN`).

---

### Recipe 3: Forward Tempo-Synced Glitch-Crystal Ping-Pong (Non-Runaway ±Octave)
*Source: Exploits Fractal's `PING-PONG` cross-feedback interval cancellation (`+12` ↔ `-12`) with `FORWARD` `LINEAR` splices.*
- `Type` = `Crystal Echoes`
- `Direction` = `FORWARD`
- `Shift 1` = `+12`
- `Shift 2` = `-12`
- `Stempo 1` = `1/8`
- `Stempo 2` = `1/8 DOT`
- `Xfade` = `15%`
- `Xfadetype` = `LINEAR`
- `Dtempo 1` = `1/8`
- `Dtempo 2` = `1/8 DOT`
- `Fbtype` = `PING-PONG`
- `Feedback 1` = `42%`
- `Feedback 2` = `42%`
- `Diffusion` = `15%`
- `Diffusion Time` = `20%`
- `Pan 1` = `-100`
- `Pan 2` = `+100`
- `Low Cut Freq` = `140 Hz`
- `High Cut Freq` = `6500 Hz`
- `Mix` = `35%`

**Why it works:** `FORWARD` playback with crisp `15%` `LINEAR` crossfades and polyrhythmic `1/8` vs. `1/8 DOT` tempo-synced splices yields articulated, modern rhythmic glitch-crystals, while `PING-PONG` feedback routes Voice 1's `+12` bounce straight into Voice 2's `-12` shifter so echoes ricochet wide across stereo between high octave, unison, and sub-octave without spiraling into piercing frequencies.

---

### Recipe 4: Tempo-Synced 8-Step Diatonic Synth Arpeggio (A Minor Arch)
*Source: Fractal Audio Blocks Guide diatonic Arpeggiator architecture.*
- `Type` = `Arpeggiator`
- `Arprun` = `ON`
- `Tempo` = `1/16`
- `Numsteps` = `8`
- `Numrepeats` = `31` *(Infinite continuous loop)*
- `Key` = `A`
- `Scale` = `AEOLIAN MIN`
- `Step 1` = `0`
- `Step 2` = `2`
- `Step 3` = `4`
- `Step 4` = `7`
- `Step 5` = `9`
- `Step 6` = `7`
- `Step 7` = `4`
- `Step 8` = `2`
- `Ampshape` = `UP / DOWN`
- `Ampalpha` = `45%`
- `Panshape` = `UP / DOWN`
- `Panalpha` = `65%`
- `Glide` = `8 ms`
- `Threshold` = `-100.0 dB` *(OFF — free-running sync)*
- `Mix` = `55%`

**Why it works:** Setting `Scale = AEOLIAN MIN` maps `0, 2, 4, 7, 9` intelligently to scale degrees (root, 3rd, 5th, octave, 9th) that automatically adjust major/minor intervals as you play different single notes in A Minor, while paired `UP / DOWN` Amplitude and Pan shapes cause volume and stereo motion to swell smoothly toward the high `Step 5` apex and relax symmetrically on the descent.

---

### Recipe 5: Bouncing Ping-Pong Chromatic Triad Arpeggiator (Synth Pop / EDM)
*Source: Implements Fractal's `Scale = CHROMATIC` fixed-semitone sequencer + `Panshape = SINE` / `Panalpha = 100%` alternating L/R ping-pong rule.*
- `Type` = `Arpeggiator`
- `Arprun` = `ON`
- `Tempo` = `1/8`
- `Numsteps` = `4`
- `Numrepeats` = `31` *(Infinite)*
- `Scale` = `CHROMATIC`
- `Step 1` = `0`
- `Step 2` = `4`
- `Step 3` = `7`
- `Step 4` = `12`
- `Ampshape` = `CONSTANT`
- `Ampalpha` = `0%`
- `Panshape` = `SINE`
- `Panalpha` = `100%`
- `Glide` = `5 ms`
- `Mix` = `65%`

**Why it works:** Selecting `Scale = CHROMATIC` turns `Step 1..4` into exact fixed semitone intervals (`0, +4, +7, +12` = pure Major triad + octave — swap `Step 2 = 3` for minor) that stay rock-solid even on sustained power chords, while `CONSTANT` amplitude and `Panshape = SINE` at `Panalpha = 100%` launch every alternating 1/8th-note step hard left and hard right like a classic stereo hardware synth.

---

### Recipe 6: Rhythmic One-Shot Triggered Harp Flourish (Note-Threshold Auto-Run)
*Source: Fractal Audio Blocks Guide dynamic `Threshold` + `Numrepeats = 1` auto-trigger technique.*
- `Type` = `Arpeggiator`
- `Arprun` = `ON`
- `Threshold` = `-48.0 dB`
- `Tempo` = `1/16`
- `Numsteps` = `6`
- `Numrepeats` = `1`
- `Key` = `C`
- `Scale` = `IONIAN MAJ`
- `Step 1` = `0`
- `Step 2` = `2`
- `Step 3` = `4`
- `Step 4` = `7`
- `Step 5` = `9`
- `Step 6` = `14`
- `Ampshape` = `DECREASING`
- `Ampalpha` = `55%`
- `Panshape` = `INCREASING`
- `Panalpha` = `70%`
- `Glide` = `10 ms`
- `Mix` = `42%`

**Why it works:** Raising `Threshold` to `-48.0 dB` with `Numrepeats = 1` turns the Arpeggiator into a hands-free melodic flourish generator: every cleanly picked note triggers a single 6-step ascending two-octave harp sweep (`0 → +14` scale degrees) that glides smoothly from left to right (`Panshape = INCREASING`) while decaying gracefully (`Ampshape = DECREASING`) and stops cleanly until your next picked attack.

---

### Recipe 7: '80s H3000 MicroPitch Studio Doubler (`Dual Detune` Fine `Time 1/2`)
*Source: Classic Eventide H3000 MicroPitch / Eddie Van Halen & Michael Landau stereo rack widening adapted to FM9 `Dual Detune` (`0..250 ms` `Time 1/2`).*
- `Type` = `Dual Detune`
- `Detune 1` = `+8`
- `Detune 2` = `-8`
- `Time 1` = `11.0 ms`
- `Time 2` = `22.0 ms`
- `Pan 1` = `-100`
- `Pan 2` = `+100`
- `Level 1` = `100%`
- `Level 2` = `100%`
- `Low Cut Freq` = `120 Hz`
- `High Cut Freq` = `8500 Hz`
- `Mix` = `35%`
- `Bypass Mode` = `MUTE FX IN`

**Why it works:** Asymmetric fine micro-delays (`11.0 ms` left vs. `22.0 ms` right) paired with opposing `±8 cents` detune separate both wet voices cleanly from the dry center channel via the Haas effect, creating cavernous '80s studio width on crunch and lead tones without audible slapback echo or mono phase hollowing.

---

## 6. Source Discrepancies

- **`PITCH_TIME1` & `PITCH_TIME2` (`0..250 ms`) Split Placement:** In `fm9_docs_tooling.py`, `PITCH_TIME1` (pid=97) and `PITCH_TIME2` (pid=98) are partitioned into the `crystals_arp` split, whereas in the FM9 Pitch block UI and Fractal Audio Blocks Guide they are the dedicated fine-resolution (`0..250 ms`, `0.1 ms` step) delay-time controls for **`Dual Detune`** (not Crystal Echoes or Arpeggiator, which use `PITCH_DELAY1..2` `0..2000 ms` and `PITCH_SPLICE1..2` `1..2000 ms`). Documented accurately here so AI Tone Planners apply them strictly to `Dual Detune`.
- **`PITCH_NUMREPEATS` (`1..31` vs. `INFINITE`):** The authoritative FW 13.00 catalog encodes `PITCH_NUMREPEATS` as `numeric_enum` spanning `1..31`, whereas FM9-Edit and the Fractal Audio Blocks Guide display the top position as `INFINITE` (continuous looping).
- **`PITCH_STEP1..16` Scale Degrees vs. Semitones:** Casual forum summaries sometimes describe Arpeggiator steps strictly as chromatic semitones (`-24..+24`), while Blocks Guide excerpts describe them strictly as diatonic scale degrees. Per the official Fractal Audio Blocks Guide, **both** are true depending on `PITCH_SCALE`: musical scales map `Step 1..16` intelligently to **scale degrees**, whereas setting `Scale = CHROMATIC` maps `Step 1..16` directly to **exact chromatic semitones** (`-24..+24`).
- **Arpeggiator Step Count (`16` vs. `24`/`32`):** Some generic or legacy community summaries cite 24 or 32 arpeggiator steps (confusing Sequencer Controller's 32 stages or third-party units); on **FM9 FW 13.00**, the authoritative hardware Pitch Arpeggiator provides exactly **16 steps** (`PITCH_NUMSTEPS` `2..16`, `PITCH_STEP1`–`PITCH_STEP16`).
- **Arpeggiator `AMPSHAPE` & `PANSHAPE` (`6` options vs. Megatap's `7`):** Unlike the Megatap block (which includes `COSINE` alongside `SINE`), the FM9 FW 13.00 Pitch Arpeggiator exposes **6** options (`CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `SINE`).
- **Arpeggiator `PITCH_TEMPO` (`78` options, No `NONE`):** Unlike `PITCH_STEMPO1`/`PITCH_STEMPO2` (`79` options including `NONE`), `PITCH_TEMPO` (`min=1, max=78`) omits `NONE`, confirming Arpeggiator step speed is strictly Tempo-synced on FM9 FW 13.00.
- **2023 Blocks Guide Omissions:** Earlier Fractal Blocks Guide editions briefly summarize Crystal Echoes crossfading without detailing the FW 13.00 `PITCH_XFADETYPE` (`LINEAR` vs. `HANN`) enum selector or dedicated `PITCH_DIFFMIX`/`PITCH_DIFFTIME` Diffusion controls confirmed in the binary-mined FW 13.00 catalog.

---

## 7. Sources

1. **Fractal Audio Systems — Fractal Audio Blocks Guide (Pitch Block: Crystal Echoes, Arpeggiator & Dual Detune)** [Tier 1]  
   https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf
2. **Fractal Audio Systems — FM9 Owner's Manual** [Tier 1]  
   https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf
3. **Fractal Audio Wiki — Pitch Block (Crystal Echoes, Arpeggiator, Detune & Routing Reference)** [Tier 1]  
   https://wiki.fractalaudio.com/wiki/index.php?title=Pitch_block
4. **Fractal Audio Axe-Fx III Owner's Manual — Pitch Block Parameter Reference (ManualsLib)** [Tier 1]  
   https://www.manualslib.com/manual/1370891/Fractal-Audio-Axe-Fx-Iii.html
5. **Fractal Audio Community Forum — Pitch Block, Crystal Echoes & Arpeggiator Deep-Dives (Cliff Chase, Leon Todd, Cooper Carter, Simeon Harris)** [Tier 2]  
   https://forum.fractalaudio.com/
6. **Eventide Audio — H3000 Ultra-Harmonizer "Crystals" Algorithm Lineage & Reverse Granular Pitch-Delay Reference** [Tier 3]  
   https://www.eventideaudio.com/plug-ins/crystals/
