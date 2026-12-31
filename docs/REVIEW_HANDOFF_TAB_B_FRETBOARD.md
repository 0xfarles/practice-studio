# Review Handoff — Tab B: Live Chord-Synced Scale & Fretboard Overlays

**Repo:** `/Users/farles/git/practice-studio`  
**Base commit:** `b17366c` (post–Fable Handoff 3)  
**Spec:** `docs/PREPLAN_FRETBOARD_SCALE_OVERLAY.md` (all Section 9 defaults confirmed)  
**Verification:** Full 4-module Maven reactor passes (**108 tests, 0 failures, 0 errors, 0 skipped**) + 2× HiDPI visual inspection via `--fake-all --fretboard --screenshot`.

---

## 1. Executive Summary

Implemented Tab B (**`Fretboard`**) in `LowerStageDeckPanel` as a minimalist, live-playable horizontal 6-string fretboard that separates a low-contrast **Steady Floor** from bright **Moving Chord Targets**, coupled cleanly to Tab A's active `Chords` voicing and persisted inside Studio Profiles.

Core invariants preserved:
- **Zero duplicated music-theory tables or color constants:** All note classification and `★` money-note gating delegates to `HarmonicNoteClassifier` (`studio-harmonic`) and shared palette constants on `StudioChordBoxPainter` / `ThemeSupport`.
- **Zero Swing/AWT in `studio-events`:** Enforced by `StudioEventsHasNoSwingTest`.
- **Zero voicing drift or listener-ordering races:** `ChordVoicingService` now owns an authoritative `AtomicReference<ActiveVoicingState>` refreshed before `changeListeners` fire.
- **Zero repaints while stopped, zero repaints on steady beats outside lookahead transitions, and zero repaints while hidden behind Tab 1:** Enforced via fast-path `onBeatTick` lookahead-edge gating, `FretboardPaintKey`, Retina-aware cached static neck `BufferedImage`, and `isDisplayable() && !isShowing()` hidden-tab skip.
- **Future seams reserved without implementing deferred work:** `DynamicFretboardCanvas` has zero coupling to `FretboardScaleTabPanel` / bus / services (ready for floating pop-out), and `FretboardOverlayModel` carries an empty `List<LivePlayedNote>` rendered hook (ready for Phase 2b Fishman TriplePlay MIDI). ChordPulse's 16 ms Swing timer was not touched.

---

## 2. File Inventory (by Module)

### `studio-events` (Pure Java — Zero Swing/AWT)
- **Added** `src/main/java/com/studio/events/FretboardViewProfileSnapshot.java` — `@JsonIgnoreProperties(ignoreUnknown = true)` immutable record with normalizing/clamping compact constructor, `defaults()`, and `with...` copy methods.
- **Added** `src/test/java/com/studio/events/FretboardViewProfileSnapshotTest.java` — JSON round-trip, invalid/unknown-field normalization, and fret-range clamping tests.

### `studio-harmonic` (Headless Theory & Overlay Solver)
- **Moved / Promoted** `src/main/java/com/studio/harmonic/HarmonicKeyContext.java` (from `com.studio.app.chords`) — single canonical key/mode/money-note context shared by `VoicingEmbellishmentSolver` and `FretboardOverlaySolver`; adds `isMajorFamily()`, `isMinorFamily()`, `displayLabel()`, and public `parsePitchClass` / `parseModeAlias`.
- **Added** `src/main/java/com/studio/harmonic/fretboard/FretboardVoicingShape.java` — pure-Java 6-string voicing projection (`1 = High e .. 6 = Low E`) preventing any reverse dependency on `studio-app`'s `VoicingOption`.
- **Added** `src/main/java/com/studio/harmonic/fretboard/LivePlayedNote.java` — reserved Phase 2b Fishman TriplePlay seam.
- **Added** `src/main/java/com/studio/harmonic/fretboard/FretboardOverlayModel.java` — immutable model (`FretCell`, `ChordToneRole`, `FloorKind`, `NextChordRole`, `FocusWindow`, `VoiceLeadingNudge`, `FretboardPaintKey`).
- **Added** `src/main/java/com/studio/harmonic/fretboard/FretboardOverlaySolver.java` — deterministic solver for all 5 floor modes, borrowed-chord detection, `HarmonicNoteClassifier`-backed classification & `allowsMoneyStar`, O(1) `isLookaheadActive` anti-strobe guard, 1–2 fret same-string voice-leading nudges, Box 1–5 / Follow Voicing / Custom Zone clamping, and circle-of-fifths enharmonic spelling.
- **Added** `src/test/java/com/studio/harmonic/fretboard/FretboardOverlaySolverTest.java` — property test over all 278 pairs in `corpus_chord_key_pairs.csv` × all 5 floor modes + borrowed chords, hybrid blues, symmetric/altered qualities, lookahead/voice-leading (`Am7 → D7`), and focus-window clamping across `0–12..0–22`.

### `studio-app` (Services, Decoupled Canvas, Tab Panel, Profile Wiring)
- **Deleted** `src/main/java/com/studio/app/chords/HarmonicKeyContext.java` (promoted to `studio-harmonic`).
- **Modified** `src/main/java/com/studio/app/chords/ChordVoicingService.java` — added `ActiveVoicingState`, `updateActiveConveyor(...)`, `clearActiveConveyor()`, `activeVoicing()`, `activeVoicingState()`, `addActiveVoicingListener(...)`, `toFretboardShape(...)`, and eager active-voicing refresh inside `fireChanged()`.
- **Modified** `src/main/java/com/studio/app/chords/ChordVoicingsTabPanel.java` — switched `recomputeView(...)` to `updateActiveConveyor` / `clearActiveConveyor` + updated `HarmonicKeyContext` import.
- **Modified** `src/main/java/com/studio/app/chords/VoicingEmbellishmentSolver.java` — updated `HarmonicKeyContext` import.
- **Modified** `src/main/java/com/studio/app/chords/StudioChordBoxPainter.java` — promoted `FIFTH_INK` and `DOT_TEXT_DARK` to `public static final` for shared palette reuse.
- **Added** `src/main/java/com/studio/app/fretboard/FretboardViewService.java` — `AtomicReference<FretboardViewProfileSnapshot>` mutated exclusively via `updateAndGet` + `with...`, firing listeners only on actual changes.
- **Added** `src/main/java/com/studio/app/fretboard/DynamicFretboardCanvas.java` — decoupled horizontal 6-string painter with Retina-aware static neck `BufferedImage` cache, cached derived fonts, `FretboardPaintKey` gate, hidden-tab skip + `HierarchyListener`, and fret-header click callback (`IntConsumer`).
- **Added** `src/main/java/com/studio/app/fretboard/FretboardScaleTabPanel.java` — single-row responsive control bar (`Floor`, `Focus`, `Next`, `Voicing`, `★`, key/mode + `Borrowed` micro-pill, `View ▾` non-modal `JPopupMenu` popover) + fast-path `onBeatTick` + `DynamicFretboardCanvas`.
- **Modified** `src/main/java/com/studio/app/profile/StudioProfileSnapshot.java` — added nullable 9th field `fretboardView` (defaults to `FretboardViewProfileSnapshot.defaults()` in compact ctor + backwards-compatible 8-arg ctor).
- **Modified** `src/main/java/com/studio/app/profile/StudioProfileStore.java` — preserved `snapshot.fretboardView()` inside `saveNamed(...)`.
- **Modified** `src/main/java/com/studio/app/profile/StudioProfileManager.java` — overloaded constructor accepting `FretboardViewService`, captures `fretboardView`, restores inside `sessionGate.beginRestore()` in both `installRestoredProfileOnEdt` and `restoreLastSessionAtStartup(false)`, listens for autosave, and preserves preferences across Real Loops track switches.
- **Modified** `src/main/java/com/studio/app/LowerStageDeckPanel.java` — tracks `mountedFretboard` (`fretboardComponent()`) and closes `AutoCloseable` fretboard tab in `close()`.
- **Modified** `src/main/java/com/studio/app/PerformanceCockpitPanel.java` — instantiates & mounts `FretboardScaleTabPanel`, forwards `ChordChangedEvent`, `BeatTickEvent`, `AudiationVisibilityEvent`, `ArrangementLoadedEvent`, `SectionChangedEvent`, `TransportStateEvent` (stopped guard), and paused Hero chord-pill clicks deterministically after `chordsTab`.
- **Modified** `src/main/java/com/studio/app/StudioApp.java` — wires `FretboardViewService` into `PerformanceCockpitPanel`, `StudioProfileManager`, and `StudioRuntime`; adds optional `--fretboard` flag for `--screenshot`.
- **Added / Extended Tests:**
  - `src/test/java/com/studio/app/fretboard/FretboardViewServiceTest.java` (atomic mutations, custom-zone toggle, legacy JSON without `"fretboardView"`).
  - `src/test/java/com/studio/app/fretboard/DynamicFretboardCanvasTest.java` (Retina 2× offscreen paint across all modes/ranges, static neck cache reuse counter, fret-header hit testing).
  - `src/test/java/com/studio/app/fretboard/FretboardScaleTabPanelTest.java` (toolbar non-overlap at widths `780 / 540 / 440`, status pill + `Borrowed` badge, live pin sync, custom zone toggle, `View ▾` popover).
  - `src/test/java/com/studio/app/CanvasRepaintGatingTest.java` (0 repaints stopped, 0 repaints on steady beats outside lookahead, 1 repaint on lookahead flip, 0 repaints inside lookahead window, 0 repaints while hidden behind Tab 1).
  - `src/test/java/com/studio/app/chords/ChordVoicingServiceTest.java` (active-voicing seam refreshes before `changeListeners` run).
  - `src/test/java/com/studio/app/profile/StudioProfileManagerTest.java` (full fretboard round-trip restore inside `StudioSessionGate` without extra MRT pushes; survives Real Loops track switches).
  - `src/test/java/com/studio/app/StudioAppSmokeTest.java` (Tab 2 mounts `FretboardScaleTabPanel` and tracks Real Loops + ChordPulse live).

---

## 3. Architectural Details & Design Decisions Worth Reviewing

### 3.1 Music Theory & Classifier Coupling (`FretboardOverlaySolver`)
- **Slash chords in the corpus:** `corpus_chord_key_pairs.csv` contains non-triad slash chords (`C/D`, `E/F#`, `Eb/C`, `Eb/F`, `F/G`). `ActiveChord.chordTonePitchClasses()` includes `slashBassSemitone`, while `HarmonicNoteClassifier.classify(...)` checks `ChordQualityKind.intervals()`. `FretboardOverlaySolver` delegates all non-chord-tone pitches to `HarmonicNoteClassifier.classify(...)` and promotes `activeChord.containsPitchClass(pc)` to `NoteClass.CHORD_TONE` (styled `EXTENSION` unless root/3rd/5th/7th), keeping every stated chord tone visible in all 5 floor modes.
- **Borrowed chord detection:** Checks whether any `pc` in `activeChord.chordTonePitchClasses()` falls outside `effectiveKey.mode().scaleIntervals()`.
- **Modal `★` Money Note on `KEY_PENTATONIC`:** When `showMoneyNote == true` and `HarmonicNoteClassifier.allowsMoneyStar(effectiveClass)` passes, a modal money note outside the 5-note pentatonic (e.g., Dorian natural `6`, Mixolydian `b7`) still renders as a Rose `◆` (`FloorKind.MONEY_ONLY`) on top of the pentatonic floor, whereas `AVOID_FLICK` money notes (e.g., `A` over `E` major in `B Mixolydian`) are suppressed. In `CHORD_TONES_ONLY`, no extra floor note is added; only an active chord tone that is also the money note receives the Rose outer ring.
- **Clashing static pentatonic tones on borrowed chords:** In `KEY_PENTATONIC` / `HYBRID_BLUES`, a key-pentatonic note that contradicts a borrowed chord tone (e.g., `G` natural in `A Minor Pentatonic` over borrowed `E7` containing `G#`) recedes to `FloorKind.AVOID_PASSING` (tiny hollow ring) rather than rendering at full floor contrast.
- **Pentatonic / CAGED `Box 1..5`:** Anchored to the active key tonic (chord root fallback), mapping Major `Box 1..5` cleanly to its relative minor shape equivalents (`Major Box 1` E-shape = `Minor Box 2`, ..., `Major Box 5` = `Minor Box 1`), picking an octave placement that fits completely inside `[startFret, endFret]` before clamping.

### 3.2 Race-Free Active Voicing Coupling (`ChordVoicingService` ↔ `FretboardScaleTabPanel`)
- `ChordVoicingService.updateActiveConveyor(formChords, activeIndex)` stores the resolved `NOW` card in `AtomicReference<ActiveVoicingState>` (`formChords`, `activeIndex`, `activeIdentity`, `activeVoicing`).
- Every snapshot mutation (`pinOption`, `unpinChord`, `setGlobals`, `loadSnapshot`, `clearAllPins`, etc.) calls `fireChanged()`, which re-resolves `activeVoicingRef` **before** notifying `changeListeners` or `activeVoicingListeners`.
- During live progression advances (`PerformanceCockpitPanel`), `chordsTab.onChordChanged` runs before `fretboardTab.onChordChanged`. Inside `FretboardScaleTabPanel.onActiveVoicingChanged()`, the callback only triggers a refresh when `state.activeIdentity()` matches Tab B's current `activeChord` (pin/unpin/view-mode change on the current chord), avoiding a transient mismatch frame or double repaint when advancing from Chord A to Chord B.

### 3.3 Repaint Gating, Static Cache & Hidden-Tab Skip
- **60 Hz `BeatTickEvent` fast path:** `FretboardScaleTabPanel.onBeatTick(...)` calls O(1), zero-allocation `FretboardOverlaySolver.isLookaheadActive(...)` first and returns immediately whenever the boolean `lookaheadActive` edge has not changed.
- **`FretboardPaintKey`:** Excludes raw `beatFraction` and decimal `beatsUntilChordChange`, ensuring `DynamicFretboardCanvas.setOverlay(...)` skips `repaint()` on duplicate keys.
- **Two-layer Retina cache:** `DynamicFretboardCanvas` caches the static neck/frets/strings/inlays/headers in a `BufferedImage` scaled by `g2.getTransform()` DPI factors, keyed on `(width, height, scaleX100, scaleY100, startFret, endFret)`. Rebuilt only on resize, DPI change, or fret-range change.
- **Hidden-tab gating:** Uses `isDisplayable() && !isShowing()` (rather than bare `!isShowing()`) so headless unit tests without a visible `JFrame` still exercise `FretboardPaintKey` repaints, while in a mounted `JTabbedPane` with Tab 1 selected, Tab 2 skips all repaints and sets `dirtyWhileHidden = true`, flushing once via `HierarchyListener(SHOWING_CHANGED)` when the user clicks Tab 2.

---

## 4. Specific Items for Fable to Scrutinize

1. **Theory & visual semantics on `HYBRID_BLUES` and `KEY_PENTATONIC`:**
   - In `HYBRID_BLUES`, major-family `b3` and minor-family `b5` render as Coral `◇` (`BLUES_GRACE`) and never carry `★` money-note styling; major-family `b7` is suppressed only when the active chord explicitly defines a `maj7` (`seventhInterval == 11`). Confirm no edge-case clashes on altered/borrowed chords.
   - Confirm whether `Box 1..5` open-position vs octave-12 preference (`lowFits` preferred over `rawStart + 12`) feels natural across keys like `E Minor` (`[0, 4]`) and `A Minor` (`Box 4 = [0, 4]`).
2. **Thread & event-ordering edge cases:**
   - Check `ChordVoicingService.fireChanged()` re-solving `resolveConveyorSequence(...)` synchronously under non-EDT callers (e.g., tests or profile load) vs EDT listeners. Currently `solveCache` is `ConcurrentHashMap` and `snapshot` / `activeVoicingRef` are `AtomicReference` — verify there are no subtle lost-update races if `updateActiveConveyor` and `pinOption` ever interleave.
   - Check `FretboardScaleTabPanel.onActiveVoicingChanged()` when two consecutive chords share `(rootSemitone, qualityKind)` with different slash basses (e.g., `D -> D/F#`) — `onChordChanged` still runs immediately afterward, so it self-corrects, though comparing `slashBassSemitone` as well would make the guard exact.
3. **Persistence edge cases:**
   - In `StudioProfileManager.flushPendingAutoSaveBeforeLoad()`, if the user tweaks a fretboard setting and loads a named profile within `< 1.2 s`, the incoming profile intentionally overrides `fretboardView` and writes `last-profile.json` immediately; verify whether any case exists where a failed profile load (missing Real Loop track) could lose a pending `fretboardView` autosave.
   - In `StudioProfileManager.restoreLastSessionAtStartup(false)`, `fretboardViewService.loadSnapshot(snap.fretboardView())` runs inside `sessionGate.beginRestore()`, preserving fretboard settings on startup even when harmonic/MRT restore is off. Confirm that aligns with desired startup behavior.
4. **Future pop-out readiness (`DynamicFretboardCanvas`):**
   - When `DynamicFretboardCanvas` is later reparented from Tab 2 into a floating `JDialog`/`JFrame`, `HierarchyListener(SHOWING_CHANGED)` will fire when it becomes showing in the new window and flush `dirtyWhileHidden`. Check if `staticNeckCache` should also invalidate on `GraphicsConfiguration` monitor-DPI changes (currently keyed by `scaleX100/scaleY100` from live `Graphics2D`, so Retina↔1× monitor drags rebuild automatically on next paint).

---

## 5. Verification Commands

Run the full 4-module test suite:
`mvn -f /Users/farles/git/practice-studio/pom.xml test`

Render a 2× HiDPI Tab B preview screenshot (offline simulator):
`mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all --fretboard --screenshot /tmp/practice_studio_tab_b.png"`

Launch interactive offline simulator to click around Tab B live:
`mvn -f /Users/farles/git/practice-studio/pom.xml -pl studio-app exec:exec -Dstudio.args="--fake-all"`
