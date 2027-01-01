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

JAVA_BIN="${STUDIO_DRIVE_JAVA:-}"
if [ -z "$JAVA_BIN" ] && [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
fi
if [ -z "$JAVA_BIN" ] && [ -x /opt/homebrew/opt/openjdk/bin/java ]; then
  JAVA_BIN=/opt/homebrew/opt/openjdk/bin/java
fi
JAVA_BIN="${JAVA_BIN:-java}"

CP_FILE=studio-app/target/drive-run.classpath
if [ "${STUDIO_DRIVE_SKIP_BUILD:-0}" != "1" ] || [ ! -f "$CP_FILE" ]; then
  # Compile the reactor and resolve the runtime classpath in one call. Nothing is installed into ~/.m2:
  # sibling modules resolve to their target/classes directories. Build output goes to stderr.
  # shellcheck disable=SC2086
  mvn ${STUDIO_DRIVE_MVN_FLAGS:--o -q} -pl studio-app -am -DskipTests compile \
    dependency:build-classpath -Dmdep.outputFile=target/drive-run.classpath -Dmdep.includeScope=runtime >&2
fi

GIT_COMMIT="$(git rev-parse --short HEAD 2>/dev/null || echo unknown)"
if ! git diff --quiet HEAD 2>/dev/null; then
  GIT_COMMIT="${GIT_COMMIT}-dirty"
fi

exec "$JAVA_BIN" \
  --enable-native-access=ALL-UNNAMED \
  -Dapple.awt.UIElement=true \
  -Dfm9.log.disableFile=true \
  -Dstudio.drive.git="$GIT_COMMIT" \
  -cp "studio-app/target/classes:$(cat "$CP_FILE")" \
  com.studio.app.drive.DriveScenarioMain "$@"
