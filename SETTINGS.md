# Justin's settings

Every design and behaviour choice in the launcher, with its value and where it lives. This is the preset an owner can ask for ("use Justin's settings") or change one value at a time. Paths are under `app/src/main/java/dev/jw/tvhome/`.

To change a value: edit the constant, then rebuild and reinstall (`scripts/install-tv.sh`). Values marked "in the app" can be changed on the TV without rebuilding.

## Home screen

| Choice | Value | Where |
|---|---|---|
| Row one (default apps, in order) | YouTube TV, Netflix, Disney+, HBO Max, Hulu, Prime Video, Peacock | `Favorites.DEFAULTS` in `Favorites.kt` |
| What counts as a utility (kept out of the main app list) | `com.tcl.*`, `com.android.*`, the Play Store | `Favorites.isUtility` in `Favorites.kt` |
| Drawer groups pushed to the front of "More" | Quick panel (`com.tcl.suspension`), Media, Play Store | `Favorites.MORE_FIRST` in `Favorites.kt` |
| Row two order | Search, Settings, Sleep timer, Headphones, More, then your other apps, then Picture, TV, HDMI 1 to 4 | `HomeNav.rowTwoKeys` in `HomeNav.kt`, `groups` in `HomeScreen.kt` |
| Back to the art after no key press for | 2 minutes | `IDLE_AFTER_MS` in `HomeScreen.kt` |
| Row ranked by use | On. Looks at the last 30 days, recent use counts double every 10 days, a new app must beat the old one by 20% to move, re-ranks at most once a day | `WINDOW_DAYS = 30`, `HALF_LIFE_DAYS = 10.0`, `MARGIN = 1.2` in `UsageRanking.kt`. Needs the `GET_USAGE_STATS` appop |

## Look

Design pixels are at 1920x1080 and scaled by `LocalU` (0.5 on a 1080p TV set to 960 wide in the app).

| Choice | Value | Where |
|---|---|---|
| Text colour | `Ink` #FFFAF2 (warm white) | `Look.kt` |
| Text on a focused tile | `InkOnFocus` #1E1A16 | `Look.kt` |
| Dark scrim colour | rgb(14, 10, 6) | `Scrim` in `Look.kt` |
| Font | System font (Roboto). No custom font | no `FontFamily` set anywhere |
| Label | 20 px, Medium weight | `AppTile.kt` |
| App tile | 192 x 108, corner radius 12 | `AppTile.kt` |
| Focus grow | 1.2x | `FOCUS_SCALE` in `AppTile.kt` |
| Neighbours step aside by | 28 px | `STEP_ASIDE` in `AppTile.kt` |
| Focus bar under the tile | 56 x 4, 16 px gap | `AppTile.kt` |
| Dim for unfocused tiles | alpha 0.46 | `DIM_ALPHA` in `AppTile.kt` |
| Chevron (more-below hint) | 36 x 18, alpha 0.55 | `Look.kt` |
| Scrim behind the app row | gradient stops 0 / 0.62 / 1 at alpha 0 / 0.40 / 0.66 | `Look.kt` |
| Scrim behind the drawer | gradient stops 0 / 0.54 / 1 at alpha 0 / 0.72 / 0.86 | `Look.kt` |

## Drawer ("More" and row two)

| Choice | Value | Where |
|---|---|---|
| Left margin | 68 | `LEFT` in `Drawer.kt` |
| Gap between items | 16 | `GAP` |
| Gap between row-one items | 20 | `ROW_ONE_GAP` |
| Gap between groups | 32 | `GROUP_GAP` |
| Item size | 160 x 128, radius 18 | `Drawer.kt` |
| Icon size | 44 | `Drawer.kt` |
| Focus grow | 1.08x | `Drawer.kt` |
| Glass fill | rgb(24, 20, 16) at alpha 0.46 | `Glass` in `Drawer.kt` |
| Glass edge | `Ink` at alpha 0.14 | `GlassLine` in `Drawer.kt` |
| Row bottom, apps only / with drawer open | 112 / 404 | `ROW_BOTTOM_APPS`, `ROW_BOTTOM_DRAWER` |
| Drawer bottom | 132 | `DRAWER_BOTTOM` |

## Art, mat and daily change

| Choice | Value | Where |
|---|---|---|
| Built-in paintings | Church (default, first), Inness Tiber, Bierstadt Lake Lucerne, Cole View of Florence | `BuiltIns.all` in `art/ArtModel.kt`. Credits in [docs/ART.md](docs/ART.md) |
| Change the painting daily | On. Changes after 09:00, only on the first wake or return to Home on a later date | `DailyRule.CHANGE_AFTER` in `art/DailyRule.kt` |
| Christmas pick | "Red School House" by Durrie, Pine Green mat. Files in `art/christmas/`, loaded as a phone upload | `art/christmas/` |
| Phone uploads | 15 MB each, 40 kept, resized to 1920 x 1080 | `MAX_UPLOAD`, `MAX_UPLOADS` in the art store |
| Default mat colour | Warm cream #EFE8DC | `Mat.DEFAULT_COLOR` in `art/DailyRule.kt` |
| Mat presets | Warm Linen #E6DCC8, Pine Green #3D5843, Cranberry #7A2F3A | `Mat` in `art/DailyRule.kt` |
| Mat border | 6% of the screen edge | `BORDER_FRACTION = 0.06` |
| Bevel width | 0.8% of the edge (9 px at 1080) | `BEVEL_FRACTION = 0.008` |
| Bevel core colour | #F4EFE6 | `CORE` in `art/MatArt.kt` |
| Bevel lit / shaded side | +4% / -8% brightness | `LIT_LIFT = 0.04`, `SHADE_DROP = 0.08` |
| Off-white lift | +6% | `OFF_WHITE_LIFT = 0.06` |
| Inner shadow, near | depth 1.07% of the edge, alpha 0.32 | `LIT_DEPTH_FRACTION = 0.0107`, `LIT_ALPHA = 0.32` |
| Inner shadow, far | depth 0.4% of the edge, alpha 0.08 | `FAR_DEPTH_FRACTION = 0.004`, `FAR_ALPHA = 0.08` |
| Paper grain | 256 px tile, seed 20261205, within plus or minus 3% | `SIZE`, `SEED` in `art/MatArt.kt` |
| Picture picker address | `http://<TV_IP>:8765` (shown in Drawer, then Picture). LAN only | `ArtController.PORT = 8765` in `ArtController.kt` |

## Night

| Choice | Value | Where |
|---|---|---|
| Screen off window | 23:00 to 09:00 | `night/NightModel.kt` |
| Volume cap window | 22:00 to 09:00 | `night/NightModel.kt` |
| Volume cap | 25 (allowed 5 to 100) | `DEFAULT_CAP`, `MIN`, `MAX` |
| Idle before standby kicks in | 2 minutes | `IDLE_MS` |
| Sleep timer choices | 15, 30, 45, 60, 90, 120 minutes | `SLEEP_CHOICES` |
| Sleep warning | 60 seconds before | `WARN_MS` |
| "Add time" on the warning | 15 minutes | `EXTEND_MINUTES` |
| Idle check every / retry after | 15 s / 5 min | `IDLE_TICK_MS`, `RETRY_MS` in `NightKeeper` |
| Standby method | `GLOBAL_ACTION_LOCK_SCREEN` from the accessibility service | `KeyService.kt` |
| Headphones panel | AirPlay and Bluetooth output picker in Drawer | `Drawer.kt` |

## Room dim (screen brightness from the light sensor)

All in `RoomDim.kt`.

| Choice | Value |
|---|---|
| Darkest the screen goes | `FLOOR = 0.06` |
| Brightest | `CEILING = 0.40` |
| Dark room reading | `DARK_LUX = 1` |
| Bright room reading | `BRIGHT_LUX = 300` |
| Curve | Log scale between the two readings |
| Step per change | `STEP = 0.02` |
| Minimum gap between changes | `MIN_GAP_MS = 3000` |

## Voice search

All in `voice/Mic.kt` unless noted. Model details are in [VOICE.md](VOICE.md).

| Choice | Value |
|---|---|
| Audio kept before the key press | 400 ms (`KEEP_BEFORE_MS`) |
| Audio kept after release | 600 ms (`KEEP_AFTER_MS`) |
| Loudness target | 0.12 (`TARGET_LEVEL`) |
| Maximum gain | 6x (`MAX_GAIN`) |
| Requests kept for debugging | 5 (`KEEP`) |
| Speech model | Moonshine base, int8, on the TV (288 MB) |
| Where results come from | JustWatch's keyless GraphQL. Unofficial, can break |

## Remote buttons

| Button | Key code | Where |
|---|---|---|
| Netflix | 4062 | `KeyService.kt` |
| Prime Video | 4099 | `KeyService.kt` |
| YouTube | `BUTTON_3` (190) | `KeyService.kt` |

## TV settings outside the app

| Choice | Value | Where |
|---|---|---|
| Debloat tiers | `ads`, `tcl`, `apps`, `home`, `voice-screensaver`, `play` (all six) | [docs/DEBLOAT.md](docs/DEBLOAT.md), `tv-debloat/packages.tsv` |
| Animations | Off (all three scales 0) | `adb shell settings put global window_animation_scale 0` (same for `transition_animation_scale`, `animator_duration_scale`) |
| TCL system sounds | Off (the `tcl_sys_audio_*` keys set to 0) | `adb shell settings put system <key> 0` |
| Network debugging | Left on | Developer options |
| Screensaver | The art screensaver | `settings put secure screensaver_components dev.jw.tvhome/.art.ArtDream` |
