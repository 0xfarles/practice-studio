# Studio Mixer: real-mode command queue findings

**For:** Carbon (owner of the Milestone 4 mixer work)
**From:** Studio Drive planning, January 1, 2027
**Status:** Documented only. No mixer code was changed. Studio Drive Phases 1–4 run in simulator mode and do not touch this path.
**Found at:** `f0180c4` on `main`. Line numbers below refer to that commit.

Two issues were found by reading the code while planning Studio Drive. Neither was reproduced in a running app. Both need to be resolved before any live Studio Drive mode (Phase 6 of `docs/STUDIO_DRIVE_PLAN.md`).

## 1. Two threads drain a single-consumer command queue

`MixEngine` uses a preallocated command queue that is written under a producer lock and read without one, so it is safe for exactly one consumer.

In real mode there are two consumers:

| Consumer | Thread | Call path |
|---|---|---|
| UI refresh | Swing EDT, every 33 ms and after most button clicks | `StudioMixerTabPanel.refreshTelemetryUi()` (`StudioMixerTabPanel.java:640`) → `engine.flushPendingCommands()` (`MixEngine.java:762`) → `drainPendingCommands()` (`:1028`) |
| Audio clock | `studio-mixer-offline-clock` daemon every 10 ms while disarmed (`OutputSessionController.java:281`), or the PortAudio callback while armed | `processInterleaved(...)` (`MixEngine.java:817`) → `drainPendingCommands()` (`:1028`) |

`drainPendingCommands()` reads a slot, applies it, clears its fields and advances the read index. With two threads doing this at once:

- The same command can be applied twice, or skipped, because both threads read the same read index before either advances it.
- One thread can clear a slot's `bufferRef`, `ringRef` or `processorRef` while the other is inside `applyCommandSlot` for that slot, so a source change can be applied with a null reference.
- `applyCommandSlot` mutates real-time bus state (playheads, smoothers, the Give Me Space envelope) from the EDT while the audio thread is rendering with it.
- `publishTelemetry()` also runs on both threads.

**Why it has not shown up in tests.** In fake mode (`enableLiveTimers = false`) there is no clock thread and no UI timer, so the EDT is the only consumer. The engine tests use `renderOffline` on one thread.

**What it would look like.** Intermittent and timing-dependent: a source load or Give Me Space press that occasionally does not take, a bus that stays silent after "Sim Ensemble", or a click when a trim moves.

## 2. Commands are dropped silently when the queue is full

`PreallocatedCommandQueue.push` (`MixEngine.java:121`) returns `false` when all 1024 slots are in use. Every engine setter (`setSource`, `play`, `setBusMuted`, `setGiveMeSpaceHeld`, and the rest, `MixEngine.java:372–755`) ignores the return value.

In practice the queue only fills if nothing is draining, for example if a clock thread has stopped. When that happens the UI shows the new state, because panel flags and labels are set locally, and the engine never receives the command.

## Suggested directions

These are options for you to weigh. I have not tried any of them.

1. **One consumer.** Let the UI read `latestTelemetry()` only, and never call `flushPendingCommands()` while any clock is running. Keep the flush for the case where no clock exists (fake mode, tests), or give fake mode its own explicit tick.
2. **Surface drops.** Count failed pushes, publish the count in `MixerTelemetrySnapshot`, and show it. A dropped command should be visible, not silent.
3. **Test.** A two-thread stress test around drain: one thread calling `processInterleaved` in a loop, another calling `flushPendingCommands`, a producer pushing numbered commands, and an assertion that each command is applied exactly once.

## Relevance to Studio Drive

- In simulator mode Drive is the only thing that advances the engine, and it does so on the EDT, so there is a single consumer.
- Drive will never call `flushPendingCommands()` or any render method on an engine that has a running clock. In any future live mode it reads `latestTelemetry()` only.
- Issue 2 is the real-world version of the fault Drive's honesty test simulates: the UI reports a hold while the engine does nothing. Drive's scenarios catch that by checking engine telemetry and rendered PCM, not the label.
