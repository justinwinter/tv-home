#!/bin/sh
# Builds the release launcher, installs it over the current one and compiles it ahead of time.
# Usage: TV=<TV_IP>:5555 scripts/install-tv.sh
# Why: a debuggable or uncompiled build runs interpreted on the TV's 32-bit CPU and every key is about
# twice as slow (bench 05 vs 06). `adb install` doesn't apply the APK's baseline profile; the app's
# profile installer writes it a few seconds after launch, and only then does a compile use it.
# Undo: install the debug APK the same way (adb install -r app/build/outputs/apk/debug/app-debug.apk).
set -eu
: "${TV:?set TV=<TV_IP>:5555}"
cd "$(dirname "$0")/.."
./gradlew -q assembleRelease
adb -s "$TV" install -r app/build/outputs/apk/release/app-release.apk
# Usage access, so row one can follow how often each app is opened (without it the row keeps its fixed order).
# Reinstalling over the same signature keeps the grant; this makes sure it is there after a fresh install too.
adb -s "$TV" shell appops set dev.jw.tvhome GET_USAGE_STATS allow
# Headphones panel: lists paired Bluetooth audio devices (a runtime permission TV Android never prompts for).
adb -s "$TV" shell pm grant dev.jw.tvhome android.permission.BLUETOOTH_CONNECT
# Night standby, sleep timer and its countdown run in the key-only accessibility service (the only app-side way
# to lock the screen, and it draws the countdown without a "draw over apps" permission). Turn it on if it is off,
# keeping any other enabled service. Undo: scripts/../tv-debloat/RESTORE-TV.sh (night section).
SVC=dev.jw.tvhome/dev.jw.tvhome.KeyService
ON=$(adb -s "$TV" shell settings get secure enabled_accessibility_services | tr -d '\r')
case "$ON" in
  *"$SVC"*) ;;
  null|"") adb -s "$TV" shell "cmd appops set dev.jw.tvhome AUTO_START allow; appops write-settings; settings put secure enabled_accessibility_services $SVC; settings put secure accessibility_enabled 1" ;;
  *) adb -s "$TV" shell "cmd appops set dev.jw.tvhome AUTO_START allow; appops write-settings; settings put secure enabled_accessibility_services '$ON:$SVC'; settings put secure accessibility_enabled 1" ;;
esac
adb -s "$TV" shell input keyevent KEYCODE_HOME
sleep 10
adb -s "$TV" shell cmd package compile -m speed-profile -f dev.jw.tvhome
adb -s "$TV" shell pm art dump dev.jw.tvhome | grep status
