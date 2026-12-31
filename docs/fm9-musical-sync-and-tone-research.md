# Fractal FM9 (FW 13.00) Deep Research — Live Musical Sync, Dry-Out-Front Mixing, Headphone Voicing & Gain Staging

> **Purpose:** Authoritative engineering and tone-design research for Practice Studio's upcoming **`Sync Key` / Live Musical Sync Conductor** (`/plan`) and AI tone-planner cohesion rules (`studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_rig_cohesion_rules.md`).
>
> **Sources:** Verified 1:1 against FM9 Firmware 13.00's binary-mined catalog (`fm9_fw13_unified_catalog.json`), local FW 13.00 block dossiers (`docs/fm9-dossiers/`, `studio-fm9/blockdocs/`), Fractal Audio Wiki, Fractal Audio Blocks Guide, and Fractal Forum best practices (Cliff Chase, Matt Picone, Leon Todd, Cooper Carter, Simeon Harris, Yek, Fremen).

---

## Executive Summary — What Actually Works Best on Real FM9 FW 13.00 Hardware

| Syncable Effect Family | Best Musical Role | Best Sync Cadence | Real-Hardware MIDI Latency & DSP Behavior |
| --- | --- | --- | --- |
| **`PITCH` — `Dual Diatonic`** | Single-note lead harmonies (3rds, 6ths, twin-guitar) | **Per Song / Section** (`PITCH_KEY`, `PITCH_SCALE`) | ~12 ms write; 100% seamless on song/section load. Set **`PITCH_SOURCE = "INPUT 1"`** while placing block **post-Amp/Cab** for studio-clean tracking. |
| **`PITCH` — `Quad Diatonic`** | 3–4 voice horn/choir swells & lead counterpoint | **Per Song / Section** | Same as Dual Diatonic; keep dry guitar clearly out front or use volume swells. |
| **`PITCH` — `Quad Diatonic Delay`** | Solos, sparse arpeggios, cascading in-key shimmer | **Per Song / Section + BPM** (`PITCH_DTEMPO1..4`) | Feedback sits *after* shifters — echoes stay cleanly in key without spiraling out of pitch! Ideal on a parallel wet-only row (`Mix 100%`, `Kill Dry ON`, `MUTE IN`). |
| **`PITCH` — `Arpeggiator`** | Sustained single notes, ambient intros, Type-II space jams | **Per Song / Section + BPM** (`PITCH_TEMPO`) | Always tempo-locked (no `NONE` option). Note: `PITCH_STEP1..16` are **0-based** scale-degree offsets (`0, 2, 4, 7`), unlike `PITCH_HARM1..4` which are **1-based** (`1, 3, 5, 8`). |
| **`RESONATOR` — `CHORDAL`** | **Both comping chords & soloing** (open-piano / sitar halo) | **Per Song Tonic** *or* **Live Chord Changes** (1–4 bars/chord) | ~12 ms write (`RESONATOR_FREQ`, `RESONATOR_CHORD`). **CRITICAL OCTAVE LAW:** Negative feedback (`-80%` default) shifts perceived pitch **~1 octave BELOW `RESONATOR_FREQ`**! Low `Q` (`0.10–0.20`) + `PRE` filtering prevents overload and smooths live chord morphs. |
| **`SYNTH` — `ENV ONLY`** | **Both comping chords & soloing** (Moog/organ drone pad) | **Per Song Tonic** *or* **Live Chord Changes** (`SYNTH_FREQ1..3`) | ~18 ms for 3 voices; oscillator frequency steps cleanly with zero pitch-tracking mistracks on full 6-string chords. Slow `SYNTH_ATTACK1..3` (`350–650 ms`) + downstream Reverb creates seamless pads. |

---

## Section 1 — Key- & Scale-Synced `PITCH` Block (`Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, `Arpeggiator`)

### 1.1 Exact FW 13.00 Catalog Facts Critical for `Sync Key` Automation
1. **Exact `PITCH_KEY` (pid=8) enum strings** *(note trailing space on natural keys!)*:
   `['A ', 'Bb', 'B ', 'C ', 'Db', 'D ', 'Eb', 'E ', 'F ', 'Gb', 'G ', 'Ab']`
2. **Exact `PITCH_SCALE` (pid=9) enum strings (18 options):**
   `['IONIAN MAJ', 'DORIAN', 'PHRYGIAN', 'LYDIAN', 'MIXOLYDIAN', 'AEOLIAN MIN', 'LOCRIAN', 'MEL. MINOR', 'HARM. MINOR', 'DIMINISHED', 'WHOLE TONE', 'DOM. SEVEN', 'DIM. WHOLE', 'PENTA. MAJ', 'PENTA. MIN', 'BLUES', 'CHROMATIC', 'CUSTOM']`
3. **`PITCH_HARM1..4` (pids 4–7) vs `PITCH_STEP1..16` (pids 77–92) Indexing Trap:**
   - **`PITCH_HARM1..4`** (`Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`) use **1-based music-theory interval notation** (`-25..-2, 1..25` — **no `0` or `-1`**): unison = `"1"`, 3rd up = `"3"`, 5th up = `"5"`, 6th down = `"-6"`, octave up = `"8"`, octave down = `"-8"`.
   - **`PITCH_STEP1..16`** (`Arpeggiator`) use **0-based scale-degree offsets** (`-24..+24`): unison = `0`, diatonic 3rd = `2`, diatonic 5th = `4`, octave = `7`, 9th = `9` (when `PITCH_SCALE != CHROMATIC`; when `PITCH_SCALE = CHROMATIC`, `STEP1..16` switch to exact chromatic semitones `0, 4, 7, 12`).
4. **Exact FW 13.00 Pitch Detector & Tracking Controls (Updated from Legacy Guides):**
   - **`PITCH_SOURCE` (pid=99):** `['BLOCK IN', 'INPUT 1', 'INPUT 2', 'INPUT 3']` *(replaces legacy `LOCAL` / `GLOBAL`)*.
   - **`PITCH_TRACKMODE` (pid=35):** `['NOTES', 'CHORDS']` *(replaces legacy `MONO` / `POLY`)*. Use `NOTES` for fastest, lowest-latency single-note harmonies; use `CHORDS` only for polyphonic pitch shifting (Whammy/Capo).
   - **`PITCH_TRACKING` (pid=36):** `0..10` — `2.0–3.0` balances snappy note-on attack against glitch rejection on lead harmonies.
   - **`PITCH_TEMPERAMENT` (pid=108):** `['EQUAL', 'JUST']` — **`JUST`** computes pure acoustic harmonic ratios anchored to `PITCH_KEY`, eliminating subtle beating on sustained diatonic 3rds and 5ths!
   - **`PITCH_FORMANT` (pid=114) & `PITCH_FORMANTSHIFT` (pid=115):** FW 13.00 formant correction keeps shifted guitar harmonies natural and woody instead of "chipmunk/baritone" artificial.

### 1.2 Signal-Chain Placement & Tracking Mastery
- **The #1 Pro Secret for Harmonized Leads (`Dual Diatonic` / `Quad Diatonic` / `Quad Diatonic Delay`):**
  - Place the **`PITCH` block POST-AMP & POST-CAB** (before Delay/Reverb) so the dry lead and harmonized voice never intermodulate inside amp distortion (which creates harsh metallic ring-mod hash).
  - Simultaneously set **`PITCH_SOURCE = "INPUT 1"`** so the pitch detector sidechains directly from your pristine, un-distorted guitar pickups at Input 1! You get clean studio-grade tracking *and* smooth post-cab twin-guitar separation.
- **Pre-Amp Placement:** Reserve pre-Amp (`PITCH_SOURCE = "BLOCK IN"`) for `Virtual Capo`, `Classic/Advanced Whammy`, and `Octave Divider` where you *want* the shifted signal to hit amp distortion like a real bass or pedal.
- **Humanizing Harmonized Voices (Avoid Robotic "Synth" Double):**
  - Add **`PITCH_DETUNE1 = +4` to `+7`** (and opposing `-4` to `-7` on Voice 2) plus a short **`PITCH_DELAY1 = 10–18 ms`** micro-timing offset and gentle stereo pan (`PITCH_PAN1 = ±35..65`). This transforms a rigid pitch-shifted copy into a breathing second guitarist.
- **Wet Filtering (`PITCH_HPFREQ` / `PITCH_LPFREQ`):**
  - Roll off low-end mud (`PITCH_HPFREQ = 120–180 Hz`) and digital top-end grit (`PITCH_LPFREQ = 5000–7500 Hz`) on harmony and diatonic-delay voices so they blend seamlessly behind your dry tone.
- **`Quad Diatonic Delay` Non-Cascading Magic:**
  - Unlike `Crystal Echoes` (where feedback loops *through* the shifter and spirals up `+12 → +24 → +36`), `Quad Diatonic Delay` places feedback *after* the pitch shifters (`PITCH_FDBKMODE = "INDIVIDUAL"`). Every echo repeats cleanly at its exact in-key 3rd, 5th, or octave without runaway shrillness!
- **`Arpeggiator` Triggering & Stereo Motion:**
  - Set `PITCH_ARPRUN = "ON"` and lock `PITCH_TEMPO` (`1/16`, `1/8`, `1/8 DOT`) to FM9 tempo (always synced — no `NONE` option).
  - Raising **`PITCH_THRESH` (pid=113)** above `-100 dB` (e.g., `-45` to `-35 dB`) automatically restarts `Step 1` on every pick attack (`PITCH_NUMREPEATS = 1` for a tight one-shot flourish, or `31` for infinite looping).
  - Set **`PITCH_PANSHAPE = "SINE"` + `PITCH_PANALPHA = 100%`** for automatic hard-L / hard-R stereo ping-pong steps, and keep `PITCH_GLIDE` fast (`1–15 ms`) at 1/16th speeds so steps land crisply on pitch.

### 1.3 Live MIDI Key-Change Guidance (`PITCH`)
- Send `PITCH_KEY` + `PITCH_SCALE` on **track load** or **key-modulation section boundaries** (not per beat).
- Changing `PITCH_KEY`/`PITCH_SCALE` mid-sustained note can momentarily re-quantize the currently held harmony interval, so triggering on song load or Beat-1 section switches keeps transitions musical and glitch-free.

---

## Section 2 — Live Key- & Chord-Synced `RESONATOR` (`CHORDAL`) & `SYNTH` (`ENV ONLY` Drones)

### 2.1 `RESONATOR` (`CHORDAL` Mode) — Open-Piano / Sitar Sympathetic Halo
Drawing lineage from the TC Electronic FireworX Resochord, `RESONATOR` runs 4 parallel resonant comb filters + paired bandpass filters. Because it requires **zero pitch detection**, it works effortlessly on **both full chord comping (even muted percussive strums!) and single-note solos**.

- **Authoritative FW 13.00 Sync Controls:**
  - `RESONATOR_MODE` (pid=0): `['MANUAL', 'CHORDAL']`
  - `RESONATOR_CHORD` (pid=1): `['MAJOR', 'MAJOR 6', 'DOMINANT 7', 'MAJOR 7', 'MINOR', 'MINOR 6', 'MINOR 7', 'DIMINISHED', 'AUGMENTED']`
  - `RESONATOR_FREQ` (pid=3): `50..5000 Hz` (root pitch of the chord)
  - `RESONATOR_MASTERFREQ` (pid=4): `0.5..2.0` (global ±1 octave scaler)
- **CRITICAL FW 13.00 DSP Laws (Must Obey in Sync Code & Recipes!):**
  1. **Negative Feedback Octave Shift Law:** The factory default `RESONATOR_FDBK1..4 = -80%` phase-inverts the comb loop, emphasizing odd harmonics (hollow clarinet/sitar timbre) and **shifting perceived pitch roughly ONE OCTAVE BELOW `RESONATOR_FREQ`!**
     - *Rule for `Sync Key`:* When using negative feedback (`-70%` to `-85%`), dial `RESONATOR_FREQ` **one octave above** the desired perceived root (e.g., `220 Hz` to resonate warmly around `A2 = 110 Hz`, `329.6 Hz` to resonate around `E3 = 164.8 Hz`). With **positive feedback (`+65%` to `+80%`)**, perceived pitch sits directly at `RESONATOR_FREQ` with a brighter, full-harmonic timbre.
  2. **Overload & Runaway Self-Oscillation Prevention:**
     - Keep **`RESONATOR_LOC1..4 = "PRE"`** (bandpass *before* comb loop) so broadband pick transients are band-limited before entering the feedback delay lines.
     - Keep **`RESONATOR_Q1..4` low (`0.10–0.25`)** and `RESONATOR_MASTERQ = 1.0` for broad, warm, chord-friendly resonance (high `Q` > `1.5` + high feedback causes whistling spikes and overload!).
     - Keep `|RESONATOR_FDBK1..4|` at **`70–85%`** (never `> 92%` unattended) and trim `RESONATOR_INGAIN` (`70–85%`) if hot pickups clip the filters.
     - Optionally place a gentle Studio Compressor or post-Reverb downstream to catch resonant chord-stack peaks.
  3. **Bypass Mode Spillover Limit:** `RESONATOR_BYPASSMODE` only exposes `['THRU', 'MUTE FX OUT', 'MUTE OUT']` — **there is NO `MUTE FX IN` spillover mode!** On a parallel wet-only row, set **`RESONATOR_MIX = 100%`** and **`RESONATOR_BYPASSMODE = "MUTE OUT"`** (never `THRU`). If seamless spillover on bypass is desired, route an upstream send/volume or swell `RESONATOR_INGAIN` to `0%` instead of bypassing.
- **Live Chord-by-Chord MIDI Retuning (`ChordChangedEvent`) Reality:**
  - Changing `RESONATOR_FREQ` adjusts comb delay lengths, producing a subtle sitar/tape-like **pitch glide** across ringing tails.
  - **Best practice for `Sync Key`:** Offer two selectable Resonator sync modes:
    1. **Lock to Song Tonic (Default — Zero Artifacts):** Updates `RESONATOR_FREQ` + `RESONATOR_CHORD` once per song/section (e.g., `E Minor 7` for an E Dorian jam). 100% artifact-free.
    2. **Follow Live Chords (Jam Vamp Mode):** Fires on `ChordChangedEvent` for chords lasting ≥ 2 beats (1–4 bars per chord), paired with low `Q` (`0.10–0.15`), `PRE` filtering, moderate feedback (`-75%`), and downstream stereo Reverb that masks/beautifies the gentle morphing transition. Avoid on rapid 2-chords-per-bar bebop tempos.

### 2.2 `SYNTH` (`ENV ONLY` Mode) — Dynamics-Responsive Drone / Organ Pad
In **`SYNTH_TRACK1..3 = "ENV ONLY"`** mode, the FM9 disables pitch detection entirely and locks Voices 1–3 to exact frequencies (`SYNTH_FREQ1..3`) while your guitar's picking loudness opens and closes the synth's amplitude envelope. Because pitch detection is off, **full 6-string chords, double-stops, and fast licks NEVER glitch or mistrack!**

- **Authoritative FW 13.00 Sync Controls:**
  - `SYNTH_TRACK1..3` (pids 2, 13, 31): `['OFF', 'ENV ONLY', 'PITCH+ENV', 'QUANTIZE']`
  - `SYNTH_TYPE1..3` (pids 0, 11, 29): `['SINE', 'TRIANGLE', 'SQUARE', 'SAWTOOTH', 'RANDOM', 'WHT NOISE', 'PINK NOISE', 'OFF']`
  - `SYNTH_FREQ1..3` (pids 1, 12, 30): exact Hz (`40..4000 Hz` for V1/V2; `20..20000 Hz` for V3)
  - `SYNTH_SHIFT1..3` (`-24..+24` st) & `SYNTH_DETUNE1..3` (`-50..+50 ct`)
  - `SYNTH_ATTACK1..3` (`5..1000 ms`), `SYNTH_HICUT1..3` (`200..20000 Hz`), `SYNTH_Q1..3` (`0.5..10.0`)
  - `SYNTH_BYPASSMODE` (pid=26): `['THRU', 'MUTE FX OUT', 'MUTE OUT']` *(parallel row = `Mix 100%` + `MUTE OUT`!)*
- **Key FW 13.00 Fact (No Built-In Release Knob):**
  - The FM9 `SYNTH` block has per-voice **`SYNTH_ATTACK1..3`** (`5..1000 ms`) but **no built-in Release control** — volume decay follows your guitar strings naturally.
  - **The Pro Trick:** Set slow **`SYNTH_ATTACK1..3 = 350–650 ms`** (completely removes pick transients so the pad blooms smoothly behind your guitar) and route the `SYNTH` block into a **lush stereo `REVERB` (`Time 3.5–7.0 s`, `Low Cut 120 Hz`, `High Cut 3500 Hz`) or `PLEX`** on a parallel lane. The Reverb supplies an infinite, velvety release tail!
- **Best Voice Voicings for Song-Key & Live-Chord Sync:**
  - **Song-Key Modal Drone (Fits Every Chord in the Key):**
    - Voice 1: Root (e.g., `E2 = 82.41 Hz` or `A2 = 110.0 Hz`), `TRIANGLE`, `Pan = 0`, `HiCut = 700 Hz`
    - Voice 2: Perfect 5th (e.g., `B2 = 123.47 Hz` or `E3 = 164.81 Hz`), `SAWTOOTH` or `TRIANGLE`, `Detune = +7 ct`, `Pan = -65`, `HiCut = 950 Hz`
    - Voice 3: Octave (e.g., `E3 = 164.81 Hz` or `A3 = 220.0 Hz`), `TRIANGLE`, `Detune = -7 ct`, `Pan = +65`, `HiCut = 1100 Hz`
  - **Live Chord-Following Pad (`ChordChangedEvent`):**
    - Voice 1 = Chord Root (low register, `65–140 Hz`), Voice 2 = Chord 3rd (Major or Minor 3rd!), Voice 3 = Chord 5th (or 7th). Stepping oscillator frequencies on Beat-1 takes ~18 ms and sounds like a warm keyboardist changing chords cleanly underneath your playing!

---

## Section 3 — Keeping the Dry Guitar "Out Front" in a Backing-Track Mix (Jam-Band / Stereo Headphone Pocket)

When playing live guitar over **Real Loops / MRT3** stems (`drums`, `bass`, `keys/other`) on headphones, massive stereo effects quickly swallow your pick attack or turn muddy unless you separate **center dry punch** from **wide wet ambience**:

1. **Parallel Wet-Only Routing Law (Preferred for Big Ambient / Pitch / Synth / Resonator Layers):**
   - Keep your main dry Amp → Cab path untouched on the center spine (Row 3).
   - Split wet effects onto a parallel row with **`*_MIX = 100%`** (plus `*_KILLDRY = "ON"` where supported: `DELAY`, `REVERB`, `PITCH`, `MULTITAP`, `PLEX`), control wet blend strictly via **`*_LEVEL` (`-12.0` to `-5.0 dB`)**, and set Bypass Mode to:
     - **`MUTE IN`** / **`MUTE FX IN`** for spillover time FX (`DELAY`, `REVERB`, `PITCH`, `MULTITAP`, `PLEX`)
     - **`MUTE OUT`** for modulation/synth/resonator blocks without spillover (`CHORUS`, `FLANGER`, `PHASER`, `ROTARY`, `RESONATOR`, `SYNTH`) — **NEVER `THRU`**, which doubles dry by `+6 dB` and causes hollow comb filtering.
2. **Series Mix Guardrails (When Inline on Main Row):**
   - `Dual Diatonic` lead harmony: `25–45% Mix` (with `Delay 1 = 10–15 ms`, `Pan 1 = ±35..60` so dry stays dead-center).
   - `RESONATOR` (`CHORDAL`): `18–35% Mix` (subtle halo) up to `45–55%` (prominent sitar/pad).
   - `DELAY` / `REVERB`: `14–28%` for rhythmic groove/lead, `30–48%` for ambient Type-II washes.
3. **Wet EQ Pocket (Clear Bass & Keys Collisions):**
   - **Wet Low Cut (`150–250 Hz`):** `PITCH_HPFREQ`, `DELAY_LOCUT`, `REVERB_LOWCUT`, and Cab `CABINET_LOCUT` (`75–95 Hz`) clear space for backing-track kick drum and bass guitar.
   - **Wet High Cut (`2800–5500 Hz`):** `PITCH_LPFREQ` (`4500–6500 Hz`), `DELAY_HICUT` (`2500–4800 Hz`), `REVERB_HICUT` (`2800–4500 Hz`), and `SYNTH_HICUT1..3` (`700–1200 Hz`) keep wet tails velvety and behind your dry pick snap.
4. **Dynamic Ducking (Instant Articulation Under Fast Lines):**
   - On `DELAY` (`DELAY_ATTEN`, `DELAY_THRESH`, `DELAY_RELEASE`) and `REVERB` (`REVERB_ATTEN`, `REVERB_THRESH`, `REVERB_RELEASE`), dial **`ATTEN = 6–14 dB`**, **`THRESH = -42` to `-30 dB`**, **`RELEASE = 120–250 ms`**. While you play busy phrases, wet washes duck cleanly out of the way; the instant you pause or hold a note, the stereo ambience blooms back up!

---

## Section 4 — Headphone Monitoring Optimization on FM9 (Zero Ear Fatigue + Realistic Space)

Direct close-mic IRs/Dyna-Cabs in headphones lack physical room dissipation and interaural acoustic crossfeed, causing both **claustrophobic "in-the-center-of-your-skull" imaging** and **rapid high-frequency ear fatigue**.

1. **Cab Room & Air (`CAB` Block — Works Identically on `LEGACY` & `DYNA-CAB`):**
   - `CABINET_ROOMMIX = 12–22%`, `CABINET_ROOMSIZE = 8–15 m`, `CABINET_ROOMSHAPE = "ROOM"` (tight studio) or `"HALL"` (open), `CABINET_DIFFUSION = 40–65%`.
   - `CABINET_AIR = 5–15%`, `CABINET_AIRFREQ = 2500–4000 Hz` to restore open-air high-mid diffusion.
2. **Ear-Friendly Top & Bottom Cuts (`CAB` Block):**
   - Pull `CABINET_HICUT` / `CABINET_HICUT1` warmer than FRFR: **`5500–7500 Hz`** (even `5500–6200 Hz` on high-gain or bright Vox/Fender models) to eliminate fatiguing close-mic fizz.
   - Keep `CABINET_LOCUT` at **`75–95 Hz`** and restrain `CABINET_PROXIMITY1/2` (`0.0–2.5`) so closed-back headphones don't build up boomy low-end pressure.
3. **Amp-in-the-Room Early-Reflection Trick (`REVERB` Block — Zero Wash!):**
   - For dry punchy tones that still feel physically *in front* of you on headphones: use `REVERB` `Room: Medium Room` or `Room: Recording Studio C` with **`Pre-Delay = 0 ms`**, elevated **`REVERB_EARLYLEVEL` (`+2` to `+4 dB`)**, heavily attenuated **`Late Level` (`-30` to `-36 dB`)**, `Early Diffusion = 35%`, `Size = 25–35`, `Mix = 18–25%`.
4. **Stereo Width Without Phase Fatigue (`ENHANCER` & Panning):**
   - **`ENHANCER` (`ENHANCER_TYPE = "Modern"` or `"Stereoizer"`):** Preferred for headphones because frequency-dependent decorrelation widens cleanly while keeping bass centered (`ENHANCER_LOWCUT = 200–250 Hz`, `ENHANCER_WIDTH = 45–65%`, `ENHANCER_DEPTH = 30–55%`). Place **post-Cab** (and never upstream of a mono-summing `AMP`).
   - **`ENHANCER` (`Classic` Haas delay):** Keep `ENHANCER_WIDTH = 45–65%` (~9–13 ms); if the precedence effect pulls the image slightly toward the non-delayed ear on headphones, nudge `ENHANCER_PAN` (`Balance`) `+8` to `+12` toward the delayed side.
   - Avoid extreme hard `±100%` dry/early ping-pong hits poking one eardrum — keep dual-cab pans (`CABINET_PAN1/2`) gentle (`±25–45%`) and `DELAY_SPREAD` smooth (`55–80%`).
5. **Fletcher-Munson Low-Volume Feel:**
   - Headphone practice runs quieter than stage SPL, where human ears perceive less bass and less dynamic compression. Favor slightly warmer midrange, subtle amp dynamics/sag, and avoid harsh presence spikes.

---

## Section 5 — Gain Staging, Input Pad, Compressor GR & Multi-Scene Leveling

1. **Input 1 Pad ("Tickling the Red" Rule):**
   - Set `SETUP → I/O → Input → Input 1 Pad` with your **hottest guitar** so aggressive strums only *briefly flash* the top red `IN 1` LED (~`-6 dBFS` warning threshold), never staying solid red on normal chords.
   - Switching to lower-output single-coils naturally leaves extra headroom (and can be compensated cleanly via `DISTORT_TRIM` = Amp Input Trim, e.g., `1.25–1.50` for vintage single-coils vs. `0.75–0.85` for hot humbuckers).
2. **Compressor Gain Reduction (`COMP` Block) Sweet Spots:**
   - Place `COMP` post-`IN 1`, pre-`DRIVE`/`AMP`.
   - **Transparent leveling / feel:** `2–4 dB` GR on medium strums (never permanently pinned).
   - **Jam-band sustain / country / funk pop:** `5–8 dB` GR on attacks, blending `COMP_MIX = 60–80%` (parallel compression) so natural pick snap survives.
   - **Two common traps:** `0 dB` GR (threshold too high — comp does nothing except add `COMP_LEVEL` makeup gain) or `> 12 dB` constant GR (squashes dynamics and lifts pickup noise floor). Match unity gain with `COMP_LEVEL` when engaged vs. bypassed.
   - **Anti-Mud Sidechain Trick (Cliff Chase):** On `COMP` blocks with sidechain HPF, raising low-cut keeps heavy low-E palm mutes from pumping the entire compressor down.
3. **Cascaded Pre-Amp Gain Trap (Clean Amps + Boosts + Envelope Filters):**
   - Stacking **`COMP (+2 dB)` → `FILTER (Envelope Filter — resonant +6..+10 dB midrange peaks!)` → `DRIVE (Level > 5.0)`** into a high-headroom clean amp (`Shiver Clean`, `Deluxe Verb`, `AC-20`) easily pushes `OUT 1` past `0 dB` VU into digital clipping if `DISTORT_LEVEL` stays around `-10 dB`!
   - Always check `OUT 1` VU with **all stacked pre-amp blocks engaged**, and pull **`DISTORT_LEVEL`** down (often `-16` to `-12 dB` on clean/boosted scenes) — **NEVER use `DISTORT_MASTER`** for output leveling!
4. **Multi-Scene Leveling Hierarchy (Golden Rule):**
   - **Primary trim:** `AMP 1` **`DISTORT_LEVEL`** (when the scene uses its own Amp channel `A/B/C/D`), targeting **`0 dB` VU** for Clean/Rhythm and **`+2.5` to `+3.5 dB` VU** for Lead/Solo scenes.
   - **Shared Amp Channel fallback:** When two scenes share the *same* Amp channel (e.g., S1 Clean & S2 Clean+Boost both on `AMP 1 Ch A`), leave `DISTORT_LEVEL` balanced for the base scene and trim the alternate scene on **`OUTPUT 1` `OUTPUT_SCENE1..8`**.

---

## Section 6 — 5 Ready-to-Build "Showcase Recipes" (100% Verified FW 13.00 Controls)

### Showcase 1 — Twin-Guitar Key-Locked Diatonic Lead *(Soloing)*
- **Routing:** Serial **Post-Cab** (`AMP 1 → CAB 1 → PITCH 1 → DELAY 1 → REVERB 1 → OUT 1`)
- **Key Settings (`PITCH 1`):**
  - `PITCH_TYPE = "Dual Diatonic"`, `PITCH_SOURCE = "INPUT 1"` *(dry DI sidechain!)*, `PITCH_TRACKMODE = "NOTES"`, `PITCH_TRACKING = 2.5`
  - `PITCH_KEY` & `PITCH_SCALE` ← **auto-synced from active track** (e.g., `E `, `DORIAN`)
  - `PITCH_HARM1 = "3"`, `PITCH_LEVEL1 = 100%`, `PITCH_DETUNE1 = 4`, `PITCH_DELAY1 = 12 ms`, `PITCH_PAN1 = 35`
  - `PITCH_LEVEL2 = 0%` *(raise to `80%` with `PITCH_HARM2 = "-6"` and `PITCH_PAN2 = -35` for 3-part harmony)*
  - `PITCH_TEMPERAMENT = "JUST"`, `PITCH_FORMANT = "ON"`, `PITCH_GLIDE = 5 ms`
  - `PITCH_HPFREQ = 120 Hz`, `PITCH_LPFREQ = 7000 Hz`, `PITCH_MIX = 42%`, `PITCH_BYPASSMODE = "THRU"`

### Showcase 2 — Cascading Key-Locked Harp Shimmer *(Solos & Sparse Arpeggios)*
- **Routing:** **Parallel wet-only lane** post-Cab (`CAB 1` splits to Dry Spine + Parallel Row `PITCH 1 → REVERB 1` into `OUT 1`)
- **Key Settings (`PITCH 1`):**
  - `PITCH_TYPE = "Quad Diatonic Delay"`, `PITCH_SOURCE = "INPUT 1"`, `PITCH_TRACKMODE = "NOTES"`
  - `PITCH_KEY` & `PITCH_SCALE` ← **auto-synced from active track**
  - `PITCH_HARM1 = "3"`, `PITCH_HARM2 = "5"`, `PITCH_HARM3 = "8"`, `PITCH_HARM4 = "-8"`
  - `PITCH_DTEMPO1 = "1/8 DOT"`, `PITCH_DTEMPO2 = "1/4"`, `PITCH_DTEMPO3 = "1/4 DOT"`, `PITCH_DTEMPO4 = "1/2"`
  - `PITCH_FEEDBACK1 = 32%`, `PITCH_FEEDBACK2 = 32%`, `PITCH_FEEDBACK3 = 24%`, `PITCH_FEEDBACK4 = 18%`, `PITCH_FDBKMODE = "INDIVIDUAL"`
  - `PITCH_DETUNE1 = 5`, `PITCH_DETUNE2 = -5`, `PITCH_PAN1 = -65`, `PITCH_PAN2 = 65`, `PITCH_PAN3 = -90`, `PITCH_PAN4 = 90`
  - `PITCH_TEMPERAMENT = "JUST"`, `PITCH_FORMANT = "ON"`, `PITCH_HPFREQ = 170 Hz`, `PITCH_LPFREQ = 5000 Hz`
  - `PITCH_MIX = 100%`, `PITCH_KILLDRY = "ON"`, `PITCH_LEVEL = -8.0 dB`, `PITCH_BYPASSMODE = "MUTE IN"`

### Showcase 3 — Chord-Following Sympathetic Resonator Halo *(Both Comping Chords & Soloing!)*
- **Routing:** **Parallel wet-only lane** post-Cab (`CAB 1` splits to Dry Spine + Parallel Row `RESONATOR 1 → REVERB 1` into `OUT 1`)
- **Key Settings (`RESONATOR 1`):**
  - `RESONATOR_MODE = "CHORDAL"`, `RESONATOR_MASTERFREQ = 1.0`, `RESONATOR_INPUTMODE = "MONO"`
  - `RESONATOR_FREQ` & `RESONATOR_CHORD` ← **auto-synced from song tonic or live `ChordChangedEvent`** *(remember: with negative feedback, send `2 × rootHz` so perceived pitch lands cleanly in guitar fundamental range, e.g., `220 Hz` for warm A2 / `329.6 Hz` for E3!)*
  - `RESONATOR_FDBK1 = -78%`, `RESONATOR_FDBK2 = -78%`, `RESONATOR_FDBK3 = -72%`, `RESONATOR_FDBK4 = -72%`
  - `RESONATOR_LOC1..4 = "PRE"`, `RESONATOR_Q1..4 = 0.15`, `RESONATOR_MASTERQ = 1.0`, `RESONATOR_INGAIN = 80%`
  - `RESONATOR_PAN1 = -80`, `RESONATOR_PAN2 = -35`, `RESONATOR_PAN3 = 35`, `RESONATOR_PAN4 = 80`, `RESONATOR_MASTERPAN = 100%`
  - `RESONATOR_MIX = 100%`, `RESONATOR_LEVEL = -7.0 dB`, `RESONATOR_BYPASSMODE = "MUTE OUT"`
  - Downstream `REVERB 1` (parallel): `Hall: Medium Hall`, `Time = 3.0 s`, `REVERB_LOWCUT = 160 Hz`, `REVERB_HICUT = 4000 Hz`, `Mix = 40%` (smooths any live chord retuning morph!)

### Showcase 4 — Dynamics-Swelling Moog / Organ Root-5th-Octave Drone Pad *(Both Chords & Soloing!)*
- **Routing:** **Parallel wet-only lane** splitting right after `IN 1` (or post-`COMP 1`) through `SYNTH 1 → REVERB 1 (Cloud/Hall)` into `OUT 1` *(bypassing Amp/Cab so the pad stays synth-pure!)*
- **Key Settings (`SYNTH 1`):**
  - `SYNTH_TRACK1 = "ENV ONLY"`, `SYNTH_TRACK2 = "ENV ONLY"`, `SYNTH_TRACK3 = "ENV ONLY"` *(zero chord mistracking!)*
  - `SYNTH_TYPE1 = "TRIANGLE"`, `SYNTH_TYPE2 = "SAWTOOTH"`, `SYNTH_TYPE3 = "TRIANGLE"`
  - `SYNTH_FREQ1` (Root, e.g., `110.0 Hz` A2), `SYNTH_FREQ2` (5th or Chord 3rd, e.g., `164.81 Hz` E3), `SYNTH_FREQ3` (Octave, e.g., `220.0 Hz` A3) ← **auto-synced from song key or live chords**, `SYNTH_SHIFT1..3 = 0`
  - `SYNTH_DETUNE1 = 0`, `SYNTH_DETUNE2 = 7.0`, `SYNTH_DETUNE3 = -7.0`
  - `SYNTH_ATTACK1 = 450 ms`, `SYNTH_ATTACK2 = 550 ms`, `SYNTH_ATTACK3 = 600 ms`
  - `SYNTH_HICUT1 = 750 Hz`, `SYNTH_HICUT2 = 950 Hz`, `SYNTH_HICUT3 = 1100 Hz`, `SYNTH_Q1..3 = 1.8`
  - `SYNTH_LEVEL1 = 90%`, `SYNTH_LEVEL2 = 70%`, `SYNTH_LEVEL3 = 65%`, `SYNTH_PAN1 = 0`, `SYNTH_PAN2 = -65`, `SYNTH_PAN3 = 65`
  - `SYNTH_MIX = 100%`, `SYNTH_LEVEL = -9.0 dB`, `SYNTH_BYPASSMODE = "MUTE OUT"`
  - Downstream `REVERB 1`: `Time = 5.5 s`, `REVERB_LOWCUT = 120 Hz`, `REVERB_HICUT = 3500 Hz`, `Mix = 65%` (supplies lush infinite release tail!)

### Showcase 5 — Tempo + Key-Locked Space-Jam Arpeggiator *(Sustained Single Notes & Intro Swells)*
- **Routing:** **Parallel wet-only lane** post-Cab (`CAB 1` splits to Dry Spine + Parallel `PITCH 1 → DELAY 1/REVERB 1 → OUT 1`)
- **Key Settings (`PITCH 1`):**
  - `PITCH_TYPE = "Arpeggiator"`, `PITCH_SOURCE = "INPUT 1"`, `PITCH_ARPRUN = "ON"`
  - `PITCH_KEY` & `PITCH_SCALE` ← **auto-synced from active track** (e.g., `E `, `DORIAN`)
  - `PITCH_TEMPO = "1/16"` *(locked to FM9 Sync BPM!)*, `PITCH_NUMSTEPS = 8`, `PITCH_NUMREPEATS = 31` *(Infinite; or `1` for one-shot flourish)*
  - `PITCH_STEP1..8 = 0, 2, 4, 7, 9, 7, 4, 2` *(0-based scale degrees: root, 3rd, 5th, octave, 9th arch)*
  - `PITCH_THRESH = -42.0 dB` *(auto-restarts Step 1 on each new note attack; use `-100.0 dB` for continuous clock lock)*
  - `PITCH_AMPSHAPE = "UP / DOWN"`, `PITCH_AMPALPHA = 45%`, `PITCH_PANSHAPE = "SINE"`, `PITCH_PANALPHA = 80%`
  - `PITCH_GLIDE = 8 ms`, `PITCH_HPFREQ = 160 Hz`, `PITCH_LPFREQ = 5500 Hz`
  - `PITCH_MIX = 100%`, `PITCH_KILLDRY = "ON"`, `PITCH_LEVEL = -7.0 dB`, `PITCH_BYPASSMODE = "MUTE IN"`

---

## Section 7 — Ready-to-Paste "FM9 LLM Tone Ruleset" (For `fm9_rig_cohesion_rules.md`)

```markdown
7. **Key-Synced Pitch, Resonator & Synth Musical Pocket (Dry Guitar Out Front):**
   - **Diatonic Harmonies (`PITCH` — `Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, `Arpeggiator`):**
     - Place harmonizers and diatonic delays **post-Amp/post-Cab** (to prevent intermodulation distortion) and set **`PITCH_SOURCE = "INPUT 1"`** so the pitch detector reads clean dry pickups! Use `PITCH_TRACKMODE = "NOTES"`, `PITCH_TEMPERAMENT = "JUST"`, and `PITCH_FORMANT = "ON"`.
     - Humanize twin-guitar leads with `PITCH_DETUNE1 = 4..7`, `PITCH_DELAY1 = 10..16 ms`, `PITCH_PAN1 = ±35..55`, `PITCH_HPFREQ = 120–180 Hz`, `PITCH_LPFREQ = 5000–7000 Hz`, and `PITCH_MIX = 30–45%` (series) — remember `PITCH_HARM1..4` are 1-based (`"1"` unison, `"3"` third, `"5"` fifth, `"8"` octave), whereas `Arpeggiator` `PITCH_STEP1..16` are 0-based (`0, 2, 4, 7`).
     - Match the active track's key & mode on `PITCH_KEY` (`"A "`, `"E "`, `"Bb"`, etc.) and `PITCH_SCALE` (`"DORIAN"`, `"MIXOLYDIAN"`, `"AEOLIAN MIN"`, `"IONIAN MAJ"`, etc.). Warn/note that diatonic pitch shifters track single notes cleanly and should not be fed dense 6-string chords.
     - For `Quad Diatonic Delay` or `Arpeggiator`, prefer a **parallel wet-only lane** (`PITCH_MIX = 100%`, `PITCH_KILLDRY = "ON"`, `PITCH_LEVEL = -9` to `-6 dB`, `PITCH_BYPASSMODE = "MUTE IN"`) with `PITCH_FDBKMODE = "INDIVIDUAL"` so harmonies stay in key and dry pick attack stays out front.
   - **Sympathetic Chord Halos (`RESONATOR` `CHORDAL` — works for BOTH chords & solos):**
     - Set `RESONATOR_MODE = "CHORDAL"`, `RESONATOR_LOC1..4 = "PRE"`, low `RESONATOR_Q1..4 = 0.10–0.25`, `RESONATOR_INGAIN = 75–85%`, and safe feedback `|RESONATOR_FDBK1..4| = 70–85%` (never `> 90%`). Remember negative feedback (`-78%`) sounds **~1 octave below `RESONATOR_FREQ`**, so double `rootHz` for warm guitar-register sympathetic ring.
     - `RESONATOR` has no `MUTE FX IN` bypass; on a parallel lane use `RESONATOR_MIX = 100%`, `RESONATOR_LEVEL = -9` to `-6 dB`, `RESONATOR_BYPASSMODE = "MUTE OUT"` (or `18–35%` Mix in series).
   - **Dynamics-Swelling Drone Pads (`SYNTH` `ENV ONLY` — works for BOTH chords & solos):**
     - Set `SYNTH_TRACK1..3 = "ENV ONLY"` (never mistracks chords!), warm `TRIANGLE`/`SAWTOOTH` waves, `SYNTH_HICUT1..3 = 750–1200 Hz`, slow `SYNTH_ATTACK1..3 = 350–600 ms`, slight L/R detune (`±7 ct`) and pan spread (`±65`), and route on a parallel lane (`SYNTH_MIX = 100%`, `SYNTH_BYPASSMODE = "MUTE OUT"`, `SYNTH_LEVEL = -10` to `-7 dB`) into a stereo `REVERB` (which supplies the release tail since `SYNTH` has no release knob).
   - **Wet Ducking & Mix Clarity:**
     - On busy jam grooves with lush `DELAY`/`REVERB`, use `DELAY_ATTEN`/`REVERB_ATTEN` (`6–12 dB`), `THRESH` (`-40` to `-30 dB`), and `RELEASE` (`120–220 ms`) plus wet Low Cut (`150–250 Hz`) and High Cut (`2.8–5.0 kHz`) so fast lines punch cleanly out front while stereo tails bloom in the gaps.
```

---

## Section 8 — Zero-LLM Programmable Effect Profiles, Three-Tier Instant Switching & Live Musical Sync Architecture

> **Design Goal:** Make key-synced and chord-synced FM9 musical FX (`PITCH`, `RESONATOR`, `SYNTH`, plus headphone/mix macros on `CAB`/`REVERB`/`ENHANCER`) **100% programmable, customizable, and instantaneously switchable live while jamming — with ZERO LLM calls**, reusing `studio-fm9`'s pure-Java FW 13.00 SysEx engine (`Fm9DeviceClient`), deterministic layout solver (`Fm9GridLayoutSolver`), and semantic validator (`Fm9PlanValidator`).

---

### 8.1 Verified FW 13.00 Catalog & DSP Budget Truth Table

Every block limit, channel count, routing rule, and DSP weight below is verified directly against `fm9_fw13_unified_catalog.json`, `fm9_block_routing_metadata.json`, `Fm9SysexProtocol.java`, `Fm9DeviceClient.java`, and `SimFm9MidiTransport.java`.

> **Channel Count Fact (`channelsSupported`):** `fm9_fw13_unified_catalog.json` does not store a static `channelsSupported` field; live hardware reports `channelsSupported = (state >>> 4) & 0x07` per block in the `0x13` status dump (`Fm9SysexProtocol.parseStatusDump`), and both `Fm9DeviceClient` and `SimFm9MidiTransport` treat every playable block except `LOOPER` (1 ch) and `CONTROLLERS` (1 ch) as **4 independent hardware channels (`A`, `B`, `C`, `D`)**.

| Block Family | Effect IDs (`maxInstances`) | Channels | Catalog DSP CPU % | I/O Law | Parallel Wet-Only Support | Exact Parallel Bypass & Kill-Dry Controls | Notes / Hardware Caveats |
| --- | --- | :---: | :---: | --- | :---: | --- | --- |
| **`PITCH`** | `110, 111` (`2` in catalog) | **4 (`A–D`)** | **`8.0%`** | `STEREO_PRESERVING` | Yes | `PITCH_BYPASSMODE` (pid `41`) = `MUTE FX IN` or `MUTE IN`; `PITCH_KILLDRY` (pid `112`, enum `['OFF','ON']`) | Primary type `PITCH_TYPE` (pid `0`, 16 subtypes). Target `PITCH 1` (`eid=110`) for maximum hardware compatibility. |
| **`RESONATOR`** | `162, 163` (`2`) | **4 (`A–D`)** | **`3.0%`** | `STEREO_PRESERVING` | Yes | `RESONATOR_BYPASSMODE` (pid `36`, `['THRU','MUTE FX OUT','MUTE OUT']`) = **`MUTE OUT`**; **no `KILLDRY`** | Primary type `RESONATOR_MODE` (pid `0`, `['MANUAL','CHORDAL']`). No `MUTE FX IN` spillover mode. |
| **`SYNTH`** | `130, 131` (`2` in JSON; **1 on FM9 hardware**) | **4 (`A–D`)** | **`5.5%`** | **`MONO_SUM`** | Yes | `SYNTH_BYPASSMODE` (pid `26`, `['THRU','MUTE FX OUT','MUTE OUT']`) = **`MUTE OUT`**; **no `KILLDRY`** | Catalog overview confirms **1 instance on FM9, 4 channels** — always target **`SYNTH 1` (`eid=130`)**. `primaryTypePid = null` (configured per-voice via `SYNTH_TRACK1..3` + `SYNTH_TYPE1..3`). |
| **`REVERB`** | `66, 67` (`2`) | **4 (`A–D`)** | **`4.5%`** *(Econ `3.0%`, Ultra `7.5%`)* | `STEREO_PRESERVING` | Yes | `REVERB_BYPASSMODE` (pid `3`) = `MUTE FX IN`; `REVERB_KILLDRY` (pid `7`, **`numeric_enum` `[0..1]`**) | Runs on FM9's dedicated Reverb/Delay DSP core (`Fm9UnifiedCatalog.estimateDspLoadPct` adjusts `-1.5%` for Economy, `+3.0%` for Ultra-High). |
| **`ENHANCER`** | `122, 123` (`2`) | **4 (`A–D`)** | **`1.5%`** | `STEREO_PRESERVING` | **No** (serial only) | **No `BYPASSMODE`, no `MIX`** (`ENHANCER_LEVEL` pid `4` only) | Primary type `ENHANCER_TYPE` (pid `6`: `['Modern','Classic','Stereoizer']`). `Fm9TopologyValidator` blocks `ENHANCER` upstream of mono-summing `AMP`. |
| *Companion Refs* | `IN 1` (`37`), `OUT 1` (`42`), `COMP 1` (`46`), `DRIVE 1` (`118`), `AMP 1` (`58`), `CAB 1` (`62`), `DELAY 1` (`70`), `VOLPAN 1..4` (`102..105`) | 4 (`A–D`) | Base **`14.0%`** + `IN 1.0`, `COMP 3.0`, `DRV 5.0`, `AMP 4.5`, `CAB 5.5`, `DLY 4.5`, `OUT 1.0`, `VOLPAN 1.0` | — | — | Warning threshold **`72.0%`**, hard ceiling **`80.0%`** (`fm9_block_routing_metadata.json`). | `VOLPAN 4..1` (`1.0%` each) serve as automatic unity pass-through bridges when FM9's single-SysEx-shunt limit prevents creating extra shunts. |

---

### 8.2 Zero-LLM Effect Profile Model & Persistence (`Fm9FxProfile` / `Fm9FxProfileStore`)

New package: `com.studio.fm9.fx` (or unified inside `com.studio.fm9.sync`, depending only on `studio-events` and `jackson-databind` — zero `studio-harmonic` or LLM dependencies).

#### 8.2.1 Canonical Java Record & JSON Contract

```java
@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9FxProfile(
        int schemaVersion,                       // CURRENT = 1
        String id,                               // stable slug, e.g. "factory-twin-diatonic" or "user-phish-arp"
        String name,                             // UI display name, e.g. "Twin-Guitar Diatonic Lead"
        String category,                         // "HARMONY", "SHIMMER", "ARP", "RESONATOR", "SYNTH_PAD", "HEADPHONE_MIX"
        String notes,                            // short musical role hint ("Single-note leads", "Chords + solos")
        boolean builtIn,                         // true = immutable factory profile (cloneable to edit)
        String targetFamily,                     // "PITCH", "RESONATOR", "SYNTH", "ENHANCER", "CAB", "REVERB"
        int preferredInstance,                   // 1 (always 1 for SYNTH/PITCH)
        String subtype,                          // e.g. "Dual Diatonic", "CHORDAL", "Modern", or "" for SYNTH
        PlacementStrategy placement,             // SERIAL_POST_CAB | PARALLEL_POST_CAB | PARALLEL_PRE_AMP | IN_PLACE_ONLY
        List<CompanionBlockSpec> companionBlocks,// optional downstream tail e.g. REVERB 2 on parallel Synth/Resonator lane
        Map<String, Double> staticParams,        // continuous/numeric_enum PIDs: "PITCH_MIX" -> 42.0, "PITCH_STEP1" -> 0.0
        Map<String, String> staticEnums,         // enum PIDs: "PITCH_SOURCE" -> "INPUT 1", "PITCH_TEMPERAMENT" -> "JUST"
        DynamicSyncBinding syncBinding,          // automatic key/scale/chord/Hz rewrite rules
        List<MacroKnobSpec> macros,              // 3..5 compact live-tweakable controls for Tab 5 & Drawer
        String preferredBankSlot,                // optional default Performance Bank channel hint: "A".."D" or ""
        long updatedAtEpochMs
) {
    public enum PlacementStrategy {
        SERIAL_POST_CAB,      // insert_block after CAB 1 (e.g. Dual Diatonic, Enhancer)
        PARALLEL_POST_CAB,    // add_parallel_branch splitFrom CAB 1 -> mergeInto REVERB/DELAY/OUTPUT 1 (wetOnly=true)
        PARALLEL_PRE_AMP,     // splitFrom INPUT 1/COMP 1 -> mergeInto REVERB/OUTPUT 1 (falls back to PARALLEL_POST_CAB if span > 5)
        IN_PLACE_ONLY         // never modifies grid topology; operates on existing block(s) (e.g. Headphone CAB macro)
    }

    public enum SyncCadence {
        OFF,
        SONG_KEY,             // updates on ArrangementLoaded / SectionChanged / manual key override
        SMART_CHORDS,         // PITCH: holds Song Key on diatonic chords, shifts only on borrowed/outside chords (V7 -> HARM. MINOR)
        LIVE_CHORDS           // updates on ChordChangedEvent (duration >= 2 beats) + falls back to SONG_KEY
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DynamicSyncBinding(
            SyncCadence defaultCadence,
            boolean bindPitchKey,                // writes PITCH_KEY ("A ".."Ab" with exact natural trailing spaces)
            boolean bindPitchScale,              // writes PITCH_SCALE ("DORIAN", "MIXOLYDIAN", "IONIAN MAJ", ...)
            boolean bindResonatorRootHz,         // writes RESONATOR_FREQ (auto 2x when active/profile FDBK1 < 0)
            boolean compensateNegFeedback2x,     // true by default per FW 13.00 Resonator Negative Feedback Octave Law
            int rootRegisterOctave,              // target perceived octave (e.g. 2 -> A2=110 Hz, 3 -> E3=164.81 Hz)
            boolean bindResonatorChord,          // writes RESONATOR_CHORD from active ChordQualityKind or song mode tonic
            SynthVoiceMode synthVoiceMode,       // NONE | ROOT_FIFTH_OCTAVE | LIVE_CHORD_TRIAD | LIVE_CHORD_SEVENTH
            boolean bindTempoDivisionFromProfile // keeps tempo-locked PITCH_DTEMPO1..4 / PITCH_TEMPO synced to FM9 Sync BPM
    ) {
        public enum SynthVoiceMode { NONE, ROOT_FIFTH_OCTAVE, LIVE_CHORD_TRIAD, LIVE_CHORD_SEVENTH }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CompanionBlockSpec(
            String family,                       // e.g. "REVERB"
            int preferredInstance,               // e.g. 2 (falls back to merging before existing REVERB 1 if CPU > 76%)
            String subtype,                      // e.g. "Hall: Medium Hall"
            Map<String, Double> staticParams,
            Map<String, String> staticEnums
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MacroKnobSpec(
            String label,                        // e.g. "Harm 1", "Wet Level", "Feedback", "Attack", "Width"
            String paramName,                    // exact FW 13.00 symbolic param name, e.g. "PITCH_HARM1"
            String controlKind,                  // "CONTINUOUS" | "ENUM" | "NUMERIC_ENUM"
            Double minOverride,                  // optional tighter musical sweet-spot range (e.g. Level -24..0 dB)
            Double maxOverride,
            Double stepOverride,
            List<String> curatedOptions          // optional short dropdown subset (e.g. ["3","5","-6","8","-8"])
    ) {}
}
```

#### 8.2.2 Example JSON Profile (`~/.practice-studio/fm9-fx-profiles/user-e-dorian-halo.fx.json`)

```json
{
  "schemaVersion": 1,
  "id": "factory-resonator-halo",
  "name": "Sympathetic Resonator Halo",
  "category": "RESONATOR",
  "notes": "Open-piano/sitar resonance — works on both full chords and solos",
  "builtIn": true,
  "targetFamily": "RESONATOR",
  "preferredInstance": 1,
  "subtype": "CHORDAL",
  "placement": "PARALLEL_POST_CAB",
  "companionBlocks": [],
  "staticParams": {
    "RESONATOR_MASTERFREQ": 1.0,
    "RESONATOR_FDBK1": -78.0, "RESONATOR_FDBK2": -78.0,
    "RESONATOR_FDBK3": -72.0, "RESONATOR_FDBK4": -72.0,
    "RESONATOR_Q1": 0.15, "RESONATOR_Q2": 0.15, "RESONATOR_Q3": 0.15, "RESONATOR_Q4": 0.15,
    "RESONATOR_MASTERQ": 1.0, "RESONATOR_INGAIN": 80.0,
    "RESONATOR_PAN1": -80.0, "RESONATOR_PAN2": -35.0, "RESONATOR_PAN3": 35.0, "RESONATOR_PAN4": 80.0,
    "RESONATOR_MASTERPAN": 100.0,
    "RESONATOR_MIX": 100.0, "RESONATOR_LEVEL": -7.0
  },
  "staticEnums": {
    "RESONATOR_MODE": "CHORDAL",
    "RESONATOR_INPUTMODE": "MONO",
    "RESONATOR_LOC1": "PRE", "RESONATOR_LOC2": "PRE", "RESONATOR_LOC3": "PRE", "RESONATOR_LOC4": "PRE",
    "RESONATOR_BYPASSMODE": "MUTE OUT"
  },
  "syncBinding": {
    "defaultCadence": "LIVE_CHORDS",
    "bindPitchKey": false,
    "bindPitchScale": false,
    "bindResonatorRootHz": true,
    "compensateNegFeedback2x": true,
    "rootRegisterOctave": 2,
    "bindResonatorChord": true,
    "synthVoiceMode": "NONE",
    "bindTempoDivisionFromProfile": false
  },
  "macros": [
    { "label": "Wet Level", "paramName": "RESONATOR_LEVEL", "controlKind": "CONTINUOUS", "minOverride": -24.0, "maxOverride": 0.0, "stepOverride": 0.5 },
    { "label": "Master Fdbk", "paramName": "RESONATOR_MASTERFDBK", "controlKind": "CONTINUOUS", "minOverride": -90.0, "maxOverride": 85.0, "stepOverride": 2.0 },
    { "label": "Resonance Q", "paramName": "RESONATOR_MASTERQ", "controlKind": "CONTINUOUS", "minOverride": 0.1, "maxOverride": 2.5, "stepOverride": 0.05 },
    { "label": "Chord", "paramName": "RESONATOR_CHORD", "controlKind": "ENUM" }
  ],
  "preferredBankSlot": "A"
}
```

#### 8.2.3 Built-In Factory Library & User Persistence (`Fm9FxProfileStore`)

- **Storage path:** `~/.practice-studio/fm9-fx-profiles/<slug>.fx.json` (plus `banks/<slug>.bank.json` for custom 4-slot Performance Banks), following the exact atomic tmp-write + `ATOMIC_MOVE` pattern in `StudioProfileStore.java` (using `StudioSettings.defaultDataDir().resolve("fm9-fx-profiles")`).
- **Built-in Read-Only Factory Profiles (`Fm9BuiltinFxProfiles`):** Compiled in Java (zero external file dependency) and always listed first, cloneable with 1 click into user profiles:
  1. **Twin-Guitar Diatonic Lead** *(Showcase 1 — `PITCH 1` `Dual Diatonic`, `SERIAL_POST_CAB`, `SMART_CHORDS`, Slot A)*
  2. **3-Part Twin Harmony** *(Variation — `PITCH 1` `Dual Diatonic`, `PITCH_HARM1 = "3"`, `PITCH_HARM2 = "-6"`, `PITCH_LEVEL2 = 80%`, `PITCH_PAN1 = 40`, `PITCH_PAN2 = -40`)*
  3. **Cascading Harp Shimmer** *(Showcase 2 — `PITCH 1` `Quad Diatonic Delay`, `PARALLEL_POST_CAB`, `SONG_KEY`, Slot B)*
  4. **Space-Jam Arpeggiator** *(Showcase 5 — `PITCH 1` `Arpeggiator`, `PARALLEL_POST_CAB`, `SONG_KEY`, Slot C)*
  5. **4-Voice Choir/Horn Swell** *(Variation — `PITCH 1` `Quad Diatonic`, `PARALLEL_POST_CAB`, `SONG_KEY`, Slot D)*
  6. **Sympathetic Resonator Halo** *(Showcase 3 — `RESONATOR 1` `CHORDAL` neg-fdbk `-78%`, `PARALLEL_POST_CAB`, `LIVE_CHORDS`)*
  7. **Bright Acoustic Resonator** *(Variation — `RESONATOR 1` `CHORDAL` pos-fdbk `+70%`, 1× `RESONATOR_FREQ`, `SONG_KEY`)*
  8. **Moog / Organ Root-5th-Octave Drone** *(Showcase 4 — `SYNTH 1` `ENV ONLY`, `PARALLEL_POST_CAB` merging upstream of `REVERB 1`, `SONG_KEY`)*
  9. **Chord-Following Synth Pad** *(Variation — `SYNTH 1` `ENV ONLY`, `LIVE_CHORD_TRIAD`, slow `450 ms` attack, `LIVE_CHORDS`)*
  10. **Headphone Stereoizer Width** *(Mix Macro — `ENHANCER 1` `Stereoizer` / `Modern`, `SERIAL_POST_CAB`, `OFF`)*
  11. **Headphone Cab Room & Cuts** *(Mix Macro — wraps `Fm9HeadphoneVoicer` logic, `IN_PLACE_ONLY` on active `CAB` blocks, `OFF`)*
- **"Save Current Hardware Block as Profile" (Zero-LLM Hardware Capture):**
  - Reads the active channel's `DecodedParamValue` map from the selected live `RigBlockSnapshot` (`controller.selectedLiveBlock()`), filters to `activeOnSubtype() && !modifierDriven()`, strips block-bypass and dynamic sync keys (replacing them with `DynamicSyncBinding` flags if the block is `PITCH`/`RESONATOR`/`SYNTH`), detects whether the block currently sits on the spine (`SERIAL_POST_CAB`) or an off-spine parallel lane (`PARALLEL_POST_CAB` / `PARALLEL_PRE_AMP`), and saves atomically to `~/.practice-studio/fm9-fx-profiles/<slug>.fx.json`.

---

### 8.3 Three-Tier Instant Switching Architecture (Real FM9 FW 13.00 Speed & Audio Continuity)

Real CoreMIDI timings in `CoreMidiFm9Transport.java` establish our exact latency budget:
- `MIN_INTER_FRAME_GAP_MS = 14 ms` between outbound USB SysEx frames.
- `DEFAULT_SETTLE_MS = 270 ms` post-write settle inside `executeAndVerifyBlockBatch` before `0x1F` readback.
- `TOPOLOGY_CELL_PACE_MS = 45 ms` per cell clear/place + `TOPOLOGY_SETTLE_MS = 220 ms` post-topology settle.
- Full `readFullRigSnapshot()` reads every on-grid block via `0x1F` (~400–800 ms on a 12-block preset).

```mermaid
flowchart LR
    Click["User clicks Profile / Slot Pill"] --> CheckGrid{"Block already on 6×14 grid?"}
    CheckGrid -- "Yes, matches pre-loaded Ch A/B/C/D" --> T0["Tier 0 (~6–15 ms)<br/>setChannel (0x0B) + setBypass (0x0A)<br/>Zero audio gap · Zero 0x1F read"]
    CheckGrid -- "Yes, different subtype/params" --> T1["Tier 1 (~50–150 ms audible)<br/>Single-block delta batch write<br/>Auto-sync Key/Scale/Hz in same burst"]
    CheckGrid -- "No, block missing from grid" --> T2["Tier 2 (~400–800 ms)<br/>Fm9GridLayoutSolver + Fm9PlanValidator<br/>+ applyPlan (auto-Undo · ZERO LLM)"]
    T0 --> SyncTail["Sync dirty Key/Hz if stale<br/>(~14–28 ms unverified burst)"]
    T1 --> BgVer["Async 0x1F single-block verify<br/>(+270 ms settle off audio critical path)"]
```

#### Tier 0 — Instant Hardware Channel & Bypass Switch (`~6–15 ms` single frame; `~20–30 ms` channel + engage; **Zero Audio Gap**)
- **Mechanism:** Because `PITCH 1`, `RESONATOR 1`, and `SYNTH 1` each expose **4 hardware channels (`A/B/C/D`)**, pre-loading 4 profiles across Channels A–D lets switching happen via a single `Fm9DeviceClient.setChannel(block, 1, "A".."D")` (`0x0B`) plus optional `setBypass(block, 1, false)` (`0x0A`).
- **Why it's instant:** Skips `readFullRigSnapshot()`, skips `270 ms` settle, and skips `0x1F` bulk dumps completely. Round-trip is bounded purely by 1–2 SysEx ACK exchanges (`~6–15 ms` per frame + `14 ms` inter-frame gap if both channel and bypass change).
- **Spillover Cross-Block Switching:** When switching from `PITCH 1` (engaged) to `RESONATOR 1` (bypassed) in a Performance Bank, issue **`setBypass("RESONATOR", 1, false)` FIRST**, then **`setBypass("PITCH", 1, true)`** (`PITCH_BYPASSMODE = "MUTE FX IN"` + `PITCH_KILLDRY = "ON"`). Pitch shimmer tails ring out smoothly over the entering Resonator with zero silence gap.
- **Channel Fingerprint Matching:** `Fm9FxProfileRouter` computes a lightweight parameter fingerprint against each channel `0..3` decoded from `RigBlockSnapshot.rawAllChannelsWire16()` (already in memory!). If any channel `A..D` already matches the requested profile's static parameters (ignoring dynamic Key/Scale/Hz), Tier 0 wins automatically — even if the preset was pre-built in FM9-Edit! If only the song key changed since that channel was loaded, Tier 0 switches channel first (`~10 ms`) and immediately appends the 1–3 key/Hz frames (`+14–42 ms`).

#### Tier 1 — Fast In-Place Single-Block Re-Voicing (`~50–150 ms` audible; Zero Topology Rewrite)
- **When used:** Target block family is already on the grid (e.g., `PITCH 1` is present, and the user picks a 5th Pitch profile not currently staged in Ch A–D, or edits a profile's macros).
- **Why NOT naive `applyPlan`:** `NativeFm9ToneEngine.applyPlan()` runs a full `readFullRigSnapshot()` (~500 ms) before writing. Instead, Tier 1 uses a dedicated **`Fm9DeviceClient.applyBlockDeltaFast(effectId, deltaOps, verifyInBackground)`** path:
  1. Auto-arms `Undo` once (if `!snapshotStatus().undoAvailable()`, preserving existing Undo across sequential auditions) directly from the cached `< 2.5 s` `FullRigSnapshot` (**0 ms extra MIDI**).
  2. Diffs the profile's resolved `staticParams` + `staticEnums` + **live `DynamicSyncBinding` Key/Scale/Hz values** against the block's active channel `DecodedParamValue` map so only changed PIDs transmit.
  3. Sends `primaryTypePid` (`set_type`) first (when subtype changes), followed immediately by changed params (`N` frames × `14 ms` ≈ **`42–150 ms`** to audible hardware switch!).
  4. Runs single-block `0x1F` verification (`270 ms` settle + 1 straggler retry, reusing `executeAndVerifyBlockBatch`) after the burst completes, updating `Fm9WorkbenchController` cleanly without blocking audible tone changeover.
  5. **Fallback:** If the cached rig snapshot is stale or Undo cannot be armed from cache, cleanly falls back to `Fm9PlanValidator.validate` + `NativeFm9ToneEngine.applyPlan(prop, /* preserveExistingUndo = */ true)`.

#### Tier 2 — Deterministic Zero-LLM Topology Placement (`~400–800 ms` single insert; `~600–1200 ms` parallel lane)
- **When used:** The profile's `targetFamily` is not yet on the `6×14` grid.
- **Zero-LLM Pipeline (same pattern as `Fm9HeadphoneVoicer.buildProposal`):**
  1. Construct a deterministic `ParsedPlanSpec` from `Fm9FxProfile`:
     - `SERIAL_POST_CAB` → `insert_block` (`after: "CAB 1"`, `position: "post"`), followed by `set_type`, `set_enum`, `set_param` (including live Key/Scale/Hz!), `set_bypass(false)`.
     - `PARALLEL_POST_CAB` → `add_parallel_branch` (`splitFrom: "CAB 1"`, `mergeInto: <REVERB 1 or DELAY 1 if downstream, else OUTPUT 1>`, `wetOnly: true`, `blocks: [target (+ optional companion REVERB 2)]`), enforcing `*_MIX = 100%`, `*_KILLDRY = "ON"` (for `PITCH`/`REVERB`/`DELAY`), and exact `parallelBypass` (`MUTE FX IN` for `PITCH`/`REVERB`, `MUTE OUT` for `RESONATOR`/`SYNTH`). Merging `SYNTH 1` / `RESONATOR 1` upstream of existing `REVERB 1` gives `SYNTH` a natural lush release tail for `0%` extra CPU!
     - `PARALLEL_PRE_AMP` (`SYNTH 1`) — **FM9 Shunt-Free Span Rule:** Because FM9 FW 13.00 allows at most 1 SysEx shunt and `Fm9GridLayoutSolver.applyAddParallelBranch` bridges excess column spans using unused `VOLPAN 4..1` hops (`max 4` free hops), a long spine (`col(merge) - col(INPUT 1) - 1 > branchBlocks + freeVolpans`) cannot run a direct `INPUT 1 → SYNTH 1 → OUTPUT 1` branch without `set_topology`. **Deterministic fallback:** anchor `splitFrom: "CAB 1"` (`PARALLEL_POST_CAB`, span 1–3 cols) with `SYNTH_TRACK1..3 = "ENV ONLY"`, `SYNTH_MIX = 100%`, `SYNTH_BYPASSMODE = "MUTE OUT"`. Because `MIX = 100%` mutes all guitar audio and `ENV ONLY` only reads amplitude envelope, the output remains **100% pure un-distorted synthesizer tone** while fitting every FM9 preset with 0–1 `VOLPAN` hops!
  2. Validate deterministically through **`Fm9PlanValidator.validate(spec, freshRig, catalog)`** (enforces parallel wet-only dry-path safety, mono-summing rules, subtype-active PIDs, and `<= 80.0%` CPU ceiling).
  3. Apply via **`NativeFm9ToneEngine.applyPlan(proposal, /* preserveExistingUndo = */ true)`** (auto-arms lossless `Undo`/`A/B` on first audition, executes minimal `0x01 0x32`/`0x35` grid diff with rollback protection, batches block writes, verifies `0x1F` readback). **Zero LLM tokens, zero network calls.**

#### 8.3.1 Pre-Stage "Sync FX Performance Bank" (1-Click Jam Rig Prep)
A **`Fm9FxPerformanceBank`** bundles up to **4–6 profiles** across `PITCH 1` (`Ch A/B/C/D`) + optional parallel `RESONATOR 1` (`Ch A/B/C/D`) + optional parallel `SYNTH 1` (`Ch A/B/C/D`) and stages them onto the active preset in a single deterministic Tier-2 + multi-channel batch (~2–3 s once before jamming), leaving every bank block **bypassed** (except Slot 1 if auditioning) and pre-synced to the active song key so **every single switch during the jam is Tier 0 (`~6–15 ms`)!**

- **Default "Sync FX Bank" Layout & Verified CPU Math:**
  - Typical live preset (`IN 1 → COMP 1 → DRIVE 1 → AMP 1 → CAB 1 → DELAY 1 → REVERB 1 (Normal) → OUT 1`): **`43.0%`** catalog CPU (`14.0` base + `29.0` blocks).
  - **Lite Bank (`+11.0%` → `54.0%`):**
    - `PITCH 1` (`+8.0%`, parallel wet-only post-Cab): **Ch A** = Dual Diatonic Lead *(Note: `PITCH_MIX = 100%`, `PITCH_LEVEL = -6 dB` on parallel lane works for ALL 4 Pitch subtypes without rewiring!)*, **Ch B** = Quad Diatonic Delay Shimmer, **Ch C** = Space-Jam Arpeggiator, **Ch D** = Quad Diatonic Choir Swell.
    - `RESONATOR 1` (`+3.0%`, parallel wet-only post-Cab): **Ch A** = Sympathetic Halo (`-78%`), **Ch B** = Bright Acoustic (`+70%`), **Ch C** = Deep Sub-Drone (`RESONATOR_MASTERFREQ = 0.5`), **Ch D** = Ambient Wash (`-84%`).
  - **Full Bank (`+16.5%` → `59.5%`, or `+21.0%` → `64.0%` with dedicated `REVERB 2`):**
    - Adds `SYNTH 1` (`+5.5%`, parallel wet-only merging upstream of `REVERB 1`, `ENV ONLY`): **Ch A** = Root-5th-Octave Moog Drone, **Ch B** = Live Chord Triad Pad, **Ch C** = Warm Sine Sub-Organ, **Ch D** = Bright Saw Poly-Bloom.
    - Optional `REVERB 2` (`+4.5%` Normal / `+3.0%` Economy) on the Synth/Resonator lane is automatically omitted (routing into existing `REVERB 1`) if `projectedCpuPct > 76.0%` (checked against live `readHardwareCpuPct()` via `0x01 0x37` when available, else `catalog.estimateDspLoadPct(...)`, hard-capped at `<= 80.0%`).

---

### 8.4 Live Musical Sync Conductor (`Fm9MusicalSyncConductor`)

Sibling to `Fm9TempoSyncConductor` in `com.studio.fm9.sync`, sharing the same single-thread daemon scheduler pattern (`fm9-musical-sync`) and strict read-only dependency on `studio-events` (`StudioEventBus`).

#### 8.4.1 Exact `studio-events` Subscriptions Today & Minimal Event Addition

**Already available in `studio-events` today (verified in `StudioEvent.java`, `JamSectionSummary.java`, `ActiveChord.java`, `ChordQualityKind.java`):**
1. **`StudioEvent.ArrangementLoadedEvent`** → reads `sections.get(activeSectionIndex)` → extracts `JamSectionSummary.keyLabel()`, `modeLabel()`, `bpm()`.
2. **`StudioEvent.SectionChangedEvent`** → reads `activeSection.keyLabel()`, `activeSection.modeLabel()`, `activeSection.bpm()`.
3. **`StudioEvent.ChordChangedEvent`** → reads `current` (`ActiveChord`: `rootSemitone()` `0=C..11=B`, `ChordQualityKind quality` across all 27 qualities, `chordTonePitchClasses()`, `durationBeats()`), `bpm()`, `beatsPerBar()`, `source()`.
4. **`StudioEvent.HarmonicEngineChangedEvent`** → resets stale chord cache when switching between `REAL_STEM_LOOPER` and `CHORDPULSE_LLM`.

**Minimal new additions required in `studio-events` (zero breaking changes):**
1. Add one record to `StudioEvent` sealed interface:
   ```java
   /** Published on manual key/mode overrides (Fretboard tab or FM9 Sync bar) or tracks without section metadata. */
   record KeyContextChangedEvent(
           String keyLabel,
           String modeLabel,
           HarmonicSource source,
           boolean manualOverride,
           long timestampNanos
   ) implements StudioEvent {}
   ```
2. Persist `fm9SyncKeyEnabled` and per-engine sync/register preferences in `StudioSettings` (backwards-compatible constructor overload matching `fm9SyncBpmEnabled` / `fm9HeadphonesMode`).

#### 8.4.2 Non-Destructive Concurrency, Undo/A-B & Debounce Guarantees
1. **Preserves `Undo` & `A/B` 100%:** Dedicated **`Fm9DeviceClient.sendLiveParamsFast(int effectId, List<LiveParamWrite> writes)`** sends raw `0x01 0x09`/`0x01 0x52` frames (obeying ordinal-0 → `0x01 0x52 0.0f`!) under `Fm9DeviceClient.lock` **without** touching `undoSnapshot`, `slotASnapshot`, `slotBSnapshot`, or triggering `0x1F` readback (~14 ms/frame = `~14–42 ms` per update).
2. **Respects `busy` & Staged Plans (`pendingProposal`):** Takes `BooleanSupplier pausedSupplier` (`() -> controller.isBusy() || controller.isPlanStaged()`). While paused, incoming key/chord updates coalesce into `latestDesiredState` with **zero MIDI writes** (so background sync never drifts a staged plan or triggers `pendingPlanStaleReason`), flushing immediately once idle/confirmed/discarded.
3. **Zero-Noise Grid Guard & Bypass Policy:**
   - **Zero MIDI frames sent** if none of `PITCH`, `RESONATOR`, or `SYNTH` exists on `controller.fullSnapshot()`.
   - **`SONG_KEY` updates** write to all present eligible blocks on track/section load — even if bypassed — so engaging a pre-staged block via Tier 0 is instantly in key.
   - **`LIVE_CHORDS` updates** write **only to currently engaged** (`!bypassed`) `RESONATOR` (`CHORDAL`) and `SYNTH` (`ENV ONLY` / `OFF`) blocks (and `PITCH` only if set to `SMART_CHORDS` / `EVERY_CHORD`), skipping modifier-driven PIDs (`modifierDriven == true`).
4. **Dynamic Negative-Feedback Sign Check (`RESONATOR`):** Inspects the live block's `RESONATOR_FDBK1` sign before computing `RESONATOR_FREQ` — applies `2×` when `fdbk1 < 0` and `1×` when `fdbk1 >= 0` so custom positive-feedback profiles sound in the exact intended octave.
5. **Rapid-Chord Guard (`>= 2.0 beats`):** Optional duration guard (`durationBeats >= 2.0`) + short coalesce debounce (`25–60 ms`) prevents rapid 2-chords/bar passing changes from causing continuous comb-filter swoops on `RESONATOR` while keeping Beat-1 jam-vamp changes crisp.

---

### 8.5 Compact UI Integration (Tab 5 `Fm9RigTabPanel` + `368 px` `Fm9ToneDrawer`)

#### 8.5.1 Tab 5 (`Fm9RigTabPanel`) — 3rd Lower-Left Tab: `"Sync FX Profiles"`
Mounted beside `"Block Inspector"` and `"Gain & Leveling"` in `Fm9RigTabPanel.lowerLeftTabs`:
- **Header Strip:** `Sync Key` toggle pill (`♪ E Dorian` / `Key Off`) + `Load Sync Bank ▾` (Lite/Full pre-stage with live CPU preview `CPU 43% → 59%`) + `+ Save Live Block` (captures current hardware block as a reusable `.fx.json` profile).
- **Profile List + Filter Pills (`All | Pitch | Resonator | Synth | Mix/HP`):**
  - Displays factory + user profiles with role tag (`Leads` / `Chords+Leads`), **live Tier badge** (`⚡ Ch A` = Tier 0 instant, `● Ready` = Tier 1 in-place, `+ Install` = Tier 2 zero-LLM placement), `Clone`/`Delete`, and `Stage Diff` toggle.
  - Single click = instant Tier 0/1/2 switch (auto-arms `Undo` if unarmed, preserving existing `Undo` across sequential auditions).
- **3–5 Live Macro Controls Strip:** Dynamically renders the active profile's `MacroKnobSpec` sliders/combos (`Harm 1`, `Wet Level`, `Feedback`, `Attack`, `HiCut`, `Chord`), writing debounced (`80 ms`) updates directly to FM9 with 1-click `Save` / `Save As…`.
- **Per-Engine Live Sync Matrix + Manual Audition Trigger Strip:** Per-engine cadence/register selectors (`PITCH`: `Off | Song Key | Smart Chords | Every Chord`; `RESONATOR`: `Off | Song Key | Live Chords` + `Low/Mid/High`; `SYNTH`: `Off | Song Key (R+5+8) | Live Chords (R+5+8) | Live Chords (Triad)` + `Low/Mid/High`) plus quick manual `I`, `IV`, `V7`, `vi`, `bVII` audition triggers for testing with no backing track running.

#### 8.5.2 Tab 1 Performance Cockpit Drawer (`Fm9ToneDrawer`, `368 px` wide)
Adds **one compact `30 px` Performance Sync FX Strip** directly under `Fm9MiniChainBar`:

```text
┌────────────────────────────────────────────────────────────────────┐
│ ● 018 Shiver                  [♫ 115] [↺]                         │ ← existing Row 1
│ [1][2][3][4][5][6][7][8]                                           │ ← existing Scene bar
│ [Undo] [A/B]                              [ ] Whole Rig            │ ← existing Row 3
│ [======== 6×14 Mini Chain Bar ========] [Grid ↗]                   │ ← existing MiniChainBar
├────────────────────────────────────────────────────────────────────┤
│ [♪ E Dor]  [1:Harm] [2:Shim] [3:Arp] [4:Reso]  [▾]                 │ ← NEW 30px Sync FX Strip
└────────────────────────────────────────────────────────────────────┘
```

- **`[♪ E Dor]`:** Toggle `Sync Key` on/off (synced with Tab 5 header pill).
- **`[1]..[4]` bank-slot pills:** Bound to 4 favorite Performance Bank slots (`Tier 0` instant `~10–28 ms` switch; clicking the active slot toggles bypass cleanly with spillover).
- **`[▾]` overflow popover:** Quick access to all saved profiles, `Load Sync FX Bank`, and jump to Tab 5 `Sync FX Profiles`.

---

### 8.6 Phased Implementation & Verification Roadmap

1. **Phase A — Profile Schema, Persistence & Factory Library (`Fm9FxProfile`, `Fm9FxProfileStore`, `Fm9BuiltinFxProfiles`, `Fm9FxProfileCapture`):** JSON round-trip, atomic save/delete, and catalog validation asserting every factory parameter/subtype/enum is active in FW 13.00.
2. **Phase B — Musical Math & Live Conductor (`Fm9MusicalMath`, `Fm9MusicalSyncConductor`, `Fm9DeviceClient.sendLiveParamsFast`, `StudioEvent.KeyContextChangedEvent`, `StudioSettings`):** Full `SimFm9MidiTransport` tests verifying ordinal-0 (`0x01 0x52`) wire readback, `Smart Chords` (`V7 → HARM. MINOR`), `RESONATOR` `2×`/`1×` feedback-sign polarity, `SYNTH_SHIFT1..3` pre-compensation, `>= 2.0`-beat rapid-chord guard, `busy`/`isPlanStaged()` pause-and-flush, and 100% `Undo`/`A/B` preservation.
3. **Phase C — Three-Tier Router & Performance Bank (`Fm9FxProfileRouter`, `Fm9PerformanceBankBuilder`):** Offline `SimFm9MidiTransport` tests verifying exact frame counts per tier (Tier 0 = 1–2 frames via channel fingerprint, Tier 1 = delta-only frames, Tier 2 = `Fm9PlanValidator`-validated placement + `SYNTH` span-aware post-Cab merge upstream of `REVERB 1` + `<= 80%` CPU ceiling + single-click `Undo` rollback across sequential auditions).
4. **Phase D — UI Integration & LLM Cohesion Sync (`Fm9FxProfilePanel`, Tab 5 header pill, `30 px` `Fm9ToneDrawer` strip, `StudioApp` wiring, and pasting Section 7 into `fm9_rig_cohesion_rules.md`):** Headless EDT Swing tests + 2× HiDPI visual check + live FM9 FW 13.00 hardware check.
