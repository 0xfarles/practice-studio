# Studio Drive Phase 2A.1 / 2A.2 — Independent Carbon Architectural Assessment & Remediation Record

**Reviewer / Author:** Carbon (`Gemini Carbon (High)`) — Mixer Architecture, Concurrency, Application Lifecycle & Deterministic Audio Execution  
**Date:** 2027-01-01  
**Branch:** `studio-drive` (`HEAD` `d500bac0d2cfd127bf0b39cee343ca5b11ced84c` + Phase 2A.2 working-tree remediation)  
**Final Readiness Decision (Post-Phase 2A.2 Verification):** **GO for Phase 2B** (Loopback MCP HTTP Endpoint + `StdioBridge`)

---

## 1. Executive Summary

Two adversarial reviews evaluated Studio Drive after Phase 2A (`f739c7d` / `5e9fecb`) and Phase 2A.1 (`f643bd1` / `d500bac`). The second independent review (`docs/STUDIO_DRIVE_PHASE2A_1_REVIEW.md`) issued a `NO-GO` recommendation based on eight findings (`N1`–`N8`), an additional `F1` deferred-write observation, and an intermittent native JVM `SIGSEGV` (`CVDisplayLink::performIO` → `objc_msgSend`) during 50-window `DriveWindowIT` teardown churn.

Independent source inspection, binary disassembly of OpenJDK 27's `libawt_lwawt.dylib`, and targeted probe verification establish three primary architectural conclusions:

1. **Studio Drive's core architecture is sound — it did not require a rewrite, nor did most of `N2`–`N8` arise from ordinary public Drive usage.** Only **`N1`** (silent mixer parameter command drop after 1,024 unrendered slider changes, plus permanent UI/engine slider desynchronization) was reachable purely through public Drive calls without in-process Java fault injection. Findings `N2`–`N6` required privileged in-process listeners (`SecondaryLoop` injection during `KeyboardFocusManager` registration or button callbacks, throwing Swing listeners, or 2,001 reentrant `engine.close()` calls), `N7` mixed eight genuine verifier metadata omissions with three out-of-model unauthenticated-file challenges, and `N8` required interrupting a thread at the exact moment of `.sim-owner` creation.
2. **The intermittent native JVM crash is a proven OpenJDK 27.0.1.1 Metal (`MTLLayer`) native use-after-free, not a Studio Drive memory corruption bug.** Disassembly of `_displayLinkCallback` (`libawt_lwawt+0x69c38`) and `-[MTLLayer blitTexture]` (`+0x69eb4`) together with register dumps from both crash logs (`hs_err_pid54167.log` and `hs_err_pid56378.log`) proves that `MTLLayer` passes an unretained `self` pointer to `CVDisplayLinkSetOutputCallback`, stops the display link only in `-[MTLLayer dealloc]` (or after 4 quiet blits), and captures strong `self` in Metal's `[MTLCommandBuffer addCompletedHandler:]` block. Rapid multi-window JUnit disposal while a Metal blit is in flight drops the last `MTLLayer` reference on Metal's background completion queue while `CVDisplayLink`'s IO thread dereferences `*(MTLLayer*)x0` (seeing a `libsystem_malloc` free-list pointer in `x14`). Running `studio-app`'s `drive-simulation` Surefire profile on macOS's `CGLLayer` pipeline (`-Dsun.java2d.metal=false -Dsun.java2d.opengl=true`, which uses `CAOpenGLLayer` and zero `CVDisplayLink` callbacks) plus stopping `StudioFrame.renderClock` and hiding the peer prior to `super.dispose()` eliminates the JUnit multi-window crash path cleanly.
3. **All actionable findings (`N1`–`N8`) and the graphical test guard were remediated cleanly at their architectural seams in Phase 2A.2 (~215 LOC production/script diff) and verified end-to-end.** Rather than layering ad-hoc guards, Phase 2A.2 generalized offline command draining across all mixer controls (`N1`), unified active-EDT-dispatch and assembly-phase quiescence (`N2`, `N3`), fault-isolated `StudioMixerTabPanel.close()` (`N4`), moved `accepted=true` to the EDT authorization boundary (`N5`), made `HoldCoordinator.close()` idempotent while retaining active-run `cleanup_complete` events independently of diagnostic ring rollover (`N6`), closed all verifier internal-consistency gaps (`N7`), and cleaned up interrupted `.sim-owner` claims (`N8`).

With **492/492 offline reactor tests**, **4/4 consecutive `DriveWindowIT` runs (128/128 visible tests, 0 crashes)**, **28/28 permanent Python verifier tamper tests**, **26/26 `challenge.py` challenges rejected**, **12/12 cross-surface CLI replays (30/30 WAV pairs byte-identical)**, and **100% pass across the second reviewer's adversarial Java probes**, Studio Drive is **GO for Phase 2B**.

---

## 2. Reviewed Revisions and Working-Tree State

- **Repository:** `/Users/farles/git/practice-studio`
- **Branch:** `studio-drive`
- **Commit Lineage Inspected:**
  - `b08fc8e` — Phase 1.1 verified baseline (`docs/STUDIO_DRIVE_PHASE1_1_HANDOFF.md`)
  - `f739c7d` — Phase 2A verified implementation
  - `5e9fecb` — Phase 2A handoff (`docs/STUDIO_DRIVE_PHASE2A_HANDOFF.md`)
  - `511cef5` — First independent adversarial review (`docs/STUDIO_DRIVE_PHASE2A_REVIEW.md`)
  - `f643bd1` — Phase 2A.1 remediation implementation
  - `d500bac` — Phase 2A.1 handoff (`docs/STUDIO_DRIVE_PHASE2A_1_HANDOFF.md`)
- **Preserved Audit Material:**
  - Uncommitted second review preserved intact at `docs/STUDIO_DRIVE_PHASE2A_1_REVIEW.md`.
  - Prior disposable audit directories preserved intact at `/private/tmp/drive-review.xZOaKZC7`, `/private/tmp/drive21.CILklt5b/final`, and `/private/tmp/drive-independent.WTmLe2u3`.
  - Fresh Carbon verification workspace recorded under `/private/tmp/drive-carbon.HCu8iDFW`.

---

## 3. Independent Assessment of the Previous Review's Conclusions

Where the second reviewer was **right**:
- **`N1` was a genuine P1 defect in the public Drive contract.** Phase 2A.1 fixed 1,024-slot `PreallocatedCommandQueue` saturation only for `GiveMeSpace` holds (`synchronizeOfflineHold()`), leaving parameter sliders (`ui.set` on `mixer.space.depth`, `mixer.space.attack`, `mixer.space.release`, trims, and loop toggles) pushing undrained commands onto the 1,024-slot ring. Worse — and missed by the second review — 1,024 unrendered slider changes also caused the 1,025th `ui.click` (e.g., `masterMuteBtn`) or `ui.select` (`giveMeSpaceTargetCombo`) to silently drop its engine command before `refreshTelemetryUi()` flushed the queue, and `StudioMixerTabPanel` never reconciled `JSlider` positions back from `MixerTelemetrySnapshot`.
- **`N4` (early exit in `StudioMixerTabPanel.close()`) and `N8` (zero-byte `.sim-owner` left behind on interrupted `SimulatorDirectory.claim`) were legitimate resource-hygiene defects** with trivial, low-risk fixes (~20 LOC each).
- **Eight of the eleven `N7` verifier challenges exposed real omissions** in `scripts/verify-drive-evidence.py` where `detail` or `state-*.json` fields were hashed by `manifest.json` but never semantically cross-checked against commands and PCM.

Where the second reviewer **overstated severity or blurred trust boundaries**:
- **`N2` and `N3` were framed as routine lifecycle failures, whereas both required injecting custom Java callbacks that spin nested AWT `SecondaryLoop`s mid-constructor or mid-listener.** In `StudioApp` and Phase 2B's loopback MCP server, external clients issue JSON-RPC calls over HTTP/stdio and cannot inject `KeyboardFocusManager` subclasses or `SecondaryLoop` listeners. Nevertheless, unifying assembly-phase tracking (`mounting`) and active-EDT-dispatch tracking (`EdtExecutor.drained()`) took under 55 LOC and cleanly hardens modal/nested Swing edge cases without adding architectural bloat.
- **`N6` (`2,001` reentrant `engine.close()` calls inside a mouse listener) was an artificial stress test** caused primarily by `HoldCoordinator.close()` lacking a one-line `if (closed) return;` guard. Adding both idempotency in `HoldCoordinator.close()` and active-run `cleanup_complete` retention in `ExecutionJournal` solved the root cause in 25 LOC without expanding the persistence model.
- **The additional `F1` observation (a privileged listener scheduling `SwingUtilities.invokeLater(() -> panel.engine().setGiveMeSpaceHeld(true))` *after* `ui.release` finishes) is outside any coherent in-process simulator boundary.** Any code holding a direct Java reference to `MixEngine` can mutate engine state arbitrarily at any future point. Drive rightly verifies the engine latch synchronously across the entire dispatched Swing listener stack (`confirmOfflineHold()`); defending against arbitrary future raw-engine calls from hostile in-process Java code is neither possible nor desirable.

---

## 4. Complete N1–N8 Assessment Matrix

| ID | Reproducible? | Contract Class | Root Cause Analysis | Reviewer Severity vs. Carbon Severity | Blocks 2B? | Classification | Phase 2A.2 Resolution Implemented | Permanent Regression Coverage |
|---|---|---|---|---|---|---|---|---|
| **N1** | Yes (1,024 unrendered `ui.set` calls on both surfaces) | **Public Drive API** (`ui.set`, `ui.click`, `ui.select`) | `PreallocatedCommandQueue` (1,024 slots) drops `push()` when full; Phase 2A.1 only drained holds (`synchronizeOfflineHold`), and sliders never reconciled from `MixerTelemetrySnapshot`. | Reviewer: High/Blocker → **Carbon: P1 Blocker** | **Yes** (Fixed) | Inherited queue capacity limit + incomplete Phase 2A.1 hold-only patch | Added `MixEngine.droppedCommandCount()`, `hasPendingCommands()`, `drainOfflineCommands()`; routed all `StudioMixerTabPanel` controls through `submitOfflineCommand(...)` under `manualHoldDelivery`; reconciled sliders from `MixerTelemetrySnapshot`. | `DrivePhysicalHoldTest.parameterBurstBeyondQueueCapacityAppliesExactDepthAndReconcilesSliders`, `DriveWindowIT.parameterBurstAppliesExactPcmDepthOnVisibleMixer` |
| **N2** | Yes (`Corners assembly`) | Injected `KeyboardFocusManager` + `SecondaryLoop` + thread interrupt | Off-EDT interrupted `assemble()` ran `closeOnEdt()` inside the nested loop while `mount()` was still mid-construction (`runtime == null`), consuming one-shot `CockpitShutdown` and deleting `storage` early. | Reviewer: High → **Carbon: P2 Hardening** | No for MCP, **Fixed** in 2A.2 | Remediation gap in `DriveSimFixture.assemble` | Added `mounting` phase state in `DriveSimFixture`; reentrant `closeOnEdt()` marks `closing = true` and defers `shutdown` until `mount()`'s `finally` unwinds all published workers, dispatchers, frame, and storage. | `DriveWindowIT.interruptedAssemblyInSecondaryLoopUnwindsWorkersDispatchersAndStorage` |
| **N3** | Yes (`Corners nestedClick`) | Injected `ActionListener` entering `SecondaryLoop` calling `sim.close()` | `DriveEngine.holdsDrained()` only tracked active holds, not active non-hold `EdtExecutor.call(...)` dispatches (`ui.click`, `ui.set`, `ui.select`, `setup.fixture`). | Reviewer: High → **Carbon: P2 Hardening** | No for MCP, **Fixed** in 2A.2 | Architectural asymmetry between hold and non-hold EDT dispatches | Added `activeCalls` + `drained()` to `EdtExecutor` (completing synchronously on top-level `InvocationEvent` exit) and joined `edt.drained()` in `DriveEngine.holdsDrained()`. | `DriveWindowIT.closeInNestedClickLoopWaitsUntilOuterMutationCompletesBeforeDisposal` |
| **N4** | Yes (`Rollover localClose`) | Realistic panel listener fault during shutdown | `StudioMixerTabPanel.close()` called `handleFocusLost()` and `notifyLiveTapState()` outside `try/finally`, skipping `removeKeyEventDispatcher` and session close if a listener threw. | Reviewer: Medium-High → **Carbon: P2 Defect** | Recommended before 2B, **Fixed** in 2A.2 | Inherited panel teardown bug | Isolated every cleanup action in `StudioMixerTabPanel.close()` via `runCleanup(...)` with suppressed-exception aggregation. | `DrivePhysicalHoldTest.panelCloseUnregistersDispatcherEvenWhenPropertyListenerThrows` |
| **N5** | Yes (`Corners cancel` / `fault`) | Realistic listener exception after mutation; valuable for Phase 2B MCP clients | `OperationExecutor` stamped `stages.put("accepted", true)` after `edt.call(...)` returned instead of at `checkDispatch(ctx)`, and `ui.release` discarded `released.get("dispatched")` on fallback. | Reviewer: Medium-High → **Carbon: P2 Contract Fix** | **Yes** for truthful MCP retry semantics (Fixed) | Phase 1/2A reporting inaccuracy | Stamped `accepted=true` inside `authorize` (`checkDispatch`) and `HoldCoordinator.press`; preserved `stages.dispatched` on failed/fallback `ui.release`; emitted `outcome: "dispatched_listener_failed"` / `"recovered_by_fallback"`. | `DriveRecoveryTest.postDispatchListenerFailureReportsAcceptedStageAndOutcome`, `DriveWindowIT.releaseChecksActualLatchAndRecoversFromCounterCommandAndStaleWatchers` |
| **N6** | Yes (`Rollover` with 2,001 `e.close()` calls) | Artificial in-process listener flood (2,001 `close()` calls) | `HoldCoordinator.close()` was not idempotent on `closed`, logging 2,001 pending records into `ExecutionJournal`'s 2,000-slot ring and evicting an earlier `cleanup_complete`. | Reviewer: Medium → **Carbon: P3 Hardening** | No, **Fixed** in 2A.2 | Remediation edge case | Added `if (closed) return;` in `HoldCoordinator.close()` and retained active-run `cleanup_complete` records in `ExecutionJournal.runCleanups` until `finish(report, frame)`. | `DriveRecoveryTest.repeatedReentrantEngineCloseAndJournalRolloverRetainRunScopedCleanupEvidence`, `DriveWindowIT.repeatedReentrantClosePreservesSurfaceHiddenCleanupInVisibleSequence` |
| **N7** | Yes (11/26 mutations accepted pre-fix; **0/26** post-fix) | Offline CLI evidence audit (`scripts/verify-drive-evidence.py`) | 8 challenges hit unchecked `detail`/`state-*.json` fields; 3 (`class`, `polarity`, `invalid`) probed unauthenticated-file metadata, closed-form fixture phase, and parameter error prefix. | Reviewer: Medium → **Carbon: P2/P3 Audit Hardening** | No, **Fixed** (26/26 rejected) | Audit script incompleteness + unauthenticated file boundary | Added full checks for `assert.gainRamp`, `assert.unchanged` `residualDb`/failure attribution, `assert.state`/`assert.ui` path/target, `state-before`/`state-after`, `CLEANUP` block/error, surface `app` provenance, `ParamDecl` prefix, and closed-form `mixer.separated-stems` baseline sine waves. | `scripts/test-verify-drive-evidence.py` (`test_metadata_and_state_consistency`, 28 tamper cases) |
| **N8** | Yes (`Storage` interrupted `claim`) | Thread interruption during `SimulatorDirectory.claim` | `ClosedByInterruptException` during `marker.write(data)` closed `marker` without unlinking the 0-byte `.sim-owner` or removing a newly created empty leaf directory; pre-existing empty directories kept wide permissions. | Reviewer: Low-Medium → **Carbon: P3 Hygiene Fix** | No, **Fixed** in 2A.2 | Phase 2A.1 `SimulatorDirectory` edge case | Checked `Thread.currentThread().isInterrupted()` at `claim` entry, enforced `rwx------` via `PosixFileAttributeView`, and unlinked `OWNER` + newly created empty directory on constructor failure. | `DriveSimLauncherIsolationTest.interruptedClaimCleansPartialOwnerAndAllowsImmediateReuse` |

---

## 5. Assessment of the Additional F1 Trust-Boundary Observation

In `Corners.listener("later")`, an injected `MouseListener` on `mixer.space.hold` calls:
```java
SwingUtilities.invokeLater(() -> panel.engine().setGiveMeSpaceHeld(true));
```
during `MOUSE_RELEASED`. Drive's `ui.release` confirms that the hold was cleared across the entire synchronous `MOUSE_RELEASED` listener stack (`confirmOfflineHold() == true`), returns `ok=true`, and then a later queued `InvocationEvent` bypasses `StudioMixerTabPanel` and mutates `MixEngine` directly.

**Engineering Judgment — Out of Scope (Privileged Hostile In-Process Code):**
- In legitimate Swing/mixer execution, `StudioMixerTabPanel` mutates hold state synchronously inside `MouseListener` / `KeyEventDispatcher` / `WindowFocusListener` callbacks — never via deferred raw-engine `invokeLater` tasks bypassing UI flags.
- Defending against arbitrary asynchronous Java lambdas holding a raw `MixEngine` reference is impossible in-process: hostile Java code could equally schedule a `ScheduledExecutorService` 500 ms later or reflection-mutate `giveMeSpaceEnvelope`.
- The Phase 2B threat model is an **out-of-process MCP client** communicating over loopback JSON-RPC through `DriveEngine`, not arbitrary hostile Java code already running inside the JVM. No defense should be added for `Corners.listener("later")`.

---

## 6. Independently Demonstrated Findings and Reproduction Results

All verification was executed offline against local Maven cache `/Users/farles/.m2/repository` with isolated `HOME`, `TMPDIR`, `user.home`, and `java.io.tmpdir` under `/private/tmp/drive-carbon.HCu8iDFW`:

| Verification Suite / Probe | Pre-Phase 2A.2 Status | Post-Phase 2A.2 Verified Result |
|---|---|---|
| Clean offline 7-module reactor (`mvn -o clean test`) | 487 passed | **492/492 passed** (0 failures, 0 errors, 0 skips) |
| Graphical `DriveWindowIT` (`-Pdrive-simulation`) | 9/10 passed (1 Metal `CVDisplayLink` SIGSEGV; 28 tests) | **4/4 consecutive passes** (**32/32 tests each = 128/128**, 0 crashes, ~25–30 s/run) |
| Python verifier unit suite (`test-verify-drive-evidence.py`) | 19 tamper cases | **6/6 test groups (28/28 tamper corruptions rejected)** |
| Cross-surface CLI replay matrix (`drums1`, `-6`, `-12`, `-24`, `negative`, `invalid`) | 76/76 WAVs identical | **12/12 runs verified, 30/30 cross-surface WAV pairs byte-identical** |
| Second reviewer `challenge.py` (26 evidence mutations) | 15 rejected / 11 accepted | **26/26 rejected** (`ValueError` on every mutation) |
| `Corners depth` (1,023 & 1,024 unrendered `ui.set` on offscreen & window) | `-23.9999997 dB` rendered instead of `-9 dB` | **`-8.99999984 dB` rendered on all 4 combinations**, bit-exact recovery, `droppedCommandCount == 0` |
| `Corners assembly` (`N2` interrupted `SecondaryLoop` mount) | 8 leaked workers, 2 leaked dispatchers, running timer | **0 surviving workers, 0 leaked dispatchers, 0 leaked roots** (`after nested interruption, [], [], []`) |
| `Corners nestedClick` (`N3` `sim.close()` inside `SecondaryLoop` click) | Premature frame disposal & root deletion before click listener | **Outer click mutates `masterMuted=true` while frame & root live; synchronous top-level unwind leaves `displayable=false, rootExists=false, workers=[]`** |
| `Corners cancel` & `Corners fault` (`N5` post-dispatch listener throw / counter-command) | `accepted=false`, missing `dispatched` on release | **`stages={accepted=true}`, `outcome=dispatched_listener_failed` / `recovered_by_fallback` with `dispatched={listeners=2}`** |
| `Rollover` (`N4` throwing close listener + `N6` 2,001 `engine.close()` calls) | Leaked dispatcher (`N4`); evicted `surface_hidden` cleanup (`N6`) | **0 active dispatchers, 0 workers (`panel-close, [], [], true, false`); both `surface_hidden` and `shutdown` retained at `n=1` and `n=2001`** |
| `Storage` (`N8` interrupted `.sim-owner` claim + symlink/swap matrix) | Left 0-byte `.sim-owner`, retry failed | **`exists=false`, tightening of wide empty dir to `rwx------`, `retry success`, 64 parallel claims clean** |
| Safety & port isolation (`62422`, `8766`, user home) | Clean | **Zero listening sockets on `62422`/`8766`, zero production user-dir writes** |

---

## 7. Mixer Command-Delivery Architectural Recommendation

In `MixEngine`, `PreallocatedCommandQueue` is a 1,024-slot lock-free SPSC/MPSC ring (`producerLock` for writers, single audio-clock consumer) intentionally sized for real-time 10 ms audio callbacks where at most a handful of UI gestures occur per callback block. Under Drive's manual simulation clock (`offlineSimulation && !enableLiveTimers`), **no background consumer thread is running**: audio advances strictly when Drive executes `audio.advance` or `measure.capture`.

Consequently:
- Relying on the 1,024-slot ring buffer to hold arbitrarily long unrendered bursts of interactive Drive commands (`ui.set`, `ui.press`/`ui.release`, `ui.click`, `ui.select`) violates the queue's sizing invariant whenever a client performs >1,024 unrendered UI mutations.
- Phase 2A.2's architectural solution — **`MixEngine.drainOfflineCommands()` + `StudioMixerTabPanel.submitOfflineCommand(Runnable)` active strictly under `manualHoldDelivery`** — drains queued commands synchronously on the Swing EDT before and after each offline UI enqueue **without** advancing frames or calling `publishTelemetry()` (preserving last-rendered-block snapshot semantics), while `MixEngine.droppedCommandCount()` asserts zero drops.
- Complementing `submitOfflineCommand`, reconciling `JSlider` state in `applyGiveMeSpaceTelemetry`, `applyMasterTelemetry`, and `BusWidgets.applyTelemetry` whenever `!engine.hasPendingCommands() && !slider.getValueIsAdjusting()` guarantees that Swing readbacks can never silently drift from engine parameter truth.

---

## 8. Ownership Boundary Between Drive and Carbon's Real-Mode Mixer Work

As documented in `docs/MIXER_REALMODE_COMMAND_QUEUE_NOTE.md`, real-mode `StudioMixerTabPanel` (`enableLiveTimers = true`) currently has a separate two-consumer hazard when `outputSession` or `monitorSession` is armed: the 33 ms EDT `uiRefreshTimer` calls `refreshTelemetryUi()` → `engine.flushPendingCommands()` concurrently with the PortAudio / `studio-mixer-offline-clock` render thread calling `drainPendingCommands()`.

**Boundary Decision:**
- **Keep the real-mode two-consumer queue refactor separate (Phase 6 / live mixer milestone) and DO NOT entangle it with Phase 2B.**
- In Drive simulation (`enableLiveTimers = false`, `OfflineStubBackend`, `manualHoldDelivery = true`), Swing EDT + `DriveEngine` is the **sole** producer and consumer (`checkManualClock()` enforces `!outputSession.isArmed() && !monitorSession.isArmed() && SwingUtilities.isEventDispatchThread()`), so `drainOfflineCommands()` is strictly single-threaded and deterministic.
- Adding `hasPendingCommands()` and `droppedCommandCount()` on `MixEngine` in Phase 2A.2 is 100% compatible with — and directly supports — the future real-mode fix (where `refreshTelemetryUi()` will skip `flushPendingCommands()` whenever an output clock is armed).

---

## 9. Application Lifecycle and Shutdown Architectural Recommendation

Phase 2A.1 introduced `CockpitShutdown` and `holds.drained()` to prevent Swing peer disposal or `SimulatorDirectory` deletion while an asynchronous hold release was still executing on the EDT. `N2` and `N3` showed that holds were only one instance of a general invariant:

> **Terminal teardown (`shutdownOnEdt()` + `storage.remove()`) must not execute while the EDT is still inside `DriveSimFixture.mount()` OR inside any `EdtExecutor.call(...)` dispatch.**

Phase 2A.2 enforces this single general invariant directly:
1. **Assembly Quiescence (`DriveSimFixture.mounting`):** If `closeOnEdt()` is invoked reentrantly while `mount()` is on the EDT stack (e.g., via a nested event loop + opener interruption), `closeOnEdt()` latches `closing = true` and throws `"Simulator shutdown pending assembly completion"` without consuming `CockpitShutdown` or deleting `storage`. When `mount()` unwinds into its `finally` block, it invokes `closeOnEdt()` to shut down every published worker, timer, dispatcher, frame, and directory cleanly.
2. **Dispatch Quiescence (`EdtExecutor.drained()` joined in `DriveEngine.holdsDrained()`):** `EdtExecutor` counts active `call(...)` frames and completes `drained` synchronously upon unwinding its top-level `InvocationEvent` once `stopped && activeCalls == 0`. `DriveEngine.holdsDrained()` joins both `holds.drained()` and `edt.drained()`.
3. **Panel Fault Isolation (`StudioMixerTabPanel.close()`):** Each panel resource owner isolates internal callbacks (`handleFocusLost`, `notifyLiveTapState`) from global unregistration (`removeKeyEventDispatcher`, `removeWindowFocusListener`, audio session close) using suppressed-exception aggregation matching `CockpitShutdown.all(...)`.

No broader lifecycle framework or state-machine rewrite is needed.

---

## 10. Native JVM Crash Assessment (`CVDisplayLink` / `MTLLayer`)

### Forensic Evidence from Both Fatal Logs & `libawt_lwawt.dylib` Disassembly
Direct inspection of `/private/tmp/drive21.CILklt5b/final/logs/hs_err_pid54167.log` (9.03 s into `DriveWindowIT`) and `/private/tmp/drive-independent.WTmLe2u3/logs/hs_err_pid56378.log` (11.02 s into `DriveWindowIT`) together with `otool -tvV` disassembly of `/opt/homebrew/Cellar/openjdk/27.0.1.1/libexec/openjdk.jdk/Contents/Home/lib/libawt_lwawt.dylib` establishes the exact mechanism:

1. **Identical Native Call Site:** Both crashes occurred on a non-JVM CoreVideo thread (`CVDisplayLink::runIOThread` → `CVDisplayLink::performIO+0x124` → `_displayLinkCallback` at `libawt_lwawt+0x69c38`, with `lr = libawt_lwawt + 0x69c68`, calling `objc_msgSend(layer, @selector(performSelectorOnMainThread:withObject:waitUntilDone:), ...)`).
2. **Exact Register Proof of Freed `MTLLayer*` (`Use-After-Free`):**
   - `-[MTLLayer createDisplayLink]` (`+0x69c10`) registers `CVDisplayLinkSetOutputCallback(displayLink, _displayLinkCallback, (__bridge void *)self)` with an **unretained** pointer (`self` in `userInfo` / `x5`).
   - In `_displayLinkCallback`, `x19 = x5` (`MTLLayer*`), passed as `x0` into `objc_msgSend`.
   - At `objc_msgSend+0x20` (`0x19b7a0820`), Objective-C loads `x14 = *(uint64_t *)x0` (the object's `isa` header):
     - PID 54167: `x0 = 0x0000000ada2b73c0`, `x14 = 0x35087d2feda5af93`, `x16 = x14 & ISA_MASK = 0x00087d2feda5af90`, `si_addr = 0x00087d2feda5afa0 == x16 + 0x10`.
     - PID 56378: `x0 = 0x00000009f4c4cb40`, `x14 = 0xa46e183c8ee131e1`, `x16 = x14 & ISA_MASK = 0x006e183c8ee131e0`, `si_addr = 0x006e183c8ee131f0 == x16 + 0x10`.
   - In both dumps, `*(uint64_t *)x0` has been overwritten by `libsystem_malloc`'s pointer-mangled free-list linkage because the `MTLLayer` Objective-C object was **already deallocated** while its `CVDisplayLink` IO thread was concurrently invoking `_displayLinkCallback`!
3. **Why OpenJDK 27 `MTLLayer` Races Under Rapid Multi-Window Teardown:**
   - Disassembly of `sun.java2d.metal.MTLLayer.dispose()` (`javap`) shows Java `dispose()` calls `validate(0L)` and `super.dispose()` (`CFRetainedResource.dispose()`), scheduling `CFRelease` on the layer **without** stopping `CVDisplayLink` first.
   - `-[MTLLayer stopDisplayLink]` is only called either after 4 consecutive idle display-link ticks (`displayLinkCount` decrements from 4 to 0, ~33.3 ms at 120 Hz — explaining why `PlainFrames.java` with a 35 ms sleep per frame did not crash!) OR inside `-[MTLLayer dealloc]` (`+0x6a22c`).
   - Meanwhile, `-[MTLLayer blitTexture]` (`+0x6a0c8`) registers `[commandBuf addCompletedHandler:block]` (`___23-[MTLLayer blitTexture]_block_invoke`) which **strongly retains `MTLLayer *self`** (`__Block_object_dispose` calls `objc_release` at `+0x69b80`). When `DriveWindowIT` paints and immediately disposes ~50 windows back-to-back with 0 ms settle delay while a Metal command buffer is in flight, `CFRelease` on the AppKit main thread drops the JNI reference while the Metal completion block still holds the last strong reference; when Metal's background completion queue finishes the command buffer and runs `objc_release(self)`, `-[MTLLayer dealloc]` races concurrently against `CVDisplayLink::performIO`!

### Mitigation Applied & Phase 2B Impact
- **Does NOT block Phase 2B:** Phase 2B mounts **one** long-lived cockpit window (or offscreen simulator), never creating and destroying 50 `JFrame`s per minute in a single JVM.
- **Bounded & Mitigated in Phase 2A.2:**
  1. `StudioFrame.discard()` now stops `renderClock` and calls `setVisible(false)` prior to `super.dispose()`.
  2. `studio-app/pom.xml` now defines the `drive-simulation` profile passing `-Dsun.java2d.metal=false -Dsun.java2d.opengl=true` to Surefire (`CGLLayer` / `CAOpenGLLayer`, verified via disassembly at `libawt_lwawt+0x29b44` to use **zero** `CVDisplayLink` callbacks). Four consecutive 32-test `DriveWindowIT` runs (128 visible tests, >200 window open/dispose cycles) completed with **zero crashes**.

---

## 11. Evidence and Provenance Contract Assessment

### Dispatch Stage Contract for Phase 2B Remote Clients (`N5`)
For Phase 2B MCP clients (`DriveEngine.step` / `sequence` / `run`), the minimum sufficient, non-overengineered outcome contract is:
- `stages.accepted == false` + `error.outcome == "not_started"` (when `code == "cancelled"` or `"edt_timeout"`): **Guaranteed zero application mutation**; safe for a client to retry if desired.
- `stages.accepted == true` + `stages.dispatched` present + `ok == true`: **Dispatched cleanly** (and `stages.observed == true` if an `expect` predicate was supplied).
- `stages.accepted == true` + `ok == false`: **Dispatch reached the EDT authorization gate and entered Swing listeners.** `error.outcome` distinguishes `"dispatched_listener_failed"` (a Swing listener threw after dispatch began), `"recovered_by_fallback"` (`ui.release` listener failed confirmation, hold cleared via adapter fallback — do **not** retry `ui.release`), `"dispatched_unconfirmed"`, and `"in_flight"` (EDT timeout after task start).

### Offline Evidence Verifier Boundary (`N7`)
`scripts/verify-drive-evidence.py` is an **internal-consistency, fixture-conformance, and independent float32 PCM auditor** for `--keep-audio` CLI runs — not a cryptographic attestation of untrusted external files. Phase 2A.2 closes all internal metadata consistency gaps (26/26 `challenge.py` mutations and 28/28 `test-verify-drive-evidence.py` mutations rejected), including closed-form verification of `mixer.separated-stems` baseline 330 Hz / 550 Hz waveforms and `window` vs. `offscreen` manifest provenance.

---

## 12. Ordinary Application Regression Assessment

All shared production classes touched since `5e9fecb` and in Phase 2A.2 were audited for ordinary live-mode (`StudioApp` without `--drive=sim`) impact:
- `MixEngine`: `hasPendingCommands()` and `droppedCommandCount()` are lock-free/zero-allocation reads (`droppedCount++` runs only on the already-failing queue-full branch under `producerLock`). `drainOfflineCommands()` is never called in live mode (`manualHoldDelivery == false`). Real-time `processInterleaved` / `pullMonitorInterleaved` allocation and lock-free paths are 100% untouched.
- `StudioMixerTabPanel`: `submitOfflineCommand(...)` immediately executes `enqueue.run()` when `manualHoldDelivery == false`. Slider reconciliation runs only when `!engine.hasPendingCommands() && !slider.getValueIsAdjusting()`, preventing fader bounce during live user dragging. Fault isolation in `close()` strictly improves ordinary application shutdown resilience.
- `StudioFrame`: Stopping `renderClock` and hiding the window in `discard()` affects only `ownDisposal` simulator frames; normal `StudioApp` shutdown remains unchanged and `StudioAppSmokeTest` (9 tests, including zero-Drive-classload verification) passes 100%.

---

## 13. Findings Considered Overstated or Outside the Intended Contract

1. **Deferred Post-Release Raw Engine Mutation (`Additional F1 / Corners.listener("later")`):** Outside the trust boundary; arbitrary in-process code holding `MixEngine` cannot and should not be policed after synchronous Swing dispatch completes.
2. **Cryptographic Authentication of Local Evidence Directories (`N7` upper bound):** SHA-256 hashes inside `manifest.json` detect accidental corruption and partial writes, not a local user deliberately rewriting both artifacts and `manifest.json`.
3. **2,001 Reentrant `engine.close()` Calls (`N6`):** Artificial stress harness rather than a realistic failure mode, though making `HoldCoordinator.close()` idempotent and retaining active-run `cleanup_complete` entries was trivial and worthwhile.

---

## 14. Additional Defects or Architectural Risks Discovered During Carbon Audit

1. **Cross-Control Command Drop After Slider Burst (Extension of `N1`):** Prior to Phase 2A.2, 1,024 unrendered slider changes also caused a 1,025th `ui.click` (`masterMuteBtn`, bus `mute`/`solo`/`play`/`stop`) or `ui.select` (`giveMeSpaceTargetCombo`) to silently drop its command because `engine.set*(...)` ran *before* `refreshTelemetryUi()` drained the queue. Fixed by routing all interactive controls through `submitOfflineCommand(...)` and covered in `DrivePhysicalHoldTest`.
2. **Permanent UI-to-Engine Slider Desynchronization (Extension of `N1`):** Prior to Phase 2A.2, `StudioMixerTabPanel` never reconciled `JSlider` positions from `MixerTelemetrySnapshot` on `refreshTelemetryUi()`, allowing `assert.ui` to report a stale slider position indefinitely and turning identical-value `ui.set` retries into permanent Swing no-ops (`changed=false`). Fixed and regression-tested.
3. **Top-Level Deferred Close Timing Race (`Extension of N3`):** Completing `EdtExecutor.drained()` after `future.complete(value)` allowed an immediate `System.exit(0)` by a caller right after `engine.step(...)` returned to race ahead of a queued `SwingUtilities.invokeLater(this::close)`. Completing `drained` synchronously upon unwinding `EdtExecutor`'s top-level `InvocationEvent` (prior to `future.complete(value)`) guarantees deferred `DriveSimFixture` teardown finishes before `engine.step(...)` returns to off-EDT callers.

---

## 15. Explicit Phase 2B Readiness Recommendation

### **GO**

With Phase 2A.2 applied and verified in the working tree, the Studio Drive execution, lifecycle, recovery, storage, and evidence surface meets every prerequisite to begin **Phase 2B (Loopback HTTP MCP Endpoint + `StdioBridge`)** immediately.

---

## 16. Phase 2A.2 Remediation Summary & Commit Boundaries

All four Phase 2A.2 milestones have been implemented and verified in the working tree (ready to commit as a single Phase 2A.2 commit or along the four logical boundaries below, with **no push**):

| Milestone | Findings Addressed | Modified Files | Verification / Acceptance Status | Mandatory Before 2B? |
|---|---|---|---|---|
| **M1 — Offline Mixer Command Delivery, Slider Sync & Fault-Isolated Close** | `N1` (+ cross-control & slider sync), `N4` | `MixEngine.java`, `StudioMixerTabPanel.java`, `DrivePhysicalHoldTest.java`, `DriveWindowIT.java` | **Verified** — 0 dropped commands across 1,024 & 4,096 bursts on both surfaces, `-9.0 dB` exact PCM, 0 leaked dispatchers on throwing `close()` | **Yes (Completed)** |
| **M2 — Unified Assembly & Active-EDT-Dispatch Quiescence + Claim Hygiene** | `N2`, `N3`, `N8` | `EdtExecutor.java`, `DriveEngine.java`, `DriveSimFixture.java`, `SimulatorDirectory.java`, `DriveSimLauncherIsolationTest.java`, `DriveWindowIT.java` | **Verified** — 0 leaked workers/dispatchers/roots under interrupted `SecondaryLoop` mount, nested-click `close()`, and interrupted `.sim-owner` claim | **Completed** |
| **M3 — Truthful Dispatch Stages, Run-Scoped Cleanup Retention & Verifier Hardening** | `N5`, `N6`, `N7` | `OperationExecutor.java`, `HoldCoordinator.java`, `ExecutionJournal.java`, `scripts/verify-drive-evidence.py`, `scripts/test-verify-drive-evidence.py`, `DriveRecoveryTest.java` | **Verified** — `accepted=true` + accurate `outcome` on post-dispatch faults, `cleanup_complete` retained across 2,001 `close()`/evictions, 26/26 `challenge.py` & 28/28 unit tamper cases rejected | **Yes for `N5` (All Completed)** |
| **M4 — Graphical Multi-Window Teardown Stability (`CGLLayer` + Pre-Dispose Timer Stop)** | OpenJDK 27 Metal `CVDisplayLink` UAF | `StudioFrame.java`, `studio-app/pom.xml` | **Verified** — 4/4 consecutive `DriveWindowIT` runs (128/128 visible tests), 0 crashes | **Completed** |
