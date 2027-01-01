# Studio Drive Phase 1 — independent adversarial review

**Recommendation — NO-GO for Phase 2 as currently implemented.**

The core design is sound, and the first UI-to-PCM demonstration is genuine. I independently reproduced the claimed audio results. However, I also reproduced failures involving stuck holds, cross-client ownership, lost failure reports, simulator resource leaks, contaminated fixtures and false-positive audio verification.

These problems become substantially more consequential when Drive operates inside a long-lived application with multiple MCP clients.

I recommend a focused **Phase 1.1 hardening and refactoring pass** before adding the MCP endpoint.

## 1. Review scope and independent verification

Reviewed branch `studio-drive`, HEAD `b661331`, against `f0180c4`.

- All five commits and the complete 61-file diff, comprising 8,485 additions and 8 deletions.
- `STUDIO_DRIVE_PHASE1_HANDOFF.md`, `STUDIO_DRIVE_PLAN.md`, the original `HANDOFF_FABLE_STUDIO_DRIVE.md` and the mixer command-queue note.
- Production implementation, tests, scenario definitions, fixture definitions, runner and relevant existing application lifecycle and mixer code.

I used temporary, in-memory Java probes to exercise additional failure cases without editing production sources.

### Verification results

| Check | Independent result |
|---|---|
| Baseline at `f0180c4` | **357 passed** |
| HEAD clean Maven suite | **432 passed**, zero failures, errors or skips |
| Drive core repeats | **10/10 passed** |
| Application Drive repeats | **5/5 passed** |
| Drums Only CLI | Passed, exit 0 |
| Depth −6, −12, −24 dB | Passed at all three values |
| Wrong-bus negative | Failed at `rest-intact`, exclusively `model.right` |
| Invalid depth −6.05 | `invalid_parameter`, exit 2, zero dispatched steps |
| Missing scenario | Exit 2 |
| Independent artifact and PCM hash verification | Passed |
| Fresh-JVM capture determinism | Passed |
| Depth WAV byte equality | Passed |
| User-directory modification check during CLI runs | No changes detected |
| Existing test modifications | None |
| Mixer production diff | 37 additions, tagging only |
| Git working tree after review | Clean |

I also independently disconnected the target listener on an in-memory production panel and counteracted the hold command through a test listener. The scenarios failed at `engine-all` and `engine-held`, respectively.

**The handoff's positive results are reproducible. Its conclusions about architectural readiness are too optimistic.**

## 2. Demonstrated defects, prioritized

Severity reflects the consequences for the intended persistent simulator and MCP integration.

| ID | Severity | Finding |
|---|---|---|
| D1 | **P0** | A timed-out release can permanently strand a hold |
| D2 | **P0** | Interactive ownership is shared across clients |
| D3 | **P1** | An in-flight timeout can destroy the entire run report |
| D4 | **P1** | Simulator teardown leaks application resources |
| D5 | **P1** | Fixture loading does not establish a reproducible baseline |
| D6 | **P1** | Audio verification misses ramp corruption and other false positives |
| D7 | **P1** | Run identifiers collide and evidence can become misleading |
| D8 | **P1** | Journals cannot faithfully replay interactive operations |
| D9 | **P1** | Lease recovery can be delayed and reported incorrectly |
| D10 | **P2** | Assertions, expectations and resource bounds have enforcement gaps |

### D1 — P0 — Release timeout permanently strands Give Me Space

**Demonstrated on the actual mixer panel, including rendered PCM.**

Sources:

- [DriveEngine.java:529–549](../studio-drive/src/main/java/com/studio/drive/DriveEngine.java#L529)
- [DriveEngine.java:865–930](../studio-drive/src/main/java/com/studio/drive/DriveEngine.java#L865)
- [EdtExecutor.java:114–143](../studio-drive/src/main/java/com/studio/drive/ui/EdtExecutor.java#L114)

An ordinary `ui.release` uses the cancellable EDT execution path. When it times out before starting, the release is correctly cancelled.

Unfortunately, `releaseHold()` then removes the hold record for every error except `busy`. Removing that record also cancels the lease timer.

**Reproduction**

1. Configure a 150 ms EDT timeout and a 650 ms lease.
2. Load the separated-stems fixture.
3. Press Give Me Space and render through the attack.
4. Block the EDT using a latch.
5. Request release and allow it to time out.
6. Unblock the EDT, wait past lease expiry, retry release and render another two seconds.

Observed results:

| Observation | Result |
|---|---|
| First release | `edt_timeout`, `not_started` |
| Registry after lease expiry | `holds=[]` |
| Engine degraded | `false` |
| Retried release | `hold_not_owned` |
| Mixer held state | `true` |
| Subsequent drum attenuation | **−12.00 dB** |
| Panel held after `DriveEngine.close()` | `true` |

This is the most serious defect in Phase 1. Drive loses its ability to recover a control that it actually pressed.

I also reproduced a related failure where an additional mouse listener threw after the first listener applied the hold. Drive returned `internal_error`, retained no ownership record and left the control held.

**Recommended fix**

Implement an explicit hold lifecycle covering pressing, held, release pending, released and recovery failure. Retain ownership until release succeeds or a verified fallback completes. Route owned releases through a recovery-capable path, including explicit releases. Prevent new conflicting actions while cleanup remains unresolved.

Add adversarial regression tests for pre-start timeout, in-flight timeout, interruption, listener exceptions, failed fallback and shutdown.

### D2 — P0 — Interactive ownership is effectively global

**Demonstrated.**

Sources:

- `DriveEngine.java:147, 188–198, 244–250, 367–369, 475–484, 510–537`
- `DriveEngineInteractiveTest.java:59–74`

Every interactive call shares this context:

```java
private final Context interactive =
        new Context("interactive", "local", true, null);
```

The supplied actor changes the journal attribution. It does not change ownership.

I executed the following operations against one engine:

| Operation | Result |
|---|---|
| Actor A presses `toy.hold` | Success |
| Actor B releases `toy.hold` | **Success** |
| Original hold remains active | No |

The existing test named `aHoldCanBeReleasedOnlyByItsOwnerAndARunRefusesToStartOverOne` never attempts release from another actor.

The same problem affects captures. I created `baseline` as client A, then ran a client B sequence that successfully verified a −12 dB change against A's capture. B's report contained only its own `held` capture.

There is also no ownership protection against an existing human mouse hold. On the production panel, I set the existing button-held state, executed a Drive press and release, and observed that the preexisting hold was cleared.

Relevant production code is `StudioMixerTabPanel.java:628–657, 1016–1029`. The adapter's orphan fallback at `MixerDriveAdapter.java:122–125` calls `handleFocusLost()`, which clears both button and keyboard holds.

**Recommended fix**

Introduce an engine-issued client identity separate from the descriptive actor. Scope holds, captures, notices and disconnect cleanup to that identity. Require an explicit owner for interactive operations.

Give automated holds distinct provenance in the application or refuse to acquire an already-held control. Preserve unrelated physical input during cleanup.

This decision should precede MCP implementation. The approved plan currently describes a sessionless protocol alongside session-specific release behavior. Those requirements need a consistent application-level ownership model.

### D3 — P1 — Timeout recovery can discard the failure report

**Demonstrated with both scenarios and sequences.**

Sources:

- `DriveEngine.java:201–217, 226–252, 1042–1052`
- `ScenarioRunner.java:40–68, 150–167`

I blocked the press listener after it started and kept it blocked through the EDT timeout and cleanup interval.

The engine correctly identified the initial `edt_timeout` with `in_flight`. Cleanup was queued. However, finalization subsequently called:

```java
report.finish(framePosition());
```

That call attempted another EDT operation, which threw `busy`.

The caller received an exception instead of a `RunReport`. The original timeout, cleanup status and failure evidence were inaccessible through the normal return path.

After unblocking the EDT, the late release succeeded in this experiment. The journal still contained `cleanup=pending` without a corresponding cleanup-completion event.

**Recommended fix**

Make report finalization independent of EDT availability. Use the last confirmed frame or an explicitly unavailable frame. Preserve the original failure, record cleanup separately and journal the eventual outcome of deferred cleanup.

Test the complete runner lifecycle under a stuck EDT. The existing executor-level tests establish only part of this guarantee.

### D4 — P1 — Closing a simulator leaks application workers

**Demonstrated in a single JVM.**

Sources:

- [DriveSimFixture.java:134–156](../studio-app/src/main/java/com/studio/app/drive/DriveSimFixture.java#L134)
- `StudioApp.java:647–677, 1024–1033`
- `StudioFrame.java:206–221`
- `PromptRoulettePanel.java:193–209, 1149–1159`
- `RealLoopsTabPanel.java:756–760`

`DriveSimFixture.close()` calls `runtime.shutdownAll()`.

The standard window shutdown and existing screenshot implementation additionally close the performance, roulette and Real Loops panels. The Drive fixture omits those steps.

I repeatedly assembled and closed three fresh simulated application fixtures.

| Closed fixtures | `roulette-io` | `real-loops-io` | `studio-wav-looper` |
|---:|---:|---:|---:|
| 0 | 0 | 0 | 0 |
| 1 | 1 | 1 | 1 |
| 2 | 2 | 2 | 2 |
| 3 | 3 | 3 | 3 |

All nine workers remained alive after an additional second. The fixture directories were successfully deleted.

The roulette panel also starts a repeating Swing timer that its own `close()` stops.

Fresh-JVM CLI execution masks these lifecycle failures through `System.exit()`.

**Recommended fix**

Centralize complete application teardown so offscreen fixtures and windows share an authoritative, idempotent lifecycle. Perform Swing cleanup on the EDT, stop workers and timers, await termination within a bound, and report incomplete cleanup.

Add a repeated assemble/run/close test with thread-count assertions and diagnostics for surviving resources.

### D5 — P1 — Fixture loading does not isolate mixer state

**Demonstrated on the assembled application.**

Sources:

- `drive/fixtures/mixer.separated-stems.json:5–8`
- `MixerDriveAdapter.java:101–120`
- `StudioMixerTabPanel.java:513–525`
- `DriveEngine.java:567–595`

The fixture loads two sources and starts them. It does not restore the complete mixer configuration.

**Reproduction A — previous scenario contaminates the next**

1. Run the depth scenario at −6 dB.
2. Run the ordinary Drums Only scenario on the same engine.

The second scenario failed at `drums-ducked`, measuring −6 dB instead of −12 dB.

**Reproduction B — altered ramps go unnoticed**

Set attack to 50 ms and release to 100 ms through the actual sliders. Run the ordinary scenario.

It passed all assertions despite using radically different timing from the intended 500 ms attack and 1,000 ms release.

**Reproduction C — sequence repeatability depends on starting state**

After establishing a clean baseline, I repeated this sequence twice on the real mixer:

```text
press → advance 12,000 → capture 36,000 → release
```

Both sequences advanced exactly one source-loop duration.

| Execution | Captured drum RMS |
|---|---:|
| First | −25.593 dB |
| Second | −27.010 dB |

The PCM hashes differed. The release command was still pending at the start of the second gesture.

This is deterministic state dependence, rather than random DSP behavior. The current toy test uses an instantaneous envelope and cannot expose it.

I also confirmed that `audio.advance` can move the clock while `status.cleanStart` remains `true` (`DriveEngine.java:452–459`).

**Recommended fix**

Define two explicit contracts:

- A reviewed scenario begins from a validated, reproducible fixture baseline.
- An interactive sequence continues existing state and records its starting conditions.

Fixture reset must cover sources, transport, gains, mute/solo, monitoring, Give Me Space configuration, envelope state and relevant pending commands. Establish a new fixture generation and invalidate incompatible captures.

Test scenario permutations, fixture reload after failure and repeated real-mixer gestures with fully specified recovery periods.

### D6 — P1 — Several audio corruptions produce passing scenarios

**Demonstrated through an in-memory audio-probe wrapper around the real mixer.**

Sources:

- `drive/scenarios/mixer-give-me-space-drums-only.json:20–36`
- `drive/scenarios/mixer-give-me-space-depth.json:17–30`
- `DriveEngine.java:633–655, 699–766`
- `docs/HANDOFF_FABLE_STUDIO_DRIVE.md:109–111, 157`

The scenarios advance through the entire attack and release without retaining or checking that PCM.

I injected controlled faults into the rendered samples returned by the probe.

| Injected fault | Scenario outcome |
|---|---|
| Silence `monitor.left` for the first 100 ms of attack and release | **Passed** |
| Invert the polarity of the entire held drum channel | **Passed** |
| Silence `monitor.left` for 100 ms during the held capture | Failed correctly |
| Start the depth scenario with drum monitoring muted | **Passed** |

The last case produced a baseline `monitor.left` level of −200 dB. The depth variant checks baseline audibility only on the two model channels, so its monitor equality assertion can be vacuous.

The polarity inversion passes because the ducked channel is checked only through an RMS ratio.

#### Independent check of the unmodified mixer

I separately captured the actual ramps and compared every drum sample against an independently computed linear-in-decibels envelope.

| Window | Maximum absolute sample error |
|---|---:|
| Attack | `1.63 × 10⁻⁸` |
| Held | `5.50 × 10⁻⁹` |
| Release | `1.85 × 10⁻⁸` |
| Tail | `0` |

The pad and both monitor channels remained bit-identical throughout.

**The current mixer performed correctly. The Drive scenario does not protect that behavior adequately.**

Existing `GiveMeSpaceTest.java` provides useful direct-engine envelope coverage. Drive still needs independent end-to-end verification connecting the UI configuration to that behavior.

**Recommended fix**

Capture the attack and release under the same phase-aligned clock. Compare unaffected taps throughout. Verify the ducked waveform against the expected gain trajectory, including polarity, timing, continuity and a recovered tail.

Require all four baseline taps to be audible in both positive scenarios. Add injected transient, polarity and incorrect-duration negatives.

### D7 — P1 — Run identity and evidence integrity are insufficient

**Demonstrated across independently launched JVMs.**

Sources:

- `DriveEngine.java:1054–1057`
- `DriveScenarioMain.java:115–129`
- `EvidenceWriter.java:55–100, 146–152`
- `RunReport.java:87–89, 220–261`

The CLI generates unique-looking evidence directory names. The manifest uses an independent, per-engine counter.

My separate runs produced the following results:

| Evidence directory suffix | Manifest `runId` |
|---|---|
| `drums-only-9e7e62` | `mixer.give-me-space.drums-only-1` |
| `drums-only-882548` | `mixer.give-me-space.drums-only-1` |
| `depth-0d5aee` | `mixer.give-me-space.depth-1` |
| `depth-e66e73` | `mixer.give-me-space.depth-1` |

Different parameterizations and failed runs also reused the same IDs.

Additional demonstrated problems:

- Writing a successful report into a previously failed evidence directory leaves the old `failure.png` and failure-state files present.
- Reusing a capture name silently overwrites the previous capture.
- Mutating a returned step result changes the engine's existing journal entry.
- Mutating a returned capture's sample array changes the outcome of a subsequent comparison against that capture.

The WAV file hashes and per-channel sample hashes themselves were correct in every independently checked fresh run.

**Recommended fix**

Generate one globally unique run ID per execution and propagate it consistently. Use create-exclusive evidence directories, write into staging, publish completed evidence atomically, and reject unintended overwrites.

Make report and journal snapshots immutable. Give captures stable identities, preserve producing-step references and prohibit ambiguous capture-name reuse.

### D8 — P1 — The journal does not satisfy the replay contract

**Demonstrated.**

Sources:

- `DriveEngine.java:406–465, 1072–1089`
- `EvidenceWriter.java:59–69`
- `ScenarioParser.java:106–115`
- `docs/STUDIO_DRIVE_PLAN.md:188, 398`

The journal records operation results but omits essential requested inputs.

For example, a successful `ui.select` records the resulting value under `stages.dispatched.value`. It does not preserve the requested `option` in a replayable step.

Other missing information includes complete predicates, requested numeric values, capture references, assertion operands and reliable correlation between commands and late events.

I serialized an executed sequence and submitted it to `ScenarioParser.parseSequence()`.

It failed with:

```text
invalid_scenario
Step 'sequence-1' (ui.select): missing 'option'
```

The problem extends beyond direct parsing. Some input information is lost altogether, so a converter cannot reliably recover the original intent.

**Recommended fix**

Record a versioned event containing:

- Instance, client, run and operation identities.
- The complete resolved input step, including `expect`.
- Actor and execution block.
- Start/end frame and monotonic timing.
- Dispatch, observation, assertion and cleanup results.
- Correlated late-completion events.

Preserve replayable commands separately from diagnostic metadata. Add an actual record → serialize → parse → fresh replay test comparing final state and PCM hashes.

This should be completed before MCP adopts the journal format.

### D9 — P1 — Lease recovery can be delayed and falsely reported

**Demonstrated.**

Sources:

- `DriveEngine.java:658–686, 877–895, 933–947, 1092–1108`
- `HoldRegistry.java:66–85, 99–114`

Two separate problems exist.

**Lease starvation.** I acquired a 120 ms hold and immediately started a 550 ms `await` for that hold to become false.

The wait retained `opLock`. The lease timer also needed `opLock`. At 320 ms, the hold remained active with zero remaining lease time. The wait eventually timed out, and only then did the lease release execute.

**False release notice.** I blocked the EDT across lease expiry. The journal recorded `cleanup=pending` and `ok=false`. Meanwhile, the notice claimed that the hold had been released automatically.

There is also a demonstrable stale-component issue. Replacing a held component with another component carrying the same ID causes release to reach the replacement. Drive reports success while the original remains held.

**Recommended fix**

Allow cancellation and lease recovery to progress independently of long-running waits. Bind holds to a component instance or mount generation. Keep pending cleanup observable until its actual completion, and emit notices reflecting the confirmed outcome.

### D10 — P2 — Additional false positives and contract gaps

I reproduced the following using the existing toy application and small test adapters.

| Defect | Demonstration | Source |
|---|---|---|
| Ambiguous assertions | Two labels with the same ID and different text. `assert.ui` passes against the first. | `UiDriver.java:84–90`, `DriveEngine.java:779–805` |
| Hidden assertions | A label or button on an unselected tab satisfies `assert.ui`. | `DriveEngine.java:781–805` |
| Ignored expectation | `ui.releaseOwnedHolds` with a contradictory `expect` still passes. | `DriveEngine.java:472–485` |
| Ignored expectation timeout | A declared 1,000 ms expectation fails after approximately 2 ms despite the condition becoming true at 200 ms. | `ScenarioOps.java:161–179`, `DriveEngine.java:554–564` |
| Incorrect clock acceptance | A scenario requiring `wall` passes with a manifest declaring `drive`. | `DriveEngine.java:960–970` |
| Aggregate audio limit absent | A sequence advancing 1,440,001 frames succeeds. | `DriveEngine.java:226–245, 622–626` |
| Partial execution before invalid input | A valid click executes before a subsequent invalid slider value is rejected. | `ScenarioRunner.java:71–94` |
| Invalid PCM can verify | A malformed probe returned NaN and undersized buffers. A −120 dB residual assertion passed with a reported −200 dB residual. | `Capture.java:10–18`, `PcmStats.java:37–42, 72–85` |
| Screenshot redaction absent | A synthetic personal path was removed from JSON, while `failure.png` remained pixel-identical to the unredacted component. | `EvidenceWriter.java:75–78`, `UiCapture.java:23–35` |

These warrant centralized validation, exact predicate semantics, aggregate execution budgets and explicit evidence-redaction rules.

## 3. Architectural risks requiring attention

These are distinct from the reproduced defects above. Their conditions exist in the source, but I did not demonstrate the corresponding real-world incident.

### Simulator isolation remains incomplete — high risk

The two known shared profile directories remain in `StudioApp.java:521–524, 617–619`.

There is an additional derived path worth accounting for. `Fm9WorkbenchController.java:393–397` locates the scene-remote configuration relative to the parent of the FX profile directory. A simulator profile directory directly under the system temporary directory therefore also shares the scene-remote file.

`StudioFrame.java:134–140` still obtains window bounds from the default data directory.

I observed no modifications to the three monitored user directories during the CLI verification. That check cannot establish the absence of reads, shared temporary state or future delayed writes.

**Recommendation:** Inject a single simulator-owned data root through the entire assembly, including derived stores. Exercise isolation with sentinel files, two concurrent simulators, delayed startup tasks and shutdown checks.

### Clock ownership relies on a caller-supplied boolean — high risk

`StudioDriveHost.java:28–36` unconditionally constructs an adapter with `driveOwnsClock=true`.

`MixerDriveAdapter.java:187–193` checks whether hardware outputs are armed. A disarmed real mixer can still have an active preview clock.

The current fixture is correctly constructed in fake mode. An incorrect future host binding could introduce a second renderer.

**Recommendation:** Establish clock ownership as a capability supplied exclusively by the simulator assembly. Reject incompatible runtimes at construction.

The preexisting real-mode mixer queue race should remain with Carbon as decided in D3.

### Resource exhaustion and UI responsiveness — high risk

The current 30-second audio bound applies to each individual operation. A 32-step sequence could request 960 seconds of rendering.

Four float32 channels retained for that duration represent approximately 703 MiB of raw PCM, before additional arrays, reports, hashing or serialization.

Rendering also runs on the EDT. There is no complete execution deadline or cooperative cancellation mechanism spanning all steps.

**Recommendation:** Enforce aggregate audio, memory, operation-count and wall-time budgets inside the engine. Preserve single-threaded clock ownership while chunking long rendering work and providing cancellation checkpoints.

### Windowed interaction introduces additional ownership paths — medium risk

Synthetic mouse dispatch is appropriate for the current offscreen regression tier. It reaches the production listeners, which is valuable.

A window introduces focus events, user interaction, tab changes, modal dialogs and component replacement. These can invalidate the registry's assumptions without passing through Drive.

The existing visibility and modality checks do not establish all those behaviors.

**Recommendation:** Retain offscreen regression coverage and add a separately identified windowed verification tier. Do not claim physical mouse, keyboard or focus-path verification from the offscreen results.

### Timing-sensitive tests have synchronization weaknesses — medium risk

`DriveEngineInteractiveTest.java:37–46` observes a toy engine field that is not volatile and then immediately expects the lease notice. The EDT release and the scheduler's subsequent notice insertion are separate events.

All ten repeats passed here. The ordering remains vulnerable to scheduling differences.

Use latches, condition-based synchronization or explicit completion futures for these tests.

## 4. Should DriveEngine be refactored before Phase 2?

**Yes. I would require a focused refactor before committing the MCP interface.**

The problem is the number of independent responsibilities concentrated in its 1,109 lines.

| Responsibility | Current location |
|---|---|
| Configuration and composition | Lines 63–184 |
| Interactive client context | 121–150, 188–198 |
| Run orchestration and sequencing | 200–254 |
| Status, observations and notices | 256–346 |
| Shutdown | 348–363 |
| Runner adaptation and journaling | 371–467 |
| Swing action execution | 469–565 |
| Fixture loading and adapter dispatch | 567–615 |
| Audio rendering and capture management | 617–656 |
| Waiting and deadlines | 658–687 |
| Assertions and predicates | 689–833 |
| Hold recovery | 859–956 |
| Requirements, identity and storage | 958–1109 |

The defects expose the consequences of that concentration. Hold recovery depends on operation locking, timeout handling, event recording, component resolution and journal semantics. Changing one behavior requires understanding several distant methods.

### Recommended structure

```text
DriveEngine
    ├── OperationExecutor
    │     ├── UiDriver / EdtExecutor
    │     ├── FixtureLoader
    │     └── AudioProbe / CaptureStore
    ├── HoldCoordinator
    ├── ClientContext
    ├── AssertionEvaluator
    ├── ExecutionJournal
    └── ScenarioRunner / RunReport
```

Keep `DriveEngine` as the public facade. Preserve the single validated operation path shared by JUnit, CLI, scenarios and interactive clients.

The highest-value extractions are:

1. **HoldCoordinator** — ownership, component identity, lease timing, pending recovery and shutdown.
2. **ClientContext** — client-scoped captures, notices and fixture generations.
3. **ExecutionJournal** — immutable commands, results, identities and late events.
4. **AssertionEvaluator** — predicate evaluation and PCM verification.
5. **FixtureLoader** — complete baseline establishment and validation.

Keep the existing Maven module and application adapter boundary. There is no justification for a new framework, additional Maven modules or a generic plugin system.

### Architectural decisions I would retain

- Stable Swing client properties and semantic IDs.
- A protocol-independent core.
- Application-specific adapters in `studio-app`.
- Actual listener dispatch for standard and custom controls.
- Separate UI, domain, audio and assertion evidence.
- The `completed_unverified` result.
- The distinction between dispatched, observed and verified.
- Explicit simulation and offscreen evidence labels.
- The model-free regression runner.
- The decoy-engine honesty tests and wrong-bus negative.

These are strong foundations. The implementation does not need a rewrite.

## 5. Recommended path to approval

<proposed_plan>
# Studio Drive Phase 1.1 hardening

## Milestone 1 — Ownership and recovery

- Extract the hold coordinator and establish client-scoped ownership.
- Preserve unresolved holds through all timeout and exception paths.
- Support explicit disconnect cleanup independently of lease expiry.
- Ensure failure reports survive an unavailable EDT.
- Test ownership collisions, stale replacement controls, blocked releases, interrupted presses, late cleanup and existing human holds.

**Exit criterion:** No recoverable failure leaves an untracked hold. Every unresolved recovery is visible, and conflicting operations remain blocked.

## Milestone 2 — Simulator lifecycle and reproducibility

- Establish complete, idempotent simulator teardown with bounded worker termination.
- Isolate profile, scene-remote and application data paths.
- Define and validate complete fixture baseline semantics.
- Add fixture generations and invalidate incompatible captures.
- Test repeated assembly, scenario permutations, dirty-state recovery and simultaneous simulator isolation.

**Exit criterion:** Twenty assemble/run/close cycles leave no accumulating application workers. Reviewed scenarios produce equivalent results regardless of previously executed scenarios.

## Milestone 3 — Evidence and execution contracts

- Introduce globally unique run identifiers and immutable command/result records.
- Implement replayable journals with explicit operation correlation.
- Publish evidence exclusively and atomically.
- Enforce client-scoped capture ownership, aggregate budgets, strict predicates, clock requirements and PCM validity.
- Define screenshot redaction and sensitive-content handling before remote access.

**Exit criterion:** A recorded interactive workflow replays on a fresh fixture with equivalent verified results and PCM hashes. All evidence inputs and artifacts have traceable provenance.

## Milestone 4 — Strengthen the audio demonstration

- Capture attack, plateau, release and tail.
- Verify phase-aligned monitor and pad samples throughout.
- Verify the actual drum gain trajectory against an independent reference.
- Require nonzero baseline energy on all four taps.
- Add transient dropout, polarity inversion, silent-monitor and incorrect-envelope negatives.

**Exit criterion:** Each injected defect fails at its intended assertion, while the unmodified mixer continues to pass.

## Final gate

Run the complete Maven suite, the existing repeat checks and all new adversarial regressions. Confirm a clean working tree and independently verify fresh-JVM evidence.

Proceed to the isolated window launcher and MCP integration only after these gates pass. Preserve the existing real-mode mixer workstream and defer unrelated musical research functionality.
</proposed_plan>

## Final judgment

| Area | Assessment |
|---|---|
| Fundamental architecture | **Approve** |
| Fresh-JVM regression demonstration | **Approve** |
| Current steady-state PCM evidence | **Approve** |
| Complete gesture verification | **Incomplete** |
| Persistent simulator lifecycle | **Reject pending fixes** |
| Interactive ownership and recovery | **Reject pending fixes** |
| Replay and evidence integrity | **Reject pending fixes** |
| Phase 2 MCP integration | **NO-GO** |

The most important result of this review is that a fully green 432-test suite coexists with a reproducible, permanently stranded Give Me Space hold.

I would fix that class of failure before giving an agent persistent control of the application.

No production code was modified, no Phase 2 implementation was started, and no hardware, model or MCP session was used.
