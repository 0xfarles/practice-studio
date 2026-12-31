# FM9 Block Dossier: PlexDelay (`PLEX`) — Firmware 13.00

- **Block Family:** `PLEX` (`PlexDelay`, Grid label `PlexDly`, Abbreviation `PLX`)
- **Hardware Platform:** Fractal Audio FM9 (Firmware `13.00`)
- **Instances / Channels:** `2` instances, `4` channels per instance (`A`–`D`)
- **Sub-types:** `45` factory Types (`PLEX_PRESETS`, ordinals `0`–`44`: `5` core algorithm archetypes + `40` curated preset voicings)
- **Controllable Parameters:** `92` controls (authoritative FW 13.00 catalog)
- **System Capabilities:** Supports preset **Spillover** (via `Bypass Mode = MUTE FX IN` / `MUTE IN`); runs on the FM9 main effects DSP (typical footprint **~11–18% CPU** depending on `Numdlines` and base algorithm — e.g., **~11–12%** for 4-line lean/Econo Shimmer patches up to **~18%** for 8-line Golden Shimmer); supports per-line and LFO **Tempo sync** (`78` divisions each)

---

## 1. Overview

The **PlexDelay** block (`PLEX`, grid label `PlexDly`) is the FM9's flagship **8×8 Feedback Delay Network (FDN)** and ambient soundscape synthesizer. Unlike a conventional linear or parallel multi-tap delay where each delay line feeds only back into itself, a "plex" (multiplexer) matrix cross-couples **4, 6, or 8 independent delay lines** (`PLEX_NUMDLINES`, encoded `2`–`4` stereo pairs) so every delay line feeds back both into itself and into **every other delay line** in the network via a unitary diffusion matrix (`PLEX_DIFFUSION`). At low diffusion, those 4–8 lines behave as crisp, tempo-syncable multi-tap echoes; as matrix diffusion and decay rise, the rapidly multiplying cross-reflections smear transients into lush, velvety, stadium-sized reverbs without metallic ringing — and when paired with per-line micro-detuners (`±50 cents`) or full-range pitch shifters (`±24 semitones`) inside the feedback loops, a single PlexDelay block delivers cavernous `Plex Verb` pads, crystalline `Shimmer Verb` angel-wings, 1980s stereo micro-detune washes, and psychedelic reverse clouds.

Surrounding the 8×8 FDN matrix is a complete studio ambient workstation: an **Input Envelope Follower** (`Envthresh`/`Envattack`/`Envrelease`) for hands-free violin-like auto-swells, a **Pre-Matrix Input Diffuser** (`PLEX_DIFFMIX` + `PLEX_DIFFTIME`) with its own **Modulation LFO** (`Lforate`/`Lfodepth`/`LFO Tempo`), **Pre-Delay** (`0–250 ms`), **Forward/Reverse Granular Splicing** (`5–50 ms`), wet-path **Low/High Cut** filters, a **12-mode Programmable Wet Filter** (`NULL` through `PEAKING 2` / `TILT EQ`) driven by a **dedicated 11-waveform Filter LFO** (including `RANDOM` sample-and-hold), a **Dynamic Ducker** (`Atten`/`Threshold`/`Release`), five **Master Global Scalers** (`Mstrtime`, `Mstrlvl`, `Mstrpan`, `Mstrpitch`, `Mstrdtn`), and an **Infinite Hold/Stack Freeze** engine (`OFF`/`STACK`/`HOLD`).

**Hardware & DSP Lineage:** PlexDelay does not model a single vintage pedal; instead, it distills decades of high-end studio FDN reverberation and pitch-delay engineering — tracing from Michael Gerzon's and Jean-Marc Jot's unitary Feedback Delay Networks, David Griesinger's modulated **Lexicon 224/480L/PCM** spaces, **Eventide H3000/Blackhole/Crystals** pitch-matrix washes, and **Brian Eno / Daniel Lanois** octave-shimmer feedback chains (popularized in pedal form by the **Strymon BigSky** *Cloud* / *Chorales* and **Eventide Space**). Originally introduced inside the Axe-Fx II's Multi-Delay block as the "Plex Detune" and "Plex Shift" algorithms, Fractal Audio promoted PlexDelay to a dedicated standalone block in the Axe-Fx III / FM9 / FM3 generation, expanding it to 8 lines, adding `Plex Verb` and `Shimmer Verb`, adding the programmable Filter + Filter LFO, decoupling `Master Pitch` from `Master Detune`, and curating 45 factory Types.

**FM9 CPU Strategy:** Because the FM9's dedicated Reverb DSP core handles the `Reverb` block while `PlexDelay` shares the main effects DSP core, PlexDelay typically consumes **~11–18% CPU** on the FM9 depending on algorithm and delay-line count (~11–12% on 4-line `Econo Shimmer` or lean `Plex Delay`/`Plex Verb` voicings; up to ~18% on dense 8-line `Golden Shimmer`). Even so, one PlexDelay block can replace an entire Delay + Pitch Shifter + Chorus + Reverb ambient chain — and lowering `PLEX_NUMDLINES` from 8 lines (`4`) to 4 lines (`2`) immediately reclaims ~5–7% CPU with minimal sonic sacrifice in a full band mix.

**Signal Path (FM9 FW 13.00):**
```text
Stereo Input ─► Input Select (L+R / LEFT / RIGHT)
                  ├─► Dry Path ───────────────────────────────────────────────────────┐
                  └─► Input Gain (0–100%)                                             │
                        ─► Input Envelope Follower (Envthresh / Envattack / Envrel)   │
                        ─► Pre-Delay (0–250 ms)                                       │
                        ─► Input Diffuser (PLEX_DIFFMIX, PLEX_DIFFTIME)               │
                        ─► 8×8 FDN Plex Matrix (PLEX_NUMDLINES: 4 / 6 / 8 lines)      │
                            • Per-Line Time 1..8 (1–2000 ms) or Tempo 1..8            │
                            • Per-Line Shift 1..8 (±24 st) / Detune 1..8 (±50 ct)     │
                            • Direction (FORWARD / REVERSE) & Splice (5–50 ms)        │
                            • Matrix Diffusion (0–100%), Decay (0.01–60 s), Size      │
                            • Shimmer Intensity (0–10), Modulation LFO (Rate/Depth)   │
                            • Hold / Stack Infinite Regeneration Freeze               │
                            • Global Scalers: Mstrtime, Mstrpitch, Mstrdtn            │
                        ─► Per-Line Output Tap Level 1..8 (× Mstrlvl)                 │
                           & Pan 1..8 (× Mstrpan × Spread -200..+200%)                │
                        ─► Wet Filters: Low Cut (20–2k Hz) + High Cut (200–20k Hz)    │
                           + Programmable Filter (12 modes) ◄─ Filter LFO (11 waves)  │
                        ─► Dynamic Ducker (Atten / Threshold / Release ◄── Dry Input) │
                        └─► Mix / Kill Dry ◄──────────────────────────────────────────┘
                              ─► Output Level (-80..+20 dB) & Pan (-100..+100)
                              ─► Bypass Mode (THRU / MUTE FX OUT / MUTE OUT /
                                              MUTE FX IN / MUTE IN)
```

---

## 2. Sub-types

In FW 13.00, **`PLEX_PRESETS`** (`Type`, pid=90) exposes **45** named sub-types (ordinals `0`–`44`). The first **5** (`0`–`4`) correspond directly to the **5 Core Algorithm Archetypes** selected by **`PLEX_BASETYPE`** (`Algorithm Type`, pid=0), which govern underlying DSP engine topology and parameter gating; the remaining **40** (`5`–`44`) are curated factory preset voicings built on top of those five core engines that pre-load delay-time ratios, pitch/detune harmonies, pan spreads, diffusion, decay, filtering, envelope, and filter-LFO configurations for instant musical recall.

### Core Algorithm Archetypes (`0`–`4`)

1. **Plex Delay** (`ordinal="0"`) — Foundational 8×8 FDN delay matrix (`PLEX_BASETYPE = Plex Delay`) without semitone pitch shifting or shimmer regeneration (FW 13.00 inactive: `PLEX_SHIFT1..8`, `PLEX_SHIMMERINTENS`). Delivers pristine, spacious multi-tap echoes at low diffusion or silky, non-metallic ambient washes at high diffusion, complete with Input Diffusion, modulation LFO, wet filtering, ducking, and auto-swell. Reach for it as a versatile stereo multi-tap echo or transparent pseudo-reverb when you want zero pitch coloration and moderate CPU.
2. **Plex Detune** (`ordinal="1"`) — Diffused FDN delay network (`PLEX_BASETYPE = Plex Detune`) equipped with per-line micro-pitch detuners (`PLEX_DETUNE1..8`, ±50 cents) inside the matrix (FW 13.00 inactive: `PLEX_SHIFT1..8`, `PLEX_SHIMMERINTENS`). Inspired by 1980s studio pitch-widening racks (Eventide H3000 / AMS DMX / SPX90 Symphonic), it thickens delay trails with lush, detuned stereo chorusing that never sounds cyclic or seasick. Reach for it for wide 1980s clean/lead widening, chorus-soaked ambient washes, and organ-like stereo depth.
3. **Plex Shift** (`ordinal="2"`) — Full-range pitch-shifting FDN matrix (`PLEX_BASETYPE = Plex Shift`) inserting independent `±24`-semitone pitch shifters (`PLEX_SHIFT1..8`) plus `PLEX_SHIMMERINTENS`, `Direction`, and `Splice` directly inside each delay feedback path (FW 13.00 inactive: `PLEX_DETUNE1..8`). Because shifted output feeds back into the cross-coupled network, echoes cascade upward or downward across octaves, fifths, and custom chords in crystalline arpeggiated washes. Reach for it for custom harmonized clouds, cascading octave/fifth shimmers, and granular reverse pitchscapes.
4. **Plex Verb** (`ordinal="3"`) — Reverb-specialized FDN voicing (`PLEX_BASETYPE = Plex Verb`) tuned for effortless, cavernous, ultra-smooth reverb tails using `Size`, `Decay`, `Pre-Delay`, `Diffusion`, `Spread`, and warm EQ damping (FW 13.00 inactive: `PLEX_SHIFT1..8`, `PLEX_SHIMMERINTENS`). Eliminates the need to hand-tune prime delay-line times while preserving the deep modulation, envelope swell, filter LFO, and hold/stack tools of the Plex engine. Reach for it whenever you want massive, Eventide Blackhole / Strymon Cloud-style ambient reverb beds or a second ethereal reverb alongside the dedicated Reverb block.
5. **Shimmer Verb** (`ordinal="4"`) — Dedicated shimmer-reverb FDN architecture (`PLEX_BASETYPE = Shimmer Verb`) pairing the lush `Plex Verb` diffusion tank with octave/interval pitch-shifted regeneration governed by `PLEX_SHIMMERINTENS` (`0`–`10`) alongside both `PLEX_SHIFT1..8` and `PLEX_DETUNE1..8` (FW 13.00 inactive: none — all 92 controls active). Recalls the classic Brian Eno / Daniel Lanois / U2 *The Unforgettable Fire* orchestral string-pad halo in a single block. Reach for it for worship ambient pads, ethereal intro swells, and glowing upper- or lower-octave reverb washes.

### Curated Factory Preset Voicings (`5`–`44`)

6. **Discrete Echoes** (`ordinal="5"`) — Low-diffusion `Plex Delay` voicing that keeps cross-matrix smearing dialed down so all active delay lines speak as crisp, articulated, spatially separated multi-tap repeats. Reach for it when you want rhythmic, pristine multi-tap echo clusters with individual pan/level control rather than a blurred reverb wash.
7. **Econo Shimmer** (`ordinal="6"`) — CPU-streamlined shimmer reverb (~11% CPU on FM9 vs. ~18% for 8-line `Golden Shimmer`) achieved by configuring `Numdlines` to 4 delay lines (`2` pairs) with tasteful octave-up regeneration and smooth input diffusion. Reach for it in crowded live FM9 presets whenever you need lush worship/ambient shimmer without pushing the CPU ceiling.
8. **Econo Shimmer 2** (`ordinal="7"`) — Alternate CPU-efficient 4-line shimmer voicing offering a distinct interval/diffusion/EQ balance compared to `Econo Shimmer` (typically brighter or differently weighted upper-octave bloom while maintaining the ~11% CPU footprint). Reach for it when `Econo Shimmer` feels too dark or too dense and you want a tighter, more articulated budget-friendly shimmer.
9. **Ganymede** (`ordinal="8"`) — Celestial, outer-space ambient pad voicing named after Jupiter's largest moon, combining expansive decay, wide stereo spread, lush diffusion, and subtle modulated or pitch-colored drift for vast zero-gravity soundscapes. Reach for it on slow clean chordal intros, volume swells, and cinematic sci-fi textures.
10. **Golden Delay** (`ordinal="9"`) — Pure `Plex Delay` matrix whose 8 delay-line times are spaced using irrational **Golden Ratio (`φ ≈ 1.618`)** proportions so repeats never align on common divisors or build metallic comb resonances. Reach for it for maximally smooth, non-periodic multi-tap stereo washes and natural dense delay trails.
11. **Golden Detune** (`ordinal="10"`) — Combines Golden Ratio (`φ ≈ 1.618`) non-periodic delay-line spacing with symmetric micro-pitch detuning (`Plex Detune` lineage) across 8 lines for an ultra-lush, resonance-free stereo chorus wash. Reach for it on clean jazz/fusion chords, 1980s stadium cleans, and glassy studio leads.
12. **Golden Shimmer** (`ordinal="11"`) — Flagship 8-line shimmer voicing (~18% CPU on FM9) built on Golden Ratio (`φ ≈ 1.618`) delay spacing with cascading upper-octave pitch shifting and deep diffusion for Fractal's smoothest, most opulent angel-wings pad. Reach for it on dedicated ambient presets where maximum sonic luxury outweighs CPU conservation.
13. **Celestial Shimmer** (`ordinal="12"`) — Airy, bright, cathedral-like octave-up shimmer voicing emphasizing high-register crystalline bloom, generous low-cut clarity, and long silky decay tails. Reach for it for soaring worship pads, ethereal chordal halos, and heavenly clean arpeggios that float effortlessly above a band mix.
14. **Critters** (`ordinal="13"`) — Playful, animated experimental pitch-shift/granular sound-design preset whose short, chattering shifted delay echoes flutter and chirp across the stereo field like sci-fi forest creatures. Reach for it for quirky synth-like ear candy, rhythmic glitch flourishes, and adventurous sound-design passages.
15. **Subtone Shimmer** (`ordinal="14"`) — Dark, subterranean shimmer voicing utilizing sub-octave (`-12` semitone) or lower-interval pitch shifting inside the diffused matrix instead of bright upper octaves. Adds cello- and pipe-organ-like foundational gravity beneath clean chords without brittle treble buildup; reach for it for brooding cinematic beds, baritone-like swells, and massive gothic drones.
16. **Granular Echoes** (`ordinal="15"`) — Textural granular-delay voicing exploiting shorter `Splice` window lengths and staggered matrix lines to fracture sustained notes into shimmering micro-grains and stuttering crystal fragments. Reach for it for post-rock micro-loop textures, glitchy ambient arpeggios, and boutique granular-pedal vibes (à la Chase Bliss / Red Panda).
17. **Gritty Shimmer** (`ordinal="16"`) — Deliberately raw, textured shimmer voicing (featured in Cooper Carter's *Fractal Friday #16*) that trades silky hi-fi polish for coarser granular splicing, edge-rich pitch artifacts, and bold midrange focus. Reach for it when pristine worship shimmer sounds too polite and you want indie, shoegaze, or lo-fi edge in the octave wash.
18. **Helium Shimmer** (`ordinal="17"`) — Hyper-elevated, glassy upper-register shimmer pushing intervals high (including `+24` two-octave shifts and bright upper harmonics) for weightless, flute- and bell-like clouds floating far above the guitar's fundamental. Reach for it at low-to-moderate mix for sparkling high-air sheen over dark neck-pickup chords.
19. **Lunar Detuner** (`ordinal="18"`) — Dreamy, slow-drifting `Plex Detune` voicing pairing wider micro-pitch spreads, mellow high-cut damping, and deep stereo panning for an unhurried, nocturnal ambient chorus wash. Reach for it on moody clean progressions, space-rock ballads, and wide stereo pads without octave shimmer.
20. **Mod Wash** (`ordinal="19"`) — Heavily modulated ambient diffusion cloud driven by pronounced delay/diffuser LFO depth (`Lfodepth`) and warm tonal damping, dissolving pick attacks into an undulating, chorus-soaked sea of reflections. Reach for it for dream-pop, shoegaze washes, and liquid ambient rhythm beds.
21. **Scintillation** (`ordinal="20"`) — Sparkling, rapid-glimmer shimmer/pitch matrix tuned to scatter fine high-frequency crystalline reflections across the stereo stage like sunlight reflecting off water. Reach for it on delicate fingerpicked arpeggios and sparse clean motifs where animated top-end sparkle elevates simple voicings.
22. **Cacophonizer** (`ordinal="21"`) — Aggressive, intentionally dissonant experimental pitch-matrix preset combining non-diatonic or clashing shift intervals, dense feedback, and wide stereo scatter to bend guitar notes into chaotic avant-garde noise clouds. Reach for it for horror-film tension, psychedelic breakdowns, and dissonant sound-design transitions.
23. **The Cytherians** (`ordinal="22"`) — Otherworldly, sci-fi synth-choir ambient preset (referencing classic alien-intelligence lore) combining ethereal pitch intervals, modulated wet filtering, and cavernous cross-matrix diffusion for haunting, vocal-like alien pads. Reach for it for cinematic sci-fi intros, E-Bow drones, and surreal volume swells.
24. **Ambient Depths** (`ordinal="23"`) — Deep, dark, enveloping low-center-of-gravity `Plex Verb` / ambient wash voiced with long decay, generous diffusion, restrained upper-end brightness, and wide stereo spread. Reach for it as a warm, non-shimmering subterranean ocean behind ambient leads or as a foundation for `Hold`/`Stack` frozen drones.
25. **Dancing Detune** (`ordinal="24"`) — Lively, animated stereo `Plex Detune` voicing with staggered rhythmic delay spacing and alternating left/right detuned taps that bounce energetically across the panorama. Reach for it on upbeat clean funk/pop arpeggios, 1980s rock cleans, and wide animated stereo riffing.
26. **Detuned Space** (`ordinal="25"`) — Spacious, reverb-leaning `Plex Detune` voicing blending micro-pitched stereo thickening directly into a diffuse ambient tail so sustained chords feel vast and chorus-drenched without discrete echo chatter. Reach for it when a clean amp needs instant arena-sized stereo dimension.
27. **Detuned Space 2** (`ordinal="26"`) — Alternate spatial calibration of `Detuned Space` featuring different line timing, detune spread, and decay/damping voicing for a slightly more open or differently textured detuned cavern. Reach for it when comparing wide stereo washes across clean and crunch scenes.
28. **Dissolving 16ths** (`ordinal="27"`) — Rhythmic hybrid combining tempo-aware sixteenth-note multi-tap pulses with rising cross-matrix diffusion so crisp initial 16th-note subdivisions progressively melt ("dissolve") into a seamless ambient tail. Reach for it on rhythmic dotted/16th indie riffs, worship swells, and syncopated arpeggios that transition smoothly into reverb.
29. **Delay Swell** (`ordinal="28"`) — Pre-configured hands-free auto-swell voicing exploiting the built-in Input Envelope Follower (`Envthresh`, slow `Envattack`, quick `Envrelease`) coupled with diffused delay lines so pick attacks vanish automatically and notes bloom like a bowed string section. Reach for it whenever you want instant volume-pedal swells without touching an expression pedal.
30. **Demi-Semi Delay** (`ordinal="29"`) — Ultra-fast rhythmic flurry named after the 32nd-note ("demisemiquaver") subdivision, spacing rapid staggered delay taps tightly together so single picked notes burst into cascading stereo ripples and lush tight-cluster clouds. Reach for it for kinetic ambient picking, rapid cascading lead flourishes, and shimmering rhythmic texture.
31. **Echo Hall** (`ordinal="30"`) — Classic studio hybrid (highlighted by Cooper Carter in *Fractal Friday #16*) marrying recognizable early stereo echoes with a grand, smooth concert-hall diffuse tail via balanced pre-delay, moderate-to-high matrix diffusion, and natural high-cut warmth. Reach for it as a musical all-in-one lead delay-plus-reverb replacement.
32. **Gnome Shifter** (`ordinal="31"`) — Quirky, playful pitch-shifted multi-tap preset using unconventional or stacked intervals and nimble granular splicing for lively, sprite-like harmonic trails that dance around dry notes. Reach for it for whimsical clean hooks, experimental solo textures, and synth-inspired arpeggiated effects.
33. **Bronze Harps** (`ordinal="32"`) — Warm, darker-voiced crystal/harp pitch-matrix preset pairing melodic ascending pitch intervals (such as fifths/octaves) with mellow high-cut damping so plucked chords bloom into resonant, bronze-toned cascading harp arpeggios. Reach for it when `Gold Harps` feels too bright and you want warm, woody crystalline trails.
34. **Gold Harps** (`ordinal="33"`) — Brighter, more radiant sibling to `Bronze Harps`, combining sparkling upper-register pitch-shifted cascades with open treble presence and shimmering diffusion to turn guitar chords into gleaming celestial harp sweeps. Reach for it on acoustic-sim patches, airy clean chords, and magical ambient intros.
35. **Intrigue** (`ordinal="34"`) — Mysterious, cinematic ambient voicing blending subtle tonal movement, dark-to-shimmering harmonic tension, and deep matrix diffusion for suspenseful, evolving soundscapes. Reach for it on film-score swells, dark post-rock breakdowns, and atmospheric moody cleans.
36. **Melting Delays** (`ordinal="35"`) — Surreal, dreamlike modulated delay preset combining pitch/LFO time warping and generous diffusion so distinct echoes appear to bend, liquefy, and melt into one another as they decay. Reach for it for psychedelic rock, lo-fi tape-melt aesthetics, and hypnotic ambient bridges.
37. **Occult Verb 1** (`ordinal="36"`) — Dark, brooding, cavernous ambient reverb voicing (featured by Cooper Carter in *Fractal Friday #16*) combining dense low-lit diffusion, haunting pitch/detune color, and extended decay for gothic, ominous atmospheres. Reach for it on doom/post-metal clean passages, dark cinematic swells, and moody minor-key pads.
38. **Occult Verb 2** (`ordinal="37"`) — Deeper or differently voiced companion to `Occult Verb 1`, shifting internal line ratios, tonal damping, or pitch/modulation intensity for an even more enveloping, ritualistic dark ambient cavern. Reach for it alongside `Occult Verb 1` across scenes when sculpting contrasting dark soundscapes.
39. **Ping-Pong Reverse** (`ordinal="38"`) — Alternating left-right stereo bounce (`Pan 1..8` split hard L/R) combined with `Direction = REVERSE` granular playback so backward-swelling echo slices ricochet cleanly from speaker to speaker. Reach for it for psychedelic Hendrix/Beatles-meets-shoegaze stereo motion and trippy clean solos.
40. **Plex Tape Echoes** (`ordinal="39"`) — Vintage multi-head tape echo tribute inside the Plex matrix, combining darker `High Cut` / mid-focused wet filtering, subtle LFO wow-and-flutter modulation, and gentle diffusion so stacked echoes bloom with warm, organic Echoplex / Space Echo / Copicat haze. Reach for it on classic rock leads, dub/reggae chords, and warm roots ambience.
41. **Reverse Oct 4** (`ordinal="40"`) — CPU-conscious 4-delay-line (`Numdlines = 2` pairs) reverse-octave crystal preset combining `Direction = REVERSE` with octave-shifted feedback lines for swirling backward shimmer trails at modest FM9 DSP cost. Reach for it for Eventide Crystal-Echoes-style psychedelic backdrops on busy presets.
42. **Reverse Oct 8** (`ordinal="41"`) — Full-density 8-delay-line (`Numdlines = 4` pairs) expansion of `Reverse Oct 4`, doubling matrix voices so backward octave-shifted granules interlock into a vast, continuous, symphony-like reverse shimmer cloud. Reach for it when you want maximum density and stereo immersion for standalone ambient intros.
43. **Reverse Plex** (`ordinal="42"`) — Pure backward-playing FDN matrix (`Direction = REVERSE`) without forced octave pitch shifts, turning picked chords and single notes into lush, unpitched backward-swelling clouds with smooth granular crossfades (`Splice`). Reach for it for classic shoegaze/psychedelic reverse washes that stay faithful to your harmonic voicing.
44. **Sirocco** (`ordinal="43"`) — Sweeping, wind-like atmospheric desert wash (named after the warm Mediterranean wind) combining heavy diffusion, undulating filter/LFO motion, and wide stereo spread to create breathing, gusting ambient beds. Reach for it for evocative cinematic drones, slow swells, and windswept clean textures.
45. **Sample/Hold Delay** (`ordinal="44"`) — Signature synth-textured delay preset pairing the Plex multi-tap matrix with the built-in **Wet Filter LFO set to `RANDOM`** (stepped sample-and-hold) driving a resonant `LOWPASS` or `BANDPASS` filter so every delay repeat jumps unpredictably in timbre like an Oberheim VCF / Maestro FSH-1 modular rig. Reach for it for electronic/synth-guitar hooks, rhythmic experimental textures, and retro-futuristic ambient pulses.

---

## 3. Parameters

All **92** authoritative FW 13.00 parameters are documented below using their exact catalog `SYMBOL` names. Where a catalog display label is abbreviated (e.g., `Numdlines`, `Mstrtime`, `Envthresh`, `Shimmerintens`, `Fltlfomodfreq`) or collides (`Diffusion` on both pid=57 and pid=65), both the authoritative catalog label and FM9-Edit role are clarified explicitly (see §6 Source Discrepancies).

### A. Core Type, Algorithm & Matrix Architecture

#### `PLEX_PRESETS` (Label: `"Type"`, pid=90)
- **TECHNICAL:** 45-option factory Type selector (ordinals `0`–`44`, `Plex Delay` through `Sample/Hold Delay`) covering the 5 core algorithm archetypes plus 40 curated preset voicings. Loads `PLEX_BASETYPE` along with factory-tuned line times, pitch/detune intervals, levels, pans, diffusion, decay, filtering, LFO, envelope, and spatial defaults.
- **FUNCTIONAL:** Always select `Type` first when building a PlexDelay channel. Because manually tuning 8 interacting FDN lines, irrational time ratios, pans, diffusion, and filters from scratch is deep work, starting from the closest archetype (`Plex Verb`, `Shimmer Verb`, `Econo Shimmer`, `Golden Delay`, `Echo Hall`, `Reverse Plex`, `Sample/Hold Delay`, etc.) puts you immediately in musical territory before fine-tuning `Decay`, `Mix`, `Low/High Cut`, and `Numdlines`.
- **INTERDEPENDENCIES:** Changing `Type` overwrites `PLEX_BASETYPE` and resets matrix, pitch/detune, filter, diffusion, and envelope parameters to the newly selected preset's defaults; choose `Type` before dialing custom tweaks or attaching modifiers.

#### `PLEX_BASETYPE` (Label: `"Algorithm Type"`, pid=0)
- **TECHNICAL:** 5-option underlying DSP algorithm selector (`Plex Delay`, `Plex Detune`, `Plex Shift`, `Plex Verb`, `Shimmer Verb`) establishing the internal FDN engine topology and parameter gating for the current channel.
- **FUNCTIONAL:** Select directly when designing a custom Plex patch from the ground up — or switch `Algorithm Type` after loading a preset to convert, for instance, a delay matrix into a detuned wash or pitch-shifted shimmer without rebuilding every routing parameter.
- **INTERDEPENDENCIES:** Primary parameter-gating switch in FW 13.00: `Plex Delay`, `Plex Detune`, and `Plex Verb` gate out `PLEX_SHIFT1..8` and `PLEX_SHIMMERINTENS`; `Plex Shift` activates `PLEX_SHIFT1..8` and `PLEX_SHIMMERINTENS` while gating out `PLEX_DETUNE1..8`; `Shimmer Verb` keeps all 92 parameters active simultaneously. Also impacts FM9 CPU load (`Plex Delay`/`Plex Verb` lightest; `Plex Shift`/`Shimmer Verb` heaviest due to active pitch shifters).
- **ENUM VALUES:**
  - **`Plex Delay` (ordinal 0):**
    - *TECHNICAL:* Pure 8×8 cross-coupled FDN delay matrix without semitone pitch shifting or shimmer intensity regeneration (`PLEX_SHIFT1..8` and `PLEX_SHIMMERINTENS` inactive).
    - *FUNCTIONAL:* Choose for pristine multi-tap stereo delays, rhythmic diffusing echoes, and neutral uncolored ambient washes with lower CPU overhead than pitch-shifted engines.
  - **`Plex Detune` (ordinal 1):**
    - *TECHNICAL:* 8×8 FDN delay matrix with per-line micro-pitch detuning (`PLEX_DETUNE1..8`, ±50 cents) active across delay loops (`PLEX_SHIFT1..8` and `PLEX_SHIMMERINTENS` inactive).
    - *FUNCTIONAL:* Choose for lush 1980s Eventide-style stereo widening, non-cyclic chorus washes, and thick detuned clean/lead ambience without octave shifting.
  - **`Plex Shift` (ordinal 2):**
    - *TECHNICAL:* 8×8 FDN matrix embedding full-range `±24`-semitone pitch shifters (`PLEX_SHIFT1..8`) plus `PLEX_SHIMMERINTENS`, `Direction`, and `Splice` inside each feedback path (`PLEX_DETUNE1..8` inactive).
    - *FUNCTIONAL:* Choose for custom harmonized arpeggio clouds, cascading octave/fifth/fourth pitch trails, crystal harps, and granular reverse pitch effects.
  - **`Plex Verb` (ordinal 3):**
    - *TECHNICAL:* Reverb-optimized FDN diffusion matrix calibrated around `Size`, `Decay`, `Pre-Delay`, `Diffusion`, and `Spread` for rapid echo-density buildup without metallic ringing (`PLEX_SHIFT1..8` and `PLEX_SHIMMERINTENS` inactive).
    - *FUNCTIONAL:* Choose as a lush, cavernous, Strymon Cloud / Blackhole-style ambient reverberator or a silky stereo pad engine alongside or instead of a dedicated Reverb block.
  - **`Shimmer Verb` (ordinal 4):**
    - *TECHNICAL:* Hybrid reverb-shimmer FDN engine uniting the dense `Plex Verb` diffusion tank with pitch-shifted feedback regeneration driven by `PLEX_SHIMMERINTENS` (`0`–`10`), `PLEX_SHIFT1..8`, and `PLEX_DETUNE1..8` (all 92 controls active).
    - *FUNCTIONAL:* Choose for effortless, studio-grade octave-up worship shimmers, sub-octave dark drones, and lush angelic string-like chord washes.

#### `PLEX_NUMDLINES` (Label: `"Numdlines"`, pid=1)
- **TECHNICAL:** 3-step integer selector (`numeric_enum` `[2 .. 4]` in FW 13.00 catalog) encoding the number of active stereo delay-line pairs in the FDN matrix: raw value `2` = **4 active delay lines** (lines 1–4), `3` = **6 active delay lines** (lines 1–6), and `4` = **8 active delay lines** (all lines 1–8). Displayed on FM9 hardware/FM9-Edit as **Number of Delays: `4`, `6`, or `8`**.
- **FUNCTIONAL:** Your primary **density-versus-CPU** lever. Use **4 lines (`2`)** for focused multi-tap delays, tighter rhythmic clarity, and maximum FM9 CPU savings (~11–12% CPU, as in `Econo Shimmer` and `Reverse Oct 4`); **6 lines (`3`)** for a balanced stereo hall or chorus wash; and **8 lines (`4`)** for maximally dense, seamless, luxury `Golden Shimmer`, `Plex Verb`, and `Reverse Oct 8` clouds (~16–18% CPU on FM9).
- **INTERDEPENDENCIES:** Directly gates per-line controls above the active count: at `2` (4 lines), parameters for lines `5`–`8` (`Time`, `Tempo`, `Level`, `Pan`, `Shift`, `Detune`) remain visible in the UI but are completely bypassed/inert in DSP; at `3` (6 lines), lines `7`–`8` are inert; only at `4` (8 lines) do all 8 voice rows process audio. Changing `Numdlines` strongly affects FM9 CPU headroom (~5–7% difference between 4 and 8 lines on pitch-shifted types).

#### `PLEX_DECAY` (Label: `"Decay"`, pid=56)
- **TECHNICAL:** Linear matrix regeneration/reverberation decay control spanning `0.01` to `60` (physically **seconds**, `0.01` to `60.0 s` RT60-equivalent matrix decay on FM9 hardware; unit attribute empty in catalog metadata). Governs overall feedback gain across the FDN matrix so tails decay to silence over the set duration.
- **FUNCTIONAL:** At `0.01–0.50`, echoes cut off almost immediately for slapback or single-pass multi-tap bursts. `1.0–3.5` delivers natural rhythmic delay tails and mix-friendly stereo lead ambience (`Echo Hall`). `4.0–12.0` builds lush, enveloping `Plex Verb` and `Shimmer Verb` worship/ambient spaces. `15.0–60.0` produces vast, near-infinite cathedral clouds and slow-evolving drones — caution: per the Fractal Blocks Guide, pushing near `60` with bright `High Cut` or high `Shimmerintens` can accumulate energy into runaway self-oscillation.
- **INTERDEPENDENCIES:** Overridden to infinite regeneration whenever `PLEX_HOLD` is set to `STACK` or `HOLD`. Works synergistically with `PLEX_DIFFUSION` (high diffusion + long decay creates seamless reverb washes; low diffusion + long decay creates long trails of discrete echoes), `PLEX_SIZE` (larger size lengthens physical bounce spacing inside the decay), and `PLEX_LOWCUT`/`PLEX_HIGHCUT` (filtering prevents bass mud or treble ice-pick from building up over long decays).

#### `PLEX_DIFFUSION` (Label: `"Diffusion"`, pid=57)
- **TECHNICAL:** Linear **matrix cross-feedback diffusion** control spanning `0` to `100 %`. Controls the off-diagonal coupling of the FDN feedback matrix — i.e., how much energy each delay line sends into all *other* delay lines versus feeding strictly back into itself. *(Distinct from pid=65 `PLEX_DIFFMIX`, which is pre-matrix Input Diffusion!)*
- **FUNCTIONAL:** The defining "echo-to-reverb morph" knob of the PlexDelay block. At `0 %`, the delay lines run completely independently for crisp, articulate multi-tap echoes (`Discrete Echoes`). Between `25 %` and `55 %`, clear initial echoes soften and bloom into a cohesive tail (`Dissolving 16ths`, `Echo Hall`). At `70–100 %`, cross-matrix scattering multiplies reflection density exponentially on every pass, dissolving individual taps into a velvety, seamless reverb pad (`Plex Verb`, `Shimmer Verb`).
- **INTERDEPENDENCIES:** Works in tandem with pre-matrix `PLEX_DIFFMIX` (Input Diffusion smears the *initial* transient before the first tap; matrix `PLEX_DIFFUSION` smears *successive* recirculating passes inside the FDN), `PLEX_DECAY` (higher diffusion becomes progressively more audible at longer decays), and `PLEX_NUMDLINES` (more active lines multiply cross-coupling smoothness).

#### `PLEX_SIZE` (Label: `"Size"`, pid=79)
- **TECHNICAL:** Linear virtual-enclosure dimension scaler spanning `1` to `100 %` that proportionally scales internal reverberator/matrix reflection lengths and modal spacing.
- **FUNCTIONAL:** Governs the perceived physical scale and grain of the space — especially decisive on `Plex Verb`, `Shimmer Verb`, `Echo Hall`, and `Occult Verb`. Small values (`1–25 %`) tighten reflection spacing for intimate rooms, dense smooth plates, or metallic/boxy comb resonance at extreme lows (`1–10 %`). Medium values (`35–65 %`) suit natural studio halls and balanced lead washes. Large values (`70–100 %`) expand spacing into cavernous cathedrals and epic ambient pads with grander, slightly grainier early bloom.
- **INTERDEPENDENCIES:** Interacts closely with `PLEX_DECAY` (long `Decay` + large `Size` yields epic arenas; short `Decay` + small `Size` yields tight room glue) and `PLEX_MSTRTIME`. Avoid sweeping `Size` with real-time modifiers while playing, as dynamically stretching internal delay lines produces audible pitch-zipper artifacts.

#### `PLEX_SPREAD` (Label: `"Spread"`, pid=80)
- **TECHNICAL:** Bipolar linear stereo-width control spanning `-200` to `+200 %` applied across the wet matrix output stage to expand, collapse, or mirror stereo imaging.
- **FUNCTIONAL:** At `0 %`, the wet stereo field collapses cleanly to mono center (useful for narrow vintage echo beds or mono PA checks). At `+100 %`, full natural stereo width is preserved. Pushing from `+100 %` toward `+200 %` introduces aggressive psychoacoustic stereo widening that throws ambient washes far beyond the speakers (monitor mono compatibility if summing live). Negative values (`-100 %` to `-200 %`) invert left and right stereo imaging.
- **INTERDEPENDENCIES:** Stacks multiplicatively with per-line `PLEX_PAN1..8`, `PLEX_MSTRPAN`, and final output `PLEX_PAN`. Extreme settings (`±150` to `±200 %`) can thin out if collapsed to mono downstream.

#### `PLEX_PREDELAY` (Label: `"Pre-Delay"`, pid=81)
- **TECHNICAL:** Linear front-end delay offset spanning `0` to `250 ms` inserted upstream of the FDN delay matrix, delaying the entire wet onset uniformly without altering internal matrix timing.
- **FUNCTIONAL:** Essential for preserving pick definition when running lush `Plex Verb` or `Shimmer Verb` under live guitar. Keep at `0 ms` for immediate glue on chorused `Plex Detune` washes and tight ambient pads. Dial `20–60 ms` for studio-reverb separation on leads and clean chords so transients speak upfront before the halo blooms. Push to `80–250 ms` for dramatic slap-before-wash space (`Echo Hall`, stadium leads).
- **INTERDEPENDENCIES:** Operates in manual milliseconds (no Tempo sync). Complements dynamic ducking (`PLEX_ATTEN`/`PLEX_THRESH`) and `PLEX_ENVATTACK` auto-swell as a third way to keep dense ambient washes off your dry pick attack.

#### `PLEX_SHIMMERINTENS` (Label: `"Shimmerintens"`, pid=86)
- **TECHNICAL:** 11-step discrete integer control (`numeric_enum` `[0 .. 10]`) governing the pitch-shifted regeneration intensity/blend inside the FDN feedback network on `Shimmer Verb` and `Plex Shift`.
- **FUNCTIONAL:** Controls how aggressively pitch-shifted octaves or intervals build and cascade inside the tail. At `0`, shimmer pitch regeneration is off (producing a pure unshifted reverb/delay wash). Values `2–4` yield a subtle, classy angelic sparkle tucked gently behind chords. Values `5–7` hit the iconic lush worship/U2 shimmer sweet spot. Values `8–10` drive intense, organ- and synth-like multi-octave ascension that overtakes sustained chords rapidly.
- **INTERDEPENDENCIES:** Active ONLY on `PLEX_BASETYPE = Shimmer Verb` and `Plex Shift` (gated out/inactive on `Plex Delay`, `Plex Detune`, and `Plex Verb`). Works directly alongside `PLEX_SHIFT1..8` (which set the intervals being regenerated), `PLEX_MSTRPITCH`, `PLEX_DECAY` (high `Shimmerintens` + long `Decay` accelerates upper-octave buildup), and `PLEX_HIGHCUT` (pull `High Cut` to `3500–5500 Hz` when pushing `Shimmerintens >= 6` to prevent piercing treble feedback).

#### `PLEX_HOLD` (Label: `"Hold"`, pid=88)
- **TECHNICAL:** 3-state infinite-freeze controller (`OFF`, `STACK`, `HOLD`) that locks FDN matrix feedback to unity/infinite sustain and optionally mutes the wet input, designed for real-time footswitch / Control Switch control.
- **FUNCTIONAL:** Transforms PlexDelay into an EHX Freeze / Gamechanger Plus-style ambient drone pad generator live on stage. Assign a Momentary or Latching Control Switch to `Hold` to freeze sustained chords and solo dry over them (`HOLD`), or layer harmonic stacks (`STACK`).
- **INTERDEPENDENCIES:** When set to `STACK` or `HOLD`, overrides `PLEX_DECAY` to infinite regeneration. Works best with high `PLEX_DIFFUSION` (`70–100 %`) and moderate `PLEX_HIGHCUT` (`3500–5000 Hz`) so frozen loops sound like smooth continuous synthesizer pads rather than rhythmic stutter loops. Keep `Bypass Mode = MUTE FX IN` if switching away cleanly after releasing Hold.
- **ENUM VALUES:**
  - **`OFF` (ordinal 0):**
    - *TECHNICAL:* Normal decaying FDN operation governed by `PLEX_DECAY` with the wet input open.
    - *FUNCTIONAL:* Standard operating state; releases any currently frozen pad back into its natural decay tail when disengaged.
  - **`STACK` (ordinal 1):**
    - *TECHNICAL:* Locks internal matrix feedback to infinite sustain while keeping the wet engine input OPEN so incoming audio continues entering and summing into the frozen buffer.
    - *FUNCTIONAL:* Choose to build layered orchestral chord pads, stack harmonies over a sustained root drone, or slowly morph a frozen ambient bed while playing.
  - **`HOLD` (ordinal 2):**
    - *TECHNICAL:* Locks internal matrix feedback to infinite sustain while MUTING the wet engine input so no new played notes enter the frozen buffer (dry signal still passes per `Mix`).
    - *FUNCTIONAL:* Choose to freeze a lush chord pad cleanly in the background and play articulated dry solos or melodies over top without muddying or overloading the drone.

---

### B. Per-Line Delay Matrix Controls (8 Delay Lines, 48 Parameters)

The PlexDelay matrix contains **8 programmable delay lines** (`1`–`8`), each carrying six dedicated controls: **Time**, **Tempo**, **Level**, **Pan**, **Shift**, and **Detune**.

**Shared Mechanics Across All 8 Lines:**
- **Line-Count Gating (`PLEX_NUMDLINES`):** Lines `1`–`4` are always active (`Numdlines = 2, 3, or 4`). Lines `5`–`6` activate only when `Numdlines >= 3` (6 or 8 delay lines). Lines `7`–`8` activate only when `Numdlines = 4` (8 delay lines). Controls for inactive lines remain editable in the UI but produce zero audio or DSP load.
- **Irrational vs. Rhythmic Time Spacing:** For lush, reverb-like clouds without metallic comb ringing, space active `Time 1..8` values using mutually prime milliseconds or **Golden Ratio (`φ ≈ 1.618`)** ratios (with `Tempo 1..8 = NONE`). For crisp rhythmic multi-tap patterns (`Discrete Echoes`, `Dissolving 16ths`), assign musical note subdivisions on `Tempo 1..8` (which override `Time 1..8`).
- **Stereo Voice Pairing:** Distributing odd/even line pairs symmetrically across `Pan 1..8` (e.g., `-100% / +100%`, `-75% / +75%`, `-50% / +50%`, `-25% / +25%`) paired with opposing micro-detunes (`-7 / +7`, `-11 / +11`, `-15 / +15`, `-19 / +19` ct) or complementary pitch intervals (`0 / +12`, `+12 / +7`, `-12 / +12`) yields balanced stereo immersion without center-pitch drift.

#### `PLEX_TIME1` .. `PLEX_TIME8` (Labels: `"Time 1"` .. `"Time 8"`, pids 18–25)
- **SHARED TECHNICAL:** Linear per-line delay-length controls spanning `1` to `2000 ms` inside the 8×8 FDN matrix. Globally scaled proportionally by `PLEX_MSTRTIME` (`0–100 %`) and dimensionally by `PLEX_SIZE`; overridden per line whenever the matching `PLEX_TEMPO1..8` is not `NONE`.
- **SHARED FUNCTIONAL:** Short times (`10–120 ms`) create tight chorus, slap, and compact room reflections; medium times (`150–550 ms`) build lush halls and rhythmic multi-tap echoes; long times (`600–2000 ms`) create expansive ambient swells, slow crystal cascades, and cavernous pads.
- **LINE-SPECIFIC NOTES:**
  - **`PLEX_TIME1`** (pid=18, `"Time 1"`, `1–2000 ms`): Delay time of primary matrix line 1 (always active at 4, 6, and 8 lines); typically anchors the shortest/earliest reflection or foundational rhythmic tap. Overridden by `PLEX_TEMPO1`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME2`** (pid=19, `"Time 2"`, `1–2000 ms`): Delay time of matrix line 2 (always active at 4, 6, and 8 lines); pairs with line 1 as the first stereo reflection pair (offset by a prime/irrational ratio for smooth spaces or opposing rhythmic beat for ping-pong). Overridden by `PLEX_TEMPO2`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME3`** (pid=20, `"Time 3"`, `1–2000 ms`): Delay time of matrix line 3 (always active at 4, 6, and 8 lines); establishes mid-cluster spacing in 4-line lean presets (`Econo Shimmer`, `Reverse Oct 4`). Overridden by `PLEX_TEMPO3`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME4`** (pid=21, `"Time 4"`, `1–2000 ms`): Delay time of matrix line 4 (always active at 4, 6, and 8 lines); typically sets the longest anchor tap in 4-line low-CPU voicings or mid-length stereo counterpart to line 3. Overridden by `PLEX_TEMPO4`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME5`** (pid=22, `"Time 5"`, `1–2000 ms`): Delay time of matrix line 5 (active only when `PLEX_NUMDLINES >= 3`, i.e., 6 or 8 lines; inert at 4 lines); fills mid-late reflection density in 6- and 8-line halls and chorus washes. Overridden by `PLEX_TEMPO5`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME6`** (pid=23, `"Time 6"`, `1–2000 ms`): Delay time of matrix line 6 (active only when `PLEX_NUMDLINES >= 3`, i.e., 6 or 8 lines; inert at 4 lines); balances line 5 across the stereo panorama for richer 6-line matrix density. Overridden by `PLEX_TEMPO6`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME7`** (pid=24, `"Time 7"`, `1–2000 ms`): Delay time of matrix line 7 (active only when `PLEX_NUMDLINES = 4`, i.e., 8 lines; inert at 4 or 6 lines); supplies upper-tier echo density in full 8×8 washes (`Golden Shimmer`, `Reverse Oct 8`). Overridden by `PLEX_TEMPO7`; scaled by `PLEX_MSTRTIME`.
  - **`PLEX_TIME8`** (pid=25, `"Time 8"`, `1–2000 ms`): Delay time of matrix line 8 (active only when `PLEX_NUMDLINES = 4`, i.e., 8 lines; inert at 4 or 6 lines); typically sets the longest sprawling delay leg in an 8-line Golden Ratio or ambient pad matrix. Overridden by `PLEX_TEMPO8`; scaled by `PLEX_MSTRTIME`.

#### `PLEX_TEMPO1` .. `PLEX_TEMPO8` (Labels: `"Tempo 1"` .. `"Tempo 8"`, pids 26–33)
- **SHARED TECHNICAL:** 78-option rhythmic subdivision selectors (`NONE` plus 77 musical note values from `1/64 TRIP` through multi-bar divisions) locking each corresponding delay line to the FM9 preset/global Tempo (clamped to the `2000 ms` maximum buffer per line).
- **SHARED FUNCTIONAL:** Keep at `NONE` whenever dialing non-periodic prime or Golden Ratio reverb/shimmer times. Assign contrasting subdivisions across lines (e.g., `1/8`, `1/8 DOT`, `1/4`, `1/16`) to build tempo-locked rhythmic cascades (`Dissolving 16ths`, `Discrete Echoes`, synced ping-pong clouds).
- **LINE-SPECIFIC NOTES:**
  - **`PLEX_TEMPO1`** (pid=26, `"Tempo 1"`): Tempo sync subdivision for line 1 (always active); any value other than `NONE` overrides `PLEX_TIME1`.
  - **`PLEX_TEMPO2`** (pid=27, `"Tempo 2"`): Tempo sync subdivision for line 2 (always active); any value other than `NONE` overrides `PLEX_TIME2`.
  - **`PLEX_TEMPO3`** (pid=28, `"Tempo 3"`): Tempo sync subdivision for line 3 (always active); any value other than `NONE` overrides `PLEX_TIME3`.
  - **`PLEX_TEMPO4`** (pid=29, `"Tempo 4"`): Tempo sync subdivision for line 4 (always active); any value other than `NONE` overrides `PLEX_TIME4`.
  - **`PLEX_TEMPO5`** (pid=30, `"Tempo 5"`): Tempo sync subdivision for line 5 (active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); overrides `PLEX_TIME5` when not `NONE`.
  - **`PLEX_TEMPO6`** (pid=31, `"Tempo 6"`): Tempo sync subdivision for line 6 (active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); overrides `PLEX_TIME6` when not `NONE`.
  - **`PLEX_TEMPO7`** (pid=32, `"Tempo 7"`): Tempo sync subdivision for line 7 (active only when `PLEX_NUMDLINES = 4`, 8 lines); overrides `PLEX_TIME7` when not `NONE`.
  - **`PLEX_TEMPO8`** (pid=33, `"Tempo 8"`): Tempo sync subdivision for line 8 (active only when `PLEX_NUMDLINES = 4`, 8 lines); overrides `PLEX_TIME8` when not `NONE`.

#### `PLEX_LEVEL1` .. `PLEX_LEVEL8` (Labels: `"Level 1"` .. `"Level 8"`, pids 34–41)
- **SHARED TECHNICAL:** Linear per-line wet output tap gains spanning `0` to `100 %`, weighting how loudly each delay line feeds the block's stereo output bus (globally multiplied by `PLEX_MSTRLVL`, `PLEX_MIX`, and `PLEX_LEVEL`). Setting a line's `Level` to `0 %` silences its direct output tap while allowing it to continue circulating internally inside the cross-coupled feedback matrix.
- **SHARED FUNCTIONAL:** Balance rhythmic accent patterns across multi-tap echoes, pull pitch-shifted `+12`/`+24` shimmer lines down (`40–65 %`) against unshifted `0`-semitone foundation lines (`100 %`) for tasteful shimmer balance, or taper longer lines slightly quieter for natural hall decay.
- **LINE-SPECIFIC NOTES:**
  - **`PLEX_LEVEL1`** (pid=34, `"Level 1"`, `0–100 %`): Output tap level for delay line 1 (always active); scaled by `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL2`** (pid=35, `"Level 2"`, `0–100 %`): Output tap level for delay line 2 (always active); balances stereo counterpart to line 1 and scales with `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL3`** (pid=36, `"Level 3"`, `0–100 %`): Output tap level for delay line 3 (always active); trims mid-cluster or first shimmer/detune voice loudness via `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL4`** (pid=37, `"Level 4"`, `0–100 %`): Output tap level for delay line 4 (always active); completes 4-line stereo tap weighting and scales with `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL5`** (pid=38, `"Level 5"`, `0–100 %`): Output tap level for delay line 5 (active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); scaled by `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL6`** (pid=39, `"Level 6"`, `0–100 %`): Output tap level for delay line 6 (active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); scaled by `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL7`** (pid=40, `"Level 7"`, `0–100 %`): Output tap level for delay line 7 (active only when `PLEX_NUMDLINES = 4`, 8 lines); scaled by `PLEX_MSTRLVL`.
  - **`PLEX_LEVEL8`** (pid=41, `"Level 8"`, `0–100 %`): Output tap level for delay line 8 (active only when `PLEX_NUMDLINES = 4`, 8 lines); scaled by `PLEX_MSTRLVL`.

#### `PLEX_PAN1` .. `PLEX_PAN8` (Labels: `"Pan 1"` .. `"Pan 8"`, pids 42–49)
- **SHARED TECHNICAL:** Linear per-line stereo pan controls spanning `-100 %` (hard left) through `0 %` (center) to `+100 %` (hard right). Globally scaled or polarity-inverted by `PLEX_MSTRPAN` (`-100..+100 %`), expanded/collapsed by `PLEX_SPREAD` (`-200..+200 %`), and trimmed by output `PLEX_PAN`.
- **SHARED FUNCTIONAL:** Distribute active delay lines evenly across the stereo panorama (typically alternating negative and positive pan positions across odd/even pairs, such as `-100, +100, -70, +70, -40, +40, -15, +15 %`) so reflections envelop the listener symmetrically rather than leaning to one side.
- **LINE-SPECIFIC NOTES:**
  - **`PLEX_PAN1`** (pid=42, `"Pan 1"`, `-100..100 %`): Stereo pan for line 1 (always active); commonly anchored left (e.g., `-100 %` to `-75 %`) to pair opposite line 2. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN2`** (pid=43, `"Pan 2"`, `-100..100 %`): Stereo pan for line 2 (always active); commonly anchored right (e.g., `+75 %` to `+100 %`) opposite line 1. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN3`** (pid=44, `"Pan 3"`, `-100..100 %`): Stereo pan for line 3 (always active); commonly placed mid-left (e.g., `-50 %` to `-70 %`) for balanced 4-line imaging. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN4`** (pid=45, `"Pan 4"`, `-100..100 %`): Stereo pan for line 4 (always active); commonly placed mid-right (e.g., `+50 %` to `+70 %`) opposite line 3. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN5`** (pid=46, `"Pan 5"`, `-100..100 %`): Stereo pan for line 5 (active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); fills inner-left panorama (e.g., `-30 %` to `-45 %`). Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN6`** (pid=47, `"Pan 6"`, `-100..100 %`): Stereo pan for line 6 (active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); fills inner-right panorama (e.g., `+30 %` to `+45 %`) opposite line 5. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN7`** (pid=48, `"Pan 7"`, `-100..100 %`): Stereo pan for line 7 (active only when `PLEX_NUMDLINES = 4`, 8 lines); fills near-center left (e.g., `-15 %` to `-25 %`) in 8-line spreads. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.
  - **`PLEX_PAN8`** (pid=49, `"Pan 8"`, `-100..100 %`): Stereo pan for line 8 (active only when `PLEX_NUMDLINES = 4`, 8 lines); fills near-center right (e.g., `+15 %` to `+25 %`) opposite line 7. Scaled by `PLEX_MSTRPAN` and `PLEX_SPREAD`.

#### `PLEX_SHIFT1` .. `PLEX_SHIFT8` (Labels: `"Shift 1"` .. `"Shift 8"`, pids 2–9)
- **SHARED TECHNICAL:** Integer per-line semitone pitch shifters (`numeric_enum` `[-24 .. 24]` semitones, ±2 octaves) embedded directly inside the feedback loop of lines 1–8. Active ONLY when `PLEX_BASETYPE` is `Plex Shift` or `Shimmer Verb` (inactive on `Plex Delay`, `Plex Detune`, and `Plex Verb`) and gated by `PLEX_NUMDLINES`. Globally multiplied/inverted by `PLEX_MSTRPITCH` (`-200..+200 %`), with grain stitching shaped by `PLEX_SPLICE` and playback reversed by `PLEX_DIRECTION`.
- **SHARED FUNCTIONAL:** Because shifted output recirculates through the matrix, setting `+12` on one or more lines makes each feedback pass climb another octave (classic shimmering angel wings); mixing `0` (unshifted foundation) on half the lines with `+12` (or `+7` fifth / `-12` sub-octave) on the others keeps chords grounded and harmonic while blooming ethereally. Setting `+24` creates glassy `Helium Shimmer`; `-12` yields dark `Subtone Shimmer`; chromatic/dissonant stacks create `Cacophonizer` SFX.
- **LINE-SPECIFIC NOTES:**
  - **`PLEX_SHIFT1`** (pid=2, `"Shift 1"`, `-24..24` st): Semitone shift for line 1 (active on `Plex Shift`/`Shimmer Verb`; always active across 4/6/8 lines); often kept at `0` for harmonic anchoring or `+12` for immediate octave shimmer. Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT2`** (pid=3, `"Shift 2"`, `-24..24` st): Semitone shift for line 2 (active on `Plex Shift`/`Shimmer Verb`; always active across 4/6/8 lines); pairs opposite line 1 (e.g., `0` or `+12` for balanced L/R octave cloud). Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT3`** (pid=4, `"Shift 3"`, `-24..24` st): Semitone shift for line 3 (active on `Plex Shift`/`Shimmer Verb`; always active across 4/6/8 lines); classic slot for `+12` octave or `+7` fifth shimmer layering in 4-line `Econo Shimmer` patches. Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT4`** (pid=5, `"Shift 4"`, `-24..24` st): Semitone shift for line 4 (active on `Plex Shift`/`Shimmer Verb`; always active across 4/6/8 lines); complements line 3 across the stereo field (e.g., `+12`, `-12` sub-octave, or `+24` upper sparkle). Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT5`** (pid=6, `"Shift 5"`, `-24..24` st): Semitone shift for line 5 (active on `Plex Shift`/`Shimmer Verb` only when `PLEX_NUMDLINES >= 3`, 6–8 lines); adds inner-stereo harmonic intervals (`+7`, `+12`, `-12`) for richer pad voicings. Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT6`** (pid=7, `"Shift 6"`, `-24..24` st): Semitone shift for line 6 (active on `Plex Shift`/`Shimmer Verb` only when `PLEX_NUMDLINES >= 3`, 6–8 lines); mirrors line 5 on the opposite stereo side. Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT7`** (pid=8, `"Shift 7"`, `-24..24` st): Semitone shift for line 7 (active on `Plex Shift`/`Shimmer Verb` only when `PLEX_NUMDLINES = 4`, 8 lines); enables full 8-voice crystal harp stacks and ultra-dense `Golden Shimmer` clouds. Scaled by `PLEX_MSTRPITCH`.
  - **`PLEX_SHIFT8`** (pid=9, `"Shift 8"`, `-24..24` st): Semitone shift for line 8 (active on `Plex Shift`/`Shimmer Verb` only when `PLEX_NUMDLINES = 4`, 8 lines); completes 8-voice shimmer/arpeggio harmonies alongside line 7. Scaled by `PLEX_MSTRPITCH`.

#### `PLEX_DETUNE1` .. `PLEX_DETUNE8` (Labels: `"Detune 1"` .. `"Detune 8"`, pids 10–17)
- **SHARED TECHNICAL:** Linear per-line micro-pitch detune controls spanning `-50.0` to `+50.0` cents (±1/2 semitone) on delay lines 1–8. Primary stereo-widening engine of `Plex Detune` and also active on `Shimmer Verb` (and exposed in FW 13.00 catalog on `Plex Delay`/`Plex Verb`; inactive on `Plex Shift`). Gated by `PLEX_NUMDLINES` and globally scaled/inverted by `PLEX_MSTRDTN` (`-200..+200 %`).
- **SHARED FUNCTIONAL:** Subtle symmetric offsets (`±5` to `±12` cents across opposing L/R lines) generate lush Eventide H3000-style studio widening and smooth chorus washes without audible tuning drift. Moderate offsets (`±15` to `±25` cents) impart rich 1980s rack-chorus lushness (`Golden Detune`, `Lunar Detuner`). Extreme offsets (`±35` to `±50` cents) introduce eerie, seasick, slightly out-of-tune ambient haunt (`Occult Verb`, `Melting Delays`).
- **LINE-SPECIFIC NOTES:**
  - **`PLEX_DETUNE1`** (pid=10, `"Detune 1"`, `-50..50` ct): Micro-detune for line 1 (inactive on `Plex Shift`; always active across 4/6/8 lines); typically set negative (e.g., `-7` to `-10` ct) on the left channel to balance line 2. Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE2`** (pid=11, `"Detune 2"`, `-50..50` ct): Micro-detune for line 2 (inactive on `Plex Shift`; always active across 4/6/8 lines); typically set positive (e.g., `+7` to `+10` ct) on the right channel to keep perceived pitch centered. Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE3`** (pid=12, `"Detune 3"`, `-50..50` ct): Micro-detune for line 3 (inactive on `Plex Shift`; always active across 4/6/8 lines); commonly set slightly wider negative (e.g., `-11` to `-14` ct) to enrich 4-line stereo chorus spread. Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE4`** (pid=13, `"Detune 4"`, `-50..50` ct): Micro-detune for line 4 (inactive on `Plex Shift`; always active across 4/6/8 lines); mirrors line 3 positive (e.g., `+11` to `+14` ct) for symmetrical 4-line widening. Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE5`** (pid=14, `"Detune 5"`, `-50..50` ct): Micro-detune for line 5 (inactive on `Plex Shift`; active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); adds inner-left chorus beating (e.g., `-15` ct) for 6–8 line pads. Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE6`** (pid=15, `"Detune 6"`, `-50..50` ct): Micro-detune for line 6 (inactive on `Plex Shift`; active only when `PLEX_NUMDLINES >= 3`, 6–8 lines); mirrors line 5 positive (e.g., `+15` ct) on inner-right. Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE7`** (pid=16, `"Detune 7"`, `-50..50` ct): Micro-detune for line 7 (inactive on `Plex Shift`; active only when `PLEX_NUMDLINES = 4`, 8 lines); deepens full 8-line ensemble shimmer (`Golden Detune`, `Detuned Space`). Scaled by `PLEX_MSTRDTN`.
  - **`PLEX_DETUNE8`** (pid=17, `"Detune 8"`, `-50..50` ct): Micro-detune for line 8 (inactive on `Plex Shift`; active only when `PLEX_NUMDLINES = 4`, 8 lines); balances line 7 positive to complete an 8-voice micro-detuned choir. Scaled by `PLEX_MSTRDTN`.

---

### C. Master Global Scalers & Granular/Reverse Controls

#### `PLEX_MSTRTIME` (Label: `"Mstrtime"`, pid=51)
- **TECHNICAL:** Linear global time scaler spanning `0` to `100 %` (FW 13.00 catalog range; see §6) multiplying all active delay-line times (`Time 1..8`) proportionally simultaneously while keeping their relative ratios intact.
- **FUNCTIONAL:** Leave at `100 %` to hear your programmed `Time 1..8` values at full span. Pull downward (`30–80 %`) to shrink the entire echo or reverb space proportionally without hand-editing eight lines — turning spacious echoes into dense, tight chorus chambers or metallic comb washes. Attach an expression pedal cautiously (sweeping delay times live creates dramatic tape-pitch-glide / melting-delay warps!).
- **INTERDEPENDENCIES:** Scales all active `PLEX_TIME1..8` lines together (within the `1–2000 ms` per-line floor/ceiling). Works alongside `PLEX_SIZE` on reverb-focused voicings.

#### `PLEX_MSTRLVL` (Label: `"Mstrlvl"`, pid=52)
- **TECHNICAL:** Linear global wet tap-bus scaler spanning `0` to `100 %` that multiplies all active per-line output levels (`PLEX_LEVEL1..8`) uniformly prior to the Mix and Output Level stage.
- **FUNCTIONAL:** Serves as an internal wet-headroom trim when dense 6–8 line matrices sum loudly, or as a smooth modifier target for expression-pedal wet swells without altering matrix feedback decay. Keep near `50–100 %` for normal output; pull back if stacked shimmer/detune voices overload internal headroom relative to dry signal.
- **INTERDEPENDENCIES:** Stacks multiplicatively with `PLEX_LEVEL1..8`, `PLEX_INGAIN`, `PLEX_MIX`, and final `PLEX_LEVEL` (`-80` to `+20 dB`, which scales the whole block including dry pass-through in series).

#### `PLEX_MSTRPAN` (Label: `"Mstrpan"`, pid=53)
- **TECHNICAL:** Bipolar linear global pan scaler spanning `-100` to `+100 %` that multiplies all individual line pan positions (`PLEX_PAN1..8`).
- **FUNCTIONAL:** At `+100 %`, every delay line sits at its full programmed stereo pan. Pulling toward `0 %` narrows the entire multi-tap panorama proportionally into mono center (instant stereo-width trim for mono rigs). Sweeping into negative values (`-100 %`) cleanly swaps/mirrors left and right tap positions — assign an LFO modifier here to make the entire 8-line reflection field orbit dynamically across the stereo stage!
- **INTERDEPENDENCIES:** Multiplies `PLEX_PAN1..8` and stacks downstream with `PLEX_SPREAD` (`-200..+200 %`) and block output `PLEX_PAN`.

#### `PLEX_MSTRPITCH` (Label: `"Mstrpitch"`, pid=54)
- **TECHNICAL:** Bipolar linear global pitch-shift scaler spanning `-200` to `+200 %` multiplying all active semitone intervals (`PLEX_SHIFT1..8`, clamped within ±24 semitones). Decoupled cleanly from `PLEX_MSTRDTN` in modern Fractal firmware so pitch scaling never disturbs micro-detuning.
- **FUNCTIONAL:** At `100 %`, shift voices play their exact programmed intervals (`+12` = +1 octave). Pulling to `0 %` momentarily flattens all pitch shifters to unison (`0 st`) — ideal on an expression pedal to morph smoothly from unpitched `Plex Verb` into glowing `Shimmer Verb`! Pushing to `200 %` doubles intervals (e.g., `+12` becomes `+24` two-octave sparkle), while sweeping to `-100 %` inverts intervals (`+12` upper shimmer dives down into `-12` dark sub-octave drone!).
- **INTERDEPENDENCIES:** Audible only when `PLEX_BASETYPE` is `Plex Shift` or `Shimmer Verb` and at least one active `PLEX_SHIFT1..8` is non-zero. Independent of `PLEX_MSTRDTN`.

#### `PLEX_MSTRDTN` (Label: `"Mstrdtn"`, pid=55)
- **TECHNICAL:** Bipolar linear global micro-detune scaler spanning `-200` to `+200 %` multiplying all active per-line detune values (`PLEX_DETUNE1..8`, clamped within ±50 cents). Cleanly isolated from `PLEX_MSTRPITCH`.
- **FUNCTIONAL:** At `100 %`, detune voices run at their exact programmed cent offsets. Pull to `0 %` to defeat detuning cleanly for straight stereo echoes; push to `150–200 %` to exaggerate chorus lushness on ballads or ambient pads; sweep negative (`-100 %`) to flip positive/negative detune polarity across left and right channels. Great single-knob macro or expression-pedal target to dial chorus intensity live.
- **INTERDEPENDENCIES:** Audible when detune lines are active (especially `Plex Detune` and `Shimmer Verb`, inactive on `Plex Shift`) and at least one active `PLEX_DETUNE1..8` is non-zero. Independent of `PLEX_MSTRPITCH`.

#### `PLEX_DIRECTION` (Label: `"Direction"`, pid=58)
- **TECHNICAL:** 2-state playback direction selector (`FORWARD`, `REVERSE`) governing whether the granular pitch/reverse slicer inside the Plex delay lines reads audio buffers forward or backward.
- **FUNCTIONAL:** Keep `FORWARD` for traditional multi-tap delays, chorused detune spaces, `Plex Verb`, and smooth cathedral shimmers. Switch to `REVERSE` to flip granules backward for psychedelic reverse echoes (`Ping-Pong Reverse`, `Reverse Plex`) and swirling backward-octave clouds (`Reverse Oct 4`, `Reverse Oct 8`).
- **INTERDEPENDENCIES:** Closely coupled with `PLEX_SPLICE` (`5–50 ms` crossfade window smoothing reverse grain boundaries) and `PLEX_TIME1..8` (longer delay times yield longer, smoother reverse swells before each grain turns around).
- **ENUM VALUES:**
  - **`FORWARD` (ordinal 0):**
    - *TECHNICAL:* Reads delay and pitch-shifter audio buffers chronologically forward in time.
    - *FUNCTIONAL:* Standard setting for crisp multi-tap echoes, lush `Plex Verb` halls, 1980s stereo detune, and smooth ascending `Shimmer Verb` clouds.
  - **`REVERSE` (ordinal 1):**
    - *TECHNICAL:* Reverses playback of sliced audio granules inside the delay lines, stitching reverse segments together via `PLEX_SPLICE` crossfades.
    - *FUNCTIONAL:* Choose for dreamy shoegaze reverse clouds, Hendrix/Beatles psychedelic echoes (`Ping-Pong Reverse`, `Reverse Plex`), and Eventide Crystals-style backward shimmers (`Reverse Oct 4`/`8`).

#### `PLEX_SPLICE` (Label: `"Splice"`, pid=59)
- **TECHNICAL:** Linear granular crossfade / splice window duration spanning `5` to `50 ms`, governing the overlap length used to stitch consecutive pitch-shifted, detuned, or reversed audio grains back together seamlessly.
- **FUNCTIONAL:** Controls the trade-off between transient crispness and glassy smoothness on pitch-shifted or reversed types. Short times (`5–15 ms`) preserve sharper pick transients and tighter rhythmic feel, or intentionally expose gritty, choppy, robotic micro-grain textures (`Gritty Shimmer`, `Granular Echoes`, `Critters`). Longer times (`25–50 ms`) crossfade grain boundaries gently to erase glitching and deliver liquid, seamless ambient shimmer and reverse clouds (`Golden Shimmer`, `Reverse Plex`) with slightly softer attack.
- **INTERDEPENDENCIES:** Most audible whenever pitch shifting (`PLEX_SHIFT1..8`), micro-detuning (`PLEX_DETUNE1..8`), or `PLEX_DIRECTION = REVERSE` is engaged; minimal effect on unshifted forward `Plex Delay`.

---

### D. Input Diffuser & Delay Modulation LFO

#### `PLEX_DIFFMIX` (Label: `"Diffusion"`, pid=65 — FM9-Edit: *Input Diffusion*)
- **TECHNICAL:** Linear wet/dry mix (`0` to `100 %`) of the dedicated **pre-matrix Input Diffuser** (all-pass transient-smearing network) located upstream of the 8×8 FDN delay lines. *(Catalog label shares `"Diffusion"` with pid=57 `PLEX_DIFFUSION`, which controls internal matrix cross-coupling; see §6.)*
- **FUNCTIONAL:** Softens the sharp initial pick attack *before* it enters the delay matrix so even the very first reflection sounds smooth and padded rather than pingy. Keep at `0 %` for punchy, articulate multi-tap delays (`Discrete Echoes`, `Dissolving 16ths`). Dial `35–65 %` to take the digital edge off bright single-coil picking on `Echo Hall` and `Plex Tape Echoes`. Push to `75–100 %` on `Plex Verb`, `Shimmer Verb`, and `Delay Swell` to erase hard pick transients completely into a seamless ambient cloud.
- **INTERDEPENDENCIES:** Master gate for `PLEX_DIFFTIME` (at `PLEX_DIFFMIX = 0 %`, `Diffusion Time` has no audible effect). Complements matrix `PLEX_DIFFUSION` (pid=57): Input Diffusion smears the *front edge* of incoming notes, while Matrix Diffusion smears *recirculating repeats* inside the FDN.

#### `PLEX_DIFFTIME` (Label: `"Diffusion Time"`, pid=66)
- **TECHNICAL:** Linear delay-scaling control spanning `0` to `100 %` adjusting the internal delay lengths of the pre-matrix Input Diffuser all-pass stages.
- **FUNCTIONAL:** Shapes the "grain" and length of the initial transient smear. Low values (`5–30 %`) create a tight, compact smear that softens clicks while keeping onset immediate (ideal for tight rooms and articulate leads). Mid-to-high values (`50–100 %`) stretch the all-pass spacing into a wider, breathy pre-bloom that melts hard attacks into cinematic pads (`Ambient Depths`, `Sirocco`).
- **INTERDEPENDENCIES:** Completely inert when `PLEX_DIFFMIX = 0 %`. Works alongside `PLEX_PREDELAY` and `PLEX_SIZE` to shape early onset texture.

#### `PLEX_LFORATE` (Label: `"Lforate"`, pid=67)
- **TECHNICAL:** Logarithmic LFO frequency control spanning `0.05` to `10 Hz` setting the sweep speed of the internal delay/diffuser modulation oscillator.
- **FUNCTIONAL:** Very slow speeds (`0.05–0.40 Hz`) create subtle, organic studio-reverb drift that prevents static ringing on sustained chords without sounding overtly chorused. Moderate speeds (`0.50–1.50 Hz`) yield rich, classic chorus sheen (`Mod Wash`, `Plex Tape Echoes`). Faster speeds (`2.0–10.0 Hz`) produce vibrato warble, vintage tape flutter, and seasick experimental pitch motion (`Melting Delays`).
- **INTERDEPENDENCIES:** Completely inert whenever `PLEX_LFODEPTH = 0 %`. Overridden whenever `PLEX_LFOTEMPO` is set to any musical subdivision other than `NONE` (set `LFO Tempo = NONE` to regain manual Hz control).

#### `PLEX_LFODEPTH` (Label: `"Lfodepth"`, pid=68)
- **TECHNICAL:** Linear modulation depth control spanning `0` to `100 %` governing the amplitude of delay-line/diffuser time modulation driven by the internal modulation LFO.
- **FUNCTIONAL:** At `0 %`, LFO modulation is defeated for dead-stable rhythmic delays and pristine unmodulated spaces. Low depths (`10–25 %`) add subtle, expensive-sounding studio animation that breaks up static resonances in long `Plex Verb` and `Shimmer Verb` tails. High depths (`45–100 %`) turn the matrix into a liquid, swirling chorus ocean (`Mod Wash`, `Melting Delays`) or pronounced tape wow-and-flutter.
- **INTERDEPENDENCIES:** Gates both `PLEX_LFORATE` and `PLEX_LFOTEMPO` (neither has audible effect at `Lfodepth = 0 %`). Stacks perceptually with `PLEX_DETUNE1..8` — use lighter LFO depth when heavy micro-detuning is already active to avoid excessive pitch instability.

#### `PLEX_LFOTEMPO` (Label: `"LFO Tempo"`, pid=69)
- **TECHNICAL:** 78-option tempo-sync selector (`NONE` plus 77 musical note divisions from `1/64 TRIP` up to multi-bar cycles) locking the delay/diffuser modulation LFO speed to the FM9 preset/global Tempo.
- **FUNCTIONAL:** Leave at `NONE` for organic, free-running reverb/chorus drift (`0.15–0.60 Hz`). Lock to slow musical divisions (`1/2`, `1/1`, `2/1` bars) to make ambient washes breathe in rhythm with a song's tempo, or faster divisions (`1/8`, `1/16`) for pulsing tempo-synced vibrato trails.
- **INTERDEPENDENCIES:** Any selection other than `NONE` overrides `PLEX_LFORATE`. Inert whenever `PLEX_LFODEPTH = 0 %`.

---

### E. Wet Tone Filters, Programmable Wet Filter & Dedicated Filter LFO

#### `PLEX_LOWCUT` (Label: `"Low Cut"`, pid=60)
- **TECHNICAL:** Logarithmic high-pass filter on the wet matrix/feedback path spanning `20` to `2000 Hz`, stripping sub-bass and low-mid energy from the wet repeats and reverb tail without thinning the dry guitar signal.
- **FUNCTIONAL:** Essential anti-mud control on a dense 8-line FDN. Leave near `20–80 Hz` only for massive solo ambient drones or `Subtone Shimmer` sub-octave weight. Dial `120–250 Hz` for clean, punchy live band mixes so palm mutes and low strings never turn long tails into booming mud. Push to `300–600 Hz` on `Shimmer Verb` pads to float a weightless angelic halo above the band; `800–2000 Hz` yields thin lo-fi or ultra-airy wispy tails.
- **INTERDEPENDENCIES:** Wet path only. Interacts strongly with `PLEX_DECAY` and `PLEX_NUMDLINES` (longer decays and 8 active lines accumulate low-mid energy much faster than short 4-line delays, demanding higher `Low Cut`). Pairs with `PLEX_HIGHCUT` and the programmable `PLEX_FILTERTYPE` EQ stage.

#### `PLEX_HIGHCUT` (Label: `"High Cut"`, pid=61)
- **TECHNICAL:** Logarithmic low-pass filter on the wet matrix/feedback path spanning `200` to `20000 Hz`, rolling off upper treble energy across the wet delay/reverb tail while leaving dry brilliance untouched.
- **FUNCTIONAL:** The single most important control for making `Shimmer Verb` and `Plex Verb` sound expensive rather than brittle or piercing. At `12000–20000 Hz`, echoes stay razor-sharp and glassy (great for clean `Discrete Echoes` or `Scintillation`, but potentially harsh on distorted tones or heavy octave shimmer). The musical sweet spot sits at `3500–6000 Hz` — softening upper-octave shimmer spikes into warm, cello-like synth pads and letting leads cut upfront. Drop to `1500–2800 Hz` for dark vintage tape warmth (`Plex Tape Echoes`, `Occult Verb`, `Bronze Harps`).
- **INTERDEPENDENCIES:** Wet path only. Directly balances `PLEX_SHIMMERINTENS` and `PLEX_DECAY` (because ascending `+12` feedback loops push energy up an octave on every pass, lowering `High Cut` to `3500–5000 Hz` tames runaway screeching highs naturally).

#### `PLEX_FILTERTYPE` (Label: `"Filtertype"`, pid=82)
- **TECHNICAL:** 12-option programmable wet-path EQ/filter topology selector (`NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, `LOWSHELF`, `HIGHSHELF`, `PEAKING`, `NOTCH`, `TILT EQ`, `LOWSHELF 2`, `HIGHSHELF 2`, `PEAKING 2`), mirroring the static EQ architectures of the FM9 `Filter` block and placed on the wet Plex signal path alongside a dedicated Filter LFO.
- **FUNCTIONAL:** Provides surgical wet tone shaping (like carving a vocal midrange scoop out of a huge `Plex Verb`, tilting a shimmer warmer in one knob via `TILT EQ`, or adding console-style low-shelf weight) AND unlocks synth-style resonant swept filters, single-notch phasing, and stepped `Sample/Hold Delay` computer-filter chatter when paired with `PLEX_FLTLFOTYPE`.
- **INTERDEPENDENCIES:** Master gating control for `PLEX_FILTERFREQ`, `PLEX_FILTERQ`, `PLEX_FILTERGAIN`, and the entire Filter LFO section (`PLEX_FLTLFOTYPE`, `PLEX_FLTLFOFREQ`, `PLEX_FLTLFOMODFREQ`). `PLEX_FILTERGAIN` is active ONLY on `LOWSHELF`, `HIGHSHELF`, `PEAKING`, `TILT EQ`, `LOWSHELF 2`, `HIGHSHELF 2`, and `PEAKING 2` (ignored on `NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, and `NOTCH`). All filter and Filter LFO controls are inert when set to `NULL`.
- **ENUM VALUES:**
  - **`NULL` (ordinal 0):**
    - *TECHNICAL:* Flat bypass state that passes the wet signal unaltered without applying filter curvature or Filter LFO modulation.
    - *FUNCTIONAL:* Default transparent setting when `Low Cut` and `High Cut` already provide all the wet tone shaping you need.
  - **`LOWPASS` (ordinal 1):**
    - *TECHNICAL:* Resonant low-pass filter passing frequencies below `Filterfreq` and attenuating highs above it, with resonance peak around cutoff governed by `Filterq` (`Filtergain` ignored).
    - *FUNCTIONAL:* Choose for warm darkening beyond static `High Cut`, or pair with high `Filterq` (`2.5–6.0`) and `Fltlfotype` (`SINE`, `SAW DOWN`, or `RANDOM`) for squelchy analog-synth filter sweeps and `Sample/Hold Delay` cascades.
  - **`BANDPASS` (ordinal 2):**
    - *TECHNICAL:* Resonant band-pass filter passing a frequency band centered at `Filterfreq` while rejecting lows and highs, with bandwidth controlled by `Filterq` (`Filtergain` ignored).
    - *FUNCTIONAL:* Choose for focused telephone/AM-radio lo-fi echoes, vocal formant clouds, or wah-swept ambient washes (`Sirocco`, `Sample/Hold Delay`) when swept by the Filter LFO.
  - **`HIGHPASS` (ordinal 3):**
    - *TECHNICAL:* Resonant high-pass filter passing frequencies above `Filterfreq` and rolling off lows below it, with cutoff resonance set by `Filterq` (`Filtergain` ignored).
    - *FUNCTIONAL:* Choose for steeper bass cleanup or bright resonant upward filter sweeps that keep thick ambient clouds airy and weightless.
  - **`LOWSHELF` (ordinal 4):**
    - *TECHNICAL:* Clean digital low-shelving EQ boosting or cutting uniformly below `Filterfreq` by `Filtergain` (`-12` to `+12 dB`) with knee slope shaped by `Filterq`.
    - *FUNCTIONAL:* Choose for transparent low-end trimming or gentle bass warmth on clean ambient pads without vintage console knee overshoot.
  - **`HIGHSHELF` (ordinal 5):**
    - *TECHNICAL:* Clean digital high-shelving EQ boosting or cutting uniformly above `Filterfreq` by `Filtergain` (`-12` to `+12 dB`) with knee slope shaped by `Filterq`.
    - *FUNCTIONAL:* Choose to add clean studio air and sparkle to `Plex Verb` tails or gently tame top-end shimmer sheen without losing upper-octave extension.
  - **`PEAKING` (ordinal 6):**
    - *TECHNICAL:* Constant-Q parametric bell filter boosting or cutting around `Filterfreq` by `Filtergain` (`-12` to `+12 dB`) with fixed bandwidth set by `Filterq` regardless of gain.
    - *FUNCTIONAL:* Workhorse wet-tail EQ: notch `-3` to `-5 dB` around `500–900 Hz` to keep massive washes from masking your dry guitar's midrange voice, or add a resonant sweeping peak via the Filter LFO.
  - **`NOTCH` (ordinal 7):**
    - *TECHNICAL:* Band-reject notch filter carving a deep narrow cut at `Filterfreq` whose width is governed by `Filterq` (`Filtergain` ignored).
    - *FUNCTIONAL:* Choose with high `Filterq` to eliminate a stubborn ringing frequency inside a dense feedback loop, or sweep with `Fltlfotype = SINE`/`TRIANGLE` to embed a silky single-notch phaser directly into the delay tails.
  - **`TILT EQ` (ordinal 8):**
    - *TECHNICAL:* Dual-slope see-saw filter pivoting around `Filterfreq` that simultaneously boosts one side while cutting the opposite side by `Filtergain` (positive values tilt brighter; negative values tilt darker).
    - *FUNCTIONAL:* Fastest single-knob dark-to-bright voicing macro for Plex tails — pivot around `800–1200 Hz` and dial `±2` to `±4 dB` to rebalance a shimmer or hall pad instantly for different guitars or rooms.
  - **`LOWSHELF 2` (ordinal 9):**
    - *TECHNICAL:* Analog-console-derived low-shelving filter exhibiting subtle opposite-direction knee overshoot governed by `Filterq` (classic sweet spot `0.5–0.707`) across `±12 dB` `Filtergain`.
    - *FUNCTIONAL:* Choose over `LOWSHELF` when you want thick, Pultec-like musical bass weight under `Ambient Depths` or `Subtone Shimmer` pads.
  - **`HIGHSHELF 2` (ordinal 10):**
    - *TECHNICAL:* Analog-console-derived high-shelving filter featuring subtle opposite-direction knee overshoot controlled by `Filterq` (`0.5–0.707` sweet spot) across `±12 dB` `Filtergain`.
    - *FUNCTIONAL:* Choose over `HIGHSHELF` for musical, mixing-console top-end sheen and silky air on `Gold Harps` and `Plex Verb` pads.
  - **`PEAKING 2` (ordinal 11):**
    - *TECHNICAL:* Proportional/graphic-EQ-style bell filter matching `PEAKING` at `±12 dB` but widening its bandwidth progressively at gentler `Filtergain` settings for the same `Filterq`.
    - *FUNCTIONAL:* Choose for broad, smooth, forgiving midrange sculpting on lush ambient tails whenever constant-Q `PEAKING` feels too surgical.

#### `PLEX_FILTERFREQ` (Label: `"Filterfreq"`, pid=83)
- **TECHNICAL:** Logarithmic frequency control spanning `20` to `20000 Hz` setting the cutoff (`LOWPASS`/`HIGHPASS`), center (`BANDPASS`/`PEAKING`/`PEAKING 2`/`NOTCH`), shelf knee (`LOWSHELF`/`HIGHSHELF` 1 & 2), or pivot (`TILT EQ`) of the programmable wet filter — and acting as **Sweep Endpoint 1** whenever the Filter LFO is active.
- **FUNCTIONAL:** For static wet EQ, target `150–300 Hz` for bass warmth/cleanup, `500–1500 Hz` for midrange clarity scoops or `TILT EQ` pivots, and `3000–8000 Hz` for shimmer air control. When sweeping with the Filter LFO, set `Filterfreq` as the dark/low anchor (e.g., `350–600 Hz`) and `Fltlfomodfreq` as the bright/open target (e.g., `2500–6000 Hz`).
- **INTERDEPENDENCIES:** Inert when `PLEX_FILTERTYPE = NULL`. Pairs with `PLEX_FLTLFOMODFREQ` as the two LFO sweep boundaries when `PLEX_FLTLFOTYPE != OFF` (setting `Filterfreq > Fltlfomodfreq` inverts LFO sweep direction).

#### `PLEX_FILTERQ` (Label: `"Filterq"`, pid=84)
- **TECHNICAL:** Logarithmic dimensionless quality/resonance control spanning `0.1` to `10` (`0.707` = maximally flat Butterworth alignment). Governs pass-filter resonance peak, bell/bandpass/notch narrowness, or vintage console shelf knee overshoot (`LOWSHELF 2`/`HIGHSHELF 2`).
- **FUNCTIONAL:** Keep near `0.5–0.8` for smooth, transparent wet EQ curves and musical console shelving; raise to `2.0–5.0` for expressive synth-style resonant `LOWPASS`/`BANDPASS` sweeps (`Sirocco`, `Sample/Hold Delay`); push to `6.0–10.0` for surgical feedback notches or laser-sharp computer-filter chatter.
- **INTERDEPENDENCIES:** Inert when `PLEX_FILTERTYPE = NULL`. On `PEAKING 2`, produces wider curves than `PEAKING` at moderate `Filtergain` settings. High `Q` on `LOWPASS`/`BANDPASS` boosts resonant peak loudness — trim `PLEX_MSTRLVL` or `PLEX_LEVEL` if needed.

#### `PLEX_FILTERGAIN` (Label: `"Filtergain"`, pid=85)
- **TECHNICAL:** Linear boost/cut trim spanning `-12` to `+12 dB` applied to the wet programmable filter passband or pivot.
- **FUNCTIONAL:** Keep modest (`-4` to `+4 dB`) for polished mix integration — such as a `-3 dB` peaking dip at `700 Hz` so a dense wash cradles a lead guitar cleanly, or `-2 dB` `TILT EQ` at `1 kHz` to warm up bright shimmer tails. Larger cuts (`-8` to `-12 dB`) sculpt dramatic scooped or darkened backdrops.
- **INTERDEPENDENCIES:** Active ONLY when `PLEX_FILTERTYPE` is `LOWSHELF`, `HIGHSHELF`, `PEAKING`, `TILT EQ`, `LOWSHELF 2`, `HIGHSHELF 2`, or `PEAKING 2`. Completely ignored on `NULL`, `LOWPASS`, `BANDPASS`, `HIGHPASS`, and `NOTCH`.

#### `PLEX_FLTLFOTYPE` (Label: `"Fltlfotype"`, pid=91)
- **TECHNICAL:** 11-option dedicated Filter LFO waveform selector (`OFF`, `SINE`, `TRIANGLE`, `SQUARE`, `SAW UP`, `SAW DOWN`, `RANDOM`, `LOG`, `EXP`, `TRAPEZOID`, `ASTABLE`) driving automated frequency sweeps of the programmable wet filter between `PLEX_FILTERFREQ` and `PLEX_FLTLFOMODFREQ` without using global FM9 LFO controllers.
- **FUNCTIONAL:** Turns static ambient tails into breathing, animated synthesizer filterbeds (`SINE`/`TRIANGLE`/`ASTABLE`), rhythmic chopped filter pulses (`SQUARE`/`SAW DOWN`), or unpredictable stepped sample-and-hold chatter (`RANDOM`, the core engine of `Sample/Hold Delay`).
- **INTERDEPENDENCIES:** Requires `PLEX_FILTERTYPE != NULL` to be audible. Master gate for `PLEX_FLTLFOFREQ` and `PLEX_FLTLFOMODFREQ` — both are completely inert when `Fltlfotype = OFF`.
- **ENUM VALUES:**
  - **`OFF` (ordinal 0):**
    - *TECHNICAL:* Disables the dedicated Filter LFO so the wet filter remains fixed statically at `PLEX_FILTERFREQ`.
    - *FUNCTIONAL:* Default setting whenever using the wet filter purely as a static tonal EQ or sweeping `Filterfreq` manually with an expression pedal.
  - **`SINE` (ordinal 1):**
    - *TECHNICAL:* Smooth sinusoidal modulation easing gently into and out of `Filterfreq` and `Fltlfomodfreq`.
    - *FUNCTIONAL:* Best all-purpose waveform for silky, organic breathing sweeps on `Plex Verb`, wind-like `Sirocco` motion, and lush single-notch phaser tails.
  - **`TRIANGLE` (ordinal 2):**
    - *TECHNICAL:* Linear symmetric rise-and-fall triangle ramp between both frequency endpoints.
    - *FUNCTIONAL:* Spends uniform time sweeping through the midrange compared to `SINE`, yielding steady, predictable filter motion across sustained pads.
  - **`SQUARE` (ordinal 3):**
    - *TECHNICAL:* Abrupt two-state waveform toggling instantaneously between `Filterfreq` and `Fltlfomodfreq`.
    - *FUNCTIONAL:* Produces rhythmic, gated dark-to-bright tonal chopping and electronic synth-pulse delay repeats.
  - **`SAW UP` (ordinal 4):**
    - *TECHNICAL:* Linear rising ramp from `Filterfreq` to `Fltlfomodfreq` followed by an instantaneous drop back to the start.
    - *FUNCTIONAL:* Creates dramatic opening filter risers and forward-leaning synth swells across repeating echoes.
  - **`SAW DOWN` (ordinal 5):**
    - *TECHNICAL:* Instant jump to the upper target followed by a steady linear decay ramp back to the lower boundary.
    - *FUNCTIONAL:* Emulates plucked analog-synthesizer filter envelopes ("wub-wub" downward sweeps) pulsing across the wet delay tail.
  - **`RANDOM` (ordinal 6):**
    - *TECHNICAL:* Stepped sample-and-hold pseudo-random generator jumping to a fresh random frequency between `Filterfreq` and `Fltlfomodfreq` on every LFO cycle.
    - *FUNCTIONAL:* Signature waveform behind `Sample/Hold Delay`, delivering classic Maestro FSH-1 / Oberheim VCF stepped computer-filter bleeps when paired with resonant `LOWPASS` or `BANDPASS`.
  - **`LOG` (ordinal 7):**
    - *TECHNICAL:* Nonlinear logarithmic curve rising swiftly away from the starting frequency and lingering near the destination endpoint.
    - *FUNCTIONAL:* Produces asymmetric, breathy phrasing that dwells longer in the open/bright portion of a low-pass filter sweep.
  - **`EXP` (ordinal 8):**
    - *TECHNICAL:* Nonlinear exponential curve lingering near the starting boundary before surging rapidly toward the target frequency.
    - *FUNCTIONAL:* Yields darker-leaning ambient washes punctuated by crisp, fleeting bright crests on each sweep cycle.
  - **`TRAPEZOID` (ordinal 9):**
    - *TECHNICAL:* Flat-topped truncated triangle wave that pauses briefly at both `Filterfreq` and `Fltlfomodfreq` plateaus between linear ramps.
    - *FUNCTIONAL:* Bridges smooth `TRIANGLE` and choppy `SQUARE`, holding momentarily at fully dark and fully bright filter positions before gliding smoothly across.
  - **`ASTABLE` (ordinal 10):**
    - *TECHNICAL:* Asymmetric curved modulation modeling the nonlinear capacitor charge-and-discharge contour of an analog astable RC oscillator.
    - *FUNCTIONAL:* Imparts an organic, vintage-electronic swing that feels looser and more alive than rigid linear ramps on sustained ambient washes.

#### `PLEX_FLTLFOFREQ` (Label: `"Fltlfofreq"`, pid=92)
- **TECHNICAL:** Logarithmic Filter LFO cycle rate spanning `0.1` to `10 Hz` (manual Hz only; independent of `PLEX_LFORATE`/`PLEX_LFOTEMPO`).
- **FUNCTIONAL:** Slow rates (`0.10–0.45 Hz`) create sweeping, evolving cinematic filter motion across long `Plex Verb` and `Shimmer Verb` clouds (`Sirocco`, `The Cytherians`); mid-to-fast rates (`1.5–6.0 Hz`) drive kinetic `Sample/Hold Delay` computer-filter steps and rhythmic synth wobbles; `6–10 Hz` approaches rapid tremolo-like filter flutter.
- **INTERDEPENDENCIES:** Inert whenever `PLEX_FLTLFOTYPE = OFF` or `PLEX_FILTERTYPE = NULL`. Independent of the delay-line modulation LFO (`PLEX_LFORATE`/`PLEX_LFOTEMPO`).

#### `PLEX_FLTLFOMODFREQ` (Label: `"Fltlfomodfreq"`, pid=93)
- **TECHNICAL:** Logarithmic frequency boundary spanning `20` to `20000 Hz` setting the opposite modulation endpoint of the wet Filter LFO sweep relative to `PLEX_FILTERFREQ`.
- **FUNCTIONAL:** Defines the span and direction of the filter sweep: keep close to `Filterfreq` (e.g., `600 Hz` to `1600 Hz`) for subtle warm breathing motion, or spread widely (e.g., `250 Hz` to `6500 Hz`) for dramatic wah/synth sweeps and sparkling `Sample/Hold Delay` jumps. Setting `Fltlfomodfreq` lower than `Filterfreq` cleanly inverts sweep polarity (e.g., turning `SAW UP` into a downward sweep).
- **INTERDEPENDENCIES:** Completely inert when `PLEX_FLTLFOTYPE = OFF` or `PLEX_FILTERTYPE = NULL`. Pairs directly with `PLEX_FILTERFREQ` to bracket sweep range; if both equal the same frequency, zero sweep occurs.

---

### F. Dynamics: Input Envelope Auto-Swell & Dynamic Ducker

#### `PLEX_ENVTHRESH` (Label: `"Envthresh"`, pid=70)
- **TECHNICAL:** Linear detector threshold spanning `-100` to `0 dB` for the built-in **Input Envelope Follower**, which dynamically gates and ramps the wet input send to create automatic volume swells without an expression pedal.
- **FUNCTIONAL:** At `-100 dB`, the envelope follower stays wide open on normal guitar noise floors (effectively bypassed for standard playing). Dialing between `-75` and `-45 dB` (Fractal Blocks Guide swell baseline: `~-70 dB`) arms hands-free auto-swell: whenever your picked note crosses above `Envthresh`, the wet input fades up slowly over `Envattack`, erasing sharp pick attacks for bowed-violin and synth-pad blooms (`Delay Swell`). Raise higher (`-45` to `-30 dB`) for high-output humbuckers or noisy single-coils so string noise cannot falsely re-trigger swells.
- **INTERDEPENDENCIES:** Sits downstream of `PLEX_INGAIN` (lowering `Input Gain` reduces signal hitting the envelope detector, requiring a lower `Envthresh`) and gates `PLEX_ENVATTACK` and `PLEX_ENVRELEASE`. Completely distinct from the Dynamic Ducker (`PLEX_ATTEN`/`PLEX_THRESH`/`PLEX_RELEASE`), which acts on the wet *output* rather than shaping the wet *input* attack.

#### `PLEX_ENVATTACK` (Label: `"Envattack"`, pid=71)
- **TECHNICAL:** Logarithmic envelope rise time spanning `10` to `10000 ms` (`0.01` to `10.0 seconds`) controlling how gradually the Input Envelope Follower opens the wet send once input crosses `PLEX_ENVTHRESH`.
- **FUNCTIONAL:** Very short settings (`10–30 ms`) pass pick attacks naturally. Classic violin/volume-pedal ambient swells sit between `300` and `800 ms` (Blocks Guide baseline: `~400 ms` — fast enough to track chord changes smoothly while completely erasing pick pluck). Ultra-long settings (`1500–10000 ms`) create glacial, cinematic drone pads that emerge slowly seconds after you strike a chord.
- **INTERDEPENDENCIES:** Only audible when `PLEX_ENVTHRESH` is set high enough to close between notes (no audible swell if `Envthresh = -100 dB` keeps the envelope constantly open). Pairs with `PLEX_ENVRELEASE` (which must reset quickly enough between phrases for the next note to trigger a fresh swell) and `PLEX_MIX` (high `Mix` `60–100 %` hides the dry pick click for pure violin clouds).

#### `PLEX_ENVRELEASE` (Label: `"Envrelease"`, pid=72)
- **TECHNICAL:** Logarithmic envelope decay/reset time spanning `1` to `1000 ms` governing how rapidly the Input Envelope Follower closes back down once input level drops below `PLEX_ENVTHRESH`.
- **FUNCTIONAL:** Keep fast (`10–30 ms`, Blocks Guide baseline `~15 ms`) for crisp, reliable re-arming between successive swells so each chord or legato phrase triggers a clean fresh bloom. Lengthen (`100–500 ms`) to prevent chattering or premature dropouts during soft fingerpicking and gentle vibrato dips.
- **INTERDEPENDENCIES:** Coupled directly with `PLEX_ENVTHRESH` and `PLEX_ENVATTACK`. Because the envelope controls only the wet *send* into the matrix, closing fast never chops off already-ringing Plex tails — it merely arms the next note cleanly.

#### `PLEX_ATTEN` (Label: `"Atten"`, pid=62)
- **TECHNICAL:** Linear **Dynamic Ducker** attenuation depth spanning `0` to `80 dB` applied to the wet Plex output whenever the dry input sidechain exceeds `PLEX_THRESH`.
- **FUNCTIONAL:** Keeps massive `Plex Verb` and `Shimmer Verb` washes from burying fast lead phrasing. At `0 dB`, the ducker is completely bypassed. Mild-to-moderate settings (`6–15 dB`) are the pro live-lead sweet spot: wet shimmer tucks politely behind active picking and blooms gloriously into the gaps between phrases. Heavy settings (`20–40 dB+`) produce dramatic studio ducking and sidechain-like swell contrast; `50–80 dB` virtually silences the wet tail while you play.
- **INTERDEPENDENCIES:** Master gate for `PLEX_THRESH` and `PLEX_RELEASE` — at `Atten = 0 dB`, neither `Threshold` nor `Release` has any effect. Operates independently of (and complementarily to) the Input Envelope Follower (`PLEX_ENV*`): Envelope removes pick attack entering the matrix, whereas Ducker attenuates wet output during active playing.

#### `PLEX_THRESH` (Label: `"Threshold"`, pid=63)
- **TECHNICAL:** Linear sidechain trigger threshold spanning `-80` to `+20 dB` comparing incoming dry input level against the setpoint to engage Dynamic Ducker attenuation.
- **FUNCTIONAL:** Set low enough that normal picking reliably crosses the threshold and ducks the wet cloud, yet high enough that sustained note decay drops back below the threshold cleanly so the wash swells in on cue. Typical guitar sweet spots sit between `-55` and `-30 dB` (lower for clean single-coils, higher for high-output humbuckers or post-amp compressed leads).
- **INTERDEPENDENCIES:** Inert whenever `PLEX_ATTEN = 0 dB`. Sensitive to upstream block levels (placement after a compressed high-gain Amp/Cab sends steadier, hotter level into the sidechain than pre-amp placement).

#### `PLEX_RELEASE` (Label: `"Release"`, pid=64)
- **TECHNICAL:** Linear ducker recovery time spanning `1` to `1000 ms` determining how smoothly wet level returns to unity after dry input falls below `PLEX_THRESH`.
- **FUNCTIONAL:** Short releases (`30–120 ms`) bring echoes back immediately between staccato chords (can pump slightly at high `Atten`). Musical lead-wash releases sit at `150–400 ms`, allowing lush `Plex Verb` or `Shimmer Verb` trails to bloom organically at phrase endings without obvious volume jumps. Slow releases (`500–1000 ms`) create dramatic, unhurried post-solo surges.
- **INTERDEPENDENCIES:** Inert whenever `PLEX_ATTEN = 0 dB`. Works directly with `PLEX_ATTEN` and `PLEX_THRESH` — deeper attenuation (`>15 dB`) generally benefits from slightly slower `Release` (`250–500 ms`) to sound smooth rather than abrupt.

---

### G. Input Routing, Mix, Output & Bypass

#### `PLEX_INGAIN` (Label: `"Input Gain"`, pid=50)
- **TECHNICAL:** Linear pre-effect wet send level spanning `0` to `100 %` positioned upstream of the Input Envelope Follower, Pre-Delay, Input Diffuser, and FDN matrix — functioning like a console auxiliary send while leaving the parallel dry path unaffected.
- **FUNCTIONAL:** Leave at `100 %` for full normal drive into the Plex engine, or trim back (`50–80 %`) if hot pickups or heavy stacking push internal headroom. Best performance trick: assign an expression pedal or Control Switch to `Input Gain` (`0 %` to `100 %`) to dip chords into a cavernous `Shimmer Verb` wash and pull back to `0 %` so existing tails blossom out naturally while you play crisp dry lines over top!
- **INTERDEPENDENCIES:** Acts upstream of `PLEX_ENVTHRESH` (lowering `Input Gain` lowers detector level into the auto-swell envelope), `PLEX_DECAY`, `PLEX_MSTRLVL`, and `PLEX_MIX`. Pulling `Input Gain` to `0 %` replicates `Bypass Mode = MUTE FX IN` continuously under real-time pedal control.

#### `PLEX_MIX` (Label: `"Mix"`, pid=73)
- **TECHNICAL:** Linear wet/dry blend spanning `0` to `100 %` following Fractal Audio's Mix law: from `0 %` to `50 %`, dry stays at unity (`0 dB`) while wet rises to unity; at `50 %`, dry and wet are equal; from `50 %` to `100 %`, dry attenuates smoothly down to total silence at `100 %` (pure wet).
- **FUNCTIONAL:** In **series** placement, keep below `50 %` to preserve dry pick punch: `12–22 %` for subtle studio `Plex Verb` / `Echo Hall` glue, `25–40 %` for lush ambient leads and `Plex Detune` chorus washes, and `50–80 %` for cavernous shoegaze clouds or `Delay Swell` pads where wet bloom dominates. On a **parallel** wet-only branch alongside a dry shunt, ALWAYS set `Mix = 100 %` (paired with `Kill Dry = ON`) and balance effect depth with `PLEX_LEVEL` or `PLEX_INGAIN`.
- **INTERDEPENDENCIES:** Tightly coupled with `PLEX_KILLDRY` (when `Kill Dry = ON`, dry is stripped regardless of `Mix`, turning `Mix` into a pure wet-level trim), `PLEX_LEVEL`, `PLEX_MSTRLVL`, and `PLEX_BYPASSMODE`. Never run a parallel branch with `Mix < 100 %` and `Kill Dry = OFF`, or duplicate dry audio will leak into the rejoin node causing `+6 dB` jumps and comb filtering.

#### `PLEX_LEVEL` (Label: `"Level"`, pid=74)
- **TECHNICAL:** Linear post-mix master block output trim spanning `-80` to `+20 dB` (unity at `0.0 dB`), scaling the final combined output of the PlexDelay block without altering internal matrix decay, ducking detection, or pitch-shifter headroom.
- **FUNCTIONAL:** In **series** routing, hold near `0.0 dB` (or pull down `-1` to `-2.5 dB` if dense high-mix ambient pads boost apparent loudness over dry rhythm scenes). On a **100%-wet parallel branch**, `Level` becomes your primary console-style wet-return fader (typical sweet spots `-16` to `-6 dB`).
- **INTERDEPENDENCIES:** Interacts closely with `PLEX_BYPASSMODE`: in `MUTE FX IN` and `MUTE FX OUT`, `Level` continues scaling any dry pass-through signal while bypassed (so avoid using `Level` to trim wet intensity in series spillover presets — use `Mix` or `Mstrlvl` instead). Pairs with `Mix = 100 %` and `Kill Dry = ON` for clean parallel routing.

#### `PLEX_PAN` (Label: `"Pan"`, pid=75)
- **TECHNICAL:** Linear output stereo balance control spanning `-100` (hard left) through `0` (centered stereo) to `+100` (hard right), attenuating the opposite channel at the block output stage rather than summing to mono.
- **FUNCTIONAL:** Keep centered at `0` for normal stereo operation. Offset strongly left or right on a parallel wet-only Plex branch to throw an ambient wash or shimmer pad asymmetrically opposite a dry amp or second stereo effect.
- **INTERDEPENDENCIES:** Stacks downstream of `PLEX_PAN1..8`, `PLEX_MSTRPAN`, and `PLEX_SPREAD`. In `MUTE FX IN` and `MUTE FX OUT` bypass modes, `Pan` continues affecting dry pass-through when bypassed.

#### `PLEX_INPUTSELECT` (Label: `"Input Select"`, pid=87)
- **TECHNICAL:** 3-option stereo input-routing selector (`L+R`, `LEFT`, `RIGHT`) determining which incoming channel(s) feed the wet PlexDelay engine.
- **FUNCTIONAL:** Keep at `L+R` for almost all standard rigs so stereo upstream effects (like chorus, dual cabs, or stereo ping-pong delays) feed evenly into the Plex matrix. Choose `LEFT` or `RIGHT` in dual-amp or wet/dry/wet split rigs when you want only one side of a stereo path to drive a dedicated ambient Plex branch.
- **INTERDEPENDENCIES:** Applies at the block front end upstream of `PLEX_INGAIN`, the Input Envelope Follower, and the Dynamic Ducker sidechain. Note that the Plex matrix itself re-spreads output into lush stereo via `Pan 1..8` and `Spread` even when fed a single `LEFT` or `RIGHT` channel.
- **ENUM VALUES:**
  - **`L+R` (ordinal 0):**
    - *TECHNICAL:* Sums or feeds both Left and Right input channels equally into the PlexDelay wet engine.
    - *FUNCTIONAL:* Standard default for mono and stereo presets, capturing full dual-cab or upstream stereo modulation into the FDN matrix.
  - **`LEFT` (ordinal 1):**
    - *TECHNICAL:* Feeds only the Left input channel into the PlexDelay engine, ignoring the Right input channel.
    - *FUNCTIONAL:* Choose in split dual-rig or stereo-separated presets when only the Left amp/signal chain should trigger the Plex wash.
  - **`RIGHT` (ordinal 2):**
    - *TECHNICAL:* Feeds only the Right input channel into the PlexDelay engine, ignoring the Left input channel.
    - *FUNCTIONAL:* Choose in split dual-rig presets when only the Right amp/signal chain should feed the Plex matrix.

#### `PLEX_KILLDRY` (Label: `"Kill Dry"`, pid=95)
- **TECHNICAL:** 2-state dry-path mute switch (`OFF`, `ON`) that removes the internal dry pass-through signal completely regardless of `PLEX_MIX`, converting `Mix` into a pure wet-gain control.
- **FUNCTIONAL:** Keep `OFF` for standard **series** grid placement. Switch `ON` (alongside `Mix = 100 %` and `Bypass Mode = MUTE FX IN` or `MUTE IN`) whenever placing PlexDelay on a **parallel** wet-only row beside a dry shunt — guaranteeing zero duplicate dry bleed or phase-canceling comb filtering even if `Mix` is reduced or automated.
- **INTERDEPENDENCIES:** Overrides the dry portion of `PLEX_MIX`. Essential companion to `Bypass Mode = MUTE FX IN` / `MUTE IN` in parallel wet-only routing, where `Level` (or `Mix`) controls wet return balance cleanly.
- **ENUM VALUES:**
  - **`OFF` (ordinal 0):**
    - *TECHNICAL:* Normal wet/dry operation where `PLEX_MIX` blends dry pass-through and wet matrix output according to Fractal's Mix law.
    - *FUNCTIONAL:* Default for serial signal chains placed directly inline after the Cab or Delay block.
  - **`ON` (ordinal 1):**
    - *TECHNICAL:* Mutes the internal dry signal path completely at all `PLEX_MIX` positions so the block outputs 100% wet audio exclusively.
    - *FUNCTIONAL:* Mandatory safeguard for parallel wet-only branches alongside a dry shunt (and external mixer/wet-dry-wet sends), preventing `+6 dB` dry doubling and comb filtering.

#### `PLEX_BYPASSMODE` (Label: `"Bypass Mode"`, pid=76)
- **TECHNICAL:** 5-option bypass-routing selector (`THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`) controlling how dry pass-through and decaying FDN matrix tails behave when the block is bypassed or switched across scenes.
- **FUNCTIONAL:** Because PlexDelay generates long ambient reverb and shimmer tails, bypass mode choice makes or breaks live scene transitions. Use **`MUTE FX IN`** in series (and in parallel when `Kill Dry = ON` + `Mix = 100 %`) for seamless spillover tails; use **`MUTE IN`** in parallel for guaranteed zero-dry-bleed spillover even if `Kill Dry` is ever turned off; use **`MUTE OUT`** in parallel or **`MUTE FX OUT`** in series for tight rhythmic hard stops. Never use `THRU` on a parallel wet-only row!
- **INTERDEPENDENCIES:** Tightly linked with `PLEX_MIX`, `PLEX_KILLDRY`, `PLEX_LEVEL`, `PLEX_PAN`, and global Spillover settings. In `MUTE FX IN` and `MUTE FX OUT`, `Level` and `Pan` stay active on dry pass-through while bypassed; in `THRU`, bypassing jumps around `Level`/`Pan` and doubles dry level (`+6 dB`) if placed in parallel.
- **ENUM VALUES:**
  - **`THRU` (ordinal 0):**
    - *TECHNICAL:* Routes input straight to output unprocessed upon bypass, disconnecting the wet matrix and bypassing `Level` and `Pan` immediately.
    - *FUNCTIONAL:* Cuts off ambient tails abruptly on bypass. Suitable only in series when you want pure unity bypass with instant tail cutoff; NEVER use on a parallel wet-only branch (causes `+6 dB` dry jump when bypassed).
  - **`MUTE FX OUT` (ordinal 1):**
    - *TECHNICAL:* Silences the wet Plex matrix output instantaneously upon bypass while continuing to pass dry signal through `Level` and `Pan`.
    - *FUNCTIONAL:* Use in series when you want crisp rhythmic stops that chop lush reverb/shimmer tails dead on the downbeat while keeping consistent dry level trim.
  - **`MUTE OUT` (ordinal 2):**
    - *TECHNICAL:* Mutes both dry and wet block outputs instantaneously upon bypass.
    - *FUNCTIONAL:* Best on parallel wet-only branches (`Mix = 100 %`, `Kill Dry = ON`) when you want an immediate hard chop of the ambient cloud with zero dry bleed. Do not use in series unless bypassing should silence your rig.
  - **`MUTE FX IN` (ordinal 3):**
    - *TECHNICAL:* Mutes new signal entering the wet Plex matrix on bypass while leaving the wet output open so ringing tails decay naturally; dry audio continues through `Level` and `Pan` (or stays silent when `Kill Dry = ON`).
    - *FUNCTIONAL:* The go-to spillover mode for **series** routing AND standard **parallel wet-only** setups paired with `Mix = 100 %` + `Kill Dry = ON`, letting huge shimmer and `Plex Verb` tails fade out naturally when switching into dry rhythm scenes.
  - **`MUTE IN` (ordinal 4):**
    - *TECHNICAL:* Mutes both dry and wet inputs entering the block upon bypass while leaving the wet output open so existing tails decay smoothly to silence.
    - *FUNCTIONAL:* Foolproof spillover mode for **parallel wet-only** branches (`Mix = 100 %`, `Kill Dry = ON`), preserving lush tail spillover while guaranteeing zero dry doubling even if `Kill Dry` or `Mix` is later changed.

---

## 4. Interactions Summary

| Interaction Axis | Coupled Controls | Behavior & Practical Rule |
|---|---|---|
| **Delay-Line Count & FM9 CPU** | `PLEX_NUMDLINES` (`2`–`4` → `4`/`6`/`8` lines) → lines `5`–`8` | `2` activates lines `1–4` (~11–12% CPU, e.g., `Econo Shimmer`); `3` activates `1–6`; `4` activates `1–8` (~16–18% CPU, e.g., `Golden Shimmer`). Controls for inactive lines stay visible in the UI but do nothing in DSP. |
| **Algorithm Gating** | `PLEX_BASETYPE` → `SHIFT1..8`, `SHIMMERINTENS`, `DETUNE1..8` | `Plex Delay`, `Plex Detune`, `Plex Verb` gate out `SHIFT1..8` + `SHIMMERINTENS`; `Plex Shift` activates `SHIFT1..8` + `SHIMMERINTENS` and gates out `DETUNE1..8`; `Shimmer Verb` enables all 92 controls simultaneously. |
| **Tempo Override** | `PLEX_TEMPO1..8` → `PLEX_TIME1..8`; `PLEX_LFOTEMPO` → `PLEX_LFORATE` | Any subdivision other than `NONE` overrides the corresponding manual `ms` or `Hz` control. Keep `Tempo 1..8 = NONE` for irrational/Golden Ratio reverb spacing; use musical divisions for rhythmic echoes (`Dissolving 16ths`). |
| **Master Global Scalers** | `MSTRTIME`, `MSTRLVL`, `MSTRPAN`, `MSTRPITCH`, `MSTRDTN` | Proportionally scale all active lines at once while preserving ratios. `Mstrpitch` and `Mstrdtn` are decoupled — sweep `Mstrpitch` (`0%`→`100%` or `+100%`→`-100%`) with an expression pedal for live shimmer morphing without upsetting stereo detune. |
| **Echo → Reverb Morph & Stability** | `DECAY` + `DIFFUSION` (pid=57) + `SIZE` + `DIFFMIX`/`DIFFTIME` (pids 65–66) + `LOWCUT`/`HIGHCUT` | Low matrix `Diffusion` + `Diffmix = 0%` yields crisp discrete taps; high matrix `Diffusion` (`70–100%`) + high `Diffmix` (`60–100%`) + `Size` creates velvety reverb pads. Near `Decay = 60`, trim `High Cut` (`3500–5500 Hz`) and `Low Cut` (`150–300 Hz`) to prevent self-oscillation or mud. |
| **Infinite Freeze** | `PLEX_HOLD` (`OFF`/`STACK`/`HOLD`) → `PLEX_DECAY` | `STACK` freezes feedback infinitely while keeping input open for chord overdubbing; `HOLD` freezes feedback while muting wet input so you can solo dry over the drone. Both override `Decay`. |
| **Auto-Swell vs. Dynamic Ducking** | `ENVTHRESH`/`ENVATTACK`/`ENVRELEASE` vs. `ATTEN`/`THRESH`/`RELEASE` | Complementary stages: the Input Envelope Follower shapes the wet *input* (erasing pick attack for hands-free violin swells); the Dynamic Ducker attenuates the wet *output* while you play so lead picking stays clear and tails bloom in pauses. |
| **Wet Filter & Filter LFO** | `FILTERTYPE` → `FILTERFREQ`/`Q`/`GAIN` + `FLTLFOTYPE`/`FREQ`/`MODFREQ` | `NULL` disables all filter/Filter LFO controls; `Filtergain` applies only to shelves, peaking, and `TILT EQ`. When `Fltlfotype != OFF`, `Filterfreq` and `Fltlfomodfreq` define the sweep bounds (`RANDOM` creates `Sample/Hold Delay`). |
| **Parallel Wet-Only Routing** | `MIX` + `KILLDRY` + `BYPASSMODE` + `LEVEL` | On a parallel row beside a dry shunt: set **`Mix = 100 %`**, **`Kill Dry = ON`**, and **`Bypass Mode = MUTE FX IN`** (or **`MUTE IN`**), then use **`Level`** (`-14` to `-6 dB`) as your wet return fader. Never use `THRU` in parallel. |

---

## 5. Recipes

### Recipe 1: Lush Cathedral Shimmer Pad (Worship & Ambient)
*Inspired by Fractal Audio Blocks Guide & `Golden Shimmer` / `Econo Shimmer` best practices*
- `Type = Shimmer Verb` (or `Econo Shimmer` to save ~6% CPU on busy FM9 presets)
- `Numdlines = 4` (8 lines for maximum luxury; drop to `2` [4 lines] for ~11% CPU live rigs)
- `Decay = 9.5`
- `Diffusion = 85 %` *(matrix diffusion, pid=57)*
- `Size = 75 %`
- `Pre-Delay = 35 ms`
- `Shimmerintens = 6`
- `Shift 1 = 0`, `Shift 2 = 0`, `Shift 3 = 12`, `Shift 4 = 12` (add `Shift 5 = 12`, `Shift 6 = 7`, `Shift 7 = 0`, `Shift 8 = 12` when running 8 lines)
- `Detune 1 = -8`, `Detune 2 = 8`, `Detune 3 = -11`, `Detune 4 = 11`
- `Diffusion = 80 %` *(Input Diffusion, pid=65)*, `Diffusion Time = 65 %`
- `Low Cut = 220 Hz`, `High Cut = 4200 Hz`
- `Mix = 35 %` (Series with `Kill Dry = OFF`, `Bypass Mode = MUTE FX IN`; or Parallel: `Mix = 100 %`, `Kill Dry = ON`, `Level = -9.0 dB`, `Bypass Mode = MUTE FX IN`)
- **WHY:** Pairing two unshifted (`0`) anchor lines with `+12` octave shimmer lines (plus subtle `±8–11` ct micro-detuning) grounds the chord harmony while high Input + Matrix Diffusion and a `4200 Hz` High Cut melt digital octave transients into a warm, cello-like cathedral halo without ice-pick glare.

### Recipe 2: Subtle Ambient Plex Verb Under Lead (Ducked Stereo Halo)
*Inspired by Leon Todd's Axe-Fx III / FM9 Plex Verb tutorials*
- `Type = Plex Verb`
- `Numdlines = 3` (6 delay lines — lush smoothness at moderate FM9 CPU)
- `Decay = 4.2`
- `Diffusion = 90 %` *(matrix diffusion, pid=57)*
- `Size = 55 %`
- `Pre-Delay = 45 ms`
- `Spread = 125 %`
- `Diffusion = 75 %` *(Input Diffusion, pid=65)*, `Diffusion Time = 50 %`
- `Lforate = 0.25 Hz`, `Lfodepth = 18 %`, `LFO Tempo = NONE`
- `Low Cut = 180 Hz`, `High Cut = 4800 Hz`
- `Atten = 10 dB`, `Threshold = -42 dB`, `Release = 250 ms`
- `Mix = 22 %`, `Kill Dry = OFF`, `Bypass Mode = MUTE FX IN`
- **WHY:** `45 ms` of Pre-Delay plus `10 dB` of dynamic ducking (`Release = 250 ms`) clears a pristine window around fast distorted lead notes, then lets a wide, gently modulated (`0.25 Hz`) stereo hall bloom smoothly the instant you sustain a bend or finish a phrase.

### Recipe 3: Hands-Free Swelled Violin / Synth Cloud
*Grounded in Fractal Audio Blocks Guide Input Envelope Follower swell recipe*
- `Type = Delay Swell` (or `Shimmer Verb`)
- `Numdlines = 2` (4 lines) or `4` (8 lines)
- `Decay = 7.5`
- `Diffusion = 92 %` *(matrix diffusion, pid=57)*
- `Diffusion = 100 %` *(Input Diffusion, pid=65)*, `Diffusion Time = 80 %`
- `Envthresh = -70 dB`
- `Envattack = 450 ms`
- `Envrelease = 15 ms`
- `Shimmerintens = 4` (if on `Shimmer Verb`)
- `Low Cut = 160 Hz`, `High Cut = 3800 Hz`
- `Mix = 85 %` (or `100 %` for pure pick-free synth pads), `Bypass Mode = MUTE FX IN`
- **WHY:** The Input Envelope Follower (`-70 dB` threshold, `450 ms` attack, crisp `15 ms` reset) strips away every pick transient hands-free, feeding a velvety swell straight into `100 %` Input Diffusion and long matrix decay for effortless bowed-string pads without touching a volume pedal.

### Recipe 4: Frozen Drone Hold Pad (Parallel Soloing Bed)
*Grounded in Fractal Audio Wiki & Blocks Guide Hold/Stack routing*
- `Type = Ambient Depths` (or `Plex Verb`) — placed on a **parallel** row beside your dry path
- `Numdlines = 3` (6 lines)
- `Decay = 6.0`
- `Diffusion = 95 %` *(matrix diffusion, pid=57)*
- `Size = 68 %`
- `Diffusion = 85 %` *(Input Diffusion, pid=65)*, `Diffusion Time = 70 %`
- `Lforate = 0.18 Hz`, `Lfodepth = 22 %`
- `Low Cut = 150 Hz`, `High Cut = 3400 Hz`
- `Hold = HOLD` (assign Latching Control Switch 1 toggling `OFF` ↔ `HOLD`; use `STACK` instead if you want to overdub multi-chord drones)
- `Mix = 100 %`, `Kill Dry = ON`, `Level = -10.0 dB`, `Bypass Mode = MUTE FX IN`
- **WHY:** High diffusion (`95 %`) and warm `3400 Hz` High Cut turn a captured chord into an organic, non-looping synth pad; engaging `HOLD` locks the pad infinitely while muting the wet input so your dry lead tone stays completely separate, and parallel `Kill Dry = ON` + `Mix = 100 %` guarantees zero dry doubling.

### Recipe 5: 1980s Studio Micro-Detuned Chorus Wash
*Inspired by Eventide H3000 / rack micro-pitch widening in `Plex Detune`*
- `Type = Plex Detune`
- `Numdlines = 2` (4 lines for crisp 80s punch at low CPU)
- `Time 1 = 19 ms`, `Time 2 = 29 ms`, `Time 3 = 43 ms`, `Time 4 = 61 ms` (`Tempo 1..4 = NONE`)
- `Detune 1 = -9`, `Detune 2 = 9`, `Detune 3 = -14`, `Detune 4 = 14`
- `Pan 1 = -100 %`, `Pan 2 = 100 %`, `Pan 3 = -65 %`, `Pan 4 = 65 %`
- `Level 1..4 = 100 %`, `Mstrdtn = 100 %`
- `Decay = 0.85`
- `Diffusion = 35 %` *(matrix diffusion, pid=57)*
- `Diffusion = 20 %` *(Input Diffusion, pid=65)*
- `Low Cut = 120 Hz`, `High Cut = 7500 Hz`
- `Mix = 32 %`, `Kill Dry = OFF`, `Bypass Mode = MUTE FX IN`
- **WHY:** Short, mutually prime delay times (`19/29/43/61 ms`) paired with symmetrical left/right micro-detuning (`±9` and `±14` cents) widen clean arpeggios and 1980s rock leads dramatically across stereo monitors with zero metallic comb ringing or cyclic LFO seasickness.

### Recipe 6: Psychedelic Backward Reverse Shimmer Cloud
*Inspired by `Reverse Oct 4` / `Reverse Plex` + Wet Filter LFO motion*
- `Type = Plex Shift` (or start from `Reverse Oct 4`)
- `Numdlines = 2` (4 lines — lean CPU with crystal clarity)
- `Direction = REVERSE`
- `Splice = 35 ms`
- `Time 1 = 370 ms`, `Time 2 = 599 ms`, `Time 3 = 487 ms`, `Time 4 = 787 ms` (`Tempo 1..4 = NONE`)
- `Shift 1 = 0`, `Shift 2 = 0`, `Shift 3 = 12`, `Shift 4 = 12`
- `Pan 1 = -90 %`, `Pan 2 = 90 %`, `Pan 3 = -55 %`, `Pan 4 = 55 %`
- `Decay = 5.5`, `Diffusion = 65 %`, `Shimmerintens = 5`
- `Filtertype = LOWPASS`, `Filterfreq = 700 Hz`, `Filterq = 1.6`, `Fltlfotype = SINE`, `Fltlfofreq = 0.22 Hz`, `Fltlfomodfreq = 4800 Hz`
- `Low Cut = 180 Hz`, `High Cut = 6000 Hz`, `Mix = 38 %`, `Bypass Mode = MUTE FX IN`
- **WHY:** Generous `35 ms` granular splicing smooths the reverse buffer turnarounds across prime-ratio delay times while a slow `0.22 Hz` sinusoidal low-pass Filter LFO gently breathes brightness in and out of the backward octave cloud.

### Recipe 7: Tempo-Synced Dissolving 16ths Ambient Lead Echo
*Inspired by `Dissolving 16ths` & `Echo Hall`*
- `Type = Plex Delay`
- `Numdlines = 2` (4 lines)
- `Tempo 1 = 1/8`, `Tempo 2 = 1/8 DOT`, `Tempo 3 = 1/4`, `Tempo 4 = 1/16`
- `Pan 1 = -85 %`, `Pan 2 = 85 %`, `Pan 3 = -35 %`, `Pan 4 = 35 %`
- `Level 1 = 100 %`, `Level 2 = 90 %`, `Level 3 = 75 %`, `Level 4 = 65 %`
- `Decay = 3.2`, `Diffusion = 42 %` *(matrix diffusion, pid=57)*
- `Diffusion = 25 %` *(Input Diffusion, pid=65)*, `Diffusion Time = 30 %`
- `Low Cut = 150 Hz`, `High Cut = 4500 Hz`
- `Atten = 6 dB`, `Threshold = -45 dB`, `Release = 180 ms`
- `Mix = 25 %`, `Kill Dry = OFF`, `Bypass Mode = MUTE FX IN`
- **WHY:** Tempo-locked lines fire crisp, interlocking stereo echoes on the first pass (`Input Diffusion = 25 %`), while `42 %` matrix Diffusion progressively smears subsequent repeats into a warm rhythmic wash that glues seamlessly behind melodic phrasing.

---

## 6. Source Discrepancies

1. **`PLEX_NUMDLINES` Encoding (`[2 .. 4]` vs. `4 / 6 / 8` Display):** The authoritative FW 13.00 binary catalog defines `PLEX_NUMDLINES` (pid=1, label `"Numdlines"`) as a 3-step `numeric_enum` spanning `[2 .. 4]`, whereas the Fractal Audio Blocks Guide and FM9-Edit display `Number of Delays` as `4`, `6`, or `8` delay lines. Mathematically, the raw integer represents **stereo delay-line pairs** (`2×2 = 4`, `3×2 = 6`, `4×2 = 8` active lines).
2. **`PLEX_DECAY` Units (Catalog Empty vs. Hardware Seconds):** The FW 13.00 catalog lists `PLEX_DECAY` (pid=56) as unitless `[0.01 .. 60]`; physically on FM9 hardware and in the Blocks Guide, this is Decay Time in **seconds** (`0.01` to `60.0 s`).
3. **Duplicate `"Diffusion"` Catalog Label (`pid=57` vs. `pid=65`):** Both `PLEX_DIFFUSION` (pid=57) and `PLEX_DIFFMIX` (pid=65) carry the display label `"Diffusion"` in the FW 13.00 catalog. `PLEX_DIFFUSION` (pid=57, paired with `Decay`) is **Matrix Diffusion** (internal FDN cross-feedback coupling), whereas `PLEX_DIFFMIX` (pid=65, paired with pid=66 `Diffusion Time`) is **Input Diffusion** (pre-matrix all-pass transient smearing).
4. **`PLEX_MSTRTIME` Range (`[0 .. 100 %]` vs. Legacy Multi-Delay Docs):** Some older Multi-Delay / Blocks Guide references cite `Master Time` spanning `25–400 %` or `10–200 %`; the authoritative FW 13.00 FM9 PlexDelay catalog spans strictly `[0 .. 100 %]` (scaling proportionally down from full programmed `Time 1..8`).
5. **FW 13.00 Algorithm Parameter Gating & Decoupled Pitch/Detune:** Per the FW 13.00 hardware parameter-visibility map, `PLEX_SHIFT1..8` and `PLEX_SHIMMERINTENS` are active on `Plex Shift` and `Shimmer Verb` (inactive on `Plex Delay`, `Plex Detune`, `Plex Verb`), while `PLEX_DETUNE1..8` is inactive on `Plex Shift` and remains visible/active across the other four base types (`Shimmer Verb` keeps all 92 parameters live). Modern Fractal firmware also cleanly decouples `PLEX_MSTRPITCH` from `PLEX_MSTRDTN` (earlier legacy generations coupled pitch and detune scaling).
6. **Abbreviated Catalog Labels vs. FM9-Edit Screen Labels:** Several FW 13.00 catalog display labels are compact internal names (`Numdlines`, `Mstrtime`, `Mstrlvl`, `Mstrpan`, `Mstrpitch`, `Mstrdtn`, `Atten`, `Lforate`, `Lfodepth`, `Envthresh`, `Envattack`, `Envrelease`, `Filtertype`, `Filterfreq`, `Filterq`, `Filtergain`, `Shimmerintens`, `Fltlfotype`, `Fltlfofreq`, `Fltlfomodfreq`) corresponding to human-spaced FM9-Edit screen controls (e.g., *Number of Delays*, *Master Time*, *Master Level*, *Master Pan*, *Master Pitch*, *Master Detune*, *Attenuation*, *LFO Rate*, *LFO Depth*, *Env Threshold*, *Env Attack*, *Env Release*, *Filter Type/Freq/Q/Gain*, *Shimmer Intensity*, *Filter LFO Type/Rate/Mod Freq*).

---

## 7. Sources

- **Tier 1 (Official Fractal Audio Documentation & Wiki):**
  - Fractal Audio Wiki — *Plex Delay block*: `https://wiki.fractalaudio.com/wiki/index.php?title=Plex_Delay_block`
  - Fractal Audio Systems — *Fractal Audio Blocks Guide* (Plex Delay chapter: Algorithm Types, Number of Delays, Diffusion/Input Diffusion, Decay Time, Shimmer Intensity, Master Scalers, Input Envelope Follower, Ducker, Hold/Stack, Filter & Filter LFO): `https://www.fractalaudio.com/downloads/manuals/shared/Fractal-Audio-Blocks-Guide.pdf`
  - Fractal Audio Systems — *FM9 Owner's Manual* (DSP architecture, Spillover, Bypass Modes, Kill Dry, Parallel Routing): `https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf`
- **Tier 2 (Expert Tutorials & Community Engineering Threads):**
  - Fractal Audio Systems Forum — *Plex Delay, CPU Optimization (`Econo Shimmer` ~11% vs. `Golden Shimmer` ~18%), Master Pitch/Detune Decoupling, and Hold/Stack Setup*: `https://forum.fractalaudio.com`
  - Leon Todd — *Axe-Fx III / FM9 Plex Verb Tutorial — Ambient Heaven* (Plex Verb diffusion, pre-delay, modulation, and lead-friendly ducking workflow): `https://www.youtube.com/results?search_query=Leon+Todd+Plex+Verb+Tutorial`
  - Cooper Carter — *Fractal Friday #16: New Fractal Plex Delays!* (walkthrough of factory Plex Delay variants including *Echo Hall*, *Occult Verb*, and *Gritty Shimmer*): `https://www.youtube.com/results?search_query=Cooper+Carter+Fractal+Friday+16+Plex+Delays`
- **Tier 3 (DSP & Reverberation Engineering Reference):**
  - Jean-Marc Jot & Antoine Chaigne (1991), *Digital Delay Networks for Designing Artificial Reverberators* (AES Convention Paper 3030 — unitary cross-coupled FDN matrices, prime/irrational delay-line spacing, and frequency-dependent damping).
