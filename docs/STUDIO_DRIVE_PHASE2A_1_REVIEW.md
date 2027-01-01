# Studio Drive Phase 2A.1 independent adversarial review

**NO-GO for Phase 2B** · 1 January 2027 · `studio-drive` at `d500bac`

The original 512-pair stuck release is fixed on both surfaces. The application rendered exactly the expected PCM in all six positive runs per surface. The clean reactor passed 487 tests. All 76 corresponding WAV files matched byte for byte.

**Valid interactive calls can still silently lose an audio change.** After 1,024 depth changes, setting −9 dB succeeded, the UI assertion passed and the drums rendered at −24 dB. Asking for −9 again did nothing. I also reproduced the handoff's native display-link crash. In separate injected cases, interrupted assembly outlived its rollback, a click changed the mixer after successful disposal, a panel retained its global dispatcher, and saved evidence lost a completed release.

The depth failure and the graphical suite crash require no additional review listener. The injected failures test the guarantees that would protect a long-lived host during cancellation, faults and teardown. Keep the existing application architecture. Resolve the execution, lifecycle and reporting failures below and establish a reliable graphical configuration before connecting clients.

## Scope and chain of evidence

I inspected the original working tree and log before testing. `git status --porcelain=v2 -b` showed no changes, `studio-drive` at `d500bac` and `+0 -0` relative to the local `origin/studio-drive` ref. `git rev-list --count 5e9fecb..HEAD` returned 11. The local remote-tracking ref already named HEAD. That confirms the history, but cannot establish the owner's “nothing pushed” assertion. I made no network Git query, commit or push.

| Landmark | Full Git object |
|---|---|
| Phase 1.1 baseline | `b08fc8ef609c108abb89751dcd573f8703e56fbd` |
| Phase 2A code | `f739c7d19c18cd7057e9ea2134d55985753b3b20` |
| Diff base, Phase 2A handoff | `5e9fecb68d09be93890c4782fa23cb1d6957b228` |
| Defect specification | `511cef565a8727164c821db5ff884968b15d2b08` |
| Verified implementation | `f643bd1035b9a98b9853668d1a1cac66851877fb` |
| Clean build and evidence stamp | `d500bac0d2cfd127bf0b39cee343ca5b11ced84c` |

I read the [plan](STUDIO_DRIVE_PLAN.md), [first review](STUDIO_DRIVE_PHASE1_REVIEW.md), [authoritative Phase 1.1 contract](STUDIO_DRIVE_PHASE1_1_HANDOFF.md), [2A handoff](STUDIO_DRIVE_PHASE2A_HANDOFF.md), [original F1–F11 review](STUDIO_DRIVE_PHASE2A_REVIEW.md), [remediation claims](STUDIO_DRIVE_PHASE2A_1_HANDOFF.md) and [Carbon's note](MIXER_REALMODE_COMMAND_QUEUE_NOTE.md). The original review still hashes to `534b5968c589d5b65633d2b7fc445af5b07542ba30c2300020f7eebbb3557e19`.

I reviewed the entire net diff from `5e9fecb`, 28 files, 2,336 additions and 218 deletions. Between the two documentation commits the implementation commits in order are `b5323ff`, `e31a50f`, `d7b27d9`, `b16cf13`, `36695ec`, `c3d6bf2`, `60aa51b`, `a7fd9fc` and `f643bd1`. Only the remediation handoff differs between the verified implementation and HEAD. Source locations below refer to HEAD in [app](../studio-app/src/main/java/com/studio/app/), [app/drive](../studio-app/src/main/java/com/studio/app/drive/), [core](../studio-drive/src/main/java/com/studio/drive/), [mixer](../studio-mixer/src/main/java/com/studio/mixer/) and [scripts](../scripts/).

I used a clean local clone of the inspected tip for all builds and JVMs. The audit directory is `/private/tmp/drive-independent.WTmLe2u3`. I inspected both earlier audit trees and adapted selected harnesses in fresh copies. I added independent Java and Python probes and inspected the generated artifacts. Earlier measurements count only as historical evidence. This document is the only repository addition. No implementation or permanent test edits.

## Resolution matrix

Each status applies to the named original failure. The sections below give the separate limits of the corrections and the evidence for new failures.

| ID and original failure | Change and required invariant | Independent challenge, result and remaining limit | Status |
|---|---|---|---|
| F1 P0 · A successful release stranded −12 dB | The manual panel drains before and after the aggregate input edge. The adapter checks the latch after dispatch and fallback. Retire only a confirmed release. | Eight fresh pair bursts, ordinary overlap, expiry, disconnect, shutdown, failed fallback and retry recovered all taps. Synchronous counter-command detected. No protection against a new, privileged later write. Other commands can still overflow, N1. | **Resolved** for the original release |
| F2 P1 · Close deleted an unclaimed replacement | Pinned parent, root and marker, identity and nonce checks, relative traversal and empty-directory removal confine destructive cleanup. | Replacement and redirection before and during cleanup preserved the foreign sentinels. Ordinary contents inside a valid claim are disposable. Creation is weaker, N8. | **Resolved** for replacement deletion |
| F3 P1 · Nested cancellation orphaned an outer press | `HoldCoordinator` defers the shared release until outer dispatch exits, including exceptions. | Nested disconnect before the original listener, then delay and throw after it. Pending owner throughout, one completion, zero residual, successful next gesture. Other dispatch types lack this guard, N3. | **Resolved** |
| F4 P1 · Another client could end a gesture | Writer checks use the issued context through the gesture. Safety cleanup remains independent. | Identical labels, every writer category, reads, release-all and operator loss tested. No foreign mutation. Outside a gesture the cockpit is shared. | **Resolved** |
| F5 P1 · Revoked queued work still ran | Dispatch guards precede UI mutations, generation changes and every render block. Already dispatched work must remain distinguishable. | Seven blocked operations cancelled without mutation. Partial capture reported the confirmed prefix. A listener exception after a real mutation falsely reported nonacceptance, N5. | **Partially resolved** |
| F6 P1 · Failed assembly and shutdown leaked resources | Assembly acquires rollback actions. Independent teardown actions share terminal failure. | Both original dispatcher faults corrected. Interruption during a nested mount leaked eight workers, two dispatchers and a running timer. An early mixer close fault also leaked a dispatcher, N2 and N4. | **Partially resolved** |
| F7 P1 · Disposal beat a queued disconnect release | The EDT can claim queued safety work. Fixture disposal waits for closed-engine ownership to drain. | Queued release witnessed live peer and root. Nested hold close reported pending. Timeout recovered. The hold-specific ordering held, but successful shutdown can precede an ordinary mutation, N3. | **Resolved** for queued safety release |
| F8 P2 · Published evidence lost automatic cleanup | Finalization selects same-run completions under the journal lock. Evidence orders them outside replay commands. | Original passing sequence and ordinary callbacks retained one linked completion each. Journal rollover still lost one before freeze. Fallback lost dispatch detail, N5 and N6. | **Partially resolved** |
| F9 P2 · Hooks retained closed simulators | Retire the startup hook after failed open or disposal. | Twelve direct registry trials measured 0/1/0, including window close. No accumulating hooks. A last persistent frame stayed weakly observable in four JVMs. Its retention path is undetermined. | **Resolved** for the hook path |
| F10 P2 · Visible changes still showed a clean start | Windows never certify pristine state. `baselinePolicy` requires loading and validating a fixture. | Ordinary frame-zero mute reported dirty. Replays restored baseline after dirty controls, a failed run and saturation. Fixture history cannot certify later edits. | **Resolved** |
| F11 P3 · Verification accepted contradictory provenance | Compare reviewed source, command prefix, assertions, generations, links, expected revision and PCM. | All original corruptions rejected when expected revision supplied. Rehashed contradictory measurements, release metadata and failure attribution still pass, N7. | **Partially resolved** |

## New findings in severity order

### N1 · P1 · Silent loss of a requested depth on both surfaces

**Stock public Drive API.** `Corners.burst`, `logs/depth`. The original hold fix drains a full queue before submitting the next **hold**. It cannot restore a parameter already discarded by the full queue.

1. Open a fresh simulator, connect, load `mixer.separated-stems`, select Mixer and capture 48,000 baseline frames.
2. Make N separate `engine.step` calls for `ui.set` on `mixer.space.depth`. Alternate −6 and −24 starting with −6. Require every call to succeed. Do not advance, refresh or change tabs.
3. Set −9 once. Check the returned value and `assert.ui` on the depth slider. Run press, advance 48,000, capture 48,000, release, advance 48,000, capture 48,000. Compare held model-left RMS with baseline. Read `mixer.space.depthDb`.
4. Request −9 again, advance 48,000 and read the engine again. Run the standard scenario to check reset.

| N before the −9 request | Both surfaces, UI | Held PCM delta | Engine after identical retry |
|---:|---|---:|---:|
| 1,023 | −9, changed, assertion true | −8.99999984 dB | −9 dB |
| 1,024 | −9, changed, assertion true | **−24.00000009 dB** | **−24 dB** |

The second −9 returned `changed=false` and reported one registered listener. Swing did not issue another change. Both releases recovered and all four following standard scenarios passed. A dispatch or UI assertion alone cannot attest to the acoustic effect. This is a persistent divergence on the application surface, even with a correctly delivered hold and a subsequent render.

`StudioMixerTabPanel.java:1194–1208,1866–1897` submits slider changes without checking admission. Telemetry refresh does not restore those sliders. `MixEngine.java:121–134,733–749` drops a full-queue push. `UiDriver.java:194–206` reports the control value and listener inventory. The per-sequence budget cannot bound the queue across independent calls. This inherited failure survives the narrower fix. Require reliable admission or explicit failure and reconciliation for exposed simulation controls. Keep all real-mode queue changes with Carbon.

### N2 · P1 · Rollback can run inside an interrupted mount and leave the cockpit alive

**Injected event reentrancy.** `Corners.reassemble`, `logs/assembly`. In a dedicated JVM, set a delegating `DefaultKeyboardFocusManager` on the EDT. From the non-EDT caller open a visible simulator. In `addKeyEventDispatcher` call `super` first. Only for the class prefix `com.studio.mixer`, queue an interrupt of the waiting opener with `SwingUtilities.invokeLater` and enter an AWT `SecondaryLoop`. Keep that loop alive until the opener catches its exception, then call `loop.exit()`, cross an EDT barrier and wait 1.5 seconds. I used a four-second escape timer.

The opener got `InterruptedException`, no suppressed rollback failure and **zero roots**. After the outer mount resumed I counted both Performance and mixer dispatchers, a non-displayable frame with `renderClock.isRunning()==true` and eight workers. Those were Roulette I/O, Real Loops I/O, two WAV loopers, the WAV monitor, voicing solver and both FM9 sync workers. I exited the dedicated probe JVM after recording the leak.

`DriveSimFixture.java:83–104,127–149,187–217` assumes rollback queued after the mount task runs after installation. Swing can pump another task **inside** that task. At this point `runtime = assembleCockpit(...)` has not returned. Shutdown consumes its one-shot task with no runtime or frame and deletes the root. The outer stack then publishes resources and reaches the closed clock guard. The original caller has already left. `StudioApp.java:432–440` transfers ownership on successful return from assembly. Nothing then unwinds this orphan. The permanent test interrupts a mount that is still queued. It misses this in-progress case.

### N3 · P1 · A successful close can precede a real click mutation

**Injected scheduling, original application mutation.** `Corners.nestedClick`, `logs/nestedClick`. On a loaded visible mixer add an action listener to `mixer.master.model.mute` so it runs before the stock listener. Enter a secondary loop and enqueue `sim.close()` on the EDT, recording telemetry, displayability and root existence on its return. Exit the loop and let the original listener run. Initiate with one ordinary `ui.click` off the EDT.

Close returned successfully with mute false, peer gone and root gone. The outer click then returned `ok=true` with two listeners and telemetry **muted=true**, still without peer or root. There was no automated hold to drain. `DriveEngine.java:322–334`, `EdtExecutor.java:125–138` and `DriveSimFixture.java:187–205` stop new tasks and join holds. They do not join all already-entered mutations. `UiDriver.java:172–186` guards the beginning of `doClick` only. The original F7 release is ordered correctly. The broader guarantee that successful disposal is terminal is false. Do not have the EDT wait for its own outer callback.

### N4 · P1 · A panel-local cleanup failure can retain the global mixer dispatcher

**Injected listener exception.** `Rollover.localClose`, `logs/rollover`. Install a counting focus manager. Assemble an offscreen fixture and claim the engine. On the EDT set ordinary button-held true, then add a `"text"` property listener to the `mixer.space.status` label which throws `IllegalStateException`. Close the fixture twice and inspect the manager after 500 ms.

Both closes correctly failed. Other tracked workers stopped and the Roulette timer was off, but the **mixer dispatcher stayed registered** and the root remained. `StudioMixerTabPanel.java:723–731,1895–1907,2121–2153` marks itself closed, then clears input and updates the label before entering the dispatcher/session cleanup block. A throw escapes that block entirely. `CockpitShutdown.all` can continue with the next panel but cannot finish the skipped actions inside this one. The dispatcher is an actual strong reference. I did not infer a running hardware session.

### N5 · P2 · Dispatch evidence can deny a mutation that already happened

**Two independent injections.** In `Corners.cancel`, detach and re-add the original master-mute listeners around a new action listener so the stock action runs first. The new listener closes its originating client and throws. The public click returned `internal_error`, `stages.accepted=false` and no dispatch outcome. The observer read `mixer.master.muted=true`. Compare `logs/cancel` with the successful disconnect-inside-click regression. A consumer retrying what appears to be rejected input can toggle twice.

In `Corners.listener("now")`, append a mouse-release listener that calls `panel.engine().setGiveMeSpaceHeld(true)` synchronously. Run press, advance 48,000 and release in one sequence. Fallback worked. The journal's `cleanup_complete` had two dispatched listeners. The published `labs/now-report/steps.jsonl` said `accepted=false` with `cleanup=domain_fallback` and omitted the dispatch. The report correctly failed, but lost the evidence distinguishing a delivered counteracted release from a pre-dispatch refusal.

`OperationExecutor.java:127–146,219–237` stamps acceptance after successful return and throws before copying the failed release's dispatch. `RunReport.java:109–134` suppresses the separate explicit completion when the hold matches and cleanup is non-pending. Preserve started, completed, indeterminate and pre-dispatch failure separately, including on listener exceptions.

### N6 · P2 · An already completed run release can fall out of the journal before publication

**Injected repeated shutdown, four commands.** `Rollover.exercise`, `logs/rollover` and `labs/roll-{1,2001}`. With Mixer selected on a loaded window, run a parsed sequence of press, select Performance, select Mixer, press. Append a mouse listener that counts releases. On the second press save the journal's first completion, then synchronously call `engine.close()` N times before returning. Publish the returned report. Use a fresh fixture per N.

With N=1 both releases appeared, first `surface_hidden` and then `shutdown`. With N=2,001 both listeners still ran and ownership drained. The earlier completion `16217f1f-cbb3-4a13-a706-c13d2093040e` was present before the repeated calls, but the final 2,000-event journal and published file contained only the second completion. Both runs ended in error due to shutdown. This is an extreme reentrant stress case. The ordinary passing five-command reproduction is fixed.

`HoldCoordinator.java:222–235,307–315` records repeated pending observations of the same attempt. `ExecutionJournal.java:56–79` evicts before freezing from the remaining journal. The 128-operation limit does not bound safety events. Locking the snapshot cannot recover a completion evicted before the lock was taken. A completed release also needs run-scoped retention independent of diagnostic history.

### N7 · P3 · The verifier accepts internally contradictory evidence

I generated real window and offscreen files first. The shipped negative suite (`test-verify-drive-evidence.py:51–94`) passed all five methods, including 19 corruptions. The six earlier tamper cases also failed verification as intended. I then ran `challenge.py` on **26 fresh copies** of window reports. It rewrites each modified artifact's byte length and SHA-256, supplies `--expected-revision d500bac` and runs the repository CLI verifier once per copy. Results are in `logs/challenge`. No original report was changed.

**Fifteen rejected.** Wrong generation, discontinuous frame, incorrect capture op, wrong release target, unrelated press ID, zero release listeners, removed assertion, duplicate operation ID, wrong resolved option, incorrect assertion count, unexpected build, contradictory measured level in both summaries, wrong ramp maximum, changed nested release reason and wrong negative failure step. These cover the original demonstrations. Revision verification is optional and requires an external expected value.

**Eleven accepted.** Reproduce each row on its own copy of `window/drums1` unless indicated. Serialize the edited `steps.jsonl` one JSON object per line. Refresh `bytes` and `sha256` for every changed path in `manifest.artifacts`. Run `python3 scripts/verify-drive-evidence.py --surface window --expected-revision d500bac COPY`. The surface control below deliberately changes the expected surface too.

| Copy | Edit accepted with exit 0 | Interpretation |
|---|---|---|
| `ramp` | In `attack-gain.detail` set `rampFrames=1`, `tap=monitor.right`, `worstFrame=9999999` and `audibleReference=false` | Contradicts command, capture range and audible reference |
| `residual` | In `rest-intact.detail.taps["monitor.left"]` set `residualDb=99` | Impossible with bit-exact samples |
| `readback` | Change `engine-held.detail.path` to `mixer.output.armed` | Wrong observation path |
| `state` | Set `mixer.space.depthDb=-3` and `mixer.space.currentOffsetDb=-12` in `state-after.json` | Contradicts the recovered positive |
| `badbaseline` | Set `mixer.clock.frames=999` in `state-before.json` | Contradicts fresh origin |
| `cleanupblock` | Negative, change nested release `block` to `INTERACTIVE` | Wrong cleanup provenance |
| `cleanuperror` | Negative, add `error={"code":"not_permitted"}` to the successful nested release | Contradictory outcome |
| `failure` | Negative, change `failure.failingTaps` and `rest-intact.error.failingTaps` to `["monitor.left"]` with matching message | Accepted even though the detailed verdict and samples blame `model.right` |
| `invalid` | Invalid depth, claim in the failure message that −12 is invalid | The actual invalid invocation is not independently bound to this text |
| `class` | Relabel the window report offscreen and request verification as offscreen | A matching supplied label cannot establish physical provenance |
| `polarity` | Invert the sign bit of every float in every WAV, update both per-channel hash summaries and artifact records | Coherent alternative baseline. Relative gain and bit comparisons still hold |

`verify-drive-evidence.py:55–76,114–138,211–258,289–298` checks selected fields and independently recomputes the main waveform comparisons. It does not compare all measured details, snapshot states, nested records or the failure object against those results. The first eight rows are internal consistency issues. The last three illustrate limits of invocation and source verification. An expected checkout, scenario and fixture constrain what was requested. Self-recorded hashes cannot authenticate a writer, prove the binary used or validate an absolute reference waveform. I found no evidence of alteration in the real matrix.

### N8 · P3 · Interrupted ownership establishment leaves a non-reusable leaf

**Direct component fault injection.** In a disposable directory set the current thread's interrupted flag immediately before `SimulatorDirectory.claim(freshPath)`. Clear it after catching `ClosedByInterruptException`. The leaf and a zero-byte `.sim-owner` remained. Retrying rejected a nonempty directory. `SimulatorDirectory.java:71–117` closes handles on construction failure without retiring newly created entries. The public assembly pre-check at `DriveSimFixture.java:78` catches an already interrupted caller. The probe isolates interruption during the claim itself. I did not reproduce that narrow timing via the launcher. A new random leaf remains usable.

### Additional boundary of F1 · A later independent writer can reassert the latch

This test demonstrates a limit of the trust model. It requires privileged test code with direct mixer access. Repeat N5's release experiment but have the added listener use `SwingUtilities.invokeLater(() -> panel.engine().setGiveMeSpaceHeld(true))`. The original listener and confirmation finish first. The new write arrives after that boundary. Release reported success, the UI and registry were clear, and after two explicit advances and a capture the engine was held at **−12.00000027 dB** at frame 240,000. Retry returned `hold_not_owned`. See `logs/fault` and `labs/later-report`.

There is no such deferred raw-latch writer in the reviewed simulator. The confirmation is a point-in-time guarantee under exclusive ownership. Preserve that assumption and guard against stale application callbacks when adding asynchronous work. I would not require the engine to defend against arbitrary Java code with direct access to its internals.

## Detailed execution and recovery evidence

### Hold release boundary and Carbon ownership

I reran the original `Boundaries.only` algorithm with a fresh instance and client for each combination. Load the separated stems, select Mixer, capture 48,000 frames, press, advance 48,000 and release. For each N issue N separate press and release calls with no advance, refresh or tab change. Compare the next capture after two 48,000-frame advances to baseline using independent Java float-array comparisons and a separate RMS energy sum. Every step was checked. An extra release must fail.

| Unrendered pairs | Window drum delta | Offscreen drum delta | Other checks on both |
|---:|---:|---:|---|
| 511 | 0 dB | 0 dB | All four taps exact |
| 512 | 0 dB | 0 dB | All four taps exact |
| 2,048 | 0 dB | 0 dB | All four taps exact |
| 4,096 | 0 dB | 0 dB | All four taps exact |

Before explicit recovery each run reported frame 96,000 and no degradation. After capture each reported 240,000, zero offset, no mixer hold, no UI hold or owner and `hold_not_owned` on duplicate release. The bounded journal reached 2,000 entries in the longer trials without affecting these comparisons. The permanent `DrivePhysicalHoldTest.burst` and `DriveWindowIT` exercise through 2,048.

- I replayed 512 unmarked mouse pairs during automation. The permanent visible test covers release, disconnect and expiry with real PCM. In the two-window probe the in-process Space key engaged only the focused mixer, survived automated press/release and cleared on key-up. Separately I overlapped unmarked mouse, automated hold and the panel's ordinary key setter. The remaining key alone held the drums at −12.00000027 dB and key-up recovered all taps. No OS-level input was used.
- An exception after press resulted in cleanup. An exception on release produced `domain_fallback`. Press and release stalls of 2.44 seconds produced `in_flight` and `cleanup_pending` respectively. A stale focus watcher did not retire a newer press. An inert replacement listener could accept dispatch without moving the mixer. Effect still needs observation.
- `More.recovery` prepended a throwing release listener to an actual offscreen panel and temporarily made an adapter subclass decline fallback. The owner stayed `RECOVERY_FAILED`, the automated flag stayed true, degradation was visible and another client's advance returned `busy`. Enabling the real fallback and retrying as owner recovered all four taps. A disconnected owner cannot issue a new request. Engine shutdown can retry recovery.
- `More.overlap` closed a fixture with an active, rendered hold. No owner or root remained and the panel confirmed the latch. As a separate diagnostic after Drive retired its clock, I explicitly rendered twice on the disarmed offline mixer on the EDT. The second block matched baseline on all four channels. This was an inspection of the retired simulator. No post-close Drive call is allowed.

`MixEngine.java:766–774` adds one public method calling the existing drain and reading `giveMeSpaceEnvelope.isHeld()`. It renders no samples, changes no frame counter and publishes no snapshot. It drains **every** pending command, so it can change other queued state. `StudioMixerTabPanel.java:648–735` opts in only for an offline simulation and checks the EDT, disarmed outputs and opt-in flag at use. It combines automated, ordinary button and key state, submits the edge and checks the latch before committing flags. `MixerDriveAdapter.java:45–57,192–206` opts in and rechecks after listener delivery or fallback. The latch is current even where the last rendered snapshot is old.

The method itself has no ownership capability check. Safety rests on the audited callers. I found no production caller enabling this mode or using the new drain. No changes to queue slots, capacity, push, consumer implementation, existing setters, output sessions, real timing or ordinary refresh. Carbon still owns both real-mode defects. N1 requires a simulation guarantee at the application boundary. No live mixer experiment or queue repair was performed.

### Ownership, cancellation and setup

- `HoldCoordinator.java:114–185,205–244,254–315` uses one attempt for concurrent initiators and will not dispatch while the outer press is active. In the original `SecondaryLoop` test the added first listener disconnected A before the real listener ran. I saw `RELEASE_PENDING` while the UI was still clear. The outer dispatch was reported cancelled after delivery, with one linked release. B measured 0 dB residual and could reload. In `More.combined` a second listener observed the applied automated flag with the same pending owner, slept 2.2 seconds and threw. The caller received an in-flight timeout and pending cleanup. The journal subsequently recorded the disconnect release and late error. A new gesture and both recovery captures matched all four baseline taps.
- `DriveEngine.java:143–233`, `OperationExecutor.java:98–125,245–304` and `UiDriver.java:120–206` use the engine-issued identity. With two labels `same`, B's tab, depth, target, mute, press, capture, advance, fixture load, scenario and sequence were refused. Explicit release returned `hold_not_owned`. Release-all had zero releases. Tree, status, observations and read-only state assertion remained usable. A kept its hold at −12 dB. Direct interactive `setup.fixture` returned `invalid_scenario`. Manual focus and tab loss still caused safety release.
- `Corners.cancel` blocked Swing with latches, waited for a worker blocked in `EdtExecutor.call`, closed its client and unblocked Swing. Click, slider, tab, press, capture, advance and setup each returned `cancelled/not_started`. Frame 144,000, generation 1 and the owner's earlier capture survived. The click counter in the permanent test stayed zero. Slider and tab can first queue validation. The code separately checks immediately before their mutations. With an EDT barrier after the first 4,800 frames of a 48,000-frame capture, cancellation reported `partial`, 144,000 → 148,800, without a completed capture. A listener disconnect after a normal click still returned a dispatch record. See N5 for exceptional return.
- `FixtureLoader.java:32–48` authorizes before generation increment or capture invalidation. An authorized failed setup can invalidate a generation. Setup is one EDT dispatch. `CaptureStore.java:52–94` rechecks each audio block. `EdtExecutor.java:105–180` distinguishes unclaimed, already completed and in-flight work. Cancellation cannot undo a committed prefix.
- `DriveEngine.java:262–297` conservatively reports visible `cleanStart=false` and `baselinePolicy=load_and_validate_fixture`. Before issuing Drive commands I selected Mixer through Swing and clicked master mute. At frame zero mute was true, outputs disarmed, clean start false and the peer unmuted. A reviewed replay passed. `DriveLifecycleTest:75–124` also restored identical hashes after changed depth, failed wrong-bus, changed attack/release, solo, trims and mutes, and rejected another client's old capture after reload. `MixerDriveAdapter.java:59–121` can settle a prior release by explicitly rendering silence **during fixture reset before logical zero**. That existing setup operation is separate from hold synchronization. No claim that an arbitrary continuing sequence starts fresh.

### Published safety evidence

I read the emitted JSON and compared identities, operation order, linkage and counts. The original parsed sequence was press, advance 48,000, select Performance, advance 48,000, assert `mixer.space.held=false`. It passed. Line four of six in `steps.jsonl` was one `surface_hidden` completion linked to the first press. `commands.json` contained the five requested commands only. The focus-loss, disconnect and shutdown probes each produced one correctly attributed completion, with the same instance, client and run as the press. The latter two runs ended in error. Each had four commands. Lease expiry generated the originating interactive release and owner notice without contaminating the next sequence.

The ordinary explicit release and negative nested release each appeared once in their reports. Returned maps resisted mutation, modifying a returned PCM copy left the original intact, a second publication failed exclusively and synthetic home/credential canaries were absent from the checked text. Pixels remained omitted. `EvidenceWriter.java:52–130` stages, moves atomically and sorts by operation start. Nested callbacks can finish in a different order. Genuinely late completions remain journal-only after the immutable freeze. N6 loses an event **before** that freeze.

## Independent audio and provenance audit

Each invocation used a new JVM, window first. `logs/matrix` records all 18 exits. `logs/pcm` is the separate standard-library decoder adapted from the first review. I inspected the reader, updated the expected revision, used direct exponential scaling from the phase-aligned baseline and checked the producer's tap summaries and negative cleanup. It imports neither Drive code nor the shipped verifier.

| Invocation on each surface | Exit, result and location | End frame | WAVs per surface |
|---|---|---:|---:|
| Drums Only twice | 0, passed twice | 336,000 each | 24 |
| Depth −6 twice, −12 and −24 once | 0, passed four times | 336,000 each | 48 |
| All Backing | 1, `assertion_failed` at `rest-intact`, only `model.right` failed among protected taps | 192,000 | 4 |
| Depth −6.05 | 2, `invalid_parameter` at `(parameters)`, no operations | 0 | 0 |
| Missing scenario | 2, “No such scenario file” before assembly or evidence | — | 0 |

I counted 16 distinct IDs in each of the run, instance and client categories, 372 unique top-level operations, 76 unique capture IDs and 228 listed artifacts. All started at frame and generation zero. Executed operations used generation one. I checked source and fixture hashes, resolved inputs up to the exact failure and cleanup, assertion stages, positive listener counts, release/press correlation, capture producers, artifact inventory, byte lengths, hashes and contiguous frame windows. Both entry and exit snapshots were disarmed where present. The negative nested release shares its enclosing cleanup operation ID.

The independent reader decoded interleaved 48 kHz stereo float32, checked finite samples, per-channel hashes and reported RMS and peak. Model baselines measured −15.010300 dBFS RMS and monitors −21.010301 dBFS, all above −40 dBFS. For each one-second window use sample i from 1 through 48,000 and multiply the aligned baseline by `10 ** (depthDb * f / 20)`. Use `min(1,i/24000)` for attack, 1 for held and `(48000-i)/48000` for release. Compute plateau gain separately as ten times the log10 of the energy ratio.

| Measured plateau | Maximum attack error | Maximum held error | Maximum release error |
|---:|---:|---:|---:|
| −6.00000 dB | 1.487e−8 | 1.431e−8 | 1.892e−8 |
| −12.00000 dB | 1.627e−8 | 5.503e−9 | 1.847e−8 |
| −24.00000 dB | 1.474e−8 | 1.155e−9 | 1.511e−8 |

All errors were below 1e−7. Pad and both monitors matched bytewise across the positive gesture. Tail and recovery matched baseline on all taps. Repeated Drums Only, repeated −6 and Drums Only versus −12 matched on each surface. **76/76 window/offscreen WAV pairs were byte-identical.**

Both model taps in the negative dropped 12 dB and both monitors were exact. I also continued a fresh visible negative without reset. At 192,000 the UI and registry were clear while telemetry still described the last block, held at −12. The next explicit 48,000-frame capture followed the release within 1.8474e−8 left and 2.1702e−8 right, with zero monitor error. The next 48,000 matched all four baseline channels at 288,000, released and 0 dB. Preserve this timing. An implicit tick would invalidate the comparison.

## Verification and lifecycle measurements

Darwin 27.0.0 arm64, macOS 27.0 build 26A428, Homebrew OpenJDK 27.0.1.1, Maven 3.10.3. The first sandboxed clean attempt failed opening the offline cache lock for `maven-clean-plugin` and ran zero tests (`logs/first-lock`). The same offline build with cache-lock and display access succeeded. The graphical tests ran sequentially without concurrent review windows.

| Tier | Independent result and reconciliation |
|---|---|
| Clean reactor | **487 passed**, 0 failures, errors or skips. Events 13, Roulette 10, harmonic 57, FM9 205, mixer 21, Drive 94, app 87. The mixer test profile denied native access. |
| Core | **10/10**, 94 tests each |
| Application Drive | **5/5**, 35 app and 44 selected upstream tests each, 100 offscreen cycles |
| Explicit `DriveWindowIT` | **9/10**, 28 tests per complete pass. Passes 1–6, native abort 7, passes 8–10. The tenth was a separate unchanged invocation after the other measurements. Six consecutive passes satisfy the five-pass threshold. No claim of five consecutive post-crash reruns here. |
| Visible replay and close | **180** confirmed in nine complete groups of 20. No partial group counted. Within each group all 24 capture hashes matched. Alternating direct and window-event shutdown with an outstanding hold checked release, timers, peers, workers and roots. |
| Drive-inert fake cockpit | **9/9** `StudioAppSmokeTest`, no `com.studio.drive.` or `com.studio.app.drive.` implementation loads in the two class logs |
| Persistent launch | Four opens and four rejected opens per complete graphical suite, 36 of each. Additional registry trials **12/12** in one JVM, including direct close, dispose and `WINDOW_CLOSING`. |
| Input rejection | **11/11** malformed, conflicting or headless visible cases exited 2 before data creation. Exact argument sets are in `logs/process`. |
| Python evidence checks | Five shipped test methods passed. Six earlier tamper cases rejected. New 26-copy results in N7. |

**Failure injection and concurrency.** I reran the original pre-registration failure twice, and the permanent suite throws after registration for both Performance and mixer. No tracked workers, dispatchers, peers or roots survived these cases. The one-shot Performance removal fault made both direct frame closes and fixture close report incomplete shutdown, with no tracked worker or displayable peer and a retained root. Concurrent close/dispose and mixer removal are covered in `DriveWindowIT:843–891`. The suite also checks queued interruption, pre-interruption and interrupted close. N2 and N4 show where rollback and component cleanup still fail.

Four active scenario/sequence races used nine close requests each across engine, frame and fixture. Two included prior disposal. Each returned `error/cancelled`, one cleanup and one journal completion with no remaining hold, tracked worker, dispatcher, peer or new root. With fixture close queued ahead of disconnect the release witness saw both a displayable peer and an existing root. Close returned with neither owner nor root. Blocking release produced incomplete shutdown at 6,006 ms and `RELEASE_PENDING` with the root retained. Unblocking and joining again completed. `DriveWindowIT:893–928` checks explicit pending nested disposal and eventual success. No EDT self-wait was observed in these cases. The six-second joins do not put a bound on arbitrary listener code.

**Hook and object lifetime.** `DriveSimLauncher.java:25–58` registers before open and retires after failed startup or fixture disposal. With read-only access to `java.lang.ApplicationShutdownHooks.hooks` I counted named hooks under the class monitor. Each of 12 trials measured 0 after an invalid home, 1 open and 0 closed. All 12 had no surviving peer, tracked worker or root in the isolated registry test area. In four additional JVMs I alternated controls and persistent frames in the order C,P,C,P,C,P,C,C. After nine EDT barriers and GC requests per JVM, only position six, the last persistent frame, remained observable each time. This differs from the owner's weak-reference samples. The pattern merits follow-up but does not identify a strong root or growth. The former hook path is gone. The later three samples shared the previously retained removal-fault root. No new one appeared.

## Native JVM crash investigation

**Reproduced intermittent process failure.** The prior third fork and my seventh both exited 134 with `SIGSEGV/SEGV_ACCERR` at `objc_msgSend+0x20` from a native CoreVideo display-link thread. Surefire reported a crashed `DriveWindowIT` fork and zero completed tests in my failed invocation. The fatal log and Surefire dumpstream independently agree on PID and signal. No core dump was written. The interrupted JVM left a claimed simulator root.

| Log | Elapsed | `libawt_lwawt` load address | ARM link register |
|---|---:|---|---|
| Prior `hs_err_pid54167.log` | 9.031955 s | `0x12abb0000` | `0x12ac19c68` |
| Fresh `hs_err_pid56378.log` | 11.023342 s | `0x12ad90000` | `0x12adf9c68` |

Both native stacks show `CVDisplayLink::performIO+0x124` and `runIOThread+0x244`. In **both** logs the link register minus the mapped JDK library base is `0x69c68`. On the installed build, `nm -n` places `_displayLinkCallback` at `0x69c38`. `otool -tvV` shows the selector `redraw`, then the Objective-C message `performSelectorOnMainThread:withObject:waitUntilDone:` at `0x69c64`, followed by the return instruction address `0x69c68`. The callback context in x5 matches x19 and the receiver x0 in both traces. This implicates the JDK Metal redraw callback even though there is no Java frame on the faulting stack. It does not prove a freed object or identify who caused the failure.

A separate JVM with only JDK Swing created, showed and disposed 180 seven-tab frames on the EDT, pausing 35 ms per frame, with no surviving peer or abort. This is a weaker control than the application workload. It neither exonerates the platform nor establishes an application cause. No rendering flags were changed to obtain passing Drive results. The evidence supports an **unresolved graphical reliability risk** at the JDK/native lifecycle boundary. There is no basis to dismiss it as harmless environmental noise or blame a particular Java close. Before depending on persistent graphics, isolate the trigger or qualify a stable supported runtime/rendering configuration under the same lifecycle stress. A native abort bypasses every Java cleanup guarantee.

Both fatal logs are preserved. SHA-256 of the old and new logs respectively is `9ee49ac761d6cb8638e700c99223df65890daba7a07fd731c45c617f51ad77e8` and `09cc01f23e8765127b04eb001a859594ca1c30f4677befbbcca9789cdd92334c`. The disassembled local dylib hashes to `71edaaaa71e739e8fc7efdbf6b27fa1bc7f7ab9e46cce65441bef84404297d57`.

## Isolation, storage and architectural assessment

### Storage authority

`SimulatorDirectory.java:30–117` walks from the filesystem root with no-follow relative opens. Missing ancestors and the leaf are created by pathname with requested 0700 permissions and reopened relative to the pinned parent. Creation is not atomic with respect to ancestor substitution. An existing empty test directory is accepted. A disposable 0755 directory stayed 0755. I observed 0700 for a newly created leaf and 0600 for its marker. Of ten concurrent claims on one path exactly one won. All 64 independent concurrent claims under a common home verified and cleaned up. A linked ancestor failed at initial opening. Prepopulated roots were refused.

`SimulatorDirectory.java:119–183` compares stable keys for the immediate parent and claimed leaf against a fresh no-link walk, and checks the regular marker's identity, length and random contents. The original handles keep objects pinned through cleanup. The open marker is a lifetime pin. The key and contents are also looked up by name. Descendants are freshly listed relative to the pinned directory, with child identity checks and no recursive following of links. Cleanup re-verifies before unlinking the marker, then checks the leaf key before relative empty-directory removal.

I moved the leaf, parent and grandparent to disposable siblings, substituted ordinary or linked paths, copied the marker and added a foreign sentinel. Close refused and all replacement sentinels survived. For a mid-walk swap, create 3,000 numbered files, start removal, observe a file disappear while removal is still active, rename the leaf and substitute a marked directory with a sentinel. The second verification refused the change. Missing, copied, altered same-length, linked and directory markers all failed closed. The inner link's external target and adjacent sentinel survived. A foreign file placed **inside** the intact owned root was deleted. The entire claimed subtree is treated as disposable.

These checks do not bind each file to a producer. There remain intervals between path creation and reopen, between marker attribute and content reads, and between child checks and unlink or rmdir. A new in-tree file may be removed, or an empty replacement may race final rmdir. I did not demonstrate recursive loss of a replacement tree. The absolute store paths in `DriveSimFixture.java:108–136` also require a trusted private hierarchy for the session. Do not delegate caller-selected local paths to a future remote client.

### Process measurements

PID 56635 matched the ready line. Three `lsof` cwd controls succeeded. Three PID-scoped Internet socket samples returned no rows and exit 1. TERM at readiness, immediately after marker discovery before readiness (56664), and 330 ms after discovery before readiness (56671) all exited 143 with zero instance directories. Both early logs reported shutdown in progress.

| Fresh unthrottled JFR | Reads | Writes | Private settings reads / writes | Sentinel reads / writes | Socket reads / writes | Child starts |
|---|---:|---:|---:|---:|---:|---:|
| Visible Drums Only | 3,317 | 19 | 1 / 1 | 0 / 0 | 0 / 0 | 0 |
| Six-window interaction JVM | 3,238 | 65 | 6 / 6 | 0 / 0 | 0 / 0 | 0 |

The handoff reported 3,318 and 3,240 reads. My writes and positive controls agree. Templates compared byte-identical. I checked paths separately for reads and writes, including the private scene-remote temporary write. The four sentinel trees retained their contents and timestamps. No recorded file path under the original home outside the offline cache. No PortAudio or concrete device provider, live PCM sink, MIDI system or HTTP sidecar appeared on the inspected simulator paths. Mapped system CoreMIDI frameworks alone do not show hardware use. Java events and PID sampling cannot exclude all native metadata operations or a brief idle socket.

No successful simulator close left a new claimed root in these checks. The owner's final zero count followed manual cleanup. I retained three diagnostic application roots, under `tmp/junit1163494069445868426` for the crash, `labs/sim-data/sim-56ba38c4-4cf1-4a81-a88c-dea9641466a6` for the removal fault and `labs/panel-close` for N4. The separate `storage` area deliberately retains replacement, marker and partial-claim test material. Fourteen `studio-sim-*` outputs from ordinary fake application tests are distinct from Drive roots.

### Shared execution and ordinary behavior

- `StudioApp.java:115–122` reserves lowercase `--drive` before settings and service bootstrap. Both scripts share `drive-java.sh`. `DriveScenarioMain.java:44–147` shares parsing, replay and publication. The dedicated window script supplies the mode. A near-miss that does not start with that literal prefix is outside the direct bootstrap guard. I did not launch such an ordinary startup.
- `DriveSimFixture` mounts one real cockpit. `StudioDriveHost.java:13–22` indexes one surface with one adapter. `DriveEngine.locked`, `ScenarioRunner` and `OperationExecutor` provide a common serialized path. `ScenarioOps` confines setup. Real listeners, render data, deliberate listener failures and the wrong-bus negative support this architecture. No alternate interpreter, testing-only production branch, new dependency framework or transport was introduced. Trusted local Java can still reach panel and engine objects.
- Same-label windows had distinct identities, stores and clocks. My interaction probe exercised every tab, disabled settings actions, a private profile (counts 1 and 0), favorite, scene remote and loop rescan. The second clock stayed at zero. The first root stayed gone after 1.8 seconds. All four mixer WAV buttons and both arm controls were disabled. No scanned handler advertised file-list import. Application modality blocked both frames and document modality only the owner.
- `StudioApp.java:303–323,432–798` adds ownership transfer and rollback. `PerformanceCockpitPanel.java:356–367,1384–1405` and `RealLoopsTabPanel.java:153–176,769–774` add construction or shutdown handling. `CockpitShutdown.java:11–81` aggregates failures and bounds joins. `StudioFrame.java:144–156,208–235` routes disposal to an explicit simulator owner while ordinary frames retain their window listener. Normal cleanup order is recognizable. Previously swallowed errors, including a store close failure, can now surface to ordinary callers. N4 concerns shared code. I saw no ordinary regression in the safe smoke coverage. Production startup, hardware, OS input delivery, hit testing and listening were excluded.
- Roulette's real audition path remains dormant with empty private data and no selection. Nothing here makes it safe for populated fixtures. Theme installation and FM9 logging policy remain JVM-global. Keep the dedicated simulator process and disable or replace audition before expanding content. The build stamp describes Git at launch, so stale skipped builds can mislabel evidence. I rebuilt before reuse. Scenario runs still create a local owner and need separate correlation to a requesting connection. No endpoint, model, external service, production settings, client configuration or use of ports 62422 or 8766 was part of this review. Existing reactor HTTP doubles are separate from simulator launches.

## Reproduction commands and local audit index

Run in Bash from the reviewed checkout with the populated cache, a graphical desktop and the same local test fixtures. This is the expanded clean build and repeat procedure. The existing reactor includes local evaluation-file tests. The permanent Drive tests need no old audit directory. Keep every destination fresh. The one failed cache-lock attempt preceded the successful clean run.

~~~bash
set -eu
export REPO="$HOME/.m2/repository" JAVA_HOME=/opt/homebrew/opt/openjdk
export PATH="$JAVA_HOME/bin:$PATH"
export A="$(mktemp -d /private/tmp/drive-independent.XXXXXXXX)"
git clone --local --no-hardlinks --quiet . "$A/repo"
cd "$A/repo"
test "$(git rev-parse HEAD)" = d500bac0d2cfd127bf0b39cee343ca5b11ced84c
export HOME="$A/home" TMPDIR="$A/tmp"
mkdir -p "$HOME"/{.practice-studio,.javabot,.jam-deck} "$TMPDIR" "$A"/{override,logs,probe}
for p in "$HOME"/{.practice-studio,.javabot,.jam-deck} "$A/override"; do
  echo unchanged > "$p/sentinel"
done
touch "$A/before"
export JAVA_TOOL_OPTIONS="-Duser.home=$HOME -Djava.io.tmpdir=$TMPDIR -Dfm9.log.disableFile=true"
drive_maven() {
  mvn -o -Duser.home="$A/home" -Dmaven.repo.local="$REPO" \
    -Djava.io.tmpdir="$A/tmp" -Dfm9.log.disableFile=true "$@"
}
drive_maven -Pdrive-simulation clean test > "$A/logs/clean" 2>&1
drive_maven -Pdrive-simulation -pl studio-app -am -DskipTests compile \
  dependency:build-classpath -Dmdep.outputFile=target/drive-run.classpath \
  -Dmdep.includeScope=runtime > "$A/logs/cp" 2>&1
for i in {1..10}; do
  drive_maven -pl studio-drive test > "$A/logs/core$i" 2>&1 || echo "core-fail-$i"
done
for i in {1..5}; do
  drive_maven -Pdrive-simulation -pl studio-app -am test '-Dtest=Drive*Test' \
    -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/app$i" 2>&1 || echo "app-fail-$i"
done
for i in {1..9}; do
  drive_maven -Pdrive-simulation -pl studio-app -am test -Dtest=DriveWindowIT \
    -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/it$i" 2>&1 || echo "it-fail-$i"
done
JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Xlog:class+load=info:file=$A/logs/smoke-%p" \
  drive_maven -Pdrive-simulation -pl studio-app -am test -Dtest=StudioAppSmokeTest \
  -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/smoke" 2>&1
export STUDIO_DRIVE_SKIP_BUILD=1
export CP="$A/probe:studio-app/target/classes:$(cat studio-app/target/drive-run.classpath)"
~~~

My original shell drivers were `bash "$A/verify.sh"` (including `repeat.sh`), `bash "$A/all.sh"` (including `process-check.sh` and `probes.sh`), `python3 -B "$A/challenge.py"` and the separate tenth graphical run below. I also ran the standalone Storage and Rollover probes shown below. All ten graphical logs are retained. The driver logs failures and continues, so check each log independently.

~~~bash
drive_maven -Pdrive-simulation -pl studio-app -am test -Dtest=DriveWindowIT \
  -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/it10" 2>&1
grep -HE 'Tests run: .*Skipped: [0-9]+$|BUILD (SUCCESS|FAILURE)' "$A"/logs/{clean,core*,app*,it*,smoke}
lib="$JAVA_HOME/libexec/openjdk.jdk/Contents/Home/lib/libawt_lwawt.dylib"
nm -n "$lib" | grep -i displaylink
otool -tvV "$lib" | grep -A21 '^_displayLinkCallback:'
~~~

The audio matrix uses the [handoff's fresh JVM loop](STUDIO_DRIVE_PHASE2A_1_HANDOFF.md#fresh-independent-reproduction) with the reviewed stamp. An equivalent standalone invocation follows. Run sequentially. The test of missing files must leave no evidence directory.

~~~bash
drive_case() {
  local name="$1" expected="$2" file="$3" result=0
  shift 3
  JAVA_TOOL_OPTIONS="-Duser.home=$A/home -Djava.io.tmpdir=$A/tmp -Dstudio.data.dir=$A/override" \
    "$script" --scenario "$file" --drive-home "$A" --keep-audio \
    --evidence "$A/$surface/$name" "$@" || result=$?
  echo "EXIT $surface $name $result"
  test "$result" -eq "$expected"
  test -z "$(find "$A/sim-data" -mindepth 1 -print)"
}
drums=drive/scenarios/mixer-give-me-space-drums-only.json
depth=drive/scenarios/mixer-give-me-space-depth.json
for surface in window offscreen; do
  script=./scripts/drive-run.sh
  if [ "$surface" = window ]; then script=./scripts/run-drive-sim.sh; fi
  drive_case drums1 0 "$drums"
  drive_case drums2 0 "$drums"
  drive_case depth6a 0 "$depth" --param depthDb=-6
  drive_case depth6b 0 "$depth" --param depthDb=-6
  drive_case depth12 0 "$depth" --param depthDb=-12
  drive_case depth24 0 "$depth" --param depthDb=-24
  drive_case invalid 2 "$depth" --param depthDb=-6.05
  drive_case negative 1 drive/scenarios/negative/mixer-give-me-space-all-backing.json
  drive_case missing 2 "$A/missing.json"
  test ! -e "$A/$surface/missing"
done
python3 scripts/verify-drive-evidence.py --surface window --expected-revision d500bac \
  --compare-offscreen "$A/offscreen" \
  "$A/window"/{drums1,drums2,depth6a,depth6b,depth12,depth24,invalid,negative}
python3 -B scripts/test-verify-drive-evidence.py
~~~

**Additional disposable probes.** The original directories `/private/tmp/drive-review.xZOaKZC7` and `/private/tmp/drive21.CILklt5b/final` remain intact. My copies, additional sources and logs are in the audit directory named above. Treat them as local, unauthenticated working material. The earlier probes sometimes catch exceptions or call `System.exit(0)` in a finally block. I checked their printed outcomes and witnesses directly. I extended the pair counts, compared every tap, added the window-closing hook variant and checked termination timing. The probes below use only the fresh audit's `A` and `CP`. Do not source a saved environment file pointing at old evidence. If the scratch files have expired, the procedures and observations above identify the inputs, synchronization, injection sites and expected results.

~~~bash
saved=/private/tmp/drive-independent.WTmLe2u3
cp "$saved"/probe/*.java "$A/probe/"
cp "$saved"/{process,read,pcm,tamper,challenge}.py "$A/"
javac -cp "$CP" -d "$A/probe" "$A"/probe/*.java
run_probe() {
  java --illegal-native-access=deny -Dflatlaf.useNativeLibrary=false \
    -Dstudio.data.dir="$A/override" -cp "$CP" com.studio.app.drive."$@"
}
run_probe Storage
for mode in depth cancel assembly nestedClick fault; do run_probe Corners "$mode"; done
jfr configure --input default.jfc --output "$A/all.jfc" \
  jdk.FileRead#enabled=true jdk.FileRead#threshold=0ms jdk.FileRead#throttle=off \
  jdk.FileWrite#enabled=true jdk.FileWrite#threshold=0ms jdk.FileWrite#throttle=off \
  jdk.SocketRead#enabled=true jdk.SocketRead#threshold=0ms jdk.SocketRead#throttle=off \
  jdk.SocketWrite#enabled=true jdk.SocketWrite#threshold=0ms jdk.SocketWrite#throttle=off \
  jdk.ProcessStart#enabled=true jdk.NativeLibrary#enabled=true
python3 -B "$A/process.py"
python3 -B "$A/pcm.py"
python3 -B "$A/tamper.py"
python3 -B "$A/challenge.py"
run_probe Boundaries
run_probe Probe mouse negative
java --illegal-native-access=deny -Dflatlaf.useNativeLibrary=false -Dstudio.data.dir="$A/override" \
  -XX:StartFlightRecording=filename="$A/interaction.jfr",settings="$A/all.jfc",dumponexit=true \
  -Xlog:class+load=info:file="$A/logs/interactionclasses" -cp "$CP" \
  com.studio.app.drive.WindowProbe nested faults modal dirty
for t in replay interaction; do
  jfr print --json --stack-depth 0 \
    --events jdk.FileRead,jdk.FileWrite,jdk.SocketRead,jdk.SocketWrite,jdk.ProcessStart,jdk.NativeLibrary \
    "$A/$t.jfr" > "$A/$t.json"
  python3 -B "$A/read.py" "$A/$t.json"
done
for mode in failure race block weak; do run_probe Life "$mode"; done
run_probe CloseFailure
java -Darea=registry --add-opens java.base/java.lang=ALL-UNNAMED --illegal-native-access=deny \
  -Dflatlaf.useNativeLibrary=false -Dstudio.data.dir="$A/override" -cp "$CP" com.studio.app.drive.HookCount
for i in {2..4}; do run_probe Life weak; done
run_probe More
java -cp "$A/probe" PlainFrames
run_probe Rollover
~~~

`process.py` starts `./scripts/run-drive-sim.sh --drive-home "$A/process"` as its own child. It checks `lsof -nP -a -p "$pid" -d cwd` then `lsof -nP -a -p "$pid" -i` three times and signals only the child, with two further early launches. The standalone trace adds `--scenario "$drums"` and `-XX:StartFlightRecording=filename=$A/replay.jfr,settings=$A/all.jfc,dumponexit=true` using the disposable home, temp directory, override and class log. The shipped tests do not depend on the probe sources or previous recordings. Never run substitution probes against existing storage.

## Phase 2B entry criteria

The measured waveform and release fixes are substantial. The remaining risks affect what a persistent caller can trust. Before integration, require the following results on a clean revision.

1. Verify admitted parameter changes against actual mixer state and PCM at and beyond queue capacity, including identical retries. Resolve this inside simulation without altering Carbon's real-mode work.
2. Keep ownership until interrupted assembly and in-flight Swing mutations settle, including nested event loops. Every shutdown path must release independent resources even when another panel action throws.
3. Record dispatched failures truthfully, preserve every completed run-scoped safety release through rollover and reject contradictory assertion, snapshot and cleanup provenance. Keep late outcomes separate from immutable reports.
4. Establish a repeatable graphical lifecycle on a supported configuration and account for abnormal termination and retained storage. Count every aborted fork. Repeat the full offline, isolation and PCM gates.

This review ends at the execution-surface gate. No remediation or integration was started.
