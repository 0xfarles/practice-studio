# Studio Drive — implementation plan

## Context

Practice Studio is now a 7-tab Swing cockpit with a 4-bus mixer, but nothing can operate it the way a player does and then prove what happened in the audio. Existing tests call panel methods directly (`panel.setGiveMeSpaceButtonHeld(true)`), so a broken listener or a UI wired to the wrong engine would pass. Agents (Claude Code, and Astra/Gemini inside Antigravity) have no way in at all.

Studio Drive is an optional, in-process automation and test system: one engine, three entry points (MCP agent, model-free command-line runner, JUnit replay). The immediate priorities are application automation, autonomous implementation verification, deterministic regression testing, freeplay and documentation generation. The target first demonstration: an agent finds the real Give Me Space control, holds it through its real listener, and proves from rendered PCM that only the drums dropped on the Model Send. The same steps then replay without a model, and a deliberately broken UI→engine link fails for the right reason.

The long-term vision is larger: Drive as the foundation of a programmable musical research environment, where Studio renders exact model-input audio for the seeded offline MRT3 pipeline that already exists in `mrt3-goose`, and the results go to DSP, blind multimodal and blind human evaluation. That platform is deferred. This plan names it as a future phase and makes sure the first slice does not block it, without building infrastructure for it now (section 4).

This pass was read-only. Nothing was built, launched, moved or changed. The handoff (`mrt3-goose/HANDOFF_FABLE_STUDIO_DRIVE.md`) is treated as design intent; where it disagrees with the code, the code wins (section 2).

The app is expected to be renamed from Practice Studio to Jam Studio. Nothing in Drive's identifiers, scenario format or protocol carries the product name, and nothing matches on it, so the rename will not touch recorded scenarios (section 5, "Branding independence").

Standing limits for implementation, through Phase 4: simulation only, no audio or MIDI devices, no real user data or settings, ports 62422 and 8766 untouched, no `java.awt.Robot` or OS-level input, no reflection or code-evaluation endpoint, no model calls, no push unless asked. Work happens on a `studio-drive` branch off `main` (`f0180c4`).

## 1. Executive recommendation

| Phase | Name | Outcome | Status |
|---|---|---|---|
| 1 | Deterministic core | Give Me Space scenario run by JUnit and a command-line runner, with honesty tests. No network code. | Commits 0–3, approved; stop and show results after commit 3 |
| 2 | Isolated launch and MCP | Truly isolated simulator instance; in-app loopback endpoint plus one stdio bridge; live agent demonstration | Commits 4–5, approved |
| 3 | Second workflow | Groove Lab "Play in Studio" as a wall-clock scenario | Commit 6, after the agent demo works |
| 4 | Freeplay and guides | Bounded exploration in sim with coverage and a minimal failing sequence; a user guide regenerated from a passing run | Planned, approved separately |
| 5 | **Automated experimentation and discovery** | Parameter tables → Studio-rendered model input → seeded offline MLX renders → DSP, blind multimodal and blind human evaluation | Named future phase, deferred |
| 6 | Live validation | Chosen configurations checked on real Hello A2A and hardware, with human listening | Deferred, separately authorized |

**Deferred outright:** live observation or operation of the real app, arming outputs, recording, profile and settings operations, FM9, the spacebar path, asynchronous scenario jobs, bridge-spawned instances, the 2026-07-28 stateless MCP revision, IDs inside upstream panels (guide-lab, jam-ui, mrt-ui), and every Phase 5 component (sampling, batches, inference invocation, evaluators, blinding, preset promotion).

**Largest risks**

| Risk | Mitigation |
|---|---|
| Offscreen replay proves less than a real window | Every report is labelled `surface: offscreen` or `window`; the same scenario must pass in both (B4) |
| Bit-exact PCM comparison rests on loop alignment (inferred, not yet run) | Verified in commit 3; fallback is a ≤ −120 dB tolerance, documented in the scenario |
| MCP split into two wire protocols in 2026; Antigravity details are thinly documented | One stdio bridge is the only supported client configuration; client checklist in B3–B5 |
| `--fake-all` is not isolated | Dedicated sim launcher with injected stores; before/after file check (B1) |
| Pre-existing race in the real-mode mixer | Drive never advances or drains an engine outside sim; fix tracked separately (D3) |
| The research vision pulls speculative infrastructure into the first slice | Only three small additions now, each justified by a Phase 1–3 use (section 4) |

**Where the source changes the handoff's proposal.** Fake mode has no engine clock at all, so Drive can own the clock with zero production change. `MixEngine` and `StudioMixerTabPanel` are `final`, so the fault double is a decoy engine rather than a subclass. The official MCP Java SDK needs a servlet container, so the transport is hand-rolled. The full list is in section 2.

## 2. Verified inventory

**Observed in Practice Studio today**

- HEAD is `f0180c4` (Mixer Milestone 4, committed today 13:28), working tree clean. Companion `mrt3-goose` HEAD `1f0fed1`; `clients/java/guide-lab/` is still untracked there, and its installed jar in `~/.m2` (13:09) is newer than every source file.
- Six reactor modules. `studio-mixer` depends only on FlatLaf and slf4j. `studio-app` depends on everything.
- Integration seam: `StudioApp.assembleCockpit(...)` (`StudioApp.java:336`) returns `StudioRuntime` with `studioMixerTab`, `grooveLabTab`, `buildFrame` (`:290`) and `shutdownAll`. `StudioAppSmokeTest` already assembles it fully faked under `@TempDir`.
- Give Me Space listener paths in `StudioMixerTabPanel.java`: hold surface `MouseAdapter` (`:986`), target combo `ActionListener` (`:1014`), `setGiveMeSpaceButtonHeld` → `engine.setGiveMeSpaceHeld` (`:609`). The hold label is set from UI-local flags (`:1754`), not engine telemetry. The combo re-syncs from telemetry (`:1739`).
- `MixEngine`: commands go through a 1024-slot queue drained at the start of each render block; `renderOffline(frames)` is a deterministic manual clock returning Model Send and Room Monitor PCM as 48 kHz float arrays. In fake mode there is no clock thread and no UI timer.
- No stable component IDs exist. No existing test drives a mixer listener or ties a UI gesture to measured PCM. Surefire is not headless; no test builds a frame.
- Already serializable app state: `StudioProfileSnapshot` (versioned Jackson records). Mixer telemetry already carries `MusicalClockSnapshot(beat, bpm, active)`.

**Observed in the offline inference pipeline (`mrt3-goose`, read, not run)**

- `FrontierMlxRunner.render_batch1` (`src/mrt3_goose/export/mlx_bench_core.py:347`) calls the exported MLX function directly, with no live host, device routing or UI. Inputs: tokens encoded from 48 kHz stereo float audio (`encode_guitar_tokens`, `:281`); fixed or per-frame style tokens, role and guidance scales; Coherence (`dad_alpha`); temperature, top-k; and a real PRNG seed (`seed_initial_state`, `:191`). One model frame is 1,920 samples (40 ms).
- Each render writes a WAV, the output tokens and a `.meta.json` holding the model fingerprint, seed, settings and SHA-256 of the input tokens and style. A matching manifest is a cache hit, so renders are already resumable.
- `research_notes/coherence_pilot.py` branches from a shared prefix state and asserts that its six 100%→100% controls equal the `suggest_release` renders in all 12 output codebooks and in PCM. That is the assertion behind the byte-for-byte match you describe.
- `scripts/probe_jfugue.py` builds paired inputs from section WAVs plus a synthetic lead, asserts identical input prefixes, and asserts generated tokens match up to the first input change.
- `RESEARCH_LOG.md` §14, §15 and §20 define the measurement windows, the blind −21 LUFS players and the 24-take Coherence design. §21 already holds a 32-point Sobol plan with bar-relative recipe parameters (`data/eval/guide_lab/plan.json`).
- Every model input so far is mixed in Python. Nothing yet consumes audio rendered by Studio. That is the gap Drive can fill: the Model Send array `renderOffline` returns is the same kind of input `encode_guitar_tokens` takes.

**Handoff vs code**

| Handoff says | Code shows | Effect on plan |
|---|---|---|
| HEAD `fe265ce` plus large local mixer edits | All committed as `f0180c4`; tree clean | No uncommitted work to protect; baseline test run is commit 0 |
| IDs such as `mixer.bus.drums.model.mute` | None exist | Commit 2 adds them |
| Fixture `steady-separated-stems-v1` | No such fixture; `SimulatedAudioSources.Kind.LEFT_ONLY_330HZ_MINUS_12DB` and `RIGHT_ONLY_550HZ_MINUS_12DB` already give channel-separated, deterministic stems | Reuse them; no new fixture files |
| Break the UI→engine link in a test double | Engine and panel are `final` | Decoy-engine double, no production seam |
| Single owner of each audio clock (open question) | Fake mode has no clock | Drive owns it via `renderOffline` on the EDT |
| Isolated simulation via the fake launch | `--fake-all` reads `~/.practice-studio/studio.json`, opens the real jam-architect event store, prompt DB and favorites, writes window bounds to `~/.practice-studio`, and shares fixed temp dirs across runs | New sim launcher; `--fake-all` is not used |
| Groove Lab as a deterministic example | Live taps are paced by wall clock even in fake mode (`studio-wav-looper` thread, `FakePcmAudioSink` real-time pacing) | Groove scenario is bounded-wait, labelled `clock: wall` |
| Streamable HTTP or stdio, SDK or not | SDK 2.2.1 HTTP transports are servlets; it adds Reactor and forces Jackson 2.17→2.21 | Hand-rolled JSON-RPC; stdio bridge |

**Inferred (reasoned, not run):** loop-aligned capture windows are bit-identical; `setSelectedItem`, `setValue`, `doClick` and `dispatchEvent` reach the same listeners as real input; Antigravity shares one MCP config across its models; Claude Code falls back to the legacy handshake; a Studio-rendered Model Send WAV can be fed to `encode_guitar_tokens` unchanged.

**Evidence still needed (gathered during implementation):** whether the suite passes at `f0180c4`; bit-exactness; which MCP revision each client sends; whether client configs accept a relative `command`; how Antigravity delivers images and results over 10 KiB. For Phase 5 only: whether Studio-rendered and Python-mixed inputs encode to the same tokens, and offline-to-live equivalence, which is evaluated on its own and assumed nowhere.

**Flagged, not fixed here:** in real mode `refreshTelemetryUi()` drains the command queue on the EDT while the audio thread also drains it (two consumers on a single-consumer queue); every engine setter ignores a full-queue `push` result; `StudioMixerPanelUiTest` hard-codes a path under `/Users/…/mrt3-goose`.

## 3. Architecture

**Modules**

```
studio-mixer  (FlatLaf + slf4j only)            studio-drive  (NEW: JDK Swing, Jackson, slf4j; no studio-* deps)
  tags IDs with a plain client property           com.studio.drive          DriveEngine, DriveAdapter, DriveIds, DriveError
        \                                         com.studio.drive.ui       EdtExecutor, UiIndex, UiDriver, HoldRegistry, UiCapture
         \                                        com.studio.drive.audio    AudioProbe, Capture, PcmStats, WavFloatWriter
          \                                       com.studio.drive.scenario Scenario, ScenarioParser, ScenarioRunner, RunReport
           \                                      com.studio.drive.evidence EvidenceWriter, Redactor
            \                                     com.studio.drive.mcp      McpDispatcher, DriveHttpEndpoint, StdioBridge   (commit 5)
             \                                   /
              studio-app  com.studio.app.drive:  StudioDriveHost, MixerDriveAdapter, GrooveDriveAdapter,
                                                 DriveSimFixture, DriveSimLauncher, DriveScenarioMain
```

One new module, not three. `ui`, `audio` and `scenario` may not import `mcp` (guard test, modelled on `StudioEventsHasNoSwingTest`).

**Entry points, one engine**

```
Claude Code / Antigravity ──stdio──> StdioBridge ──HTTP POST 127.0.0.1:<ephemeral> + bearer──┐
scripts/drive-run.sh ──> DriveScenarioMain (fresh JVM, no model) ───────────────────────────┼─> DriveEngine ─> UiDriver (EDT) ─> real Swing listeners ─> MixEngine
JUnit DriveScenarioReplayTest ──────────────────────────────────────────────────────────────┘        └─> DriveAdapter.observe() / AudioProbe
```

**Three layers, three execution modes**

```
Layer 3  Evaluation    DSP metrics · blind multimodal model · blind human          future; sees anonymized audio packs only
Layer 2  Experiment    parameter tables, sampling, batches, seeds, MLX renders     future; lives beside the MLX pipeline in mrt3-goose
            in: scenario + parameter map          out: manifest + artifacts (model-input audio, state, journal)
Layer 1  Application control = Studio Drive (this plan)    IDs · actions · clock · captures · scenarios · evidence
```

Drive has no notion of an experiment, a sampler, a model or an evaluator. The only interface upward is files: a scenario and a parameter map in, a manifest and artifacts out. JUnit and the command-line runner use that same interface, so it is exercised from Phase 1.

| Mode | What runs | Reproducibility | Phase |
|---|---|---|---|
| Simulation | Fake services; Drive owns the mixer clock; synthetic or file fixtures | Bit-exact on the frame clock; outcome-level on the wall clock | 1–4 |
| Offline inference | Studio in sim renders the Model Send and the control trajectory; the seeded MLX pipeline consumes them | Byte-exact for the same input tokens, settings and seed | 5 |
| Live validation | Real Hello A2A, devices and hardware | Not reproducible; human listening | 6 |

**Rules**

- **Threading.** Every Swing touch runs on the EDT through `EdtExecutor` (`invokeLater` + future, 2 s bound → `edt_timeout`, so a stuck EDT is an error, never a hang). `DriveEngine` serializes all operations on one daemon thread.
- **A timed-out action never runs late.** Each EDT task carries a claim flag. The EDT claims it when the task starts; the caller cancels it on timeout. Whichever wins the compare-and-set decides:
  - Caller wins (`edt_timeout`, `outcome: not_started`): the queued task is a no-op when the EDT finally reaches it, and the journal records `dropped_after_timeout`.
  - EDT already started (`edt_timeout`, `outcome: in_flight`): the result is indeterminate and is reported as such. Drive marks itself degraded, refuses further actions with `busy` until the task finishes, then journals what it actually did. A press in this state is registered as possibly held so cleanup still releases it.
  - The one exception is cleanup: a queued release may run late, because it only returns a control to rest. The caller is told `cleanup_pending`.
- **Clock ownership.** In sim, Drive is the only caller of `MixEngine.renderOffline`, and calls it on the EDT (the only other engine access in fake mode is the panel's EDT flush). Outside sim no `AudioProbe` exists and Drive reads `latestTelemetry()` only.
- **Permissions.** Mode (only `sim` through Phase 4) plus ID presence. A control with no Drive ID is unreachable. Arm buttons, device combos, the WAV chooser, presets, and profile/settings/quit menu items get no ID. Domain shortcuts (`setup.*`) are allowed only in sim and only inside a scenario's `setup` block.
- **Holds and cleanup.** `HoldRegistry` tracks holds per owner. Release always goes back through the UI path.
  - Interactive holds (`ui_act press`) carry a wall-clock lease (default 5 s, up to 60 s on request). If the client stalls or disconnects, the lease releases the control. The next tool response carries a notice naming the hold and the reason, so an expired lease is never silent.
  - Holds inside a scenario or a `drive_sequence` call have no wall timer. They live for exactly the frames the steps advance and are released in `finally`, including after a failure. This is the deterministic path: it does not depend on how long a model takes between calls.
- **Diagnostics.** Every operation is journaled with its stages and clock position; a failure captures the compact tree, the state map and an offscreen PNG.

**Sequence A — UI action through audio verification (sim)**

```
Runner/Agent          DriveEngine                EDT                         StudioMixerTabPanel            MixEngine
ui.press hold ──────> resolve (unique, enabled,
                      visible, no modal) ──────> dispatch MOUSE_PRESSED ───> MouseAdapter.mousePressed
                                                                             setGiveMeSpaceButtonHeld(true) ─> setGiveMeSpaceHeld [queued]
                                                                             label "GIVING SPACE (HOLDING)"
                   <── accepted, dispatched(listeners=1), hold owned
audio.advance 48000 ─────────────────────────> renderOffline(48000) ─────────────────────────────────────> drain, ramp to −12 dB
measure.capture ─────────────────────────────> renderOffline(48000) ─────────────────────────────────────> PCM model L/R, monitor L/R
assert.changeDb     computed from PCM only ──> verified
assert.state        from latestTelemetry() ──> verified
```

**Sequence B — asynchronous wait (Groove Lab kit load, wall clock)**

```
ui.select studio.tabs "groove" ──> EDT setSelectedIndex ──> ChangeListeners
await groove.transport.play enabled, timeoutMs 5000 ──> read-only poll on EDT every 25 ms
        SwingWorker finishes, installs editor, enables Play ──> observed after N ms
        on timeout: await_timeout + last node state + groove.status text ("Build the Groove Lab kit…")
```

**Sequence C — disconnect during a hold**

```
client exits ──> bridge reads stdin EOF ──> POST session_closed (best effort) ──> HoldRegistry.releaseAll(session)
                                                                              ──> EDT MOUSE_RELEASED ──> panel ──> engine release
bridge killed too ──> lease timer fires ──> same release path, journaled auto_release: lease_expired
app closing ──> Drive shutdown releases holds, deletes instance file; panel.close() → handleFocusLost() still releases
```

## 4. Extension points for experimentation: now, consider, defer

The test applied to each: does it pay for itself in Phases 1–3, and would adding it later force a breaking change to a contract (the scenario format, the node schema or the manifest)? Only then is it built now.

| # | Extension point | Verdict | What happens now | Added cost | Left for later |
|---|---|---|---|---|---|
| 1 | Discoverable, typed parameter metadata | **Now, minimal** | Every ID'd control reports `value` plus `choices` or `min`/`max`/`step`/`unit`. Swing supplies ranges and choices; unit and scale are declared beside the ID tag. | ~1 h | Constraints between parameters |
| 2 | Parameterized, versioned scenarios | **Now, minimal** | `"drive": 1` version; a typed `params` block; a value is a literal or `{"$param": name}`. No expressions. Resolved values go in the manifest. First use is a regression test: Give Me Space depth at three values. | ~2 h, including slider `ui.set` | Sampling, parameter tables, sweeps |
| 3 | Serializable application and experiment state | **Consider** | The full `observe()` state map is written at run start and end (free). | ~0 | Restoring state; experiment state. Presets later go through the existing `StudioProfileSnapshot`, not a new Drive format. |
| 4 | Deterministic execution independent of an LLM | **Now** | Already the core of Phase 1: command-line runner and JUnit, no model, no MCP. | 0 | — |
| 5 | Explicit clock and timing semantics | **Now** for frames and wall time | Scenario declares `clock: drive` or `wall`; every duration names its unit in the key (`frames`, `timeoutMs`); every journal line records engine frame and wall time. | ~0 | `modelFrames` (1 = 1,920 frames), `beats` and `bars` at a declared BPM are reserved names, added when a scenario needs them. A deterministic musical clock in sim is real work and is deferred. |
| 6 | Run identifiers, manifests, seeds, artifact references | **Now** | Run ID and versioned, additive manifest; uniform artifact records (`id`, `kind`, `path`, `sha256`, `frames`, `startFrame`, producing step); fixture seeds recorded where one exists. | ~1 h | Experiment and trial IDs, parent links, model seeds (these belong to Layer 2) |
| 7 | Offline audio rendering and capture adapters | **Consider**, one small piece now | `AudioProbe` is the seam. A capture can be written as a 48 kHz float32 WAV on failure or with `--keep-audio`; it is debugging evidence now and the model-input hand-off later. | ~0.5 h | Whole-run recording, per-bus stem taps, guide rendering under Drive's clock, control-trajectory export |
| 8 | Pluggable execution and evaluation backends | **Defer** | Nothing. No plugin interface is designed until a second backend exists to shape it. | 0 | All of it |
| 9 | Semantic interaction recording and replay | **Now** for Drive-issued actions | Every action is journaled in scenario format with its actor (`scenario`, `mcp`), so an agent session replays as a scenario. | 0 (already planned) | Recording a human's clicks on ID'd controls (Phase 4, if needed) |
| 10 | Separation of control, experiment and evaluation | **Consider** | The layering rule above, enforced by the module having no experiment or evaluator code. | 0 | — |

Net addition to the first slice: about 4 hours, all inside commits 1–3. Nothing else from the research vision is built before Phase 5.

**Deferred entirely, by name:** Monte Carlo, Latin hypercube and Sobol sampling; constrained parameter spaces; unattended batch execution and resume; matched model seeds; invoking MLX from Drive; beat- and bar-relative automation; isolated-stem and generated-accompaniment capture; evaluators of any kind; blinding and loudness matching; evaluator consistency and agreement statistics; preference collection; iterative refinement; preset promotion.

## 5. Contracts

**Stable IDs.** `JComponent.putClientProperty("studio.drive.id", id)`. Optional companions: `"studio.drive.role"` for custom controls (`hold`), `"studio.drive.unit"` and `"studio.drive.scale"` for numeric controls. A client property rather than `setName`, so nothing collides with names the look-and-feel sets internally. `studio-mixer` uses the literal keys in a private helper and gains no dependency. Grammar: `^[a-z][a-z0-9_]*(\.[a-z0-9_]+){1,5}$`, unique within Drive's roots.

**Branding independence.** The product name is display text, never a contract.

| Contract (brand-free, stable across the rename) | Display (may change freely) |
|---|---|
| Control IDs, option keys, state paths (`mixer.*`, `groove.*`, `studio.tabs`) | Window title, tab titles, button and label text |
| Client-property keys (`studio.drive.*`), scenario schema and op names, parameter names | Tool descriptions, guide text, docs |
| MCP server name `studiodrive`, tool names, error codes | MCP `serverInfo.title`, taken from the app's display name |
| Flags (`--drive…`), `-Dstudio.data.dir`, the `.drive/` layout, manifest keys | `app.displayName` in the manifest, informational only |

- Tabs are selected by stable key, not by title. Each tab page is tagged with the key the app already uses for `--tab`: `performance`, `roulette`, `realloops`, `jamdeck`, `fm9rig`, `groove`, `mixer`. Combo options are enum names, not display labels.
- The only place a scenario reads display text is a deliberate `assert.ui … text` on a visible label, and none of those contain the product name.
- Drive adds no product-name literal. The app itself has about 40 across its sources and no single branding constant; consolidating those is the rename's own work and is outside this plan. The brand-bearing strings that remain in this plan are human verification commands (the real data directory, the repo path) and display titles.
- If the repository directory is renamed, an absolute-path bridge registration needs one re-registration. Project-scoped relative configs (D2) avoid that.

| Phase | IDs |
|---|---|
| 1 | `studio.tabs` (options are the tab keys above), `mixer.space.hold` (role hold), `mixer.space.status`, `mixer.space.target`, `mixer.space.readout`, `mixer.space.note` |
| 1 | `mixer.space.depth` (dB, scale 0.1), `mixer.space.attack` (ms), `mixer.space.release` (ms) |
| 1 | `mixer.bus.{guitar,pad,drums,real_loops}.model.{mute,solo}`, `.monitor.mute`, `.transport.{play,stop}`, `mixer.master.model.mute` |
| 3 | `groove.transport.{play,restart,stop}`, `groove.monitor.mute`, `groove.status`, `groove.route` |

**How each action reaches real listeners**

| Role | Action | Call on the EDT | Listeners exercised |
|---|---|---|---|
| tabs | `select` by stable tab key | `setSelectedIndex(index of the page tagged with that key)` | `ChangeListener`s (same call ⌘1–⌘7 makes) |
| combo | `select` by item name | `setSelectedItem(item)` | `ActionListener`s |
| button, toggle | `click` | `doClick(0)` | `ActionListener`s |
| slider | `set` in real units | `setValue(round(value / scale))` | `ChangeListener`s |
| hold | `press` / `release` | `dispatchEvent(MouseEvent MOUSE_PRESSED / MOUSE_RELEASED, BUTTON1)` | registered `MouseListener`s |
| label | read only | — | — |

Checked in the same EDT task immediately before dispatch: exactly one match; enabled; it and every ancestor visible; if the root window is on screen, also showing with non-zero size; no modal dialog outside the target's ancestry; for `hold`, at least one `MouseListener`; for `set`, the value is in range and on the control's grid (no silent rounding). The result reports the value read back from the control.

**Stages — Drive claims only what it checked**

- `accepted`: schema valid, mode permits, target resolved and actionable.
- `dispatched`: event delivered on the EDT, with the listener count.
- `observed`: set only when the step carries an `expect` predicate that became true within its bound; otherwise `null`.
- `verified`: set only by `assert.*` steps.

A run is `passed` only if every assert verified. A run with no asserts is `completed_unverified`. UI steps and domain steps are counted separately in every report. There is no operation that sets panel or engine state directly outside `setup`.

**Operations (scenario format v1; the MCP tools map onto the same ones)**

| Op | Fields | Path |
|---|---|---|
| `ui.select` | `target`, `option` | ui |
| `ui.click` | `target` | ui |
| `ui.set` | `target`, `value` | ui |
| `ui.press`, `ui.release` | `target` | ui |
| `ui.releaseOwnedHolds` | — | ui |
| `await` | `target` + `enabled`/`text`, or `path` + `equals`; `timeoutMs` | wall clock |
| `audio.advance` | `frames` | audio (sim) |
| `measure.capture` | `as`, `frames` | audio (sim) |
| `assert.ui` | `target`, `text` / `selected` / `enabled` / `value` | assert |
| `assert.state` | `path`, `equals` | assert |
| `assert.nonSilent` | `capture`, `taps`, `minRmsDb` | assert |
| `assert.changeDb` | `from`, `to`, `tap`, `expectDb`, `toleranceDb` | assert |
| `assert.unchanged` | `from`, `to`, `taps`, `match` (`bitExact` or `toleranceDb`) | assert |
| `setup.fixture` | `name` | domain (setup block, sim only) |
| `setup.mixer.source` | `bus`, `kind` | domain (inside a fixture file, sim only) |

**Fixtures.** A fixture is a named, versioned file of domain setup operations and nothing else: no steps, no assertions. `drive/fixtures/mixer.separated-stems.json` loads the 330 Hz left-only tone on Drums and the 550 Hz right-only tone on Pad, both playing from frame 0. Scenarios load it with `setup.fixture`; an interactive agent loads the same file with the `fixture_load` tool. The agent therefore starts from known audio on a fresh instance without seeing or running the scenario it is meant to discover. The manifest records the fixture name and file hash.

Taps: `model.left`, `model.right`, `monitor.left`, `monitor.right` — the arrays of `MixEngine.OfflineRenderResult`.

**Parameters.** A scenario may declare typed parameters: `number` (`min`, `max`, optional `step`, `unit`), `integer`, `choice` (`choices`) or `boolean`, each with a `default`. Any step value may be a literal or `{"$param": "name"}`. There are no expressions, string interpolation, loops or conditionals. Supplied values (`--param depthDb=-6`, or from JUnit) are validated against the declaration before anything is dispatched. The parser rejects unknown ops, fields, parameters and versions.

**Clock.** `clock: drive` means audio time advances only when a step says so, in sample frames at 48,000 Hz; a UI action takes effect at the start of the next advance, because the engine drains commands at block start; results are bit-reproducible. `clock: wall` means the app's own threads advance time and steps use `await` with a timeout; only outcomes are reproducible.

**Examples**

```json
{"ok":true,"op":"ui.press","target":"mixer.space.hold","path":"ui","actor":"mcp","frame":96000,
 "stages":{"accepted":true,"dispatched":{"listeners":1},"observed":null},
 "hold":{"id":"h1","leaseMs":5000},"surface":"window"}

{"ok":false,"error":{"code":"ambiguous_target","target":"mixer.bus.drums.model.mute","matches":2,
 "hint":"two components carry this id; fix the tag"},"stages":{"accepted":false}}

{"scope":"mixer.space","nodes":[
 {"id":"mixer.space.hold","role":"hold","enabled":true,"visible":true},
 {"id":"mixer.space.status","role":"label","text":"HOLD · GIVE ME SPACE"},
 {"id":"mixer.space.target","role":"combo","value":"DRUMS_ONLY","choices":["DRUMS_ONLY","ALL_BACKING","PAD_ONLY"]},
 {"id":"mixer.space.depth","role":"slider","value":-12.0,"min":-24.0,"max":0.0,"step":0.1,"unit":"dB"}]}

{"mixer.space.held":true,"mixer.space.target":"DRUMS_ONLY","mixer.space.targetBuses":["drums"],
 "mixer.space.currentOffsetDb":-12.0,"mixer.clock.frames":144000,
 "mixer.bus.drums.playing":true,"mixer.bus.drums.muted":false,
 "mixer.output.armed":false,"mixer.monitor.armed":false}
```

Error codes: `unknown_target`, `ambiguous_target`, `stale_target`, `not_visible`, `disabled`, `blocked_by_modal`, `unsupported_action`, `unknown_option`, `invalid_value`, `invalid_parameter`, `no_listener`, `edt_timeout`, `await_timeout`, `not_permitted`, `no_audio_probe`, `hold_not_owned`, `assertion_failed`, `invalid_scenario`, `fixture_mismatch`, `busy`.

**The first scenario — `drive/scenarios/mixer-give-me-space-drums-only.json`**

```json
{
  "drive": 1,
  "name": "mixer.give-me-space.drums-only",
  "requires": { "mode": "sim", "clock": "drive" },
  "setup": [ { "op": "setup.fixture", "name": "mixer.separated-stems" } ],
  "steps": [
    { "id": "open-mixer",       "op": "ui.select", "target": "studio.tabs", "option": "mixer" },

    { "id": "target-all",       "op": "ui.select", "target": "mixer.space.target", "option": "ALL_BACKING" },
    { "id": "advance-all",      "op": "audio.advance", "frames": 24000 },
    { "id": "engine-all",       "op": "assert.state", "path": "mixer.space.targetBuses", "equals": ["pad", "drums", "real_loops"] },
    { "id": "ui-all",           "op": "assert.ui", "target": "mixer.space.target", "value": "ALL_BACKING" },

    { "id": "target-drums",     "op": "ui.select", "target": "mixer.space.target", "option": "DRUMS_ONLY" },
    { "id": "advance-drums",    "op": "audio.advance", "frames": 24000 },
    { "id": "engine-drums",     "op": "assert.state", "path": "mixer.space.targetBuses", "equals": ["drums"] },
    { "id": "ui-drums",         "op": "assert.ui", "target": "mixer.space.target", "value": "DRUMS_ONLY" },

    { "id": "baseline",         "op": "measure.capture", "as": "baseline", "frames": 48000 },
    { "id": "audible",          "op": "assert.nonSilent", "capture": "baseline",
      "taps": ["model.left", "model.right", "monitor.left", "monitor.right"], "minRmsDb": -40 },
    { "id": "press",            "op": "ui.press", "target": "mixer.space.hold" },
    { "id": "ui-held",          "op": "assert.ui", "target": "mixer.space.status", "text": "GIVING SPACE (HOLDING)" },
    { "id": "ramp",             "op": "audio.advance", "frames": 48000 },
    { "id": "engine-held",      "op": "assert.state", "path": "mixer.space.held", "equals": true },
    { "id": "held",             "op": "measure.capture", "as": "held", "frames": 48000 },
    { "id": "drums-ducked",     "op": "assert.changeDb", "from": "baseline", "to": "held",
      "tap": "model.left", "expectDb": -12.0, "toleranceDb": 0.05 },
    { "id": "rest-intact",      "op": "assert.unchanged", "from": "baseline", "to": "held",
      "taps": ["model.right", "monitor.left", "monitor.right"], "match": "bitExact" },
    { "id": "release",          "op": "ui.release", "target": "mixer.space.hold" },
    { "id": "ui-released",      "op": "assert.ui", "target": "mixer.space.status", "text": "HOLD · GIVE ME SPACE" },
    { "id": "recover",          "op": "audio.advance", "frames": 96000 },
    { "id": "recovered",        "op": "measure.capture", "as": "recovered", "frames": 48000 },
    { "id": "back-to-baseline", "op": "assert.unchanged", "from": "baseline", "to": "recovered",
      "taps": ["model.left", "model.right", "monitor.left", "monitor.right"], "match": "bitExact" },
    { "id": "engine-released",  "op": "assert.state", "path": "mixer.space.held", "equals": false }
  ],
  "finally": [ { "op": "ui.releaseOwnedHolds" } ]
}
```

Why the numbers work: drums play left only and pad right only, so `model.left` is drums on the Model Send and `model.right` is the pad. Both fixtures are 48,000-frame loops and every capture starts a whole number of loops after setup (frames 48,000, 144,000 and 288,000), so each window reads the same stored samples. The two 24,000-frame advances during the target changes add up to one loop, so the baseline still starts at frame 48,000. The 0.5 s attack ends at frame 120,000, before the `held` window; the 1 s release ends at 240,000, before `recovered`. Expected results come from the physics of the fixture (a −12 dB ratio, bit equality), not from stored golden audio.

Why the target is changed twice: Drums Only is the default, so selecting it proves nothing. Going to All Backing and back means the final Drums Only state was reached through the combo's listener, and the engine's resolved bus set is checked after each change. The UI check comes after the advance on purpose: the combo re-syncs from engine telemetry, so a dropped command shows up as the combo reverting.

**The wrong-bus negative — `drive/scenarios/negative/mixer-give-me-space-all-backing.json`.** Identical, except the target is left on All Backing and the state assertions expect All Backing, so the UI and the engine agree and every state assertion passes. The PCM assertions are unchanged. The run must fail at `rest-intact` with `model.right` as the only failing tap (−12 dB where bit equality was required), while both monitor taps still match. This is the case the audio check exists for: UI and telemetry are consistent with each other and the wrong bus is still ducked. The runner stops at the first failed assertion and then runs `finally`; `assert.unchanged` reports a result per tap. Files under `negative/` are run only by `DriveHonestyTest`, never by the pass-required replay test.

**The parameterized variant — `drive/scenarios/mixer-give-me-space-depth.json`.** Same steps, plus:

```json
"params": { "depthDb": { "type": "number", "unit": "dB", "min": -24, "max": -3, "step": 0.1, "default": -12 } },
…
{ "id": "set-depth",    "op": "ui.set", "target": "mixer.space.depth", "value": { "$param": "depthDb" } },
…
{ "id": "drums-ducked", "op": "assert.changeDb", "from": "baseline", "to": "held",
  "tap": "model.left", "expectDb": { "$param": "depthDb" }, "toleranceDb": 0.05 }
```

JUnit runs it at −6, −12 and −24 dB. It tests the depth slider's link to the engine, which nothing covers today.

**Why this cannot report a false positive.** The hold label comes from UI-local flags, so it can say "GIVING SPACE" while the engine does nothing. That is why `ui-held` alone never passes the run: `engine-held` reads engine telemetry and `drums-ducked` reads output PCM, and neither is reachable from the UI layer.

**Evidence.** `.drive/runs/<utc>-<scenario>-<hex>/` (gitignored):

- `manifest.json`: scenario name and hash, git commit, resolved `params`, `mode`, `surface`, `clock` (mode, sample rate, end frame), `audio: simulated`, `hardware: none`, result, UI/domain/assert counts, failed step, per-capture RMS, peak and PCM SHA-256 per tap, and an `artifacts` list.
- `steps.jsonl`: one line per operation with actor, stages, engine frame, wall time and error.
- `state-before.json`, `state-after.json`, compact trees, and `failure.png` on failure.
- `audio/*.wav` (48 kHz float32) only on failure or with `--keep-audio`.

An artifact record is `{id, kind, path, sha256, frames, startFrame, tap, step}`. The manifest is versioned and additive: readers ignore fields they do not know. Paths in responses are repo-relative; home paths are rewritten to `~`; text-field contents are omitted; the bearer token is never written anywhere but the instance file.

## 6. MCP connection

**Transport.** Two pieces, both in `studio-drive`:

1. **In-app endpoint** — `com.sun.net.httpserver.HttpServer` bound to the loopback address on an ephemeral port. `POST /mcp`, one JSON-RPC message per request, `application/json` reply. Bearer token required (401 otherwise); any `Origin` header is refused (403); `Host` must be `127.0.0.1:<port>`; GET and DELETE return 405; 1 MiB body cap. Started only when `--drive` is given.
2. **Stdio bridge** — `StdioBridge`, a small JVM the client launches. It answers `initialize`, `tools/list` and `ping` from a static catalog and forwards `tools/call` to the instance named in `.drive/instances/<name>.json` (mode 0600: port, token, pid). If no instance is running, tools still list and calls return `no_instance` with the launch command. It writes only MCP messages to stdout.

The bridge is the single supported client configuration because the stdio `command`/`args` shape is identical in Claude Code, Antigravity and Gemini CLI, while each uses a different key for remote servers. It also keeps the token out of every client config and avoids a fixed port.

**Protocol.** Legacy handshake: `initialize` at `2025-11-25` (also accepting `2025-06-18`, `2025-03-26`), `notifications/initialized`, `ping`, `tools/list`, `tools/call`. `server/discover` returns `-32601` so dual-revision clients fall back. No sessions, SSE, tasks, progress, resources or prompts. Results are one text block of compact JSON (no `outputSchema`), `isError: true` for tool failures. Schemas are flat (no `oneOf`, `$ref`, `additionalProperties`). Every call is bounded at 30 s.

**Why not the official Java SDK (2.2.1).** Its HTTP transports are Jakarta servlets needing Tomcat or Jetty, it adds Reactor and a schema validator, and it would push the app's Jackson from 2.17.1 to 2.21.x. Drive needs five methods. **Fallback** if the hand-rolled bridge proves brittle against a client: use the SDK's stdio transport inside the bridge process only, which has its own classpath and leaves the app untouched.

**Tools (server name `studiodrive`)**

| Tool | Purpose |
|---|---|
| `drive_status` | Mode, surface, clock, owned holds with remaining lease, available and loaded fixtures, whether the instance is still at a clean start, what is not permitted |
| `fixture_load` | Sim only: load a named fixture from `drive/fixtures/` (domain path, journaled as such) |
| `ui_tree` | Compact tree by ID prefix, with typed value metadata (capped at 200 nodes) |
| `ui_act` | `click`, `select`, `set`, `press`, `release` on an ID; a press takes a lease |
| `drive_observe` | State paths from adapters |
| `audio_measure` | Sim only: advance N frames, return per-tap RMS/peak/hash, optional delta against a named earlier capture |
| `drive_sequence` | Sim only: run an ordered list of v1 steps in one call, on the frame clock, with holds released at the end. Bounded at 32 steps and 30 s of audio. No setup operations. |
| `ui_capture` | Offscreen paint of the app's own components to PNG (path; inline image on request) |
| `scenario_run` | Run a file under `drive/scenarios/` with optional parameters; returns summary and evidence path |

**Two ways to hold, by design.** An agent can press, think, measure and release across separate calls; that path is lease-protected and its timing depends on the model. For a measurement that must not depend on model latency, the agent sends the press, advance, capture and release as one `drive_sequence`. It is the same runner and the same operations as a scenario file, composed by the agent from what it discovered, and it returns every step's stages and every capture's numbers. Assertions are optional inside it; without them the result is `completed_unverified` and the agent interprets the numbers itself.

Deferred from the handoff's list: `ui_inspect` (covered by `ui_tree` with a scope), `drive_wait` (poll `ui_tree`), `scenario_status` and `scenario_cancel` (runs are synchronous and short). Every interactive call is journaled in scenario format, which is how an agent session becomes a saved regression test.

**Clients.** Claude Code and Antigravity are both required. Antigravity's MCP configuration is per workspace, not per model, so Astra and Gemini should see the same tools; B5 checks each. (Antigravity's public docs did not let me confirm which model "Astra" is; the plan does not depend on it.)

**Already supported today:** `mvn clean test`, `./scripts/run-fake.sh`, `./scripts/run-studio.sh [--tab …]`, `--screenshot <png>`.

**Proposed (none exist yet):**

| Item | What it does |
|---|---|
| `--drive=sim` | Isolated all-fake launch with Drive on; the only accepted value through Phase 4 |
| `--drive-home <dir>` | Instance files, sim data and evidence; default `<repo>/.drive` |
| `--drive-name <name>` | Instance name; default `sim` |
| `scripts/run-drive-sim.sh` | Offline build, then launch the isolated instance |
| `scripts/studio-drive-mcp.sh` | Launch the stdio bridge; `--print-config claude\|antigravity` prints a paste-ready block |
| `scripts/drive-run.sh <scenario> [--param k=v] [--keep-audio]` | Model-free runner in a fresh JVM; exit 0 pass, 1 fail, 2 error |

How Daniel uses it: enable by launching with `scripts/run-drive-sim.sh` (Drive is off, with no thread, socket or file, unless `--drive` is passed). Connect an agent to the running instance by registering `scripts/studio-drive-mcp.sh` once per client. Launching an isolated instance is the same script; agents run it from their own terminal rather than through the bridge.

## 7. Delivery plan

Isolation for commit 4, stated once: `DriveSimLauncher` creates `.drive/sim-data/<runId>/` and hands `assembleCockpit` only paths under it, using the smoke test's recipe (`FakeChordPulseApi`, `FakeMrtApi`, `FakeMusicCoCaBridge`, simulated FM9, `DemoJamArchitectLlm`, temp favorites, empty prompt DB, empty real-loops repo, no event store, no owned bridge, `fakeAudioMode = true`). Two small production changes close the remaining leaks: `StudioSettings.defaultDataDir()` honours `-Dstudio.data.dir`, and the two fixed sim temp dirs in `assembleCockpit` (`StudioApp.java:497`, `:592`) follow it. The launch also passes the existing `-Dfm9.log.disableFile=true`.

| # | Commit | Files | Tests | Dev effort | Confidence |
|---|---|---|---|---|---|
| 0 | Move handoff into the repo; note for Carbon | `mv mrt3-goose/HANDOFF_FABLE_STUDIO_DRIVE.md practice-studio/docs/` (untracked there, so nothing to commit in mrt3-goose; content unchanged). New `docs/MIXER_REALMODE_COMMAND_QUEUE_NOTE.md` (contents below). No code. | Baseline `mvn -o -q clean test` at `f0180c4`, result recorded | 30 min | high |
| 1 | `studio-drive` core | `studio-drive/pom.xml`; root `pom.xml` (module + managed dep); the `com.studio.drive`, `.ui`, `.audio`, `.scenario`, `.evidence` classes from section 3, including typed node metadata, `params`, fixture files, inline step sequences, the EDT claim flag, artifact records and `WavFloatWriter` | `UiDriverTest`, `HoldRegistryTest`, `EdtExecutorTest`, `ScenarioParserTest`, `ScenarioRunnerTest`, `PcmStatsTest`, `RedactorTest`, `DrivePackageBoundaryTest`, `DriveContractsAreBrandFreeTest` (toy Swing fixtures, no app) | 7–10 h | medium-high |
| 2 | Stable IDs and shared offscreen root | `StudioMixerTabPanel.java` (private tag helper; tags at `:164–182`, in `BusWidgets`, master mute); `StudioFrame.java` (`studio.tabs`, plus a key on each of its five tab pages); `StudioApp.java` (`StudioRuntime.buildOffscreenTabs()` extracted from `renderScreenshot` `:819–825`, keys on the `groove` and `mixer` pages); `studio-app/pom.xml` | `DriveIdCatalogTest` (IDs and tab keys present and unique; units declared on numeric controls; arm, device, WAV and preset controls carry none) | 1–2 h | high |
| 3 | First scenarios with audio proof | `studio-app/.../drive/MixerDriveAdapter.java`, `StudioDriveHost.java`, `DriveSimFixture.java`, `DriveScenarioMain.java`; `drive/fixtures/mixer.separated-stems.json`; the two scenarios and the negative in section 5; `scripts/drive-run.sh`; `.gitignore` (+`.drive/`) | `DriveScenarioReplayTest` (top-level scenarios only, including depth at three values), `DriveHonestyTest` (decoy engine, wrong-bus negative, no fixture) | 5–8 h | medium |
| 4 | Isolated sim launch | `StudioSettings.java`; `StudioApp.java` (early `--drive` branch in `main` near `:127`; sim dirs); `DriveSimLauncher.java`; `scripts/run-drive-sim.sh` | `StudioSettingsTest` addition, `DriveSimLauncherIsolationTest` | 3–5 h | medium |
| 5 | MCP endpoint, bridge, client setup | `com.studio.drive.mcp.*` (nine tools, including `fixture_load` and `drive_sequence`); `StudioDriveHost.java`; `scripts/studio-drive-mcp.sh`; `drive/README.md`; paste-ready client config blocks per D2 | `McpDispatcherTest`, `DriveHttpEndpointSecurityTest`, `StdioBridgeTest`, `DriveMcpEndToEndTest` (fixture load, sequence determinism, lease expiry notice) | 6–9 h, plus 1–2 h of client checks with Daniel | medium |
| 6 | Groove Lab scenario | `GrooveLabTabPanel.java` (tags); `GrooveDriveAdapter.java`; `DriveSimFixture` synthetic 6-voice kit option; two scenarios | Replay test entries; 20-run repeat | 3–5 h | medium |

Total for commits 0–6: about 26–40 h of development. Live hardware time: none. Human listening: none required.

**The note for Carbon (commit 0, documentation only).** `docs/MIXER_REALMODE_COMMAND_QUEUE_NOTE.md` records two findings in the real-mode mixer and leaves the fix to Carbon. Drive work does not touch this code path.

- Two consumers on a single-consumer queue. `StudioMixerTabPanel.refreshTelemetryUi()` (`:640`) calls `engine.flushPendingCommands()` (`MixEngine.java:762`) on the EDT every 33 ms and after most clicks. In real mode the `studio-mixer-offline-clock` thread (`OutputSessionController.java:281`) or the armed audio callback calls `processInterleaved` (`MixEngine.java:817`) at the same time. Both reach `drainPendingCommands` (`:1028`) and both mutate render state. A command can be applied twice, skipped, or applied against a slot the other thread is clearing.
- Silent command loss. The queue's `push` (`MixEngine.java:121`) returns false when its 1024 slots are full, and every setter ignores the result.
- Why fake mode and the existing tests do not show it: there is no clock thread in fake mode, so the EDT is the only consumer.
- Suggested directions, for Carbon to choose: let the UI read `latestTelemetry()` only while any clock is running and flush only when none is; count dropped commands in telemetry and surface them; add a two-thread stress test around drain.
- It must be resolved before any live Drive mode (Phase 6).

`MixerDriveAdapter` takes `(panel, observedEngine)`; production passes `panel.engine()`. That constructor is the only seam the fault double needs.

**Rollback.** Each commit reverts on its own. Drive is inert without `--drive`. The ID tags are unread client properties. Removing the module is one `<module>` line and one dependency.

**Kept deliberately simple.** IDs are the only selector (no text or path lookup for actions). No pixel comparison. No recorder UI. No expressions in scenarios. No generic "invoke" endpoint. One module. Five JSON-RPC methods. Nine tools, with the sequence tool reusing the scenario runner rather than adding a second execution path.

### Phase 4 — Freeplay and guides (planned, approved separately)

- **Bounded freeplay, sim only.** An agent explores ID'd controls through the existing tools under a server-enforced step and time budget. `drive_status` reports coverage (which IDs and actions were exercised). Stuck states (EDT timeout, leaked hold, unexpected modal) end the session with evidence. Because replay is deterministic, a failing journal is shrunk by replaying subsets to a minimal failing sequence, written to `.drive/candidates/`. Nothing writes to `drive/scenarios/` except a reviewed commit, so an agent cannot quietly edit an assertion to pass; the manifest records the scenario hash. About 4–6 h.
- **Guide generation.** A `ui.capture` step and a small writer turn a passing run into a checklist with real labels, observed states and component screenshots stamped with the run ID. First guide: "How to give the band more room without changing your headphones". A simulated run shows the control works; it does not show the model responded musically, and the guide says so. The existing `--screenshot` staging path is never used as evidence. About 3–5 h.
- Recording a human's own clicks is left until there is a concrete need; the IDs make it possible.

### Phase 5 — Automated experimentation and discovery (named, deferred)

The goal: an LLM, or Daniel, poses a musical question such as "which combinations of drum influence, swing, coherence and prompt interpolation encourage a move to a different pocket while harmony holds and the guitar still matters", and the system designs, runs and evaluates the trials reproducibly.

**What already exists and is reused:** seeded, cached, byte-reproducible MLX renders with per-frame control schedules; shared-prefix branching for matched histories; a Sobol sampler and recipe format; timing scores; blind −21 LUFS players. All in `mrt3-goose`.

**What Drive contributes:** the exact Model Send audio and executed action journal for a parameterized scenario, rendered by Studio's own mixer and controls, with hashes that prove two trials shared an identical input prefix.

**Recommended shape (to be planned in its own pass):** the experiment layer lives beside the MLX pipeline in `mrt3-goose` and calls `scripts/drive-run.sh` with a parameter map per trial. Resume falls out of content hashes on both sides. Drive gains no Python, model or sampler dependency.

**Suggested order, each step small:**

1. Hand-off proof. One scenario exports the whole-run Model Send; a Python check encodes it and compares tokens against the Python-mixed equivalent. This settles what "same input" means before any experiment depends on it.
2. First experiment, one variable, matched seeds. Candidate: Give Me Space on the drum guide for two bars at 0, −6, −12 and −24 dB, with pad and kit section WAVs on mixer buses and the synthetic lead, seeds 42 and 1337, scored with the §14 offbeat measure and a blind listen.
3. Small designed sweeps over two or three variables using the existing sampler; bar- and model-frame-relative automation added to the scenario format when first needed.
4. Evaluation: DSP metrics, a blind multimodal evaluator and blind human ratings behind one structured result format.
5. LLM orchestration, refinement from earlier outcomes, and promotion of a configuration to a Studio preset through the existing profile snapshot.

**Principles recorded now so they are not lost**

- Evaluators receive anonymized, loudness-matched audio and nothing else: no parameters, expected outcomes, model identities or keys. Blinding is a separate step from experiment design, and the key is stored apart from the pack.
- Evaluator trust is measured, not assumed: shuffled repeat trials for consistency, agreement with Daniel's ratings on held-out examples, and only then use for prioritizing a listening queue.
- Novelty is an outcome in its own right. Surprising, compelling results and null results are both kept.
- Sending audio to an external model is an outward-facing action that needs explicit authorization. Private DI recordings stay local unless Daniel opts in.
- No LLM sits in the sample-accurate loop. It submits bounded requests; the clock executes them.
- Offline-to-live equivalence is its own evaluation item.

### Phase 6 — Live validation (deferred, separately authorized)

Real Hello A2A playback, devices and hardware, with human listening. Requires the read-only live mode, a resolution of the mixer race (D3), and explicit authorization for each sensitive capability.

## 8. Failure tests and acceptance

**Failure tests (each asserts the failing step or error code, not just "fails")**

| # | Test | Expected |
|---|---|---|
| 1 | Two components share an ID | `ambiguous_target`, nothing dispatched |
| 2 | Disabled control; hidden ancestor; unselected tab page | `disabled` / `not_visible` |
| 3 | Modal dialog showing | `blocked_by_modal`, returns within bound |
| 4 | Hold surface with no listener | `no_listener` |
| 5 | EDT blocked before the action starts, then unblocked | `edt_timeout` with `not_started`, no hang; after the EDT drains, the action's side effect has still not happened and the journal shows `dropped_after_timeout` |
| 5b | Action blocks after it has started | `edt_timeout` with `in_flight`; further actions refused with `busy`; when it finishes the journal records what it did and a resulting hold is released by cleanup |
| 6 | Listener that does nothing, step has `expect` | `observed` fails; run failed |
| 7 | Assertion fails mid-hold | `finally` runs; hold released through the UI path |
| 8 | Hold lease expires | `MOUSE_RELEASED` dispatched, journaled |
| 9 | Unknown op, field or version; `setup.*` inside `steps`; no asserts | `invalid_scenario`; `completed_unverified` |
| 10 | **Broken UI→engine link:** production panel built on a decoy engine, Drive observing the real one. Run three ways, so each layer of evidence is shown to catch it on its own. | Full scenario: fails at `engine-all`, the first engine check. Target-change block removed: `ui-held` passes, fails at `engine-held`. `engine-held` also removed: fails at `drums-ducked` (expected −12.0 dB, measured 0.00 dB). |
| 11 | **Wrong bus, caught by audio:** the `negative/…all-backing` scenario, whose state assertions expect All Backing and pass | Fails at `rest-intact`; `model.right` is the only failing tap; both monitor taps still match |
| 11b | **Broken target listener:** toy combo whose listener does not forward, in the positive scenario's shape | Fails at the first engine-target assertion after the change, before any audio step |
| 12 | No fixture loaded | Fails at `audible`, not later |
| 13 | After any sim run | `mixer.output.armed` and `mixer.monitor.armed` are false; arm controls unreachable |
| 14 | Endpoint without token, wrong token, with `Origin`, via GET, oversized body | 401, 401, 403, 405, 413; bound address is loopback |
| 15 | Bridge with no instance; bridge stdout | Tools list; calls return `no_instance`; stdout is JSON only |
| 16 | Client disconnects during a hold | Released within 1 s |
| 17 | Token or home path in journal or evidence | Absent |
| 18 | Undeclared, mistyped, out-of-range or off-grid parameter or value | `invalid_parameter` / `invalid_value`, nothing dispatched |
| 19 | **Rename rehearsal:** window and every tab retitled in the fixture | Both scenarios pass unchanged |
| 20 | Product name in `studio-drive` sources, scenario files, the ID catalog or tool names | Absent (`DriveContractsAreBrandFreeTest`) |
| 21 | Interactive press, then no call until the lease has passed | Control released through the UI path; the next response carries the lease notice; a measurement taken afterwards shows the release, not a hold |
| 22 | The same `drive_sequence` (press, advance, capture, release) sent twice on a freshly loaded fixture, with an arbitrary pause before and between calls | Identical capture hashes both times; no hold left owned |
| 23 | `fixture_load` on a fresh instance, then `audio_measure` | All four taps non-silent; journal shows one domain operation by actor `mcp` and no `scenario_run` |

**Acceptance — Phase 1**

- A1. `mvn -o -q clean test` is green, with existing tests unmodified.
- A2. The scenario passes under JUnit and from `scripts/drive-run.sh` in a fresh JVM; two runs produce identical capture hashes.
- A3. Tests 10, 11, 11b and 12 fail at exactly the stated step. Tests 5 and 5b hold.
- A4. The report shows 5 UI steps (open tab, two target changes, press, release) and the fixture's 2 domain operations, counted separately. The engine's target bus set is verified after each target change.
- A5. The `studio-mixer` diff contains only tag lines; behaviour without `--drive` is unchanged.
- A6. The depth scenario passes at −6, −12 and −24 dB, and test 18 holds.
- A7. The manifest records resolved parameters, clock, and artifact records with SHA-256. With `--keep-audio`, the exported WAV's samples hash to the value in the manifest, identically across two runs.
- A8. Tests 19 and 20 hold: retitling the window and tabs changes no scenario result, and no contract contains the product name.

**Acceptance — Phase 2**

- B1. `scripts/run-drive-sim.sh` opens a window whose title carries the `[DRIVE SIM]` marker after the app's display name; nothing under `~/.practice-studio`, `~/.javabot` or `~/.jam-deck` is newer than the pre-launch marker; the process has exactly one listening socket, on 127.0.0.1.
- B2. Without `--drive`, no Drive thread, socket or file exists.
- B3. Through the bridge on a fresh instance: 9 tools listed; `fixture_load`, then one `drive_sequence` of press, advance, capture and release shows −12.0 dB on `model.left` and bit equality on the other three taps.
- B4. In Claude Code, on a fresh instance with `scenario_run` left out of the allowed tools, the agent is asked only to find Give Me Space, hold it on Drums Only and prove from audio what changed. It loads the fixture, discovers the controls with `ui_tree`, and proves the change with its own `drive_sequence`. Its journal contains no `scenario_run`. Afterwards the committed scenario is run in the same windowed instance as confirmation and passes.
- B5. The same sequence works in Antigravity under Gemini and under Astra; the bridge log records the protocol revision each sent.
- B6. Tests 14–17 pass.
- B7. Tests 21–23 pass: lease recovery for interactive holds, latency-independent results from `drive_sequence`, and fixture loading without a scenario.

**Acceptance — Phase 3**

- C1. Groove scenarios pass: loading then ready; missing kit shows the build message with Play disabled; selecting the tab leaves transport untouched; Play transfers ownership; stopping another source leaves the active one playing.
- C2. Reports say `clock: wall`; 20 consecutive runs pass.

Phases 4–6 get their own acceptance criteria when planned. Nothing in them is a condition of Phases 1–3.

## 9. Verification commands

All proposed scripts are marked (P). In the agent shell use `mvn -o` and `/opt/homebrew/opt/openjdk/bin/java`.

| Purpose | Command | Evidence class |
|---|---|---|
| Build and all tests | `cd /Users/farles/git/practice-studio && mvn -o -q clean test` | simulated audio, offscreen |
| Drive unit tests | `mvn -o -q -pl studio-drive test` | none (toy fixtures) |
| Replay and honesty tests | `mvn -o -q -pl studio-app -am test -Dtest='Drive*Test' -Dsurefire.failIfNoSpecifiedTests=false` | simulated audio, offscreen |
| Model-free runner (P) | `./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-drums-only.json` | simulated audio, offscreen |
| Parameterized run with audio kept (P) | `./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-depth.json --param depthDb=-6 --keep-audio` | simulated audio, offscreen |
| Isolated launch (P) | `touch /private/tmp/drive-marker && ./scripts/run-drive-sim.sh` | simulated audio, visible GUI |
| Isolation check after exit | `find ~/.practice-studio ~/.javabot ~/.jam-deck -newer /private/tmp/drive-marker -print` (expect no output) | — |
| Listening sockets | `lsof -nP -iTCP -sTCP:LISTEN -a -p "$(jq -r .pid .drive/instances/sim.json)"` | — |
| MCP smoke, no external downloads (P) | `printf '%s\n' '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"smoke","version":"0"}}}' '{"jsonrpc":"2.0","method":"notifications/initialized"}' '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' \| ./scripts/studio-drive-mcp.sh` | — |
| Claude Code register (P; Daniel runs) | `claude mcp add studiodrive -- /Users/farles/git/practice-studio/scripts/studio-drive-mcp.sh` | — |
| Agent discovery demo without the scenario tool (P) | `claude -p "Using studiodrive on the running simulator: load the mixer.separated-stems fixture, find Give Me Space, hold it on Drums Only, and prove from measured audio what changed and what did not." --allowedTools "mcp__studiodrive__drive_status,mcp__studiodrive__fixture_load,mcp__studiodrive__ui_tree,mcp__studiodrive__ui_act,mcp__studiodrive__drive_observe,mcp__studiodrive__audio_measure,mcp__studiodrive__drive_sequence"` | simulated audio, visible GUI |
| Evidence summary | `jq '{result,params,surface,clock,audio,hardware,counts,failedStep}' .drive/runs/<id>/manifest.json` | — |
| Failed steps | `jq -c 'select(.error)' .drive/runs/<id>/steps.jsonl` | — |

Nothing in Phases 1–4 produces model, hardware or human-listening evidence, and no report will claim it.

## 10. Decisions (approved by Daniel)

| # | Decision | Approved as |
|---|---|---|
| D1 | Scope | Commits 0–5, including the small extension points in section 4, with a stop to show the Phase 1 results after commit 3. Commit 6 follows once the agent demo works. Phases 4–6 are planned and approved separately. |
| D2 | Client configuration | I generate paste-ready blocks and Daniel registers the bridge himself in Claude Code and Antigravity. I do not edit `~/.claude.json` or `~/.gemini/config/mcp_config.json`. If a relative `command` proves to work, I add project-scoped `.mcp.json` and `.agents/mcp_config.json` with no secrets or personal paths. |
| D3 | The real-mode mixer race and ignored queue-full result | Kept out of this series. Documented for Carbon in commit 0 (section 7). Must be resolved before Phase 6. |

**Adjustments incorporated at approval**

| Requested | Where |
|---|---|
| Exercise the target selector through All Backing and back, checking engine state each time | Scenario steps `target-all` … `ui-drums` (section 5); A4 |
| Let an interactive agent start from a known fixture on a fresh instance without running the scenario | Fixture files and the `fixture_load` tool (sections 5, 6); test 23; B4 |
| Deterministic press, advance, measure and release independent of model latency, keeping lease recovery | `drive_sequence` and the two hold paths (sections 3, 6); tests 21, 22 |
| A timed-out EDT command must not run later | Claim flag in `EdtExecutor` (section 3); tests 5, 5b |
| Wrong-bus negative must fail on PCM, not on the earlier state assertion | Dedicated negative scenario (section 5); tests 11, 11b |
| Keep the mixer race separate and document it for Carbon | Commit 0 note (section 7) |
