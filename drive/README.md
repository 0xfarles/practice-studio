# Studio Drive

Studio Drive is the optional, in-process automation, deterministic audio verification, and MCP server layer for isolated simulation testing.

- **Simulation only:** No live audio/MIDI devices, no hardware enumeration, no reads or writes to user profiles/settings, and ports `62422` and `8766` remain untouched.
- **Zero-socket by default:** Ordinary app launches load zero `com.studio.drive.*` classes and open zero sockets. One-shot scenario replays (`drive-run.sh` and `run-drive-sim.sh --scenario ...`) also remain zero-socket.
- **Privacy & safety:** Raw Swing pixel capture is omitted (`screenshotPolicy: omitted`). All tree text, state snapshots, journals, and evidence are redacted. The loopback HTTP endpoint binds strictly to `127.0.0.1` on an ephemeral port with a `0600` 32-byte CSPRNG bearer token.

## Launch Commands

### 1. Start an isolated visible simulator (with loopback MCP endpoint)
```sh
./scripts/run-drive-sim.sh
```
Optional flags: `--drive-home <dir>` (default `.drive`), `--drive-name <name>` (default `sim`), `--fixtures <dir>`, `--scenarios <dir>`.

When started without `--scenario`, the simulator binds `POST http://127.0.0.1:<ephemeral>/mcp` and writes its private `0600` discovery record to `.drive/instances/<name>.json`. Closing the window or sending `SIGTERM` releases any active holds, stops the endpoint, unlinks the instance file (only if `instanceId` matches), and deletes the private `sim-data/` root.

### 2. Run a deterministic model-free scenario (zero-socket)
Offscreen:
```sh
./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-drums-only.json
./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-depth.json --param depthDb=-6 --keep-audio
./scripts/drive-run.sh drive/scenarios/groove-play-in-studio.json
./scripts/drive-run.sh drive/scenarios/groove-missing-kit.json
```
Visible window:
```sh
./scripts/run-drive-sim.sh --scenario drive/scenarios/mixer-give-me-space-drums-only.json --keep-audio
./scripts/run-drive-sim.sh --scenario drive/scenarios/groove-play-in-studio.json
```
Exit codes: `0` passed, `1` assertion failed, `2` error, `3` completed without assertions.

### 3. Run the MCP stdio bridge
```sh
./scripts/studio-drive-mcp.sh [--drive-home <dir>] [--drive-name <name>]
```
`stdout` emits strictly single-line JSON-RPC 2.0 messages; build output and diagnostics go to `stderr`. `tools/list` succeeds even when no simulator is running; `tools/call` returns `isError: true` with `code: "no_instance"` and the exact `./scripts/run-drive-sim.sh` launch command.

## MCP Client Configuration

Generate paste-ready configuration blocks without modifying `~/.claude.json` or `~/.gemini/...`:

```sh
./scripts/studio-drive-mcp.sh --print-config claude
./scripts/studio-drive-mcp.sh --print-config antigravity
```

To register directly in Claude Code:
```sh
claude mcp add studiodrive -- "$(pwd)/scripts/studio-drive-mcp.sh"
```

## MCP Tools (`serverInfo.name = "studiodrive"`)

| Tool | Purpose |
|---|---|
| `drive_status` | Mode, surface, clock, active holds and remaining leases, available/loaded fixtures, and permission boundaries (`screenshotPolicy: omitted`). |
| `fixture_load` | Simulation only: load a named fixture from `drive/fixtures/` (for example `mixer.separated-stems`) as domain setup. |
| `ui_tree` | Inspect tagged controls by optional dotted ID prefix; redacted and capped at 200 nodes. |
| `ui_act` | Operate a tagged control through its real Swing listener: `click`, `select`, `set`, `press` (optional `holdMs` lease, 1–60000 ms), `release`, or `release_owned`. |
| `drive_observe` | Read adapter state paths with optional `prefix` or `prefixes` filtering. |
| `audio_measure` | Simulation only: `advance` or `capture` (default) `N` 48 kHz frames returning per-tap `rmsDb`, `peakDb`, `pcmSha256`, and optional `compareTo` delta (`changeDb`, `residualDb`, `bitExact`). |
| `drive_sequence` | Simulation only: run up to 32 v1 steps (and up to 30 s of audio) atomically on the manual clock, releasing owned holds at the end. Refuses `setup.*`. |
| `scenario_run` | Run a reviewed v1 scenario strictly inside `drive/scenarios/` (path traversal and symlinks refused) with optional `params` and `keepAudio`, writing redacted evidence under `<driveHome>/runs/<runId>`. |

Every tool call maps to a per-bridge `ClientContext` on the server and automatically attaches any pending `notices` (such as `lease_expired` or `focus_lost`) on the next response. Closing bridge `stdin` or sending `SIGTERM` notifies the server to close the session and release active holds within `< 1 s`.
