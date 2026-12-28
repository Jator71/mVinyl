# mVinyl notes for Claude

mVinyl is the audio-only player of the mSuite apps, for Android phones and tablets. The owner is Jay.

**This repository is public**, under the MIT license. No signing keys, server addresses, names from real libraries or screenshots of them, in code, history or pull requests. No code from GPL projects, so also not Jellyfin's FFmpeg decoder for Media3, which mView and mWatch use.

## Decisions by Jay (2026-12-27)
- Play by artist, album, playlist or at random. Album art while playing. Random and repeat modes. Lyrics as an option.
- It signs in to mHub, Jellyfin and Emby.
- A switch for the crackle of a record under the music, off by default. The sound is made in the app (`Crackle.kt`), so there is no recording to license.
- A switch that shows a turning 45 in place of the cover, also off by default (`ui/Records.kt`). The album art fills its label, not the grooves (Jay, 2026-12-28); only an album without art gets a printed label with the song, artist and album.
- Android only for now, but other devices are possible later.
- Downloads and Android Auto come after the first version, then maybe TV.

## Map
- `core/`: plain Kotlin without Android. `MusicServer.kt` has every request. mHub answers in Jellyfin's form (`src/apps.ts` in its repository), so the differences between the servers are few, and all in there:
  - Emby: everything is under `/emby`, the sign-in is in another header, years and song counts only come when asked for, and lyrics are a song's subtitles.
  - mHub: no favorites yet, it wants `connection=cellular` on mobile data, and it may look lyrics up online, so only ask when someone opens them.
- `player/PlayerService.kt`: plays, also without the screens, which control it through `Playback.kt`. The queue holds songs without addresses, and the service adds those. `shuffleFromHere` is there because ExoPlayer's own random order would skip songs.
- `AppViewModel.kt`: the pages and what is loaded. `ui/`: the screens.
- The token goes in a header, only to its own server (`MusicServer.http`), never in an address.

## Checking
`./gradlew :core:test :app:lintRelease :app:assembleRelease`, as CI does. `RealServerTest` runs against real servers (see `core/build.gradle.kts`): Jellyfin 12.4 and Emby 4.10 in Docker passed on 2026-12-27.

The second CI job uses the app on an emulator with a real Jellyfin and made-up music (`e2e/`), and keeps pictures of every screen. Look at them after a change to the screens.

Every push to `main` becomes a release. The signing key is only in the repository's secrets (`MVINYL_KEYSTORE_BASE64`, `MVINYL_KEYSTORE_PASSWORD`). Another key would mean that nobody can update.
