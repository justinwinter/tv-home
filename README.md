# tv-home

A calm, ad-free home screen for Google TV, plus a safe way to switch off the junk that comes with it. Your streaming apps sit in one clean row, the TV shows paintings when idle, and nothing is ever uninstalled.

Built and proven on a TCL 55A400U (Google TV 14). Other Google TVs may work. See [AGENTS.md](AGENTS.md) before trying one.

## What it looks like

| Before: an earlier launcher | After: this launcher |
|---|---|
| ![Before](screenshots/1-before.jpg) | ![After](screenshots/3-custom-home.jpg) |

The "before" shot is an earlier custom launcher, not the stock Google TV home. It is here for the contrast with the cluttered original.

| Focus a tile | Sleep timer | Headphones |
|---|---|---|
| ![Focus](screenshots/4-custom-netflix-focused.jpg) | ![Sleep timer](screenshots/5-night-sleep-timer.jpg) | ![Headphones](screenshots/5-night-headphones.jpg) |

## What you get

- **Debloat**: switch off ads, telemetry, TCL extras and apps you never use, in tiers you choose. Reversible. See [docs/DEBLOAT.md](docs/DEBLOAT.md).
- **Ad-free home screen**: your apps in one row, no sponsored rows.
- **Art mode**: paintings when the TV is idle, a new one each morning, and a picker on your phone to send your own pictures. See [docs/ART.md](docs/ART.md).
- **Voice search**: hold the mic, say a title. Runs on the TV, results from JustWatch (unofficial, can break). See [VOICE.md](VOICE.md).
- **Remote app buttons fix**: Netflix, Prime and YouTube buttons open the right app.
- **Row ranked by use**: the apps you use most move to the front.
- **Night features**: standby when idle, sleep timer, volume cap at night, headphones panel.
- **Screensaver art**: the same paintings as the screensaver.

Pick what you want. [SETTINGS.md](SETTINGS.md) lists every design and behaviour choice, with its value and where it lives in the code. Use them as they are, or change any of them.

## Have your AI do it

Give your AI agent (Claude, ChatGPT or another that can run commands on your computer) this:

> Set up my Google TV using https://github.com/justinwinter/tv-home. Follow AGENTS.md. Ask me which features I want first.

It will ask what you want, show you what it will change, and set it up. You only need the TV remote and your Wi-Fi password.

## Do it yourself

1. On the TV: Settings, System, About. Click **Android TV OS build** 7 times. Then Settings, System, Developer options, turn on **Network debugging**.
2. On your computer (same Wi-Fi): install `adb` (Android platform-tools) and run `adb connect <TV_IP>:5555`. Accept the prompt on the TV.
3. Debloat, tier by tier:

   ```bash
   export TV=<TV_IP>:5555
   tv-debloat/disable.sh ads $(tv-debloat/tier.sh ads)
   ```

4. Install the launcher (prebuilt APK from Releases, or build it below), then run `scripts/install-tv.sh` and follow the steps in [AGENTS.md](AGENTS.md), section 6.

### Build from source

Needs JDK 17 and the Android SDK.

```bash
scripts/fetch-voice.sh                    # voice search library, checksum verified
./gradlew testDebugUnitTest assembleDebug # 182 tests
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. Release builds use `./gradlew assembleRelease` and are signed with your local debug key, so build and install from the same computer. A different computer needs an uninstall first.

### Phone picture picker

Open Drawer, then Picture, on the TV. It shows an address like `http://<TV_IP>:8765`. Open it on a phone on the same Wi-Fi and pick a photo. It only works on your home network.

## Undo

```bash
tv-debloat/restore.sh <TV_IP>:5555
```

This turns every disabled app back on, gives Home and the Assistant back to Google, and disables the launcher. A factory reset also undoes everything. A TV software update can undo some changes, so see [AGENTS.md](AGENTS.md), section 7.

## What is in here

| Path | What |
|---|---|
| `app/` | The launcher (Kotlin, Jetpack Compose for TV) |
| `tv-debloat/` | Debloat, restore and package lists |
| `scripts/` | Install, voice-model and dev scripts |
| `art/` | Public-domain paintings and credits |
| `docs/` | Debloat and art docs |
| `AGENTS.md` | Instructions for an AI agent |
| `SETTINGS.md` | Every setting, value and where it lives |

## Credits

- Built by Justin Winter.
- Paintings in `art/` and the built-in art come from museum open-access collections under CC0 (public domain). They keep that status here: the MIT license covers the code, not the paintings. Per-image credits are in [docs/ART.md](docs/ART.md) and `art/*/credits.json`.
- Debloat package research builds on [cleanyourtv](https://github.com/Gathin23/cleanyourtv). The TCL 55A400U entry there is PR #4856.
- Voice search uses [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and the Moonshine speech model.

## License

MIT for the code. See [LICENSE](LICENSE). Use at your own risk. Everything here is reversible, but it changes how your TV behaves, and a software update from TCL or Google can undo it.
