# Studio Drive Phase 2A — independent adversarial review

**NO-GO for Phase 2B.** January 1, 2027 · `studio-drive` · `5e9fecb`

The visible launcher runs a genuine Studio cockpit. The reviewed scenarios exercise the real mixer listeners and produce reproducible audio. I reproduced all 482 clean tests, the requested repeats and 76 byte-identical WAV pairs. The design is worth keeping.

**A client can leave the mixer ducking after a successful release using only valid Drive calls.** Both surfaces reported no owner and no degradation. Three seconds of additional rendered audio later, the drums remained 12 dB down. I also reproduced deletion of data outside the claimed directory after local path substitution, an unowned press during nested Swing dispatch, cross-client interference and lifecycle failures. These should be addressed before attaching long-lived clients.

## Scope and evidence standard

I reviewed the complete six-commit range from `b08fc8ef609c108abb89751dcd573f8703e56fbd` (Phase 1.1) through `5e9fecb68d09be93890c4782fa23cb1d6957b228` (Phase 2A handoff). The net change is 23 files, 1,150 additions and 194 deletions. I checked the routing scripts, production sources, test changes, Python audit and documentation, including the changes made between intermediate commits.

| Revision | Scope |
|---|---|
| `74bbcd18fca9a2a44ab9d279beb8cc1bafe997aa` | Assembly, shared shutdown, frame, stores and mixer restrictions |
| `07a4dd4a605a6bcea1fbadc50e7fa7cc13b26ea4` | Early routing, parser, launcher, scripts and replay |
| `222372af7bb45e2913e89ed113995b926414c3df` | Visibility, focus, modality, shutdown and window tests |
| `7caadf6fceb9b987e4b6f2292d7126148a506884` | Startup hook, interruption and frame close |
| `f739c7d19c18cd7057e9ea2134d55985753b3b20` | Evidence verifier and handoff's verified implementation |
| `5e9fecb68d09be93890c4782fa23cb1d6957b228` | Handoff document only. My clean build and manifests identify this revision. |

I used the [Phase 1.1 handoff](STUDIO_DRIVE_PHASE1_1_HANDOFF.md) as the current contract, read the [plan](STUDIO_DRIVE_PLAN.md), [original independent review](STUDIO_DRIVE_PHASE1_REVIEW.md), [2A handoff](STUDIO_DRIVE_PHASE2A_HANDOFF.md) and [Carbon's queue note](MIXER_REALMODE_COMMAND_QUEUE_NOTE.md). This gate covers plan commit 4. Zero simulator Internet sockets are expected. No transport, registration or agent demonstration belongs to this gate.

All builds and probes ran in a separate local clone at the exact tip, with a disposable home, temp directory and test data. I used package-local Java harnesses compiled outside the repository, in-process Swing events and Python standard-library checks. No changes to implementation or tracked tests. No live startup, device access or enumeration, model calls, external services, downloads, Robot, OS input automation, listening or screenshots. No use of ports 62422 or 8766. Reactor HTTP doubles used their own ephemeral loopback ports. I did not use the earlier audit artifacts as evidence.

File references below use the unique Java filenames at `5e9fecb`. The main source directories are [app](../studio-app/src/main/java/com/studio/app/), [app/drive](../studio-app/src/main/java/com/studio/app/drive/), [core](../studio-drive/src/main/java/com/studio/drive/), [core/ui](../studio-drive/src/main/java/com/studio/drive/ui/) and [mixer](../studio-mixer/src/main/java/com/studio/mixer/). A finding can be inherited from 1.1 and still block persistence. I distinguish unmodified application paths from injected failures.

## Independent verification

macOS 27.0 arm64, Homebrew OpenJDK 27.0.1.1, Maven 3.10.3, offline local cache. I rebuilt the reactor and runtime classpath before using `STUDIO_DRIVE_SKIP_BUILD=1`. The first sandboxed Maven invocation could not open a local cache lock and ran zero tests. The subsequent offline clean build completed.

| Check | Observed |
|---|---|
| `mvn -o -Pdrive-simulation clean test` | **482 passed**. Events 13, Roulette 10, Harmonic 57, FM9 205, Mixer 21, Drive 94, App 82. Zero failures, errors or skips. |
| Core `-pl studio-drive test` | **10/10**, 94 each |
| App `-Pdrive-simulation -pl studio-app -am test -Dtest='Drive*Test' -Dsurefire.failIfNoSpecifiedTests=false` | **5/5**, 30 application tests each, 100 offscreen cycles. The selector also ran 44 upstream tests per repeat. |
| Same command selecting `DriveWindowIT` | **5/5**, 11 tests each, **100 visible replay/close cycles**. Within each group of 20, 24 channel hashes agreed. No tracked worker, displayable frame, active hold or private root survived those checks. |
| Inert application path | **9/9** `StudioAppSmokeTest` cases. Class-load logs contained no `com.studio.drive.*` or `com.studio.app.drive.*` implementation. This tests injected fake assembly. |
| Persistent process | Ready PID matched launcher PID. Three successful PID-scoped `lsof -d cwd` controls, three `lsof -nP -a -p PID -i` checks with no rows, exit 1. |
| Termination | TERM after ready and twice after observing `.sim-owner` before ready. All exited 143, leaving zero roots. Both early cases logged shutdown in progress. |
| Ordinary isolation | No reads or writes under any sentinel settings directory in either unthrottled trace. No recorded simulator socket reads/writes or child starts. See limits below. |
| Fresh processes | 18 invocations, 16 reports, 76 corresponding WAV pairs, all expected exits and no remaining simulator data in the matrix. |

I followed the [handoff reproduction](STUDIO_DRIVE_PHASE2A_HANDOFF.md#reproduction) with `HOME`, `user.home`, `TMPDIR` and `java.io.tmpdir` directed to disposable paths, the original cache explicitly selected by `maven.repo.local`, file logging disabled and a separate sentinel for `studio.data.dir` during replays. The mixer profile denies native access (`studio-mixer/pom.xml:38–51`). Existing reactor tests also reference local evaluation fixtures outside the clone (`ValidationAndDeviceSafetyTest.java:231–236`, `RealLoopAudioDecoderTest.java:61–66`). The 482 count depends on local test inputs, including the optional Walk WAVs. Those tests are separate from the simulator launches.

## Demonstrated findings

P0 blocks trustworthy operation with the public API. P1 identifies a serious ownership, data-loss or lifecycle defect. P2 identifies narrower correctness or evidence gaps. P3 identifies a verification limitation. Priorities refer to this simulation gate.

| ID | Severity | Evidence |
|---|---|---|
| F1 | **P0** | Successful release leaves rendered audio held, using only public Drive calls |
| F2 | **P1** | Cleanup deletes an unclaimed replacement directory, including through a replaced ancestor |
| F3 | **P1** | Nested Swing dispatch lets disconnect retire a press before its listener applies it |
| F4 | **P1** | A second client can terminate another client's hold by changing tabs |
| F5 | **P1** | A queued mutation runs after the originating client disconnects |
| F6 | **P1** | Failed assembly leaks workers and a global dispatcher. A close failure can skip the rest of teardown and appear successful on retry. |
| F7 | **P1** | Fixture close can return before a pending release reaches the disposed window |
| F8 | **P2** | Completed window cleanup can be absent from saved sequence evidence |
| F9 | **P2** | Persistent launcher retains closed simulators in a shared JVM |
| F10 | **P2** | Ordinary interaction can change the mix while status reports a clean start |
| F11 | **P3** | The supplied verifier accepts inconsistent provenance and metadata |

### F1 · P0 · Loss of an automated release at the queue boundary

Sources — [StudioMixerTabPanel.java:634–682](../studio-mixer/src/main/java/com/studio/mixer/ui/StudioMixerTabPanel.java#L634), `1076–1089`, [MixerDriveAdapter.java:192–202](../studio-app/src/main/java/com/studio/app/drive/MixerDriveAdapter.java#L192), [HoldCoordinator.java:203–246](../studio-drive/src/main/java/com/studio/drive/HoldCoordinator.java#L203), [MixEngine.java:121–134](../studio-mixer/src/main/java/com/studio/mixer/MixEngine.java#L121), `235,705–710`.

Use a fresh instance and one connected client per row. Issue the following as separate interactive steps, checking each result. The loop uses exactly the same real listener path as the CLI. No listener injection, clock replacement, direct engine calls or queue edits are needed.

1. Load `mixer.separated-stems`, select `studio.tabs → mixer`, capture 48,000 frames as baseline.
2. Press `mixer.space.hold`, advance 48,000 frames, then release. This leaves a single release command awaiting consumption.
3. Send N pairs of `ui.press` and `ui.release` on the same control, with no intervening render, refresh, tab switch or focus loss.
4. Inspect ownership. Advance twice by 48,000 frames, capture a further 48,000 and compare with baseline. Retry release.

| Surface | N | Last release | UI held / owners | Engine held at frame 240,000 | Late drum delta |
|---|---:|---|---|---|---:|
| Window | 511 | `ok=true, released` | false / 0 | false | 0 dB |
| Offscreen | 511 | same | false / 0 | false | 0 dB |
| Window | 512 | same | false / 0 | **true** | **−12.00000027 dB** |
| Offscreen | 512 | same | false / 0 | **true** | **−12.00000027 dB** |

All four cases reported `degraded=false`. Pad and monitors remained bit-exact. The failing cases rejected retry with `hold_not_owned`. I also reproduced the failure with 512 ordinary unmarked mouse down/up pairs while Drive held the control, followed by one Drive release. Reloading the fixture cleared the stuck engine in that variant.

The first release plus 512 pairs produces 1,025 commands for 1,024 slots. The last accepted command sets the hold. The setter discards the failed push. Both normal confirmation and fallback rely on the panel's automated flag, so the coordinator forgets the only recoverable owner. Rendering another 144,000 frames distinguishes this from normal telemetry lag.

**Expected** — With no other input held, release must either reach the simulated engine and recover or remain explicitly unresolved. The existing real-mode issue belongs to Carbon. Drive must enforce its own simulation guarantee, for example by synchronizing the offline command state on the EDT at relevant input boundaries without rendering frames, reconciling aggregate input and verifying acceptance before retiring ownership. Keep the real drain and queue unchanged. A cap on one sequence cannot protect a persistent client across calls.

### F2 · P1 · The cleanup path can change owners

Sources — `DriveScenarioMain.java:130–133`, [DriveSimFixture.java:68–95](../studio-app/src/main/java/com/studio/app/drive/DriveSimFixture.java#L68), [179–212](../studio-app/src/main/java/com/studio/app/drive/DriveSimFixture.java#L179), `DriveSimLauncherIsolationTest.java:32–47`.

I used only newly created disposable directories. The launcher created an owner-only root. Direct links at `sim-data` or the final root and initially populated roots were rejected. A symlink **inside** a claimed root was safely unlinked and its external sentinel survived. A linked `--drive-home` ancestor was accepted.

Two different substitutions caused data loss.

1. While a window is open, rename its claimed root to a sibling. Create a new ordinary directory at the old path containing only a foreign sentinel. Close the simulator.
2. Independently, rename the whole `sim-data` directory and replace it with a symlink to a disposable directory containing the same leaf name and a foreign sentinel. Close.

In both cases close returned normally, the foreign sentinel disappeared and the actual claimed directory with `.sim-owner` survived. No race inside the directory walk was needed. `Files.walk` avoids following leaf links but resolves ancestors. The empty claim file is never checked on teardown. Local authority to rearrange the parent and knowledge of the leaf are required. I found no remote path to perform that substitution.

**Expected** — Bind destructive cleanup to the claimed directory and its trusted parent. Use a stable directory handle or equivalent identity-preserving operations where available. If identity is uncertain, refuse deletion and report incomplete cleanup. A pathname check followed by a fresh recursive walk still has a substitution interval.

### F3 · P1 · Reentrant release can precede the actual press

Sources — `UiDriver.java:247–255,267–290`, `HoldCoordinator.java:96–149,169–190,209–246`, `EdtExecutor.java:177–193`, `DriveEngine.java:152–156`.

**Fault injection.** I installed a temporary mouse listener ahead of the original mixer listener, preserving the original listener. In `mousePressed` it entered an AWT `SecondaryLoop`, queued client A's `close()` on the EDT, then exited the loop after disconnect returned. This exercises the event reentrancy possible with modal Swing UI. The current stock press listener does not itself open such a loop.

Disconnect dispatched release while the record was `PRESSING`. The panel had yet to set the automated flag. Cleanup recorded `ok=true, released` and removed the owner. The original listener then applied the press. A got `not_permitted`, “Press cancelled”, with `cleanup=released`. Both the aggregate held state and the automated flag were true, the registry was empty and B measured **−12.00000027 dB** after two advances and a capture. Fixture reload failed with “Release physical input before loading a fixture” even though the automated flag was set.

**Expected** — A cancellation during dispatch must stay associated with the original press until its outer listener stack exits. Reconcile or release after that boundary before allowing a new owner. The identity-bound watcher alone cannot order nested dispatch.

### F4 · P1 · A non-owner can end a leased gesture

Sources — `DriveEngine.java:170–178,189–191,222–225`, `OperationExecutor.java:98–113,183–188,225–226,257–263`, `StudioMixerTabPanel.java:380–389,675–682`, `UiDriver.java:225–245`.

Connect A and B with the same display label. A loads the fixture, selects Mixer, presses and renders to −12 dB. B's explicit release correctly returns `hold_not_owned`. B's interactive `ui.select studio.tabs performance` succeeds. After the EDT drains, A has no hold and receives `surface_hidden`. B receives no notice. Return to Mixer and render 48,000 frames. Telemetry is released at 0 dB.

Window safety cleanup is correct. The problem is permission to cause it. Runs and fixture loads exclude outstanding holds, while ordinary steps check recovery and target ownership only. This is a shared cockpit with a serialized call path, so another client can also change controls or advance the common clock between an owner's calls. Separate client IDs do not give independent experiments.

**Expected for persistence** — Enforce one mutating owner during a gesture, or an equally explicit exclusive writer policy. Reject conflicting tab, parameter and clock operations from other clients before dispatch. Preserve user focus/tab safety releases and allow read-only inspection under a documented policy.

### F5 · P1 · A disconnected client's queued click is still authoritative

Sources — `DriveEngine.java:152–167,314–324`, `OperationExecutor.java:98–110,183–187`, `EdtExecutor.java:76–83,125–143`. Compare the in-task checks at `HoldCoordinator.java:107–115` and `CaptureStore.java:58–66`.

Block the EDT on a latch with Mixer selected, then call B's `ui.click mixer.master.model.mute` from a worker. Wait until it is blocked in `EdtExecutor.call` waiting on the queued task. Close B, let that call return, then release the latch within the two-second deadline. The click reported success with one listener and A observed `mixer.master.muted=true`. In the control case where the fixture closed before the queued click, the step returned `cancelled`, the listener counter stayed zero and the root was removed.

**Expected** — A client whose mutation has yet to begin on Swing should lose authority on disconnect. Check client cancellation at the EDT mutation boundary for ordinary actions and fixture setup. Keep dispatched work distinguishable from work still waiting to start. Engine-wide `stop()` alone cannot implement disconnect.

### F6 · P1 · Failure paths lose lifecycle ownership

Sources — `DriveSimFixture.java:81–96,119–141,179–195`, `StudioApp.java:444–481,596–656,683–724`, `PerformanceCockpitPanel.java:284–285,1376–1378`, `StudioMixerTabPanel.java:377–378`, `StudioFrame.java:205–219`, [CockpitShutdown.java:16–54](../studio-app/src/main/java/com/studio/app/CockpitShutdown.java#L16).

**Partial construction.** In a dedicated JVM, install a test `DefaultKeyboardFocusManager` that delegates normally except for throwing when the mixer's dispatcher is added. Attempt two visible opens and check threads and registered dispatchers 1.5 seconds after each. Both calls failed and both roots disappeared.

| Failed opens | `roulette-io` | `real-loops-io` | `studio-wav-looper` | `studio-wav-monitor` | Performance dispatchers |
|---:|---:|---:|---:|---:|---:|
| 1 | 1 | 1 | 2 | 1 | 1 |
| 2 | 2 | 2 | 4 | 2 | 2 |

The fixture only gets a runtime if `assembleCockpit` returns. Failure earlier takes the null-runtime deletion branch. The roulette timer also starts before that point (`PromptRoulettePanel.java:193–202,1153–1155`), with no close on this exit. The table measures workers and dispatchers directly. I did not count timer ticks.

**Partial close.** In another disposable JVM, make removal of the Performance dispatcher throw once. First off-EDT `frame.close()` reported “Incomplete application shutdown”. Second `frame.close()` returned normally. A subsequent fixture close reported the original failure. After 1.6 seconds the frame was undisplayable, its root remained and eight matching workers were alive, including both loopers, monitor, Roulette, Real Loops, two FM9 sync workers and the voicing solver. The frame marks itself closed before invoking the callback. The runtime close list stops at its first exception, and its one-shot future retains that failure.

**Expected** — Register ownership as resources are acquired, unwind partial construction, and attempt independent shutdown actions even if one fails. Keep the failure available to every owner, including repeat frame callers. A retained root on explicit failure is reasonable. Deleting the root while workers remain unowned or returning success on the next frame call is unsafe. Both cases used injected exceptions. I saw no such leaks during the normal repeats.

### F7 · P1 · Shutdown can finish ahead of queued safety cleanup

Sources — `HoldCoordinator.java:169–188,253–260`, `EdtExecutor.java:177–202`, `DriveEngine.java:314–325`, `DriveSimFixture.java:179–195`.

Acquire a hold. Block the EDT, enqueue a fixture close on it, then disconnect the client on another thread. Wait until the release is pending in `EdtExecutor.cleanup` behind close. Unblock the EDT. Immediately after `sim.close()` returned, the root was gone and status still contained `RELEASE_PENDING`. A passive listener observed the release on an undisplayable frame with the directory already deleted. The final journal entry subsequently said `cleanup_complete`, and ownership cleared.

The second cleanup request sees an existing pending release and returns a pending record. `HoldCoordinator.close()` ignores that result. Phase 1.1 allows late safety cleanup after a timeout. Here **close returned success without a timeout**. No directory recreation was seen in this run.

**Expected** — Complete a queued release exactly once before disposal, or explicitly report pending teardown and defer dependent disposal and deletion. Do not have the EDT wait on work queued behind itself. Preserve the case where another caller is already waiting for this release.

### F8 · P2 · A passing sequence can lose its release evidence

Sources — `HoldCoordinator.java:151–168,236–246`, `DriveEngine.java:347–355`, `scenario/ScenarioRunner.java:62–70,112–140`, `evidence/EvidenceWriter.java:86–110`, `ExecutionJournal.java:54–69`.

On a loaded fixture with Mixer selected, run a parsed sequence of press, advance 48,000, select Performance, advance 48,000, assert `mixer.space.held == false`. Publish through `EvidenceWriter`. Result was `passed` and the report's cleanup list was empty. There was no release in `steps.jsonl`. The engine journal **did** have a completed window release for this run, linked to the correct press with reason `surface_hidden`. The shutdown races also showed a cleanup completion only in the engine journal.

The runner only collects holds remaining at finalization. The window can retire one earlier. Once the 2,000-event journal rolls over or the JVM exits, a reader cannot prove how that hold ended from the saved report alone.

**Expected** — Include observed run-scoped release events and their identities in published evidence, separated from replayable client commands. Preserve immutable pending snapshots for genuinely later events and avoid double-counting explicit releases. The supplied positive and negative CLI reports had the expected release provenance.

### F9 · P2 · Persistent launches retain closed windows in a shared JVM

Source — [DriveSimLauncher.java:25–49](../studio-app/src/main/java/com/studio/app/drive/DriveSimLauncher.java#L25).

Alternate `DriveSimLauncher.open(request, false)` with no-scenario `DriveSimLauncher.run(request)`. Directly close each frame, drop strong test references and retain weak references. After eight cycles, EDT barriers and nine GC requests, all three persistent launches and the last of five control frames were reachable. The four earlier controls had cleared. There were zero displayable windows and zero matching workers.

GC timing alone does not establish a leak. Here the code supplies the strong path. The registered shutdown hook captures the completed startup future, which holds the fixture and frame. The persistent return bypasses hook removal. Failed opens leave a hook with a null result. Ordinary one-process-per-window termination bounds this to the process lifetime. The repeat suite calls `open`, bypassing this launcher path.

**Expected** — A normal close in a still-running JVM should retire the registration and release its reference, without introducing an early TERM gap. If retaining a process-only entry point, explicitly separate it from the reusable in-process lifetime.

### F10 · P2 · A changed cockpit still advertises a clean start

Sources — `DriveEngine.java:263–281`, `OperationExecutor.java:54,140–149,225–231`, `StudioMixerTabPanel.java:1016–1030`.

On a new window, select Mixer with Swing and call the actual master mute button's `doClick(0)` without a Drive mutation. I read `cleanStart=true`, `mixer.master.muted=true`, frame zero and disarmed outputs. A peer was unmuted. The reviewed scenario subsequently reset the mix and passed.

**Expected** — Distinguish “no Drive mutations yet” from a known baseline. Make the status accurate or label the guarantee narrowly and require a validated fixture for reproducibility. A history of Drive calls alone cannot characterize a visible interactive cockpit.

### F11 · P3 · The verifier checks PCM more rigorously than provenance

Sources — [verify-drive-evidence.py:42–110](../scripts/verify-drive-evidence.py#L42), `118–152,164–180`.

A one-bit WAV change without a new hash and an incorrect expected surface were both rejected. Separate disposable copies of a passing window report were **accepted** after each of these changes. For edits to `steps.jsonl`, I updated just its byte count and SHA-256 in the manifest.

- Set held drum RMS to +99 dB, assertion count to zero and build identity to an unrelated string.
- Remove the `engine-held` assertion event.
- Change the producer operation for the held capture to `ui.click` in both the event and command.
- Change the release target and command to another control and set its dispatched listener count to zero.

The audit checks links between selected IDs but does not fully compare the resolved command stream, assertion coverage, producer kind, release target, levels or build. These are internal consistency checks, separate from authentication of files controlled by their writer. Compare against the expected invocation and reviewed scenario if using the verifier as a gate. No evidence of tampering was seen in the fresh matrix.

## Architecture and isolation assessment

### Shared path and clock ownership

- [StudioApp.java:115–141](../studio-app/src/main/java/com/studio/app/StudioApp.java#L115) reserves the lowercase `--drive` prefix before settings or bridge construction. The window script injects `--drive=sim`. Both scripts source `drive-java.sh` and share `DriveScenarioMain.execute/parse/Request.replay` (44–63, 67–147). The window branch adds lifecycle management. I found no second scenario interpreter.
- `DriveSimFixture.java:101–141,166–172` prepares one set of stores and mounts one seven-tab cockpit. `StudioDriveHost.java:13–21` indexes the real frame or offscreen tabs, never both. The actual `StudioFrame`, panels, listeners, engine telemetry and offline render are involved. The renamed-frame test, control fault probes and measured PCM corroborate the source. The frame's 16 ms playhead poll (`StudioFrame.java:143–145`) does not advance the mixer.
- `DriveEngine.java:170–234,327–355,393–414` serializes callers with an operation lock. `ScenarioRunner` orchestrates validation and cleanup. Single steps, sequences and scenarios converge on `OperationExecutor`. `ScenarioOps.java:96–129` restricts setup. Direct interactive `setup.fixture` returned `invalid_scenario`. `FixtureLoader.java:33–45,65–87` reads named regular fixtures and invalidates the old generation before mutation. The tests cover prior-capture invalidation, dirty state, depth permutations, failed runs and per-client capture ownership. A continuing sequence inherits state.
- A second fixture clock claim was rejected. `StudioMixerTabPanel.java:249–281,356–363,685–687` requires offline stub backends and disabled live timers. `MixerDriveAdapter.java:44–65,89–120,264–273` checks eligibility and disarmed sessions, resets and validates the baseline and renders on Drive's clock. `CaptureStore.java:52–94` checks cancellation and frame continuity in blocks of up to 4,800. I saw no independent mixer tick. This is an application ownership convention. Trusted Java code can still reach the panel and engine directly. Keep raw components and adapters out of any client interface.
- **Carbon's boundary is preserved.** The mixer diff consists of 23 additions and two deletions in the panel. Buttons became accessible for disabling, the isolated window removes WAV drop handlers and disables WAV/device/arming controls, and its key dispatcher filters focus and window origin. `restrictToSimulation()` is called on the visible fake branch. No changes to `MixEngine`, queue draining, output sessions or live timing. F1 establishes that the existing ignored-full condition also matters to manually clocked simulation.
- Ordinary startup still supplies its settings store and takes the original frame placement/preferences paths. The shared frame now marshals direct close to Swing. A nonblank `studio.data.dir` affects the ordinary settings helper too (`StudioSettings.java:444–451`). The null-store test also affects any other ephemeral caller. I found no ordinary-mode regression in the safe coverage. Production bootstrap and live behavior were deliberately excluded.

### Resource boundaries and measurements

I rejected bare `--drive`, unsupported mode, `--drivers`, name without mode, duplicate mode, conflicts with fake flags in either order, missing option value, traversal-like name, tab override and headless window launch. Each returned 2 before creating simulator data. Parser tests also cover screenshot, DB, bridge and incompatible evidence options. The guard is literal and case-sensitive. A direct `StudioApp` invocation with only `--Drive=sim` or `-drive=sim` would miss it by inspection (`StudioApp.java:115–139,1121–1140`). I did not run such a command. Use the dedicated script as the launch boundary and decide which near-miss spellings must fail closed before exposing direct invocation.

`DriveSimFixture.java:101–128` supplies a private companion, kit path, prompt DB, preset directory, favorites, Real Loops and corpus fallback. Assembly uses fake services, fake sinks and stretcher, a null LLM handle payload, no settings or event store and no owned bridge (`StudioApp.java:444–481,540–580,596–676`). Profiles and FM9 FX profiles derive from the instance root. The scene-remote file derives from the FX store's parent (`Fm9WorkbenchController.java:393–397`). AI and conductor actions are guarded (`StudioMenuBar.java:124–133,342–359`, `AiProgressionDrawer.java:166–169,371–376`). The ephemeral frame skips desktop registration and delayed bounds persistence (`StudioFrame.java:120–141`).

With same-name windows I traversed every tab, called the guarded settings actions, saved and listed a private profile, persisted scene-remote settings and a favorite, rescanned loops, changed mute and replayed the reviewed scenario. Profile counts were 1 and 0. The other clock stayed at zero. The first root stayed gone after 1.8 seconds. All four mixer WAV buttons and both arm buttons were disabled. The component scan found no handler advertising file-list import. The mixer removes the actual card handlers and the discovered-source menu is fed by the empty private companion (`StudioMixerTabPanel.java:301,689–701,769–775,1531–1568`). I did not invoke an OS file picker or inject an OS drop.

I seeded `.practice-studio`, `.javabot`, `.jam-deck` and a separate settings override with disposable files. I examined Java Flight Recorder file reads and writes separately, including startup and exit. The default JFR template throttled file events to 100/s even at threshold zero and missed the positive read control. I discarded that trace for isolation claims. I set `enabled=true`, `threshold=0ms` and `throttle=off` for `jdk.FileRead`, `jdk.FileWrite`, `jdk.SocketRead` and `jdk.SocketWrite`, and enabled `jdk.ProcessStart` and `jdk.NativeLibrary`.

| Unthrottled recording | File reads | File writes | Private settings reads / writes | Sentinel paths | Socket I/O / process starts |
|---|---:|---:|---:|---:|---:|
| Fresh window Drums Only, no retained WAVs | 3,307 | 18 | 1 / 1 | 0 | 0 / 0 |
| Six-window interaction and listener JVM | 3,207 | 59 | 6 / 6 | 0 | 0 / 0 |

The interaction trace included the private scene-remote temporary file. No PortAudio library appeared. The Mac process mapped system CoreMIDI frameworks, and Java loaded sampled-audio file readers. These observations alone do not indicate device use. Class logs showed no concrete Java Sound device providers, `MidiSystem`, CoreMIDI transport, live PCM sink or HTTP sidecar on the exercised paths. The sentinel directories stayed unchanged. The broader disposable home accrued tool caches, including Python bytecode, so I did not equate a whole-home timestamp test with a file-access audit.

The counts differ from the handoff's 3,611/174. They depend on launch, caching, event settings and retention. Both positive controls and the absence of sentinel events matter more. JFR does not cover every native call, metadata lookup or a socket opened and closed without I/O. PID sampling can miss short-lived sockets. Combined with the early route, fake bindings and code inspection, the measurements support zero unexpected simulator sockets and no production store access on the exercised paths. They do not prove an OS sandbox.

### Adversarial window and shutdown checks that held

| Challenge | Observed |
|---|---|
| Focus loss, tab switch and return | Installed focus listeners and hierarchy changes cleared the real panel and owner. After the release interval, tab-loss tests recovered all four taps. A retained old watcher invoked after a new press left the new hold intact. |
| Hidden, disabled, zero-size, iconified and detached targets | Disabled returned `disabled`. Hidden, zero-size and a frame reporting `ICONIFIED` returned `not_visible`. A removed target returned `unknown_target`. Disabling after press still allowed cleanup. Replacement triggered the original hold's stale-target fallback, with no release delivered to the replacement. |
| Modality and input | Application-modal blocked both windows. Document-modal blocked only its owner. A dialog key did not engage either mixer. With two mixers visible, an in-process Space press held only the focused one, survived Drive press/release and cleared on key-up. Unmarked mouse overlap also survived an ordinary Drive release. |
| Lease and faults | 400 ms lease test released through the listener and only notified its owner. An added throwing press listener led to error and cleanup. A throwing release listener produced `domain_fallback`. A 2.44 s press stall reported `in_flight`. A similar release stall retained `RELEASE_PENDING` until completion. Subsequent renders returned to rest. Watcher count returned to baseline. |
| Active shutdown | Four independent scenario/sequence runs held while awaiting an impossible condition. Nine competing frame, fixture and engine close calls per run, with direct disposal in two runs. All four reports returned `error/cancelled`. One completed release per journal. No remaining hold, tracked worker, dispatcher, peer or active root in those cases. |
| Delayed release | Blocking the release listener during off-EDT fixture close returned “Incomplete application shutdown” at about 6.01 s, with the hold pending and root retained. Unblocking and joining again completed teardown. |
| Assembly interruption | Pre-interruption passed the supplied regression. Interruption while a mount was queued behind a blocked EDT still waited at 6.3 s. After unblocking, assembly threw `InterruptedException` and left no workers, dispatcher, frame or root. |

These tests exercise Swing event processing. Physical key delivery, focus transfer by the desktop, actual pointer hit testing and pixels remain unverified. A separate injected no-op replacement listener accepted press dispatch and produced a `HELD` registry entry while panel and telemetry remained false after rendering (`UiDriver.java:247–255,325–343`, `HoldCoordinator.java:117–128`). Treat ownership as a recovery obligation. Application effect still requires observation. The real listener and the reviewed scenario assertions provide that distinction.

## Independent audio and evidence audit

I used fresh JVMs through both scripts with `--scenario`, `--drive-home`, fresh `--evidence` destinations, `--keep-audio` and the requested depth parameters. I replayed window first. The supplied verifier passed the combined matrix. A separate Python reader used the raw interleaved float payload, checked RIFF length, stereo 48 kHz format, finite samples, per-tap hashes, recomputed RMS and peak, and compared bytes directly. It did not import the supplied verifier or Drive DSP code.

| Cases per surface | Exit and location | Retained WAVs per surface |
|---|---|---:|
| Drums Only ×2 | 0, both passed, 336,000 frames each | 24 |
| Depth −6 dB ×2, −12 and −24 dB | 0, all passed, 336,000 frames each | 48 |
| Depth −6.05 dB | 2, `(parameters)`, `invalid_parameter`, zero operations, zero frames | 0 |
| All Backing | 1, `assertion_failed` at `rest-intact`, 192,000 frames, only `model.right` failed among protected taps | 4 |
| Missing file | 2 at file validation, before assembly or evidence | 0 |

All **76 pairs** matched byte for byte. On each surface the repeated Drums Only and −6 runs matched, as did Drums Only and depth −12. Both model baseline channels measured **−15.01030 dBFS RMS**, both monitors **−21.01030 dBFS**, comfortably above −40 dBFS. Positive-going zero crossings on the model channels agreed with 330 Hz drums and 550 Hz pad.

Each positive has 48,000 setup frames then six 48,000-frame captures, baseline through recovery. For sample index `i = 1..48000`, I multiplied the phase-aligned baseline by `(10 ** (depthDb / 20)) ** f`. The exponent is `min(1, i/24000)` for attack, 1 for held, and `(48000-i)/48000` for release. I measured held gain separately from the ratio of summed squares. Maximum absolute sample errors were below the required `1e-7`.

| Measured plateau | Attack | Held | Release |
|---:|---:|---:|---:|
| −6.00000 dB | 1.487e−8 | 1.431e−8 | 1.892e−8 |
| −12.00000 dB | 1.627e−8 | 5.503e−9 | 1.847e−8 |
| −24.00000 dB | 1.474e−8 | 1.155e−9 | 1.511e−8 |

The pad and both monitor channels were bit-exact throughout the positives. All four channels matched baseline in tail and recovery. The negative reduced **both** model channels by 12 dB while preserving both monitors. The earlier engine and UI checks succeeded. This is the intended wrong-bus failure.

**Negative cleanup is correct under the manual clock.** I continued a fresh negative in the same visible instance. At frame 192,000 the UI and automated flag were false, ownership was empty, and the last telemetry still said held at −12 dB. I captured the next 48,000 frames without any intervening reset. Both model channels followed the expected release, maximum errors 1.85e−8 left and 2.17e−8 right. The monitors were unchanged. The following 48,000 frames matched the original baseline on all four taps. At frame 288,000 the engine reported false and 0 dB. `MixerDriveAdapter.java:127–138,187–203` reads the last published snapshot. Preserve this timing and label the telemetry frame and release-dispatch status separately. A hidden advance would change the experiment. F1 persisted through explicitly rendered recovery time.

**Provenance.** I checked all 16 distinct run IDs, 16 client IDs and 16 instance IDs, 372 unique top-level operation IDs, 76 unique capture IDs and 228 listed artifacts. I compared resolved commands with the actual scenario sources through the failure point and cleanup, verified source and fixture hashes, generation zero and frame zero at entry, generation one for executed steps, operation order and frame ranges, producer and release links, artifact inventory, byte lengths and hashes. Executed runs had disarmed start/end snapshots. Reports identified the requested surface, `sim`, `drive`, simulated audio and no hardware. No screenshots were published. The negative's nested release belongs to its enclosing cleanup operation.

A returned PCM copy could be changed without changing the stored sample. Mutation of the manifest snapshot was rejected. A second publication into an existing destination failed. A failed sequence with synthetic home, bearer and token canaries left none in published text or the engine journal, omitted the sensitive command and included no pixels. These are useful controls. Pattern redaction cannot recognize arbitrary private text. Publication is exclusive for cooperating writers, without a claim of tamper-proof storage.

## Architectural risks and evidence limits

- **Lifecycle bounds.** `DriveSimFixture.java:83–88` uses an unbounded mount join. `DriveSimLauncher.java:28–33` bounds a shutdown hook's wait, while `CockpitShutdown.java:33–52` bounds an off-EDT caller's wait. Neither bounds the code running inside a stuck EDT listener. I reproduced a delayed join and eventual recovery. A permanent block or forced kill could leave private data. Keep cancelled installations owned until they settle.
- **Production capabilities in unused paths.** `PromptRoulettePanel.java:63,727–744` still owns an `AudioSnippetPlayer` that can call `AudioSystem.getClip()` (`AudioSnippetPlayer.java:37–65`). The private empty index, empty candidate list and null target guard prevented a reachable audition in the reviewed configuration. I found no ordinary route to populate it with user data. Do not infer device isolation for populated prompt fixtures. Require a fake/disabled audition path before making that data available.
- **Process globals.** Standalone launch sets `fm9.log.disableFile` and installs a global theme. `Fm9DiagnosticLog.java:25–34,76–80,100–106` caches logging policy and a potentially home-derived log path at class initialization. The shell scripts set logging policy before class loading. Shared-JVM tests used disabled logging and mostly skipped theme installation. No guarantee was established for embedding alongside an already initialized production runtime. Keep the dedicated simulator process boundary.
- **Provenance and paths.** `scripts/drive-java.sh:12–24` stamps the current Git checkout, even when reusing class files. My classpath was rebuilt at the reviewed tip. A skipped build after switching revisions can mislabel evidence by construction. CLI paths are trusted local inputs. `DriveScenarioMain.java:100–125,136–142` accepts caller-selected files and destinations. Do not expose that filesystem authority to clients. Restrict future requests to reviewed scenarios and fixtures and service-owned evidence paths.
- **Connection identity.** `DriveEngine.run` creates a scenario-local owner, while `step`, `sequence` and `loadFixture` take engine-issued clients. Preserve correlation to the requesting connection separately. Use a stable instance ID even for identical labels. Never interpret the actor string or display name as authority. The planned transport still needs reliable disconnect, authorization, size limits and per-instance isolation. None was implemented or tested here.

## Handoff reconciliation and exit criteria

I reproduced the handoff's test totals, repeat counts, expected exits, audio measurements and byte comparisons. The build ID differs only because the tip includes the handoff. The trace counts and whole-home cache activity are discussed above. I also reproduced ordinary focus and tab reconciliation, process termination, the inert smoke path and nominal worker cleanup. The handoff's bounded cleanup and ownership results describe the cases it tested. They do not generalize to saturation, reentrant cancellation, path substitution, partial failure or already-queued cleanup.

I recommend a focused hardening pass before Phase 2B.

1. **Make release and recovery verifiable.** Run F1 at 511, 512 and beyond on both surfaces, including human overlap, lease expiry and disconnect. After every confirmed automated release with no other owner, bounded explicit recovery renders must match all four baseline taps. Force F3 and require no orphaned automated flag, no false completion and no loss of retry authority. Keep Carbon's real-mode work untouched.
2. **Protect the data root.** Exercise both F2 substitutions, leaf links, populated roots and a normal inner link. No foreign data may be removed. Lost identity must produce an explicit safe failure. Verify that successful cleanup removes exactly the claimed root.
3. **Define the single-writer rule and cancellation boundary.** Run F4–F5 with identical labels, multiple clients and delayed EDT dispatch. No non-owner gesture interruption or queued mutation after disconnect. Preserve fast safety cleanup, generation invalidation and correctly scoped notices.
4. **Close the lifecycle gaps.** Test injected failures at several assembly and shutdown stages, including F6–F7, interrupted mount, direct/repeated close, concurrent close and TERM. All callers must agree on completion. No post-success listener delivery, undeclared pending hold, accumulating hook, worker, timer, dispatcher, displayable window or recreated root. Explicitly cover repeated persistent launches in one JVM if supported.
5. **Keep evidence truthful.** Include completed automatic releases in run evidence, distinguish operator changes from clean state, and add negative verifier cases for missing assertions, wrong producer and wrong release provenance. Repeat the clean reactor, all repeat tiers, fresh WAV matrix and unthrottled isolation tests with the new adversarial cases.

**Final gate — NO-GO for persistent MCP integration.** Retain the existing module boundaries, shared executor, simulator adapter and real Swing listener path. No new framework is justified. The requested review stops here.

### Local reproduction notes

The temporary audit directory for this review is `/private/tmp/drive-review.xZOaKZC7`. It is disposable and may be cleared by the host. This report contains the procedures and observations independently of that directory. The scripts, Java probes, evidence and logs were kept outside the working tree. I removed the three known probe roots left by the intentional substitution and close failures after inspecting their contents. There were no remaining `.sim-owner` files in the audit directory.

For a fresh reproduction, use the handoff's offline classpath command in a clean local checkout. Put temporary probes in package `com.studio.app.drive`, compile against `studio-app/target/classes` plus the contents of `studio-app/target/drive-run.classpath`, and use the launcher flags for native denial and disabled file logging. Use a graphical JVM, a fresh disposable home and a distinct private drive home per test. I compiled the following F1 snippet with imports for `java.nio.file.Path`, `java.util.List`, `java.util.Map` and `com.studio.drive.scenario.Step`. Run it off the EDT with `Path disposableHome` and `int pairs` set for each trial. The two fresh window runs returned −15.01 dBFS at 511 pairs and −27.01 dBFS at 512 against the same −15.01 dBFS baseline.

```java
var req = DriveScenarioMain.parse(new String[] {
    "--drive=sim", "--drive-home", disposableHome.toString(),
    "--fixtures", Path.of("drive", "fixtures").toString()
}, true);
try (var sim = DriveSimLauncher.open(req, false);
     var client = sim.engine().connect("review")) {
    var engine = sim.engine();
    var target = Map.<String, Object>of("target", "mixer.space.hold");
    var down = Step.of("ui.press", target);
    var up = Step.of("ui.release", target);
    var tick = Step.of("audio.advance", Map.of("frames", 48000));
    engine.loadFixture("mixer.separated-stems", client);
    engine.step(Step.of("ui.select", Map.of("target", "studio.tabs", "option", "mixer")), client);
    var base = engine.sequence(List.of(Step.of("measure.capture",
        Map.of("frames", 48000, "as", "base"))), client);
    engine.step(down, client);
    engine.step(tick, client);
    engine.step(up, client);
    for (int i = 0; i < pairs; ++i) {
        if (!Boolean.TRUE.equals(engine.step(down, client).get("ok"))) throw new AssertionError();
        if (!Boolean.TRUE.equals(engine.step(up, client).get("ok"))) throw new AssertionError();
    }
    var late = engine.sequence(List.of(tick, tick, Step.of("measure.capture",
        Map.of("frames", 48000, "as", "late"))), client);
    System.out.println(engine.status());
    System.out.println(engine.observe("mixer.space"));
    System.out.println(base.captures().get("base").summary());
    System.out.println(late.captures().get("late").summary());
}
```

The exact local harnesses are `probe/Boundaries.java` (pair counts, teardown ordering, saved evidence), `Probe.java` (ordinary input, clients, recovery, path replacement), `WindowProbe.java` (nested dispatch, modal and input cases, stores), `Life.java` and `CloseFailure.java` (lifecycle and parent substitution). `pcm.py`, `tamper.py`, `process.py`, `read.py`, `matrix.sh` and `repeat.sh` cover the independent measurements and regression runs. Path-substitution probes must use only their own disposable control directories.
