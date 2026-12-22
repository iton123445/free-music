# Free Music: design

**Why:** a personal Android music player that is free, has no ads, works offline and keeps playing with the screen off.

**Goals**
- Discover: search Creative Commons music, stream a preview, download in one tap.
- Library: songs, albums, artists, playlists; fully usable offline.
- Player: background and lock screen playback, seek, shuffle, repeat, queue.
- Import: pick audio files or a folder; tags and cover are read from the file.
- Installed from an APK on GitHub Releases. Updating keeps the songs.

**Non-goals:** YouTube ripping, accounts, ads, tracking, iPhone, Play Store.

**Approaches**
- Expo toolkit: easier iPhone version later, larger app. Not chosen.
- **Kotlin, Compose and Media3 (chosen by the owner):** smaller and more direct control of background playback.

**Decisions made by the builder**
- Catalog: Internet Archive `netlabels` collection, only items with a Creative Commons license. It needs no key or account. Jamendo needs an API key; Free Music Archive has no public API.
- Audio lives in the app's private storage. The library is one JSON file, written atomically.
- Downloads run in WorkManager, so they survive leaving the app. Optional Wi-Fi only.
- GitHub Actions builds the APK. A stable signing key, kept as a repo secret, lets updates install over the old version.

**Look (requested by the owner: modern, glassy)**
- The playing song's cover, heavily blurred, is the backdrop of every screen. With nothing playing it is an indigo, teal and rose glow.
- The mini player and tabs share one floating frosted dock. Content scrolls under it and blurs through it (Android 12+; older phones get a tinted panel).
- Controls are white on glass. Apricot marks what is active.
