# Free Music

A personal Android music player. No ads, no account, no tracking.

- **Discover:** search free Creative Commons music from the Internet Archive, then stream or download it.
- **Library:** downloaded and imported songs by song, album, artist or playlist. Works offline.
- **Player:** keeps playing with the screen off, with lock screen and headset controls.
- **Add:** paste a link, or share one to Free Music from your browser. Also adds audio files or a whole folder
  from your phone.

Links that work: Internet Archive albums with a free license, audio files (MP3, M4A, FLAC, OGG and similar) and podcast
feeds. Links to YouTube, Spotify, TikTok and other streaming services are not downloaded. The app offers to open them
where they belong.

## Install

1. On your phone, open this repo's **Releases** page and download `free-music.apk`.
2. Tap the file. Allow your browser to install apps when Android asks.

To update, install the newer APK over the old one. Your songs stay. **Uninstalling the app deletes its songs.**
Needs Android 8 or newer. The blur effect needs Android 12.

## How it is built

Every push to `main` runs `.github/workflows/build.yml`: unit tests, lint, and an emulator test that downloads a
song, plays it with the screen off and tries real links. When they pass, the APK is published under Releases.

Android only accepts an update signed with the same key as the installed app. The key is the repo secret
`APK_SIGNING`, in the form `<password>:<base64 of the .p12 file>`. Never commit it. Without it the app is built and
tested, but not released.

Kotlin, Jetpack Compose, Media3, WorkManager, OkHttp, Coil, Haze. To work on it, open the folder in Android Studio.
