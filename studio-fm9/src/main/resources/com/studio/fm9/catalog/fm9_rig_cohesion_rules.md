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
