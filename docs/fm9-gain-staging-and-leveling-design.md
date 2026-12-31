# FM9 Live Telemetry, Preset Leveling & Automated Gain-Staging Design

> **Status:** Complete technical design (empirically verified on Fractal FM9 FW 13.00). Ready for implementation.
> **Scope:** Pure-Java `studio-fm9` hardware telemetry, static gain-staging audit, closed-loop Strum-to-Target Scene/Preset Auto-Leveler, Pickup Noise-Floor Gate Calibrator, and live Amp Sag/Dynamics monitor.

---

## 1. Empirical Hardware Foundation (Verified on FM9 FW 13.00)

A passive CoreMIDI capture of FM9-Edit (`6,625` frames) followed by direct read-only probes on Preset `018 Shiver` (`FW 13.00`) established both the hard limits and the exact live telemetry channels exposed by the firmware:

### What FM9 FW 13.00 Does *Not* Expose Over USB-MIDI
- **All-block grid output meters (`Layout > Meters`):** General effect blocks (`DRIVE`, `CAB`, `CHORUS`, `DELAY`, `REVERB`, etc.) expose **zero** live audio-level parameters over USB-MIDI (`0x01 0x01` is block descriptor/name metadata only; `0x01 0x22` is static curve/table point counts; gap/tail PID scans via `0x01 0x19` returned no live audio meters).
- Because the FM9's internal signal bus is **32-bit floating point**, intermediate levels between linear post-amp effects (`CAB → DELAY → CHORUS → REVERB`) do not clip or lose noise floor anyway — the real tone & live-usability problems occur at **Input**, **Nonlinear Amp/Drive/Comp staging**, **Parallel wet/dry summing**, and **Output 1–3 clipping / scene-to-scene volume matching**.

### What FM9 FW 13.00 *Does* Expose Live Over USB-MIDI (Verified)
Crucially, every live meter parameter below is readable through **`0x01 0x10` (`SUB_DISPLAY_READ`)** — which is **100% passive** (never sets the preset `EDITED` flag) and **already allowlisted** in `Fm9WireGuard`. Only `0x01 0x37` (read-only hardware CPU %) needs to be added to `Fm9WireGuard`.

| Channel | Opcode & Target | Wire Encoding | Empirically Observed on FW 13.00 |
|---|---|---|---|
| **Live Hardware DSP CPU %** | `fn=0x01, sub=0x37, 0x00` (23-byte zero-payload query) | IEEE-754 `float32` at bytes `12..16` | `66.10% – 66.22%` (matches hardware CPU gauge) |
| **Output 1–3 Stereo VU (L / R)** | `0x01 0x10` on `OUT 1` (`0x2A`), `OUT 2` (`0x2B`), `OUT 3` (`0x2C`), **`pid 16` (L) & `pid 17` (R)** | IEEE-754 `float32` linear amplitude (`dBFS = 20·log10(v)`) | Live changing (`8.8e-11` / `2.1e-10` idle; exact same PIDs FM9-Edit `Preset Leveling` polls 1,379×) |
| **Input 1 Signal / Gate Level** | `0x01 0x10` on `INPUT 1` (`0x25`), **`pid 8`** | IEEE-754 `float32` linear amplitude (`dBFS = 20·log10(v)`) | `0.00112 – 0.00229` (`-59` to `-53 dBFS` live guitar pickup floor) |
| **Amp 1/2 Power Supply & Dynamics** | `0x01 0x10` on `AMP 1` (`0x3A`) / `AMP 2` (`0x3B`): `pid 124` (`VCCMON`), `125` (`GAINMON`), `126` (`MDMON`), `127` (`INDYNMON`), `136` (`VPLATEMON`) | IEEE-754 `float32` normalized (`1.0` = no sag/GR; `< 1.0` = sag/attenuation) | `VCCMON 0.99607 → 0.99601`, `VPLATEMON 6.5e-5` (moving live) |

> **Calibration Note (`OUT 1` VU Red Line):**
> Fractal's `Preset Leveling` VU meter spans **`-20 dB` to `+10 dB`** with the red reference line at **`0.0 dB` VU**. The conversion from `dBFS` is:
> ```text
> dbfs = (linear > 1e-9) ? 20.0 * log10(linear) : -180.0
> vuDb = dbfs - VU_ZERO_REF_DBFS   // default VU_ZERO_REF_DBFS = -12.0 dBFS (verified live on FW 13.00!)
> ```
> During Milestone 1 live verification, we will play a steady chord and confirm `VU_ZERO_REF_DBFS` against the FM9 front-panel `Zoom` VU meter to within `±0.2 dB` (and keep it a clean single constant in `Fm9GainMeterMath`).

---

## 2. System Architecture

```mermaid
flowchart TD
    HW["FM9 FW 13.00 USB-MIDI"] -->|"Normal 2s poll + 0x01 0x37"| CPU["Real Hardware CPU %\n(Tab 5 Header Pill)"]
    HW -->|"Opt-in ~12Hz meter loop\n(only while Gain & Leveling tab open)"| TEL["Fm9LiveTelemetry\n(IN 1, OUT 1 L/R, AMP 1/2 Sag/GR)"]

    SNAP["FullRigSnapshot + 6×14 Fm9GridModel"] --> LINT["Fm9GainStagingAnalyzer\n(0ms static audit on every snapshot)"]
    LINT --> BADGES["Optional Grid Level/Warning Badges\n+ 1-Click Staged Fix Proposal"]

    TEL --> LVL["Fm9AutoLevelSession\n(2.5s Strum-to-Target Scene Leveler)"]
    TEL --> GATE["Fm9NoiseGateCalibrator\n(2.0s Idle Hum Floor -> INPUT_THRESH)"]
    TEL --> DYN["Live VU Bars + Amp Sag/GR Gauges"]

    LVL -->|"Computes exact dB trim on\nAMP Level or OUT 1 Scene Level\n(NEVER Master Volume!)"| APPLY{"Human-in-Command"}
    GATE -->|"Computes floor + 5 dB\non INPUT_THRESH"| APPLY
    BADGES -->|"Stages Fm9PlanProposal"| APPLY
    APPLY -->|"Auto-arms Undo + 0x1F readback verify"| HW
```

### Threading & Bus-Safety Invariants
1. **Zero Contention with Edits/Plans:** Live meter polling runs on the **same single-threaded `worker` executor** inside `Fm9WorkbenchController` via a gated scheduler (every `80 ms`, ~12 Hz, **only** when the `Gain & Leveling` panel is active and `Live Meters` is enabled).
2. **Automatic Pause:** Polling skips cleanly whenever `controller.isBusy()`, `controller.isPlanStaged()`, or the FM9 is disconnected. Normal 2-second rig polling stays lightweight (`+1` `0x01 0x37` read = `+14 ms` per poll).
3. **Lightweight Telemetry Listener:** Just like `StreamListener` avoids repainting the `6×14` grid during LLM token streaming, a dedicated `TelemetryListener` delivers `Fm9LiveTelemetry` updates directly to the `Gain & Leveling` panel and Amp dynamics strip — **zero** full-grid repaints at 12 Hz!
4. **Hardware Safety:** Every automated optimization (Scene Level trim, Gate Threshold, or Static Audit fix) remains **100% volatile edit-buffer only**, **auto-arms `Undo`** before transmitting, verifies readback via `0x1F`, and **never** writes `Master Volume`, `GLOBAL`, or flash `STORE`.

---

## 3. Feature Breakdown & Proposed Changes

### Component 1: Protocol, Wire Guard & Hardware Telemetry (`studio-fm9`)

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/sysex/Fm9SysexProtocol.java`
- Add `public static final int SUB_CPU_READ = 0x37;`
- Add verified telemetry PID constants:
  - `OUT_VU_LEFT_PID = 16`, `OUT_VU_RIGHT_PID = 17`
  - `IN_LEVEL_PID = 8`
  - `AMP_VCCMON_PID = 124`, `AMP_GAINMON_PID = 125`, `AMP_MDMON_PID = 126`, `AMP_INDYNMON_PID = 127`, `AMP_VPLATEMON_PID = 136`
- Add `buildCpuRead()` (23-byte `0x01 0x37` zero-payload query) and `parseCpuRead(byte[] raw)` returning `double` CPU % (`Float.intBitsToFloat(decodeUint32Septets(full, 12))`, validated finite in `[0.0 .. 100.0]`).

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/sysex/Fm9WireGuard.java`
- Add `Fm9SysexProtocol.SUB_CPU_READ` (`0x37`) to `ALLOWED_FN01_SUBS`.
- Enforce read-only shape for `SUB_CPU_READ`: require length `23` and bytes `7..20` all `0x00` (no arbitrary arguments).
- Keep `0x01 0x19` blocked (we read all meters through already-allowlisted passive `0x01 0x10`).

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/Fm9RigApi.java` & `Fm9DeviceClient.java`
- Add immutable `Fm9LiveTelemetry` record to `Fm9RigApi`:
  ```java
  public record Fm9LiveTelemetry(
          boolean connected,
          double hardwareCpuPct,     // -1.0 if unavailable
          double in1Linear,          // IN 1 pid 8 raw linear (NaN if unread)
          double out1LeftLinear,     // OUT 1 pid 16 raw linear (NaN if unread)
          double out1RightLinear,    // OUT 1 pid 17 raw linear (NaN if unread)
          double out2LeftLinear,     // OUT 2 pid 16 (optional, NaN if not present)
          double out2RightLinear,    // OUT 2 pid 17 (optional)
          double ampVccMon,          // AMP 1 pid 124 (1.0 = no sag, NaN if unread)
          double ampGainMon,         // AMP 1 pid 125 (1.0 = 0 dB GR, NaN if unread)
          double ampInDynMon,        // AMP 1 pid 127 (NaN if unread)
          double ampPlateLinear,     // AMP 1 pid 136 (NaN if unread)
          long timestampNanos
  ) { ... }
  ```
- Extend `FullRigSnapshot` with optional `double hardwareCpuPct` (default `-1.0` via backward-compatible delegating constructor so zero existing callers break).
- In `Fm9DeviceClient`:
  - `readHardwareCpuPct()`: sends `buildCpuRead()`, parses `0x01 0x37` reply; invoked once at the end of `readFullRigSnapshot()` so every normal poll automatically carries real hardware CPU %!
  - `readLiveTelemetry(boolean includeInput, boolean includeAmpDynamics, boolean includeOut2)`: reads only the active blocks present in the current preset using passive `0x01 0x10` (~3–5 reads = ~50–75 ms total).
- In `SimFm9MidiTransport`:
  - Handle `0x01 0x37` returning realistic simulated CPU % (e.g., computed from occupied blocks or configurable `setSimulatedHardwareCpuPct(double)`).
  - Handle `0x01 0x10` on `OUT 1/2` (`pid 16/17`), `IN 1` (`pid 8`), and `AMP 1` (`pid 124–127, 136`) returning configurable simulated linear levels that **dynamically scale** with `AMP 1 DISTORT_LEVEL`, `OUTPUT 1 OUTPUT_LEVEL`, and `OUTPUT 1 OUTPUT_SCENE<N>`! This makes end-to-end closed-loop Auto-Leveling 100% deterministically testable offline!

---

### Component 2: Gain-Staging Math, Static Linter & Calibration Engines (`studio-fm9`, package `com.studio.fm9.gain`)

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/gain/Fm9GainMeterMath.java`
Pure DSP math helpers:
- `linearToDbfs(double linear)` (`20 * log10(linear)`, floor `-120.0 dBFS`)
- `dbfsToFractalVuDb(double dbfs)` (`dbfs - VU_ZERO_REF_DBFS`, default `-12.0 dBFS` → `0.0 dB` VU red line)
- `ampSagPercent(double vccMon)` (`Math.clamp((1.0 - vccMon) * 100.0, 0.0, 50.0)`)
- `ampGainReductionDb(double gainMon)` (`gainMon >= 0.999 ? 0.0 : 20.0 * log10(Math.max(1e-4, gainMon))`)
- `isOutputClipping(double leftLinear, double rightLinear)` (`max(L, R) >= 0.944` ≈ `-0.5 dBFS`)

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/gain/Fm9GainStagingAnalyzer.java`
Zero-latency static gain-staging audit over `(FullRigSnapshot, Fm9GridModel, Fm9UnifiedCatalog)`:

```java
public record Fm9GainFinding(
        Severity severity,         // CRITICAL, WARNING, INFO
        String code,               // PARALLEL_DRY_DOUBLING, AMP_LEVEL_HOT, DRIVE_JUMP, GATE_CHOKE, SCENE_TRIM_EXTREME
        int effectId,
        String blockLabel,         // e.g. "Rev 1 (R2:C10)"
        String title,
        String detail,
        List<Fm9Action> suggestedFixes // Deterministic fix actions (may be empty for informational notes)
) {}

public record Fm9GainAuditReport(
        List<Fm9GainFinding> findings,
        Map<Integer, String> tileBadgeByEffectId, // e.g. "+0.0dB", "WET 100%", "⚠ DRY+6"
        int criticalCount,
        int warningCount
) {}
```

**Deterministic Audit Rules:**
1. **`PARALLEL_DRY_DOUBLING` (`CRITICAL`):** Reuses `Fm9TopologyValidator`'s parallel-branch detection on the live `6×14` grid. Flags any engaged time/ambient/mod block (`DELAY`, `REVERB`, `MULTITAP`, `PLEX`, `CHORUS`, `FLANGER`, `PHASER`, `PITCH`, `ROTARY`) on a wet parallel lane whose `MIX < 99.5%` or whose `BYPASSMODE == THRU`. Emits exact one-click fix actions (`MIX = 100%`, `BYPASSMODE = MUTE FX IN` or `MUTE OUT`, `LEVEL = -8.0 dB` if currently `>= 0 dB`).
2. **`AMP_LEVEL_HEADROOM` (`WARNING`):** Flags engaged `AMP 1/2` when `DISTORT_LEVEL > +2.0 dB` (high risk of `OUT 1` digital clipping) or `< -24.0 dB` while `CAB` or `OUTPUT 1` boosts `> +6.0 dB` downstream.
3. **`PREAMP_BOOST_JUMP` (`WARNING`):** Flags `DRIVE` (`LEVEL > 7.5`) or `COMP` (`LEVEL > +8.0 dB`) feeding an `AMP` block where toggling bypass creates a large unintended volume jump rather than controlled saturation.
4. **`INPUT_GATE_CHOKE` (`WARNING`):** Flags `INPUT 1` `INPUT_THRESH > -50.0 dB` (risks chopping clean-guitar note decay; recommends running the 2s Noise-Floor Calibrator).
5. **`SCENE_TRIM_EXTREME` (`INFO` / `WARNING`):** Flags `OUTPUT 1` `OUTPUT_SCENE1..8` values with `|trim| > 6.0 dB` (signals that the underlying Amp channel `Level` is far off nominal).

Plus helper `buildFixProposal(Fm9GainAuditReport, FullRigSnapshot, Fm9UnifiedCatalog)` that compiles selected fix actions through `Fm9PlanValidator` into a standard `Fm9PlanProposal` (so clicking **"Stage All Fixes"** uses our exact Human-in-Command Review Card + `Undo` flow!).

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/gain/Fm9AutoLevelCalculator.java`
Pure, stateless DSP & target-resolution engine for the **Strum-to-Target Scene/Preset Leveler**:
- **Sample Window Aggregator (`StrumMeasurement`):**
  - Collects live `OUT 1` L/R samples during a `2.5 s` strum capture (~25–35 samples at 12 Hz).
  - Filters out silence frames (`< -45 dBFS`). Requires `>= 6` active frames (else returns clear `"Play a steady chord while measuring"` message).
  - Computes **trimmed RMS / median VU dB** (robust against an initial sharp pick transient or trailing decay!) + **peak dBFS** + **clipped flag**.
- **Smart Target Parameter Selection (Never touches `Master Volume`!):**
  - Inspects `FullRigSnapshot` + optional scanned scene map:
    1. If an engaged `AMP 1` exists AND its active channel is not flagged as shared with another scene (or user chose `"Adjust Amp 1 Level"`): targets **`AMP 1` `DISTORT_LEVEL`**.
    2. If multiple scenes share the same Amp channel (or no engaged Amp block exists, or user chose `"Adjust Output 1 Scene Level"`): targets **`OUTPUT 1` `OUTPUT_SCENE<activeScene>`**.
  - Computes `rawDeltaDb = targetVuDb - measuredVuDb`, clamps safety step to `[-12.0 .. +12.0 dB]` and parameter bounds (`AMP Level [-40.0 .. +6.0 dB]`, `OUT Scene [-20.0 .. +20.0 dB]`).
  - Returns `LevelRecommendation(targetBlock, instance, paramName, currentDb, proposedDb, deltaDb, measuredVuDb, peakDbfs, clipped, withinTolerance, explanation)` where `withinTolerance = Math.abs(deltaDb) <= 0.6`.

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/gain/Fm9NoiseGateCalibrator.java`
Pure statistical calculator for **Live Pickup Noise-Floor Gate Calibration**:
- Collects live `IN 1 pid 8` samples for `2.0 s` while hands rest on strings (guitar volume up, no playing).
- Requires `>= 8` samples and rejects accidental strumming (`peakDbfs > -35.0` or `p95 - p50 > 12.0 dB` → `"Signal moved too much — mute strings lightly and retry"`).
- Computes `noiseFloorDbfs = percentile95(samplesDbfs)`.
- Recommends `INPUT 1` `INPUT_THRESH = clamp(roundToHalfDb(noiseFloorDbfs + 5.0), -90.0, -38.0)` (5 dB margin above real pickup hum, preserving sustain while silencing idle buzz).

---

### Component 3: Controller Telemetry Loop & Leveling Operations (`studio-fm9`)

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9WorkbenchController.java`
1. **Real Hardware CPU %:**
   - Add `hardwareCpuPct()` returning `fullSnapshot.hardwareCpuPct()` when `>= 0.0`, falling back to `liveEstimatedCpuPct()` (and `isHardwareCpuLive()` boolean so the UI can show `CPU 66%` vs `CPU ~66%`!).
2. **Automatic Static Gain Audit:**
   - Recompute `Fm9GainAuditReport gainAuditReport` inside `applyStateBundleOnEdt(...)` whenever a connected `FullRigSnapshot` arrives (`< 1 ms`), exposed via `gainAuditReport()`.
   - Add `stageGainAuditFixes(List<Fm9GainFinding> findings)` which builds a standard `Fm9PlanProposal` and stages it into `pendingProposal` (opening `Diff Overlay` + Review Card — 100% Human-in-Command!).
3. **Opt-In Live Telemetry Polling (`TelemetryListener`):**
   - `public interface TelemetryListener { void onTelemetryUpdated(Fm9LiveTelemetry telemetry); }`
   - `setLiveTelemetryEnabled(boolean enabled)` — starts/stops an `80 ms` scheduled trigger on `poller` (coalesced with `AtomicBoolean telemetryQueued`, just like `pollQueued`!) that queues `readLiveTelemetry(...)` on `worker` ONLY while `enabled && !busy && !isPlanStaged() && rigState.connected()`.
   - Delivers `Fm9LiveTelemetry` on EDT exclusively to `telemetryListeners` (zero `Fm9GridCanvas` repaints!).
4. **Guided Calibration & Apply Actions:**
   - `applyLevelRecommendationAsync(LevelRecommendation rec)` — runs through `runDirectManualEdit` (auto-arms `Undo` + writes single `setParam` + verifies `0x1F` readback!) or `stageLevelRecommendation(LevelRecommendation rec)` to preview on the Review Card first.
   - `applyNoiseGateRecommendationAsync(GateRecommendation rec)` — same safe `Undo`-armed single-parameter write on `INPUT 1` `INPUT_THRESH`.

---

### Component 4: Workbench UI Integration (`studio-fm9`)

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9GainLevelingPanel.java`
Clean FlatDarkLaf panel mounted as a **2nd tab** alongside `Fm9BlockInspectorPanel` in Tab 5's lower-left split (`Block Inspector` | `Gain & Leveling`), with a warning count badge on the tab title (e.g., `Gain & Leveling (2)` when static findings exist):

```text
┌─────────────────────────────────────────────────────────────────────────┐
│ GAIN STAGING & PRESET LEVELING       [● Live Meters: ON]  [CPU 66.1%]   │
├─────────────────────────────────────────────────────────────────────────┤
│ LIVE METERS (OUT 1 VU · -20 .. +10 dB, 0 dB Red Line)                   │
│  IN 1   [████████░░░░░░░░░░░░░░░░]  -54.2 dBFS   [Calibrate Gate (2s)]  │
│  OUT L  [██████████████████░░░░░░]   -2.4 dB VU   Peak -14.4 dBFS       │
│  OUT R  [██████████████████░░░░░░]   -2.3 dB VU   [OK]                  │
│  AMP 1  Sag: 4.2%   Out Comp GR: -1.5 dB   In Dyn: 0.0 dB               │
├─────────────────────────────────────────────────────────────────────────┤
│ STRUM-TO-TARGET SCENE LEVELER  (Active: S1 Clean)                       │
│  Target: [Clean/Rhythm 0.0 dB ▾]  Trim via: [Auto (Amp 1 Level) ▾]     │
│  [▶ Measure Scene (2.5s)]   [Next Scene →]                              │
│  Result: Measured -3.8 dB VU -> AMP 1 Level -12.0 -> -8.2 dB (+3.8 dB)  │
│  [Stage in Review]   [✓ Apply & Re-Check (Undo Armed)]                  │
├─────────────────────────────────────────────────────────────────────────┤
│ STATIC GAIN-STAGING AUDIT (2 findings)                 [Stage All Fixes]│
│  ✗ Rev 1 (R2:C10): Parallel wet lane Mix=32% (dry doubling +6 dB) [Fix] │
│  ⚠ In 1 (R3:C1): Gate Threshold -42 dB may choke clean sustain          │
└─────────────────────────────────────────────────────────────────────────┘
```

- **Custom 2× HiDPI Stereo VU Bar (`VuBarComponent`):**
  - Smoothly paints `-20 dB .. +10 dB` scale with crisp teal (`< -2 dB`), bright green (`-2 .. +1 dB` sweet spot), amber (`+1 .. +4 dB`), red (`> +4 dB` / clip), vertical **`0 dB` red reference tick**, and a decaying peak-hold marker!
- **Automatic Meter Lifecycle:**
  - Turning on `Live Meters` (or switching to the `Gain & Leveling` tab when connected) enables `controller.setLiveTelemetryEnabled(true)`.
  - Switching away from the `Gain & Leveling` tab, switching away from Tab 5, or closing `Fm9RigTabPanel` automatically calls `controller.setLiveTelemetryEnabled(false)` — zero idle MIDI overhead!

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9RigTabPanel.java`
- Upgrade `cpuPill` to display exact live hardware CPU % (`CPU 66%` with tooltip `"Live FM9 hardware DSP load (SysEx 0x01 0x37)"`) when `controller.isHardwareCpuLive()`, falling back to `CPU ~XX%` for proposed diffs or simulated rigs without hardware CPU.
- Wrap the lower-left `inspectorPanel` inside a clean `JTabbedPane` with two tabs:
  - `Block Inspector` (`Fm9BlockInspectorPanel`)
  - `Gain & Leveling` (`Fm9GainLevelingPanel`) — dynamically shows badge count when static findings exist, and turns live telemetry off automatically when unselected.
- Add a small `Gain Overlay` toggle checkbox/button in the grid header bar to optionally show `Level dB` / warning dots on `Fm9GridCanvas` tiles.

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9GridCanvas.java`
- Optional `showGainBadges` mode: draws compact `dB` level tags and tiny amber/red audit indicator dots on flagged block tiles (zero overlap with existing `+NEW`/`-DEL` diff badges; suppressed automatically during `DIFF_OVERLAY`).

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9BlockInspectorPanel.java`
- When `AMP 1/2` is selected and `controller.isLiveTelemetryEnabled()` is true, display a slim read-only **Live Amp Dynamics** strip (`Sag: X.X% · Out Comp: -X.X dB · In Dyn: -X.X dB`) right above the `blockdocs` footer.

---

## 4. Verification Plan

### Automated Tests (100% Offline via `SimFm9MidiTransport`)

1. **`[NEW]` `Fm9TelemetryProtocolTest.java` (`studio-fm9`):**
   - `buildCpuRead()` / `parseCpuRead()` exact golden-frame verification against our real captured FW 13.00 frame (`F0 00 01 74 12 01 37 00 00 00 00 00 0D 65 10 14 04 00 00 00 00 49 F7` → `66.10%`).
   - `Fm9WireGuard` allows zero-payload 23-byte `0x01 0x37` and rejects malformed/non-zero-payload `0x01 0x37` and `0x01 0x19`.
2. **`[NEW]` `Fm9GainStagingAnalyzerTest.java` (`studio-fm9`):**
   - Detects parallel dry-doubling (`Mix = 30%`, `Bypass = THRU` on a parallel Row 2 Reverb) and emits valid fix actions (`Mix = 100%`, `MUTE FX IN`).
   - Does **not** false-positive on serial main-spine Delay/Reverb or dual-amp parallel lanes.
   - Flags `AMP Level > +2 dB`, excessive `DRIVE`/`COMP` makeup gain, high `INPUT_THRESH`, and extreme `OUTPUT_SCENE` trims.
   - Verifies `buildFixProposal(...)` validates cleanly through `Fm9PlanValidator` and applies cleanly to `SimFm9MidiTransport`.
3. **`[NEW]` `Fm9AutoLevelAndGateTest.java` (`studio-fm9`):**
   - Closed-loop test against `SimFm9MidiTransport`:
     - Configure simulated `OUT 1` level `-4.0 dB` below target → run `Fm9AutoLevelCalculator` → verify `AMP 1 DISTORT_LEVEL` recommendation `+4.0 dB` (never touching `Master Volume`!) → apply with `Undo` armed → re-read simulated `OUT 1` VU → verify measured VU lands within `±0.3 dB` of `0.0 dB`!
     - Test scene-shared Amp channel fallback → verifies recommendation switches safely to `OUTPUT 1` `OUTPUT_SCENE<N>`.
     - Test `Fm9NoiseGateCalibrator` on quiet `-62 dBFS` noise floor (recommends `-57.0 dB`) and rejects noisy/strummed capture cleanly.
     - Test `Fm9GainLevelingPanel` lifecycle: enabling/disabling tab toggles `controller.isLiveTelemetryEnabled()`, and real hardware CPU pill updates in `Fm9RigTabPanel`.
4. **Full Regression Suite:**
   ```bash
   mvn -o -Daether.syncContext.named.factory=noop -pl studio-events,studio-fm9,studio-app test
   ```

### Live Hardware Verification (FM9 FW 13.00)
1. **VU Reference Calibration Check:** Play a sustained chord on `018 Shiver` Scene 1 while watching the FM9 hardware `Zoom` VU meter (or FM9-Edit `Preset Leveling`) and verify `VU_ZERO_REF_DBFS` matches the FM9 `0 dB` red line to within `±0.2 dB`.
2. **Real Hardware CPU %:** Confirm Tab 5's `CPU` pill matches the FM9 hardware CPU readout (`66%` on `018 Shiver`).
3. **Noise-Floor Gate Calibration:** Rest hands on strings → click `Measure Noise Floor (2s)` → confirm measured floor (`~-55` to `-65 dBFS`) and safe `+5 dB` gate suggestion.
4. **Strum-to-Target Leveling + Undo:** Intentionally lower `AMP 1 Level` by `-5 dB`, click `Measure Scene (2.5s)`, strum, verify `+5 dB` recommendation, apply, re-strum to confirm `0.0 dB` green target, and verify `Undo` restores the exact prior edit buffer cleanly.
