#!/usr/bin/env bash
# Generates a verified Markdown user guide directly from a passing isolated simulation run.
# Zero sockets, zero audio/MIDI hardware, zero user data touches.
#
#   ./scripts/drive-guide.sh drive/guides/give-me-space.guide.json --out docs/guides/give-me-space.md --with-images
#
# Run evidence in <drive-home>/runs/<runId>/ remains strictly screenshotPolicy=omitted (zero PNGs).
# Opt-in --with-images writes cropped component-scoped sim PNGs only under <out-dir>/assets/<guideId>/.
# Exit codes: 0 generated, 1 scenario failed, 2 error.
set -euo pipefail
cd "$(dirname "$0")/.."

source scripts/drive-java.sh

exec "$JAVA_BIN" \
  --enable-native-access=ALL-UNNAMED \
  -Dflatlaf.useNativeLibrary=false \
  -Dapple.awt.UIElement=true \
  -Dfm9.log.disableFile=true \
  -Dstudio.drive.git="$GIT_COMMIT" \
  -cp "studio-app/target/classes:$(cat "$CP_FILE")" \
  com.studio.app.drive.DriveGuideMain "$@"
