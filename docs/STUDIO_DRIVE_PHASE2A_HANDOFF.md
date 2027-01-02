# Studio Drive Phase 2A handoff

January 1, 2027 · `studio-drive` · starting point `b08fc8e` · verified build `f739c7d`

**Ready for Phase 2A review. Work stops here.** This implements commit 4 of the [plan](STUDIO_DRIVE_PLAN.md) on the [Phase 1.1 architecture](STUDIO_DRIVE_PHASE1_1_HANDOFF.md). The isolated simulator opens a real seven-tab Swing window. Reviewed audio scenarios passed on that window and in separate offscreen JVMs. All 76 corresponding WAV files matched byte for byte.

The launcher has no endpoint, socket, token, instance file, bridge or MCP client. The listener in B1 belongs to commit 5. The Phase 2A expectation is zero network sockets. There were no model calls, external services, production settings, physical devices, OS input automation, screenshots or listening tests. [Carbon’s command queue work](MIXER_REALMODE_COMMAND_QUEUE_NOTE.md) remains separate. No changes were made to `MixEngine`, command draining or the real audio clock.

## Launch and replay

Run from the repository root with a graphical session, JDK 25 or newer, Python 3 and a populated offline Maven cache.

```sh
./scripts/run-drive-sim.sh
./scripts/run-drive-sim.sh --drive-name review --drive-home .drive
./scripts/run-drive-sim.sh --scenario drive/scenarios/mixer-give-me-space-drums-only.json --keep-audio
./scripts/run-drive-sim.sh --scenario drive/scenarios/mixer-give-me-space-depth.json --param depthDb=-6 --keep-audio
```

Without a scenario the window stays open until closed. The title begins with the app display name followed by `[DRIVE SIM]`. The optional name is a display label, default `sim`. Two windows may have the same label. Each has its own instance ID, data directory, mixer and hold owners. The ready line includes the PID. The offline mixer clock moves only when Drive renders frames. Ordinary clicks alone do not advance it.

With a scenario the launcher shows the window, runs it once, publishes evidence and closes. The offscreen command remains `scripts/drive-run.sh <scenario.json>`. Both commands accept `--param`, `--keep-audio`, `--fixtures`, `--drive-home` and a fresh `--evidence` directory. The default evidence destination is `.drive/runs/<runId>`. Exit codes are 0 for pass, 1 for a failed expectation, 2 for an error and 3 for completion without assertions. Raw pixels remain omitted. Evidence and test logs stay local and outside Git.

## Changes and regressions

| Commit | Change |
|---|---|
| `74bbcd1` | One fake assembly mounts either the offscreen tabs or the real `StudioFrame`. Only the mounted root is indexed. Both surfaces share the exclusive simulator clock, adapter, bounded teardown and private stores. |
| `07a4dd4` | `StudioApp` reserves Drive flags before normal settings, service and bridge initialization. Only `--drive=sim` is accepted. The two scripts share an offline build. Both call the same request parser, `DriveEngine.run`, `ScenarioRunner`, `OperationExecutor` and atomic evidence writer. |
| `222372a` | Window focus loss and a hidden hold surface schedule release of the original hold through `HoldCoordinator`. The journal correlates the press and cleanup. A document-modal dialog blocks its own document. Shutdown cancels queued application work and preserves cleanup. |
| `7caadf6` | Install the process shutdown hook before claiming a root. Join startup before disposal. Marshal direct frame close onto the Swing event dispatch thread (EDT), including interrupted callers. |
| `f739c7d` | The independent Python verifier checks the requested surface, hold and release provenance, disarmed outputs, protected taps, gain curves and cross-surface WAV equality. |

The first adversarial run reproduced three failures. Focus loss and tab changes each cleared the mixer while the registry still reported `HELD`. A document-modal dialog prevented action in a second simulator. Later tests caught an observation after shutdown and a queued wait reaching a disposed frame. An early TERM probe left a claimed directory before the hook was moved. The failed probe's private data was removed. Repeats after the repairs passed.

### Isolation and lifecycle

- The fixture claims an empty directory under `<drive-home>/sim-data/`. Settings, companion and kit paths, favorites, prompt DB, presets, Real Loops, profiles, FX profiles and derived FM9 scene-remote configuration are private. The app has no user settings store, LLM client, event store or owned bridge. The normal settings helper honors a nonblank `-Dstudio.data.dir`. Drive injects instance paths directly and never switches the JVM's data directory or home between instances.
- The simulator skips desktop preferences registration and bounds persistence. The ordinary placement helper can save on a timer and again on hide. An ephemeral frame uses the same initial sizing without a delayed writer. AI and conductor settings, WAV import and drop, output device changes and arming are disabled in the isolated window. The mixer's JVM-wide key dispatcher ignores other windows and dialogs in this mode.
- The window tier uses mounted components, unmarked in-process mouse events, Swing focus listeners, a real modal dialog, an in-process key event, a replaced control, lease expiry, cancellation and actual window disposal. It checks visible and enabled state, zero-size refusal, cross-client ownership, confirmed release and PCM recovery. The explicit focus-loss test supplies a window event to the installed listeners. These checks make no claim about physical input, OS focus delivery or pixel hit testing.
- Closing the window, direct close and TERM share the same cleanup. The startup join in the shutdown hook and the off-EDT cleanup join each have a six-second bound. A permanently blocked EDT or a forced kill can leave a private root. Timed-out cleanup and late events retain the Phase 1.1 semantics.

## Verification

Java 27.0.1.1 on macOS. The clean offline reactor passed **482 tests** with zero failures, errors or skips. Module totals were 13 events, 10 roulette, 57 harmonic, 205 FM9, 21 mixer, 94 Drive and 82 application. The device-free mixer profile was enabled. Existing HTTP contract tests use local test doubles on ephemeral ports.

| Separate checks | Result |
|---|---|
| Core repeats | 10 of 10, 94 tests each |
| Application Drive repeats | 5 of 5, 30 application tests each, including 100 offscreen cycles |
| Opt-in `DriveWindowIT` | 5 of 5, 11 tests each, including 100 visible cycles |
| Twenty-cycle window test | Alternated window-closing events and caller close with an outstanding leased press. All 24 channel hashes matched within each group. No surviving displayable frame, held control, private root or new tracked worker. |
| Two simultaneous windows | Independent IDs, private stores and clock positions. Persisted favorites and scene-remote settings in one, closed it, replayed in the other and checked again past the bounds-save delay. |
| Standalone process | Three PID-scoped `lsof` samples had zero Internet sockets. TERM after readiness and twice during startup exited 143 with no simulator data left. Early termination can log JVM shutdown in progress. |
| Isolation trace | A fresh visible replay with a disposable home and separate default-directory override recorded 3,611 Java file reads and 174 writes. Both included the private settings file. Neither included the sentinel directories. No socket reads, socket writes, child process starts or PortAudio library appeared. Sentinels remained unchanged. |
| Inert path | Nine existing `StudioAppSmokeTest` cases passed with class-load tracing. The injected fake cockpit loaded no Drive implementation classes. Normal production startup was excluded. |
| Rejection checks | Unsupported and malformed Drive options and a headless visible launch exited 2 before creating data. A one-bit change in a disposable WAV copy and an offscreen report presented as window evidence were both rejected. |

The local audit directory is `.drive/phase2a-62D0mXX8/`. The final matrix is in `window/` and `offscreen/`. The combined independent check is in `combined.log`. Earlier probes and failed regression logs are separate from the matrix.

### Audio and evidence

The 16 fresh-JVM evidence directories have distinct run, client and instance IDs, build `f739c7d`, starting generation zero and starting frame zero. Each surface had six passes, an invalid depth and an intentional wrong-bus failure. A missing scenario on each surface returned 2 before creating evidence. All runs declared simulation, no hardware and the expected surface. The [independent verifier](../scripts/verify-drive-evidence.py) recomputed the source, artifact and per-channel hashes and decoded the float WAVs using the Python standard library.

| Measured held level | Maximum attack error | Maximum held error | Maximum release error |
|---:|---:|---:|---:|
| −6.00000 dB | 1.49e−8 | 1.43e−8 | 1.89e−8 |
| −12.00000 dB | 1.63e−8 | 5.50e−9 | 1.85e−8 |
| −24.00000 dB | 1.47e−8 | 1.16e−9 | 1.51e−8 |

The positive scenarios rendered 336,000 frames each. The reference uses the phase-aligned baseline and interpolates in dB over 24,000 attack frames and 48,000 release frames. Maximum allowed absolute error is 1e−7. The pad and both monitor channels matched throughout. All four taps matched during tail and recovery. Drums Only and the −12 dB parameterization produced identical WAVs. The repeated Drums Only and −6 dB runs matched independently on each surface.

The −6.05 dB case returned 2 with `invalid_parameter` and zero operations. The All Backing negative returned 1 at `rest-intact`. Only `model.right` changed among the protected taps. Both model channels measured the −12 dB gain and both monitors stayed bit-exact. The negative ends while held. Its cleanup dispatches a confirmed release, and the UI returns to rest. The final telemetry snapshot still describes the last rendered block because this negative has no post-release advance. Recovery is verified separately by the positives and the tab-loss test.

## Reproduction

Use Bash from the repository root. The window tests are deliberately selected separately to avoid opening windows during ordinary unit tests. They require a display and fail if headless.

```bash
set -eu
mkdir -p .drive
audit=$(mktemp -d "$PWD/.drive/phase2a-XXXXXXXX")
mkdir -p "$audit/home"/{.practice-studio,.javabot,.jam-deck} "$audit/tmp"
for d in .practice-studio .javabot .jam-deck; do
  echo unchanged > "$audit/home/$d/sentinel"
done
touch "$audit/before"
drive_maven() {
  mvn -o -Duser.home="$audit/home" -Dmaven.repo.local="$HOME/.m2/repository" \
    -Djava.io.tmpdir="$audit/tmp" -Dfm9.log.disableFile=true "$@"
}
drive_maven -Pdrive-simulation clean test
for i in {1..10}; do drive_maven -pl studio-drive test; done
for suite in 'Drive*Test' DriveWindowIT; do
  for i in {1..5}; do
    drive_maven -Pdrive-simulation -pl studio-app -am test \
      -Dtest="$suite" -Dsurefire.failIfNoSpecifiedTests=false
  done
done
drive_maven -Pdrive-simulation -pl studio-app -am -DskipTests compile \
  dependency:build-classpath -Dmdep.outputFile=target/drive-run.classpath -Dmdep.includeScope=runtime
```

Continue in the same shell. Each invocation opens its own JVM. Keep the window session free of competing input during the deterministic captures.

```bash
drive_case() {
  local name="$1" expected="$2" file="$3" result=0
  shift 3
  STUDIO_DRIVE_SKIP_BUILD=1 \
    JAVA_TOOL_OPTIONS="-Duser.home=$audit/home -Djava.io.tmpdir=$audit/tmp -Dstudio.data.dir=$audit/home/.practice-studio" \
    "$script" --scenario "$file" --drive-home "$audit" --keep-audio \
      --evidence "$audit/$surface/$name" "$@" || result=$?
  test "$result" -eq "$expected"
  test -z "$(find "$audit/sim-data" -mindepth 1 -print)"
}
scenarios=drive/scenarios
drums="$scenarios/mixer-give-me-space-drums-only.json"
depth="$scenarios/mixer-give-me-space-depth.json"
for surface in offscreen window; do
  script=./scripts/drive-run.sh
  if [ "$surface" = window ]; then script=./scripts/run-drive-sim.sh; fi
  drive_case drums1 0 "$drums"
  drive_case drums2 0 "$drums"
  drive_case depth6a 0 "$depth" --param depthDb=-6
  drive_case depth6b 0 "$depth" --param depthDb=-6
  drive_case depth12 0 "$depth" --param depthDb=-12
  drive_case depth24 0 "$depth" --param depthDb=-24
  drive_case invalid 2 "$depth" --param depthDb=-6.05
  drive_case negative 1 "$scenarios/negative/mixer-give-me-space-all-backing.json"
  drive_case missing 2 "$audit/missing.json"
  test ! -e "$audit/$surface/missing"
done
test -z "$(find "$audit/home" -newer "$audit/before" -print)"
python3 scripts/verify-drive-evidence.py --surface window --compare-offscreen "$audit/offscreen" \
  "$audit/window"/{drums1,drums2,depth6a,depth6b,depth12,depth24,invalid,negative}
```

For the process check, start the persistent launcher and use the PID printed in its ready line. Run `lsof -nP -a -p "$pid" -d cwd` to confirm the process is visible, then `lsof -nP -a -p "$pid" -i` to check for sockets. The latter yielded no rows and exit 1. Close the window and check its simulator root is gone. For the independent I/O trace, enable JDK Flight Recorder events `jdk.FileRead`, `jdk.FileWrite`, `jdk.SocketRead`, `jdk.SocketWrite` and `jdk.ProcessStart` at a zero threshold on a fresh scenario JVM. Use a disposable home and override with sentinel files. Confirm both private settings events as a positive control. These measurements cover the exercised paths and do not establish a general OS sandbox.

**Review boundary.** Any transport, authentication, session forwarding, MCP client demonstration or later workflow requires a separate decision. This gate gives no clearance for hardware or live operation.
