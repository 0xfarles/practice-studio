#!/usr/bin/env bash
# Launch the Studio Drive stdio MCP bridge (or print paste-ready client config).
#   ./scripts/studio-drive-mcp.sh [--drive-home DIR] [--drive-name NAME]
#   ./scripts/studio-drive-mcp.sh --print-config claude|antigravity
#
# Stdout emits strictly valid JSON-RPC 2.0 lines (or JSON config for --print-config).
# Build output and bridge diagnostics go strictly to stderr.
set -euo pipefail
REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SCRIPT_PATH="$REPO_ROOT/scripts/studio-drive-mcp.sh"
cd "$REPO_ROOT"

JAVA_BIN="${STUDIO_DRIVE_JAVA:-}"
if [ -z "$JAVA_BIN" ] && [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
fi
if [ -z "$JAVA_BIN" ] && [ -x /opt/homebrew/opt/openjdk/bin/java ]; then
  JAVA_BIN=/opt/homebrew/opt/openjdk/bin/java
fi
JAVA_BIN="${JAVA_BIN:-java}"

CP_FILE=studio-drive/target/drive-mcp.classpath
if [ "${STUDIO_DRIVE_SKIP_BUILD:-0}" != "1" ] || [ ! -f "$CP_FILE" ] || [ ! -d studio-drive/target/classes ]; then
  # Build only studio-drive so bridge startup stays lightweight; all Maven logs go to stderr.
  # shellcheck disable=SC2086
  mvn -o ${STUDIO_DRIVE_MVN_FLAGS:--q} -pl studio-drive -DskipTests compile \
    dependency:build-classpath -Dmdep.outputFile=target/drive-mcp.classpath -Dmdep.includeScope=runtime >&2
fi

exec "$JAVA_BIN" \
  --illegal-native-access=deny \
  -Djava.awt.headless=true \
  -Dfm9.log.disableFile=true \
  -Dstudio.drive.mcp.script="$SCRIPT_PATH" \
  -cp "studio-drive/target/classes:$(cat "$CP_FILE")" \
  com.studio.drive.mcp.StdioBridge "$@"
