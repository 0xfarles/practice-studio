#!/usr/bin/env bash
set -euo pipefail

export PATH="/opt/homebrew/bin:$PATH"

echo "Installing com.mrt3:{mrt-core,mrt-ui,guide-lab}..."
(cd /Users/farles/git/mrt3-goose/clients/java && mvn -q install -DskipTests && mvn -q -f guide-lab/pom.xml install -DskipTests)

echo "Installing com.jamdeck:{jam-core,jam-ui}..."
(cd /Users/farles/git/jam-deck && mvn -q install -DskipTests)

echo "Installing com.javabot:{javabot-core,javabot-jamhunter,javabot-cp}..."
(cd /Users/farles/git/javabot && mvn -q -Djavacpp.platform=macosx-arm64 -Djavacpp.platform.custom -Djavacpp.platform.host -pl javabot-cp -am install -DskipTests)

echo "All Phase 1-3 upstream artifacts installed to ~/.m2."
