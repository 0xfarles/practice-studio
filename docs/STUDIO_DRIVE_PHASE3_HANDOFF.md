# Studio Drive Phase 3 (Commit 6) — Implementation & Verification Handoff

January 1, 2027 · branch `studio-drive` · baseline `7a49d87`

## Summary

Phase 3 implements the second Studio Drive workflow from [STUDIO_DRIVE_PLAN.md](STUDIO_DRIVE_PLAN.md) (§5, §7, §8 C1–C2): **Groove Lab `"Play in Studio"`** running truthfully on the `clock: wall` contract, with background kit loading, missing-kit handling, ChordPulse ownership handoff, room monitor mute, stop/restart, and cross-source stop isolation.

No changes were made to `DriveEngine`, `MixEngine`, `StudioMixerTabPanel`, `EdtExecutor`, `HoldCoordinator`, or `HarmonicBridgeService`. Ordinary `StudioApp` launches still load **0** Drive classes and open **0** sockets.

---

## Changes Made

### 1. Groove Lab Panel Tags & Reload Seam
- **`GrooveLabTabPanel.java`**
  - Tagged the **6** cataloged controls with plain `putClientProperty("studio.drive.id", ...)` (zero `com.studio.drive.*` imports):
    - `groove.transport.play`
    - `groove.transport.restart`
    - `groove.transport.stop`
    - `groove.monitor.mute`
    - `groove.status`
    - `groove.route`
  - Left the `Performance` navigation button and upstream `GroovePanel` internals untagged.
  - Added generation-guarded `KitState` (`LOADING`, `READY`, `MISSING`), `kitState()`, `routeText()`, `kitDir()`, `refreshTransportUi()`, and `reloadKit()` (cancelling stale workers cleanly on reload and `close()`), while keeping the `refresh` Swing timer field name intact for `DriveWindowIT.assertStopped`.
  - Fixed the missing-kit visible label to the brand-free string `"Build the Groove Lab kit in mrt3-goose, then reopen Studio."` and moved the path + exception into the tooltip so `assert.ui` matches cleanly without leaking dynamic simulator temp paths.

### 2. Groove Adapter, Synthetic 6-Voice Kit & Wall-Clock Host Wiring
- **`GrooveDriveAdapter.java`**
  - Implements `DriveAdapter` (`namespace = "groove"`, `audioProbe() = null`).
  - Exposes `groove.kit.state`, `groove.kit.ready`, `groove.active`, `groove.playing`, `groove.monitor.muted`, `groove.route`, `transport.owner`, `transport.chordpulse.playing`, `transport.realLoops.playing`, and `performance.chord`.
  - Provides sim-only setup ops `setup.groove.kit` (`present: true|false`) and `setup.groove.chordPulse` (`playing: true|false`), staging/clearing 6 deterministic 4-second stereo 48 kHz 16-bit WAV stems (`common`, `am7`, `d9`, `hat`, `snare`, `kick`) strictly inside `<simRoot>/companion/data/eval/jfugue/groove_v1`.
  - `resetFixture()` is a zero-cost no-op when transport is already idle so mixer scenarios remain unaffected and bit-identical.
- **`MixerDriveAdapter.java`**
  - Added package-private `observeOnly(StudioMixerTabPanel)` (`audioProbe() == null`) so wall-clock Groove scenarios can observe mixer state and stop a playing mixer bus via UI while truthfully reporting `"clock": { "mode": "wall" }` and refusing `audio.advance`/`measure.capture`.
- **`DriveSimFixture.java`**, **`StudioDriveHost.java`**, **`DriveScenarioMain.java`**, **`DriveSimLauncher.java`**
  - Added `writeSyntheticGrooveKit` / `clearSyntheticGrooveKit`, optional `syntheticGrooveKit` assembly overload, and `StudioDriveHost.wallClockEngine(...)`.
  - `DriveScenarioMain` and `DriveSimLauncher` automatically select `wallClockEngine` whenever a scenario declares `requires.clock = "wall"`, while keeping `simEngine` (`clock: drive`, both `MixerDriveAdapter` and `GrooveDriveAdapter`) for `clock: drive` scenarios and persistent interactive `--drive=sim` MCP windows.

### 3. Fixtures, Scenarios & Permanent Tests
- **`drive/fixtures/groove.synthetic-kit.json`** & **`drive/fixtures/groove.missing-kit.json`** — brand-free v1 fixtures.
- **`drive/scenarios/groove-play-in-studio.json`** (`clock: wall`) — verifies background kit loading (`loading` → `ready`), tab selection leaving ChordPulse playing with Groove Stop disabled, `Play in Studio` transferring ownership from ChordPulse to Groove Lab, room mute (`"Unmute room"`), stop/restart, and stopping a playing mixer bus (`mixer.bus.drums.transport.stop`) leaving Groove Lab actively playing.
- **`drive/scenarios/groove-missing-kit.json`** (`clock: wall`) — verifies missing kit shows `"Build the Groove Lab kit in mrt3-goose, then reopen Studio."` with `play`, `restart`, `stop`, and `mute` all disabled.
- **`DriveIdCatalogTest.java`** — asserts `GrooveLabTabPanel` exposes exactly the 6 cataloged `groove.*` IDs.
- **`DriveScenarioReplayTest.java`** — generalizes `everyReviewedScenarioPassesFromACleanStartAndWritesEvidence()` across all 4 reviewed scenarios (`clock: drive` and `clock: wall`) and adds `grooveLabScenariosPassTwentyConsecutiveWallClockRunsAndPreserveSourceIsolation()` executing **20 consecutive runs** of both Groove scenarios (`clock: wall`) plus verifying pre-staged kit assembly and that Groove Stop cannot stop ChordPulse.

---

## Verification Results

Executed offline (`-o -Dmaven.repo.local=/Users/farles/.m2/repository`, `-Pdrive-simulation`) on macOS arm64 / OpenJDK 27.0.1.1 using fresh physical disposable directory `/private/tmp/drive-phase3.sXbV8Jev`.

| Suite / Check | Result | Details |
|---|---|---|
| Clean offline 7-module reactor (`mvn -o -Pdrive-simulation clean test`) | **506 / 506 passed** | `studio-events` 13, `studio-roulette` 10, `studio-harmonic` 57, `studio-fm9` 205, `studio-mixer` 21, `studio-drive` 105, `studio-app` 95 (including 20 consecutive Groove Lab runs of both scenarios + `DriveIdCatalogTest` 2/2); 0 failures, 0 errors, 0 skips |
| Graphical `DriveWindowIT` (`-Pdrive-simulation -Dtest=DriveWindowIT`) | **32 / 32 passed** | Zero regressions; `refresh`, `uiRefreshTimer`, `renderClock`, and `auditionUiTimer` all confirmed stopped on teardown |
| Inert `StudioAppSmokeTest` (`-Xlog:class+load=info`) | **9 / 9 passed** | **0** `com.studio.drive.*` or `com.studio.app.drive.*` classes loaded |
| Python evidence verifier (`python3 -B scripts/test-verify-drive-evidence.py`) | **6 / 6 test groups passed** | Mixer PCM max errors `<= 1.85e-8`, 28/28 tamper checks rejected |
| Fresh-JVM CLI `groove-play-in-studio.json` (offscreen & window) | **Passed (both)** | `clock.mode = "wall"`, `counts = {ui: 9, domain: 3, audio: 0, assert: 13, wait: 6}`, `screenshotPolicy = "omitted"`, zero `instances/`, empty `sim-data/` |
| Fresh-JVM CLI `groove-missing-kit.json` (offscreen & window) | **Passed (both)** | `clock.mode = "wall"`, `counts = {ui: 1, domain: 1, audio: 0, assert: 6, wait: 1}`, `screenshotPolicy = "omitted"`, zero `instances/`, empty `sim-data/` |
| Isolation & port safety | **Passed** | Disposable sentinels unchanged, ports `62422` and `8766` untouched |
