# Architecture & Implementation Handoff — Pure-Java FM9 Engine (`studio-fm9` v2)

**Date:** 2026-12-30  
**Target Repository:** `/Users/farles/git/practice-studio` (module `studio-fm9`, Java 25)  
**Target Hardware:** Fractal Audio FM9 on **Firmware 13.00** over macOS USB CoreMIDI (`javax.sound.midi`)  
**Goal:** Replace and **completely remove** all `ToneCommand` code/references from `practice-studio` (`0` runtime dependency and `0` build-time dependency on `/Users/farles/git/ToneCommand`), renaming `ToneCommandBridge` → **`Fm9ToneService`** and implementing a **100% pure-Java, data-driven, subtype-aware FM9 SysEx & LLM Tone Engine** (`NativeFm9ToneEngine`) backed strictly by your own local `FM9-Edit.app` FW 13.00 binary + `effectDefinitions_12_13p0.cache` + `/Users/farles/git/javabot` `tabs/` & `blockdocs/fm9/*.xml`.

---

## 1. Current Baseline (Already Built & Passing `121/121` Tests)

In `/Users/farles/git/practice-studio`, Phase 1 of `studio-fm9` is **already wired, compiled, installed, and passing `121/121` Maven tests**:

- `studio-fm9/src/main/java/com/studio/fm9/`:
  - `Fm9Models.java` — Pure Java domain records (`Fm9RigState`, `Fm9BlockInfo`, `Fm9SceneInfo`, `Fm9Action`, `Fm9PlanProposal`, `Fm9ApplyReport`, `Fm9ChatReply`, `Fm9SnapshotStatus`, `ChatMessage`).
  - `ToneCommandBridge.java` — Clean seam interface consumed by the UI and tempo conductor (**rename to `Fm9ToneService.java`** during Milestone 3 cleanup).
  - `FakeToneCommandBridge.java` — Deterministic offline simulator (**rename to `FakeFm9ToneService.java`**).
  - `HttpToneCommandSidecar.java` — Temporary Python sidecar HTTP client (**DELETE completely in Milestone 3** along with `HttpToneCommandSidecarContractTest.java` and `toneCommandDir`/`toneCommandPort` in `StudioSettings.java` so `practice-studio` has **zero dependency on `ToneCommand`**).
  - `Fm9TempoSyncConductor.java` — Event-bus listener locking FM9 hardware tempo (`SysEx 0x14`, `[30..250]` BPM) to active Real Loops (including Beat-1 stretched swaps / Type-II Wander) and ChordPulse tracks without overwriting `Undo`.
  - `Fm9ToneDrawer.java` — Right-docked FlatDarkLaf drawer (`FM9 Tone` button / `⌘'`) with connection lamp, preset title, `♫ <BPM>` Sync BPM pill, Scene `1–8` bar, `Undo`, `A/B`, `Whole Rig`, `+ Track Key & BPM` context injection, and mandatory **`REVIEW PROPOSED FM9 CHANGES`** human confirmation gate (`✓ Confirm & Send` / `⌘Enter`).
- `studio-app` already depends on `com.javabot:javabot-core` (`LlmClientHandle`, `LlmInstance`, `RepairLoop`, `ChatMessage`, `EventStore`) — meaning Practice Studio **already manages the user's LLM provider, model, and API key in Java** (`Studio -> AI Provider, API Key & Model...`).

---

## 2. Why We Are Replacing the Python Sidecar (4 Verified Gaps in `ToneCommand`)

Auditing `/Users/farles/git/ToneCommand/server.py` proved four architectural ceilings:

1. **69-Parameter `INTEREST` Filter (`server.py:803–821`):** `/api/state` and `param_reference()` only read and expose **69 parameters across 14 blocks**. `MULTITAP`, `PLEX`, `PITCH`, `COMP`, `MULTICOMP`, `FILTER`, `MEGATAP`, `TENTAP`, `SYNTH`, `RESONATOR`, `FORMANT`, `ENHANCER`, and `VOLUME` have **0 parameters** visible to the planner. Even `DISTORT` (Amp) only exposes 8 knobs (omitting `Hi Cut`, `Input Trim`, `Bright`, `Fat`, `Sat`, `Sag`, `Input EQ`, `8-Band Output GEQ`).
2. **All Enums & Toggles Hard-Blocked (`server.py:4370` & `2408`):** `validate_action()` explicitly rejects every `enum` parameter (`"is a selector, not a continuous parameter"`), and `TYPE_PARAMS` only allows `set_type` on **3 blocks** (`DISTORT`, `FUZZ`, `REVERB`). You cannot set `MultiTap`/`Delay`/`Comp`/`Plex`/`Pitch` types, `LFO 1/2 Type` waveforms, `Tempo` subdivisions (`1/8 Dot`), or amp toggle switches.
3. **Zero Subtype Awareness (Silent "Verified" Ghost Writes):** `fm9_catalog.json` is a flat `(family, pid)` table. On `017 AC-20 Deluxe`, an AC-20 circuit has **`Hi Cut`** and **no negative-feedback `Presence` loop**, yet ToneCommand writes `DISTORT_PRESENCE` (`pid=15`), reads back the unused DSP float slot, and falsely reports `"✓ verified"` with zero audible effect.
4. **Coarse 2-Curve Taper Math & Zero Field Prose:** ToneCommand hardcodes 4 typecodes as `log10` and treats everything else as `linear`, with zero per-parameter functional or interaction documentation.

---

## 3. 100% First-Party Local Source Assets (Zero `ToneCommand` Build or Runtime Dependency)

Do **not** read any files from `/Users/farles/git/ToneCommand`, and do **not** resurrect mouse-robot GUI scraping or 400-class Java DTO codegen (`Fm9CodeGen`). All four source datasets live natively on this Mac across your installed `FM9-Edit.app` (`FW 13.00`) and `/Users/farles/git/javabot`:

| Asset | Exact Local Path | Verified Contents |
| --- | --- | --- |
| **A. FW 13.00 Binary Cache, Rosters & Tapers** | `/Users/farles/Library/Application Support/Fractal Audio/FM9-Edit/effectDefinitions_12_13p0.cache` + `/Users/farles/git/javabot/audio-lab/fm9probe/cachedump.py` + `corpus/cache/{KINDS.json, NAMES.json}` | `295,487` bytes, **`50` sections, `2,648` records, `0` parser anomalies**. Authoritative `pid`, `type` (`cont`/`enum`/`null`), `min`, `max`, `scale`, `step`, `kind` taper ID, **full wire-order enum `options` arrays**, subtype/amp/drive/cab/DynaCab name banks (`512` amps, `2,048` cabs, `87` drives, `66` DynaCabs), and section `id=60` (`NAM Player`). |
| **B. Installed `FM9-Edit.app` FW 13.00 Mach-O Symbol & `effectId` Tables** | `/Applications/FM9-Edit.app/Contents/MacOS/FM9-Edit` (Universal binary; ARM64 slice at fat offset `22,347,776`, size `21,745,200`) | **Verified 16-byte `<IIQ` descriptor table around ARM64 slice offset `20,858,352`:** `(uint32 pid, uint32 0, uint64 dyld_chained_ptr)` where `cstr_offset = qptr & 0x07FFFFFF`, separated per block by `pid == 0xFFFFFFFF` sentinels! Yields **all `2,103` true FW 13.00 `(block, exact_pid, symbolicName)` entries** (including brand-new FW 13.00 `DISTORT_NFBCOMP` `pid=146` and all `27` `NAMPLAYER_*` params!) + contiguous `ID_NULL..ID_SHUNT` **`effectId` `0..204` table** (`ID_INPUT1=37`, `ID_DISTORT1=58`, `ID_NAMPLAYER1=202`, `ID_SHUNT=204`) at file offset `~11,050,000`. |
| **C. Subtype Tab Vectors & Human UI Labels** | `/Users/farles/git/javabot/javabot-fractal/inventory/fm9/` (`tabs/vectors/*.json`, `tabs/records/*.json`, `*.json`) | **`18` per-subtype tab-vector maps** (`Amp` 336, `Reverb` 79, `Drive` 87, `MultiTap` 39, `Flanger` 31, `Delay` 29, `Chorus` 27, `Megatap` 22, `Compressor` 19, `Filter` 18, `Phaser` 17, `Pitch` 16, etc.) + **`111` tab definitions** + `38` block inventories supplying human UI control labels. |
| **D. Circuit & Interaction Prose XMLs** | `/Users/farles/git/javabot/javabot-fractal/blockdocs/fm9/*.xml` | **`118` XML files** containing **`894` `<parameter>` nodes** (`100%` with `<summary>`, `<technical>`, `<functional>`, and `<interdependencies>`) + **`782` documented enum `<value>` nodes**. |

### Measured FW 13.00 Active `pid` Join Rate (`A ↔ B`: `100.0%` True FW 13.00!)
Because Asset **B** comes directly from the installed **FW 13.00** `FM9-Edit` Mach-O binary (`2,103` descriptors across `48` prefixes, separated by `0xFFFFFFFF` block sentinels) rather than an older FW 11.x community dump, **virtually `100%` of all active FW 13.00 `pid`s across all 37 playable blocks (including `NAMPLAYER` `27/27`, `MULTITAP` `119/119`, `PLEX` `94/94`, `PITCH` `114/114`, `AMP1` `145/145`, `MIXER` `23/23`, `FILTER` `41/41`, `CHORUS` `31/31`) have exact firmware-matched `(pid, symbolicName)` bindings and cache laws!** Human display labels derive cleanly by joining Asset **C** (`inventory/fm9/` + `tabs/records/`) with humanization fallback on `symbolicName` (e.g. `MULTITAP_LFOTYPE1` → `"LFO 1 Type"`).

---

## 4. Architecture Decisions (Settled for Implementation)

### ADR-1: Self-Contained Compiled Catalog Resource (Zero Dependency on `ToneCommand` or `javabot-fractal`)
- **Decision:** Zero dependency on `/Users/farles/git/ToneCommand` (neither runtime nor build-time!) and do **NOT** add `com.javabot:javabot-fractal` as a Maven dependency of `studio-fm9`. Instead:
  1. Add `com.javabot:javabot-core` to `studio-fm9/pom.xml` (for `LlmClientHandle`, `LlmInstance`, `RepairLoop`, `ChatMessage`).
  2. Write a deterministic first-party offline compiler script `scripts/build_fm9_unified_catalog.py` in `practice-studio` that fuses Assets **A (`effectDefinitions_12_13p0.cache`) + B (`/Applications/FM9-Edit.app` ARM64 `<IIQ` descriptor table) + C (`javabot` `tabs/` & `inventory/`) + D (`javabot` `blockdocs/fm9/*.xml`)** into a single committed classpath resource:
     `studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_fw13_unified_catalog.json` (plus our own clean first-party `fm9_rig_cohesion_rules.md` covering gain-staging, scene level-matching, pre/post signal order, and delay subdivision math).
  3. At runtime, `Fm9UnifiedCatalog.loadDefault()` loads the classpath JSON in `< 40 ms` with **zero runtime dependency** on Python, `FM9-Edit.app`, `/Users/farles/git/javabot`, or `ToneCommand`.
  4. **Incremental `blockdocs` Workflow (Graceful Missing-Doc Fallback + 1-Second Rebuild):** Treat `blockdocs/*.xml` prose as **strictly additive enrichment**, never a hard requirement for controlling a parameter. Any `(block, pid)` without an XML entry still gets full control via its binary-mined `displayLabel`, cache `min..max` / `unit` / wire-order `options`, and subtype mask. Include `--report-doc-gaps` in `scripts/build_fm9_unified_catalog.py` so as the operator updates or adds XML docs over time (e.g., for `Amp`, `MultiTap`, `Plex`, `Pitch`, `Reverb`), re-running `scripts/build_fm9_unified_catalog.py` refreshes the compiled catalog in `< 2 seconds` and lists remaining undocumented tabs cleanly.

### ADR-2: 3-Tier Subtype-Conditioned Parameter Visibility & Re-Ranging
Every `(blockFamily, pid)` entry in `fm9_fw13_unified_catalog.json` carries its default FW 13.00 law + optional `activeSubtypes` bitset / `subtypeOverrides` (for shared-`pid` label or scale changes, e.g., Compressor Pedal-mode `Release Time ×10` note) + `doc` (`summary`, `functional`, `interdependencies`, `enumValueDocs`):
1. **Tier A — Tab-Vector Subtype Join (`18` multi-subtype blocks):** Join `tabs/vectors/<Block>.json` → `tabs/records/<DefId>.json` (and `inventory/fm9/<Block>.json` for `MultiTap`, `Pitch`, `Reverb`, `Megatap`) against `(blockFamily, displayLabel / normalizedFieldName)` and `blockdocs/fm9/<DefId>.xml`. Also ensure universal master/mix/level/bypass-mode `pid`s (the right-hand `Master Settings` column outside tab bodies) are always marked active on every subtype of that block.
2. **Tier B — Curated Amp Circuit Topologies & Plex Algorithm Profiles (`fm9_amp_topologies.json`):** Because `tabs/vectors/Amp.json` only scraped 2 tab defs, classify all `331+` `amp_models.json` entries into deterministic circuit topologies by model/real-amp lineage:
   - `CLASS_A_NO_NFB` (`AC-20 12AX7/EF86`, `Class-A 15W/30W TB`, `Matchbox D-30`, `Wrecker Liverpool/Rocket`): **Exposes `DISTORT_HICUT` (`Hi Cut`)**; **marks `DISTORT_PRESENCE` and `DISTORT_DEPTH` inactive** (preventing silent no-op writes!) and injects cathode-biased Class-A sag/chime interaction prose.
   - `VINTAGE_NON_MV` (`1959SLP`, `JTM45`, `5E3 Tweed Deluxe`, `5F1`, `5F8-A`, `Plexi 50W/100W` — including dual-drive `Input Drive` + `Overdrive`/Normal channel models): Injects non-master-volume rule (`Master` defaults to `10.0`; lowering `Master` defeats power-tube compression).
   - `FENDER_PASSIVE_TMB` (`Double Verb`, `Deluxe Verb`, `Vibro Verb`, `Princeton`, `Bassguy`): Passive pre-gain TMB interaction note (`Treble` dominates tonestack gain; `Mid`/`Bass` become subtle when `Treble` > 7), `Bright Switch` interaction with low `Input Drive`, `Depth` inactive where authentic circuit lacks NFB resonance.
   - `MESA_MARK_PRE_TMB_GEQ` (`USA IIC+`, `USA MK IV`, `USA JP-2C`, `USA Clean/Rhythm`): Pre-distortion TMB (`Bass` MUST stay `0.5–2.5` to prevent flub; `Treble` `7–8.5` feeds lead saturation) + **activates 5-band Mark Output Graphic EQ (`pid`s for `80/240/750/2200/6600 Hz` sliders + `EQ On/Off`)**!
   - `MODERN_HIGH_GAIN_MV` (`PVH 6160` / `5153`, `Friedman HBE/BE`, `Recto1/2`, `SLO100`, `FAS Modern`, `Diezel`, `Archon`): Active preamp `Input Drive` (+ `Input Trim` / `Boost`), post-distortion TMB, active `Master` (`2.5–4.5` tightens low end), active NFB `Presence` + `Depth`.
3. **Tier C — Full-Block Fallback:** Single-type blocks (`PEQ`, `CAB`, `INPUT`, `OUTPUT`, `ROTARY`, `LOOPER`, `MIXER`, `MUX`, `CROSSOVER`, `VOLPAN`) expose 100% of active `pid`s. Any unmapped subtype exposes all block `pid`s tagged `subtypeVisibility="unverified"`.

### ADR-3: Hardware-Verified FW 13.00 Pure-Java SysEx Protocol (`com.studio.fm9.sysex`)
Implement pure-Java CoreMIDI transport over `javax.sound.midi` (`Fm9MidiTransport` interface + `CoreMidiFm9Transport` + deterministic `SimFm9MidiTransport` for offline unit tests), honoring every Register A hardware law verified on FW `12.00` and `13.00`:

1. **Envelope & Checksum:**
   - Frame: `F0 00 01 74 12 <fn> <payload...> <checksum> F7` (`checksum = (0xF0 ^ b1 ^ ... ^ bn) & 0x7F`).
   - **Java `javax.sound.midi` quirk:** `SysexMessage.getData()` omits the leading `0xF0` byte on incoming messages — always re-prefix `0xF0` if `(data[0] & 0xFF) != 0xF0` before indexing or checksum validation (proven in `SysexFrames.fromTransport`).
   - **macOS CoreMIDI port matching:** Match `MidiDevice.Info` containing `"FM9"` (one `Transmitter` port for IN, one `Receiver` port for OUT). Re-enumerate cleanly every `2.5s` when disconnected so hot-plugging recovers automatically.
2. **Fast State & Bulk Read Path:**
   - Firmware query: `fn = 0x08` → 2 bytes `(major, minor)` → `"13.00"`.
   - Current preset: `fn = 0x0D, payload = 7F 7F` (non-selecting slot name query: `encode14(slot)` for `0..511`).
   - Current scene & all 8 scene names: `fn = 0x0C, payload = 7F`; `fn = 0x0E, payload = 0..7`.
   - Grid status dump: `fn = 0x13` → list of `(effectId, channel 0..3, channelsSupported 1..4, bypassed)`.
   - Routing grid layout: `fn = 0x01, sub = 0x2E, 0x00` → `4 × 14` grid cells (resolving `effectId mod 128` aliases against `status_dump()`!).
   - **Whole-block `bulk_read` (`fn = 0x1F` + `encode14(effectId)`):** Collect `0x74` (head: `effectId`, `itemCount`), `0x75` (body: 3-septet positional `uint16` `0..65534` values), `0x76` (end). Index active channel `c` via `stride = values.length / Math.max(1, channelsSupported)`, `wire16 = values[c * stride + pid]`. Reads all 145 `pid`s of an Amp block in ~40 ms!
   - **32 Modifier Slots Read:** Bulk-read modifier `effectId`s (~140 ms total) so any parameter controlled by Pedal 1 (`10`), Pedal 2 (`11`), LFO, or Envelope is flagged `modifierDriven` in state and validated before writing.
3. **CRITICAL Write & Verification Laws:**
   - **Continuous write (`cont`):** `fn = 0x01, sub = 0x52, 0x00` + `encode14(effectId)` + `encode14(pid)` + `encodeFloat32Septets(normalized_0_to_1)` + `00 00 00 00`. Compute `normalized` via exact cache taper law (`LINEAR` or `LOG` from `KINDS.json`).
   - **Discrete / Enum / Toggle / Type ordinal write (`enum` / `set_type` / `set_cab`):**
     - When **`ordinal > 0`**: send `fn = 0x01, sub = 0x09, 0x00` with `float32(ordinal)`.
     - **CRITICAL HARDWARE QUIRK — When `ordinal == 0`**: `sub = 0x09` with `0.0f` is the FM9's **zeroed GET query no-op** and will silently fail to change the parameter! For `ordinal == 0`, **MUST send `sub = 0x52, 0x00` with `0.0f` (`wire16 = 0`)**!
   - **Batched Same-Block Writes + Readback Verification:** Burst consecutive writes targeting the same `(effectId, channel)`, wait `250–350 ms` settle, run ONE `0x1F` `bulk_read(effectId)`, and verify every continuous target within `max(2 * quantum, 0.02)` and every enum/ordinal by exact integer equality (retrying any straggler once).
   - **Official Direct Commands:** `set_scene` (`0x0C`), `set_bypass` (`0x0A`), `set_channel` (`0x0B`), `set_tempo` (`0x14`, `[30..250]` BPM — fire-and-forget, **no readback frame**, treat clean transmit as `ok = true`).
   - **Lossless Raw-`wire16` Snapshots (`Undo` & `A/B`):** Before any plan apply (excluding single `set_tempo` and `set_scene` gestures!), snapshot the raw `int[]` `bulk_read` arrays + bypass/channel state of all grid blocks into memory (`undo`, `slotA`, `slotB`). Restore by writing exact `wire16` values (trying `0x52` `wire/65534f`, falling back to `0x09` `(float) wire` if integer readback differs — preserving cab ordinals like `cab 105` with zero float-rounding loss).
4. **Hard `Fm9WireGuard` Safety Refusals:**
   - Structurally refuse `fn = 0x01, sub = 0x26` (`STORE` to flash — volatile edit buffer only!), `fn = 0x19` (**user-cab read — disconnects FM9 USB-MIDI on FW 12/13 requiring a physical power cycle!**), and any write to `GLOBAL` (`effectId = 1`).

### ADR-4: 2-Tier Subtype-Scoped LLM Planner + `blockdocs` Injection + `RepairLoop`
Built directly on `com.javabot.ai.LlmClientHandle` + `LlmInstance` + `RepairLoop` (zero vendor lock-in; works automatically with whatever Gemini/Claude/OpenAI model is selected in Practice Studio):

1. **Unified Action Schema (Unlocking 100% of FM9 Controls):**
   - `set_param`: `{kind:"set_param", block:"AMP1", instance:1, param:"DISTORT_HICUT", value:4.2, reason:"..."}` (continuous knob/slider in display units).
   - `set_enum`: `{kind:"set_enum", block:"MULTITAP", instance:1, param:"MULTITAP_LFOTYPE1", option:"Triangle", reason:"..."}` (works on **every** enum, tempo subdivision `"1/8 Dot"`, LFO waveform, detector type, and 2-state toggle `"OFF"/"ON"` across all 36 blocks — validated case-insensitively against the FW 13.00 cache's wire-order `options` array and mapped deterministically to its exact wire `ordinal`!).
   - `set_type`: `{kind:"set_type", block:"MULTITAP", instance:1, type_name:"Diffusor", reason:"..."}` (works on **every** typed block — `Amp`, `Drive`, `Delay`, `MultiTap`, `Plex`, `Comp`, `Pitch`, `Chorus`, `Flanger`, `Phaser`, `Filter`, `Wah`, `Tremolo`, `Reverb`, `GEQ` — resolving via cache `pid` + gear rosters!).
   - `set_cab`: `{kind:"set_cab", block:"CAB", instance:1, bank:0, value:42, slot:1, reason:"..."}` (supports all 4 cab slots in `CAB`, factory banks `0/1/3`).
   - `set_bypass`, `set_channel` (`A`–`D`), `set_scene` (`1`–`8`), `set_tempo` (`30`–`250`), `add_block` (safe shunt placement `pre`/`post`/`any`).
2. **Tier 1 — Automatic Active-Rig & Subtype Prompt (~4–8 KB per turn):**
   - Read live grid blocks + active channel `bulk_read` for **every** block on the grid (10–14 blocks × ~40 ms = ~0.4 s, cached for `2.5s` or invalidated on change).
   - Format **only the blocks present on the grid**, and for each block's active subtype:
     - Active subtype name + real-world gear description (e.g. `AC-20 12AX7 Treble = Morgan AC20 Deluxe, 12AX7 preamp, Treble switch [CLASS_A_NO_NFB]`).
     - Every active continuous & enum parameter on that subtype with its **live decoded value**, **range/units or valid enum options**, and condensed **`<functional>` + `<interdependencies>` notes from `blockdocs/fm9/*.xml`**.
     - Active Practice Studio musical context (`Track`, `Key + Mode`, `Live BPM` + precomputed quarter `60000/bpm` ms & dotted-eighth `45000/bpm` ms, `Chords`).
     - Macro rig-cohesion & gain-staging laws (`fm9_tone_rules.md`).
3. **Tier 2 — Deterministic On-Demand Schema Expansion (Zero Prompt Bloat for Off-Grid / New Subtypes):**
   - **Pre-pass keyword expansion (`< 1 ms`):** If the user's prompt mentions an off-grid block or model name (e.g. `"multitap"`, `"diffusor"`, `"plex"`, `"shimmer"`, `"pitch"`, `"compressor"`, `"mark iic+"`, `"klon"`), `Fm9ContextBuilder` automatically appends that block/subtype's full parameter + enum + `blockdocs` reference + matching gear-roster entries into the prompt on Pass 1.
   - **Optional LLM `inspect_requests` bounce:** The JSON schema also permits `{"inspect_requests": [{"block": "MULTITAP", "subtype": "Quad-Tap Band Delay"}], "actions": []}`; if non-empty, Java injects those schemas and runs Pass 2 immediately in the same `plan()` call.
4. **Deterministic Validation & `RepairLoop` (Up to 2 Auto-Repairs Before Human Review):**
   - `Fm9PlanValidator` checks every action:
     - If the LLM targets an inactive parameter for the block's active (or newly `set_type`'d!) subtype — e.g., `DISTORT_PRESENCE` on `AC-20 12AX7 Treble` — validation **fails loudly with a helpful repair hint**:
       `"DISTORT_PRESENCE is inactive on subtype 'AC-20 12AX7 Treble' (no negative-feedback loop). Active high-end control on this subtype is DISTORT_HICUT ('Hi Cut', 0.0..10.0)."`
     - If an enum option string doesn't match `options`, validation returns the exact list of valid options for that `pid`.
     - `RepairLoop` (`com.javabot.ai.RepairLoop`) automatically lets the LLM fix any validation error in 1–2 turns so the user only sees 100% legal, subtype-verified plans in `Fm9ToneDrawer`!

### ADR-5: Two-Layer Public Java API Exposed to All of `practice-studio`
Do not bury hardware and catalog access as package-private internals inside `NativeFm9ToneEngine`. Expose **two clean public Java APIs** from `com.studio.fm9` so every subsystem in `practice-studio` (drawers, Beat-1 section conductors, Studio Profiles `⌘S`/`⌘O`, and Phase 3 Coach take manifests) can control and inspect the FM9 directly in-process with zero HTTP overhead:

1. **Conversational & Reviewed-Plan API (`Fm9ToneService` — renamed from `ToneCommandBridge`):**
   - `fetchState()`, `chat(messages)`, `plan(prompt, wholeRig)`, `applyPlan(proposal)`, `setTempo(bpm)`, `setScene(1..8)`, `fetchSnapshots()`, `undo()`, `toggleAb()`.
2. **Direct Programmatic Rig & Catalog API (`Fm9RigApi` + `Fm9UnifiedCatalog` — zero-LLM, `< 10 ms` deterministic control):**
   - **Catalog & Schema Inspection (`Fm9UnifiedCatalog`):**
     - `blocks()`, `block("MULTITAP")`, `subtypesFor("AMP1")`, `activeParams("AMP1", "AC-20 12AX7 Treble")`, `paramSpec("MULTITAP", "MULTITAP_LFOTYPE1")` (returning range/units, wire-order `options`, active subtype mask, and `blockdocs` prose).
   - **Direct Hardware Read/Write (`Fm9RigApi`, implemented by `Fm9DeviceClient` & `SimFm9DeviceClient`):**
     - `readFullRigSnapshot()` → complete typed snapshot (preset, active scene, all 8 scene names, `4×14` routing grid, every on-grid block's active subtype + decoded continuous/enum parameter map + raw `wire16` backup + active modifier bindings), automatically publishing `StudioEvent.RigStateUpdatedEvent` onto `StudioEventBus`.
     - `setParam(block, instance, param, displayValue)` (continuous, taper-mapped + verified).
     - `setEnum(block, instance, param, optionLabel)` (any enum/toggle across all 36 blocks, ordinal-0 safe + verified).
     - `setType(block, instance, subtypeName)` (any typed block, verified).
     - `setCab(instance, slot1To4, bank, ordinal)` (factory cab selection, verified).
     - `setBypass(block, instance, bypassed)`, `setChannel(block, instance, channelAtoD)`, `setScene(scene1To8)`, `setTempo(bpm)`.
     - `captureSnapshot()` / `restoreSnapshot(rawSnapshot)` (enabling Practice Studio's `StudioProfileManager` `⌘S`/`⌘O` to save & recall volatile FM9 tone tweaks alongside Real Loops tracks and MRT3 Prompt Ladders without touching FM9 flash!).

---

## 5. Phased Implementation Plan & Verification Gates

Keep `/Users/farles/git/javabot` untouched (read-only input to `scripts/build_fm9_unified_catalog.py`), and do **not** read or depend on `/Users/farles/git/ToneCommand` at all. All new production code lives in `/Users/farles/git/practice-studio`.

### Milestone 0 — First-Party Offline FW 13.00 Catalog Compiler (`scripts/build_fm9_unified_catalog.py`)
- **Files to create:**
  - `practice-studio/scripts/build_fm9_unified_catalog.py` (decodes `effectDefinitions_12_13p0.cache` + `/Applications/FM9-Edit.app/Contents/MacOS/FM9-Edit` ARM64 `<IIQ` `(pid, 0, chained_str_ptr)` blocks + `javabot` `tabs/` & `blockdocs/fm9/*.xml`)
  - `practice-studio/studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_fw13_unified_catalog.json`
  - `practice-studio/studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_amp_topologies.json`
  - `practice-studio/studio-fm9/src/main/resources/com/studio/fm9/catalog/fm9_rig_cohesion_rules.md`
  - `practice-studio/studio-fm9/src/main/java/com/studio/fm9/catalog/Fm9UnifiedCatalog.java`
- **Offline tests (`Fm9UnifiedCatalogTest.java`):**
  - Loads classpath catalog in `< 200 ms`; asserts `>= 36` playable blocks, `>= 1,485` named active `pid`s, `119/119` named `MULTITAP` `pid`s (including `LFO 1/2 Rate, Depth, Type, Tempo, Phase` with non-empty `options`), `94/94` `PLEX` `pid`s, `33/33` `COMP` `pid`s.
  - Asserts subtype visibility & prose: `Compressor` `Studio FF` vs `Pedal` active parameter sets carry `<functional>` and `<interdependencies>` prose from `blockdocs`; `Amp` `AC-20 12AX7 Treble` marks `DISTORT_HICUT` active and `DISTORT_PRESENCE` inactive; `USA IIC+` marks 5-band Mark GEQ `pid`s active.

### Milestone 1 — Pure-Java FW 13.00 SysEx Protocol, `SimFm9MidiTransport`, & Safety Guard (`com.studio.fm9.sysex`)
- **Files to create:**
  - `Fm9SysexProtocol.java` (pure frame builders/parsers: `0x08`, `0x0A`, `0x0B`, `0x0C`, `0x0D`, `0x0E`, `0x13`, `0x14`, `0x1F` `bulk_read` `0x74/0x75/0x76` burst, `0x01 0x2E` grid read with `mod 128` alias resolver, `0x01 0x52` continuous set, `0x01 0x09` discrete ordinal>0 set + **ordinal-0 `0x52 0.0f` rule**, `fromTransport` `0xF0` re-wrap).
  - `Fm9TaperLaws.java` (`LINEAR` and `LOG` display↔wire `[0..65534]` math from cache laws).
  - `Fm9WireGuard.java` (hard structural blocks on `0x01 0x26` `STORE`, `0x19` user-cab read, and `GLOBAL` writes).
  - `Fm9MidiTransport.java`, `CoreMidiFm9Transport.java` (`javax.sound.midi`), and `SimFm9MidiTransport.java` (stateful virtual FM9 backed by `Fm9UnifiedCatalog` supporting all 36 blocks, 4 channels, 8 scenes, bulk reads, and parameter/enum/type/bypass/tempo writes).
  - `Fm9DeviceClient.java` (batched writes + `bulk_read` verification + lossless raw-`wire16` `Undo` & `A/B` snapshot manager).
- **Offline tests (`Fm9SysexProtocolTest.java`, `Fm9DeviceClientSimTest.java`):**
  - Round-trip checksum, 7-bit text unpacking, `float32` 5-septet packing, `0x74/0x75/0x76` 3-septet `wire16` burst decoding across 4 channels, ordinal-0 `0x52` vs ordinal>0 `0x09` frame assertion, `Fm9WireGuard` refusal of `0x19` and `0x01 0x26`, lossless `wire16` `Undo`/`A/B` restore of cab ordinals, and confirmation that `setTempo` & `setScene` never clobber `Undo`.

### Milestone 2 — Subtype-Scoped Planner, `blockdocs` Context Builder, & `RepairLoop` (`com.studio.fm9.planner`)
- **Files to create/update:**
  - `studio-fm9/pom.xml` (add `com.javabot:javabot-core`).
  - `Fm9ContextBuilder.java` (Tier-1 active-grid + active-subtype + `blockdocs` XML context formatter + Tier-2 keyword/inspect off-grid schema expander).
  - `Fm9PlanCodec.java` & `Fm9PlanValidator.java` (parses `set_param`, `set_enum`, `set_type`, `set_cab`, `set_bypass`, `set_channel`, `set_scene`, `set_tempo`, `add_block`; enforces subtype active-`pid` masks, continuous bounds, enum option resolution, and repair hints).
  - `NativeFm9ToneEngine.java` (`implements ToneCommandBridge`, wiring `Fm9DeviceClient` + `Fm9UnifiedCatalog` + `LlmClientHandle` + `RepairLoop` for both `chat(...)` and `plan(...)`).
- **Offline tests (`Fm9PlanValidatorAndRepairTest.java`, `NativeFm9ToneEngineSimTest.java`):**
  - Mock `LlmClient` attempting `DISTORT_PRESENCE` on `AC-20 12AX7 Treble` triggers `Fm9PlanValidator` rejection → `RepairLoop` repairs to `DISTORT_HICUT` on turn 2 → `applyPlan` verifies on `SimFm9MidiTransport` → `undo()` restores exact pre-apply `wire16` buffer!
  - MultiTap deep test: plan setting `MULTITAP` `set_type="Diffusor"`, `MULTITAP_LFOTYPE1="Triangle"`, `MULTITAP_TEMPO1="1/8 Dot"`, `MULTITAP_RATE1=0.35`, `MULTITAP_DIFFMIX=65.0` validates, applies, and verifies all continuous + enum `pid`s on `SimFm9MidiTransport`.

### Milestone 3 — Cockpit Integration, Complete `ToneCommand` Removal, & `Fm9ToneDrawer` Polish
- **Files to delete / rename / update (0% `ToneCommand` residue):**
  - **Delete** `HttpToneCommandSidecar.java` and `HttpToneCommandSidecarContractTest.java`.
  - **Rename** `ToneCommandBridge.java` → `Fm9ToneService.java` and `FakeToneCommandBridge.java` → `FakeFm9ToneService.java`.
  - **Clean `StudioSettings.java`:** Remove `toneCommandDir` and `toneCommandPort` (annotate with `@JsonIgnoreProperties(ignoreUnknown = true)` so existing `settings.json` files load cleanly).
  - **Update `StudioApp.java`:** Wire `NativeFm9ToneEngine` (using `CoreMidiFm9Transport` + `llmHandle`) as the sole live `Fm9ToneService` (`--fake-fm9` uses `NativeFm9ToneEngine` over `SimFm9MidiTransport`!). Zero Python daemon, zero `ToneCommand` code or strings anywhere in `practice-studio` (`grep -ri tonecommand /Users/farles/git/practice-studio/studio-*` must return 0 matches).
  - **Polish `Fm9ToneDrawer.java`:** Render `set_enum` option labels (e.g., `MULTITAP 1 · LFO 1 Type → Triangle`) and active subtype badges cleanly in the review diff card; if `llmHandle` has no API key configured yet, display a direct prompt pointing to `Studio -> AI Provider, API Key & Model...` (`⌘,`) while keeping hardware reads, Scene `1–8`, `Undo`/`A/B`, and **Automatic Track → FM9 BPM Sync** 100% functional without an API key!
- **Tests:** Run full `mvn -f /Users/farles/git/practice-studio/pom.xml test` (`121+` tests green, `0` regressions, `0` `ToneCommand` references).

### Milestone 4 — Live FM9 (`FW 13.00`) Hardware Gate & HiDPI Visual Verification
With the user's FM9 connected via USB CoreMIDI (ensure no Python `ToneCommand` process is holding the MIDI write lock, or verify coexistence):
1. **Read-only live full-grid audit:** Run a non-destructive Java CLI check via `NativeFm9ToneEngine.fetchState()` verifying firmware `13.00`, current preset & all 8 scene names, all grid blocks, active subtypes, and decoded display + enum values across every block on the loaded preset (including non-`INTEREST` blocks like `PlexDly`, `Comp`, `Chorus`, `Rotary` on `017 AC-20 Deluxe`!).
2. **Edit-buffer write + readback + `Undo` regression (Java equivalent of `hardware_regression.py`):**
   - Continuous knob write + `bulk_read` verify (`DISTORT_HICUT` on `AC-20`),
   - Enum selector write (`ordinal > 0` AND `ordinal == 0`, e.g., `DELAY` / `PLEX` Tempo subdivision or LFO Type) + `bulk_read` verify,
   - Live `setTempo(115)` (`SysEx 0x14`) verifying `Undo` snapshot is untouched,
   - `undo()` restoring exact `wire16` buffer bit-for-bit.
3. **Live LLM Plan Review &Screenshot:** Render 2x HiDPI cockpit screenshot (`--screenshot ... --realloop --fm9-drawer`) and verify crisp UI rendering.

---

## 6. Guardrails for the Implementing Agent
- **Volatile Edit Buffer Only:** Never implement or transmit `0x01 0x26` (`STORE`) or `0x19` (user-cab read). All changes remain strictly in the FM9's volatile edit buffer behind human confirmation in `Fm9ToneDrawer` (except passive reads, explicit 1-click Scene/Undo/A-B gestures, and `Sync BPM`).
- **Keep `/Users/farles/git/javabot` Untouched:** Treat `/Users/farles/git/javabot` and `/Users/farles/git/ToneCommand` as read-only inputs to `scripts/build_fm9_unified_catalog.py`.
- **Single-Owner MIDI Awareness:** Stop any background Python `ToneCommand` daemon on `:8909` before running Milestone 4 live CoreMIDI writes so two processes don't race on `bulk_read` replies.
