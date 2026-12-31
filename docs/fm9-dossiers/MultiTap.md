# FM9 Block Dossier: MultiTap (`MULTITAP`) — Firmware 13.00

- **Block Family:** `MULTITAP` (`MultiTap`, Grid label `MultDly`, Abbreviation `MTD`)
- **Hardware Platform:** Fractal Audio FM9 (Firmware `13.00`)
- **Instances / Channels:** `2` instances, `4` channels per instance
- **Core Algorithms:** `6` architectures (`MULTITAP_BASETYPE`, ordinals `0`–`5`)
- **Voiced Sub-types:** `39` factory presets (`MULTITAP_PRESETS`, ordinals `0`–`38`)
- **Controllable Parameters:** `117` controls (authoritative FW 13.00 catalog)
- **System Capabilities:** Supports preset **Spillover** (via `Bypass Mode = MUTE FX IN` or `MUTE IN`), independent per-tap and LFO Tempo sync (`79`-subdivision table), global `Mstr*` macro scalers (ideal Modifier/Expression targets), built-in Ducker, built-in Input Envelope Follower (auto-swell), Global Diffuser + Diffusion Mod LFO, per-line Comb Filters, Ring Modulators, Bandpass Filters, Chorus Modulation, and Cross-Feedback Matrix.

---

## 1. Overview

The **MultiTap** (Multitap Delay / Multi-Delay) block (`MULTITAP`, grid label `MultDly`, abbreviation `MTD`) is one of the deepest creative sound-design engines on the Fractal Audio FM9. Whereas a standard Delay block gives you one or two echo lines, MultiTap deploys **four independently controllable delay taps or delay lines** (up to `2,000 ms` each, manual or tempo-synced) across **six distinct core DSP topologies (`MULTITAP_BASETYPE`)**:

1. **Quad-Tap Delay** — Single multi-tap delay line with four read taps (`Time 1–4`, `Level 1–4`, `Pan 1–4`, `Feedback 1–4`) and per-tap resonant Bandpass filters situated **inside** the feedback loop.
2. **Quad Parallel Delay** — Four fully independent parallel delay lines, each equipped with its own Bandpass filter, Comb Filter, Ring Modulator, Chorus/Delay Mod LFO (`Drate`/`Ddepth`), plus a four-way **Cross-Feedback Matrix** (`Feedback 12`, `23`, `34`, `41`).
3. **Quad Series Delay** — Four delay lines chained sequentially end-to-end (compounding delay times along the chain while still outputting taps 1–4 individually), paired with selectable `Feedback Send` (`Fbksend`), cross-feedback routing, per-line Comb Filters, Ring Modulators, Bandpass Filters, and Chorus modulation.
4. **Diffusor** (*Quad Diffusor* / *Mono Diffuser*) — Four-stage coupled matrix with compound feedback that smears discrete transients into dense, Lexicon-like ambient washes and stereo pseudo-reverbs with modulated diffusion and LFO filtering.
5. **Quad Tape Delay** — Fractal's proprietary four-head magnetic tape delay engine featuring virtual **Motor Speed (`Speed`, `0.5–2.0`)** varispeed pitch-warping, tape saturation, wow/flutter modulation, selectable feedback head (`Fbksend`), and vintage multi-head space-echo feel.
6. **Quad-Tap Band Delay** — Structurally identical to **Quad-Tap Delay**, except the four per-tap Bandpass filters sit **outside** the feedback loop so repeating echoes do not progressively narrow and thin out on every pass.

Layered over those six engines are **39 factory-voiced Types (`MULTITAP_PRESETS`)**, a built-in sidechain **Ducker** (`Threshold`, `Atten`, `Release`), an **Input Envelope Follower** (`Envthresh`, `Envattack`, `Envrelease`) for hands-free violin/Holdsworth swells, a global **Input/Output Diffuser** with dedicated modulation (`Diffusion`, `Diffusion Time`, `Diffusion Mod Rate/Depth`), a **Wet EQ/Filter** section (`Low/High Cut` with `6–36 dB/OCT` slopes + programmable 9-mode Filter), **three primary modulation engines** (`LFO 1`, `LFO 2`, `Filter LFO`, plus per-line `Drate`/`Ddepth` chorus LFOs), and **12 global `Mstr*` scaling multipliers** that let a single expression pedal morph time, feedback, stereo width, filter frequency, resonance, comb depth, ring modulation, or chorus intensity across all four voices simultaneously.

**Hardware Lineage:** Rather than cloning a single stompbox, MultiTap fuses several landmark rack and pedal lineages inside one block:
- **Lexicon PCM70** (*Circular Delays*, *Panning Delays*) and **Lexicon MPX 1** (*Aerosol*) studio rack processors.
- **TC Electronic 1210** Spatial Expander + Stereo Chorus/Flanger (*1210*, *Quad Chorus*).
- **Yamaha UD-Stomp / Allan Holdsworth** 8-band/quad modulated delay clusters and swells (*A.H. Clean/Lead/Swell Short & Long*).
- **Keeley Electronics Halo** (Andy Timmons signature dual-echo cross-feedback pedal — recreated in *Aurora Delay* on the `Quad Parallel Delay` engine).
- **Roland RE-201 Space Echo**, **Meazzi Echomatic**, and **Binson Echorec** multi-head magnetic tape/drum delays (*Quad Tape Delay*, *Space Tape*, *Shadows Taps*, *Stereo Shadows*, *Dub Echo*).

**Signal Path (Conceptual FM9 FW 13.00 Topology):**
```text
Stereo Input ─► Input Select (L+R / LEFT / RIGHT)
                  ├─► Dry Path ───────────────────────────────────────────────────────┐
                  └─► Input Gain (0–100%)                                             │
                        ─► Input Envelope Follower (Envthresh / Envattack / Envrelease)
                        ─► Global Diffuser (Diffusion / Diffusion Time / Diff Mod LFO)│
                        ─► Core 4-Tap / 4-Line Engine (MULTITAP_BASETYPE 0..5):       │
                            • Taps/Lines 1–4: Time/Tempo, Level (±100%), Pan (±100)   │
                            • Regeneration: Feedback 1–4, Cross-Fbk 12/23/34/41,      │
                              or shared Feedback + Fbksend (Series / Quad Tape)       │
                            • Per-Tap/Line FX: Bandpass (Freq/Q + Filter LFO),        │
                              Comb Filters (Feedback/Feedforward), Ring Modulators,   │
                              Per-Line Chorus (Drate/Ddepth), LFO 1/2 (Quadrature),   │
                              Tape Motor Speed (Quad Tape), Wet Drive Saturation      │
                            • Global Scalers: Mstrtime/lvl/pan/freq/q/fdbk/rate/depth │
                              + Mstrcombtime/gain, Mstrringfreq/mix, Mstrdrate/ddepth │
                        ─► Wet EQ/Filters (Low/High Cut + 6–36 dB/OCT + 9-Mode Filter)│
                        ─► Wet Ducker (Threshold / Atten / Release, keyed by dry in)  │
                        └─► Mix (0–100%) / Kill Dry (OFF/ON) ◄────────────────────────┘
                              ─► Output Level (-80..+20 dB) & Balance/Pan (-100..+100)
                              ─► Bypass Mode (THRU / MUTE FX OUT / MUTE OUT / MUTE FX IN / MUTE IN)
```

---

## 2. Sub-types

### Core DSP Architectures (`MULTITAP_BASETYPE`, 6 options)

| Ordinal | Algorithm Type | Topology & Key Distinguishing Mechanics |
| :--- | :--- | :--- |
| `0` | **Quad-Tap Delay** | Single delay line with 4 independent read taps; per-tap Bandpass filters sit **inside** the feedback loop (compounding tonal narrowing each pass). |
| `1` | **Quad Parallel Delay** | 4 parallel independent delay lines with per-line Bandpass, Comb Filter, Ring Modulator, Chorus (`Drate`/`Ddepth`), and 4-way Cross-Feedback (`12/23/34/41`). |
| `2` | **Quad Series Delay** | 4 delay lines chained in series (times compound sequentially); exposes selectable `Fbksend` (`0–3`), cross-feedback, Comb Filters, Ring Mods, and Chorus. |
| `3` | **Diffusor** | 4-stage compound-feedback diffusion matrix smearing echoes into reverb-like washes with stereo spread and LFO filter animation. |
| `4` | **Quad Tape Delay** | Proprietary 4-head magnetic tape delay model with virtual `Speed` (`0.5–2.0`) pitch-warp motor control, shared `Feedback`/`Fbksend`, tape wow/flutter, and diffusion. |
| `5` | **Quad-Tap Band Delay** | Identical to **Quad-Tap Delay** except the 4 per-tap Bandpass filters sit **outside** the feedback loop, keeping sustained repeats fuller and cleaner. |

### Voiced Sub-types (`MULTITAP_PRESETS`, 39 total)

Per FW 13.00 hardware parameter-visibility mapping (`fm9_fw13_unified_catalog.json`), six subtypes are explicitly confirmed as `tab_vector_exact` on the **`Quad Tape Delay`** architecture (`Quad Tape Delay`, `Ambient Quad Tape`, `Ambient Tape Delay`, `Space Tape`, `Dub Echo`, and `Matterhorn`). All 39 voiced subtypes load their underlying `MULTITAP_BASETYPE` plus curated factory defaults:

1. **Quad-Tap Delay** (`ordinal="0"`) — Clean baseline template for the `Quad-Tap Delay` engine: four staggered read taps off one delay buffer with individual timing, level, pan, feedback, and in-loop bandpass filters. Reach for it as a blank canvas for custom rhythmic four-tap delays or classic rack multi-taps where you want successive repeats to narrow progressively in tone.
2. **Quad Parallel Delay** (`ordinal="1"`) — Baseline template for the `Quad Parallel Delay` engine, running four separate parallel delay lines each equipped with Bandpass, Comb Filter, Ring Modulator, Chorus (`Drate`/`Ddepth`), and Cross-Feedback (`12/23/34/41`). Reach for it when building ultra-wide stereo chorus/delay hybrids, Keeley Halo-style cross-feedback patches, or bespoke four-voice ambient rigs.
3. **Quad Series Delay** (`ordinal="2"`) — Baseline template for the `Quad Series Delay` engine, chaining four delay lines end-to-end so delay times cascade cumulatively while tapping out at each stage with selectable `Fbksend` routing. Reach for it for accelerating/compounding echo sequences, cascading ambient textures, and dense serial-feedback sound design.
4. **Quad Diffusor** (`ordinal="3"`) — Stereo four-stage diffusion matrix (`Diffusor` engine) that smears sharp pick attacks into a dense, billowing ambient cloud with true stereo spread and optional LFO filter sweep. Reach for it as a lush, lower-CPU reverb alternative, a shoegaze pad generator, or a seamless pre-reverb bloom behind clean and lead tones.
5. **Quad Tape Delay** (`ordinal="4"`) — Baseline four-head vintage magnetic tape delay (`Quad Tape Delay` engine, `tab_vector_exact`) modeled after classic multi-head tape decks with warm saturation, wow/flutter modulation, and real-time `Speed` (Motor Speed) pitch-warping. Reach for it for authentic multi-head analog tape bounce and expressive expression-pedal tape-speed dives.
6. **Quad Tap Band Delay** (`ordinal="5"`) — Baseline template for the `Quad-Tap Band Delay` engine, placing the four resonant Bandpass filters **outside** the feedback loop so repeats stay rich and articulate instead of thinning out exponentially. Reach for it when sculpting clear, color-coded frequency-band taps across the stereo field on sustained arpeggios or solos.
7. **Ambient Quad Tape** (`ordinal="6"`) — Spacious, atmospheric four-head tape voicing (`Quad Tape Delay` engine, `tab_vector_exact`) combining wide staggered playback heads, generous diffusion, lush modulation, and dark vintage tape high-cut damping. Reach for it for wide-screen ambient swells, post-rock chords, and dreamy stereo washes with warm tape grit.
8. **Ambient Tape Delay** (`ordinal="7"`) — Softer, smoother ambient tape-echo voicing (`Quad Tape Delay` engine, `tab_vector_exact`) tuned for gentle, reverb-adjacent tape trails that cradle your dry guitar without rhythmic distraction. Reach for it as an always-on ambient cushion for clean picking, worship pads, and singing edge-of-breakup leads.
9. **Circular Delays** (`ordinal="8"`) — Classic 1980s studio rotating-echo pattern that steps repeats in a continuous 360-degree stereo arc (`L → C → R → C`) with staggered pan/time/feedback interplay. Reach for it to add kinetic stereo motion around clean arpeggios, funk chords, and wide studio solo lines.
10. **Comb Filter Delay** (`ordinal="9"`) — Creative resonant delay engaging the per-line Comb Filters (`Combtype`, `Combtime 1–4`, `Combgain 1–4`, `Mstrcombgain`) inside the feedback structure to impart hollow, pitched, metallic, or flanger-like tube resonances onto each repeat. Reach for it for cinematic metallic percussion, robotic ambient drones, and exotic flanging echoes.
11. **Filtered Mod Band Delay** (`ordinal="10"`) — Animated four-band delay combining per-tap Bandpass filtering with active Filter LFO and delay modulation so echoes shimmer, chorus, and sweep across distinct frequency bands simultaneously. Reach for it on clean chord voicings, fusion comping, and synth-like psychedelic rhythms.
12. **Quad Chorus** (`ordinal="11"`) — Ultra-lush four-voice stereo chorus harnessing short modulated delay taps with quadrature LFO phasing (`0°/90°/180°/270°`) for deep, velvety 1980s rack-style modulation without heavy seasick pitch drift. Reach for it when you want wider, richer stereo dimension than a standard dual-voice Chorus block can deliver.
13. **Pealing Bells** (`ordinal="12"`) — Shimmering, clangorous ambient texture engaging the per-line Ring Modulators (`Ringfreq 1–4`, `Ringmix 1–4`) alongside staggered multi-tap repeats to transform strummed notes into cascading, bell-like metallic overtones. Reach for it for experimental intros, bell-chime swells, and sci-fi cinematic soundscapes.
14. **Rhythmic Bands** (`ordinal="13"`) — Syncopated rhythmic groove that maps each of the four taps to a distinct Bandpass center frequency (`Frequency 1–4`) and stereo pan, making every beat hop across both pitch-band timbre and stereo space. Reach for it on crisp funk/pop clean picking, rhythmic hooks, and studio-produced groove layers.
15. **MD Chorus** (`ordinal="14"`) — Classic Fractal Multi-Delay Chorus voicing (originating in early Axe-Fx Multi-Delay libraries) using tightly spaced modulated taps for liquid, glass-clear stereo thickening and lush clean chord shimmer. Reach for it for 1980s studio clean arpeggios and wide lead fattening with minimal pitch wobble.
16. **Mono Diffuser** (`ordinal="15"`) — Centered, mono-collapsed diffusion network (`Diffusor` lineage) that smears transients into a focused, dense reflection cloud right behind the dry guitar without spreading wide across the stereo field. Reach for it on mono rigs, tight centered room-thickening, or pre-amp/pre-cab vintage smear effects.
17. **1210** (`ordinal="16"`) — Modeled after the iconic **TC Electronic 1210 Spatial Expander + Stereo Chorus/Flanger**, pairing short cross-modulated micro-delays with phase-inverted stereo taps (`Level` polarity tricks and quadrature LFO motion) for huge 1980s LA-session stereo width. Reach for it (popularized in Leon Todd's Fractal tutorials) as a secret weapon on stereo cleans and wide soaring rock leads.
18. **Aerosol** (`ordinal="17"`) — Derived from the celebrated *Aerosol* preset of the **Lexicon MPX 1** studio multi-effects processor, combining finely diffused, subtly modulated multi-taps into an airy, mist-like spatial sheen. Reach for it when you want gossamer ambient polish and dimensional air around clean guitars without noticeable echo slaps.
19. **PCM Circular** (`ordinal="18"`) — Modeled after the legendary **Lexicon PCM70** *Circular Delays* algorithm, weaving smoothly diffused, modulated multi-tap echoes in a swirling stereo rotation around the dry signal. Reach for it for unmistakable 1980s studio rack ambience on cleans, ballads, and atmospheric leads.
20. **PCM Pan** (`ordinal="19"`) — Modeled after the **Lexicon PCM70** *Panning Delays* algorithm, delivering crisp, articulate multi-tap echoes fanned gracefully across left, center, and right with refined rack-grade modulation and sheen. Reach for it when you want the classic PCM70 panning bounce with slightly more rhythmic definition than *PCM Circular*.
21. **A.H. Clean Short** (`ordinal="20"`) — Inspired by fusion legend **Allan Holdsworth's** **Yamaha UD-Stomp** short clean presets: tightly clustered, lushly modulated multi-taps that wrap clean chord voicings in a rich, liquid, piano-like chorus halo. Reach for it for jazz-fusion chord melodies and dense harmonic extensions that need shimmer without washout.
22. **A.H. Clean Long** (`ordinal="21"`) — Extended-time sibling to *A.H. Clean Short* (Allan Holdsworth / **Yamaha UD-Stomp** lineage), stretching the multi-voice modulated cluster into a wider, deeper, lingering ambient stereo bed. Reach for it on spacious fusion clean passages and slow harmonic arpeggios.
23. **A.H. Lead Short** (`ordinal="22"`) — Allan Holdsworth / **Yamaha UD-Stomp**-inspired lead voicing utilizing tight, gently diffused, subtly detuned multi-taps to thicken smooth, horn-like overdrive leads and add 3D depth without obscuring rapid legato phrasing. Reach for it behind fluid fusion and modern shred leads.
24. **A.H. Lead Long** (`ordinal="23"`) — Longer-tail Allan Holdsworth / **Yamaha UD-Stomp** lead ambience, opening up tap timing and stereo modulation so sustained legato notes bloom onto a lush, floating stereo cushion. Reach for it on soaring instrumental ballads and expressive sustained solos.
25. **A.H. Swell Short** (`ordinal="24"`) — Modeled on Allan Holdsworth's signature **Yamaha UD-Stomp** chordal volume-swell patches, pairing dense modulated multi-taps and diffusion with the built-in Input Envelope Follower (`Envattack`) for quick, velvety bowed-synth blooms. Reach for it for fast ambient chord swells without needing a volume pedal.
26. **A.H. Swell Long** (`ordinal="25"`) — Cathedral-scale Holdsworth swell texture extending envelope attack and diffused multi-tap sustain so picked guitar chords transform into lush, seamless, synthesizer-like string pads. Reach for it on cinematic intros, ambient breakdowns, and lush chordal drones.
27. **Ya-Ya Delay** (`ordinal="26"`) — Expressive filter-modulated multi-tap voicing using resonant Bandpass taps swept by the Filter LFO (`Fltrate`, `Fltdepth`, `Fltphase`) to produce vowel-like "ya-ya" / talking auto-wah cadence across the repeats. Reach for it on funky rhythmic grooves, psychedelic lead accents, and quirky synth-guitar hooks.
28. **L-C-R-C** (`ordinal="27"`) — Classic studio **Left–Center–Right–Center** four-tap stereo sequence stepping echoes symmetrically across the soundstage (`Pan 1` hard left, `Pan 2` center, `Pan 3` hard right, `Pan 4` center). Reach for it whenever you want predictable, wide, rhythmic four-tap movement that translates cleanly in stereo mixes.
29. **Space Tape** (`ordinal="28"`) — Vintage multi-head tape echo (`Quad Tape Delay` engine, `tab_vector_exact`) evoking classic **Roland RE-201 Space Echo**-style warmth with saturated repeats, organic wow/flutter drift, darkened top-end, and spacious multi-head rhythm. Reach for it for dub, indie, psychedelic rock, and warm lo-fi stereo echo tails.
30. **Shadows Taps** (`ordinal="29"`) — Classic mono/focused rhythmic multi-head pattern inspired by **Hank Marvin (The Shadows)** and vintage multi-head tape/drum units (**Meazzi Echomatic / Binson Echorec** lineage), delivering the unmistakable galloping, cascading bounce of 1960s instrumental rock (*Apache*, *Wonderful Land*). Reach for it on bright Stratocaster clean melodies and vintage surf/instrumental tracks.
31. **Stereo Shadows** (`ordinal="30"`) — Wide stereo-panned modernization of *Shadows Taps*, distributing Hank Marvin–style multi-head galloping repeats across left and right channels while preserving the classic syncopated head spacing. Reach for it when you want iconic Shadows rhythmic bounce expanded into a lush modern stereo rig.
32. **Swing Ping** (`ordinal="31"`) — Grooving stereo ping-pong multi-tap voicing whose unequal tap spacing imparts a relaxed, triplet/swung feel as echoes bounce from left to right. Reach for it on blues shuffles, funk-soul grooves, and jazz-rock rhythms where stiff straight subdivisions sound too rigid.
33. **Dub Echo** (`ordinal="32"`) — Heavy, dark, band-limited reggae/dub tape delay (`Quad Tape Delay` engine, `tab_vector_exact`) tuned for aggressive saturation, deep regeneration, smoky low/high cut filtering, and live `Speed` / feedback dub-siren manipulation. Reach for it for skank chords, dub stabs, and expressive self-oscillating breakdowns.
34. **Aurora Delay** (`ordinal="33"`) — Fractal's acclaimed recreation of the **Keeley Electronics Halo** (Andy Timmons signature dual-echo pedal), built on the **`Quad Parallel Delay`** architecture with **Cross-Feedback (`Feedback 12..41`)**, dotted-eighth/quarter interlocking bounce, subtle diffusion, and warm tape-like modulation that melts into a glorious reverb-like "halo." Reach for it for singing modern rock leads and lush stereo clean arpeggios that need studio-grade ambience from a single block.
35. **Kilimanjaro** (`ordinal="34"`) — Expansive, high-altitude factory ambient voicing crafted for massive, towering stereo depth with spacious multi-tap staging, generous diffusion, and controlled frequency shaping so intricate chords stay clear beneath vast trails. Reach for it for epic post-rock, worship climaxes, and wide-screen ambient soundscapes.
36. **Camera Obscura** (`ordinal="35"`) — Dark, shadowy, heavily diffused factory ambient voicing that smears multi-tap echoes into an enigmatic, warm, modulated cinema-like wash. Reach for it for moody intros, atmospheric film-score textures, and brooding psychedelic chord beds.
37. **Strange Things** (`ordinal="36"`) — Retro-sci-fi / synthwave-inspired factory voicing weaving eerie modulation, evocative filtering/coloration, and spatial tap interplay into uncanny, otherworldly trails. Reach for it for vintage-80s synth-guitar atmospheres, dramatic transitions, and experimental ambient leads.
38. **Matterhorn** (`ordinal="37"`) — Alpine-scale ambient multi-head tape voicing (`Quad Tape Delay` engine, `tab_vector_exact`) combining spacious four-head tape echo geometry, lush diffusion, and organic tape wow/flutter modulation for huge, warm, echoing mountain washes. Reach for it when you want cavernous ambience anchored by organic magnetic-tape warmth rather than sterile digital reflections.
39. **Centaurus X-3** (`ordinal="38"`) — Cosmic, pulsar-inspired factory ambient voicing (named after the X-ray binary pulsar *Centaurus X-3*), pairing cyclical modulated multi-taps, rhythmic pulsing, and expansive spatial diffusion into evolving sci-fi soundscapes. Reach for it for hypnotic ambient drones, space-rock intros, and animated stereo textures.

---

## 3. Parameters

All **117** authoritative FW 13.00 parameters are documented below using exact `MULTITAP_*` symbols, organized into functional groups matching FM9-Edit's pages.

### A. Type & Core Architecture Selection

#### `MULTITAP_PRESETS` (Label: `"Type"`, pid=114)
- **TECHNICAL:** 39-option discrete voiced-preset selector (`0`–`38`, `Quad-Tap Delay` through `Centaurus X-3`). Loads both the underlying DSP architecture (`MULTITAP_BASETYPE`) and a complete factory calibration of tap times, tempos, levels, pans, feedback/cross-feedback, LFOs, filters, comb filters, ring modulators, chorus, diffusion, and tape physics.
- **FUNCTIONAL:** Always select `Type` first before dialing individual knobs. Choosing a preset close to your goal (*Aurora Delay*, *1210*, *PCM Circular*, *A.H. Swell Long*, *Quad Diffusor*, *Space Tape*, etc.) configures dozens of subtle interlocking parameters automatically so you only need to refine `Mix`, `Mstrtime`, `Mstrfdbk`, or EQ.
- **INTERDEPENDENCIES:** Automatically sets `MULTITAP_BASETYPE` and resets active tap/modulation/FX defaults to the chosen preset's baseline. Switching `MULTITAP_BASETYPE` afterward alters the engine topology and active parameter subset.

#### `MULTITAP_BASETYPE` (Label: `"Algorithm Type"`, pid=0)
- **TECHNICAL:** 6-option core DSP topology selector (`0`–`5`) determining how the four delay taps/lines are wired, whether bandpass filters sit inside or outside feedback, whether per-line comb filters/ring modulators/chorus/cross-feedback are active, or whether the block runs the coupled diffusion matrix or 4-head magnetic tape model.
- **FUNCTIONAL:** Normally set automatically by `MULTITAP_PRESETS`; change `Algorithm Type` manually when designing a custom multitap rig from scratch or converting a `Quad-Tap Delay` rhythm into a `Quad-Tap Band Delay` (to stop repeats from thinning out) or `Quad Parallel Delay` (to unlock per-line comb/ring/chorus/cross-feedback).
- **INTERDEPENDENCIES:** Master gating switch controlling which engine features and parameter groups are active (e.g., `Speed` applies to `Quad Tape Delay`; `Comb*`, `Ring*`, `Drate`/`Ddepth`, and `Feedback 12..41` serve `Quad Parallel` / `Quad Series`; `Fbksend` routes shared-loop feedback in `Quad Series` and `Quad Tape`).
- **ENUM VALUES:**
  - **`Quad-Tap Delay`** (`ordinal="0"`):
    - *Technical:* Single shared delay buffer (up to 2,000 ms) with four independent playback taps, bipolar tap levels/feedbacks/pans, dual LFOs, Filter LFO, Diffusion, Ducker, Envelope Follower, and per-tap Bandpass filters placed **inside** the feedback loop.
    - *Functional:* Go-to workhorse for classic rhythmic four-tap patterns, *L-C-R-C*, *PCM Pan*, and vintage-filtered echoes where repeats darken and narrow progressively on every feedback pass.
  - **`Quad Parallel Delay`** (`ordinal="1"`):
    - *Technical:* Four independent parallel delay lines with dedicated per-line Bandpass filters, Comb Filters, Ring Modulators, Chorus modulation (`Drate 1–4`, `Ddepth 1–4`), self-feedback (`Feedback 1–4`), and 4-way sequential Cross-Feedback (`Feedback 12`, `23`, `34`, `41`).
    - *Functional:* The deepest Swiss-army engine in the block — powers *Aurora Delay* (Keeley Halo), *1210*, *Quad Chorus*, *Comb Filter Delay*, and *Pealing Bells*, letting one block act as delay + chorus + comb/ring sound-design lab.
  - **`Quad Series Delay`** (`ordinal="2"`):
    - *Technical:* Four delay lines wired sequentially in series (Line 1 → Line 2 → Line 3 → Line 4, compounding delay durations along the chain while outputting taps 1–4), paired with selectable `Fbksend` (`0–3`), cross-feedback, Comb Filters, Ring Modulators, Bandpass filters, and Chorus.
    - *Functional:* Ideal for cascading, accelerating/compounding echo trains and thick serial-regeneration ambient washes where each tap inherits the cumulative filtering and modulation of earlier stages.
  - **`Diffusor`** (`ordinal="3"`):
    - *Technical:* Four-stage coupled all-pass/delay diffusion matrix with compound feedback, stereo output spread, Diffusion Mod LFO, and LFO-swept filtering that smears transients into continuous reverb-like density.
    - *Functional:* Choose when you want discrete echoes to vanish into lush, velvety *Quad Diffusor* or centered *Mono Diffuser* ambient clouds, faux-reverbs, and billowing pads.
  - **`Quad Tape Delay`** (`ordinal="4"`):
    - *Technical:* Proprietary four-head magnetic tape delay simulation featuring virtual `Speed` (`0.5–2.0`) motor control, shared `Feedback` with selectable tap `Fbksend`, LFO 1/2 wow and flutter modulation, tape saturation, and diffusion.
    - *Functional:* Powers *Quad Tape Delay*, *Ambient Quad Tape*, *Ambient Tape Delay*, *Space Tape*, *Dub Echo*, and *Matterhorn* — reach for it for warm vintage multi-head tape echo bounce and real-time expression-pedal varispeed pitch sweeps.
  - **`Quad-Tap Band Delay`** (`ordinal="5"`):
    - *Technical:* Identical four-tap architecture to `Quad-Tap Delay`, except the four per-tap resonant Bandpass filters (`Frequency 1–4`, `Q 1–4`) are routed **outside** (post-) the feedback loop rather than inside it.
    - *Functional:* Choose over `Quad-Tap Delay` whenever you want vibrant, distinct frequency-colored taps (*Rhythmic Bands*, *Filtered Mod Band Delay*) whose sustained repeats stay rich and full instead of thinning into a tiny resonant whistle after two echoes.

---

### B. Per-Tap / Per-Line Core Parameters (`1..4`)

#### `MULTITAP_TIME1`, `MULTITAP_TIME2`, `MULTITAP_TIME3`, `MULTITAP_TIME4` (Labels: `"Time 1"`..`"Time 4"`, pids=1..4)
- **TECHNICAL:** Linear delay-duration controls spanning `1` to `2000 ms` (`1 ms` steps) setting the individual delay buffer length of Tap/Line/Head `1`, `2`, `3`, and `4`. On `Quad Series Delay`, actual arrival times compound cumulatively down the serial chain (`T1`, `T1+T2`, `T1+T2+T3`, `T1+T2+T3+T4`). On `Quad Tape Delay`, these set virtual playback head positions `1–4` relative to the record head.
- **FUNCTIONAL:**
  - `MULTITAP_TIME1` (Tap 1): Primary/earliest voice — use `4–25 ms` for `1210`/chorus micro-detuning, `100–250 ms` for tight first-bounce slap/Shadows taps, or `300–500 ms` for foundational rhythmic anchor echoes.
  - `MULTITAP_TIME2` (Tap 2): Secondary voice — offset slightly from Tap 1 (`+5–15 ms`) for wide chorus/Haas thickening, set to `75%` of Tap 1 for dotted-eighth interplay, or use non-integer ratios (e.g., `~647 ms` vs `400 ms`) in `Diffusor` to eliminate metallic periodicity.
  - `MULTITAP_TIME3` (Tap 3): Third voice — commonly completes L-C-R or triplet/quad rhythmic grids (e.g., `3/4` of pattern span, or `~1047 ms` in Golden-Ratio `Quad Diffusor` builds), or serves as the third tape head on `Quad Tape` / `Shadows Taps`.
  - `MULTITAP_TIME4` (Tap 4): Fourth/longest voice — typically anchors the final beat of a 4-tap bar (e.g., `1694 ms` in staggered `Quad Diffusor` clouds or the 4th head on `Space Tape`/`Shadows Taps`) and often acts as the primary loop feedback point.
- **INTERDEPENDENCIES:** Each `TIME1..4` is overridden and greyed out whenever its matching `TEMPO1..4` is set to anything other than `NONE`. All four times are multiplied globally by `MULTITAP_MSTRTIME` (`0–100%`) and scaled inversely by `MULTITAP_SPEED` (`0.5–2.0`) in `Quad Tape Delay`.

#### `MULTITAP_TEMPO1`, `MULTITAP_TEMPO2`, `MULTITAP_TEMPO3`, `MULTITAP_TEMPO4` (Labels: `"Tempo 1"`..`"Tempo 4"`, pids=5..8)
- **TECHNICAL:** 79-option rhythmic subdivision tables (`NONE`, `1/64 TRIP`, `1/64`, `1/64 DOT` ... through multi-bar and `63/64` fractions) independently locking Tap/Line `1`, `2`, `3`, and `4` to the FM9's active preset or global BPM.
- **FUNCTIONAL:** Select `NONE` on any tap that requires fixed millisecond timing (chorus `1210`, Haas widening, non-integer `Diffusor` times, or authentic *Shadows Taps* ms spacings). Combine distinct subdivisions across Taps `1–4` — such as `1/16`, `1/8`, `1/8 DOT`, `1/4` or `1/8 DOT` + `1/4` + `3/8` + `1/2` — to create locked, tempo-following rhythmic arpeggios, *L-C-R-C* cascades, and *Aurora Delay* grooves.
- **INTERDEPENDENCIES:** Any selection other than `NONE` overrides the corresponding `MULTITAP_TIME1..4` control. Tempo-derived durations remain scaled globally by `MULTITAP_MSTRTIME` (and capped by the 2,000 ms buffer limit per tap).

#### `MULTITAP_LEVEL1`, `MULTITAP_LEVEL2`, `MULTITAP_LEVEL3`, `MULTITAP_LEVEL4` (Labels: `"Level 1"`..`"Level 4"`, pids=9..12)
- **TECHNICAL:** Bipolar linear output-amplitude controls spanning `-100` to `+100 %` for Taps/Lines `1–4` prior to block `Mix` and `Level`. Positive values output in phase; **`0 %` mutes that tap completely**; **negative values (`-1` to `-100 %`) invert the audio polarity (180° phase flip)** of that tap.
- **FUNCTIONAL:** Use positive values (`50–100%`) to sculpt rhythmic accent patterns (e.g., loud Tap 1 & 3, softer ghost Tap 2 & 4) or mute unused taps cleanly at `0%` to build custom 2-tap or 3-tap layouts. Use negative polarity on alternating stereo taps (e.g., `Level 1 = +100%`, `Level 2 = -100%`, `Level 3 = +100%`, `Level 4 = -100%`) to recreate classic **TC 1210** / rack spatial-expander phase widening and hollowed stereo separation (caution: verify mono compatibility if collapsing stereo outputs).
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRLVL` (`0–100%`) and summed before wet EQ, Ducker, `Mix`, and output `Level`. Independent of internal regeneration (`FEEDBACK1..4`), meaning a tap at `Level = 0%` can still act as a silent timing/feedback relay!

#### `MULTITAP_FEEDBACK1`, `MULTITAP_FEEDBACK2`, `MULTITAP_FEEDBACK3`, `MULTITAP_FEEDBACK4` (Labels: `"Feedback 1"`..`"Feedback 4"`, pids=13..16)
- **TECHNICAL:** Bipolar linear per-tap/per-line feedback gain spanning `-100` to `+100 %` for Taps/Lines `1–4`. Positive percentages feed the tap back in phase; negative percentages invert polarity on every feedback pass (producing hollowed, phase-alternating decays or classic tape-head separation).
- **FUNCTIONAL:** Dial `0%` on Taps `1–3` and `30–60%` only on Tap `4` so a full four-tap rhythmic phrase repeats cleanly in sequence without tangling; or balance moderate values (`20–45%`) across all four lines in `Quad Parallel Delay` for independent, overlapping polyrhythmic trails. Negative values (`-15` to `-40%`) on alternating taps thin out dense washes and prevent low-mid congestion.
- **INTERDEPENDENCIES:** Multiplied globally by `MULTITAP_MSTRFDBK` (`0–100%`). In `Quad Parallel` and `Quad Series`, sums energetically with Cross-Feedback (`MULTITAP_FEEDBACK12..41`) — keep combined self + cross feedback conservative to avoid runaway self-oscillation and output clipping. Compounds on every pass with in-loop Bandpass filters (in `Quad-Tap Delay`), Comb Filters, Ring Modulators, and `Drive`.

#### `MULTITAP_PAN1`, `MULTITAP_PAN2`, `MULTITAP_PAN3`, `MULTITAP_PAN4` (Labels: `"Pan 1"`..`"Pan 4"`, pids=17..20)
- **TECHNICAL:** Linear per-tap stereo pan controls spanning `-100` (hard left) through `0` (dead center) to `+100` (hard right) for Taps/Lines `1–4`.
- **FUNCTIONAL:** Carves the entire spatial choreography of the block:
  - *Wide Stereo Quad:* `Pan 1 = -100`, `Pan 2 = -33`, `Pan 3 = +33`, `Pan 4 = +100` (or alternating `-100 / +100 / -60 / +60` for lush `Quad Chorus` / `1210` spread).
  - *L-C-R-C / Circular:* `Pan 1 = -100`, `Pan 2 = 0`, `Pan 3 = +100`, `Pan 4 = 0` so echoes walk left → center → right → center.
  - *Focused Vintage Mono:* All four taps at `0` for *Shadows Taps* or *Mono Diffuser* authenticity.
- **INTERDEPENDENCIES:** Multiplied globally by `MULTITAP_MSTRPAN` (`-100..+100%`) — setting `Mstrpan = 0%` collapses all four pans to center mono, and negative `Mstrpan` mirrors left and right automatically. Stacks with block output Balance (`MULTITAP_PAN`).

#### `MULTITAP_FEEDBACK12`, `MULTITAP_FEEDBACK23`, `MULTITAP_FEEDBACK34`, `MULTITAP_FEEDBACK41` (Labels: `"Feedback 12"`, `"Feedback 23"`, `"Feedback 34"`, `"Feedback 41"`, pids=116..119)
- **TECHNICAL:** Bipolar linear cross-feedback routing matrix controls spanning `-100` to `+100 %` (prominent in `Quad Parallel Delay` and `Quad Series Delay`):
  - `MULTITAP_FEEDBACK12` (pid=116): Routes Delay Line `1` output into Delay Line `2` input (`1 → 2`).
  - `MULTITAP_FEEDBACK23` (pid=117): Routes Delay Line `2` output into Delay Line `3` input (`2 → 3`).
  - `MULTITAP_FEEDBACK34` (pid=118): Routes Delay Line `3` output into Delay Line `4` input (`3 → 4`).
  - `MULTITAP_FEEDBACK41` (pid=119): Routes Delay Line `4` output back into Delay Line `1` input (`4 → 1`), closing a complete four-stage ring loop.
  Negative values invert phase at each handoff.
- **FUNCTIONAL:** The secret engine behind **Aurora Delay** (Keeley Halo cross-coupled rhythmic cascades) and swirling **Circular Delays**. Setting `Feedback 12/23/34/41` to `25–55%` (with low or zero self-feedback `Feedback 1–4`) causes a single struck note to chase cyclically from Line 1 → 2 → 3 → 4 → 1 across different delay times, pans, and filters, creating mesmerizing, evolving ambient motion that simple parallel delays cannot replicate.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRFDBK` (`0–100%`) and sums with self-feedback (`MULTITAP_FEEDBACK1..4`). Because four cross-coupled paths reinforce one another recursively, keeping total loop gain around `40–70%` per handoff prevents sudden runaway overload (and watch `Low Cut`/`High Cut` to keep dense circular trails clean).

---

### C. Primary Delay Modulation (`LFO 1` & `LFO 2`)

#### `MULTITAP_RATE1`, `MULTITAP_RATE2` (Labels: `"Rate 1"`, `"Rate 2"`, pids=21..22)
- **TECHNICAL:** Logarithmic oscillator-frequency controls spanning `0.1` to `10 Hz` for primary delay-time modulation oscillators **LFO 1** (`Rate 1`, pid=21) and **LFO 2** (`Rate 2`, pid=22). In `Quad Tape Delay`, these modulate virtual tape speed/head pitch for authentic wow and flutter.
- **FUNCTIONAL:** Use `Rate 1` at slow speeds (`0.15–0.7 Hz`) for silky ambient pitch drift, subtle rack chorus sheen, or slow mechanical tape wow. Layer `Rate 2` either at a non-harmonic chorus offset (`0.9–2.5 Hz`) for rich multi-voice *1210* / *Quad Chorus* shimmer, or faster (`4–9 Hz`) at low depth on `Quad Tape Delay` for irregular mechanical flutter.
- **INTERDEPENDENCIES:** Overridden whenever `MULTITAP_LFOTEMPO1` / `MULTITAP_LFOTEMPO2` is non-`NONE`. Scaled globally by `MULTITAP_MSTRRATE` (`1–100%`). Audible only when `DEPTH1` / `DEPTH2` > `0%` and `MSTRDEPTH` > `0%`.

#### `MULTITAP_DEPTH1`, `MULTITAP_DEPTH2` (Labels: `"Depth 1"`, `"Depth 2"`, pids=23..24)
- **TECHNICAL:** Linear modulation-amplitude controls spanning `0` to `100 %` for **LFO 1** (`Depth 1`, pid=23) and **LFO 2** (`Depth 2`, pid=24), governing delay-time excursion (and thus pitch detuning/chorus sweep width) across the modulated taps.
- **FUNCTIONAL:** `0%` disables that LFO cleanly; `8–25%` adds subtle studio rack polish and gentle tape warmth without noticeable pitch sourness; `30–60%` delivers lush *Quad Chorus*, *1210*, and *A.H. Clean* detuned shimmer; `70–100%` creates dramatic seasick vibrato and warped-tape sci-fi pitch bends.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRDEPTH` (`0–100%`). Shaped by `MULTITAP_LFOTYPE1..2`, speed-governed by `RATE1..2`/`LFOTEMPO1..2`, and distributed across Taps 1–4 via `MULTITAP_LFOPHASE1..2`.

#### `MULTITAP_LFOTYPE1`, `MULTITAP_LFOTYPE2` (Labels: `"LFO 1 Type"`, `"LFO 2 Type"`, pids=25..26)
- **TECHNICAL:** Ten-waveform LFO shape selectors (`0`–`9`) governing the delay-time modulation trajectory of **LFO 1** (pid=25) and **LFO 2** (pid=26). Because pitch deviation from a modulated delay line is proportional to the derivative (slope) of delay time, waveform geometry directly controls whether modulation sounds smooth, two-pitch stepped, directional, or erratic.
- **FUNCTIONAL:** Pick `SINE` for classic silky chorus and smooth tape wow, `TRIANGLE` for crisp constant-rate vintage BBD modulation, `RANDOM` for authentic organic tape instability, `LOG`/`EXP` for asymmetric non-mechanical shimmer, and `SQUARE`/`SAW`/`ASTABLE` for experimental pitch-jump textures.
- **INTERDEPENDENCIES:** Applies to LFO 1 / LFO 2 whenever corresponding `DEPTH > 0%` and `MSTRDEPTH > 0%`. Selecting `RANDOM` ignores `MULTITAP_LFOPHASE1` / `MULTITAP_LFOPHASE2`.
- **ENUM VALUES (shared across `MULTITAP_LFOTYPE1` and `MULTITAP_LFOTYPE2`):**
  - **`SINE`** (`ordinal="0"`): *Technical:* Smooth sinusoidal excursion whose slope varies continuously and slows gently to zero at peaks/troughs. *Functional:* Default, most musical choice for velvety chorus, *1210* widening, *PCM Circular*, and smooth tape wow.
  - **`TRIANGLE`** (`ordinal="1"`): *Technical:* Constant-magnitude linear upward and downward ramps with sharp slope reversals at vertices. *Functional:* Produces steady alternating up/down pitch detuning ("sounds like a square looks" in pitch space) reminiscent of classic analog BBD choruses.
  - **`SQUARE`** (`ordinal="2"`): *Technical:* Instantaneous two-state step between minimum and maximum delay excursions. *Functional:* Creates abrupt, blocky pitch-glitch stutters and sci-fi trill leaps rather than smooth chorusing.
  - **`SAW UP`** (`ordinal="3"`): *Technical:* Linear rising ramp followed by an instantaneous drop back to minimum. *Functional:* Creates a continuous downward pitch pull across the ramp followed by a sudden snap reset — useful for experimental tape-drag effects.
  - **`SAW DOWN`** (`ordinal="4"`): *Technical:* Instantaneous jump to maximum followed by a linear falling ramp. *Functional:* Mirror of `SAW UP`, producing a continuous upward pitch pull across each cycle before snapping back.
  - **`RANDOM`** (`ordinal="5"`): *Technical:* Sample-and-hold generator updating to a new random excursion value each cycle; ignores `LFO Phase`. *Functional:* Ideal for unpredictable warped-tape wow/flutter (*Space Tape*, *Dub Echo*, *Strange Things*) and organic non-repeating ambient drift.
  - **`LOG`** (`ordinal="6"`): *Technical:* Logarithmic curve rising quickly and lingering softly near its upper peak. *Functional:* Breaks up mechanical symmetry when layered on `LFO 2` against a `SINE` `LFO 1` for natural, non-cyclical chorus and tape flutter.
  - **`EXP`** (`ordinal="7"`): *Technical:* Exponential curve staying low initially before accelerating steeply toward its crest. *Functional:* Imparts expressive, accelerating Doppler-like pitch swoops at the end of each modulation cycle.
  - **`TRAPEZOID`** (`ordinal="8"`): *Technical:* Linear ramps separated by flat dwell plateaus at minimum and maximum extremes. *Functional:* Smooth hybrid between `TRIANGLE` and `SQUARE` that shifts between two steady pitch states and pauses cleanly without harsh clicks.
  - **`ASTABLE`** (`ordinal="9"`): *Technical:* Asymmetric analog multivibrator-style rounded pulse wave emulating a discrete analog oscillator. *Functional:* Injects quirky, vintage-synth rhythmic pulsing and raw analog wobble with softer edges than a pure digital `SQUARE`.

#### `MULTITAP_LFOTEMPO1`, `MULTITAP_LFOTEMPO2` (Labels: `"LFO 1 Tempo"`, `"LFO 2 Tempo"`, pids=27..28)
- **TECHNICAL:** 79-option rhythmic subdivision selectors (`NONE` through `63/64`) locking **LFO 1** (pid=27) or **LFO 2** (pid=28) cycle periods to the preset/global BPM.
- **FUNCTIONAL:** Leave on `NONE` for organic, free-running chorus and tape wow/flutter (which sound most natural un-synced); choose musical divisions (`1/2`, `1 BAR`, `1/4`) when you want dramatic vibrato or glitchy `SQUARE`/`SAW` pitch pulses locked tightly to the song tempo.
- **INTERDEPENDENCIES:** Any selection other than `NONE` overrides and greys out `MULTITAP_RATE1` or `MULTITAP_RATE2` respectively. Still requires `DEPTH > 0%` and `MSTRDEPTH > 0%`.

#### `MULTITAP_LFOPHASE1`, `MULTITAP_LFOPHASE2` (Labels: `"LFO 1 Phase"`, `"LFO 2 Phase"`, pids=29..30)
- **TECHNICAL:** Linear phase-offset controls spanning `0` to `180 deg` for **LFO 1** (pid=29) and **LFO 2** (pid=30). Per the Fractal Audio Blocks Guide, the dialed angle sets the phase offset for **Tap 2** relative to Tap 1 (`0°`), while **Tap 3** is automatically locked `180°` out of phase with Tap 1 and **Tap 4** is locked `180°` out of phase with Tap 2.
- **FUNCTIONAL:** At **`90 deg`** (classic default), the four taps sit in exact quadrature (**`0° / 90° / 180° / 270°`**), producing seamless, revolving stereo width and liquid four-voice chorusing (*Quad Chorus*, *1210*, *A.H. Clean*) where pitches rise on one side while falling on another. At `0 deg`, Taps 1 & 2 move together opposite Taps 3 & 4 (`0° / 0° / 180° / 180°`); at `180 deg`, Taps 1 & 4 oppose Taps 2 & 3 (`0° / 180° / 180° / 0°`).
- **INTERDEPENDENCIES:** Audible only when corresponding `DEPTH > 0%` and `MSTRDEPTH > 0%`. Ignored whenever `MULTITAP_LFOTYPE1` or `MULTITAP_LFOTYPE2` is set to `RANDOM`.

---

### D. Per-Tap Bandpass Filters & Dedicated Filter LFO

#### `MULTITAP_FREQ1`, `MULTITAP_FREQ2`, `MULTITAP_FREQ3`, `MULTITAP_FREQ4` (Labels: `"Frequency 1"`..`"Frequency 4"`, pids=49..52)
- **TECHNICAL:** Logarithmic center-frequency controls spanning `100` to `10000 Hz` for the four per-tap/per-line resonant Bandpass filters (`Tap 1`..`Tap 4`). In `Quad-Tap Delay`, these sit **inside** the feedback loop (compounding tonal shaping on every pass); in `Quad-Tap Band Delay`, they sit **outside** the feedback loop (clean, non-compounding coloration).
- **FUNCTIONAL:** Stagger frequencies across taps to sculpt melodic tonal cascades — e.g., `Freq 1 = 400 Hz` (warm body), `Freq 2 = 900 Hz` (vocal mid), `Freq 3 = 1800 Hz` (presence bite), `Freq 4 = 3600 Hz` (airy sparkle) for *Rhythmic Bands*, *Filtered Mod Band Delay*, or descending darker-to-brighter patterns.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRFREQ` (`0.3162..3.162`, approx. half-decade down to half-decade up) and modulated dynamically by the Filter LFO (`FLTRATE`, `FLTDEPTH`, `FLTTYPE`, `FLTTEMPO`, `FLTPHASE`). **Crucial gating:** If `MULTITAP_Q1..4` or `MULTITAP_MSTRQ` is left at minimum (`0.01` / `0.1`), the bandpass filters remain wide open / bypassed and frequency edits will be inaudible!

#### `MULTITAP_Q1`, `MULTITAP_Q2`, `MULTITAP_Q3`, `MULTITAP_Q4` (Labels: `"Q 1"`..`"Q 4"`, pids=53..56)
- **TECHNICAL:** Logarithmic filter quality-factor / resonance controls spanning `0.01` to `10` for the four per-tap Bandpass filters (`Tap 1`..`Tap 4`). Lower values widen bandwidth toward flat pass-through; higher values narrow the passband and boost resonant peak intensity around `Frequency 1–4`.
- **FUNCTIONAL:** Leave low (`0.01–0.3`) when you want transparent, full-bandwidth delays; dial `0.7–2.5` for warm, focused studio frequency-band separation (*Rhythmic Bands*, *Quad Tap Band Delay*); push `3.0–8.0` for pronounced vocal wah/formant peaks (*Ya-Ya Delay*, *Filtered Mod Band Delay*) or ringing resonant percussion.
- **INTERDEPENDENCIES:** Scaled multiplicatively by `MULTITAP_MSTRQ` (`0.1–10`). Remember that in `Quad-Tap Delay` (filters inside feedback), high `Q` compounds rapidly with high `Feedback` and can build sharp resonant peaks — switch to `Quad-Tap Band Delay` if you want high-Q vocal bands with long, smooth tails.

#### `MULTITAP_FLTRATE` (Label: `"Filter LFO Rate"`, pid=66)
- **TECHNICAL:** Logarithmic oscillator-frequency control spanning `0.1` to `10 Hz` setting the sweep speed of the dedicated **Filter LFO** modulating the per-tap Bandpass center frequencies (`Frequency 1–4`).
- **FUNCTIONAL:** Dial `0.15–0.8 Hz` for slow, evolving phaser/synth-pad filter motion across *Quad Diffusor* or ambient clouds; `1.0–3.5 Hz` for expressive vocal *Ya-Ya Delay* / auto-wah movement; `4.0–10 Hz` for bubbly, shimmering stepped-filter chatter (especially with `RANDOM` waveform).
- **INTERDEPENDENCIES:** Overridden whenever `MULTITAP_FLTTEMPO` is set to any subdivision other than `NONE`. Audible only when `MULTITAP_FLTDEPTH > 0%` and bandpass `Q` / `MSTRQ` is engaged above bypass minimum.

#### `MULTITAP_FLTDEPTH` (Label: `"Filter LFO Depth"`, pid=67)
- **TECHNICAL:** Linear modulation-excursion scalar (`0` to `100 %`) controlling how widely the Filter LFO sweeps the four per-tap Bandpass frequencies around their `Frequency 1–4` × `Mstrfreq` centers.
- **FUNCTIONAL:** `0%` keeps all per-tap filters static; `15–40%` imparts subtle living tonal animation and phaser-like shimmer; `50–100%` creates dramatic full-range auto-wah, talking *Ya-Ya Delay* vowel sweeps, and psychedelic filter movement.
- **INTERDEPENDENCIES:** Requires `Q 1–4` and `MSTRQ` raised high enough for the bandpass filters to be active; shaped by `MULTITAP_FLTTYPE`, paced by `FLTRATE`/`FLTTEMPO`, and staggered across Taps 1–4 by `MULTITAP_FLTPHASE`.

#### `MULTITAP_FLTTYPE` (Label: `"Filter LFO Type"`, pid=68)
- **TECHNICAL:** Ten-waveform oscillator selector (`0`–`9`) shaping the Filter LFO's frequency-sweep curve across the four tap Bandpass filters.
- **FUNCTIONAL:** Pick `SINE` or `TRIANGLE` for smooth vocal *Ya-Ya* / auto-wah sweeps, `SAW DOWN` for punchy synth-like descending filter echoes, `RANDOM` for stepped sample-and-hold "Obi-Wah" filter arpeggios, and `SQUARE`/`ASTABLE` for alternating two-tone rhythmic filter contrast.
- **INTERDEPENDENCIES:** Audible only when `MULTITAP_FLTDEPTH > 0%` and bandpass filters are engaged (`Q` / `MSTRQ`). Selecting `RANDOM` ignores `MULTITAP_FLTPHASE`.
- **ENUM VALUES:**
  - **`SINE`** (`ordinal="0"`): *Technical:* Smooth sinusoidal frequency sweep slowing naturally at upper and lower frequency turnarounds. *Functional:* Most natural waveform for vocal *Ya-Ya Delay* sweeps and silky phaser-like ambient motion.
  - **`TRIANGLE`** (`ordinal="1"`): *Technical:* Constant-rate linear sweep up and down with sharp turnaround vertices. *Functional:* Even, metronomic wah sweeping with less dwell time at the dark and bright extremes than `SINE`.
  - **`SQUARE`** (`ordinal="2"`): *Technical:* Instantaneous switching between dark lower frequency and bright upper frequency states. *Functional:* Alternates echoes sharply between two fixed cocked-wah timbres for bold rhythmic contrast.
  - **`SAW UP`** (`ordinal="3"`): *Technical:* Linear upward filter sweep followed by an immediate drop back to the dark minimum. *Functional:* Builds rising resonant swells across repeats before snapping dark on the next cycle.
  - **`SAW DOWN`** (`ordinal="4"`): *Technical:* Instantaneous jump to bright peak followed by a smooth linear sweep downward. *Functional:* Delivers classic percussive analog-synth filter decays that start bright and melt into warmth.
  - **`RANDOM`** (`ordinal="5"`): *Technical:* Sample-and-hold generator jumping to a new random cutoff frequency each cycle; ignores `Filter LFO Phase`. *Functional:* Creates retro synth sample-and-hold "robot/filter-matrix" echoes across the four taps.
  - **`LOG`** (`ordinal="6"`): *Technical:* Logarithmic sweep rising rapidly and lingering near the brighter upper frequency zone. *Functional:* Keeps filtered repeats open, airy, and articulated longer before dipping briefly darker.
  - **`EXP`** (`ordinal="7"`): *Technical:* Exponential sweep lingering dark before accelerating steeply up to a bright peak. *Functional:* Keeps ambient trails warm and unobtrusive most of the cycle with snappy, expressive bright wah accents.
  - **`TRAPEZOID`** (`ordinal="8"`): *Technical:* Linear glides separated by flat dwell plateaus at both dark and bright extremes. *Functional:* Holds momentarily on each vowel/filter voice while gliding cleanly between them without `SQUARE`-wave pops.
  - **`ASTABLE`** (`ordinal="9"`): *Technical:* Asymmetric analog multivibrator-style rounded pulse switching between low and high cutoffs. *Functional:* Adds gritty, vintage analog-synth rhythmic filter pulsing with softer edges than a pure digital `SQUARE`.

#### `MULTITAP_FLTTEMPO` (Label: `"Filter LFO Tempo"`, pid=69)
- **TECHNICAL:** 79-option rhythmic subdivision table (`NONE` through `63/64`) locking the Filter LFO's sweep cycle to the FM9's preset or global tempo.
- **FUNCTIONAL:** Lock to `1/4`, `1/2`, or `1 BAR` so *Ya-Ya Delay* or *Filtered Mod Band Delay* resonant peaks land squarely on rhythmic beats; leave on `NONE` for organic free-running ambient sweeps via `Filter LFO Rate`.
- **INTERDEPENDENCIES:** Any value other than `NONE` overrides and greys out `MULTITAP_FLTRATE`. Audible only when `MULTITAP_FLTDEPTH > 0%` and bandpass filters are engaged.

#### `MULTITAP_FLTPHASE` (Label: `"Filter LFO Phase"`, pid=70)
- **TECHNICAL:** Linear phase-offset control (`0` to `180 deg`) staggering the Filter LFO across the four taps using Fractal's quad phase rule: dialed value offsets **Tap 2** relative to Tap 1 (`0°`), **Tap 3** is locked `180°` out of phase with Tap 1, and **Tap 4** is locked `180°` out of phase with Tap 2.
- **FUNCTIONAL:** At `90 deg` (`0°/90°/180°/270°`), each tap brightens and darkens in revolving sequence across the stereo panorama — essential for swirling *Filtered Mod Band Delay* and animated *Quad Diffusor* clouds. At `0 deg`, Taps 1 & 2 sweep together opposite Taps 3 & 4 for dramatic left-vs-right opposing wah echoes.
- **INTERDEPENDENCIES:** Ignored when `MULTITAP_FLTTYPE = RANDOM` or `MULTITAP_FLTDEPTH = 0%`.

---

### E. Global Master Scaling Multipliers (`Mstr*`)

All **12** Master parameters act as global multipliers across the four taps/lines simultaneously — making them Fractal's premier **Expression Pedal, LFO, or Scene Controller Modifier targets**.

#### `MULTITAP_MSTRTIME` (Label: `"Mstrtime"`, pid=41 — FM9-Edit: *Master Time*)
- **TECHNICAL:** Linear global time multiplier spanning `0` to `100 %` scaling all four delay durations (`Time 1–4` and `Tempo 1–4`) proportionally while preserving their exact relative ratios (`100%` = full programmed durations).
- **FUNCTIONAL:** Leave at `100%` so tap times read at face value. Pull down toward `30–60%` to compress a slow ambient cascade into a tighter, denser reverb-like cluster without editing four separate taps, or attach an expression pedal to warp overall timing live.
- **INTERDEPENDENCIES:** Multiplies `TIME1..4` and `TEMPO1..4` simultaneously. In `Quad Tape Delay`, stacks alongside `MULTITAP_SPEED` (`0.5–2.0`).

#### `MULTITAP_MSTRLVL` (Label: `"Mstrlvl"`, pid=42 — FM9-Edit: *Master Level*)
- **TECHNICAL:** Linear global wet-tap output multiplier spanning `0` to `100 %` scaling `Level 1–4` uniformly inside the wet engine prior to `Mix` and block `Level`.
- **FUNCTIONAL:** Trim down to `60–85%` if four heavily summed taps clip internal wet headroom, or map an expression pedal here for smooth wet-cluster swells while leaving the dry signal untouched.
- **INTERDEPENDENCIES:** Stacks multiplicatively with `LEVEL1..4`, `INGAIN`, `MIX`, and output `LEVEL`.

#### `MULTITAP_MSTRPAN` (Label: `"Mstrpan"`, pid=43 — FM9-Edit: *Master Pan*)
- **TECHNICAL:** Bipolar linear stereo-spread scaler spanning `-100` to `+100 %` multiplying `Pan 1–4` simultaneously (`+100%` = full programmed stereo spread, `0%` = mono center collapse, `-100%` = full stereo width with Left and Right channels mirrored/inverted).
- **FUNCTIONAL:** Fastest single knob to tailor stereo width to the venue — keep at `+100%` for wide studio/IEM stereo, pull to `40–65%` to tighten spread inside a busy live mix, set to `0%` for instant mono-compatible focus, or modulate with an LFO to breathe stereo width dynamically.
- **INTERDEPENDENCIES:** Multiplies `PAN1..4` directly; operates upstream of output Balance (`MULTITAP_PAN`).

#### `MULTITAP_MSTRFREQ` (Label: `"Mstrfreq"`, pid=44 — FM9-Edit: *Master Frequency*)
- **TECHNICAL:** Logarithmic global frequency multiplier spanning `0.3162` to `3.162` (exact half-decade down to half-decade up, `1.0` = unity) scaling the center frequencies of all four per-tap Bandpass filters (`Frequency 1–4`) simultaneously.
- **FUNCTIONAL:** Leave at `1.0` for nominal tap frequencies; sweep below `1.0` (`0.4–0.8`) to darken all four bands globally into warm, smoky midrange washes, or push above `1.0` (`1.3–2.5`) for airy shimmer. Assigning an expression pedal to `Mstrfreq` turns the entire 4-tap array into a giant polyphonic stereo wah!
- **INTERDEPENDENCIES:** Multiplies `FREQ1..4` across all four taps. Requires per-tap `Q 1–4` and `MULTITAP_MSTRQ` raised above minimum bypass to be audible.

#### `MULTITAP_MSTRQ` (Label: `"Mstrq"`, pid=45 — FM9-Edit: *Master Q*)
- **TECHNICAL:** Logarithmic global resonance multiplier spanning `0.1` to `10` (`1.0` = unity) scaling `Q 1–4` across all four per-tap Bandpass filters simultaneously.
- **FUNCTIONAL:** **Key Blocks Guide rule:** Leaving `Mstrq` at its minimum (`0.1`) effectively bypasses/neutralizes the per-tap Bandpass filters even when `Frequency 1–4` are adjusted. Raise toward `1.0` to hear individual `Q 1–4` settings at face value, or push `2.0–6.0` on an expression pedal to bloom an entire multi-tap delay from clean echoes into screaming resonant formant bands.
- **INTERDEPENDENCIES:** Multiplies `Q1..4` and gates audibility of `FREQ1..4`, `MSTRFREQ`, and the Filter LFO (`FLTRATE`/`FLTDEPTH`). High `Mstrq` inside `Quad-Tap Delay` (in-loop filtering) increases resonant buildup with high feedback.

#### `MULTITAP_MSTRFDBK` (Label: `"Mstrfdbk"`, pid=46 — FM9-Edit: *Master Feedback*)
- **TECHNICAL:** Linear global feedback multiplier spanning `0` to `100 %` scaling per-tap `Feedback 1–4`, cross-feedback `Feedback 12..41`, and coupled matrix feedback simultaneously (`0%` = single-pass non-repeating tap pattern; `100%` = full programmed regeneration).
- **FUNCTIONAL:** The cleanest one-knob decay-length control for complex multi-tap presets (like *Aurora Delay*, *Quad Diffusor*, or *PCM Circular*) where lowering four individual feedback knobs manually would ruin the rhythmic balance. Ideal for expression-pedal swells from crisp short rhythms (`35%`) into towering ambient washes (`100%`).
- **INTERDEPENDENCIES:** Multiplies `FEEDBACK1..4` and `FEEDBACK12..41` (and shared feedback loops). Works alongside `MULTITAP_INGAIN` and `MULTITAP_BYPASSMODE` (`MUTE FX IN`) for controlled spillover decays.

#### `MULTITAP_MSTRRATE` (Label: `"Mstrrate"`, pid=47 — FM9-Edit: *Master Rate*)
- **TECHNICAL:** Linear global modulation-speed multiplier spanning `1` to `100 %` scaling `Rate 1` and `Rate 2` simultaneously (`100%` = full programmed LFO rates).
- **FUNCTIONAL:** Keep at `100%` for normal operation; pull down (`30–70%`) to slow down dual-LFO chorus/tape wobble proportionally across the entire block without disturbing the tuned ratio between `LFO 1` and `LFO 2`.
- **INTERDEPENDENCIES:** Scales `RATE1` and `RATE2` (note: separate from `MSTRDRATE`, which scales per-line chorus `Drate 1–4`, and separate from `FLTRATE` / `DIFFRATE`).

#### `MULTITAP_MSTRDEPTH` (Label: `"Mstrdepth"`, pid=48 — FM9-Edit: *Master Depth*)
- **TECHNICAL:** Linear global modulation-depth multiplier spanning `0` to `100 %` scaling `Depth 1` and `Depth 2` simultaneously (`0%` mutes LFO 1 & 2 delay modulation completely; `100%` = full programmed depths).
- **FUNCTIONAL:** Instant wet-modulation macro — pull back to `0%` to audition a preset's pure unmodulated rhythmic taps, dial `40–70%` to tame overly lush pitch warble on high-gain leads, or sweep with an expression pedal from crisp digital delay (`0%`) to lush detuned rack chorus (`100%`).
- **INTERDEPENDENCIES:** Scales `DEPTH1` and `DEPTH2`. Distinct from `MSTRDDEPTH` (which scales per-line chorus `Ddepth 1–4`) and `FLTDEPTH` / `DIFFDEPTH`.

#### `MULTITAP_MSTRCOMBTIME` (Label: `"Mstrcombtime"`, pid=74 — FM9-Edit: *Master Comb Time*)
- **TECHNICAL:** Linear global comb-delay multiplier spanning `0` to `100 %` scaling all four per-line Comb Filter micro-delays (`Combtime 1–4`) proportionally (`100%` = full programmed comb times).
- **FUNCTIONAL:** Active on `Quad Parallel Delay` and `Quad Series Delay` (*Comb Filter Delay*). Attach an expression pedal or LFO modifier here to sweep all four comb-filter pitches upward simultaneously for dramatic metallic jet-flanger swoops and tubular sci-fi drones!
- **INTERDEPENDENCIES:** Multiplies `COMBTIME1..4`. Produces no audible effect unless `MULTITAP_MSTRCOMBGAIN` and at least one `COMBGAIN1..4` are non-zero.

#### `MULTITAP_MSTRCOMBGAIN` (Label: `"Mstrcombgain"`, pid=75 — FM9-Edit: *Master Comb Depth / Gain*)
- **TECHNICAL:** Bipolar linear global comb-intensity multiplier spanning `-100` to `+100 %` scaling `Combgain 1–4` across all four lines simultaneously; negative values invert the polarity of all four comb filters at once.
- **FUNCTIONAL:** **Essential Blocks Guide rule:** Defaults to `0 %` on standard templates — **you MUST raise (or lower negative) `Mstrcombgain` away from `0%`** to hear any effect from `Combtime 1–4` and `Combgain 1–4`! Dial `±25–60%` for subtle hollow/metallic ambience, or `±70–95%` for intense pitched resonant ringing.
- **INTERDEPENDENCIES:** Gates and scales `COMBGAIN1..4`, interacting with `MULTITAP_COMBTYPE` (`FEEDBACK` rings far louder and more pitch-specifically than `FEEDFORWARD`). Watch headroom at extreme positive/negative values in `FEEDBACK` mode.

#### `MULTITAP_MSTRRINGFREQ` (Label: `"Mstrringfreq"`, pid=85 — FM9-Edit: *Master Ring Freq*)
- **TECHNICAL:** Linear global carrier-frequency multiplier spanning `0` to `200 %` (`100%` = unity, `200%` = double/octave-up carrier pitch) scaling `Ringfreq 1–4` simultaneously on `Quad Parallel` and `Quad Series` engines.
- **FUNCTIONAL:** Tune all four bell/ring-modulator pitches up or down together to match a song's key (*Pealing Bells*), or sweep live with an expression pedal from slow tremolo (`5–15%`) into sweeping metallic sci-fi sidebands (`100–200%`).
- **INTERDEPENDENCIES:** Multiplies `RINGFREQ1..4`. Audible only when `MULTITAP_MSTRRINGMIX > 0%` and at least one `RINGMIX1..4 > 0%`.

#### `MULTITAP_MSTRRINGMIX` (Label: `"Mstrringmix"`, pid=86 — FM9-Edit: *Master Ring Mix*)
- **TECHNICAL:** Linear global ring-modulator wet-mix scaler spanning `0` to `100 %` multiplying `Ringmix 1–4` across all four lines (`0%` cleanly bypasses ring modulation across the entire block).
- **FUNCTIONAL:** Keep at `0%` for conventional clean/ambient delays; raise gently (`10–30%`) to inject shimmering, glassy metallic overtones behind *Pealing Bells* or ambient pads; push `60–100%` for bold clangorous sci-fi dissonance. Great expression-pedal target to swell metallic madness into normal echoes.
- **INTERDEPENDENCIES:** Gates and scales `RINGMIX1..4`. Because the ring modulators sit inside the delay/feedback path on `Quad Parallel`/`Quad Series`, higher feedback multiplies ring-modulated sidebands cumulatively on every repeat.

#### `MULTITAP_MSTRDRATE` (Label: `"Mstrdrate"`, pid=104 — FM9-Edit: *Master Delay/Chorus Mod Rate*)
- **TECHNICAL:** Linear global rate multiplier spanning `1` to `100 %` scaling the four independent per-line chorus/delay modulation LFO rates (`Drate 1–4`) simultaneously (`100%` = full programmed per-line rates).
- **FUNCTIONAL:** Active on `Quad Parallel Delay` and `Quad Series Delay` (where each of the four lines has its own dedicated chorus LFO). Pull down (`30–70%`) to slow the chorus shimmer uniformly across all four lines while preserving their carefully staggered non-harmonic rate ratios.
- **INTERDEPENDENCIES:** Scales `DRATE1..4` exclusively (distinct from `MSTRRATE`, which scales shared `Rate 1–2`, and `DIFFRATE`, which drives the global Diffuser LFO). Audible only when `MSTRDDEPTH > 0%` and at least one `DDEPTH1..4 > 0%`.

#### `MULTITAP_MSTRDDEPTH` (Label: `"Mstrddepth"`, pid=105 — FM9-Edit: *Master Delay/Chorus Mod Depth*)
- **TECHNICAL:** Linear global depth multiplier spanning `0` to `100 %` scaling the four independent per-line chorus/delay modulation depths (`Ddepth 1–4`) simultaneously (`0%` disables per-line chorus across all four voices).
- **FUNCTIONAL:** Single-knob intensity macro for the quad-chorus engine inside `Quad Parallel` and `Quad Series` presets (*Aurora Delay*, *Quad Chorus*, *1210*): dial `20–50%` for subtle studio halo shimmer, or `70–100%` for lush 1980s rack pitch-thickening.
- **INTERDEPENDENCIES:** Gates and scales `DDEPTH1..4` (distinct from `MSTRDEPTH`, which scales shared `Depth 1–2`, and `DIFFDEPTH`).

---

### F. Per-Line Comb Filters, Ring Modulators & Per-Line Chorus (`Quad Parallel` / `Quad Series`)

#### `MULTITAP_COMBTYPE` (Label: `"Combtype"`, pid=76 — FM9-Edit: *Comb Type*)
- **TECHNICAL:** Two-mode topology selector (`FEEDBACK`, `FEEDFORWARD`) switching all four per-line Comb Filters between recursive IIR resonance and non-recursive FIR notching.
- **FUNCTIONAL:** Choose `FEEDBACK` for bold, pitched, metallic, ringing tube/bell/string-like resonances (*Comb Filter Delay*); choose `FEEDFORWARD` for smoother, hollow, notched flanger-like coloration that never threatens runaway ringing.
- **INTERDEPENDENCIES:** Governs how `COMBTIME1..4`, `COMBGAIN1..4`, `MSTRCOMBTIME`, and `MSTRCOMBGAIN` behave; audible only when `MSTRCOMBGAIN != 0%` and at least one `COMBGAIN1..4 != 0%`.
- **ENUM VALUES:**
  - **`FEEDBACK`** (`ordinal="0"`): *Technical:* Recursive IIR comb filter routing each micro-delay's output back into its own input, generating sharp, narrow resonant harmonic peaks spaced at `f = n / Combtime` (positive gain) or odd harmonics (negative gain). *Functional:* Sounds distinctly pitched, ringing, and tubular/metallic — ideal for resonant sound design, faux-resonator pads, and dramatic sci-fi echoes (watch headroom near `±90–100%`).
  - **`FEEDFORWARD`** (`ordinal="1"`): *Technical:* Non-recursive FIR comb filter summing direct signal with a single micro-delayed copy (`0–40 ms`), creating smooth evenly spaced spectral notches without recursive ringing. *Functional:* Sounds hollower, more open, and flanger-like — ideal for subtle phasing coloration or vintage acoustic-cavity texture without runaway resonance.

#### `MULTITAP_COMBTIME1`, `MULTITAP_COMBTIME2`, `MULTITAP_COMBTIME3`, `MULTITAP_COMBTIME4` (Labels: `"Combtime 1"`..`"Combtime 4"`, pids=77..80)
- **TECHNICAL:** Linear micro-delay controls spanning `0` to `40 ms` setting the comb-filter delay period for Lines `1`, `2`, `3`, and `4` (`f_fundamental = 1000 / Combtime_ms`, so `40 ms` ≈ `25 Hz`, `10 ms` = `100 Hz`, `2.27 ms` ≈ `440 Hz` A4).
- **FUNCTIONAL:** Tune `Combtime 1–4` to musical intervals (e.g., root, 5th, octave, 9th in milliseconds: `9.09 ms`, `6.06 ms`, `4.55 ms`, `4.04 ms` for an A-sus2 chord!) so echoes ring with subtle pitched harmonic chords, or pick prime/irregular short values (`1.5–12 ms`) for hollow metallic space chambers.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRCOMBTIME` (`0–100%`). Audible only when `MULTITAP_MSTRCOMBGAIN != 0%` and matching `MULTITAP_COMBGAIN1..4 != 0%`.

#### `MULTITAP_COMBGAIN1`, `MULTITAP_COMBGAIN2`, `MULTITAP_COMBGAIN3`, `MULTITAP_COMBGAIN4` (Labels: `"Combgain 1"`..`"Combgain 4"`, pids=81..84)
- **TECHNICAL:** Bipolar linear comb depth/feedback controls spanning `-100` to `+100 %` for Lines `1`, `2`, `3`, and `4`. Positive values reinforce fundamental + integer harmonics (`1f, 2f, 3f...`, bright/open pipe feel); negative values reinforce odd harmonics (`0.5f, 1.5f, 2.5f...`, hollow clarinet/stopped-pipe feel).
- **FUNCTIONAL:** Set `0%` to bypass comb filtering on individual lines; use `±30–65%` for musical hollow/flanged resonance; push `±75–95%` (especially in `FEEDBACK` mode) for intensely pitched, singing metallic overtones on each repeat.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRCOMBGAIN` (`-100..+100%` — remember `Mstrcombgain` defaults to `0%` and must be turned up/down!). Works directly with `COMBTYPE` and `COMBTIME1..4`.

#### `MULTITAP_RINGFREQ1`, `MULTITAP_RINGFREQ2`, `MULTITAP_RINGFREQ3`, `MULTITAP_RINGFREQ4` (Labels: `"Ringfreq 1"`..`"Ringfreq 4"`, pids=87..90)
- **TECHNICAL:** Linear ring-modulator carrier sine-wave frequency controls spanning `0` to `2000` (Hz, unitless in raw catalog) for Lines `1`, `2`, `3`, and `4`, multiplying each line's audio against its local sine carrier to generate sum (`f_in + f_carrier`) and difference (`|f_in - f_carrier|`) sidebands.
- **FUNCTIONAL:** Low values (`1–15`) create lush per-line amplitude tremolo echoes; mid values (`50–300`) impart gritty, growling robotic modulation; high values (`400–2000`) create sparkling, inharmonic church-bell chimes (*Pealing Bells*). Staggering `Ringfreq 1–4` across musical ratios (e.g., `220`, `330`, `440`, `660`) turns stereo echoes into harmonic shimmering bells.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRRINGFREQ` (`0–200%`). Audible only when `MULTITAP_MSTRRINGMIX > 0%` and matching `MULTITAP_RINGMIX1..4 > 0%`.

#### `MULTITAP_RINGMIX1`, `MULTITAP_RINGMIX2`, `MULTITAP_RINGMIX3`, `MULTITAP_RINGMIX4` (Labels: `"Ringmix 1"`..`"Ringmix 4"`, pids=91..94)
- **TECHNICAL:** Linear wet/dry blend controls spanning `0` to `100 %` mixing each line's ring-modulated signal against its clean delayed signal for Lines `1–4` inside the feedback loop.
- **FUNCTIONAL:** Leave at `0%` on lines you want clean while blending `15–40%` on one or two outer-panned lines (e.g., Lines 3 & 4) to add ghostly, subtly clanging bell overtones without turning the whole guitar into a Dalek; push `60–100%` across all four lines for full *Pealing Bells* / sci-fi metallic washes.
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRRINGMIX` (`0–100%`). Sitting inside the feedback path means high `Feedback` compounds ring-mod sidebands on successive passes.

#### `MULTITAP_DRATE1`, `MULTITAP_DRATE2`, `MULTITAP_DRATE3`, `MULTITAP_DRATE4` (Labels: `"Drate 1"`..`"Drate 4"`, pids=95..98)
- **TECHNICAL:** Logarithmic per-line chorus / delay-modulation LFO frequency controls spanning `0.1` to `10 Hz` for independent Delay Lines `1`, `2`, `3`, and `4` (featured in `Quad Parallel Delay` and `Quad Series Delay`).
- **FUNCTIONAL:** Giving each of the four lines its own slightly staggered, non-integer rate — e.g., `Drate 1 = 0.35 Hz`, `Drate 2 = 0.51 Hz`, `Drate 3 = 0.73 Hz`, `Drate 4 = 1.07 Hz` — produces ultra-organic, non-repeating four-voice stereo chorusing that never sounds cyclically predictable (*Quad Chorus*, *Aurora Delay*, *A.H. Clean*).
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRDRATE` (`1–100%`). Audible only when matching `MULTITAP_DDEPTH1..4 > 0%` and `MULTITAP_MSTRDDEPTH > 0%`.

#### `MULTITAP_DDEPTH1`, `MULTITAP_DDEPTH2`, `MULTITAP_DDEPTH3`, `MULTITAP_DDEPTH4` (Labels: `"Ddepth 1"`..`"Ddepth 4"`, pids=99..102)
- **TECHNICAL:** Linear per-line chorus / delay-modulation depth controls spanning `0` to `100 %` for Delay Lines `1`, `2`, `3`, and `4`, governing the pitch/time sweep excursion of each voice's independent chorus oscillator.
- **FUNCTIONAL:** Keep subtle (`10–30%`) for glistening studio halo polish on lead lines (*Aurora Delay*), or dial deeper (`35–65%`) with staggered rates across short delay lines (`8–25 ms`) for wide, lush four-voice rack chorus. You can even leave Lines 1 & 2 dry/unmodulated (`0%`) while heavily modulating Lines 3 & 4 (`50%`) for a crisp-attack-plus-chorused-tail hybrid!
- **INTERDEPENDENCIES:** Scaled globally by `MULTITAP_MSTRDDEPTH` (`0–100%`) and paced by `MULTITAP_DRATE1..4` × `MULTITAP_MSTRDRATE`.

---

### G. Tape Motor, Shared Feedback Routing & Wet Saturation (`Quad Tape` / `Quad Series` / Shared)

#### `MULTITAP_SPEED` (Label: `"Speed"`, pid=58 — FM9-Edit: *Motor Speed*)
- **TECHNICAL:** Logarithmic virtual tape-transport speed multiplier spanning `0.5` (half speed) to `2` (double speed, unity at `1.0`), active on **`Quad Tape Delay`** and its five tape subtypes (*Ambient Quad Tape*, *Ambient Tape Delay*, *Space Tape*, *Dub Echo*, *Matterhorn*). Raising `Speed` shortens all four head delay times inversely (`T_eff = Time / Speed`) and shifts recirculating echoes upward in pitch; halving `Speed` doubles delay times and drops pitch an octave during real-time movement.
- **FUNCTIONAL:** Leave at `1.0` for standard calibrated multi-head spacing; lower to `0.65–0.85` for darker, slower, syrupy vintage tape tails; raise to `1.2–1.6` for tighter, brighter flutter echoes; map an expression pedal to `Speed` for iconic live reggae/dub and psychedelic varispeed pitch dives and swoops!
- **INTERDEPENDENCIES:** Active on `Quad Tape Delay` architecture (`BASETYPE = 4`, confirmed via `tab_vector_exact`). Inversely scales `TIME1..4` and interacts dramatically with `MULTITAP_FEEDBACK` (high feedback + live `Speed` sweeps create classic runaway tape-machine sci-fi oscillations).

#### `MULTITAP_FBKSEND` (Label: `"Fbksend"`, pid=59 — FM9-Edit: *Feedback Send*)
- **TECHNICAL:** Linear indexed tap-selector spanning `0` to `3` (representing the four tap/line outputs: `0` = Tap/Head 1, `1` = Tap/Head 2, `2` = Tap/Head 3, `3` = Tap/Head 4) determining which tap feeds the shared master feedback return path in architectures that utilize a unified feedback loop (such as `Quad Series Delay` and `Quad Tape Delay`, confirmed active in `tab_vector_exact` for all 6 Quad Tape subtypes).
- **FUNCTIONAL:** Choosing Tap 4 (`3`) lets the entire four-tap/four-head pattern play out before regenerating cleanly; choosing an earlier tap (`0`, `1`, or `2`) triggers feedback earlier in the sequence, creating denser, overlapping rhythmic polyrhythms or faster runaway tape buildup on *Dub Echo* and *Space Tape*.
- **INTERDEPENDENCIES:** Directly coupled to `MULTITAP_FEEDBACK` (has no effect if shared `Feedback = 0%`) and the timing of the selected tap (`TIME1..4` / `SPEED`).

#### `MULTITAP_FEEDBACK` (Label: `"Feedback"`, pid=63)
- **TECHNICAL:** Linear shared master regeneration level (`0` to `100 %`) controlling how much signal from the selected feedback send (`Fbksend`) or coupled matrix returns to the input in shared-loop architectures (`Quad Tape Delay`, `Quad Series Delay`, `Diffusor`).
- **FUNCTIONAL:** `0%` yields a single pass through all four heads/taps (great for crisp slapback or clean *Shadows Taps*); `20–45%` produces classic rhythmic multi-head decay; `55–80%` builds lush, swelling *Ambient Quad Tape* and *Matterhorn* clouds; `85–100%` drives classic dub/space-echo runaway self-oscillation.
- **INTERDEPENDENCIES:** Works directly with `MULTITAP_FBKSEND`, `MULTITAP_SPEED` (tape pitch warps), `MULTITAP_DRIVE` (soft-clips runaway peaks), and `MULTITAP_LOWCUT`/`HIGHCUT` (keeps high-feedback tape/diffuser loops from muddying or shrieking).

#### `MULTITAP_DRIVE` (Label: `"Drive"`, pid=65)
- **TECHNICAL:** Linear wet-path harmonic saturation control (authoritative FW 13.00 catalog range `5` to `5000`, `rawMin = 0.5`, `rawMax = 500.0`, `scale = 10.0`, Fractal `kind = 82` saturation curve matching `DELAY_DRIVE`/`CHORUS_DRIVE`/`ROTARY_DRIVE` scaled 10×; see §6). Adds soft-clipping overdrive and analog compression to the delayed wet signal without distorting the dry guitar.
- **FUNCTIONAL:** Keep low for clean digital clarity (*1210*, *PCM Pan*, *Quad Chorus*); raise moderately to warm up echoes with gentle analog/tape compression so repeats tuck naturally behind distorted amps; push higher for gritty, lo-fi saturated echoes (*Dub Echo*, gritty *Quad Parallel* textures) and smooth limiting during near-oscillation feedback.
- **INTERDEPENDENCIES:** Interacts closely with `MULTITAP_INGAIN` (hotter wet input drives saturation harder), `MULTITAP_FEEDBACK` (in-loop drive compounds warmth on every repeat and tames runaway peaks), and `MULTITAP_HIGHCUT` (warm saturation generates upper harmonics that benefit from `3–6 kHz` high-cut smoothing).

---

### H. Global Diffuser & Diffusion Modulation

#### `MULTITAP_DIFFMIX` (Label: `"Diffusion"`, pid=38)
- **TECHNICAL:** Linear wet-blend control (`0` to `100 %`) governing how much of the block's global all-pass diffusion network smears transients in the wet signal path.
- **FUNCTIONAL:** `0%` preserves razor-sharp, discrete rhythmic pick attacks (*Shadows Taps*, *Staccato* rhythms, *L-C-R-C*); `20–45%` gently rounds off digital transient edges so echoes melt behind leads (*Aurora Delay*, *PCM Circular*); `60–100%` dissolves discrete taps completely into continuous, reverb-like ambient beds (*Quad Diffusor*, *Aerosol*, *Camera Obscura*, *A.H. Swell*).
- **INTERDEPENDENCIES:** Pairs directly with `MULTITAP_DIFFTIME` (spacing/size of smear) and `MULTITAP_DIFFRATE`/`MULTITAP_DIFFDEPTH` (which modulate the diffuser to eliminate metallic ringing). High `Diffusion` paired with bright `High Cut > 10 kHz` can reveal glassy hiss — pull `High Cut` to `3500–6000 Hz` for velvet warmth.

#### `MULTITAP_DIFFTIME` (Label: `"Diffusion Time"`, pid=39)
- **TECHNICAL:** Linear delay-scaling control (`0` to `100 %`) setting the internal delay lengths of the global all-pass diffusion stages.
- **FUNCTIONAL:** Short values (`10–30%`) create tight, immediate early-reflection thickening and subtle vocal/room blur; medium values (`40–65%`) yield smooth, classic Lexicon-style studio wash; long values (`75–100%`) stretch the smear into cavernous, billowing slow-bloom ambient spaces (*Kilimanjaro*, *Camera Obscura*).
- **INTERDEPENDENCIES:** Audible only when `MULTITAP_DIFFMIX > 0%`. Longer `Diffusion Time` benefits strongly from subtle `MULTITAP_DIFFDEPTH` (`10–30%`) to prevent static comb ringing.

#### `MULTITAP_DIFFRATE` (Label: `"Diffusion Mod Rate"`, pid=112)
- **TECHNICAL:** Logarithmic LFO frequency control spanning `0.1` to `10 Hz` setting the modulation speed of the dedicated oscillator sweeping the global Diffuser's all-pass delay stages.
- **FUNCTIONAL:** Dial `0.2–0.8 Hz` for silky, imperceptible Lexicon-style chorus smoothing that kills metallic diffuser artifacts without audible pitch wobble; raise to `1.5–4.0 Hz` for shimmering, liquid ambient clouds (*Aerosol*, *Ambient Quad Tape*).
- **INTERDEPENDENCIES:** Audible only when both `MULTITAP_DIFFMIX > 0%` and `MULTITAP_DIFFDEPTH > 0%`. Completely independent of `LFO 1/2`, `Filter LFO`, and per-line `Drate 1–4`.

#### `MULTITAP_DIFFDEPTH` (Label: `"Diffusion Mod Depth"`, pid=113)
- **TECHNICAL:** Linear modulation-depth scalar spanning `0` to `100 %` setting the excursion amplitude of the dedicated Diffuser modulation LFO.
- **FUNCTIONAL:** `0%` leaves the diffuser static (potentially slightly metallic on sustained single notes); `15–35%` is the studio sweet spot that instantly transforms harsh diffuser reflections into organic, lush reverb-like silk; `50–100%` adds overt dreamy pitch-chorus wash to diffused tails.
- **INTERDEPENDENCIES:** Requires `MULTITAP_DIFFMIX > 0%` and works with `MULTITAP_DIFFRATE` and `MULTITAP_DIFFTIME`.

---

### I. Dynamic Controls: Built-in Ducker & Input Envelope Follower

#### `MULTITAP_THRESH` (Label: `"Threshold"`, pid=40 — Ducker Threshold)
- **TECHNICAL:** Linear sidechain-detector threshold spanning `-80` to `+20 dB`, keyed by the block's dry input signal. Whenever input level exceeds `Threshold`, the wet delay output is attenuated by `MULTITAP_ATTEN`.
- **FUNCTIONAL:** Start around `-45` to `-30 dB` and lower gradually until the echoes dip cleanly while you play fast licks and bloom smoothly back up during pauses. Too high (`> -10 dB`) means ducking never triggers; too low (`< -65 dB`) keeps the wet signal permanently squashed by pickup noise or quiet sustain.
- **INTERDEPENDENCIES:** Inert whenever `MULTITAP_ATTEN = 0 dB`. Pairs directly with `MULTITAP_ATTEN` (reduction amount) and `MULTITAP_RELEASE` (recovery speed).

#### `MULTITAP_ATTEN` (Label: `"Atten"`, pid=57 — Ducker Attenuation)
- **TECHNICAL:** Linear wet-gain reduction control spanning `0` to `80 dB` setting the maximum decibel drop applied to the wet delay output when dry playing crosses `MULTITAP_THRESH` (`0 dB` = ducker disabled).
- **FUNCTIONAL:** `0 dB` disables ducking completely; `4–10 dB` delivers transparent, studio-polished lead ducking (keeping fast solos crisp while letting big trails fill pauses); `15–30 dB` creates dramatic 1980s TC 2290 / rock-guitar dynamic delay contrast where echoes explode out of nowhere the instant you stop playing; `40–80 dB` acts as a near-total wet mute while playing.
- **INTERDEPENDENCIES:** Master depth control for the built-in Ducker — requires `MULTITAP_THRESH` calibrated to your guitar's input level and `MULTITAP_RELEASE` set to taste. Does NOT alter dry signal volume.

#### `MULTITAP_RELEASE` (Label: `"Release"`, pid=64 — Ducker Release Time)
- **TECHNICAL:** Linear detector release-time constant spanning `1` to `1000 ms` governing how rapidly the ducked wet signal returns to full volume once dry input drops below `MULTITAP_THRESH`.
- **FUNCTIONAL:** Fast release (`20–80 ms`) snaps echoes back immediately between staccato phrases (can sound slightly "pumpy" at high `Atten`); medium release (`120–300 ms`) is the most natural rock/fusion lead sweet spot; slow release (`400–1000 ms`) blooms echoes back in like an ambient swell after long held chords decay.
- **INTERDEPENDENCIES:** Active only when `MULTITAP_ATTEN > 0 dB` and dry input triggers `MULTITAP_THRESH`. Distinct from `MULTITAP_ENVRELEASE` (which belongs to the Input Envelope Follower auto-swell engine).

#### `MULTITAP_ENVTHRESH` (Label: `"Envthresh"`, pid=71 — Envelope Threshold)
- **TECHNICAL:** Linear input-trigger threshold spanning `-100` to `0 dB` governing the built-in **Input Envelope Follower** (auto-swell gate) located upstream of the wet multi-tap engine. At `-100 dB`, the envelope remains wide open (auto-swell disabled); raising above noise floor gates the wet input until playing crosses `Envthresh`, triggering an automated ramp-up at `Envattack`.
- **FUNCTIONAL:** Essential engine behind hands-free *A.H. Swell Short* and *A.H. Swell Long* presets. Leave at `-100 dB` for normal immediate echoes; dial around `-55` to `-35 dB` (calibrated just above your guitar's resting noise floor) so each freshly struck chord smoothly fades into the wet multi-tap wash with zero pick attack!
- **INTERDEPENDENCIES:** Directly gates `MULTITAP_ENVATTACK` and `MULTITAP_ENVRELEASE`. Works seamlessly alongside `Mix = 70–100%` (or parallel wet-only routing) so the dry pick click stays hidden during pure violin/synth swells.

#### `MULTITAP_ENVATTACK` (Label: `"Envattack"`, pid=72 — Envelope Attack)
- **TECHNICAL:** Logarithmic fade-in ramp duration spanning `10` to `10000 ms` (`0.01 s` to `10 s`) controlling how slowly the Input Envelope Follower opens the wet send after playing crosses `MULTITAP_ENVTHRESH`.
- **FUNCTIONAL:** Short attack (`10–60 ms`) merely softens harsh pick clicks; medium attack (`150–600 ms`) produces fluid *A.H. Swell Short* bowed-guitar phrasing suitable for legato melodies; long attack (`1000–4000 ms+`) creates slow, cathedral-scale *A.H. Swell Long* ambient chord pads without touching a volume pedal.
- **INTERDEPENDENCIES:** Audible only when `MULTITAP_ENVTHRESH` is raised above `-100 dB` (so the envelope resets between phrases). Pair with generous `Diffusion` and `Feedback` so each swelled chord overlaps smoothly into the next.

#### `MULTITAP_ENVRELEASE` (Label: `"Envrelease"`, pid=73 — Envelope Release)
- **TECHNICAL:** Logarithmic detector reset/decay time spanning `1` to `1000 ms` controlling how quickly the Input Envelope Follower closes back down once input falls below `MULTITAP_ENVTHRESH`, priming the auto-swell for the next note or chord.
- **FUNCTIONAL:** Short release (`20–100 ms`) lets the envelope re-trigger cleanly between brisk chord changes; longer release (`200–600 ms`) keeps the swell open smoothly across legato notes and vibrato without choppy accidental re-triggering.
- **INTERDEPENDENCIES:** Operates alongside `MULTITAP_ENVTHRESH` and `MULTITAP_ENVATTACK`; note that closing the input envelope cuts *new input* into the delay engine while existing delay/diffuser tails continue ringing out naturally!

---

### J. Global Wet EQ & Filtering

#### `MULTITAP_LOWCUT` (Label: `"Low Cut"`, pid=61)
- **TECHNICAL:** Logarithmic wet-path high-pass filter corner frequency spanning `20` to `2000 Hz`, attenuating sub-bass and low-mid energy exclusively on the wet delay output.
- **FUNCTIONAL:** `20–60 Hz` passes full bass weight (best reserved for sparse solo clean pads); **`100–250 Hz`** is the universal mix-ready sweet spot that prevents four stacked delay taps or diffused washes from turning palm-muted riffs and low chords into mud; `350–900 Hz` floats wispy, airy ambient trails cleanly above a dense band; `1000–2000 Hz` creates thin lo-fi telephone/dub echoes.
- **INTERDEPENDENCIES:** Slope steepness is set by `MULTITAP_LOWSLOPE` (`6–36 dB/OCT`). Because `Low Cut` affects only the wet path, it never thins your dry guitar tone. Crucial when running high `Feedback` or dense `Quad Diffusor` / `Quad Tape` washes.

#### `MULTITAP_LOWSLOPE` (Label: `"Low Cut Slope"`, pid=110)
- **TECHNICAL:** Six-option filter order selector (`6`, `12`, `18`, `24`, `30`, `36 dB/OCT`) setting the rolloff steepness below `MULTITAP_LOWCUT`.
- **FUNCTIONAL:** Use gentle `6` or `12 dB/OCT` for natural vintage tape/analog rolloff; step up to `18` or `24 dB/OCT` for tight modern high-gain clarity; use extreme `30` or `36 dB/OCT` for surgical sub-cleanup or synth-like resonant dub filtering.
- **INTERDEPENDENCIES:** Pairs directly with `MULTITAP_LOWCUT`. Slopes steeper than `6 dB/OCT` interact with `MULTITAP_Q` (adding resonant emphasis at the cutoff corner when `Q > 0.707`).
- **ENUM VALUES:**
  - **`6 dB/OCT`** (`ordinal="0"`): *Technical:* 1st-order passive-style rolloff (`-6 dB` per octave below `Low Cut`) with minimal phase shift and no resonant peak. *Functional:* Most natural, organic low-end thinning for vintage *Space Tape* and subtle warm delays.
  - **`12 dB/OCT`** (`ordinal="1"`): *Technical:* 2nd-order filter slope (`-12 dB/oct`) balancing clean low-end removal with smooth musical transition. *Functional:* Everyday studio default for keeping multi-tap washes clean and focused in live mixes.
  - **`18 dB/OCT`** (`ordinal="2"`): *Technical:* 3rd-order steep slope (`-18 dB/oct`) carving low rumble aggressively just below `Low Cut`. *Functional:* Great for tight high-gain lead delays and heavy rhythm rigs where sub-bass boom must vanish quickly.
  - **`24 dB/OCT`** (`ordinal="3"`): *Technical:* 4th-order brickwall-leaning slope (`-24 dB/oct`) offering strong bass rejection and pronounced cutoff resonance at elevated `Q`. *Functional:* Ideal for dramatic *Dub Echo* band-limiting, tight *Aurora Delay* walls, and surgical mix separation.
  - **`30 dB/OCT`** (`ordinal="4"`): *Technical:* 5th-order ultra-steep rolloff (`-30 dB/oct`) imposing near-cliff attenuation below `Low Cut`. *Functional:* Specialty choice for heavily band-limited lo-fi/radio effects and extreme ambient isolation.
  - **`36 dB/OCT`** (`ordinal="5"`): *Technical:* 6th-order maximum-steepness rolloff (`-36 dB/oct`) slicing off virtually all sub-cutoff energy abruptly. *Functional:* Use for hyper-surgical bass elimination on cavernous *Kilimanjaro*/*Quad Diffusor* washes or aggressive dub-siren filter sculpting.

#### `MULTITAP_HIGHCUT` (Label: `"High Cut"`, pid=62)
- **TECHNICAL:** Logarithmic wet-path low-pass filter corner frequency spanning `200` to `20000 Hz`, rolling off treble exclusively on the wet delay output.
- **FUNCTIONAL:** `10000–20000 Hz` preserves hi-fi studio sparkle (*1210*, *PCM Pan*, crisp clean *Rhythmic Bands*); **`3000–6000 Hz`** is the musical guitar sweet spot that softens sharp pick clicks so repeats tuck smoothly behind distorted leads and vocals; `1200–2800 Hz` evokes dark vintage tape/analog warmth (*Space Tape*, *Dub Echo*, *Camera Obscura*); `200–900 Hz` creates dark underwater/subterranean rumbles.
- **INTERDEPENDENCIES:** Rolloff steepness is set by `MULTITAP_HIGHSLOPE` (`6–36 dB/OCT`). Essential companion to `MULTITAP_DIFFMIX` and `MULTITAP_DRIVE` to tame fizz and metallic shimmer on wet trails.

#### `MULTITAP_HIGHSLOPE` (Label: `"High Cut Slope"`, pid=111)
- **TECHNICAL:** Six-option filter order selector (`6`, `12`, `18`, `24`, `30`, `36 dB/OCT`) setting the treble rolloff steepness above `MULTITAP_HIGHCUT`.
- **FUNCTIONAL:** Use `6` or `12 dB/OCT` for natural analog/tape darkening that retains gentle upper air; choose `18–24 dB/OCT` to slice harsh high-gain pick fizz off echoes cleanly; use `30–36 dB/OCT` for dramatic lo-fi/dub band-pass cliffs.
- **INTERDEPENDENCIES:** Pairs directly with `MULTITAP_HIGHCUT`, and slopes steeper than `6 dB/OCT` respond to `MULTITAP_Q` for cutoff resonance.
- **ENUM VALUES:**
  - **`6 dB/OCT`** (`ordinal="0"`): *Technical:* 1st-order gentle treble taper (`-6 dB/oct` above `High Cut`) with zero resonant peak. *Functional:* Most organic, musical high-end darkening for warm tape echoes and smooth ambient washes.
  - **`12 dB/OCT`** (`ordinal="1"`): *Technical:* 2nd-order classic low-pass slope (`-12 dB/oct`) emulating standard studio console/pedal tone filters. *Functional:* Versatile workhorse slope for tucking bright multi-taps neatly behind dry guitar articulation.
  - **`18 dB/OCT`** (`ordinal="2"`): *Technical:* 3rd-order steeper rolloff (`-18 dB/oct`) decisively clearing treble hash above `High Cut`. *Functional:* Ideal for dark high-gain solo delays where cymbal-band fizz must stay out of the repeats.
  - **`24 dB/OCT`** (`ordinal="3"`): *Technical:* 4th-order steep synth/console slope (`-24 dB/oct`) strongly rejecting treble above the corner frequency. *Functional:* Great for dark *Dub Echo* / *Camera Obscura* filtering and focused midrange-only trails.
  - **`30 dB/OCT`** (`ordinal="4"`): *Technical:* 5th-order cliff-like treble rolloff (`-30 dB/oct`). *Functional:* Specialty choice for stark lo-fi AM-radio echoes or ultra-dark ambient beds that stay completely below vocals.
  - **`36 dB/OCT`** (`ordinal="5"`): *Technical:* 6th-order steepest possible low-pass wall (`-36 dB/oct`). *Functional:* Maximum treble isolation for extreme dark pads, underwater effects, and aggressive dub sound design.

#### `MULTITAP_FILTER_TYPE` (Label: `"Filter Type"`, pid=106)
- **TECHNICAL:** Nine-mode programmable wet-bus EQ/filter topology selector (`NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, `LOWSHELF`, `HIGHSHELF`, `PEAKING`, `NOTCH`, `TILT EQ`) operating on the global wet output alongside `Low Cut` and `High Cut`.
- **FUNCTIONAL:** Leave on `NULL` when `Low Cut` and `High Cut` already give you the right wet tone; engage `PEAKING` or `NOTCH` to carve a vocal/guitar frequency pocket out of dense clouds (e.g., `-3 dB` dip at `1–2.5 kHz` so dry solos cut right through!), `LOWSHELF`/`HIGHSHELF` for broad warmth or shimmer, or `TILT EQ` for instant single-knob dark-to-bright wet rebalancing.
- **INTERDEPENDENCIES:** Directly gates `MULTITAP_FREQ`, `MULTITAP_Q`, and `MULTITAP_GAIN` (`Gain` applies ONLY to `LOWSHELF`, `HIGHSHELF`, `PEAKING`, and `TILT EQ`, and is ignored on `NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, and `NOTCH`).
- **ENUM VALUES:**
  - **`NULL`** (`ordinal="0"`): *Technical:* Flat-response bypass leaving the programmable wet EQ band neutral. *Functional:* Default transparent setting when `Low Cut` and `High Cut` alone suffice.
  - **`LOWPASS`** (`ordinal="1"`): *Technical:* Additional resonant low-pass filter passing frequencies below `Frequency` and attenuating highs (`Gain` inactive). *Functional:* Adds extra steep darkening or a resonant cutoff bump on top of `High Cut` for synth-like warm washes.
  - **`BANDPASS`** (`ordinal="2"`): *Technical:* Passes a focused band centered at `Frequency` with width governed by `Q`, rejecting both lows and highs (`Gain` inactive). *Functional:* Creates instant telephone/megaphone/dub-siren band-limited echoes across all four taps at once.
  - **`HIGHPASS`** (`ordinal="3"`): *Technical:* Additional resonant high-pass filter cutting lows below `Frequency` (`Gain` inactive). *Functional:* Clears extra mud or adds airy high-pass resonance to shimmering ambient clouds.
  - **`LOWSHELF`** (`ordinal="4"`): *Technical:* Boosts or cuts all wet frequencies below `Frequency` by `±12 dB` (`Gain`). *Functional:* Adds lush, warm bass weight to thin clean pads (`+2 to +5 dB` below `250 Hz`) or gently tames low-end bloom without a hard cutoff.
  - **`HIGHSHELF`** (`ordinal="5"`): *Technical:* Boosts or cuts all wet frequencies above `Frequency` by `±12 dB` (`Gain`). *Functional:* Adds glassy Lexicon-style air (`+2 to +4 dB` above `4 kHz`) or softly darkens bright trails while keeping subtle upper shimmer intact.
  - **`PEAKING`** (`ordinal="6"`): *Technical:* Constant-Q parametric bell filter boosting or cutting `±12 dB` around `Frequency` with bandwidth set by `Q`. *Functional:* Premier mix-engineering tool — carve `-2 to -5 dB` at `800–2500 Hz` so dense ambient echoes hug around your dry lead guitar instead of masking it.
  - **`NOTCH`** (`ordinal="7"`): *Technical:* Band-reject filter deeply attenuating a narrow slice at `Frequency` set by `Q` (`Gain` inactive). *Functional:* Surgically removes an annoying resonant frequency peak or ringing note inside high-feedback comb/diffuser trails.
  - **`TILT EQ`** (`ordinal="8"`): *Technical:* Dual-slope see-saw EQ pivoting at `Frequency`, simultaneously boosting one side by `Gain` and cutting the opposite side by the same amount. *Functional:* Fastest one-knob wet tonal macro — dial `-1.5 to -4 dB` to make any bright preset warm and moody, or `+2 dB` to lift a dark tape wash.

#### `MULTITAP_FREQ` (Label: `"Frequency"`, pid=107)
- **TECHNICAL:** Logarithmic cutoff, center, shelf-knee, or pivot frequency spanning `100` to `10000 Hz` for the global programmable wet filter (`MULTITAP_FILTER_TYPE`).
- **FUNCTIONAL:** Target `150–350 Hz` for `LOWSHELF` body or mud cuts, `700–2500 Hz` for `PEAKING` lead-clarity pockets or `BANDPASS` radio/dub echoes, `800–1200 Hz` as a balanced `TILT EQ` pivot, and `3500–8000 Hz` for `HIGHSHELF` air or fizz taming.
- **INTERDEPENDENCIES:** Meaning is governed by `MULTITAP_FILTER_TYPE` (inert when `Filter Type = NULL`); pairs with `MULTITAP_Q` and `MULTITAP_GAIN`.

#### `MULTITAP_Q` (Label: `"Q"`, pid=108)
- **TECHNICAL:** Logarithmic quality-factor / resonance control spanning `0.01` to `10` (`0.707` = maximally flat Butterworth) shaping bandwidth/resonance on the global programmable wet filter (`MULTITAP_FILTER_TYPE`) and cutoff resonance on `Low Cut` / `High Cut` when their slopes exceed `6 dB/OCT`.
- **FUNCTIONAL:** Use low-to-moderate values (`0.4–0.9`) for broad, musical `PEAKING` pockets and smooth shelf knees; push `2.0–8.0` for narrow surgical `NOTCH` cleanup, vocal `BANDPASS` focus, or resonant synth-style `LOWPASS` peaks.
- **INTERDEPENDENCIES:** Interacts with `MULTITAP_FILTER_TYPE`, `MULTITAP_FREQ`, `MULTITAP_GAIN`, and steeper `LOWSLOPE`/`HIGHSLOPE` settings (`12–36 dB/OCT`). Note: distinct from per-tap Bandpass `Q 1–4` (`MULTITAP_Q1..4`).

#### `MULTITAP_GAIN` (Label: `"Gain"`, pid=109)
- **TECHNICAL:** Linear boost/cut control spanning `-12` to `+12 dB` applied by the global wet programmable filter on gain-bearing modes (`LOWSHELF`, `HIGHSHELF`, `PEAKING`, `TILT EQ`).
- **FUNCTIONAL:** Subtle `±2 to 4 dB` cuts or lifts polish dense multi-tap washes into studio perfection (e.g., `-3 dB` `PEAKING` cut around `1.5 kHz` to carve lead space, or `-2.5 dB` `TILT EQ` to warm up bright stereo trails).
- **INTERDEPENDENCIES:** Active ONLY when `MULTITAP_FILTER_TYPE` is `LOWSHELF`, `HIGHSHELF`, `PEAKING`, or `TILT EQ`; completely ignored on `NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, and `NOTCH`.

---

### K. Mix, I/O Routing & Bypass Controls

#### `MULTITAP_INPUTSELECT` (Label: `"Input Select"`, pid=103)
- **TECHNICAL:** Three-way stereo input router (`L+R`, `LEFT`, `RIGHT`) choosing which upstream channel(s) feed the MultiTap wet processing core.
- **FUNCTIONAL:** Leave on `L+R` for standard mono or stereo chains; choose `LEFT` or `RIGHT` when placing MultiTap downstream of a hard-panned dual-amp or stereo-split grid so it processes only one isolated signal channel.
- **INTERDEPENDENCIES:** Audible difference appears only when upstream blocks deliver distinct Left and Right signals.
- **ENUM VALUES:**
  - **`L+R`** (`ordinal="0"`): *Technical:* Sums Left and Right input channels equally into the MultiTap engine (default). *Functional:* Standard choice for normal guitar chains and balanced stereo setups.
  - **`LEFT`** (`ordinal="1"`): *Technical:* Feeds only the Left input channel into the wet engine and ignores the Right input. *Functional:* Use to dedicate a MultiTap block strictly to the left side of a dual-amp or stereo-split preset.
  - **`RIGHT`** (`ordinal="2"`): *Technical:* Feeds only the Right input channel into the wet engine and ignores the Left input. *Functional:* Use to process only the right side of a hard-panned dual-amp or stereo-split preset.

#### `MULTITAP_INGAIN` (Label: `"Input Gain"`, pid=36)
- **TECHNICAL:** Linear pre-effect wet-send scalar (`0` to `100 %`, default `100%`) attenuating the signal entering the MultiTap delay/diffuser core without changing dry pass-through level or cutting off already-ringing tails.
- **FUNCTIONAL:** Assign an expression pedal or scene controller to `Input Gain` to swell specific notes or chords into a towering *Quad Diffusor* or *Aurora Delay* cloud and then drop back to `0%` so those trails float uninterrupted while you play dry phrases over them — vastly cleaner than automating `Mix`. Also tames hot upstream signals before `Drive`.
- **INTERDEPENDENCIES:** Upstream of Envelope Follower, Diffuser, Feedback, `Drive`, and `Mix`. Setting `Input Gain = 0%` produces the same smooth spillover cutoff as `Bypass Mode = MUTE FX IN` without bypassing the block.

#### `MULTITAP_MIX` (Label: `"Mix"`, pid=31)
- **TECHNICAL:** Linear wet/dry blend control (`0` to `100 %`) following Fractal Audio's Mix Law: from `0%` to `50%`, dry stays at unity (`0 dB`) while wet rises to unity; at `50%`, dry and wet are equal; above `50%`, wet holds unity while dry tapers to silence at `100%` (wet only).
- **FUNCTIONAL:** In **series** routing, typical sweet spots are `15–30%` for rhythmic/lead delays (*Aurora*, *Shadows*, *L-C-R-C*), `30–50%` for lush choruses (*1210*, *Quad Chorus*, *A.H. Clean*) and ambient washes (*Quad Diffusor*, *Matterhorn*), and `70–100%` for pure *A.H. Swell* synth pads. On a **parallel wet-only branch**, **ALWAYS set `Mix = 100%`** (or `Kill Dry = ON`) and control wet depth via `Level` or `Input Gain`.
- **INTERDEPENDENCIES:** Directly coupled to `MULTITAP_KILLDRY`, `MULTITAP_LEVEL`, `MULTITAP_INGAIN`, and `MULTITAP_BYPASSMODE`. Leaving `Mix < 100%` (with `Kill Dry = OFF`) on a parallel branch leaks a duplicate dry copy causing `+6 dB` volume jumps and phase/comb cancellation.

#### `MULTITAP_KILLDRY` (Label: `"Kill Dry"`, pid=120)
- **TECHNICAL:** Two-state boolean switch (`OFF`, `ON`) that zeroes the internal dry signal path completely regardless of `MULTITAP_MIX`, turning `Mix` into a pure wet-output level control.
- **FUNCTIONAL:** Enable (`ON`) whenever running MultiTap on a parallel grid row alongside a dry shunt so you can adjust `Mix` freely without ever accidentally leaking dry audio into the rejoin node. Keep `OFF` for normal series placement.
- **INTERDEPENDENCIES:** Overrides the dry component of `MULTITAP_MIX`. Pair `Kill Dry = ON` (or `Mix = 100%`) with `Bypass Mode = MUTE FX IN` or `MUTE IN` (never `THRU`) for bulletproof, comb-filter-free parallel wet routing.
- **ENUM VALUES:**
  - **`OFF`** (`ordinal="0"`): *Technical:* Standard wet/dry blending governed by `MULTITAP_MIX`. *Functional:* Normal setting for all series signal chains.
  - **`ON`** (`ordinal="1"`): *Technical:* Permanently mutes internal dry pass-through; `Mix` acts strictly as a wet-path volume trim. *Functional:* Mandatory safety switch for parallel wet-only branches where dry audio runs on a separate grid row.

#### `MULTITAP_LEVEL` (Label: `"Level"`, pid=32)
- **TECHNICAL:** Post-mix output gain trim spanning `-80` to `+20 dB` (default `0.0 dB`), scaling the block's final output cleanly without altering internal feedback gain, `Drive` saturation, or ducker thresholds.
- **FUNCTIONAL:** In series, adjust near `0 dB` (or `-1` to `-3 dB` when four loud summed taps boost perceived loudness) for seamless unity-gain scene matching. On a `100%`-wet parallel branch, `Level` is your primary wet-return fader (commonly `-14` to `-6 dB`).
- **INTERDEPENDENCIES:** Critically interacts with `MULTITAP_BYPASSMODE`: in `MUTE FX IN` and `MUTE FX OUT` modes, `Level` continues to scale the dry pass-through signal even when bypassed — keep `Level` near `0 dB` in series spillover chains to avoid volume drops on bypass!

#### `MULTITAP_PAN` (Label: `"Pan"`, pid=33 — FM9-Edit: *Balance*)
- **TECHNICAL:** Linear block-level output stereo balance control spanning `-100` (full left, attenuating right) through `0` (centered stereo) to `+100` (full right, attenuating left).
- **FUNCTIONAL:** Keep centered at `0` for normal stereo rigs; offset left or right when pairing two parallel MultiTap instances panned oppositely or to rebalance an asymmetric dual-amp stereo image.
- **INTERDEPENDENCIES:** Stacks downstream of per-tap `PAN1..4` and `MSTRPAN`. Continues to affect dry pass-through when bypassed in `MUTE FX IN` and `MUTE FX OUT` modes.

#### `MULTITAP_BYPASSMODE` (Label: `"Bypass Mode"`, pid=34)
- **TECHNICAL:** Five-state bypass routing topology switch (`THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`) controlling how dry pass-through and wet delay/diffuser tails behave upon bypass.
- **FUNCTIONAL:** Use **`MUTE FX IN`** for almost all **series** MultiTap placements so trails spill over naturally across scenes; use **`MUTE IN`** (or `MUTE FX IN` with `Mix = 100%` / `Kill Dry = ON`) on **parallel wet-only branches** for natural spillover with zero dry bleed; **NEVER use `THRU` on a parallel branch** alongside a dry shunt (it leaks a second dry signal causing `+6 dB` boost and comb filtering!).
- **INTERDEPENDENCIES:** Interacts closely with `MULTITAP_MIX`, `MULTITAP_KILLDRY`, `MULTITAP_LEVEL`, and `MULTITAP_PAN`.
- **ENUM VALUES:**
  - **`THRU`** (`ordinal="0"`): *Technical:* Routes input straight to output unprocessed upon bypass, disconnecting the wet engine and bypassing `Level` and `Pan/Balance` immediately. *Functional:* Cuts trails abruptly; use only in series when you want zero spillover and true unity dry bypass — never on a parallel wet-only branch.
  - **`MUTE FX OUT`** (`ordinal="1"`): *Technical:* Silences the wet MultiTap output instantly while passing dry signal through the block's `Level` and `Pan/Balance`. *Functional:* Use in series when echoes must stop cleanly on a rhythmic cue without muting your dry guitar.
  - **`MUTE OUT`** (`ordinal="2"`): *Technical:* Mutes the entire block output (both wet and dry paths) instantaneously on bypass. *Functional:* Clean hard-cutoff option for parallel wet-only chorus/multitap branches (*1210*, *Quad Chorus*) with zero dry leak; in series, bypassing mutes the entire signal chain.
  - **`MUTE FX IN`** (`ordinal="3"`): *Technical:* Cuts new audio feeding the wet MultiTap engine while leaving the wet output open so active delay/diffuser tails decay naturally; dry audio continues through `Level` and `Pan/Balance`. *Functional:* Gold-standard spillover setting for serial MultiTap delays (and safe on parallel branches when `Mix = 100%` or `Kill Dry = ON`).
  - **`MUTE IN`** (`ordinal="4"`): *Technical:* Mutes both dry and wet input feeds into the block while keeping the wet output open so existing buffer tails fade naturally. *Functional:* Ideal spillover choice for `100%`-wet parallel branches, guaranteeing smooth ambient decay with zero possibility of dry doubling.

---

## 4. Interactions Summary

1. **`MULTITAP_PRESETS` (`Type`) vs. `MULTITAP_BASETYPE` (`Algorithm Type`):** Always pick `Type` first — it loads both the underlying DSP architecture (`BASETYPE`) and factory defaults for all 4 taps, modulation, and FX. Changing `Algorithm Type` manually switches which sub-engines are active (e.g., in-loop vs. out-of-loop Bandpass filters between `Quad-Tap` and `Quad-Tap Band`, per-line Comb/Ring/Chorus + Cross-Feedback in `Quad Parallel`/`Quad Series`, or virtual tape `Speed` in `Quad Tape`).
2. **Tempo Overrides Manual Time & LFO Rate:** Setting `TEMPO1..4` to anything other than `NONE` overrides `TIME1..4` respectively; similarly, non-`NONE` `LFOTEMPO1..2` overrides `RATE1..2`, and non-`NONE` `FLTTEMPO` overrides `FLTRATE`. Tempo-derived tap times are still scaled multiplicatively by `MSTRTIME` (`0–100%`).
3. **Twelve Global `Mstr*` Macro Scalers & Three Crucial Quirks:**
   - `MSTRQ` (`0.1–10`): Leaving `MSTRQ` at minimum (`0.1`) effectively bypasses/neutralizes per-tap Bandpass filters (`FREQ1..4` / `Q1..4`). Raise `MSTRQ` to engage bandpass filtering!
   - `MSTRCOMBGAIN` (`-100..+100%`): Defaults to `0%` on standard templates; you **must** move `MSTRCOMBGAIN` off `0%` to hear `COMBTIME1..4` / `COMBGAIN1..4`.
   - `MSTRPAN` (`-100..+100%`): `0%` collapses stereo width to mono; negative values invert Left/Right stereo placement automatically.
4. **Quadrature LFO Phase Geometry (`LFOPHASE1`, `LFOPHASE2`, `FLTPHASE`):** The dialed `0–180 deg` angle offsets **Tap 2** relative to Tap 1 (`0°`), while **Tap 3** is locked `180°` opposite Tap 1 and **Tap 4** is locked `180°` opposite Tap 2. At `90 deg`, all four taps rotate in exact `0° / 90° / 180° / 270°` quadrature. All three phase parameters are ignored when their corresponding `LFOTYPE` is `RANDOM`.
5. **Cross-Feedback & Compound Loop Stability (`FEEDBACK12..41` + `FEEDBACK1..4`):** In `Quad Parallel` and `Quad Series`, self-feedback (`FEEDBACK1..4`) and sequential cross-feedback (`12`, `23`, `34`, `41`) sum energetically inside the loop (and pass through in-loop Comb Filters, Ring Modulators, and `Drive`). Keep per-path feedback moderate (`20–55%`), trim low/high cut (`120 Hz` / `4500 Hz`), and use `MSTRFDBK` as your master stability throttle.
6. **Tape Motor Physics (`Quad Tape Delay`):** Confirmed via FW 13.00 `tab_vector_exact` on 6 subtypes (`Quad Tape Delay`, `Ambient Quad Tape`, `Ambient Tape Delay`, `Space Tape`, `Dub Echo`, `Matterhorn`). `SPEED` (`0.5–2.0`) scales all four head delay times inversely and pitch-shifts recirculating echoes dynamically in real time; `FBKSEND` (`0–3`) selects which head feeds `FEEDBACK`.
7. **Ducker vs. Input Envelope Follower:** The **Ducker** (`THRESH`, `ATTEN`, `RELEASE`) ducks the *wet output* downward while you play loudly and brings echoes back when you pause (for crisp leads). The **Input Envelope Follower** (`ENVTHRESH`, `ENVATTACK`, `ENVRELEASE`) fades the *wet input* slowly upward after you strike a note (for pick-free Holdsworth swells). They are independent and can even be combined!
8. **Parallel Wet-Only Safety Rules:** Whenever MultiTap sits on a parallel grid row alongside a dry shunt, ALWAYS set **`Mix = 100 %`** (and/or **`Kill Dry = ON`**), set **`Bypass Mode = MUTE FX IN`** or **`MUTE IN`** (NEVER `THRU`, which injects a `+6 dB` duplicate dry path and comb filtering on bypass), and blend wet return loudness with **`Level`** (or **`Input Gain`**).

---

## 5. Recipes

### Recipe 1: Leon Todd–Style 1210 Stereo Spatial Widener & Rack Chorus
*Source: Leon Todd Fractal Audio "Tuesday Tone Tips" / Multi-Delay 1210 & Quad Chorus techniques*
```text
Type = 1210
Algorithm Type = Quad Parallel Delay
Time 1 = 7 ms
Time 2 = 11 ms
Time 3 = 16 ms
Time 4 = 22 ms
Tempo 1 = NONE
Tempo 2 = NONE
Tempo 3 = NONE
Tempo 4 = NONE
Level 1 = 100 %
Level 2 = -100 %
Level 3 = 85 %
Level 4 = -85 %
Pan 1 = -100
Pan 2 = 100
Pan 3 = -65
Pan 4 = 65
Mstrpan = 100 %
Mstrfdbk = 0 %
Drate 1 = 0.35 Hz
Drate 2 = 0.52 Hz
Drate 3 = 0.71 Hz
Drate 4 = 0.94 Hz
Ddepth 1 = 35 %
Ddepth 2 = 40 %
Ddepth 3 = 38 %
Ddepth 4 = 42 %
Mstrdrate = 100 %
Mstrddepth = 65 %
Low Cut = 120 Hz
High Cut = 8000 Hz
Mix = 38 %
Bypass Mode = MUTE FX OUT
```
**Why it works:** Four short, non-repeating micro-delays (`7–22 ms`) modulated at staggered non-harmonic LFO rates (`0.35–0.94 Hz`) with phase-inverted opposing stereo taps (`Level 2/4` negative) replicate the unmistakable three-dimensional width of a TC Electronic 1210 without obvious pitch wobble. Keep `Mix` around `30–40%` for glassy clean chords or `18–25%` to widen stereo high-gain rhythm/lead tones.

### Recipe 2: Andy Timmons / Keeley Halo Singing Lead ("Aurora Halo")
*Source: Fractal Audio Firmware 20 / FM9 Aurora Delay architecture & Fractal Forum Halo threads*
```text
Type = Aurora Delay
Algorithm Type = Quad Parallel Delay
Tempo 1 = 1/8 DOT
Tempo 2 = 1/4
Tempo 3 = 1/8 DOT
Tempo 4 = 1/4
Mstrtime = 100 %
Feedback 12 = 38 %
Feedback 23 = 32 %
Feedback 34 = 38 %
Feedback 41 = 28 %
Mstrfdbk = 85 %
Pan 1 = -85
Pan 2 = 85
Pan 3 = -55
Pan 4 = 55
Diffusion = 32 %
Diffusion Time = 45 %
Diffusion Mod Rate = 0.45 Hz
Diffusion Mod Depth = 22 %
Low Cut = 150 Hz
Low Cut Slope = 12 dB/OCT
High Cut = 3800 Hz
High Cut Slope = 12 dB/OCT
Threshold = -38 dB
Atten = 6 dB
Release = 220 ms
Mix = 28 %
Bypass Mode = MUTE FX IN
```
**Why it works:** Interlocking dotted-eighth and quarter-note parallel lines cross-coupled via `Feedback 12..41` weave a seamless stereo echo "halo" that never sounds cluttered or stiff, while moderate modulated Diffusion softens pick transients into a reverb-like cushion. A gentle `6 dB` Ducker tucks repeats beneath fast lead runs and lets them bloom between phrases.

### Recipe 3: Golden-Ratio Quad Diffusor Lush Ambient Cloud
*Source: Fractal Audio Blocks Guide (Quad Diffusor non-integer staggered times recommendation)*
```text
Type = Quad Diffusor
Algorithm Type = Diffusor
Time 1 = 400 ms
Time 2 = 647 ms
Time 3 = 1047 ms
Time 4 = 1694 ms
Tempo 1 = NONE
Tempo 2 = NONE
Tempo 3 = NONE
Tempo 4 = NONE
Mstrtime = 100 %
Pan 1 = -100
Pan 2 = -40
Pan 3 = 40
Pan 4 = 100
Mstrpan = 100 %
Mstrfdbk = 72 %
Diffusion = 80 %
Diffusion Time = 70 %
Diffusion Mod Rate = 0.35 Hz
Diffusion Mod Depth = 28 %
Low Cut = 180 Hz
Low Cut Slope = 12 dB/OCT
High Cut = 4200 Hz
High Cut Slope = 12 dB/OCT
Filter Type = PEAKING
Frequency = 1400 Hz
Q = 0.8
Gain = -3 dB
Mix = 42 %
Bypass Mode = MUTE FX IN
```
**Why it works:** Spacing the four taps by the Golden Ratio (`×1.618`: `400`, `647`, `1047`, `1694 ms`) prevents echoes from ever aligning on common multiples, dissolving rhythmic periodicity into a silky, cavernous pseudo-reverb. Adding `Diffusion Mod Depth = 28%` eliminates metallic shimmer while the `-3 dB` wet `PEAKING` dip at `1400 Hz` carves a crystal-clear pocket for dry guitar articulation.

### Recipe 4: Rhythmic Band-Filtered Stereo Arpeggio (Clean Non-Thinning Tails)
*Source: Fractal Audio Blocks Guide (Quad-Tap Band Delay out-of-loop bandpass topology)*
```text
Type = Quad Tap Band Delay
Algorithm Type = Quad-Tap Band Delay
Tempo 1 = 1/16
Tempo 2 = 1/8
Tempo 3 = 1/8 DOT
Tempo 4 = 1/4
Level 1 = 100 %
Level 2 = 90 %
Level 3 = 95 %
Level 4 = 85 %
Feedback 1 = 0 %
Feedback 2 = 0 %
Feedback 3 = 0 %
Feedback 4 = 48 %
Mstrfdbk = 100 %
Pan 1 = -90
Pan 2 = -30
Pan 3 = 30
Pan 4 = 90
Frequency 1 = 420 Hz
Frequency 2 = 880 Hz
Frequency 3 = 1750 Hz
Frequency 4 = 3400 Hz
Q 1 = 2.2
Q 2 = 2.2
Q 3 = 2.2
Q 4 = 2.2
Mstrfreq = 1.0
Mstrq = 1.2
Filter LFO Rate = 0.6 Hz
Filter LFO Depth = 25 %
Filter LFO Type = SINE
Filter LFO Phase = 90 deg
Diffusion = 10 %
Mix = 34 %
Bypass Mode = MUTE FX IN
```
**Why it works:** Because `Quad-Tap Band Delay` places its four Bandpass filters **outside** the feedback loop, each tap steps up melodically across frequency bands (`420 → 880 → 1750 → 3400 Hz`) from left to right while feeding back cleanly from Tap 4 (`48%`) without thinning out into a resonant whistle on subsequent repeats. Subtle `90 deg` quadrature Filter LFO motion keeps the pattern breathing organically.

### Recipe 5: Warm Jam-Band / Dub Multi-Head Tape Swirl (Expression Varispeed)
*Source: Fractal Audio Blocks Guide & Forum Quad Tape Delay varispeed motor techniques*
```text
Type = Space Tape
Algorithm Type = Quad Tape Delay
Time 1 = 165 ms
Time 2 = 330 ms
Time 3 = 495 ms
Time 4 = 660 ms
Speed = 1.0 (assign Expression Pedal: 0.70–1.35 for live pitch warp)
Fbksend = 3
Feedback = 58 %
Rate 1 = 0.45 Hz
Depth 1 = 18 %
LFO 1 Type = SINE
LFO 1 Phase = 90 deg
Rate 2 = 5.2 Hz
Depth 2 = 8 %
LFO 2 Type = RANDOM
Diffusion = 25 %
Diffusion Time = 35 %
Low Cut = 160 Hz
Low Cut Slope = 12 dB/OCT
High Cut = 2600 Hz
High Cut Slope = 18 dB/OCT
Mix = 32 %
Bypass Mode = MUTE FX IN
```
**Why it works:** Evenly spaced four-head timing (`165/330/495/660 ms`) returning from Head 4 (`Fbksend = 3`) produces a hypnotic Roland Space Echo cascade, layered with slow Sine wow (`0.45 Hz`) and subtle fast Random flutter (`5.2 Hz`). Rocking an expression pedal on `Speed` bends both delay time and pitch of recirculating tails simultaneously for authentic physical tape-deck dub swirls.

### Recipe 6: Allan Holdsworth Hands-Free Synth-Pad Swell
*Source: Fractal Audio Multi-Delay A.H. Swell / Yamaha UD-Stomp lineage & Forum Holdsworth threads*
```text
Type = A.H. Swell Long
Algorithm Type = Quad Parallel Delay
Time 1 = 210 ms
Time 2 = 335 ms
Time 3 = 480 ms
Time 4 = 640 ms
Mstrfdbk = 68 %
Pan 1 = -100
Pan 2 = -45
Pan 3 = 45
Pan 4 = 100
Drate 1 = 0.30 Hz
Drate 2 = 0.48 Hz
Drate 3 = 0.67 Hz
Drate 4 = 0.89 Hz
Ddepth 1 = 42 %
Ddepth 2 = 45 %
Ddepth 3 = 42 %
Ddepth 4 = 46 %
Mstrddepth = 80 %
Diffusion = 75 %
Diffusion Time = 65 %
Diffusion Mod Rate = 0.4 Hz
Diffusion Mod Depth = 25 %
Envthresh = -48 dB
Envattack = 900 ms
Envrelease = 180 ms
Low Cut = 140 Hz
High Cut = 4500 Hz
Mix = 85 %
Bypass Mode = MUTE FX IN
```
**Why it works:** Setting `Envthresh = -48 dB` with a `900 ms` `Envattack` erases the guitar's pick transient automatically before audio enters the four diffused, independently chorused parallel lines, transforming clean jazz chords into seamless bowed-string / synth-pad swells without needing a volume pedal.

### Recipe 7: Comb-Filter-Free Parallel Wet-Only Studio Multitap Bus
*Source: Fractal Audio Wiki & FM9 Owner's Manual Parallel Routing Best Practices*
```text
Type = PCM Circular
Mix = 100 %
Kill Dry = ON
Level = -10 dB
Input Gain = 100 % (optional Expression Pedal 0–100 % for wet throws)
Bypass Mode = MUTE IN
Low Cut = 150 Hz
Low Cut Slope = 12 dB/OCT
High Cut = 4800 Hz
High Cut Slope = 12 dB/OCT
```
**Why it works:** Placing MultiTap on a parallel row alongside a dry shunt with `Mix = 100%`, `Kill Dry = ON`, and `Bypass Mode = MUTE IN` guarantees zero duplicate dry bleed, zero `+6 dB` bypass jumps, and zero comb filtering while keeping natural spillover intact. `Level` acts as a clean studio aux-return fader, and attaching an expression pedal to `Input Gain` lets you throw individual phrases into the rotating Lexicon wash at will.

---

## 6. Source Discrepancies

- **Compact Catalog Display Labels vs. FM9-Edit Expanded Screen Labels:** The authoritative FW 13.00 hardware catalog uses compact internal labels on several macro and specialty controls (`Mstrtime`, `Mstrlvl`, `Mstrpan`, `Mstrfreq`, `Mstrq`, `Mstrfdbk`, `Mstrrate`, `Mstrdepth`, `Mstrcombtime`, `Mstrcombgain`, `Mstrringfreq`, `Mstrringmix`, `Mstrdrate`, `Mstrddepth`, `Combtype`, `Combtime 1–4`, `Combgain 1–4`, `Ringfreq 1–4`, `Ringmix 1–4`, `Drate 1–4`, `Ddepth 1–4`, `Envthresh`, `Envattack`, `Envrelease`, `Fbksend`, `Atten`, `Speed`, `Pan`), whereas FM9-Edit and the Blocks Guide often display expanded human titles (e.g., *Master Time*, *Master Comb Depth*, *Motor Speed*, *Feedback Send*, *Balance*). Both forms are cross-referenced throughout §3 while keeping exact FW 13.00 catalog symbols and labels authoritative.
- **`MULTITAP_DRIVE` Catalog Range (`5 .. 5000`):** The binary-mined FW 13.00 catalog exposes `MULTITAP_DRIVE` (pid=65, `kind=82`) with `rawMin=0.5`, `rawMax=500.0`, `scale=10.0` (yielding `5..5000`, unitless), paralleling Fractal's `kind=82` saturation curve used by `DELAY_DRIVE` / `CHORUS_DRIVE` / `ROTARY_DRIVE` (`0.5..500`) scaled 10×; front-panel/editor UI views may map this internal curve onto a friendlier `0–10` style knob readout.
- **`MULTITAP_FBKSEND` (`0 .. 3`) vs. Blocks Guide `Feedback Send / Return`:** Earlier Axe-Fx/Blocks Guide descriptions of `Quad Series Delay` describe both *Feedback Send* and *Feedback Return* (1–4); in the authoritative FW 13.00 FM9 catalog, the single controllable parameter is `MULTITAP_FBKSEND` (pid=59, continuous `0..3` mapping taps 1–4), and `tab_vector_exact` confirms it is active across all six `Quad Tape Delay` subtypes as well.
- **2023 Blocks Guide Sub-type Coverage vs. FW 13.00 (39 Types):** Several factory voiced presets present in FW 13.00 — including `Aurora Delay`, `Kilimanjaro`, `Camera Obscura`, `Strange Things`, `Matterhorn`, and `Centaurus X-3` — were introduced in later Axe-Fx III / FM9 firmware expansions after earlier printings of the Blocks Guide. Additionally, the FW 13.00 `tab_vector_exact` visibility audit confirms that `Matterhorn` runs specifically on the **`Quad Tape Delay`** engine alongside `Quad Tape Delay`, `Ambient Quad Tape`, `Ambient Tape Delay`, `Space Tape`, and `Dub Echo`.
- **Per-Line Chorus/Delay Mod (`DRATE1..4` / `DDEPTH1..4`) vs. Global Diffusion Mod (`DIFFRATE` / `DIFFDEPTH`):** Firmware expansions added dedicated global **Diffusion Mod Rate/Depth** (`MULTITAP_DIFFRATE`, `MULTITAP_DIFFDEPTH`, pids 112–113) alongside the existing per-line chorus/delay-mod oscillators (`MULTITAP_DRATE1..4`, `MULTITAP_DDEPTH1..4`, pids 95–102) and shared `LFO 1`/`LFO 2` (`RATE1..2`, `DEPTH1..2`, pids 21–24); older documentation sometimes conflates these modulation layers.

---

## 7. Sources

1. **Fractal Audio Wiki — Multitap Delay Block** (Tier 1): https://wiki.fractalaudio.com/wiki/index.php?title=Multitap_Delay_block
2. **Fractal Audio Blocks Guide (June 2023)** (Tier 1): https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf
3. **Fractal Audio FM9 Owner's Manual** (Tier 1): https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf
4. **Fractdoc — Multitap Delay Block & Voiced Subtypes Reference** (Tier 2): https://fractdoc.com/blocks/multitap-delay/
5. **Fractal Audio Forum — Multitap Delay Aurora Delay / Keeley Halo & Quad Parallel Cross-Feedback Discussion** (Tier 2): https://forum.fractalaudio.com/threads/keeley-halo-delay.184699/
6. **Fractal Audio Forum — Exploring the Multitap Delay Block (Quad Diffusor, 1210, Allan Holdsworth & Quad Tape Tips)** (Tier 2): https://forum.fractalaudio.com/threads/multitap-delay-tips-and-tricks.176821/
7. **Leon Todd — Fractal Audio Tuesday Tone Tips: Multitap Delay, 1210 Chorus & Ambient Washes** (Tier 2): https://www.youtube.com/@LeonTodd
8. **Fractal Audio FM9 FW 13.00 Authoritative Catalog (`fm9_fw13_unified_catalog.json`)** (Tier 1 Hardware Truth): Binary-mined FW 13.00 parameter definitions, ranges, tapers, enum vocabularies, and `tab_vector_exact` subtype visibility metadata.
