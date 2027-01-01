# Review Handoff — FM9 Live Musical Sync (`Sync Key`), Wave 1 Chord-Synced Engines, Zero-LLM FX Profiles (37 Built-Ins), `Swap FX`, & `Shunt / ← Back` Parking

**Repo:** `/Users/farles/git/practice-studio`  
**Commit Range:** `30298af..c2368a8` (`main` @ `c2368a8`, 6 commits: `436b77e`, `6b239b1`, `5e9c1de`, `89772f2`, `c4acc62`, `c2368a8`)  
**Specs & Research:**  
- `docs/fm9-musical-sync-and-tone-research.md` (FW 13.00 verified musical math, ordinal-0 / negative-feedback laws, and Section 8 Zero-LLM FX Profile & Three-Tier Switching architecture)  
- `docs/HANDOFF_FM9_README.md` + `studio-fm9/README.md`  
**Recommended Fable Review Effort:** **`xhigh`** — spans real-hardware FW 13.00 SysEx encoding (`0x01 0x52` vs. 1-based enums vs. signed `numeric_enum`s, live `0x01 0x37` CPU overload rollback, strict 1-SysEx-shunt fallback), concurrent off-EDT musical sync (`Fm9MusicalSyncConductor` alongside `Fm9WorkbenchController` worker/poller), 7 live key/chord-tracking DSP engines + safety-skip guards, a 3-tier zero-LLM FX routing/swapping engine with single-Undo preservation, and shared Swing UI across Tab 1 & Tab 5.  
**Verification:** Targeted multi-module reactor tests pass **100%** (**218 tests, 0 failures, 0 errors, 0 skipped**: `studio-events` 11/11, `studio-fm9` **162/162**, `studio-app` 45/45 via `mvn -o -Daether.syncContext.named.factory=noop test -pl studio-events,studio-fm9,studio-app`) + visually inspected 2× HiDPI screenshots (`--tab fm9rig --fm9-sync-fx`, `--fm9-drawer --fm9-sync-fx`). Real-hardware FM9 FW 13.00 testing uncovered and verified fixes for CPU LIMIT rollback, 1-based enum ordinals (`PITCH_TRACKMODE`, `PITCH_TEMPO`), signed `numeric_enum` writes (`PITCH_STEP1..16`), live-CPU validator authority (`SYNTH 1` / `ENHANCER 1`), and cable-preserving `Shunt` / `VOLPAN THRU` bridging on Preset 018 (`Shiver`).

---

## 1. Executive Summary

Built a complete **Live Musical Sync (`Sync Key` + Live Chords)** and **Zero-LLM Programmable FX Profile** subsystem for `studio-fm9` alongside `Fm9TempoSyncConductor` (`Sync BPM`):

1. **7 Live Key & Chord-Synced DSP Engines (`Fm9MusicalMath` + `Fm9MusicalSyncConductor`):**
   - **`PITCH`** (`Dual Diatonic`, `Quad Diatonic`, `Quad Diatonic Delay`, `Arpeggiator`, `Custom Shifter`): `PITCH_KEY` (`A=0..Ab=11`, `+3 mod 12` from `C=0`) & `PITCH_SCALE` (`0..15`), defaulting to **`Smart Chords`** (holds Song Key on diatonic chords; elevates borrowed `V7` of minor directly to `(songTonic, HARM. MINOR)`).
   - **`RESONATOR`** (`CHORDAL` + **Wave 1 `MANUAL`**): `CHORDAL` tracks `RESONATOR_FREQ` + `RESONATOR_CHORD` with dynamic `2×` negative-feedback polarity detection and `< 2.0`-beat rapid-chord guard; **`MANUAL`** tracks `RESONATOR_FREQ1..4` (`100..10000 Hz`, with clean +12 st octave-lift when positive feedback dips `< 100 Hz`) across **all 27 `ChordQualityKind`s** (`sus2`, `sus4`, `add9`, `maj9`, `m9`, `m11`, `minMaj7`, `m7b5`, `7sus4`, `13th`, etc.).
   - **`SYNTH`** (`ENV ONLY` / `OFF` voices only): tunes `SYNTH_FREQ1..3` to `Song Key (R+5+8)`, `Live Chords (R+5+8)`, or `Live Chords (Triad)` with non-destructive `SYNTH_SHIFT1..3` pre-compensation; always targets `SYNTH 1` (`eid=130`) merged upstream of `REVERB 1` for a smooth release tail.
   - **`MULTITAP` (Wave 1, 0% extra CPU on presets with `MultDly 1`):** auto-detects and live-syncs 3 4-tap engines (`Comb Filter Delay` → `COMBTIME1..4`, `Quad Tap Band Delay` / `Rhythmic Bands` → `FREQ1..4`, `Pealing Bells` → `RINGFREQ1..4`) while leaving standard Multitap delays (`A.H. Lead Long`, `1210`, `Circular Delays`, etc.) untouched.
   - **`FILTER` (`Feedback Comb` / `Feedforward Comb`), `RINGMOD` (`TRACK = OFF`, `RINGMOD_FINE`-compensated), and `PEQ` (`Chord Clarity & De-Mud` — Band 1 live `-3.5 dB` mud carve + Bands 2–5 upper-harmonic chime `330–1,800 Hz`, guarded by `all 5 bands Peaking && Q2..Q4 >= 3.5`):** grouped under an `AUX` sync row with strict safety guards so normal boosts, EQs, and tracked ring mods are never touched.
   - All live sync writes transmit through `sendLiveParamsFast(effectId, List<LiveParamWrite>)` — **preserving `Undo` and `A/B` 100%**, skipping modifier-driven PIDs, and pausing/coalescing whenever `controller.isBusy() || controller.isPlanStaged()`.

2. **37 Catalog-Verified Zero-LLM FX Profiles, `Swap FX` vs. `Stack`, Three-Tier Switching, & 4 Role Banks:**
   - `Fm9BuiltinFxProfiles`: **37 built-in read-only factory profiles** (9 core Sync Key showcases/variations + 7 Melodic Lead + 6 Rhythmic Triad Comping + 8 curated Multitap Delay Lead/Comping/Key-Synced + 5 Wave 1 low-CPU key-synced + 2 Headphone/Mix macros) + **4 Role Banks** (`Sync Key`, `Melodic Lead`, `Triad Comping`, `Multitap`).
   - `Fm9FxProfileStore` (`~/.practice-studio/fm9-fx-profiles/*.fx.json` + `banks/active-bank.bank.json`) + `Fm9FxProfileCapture` (`+ Save Block` zero-LLM live hardware capture stripping bypass, modifier-driven PIDs, and dynamic sync PIDs).
   - `Fm9FxProfileRouter` (**Three-Tier Switching**): Tier 0 (`⚡ Ch A–D`, ~6–15 ms, channel-fingerprint matched against `rawAllChannelsWire16()`, spillover-ordered engage-before-bypass, zero `0x1F` bulk reads), Tier 1 (`● Ready`, ~50–150 ms via `applyBlockDeltaFast`, auto-adapting series/parallel Mix, Level, BypassMode, and `DELAY_KILLDRY` `numeric_enum` / `MULTITAP_KILLDRY` `enum`), Tier 2 (`+ Install`, deterministic zero-LLM placement with anchored serial → unanchored post-shunt → parallel wet fallback & `preserveExistingUndo = true`).
   - **`Swap FX` (default ON) vs. `Stack` mode:** Clicking down Tab 5's profile list removes previously table-installed blocks before activating the next profile (zero CPU creep) while **never deleting blocks original to the preset** (only bypassing them). Uncheck `Swap FX` to stack multiple FX. Single **Undo** unwinds the session.
   - `Fm9PerformanceBankBuilder`: 1-click `Lite` / `Full` hardware Channel `A–D` pre-staging with live CPU pre-check (`<= 78%` safe ceiling).

3. **Real-Hardware FW 13.00 Hardening & `Shunt / ← Back` In-Memory Block Parking:**
   - **1-based enum law (`min = 1`):** `Fm9TaperLaws.enumMinWireOrdinal` / `enumOptionIndexToWire16` / `wire16ToEnumOptionIndex` fixes `PITCH_TRACKMODE [1..2]`, `PITCH_TEMPO [1..78]`, `DELAY_SVFTYPE [1..3]`, `*_QUANTIZE [1..32]`.
   - **Signed `numeric_enum` writes:** `PITCH_STEP1..16 [-24..24]`, `SYNTH_SHIFT1..3 [-24..24]` write via `0x01 0x52` normalized `[0..1]` with `0x01 0x09` fallback on straggler retry.
   - **Live `0x01 0x37` CPU Protection & Auto-Rollback:** `Fm9PlanValidator` & `Fm9FxProfileRouter` treat live hardware CPU (`+ addedDelta`) as authoritative (fixing false rejections when static catalog sums ran high), enforce `78%` safe add ceiling with subtype-aware `PITCH` weights (`15.5–18.5%`) + removable-block hints, and `NativeFm9ToneEngine.applyPlan` auto-rolls back if post-apply hardware CPU crosses `>= 81%` or stalls. `CoreMidiFm9Transport` resets consecutive timeout streaks with 2.5 s backoff.
   - **Cable-Preserving `Shunt` / `← Back` Block Parking:** `Fm9DeviceClient.replaceCellWithShunt` + `restoreParkedBlockAt` + `Fm9WorkbenchController.ParkedBlockSlot` + `Fm9GridCanvas.CellKind.PARKED_SHUNT` ghost tile + `Fm9BlockInspectorPanel` `Shunt`/`← Back` button. Automatically falls back to a bypassed unity-gain `VOLPAN 4..1 (THRU)` bridge when FM9 FW 13.00 refuses a 2nd SysEx shunt (`ACK = 0x02`), keeping all cables wired and caching lossless 4-channel state in memory.

---

## 2. File Inventory (by Module)

### `studio-events` (Pure Java — Zero Swing/AWT)
- **Modified** `src/main/java/com/studio/events/StudioEvent.java` — added `KeyContextChangedEvent(keyLabel, modeLabel, source, manualOverride, timestampNanos)`.
- **Modified** `src/main/java/com/studio/events/StudioSettings.java` — added persisted `fm9SyncKeyEnabled`, `fm9PitchSyncMode`, `fm9ResonatorSyncMode`, `fm9SynthSyncMode`, `fm9ResonatorRegister`, `fm9SynthRegister`, `fm9ResonatorSkipShortChords` with backwards-compatible defaults/migration.

### `studio-fm9`
- **Added — Live Musical Sync (`com.studio.fm9.sync`):**
  - `Fm9MusicalMath.java` — pure stateless FW 13.00 math for all 7 engines (`PITCH`, `RESONATOR CHORDAL/MANUAL` 27 chords, `SYNTH`, `MULTITAP` Comb/Band/Ring, `FILTER Comb`, `RINGMOD`, `PEQ` Clarity & De-Mud).
  - `Fm9MusicalSyncConfig.java` — immutable config record (note: adds `multitapMode` & `auxMode` with backwards-compatible 7-arg & 8-arg constructors).
  - `Fm9MusicalSyncConductor.java` — event-driven debounced (`35 ms`) off-EDT sync conductor with deduplication, pause/coalesce/flush, auto-detection & safety-skip guards, and `SyncStatusSnapshot` broadcasting.
- **Added — Zero-LLM FX Profiles & Instant Switching (`com.studio.fm9.fx`):**
  - `Fm9FxProfile.java` — JSON-serializable profile, `DynamicSyncBinding`, `MacroKnobSpec`, `BankSlotBinding`, `Fm9FxPerformanceBank`, `PlacementStrategy` (incl. `SERIAL_PRE_AMP`).
  - `Fm9BuiltinFxProfiles.java` — 37 catalog-verified built-in profiles + 4 built-in Role Banks.
  - `Fm9FxProfileStore.java` — atomic `.fx.json` and `.bank.json` persistence under `~/.practice-studio/fm9-fx-profiles/`.
  - `Fm9FxProfileCapture.java` — zero-LLM `+ Save Live Block` snapshot extractor.
  - `Fm9FxProfileRouter.java` — Tier 0/1/2 router, channel-fingerprint matcher, series/parallel param/enum adapters, subtype-aware CPU pre-check, packed-row fallback, and `cleanupAuditionBlock`.
  - `Fm9PerformanceBankBuilder.java` — 1-click `Lite` / `Full` multi-channel hardware pre-stager.
- **Modified — SysEx, Engine, Catalog & Planner:**
  - `Fm9TaperLaws.java` — 1-based enum helpers (`enumMinWireOrdinal`, `enumOptionIndexToWire16`, `wire16ToEnumOptionIndex`) & `numericEnumToNormalized`.
  - `Fm9DeviceClient.java` — `sendLiveParamsFast`, `applyBlockDeltaFast`, `armPreApplyUndoIfUnarmed`, `replaceCellWithShunt` (with `VOLPAN THRU` fallback), `restoreParkedBlockAt`, cable-preserving `placeShuntAt` / `deleteCell`, signed `numeric_enum` via `0x01 0x52`.
  - `CoreMidiFm9Transport.java` — consecutive timeout backoff reset.
  - `SimFm9MidiTransport.java` — `strictFm9SingleShunt`, `resetBlockOnPlace`, `loadPackedZeroShuntPreset018`, 1-based enum & `0x01 0x52` `numeric_enum` modeling.
  - `Fm9RigApi.java`, `Fm9ToneService.java`, `FakeFm9ToneService.java`, `NativeFm9ToneEngine.java` — `LiveParamWrite`, `applyPlan(proposal, preserveExistingUndo)`, post-apply `>= 81%` CPU emergency cell-clear & rollback.
  - `Fm9PlanValidator.java` — authoritative live `0x01 0x37` hardware CPU check (`rig.hardwareCpuPct() + addedCpu`).
  - `fm9_block_routing_metadata.json` & `fm9_rig_cohesion_rules.md` — calibrated `PITCH` DSP weight (`14.0%`) + FW 13.00 musical sync cohesion rules.
- **Modified / Added — Shared Workbench & UI (`com.studio.fm9.ui`, `Fm9ToneDrawer`):**
  - `Fm9FxProfilePanel.java` — Tab 5 3rd sub-tab (`Sync FX Profiles`): `Swap FX`, `Stage Diff`, `+ Save Block`, `Bank ▾`, role filter pills (`All | Lead | Comping | Multitap | Sync Key | Mix / HP`), `Pin ▾ | Clone | Delete`, Live Macros + active `Live/Bypassed` button + Harmony Interval Quick-Pills (`+3rd/+5th/+6th/+8ve/-3rd/-6th`), 5-row Live Sync Matrix (`PITCH`, `RESO`, `SYNTH`, `MULTI`, `AUX`), and manual Key/Chord test strip.
  - `Fm9ToneDrawer.java` — compact `30 px` Performance Sync FX Strip (`[♪ E Dor] [1:Harm] [2:Shim] [3:Arp] [4:Reso] [▾]`) with role bank switcher and categorized submenus.
  - `Fm9WorkbenchController.java` — owns `Fm9MusicalSyncConductor`, `Fm9FxProfileStore`, `activeBank`, `auditionSwapMode` + `auditionInstalledEffectIds`/`lastAuditionedEffectId`, `parkedBlocks`, `setActiveBank`, `pinProfileToBankSlot`, `shuntAndParkBlockAsync`, `restoreParkedBlockAsync`, `applyMacroEditDebounced`.
  - `Fm9BlockInspectorPanel.java` — `Shunt` / `← Back` parking button + parked-slot status view.
  - `Fm9GridCanvas.java` — `CellKind.PARKED_SHUNT` ghost tile rendering + double-click restore.
  - `Fm9RigTabPanel.java` — `♪ <Key>` header pill + mounts `Sync FX Profiles` sub-tab.
- **Added / Extended Tests (`studio-fm9`):**
  - `Fm9MusicalMathTest.java`, `Fm9MusicalSyncConductorTest.java`, `Fm9FxProfileStoreAndBuiltinsTest.java`, `Fm9FxProfileRouterAndBankTest.java`, `Fm9MusicalSyncUiTest.java`.

### `studio-app` & Docs
- **Modified** `StudioApp.java`, `PerformanceCockpitPanel.java`, `StudioAppSmokeTest.java` — wires `Fm9MusicalSyncConductor` + `StudioSettings` persistence + bidirectional Fretboard ↔ `KeyContextChangedEvent` sync + `--fm9-sync-fx` screenshot flag.
- **Added** `studio-fm9/README.md`, `docs/HANDOFF_FM9_README.md`, `docs/images/concept_fm9_hero.png`, `docs/images/fm9_sync_fx_profiles.png`.

---

## 3. High-Scrutiny Review Targets for Fable (`xhigh`)

Please focus deepest audit energy on these 6 risk areas where subtle hardware, concurrency, or state-machine bugs would matter most:

### 3.1 SysEx Wire Encoding: 1-Based Enums (`min = 1`), `0x01 0x52` Normalized Floats, & `0x01 0x09` Fallback
- **Files:** `Fm9TaperLaws.java`, `Fm9DeviceClient.java`, `Fm9FxProfileRouter.java`, `SimFm9MidiTransport.java`, `Fm9PlanValidator.java`.
- Check every call site that encodes/decodes enums or `numeric_enum`s (`sendLiveParamsFast`, `transmitWriteOpLocked`, `verifyOpAgainstDump`, `computeDeltaOps`, `findMatchingChannel`, `setEnum`, `setType`, `Fm9PlanValidator`):
  1. Are **0-based option indices** vs. **wire16 ordinals (`index + minWire`)** handled 100% consistently? Specifically check `sendLiveParamsFast` (`LiveParamWrite.discrete(pid, ordinal)`), `computeDeltaOps` (`PendingWriteOp` passes `wantOrd` AND `wantWire` — verify which field `transmitWriteOpLocked` vs. `verifyOpAgainstDump` uses on `PITCH_TRACKMODE` / `PITCH_TEMPO` / `DELAY_TEMPO`!).
  2. For signed `numeric_enum` (`PITCH_STEP1..16 [-24..24]`, `SYNTH_SHIFT1..3 [-24..24]`) and unsigned `numeric_enum` (`DELAY_KILLDRY [0..1]`, `PITCH_NUMSTEPS [1..16]`): verify `numericEnumToNormalized` (`0x01 0x52`), `wire16ToDisplay`, and `displayToWire16` round-trip accurately without off-by-one quantization drift or sign-extension bugs on negative steps (`-12`, `-24`).
  3. Confirm `Fm9WireGuard` still structurally blocks `0x01 0x26` (`STORE`), `0x19` (user-cab), and `GLOBAL` writes across every new write path (`sendLiveParamsFast`, `applyBlockDeltaFast`, `replaceCellWithShunt`, `restoreParkedBlockAt`).

### 3.2 Concurrency, Lock Ordering, & Pause/Coalesce State Machine
- **Files:** `Fm9MusicalSyncConductor.java`, `Fm9WorkbenchController.java`, `Fm9DeviceClient.java`.
- **Two device-talking threads:** `Fm9WorkbenchController.worker` (polls, profile activations, manual edits, shunt/restore) AND `Fm9MusicalSyncConductor.worker` (`fm9-musical-sync` calling `api.sendLiveParamsFast(...)`), both synchronizing on `Fm9DeviceClient.lock` (plus `Fm9WorkbenchController` calling `musicalSync.onRigSnapshotUpdated(...)` / `onPauseReleased()` from EDT!).
  1. Audit lock ordering between `Fm9MusicalSyncConductor.lock`, `Fm9DeviceClient.lock`, and the Swing EDT for any deadlock or lock-inversion path.
  2. **Scrutinize `Fm9MusicalSyncConductor.scheduleSync` pause logic:**
     ```java
     if (pausedSupplier.getAsBoolean()) {
         pendingFlushAfterPause = true;
         pendingChordOnly = pendingFlushAfterPause && pendingChordOnly && chordOnly;
         return;
     }
     ```
     Notice `pendingFlushAfterPause` is assigned `true` *before* evaluating `pendingChordOnly` — check what happens when: (a) a chord event arrives first while paused, (b) a section/key change arrives while paused followed by a chord event, and (c) `onPauseReleased()` fires before `applyStateBundleOnEdt()` has refreshed `trackedBlocks`!
  3. Check whether `sendLiveParamsFast` on `fm9-musical-sync` can execute on stale `trackedBlocks` right between a Tier 0/1/2 profile switch finishing on `worker` and `onRigSnapshotUpdated` landing on EDT (e.g., user just switched `MULTITAP` from `Comb Filter Delay` to `A.H. Lead Long` or `FILTER` from `Feedback Comb` to `Peaking`, and a live `ChordChangedEvent` lands in the ~50 ms window before EDT updates `trackedBlocks`!).
  4. Check `applyMacroEditDebounced` in `Fm9WorkbenchController`: fires on `poller` → submits to `worker` → calls `requestPoll()` → `Fm9FxProfilePanel.refresh()`. Verify spinner `ChangeListener` cannot trigger an echo feedback loop when `rebuildMacrosIfNeeded` runs, and verify macro edits don't bypass `pendingProposal != null` or clobber an armed `Undo` snapshot.

### 3.3 `Swap FX` vs. `Stack`, Three-Tier Switching, & Single-Undo Integrity
- **Files:** `Fm9WorkbenchController.java`, `Fm9FxProfileRouter.java`, `Fm9PerformanceBankBuilder.java`, `NativeFm9ToneEngine.java`.
- Trace every failure & edge case in `activateFxProfileInternal`:
  1. **`Swap FX` cleanup-then-fail:** If `Swap FX` removes `prevAuditionEid` (`cleanupAuditionBlock`) and THEN `activateProfile` for the new profile fails (e.g., CPU ceiling or full serial row!), `outcome.removedPrevInstalled()` removes `prevAuditionEid` from `auditionInstalledEffectIds` — check what `lastAuditionedEffectId` holds afterward and whether the user is left in a clean, Undo-able state.
  2. **Tier 0 Undo arming:** When `resolveTier` hits `TIER_0_INSTANT` directly (e.g., a preset already had `PITCH 1` on Ch A and user clicks a profile matching Ch B when Undo is NOT yet armed), does Tier 0 arm Undo before calling `setChannel`/`setBypass`, or intentionally rely on prior bank load? Verify whether clicking a Tier 0 slot on an already-prepared preset should auto-arm Undo if unarmed!
  3. **False-positive Tier 0 channel fingerprinting (`findMatchingChannel`):** `DYNAMIC_SYNC_PARAMS` unconditionally skips `MULTITAP_COMBTIME1..4`, `MULTITAP_FREQ1..4`, `MULTITAP_RINGFREQ1..4`, `RESONATOR_FREQ1..4`, `FILTER_COMBTIME`, `RINGMOD_COARSE`, `PEQ_FREQ1..5`. Verify whether two profiles of the same subtype (or a custom user profile that explicitly sets static `PEQ_FREQ1..5` or `MULTITAP_FREQ1..4` with `syncBinding == NONE`) could falsely match in `findMatchingChannel`!
  4. **Post-apply CPU overload auto-rollback (`NativeFm9ToneEngine.applyPlan`):** Verify what happens if the FM9 is already pegging `>= 81%` CPU (MIDI replies slowing/dropping): does the emergency clear of newly added cells + `restoreSnapshot` succeed cleanly, and does it avoid clobbering a pre-existing Undo snapshot when `preserveExistingUndo == true`?
  5. **`Fm9PlanValidator` live CPU math:** When a plan removes block A and adds block B, verify `Fm9PlanValidator` doesn't double-count or ignore removed blocks' CPU against `rig.hardwareCpuPct()`, and verify whether `estimateAddedBlockCpuPct` (subtype-aware `18.5%` for Quad Pitch) is also respected in `Fm9PlanValidator` (not just `Fm9FxProfileRouter`).

### 3.4 Cable-Preserving `Shunt` / `← Back` Parking & `VOLPAN THRU` Fallback
- **Files:** `Fm9DeviceClient.java`, `Fm9WorkbenchController.java`, `Fm9GridCanvas.java`, `Fm9BlockInspectorPanel.java`.
- Scrutinize:
  1. When FM9 refuses a 2nd SysEx shunt (`ACK = 0x02`) and `bridgeCellWithShuntOrPassThroughLocked` places bypassed `VOLPAN 4 (THRU)`:
     - What if the user later activates a `VOLPAN` block or runs `Undo`? Does `reconcileParkedBlocksOnEdt` cleanly discard the parked slot?
     - When `restoreParkedBlockAt` overwrites that `VOLPAN` bridge cell with the parked block, verify incoming/outgoing cables stay 100% intact (especially if `VOLPAN` was on a cell with cross-row split/merge cables!).
     - What if the user parks a block at `R3:C8`, then clicks `Shunt` on a neighbor or activates a profile that shifts Row 3? Does `reconcileParkedBlocksOnEdt` detect that the parked cell moved/changed and discard stale memory cleanly?
  2. Check `restoreParkedBlockAsync` CPU pre-check (`fullSnapshot.hardwareCpuPct() + slot.savedCpuPct() > catalog().cpuCeilingPct()`): should it use `SAFE_ADD_CPU_CEILING_PCT` (`78%`) or `catalog().cpuCeilingPct()` (`80%`), and what if `fullSnapshot.hasHardwareCpu()` is false?

### 3.5 Musical Math, Wave 1 Safety Guards, & Settings Persistence
- **Files:** `Fm9MusicalMath.java`, `Fm9MusicalSyncConductor.java`, `Fm9MusicalSyncConfig.java`, `StudioSettings.java`, `Fm9BuiltinFxProfiles.java`.
- Scrutinize:
  1. **`Fm9MusicalSyncConfig` persistence gap:** `multitapMode` and `auxMode` were added to `Fm9MusicalSyncConfig` (defaulting to `LIVE_CHORDS`), while `StudioSettings` only persists the original 7 musical-sync fields (`enabled`, `pitchMode`, `resonatorMode`, `synthMode`, `resonatorRegister`, `synthRegister`, `resonatorSkipShortChords`). Should `fm9MultitapSyncMode` and `fm9AuxSyncMode` be persisted to `StudioSettings` so toggling `MULTI` or `AUX` to `Off` / `Song Key` survives app restarts?
  2. **`PEQ` Clarity & De-Mud tuning + safety guard:** Verify `PEQ_FREQ1..5` ranges across all 12 pitch classes (`C..B`) and all 27 `ChordQualityKind`s (especially `THIRTEENTH` where `iv4[3] = 21` + `Eb5 = 75` = MIDI `96` = `2093 Hz` — cleanly inside `[200..20000 Hz]`!) and verify `isPeqHarmonicBank` (`PEQ_TYPE1..5` starts with `PEAKING` && `Q2..Q4 >= 3.5`) never false-triggers on factory presets.
  3. **`RESONATOR` `MANUAL` octave-lift & `MULTITAP` Comb polarity:** Verify `resolveResonatorManualTarget` when `negativeFeedback == false` on `E2..G2` (lifts by +12 st cleanly above `100 Hz`) and verify `detectMultitapEngine` doesn't falsely sync non-comb factory `MULTITAP` subtypes whose default `MULTITAP_MSTRCOMBGAIN` happens to be non-zero in FM9 flash! *(Important: check if standard `MULTITAP` subtypes like `A.H. Lead Long` or `Quad-Tap Delay` ship with `MULTITAP_MSTRCOMBGAIN = 100%` and `MULTITAP_COMBGAIN1 = 0%`, or non-zero!)*
  4. **`RINGMOD` `CLASSIC` vs `SSB UPPER`:** Verify `resolveRingModTarget` register (`Register.MID`: `164.8..311.1 Hz`) and `RINGMOD_FINE` compensation (`[0.25..4.0]`).

### 3.6 UI Performance & Event-Loop Hygiene
- **Files:** `Fm9FxProfilePanel.java`, `Fm9ToneDrawer.java`, `PerformanceCockpitPanel.java`, `Fm9RigTabPanel.java`.
- Check:
  1. `Fm9FxProfilePanel.refresh()` calls `rebuildProfileRows()` (recreating 37 row panels) on every `Fm9WorkbenchController.Listener` notification (including every `2.5 s` poll!). Confirm whether this causes visible scroll-position resets in `listScroll` during polling or while hovering/scrolling the 37-row profile list!
  2. `PerformanceCockpitPanel` bidirectional Fretboard ↔ `KeyContextChangedEvent` sync: verify there is zero infinite event-bus ping-pong between `Fm9MusicalSyncConductor.setManualOverride(..., publishEvent = true)` and Fretboard key selection changes.
  3. `Fm9ToneDrawer.isBankSlotActive(slotIndex)`: verify highlighting behavior when a custom/Role-Bank profile (like `Solo Mid-Push & Boost` or `Holdsworth Lead Cloud`) is activated via Tier 1 on an existing preset block (`FILTER 1` / `MULTITAP 1`).

---

## 4. Verification Commands

```sh
# Fast offline reactor tests for all affected modules (218 tests: 11 + 162 + 45)
mvn -o -Daether.syncContext.named.factory=noop test -pl studio-events,studio-fm9,studio-app

# Full 5-module reactor tests (outside sandbox for localhost HTTP tests in studio-roulette / studio-harmonic)
mvn -f /Users/farles/git/practice-studio/pom.xml test

# 2x HiDPI headless visual renders (offline simulator)
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all --no-bridge --tab fm9rig --fm9-sync-fx --screenshot /tmp/fm9_sync_fx.png"
mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all --no-bridge --fm9-drawer --fm9-sync-fx --screenshot /tmp/fm9_drawer_sync.png"
```

---

## 5. Review Outcome

- **Date:** 2026-12-31
- **Reviewed Range:** `30298af..c2368a8` (`main` @ `c2368a8`)
- **Method:** Targeted `xhigh` code-reading audit of §3 plus independent `xhigh` sweep. Every implemented finding was verified via TDD (regression tests written against `c2368a8` and confirmed failing RED before applying the fix).
- **Final Verification (`mvn -o -Daether.syncContext.named.factory=noop clean test -pl studio-events,studio-fm9,studio-app`):** **247 / 247 passing** (0 failures, 0 errors, 0 skipped; +29 tests over the 218 baseline):
  - `studio-events`: **11 / 11**
  - `studio-fm9`: **190 / 190** (baseline 162)
  - `studio-app`: **46 / 46** (baseline 45)

### 5.1 Main Audit Findings (`H1–H2`, `M1–M6`, `L1–L8`)

| ID | Severity | Finding Summary | Status | Notes / Verification |
|---|---|---|---|---|
| **H1** | High | `SectionChangedEvent` + `ChordChangedEvent` within debounce downgraded full sync to chord-only (skipping bypassed blocks & song-key engines) | **Fixed** | Added `nextSyncSeq` / `queuedFullSeq` tracking in `Fm9MusicalSyncConductor`. Regression test `Fm9MusicalSyncConductorTest.h1_*`. |
| **H2** | High | `runTask` / `confirmPendingPlanAsync` released musical-sync pause before `applyStateBundleOnEdt` refreshed `trackedBlocks` | **Fixed** | Added `rigRefreshDepth` + `releaseMusicalSyncPauseIfIdle()` in `Fm9WorkbenchController` covering `runTask`, `selectSceneAsync`, and staged-plan release. Regression test `Fm9WorkbenchControllerTest.h2_*`. |
| **M1** | Medium | Rig topology/channel change observed while paused never queued a pending flush | **Fixed** | `onRigSnapshotUpdated` now routes through `scheduleSync(true, false)` so paused updates record a pending full flush. Regression test `Fm9MusicalSyncConductorTest.m1_*`. |
| **M2** | Medium | Pause merge bug in both `scheduleSync` (flag set before read) and `transmitLatest` (chord-only overwrote pending full sync) | **Fixed** | Unified `markPendingAfterPauseLocked(chordOnly)` used in both paths. Regression test `Fm9MusicalSyncConductorTest.m2_*`. |
| **M3** | Medium | `Undo` / `A/B` / plan apply left sync-managed params stale because dedup cache still held current key | **Fixed** | Added `Fm9MusicalSyncConductor.resyncAll()` (`onFm9Reconnected` delegates) called on Undo, A/B swap, and transmitted plan apply. Regression tests `Fm9MusicalSyncConductorTest.m3_*` & `Fm9WorkbenchControllerTest.m3_*`. |
| **M4** | Medium | Tier 0 switching mutated channel/bypass without arming `Undo` (owner decision: arm `Undo` when unarmed) | **Fixed** | `Fm9FxProfileRouter` Tier 0 calls `armPreApplyUndoIfUnarmed` first; falls through to Tier 2 on capture failure. Regression test `Fm9FxProfileRouterAndBankTest.m4_*`. |
| **M5** | Medium | `+ Save Block` stripped static params on `NONE`-binding blocks; Tier 0 fingerprinting ignored them & skipped unresolved subtypes; `computeDeltaOps` / `onSaveMacroTweaks` let static values beat live sync | **Fixed** | Added `DynamicSyncBinding.drivenParamNames()`, deleted duplicated `DYNAMIC_SYNC_PARAMS` sets, fixed subtype wire comparison via `catalog.resolveType`, skipped only `drivenParamNames()` in capture/fingerprint/delta/`onSaveMacroTweaks`. Regression test `Fm9FxProfileRouterAndBankTest.m5_*`. |
| **M6** | Medium | `MULTI` and `AUX` sync modes were not persisted in `StudioSettings` | **Fixed** | Added `fm9MultitapSyncMode` and `fm9AuxSyncMode` (`default "live_chords"`) to canonical `StudioSettings`, removed defaulting compatibility constructors, updated `Fm9MusicalSyncConfig.fromSettings` and `StudioApp.persistFm9MusicalSyncSettings`. Verified in `Fm9MusicalSyncUiTest`. |
| **L1** | Low | Live Macros stayed disabled after switching between two same-subtype on-grid profiles | **Fixed** | `Fm9FxProfilePanel.rebuildMacrosIfNeeded` always refreshes enabled state on existing controls & interval pills. Regression test `Fm9MusicalSyncUiTest.l1_*`. |
| **L2** | Low | `Fm9FxProfilePanel.refresh()` rebuilt all 37 profile rows on every controller notification | **Fixed** | Added signature caching in `rebuildProfileRows()`. Regression test `Fm9MusicalSyncUiTest.l2_*`. |
| **L3** | Low | Undo-restore `0x09` fallback sent shifted wire ordinal for `numeric_enum`s | **Fixed** | `Fm9DeviceClient.restoreBlockChannelsIfDifferLocked` sends raw display value (`min + wire`) when non-zero; zero display remains a reported miss. Regression test `Fm9FxProfileRouterAndBankTest.l3_*`. |
| **L4** | Low | `computeDeltaOps` step 4 and `Fm9PerformanceBankBuilder.buildFullChannelOps` used option index directly as wire ordinal | **Fixed** | Both now convert enum ordinals via `Fm9TaperLaws.enumOptionIndexToWire16`. |
| **L5** | Low | `Fm9MusicalMath.compensateSynthShift` clamped instead of octave-folding for large positive shifts | **Fixed** | Added octave folding inside `[minHz..maxHz]`. Regression test in `Fm9MusicalMathTest`. |
| **L6** | Low | Parking edge cases: returned effect kept stale slot, double-shunt on already-parked cell, missing CPU check when hardware CPU absent (owner decision: keep 80% ceiling) | **Fixed** | Updated `reconcileParkedBlocksOnEdt`, `shuntAndParkBlockAsync`, and `restoreParkedBlockAsync` (`est + UNKNOWN_HW_CPU_MARGIN_PCT <= 80%`). Regression test `Fm9WorkbenchControllerTest.l6_*`. |
| **L7** | Low | `Fm9PlanValidator` used static family weights and 80% ceiling instead of 78% + subtype-aware weights | **Fixed** | Moved `SAFE_ADD_CPU_CEILING_PCT` (`78%`), `UNKNOWN_HW_CPU_MARGIN_PCT`, and subtype-aware `estimateAddedBlockCpuPct` onto `Fm9UnifiedCatalog`; `Fm9PlanValidator` tracks `set_type` surcharges on placed blocks and enforces `78%` for incremental adds. Note: `Fm9ParallelWetGuardTest.twoWetBranchesAroundTheMainRowAreBothWetOnly` did not test 80% on purpose (it tests parallel wet-only guarding), but incidentally projected `78.5%` on default simulated Preset 017 (`67.5% + 11.0%`), so its simulated baseline CPU was lowered to `55.0%`. Regression test `Fm9FxProfileRouterAndBankTest.l7_*`. |
| **L8** | Low | `transmitLatest` checked `pausedSupplier` only once before iterating all tracked blocks | **Fixed** | Re-checks `pausedSupplier` per block and marks pending via `markPendingAfterPauseLocked(chordOnly)` on pause. |

### 5.2 Independent `xhigh` Sweep Addendum (`S1–S16`)

| ID | Category | Finding Summary | Status | Notes / Verification |
|---|---|---|---|---|
| **S1** | Important | Saving Conductor Settings dialog reset all FM9 Musical Sync prefs via legacy 27-arg `StudioSettings` constructor | **Fixed** | Extracted `StudioConductorSettingsDialog.buildUpdatedSettings` passing all 9 FM9 sync fields; deleted legacy defaulting `StudioSettings` constructors. Regression test `StudioAppSmokeTest.s1_*`. |
| **S2** | Important | One transient unreadable rig bundle permanently cleared `parkedBlocks` and Swap FX bookkeeping | **Fixed** | `applyStateBundleOnEdt` retains parked slots and audition tracking across unreadable bundles and reconciles on next connected read. Regression test `Fm9WorkbenchControllerTest.s2_*`. |
| **S3** | Important | Swap FX removed previous audition block before validating next profile, and skipped tracking installed block on partial param mismatch | **Fixed** | Serial→serial swaps replace in-place inside one validated plan; other swaps restore a local rollback snapshot if the new profile fails without landing; newly landed blocks are always tracked in `auditionInstalledEffectIds`. Regression tests `Fm9MusicalSyncUiTest.s3_*` (2 tests). |
| **S4** | Important | Failed shunt with no free `VOLPAN` left the cell cleared (cut signal chain) | **Fixed** | `bridgeCellWithShuntOrPassThroughLocked` snapshots the original cell/block and restores grid + channels if both shunt and `VOLPAN` fail. Regression test `Fm9FxProfileRouterAndBankTest.s4_*`. |
| **S5** | Important | Serial Swap FX leaked one bypassed `VOLPAN` bridge per swap under strict 1-shunt limit | **Fixed** | Atomic in-place serial replacement + `auditionVolpanBridgeEffectIds` reuse on subsequent serial installs. Regression test `Fm9MusicalSyncUiTest.s5_*`. |
| **S6** | Important | `NativeFm9ToneEngine.applyPlan` treated any 1-param mismatch after adding a block as a `CPU LIMIT` stall rollback; hard-coded `81.0%` | **Fixed** | Rollback stall detection now checks actual `"Empty 0x1F readback"` stall results; overload threshold derives from `catalog.cpuCeilingPct() + 1.0`. Regression test `Fm9FxProfileRouterAndBankTest.s6_*`. |
| **S7** | Important | Preserve-Undo edits made while Slot A was audible left `currentlyOnSlotA = true`, discarding edits on next `toggleAb()` | **Fixed** | Added `markLiveDivergedFromSlotALocked()` across preserve-Undo / live edit paths in `Fm9DeviceClient`. Regression test `Fm9WorkbenchControllerTest.s7_*`. |
| **S8** | Important | Any saved `CAB` profile triggered `Fm9HeadphoneVoicer` instead of its captured parameters | **Fixed** | Keyed `Fm9HeadphoneVoicer` delegation strictly on `Fm9BuiltinFxProfiles.ID_HP_CAB_MACRO`. Regression test `Fm9FxProfileRouterAndBankTest.s8_*`. |
| **S9** | Important | `+ Save Block` silently overwrote existing user profile with the same name | **Fixed** | Added `Fm9FxProfileStore.saveUserUnique` (appending `-2`, `-3`, …) used by `captureSelectedBlockAsProfile`. Regression test `Fm9FxProfileRouterAndBankTest.s9_*`. |
| **S10** | Important | After a Live Macro tweak, strip slot stops reading as active (exact fingerprint) so clicking it re-applies/reverts; Tier 1 ignores `BankSlotBinding.preferredChannel` | **Not fixed (deferred)** | Design call intentionally deferred to owner per handoff instructions. |
| **S11** | Important | `Pre-Stage Bank` with `Stage Diff` enabled only staged topology and never populated Channels `A–D` | **Fixed** | Added `Fm9PerformanceBankBuilder.buildFullStagedBankProposal` emitting `set_channel A–D`, types, adapted params/enums, dynamic sync writes, and final `Ch A + bypass`. Regression test `Fm9FxProfileRouterAndBankTest.s11_*`. |
| **S12** | Nit | `wireSignature` 0.05-unit rounding collided adjacent semitone comb times above ~1.3 kHz | **Fixed** | `Fm9MusicalSyncConductor.wireSignature` now signs on exact `Fm9TaperLaws.displayToWire16`. Regression test `Fm9MusicalSyncConductorTest.s12_*`. |
| **S13** | Nit | `applyMacroEditDebounced` ignored failed Undo arm and transmitted parameter write anyway | **Fixed** | Aborts macro write when `armPreApplyUndoIfUnarmed` returns empty. Regression test `Fm9WorkbenchControllerTest.s13_*` (expires `2.5 s` snapshot cache TTL to confirm live Undo capture failure). |
| **S14** | Nit | `setManualOverride`'s optional test chord was wiped by its own published `KeyContextChangedEvent` | **Fixed** | `onKeyContextChanged` clears `liveChord` only when `manualOverrideKeyMode` actually changed. Regression test `Fm9MusicalSyncConductorTest.s14_*`. |
| **S15** | Nit | Deleting a user profile had no confirmation prompt and left pinned strip slots dead | **Fixed** | Added confirmation dialog in `Fm9FxProfilePanel.onDeleteActiveProfile` and `Fm9WorkbenchController.deleteUserProfile` resetting any pinned slot to default. Regression test `Fm9MusicalSyncUiTest.s15_*`. |
| **S16** | Nit | Switching role banks and back discarded custom pins | **Fixed** | `Fm9FxProfileStore` now saves/reloads per-bank files (`banks/<bank-id>.bank.json`), and `setActiveBank` restores saved pins for built-in role banks. Regression test `Fm9MusicalSyncUiTest.s16_*`. |

### 5.3 Checked and Sound (Verified During Audit)

- `Fm9WireGuard` is enforced in both transports' `send` and `transact`, covering every new write path.
- Enum min-offset helpers and `numericEnumToNormalized` round-trip cleanly, including `-12` / `-24`.
- No lock inversion: `Fm9MusicalSyncConductor` never holds its internal lock across a device call.
- No Fretboard ↔ `KeyContextChangedEvent` ping-pong.
- `Shunt` and `VOLPAN` bridge preserve the cell's cable mask.
- `preserveExistingUndo` rollback does not touch the armed Undo snapshot.
- `PEQ` / `RESONATOR MANUAL` / `RINGMOD` frequency targets stay within bounds for all 12 roots and 27 qualities.
- Live Macro spinners cannot echo into feedback loops.

### 5.4 Hardware Follow-Ups (Verify on Real FM9 FW 13.00 Before Changing)

- Confirm whether standard `MULTITAP` factory subtypes ship with non-zero `MSTRCOMBGAIN` / `COMBGAIN1`, which could trip `detectMultitapEngine`'s fallback heuristic.
- Confirm whether any factory or surgical-notch `PEQ` preset trips `isPeqHarmonicBank` (all 5 bands `Peaking`, `Q2..Q4 >= 3.5`).
- Confirm real-hardware `0x09` raw-signed behavior on `numeric_enum`s (L3 matches the simulator's model).

