<p align="center">
  <img src="../docs/images/concept_fm9_hero.png" alt="Studio FM9 console architecture: Harmonic State (BPM, Key, Live Chords) and FX Profiles &amp; AI (37 Profiles, Diff Plan) converging through the Real-Time Sync Engine (Zero-Gap Ch A-D, Live Hz on a 6x14 routing grid) to drive Fractal FM9 hardware (FW 13.00, Volatile RAM)" width="100%" />
</p>

<h1 align="center">Studio FM9 — Live Musical Sync &amp; AI Rig Workbench</h1>

<p align="center">
  <strong>Turns your Fractal FM9 into a harmonically aware studio instrument synced live to every key, chord, and tempo change in Practice Studio.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-25%2B-f5b041?style=flat-square&logo=openjdk&logoColor=white" alt="Pure Java 25+" />
  <img src="https://img.shields.io/badge/FM9-FW%2013.00%20SysEx-f59e0b?style=flat-square" alt="Fractal FM9 FW 13.00 SysEx" />
  <img src="https://img.shields.io/badge/Live%20Sync-7%20Key%2FChord%20Engines-2dd4bf?style=flat-square" alt="7 Live Key and Chord Synced Engines" />
  <img src="https://img.shields.io/badge/FX%20Profiles-37%20Zero--LLM%20Built--Ins-a78bfa?style=flat-square" alt="37 Zero-LLM FX Profiles" />
  <img src="https://img.shields.io/badge/Safety-Volatile%20RAM%20Only-10b981?style=flat-square" alt="Volatile RAM Only" />
  <a href="../README.md"><img src="https://img.shields.io/badge/Studio-Practice%20Studio%20v2-38bdf8?style=flat-square" alt="Back to Practice Studio v2" /></a>
</p>

---

## Why Integrate the FM9 with Practice Studio?

A guitar modeler normally plays blind — it has no idea what key the jam is in, what chord just landed on Beat 1, or that the band just drifted from `106` to `109 BPM`. And while an AI prompt is great at designing rigs and dialing amp circuits, **an LLM can never re-tune a resonator, harmonizer, synth pad, or ring modulator in 15 milliseconds on a chord change**.

Because `studio-fm9` runs directly inside Practice Studio over the shared `StudioEventBus` alongside **Real Loops**, **ChordPulse**, **Jam Deck**, and the **Dynamic Fretboard** — with zero external sidecars — three layers work together as one live instrument:

1. **Real-Time Harmonic Sync (`Sync Key` + `Sync BPM`):** Hardware pitch, comb, filter, synth, ring-mod, EQ, and tempo engines track the song and every chord change live — zero audio dropouts, zero Undo clobber.
2. **Zero-LLM Instant FX Profiles (`37` Built-Ins):** One-click auditioning across Melodic Lead, Triad Comping, Multitap Delay, and Key-Synced textures with automatic `Swap FX` cleanup and `6–15 ms` Channel `A–D` switching.
3. **Context-Aware AI Rig Workbench:** Natural-language `Ask` and `Plan Tone` grounded in both your live `6×14` hardware grid *and* the active track's Key, Mode, and BPM — always reviewed in a visual `Diff Overlay` before touching the unit.

---

## Live Musical Sync (`Sync Key` & `Sync BPM`) — The Secret Weapon

- **`Sync BPM` (`SysEx 0x14`):** Automatically locks FM9 hardware tempo (delays, tremolos, arpeggiators, and LFO subdivisions) to **Real Loops** or **ChordPulse** — smoothly tracking organic **`Type-II Wander`** tempo drift without touching your `Undo` snapshot.
- **`Sync Key` — 7 Live Key & Chord-Synced DSP Engines:** Whenever any supported block sits on your `6×14` grid, `Fm9MusicalSyncConductor` tunes it off the Swing EDT in real time while leaving modifier-driven parameters untouched:

| FM9 Block | What You Hear Live | Sync Intelligence | CPU Cost |
| --- | --- | --- | --- |
| **`PITCH`** | Twin-guitar diatonic harmonies, cascading harp shimmer, tempo+key arpeggiator | **`Smart Chords`** holds Song Key on diatonic chords and shifts automatically on borrowed chords (`V7 → HARM. MINOR`) | `~14–18.5%` |
| **`RESONATOR`** | Open-piano / sitar sympathetic chordal halo | Both `CHORDAL` and **`MANUAL` mode** — voices all **27 chord qualities** (`sus2`, `add9`, `maj9`, `m9`, `m11`, `m7b5`) with `2×` neg-feedback pitch law & `<2`-beat rapid-chord guard (`Skip <2b`) | `~4.5%` |
| **`SYNTH`** | Dynamics-swelling Moog/organ Root+5th+8ve drone or live chord triad pad | `ENV ONLY` voices track Song Key or Live Chords, merged upstream of `REVERB 1` for a lush release tail | `~6.5%` |
| **`MULTITAP`** | Chord-tuned comb echoes, vocal bandpass echoes, or glassy in-key bell repeats | 3 built-in 4-tap engines (`COMBTIME1..4`, `FREQ1..4`, `RINGFREQ1..4`) — **0% extra CPU** on presets that already include `MultDly 1` | `0%` extra *(or `~9%`)* |
| **`FILTER`** | Single-string sympathetic tube / sitar tonic drone | Auto-tracks `Feedback Comb` (`FILTER_COMBTIME`) — **never** touches standard boosts or EQs | `~1.5%` |
| **`RINGMOD`** | Moog-style in-key organ overtones & SSB bell frequency shifter | Locks `RINGMOD_COARSE` (fine-compensated) when `TRACK = OFF` so sidebands stay musical | `~2.0%` |
| **`PEQ`** | Polyphonic 5-band chord-harmonic acoustic bloom out of your dry amp | Only syncs deliberate narrow-Q (`Q ≥ 3.5`) 5-band peaking banks — **never** hijacks normal tone EQ | `~2.0%` |

- **Interactive Audition Strip (Tab 5):** Even without a backing track playing, lock any Key/Mode manually or tap **`I` / `i7` / `IV` / `V7` / `vi` / `bVII`** test buttons to hear every synced block follow live — synced bidirectionally with the Dynamic Fretboard via `KeyContextChangedEvent`.

---

## Zero-LLM FX Profiles & Instant Switching (`37` Built-Ins)

<p align="center">
  <img src="../docs/images/fm9_sync_fx_profiles.png" alt="FM9 Rig tab (⌘5) showing the live 6x14 routing grid above the Sync FX Profiles workbench with Swap FX, 6 role filter pills, Tier badges, Live Macros, Harmony Interval Quick-Pills, and the Live Musical Sync Engine Matrix" width="100%" />
</p>
<p align="center">
  <em><strong>Tab 5 — Sync FX Profiles:</strong> live <code>6×14</code> grid with <code>♫ 106</code> &amp; <code>♪ E Dor</code> sync pills, <code>Swap FX</code> auto-cleanup, 6 role filter pills, Live Macros + Harmony Interval Quick-Pills (<code>+3rd</code>..<code>-6th</code>), and the per-engine Live Musical Sync Matrix.</em>
</p>

### Role-Based Library & `Swap FX` vs. `Stack`

- **6 Role Filter Pills (`All | Lead | Comping | Multitap | Sync Key | Mix / HP`):** Click any profile to audition FW 13.00 catalog-verified sounds with zero LLM latency — from Holdsworth Ducked Lead Clouds, pedal-free Auto-Swell Violin Clouds, Micro-Pitch H3000 stereo leads, Ducking/Tape delays, and Solo Mid-Push to Harmonic Tremolo, Auto-Panner, Funk Snap Triad Comp, Script 90 Vibe, TC 1210 Wide Expander, CE-2 Sparkle, plus all **18** live Key/Chord-synced textures.
- **`Swap FX` vs. `Stack`:** **`Swap FX`** (on by default) lets you click down the table with **zero CPU creep** — automatically removing previously table-installed blocks while **never deleting blocks that came with your preset** (only bypassing them). Uncheck to **`Stack`** multiple FX simultaneously.

### Three-Tier Instant Switching

- **`⚡ Ch A–D` (Tier 0, ~6–15 ms, zero audio gap):** Pre-stage Channels `A–D` via **`Bank ▾`** (`Lite` or `Full` bank) for glitch-free mid-jam switching with spillover-first bypass order.
- **`● Ready` (Tier 1, ~50–150 ms):** Fast single-block delta write when the block already sits on your grid, automatically adapting series vs. parallel `Mix` and `Kill-Dry`.
- **`+ Install` (Tier 2, ~400–800 ms, zero LLM):** Deterministic grid placement + live Key/Chord tuning in one burst (`Shift+Click` or **`Stage Diff`** previews in Diff Overlay first).

### Performance Sync FX Strip, 4 Role Banks & Live Macros

<p align="center">
  <img src="../docs/images/cockpit_fm9_tone.png" alt="Performance Cockpit showing the right-docked FM9 Tone Control drawer with the compact Mini-Chain Bar, the 30 px Performance Sync FX Strip ([♪ E Dor] [1:Harm] [2:Shim] [3:Arp] [4:Reso] [▾]), and the Human-in-Command Plan Review Card" width="100%" />
</p>
<p align="center">
  <em><strong>Performance Cockpit (<code>⌘'</code> Drawer):</strong> the <code>30 px</code> <strong>Performance Sync FX Strip</strong> (<code>[♪ E Dor] [1:Harm] [2:Shim] [3:Arp] [4:Reso] [▾]</code>) sits directly under the Mini-Chain Bar for 1-click mid-jam FX swaps without leaving your chords or MRT3 console.</em>
</p>

Switch **4 Role Banks** right from the `30 px` strip's **`▾`** menu or Tab 5's **`Bank ▾`** menu, **`Pin ▾`** any profile into Slots `1–4`, sculpt **Live Macros** and **Harmony Interval Quick-Pills** (`+3rd`, `+5th`, `+6th`, `+8ve`, `-3rd`, `-6th`), or capture any dialed-in live hardware block to reusable `.fx.json` with **`+ Save Block`**:

| Role Bank | Slot 1 | Slot 2 | Slot 3 | Slot 4 |
| --- | --- | --- | --- | --- |
| **Sync Key Bank** | `1:Harm` *(Twin-Guitar Diatonic)* | `2:Shim` *(Cascading Harp Shimmer)* | `3:Arp` *(Space-Jam Arpeggiator)* | `4:Reso` *(Sympathetic Resonator Halo)* |
| **Melodic Lead Bank** | `1:Boost` *(Solo Mid-Push)* | `2:Duck` *(Ducking Stereo Delay)* | `3:Wide` *(Micro-Pitch H3000)* | `4:SynLd` *(Synth Lead Tracker)* |
| **Triad Comping Bank** | `1:Snap` *(Funk Snap Triad Comp)* | `2:Trem` *(Harmonic Tremolo)* | `3:Vibe` *(Script 90 Vibe)* | `4:Ping` *(Dub Ping-Pong)* |
| **Multitap Bank** | `1:Holds` *(Holdsworth Lead Cloud)* | `2:Swell` *(Auto-Swell Violin)* | `3:Circ` *(Lexicon Circular Groove)* | `4:CombK` *(Chord-Tuned Comb)* |

---

## `6×14` Grid Workbench, `Shunt / ← Back` & AI Layout Synthesis

<p align="center">
  <img src="../docs/images/fm9_rig_grid_diff.png" alt="FM9 Rig tab (⌘5) in Diff Overlay mode showing +NEW Phaser 1, -DEL Chorus 1, parallel wet-only Row 2 MultiTap + Plex Shimmer branch, live-vs-proposed Block Inspector with AC-20 circuit notes, and Human-in-Command Confirm & Send card" width="100%" />
</p>
<p align="center">
  <em><strong>Diff Overlay &amp; Block Inspector (<code>⌘5</code>):</strong> explicit <code>+NEW</code>, <code>-DEL</code>, and amber <code>⇄</code> move cues with emerald parallel wet-only cables, subtype-active parameter diffs, amp circuit dossier notes, and gated <code>✓ Confirm &amp; Send</code>.</em>
</p>

- **Live `6×14` Grid & Block Inspector (`⌘5`):** Click any cell to inspect active subtype parameters, toggle bypass (`Space`), switch Channels `A–D`, edit values inline, or read amp circuit dossiers (`CLASS_A_NO_NFB`, `MESA_MARK_PRE_TMB_GEQ`, etc.).
- **Cable-Preserving `Shunt` / `← Back` Block Parking:** Need DSP headroom on a packed 14-block preset? Click **`Shunt`** on any unused block to park it in memory — reclaiming its CPU while keeping every cable wired (automatically falling back to a bypassed unity `VOLPAN THRU` bridge when the FM9's 1-SysEx-shunt limit is reached). Click **`← Back`** (or double-click the tile) anytime to restore all 4 channels bit-for-bit.
- **Streaming AI Tone & Multi-Row Layout Planner:** Use **`Ask`** for read-only tone advice, or **`Plan Tone`** / **`Whole Rig`** for surgical tweaks and multi-row parallel wet-only rig synthesis (`Mix = 100%`, `MUTE FX IN` / `MUTE OUT`, `-9 dB` Level). Follow the live streaming reasoning trace and inspect every edit on the **`Diff Overlay`** — **nothing touches the FM9 until you click `✓ Confirm & Send` (`⌘Enter`)**.
- **`Headphones` Mode & 1-Click `Voice HP`:** Toggle **`Headphones`** to bias AI plans for close-ear monitoring, or click **`Voice HP`** for instant zero-LLM Cab Room, Air, Hi-Cut (`6500 Hz`), and Lo-Cut (`80 Hz`) voicing across both `LEGACY` and `DYNA-CAB` blocks.

---

## Live Gain Staging, Scene Leveling & Noise Gate Calibration

Switch the lower-left pane of Tab 5 (`⌘5`) to **`Gain & Leveling`** to level presets objectively instead of guessing by ear:

- **Opt-In `~12 Hz` Live Hardware Telemetry:** Toggle **`Live Meters`** to stream real FM9 `IN 1`, stereo `OUT 1 L/R` VU (`0 dB` red line = `-12 dBFS`), exact `0x01 0x37` hardware CPU %, and Amp plate dynamics.
- **1-Click `Strum-to-Target` Scene Auto-Leveler:** Choose a target (`Clean / Rhythm 0.0 dB VU`, `Lead / Solo +2.5 dB VU`, etc.), strum for `2.5 s`, and apply the exact dB trim — **never touching `Master Volume`** and automatically picking **`OUTPUT 1 Scene Level`** whenever two scenes share the same `AMP 1` channel.
- **1-Click `Silence-to-Calibrate` Noise Gate & Static Audit:** Capture `2 s` of idle pickup hum to calibrate `Input 1` Gate threshold cleanly, or stage 1-click fixes from the built-in static gain-staging audit.

---

## Quickstart, Live Workflow & Shortcuts

### Typical 30-Second Jam Flow

1. **Launch Studio** with your FM9 plugged in via USB (`./scripts/run-studio.sh`) — or explore offline with the full stateful `6×14` hardware simulator (`./scripts/run-fake.sh`).
2. **Start a Real Loop or ChordPulse groove** on Tab 1 and enable **`Sync BPM`** + **`Sync Key`** (`♪ E Dor`) in the right-docked FM9 drawer (`⌘'`).
3. **Audition textures mid-jam** by tapping Slots `1–4` on the `30 px` Performance Sync FX Strip, switching Role Banks (`▾`), or clicking down Tab 5's `Sync FX Profiles` with **`Swap FX`** armed — zero CPU creep, zero audio gaps on Tier-0 channels.
4. **Reshape or level anytime:** use **`Plan Tone`** / **`Whole Rig`** with the **`Diff Overlay`** to add parallel wet lanes, **`Shunt`** unused blocks for instant CPU headroom, or hit **`Undo`** once to restore all 4 channels cleanly.

```sh
# Offline 6×14 FM9 hardware simulator (zero physical FM9 required)
./scripts/run-fake.sh

# Live USB-MIDI FM9 over macOS CoreMIDI (plug FM9 in via USB before launch)
./scripts/run-studio.sh
```

| Shortcut / Gesture | Action |
| --- | --- |
| `⌘5` / `⌘'` | Jump to full-width **`FM9 Rig`** workbench / toggle Tab 1 **`FM9 Tone`** drawer |
| `Space` *(Grid)* | Toggle Bypass / Engage on the selected block in `Live Grid` mode (auto-arms `Undo`) |
| `Shift + Click` *(FX Row)* | Preview any Zero-LLM FX profile on the **`Diff Overlay`** before sending |
| `⌘Enter` *(Review Card)* | **`✓ Confirm & Send`** staged AI or Diff Overlay plan to volatile RAM |

---

## Hardware Safety & Under the Hood

`studio-fm9` is built so you can audition sounds and reshape grids mid-jam without ever risking saved presets or wedging USB-MIDI:

- **Volatile RAM Only (`Fm9WireGuard`):** Structurally blocks `0x01 0x26` Flash `STORE`, `0x19` user-cab reads, and `GLOBAL` writes — changing presets or power-cycling always returns cleanly to your saved FM9 flash.
- **Lossless 4-Channel `Undo` & `A/B`:** Captures full `6×14` grid + all 4 channels (`A–D`) raw `wire16` buffers before edits, preserved cleanly across `Sync BPM`, `Sync Key`, and sequential FX auditions so one **`Undo`** unwinds the whole session.
- **Live CPU Limit Guard & Auto-Rollback:** Checks live `0x01 0x37` hardware CPU against a **`78%`** safe pre-install ceiling (suggesting unused blocks to `Shunt`) and automatically rolls back if post-apply CPU crosses **`≥ 81%`**.

<details>
<summary><strong>Architecture, FW 13.00 Catalog &amp; Offline Simulator Specs</strong></summary>

| Component | Details |
| --- | --- |
| **USB Transport** | Pure Java 25 in-process macOS `CoreMIDI.framework` over Project Panama FFM — zero sidecar daemons |
| **SysEx Codec & Safety** | 32-bit `6×14` (`84`-cell) grid codec (`0x01 0x2E` / `0x32` / `0x35`), `0x1F` bulk readback verification, mandatory `Fm9WireGuard` allowlist |
| **FW 13.00 Unified Catalog** | **`38` blocks**, **`1,535` named PIDs**, subtype-conditioned parameter visibility, amp circuit topologies, and structured blockdocs |
| **Offline `6×14` Simulator** | Full stateful hardware simulator (`SimFm9MidiTransport`) — test every grid, profile, sync engine, and diff offline via `./scripts/run-fake.sh` (or `--fake-fm9`) |

</details>

---

*Part of [Personal Guitar Practice Studio (v2)](../README.md) · Licensed under [Apache-2.0](../LICENSE) · See [NOTICE](../NOTICE) for third-party attributions. Fractal Audio, FM9, Axe-Fx, DynaCab, and FM9-Edit are trademarks of Fractal Audio Systems; this is an independent MIDI/SysEx interoperability project.*
