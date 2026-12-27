<img src="branding/mvinyl-icon.png" width="96" alt="">

# mVinyl

A music player for Android phones and tablets. It plays the music on your own server: mHub, [Jellyfin](https://jellyfin.org) or [Emby](https://emby.media). It is only for listening, and part of the mSuite apps.

- Play by artist, album or playlist, or everything at random
- Random and repeat modes, and a queue you can change
- Album art, also on the lock screen
- Or, in place of the album art, a turning 45 with the song on its label
- Lyrics when you want them, following the song if the server knows the times
- The crackle of a record under the music, if you like
- Search and favorites
- Several servers, to switch between

Music goes on with the screen off, with controls in the notification, on the lock screen and on headphones.

## Installing
Download the `.apk` of the newest [release](../../releases) on the phone and open it. Android asks once whether your browser may install apps. It needs Android 7 or newer.

Sign in with the server's address and port, such as `192.168.1.10:8096`, and your user name and password. mVinyl keeps the sign-in token the server gives it, never the password. Favorites aren't there with mHub yet.

## Building
`./gradlew :app:assembleDebug` with Java 17 or newer and the Android SDK. `./gradlew :core:test` tests the part that talks to servers. To test that against real ones too, set `MVINYL_TEST_SERVERS` to `address|name|password`, with `;` between servers. It marks and unmarks a favorite there.

## License
MIT, see [LICENSE](LICENSE). The button icons are from Google's [Material Icons](https://github.com/google/material-design-icons), under the Apache License 2.0. So are the libraries it is built with: AndroidX and Media3, OkHttp, Coil and Kotlin.
