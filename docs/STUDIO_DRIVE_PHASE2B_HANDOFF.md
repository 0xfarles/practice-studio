# Studio Drive Phase 2B — Implementation & Verification Handoff

January 1, 2027 · branch `studio-drive` · baseline `59e3f2e`

## Summary

Phase 2B implements the hardened loopback MCP endpoint, private `0600` instance discovery registry, lightweight standalone `StdioBridge` (`scripts/studio-drive-mcp.sh`), per-bridge `ClientContext` session ownership with `< 1 s` disconnect hold recovery, the 8 brand-free structured MCP tools (strictly omitting raw pixel capture per Phase 1.1), and full offline unit + end-to-end verification tests.

No changes were made to `MixEngine`, `StudioMixerTabPanel`, `EdtExecutor`, or `HoldCoordinator` internals. All simulation, zero-socket, zero-Drive-classload, and brand-freedom invariants remain intact.

---

## Architecture & Files

### Core MCP Layer (`studio-drive`, `com.studio.drive.mcp.*`, 100% brand-free)
- **`McpCatalog.java`** — Static protocol constants (`serverInfo.name = "studiodrive"`, protocol revisions `2025-11-25`, `2025-06-18`, `2025-03-26`) and the **8** flat-schema brand-free tool definitions (no `oneOf`, `anyOf`, `allOf`, `$ref`, `$defs`, `additionalProperties`, `outputSchema`, or `ui_capture`).
- **`McpDispatcher.java`** — Pure JSON-RPC 2.0 & MCP tool dispatcher backed by `DriveEngine`:
  - Supports `initialize`, `notifications/initialized`, `ping`, `tools/list`, `tools/call`; unknown methods (including `server/discover`) return JSON-RPC `-32601`.
  - Maps the 8 tools (`drive_status`, `fixture_load`, `ui_tree`, `ui_act`, `drive_observe`, `audio_measure`, `drive_sequence`, `scenario_run`), enforces the 200-node cap on `ui_tree`, validates `audio_measure`'s `compareTo` before advancing frames, reuses `ScenarioParser.parseSequence` + `engine.sequence` for `drive_sequence`, restricts `scenario_run` strictly to canonical `.json` files inside `drive/scenarios/` (writing redacted evidence under `<driveHome>/runs/<runId>`), redacts all tool payloads, and drains/attaches `client.drainNotices()` onto every tool response.
- **`InstanceRegistry.java`** — Symlink-safe (`SecureDirectoryStream` + `NOFOLLOW_LINKS` across every component) reader/writer/unlinker for `<driveHome>/instances/<name>.json` with `rwx------` (`0700`) directory permissions, `rw-------` (`0600`) same-directory temp-file + atomic `renameat` writes (`{ name, pid, port, token, instanceId, surface, startedAt }`), and `instanceId`-checked unlinking so a stale shutdown never unlinks a newer instance's file.
- **`DriveHttpEndpoint.java`** — In-app `com.sun.net.httpserver.HttpServer` bound strictly to IPv4 `127.0.0.1` on ephemeral port `0` (`POST /mcp` only), with 32-byte CSPRNG bearer token verified via constant-time `MessageDigest.isEqual`, per-bridge `ClientContext` session tracking (`X-Studio-Drive-Session`), immediate `notifications/session_closed` handling, bounded daemon thread pools (`studio-drive-http-*`, `studio-drive-mcp-worker-*`), and bounded exchange execution (`<= 30 s`).
- **`StdioBridge.java`** — Standalone lightweight stdio JVM speaking line-delimited JSON-RPC 2.0 (`System.out` redirected to `System.err` after capturing `rpcOut` so `stdout` emits only valid JSON-RPC lines; diagnostics strictly to `stderr`). Serves `initialize`, `notifications/initialized`, `ping`, and static `tools/list` even when no simulator is running; returns `isError: true` with `code: "no_instance"` and exact `./scripts/run-drive-sim.sh` launch command for missing files, dead PIDs, or dead ports; forwards `tools/call` over `Proxy.NO_PROXY` loopback HTTP; sends synchronized bounded `notifications/session_closed` on `stdin` EOF and `SIGTERM` so active holds release in `< 1 s`; supports `--drive-home`, `--drive-name`, and `--print-config claude|antigravity`.
- **`DriveEngine.java`** — Three read-only facade helpers added (`instanceId()`, `hasCapture(ClientContext, String)`, `compareCaptures(ClientContext, String, String)`) synchronized under `opLock` without altering any existing engine behavior.

### Application Wiring & CLI (`studio-app`, `scripts/`, `drive/`)
- **`DriveSimFixture.java`** — Race-safe `attachCloseable(AutoCloseable)` executed inside `CockpitShutdown.all(...)` during `shutdownOnEdt()` so window close, `dispose()`, caller `close()`, and `SIGTERM` all stop the endpoint, close sessions, and unlink the matching instance file before teardown returns.
- **`StudioDriveHost.java`** — `startMcpEndpoint(...)` creates, registers, and attaches `DriveHttpEndpoint` cleanly with rollback on failure.
- **`DriveScenarioMain.java`** — Optional `--scenarios <dir>` flag (defaulting to `drive/scenarios`).
- **`DriveSimLauncher.java`** — Starts `DriveHttpEndpoint` **only** for persistent interactive `--drive=sim` windows (`request.scenario() == null`). One-shot `--scenario` runs and `drive-run.sh` remain zero-socket.
- **`scripts/studio-drive-mcp.sh`** — Lightweight offline launcher building only `studio-drive` (`studio-drive/target/drive-mcp.classpath`, build logs redirected to `stderr`) and running `StdioBridge` with `-Djava.awt.headless=true` and `--illegal-native-access=deny`.
- **`drive/README.md`** — Concise launch commands, tool table, and paste-ready Claude Code & Antigravity config instructions.

---

## Security & Isolation Boundaries

| Boundary | Enforcement | Verification |
|---|---|---|
| Loopback binding | Literal IPv4 `127.0.0.1` (`InetAddress.getByAddress`), ephemeral port `0` | `DriveHttpEndpointSecurityTest` + live `lsof` (`127.0.0.1:<port>`, 1 LISTEN row) |
| Path & method lock | Only exact `POST /mcp`; unknown paths -> `404`; `GET`/`DELETE`/`PUT` -> `405` (`Allow: POST`) | `DriveHttpEndpointSecurityTest` |
| CSRF & DNS rebinding | Any `Origin` header -> `403`; missing `Host` -> `400`; wrong/duplicate `Host` (`!= 127.0.0.1:<port>`) -> `403`/`400` | `DriveHttpEndpointSecurityTest` |
| Constant-time auth | 32-byte `SecureRandom` hex token compared via `MessageDigest.isEqual`; missing/wrong -> `401` | `DriveHttpEndpointSecurityTest` |
| Body cap & timeout | `Content-Length > 1 MiB` and chunked streaming `> 1 MiB` (`1,048,577` bytes) -> `413` with `Connection: close`; bounded execution `<= 30 s` (`504` on timeout) | `DriveHttpEndpointSecurityTest` |
| Proxy bypass | `StdioBridge` connects via `Proxy.NO_PROXY` and `setInstanceFollowRedirects(false)` | `StdioBridge.java` |
| Token secrecy | Never written to `ExecutionJournal`, `RunReport`, `EvidenceWriter`, HTTP responses, stdout, or stderr | `DriveHttpEndpointSecurityTest`, `DriveMcpEndToEndTest`, live CLI smoke |
| Discovery file safety | `SecureDirectoryStream` + `NOFOLLOW_LINKS`, `0700` on `instances/`, `0600` temp-file + `renameat`, `instanceId`-checked unlink | `DriveHttpEndpointSecurityTest`, `DriveWindowIT`, live CLI smoke |
| Scenario path guard | Canonical `toRealPath()` containment inside `drive/scenarios/`, rejecting `..`, symlinks, non-`.json`, and `> 1 MiB` | `McpDispatcherTest`, `DriveMcpEndToEndTest` |
| Zero-socket & inert app | Ordinary `StudioApp` loads `0` Drive classes and opens `0` sockets; `drive-run.sh` and `run-drive-sim.sh --scenario` open `0` sockets | `StudioAppSmokeTest` class-load log (`0` matches), `DriveWindowIT`, CLI smoke |
| Omitted raw pixels | `screenshotPolicy: "omitted"`, `ui_capture` absent from tool catalog and refused as `unknown_tool` | `McpDispatcherTest`, `DriveMcpEndToEndTest` |
| Disconnect hold recovery | Synchronized `notifyDisconnect()` sends bounded `notifications/session_closed` on `stdin` EOF and `SIGTERM` (including simultaneous EOF+`SIGTERM` race) | `DriveMcpEndToEndTest` (`< 1 s` on both EOF and `SIGTERM`) |

---

## Verification Results

Executed offline (`-o -Dmaven.repo.local=/Users/farles/.m2/repository`, `-Pdrive-simulation`) on macOS arm64 / OpenJDK 27.0.1.1 using fresh physical disposable directory `/private/tmp/drive-phase2b.jOBFMJbB` (`-Duser.home=... -Djava.io.tmpdir=... -Dfm9.log.disableFile=true`).

| Suite / Check | Result | Details |
|---|---|---|
| Clean offline 7-module reactor (`mvn -o -Pdrive-simulation clean test`) | **504 / 504 passed** | `studio-events` 13, `studio-roulette` 10, `studio-harmonic` 57, `studio-fm9` 205, `studio-mixer` 21, `studio-drive` 105 (incl. `McpDispatcherTest` 3, `DriveHttpEndpointSecurityTest` 3, `StdioBridgeTest` 3, `DriveContractsAreBrandFreeTest` 3, `DrivePackageBoundaryTest` 2), `studio-app` 93 (incl. `DriveMcpEndToEndTest` 3); 0 failures, 0 errors, 0 skips |
| Graphical `DriveWindowIT` (`-Pdrive-simulation -Dtest=DriveWindowIT`) | **32 / 32 passed** | Includes persistent `0600` instance file creation/unlink on `dispose()`/`close()`, zero surviving `studio-*` threads, and zero-socket `--scenario` window replay |
| Inert `StudioAppSmokeTest` (`-Xlog:class+load=info`) | **9 / 9 passed** | **0** `com.studio.drive.*` or `com.studio.app.drive.*` classes loaded across Surefire logs |
| Independent Python verifier (`python3 -B scripts/test-verify-drive-evidence.py`) | **6 / 6 test groups passed** | 28/28 evidence tamper cases rejected, PCM max errors `<= 1.85e-8` |
| CLI `--print-config` (`claude` & `antigravity`) | **Passed** | Valid paste-ready JSON (`mcpServers.studiodrive`), zero touches to `~/.claude.json` or `~/.gemini/...` |
| CLI offline bridge smoke (`scripts/studio-drive-mcp.sh`) | **Passed** | Handshake `2025-11-25`, `ping`, `server/discover` `-32601`, 8 tools in `tools/list` (no `ui_capture`), `tools/call` -> `no_instance` with `./scripts/run-drive-sim.sh`, pure JSON stdout |
| CLI live persistent simulator + bridge + `SIGTERM` smoke | **Passed** | `0700` `instances/`, `0600` `livesmoke.json`, `lsof` confirmed exactly 1 listening socket on `127.0.0.1`, `fixture_load` + `audio_measure` returned all 4 non-silent taps (`model.left`/`right` `-15.01 dB`, `monitor.left`/`right` `-21.01 dB`) with zero token leakage, `SIGTERM` exited `143`, unlinked `livesmoke.json`, and removed `sim-data/` |
| One-shot zero-socket CLI check (`drive-run.sh`, `run-drive-sim.sh --scenario`) | **Passed** | Both exited `0` with zero `instances/` directory created |
| Isolation & port safety | **Passed** | Disposable home sentinels unchanged, real home configs untouched, `lsof` confirmed ports `62422` and `8766` untouched |

No git push was performed.
