# Goswami.ru Android

Android client for the [goswami.ru](https://goswami.ru) media library.

The app lets you browse collections, search audio lectures, stream them, download tracks for offline listening, keep a queue/favourites, and save timestamped notes.

## Features

- Browse collections and search audio by title/tags/filters
- Stream audio over HTTP(S) with seek support
- Download tracks for offline playback
- Queue and favourites
- Playback position restore
- Track notes (timestamped bookmarks) and export
- Light/dark Material 3 UI

## Tech

- Kotlin + Jetpack Compose (Material 3)
- gRPC (`grpc-okhttp`, protobuf lite) for metadata/search/config
- Media3 ExoPlayer + MediaSession for playback
- Room for local queue/favourites/notes/settings
- OkHttp/Media3 datasource cache for streamed audio

## Build

Requirements:
- JDK 17
- Android SDK
- Gradle (project is built with Gradle 9.x)

Debug build:

```powershell
gradle assembleDebug
```

Unit tests / lint:

```powershell
gradle testDebugUnitTest
gradle lintDebug
```

## Release APK

Release builds are signed when `keystore.properties` or `ANDROID_KEYSTORE_*` env vars are provided.

Local `keystore.properties` (do not commit):

```properties
storeFile=upload-keystore.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Build:

```powershell
gradle assembleRelease
```

GitHub Actions also builds a signed APK and attaches it to GitHub Releases when a `v*` tag is pushed.

## Install

- GitHub Releases: download the APK from Releases
- Obtainium: add this repository URL

## Server

The app expects the goswami.ru backend API:
- gRPC endpoint configured in app settings (TLS supported)
- audio stream base URL provided by server config (`/audio/{id}`)

## License

GPL-3.0. See [LICENSE](LICENSE).
