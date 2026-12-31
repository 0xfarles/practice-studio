# FM9 Conversation & Config Persistence — Implementation Plan

> **Status:** Planned & locked (decisions D1–D3 approved; tabled for future implementation).
> **Prerequisite Context:** Compatible with the `studio-fm9` `6×14` Grid Workbench and the **Live Processing & Thinking Stream Card Pane** (`Fm9StreamEvent`, `Fm9ProcessingStreamPanel`, `Trace` peek).

## Goal Description

Add durable conversation and configuration persistence to the Practice Studio FM9 Workbench so every Ask exchange, Plan proposal, applied rig state, and manual rig bookmark is saved locally and can be recalled and safely applied at any future time from both **Tab 5 (`FM9 Rig`)** and **Tab 1 (`FM9 Tone Drawer`)**.

### Locked Design Decisions

| # | Decision | Locked Behavior |
|---|---|---|
| **D1** | **Recall Apply UX** | **Stage-first Human-in-Command:** Clicking any historical config never transmits SysEx immediately. It reads the live FM9, computes the diff against the currently loaded rig, stages the review card + `6×14` `Diff Overlay` (with `Fm9PlanBaseline` staleness checking), and transmits only on explicit **`✓ Confirm & Send (⌘Enter)`** with `Undo` auto-armed. |
| **D2** | **Dual-Layer Config Storage** | Every planned turn stores its **Plan Recipe** (`rawActionsJson`) immediately at plan time — even if discarded or unapplied (`Review Plan`, zero LLM tokens). Every verified applied turn *also* stores its **Exact Post-Apply Hardware Snapshot** (`Fm9RigProfileSnapshot`, full `6×14` grid + cables + all 4 channels `wire16`) captured from the post-apply readback (`Restore Exact Rig`). |
| **D3** | **Startup & Follow-Up Context** | On app launch (live mode), automatically reopen the **most recent conversation** (with `+ New` to start a fresh thread cleanly). Follow-up `Plan` prompts receive a compact summary of the last 4 turns of the active conversation so recalled threads can be continued naturally. |

---

## Architecture Overview

```mermaid
flowchart TD
    A["User prompt in Tab 5 or Tab 1"] --> B{"Ask or Plan?"}
    B -->|"Ask"| C["bridge.chat(chatHistory, streamListener)"]
    C --> D["Append USER_ASK + ASSISTANT_ASK turns -> async atomic save"]
    B -->|"Plan"| E["bridge.plan(prompt, wholeRig, recentContext, streamListener)"]
    E --> F["Append PLAN_PROPOSAL turn (rawActionsJson, status=PROPOSED) -> async atomic save"]
    F --> G{"Human Review on Diff Overlay"}
    G -->|"Discard"| H["Mark turn status=DISCARDED (rawActionsJson retained!) -> save"]
    G -->|"Confirm & Send"| I["bridge.applyPlan(prop) + post-apply StateBundle"]
    I -->|"ok=true"| J["Write snapshots/<turnId>.rig.json + mark turn APPLIED -> save"]
    I -->|"ok=false"| K["Mark turn FAILED + append APPLY_RESULT -> save"]

    L["Future session: Recall conversation"] --> M["Load <id>.conv.json -> restore turns + chatHistory"]
    M --> N{"User clicks historical config card"}
    N -->|"Review Plan"| O["worker: bridge.replayPlanJson(summary, rawActionsJson, wholeRig) (0 LLM)"]
    O --> P["Stage fresh Fm9PlanProposal -> Diff Overlay + Review Card"]
    N -->|"Restore Exact Rig"| Q["worker: load snapshots/<id>.rig.json -> firmware & grid check"]
    Q --> R["Stage Fm9StagedSnapshot -> Diff Overlay + Review Card"]
    P --> S["Confirm & Send (⌘Enter) -> auto-arm Undo -> volatile edit buffer"]
    R --> S
```

### On-Disk Storage Layout

Stored under `profileRoot.resolve("fm9-conversations")` (`~/.practice-studio/fm9-conversations/` in live mode, isolated temp directory in `fakeAudioMode` and tests):

```text
~/.practice-studio/fm9-conversations/
├── index.json                       # Lightweight Fm9ConversationSummary list (instant picker load)
├── <conversationId>.conv.json       # Full conversation JSON (~3-10 KB, atomic temp+rename)
└── snapshots/
    └── <snapshotId>.rig.json        # Immutable Fm9RigProfileSnapshot (~25 KB, lazy-loaded)
```

> **Why separate `snapshots/<snapshotId>.rig.json` files?**
> Keeping the 4-channel `wire16` arrays (`~25 KB` per applied snapshot) outside `<conversationId>.conv.json` guarantees every conversational turn auto-saves atomically in `< 2 ms` on a dedicated daemon I/O thread without ever stalling the EDT or MIDI worker, while `index.json` lets the History picker open instantaneously even with hundreds of saved conversations.

> **Volatile Edit Buffer & Shunt Safety Invariant:**
> Recalling either a Plan Recipe or an Exact Rig Snapshot remains 100% edit-buffer-only (`Fm9WireGuard` hard-blocks `0x01 0x26` flash `STORE`, `0x19`, `GLOBAL`, truncated `0x30`/`0x32`, and unsafe `> 1024` IDs). Exact snapshots validate firmware equality (`saved.firmwareVersion() == live.firmwareVersion()`) and `hasUsableGrid()` before staging; if a snapshot saved from a multi-shunt preset (e.g., `017 AC-20 Deluxe`) is recalled onto a different zero-shunt preset, `Fm9DeviceClient` reports any uncreatable-shunt mismatch cleanly without corrupting the grid, whereas Plan Recipes re-solved through the shunt-free `Fm9GridLayoutSolver` build cleanly on any preset.

> **Integration Notes with Live Processing & Thinking Stream (Already Implemented):**
> - Both `Fm9ToneChatPanel` and `Fm9ToneDrawer` already use a `CardLayout` with `"TRANSCRIPT"` and `"PROCESSING"` (plus `"REVIEW"` in `Fm9ToneChatPanel`). Mounting `Fm9ConversationFeedPanel` inside the `"TRANSCRIPT"` card preserves live streaming and `Trace` peek cleanly with zero layout conflict.
> - Saved conversation turns persist only normal final outputs (never transient streaming tokens or failed repair attempts).
> - Zero-LLM recalled plans (`stageSavedPlanAsync`) and recalled snapshots (`stageSavedSnapshotAsync`) clear `stagedPlanTrace` so the Review Card's `Trace` button stays hidden when no LLM call produced the staged review.
> - Browsing, searching, pinning, renaming, deleting, and opening saved conversations work 100% offline even when the FM9 is unplugged; only `Review Plan`, `Restore Exact Rig`, and `★ Save Rig` disable with a `"Connect FM9 to preview & apply"` tooltip while unplugged.

---

## Proposed Changes

### Component 1: Conversation & Snapshot Persistence Layer (`studio-fm9`, package `com.studio.fm9.history`)

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/history/Fm9ConversationModels.java`
Pure Jackson-annotated immutable records (`@JsonIgnoreProperties(ignoreUnknown = true)`):

```java
public enum Fm9TurnKind {
    USER_ASK,
    ASSISTANT_ASK,
    PLAN_PROPOSAL,
    APPLY_RESULT,
    SNAPSHOT_BOOKMARK,
    SYSTEM_NOTE
}

public enum Fm9PlanStatus {
    PROPOSED,
    APPLIED,
    DISCARDED,
    FAILED
}

@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9SavedPlanRecord(
        String prompt,
        boolean wholeRig,
        String summary,
        String planDigest,
        Integer expectedPreset,
        String presetName,
        String firmwareVersion,
        String rawActionsJson,
        List<String> actionLines,
        String gridDiffSummary,
        double estimatedCpuPct,
        Fm9PlanStatus status,
        String snapshotId
) { ... }

@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9ConversationTurn(
        String turnId,
        long timestampEpochMs,
        Fm9TurnKind kind,
        String text,
        Fm9SavedPlanRecord savedPlan,
        String snapshotId,
        String snapshotSummary
) { ... }

@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9ConversationRecord(
        int schemaVersion,
        String conversationId,
        String title,
        long createdAtEpochMs,
        long updatedAtEpochMs,
        boolean pinned,
        String lastPresetTitle,
        List<ChatMessage> chatHistory,
        List<Fm9ConversationTurn> turns
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;
    ...
}

@JsonIgnoreProperties(ignoreUnknown = true)
public record Fm9ConversationSummary(
        String conversationId,
        String title,
        long createdAtEpochMs,
        long updatedAtEpochMs,
        boolean pinned,
        String lastPresetTitle,
        int turnCount,
        int planCount,
        int appliedCount,
        String previewPrompt
) { ... }
```

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/history/Fm9ConversationStore.java`
Thread-safe atomic JSON repository following the atomic write pattern of `studio-app/src/main/java/com/studio/app/profile/StudioProfileStore.java`:
- `Fm9ConversationStore(Path rootDir)` — initializes `rootDir`, `snapshotsDir = rootDir.resolve("snapshots")`, `indexFile = rootDir.resolve("index.json")`.
- `synchronized List<Fm9ConversationSummary> listSummaries()` — reads `index.json`; if missing or corrupt, rebuilds by scanning `*.conv.json`. Sorted `pinned` desc, then `updatedAtEpochMs` desc.
- `synchronized Optional<Fm9ConversationRecord> loadConversation(String conversationId)` — reads `<sanitizedId>.conv.json` safely (never throws on corrupt files; logs warning).
- `synchronized Optional<Fm9ConversationRecord> loadMostRecentConversation()` — loads the first non-empty entry from `listSummaries()`.
- `synchronized void saveConversation(Fm9ConversationRecord record)` — atomic temp-file + `ATOMIC_MOVE` write of `<id>.conv.json` and updated `index.json`.
- `synchronized void saveSnapshot(String snapshotId, Fm9RigProfileSnapshot snapshot)` / `synchronized Optional<Fm9RigProfileSnapshot> loadSnapshot(String snapshotId)` — atomic read/write under `snapshots/<snapshotId>.rig.json`.
- `synchronized boolean deleteConversation(String conversationId)` — deletes `<id>.conv.json`, updates `index.json`, and deletes all `snapshots/<snapshotId>.rig.json` files referenced solely by that conversation.
- `synchronized Optional<Fm9ConversationRecord> renameConversation(String conversationId, String newTitle)` & `setPinned(String conversationId, boolean pinned)`.
- Validates `conversationId` / `snapshotId` strictly (`[a-zA-Z0-9_-]+`) to prevent path traversal.

---

### Component 2: Zero-LLM Plan Recipe Replay & Follow-Up Thread Context (`studio-fm9`)

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/Fm9ToneService.java`
Add backward-compatible default overloads stacking cleanly with the existing `Consumer<Fm9StreamEvent>` streaming overload:
```java
/** Plans with optional compact recent conversation turns and live stream listener. */
default Fm9PlanProposal plan(
        String prompt,
        boolean wholeRig,
        List<ChatMessage> priorContext,
        Consumer<Fm9StreamEvent> streamListener
) {
    return plan(prompt, wholeRig, streamListener);
}

/**
 * Deterministically re-validates a saved {@code rawActionsJson} plan recipe against the live FM9
 * (zero LLM call), returning a fresh {@link Fm9PlanProposal} with live diff and baseline.
 */
default Fm9PlanProposal replayPlanJson(String summary, String rawActionsJson, boolean wholeRig) {
    return new Fm9PlanProposal(false, summary, "", wholeRig, null, List.of(), List.of(),
            rawActionsJson, "Plan replay is unavailable for this FM9 service.");
}
```

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/planner/Fm9ContextBuilder.java`
Add overload `buildPlanSystemPrompt(FullRigSnapshot rig, String userPrompt, boolean wholeRig, List<InspectRequest> extraInspections, List<ChatMessage> priorContext)`:
- Keeps the existing 4-arg method delegating with `List.of()`.
- When `priorContext` is non-empty, appends a compact `=== RECENT CONVERSATION CONTEXT ===` section (last 4 messages, each trimmed to `<= 280` chars, total budget `<= 1,200` chars) right before the live hardware state so follow-up plan requests in a recalled thread understand prior choices without crowding out Tier 1 / Tier 2 parameter bounds.

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/NativeFm9ToneEngine.java`
1. Delegate `plan(prompt, wholeRig, streamListener)` → `plan(prompt, wholeRig, List.of(), streamListener)` and pass `priorContext` into `contextBuilder.buildPlanSystemPrompt(...)` for both Pass 1 and Pass 2 inspect bounces.
2. Implement `replayPlanJson(String summary, String rawActionsJson, boolean wholeRig)`:
   - Reads fresh `FullRigSnapshot rig = deviceClient.readFullRigSnapshot()` (returns clear error if unplugged/unreadable).
   - Builds synthetic JSON envelope `{"summary": <escaped>, "inspect_requests": [], "actions": <rawActionsJson>}` and parses via `Fm9PlanCodec.parse(...)`.
   - Validates via `Fm9PlanValidator.validate(spec, rig, catalog)` (0 LLM calls, `< 5 ms`).
   - Returns a fresh `Fm9PlanProposal` with live `targetGrid`, live `gridDiff`, `estimatedCpuPct`, and `Fm9PlanBaseline.capture(rig, catalog, effectIdsWrittenBy(validated.actions()))`.
   - Logs `[FM9-REPLAY]` via `Fm9DiagnosticLog`.

---

### Component 3: Shared Workbench Controller & Unified Snapshot Staging (`studio-fm9`)

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/Fm9Models.java`
Add a lightweight immutable record for staging a recalled `Fm9RigProfileSnapshot` through the exact same review/diff/staleness pipeline as `Fm9PlanProposal`:
```java
public record Fm9StagedSnapshot(
        String snapshotId,
        String label,
        Fm9RigProfileSnapshot snapshot,
        Fm9GridModel targetGrid,
        Fm9GridDiff gridDiff,
        double estimatedCpuPct,
        Fm9PlanBaseline baseline
) {
    public Optional<String> driftAgainst(FullRigSnapshot live, Fm9UnifiedCatalog catalog) {
        return baseline == null ? Optional.empty() : baseline.driftAgainst(live, catalog);
    }
}
```
`Fm9PlanProposal`'s existing record signature stays **100% untouched** (zero ripple across existing tests).

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9WorkbenchController.java`
Keep the existing 5-arg constructor delegating to a new 6-arg constructor with `@Nullable Fm9ConversationStore conversationStore`:

1. **Dedicated Background Persistence Executor:**
   - Single daemon thread `"studio-fm9-history-io"` for non-blocking `saveConversation` / `saveSnapshot` writes; flushed cleanly inside `close()` before terminating.
2. **Active Conversation State (EDT-owned, synced to both Tab 5 & Tab 1):**
   - `activeConversationId`, `activeConversationTitle`, `activeConversationCreatedAt`, `activeConversationPinned`, `List<Fm9ConversationTurn> turns`, `List<Fm9ConversationSummary> savedConversations`, `String stagedPlanTurnId`.
   - `transcriptText()` remains intact and renders `turns` into the same plain-text format expected by all existing tests (`Fm9GridUiTest`, `Fm9StagedPlanGuardTest`, `Fm9WorkbenchControllerTest`, `Fm9LiveStreamingUiTest`).
   - Auto-titles a fresh conversation on the first user Ask or Plan prompt (trimmed to ~48 chars).
3. **Dual Staging Unification (`pendingProposal` OR `pendingSnapshot`):**
   - Staging a plan clears `pendingSnapshot`; staging a snapshot clears `pendingProposal` and `stagedPlanTrace`.
   - Shared accessors so all UI consumers work seamlessly for both:
     - `pendingSnapshot()` (new getter)
     - `isPlanStaged()` → `pendingProposal != null || pendingSnapshot != null`
     - `hasStagedReview()` → `(pendingProposal != null && pendingProposal.ok()) || pendingSnapshot != null`
     - `proposedGrid()` → returns `pendingProposal.targetGrid()` or `pendingSnapshot.targetGrid()` or `liveGrid`
     - `pendingGridDiff()` → returns diff for whichever is staged
     - `stagedEstimatedCpuPct()` → returns `pendingProposal.estimatedCpuPct()` or `pendingSnapshot.estimatedCpuPct()`
     - `pendingPlanStaleReason()` → checks `pendingProposal` or `pendingSnapshot` baseline against live `fullSnapshot`
     - `canConfirmPendingPlan()` → works for both valid `pendingProposal` and `pendingSnapshot`
     - `manualEditBlockedReason()` → blocks direct edits whenever `isPlanStaged()` is true
     - `discardPendingPlan(String message)` → clears `pendingProposal`, `pendingSnapshot`, and `stagedPlanTrace`; if `stagedPlanTurnId` was `PROPOSED`, updates its turn status to `DISCARDED` and saves.
     - `confirmPendingPlanAsync()`:
       - If `pendingProposal != null`: runs `bridge.applyPlan(prop)`. On `report.ok()` and connected post-apply `bundle.fullSnapshot()`, builds `Fm9RigProfileSnapshot` from `bundle.fullSnapshot()` (zero extra MIDI read), saves to `snapshots/<turnId>.rig.json`, updates that turn's status to `APPLIED` + `snapshotId`, appends `APPLY_RESULT`, and saves conversation. On failure, marks `FAILED` and saves.
       - If `pendingSnapshot != null`: re-checks live baseline drift on worker (refusing cleanly if drifted before sending anything), then runs `applyProfileSnapshotOnWorker(api, staged.snapshot())`, clears `pendingSnapshot`, appends `APPLY_RESULT`, and saves conversation.
4. **Recall & Conversation Management Methods:**
   - `loadMostRecentConversationOnStartup()` — loads the latest saved conversation (if any) and populates `savedConversations` index.
   - `startNewConversation()` — discards any staged review, clears `chatHistory`, `stagedPlanTrace`, and `turns`, allocates a new `conversationId` (not written to disk until the first real turn so empty threads never clutter history).
   - `openConversationAsync(String conversationId)` — loads `<id>.conv.json` on `ioExecutor`, restores `turns` & `chatHistory` on EDT, discards any staged review from the previous conversation, notifies listeners.
   - `renameConversationAsync(String conversationId, String newTitle)`, `togglePinConversationAsync(String conversationId)`, `deleteConversationAsync(String conversationId)`.
   - `bookmarkCurrentRigAsync(String label)` — captures live `Fm9RigProfileSnapshot` on `worker`, persists `snapshots/<turnId>.rig.json`, appends a `SNAPSHOT_BOOKMARK` turn into the active conversation.
   - `stageSavedPlanAsync(String turnId)` — finds the `Fm9SavedPlanRecord` for `turnId`, runs `bridge.replayPlanJson(...)` on `worker` (0 LLM tokens), clears `stagedPlanTrace`, stages `pendingProposal` (triggering `Diff Overlay` + Review Card) or logs clear incompatibility details if a surgical recipe doesn't match the currently loaded preset.
   - `stageSavedSnapshotAsync(String snapshotId, String displayLabel)` — loads `Fm9RigProfileSnapshot` from store + reads fresh `FullRigSnapshot` on `worker`, validates `hasUsableGrid()` and firmware version match, computes `Fm9GridModel targetGrid`, `Fm9GridDiff`, `estimatedCpuPct`, and `Fm9PlanBaseline`, clears `stagedPlanTrace`, and stages `pendingSnapshot` (triggering `Diff Overlay` + Review Card).
5. **Follow-Up Plan Context:**
   - `submitPlanAsync(String rawPrompt)` passes compact recent turns (derived from the last 4 `USER_ASK`, `ASSISTANT_ASK`, and `PLAN_PROPOSAL` turns) into `bridge.plan(effectivePrompt, wholeRig, recentContext, listener)`.

---

### Component 4: Interactive Conversation History & Config Recall UI (`studio-fm9`)

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9ConversationFeedPanel.java`
Scrollable FlatDarkLaf card feed shared by both Tab 5 (`Fm9ToneChatPanel`, full mode) and Tab 1 (`Fm9ToneDrawer`, compact mode):
- **Turn Card Types:**
  - `USER_ASK` / `ASSISTANT_ASK`: clean dark-elevated prose card using non-editable wrapped `JTextArea` (copy/paste friendly, 2× HiDPI crisp).
  - `PLAN_PROPOSAL`: accented card displaying:
    - Top row: prompt label (`Whole Rig` or `Tweak`), relative/clock timestamp, and colored status pill (`APPLIED ✓` teal, `PROPOSED` amber, `DISCARDED` muted, `FAILED ⚠` red).
    - Body: plan summary + grid-diff / CPU metadata pill (`+1 blk, -6 blk, ⇄6 moved · CPU ~48%`).
    - Collapsible action list toggle (`▸ Show N actions` / `▾ Hide actions`) so long plans stay scannable.
    - Action button row:
      - **`Review Plan`** → calls `controller.stageSavedPlanAsync(turn.turnId())` (disabled while busy or FM9 unplugged).
      - **`Restore Exact Rig`** (present whenever `savedPlan.snapshotId() != null`) → calls `controller.stageSavedSnapshotAsync(savedPlan.snapshotId(), label)`.
  - `SNAPSHOT_BOOKMARK`: teal-accented bookmark card showing title, preset/block count, timestamp, and **`Preview & Restore`** button.
  - `APPLY_RESULT` / `SYSTEM_NOTE`: compact status strip (teal `✓` or amber `⚠`).
- **Rebuild Optimization:** Tracks a lightweight turn-version fingerprint so 2-second FM9 polling ticks never recreate or reset scroll position of the card feed.

#### `[NEW]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9ConversationHistoryDialog.java`
Searchable FlatDarkLaf modal dialog opened from the conversation header bar:
- Live search field filtering by conversation title, preset name, and prompt preview.
- Custom cell renderer showing `★` pin state, title, preset pill, `"3 plans · 2 snapshots"`, and formatted timestamp.
- Toolbar actions: **Open**, **Pin / Unpin**, **Rename**, **Delete** (with confirmation), **+ New Chat**.

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/ui/Fm9ToneChatPanel.java`
- Add a slim top **Conversation Bar** above the quick chips:
  - `▾ <Active Conversation Title>` button (opens `Fm9ConversationHistoryDialog`, tooltip shows preset + saved count).
  - `+ New` button (`controller.startNewConversation()`).
  - `★ Save Rig` button (prompts optional short label defaulting to preset + timestamp → `controller.bookmarkCurrentRigAsync(label)`).
- Mount `Fm9ConversationFeedPanel` inside the `"TRANSCRIPT"` card of `centerCardPanel` (leaving `"PROCESSING"` and `"REVIEW"` cards intact).
- Update the `"REVIEW"` card & `⌘Enter` handler to render either `controller.pendingProposal()` via `formatProposalReview(...)` OR `controller.pendingSnapshot()` via new `formatSnapshotReview(Fm9StagedSnapshot, String staleReason)`.

#### `[MODIFY]` `studio-fm9/src/main/java/com/studio/fm9/Fm9ToneDrawer.java`
- Add compact `History ▾` + `+ New` controls in the drawer header.
- Replace the flat `transcript` `JTextArea` inside the `"TRANSCRIPT"` card with compact-mode `Fm9ConversationFeedPanel` (retaining `transcriptText()` delegating to `controller.transcriptText()` for existing tests, and keeping the `"PROCESSING"` card intact).
- Update `reviewCard` visibility and `⌘Enter` handler to support both `pendingProposal` and `pendingSnapshot`.

#### `[MODIFY]` `Fm9RigTabPanel.java`, `Fm9GridCanvas.java`, `Fm9BlockInspectorPanel.java`, `Fm9MiniChainBar.java`
Update staged-review checks across all four components (`studio-fm9/src/main/java/com/studio/fm9/ui/`) so staging an `Fm9StagedSnapshot` behaves identically to staging an `Fm9PlanProposal`:
- `Fm9RigTabPanel`: auto-switches to `ViewMode.DIFF_OVERLAY` when `controller.hasStagedReview()` transitions to a new staged object (`pendingProposal` or `pendingSnapshot`), updates CPU pill from `controller.stagedEstimatedCpuPct()`, enables `Proposed` / `Diff Overlay` toggles, and snaps back to `LIVE` when cleared.
- `Fm9GridCanvas`: check `controller.hasStagedReview()` (so `PROPOSED` and `DIFF_OVERLAY` render staged snapshots with `+NEW`, `-DEL`, `⇄MOVE`, and dashed cables).
- `Fm9BlockInspectorPanel`: handle `pendingProposal == null` gracefully (zero modified-param badges when previewing a raw snapshot, while showing proposed grid block details).
- `Fm9MiniChainBar`: use `controller.hasStagedReview()` and `controller.pendingGridDiff()`.

---

### Component 5: Application Wiring (`studio-app`)

#### `[MODIFY]` `studio-app/src/main/java/com/studio/app/StudioApp.java`
- Compute `profileRoot` before creating `fm9Controller`, and instantiate:
  ```java
  Fm9ConversationStore fm9ConversationStore = new Fm9ConversationStore(profileRoot.resolve("fm9-conversations"));
  ```
- Pass `fm9ConversationStore` to `new Fm9WorkbenchController(...)`.
- In live mode (`!fakeAudioMode`), invoke `fm9Controller.loadMostRecentConversationOnStartup()` right after creating `fm9Controller`.

---

## Verification Plan

### Automated Tests (100% Offline via `SimFm9MidiTransport`)

1. **`[NEW]` `studio-fm9/src/test/java/com/studio/fm9/history/Fm9ConversationStoreTest.java`:**
   - Atomic save/load round-trip of `Fm9ConversationRecord` and `Fm9RigProfileSnapshot`.
   - `index.json` ordering (pinned conversations first, then `updatedAtEpochMs` descending) and automatic index rebuild if `index.json` is deleted or corrupted.
   - Rename, pin/unpin, path-traversal ID rejection, and automatic cleanup of orphaned `snapshots/<id>.rig.json` files when deleting a conversation.
2. **`[NEW]` `studio-fm9/src/test/java/com/studio/fm9/history/Fm9ConversationRecallSimTest.java`:**
   - End-to-end headless tests against `SimFm9MidiTransport` (`loadPackedZeroShuntPreset018()` + `setStrictFm9SingleShunt(true)`):
     - **Persist & Reopen across simulated restart:** Run Plan A (applied → captures snapshot A) and Plan B (discarded → recipe only), close controller, construct a new `Fm9WorkbenchController` against the same temp `Fm9ConversationStore`, call `loadMostRecentConversationOnStartup()`, verify all turns, statuses (`APPLIED` / `DISCARDED`), and `chatHistory` restored.
     - **Zero-LLM Recipe Recall:** Invoke `stageSavedPlanAsync(planB.turnId)` using a null/throwing LLM client (proving 0 LLM calls), verify fresh `Fm9PlanProposal` + `Diff Overlay` + `Confirm & Send` applies cleanly to `SimFm9MidiTransport` and arms `Undo` (with `hasStagedPlanTrace() == false`).
     - **Exact Snapshot Recall + Staleness Guard + Undo:** Invoke `stageSavedSnapshotAsync(planA.snapshotId)` → verify `Fm9StagedSnapshot` sets `isPlanStaged() == true`, populates `proposedGrid()` / `pendingGridDiff()`, detects staleness if a scene/grid change occurs before Confirm, restores exact `6×14` + 4-channel `wire16` state on Confirm, and reverts cleanly on `Undo`.
     - **Incompatible Surgical Recipe:** Replay a surgical tweak targeting a block missing on a different loaded preset → verify clear blocking errors, zero SysEx transmitted, and live rig untouched.
     - **Manual Bookmark (`★ Save Rig`)** + **Follow-up Plan Context** (asserting compact prior-turn context reaches the LLM system prompt).
3. **Full Regression Suite:**
   ```bash
   mvn -o -Daether.syncContext.named.factory=noop -pl studio-events,studio-fm9,studio-app test
   ```

### Manual Verification (Live FM9 FW 13.00)
1. Launch `./scripts/run-studio.sh`, open Tab 5 (`FM9 Rig`), request two different tone plans (apply #1, discard #2), and click `★ Save Rig` to bookmark a manual tweak.
2. Quit and relaunch `./scripts/run-studio.sh`: confirm the most recent conversation reopens automatically with Turn #1 marked `APPLIED ✓` (`Review Plan` + `Restore Exact Rig`), Turn #2 marked `DISCARDED` (`Review Plan`), and the bookmark card (`Preview & Restore`).
3. Click **`Review Plan`** on Turn #2 → verify instant `Diff Overlay` with zero LLM wait, confirm (`⌘Enter`) on live FM9, then click **`Restore Exact Rig`** on Turn #1 → verify `Diff Overlay` + `⌘Enter` snaps back to Turn #1's exact rig and `Undo` reverses it cleanly.
4. Click `+ New`, run a second conversation, open the `▾` History dialog, filter/pin/rename/switch back to conversation #1, and verify both Tab 1 drawer and Tab 5 workbench stay in sync.
