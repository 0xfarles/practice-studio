# How to give the band more room without changing your headphones

Use the Studio Mixer Give Me Space hold control to duck only the drums going to the live backing model by 12 dB while keeping the pad bus and your Room Monitor headphones bit-for-bit unchanged, then release to return smoothly to full level.

> **Verification scope:** Generated automatically from a passing **simulated** run (`mixer.give-me-space.drums-only-8a2f3f0f-ebae-4703-a1bc-2ad8d9b66f04`, mode=`sim`, surface=`offscreen`, clock=`drive`, audio=`simulated`, hardware=`none`). This run verifies UI controls, routing state, and mixer DSP behavior; it does **not** prove musical model response, live audio/MIDI hardware, or human listening outcomes.

## Prerequisites & Routing Assumptions

- Open the Studio Mixer tab with separate backing stems active (drums and pad on independent mixer buses).
- Route Model Send to the live backing model input and Room Monitor to your headphones or room speakers.
- Leave Give Me Space configured at the default -12.0 dB depth, 500 ms attack, and 1000 ms release (or adjust the sliders before pressing).

```mermaid
flowchart LR
  Drums["Drums Bus"] -->|"Model Send (Left) — ducked -12 dB on hold"| ModelSend["Model Send"]
  Pad["Pad Bus"] -->|"Model Send (Right) — untouched"| ModelSend
  Drums -->|"Room Monitor (Left) — bit-exact unchanged"| RoomMon["Room Monitor (Headphones)"]
  Pad -->|"Room Monitor (Right) — bit-exact unchanged"| RoomMon
```

## Step-by-Step Checklist

### 1. Open Studio Mixer and select Drums Only as the ducking target

Switch to the Studio Mixer tab (`mixer`) and set the Give Me Space target selector (`mixer.space.target`) to `DRUMS_ONLY`. Confirm the target bus set narrows strictly to `drums` while the hold control stays at rest.

| Control ID | Role | Observed Label / Value | Range / Options |
| --- | --- | --- | --- |
| `studio.tabs` | `tabs` | `mixer` | `performance`, `roulette`, `realloops`, `jamdeck`, `fm9rig`, `groove`, `mixer` |
| `mixer.space.target` | `combo` | `DRUMS_ONLY` | `DRUMS_ONLY`, `ALL_BACKING`, `PAD_ONLY` |
| `mixer.space.depth` | `slider` | `-12.0 dB` | -24.0 to 0.0 dB (step 0.1 dB) |
| `mixer.space.attack` | `slider` | `500.0 ms` | 50.0 to 2500.0 ms (step 1.0 ms) |
| `mixer.space.release` | `slider` | `1000.0 ms` | 100.0 to 4000.0 ms (step 1.0 ms) |
| `mixer.space.status` | `label` | "HOLD · GIVE ME SPACE" | — |
| `mixer.space.hold` | `hold` | enabled | — |

**Observed state after `ui-drums`:**

- `mixer.space.target` = `DRUMS_ONLY`
- `mixer.space.targetBuses` = `[drums]`
- `mixer.space.depthDb` = `-12.0`
- `mixer.space.held` = `false`
- `mixer.output.armed` = `false`
- `mixer.monitor.armed` = `false`

![Give Me Space strip configured for DRUMS_ONLY at rest before pressing hold.](assets/give-me-space/before-hold.png)

*Simulated component capture (`mixer.space`, after step `ui-drums`, 1394x86, run `mixer.give-me-space.drums-only-8a2f3f0f-ebae-4703-a1bc-2ad8d9b66f04`, sha256 `77cb0e8dac66`).*

### 2. Confirm active baseline signal before engaging Give Me Space

Verify audio is flowing on both Model Send channels and both Room Monitor channels before pressing hold so any gain change is measured against an audible reference.

### 3. Press and hold Give Me Space to duck drums on the Model Send

Press and hold `mixer.space.hold`. The status label switches immediately to `GIVING SPACE (HOLDING)` while the mixer smoothly ramps only the drums feed on Model Send down by `-12.0 dB` over `500 ms`, leaving the pad feed and both headphone monitor channels untouched.

| Control ID | Role | Observed Label / Value | Range / Options |
| --- | --- | --- | --- |
| `mixer.space.status` | `label` | "GIVING SPACE (HOLDING)" | — |
| `mixer.space.readout` | `label` | "-12.0 dB" | — |
| `mixer.space.hold` | `hold` | enabled | — |

**Observed state after `held-gain`:**

- `mixer.space.held` = `true`
- `mixer.space.currentOffsetDb` = `-12.0`
- `mixer.bus.drums.targetedBySpace` = `true`
- `mixer.bus.pad.targetedBySpace` = `false`

![Give Me Space strip while actively held on DRUMS_ONLY at -12.0 dB.](assets/give-me-space/during-hold.png)

*Simulated component capture (`mixer.space`, after step `held`, 1394x86, run `mixer.give-me-space.drums-only-8a2f3f0f-ebae-4703-a1bc-2ad8d9b66f04`, sha256 `907ba0b67a6f`).*

### 4. Release Give Me Space to restore full level smoothly

Release `mixer.space.hold`. The status label returns to `HOLD · GIVE ME SPACE` and the drums bus ramps cleanly back from `-12.0 dB` to `0.0 dB` over `1000 ms`, returning every Model Send and Room Monitor channel bit-for-bit to its original baseline.

| Control ID | Role | Observed Label / Value | Range / Options |
| --- | --- | --- | --- |
| `mixer.space.status` | `label` | "HOLD · GIVE ME SPACE" | — |
| `mixer.space.readout` | `label` | "0.0 dB" | — |
| `mixer.space.hold` | `hold` | enabled | — |

**Observed state after `back-to-baseline`:**

- `mixer.space.held` = `false`
- `mixer.space.currentOffsetDb` = `0.0`

![Give Me Space strip restored to rest (0.0 dB) after releasing hold.](assets/give-me-space/after-release.png)

*Simulated component capture (`mixer.space`, after step `recovered`, 1394x86, run `mixer.give-me-space.drums-only-8a2f3f0f-ebae-4703-a1bc-2ad8d9b66f04`, sha256 `77cb0e8dac66`).*

## Measured Audio Proof

| Step | Assertion | Target / Taps | Measured Result | Verdict |
| --- | --- | --- | --- | --- |
| `audible` | `assert.nonSilent` | `model.left`, `model.right`, `monitor.left`, `monitor.right` | model.left=-15.01 dB, model.right=-15.01 dB, monitor.left=-21.01 dB, monitor.right=-21.01 dB | PASS |
| `drums-ducked` | `assert.changeDb` | `model.left` | measured -12.0000 dB (expected -12.0 ± 0.05 dB) | PASS |
| `rest-intact` | `assert.unchanged` | `model.right`, `monitor.left`, `monitor.right` | all taps bitExact (0.0 dB delta) | PASS |
| `attack-intact` | `assert.unchanged` | `model.right`, `monitor.left`, `monitor.right` | all taps bitExact (0.0 dB delta) | PASS |
| `attack-gain` | `assert.gainRamp` | `model.left` | 0.0 → -12.0 dB over 24000 frames (maxAbsErr 1.63e-08) | PASS |
| `held-gain` | `assert.gainRamp` | `model.left` | -12.0 → -12.0 dB over 48000 frames (maxAbsErr 5.50e-09) | PASS |
| `release-intact` | `assert.unchanged` | `model.right`, `monitor.left`, `monitor.right` | all taps bitExact (0.0 dB delta) | PASS |
| `release-gain` | `assert.gainRamp` | `model.left` | -12.0 → 0.0 dB over 48000 frames (maxAbsErr 1.85e-08) | PASS |
| `tail-intact` | `assert.unchanged` | `model.left`, `model.right`, `monitor.left`, `monitor.right` | all taps bitExact (0.0 dB delta) | PASS |
| `back-to-baseline` | `assert.unchanged` | `model.left`, `model.right`, `monitor.left`, `monitor.right` | all taps bitExact (0.0 dB delta) | PASS |

## Shortcuts & Recovery

**Shortcuts:**

- Mouse: press and hold directly on the Give Me Space hold surface (`mixer.space.hold`), then release when ready.
- Keyboard: hold Spacebar while the Studio Mixer tab is focused to engage Give Me Space without moving the mouse.

**Recovery:**

- Release the hold button or Spacebar to ramp the ducked bus smoothly back to 0.0 dB over the configured release time (default 1000 ms).
- If you switch windows or lose focus while holding, the mixer automatically releases the hold so the backing model is never left ducked.
- If a bus sounds too quiet after release, check `mixer.space.status` (must return to `HOLD · GIVE ME SPACE`) and confirm the bus Mute/Solo buttons are unlit.

## Provenance & Regeneration

| Field | Value |
| --- | --- |
| Run ID | `mixer.give-me-space.drums-only-8a2f3f0f-ebae-4703-a1bc-2ad8d9b66f04` |
| Scenario | `mixer.give-me-space.drums-only` (`drive/scenarios/mixer-give-me-space-drums-only.json`) |
| Scenario SHA-256 | `11729f5be6814ccd810c8d674b374275f9a4cb37b9d03e8befbd8b2f33084ef4` |
| Fixtures | `mixer.separated-stems` (`70ab82183bda`) |
| Surface / Clock | `offscreen` / `drive` (48000 Hz, endFrame=336000) |
| Run Evidence Policy | `screenshotPolicy: omitted` (zero PNGs in `.drive/runs/`) |
| Guide Images | 3 opt-in component-scoped sim PNG(s) under `assets/give-me-space/` |
| Build Commit | `bb24913-dirty` |

Regenerate this guide from a fresh isolated simulation run:

```sh
./scripts/drive-guide.sh drive/guides/give-me-space.guide.json --out docs/guides/give-me-space.md --with-images
```
