# Studio Drive Phase 1.1 implementation handoff

January 1, 2027 · `studio-drive` · reviewed baseline `b661331` · verified implementation `75bd635`

**Recommendation — GO for a separately scoped, isolated simulation Phase 2.** All four hardening milestones and the final verification gate passed. Phase 2, the window launcher and MCP have not started. The evidence covers an offscreen Swing application and rendered PCM. It says nothing about physical input, connected devices, live audio or listening quality.

The [independent review](STUDIO_DRIVE_PHASE1_REVIEW.md) records the original reproductions and source line numbers against `b661331`. The [Phase 1 handoff](STUDIO_DRIVE_PHASE1_HANDOFF.md) is historical. This document supersedes its API, evidence, lifecycle and test instructions. The [approved plan](STUDIO_DRIVE_PLAN.md) remains separate, as does [Carbon’s real-mode queue work](MIXER_REALMODE_COMMAND_QUEUE_NOTE.md). No changes were made to `MixEngine` or its command queue.

## Implementation and regressions

The first runs below count failing regression cases, including errors, before the corresponding repairs. Focused test selections differed by milestone. The final suite ran the entire reactor.

| Milestone | Commit | Failing cases before repair | Focused tests passing after repair |
|---|---|---:|---:|
| 1. Ownership and recovery | `f60ba83` | 6 core + 1 mixer | 89 |
| 2. Lifecycle and reproducibility | `c6f5dec` | 4 | 86 |
| 3. Evidence and execution contracts | `fb60a05` | 14 | 110 |
| 4. Complete gesture verification | `1b3a64f` | 8 | 121 |

`4e10d61` preserved the review. `7d5580b` strengthened the assembled mixer timeout test and shared listener path. Two further regressions reproduced interrupted teardown and incorrect release correlation before `9dd6939` fixed them. `75bd635` added the independent evidence verifier and the device-free mixer test profile.

| Review | Repair and regression evidence |
|---|---|
| D1 · stranded release | `DriveRecoveryTest` exercises blocked dispatch, interruption, listener failure, retry, shutdown and late completion. `DrivePhysicalHoldTest` reaches −12 dB on the assembled mixer, times out a release behind a blocked Swing event dispatch thread (EDT), then verifies all four taps recover bit for bit. |
| D2 · global ownership | `DriveEngineInteractiveTest` and `DriveRecoveryTest` reject cross-client release and capture use, including matching actor labels. Automated mouse events use the production listener with separate input state. `DrivePhysicalHoldTest` preserves preexisting button and concurrent key state. |
| D3 · lost failure report | Reports finish from the last confirmed frame. Blocked scenarios and sequences return the original failure, snapshot availability and cleanup status. The journal records deferred completion. |
| D4 · leaked workers | `CockpitShutdown` shares one EDT teardown across runtime owners, stops timers and checks worker termination. `DriveLifecycleTest` covers repeated close, concurrent roots, interrupted callers and 20 cycles in one JVM. |
| D5 · contaminated fixture | `FixtureLoader` starts a generation before setup mutation and invalidates prior captures. `MixerDriveAdapter` resets the panel, sources, transport, levels, mutes, solos, monitoring, processors and envelope, then validates the baseline. Tests cover −6 dB followed by the default, a failed run, dirty controls, repeated gestures and the clean-start flag. |
| D6 · audio false positives | `DriveEnvelopeTest` injects eight faults into each positive scenario. `DriveHonestyTest` retains the disconnected-control and wrong-bus checks. See the measured results below. |
| D7 · mutable or mixed evidence | Run, operation and capture IDs are unique across instances. `DriveContractsTest` checks defensive PCM copies, nested immutable snapshots, duplicate names, exclusive destinations and failed staging. Each retained WAV links to its capture, generation and producing operation. |
| D8 · missing commands | `DriveContractsTest.replayResolvedCommandsAgainstFreshFixture` serializes the resolved journal commands, checks `commands.json`, parses them and runs them on a second toy fixture. Both verified results, final state and per-tap hashes agree. |
| D9 · lease starvation and inaccurate notices | Expiry and disconnect can schedule cleanup during a wait. Release targets the original component. Blocking, replacement, notice timing and press/release ID correlation have regression coverage in `DriveRecoveryTest`. |
| D10 · contract gaps | `DriveContractsTest` covers ambiguous and hidden targets, release-all expectations, delayed effects, clock mismatch, aggregate limits, invalid later slider settings, malformed PCM, deadlines, redaction and omitted pixels. |

## Contracts for callers

`DriveEngine` remains the public facade in `studio-drive`. JUnit, the CLI, reviewed scenarios, sequences and single steps share `OperationExecutor`. `ScenarioRunner` orchestrates validation, execution and cleanup. `HoldCoordinator`, `ClientContext`, `FixtureLoader`, `CaptureStore`, `ExecutionBudget`, `AssertionEvaluator` and `ExecutionJournal` separate the responsibilities identified in the review. Studio-specific assembly and adapters stay in `studio-app`. Dispatch, observation and verification remain distinct. A successful run without assertions returns `completed_unverified`.

- Use `try (var client = engine.connect("actor"))` and pass that object to `step`, `sequence` and `loadFixture`. The label is descriptive. Keep the issued identity for the connection lifetime and close it on disconnect. `client.drainNotices()` belongs to that client. A future transport still needs authentication and a reliable disconnect signal.
- Interactive presses take a wall-clock lease. Sequences and scenarios release their own holds at run end. Release interactive holds before starting a run or reloading a fixture. Pending or failed recovery remains visible in `status()` and blocks conflicting actions. Only listener completion or a confirmed adapter fallback retires the hold. A release completion identifies the release operation and links the preceding `pressOperationId`.
- A timed-out report is an immutable observation. It may still say `pending` after the EDT recovers. Consult the bounded 2,000-event journal for `cleanup_complete` and late events. A permanently blocked listener cannot be forcibly stopped. Off-EDT shutdown reports incomplete teardown after a bounded wait and can leave the private root for diagnosis.
- Each reviewed scenario explicitly loads `mixer.separated-stems`. The default is Drums Only at −12 dB with 500 ms attack and 1,000 ms release. Any residual release settles in silence before logical frame zero. A continuing sequence records its starting state and inherits the current clock. Allow 48,000 frames after release when comparing repeated gestures. Use distinct capture names within a client and generation. Referencing a prior capture includes its original producer in the report.
- A simulator claims an empty private root for settings, profiles, FM9 FX, the derived scene-remote store and window bounds. It permits one engine. The mixer adapter checks offline simulation, stub outputs, disabled preview timing and disarmed sessions. The host no longer takes a clock-ownership boolean.

### Limits and evidence

Resolved requests are checked before dispatch. A run permits 128 steps, an ad hoc sequence permits 32 and a fixture permits 32 setup operations. Advances and captures share 1,440,000 frames at 48 kHz. Rendering yields between blocks of at most 4,800 frames. The default execution deadline is 30 seconds with cooperative cancellation. Lock acquisition and safety cleanup have separate waits. A capture context permits 16 names and 32 MiB of PCM. Connected clients share a 64 MiB retention limit and the engine accepts up to 32 clients.

For replay, start with the same fixture and starting conditions. Select version 1 journal events for the run with `block == SEQUENCE`, in order, and parse the array of their `command` values with `ScenarioParser.parseSequence`. Eligible sequence evidence includes that array as `commands.json`. Use `engine.sequence` on a fresh client. Include earlier setup and capture producers when replaying work that depends on previous state. Compare assertions, final state and PCM hashes. IDs and timing are unique to each execution.

Evidence is staged beside the destination, guarded by an exclusive publication marker and renamed atomically. Supply a fresh destination on a filesystem supporting atomic moves. JSON redaction covers home paths, common credential fields, token patterns and long strings. A command requiring redaction is marked non-replayable. **Raw screenshots are omitted** because arbitrary Swing painters can expose sensitive content. The manifest declares `screenshotPolicy` as `omitted`. Redacted tree and state snapshots remain available when the EDT responds. Treat evidence as local data. Pattern-based filtering cannot detect arbitrary secrets.

## Final verification

The clean offline reactor on Java 27.0.1.1 passed **478 tests**, up from 432 at review, with zero failures, errors or skips. The module totals were 12 events, 10 roulette, 57 harmonic, 205 FM9, 21 mixer, 93 Drive and 80 application. The opt-in `drive-simulation` profile denies native access in the mixer test JVM so the existing backend test exercises its unavailable-device branch without enumerating audio devices. No hardware, external services, model calls or production settings were used.

- All 10 core repeats passed with 93 tests each. All five application repeats passed with 28 application Drive tests each.
- The five repeats included 100 assemble/run/close cycles in groups of 20 per JVM. All 24 PCM hashes matched within each group. Each root was deleted and no new `roulette-io`, `real-loops-io`, `studio-wav-looper` or `studio-drive-hold-lease` worker survived.
- Eight fresh-JVM evidence directories had distinct run IDs and the clean build identity `75bd635`. Six positive runs passed. The wrong-bus negative exited 1 at `rest-intact` with only `model.right` changed among protected taps. An off-grid −6.05 dB request exited 2 with `invalid_parameter` and zero operations. A separate missing-file check also exited 2. No simulator data remained under the CLI data root.

### Independent PCM and evidence check

[The Python verifier](../scripts/verify-drive-evidence.py) uses only the standard library. It reads the manifests, event stream, fixture and scenario sources and raw float WAVs. It checks the artifact inventory, byte lengths, SHA-256 values, identities, producing operations, frame alignment and channel hashes, then independently computes the held level and drum trajectory. Changing one bit in a disposable WAV copy caused rejection.

Each positive run renders 336,000 frames. After 48,000 frames of setup, six one-second windows cover baseline, attack, held, release, tail and recovered. The baseline must have energy on every tap at the −40 dBFS threshold. For sample `i` starting at one, the reference interpolates in dB by `min(i / rampFrames, 1)` and multiplies the phase-aligned baseline by the corresponding linear gain. Attack spans 24,000 frames and release spans 48,000. The maximum allowed absolute sample error is `1e-7`.

| Measured held depth | Max attack error | Max held error | Max release error |
|---:|---:|---:|---:|
| −6.00000 dB | 1.49e−8 | 1.43e−8 | 1.89e−8 |
| −12.00000 dB | 1.63e−8 | 5.50e−9 | 1.85e−8 |
| −24.00000 dB | 1.47e−8 | 1.16e−9 | 1.51e−8 |

The pad and both monitor channels were bit-identical to baseline throughout. All four channels were bit-identical during tail and recovery. The two Drums Only runs matched byte for byte across 12 WAVs, as did the two −6 dB runs. All 12 Drums Only WAVs also matched the −12 dB depth scenario.

| Injected fault | Detecting assertion in both positive scenarios |
|---|---|
| 100 ms monitor dropout during attack or release | `attack-intact` or `release-intact` |
| Held polarity inversion at the correct RMS | `held-gain` |
| Silent monitor | `audible` |
| Shortened attack or release | `attack-gain` or `release-gain` |
| One missing attack sample | `attack-gain` |
| Changed pad sample in the tail | `tail-intact` |

## Reproduction

Run from the project root in Bash or Zsh with a populated offline Maven cache, Python 3 and a graphical JVM session for offscreen Swing. Use a fresh working directory for each audit. Generated evidence and logs stay outside Git.

```sh
set -e
mkdir -p .drive
audit=$(mktemp -d "$PWD/.drive/phase11-XXXXXXXX")
mkdir -p "$audit/home" "$audit/tmp"
drive_maven() {
  mvn -o -Duser.home="$audit/home" -Dmaven.repo.local="$HOME/.m2/repository" \
    -Djava.io.tmpdir="$audit/tmp" -Dfm9.log.disableFile=true "$@"
}
drive_maven -Pdrive-simulation clean test
for i in {1..10}
do
  drive_maven -pl studio-drive test
done
for i in {1..5}
do
  drive_maven -Pdrive-simulation -pl studio-app -am test \
    -Dtest='Drive*Test' -Dsurefire.failIfNoSpecifiedTests=false
done
drive_maven -Pdrive-simulation -pl studio-app -am -DskipTests compile \
  dependency:build-classpath -Dmdep.outputFile=target/drive-run.classpath \
  -Dmdep.includeScope=runtime
```

Use the same shell for the fresh JVMs. The helper checks each expected exit code, including the wrong-bus assertion failure and both input errors.

```sh
drive_case() {
  local name="$1" expected="$2" file="$3" result=0
  shift 3
  STUDIO_DRIVE_SKIP_BUILD=1 \
    JAVA_TOOL_OPTIONS="-Duser.home=$audit/home -Djava.io.tmpdir=$audit/tmp" \
    ./scripts/drive-run.sh "$file" --drive-home "$audit" --keep-audio \
      --evidence "$audit/$name" "$@" || result=$?
  test "$result" -eq "$expected"
}
scenarios=drive/scenarios
drums="$scenarios/mixer-give-me-space-drums-only.json"
depth="$scenarios/mixer-give-me-space-depth.json"
drive_case drums1 0 "$drums"
drive_case drums2 0 "$drums"
drive_case depth6a 0 "$depth" --param depthDb=-6
drive_case depth6b 0 "$depth" --param depthDb=-6
drive_case depth12 0 "$depth" --param depthDb=-12
drive_case depth24 0 "$depth" --param depthDb=-24
drive_case invalid 2 "$depth" --param depthDb=-6.05
drive_case negative 1 "$scenarios/negative/mixer-give-me-space-all-backing.json"
drive_case missing 2 "$audit/missing.json"
test -z "$(find "$audit/sim-data" -mindepth 1 -print)"
python3 scripts/verify-drive-evidence.py \
  "$audit"/{drums1,drums2,depth6a,depth6b,depth12,depth24,invalid,negative}
```

## Remaining boundary

The next phase needs a separate windowed verification tier for focus changes, real input paths, modal dialogs and control replacement. Any future remote access must preserve the issued owner across requests, close it reliably on disconnect, isolate its data root and restrict evidence exposure. The current results support starting that isolated work. They provide no clearance for live mixer operation or deployment.
