#!/usr/bin/env bash
# Runs deterministic, bounded Studio Drive freeplay exploration in an isolated offscreen simulator.
# Zero sockets, zero audio/MIDI hardware, zero user data touches.
#
#   ./scripts/drive-freeplay.sh --seed 42 --max-steps 60 --fixture mixer.separated-stems
#   ./scripts/drive-freeplay.sh --seed 7 --max-steps 40 --scope mixer --drive-home .drive
#
# On any stuck state or safety-invariant failure, shrinks the recorded trace via delta debugging
# and writes a minimal v1 scenario candidate strictly under <drive-home>/candidates/.
# Exit codes: 0 clean, 1 failure detected (shrunk if reproducible), 2 error.
set -euo pipefail
cd "$(dirname "$0")/.."

source scripts/drive-java.sh

exec "$JAVA_BIN" \
  --enable-native-access=ALL-UNNAMED \
  -Dapple.awt.UIElement=true \
  -Dfm9.log.disableFile=true \
  -Dstudio.drive.git="$GIT_COMMIT" \
  -cp "studio-app/target/classes:$(cat "$CP_FILE")" \
  com.studio.app.drive.DriveFreeplayMain "$@"
