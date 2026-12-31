# Pre-Plan Architecture Handoff — FM9 `4×14` Routing Grid View & LLM Topology Synthesis (`studio-fm9` Phase 2)

**Date:** 2026-12-30  
**Target Repository:** `/Users/farles/git/practice-studio` (modules `studio-fm9`, `studio-app`, `studio-events`; Java 25)  
**Target Hardware:** Fractal Audio FM9 on **Firmware 13.00** over macOS USB CoreMIDI (Java 25 Panama FFM)  
**Session Workflow:** **Plan-First (`/plan`) → Implementation** (do **not** edit production code until the operator approves the plan)  
**Recommended Planning Model:** **`Gemini Neon (XHigh)`** (or **`Gemini Carbon (High)`** if expanding scope to a full interactive drag-and-drop patchbay + 8-scene matrix designer; see §0 below)

---

## 0. Model Recommendation for the Next Session (`Neon XHigh` vs `Carbon High`)

- **Default Recommendation — `Gemini Neon (XHigh)` (`/plan` → Implementation in one continuity or paired with `Orchestrator`):**
  - Because all FW 13.00 SysEx byte laws (`0x01 0x2E` 32-bit cell + shunt + 6-bit cable bitfields, `0x01 0x30`, `0x01 0x32`, `0x01 0x35`), the 38-block `Fm9UnifiedCatalog`, `CoreMidiFm9Transport`, `SimFm9MidiTransport`, and `RepairLoop` are already built and verified in `practice-studio`, this phase is primarily **constraint-heavy algorithmic & Swing UI specification** (DAG-to-`4×14` auto-routing, topological diffing, structural `Undo`, and 2× HiDPI canvas rendering). `Neon (XHigh)` hits top coding-agent accuracy on multi-constraint graph/protocol design with faster iteration and leaner quota usage than `Carbon`, and can transition straight from plan approval into implementation.
- **When to Choose `Gemini Carbon (High)` for the Planning Pass Instead:**
  - Switch the `/plan` session to `Carbon (High)` (plan-only, then hand off execution to `Neon (XHigh)`) **only** if you decide to expand v1 into a full **FM9-Edit-class interactive patchbay** (freehand drag-and-drop cable patching, 8-scene × 4-channel state matrix editor, DSP CPU modeling across all 336 amp subtypes, and cross-song virtual preset library management in `StudioProfileManager`).

---

## 1. Mission & Product Goal

Upgrade `practice-studio` from **"inspect and tweak blocks already sitting on the FM9's loaded preset"** to **full visual and generative mastery of the FM9's `4 × 14` routing grid**:

1. **First-Class FM9 `4 × 14` Routing Grid UI in `studio-app`:**
   - Render the live FM9 `4 × 14` signal grid (blocks, shunts, series & parallel split/merge cables, active channel `A–D` badges, bypass state, active subtype labels, and modifier indicators) in crisp 2× HiDPI FlatDarkLaf styling.
   - Allow clicking any block on the grid to inspect its live decoded FW 13.00 parameters (`cont` + `enum` + `blockdocs` summary) and preview **visual topological diffs** (ghosted added/moved/removed blocks & cables) before confirming an LLM plan.
2. **LLM Grid Layout Creation & Structural Rewiring (`NativeFm9ToneEngine`):**
   - Empower the LLM planner to **design complete signal-chain layouts from scratch** or **restructure an existing preset's topology** (e.g., *"Build a Trey/Goose dual-delay + parallel quad-diffusor ambient rig around an AC-20 12AX7 Treble"*, *"Split a wet-only parallel Plex Shimmer + Cloud Reverb row around my main delay"*, or *"Remove Wah and Flanger, insert a Studio FF Compressor before Drive 1, and move EQ post-Cab"*).
   - Maintain the **100% Volatile Edit Buffer + Human-in-Command (`✓ Confirm & Send` / `⌘Enter`) + Lossless 1-Click `Undo` / `A/B`** safety guarantees.

---

## 2. Verified Baseline in `practice-studio` (What Exists vs. Exact Gaps)

All 6 Maven modules in `/Users/farles/git/practice-studio` compile and pass `100%` of tests on Java 25 with **0% runtime or build-time dependency on `ToneCommand`**. Keep `/Users/farles/git/javabot` strictly read-only.

### 2.1 Existing `studio-fm9` Capabilities & Gaps to Close

| Component | File | Already Built & Verified | Exact Gap for Full Grid View & LLM Layout Creation |
| --- | --- | --- | --- |
| **FW 13.00 Unified Catalog** | `studio-fm9/.../catalog/Fm9UnifiedCatalog.java` + `fm9_fw13_unified_catalog.json` | `38` blocks, `1,535` named active `pid`s, `effectIds` per instance (`maxInstances`), `primaryTypePid`/`secondaryTypePid`, wire-order `options`, `fm9_amp_topologies.json`, `894` `blockdocs` entries, `< 50 ms` cold load. | Lacks per-block **stereo/mono I/O behavior metadata** (e.g., `AMP` sums to mono; `CAB`/`DELAY`/`REVERB`/`PLEX`/`MULTITAP` stereo), **parallel `Kill Dry` / `Bypass Mode` `pid` pointers**, and **approximate FM9 DSP CPU cost weights** per block family. |
| **SysEx Frame Codec** | `studio-fm9/.../sysex/Fm9SysexProtocol.java` | Builders exist for `buildGridRead()` (`01 2E`), `buildGridSelectCell(cellIdx)` (`01 30`), `buildGridPlaceBlock(effectId, cellIdx)` (`01 32`, `0` = delete), `buildGridCable(srcCol, srcRow, dstCol, dstRow, connect)` (`01 35`). | **`parseGridRead(...)` currently only unpacks `bits 16..29` (`effectId`)** — it misses **shunt bit 10 (`0x0400`)** when `hi16 == 0` AND does **not** unpack the **6-bit incoming-cable mask (`bits 0..5`)**! `encodeSyntheticGridReply(...)` also omits shunt bit `0x0400` and the 6-bit cable mask. |
| **CoreMIDI & Sim Transports** | `CoreMidiFm9Transport.java` & `SimFm9MidiTransport.java` | `CoreMidiFm9Transport` uses Java 25 Panama FFM directly over macOS `CoreMIDI.framework` (`MIDISendSysex` + multi-packet `MIDIReadProc`). `SimFm9MidiTransport` simulates all 38 blocks, 4 channels, 8 scenes, and `0x1F` bulk dumps. | `SimFm9MidiTransport` stores a simple `Map<Integer, Integer> gridPlacement` and ignores `effectId == 0` cell deletes, multi-shunt cells, and `0x01 0x35` (`SUB_GRID_CABLE`) cable state. Must upgrade `SimFm9MidiTransport` to a true stateful `6 × 14` cell + 6-bit cable matrix simulator! |
| **Hardware Client & Snapshots** | `Fm9RigApi.java` & `Fm9DeviceClient.java` | `readFullRigSnapshot()`, batched `0x52`/`0x09` writes + `0x1F` readback verify, `addBlock(block, inst, "pre"\|"post"\|"any")` (replaces an existing shunt only), raw-`wire16` `Undo` & `A/B`. | `GridCell` has no `inRowMask` / cable edges; `addBlock` fails whenever no free shunt pre-exists; no `removeBlock`, `moveBlock`, `placeShunt`, `setCable`, or full-grid diff applier; **`RawEditBufferSnapshot` only captures parameter `wire16` arrays, NOT grid cell positions or cables** (so `Undo` cannot yet undo block deletions/moves/rewires!). |
| **LLM Planner & Validator** | `Fm9PlanCodec.java`, `Fm9PlanValidator.java`, `Fm9ContextBuilder.java`, `NativeFm9ToneEngine.java` | Subtype-conditioned `set_param`, `set_enum`, `set_type`, `set_cab`, `set_bypass`, `set_channel`, `set_scene`, `set_tempo`, and shunt-only `add_block` with 2-turn `RepairLoop`. | Cannot express or validate multi-row topologies, parallel splits/merges, block removals, cell moves, or scratch rig builds; `Fm9ContextBuilder` does not serialize the current `4 × 14` 2D grid + cable adjacency graph to the LLM. |
| **Cockpit UI** | `Fm9ToneDrawer.java` (`studio-fm9`) & `PerformanceCockpitPanel.java`, `StudioApp.java` (`studio-app`) | Top-level tabs: `Performance`, `Prompt Roulette`, `Real Loops`, `Jam Deck`. `Performance` has `LowerStageDeckPanel` (`Chords \| Fretboard`) and right-docked `368 px` `Fm9ToneDrawer`. | Zero visual `4 × 14` grid view, zero cable rendering, zero click-to-inspect block parameter table, and zero visual topology diff preview. |

---

## 3. Register A — Hardware-Verified FM9 Routing Grid Wire Laws

Do **not** guess wire layouts. Every frame below is verified against `javabot/axefx-sysex-maps/{TOPOLOGY.md, ADVANCED_COMMANDS.md}` and real FM9 hardware captures (`javabot/audio-lab/fm9probe/runs/status-20260808-191328.log`).

### 3.1 Exact 32-Bit Cell Record Law in `0x01 0x2E` (755-Byte Grid Reply)
Request: `F0 00 01 74 12 01 2E 00 38 F7`. Reply: `755` bytes (`m[0] = 0xF0 .. m[754] = 0xF7`).

The protocol transmits a **`6 wireRows × 14 cols`** matrix (`wireRow ∈ [0..5]`, `col ∈ [0..13]`), where **each cell is an exact 32-bit unsigned word (`w32`)** starting at stream bit `B - 16`, with:
```text
B = -2580 - 192 * col - 32 * wireRow
For bit k in 0..31:
    streamBit = B - 16 + k
    byteIdx   = (-streamBit + 6) / 7          // integer floor division in Java: Math.floorDiv(-streamBit + 6, 7)
    bitInByte = streamBit + 7 * byteIdx       // 0..6 within 7-bit SysEx payload byte m[byteIdx]
    bitVal    = (m[byteIdx] >>> bitInByte) & 1
```
Verified 32-bit word layout across all 84 cells of real FM9 capture `status-20260808-191328.log` (`0` anomalies):
- **`bits 16..31` (`hi16 = (w32 >>> 16) & 0xFFFF`)**: Exact 16-bit **`effectId`** (`0` if empty or shunt; `37 = INPUT 1`, `42 = OUTPUT 1`, `58 = AMP 1`, `62 = CAB 1`, `78 = MULTITAP 1`, `206 = NAMPLAYER 1`, etc.).
- **`bit 10` (`(w32 & 0x0400) != 0`)**: **`SHUNT` flag** when `hi16 == 0`!
  - *Empirical proof from `status-20260808-191328.log` `(wireRow=2, col=10)`:* `w32 = 0x0000_0404` → `hi16 = 0x0000`, `low16 = 0x0404` (`0x0400` = Shunt + `0x0004` = incoming cable from `wireRow 2`)! Note: fixing `Fm9SysexProtocol.parseGridRead` and `encodeSyntheticGridReply` to read/write the full 32-bit cell word (`hi16` + `0x0400` shunt bit + `0x003F` cable mask) is a mandatory Milestone 1 foundation task.
- **`bits 0..5` (`inRowMask6 = w32 & 0x3F`)**: **6-bit incoming cable bitmask** from the immediately preceding column (`col - 1`).
  - Bit `r` (`(inRowMask6 & (1 << r)) != 0`, `r ∈ [0..5]`) means a cable connects `(srcWireRow = r, srcCol = col - 1)` → `(dstWireRow = wireRow, dstCol = col)`.
  - Multiple bits set = **parallel fan-in (sum/merge)** into this cell.
  - Multiple cells in `col` having bit `r` set = **parallel fan-out (split)** from `(r, col - 1)`.
  - Source blocks (`INPUT 1..4` at `col = 0` or mid-grid `RETURN 1..2`) have `inRowMask6 == 0`. Any non-source block with `inRowMask6 == 0` is **unwired (receives silence)**. Even plain horizontal adjacent blocks require their explicit bit `(1 << wireRow)` set!

### 3.2 Cell Addressing, Block/Shunt Placement, Deletion & Cabling Commands
All topology frames use `cellIndex = col * 6 + wireRow` (`0..83`):

1. **Place Block (`0x01 0x30` + `0x01 0x32`):**
   - `F0 00 01 74 12 01 30 00 00 00 00 00 <cellIndex> <ck> F7` (select cell)
   - `F0 00 01 74 12 01 32 00 <blkLo> <blkHi> 00 00 <cellIndex> <ck> F7` (place `pack14(effectId)`)
   - Can only place an `effectId` **not currently on the grid** (moving an on-grid block to a new cell requires deleting it from its old cell first, or swapping via temp save!).
2. **Delete Cell (`0x01 0x30` + `0x01 0x32` with `effectId = 0`):**
   - Select `<cellIndex>`, then place `effectId = 0` (`01 32 00 00 00 00 00 <cellIndex>`).
   - **Does NOT auto-bridge neighbors** (leaves an open gap unless replaced by a block/shunt or re-cabled) and requires **`>= 40 ms/cell` pacing** during multi-cell clears so the DSP does not drop frames.
3. **Connect / Disconnect Cable (`0x01 0x35`, Idempotent):**
   - Cables strictly connect adjacent columns (`dstCol == srcCol + 1` in Fractal's column-stepped grid; multi-column horizontal runs require shunts in intermediate columns!).
   - `srcIdx = srcCol * 6 + srcWireRow`, `dstIdx = dstCol * 6 + dstWireRow`:
     - `c0 = (srcIdx >>> 1) & 0x7F`
     - `c1 = ((dstIdx >>> 2) | ((srcIdx & 1) << 6)) & 0x7F`
     - `c2 = ((dstIdx & 3) << 5) & 0x7F`
     - Frame: `01 35 00 00 00 00 00 <flag> 00 00 00 00 00 00 02 00 <c0> <c1> <c2>` (`flag = 0x01` CONNECT, `0x02` DISCONNECT).
4. **Editor Contention Rule (`TOPOLOGY.md` & Live Finding):**
   - Run live topology edits with **`FM9-Edit.app` CLOSED** (a connected editor re-asserts its cached grid and clobbers `01 32` block placements) and **no browser WebUSB tab (`Google Chrome` `AppleUSBHostDeviceUserClient`)** holding `IOUSBHostInterface@4`.

### 3.3 Register A Micro-Probes to Confirm on Live FM9 FW 13.00 (5-Minute Pre-Flight)
Before locking hardware constants in the implementation milestone, run a 5-minute probe on the user's connected FM9 (FW 13.00) to confirm three FM9-specific boundary details (since `TOPOLOGY.md` was recorded on 6-row Axe-Fx III FW 32.02):
1. **Exact FM9 4-Row → 6-Wire-Row Offset:** We already know from `status-20260808-191328.log` that FM9's default main row sits on `wireRow = 2`. Confirm on a preset with blocks placed in FM9 UI Rows 1, 2, 3, and 4 whether FM9's 4 playable rows map to `wireRow ∈ {0, 1, 2, 3}` (UI Row 3 = `wireRow 2`) or `wireRow ∈ {1, 2, 3, 4}` (UI Row 2 = `wireRow 2`), and ensure `01 32` refuses out-of-bounds rows on FM9!
2. **FM9 FW 13.00 Shunt Placement `effectId` Pool:** In `FM9-Edit` FW 13.00 Mach-O symbols, `ID_SHUNT = 1024` (`0x0400`), while Axe-Fx III `TOPOLOGY.md` placed shunts using distinct pool IDs (`1027, 1029, 1032...` / `03 08` in `pack14` = `1027`). Verify on live FM9 FW 13.00 whether `01 32` accepts `effectId = 1024` repeatedly across cells or requires distinct shunt instance IDs (`1024 + k`).
3. **Newly Placed Block Default State & Pacing:** Confirm the settle time needed after `01 32` (`~60–120 ms` vs `270 ms`) before `0x1F` `bulk_read` and `0x52`/`0x09` subtype/parameter writes succeed reliably on the newly placed block.

---

## 4. Seven Core Architectural Decisions for the Planning Session (`D1`–`D7`)

The `/plan` session should evaluate trade-offs and lock concrete designs for each of these seven decisions:

### D1. LLM Topology Representation: Declarative Graph DSL + Deterministic Java Auto-Router vs. Raw `(row, col)` Cell Ops
Asking an LLM to hand-compute `(row, col)` coordinates, column-by-column shunt bridges, and raw `(srcRow, srcCol) -> (dstRow, dstCol)` cables across 14 columns frequently produces off-by-one column gaps, disconnected wires, or 15-block chains overflowing column 14.
- **Recommended Hybrid Architecture to Evaluate & Specify:**
  1. **Surgical Mode (`wholeRig == false`, default tweaks):** Keep existing fast parameter actions (`set_param`, `set_enum`, `set_type`, `set_cab`, `set_bypass`, `set_channel`) plus upgraded surgical topology actions:
     - `insert_block` (auto-places into nearest shunt or shifts downstream shunts/blocks cleanly and wires series cables!),
     - `remove_block` (`bridge_with_shunt: true|false` — so removing a mid-chain series block doesn't accidentally sever audio to `OUTPUT 1`!),
     - `add_parallel_branch` (attaches a parallel row splitting after `after_block` and merging into `before_block`, auto-routing shunts across intermediate columns!).
  2. **Declarative Layout Mode (`set_topology` / `wholeRig == true`):** Let the LLM describe the **signal-flow DAG** at a musical level — e.g., an ordered `main_chain` (`INPUT 1 → COMP 1 → DRIVE 1 → AMP 1 → CAB 1 → DELAY 1 → OUTPUT 1`) plus optional `parallel_branches` (`split_from: "CAB 1"`, `merge_into: "OUTPUT 1"`, `blocks: ["PLEX 1"]`, `wet_only: true`) or dual-row splits (`OUTPUT 2` FOH vs stage amp).
  3. **Deterministic Java `Fm9GridLayoutSolver`:** Compiles the declarative DAG into an exact `4 × 14` `(row, col)` cell + shunt + `01 35` cable matrix, packing columns cleanly (`INPUT 1` at `col 0`, `OUTPUT 1` at `col 13` with trailing shunts for future expansion, parallel branches assigned to free rows above/below with auto-shunt padding so split and merge columns align to `dstCol == srcCol + 1`). If the requested graph cannot fit in `4 × 14`, `Fm9GridLayoutSolver` returns an exact diagnostic error to `RepairLoop` (`"Main chain requires 15 columns (max 14); move REVERB 1 into a parallel branch or drop 1 block"`).

### D2. Electrical, Musical, & Hardware Validation Rules (`Fm9TopologyValidator`)
Extend `Fm9PlanValidator` so `RepairLoop` catches and auto-repairs broken layouts before human review:
1. **End-to-End Signal Continuity (`INPUT → OUTPUT` Reachability):** Reject (or require explicit confirmation for) any proposed layout where `OUTPUT 1` (or active output block) has no connected path from an `INPUT` block, or where placed blocks are orphaned with 0 incoming or 0 outgoing cables.
2. **Parallel Wet-Branch Phase / Dry-Doubling Guard (CRITICAL Musical Law):**
   - Whenever a time/ambient block (`DELAY`, `MULTITAP`, `PLEX`, `REVERB`, `PITCH`, `CHORUS`, `FLANGER`, `ROTARY`) is wired in **parallel** alongside a dry path that merges back together, leaving `Mix < 100%` or `Bypass Mode = Thru` causes **+6 dB dry-signal doubling** (and hollow comb filtering if bypassed!).
   - Decide whether the planner/auto-router **automatically injects** `Mix = 100%` (controlling blend via `Level` dB, e.g. `-12..-6 dB`) + `Bypass Mode = Mute FX In` (or `Mute Out`) on parallel wet blocks, or enforces it as a hard `RepairLoop` validation rule!
3. **Mono-Summing & Stereo Ordering Guard:** Warn or reject placing stereo width/ping-pong blocks (`ENHANCER`, stereo `DELAY`/`PLEX`/`REVERB`) *upstream* of a mono-summing `AMP` or `DRIVE` block unless intentionally requested (e.g., vintage pre-amp tape echo / shoegaze reverb-into-fuzz).
4. **Block Instance & FM9 DSP CPU Budget Guard:**
   - Enforce `BlockSpec.maxInstances()` from `Fm9UnifiedCatalog` (e.g., max `2` `AMP`s, `2` `CAB`s, `1` `PLEX`, `1` `MULTITAP`, `2` `REVERB`s).
   - Add an approximate per-block/per-quality **FM9 CPU % heuristic table** (FM9 mutes audio around `~80–82%` CPU; e.g., `AMP` ~14% each, `REVERB` Ultra-High ~14% / Economy ~7%, `PLEX` ~16%, `MULTITAP` ~10%, `PITCH` ~9%, `CAB` ~7%, `DRIVE` ~6%) so `Fm9TopologyValidator` rejects impossible 95%-CPU hallucinations during `RepairLoop`!

### D3. Minimal Topological Diff Engine & Glitch-Safe Execution (`Fm9TopologyDiffEngine`)
Wiping all 56 cells and rebuilding from empty on every topological edit is slow (`56 × 45 ms ≈ 2.5 s`), causes audible pops, and **wipes Channels B/C/D** of untouched blocks!
- Design a **minimal diff planner** (`diff(currentGrid, targetGrid)`):
  1. Keep blocks that remain at the same `(row, col)` untouched.
  2. For a block that **moves** from `cellA` to `cellB`: snapshot its full 4-channel `0x1F` `wire16` dump + active channel + bypass *before* deleting `cellA`, place it at `cellB`, and restore any clobbered state if needed (verify on hardware whether `01 32` delete+re-place preserves the block's edit-buffer memory across moves — likely yes because block state lives by `effectId` in the preset buffer, confirm in §3.3!).
  3. Order wire transmissions safely: (a) capture full pre-apply structural + 4-channel snapshot, (b) disconnect obsolete `01 35` cables, (c) `01 32` delete vacated/removed cells (`>= 40 ms` pacing), (d) `01 32` place newly added/moved blocks & shunts, (e) `01 35` connect new cables, (f) batch `0x52`/`0x09` subtype & parameter writes per block, (g) verify final topology via `0x01 0x2E` + `0x13` and parameter state via `0x1F`.

### D4. Full Structural + All-4-Channel `Undo` & `A/B` Snapshots (+ `StudioProfileManager` Integration)
Upgrade `Fm9RigApi.RawEditBufferSnapshot`:
- Must store:
  1. Full `4 × 14` (or `6 × 14` raw wire) `GridCell` array **including `inRowMask6` cables and `shunt` flags**,
  2. For every on-grid playable block: `bypassed`, `channelIndex`, `channelsSupported`, and **`rawAllChannelsWire16` (all 4 channels `A–D`, not just the active channel!)**,
  3. Active scene (`1..8`).
- `restoreSnapshot(snapshot)` runs `Fm9TopologyDiffEngine` back to the snapshotted grid/cable matrix and restores `wire16` diffs across any modified blocks — making **even complete scratch-rig rewrites 100% 1-click reversible** via `Undo` and `A/B`!
- Also decide how `StudioProfileManager` (`⌘S` / `⌘O` song session profiles) should optionally persist/recall a serialized JSON FM9 volatile rig layout + tone snapshot alongside the Real Loops track and MRT3 Prompt Ladder (still strictly volatile edit-buffer apply, zero `0x01 0x26` flash writes!).

### D5. Cockpit UI Architecture & Visual Diff UX (`1400 × 840`, 2× HiDPI FlatDarkLaf)
`PerformanceCockpitPanel` at `1400 × 840` has three dense columns (`HarmonicHeroPanel` + `Chords | Fretboard` on left, `MrtConsolePanel` + `LFO` in center, `368 px` `Fm9ToneDrawer` on right). 14 columns inside `368 px` leaves only `~22 px/col` — too narrow for readable block labels and parallel cables.
- **Evaluate UI Surface Layout:**
  - **Recommended Dual-Surface Architecture:**
    1. **New Top-Level `FM9 Rig` Tab** (5th tab alongside `Performance | Prompt Roulette | Real Loops | Jam Deck`, hotkey e.g. `⌘5` or `⌘G`):
       - **Top (`~42%` height):** Full-width interactive **`4 × 14` Routing Grid Canvas** (`~980–1360 px` wide → generous `68–92 px` per cell!) rendering rounded color-coded block tiles by category (Input/Output slate, Dynamics/Filter cyan, Drive/Amp amber/coral, Cab bronze, Modulation purple, Delay/Plex/Reverb teal/blue), shunt pass-through nodes, anti-aliased orthogonal/cubic split & merge cables, active Channel `A–D` pill, bypass dimming/strike badge, and active subtype subtitle (`AC-20 12AX7`, `Quad Diffusor`).
       - **Visual Proposed Topology Diff Mode:** Whenever a pending `Fm9PlanProposal` includes topology changes, overlay ghosted diff badges & dashed cables directly on the `4 × 14` canvas (`+ NEW` emerald glow, `− REMOVE` coral dashed outline, `⇄ MOVED` amber arrow, `✎ N params` badge) with a `Live Grid | Proposed Grid | Diff Overlay` segmented toggle!
       - **Bottom-Left (`~58%` height, left split):** **Selected Block Inspector** — clicking any block tile (live or proposed) displays its subtype selector, channel `A–D` tabs, grouped parameter cards/table with live formatted values, modifier badges (`[MOD: Pedal 1]`), and `blockdocs` `<functional>` / `<interdependencies>` tooltip or side note.
       - **Bottom-Right (`~58%` height, right split):** Shared/synced **FM9 Tone & Rig Architect Chat + Plan Review** panel (backed by the *same* `Fm9ToneController` / session state as `Fm9ToneDrawer` on `Performance`, so conversations and pending proposals stay 100% in sync across tabs!).
    2. **Compact Mini-Chain / Diff Link inside `Performance` → `Fm9ToneDrawer`:**
       - Add a compact horizontal **Signal-Chain Breadcrumb / Mini-Map** (`In1 → Comp → Drive → Amp → Cab ─┬─ Dly ─┬─ Out1` / `└─ Plex ┘`) in `Fm9ToneDrawer` plus a 1-click **`Open in FM9 Grid ↗`** button whenever a plan mutates grid topology.
  - *(Alternative to weigh in `/plan`: Also evaluate whether a compact read-only `FM9 Grid` 3rd sub-tab inside `Performance` → `LowerStageDeckPanel` (`Chords | Fretboard | FM9 Grid`) is desirable or redundant alongside the dedicated `FM9 Rig` workbench tab.)*

### D6. Scope of Direct Mouse Editing on the `4 × 14` Grid Canvas (v1 vs. v2)
Lock a clear boundary so UI scope stays tight and testable:
- **Tier 1 (Essential v1):** Click tile to select/inspect parameters; 1-click **Bypass** toggle (`Space` or badge click) and **Channel `A–D`** click; `Scene 1–8`, `Sync BPM`, `Undo`, `A/B`; preset template quick-starters / LLM prompt chips (*"Clean Ambient Rig"*, *"Dual-Amp Stereo Split"*, *"Insert Parallel Shimmer"*).
- **Tier 2 (Decide in `/plan`):** Right-click cell context menu (*Place Block…*, *Insert Shunt*, *Delete & Bridge*, *Delete Cell*, *Toggle Cable to Next Column*) and/or quick inline continuous/enum editing in the Selected Block Inspector. Decide whether direct cell/inspector edits apply immediately to the volatile edit buffer (arming `Undo` on first edit) or stage into the pending diff queue.

### D7. Multi-Channel (`A–D`) & Multi-Scene (`1–8`) Layout Authoring in `Whole Rig` Mode
When an user asks the LLM to *"Create a 4-scene Goose rig from scratch (Scene 1 Clean Funk, Scene 2 Driven Groove, Scene 3 Dotted-Eighth Build, Scene 4 Octave/Plex Peak)"*:
- Currently, `0x52`/`0x09` writes apply to a block's **currently active channel**, and `0x0A`/`0x0B` toggle bypass/channel in the **currently active scene**.
- Decide in `/plan` whether v1 topology creation:
  - **(Option 1 — Focused v1):** Builds the multi-block `4 × 14` signal grid and dials in the active scene (plus optional multi-channel `A–D` voicing via `set_channel("B") → set_type/set_param → set_channel("A")`), OR
  - **(Option 2 — Multi-Scene Sequence):** Also supports explicit per-scene orchestration (`set_scene(2) → set_channel/set_bypass → ... → set_scene(1)`), noting that without `0x01 0x26` (`STORE`), verify on live FW 13.00 whether switching scenes via `0x0C` in the volatile edit buffer preserves unsaved scene-level bypass/channel edits or reverts to stored scene maps (`Scene Revert` global setting on FM9!). **Flag `Scene Revert` behavior as an explicit Register A check before promising multi-scene volatile authoring!**

---

## 5. Prompt Context Formatting for 2D Grid Awareness (`Fm9ContextBuilder`)

Update `Fm9ContextBuilder` so the LLM sees the exact current 2D routing topology in compact ASCII + adjacency form (~300 tokens):
```text
=== LIVE FM9 4x14 ROUTING GRID ===
Col:  01      02      03      04      05      06      07      08      09      10      11      12      13      14
R1:   .       .       .       .       .       .       .       .       .       .       .       .       .       .
R2:   .       .       .       .       .       .       .       .      /──[PLEX 1*]────[shunt]──\       .       .
R3: [IN 1]─>[COMP1]─>[WAH1*]─>[DRV1]─>[AMP1]─>[CAB1]─>[GEQ1]─>[shunt]─┴─>[DLY 1]─────>[REV 1]──┴─>[shunt]─>[OUT 1]
R4:   .       .       .       .       .       .       .       .       .       .       .       .       .       .
(* = BYPASSED)
Signal Edges: IN1(R3:C1)->COMP1(R3:C2)->...->shunt(R3:C8) splits to {PLEX1(R2:C9), DLY1(R3:C9)}; merges at REV1(R3:C11) & OUT1(R3:C13)
Placed Instances: AMP(1/2), CAB(1/2), COMP(1/2), DRIVE(1/3), DELAY(1/2), REVERB(1/2), PLEX(1/1), WAH(1/2), GEQ(1/2)
Estimated FM9 DSP Load: ~54% (Safe ceiling: <= 80%)
```

---

## 6. Suggested Implementation Milestones & Verification Gates for the Plan

Structure the upcoming implementation plan into small, offline-verifiable milestones following `practice-studio` gates:

1. **Milestone 1 — 32-Bit `0x01 0x2E` Wire Codec, Stateful `6×14` `SimFm9MidiTransport`, & Live 5-Min Register A Probe:**
   - Upgrade `Fm9SysexProtocol.parseGridRead` & `encodeSyntheticGridReply` to full 32-bit cell records (`hi16` `effectId` + `0x0400` shunt flag + `0x003F` 6-bit `inRowMask`), verified against captured real FM9 bytes (`status-20260808-191328.log` column 10 `0x0000_0404` shunt + `0x0004` cable test!).
   - Upgrade `SimFm9MidiTransport` to simulate `01 30` + `01 32` (place & `0` delete), shunt placement, and `01 35` (`connect` / `disconnect` updating `inRowMask6`).
   - Run the 3 non-destructive live FW 13.00 micro-probes (§3.3) with `FM9-Edit` and browser WebUSB closed.
2. **Milestone 2 — `Fm9TopologyDiffEngine` & Full Structural + 4-Channel `Undo` / `A/B`:**
   - Implement minimal grid+cable diff execution in `Fm9DeviceClient` (`>= 40 ms` cell pacing + `01 2E` & `0x13` readback verification) and upgrade `RawEditBufferSnapshot` to restore deleted/moved blocks, all 4 channels `A–D` `wire16` buffers, and all cables bit-for-bit.
3. **Milestone 3 — Declarative Topology Schema, `Fm9GridLayoutSolver`, & `Fm9TopologyValidator` (`RepairLoop`):**
   - Enrich `Fm9UnifiedCatalog` (stereo/mono, parallel `Kill Dry` metadata, CPU weights), add declarative + surgical topology actions to `Fm9PlanCodec`, implement `Fm9GridLayoutSolver` (DAG → `4×14` cells + auto-shunts + `01 35` cables + parallel wet-only enforcement), and test multi-turn `RepairLoop` recovery on invalid/over-budget/disconnected graphs.
4. **Milestone 4 — 2× HiDPI `FM9 Rig` Grid Canvas, Visual Diff Overlay, Block Inspector, & `Fm9ToneDrawer` Mini-Chain:**
   - Build custom Swing `Graphics2D` `Fm9GridCanvas` (`4 × 14` tiles, split/merge cables, live vs ghosted diff overlay), `Fm9BlockInspectorPanel`, synced Tone/Layout Chat panel, and `--screenshot` CLI support (`--tab fm9rig` / `--fm9-diff`).
5. **Milestone 5 — End-to-End Reactor Tests, Live FM9 FW 13.00 Topology Build + Structural `Undo` Gate, & HiDPI Visual Audit:**
   - Full `mvn -f /Users/farles/git/practice-studio/pom.xml test` green, live USB hardware test constructing a parallel-branch layout in the FM9 volatile edit buffer and restoring the original preset bit-for-bit via `Undo`, plus 2× HiDPI `--screenshot` inspection.

---

## 7. Non-Negotiable Guardrails
- **Volatile Edit Buffer Only:** `Fm9WireGuard` MUST continue to hard-refuse `0x01 0x26` (`STORE` to flash), `0x19` (user-cab read — wedges USB-MIDI on FW 12/13), and `GLOBAL` (`effectId = 1`) writes.
- **Human-in-Command Gate:** No LLM-generated grid layout or parameter mutation touches the FM9 until the user reviews the visual/textual diff and clicks **`✓ Confirm & Send`** (`⌘Enter`).
- **Zero External Drift:** Keep `/Users/farles/git/javabot` strictly read-only, maintain `0` `ToneCommand` references across `practice-studio`, and ensure every new feature is 100% deterministic and offline-testable against `SimFm9MidiTransport`.
