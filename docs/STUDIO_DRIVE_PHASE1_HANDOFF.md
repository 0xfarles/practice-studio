# Studio Drive — Phase 1 implementation handoff

> Historical snapshot at `b661331`. See the [independent review](STUDIO_DRIVE_PHASE1_REVIEW.md) and [Phase 1.1 handoff](STUDIO_DRIVE_PHASE1_1_HANDOFF.md) for current contracts, verification commands and Phase 2 readiness.

**Date:** January 1, 2027
**Branch:** `studio-drive`, four commits on top of `main` at `f0180c4`. Nothing is pushed. `main` is untouched.
**Status:** Phase 1 (commits 0–3 of `docs/STUDIO_DRIVE_PLAN.md`) is complete. Work is stopped here for an independent architecture and implementation review. Commit 4 has not been started.
**Plan for the rest:** `docs/STUDIO_DRIVE_PLAN.md` is the approved plan, unchanged. Sections 6–10 cover commits 4–6 and Phases 4–6. Notes for whoever continues are in section 9 below.

## 1. What Phase 1 delivers

A model-free regression test that operates the Studio Mixer through its real controls and proves the result from rendered audio, plus tests that break the application on purpose and check that the scenario fails at the right step.

- **The scenario.** It opens the mixer tab, changes the Give Me Space target to All Backing and back to Drums Only (checking the engine's resolved bus set after each change), holds the real hold surface through its mouse listener, and then measures the Model Send and Room Monitor PCM.
- **The result.** Drums drop 12.00 dB on the Model Send. The pad on the Model Send and both Room Monitor channels are identical to the bit. After release everything returns identical to the bit.
- **Three ways to run it.** JUnit, a command-line runner in a fresh JVM, and (from Phase 2) an agent over MCP. All three use the same engine and the same operations.
- **No device, model, network, window or user data is involved.** The application is assembled entirely on fakes under a directory the run owns.

## 2. Commits

| Commit | Hash | Contents |
|---|---|---|
| 0 | `37e0927` | Handoff moved in from `mrt3-goose`; approved plan copied to `docs/STUDIO_DRIVE_PLAN.md`; `docs/MIXER_REALMODE_COMMAND_QUEUE_NOTE.md` for Carbon. No code. |
| 1 | `cea8cf3` | New module `studio-drive`: IDs, UI driver, EDT executor, holds, scenario format and runner, audio probe and PCM statistics, evidence. 63 tests on a toy Swing app. |
| 2 | `50da7b1` | Stable IDs on the mixer and the main tabs; one shared offscreen tab root; ID catalog test. |
| 3 | `0e7a068` | Mixer adapter, simulated-application fixture, command-line runner, fixture and scenario files, replay and honesty tests. |

This handoff is a fifth, documentation-only commit.

Size: `studio-drive` is 3,865 lines of main code and 1,861 of tests. The application side adds 602 lines of main code and 621 of tests. Changes to existing production files total 70 inserted lines and 8 removed, in three files: `StudioMixerTabPanel.java` (37 lines, tags only), `StudioApp.java` (the offscreen tab root and two tab keys) and `StudioFrame.java` (tab keys).

## 3. Architecture as built

```
studio-mixer   sets plain client properties ("studio.drive.id", …); no new dependency
studio-drive   NEW, depends only on Jackson and slf4j
    com.studio.drive            DriveEngine, DriveAdapter, DriveIds, DriveError, DriveException
    com.studio.drive.ui         UiDriver, UiNode, EdtExecutor, HoldRegistry, UiCapture
    com.studio.drive.audio      AudioProbe, Capture, PcmStats, WavFloatWriter
    com.studio.drive.scenario   Scenario, Step, ParamDecl, ParamRef, Fixture, ScenarioOps,
                                ScenarioParser, ScenarioRunner, RunReport
    com.studio.drive.evidence   EvidenceWriter, Redactor
studio-app     com.studio.app.drive: MixerDriveAdapter, DriveSimFixture, StudioDriveHost, DriveScenarioMain
               com.studio.app:       StudioTabKeys
drive/         fixtures/*.json, scenarios/*.json, scenarios/negative/*.json
scripts/       drive-run.sh
```

**One execution path.** `DriveEngine.execute(step, block, context)` runs every operation. `run(scenario, params)`, `sequence(steps, actor)`, `step(step, actor)` and `loadFixture(name, actor)` all go through it, so a scenario file, an ad-hoc sequence and a single interactive step behave identically.

**How actions reach the application.** `UiDriver` resolves an ID and acts in the same event-dispatch-thread task:

| Control | Call | What runs |
|---|---|---|
| Tabs | `setSelectedIndex` of the page carrying the stable key | the pane's change listeners |
| Combo | `setSelectedItem` of the item whose enum name matches | its action listeners |
| Slider | `setValue` after converting real units by the declared scale | its change listeners |
| Button | `doClick(0)` | its action listeners |
| Hold surface | `dispatchEvent` of a left-button `MOUSE_PRESSED` or `MOUSE_RELEASED` | its mouse listeners |

It refuses anything a user could not do: unknown or duplicated ID, disabled, hidden, on an unselected tab, behind a modal dialog, or a hold surface with no listener.

**What a result claims.** `accepted` and `dispatched` for an action; `observed` only if the step carried an `expect` that held, otherwise explicitly `null`; `verified` only for assertions. A run with no assertions is `completed_unverified`, never `passed`.

**Clock.** In the simulator the mixer engine has no clock thread. `MixerDriveAdapter` exposes `MixEngine.renderOffline` as an `AudioProbe`, and Drive calls it on the event dispatch thread. Audio time moves only when a step advances it. The probe refuses to advance if either output is armed.

**Holds.** An interactive press takes a wall-clock lease (5 s by default, 60 s maximum) and is released through the UI when it expires, with a notice for the next caller. A press inside a scenario or sequence has no timer and is released at the end of the run, including after a failure.

**Timeouts.** `EdtExecutor` gives each task a claim flag. If the caller times out first, the task is a no-op when the dispatch thread reaches it. If the task had already started, the result is reported as `in_flight`, Drive refuses further actions with `busy` until it ends, and a press in that state is tracked as possibly held so cleanup releases it. A queued release is the only thing allowed to run late.

**Isolation.** `DriveSimFixture` builds the whole application with `StudioApp.assembleCockpit` on fakes, handing it only paths under one directory, including an empty stand-in for the companion repository. The seven tabs go on an offscreen `JTabbedPane`; no window is created.

**Branding.** No identifier, operation name, error code, scenario or fixture contains the product name; `DriveContractsAreBrandFreeTest` enforces it. Tabs are selected by the keys the `--tab` flag already uses (`StudioTabKeys`), never by title.

## 4. Test results

All figures are from this machine on January 1, 2027, with `mvn -o` and Homebrew OpenJDK 27.0.1.1 (compiler release 25).

**Baseline before any change (`f0180c4`):** `mvn -o clean test`, BUILD SUCCESS, 357 tests, 0 failures. This also answers the open question about Carbon's Milestone 4 suite: it passes.

**After commit 3 (`0e7a068`):** `mvn -o clean test`, BUILD SUCCESS, 432 tests, 0 failures, 0 skipped, 38 s.

| Module | Before | After |
|---|---|---|
| studio-events | 12 | 12 |
| studio-roulette | 10 | 10 |
| studio-harmonic | 57 | 57 |
| studio-fm9 | 205 | 205 |
| studio-mixer | 21 | 21 |
| studio-drive | — | 63 |
| studio-app | 52 | 64 |

No existing test was modified.

**New test classes**

| Class | Tests | What it establishes |
|---|---|---|
| `UiDriverTest` | 13 | Actions reach real listeners; refusals for ambiguous, unknown, disabled, hidden, modal, no-listener, wrong kind; typed metadata |
| `EdtExecutorTest` | 4 | A timed-out action never runs later; an in-flight one blocks further actions; cleanup may run late |
| `DriveEngineInteractiveTest` | 9 | Lease expiry releases through the UI with a notice; ownership; stale control; stuck press; fixtures without a scenario |
| `ScenarioParserTest` | 8 | Unknown versions, operations, fields and parameters are rejected; setup is confined to setup blocks |
| `ScenarioRunnerTest` | 16 | Pass only on evidence; fail at the detecting step; cleanup after failure; parameters; sequence determinism; await |
| `PcmStatsTest` | 4 | Level, bit-exactness, residual, hashing; float WAV keeps every sample |
| `EvidenceWriterTest` | 4 | Manifest, journal, artifact hashes; audio only on failure or request; no home path in evidence |
| `DrivePackageBoundaryTest` | 2 | Drive imports nothing from the application or from a protocol layer |
| `DriveContractsAreBrandFreeTest` | 3 | No product name in sources, scenarios, fixtures or identifiers |
| `DriveIdCatalogTest` | 1 | The mixer exposes exactly 29 IDs; arm, device, dialog and preset controls carry none |
| `DriveScenarioReplayTest` | 7 | Reviewed scenarios pass on the real application; identical audio across runs; depth at three values; tabs retitled |
| `DriveHonestyTest` | 4 | Broken UI-to-engine link, wrong bus, and missing fixture each fail at the right step |

**Repeats for the timing-sensitive tests.** `studio-drive` tests 10 of 10 passes; application Drive tests 5 of 5 passes.

**Command-line runner, fresh JVM each time**

| Run | Result |
|---|---|
| Give Me Space, Drums Only | PASSED, exit 0. 5 UI steps, 2 domain setup operations, 7 audio steps, 12 assertions, about 70 ms of run time |
| Same scenario twice | Identical capture levels and PCM hashes |
| Depth scenario, `--param depthDb=-6 --keep-audio` | PASSED, exit 0; six float WAV files written |
| Negative scenario | FAILED, exit 1, at `rest-intact`, "Taps that changed: [model.right]" |
| `--param depthDb=-6.05` | ERROR, exit 2, `invalid_parameter`, nothing ran |
| Missing scenario file | exit 2 |

**Independent checks of the evidence**

- The exported WAV's left and right samples hash to the per-tap values in the manifest, and the file hash matches its artifact record.
- A separate Python calculation on the exported WAVs gives −6.0000 dB for the depth run.
- Two depth runs produce byte-identical WAV files.
- After the runs, nothing under `~/.practice-studio`, `~/.javabot` or `~/.jam-deck` was newer than a marker file created beforehand, and no simulator data was left in `.drive/sim-data`.

**Mutation checks on production code.** I temporarily edited `StudioMixerTabPanel.java`, ran the scenario, and restored the file with `git checkout` each time.

| Break | Result |
|---|---|
| `setGiveMeSpaceButtonHeld` no longer calls `engine.setGiveMeSpaceHeld` | FAILED at `engine-held`: "Expected true but found false". The label check before it passed. |
| The target combo's listener no longer calls `engine.setGiveMeSpaceTarget` | FAILED at `engine-all`: "Expected [pad, drums, real_loops] but found [drums]" |

**What the first scenario measured** (from `.drive/runs/phase1-final/manifest.json`, commit `0e7a068`):

| Tap | Baseline | Held | Change |
|---|---|---|---|
| `model.left` (drums) | −15.01 dB | −27.01 dB | −12.00 dB |
| `model.right` (pad) | −15.01 dB | −15.01 dB | bit-identical |
| `monitor.left` | −21.01 dB | −21.01 dB | bit-identical |
| `monitor.right` | −21.01 dB | −21.01 dB | bit-identical |

The bit-exact comparison was an inferred property in the plan. It now holds in practice, so the tolerance fallback was not needed.

**Evidence classes.** Everything above is simulated audio on an offscreen UI. None of it is visible-window, hardware or listening evidence, and the manifests say so (`audio: simulated`, `surface: offscreen`, `hardware: none`).

## 5. Acceptance criteria for Phase 1

| # | Criterion | Status |
|---|---|---|
| A1 | Full suite green, existing tests unmodified | Met: 432 tests, 0 failures |
| A2 | Scenario passes under JUnit and the runner; two runs give identical hashes | Met |
| A3 | Broken link, wrong bus, broken target listener and no fixture fail at the stated step; EDT timeout tests hold | Met |
| A4 | 5 UI steps and the fixture's 2 domain operations, counted separately; engine target checked after each change | Met |
| A5 | Mixer diff is tags only; behaviour without Drive unchanged | Met: 37 added lines, all client properties |
| A6 | Depth scenario passes at −6, −12, −24 dB; bad values refused before anything is dispatched | Met |
| A7 | Manifest records parameters, clock and artifact hashes; kept audio matches and is identical across runs | Met |
| A8 | Retitling changes no result; no contract contains the product name | Met for tab titles. The window title cannot be tested until there is a window (Phase 2). |

## 6. Deviations from the plan

None changes the architecture, scope or contracts in a way that affects later phases. They are listed so a reviewer does not have to find them.

| Plan | As built | Why |
|---|---|---|
| Runner is headless | Runner sets `-Dapple.awt.UIElement=true` instead of `-Djava.awt.headless=true`. No window is created, but a graphical session is required. | The application cannot be assembled headless: `Fm9ToneChatPanel` asks the toolkit for the menu shortcut key and throws `HeadlessException`. I did not change FM9 code. |
| `assert.unchanged` takes `match` or `toleranceDb` | It takes `match: "bitExact"` or `maxResidualDb` | "Residual level relative to the reference" is unambiguous; a bare tolerance in dB was not |
| `assert.ui` takes `text`, `selected`, `enabled`, `value` | `text`, `value`, `enabled` | `value` already covers selection for tabs, combos and toggles |
| Error codes as listed | Added `not_observed` and `internal_error` | A dispatched action whose stated expectation did not hold needed its own code |
| `stale_target` raised by the driver | The driver reports a vanished control as unknown; the engine, which knows it pressed it, reports `stale_target` and calls the adapter fallback | A control that has left the tree cannot be found, so only the hold record can tell the two cases apart |
| Operations serialized on one daemon thread | Serialized by a lock; the caller's thread does the work | Same guarantee, fewer moving parts |
| `HoldRegistryTest`, `RedactorTest` | Covered inside `DriveEngineInteractiveTest` and `EvidenceWriterTest` | The behaviour that matters is visible only through the engine |
| Exit codes 0, 1, 2 | Added 3 for a run with no assertions | It is neither a pass nor a failure |
| Scenario step `engine-target` | Replaced by `engine-all` and `engine-drums` | The approved adjustment to exercise the target selector |
| File list for commit 2 | Added `StudioTabKeys.java` | One place for the tab keys instead of three |
| `drive/README.md` | Not written yet | It belongs with the MCP setup in commit 5; this document covers reproduction until then |
| Four commits | Five, counting this handoff | You asked for the handoff after the plan was written |

Two engine capabilities planned as MCP tools already exist as engine methods, because the runner needed them: `DriveEngine.sequence` (the deterministic press, advance, measure, release path) and `DriveEngine.loadFixture`. Both are tested. Commit 5 only has to expose them.

## 7. Known limitations

**About what the evidence covers**

- **Offscreen is not a window.** Nothing that depends on a showing window is exercised: the spacebar path, automatic release on focus loss or tab switch, the mixer's 33 ms refresh timer, menu accelerators, or `StudioFrame`'s own tab listener that stops a Real Loops audition. The plan addresses this in Phase 2 by running the same scenario in a real window.
- **Modal detection is tested with an injected probe.** The real implementation (`UiDriver.REAL_WINDOWS`) scans the JVM's windows and has not been exercised with an actual dialog.
- **Only the mixer is on Drive's clock.** The looper, Groove Lab and the fakes still run on their own wall-clock threads. No scenario depends on them yet.
- **Bit-exact comparison depends on loop alignment.** Captures must start a whole number of 48,000-frame loops after the fixture loads. The runner does not check this. A misaligned scenario would fail wrongly; it could not pass wrongly.
- **Engine state is read from telemetry, which the engine publishes when it renders.** A state assertion should follow an audio advance. The scenarios do this.

**About isolation**

- The runner and the tests pass only simulator paths to `assembleCockpit`, and no user directory was modified in the checks above. However, `assembleCockpit` in fake mode still names two shared temp directories for profiles (`StudioApp.java:523`, `:618` on this branch), and the real window would still bind its bounds to the real data directory. Neither was touched in Phase 1 runs. Both are fixed by commit 4, as planned.
- `mvn -pl studio-app` alone no longer resolves, because `studio-drive` is not installed in `~/.m2` and I did not install it. Use `-am`, or run `scripts/run-studio.sh`, whose `mvn install` step installs it.

**About the implementation**

- `DriveEngine` is about 1,100 lines and holds step execution, holds, fixtures and status. It could be split; I left it whole so the single execution path is easy to follow.
- After every step the engine asks the probe for the frame position in a second dispatch-thread task. It is cheap but redundant.
- If a listener never returns, Drive stays `busy` until the process is restarted. There is no forced recovery.
- `RunReport.toManifest` writes `audio: simulated` and `hardware: none` as constants. That is true of every engine that can exist today and must become computed when another mode is added.
- Listener counts in `dispatched` include listeners installed by the look and feel on tabs and combos. They are informational.
- The timing tests use 150 ms thresholds. They passed every repeat here; a much slower machine might need larger values.
- `await` is implemented and tested on the toy application only. No reviewed scenario uses it until Groove Lab.
- IDs exist for bus play, stop, mute, solo and monitor mute, and for master mute, and `ui.click` works on them, but no scenario exercises them yet.

**Not part of this work**

- The real-mode mixer command-queue findings are documented for Carbon and not fixed.
- `StudioMixerPanelUiTest` still hard-codes a path under the companion repository.
- `mrt3-goose` has uncommitted modifications to five files that I did not make or touch. My only change there was removing the untracked handoff file that now lives in this repository.

## 8. Reproducing the verification

Run from `/Users/farles/git/practice-studio` on branch `studio-drive`. Each command is one line. Nothing here needs a network, a model or a device.

| Purpose | Command | Expect |
|---|---|---|
| See the commits | `git log --oneline f0180c4..HEAD` | five commits |
| Confirm the mixer change is tags only | `git diff f0180c4 HEAD -- studio-mixer` | 37 added lines of client properties |
| Full suite | `mvn -o clean test` | BUILD SUCCESS, 432 tests |
| Drive core only | `mvn -o -q -pl studio-drive test` | 63 tests, no output on success |
| Application Drive tests | `mvn -o -q -pl studio-app -am test -Dtest='Drive*Test' -Dsurefire.failIfNoSpecifiedTests=false` | 12 tests, no output on success |
| Run the scenario without a model | `./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-drums-only.json` | `PASSED`, exit 0 |
| Parameterized, keeping audio | `./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-depth.json --param depthDb=-6 --keep-audio --evidence .drive/runs/depth-6` | `PASSED`; WAVs under `.drive/runs/depth-6/audio` |
| Negative scenario | `./scripts/drive-run.sh drive/scenarios/negative/mixer-give-me-space-all-backing.json --evidence .drive/runs/neg; echo "exit=$?"` | `FAILED` at `rest-intact`, exit 1, `failure.png` written |
| Determinism across JVMs | `for i in 1 2; do ./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-drums-only.json --evidence .drive/runs/det-$i >/dev/null 2>&1; done; diff <(jq -S .captures .drive/runs/det-1/manifest.json) <(jq -S .captures .drive/runs/det-2/manifest.json) && echo DETERMINISTIC` | `DETERMINISTIC` |
| User data untouched | `touch /private/tmp/drive-marker && ./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-drums-only.json >/dev/null 2>&1; find ~/.practice-studio ~/.javabot ~/.jam-deck -newer /private/tmp/drive-marker -print` | no output |
| Evidence summary | `jq '{result,params,surface,clock,audio,hardware,counts,failedStep,build}' .drive/runs/depth-6/manifest.json` | `passed`, `depthDb: -6.0` |
| Step journal for a failure | `jq -c 'select(.ok==false)' .drive/runs/neg/steps.jsonl` | the `rest-intact` entry with per-tap results |
| Independent level check on exported audio | `python3 -c "import struct,math;r=lambda p:open(p,'rb').read()[58:];L=lambda b:[struct.unpack_from('<f',b,i)[0] for i in range(0,len(b),8)];rms=lambda x:math.sqrt(sum(v*v for v in x)/len(x));d='.drive/runs/depth-6/audio/';print(round(20*math.log10(rms(L(r(d+'held.model.wav')))/rms(L(r(d+'baseline.model.wav')))),4))"` | `-6.0` |

The evidence from my own runs is still in `.drive/runs/` (gitignored): `phase1-final`, `det-1`, `det-2`, `depth-6`, `depth-6b`, `neg`, `badparam`, `mutation-1`, `mutation-2`, `after-restore`.

**Repeating a mutation check by hand.** In `StudioMixerTabPanel.java`, delete the line `engine.setGiveMeSpaceHeld(isGiveMeSpaceHeld());` inside `setGiveMeSpaceButtonHeld`, run the scenario with the runner, and expect `FAILED` at `engine-held`. Then restore with `git checkout -- studio-mixer/src/main/java/com/studio/mixer/ui/StudioMixerTabPanel.java`.

**Toolchain notes.** In the agent's shell `java` on `PATH` is a stub, so the runner looks for `$STUDIO_DRIVE_JAVA`, then `$JAVA_HOME`, then `/opt/homebrew/opt/openjdk/bin/java`. Set `STUDIO_DRIVE_SKIP_BUILD=1` to reuse the last build. The runner does not install anything into `~/.m2`.

## 9. For the review, and for continuing afterwards

**Suggested reading order**

1. `drive/scenarios/mixer-give-me-space-drums-only.json` and `drive/fixtures/mixer.separated-stems.json`: the contract in 40 lines.
2. `studio-drive/.../ui/UiDriver.java`: how an action reaches a listener and what is refused.
3. `studio-drive/.../DriveEngine.java`, method `execute` and the five `execute…` methods it calls.
4. `studio-drive/.../ui/EdtExecutor.java`: the timeout guarantee.
5. `studio-app/.../drive/MixerDriveAdapter.java` and `DriveSimFixture.java`: the only code that knows the application.
6. `studio-app/.../drive/DriveHonestyTest.java`: what "fails for the right reason" means here.

**Questions worth a reviewer's judgment**

- Is a client property the right carrier for IDs, and is "no ID means unreachable" an acceptable permission boundary for the simulator phases?
- Is synthetic event dispatch to the hold surface an acceptable stand-in for a real press, given that the listener path is identical but hit-testing and focus are bypassed?
- Should `DriveEngine` be split before more operations are added?
- Are the `accepted`, `dispatched`, `observed`, `verified` stages the right vocabulary, and is `null` for an unstated expectation clear enough in results?
- Is the lease model (5 s default, release through the UI, notice on the next call) the right recovery for interactive holds?
- Is an offscreen root an acceptable surface for the regression tier, with the window tier added in Phase 2?

**For whoever continues with commit 4**

- The application cannot run headless. The sim launcher in commit 4 shows a real window anyway, so this only affects the runner, which already handles it.
- `DriveSimFixture` is the assembly recipe commit 4 should reuse; `DriveSimLauncher` adds the window, the per-run data directory override and the instance file.
- The two shared temp directories in `assembleCockpit` and the window-bounds binding in `StudioFrame` are the isolation leaks left to close.
- `DriveEngine.sequence`, `loadFixture`, `step`, `tree`, `observe`, `status` and `drainNotices` are the methods the MCP tools in commit 5 map onto. Notices are not yet attached to responses automatically; the tool layer should drain them into each reply.
- The approved decisions stand: D1 (scope, with this checkpoint), D2 (client configuration is generated, not written into user settings), D3 (mixer race stays with Carbon).
