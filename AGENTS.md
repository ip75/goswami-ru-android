# AGENTS.md — Android client for the media collection server

## Project

Android app (cli): browse, search, and play audio from a media collection hosted on my server (srv, written in Go). The content is lecture-style: collections, scripture references (canto / chapter / verse), categories, locations, tags.

- Metadata, collections, search go over **gRPC** (`MediaService`, contract in `server.proto`, package `media.v1`).
- Audio files are served over **HTTP** via `http.ServeContent` (Range supported, seeking works). Stream base URL comes from `ConfigService.GetConfig` (`audio_stream_base_url`); the client builds `{audio_stream_base_url}/audio/{ID}`.
- This repository is **the client only**. Do not modify server code, do not invent RPCs or fields that are not in `server.proto`, and do not propose server changes without asking me first.

Contract: `app/src/main/proto/contract.proto` (synced with `A:\dev\goswami.ru.grpc\api\proto\server.proto`)
Endpoints: gRPC host/port/TLS from settings; audio stream base URL from `ConfigService.GetConfig` (`audio_stream_base_url`, no hardcode)
App package: `su.bvgm`
Min SDK: 26

## How to work with me

I am an experienced backend engineer (Go, C/C++, assembly) with almost no Android or UI/UX experience.

- Reply to me in Russian. Code, identifiers, comments, and commit messages are in English.
- The first time you use an Android term (Composable, ViewModel, Manifest, Service, Gradle plugin), add a one-line explanation. Analogies to backend concepts are welcome.
- I do not understand design/UI/UX. Do not expect me to choose layouts, colors, states, or interaction patterns. Proactively suggest good UI/UX solutions and explain them briefly (what the user sees and why it is better). When there is a real choice, offer at most 2 options with a clear recommendation.
- For any UI work, follow Material 3 and the installed UI skills (compose-expert, mobile-android-design, visual-design-foundations, accessibility, etc.): clear hierarchy, obvious states (loading/empty/error/selected/disabled), touch targets >= 48dp, good contrast, predictable feedback, and no confusing decoration.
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

- The audio stream base URL comes from server config: `ConfigService.GetConfig` → `audio_stream_base_url` (no trailing slash). Build the stream URL as `{audio_stream_base_url}/audio/{ID}` (where `{ID}` is `MediaItem.ID`). Do not hardcode the host.
- `MediaItem.file_url` is **not a URL** despite the name: the field is legacy-named (it used to carry a URL, the code changed, the name did not). The server now stores and returns only a bare file name (one path segment). Never hand it to ExoPlayer and never join it with the base URL. The server resolves the real path itself: `{MediaPath}/{type}/{yyyy}/{month}/{file_url}`, from the ID. Because old rows and other consumers may still hold URL-shaped values, keep the tolerance: if the value starts with `http://` or `https://`, use it as is; otherwise build `{audio_stream_base_url}/audio/{ID}`.
- `GET /audio/{ID}` returns `404` for a non-numeric or unknown ID, and for a media item without `occurrence_date`. Treat `404` as a per-track error state ("track unavailable"), not as a retryable network failure.
- `http.ServeContent` handles Range/seeking. HTTP auth is currently not required.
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

## Dev commands (remembered)

- **Gradle (no `gradlew` in repo).** From project root, PowerShell:
  `& "C:\Users\IP\.gradle\wrapper\dists\gradle-9.9.4-bin\cz5288b31tb0e8cpplasp7z5l\gradle-9.9.4\bin\gradle.bat" assembleDebug --console=plain` (also `testDebugUnitTest`, `lintDebug`). First run needs a long timeout.
- **Run/check on emulator (I use adb; Android Studio equivalent: Run 'app' Shift+F10 on the selected device).** Emulator `emulator-5554` (API 37), package `su.bvgm`.
  `adb install -r app\build\outputs\apk\debug\app-debug.apk`
  `adb shell am force-stop su.bvgm; adb shell am start -n su.bvgm/.ui.main.MainActivity`
  UI dump: `adb shell uiautomator dump /sdcard/s.xml` then `adb shell cat /sdcard/s.xml`.
- **LogCat (crashes/startup/use).** Crashes: `adb logcat -d -b crash`. App logs: `adb logcat -c` → reproduce → `adb logcat -d | Select-String -Pattern "su.bvgm|AndroidRuntime|FATAL|Exception"`. Realtime by pid: `adb logcat --pid=$(adb shell pidof su.bvgm)`. Focused window: `adb shell dumpsys window | Select-String mCurrentFocus`.

## Don'ts

- Do not edit server code or invent endpoints/fields that are not in `server.proto`.
- Do not commit secrets, tokens, or keystores.
- Do not "fix" a problem by disabling lint, checks, or TLS.
- Do not write C++ or add JNI.


## Core Concept & Domain Rules

### 1. Lists & Playback Queue
- **Queue:** An ordered playback queue of audio tracks.
- **Favorites:** A list of bookmarked audio lectures.
- **Active Track Binding:** The top item (index `0`) in the **Queue** is always synchronized with the player on `MainActivity`.
- **Startup State:** On app launch, if the **Queue** is not empty, its first item must automatically populate the player on `MainActivity`. The player should only be in an empty/idle state if the **Queue** is completely empty.
- **Context Menu Actions:** Every item in both **Queue** and **Favorites** must have a context menu with at least two actions: **Play** and **Delete**.
- **"Play" Action Behavior:** When a user selects **Play** on an item:
  1. The selected track moves (or is inserted) into the first position (index `0`) of the **Queue** and immediately loads into the `MainActivity` player.
  2. The track that previously occupied index `0` shifts down to index `1` (the rest of the queue shifts down accordingly).
  3. Playback automatically resumes from that track's last saved playback position.

### 2. Local Persistence (Room / SQLite)
- Whenever an audio lecture is downloaded and added to the app, its state must be persisted in a local SQLite database (via Room).
- **Stored Audio Data:**
  - Metadata received from the server (ID, title, URL/local file path, duration, etc.).
  - Last saved playback position (timestamp in milliseconds).
  - Associated list of audio notes/bookmarks.
- **Audio Note Entity Structure:** Each note belongs to a specific audio track and consists of:
  - `number` (Int — sequential or user-defined display number).
  - `color` (Int/Long — ARGB color code for the sticker UI).
  - `audioPosition` (Long — timestamp in the audio track where the note was created, taken from the player's current position at that moment).
  - `text` (String — the content of the note).

### 3. MainActivity Audio Notes (Sticker Bookmarks UI)
- **Layout & Positioning:** A scrollable vertical list of colored sticker bookmarks pinned to the right side of the **cover artwork only** (`Alignment.CenterEnd` inside the cover's `Box`, height limited to the cover), representing the notes for the currently active track. The rest of the player (title, seek bar, timings, transport buttons, `+ Note`) always spans the **full screen width**, whether stickers exist or not — stickers must never narrow or shift them.
- **Ordering:** Stickers are always sorted by `audioPosition` ascending, independent of the stored `number`.
- **Creation time:** A new note is stamped with the player's current position — the time shown next to the seek bar — at the moment `+ Note` is pressed. The sticker then shows exactly that time.
- **Non-Intrusive Collapsed State:** In their default collapsed state, stickers display **only the note's time from the start of the audio**, formatted `h:mm:ss` (hours always present, e.g. `0:03:15`), and must **never overlap or obstruct** player controls or other interactive UI elements on `MainActivity`. The stored `number` is kept as data but is not shown.
- **Expanded / Detail View:** Tapping a sticker opens a note card/popup styled in the **same color** as the selected sticker, its caption at the top showing **the same `h:mm:ss` time as the sticker**, and displaying:
  - The formatted timestamp (`audioPosition`) and the full `text` of the note.
  - **Play from timestamp** button (play icon — seeks the active audio player to the note's saved `audioPosition` and starts playback).
  - **Copy** button (copy icon — copies the note text to the system clipboard).
  - **Edit** button (pencil icon — allows modifying the note's text, color, or number).
  - **Delete** button (trash icon — removes the note from the local database).

### 4. Track Notes Screen (list)
- Shows all notes across tracks as a list (time, track title, note text).
- Each note has a **Play from note** action (play icon): it pauses the current player and saves the current track's playback position, promotes the note's track to the top of the **Queue** (or inserts it there if missing), then opens the player and starts playback from the note's `audioPosition`.
- The screen can export a shareable Markdown report (`.md`) with columns: `id, title, file, timestamp, note`. Notes backup/restore is not separated from queue/favorites (use Settings Backup/Restore for consistent data).

### 5. Backup & Restore (Settings)
- The Settings screen provides **Backup** and **Restore** actions (SAF document picker, JSON file `bvgm-backup.json`).
- Each action shows 2 independent checkboxes: **App settings** and **Notes, queue & favorites** (both on by default; action requires at least one).
- **App settings** covers `AppSettings` (server host/port/TLS, download path, saved playback positions in settings).
- **Notes, queue & favorites** covers the `track_notes`, `queue`, and `favourites` tables (sticker notes with their audio position/color/text, and the ordered queue/favorites with `lastPositionMs`).
- Backup exports selected sections to a JSON file (`format=bvgm-backup`, versioned). Restore reads a backup JSON and replaces the selected sections (library sections are cleared then inserted). Unknown JSON fields are ignored.

## Google Play (registration/release, later)

- `RECORD_AUDIO` is declared in `AndroidManifest.xml` and requested at runtime when voice search is used. This is not enough by itself for Play.
- Before Play release, fill Play Console **Data safety** honestly: microphone/audio is used for voice search; speech may be processed by the device speech recognition service (often Google) depending on the device. Update the privacy policy to match.
- If cloud speech processing is used in practice, reflect that in Data safety/privacy policy. Re-check this when publishing.

## Future improvements

- **Audio clip sharing:** support OGG/Opus export (transcode) in addition to MP3 frame cut; better for size/quality.
- **New-audio notifications:** push notifications when new audio appears in the library (FCM/client subscription + server-side trigger).

