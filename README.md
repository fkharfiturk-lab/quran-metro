# Quran — a Windows Phone 8 style recitation player for Android

Kotlin, Jetpack Compose, [MangoTile](https://github.com/Diffechento/MangoTile) 1.0.5, Media3 1.5.1.
Android 8.0 (API 26) and later.

## Build

**Android Studio** — open this folder, let Gradle sync, press Run.

**Command line** — with JDK 17+ and the Android SDK (platform 36) installed:

    ./gradlew :app:testDebugUnitTest :app:assembleDebug

The APK is `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub, nothing installed** — push this folder to a repository. `.github/workflows/build.yml` runs
the tests and attaches the APK to the run, under Actions.

## Where things are

| Path | What it does |
| --- | --- |
| `data/Catalogue.kt` | `CatalogueSource` interface, the QuranicAudio implementation, disk cache |
| `data/UserStore.kt` | favourites, history and positions, settings, saved queue |
| `data/Downloads.kt` | offline files, through Android's DownloadManager |
| `playback/PlaybackService.kt` | ExoPlayer in a media session service |
| `playback/PlayerConnection.kt` | the UI's controller for that session |
| `ui/Look.kt` | palette, Kufi type, the eight-pointed star and everything drawn from it |
| `ui/StartScreen.kt`, `Lists.kt`, `PlayerScreen.kt` | the screens |

## The audio source

QuranicAudio publishes what its own site uses:

- `https://quranicaudio.com/api/qaris` — each collection and its folder on the audio host
- `https://quranicaudio.com/api/qaris/{id}/audio_files/mp3` — the files it has, with durations

An address is `https://download.quranicaudio.com/quran/` + folder + file name, both read from those
answers. Nothing is guessed: folders follow no pattern, and some collections hold only part of the
Quran. The API is documented by its authors as a work in progress, so everything that depends on its
shape is in `QuranicAudioSource`; to use another catalogue, implement `CatalogueSource` and change
one line in `QuranApplication`.

QuranicAudio offers the recordings free for **personal use** and does not allow commercial use. Ask
them before publishing an app built on their catalogue.

Seventeen Arabic reciter names are supplied by this app (`ArabicNames` in `Catalogue.kt`), because
the catalogue has none for them or has a misspelt one. Please check them.

## Before giving it to anyone else

- The release build is signed with the debug key. Add your own signing config.
- `applicationId` is `app.quranmetro`; choose your own before publishing.

## Licences

MangoTile — MIT. Selawik and Noto Kufi Arabic — SIL Open Font License 1.1. Texts in `licenses/`. The
Kufi weights are static instances generated from the Google Fonts variable font.
