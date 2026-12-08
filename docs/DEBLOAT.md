# Debloat: what can be switched off

Proven on a TCL 55A400U (board G08, Google TV 14, firmware AU16). Nothing is ever uninstalled. Every change is `pm disable-user --user 0`, which hides an app and stops it running. `pm enable` brings it back, and so does a factory reset.

The list is in [`tv-debloat/packages.tsv`](../tv-debloat/packages.tsv). Print one tier with `tv-debloat/tier.sh <tier>`.

Other TV models have different package names. Check each name against `adb shell pm list packages` first, and see the matching folder of [cleanyourtv](https://github.com/Gathin23/cleanyourtv).

## Tiers

| Tier | What it is | Safe for most people? |
|---|---|---|
| `ads` | Telemetry, ad targeting, sponsored-app installer, store-demo overlay, promo inbox | Yes |
| `tcl` | TCL extras: account, SmartLink, game bar, browser, USB media player, manuals, TCL Channel, Alexa | Yes. Skip Alexa if you use it |
| `apps` | Pre-installed apps and features you may not use (Tubi, Haystack, Chromecast built-in, YouTube Music, YouTube TV, calendar sync, Play Games, settings suggestions) | Your choice, one by one. Skip Chromecast if you cast to the TV |
| `home` | The stock Google TV home and the apps that outrank a custom home screen | Only if you want the ad-free home screen. Needed for it |
| `voice-screensaver` | Google screensaver, Google Assistant, Google text-to-speech | Only if you also use this app's art screensaver and on-device voice search |
| `play` | Play Store and Play Services | **Advanced. Not recommended.** Without the Play Store you cannot install or update apps. Without Play Services, Google sign-in inside apps, Chromecast and Store updates stop |

## Tier tables

### ads

| Package | What it is |
|---|---|
| `com.tcl.logkit` | TCL log collector (telemetry) |
| `com.google.android.feedback` | Google feedback (telemetry) |
| `com.tcl.esticker` | Store-demo price tag overlay |
| `com.tcl.messagebox` | TCL promo inbox |
| `android.autoinstalls.config.google.gtvpai` | Partner auto-installer (sponsored apps after setup) |
| `com.android.adservices.api` | Android ad targeting |
| `com.android.ondevicepersonalization.services` | Android ad targeting |
| `com.android.federatedcompute.services` | Android ad targeting |
| `com.android.tv.feedbackconsent` | Feedback prompts |

### tcl

| Package | What it is |
|---|---|
| `com.tcl.usercenter` | TCL account (also removes the TCL ad tab from the stock home) |
| `com.tcl.smartlink.core` | TCL SmartLink |
| `com.tcl.gamebar` | Game bar overlay |
| `com.tcl.browser` | TCL browser |
| `com.tcl.ui_mediaCenter` | USB media player |
| `com.tcl.ocean.instructions` | On-TV manual |
| `com.tcl.repairguide` | On-TV repair guide |
| `com.tcl.channelplus` | TCL Channel (free ad-supported live TV) |
| `com.tcl.smartalexa` | Alexa |

### apps

| Package | What it is |
|---|---|
| `com.haystack.android` | Haystack News |
| `com.instagram.airwave` | Instagram (airwave) |
| `com.tubitv` | Tubi |
| `com.google.android.apps.mediashell` | Chromecast built-in |
| `com.google.android.youtube.tvmusic` | YouTube Music |
| `com.google.android.youtube.tvunplugged` | YouTube TV |
| `com.google.android.syncadapters.calendar` | Google Calendar sync |
| `com.google.android.play.games` | Play Games |
| `com.android.settings.intelligence` | Settings suggestions (Settings itself stays) |
| `com.android.healthconnect.controller` | Health Connect |
| `com.android.statementservice` | Web link verification |

### home

| Package | What it is |
|---|---|
| `com.google.android.apps.tv.launcherx` | Stock Google TV home (all the ad and sponsored rows) |
| `com.google.android.tungsten.setupwraith` | Google setup app. Its recovery screen outranks any custom home. **It may make the TV forget the Wi-Fi network saved during first setup.** Have the Wi-Fi password ready and re-enter it in Settings afterwards |
| `com.tcl.dashboard` | TCL Home. Nothing else depends on it |
| `com.tcl.tv.tclhome_passive` | Only used by TCL Home |

### voice-screensaver

| Package | What it is |
|---|---|
| `com.google.android.apps.tv.dreamx` | Google's screensaver |
| `com.google.android.katniss` | Google Assistant and voice search |
| `com.google.android.tts` | Google text-to-speech |

### play (advanced, not recommended)

| Package | What it is |
|---|---|
| `com.android.vending` | Play Store |
| `com.google.android.gms` | Google Play services |

Tested on the original TV: with both off, YouTube, Netflix, Prime Video and Peacock still played, the on-screen keyboard worked and AirPlay kept running. Apps that were never opened can be "archived" by Android (their code removed, data kept) and only the Play Store can bring them back. If you plan to turn the Play Store off, open each streaming app once first.

## Never switch these off

These keep the TV working. They are what the original debloat kept on purpose.

| Keep | Why |
|---|---|
| Remote and Bluetooth (autopair, UpdatePeripheral) | The remote stops pairing and updating |
| HDMI and inputs (`com.tcl.interactive`, `com.tcl.suspension`, tvinput) | Input switching and the Input key's panel |
| System UI and Settings | Obvious |
| Setup wizards other than `setupwraith` | Needed after a factory reset |
| AirPlay (`com.tcl.airplay2`, `com.mediatek.airplaydaemon`) | Photos and video from phones and Macs |
| TCL system services (`com.tcl.ttvs`, `com.tcl.hotelmenu`, `com.tpa.kb`) | `ttvs` brings firmware updates and hosts TCL's settings menu. `hotelmenu` owns the sound-mode presets |
| TalkBack, Dolby, hearing-aid support | Accessibility and sound |

## Undo

```bash
tv-debloat/restore.sh <TV_IP>:5555
```

This re-enables every package in the list that is currently disabled, gives Home back to Google TV, and returns the mic and screensaver to Google. `tv-debloat/make-restore.sh` also builds `RESTORE-TV.sh` from the log of what you actually disabled. A factory reset undoes everything too.

## After a TV software update

A system update can re-enable some apps (most often the stock Google TV home). Run the tier again, for example:

```bash
TV=<TV_IP>:5555 tv-debloat/disable.sh home $(tv-debloat/tier.sh home)
```

Then check that the launcher is still Home (see [AGENTS.md](../AGENTS.md)).
