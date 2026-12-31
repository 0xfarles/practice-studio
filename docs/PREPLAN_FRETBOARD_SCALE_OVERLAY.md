# Pre-Plan: Live Chord-Synced Scale & Fretboard Overlays (Tab B)

**Repo:** `/Users/farles/git/practice-studio`  
**Target mount point:** `LowerStageDeckPanel` Tab 2 (`Fretboard`, replacing the Phase 2 placeholder via `mountFretboardComponent(...)`)  
**Status:** Ready for `/plan` session  
**Prerequisite baseline:** Post–Fable Handoff 3 (`b17366c`), specifically reusable `HarmonicNoteClassifier` (`studio-harmonic`), `StudioSessionGate` (`studio-events`), `AtomicReference` + `with...` snapshot pattern, and paint-keyed canvas rendering.

---

## 1. Mission & Design Philosophy

Build a **minimalist, live-playable horizontal 6-string fretboard** that stays legible at a glance during 100–135 BPM jam-band improvisation (Goose / Phish / Dead / Spafford style) without becoming a "Christmas tree" or yanking spatial orientation out from under the guitarist on every chord change.

### Core Principle: Separate the **Steady Floor** from **Moving Chord Targets**
- **Layer 1 — Steady Floor (dim anchor):** Low-contrast reference framework (pentatonic, parent mode, hybrid blues, chord pentatonic, or off). Anchors hand position across the section.
- **Layer 2 — Live Chord Targets (bright foreground):** Syncs deterministically to `ChordChangedEvent` so the current chord's `R`, `3`/`7` guide tones, `5`, and stated extensions pop immediately on top of the floor — including borrowed/outside chords.
- **Layer 3 — Optional Live Helpers (all toggleable):** Next-chord lookahead ghosts, active `Chords`-tab voicing outline, modal `★` money note, and 5-fret position spotlight.
- **Zero visual or theory drift from the `Chords` tab:** Share the exact same chord-first, key-second classifier (`HarmonicNoteClassifier`) and color palette (`StudioChordBoxPainter`).

---

## 2. Musical Specification

### 2.1 Harmonic Context Resolution
- Primary source: active section/track `HarmonicKeyContext` (tonic, `MusicalMode`, money note) currently maintained by `ChordVoicingService` (consider promoting `HarmonicKeyContext` from `studio-app` into `studio-harmonic` alongside `HarmonicNoteClassifier` so both `Chords` and `Fretboard` share one canonical type).
- Optional **manual key/mode override** in the view popover (`Auto (from track/section)` default, or explicit Tonic + `MusicalMode`) for untagged or ambiguous ChordPulse / Jam Deck vamps. Switching tracks/arrangements keeps `Auto` unless explicitly overridden.
- **Borrowed-chord indicator:** When `activeChord` contains any chord tone not present in the section's raw `keyMode.scaleIntervals()`, show a compact amber `Borrowed` badge in the status pill so outside chord tones lighting up off the pentatonic floor are immediately intelligible.

### 2.2 Five Selectable Floor Modes (Default: `Key Pentatonic`)
Every floor mode evaluates each pitch class `pc ∈ [0..11]` against `HarmonicNoteClassifier.classify(pc, chord.rootSemitone(), chord.quality(), keyTonic, keyMode)`:

1. **`KEY_PENTATONIC` (default — "Steady Pentatonic + Moving Chord Tones")**
   - Anchor floor stays fixed for the whole section:
     - Major pentatonic `[0, 2, 4, 7, 9]` from `keyTonic` for `MAJOR`, `MIXOLYDIAN`, `LYDIAN`, `BLUES_ROCK`.
     - Minor pentatonic `[0, 3, 5, 7, 10]` from `keyTonic` for `MINOR`, `DORIAN`, `PHRYGIAN`, `BLUES`.
   - If `keyContext` has no tonic/mode, fall back cleanly to `CHORD_PENTATONIC`.
   - Any current-chord tone (`CHORD_TONE`) renders in the bright foreground *even if it lies outside the 5-note key pentatonic* (e.g., `F#` over `D` in `E Minor Pentatonic`, or `G#` over a borrowed `E7` in `A Minor`).
   - Any floor note classified `AVOID_FLICK` on the current chord (e.g., `A` over `E` major if present) recedes/dims.

2. **`KEY_MODE` (7-note Diatonic Mode)**
   - Floor pitch set comes from `HarmonicNoteClassifier.scaleFor(chordRoot, chordQuality, keyTonic, keyMode)` so borrowed chords cleanly patch clashing neighbors without showing adjacent half-step clashes.
   - Pentatonic core tones render at standard floor size; the 2 extra modal tones render slightly smaller; `AVOID_FLICK` tones shrink to subtle hollow passing rings so scale geometry stays intact without inviting hard landings on clashes.

3. **`HYBRID_BLUES` (Jam-Band Mixolydian / Blues-Rock Blend)**
   - Major-family keys (`MAJOR`, `MIXOLYDIAN`, `LYDIAN`, `BLUES_ROCK`): Major pentatonic `[0, 2, 4, 7, 9]` + `b7` (`10`) + `b3` (`3`, styled as warm coral `◇` blues-grace diamond matching `StudioChordBoxPainter.EMBELLISH_BLUES`).
   - Minor-family keys (`MINOR`, `DORIAN`, `PHRYGIAN`, `BLUES`): Minor pentatonic `[0, 3, 5, 7, 10]` + `b5` (`6`, coral `◇` blue note) + `6` (`9`, styled as Rose `◆` money note when mode is `DORIAN` and `allowsMoneyStar` passes).

4. **`CHORD_PENTATONIC` (Follow-the-Chord / Jerry–Trey Mode)**
   - Anchors a 5-note pentatonic to `activeChord.rootSemitone()`:
     - Minor qualities (`isMinor()` except diminished/half-dim): chord minor pentatonic `[0, 3, 5, 7, 10]`.
     - Major / dominant / sus / power qualities (`!isMinor()` except augmented): chord major pentatonic `[0, 2, 4, 7, 9]`.
     - Symmetric / altered qualities (`DIMINISHED`, `DIM7`, `HALF_DIM7`, `AUGMENTED`, `AUG7`): do **not** force a mismatched major/minor pentatonic; show chord tones + `HarmonicNoteClassifier.scaleFor(...)` tensions instead.

5. **`CHORD_TONES_ONLY` (Pure Arpeggio / Zero Floor)**
   - No scale floor rendered — strictly the active chord's `R`, `3`/`b3`, `5`, `7`/`b7`, and stated extensions/sus tones (plus optional next-chord ghosts and active voicing outline).

### 2.3 Modal `★` Money Note Rules (Toggleable, Default: On)
- Uses `HarmonicNoteClassifier.allowsMoneyStar(noteClass)` so an avoid note **never** gets highlighted as a money note on the active chord.
- Keeps Handoff 3 A3's omission of avoid-clash tonic money-note candidates (`b6` in Aeolian, `b2` in Phrygian); Lydian `#4` is a legal tension on the tonic chord and is shown when `allowsMoneyStar` passes.
- If the money note is *also* a chord tone of the active chord, preserve the chord-tone fill color and add a crisp Rose outer ring (so chord-tone identity isn't lost).

---

## 3. Live Chord Sync, Next-Chord Lookahead & Voicing Coupling

### 3.1 Next-Chord Lookahead (Toggleable: `Off` | `Guides (3/7)` | `All`, Default: `Guides`)
- Uses `nextChord` and `beatsUntilChordChange` from `StudioHarmonicCoordinator` / `PlayheadTickEvent`.
- **Activation window:** Appears during the final `leadBeats` before the change (default `2.0` beats; configurable `1 / 2 / 4` beats in popover), clamped to `min(leadBeats, 0.5 * currentChord.durationBeats())`.
- **Anti-strobe guard (matching Handoff 3 A4):** Suppress lookahead when:
  - Transport is stopped, OR
  - `nextChord` has the same root & quality as `currentChord`, OR
  - `nextChord` real-time duration `< 1.0 s` (`nextChord.durationBeats() * 60.0 / bpm < 1.0`).
- **Visual treatment:**
  - Hollow dashed/thin rings in `Teal` (next `R`) and `Amber` (next `3`/`b3`, `7`/`b7`; plus `Bright Ink` for `5` if `All` is selected).
  - **Voice-leading nudges (toggleable inside popover, default On when Lookahead != Off):** When a current chord's guide tone (`3`/`7`) sits 1–2 frets away on the *same string* from a next-chord guide tone (e.g., `G → F#` on `Am7 → D7`), draw a subtle directional connector/arrow between those two frets. Common tones stay solid without arrows.

### 3.2 Coupling to the `Chords` Tab (`Show Voicing` & `Follow Voicing`)
- Expose a clean read method on `ChordVoicingService` (or shared state updated alongside `buildConveyor`) returning the currently active `VoicingOption` (honoring pins and auto voice-leading) so `Fretboard` never re-solves voicings independently or drifts from the `NOW` chord card.
- **`Show Voicing` toggle (default On):** Highlights the exact `(string, fret)` dots of the active `VoicingOption` with a bright outer ring/halo (and subtle muted/open nut indicator if fret 0), visually anchoring the triad/shell *inside* the scale map.
- **Position Focus mode (`Full` | `Follow Voicing` | `Box 1..5` | `Custom Zone`, Default: `Full`):**
  - `Full`: All frets in the configured fret range rendered at full contrast.
  - `Follow Voicing`: Automatically centers a 5-fret spotlight window around `[voicing.lowFret(), voicing.highFret()]` (padded to ≥5 frets, clamped to the displayed fret range); notes outside the spotlight dim to ~18% alpha rather than disappearing so neck context remains visible.
  - `Box 1..5`: Classic 5 pentatonic/CAGED positions anchored to the active key tonic (5-fret windows spanning `0..endFret`, wrapping cleanly across the octave).
  - `Custom Zone` (direct interaction): Clicking any fret number in the top fret-marker strip snaps a 5-fret spotlight centered there; clicking it again (or choosing `Full`) clears the spotlight.

### 3.3 Configurable Fret Range & Orientation
- **Orientation:** Standard horizontal 6-string guitar neck (`high e` top row → `low E` bottom row; nut/open column on left; standard inlay markers at frets `3, 5, 7, 9, 12, 15, 17, 19, 21`).
- **Fret range:** Default **`0–15`**; configurable in the `View ▾` popover via clean presets **`0–12`**, **`0–15`**, **`0–17`**, **`0–22`** (stored as `startFret` / `endFret` in the profile snapshot so arbitrary sub-ranges remain supported).

---

## 4. Visual Hierarchy, Palette & Layout (540×320 Lower-Left Slot)

### 4.1 Color Language (Shared with `StudioChordBoxPainter`)
| Role | Shape & Color | Relative Size / Emphasis |
| --- | --- | --- |
| Current Chord Root (`R`) | Solid `●` Teal (`ThemeSupport` / `StudioChordBoxPainter` root color) | 100% (largest, bold) |
| Current Chord Guide Tones (`3`/`b3`, `7`/`b7`) | Solid `●` Amber | 95% (primary melodic targets) |
| Current Chord 5th (`5`) | Solid `●` Bright Ink (`#D8E2F0`) | 82% |
| Current Chord Extension / Sus (`9, 4, 6, 11`) | Solid `●` Violet | 84% |
| Active Voicing Member (`Show Voicing`) | Crisp outer halo ring around the dot's `(string, fret)` | Wraps dot without replacing color |
| Modal `★` Money Note (`TENSION`) | Solid `◆` Rose (`#F472B6`) | 78% (or Rose outer ring if also a chord tone) |
| Blues Grace (`b3` / `b5` in `Hybrid`) | Hollow `◇` Coral (`#FB923C`) | 70% |
| Next-Chord Lookahead Ghost | Dashed hollow `○` (Teal `R` / Amber `3,7`) | 80%, translucent + optional 1–2 fret nudge |
| Scale Floor Tone (`TENSION`) | Muted translucent `●` | 64%, ~38% alpha |
| Avoid Note (`AVOID_FLICK`, `Key Mode` only) | Tiny hollow `○` | 38%, ~25% alpha |
| Out-of-Focus-Zone Notes | Any of the above dimmed | ~18% alpha |

### 4.2 Dot Labels (Configurable in `View ▾` Popover)
- **`Chord Degrees` (default):** Labels `R, 3, b3, 5, 7, b7, 9, 4, 6` on **current chord tones only**; floor dots stay unlabeled for speed-reading.
- **`Notes`:** Pitch names (`E, G#, B`, flat/sharp spelling consistent with key/chord).
- **`Key Degrees`:** Scale degrees (`1, 2, b3, 4, 5, 6, b7`) relative to the section key.
- **`Off`:** Pure color/shape dots (minimum clutter).

### 4.3 Compact Single-Row Control Bar (~30 px tall)
Keep the top strip strictly **one row** so the 6-string neck gets maximum vertical room inside `LowerStageDeckPanel`:
- Left: `Floor:` combo (`Key Pent`, `Key Mode`, `Hybrid`, `Chord Pent`, `Chord Tones`) · `Focus:` combo (`Full`, `Follow Voicing`, `Box 1`..`Box 5`)
- Middle toggles: `Next` pill (cycles `Off → Guides → All` or opens compact menu) · `Voicing` toggle · `★` toggle
- Right: compact key/mode micro-pill (`E Dorian · ★ C#` + conditional `Borrowed` badge) + `View ▾` non-modal popover (Fret range `0–12 / 0–15 / 0–17 / 0–22`, Labels, Lookahead lead beats `1/2/4` + voice-leading arrows toggle, Manual Key/Mode override).

---

## 5. Persistence & Profile Integration

### 5.1 `FretboardViewProfileSnapshot` (`studio-events`, Pure Java — Zero Swing/AWT)
Follow the exact A1/A2 pattern from `ChordViewProfileSnapshot`:
- `@JsonIgnoreProperties(ignoreUnknown = true)` immutable record with normalizing compact constructor, `defaults()`, and `with...` copy methods (no external positional reconstruction).
- Fields:
  - `String floorMode` (`"key_pentatonic"` | `"key_mode"` | `"hybrid_blues"` | `"chord_pentatonic"` | `"chord_tones_only"`)
  - `String focusMode` (`"full"` | `"follow_voicing"` | `"box_1"`..`"box_5"` | `"custom_zone"`)
  - `int customZoneStartFret` (clamped `0..18`, default `5`)
  - `int startFret` (default `0`, clamped `0..12`)
  - `int endFret` (default `15`, clamped `Math.max(startFret + 5, 12)..22`)
  - `String nextChordMode` (`"off"` | `"guides"` | `"all"`, default `"guides"`)
  - `int nextChordLeadBeats` (`1`, `2`, or `4`, default `2`)
  - `boolean showVoiceLeadArrows` (default `true`)
  - `boolean showActiveVoicing` (default `true`)
  - `boolean showMoneyNote` (default `true`)
  - `String labelMode` (`"chord_degrees"` | `"notes"` | `"key_degrees"` | `"off"`, default `"chord_degrees"`)
  - `String keyOverrideTonic` (`""` = Auto)
  - `String keyOverrideMode` (`""` = Auto)

### 5.2 `FretboardViewService` + `StudioProfileSnapshot`
- Hold `FretboardViewProfileSnapshot` in `AtomicReference` inside `FretboardViewService`, mutated exclusively via `updateAndGet` + `with...` methods, firing change listeners.
- Add nullable `FretboardViewProfileSnapshot fretboardView` to `StudioProfileSnapshot` (defaulting to `FretboardViewProfileSnapshot.defaults()` in the compact constructor when `null` for 100% backwards compatibility with existing `.profile.json` and `last-profile.json` files).
- Wire into `StudioProfileManager`:
  - `captureSnapshot` captures `fretboardViewService.captureSnapshot()`.
  - `installRestoredProfileOnEdt` loads `snap.fretboardView()` inside `sessionGate.beginRestore()` (so `scheduleAutoSave()` stays suppressed during restore, matching Handoff 3 B1/B2).
  - Listening to `fretboardViewService` changes triggers `scheduleAutoSave()` just like `voicingService`.
  - Unlike per-track chord pins, fretboard view preferences do **not** clear on Real Loops track switches (they are global view preferences + saved with named profiles).

---

## 6. Architecture, Performance & Future Seams

### 6.1 Module Split (Respecting Existing Architectural Guards)
- **`studio-events` (no Swing/AWT — enforced by `StudioEventsHasNoSwingTest`):**
  - `FretboardViewProfileSnapshot`
- **`studio-harmonic` (pure Java, headless, reusable):**
  - Promote `HarmonicKeyContext` (or add pure-Java twin) alongside `HarmonicNoteClassifier`
  - `FretboardOverlayModel` & `FretboardOverlaySolver` (pure-Java computation of floor pitch classes, per-cell classification, CAGED/pentatonic box bounds, next-chord lookahead ghosts, voice-leading pairs, and optional `List<LivePlayedNote>` overlay input)
- **`studio-app` (Swing UI + profile wiring):**
  - `FretboardViewService` (`AtomicReference<FretboardViewProfileSnapshot>`)
  - `DynamicFretboardCanvas` (pure painter from `FretboardOverlayModel`, **decoupled** from tab/bus so a future floating pop-out window just reparents the canvas)
  - `FretboardScaleTabPanel` (single-row toolbar + `View ▾` popover + `DynamicFretboardCanvas` + bus subscriptions, mounted in `LowerStageDeckPanel.mountFretboardComponent(...)`)

### 6.2 Performance & Threading Invariants (Apple Silicon + Hello A2A Coexistence)
- **Event threading:** Subscribe `EDT_ORDERED` to `ChordChangedEvent`, `SectionChangedEvent`, `ArrangementLoadedEvent`, `HarmonicEngineChangedEvent`, `TransportStateEvent`; subscribe `EDT_COALESCED` to `PlayheadTickEvent`.
- **Paint-key gating (matching Handoff 3 A7):** Compute an immutable `FretboardPaintKey` (active chord key + next chord key + `lookaheadActive` boolean + active voicing signature + focus zone bounds + `FretboardViewProfileSnapshot` + key context + live-notes epoch). Skip `repaint()` completely whenever the paint key is unchanged:
  - **0 repaints while stopped.**
  - **0 repaints on steady beats** outside the single tick where `lookaheadActive` flips `false → true` (or `true → false` on chord change).
- **Two-layer rendering:** Cache the static neck/frets/strings/inlays in a Retina-aware `BufferedImage` (rebuilt only on component resize or fret-range change) and cache derived `Font` instances once; paint dynamic dots/rings on top. Keeps CPU/GPU overhead near zero now and ready for 60 Hz Fishman TriplePlay MIDI later.
- **Visibility awareness:** While Tab 1 (`Chords`) is selected and Tab 2 (`Fretboard`) is hidden, keep lightweight state updated but avoid off-screen image rebuilds/repaints until the tab becomes showing.

### 6.3 Reserved Hook for Deferred Features
- **`LivePlayedNote` overlay slot (Phase 2b Fishman TriplePlay):** Include an optional `List<LivePlayedNote>` field (empty list in v1) on `FretboardOverlayModel` with `(int string, int fret, int pitchClass, int velocity, NoteClass classification)` so live MIDI fret highlights and guide-tone/sour-note grading drop in cleanly later.
- **Pop-out floating viewport (deferred):** Keep `DynamicFretboardCanvas` completely independent of `FretboardScaleTabPanel` layout so a future pop-out `JDialog` / `JFrame` can move the canvas out and back in cleanly.

---

## 7. Explicitly Deferred (Out of Scope for This Pass)

- Floating / always-on-top pop-out fretboard window (easy follow-up once `DynamicFretboardCanvas` is decoupled).
- Fishman TriplePlay MIDI input capture, live note trails, and hit grading (model seam reserved only).
- Non-standard guitar tunings (standard `EADGBE` only in v1; tuning array can be parameterized internally in `FretboardOverlaySolver`).
- Moving ChordPulse section switching off the 16 ms Swing timer (separate architectural task before MIDI footswitch work).
- Interactive fretboard-to-pin editing (clicking dots on the fretboard to create custom chord pins).

---

## 8. Verification Plan for the Implementation Session

1. **Pure-Java harmonic & overlay unit tests (`studio-harmonic`):**
   - Run all 5 floor modes across the existing 278-pair corpus fixture ([corpus_chord_key_pairs.csv](file:///Users/farles/git/practice-studio/studio-app/src/test/resources/corpus_chord_key_pairs.csv)):
     - Every chord tone of `activeChord` is always classified `CHORD_TONE` regardless of floor mode or whether the chord is borrowed.
     - No `AVOID_FLICK` ever receives `isMoneyNote == true` or chord-tone emphasis.
     - `CHORD_PENTATONIC` handles `DIMINISHED`, `HALF_DIM7`, `DIM7`, `AUGMENTED`, `SUS2`, `SUS4`, `SUS7` cleanly.
     - `Next-Chord Lookahead` activates only within `leadBeats`, skips identical consecutive chords, skips brief passing chords `< 1.0 s`, and produces accurate 1–2 fret voice-leading arrows (e.g., `Am7 → D7` `G → F#`).
     - `Box 1..5` and `Follow Voicing` spotlight bounds stay clamped inside `[startFret, endFret]`.
2. **Persistence & restore tests (`studio-events` + `studio-app`):**
   - `StudioEventsHasNoSwingTest` stays green with `FretboardViewProfileSnapshot` in `studio-events`.
   - Legacy `StudioProfileSnapshot` JSON missing `"fretboardView"` deserializes cleanly to `FretboardViewProfileSnapshot.defaults()`.
   - Round-trip save/load in `StudioProfileManagerTest` restores every fretboard setting without triggering duplicate autosaves or extra MRT prompt pushes.
3. **Repaint-gating & smoke tests (`studio-app`):**
   - Extend `CanvasRepaintGatingTest`: `DynamicFretboardCanvas` triggers **0 repaints while stopped** and **0 repaints on steady beats** outside the lookahead flip.
   - Update `StudioAppSmokeTest` to verify Tab 2 mounts `FretboardScaleTabPanel` and tracks live Real Loops + ChordPulse chord/section changes cleanly.

---

## 9. Quick Decisions to Confirm in `/plan` (Defaults Pre-Selected)

| Topic | Pre-selected Default | Alternative |
| --- | --- | --- |
| Tab label in `LowerStageDeckPanel` | `"Fretboard"` (matches existing tab) | `"Scales"` or `"Fretboard / Scales"` |
| Default Floor mode | `Key Pentatonic` | `Key Mode` or `Hybrid Blues` |
| Default Next-Chord Lookahead | `Guides (3/7)` (`2` beats lead) | `Off` by default |
| Default Active Voicing overlay | `On` (`Show Voicing`) | `Off` by default |
| Default Dot Labels | `Chord Degrees` (`R/3/5/7` on chord tones only) | `Notes` or `Off` |
| `HarmonicKeyContext` location | Promote to `studio-harmonic` (shared cleanly) | Keep adapter in `studio-app` |
