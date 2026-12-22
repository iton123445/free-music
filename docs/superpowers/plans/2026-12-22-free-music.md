# Free Music implementation plan

**Goal:** the app in `../specs/2026-12-22-free-music-design.md`.
**Stack:** Kotlin, Jetpack Compose, Media3, WorkManager, OkHttp, Coil. minSdk 26.

- [ ] 1. `data/`: models, library JSON and store, archive search and track parsing. Unit tests: mixed MP3 versions of one song, odd durations, array or missing fields, file names with spaces and `#`, damaged library file.
- [ ] 2. `data/`: download worker and file importer. Partial files never reach the library.
- [ ] 3. `playback/`: media session service and the controller used by the screens.
- [ ] 4. `ui/`: Discover, Library, Import, Player.
- [ ] 5. GitHub Actions: unit tests, lint, APK, and emulator tests for screen-off playback and a real download.

**Review focus:** no connection, full storage, download cut off midway, song deleted while playing, importing the same file twice.
