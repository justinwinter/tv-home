#!/usr/bin/env bash
# Undo: re-enables every package listed in packages.tsv (a package that was never disabled is left as it is),
# then hands Home back to the stock Google TV home. Safe to run repeatedly.
# Usage: ./restore.sh <TV_IP>:5555
set -u
TV="${1:?usage: ./restore.sh <TV_IP>:5555}"
DIR="$(cd "$(dirname "$0")" && pwd)"
adb connect "$TV" >/dev/null 2>&1
adb -s "$TV" wait-for-device
# Our launcher: stop it being Home, switch off its key helper, give the mic and screensaver back to Google.
adb -s "$TV" shell settings put secure enabled_accessibility_services ''
adb -s "$TV" shell settings put secure accessibility_enabled 0
adb -s "$TV" shell settings delete secure screensaver_components
n=0
for p in $("$DIR/tier.sh" ads tcl apps home voice-screensaver play); do
  if adb -s "$TV" shell pm list packages -d --user 0 | tr -d '\r' | grep -Fqx "package:$p"; then
    echo "enable $p"; adb -s "$TV" shell pm enable --user 0 "$p"; n=$((n+1))
  fi
done
adb -s "$TV" shell cmd role add-role-holder android.app.role.ASSISTANT com.google.android.katniss
adb -s "$TV" shell pm disable-user --user 0 dev.jw.tvhome 2>/dev/null
echo "Re-enabled $n package(s). The stock Google TV home is Home again. Optional: adb -s $TV reboot"
