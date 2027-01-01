# Studio Drive · Planning handoff for Fable

**January 1, 2027 · Daniel’s Practice Studio · Java 25 · macOS on Apple Silicon**

## Start here

Paste the following into a fresh Fable planning session opened in `/Users/farles/git/practice-studio` after Carbon finishes.

> Plan Studio Drive, our optional in-process automation and testing system for Practice Studio. Read `/Users/farles/git/mrt3-goose/HANDOFF_FABLE_STUDIO_DRIVE.md` in full. Inspect the current local source and tests in Practice Studio, including Carbon’s final mixer work and any relevant uncommitted changes. Check the companion Groove Lab source where needed. Treat the handoff as design intent and a time-stamped snapshot. Resolve discrepancies against the actual code and explain them. Work in plan mode only. Give me an implementation-ready, file-level plan with a small first end-to-end demonstration, architecture decisions, a deterministic scenario format, an MCP connection strategy, failure tests, and explicit acceptance criteria. Recommend defaults, challenge overengineering and identify only decisions that materially need me. Leave code, devices, running processes, user data, and settings untouched. I want to approve the plan before implementation.

**The most important demonstration** is an agent finding a real control in the running Studio UI, using it, and independently demonstrating the resulting change in audio. Save that operation as a regression test that runs from a clean start without a model. Deliberately break the link between the UI and the engine in a test double and show the test fails for the right reason.

**Quick navigation** · [Motivation](#1-why-daniel-wants-this) · [Source map](#source-map) · [First workflow](#3-prove-the-design-with-one-real-workflow) · [Architecture](#4-architecture-questions-the-plan-must-resolve) · [MCP](#5-mcp-design-and-operating-modes) · [Testing and guides](#6-durable-tests-freeplay-and-guides) · [Research](#7-musical-research-after-the-foundation-works) · [What Fable should deliver](#8-planning-deliverable-and-proposed-sequence)

### How to read this brief

- **Daniel’s decisions** are the name Studio Drive, the in-app direction, direct access to the application and its actual component tree, optional MCP access, and the ability to operate with or without an LLM. Implementation and verification are central uses.
- **Observed** means seen in the source during this review. Carbon was still working. There is no claim that the final tree builds, that any new test has run, or that an FM9 or A2A session has been verified.
- **Proposed** means a recommendation for Fable to evaluate. All Drive APIs, selectors, tool names, flags, schemas, examples and milestone boundaries below are sketches. They do not exist yet. Preserve the outcomes while simplifying the design where justified.

## 1. Why Daniel wants this

Daniel builds complex radar displays professionally. He has already used an optional embedded MCP server called UI Drive to give an agent operational access to a running application. It can explore freely, execute deterministic checklists independently or under LLM direction, and generate user guides from actual application behavior. It talks directly to the UI and its controls. No desktop robot, pointer coordinates, OCR, or image-driven clicking is needed. Recreate the useful pattern independently using Practice Studio’s own code. No workplace implementation or private materials are needed.

In this project the immediate value is a tighter engineering loop. A coding agent should be able to implement a feature, compile it, launch an isolated build, find the feature through the UI, operate it, verify the output, diagnose failures, repeat the test and publish a reusable scenario with documentation evidence. Daniel should be able to run the same checklist on demand without an AI subscription, a model call, or an MCP client.

The musical motivation matters. Daniel plays extended, fully improvised electric guitar jams and usually plays alone. He wants a responsive partner that can sustain a pocket, suggest a change, answer him, and carry an idea while he leaves space. Three questions guide the listening tests.

> Did the band make me want to play a different phrase? When I changed my phrase, did the band respond? Did I stop playing because I wanted to hear what the band would do next?

The current priority is orchestration and integration. Further model training is parked. Keep Cotter s0400 as a reference, with Spafford s0400 and Stock available for comparison. There is no training, cloud job, model change or new audio-generation task in this planning session.

### Four uses to keep in view

| Use | What the operator should be able to do | Evidence of success |
| --- | --- | --- |
| Engineering | Ask an agent to implement a mixer feature and test it in the built app | A replayable, failing-then-passing scenario that inspects independent output |
| Freeplay and troubleshooting | Explore available controls, follow an unexpected state, diagnose silence or doubled routing | Reproducible steps with before/after states, routing facts and failure artifacts |
| User guides | Walk a verified workflow and illustrate it with the current UI | Actual labels, relevant app-only images and a trace that can regenerate the guide |
| Music research | Schedule matched trials, collect outcomes and queue interesting takes for listening | A versioned trial manifest, source provenance and measured results with uncertainty |

The central design rule is **one way to execute an action**. A model may choose which action to request next. Once chosen, the same validated operation should be available to a local deterministic runner. Model reasoning itself does not have to be reproducible. The selected actions, preconditions and evidence should be.

## 2. Start from Carbon’s actual finish line

### Workspace snapshot

| Location | What to inspect |
| --- | --- |
| `/Users/farles/git/practice-studio` | Target repository. The inspected HEAD was `fe265ce` on `main`, with substantial local mixer edits. Check again. |
| `/Users/farles/git/mrt3-goose` | Companion model and Java repository. The inspected HEAD was `1f0fed1`. Local `clients/java/guide-lab/` was untracked at inspection and contained newer source. A commit-only comparison would miss it. |
| `/Users/farles/git/jam-mixer` | Earlier standalone Swift prototype. Historical reference only. The active mixer is Java inside Practice Studio. |
| Other local projects | Practice Studio consumes Maven artifacts from `jam-deck` and `javabot` as well. Avoid expanding the change across repositories without a concrete need. |

Start with these read-only checks. Read the applicable repository instructions and Carbon’s completion summary if available. Inspect untracked files separately. Preserve existing changes and distinguish source on disk from installed Maven artifacts.

```sh
git -C /Users/farles/git/practice-studio --no-optional-locks status --short --branch
git -C /Users/farles/git/practice-studio log -3 --oneline
git -C /Users/farles/git/practice-studio diff --stat HEAD
git -C /Users/farles/git/mrt3-goose --no-optional-locks status --short --branch -- clients/java
```

Record what landed, what is still local, what is still planned, and which checks Carbon actually ran. If a feature is missing, outline the fallback demonstration using the current mixer. Studio Drive should have useful first steps even if physical FM9 capture or a mixer feature is incomplete.

### Source map

Paths in this table are relative to `practice-studio`. Under each module, production packages start at `src/main/java/com/studio/` and tests at `src/test/java/com/studio/`. Find by symbol if files moved.

| Area | Current entry points and implications |
| --- | --- |
| Build and launch | Root `pom.xml` declares Java 25, Maven, FlatLaf, JUnit 5 and six current modules. `studio-app/pom.xml` and the test configuration enable native access. Inspect `scripts/run-studio.sh`, `run-fake.sh` and `install-upstreams.sh`. The last script installs multiple repositories with tests skipped. It is not a routine discovery step. |
| App composition | `studio-app/.../app/StudioApp.java` contains `main`, `StudioRuntime`, `buildFrame`, background polling, shutdown hooks and `renderScreenshot`. The live app, screenshots and smoke tests share runtime wiring. The one-shot screenshot path stages demo state and exits. A Drive screenshot must reflect the current session. |
| Shell | `StudioFrame` and `StudioMenuBar` own navigation. At inspection the seven tabs were Performance, Prompt Roulette, Real Loops, Jam Deck, FM9 Rig, Groove Lab (⌘6), Studio Mixer (⌘7). Preserve existing shortcuts. Bind to semantic names rather than tab indices. |
| Eventing | `studio-events/.../events/StudioEventBus`, `StudioEvent`, `DeliveryMode` and `StudioSessionGate`. Look at transport, beat, section, monitor, prompt, MRT, recording and rig events. The gate controls UI dispatch and restore windows. `StudioEventsHasNoSwingTest` protects this module from Swing/AWT dependencies. |
| Groove Lab | `studio-app/.../app/GrooveLabTabPanel.java` uses a `SwingWorker` to load a kit, then installs `GroovePanel`. Play, Restart, Stop and Mute room have listeners. A selected tab can still be loading or show a missing-kit error. Switching tabs alone should not start audio. |
| Harmonic source | `studio-harmonic/.../harmonic/StudioHarmonicCoordinator`, `realloops/WavSectionLooperEngine`, `RealLoopAudioDecoder.LiveBed`, `PcmAudioSink`, `FakePcmAudioSink`, `JavaSoundPcmSink`, `MonitorBusPumper`. Trace the source, render pump, output position, routing, and stop behavior separately. |
| Mixer UI and routing | `studio-app/.../app/StudioGuideTapSink.java` and `StudioApp` connect Studio sources and output ownership. `studio-mixer/.../mixer/ui/StudioMixerTabPanel.java` owns actual controls, hold gestures, focus recovery and source selection. |
| Mixer evidence | `MixEngine`, `MixerTelemetrySnapshot`, `StripTelemetry`, `LivePcmStreamRing`, `GiveMeSpaceEnvelope` and `ffm/OutputSessionController`. Inspect the current monitor controller too. Check which threads advance the engine, how commands reach audio and what snapshots can prove. |
| Sessions and devices | `app/profile/StudioProfileManager`, `StudioProfileStore`, `events/StudioSettings`, `studio-fm9/.../fm9/ui/Fm9WorkbenchController`, simulated MIDI transport, and existing FM9 footswitch actions. Profile restore may change state across multiple subsystems. |
| Existing verification | `studio-app/.../app/StudioAppSmokeTest` covers cross-tab behavior, shared transport, Groove Lab readiness and mixer integration. Review `GiveMeSpaceTest`, `StudioMixerPanelUiTest`, `LiveGuideBridgeAndSimTest`, `ValidationAndDeviceSafetyTest` and new multi-bus tests. Preserve fast direct unit tests alongside end-to-end checks. |

The companion project’s `clients/java/guide-lab/src/main/java/com/mrt3/guide/` contains `GrooveEngine`, `GroovePanel`, `TempoClock`, `GroovePreset` and `GroovePath`. The kit is normally under `data/eval/jfugue/groove_v1` in Daniel’s configured MRT3 repository. The separate `clients/java/mrt-core/.../control/bridge/MrtBridgeServer` connects Studio to Hello A2A. Keep that bridge and the MusicCoCa sidecar independent of Drive. Do not repurpose their ports or lifecycle.

### What changed while this was being written

The original integrated mixer had Guitar and Guide strips, WAV/simulated sources, a live guide tap, smooth gains and a disarmed model output. Carbon was working on four buses, independent monitoring and a routing fix. In the working tree I saw `BusId`, `BusDescriptor`, `GiveMeSpaceTarget`, separate model/monitor processor slots, a float stem tap, and offline model and monitor arrays. Check the final behavior. The earlier two-strip README may lag the source.

Two tests appeared during this review. Inspect `studio-app`’s `StudioGuideTapSinkTest` for switchback and playhead checks and `studio-mixer`’s `MultiBusFxHeadroomAndMonitorTest` for independent FX, headroom, custom percussion buses and monitor ownership. Identify what these tests already prove in isolation and what Drive should add through the running UI.

- Resolve buses by semantic ID, currently `guitar`, `pad`, `drums` and `real_loops`. Real Loops honors its own stem selector. Pad and Drums originate from the same Groove Lab rendering pass. Allow for future percussion splits. A dedicated bus does not establish that two transport sources can run simultaneously.
- The model receives a 48 kHz stereo mix, typically through BlackHole 2ch into Hello A2A. The room feed lets Daniel hear a different mix. Guitar can be monitored directly on the FM9. Default to disarmed outputs, no automatic mic substitution and no doubled guitar, guide or band return.
- The proposed first gesture, **Give Me Space**, ducks the model’s drums while preserving pad, guitar and room levels. Other targets include Pad Only and All Backing. The working UI showed −12 dB, 500 ms down, 1 s up. It has press/release, keyboard and focus-loss paths. Confirm actual defaults.
- A known switchback problem arose when returning from the mixer tap to direct output. Check Carbon’s fix for reopening the original sink, keeping the chord/beat playhead continuous and preventing duplicate writes while the mixer owns the device. Separate output arming from source selection. Never assume a second monitor is audible just because the tap is active.
- FM9 MIDI/tone control and live USB guitar audio capture are separate. The FM9 was disconnected during the original mixer work. Treat device presence, input mapping, clock drift and live latency as unverified until checked in a separately authorized hardware session.

## 3. Prove the design with one real workflow

**First scenario to plan — Give Me Space, Drums Only.** This is small enough to understand, yet exercises UI discovery, typed inputs, a nonstandard press gesture, an asynchronous mixer command, independent audio verification, cancellation, failure artifacts and replay. It can run without the FM9, BlackHole, A2A, the local kit or any recorded music.

### A. Deterministic fixture

Use the production Swing panel and its actual listener path with simulated dependencies. A test fixture may create the starting buffers and advance a manual audio clock. Mark setup helpers explicitly. They may not stand in for the UI action under test. Verify whether the implementation already provides the required test seams.

1. Start an isolated fake runtime. Verify the identity of the instance, simulated outputs and the absence of any armed hardware. Mount the actual mixer. Establish a reproducible baseline including trims, mutes, solos, monitor sends, FX bypass, sample rate and target. Inspect the initial state before changing anything.
2. Supply deterministic, nonzero 48 kHz stereo test buffers. Keep ample headroom and use distinguishable signals. For a particularly simple test use Drums on the left, Pad on the right and a separate Guitar-only control trial. For the combined case, use a paired control with identical input and only the drum contribution changed. Precompute the expected mix from the fixture values, independently of the mixer’s own code.
3. Let normal gain ramps settle. Save initial fader values, monitor state and a measured baseline. Ensure the monitor test has nonzero audio. Two silent monitor buffers are a vacuous pass. Confirm that a drum signal is actually present before asking whether it fell.
4. Use the component tree to find Studio Mixer, the target selector and the hold surface. Select All Backing, advance a block and verify the engine saw that target. Then select Drums Only and verify the change. Starting with the default Drums Only could let a disconnected selector pass. Exercise press through the registered UI behavior. Capture the post-dispatch UI state and a new engine snapshot after a block boundary.
5. Render the attack, a steady plateau, the release and a short tail under an exclusive test clock. At 48 kHz, 500 ms is 24,000 frames and 1 s is 48,000 frames. At −12 dB the isolated steady-state drum amplitude should be about 0.25119 of baseline. Compare after the ramp, avoid zero-crossing division and document tolerances and endpoint conventions. The full model sum generally falls by a different amount.
6. Check both model channels, unaffected instrument contributions, unchanged persistent settings and the room samples against the paired reference. Require exact equality when deterministic inputs and code paths justify it. Explain any numeric tolerance. Verify intermediate continuity, release back to baseline, and that an existing mute stays muted.
7. Repeat with early release, repeated press, tab change, focus loss and interruption of the controlling client. Confirm no stuck duck. Preserve unrelated physical holds. Define which cleanup is owned by the operator, the UI and Drive.
8. Verify exact control selection through the UI and a separate engine observation. Do not rely on the displayed decibel value to establish the PCM result. A panel-level test covers its listener path. A separate visible-window run should cover actual window focus, modality and keyboard routing where those matter.

### B. What proves the test is honest

Design at least one test-double fault that allows the button and label to change while dropping the audio command. The UI assertion should pass. The audio assertion must fail and identify the missing response. Add a wrong-bus or monitor-leak fault when practical. Demonstrate a green run after removing the fault. Keep fault injection in tests.

Plan a second, smaller real-component example with an ordinary button or slider. One candidate is Groove Lab’s **Play in Studio**. Disable or withhold a test kit to exercise unavailable/loading states. With a known fixture loaded, assert that selecting the tab leaves transport untouched, clicking Play transfers ownership, and stopping another source does not inadvertently stop the active one. A missing kit should produce a specific failure or an explicit skip for an optional local-media run.

### C. Minimal scenario shape

Illustrative JSON only. Fable should specify the smallest validated schema, including default deadlines, error semantics and a way to run a single step while debugging. The fixture below is hypothetical.

```json
{
  "schemaVersion": 1,
  "id": "mixer.space.drums-only",
  "requires": ["simulation", "manual-audio-clock", "mixer.split-buses"],
  "fixture": "steady-separated-stems-v1",
  "steps": [
    {"op": "ui.select", "id": "studio.tabs", "value": "mixer"},
    {"op": "ui.await", "id": "mixer.space.target", "state": "enabled", "timeoutMs": 2000},
    {"op": "ui.select", "id": "mixer.space.target", "value": "all_backing"},
    {"op": "audio.advance", "frames": 4800},
    {"op": "assert.state", "path": "engine.space.target", "expected": "all_backing"},
    {"op": "ui.select", "id": "mixer.space.target", "value": "drums_only"},
    {"op": "audio.advance", "frames": 4800},
    {"op": "assert.state", "path": "engine.space.target", "expected": "drums_only"},
    {"op": "measure.capture", "name": "baseline", "frames": 4800},
    {"op": "assert.nonSilent", "capture": "baseline", "channels": ["model.left", "model.right", "monitor.left", "monitor.right"]},
    {"op": "ui.press", "id": "mixer.space.hold"},
    {"op": "audio.advance", "frames": 24000},
    {"op": "assert.state", "path": "engine.space.held", "expected": true},
    {"op": "measure.capture", "name": "held", "frames": 4800},
    {"op": "ui.release", "id": "mixer.space.hold"},
    {"op": "audio.advance", "frames": 48000},
    {"op": "assert.state", "path": "engine.space.held", "expected": false},
    {"op": "measure.capture", "name": "recovered", "frames": 4800},
    {"op": "assert.changeDb", "channel": "model.left", "from": "baseline", "to": "held", "expected": -12, "tolerance": 0.1},
    {"op": "assert.unchanged", "channels": ["model.right", "monitor.left", "monitor.right"], "from": "baseline", "to": "held"},
    {"op": "assert.unchanged", "channels": ["model.left", "model.right", "monitor.left", "monitor.right"], "from": "baseline", "to": "recovered"}
  ],
  "finally": [{"op": "ui.releaseOwnedHolds"}]
}
```

For this example use stationary or exactly repeating buffers with phase-aligned windows, nonzero monitor signals, unity gains and no other contribution to model left. Define each capture as consuming the specified number of frames. Check both monitor channels across the ramps too, since equal endpoints could hide a brief dip. Compare arbitrary music against identical source-time windows from a separate reference run. A drum hit from one moment cannot serve as an amplitude reference for a different hit.

This scenario should work via an in-process test and through an actual MCP client against a running isolated Studio. Compare final state and measured outputs for both. Allow run identifiers and timings to differ. Show a non-LLM invocation for repeatability. Progressively expand coverage from there.

## 4. Architecture questions the plan must resolve

### One engine, multiple entry points

```text
 Agent via optional MCP     Local scenario runner     JUnit / recorded replay
           |                        |                         |
           +------------------------+-------------------------+
                                    |
                Typed commands, validation, permissions,
                targeting, execution, observations, trace
                       /                         \
         Swing component adapters          Studio service adapters
                    |                              |
         Actual app windows and UI       Transport, mixer, profiles, rig
                       \                         /
                Independent state, events and PCM evidence
```

**Starting proposal.** Add `studio-drive` as a Maven module inside Practice Studio. Keep the command and scenario machinery independent of MCP. Let `studio-app` assemble adapters from `StudioRuntime` and inject them at startup. Keep general contracts independent of app classes. Avoid a dependency from Drive back to `studio-app` or a Swing import in `studio-events`. Prefer packages to extra Maven modules until a dependency boundary warrants them. Compare an optional transport adapter with putting the whole SDK on Studio’s startup path. Include how Studio behaves when Drive is disabled or fails to bind.

Fable should sketch actual dependency arrows and name the few interfaces worth adding first. A plausible split is a target catalog, operation registry, Swing executor, observation source, scenario runner, evidence writer and MCP adapter. Avoid creating another copy of Studio’s mixer, application state or command logic. Reuse UI Actions and existing domain operations. A small shared binding extracted for a custom control may be sufficient.

### Two paths worth preserving

1. **UI operation.** Find a real component, apply its interaction through its registered behavior, observe the resulting controller and engine state. This is essential when testing the UI, exploring and documenting it. If the requested control is missing or disabled, report that fact. Never silently satisfy the step by calling the backend directly.
2. **Domain operation.** Ask an existing service to load a fixture, choose a scene, measure audio or schedule a musical move. This supports fast setup, batch experiments, state inspection and operations without controls. Report which path was used. A direct engine test alone cannot certify that a button works.

A user or agent should be able to discover both kinds. Both need identical authorization and logging rules. Reach application behaviors through a defined catalog, without a general-purpose JVM reflection or code-evaluation endpoint.

### Component discovery and interaction

- Start with the actual Studio windows and their ownership hierarchy. Include dialogs, menus, tab content, scroll panes and visible popups where relevant. Represent controls with logical IDs, role, human label, enabled/showing/selected state, typed value, bounds, units, allowed actions, and reasons an action is unavailable where known.
- Evaluate explicit stable IDs via Swing client properties, action metadata, or a registration helper. Keep accessible labels useful to humans. Suggested identifiers include `groove.transport.play`, `mixer.bus.drums.model.mute` and `mixer.space.hold`. Prefer semantic bus IDs to array indices. Labels change, meter text constantly updates and several tabs have a Stop button.
- Give untagged widgets discoverable, session-scoped references. Identify which references can be recorded for replay. Fail clearly on duplicate, stale, missing, hidden, disabled, unsupported or ambiguous targets. Resolve at action time and recheck before mutation. A rebuilt panel must invalidate old references. Use bounded subtrees, searches and concise diffs to avoid sending an entire Swing hierarchy on every step.
- Distinguish visible, displayable, selected and ready. Model a blocking modal window. Provide an explicit test mounting policy for headless panels. A non-visible component in the wrong tab should not pass an interactive workflow by accident.
- Cover standard buttons, toggles, tabs, sliders, combo boxes and text commit semantics first. Plan for keyboard shortcuts, menu items, spinner editors, sorted/filtered tables with model-row keys, trees and custom-painted components. Distinguish a slider drag from the final committed value. Return actual readback, units and bounds.
- The mixer’s current hold surface uses press/release listeners and a spacebar dispatcher. Model a bounded press with release ownership, cancellation and a watchdog. Test that releasing an automation hold cannot cancel a separate human hold. Document which checks really exercise the visible widget, shortcut dispatcher, shared action or underlying method.
- For custom canvases such as the FM9 grid or fretboard, plan semantic child targets backed by existing selection/hit-test models. Screenshots support visual inspection and guide generation. They are unnecessary for locating controls. `java.awt.Robot` and global OS input are outside the intended architecture.

### Threading, state and determinism

Use the [Java 25 Swing threading guidance](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/swing/package-summary.html). Keep reads of Swing models and changes to controls on the Event Dispatch Thread (EDT). Collect small immutable snapshots there. Waits, retries, serialization, network calls, artifact encoding and analysis belong off that thread. Consider modal actions whose handlers enter nested event loops. An MCP request waiting for a dialog must leave another operation able to interact with that dialog.

- Separate **accepted**, **dispatched**, **observed** and **verified**. An action may enqueue work on the EDT, a SwingWorker, the event bus, the audio queue or an external process. A successful dispatch proves only that stage.
- Capture an observation baseline and register listeners before dispatch where needed. Use bounded condition waits with fresh revisions, monotonic deadlines, cancellation, last observed state and reasons for timeout. Handle already-satisfied idempotent requests separately from evidence of a new change. Document how a retry avoids toggling twice.
- Reuse `StudioSessionGate` and the appropriate event delivery mode. An EDT barrier alone does not mean a restore is finished. A coalesced event feed can describe current state while missing intermediate steps. Distinguish ordered events from sampled telemetry. Avoid constant sleeps and any requirement that an actively metering application become globally idle.
- Ensure a single owner advances each audio engine. `MixEngine.renderOffline` advances sample position, drains commands and publishes telemetry. Concurrently invoking it on the live or preview engine to read state would change the performance. Use snapshots for live reads. In a controlled simulation use an explicitly owned manual renderer and deterministic fixtures. Verify how `fakeAudioMode` affects the preview clock and the asynchronous looper pump.
- Let Java schedule precisely timed gestures, including future beat- or bar-level control. The model and transport layer can submit an intent and observe actual execution. Preserve frame count, beat position, requested and actual dispatch separately. Reconcile BPM ramps, stops, seeks and restarts. Keep UI and Drive work out of real-time callbacks. Bound telemetry queues, report dropped observations and avoid audio-thread allocation, blocking, file I/O or logging by Drive.
- Separate reproducible fixture tests from real-clock integration checks and probabilistic musical trials. Seeded inputs and saved settings alone do not guarantee identical live hardware timing or generated music.

## 5. MCP design and operating modes

The user wants optional embedded access to an existing Practice Studio process. Preserve ordinary launching and playing with Drive disabled. Support an agent starting an isolated test instance, connecting to that exact instance, driving it, and shutting down only the instance it owns. A later user-enabled attach mode should work with a Studio session Daniel already has open.

### Transport decision for Fable

Compare the following two approaches. Recommend one for the first implementation and identify compatibility checks for the actual agent clients Daniel uses. Keep a direct Java runner whichever transport wins.

| Option | Why consider it | What the plan needs to address |
| --- | --- | --- |
| Embedded MCP over loopback Streamable HTTP | Straightforward attachment to an already-running desktop process | Optional startup, endpoint discovery, port collision, correct instance, authentication, origin checks, shutdown, client compatibility |
| Thin client-launched stdio adapter to a local Studio endpoint | Useful for hosts that start their own MCP server | Existing-instance discovery, lifecycle, secret handling, protocol-only stdout, avoiding a second Studio or second command implementation |

Prefer the smallest supported solution. Inspect the [official MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk), Java 25 compatibility, dependency footprint, logging, Jackson version interactions, and the protocol revisions supported by actual clients. Consult [MCP tools](https://modelcontextprotocol.io/specification/latest/server/tools), [transport overview](https://modelcontextprotocol.io/specification/latest/basic/transports), [Streamable HTTP requirements](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http) and [stdio framing](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/stdio). Pin a tested combination in the eventual implementation plan. Use the [MCP Inspector](https://modelcontextprotocol.io/docs/tools/inspector) or a compatible real client for a separate protocol smoke test. Do not assume the Java SDK and every client implement the same protocol revision.

The app already prints startup information to stdout. If using stdio, account for logging from Maven, the app and libraries. For HTTP, plan loopback-only binding, proper authentication, origin validation, and a controlled way to hand the client the correct endpoint without putting credentials in logs, scenarios or screenshots. Keep the Drive instance ID separate from any protocol-level session mechanism. Don’t couple Drive availability to the local MRT bridge or an LLM provider.

### Suggested small tool surface

Avoid hundreds of MCP tools, one for each button. Make capabilities discoverable with concise descriptions, bounded payloads, validated inputs and structured results. These names are illustrative.

| Proposed tool | Contract |
| --- | --- |
| `drive_status` | Version, app/instance identity, available features, active mode, fake/real services, current window, busy state, output ownership, limits |
| `ui_tree` and `ui_inspect` | Scoped search, stable ID or transient reference, hierarchy, values, available operations and reasons for disabled state |
| `ui_act` | Select, invoke, set, commit, press or release. Validate capability, expected prior state and actual target. Return action ID and post-dispatch evidence. |
| `drive_observe` and `drive_wait` | Typed state, event cursor, mixer snapshot, measured results and bounded predicates. Prevent stale evidence and unbounded responses. |
| `ui_capture` | App-owned window or subtree image and metadata. Include scale, view and redaction status. |
| `scenario_run`, `scenario_status` and `scenario_cancel` | Run reviewed data-only steps, return progress and artifacts, cancel safely, release owned inputs and report cleanup. |
| Later domain operations | Allowlisted transport, mixer, scene, prompt, timing, experiment and measurement operations through the same registry. |

For one concrete interaction, show a sample request, a structured successful response and a failure. Include target, instance, action ID, source path (UI or domain), units, prior and current value, relevant frame/event revision, and diagnostics. Errors should distinguish unknown control, ambiguity, stale instance, disabled, blocked by modal, rejected capability, missing asset, busy, timeout, cancelled, device lost and assertion failure. Decide which are retryable. Include limits on text, depth, images and retained history.

### Isolation is part of the first scenario

**Observed caveat.** `--fake-all` selects simulated services for several subsystems, but `StudioApp.main` still loads settings and resolves real data paths. At inspection these included `~/.practice-studio`, `~/.javabot`, the Jam Architect event store, prompt DB paths, favorites and Real Loop locations. A screenshot run and an interactive fake session have different branches. Inspect startup, delayed tasks, profile restoration, autosave and shutdown before claiming isolation. A real-mode launcher with just `--screenshot` is insufficient as an isolation plan.

Propose the smallest way to inject a temporary data root, test settings, a known simulated kit and a fake clock. Prevent interactions with personal settings, production stores, external providers, MIDI devices and hardware audio outputs during routine automated testing. Demonstrate that the test instance cannot attach to or control an already running live Studio. Verify teardown after successful, failed and cancelled runs, including threads, listeners, timers, pending tasks and the endpoint.

| Suggested mode | Intended scope |
| --- | --- |
| Disabled | Normal Studio. No automation listener or routine scanning overhead. |
| Isolated simulation | Full approved exploration and mutation against fake services, fixtures and disposable data. Default for tests and freeplay. |
| Live observation | Explicit opt-in, bounded redacted readback, no actions that change playback or devices. |
| Live operation | Explicit opt-in for selected operations. Make current permissions visible and revocable. Preserve human control, output mute and stop. |
| Sensitive operations | Separate deliberate enablement for hardware writes, arming, recording, persistent profile changes or external requests. Keep these out of early automation. |

This is a suggested policy model. Preserve Daniel’s goal of unattended, useful testing in simulation. Avoid per-step prompts during an authorized test run. Enforce decisions at dispatch regardless of whether a request came from MCP, replay, a nested scenario or a generic UI command. A button labeled Save can write a real preset. A generic invoke must respect the same restrictions as the corresponding domain command.

Treat displayed labels, prompts, model output and file contents as data. Keep tokens, credentials, passwords, personal paths, unrelated window contents and raw recordings out of model-facing responses by default. Bound freeplay by steps and duration. Provide cancellation and recovery from disconnects, avoid competing writers, and keep manual intervention effective. Describe who owns a held action and what happens when Daniel takes over mid-scenario.

## 6. Durable tests, freeplay and guides

### Scenario execution and recording

Prefer one versioned, data-only format with typed operations, fixture IDs, validated parameters, a deterministic clock policy, conditional waits, assertions, cleanup and bounded repeats. Start with ordered steps. Defer a general scripting language. Keep the runner callable from JUnit and a local command line without an MCP client, server or LLM.

Record the semantic interaction, actual accepted value, stable target and action provenance. Preserve hold durations and meaningful fader curves. Coalesce incidental slider chatter while retaining the original trace when needed for debugging. Distinguish Daniel’s actions from a timer refreshing a label, a profile restore, a MIDI control, an LLM action or an internal event. Avoid echoing derived changes as new user commands. Capture before-state dependencies, audio clock positions and side effects. Explicitly mark operations that cannot safely be replayed.

A freeplay agent should be able to explore enabled controls in simulation, track which paths it covered, detect stuck or invalid states and return a minimal failing sequence. Turn a valuable discovery into a short reviewed regression scenario. Separate generated test ideas from approved expectations. The agent must not silently rewrite a failing assertion or golden artifact to make its own implementation pass.

### Evidence per run

- Manifest with scenario/schema revision, build identity and known local changes, fixture IDs, relevant seeds, active services, modes and environment. Capture dimensions, scale, theme and locale where visual evidence matters.
- Step trace with expected and actual values, target resolution, event/frame cursors, actions, wait durations, outcome and cleanup. Include explicit passed, failed, blocked, skipped, cancelled and unverified outcomes.
- On failure, bounded relevant component subtree, app-only screenshot if available, before/after state, recent relevant events, routing, levels, drop/underrun deltas and a reproducible local command. Capture evidence before teardown. Preserve the original failure if cleanup also fails.
- Define where to store artifacts, retention limits and how to compare two runs. Keep generated media, bulky traces and local data out of git. Check in concise, reviewed scenarios and purpose-built test fixtures or fixture generators.

### Automated documentation

Derive a short **How to give the band more room without changing your headphones** guide from the passing mixer scenario. Use actual visible labels, observed states, supported shortcuts, prerequisites, exact routing assumptions and recovery instructions. Describe what a simulated run can establish. It cannot show that the model responded musically.

Capture only the relevant Studio window or component in a consistent layout. Mark staged screenshots, distinguish them from actual run evidence and never use the existing canned screenshot path to claim that a previous action succeeded. Regenerate after UI changes and flag missing or renamed controls. Keep narrative generation optional. A deterministic checklist and screenshots should be useful on their own.

### Future development workflow

Use **tempo-synchronized pad tremolo** as a future design check. Imagine a coding agent implementing it, discovering the new controls, enabling tremolo on the model’s Pad send, changing the BPM, independently measuring modulation on known PCM, verifying bypass and room isolation, checking the UI, and saving the scenario and user-guide steps. At 120 BPM an eighth-note pulse is 4 Hz. Define the subdivision explicitly. Match analysis to the signal and make sure the fixture itself has no competing pulse.

This is a future feature example. Do not implement tremolo as a dependency of Drive. Once coverage is useful, propose how feature work and bug fixes can add applicable Drive scenarios alongside unit tests. Changes to repository operating instructions are a separate decision.

## 7. Musical research after the foundation works

Daniel wants to explore the behavior already inside MRT3. Real Loop recordings are enjoyable but can repeatedly suggest the same pocket. ChordPulse revealed how much changing accompaniment can affect the jam, and abrupt style switches felt jarring. Groove Lab gives control over sustained harmony, percussion, feel, density, gradual morphs and very slow tempo changes. Studio Mixer can vary the influence on the model while protecting the listening mix. Prompt selection, prompt interpolation, input guidance and coherence are additional independent variables.

**Suggest and release** is the motivating future experiment.

1. Establish a stable pocket for eight bars with a fixed harmonic anchor.
2. Introduce a contrasting rhythmic idea for two bars. Compare no guide, straight hats and delayed offbeats with equal hit counts and matched level. Keep the pad steady.
3. Remove the rhythmic guide. Listen to the next eight bars. Does anything persist in the drums, bass or comping? Did time and harmony hold? Does a changed guitar phrase still matter?
4. Pair trials on identical pre-edit histories, bed, recorded guitar, model settings, prompt and seeds where supported. Include an unchanged control. Keep FM9 automation fixed. Repeat with a contrasting guitar phrase and a rest. Evaluate actual dynamics and blind level-matched copies separately.

A useful future recorder would capture aligned guitar, pad, kit, loops, model sum and generated band where actually available. The generated band is downstream of Studio. Verify a separate recording path before promising that result. Keep it out of the send to prevent feedback. Record actual dispatch and capture times, output alignment, clip indicators and dropped frames. Preserve sample parity for aligned stems and 48 kHz stereo data. Keep private DI recordings local and opt-in.

Start with one-variable comparisons. Later run randomized parameter sweeps across guide gain, rhythm, FX, prompt glide and coherence. Log concrete settings and the actual treatment received. The earlier +6 dB guitar-over-guide candidate means a measured RMS difference on isolated signals. Raising the guide trim by 6 dB moves the ratio the other way. Hold combined level under control and check peaks. Separate a changed groove from a louder version of the same groove. Retain null results. A working DSP control establishes an input change, and musical influence needs independent listening evidence.

Potential later directions include slow tempo walks, beat-aware effects, mixer scenes, pedal gestures, pocket recall and responses to motifs, register, density, sustained notes and rests. Leave a way for an external planner to submit a bounded request to Studio’s clock. Avoid an LLM in the sample, MIDI timing or beat-critical loop. The renderer and clock remain responsible for precise execution.

For more history, the companion files are `/Users/farles/git/mrt3-goose/RESEARCH_LOG.md` (especially sections 08, 11, 12 and the `guide-mix` anchor) and `clients/java/guide-lab/ROUTING.md`. The older `HANDOFF_MAC_MIXER.md` describes a superseded standalone direction. Use these for background only.

## 8. Planning deliverable and proposed sequence

Fable should return a **plan that a fresh implementation agent can execute**. Preserve a small first slice. A detailed destination helps us make good boundaries today without building every future feature now.

| Phase | Outcome | Exit evidence |
| --- | --- | --- |
| 0 · Reconcile and isolate | Post-Carbon inventory, launch modes, fixture ownership, thread map, data paths and test boundaries | Reproducible baseline and explicit list of unverified assumptions |
| 1 · Drive the mixer in process | Stable IDs, scoped inspection, a standard control, a hold control, state reads, deterministic clock, minimal runner and failure diagnostics | One real UI-to-PCM scenario passes, a disconnected action fails, repeat runs are independent, no hardware required |
| 2 · Attach via MCP | Optional endpoint, client discovery, capability enforcement, lifecycle and cancellation | A real client can inspect and run the same scenario against the intended isolated instance. Disabled mode adds no listener. |
| 3 · Repeatable Studio checklists | Versioned scenarios, CLI/JUnit entry, waits, replayable failure artifacts, second tab and actual-workflow coverage | Reproduce a routing or transport regression and catch it without a model. Include a bounded freeplay example. |
| 4 · Recording and guides | Manual interaction recording, edited replay, screenshots, verified documentation | Reproduce a recorded workflow on a fresh instance and regenerate a short guide |
| 5 · Research and selective live operation | Musical scheduling, matched trials, aligned evidence and carefully chosen live capabilities | Isolated trial manifest, paired controls, safe interruption, clearly marked hardware and listening verification |

A minimal runner belongs in the first slice so MCP cannot become the only way to execute tests. Present earlier or later alternatives if they materially simplify delivery. Distinguish acceptance criteria for each phase from future aspirations.

### Cross-cutting regression cases to prioritize

| Failure or transition | What should prove correct behavior |
| --- | --- |
| Two Stop buttons, a relabeled button or a recreated panel | Correct scoped target or actionable ambiguity/stale error. No accidental action on another tab. |
| Loading, disabled control, spinner validation or modal dialog | Real UI constraints observed, bounded waits and useful state at timeout |
| Old event arrives after dispatch or action never reaches the mixer | No false success. Detect stale evidence and the deliberately broken handler. |
| Client disconnects during a hold or a human takes over | Owned inputs released, unrelated state preserved and teardown bounded |
| Stop guide while Guitar plays | Model still receives Guitar and no stale guide returns |
| Direct → tap → direct, device already owned, monitor arming fails | Correct routing, no duplicate sends, no stranded guide, no unintended playback, continuous transport where expected |
| Filtering, tab switch or profile restore | Stable semantic identity, restore guard honored, no duplicate automation writes |
| Simulation attempts to arm real hardware or modify a user profile | Real action denied and production data unchanged, including generic UI and replay routes |
| High telemetry rate, slow client or cancelled long run | Bounded queues, responsive UI, no audio stalls caused by Drive, clear evidence on overflow |
| Visual regression, missing fixture or no display | Explicitly describe what was exercised. Do not report unperformed checks as passed. |

### What Daniel wants back from the planning session

1. **Executive recommendation.** State exactly what to build first, what to defer, the largest risks and where the current source changes the proposal.
2. **Verified inventory.** Identify post-Carbon commits and local modifications, current module boundaries, likely integration sites and any missing capabilities. Give file paths and symbols. Separate observed code, inferred behavior, proposed design and evidence still needed.
3. **Architecture.** Show a module dependency diagram and sequence diagrams for a UI action through audio verification, an asynchronous wait and a disconnect during a hold. Explain ownership, threading, permissions, diagnostics and cleanup.
4. **Contracts.** Show stable ID examples, operation schemas, action/result/error examples, compact tree and telemetry responses, and one complete deterministic scenario. Explain why these actions cannot silently bypass listeners or report false positives.
5. **MCP integration.** Recommend a transport and compatible SDK/client strategy with a fallback. Explain how Daniel would enable it, connect to an existing instance and launch an isolated one. List exact proposed flags and configuration separately from commands already supported.
6. **Delivery plan.** Break the first milestones into reviewable commits with file-level edits, tests, dependencies and rollback. Include high-level effort ranges and confidence. Separate development effort from live hardware time. Include the simplest credible option and the reasons to add more later.
7. **Verification.** Give exact single-line commands for eventual build, unit tests, isolated app launch, deterministic runner, real MCP smoke test and evidence inspection. Distinguish simulated audio, visible GUI, hardware and human listening. No build or live action is requested during this planning pass.
8. **Decisions.** End with the few questions that would genuinely change scope or architecture, each with a recommended default and tradeoffs. If there are none, say so. Do not ask Daniel to restate settled preferences.

**Success for the first implementation** means Daniel can hand an agent a mixer bug, see it reproduced through Studio’s real controls, review evidence that the repair changes audio correctly, and rerun the resulting scenario himself after the next build. The same foundation should then support broader exploration, musical experiments and user guides.
