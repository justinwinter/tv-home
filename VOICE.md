# Voice search

Say a show, a movie or an episode. The TV shows which of your apps has it, and OK opens it there.

## Flow

Remote mic button, or the **Search** pill on Home →
`VoiceSearchActivity` (its own `:voice` process, so Home never holds the model) →
record 16 kHz mono until you stop talking (`search/Endpoint.kt`) →
Moonshine base transcript on the TV (`voice/Stt.kt`, sherpa-onnx) →
parse it (`search/QueryParser.kt`: "season two episode three" → S2E3, "on Disney plus" → Disney+ first) →
look it up (`search/Catalog.kt`, JustWatch) → fuzzy-match the title (`search/Fuzzy.kt`) →
pick the episode if one was asked for, keep only installed apps, never rent/buy (`search/SearchEngine.kt`) →
rows of "title · which of your apps" → OK opens the title's page in that app (`voice/Watch.kt`), or the app itself if it rejects the link.

A typed search box sits at the top of the screen, for when the mic isn't available.

## Pieces and choices

| Piece | Choice | Why |
|---|---|---|
| Speech to text | Moonshine base int8 (MIT) via sherpa-onnx 2.0.3 (Apache-2.0) | Fallback if too slow on the TV: Moonshine tiny int8 (108 MB download) or the streaming Zipformer 20M. |
| Model size | 288 MB on disk (5 files), not the 60–100 MB first estimated: the cached and uncached decoders are each ~100 MB | Kept out of the APK; pushed once to `/sdcard/Android/data/dev.jw.tvhome/files/models/moonshine-base-en-int8` with `scripts/push-voice-model.sh`. |
| CPU | `armeabi-v7a` only | Every app on the TV reports `primaryCpuAbi=armeabi-v7a` (32-bit userland). APK is 43 MB with this filter. |
| "Which app has it" | JustWatch's public GraphQL endpoint (keyless, free; per-episode links for Hulu, Prime, Peacock and others) | No account or key needed. Unofficial: it can change without notice. Answers are cached on disk for 24 h and a stale answer is used when it's down. "Data from JustWatch" is shown on screen. TMDB (same JustWatch data) would need an account and key. |
| Deep links | `ACTION_VIEW` on the catalog's web URL, restricted to the app's package; Prime and HBO Max also try their alternate hosts; Netflix gets `source=30` | Unverified on the TV until `cmd package query-activities` and a real press confirm each app. |

## Numbers on the Mac (M-series, 2 threads)

Synthesised queries (`say`), Moonshine base int8, sherpa-onnx 2.0.3 Python:

| Said | Transcript | Decode |
|---|---|---|
| Paw Patrol Christmas | "Paw Patrol Christmas." | 23 ms |
| Gilmore Girls season two episode three | "Gilmore Girl Season 2 Episode 3." | 32 ms |
| The Office | "The office." | 11 ms |
| play Bluey on Disney plus | "Play Bluey on Disney+." | 20 ms |
| put on Stranger Things season four episode one | "Put on Stranger Things Season 4 Episode 1." | 32 ms |
| Toy Story three | "Toy Story Three." | 14 ms |

Model load 0.53 s. The TV (32-bit ARM) is much slower. To time it, push a recording of your own to the app's
files folder and run `adb shell am start -n dev.jw.tvhome/.voice.VoiceSearchActivity --es wav your-clip.wav`,
then `adb logcat -s tvhome-voice`.

## Tests

`./gradlew testDebugUnitTest` (27 tests): parser (Moonshine's own transcripts, spoken numbers, app names),
fuzzy matcher, end-of-speech detector, link clean-up, and the whole search path (real HTTP client and disk cache)
against a local stand-in for JustWatch serving answers recorded on 2026-12-04, including a 500 and a timeout.

## Build

```bash
scripts/fetch-voice.sh      # sherpa-onnx AAR into app/libs + model into ~/Library/Caches/tvhome-models, SHA-256 checked
./gradlew assembleDebug
TV=<TV_IP>:5555 scripts/push-voice-model.sh   # once per TV
```
