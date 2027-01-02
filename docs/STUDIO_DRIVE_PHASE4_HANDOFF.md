# Studio Drive Phase 4 — Freeplay, Shrinker & Verified User Guides Handoff

**Branch:** `studio-drive-phase4` (branched from verified `main` @ `bb24913`)
**Scope:** Bounded simulation freeplay, live UI control coverage reporting, deterministic failing-sequence shrinking with quarantined candidate export, and verified user guide generation with opt-in component-scoped sim PNGs.

---

## 1. Architecture & Design Decisions

### Privacy & Screenshot Policy Boundary (Phase 1.1 Preserved)
- **MCP (`McpCatalog`, `McpDispatcher`)** remains strictly at **8** brand-free structured tools with flat JSON schemas and `screenshotPolicy: "omitted"`. Raw pixel capture (`ui_capture`) stays omitted.
- **Run evidence (`EvidenceWriter`, `FreeplayEvidenceWriter`)** under `.drive/runs/` remains strictly `screenshotPolicy: "omitted"` with **zero PNGs**. Existing `verify-drive-evidence.py` and `DriveContractsTest.privatePixelsNeverReachDisk` invariants remain 100% intact.
- **Opt-in guide component captures (`UiCapture.paintScope`, `GuideGenerator`):** Available strictly via the Java-only `DriveEngine.StepObserver` overload during offline `scripts/drive-guide.sh --with-images` runs on fresh synthetic `DriveSimFixture` roots. Computes the tight union bounding box of matching tagged controls (e.g. `mixer.space`), inspects every visible text component intersecting that crop through `Redactor.containsSensitive(...)` (refusing to paint with `NOT_PERMITTED` if any personal home path or credential pattern appears), and writes cropped PNGs solely under `<guideOutDir>/assets/<guideId>/` (explicitly refusing `.drive/runs/`).

### Coverage Tracking & Server-Enforced Freeplay Budgets
- **`CoverageTracker` (`com.studio.drive`):** Records every dispatched UI operation (`ui.click`, `ui.select`, `ui.set`, `ui.press`, `ui.release`) and exercised option key across `step()`, `sequence()`, and `run()`. Exposed in `DriveEngine.status()` / `drive_status` under `coverage` (`interactiveControls`, `touchedControls`, `touchedRatio`, `totalUiDispatches`, `byControl`, `untouchedControls`). Uses a bounded, non-journaled EDT snapshot with a non-blocking fallback when EDT is degraded or freeplay is terminated so `drive_status` never hangs on a stuck UI thread.
- **`FreeplayBudget` (`com.studio.drive`):** Opt-in server-enforced guard (`DriveEngine.Config.freeplayBudget(maxSteps, maxDurationMs, onTerminate)`), off by default for ordinary runs. Counts mutating operations (`step`, `loadFixture`, `sequence`, `run`) while exempting read-only queries and safety hold releases (`ui.release`, `ui.releaseOwnedHolds`). Refuses over-budget calls with `DriveError.BUDGET_EXHAUSTED` (`budget_exhausted`), detects stuck states (`edt_timeout`, `blocked_by_modal`, `holds.recovering()`), releases owned holds, and flushes termination callbacks **outside `opLock`** so termination hooks can safely read status/journal and publish redacted freeplay evidence under `.drive/runs/freeplay-<uuid>/`.
- **MCP persistent simulator flags:** `./scripts/run-drive-sim.sh --freeplay [--max-steps N] [--max-seconds S]` (defaults `200` steps / `300` s; refused on one-shot `--scenario` runs).

### Deterministic Failing-Sequence Shrinker & Model-Free Explorer
- **`SequenceShrinker` (`com.studio.drive.freeplay`):** Structure-aware delta debugging (`ddmin`) plus 1-minimal and matched-pair (`ui.press`/`ui.release`, `measure.capture`/assertion consumer) pruning over replayable step lists against fresh-baseline trials. Memoizes evaluated subsets, validates structural coherence before burning trials, never fabricates candidates for unreproducible failures, and refuses journals containing redacted (`replayable: false`) commands.
- **`CandidateWriter` (`com.studio.drive.freeplay`):** Emits valid v1 Scenario JSON, self-validates via `ScenarioParser.parse(...)` before atomic publish, enforces `NOFOLLOW_LINKS` strictly inside `<driveHome>/candidates/`, and explicitly refuses any path under `drive/scenarios/`.
- **`FreeplayExplorer` + `DriveFreeplayMain` + `scripts/drive-freeplay.sh`:** Zero-socket offscreen seeded explorer biased toward untouched interactive controls, checking safety invariants (`engine_not_degraded`, `mixer_output_unarmed`, `mixer_monitor_unarmed`, zero leaked holds) after every step. On failure, auto-shrinks against fresh isolated fixtures and writes redacted evidence to `.drive/runs/` + minimal reproducing candidate to `.drive/candidates/`.

### Verified User Guide Generation
- **`GuideSpec` + `GuideGenerator` (`com.studio.drive.guide`):** Brand-free JSON guide specification (`drive/guides/*.guide.json`) executed against a real simulated `DriveEngine`. Refuses generation unless the scenario verdict is `passed`, fails loudly if any referenced step ID or control ID is missing or renamed, populates real control labels/values/units/options, observed state transitions, measured audio proof tables, shortcuts, recovery notes, explicit simulation-vs-musical-response disclaimer, and run provenance.
- **First Verified Guide:** `drive/guides/give-me-space.guide.json` -> `docs/guides/give-me-space.md` (*"How to give the band more room without changing your headphones"*) with 3 cropped `1394x86` component PNGs under `docs/guides/assets/give-me-space/` (`before-hold.png`, `during-hold.png`, `after-release.png`, with `before-hold.png` and `after-release.png` sharing identical SHA-256).

---

## 2. Files Added & Modified

### `studio-drive`
- Modified: `DriveError.java`, `DriveEngine.java`, `OperationExecutor.java`, `ScenarioRunner.java`, `UiDriver.java`, `UiCapture.java`, `Redactor.java`, `McpCatalog.java`, `McpDispatcherTest.java`
- Added: `CoverageTracker.java`, `FreeplayBudget.java`, `freeplay/SequenceShrinker.java`, `freeplay/CandidateWriter.java`, `freeplay/FreeplayEvidenceWriter.java`, `freeplay/FreeplayExplorer.java`, `guide/GuideSpec.java`, `guide/GuideGenerator.java`
- Tests Added: `FreeplayBudgetAndCoverageTest.java`, `freeplay/SequenceShrinkerTest.java`, `freeplay/FreeplayExplorerTest.java`, `guide/GuideGeneratorTest.java`

### `studio-app`, `scripts/`, `drive/`, `docs/`
- Modified: `StudioDriveHost.java`, `DriveSimFixture.java`, `DriveScenarioMain.java`, `DriveSimLauncher.java`, `scripts/run-drive-sim.sh`, `drive/README.md`
- Added: `DriveFreeplayMain.java`, `DriveGuideMain.java`, `scripts/drive-freeplay.sh`, `scripts/drive-guide.sh`, `drive/guides/give-me-space.guide.json`, `docs/guides/give-me-space.md`, `docs/guides/assets/give-me-space/{before-hold,during-hold,after-release}.png`, `docs/STUDIO_DRIVE_PHASE4_HANDOFF.md`
- Tests Added: `DriveFreeplayIntegrationTest.java`, `DriveGuideIntegrationTest.java`

Hardened Phase 2A.2 internals (`MixEngine`, `StudioMixerTabPanel`, `EdtExecutor`, `HoldCoordinator`) were **not modified**.

---

## 3. Verification Evidence (Offline, Isolated `/private/tmp/drive-phase4.xcnW75w3`)

- **Clean 7-module offline reactor (`mvn -o -Pdrive-simulation clean test`):** **526 / 526 passed** (`studio-events` 13, `studio-roulette` 10, `studio-harmonic` 57, `studio-fm9` 205, `studio-mixer` 21, `studio-drive` 120, `studio-app` 100), including `DrivePackageBoundaryTest`, `DriveContractsAreBrandFreeTest`, `DriveContractsTest`, `DriveIdCatalogTest`, `DriveScenarioReplayTest`, `DriveMcpEndToEndTest`, `StudioAppSmokeTest`, and all 6 new Phase 4 suites.
- **Visible window suite (`DriveWindowIT`):** **32 / 32 passed**.
- **Independent evidence verifier (`python3 -B scripts/test-verify-drive-evidence.py`):** **6 / 6 passed**.
- **Zero Drive classload on ordinary launch (`StudioAppSmokeTest` with `-Xlog:class+load=info`):** `DRIVE_CLASSES=0`.
- **CLI smoke — `scripts/drive-freeplay.sh`:** `CLEAN` (seed 42, 40 steps in 118 ms, `23/31` interactive controls covered, zero `instances/`, empty `sim-data/`, zero PNGs in `runs/`).
- **CLI smoke — `scripts/drive-guide.sh --with-images --keep-audio`:** Generated `docs/guides/give-me-space.md` + 3 cropped component PNGs (`1394x86`), zero PNGs in `.drive/runs/`, and `python3 -B scripts/verify-drive-evidence.py --surface offscreen` independently audited the guide run's evidence directory (`-12.00000 dB`, max errors `1.63e-08`, `5.5e-09`, `1.85e-08`, `Verified 1 distinct runs`).
- **Live MCP `--freeplay --max-steps 3` smoke (`run-drive-sim.sh` + `studio-drive-mcp.sh`):** Confirmed `drive_status` reports `coverage` and `freeplay` budget, step 4 returns `isError: true` with `code: "budget_exhausted"`, redacted freeplay evidence auto-writes under `runs/freeplay-*` with `screenshotPolicy: "omitted"`, and `SIGTERM` cleanly unlinks `instances/` and removes `sim-data/`.
- **Isolation:** Zero audio/MIDI hardware enumeration, zero live app launch, zero modifications to `~/.practice-studio`, `~/.javabot`, `~/.jam-deck`, `~/.claude.json`, or `~/.gemini/`, and ports `62422` and `8766` untouched.
