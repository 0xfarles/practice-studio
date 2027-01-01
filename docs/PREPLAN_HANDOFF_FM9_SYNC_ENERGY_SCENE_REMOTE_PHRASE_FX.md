# Pre-Plan Handoff — FM9 Post-Wave-1 Performance Automation: Sync Energy, Footswitch Scene Remote, & Phrase-Aware FX

**Repo:** `/Users/farles/git/practice-studio`  
**Baseline Commit:** `main @ 6792f3b` (247 / 247 reactor tests passing across `studio-events`, `studio-fm9`, `studio-app`)  
**Target Workflow:** Hand directly into `/plan` (or `/grill-me` → `/plan`) to produce a phased `implementation_plan.md`.  
**Prerequisite Architecture Already Shipped:**
- `Fm9TempoSyncConductor` (`Sync BPM`, SysEx `0x14`)
- `Fm9MusicalSyncConductor` (`Sync Key` + Live Chords across 7 DSP engines: `PITCH`, `RESONATOR CHORDAL/MANUAL`, `SYNTH`, `MULTITAP`, `FILTER Comb`, `RINGMOD`, `PEQ`)
- Zero-LLM FX Profiles (37 built-ins, 4 Role Banks, Tier 0/1/2 switching, `Swap FX` vs. `Stack`, `Shunt / ← Back` parking)
- `MrtLadderConductor` (ChordPulse / Real Loops section choreography ↔ MRT3 `GlideEngine` Prompt Ladders + Pre-Swell on Queue)
- `RealLoopsTempoConductor` (`GlideEngine` live energy `[0.0..1.0]` listener + phrase-quantized 4-bar / 8-bar clock off `BeatTickEvent`)

---

## 1. Vision & Why These Three Belong Together

Wave 1 locked the FM9's **pitch, harmony, and chord color** to Practice Studio's harmonic state. The next leap is locking **dynamics, musical form, harmonic tension, and hands-free performance roles** bidirectionally between guitarist, FM9, and AI jam band — feeling like an attentive live effects engineer riding console aux sends alongside your improvisation while always preserving player agency:

1. **Sync Energy (`MRT3 Ladder / LFO Glide → FM9 Tone Morph + Beat-1 Scene Switching`)** — Your amp, gain staging, and ambient wet space physically breathe, bloom, and pull back in lockstep with the MRT3 AI band's energy curve (and optionally switch FM9 Scenes right on Beat 1 of a new section).
2. **FM9 Footswitch (Scene) → Practice Studio Comp ↔ Solo + Ladder Remote** — Stepping on a Scene footswitch on your FM9 floor unit becomes a zero-mouse performance controller: flipping Tab 1's lower deck between **Chords (Comp)** and **Fretboard (Solo)**, driving MRT3 Ladder rungs (e.g., stomp your Solo scene → band opens into Build/Peak; stomp Clean/Comp → band settles), and optionally toggling Ghost Anchor, Real Loops stem mix, or Tab 1 Sync FX Role Banks.
3. **Phrase-Aware & Tension-Aware FX** — Uses Practice Studio's exact bar/beat/phrase clock, cross-section harmonic lookahead, and catalog-verified FM9 **Input Gain aux-send PIDs** (`DELAY_GAIN`, `REVERB_GAIN`, `PLEX_INGAIN`, `MULTITAP_INGAIN`, `PITCH_GAIN`, `RESONATOR_INGAIN`) to execute true studio-console turnaround throws, section Pre-Swell blooms, harmonic tension/resolution arcs, and 8–32 bar Type-II psychedelic sweeps — snapping sends cleanly on Beat 1 so existing tails decay naturally behind crisp new playing.

> **Key Architectural Principle (Single Parameter Arbitrator — Design Up-Front in `/plan`):**  
> All continuous FM9 modulation sources (**Baseline**, **MRT3 Energy**, **Phrase Form / Turnaround**, **Harmonic Tension**, and a reserved **Phase-E Guitar-Reactive** input) must compose inside **one single Parameter Arbitration Layer** (`baseline + energyDelta + phraseDelta + tensionDelta + guitarDelta`, smoothed, clamped, `modifierDriven`-guarded, and `wire16`-deduped) before sending via `sendLiveParamsFast`. Independent writers must never race over overlapping PIDs.

---

## 2. Current Codebase & FW 13.00 Catalog Grounding (Verified at `main @ 6792f3b`)

### 2.1 Module Boundary Constraint (`studio-fm9/pom.xml`)
- `studio-fm9` depends on `studio-events`, `javabot-core`, `mrt-ui`, Jackson, FlatLaf, SLF4J — it does **NOT** depend on `mrt3-control` (`GlideEngine`, `GlideSnapshot`) or `studio-harmonic`.
- **Clean Integration Seam:** Publish a pure-Java event in `studio-events` (e.g., `StudioEvent.EnergyGlideEvent(double normalizedEnergy, int activeRungIndex, int rungCount, String rungId, String rungLabel, String owner, boolean lfoActive, long timestampNanos)`) whenever `GlideEngine` emits a `GlideSnapshot` (wired in `StudioApp.assembleCockpit` / `MrtLadderConductor`, mirroring how `RealLoopsTempoConductor` already subscribes to `glideEngine.addListener(...)`). That keeps `studio-fm9` 100% decoupled from `mrt3-control`.

### 2.2 Verified FW 13.00 Catalog PIDs (`fm9_fw13_unified_catalog.json`)

**1. Dedicated Input-Gain Aux-Send PIDs (`0..100%`, gate send into wet engine WITHOUT cutting existing tails!):**
| Block | Input Gain Param | PID | Range | Musical Use |
|---|---|---|---|---|
| `DELAY` | `DELAY_GAIN` | `27` | `0..100%` | True studio delay throws (open on turnaround / fill, close on Beat 1 -> repeats decay cleanly!) |
| `REVERB` | `REVERB_GAIN` | `23` | `0..100%` | Pre-swell / turnaround reverb bloom with natural tail spillover after Beat 1 |
| `PLEX` | `PLEX_INGAIN` | `50` | `0..100%` | Shimmer/plex swell into section drops, leaving lush tail over the new downbeat |
| `MULTITAP` | `MULTITAP_INGAIN` | `36` | `0..100%` | Multitap wash / cloud throw on Bar 7–8 turnarounds |
| `PITCH` | `PITCH_GAIN` | `43` | `0..100%` | Shimmer/harmony bloom feeding wet shimmer without muting existing shimmer decay |
| `RESONATOR` | `RESONATOR_INGAIN` | `2` | `0..100%` | Sympathetic chordal bloom toward phrase endings & suspended chords |

*(Bonus Hold PIDs also verified: `DELAY_HOLD` PID 31, `REVERB_HOLD` PID 48, `PLEX_HOLD` PID 88 — optional future stretch.)*

**2. Verified Long-Arc (8–32 Bar Type-II) & Smooth Continuous Morph PIDs:**
- **Spatial / Wet / Feedback:** `DELAY_MIX` (0), `DELAY_FEEDBACK`, `DELAY_DIFFUSE` (49), `REVERB_MIX` (0), `REVERB_TIME` (11), `REVERB_DIFFUSION` (14), `PLEX_MIX` (73), `PLEX_DIFFUSION` (57), `PITCH_MIX` (38), `PITCH_LEVEL` (39), `RESONATOR_LEVEL` (34), `SYNTH_LEVEL`.
- **Slow Type-II Filter / Vowel / Phase Arcs:** `FORMANT_CTRL` (PID `4`, `0..100%` smooth Start→Mid→End vowel morph), `FILTER_FREQ` (PID `1`, `20..20000 Hz`), `PLEX_FILTERFREQ` (PID `83`, `20..20000 Hz`), `PHASER_BIAS` (PID `10`, `-1..+1`), `MULTITAP_FREQ` (PID `107`, `100..10000 Hz`).
- **Opt-In Gain Staging:** `DRIVE_GAIN`, `AMP_GAIN` / `AMP_INPUTTRIM` (paired with optional conservative output trim).

### 2.3 Real-Codebase Prerequisite Fix Spotted (`WavSectionLooperEngine.java:1739-1742`)
- Currently, `WavSectionLooperEngine` builds `ChordChangedEvent.next` by wrapping within the current section:
  ```java
  ActiveChord next = chords.size() > 1
          ? chords.get((safeIdx + 1) % chords.size()).activeChord()
          : null;
  ```
- When `queuedSectionIndex != null` and playback is on the final chord of the current section (`safeIdx == chords.size() - 1`), `next` should resolve to the **first chord of `activeSections[queuedSectionIndex]`** instead of wrapping back to bar 1 of the current section. Fixing this in Phase A gives authentic cross-section harmonic lookahead to Harmonic Tension Following, Phrase FX, and the Performance Hero UI.

### 2.4 Existing Signals & Entry Points Ready to Reuse

| Capability | Existing Class & Exact Hook | Notes |
|---|---|---|
| **Live Band Energy (`0.0..1.0`) & Rung State** | `GlideEngine.addListener(Consumer<GlideSnapshot>)` (`snap.normalizedPos()`), `MrtLadderConductor.applySectionRung(...)`, `RealLoopsTempoConductor` | Already carries `MANUAL_TAKEOVER_HOLD_SEC = 20s` and `promptOwner` (`"conductor"`, `"roulette"`, `"console-preset"`). |
| **Musical Phrase & Form Clock** | `StudioEvent.BeatTickEvent(positionTicks, loopTicks, barIndex, beatInBar, beatFraction, beatsUntilChordChange, bpm, playing, approximate, ...)`, `SectionQueuedEvent(queuedSection, beatsRemaining, preSwellEnabled, ...)`, `SectionChangedEvent(activeSection, immediateCut, preSwellAlreadyFired, ...)`, `ArrangementLoadedEvent`, `ChordChangedEvent(current, next, chordIndex, totalChords, ...)` | Drives both ChordPulse and Real Loops. `JamSectionSummary.bars()` + `BeatTickEvent.barIndex()` give exact phrase position. |
| **Tab 1 Comp ↔ Solo Deck** | `PerformanceCockpitPanel.lowerStageDeck()` → `LowerStageDeckPanel.tabs()` (`0 = Chords` / `ChordVoicingsTabPanel`, `1 = Fretboard` / `FretboardScaleTabPanel`) | Add clean semantic methods (`showChordsDeck()` / `showFretboardDeck()` / `activeDeckMode()`). |
| **Ghost Anchor & Stem Mix** | `StudioHarmonicCoordinator.setGhostAnchorEnabled(boolean)`, `setRealLoopsStemMix(StemMixMode)` | Publishes `GhostAnchorChangedEvent` / `StemMixChangedEvent`. |
| **Undo/A-B-Safe Live FM9 Writes** | `Fm9RigApi.sendLiveParamsFast(int effectId, List<LiveParamWrite>)` + `Fm9DeviceClient.setScene(int scene1To8)` | Both preserve `Undo` & `A/B` 100% with zero `0x1F` readbacks. |
| **Pause/Coalesce Safety** | `Fm9WorkbenchController`: `busy || pendingProposal != null || rigRefreshDepth.get() > 0` | Arbitrator must share this exact pause/release contract (`H2`, `M1`, `M2`, `M3`, `L8` in `6792f3b`). |
| **Modifier-Driven Guard** | `RigBlockSnapshot.params().get(name).modifierDriven()` | Any PID bound to an FM9 expression pedal / LFO / ADSR modifier is automatically skipped. |
| **Live FM9 Rig & Telemetry** | `Fm9WorkbenchController`: full rig poll (`2.5 s`), live telemetry (`TELEMETRY_POLL_MILLIS = 80 ms`), `RigStateUpdatedEvent` | Full rig poll is `2.5 s` (too slow for a footswitch) — needs a fast `~200 ms` `0x0C` scene heartbeat (see Feature 2). |
| **USB MIDI Bandwidth** | `CoreMidiFm9Transport.MIN_INTER_FRAME_GAP_MS = 14 ms` (~70 frames/s max across all conductors) | Arbitrator caps continuous bursts to `<= 10–12 Hz` with deadband + `wire16` dedup. |
| **Future Guitar-Reactive Seam** | `StudioEvent.GuitarNoteCapturedEvent` (reserved Fishman Phase 2b/3 seam) + FM9 USB Audio DI Channels 5/6 (`48 kHz` dry guitar feed) | Not wired yet — cleanly scoped as Phase E on the same Parameter Arbitrator. |

---

## 3. Feature Specifications (Input for `/plan`)

### Feature 1 — Sync Energy (`MRT3 Ladder / LFO Glide → FM9 Tone Morph + Beat-1 Scene Switching`)

**User Experience:**
- As MRT3 glides from **Quiet (0.15)** → **Groove (0.45)** → **Build (0.72)** → **Peak (0.95)** (via LFO Glide, manual rung clicks, or section Pre-Swell), the FM9 responds organically:
  - **Mode A — Continuous Tone Morph (Zero Audio Gap, Any Preset):** Smoothly feeds relative energy offsets into the unified Parameter Arbitrator:
    - **Ambient Space Morph (safest universal default):** `DELAY_MIX` / `DELAY_FEEDBACK`, `REVERB_MIX` / `REVERB_TIME`, `PLEX_MIX`, `RESONATOR_LEVEL`, `SYNTH_LEVEL`, `PITCH_LEVEL`.
    - **Gain & Drive Morph (strictly opt-in / intensity-scaled):** `DRIVE_GAIN`, `AMP_GAIN` / `AMP_INPUTTRIM` (with conservative bounds & optional inverse `AMP_OUTPUTLEVEL` trim so loud peaks don't clip USB audio).
    - **Curated Morph Presets (zero-LLM):** `Ambient Bloom` (wet/space only), `Dynamic Lead Push` (+Drive/Amp Trim + Delay Feedback), `Subtle Studio Polish` (gentle ±5% wet breathing), or `Off`.
  - **Mode B — Beat-1 Scene Switching (Opt-In, Explicit Scene Map):**
    - Maps energy bands / ladder rungs (`Quiet / Groove / Build / Peak`) to FM9 Scenes `1..8` (explicitly editable or auto-matched by FM9 Scene names like `Clean`/`Rhythm`/`Crunch`/`Lead`/`Solo`/`Ambient`).
    - Fires strictly **quantized to Beat 1** (`SectionChangedEvent` or next bar boundary on `BeatTickEvent`) — never mid-bar — with optional Pre-Swell Tone Morph ramping during the queued bar *before* the Beat-1 scene flip.
    - **Baseline Recapture:** Recaptures clean per-block baselines whenever preset, scene, or block channel changes (or after `Undo`/`A-B`/profile switches). Turning Sync Energy **OFF** restores exact baseline values.

---

### Feature 2 — FM9 Footswitch (Scene) → Practice Studio Comp ↔ Solo + Ladder Remote

**User Experience:**
- Step on a Scene footswitch (`1..8`) on your FM9 floor unit, and Practice Studio responds hands-free in **< 200 ms**:
  - **Comp ↔ Solo Deck Auto-Flip:** Each FM9 Scene binds to a Tab 1 Lower Stage Deck role:
    - `Comp` → switches Tab 1 lower deck to **Chords** (`ChordVoicingsTabPanel`)
    - `Solo` → switches Tab 1 lower deck to **Fretboard** (`FretboardScaleTabPanel`)
    - `Keep` → leave current deck alone
  - **Smart Auto-Detection Defaults (Zero-Config Out of the Box):** Reads `FullRigSnapshot.sceneNames()`:
    - `clean | comp | rhythm | jazz | chord | acoustic` → default **Comp** + optional **Quiet/Groove** rung
    - `lead | solo | drive | gain | crunch | peak | boost | heavy` → default **Solo** + optional **Build/Peak** rung
    - `ambient | swell | pad | space | wash` → default **Keep** + optional **Quiet/Space** rung
    - Overridable per-scene (Scenes 1–8) in Tab 5 and persisted in `~/.practice-studio/fm9-scene-remote.json`.
  - **MRT3 Ladder Remote (Opt-In per Scene):** Calls `glideEngine.jumpToRung(targetRung, "fm9-footswitch")`, recognized as a manual takeover owner in `MrtLadderConductor` for `MANUAL_TAKEOVER_HOLD_SEC = 20 s` so stepping on Solo/Peak isn't immediately overridden by the section conductor.
  - **Optional Per-Scene Studio Actions (toggleable, default `Keep`):**
    - Toggle **Ghost Anchor**
    - Switch **Real Loops Stem Mix** (e.g., Comp scene → `Keys Only` so your guitar plays clean chords; Solo scene → `Guitar + Keys` so you solo over the full rhythm section!)
    - Switch **Tab 1 Sync FX Role Bank** (Comp scene → `Triad Comping Bank`; Solo scene → `Melodic Lead Bank`)

**Critical Engineering Requirements for `/plan`:**
1. **Fast Detection (`< 200 ms`, not `2.5 s`):** Add a lightweight `0x0C` Scene-Only heartbeat (`~200 ms`, single 10-byte SysEx frame, ~4–6 ms roundtrip, skipped while busy/staged) inside `Fm9DeviceClient` / `Fm9WorkbenchController`. When `liveScene != lastKnownScene`, immediately fire the fast `HardwareSceneChanged` callback AND schedule a full rig refresh in the background. *(Also test during hardware check whether FM9 FW 13.00 emits unsolicited `0x0C`/`0x21` SysEx on footswitch press; if so, passive CoreMIDI detection drops latency to ~5 ms!)*
2. **Bidirectional Anti-Echo Guard (Mandatory):** Stamp every app-initiated scene change (`Sync Energy` Beat-1 switch, UI scene pill click, `applyPlan`, `Undo`/`A-B`) with `(lastAppCommandedScene, lastAppCommandedNanos)`. Ignore matching hardware replies within the settle window, and ignore initial connect / preset changes (`presetNumber != lastPresetNumber`) so loading a preset never triggers stray ladder jumps.

---

### Feature 3 — Phrase-Aware & Tension-Aware FX (Form, Aux-Send Throws, Tension, & Type-II Long Arcs)

Four clean, independently toggleable musical behaviors (each with intensity control, duration/curve selector, and instant disable) feeding the single Parameter Arbitrator:

1. **Turnaround Bloom & Section Pre-Swell (Aux-Send Throw via Input Gain):**
   - Tracks phrase position (`4 bars`, `8 bars`, or `Section End`) and `SectionQueuedEvent` (`beatsRemaining`).
   - **Canonical 8-Bar Turnaround Shape:**
     - Bars 1–6: clean baseline articulation
     - Bar 7: subtle increase in delay send/presence
     - Bar 8, Beats 1–4: progressive expansion across Delay (`DELAY_GAIN` PID 27), Reverb (`REVERB_GAIN` PID 23), Multitap (`MULTITAP_INGAIN` PID 36 / diffusion), Plex (`PLEX_INGAIN` PID 50), Pitch (`PITCH_GAIN` PID 43), and/or Resonator (`RESONATOR_INGAIN` PID 2)
     - **Bar 1, Beat 1:** snap Input Gain sends cleanly back to idle/baseline while **existing wet tails decay naturally** behind your crisp downbeat attack!
   - **Two Send Modes (Important Practical Distinction):**
     - **Baseline-Relative Mode (works on any unmodified preset where `DELAY_GAIN`/`REVERB_GAIN` is already `100%`):** modulates `DELAY_MIX`/`FEEDBACK`/`DIFFUSE`, `REVERB_MIX`/`TIME`, `PLEX_MIX`, `RESONATOR_LEVEL` smoothly upward on turnarounds and eases back on Beat 1.
     - **Console Aux-Send Throw Mode (maximum clarity & spillover):** holds active wet block Input Gain at a lower idle floor (e.g., `15–35%` or configurable) during bars 1–6 and sweeps it up to `100%` on Bar 7–8 / Pre-Swell, closing back to idle on Beat 1 — true hardware console aux-send throws!
   - **Section Pre-Swell Override:** When `SectionQueuedEvent` arrives with `preSwellEnabled == true`, smoothly spans the bloom over `ev.beatsRemaining()` right into Beat 1 of the incoming section.

2. **Harmonic Tension Following (Pure Zero-CPU Music-Theory Math):**
   - Computes a normalized **harmonic tension score (`0.0..1.0`) + transition type** from `ParsedKeyMode`, `ChordChangedEvent.current()`, and cross-section `ChordChangedEvent.next()`:
     - **Tonic (`I` / `i`):** settled (`0.0`), warm baseline
     - **Dominant approaching Tonic (`V7 → I` / `V7 → i`):** high rising tension (`0.7–1.0`) → lifts delay feedback / brightness / shimmer presence leading into resolution
     - **Suspended (`sus2` / `sus4` / `7sus4`):** airy float (`0.5–0.65`) → opens shimmer / reverb diffusion / resonator halo
     - **Diminished / Half-Dim / Altered passing chord:** tense color (`0.75–0.9`) → subtle modulation / comb / ring accent
     - **Borrowed major / modal interchange (`bVII`, `bVI`, `IV` in minor):** panoramic width (`0.4–0.6`)
     - **Resolution landing (`V7 → I`):** releases accumulated FX tension smoothly on Beat 1 (whereas an unexpected/deceptive resolution `V7 → vi` or `bVI` holds the atmospheric bloom an extra bar!).
   - Configurable musical personality presets (e.g. `Subtle Studio`, `Ambient Jam`, `Psychedelic Tension`, `Off`).

3. **Type-II Long-Arc Motion (Multi-Timescale 8–32 Bar Evolution):**
   - Replaces static pedal LFOs with slow, bar-locked musical arcs spanning `4`, `8`, `16`, or `32` bars (and optional dual-timescale layering, e.g., 32-bar filter sweep + 4-bar resonance breath):
     - `FORMANT_CTRL` (PID 4): smooth vowel morph over 4–8 bars
     - `FILTER_FREQ` (PID 1) / `PLEX_FILTERFREQ` (PID 83) / `MULTITAP_FREQ` (PID 107): slow 16–32 bar psychedelic opening/closing arc
     - `PHASER_BIAS` (PID 10) / `DELAY_DIFFUSE` (PID 49) / `PLEX_DIFFUSION` (PID 57): slow spatial/spectral drift
   - Moves slowly enough to consume almost zero USB MIDI bandwidth (~2–4 frames/sec).

4. **Transport Stop & Agency Guardrails:**
   - When `BeatTickEvent.playing() == false` (or ticks stop for > 500 ms), decay phrase & tension offsets smoothly back to `0.0` so the player is never stuck with boosted feedback or closed sends after stopping playback.
   - Handle `BeatTickEvent.approximate() == true` smoothly without erratic jumps; reset phrase phase cleanly on `ArrangementLoadedEvent`, `SectionChangedEvent`, and `HarmonicEngineChangedEvent`.

---

### Future Phase E (Clean Follow-On Seam) — Guitar-Reactive FX (Sustain Bloom & Run Ducking)

Deliberately scoped **after Phases A–D** so audio-DSP onset analysis doesn't bloat the initial clock/harmony/MIDI build, while designing the **5th Arbitrator input slot (`guitarReactiveDelta`)** cleanly from Day 1:
- **Input Source Options:**
  1. **FM9 USB Audio DI Channels 5/6 (`48 kHz` dry guitar stream already provided by FM9 USB!):** lightweight local RMS/envelope/onset/sustain/pause detector — zero extra guitar hardware required!
  2. **Fishman TriplePlay (`StudioEvent.GuitarNoteCapturedEvent`):** once Phase 2b MIDI capture lands, adds pitch-height, bend, vibrato, and repeated-motif awareness.
- **Hardware-Realistic Real-Time Gestures on FM9:**
  - **Sustain Bloom (Real-Time Input-Gain Throw):** Once a held note sustains steadily > ~350 ms, smoothly ramp `DELAY_GAIN` / `REVERB_GAIN` / `PITCH_GAIN` upward *while the note is still ringing*, then snap the send closed on the next picked attack! *(Note: `DELAY_GAIN` is a real-time pre-delay send, so it cannot retroactively grab audio after you've already stopped playing — sustaining into the open send or using phrase-clock pre-roll catches the tail authentically.)*
  - **Fast-Run Articulation Ducking:** When onset density spikes (fast 16th-note runs), pull wet send/mix down slightly for clear pick articulation; release on pauses.

---

## 4. Proposed Architecture & Component Split for `/plan`

1. **`studio-events` (Pure Java):**
   - Add `StudioEvent.EnergyGlideEvent(...)`.
   - Extend `StudioSettings` (canonical constructor only — no defaulting legacy constructors, per `S1`/`M6`) with persisted Sync Energy, Beat-1 Scene Switch, Footswitch Remote, and Phrase/Tension/Long-Arc FX preferences.
2. **`studio-harmonic`:**
   - Fix `WavSectionLooperEngine.java:1739-1742` so `ChordChangedEvent.next` resolves across `queuedSectionIndex` onto the first chord of the queued destination section.
3. **`studio-fm9` (`com.studio.fm9.automation` or `com.studio.fm9.sync`):**
   - **`Fm9ParameterArbitrator` (Single Composed Live Modulator):**
     - Single off-EDT worker (never holding its own lock across MIDI I/O, matching `Fm9MusicalSyncConductor`).
     - Captures per-block/per-PID baselines on preset/scene/channel change or manual edits; restores baselines cleanly on disable or transport stop.
     - Composes `baseline + energyDelta + phraseFormDelta + harmonicTensionDelta + guitarReactiveDelta` → clamped, `modifierDriven`-filtered, `wire16`-deduped `sendLiveParamsFast` burst (`<= 10–12 Hz`, hysteresis deadband).
     - Shares `Fm9WorkbenchController`'s exact pause predicate (`busy || pendingProposal != null || rigRefreshDepth.get() > 0`).
   - **`Fm9HarmonicTensionAnalyzer`:** Pure stateless music-theory scorer (`ParsedKeyMode`, `ActiveChord current`, `ActiveChord next` → tension `0..1` + cadence classification).
   - **`Fm9PhraseClockAndArcs`:** Pure stateless/testable phrase-phase, turnaround-envelope, Pre-Swell, and 8–32 bar Long-Arc evaluator fed by `BeatTickEvent`, `SectionQueuedEvent`, `SectionChangedEvent`.
   - **`Fm9SceneRemoteMapping` + `Fm9FootswitchRemote` + Fast `0x0C` Scene Heartbeat:**
     - `~200 ms` `0x0C` scene probe inside `Fm9DeviceClient`/`Fm9WorkbenchController` + app-initiated echo suppression token.
     - Smart scene-name auto-mapper + JSON persistence (`~/.practice-studio/fm9-scene-remote.json`).
4. **`studio-app`:**
   - Bridge `GlideEngine` → `StudioEvent.EnergyGlideEvent`.
   - Add `LowerStageDeckPanel.showChordsDeck()` / `showFretboardDeck()` / `activeDeckMode()`.
   - Add `"fm9-footswitch"` to `MrtLadderConductor.isManualPromptOwner(...)` so footswitch ladder jumps get the `20 s` manual takeover hold.
   - Wire `Fm9FootswitchRemote` actions to `LowerStageDeckPanel`, `MrtLadderConductor`, `StudioHarmonicCoordinator` (optional stem mix / Ghost Anchor), and `Fm9WorkbenchController` (optional Role Bank switch).
5. **UI Placement (Clean Tab 1, Rich Controls in Tab 5):**
   - **Tab 1 (`Fm9ToneDrawer` `368 px`):** Keep the `30 px` Performance Sync FX Strip uncluttered — expose quick toggles & status inside `[▾]` overflow (plus a subtle status dot/badge).
   - **Tab 5 (`Fm9FxProfilePanel` or dedicated collapsible `Performance Automation` section / sub-tab):**
     - **Sync Energy:** Enable toggle, Morph Preset (`Ambient Bloom` / `Dynamic Lead Push` / `Subtle Polish`), Intensity slider (`0–100%`), `Beat-1 Scene Switch` toggle + live energy meter.
     - **Phrase & Tension FX:** Enable toggle, selectable behaviors (**Turnaround Bloom** with Baseline-Relative vs. Aux-Send Throw mode, **Harmonic Tension**, **Long Arc 8–32b**), Intensity slider, Phrase Length (`4b`/`8b`/`Section`), live phase & tension pill (`Bar 8 · Turnaround Bloom | V7→I`).
     - **Footswitch Remote:** Enable toggle, `Auto-Detect from Scenes` button, compact 8-row Scene Mapper (`Sc 1..8` live names → Deck `Comp/Solo/Keep`, Ladder Rung, optional Stem Mix / FX Bank).

---

## 5. Open Design Questions to Resolve in `/plan` (or `/grill-me`)

1. **Aux-Send Throw Mode vs. Baseline-Relative Default:** On unmodified presets where `DELAY_GAIN`/`REVERB_GAIN` starts at `100%`, should Turnaround Bloom default to **Baseline-Relative** (`MIX`/`FEEDBACK`/`DIFFUSE`) with **Console Aux-Send Throw Mode** (lowering idle `DELAY_GAIN`/`REVERB_GAIN` to e.g. `25%` so turnarounds bloom cleanly to `100%`) as a 1-click toggle? *(Recommended: Yes — zero surprise volume drops on user presets, instant 1-click studio-console aux-send throws when desired.)*
2. **Sync Energy Gain Morph Default:** Keep `Sync Energy` defaulting to **Ambient Space Only** (`Delay/Reverb/Plex/Resonator/Synth/Pitch`) with `Drive/Amp Gain` morph strictly opt-in? *(Recommended: Yes.)*
3. **Beat-1 Scene Switch vs. Footswitch Remote Priority:** When both are ON, should a hardware foot stomp pause Beat-1 Scene Switching for `20 s` (matching `MrtLadderConductor.MANUAL_TAKEOVER_HOLD_SEC`)? *(Recommended: Yes, with clear status indicator.)*
4. **Footswitch Remote Stem Mix & Role Bank Coupling:** Default per-scene Stem Mix & Role Bank to `Keep`, with a 1-click `"Smart Comp/Solo Auto-Map"` preset that sets `Comp → Chords + Keys Only + Triad Comping Bank` and `Solo → Fretboard + Guitar+Keys + Melodic Lead Bank`? *(Recommended: Yes.)*
5. **30-Second Real FM9 FW 13.00 Hardware Check Before Coding:**
   - Confirm whether `CoreMidiFm9Transport` receives unsolicited `0x0C` or `0x21` SysEx on footswitch Scene press (if yes, passive ~5 ms detection; if no, `~200 ms` `0x0C` probe works universally).
   - Audition `sendLiveParamsFast` at `10 Hz` on `DELAY_GAIN` (27), `REVERB_GAIN` (23), `DELAY_MIX`, `DELAY_FEEDBACK`, `FORMANT_CTRL` (4), `DRIVE_GAIN`, and `AMP_GAIN` to confirm zero zipper noise on FW 13.00.
   - *(Optional experiment once built: test how MRT3 responds when FM9 turnaround delay throws feed into MRT3's audio context!)*
6. **Deferred Review Item `S10`:** Decide whether to bundle `S10` (strip slot highlighting after Live Macro tweaks + `BankSlotBinding.preferredChannel` on Tier 1 writes) into Phase A or keep separate.

---

## 6. Suggested Phased Build Order for `/plan`

- **Phase A — Shared Foundations & Parameter Arbitrator Core:**
  - `StudioEvent.EnergyGlideEvent`, `StudioSettings` persistence fields, `WavSectionLooperEngine` cross-section `next`-chord lookahead fix, `LowerStageDeckPanel` Comp/Solo API, `MrtLadderConductor` `"fm9-footswitch"` takeover owner, `Fm9DeviceClient` fast `0x0C` scene heartbeat + app-initiated echo suppression, and the `Fm9ParameterArbitrator` baseline/compose/restore engine (with reserved 5th `guitarReactiveDelta` input).
- **Phase B — FM9 Footswitch Scene Remote (Immediate Tactile Win, Zero MIDI Write Risk):**
  - `Fm9SceneRemoteMapping` (smart scene-name auto-detect + JSON persistence), `Fm9FootswitchRemote` wired to Tab 1 Comp ↔ Solo deck, MRT3 Ladder rungs, optional Real Loops stem mix & Role Bank switch, Tab 5 8-scene mapper UI, and simulator unit tests.
- **Phase C — Sync Energy (MRT3 Ladder / LFO Glide → FM9 Tone Morph + Beat-1 Scene Switching):**
  - Energy morph presets (`Ambient Bloom`, `Dynamic Lead Push`, `Subtle Polish`) feeding `Fm9ParameterArbitrator`, Beat-1 quantized FM9 Scene switching with anti-echo token + 20 s footswitch yield, and simulator tests proving zero echo loops and 100% Undo/A-B preservation.
- **Phase D — Phrase-Aware & Tension-Aware FX (Turnaround Throws, Pre-Swell, Harmonic Tension, & Type-II Long Arcs):**
  - `Fm9PhraseClockAndArcs` (4/8-bar Turnaround Bloom with Baseline-Relative & Input-Gain Aux-Send modes + `SectionQueuedEvent` Pre-Swell + 8–32 bar Long-Arc sweeps) + `Fm9HarmonicTensionAnalyzer` (V7→I, sus, dim, borrowed chords, deceptive resolutions) feeding `Fm9ParameterArbitrator`, transport-stop clean baseline decay, Tab 5 controls + live phase/tension indicator, and deterministic timing/composition tests.
- **Phase E (Follow-On) — Guitar-Reactive FX (Sustain Bloom & Fast-Run Ducking):**
  - Dry guitar onset/sustain/pause analyzer (off FM9 USB Audio DI Ch 5/6 and/or Fishman `GuitarNoteCapturedEvent`) feeding `Fm9ParameterArbitrator`'s 5th input for real-time Sustain Bloom Input-Gain throws and fast-run articulation ducking.

---

## 7. Verification Baseline to Preserve

```sh
# Fast offline reactor suite (baseline: 247/247 passing)
mvn -o -Daether.syncContext.named.factory=noop clean test -pl studio-events,studio-fm9,studio-app
```
Every phase must ship with deterministic offline simulator tests (`SimFm9MidiTransport`, `SimWorkbench`, synthetic `BeatTickEvent` / `EnergyGlideEvent` / `ChordChangedEvent` sequences) verifying:
- Zero `Undo` / `A/B` mutation across continuous modulation, Input-Gain aux-send throws, and Beat-1 scene switches.
- Zero feedback/echo loops when Sync Energy Beat-1 Scene Switching and Footswitch Remote are both active.
- Zero writes to `modifierDriven` PIDs or while `controller.isBusy() || controller.isPlanStaged()`.
- Clean baseline restoration on toggle-off or transport stop.
- Cross-section `next` chord lookahead in `WavSectionLooperEngine` when a section is queued.
