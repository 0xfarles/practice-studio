#!/usr/bin/env bash
# Runs one Studio Drive scenario from a clean start, in a fresh JVM.
# No model, no network, no window, no audio or MIDI device, and no user data:
# the application is fully simulated under its own directory in .drive/.
#
#   ./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-drums-only.json
#   ./scripts/drive-run.sh drive/scenarios/mixer-give-me-space-depth.json --param depthDb=-6 --keep-audio
#
# Options after the scenario: --param name=value (repeatable), --keep-audio,
# --evidence <dir>, --drive-home <dir>, --fixtures <dir>.
# Exit codes: 0 passed, 1 failed, 2 error, 3 completed without any assertion.
#
# No window is created. The JVM still needs a graphical session, because parts of the application
# cannot be constructed in Java's headless mode; on macOS it runs as a background UI element with
# no Dock icon and does not take focus.
#
# Environment:
#   STUDIO_DRIVE_JAVA        path to the java executable (default: $JAVA_HOME, then Homebrew OpenJDK, then PATH)
#   STUDIO_DRIVE_SKIP_BUILD  set to 1 to reuse the last build and classpath
#   STUDIO_DRIVE_MVN_FLAGS   Maven flags for the build step (default: "-o -q", offline and quiet)
set -euo pipefail
cd "$(dirname "$0")/.."

source scripts/drive-java.sh

exec "$JAVA_BIN" \
  --enable-native-access=ALL-UNNAMED \
  -Dapple.awt.UIElement=true \
  -Dfm9.log.disableFile=true \
  -Dstudio.drive.git="$GIT_COMMIT" \
  -cp "studio-app/target/classes:$(cat "$CP_FILE")" \
  com.studio.app.drive.DriveScenarioMain "$@"
