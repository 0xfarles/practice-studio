# Review Handoff — FM9 `6×14` Routing Grid View & LLM Layout Synthesis (`studio-fm9` Phase 2)

**Repo:** `/Users/farles/git/practice-studio`  
**Base commit:** `62a9658`  
**Spec & Plan:** `docs/fm9-grid-view-and-layout-preplan-handoff.md` (Decisions D1–D7 resolved; critical `6 × 14` hardware correction applied)  
**Recommended Fable Review Effort:** **`max`** — spans 4 tightly coupled layers (bit-exact 32-bit FM9 SysEx protocol & hardware pacing, graph-theoretic multi-row layout solver + parallel wet-only DSP validation, glitch-safe stateful topology diff execution + lossless 4-channel `Undo`, and a shared Swing workbench controller + 2× HiDPI canvas + profile persistence) where subtle wire, graph, or threading bugs carry real hardware impact.  
**Verification:** Full 5-module Maven reactor passes (**142 tests, 0 failures, 0 errors, 0 skipped**: `studio-events` 11, `studio-roulette` 10, `studio-harmonic` 54, `studio-fm9` 23, `studio-app` 44) + 3 visually inspected 2× HiDPI screenshots (`--tab fm9rig`, `--tab fm9rig --fm9-diff`, `--fm9-drawer`). Zero references to `ToneCommand` or `javabot-fractal` in `src/` or `pom.xml`. Live FM9 USB was unplugged during this run (`Fm9LiveHardwareAudit --diag` confirmed CoreMIDI FFM enumeration succeeded with only `FluidSynth` present).

---

## 1. Executive Summary

Implemented `studio-fm9` Phase 2 as a full **`6 × 14` (`84`-cell)** routing grid workbench, minimal SysEx topology diff engine, and multi-row parallel/series LLM layout synthesizer integrated into Practice Studio v2.

### Critical Hardware Correction (vs. Pre-Plan Title)
Empirical verification against real FM9 Firmware 13.00 SysEx capture `status-20260808-191328.log` (and read-only cross-checks against `javabot-fractal` `FractalGridKeys.ROWS = 6`) confirmed that the Fractal FM9 routing matrix is **`6 × 14` (`84` cells, `row == wireRow ∈ 0..5`, spine = Row 3 / index `2`)**, NOT `4 × 14`. All grid codecs, models, solvers, validators, simulators, and UI components are built natively for `6 × 14`.

### Core Invariants Preserved
- **Volatile Edit Buffer Only (`Fm9WireGuard`):** Structurally refuses `0x01 0x26` (`STORE`), `0x19` (user-cab read), and `GLOBAL` (`effectId = 1`) writes.
- **Human-in-Command Gate (D6):** LLM tone & topology plans NEVER auto-apply — they stage in `DIFF_OVERLAY` with an explicit dashed provenance frame (`DIFF OVERLAY — REVIEW BEFORE ✓ CONFIRM & SEND`) until `✓ Confirm & Send` (`⌘Enter`). Direct manual clicks (bypass, channel `A–D`, right-click place/delete/cable, inline inspector) apply immediately to volatile RAM after auto-arming full `6 × 14` + 4-channel `Undo`.
- **Zero Swing/AWT in `studio-events`:** Enforced by `StudioEventsHasNoSwingTest` (`Fm9RigProfileSnapshot` is pure Java/Jackson).
- **Opt-In Profile Restore (D4):** `StudioProfileSnapshot` adds nullable `Fm9RigProfileSnapshot fm9Rig` (captured on named `⌘S` Save, omitted during frequent chord-pin autosaves, and restored on `⌘O` Load **only** when the user explicitly checks the unchecked-by-default FM9 checkbox).
- **No Upstream Contamination:** Zero `ToneCommand` or `javabot-fractal` code or Maven dependencies imported; `/Users/farles/git/javabot` remains untouched.

---

## 2. File Inventory (by Module)

### `studio-events` (Pure Java — Zero Swing/AWT)
- **Added** `src/main/java/com/studio/events/Fm9RigProfileSnapshot.java` — `@JsonIgnoreProperties(ignoreUnknown = true)` record bundling `presetNumber`, `presetName`, `activeScene`, `tempoBpm`, `occupiedCells` (`SavedGridCell`), and all-4-channel `blocks` (`SavedBlockState` with `allChannelsWire16`).

### `studio-fm9` (32-Bit SysEx Codec, Grid/Diff/Layout/Validation Engine, Shared Workbench UI)
- **Modified** `src/main/java/com/studio/fm9/sysex/Fm9SysexProtocol.java` — upgraded `parseGridRead` / `encodeSyntheticGridReply` to full 32-bit cell law (`hi16` = full 16-bit `effectId` supporting `Plex 1 = 178`, `0x0400` shunt bit, `0x003F` 6-bit incoming cable mask across `6 × 14` bytes `367..751`); added `CableCommand`, `parseGridCableCommand`, `SHUNT_EFFECT_ID_BASE = 1024..1151`, `isShuntEffectId`.
- **Modified** `src/main/java/com/studio/fm9/sysex/Fm9MidiTransport.java` & `CoreMidiFm9Transport.java` — added `topologyCellPaceMillis()` (`45 ms` live, `0 ms` sim) and `postTopologySettleMillis()` (`220 ms` live, `0 ms` sim).
- **Modified** `src/main/java/com/studio/fm9/sysex/SimFm9MidiTransport.java` — full stateful `6 × 14` cell/shunt/cable matrix (`0x01 0x32`, `0x01 0x35`, `0x01 0x2E`), `requireDistinctShuntIds` hardware-quirk toggle, `sceneRevertEnabled` simulation, explicit Preset 017 cables on `wireRow = 2`.
- **Added** `src/main/java/com/studio/fm9/grid/Fm9GridModel.java` — immutable `6 × 14` graph (`GridCoord`, `CellState`, `CableEdge`, `Builder`, `toRawWireCells()`, `toAsciiDiagram()`, `fromSnapshot()`).
- **Added** `src/main/java/com/studio/fm9/grid/Fm9TopologyDiffEngine.java` — minimal structural diff (`BlockDiff`, `ShuntDiff`, `WireCableOp`, `Fm9GridDiff`) with `disconnects -> clears (breaking swap cycles) -> places -> connects` ordering. Shunt IDs (`1024..1151`) are chosen at apply time by `Fm9DeviceClient.placeShuntCellLocked`; there is no separate allocator class.
- **Added** `src/main/java/com/studio/fm9/grid/Fm9GridLayoutSolver.java` — deterministic `6 × 14` solver supporting coordinate-free `stages/lanes` + `main_chain/parallel_branches` alias + `extra_outputs` + `extra_inputs` (`FBSEND -> FBRETURN` row-wrap), auto-shunt padding of ragged parallel lanes, and surgical ops (`insert_block`, `remove_block`, `move_block`, `add_parallel_branch`).
- **Modified** `src/main/java/com/studio/fm9/Fm9RigApi.java` — updated `FM9_GRID_ROWS = 6`, added `inRowMask` on `GridCell`, `allChannelsWire16` on `RawBlockBuffer`, `rawWireGrid` on `RawEditBufferSnapshot`, `TopologyApplyResult`, and `applyTargetGrid` / `placeBlockAt` / `placeShuntAt` / `deleteCell` / `setCable`.
- **Modified** `src/main/java/com/studio/fm9/sysex/Fm9DeviceClient.java` — 5-phase glitch-safe `applyTargetGrid` (disconnects -> clears -> places w/ self-adapting `placeShuntCellLocked` -> connects -> settle + verify + 1 bounded retry -> restores moved-block 4-channel state if reset), lossless `6 × 14` + all-4-channel `captureSnapshot` / `restoreSnapshot`, `addBlock` delegated to `Fm9GridLayoutSolver`.
- **Modified** `src/main/java/com/studio/fm9/cli/Fm9LiveHardwareAudit.java` — 6×14 ASCII grid printer + non-destructive `--probe-topology` and volatile `--verify-topology` flags.
- **Added** `src/main/resources/com/studio/fm9/catalog/fm9_block_routing_metadata.json` — categories (`IO`, `DYNAMICS`, `FILTER_EQ`, `DRIVE_AMP`, `CAB`, `MODULATION`, `TIME_AMBIENT`, `UTILITY`), mono/stereo `IoBehavior`, parallel-wet PIDs (`mix`, `level`, `bypassMode`, `parallelBypass`, `killDry`), and 3-core FM9 DSP weights (`baseOverheadPct = 14`, `warning = 72%`, `ceiling = 80%`).
- **Modified** `src/main/java/com/studio/fm9/catalog/Fm9UnifiedCatalog.java` — exposes `BlockCategory`, `IoBehavior`, `BlockRoutingProfile`, and `estimateDspLoadPct(...)`.
- **Added** `src/main/java/com/studio/fm9/planner/Fm9TopologyValidator.java` — total-collector electrical, parallel-wet, stereo-ordering, and FM9 DSP budget validator.
- **Modified** `src/main/java/com/studio/fm9/planner/Fm9PlanCodec.java`, `Fm9PlanValidator.java`, `Fm9ContextBuilder.java`, `fm9_rig_cohesion_rules.md` — full topology & surgical action codec (tolerating `split_from`/`split_after` aliases), sequential grid simulation, multi-channel `A–D` subtype tracking, parallel wet-only guard + auto-injection, `6 × 14` ASCII grid & CPU% context injection, and `Scene Revert = OFF` warning on multi-scene plans (D7).
- **Modified** `src/main/java/com/studio/fm9/Fm9Models.java`, `Fm9ToneService.java`, `NativeFm9ToneEngine.java`, `FakeFm9ToneService.java` — carries `targetGrid`, `gridDiff`, `estimatedCpuPct` on `Fm9PlanProposal`; executes unified `applyTargetGrid` up-front in `applyPlan`; exposes `fetchFullSnapshot()`, `directRigApi()`, `catalog()`.
- **Added** `src/main/java/com/studio/fm9/ui/Fm9WorkbenchController.java` — single shared worker/poller controller synchronizing Tab 1 `Fm9ToneDrawer` and Tab 5 `Fm9RigTabPanel`, handling direct D6 edits (auto-arming `Undo`) and D4 profile snapshot capture/restore.
- **Added** `src/main/java/com/studio/fm9/ui/Fm9GridCanvas.java` — 2× HiDPI FlatDarkLaf `6 × 14` vector canvas with gutter-routed Bezier split/merge cables, explicit dashed provenance banner, `occludedRemovals()` banner callout, hidden-tab repaint gating, right-click context menu, and pure headless `faceOf(row, col)`.
- **Added** `src/main/java/com/studio/fm9/ui/Fm9BlockInspectorPanel.java` — selected-block inspector (subtype combo, `A–D` channels, bypass toggle, live vs. proposed parameter table with explicit header mounting, modifier column, inline value/enum editor, blockdocs `<functional>` / `<interdependencies>`).
- **Added** `src/main/java/com/studio/fm9/ui/Fm9ToneChatPanel.java` — quick prompt chips, `CardLayout` switching cleanly between chat transcript and full-height amber Review Card, synced `Whole Rig` & `+ Track Key & BPM` toggles.
- **Added** `src/main/java/com/studio/fm9/ui/Fm9MiniChainBar.java` — compact `38 px` multi-row chain mini-map + `Grid ↗` / `Diff ↗` jump button.
- **Added** `src/main/java/com/studio/fm9/ui/Fm9RigTabPanel.java` — top-level 5th tab (`FM9 Rig`, `⌘5`) with live CPU% pill, Scene `1–8`, `Live Grid | Proposed | Diff Overlay` toggle (auto-switching to Diff on proposal arrival & back to Live on confirm/discard), `Sync BPM`, `Undo`, `A/B`.
- **Refactored** `src/main/java/com/studio/fm9/Fm9ToneDrawer.java` — delegates 100% to `Fm9WorkbenchController` + mounts `Fm9MiniChainBar`, preserving legacy 5-arg standalone constructor compatibility.
- **Added / Extended Tests:**
  - `Fm9SysexProtocolTest.java` (755-byte real FM9 golden capture `status-20260808-191328.log` decoding all 84 cells, `Plex 1 = 178`, shunts, and cable masks + round-trip)
  - `Fm9TopologyDiffAndUndoSimTest.java` (minimal diff, swap cycles, distinct shunt IDs, 4-channel + `6 × 14` lossless `Undo`/`A/B`)
  - `Fm9GridLayoutSolverTest.java` (serial, ragged parallel shunt-padding, multi-row parallel, `extra_outputs`, `FBSEND -> FBRETURN` row-wrap, surgical insert/remove/move/parallel)
  - `Fm9TopologyValidatorAndRepairTest.java` (parallel wet `Mix = 25%` / `THRU` rejection & `RepairLoop` turn-2 repair, omitted wet auto-injection, **dry-spine `Delay 1`/`Reverb 1` preservation alongside off-spine parallel row**, `ENHANCER` pre-amp block, `> 80%` DSP overload block, multi-channel `A–D` subtype tracking)
  - `Fm9GridUiTest.java` (headless `faceOf(row, col)` across `LIVE`/`PROPOSED`/`DIFF_OVERLAY`, Drawer ↔ Tab 5 sync, confirm + `Undo`, D6 manual edit auto-arming `Undo`)

### `studio-app` (Tab 5 Mounting, Profile Integration, Demo LLM & Screenshots)
- **Modified** `src/main/java/com/studio/app/profile/StudioProfileSnapshot.java`, `StudioProfileStore.java`, `StudioProfileManager.java`, `StudioProfileDialog.java` — 10th nullable `Fm9RigProfileSnapshot fm9Rig` field (preserving 8-arg & 9-arg ctors), `setFm9ProfileHooks(...)`, chord-pin autosaves omit `fm9Rig`, `⌘O` Load Profile adds unchecked-by-default FM9 opt-in checkbox.
- **Modified** `src/main/java/com/studio/app/StudioFrame.java`, `StudioMenuBar.java`, `StudioApp.java` — mounts 5th `FM9 Rig` tab (`⌘5`), wires one shared `Fm9WorkbenchController` across `Fm9ToneDrawer` and `Fm9RigTabPanel`, hooks `profileManager`, adds `--tab fm9rig` and `--fm9-diff` CLI screenshot flags.
- **Modified** `src/main/java/com/studio/app/DemoJamArchitectLlm.java` — adds `demoFm9TopologyPlanJson()` for parallel/layout prompts while preserving existing `demoFm9PlanJson()`.
- **Extended** `src/test/java/com/studio/app/StudioAppSmokeTest.java` — verifies shared controller across Tab 1 drawer & Tab 5 `FM9 Rig`, named profile `fm9Rig` capture, default-load non-interference, and opt-in volatile FM9 restore arming `Undo`.
- **Updated** `README.md`, `docs/images/fm9_rig_grid_diff.png`, `docs/images/cockpit_fm9_tone.png`.

---

## 3. Architectural Details & Design Decisions Worth Reviewing

### 3.1 32-Bit `0x01 0x2E` Wire Law (`Fm9SysexProtocol`)
- Empirically verified on the 755-byte real FM9 capture `status-20260808-191328.log`:
  `baseBit = -2580 - 192 * col - 32 * row`; for `k = 0..31`, `streamBit = baseBit - 16 + k`, `byteIdx = Math.floorDiv(-streamBit + 6, 7)`, `bitInByte = streamBit + 7 * byteIdx`.
- `hi16 = (w32 >>> 16) & 0xFFFF` yields full 16-bit `effectId` (solving the Phase 1 7-bit truncation on `Plex 1 = 178`), `(w32 & 0x0400) != 0` when `hi16 == 0` identifies a SHUNT, and `w32 & 0x3F` is the 6-bit incoming-row cable mask from `col - 1`. All 84 cells map bijectively to `byteIdx ∈ [367..751]`.

### 3.2 Dry-Spine Preservation in `Fm9TopologyValidator.detectParallelWetBlocks`
- Caught during visual screenshot audit: when Row 3 (`SPINE_ROW`) carries serial `Cab 1 -> Delay 1 -> Reverb 1 -> Output 1` and Row 2 branches off in parallel with `MultiTap 1 -> Plex 1 -> Output 1`, graph-theoretically *both* rows are parallel between `Cab 1` and `Output 1`. Forcing Row 3's `Delay 1`/`Reverb 1` to `Mix = 100%` would mute 100% of the player's dry guitar!
- Resolved with a sharp graph rule: a `parallelWetCapable` block `target` is forced wet-only iff an upstream split ancestor `anc` (`outDegree >= 2`) has either **(a)** an alternate **pure-dry path** (crossing zero wet-capable blocks, e.g., a shunt bypass) to a shared `OUTPUT`, **or (b)** `target.row() != anc.row()` (meaning `target` branched onto an off-spine parallel row while `anc.row()` continues the main dry spine).

### 3.3 Glitch-Safe Topology Diff & Self-Adapting Shunt ID Selection
- `Fm9TopologyDiffEngine.diff` emits operations in strict order: `disconnects` (eliminating transient audio paths) → `clears` (vacating deleted/moved source cells and breaking swap cycles so no two instances collide on `0x01 0x32`) → `places` (blocks + shunts) → `connects`.
- Because FM9 firmware's exact shunt-ID reuse policy (`1024` repeated vs distinct `1024..1151`) has not yet been live-probed on this unit, `Fm9DeviceClient.placeShuntCellLocked` probes `0x01 0x32` reply status (`flag == 0x00`) and automatically falls back from `1024` to the next IDs in `1024..1151` if hardware rejects reuse.

### 3.4 Shared Controller & EDT Discipline (`Fm9WorkbenchController`)
- Single-thread `worker` + `poller` serves both `Fm9ToneDrawer` and `Fm9RigTabPanel`; all state mutations happen on EDT (`onEdt`), and both views invoke `syncFromController()` synchronously if already on EDT to prevent stale frame ticks.
- `Fm9ToneDrawer.close()` only shuts down `controller` when constructed via the legacy standalone 5-arg constructor (`ownsController == true`), never when sharing `StudioApp`'s controller.

---

## 4. Specific Items for Fable to Scrutinize

1. **SysEx Protocol & Hardware Edge Cases (`Fm9SysexProtocol`, `Fm9DeviceClient`, `SimFm9MidiTransport`):**
   - Double-check `buildGridCable` / `parseGridCableCommand` (`0x01 0x35`) nibble/row encoding against Fractal's wire convention (especially `srcRow`/`dstRow` 0..5 ordering, column indexing, and disconnect flag `0x02` vs connect `0x01`).
   - Verify `Fm9DeviceClient.applyTargetGrid` when a block is **moved** to a different cell: does `0x01 0x32` clear + place preserve or reset its 4-channel parameter buffer on real FM9 hardware, and does `applyTargetGrid`'s post-topology restoration of moved blocks' `allChannelsWire16` cover active channel + bypass + channels A–D cleanly without leaving the active channel shifted?
   - Check `Fm9DeviceClient.restoreSnapshot`: if the live grid has a different block set than the snapshot (e.g., undoing an `add_block` / `remove_block` / `set_topology`), verify the topology restore completes and settles **before** `0x01 0x0E` raw block buffer writes run, and verify `captureSnapshot` captures all 4 channels cleanly without leaving any block on the wrong channel afterward.
   - Audit `Fm9WireGuard` to confirm zero paths can emit `0x01 0x26`, `0x19`, or `effectId == 1` writes during topology diffing, manual grid clicks, or profile restore.
2. **Graph Solver & Validator Corner Cases (`Fm9GridLayoutSolver`, `Fm9TopologyValidator`, `Fm9PlanValidator`):**
   - Scrutinize `detectParallelWetBlocks` + `hasPureDryPath`: test mentally against tricky topologies (e.g., 2 parallel wet rows where NEITHER row is `anc.row()`, nested parallel splits inside a parallel branch, dual-amp `AMP 1` / `AMP 2` parallel lanes followed by a shared `CAB 1`, and `FBSEND 1 -> FBRETURN 1` row-wraps where a split happens after `FBRETURN 1`).
   - Check `Fm9GridLayoutSolver.applyInsertBlock` / `applyMoveBlock` / `applyRemoveBlock` when the target row has no free shunts (shifting right vs rejecting) and verify cables to/from adjacent rows (existing parallel splits!) are never severed or silently duplicated during a serial insert/remove.
   - Check `Fm9PlanValidator` action ordering when `set_topology` or `add_parallel_branch` is followed by `set_channel` + `set_type` + `set_param`: ensure auto-injected parallel wet params (`Mix=100%`, `MUTE FX IN`, `-9 dB`) target the right block/channel and don't clobber an explicit `set_param` placed later in the action list.
   - Check `Fm9PlanValidator` vs `NativeFm9ToneEngine.applyPlan` when a plan has BOTH topology changes AND `set_bypass`/`set_param`/`set_channel`: `applyPlan` runs `applyTargetGrid` up-front before parameter actions — confirm whether a block that was newly placed or moved starts engaged/bypassed as expected if the plan didn't include `set_bypass`.
3. **Concurrency, Lifecycle & Profile Edge Cases (`Fm9WorkbenchController`, `Fm9GridCanvas`, `StudioProfileManager`):**
   - Check race conditions if background `poller` (`2500 ms`) ticks while `applyPlan`, `undoAsync`, `applyProfileSnapshotAsync`, or a direct D6 click is mid-flight on `worker` (`poller` calls `pollStateInBackground()` directly on the `poller` thread while mutations run on `worker` — `Fm9DeviceClient` synchronizes transport calls, **but** check whether an older `poller` snapshot captured *before* a mutation could arrive on EDT *after* the mutation's refresh and briefly overwrite `liveGrid` / `selectedCoord`!).
   - Check `Fm9WorkbenchController.captureCachedProfileSnapshot()` thread safety: `StudioProfileManager` invokes it on EDT (`saveNamedProfile`), reading `this.fullSnapshot` (written on EDT) — confirm no off-EDT callers can read a torn state.
   - Check `Fm9GridCanvas.faceOf(row, col)` performance: it is called inside `paintComponent` for all 84 cells, and currently rebuilds `indexLiveBlocks` / `countParamChangesByEffectId` maps per cell (84× per paint!). Worth hoisting per-paint lookup maps (or caching per proposal/snapshot) if Fable wants tighter paint latency.
   - Check `Fm9BlockInspectorPanel`: verify `editSpinner` / `editEnumCombo` commit behavior and whether `changedOnlyCheck` + `activeOnlyCheck` interact cleanly when inspecting a `+NEW` proposed block whose `live == null`.

---

## 5. Verification Commands

Run full 5-module reactor test suite:
```sh
mvn -f /Users/farles/git/practice-studio/pom.xml test
```

Render all three 2× HiDPI showcase screenshots (offline simulator):
```sh
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all --tab fm9rig --screenshot /tmp/fm9_rig_live.png"
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all --tab fm9rig --fm9-diff --screenshot /tmp/fm9_rig_diff.png"
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all --fm9-drawer --screenshot /tmp/perf_fm9_minichain.png"
```

When physical FM9 hardware is connected via USB (with `FM9-Edit` closed):
```sh
# 0. Read-only: read the whole rig 20 times and report read time and any lost reply. Run this first,
#    idle and again with tap tempo flashing; continue only when it prints "RESULT: clean".
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.mainClass=com.studio.fm9.cli.Fm9LiveHardwareAudit -Dstudio.args="--probe-reads"

# 1. Read-only live 6x14 grid & cable probe
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.mainClass=com.studio.fm9.cli.Fm9LiveHardwareAudit -Dstudio.args="--probe-topology"

# 2. Volatile edit-buffer round-trip verification (shunt + block + cable + lossless Undo; never sends 0x01 0x26 STORE)
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.mainClass=com.studio.fm9.cli.Fm9LiveHardwareAudit -Dstudio.args="--verify-topology"
```

---

## 6. Review Outcome (2026-12-31)

The review found two defects that broke the safety guarantees above and eight that gave wrong or unsafe results in normal use. All ten are fixed in the working tree and covered by regression tests built from the cases that showed each defect. Sections 1 to 4 describe the code as it was handed over; where they differ from this section, this section is current.

**What changed**

| Area | Before | Now |
|---|---|---|
| Grid read (`Fm9DeviceClient`, `CoreMidiFm9Transport`) | A missed `0x01 0x2E` reply read as an empty grid: the next edit wiped the rig, and Undo, A/B and profiles saved the empty grid. | A rig read is all or nothing. Requests are retried, an unread grid is reported as unreadable, every writer stops, and nothing is armed or saved from it. Only a frame that answers the request can shorten the reply wait. |
| Confirm (`NativeFm9ToneEngine`, `Fm9WorkbenchController`) | The plan-time target grid was applied to whatever the rig had become. | A plan records the grid, preset and scene it was built on. Confirm is refused once any of them differ, and manual edits are disabled while a plan is staged. |
| Place and shunt handling | A missing ACK counted as success; a block was placed straight onto an occupied cell on the assumption that the unit replaces it; the shunt ID walk was unpaced and failed silently. | A missing ACK is checked against the grid, occupied cells are cleared first, the walk is paced and reports failure. |
| Wet-only guard (`Fm9TopologyValidator.decideWetOnly`) | Could force every lane wet, treated an amp lane as the dry reference, and rewrote blocks the plan never touched. | One dry carrier per split, amp and cab lanes are never forced wet, settings are filled in only for blocks the plan places, and a plan that leaves no dry path is refused. |
| `insert_block` / `move_block` | Landed on the first free shunt in a window, up to seven columns from the anchor. | Directly after or before the anchor, shifting the row when needed. An insert of a block that is already elsewhere on the grid is refused with `move_block` guidance. |
| Block tokens | `"DELAY 2"` without an `instance` field targeted DELAY 1. | Instance comes from the field, else the token, else 1. A disagreement is a blocking error. |
| `add_parallel_branch` | Dropped blocks it could not allocate and left a bare shunt lane. | Fails with the allocator's message. |
| Undo, A/B, profile restore | No preset guard, false success on empty reads, slot B re-captured after a failed restore, no firmware stamp on profiles. | Undo and A/B are refused across a preset change, and a failed swap is reported and keeps both slots. Profiles carry the firmware version, are checked before anything is written, and the transcript names the preset a saved rig is written onto. |
| Workbench threading | Polls ran beside worker operations, bundles could land out of order, `busy` could stick. | One device thread, polls are queued and coalesced, bundles are sequence-stamped, every task clears `busy` and reports its error. One rig read per poll. |
| Block inspector | The edit bar outlived a block change and wrote the prepared value to the newly selected block. | The edit bar is bound to one block and parameter and clears when either changes. Nothing can be applied to a proposed block or while a plan is staged. |
| Failed topology apply | Left a partly updated grid and reported it as a plain failure. | The grid is put back from the pre-apply snapshot, or the report says it may be partly updated and Undo stays armed. |
| Protocol (`Fm9SysexProtocol`, `Fm9WireGuard`) | Builders masked out-of-range cells; `parseGridRead` could rewrite an effect ID through a mod-128 guess. | Builders and the guard refuse cells and cables outside the grid; effect IDs are taken exactly as read. |
| Validation baseline | A fault that was already on the rig blocked every topology plan. | For surgical plans, a fault that was there before and is not made worse is a warning. |

**One existing assertion was changed on purpose.** `Fm9SysexProtocolTest` expected the mod-128 alias to turn effect ID 50 into 178. That guess could rewrite a real Graphic EQ 1 (ID 50) into Plex 1, so the test now expects IDs to be returned exactly as read.

**Verification:** `mvn -o clean test` over the full reactor passes with **239 tests, 0 failures, 0 errors, 0 skipped** (`studio-events` 11, `studio-roulette` 10, `studio-harmonic` 54, `studio-fm9` 120, `studio-app` 44). The three screenshot runs above still render.

**Still open**

- Nothing has run against a real FM9. The hardware assumptions in Section 4.1 are now handled defensively but remain unconfirmed: the shunt ID pool, the place ACK flag offset, whether placing onto an occupied cell replaces it, and whether delete and place keeps a moved block's channels and per-scene state.
- New blocks go live at default parameters before the plan's own writes reach them, and the wet-only settings are written last.
- Mix is tracked per block, not per channel, during plan validation.
- `Fm9WireGuard` is called by each transport rather than wrapped around them.
- The poller runs whether or not an FM9 view is visible.
- The catalog labels `REVERB_MIX` (pid 0) "Echo Mix"; whether pid 0 is the block Mix needs the unit.
