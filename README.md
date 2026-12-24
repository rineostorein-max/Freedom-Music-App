# Freedom Music

**Android · v1.0.15**  
Freedom Music development and design by Abdul Samad.

Browse the source for the Android app, including its Liquid Glass interface, Home and Search, music and video playback, playlists and synchronized lyrics.

## Source guide

| Directory | Contents |
| --- | --- |
| [app/src/main](app/src/main) | Android application, screens, playback, service integrations and resources |
| [shared](shared) | Shared application code |
| [sharedUi](sharedUi) | Shared interface components |
| [native](native) | Native audio processing and supporting libraries |
| [backend](backend) | Go server for shared listening sessions included in the source. No server is deployed here. |
| [tools](tools) | Project utilities |
| [gradle](gradle) | Gradle wrapper and project configuration |

The project retains the internal package names used in v1.0.15. Online features depend on external services. This repository contains the app-side integration code.

## Android source files

- [AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [MainActivity.kt](app/src/main/java/com/music/bitchord/MainActivity.kt)
- [PlaybackService.kt](app/src/main/java/com/music/bitchord/playback/PlaybackService.kt)
- [MainViewModel.kt](app/src/main/java/com/music/bitchord/ui/MainViewModel.kt)
- [YumaPlayerMenu.kt](app/src/main/java/com/music/bitchord/ui/components/YumaPlayerMenu.kt)
- [YtMusicRepository.kt](shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/YtMusicRepository.kt)
- [HomeScreen.kt](sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/HomeScreen.kt)
- [LibraryScreen.kt](sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/LibraryScreen.kt)
- [SearchScreen.kt](sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/SearchScreen.kt)

## License and credits

Freedom Music is based on [BitChord](https://github.com/kushagrasinghx/BitChord). This edition preserves the [v1.0.15 source snapshot](https://github.com/rineostorein-max/BitChord/tree/9da9eb84e869d3ecebf4e4fa51271c9d720b379f) with separate repository documentation and automation. See [GPL v3](LICENSE) and [credits](CREDITS.md).
