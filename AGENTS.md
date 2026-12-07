# AGENTS.md — Android client for the media collection server

## Project

Android app (cli): browse, search, and play audio from a media collection hosted on my server (srv, written in Go). The content is lecture-style: collections, scripture references (canto / chapter / verse), categories, locations, tags.

- Metadata, collections, search go over **gRPC** (`MediaService`, contract in `server.proto`, package `media.v1`).
- Audio files are served over **HTTP** via `http.ServeContent` (Range supported, seeking works) at `https://bvgm.su/audio/{ID}`.
- This repository is **the client only**. Do not modify server code, do not invent RPCs or fields that are not in `server.proto`, and do not propose server changes without asking me first.

Contract: `app/src/main/proto/contract.proto` (synced with `A:\dev\goswami.ru.grpc\api\proto\server.proto`)
Endpoints: gRPC (not deployed yet; use mocks for dev), HTTP Base URL: `https://bvgm.su/audio`
App package: `su.bvgm`
Min SDK: 26

## How to work with me

I am an experienced backend engineer (Go, C/C++, assembly) with almost no Android or UI experience.

- Reply to me in Russian. Code, identifiers, comments, and commit messages are in English.
- The first time you use an Android term (Composable, ViewModel, Manifest, Service, Gradle plugin), add a one-line explanation. Analogies to backend concepts are welcome.
- Make UI design decisions yourself, defaulting to Material 3. If a choice really is mine, offer at most 2 options with a recommendation.
- Work in small steps. After every step the project must build and run. Tell me what I can open and check by hand.
- Do not add a dependency without saying why it is needed. Do not refactor anything I did not ask about.
- Do not say "done" until the build and tests pass. State explicitly what was verified and what was not (e.g. "playback on a real device not verified").

## Stack (fixed)

- Kotlin, Gradle Kotlin DSL, version catalog `gradle/libs.versions.toml`. **Look up current library versions in official sources; do not use versions from memory.** Build right after changing dependencies.
- UI: Jetpack Compose + Material 3. No XML layouts, no LiveData, no RxJava.
- State: `ViewModel` + `StateFlow`, unidirectional data flow. The UI collects state with `collectAsStateWithLifecycle`.
- DI: Hilt.
- gRPC: `grpc-okhttp`, `grpc-kotlin-stub`, `grpc-protobuf-lite` + `protobuf-javalite`, Gradle plugin `com.google.protobuf` (lite codegen + grpc + grpckt plugins). Lite variants only.
- Playback: Media3 (`ExoPlayer` + `MediaSessionService`), `media3-datasource-okhttp`, `CacheDataSource` on top of `SimpleCache`.
- Lists: Paging 3 for search results.
- Images: Coil (see "Images" below).
- No Room and no offline mode in v1.
- Single Gradle module `app`, no modularization. No C++/NDK/JNI.
- Note: `UserService` (auth/history) is out of scope for now (planned for later).

## Architecture

Layers, dependencies point downward only: `ui` (screens + ViewModels) → `data` (repositories) → `remote` (gRPC stubs, mappers).

- The player lives in a `MediaSessionService`, not in an Activity or ViewModel. Playback must survive the UI being closed. The UI connects through a `MediaController`.
- Coroutines for all network calls. Inject `Dispatchers`, do not hardcode them.
- Never edit generated code. If the contract must change, stop and tell me; I will change the `.proto` and the server.

### Generated code (important)

`contract.proto` has `option java_package = "su.bvgm"` and `java_multiple_files = true`, so generated classes (`MediaItem`, `Collection`, `Token`, `User`, `ID`, `Category`, `Location`, `Language`, `Tag`, ...) land in `su.bvgm` with very generic names. Therefore:

- Proto types are used **only inside the `remote` package**, where they are mapped to our own domain models (`Media`, `MediaCollection`, `MediaQuery`, ...). Nothing above `remote` imports `su.bvgm.*`.
- The proto `MediaItem` has the same simple name as Media3's `androidx.media3.common.MediaItem`. Always use import aliases (`import su.bvgm.MediaItem as MediaItemProto`) and never mix the two in one file without them.
- Field naming in the proto is inconsistent (`ID` vs `id`). Do not "fix" it; verify generated accessors by compiling.
- Convert `google.protobuf.Timestamp` to `Instant` and `google.protobuf.Duration` to milliseconds in the mappers.
- Proto3 enums default to value 0 (`MediaType.audio`, `Language.RUS`, `OrderBy.none`, `Direction.ASC`, `CollectionSource.lecture`). An unset field is indistinguishable from the first value, so be explicit when building requests.

## Server contract

### MediaService (all three RPCs are server-streaming and return `Flow<MediaItem>` / `Flow<Collection>` in grpc-kotlin)

- `GetMediaListByFilter(MediaFilter) → stream MediaItem`: the search. Filter fields: `type`, `title`, `collection_id`, `scripture_id`, `tags[]`, `category_id`, `language_id`, `location_id`, `chapters[]`, `cantos[]`, `verses[]`, `date_from`, `date_to`, `with_video`, `with_transcript`, `order_by`, `direction`, plus `page_number` / `page_size`. The client always sets `type = audio`.
- `GetCollections(ID) → stream Collection`: passing `ID(id = 0)` returns top-level (root) collections; passing a parent `ID` returns child collections.
- `GetCollectionMedia(ID) → stream MediaItem`: returns media items of one collection as a stream without server-side pagination.

### Paging and streaming

- `page_number` in `MediaFilter` is 0-based (`offset = page_number * page_size`).
- Default `page_size` on server is 100 if omitted. End of results is detected when `items.size < page_size`.
- One call = one page, delivered as a stream. Collect the stream into a page list (`flow.toList()`) inside a Paging 3 `PagingSource`; the key is `page_number`.
- Cancel the collection when the screen goes away; that cancels the gRPC call.
- Set a deadline on every call. Turn errors (`StatusException`, `UNAVAILABLE`, `UNAUTHENTICATED`, `DEADLINE_EXCEEDED`) into explicit UI states, never into crashes.

### Search UI mapping

Do not invent artist/album/genre. The search form maps to the real filter fields: free-text title, category, language, location, tags, scripture + canto/chapter/verse, date range, sort order + direction. Collections come from `GetCollections` and are used to browse; a `Collection` with `source = filter` carries saved filter values (scripture, canto, chapter, verse, dates, language, order).
`language_id = 0` means no language filter ("any language"). `with_video` filters items with video attributes, and `with_transcript` filters items with non-empty text transcripts.

### Message size and images

- `MediaItem` carries Base64-encoded `image_base64`, `cover`, and full `Transcript.html`; `Collection` carries `image_base64`. grpc-java rejects inbound messages above 4 MiB by default.
- Both `image_base64` and `cover` are Base64 strings containing image data.
- Decode base64 images off the main thread, downsample them, and cache them (Coil). Never keep decoded bitmaps in ViewModel state or in the paged list. Do not show `Transcript.html` in a WebView with JavaScript enabled; it is server-provided HTML. Transcripts are out of scope for v1.

### Playback (HTTP)

- Audio stream endpoint is `https://bvgm.su/audio/{ID}` (where `{ID}` is `MediaItem.ID`). `http.ServeContent` handles Range/seeking. HTTP auth is currently not required.
- Take duration from `MediaItem.duration` (VBR MP3 durations are unreliable) and pass it into Media3 metadata. Title, cover, and description feed the notification and lock-screen metadata.

## Media3 checklist

- Foreground service of type `mediaPlayback`. On Android 13+ request `POST_NOTIFICATIONS`; on 14+ declare `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. Check current requirements in the official docs.
- `setAudioAttributes(..., handleAudioFocus = true)` and `setHandleAudioBecomingNoisy(true)`.
- `setWakeMode(C.WAKE_MODE_NETWORK)` so streaming does not stall when the screen turns off.
- Release the `player` and `mediaSession` in the service's `onDestroy`.

## UI rules

v1 screens: Collections (browse), Search (filter form + results list), Player (full screen), mini-player bar.

- Every screen has three states: loading, empty, error (with a "Retry" button).
- Composables are stateless; hoist state up. Add `@Preview` for each screen and major component.
- Material 3 theme, light and dark, dynamic color. Icons from Material Icons. No custom graphics unless necessary.
- Text in `sp`, touch targets at least 48dp, `contentDescription` on icons.
- State must survive screen rotation.
- All user-facing strings in `strings.xml`. Content language (`Language.RUS/ENG`) is a data filter, not the UI locale.

## Verification

Before reporting a task as finished, run:

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

- Write unit tests for ViewModels, mappers, and repositories using fakes. For the gRPC layer do not mock the channel; run a fake `MediaServiceGrpcKt.MediaServiceCoroutineImplBase` on grpc's `InProcessServer`.
- If an emulator is available, run the app and inspect `adb logcat`. If something cannot be verified on a device, tell me exactly what I need to check by hand and how.

## Don'ts

- Do not edit server code or invent endpoints/fields that are not in `server.proto`.
- Do not commit secrets, tokens, or keystores.
- Do not "fix" a problem by disabling lint, checks, or TLS.
- Do not write C++ or add JNI.
