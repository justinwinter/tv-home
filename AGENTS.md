# AGENTS.md: set up a Google TV for a non-technical owner

You are an AI agent. The owner is not technical. Talk plainly, do the work yourself, and stop only for things that need their hands (remote, TV menus, passwords). Ask which features they want before you change anything.

## 0. Read this first

- Proven on one TV: TCL 55A400U (board G08, Google TV 14, firmware AU16).
- For any other model, find the matching folder in https://github.com/Gathin23/cleanyourtv (the TCL 55A400U entry there was merged in PR https://github.com/Gathin23/cleanyourtv/pull/4856). Check every package name against `adb shell pm list packages` before you disable it, and go carefully.
- Nothing here is permanent. Every change is reversible (section 8).

## 1. Identify the TV

```bash
adb connect <TV_IP>:5555
adb -s <TV_IP>:5555 shell getprop ro.product.model
adb -s <TV_IP>:5555 shell getprop ro.build.version.release
adb -s <TV_IP>:5555 shell getprop ro.build.display.id
```

Tell the owner the model and firmware. If it is not the TCL 55A400U, say so and use the cleanyourtv folder for the package list.

## 2. Prerequisites

Mac or PC on the same Wi-Fi as the TV, with `adb` installed (Android platform-tools).

On the TV (the owner does this with the remote):

1. Settings, System, About. Click **Android TV OS build** 7 times until it says you are a developer.
2. Settings, System, Developer options. Turn on **Network debugging** (also called Wireless debugging). Note the TV's IP address.
3. Accept the "Allow debugging?" prompt on the TV the first time you run `adb connect`. Tick "Always allow".

Prefer the prebuilt APK from this repo's GitHub Releases. Only build from source if there is none. Building needs JDK 17 and the Android SDK:

```bash
scripts/fetch-voice.sh          # fetches the voice library (voice search only)
JAVA_HOME=<jdk17> ./gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. Build and install from the same computer so updates install in place. A different computer needs an uninstall first, because the debug signing key differs.

## 3. Hard rules

1. Only ever use `pm disable-user --user 0 <package>`. Never `pm uninstall`, never `pm clear`, never factory reset.
2. Write the restore script before changing anything: save the baseline with `adb shell pm list packages -d --user 0 > tv-debloat/backup/baseline.txt`, then keep `tv-debloat/disabled.log` as you go and build `RESTORE-TV.sh` with `tv-debloat/make-restore.sh`. Give the owner the restore path.
3. Never disable: the remote and Bluetooth stack, HDMI and inputs, system UI, setup wizards other than `setupwraith`, AirPlay, TCL system services. The full list is in [docs/DEBLOAT.md](docs/DEBLOAT.md).
4. Never blast audio when testing. Set the volume low first and test with the TV muted or in headphones.
5. Do not interrupt someone watching. Ask the owner before any step that changes the screen. Check what is on screen first: `adb shell dumpsys window | grep mCurrentFocus`.
6. One change at a time, check the TV after each tier. If a screen goes wrong, restore that tier.

## 4. Present this menu first

Ask the owner which they want. Offer two paths:

- **"Use Justin's settings"**: everything below as set in [SETTINGS.md](SETTINGS.md).
- **"Let me choose"**: go through the list and let them say yes or no to each.

| # | Feature | What the owner gets | Needs |
|---|---|---|---|
| 1 | **Debloat** (pick tiers: ads, tcl, apps, home, voice-screensaver, play) | Fewer ads, faster, less tracking. See [docs/DEBLOAT.md](docs/DEBLOAT.md). Say that `play` is advanced and not recommended | Nothing |
| 2 | **Ad-free home screen** | Their streaming apps in one clean row, no sponsored rows | Tier `home` |
| 3 | **Art mode, phone picture picker, daily art** | Paintings when idle. Send your own photos from the phone. A new painting each morning | The app |
| 4 | **Voice search** | Hold the mic and say a title. Results come from JustWatch (unofficial, can break) | 288 MB model push, tier `voice-screensaver` |
| 5 | **Remote app buttons fix** | The Netflix, Prime and YouTube buttons open the right app | Accessibility service |
| 6 | **Row ranked by use** | The apps they use most move to the front | Usage-access permission |
| 7 | **Night features**: standby after idle, sleep timer, volume cap, headphones panel | Quiet nights | The app |
| 8 | **Screensaver art** | The same art as the screensaver | `settings put secure screensaver_components` |

Features 2 to 8 all come from the one launcher app, so install it once and switch off what they did not choose from the app's settings.

Also ask about the Wi-Fi caveat before disabling `setupwraith` (in tier `home`): it may make the TV forget the Wi-Fi saved at setup. Make sure the owner has the Wi-Fi password.

## 5. Debloat

```bash
export TV=<TV_IP>:5555
tv-debloat/tier.sh ads          # preview the packages
tv-debloat/disable.sh ads $(tv-debloat/tier.sh ads)
```

Run one tier at a time and check the TV between. `disable.sh` logs to `tv-debloat/disabled.log` and sends Home when it finishes. The tier list and what each package is: [docs/DEBLOAT.md](docs/DEBLOAT.md).

## 6. Make the launcher Home

Install the APK, then give it the roles it needs. Source of truth: `scripts/install-tv.sh` and the launcher section of [README.md](README.md).

```bash
TV=<TV_IP>:5555
adb -s $TV install -r app-release.apk
sleep 10
adb -s $TV shell cmd package compile -m speed-profile -f dev.jw.tvhome

# Android picks Home by intent-filter priority first, so the stock home and the setup app must be off
adb -s $TV shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb -s $TV shell pm disable-user --user 0 com.google.android.tungsten.setupwraith

# Make it Home
adb -s $TV shell cmd role add-role-holder android.app.role.HOME dev.jw.tvhome 0

# Ranked row (feature 6)
adb -s $TV shell appops set dev.jw.tvhome GET_USAGE_STATS allow

# Keep the app alive after a reboot
adb -s $TV shell appops set dev.jw.tvhome AUTO_START allow
adb -s $TV shell appops write-settings

# Remote buttons and standby (features 5 and 7): the accessibility service
adb -s $TV shell settings put secure enabled_accessibility_services dev.jw.tvhome/dev.jw.tvhome.KeyService
adb -s $TV shell settings put secure accessibility_enabled 1

# Headphones panel (feature 7)
adb -s $TV shell pm grant dev.jw.tvhome android.permission.BLUETOOTH_CONNECT

# Voice search (feature 4): make the app the Assistant
adb -s $TV shell cmd role add-role-holder android.app.role.ASSISTANT dev.jw.tvhome

# Screensaver art (feature 8)
adb -s $TV shell settings put secure screensaver_components dev.jw.tvhome/.art.ArtDream
```

Voice search also needs the speech model on the TV: `TV=<TV_IP>:5555 scripts/push-voice-model.sh` (see [VOICE.md](VOICE.md)).

Check: press Home on the remote. The launcher should appear. The phone picture page address is shown in Drawer, then Picture.

If anything looks wrong, the fallback is `adb shell pm disable-user --user 0 dev.jw.tvhome`, which hands Home back (re-enable `launcherx` first).

## 7. After a TV software update

Updates can switch the stock apps back on. Check and repeat:

```bash
adb -s $TV shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb -s $TV shell cmd role add-role-holder android.app.role.HOME dev.jw.tvhome 0
```

Then re-run the tiers the owner chose with `tv-debloat/disable.sh`.

## 8. Undo

```bash
tv-debloat/restore.sh <TV_IP>:5555
```

This re-enables every package, gives Home and the Assistant back to Google, clears the screensaver and accessibility settings, and disables the launcher. A factory reset also undoes everything.

## 9. Network debugging afterwards

Leave it on if the owner wants easy changes later. If they would rather turn it off (it lets any device on their Wi-Fi run adb after the first approval), turn off Developer options, Network debugging on the TV. Justin leaves it on. Ask, and tell them how to turn it back on.

## 10. Finish

Summarise what you changed in two or three plain sentences, say where the restore script is, and tell them how to undo. Do not show them commands unless they ask.
