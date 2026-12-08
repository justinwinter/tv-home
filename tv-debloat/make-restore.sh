#!/usr/bin/env bash
# Builds RESTORE-TV.sh, a standalone undo script with one explicit `pm enable` line per package in disabled.log,
# so the undo matches exactly what you disabled. Run it after every debloat, and keep the result safe.
DIR="$(cd "$(dirname "$0")" && pwd)"
OUT="$DIR/RESTORE-TV.sh"
{
echo '#!/usr/bin/env bash'
echo '# Undo the debloat: re-enables every package that was disabled and gives Home back to Google TV.'
echo '# Needs adb, the TV on, and Developer options > network/USB debugging on.'
echo '# Usage: ./RESTORE-TV.sh <TV_IP>:5555'
echo 'TV="${1:?usage: ./RESTORE-TV.sh <TV_IP>:5555}"'
echo 'adb connect "$TV"; adb -s "$TV" wait-for-device'
cut -f3 "$DIR/disabled.log" | grep -v '^$' | sort -u | while read -r p; do echo "adb -s \"\$TV\" shell pm enable --user 0 $p"; done
echo '# Home, key helper, screensaver and voice back to stock'
echo 'adb -s "$TV" shell settings put secure enabled_accessibility_services '\'''\'
echo 'adb -s "$TV" shell settings put secure accessibility_enabled 0'
echo 'adb -s "$TV" shell settings delete secure screensaver_components'
echo 'adb -s "$TV" shell cmd role add-role-holder android.app.role.ASSISTANT com.google.android.katniss'
echo 'adb -s "$TV" shell pm disable-user --user 0 dev.jw.tvhome'
echo '# Animations back to normal speed (only matters if they were set to 0)'
echo 'for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb -s "$TV" shell settings put global $k 1; done'
echo 'echo "Done. Optional: adb -s $TV reboot"'
} > "$OUT"; chmod +x "$OUT"; echo "wrote $OUT ($(grep -c 'pm enable' "$OUT") packages)"
