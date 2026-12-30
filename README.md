# Personal Guitar Practice Studio (v2)

Unified, personal **Java 25+ Swing / FlatLaf 3.6** desktop guitar practice cockpit consolidating:

- **MRT3 Live Console** (`com.mrt3:{mrt-core,mrt-ui}:0.1.0-SNAPSHOT` + single-owner `MrtBridgeServer` on `127.0.0.1:62422`)
- **Goose 10s Prompt Roulette** (direct `sqlite-jdbc` WAL access to `mrt3-goose/data/prompt_index.sqlite`, native 48 kHz stereo WAV auditioning, and a managed Python MusicCoCa sidecar on `127.0.0.1:8766`)
- **ChordPulse + Jam Deck Unified Harmonic Bus** (`com.javabot:javabot-cp` on `127.0.0.1:8765` + `com.jamdeck:{jam-core,jam-ui}` with 1-click `.cps` compilation and `nanoTime`-driven 60 Hz playhead sync)

## Modules (Phase 1 Active Reactor)

| Module | Responsibility |
| --- | --- |
| `studio-events` | Pure Java (zero Swing) canonical `ActiveChord`, sealed `StudioEvent`, typed `StudioEventBus`, and `StudioSettings` |
| `studio-roulette` | Direct SQLite WAL sampler/dismissals, native 48 kHz WAV auditioning, port-8766 MusicCoCa sidecar client, `PromptRoulettePanel` |
| `studio-harmonic` | `HarmonicBridgeService`, `JamDeckToCpsAdapter`, `AudiationController`, classpath hygiene guard (zero JCEF/Tesseract) |
| `studio-app` | FlatLaf studio-dark `StudioFrame` (`Performance`, `Prompt Roulette`, `Jam Deck`), `HarmonicHeroPanel`, collapsible `AiProgressionDrawer`, single-owner `MrtBridgeServer` |

*(Phase 2 `studio-fretboard`, Phase 3 `studio-coach`, and Phase 4 deferred `studio-fm9` join sequentially.)*

## Local Port Allocation

- **`8765`** — ChordPulse `cpapi.dll` HTTP API
- **`62422`** — Single-owner `MrtBridgeServer` for Hello A2A
- **`8766`** — Managed Python MusicCoCa encoder sidecar (`scripts/prompt_roulette.py serve`)

## Quickstart

```sh
# 1. Refresh upstream ~/.m2 snapshots (only needed after editing mrt3-goose, jam-deck, or javabot)
/Users/farles/git/practice-studio/scripts/install-upstreams.sh

# 2. Run all unit & integration tests offline
cd /Users/farles/git/practice-studio && mvn clean test

# 3. Launch offline simulator mode (no ChordPulse or Hello A2A needed)
/Users/farles/git/practice-studio/scripts/run-fake.sh

# 4. Launch live studio (starts MrtBridgeServer on :62422; open Hello A2A & ChordPulse after)
/Users/farles/git/practice-studio/scripts/run-studio.sh
```
