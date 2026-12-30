# Koy Video Downloader (Android)

Production-oriented Android video and audio downloader built with **Kotlin**, **Jetpack Compose (Material 3)**, **Chaquopy (Python 3.11)**, **yt-dlp**, **FFmpegKit**, **Room**, **DataStore**, **Foreground Service**, and **MediaStore**.

[![Download APK](https://img.shields.io/badge/Download-APK%20(Android)-2D9BD9?style=for-the-badge&logo=android&logoColor=white)](https://github.com/puyvongheng/Mobile-Video-Downloader-App/releases/latest)

## Download APK

1. Open the [**Latest Release**](https://github.com/puyvongheng/Mobile-Video-Downloader-App/releases/latest).
2. Download **`KoyVideoDownloader-debug.apk`** (or **`app-debug.apk`**) under **Assets**.
3. On your Android device, tap the downloaded APK and allow **Install unknown apps** if prompted.

> **Latest verified local build**
> - File: `app-debug.apk` (`131.64 MB`)
> - Architectures: `arm64-v8a` & `x86_64` (Android 8.0+)
> - SHA-256: `3A61964E6C0FB9D4A05CA6E4D71943D05A497F6FE604E58DB9214019D18AA1BE`

---

## Demo Screenshots

| Watch Player & Controls | Playlist Queue | Downloads Manager | Floating Detector |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/watch-player.jpg" width="220" alt="Watch Player" /> | <img src="docs/screenshots/watch-playlist.jpg" width="220" alt="Playlist Queue" /> | <img src="docs/screenshots/downloads.jpg" width="220" alt="Downloads Manager" /> | <img src="docs/screenshots/floating-detector.jpg" width="220" alt="Floating Detector" /> |

---

## Architecture & Folder Structure

```text
KoyVideoDownloader/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/koy/videodownloader/
│   │   │   │   ├── KoyApplication.kt            # AppContainer DI graph & crash/restart recovery
│   │   │   │   ├── MainActivity.kt              # Edge-to-edge host, ACTION_SEND share intent, notifications permission
│   │   │   │   ├── data/
│   │   │   │   │   ├── local/                   # Room Entity, Converters, DAO, Database
│   │   │   │   │   ├── preferences/             # DataStore settings persistence
│   │   │   │   │   └── repository/              # DownloadRepository single source of truth
│   │   │   │   ├── domain/model/                # DownloadStatus, MediaModels, AppSettings, EngineInfo
│   │   │   │   ├── engine/                      # PythonEngine, PythonDownloadCallback, FFmpegProcessor,
│   │   │   │   │                                # ExtractorUpdater, DownloadCoordinator
│   │   │   │   ├── notification/                # Notification channels & live progress/action notifications
│   │   │   │   ├── receiver/                    # BroadcastReceiver for Pause/Resume/Cancel/Retry actions
│   │   │   │   ├── service/                     # Foreground Service (dataSync) + WakeLock lifecycle
│   │   │   │   ├── ui/
│   │   │   │   │   ├── components/              # Logo, DownloadTaskCard, Shimmer skeleton, Empty/Error views
│   │   │   │   │   ├── home/                    # URL analysis, clipboard detect, real quality picker
│   │   │   │   │   ├── manager/                 # Active/queued/paused/failed task manager
│   │   │   │   │   ├── history/                 # Searchable, filterable, sortable Room history
│   │   │   │   │   ├── settings/                # Directory, defaults, concurrency, Wi-Fi, theme, yt-dlp updater
│   │   │   │   │   ├── theme/                   # M3 dark (#141414) & light themes (#2D9BD9 / #253982)
│   │   │   │   │   └── KoyApp.kt                # NavigationBar scaffold & Snackbar event bus
│   │   │   │   └── utils/                       # UrlValidator, FileNameSanitizer, Formatters,
│   │   │   │                                    # NetworkMonitor, MediaStoreSaver, FileOpener
│   │   │   ├── python/
│   │   │   │   ├── config.py                    # certifi SSL, overlay path, EJS JS runtime config & PyPI updater
│   │   │   │   ├── progress.py                  # Progress parsing, multi-stream aggregation, error translation
│   │   │   │   ├── extractor.py                 # URL validation, metadata extraction, real format mapping
│   │   │   │   ├── downloader.py                # Resumable .part worker, true pause/cancel, backoff retries
│   │   │   │   └── download_manager.py          # Thread-safe task registry exposed to Kotlin
│   │   │   ├── res/                             # Adaptive icon, notification icon, colors, strings, FileProvider paths
│   │   │   └── AndroidManifest.xml
│   │   ├── test/                                # Python unittest + JUnit/Robolectric unit tests
│   │   └── androidTest/                         # Instrumented Room database test
│   ├── build.gradle.kts
│   └── proguard-rules.pro
├── gradle/libs.versions.toml
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── LICENSE-NOTICES.md
```

---

## Key Technical Decisions

1. **Chaquopy 17.2.0 + Python 3.11**
   - Bundles `yt-dlp`, `yt-dlp-ejs`, and `certifi` for `arm64-v8a` and `x86_64`.
   - `certifi.where()` is assigned to `SSL_CERT_FILE` / `REQUESTS_CA_BUNDLE` before any HTTPS call.
   - `config.py` supports an atomic SHA-256-verified pure-Python `yt-dlp` wheel overlay stored in `filesDir/py_updates/site-packages`, allowing extractor updates directly from Settings without rebuilding the APK.

2. **YouTube EJS & JavaScript Runtime Note**
   - `yt-dlp-ejs` is bundled inside the Python environment.
   - Modern Android (API 29+) enforces W^X SELinux restrictions preventing apps from executing binaries written into `filesDir`. Therefore, `PythonEngine` checks `applicationInfo.nativeLibraryDir` for an optionally packaged executable JS runtime (`libquickjs.so`, `libqjs.so`, or `libdeno.so`).
   - When no external JS runtime binary is bundled, `extractor.py` and `downloader.py` gracefully fall back to `yt-dlp`'s built-in `player_client` options (`android_vr`, `ios`, `web`). The app never attempts to bypass DRM or access restrictions.

3. **FFmpeg Integration (`dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`)**
   - Runs FFmpeg in-process via JNI (LGPL v3.0, SDK 35, 16 KB page-aligned, `arm64-v8a` & `x86_64`, includes `libmp3lame` for MP3 transcoding and muxers for MP4/MKV/WEBM merging).
   - Adaptive video+audio streams use lossless stream copy first (`-c:v copy -c:a copy`), with an automatic AAC audio transcode fallback when MP4 rejects a codec like Opus.

4. **Genuine Pause / Resume / Recovery**
   - `pause_event` and `cancel_event` are checked on every yt-dlp progress hook callback so pausing immediately aborts network I/O while keeping `.part` files intact in `filesDir/downloads_tmp/<taskId>/`.
   - Room Database is the single source of truth; on app or service restart, `recoverInterruptedDownloads()` transitions any interrupted task safely to `PAUSED` with measured on-disk byte counts so the user can resume cleanly.

5. **Scoped Storage via MediaStore**
   - Saves videos to `Movies/<subfolder>/` and audio to `Music/<subfolder>/` using `IS_PENDING` on API 29+ and legacy public directories + `MediaScannerConnection` on API 24–28.
   - Automatically deduplicates filenames and verifies free space via `StatFs`.

---

## Requirements & Building

### Prerequisites
- **JDK 17 or 21** (set `JAVA_HOME`)
- **Android SDK** with API 35/36 installed (`local.properties` points to `sdk.dir`)
- **Python 3.11** on the build host (for Chaquopy 17.x wheel packaging: `py -3.11` on Windows or `python3.11` on macOS/Linux; override via `-PbuildPython=/path/to/python3.11`)

### One-Tap Auto Download via Android Share Intent
- Share any video or audio URL from YouTube, browsers, or social apps and choose **Koy Video Downloader** in the Android Sharesheet (`ACTION_SEND`, `text/plain`).
- Open supported video platform links or direct media URLs (`.mp4`, `.mkv`, `.webm`, `.m3u8`, `.mp3`, `.m4a`) via `ACTION_VIEW`.
- `ShareIntentParser` extracts, validates, and normalizes URLs from `EXTRA_TEXT`, `EXTRA_SUBJECT`, `ClipData`, or `intent.data`.
- Launches the dedicated **Quick Download** screen immediately — zero paste/analyze taps needed — with:
  - Automatic metadata, real video/audio format, and playlist extraction via `yt-dlp`.
  - Responsive phone/tablet layout featuring thumbnail/title header, large **MP4 / MP3** mode cards, playlist entry strip, and 2-column one-tap quality cards.
  - **Video Mode**: `4K (2160p)`, `1440p`, `1080p`, `720p`, `480p`, `360p`, `Best Available` (only options the source actually provides) showing resolution, extension, video codec (`H.264`/`VP9`/`AV1`), and exact or clearly labeled estimated file size (`~X MB est.`).
  - **Audio Mode**: `MP3 320 kbps`, `MP3 192 kbps`, `MP3 128 kbps` (transcoded with FFmpegKit `libmp3lame`), and `Best Available Audio`.
  - Tapping any card immediately enqueues and starts downloading with inline progress, Foreground Service notification, and Room DB persistence (duplicate active downloads prevented per quality/bitrate).
- `MainActivity` only parses launch intents when `savedInstanceState == null` so screen rotation and activity recreation never replay URL analysis.

### Floating Downloader Assistant & Smart Playlist Detection
- **Floating Assistant (`WindowManager` + Jetpack Compose + Foreground Service)**:
  - Requires explicit `SYSTEM_ALERT_WINDOW` ("Display over other apps") permission — managed from **Settings → Floating Downloader Assistant**.
  - Runs inside `FloatingAssistantService` with `foregroundServiceType="specialUse"` (`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`) and its own notification channel (`koy_floating_assistant`).
  - Supports draggable minimized bubble with live active-downloads badge, expandable compact panel, URL paste/clipboard import, detected stream badges (`HLS (M3U8)`, `DASH (MPD)`, `MP4`, `WebM`, `Playlist`), one-tap quality download, playlist selection, live progress strip, **Open Full App**, and **Close** without cancelling active downloads.
  - Strictly honest detection: uses explicit Android Share Intents, pasted URLs, and clipboard imports only. Never claims to inspect other apps' internal traffic or decrypt protected HTTPS/DRM streams.
- **Smart Playlist Detection & Batch Queue**:
  - `extractor.py` detects playlists with thumbnail, title, item count, and up to 100 entries.
  - `PlaylistSelectionCard` supports **Select All**, **Deselect All**, individual checkboxes, target quality selection, and downloading selected entries only.
  - Selected items are queued in Room with `AUTO_RESOLVE_FORMAT_ID` and automatically analyzed & matched against real available formats via `PlaylistFormatSelector` right before download (never fabricating unavailable qualities).

### Multi-Platform Smart Media Detection (`MediaSourceAdapter`)
Independent adapters under `engine/adapters/` routed by `MediaDetectionRouter`:
- **FacebookAdapter**: Shared public URLs, optional domain-scoped Facebook cookies, private/expired-session detection.
- **TikTokAdapter**: Shared URLs + safe short-link redirect resolution (`vm.tiktok.com`/`vt.tiktok.com`), video & audio extraction.
- **TelegramAdapter**: Shared media files (`ACTION_SEND`/`ACTION_SEND_MULTIPLE`), multi-file SAF import (`Import Files`), public `t.me` extraction, clear `LOGIN_REQUIRED` for private channels.
- **BrowserAdapter**: Direct MP4/WebM/HLS/DASH URLs, `Content-Type` header enrichment, and controlled **Koy Built-In Browser** (`WebView`). Never claims access to other browsers' internal network traffic.
- **HongguoAdapter (红果短剧)**: Dedicated drama link adapter respecting DRM/encryption/platform restrictions (returns `UNSUPPORTED_SOURCE`, `DRM_PROTECTED`, or `LOGIN_REQUIRED` when inaccessible; never bypasses protection).
- **GenericAdapter**: Safe redirect resolution (rejects private/loopback/file schemes) and `yt-dlp` extraction.

#### Privacy, Permissions & Detection States
- `EncryptedCookieStore`: Optional user-imported Netscape cookies stored encrypted with Android Keystore **AES-256-GCM**, domain-scoped strictly to matching hosts, never logged, expiry-checked.
- `ForegroundAppMonitor`: Uses `UsageStatsManager` **only** to identify the foreground app badge when the user explicitly grants Usage Access (no `AccessibilityService`).
- Explicit `DetectionState` enum: `SCANNING`, `VIDEO_FOUND`, `MULTIPLE_VIDEOS_FOUND`, `LOGIN_REQUIRED`, `SESSION_EXPIRED`, `NO_MEDIA_FOUND`, `UNSUPPORTED_SOURCE`, `DRM_PROTECTED`, `ERROR`.

### Run Tests
```powershell
# Python engine unit tests
py -3.11 -m unittest discover -s "app/src/test/python" -v

# Android/Kotlin unit & Robolectric tests
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\gradlew.bat testDebugUnitTest

# Android Lint
.\gradlew.bat lintDebug
```

### Build Debug APK
```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\gradlew.bat assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### Build Signed Release APK
1. Generate a release keystore (keep it out of version control):
   ```bash
   keytool -genkey -v -keystore koy-release.jks -alias koy -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Create `keystore.properties` (already ignored by `.gitignore`):
   ```properties
   storeFile=koy-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=koy
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. Configure `signingConfigs` in `app/build.gradle.kts` to read from `keystore.properties`, then run:
   ```powershell
   .\gradlew.bat assembleRelease
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`
