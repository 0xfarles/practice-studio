# FM9 Rig Cohesion, Gain-Staging & Musical Pocket Laws (FW 13.00)

1. **Volatile Edit-Buffer Discipline & Unity Gain Staging:**
   - Never use `DISTORT_MASTER` for output volume matching. On non-master-volume and Class-A amps (`1959SLP`, `59 Bassguy`, `AC-20`, `Class-A 30W`), `Master` controls power-tube saturation and cathode sag; always level-match scenes or model changes using `DISTORT_LEVEL` (in dB, typically `-16.0` to `-6.0 dB`) or `CABINET_LEVEL`.
   - When engaging a front-end `DRIVE` boost into an already-breaking-up amp (e.g., `Tube Drive`, `T808`, `Klon`/`PI Fuzz` into `AC-20` or `Deluxe Verb`), keep Drive knob low (`1.0–3.5`) and Level moderately high (`6.0–8.0`), or use the Amp's built-in `DISTORT_BOOST` + `DISTORT_BOOSTTYPE` + `DISTORT_CUT` to tighten low-end bloom before clipping.

2. **Circuit-Honest Tone Shaping (Never Fight the Amp Topology):**
   - **`CLASS_A_NO_NFB` (`AC-20`, `Class-A 15W/30W`, `Matchbox D-30`, `Wrecker`):** Zero negative feedback — `DISTORT_PRESENCE` and `DISTORT_DEPTH` are disconnected! Tame top-end glassiness with `DISTORT_PAHICUT` (`Hi Cut`, `0..10`) or `DISTORT_HICUT` (`200..20000 Hz`).
   - **`MESA_MARK_PRE_TMB_GEQ` (`USA MK IIC+`, `USA MK IV`, `USA JP`):** TMB sits *before* overdrive! Keep `DISTORT_BASS` low (`0.5–2.5`), `DISTORT_TREBLE` high (`6.5–8.5`), and sculpt low-end punch + mid scoop on the 5-band Mark GEQ (`DISTORT_EQONOFF = "ON"`, `DISTORT_EQ1..5`).
   - **`FENDER_PASSIVE_TMB` (`Deluxe Verb`, `Double Verb`, `Vibrato Verb`, `59 Bassguy`):** Keep `DISTORT_BASS` around `2.5–4.0` when `DISTORT_DRIVE > 5.0` to avoid farty low-string flub; remember `DISTORT_BRIGHT` is dramatic at low Drive and subtle at high Drive.

3. **Cab & Mix Pocket Alongside MRT3 / Real Loops Rhythm Section:**
   - Because Practice Studio pairs live guitar with **MRT3 (`bass`, `drums`, `other`/keys)** or **Real Loops** stems, roll off sub-bass mud below `70–95 Hz` (`CABINET_LOCUT` / `CABINET_LOCUT1`) so guitar never collides with bass/kick, and gently roll off harsh fizz above `6.5–9.5 kHz` (`CABINET_HICUT` / `CABINET_HICUT1`) for warm soundboard cohesion.
   - Keep `DELAY` and `REVERB` `Mix` tasteful (`14–28%` for rhythmic groove/lead, `30–48%` for ambient/Type-II washes) with `Low Cut` (`120–250 Hz`) and `High Cut` (`2.5–5.5 kHz`) on wet repeats so fast jam-band articulation stays clear in front of the wash.

4. **Tempo-Synced Time FX & Subdivisions:**
   - Whenever Practice Studio has an active track BPM, lock rhythmic delays, tremolos, multi-taps, and plex washes using the hardware tempo (`set_tempo` `[30..250]` BPM) plus exact `TEMPO` enum subdivisions (`"1/4"`, `"1/8 DOT"`, `"1/8"`, `"1/4 TRIP"`) rather than arbitrary free-running milliseconds, unless an analog slapback (`75–135 ms`, `TEMPO = "NONE "`) is specifically desired.

5. **Signal-Chain Placement & Modifier Safety:**
   - Place `COMP`, `WAH`, `FILTER` (envelope/auto-wah), `PITCH` (whammy/octave), and `DRIVE` **pre-amp**; place `CHORUS`, `PHASER`/`FLANGER` (lush stereo), `DELAY`, `MULTITAP`, `PLEX`, `REVERB`, and `ENHANCER` **post-cab** (or between Amp and Cab if mono vintage).
   - Respect parameters flagged `[MODIFIER-DRIVEN]` (e.g., Pedal 1 controlling Wah Control or Pitch Control) — do not overwrite live expression-pedal targets unless explicitly requested.

6. **Parallel Routing & FM9 3-Core DSP Discipline (`6×14` Grid):**
   - Whenever a wet effect (`DELAY`, `REVERB`, `MULTITAP`, `PLEX`, `PITCH`, `CHORUS`, `FLANGER`, `PHASER`, `ROTARY`) runs on a **parallel branch** alongside a dry path that rejoins downstream, set `*_MIX = 100%`, control wet blend using `*_LEVEL` (`-12` to `-6 dB`), and set `*_BYPASSMODE = "MUTE FX IN"` (for spillover time FX) or `"MUTE OUT"` (for modulation FX) — NEVER `"THRU"`, which doubles the dry signal by `+6 dB` and causes hollow comb filtering.
   - Keep total estimated FM9 DSP load at or below `80%` (FM9 mutes audio around `80–82%`). Never place `ENHANCER` upstream of a mono-summing `AMP` block.

7. **Key-Synced Pitch, Resonator & Synth Musical Pocket (Dry Guitar Out Front):**
   - **Diatonic Harmonies (`PITCH` — `Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, `Arpeggiator`):**
     - Place harmonizers and diatonic delays **post-Amp/post-Cab** (to prevent intermodulation distortion) and set **`PITCH_SOURCE = "INPUT 1"`** so the pitch detector reads clean dry pickups! Use `PITCH_TRACKMODE = "NOTES"`, `PITCH_TEMPERAMENT = "JUST"`, and `PITCH_FORMANT = "ON"`.
     - Humanize twin-guitar leads with `PITCH_DETUNE1 = 4..7`, `PITCH_DELAY1 = 10..16 ms`, `PITCH_PAN1 = ±35..55`, `PITCH_HPFREQ = 120–180 Hz`, `PITCH_LPFREQ = 5000–7000 Hz`, and `PITCH_MIX = 30–45%` (series) — remember `PITCH_HARM1..4` are 1-based (`"1"` unison, `"3"` third, `"5"` fifth, `"8"` octave), whereas `Arpeggiator` `PITCH_STEP1..16` are 0-based (`0, 2, 4, 7`).
     - Match the active track's key & mode on `PITCH_KEY` (`"A "`, `"E "`, `"Bb"`, etc.) and `PITCH_SCALE` (`"DORIAN"`, `"MIXOLYDIAN"`, `"AEOLIAN MIN"`, `"IONIAN MAJ"`, etc.). Warn/note that diatonic pitch shifters track single notes cleanly and should not be fed dense 6-string chords.
     - For `Quad Diatonic Delay` or `Arpeggiator`, prefer a **parallel wet-only lane** (`PITCH_MIX = 100%`, `PITCH_KILLDRY = "ON"`, `PITCH_LEVEL = -9` to `-6 dB`, `PITCH_BYPASSMODE = "MUTE FX IN"`) with `PITCH_FDBKMODE = "INDIVIDUAL"` so harmonies stay in key and dry pick attack stays out front.
   - **Sympathetic Chord Halos (`RESONATOR` `CHORDAL` — works for BOTH chords & solos):**
     - Set `RESONATOR_MODE = "CHORDAL"`, `RESONATOR_LOC1..4 = "PRE"`, low `RESONATOR_Q1..4 = 0.10–0.25`, `RESONATOR_INGAIN = 75–85%`, and safe feedback `|RESONATOR_FDBK1..4| = 70–85%` (never `> 90%`). Remember negative feedback (`-78%`) sounds **~1 octave below `RESONATOR_FREQ`**, so double `rootHz` for warm guitar-register sympathetic ring.
     - `RESONATOR` has no `MUTE FX IN` bypass; on a parallel lane use `RESONATOR_MIX = 100%`, `RESONATOR_LEVEL = -9` to `-6 dB`, `RESONATOR_BYPASSMODE = "MUTE OUT"` (or `18–35%` Mix in series).
   - **Dynamics-Swelling Drone Pads (`SYNTH` `ENV ONLY` — works for BOTH chords & solos):**
     - Set `SYNTH_TRACK1..3 = "ENV ONLY"` (never mistracks chords!), warm `TRIANGLE`/`SAWTOOTH` waves, `SYNTH_HICUT1..3 = 750–1200 Hz`, slow `SYNTH_ATTACK1..3 = 350–600 ms`, slight L/R detune (`±7 ct`) and pan spread (`±65`), and route on a parallel lane (`SYNTH_MIX = 100%`, `SYNTH_BYPASSMODE = "MUTE OUT"`, `SYNTH_LEVEL = -10` to `-7 dB`) into a stereo `REVERB` (which supplies the release tail since `SYNTH` has no release knob).
   - **Wet Ducking & Mix Clarity:**
     - On busy jam grooves with lush `DELAY`/`REVERB`, use `DELAY_ATTEN`/`REVERB_ATTEN` (`6–12 dB`), `THRESH` (`-40` to `-30 dB`), and `RELEASE` (`120–220 ms`) plus wet Low Cut (`150–250 Hz`) and High Cut (`2.8–5.0 kHz`) so fast lines punch cleanly out front while stereo tails bloom in the gaps.
