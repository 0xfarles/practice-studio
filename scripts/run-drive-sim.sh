#!/usr/bin/env bash
# Open an isolated visible simulator. Close the window to finish.
#   ./scripts/run-drive-sim.sh [--drive-home DIR] [--drive-name NAME]
#   ./scripts/run-drive-sim.sh --freeplay [--max-steps N] [--max-seconds S]
#   ./scripts/run-drive-sim.sh --scenario drive/scenarios/mixer-give-me-space-drums-only.json --keep-audio
# A scenario runs once in the visible window, publishes evidence and closes.
# Java and build overrides are shared with drive-run.sh.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/drive-java.sh

exec "$JAVA_BIN" \
  --illegal-native-access=deny \
  -Dflatlaf.useNativeLibrary=false \
  -Dfm9.log.disableFile=true \
  -Dstudio.drive.git="$GIT_COMMIT" \
  -cp "studio-app/target/classes:$(cat "$CP_FILE")" \
  com.studio.app.StudioApp --drive=sim "$@"
