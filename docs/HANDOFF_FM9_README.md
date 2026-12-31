# Handoff: Dedicated `studio-fm9` README & Hero Graphic

## 1. Goal & Audience

Create a dedicated, musician-first README at **`studio-fm9/README.md`** (with a matching dark-console hero graphic at the top, just like root [`README.md`](../README.md) and [`0xfarles/mrt3-goose`](https://github.com/0xfarles/mrt3-goose)) that gives a reader an immediate, intuitive sense of:

1. **What `studio-fm9` actually does** — turning a Fractal Audio FM9 (FW 13.00) into a live, harmonically aware studio instrument directly inside Practice Studio with zero external sidecars.
2. **Why the Practice Studio harmonic-state synergy is the secret weapon** — explaining clearly what real-time integration with Practice Studio's shared `StudioEventBus` (Key, Mode, Live Chords, BPM, Sections) unlocks that neither standalone hardware presets nor a standalone LLM prompt can do.
3. **A clean, complete overview of its capabilities** — without drowning the reader in dense SysEx byte tables or low-level engineering jargon.

> **Editorial guardrail — keep it crisp and scannable!**
> Aim for **~170–230 lines** total. Lead with *what you hear, play, and click* in every section. Put deep protocol/safety internals (SysEx opcodes, Panama FFM, `Fm9WireGuard`, catalog stats) in a compact closing table or `<details>` block so the page breathes visually.

---

## 2. Deliverables

1. **Hero Graphic:** `docs/images/concept_fm9_hero.png` (16:9 widescreen dark brushed-console architecture graphic matching the exact visual style of `docs/images/concept_architecture_fm9.png`).
2. **Fresh 2× HiDPI UI Screenshots** (rendered headlessly via `StudioApp --fake-all --no-bridge --screenshot ...`, saved under `docs/images/`):
   - `docs/images/fm9_sync_fx_profiles.png` — Tab 5 (`FM9 Rig`) showing the `6×14` grid + `Sync FX Profiles` sub-tab (`Swap FX`, role filter pills `All | Lead | Comping | Multitap | Sync Key | Mix / HP`, Live Macros + Harmony Interval quick-pills, and Live Musical Sync Engine Matrix).
   - `docs/images/fm9_gain_leveling.png` — Tab 5 showing the `Gain & Leveling` sub-tab (optional if space stays clean; keep total screenshots in `studio-fm9/README.md` to **3–4 max** including the hero so the page feels curated, not cluttered).
   - Reuse existing `docs/images/fm9_rig_grid_diff.png` (Diff Overlay) and refresh `docs/images/cockpit_fm9_tone.png` so it showcases the new `30 px` **Performance Sync FX Strip** (`[♪ E Dor] [1:Harm] [2:Shim] [3:Arp] [4:Reso] [▾]`) directly below the Mini-Chain Bar!
3. **Dedicated Page:** `studio-fm9/README.md` (linking images via `../docs/images/...`).
4. **Root `README.md` Cross-Link:** Add a clear top-of-Section-5 callout (and/or badge) in root `README.md` pointing readers to `[studio-fm9/README.md](studio-fm9/README.md)` for the full FM9 tour, Live Key/Chord Sync engines, and 37 Zero-LLM FX Profiles.

---

## 3. Hero Graphic Art Direction (`docs/images/concept_fm9_hero.png`)

**Visual sibling reference:** Inspect `docs/images/concept_architecture_fm9.png` BEFORE generating so `concept_fm9_hero.png` looks like it came from the exact same studio hardware brochure series.

### Style & Palette Lock
- **Canvas:** 16:9 widescreen dark anodized slate-metal studio faceplate (`#0f141c` / `#161d29`) with rounded outer bezel, subtle corner hex screws, faint circuit/grid background lines, and a centered top nameplate tab reading **`STUDIO FM9`** (exact same typography/bevel as `PRACTICE STUDIO` in `concept_architecture_fm9.png`).
- **3-Color Neon Accent Language (FlatLaf Studio Dark):**
  - **Amber (`#f59e0b`)** — Practice Studio Harmonic State (`KEY · MODE · CHORDS · BPM`).
  - **Violet (`#a78bfa`)** — AI Tone & Multi-Row Layout Planner (`PLAN · DIFF · UNDO`) + Zero-LLM FX Profiles.
  - **Teal (`#2dd4bf`)** — Live Fractal FM9 Hardware (`6×14 GRID · LIVE DSP · COREMIDI`).
- **Composition (Clean Left-to-Right Convergence, Minimal Text — No Long Sentences!):**
  - **Left Column (Two Stacked Input Cards):**
    - Top-left card (**Amber glow**): **`HARMONIC STATE`** with crisp minimal icons (music note, chord grid, metronome wave) and concise sub-label `BPM · KEY · LIVE CHORDS`.
    - Bottom-left card (**Violet glow**): **`FX PROFILES & AI`** with crisp minimal icons (4-slot bank pads + spark/waveform) and concise sub-label `37 PROFILES · DIFF PLAN`.
  - **Center Card (Focal Hero, Dual-Accent Teal/Amber):**
    - **`REAL-TIME SYNC ENGINE`** showing a sleek miniature **`6×14` glowing routing grid** with multi-row parallel cables (teal main spine + violet/amber parallel wet lanes) and sub-label `ZERO-GAP CH A–D · LIVE HZ`.
  - **Right Card (Teal glow, Output):**
    - **`FRACTAL FM9`** with a minimalist glowing hardware unit / USB-MIDI wave + `FW 13.00 · VOLATILE RAM` sub-label, plus tiny glowing tags for the live-synced DSP blocks (`PITCH · RESO · SYNTH · MULTITAP · COMB · RING · PEQ`) OR iconic clean 4-node DSP wave icon (prefer ultra-clean iconography over tiny illegible text!).
- **Hard Rules for `image-generator`:**
  - Crisp, legible, properly spelled all-caps sans-serif labels only (max 2–4 short words per card).
  - Zero paragraphs, zero tiny fine print, zero overlapping wires, zero visual clutter.
  - Inspect the generated PNG with `read_file` at `high` resolution and regenerate if any label has typos or muddy lines.

---

## 4. Recommended Structure for `studio-fm9/README.md`

Keep the exact top-of-page visual rhythm of root `README.md`:

```markdown
<p align="center">
  <img src="../docs/images/concept_fm9_hero.png" alt="..." width="100%" />
</p>

<h1 align="center">Studio FM9 — Live Musical Sync &amp; AI Rig Workbench</h1>

<p align="center">
  <strong>Turns your Fractal FM9 into a harmonically aware instrument synced live to every key, chord, and tempo change in Practice Studio.</strong>
</p>

<p align="center">
  <!-- 5–6 Flat-Square Shields.io badges: Pure Java 25, FW 13.00 SysEx, 7 Live Key/Chord Engines, 37 Zero-LLM Profiles, Volatile RAM Only, Parent Studio link -->
</p>
```

### Section-by-Section Outline (~170–230 lines total)

#### 1. **Why Integrate the FM9 with Practice Studio?** (The Synergy Thesis — ~15 lines)
- Contrast **static hardware presets** (and standalone AI tone builders) vs. **live harmonic integration**:
  - A guitar modeler normally has no idea what key the jam is in, what chord just landed on Beat 1, or that the band just drifted from `106` to `109 BPM`.
  - An LLM is great at designing rigs and dialing amp circuits, **but an LLM can never re-tune a resonator, harmonizer, synth pad, or ring modulator in 15 milliseconds on a chord change**.
  - Because `studio-fm9` shares Practice Studio's live `StudioEventBus` with **Real Loops**, **ChordPulse**, **Jam Deck**, and the **Fretboard**, three layers work together as one system:
    1. **Real-Time Harmonic Sync (`Sync Key` + `Sync BPM`):** Hardware pitch, comb, filter, synth, and tempo engines track the song and every chord change live — zero audio dropouts, zero Undo clobber.
    2. **Zero-LLM Instant FX Profiles (`37` built-ins):** 1-click auditioning for Melodic Lead, Triad Comping, Multitap Delay, and Key-Synced textures with automatic `Swap FX` cleanup and `6–15 ms` Channel `A–D` switching.
    3. **Context-Aware AI Rig Workbench:** Natural-language `Ask` & `Plan Tone` grounded in both your live `6×14` hardware grid *and* the active backing track's Key, Mode, and BPM — always reviewed in a visual `Diff Overlay` before touching the unit.

#### 2. **Live Musical Sync (`Sync Key` & `Sync BPM`) — The Secret Weapon** (~35 lines)
- Highlight **`Sync BPM`** (locks FM9 hardware tempo via `SysEx 0x14` to Real Loops / ChordPulse, including `Type-II Wander` drift, without touching Undo).
- Present the **7 Live Key & Chord-Synced DSP Engines** in one clean, ultra-scannable table (this is the centerpiece of the page!):

| FM9 Block | What You Hear Live | Sync Intelligence | CPU Cost |
| --- | --- | --- | --- |
| **`PITCH`** | Twin-guitar diatonic harmonies, cascading harp shimmer, tempo+key arpeggiator | **`Smart Chords`** holds Song Key on diatonic chords and shifts automatically on borrowed chords (`V7 → HARM. MINOR`) | `~14–18.5%` |
| **`RESONATOR`** | Open-piano / sitar sympathetic chordal halo | Both `CHORDAL` and **`MANUAL` mode** — voices all **27 chord qualities** (`sus2`, `add9`, `maj9`, `m9`, `m11`, `m7b5`) with `2×` neg-feedback pitch law & `<2`-beat rapid-chord guard | `~4.5%` |
| **`SYNTH`** | Dynamics-swelling Moog/organ Root+5th+8ve drone or live chord triad pad | `ENV ONLY` voices track Song Key or Live Chords, merged upstream of `REVERB 1` for a lush release tail | `~6.5%` |
| **`MULTITAP`** | Chord-tuned comb echoes, vocal bandpass echoes, or glassy in-key bell repeats | 3 built-in 4-tap engines (`COMBTIME1..4`, `FREQ1..4`, `RINGFREQ1..4`) — **0% extra CPU** on presets that already include `MultDly 1` | `0%` extra *(or `~9%`)* |
| **`FILTER`** | Single-string sympathetic tube / sitar tonic drone | Auto-tracks `Feedback Comb` (`FILTER_COMBTIME`) — **never** touches standard boosts or EQs | `~1.5%` |
| **`RINGMOD`** | Moog-style in-key organ overtones & SSB bell frequency shifter | Locks `RINGMOD_COARSE` (fine-compensated) when `TRACK = OFF` so sidebands stay musical | `~2.0%` |
| **`PEQ`** | Polyphonic 5-band chord-harmonic acoustic bloom out of your dry amp | Only syncs deliberate narrow-Q (`Q ≥ 3.5`) 5-band peaking banks — **never** hijacks normal tone EQ | `~2.0%` |

- Briefly note the **interactive test strip** in Tab 5 (lock any Key/Mode manually or tap `I / i7 / IV / V7 / vi / bVII` audition buttons — synced bidirectionally with the Fretboard via `KeyContextChangedEvent`).

#### 3. **Zero-LLM FX Profiles & Instant Switching (`37` Built-Ins)** (~30 lines + `fm9_sync_fx_profiles.png` & `cockpit_fm9_tone.png`)
- **Role-Based Library:** Filter cleanly by **`All | Lead | Comping | Multitap | Sync Key | Mix / HP`** — covering Holdsworth ducked lead clouds, pedal-free auto-swell violin clouds, Micro-Pitch H3000 stereo leads, Ducking/Tape delays, Solo Mid-Boost, Harmonic Tremolo, Auto-Panner, Funk Snap Comp, Script 90 Vibe, TC 1210 Wide Expander, CE-2 Sparkle, plus all 18 key/chord-synced engines.
- **`Swap FX` vs. `Stack` Mode:** `Swap FX` (on by default) lets you click down the table to audition sounds with **zero CPU creep** — removing previously table-installed blocks automatically while **never deleting blocks that came with your preset** (only bypassing them). Uncheck to `Stack` multiple FX.
- **Three-Tier Instant Switching:**
  - **`⚡ Ch A–D` (Tier 0, ~6–15 ms, zero audio gap):** Pre-stage Channels `A–D` via `Bank ▾` (`Lite` / `Full` bank) for glitch-free mid-jam switching with spillover bypass order.
  - **`● Ready` (Tier 1, ~50–150 ms):** Single-block delta write when the block is already on your grid (with automatic series/parallel Mix & Kill-Dry adaptation).
  - **`+ Install` (Tier 2, ~400–800 ms, zero LLM):** Deterministic placement + live Key/Chord tuning in one burst (Shift+Click or `Stage Diff` previews in Diff Overlay first).
- **Performance Strip & Customization:** Right from Tab 1's **`30 px` Performance Sync FX Strip**, switch between **4 Role Banks** (`Sync Key`, `Melodic Lead`, `Triad Comping`, `Multitap`), **`Pin ▾`** any profile to Slots `1–4`, tweak live **Macros** & **Harmony Interval Quick-Pills** (`+3rd`, `+5th`, `+6th`, `+8ve`, `-3rd`, `-6th`), or capture any dialed-in hardware block with **`+ Save Block`**.

#### 4. **`6×14` Grid Workbench, `Shunt / ← Back` & AI Layout Synthesis** (~30 lines + `fm9_rig_grid_diff.png`)
- **Live `6×14` Grid & Block Inspector (`⌘5`):** Click any cell to inspect active subtype parameters, toggle bypass (`Space`), switch Channels `A–D`, edit values directly, or read amp circuit dossiers (`CLASS_A_NO_NFB`, `MESA_MARK_PRE_TMB_GEQ`, etc.).
- **Cable-Preserving `Shunt` / `← Back` Block Parking:** Need CPU headroom on a packed 14-block preset? Click **`Shunt`** on any unused block to park it in memory (saving its CPU while keeping every cable wired — automatically using a bypassed unity `VOLPAN THRU` bridge when FM9's 1-SysEx-shunt hardware limit is reached) and click **`← Back`** anytime to restore all 4 channels bit-for-bit.
- **Human-in-Command AI Tone & Multi-Row Layout Planner:**
  - `Ask` (read-only tone advice) vs. `Plan Tone` (surgical tweaks or `Whole Rig` multi-row layouts with parallel wet-only branches).
  - Live streaming reasoning trace + visual **`Diff Overlay`** (`+NEW`, `-DEL`, `⇄ MOVE`, emerald parallel cables) — **nothing touches the FM9 until you click `✓ Confirm & Send` (`⌘Enter`)**.
  - **Headphone Mode & 1-Click `Voice HP`:** Optimizes AI plans for headphones and provides instant zero-LLM Cab Room/Air/Hi-Cut/Lo-Cut voicing.

#### 5. **Live Gain Staging, Scene Leveling & Noise Gate Calibration** (~15 lines)
- Dedicated **`Gain & Leveling`** sub-tab with opt-in `~12 Hz` live hardware VU (`IN 1`, `OUT 1 L/R`), exact live `0x01 0x37` CPU %, and Amp plate telemetry.
- **1-Click `Strum-to-Target` Scene Leveling** (automatically chooses `OUTPUT 1 Scene Level` when two scenes share the same `AMP 1` channel!), **1-Click `Silence-to-Calibrate` Input 1 Noise Gate**, and static gain-staging audit fixes.

#### 6. **Hardware Safety & Under the Hood** (Compact / `<details>` Collapsible — ~25 lines)
- **Volatile RAM Only (`Fm9WireGuard`):** Structurally refuses `0x01 0x26` Flash `STORE`, `GLOBAL`, and user-cab writes — rebooting or changing presets always returns to your saved FM9 flash untouched.
- **Lossless 4-Channel `Undo` & `A/B`:** Captures full `6×14` grid + all 4 channels (`A–D`) raw `wire16` buffers before edits; preserved cleanly across `Sync BPM`, `Sync Key`, and sequential FX auditions so one **Undo** unwinds the whole session.
- **Live CPU Limit Guard & Auto-Rollback:** Checks real `0x01 0x37` hardware CPU against a `78%` safe pre-install ceiling (advising which unused/bypassed blocks to `Shunt`) and automatically rolls back if post-apply CPU crosses `≥ 81%`.
- **Pure-Java 25 In-Process Architecture:** Direct macOS `CoreMIDI.framework` over Project Panama FFM, FW 13.00 catalog (`38` blocks, `1,535` named PIDs), zero sidecars, plus full stateful `6×14` offline simulator (`--fake-fm9` / `./scripts/run-fake.sh`).

---

## 5. Exact Headless Commands for Fresh 2× HiDPI Screenshots

No physical FM9 hardware is needed to render crisp 2× HiDPI screenshots matching the existing docs:

```sh
# 1. Ensure classes are compiled (and dependency classpath exported if needed)
mvn -o -Daether.syncContext.named.factory=noop test-compile -pl studio-app

# 2. Tab 5 — Sync FX Profiles (shows 6x14 grid + Swap FX + Role Filters + Macros + Interval Pills + Sync Matrix)
#    (Run StudioApp with -Dsun.java2d.uiScale=2 --fake-all --no-bridge --tab fm9rig --fm9-sync-fx --screenshot docs/images/fm9_sync_fx_profiles.png)

# 3. Tab 1 — Performance Cockpit with FM9 Drawer + 30 px Performance Sync FX Strip
#    (Run StudioApp with -Dsun.java2d.uiScale=2 --fake-all --no-bridge --fm9-drawer --fm9-sync-fx --screenshot docs/images/cockpit_fm9_tone.png)
```

*(Note: verify `docs/images/fm9_rig_grid_diff.png` is still crisp and accurate; no need to re-render unless changed. If rendering inside sandbox, use `/opt/homebrew/Cellar/openjdk/27.0.1.1/libexec/openjdk.jdk/Contents/Home/bin/java` with module `target/classes` + Maven dependency classpath.)*

---

## 6. Verification Checklist Before Finishing

- [ ] `docs/images/concept_fm9_hero.png` generated, inspected at high resolution via `read_file`, zero typos, matches `concept_architecture_fm9.png`'s dark brushed-console aesthetic and Teal/Amber/Violet neon language.
- [ ] `docs/images/fm9_sync_fx_profiles.png` and updated `docs/images/cockpit_fm9_tone.png` rendered at 2× HiDPI and visually inspected via `read_file`.
- [ ] `studio-fm9/README.md` written cleanly (~170–230 lines), zero broken relative links (`../docs/images/...`, `../README.md`, `../LICENSE`), zero hallucinated features or unverified claims.
- [ ] Root `README.md` Section 5 links prominently to `[studio-fm9/README.md](studio-fm9/README.md)`.
- [ ] Every factual metric verified against current codebase (`38` FW 13.00 blocks, `1,535` named PIDs, `37` built-in FX profiles, `4` Role Banks, `7` live Key/Chord-synced DSP engines, `27` chord qualities in `RESONATOR MANUAL`, `78%` pre-install safe CPU ceiling / `81%` auto-rollback).
