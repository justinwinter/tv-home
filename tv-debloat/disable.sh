#!/usr/bin/env bash
# Reversible disable of a batch of packages, with a log. Nothing is uninstalled: `pm disable-user --user 0` only.
# Usage: TV=<TV_IP>:5555 ./disable.sh <batch-name> pkg1 pkg2 ...
#   e.g. TV=<TV_IP>:5555 ./disable.sh ads $(./tier.sh ads)
# Every result is appended to disabled.log, which make-restore.sh turns into an undo script.
set -u
: "${TV:?set TV=<TV_IP>:5555}"
DIR="$(cd "$(dirname "$0")" && pwd)"
BATCH="$1"; shift
for p in "$@"; do
  out=$(adb -s "$TV" shell pm disable-user --user 0 "$p" 2>&1 | tr -d '\r')
  echo "$(date +%F' '%T)	$BATCH	$p	$out" | tee -a "$DIR/disabled.log"
done
# A quick look that the TV is still fine: back to Home.
adb -s "$TV" shell input keyevent KEYCODE_HOME
