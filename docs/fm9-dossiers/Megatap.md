# FM9 Block Dossier: Megatap (`MEGATAP`) — Firmware 13.00

- **Block Family:** `MEGATAP` (`Megatap`, Grid label `Mega`, Abbreviation `MGT`)
- **Hardware Platform:** Fractal Audio FM9 (Firmware `13.00`)
- **Instances / Channels:** `2` instances, `4` channels per instance
- **Sub-types:** `22` factory procedural templates (`MEGATAP_TYPE`, ordinals `0`–`21`)
- **Controllable Parameters:** `32` controls (authoritative FW 13.00 catalog)
- **System Capabilities:** Supports preset **Spillover** (via `Bypass Mode = MUTE FX IN` / `MUTE IN`); does **not** support Global Blocks; does **not** expose Tempo sync (manual millisecond timing only)

---

## 1. Overview

The **Megatap** block (`MEGATAP`, grid label `Mega`, abbreviation `MGT`) is the FM9's procedural high-density multi-tap delay engine. Rather than editing a handful of individual tap times by hand (as in Ten-Tap or Multitap Delay), Megatap distributes **1 to 64 delay taps** across a **4,000 ms (4.0-second)** delay line using mathematical curve generators (**Shape** + **Alpha** + **Randomize**) for **Time**, **Amplitude**, and **Stereo Pan**. Surrounding that 64-tap core are three studio-grade processors that push the block far beyond conventional delay: a built-in **Input Envelope Follower** (hands-free auto-swell), a **modulated Input Diffuser** (all-pass transient smearing with dedicated LFO Rate/Depth), and a selectable **Feedback Tap** feedback loop (`Fdbktap` 1–32) with wet-path **Low Cut** and **High Cut** filters.

Because you can pack up to 64 randomized, diffused taps into a finite time window with shaped amplitude contours and zero feedback, Megatap seamlessly bridges rhythmic multi-tap delay, stereo auto-panning cascades, ambient pads, reverse reverbs, and classic non-linear gated reverbs — often acting as a creative, lower-CPU alternative to (or dense pre-smear in front of) a Reverb block. Reach for **Megatap** whenever you need accelerating/decelerating "bouncing ball" rhythms, crisp 1980s gated or reverse reflections that cut off cleanly at the last tap, hands-free swelling clouds, or compound overlapping feedback textures that a standard single-line Delay or 10-tap block cannot build.

**Hardware Lineage:** Megatap does not emulate a single stompbox; instead, it generalizes the late-1970s and 1980s digital studio multi-tap and non-linear reflection architecture pioneered by rack processors such as the **AMS RMX16** (*NonLin2* gated reverb and *Reverse* programs), the **Yamaha SPX90** (*Early Reflections*, *Gate Reverb*, and *Reverse Gate* tapped FIR structures), and multi-tap cluster engines in **Lexicon** (224/480L/PCM) and **Eventide** (H3000) studio processors. Early Fractal generations (Axe-Fx Ultra and Axe-Fx II) introduced Megatap as a 2.5-second, 40-tap engine; current-generation architecture expands the delay buffer to 4.0 seconds with up to 64 taps on the FM9/FM3 (and 128 taps on the Axe-Fx III), adding four-quadrant `SIGMOID` and cyclical `SINE`/`COSINE` time curves, `Kill Dry`, and 22 curated factory Types.

**Signal Path (FM9 FW 13.00):**
```text
Stereo Input ─► Input Select (L+R / LEFT / RIGHT)
                  ├─► Dry Path ─────────────────────────────────────────────┐
                  └─► Input Gain (0–100%)                                   │
                        ─► Input Envelope Follower (Thresh/Attack/Release)  │
                        ─► Input Diffuser (Diffusion Mix, Time, LFO)        │
                        ─► Pre-Delay (0–1000 ms)                            │
                        ─► 64-Tap Procedural Delay Line (1–4000 ms)         │
                            • Time: Shape + Alpha + Random                  │
                            • Amp:  Shape + Alpha + Amprand                 │
                            • Pan:  Shape + Alpha + Spread (-200..+200%)    │
                        ─► Feedback Loop (tap index 1–32 × Feedback %)      │
                        ─► Wet Filters (Low Cut 20–2000 Hz, High Cut 200–20k Hz)
                        ─► Wet Tap Master Level (Masterlvl 0–100%)          │
                        └─► Mix / Kill Dry ◄────────────────────────────────┘
                              ─► Output Level (-80..+20 dB) & Pan (-100..+100)
                              ─► Bypass Mode (THRU / MUTE FX OUT / MUTE OUT / MUTE FX IN / MUTE IN)
```

---

## 2. Sub-types

In FW 13.00, **`MEGATAP_TYPE`** provides **22** factory sub-types. Per the authoritative FW 13.00 hardware parameter-visibility map, **all 22 sub-types execute on the same 64-tap procedural Megatap DSP engine and keep all 32 controllable parameters active** (`inactivePids = []`). Selecting a Type loads a curated, factory-voiced combination of tap count, delay span, Pre-Delay, Time/Amp/Pan Shape & Alpha curves, Randomization, Diffusion/LFO, Envelope, Feedback/Feedback Tap, Spread, and Filtering so players can audition dramatically different musical archetypes immediately and then refine every control directly.

1. **Reverb Pre-Swell** (`ordinal="0"`) — A blooming, swell-oriented multi-tap cluster built to sit in front of a Reverb block (or stand alone as a slow-rising pad). Uses high tap density, generous diffusion, and a rising amplitude contour (and/or input envelope auto-swell) to erase sharp pick attacks and push a smooth cloud into downstream ambience. Reach for it for post-rock chords, ambient intros, and volume-pedal-free swells.
2. **Ping-Pong Echo Verb** (`ordinal="1"`) — A hybrid stereo ping-pong delay and diffuse reverberator. Combines alternating left/right panning motion (`SINE`/`COSINE` Pan Shape with wide stereo Spread) and smeared multi-tap reflections so distinct L/R bounces trail smoothly into a reverberant stereo wash. Reach for it when you want wide rhythmic lead echoes that glue into an ambient room without adding a separate Reverb block.
3. **Diffusion Swirl** (`ordinal="2"`) — A liquid, chorused ambient cloud driven by heavy Input Diffusion, active Diffusion LFO Rate/Depth modulation, and sweeping stereo tap panning. Discrete echoes dissolve into a silky, rotating spatial texture with zero metallic ping. Reach for it on clean arpeggios, chorus-soaked ambient beds, and dreamy shoegaze layers.
4. **Decepticons** (`ordinal="3"`) — An aggressive sci-fi/mechanical sound-design voicing referencing transforming synth/robotic FX. Exploits tight tap clustering, pronounced comb-filter resonances, rapid time-curve warps, and modulation/randomization to turn guitar transients into metallic, shifting alien textures. Reach for it for experimental transitions, industrial hooks, and synth-like FX hits.
5. **Reverse Reverb Echo** (`ordinal="4"`) — Classic 1980s reverse-reverb and backward-echo texture descended from the AMS RMX16 *Reverse* and Yamaha SPX90 *Reverse Gate* programs. Pairs dense diffused taps with an `INCREASING` Amplitude Shape (so reflections crescendo into an abrupt cutoff) plus optional regeneration so the reversed bloom echoes back into the mix. Reach for it for shoegaze walls (try placing pre-drive!), psychedelic solos, and dramatic chord swells.
6. **Lazer Zaps** (`ordinal="5"`) — Percussive sci-fi laser/ray-gun pitch-sweep artifacts generated purely from closely spaced, steeply accelerating or decelerating multi-tap bursts (extreme `EXP/LOG` Time Alpha over short delay windows). As inter-tap spacing compresses or expands through the audio-rate comb region, the resonant pitch audibly glides up or down like an analog synth zap. Reach for it for theatrical FX stabs, noise bursts, and staccato rhythmic glitches.
7. **Creaky** (`ordinal="6"`) — An organic, unsettling micro-tap texture evoking creaking hinges, dry wooden rattles, or loose metallic springs. Combines tightly spaced taps with pronounced Time and Amplitude Randomization so reflections stutter unevenly across a narrow time span rather than smoothing into reverb. Reach for it for gritty lo-fi percussion, eerie horror/cinematic sound design, and raw experimental grit.
8. **Tap Verb Plush** (`ordinal="7"`) — A polished, luxurious multi-tap pseudo-reverb engineered for maximum smoothness. Packs high tap density with heavy Input Diffusion, subtle LFO movement, randomized micro-spacing, and warm High Cut damping so individual repeats disappear completely into a plush, velvet-like tail. Reach for it as a musical, studio-grade ambient bed when you want lush depth without discrete echo chatter.
9. **Tap Verb Grit** (`ordinal="8"`) — The deliberately coarser, characterful sibling to *Tap Verb Plush* (featured in John Nathan Cordy's FM3 Megatap exploration). Uses sparser or more articulated tap texture, lighter diffusion, and focused vintage band-limiting to evoke early-1980s grainy digital rack reverbs and textured early reflections. Reach for it when a clean or edge-of-breakup amp (such as an AC20 or Deluxe) needs palpable vintage texture that stands out rather than melting politely into the background.
10. **Bounce** (`ordinal="9"`) — Signature rhythmic "bouncing ball" / spatial scatter effect (showcased in Leon Todd's *Mighty Megatap Delay* walkthrough). Uses curved time spacing (accelerating `EXP/LOG` or `SIGMOID`) and lively stereo panning so echoes ricochet across the left/right image with kinetic momentum; sounds immediately inspiring around 40–50% Mix on clean and crunch chords. Reach for it for animated stereo chordal flourishes and rhythmic ambient punctuation.
11. **Bounce Reverse** (`ordinal="10"`) — The inverted counterpart to *Bounce*: decelerating or reverse-weighted bouncing-ball reflections that start spaced apart or quiet and accelerate/swell backward toward the tail. Reach for it when you want tension-building rhythmic sweeps that pull forward into the next downbeat rather than trailing away conventionally.
12. **Motion Echoes** (`ordinal="11"`) — Articulated, moving multi-tap echoes that retain rhythmic clarity while sweeping continuously across the stereo panorama. Balances moderate tap count and lighter diffusion with expressive Pan Shape/Alpha sweeps and stereo Spread so every repeat feels alive in three-dimensional space. Reach for it on clean picking, ambient funk, and spacious stereo lead lines.
13. **Staccato Spread** (`ordinal="12"`) — Tight, crisp, percussive multi-tap bursts fanned broadly across the stereo field. Keeps Diffusion low and tap decay snappy so palm-muted riffs, funk chanks, and staccato arpeggios explode across left and right channels with pinpoint attack and zero muddy tail. Reach for it on rhythmic grooves where conventional reverb or high-feedback delay would blur the pocket.
14. **Tank Taps** (`ordinal="13"`) — A vintage spring-tank / metallic acoustic-chamber multi-tap reflection pattern inspired by the distinct rhythmic flutter and "drip" of physical spring tanks and small echo chambers. Uses tight tap spacing, resonant band-limited EQ, and lively early reflections to add spring-adjacent splash without needing a Spring Reverb block. Reach for it on surf, garage rock, roots, and quirky retro clean tones.
15. **Serpentine Swells** (`ordinal="14"`) — An undulating, wave-like ambient wash whose loudness and stereo position weave smoothly back and forth like a serpent. Pairs cyclical `SINE`/`COSINE` Amplitude and Pan shapes (plus diffusion and optional envelope attack) so held notes pulse and slither organically across the stereo horizon. Reach for it for cinematic pads, atmospheric bridges, and psychedelic clean arpeggios.
16. **Late Bloomer** (`ordinal="15"`) — A delayed-onset ambient halo that leaves the dry guitar attack completely exposed before blossoming into a lush stereo cloud. Relies on generous Pre-Delay coupled with an `INCREASING` or `UP / DOWN` Amplitude Shape (and/or slow Envelope Attack) to carve clean space around fast picking while rewarding sustained notes with a blooming tail. Reach for it on articulate lead playing and dense mixes where immediate reverb would mask pick definition.
17. **Brute Force Reverb** (`ordinal="16"`) — A pure FIR-style multi-tap reverb synthesis that achieves room/hall density by "brute force" — packing dense, randomized taps across the delay window with smooth decay and diffusion rather than relying on a Feedback Delay Network (FDN) Reverb block. Delivers a distinct, ultra-controlled decay envelope that stops cleanly at `Time` when `Feedback = 0%`. Reach for it to save Reverb-block DSP, build non-traditional spaces, or layer a finite wash under a second reverb.
18. **Megaverb** (`ordinal="17"`) — Massive, cavernous multi-tap super-reverb combining long Delay Time, high tap density, deep modulated Diffusion, and compound Feedback regeneration to generate towering, endless ambient halls. Sits between *Brute Force Reverb* and an infinite Plex/Reverb wash, offering darker, denser spatial grandeur. Reach for it on huge ambient soundscapes, volume-swell intros, and arena-sized clean chord washes.
19. **Gated Reverb** (`ordinal="18"`) — Textbook 1980s non-linear gated reverb (hardware lineage: AMS RMX16 *NonLin2* / Yamaha SPX90 *Gate Reverb*; highlighted by Leon Todd). Uses high tap density, `SIGMOID` or even timing, flat/front-loaded `CONSTANT` amplitude, randomization, and `0%` Feedback so a punchy wall of room reflections holds solid and then slices off abruptly at the end of `Time` without requiring a separate noise gate. Reach for it to fatten 1980s crunch rhythm guitars, huge snare-like stabs, and dramatic clean power chords without tail clutter.
20. **Take Five** (`ordinal="19"`) — Asymmetric, five-beat-inspired rhythmic multi-tap pattern nodding to the classic 5/4 feel of Dave Brubeck's *Take Five*. Uses a disciplined low-to-medium tap count, minimal diffusion, and deliberate time/amplitude shaping to create syncopated rhythmic clusters behind crisp phrasing. Reach for it for jazz-fusion chords, odd-meter rhythmic hooks, and playful syncopated clean arpeggios.
21. **Diffused Ping-Pong Echo** (`ordinal="20"`) — A softer, mix-friendly stereo ping-pong echo whose alternating left-right repeats are pre-smeared through the Input Diffuser. Preserves clear left/right stereo bounce while taking the sharp digital edge off pick transients so repeats tuck effortlessly behind distorted leads or bright cleans. Reach for it as a musical stereo lead delay that fills space without clashing against your dry articulation.
22. **Echo Room** (`ordinal="21"`) — Compact, lively acoustic chamber / reflective room simulation built from short-to-medium Delay Time, randomized multi-tap early reflections, moderate Diffusion, and natural Low/High Cut rolloff. Replicates the immediate wooden/tiled bloom of a real live room rather than a long concert hall. Reach for it to bring sterile direct-recorded amp/cab tones to life or add punchy studio room ambiance to classic rock rhythm tracks.

---

## 3. Parameters

All **32** authoritative FW 13.00 parameters are documented below using their exact catalog `SYMBOL` names, grouped logically by functional panel sections (matching FM9-Edit's Basic/Config, Tap Control, Diffusion, Envelope, and Mix/I/O layout). Note: Where a mined FW 13.00 catalog display label differs from the FM9-Edit screen label, both are stated explicitly (see §6 Source Discrepancies).

### A. Core Delay, Type & Filtering (Basic / Config)

#### `MEGATAP_TYPE` (Label: `"Type"`, pid=28)
- **TECHNICAL:** 22-option discrete subtype selector (`0`–`21`, `Reverb Pre-Swell` through `Echo Room`) that loads factory-voiced procedural templates onto the shared 64-tap Megatap DSP engine. All 32 controllable parameters remain active across all 22 types.
- **FUNCTIONAL:** Always select `Type` first when building a patch. Because programming 64 procedural taps from scratch involves balancing Time/Amp/Pan curves, Diffusion, Randomization, and Feedback simultaneously, picking the closest factory archetype (*Gated Reverb*, *Bounce*, *Tap Verb Plush*, *Reverse Reverb Echo*, *Brute Force Reverb*, etc.) gets you 80% of the way to the target texture immediately, leaving you free to fine-tune `Time`, `Numtaps`, `Mix`, and `Low/High Cut`.
- **INTERDEPENDENCIES:** Changing `Type` overwrites the block's procedural tap-shaping, diffusion, envelope, and filter settings with the newly chosen template's defaults; always pick `Type` before dialing individual parameters or attaching modifiers.

#### `MEGATAP_MASTERLVL` (Label: `"Masterlvl"`, pid=1)
- **TECHNICAL:** Linear wet tap-bus level scaler spanning `0` to `100 %` (FM9-Edit Basic-page *Master Level*, default `~56.4 %`, approx. `-5 dB`). Scales the combined amplitude of all summed delay taps inside the wet engine prior to the Mix and Output Level stage.
- **FUNCTIONAL:** Acts as internal wet-headroom trim when dense tap counts (`Numtaps = 48–64`) or high `Feedback` cause summed reflections to stack loudly or push internal headroom. At `0 %`, the wet tap array is silent (dry signal still passes per `Mix`); at `50–70 %`, 16–64 taps balance cleanly against the dry signal without overloading; up to `100 %` provides maximum wet tap punch for sparse low-tap rhythmic patterns (`Numtaps = 4–12`) or heavy attenuation curves. You can also attach an expression pedal or LFO modifier here for dynamic wet-array swells.
- **INTERDEPENDENCIES:** Stacks multiplicatively with `MEGATAP_INGAIN`, `MEGATAP_AMPSHAPE`/`MEGATAP_AMPALPHA`, `MEGATAP_MIX`, and `MEGATAP_LEVEL`. Distinct from `MEGATAP_LEVEL` (pid=18, `-80` to `+20 dB`), which scales the entire block's final output (wet + dry in series). Lower `Masterlvl` (e.g., `40–55 %`) when raising `Numtaps` toward `64` with `Ampshape = CONSTANT` so wet loudness stays consistent.

#### `MEGATAP_TIME` (Label: `"Release Time"`, pid=2 — FM9-Edit: *Delay Time* / *Time*)
- **TECHNICAL:** Linear delay-span control from `1` to `4000 ms` (default `2000 ms`). Sets the exact delay time of the **final tap** (`tap N`, where `N = Numtaps`) relative to the end of `Predelay`; all preceding taps (`1 .. N-1`) are mathematically distributed between `0 ms` (post-Pre-Delay) and `MEGATAP_TIME`. *(Catalog label quirk: labeled `"Release Time"` in the FW 13.00 catalog extract, but physically controls the Megatap master Delay Time; see §6.)*
- **FUNCTIONAL:** Governs the overall length and physical feel of the multi-tap pattern. Very short spans (`10–120 ms`) with high tap counts produce metallic comb filters, laser zaps, tight doubling, or tiny room slaps. Medium spans (`250–600 ms`) create classic 1980s gated reverbs (*Gated Reverb* around `350–500 ms`), echo rooms, and punchy reverse bursts. Long spans (`1000–4000 ms`) open up spacious bouncing-ball cascades, expansive *Brute Force* / *Megaverb* halls (`1800–3200 ms`), and multi-second cinematic swells.
- **INTERDEPENDENCIES:** Works strictly in manual milliseconds — Megatap has **no Tempo sync** control. Interacts directly with `MEGATAP_NUMTAPS` (effective average tap spacing is `Time / Numtaps`, so doubling `Time` halves perceived echo density unless you increase `Numtaps` or `Diffusion`), `MEGATAP_TIMESHAPE` + `MEGATAP_TIMEALPHA` (which warp where intermediate taps fall within `0 .. Time`), and `MEGATAP_PREDELAY` (total time to the final tap from dry input is `Predelay + Time`).

#### `MEGATAP_NUMTAPS` (Label: `"Numtaps"`, pid=3)
- **TECHNICAL:** Integer selector (`numeric_enum`) from `1` to `64` (default `16`) setting the exact number of discrete read taps active along the 4,000 ms delay buffer. (FM9/FM3 caps at 64 taps; Axe-Fx III extends to 128.)
- **FUNCTIONAL:** Controls echo **density** — the single biggest lever separating rhythmic delay from pseudo-reverb. Low counts (`1–12`) produce clearly audible, articulated individual echoes (single slapback at `1`, syncopated *Take Five* or *Ping-Pong* cascades at `5–12`). Mid counts (`16–32`) yield animated bouncing-ball ripples, rhythmic stutters, and grainy early-digital vintage reverb textures (*Tap Verb Grit*, *Bounce*). High counts (`48–64`) pack reflections closely enough — especially with `Random` and `Diffusion` — to fuse into seamless, dense *Gated Reverb*, *Reverse Reverb*, *Tap Verb Plush*, and *Brute Force Reverb* clouds.
- **INTERDEPENDENCIES:** Directly sets the resolution of `Time`, `Amp`, and `Pan` Shape curves (complex multi-cycle `SINE`/`COSINE` curves need higher `Numtaps` — at least `16–32+` — to resolve smoothly without aliasing). Interacts with `MEGATAP_TIME` (density = `Numtaps / Time`), `MEGATAP_MASTERLVL` (more active taps sum louder, often needing lower `Masterlvl`), and `MEGATAP_FDBKTAP` (which selects the tap index `1..32` feeding back into the delay input).

#### `MEGATAP_PREDELAY` (Label: `"Predelay"`, pid=4)
- **TECHNICAL:** Linear pre-delay buffer spanning `0` to `1000 ms` (default `0 ms`), inserted upstream of the 64-tap array to delay the entire Megatap reflection pattern uniformly without altering internal tap spacing.
- **FUNCTIONAL:** Separates your dry pick attack from the onset of the dense tap cluster — essential whenever Megatap behaves like a reverb or pad. At `0 ms`, reflections begin immediately on top of the dry note (ideal for instant slap/room thickening or tight comb FX). Settings of `20–80 ms` add studio-reverb clarity and perceived room size (*Echo Room*, *Tap Verb Plush*, *Brute Force Reverb*), letting fast picking cut cleanly before the halo blooms. Longer settings (`150–400 ms`) produce dramatic call-and-response separation — Leon Todd recommends `150–200 ms` on *Gated Reverb* so you hear a dry chord strike cleanly before the explosive gated burst hits and chops off, while *Late Bloomer* pushes Pre-Delay further for delayed ambient washes.
- **INTERDEPENDENCIES:** Adds directly onto every tap's arrival time (`actual_tap_time = Predelay + tap_curve_time`), so the final tap arrives at `Predelay + MEGATAP_TIME` (up to 5,000 ms total). When `MEGATAP_FEEDBACK > 0%`, the feedback tap point occurs after Pre-Delay, lengthening the effective regeneration cycle.

#### `MEGATAP_FEEDBACK` (Label: `"Feedback Tap"`, pid=24 — FM9-Edit: *Feedback*)
- **TECHNICAL:** Linear regeneration level control spanning `0` to `100 %` (default `0.0 %`). Sets how much signal tapped from the tap index chosen by `MEGATAP_FDBKTAP` is routed back into the delay input. *(Catalog label quirk: labeled `"Feedback Tap"` in the FW 13.00 catalog extract, but physically controls the Feedback percentage; see §6.)*
- **FUNCTIONAL:** At `0 %` (default), Megatap is strictly **finite and deterministic**: the 1–64 taps play through once and stop dead — essential for crisp *Gated Reverb*, clean *Reverse Reverb*, and *Staccato Spread* bursts that never muddy the next chord. Low-to-moderate values (`15–40 %`) repeat the entire tap pattern 1–3 times for natural echo decay (*Diffused Ping-Pong Echo*, *Motion Echoes*). High values (`50–80 %`) turn the multi-tap cluster into a towering, endlessly evolving ambient wash (*Megaverb*, *Diffusion Swirl*). Near `90–100 %`, the block approaches or enters self-oscillation — handle carefully with `Low Cut`/`High Cut` and `Masterlvl`.
- **INTERDEPENDENCIES:** Directly coupled to `MEGATAP_FDBKTAP` (if `Feedback = 0%`, `Fdbktap` has no audible effect). When `Fdbktap < Numtaps`, even moderate Feedback (`35–55 %`) compounds rapidly because new feedback passes overlap the still-playing tail of the first pass. High Feedback amplifies the cumulative tone shaping of `MEGATAP_LOWCUT` and `MEGATAP_HICUT` on every regeneration cycle and interacts with `MEGATAP_INGAIN` and `MEGATAP_BYPASSMODE` (`MUTE FX IN` lets feedback tails spill over smoothly).

#### `MEGATAP_FDBKTAP` (Label: `"Fdbktap"`, pid=25 — FM9-Edit: *Feedback Tap*)
- **TECHNICAL:** Discrete integer selector (`numeric_enum`) from `1` to `32` (default `16`) specifying **which tap number** in the sequence supplies the feedback loop routed back to the delay input. (In FW 13.00 FM9 catalog, capped at `32` even when `Numtaps` extends up to `64`.)
- **FUNCTIONAL:** Determines the **rhythm and density of regeneration**. Per the Fractal Blocks Guide: setting `Fdbktap` equal to `Numtaps` (when `Numtaps <= 32`) lets the entire tap pattern complete before repeating cleanly in succession. Setting `Fdbktap` to a **lower** tap index than `Numtaps` triggers feedback *early*, so the second cycle begins overlapping before the first pattern finishes — generating compound, dense, interlocking polyrhythms (with low diffusion) or lush, thickening reverb-like clouds (with high diffusion). Setting `Fdbktap = 1–4` with tight spacing creates metallic, flanging, or comb-resonant feedback streaks.
- **INTERDEPENDENCIES:** Inert whenever `MEGATAP_FEEDBACK = 0 %`. Directly governed by `MEGATAP_NUMTAPS` and `MEGATAP_TIMESHAPE`/`MEGATAP_TIMEALPHA` (the actual millisecond loop interval is the delay time of tap `Fdbktap`, so warping `Time Shape`/`Time Alpha` also shifts the feedback cycle time!). Because FW 13.00 caps `Fdbktap` at `32`, any patch with `Numtaps > 32` and `Feedback > 0 %` automatically produces overlapping compound regeneration.

#### `MEGATAP_LOWCUT` (Label: `"Low Cut Frequency"`, pid=26)
- **TECHNICAL:** Logarithmic high-pass filter on the wet signal path spanning `20` to `2000 Hz` (default `20.0 Hz`, effectively wide open), attenuating low frequencies below the cutoff corner to keep dense tap sums and feedback tails clear of sub-bass mud.
- **FUNCTIONAL:** At `20–60 Hz`, full low-end weight passes through (useful only on clean solo ambient pads where deep sub-warmth is desired). Raising `Low Cut` to `100–200 Hz` (Leon Todd recommends `~100 Hz` on *Gated Reverb*) immediately tightens crunch/high-gain tones and stops low-string palm mutes from turning a 64-tap wash into booming mud. Pushing higher (`250–600 Hz`) carves out an airy, shimmering ambient halo that floats cleanly above the dry guitar's body; `800–2000 Hz` creates thin, lo-fi radio/telephone echoes or wispy high-register shimmer beds.
- **INTERDEPENDENCIES:** Applies to the wet path only (never thins your dry guitar tone). Interacts strongly with `MEGATAP_FEEDBACK` and `MEGATAP_NUMTAPS`: dense 48–64 tap washes and high feedback accumulate low-mid energy rapidly, requiring higher `Low Cut` (`150–300 Hz`) than sparse 8-tap echoes. Pairs with `MEGATAP_HICUT` to form a bandpass window for the wet cloud.

#### `MEGATAP_HICUT` (Label: `"High Cut Frequency"`, pid=27)
- **TECHNICAL:** Logarithmic low-pass filter on the wet signal path spanning `200` to `20000 Hz` (default `~6100 Hz`), attenuating treble above the cutoff corner to tame brittle digital transients and control brightness across the tap array.
- **FUNCTIONAL:** At `12000–20000 Hz`, echoes stay razor-sharp and hi-fi (great for glassy clean *Staccato Spread* or bright ping-pong sparkles, though potentially fizzy with distorted amps). The musical sweet spot for most guitar tones sits between `3500` and `6500 Hz`, softening sharp pick clicks so the wet wash sits warmly behind dry articulation. Pulling down to `1500–3000 Hz` creates dark, tape-like, vintage-analog warmth (*Tap Verb Grit*, dark *Megaverb* pads) that never competes with cymbals or vocals; `200–800 Hz` yields muffled underwater/subterranean rumbles.
- **INTERDEPENDENCIES:** Wet path only. Interacts closely with `MEGATAP_DIFFMIX` (high diffusion plus bright `High Cut > 10 kHz` can expose subtle hiss or bright metallic sheen, while `3500–5500 Hz` yields velvety warmth), `MEGATAP_FEEDBACK` (darkening prevents bright feedback buildup), and `MEGATAP_LOWCUT`.

---

### B. Procedural Tap Control (Time, Amplitude & Pan Curves)

#### `MEGATAP_TIMESHAPE` (Label: `"Shape"`, pid=5 — FM9-Edit: *Time Shape*)
- **TECHNICAL:** Four-option mathematical transfer-function selector (`EXP/LOG`, `SIGMOID`, `COSINE`, `SINE`; default `EXP/LOG`) mapping normalized tap index `1 .. Numtaps` onto tap delay times within `0 .. MEGATAP_TIME`.
- **FUNCTIONAL:** Defines the **rhythmic pacing and density distribution** across the delay window — whether taps march steadily, accelerate like a dropped bouncing ball, bunch at the edges, or cluster into repeating rhythmic waves.
- **INTERDEPENDENCIES:** Directly paired with `MEGATAP_TIMEALPHA` (which bends or sets the cycle count of the chosen curve) and `MEGATAP_RANDOM` (which jitters the computed tap times). Also affects the exact millisecond position of `MEGATAP_FDBKTAP`.
- **ENUM VALUES:**
  - **`EXP/LOG`** (`ordinal="0"`):
    - *Technical:* Exponential/logarithmic power curve — linear/evenly spaced at `Timealpha = 50%`, compressed toward one end below `50%` and expanded/compressed toward the opposite end above `50%`.
    - *Functional:* The most versatile default shape. Keep `Timealpha = 50%` for metronomic, evenly spaced echoes (*Diffused Ping-Pong Echo*, *Take Five*); drop below `50%` or push above `50%` for classic accelerating/decelerating "bouncing ball" bursts (*Bounce*, *Bounce Reverse*, *Lazer Zaps*) or early-reflection-dense rooms.
  - **`SIGMOID`** (`ordinal="1"`):
    - *Technical:* Four-quadrant S-curve transfer function smoothly transitioning from standard Sigmoid (dense at start and end, sparser in the middle) through linear (`50%`) to inverse Sigmoid (sparse at ends, dense in the middle).
    - *Functional:* Ideal for non-linear reverbs and natural acoustic envelopes — highlighted by Leon Todd for *Gated Reverb* and *Bounce* because it gives an organic density curve that swells and tapers smoothly without sounding mathematically rigid.
  - **`COSINE`** (`ordinal="2"`):
    - *Technical:* Cyclical cosine-wave timing modulation across the tap array where `Timealpha` selects between `1` and `8` full wave periods. Starts at a cosine peak/trough phase (`0°`), creating periodic clusters and gaps along the timeline.
    - *Functional:* Generates pulsing, grouped rhythmic waves and stuttering multi-tap "beats" that breathe in and out across long delay spans (`1500–4000 ms`), great for experimental rhythmic pads and undulating echoes.
  - **`SINE`** (`ordinal="3"`):
    - *Technical:* Cyclical sine-wave timing modulation (`90°` phase-shifted relative to `COSINE`) where `Timealpha` controls `1` to `8` wave periods across the active taps.
    - *Functional:* Similar rhythmic clustering and breathing wave spacing to `COSINE`, but starting at zero-crossing phase for a smoother initial entry into the first cluster — useful for *Serpentine Swells* and rolling polyrhythmic delay cascades.

#### `MEGATAP_TIMEALPHA` (Label: `"Timealpha"`, pid=6 — FM9-Edit: *Time Alpha*)
- **TECHNICAL:** Continuous curve-shaping parameter spanning `0` to `100 %` (linear taper) that governs curvature/acceleration for `EXP/LOG` and `SIGMOID`, or sets the number of wave periods (`1` to `8` cycles) for `COSINE` and `SINE`.
- **FUNCTIONAL:** For `EXP/LOG` and `SIGMOID`, **`50 %` is the neutral center** where all taps are spaced evenly across `MEGATAP_TIME` (equivalent to `1.00` in legacy Fractal documentation). Turning `Timealpha` **below `50 %`** compresses inter-tap spacing progressively (accelerating bursts or early-bunched reflections); turning it **above `50 %`** expands spacing progressively (decelerating echoes or late-bunched density). On `COSINE` and `SINE`, sweeping `0` → `100 %` steps from `1` slow undulating density wave up to `8` rapid rhythmic tap clusters across the delay span.
- **INTERDEPENDENCIES:** Interpretation is strictly gated by `MEGATAP_TIMESHAPE` (curvature vs. wave-period count). Higher `MEGATAP_NUMTAPS` (`32–64`) is needed to smoothly hear high-cycle `COSINE`/`SINE` settings (`Timealpha > 60%`); with very low tap counts (`< 8`), extreme `Timealpha` can bunch taps tightly enough to trigger audible comb filtering.

#### `MEGATAP_RANDOM` (Label: `"Random"`, pid=11 — FM9-Edit: *Time Randomize*)
- **TECHNICAL:** Linear tap-timing jitter control spanning `0` to `100 %` (`rawMax = 0.5, scale = 200`, applying up to ±50% pseudo-random displacement relative to each tap's nominal mathematically computed delay time).
- **FUNCTIONAL:** The secret weapon for turning robotic digital multi-taps into **organic acoustic rooms and smooth reverbs**. At `0 %`, taps land on exact mathematical intervals — crisp for rhythmic *Bounce* or *Take Five*, but prone to metallic "ringing" comb-filter pitch when packed densely at short times. Dialing `15–40 %` breaks up periodicity instantly, transforming dense taps into lush, natural *Gated Reverb*, *Echo Room*, and *Brute Force Reverb* reflections. High values (`60–100 %`) produce irregular, scattered, *Creaky* or avant-garde rhythmic stumbles.
- **INTERDEPENDENCIES:** Works alongside `MEGATAP_AMPRAND` (time jitter + level jitter together eliminate metallic resonance far better than either alone) and `MEGATAP_DIFFMIX` (combining `25–45 %` `Random` with moderate `Diffusion` creates reverb-quality tails even at lower Diffusion settings). Has minimal audible impact when `Numtaps = 1`.

#### `MEGATAP_AMPSHAPE` (Label: `"Ampshape"`, pid=7 — FM9-Edit: *Amp Shape*)
- **TECHNICAL:** Seven-option amplitude-envelope generator (`CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `COSINE`, `SINE`; default `DECREASING`) assigning relative gain weights across taps `1 .. Numtaps`.
- **FUNCTIONAL:** Sculpting the **dynamic contour** of the multi-tap sequence without touching Feedback — letting Megatap mimic traditional decaying echoes, flat 1980s gated reverbs, backward-swelling reverse reverbs, breathing pads, or rhythmic tremolo-like waves.
- **INTERDEPENDENCIES:** Paired directly with `MEGATAP_AMPALPHA` (which controls the curve steepness/skew or wave cycles, and is largely flat/neutral under `CONSTANT`) and perturbed by `MEGATAP_AMPRAND`. Combines multiplicatively with `MEGATAP_MASTERLVL`.
- **ENUM VALUES:**
  - **`CONSTANT`** (`ordinal="0"`):
    - *Technical:* Assigns uniform equal amplitude across all active taps `1 .. Numtaps` (flat rectangular envelope).
    - *Functional:* Essential for **Gated Reverb** (a flat wall of reflections that cuts off abruptly at tap `N`) and hard, machine-gun rhythmic bursts (*Staccato Spread*) where every repeat hits at identical loudness.
  - **`INCREASING`** (`ordinal="1"`):
    - *Technical:* Monotonically ramps tap gain upward from quiet early taps to maximum level at the final tap `N`.
    - *Functional:* The foundation of **Reverse Reverb Echo**, **Reverb Pre-Swell**, and **Late Bloomer** — creates a sucking, backward-tape crescendo that swells smoothly and chops off cleanly at peak volume.
  - **`DECREASING`** (`ordinal="2"`):
    - *Technical:* Default curve; monotonically tapers tap gain downward from loudest at tap `1` toward quietest at tap `N`.
    - *Functional:* Produces natural, organic echo decay and realistic acoustic room/hall tail falloff (*Tap Verb Plush*, *Echo Room*, *Brute Force Reverb*, *Diffused Ping-Pong Echo*) even with `Feedback = 0%`.
  - **`UP / DOWN`** (`ordinal="3"`):
    - *Technical:* Unimodal arch envelope — taps start quiet, rise to a peak in the middle of the tap sequence, and taper back down to quiet by tap `N`.
    - *Functional:* Builds a smooth, self-contained "breathing" ambient swell that stays out of the way of your dry pick attack, blooms softly in the middle, and dissolves gracefully with no abrupt cutoff (*Late Bloomer*, ambient pads).
  - **`DOWN / UP`** (`ordinal="4"`):
    - *Technical:* Inverted trough envelope — taps start loud at tap `1`, dip to a quiet valley in the middle, and swell back up loudly toward the final tap `N`.
    - *Functional:* Creates dramatic double-impact spatial effects: an immediate front-loaded reflection cluster, a brief pocket of breathing room, and a surprising reverse-like resurgence at the tail end.
  - **`COSINE`** (`ordinal="5"`):
    - *Technical:* Cyclical cosine amplitude modulation across taps `1 .. Numtaps`, beginning at a loud crest and oscillating between peaks and troughs at a frequency set by `Ampalpha`.
    - *Functional:* Imparts rhythmic pulsing, tremolo-like accents, or repeating wave surges across long tap trains (*Serpentine Swells*, rhythmic synth-pad echoes).
  - **`SINE`** (`ordinal="6"`):
    - *Technical:* Cyclical sine amplitude modulation (`90°` phase-shifted from `COSINE`), rising smoothly from a softer onset through periodic crests and valleys governed by `Ampalpha`.
    - *Functional:* Creates smoother, less front-heavy undulating swells than `COSINE` — ideal for hypnotic, breathing ambient clouds and undulating *Motion Echoes*.

#### `MEGATAP_AMPALPHA` (Label: `"Ampalpha"`, pid=8 — FM9-Edit: *Amp Alpha*)
- **TECHNICAL:** Linear curve-shaping parameter spanning `0` to `100 %` controlling the curvature/steepness (concave vs. linear vs. convex taper) for `INCREASING`, `DECREASING`, `UP / DOWN`, and `DOWN / UP`, or the oscillation rate/cycles for `COSINE` and `SINE`.
- **FUNCTIONAL:** Shapes how fast a fade drops or how dramatically a swell blooms. On `DECREASING`, lower vs. higher `Ampalpha` shifts between a gentle, lingering room tail and a steep exponential drop that highlights only the earliest taps. On `INCREASING` (*Reverse Reverb*), pushing `Ampalpha` tunes how suddenly the backward swell surges right before cutoff (`60–80 %` gives a classic late-blooming reverse "suck"). On `SINE`/`COSINE`, higher values pack more volume pulses into the tap span for faster rhythmic undulations.
- **INTERDEPENDENCIES:** Directly gated by `MEGATAP_AMPSHAPE` (has minimal/no curve-shaping effect when `Ampshape = CONSTANT`). Interacts with `MEGATAP_MASTERLVL` (steeply attenuated curves reduce average wet loudness, which can be compensated with `Masterlvl`) and `MEGATAP_AMPRAND`.

#### `MEGATAP_AMPRAND` (Label: `"Amprand"`, pid=30 — FM9-Edit: *Amp Randomize*)
- **TECHNICAL:** Linear amplitude-jitter control spanning `0` to `100 %` (`rawMax = 0.5, scale = 200`, perturbing each tap's gain by up to ±50% around the level computed by `Ampshape`/`Ampalpha`).
- **FUNCTIONAL:** Breaks up uniform, synthetic-sounding reflection envelopes. At `0 %`, tap levels trace the mathematical curve exactly (best for clean rhythmic figures like *Take Five* or *Diffused Ping-Pong Echo*). Moderate values (`15–40 %`) add subtle acoustic irregularity to *Gated Reverb*, *Echo Room*, and *Brute Force Reverb* so reflections feel like a real room's uneven wall absorption. High values (`60–100 %`) create choppy, sputtering, *Creaky* lo-fi textures and randomized rhythmic accents.
- **INTERDEPENDENCIES:** Complements `MEGATAP_RANDOM` (Time Randomize): pairing `20–35 %` `Amprand` with `20–40 %` `Random` eliminates metallic digital sheen on dense multi-tap reverbs.

#### `MEGATAP_PANSHAPE` (Label: `"Panshape"`, pid=9 — FM9-Edit: *Pan Shape*)
- **TECHNICAL:** Seven-option stereo spatial-trajectory selector (`CONSTANT`, `INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`, `COSINE`, `SINE`; default `CONSTANT`) computing the base left-to-right pan coordinate of each tap `1 .. Numtaps`.
- **FUNCTIONAL:** Choreographs how echoes travel across the stereo soundstage — from rock-solid fixed placement to sweeping left-to-right trails, returning arcs, or textbook alternating ping-pong bounces.
- **INTERDEPENDENCIES:** Directly paired with `MEGATAP_PANALPHA` (static position under `CONSTANT`; sweep depth/rate under moving shapes) and modified by `MEGATAP_SPREAD` (`Spread = 0%` gives `Panshape`/`Panalpha` pure, unmodified control; non-zero `Spread` widens/relocates taps across stereo). Only audible in stereo monitoring/routing (collapses if summed to mono downstream).
- **ENUM VALUES:**
  - **`CONSTANT`** (`ordinal="0"`):
    - *Technical:* Places all taps at a single fixed stereo pan coordinate set directly by `Panalpha` (`0%` = hard left, `50%` = center, `100%` = hard right), prior to any `Spread` offset.
    - *Functional:* Default setting for stable, anchored wet placement (centered echoes or hard-panned asymmetric wet beds) — or pair with non-zero `Spread` to widen taps symmetrically around center without directional drift.
  - **`INCREASING`** (`ordinal="1"`):
    - *Technical:* Sweeps tap pan positions progressively from left toward right across taps `1 .. Numtaps` at a curve/rate scaled by `Panalpha`.
    - *Functional:* Creates a cinematic one-way stereo glide where echoes launch on the left speaker and march steadily across to the right — ideal for *Motion Echoes* and dramatic ambient chord tails.
  - **`DECREASING`** (`ordinal="2"`):
    - *Technical:* Mirror trajectory of `INCREASING`, sweeping tap pan positions progressively from right toward left across taps `1 .. Numtaps`.
    - *Functional:* Produces a right-to-left stereo sweep; great for balancing an asymmetric mix or pairing two Megatap blocks in parallel with opposing `INCREASING` and `DECREASING` sweeps for an X-shaped stereo bloom.
  - **`UP / DOWN`** (`ordinal="3"`):
    - *Technical:* Triangular stereo arc sweeping taps from left toward right across the first half of the sequence and returning back toward left across the second half.
    - *Functional:* Produces a single out-and-back panoramic arc across the echo burst so wide stereo movement naturally resolves back to its starting side by the tail.
  - **`DOWN / UP`** (`ordinal="4"`):
    - *Technical:* Inverted triangular stereo arc sweeping from right toward left through the midpoint and swinging back toward right by the final tap.
    - *Functional:* Opposite-side out-and-back motion to `UP / DOWN`; useful for contrasting scenes or layering dual parallel Megatap blocks.
  - **`COSINE`** (`ordinal="5"`):
    - *Technical:* Smooth cyclical cosine panning oscillation starting at a stereo extreme and swinging back and forth across left and right at a cycle rate scaled by `Panalpha`.
    - *Functional:* Delivers lush, swaying stereo motion starting immediately wide on the first tap — great for *Serpentine Swells* and oscillating ping-pong beds.
  - **`SINE`** (`ordinal="6"`):
    - *Technical:* Smooth cyclical sine panning oscillation (`90°` phase-shifted from `COSINE`, launching near center) whose oscillation rate is scaled by `Panalpha`; at maximum `Panalpha` (`100%`), consecutive taps alternate hard left and hard right.
    - *Functional:* The canonical Fractal ping-pong setting: per the Fractal manual, **`Panshape = SINE` + `Panalpha = 100%`** produces textbook alternating left-right bouncing echoes (*Ping-Pong Echo Verb*, *Diffused Ping-Pong Echo*, *Bounce*), while moderate `Panalpha` (`20–50%`) gives a gentle, hypnotic stereo sway.

#### `MEGATAP_PANALPHA` (Label: `"Panalpha"`, pid=10 — FM9-Edit: *Pan Alpha*)
- **TECHNICAL:** Linear spatial scaling control spanning `0` to `100 %` that acts as a direct static left-to-right pan knob (`0%` left, `50%` center, `100%` right) when `Panshape = CONSTANT`, or controls sweep intensity, curvature, and oscillation speed/cycles for all moving `Panshape` options.
- **FUNCTIONAL:** Under `CONSTANT`, keep at `50 %` for centered repeats or offset left/right for asymmetric stereo placement. Under `INCREASING`/`DECREASING`/`UP / DOWN`/`DOWN / UP`, lower values produce a subtle, narrow drift while higher values widen and accelerate the stereo sweep. Under `SINE`/`COSINE`, moderate values (`25–50 %`) create slow panoramic weaving (*Serpentine Swells*), while pushing to **`100 %`** flips consecutive taps left-right-left-right for classic hard ping-pong (*Ping-Pong Echo Verb*, *Diffused Ping-Pong Echo*).
- **INTERDEPENDENCIES:** Role changes completely depending on `MEGATAP_PANSHAPE` (`CONSTANT` = static pan vs. moving shapes = trajectory rate/depth). Interacts closely with `MEGATAP_SPREAD` (`Spread = 0%` preserves pure `Panalpha` mapping; non-zero `Spread` adds stereo relocation/widening on top) and `MEGATAP_NUMTAPS`.

#### `MEGATAP_SPREAD` (Label: `"Spread"`, pid=29 — FM9-Edit: *Spread* / *Stereo Spread*)
- **TECHNICAL:** Bipolar stereo-width and tap-redistribution control spanning `-200` to `+200 %` (linear taper). Uniquely in Megatap (per the Fractal Audio Blocks Guide), **`0.0 %`** gives `Panshape` and `Panalpha` absolute, direct control over each tap's stereo placement; positive (`> 0 %`) and negative (`< 0 %`) values dynamically relocate, spread, and (at extreme ±100% to ±200%) fold/invert or psychoacoustically widen taps across the stereo panorama.
- **FUNCTIONAL:** Leave at **`0 %`** when you want strict, predictable panning trajectories drawn solely by `Panshape` and `Panalpha` (e.g., clean left-to-right sweep or pure sine ping-pong). Dial positive values (`+50 %` to `+150 %`) to spray dense multi-tap clusters (*Brute Force Reverb*, *Staccato Spread*, *Gated Reverb*) wide across the stereo field even when `Panshape = CONSTANT`. Negative values (`-50 %` to `-200 %`) mirror/invert the stereo spread distribution (handy for flipping L/R image or offsetting a second parallel Megatap block). Avoid pushing extreme `±200 %` if your live rig sums to mono at FOH, as wide opposing taps can comb-filter or thin out in mono.
- **INTERDEPENDENCIES:** Operates directly on top of the pan coordinates generated by `MEGATAP_PANSHAPE` and `MEGATAP_PANALPHA`. Unlike the standard Delay or Ten-Tap blocks (where `0%` collapses to mono and `100%` is full stereo), Megatap's `0.0%` is the **passthrough baseline** for `Pan Shape`/`Pan Alpha`; note that values very close to `0%` with certain shapes can subtly shift tap phase relationships, so audition in stereo and check mono compatibility.

---

### C. Input Diffuser & Modulation (Diffusion Section)

#### `MEGATAP_DIFFMIX` (Label: `"Diffusion"`, pid=12 — FM9-Edit: *Diffusion Mix*)
- **TECHNICAL:** Linear wet-blend control spanning `0` to `100 %` (default `0.0 %`) for the **Input Diffuser** (an all-pass filter diffusion network located *upstream* of the main 64-tap delay line).
- **FUNCTIONAL:** The master "echo-to-reverb" morph knob. At `0 %`, the input diffuser is bypassed so every tap reproduces sharp, crisp pick transients — essential for rhythmic *Staccato Spread*, *Take Five*, and crisp *Bounce* patterns. Low-to-moderate settings (`20–45 %`) soften hard digital pick edges (*Diffused Ping-Pong Echo*, *Echo Room*) without destroying rhythmic identity. High settings (`60–100 %`) heavily smear incoming transients before they ever hit the 64 taps, dissolving individual echoes into seamless, lush reverb clouds (*Tap Verb Plush*, *Diffusion Swirl*, *Megaverb*, *Reverb Pre-Swell*).
- **INTERDEPENDENCIES:** Master gate for the entire Diffusion section: when `Diffusion = 0 %`, `MEGATAP_DIFFTIME`, `MEGATAP_DIFFRATE`, and `MEGATAP_DIFFDEPTH` have **zero audible effect**. Because the diffuser sits *prior* to the delay line and inside the wet loop, high `Diffusion` combined with `Feedback > 0 %` re-diffuses the signal on every cycle, building ultra-smooth, exponentially lusher ambient washes.

#### `MEGATAP_DIFFTIME` (Label: `"Time"`, pid=13 — FM9-Edit: *Diffusion Time*)
- **TECHNICAL:** Linear scaling control spanning `1` to `100 %` (default `50.0 %`) setting the internal delay-time scale of the Input Diffuser's all-pass network.
- **FUNCTIONAL:** Adjusts the **size and character of the transient smear**. Short times (`1–25 %`) yield a tight, dense, small-chamber smear that softens transients subtly without adding noticeable lag or metallic flutter. Mid settings (`35–65 %`) deliver smooth, balanced studio-reverb diffusion (*Tap Verb Plush*, *Gated Reverb*). Long times (`70–100 %`) stretch the diffuser's internal reflections into a broad, expansive, cavern-like initial bloom (*Megaverb*, *Diffusion Swirl*) — though at very high values on stark staccato notes, you may hear a faint diffused pre-bloom.
- **INTERDEPENDENCIES:** Strictly gated by `MEGATAP_DIFFMIX` (completely inaudible when `Diffusion = 0 %`). Also scales the perceived pitch-detune sweep of `MEGATAP_DIFFDEPTH` (longer `Diffusion Time` allows deeper, smoother chorus-like modulation from the Diffusion LFO).

#### `MEGATAP_DIFFRATE` (Label: `"LFO Rate"`, pid=31 — FM9-Edit: *Diffusion LFO Rate*)
- **TECHNICAL:** Logarithmic modulation-frequency control spanning `0.1` to `10 Hz` (default `0.1 Hz`) setting the speed of the LFO modulating the Input Diffuser's delay times.
- **FUNCTIONAL:** Keeps dense, diffused ambient clouds alive and prevents static ringing in reverberant tails. Slow rates (`0.2–0.8 Hz`) impart subtle, luxurious studio-reverb drift and silky chorus-like sheen (*Tap Verb Plush*, *Megaverb*). Medium rates (`1.0–3.0 Hz`) produce audible liquid rotary/chorus swirl (*Diffusion Swirl*, *Serpentine Swells*). Fast rates (`4.0–10.0 Hz`) introduce warbly vibrato, sci-fi shimmer, or unstable mechanical flutter (*Decepticons*, *Creaky*).
- **INTERDEPENDENCIES:** Doubly gated: produces **no audible effect** unless BOTH `MEGATAP_DIFFMIX > 0 %` AND `MEGATAP_DIFFDEPTH > 0 %`.

#### `MEGATAP_DIFFDEPTH` (Label: `"LFO Depth"`, pid=32 — FM9-Edit: *Diffusion LFO Depth*)
- **TECHNICAL:** Linear modulation-excursion control spanning `0` to `100 %` (default `0.0 %`) determining how deeply the Diffusion LFO modulates the internal delay lengths of the Input Diffuser.
- **FUNCTIONAL:** At `0 %`, diffusion is completely static (clean and pitch-accurate, though high-density tails can occasionally sound slightly stiff). Subtle depth (`15–35 %`) injects classic studio-Lexicon chorused lushness without audible pitch wobble — ideal for *Tap Verb Plush*, *Echo Room*, and *Brute Force Reverb*. Moderate-to-high depth (`45–80 %`) creates rich, liquid, detuned ambient washes (*Diffusion Swirl*, *Megaverb*); `85–100 %` yields seasick vibrato and experimental sci-fi pitch warble (*Decepticons*).
- **INTERDEPENDENCIES:** Strictly gated by `MEGATAP_DIFFMIX > 0 %` (no effect when `Diffusion = 0 %`). Works directly with `MEGATAP_DIFFRATE` (high Depth × fast Rate yields strong pitch vibrato; moderate Depth × slow Rate yields smooth spatial shimmer) and scales audibly with `MEGATAP_DIFFTIME`.

---

### D. Built-in Input Envelope Follower / Auto-Swell (Envelope Section)

#### `MEGATAP_ENVTHRESH` (Label: `"Threshold"`, pid=14 — FM9-Edit: *Threshold*)
- **TECHNICAL:** Linear trigger-threshold control spanning `-100` to `0 dB` (at minimum `-100 dB`, displayed as `OFF` in FM9-Edit, bypassing the envelope follower). Sets the input signal level (in dB) that triggers the Megatap's built-in **Input Envelope Follower**, which dynamically gates/swells the audio feeding the wet delay engine.
- **FUNCTIONAL:** Enables **hands-free volume swells** directly inside the Megatap block — no separate Volume/Pan block or physical expression pedal needed. Leave at minimum (`-100 dB` / `OFF`) for immediate, un-swelled delay and reverb response. To engage smooth auto-swells on clean/crunch guitar, the Fractal Audio Blocks Guide recommends starting around **`-70.0 dB`** (raising to `-55` to `-40 dB` for hotter active pickups or higher-gain rigs so idle noise doesn't hold the envelope open). Play with clean pauses between chords or phrases so the signal dips below `Threshold` and re-arms the swell for the next attack.
- **INTERDEPENDENCIES:** Master gate for the entire Envelope section: when `Threshold = -100 dB` (`OFF`), `MEGATAP_ENVATTACK` and `MEGATAP_ENVRELEASE` are inactive. Affects only the wet input feed (dry signal passes untouched according to `Mix`, so set `Mix = 100 %` or `Kill Dry = ON` for a pure dry-free violin swell, or `35–55 %` for a dry pick attack followed by a swelling ambient halo behind it).

#### `MEGATAP_ENVATTACK` (Label: `"Attack Time"`, pid=15 — FM9-Edit: *Attack Time*)
- **TECHNICAL:** Logarithmic fade-in time constant spanning `10` to `10000 ms` (default `~1000 ms`) governing how slowly the Input Envelope Follower ramps wet input gain from muted up to full level after input audio crosses above `MEGATAP_ENVTHRESH`.
- **FUNCTIONAL:** Sets the **bloom speed** of your auto-swells. Fast values (`10–80 ms`) merely shave off sharp pick clicks while preserving snappy note onset (great for softening harsh attacks before a reverb wash). Medium values (`250–600 ms`, with **`~400 ms`** recommended as the Fractal Blocks Guide baseline) produce textbook violin/cello "Slow Gear" swells that eliminate pick attack cleanly on arpeggios and chord changes. Long values (`1000–5000+ ms`) create glacial, cinematic orchestral pad fades that blossom lazily over sustained chords (`Reverb Pre-Swell`, `Late Bloomer`, `Megaverb`).
- **INTERDEPENDENCIES:** Strictly gated by `MEGATAP_ENVTHRESH` (inactive when `Threshold` is at `-100 dB` / `OFF`). Works in tandem with `MEGATAP_ENVRELEASE` (the envelope must fall below `Threshold` and release before `Attack Time` can re-trigger on the next note) and stacks perceptually with `MEGATAP_PREDELAY` and `MEGATAP_AMPSHAPE = INCREASING`.

#### `MEGATAP_ENVRELEASE` (Label: `"Envrelease"`, pid=16 — FM9-Edit: *Release Time*)
- **TECHNICAL:** Logarithmic reset/fade-out time constant spanning `1` to `1000 ms` (default `1 ms`) controlling how quickly the Input Envelope Follower closes back down once the input signal drops below `MEGATAP_ENVTHRESH`.
- **FUNCTIONAL:** Controls **swell responsiveness between phrases**. Short settings (`1–30 ms`, with **`~15 ms`** cited as the Fractal Blocks Guide starting point) reset the envelope almost instantly during tiny silent gaps between muted chords or individual notes, allowing every phrase to re-trigger a crisp fresh swell without cutting off already-ringing delay tails. Longer settings (`100–500 ms`) hold the envelope open smoothly across brief pauses, preventing choppy pumping during legato lines and letting connected notes glide continuously into the ambient cloud.
- **INTERDEPENDENCIES:** Strictly gated by `MEGATAP_ENVTHRESH` (`OFF` at `-100 dB`). Because the envelope modulates the *input* to the delay line rather than the output, a fast `Envrelease` (`10–25 ms`) resets the swell cleanly without abruptly gating the decaying 64-tap wet tails already inside the delay buffer.

---

### E. Mix, Gain Staging, Routing & Bypass (Mix / I/O)

#### `MEGATAP_INGAIN` (Label: `"Input Gain"`, pid=0)
- **TECHNICAL:** Linear input-send level control spanning `0` to `100 %` governing how much audio enters the Megatap wet processing chain (upstream of Envelope, Diffuser, and Delay Line), simulating a studio console AUX send with **zero effect on the dry signal**.
- **FUNCTIONAL:** Essential both for clean gain staging and live performance swells. Keep at `100 %` for full wet sensitivity; pull back (`40–75 %`) if high-output pickups or loud upstream blocks cause dense 64-tap clusters or high feedback to push internal headroom. Attach an **expression pedal** or **scene controller** to `Input Gain` (`0%` → `100%`) to feed selective notes or swells into a lush *Megaverb* or *Diffusion Swirl* wash and then pull back to `0 %` so existing tails ring out untouched while you play dry phrases over them.
- **INTERDEPENDENCIES:** Upstream of `MEGATAP_ENVTHRESH` (lowering `Input Gain` reduces signal feeding the wet chain; adjust `Threshold` accordingly if using both), `MEGATAP_FEEDBACK`, `MEGATAP_MASTERLVL`, and `MEGATAP_MIX`. At `0 %`, no new audio enters the wet engine, achieving the same musical trail-preservation behavior as `Bypass Mode = MUTE FX IN`.

#### `MEGATAP_MIX` (Label: `"Mix"`, pid=17)
- **TECHNICAL:** Linear wet/dry balance control spanning `0` to `100 %` blending unprocessed dry input (`0 %` = 100% dry) with the Megatap wet output (`100 %` = 100% wet) according to Fractal's equal-power/standard mix law.
- **FUNCTIONAL:** In **series** routing, dial to taste: `15–30 %` for subtle *Echo Room*, *Diffused Ping-Pong Echo*, or rhythm *Tap Verb*; `25–40 %` for punchy *Gated Reverb* over crunch tones (Leon Todd's sweet spot); `40–55 %` for wide clean *Bounce*, *Reverse Reverb Echo*, or *Motion Echoes*; and `70–100 %` for pure ambient pad clouds or hands-free violin swells. On a **parallel** wet branch running alongside a dry shunt, **ALWAYS set `Mix = 100 %`** (or enable `Kill Dry = ON`) and control wet loudness via `MEGATAP_LEVEL` to prevent `+6 dB` dry doubling and phase/comb artifacts.
- **INTERDEPENDENCIES:** Dry path is overridden and silenced whenever `MEGATAP_KILLDRY = ON`. In parallel routing, `Mix = 100 %` must be paired with a safe parallel `MEGATAP_BYPASSMODE` (`MUTE FX IN` or `MUTE IN` for spillover; never `THRU`). Works alongside `MEGATAP_MASTERLVL` (wet tap sum) and `MEGATAP_LEVEL` (total block output).

#### `MEGATAP_KILLDRY` (Label: `"Kill Dry"`, pid=34)
- **TECHNICAL:** Two-state switch (`OFF`, `ON`) that completely removes the dry pass-through path from the Megatap block's output regardless of the `MEGATAP_MIX` setting (added in modern Fractal firmware updates).
- **FUNCTIONAL:** Safeguards parallel wet-only routing and enables `Mix` to function cleanly as a wet-only send/level control without ever accidentally leaking a duplicate dry signal into the rejoin node.
- **INTERDEPENDENCIES:** Overrides the dry component of `MEGATAP_MIX`. Pair with `MEGATAP_BYPASSMODE = MUTE FX IN` or `MUTE IN` on parallel branches for guaranteed dry-free spillover.
- **ENUM VALUES:**
  - **`OFF`** (`ordinal="0"`):
    - *Technical:* Standard dry/wet mixing active; `Mix` crossfades normally between dry input and wet Megatap output.
    - *Functional:* Default setting for all **series** grid placements where your dry guitar must pass through the Megatap block.
  - **`ON`** (`ordinal="1"`):
    - *Technical:* Permanently disconnects the internal dry path so the block emits 100% wet signal only, regardless of `Mix` position.
    - *Functional:* Ideal for **parallel** wet branches (including dual-Megatap or Megatap-into-Reverb parallel buses), guaranteeing zero `+6 dB` dry doubling or phase cancellation even if you turn `Mix` below `100 %` to adjust wet level.

#### `MEGATAP_LEVEL` (Label: `"Master Level"`, pid=18 — FM9-Edit: *Level*)
- **TECHNICAL:** Linear output gain control spanning `-80` to `+20 dB` (default `0.0 dB`) adjusting the final output loudness of the entire Megatap block before it feeds the next grid column. *(Catalog label quirk: labeled `"Master Level"` in the FW 13.00 catalog extract, corresponding to Mix-page **Level**, distinct from Basic-page `MEGATAP_MASTERLVL` 0–100%; see §6.)*
- **FUNCTIONAL:** In **series** routing, keep near `0.0 dB` (or trim `±1–3 dB`) to match bypassed vs. engaged perceived volume cleanly across scenes without altering internal tap dynamics. On a **100%-wet parallel** branch (`Mix = 100 %` or `Kill Dry = ON`), `MEGATAP_LEVEL` is your primary wet-return fader (typically `-12` to `-4 dB` for musical beds, or `0 dB` for huge ambient clouds).
- **INTERDEPENDENCIES:** Crucial Bypass Mode rule: in `MUTE FX IN` and `MUTE FX OUT` modes, `MEGATAP_LEVEL` continues to scale the dry signal passing through the bypassed block — so in series routing, keep `MEGATAP_LEVEL` at unity (`~0 dB`) and trim excessive wet volume using `MEGATAP_MASTERLVL` or `MEGATAP_MIX` instead!

#### `MEGATAP_PAN` (Label: `"Pan"`, pid=19 — FM9-Edit: *Balance*)
- **TECHNICAL:** Linear stereo output balance/pan control spanning `-100` (full left) to `+100` (full right), with `0` centered. Adjusts the relative left/right output level of the block as it leaves the Mix stage.
- **FUNCTIONAL:** Leave at `0` for symmetrical stereo rigs and wide ping-pong/reverb sweeps. Offset left or right when running two Megatap blocks in parallel (e.g., one `Echo Room` panned `-50` and a contrasting `Motion Echoes` panned `+50`) or to shift an ambient wash slightly opposite a hard-panned dual-amp rig.
- **INTERDEPENDENCIES:** Stacks downstream of `MEGATAP_PANSHAPE`, `MEGATAP_PANALPHA`, and `MEGATAP_SPREAD`. In `MUTE FX IN` and `MUTE FX OUT` bypass modes, `Pan` (`Balance`) continues to affect the dry pass-through signal even when the block is bypassed.

#### `MEGATAP_BYPASSMODE` (Label: `"Bypass Mode"`, pid=20)
- **TECHNICAL:** Five-option bypass routing selector (`THRU`, `MUTE FX OUT`, `MUTE OUT`, `MUTE FX IN`, `MUTE IN`) defining how dry pass-through, wet input, and decaying wet tails behave when the block is bypassed.
- **FUNCTIONAL:** Choosing the right bypass mode is critical for spillover and parallel routing safety. For **series** use with smooth spillover trails, choose `MUTE FX IN`. For **parallel wet-only** branches, choose `MUTE IN` (for spillover tails with zero dry leak) or `MUTE OUT` (for instant hard cutoff with zero dry leak) — **NEVER use `THRU` on a parallel branch**!
- **INTERDEPENDENCIES:** Interacts directly with `MEGATAP_MIX`, `MEGATAP_KILLDRY`, `MEGATAP_LEVEL`, `MEGATAP_PAN`, and global Preset Spillover settings.
- **ENUM VALUES:**
  - **`THRU`** (`ordinal="0"`):
    - *Technical:* Connects input straight to output when bypassed, completely bypassing `Level`, `Pan`, and the wet engine (cutting off any tails immediately).
    - *Functional:* Simple hard bypass for series chains when you do not want trailing echoes or spillover. **Never use on a parallel wet-only branch** alongside a dry shunt, as bypassing leaks a full-volume duplicate dry copy (`+6 dB` jump).
  - **`MUTE FX OUT`** (`ordinal="1"`):
    - *Technical:* Mutes the wet engine's output immediately while keeping the dry pass-through active through `Level` and `Pan` (`Balance`).
    - *Functional:* Use in series routing when you want an instant, hard chop-off of loud ambient Megatap tails upon bypass while keeping `Level`/`Pan` gain staging consistent.
  - **`MUTE OUT`** (`ordinal="2"`):
    - *Technical:* Silences both dry and wet outputs completely at the block's exit when bypassed, cutting off any active tails instantaneously.
    - *Functional:* Safe choice for **parallel wet-only** branches when you want instant tail cutoff (e.g., tightly gated effects or dramatic stops) with zero dry bleed.
  - **`MUTE FX IN`** (`ordinal="3"`):
    - *Technical:* Mutes only the feed into the wet engine while allowing already-captured multi-tap reflections and feedback tails to decay naturally; dry audio continues passing through `Mix`, `Level`, and `Pan`.
    - *Functional:* **Best default for series routing** — preserves seamless, natural spillover trails when switching scenes or bypassing Megatap. (Also safe on parallel branches *only* if `Mix = 100 %` or `Kill Dry = ON`.)
  - **`MUTE IN`** (`ordinal="4"`):
    - *Technical:* Mutes the block's input entirely (both dry and wet feeds) while keeping the output open so existing multi-tap and feedback trails decay naturally to silence.
    - *Functional:* **Best default for parallel wet-only branches** — guarantees zero dry bleed on bypass while preserving lush, natural spillover decay across scenes and presets.

#### `MEGATAP_INPUTSELECT` (Label: `"Input Select"`, pid=23)
- **TECHNICAL:** Three-option input-routing selector (`L+R`, `LEFT`, `RIGHT`) determining which channel(s) of the stereo grid input feed the Megatap wet delay engine. (Because Megatap sums into a single procedural delay line before stereo tap panning, `L+R` feeds the summed stereo signal into the wet processor.)
- **FUNCTIONAL:** Leave on `L+R` for all standard mono and stereo rigs. Select `LEFT` or `RIGHT` when placing Megatap after a hard-panned dual-amp/dual-cab split or stereo ping-pong chain so only one side excites the multi-tap wash.
- **INTERDEPENDENCIES:** Only creates an audible difference when upstream blocks deliver distinct left and right audio channels. Note that the block's *output* remains full stereo regardless of `Input Select` thanks to `Panshape`, `Panalpha`, and `Spread`.
- **ENUM VALUES:**
  - **`L+R`** (`ordinal="0"`):
    - *Technical:* Sums both Left and Right input channels equally into the Megatap wet engine.
    - *Functional:* Standard default for mono guitars, single-amp rigs, and full-stereo chains where both sides should feed the multi-tap cluster.
  - **`LEFT`** (`ordinal="1"`):
    - *Technical:* Feeds only the Left input channel into the Megatap wet engine, ignoring Right input content.
    - *Functional:* Use in dual-amp or split-stereo presets to apply Megatap swells/echoes exclusively to the left-panned amp or instrument path.
  - **`RIGHT`** (`ordinal="2"`):
    - *Technical:* Feeds only the Right input channel into the Megatap wet engine, ignoring Left input content.
    - *Functional:* Mirror of `LEFT`; use to feed only the right-panned channel of a stereo split into the Megatap engine (e.g., dual parallel Megatap blocks processing Left and Right amps differently).

---

## 4. Interactions Summary

1. **Shape + Alpha Master Coupling (Time, Amp, Pan):** Every procedural dimension is governed by a `Shape` + `Alpha` pair:
   - `MEGATAP_TIMESHAPE` + `MEGATAP_TIMEALPHA`: On `EXP/LOG` and `SIGMOID`, **`50 %` = even linear spacing**; `< 50 %` vs. `> 50 %` skews compression/acceleration. On `COSINE` and `SINE`, `Timealpha` selects **`1` to `8` wave periods**.
   - `MEGATAP_AMPSHAPE` + `MEGATAP_AMPALPHA`: On `CONSTANT`, `Ampalpha` has no contour tilt; on ramps/arches (`INCREASING`, `DECREASING`, `UP / DOWN`, `DOWN / UP`) it sets steepness; on `COSINE`/`SINE` it sets pulse rate.
   - `MEGATAP_PANSHAPE` + `MEGATAP_PANALPHA`: On `CONSTANT`, `Panalpha` becomes a **static L–R pan knob** (`0 %` L, `50 %` C, `100 %` R). On `SINE` with **`Panalpha = 100 %`**, taps alternate hard left/right for textbook ping-pong.
2. **Megatap's Unique `Spread` Baseline (`0.0 %` vs. Delay/Ten-Tap):** Unlike standard Delay or Ten-Tap blocks (where `Spread = 0 %` is mono), Megatap's `MEGATAP_SPREAD = 0.0 %` hands **100% unmodified control** to `Panshape`/`Panalpha`. Moving `Spread` into positive (`+1 % .. +200 %`) or negative (`-1 % .. -200 %`) territory dynamically relocates, widens, or mirrors taps across stereo beyond the base pan curve.
3. **Echo Density vs. Headroom (`Numtaps` × `Time` × `Masterlvl`):** Average tap spacing equals `MEGATAP_TIME / MEGATAP_NUMTAPS`. Packing `48–64` taps into a short `Time` (`< 600 ms`) creates lush reverb density but raises summed wet loudness and risks metallic comb ringing — counterbalance by trimming `MEGATAP_MASTERLVL` (`40–55 %`), adding `20–40 %` `MEGATAP_RANDOM` + `MEGATAP_AMPRAND`, and blending `MEGATAP_DIFFMIX`.
4. **Feedback Tap Compounding (`Feedback` × `Fdbktap` × `Numtaps`):** `MEGATAP_FDBKTAP` (`1..32`) is completely inert when `MEGATAP_FEEDBACK = 0 %`. Setting `Fdbktap = Numtaps` (`<= 32`) repeats the whole pattern cleanly; setting `Fdbktap < Numtaps` (automatic whenever `Numtaps > 32`) feeds back *early* so consecutive cycles overlap into dense, compounding polyrhythms or ambient washes. Warping `Time Shape`/`Time Alpha` also shifts the millisecond timing of tap `Fdbktap`!
5. **Diffusion Gating Chain (`Diffusion` → `Time` / `LFO Rate` / `LFO Depth`):** When `MEGATAP_DIFFMIX = 0 %`, `MEGATAP_DIFFTIME`, `MEGATAP_DIFFRATE`, and `MEGATAP_DIFFDEPTH` do nothing. Likewise, `MEGATAP_DIFFRATE` requires `MEGATAP_DIFFDEPTH > 0 %` to be heard. Because the Input Diffuser precedes the delay line, combining high `Diffusion` with `Feedback > 0 %` progressively re-smears every repeat.
6. **Envelope Auto-Swell Gating (`Threshold` → `Attack` / `Release`):** At `-100 dB` (`OFF`), `MEGATAP_ENVATTACK` and `MEGATAP_ENVRELEASE` are bypassed. Raising `Threshold` (e.g., `-70 dB`) arms hands-free input swells into the wet engine while leaving the dry pass-through untouched; lowering `MEGATAP_INGAIN` reduces signal reaching the wet path and can affect swell balance.
7. **Manual-Time-Only Architecture (No Tempo Sync):** Megatap contains **no Tempo subdivision control** — all timing is absolute milliseconds (`MEGATAP_PREDELAY + MEGATAP_TIME`), ensuring procedural density curves behave predictably independent of BPM changes.
8. **Parallel Wet-Only Safety Rules:** On any parallel branch beside a dry path, set **`Mix = 100 %`** (and/or **`Kill Dry = ON`**), set **`Bypass Mode = MUTE IN`** (spillover) or **`MUTE OUT`** (hard chop) — **never `THRU`** — and blend wet level using **`MEGATAP_LEVEL`**. In series with `MUTE FX IN`, keep `MEGATAP_LEVEL` near `0 dB` because it continues scaling dry pass-through on bypass.

---

## 5. Recipes

### Recipe 1: '80s Non-Linear Gated Reverb (Leon Todd / AMS RMX16 Style)
*Source: Adapted to FM9's 64-tap ceiling from Leon Todd's "Mighty Megatap Delay! Tuesday Tone Tip" walkthrough.*
- `Type` = `Gated Reverb`
- `Numtaps` = `64` *(drop to `48` for grittier '80s grain)*
- `Release Time` *(Delay Time)* = `420 ms`
- `Predelay` = `160 ms`
- `Shape` *(Time Shape)* = `SIGMOID`
- `Timealpha` = `50%`
- `Ampshape` = `CONSTANT`
- `Random` = `25%`
- `Amprand` = `20%`
- `Diffusion` = `35%`
- `Time` *(Diffusion Time)* = `45%`
- `Feedback Tap` *(Feedback)* = `0%`
- `Low Cut Frequency` = `100 Hz`
- `High Cut Frequency` = `6500 Hz`
- `Mix` = `32%`
- `Bypass Mode` = `MUTE FX IN`

**Why it works:** Packing 64 randomized, lightly diffused taps under a flat `CONSTANT` amplitude curve with `0 %` feedback builds a massive wall of reflections that slams off dead-clean at `420 ms` without needing an external noise gate. Adding `160 ms` Pre-Delay and a `100 Hz` Low Cut keeps crunchy rhythm chords punchy and dry on impact before the explosive '80s room burst blooms and chops shut.

---

### Recipe 2: Hands-Free Violin Auto-Swell Ambient Pad (Fractal Blocks Guide Baseline)
*Source: Envelope follower baseline from the Fractal Audio Blocks Guide (`Threshold = -70.0 dB`, `Attack = ~400 ms`, `Release = ~15 ms`), paired with lush diffused Megatap pad voicing.*
- `Type` = `Reverb Pre-Swell`
- `Numtaps` = `64`
- `Release Time` *(Delay Time)* = `2200 ms`
- `Predelay` = `30 ms`
- `Shape` *(Time Shape)* = `SIGMOID`
- `Timealpha` = `50%`
- `Ampshape` = `UP / DOWN`
- `Ampalpha` = `55%`
- `Panshape` = `SINE`
- `Panalpha` = `35%`
- `Spread` = `85%`
- `Random` = `35%`
- `Amprand` = `25%`
- `Diffusion` = `80%`
- `Time` *(Diffusion Time)* = `65%`
- `LFO Rate` = `0.55 Hz`
- `LFO Depth` = `35%`
- `Threshold` = `-70.0 dB`
- `Attack Time` = `400 ms`
- `Envrelease` = `15 ms`
- `Feedback Tap` *(Feedback)* = `30%`
- `Fdbktap` = `24`
- `Low Cut Frequency` = `180 Hz`
- `High Cut Frequency` = `4500 Hz`
- `Mix` = `100%` *(or `50%` in series to keep dry pick attack audible)*

**Why it works:** The built-in Envelope Follower (`-70 dB` threshold, `400 ms` attack, `15 ms` release) erases pick transients automatically and re-arms during tiny pauses between chords, while 80% modulated Diffusion and an `UP / DOWN` amplitude arch transform the 64 taps into a seamless, orchestral pad without touching a volume pedal.

---

### Recipe 3: Stereo "Bounce" Clean/Crunch Scatter (Leon Todd Style)
*Source: Based on Leon Todd's "Mighty Megatap Delay" Bounce demonstration.*
- `Type` = `Bounce`
- `Numtaps` = `24`
- `Release Time` *(Delay Time)* = `1600 ms`
- `Predelay` = `0 ms`
- `Shape` *(Time Shape)* = `EXP/LOG`
- `Timealpha` = `28%`
- `Ampshape` = `DECREASING`
- `Ampalpha` = `55%`
- `Panshape` = `SINE`
- `Panalpha` = `85%`
- `Spread` = `100%`
- `Random` = `10%`
- `Diffusion` = `15%`
- `Feedback Tap` *(Feedback)* = `0%`
- `Low Cut Frequency` = `120 Hz`
- `High Cut Frequency` = `6000 Hz`
- `Mix` = `45%`

**Why it works:** Pulling `Timealpha` down to `28 %` under `EXP/LOG` bunches successive echoes into an accelerating bouncing-ball cadence, while `24` lightly diffused taps sweeping via `SINE` panning and `100 %` `Spread` ricochet brightly across a true stereo field without turning into mud.

---

### Recipe 4: Classic Shoegaze / SPX90 Reverse Reverb Swell
*Source: Reconstructed from Fractal Blocks Guide Amplitude Shape mechanics and classic AMS RMX16 / SPX90 reverse-gate topology.*
- `Type` = `Reverse Reverb Echo`
- `Numtaps` = `64`
- `Release Time` *(Delay Time)* = `800 ms`
- `Predelay` = `20 ms`
- `Shape` *(Time Shape)* = `EXP/LOG`
- `Timealpha` = `58%`
- `Ampshape` = `INCREASING`
- `Ampalpha` = `70%`
- `Panshape` = `CONSTANT`
- `Panalpha` = `50%`
- `Spread` = `110%`
- `Random` = `30%`
- `Amprand` = `20%`
- `Diffusion` = `65%`
- `Time` *(Diffusion Time)* = `55%`
- `LFO Rate` = `0.40 Hz`
- `LFO Depth` = `20%`
- `Feedback Tap` *(Feedback)* = `0%`
- `Low Cut Frequency` = `180 Hz`
- `High Cut Frequency` = `5200 Hz`
- `Mix` = `50%`

**Why it works:** An `INCREASING` amplitude curve pushed to `70 %` `Ampalpha` creates a dramatic late-surging crescendo across 64 randomized, diffused taps that truncates cleanly at `800 ms` — delivering the unmistakable backward-tape "suck" of 1980s reverse reverb (try placing this block *before* a Fuzz or Drive block for authentic My Bloody Valentine shoegaze wash).

---

### Recipe 5: Compound Overlapping Ambient Cloud (Early-Tap Feedback Trick)
*Source: Built directly on the Fractal Audio Blocks Guide `Feedback Tap` compound-echo technique and John Nathan Cordy's FM3 ambient Megatap workflow.*
- `Type` = `Megaverb`
- `Numtaps` = `64`
- `Release Time` *(Delay Time)* = `2400 ms`
- `Predelay` = `40 ms`
- `Shape` *(Time Shape)* = `SIGMOID`
- `Timealpha` = `52%`
- `Ampshape` = `DECREASING`
- `Ampalpha` = `45%`
- `Panshape` = `COSINE`
- `Panalpha` = `40%`
- `Spread` = `90%`
- `Random` = `35%`
- `Amprand` = `30%`
- `Diffusion` = `85%`
- `Time` *(Diffusion Time)* = `70%`
- `LFO Rate` = `0.45 Hz`
- `LFO Depth` = `45%`
- `Feedback Tap` *(Feedback)* = `52%`
- `Fdbktap` = `12`
- `Masterlvl` = `48%`
- `Low Cut Frequency` = `220 Hz`
- `High Cut Frequency` = `3800 Hz`
- `Mix` = `42%`

**Why it works:** Tapping feedback early at `Fdbktap = 12` out of `64` causes new regeneration cycles to overlap before the first multi-tap cloud even finishes, building exponentially denser, self-evolving ambient washes; trimming `Masterlvl` to `48 %` and band-limiting between `220 Hz` and `3800 Hz` prevents low-mid buildup and runaway clipping.

---

### Recipe 6: Parallel Wet-Only "Brute Force" Reverb Bus (Zero Dry Doubling + Spillover)
*Source: Combines Fractal Blocks Guide parallel wet-only routing rules (`Kill Dry`, `Bypass Mode`) with the `Brute Force Reverb` factory archetype.*
- `Type` = `Brute Force Reverb`
- `Numtaps` = `64`
- `Release Time` *(Delay Time)* = `1800 ms`
- `Predelay` = `45 ms`
- `Shape` *(Time Shape)* = `EXP/LOG`
- `Timealpha` = `46%`
- `Ampshape` = `DECREASING`
- `Ampalpha` = `60%`
- `Panshape` = `CONSTANT`
- `Panalpha` = `50%`
- `Spread` = `125%`
- `Random` = `45%`
- `Amprand` = `35%`
- `Diffusion` = `75%`
- `Time` *(Diffusion Time)* = `55%`
- `LFO Rate` = `0.50 Hz`
- `LFO Depth` = `25%`
- `Feedback Tap` *(Feedback)* = `18%`
- `Fdbktap` = `28`
- `Low Cut Frequency` = `180 Hz`
- `High Cut Frequency` = `4800 Hz`
- `Mix` = `100%`
- `Kill Dry` = `ON`
- `Master Level` *(Output Level)* = `-9.0 dB`
- `Bypass Mode` = `MUTE IN`

**Why it works:** Setting `Mix = 100 %`, `Kill Dry = ON`, and `Bypass Mode = MUTE IN` guarantees a strictly wet-only parallel lane with zero `+6 dB` dry doubling and seamless spillover decay when bypassed, while 64 heavily randomized, diffused taps give a controlled, Reverb-block-free studio room bed controlled directly from Output `Level`.

---

### Recipe 7: Classic Alternating Diffused Ping-Pong Echo (Fractal Manual Sine-Max Trick)
*Source: Directly implements the Fractal Audio manual's alternating ping-pong panning rule (`Panshape = SINE` + `Panalpha = 100%`).*
- `Type` = `Diffused Ping-Pong Echo`
- `Numtaps` = `12`
- `Release Time` *(Delay Time)* = `1800 ms`
- `Predelay` = `0 ms`
- `Shape` *(Time Shape)* = `EXP/LOG`
- `Timealpha` = `50%`
- `Ampshape` = `DECREASING`
- `Ampalpha` = `55%`
- `Panshape` = `SINE`
- `Panalpha` = `100%`
- `Spread` = `0%`
- `Random` = `0%`
- `Diffusion` = `30%`
- `Time` *(Diffusion Time)* = `35%`
- `LFO Rate` = `0.70 Hz`
- `LFO Depth` = `20%`
- `Feedback Tap` *(Feedback)* = `25%`
- `Fdbktap` = `12`
- `Low Cut Frequency` = `140 Hz`
- `High Cut Frequency` = `5000 Hz`
- `Mix` = `30%`
- `Bypass Mode` = `MUTE FX IN`

**Why it works:** Keeping `Timealpha = 50 %` spaces all 12 taps evenly (`150 ms` apart), `Spread = 0 %` lets `Panshape = SINE` + `Panalpha = 100 %` alternate every consecutive repeat cleanly left-right-left-right, `Fdbktap = 12` regenerates the complete pattern smoothly, and `30 %` modulated Diffusion takes the sharp digital edge off pick transients for a lush stereo lead delay.

---

## 6. Source Discrepancies

- **Tap Count & Buffer Length (40 vs. 64 vs. 128):** Legacy Axe-Fx II manuals and older catalog summaries describe a 2.5-second, 40-tap delay line, while Axe-Fx III documentation cites 4 seconds and 128 taps; on **FM9 FW 13.00**, the authoritative hardware range is **4,000 ms** (`MEGATAP_TIME`) and **1–64 taps** (`MEGATAP_NUMTAPS`).
- **`MEGATAP_FDBKTAP` Ceiling (`32` vs. `64`):** FM9 FW 12.00 UI probes and Axe-Fx III documentation list Feedback Tap matching the full tap count (`64` or `128`), whereas the authoritative FW 13.00 FM9 catalog limits `MEGATAP_FDBKTAP` to `1..32`.
- **No Tempo Sync Control:** Unlike Delay, Multitap, and Ten-Tap blocks, the FM9 FW 13.00 Megatap block exposes **no Tempo / rhythmic subdivision parameter** (confirmed by Fractal staff on the forum); all delay timing is manual milliseconds.
- **No Pan Randomize Parameter:** Some third-party summaries mention a separate "Pan Randomize" control, which does not exist in FM9 FW 13.00; only `MEGATAP_RANDOM` (Time Randomize) and `MEGATAP_AMPRAND` (Amp Randomize) exist, while stereo tap scatter is controlled via `MEGATAP_SPREAD` (`-200` to `+200 %`).
- **No Global Mix Parameter:** Generic Mix-page sections of the 2023 Blocks Guide mention a `Global Mix` switch, which is absent from the authoritative 32-parameter FW 13.00 Megatap control table (`MEGATAP_KILLDRY` IS present at pid=34).
- **Catalog Display-Label Quirks (FW 13.00 Binary Extraction):** Three catalog `displayLabel` strings differ from FM9-Edit front-panel labels: `MEGATAP_TIME` (pid=2, `1..4000 ms`) is labeled `"Release Time"` in the catalog though it controls **Delay Time**; `MEGATAP_FEEDBACK` (pid=24, `0..100 %`) is labeled `"Feedback Tap"` though it controls **Feedback** percentage (while `MEGATAP_FDBKTAP`, pid=25, `1..32`, picks the tap index); and `MEGATAP_LEVEL` (pid=18, `-80..20 dB`) is labeled `"Master Level"` (Mix-page Output Level) alongside Basic-page `MEGATAP_MASTERLVL` (pid=1, `0..100 %`).
- **`Timealpha` Scale (`0..100 %` vs. Legacy `1.00`):** Older Axe-Fx II / Blocks Guide text states an Alpha of `1.00` spaces taps evenly; on FM9 FW 13.00 `MEGATAP_TIMEALPHA` runs `0..100 %`, making **`50 %`** the even/linear neutral point.
- **Envelope Threshold Floor (`-100 dB` = `OFF`):** FM9-Edit renders the minimum setting of `MEGATAP_ENVTHRESH` as `OFF` (active values `-99..0 dB`), whereas the FW 13.00 catalog encodes the floor numerically as `-100 dB`.
- **22 Factory Types (`MEGATAP_TYPE`):** Older 2023 Blocks Guide revisions do not enumerate all 22 factory Megatap Types (`Reverb Pre-Swell` through `Echo Room`) present in FM9 FW 13.00.

---

## 7. Sources

1. **Fractal Audio Systems — Fractal Audio Blocks Guide (Megatap Delay Block & Common Mix/Level Parameters)** [Tier 1]  
   https://www.fractalaudio.com/downloads/manuals/fas-guides/Fractal-Audio-Blocks-Guide.pdf
2. **Fractal Audio Systems — FM9 Owner's Manual** [Tier 1]  
   https://www.fractalaudio.com/downloads/manuals/FM9/FM9-Owners-Manual.pdf
3. **Fractal Audio Wiki — Megatap Delay Block** [Tier 1]  
   https://wiki.fractalaudio.com/wiki/index.php?title=Megatap_Delay_block
4. **Fractal Audio Wiki — Delay Block (Common Mix, Input Gain, Bypass Mode & Parallel Wet-Only Routing Rules)** [Tier 1]  
   https://wiki.fractalaudio.com/wiki/index.php?title=Delay_block
5. **Fractal Audio Axe-Fx III Owner's Manual — Megatap Delay Parameter Reference (ManualsLib)** [Tier 1]  
   https://www.manualslib.com/manual/1370891/Fractal-Audio-Axe-Fx-Iii.html
6. **Fractal Audio Forum — Megatap Delay and Tap Tempo (Manual Timing / No Tempo Sync Clarification)** [Tier 2]  
   https://forum.fractalaudio.com/threads/megatap-delay-and-tap-tempo.76662/
7. **Fractal Audio Community Forum & Tutorials — Leon Todd ("Mighty Megatap Delay! Tuesday Tone Tip") & John Nathan Cordy ("I've Never Tried the MEGATAP Delay in the Fractal FM3")** [Tier 2]  
   https://forum.fractalaudio.com/
