# Studio Drive Phase 2A.1 handoff

January 1, 2027 · `studio-drive` · verified implementation `f643bd1`

**Ready for a second independent adversarial review. Phase 2B remains NO-GO pending that review.** The reproduced 512-pair failure on both surfaces now recovers to baseline without advancing a single implicit frame. The corrected simulator retains ownership through nested Swing dispatch, rejects unauthorized writers, binds deletion to open directory handles and coordinates dependent teardown with safety cleanup. The fresh windowed and offscreen runs produced **76 byte-identical WAV pairs**. No MCP work or push was performed.

The [independent review](STUDIO_DRIVE_PHASE2A_REVIEW.md) is the defect specification. The [Phase 1.1 handoff](STUDIO_DRIVE_PHASE1_1_HANDOFF.md) remains the execution contract subject to the refinements below. See also the [Phase 2A instructions](STUDIO_DRIVE_PHASE2A_HANDOFF.md) and [Carbon's note](MIXER_REALMODE_COMMAND_QUEUE_NOTE.md).

## Revisions and scope

The only initial working-tree entry was the untracked independent review. Its SHA-256 before and after was `534b5968c589d5b65633d2b7fc445af5b07542ba30c2300020f7eebbb3557e19`. The first commit in this series contains only that document. The final handoff commit has the verified implementation as its parent. Use `git log -1 --format=%H -- docs/STUDIO_DRIVE_PHASE2A_1_HANDOFF.md` for the documentation revision.

| Revision | Purpose |
|---|---|
| `b08fc8ef609c108abb89751dcd573f8703e56fbd` | Phase 1.1 baseline |
| `f739c7d19c18cd7057e9ea2134d55985753b3b20` | Reviewed Phase 2A code |
| `5e9fecb68d09be93890c4782fa23cb1d6957b228` | Starting HEAD |
| `511cef565a8727164c821db5ff884968b15d2b08` | Preserve independent Phase 2A adversarial review at NO-GO |
| `b5323ff90ca11e097c3f53f3cae258020efb1db7` | Confirm aggregate hold delivery on the exclusive offline clock without advancing telemetry |
| `e31a50fbd001d17844fc2aeedb9bddb1bfe95ad9` | Keep press ownership through nested Swing dispatch and let EDT teardown claim queued releases |
| `d7b27d954e7b14eb9579438172e97b84b9d1286f` | Restrict gesture writers and recheck client authority at Swing dispatch and fixture generation |
| `b16cf130d97ff328cd725af5864eb30c58cac1ed` | Publish ordered run-scoped safety completions separately from replayable commands |
| `36695ec7e5cd69e0fcc30fba08a3c7f520e328bf` | Pin simulator storage handles and verify ownership before descriptor-relative cleanup |
| `c3d6bf2d18f204c2d8b1a6d3869ce690235fe082` | Unwind partial cockpit assembly and make every owner join safety cleanup and disposal |
| `60aa51b4e8c036b980d62808f5c98c00610abdd6` | Retire simulator shutdown hooks on failed opens and completed persistent launches |
| `a7fd9fc78ae9dbfac7b4805de1e41e56b01fcab0` | Audit source-resolved commands, measurement claims and release provenance against retained PCM |
| `f643bd1035b9a98b9853668d1a1cac66851877fb` | Distinguish revoked queued presses from dispatched input and test mixer readback against a counter-command |

## Findings and permanent regression coverage

The visible tests are methods of `DriveWindowIT`, selected explicitly in the graphical tier. The storage tests are in `DriveSimLauncherIsolationTest`. Neither suite needs files from the independent review.

| Finding | Reproduced failure and cause | Corrected invariant and verification |
|---|---|---|
| F1 · P0 | A release followed by 512 unrendered pairs overflowed the queue. An input flag alone confirmed a dropped edge. | Manual panels submit the aggregate of ordinary mouse, key and automated input through the existing listener. They synchronize the offline queue and check the envelope latch before committing flags. The adapter checks again after dispatch and after fallback. Failed recovery retains the owner. `DrivePhysicalHoldTest.interactiveBurstRecoversOffline`, `interactiveBurstRecoversOnVisibleMixer`, `ordinaryMouseBurstDuringAutomationRecoversOnReleaseDisconnectAndExpiry` and `releaseChecksActualLatchAndRecoversFromCounterCommandAndStaleWatchers` check real PCM and hostile listener behavior. |
| F2 · P1 | Re-resolving a replaced directory or ancestor let cleanup walk foreign data. The original empty marker proved nothing. | `SimulatorDirectory` opens components without following links, creates a private leaf, exclusively creates a nonce file, and retains the parent, directory and marker handles. It rechecks keys and contents, walks only handle-relative children and uses empty-directory removal. Changed identity fails close. Storage tests substitute ordinary and linked ancestors and leaves, copy, delete, alter or redirect the marker, reject populated directories and preserve an inner link's target. |
| F3 · P1 | A listener ahead of the mixer entered a SecondaryLoop. Disconnect removed ownership before the original press landed. The late gain was −12 dB. | A release attempt belongs to the exact press and cannot start while its outer dispatch is active. The outer finally runs deferred recovery even on failure. `disconnectInSecondaryLoopCannotRetireOuterPress` checks pending ownership, one release, the actual latch, all four taps and subsequent fixture loading. `DriveRecoveryTest` covers listener exceptions, interruption, timeouts, stale targets and retry. |
| F4 · P1 | B could end A's gesture by changing tabs despite matching only a display name. | The issued client object owns mutation rights until the gesture resolves. `onlyGestureOwnerMayChangeCockpitOrClock` checks same-label clients, tabs, target, depth, clicks, presses, capture, clock, setup, sequences and read-only inspection. Independent operator focus and tab loss still release. |
| F5 · P1 | A disconnected caller's queued master mute still ran. Setup previously invalidated captures before Swing dispatch. | The dispatch guard runs after UI resolution immediately before mutation. Setup authorizes on Swing before any generation change. Press acquisition and every render block check cancellation. `disconnectCancelsQueuedMutationsButDoesNotUndoDispatchedClick` blocks Swing and checks six revoked operations, retained captures and a listener that disconnects after a click begins. |
| F6 · P1 | Two failed mixer registrations left ten workers and two Performance dispatchers. A transient removal failure skipped unrelated teardown and a repeat frame close returned success. | The assembly registers rollback actions as ownership transfers. Normal teardown preserves application order and accumulates failures. Frame and fixture callers share disposal and its failure. `partialAssemblyUnwindsResourcesEvenWhenDispatcherRegistrationThrowsAfterAdding`, `removalFailureIsSharedByAllOwnersWhileOtherCleanupStillRuns`, `interruptedQueuedMountRetainsRollbackUntilSwingCompletes` and `blockedReleaseRetainsPeerAndRootAcrossCloseTimeout` cover these boundaries. |
| F7 · P1 | A queued disconnect release ran after close returned, against a disposed peer and deleted root. | The EDT can claim the same attempt ahead of its queued callback. An active outer listener defers dependent disposal and reports pending. `closeAheadOfDisconnectCompletesTheSameReleaseBeforeDisposal` and `secondaryLoopCloseReportsPendingThenFinishesAfterRelease` check ordering without waiting on Swing from Swing. |
| F8 · P2 | Four of six extra runs at the old revision passed with empty cleanup despite a journal release. Two hit a recovery race. | Run finalization snapshots correlated completions under the journal lock. Evidence merges them by operation start time and omits them from replay commands. Selection safety callbacks settle between run commands. `savedPassingSequenceIncludesAutomaticReleaseInOrderButDoesNotReplayIt` checks the five commands plus one release, and `focusAndDisconnectCompletionsSurviveRunFinalization` covers the other callbacks. |
| F9 · P2 | The hook retained the completed startup future and its fixture. Failed startup also left a registration. | Register before claiming storage. Retire the registration at disposal or failed open, including no-scenario launches. `persistentEntryReleasesEachClosedWindowAndUnwindsFailedOpens` uses the actual launcher four times successfully and four times unsuccessfully per JVM. An independent weak-reference probe checks retention. |
| F10 · P2 | A Swing-only mute at frame zero still reported a clean cockpit. | A visible cockpit never certifies an untouched start. `ordinaryInteractionAtFrameZeroDoesNotCertifyCleanState` uses the real button and proves fixture reload restores a passing mix. |
| F11 · P3 | Rehashed, inconsistent reports passed the earlier verifier. | The [verifier](../scripts/verify-drive-evidence.py) compares the resolved source stream, frame and operation identities, generation, assertion coverage and counts, dispatch, release linkage, producer type and PCM levels. The [negative suite](../scripts/test-verify-drive-evidence.py) generates genuine positive and wrong-bus reports, rehashes edited steps and tests isolated inconsistencies including revision mismatch. |

## Refined contracts

- The two launchers still use one request/parser, assembly, validated operation executor, runner, clock and evidence writer. Setup stays restricted. Sequences continue existing state. A reviewed scenario explicitly establishes and validates a new fixture generation. The status field `baselinePolicy` names this requirement. `cleanStart` is conservative on windows and tracks untouched Drive state on the exclusive offscreen path. A loaded fixture name records history. Later manual edits remain possible.
- During a gesture only its owner may change the cockpit or advance time. Other clients may read status, tree and observations, run read-only checks within existing serialization and inspect their own captures. A release addresses an owned target. Release-all is scoped to the caller. New scenarios and fixture setup still require an idle cockpit. Lease expiry, operator input, disconnect and shutdown retain their safety authority. The actor label and window title grant none.
- A revoked queued mutation reports cancellation without a listener dispatch. An input that already ran can have a dispatch record even if the gesture was cancelled. Setup is one dispatch. A multi-block render can stop after a confirmed prefix. Indeterminate EDT outcomes and pending releases retain their recovery semantics. A hold is a recovery obligation. A deliberately inert replacement press listener can still receive an event without changing the mix. Effect requires observation or a PCM assertion.
- Explicit and nested cleanup already represented by the command are counted once. A genuinely pending report stays immutable. Later completion is available in the bounded 2,000-event journal while retained. Run capture occurs under the operation lock with a 128-command ceiling. Leases are interactive only. Their completion and notice belong to the originating interactive operation and client. They are never inserted into an unrelated sequence. A run uses deterministic cleanup without a lease.
- `DriveEngine.close()` initiates safety recovery. `holdsDrained()` signals that closed-engine ownership is empty. The fixture joins recovery before disposing its peer, closing panels and deleting storage. Reentrant disposal returns an explicit pending error and schedules a retry on drain. A failed recovery keeps the root and permits a later close attempt. The six-second off-EDT join can time out. Subsequent callers see the actual result when it settles. A terminal teardown failure remains visible and deliberately leaves private data for diagnosis.
- **Carbon retains the real-mode queue.** The sole `MixEngine` addition is `synchronizeOfflineHold()`. It calls the existing consumer and reads the actual envelope latch. It neither publishes a snapshot nor renders a sample. Only the adapter opts a disarmed offline stub panel into this path. The panel enforces EDT ownership. Queue slots, push, existing setters, drain implementation, output sessions, live timing and ordinary telemetry refresh are unchanged. No real-mode defect is claimed fixed.

## Audio and evidence measurements

### F1 before and after

I ran the independent Boundaries probe **before editing** on each surface. Load `mixer.separated-stems`, select the mixer, capture 48,000 frames, press, explicitly advance 48,000 frames, release, then issue N separate pairs through public `step` calls. No time passes in those pairs. Check the release status and clock, advance twice by 48,000 and capture another 48,000. Compare the actual float samples with the phase-aligned baseline.

| Pairs | Starting HEAD, window and offscreen | Verified code, window and offscreen |
|---:|---|---|
| 511 | 0 dB | 0 dB |
| 512 | −12.00000027 dB despite a successful release and empty registry | 0 dB |
| 2,048 | No baseline measurement | Bit-exact four-tap comparison in both permanent regressions |
| 4,096 | No baseline measurement | 0 dB in the independent probe |

The independent runs on the corrected code had 96,000 frames before the explicit advances and 240,000 after capture. All three unaffected channels matched bit for bit. The latch was clear, offset zero, registry empty and a duplicate release returned `hold_not_owned`. The mouse-overlay reproduction also recovered all four channels. An ordinary mouse hold that outlives automation still holds the mix until the operator releases it. In the counter-command regression a later listener silently set the latch back to held. Drive returned a failure with `domain_fallback` and the late PCM matched. The SecondaryLoop replay recovered to 0 dB with one completion and allowed another fixture load.

### Fresh JVM matrix

Each row ran independently on **both** surfaces with code revision `f643bd1`. Counts include the repeated Drums Only and −6 dB cases. Of 18 launches, 16 published reports. All run, client and instance IDs were distinct within their categories. The independent audit found 372 distinct top-level operation IDs, 76 capture IDs, 228 indexed artifacts and **76/76 corresponding WAV pairs byte-identical**. Every report started at frame and generation zero. Both the source-aware verifier and a separate standard-library float decoder checked recorded values and actual artifacts. The comparison included listener dispatch and the exact failure prefix.

| Case per surface | Exit | Frames | Evidence |
|---|---:|---:|---|
| Drums Only twice, depth −6 twice, depth −12 and −24 once each | 0 | 336,000 each | Six captures per pass. Both repeats and Drums Only versus depth −12 match byte for byte. |
| All Backing negative | 1 | 192,000 | `assertion_failed` at `rest-intact`. Only `model.right` changed among protected taps. Both model channels attenuated by 12 dB. Monitors identical. |
| Depth −6.05 | 2 | 0 | `invalid_parameter` at `(parameters)`, no operations |
| Missing file | 2 | 0 | Rejected before assembly and evidence creation |

Each baseline model channel measured −15.010300 dBFS RMS and each monitor −21.010301 dBFS. The model channels had 330 and 550 positive zero crossings in one second. The reference scales baseline sample i by `10 ** (depthDb * fraction / 20)` with i from 1 through 48,000. The fractions are `min(i / 24000, 1)`, 1 and `(48000 - i) / 48000` in attack, held and release respectively. The absolute tolerance is 1e−7. The pad and both monitors were unchanged throughout each positive case. Tail and recovery were bit-identical on all four taps.

| Plateau gain | Maximum attack error | Maximum held error | Maximum release error |
|---:|---:|---:|---:|
| −6.00000 dB | 1.487e−8 | 1.431e−8 | 1.892e−8 |
| −12.00000 dB | 1.627e−8 | 5.503e−9 | 1.847e−8 |
| −24.00000 dB | 1.474e−8 | 1.155e−9 | 1.511e−8 |

The wrong-bus negative ends immediately after cleanup. Its cleared Swing state and empty registry coexist with the last published block's held flag and −12 dB at 192,000 frames. There is no implicit render. The independent follow-up measured maximum errors of 1.8474e−8 left and 2.1702e−8 right during the next explicit release block and zero on both monitors. All four taps matched exactly in the next block, with held false and offset zero at 288,000.

The permanent Python tests exercised 19 corruptions in five test methods. The independent six-case tamper script separately rejected a flipped WAV bit, wrong surface, contradictory claim, omitted assertion, wrong producer and wrong release. The verifier checks internal consistency against expected source, optional expected revision and PCM. Hashes in an externally writable report cannot authenticate the author or prove which binary ran.

## Verification and deviations

macOS 27.0 arm64, Homebrew OpenJDK 27.0.1.1, Maven 3.10.3, local offline cache, active graphical session. Counts below are for the verified implementation. Earlier development runs are excluded.

| Tier | Observed |
|---|---|
| Clean reactor | **487 passed**, zero failures, errors or skips. Events 13, Roulette 10, harmonic 57, FM9 205, mixer 21, Drive 94, application 87. All 482 prior tests retained plus five new tests. |
| Drive core | 10/10, 94 tests each |
| Application Drive | 5/5, 35 application tests and 44 selected upstream tests per invocation. 100 offscreen replay cycles. |
| Window adversarial | **5/5 consecutive reruns**, 28 tests each including 17 additions. The first batch had four passes and one native JVM abort. In total nine complete passes in ten invocations. |
| Replay and close | The five reruns alone gave 100 visible cycles, 180 across all complete passes. Each group matched all 24 capture hashes per replay. Alternating window-close and caller close with a leased hold left no held controls, new tracked workers, displayable peers or private roots. Frame, Roulette, Groove and mixer timers were stopped. |
| Persistent entry | Four successful closes and four rejected opens in each complete suite, 36 of each across nine suites. A separate 12-pair run counted the actual Drive hooks in one JVM. |
| Inert startup path | Nine `StudioAppSmokeTest` cases passed with simulated dependencies. Class-load logs contained zero `com.studio.drive.` or `com.studio.app.drive.` classes. Eleven malformed/conflicting/headless process cases returned 2 before creating data. |
| Concurrent instances | Same window label, distinct IDs, private profiles, favorites, FM9 settings and clocks. Closing one left the other usable even past the placement-save delay. Same-labelled clients also passed the gesture and blocked-EDT tests. |

**Native crash remains a platform risk.** The third initial graphical fork exited 134 at 9.03 seconds. PID 54167's fatal log shows SIGSEGV at `objc_msgSend` in `CVDisplayLink::performIO` on a native CoreVideo thread, without a Java frame on that stack. This does not establish the cause. The five further runs used the same options and assertions, with no competing probes. No mitigation or rendering change was made. The aborted process could not perform Java teardown. The preserved log is `logs/hs_err_pid54167.log` in the local audit directory.

### Boundary results

- A blocked EDT saw revoked click, tab, advance, press, parameter and setup operations report `cancelled/not_started`. No listener fired or cleanup was invented. The prior capture was usable and frame 48,000 and generation 1 unchanged. Disconnect inside a dispatched click left exactly one click and its dispatch record.
- The passing tab-switch sequence now carries one `surface_hidden` release with the matching press, client, run and instance. Published line four of six is the completion. The replay stream retains exactly five commands. The independent probe also found one listener dispatch. A failed press listener cleaned up, a failed release listener reported fallback, and delayed press/release exposed in-flight or pending outcomes until completion.
- The pre-fix ancestor redirect removed a disposable foreign sentinel. On the revised code, tests with replacement leaves, replaced or redirected parents and five invalid marker variants failed closed and preserved controls. Two concurrent same-name windows used different roots. A fresh listing of the pinned directory is necessary because a provider can snapshot entries when a stream opens.
- Two independent injected mixer registration failures each left zero matching workers, dispatchers, peers or roots. Production-order cleanup still ran after an injected Performance dispatcher removal failure. Both frame calls and the fixture reported failure, with zero matching workers and a retained root. Permanent tests also cover failure **after** either dispatcher is installed, both removal points, interrupted mount, close versus dispose and a nested close.
- In four independent races, nine competing close requests per race yielded one release and one journal completion each. Two also called direct dispose first. No surviving tracked workers, dispatchers, peers or roots. Blocking the release caused a 6,006 ms incomplete shutdown with a pending owner and retained root. After unblock the join completed cleanly. With close queued before disconnect, the release witness saw a displayable peer and live root. Close returned with neither a hold nor a root.
- The additional hook probe inspected the JVM registry read-only. All 12 trials measured **0 after failed open, 1 while open, 0 after close**. In the first eight-frame weak-reference sample one persistent and one control frame were still reachable at sampling time. In three more fresh JVMs all three persistent frames cleared each time and the last control remained reachable. No accumulating registration or displayable frame was observed. GC timing alone is inconclusive.
- Successful Drive closes left no private roots. After inspecting the contents I manually removed only known simulator files and empty directories in four failed or aborted disposable cases. Two belonged to the old implementation, one was retained by the injected terminal shutdown failure, and one came from the JVM abort. No `.sim-owner` remained under this session's audit tree. The original independent review and its scratch directory were left intact.

### Isolation

PID 53357 printed its own identity on readiness. Three paired `lsof` inspections each returned the expected working directory and zero Internet socket rows (exit 1 for `-i`). TERM after readiness and two TERM signals in separate launches after marker creation but before readiness each yielded 143 and an empty simulator data directory. One early launch reported JVM shutdown in progress.

| Unthrottled JFR sample | File reads | File writes | Private settings reads / writes | Sentinel reads / writes | Socket reads / writes | Child starts |
|---|---:|---:|---:|---:|---:|---:|
| Standalone visible Drums Only | 3,318 | 19 | 1 / 1 | 0 / 0 | 0 / 0 | 0 |
| Nested input, listener faults, modal cases and dirty stores | 3,240 | 65 | 6 / 6 | 0 / 0 | 0 / 0 | 0 |

All four sentinel trees kept their original contents and timestamps. Python created cache entries elsewhere in the disposable home. Neither trace included files under the normal user home outside the checkout and offline dependency cache. No production settings or data were used. The simulator class traces showed the simulated FM9 transport, no Java MIDI system, device providers, PortAudio, live PCM sink or inference sidecar. macOS mapped system CoreMIDI libraries. Mappings alone do not show device use. The existing reactor HTTP contract tests use ephemeral loopback doubles outside the simulator. The PID samples and Java events cover the measured paths. They cannot exclude every short-lived idle socket, native operation or metadata lookup.

Only simulation was exercised. No hardware enumeration, live startup, models, external services, downloads, OS input automation or access to ports 62422 and 8766. The visible tests use in-process Swing events and actual listeners. Injected focus loss and key dispatch do not verify OS delivery, physical keyboard focus, pixels or hit testing. In the separate modal probe the window lacked keyboard focus and the test key did not engage the mixer. The permanent ordinary-input tests cover overlapping input independently.

The ordinary fake cockpit overload chooses a separate `studio-sim-<uuid>` temporary output directory. The clean reactor and inert smoke tests produced 14 of those in the final audit. Neither Drive trace used that overload. After inspection I retired the known synthetic chord, profile and remote files in 40 such test directories across the session, including development runs. Their names are logged in `logs/ordinary-test-outputs`. I left the ordinary application's storage policy unchanged.

## Fresh independent reproduction

Use Bash from a clean checkout on a graphical host with a populated local Maven cache. Keep competing window input away during deterministic replay. A clean build is essential because the launcher stamps the checkout revision even when reusing classes. Run each loop under `set -e` and check the test counts. The final graphical rerun used the same command with log suffixes 6 through 10.

~~~bash
set -eu
export REPO="$HOME/.m2/repository"
export JAVA_HOME=/opt/homebrew/opt/openjdk
export PATH="$JAVA_HOME/bin:$PATH"
export A="$(mktemp -d /private/tmp/drive21.XXXXXXXX)"
export HOME="$A/home" TMPDIR="$A/tmp"
mkdir -p "$HOME"/{.practice-studio,.javabot,.jam-deck} "$TMPDIR" "$A/override" "$A/logs"
for d in "$HOME"/{.practice-studio,.javabot,.jam-deck} "$A/override"; do
  echo unchanged > "$d/sentinel"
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
  drive_maven -pl studio-drive test > "$A/logs/core$i" 2>&1
done
for i in {1..5}; do
  drive_maven -Pdrive-simulation -pl studio-app -am test '-Dtest=Drive*Test' \
    -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/app$i" 2>&1
done
for i in {1..5}; do
  drive_maven -Pdrive-simulation -pl studio-app -am test -Dtest=DriveWindowIT \
    -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/it$i" 2>&1
done
JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Xlog:class+load=info:file=$A/logs/smoke-%p" \
  drive_maven -Pdrive-simulation -pl studio-app -am test -Dtest=StudioAppSmokeTest \
  -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/smoke" 2>&1
grep -hE 'Tests run: .*Skipped: [0-9]+$|BUILD (SUCCESS|FAILURE)' "$A"/logs/{clean,core*,app*,it*,smoke}
export STUDIO_DRIVE_SKIP_BUILD=1
python3 -B scripts/test-verify-drive-evidence.py
~~~

Continue in the same shell. The original invocation supplied `--expected-revision f643bd1`. For a new build use the clean checkout's stamped ID. The verifier handles these reviewed mixer scenarios. To independently check F1 use the procedure above or the burst tests, which compare float arrays independently of the verifier.

~~~bash
audit=$A
drive_case() {
  local name="$1" expected="$2" file="$3" result=0
  shift 3
  STUDIO_DRIVE_SKIP_BUILD=1 \
    JAVA_TOOL_OPTIONS="-Duser.home=$audit/home -Djava.io.tmpdir=$audit/tmp -Dstudio.data.dir=$audit/override" \
    "$script" --scenario "$file" --drive-home "$audit" --keep-audio \
      --evidence "$audit/$surface/$name" "$@" || result=$?
  echo "EXIT $surface $name $result"
  test "$result" -eq "$expected"
  test -z "$(find "$audit/sim-data" -mindepth 1 -print)"
}
scenarios=drive/scenarios
drums="$scenarios/mixer-give-me-space-drums-only.json"
depth="$scenarios/mixer-give-me-space-depth.json"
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
  drive_case negative 1 "$scenarios/negative/mixer-give-me-space-all-backing.json"
  drive_case missing 2 "$audit/missing.json"
  test ! -e "$audit/$surface/missing"
done
find "$audit/home" "$audit/override" -newer "$audit/before" -print
python3 scripts/verify-drive-evidence.py --surface window --expected-revision "$(git rev-parse --short HEAD)" --compare-offscreen "$audit/offscreen" \
  "$audit/window"/{drums1,drums2,depth6a,depth6b,depth12,depth24,invalid,negative}
~~~

### Process and I/O checks

The following regenerates the same JFR settings as the independent review. A byte comparison with the local template passed. The file controls must include both the private settings read and write. Inspect sentinel paths in the event output as well as on disk. Review file events independently from socket and process events.

~~~bash
jfr configure --input default.jfc --output "$A/all.jfc" \
  jdk.FileRead#enabled=true jdk.FileRead#threshold=0ms jdk.FileRead#throttle=off \
  jdk.FileWrite#enabled=true jdk.FileWrite#threshold=0ms jdk.FileWrite#throttle=off \
  jdk.SocketRead#enabled=true jdk.SocketRead#threshold=0ms jdk.SocketRead#throttle=off \
  jdk.SocketWrite#enabled=true jdk.SocketWrite#threshold=0ms jdk.SocketWrite#throttle=off \
  jdk.ProcessStart#enabled=true jdk.NativeLibrary#enabled=true
export JAVA_TOOL_OPTIONS="-Duser.home=$HOME -Djava.io.tmpdir=$TMPDIR -Dstudio.data.dir=$A/override"
JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -XX:StartFlightRecording=filename=$A/replay.jfr,settings=$A/all.jfc,dumponexit=true -Xlog:class+load=info:file=$A/logs/simclasses" \
  ./scripts/run-drive-sim.sh --drive-home "$A/process" --scenario "$drums"
jfr print --json --stack-depth 0 \
  --events jdk.FileRead,jdk.FileWrite,jdk.SocketRead,jdk.SocketWrite,jdk.ProcessStart,jdk.NativeLibrary \
  "$A/replay.jfr" > "$A/replay.json"
python3 - "$A/replay.json" <<'PY'
from collections import Counter
import json, sys
with open(sys.argv[1]) as source:
    events = json.load(source)["recording"]["events"]
print(Counter(e["type"] for e in events))
for e in events:
    path = e["values"].get("path") or ""
    if any(s in path for s in ["settings.json", "/.practice-studio/", "/.jam-deck/",
                                "/.javabot/", "/override/"]):
        print(e["type"], path)
PY
for d in "$HOME"/{.practice-studio,.javabot,.jam-deck} "$A/override"; do
  grep -qx unchanged "$d/sentinel"
  test -z "$(find "$d" -newer "$A/before" -print)"
done
~~~

For the persistent checks run `./scripts/run-drive-sim.sh --drive-home "$A/process"` as a child of the harness. The script uses exec. Match the ready line against the child's PID. For that PID only, run `lsof -nP -a -p "$pid" -d cwd` followed by `lsof -nP -a -p "$pid" -i` three times. Expect success for the control and no rows for Internet sockets. Send TERM only to that child and wait for 143. Repeat twice with new processes, triggering on the appearance of `sim-data/*/.sim-owner` before readiness, once immediately and once 330 ms later. Confirm no instance directory survives each exit. If readiness wins the race, record it separately.

### Local audit trail

The following are the local commands used for the independent checks. The audit files are temporary, outside Git and unauthenticated. Read them in place. **Use fresh destinations for a rerun.** Do not overwrite existing evidence or use any non-disposable paths for substitution probes. The independent author's scratch tree at `/private/tmp/drive-review.xZOaKZC7` supplied the original probes. The permanent regressions and the reproduction above have no dependency on it.

~~~bash
audit=/private/tmp/drive21.CILklt5b/final
bash "$audit/verify.sh"
bash "$audit/process-check.sh"
bash "$audit/probes.sh"
source "$audit/env"
for i in {6..10}; do
  drive_maven -Pdrive-simulation -pl studio-app -am test -Dtest=DriveWindowIT \
    -Dsurefire.failIfNoSpecifiedTests=false > "$A/logs/it$i" 2>&1
done
for i in {2..4}; do run_probe Life weak > "$A/logs/weak$i" 2>&1; done
build_probe HookCount
java --add-opens java.base/java.lang=ALL-UNNAMED --illegal-native-access=deny \
  -Dflatlaf.useNativeLibrary=false -Dstudio.data.dir="$A/override" -cp "$CP" \
  com.studio.app.drive.HookCount > "$A/logs/hooks" 2>&1
~~~

The repeat driver logs each failure independently. Check `logs/repeats` and individual Maven logs, including `it3`. The process driver runs `process.py`, `matrix.sh`, `pcm.py`, `tamper.py` and the repository negative suite. The copied PCM script expects the verified revision. The probe driver compiles the local Java copies, runs Boundaries at 511, 512 and 4,096, Probe with mouse and negative, WindowProbe with nested, faults, modal and dirty under the second JFR recording, Life with failure, race, block and weak, and CloseFailure with the removal fault and queued close. The permanent storage suite handles path substitution. The two traces, matrix, WAVs and raw logs live under the audit directory. The report snapshots also passed the independent copy-mutation, duplicate-publication and redaction probes. The parent directory's `logs/pre*` files record the old behavior.

## Remaining limits and review gate

- The ordinary application still owns its preferences, bounds, settings, hardware and bridge startup. The shared changes register rollback during construction, preserve normal shutdown order, marshal cleanup to Swing and surface errors that were previously skipped or swallowed. Ordinary frame disposal still goes through the window listener. Only an explicitly owned unopened simulator frame delegates disposal to its fixture. Safe coverage used injected dependencies. Live behavior was intentionally excluded.
- The dedicated simulator process remains required. Theme and FM9 logging policy are process-global. No guarantee is made for embedding in an initialized production JVM. Roulette's existing audition capability remains dormant with an empty private index, no candidate databases and no selection. Nothing in these changes supplies user content or enables a device. Disable or replace audition before allowing populated fixtures.
- Use a private local directory on a filesystem with secure directory streams, stable file keys and POSIX permissions. Use `/private/tmp` on this host because linked ancestors are refused. Directory creation uses exclusive path creation followed by handle-relative reopening and validation. Ordinary store access during the session and caller-selected scenario, fixture and evidence paths remain trusted local inputs. The pinned cleanup protects against replacement and link traversal. It cannot sandbox an arbitrary local writer with the same account's access to files inside the claimed directory. No client receives filesystem or raw Java component authority here.
- The six-second mount, shutdown-hook startup wait and off-EDT cleanup waits bound individual joins. They cannot interrupt permanently blocked Swing code or ensure cleanup after a native abort or forced kill. Preserve unresolved roots and failures for investigation. An immutable report cannot retrospectively include a genuinely late event.
- The exercised F1–F11 cases now satisfy their review criteria. Recheck the native abort risk, replacement races, nested dispatch, lease/owner overlap, stale callbacks and late teardown independently. **The next gate is a second independent adversarial review. Phase 2B remains NO-GO.** No MCP integration, registration, endpoint, credential, client configuration or push was performed.
