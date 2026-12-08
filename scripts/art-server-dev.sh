#!/bin/sh
# Serve the phone art picker on this Mac: http://127.0.0.1:8765 (Ctrl-C to stop).
# Same page and server code as the TV; pictures live in a temp folder that is deleted on exit.
# Another port: ART_PORT=8799 scripts/art-server-dev.sh. Open it in a browser, or in Chrome's phone view (devtools, device toolbar) to see the phone layout.
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}"
exec ./gradlew -q --console=plain artServerDev
