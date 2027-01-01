<p align="center">
  <img src="docs/images/concept_architecture_fm9.png" alt="Practice Studio core architecture: symmetrical dual-track pipeline pairing Live Guitar through FM9 Control (USB-MIDI, AI Tone, 6x14 routing grid) and Backing Bed through Sync Engine (BPM, Key, Chords) with a vertical live sync link, both converging into Magenta RT3 with docked Fine-Tune to drive a reacting Live AI Band" width="100%" />
</p>

<h1 align="center">Personal Guitar Practice Studio (v2)</h1>

<p align="center">
  <strong>A live desktop guitar cockpit that replaces static backing tracks with a reacting local AI jam band on Apple Silicon.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-25%2B-f5b041?style=flat-square&logo=openjdk&logoColor=white" alt="Java 25+" />
  <img src="https://img.shields.io/badge/UI-FlatLaf%203.6%20Studio%20Dark-2dd4bf?style=flat-square" alt="FlatLaf 3.6 Studio Dark" />
  <img src="https://img.shields.io/badge/Audio-48%20kHz%20Stereo%20Dual--Bus-a78bfa?style=flat-square" alt="48 kHz Stereo Dual-Bus" />
  <img src="https://img.shields.io/badge/FM9-Pure--Java%20FW%2013.00%20SysEx-f59e0b?style=flat-square" alt="Fractal FM9 Pure-Java FW 13.00 SysEx" />
  <img src="https://img.shields.io/badge/Inference-Apple%20Silicon%20MLX%20(~30%20ms)-2dd4bf?style=flat-square" alt="Apple Silicon MLX" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-94a3b8?style=flat-square" alt="Apache-2.0 License" /></a>
  <a href="https://github.com/0xfarles/mrt3-goose"><img src="https://img.shields.io/badge/Engine-MRT3%20Jam%20Engine-38bdf8?style=flat-square&logo=github" alt="Companion repo MRT3 Jam Engine" /></a>
</p>

---

## Why This Exists

**Static backing tracks never listen.** Pull back into a whispered single-note phrase, dig into a choppy funk rhythm, or push up the neck into an overdriven Type-II peak — a YouTube backing track just keeps chugging along at one fixed energy forever.

**Personal Guitar Practice Studio (v2)** turns a solo home rig into a responsive bandstand. Instead of playing *over* a frozen MP3, you play *with* a locally running **Magenta RealTime 3 (Hello A2A)** rhythm section fitted with custom **jam-band LoRA fine-tunes** from [**MRT3 Jam Engine**](https://github.com/0xfarles/mrt3-goose) (`~30 ms / 40 ms` per frame on Apple Silicon):

- **Live Guitar + Demixed Backing Bed → Zero-Feedback Bus:** Your electric guitar (DI / Fractal FM9) and Real Loops' 48 kHz `guitar` + `keys` stems (`drums` and `bass` stripped cleanly) merge into **Hello A2A** at steady level, while your room monitor fader stays tucked low (`-12 dB`) or silent (**`Ghost Mute`** `Alt+G`) so you hear *only* your playing and the reacting AI band.
- **Magenta RT3 + Docked Jam-Band Fine-Tune:** Custom 8-bit MLX LoRA adapters steer Magenta RealTime 3 toward tight, dynamic jam-band pocket and Type-II improvisation — shaped live by **Prompt Roulette** (`Near BPM` + 768-d MusicCoCa SLERP morphing) and the **MRT3 Live Console** (`Dual-LFO Glide`, `Groove Lock`, and `Pre-Swell`).
- **Live AI Band Output:** Reacting **bass, drums, and keys** dynamically follow your phrasing, intensity, chord changes, and tempo elasticity — anchored by live progression-following chord voicings, diatonic fretboard embellishments, and one-click session snapshots.

<p align="center">
  <img src="docs/images/cockpit_realloops_chords.png" alt="Personal Guitar Practice Studio v2 Performance Cockpit in Real Loops mode with live Chords Conveyor, Diatonic H/P Embellishments, Dual-Bus routing, and MRT3 Live Console" width="100%" />
</p>
<p align="center">
  <em>Performance Cockpit in <strong>Real Loops</strong> mode: pulsing amber Beat-1 section queue with <code>Pre-Swell</code>, live Dual-Bus <code>A2A Send</code> + <code>Monitor (-12 dB)</code> + <code>Type-II Wander</code> BPM, progression-following <strong>Chords Conveyor</strong> with diatonic H/P embellishment diamonds, and the <strong>MRT3 Live Console</strong> with Dynamic Prompt Ladder &amp; LFO Type-II Glide.</em>
</p>

---

## Feature Tour

### Groove Lab (⌘6)

Open **Groove Lab** to edit two 16-step drum patterns over a sustained Am7 → D9 pad. **Play in Studio** switches the transport to the live guide. Check the A2A send device and level in **Performance**. **Mute room** silences the monitor copy while the guide keeps reaching the send. Use **To B**, **Hold** and **Fade out** to test how long the new feel lasts without the kit. **Walk** moves the tempo by one BPM over the selected number of bars. Groove Lab owns tempo until another source takes over.

Run `./scripts/run-studio.sh --tab groove` to open the editor directly or `./scripts/run-fake.sh --tab groove` for simulated audio. Run `./scripts/install-upstreams.sh` after updating the companion Java sources. Studio reads the prepared stereo kit from `data/eval/jfugue/groove_v1` in the configured MRT3 repo. See the [kit build instructions](../mrt3-goose/clients/java/guide-lab/README.md) for a fresh checkout. The kit plays in Java. The optional prompt glide uses Studio's Roulette sidecar. Patterns and the active guide are session-only. Profiles use the ChordPulse arrangement when the guide is selected.

### Studio Mixer (⌘7 · `studio-mixer`)

Open **Studio Mixer** (`⌘7` or `./scripts/run-studio.sh --tab mixer`) to balance four independent instrument buses — **Guitar**, **Pad**, **Drums**, and **Real Loops** — into **`BlackHole 2ch` → Hello A2A** at 48 kHz stereo while keeping your own room/headphone monitoring independent:

- **Extensible Multi-Bus 48 kHz Float32 Topology + Split Live Studio Taps:** Load 48 kHz stereo PCM WAVs (e.g., `Walk WAVs` `half.wav` on Guitar, `pad.wav` on Pad, `step.wav` on Drums) or built-in 48 kHz simulated calibration/musical sources on any bus with independent `Play`, `Stop`, `Restart (|<)`, `Loop`, and smooth `Solo` — or click **`★ Tap Live Studio`** to tap Groove Lab's single-pass sample-aligned **`Pad`** + **`Drums`** stems and **`Real Loops`** raw float32 beds directly in memory (preserving unclipped float32 headroom, preventing duplicate writes to `BlackHole 2ch`, and cleanly reopening/rebasing physical output on `tap ↔ direct` switchbacks without playhead jumps).
- **Separate Model FX & Monitor FX Insert Points + Single-Owner Room Monitor:** Each bus splits into independent **Model Send** (`Model FX` → model trim/mute/solo/Give-Me-Space → Model Master) and **Room Monitor** (`Monitor FX` → monitor trim/mute → Room Master) paths so experimental model conditioning remains completely inaudible in your headphones. Practice Studio's built-in `MonitorBusPumper` keeps running until Studio Mixer's optional FFM **Room Monitor** output is explicitly armed and confirmed running (blocking `BlackHole` and Model-Send device collisions).
- **Pre-Protection Sum, Float32 Headroom & Disarmed-by-Default Java 25 FFM Output:** Uses pure Java 25 Panama FFM over `CoreAudio.framework` (read-only device UID, alive, and nominal sample-rate checks) and `libportaudio.dylib` (blocking 48 kHz float32 output stream with zero JVM upcalls on CoreAudio's real-time thread). Preserves unclipped 32-bit floating-point headroom throughout internal buses, starts **Disarmed** on launch, never mutates system audio defaults or hardware sample rates, never auto-substitutes built-in speakers or microphones, and measures stereo peaks + a **latched overload indicator** (`>= 0 dBFS`) before the final output boundary clamp alongside a large **Master Mute**.
- **Targetable Give Me Space (`Drums Only` Default):** Hold click on **`HOLD · GIVE ME SPACE`** (or hold **`Spacebar`** while the tab is active) to apply a smooth temporary dB offset exclusively to the **Model Send** (`Drums Only` by default to withdraw rhythmic direction while holding the harmonic pad steady, or switchable live to `All Backing` or `Pad Only`; `-12.0 dB` over `500 ms` ease-down and `1.00 s` release). Releasing early reverses continuously from the instantaneous gain; losing window/tab focus releases automatically; and Room Monitor plus saved faders and mutes remain untouched.

### 1. Real Loops — Demixed Studio Harmony, Live AI Rhythm Section

Instead of MIDI cheese, **Real Loops** plays verified 48 kHz stereo `guitar` + `keys` stems (`drums` and `bass` removed upstream) locked to exact bar boundaries so the AI band locks onto authentic harmonic voicings and pocket feel.

<p align="center">
  <img src="docs/images/realloops_browser.png" alt="Real Loops Library Browser showing 93 verified demixed 48 kHz studio tracks with Key, Mode, BPM, Section, and Stem filtering" width="100%" />
</p>

- **Dual-Bus 48 kHz PCM Routing:** `A2A Send` feeds a steady signal into Hello A2A (e.g., `BlackHole 2ch`) while an independent `Monitor` bus (with prefill, crossfaded resyncs, and click-free fade-out flushes) lets you tuck the harmony blanket down to `-12 dB` or engage **`Ghost Mute` (`Alt+G`)** so you hear *only* your guitar and the live AI band.
- **Beat-1 Section Choreography:** Queue sections (`1`–`8`, `[` / `]`) to switch sample-accurately on the next downbeat — optionally triggering **`Pre-Swell`** on the MRT3 Prompt Ladder so the band builds naturally into the chorus or jam section.
- **Live `±15%` Pitch-Preserved BPM Stretch:** Joint 4-channel (`guitar` + `keys`) background-thread stretching via **Rubber Band R3** (with `ffmpeg atempo` fallback) and cross-correlation wrap alignment so loop seams stay phase-locked and click-free.
- **4 Live Tempo Modes:** `Locked` (manual/spinner), **`Type-II Wander`** (organic phrase-quantized `±1–2` BPM drift every 4–8 bars, auto-freezing under `Groove Lock`), **`Follow Peak`** (couples tempo `-5%` to `+6%` with MRT3 ladder energy), and **`Match Prompt`** (octave-aware sync to Prompt Roulette).

---

### 2. Live Chords Conveyor, Dynamic Fretboard & Diatonic Embellishments

Built directly into the lower-left stage of the Performance Cockpit, the **Chords** and **Fretboard** tabs track Real Loops, ChordPulse, and Jam Deck progressions at 60 Hz with zero EDT stutter:

| Voicing / Layer | What It Surfaces | Live Behavior |
| --- | --- | --- |
| **Shells (`R–3–7`)** | Compact 3-note guide-tone grips (`E–D–G`, `A–D–G`) preserving the real 7th | Teal root, Amber 3rd & 7th guide tones |
| **Upper Triads (`3–5–7`)** | Rootless 3-string upper structures (e.g., `G#m` over `Emaj7`, `C#dim` over `A7`) | Lets MRT3's bass own the root while your guitar sings upper harmony |
| **Core Triads (`R–3–5`)** | Closed inversions across all 4 string sets (`G–B–e`, `D–G–B`, `A–D–G`, `E–A–D`) | Highlights bass-matching inversions on slash chords |
| **`+Sus` & Full Grips** | `Sus2`, `Sus4`, `7sus4`, `add11`, and extended full grips | Toggleable `+Sus` color filter + per-chord mode/string-set/fret-zone overrides |
| **Diatonic `H/P` Diamonds** | 4-layer Hendrix / Dorian hammer-on/pull-off & blues grace-note embellishments | Chord-first, key/mode-second classification (`HarmonicNoteClassifier`) eliminates out-of-mode clashes |

- **Right-to-Left Progression Conveyor:** Shows `NOW`, `NEXT` (with live beat countdown), `+2`, and `+3` — gliding smoothly on Beat 1 and auto voice-leading unpinned chords into your current neck pocket.
- **1-Click `★ Pinning` & Hover-Freeze Strip:** Click any shape in the collapsible `Options` strip (which freezes on hover so a chord change never moves a box under your cursor) to `★ Pin` it to the conveyor with undo support, or right-click any card to open the non-modal **Per-Chord Config Popup** (hide awkward grips or validate custom fret entries like `x-x-x-4-5-4`).
- **Audiation (`4+4`) Mode:** Alternates visible and blanked chord bars so you build ear-first anticipation.
- **Live Chord-Synced Dynamic Fretboard (`Tab B`):** Renders real-time root, guide-tone (`3rd`/`7th`), active voicing rings, next-chord previews, and modal **`★ Money Note`** targets across the neck as chords advance.

---

### 3. Prompt Roulette (`Near BPM` + Live SLERP) & MRT3 Live Console

Steer the AI band's sonic texture in real time — from dry tight funk pockets to expansive Type-II bliss peaks — without touching a browser window.

<p align="center">
  <img src="docs/images/prompt_roulette_tab.png" alt="Prompt Roulette Tab browsing 4,352 10-second accompaniment pockets with Near BPM filter, Keys Active filter, waveform energy map, and 1-click Send to Hello A2A" width="100%" />
</p>

- **SQLite Pocket Bank & `Near BPM` Sync:** Browse thousands of curated 10-second demixed accompaniment windows directly via `sqlite-jdbc` WAL across band banks (Goose / Spafford), filter by Vibe, Year, `Keys Active`, and **`Near BPM`** (auto-tracking the active Real Loops or ChordPulse tempo), audition natively in 48 kHz stereo with optional **`Keys Boost`**, and compile a **3-Rung Gain Ladder** in one click.
- **Live 768-d MusicCoCa SLERP Morphing:** Hit **`✦ Random -> A2A`** (respecting your active `Near BPM` & table filters) or `Send to Hello A2A` to smoothly interpolate between 768-dimensional style embeddings via the managed MusicCoCa sidecar instead of jolting the band into a jarring jump-cut.
- **MRT3 Live Console:** Single-owner `MrtBridgeServer` (`:62422`) with **Dynamic Prompt Ladder**, **Dual Polymetric LFOs** (Prompt Ladder + Creativity/Knob Glide with **`Smooth switch`** transitions), **6 Realtime Knob Profiles**, **`Groove Lock` (`L`)**, **`Blind A/B` (`B`)**, and 20-second manual-priority deference so automation never fights your hands.

---

### 4. AI Jam Architect & Full Studio Profile Snapshots (`⌘S` / `⌘O`)

Need a custom harmonic arc on the fly, or want to recall an entire rig setup in one click?

<p align="center">
  <img src="docs/images/cockpit_ai_architect.png" alt="Performance Cockpit with collapsible AI Jam Architect drawer compiling a 4-section E Dorian to Bb Bliss Type-II progression into ChordPulse Ghost Anchor" width="100%" />
</p>

- **AI Jam Architect (`⌘\`):** Describe a multi-section jam arc in plain English (*"4-section E Dorian -> Bb Major Type-II jam paired with our active ladder"*) and compile it directly into the Section Strip & ChordPulse **Ghost Anchor**.
- **Full Studio Profile Snapshots (`⌘S` / `⌘O`):** Atomically save and restore your entire session (`~/.practice-studio/profiles/*.profile.json`, plus automatic `~/.practice-studio/last-profile.json` persistence and per-track chord pin scoping):
  - Every `★ Pinned` chord voicing, per-chord filter override, and hidden shape
  - Active Harmonic Engine state (Real Loops track, section, BPM, BPM mode, stem mix, monitor gain/mute — or ChordPulse multi-section arrangement & Ghost Anchor)
  - `MrtConsoleSnapshot` (ladder, preset, roles, knobs, and both LFOs — **strictly preserving hardware `I/O Offset`**)
  - Prompt Roulette database & active filters (including `Near BPM` & Year)
  - Optional **`Fm9RigProfileSnapshot`** (captured on named `⌘S` saves; restored into the FM9 volatile edit buffer only when the unchecked-by-default FM9 opt-in checkbox is enabled on `⌘O` Load, arming `Undo` beforehand; a saved rig with no readable grid, or one saved under a different firmware version than the unit is running, is not written)

---

### 5. Pure-Java Fractal FM9 `6×14` Routing Grid, LLM Layout Synthesis & Live BPM Sync (`studio-fm9`)

> **Dedicated FM9 Guide → [`studio-fm9/README.md`](studio-fm9/README.md)** — Full tour of Live Key &amp; Chord Sync (7 hardware DSP engines), 37 Zero-LLM FX Profiles &amp; 4 Performance Role Banks, `Shunt / ← Back` CPU parking, and Live Gain Staging &amp; Scene Leveling.

Inspect, edit, and synthesize complete multi-row Fractal Audio **FM9 (Firmware 13.00)** rigs and keep hardware delay/tremolo subdivisions locked to your active jam — 100% in-process Java 25 over macOS `CoreMIDI.framework` (Project Panama FFM) with zero external sidecar processes.

<p align="center">
  <img src="docs/images/fm9_rig_grid_diff.png" alt="FM9 Rig top-level tab (⌘5) showing the 2x HiDPI 6x14 Routing Grid in Diff Overlay mode with +NEW Phaser 1, -DEL Chorus 1, parallel wet-only Row 2 MultiTap + Plex Shimmer branch, Block Inspector with proposed Bass delta, and Human-in-Command Review Card" width="100%" />
</p>
<p align="center">
  <em><strong>FM9 Rig Tab (<code>⌘5</code>) in Diff Overlay mode:</strong> explicit dashed provenance frame, <code>+NEW</code> pre-amp <code>Phaser 1</code>, <code>-DEL</code> ghosted <code>Chorus 1</code>, amber <code>⇄</code> move arcs routing <code>MultiTap 1</code> + <code>Plex 1</code> onto a 100%-wet parallel Row 2 shimmer branch (emerald dashed Bezier split/merge cables) while leaving serial spine <code>Delay 1</code>/<code>Reverb 1</code> untouched, live-vs-proposed Block Inspector, and Review Card.</em>
</p>

<p align="center">
  <img src="docs/images/cockpit_fm9_tone.png" alt="Performance Cockpit showing the synced right-docked FM9 Tone Control drawer with compact multi-row Mini-Chain Bar, 30 px Performance Sync FX Strip ([♪ E Dor] [1:Harm] [2:Shim] [3:Arp] [4:Reso]), Grid jump button, synced 106 BPM pill, Scene 1-8 bar, and plan review" width="100%" />
</p>

- **Full 32-Bit `6 × 14` (`84`-Cell) SysEx Codec & Minimal Topology Diff Engine:** Decodes full 16-bit block IDs (`effectId >= 128`, e.g., `Plex 1 = 178`), `0x0400` shunt flags, and 6-bit incoming cable masks directly from `0x01 0x2E` (`Fm9SysexProtocol`), then executes minimal glitch-safe diffs (`disconnects -> clears -> places -> connects` via `0x01 0x32` / `0x01 0x35`) choosing shunt IDs from `1024..1151` at apply time (moving to the next ID when the unit refuses one) with full readback verification. A rig read is all-or-nothing: a missed reply is retried and then reported as unreadable, never treated as an empty grid, and a topology update that fails verification puts the grid back as it was.
- **Hybrid Declarative & Surgical Multi-Row LLM Layout Synthesis:** Accepts both coordinate-free full-rig layouts (`stages/lanes`, `main_chain` + `parallel_branches`, `extra_outputs` for Wet/Dry/Wet or stage taps, `extra_inputs` for `FBSEND -> FBRETURN` row-wraps) and surgical edits (`insert_block`, `remove_block`, `move_block`, `add_parallel_branch`). `Fm9GridLayoutSolver` automatically pads ragged parallel lanes with wired shunts and enforces clean left-to-right column discipline; surgical inserts and moves land directly after or before the named anchor block, shifting the row when there is no free cell next to it.
- **Total-Collector Electrical, Parallel-Wet & 3-Core DSP Validation (`Fm9TopologyValidator`):**
  - Verifies signal continuity (`INPUT` → every block → `OUTPUT`, including semantic `FBSEND k -> FBRETURN k` hops) with zero orphans or dead ends.
  - Enforces **parallel wet-only hygiene** (`Mix = 100%`, `MUTE FX IN` / `MUTE OUT`, `-9 dB` Level) on wet branches the plan itself builds — preventing `+6 dB` dry-doubling comb filtering while leaving serial main-spine blocks (`Delay 1`, `Reverb 1`) dry-safe. Each split keeps exactly one dry carrier lane, amp and cab lanes are never forced wet, parallel blocks the plan does not touch keep their settings (a leaking one is reported as a warning), and a plan that would leave no dry path from input to output is refused.
  - Blocks `ENHANCER` upstream of mono-summing `AMP`, warns on pre-amp stereo time FX, tracks multi-channel `A–D` subtype switches inside `Fm9PlanValidator`, and caps estimated 3-core FM9 DSP load at `<= 80%`.
- **Interactive `FM9 Rig` Workbench (`⌘5`) + Synced `Performance` Mini-Chain Drawer (`⌘'`):** One shared `Fm9WorkbenchController` drives both Tab 5 (`Live Grid | Proposed | Diff Overlay` 2× HiDPI canvas, `Fm9BlockInspectorPanel` with subtype/channel/bypass/inline editor/blockdocs, and `Fm9ToneChatPanel`) and the compact `Fm9ToneDrawer` (`Fm9MiniChainBar` + `Grid ↗` / `Diff ↗` jump). Direct manual clicks apply immediately to volatile RAM (auto-arming `Undo` first); LLM plans stay gated behind **`✓ Confirm & Send` (`⌘Enter`)**. A staged plan remembers the grid, preset and scene it was reviewed against: manual edits are disabled while it is staged, and Confirm is refused if the rig has changed since.
- **FW 13.00 Subtype-Conditioned Catalog (`38` Blocks, `1,535` Named `pid`s) & Automatic `♫ <BPM>` Sync:** Enforces active subtype parameter tables and circuit topologies (`CLASS_A_NO_NFB`, `MESA_MARK_PRE_TMB_GEQ`, etc.), syncs active Real Loops / ChordPulse BPM via `SysEx 0x14` without touching `Undo`, snapshots full `6 × 14` grids + all-4-channel (`A–D`) raw `wire16` buffers for lossless 1-click `Undo` / `A/B`, and enforces `Fm9WireGuard` (structurally refusing `0x01 0x26` flash `STORE`, `0x19` user-cab reads, and `GLOBAL` writes).

---

## Architecture & 5-Module Design

Every module enforces strict layering: pure-Java domain/event contracts at the base, headless harmonic, roulette, & FM9 SysEx engines in the middle, and the FlatDarkLaf cockpit on top — coordinated through an async `StudioSessionGate` so profile restores and mode switches stay glitch-free and off the Swing EDT.

```mermaid
graph TD
    subgraph Studio["practice-studio Reactor"]
        APP["studio-app\nFlatDarkLaf Cockpit, Chords & Fretboard,\nAI Architect, Studio Profiles"]
        HARM["studio-harmonic\nReal Loops 48 kHz Dual-Bus, R3 Stretch,\nChordPulse Bridge, Audiation"]
        ROUL["studio-roulette\nSQLite WAL Pocket Bank, Near BPM,\nMusicCoCa Sidecar Client"]
        FM9["studio-fm9\nPure-Java FW 13.00 SysEx & Panama CoreMIDI,\nSubtype Planner, Live BPM Sync"]
        EVT["studio-events\nPure Java (Zero Swing): ActiveChord,\nStudioEventBus, StudioSessionGate"]
    end

    subgraph Upstreams["Companion Libraries (~/.m2)"]
        MRT["com.mrt3:{mrt-core,mrt-ui,guide-lab}\nMrtBridgeServer, GlideEngine, MrtConsolePanel"]
        JAM["com.jamdeck:{jam-core,jam-ui}\nTriadSolver, ProgressionCorpus"]
        JBOT["com.javabot:{javabot-core,javabot-cp,javabot-jamhunter}\nLlmClientHandle & RepairLoop, ChordPulse HTTP, VoicingSolver"]
    end

    APP --> HARM
    APP --> ROUL
    APP --> FM9
    APP --> EVT
    HARM --> EVT
    ROUL --> EVT
    FM9 --> EVT
    APP --> MRT
    APP --> JAM
    FM9 --> JBOT
    HARM --> JBOT
    APP --> JBOT
```

| Module / Transport | Responsibility |
| --- | --- |
| `studio-events` | Pure Java (zero Swing/AWT): canonical `ActiveChord`, sealed `StudioEvent` hierarchy, typed `StudioEventBus`, `StudioSessionGate`, `ChordViewProfileSnapshot`, `FretboardViewProfileSnapshot`, `Fm9RigProfileSnapshot`, `StudioSettings` |
| `studio-harmonic` | `StudioHarmonicCoordinator`, `WavSectionLooperEngine` (48 kHz Dual-Bus + `MonitorBusPumper` + joint 4-ch `LoopStretchManager`), `HarmonicBridgeService`, `JamDeckToCpsAdapter`, `AudiationController` |
| `studio-roulette` | `PromptIndexRepository` (SQLite WAL + `Near BPM`), 48 kHz WAV auditioning with `Keys Boost`, `HttpMusicCoCaSidecar` client, `PromptRoulettePanel` |
| `studio-fm9` | `Fm9UnifiedCatalog` (`38` FW 13.00 blocks + routing/DSP metadata), 32-bit `Fm9SysexProtocol`, `CoreMidiFm9Transport` (Panama FFM) & stateful `6×14` `SimFm9MidiTransport`, `Fm9GridModel`, `Fm9GridLayoutSolver`, `Fm9TopologyDiffEngine`, `Fm9TopologyValidator`, `Fm9DeviceClient`, `NativeFm9ToneEngine`, `Fm9TempoSyncConductor`, `Fm9WorkbenchController`, `Fm9GridCanvas`, `Fm9BlockInspectorPanel`, `Fm9RigTabPanel`, `Fm9ToneDrawer` |
| `studio-mixer` | Zero-alloc extensible N-bus 48 kHz float32 `MixEngine` (`Guitar`, `Pad`, `Drums`, `Real Loops`, extensible percussion), separate `Model FX` / `Monitor FX` `BusProcessor` seams, `WavFileLoader`, `SimulatedAudioSources`, lock-free `LivePcmStreamRing`, targetable `GiveMeSpaceEnvelope` (`DRUMS_ONLY` default), Java 25 FFM `CoreAudioFfmProbe` & `PortAudioFfmBackend`, `OutputSessionController` & single-owner `MonitorOutputSessionController`, `StudioMixerTabPanel` (`⌘7`) |
| `studio-app` | `StudioFrame` (7 tabs incl. `FM9 Rig`, `Groove Lab`, `Studio Mixer`), `PerformanceCockpitPanel`, `HarmonicHeroPanel`, `LowerStageDeckPanel` (`Chords` + `Fretboard`), `ChordVoicingService`, `FretboardViewService`, `StudioProfileManager`, `AiProgressionDrawer`, `StudioGuideTapSink` |
| **USB CoreMIDI** | Direct in-process Java 25 Panama FFM `CoreMIDI.framework` SysEx link to **Fractal Audio FM9** (volatile edit buffer only) |
| **Port `62422`** | Single-owner `MrtBridgeServer` connecting Practice Studio and **Hello A2A** |
| **Port `8766`** | Managed Python MusicCoCa encoder & 768-d SLERP sidecar (`prompt_roulette.py serve`) |
| **Port `8765`** | Optional **ChordPulse** `cpapi.dll` HTTP bridge for synthetic multi-section arrangements |

---

## Keyboard Shortcuts

<details>
<summary><strong>Click to expand live performance &amp; console shortcuts</strong></summary>

### Performance Cockpit & Navigation

| Shortcut | Action |
| --- | --- |
| `1` – `8` | Queue section 1–8 for Beat-1 switch (fires `Pre-Swell` if enabled) |
| `Shift + 1` – `8` | Immediate cut to section 1–8 |
| `[` / `]` | Queue previous / next section |
| `Alt + G` | Toggle **Ghost Mute** (Real Loops monitor mute while A2A Send stays hot) or **Ghost Anchor** (ChordPulse) |
| `⌘S` / `⌘O` | Save / Load full **Studio Profile Snapshot** |
| `⌘1` – `⌘7` | Switch tabs (`Performance`, `Prompt Roulette`, `Real Loops`, `Jam Deck`, `FM9 Rig`, `Groove Lab`, `Studio Mixer`) |
| `⌘'` | Toggle right-docked **FM9 Tone Control** drawer (`Enter`: Plan Tone, `⌘Enter`: Confirm & Send reviewed plan) |
| `Space` (FM9 Grid) | Toggle Bypass / Engage on the selected block in the `FM9 Rig` `6×14` grid canvas (auto-arms `Undo`; `Live Grid` view only, and not while a plan is staged) |
| `⌘\` | Toggle collapsible **AI Jam Architect** drawer (`⌘Enter` inside drawer builds sections) |
| `⌘,` | Open AI & Studio settings |
| `Esc` | Release hovered Options strip freeze or close per-chord voicing popup |

### MRT3 Live Console (when console pane is focused)

| Shortcut | Action |
| --- | --- |
| `Space` | Play / Stop Hello A2A |
| `1` – `4` | Jump directly to Dynamic Prompt Ladder rung 1–4 |
| `[` / `]` | Nudge glide step backward / forward |
| `G` | Start / Hold LFO Type-II Glide |
| `L` | Toggle **Groove Lock** (freezes LFO glide and Real Loops `Type-II Wander`) |
| `R` | Select random Hello A2A preset (`Smooth switch`) |
| `B` | Toggle Blind A/B test & reveal |

</details>

---

## Quickstart & Offline Simulator

### Prerequisites
- **Java 25+** and **Maven 3.9+** (`brew install maven`)
- **Optional (recommended for Real Loops live BPM stretch):** `brew install rubberband` (`rubberband-r3` pitch-preserved stretching; falls back cleanly to `ffmpeg` if absent)
- **Companion model & audio pipeline:** [`0xfarles/mrt3-goose`](https://github.com/0xfarles/mrt3-goose) (provides `com.mrt3:{mrt-core,mrt-ui,guide-lab}`, fine-tuned MLX checkpoints, Real Loops bundles, and Prompt Roulette SQLite banks)

### Build, Test & Launch

```sh
# 1. Install local upstream snapshots into ~/.m2 (after updating mrt3-goose / jam-deck / javabot)
./scripts/install-upstreams.sh

# 2. Run the full offline unit, concurrency & smoke test suite (no hardware required)
mvn clean test

# 3. Launch Offline Simulator mode (fake Hello A2A, ChordPulse, audio sinks, & LLM — zero hardware needed)
./scripts/run-fake.sh

# 4. Launch Live Studio (starts single-owner MrtBridgeServer on :62422; open Hello A2A after)
./scripts/run-studio.sh
```

> **Tip — Instant Visual Smoke Renders:** `StudioApp` ships with a built-in 2× HiDPI offscreen renderer (`--fake-all --realloop --screenshot out.png`, `--fretboard`, `--fm9-drawer`, `--tab fm9rig`, `--tab fm9rig --fm9-diff`, `--drawer`, `--tab realloops`, `--tab roulette`) for headless UI verification without launching external audio gear.

---

## Roadmap Snapshot

- **Multi-Scene FM9 Choreography & Live Hardware `--verify-topology` Sign-Off:** Multi-scene authoring across Scenes `1–8` (bypass + channel choreography with explicit `Scene Revert` awareness) and optional live USB `--probe-topology` / `--verify-topology` verification against physical FM9 hardware.
- **Fishman TriplePlay Live Fretboard Tracking:** Overlay real-time played MIDI pitch markers onto the Dynamic Fretboard (`Tab B`) alongside active guide tones and `★ Money Notes`.
- **MIDI Footswitch & Expression Pedal Control:** Bind floor controllers (e.g., Fractal FM9 / MIDI expression) directly to `ConductorTriggerTarget` (`queueSection`, `toggleGhostAnchor`, `Pre-Swell`, and continuous `TriggerEvent.energy` sweeps).
- **Per-Section Audio Prompt Push:** Optional automatic feeding of 10-second guitar-free section accompaniment prompts into Hello A2A SLERP on Real Loops section transitions.
- **AI Architect Thread History:** Persistent multi-turn jam-arc session history inside the collapsible `AI Jam Architect` drawer.

---

## License & Notices

Source code in this repository is licensed under the [Apache License, Version 2.0](LICENSE) — see [NOTICE](NOTICE) for third-party attributions and trademark disclaimers.

- **Non-Affiliation:** *Fractal Audio, FM9, Axe-Fx, DynaCab, and FM9-Edit are trademarks of Fractal Audio Systems.* Personal Guitar Practice Studio is an independent MIDI/SysEx interoperability project and is not affiliated with or endorsed by Fractal Audio Systems.
- **Software Only:** No copyrighted audio recordings, demixed Real Loops stems, or Magenta RealTime 3 model weights are distributed in this repository.
