# Shared offline build and Java selection for the two simulator entry points.
# Source from the repository root with set -euo pipefail.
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
  mvn -o ${STUDIO_DRIVE_MVN_FLAGS:--q} -pl studio-app -am -DskipTests compile \
    dependency:build-classpath -Dmdep.outputFile=target/drive-run.classpath -Dmdep.includeScope=runtime >&2
fi

GIT_COMMIT="$(git rev-parse --short HEAD 2>/dev/null || echo unknown)"
if ! git diff --quiet HEAD 2>/dev/null; then
  GIT_COMMIT="${GIT_COMMIT}-dirty"
fi
